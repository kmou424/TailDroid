use std::{
    fs,
    io::{BufRead, BufReader, Write},
    os::unix::{
        fs::{FileTypeExt, MetadataExt, PermissionsExt},
        net::UnixListener,
    },
    path::PathBuf,
    sync::atomic::{AtomicUsize, Ordering},
};

use super::*;

pub(super) struct Fixture {
    rt: Runtime,
    root: PathBuf,
}

impl Fixture {
    pub(super) fn new() -> Self {
        static NEXT: AtomicUsize = AtomicUsize::new(0);
        let base = Path::new(env!("CARGO_MANIFEST_DIR")).join("target");
        fs::create_dir_all(&base).unwrap();
        let root = loop {
            let root = base.join(format!(
                "ctl-test-{}-{}",
                std::process::id(),
                NEXT.fetch_add(1, Ordering::Relaxed)
            ));
            match fs::create_dir(&root) {
                Ok(()) => break root,
                Err(error) if error.kind() == io::ErrorKind::AlreadyExists => continue,
                Err(error) => panic!("{error}"),
            }
        };
        let rt = Runtime::new(
            root.join("mod \"q\"\\dir"),
            root.join("data"),
            root.join("proc"),
            Some(root.join("missing-ip").into_os_string()),
        );
        fs::create_dir_all(rt.module.join("bin")).unwrap();
        fs::create_dir_all(&rt.run).unwrap();
        fs::create_dir_all(&rt.proc).unwrap();
        fs::write(
            rt.prop(),
            "id=taildroid\nversion=1.2.3\nversionCode=00042\ndescription=TailDroid",
        )
        .unwrap();
        Self { rt, root }
    }

    fn ctl(&self, args: &[&str]) -> Result<(u8, String)> {
        let mut out = Vec::new();
        let code = run(&self.rt, args, &mut out)?;
        Ok((code, String::from_utf8(out)?))
    }

    pub(super) fn stub(&self, name: &str, script: &str) -> PathBuf {
        let path = self.rt.module.join("bin").join(name);
        atomic_write(&path, format!("#!/bin/sh\n{script}\n").as_bytes(), 0o755).unwrap();
        path
    }

    fn register_daemon(&self, pid: u32) -> PathBuf {
        let proc = self.rt.proc.join(pid.to_string());
        fs::create_dir(&proc).unwrap();
        fs::write(proc.join("comm"), "tailscaled\n").unwrap();
        fs::write(proc.join("stat"), format!("{pid} (tailscaled) S 0\n")).unwrap();
        let socket_arg = self.rt.socket_arg().into_string().unwrap();
        fs::write(proc.join("cmdline"), format!("tailscaled\0{socket_arg}\0")).unwrap();
        fs::write(self.rt.run.join("tailscaled.pid"), format!("{pid}\n")).unwrap();
        proc
    }

    fn with_localapi(&self, response: Vec<u8>, client: impl FnOnce(&Path)) -> (String, String) {
        use std::{thread, time::Duration};

        let path = self.rt.socket();
        let cwd = std::env::current_dir().unwrap();
        let path = path.strip_prefix(&cwd).unwrap_or(&path);
        let listener = UnixListener::bind(path).unwrap();
        let worker = thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            stream
                .set_read_timeout(Some(Duration::from_secs(2)))
                .unwrap();
            let mut reader = BufReader::new(&stream);
            let mut headers = String::new();
            let mut length = 0;
            loop {
                let start = headers.len();
                assert_ne!(reader.read_line(&mut headers).unwrap(), 0);
                let header = &headers[start..];
                if let Some(size) = header.strip_prefix("Content-Length: ") {
                    length = size.trim_end().parse().unwrap();
                }
                if header == "\r\n" {
                    break;
                }
            }
            let mut body = vec![0; length];
            reader.read_exact(&mut body).unwrap();
            stream.write_all(&response).unwrap();
            (headers, String::from_utf8(body).unwrap())
        });
        client(path);
        let request = worker.join().unwrap();
        remove_file(path).unwrap();
        assert!(request.0.contains("\r\nHost: local-tailscaled.sock\r\n"));
        assert!(request.0.contains("\r\nConnection: close\r\n"));
        assert!(!request.0.contains("Origin:"));
        assert!(!request.0.contains("Referer:"));
        request
    }
}

impl Drop for Fixture {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.root);
    }
}

const DEFAULT_CONF: &str = concat!(
    "AUTO_START=true\nTUN_MODE=kernel\nDNS_MODE=kernel\nTUN_NAME=tailscale0\nPORT=41641\n",
    "PROXY_LISTEN=\nDNS_LISTEN=\n",
    "TAILDROP_DIR=/sdcard/Download/Taildrop\nTAILDROP_AUTO_RECEIVE=true\n",
    "VERBOSE=0\nEXTRA_DAEMON_FLAGS=\nWAKE_MODE=off\n",
    "APP_SPLIT_MODE=off\nAPP_SPLIT_PACKAGES=\n",
);

#[test]
fn service_log_rotates_on_second_open() {
    let f = Fixture::new();
    let run_dir = f.root.join("new").join("run");
    let path = run_dir.join("service.log");
    let backup = run_dir.join("service.log.bak");
    let stale = b"logcat: Unexpected EOF!\n";

    let (mut log, rotated) = supervise::rotate_service_log(&run_dir).unwrap();
    assert!(!rotated);
    assert!(!backup.exists());
    assert_eq!(log.metadata().unwrap().mode() & 0o777, 0o600);
    log.write_all(stale).unwrap();
    drop(log);

    let (log, rotated) = supervise::rotate_service_log(&run_dir).unwrap();
    assert!(rotated);
    assert_eq!(fs::read(backup).unwrap(), stale);
    assert_eq!(log.metadata().unwrap().mode() & 0o777, 0o600);
    assert!(fs::read(path).unwrap().is_empty());
}

#[test]
fn supervisor_log_line_has_structured_prefix() {
    assert_eq!(
        supervise::format_log_line(
            "2026/12/01 07:08:09",
            "WARN",
            "cannot start boot logcat: test"
        ),
        "2026/12/01 07:08:09 [WARN] supervise: cannot start boot logcat: test",
    );
}

#[test]
fn supervisor_boot_wait_is_capped_but_not_cut_off_after_180_seconds() {
    use std::time::{Duration, Instant};

    let start = Instant::now();
    let mut boot = supervise::BootWait::new(start);
    let mut now = start;
    for delay in [1, 2, 5, 15, 30, 30, 30, 30, 30, 30] {
        assert!(!boot.observe(now, false, || false));
        now += Duration::from_secs(delay);
        assert_eq!(boot.deadline, Some(now));
    }

    let ready_at = now - Duration::from_secs(1);
    assert!(ready_at - start > Duration::from_secs(180));
    assert!(!boot.observe(ready_at, false, || panic!("not yet due")));
    assert!(boot.observe(ready_at, true, || true));
    assert_eq!(boot.deadline, None);
    assert!(!boot.observe(now, true, || panic!("boot already handled")));
}

#[test]
fn supervisor_boot_wait_recovers_without_a_logcat_event() {
    use std::time::{Duration, Instant};

    let start = Instant::now();
    let mut boot = supervise::BootWait::new(start);
    let mut now = start;
    let ready_at = start + Duration::from_secs(181);
    while !boot.observe(now, false, || now >= ready_at) {
        now = boot.deadline.unwrap();
        assert!(now <= ready_at + Duration::from_secs(30));
    }
    assert!(now >= ready_at);
    assert_eq!(boot.deadline, None);
}

#[test]
fn supervisor_boot_probe_requires_success_and_the_expected_value() {
    use std::time::Duration;

    let f = Fixture::new();
    for (script, ready) in [
        ("printf '1\\n\\n'", true),
        ("printf '0\\n'", false),
        ("printf '1\\n'; exit 1", false),
    ] {
        let cmd = command(f.stub("getprop", script));
        assert_eq!(
            supervise::boot_probe(cmd, Duration::from_secs(2)).unwrap(),
            ready
        );
    }
}

fn assert_child_reaped(pid: u32) {
    // SAFETY: pid names the spawned test child; no exit status output is requested.
    let result = unsafe { libc::waitpid(pid as libc::pid_t, std::ptr::null_mut(), libc::WNOHANG) };
    assert_eq!(result, -1);
    assert_eq!(
        io::Error::last_os_error().raw_os_error(),
        Some(libc::ECHILD)
    );
}

#[test]
fn supervisor_boot_probe_times_out_kills_and_reaps_getprop() {
    use std::time::{Duration, Instant};

    let f = Fixture::new();
    let mut cmd = command(f.stub("getprop", "exec sleep 10"));
    let mut child = spawn_command(&mut cmd).unwrap();
    let start = Instant::now();
    let timeout = Duration::from_millis(100);
    let error = supervise::wait_for_probe(&mut child, timeout).unwrap_err();
    assert_eq!(error.kind(), io::ErrorKind::TimedOut);
    assert!((timeout..Duration::from_secs(5)).contains(&start.elapsed()));
    assert_eq!(
        child.try_wait().unwrap().unwrap().signal(),
        Some(libc::SIGKILL)
    );
    assert_child_reaped(child.id());
}

#[test]
fn supervisor_reaps_daemon_if_reaper_thread_cannot_spawn() {
    let child = Command::new("sleep").arg("10").spawn().unwrap();
    let pid = child.id();
    let error =
        supervise::spawn_reaper(child, |_| Err(io::ErrorKind::WouldBlock.into())).unwrap_err();
    assert_eq!(error.kind(), io::ErrorKind::WouldBlock);
    assert_child_reaped(pid);
}

#[test]
fn supervisor_crash_backoff_caps_and_resets_after_healthy_uptime() {
    use std::time::{Duration, Instant};

    let mut recovery = supervise::Recovery::default();
    let mut now = Instant::now();
    for seconds in [2, 5, 15, 30, 60, 60] {
        let delay = recovery.schedule(now, Duration::from_secs(59));
        assert_eq!(delay, Duration::from_secs(seconds));
        now += delay;
        assert_eq!(recovery.deadline, Some(now));
    }
    assert_eq!(
        recovery.schedule(now, Duration::from_secs(60)),
        Duration::from_secs(2)
    );
    assert_eq!(
        recovery.schedule(now, Duration::ZERO),
        Duration::from_secs(5)
    );
}

#[test]
fn supervisor_cancels_pending_restarts_on_stop_disable_or_remove() {
    use std::time::{Duration, Instant};

    let f = Fixture::new();
    let wanted = f.rt.run.join("daemon.wanted");
    for marker in [None, Some("disable"), Some("remove")] {
        fs::write(&wanted, "running\n").unwrap();
        let mut recovery = supervise::Recovery::default();
        let now = Instant::now();
        recovery.schedule(now, Duration::ZERO);
        recovery.schedule(now, Duration::ZERO);
        recovery.cancel_unless(f.rt.daemon_recovery_allowed());
        assert_eq!(recovery.deadline, Some(now + Duration::from_secs(5)));

        if let Some(marker) = marker {
            fs::write(f.rt.module.join(marker), "").unwrap();
        } else {
            f.ctl(&["stop"]).unwrap();
        }
        recovery.cancel_unless(f.rt.daemon_recovery_allowed());
        assert_eq!(recovery.deadline, None);
        if let Some(marker) = marker {
            fs::remove_file(f.rt.module.join(marker)).unwrap();
        }
        assert_eq!(
            recovery.schedule(now, Duration::ZERO),
            Duration::from_secs(2)
        );
    }
}

#[cfg(target_os = "linux")]
fn poll_with_retry<const N: usize>(
    fds: [Option<std::os::fd::BorrowedFd<'_>>; N],
    timeout: std::time::Duration,
) -> io::Result<[libc::c_short; N]> {
    let deadline = std::time::Instant::now() + timeout;
    loop {
        let remaining_ms = if timeout.is_zero() {
            0
        } else {
            deadline
                .saturating_duration_since(std::time::Instant::now())
                .as_millis()
                .min(i32::MAX as u128) as i32
        };
        match sys::linux::poll(fds, remaining_ms) {
            Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
            result => return result,
        }
    }
}

#[cfg(target_os = "linux")]
#[test]
fn supervisor_inotify_wakes_poll_for_stop_and_disable() {
    use std::{os::fd::AsFd, time::Duration};

    let f = Fixture::new();
    let module = sys::linux::inotify(&f.rt.module, 0).unwrap();
    let intent = sys::linux::inotify(&f.rt.run, libc::IN_CLOSE_WRITE).unwrap();
    let wait =
        |watch: &File| poll_with_retry([Some(watch.as_fd())], Duration::from_secs(5)).unwrap();

    fs::write(f.rt.module.join("disable"), "").unwrap();
    assert_eq!(wait(&module), [libc::POLLIN]);
    assert!(f.rt.blocked());

    f.ctl(&["stop"]).unwrap();
    assert_eq!(wait(&intent), [libc::POLLIN]);
    assert_eq!(f.rt.daemon_wanted().unwrap().as_deref(), Some("stopped"));
}

#[cfg(target_os = "linux")]
#[test]
fn supervisor_polls_external_pid_exit_and_schedules_recovery() {
    use std::{
        os::fd::AsRawFd,
        time::{Duration, Instant},
    };

    let f = Fixture::new();
    let mut child = Command::new("sleep").arg("10").spawn().unwrap();
    let proc = f.register_daemon(child.id());
    fs::write(f.rt.run.join("daemon.wanted"), "running\n").unwrap();
    let mut supervisor = supervise::Supervision::default();
    supervisor.reconcile_daemon(&f.rt).unwrap();
    let fd = supervisor.daemon_fd().unwrap();
    // SAFETY: fd is a live borrowed pidfd, and F_GETFD does not take a third argument.
    let flags = unsafe { libc::fcntl(fd.as_raw_fd(), libc::F_GETFD) };
    assert_eq!(flags, libc::FD_CLOEXEC);
    assert_eq!(poll_with_retry([Some(fd)], Duration::ZERO).unwrap(), [0]);

    child.kill().unwrap();
    let [events] = poll_with_retry([supervisor.daemon_fd()], Duration::from_secs(5)).unwrap();
    assert_ne!(events & libc::POLLIN, 0);
    assert_eq!(child.wait().unwrap().signal(), Some(libc::SIGKILL));
    fs::remove_dir_all(proc).unwrap();
    let before_exit = Instant::now();
    supervisor.daemon_exited(&f.rt, events);
    let delay = Duration::from_secs(2);
    assert!(
        (before_exit + delay..=Instant::now() + delay)
            .contains(&supervisor.recovery_deadline().unwrap())
    );
    assert!(supervisor.daemon_fd().is_none());
}

#[cfg(target_os = "linux")]
#[test]
fn supervisor_switches_external_pid_on_restart_without_recovering_an_intentional_stop() {
    use std::time::Duration;

    let f = Fixture::new();
    let mut old = Command::new("sleep").arg("10").spawn().unwrap();
    f.register_daemon(old.id());
    fs::write(f.rt.run.join("daemon.wanted"), "running\n").unwrap();
    let mut supervisor = supervise::Supervision::default();
    supervisor.reconcile_daemon(&f.rt).unwrap();
    assert!(supervisor.daemon_fd().is_some());

    let mut new = Command::new("sleep").arg("10").spawn().unwrap();
    let proc = f.register_daemon(new.id());
    supervisor.reconcile_daemon(&f.rt).unwrap();
    old.kill().unwrap();
    old.wait().unwrap();
    assert_eq!(
        poll_with_retry([supervisor.daemon_fd()], Duration::ZERO).unwrap(),
        [0]
    );

    fs::write(f.rt.run.join("daemon.wanted"), "stopped\n").unwrap();
    new.kill().unwrap();
    new.wait().unwrap();
    fs::remove_dir_all(proc).unwrap();
    let [events] = poll_with_retry([supervisor.daemon_fd()], Duration::from_secs(5)).unwrap();
    assert_ne!(events & libc::POLLIN, 0);
    supervisor.daemon_exited(&f.rt, events);
    assert!(supervisor.recovery_deadline().is_none());
    assert!(supervisor.daemon_fd().is_none());
}

#[test]
fn local_timestamp_has_fixed_format() {
    let timestamp = sys::local_timestamp();
    let layout = b"0000/00/00 00:00:00";
    assert_eq!(timestamp.len(), layout.len());
    assert!(
        timestamp.bytes().zip(layout).all(|(actual, &expected)| {
            if expected == b'0' {
                actual.is_ascii_digit()
            } else {
                actual == expected
            }
        }),
        "unexpected timestamp: {timestamp:?}",
    );
}

fn tzif_block(
    version: u8,
    wide: bool,
    types: &[(i32, bool, u8)],
    transitions: &[(i64, u8)],
    names: &[u8],
) -> Vec<u8> {
    let mut block = b"TZif".to_vec();
    block.push(version);
    block.extend_from_slice(&[0; 15]);
    for count in [
        types.len(),
        types.len(),
        0,
        transitions.len(),
        types.len(),
        names.len(),
    ] {
        block.extend_from_slice(&(count as u32).to_be_bytes());
    }
    for &(time, _) in transitions {
        if wide {
            block.extend_from_slice(&time.to_be_bytes());
        } else {
            block.extend_from_slice(&i32::try_from(time).unwrap().to_be_bytes());
        }
    }
    block.extend(transitions.iter().map(|&(_, index)| index));
    for &(offset, dst, name) in types {
        block.extend_from_slice(&offset.to_be_bytes());
        block.extend_from_slice(&[u8::from(dst), name]);
    }
    block.extend_from_slice(names);
    block.extend(std::iter::repeat_n(0, 2 * types.len()));
    block
}

fn tzif_v2(
    types: &[(i32, bool, u8)],
    transitions: &[(i64, u8)],
    names: &[u8],
    footer: &str,
) -> Vec<u8> {
    let mut tzif = tzif_block(b'2', false, types, transitions, names);
    tzif.extend(tzif_block(b'2', true, types, transitions, names));
    tzif.extend_from_slice(format!("\n{footer}\n").as_bytes());
    tzif
}

fn android_tzdata(entries: &[(&str, &[u8])]) -> Vec<u8> {
    let data_start = 24 + 52 * entries.len();
    let mut archive = b"tzdata2026a\0".to_vec();
    archive.extend_from_slice(&24_u32.to_be_bytes());
    archive.extend_from_slice(&(data_start as u32).to_be_bytes());
    let end = data_start + entries.iter().map(|&(_, bytes)| bytes.len()).sum::<usize>();
    archive.extend_from_slice(&(end as u32).to_be_bytes());
    let mut offset = 0;
    for &(zone, bytes) in entries {
        let mut name = [0; 40];
        name[..zone.len()].copy_from_slice(zone.as_bytes());
        archive.extend_from_slice(&name);
        archive.extend_from_slice(&(offset as u32).to_be_bytes());
        archive.extend_from_slice(&(bytes.len() as u32).to_be_bytes());
        archive.extend_from_slice(&[0; 4]);
        offset += bytes.len();
    }
    for &(_, bytes) in entries {
        archive.extend_from_slice(bytes);
    }
    archive
}

const SHANGHAI_TIME: i64 = 1_796_135_150;
const SHANGHAI_ZONE: &str = "Asia/Shanghai";

fn shanghai_tzif() -> Vec<u8> {
    tzif_v2(&[(28_800, false, 0)], &[(0, 0)], b"CST\0", "CST-8")
}

#[test]
fn android_tzdata_formats_shanghai_and_future_new_york_dates() {
    let f = Fixture::new();
    let archive = f.root.join("tzdata");
    let shanghai = shanghai_tzif();
    let new_york = tzif_v2(
        &[(-18_000, false, 0), (-14_400, true, 4)],
        &[(0, 0)],
        b"EST\0EDT\0",
        "EST5EDT,M3.2.0,M11.1.0",
    );
    fs::write(
        &archive,
        android_tzdata(&[(SHANGHAI_ZONE, &shanghai), ("America/New_York", &new_york)]),
    )
    .unwrap();
    for (zone, unix_secs, offset, expected) in [
        (SHANGHAI_ZONE, SHANGHAI_TIME, 28_800, "2026/12/01 22:25:50"),
        (
            "America/New_York",
            1_768_478_400,
            -18_000,
            "2026/01/15 07:00:00",
        ),
        (
            "America/New_York",
            1_784_116_800,
            -14_400,
            "2026/07/15 08:00:00",
        ),
    ] {
        let blob = tz::load_tzif_from_android_tzdata(&archive, zone).unwrap();
        let actual_offset = tz::tzif_offset_at(&blob, unix_secs).unwrap();
        assert_eq!(actual_offset, offset);
        assert_eq!(
            sys::format_timestamp_with_offset(unix_secs, actual_offset),
            expected
        );
    }
    for (unix_secs, offset) in [
        (1_772_953_199, -18_000),
        (1_772_953_200, -14_400),
        (1_793_512_799, -14_400),
        (1_793_512_800, -18_000),
    ] {
        assert_eq!(tz::tzif_offset_at(&new_york, unix_secs), Some(offset));
    }
}

#[test]
fn tzif_uses_explicit_transitions_and_falls_back_without_a_supported_footer() {
    let types = &[(-14_400, true, 0), (-18_000, false, 4)];
    let transitions = &[(-100, 0), (100, 1)];
    let names = b"EDT\0EST\0";
    let v1 = tzif_block(0, false, types, transitions, names);
    let missing_footer = tzif_v2(types, transitions, names, "");
    let unsupported_footer = tzif_v2(types, transitions, names, "EST5EDT,M3.2.0,M11.1.9");
    for blob in [
        &v1,
        &missing_footer,
        &unsupported_footer,
        &missing_footer[..missing_footer.len() - 2],
    ] {
        for (time, offset) in [
            (-101, -18_000),
            (-100, -14_400),
            (99, -14_400),
            (100, -18_000),
            (101, -18_000),
        ] {
            assert_eq!(tz::tzif_offset_at(blob, time), Some(offset));
        }
    }
    for end in 0..v1.len() {
        assert_eq!(tz::tzif_offset_at(&v1[..end], 0), None);
    }
    let bad_index = tzif_v2(types, &[(-100, 255)], names, "EST5");
    assert_eq!(tz::tzif_offset_at(&bad_index, 0), None);
}

#[test]
fn tzif_v3_uses_64_bit_transitions_and_southern_daylight_rules() {
    let types = &[(36_000, false, 0), (39_600, true, 5)];
    let names = b"AEST\0AEDT\0";
    let mut blob = tzif_block(b'3', false, types, &[], names);
    const TRANSITION: i64 = 2_232_547_200;
    blob.extend(tzif_block(b'3', true, types, &[(TRANSITION, 1)], names));
    blob.extend_from_slice(b"\nAEST-10AEDT,M10.1.0/2,M4.1.0/3\n");
    assert_eq!(tz::tzif_offset_at(&blob, TRANSITION - 1), Some(36_000));
    assert_eq!(tz::tzif_offset_at(&blob, TRANSITION), Some(39_600));
    assert_eq!(tz::tzif_offset_at(&blob, 2_240_822_400), Some(39_600)); // 2041-01-04 UTC
    assert_eq!(tz::tzif_offset_at(&blob, 2_256_460_800), Some(36_000)); // 2041-07-04 UTC
}

#[test]
fn android_tzdata_rejects_invalid_names_and_malformed_archives() {
    let f = Fixture::new();
    let path = f.root.join("tzdata");
    let tzif = shanghai_tzif();
    let archive = android_tzdata(&[(SHANGHAI_ZONE, &tzif), ("../etc/passwd", &tzif)]);
    fs::write(&path, &archive).unwrap();
    for zone in [
        "../etc/passwd",
        &"a".repeat(41),
        "/absolute",
        "Asia/ bei",
        "Asia/北京",
        "",
    ] {
        assert_eq!(tz::load_tzif_from_android_tzdata(&path, zone), None);
    }
    let archive = android_tzdata(&[(SHANGHAI_ZONE, &tzif)]);
    for end in [0, 23, 24, 75, 76, archive.len() - 1] {
        fs::write(&path, &archive[..end]).unwrap();
        assert_eq!(
            tz::load_tzif_from_android_tzdata(&path, SHANGHAI_ZONE),
            None
        );
    }
    for (start, value) in [
        (0, 0),
        (12, 23),
        (12, 77),
        (16, 75),
        (16, u32::MAX),
        (64, u32::MAX),
        (68, u32::MAX),
    ] {
        let mut bad = archive.clone();
        bad[start..start + 4].copy_from_slice(&value.to_be_bytes());
        fs::write(&path, bad).unwrap();
        assert_eq!(
            tz::load_tzif_from_android_tzdata(&path, SHANGHAI_ZONE),
            None
        );
    }
}

#[test]
fn module_label_reads_version_and_code() {
    let f = Fixture::new();
    let prop = f.rt.prop();
    assert_eq!(supervise::module_label(&prop), "1.2.3(00042)");
    assert_eq!(supervise::module_label(&f.root.join("missing")), "unknown");

    fs::write(&prop, "version=1.2.3\n").unwrap();
    assert_eq!(supervise::module_label(&prop), "unknown");
}

#[test]
fn config_defaults_and_normalized_updates() {
    let f = Fixture::new();
    assert_eq!(f.ctl(&["config", "get"]).unwrap(), (0, DEFAULT_CONF.into()));
    assert!(!f.rt.config_path().exists());

    for (key, value, expected) in [
        ("AUTO_START", "false", "false"),
        ("TUN_MODE", "userspace", "userspace"),
        ("TUN_NAME", "ab_AB-123456789", "ab_AB-123456789"),
        ("PORT", "65535", "65535"),
        ("PORT", "00000", "0"),
        ("PORT", "00000123", "123"),
        ("TAILDROP_AUTO_RECEIVE", "false", "false"),
        ("VERBOSE", "2", "2"),
        (
            "EXTRA_DAEMON_FLAGS",
            "--no-logs-no-support --debug=127.0.0.1:4000",
            "--no-logs-no-support --debug=127.0.0.1:4000",
        ),
        ("WAKE_MODE", "off", "off"),
        ("APP_SPLIT_MODE", "include", "include"),
        ("APP_SPLIT_PACKAGES", "A_b.0,com._test", "A_b.0,com._test"),
    ] {
        assert_eq!(f.ctl(&["config", "set", key, value]).unwrap().0, 0);
        assert_eq!(
            f.ctl(&["config", "get", key]).unwrap().1,
            format!("{expected}\n")
        );
    }
    assert_eq!(
        fs::metadata(f.rt.config_path()).unwrap().mode() & 0o777,
        0o600
    );
    fs::write(f.rt.config_path(), "# comment\n\nPORT=00012").unwrap();
    assert_eq!(f.rt.config().unwrap()["PORT"], *"12");
}

#[test]
fn taildrop_dir_strips_trailing_slash_on_set_and_load() {
    let f = Fixture::new();
    let path = f.rt.config_path();
    for (dir, expected) in [
        ("/sdcard/Download/Taildrop/", "/sdcard/Download/Taildrop"),
        ("/sdcard/My+Files =,@%' -/", "/sdcard/My+Files =,@%' -"),
        (
            "/storage/emulated/0/download folder/",
            "/storage/emulated/0/download folder",
        ),
    ] {
        let mut config = Config::default();
        config.set("TAILDROP_DIR", dir).unwrap();
        config.write(&path).unwrap();
        assert!(
            fs::read_to_string(&path)
                .unwrap()
                .lines()
                .any(|line| line.strip_prefix("TAILDROP_DIR=") == Some(expected))
        );
        fs::write(&path, format!("TAILDROP_DIR={dir}\n")).unwrap();
        assert_eq!(
            f.ctl(&["config", "get", "TAILDROP_DIR"]).unwrap(),
            (0, format!("{expected}\n"))
        );
    }
}

#[test]
fn dns_mode_round_trips_as_write_only_config() {
    let f = Fixture::new();
    let path = f.rt.config_path();
    fs::write(&path, "TUN_MODE=userspace\n").unwrap();
    assert_eq!(
        f.ctl(&["config", "get", "DNS_MODE"]).unwrap(),
        (0, "kernel\n".into())
    );

    for mode in ["userspace", "kernel"] {
        assert_eq!(
            f.ctl(&["config", "set", "DNS_MODE", mode]).unwrap(),
            (0, String::new())
        );
        let persisted = fs::read_to_string(&path).unwrap();
        assert_eq!(
            persisted
                .lines()
                .find_map(|line| line.strip_prefix("DNS_MODE=")),
            Some(mode)
        );
        assert_eq!(&Config::load(&path).unwrap()["DNS_MODE"], mode);
        assert_eq!(
            f.ctl(&["config", "get", "DNS_MODE"]).unwrap(),
            (0, format!("{mode}\n"))
        );
        assert!(!f.rt.run.join("daemon.wanted").exists());
        assert!(!f.rt.daemon_log().exists());
    }
}

#[test]
fn legacy_config_with_dns_listener_defaults_to_kernel_dns() {
    let f = Fixture::new();
    fs::write(f.rt.config_path(), "DNS_LISTEN=127.0.0.1:1054\n").unwrap();

    let config = f.rt.config().unwrap();
    assert_eq!(&config["DNS_MODE"], "kernel");
    assert_eq!(&config["DNS_LISTEN"], "127.0.0.1:1054");
}

#[test]
fn effective_dns_mode_uses_userspace_when_either_mode_requires_it() {
    let mut config = Config::default();
    for (tun, dns, effective) in [
        ("kernel", "kernel", "kernel"),
        ("kernel", "userspace", "userspace"),
        ("userspace", "kernel", "userspace"),
        ("userspace", "userspace", "userspace"),
    ] {
        config.set("TUN_MODE", tun).unwrap();
        config.set("DNS_MODE", dns).unwrap();
        assert_eq!(config.effective_dns_mode(), effective, "{tun}/{dns}");
    }
}

#[test]
fn split_packages_normalize_on_read_and_write() {
    let f = Fixture::new();
    let path = f.rt.config_path();
    let entries = "com.tencent.mm,999:com.tencent.mm,10:com.Slack,0:org.foo";
    let normalized = "com.tencent.mm,999:com.tencent.mm,10:com.Slack,org.foo";
    let duplicates = format!("{entries},0:com.tencent.mm,999:com.tencent.mm,org.foo");
    let conf = format!("APP_SPLIT_PACKAGES={duplicates}\n");
    fs::write(&path, &conf).unwrap();
    assert_eq!(
        f.ctl(&["config", "get", "APP_SPLIT_PACKAGES"]).unwrap(),
        (0, format!("{normalized}\n"))
    );
    assert_eq!(fs::read_to_string(&path).unwrap(), conf);

    assert_eq!(
        f.ctl(&["config", "set", "APP_SPLIT_PACKAGES", &duplicates])
            .unwrap()
            .0,
        0
    );
    assert!(
        fs::read_to_string(&path)
            .unwrap()
            .ends_with(&format!("APP_SPLIT_PACKAGES={normalized}\n"))
    );

    f.ctl(&["config", "set", "APP_SPLIT_PACKAGES", "42948:a.b"])
        .unwrap();
    assert_eq!(
        f.ctl(&["config", "get", "APP_SPLIT_PACKAGES"]).unwrap(),
        (0, "42948:a.b\n".into())
    );
}

#[test]
fn split_packages_reject_invalid_user_entries_on_read_and_write() {
    let f = Fixture::new();
    let path = f.rt.config_path();
    let initial = "APP_SPLIT_PACKAGES=a.b\n";
    for invalid in [
        ":a.b",
        "999:",
        "00:a.b",
        "0999:a.b",
        "42949:a.b",
        "99999999:a.b",
        "-1:a.b",
        "+1:a.b",
        "work:a.b",
        "1:2:a.b",
        "999:a..b",
        "a.b,,999:a.b",
        "999:a.b,",
    ] {
        fs::write(&path, initial).unwrap();
        assert!(
            f.ctl(&["config", "set", "APP_SPLIT_PACKAGES", invalid])
                .is_err(),
            "{invalid:?}"
        );
        assert_eq!(fs::read_to_string(&path).unwrap(), initial);
        fs::write(&path, format!("APP_SPLIT_PACKAGES={invalid}\n")).unwrap();
        assert!(
            f.ctl(&["config", "get", "APP_SPLIT_PACKAGES"]).is_err(),
            "{invalid:?}"
        );
    }
}

#[test]
fn listener_config_requires_loopback_and_nonzero_port() {
    let f = Fixture::new();
    for key in ["PROXY_LISTEN", "DNS_LISTEN"] {
        for value in ["127.0.0.1:1055", "[::1]:1053", ""] {
            f.ctl(&["config", "set", key, value]).unwrap();
            assert_eq!(
                f.ctl(&["config", "get", key]).unwrap().1,
                format!("{value}\n")
            );
        }
        for value in [
            "0.0.0.0:1055",
            "192.168.1.1:1055",
            "[::]:1055",
            "127.0.0.1:0",
            "localhost:1055",
            "127.0.0.1:1055 extra",
            " 127.0.0.1:1055",
            "127.0.0.1:1055 ",
        ] {
            assert!(
                f.ctl(&["config", "set", key, value]).is_err(),
                "{key}={value:?}"
            );
        }
        assert_eq!(
            fs::read_to_string(f.rt.config_path()).unwrap(),
            DEFAULT_CONF
        );
    }
}

#[test]
fn setting_listener_config_rejects_overlapping_endpoints_without_mutating() {
    for (key, other, address, overlapping, different_port) in [
        (
            "PROXY_LISTEN",
            "DNS_LISTEN",
            "127.0.0.1:1053",
            "127.0.0.1:1053",
            "127.0.0.1:1054",
        ),
        (
            "DNS_LISTEN",
            "PROXY_LISTEN",
            "[::1]:1053",
            "[0:0:0:0:0:0:0:1]:1053",
            "[::1]:1054",
        ),
    ] {
        let mut config = Config::default();
        config.set(other, address).unwrap();
        config.set(key, different_port).unwrap();
        assert_eq!(
            config.set(key, overlapping).unwrap_err().to_string(),
            "PROXY_LISTEN and DNS_LISTEN cannot use the same address"
        );
        assert_eq!(&config[key], different_port);
        config.set(key, "").unwrap();
        assert_eq!(&config[key], "");
        assert_eq!(&config[other], address);
    }
}

#[test]
fn loading_listener_config_rejects_overlapping_endpoints() {
    let f = Fixture::new();
    let path = f.rt.config_path();
    for address in ["127.0.0.1:1053", "[::1]:1053"] {
        fs::write(
            &path,
            format!("PROXY_LISTEN={address}\nDNS_LISTEN={address}\n"),
        )
        .unwrap();
        assert_eq!(
            Config::load(&path).err().unwrap().to_string(),
            "PROXY_LISTEN and DNS_LISTEN cannot use the same address"
        );
    }
    for (proxy, dns) in [
        ("127.0.0.1:1053", ""),
        ("", "[::1]:1053"),
        ("[::1]:1053", "[::1]:1054"),
        ("127.0.0.1:1053", "[::1]:1053"),
    ] {
        fs::write(&path, format!("PROXY_LISTEN={proxy}\nDNS_LISTEN={dns}\n")).unwrap();
        let config = Config::load(&path).unwrap();
        assert_eq!(&config["PROXY_LISTEN"], proxy);
        assert_eq!(&config["DNS_LISTEN"], dns);
    }
}

#[test]
fn config_rejects_invalid_or_injected_values_without_writing() {
    let f = Fixture::new();
    let path = f.rt.config_path();
    fs::write(&path, "PORT=4096\n").unwrap();
    for (key, value) in [
        ("UNKNOWN", "x"),
        ("AUTO_START", "yes"),
        ("TAILDROP_AUTO_RECEIVE", "TRUE"),
        ("TUN_MODE", "auto"),
        ("DNS_MODE", "auto"),
        ("TUN_NAME", ""),
        ("TUN_NAME", "0123456789abcdef"),
        ("TUN_NAME", "bad/name"),
        ("TUN_NAME", "测试"),
        ("PORT", "65536"),
        ("PORT", "-1"),
        ("PORT", "+1"),
        ("PORT", ""),
        ("PORT", " 12"),
        ("PORT", "12\nAUTO_START=false"),
        ("PORT", "999999999999999999999"),
        ("VERBOSE", "3"),
        ("VERBOSE", "01"),
        ("WAKE_MODE", "on"),
        ("APP_SPLIT_MODE", "on"),
        ("APP_SPLIT_PACKAGES", ",com.example"),
        ("APP_SPLIT_PACKAGES", "com..example"),
        ("APP_SPLIT_PACKAGES", "0com.example"),
        ("APP_SPLIT_PACKAGES", "com.例"),
        ("TAILDROP_DIR", "relative"),
        ("TAILDROP_DIR", "/data/local/Download"),
        ("TAILDROP_DIR", "/storage/emulated/10/Download"),
        ("TAILDROP_DIR", "/sdcard/"),
        ("TAILDROP_DIR", "/storage/emulated/0/"),
        ("TAILDROP_DIR", "/sdcard//"),
        ("TAILDROP_DIR", "/sdcard/../data"),
        ("TAILDROP_DIR", "/storage/emulated/0/Download/.."),
        ("TAILDROP_DIR", "/sdcard/./"),
        ("TAILDROP_DIR", "/storage/emulated/0//abc"),
        ("TAILDROP_DIR", "/sdcard/dir//"),
        ("TAILDROP_DIR", "/sdcard/x\nPORT=99"),
        ("TAILDROP_DIR", "/sdcard/x; touch /tmp/bad"),
        ("TAILDROP_DIR", "/sdcard/\"bad\""),
        ("EXTRA_DAEMON_FLAGS", "$(touch /tmp/bad)"),
        ("EXTRA_DAEMON_FLAGS", "`id`"),
        ("EXTRA_DAEMON_FLAGS", "--x|id"),
        ("EXTRA_DAEMON_FLAGS", "--x & id"),
        ("EXTRA_DAEMON_FLAGS", "--x > /tmp/y"),
        ("EXTRA_DAEMON_FLAGS", "--x\t--y"),
        ("EXTRA_DAEMON_FLAGS", "--x\nPORT=99"),
        ("EXTRA_DAEMON_FLAGS", "--x=\"y\""),
        ("EXTRA_DAEMON_FLAGS", "--x=y\\z"),
    ] {
        assert!(
            f.ctl(&["config", "set", key, value]).is_err(),
            "{key}={value:?}"
        );
        assert_eq!(fs::read_to_string(&path).unwrap(), "PORT=4096\n");
    }
    for flag in [
        "--",
        "-",
        "--socket",
        "-socket",
        "--state",
        "-state",
        "--statedir",
        "-statedir",
        "--tun",
        "-tun",
        "--port",
        "-port",
        "--verbose",
        "-verbose",
    ] {
        for value in [flag.to_owned(), format!("--good {flag}=test")] {
            assert!(
                f.ctl(&["config", "set", "EXTRA_DAEMON_FLAGS", &value])
                    .is_err(),
                "{value}"
            );
            assert_eq!(fs::read_to_string(&path).unwrap(), "PORT=4096\n");
        }
    }
    for invalid in [
        "PORT=0\nPORT=1",
        "PORT",
        "UNKNOWN=x",
        "PORT=5\r",
        "PORT=not-a-number",
        "DNS_MODE=auto",
        "PORT =1",
        " #comment",
        "PORT=3\0",
    ] {
        fs::write(&path, invalid).unwrap();
        assert!(f.ctl(&["config", "get"]).is_err(), "{invalid:?}");
    }
}

#[test]
fn module_description_is_atomically_replaced_without_double_tags() {
    let f = Fixture::new();
    let path = f.rt.prop();
    let mut old = File::open(&path).unwrap();
    f.rt.set_description("Running").unwrap();
    assert_ne!(
        fs::metadata(&path).unwrap().ino(),
        old.metadata().unwrap().ino()
    );
    let mut text = String::new();
    old.read_to_string(&mut text).unwrap();
    assert!(text.ends_with("description=TailDroid"));
    assert!(
        fs::read_to_string(&path)
            .unwrap()
            .ends_with("description=[Running] TailDroid\n")
    );
    f.rt.set_description("Running").unwrap();
    assert!(
        fs::read_to_string(&path)
            .unwrap()
            .ends_with("description=[Running] TailDroid\n")
    );
    f.rt.set_description("Stopped").unwrap();
    fs::write(
        &path,
        "id=taildroid\nversion=1.2.3\nversionCode=00042\n\
         description=[Starting] [Running] [Needs Login] [Active | fd7a:115c:a1e0::10] TailDroid\n",
    )
    .unwrap();
    f.rt.set_description("Stopped").unwrap();
    assert_eq!(
        fs::read_to_string(&path).unwrap(),
        "id=taildroid\nversion=1.2.3\nversionCode=00042\ndescription=[Stopped] TailDroid\n"
    );
    assert_eq!(fs::metadata(path).unwrap().mode() & 0o777, 0o644);
}

#[test]
fn status_exact_schema_and_socket_presence() {
    let f = Fixture::new();
    f.stub(
        "tailscaled",
        r#"printf '1.2.3 "nightly"\\dev\tbuild\nother metadata\n'"#,
    );
    let expected = concat!(
        r#"{"moduleVersion":"1.2.3","moduleVersionCode":42,"daemonRunning":false,"daemonPid":null,"#,
        r#""daemonWanted":"stopped","socketReady":false,"taildropAutoReceiveRunning":false,"#,
        r#""tailscaleVersion":"1.2.3 \"nightly\"\\dev\tbuild","wakeMode":"off","splitTunnelActive":false,"#,
        r#""capabilities":{"kernelTun":<tun>,"uidSplitTunnel":false,"liveHotReload":false,"ipv6Global":false},"config":{"#,
        r#""AUTO_START":"true","TUN_MODE":"kernel","DNS_MODE":"kernel","TUN_NAME":"tailscale0","PORT":"41641","#,
        r#""PROXY_LISTEN":"","DNS_LISTEN":"","#,
        r#""TAILDROP_DIR":"/sdcard/Download/Taildrop","TAILDROP_AUTO_RECEIVE":"true","VERBOSE":"0","#,
        r#""EXTRA_DAEMON_FLAGS":"","WAKE_MODE":"off","APP_SPLIT_MODE":"off","APP_SPLIT_PACKAGES":""}}"#,
        "\n",
    )
    .replace(
        "<tun>",
        &fs::metadata("/dev/net/tun")
            .is_ok_and(|meta| meta.file_type().is_char_device())
            .to_string(),
    );
    assert_eq!(f.ctl(&["status", "--json"]).unwrap().1, expected);
    let path = f.rt.socket();
    let cwd = std::env::current_dir().unwrap();
    let _socket = UnixListener::bind(path.strip_prefix(&cwd).unwrap_or(&path)).unwrap();
    assert_eq!(
        f.ctl(&["status", "--json"]).unwrap().1,
        expected.replace(r#""socketReady":false"#, r#""socketReady":true"#)
    );
}

#[test]
fn localapi_reads_chunked_runtime_json_and_rejects_invalid_status() {
    use localapi::RuntimeProbe::*;

    let f = Fixture::new();
    let chunks = [
        r#"{"tailscaleIPs":["100.64.0.1"],"dnsListen":"127.0.0.1:1053","directFileRoot":"/Taildrop/"#,
        r#"\uD83D\uDE80","directFileModeActive":true,"extensionVersion":1}"#,
    ];
    let chunks: String = chunks
        .iter()
        .map(|chunk| format!("{:x};test=1\r\n{chunk}\r\n", chunk.len()))
        .collect();
    let response = format!(
        "HTTP/1.1 200 OK\r\ntRaNsFeR-EnCoDiNg: Chunked\r\n\r\n\
         {chunks}0\r\nX-Trailer: example\r\n\r\n"
    );
    let (headers, body) = f.with_localapi(response.into_bytes(), |socket| {
        assert_eq!(
            localapi::get_runtime(socket),
            Supported(localapi::RuntimeApiStatus {
                extension_version: 1,
                direct_file_root: "/Taildrop/🚀".into(),
                direct_file_mode_active: true,
            })
        );
    });
    assert!(headers.starts_with("GET /localapi/v0/taildroid/runtime HTTP/1.1\r\n"));
    assert!(body.is_empty());

    f.with_localapi(
        b"HTTP/1.1 200 OK\r\n\r\n{\"extensionVersion\":1,\"directFileRoot\":\"\",\
          \"directFileModeActive\":false}"
            .to_vec(),
        |socket| {
            assert!(matches!(
                localapi::get_runtime(socket),
                Supported(localapi::RuntimeApiStatus {
                    direct_file_mode_active: false,
                    ..
                })
            ));
        },
    );

    for status in ["404 Not Found", "405 Method Not Allowed"] {
        f.with_localapi(
            format!("HTTP/1.1 {status}\r\n\r\n").into_bytes(),
            |socket| {
                assert_eq!(localapi::get_runtime(socket), Unsupported);
            },
        );
    }
    for response in [
        "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\n\r\n",
        "HTTP/1.1 200 OK\r\nContent-Length: 80\r\n\r\n{}",
        "HTTP/1.1 200 OK\r\n\r\n{\"extensionVersion\":1,\"directFileModeActive\":true}",
        "HTTP/1.1 200 OK\r\n\r\n{\"extensionVersion\":1,\"directFileRoot\":\"\",\
         \"directFileModeActive\":false,\"extra\":01}",
    ] {
        f.with_localapi(response.as_bytes().to_vec(), |socket| {
            assert_eq!(localapi::get_runtime(socket), Unavailable);
        });
    }
}

#[test]
fn localapi_runtime_read_times_out_when_listener_does_not_respond() {
    use std::time::{Duration, Instant};

    let f = Fixture::new();
    let path = f.rt.socket();
    let cwd = std::env::current_dir().unwrap();
    let path = path.strip_prefix(&cwd).unwrap_or(&path);
    let _listener = UnixListener::bind(path).unwrap();
    let start = Instant::now();
    assert_eq!(
        localapi::get_runtime(path),
        localapi::RuntimeProbe::Unavailable
    );
    assert!((Duration::from_millis(400)..Duration::from_secs(5)).contains(&start.elapsed()));
}

#[test]
fn localapi_posts_escaped_root_and_distinguishes_unsupported_from_rejected() {
    use localapi::TaildropReloadResult::*;

    let f = Fixture::new();
    assert!(matches!(
        localapi::set_taildrop(&f.rt.socket(), ""),
        Rejected(message) if message.starts_with("Cannot reach LocalAPI: ")
    ));
    for (status, response_body, expected) in [
        ("200 OK", "", Reloaded),
        ("404 Not Found", "", Unsupported),
        ("405 Method Not Allowed", "", Unsupported),
        (
            "400 Bad Request",
            r#"{"error":"bad \"root\""}"#,
            Rejected("bad \"root\"".into()),
        ),
        (
            "503 Service Unavailable",
            "not json",
            Rejected("LocalAPI returned HTTP 503".into()),
        ),
    ] {
        let response = format!("HTTP/1.1 {status}\r\nConnection: close\r\n\r\n{response_body}");
        let (headers, body) = f.with_localapi(response.into_bytes(), |socket| {
            assert_eq!(localapi::set_taildrop(socket, "/quoted\"\\\n"), expected);
        });
        assert!(headers.starts_with("POST /localapi/v0/taildroid/taildrop HTTP/1.1\r\n"));
        assert!(headers.contains("\r\nContent-Type: application/json\r\n"));
        assert_eq!(body, r#"{"directFileRoot":"/quoted\"\\\n"}"#);
    }
}

#[test]
fn unsupported_taildrop_reload_rolls_back_config_on_restart_failure() {
    let mut f = Fixture::new();
    if let Ok(relative) = f.rt.run.strip_prefix(env::current_dir().unwrap()) {
        f.rt.run = relative.to_owned();
    }
    let mut child = Command::new("sleep").arg("10").spawn().unwrap();
    let pid = child.id();
    let proc = f.rt.proc.join(pid.to_string());
    fs::create_dir(&proc).unwrap();
    fs::write(f.rt.run.join("tailscaled.pid"), format!("{pid}\n")).unwrap();
    fs::write(proc.join("comm"), "tailscaled\n").unwrap();
    fs::write(proc.join("stat"), format!("{pid} (tailscaled) S 0\n")).unwrap();
    fs::write(
        proc.join("cmdline"),
        format!("tailscaled\0{}\0", f.rt.socket_arg().to_str().unwrap()),
    )
    .unwrap();
    fs::write(
        proc.join("environ"),
        "TAILDROID_TAILDROP_DIR=/sdcard/Previous\0",
    )
    .unwrap();
    let previous = "TAILDROP_DIR=/sdcard/Previous\nTAILDROP_AUTO_RECEIVE=true\n";
    fs::write(f.rt.config_path(), previous).unwrap();

    let waiter = std::thread::spawn(move || {
        let status = child.wait().unwrap();
        fs::write(proc.join("stat"), format!("{pid} (tailscaled) Z 0\n")).unwrap();
        status
    });
    let (_, body) = f.with_localapi(
        b"HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n".to_vec(),
        |_| {
            let error = f
                .ctl(&["config", "set", "TAILDROP_AUTO_RECEIVE", "false"])
                .unwrap_err();
            assert_eq!(error.to_string(), "tailscaled is missing or not executable");
        },
    );
    assert_eq!(waiter.join().unwrap().signal(), Some(libc::SIGTERM));
    assert_eq!(body, r#"{"directFileRoot":""}"#);
    assert_eq!(&f.rt.config().unwrap()["TAILDROP_AUTO_RECEIVE"], "true");
    assert_eq!(&f.rt.config().unwrap()["TAILDROP_DIR"], "/sdcard/Previous");
}

#[test]
fn doctor_exact_schema_titles_and_escaping() {
    let f = Fixture::new();
    let content = f.ctl(&["doctor", "--json"]).unwrap().1;
    let checks = content
        .strip_prefix(r#"{"checks":["#)
        .unwrap()
        .strip_suffix("]}\n")
        .unwrap();
    let mut checks = checks
        .strip_prefix('{')
        .unwrap()
        .strip_suffix('}')
        .unwrap()
        .split("},{");
    for (id, title) in [
        ("root", "Root access"),
        ("module", "Root module"),
        ("binary", "Tailscale binary"),
        ("iptables", "Routing tools"),
        ("socket", "LocalAPI socket"),
    ] {
        let prefix = format!(r#""id":"{id}","title":"{title}","status":""#);
        let check = checks.next().unwrap().strip_prefix(&prefix).unwrap();
        let (status, detail) = check.split_once(r#"","detail":""#).unwrap();
        assert!(matches!(status, "pass" | "warn" | "fail"));
        assert!(detail.ends_with('"'));
        if id == "module" {
            assert_eq!(status, "pass");
            assert!(detail.ends_with(r#"/mod \"q\"\\dir""#));
        } else if id == "binary" {
            assert_eq!(status, "fail");
        }
    }
    assert!(checks.next().is_none());
}

#[test]
fn uid_capability_cache_replaces_legacy_format_and_is_per_boot_but_ipv6_is_live() {
    let mut f = Fixture::new();
    let ip = f.stub("ip", "exit 0");
    f.rt.ip_override = Some(ip.clone().into_os_string());
    let boot_id = f.rt.proc.join("sys/kernel/random/boot_id");
    fs::create_dir_all(boot_id.parent().unwrap()).unwrap();
    fs::write(&boot_id, "first\n").unwrap();
    let cache = f.rt.run.join("capabilities.cache");
    fs::write(&cache, "first\nfalse\nfalse\nnone\n").unwrap();

    let first = f.ctl(&["status", "--json"]).unwrap().1;
    assert!(first.contains(r#""uidSplitTunnel":true,"liveHotReload":false,"ipv6Global":false"#));
    assert_eq!(fs::read_to_string(&cache).unwrap(), "first\ntrue\n");

    fs::write(ip, "#!/bin/sh\nexit 1\n").unwrap();
    let ipv6 = f.rt.proc.join("net/if_inet6");
    fs::create_dir_all(ipv6.parent().unwrap()).unwrap();
    fs::write(
        &ipv6,
        "20010db8000000000000000000000001 01 40 00 80 wlan0\n",
    )
    .unwrap();
    let same_boot = f.ctl(&["status", "--json"]).unwrap().1;
    assert!(same_boot.contains(r#""uidSplitTunnel":true,"liveHotReload":false,"ipv6Global":true"#));

    fs::write(&boot_id, "second\n").unwrap();
    let next_boot = f.ctl(&["status", "--json"]).unwrap().1;
    assert!(
        next_boot.contains(r#""uidSplitTunnel":false,"liveHotReload":false,"ipv6Global":true"#)
    );
    assert_eq!(fs::read_to_string(&cache).unwrap(), "second\nfalse\n");
}

#[test]
fn tailscale_version_cache_is_used_and_invalidates_on_binary_change() {
    let f = Fixture::new();
    let binary = f.stub(
        "tailscaled",
        r#"
        [ "$1" = --version ] || exit 1
        printf 'call\n' >> "$0.calls"
        printf 'first\nmeta\n'
    "#,
    );
    let calls = binary.with_extension("calls");
    assert_eq!(f.rt.tailscale_version(), "first");
    assert_eq!(f.rt.tailscale_version(), "first");
    assert_eq!(fs::read_to_string(&calls).unwrap(), "call\n");
    let cache = f.rt.run.join("tailscaled.version.cache");
    fs::write(&cache, "invalid\nwrong").unwrap();
    assert_eq!(f.rt.tailscale_version(), "first");
    assert_eq!(fs::read_to_string(&calls).unwrap(), "call\ncall\n");
    f.stub("tailscaled", "printf 'different version\\nmeta\\n'");
    assert_eq!(f.rt.tailscale_version(), "different version");
    fs::set_permissions(&binary, fs::Permissions::from_mode(0o644)).unwrap();
    assert_eq!(f.rt.tailscale_version(), "");
    fs::remove_file(binary).unwrap();
    assert_eq!(f.rt.tailscale_version(), "");
}

#[test]
fn daemon_detection_requires_exact_identity_and_reads_proc_environ() {
    let f = Fixture::new();
    let pidfile = f.rt.run.join("tailscaled.pid");
    let proc = f.rt.proc.join("12345");
    fs::create_dir(&proc).unwrap();
    fs::write(&pidfile, "12345\n").unwrap();
    fs::write(proc.join("comm"), "tailscaled\n").unwrap();
    fs::write(proc.join("stat"), "12345 (tailscaled) S 0\n").unwrap();
    let socket_arg = f.rt.socket_arg().into_string().unwrap();
    for (arg, expected) in [
        (socket_arg.clone(), Some(12345)),
        (format!("{socket_arg}.other"), None),
        (format!("--other=prefix{socket_arg}"), None),
        ("--socket=/other/tailscaled.sock".into(), None),
    ] {
        fs::write(proc.join("cmdline"), format!("tailscaled\0{arg}\0")).unwrap();
        assert_eq!(f.rt.read_daemon_pid(), expected);
    }
    fs::write(proc.join("cmdline"), format!("tailscaled\0{socket_arg}\0")).unwrap();
    fs::write(f.rt.run.join("daemon.wanted"), "wake-standby\n").unwrap();
    for (environ, expected) in [
        ("TAILDROID_TAILDROP_DIR=\0", None),
        ("OTHER_TAILDROID_TAILDROP_DIR=/wrong\0", None),
        (
            "FOO=bar\0TAILDROID_TAILDROP_DIR=/sdcard/My Files\0",
            Some(&b"/sdcard/My Files"[..]),
        ),
    ] {
        fs::write(proc.join("environ"), environ).unwrap();
        assert_eq!(f.rt.daemon_taildrop_dir(12345).as_deref(), expected);
        let status = f.rt.status_json().unwrap();
        assert!(
            status.contains(
                r#""daemonRunning":true,"daemonPid":12345,"daemonWanted":"wake-standby""#
            )
        );
        assert!(status.contains(r#""liveHotReload":false"#));
    }
    let mut config = f.rt.config().unwrap();
    config.set("TAILDROP_AUTO_RECEIVE", "false").unwrap();
    config.write(&f.rt.config_path()).unwrap();
    assert!(
        f.rt.status_json()
            .unwrap()
            .contains(r#""taildropAutoReceiveRunning":false"#)
    );
    for state in ['X', 'Z'] {
        fs::write(proc.join("stat"), format!("12345 (tailscaled) {state} 0\n")).unwrap();
        assert_eq!(f.rt.read_daemon_pid(), None);
    }
    fs::write(proc.join("stat"), "12345 (tailscaled) S 0\n").unwrap();
    for invalid in ["012345\n", "0\n", "-12345\n", "12345", "12345 \n"] {
        fs::write(&pidfile, invalid).unwrap();
        assert_eq!(f.rt.read_daemon_pid(), None);
    }
}

#[test]
fn status_taildrop_tracks_storage_readiness_across_runtime_probes() {
    use std::os::unix::{ffi::OsStrExt, fs::symlink};

    let mut f = Fixture::new();
    if let Ok(relative) = f.rt.run.strip_prefix(env::current_dir().unwrap()) {
        f.rt.run = relative.to_owned();
    }
    let proc = f.register_daemon(12345);
    let environ_root = b"/sdcard/FromEnv-\xff";
    let mut environ = DIRECT_TAILDROP_ENV.as_bytes().to_vec();
    environ.extend_from_slice(b"=");
    environ.extend_from_slice(environ_root);
    environ.push(0);
    fs::write(proc.join("environ"), environ).unwrap();

    let storage = f.root.join("unlocked");
    let sdcard = f.root.join("sdcard");
    symlink(&storage, &sdcard).unwrap();
    let dir = sdcard.join("Download/Taildrop");
    let assert_ready = |ready| {
        for (response, root, live_reload) in [
            (
                "HTTP/1.1 200 OK\r\n\r\n{\"extensionVersion\":1,\
                 \"directFileRoot\":\"/sdcard/FromApi\",\"directFileModeActive\":true}",
                Path::new("/sdcard/FromApi"),
                true,
            ),
            (
                "HTTP/1.1 404 Not Found\r\n\r\n",
                Path::new(OsStr::from_bytes(environ_root)),
                false,
            ),
            (
                "HTTP/1.1 503 Service Unavailable\r\n\r\n",
                Path::new("/sdcard/Download/Taildrop"),
                false,
            ),
        ] {
            let mut checked = false;
            f.with_localapi(response.as_bytes().to_vec(), |_| {
                let status =
                    f.rt.status_json_with_taildrop_probe(|path| {
                        assert_eq!(path, root);
                        checked = true;
                        daemon::taildrop_dir_ready(&dir)
                    })
                    .unwrap();
                assert!(status.contains(&format!(r#""taildropAutoReceiveRunning":{ready}"#)));
                assert!(status.contains(&format!(r#""liveHotReload":{live_reload}"#)));
            });
            assert!(checked, "readiness was not checked for {root:?}");
        }
    };
    assert_ready(false);
    assert!(!storage.exists());
    fs::create_dir_all(storage.join("Download")).unwrap();
    // A file at the destination is unusable even when the tests run as root.
    fs::write(&dir, "").unwrap();
    assert_ready(false);
    fs::remove_file(&dir).unwrap();
    fs::create_dir(&dir).unwrap();
    if !sys::is_root() {
        fs::set_permissions(&dir, fs::Permissions::from_mode(0o555)).unwrap();
        assert_ready(false);
        fs::set_permissions(&dir, fs::Permissions::from_mode(0o755)).unwrap();
    }
    assert_ready(true);
    assert_eq!(fs::read_dir(dir).unwrap().count(), 0);
}

#[test]
fn status_supported_taildrop_requires_active_mode_and_nonempty_root() {
    let mut f = Fixture::new();
    if let Ok(relative) = f.rt.run.strip_prefix(env::current_dir().unwrap()) {
        f.rt.run = relative.to_owned();
    }
    f.register_daemon(12345);
    for (root, active) in [("", true), ("/sdcard/FromApi", false)] {
        let response = format!(
            "HTTP/1.1 200 OK\r\n\r\n{{\"extensionVersion\":1,\
             \"directFileRoot\":\"{root}\",\"directFileModeActive\":{active}}}"
        );
        f.with_localapi(response.into_bytes(), |_| {
            let status =
                f.rt.status_json_with_taildrop_probe(|_| panic!("Taildrop is not configured"))
                    .unwrap();
            assert!(status.contains(r#""taildropAutoReceiveRunning":false"#));
            assert!(status.contains(r#""liveHotReload":true"#));
        });
    }
}

#[test]
fn unwritable_taildrop_dir_is_logged_as_staged_without_failing_preparation() {
    let f = Fixture::new();
    let storage = f.root.join("storage");
    fs::write(&storage, "").unwrap();
    let dir = storage.join("Taildrop");
    f.rt.prepare_taildrop(&dir);
    let log = f.rt.run.join("service.log");
    let message = fs::read_to_string(&log).unwrap();
    assert!(message.contains("[WARN] daemon: Taildrop storage not writable"));
    assert!(message.contains("awaiting storage readiness"));
    fs::remove_file(&storage).unwrap();
    f.rt.prepare_taildrop(&dir);
    assert!(daemon::taildrop_dir_ready(&dir));
    assert_eq!(fs::read_to_string(log).unwrap(), message);
}

#[test]
fn stop_cleans_stale_files_and_runs_cleanup_with_configured_tun() {
    let f = Fixture::new();
    let binary = f.stub(
        "tailscaled",
        "printf '%s\\n' \"$@\" > \"$0.cleanup\"\nexit 1",
    );
    f.ctl(&["config", "set", "TUN_NAME", "tailtest"]).unwrap();
    for (mode, tun) in [
        ("kernel", "tailtest"),
        ("userspace", "userspace-networking"),
    ] {
        f.ctl(&["config", "set", "TUN_MODE", mode]).unwrap();
        let pidfile = f.rt.run.join("tailscaled.pid");
        fs::write(&pidfile, "invalid\n").unwrap();
        fs::write(f.rt.socket(), "").unwrap();
        f.ctl(&["stop"]).unwrap();
        assert!(!pidfile.exists());
        assert!(!f.rt.socket().exists());
        assert_eq!(
            fs::read_to_string(f.rt.run.join("daemon.wanted")).unwrap(),
            "stopped\n"
        );
        assert_eq!(
            fs::read_to_string(binary.with_extension("cleanup")).unwrap(),
            format!(
                "--cleanup\n--state={}/state/tailscaled.state\n--tun={tun}\n",
                f.rt.data.display()
            )
        );
    }
}

#[test]
fn blocked_start_leaves_intent_and_failed_start_records_running() {
    let f = Fixture::new();
    for name in ["disable", "remove"] {
        let marker = f.rt.module.join(name);
        fs::write(&marker, "").unwrap();
        assert!(f.ctl(&["start"]).is_err());
        assert!(!f.rt.run.join("daemon.wanted").exists());
        fs::remove_file(marker).unwrap();
    }
    assert!(f.ctl(&["start"]).is_err());
    assert!(
        fs::read_to_string(f.rt.prop())
            .unwrap()
            .ends_with("description=[Stopped] TailDroid\n")
    );
    assert_eq!(
        fs::read_to_string(f.rt.run.join("daemon.wanted")).unwrap(),
        "running\n"
    );
}

#[test]
fn daemon_start_sets_saved_dns_mode_and_filters_dns_listener() {
    let f = Fixture::new();
    f.stub(
        "tailscaled",
        r#"printf '%s\n' "${TAILDROID_DNS_MODE-unset}" "${TAILDROID_DNS_LISTEN-unset}"
exit 1"#,
    );
    let mut config = Config::default();
    config.set("TAILDROP_AUTO_RECEIVE", "false").unwrap();
    for tun in ["kernel", "userspace"] {
        config.set("TUN_MODE", tun).unwrap();
        for dns in ["kernel", "userspace"] {
            config.set("DNS_MODE", dns).unwrap();
            for listen in ["", "127.0.0.1:1054"] {
                config.set("DNS_LISTEN", listen).unwrap();
                config.write(&f.rt.config_path()).unwrap();
                let result = f.rt.start_daemon().unwrap_err();
                assert!(result.to_string().starts_with("tailscaled failed to start"));
                let expected_listener =
                    if config.effective_dns_mode() == "userspace" && !listen.is_empty() {
                        listen
                    } else {
                        "unset"
                    };
                assert_eq!(
                    fs::read_to_string(f.rt.daemon_log()).unwrap(),
                    format!("{dns}\n{expected_listener}\n"),
                    "{tun}/{dns} with DNS_LISTEN={listen:?}"
                );
            }
        }
    }
}

#[test]
fn daemon_start_forwards_system_timezone() {
    const CHILD: &str = "TAILDROID_TEST_TZ_CHILD";
    let f = Fixture::new();
    if env::var_os(CHILD).is_none() {
        let archive = f.root.join("tzdata");
        fs::write(
            &archive,
            android_tzdata(&[(SHANGHAI_ZONE, &shanghai_tzif())]),
        )
        .unwrap();
        // Set overrides on a child rather than mutating the parallel test runner's environment.
        let output = Command::new(env::current_exe().unwrap())
            .args(["--exact", "tests::daemon_start_forwards_system_timezone"])
            .env(CHILD, "1")
            .env("TAILDROID_TZ", "  Asia/Shanghai\n")
            .env("TAILDROID_TZDATA_PATH", archive)
            .env("TZ", "UTC")
            .output()
            .unwrap();
        assert!(
            output.status.success(),
            "{}",
            String::from_utf8_lossy(&output.stdout)
        );
        return;
    }

    assert_eq!(tz::local_offset_secs(SHANGHAI_TIME), Some(28_800));
    f.stub("tailscaled", "printf '%s\\n' \"$TZ\"\nexit 1");
    let result = f.rt.start_daemon().unwrap_err();
    assert!(result.to_string().starts_with("tailscaled failed to start"));
    assert_eq!(
        fs::read_to_string(f.rt.daemon_log()).unwrap(),
        "Asia/Shanghai\n"
    );
}

#[test]
fn log_reader_handles_bounds_missing_files_and_incomplete_final_lines() {
    let f = Fixture::new();
    let log = f.rt.daemon_log();
    let text: String = (0..2501).map(|i| format!("{i}\n")).collect();
    fs::write(&log, &text).unwrap();
    for (args, expected) in [
        (&["logs", "daemon"][..], 200),
        (&["logs", "service"], 0),
        (&["logs", "daemon", "--lines", "00000"], 0),
        (&["logs", "daemon", "--lines", "02000"], 2000),
    ] {
        assert_eq!(f.ctl(args).unwrap().1.lines().count(), expected);
    }
    for value in ["-1", "+1", "1 ", "", "2001", "9999999999999999999999"] {
        assert!(
            f.ctl(&["logs", "daemon", "--lines", value]).is_err(),
            "{value:?}"
        );
    }
    fs::write(&log, format!("{text}last line")).unwrap();
    assert_eq!(
        f.ctl(&["logs", "daemon", "--lines", "002"]).unwrap().1,
        "2500\nlast line"
    );
    fs::write(&log, b"").unwrap();
    assert_eq!(f.ctl(&["logs", "daemon"]).unwrap().1, "");
}

#[test]
fn control_lock_is_exclusive_and_close_on_exec() {
    use std::{
        process::Stdio,
        thread,
        time::{Duration, Instant},
    };

    let f = Fixture::new();
    let lock = f.rt.control_lock().unwrap();
    let path = f.rt.run.join("control.lock");
    assert_eq!(
        sys::lock(&path, true).unwrap_err().kind(),
        io::ErrorKind::WouldBlock
    );
    let mut child = Command::new("/bin/sh")
        .args(["-c", "echo ready; exec sleep 30"])
        .stdout(Stdio::piped())
        .spawn()
        .unwrap();
    let mut line = String::new();
    BufReader::new(child.stdout.take().unwrap())
        .read_line(&mut line)
        .unwrap();
    assert_eq!(line, "ready\n");
    drop(lock);
    let deadline = Instant::now() + Duration::from_secs(2);
    let result = loop {
        match sys::lock(&path, true) {
            Ok(reacquired) => break Ok(reacquired),
            Err(error)
                if error.kind() == io::ErrorKind::WouldBlock && Instant::now() < deadline =>
            {
                // Sibling parallel tests using fork+exec briefly hold duped O_CLOEXEC fds until execve.
                thread::sleep(Duration::from_millis(5));
            }
            Err(error) => break Err(error),
        }
    };
    let still_alive = child.try_wait().unwrap().is_none();
    child.kill().unwrap();
    child.wait().unwrap();
    assert!(still_alive, "child must stay running during reacquire");
    assert!(result.is_ok(), "exec must close inherited lock descriptors");
}

#[test]
fn taildrop_once_passes_exact_arguments_and_exit_status() {
    let f = Fixture::new();
    assert_eq!(
        f.ctl(&["taildrop", "receive", "--twice"])
            .unwrap_err()
            .to_string(),
        USAGE,
    );
    fs::write(f.rt.config_path(), "invalid").unwrap();
    assert_eq!(
        f.ctl(&["taildrop", "receive", "--once"])
            .unwrap_err()
            .to_string(),
        "Expected KEY=VALUE in runtime.conf",
    );
    let binary = f.stub("tailscale", "printf '%s\\n' \"$@\" > \"$0.args\"\nexit 47");
    let destination = f.root.join("My Downloads");
    let code =
        f.rt.with_control_lock(|| f.rt.receive(&destination))
            .unwrap();
    assert!(destination.is_dir());
    assert_eq!(code, 47);
    assert_eq!(
        fs::read_to_string(binary.with_extension("args")).unwrap(),
        format!(
            "--socket={}\nfile\nget\n--conflict=rename\n{}\n",
            f.rt.socket().display(),
            destination.display(),
        )
    );
}

#[test]
fn invalid_command_shapes_report_usage_without_side_effects() {
    let f = Fixture::new();
    for args in [
        &[][..],
        &["start", "extra"],
        &["stop", "extra"],
        &["restart", "extra"],
        &["status"],
        &["status", "--json", "extra"],
        &["config", "get", "PORT", "extra"],
        &["config", "set", "PORT"],
        &["logs", "other"],
        &["logs", "daemon", "5"],
        &["taildrop"],
        &["split-tunnel"],
        &["split-tunnel", "sync", "extra"],
        &["doctor"],
        &["supervise", "extra"],
    ] {
        assert_eq!(f.ctl(args).unwrap_err().to_string(), USAGE, "{args:?}");
    }
    assert!(!f.rt.run.join("daemon.wanted").exists());
    assert!(!f.rt.run.join("control.lock").exists());
}

#[test]
fn retry_etxtbsy_retries_only_transient_text_file_busy() {
    let mut attempts = 0;
    let value = retry_etxtbsy(|| {
        attempts += 1;
        if attempts < 3 {
            Err(io::Error::from_raw_os_error(libc::ETXTBSY))
        } else {
            Ok("ready")
        }
    })
    .unwrap();
    assert_eq!(value, "ready");
    assert_eq!(attempts, 3);

    let mut non_retry_attempts = 0;
    let error = retry_etxtbsy::<()>(|| {
        non_retry_attempts += 1;
        Err(io::Error::from_raw_os_error(libc::ENOENT))
    })
    .unwrap_err();
    assert_eq!(error.raw_os_error(), Some(libc::ENOENT));
    assert_eq!(non_retry_attempts, 1);

    let mut exhausted = 0;
    let error = retry_etxtbsy::<()>(|| {
        exhausted += 1;
        Err(io::Error::from_raw_os_error(libc::ETXTBSY))
    })
    .unwrap_err();
    assert_eq!(error.raw_os_error(), Some(libc::ETXTBSY));
    assert_eq!(exhausted, 10);
}
