use crate::{Result, Runtime};

#[cfg(any(target_os = "linux", test))]
use std::{
    fs::{self, File, OpenOptions},
    io,
    os::unix::fs::OpenOptionsExt,
    path::Path,
};

#[cfg(any(target_os = "linux", test))]
pub(crate) fn rotate_service_log(run_dir: &Path) -> io::Result<(File, bool)> {
    fs::create_dir_all(run_dir)?;
    let path = run_dir.join("service.log");
    let rotated = match fs::symlink_metadata(&path) {
        Ok(meta) if meta.file_type().is_file() => {
            fs::rename(&path, run_dir.join("service.log.bak"))?;
            true
        }
        Ok(_) => {
            fs::remove_file(&path)?;
            false
        }
        Err(error) if error.kind() == io::ErrorKind::NotFound => false,
        Err(error) => return Err(error),
    };
    let file = OpenOptions::new()
        .write(true)
        .create_new(true)
        .mode(0o600)
        .open(path)?;
    Ok((file, rotated))
}

#[cfg(any(target_os = "linux", test))]
pub(crate) fn format_log_line(timestamp: &str, level: &str, message: &str) -> String {
    format!("{timestamp} [{level}] supervise: {message}")
}

#[cfg(any(target_os = "linux", test))]
pub(crate) fn module_label(prop_path: &Path) -> String {
    let Ok(properties) = fs::read_to_string(prop_path) else {
        return "unknown".into();
    };
    let value = |key| {
        properties
            .lines()
            .find_map(|line| line.strip_prefix(key))
            .map(str::trim)
            .filter(|value| !value.is_empty())
    };
    match (value("version="), value("versionCode=")) {
        (Some(version), Some(code)) => format!("{version}({code})"),
        _ => "unknown".into(),
    }
}

#[cfg(not(target_os = "linux"))]
pub(crate) fn run(_: &Runtime) -> Result<()> {
    Err("supervise is only available on Linux".into())
}

#[cfg(target_os = "linux")]
pub(crate) use linux::run;

#[cfg(target_os = "linux")]
mod linux {
    use std::{
        env,
        fs::File,
        io::{self, Read},
        os::fd::{AsFd, BorrowedFd},
        path::Path,
        process::{self, Child, Command, Stdio},
        thread,
        time::{Duration, Instant},
    };

    use super::{Result, Runtime, format_log_line, module_label, rotate_service_log};
    use crate::{
        command, split_tunnel,
        sys::{linux as sys, local_timestamp},
    };

    pub(crate) fn run(rt: &Runtime) -> Result<()> {
        let _watcher = rt.lock("watcher.lock", true)?;
        let log_rotated =
            if env::var_os("TAILDROID_SUPERVISE_STDIO").as_deref() != Some("1".as_ref()) {
                let (log, rotated) = rotate_service_log(&rt.run)?;
                sys::redirect_stdio(&log)?;
                rotated
            } else {
                false
            };
        let signal = sys::signal_pipe()?.as_fd();
        log(
            "INFO",
            &format!(
                "started pid={} module={} log_rotated={log_rotated}",
                process::id(),
                module_label(&rt.prop())
            ),
        );
        let boot_ready = wait_for_boot(signal)?;
        if sys::terminated() {
            log("INFO", "received termination signal; exiting");
            return Ok(());
        }
        if !boot_ready {
            log(
                "WARN",
                "boot completion was not observed; skipping automatic start",
            );
        }
        let mut watch = sys::inotify(&rt.module)?;
        log(
            "INFO",
            &format!("module watch attached path=\"{}\"", rt.module.display()),
        );
        if boot_ready && !sys::terminated() {
            report(rt.with_control_lock(|| {
                if rt.blocked() {
                    log(
                        "INFO",
                        "module disabled or marked for removal; skipping automatic start",
                    );
                } else if &rt.config()?["AUTO_START"] != "true" {
                    log("INFO", "auto-start disabled; leaving tailscaled stopped");
                } else {
                    log("INFO", "auto-start starting tailscaled");
                    start_and_log(rt)?;
                }
                Ok(())
            }));
        }
        loop {
            match sys::poll([signal, watch.as_fd()], -1) {
                Ok([event, _]) if event != 0 => {
                    log("INFO", "received termination signal; exiting");
                    return Ok(());
                }
                Ok([_, event]) if event & libc::POLLIN != 0 => handle_events(rt, &mut watch)?,
                Ok([_, event]) if event != 0 => return Err("Module watch closed".into()),
                Ok(_) => {}
                Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
                Err(error) => return Err(error.into()),
            }
        }
    }

    fn log(level: &str, message: &str) {
        eprintln!("{}", format_log_line(&local_timestamp(), level, message));
    }

    fn report(result: Result<()>) {
        if let Err(error) = result {
            log("ERROR", &error.to_string());
        }
    }

    fn start(rt: &Runtime) -> Result<()> {
        if let Some(mut child) = rt.start_daemon()?
            && let Err(error) = thread::Builder::new()
                .name("tailscaled-reaper".into())
                .spawn(move || {
                    let _ = child.wait();
                })
        {
            let _ = rt.stop_daemon();
            return Err(error.into());
        }
        Ok(())
    }

    fn start_and_log(rt: &Runtime) -> Result<()> {
        start(rt)?;
        if let Some(pid) = rt.read_daemon_pid() {
            log("INFO", &format!("tailscaled started pid={pid}"));
        }
        Ok(())
    }

    fn sync_module_state(rt: &Runtime) -> Result<()> {
        rt.with_control_lock(|| {
            if rt.blocked() {
                rt.stop_daemon()?;
            } else if rt.read_daemon_pid().is_none() && &rt.config()?["AUTO_START"] == "true" {
                start(rt)?;
            }
            Ok(())
        })
    }

    fn handle_events(rt: &Runtime, watch: &mut File) -> Result<()> {
        let mut buffer = [0_u8; 16 * 1024];
        let read = match watch.read(&mut buffer) {
            Ok(n) => n,
            Err(error)
                if matches!(
                    error.kind(),
                    io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted
                ) =>
            {
                return Ok(());
            }
            Err(error) => return Err(error.into()),
        };
        let mut events = &buffer[..read];
        while !events.is_empty() && !sys::terminated() {
            // The Linux inotify ABI has four 32-bit header fields followed by the padded name.
            let (header, remaining) = events
                .split_at_checked(16)
                .ok_or("Truncated inotify header")?;
            let mask = u32::from_ne_bytes(header[4..8].try_into()?);
            let len = u32::from_ne_bytes(header[12..16].try_into()?) as usize;
            let (name, rest) = remaining
                .split_at_checked(len)
                .ok_or("Truncated inotify filename")?;
            events = rest;
            if mask & libc::IN_IGNORED != 0 {
                return Err("Module watch was removed".into());
            }
            if mask & libc::IN_Q_OVERFLOW != 0 {
                log("WARN", "inotify queue overflow; reconciling module state");
                report(sync_module_state(rt));
                continue;
            }
            if name.split(|byte| *byte == 0).next() != Some(b"disable") {
                continue;
            }
            if mask & (libc::IN_CREATE | libc::IN_MOVED_TO) != 0 {
                log("WARN", "inotify event=disable_created; stopping tailscaled");
                report(rt.with_control_lock(|| {
                    rt.stop_daemon()?;
                    log("INFO", "tailscaled stopped");
                    Ok(())
                }));
            } else if mask & (libc::IN_DELETE | libc::IN_MOVED_FROM) != 0 {
                log("INFO", "inotify event=disable_removed; starting tailscaled");
                report(rt.with_control_lock(|| {
                    if !rt.module.join("remove").exists() {
                        start_and_log(rt)?;
                    }
                    Ok(())
                }));
            }
        }
        Ok(())
    }

    fn boot_command(name: &str) -> io::Result<Command> {
        split_tunnel::find_on_path(name)
            .or_else(|| {
                let path = Path::new("/system/bin").join(name);
                (path.is_file() && crate::sys::executable(&path)).then_some(path)
            })
            .map(command)
            .ok_or_else(|| io::ErrorKind::NotFound.into())
    }

    fn boot_completed() -> bool {
        boot_command("getprop")
            .and_then(|mut cmd| cmd.arg("sys.boot_completed").stderr(Stdio::null()).output())
            .is_ok_and(|output| {
                let mut value = output.stdout.as_slice();
                while let Some(rest) = value.strip_suffix(b"\n") {
                    value = rest;
                }
                output.status.success() && value == b"1"
            })
    }

    fn wait_for_boot(signal: BorrowedFd<'_>) -> io::Result<bool> {
        if boot_completed() {
            log("INFO", "boot_completed already set");
            return Ok(true);
        }
        let timeout = env::var("TAILDROID_BOOT_TIMEOUT_SECS")
            .ok()
            .and_then(|s| s.parse::<u64>().ok())
            .unwrap_or(180)
            .min(180);
        let started = Instant::now();
        let deadline = started + Duration::from_secs(timeout);
        log(
            "INFO",
            &format!("waiting for sys.boot_completed timeout={timeout}s"),
        );
        let mut logcat = boot_command("logcat")
            .and_then(|mut cmd| {
                cmd.args(["-b", "system", "-b", "events", "-T", "1"])
                    .stdout(Stdio::piped())
                    .stderr(Stdio::null())
                    .spawn()
            })
            .map(BootLog)
            .inspect_err(|error| log("WARN", &format!("cannot start boot logcat: {error}")))
            .ok();
        let mut output = logcat.as_mut().and_then(|child| child.0.stdout.take());
        let mut buffer = [0_u8; 8192];
        loop {
            if sys::terminated() {
                return Ok(false);
            }
            if boot_completed() {
                log(
                    "INFO",
                    &format!(
                        "boot_completed observed elapsed={:.1}s",
                        started.elapsed().as_secs_f64()
                    ),
                );
                return Ok(true);
            }
            let remaining = deadline.saturating_duration_since(Instant::now());
            if remaining.is_zero() {
                return Ok(false);
            }
            let max_wait = Duration::from_secs(if output.is_some() { 5 } else { 2 });
            let millis = remaining.min(max_wait).as_nanos().div_ceil(1_000_000) as i32;
            let ready = if let Some(pipe) = output.as_ref() {
                sys::poll([signal, pipe.as_fd()], millis)
            } else {
                sys::poll([signal], millis).map(|[sig]| [sig, 0])
            };
            match ready {
                Ok([sig, _]) if sig != 0 => return Ok(false),
                Ok([_, events]) if events & libc::POLLIN != 0 => {
                    if let Some(pipe) = output.as_mut() {
                        match pipe.read(&mut buffer) {
                            Ok(0) => output = None,
                            Ok(_) => {}
                            Err(error) if error.kind() == io::ErrorKind::Interrupted => {}
                            Err(error) => return Err(error),
                        }
                    }
                }
                Ok([_, events]) if events != 0 => output = None,
                Ok(_) => {}
                Err(error) if error.kind() == io::ErrorKind::Interrupted => {}
                Err(error) => return Err(error),
            }
        }
    }

    struct BootLog(Child);

    impl Drop for BootLog {
        fn drop(&mut self) {
            let _ = self.0.kill();
            let _ = self.0.wait();
        }
    }
}
