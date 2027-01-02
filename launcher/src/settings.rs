//! What the player chose. It lies in launcher.json.

use crate::system;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet};
use std::path::PathBuf;

#[derive(Clone, Debug, Deserialize, PartialEq, Serialize)]
#[serde(default)]
pub struct Settings {
	/// The version of Minecraft that the Play button starts.
	pub game: String,
	/// For the game, in megabytes.
	pub memory: u32,
	/// Whether the launcher closes once the game starts.
	pub close: bool,
	pub theme: String,
	/// The player's own Java options.
	pub options: String,
	/// By version of Minecraft: what draws the game, if it is not the usual one.
	pub drawers: BTreeMap<String, String>,
	/// By version of Minecraft: the client's mods that the player switched off.
	pub off: BTreeMap<String, BTreeSet<String>>,
	/// Where Prism is, if the player had to show it.
	pub prism: Option<PathBuf>,
}

impl Default for Settings {
	fn default() -> Self {
		Settings {
			game: String::new(),
			memory: good_memory(system::memory()),
			close: true,
			theme: "obsidian".to_owned(),
			options: String::new(),
			drawers: BTreeMap::new(),
			off: BTreeMap::new(),
			prism: None,
		}
	}
}

pub const LEAST_MEMORY: u32 = 2048;
const STEP: u32 = 512;

/// The game runs well with 4 GB, and Windows and other programs need the rest of a small PC.
pub fn good_memory(pc: u32) -> u32 {
	(pc / 5 * 2 / STEP * STEP).clamp(LEAST_MEMORY, 4096)
}

pub fn most_memory(pc: u32) -> u32 {
	(pc / 4 * 3 / STEP * STEP).clamp(LEAST_MEMORY, 32768)
}

#[cfg(test)]
mod tests {
	use super::*;

	#[test]
	fn memory_fits_the_pc() {
		// What Windows says for 4, 8, 16 and 64 GB is a little less than that.
		let good = [3900, 8000, 16200, 65300].map(good_memory);
		assert_eq!(good, [2048, 3072, 4096, 4096]);
		let most = [3900, 8000, 16200, 65300].map(most_memory);
		assert_eq!(most, [2560, 5632, 11776, 32768]);
	}

	#[test]
	fn reads_settings_of_older_and_newer_launchers() {
		let settings: Settings = serde_json::from_str(r#"{"theme": "sulfur", "something new": 1}"#).unwrap();
		assert_eq!(settings, Settings { theme: "sulfur".to_owned(), ..Settings::default() });
	}
}
