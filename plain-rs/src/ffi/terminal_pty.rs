//! Linux PTY operations not exposed by the Android SDK.
//! Used only by the Android shell-UID Shizuku UserService.

use std::ffi::{CStr, c_char, c_int, c_void};
use std::fs::{File, OpenOptions};
use std::os::fd::{AsRawFd, IntoRawFd};
use std::os::unix::fs::OpenOptionsExt;

// Android NDK Linux UAPI (asm-generic/fcntl.h and asm-generic/ioctls.h).
const O_NOCTTY: c_int = 0o400;
const O_NONBLOCK: c_int = 0o4000;
const TIOCSWINSZ: c_int = 0x5414;

#[repr(C)]
struct WindowSize {
    rows: u16,
    cols: u16,
    x_pixels: u16,
    y_pixels: u16,
}

unsafe extern "C" {
    fn grantpt(fd: c_int) -> c_int;
    fn unlockpt(fd: c_int) -> c_int;
    fn ptsname_r(fd: c_int, buf: *mut c_char, len: usize) -> c_int;
    fn ioctl(fd: c_int, request: c_int, ...) -> c_int;
}

fn resize(fd: c_int, cols: c_int, rows: c_int) -> bool {
    if !(1..=1000).contains(&cols) || !(1..=1000).contains(&rows) {
        return false;
    }
    let window = WindowSize {
        rows: rows as u16,
        cols: cols as u16,
        x_pixels: 0,
        y_pixels: 0,
    };
    // SAFETY: The kernel reads a `struct winsize` through a live pointer.
    unsafe { ioctl(fd, TIOCSWINSZ, &window as *const WindowSize) == 0 }
}

fn open_pty(cols: c_int, rows: c_int) -> Option<(File, u32)> {
    let master = OpenOptions::new()
        .read(true)
        .write(true)
        .custom_flags(O_NOCTTY | O_NONBLOCK)
        .open("/dev/ptmx")
        .ok()?;
    let fd = master.as_raw_fd();
    let mut name = [0 as c_char; 64];
    // SAFETY: The file descriptor is open and the buffer is valid for the stated size.
    if unsafe {
        grantpt(fd) != 0 || unlockpt(fd) != 0 || ptsname_r(fd, name.as_mut_ptr(), name.len()) != 0
    } || !resize(fd, cols, rows)
    {
        return None;
    }
    // SAFETY: A successful ptsname_r writes a NUL-terminated name.
    let path = unsafe { CStr::from_ptr(name.as_ptr()) }.to_str().ok()?;
    let number = path.strip_prefix("/dev/pts/")?.parse::<u32>().ok()?;
    Some((master, number))
}

// The unused JNI environment and receiver are opaque pointers.
#[unsafe(no_mangle)]
extern "system" fn Java_com_ismartcoding_plain_rust_host_terminal_TerminalPtyNative_open(
    _: *mut c_void,
    _: *mut c_void,
    cols: i32,
    rows: i32,
) -> i64 {
    open_pty(cols, rows).map_or(-1, |(master, number)| {
        // Kotlin adopts the transferred descriptor and owns its lifetime.
        (i64::from(master.into_raw_fd()) << 32) | i64::from(number)
    })
}

#[unsafe(no_mangle)]
extern "system" fn Java_com_ismartcoding_plain_rust_host_terminal_TerminalPtyNative_resize(
    _: *mut c_void,
    _: *mut c_void,
    fd: i32,
    cols: i32,
    rows: i32,
) -> u8 {
    u8::from(resize(fd, cols, rows))
}

#[cfg(test)]
#[path = "../../tests/unit/terminal_pty.rs"]
mod tests;
