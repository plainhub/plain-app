use super::{open_pty, resize};
use std::fs::File;
use std::io::{self, Read, Write};
use std::os::fd::AsRawFd;
use std::process::Command;
use std::{
    thread,
    time::{Duration, Instant},
};

fn read_until(fd: &mut File, expected: &str) {
    let mut seen = Vec::new();
    let deadline = Instant::now() + Duration::from_secs(3);
    while Instant::now() < deadline {
        let mut buffer = [0; 4096];
        match fd.read(&mut buffer) {
            Ok(count) => {
                seen.extend_from_slice(&buffer[..count]);
                if seen
                    .windows(expected.len())
                    .any(|bytes| bytes == expected.as_bytes())
                {
                    return;
                }
            }
            Err(error) if error.kind() == io::ErrorKind::WouldBlock => (),
            Err(error) => panic!("terminal read failed: {error}"),
        }
        thread::sleep(Duration::from_millis(15));
    }
    panic!(
        "terminal output did not arrive: {:?}",
        String::from_utf8_lossy(&seen)
    );
}

struct ShellFixture {
    child: std::process::Child,
    master: Option<File>,
}

impl ShellFixture {
    fn open(cols: i32, rows: i32) -> Self {
        let (master, slave) = open_pty(cols, rows).expect("allocate pseudo-terminal");
        let child = Command::new("/system/bin/setsid")
            .args([
                "/system/bin/sh",
                "-c",
                r#"exec 3<>"$1" || exit 1; printf R; exec /system/bin/sh -i <&3 >&3 2>&3 3>&-"#,
                "plain-terminal",
                &format!("/dev/pts/{slave}"),
            ])
            .stdout(std::process::Stdio::piped())
            .spawn()
            .expect("start interactive shell");
        let mut fixture = Self {
            child,
            master: Some(master),
        };
        let mut ready = [0];
        fixture
            .child
            .stdout
            .take()
            .unwrap()
            .read_exact(&mut ready)
            .unwrap();
        assert_eq!(&ready, b"R");
        fixture
    }

    fn master(&mut self) -> &mut File {
        self.master.as_mut().unwrap()
    }

    fn wait_for_exit(&mut self) -> std::process::ExitStatus {
        let deadline = Instant::now() + Duration::from_secs(3);
        while Instant::now() < deadline {
            if let Some(status) = self.child.try_wait().unwrap() {
                return status;
            }
            thread::sleep(Duration::from_millis(15));
        }
        panic!("terminal shell did not exit");
    }
}

impl Drop for ShellFixture {
    fn drop(&mut self) {
        self.master.take();
        let _ = self.child.kill();
        let _ = self.child.wait();
    }
}

#[test]
fn interactive_shell_uses_one_pty_for_input_output_resize_and_interrupt() {
    let mut fixture = ShellFixture::open(84, 29);
    let master = fixture.master();
    master.write_all(b"test -t 0; echo TTY-$?\n").unwrap();
    read_until(master, "TTY-0");
    master.write_all(b"stty size\n").unwrap();
    read_until(master, "29 84");
    assert!(resize(master.as_raw_fd(), 96, 34));
    master.write_all(b"stty size\n").unwrap();
    read_until(master, "34 96");
    master.write_all(b"sleep 30\n").unwrap();
    thread::sleep(Duration::from_millis(200));
    master.write_all(&[3]).unwrap();
    master.write_all(b"echo INTERRUPTED-$?\n").unwrap();
    read_until(master, "INTERRUPTED-130");
    master
        .write_all("printf 'shell=%s\\n' 活着\n".as_bytes())
        .unwrap();
    read_until(master, "shell=活着");
    master.write_all(b"exit 7\n").unwrap();
    assert_eq!(fixture.wait_for_exit().code(), Some(7));
}

#[test]
fn closing_the_master_hangs_up_the_shell() {
    let mut fixture = ShellFixture::open(84, 29);
    let master = fixture.master();
    master
        .write_all(b"printf 'hello-%s\\n' terminal; sleep 30\n")
        .unwrap();
    read_until(master, "hello-terminal");
    fixture.master.take();
    assert!(!fixture.wait_for_exit().success());
}

#[test]
fn invalid_size_is_rejected() {
    assert!(open_pty(0, 24).is_none());
    assert!(open_pty(80, 1001).is_none());
}
