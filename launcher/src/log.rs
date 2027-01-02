//! The launcher's own log, for finding out what went wrong on somebody else's computer. It never leaves that computer by itself.

use std::fs::{self, File, OpenOptions};
use std::io::Write;
use std::path::Path;
use std::sync::{Mutex, OnceLock};
use std::time::{SystemTime, UNIX_EPOCH};

const MOST_BYTES: u64 = 1 << 20;

static LOG: OnceLock<Mutex<File>> = OnceLock::new();

pub fn open(path: &Path) {
	let _ = path.parent().map(fs::create_dir_all);
	let full = fs::metadata(path).is_ok_and(|about| about.len() > MOST_BYTES);
	if let Ok(file) = OpenOptions::new().create(true).write(true).append(!full).truncate(full).open(path) {
		let _ = LOG.set(Mutex::new(file));
	}
}

pub fn write(text: &str) {
	if cfg!(debug_assertions) {
		eprintln!("{text}");
	}
	if let Some(Ok(mut file)) = LOG.get().map(Mutex::lock) {
		let _ = writeln!(file, "{} {text}", now());
	}
}

/// The time as "2026-12-29 22:04:05", in UTC.
fn now() -> String {
	let seconds = SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |time| time.as_secs());
	let (year, month, day) = date(seconds / 86400);
	format!("{year}-{month:02}-{day:02} {:02}:{:02}:{:02}", seconds / 3600 % 24, seconds / 60 % 60, seconds % 60)
}

/// The date that many days after the first of January 1970. A year starts in March here, so that a leap day is the last one of it.
fn date(days: u64) -> (u64, u64, u64) {
	let days = days + 719_468;
	let (era, day) = (days / 146_097, days % 146_097);
	let year = (day - day / 1460 + day / 36_524 - day / 146_096) / 365;
	let day = day - (365 * year + year / 4 - year / 100);
	let month = (5 * day + 2) / 153;
	(era * 400 + year + u64::from(month >= 10), if month < 10 { month + 3 } else { month - 9 }, day - (153 * month + 2) / 5 + 1)
}

#[cfg(test)]
mod tests {
	#[test]
	fn dates() {
		assert_eq!(super::date(0), (1970, 1, 1));
		assert_eq!(super::date(11_016), (2000, 2, 29));
		assert_eq!(super::date(20_816), (2026, 12, 29));
	}
}
