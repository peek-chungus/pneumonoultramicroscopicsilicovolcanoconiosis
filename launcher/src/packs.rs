//! Which resource packs and which shader pack the game uses. The game has that in two settings files of its own.

use crate::catalog::Drawer;
use crate::files;
use std::fs;
use std::io;
use std::path::Path;

const OPTIONS: &str = "options.txt";
const PACKS: &str = "resourcePacks:";
/// Packs that are made for another version. The game drops them, unless they are in this list too. One that is made for this version must
/// not be in it, because then the game leaves it out for one start.
const FORCED: &str = "incompatibleResourcePacks:";
const SHADERS: &str = "iris.properties";
const SHADER_PACK: &str = "shaderPack=";

fn read(folder: &Path, name: &str) -> String {
	fs::read_to_string(folder.join(name)).unwrap_or_default()
}

fn list(options: &str, key: &str) -> Vec<String> {
	options.lines().find_map(|line| line.strip_prefix(key)).and_then(|list| serde_json::from_str(list).ok()).unwrap_or_default()
}

/// The file names of the resource packs that are on.
pub fn resource_packs(folder: &Path) -> Vec<String> {
	list(&read(folder, OPTIONS), PACKS).iter().filter_map(|pack| pack.strip_prefix("file/")).map(str::to_owned).collect()
}

fn in_file(pack: &str) -> String {
	format!("file/{pack}")
}

/// A pack that is switched on goes over all others, as it does in the game.
pub fn set_resource_pack(folder: &Path, file: &str, on: bool, fits: bool) -> io::Result<()> {
	let options = read(folder, OPTIONS);
	let mut packs = list(&options, PACKS);
	if packs.is_empty() {
		packs.push("vanilla".to_owned());
	}
	packs.retain(|pack| *pack != in_file(file));
	if on {
		packs.push(in_file(file));
	}
	save(folder, &options, &packs, file, on && !fits)
}

/// For a new version of a pack. It takes the place of the old one between the others.
pub fn rename_resource_pack(folder: &Path, old: &str, new: &str, fits: bool) -> io::Result<()> {
	let options = read(folder, OPTIONS);
	let (mut packs, old, new_name) = (list(&options, PACKS), in_file(old), in_file(new));
	if !packs.contains(&old) {
		return Ok(());
	}
	if old != new_name {
		packs.retain(|pack| *pack != new_name);
		packs.iter_mut().filter(|pack| **pack == old).for_each(|pack| pack.clone_from(&new_name));
	}
	save(folder, &options, &packs, new, !fits)
}

fn save(folder: &Path, options: &str, packs: &[String], file: &str, force: bool) -> io::Result<()> {
	let mut forced = list(options, FORCED);
	forced.retain(|pack| *pack != in_file(file) && packs.contains(pack));
	if force {
		forced.push(in_file(file));
	}
	let options = with_line(options, PACKS, &serde_json::json!(packs).to_string());
	files::save_change(&folder.join(OPTIONS), with_line(&options, FORCED, &serde_json::json!(forced).to_string()).as_bytes()).map(drop)
}

/// The settings of Iris, or before the first start the ones that it will get from us.
fn shader_settings(folder: &Path, drawer: &Drawer) -> String {
	fs::read_to_string(folder.join("config").join(SHADERS)).ok().or_else(|| drawer.config.get(SHADERS).cloned()).unwrap_or_default()
}

/// The file name of the shader pack that Iris uses once shaders are on.
pub fn shader_pack(folder: &Path, drawer: &Drawer) -> Option<String> {
	let settings = shader_settings(folder, drawer);
	settings.lines().find_map(|line| line.strip_prefix(SHADER_PACK)).map(unescaped).filter(|pack| !pack.is_empty())
}

pub fn set_shader_pack(folder: &Path, drawer: &Drawer, file: &str) -> io::Result<()> {
	files::save(&folder.join("config").join(SHADERS), with_line(&shader_settings(folder, drawer), SHADER_PACK, &escaped(file)).as_bytes())
}

fn with_line(text: &str, key: &str, value: &str) -> String {
	let mut lines: Vec<String> = text.lines().filter(|line| !line.starts_with(key)).map(str::to_owned).collect();
	lines.push(format!("{key}{value}"));
	lines.join("\n") + "\n"
}

/// Java's way to write letters into such a file.
fn escaped(text: &str) -> String {
	let mut units = String::new();
	for letter in text.chars() {
		match letter {
			'\\' | ':' | '=' | '#' | '!' => units.extend(['\\', letter]),
			' '..='~' => units.push(letter),
			_ => units.extend(letter.encode_utf16(&mut [0; 2]).iter().map(|unit| format!("\\u{unit:04X}"))),
		}
	}
	units
}

fn unescaped(text: &str) -> String {
	let (mut units, mut letters) = (Vec::new(), text.chars());
	while let Some(letter) = letters.next() {
		let code = match (letter, letters.as_str().strip_prefix('u')) {
			('\\', Some(rest)) => rest.get(..4).and_then(|code| u16::from_str_radix(code, 16).ok()),
			_ => None,
		};
		match (letter, code) {
			(_, Some(code)) => {
				units.push(code);
				letters.nth(4);
			}
			('\\', None) => units.extend(letters.next().into_iter().flat_map(|letter| letter.encode_utf16(&mut [0; 2]).to_vec())),
			_ => units.extend_from_slice(letter.encode_utf16(&mut [0; 2])),
		}
	}
	String::from_utf16_lossy(&units)
}

#[cfg(test)]
mod tests {
	use super::*;
	use crate::catalog::tests::catalog;
	use crate::files::tests::Folder;

	#[test]
	fn switches_resource_packs() {
		let folder = Folder::new("packs");
		set_resource_pack(&folder.0, "Old.zip", true, false).unwrap();
		set_resource_pack(&folder.0, "New.zip", true, true).unwrap();
		assert_eq!(read(&folder.0, OPTIONS), "resourcePacks:[\"vanilla\",\"file/Old.zip\",\"file/New.zip\"]\nincompatibleResourcePacks:[\"file/Old.zip\"]\n");
		rename_resource_pack(&folder.0, "Old.zip", "Old 2.zip", true).unwrap();
		assert_eq!(read(&folder.0, OPTIONS), "resourcePacks:[\"vanilla\",\"file/Old 2.zip\",\"file/New.zip\"]\nincompatibleResourcePacks:[]\n");
		fs::write(
			folder.0.join(OPTIONS),
			"version:4000\nresourcePacks:[\"vanilla\",\"fabric\",\"file/A \\\"b\\\".zip\"]\nincompatibleResourcePacks:[]\nfov:0.5\n",
		)
		.unwrap();
		assert_eq!(resource_packs(&folder.0), ["A \"b\".zip"]);
		set_resource_pack(&folder.0, "Б.zip", true, true).unwrap();
		assert_eq!(resource_packs(&folder.0), ["A \"b\".zip", "Б.zip"]);
		set_resource_pack(&folder.0, "A \"b\".zip", false, true).unwrap();
		assert_eq!(resource_packs(&folder.0), ["Б.zip"]);
		set_resource_pack(&folder.0, "Top.zip", true, true).unwrap();
		rename_resource_pack(&folder.0, "Б.zip", "Б2.zip", true).unwrap();
		rename_resource_pack(&folder.0, "off.zip", "still off.zip", true).unwrap();
		assert_eq!(resource_packs(&folder.0), ["Б2.zip", "Top.zip"]);
		let options = read(&folder.0, OPTIONS);
		assert!(options.starts_with("version:4000\nfov:0.5\n") && options.contains("\"fabric\""));
	}

	#[test]
	fn chooses_a_shader_pack() {
		let folder = Folder::new("shaders");
		let mut drawer = catalog().games.remove(0).drawers.remove(0);
		assert_eq!(shader_pack(&folder.0, &drawer), None);
		drawer.config.insert(SHADERS.to_owned(), "#Iris\nenableShaders=true\nshaderPack=MakeUp - Ultra Fast.zip\n".to_owned());
		assert_eq!(shader_pack(&folder.0, &drawer).unwrap(), "MakeUp - Ultra Fast.zip");
		for name in ["Solas V2.zip", "ü = a\\b!.zip", "C:u0041.zip", "🌋.zip"] {
			set_shader_pack(&folder.0, &drawer, name).unwrap();
			assert_eq!(shader_pack(&folder.0, &drawer).unwrap(), name);
			assert!(shader_settings(&folder.0, &drawer).is_ascii());
		}
		assert!(shader_settings(&folder.0, &drawer).starts_with("#Iris\nenableShaders=true\n"));
	}
}
