//! Stands in for Prism Launcher when try_setup.mjs tries the launcher on Windows. It writes down what it was asked to do, waits a
//! moment and opens a window like the game's, for a few seconds.

#[cfg(windows)]
fn main() {
	use std::ptr::{null, null_mut};
	use std::time::Duration;
	use std::{env, fs, thread};
	use windows_sys::Win32::UI::WindowsAndMessaging::{CreateWindowExW, DefWindowProcW, RegisterClassW, WNDCLASSW, WS_OVERLAPPEDWINDOW, WS_VISIBLE};

	let program = env::current_exe().unwrap();
	fs::write(program.with_file_name("asked.txt"), env::args().skip(1).collect::<Vec<_>>().join("\n")).unwrap();
	thread::sleep(Duration::from_secs(3));
	let name: Vec<u16> = "GLFW30\0".encode_utf16().collect();
	let class = WNDCLASSW { lpfnWndProc: Some(DefWindowProcW), lpszClassName: name.as_ptr(), ..Default::default() };
	// SAFETY: the name ends with a zero and lives until the end.
	unsafe {
		RegisterClassW(&class);
		CreateWindowExW(0, name.as_ptr(), name.as_ptr(), WS_OVERLAPPEDWINDOW | WS_VISIBLE, 0, 0, 640, 360, null_mut(), null_mut(), null_mut(), null());
	}
	thread::sleep(Duration::from_secs(5));
}

#[cfg(not(windows))]
fn main() {}
