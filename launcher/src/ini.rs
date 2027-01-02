//! Prism's settings files. They are written by Qt, which has its own rules for special letters.

/// The value of a key in the first part of the file.
pub fn get(text: &str, key: &str) -> Option<String> {
	lines(text).find_map(|line| value(line, key)).map(plain)
}

/// Sets some values and keeps everything else as it is.
pub fn set(text: &str, values: &[(&str, String)]) -> String {
	let mut new = String::from("[General]\n");
	let known = |line: &str| values.iter().any(|(key, _)| value(line, key).is_some());
	for line in lines(text).filter(|line| !line.trim().is_empty() && !known(line)) {
		new += line;
		new.push('\n');
	}
	for (key, value) in values {
		new += &format!("{key}={}\n", quoted(value));
	}
	if let Some(rest) = text.lines().skip(1).position(|line| line.starts_with('[')) {
		for line in text.lines().skip(rest + 1) {
			new += line;
			new.push('\n');
		}
	}
	new
}

fn lines(text: &str) -> impl Iterator<Item = &str> {
	text.lines().skip_while(|line| *line == "[General]").take_while(|line| !line.starts_with('['))
}

fn value<'a>(line: &'a str, key: &str) -> Option<&'a str> {
	line.strip_prefix(key)?.trim_start().strip_prefix('=').map(str::trim)
}

fn quoted(value: &str) -> String {
	let mut text = String::new();
	for letter in value.chars() {
		match letter {
			'"' | '\\' => text.extend(['\\', letter]),
			'\n' => text += "\\n",
			'\r' => text += "\\r",
			'\t' => text += "\\t",
			_ => text.push(letter),
		}
	}
	// Without them, Qt takes ";" for the start of a comment and "," for the end of one value in a list.
	if value.contains([';', ',', '=', '"']) || value.starts_with(' ') || value.ends_with(' ') { format!("\"{text}\"") } else { text }
}

fn plain(value: &str) -> String {
	let (mut text, mut letters) = (String::new(), value.chars().peekable());
	while let Some(letter) = letters.next() {
		match letter {
			'"' => {}
			'\\' => match letters.next() {
				Some('n') => text.push('\n'),
				Some('r') => text.push('\r'),
				Some('t') => text.push('\t'),
				Some('x') => {
					let mut number = 0;
					while let Some(digit) = letters.peek().and_then(|letter| letter.to_digit(16)) {
						number = number * 16 + digit;
						letters.next();
					}
					text.extend(char::from_u32(number));
				}
				other => text.extend(other),
			},
			_ => text.push(letter),
		}
	}
	text
}

#[cfg(test)]
mod tests {
	use super::*;

	#[test]
	fn keeps_what_it_does_not_know() {
		let old = "[General]\nConfigVersion=1.3\nJvmArgs=-Xold\nname=Old\ntotalTimePlayed=99\n\n[UI]\nJvmArgs=other\n";
		let new = set(old, &[("name", "New".to_owned()), ("JvmArgs", "-Da=b;c \"d\\e\"".to_owned())]);
		assert_eq!(new, "[General]\nConfigVersion=1.3\ntotalTimePlayed=99\nname=New\nJvmArgs=\"-Da=b;c \\\"d\\\\e\\\"\"\n[UI]\nJvmArgs=other\n");
		assert_eq!(get(&new, "JvmArgs").unwrap(), "-Da=b;c \"d\\e\"");
		assert_eq!(set(&new, &[("name", "New".to_owned()), ("JvmArgs", "-Da=b;c \"d\\e\"".to_owned())]), new);
	}

	#[test]
	fn reads_qt() {
		assert_eq!(get("[General]\nInstanceDir=C:/My Games/\\x416/\\x42f\n", "InstanceDir").unwrap(), "C:/My Games/Ж/Я");
		assert_eq!(get("[General]\nInstanceDir=\"D:\\\\a, b\"\n", "InstanceDir").unwrap(), "D:\\a, b");
		assert_eq!(get("[General]\nInstanceDirBookmark=x\n[Other]\nInstanceDir=y", "InstanceDir"), None);
		assert_eq!(get("", "InstanceDir"), None);
	}
}
