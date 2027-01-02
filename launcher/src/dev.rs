//! Shows the pages in any browser instead of in the launcher's own window, for trying them out. Players never get this.

use crate::api::{self, Answer};
use crate::app::App;
use std::io::{self, BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::Arc;
use std::{env, fs, thread};

pub fn serve(app: &Arc<App>) -> io::Result<()> {
	let _ = app.window.set(Box::new(|action| println!("window: {action}")));
	let listener = TcpListener::bind(("127.0.0.1", env::var("PORT").ok().and_then(|port| port.parse().ok()).unwrap_or(4400)))?;
	println!("http://{}", listener.local_addr()?);
	for stream in listener.incoming() {
		let (app, stream) = (app.clone(), stream?);
		thread::spawn(move || respond(&app, stream));
	}
	Ok(())
}

fn respond(app: &Arc<App>, stream: TcpStream) -> io::Result<()> {
	let mut reader = BufReader::new(&stream);
	let (mut first, mut length) = (String::new(), 0);
	reader.read_line(&mut first)?;
	loop {
		let mut line = String::new();
		if reader.read_line(&mut line)? <= 2 {
			break;
		}
		if let Some(value) = line.to_lowercase().strip_prefix("content-length:") {
			length = value.trim().parse().unwrap_or(0);
		}
	}
	let mut body = vec![0; length];
	reader.read_exact(&mut body)?;
	let mut words = first.split(' ');
	let (post, path) = (words.next() == Some("POST"), words.next().unwrap_or_default());
	let mut answer = if path == "/api/drop" {
		// As if somebody had dropped files into the window.
		let (game, files): (String, Vec<std::path::PathBuf>) = serde_json::from_slice(&body)?;
		let _ = app.add_files(&game, &files);
		Answer { status: 200, headers: vec![], body: b"{}".into() }
	} else {
		api::answer(app, path, post.then_some(&body))
	};
	// The pages as they are on the disk now, so that nothing has to be built again to see a change.
	if let Some(page) = answer
		.headers
		.iter()
		.any(|(_, value)| *value == "nosniff")
		.then(|| fs::read(format!("{}/ui/{}", env!("CARGO_MANIFEST_DIR"), if path == "/" { "index.html" } else { path })))
	{
		// The client's own pictures are somewhere else.
		if let Ok(page) = page {
			answer.body = page.into();
		}
	}
	let mut stream = &stream;
	write!(stream, "HTTP/1.1 {} \r\nContent-Length: {}\r\nConnection: close\r\n", answer.status, answer.body.len())?;
	for (name, value) in answer.headers {
		write!(stream, "{name}: {value}\r\n")?;
	}
	stream.write_all(b"\r\n")?;
	stream.write_all(&answer.body)
}
