//! Gets the folder of a game ready for a start: the client's mods, their settings, and what is left over from the last start.

use crate::catalog::{Drawer, Managed, Place};
use crate::files;
use crate::net::{Net, Watch};
use crate::packs;
use crate::problem::{Doing, Result};
use serde_json::{Value, json};
use std::collections::BTreeSet;
use std::fs::{self, OpenOptions};
use std::io::{self, ErrorKind, Write};
use std::path::{Path, PathBuf};

/// Names the client's mods for the mod loader, one in each line. They are not in "mods", so that this folder has only the player's own.
const MODS: &str = ".pneumono/client-mods.txt";
/// Names one of these two folders, whose mods come on top of the others. The client writes it when the player turns shaders on or off.
/// OnDemandMod.java has the same names.
const SHADERS: &str = ".pneumono/shader-mod.txt";
const SHADER_MOD: &str = "shader-mod";
const NO_SHADER_MOD: &str = "no-shader-mod";
/// The client's settings. The player can turn shaders on and off there too, with the menu in the game.
const CLIENT: &str = "config/pneumono.json";
/// Java's class archive and the files next to it. ClassArchive.java says how it works.
const ARCHIVE: &str = ".pneumono/classes.jsa";
const IN_USE: &str = ".pneumono/classes.in-use";
const FAILED: &str = ".pneumono/classes.failed";

/// Java options for all games. Both files are seen from the game's folder, where Prism starts it.
pub fn java_options() -> String {
	let separator = if cfg!(windows) { ';' } else { ':' };
	format!("-Dfabric.addMods=@{MODS}{separator}@{SHADERS}")
}

/// Where the client's mods are, for all games together.
pub struct Store(pub PathBuf);

impl Store {
	/// Each file has a folder of its own, named after what is in it. So two files with the same name can't get mixed up.
	pub fn path(&self, one: &Managed) -> PathBuf {
		self.0.join(&one.sha512[..one.sha512.len().min(16)]).join(&one.filename)
	}

	/// Downloads what is missing or damaged. Files without an address came with the launcher, in the folder "client" next to it.
	pub fn fill(&self, wanted: &[&Managed], program: &Path, net: &Net, watch: &dyn Watch) -> Result<()> {
		let (ours, others): (Vec<&Managed>, Vec<_>) = wanted.iter().partition(|one| one.url.is_none());
		for one in ours {
			let to = self.path(one);
			if !files::is(&to, one.size, &one.sha512) {
				let bytes = fs::read(program.join("client").join(&one.filename)).doing("The launcher is not whole. Install it again")?;
				files::save(&to, &bytes).doing("Could not save the client")?;
			}
			watch.got(one.size);
		}
		let others: Vec<_> = others.into_iter().map(|one| (one.remote(), self.path(one))).collect();
		net.files(&others, watch)
	}

	/// Deletes the files that no game needs any more. One that is open in a running game stays until the next time.
	pub fn tidy<'a>(&self, needed: impl Iterator<Item = &'a Managed>) {
		let needed: BTreeSet<PathBuf> = needed.filter_map(|one| self.path(one).parent().map(Path::to_owned)).collect();
		for folder in files::inside(&self.0) {
			if !needed.contains(&folder) {
				let _ = fs::remove_dir_all(folder);
			}
		}
	}
}

/// Puts everything in its place. The files are in the store already.
pub fn prepare(folder: &Path, drawer: &Drawer, wanted: &[&Managed], store: &Store) -> Result<()> {
	const TROUBLE: &str = "Could not get the game's folder ready";
	let of = |place| wanted.iter().filter(move |one| one.folder == place);
	let list: String = of(Place::Mods).map(|one| format!("{}\n", store.path(one).display())).collect();
	files::save_change(&folder.join(MODS), list.as_bytes()).doing(TROUBLE)?;

	add_settings(folder, drawer)?;
	for (place, into) in [(Place::ShaderMod, SHADER_MOD), (Place::NoShaderMod, NO_SHADER_MOD), (Place::Shaderpacks, "shaderpacks")] {
		let into = folder.join(into);
		// The player's own shader packs are next to ours. In the other two, there is nothing but the client's mods.
		if place != Place::Shaderpacks {
			for file in files::inside(&into) {
				if !of(place).any(|one| file.ends_with(&one.filename)) {
					fs::remove_file(file).doing(TROUBLE)?;
				}
			}
		}
		for one in of(place) {
			let to = into.join(&one.filename);
			if !files::is(&to, one.size, &one.sha512) {
				files::save(&to, &fs::read(store.path(one)).doing(TROUBLE)?).doing(TROUBLE)?;
			}
		}
	}
	name_shader_mod(folder, drawer, names_shader_mod(folder)).doing(TROUBLE)?;
	// Without its pack, a start with shaders would look as if they were broken.
	if let Some(ours) =
		of(Place::Shaderpacks).next().filter(|_| packs::shader_pack(folder, drawer).is_none_or(|chosen| !folder.join("shaderpacks").join(chosen).exists()))
	{
		packs::set_shader_pack(folder, drawer, &ours.filename).doing(TROUBLE)?;
	}
	// The mod loader makes these from the mods and the game. It only looks whether they are there, not whether they are whole.
	files::delete_unwritten(&folder.join(".fabric")).doing(TROUBLE)?;
	mark_archive(folder).doing(TROUBLE)
}

/// Our starting settings for the client's mods, unless the player has some already.
fn add_settings(folder: &Path, drawer: &Drawer) -> Result<()> {
	for (name, text) in &drawer.config {
		let file = folder.join("config").join(name);
		if !file.exists() {
			files::save(&file, text.as_bytes()).doing("Could not save the settings of a mod")?;
		}
	}
	Ok(())
}

fn names_shader_mod(folder: &Path) -> bool {
	fs::read_to_string(folder.join(SHADERS)).is_ok_and(|named| named == SHADER_MOD)
}

/// A start without shaders is the usual one, so then there is only a name if something else has to be loaded instead.
fn name_shader_mod(folder: &Path, drawer: &Drawer, on: bool) -> io::Result<()> {
	let file = folder.join(SHADERS);
	if on || drawer.mods.iter().any(|one| one.folder == Place::NoShaderMod) {
		files::save_change(&file, if on { SHADER_MOD } else { NO_SHADER_MOD }.as_bytes()).map(drop)
	} else if file.exists() {
		fs::remove_file(file)
	} else {
		Ok(())
	}
}

fn client_settings(folder: &Path) -> Option<Value> {
	match fs::read(folder.join(CLIENT)) {
		Err(error) if error.kind() == ErrorKind::NotFound => Some(json!({"version": 2})),
		text => serde_json::from_slice(&text.ok()?).ok().filter(Value::is_object),
	}
}

/// Whether the next start has shaders. After a crash it doesn't, because the client takes them back at every start.
pub fn has_shaders(folder: &Path) -> bool {
	names_shader_mod(folder) && client_settings(folder).is_some_and(|settings| settings["shaders"]["enabled"] == true)
}

pub fn set_shaders(folder: &Path, drawer: &Drawer, on: bool) -> io::Result<()> {
	// If its settings are damaged, the client keeps a copy of them and starts with new ones, so they stay as they are here.
	if let Some(mut settings) = client_settings(folder) {
		if !settings["shaders"].is_object() {
			settings["shaders"] = json!({});
		}
		settings["shaders"]["enabled"] = json!(on);
		files::save_change(&folder.join(CLIENT), format!("{settings:#}").as_bytes())?;
	}
	name_shader_mod(folder, drawer, on)
}

/// The coming start uses the class archive if there is one, and the client takes the mark away when the game ends well. If the mark is
/// still there from the last time, the archive may have been the reason, so this start goes without it. Updater.java does the same.
fn mark_archive(folder: &Path) -> io::Result<()> {
	let (archive, in_use) = (folder.join(ARCHIVE), folder.join(IN_USE));
	if !archive.exists() {
		return Ok(());
	}
	match fs::remove_file(&in_use) {
		Err(error) if error.kind() == ErrorKind::NotFound => return fs::write(in_use, ""),
		done => done?,
	}
	// Java 21 makes its archives read-only, and Windows doesn't delete such files.
	let mut rights = fs::metadata(&archive)?.permissions();
	#[allow(clippy::permissions_set_readonly_false, reason = "Windows has no other rights than this one")]
	rights.set_readonly(false);
	fs::set_permissions(&archive, rights)?;
	fs::remove_file(archive)?;
	OpenOptions::new().create(true).append(true).open(folder.join(FAILED))?.write_all(&[0])
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::catalog::tests::catalog;
	use crate::files::tests::Folder;

	#[test]
	fn puts_mods_in_their_places() {
		let folder = Folder::new("games");
		let (store, game) = (Store(folder.0.join("client")), folder.0.join("games/1.21.11"));
		let drawer = &catalog().games[1].drawers[1];
		let mut mods = drawer.mods.clone();
		mods[1].folder = Place::ShaderMod;
		mods[0].sha512 = "a".repeat(128);
		for one in &mods {
			files::save(&store.path(one), b"x").unwrap();
		}
		files::save(&game.join("shader-mod/old.jar"), b"x").unwrap();
		files::save(&store.0.join("old/old.jar"), b"x").unwrap();
		prepare(&game, drawer, &mods.iter().collect::<Vec<_>>(), &store).unwrap();
		let list = fs::read_to_string(game.join(MODS)).unwrap();
		assert_eq!(list, format!("{}\n", store.path(&mods[0]).display()));
		assert!(game.join("shader-mod/sodium.jar").exists() && !game.join("shader-mod/old.jar").exists());

		let config = game.join("config/iris.properties");
		assert_eq!(fs::read_to_string(&config).unwrap(), "a=b");
		fs::write(&config, "a=c").unwrap();
		prepare(&game, drawer, &[], &store).unwrap();
		assert_eq!(fs::read_to_string(&config).unwrap(), "a=c");
		assert!(!game.join("shader-mod/sodium.jar").exists());

		store.tidy(mods[..1].iter());
		assert!(store.path(&mods[0]).exists() && !store.0.join("old").exists());
	}

	#[test]
	fn turns_shaders_on_and_off() {
		let folder = Folder::new("shaders-on");
		let mut drawer = catalog().games.remove(1).drawers.remove(0);
		let list = || fs::read_to_string(folder.0.join(SHADERS)).ok();
		assert!(!has_shaders(&folder.0));
		set_shaders(&folder.0, &drawer, true).unwrap();
		assert!(has_shaders(&folder.0) && list().unwrap() == "shader-mod");
		set_shaders(&folder.0, &drawer, false).unwrap();
		assert!(!has_shaders(&folder.0) && list().is_none());
		// With VulkanMod, one of the two folders always has to be named.
		drawer.mods[1].folder = Place::NoShaderMod;
		set_shaders(&folder.0, &drawer, false).unwrap();
		assert_eq!(list().unwrap(), "no-shader-mod");

		// The client's other settings stay. After a crash its switch is still on, but the next start has no shaders.
		fs::write(folder.0.join(CLIENT), r#"{"version": 2, "zoom": {"factor": 0.35}, "shaders": 1}"#).unwrap();
		set_shaders(&folder.0, &drawer, true).unwrap();
		assert_eq!(client_settings(&folder.0).unwrap(), json!({"version": 2, "zoom": {"factor": 0.35}, "shaders": {"enabled": true}}));
		fs::write(folder.0.join(SHADERS), "no-shader-mod").unwrap();
		assert!(!has_shaders(&folder.0));
		fs::write(folder.0.join(CLIENT), "{broken").unwrap();
		set_shaders(&folder.0, &drawer, true).unwrap();
		assert_eq!(fs::read_to_string(folder.0.join(CLIENT)).unwrap(), "{broken");
	}

	#[test]
	fn an_archive_that_was_there_in_a_crash_goes() {
		let folder = Folder::new("archive");
		let there = |name| folder.0.join(name).exists();
		mark_archive(&folder.0).unwrap();
		assert!(!there(IN_USE));
		files::save(&folder.0.join(ARCHIVE), b"x").unwrap();
		mark_archive(&folder.0).unwrap();
		assert!(there(IN_USE) && there(ARCHIVE));
		mark_archive(&folder.0).unwrap();
		assert!(!there(IN_USE) && !there(ARCHIVE));
		assert_eq!(fs::read(folder.0.join(FAILED)).unwrap(), [0]);
	}
}
