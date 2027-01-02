//! What the client is made of: its mods for each version of Minecraft, and how to start them. package.py makes this file.

use crate::files::safe_name;
use crate::net::Remote;
use crate::problem::{Doing, Result, problem};
use serde::Deserialize;
use std::collections::BTreeMap;
use std::fs;
use std::path::Path;

pub const FILE: &str = "catalog.json";

#[derive(Debug, Deserialize)]
pub struct Catalog {
	pub games: Vec<Game>,
}

#[derive(Debug, Deserialize)]
pub struct Game {
	/// The version of Minecraft.
	pub id: String,
	/// The number that resource packs for this version have.
	pub resource_format: u64,
	pub java_options: String,
	/// The ways to draw the game. The first one is the usual one.
	pub drawers: Vec<Drawer>,
}

#[derive(Debug, Deserialize)]
pub struct Drawer {
	pub id: String,
	pub name: String,
	/// For people who choose between them.
	pub text: String,
	/// The version of the mod loader, Fabric.
	pub loader: String,
	pub mods: Vec<Managed>,
	/// Our starting settings for these mods, by file name. A file that is there already stays as it is.
	pub config: BTreeMap<String, String>,
	/// The ids of mods that crash with this drawer, and their names.
	pub clashes: BTreeMap<String, String>,
}

/// A mod, or a shader pack, that comes with the client.
#[derive(Clone, Debug, Deserialize)]
pub struct Managed {
	pub slug: String,
	pub name: String,
	pub version: String,
	pub folder: Place,
	pub filename: String,
	/// Without one, the file came with the launcher.
	pub url: Option<String>,
	pub size: u64,
	pub sha512: String,
	/// Whether the client can't do without it.
	pub fixed: bool,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq)]
#[serde(rename_all = "kebab-case")]
pub enum Place {
	Mods,
	/// Only for games with shaders. The player turns them on in the game.
	ShaderMod,
	/// Only for games without shaders. VulkanMod is there on 1.21.11, because it can't run shader packs.
	NoShaderMod,
	Shaderpacks,
}

const SOURCES: [&str; 2] = ["https://cdn.modrinth.com/data/", "https://github.com/peek-chungus/magma-client/releases/download/"];

impl Catalog {
	pub fn read(path: &Path) -> Result<Catalog> {
		let text = fs::read_to_string(path).doing("The launcher is not whole. Install it again")?;
		let catalog: Catalog = serde_json::from_str(&text).doing("The launcher is not whole. Install it again")?;
		catalog.check()?;
		Ok(catalog)
	}

	/// These names become files and folders, so a wrong one has to stop here.
	fn check(&self) -> Result<()> {
		let mut names = self.games.iter().flat_map(|game| {
			let inside = game.drawers.iter().flat_map(|drawer| {
				let mods = drawer.mods.iter().flat_map(|one| [&one.slug, &one.filename]);
				mods.chain(drawer.config.keys()).chain([&drawer.id, &drawer.loader])
			});
			inside.chain([&game.id])
		});
		let mut urls = self.games.iter().flat_map(|game| &game.drawers).flat_map(|drawer| &drawer.mods).filter_map(|one| one.url.as_deref());
		let whole = !self.games.is_empty() && self.games.iter().all(|game| !game.drawers.is_empty());
		if !whole || !names.all(|name| safe_name(name)) || !urls.all(|url| SOURCES.iter().any(|source| url.starts_with(source))) {
			return problem("The launcher's list of mods is not right. Install the launcher again.");
		}
		Ok(())
	}

	pub fn game(&self, id: &str) -> Result<&Game> {
		self.games.iter().find(|game| game.id == id).map_or_else(|| problem(format!("There is no Minecraft {id} here.")), Ok)
	}
}

impl Game {
	/// The drawer with this id, or the usual one.
	pub fn drawer(&self, id: Option<&String>) -> &Drawer {
		self.drawers.iter().find(|drawer| Some(&drawer.id) == id).unwrap_or(&self.drawers[0])
	}
}

impl Managed {
	/// The number that Modrinth knows it by.
	pub fn project(&self) -> Option<&str> {
		self.url.as_deref()?.strip_prefix(SOURCES[0])?.split('/').next()
	}

	pub fn remote(&self) -> Remote {
		Remote { url: self.url.clone().unwrap_or_default(), size: self.size, sha512: self.sha512.clone() }
	}
}

#[cfg(test)]
pub mod tests {
	use super::*;

	pub fn catalog() -> Catalog {
		let one = |slug: &str, folder: &str, url: Option<&str>| {
			serde_json::json!({"slug": slug, "name": slug, "version": "1", "folder": folder, "filename": format!("{slug}.jar"), "url": url, "size": 1, "sha512": "", "fixed": false})
		};
		let drawer = |id: &str| {
			serde_json::json!({"id": id, "name": id, "text": "", "loader": "0.20.1", "config": {"iris.properties": "a=b"},
			"clashes": if id == "vulkan" { serde_json::json!({"xaerominimap": "Xaero's Minimap"}) } else { serde_json::json!({}) },
			"mods": [one("pneumono", "mods", None), one(id, "mods", Some("https://cdn.modrinth.com/data/AANobbMI/versions/x/a.jar"))]})
		};
		serde_json::from_value(serde_json::json!({"games": [
			{"id": "26.4.1", "resource_format": 104, "java_options": "-XX:+UseZGC", "drawers": [drawer("sodium")]},
			{"id": "1.21.11", "resource_format": 75, "java_options": "-XX:+UseZGC", "drawers": [drawer("vulkan"), drawer("sodium")]},
		]}))
		.unwrap()
	}

	#[test]
	fn checks_names_and_addresses() {
		assert_eq!(catalog().check(), Ok(()));
		for spoil in [
			|one: &mut Managed| one.filename = "../a.jar".to_owned(),
			|one: &mut Managed| one.url = Some("http://cdn.modrinth.com/data/a.jar".to_owned()),
			|one: &mut Managed| one.url = Some("https://example.com/a.jar".to_owned()),
		] {
			let mut catalog = catalog();
			spoil(&mut catalog.games[1].drawers[0].mods[0]);
			assert!(catalog.check().is_err());
		}
	}

	#[test]
	fn finds_drawers_and_projects() {
		let catalog = catalog();
		let game = catalog.game("1.21.11").unwrap();
		assert_eq!(game.drawer(None).id, "vulkan");
		assert_eq!(game.drawer(Some(&"sodium".to_owned())).id, "sodium");
		assert_eq!(game.drawer(Some(&"gone".to_owned())).id, "vulkan");
		assert_eq!(game.drawers[0].mods[1].project(), Some("AANobbMI"));
		assert_eq!(game.drawers[0].mods[0].project(), None);
		assert!(catalog.game("1.8.9").is_err());
	}
}
