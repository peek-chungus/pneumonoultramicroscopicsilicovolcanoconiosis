//! Gives the program its version, which is the one of the whole client, and on Windows its icon and what Windows wants to know about it.

use std::{env, fs};
use winresource::{VersionInfo, WindowsResource};

const PROPERTIES: &str = "../gradle.properties";
const ICON: &str = "icon.ico";
const MANIFEST: &str = "app.manifest";

fn main() {
	for file in [PROPERTIES, ICON, MANIFEST] {
		println!("cargo::rerun-if-changed={file}");
	}
	let properties = fs::read_to_string(PROPERTIES).expect(PROPERTIES);
	let version = properties.lines().find_map(|line| line.strip_prefix("version=")).expect("gradle.properties has no version");
	println!("cargo::rustc-env=VERSION={version}");
	if env::var_os("CARGO_CFG_WINDOWS").is_none() {
		return;
	}
	// 1.2.3 as one number, with 16 bits for each part. The fourth part is always 0.
	let number = version.split(['.', '-']).chain(["0"; 4]).take(4).fold(0, |all, part| all << 16 | part.parse().unwrap_or(0));
	let mut resource = WindowsResource::new();
	resource.set_icon(ICON).set_manifest_file(MANIFEST);
	resource.set_version_info(VersionInfo::FILEVERSION, number).set_version_info(VersionInfo::PRODUCTVERSION, number);
	for (key, value) in [
		("CompanyName", "peek-chungus"),
		("FileDescription", "Magma Client"),
		("FileVersion", version),
		("InternalName", "Magma"),
		("LegalCopyright", "© 2026 peek-chungus"),
		("OriginalFilename", "Magma.exe"),
		("ProductName", "Magma Client"),
		("ProductVersion", version),
	] {
		resource.set(key, value);
	}
	resource.compile().expect("Could not put the icon into the program");
}
