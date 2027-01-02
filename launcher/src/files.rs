//! Writing, checking and naming files.

use sha2::{Digest, Sha512};
use std::fs::{self, File};
use std::io::{self, ErrorKind, Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::thread;
use std::time::Duration;

/// Writes a file so that there is always the whole old one or the whole new one, also if the computer loses power in between.
pub fn save(path: &Path, bytes: &[u8]) -> io::Result<()> {
	if let Some(folder) = path.parent() {
		fs::create_dir_all(folder)?;
	}
	let new = ending(path, ".new");
	let mut file = File::create(&new)?;
	file.write_all(bytes)?;
	file.sync_all()?;
	drop(file);
	replace(&new, path)
}

/// Writes a file only if that changes it. Returns whether it did.
pub fn save_change(path: &Path, bytes: &[u8]) -> io::Result<bool> {
	if fs::read(path).is_ok_and(|there| there == bytes) {
		return Ok(false);
	}
	save(path, bytes).map(|()| true)
}

/// Windows doesn't move or replace a file that another program has open, such as a virus scanner. That is mostly over in a moment.
pub fn replace(from: &Path, to: &Path) -> io::Result<()> {
	for _ in 0..20 {
		match fs::rename(from, to) {
			Err(error) if error.kind() == ErrorKind::PermissionDenied => thread::sleep(Duration::from_millis(20)),
			done => return done,
		}
	}
	fs::rename(from, to)
}

/// "a.jar" and ".new" make "a.jar.new".
pub fn ending(path: &Path, more: &str) -> PathBuf {
	let mut name = path.as_os_str().to_owned();
	name.push(more);
	name.into()
}

/// Whether a name that comes from the internet is good for a file: one plain name that can't lead out of its folder, and that Windows
/// can handle.
pub fn safe_name(name: &str) -> bool {
	let stem = name.split('.').next().unwrap_or_default().trim_end().to_uppercase();
	let mut letters = stem.chars();
	let device = ["CON", "PRN", "AUX", "NUL"].contains(&stem.as_str())
		|| ["COM", "LPT"].contains(&letters.by_ref().take(3).collect::<String>().as_str())
			&& letters.next().is_some_and(|number| "0123456789¹²³".contains(number))
			&& letters.next().is_none();
	let bad = |letter: char| letter.is_control() || "\\/:*?\"<>|".contains(letter);
	!name.is_empty() && name.len() <= 200 && !name.starts_with('.') && !name.ends_with(['.', ' ']) && !device && !name.contains(bad)
}

/// What is in a folder. Nothing if there is no such folder.
pub fn inside(folder: &Path) -> Vec<PathBuf> {
	fs::read_dir(folder).into_iter().flatten().flatten().map(|entry| entry.path()).collect()
}

/// Whether a file is there and is exactly the one that it should be.
pub fn is(path: &Path, size: u64, hash: &str) -> bool {
	fs::metadata(path).is_ok_and(|about| about.is_file() && about.len() == size) && sha512(path).is_ok_and(|there| there == hash)
}

pub fn sha512(path: &Path) -> io::Result<String> {
	let (mut file, mut hash, mut buffer) = (File::open(path)?, Sha512::new(), vec![0; 1 << 16]);
	loop {
		match file.read(&mut buffer)? {
			0 => return Ok(hex(&hash.finalize())),
			count => hash.update(&buffer[..count]),
		}
	}
}

pub fn hex(bytes: &[u8]) -> String {
	bytes.iter().map(|byte| format!("{byte:02x}")).collect()
}

/// If Windows goes down soon after a file was saved, the file can be there with its full size, but filled with zeros.
fn unwritten(path: &Path) -> io::Result<bool> {
	let mut file = File::open(path)?;
	let size = file.metadata()?.len();
	let mut end = Vec::new();
	file.seek(SeekFrom::Start(size.saturating_sub(16)))?;
	file.read_to_end(&mut end)?;
	Ok(end.iter().all(|&byte| byte == 0))
}

/// Deletes the files in a folder that were never written to the end. Only for folders whose files are made again by themselves.
pub fn delete_unwritten(folder: &Path) -> io::Result<()> {
	let entries = match fs::read_dir(folder) {
		Err(error) if error.kind() == ErrorKind::NotFound => return Ok(()),
		entries => entries?,
	};
	for entry in entries {
		let entry = entry?;
		if entry.file_type()?.is_dir() {
			delete_unwritten(&entry.path())?;
		} else if unwritten(&entry.path())? {
			crate::log::write(&format!("{} was never written to the end, so it is made again", entry.path().display()));
			fs::remove_file(entry.path())?;
		}
	}
	Ok(())
}

#[cfg(test)]
pub mod tests {
	use super::*;

	/// An empty folder that is gone after the test.
	pub struct Folder(pub PathBuf);

	impl Folder {
		pub fn new(name: &str) -> Folder {
			let path = std::env::temp_dir().join(format!("magma-{name}-{}", std::process::id()));
			let _ = fs::remove_dir_all(&path);
			fs::create_dir_all(&path).unwrap();
			Folder(path)
		}
	}

	impl Drop for Folder {
		fn drop(&mut self) {
			let _ = fs::remove_dir_all(&self.0);
		}
	}

	#[test]
	fn names() {
		for good in ["sodium-fabric-0.9.4+mc26.4.jar", "Faithful 32x - 1.21.11.zip", "§lPack.zip", "Наш пак.zip", "COM10.jar", "console.jar"] {
			assert!(safe_name(good), "{good}");
		}
		for bad in [
			"",
			"..",
			"../a.jar",
			"a/b.jar",
			"a\\b.jar",
			"C:a.jar",
			"a.jar:b",
			".hidden",
			"a.jar.",
			"a.jar ",
			"nul.jar",
			"COM1.zip",
			"lpt¹.zip",
			"a\n.jar",
			"a?.jar",
		] {
			assert!(!safe_name(bad), "{bad}");
		}
	}

	#[test]
	fn finds_files_that_were_cut_off() {
		let folder = Folder::new("unwritten");
		let inside = folder.0.join("mods");
		save(&inside.join("good.jar"), b"PK\0\0 and an end").unwrap();
		save(&inside.join("zeros.jar"), &[0; 100]).unwrap();
		save(&inside.join("cut.jar"), &[b"PK".as_slice(), &[0; 100]].concat()).unwrap();
		save(&inside.join("empty.jar"), b"").unwrap();
		delete_unwritten(&folder.0).unwrap();
		delete_unwritten(&folder.0.join("none")).unwrap();
		let left: Vec<_> = fs::read_dir(&inside).unwrap().map(|entry| entry.unwrap().file_name()).collect();
		assert_eq!(left, ["good.jar"]);
	}

	#[test]
	fn saves_only_changes() {
		let folder = Folder::new("save");
		let file = folder.0.join("deep/inside.txt");
		assert!(save_change(&file, b"one").unwrap());
		assert!(!save_change(&file, b"one").unwrap());
		assert!(save_change(&file, b"two").unwrap());
		assert_eq!(fs::read(&file).unwrap(), b"two");
	}
}
