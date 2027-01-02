//! Copies worlds, settings and packs from the games that the player has already: in Prism, in Minecraft's own launcher, or from another
//! version in this one. Nothing changes there. What has to make room here waits with the removed files, on its way to the recycle bin.

use crate::app::{App, DOWNLOADS};
use crate::files;
use crate::mods::Own;
use crate::net::{STOPPED, Watch};
use crate::prism::Prism;
use crate::problem::{Doing, Result, Trouble, listed, problem};
use crate::system;
use serde::Serialize;
use std::cmp::Reverse;
use std::fs::{self, File, TryLockError};
use std::io::{self, ErrorKind, Read, Write};
use std::path::{Path, PathBuf};
use std::sync::{Arc, PoisonError};
use std::time::SystemTime;

const WORLDS: &str = "saves";
/// The game keeps this file locked while a world is open.
const LOCK: &str = "session.lock";
const PACKS: [&str; 2] = ["resourcepacks", "shaderpacks"];
const OPTIONS: &str = "options.txt";
/// What the player has set in Minecraft: settings and keys, servers, saved hotbars and the last commands.
const SETTINGS: [&str; 4] = [OPTIONS, "servers.dat", "hotbar.nbt", "command_history.txt"];
/// The same in our client. Another version has other mods, so the rest of this folder only comes along if the version is the same.
const CONFIG: &str = "config";
const CLIENT: [&str; 4] = ["config/pneumono.json", "config/antidrop.txt", "config/pneumono-presets.json", "config/pneumono-tune.json"];
/// So much of the disk stays free, because Windows and the game need some of it.
const SPARE: u64 = 2 << 30;

/// A game that something can be copied from.
#[derive(Serialize)]
pub struct Other {
	pub name: String,
	pub launcher: &'static str,
	/// The version of Minecraft. The folder of Minecraft's own launcher can have worlds from all of them.
	pub minecraft: Option<String>,
	pub folder: PathBuf,
	pub worlds: usize,
	#[serde(skip)]
	played: Option<SystemTime>,
}

impl Other {
	/// Nothing if there is nothing to copy.
	pub fn new(name: String, launcher: &'static str, minecraft: Option<String>, folder: PathBuf) -> Option<Other> {
		let worlds = worlds(&folder).len();
		// The game writes its settings every time it closes.
		let played = fs::metadata(folder.join(OPTIONS)).and_then(|about| about.modified()).ok();
		(worlds > 0 || played.is_some()).then_some(Other { name, launcher, minecraft, folder, worlds, played })
	}
}

/// All games of this player on this PC, also the ones in this launcher.
pub fn find(prism: Option<&Prism>, own: &Path) -> Vec<Other> {
	let version = |folder: &PathBuf| folder.file_name().map(|name| name.to_string_lossy().into_owned());
	let ours = files::inside(own).into_iter().filter_map(|folder| Other::new("Magma Client".to_owned(), "This launcher", version(&folder), folder));
	let official = std::env::var_os("APPDATA").map(|data| Path::new(&data).join(".minecraft"));
	let official = official.and_then(|folder| Other::new("Minecraft".to_owned(), "Minecraft's own launcher", None, folder));
	ours.chain(prism.map(Prism::others).unwrap_or_default()).chain(official).collect()
}

/// Whether this version was never started here, so that the player may miss something.
pub fn is_new(folder: &Path) -> bool {
	!folder.join(OPTIONS).exists()
}

fn worlds(folder: &Path) -> Vec<PathBuf> {
	files::inside(&folder.join(WORLDS)).into_iter().filter(|world| world.join("level.dat").is_file()).collect()
}

impl App {
	/// Where something can be copied from: first the games with the same version, and first the one that was played last.
	pub fn others(&self, game: &str) -> Result<Vec<Other>> {
		let own = self.own(game)?;
		let mut others = find(self.prism().as_ref(), &self.data.join("games"));
		others.retain(|other| other.folder != own.folder);
		others.sort_by_key(|other| (other.minecraft.as_deref() != Some(game), Reverse(other.played)));
		Ok(others)
	}

	/// Copies everything from another game into one of ours, while the pages show how far that is.
	pub fn bring(self: &Arc<App>, game: &str, folder: &str) -> Result<()> {
		let own = self.own(game)?;
		let Some(other) = self.others(game)?.into_iter().find(|other| other.folder == Path::new(folder)) else {
			return problem("This game is not there any more.");
		};
		let free = self.work("Copying", "Nothing was copied", move |app| {
			if app.is_open(app.catalog.game(&own.game)?) {
				return problem(format!("Minecraft {} is open. Close it, then try again.", own.game));
			}
			let copy = Copy::new(&other, &own)?;
			if system::free_space(&app.data).is_some_and(|free| free < copy.size + SPARE) {
				return problem(format!("This needs {:.1} GB, and there is not enough space on the disk.", copy.size as f64 / 1e9));
			}
			let new = app.data.join(DOWNLOADS).join("worlds");
			let done = copy.run(&new, &app.progress("Copying", copy.size)).and_then(|()| {
				let _changing = app.changing.lock().unwrap_or_else(PoisonError::into_inner);
				copy.put(&new)
			});
			let _ = fs::remove_dir_all(new);
			app.mods_changed();
			done.map(|()| Some(copy.about()))
		});
		if free { Ok(()) } else { problem("The launcher is still busy. Try again in a moment.") }
	}
}

/// All that comes along from one game to another. The names are inside of the folder of a game, such as "saves/New World".
struct Copy<'a> {
	from: &'a Other,
	to: &'a Own,
	worlds: Vec<PathBuf>,
	packs: Vec<PathBuf>,
	settings: Vec<PathBuf>,
	files: Vec<PathBuf>,
	size: u64,
}

impl Copy<'_> {
	fn new<'a>(from: &'a Other, to: &'a Own) -> Result<Copy<'a>> {
		let worlds = worlds(&from.folder);
		if let Some(open) = worlds.iter().find(|world| is_open(world)) {
			return problem(format!("The world \"{}\" is open right now. Close that game, then try again.", open.file_name().unwrap_or_default().display()));
		}
		let inside = |file: PathBuf| file.strip_prefix(&from.folder).map(Path::to_owned).ok();
		let mut worlds: Vec<PathBuf> = worlds.into_iter().filter_map(inside).collect();
		// The ones that can keep their names come first, so that nobody else gets those.
		worlds.sort_by_key(|world| to.folder.join(world).exists());
		let packs = PACKS
			.into_iter()
			.flat_map(|kind| files::inside(&from.folder.join(kind)))
			.filter_map(inside)
			.filter(|pack| !to.folder.join(pack).exists())
			.collect();
		let there = |file: &&str| from.folder.join(file).exists();
		let client: &[&str] = if from.minecraft.as_ref() == Some(&to.game) && there(&CLIENT[0]) { &[CONFIG] } else { &CLIENT };
		let settings = SETTINGS.iter().chain(client).filter(|file| there(file)).map(PathBuf::from).collect();
		let mut copy = Copy { from, to, worlds, packs, settings, files: Vec::new(), size: 0 };
		for one in copy.all().map(|one| from.folder.join(one)).collect::<Vec<_>>() {
			copy.add(one).doing("Could not read the other game's folder")?;
		}
		Ok(copy)
	}

	fn all(&self) -> impl Iterator<Item = &PathBuf> {
		self.worlds.iter().chain(&self.packs).chain(&self.settings)
	}

	/// Adds a file, or all files in a folder. Links stay behind, because they could lead anywhere.
	fn add(&mut self, path: PathBuf) -> io::Result<()> {
		if path.is_file() {
			self.size += fs::metadata(&path)?.len();
			self.files.push(path);
			return Ok(());
		}
		for entry in fs::read_dir(path)? {
			let entry = entry?;
			let about = entry.metadata()?;
			if about.is_dir() {
				self.add(entry.path())?;
			} else if about.is_file() && entry.file_name() != LOCK {
				self.size += about.len();
				self.files.push(entry.path());
			}
		}
		Ok(())
	}

	/// Copies everything into a folder next to the game. If something goes wrong or the player stops it, the game is still the same.
	fn run(&self, new: &Path, watch: &dyn Watch) -> Result<()> {
		let mut buffer = vec![0; 1 << 18];
		let mut copy = |from: &PathBuf| -> io::Result<()> {
			let to = new.join(from.strip_prefix(&self.from.folder).map_err(io::Error::other)?);
			fs::create_dir_all(to.parent().unwrap_or(new))?;
			let (mut from, mut to) = (File::open(from)?, File::create(to)?);
			loop {
				if watch.stopped() {
					return Err(ErrorKind::Interrupted.into());
				}
				match from.read(&mut buffer)? {
					0 => return Ok(()),
					count => {
						to.write_all(&buffer[..count])?;
						watch.got(count as u64);
					}
				}
			}
		};
		let _ = fs::remove_dir_all(new);
		self.files
			.iter()
			.try_for_each(&mut copy)
			.or_else(|error| if error.kind() == ErrorKind::Interrupted { problem(STOPPED) } else { Err(error).doing("Could not copy the files") })
	}

	/// Puts what is copied into the game's folder.
	fn put(&self, new: &Path) -> Result<()> {
		const FAILED: &str = "Could not put the files in their place";
		for one in self.all().filter(|one| new.join(one).exists()) {
			let to = self.to.folder.join(one);
			let to = if self.settings.contains(one) {
				if to.exists() {
					let bin = self.to.removed.join(&self.to.game).join("settings");
					fs::create_dir_all(&bin).doing(FAILED)?;
					files::replace(&to, &free(bin.join(to.file_name().unwrap_or_default()))).doing(FAILED)?;
				}
				to
			} else {
				free(to)
			};
			fs::create_dir_all(to.parent().unwrap_or(&self.to.folder)).doing(FAILED)?;
			files::replace(&new.join(one), &to).doing(FAILED)?;
		}
		Ok(())
	}

	/// Tells the player what was copied.
	fn about(&self) -> Trouble {
		let count = |count: usize, what| match count {
			0 => None,
			1 => Some(format!("1 {what}")),
			_ => Some(format!("{count} {what}s")),
		};
		let settings = (!self.settings.is_empty()).then(|| "your settings".to_owned());
		let all: Vec<String> = [count(self.worlds.len(), "world"), count(self.packs.len(), "pack"), settings].into_iter().flatten().collect();
		let text = format!("Copied {} into {}. The game they came from still has its own.", listed(all.iter().map(String::as_str).collect()), self.to.game);
		Trouble { title: if self.worlds.is_empty() { "Your settings are here" } else { "Your worlds are here" }.to_owned(), text, way_out: None }
	}
}

fn is_open(world: &Path) -> bool {
	File::options().write(true).open(world.join(LOCK)).is_ok_and(|file| matches!(file.try_lock(), Err(TryLockError::WouldBlock)))
}

/// The first name that nothing has yet: "World", "World (2)", "World (3)" and so on.
fn free(path: PathBuf) -> PathBuf {
	let name = path.file_name().unwrap_or_default().to_string_lossy().into_owned();
	let mut all = std::iter::once(path.clone()).chain((2..).map(|number| path.with_file_name(format!("{name} ({number})"))));
	all.find(|path| !path.exists()).unwrap_or(path)
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::files::save;
	use crate::files::tests::Folder;
	use crate::net::Unwatched;

	struct Impatient;

	impl Watch for Impatient {
		fn got(&self, _: u64) {}

		fn stopped(&self) -> bool {
			true
		}
	}

	fn game(folder: &Path, files: &[(&str, &str)]) {
		for (file, text) in files {
			save(&folder.join(file), text.as_bytes()).unwrap();
		}
	}

	fn text(folder: &Path, file: &str) -> String {
		fs::read_to_string(folder.join(file)).unwrap_or_else(|_| "nothing".to_owned())
	}

	#[test]
	fn copies_everything_and_loses_nothing() {
		let folder = Folder::new("bring");
		let (old, new, here, removed) = (folder.0.join("old"), folder.0.join("new"), folder.0.join("games/26.4.1"), folder.0.join("removed"));
		game(
			&old,
			&[
				("saves/World/level.dat", "old"),
				("saves/World/region/r.0.0.mca", "chunks"),
				("saves/World/session.lock", "x"),
				("saves/World (2)/level.dat", "old 2"),
				("saves/not a world.txt", "x"),
				("options.txt", "fov:1"),
				("servers.dat", "servers"),
				("resourcepacks/Blue.zip", "blue"),
				("resourcepacks/Red/pack.mcmeta", "red"),
				("shaderpacks/Sun.zip", "sun"),
				("shaderpacks/Sun.zip.txt", "settings"),
				("config/pneumono.json", "client"),
				("config/sodium-options.json", "sodium"),
				("mods/a.jar", "x"),
			],
		);
		game(
			&here,
			&[("saves/World/level.dat", "here"), ("options.txt", "fov:0"), ("resourcepacks/Blue.zip", "other blue"), ("config/iris.properties", "a=b")],
		);
		let own = Own { game: "26.4.1".to_owned(), format: 104, folder: here.clone(), removed: removed.clone() };
		let other = |minecraft: &str| Other::new("Old".to_owned(), "Prism Launcher", Some(minecraft.to_owned()), old.clone()).unwrap();
		assert_eq!(other("26.4.1").worlds, 2);

		let same = other("26.4.1");
		let copy = Copy::new(&same, &own).unwrap();
		assert_eq!(copy.run(&new, &Impatient), problem(STOPPED));
		copy.run(&new, &Unwatched).unwrap();
		copy.put(&new).unwrap();
		assert_eq!(copy.about().text, "Copied 2 worlds, 3 packs and your settings into 26.4.1. The game they came from still has its own.");
		for (file, there) in [
			("saves/World/level.dat", "here"),
			("saves/World (2)/level.dat", "old 2"),
			("saves/World (3)/level.dat", "old"),
			("saves/World (3)/region/r.0.0.mca", "chunks"),
			("saves/World (3)/session.lock", "nothing"),
			("saves/not a world.txt", "nothing"),
			("options.txt", "fov:1"),
			("servers.dat", "servers"),
			("resourcepacks/Blue.zip", "other blue"),
			("resourcepacks/Red/pack.mcmeta", "red"),
			("shaderpacks/Sun.zip", "sun"),
			("shaderpacks/Sun.zip.txt", "settings"),
			("config/pneumono.json", "client"),
			("config/sodium-options.json", "sodium"),
			("config/iris.properties", "nothing"),
			("mods/a.jar", "nothing"),
		] {
			assert_eq!(text(&here, file), there, "{file}");
		}
		assert_eq!(text(&removed, "26.4.1/settings/options.txt"), "fov:0");
		assert_eq!(text(&removed, "26.4.1/settings/config/iris.properties"), "a=b");
		assert_eq!(text(&old, "saves/World/level.dat"), "old");

		// Of another version, only our own part of the settings fits. The settings from before are still all there.
		let another = other("1.21.11");
		let copy = Copy::new(&another, &own).unwrap();
		assert!(copy.packs.is_empty() && copy.settings.iter().any(|file| file.ends_with("pneumono.json")) && !copy.settings.contains(&PathBuf::from(CONFIG)));
		copy.run(&new, &Unwatched).unwrap();
		copy.put(&new).unwrap();
		assert_eq!(
			(text(&removed, "26.4.1/settings/options.txt"), text(&removed, "26.4.1/settings/options.txt (2)")),
			("fov:0".to_owned(), "fov:1".to_owned())
		);
		assert_eq!(text(&here, "config/sodium-options.json"), "sodium");
	}

	#[test]
	fn a_world_that_is_open_stays_where_it_is() {
		let folder = Folder::new("bring-open");
		game(&folder.0, &[("old/saves/World/level.dat", "x"), ("old/saves/World/session.lock", "x")]);
		let own = Own { game: "26.4.1".to_owned(), format: 104, folder: folder.0.join("here"), removed: folder.0.join("removed") };
		let other = Other::new("Old".to_owned(), "Prism Launcher", None, folder.0.join("old")).unwrap();
		let lock = File::options().write(true).open(folder.0.join("old/saves/World/session.lock")).unwrap();
		lock.lock().unwrap();
		assert_eq!(Copy::new(&other, &own).err().unwrap().0, "The world \"World\" is open right now. Close that game, then try again.");
		lock.unlock().unwrap();
		assert_eq!(Copy::new(&other, &own).unwrap().size, 1);
	}
}
