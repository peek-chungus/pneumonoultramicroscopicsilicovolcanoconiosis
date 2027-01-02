//! What the launcher knows and does. The pages show its state and ask it for things.

use crate::catalog::{Catalog, Drawer, FILE, Game};
use crate::games::{self, Store};
use crate::jar::Kind;
use crate::mods::Own;
use crate::net::{Net, STOPPED, Watch};
use crate::prism::{self, Prism, Start};
use crate::problem::{Doing, Problem, Result, Trouble, problem};
use crate::projects::Projects;
use crate::settings::{self, Settings};
use crate::{bring, files, system};
use serde::Serialize;
use serde_json::{Value, json};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex, MutexGuard, OnceLock, PoisonError};
use std::thread;
use std::time::{Duration, Instant};

pub struct App {
	pub catalog: Catalog,
	/// Where the launcher itself is installed.
	pub program: PathBuf,
	/// Where the games, the settings and everything else of the player is.
	pub data: PathBuf,
	pub store: Store,
	pub net: Net,
	pub projects: Projects,
	/// Held while something in the folder of a game changes.
	pub changing: Mutex<()>,
	state: Mutex<State>,
	changed: Condvar,
	stop: AtomicBool,
	/// Does something with the window, such as closing it.
	pub window: OnceLock<Box<dyn Fn(&str) + Send + Sync>>,
}

#[derive(Default)]
struct State {
	/// Goes up with every change, so that a page can wait for the next one. A page that has seen nothing yet says 0.
	number: u64,
	settings: Settings,
	prism: Option<Prism>,
	/// Goes up when the player's mods and packs change.
	mods: u64,
	task: Option<Task>,
	started: Option<Started>,
	added: Option<Added>,
	trouble: Option<Trouble>,
	/// A newer version of the launcher that only has to be installed.
	update: Option<String>,
	/// The folders of all games that worlds and settings can be copied from.
	others: Vec<PathBuf>,
	/// Whether the player is about to drop files into the window.
	dragging: bool,
}

/// What the Play button is busy with, in bytes.
#[derive(Clone, Copy, Serialize)]
struct Task {
	name: &'static str,
	done: u64,
	total: u64,
}

#[derive(Serialize)]
struct Started {
	game: String,
	/// Whether the game takes longer than usual to open. It does the first time, because Prism downloads it then.
	slow: bool,
}

/// What became of the files that the player dropped or picked.
#[derive(Serialize)]
pub struct Added {
	pub game: String,
	pub kind: Option<Kind>,
	pub names: Vec<String>,
	pub problems: Vec<String>,
}

/// For files that are not in their place yet.
pub const DOWNLOADS: &str = "downloads";
const OLD_DOWNLOADS: &str = "downloads.old";
/// How long a page waits for something new before it asks again.
const WAIT: Duration = Duration::from_secs(20);
/// Until then, a second press on Play is more likely to be impatience.
const USUAL_START: Duration = Duration::from_secs(20);
const LONGEST_START: Duration = Duration::from_secs(1200);

fn lock<T>(mutex: &Mutex<T>) -> MutexGuard<'_, T> {
	mutex.lock().unwrap_or_else(PoisonError::into_inner)
}

impl App {
	pub fn new(program: &Path, data: &Path) -> Result<App> {
		let catalog = Catalog::read(&program.join(FILE))?;
		let mut settings: Settings = fs::read(data.join("launcher.json")).ok().and_then(|text| serde_json::from_slice(&text).ok()).unwrap_or_default();
		if catalog.game(&settings.game).is_err() {
			settings.game = catalog.games[0].id.clone();
		}
		let prism = Prism::find(settings.prism.as_deref());
		// What is left over from the last time goes away later, and nothing new gets in between.
		let _ = fs::rename(data.join(DOWNLOADS), data.join(OLD_DOWNLOADS));
		Ok(App {
			catalog,
			program: program.to_owned(),
			data: data.to_owned(),
			store: Store(data.join("client")),
			net: Net::new(),
			projects: Projects::open(data.join("projects.json")),
			changing: Mutex::default(),
			state: Mutex::new(State { number: 1, settings, prism, ..State::default() }),
			changed: Condvar::new(),
			stop: AtomicBool::new(false),
			window: OnceLock::new(),
		})
	}

	/// Tidies up after the last time. Nothing has to wait for it.
	pub fn tidy(&self) {
		for file in files::inside(&self.data.join("removed")).iter().flat_map(|game| files::inside(game)).flat_map(|kind| files::inside(&kind)) {
			if let Err(error) = system::recycle(&file) {
				crate::log::write(&format!("Could not move {} to the recycle bin: {error}", file.display()));
			}
		}
		let _ = fs::remove_dir_all(self.data.join(OLD_DOWNLOADS));
		self.store.tidy(self.catalog.games.iter().flat_map(|game| &game.drawers).flat_map(|drawer| &drawer.mods));
	}

	fn change<T>(&self, action: impl FnOnce(&mut State) -> T) -> T {
		let mut state = lock(&self.state);
		let result = action(&mut state);
		state.number += 1;
		self.changed.notify_all();
		result
	}

	pub fn change_settings(&self, action: impl FnOnce(&mut Settings)) -> Result<()> {
		self.change(|state| {
			action(&mut state.settings);
			let text = serde_json::to_vec_pretty(&state.settings).doing("Could not save the settings")?;
			files::save_change(&self.data.join("launcher.json"), &text).doing("Could not save the settings").map(drop)
		})
	}

	pub fn settings(&self) -> Settings {
		lock(&self.state).settings.clone()
	}

	/// Everything that the pages show. Waits until that is different from what a page has seen, but not for ever.
	pub fn view(&self, seen: u64) -> Value {
		let state = self.changed.wait_timeout_while(lock(&self.state), WAIT, |state| state.number == seen).unwrap_or_else(PoisonError::into_inner).0;
		let Settings { game, memory, close, theme, options, drawers, .. } = &state.settings;
		let games: Vec<Value> = self.catalog.games.iter().map(|game| {
			let all: Vec<Value> = game.drawers.iter().map(|one| json!({"id": one.id, "name": one.name, "text": one.text})).collect();
			let folder = self.folder(game);
			let others = bring::is_new(&folder.folder) && state.others.iter().any(|other| *other != folder.folder);
			json!({"id": game.id, "own": folder.count(), "others": others, "shaders": games::has_shaders(&folder.folder), "drawer": game.drawer(drawers.get(&game.id)).id, "drawers": all})
		}).collect();
		let pc = system::memory();
		json!({
			"number": state.number,
			"version": env!("VERSION"),
			"games": games,
			"game": game,
			"settings": {"memory": memory, "close": close, "theme": theme, "options": options},
			"pc": {"good": settings::good_memory(pc), "least": settings::LEAST_MEMORY, "most": settings::most_memory(pc)},
			"prism": state.prism.is_some(),
			"mods": state.mods,
			"task": state.task,
			"started": state.started,
			"added": state.added,
			"trouble": state.trouble,
			"update": state.update,
			"dragging": state.dragging,
		})
	}

	/// What the player added to a game. Fails for a version that this launcher doesn't have.
	pub fn own(&self, game: &str) -> Result<Own> {
		self.catalog.game(game).map(|game| self.folder(game))
	}

	fn folder(&self, game: &Game) -> Own {
		Own { game: game.id.clone(), format: game.resource_format, folder: self.data.join("games").join(&game.id), removed: self.data.join("removed") }
	}

	/// What draws a game now.
	pub fn drawer(&self, game: &str) -> Result<&Drawer> {
		self.catalog.game(game).map(|game| game.drawer(lock(&self.state).settings.drawers.get(&game.id)))
	}

	pub fn mods_changed(&self) {
		self.change(|state| state.mods += 1);
	}

	pub fn show_added(&self, added: Added) {
		self.change(|state| {
			state.mods += 1;
			state.dragging = false;
			state.added = Some(added);
		});
	}

	pub fn added_seen(&self) {
		self.change(|state| state.added = None);
	}

	pub fn trouble_seen(&self) {
		self.change(|state| state.trouble = None);
	}

	pub fn update_waits(&self, version: String) {
		self.change(|state| state.update = Some(version));
	}

	pub fn dragging(&self, dragging: bool) {
		self.change(|state| state.dragging = dragging);
	}

	pub fn choose_game(&self, game: &str) -> Result<()> {
		self.catalog.game(game)?;
		self.change_settings(|settings| settings.game = game.to_owned())
	}

	pub fn choose_drawer(&self, game: &str, drawer: &str) -> Result<()> {
		let all = &self.catalog.game(game)?.drawers;
		if !all.iter().any(|one| one.id == drawer) {
			return problem(format!("Minecraft {game} can't draw with {drawer}."));
		}
		self.change_settings(|settings| drop(settings.drawers.insert(game.to_owned(), drawer.to_owned())))?;
		self.mods_changed();
		Ok(())
	}

	pub fn prism(&self) -> Option<Prism> {
		lock(&self.state).prism.clone()
	}

	/// Looks again at what can be different after the player was in another window: whether Prism is installed, and what is in the
	/// folders of the games.
	pub fn look_again(&self) {
		let shown = self.settings().prism;
		let found = Prism::find(shown.as_deref());
		let others = bring::find(found.as_ref(), &self.data.join("games")).into_iter().map(|other| other.folder).collect();
		self.change(|state| {
			state.prism = found;
			state.others = others;
			state.mods += 1;
		});
	}

	/// Asks the player where Prism is.
	pub fn pick_prism(&self) -> Result<()> {
		let Some(program) = system::pick("Where is Prism Launcher?", "Prism Launcher", &["exe"], false).and_then(|files| files.into_iter().next()) else {
			return Ok(());
		};
		if Prism::at(&program).is_none() {
			return problem(format!("That is not Prism Launcher. Its file is called {}.", prism::PROGRAM));
		}
		self.change_settings(|settings| settings.prism = Some(program))?;
		self.look_again();
		Ok(())
	}

	/// Starts a game, while the pages show how far that is.
	pub fn play(self: &Arc<App>, game: &str) -> Result<()> {
		self.catalog.game(game)?;
		let game = game.to_owned();
		// If it does something already, that was one click too many.
		self.work("Starting", "The game could not start", move |app| {
			let windows = system::game_windows();
			let trouble = app.prepare(&game)?;
			if trouble.is_none() {
				app.change(|state| state.started = Some(Started { game, slow: false }));
				let app = app.clone();
				thread::spawn(move || app.wait_for_game(windows));
			}
			Ok(trouble)
		});
		Ok(())
	}

	/// Does something that takes a while, and shows what came of it. Returns whether it could, because there is only one such thing at a time.
	pub fn work(self: &Arc<App>, name: &'static str, failed: &'static str, action: impl FnOnce(&Arc<App>) -> Result<Option<Trouble>> + Send + 'static) -> bool {
		let free = self.change(|state| {
			let free = state.task.is_none() && state.started.as_ref().is_none_or(|started| started.slow);
			if free {
				state.task = Some(Task { name, done: 0, total: 0 });
				state.started = None;
			}
			free
		});
		if free {
			self.stop.store(false, Ordering::Relaxed);
			let app = self.clone();
			thread::spawn(move || {
				let trouble = match action(&app) {
					Ok(trouble) => trouble,
					Err(Problem(text)) if text == STOPPED => None,
					Err(Problem(text)) => Some(Trouble { title: failed.to_owned(), text, way_out: None }),
				};
				app.change(|state| {
					state.task = None;
					state.trouble = trouble;
				});
			});
		}
		free
	}

	pub fn stop(&self) {
		self.stop.store(true, Ordering::Relaxed);
	}

	/// Gets everything ready and asks Prism to start the game, or returns why the player should think about it first.
	fn prepare(&self, game: &str) -> Result<Option<Trouble>> {
		let Some(prism) = self.prism() else { return problem("Prism Launcher is not there any more.") };
		let (game, drawer, own, settings) = (self.catalog.game(game)?, self.drawer(game)?, self.own(game)?, self.settings());
		if let Some(trouble) = self.look_at_mods(&own, drawer) {
			return Ok(Some(trouble));
		}
		let off = settings.off.get(&game.id);
		let wanted: Vec<_> = drawer.mods.iter().filter(|one| one.fixed || !off.is_some_and(|off| off.contains(&one.slug))).collect();
		if self.is_open(game) {
			return problem(format!("Minecraft {} is open already.", game.id));
		}
		let progress = self.progress("Getting mods", wanted.iter().map(|one| one.size).sum());
		self.store.fill(&wanted, &self.program, &self.net, &progress)?;
		let _changing = lock(&self.changing);
		games::prepare(&own.folder, drawer, &wanted, &self.store)?;
		let ours = games::java_options();
		let java_options = [game.java_options.as_str(), &ours, &settings.options].into_iter().filter(|part| !part.is_empty()).collect::<Vec<_>>().join(" ");
		prism.start(&Start { minecraft: &game.id, loader: &drawer.loader, java_options, memory: settings.memory, folder: &own.folder })?;
		Ok(None)
	}

	/// Our own mod is in every game, and only a running game has it open.
	pub fn is_open(&self, game: &Game) -> bool {
		game.drawers.iter().flat_map(|drawer| &drawer.mods).any(|one| one.url.is_none() && system::is_open(&self.store.path(one)))
	}

	/// Shows how many bytes are done already, from now on.
	pub fn progress(&self, name: &'static str, total: u64) -> Progress<'_> {
		self.change(|state| state.task = Some(Task { name, done: 0, total }));
		Progress { app: self, got: AtomicU64::new(0), shown: Mutex::new(Instant::now()) }
	}

	/// Closes the launcher once the game is there, if the player wants that. Prism doesn't say when it is, but its window does.
	fn wait_for_game(&self, windows: usize) {
		let start = Instant::now();
		while start.elapsed() < LONGEST_START && lock(&self.state).started.is_some() {
			thread::sleep(Duration::from_millis(250));
			if system::game_windows() > windows {
				if self.settings().close {
					self.act("close");
				}
				break;
			}
			if start.elapsed() > USUAL_START {
				let mut state = lock(&self.state);
				if let Some(started) = state.started.as_mut().filter(|started| !started.slow) {
					started.slow = true;
					state.number += 1;
					self.changed.notify_all();
				}
			}
		}
		self.change(|state| state.started = None);
	}

	/// Asks the window for something. There is none in tests.
	pub fn act(&self, action: &str) {
		if let Some(window) = self.window.get() {
			window(action);
		}
	}
}

pub struct Progress<'a> {
	app: &'a App,
	got: AtomicU64,
	shown: Mutex<Instant>,
}

impl Watch for Progress<'_> {
	fn got(&self, bytes: u64) {
		let done = self.got.fetch_add(bytes, Ordering::Relaxed).wrapping_add(bytes);
		let mut shown = lock(&self.shown);
		if shown.elapsed() > Duration::from_millis(80) {
			*shown = Instant::now();
			self.app.change(|state| state.task.as_mut().map(|task| task.done = done));
		}
	}

	fn stopped(&self) -> bool {
		self.app.stop.load(Ordering::Relaxed)
	}
}
