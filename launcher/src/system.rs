//! What only the operating system can do. The launcher is made for Windows. The Linux half is only there to try the rest on.

pub use os::*;
use std::io;
use std::path::PathBuf;

/// Where the launcher keeps everything: %LOCALAPPDATA%\Magma Client.
pub fn data_folder() -> Option<PathBuf> {
	#[cfg(feature = "dev")]
	if let Some(folder) = std::env::var_os("MAGMA_DATA") {
		return Some(folder.into());
	}
	Some(local_data()?.join("Magma Client"))
}

/// Where the launcher itself is installed, with the files that came with it.
pub fn program_folder() -> io::Result<PathBuf> {
	#[cfg(feature = "dev")]
	if let Some(folder) = std::env::var_os("MAGMA_PROGRAM") {
		return Ok(folder.into());
	}
	Ok(std::env::current_exe()?.parent().map(PathBuf::from).unwrap_or_default())
}

#[cfg(windows)]
mod os {
	use std::ffi::OsStr;
	use std::fs::OpenOptions;
	use std::io;
	use std::os::windows::ffi::OsStrExt;
	use std::os::windows::fs::OpenOptionsExt;
	use std::path::{Path, PathBuf};
	use std::ptr::{null, null_mut};
	use std::thread;
	use std::time::Duration;
	use windows_sys::Win32::Foundation::{CloseHandle, INVALID_HANDLE_VALUE};
	use windows_sys::Win32::Storage::FileSystem::GetDiskFreeSpaceExW;
	use windows_sys::Win32::System::Diagnostics::ToolHelp::{CreateToolhelp32Snapshot, PROCESSENTRY32W, Process32FirstW, Process32NextW, TH32CS_SNAPPROCESS};
	use windows_sys::Win32::System::SystemInformation::{GlobalMemoryStatusEx, MEMORYSTATUSEX};
	use windows_sys::Win32::UI::Shell::{
		FO_DELETE, FOF_ALLOWUNDO, FOF_NOCONFIRMATION, FOF_NOERRORUI, FOF_SILENT, SHFILEOPSTRUCTW, SHFileOperationW, ShellExecuteW,
	};
	use windows_sys::Win32::UI::WindowsAndMessaging::{
		FindWindowExW, FindWindowW, IsIconic, IsWindowVisible, MB_ICONERROR, MB_OK, MessageBoxW, SW_RESTORE, SW_SHOWNORMAL, SetForegroundWindow, ShowWindow,
	};
	use winreg::RegKey;
	use winreg::enums::HKEY_CURRENT_USER;

	fn wide(text: impl AsRef<OsStr>) -> Vec<u16> {
		text.as_ref().encode_wide().chain([0]).collect()
	}

	pub fn local_data() -> Option<PathBuf> {
		std::env::var_os("LOCALAPPDATA").map(PathBuf::from)
	}

	/// How much memory the PC has, in megabytes.
	pub fn memory() -> u32 {
		let mut status = MEMORYSTATUSEX { dwLength: size_of::<MEMORYSTATUSEX>() as u32, ..Default::default() };
		// SAFETY: it only writes into the struct, whose size is in it.
		unsafe { GlobalMemoryStatusEx(&mut status) };
		(status.ullTotalPhys >> 20) as u32
	}

	/// How much space is left on the disk with this folder, in bytes. Nothing if Windows doesn't say it.
	pub fn free_space(folder: &Path) -> Option<u64> {
		let (folder, mut free) = (wide(folder), 0);
		// SAFETY: the text ends with a zero and lives until the call is over, and it only writes into the number.
		let known = unsafe { GetDiskFreeSpaceExW(folder.as_ptr(), &mut free, null_mut(), null_mut()) };
		(known != 0).then_some(free)
	}

	/// Opens a folder, a file or a web page the way a double click does.
	pub fn open(what: impl AsRef<OsStr>) -> io::Result<()> {
		let (verb, what) = (wide("open"), wide(what));
		// SAFETY: both texts end with a zero and live until the call is over.
		let result = unsafe { ShellExecuteW(null_mut(), verb.as_ptr(), what.as_ptr(), null(), null(), SW_SHOWNORMAL) };
		// Everything above 32 means that it worked. That is from the time of 16-bit Windows.
		if result as usize > 32 { Ok(()) } else { Err(io::Error::from_raw_os_error(result as i32)) }
	}

	/// Moves a file or a folder to the recycle bin.
	pub fn recycle(path: &Path) -> io::Result<()> {
		let mut from = wide(path);
		// A list of names ends with a second zero.
		from.push(0);
		let flags = (FOF_ALLOWUNDO | FOF_NOCONFIRMATION | FOF_NOERRORUI | FOF_SILENT) as u16;
		let mut operation = SHFILEOPSTRUCTW { wFunc: FO_DELETE, pFrom: from.as_ptr(), fFlags: flags, ..Default::default() };
		// SAFETY: the struct and the list of names live until the call is over.
		match unsafe { SHFileOperationW(&mut operation) } {
			0 => Ok(()),
			error => Err(io::Error::from_raw_os_error(error)),
		}
	}

	/// Makes a folder that shows what is inside another one. A junction, because Windows only lets administrators make other links.
	pub fn link(target: &Path, link: &Path) -> io::Result<()> {
		junction::create(target, link)
	}

	pub fn linked_to(link: &Path) -> Option<PathBuf> {
		junction::get_target(link).ok()
	}

	/// Whether a program with this file name is running.
	pub fn is_running(name: &str) -> bool {
		// SAFETY: the list of programs is closed at the end, and the struct says how big it is.
		unsafe {
			let list = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
			if list == INVALID_HANDLE_VALUE {
				return false;
			}
			let mut entry = PROCESSENTRY32W { dwSize: size_of::<PROCESSENTRY32W>() as u32, ..Default::default() };
			let mut more = Process32FirstW(list, &mut entry);
			let mut found = false;
			while more != 0 && !found {
				let length = entry.szExeFile.iter().position(|&letter| letter == 0).unwrap_or(entry.szExeFile.len());
				found = String::from_utf16_lossy(&entry.szExeFile[..length]).eq_ignore_ascii_case(name);
				more = Process32NextW(list, &mut entry);
			}
			CloseHandle(list);
			found
		}
	}

	/// Whether another program has this file open. A virus scanner may have it too, but only for a moment.
	pub fn is_open(path: &Path) -> bool {
		const SHARING_VIOLATION: i32 = 32;
		let open = || OpenOptions::new().read(true).share_mode(0).open(path).is_err_and(|error| error.raw_os_error() == Some(SHARING_VIOLATION));
		(0..5).all(|_| {
			let still = open();
			if still {
				thread::sleep(Duration::from_millis(100));
			}
			still
		})
	}

	/// How many windows of games there are. Minecraft and everything else that is made with GLFW has this name for its windows.
	pub fn game_windows() -> usize {
		let class = wide("GLFW30");
		let (mut count, mut last) = (0, null_mut());
		loop {
			// SAFETY: the name ends with a zero, and a window that is gone in the meantime only ends the search.
			last = unsafe { FindWindowExW(null_mut(), last, class.as_ptr(), null()) };
			if last.is_null() {
				return count;
			}
			// SAFETY: as above.
			count += usize::from(unsafe { IsWindowVisible(last) } != 0);
		}
	}

	/// A text from the registry, from the part that belongs to this user.
	pub fn registry(key: &str, value: &str) -> Option<String> {
		RegKey::predef(HKEY_CURRENT_USER).open_subkey(key).ok()?.get_value(value).ok()
	}

	/// Asks the player for files with the window that Windows has for that.
	pub fn pick(title: &str, kind: &str, endings: &[&str], many: bool) -> Option<Vec<PathBuf>> {
		let dialog = rfd::FileDialog::new().set_title(title).add_filter(kind, endings);
		if many { dialog.pick_files() } else { dialog.pick_file().map(|file| vec![file]) }
	}

	/// For when the launcher can't open its own window.
	pub fn say(title: &str, text: &str) {
		let (title, text) = (wide(title), wide(text));
		// SAFETY: both texts end with a zero and live until the player closes the box.
		unsafe { MessageBoxW(null_mut(), text.as_ptr(), title.as_ptr(), MB_OK | MB_ICONERROR) };
	}

	/// If the launcher is open already, puts its window in front. Returns whether it was.
	pub fn show_open_window(class: &str) -> bool {
		let class = wide(class);
		// SAFETY: the name ends with a zero, and a window that is gone in the meantime does no harm.
		unsafe {
			let window = FindWindowW(class.as_ptr(), null());
			if window.is_null() {
				return false;
			}
			if IsIconic(window) != 0 {
				ShowWindow(window, SW_RESTORE);
			}
			SetForegroundWindow(window);
			true
		}
	}
}

#[cfg(not(windows))]
mod os {
	use std::ffi::OsStr;
	use std::io;
	use std::path::{Path, PathBuf};
	use std::{env, fs};

	pub fn local_data() -> Option<PathBuf> {
		env::var_os("HOME").map(|home| Path::new(&home).join(".local/share"))
	}

	pub fn memory() -> u32 {
		let info = fs::read_to_string("/proc/meminfo").unwrap_or_default();
		info.split_whitespace().nth(1).and_then(|total| total.parse::<u32>().ok()).unwrap_or(0) >> 10
	}

	pub fn free_space(_: &Path) -> Option<u64> {
		None
	}

	pub fn open(what: impl AsRef<OsStr>) -> io::Result<()> {
		std::process::Command::new("xdg-open").arg(what).spawn().map(drop)
	}

	pub fn recycle(path: &Path) -> io::Result<()> {
		if path.is_dir() { fs::remove_dir_all(path) } else { fs::remove_file(path) }
	}

	pub fn link(target: &Path, link: &Path) -> io::Result<()> {
		std::os::unix::fs::symlink(target, link)
	}

	pub fn linked_to(link: &Path) -> Option<PathBuf> {
		fs::read_link(link).ok()
	}

	pub fn is_running(_: &str) -> bool {
		false
	}

	pub fn is_open(_: &Path) -> bool {
		false
	}

	pub fn game_windows() -> usize {
		0
	}

	pub fn registry(_: &str, _: &str) -> Option<String> {
		None
	}

	/// Tests say with this what the player would pick.
	pub fn pick(_: &str, _: &str, _: &[&str], _: bool) -> Option<Vec<PathBuf>> {
		env::var_os("MAGMA_PICK").map(|files| env::split_paths(&files).collect())
	}

	pub fn say(title: &str, text: &str) {
		eprintln!("{title}: {text}");
	}

	pub fn show_open_window(_: &str) -> bool {
		false
	}
}
