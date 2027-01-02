//! Starts the game through the Prism Launcher that the player has installed, with the account that is signed in there. Our launcher
//! makes a game in Prism whose folder is a link to our own one, and then asks Prism to start it. It never looks at Prism's accounts.
//!
//! This is the only file that knows about Prism, so that a start without it can take its place one day.

use crate::bring::Other;
use crate::problem::{Doing, Result, problem};
use crate::{files, ini, system};
use serde_json::{Value, json};
use std::fs;
use std::io::ErrorKind;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::thread;
use std::time::Duration;

pub const DOWNLOAD: &str = "https://prismlauncher.org/download/";
pub const PROGRAM: &str = if cfg!(windows) { "prismlauncher.exe" } else { "prismlauncher" };
/// The folders of our own games in there start with this.
const OURS: &str = "magma-";
const INSTANCE: &str = "instance.cfg";
const COMPONENTS: &str = "mmc-pack.json";
/// Prism looks for the game's files there, inside the folder of each game. Older games have the other name.
const GAME: &str = "minecraft";
const OLD_GAME: &str = ".minecraft";
/// Keeps the player's worlds safe when somebody deletes the game in Prism. That normally goes to the recycle bin, which only takes the link.
/// Without the bin, the Prism that is made with MinGW deletes everything behind the link as well. It goes through a folder by the alphabet
/// and gives up at the first file that is write-protected, so that is this one.
const GUARD: &str = "!Where the worlds are.txt";

#[derive(Clone, Debug, PartialEq)]
pub struct Prism {
	program: PathBuf,
	/// Where Prism has its settings and games.
	data: PathBuf,
}

/// What Prism has to know about a game.
pub struct Start<'a> {
	/// The version of Minecraft.
	pub minecraft: &'a str,
	pub loader: &'a str,
	pub java_options: String,
	/// In megabytes.
	pub memory: u32,
	/// The folder with the worlds, mods and settings.
	pub folder: &'a Path,
}

impl Prism {
	/// Finds an installed Prism. The player can show where it is if this doesn't find it.
	pub fn find(shown: Option<&Path>) -> Option<Prism> {
		let installed = system::registry("Software\\PrismLauncher", "InstallDir").map(PathBuf::from);
		let usual = system::local_data().map(|data| data.join("Programs/PrismLauncher"));
		let scoop = std::env::var_os("USERPROFILE").map(|home| Path::new(&home).join("scoop/apps/prismlauncher/current"));
		let folders = [installed, usual, scoop].into_iter().flatten().map(|folder| folder.join(PROGRAM));
		shown.map(Path::to_owned).into_iter().chain(folders).find_map(|program| Prism::at(&program))
	}

	pub fn at(program: &Path) -> Option<Prism> {
		if !program.is_file() || !program.file_name()?.eq_ignore_ascii_case(PROGRAM) {
			return None;
		}
		let folder = program.parent()?;
		// The same places, in the same order, as where Prism itself looks.
		let data = if let Some(data) = std::env::var_os("PRISMLAUNCHER_DATA_DIR").filter(|data| !data.is_empty()) {
			data.into()
		} else if folder.join("UserData").is_dir() {
			folder.join("UserData")
		} else if folder.join("portable.txt").is_file() {
			folder.to_owned()
		} else {
			PathBuf::from(std::env::var_os("APPDATA")?).join("PrismLauncher")
		};
		Some(Prism { program: program.to_owned(), data })
	}

	/// Where Prism keeps its games. The player can choose another folder there.
	fn games(&self) -> PathBuf {
		let settings = fs::read_to_string(self.data.join("prismlauncher.cfg")).unwrap_or_default();
		self.data.join(ini::get(&settings, "InstanceDir").filter(|folder| !folder.is_empty()).unwrap_or_else(|| "instances".to_owned()))
	}

	/// The player's other games in Prism, without the ones that this launcher made.
	pub fn others(&self) -> Vec<Other> {
		let others = files::inside(&self.games()).into_iter().filter(|place| !place.file_name().is_some_and(|name| name.to_string_lossy().starts_with(OURS)));
		others
			.filter_map(|place| {
				let settings = fs::read_to_string(place.join(INSTANCE)).ok()?;
				let name = ini::get(&settings, "name").or_else(|| Some(place.file_name()?.to_string_lossy().into_owned()))?;
				let folder = [OLD_GAME, GAME].map(|game| place.join(game)).into_iter().find(|folder| folder.is_dir())?;
				Other::new(name, "Prism Launcher", version(&components(&place), "net.minecraft").map(str::to_owned), folder)
			})
			.collect()
	}

	/// Tells Prism about the game and starts it.
	pub fn start(&self, start: &Start) -> Result<()> {
		let id = format!("{OURS}{}", start.minecraft);
		let place = self.games().join(&id);
		let new = !place.exists();
		let changed = if new { self.make(&place, start)? } else { write(&place, start)? };
		guard(&place, start.folder).doing("Could not add the game to Prism")?;
		if system::is_running(PROGRAM) {
			if new {
				// Prism looks for new games by itself, a moment after there is one.
				thread::sleep(Duration::from_secs(2));
			} else if changed {
				return problem("Prism Launcher is open and still has the old settings of this game. Close its window, then press Play again.");
			}
		}
		crate::log::write(&format!("Prism starts {id}"));
		// Windows doesn't let anybody delete the folder that a program was started in, so that is not ours.
		let folder = self.program.parent().unwrap_or(&self.data);
		Command::new(&self.program).args(["--launch", &id]).current_dir(folder).spawn().doing("Could not start Prism Launcher").map(drop)
	}

	/// Puts everything together under another name first, because Prism only looks once when a new folder appears.
	fn make(&self, place: &Path, start: &Start) -> Result<bool> {
		let new = files::ending(place, ".new");
		match fs::remove_dir_all(&new) {
			Err(error) if error.kind() != ErrorKind::NotFound => return Err(error).doing("Could not tidy up Prism's folder"),
			_ => write(&new, start)?,
		};
		files::replace(&new, place).doing("Could not add the game to Prism").map(|()| true)
	}
}

/// Returns whether anything is different from the last time. Prism writes into these files too, so only our own values are looked at.
fn write(place: &Path, start: &Start) -> Result<bool> {
	const FAILED: &str = "Could not add the game to Prism";
	fs::create_dir_all(place).doing(FAILED)?;
	let settings = place.join(INSTANCE);
	let old = fs::read_to_string(&settings).unwrap_or_default();
	let values = [
		("ConfigVersion", "1.3".to_owned()),
		("InstanceType", "OneSix".to_owned()),
		("OverrideJavaArgs", "true".to_owned()),
		("JvmArgs", start.java_options.clone()),
		("OverrideMemory", "true".to_owned()),
		("MinMemAlloc", "512".to_owned()),
		("MaxMemAlloc", start.memory.to_string()),
	];
	let mut changed = values.iter().any(|(key, value)| ini::get(&old, key).as_ref() != Some(value));
	if changed {
		let mut values = values.to_vec();
		if old.is_empty() {
			values.push(("name", format!("Magma Client {} (launcher)", start.minecraft)));
			values
				.push(("notes", format!("This game belongs to Magma Client's own launcher. Its worlds, mods and settings are in {}", start.folder.display())));
		}
		files::save(&settings, ini::set(&old, &values).as_bytes()).doing(FAILED)?;
	}

	let wanted = [("net.minecraft", start.minecraft), ("net.fabricmc.fabric-loader", start.loader)];
	let old = components(place);
	if !wanted.iter().all(|(uid, wanted)| version(&old, uid) == Some(wanted)) {
		let list = wanted.map(|(uid, version)| json!({"uid": uid, "version": version, "important": uid == "net.minecraft"}));
		files::save(&place.join(COMPONENTS), format!("{:#}\n", json!({"formatVersion": 1, "components": list})).as_bytes()).doing(FAILED)?;
		changed = true;
	}

	let game = place.join(GAME);
	if system::linked_to(&game).is_none_or(|target| target != start.folder) {
		match fs::symlink_metadata(&game) {
			Err(_) => {}
			// Only an empty folder or an old link goes away like this. A folder with something in it stays.
			Ok(_) => remove_link(&game).doing("There is something else where Prism should find the game")?,
		}
		fs::create_dir_all(start.folder).doing(FAILED)?;
		system::link(start.folder, &game).doing("Could not show Prism where the game is")?;
		changed = true;
	}
	Ok(changed)
}

fn guard(place: &Path, folder: &Path) -> std::io::Result<()> {
	let file = place.join(GUARD);
	if !file.exists() {
		let text = "This game belongs to Magma Client's own launcher. Its worlds, mods and settings are not in here, but in\r\n\r\n";
		fs::write(
			&file,
			format!("{text}{}\r\n\r\nPlease leave this file here. It keeps them safe if somebody deletes the game in Prism.\r\n", folder.display()),
		)?;
	}
	let mut rights = fs::metadata(&file)?.permissions();
	rights.set_readonly(true);
	fs::set_permissions(&file, rights)
}

/// What a game in Prism is made of.
fn components(place: &Path) -> Value {
	fs::read(place.join(COMPONENTS)).ok().and_then(|text| serde_json::from_slice(&text).ok()).unwrap_or_default()
}

fn version<'a>(components: &'a Value, uid: &str) -> Option<&'a str> {
	components["components"].as_array()?.iter().find(|one| one["uid"] == uid)?["version"].as_str()
}

fn remove_link(link: &Path) -> std::io::Result<()> {
	if cfg!(windows) || !link.is_symlink() { fs::remove_dir(link) } else { fs::remove_file(link) }
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::files::tests::Folder;

	fn start<'a>(folder: &'a Path, options: &str) -> Start<'a> {
		Start { minecraft: "26.4.1", loader: "0.20.1", java_options: options.to_owned(), memory: 4096, folder }
	}

	#[test]
	fn adds_a_game_and_keeps_what_prism_writes() {
		let folder = Folder::new("prism");
		let (place, game) = (folder.0.join("instances/magma-26.4.1"), folder.0.join("games/26.4.1"));
		assert!(write(&place, &start(&game, "-Da=@b;@c")).unwrap());
		fs::write(game.join("options.txt"), "fov:1").unwrap();
		assert_eq!(fs::read_to_string(place.join("minecraft/options.txt")).unwrap(), "fov:1");
		assert!(!write(&place, &start(&game, "-Da=@b;@c")).unwrap());

		let settings = place.join(INSTANCE);
		let played = fs::read_to_string(&settings).unwrap() + "totalTimePlayed=5\n";
		fs::write(&settings, played).unwrap();
		fs::write(
			place.join(COMPONENTS),
			r#"{"components": [{"uid": "net.minecraft", "version": "26.4.1", "cachedName": "Minecraft"}, {"uid": "org.lwjgl3", "version": "3"},
			{"uid": "net.fabricmc.fabric-loader", "version": "0.20.1"}], "formatVersion": 1}"#,
		)
		.unwrap();
		assert!(!write(&place, &start(&game, "-Da=@b;@c")).unwrap());
		assert!(write(&place, &start(&game, "-Da=@d")).unwrap());
		let text = fs::read_to_string(&settings).unwrap();
		assert_eq!(ini::get(&text, "JvmArgs").unwrap(), "-Da=@d");
		assert_eq!(ini::get(&text, "totalTimePlayed").unwrap(), "5");
		assert!(ini::get(&text, "name").unwrap().contains("26.4.1"));

		assert!(write(&place, &Start { loader: "0.21.0", ..start(&game, "-Da=@d") }).unwrap());
	}

	#[test]
	fn guards_the_worlds() {
		let folder = Folder::new("prism-guard");
		let (place, game) = (folder.0.join("instances/magma-26.4.1"), folder.0.join("games/26.4.1"));
		write(&place, &start(&game, "")).unwrap();
		for _ in 0..2 {
			guard(&place, &game).unwrap();
			assert!(fs::metadata(place.join(GUARD)).unwrap().permissions().readonly());
		}
		let mut names: Vec<_> = fs::read_dir(&place).unwrap().map(|file| file.unwrap().file_name()).collect();
		names.sort();
		assert_eq!(names, [GUARD, INSTANCE, GAME, COMPONENTS]);
	}

	#[test]
	fn never_replaces_a_folder_with_something_in_it() {
		let folder = Folder::new("prism-worlds");
		let (place, game) = (folder.0.join("instances/magma-26.4.1"), folder.0.join("games/26.4.1"));
		fs::create_dir_all(place.join("minecraft/saves/World")).unwrap();
		assert!(write(&place, &start(&game, "")).is_err());
		assert!(place.join("minecraft/saves/World").is_dir());
	}

	#[test]
	fn finds_its_folders() {
		let folder = Folder::new("prism-find");
		let program = folder.0.join(PROGRAM);
		assert_eq!(Prism::at(&program), None);
		fs::write(&program, "").unwrap();
		fs::write(folder.0.join("portable.txt"), "").unwrap();
		let prism = Prism::at(&program).unwrap();
		assert_eq!(prism.games(), folder.0.join("instances"));
		fs::write(folder.0.join("prismlauncher.cfg"), "[General]\nInstanceDir=My Games\n").unwrap();
		assert_eq!(prism.games(), folder.0.join("My Games"));
		fs::create_dir(folder.0.join("UserData")).unwrap();
		assert_eq!(Prism::at(&program).unwrap().games(), folder.0.join("UserData/instances"));
	}

	#[test]
	fn lists_the_other_games() {
		let folder = Folder::new("prism-others");
		fs::write(folder.0.join(PROGRAM), "").unwrap();
		fs::write(folder.0.join("portable.txt"), "").unwrap();
		let save = |file: &str, text: &str| files::save(&folder.0.join("instances").join(file), text.as_bytes()).unwrap();
		save("a/instance.cfg", "[General]\nname=\"My, game\"\n");
		save("a/mmc-pack.json", r#"{"components": [{"uid": "net.minecraft", "version": "1.21.11"}]}"#);
		save("a/minecraft/options.txt", "");
		save("b/instance.cfg", "name=Older\n");
		save("b/.minecraft/saves/World/level.dat", "");
		save("never played/instance.cfg", "name=x\n");
		save("never played/minecraft/mods/a.jar", "");
		save("magma-26.4.1/instance.cfg", "name=Ours\n");
		save("magma-26.4.1/minecraft/options.txt", "");
		save("instgroups.json", "{}");
		let mut others: Vec<_> =
			Prism::at(&folder.0.join(PROGRAM)).unwrap().others().into_iter().map(|other| (other.name, other.minecraft, other.worlds)).collect();
		others.sort();
		assert_eq!(others, [("My, game".to_owned(), Some("1.21.11".to_owned()), 0), ("Older".to_owned(), None, 1)]);
	}
}
