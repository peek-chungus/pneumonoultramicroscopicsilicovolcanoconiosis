//! What went wrong, in words for the player.

use serde::Serialize;
use serde_json::Value;
use std::fmt::Display;

#[derive(Clone, Debug, PartialEq)]
pub struct Problem(pub String);

pub type Result<T> = std::result::Result<T, Problem>;

pub fn problem<T>(text: impl Into<String>) -> Result<T> {
	Err(Problem(text.into()))
}

/// Something that the player has to know or decide. The pages show it over everything else.
#[derive(Clone, Debug, PartialEq, Serialize)]
pub struct Trouble {
	pub title: String,
	pub text: String,
	/// What would help. Without one, there is nothing to do but to read it.
	pub way_out: Option<WayOut>,
}

#[derive(Clone, Debug, PartialEq, Serialize)]
pub struct WayOut {
	/// The words on its button.
	pub label: String,
	/// What the page then asks this program for, one after the other.
	pub calls: Vec<(&'static str, Value)>,
}

/// "A", "A and B" or "A, B and C"
pub fn listed(mut names: Vec<&str>) -> String {
	let last = names.pop().unwrap_or_default();
	if names.is_empty() { last.to_owned() } else { format!("{} and {last}", names.join(", ")) }
}

/// Adds what the program was doing to an error from the system or a library.
pub trait Doing<T> {
	fn doing(self, what: impl Display) -> Result<T>;
}

impl<T, E: Display> Doing<T> for std::result::Result<T, E> {
	fn doing(self, what: impl Display) -> Result<T> {
		self.map_err(|error| {
			let text = format!("{what}: {error}");
			crate::log::write(&text);
			Problem(text)
		})
	}
}
