//! What the player can do with mods, resource packs and shader packs: get them from Modrinth, keep them up to date, switch them on and
//! off, and find out before a start that one of them can't run.

use crate::app::{Added, App, DOWNLOADS};
use crate::catalog::{Drawer, Place};
use crate::games;
use crate::jar::{About, Jar, Kind};
use crate::modrinth::{self, Version};
use crate::mods::{self, Item, Own};
use crate::net::Unwatched;
use crate::packs;
use crate::problem::{Doing, Result, Trouble, WayOut, listed, problem};
use crate::projects::Project;
use serde::Serialize;
use serde_json::{Value, json};
use std::collections::{BTreeMap, BTreeSet};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::PoisonError;

/// An add-on that lets this mod run next to VulkanMod. VulkanClash.java knows it too.
const DISTANT_HORIZONS: (&str, &str) = ("distanthorizons", "dh-vulkanmod");

/// What came of adding something: the names of the others that it needs, or a question for the player.
#[derive(Debug, PartialEq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Got {
	With(Vec<String>),
	Trouble(Trouble),
}

/// Something from Modrinth that is downloaded, but not yet in the folder of a game.
struct Download {
	kind: Kind,
	/// What it is called there.
	title: Option<String>,
	version: Version,
	file: String,
	hash: String,
	path: PathBuf,
}

impl App {
	/// The player's own ones, then the ones that come with the client.
	pub fn installed(&self, game: &str, kind: Kind) -> Result<Vec<Item>> {
		let (own, drawer, settings) = (self.own(game)?, self.drawer(game)?, self.settings());
		let mut items = own.list(kind, drawer);
		for item in &mut items {
			let Some(project) = own.there(kind, &item.file).ok().and_then(|path| self.projects.of_file(&path)) else { continue };
			item.project = Some(project.id);
			if kind != Kind::Mod {
				item.name = project.name.unwrap_or(std::mem::take(&mut item.name));
				item.version = project.version;
			}
		}
		items.extend(mods::built_in(&own, drawer, kind, settings.off.get(game).unwrap_or(&BTreeSet::new()), &self.store));
		Ok(items)
	}

	/// Which of the player's files have a newer version, and what that is called.
	pub fn updates(&self, game: &str, kind: Kind) -> Result<BTreeMap<String, String>> {
		let own = self.own(game)?;
		let files: Vec<(String, String)> =
			own.files(kind).into_iter().filter_map(|(file, _)| Some((file.clone(), self.projects.hash(&own.there(kind, &file).ok()?)?))).collect();
		let unknown: Vec<String> = files.iter().map(|(_, hash)| hash).filter(|hash| self.projects.of(hash).is_none()).cloned().collect();
		if !unknown.is_empty() {
			self.projects.add(modrinth::versions(&self.net, &unknown)?.into_iter().map(|(hash, version)| (hash, Project::new(&version, None))));
		}
		let known: Vec<String> = files.iter().map(|(_, hash)| hash).filter(|hash| self.projects.of(hash).is_some()).cloned().collect();
		let newest = modrinth::newer(&self.net, game, kind, &known)?;
		let newer = |hash: &str| newest.get(hash).filter(|new| self.projects.of(hash).is_some_and(|old| new.date_published > old.date));
		Ok(files.iter().filter_map(|(file, hash)| Some((file.clone(), newer(hash)?.version_number.clone()))).collect())
	}

	pub fn update(&self, game: &str, kind: Kind, file: &str) -> Result<()> {
		let (own, drawer) = (self.own(game)?, self.drawer(game)?);
		let hash = own.there(kind, file).map(|path| self.projects.hash(&path))?;
		let newest = hash.map(|hash| Ok((modrinth::newer(&self.net, game, kind, std::slice::from_ref(&hash))?, hash))).transpose()?;
		let Some(version) = newest.and_then(|(mut all, hash)| all.remove(&hash)) else { return problem("There is no newer version.") };
		let on = own.files(kind).iter().any(|(name, on)| name == file && *on);
		let title = own.there(kind, file).ok().and_then(|path| self.projects.of_file(&path)).and_then(|project| project.name);
		let new = self.download(&own, drawer, kind, title, version)?;
		let _changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
		for one in &new[1..] {
			self.put(&own, one, None)?;
		}
		self.put(&own, &new[0], Some(file))?;
		match kind {
			Kind::Mod if !on => own.switch(drawer, kind, &new[0].file, false)?,
			Kind::Mod => {}
			Kind::ResourcePack => own.renamed(file, &new[0].file)?,
			Kind::Shader if packs::shader_pack(&own.folder, drawer).as_deref() == Some(file) => own.switch(drawer, kind, &new[0].file, true)?,
			Kind::Shader => {}
		}
		self.mods_changed();
		Ok(())
	}

	/// Gets something from Modrinth, with everything that it needs.
	pub fn add(&self, game: &str, kind: Kind, id: &str) -> Result<Got> {
		let (own, drawer) = (self.own(game)?, self.drawer(game)?);
		let comes_with = |drawer: &Drawer| drawer.mods.iter().any(|one| one.project() == Some(id) && matches!(one.folder, Place::Mods | Place::NoShaderMod));
		if let Some(other) = self.catalog.game(game)?.drawers.iter().find(|other| comes_with(other)).filter(|_| !comes_with(drawer)) {
			let title = format!("{} takes the place of {}", other.name, drawer.name);
			let text = format!("Only one of them can draw the game. {}", other.text);
			let calls = vec![("choose_drawer", json!({"game": game, "drawer": other.id}))];
			return Ok(Got::Trouble(Trouble { title, text, way_out: Some(WayOut { label: format!("Use {}", other.name), calls }) }));
		}
		let Some(version) = modrinth::newest(&self.net, game, kind, id)? else { return problem(format!("There is no version of this for Minecraft {game}.")) };
		let title = if kind == Kind::Mod { None } else { modrinth::projects(&self.net, &[id.to_owned()])?.pop().map(|project| project.title) };
		let new = self.download(&own, drawer, kind, title, version)?;
		let abouts: Vec<About> = new.iter().filter(|one| one.kind == Kind::Mod).filter_map(|one| Jar::open(&one.path).ok()?.about().ok()).collect();
		if let Some(trouble) = self.clash(game, drawer, &abouts.iter().collect::<Vec<_>>(), "add", ("add", json!({"game": game, "kind": kind, "id": id}))) {
			return Ok(Got::Trouble(trouble));
		}
		let _changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
		let names = new.iter().map(|one| self.put(&own, one, None)).collect::<Result<Vec<String>>>()?;
		self.start_with(&own, drawer, kind, &new[0].file)?;
		self.mods_changed();
		Ok(Got::With(names[1..].to_vec()))
	}

	/// Downloads a version and everything that it needs and that isn't there yet. The first one in the list is the version itself.
	fn download(&self, own: &Own, drawer: &Drawer, kind: Kind, title: Option<String>, version: Version) -> Result<Vec<Download>> {
		let mut there: BTreeSet<String> = drawer.mods.iter().filter_map(|one| one.project()).map(str::to_owned).collect();
		for (file, _) in own.files(Kind::Mod) {
			let project = own.there(Kind::Mod, &file).ok().and_then(|path| self.projects.of_file(&path));
			there.extend(project.map(|project| project.id));
		}
		let mut wanted = vec![(kind, title, version)];
		let mut next = 0;
		while let Some((_, _, version)) = wanted.get(next) {
			next += 1;
			there.insert(version.project_id.clone());
			let mut needed = version.needs(&self.net)?;
			needed.retain(|id| !there.contains(id));
			for project in modrinth::projects(&self.net, &needed)? {
				let Some(kind) = project.kind() else { continue };
				let Some(version) = modrinth::newest(&self.net, &own.game, kind, &project.id)? else {
					return problem(format!("This needs {}, which is not there for Minecraft {} yet.", project.title, own.game));
				};
				there.insert(project.id);
				wanted.push((kind, Some(project.title), version));
			}
		}
		let new = wanted.into_iter().map(|(kind, title, version)| {
			let (file, remote) = version.file(kind)?;
			let (file, path) = (file.to_owned(), self.data.join(DOWNLOADS).join(&remote.sha512[..remote.sha512.len().min(16)]).join(file));
			Ok((Download { kind, title, file, hash: remote.sha512.clone(), path: path.clone(), version }, (remote, path)))
		});
		let (new, files): (Vec<Download>, Vec<_>) = new.collect::<Result<Vec<_>>>()?.into_iter().unzip();
		self.net.files(&files, &Unwatched)?;
		Ok(new)
	}

	/// Puts a download into the game's folder. Other versions of it go away.
	fn put(&self, own: &Own, new: &Download, older: Option<&str>) -> Result<String> {
		self.projects.add([(new.hash.clone(), Project::new(&new.version, new.title.clone()))]);
		let same = |file: &String| {
			own.there(new.kind, file).ok().and_then(|path| self.projects.of_file(&path)).is_some_and(|project| project.id == new.version.project_id)
		};
		let older = older.map(str::to_owned).or_else(|| own.files(new.kind).into_iter().map(|(file, _)| file).find(same));
		let name = own.add(new.kind, &new.path, &new.file, older.as_deref())?;
		let _ = new.path.parent().map(fs::remove_dir_all);
		Ok(name)
	}

	/// Uses a new resource pack or shader pack right away. Who gets a shader pack wants to see it, so shaders go on too.
	fn start_with(&self, own: &Own, drawer: &Drawer, kind: Kind, file: &str) -> Result<()> {
		if kind == Kind::Shader {
			games::set_shaders(&own.folder, drawer, true).doing("Could not turn shaders on")?;
		}
		if kind == Kind::Mod { Ok(()) } else { own.switch(drawer, kind, file, true) }
	}

	pub fn turn_shaders(&self, game: &str, on: bool) -> Result<()> {
		let (own, drawer) = (self.own(game)?, self.drawer(game)?);
		let _changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
		games::set_shaders(&own.folder, drawer, on).doing("Could not change the game's settings")?;
		self.mods_changed();
		Ok(())
	}

	/// For files that the player dropped into the window or picked.
	pub fn add_files(&self, game: &str, files: &[PathBuf]) -> Result<()> {
		let (own, drawer) = (self.own(game)?, self.drawer(game)?);
		let mut added = Added { game: own.game.clone(), kind: None, names: vec![], problems: vec![] };
		let changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
		for file in files {
			match own.add_file(file).and_then(|(kind, file, name)| self.start_with(&own, drawer, kind, &file).map(|()| (kind, name))) {
				Ok((kind, name)) => {
					added.kind.get_or_insert(kind);
					added.names.push(name);
				}
				Err(problem) => added.problems.push(problem.0),
			}
		}
		drop(changing);
		self.show_added(added);
		Ok(())
	}

	/// Lets the player choose files with the window that Windows has for that.
	pub fn pick_files(&self, game: &str) -> Result<()> {
		match crate::system::pick("Add mods, resource packs or shader packs", "Mods and packs", &["jar", "zip"], true) {
			Some(files) => self.add_files(game, &files),
			None => Ok(()),
		}
	}

	pub fn switch(&self, game: &str, kind: Kind, file: &str, on: bool) -> Result<()> {
		let (own, drawer) = (self.own(game)?, self.drawer(game)?);
		if kind == Kind::Mod && drawer.mods.iter().any(|one| one.slug == file && !one.fixed) {
			self.change_settings(|settings| {
				let off = settings.off.entry(game.to_owned()).or_default();
				if on {
					off.remove(file)
				} else {
					off.insert(file.to_owned())
				};
			})?;
		} else {
			let _changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
			if kind == Kind::Shader && on {
				self.start_with(&own, drawer, kind, file)?;
			} else {
				own.switch(drawer, kind, file, on)?;
			}
		}
		self.mods_changed();
		Ok(())
	}

	pub fn remove(&self, game: &str, kind: Kind, file: &str) -> Result<()> {
		let own = self.own(game)?;
		let _changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
		own.remove(kind, file)?;
		self.mods_changed();
		Ok(())
	}

	pub fn put_back(&self, game: &str, kind: Kind, file: &str) -> Result<()> {
		let own = self.own(game)?;
		let _changing = self.changing.lock().unwrap_or_else(PoisonError::into_inner);
		own.put_back(kind, file)?;
		self.mods_changed();
		Ok(())
	}

	/// The picture of something that is installed. The place is the name of its folder, or "client" for what comes with the client.
	pub fn logo(&self, game: &str, place: &str, file: &str) -> Option<Vec<u8>> {
		let path: PathBuf = if place == "client" {
			self.store.path(self.drawer(game).ok()?.mods.iter().find(|one| one.slug == file)?)
		} else {
			let kind = Kind::ALL.into_iter().find(|kind| kind.folder() == place)?;
			self.own(game).ok()?.there(kind, file).ok()?
		};
		Jar::open(&path).ok()?.logo()
	}

	/// Finds mods that would keep the game from starting. The mod loader finds them too, but only after the start, and it can't help.
	pub fn look_at_mods(&self, own: &Own, drawer: &Drawer) -> Option<Trouble> {
		let abouts = own.abouts();
		let play = || ("play", json!({"game": own.game}));
		if let Some(trouble) = self.clash(&own.game, drawer, &abouts.iter().map(|(_, about)| about).collect::<Vec<_>>(), "play", play()) {
			return Some(trouble);
		}
		if let Some((name, one)) = self.shaders_refuse(own, drawer, &abouts) {
			let text = format!("Shaders need {one}, and the two can't run together.");
			let calls = vec![("shaders", json!({"game": own.game, "on": false})), play()];
			return Some(Trouble {
				title: format!("{name} can't run with shaders"),
				text,
				way_out: Some(WayOut { label: "Play without shaders".to_owned(), calls }),
			});
		}
		let others: Vec<(&String, &About, String)> = abouts.iter().filter_map(|(file, about)| Some((file, about, about.other_minecraft(&own.game)?))).collect();
		let (_, _, version) = others.first()?;
		let names = names(others.iter().map(|(_, about, _)| *about));
		let (title, text, label) = if others.len() == 1 {
			(format!("{names} is for another Minecraft"), format!("It is made for {version}. The game can't start with it."), "Switch it off and play")
		} else {
			("Some mods are for another Minecraft".to_owned(), format!("The game can't start with {names}."), "Switch them off and play")
		};
		let off = others.iter().map(|(file, _, _)| ("switch", json!({"game": own.game, "kind": Kind::Mod, "file": file, "on": false})));
		Some(Trouble { title, text, way_out: Some(WayOut { label: label.to_owned(), calls: off.chain([play()]).collect() }) })
	}

	/// The names of one of the player's mods and of a mod for shaders that would keep the game from starting together.
	fn shaders_refuse(&self, own: &Own, drawer: &Drawer, abouts: &[(String, About)]) -> Option<(String, String)> {
		if !games::has_shaders(&own.folder) {
			return None;
		}
		let coming =
			drawer.mods.iter().filter(|one| one.folder == Place::ShaderMod).filter_map(|one| Some((one, Jar::open(&self.store.path(one)).ok()?.about().ok()?)));
		coming.into_iter().find_map(|(one, mod_for_shaders)| {
			let (_, about) = abouts.iter().find(|(_, about)| about.refuses(&mod_for_shaders))?;
			Some((about.name.clone().unwrap_or(about.id.clone()), one.name.clone()))
		})
	}

	/// Some mods can't run with VulkanMod. Offers what they can run with, and then goes on with what the player wanted to do.
	fn clash(&self, game: &str, drawer: &Drawer, mods: &[&About], then: &str, call: (&'static str, Value)) -> Option<Trouble> {
		let helped = mods.iter().any(|about| about.id == DISTANT_HORIZONS.1);
		let clashing = |drawer: &Drawer| -> Vec<&About> {
			let all = mods.iter().filter(|about| about.clash(drawer) && !(helped && about.id == DISTANT_HORIZONS.0));
			all.copied().collect()
		};
		let there = clashing(drawer);
		if there.is_empty() {
			return None;
		}
		let one = there.len() == 1;
		let title = format!("{} can't run with {}", names(there.iter().copied()), drawer.name);
		let Some(other) = self.catalog.game(game).ok()?.drawers.iter().find(|other| clashing(other).is_empty()) else {
			let text = format!("Take {} out of your mods to play.", if one { "it" } else { "them" });
			return Some(Trouble { title, text, way_out: None });
		};
		let text = format!(
			"{} with {}, which can draw the game too. You can go back to {} at any time in the settings.",
			if one { "It runs" } else { "They run" },
			other.name,
			drawer.name
		);
		let calls = vec![("choose_drawer", json!({"game": game, "drawer": other.id})), call];
		Some(Trouble { title, text, way_out: Some(WayOut { label: format!("Use {} and {then}", other.name), calls }) })
	}
}

fn names<'a>(mods: impl Iterator<Item = &'a About>) -> String {
	listed(mods.map(|about| about.name.as_deref().unwrap_or(&about.id)).collect())
}

/// Opens the folder of a kind of thing, which may not be there yet.
pub fn open_folder(folder: &Path) -> Result<()> {
	fs::create_dir_all(folder).doing("Could not make a folder")?;
	crate::system::open(folder).doing("Could not open the folder")
}
