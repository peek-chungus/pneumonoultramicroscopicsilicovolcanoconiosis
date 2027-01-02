//! Keeps the launcher up to date, and with it our own client and the list of mods, which come along with it. A new version is the same
//! installer that players download, so there is only one way onto a PC.

use crate::app::App;
use crate::files;
use crate::net::{Remote, Unwatched};
use crate::problem::{Doing, Problem, Result, problem};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;

/// Our releases write down there what the newest version is.
const NEWEST: &str = "https://raw.githubusercontent.com/peek-chungus/magma-client/pack/launcher.json";
const RELEASES: &str = "https://github.com/peek-chungus/magma-client/releases/download/";
const MOST: u64 = 200 << 20;

#[derive(Deserialize, Serialize)]
struct Newest {
	version: String,
	url: String,
	size: u64,
	sha512: String,
}

/// Windows' installer takes a "/" in the name for the start of an option.
fn setup(data: &Path) -> PathBuf {
	data.join("update").join("Magma-Client.msi")
}

/// Is there once the installer next to it is downloaded, and says what that has to be.
fn note(data: &Path) -> PathBuf {
	data.join("update/launcher.json")
}

/// Looks for a new version and downloads it. If that doesn't work, the next start tries again.
pub fn get(app: &App) {
	match download(app) {
		Ok(Some(version)) => app.update_waits(version),
		Ok(None) => drop(fs::remove_dir_all(app.data.join("update"))),
		Err(Problem(text)) => crate::log::write(&format!("No update: {text}")),
	}
}

fn download(app: &App) -> Result<Option<String>> {
	let new: Newest = app.net.get(NEWEST)?;
	if !newer(&new.version, env!("VERSION")) {
		return Ok(None);
	}
	if !new.url.starts_with(RELEASES) || new.size > MOST {
		return problem(format!("Version {} is not where it should be", new.version));
	}
	let text = serde_json::to_vec(&new).doing("Could not write down the version")?;
	app.net.file(&Remote { url: new.url, size: new.size, sha512: new.sha512 }, &setup(&app.data), &Unwatched)?;
	files::save(&note(&app.data), &text).doing("Could not write down the version")?;
	Ok(Some(new.version))
}

/// Starts the installer of a new version if there is one. It needs the launcher to close, and opens it again at the end.
pub fn install(data: &Path) -> bool {
	let Some(new) = fs::read(note(data)).ok().and_then(|text| serde_json::from_slice::<Newest>(&text).ok()) else { return false };
	// There is only one try. If something is wrong with the installer, the launcher still has to open the next time.
	if fs::remove_file(note(data)).is_err() || !newer(&new.version, env!("VERSION")) || !files::is(&setup(data), new.size, &new.sha512) {
		return false;
	}
	crate::log::write(&format!("Installs version {}", new.version));
	// Windows' own installer. Like this it asks nothing and only shows how far it is.
	Command::new("msiexec")
		.arg("/i")
		.arg(setup(data))
		.args(["/passive", "/norestart"])
		.spawn()
		.inspect_err(|error| crate::log::write(&format!("The installer doesn't start: {error}")))
		.is_ok()
}

/// "0.10.0" is newer than "0.9.1".
fn newer(version: &str, than: &str) -> bool {
	let numbers = |version: &str| version.split('.').map(|part| part.parse::<u32>().ok()).collect::<Option<Vec<_>>>();
	matches!((numbers(version), numbers(than)), (Some(version), Some(than)) if version > than)
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::files::tests::Folder;

	#[test]
	fn compares_versions() {
		assert!(newer("0.10.0", "0.9.1") && newer("1.0", "0.9.9") && newer("0.1.1", "0.1.0"));
		assert!(!newer("0.1.0", "0.1.0") && !newer("0.1.0", "0.2.0") && !newer("1.0-beta", "0.1.0") && !newer("", "0.1.0"));
	}

	#[test]
	fn only_installs_the_right_file_and_only_tries_once() {
		let folder = Folder::new("update");
		assert!(!install(&folder.0));
		files::save(&setup(&folder.0), b"not the installer").unwrap();
		let new = Newest { version: "99.0.0".to_owned(), url: String::new(), size: 17, sha512: "0".repeat(128) };
		files::save(&note(&folder.0), &serde_json::to_vec(&new).unwrap()).unwrap();
		assert!(!install(&folder.0));
		assert!(!note(&folder.0).exists());
	}
}
