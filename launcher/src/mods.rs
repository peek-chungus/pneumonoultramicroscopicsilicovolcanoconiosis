//! The player's own mods, resource packs and shader packs, in the folder of a game.

use crate::catalog::{Drawer, Place};
use crate::files::{self, safe_name};
use crate::games::Store;
use crate::jar::{About, Jar, Kind, Pack};
use crate::packs;
use crate::problem::{Doing, Problem, Result, problem};
use serde::Serialize;
use std::collections::BTreeSet;
use std::fs;
use std::io::ErrorKind;
use std::path::{Path, PathBuf};

/// Other launchers add this to the name of a mod that is off, too.
const OFF: &str = ".disabled";

/// One line of the list that the player sees.
#[derive(Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Item {
	/// The name of the file, or the slug of a mod that comes with the client.
	pub file: String,
	pub name: String,
	pub version: Option<String>,
	pub author: Option<String>,
	pub text: Option<String>,
	pub warning: Option<String>,
	pub logo: Option<String>,
	/// On Modrinth.
	pub project: Option<String>,
	pub on: bool,
	/// Whether it comes with the client.
	pub built_in: bool,
	/// Whether there is nothing to switch.
	pub fixed: bool,
}

/// What the player has added to one game.
pub struct Own {
	/// The version of Minecraft.
	pub game: String,
	/// Resource packs say for which formats they are made, not for which versions.
	pub format: u64,
	pub folder: PathBuf,
	/// Where removed files wait for a while, in case the player wants them back.
	pub removed: PathBuf,
}

impl Own {
	fn path(&self, kind: Kind, file: &str) -> Result<PathBuf> {
		if safe_name(file) { Ok(self.folder.join(kind.folder()).join(file)) } else { problem("There is no such file.") }
	}

	/// The file names without the ending that switches them off, and whether they are on.
	pub fn files(&self, kind: Kind) -> Vec<(String, bool)> {
		let mut all: Vec<(String, bool)> = Vec::new();
		for entry in fs::read_dir(self.folder.join(kind.folder())).into_iter().flatten().flatten() {
			let Ok(name) = entry.file_name().into_string() else { continue };
			let (name, on) = name.strip_suffix(OFF).map_or((name.as_str(), true), |name| (name, false));
			// The game also takes resource packs and shader packs that are folders.
			let folder = kind != Kind::Mod && entry.path().is_dir();
			if safe_name(name) && (folder || name.to_lowercase().ends_with(kind.ending())) && !all.iter().any(|(other, _)| other == name) {
				all.push((name.to_owned(), on));
			}
		}
		all.sort_by_key(|(name, _)| name.to_lowercase());
		all
	}

	/// Where a file is now, on or off.
	pub fn there(&self, kind: Kind, file: &str) -> Result<PathBuf> {
		let on = self.path(kind, file)?;
		let off = files::ending(&on, OFF);
		if !on.exists() && off.exists() { Ok(off) } else { Ok(on) }
	}

	pub fn count(&self) -> usize {
		self.files(Kind::Mod).iter().filter(|(_, on)| *on).count()
	}

	/// What the mods that are on say about themselves.
	pub fn abouts(&self) -> Vec<(String, About)> {
		let on = self.files(Kind::Mod).into_iter().filter(|(_, on)| *on);
		on.filter_map(|(file, _)| Some((file.clone(), Jar::open(&self.path(Kind::Mod, &file).ok()?).ok()?.about().ok()?))).collect()
	}

	/// Shader packs that come with the client are in the same folder, but not in this list.
	pub fn list(&self, kind: Kind, drawer: &Drawer) -> Vec<Item> {
		let packs =
			if kind == Kind::ResourcePack { packs::resource_packs(&self.folder) } else { packs::shader_pack(&self.folder, drawer).into_iter().collect() };
		let ours = |file: &str| kind == Kind::Shader && drawer.mods.iter().any(|one| one.folder == Place::Shaderpacks && one.filename == file);
		self.files(kind)
			.into_iter()
			.filter(|(file, _)| !ours(file))
			.map(|(file, on)| {
				let mut item = Item { name: file.strip_suffix(kind.ending()).unwrap_or(&file).to_owned(), on, ..Item::default() };
				if kind == Kind::Mod {
					match self.there(kind, &file).and_then(|path| Jar::open(&path)) {
						Ok(mut jar) => {
							self.describe(&mut item, &mut jar, drawer);
							item.logo = Some(self.logo(kind, &file));
						}
						Err(problem) => item.warning = Some(problem.0),
					}
				} else {
					item.on = packs.contains(&file);
				}
				// Shader packs don't say anything about themselves.
				if kind == Kind::ResourcePack {
					item.text = self.pack(&file).and_then(|pack| pack.text());
					item.logo = Some(self.logo(kind, &file));
				}
				item.file = file;
				item
			})
			.collect()
	}

	fn describe(&self, item: &mut Item, jar: &mut Jar, drawer: &Drawer) {
		let about = match jar.about() {
			Ok(about) => about,
			Err(problem) => {
				item.warning = Some(if problem.0.starts_with("is ") { format!("This {}", problem.0) } else { problem.0 });
				return;
			}
		};
		if about.clash(drawer) {
			item.warning = Some(format!("Can't run with {}. Choose Sodium for {} in the settings, or switch this mod off.", drawer.name, self.game));
		} else if let Some(other) = about.other_minecraft(&self.game) {
			item.warning = Some(format!("This one is for Minecraft {other}, so the game won't start with it."));
		}
		item.author = about.author();
		item.name = about.name.filter(|name| !name.is_empty()).unwrap_or(about.id);
		item.version = Some(about.version);
		item.text = about.description.filter(|text| !text.is_empty());
	}

	fn logo(&self, kind: Kind, file: &str) -> String {
		format!("/logo/{}/{}/{}", self.game, kind.folder(), encoded(file))
	}

	fn pack(&self, file: &str) -> Option<Pack> {
		Pack::read(&self.path(Kind::ResourcePack, file).ok()?)
	}

	/// Whether a resource pack is made for this version.
	fn fits(&self, file: &str) -> bool {
		self.pack(file).is_some_and(|pack| pack.fits(self.format))
	}

	/// For a new version of a resource pack.
	pub fn renamed(&self, old: &str, new: &str) -> Result<()> {
		packs::rename_resource_pack(&self.folder, old, new, self.fits(new)).map_err(in_use)
	}

	pub fn switch(&self, drawer: &Drawer, kind: Kind, file: &str, on: bool) -> Result<()> {
		let path = self.path(kind, file)?;
		match kind {
			Kind::Mod if on => files::replace(&files::ending(&path, OFF), &path),
			Kind::Mod => files::replace(&path, &files::ending(&path, OFF)),
			Kind::ResourcePack => packs::set_resource_pack(&self.folder, file, on, self.fits(file)),
			Kind::Shader => packs::set_shader_pack(&self.folder, drawer, if on { file } else { "" }),
		}
		.map_err(in_use)
	}

	/// The file is still there for a while, so that the player can put it back.
	pub fn remove(&self, kind: Kind, file: &str) -> Result<()> {
		let path = self.there(kind, file)?;
		let bin = self.removed.join(&self.game).join(kind.folder());
		fs::create_dir_all(&bin).doing("Could not make a folder")?;
		let to = bin.join(path.file_name().unwrap_or_default());
		let _ = if to.is_dir() { fs::remove_dir_all(&to) } else { fs::remove_file(&to) };
		files::replace(&path, &to).map_err(in_use)
	}

	pub fn put_back(&self, kind: Kind, file: &str) -> Result<()> {
		let path = self.path(kind, file)?;
		let bin = self.removed.join(&self.game).join(kind.folder());
		let there = [String::new(), OFF.to_owned()].into_iter().find(|ending| bin.join(format!("{file}{ending}")).exists());
		let Some(ending) = there else { return problem("This file is not there any more.") };
		files::replace(&bin.join(format!("{file}{ending}")), &files::ending(&path, &ending)).map_err(in_use)
	}

	/// Puts a new file into the game's folder. An older version of it makes room, which can also have another name. Returns its name for
	/// people.
	pub fn add(&self, kind: Kind, from: &Path, file: &str, older: Option<&str>) -> Result<String> {
		let to = self.path(kind, file)?;
		let about = if kind == Kind::Mod { Some(Jar::open(from)?.about()?) } else { None };
		fs::create_dir_all(self.folder.join(kind.folder())).doing("Could not make a folder")?;
		// Under another name first, so that the game never finds half a file.
		let new = files::ending(&to, ".part");
		fs::copy(from, &new).doing("Could not copy the file")?;
		let same = |other: &str| match &about {
			Some(about) => Jar::open(&self.there(kind, other)?)?.about().map(|other| other.id == about.id),
			None => Ok(false),
		};
		for (other, _) in self.files(kind) {
			if other == file || Some(other.as_str()) == older || same(&other).unwrap_or(false) {
				self.remove(kind, &other)?;
			}
		}
		files::replace(&new, &to).map_err(in_use)?;
		let plain = || file.strip_suffix(kind.ending()).unwrap_or(file).to_owned();
		Ok(about.map_or_else(plain, |about| about.name.unwrap_or(about.id)))
	}

	/// Adds a file that the player dropped into the window or picked. Returns its name in the folder and its name for people.
	pub fn add_file(&self, path: &Path) -> Result<(Kind, String, String)> {
		let file = path.file_name().and_then(|name| name.to_str()).unwrap_or_default();
		let why = |problem: Problem| Problem(format!("{file} {}", problem.0));
		if !path.is_file() || !safe_name(file) {
			return Err(why(Problem("is not a mod, a resource pack or a shader pack.".to_owned())));
		}
		let kind =
			Jar::open(path).map_err(|_| Problem("is not a mod, a resource pack or a shader pack.".to_owned())).and_then(|mut jar| jar.kind()).map_err(why)?;
		let file = if file.to_lowercase().ends_with(kind.ending()) { file.to_owned() } else { format!("{file}{}", kind.ending()) };
		let name = self.add(kind, path, &file, None)?;
		Ok((kind, file, name))
	}
}

/// What comes with the client, for the same list.
pub fn built_in(own: &Own, drawer: &Drawer, kind: Kind, off: &BTreeSet<String>, store: &Store) -> Vec<Item> {
	let shader = packs::shader_pack(&own.folder, drawer);
	let all = drawer.mods.iter().filter(|one| match kind {
		Kind::Mod => one.folder != Place::Shaderpacks,
		Kind::ResourcePack => false,
		Kind::Shader => one.folder == Place::Shaderpacks,
	});
	all.map(|one| {
		let about = Jar::open(&store.path(one)).and_then(|mut jar| jar.about()).ok();
		let pack = kind == Kind::Shader;
		Item {
			file: if pack { one.filename.clone() } else { one.slug.clone() },
			name: one.name.clone(),
			version: Some(one.version.clone()),
			author: about.as_ref().and_then(About::author),
			logo: about.is_some().then(|| format!("/logo/{}/client/{}", own.game, encoded(&one.slug))),
			text: about.and_then(|about| about.description),
			warning: None,
			project: one.project().map(str::to_owned),
			on: if pack { shader.as_ref() == Some(&one.filename) } else { !off.contains(&one.slug) },
			built_in: true,
			// The game itself switches the mods for shaders.
			fixed: one.fixed || !pack && one.folder != Place::Mods,
		}
	})
	.collect()
}

fn in_use(error: std::io::Error) -> Problem {
	crate::log::write(&format!("Could not change a file: {error}"));
	match error.kind() {
		ErrorKind::PermissionDenied | ErrorKind::ResourceBusy => {
			Problem("Close Minecraft first. Windows doesn't let anyone change a file that the game has open.".to_owned())
		}
		ErrorKind::NotFound => Problem("This file is not there any more.".to_owned()),
		_ => Problem(format!("Could not change the file: {error}")),
	}
}

/// A name inside of an address.
fn encoded(name: &str) -> String {
	name.bytes().map(|byte| if byte.is_ascii_alphanumeric() || b"-_.".contains(&byte) { (byte as char).to_string() } else { format!("%{byte:02X}") }).collect()
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::catalog::tests::catalog;
	use crate::files::tests::Folder;
	use crate::jar::tests::write;

	fn jar(path: &Path, id: &str, version: &str, minecraft: &str) {
		let text = format!(r#"{{"id": "{id}", "version": "{version}", "name": "The {id}", "depends": {{"minecraft": "{minecraft}"}}}}"#);
		write(path, &[("fabric.mod.json", text.as_bytes())]);
	}

	fn names(own: &Own, kind: Kind) -> Vec<(String, bool)> {
		own.files(kind)
	}

	#[test]
	fn adds_switches_and_removes_mods() {
		let folder = Folder::new("own");
		let (game, removed, new) = (folder.0.join("games/1.21.11"), folder.0.join("removed"), folder.0.join("downloads"));
		let own = Own { game: "1.21.11".to_owned(), format: 75, folder: game.clone(), removed: removed.clone() };
		jar(&new.join("map 1.jar"), "xaerominimap", "1", "1.21.11");
		jar(&new.join("map-2.jar"), "xaerominimap", "2", "~1.20");
		assert_eq!(own.add_file(&new.join("map 1.jar")), Ok((Kind::Mod, "map 1.jar".to_owned(), "The xaerominimap".to_owned())));
		assert_eq!(names(&own, Kind::Mod), [("map 1.jar".to_owned(), true)]);
		let catalog = catalog();
		let [vulkan, sodium] = &catalog.games[1].drawers[..] else { panic!() };
		assert!(own.list(Kind::Mod, vulkan)[0].warning.as_ref().unwrap().contains("Can't run with vulkan"));
		let item = &own.list(Kind::Mod, sodium)[0];
		assert_eq!((item.warning.as_ref(), item.logo.as_deref(), item.version.as_deref()), (None, Some("/logo/1.21.11/mods/map%201.jar"), Some("1")));

		own.switch(sodium, Kind::Mod, "map 1.jar", false).unwrap();
		assert_eq!((names(&own, Kind::Mod), own.count()), (vec![("map 1.jar".to_owned(), false)], 0));
		assert_eq!(own.list(Kind::Mod, sodium)[0].name, "The xaerominimap");

		// A newer version takes the place of the older one, also if that was off.
		own.add_file(&new.join("map-2.jar")).unwrap();
		assert_eq!(names(&own, Kind::Mod), [("map-2.jar".to_owned(), true)]);
		assert!(own.list(Kind::Mod, sodium)[0].warning.as_ref().unwrap().contains("for Minecraft 1.20,"));

		own.remove(Kind::Mod, "map-2.jar").unwrap();
		assert!(names(&own, Kind::Mod).is_empty());
		own.put_back(Kind::Mod, "map-2.jar").unwrap();
		own.put_back(Kind::Mod, "map 1.jar").unwrap();
		assert_eq!(names(&own, Kind::Mod), [("map 1.jar".to_owned(), false), ("map-2.jar".to_owned(), true)]);
		assert!(own.put_back(Kind::Mod, "map-2.jar").is_err());
	}

	#[test]
	fn adds_packs_and_uses_them() {
		let folder = Folder::new("own-packs");
		let (game, removed) = (folder.0.join("game"), folder.0.join("removed"));
		let own = Own { game: "26.4.1".to_owned(), format: 104, folder: game.clone(), removed: removed.clone() };
		write(&folder.0.join("Blue.zip"), &[("pack.mcmeta", br#"{"pack": {"description": "Blue things", "pack_format": 75}}"#)]);
		write(&folder.0.join("Sun.zip"), &[("shaders/a.fsh", b"")]);
		assert_eq!(own.add_file(&folder.0.join("Blue.zip")), Ok((Kind::ResourcePack, "Blue.zip".to_owned(), "Blue".to_owned())));
		assert_eq!(own.add_file(&folder.0.join("Sun.zip")), Ok((Kind::Shader, "Sun.zip".to_owned(), "Sun".to_owned())));
		let catalog = catalog();
		let drawer = &catalog.games[0].drawers[0];
		own.switch(drawer, Kind::ResourcePack, "Blue.zip", true).unwrap();
		own.switch(drawer, Kind::Shader, "Sun.zip", true).unwrap();
		let pack = &own.list(Kind::ResourcePack, drawer)[0];
		assert_eq!((pack.name.as_str(), pack.text.as_deref(), pack.on), ("Blue", Some("Blue things"), true));
		assert!(own.list(Kind::Shader, drawer)[0].on);
		assert!(fs::read_to_string(game.join("options.txt")).unwrap().contains("incompatibleResourcePacks:[\"file/Blue.zip\"]"));
		own.switch(drawer, Kind::ResourcePack, "Blue.zip", false).unwrap();
		assert!(!own.list(Kind::ResourcePack, drawer)[0].on);
	}

	#[test]
	fn refuses_what_is_not_a_mod() {
		let folder = Folder::new("own-bad");
		let own = Own { game: "26.4.1".to_owned(), format: 104, folder: folder.0.join("game"), removed: folder.0.join("removed") };
		fs::write(folder.0.join("photo.png"), "x").unwrap();
		write(&folder.0.join("forge.jar"), &[("META-INF/mods.toml", b"")]);
		assert_eq!(own.add_file(&folder.0.join("photo.png")), Err(Problem("photo.png is not a mod, a resource pack or a shader pack.".to_owned())));
		assert_eq!(own.add_file(&folder.0.join("forge.jar")), Err(Problem("forge.jar is a mod for Forge. Get the one for Fabric.".to_owned())));
		assert!(own.path(Kind::Mod, "../a.jar").is_err() && own.switch(&catalog().games[0].drawers[0], Kind::Mod, "..\\a.jar", true).is_err());
	}
}
