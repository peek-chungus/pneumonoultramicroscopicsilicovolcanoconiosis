//! Remembers which files came from where on Modrinth, by their fingerprints. So the launcher knows what is installed already, and
//! which of it has a newer version. It lies in projects.json, and is only a memory: what is missing in it can be asked again.

use crate::files;
use crate::modrinth::Version;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, PoisonError};
use std::time::SystemTime;

pub struct Projects {
	file: PathBuf,
	known: Mutex<BTreeMap<String, Project>>,
	/// The fingerprints of files that were looked at before, with their size and when they were last changed.
	hashes: Mutex<HashMap<PathBuf, (u64, SystemTime, String)>>,
}

#[derive(Clone, Debug, Deserialize, PartialEq, Serialize)]
pub struct Project {
	pub id: String,
	/// When this version came out.
	pub date: String,
	/// What it is called there. Files of resource packs and shader packs don't say that themselves.
	#[serde(default, skip_serializing_if = "Option::is_none")]
	pub name: Option<String>,
	#[serde(default, skip_serializing_if = "Option::is_none")]
	pub version: Option<String>,
}

impl Project {
	pub fn new(version: &Version, name: Option<String>) -> Project {
		Project { id: version.project_id.clone(), date: version.date_published.clone(), name, version: Some(version.version_number.clone()) }
	}
}

impl Projects {
	pub fn open(file: PathBuf) -> Projects {
		let known = fs::read(&file).ok().and_then(|text| serde_json::from_slice(&text).ok()).unwrap_or_default();
		Projects { file, known: Mutex::new(known), hashes: Mutex::default() }
	}

	/// The fingerprint of a file. Nothing for a folder or a file that can't be read.
	pub fn hash(&self, path: &Path) -> Option<String> {
		let about = fs::metadata(path).ok().filter(fs::Metadata::is_file)?;
		let (size, time) = (about.len(), about.modified().ok()?);
		if let Some((_, _, hash)) =
			self.hashes.lock().unwrap_or_else(PoisonError::into_inner).get(path).filter(|(old, before, _)| (*old, *before) == (size, time))
		{
			return Some(hash.clone());
		}
		let hash = files::sha512(path).ok()?;
		self.hashes.lock().unwrap_or_else(PoisonError::into_inner).insert(path.to_owned(), (size, time, hash.clone()));
		Some(hash)
	}

	pub fn of(&self, hash: &str) -> Option<Project> {
		self.known.lock().unwrap_or_else(PoisonError::into_inner).get(hash).cloned()
	}

	pub fn of_file(&self, path: &Path) -> Option<Project> {
		self.of(&self.hash(path)?)
	}

	pub fn add(&self, new: impl IntoIterator<Item = (String, Project)>) {
		let mut known = self.known.lock().unwrap_or_else(PoisonError::into_inner);
		known.extend(new);
		if let Err(error) = serde_json::to_vec(&*known).map_err(Into::into).and_then(|text| files::save_change(&self.file, &text)) {
			crate::log::write(&format!("Could not save which files are from Modrinth: {error}"));
		}
	}
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::files::tests::Folder;

	#[test]
	fn remembers_projects() {
		let folder = Folder::new("projects");
		let (file, jar) = (folder.0.join("projects.json"), folder.0.join("a.jar"));
		let projects = Projects::open(file.clone());
		fs::write(&jar, "one").unwrap();
		let hash = projects.hash(&jar).unwrap();
		assert_eq!(projects.of_file(&jar), None);
		let version: Version =
			serde_json::from_str(r#"{"project_id": "p", "version_number": "1", "version_type": "release", "date_published": "2026", "files": []}"#).unwrap();
		let project = Project::new(&version, Some("A pack".to_owned()));
		projects.add([(hash.clone(), project.clone())]);
		assert_eq!(projects.of_file(&jar), Some(project.clone()));
		assert_eq!(Projects::open(file).of_file(&jar), Some(project));
		fs::write(&jar, "two!").unwrap();
		assert_eq!(projects.of_file(&jar), None);
		assert_eq!(projects.hash(&folder.0), None);
	}
}
