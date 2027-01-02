//! What the pages can ask the program for. Only the pages can, because window.rs answers them inside of the launcher's own window.

use crate::app::App;
use crate::jar::Kind;
use crate::problem::{Doing, Problem, Result, problem};
use crate::{library, modrinth, prism, system, update};
use serde::Deserialize;
use serde_json::{Value, json};
use std::borrow::Cow;
use std::sync::Arc;

pub struct Answer {
	pub status: u16,
	pub headers: Vec<(&'static str, &'static str)>,
	pub body: Cow<'static, [u8]>,
}

/// The pages only get to load what is part of the launcher, and pictures from Modrinth.
const RULES: &str = "default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; connect-src 'self'; img-src 'self' https://cdn.modrinth.com; \
	base-uri 'none'; form-action 'none'; frame-ancestors 'none'";

/// A file in "ui", or one of the client's own pictures and letters, so that both look the same.
macro_rules! pages {
	($($from:ident $kind:literal $($name:literal)+,)*) => { [$($((concat!($name), $kind, include_bytes!(pages!($from $name)).as_slice()),)+)*] };
	(ui $name:literal) => { concat!("../ui/", $name) };
	(client $name:literal) => { concat!("../../common/src/main/resources/assets/pneumono/", $name) };
	(letters $name:literal) => { concat!("../../common/src/main/resources/assets/pneumono/letters/", $name) };
}

const PAGES: &[(&str, &str, &[u8])] = &pages!(
	ui "text/html; charset=utf-8" "index.html",
	ui "text/css; charset=utf-8" "style.css",
	ui "text/javascript; charset=utf-8" "app.js" "api.js" "dom.js" "parts.js" "play.js" "mods.js" "settings.js" "text.js" "themes.js",
	client "image/jpeg" "land/obsidian.jpg" "land/basalt.jpg" "land/sulfur.jpg" "land/rhyolite.jpg" "land/pumice.jpg",
	client "image/png" "logo.png",
	letters "font/ttf" "regular.ttf" "bold.ttf",
);

/// Everything that any of the calls can carry.
#[derive(Default, Deserialize)]
#[serde(default, deny_unknown_fields)]
struct Values {
	seen: u64,
	game: String,
	kind: Kind,
	file: String,
	on: bool,
	words: String,
	from: u32,
	id: String,
	folder: String,
	drawer: String,
	action: String,
	what: String,
	address: String,
	theme: Option<String>,
	memory: Option<u32>,
	close: Option<bool>,
	options: Option<String>,
}

pub fn answer(app: &Arc<App>, path: &str, body: Option<&[u8]>) -> Answer {
	let path = path.split(['?', '#']).next().unwrap_or_default().trim_start_matches('/');
	match (body, path.strip_prefix("api/")) {
		(Some(body), Some(name)) => {
			let result = serde_json::from_slice(body).doing("The launcher's page asked for something strange").and_then(|values| call(app, name, values));
			let (status, value) = match result {
				Ok(value) => (200, value),
				Err(Problem(text)) => (400, json!({"problem": text})),
			};
			Answer { status, headers: vec![("Content-Type", "application/json"), ("Cache-Control", "no-store")], body: value.to_string().into_bytes().into() }
		}
		(None, None) => page(app, if path.is_empty() { "index.html" } else { path }),
		_ => nothing(),
	}
}

fn nothing() -> Answer {
	Answer { status: 404, headers: vec![], body: Cow::Borrowed(b"") }
}

fn page(app: &App, path: &str) -> Answer {
	if let Some(logo) = path.strip_prefix("logo/") {
		let parts: Vec<String> = logo.split('/').map(decoded).collect();
		let [game, place, file] = parts.as_slice() else { return nothing() };
		return app.logo(game, place, file).map_or_else(nothing, |picture| Answer {
			status: 200,
			headers: vec![("Content-Type", "image/png"), ("Cache-Control", "no-cache")],
			body: picture.into(),
		});
	}
	let Some(&(_, kind, body)) = PAGES.iter().find(|(name, _, _)| *name == path) else { return nothing() };
	Answer {
		status: 200,
		headers: vec![("Content-Type", kind), ("Content-Security-Policy", RULES), ("X-Content-Type-Options", "nosniff"), ("Cache-Control", "no-cache")],
		body: body.into(),
	}
}

fn call(app: &Arc<App>, name: &str, values: Values) -> Result<Value> {
	let Values { game, kind, file, id, .. } = &values;
	match name {
		"state" => return Ok(app.view(values.seen)),
		"installed" => return Ok(json!({"items": app.installed(game, *kind)?})),
		"updates" => return Ok(json!({"updates": app.updates(game, *kind)?})),
		"search" => {
			let there: Vec<&str> = app.drawer(game)?.mods.iter().filter_map(|one| one.project()).collect();
			let (items, total) = modrinth::search(&app.net, game, *kind, values.words.trim(), values.from, &there)?;
			return Ok(json!({"items": items, "total": total}));
		}
		"page" => return Ok(json!({"html": modrinth::page(&app.net, id)?})),
		"add" => return Ok(json!(app.add(game, *kind, id)?)),
		"update" => app.update(game, *kind, file)?,
		"switch" => app.switch(game, *kind, file, values.on)?,
		"remove" => app.remove(game, *kind, file)?,
		"put_back" => app.put_back(game, *kind, file)?,
		"pick_files" => app.pick_files(game)?,
		"pick_prism" => app.pick_prism()?,
		"look_again" => app.look_again(),
		"choose_game" => app.choose_game(game)?,
		"choose_drawer" => app.choose_drawer(game, &values.drawer)?,
		"shaders" => app.turn_shaders(game, values.on)?,
		"others" => return Ok(json!({"others": app.others(game)?})),
		"bring" => app.bring(game, &values.folder)?,
		"play" => app.play(game)?,
		"stop" => app.stop(),
		"added_seen" => app.added_seen(),
		"trouble_seen" => app.trouble_seen(),
		"install_update" if update::install(&app.data) => app.act("close"),
		"install_update" => return problem("The new version is not whole. The launcher gets it again the next time you open it."),
		"window" => app.act(&values.action),
		"set" => set(app, &values)?,
		"open" => open(app, &values)?,
		_ => return problem("The launcher's page asked for something strange."),
	}
	Ok(json!({}))
}

fn set(app: &App, values: &Values) -> Result<()> {
	let options = values.options.as_ref().map(|options| options.split_whitespace().collect::<Vec<_>>().join(" "));
	// Prism doesn't start a game with these, because it has settings of its own for them.
	if options.as_ref().is_some_and(|options| ["-Xmx", "-Xms", "-XX:InitialHeapSize", "-XX:PermSize", "-version:"].iter().any(|one| options.contains(one))) {
		return problem("Use the slider for the memory. The game can't start with this in the Java options.");
	}
	app.change_settings(|settings| {
		if let Some(theme) = &values.theme {
			settings.theme = theme.clone();
		}
		if let Some(memory) = values.memory {
			settings.memory = memory.clamp(crate::settings::LEAST_MEMORY, crate::settings::most_memory(system::memory()));
		}
		if let Some(close) = values.close {
			settings.close = close;
		}
		if let Some(options) = options {
			settings.options = options;
		}
	})
}

/// Opens something outside of the launcher: a folder, or a page in the player's browser.
fn open(app: &App, values: &Values) -> Result<()> {
	let page = |address: &str| system::open(address).doing("Could not open the browser");
	match values.what.as_str() {
		"folder" => library::open_folder(&app.own(&values.game)?.folder.join(values.kind.folder())),
		"games" => library::open_folder(&app.data.join("games")),
		"licenses" => system::open(app.program.join("licenses.txt")).doing("Could not open the list"),
		"prism" => page(prism::DOWNLOAD),
		"page" => page(&modrinth::address(&values.id, values.kind)),
		// Anything else could start a program on this PC.
		"link" if ["https://", "http://"].iter().any(|start| values.address.starts_with(start)) => page(&values.address),
		_ => problem("The launcher can't open this."),
	}
}

fn decoded(text: &str) -> String {
	let (mut bytes, mut rest) = (Vec::new(), text.as_bytes());
	while let Some((&first, more)) = rest.split_first() {
		let code = (first == b'%').then(|| more.get(..2).and_then(|code| u8::from_str_radix(std::str::from_utf8(code).ok()?, 16).ok())).flatten();
		bytes.push(code.unwrap_or(first));
		rest = if code.is_some() { &more[2..] } else { more };
	}
	String::from_utf8_lossy(&bytes).into_owned()
}

#[cfg(test)]
mod tests {
	use super::*;

	#[test]
	fn decodes_addresses() {
		assert_eq!(decoded("map%201.jar"), "map 1.jar");
		assert_eq!(decoded("%D0%AF%2B%"), "Я+%");
	}

	#[test]
	fn has_every_page() {
		for file in std::fs::read_dir(concat!(env!("CARGO_MANIFEST_DIR"), "/ui")).unwrap() {
			let name = file.unwrap().file_name();
			assert!(PAGES.iter().any(|(page, _, _)| *page == name), "{}", name.display());
		}
	}
}
