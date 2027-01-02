//! Modrinth, the site that mods, resource packs and shader packs come from. Its rules are at https://docs.modrinth.com/api.

use crate::files::safe_name;
use crate::jar::Kind;
use crate::net::{Net, Remote};
use crate::problem::{Result, problem};
use serde::{Deserialize, Serialize};
use serde_json::json;
use std::collections::BTreeMap;

const API: &str = "https://api.modrinth.com/v2";
const FILES: &str = "https://cdn.modrinth.com/";
/// How many a search returns at once. mods.js asks for the next ones from there.
const PAGE: u32 = 20;

/// One line of a search.
#[derive(Debug, Serialize)]
pub struct Found {
	pub id: String,
	pub name: String,
	pub author: String,
	pub text: String,
	pub downloads: u64,
	pub logo: Option<String>,
}

#[derive(Deserialize)]
struct Search {
	hits: Vec<Hit>,
	total_hits: u32,
}

#[derive(Deserialize)]
struct Hit {
	project_id: String,
	title: String,
	author: String,
	organization: Option<String>,
	description: String,
	downloads: u64,
	icon_url: Option<String>,
}

#[derive(Deserialize)]
pub struct Project {
	pub id: String,
	pub title: String,
	project_type: String,
}

#[derive(Clone, Debug, Deserialize)]
pub struct Version {
	pub project_id: String,
	pub version_number: String,
	version_type: String,
	/// All dates there are written the same way, so the later one is also the bigger text.
	pub date_published: String,
	files: Vec<File>,
	#[serde(default)]
	dependencies: Vec<Dependency>,
}

#[derive(Clone, Debug, Deserialize)]
struct File {
	hashes: Hashes,
	url: String,
	filename: String,
	primary: bool,
	size: u64,
}

#[derive(Clone, Debug, Deserialize)]
struct Hashes {
	sha512: String,
}

#[derive(Clone, Debug, Deserialize)]
struct Dependency {
	project_id: Option<String>,
	version_id: Option<String>,
	dependency_type: String,
}

impl Kind {
	fn project_type(self) -> &'static str {
		match self {
			Kind::Mod => "mod",
			Kind::ResourcePack => "resourcepack",
			Kind::Shader => "shader",
		}
	}

	/// What a version of it has to be made for, besides the version of Minecraft.
	fn loader(self) -> &'static str {
		match self {
			Kind::Mod => "fabric",
			Kind::ResourcePack => "minecraft",
			Kind::Shader => "iris",
		}
	}
}

/// What fits this version of Minecraft, and how much there is of it. Without words that is everything but the projects that are there.
pub fn search(net: &Net, minecraft: &str, kind: Kind, words: &str, from: u32, there: &[&str]) -> Result<(Vec<Found>, u32)> {
	let mut facets = vec![vec![format!("project_type:{}", kind.project_type())], vec![format!("versions:{minecraft}")]];
	match kind {
		Kind::Mod => {
			facets.extend([vec!["categories:fabric".to_owned()], vec!["client_side!=unsupported".to_owned()]]);
			if words.is_empty() {
				// Nobody wants these for themselves. They come along with the mods that need them.
				facets.push(vec!["categories!=library".to_owned()]);
			}
		}
		Kind::ResourcePack => {}
		Kind::Shader => facets.push(vec!["categories:iris".to_owned()]),
	}
	if words.is_empty() {
		facets.extend(there.iter().map(|id| vec![format!("project_id!={id}")]));
	}
	let url = format!("{API}/search?query={}&offset={from}&limit={PAGE}&facets={}", encoded(words), encoded(&json!(facets).to_string()));
	let answer: Search = net.get(&url)?;
	let found = answer.hits.into_iter().map(|hit| Found {
		id: hit.project_id,
		name: hit.title,
		author: hit.organization.unwrap_or(hit.author),
		text: hit.description,
		downloads: hit.downloads,
		logo: hit.icon_url.filter(|url| url.starts_with(FILES)),
	});
	Ok((found.collect(), answer.total_hits))
}

/// What its author wrote about it, as HTML. It comes from a stranger, so the page takes only the plain parts of it.
pub fn page(net: &Net, id: &str) -> Result<String> {
	#[derive(Deserialize)]
	struct Project {
		body: String,
	}
	let project: Project = net.get(&format!("{API}/project/{}", encoded(id)))?;
	use pulldown_cmark::{Options, Parser, html};
	let mut page = String::new();
	html::push_html(&mut page, Parser::new_ext(&project.body, Options::ENABLE_TABLES | Options::ENABLE_STRIKETHROUGH | Options::ENABLE_TASKLISTS));
	Ok(page)
}

pub fn address(id: &str, kind: Kind) -> String {
	format!("https://modrinth.com/{}/{}", kind.project_type(), encoded(id))
}

/// The newest version for this Minecraft. An early one only if there is nothing else.
pub fn newest(net: &Net, minecraft: &str, kind: Kind, id: &str) -> Result<Option<Version>> {
	let (games, loaders) = (json!([minecraft]).to_string(), json!([kind.loader()]).to_string());
	let url = format!("{API}/project/{}/version?game_versions={}&loaders={}&include_changelog=false", encoded(id), encoded(&games), encoded(&loaders));
	Ok(best(net.get(&url)?))
}

fn best(versions: Vec<Version>) -> Option<Version> {
	let stable = |version: &Version| ["alpha", "beta", "release"].iter().position(|one| *one == version.version_type);
	versions.into_iter().max_by(|one, other| (stable(one), &one.date_published).cmp(&(stable(other), &other.date_published)))
}

/// Which versions these files are, by their fingerprint. Files that are not from Modrinth are missing in the answer.
pub fn versions(net: &Net, hashes: &[String]) -> Result<BTreeMap<String, Version>> {
	net.post(&format!("{API}/version_files"), &json!({"hashes": hashes, "algorithm": "sha512"}))
}

/// The newest versions of these files, by the fingerprint of the old ones.
pub fn newer(net: &Net, minecraft: &str, kind: Kind, hashes: &[String]) -> Result<BTreeMap<String, Version>> {
	let mut found = BTreeMap::new();
	for stable in ["release", "beta", "alpha"] {
		let left: Vec<&String> = hashes.iter().filter(|hash| !found.contains_key(*hash)).collect();
		if left.is_empty() {
			break;
		}
		let wanted = json!({"hashes": left, "algorithm": "sha512", "loaders": [kind.loader()], "game_versions": [minecraft], "version_types": [stable]});
		found.extend(net.post::<BTreeMap<String, Version>>(&format!("{API}/version_files/update"), &wanted)?);
	}
	Ok(found)
}

/// What these projects are.
pub fn projects(net: &Net, ids: &[String]) -> Result<Vec<Project>> {
	if ids.is_empty() { Ok(vec![]) } else { net.get(&format!("{API}/projects?ids={}", encoded(&json!(ids).to_string()))) }
}

impl Project {
	/// Nothing if it is something that this launcher doesn't add, such as a data pack.
	pub fn kind(&self) -> Option<Kind> {
		Kind::ALL.into_iter().find(|kind| kind.project_type() == self.project_type)
	}
}

impl Version {
	/// The name of its file, and where that is.
	pub fn file(&self, kind: Kind) -> Result<(&str, Remote)> {
		// The start of the fingerprint also becomes the name of a folder.
		let fingerprint = |text: &str| text.len() == 128 && text.bytes().all(|letter| letter.is_ascii_hexdigit());
		let fits = |file: &&File| {
			file.url.starts_with(FILES)
				&& safe_name(&file.filename)
				&& file.filename.to_lowercase().ends_with(kind.ending())
				&& fingerprint(&file.hashes.sha512)
		};
		match self.files.iter().filter(fits).max_by_key(|file| file.primary) {
			Some(file) => Ok((&file.filename, Remote { url: file.url.clone(), size: file.size, sha512: file.hashes.sha512.clone() })),
			None => problem("Modrinth has no file for this that the game could use."),
		}
	}

	/// The projects that it can't run without.
	pub fn needs(&self, net: &Net) -> Result<Vec<String>> {
		let needed = self.dependencies.iter().filter(|one| one.dependency_type == "required");
		needed
			.filter_map(|one| match (&one.project_id, &one.version_id) {
				(Some(project), _) => Some(Ok(project.clone())),
				(None, Some(version)) => Some(net.get::<Version>(&format!("{API}/version/{}", encoded(version))).map(|version| version.project_id)),
				(None, None) => None,
			})
			.collect()
	}
}

fn encoded(text: &str) -> String {
	text.bytes().map(|byte| if byte.is_ascii_alphanumeric() || b"-_.~".contains(&byte) { (byte as char).to_string() } else { format!("%{byte:02X}") }).collect()
}

#[cfg(test)]
mod tests {
	use super::*;

	fn version(number: &str, stable: &str, date: &str, files: serde_json::Value) -> Version {
		serde_json::from_value(json!({"project_id": "p", "version_number": number, "version_type": stable, "date_published": date, "files": files})).unwrap()
	}

	fn file(name: &str, url: &str, primary: bool) -> serde_json::Value {
		json!({"hashes": {"sha1": "a", "sha512": "0f".repeat(64)}, "url": url, "filename": name, "primary": primary, "size": 5})
	}

	#[test]
	fn prefers_stable_versions() {
		let version = |number, stable, date| version(number, stable, date, json!([]));
		let versions = vec![
			version("4", "beta", "2026-12-10T08:22:34Z"),
			version("3", "release", "2026-09-24T00:00:00Z"),
			version("2", "release", "2026-03-25T00:00:00Z"),
		];
		assert_eq!(best(versions).unwrap().version_number, "3");
		assert_eq!(best(vec![version("1", "alpha", "2026-12-10"), version("0", "beta", "2026-01-10")]).unwrap().version_number, "0");
		assert!(best(vec![]).is_none());
	}

	#[test]
	fn takes_only_files_that_fit() {
		let there = "https://cdn.modrinth.com/data/a/versions/b/c.jar";
		let of = |files| version("1", "release", "", files).file(Kind::Mod).map(|(name, _)| name.to_owned());
		assert_eq!(of(json!([file("a-sources.jar", there, false), file("a.jar", there, true)])), Ok("a.jar".to_owned()));
		let mut short = file("a.jar", there, true);
		short["hashes"]["sha512"] = json!("../../../../../..");
		for bad in [file("a.jar", "https://example.com/a.jar", true), file("../a.jar", there, true), file("a.exe", there, true), short] {
			assert!(of(json!([bad])).is_err());
		}
	}
}
