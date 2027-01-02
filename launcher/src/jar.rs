//! Looks into mods, resource packs and shader packs, to say what they are and whether they can run.

use crate::catalog::Drawer;
use crate::problem::{Problem, Result, problem};
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use std::cmp::Ordering;
use std::fs::{self, File};
use std::io::{BufReader, Read};
use std::path::Path;
use zip::ZipArchive;

const MOST_TEXT: u64 = 1 << 20;
const MOST_PICTURE: u64 = 8 << 20;

/// What a mod says about itself, in its fabric.mod.json.
#[derive(Debug, Default, Deserialize)]
#[serde(default)]
pub struct About {
	pub id: String,
	pub name: Option<String>,
	pub version: String,
	pub description: Option<String>,
	authors: Vec<Value>,
	icon: Value,
	depends: Map<String, Value>,
	breaks: Map<String, Value>,
}

#[derive(Clone, Copy, Debug, Default, Deserialize, Eq, Ord, PartialEq, PartialOrd, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Kind {
	#[default]
	Mod,
	ResourcePack,
	Shader,
}

impl Kind {
	pub const ALL: [Kind; 3] = [Kind::Mod, Kind::ResourcePack, Kind::Shader];

	/// In the folder of the game.
	pub fn folder(self) -> &'static str {
		match self {
			Kind::Mod => "mods",
			Kind::ResourcePack => "resourcepacks",
			Kind::Shader => "shaderpacks",
		}
	}

	pub fn ending(self) -> &'static str {
		if self == Kind::Mod { ".jar" } else { ".zip" }
	}
}

pub struct Jar(ZipArchive<BufReader<File>>);

impl Jar {
	pub fn open(path: &Path) -> Result<Jar> {
		let file = File::open(path).map_err(|error| Problem(format!("Can't open this file: {error}")))?;
		ZipArchive::new(BufReader::new(file)).map(Jar).map_err(|_| Problem("This file is damaged. Remove it and add it again.".to_owned()))
	}

	/// A file in it, unless it is suspiciously big. A small zip file can hold gigabytes.
	fn read(&mut self, name: &str, most: u64) -> Option<Vec<u8>> {
		let mut bytes = Vec::new();
		self.0.by_name(name).ok()?.take(most + 1).read_to_end(&mut bytes).ok()?;
		(bytes.len() as u64 <= most).then_some(bytes)
	}

	fn has(&mut self, name: &str) -> bool {
		self.0.index_for_name(name).is_some()
	}

	/// What kind of file this is, or why nobody can use it here.
	pub fn kind(&mut self) -> Result<Kind> {
		if self.has("fabric.mod.json") {
			Ok(Kind::Mod)
		} else if self.has("pack.mcmeta") && !self.has("META-INF/MANIFEST.MF") {
			Ok(Kind::ResourcePack)
		} else if self.0.file_names().flatten().any(|name| name.starts_with("shaders/") || name.contains("/shaders/")) {
			Ok(Kind::Shader)
		} else if self.has("modrinth.index.json") || self.has("manifest.json") {
			problem("is a whole modpack. This launcher only adds single mods.")
		} else {
			self.other_loader()
		}
	}

	fn other_loader<T>(&mut self) -> Result<T> {
		let loaders = [("META-INF/neoforge.mods.toml", "NeoForge"), ("META-INF/mods.toml", "Forge"), ("mcmod.info", "Forge"), ("quilt.mod.json", "Quilt")];
		match loaders.iter().find(|(file, _)| self.has(file)) {
			Some((_, loader)) => problem(format!("is a mod for {loader}. Get the one for Fabric.")),
			None => problem("is not a mod, a resource pack or a shader pack."),
		}
	}

	pub fn about(&mut self) -> Result<About> {
		match self.read("fabric.mod.json", MOST_TEXT) {
			Some(text) => About::read(&text),
			None => self.other_loader(),
		}
	}

	/// The picture of a mod or a resource pack, always a PNG.
	pub fn logo(&mut self) -> Option<Vec<u8>> {
		let name = match self.about() {
			Ok(about) => about.logo()?,
			Err(_) => "pack.png".to_owned(),
		};
		self.read(&name, MOST_PICTURE).filter(|bytes| bytes.starts_with(b"\x89PNG"))
	}
}

/// What a resource pack says about itself. The game also takes packs that are folders.
pub struct Pack(Value);

impl Pack {
	pub fn read(path: &Path) -> Option<Pack> {
		let text = if path.is_dir() { fs::read(path.join("pack.mcmeta")).ok()? } else { Jar::open(path).ok()?.read("pack.mcmeta", MOST_TEXT)? };
		serde_json::from_slice::<Value>(&tidy(&text)).ok().map(|mut about| Pack(about["pack"].take()))
	}

	pub fn text(&self) -> Option<String> {
		let text = plain_text(&self.0["description"]);
		(!text.trim().is_empty()).then(|| text.trim().to_owned())
	}

	/// Whether it is made for a game with this format. A format is one number or, since 1.21.9, also two: [104, 1].
	pub fn fits(&self, format: u64) -> bool {
		let number =
			|value: &Value, minor| value.as_u64().map(|major| (major, minor)).or_else(|| Some((value[0].as_u64()?, value[1].as_u64().unwrap_or(minor))));
		let range = |least: &Value, most: &Value| Some((number(least, 0)?, number(most, u64::MAX)?));
		let (several, one) = (&self.0["supported_formats"], &self.0["pack_format"]);
		let range = range(&self.0["min_format"], &self.0["max_format"])
			.or_else(|| range(&several["min_inclusive"], &several["max_inclusive"]))
			.or_else(|| range(&several[0], &several[1]))
			.or_else(|| range(several, several))
			.or_else(|| range(one, one));
		range.is_some_and(|(least, most)| least <= (format, 0) && (format, 0) <= most)
	}
}

impl About {
	fn read(text: &[u8]) -> Result<About> {
		serde_json::from_slice(&tidy(text)).map_err(|error| {
			crate::log::write(&format!("Can't read a fabric.mod.json: {error}"));
			Problem("This mod doesn't say what it is.".to_owned())
		})
	}

	pub fn author(&self) -> Option<String> {
		let names: Vec<&str> = self.authors.iter().filter_map(|author| author.as_str().or_else(|| author["name"].as_str())).collect();
		(!names.is_empty()).then(|| names.join(", "))
	}

	/// One picture, or one for each size. Then this takes the smallest one that still looks sharp in our list.
	fn logo(&self) -> Option<String> {
		let name = match &self.icon {
			Value::String(name) => name,
			Value::Object(sizes) => {
				let mut sizes: Vec<(u32, &str)> = sizes.iter().filter_map(|(size, name)| Some((size.parse().ok()?, name.as_str()?))).collect();
				sizes.sort_unstable();
				sizes.iter().find(|(size, _)| *size >= 64).or(sizes.last())?.1
			}
			_ => return None,
		};
		Some(name.trim_start_matches("./").trim_start_matches('/').to_owned())
	}

	/// Which versions of Minecraft it is for, if this is not one of them.
	pub fn other_minecraft(&self, minecraft: &str) -> Option<String> {
		let wanted = texts(self.depends.get("minecraft")?);
		(!wanted.is_empty() && wanted.iter().all(|one| fits(one, minecraft) == Some(false)))
			.then(|| wanted.iter().map(|one| spoken(one)).collect::<Vec<_>>().join(" or "))
	}

	/// Whether one of the two says that it can't run together with the other one.
	pub fn refuses(&self, other: &About) -> bool {
		let breaks = |one: &About, other: &About| {
			one.breaks.get(&other.id).is_some_and(|wanted| texts(wanted).iter().any(|wanted| fits(wanted, &other.version) == Some(true)))
		};
		breaks(self, other) || breaks(other, self)
	}

	/// Whether it can't run with what draws the game. VulkanMod can't run together with Sodium, so neither with a mod that needs that,
	/// and the other way round. Some others were tried and crash, and the pack has a list of them.
	pub fn clash(&self, drawer: &Drawer) -> bool {
		let needs = |mods: &[&str]| mods.iter().any(|one| self.id == *one || self.depends.contains_key(*one));
		let wrong = if drawer.id == "vulkan" { needs(&["sodium", "iris"]) || self.breaks.contains_key("vulkanmod") } else { needs(&["vulkanmod"]) };
		wrong || drawer.clashes.contains_key(&self.id)
	}
}

/// Some mods have line breaks inside of their texts. That is not allowed in JSON, but the mod loader takes it.
fn tidy(text: &[u8]) -> Vec<u8> {
	let text = text.strip_prefix(b"\xef\xbb\xbf").unwrap_or(text);
	text.iter().map(|&byte| if byte < b' ' { b' ' } else { byte }).collect()
}

fn texts(value: &Value) -> Vec<&str> {
	match value {
		Value::String(text) => vec![text],
		Value::Array(all) => all.iter().filter_map(Value::as_str).collect(),
		_ => vec![],
	}
}

/// The game's own texts can be made of parts, and have "§" with a letter for colors.
fn plain_text(value: &Value) -> String {
	fn add(value: &Value, plain: &mut String) {
		match value {
			Value::String(text) => {
				let mut letters = text.chars();
				while let Some(letter) = letters.next() {
					if letter == '§' {
						letters.next();
					} else {
						plain.push(letter);
					}
				}
			}
			Value::Array(parts) => parts.iter().for_each(|part| add(part, plain)),
			Value::Object(part) => {
				let text = ["text", "translate", "fallback"].iter().find_map(|key| part.get(*key));
				text.into_iter().chain(part.get("extra")).for_each(|part| add(part, plain));
			}
			_ => {}
		}
	}
	let mut plain = String::new();
	add(value, &mut plain);
	plain
}

/// Whether a version is one that a mod asks for, for example ">=1.21 <1.22" or "~1.21.11". Nothing if one of the two is unusual.
fn fits(wanted: &str, version: &str) -> Option<bool> {
	let (have, have_early) = early(version);
	let have = numbers(have)?;
	let mut good = true;
	for (sign, version) in rules(wanted) {
		if version == "*" {
			continue;
		}
		let (version, early) = early(version);
		let any = version.split('.').position(|part| matches!(part, "x" | "X" | "*"));
		let want = match any {
			Some(0) => continue,
			Some(count) => numbers(&version.split('.').take(count).collect::<Vec<_>>().join("."))?,
			None => numbers(version)?,
		};
		let mut order = compare(&have, &want);
		if order == Ordering::Equal {
			order = early.cmp(&have_early);
		}
		let same = |count: usize| (0..count).all(|i| have.get(i).unwrap_or(&0) == want.get(i).unwrap_or(&0));
		good &= match (sign, any) {
			("" | "=", Some(count)) => same(count),
			("" | "=", None) => order == Ordering::Equal,
			(">=", _) => order != Ordering::Less,
			(">", _) => order == Ordering::Greater,
			("<=", _) => order != Ordering::Greater,
			("<", _) => order == Ordering::Less,
			("~", _) => order != Ordering::Less && same(2),
			("^", _) => order != Ordering::Less && same(1),
			_ => return None,
		};
	}
	Some(good)
}

/// The parts of ">=1.21 <1.22", with their signs.
fn rules(wanted: &str) -> impl Iterator<Item = (&str, &str)> {
	wanted.split_whitespace().map(|one| one.split_at(one.find(|letter: char| !"<>=^~".contains(letter)).unwrap_or(one.len())))
}

/// The same for people: "1.21 or newer, but older than 1.22"
fn spoken(wanted: &str) -> String {
	let parts = rules(wanted).map(|(sign, version)| {
		let version = early(version).0.trim_end_matches(['x', 'X', '*', '.']);
		match sign {
			">=" => format!("{version} or newer"),
			">" => format!("newer than {version}"),
			"<=" => format!("{version} or older"),
			"<" => format!("older than {version}"),
			_ => version.to_owned(),
		}
	});
	parts.collect::<Vec<_>>().join(", but ")
}

/// "1.21-" and "1.21-beta.1" are a little older than 1.21, and everything after a "+" doesn't count.
fn early(version: &str) -> (&str, bool) {
	let version = version.split('+').next().unwrap_or_default();
	version.split_once('-').map_or((version, false), |(version, _)| (version, true))
}

fn numbers(version: &str) -> Option<Vec<u32>> {
	version.split('.').map(|part| part.parse().ok()).collect()
}

fn compare(one: &[u32], other: &[u32]) -> Ordering {
	(0..one.len().max(other.len())).map(|i| one.get(i).unwrap_or(&0).cmp(other.get(i).unwrap_or(&0))).find(|order| order.is_ne()).unwrap_or(Ordering::Equal)
}

#[cfg(test)]
pub mod tests {
	use super::*;
	use crate::catalog::tests::catalog;
	use crate::files::tests::Folder;
	use std::io::Write;
	use zip::write::{SimpleFileOptions, ZipWriter};

	pub fn write(path: &Path, files: &[(&str, &[u8])]) {
		std::fs::create_dir_all(path.parent().unwrap()).unwrap();
		let mut zip = ZipWriter::new(File::create(path).unwrap());
		for (name, bytes) in files {
			zip.start_file(*name, SimpleFileOptions::default()).unwrap();
			zip.write_all(bytes).unwrap();
		}
		zip.finish().unwrap();
	}

	#[test]
	fn versions_of_minecraft() {
		for (wanted, minecraft, answer) in [
			("*", "26.4.1", true),
			("1.21.11", "1.21.11", true),
			("=1.21.11", "1.21.11", true),
			("1.21.1", "1.21.11", false),
			(">=1.21 <1.22", "1.21.11", true),
			(">=1.21.2 <=1.21.10", "1.21.11", false),
			("~1.21.10", "1.21.11", true),
			("~1.21", "1.21.11", true),
			("~1.20.1", "1.21.11", false),
			("^1.21.1", "1.21.11", true),
			("^26.1", "26.4.1", true),
			("~26.4-", "26.4.1", true),
			(">=26.4-rc.1", "26.4.1", true),
			(">=26.4.1-", "26.4.1", true),
			("<26.4.1", "26.4.1", false),
			("1.21.x", "1.21.11", true),
			("1.20.x", "1.21.11", false),
			("26.x", "26.4.1", true),
			(">26.4", "26.4.1", true),
		] {
			assert_eq!(fits(wanted, minecraft), Some(answer), "{wanted} for {minecraft}");
		}
		assert_eq!(fits("25w14a", "26.4.1"), None);
		assert_eq!(
			[">=26.4-", ">1.21.10 <26.1.0", "1.20.x", "~1.20.1"].map(spoken),
			["26.4 or newer", "newer than 1.21.10, but older than 26.1.0", "1.20", "1.20.1"]
		);
		for (wanted, version, answer) in [
			("<0.8", "0.8.15+mc1.21.11", false),
			("<=0.8.15", "0.8.15+mc1.21.11", true),
			(">=0.9.4", "0.9.4-beta.2+mc26.4", false),
			("<0.9.4", "0.9.4-beta.2", true),
		] {
			assert_eq!(fits(wanted, version), Some(answer), "{wanted} for {version}");
		}
	}

	#[test]
	fn reads_what_mods_say() {
		let folder = Folder::new("jar");
		let path = folder.0.join("a.jar");
		let text = b"\xef\xbb\xbf{\"schemaVersion\": 1, \"id\": \"a\", \"version\": \"1.0\", \"name\": \"A mod\", \"description\": \"Two\nlines\",
			\"authors\": [\"Ann\", {\"name\": \"Ben\", \"contact\": {}}], \"icon\": {\"16\": \"s.png\", \"128\": \"/assets/l.png\", \"512\": \"xl.png\"},
			\"depends\": {\"minecraft\": [\"1.21.10\", \"~1.20\"], \"iris\": \"*\"}}";
		write(&path, &[("fabric.mod.json", text), ("assets/l.png", b"\x89PNG picture"), ("pack.mcmeta", b"{}")]);
		let mut jar = Jar::open(&path).unwrap();
		assert_eq!(jar.kind(), Ok(Kind::Mod));
		assert_eq!(jar.logo().unwrap(), b"\x89PNG picture");
		let about = jar.about().unwrap();
		assert_eq!((about.id.as_str(), about.name.as_deref(), about.description.as_deref()), ("a", Some("A mod"), Some("Two lines")));
		assert_eq!(about.author().unwrap(), "Ann, Ben");
		assert_eq!(about.other_minecraft("1.21.11").unwrap(), "1.21.10 or 1.20");
		assert_eq!(about.other_minecraft("1.20.4"), None);
		let catalog = catalog();
		let [vulkan, sodium] = &catalog.games[1].drawers[..] else { panic!() };
		assert!(about.clash(vulkan) && !about.clash(sodium));

		let say = |text: &str| About::read(text.as_bytes()).unwrap();
		let vulkanmod = say(r#"{"id": "vulkanmod", "version": "0.6.8"}"#);
		assert!(!vulkanmod.clash(vulkan) && vulkanmod.clash(sodium));
		let culling = say(r#"{"id": "culling", "version": "1.6.0", "breaks": {"sodium": ["<0.8", "=0.8.15"]}}"#);
		assert!(culling.refuses(&say(r#"{"id": "sodium", "version": "0.8.15+mc1.21.11"}"#)));
		assert!(say(r#"{"id": "sodium", "version": "0.7.1+mc1.21.10"}"#).refuses(&culling));
		assert!(!culling.refuses(&say(r#"{"id": "sodium", "version": "0.9.4+mc26.4"}"#)) && !culling.refuses(&about));
	}

	#[test]
	fn tells_files_apart() {
		let folder = Folder::new("kinds");
		let path = folder.0.join("a.zip");
		let kind = |files: &[(&str, &[u8])]| {
			write(&path, files);
			Jar::open(&path).unwrap().kind().map_err(|problem| problem.0)
		};
		assert_eq!(kind(&[("pack.mcmeta", b"{}"), ("assets/a.png", b"")]), Ok(Kind::ResourcePack));
		assert_eq!(kind(&[("shaders/final.fsh", b"")]), Ok(Kind::Shader));
		assert_eq!(kind(&[("Pack v1/shaders/final.fsh", b"")]), Ok(Kind::Shader));
		assert!(kind(&[("META-INF/MANIFEST.MF", b""), ("META-INF/mods.toml", b""), ("pack.mcmeta", b"{}")]).unwrap_err().contains("Forge"));
		assert!(kind(&[("modrinth.index.json", b"{}")]).unwrap_err().contains("modpack"));
		assert!(kind(&[("photo.png", b"")]).unwrap_err().contains("not a mod"));
		std::fs::write(&path, [0; 50]).unwrap();
		assert!(Jar::open(&path).is_err());
	}

	#[test]
	fn texts_of_resource_packs() {
		let folder = Folder::new("pack-text");
		let path = folder.0.join("a.zip");
		let text = |text: &str| {
			write(&path, &[("pack.mcmeta", format!("{{\"pack\": {{\"pack_format\": 75, \"description\": {text}}}}}").as_bytes())]);
			Pack::read(&path).unwrap().text()
		};
		assert_eq!(text("\"§6Gold§r and §lbold§\"").unwrap(), "Gold and bold");
		assert_eq!(text("[\"One \", {\"text\": \"two\", \"color\": \"red\", \"extra\": [{\"text\": \" three\"}]}]").unwrap(), "One two three");
		assert_eq!(text("\"\""), None);
	}

	#[test]
	fn formats_of_resource_packs() {
		let fits = |text: &str| Pack(serde_json::from_str(text).unwrap()).fits(75);
		for good in [
			r#"{"pack_format": 75}"#,
			r#"{"pack_format": 15, "supported_formats": [15, 80]}"#,
			r#"{"pack_format": 15, "supported_formats": {"min_inclusive": 15, "max_inclusive": 75}}"#,
			r#"{"min_format": 70, "max_format": [75, 0]}"#,
			r#"{"pack_format": 15, "supported_formats": [15, 70], "min_format": 15, "max_format": 999}"#,
		] {
			assert!(fits(good), "{good}");
		}
		for bad in [
			r#"{"pack_format": 64}"#,
			r#"{"supported_formats": 74}"#,
			r#"{"supported_formats": [80, 90]}"#,
			r#"{"min_format": [75, 1], "max_format": 80}"#,
			"{}",
		] {
			assert!(!fits(bad), "{bad}");
		}
		let folder = Folder::new("folder-pack");
		std::fs::write(folder.0.join("pack.mcmeta"), r#"{"pack": {"pack_format": 75, "description": "A folder"}}"#).unwrap();
		assert_eq!(Pack::read(&folder.0).unwrap().text().unwrap(), "A folder");
	}

	#[test]
	fn does_not_unpack_huge_files() {
		let folder = Folder::new("bomb");
		let path = folder.0.join("a.jar");
		write(&path, &[("fabric.mod.json", &vec![b' '; 20 << 20])]);
		assert!(std::fs::metadata(&path).unwrap().len() < 1 << 20);
		assert!(Jar::open(&path).unwrap().read("fabric.mod.json", MOST_TEXT).is_none());
	}
}
