//! The launcher of Magma Client. README.md says how it works.

// Without this, Windows opens a black text window next to ours.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod api;
mod app;
mod bring;
mod catalog;
#[cfg(feature = "dev")]
mod dev;
mod files;
mod games;
mod ini;
mod jar;
mod library;
mod log;
mod modrinth;
mod mods;
mod net;
mod packs;
mod prism;
mod problem;
mod projects;
mod settings;
mod system;
mod update;
mod window;

use app::App;
use problem::{Doing, Problem, Result, problem};
use std::sync::Arc;
use std::{env, thread};

const NAME: &str = "Magma Client";

fn main() {
	if system::show_open_window(window::CLASS) {
		return;
	}
	if let Err(Problem(text)) = start() {
		system::say(NAME, &text);
	}
}

fn start() -> Result<()> {
	let Some(data) = system::data_folder() else { return problem("Windows doesn't say where programs may save their files.") };
	log::open(&data.join("logs/launcher.log"));
	log::write(&format!("Launcher {}", env!("VERSION")));
	if update::install(&data) {
		return Ok(());
	}
	let program = system::program_folder().doing("Could not find out where the launcher is installed")?;
	let app = Arc::new(App::new(&program, &data)?);
	let tidy = app.clone();
	thread::spawn(move || {
		tidy.look_again();
		tidy.tidy();
	});
	#[cfg(feature = "dev")]
	if env::var_os("PORT").is_some() {
		return dev::serve(&app).doing("Could not start the server");
	}
	let update = app.clone();
	thread::spawn(move || update::get(&update));
	window::open(app)
}
