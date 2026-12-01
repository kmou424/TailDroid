use crate::{Result, Runtime};

#[cfg(any(target_os = "linux", test))]
use std::{
    fs::{self, File, OpenOptions},
    io,
    os::unix::fs::OpenOptionsExt,
    path::Path,
    time::{Duration, Instant},
};

#[cfg(any(target_os = "linux", test))]
#[derive(Default)]
struct Backoff<const N: usize>(usize);

#[cfg(any(target_os = "linux", test))]
impl<const N: usize> Backoff<N> {
    fn next(&mut self, seconds: [u64; N]) -> Duration {
        let delay = Duration::from_secs(seconds[self.0]);
        self.0 = (self.0 + 1).min(N - 1);
        delay
    }
}

#[cfg(any(target_os = "linux", test))]
pub(crate) struct BootWait {
    pub(crate) deadline: Option<Instant>,
    backoff: Backoff<5>,
}

#[cfg(any(target_os = "linux", test))]
impl BootWait {
    pub(crate) fn new(now: Instant) -> Self {
        Self {
            deadline: Some(now),
            backoff: Backoff::default(),
        }
    }

    pub(crate) fn observe(
        &mut self,
        now: Instant,
        event: bool,
        probe: impl FnOnce() -> bool,
    ) -> bool {
        let Some(deadline) = self.deadline else {
            return false;
        };
        if !event && now < deadline {
            return false;
        }
        if probe() {
            self.deadline = None;
            return true;
        }
        if now >= deadline {
            self.deadline = Some(now + self.backoff.next([1, 2, 5, 15, 30]));
        }
        false
    }
}

#[cfg(any(target_os = "linux", test))]
#[derive(Default)]
pub(crate) struct Recovery {
    pub(crate) deadline: Option<Instant>,
    backoff: Backoff<5>,
}

#[cfg(any(target_os = "linux", test))]
impl Recovery {
    pub(crate) fn schedule(&mut self, now: Instant, uptime: Duration) -> Duration {
        if uptime >= Duration::from_secs(60) {
            self.backoff = Backoff::default();
        }
        let delay = self.backoff.next([2, 5, 15, 30, 60]);
        self.deadline = Some(now + delay);
        delay
    }

    pub(crate) fn cancel_unless(&mut self, allowed: bool) {
        if !allowed {
            *self = Self::default();
        }
    }
}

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
        .append(true)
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
        os::{fd::AsFd, unix::net::UnixStream},
        path::Path,
        process::{self, Child, ChildStdout, Command, ExitStatus, Stdio},
        thread::{self, JoinHandle},
        time::{Duration, Instant},
    };

    use super::{
        BootWait, Recovery, Result, Runtime, format_log_line, module_label, rotate_service_log,
    };
    use crate::{
        command, split_tunnel,
        sys::{linux as sys, local_timestamp},
    };

    pub(crate) fn run(rt: &Runtime) -> Result<()> {
        let _watcher = rt.lock("watcher.lock", true)?;
        let log_rotated =
            if env::var_os("TAILDROID_SUPERVISE_STDIO").as_deref() != Some("1".as_ref()) {
                rt.with_control_lock(|| {
                    let (log, rotated) = rotate_service_log(&rt.run)?;
                    sys::redirect_stdio(&log)?;
                    Ok(rotated)
                })?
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
        let mut module_watch = sys::inotify(&rt.module, 0)?;
        let mut intent_watch = sys::inotify(&rt.run, libc::IN_CLOSE_WRITE)?;
        log(
            "INFO",
            &format!("module watch attached path=\"{}\"", rt.module.display()),
        );
        let started = Instant::now();
        let mut boot = BootWait::new(started);
        let mut boot_log = BootLog::start();
        let mut supervision = Supervision::default();
        supervision.sync_module(rt);
        log("INFO", "waiting for sys.boot_completed");
        while !sys::terminated() {
            let timeout = boot
                .deadline
                .into_iter()
                .chain(supervision.recovery.deadline)
                .min()
                .map_or(-1, |deadline| {
                    deadline
                        .saturating_duration_since(Instant::now())
                        .as_nanos()
                        .div_ceil(1_000_000) as i32
                });
            let [sig, module, intent, child, boot_event] = match sys::poll(
                [
                    Some(signal),
                    Some(module_watch.as_fd()),
                    Some(intent_watch.as_fd()),
                    supervision
                        .child
                        .as_ref()
                        .map(|reaper| reaper.event.as_fd()),
                    boot_log.as_ref().map(|source| source.output.as_fd()),
                ],
                timeout,
            ) {
                Ok(events) => events,
                Err(error) if error.kind() == io::ErrorKind::Interrupted => continue,
                Err(error) => return Err(error.into()),
            };
            if sig != 0 || sys::terminated() {
                break;
            }
            let module_changed =
                watch_changed(&mut module_watch, module, &[b"disable", b"remove"])?;
            let intent_changed = watch_changed(&mut intent_watch, intent, &[b"daemon.wanted"])?;
            if module_changed {
                supervision.sync_module(rt);
            }
            if module_changed || intent_changed {
                supervision
                    .recovery
                    .cancel_unless(rt.daemon_recovery_allowed());
            }
            if child != 0 {
                supervision.child_exited(rt);
            }
            if boot_event != 0
                && let Some(source) = boot_log.as_mut()
                && !source.read_event(boot_event)
            {
                boot_log = None;
            }
            if boot.observe(Instant::now(), boot_event != 0, boot_completed) {
                boot_log = None;
                log(
                    "INFO",
                    &format!(
                        "boot_completed observed elapsed={:.1}s",
                        started.elapsed().as_secs_f64()
                    ),
                );
                supervision.try_start(rt, StartReason::Boot);
            } else if module_changed
                && boot.deadline.is_none()
                && supervision.recovery.deadline.is_none()
            {
                supervision.try_start(rt, StartReason::Unblocked);
            }
            if supervision
                .recovery
                .deadline
                .is_some_and(|deadline| Instant::now() >= deadline)
            {
                supervision.recovery.deadline = None;
                supervision.try_start(rt, StartReason::Recovery);
            }
        }
        log("INFO", "received termination signal; exiting");
        Ok(())
    }

    #[derive(Default)]
    struct Supervision {
        child: Option<Reaper>,
        recovery: Recovery,
    }

    enum StartReason {
        Boot,
        Unblocked,
        Recovery,
    }

    impl Supervision {
        fn sync_module(&mut self, rt: &Runtime) {
            if rt.blocked() {
                self.recovery.cancel_unless(false);
                report(rt.with_control_lock(|| {
                    if rt.blocked() {
                        log(
                            "INFO",
                            "module disabled or marked for removal; stopping tailscaled",
                        );
                        rt.stop_daemon_for_module()?;
                    }
                    Ok(())
                }));
            }
        }

        fn try_start(&mut self, rt: &Runtime, reason: StartReason) {
            report(rt.with_control_lock(|| {
                if sys::terminated() || rt.blocked() || self.child.is_some() {
                    return Ok(());
                }
                if rt.read_daemon_pid().is_some() {
                    self.recovery.cancel_unless(false);
                    return Ok(());
                }
                let wanted = rt.daemon_wanted()?;
                let wanted = wanted.as_deref();
                let should_start = match reason {
                    StartReason::Boot => {
                        wanted != Some("stopped") && &rt.config()?["AUTO_START"] == "true"
                    }
                    StartReason::Unblocked => {
                        wanted == Some("running")
                            || (wanted.is_none() && &rt.config()?["AUTO_START"] == "true")
                    }
                    StartReason::Recovery => wanted == Some("running"),
                };
                if should_start && let Err(error) = self.start(rt) {
                    self.schedule_recovery(rt, Duration::ZERO);
                    return Err(error);
                }
                Ok(())
            }));
        }

        fn start(&mut self, rt: &Runtime) -> Result<()> {
            let (event, notifier) = UnixStream::pair()?;
            let Some(mut child) = rt.start_daemon()? else {
                return Ok(());
            };
            let started = Instant::now();
            let pid = child.id();
            let worker = match thread::Builder::new()
                .name("tailscaled-reaper".into())
                .spawn(move || {
                    let result = child.wait();
                    let exited = Instant::now();
                    drop(notifier);
                    (exited, result)
                }) {
                Ok(worker) => worker,
                Err(error) => {
                    rt.stop_daemon_for_module()?;
                    return Err(error.into());
                }
            };
            self.child = Some(Reaper {
                event,
                worker,
                started,
                pid,
            });
            log("INFO", &format!("tailscaled started pid={pid}"));
            Ok(())
        }

        fn child_exited(&mut self, rt: &Runtime) {
            let Some(reaper) = self.child.take() else {
                return;
            };
            let (uptime, status) = match reaper.worker.join() {
                Ok((exited, Ok(status))) => (exited - reaper.started, status.to_string()),
                Ok((exited, Err(error))) => {
                    (exited - reaper.started, format!("wait failed: {error}"))
                }
                Err(_) => (Duration::ZERO, "reaper panicked".into()),
            };
            report(rt.with_control_lock(|| {
                let recover = rt.daemon_recovery_allowed() && rt.read_daemon_pid().is_none();
                log(
                    if recover { "WARN" } else { "INFO" },
                    &format!("tailscaled pid={} exited: {status}", reaper.pid),
                );
                if recover {
                    self.schedule_recovery(rt, uptime);
                } else {
                    self.recovery.cancel_unless(false);
                }
                Ok(())
            }));
        }

        fn schedule_recovery(&mut self, rt: &Runtime, uptime: Duration) {
            if rt.daemon_recovery_allowed() {
                let delay = self.recovery.schedule(Instant::now(), uptime);
                log(
                    "INFO",
                    &format!("tailscaled restart scheduled in {}s", delay.as_secs()),
                );
            } else {
                self.recovery.cancel_unless(false);
            }
        }
    }

    struct Reaper {
        event: UnixStream,
        worker: JoinHandle<(Instant, io::Result<ExitStatus>)>,
        started: Instant,
        pid: u32,
    }

    fn watch_changed(watch: &mut File, event: libc::c_short, names: &[&[u8]]) -> Result<bool> {
        if event == 0 {
            return Ok(false);
        }
        if event & (libc::POLLERR | libc::POLLHUP | libc::POLLNVAL) != 0 {
            return Err("inotify watch closed".into());
        }
        let mut buffer = [0_u8; 16 * 1024];
        let read = match watch.read(&mut buffer) {
            Ok(n) => n,
            Err(error)
                if matches!(
                    error.kind(),
                    io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted
                ) =>
            {
                return Ok(false);
            }
            Err(error) => return Err(error.into()),
        };
        let mut changed = false;
        let mut events = &buffer[..read];
        while !events.is_empty() {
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
                return Err("inotify watch was removed".into());
            }
            if mask & libc::IN_Q_OVERFLOW != 0 {
                log("WARN", "inotify queue overflow; reconciling state");
                changed = true;
            }
            if name
                .split(|byte| *byte == 0)
                .next()
                .is_some_and(|name| names.contains(&name))
            {
                changed = true;
            }
        }
        Ok(changed)
    }

    fn log(level: &str, message: &str) {
        eprintln!("{}", format_log_line(&local_timestamp(), level, message));
    }

    fn report(result: Result<()>) {
        if let Err(error) = result {
            log("ERROR", &error.to_string());
        }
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

    struct BootLog {
        child: Child,
        output: ChildStdout,
    }

    impl BootLog {
        fn start() -> Option<Self> {
            boot_command("logcat")
                .and_then(|mut cmd| {
                    cmd.args([
                        "-b",
                        "events",
                        "-T",
                        "1",
                        "-s",
                        "boot_progress_enable_screen:I",
                    ])
                    .stdout(Stdio::piped())
                    .stderr(Stdio::null())
                    .spawn()
                })
                .map(|mut child| Self {
                    output: child.stdout.take().expect("piped logcat stdout"),
                    child,
                })
                .inspect_err(|error| log("WARN", &format!("cannot start boot logcat: {error}")))
                .ok()
        }

        fn read_event(&mut self, event: libc::c_short) -> bool {
            event & libc::POLLIN != 0
                && match self.output.read(&mut [0; 8192]) {
                    Ok(n) => n != 0,
                    Err(error) => error.kind() == io::ErrorKind::Interrupted,
                }
        }
    }

    impl Drop for BootLog {
        fn drop(&mut self) {
            let _ = self.child.kill();
            let _ = self.child.wait();
        }
    }
}
