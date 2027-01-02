//! The launcher's window: Windows' own web view, which shows the pages, and nothing else around it.

use crate::NAME;
use crate::api;
use crate::app::App;
use crate::problem::{Doing, Problem, Result};
use std::borrow::Cow;
use std::sync::Arc;
use std::thread;
use tao::dpi::LogicalSize;
use tao::event::{Event, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder};
use tao::window::{ResizeDirection, Window, WindowBuilder};
use wry::http::{Request, Response};
use wry::{DragDropEvent, NewWindowResponse, PageLoadEvent, WebContext, WebViewBuilder};

/// The name of our kind of window. With it, a second start of the launcher finds the first one.
pub const CLASS: &str = "Magma Client Launcher";
/// The pages are at this address, but only inside of our window.
const SCHEME: &str = "magma";
const ADDRESS: &str = if cfg!(windows) { "https://magma.localhost/" } else { "magma://localhost/" };
const NO_WEB_VIEW: &str = "This PC doesn't have WebView2, a part of Windows that shows the launcher's pages. Get it from Microsoft and start the launcher again:\n\n\
	https://developer.microsoft.com/microsoft-edge/webview2";

pub fn open(app: Arc<App>) -> Result<()> {
	let events = EventLoopBuilder::<String>::with_user_event().build();
	let window = shape(WindowBuilder::new().with_title(NAME).with_inner_size(LogicalSize::new(1000, 640)).with_min_inner_size(LogicalSize::new(840, 560)))
		.with_decorations(false)
		.with_visible(false)
		.build(&events)
		.doing("Could not open a window")?;
	let (act, loaded) = (events.create_proxy(), events.create_proxy());
	let _ = app.window.set(Box::new(move |action| drop(act.send_event(action.to_owned()))));

	let (pages, dropped) = (app.clone(), app.clone());
	let mut context = WebContext::new(Some(app.data.join("web")));
	let view = WebViewBuilder::new_with_web_context(&mut context)
		.with_asynchronous_custom_protocol(SCHEME.to_owned(), move |_, request, responder| {
			let app = pages.clone();
			// Some answers take a while, and the window has to go on in the meantime.
			thread::spawn(move || responder.respond(respond(&app, &request)));
		})
		.with_url(ADDRESS)
		// Links open in the player's browser, never here.
		.with_navigation_handler(|address| address.starts_with(ADDRESS))
		.with_new_window_req_handler(|_, _| NewWindowResponse::Deny)
		.with_download_started_handler(|_, _| false)
		.with_drag_drop_handler(move |event| {
			drop_files(&dropped, event);
			true
		})
		.with_on_page_load_handler(move |event, _| {
			if matches!(event, PageLoadEvent::Finished) {
				let _ = loaded.send_event("show".to_owned());
			}
		})
		.with_hotkeys_zoom(false)
		.with_devtools(cfg!(debug_assertions));
	let view = attach(view, &window).map_err(|error| {
		crate::log::write(&format!("Could not open the web view: {error}"));
		Problem(NO_WEB_VIEW.to_owned())
	})?;

	events.run(move |event, _, flow| {
		*flow = ControlFlow::Wait;
		match event {
			Event::UserEvent(action) if action == "close" => *flow = ControlFlow::Exit,
			Event::UserEvent(action) if action == "show" => {
				window.set_visible(true);
				window.set_focus();
				// So that the keys work right away, without a click before that.
				let _ = view.focus();
			}
			Event::UserEvent(action) => act_on(&window, &action),
			Event::WindowEvent { event: WindowEvent::CloseRequested, .. } => *flow = ControlFlow::Exit,
			_ => {}
		}
	})
}

fn respond(app: &Arc<App>, request: &Request<Vec<u8>>) -> Response<Cow<'static, [u8]>> {
	let answer = api::answer(app, request.uri().path(), (request.method() == "POST").then_some(request.body()));
	let mut response = Response::builder().status(answer.status);
	for (name, value) in answer.headers {
		response = response.header(name, value);
	}
	response.body(answer.body).unwrap_or_default()
}

fn act_on(window: &Window, action: &str) {
	let resize = |direction| drop(window.drag_resize_window(direction));
	match action {
		"minimize" => window.set_minimized(true),
		"maximize" => window.set_maximized(!window.is_maximized()),
		"drag" => drop(window.drag_window()),
		"n" => resize(ResizeDirection::North),
		"e" => resize(ResizeDirection::East),
		"s" => resize(ResizeDirection::South),
		"w" => resize(ResizeDirection::West),
		"ne" => resize(ResizeDirection::NorthEast),
		"nw" => resize(ResizeDirection::NorthWest),
		"se" => resize(ResizeDirection::SouthEast),
		"sw" => resize(ResizeDirection::SouthWest),
		_ => {}
	}
}

fn drop_files(app: &Arc<App>, event: DragDropEvent) {
	match event {
		DragDropEvent::Enter { paths, .. } => app.dragging(!paths.is_empty()),
		DragDropEvent::Leave => app.dragging(false),
		DragDropEvent::Drop { paths, .. } => {
			let app = app.clone();
			thread::spawn(move || app.add_files(&app.settings().game, &paths));
		}
		_ => {}
	}
}

#[cfg(windows)]
fn shape(window: WindowBuilder) -> WindowBuilder {
	use tao::platform::windows::{IconExtWindows, WindowBuilderExtWindows};
	use tao::window::Icon;
	// The only icon inside of the program has the number 1. Windows picks the size that fits this screen.
	let icon = Icon::from_resource(1, None).ok();
	window.with_window_classname(CLASS).with_undecorated_shadow(true).with_window_icon(icon.clone()).with_taskbar_icon(icon)
}

#[cfg(windows)]
fn attach(view: WebViewBuilder, window: &Window) -> wry::Result<wry::WebView> {
	use wry::WebViewBuilderExtWindows;
	// The first part is what wry says by itself. The rest keeps the web view from calling Microsoft for news and updates of its own.
	let options = "--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection --disable-background-networking --disable-component-update";
	view.with_https_scheme(true).with_browser_accelerator_keys(cfg!(debug_assertions)).with_additional_browser_args(options).build(window)
}

#[cfg(not(windows))]
fn shape(window: WindowBuilder) -> WindowBuilder {
	window
}

#[cfg(not(windows))]
fn attach(view: WebViewBuilder, window: &Window) -> wry::Result<wry::WebView> {
	use tao::platform::unix::WindowExtUnix;
	use wry::WebViewBuilderExtUnix;
	view.build_gtk(window.default_vbox().ok_or(wry::Error::UnsupportedWindowHandle)?)
}
