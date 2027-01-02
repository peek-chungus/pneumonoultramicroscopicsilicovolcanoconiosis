//! Everything that comes from the internet. Only over https, and a file only gets its name after its fingerprint was checked.

use crate::files;
use crate::problem::{Doing, Problem, Result, problem};
use serde::Serialize;
use serde::de::DeserializeOwned;
use std::fs::{self, File};
use std::io::{ErrorKind, Read, Write};
use std::path::Path;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::sync::{Mutex, PoisonError};
use std::thread;
use std::time::Duration;
use ureq::tls::{RootCerts, TlsConfig, TlsProvider};
use ureq::{Agent, Error};

/// Modrinth wants every program to say its name. Our tests don't count as one more player.
const NAME: &str = if cfg!(any(test, feature = "dev")) { "launcher-test" } else { concat!("magma-client-launcher/", env!("VERSION")) };
pub const STOPPED: &str = "Stopped.";
const TRIES: u64 = 4;
const AT_ONCE: usize = 6;

pub struct Net(Agent);

/// A file on the internet, and what it has to be.
#[derive(Clone, Debug, PartialEq)]
pub struct Remote {
	pub url: String,
	pub size: u64,
	pub sha512: String,
}

/// For showing and stopping a download.
pub trait Watch: Sync {
	fn got(&self, bytes: u64);
	fn stopped(&self) -> bool;
}

/// For a download that nobody waits for.
pub struct Unwatched;

impl Watch for Unwatched {
	fn got(&self, _: u64) {}

	fn stopped(&self) -> bool {
		false
	}
}

impl Net {
	pub fn new() -> Net {
		// Windows itself does the encryption and knows whom to trust, as for all other programs on this PC.
		let tls = TlsConfig::builder().provider(TlsProvider::NativeTls).root_certs(RootCerts::PlatformVerifier).build();
		Net(Agent::config_builder()
			.tls_config(tls)
			.user_agent(NAME)
			.https_only(true)
			.max_redirects(5)
			.timeout_connect(Some(Duration::from_secs(10)))
			.timeout_recv_response(Some(Duration::from_secs(20)))
			.timeout_per_read(Some(Duration::from_secs(20)))
			.build()
			.into())
	}

	pub fn get<T: DeserializeOwned>(&self, url: &str) -> Result<T> {
		retry(url, || self.0.get(url).call()?.body_mut().with_config().limit(16 << 20).read_json())
	}

	pub fn post<T: DeserializeOwned>(&self, url: &str, body: &impl Serialize) -> Result<T> {
		retry(url, || self.0.post(url).send_json(body)?.body_mut().with_config().limit(16 << 20).read_json())
	}

	/// Downloads a file unless it is there already.
	pub fn file(&self, remote: &Remote, to: &Path, watch: &dyn Watch) -> Result<()> {
		if files::is(to, remote.size, &remote.sha512) {
			watch.got(remote.size);
			return Ok(());
		}
		let new = files::ending(to, ".part");
		if let Some(folder) = to.parent() {
			fs::create_dir_all(folder).doing("Could not make a folder")?;
		}
		let mut before = 0;
		retry(&remote.url, || {
			// What a try got that then failed doesn't count.
			watch.got(0u64.wrapping_sub(before));
			before = 0;
			let mut body = self.0.get(&remote.url).call()?.into_body().into_reader();
			let mut file = File::create(&new)?;
			let mut buffer = vec![0; 1 << 16];
			loop {
				if watch.stopped() {
					return Err(Error::Io(ErrorKind::Interrupted.into()));
				}
				let count = body.read(&mut buffer)?;
				if count == 0 {
					break;
				}
				before += count as u64;
				if before > remote.size {
					return Err(Error::Io(ErrorKind::InvalidData.into()));
				}
				file.write_all(&buffer[..count])?;
				watch.got(count as u64);
			}
			file.sync_all()?;
			drop(file);
			if files::is(&new, remote.size, &remote.sha512) { Ok(()) } else { Err(Error::Io(ErrorKind::InvalidData.into())) }
		})
		.and_then(|()| files::replace(&new, to).doing(format!("Could not save {}", to.display())))
		.inspect_err(|_| drop(fs::remove_file(&new)))
	}

	/// Downloads several files at the same time, and stops at the first one that fails.
	pub fn files<P: AsRef<Path> + Sync>(&self, all: &[(Remote, P)], watch: &dyn Watch) -> Result<()> {
		let (next, failed, first) = (AtomicUsize::new(0), AtomicBool::new(false), Mutex::new(None));
		thread::scope(|scope| {
			for _ in 0..AT_ONCE.min(all.len()) {
				scope.spawn(|| {
					while let Some((remote, to)) = all.get(next.fetch_add(1, Ordering::Relaxed)) {
						if failed.load(Ordering::Relaxed) {
							return;
						}
						if let Err(problem) = self.file(remote, to.as_ref(), watch) {
							failed.store(true, Ordering::Relaxed);
							first.lock().unwrap_or_else(PoisonError::into_inner).get_or_insert(problem);
						}
					}
				});
			}
		});
		first.into_inner().unwrap_or_else(PoisonError::into_inner).map_or(Ok(()), Err)
	}
}

/// Tries again for a while if the connection fails or the other side has too much to do.
fn retry<T>(url: &str, mut action: impl FnMut() -> std::result::Result<T, Error>) -> Result<T> {
	let site = site(url);
	for one in 1.. {
		let error = match action() {
			Ok(done) => return Ok(done),
			Err(error) => error,
		};
		crate::log::write(&format!("{url}: {error}"));
		let again = match &error {
			Error::StatusCode(code) => *code == 429 || *code >= 500,
			Error::Io(error) if error.kind() == ErrorKind::Interrupted => return problem(STOPPED),
			Error::Io(error) => !matches!(error.kind(), ErrorKind::StorageFull | ErrorKind::PermissionDenied),
			Error::RequireHttpsOnly(_) | Error::Json(_) | Error::BadUri(_) => false,
			_ => true,
		};
		if again && one < TRIES {
			thread::sleep(Duration::from_millis(500 * one * one));
			continue;
		}
		return Err(Problem(match error {
			Error::StatusCode(404 | 410) => format!("{site} doesn't have this any more."),
			Error::StatusCode(429) => format!("{site} says that this was too much at once. Try again in a minute."),
			Error::StatusCode(code) => format!("{site} has a problem right now (error {code}). Try again later."),
			Error::Json(_) => format!("{site} gave an answer that this launcher doesn't understand."),
			Error::Io(error) if error.kind() == ErrorKind::InvalidData => {
				format!("A file from {site} was not the right one, so it was thrown away. Try again.")
			}
			Error::Io(error) if error.kind() == ErrorKind::StorageFull => "This disk is full.".to_owned(),
			Error::Io(error) if error.kind() == ErrorKind::PermissionDenied => format!("Windows doesn't let the launcher save a file: {error}"),
			_ => format!("Could not reach {site}. Is this PC online?"),
		}));
	}
	unreachable!()
}

fn site(url: &str) -> &str {
	let host = url.split('/').nth(2).unwrap_or(url);
	match host {
		"api.modrinth.com" | "cdn.modrinth.com" => "Modrinth",
		"github.com" | "raw.githubusercontent.com" => "GitHub",
		_ => host,
	}
}
