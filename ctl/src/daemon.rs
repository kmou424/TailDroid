use std::{
    fs::{self, File, OpenOptions},
    io::{self, Write},
    os::unix::fs::OpenOptionsExt,
    path::{Path, PathBuf},
    process::{Child, Stdio},
    thread,
    time::{Duration, Instant},
};

use crate::{
    Config, DIRECT_TAILDROP_ENV, Result, Runtime, atomic_write, command, command_status, decimal,
    localapi, path_arg, remove_file, spawn_command, sys,
};

const CHECK_INTERVAL: Duration = Duration::from_millis(50);

impl Runtime {
    pub(crate) fn daemon_bin(&self) -> PathBuf {
        self.module.join("bin/tailscaled")
    }

    fn pidfile(&self) -> PathBuf {
        self.run.join("tailscaled.pid")
    }

    pub(crate) fn daemon_log(&self) -> PathBuf {
        self.run.join("tailscaled.log")
    }

    fn state_arg(&self) -> std::ffi::OsString {
        path_arg("--state=", &self.data.join("state/tailscaled.state"))
    }

    pub(crate) fn blocked(&self) -> bool {
        self.module.join("disable").exists() || self.module.join("remove").exists()
    }

    #[cfg(any(target_os = "linux", test))]
    pub(crate) fn daemon_wanted(&self) -> io::Result<Option<String>> {
        match fs::read_to_string(self.run.join("daemon.wanted")) {
            Ok(value) => Ok(Some(value.trim_end_matches('\n').to_owned())),
            Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(None),
            Err(error) => Err(error),
        }
    }

    #[cfg(any(target_os = "linux", test))]
    pub(crate) fn daemon_recovery_allowed(&self) -> bool {
        !self.blocked()
            && self
                .daemon_wanted()
                .is_ok_and(|value| value.as_deref() == Some("running"))
    }

    pub(crate) fn is_daemon(&self, pid: i32) -> bool {
        if pid <= 0 {
            return false;
        }
        let proc = self.proc.join(pid.to_string());
        if !fs::read(proc.join("comm")).is_ok_and(|comm| comm == b"tailscaled\n") {
            return false;
        }
        let Ok(stat) = fs::read_to_string(proc.join("stat")) else {
            return false;
        };
        let Some((_, state)) = stat.rsplit_once(") ") else {
            return false;
        };
        if state.is_empty() || state.starts_with("Z ") || state.starts_with("X ") {
            return false;
        }
        let socket = self.socket_arg();
        fs::read(proc.join("cmdline")).is_ok_and(|line| {
            line.split(|b| *b == 0)
                .any(|arg| arg == socket.as_encoded_bytes())
        })
    }

    pub(crate) fn read_daemon_pid(&self) -> Option<i32> {
        let text = fs::read_to_string(self.pidfile()).ok()?;
        let (pid, _) = text.split_once('\n')?;
        if pid.starts_with('0') {
            return None;
        }
        let pid = decimal(pid)?.parse().ok()?;
        self.is_daemon(pid).then_some(pid)
    }

    pub(crate) fn daemon_taildrop_dir(&self, pid: i32) -> Option<Vec<u8>> {
        let env = fs::read(self.proc.join(pid.to_string()).join("environ")).ok()?;
        env.split(|b| *b == 0)
            .filter_map(|entry| {
                let rest = entry.strip_prefix(DIRECT_TAILDROP_ENV.as_bytes())?;
                rest.strip_prefix(b"=").filter(|value| !value.is_empty())
            })
            .next()
            .map(<[u8]>::to_vec)
    }

    pub(crate) fn set_description(&self, tag: &str) -> io::Result<()> {
        let path = self.prop();
        if !path.is_file() {
            return Ok(());
        }
        let input = fs::read(&path)?;
        let mut output = Vec::with_capacity(input.len() + tag.len() + 3);
        for line in input.split_inclusive(|b| *b == b'\n') {
            if let Some(description) = line.strip_prefix(b"description=") {
                output.extend_from_slice(b"description=[");
                output.extend_from_slice(tag.as_bytes());
                output.extend_from_slice(b"] ");
                output.extend_from_slice(strip_status_tags(description));
            } else {
                output.extend_from_slice(line);
            }
            if !line.ends_with(b"\n") {
                output.push(b'\n');
            }
        }
        atomic_write(&path, &output, 0o644)
    }

    fn set_wanted(&self, value: &[u8]) -> Result<()> {
        atomic_write(&self.run.join("daemon.wanted"), value, 0o600)
            .map_err(|error| format!("Cannot record daemon intent: {error}").into())
    }

    pub(crate) fn start_daemon(&self) -> Result<Option<Child>> {
        if self.blocked() {
            return Err("Module is disabled or marked for removal".into());
        }
        let config = self.config()?;
        self.set_wanted(b"running\n")?;
        if self.read_daemon_pid().is_some() {
            self.set_running_description()?;
            self.sync_split_tunnel_on_start(&config);
            return Ok(None);
        }
        let binary = self.daemon_bin();
        if !sys::executable(&binary) {
            self.set_description("Stopped")?;
            return Err("tailscaled is missing or not executable".into());
        }
        fs::create_dir_all(self.data.join("state"))?;
        fs::create_dir_all(self.data.join("taildrop"))?;
        fs::create_dir_all(&self.run)?;
        remove_file(&self.pidfile())?;
        remove_file(&self.socket())?;
        let log_path = self.daemon_log();
        if log_path.is_file() {
            fs::rename(&log_path, self.run.join("tailscaled.log.bak"))?;
        }
        let log = File::create(&log_path)?;
        let mut cmd = command(binary);
        cmd.arg(self.state_arg())
            .arg(self.socket_arg())
            .arg(format!("--tun={}", config.tun()))
            .arg(format!("--port={}", &config["PORT"]))
            .arg(format!("--verbose={}", &config["VERBOSE"]))
            .args(config["EXTRA_DAEMON_FLAGS"].split_ascii_whitespace())
            .stdin(Stdio::null())
            .stdout(log.try_clone()?)
            .stderr(log);
        if let Some(dir) = config.direct_taildrop() {
            self.prepare_taildrop(Path::new(dir));
            cmd.env(DIRECT_TAILDROP_ENV, dir);
        } else {
            cmd.env_remove(DIRECT_TAILDROP_ENV);
        }
        let proxy_listen = &config["PROXY_LISTEN"];
        if !proxy_listen.is_empty() {
            cmd.arg(format!("--socks5-server={proxy_listen}"))
                .arg(format!("--outbound-http-proxy-listen={proxy_listen}"));
        }
        cmd.env("TAILDROID_DNS_MODE", &config["DNS_MODE"]);
        if let Some(tz) = crate::tz::system_timezone_name() {
            cmd.env("TZ", tz);
        }
        let dns_listen = &config["DNS_LISTEN"];
        if config.effective_dns_mode() == "userspace" && !dns_listen.is_empty() {
            cmd.env("TAILDROID_DNS_LISTEN", dns_listen);
        } else {
            cmd.env_remove("TAILDROID_DNS_LISTEN");
        }
        sys::detach(&mut cmd);

        let child = match spawn_command(&mut cmd) {
            Ok(mut child) => {
                let pid = child.id() as i32;
                let started = wait_for(Duration::from_secs(2), || {
                    Ok(match child.try_wait()? {
                        Some(_) => Some(false),
                        None if self.is_daemon(pid) => Some(true),
                        None => None,
                    })
                });
                if matches!(started, Ok(Some(true))) {
                    if let Err(error) =
                        atomic_write(&self.pidfile(), format!("{pid}\n").as_bytes(), 0o600)
                    {
                        let _ = child.kill();
                        let _ = child.wait();
                        return Err(format!("Cannot record tailscaled PID: {error}").into());
                    }
                    let ready = wait_for(Duration::from_secs(2), || {
                        Ok(match child.try_wait()? {
                            Some(_) => Some(false),
                            None if crate::report::socket_ready(&self.socket()) => Some(true),
                            None => None,
                        })
                    });
                    if matches!(ready, Ok(None | Some(true)))
                        && matches!(child.try_wait(), Ok(None))
                    {
                        Some(child)
                    } else {
                        log_failed_child(&mut child);
                        remove_file(&self.pidfile())?;
                        remove_file(&self.socket())?;
                        None
                    }
                } else {
                    log_failed_child(&mut child);
                    None
                }
            }
            Err(error) => {
                eprintln!("Cannot spawn tailscaled: {error}");
                None
            }
        };
        let Some(mut child) = child else {
            self.set_description("Stopped")?;
            return Err(format!("tailscaled failed to start; see {}", log_path.display()).into());
        };
        if self.blocked() {
            let stop_result = self.stop_daemon_for_module();
            let _ = child.wait();
            stop_result?;
            return Ok(None);
        }
        if let Err(error) = self.set_running_description() {
            let _ = self.stop_daemon();
            let _ = child.wait();
            return Err(error.into());
        }
        self.sync_split_tunnel_on_start(&config);
        Ok(Some(child))
    }

    fn set_running_description(&self) -> io::Result<()> {
        if !matches!(
            localapi::get_runtime(&self.socket()),
            localapi::RuntimeProbe::Supported(_)
        ) {
            self.set_description("Running")?;
        }
        Ok(())
    }

    fn sync_split_tunnel_on_start(&self, config: &Config) {
        if let Err(error) = self.reconcile_split_tunnel(Some(config)) {
            eprintln!("Warning: {error}");
        }
    }

    pub(crate) fn stop_daemon(&self) -> Result<()> {
        self.set_wanted(b"stopped\n")?;
        self.stop_daemon_for_module()
    }

    pub(crate) fn stop_daemon_for_module(&self) -> Result<()> {
        let pidfile = self.pidfile();
        let had_pidfile = pidfile.exists();
        if let Some(pid) = self.read_daemon_pid() {
            sys::signal(pid, libc::SIGTERM);
            if !self.wait_until_stopped(pid, Duration::from_secs(5))? {
                if self.is_daemon(pid) {
                    sys::signal(pid, libc::SIGKILL);
                }
                if !self.wait_until_stopped(pid, Duration::from_secs(1))? {
                    return Err("tailscaled did not stop".into());
                }
            }
        }
        if let Err(error) = self.reconcile_split_tunnel(None) {
            eprintln!("Warning: {error}");
        }
        let binary = self.daemon_bin();
        if had_pidfile && sys::executable(&binary) {
            let config = match self.config() {
                Ok(config) => config,
                Err(error) => {
                    eprintln!("{error}");
                    Config::default()
                }
            };
            let mut cleanup = command(binary);
            cleanup
                .arg("--cleanup")
                .arg(self.state_arg())
                .arg(format!("--tun={}", config.tun()))
                .stdout(Stdio::null())
                .stderr(Stdio::null());
            let _ = command_status(&mut cleanup);
        }
        remove_file(&pidfile)?;
        remove_file(&self.socket())?;
        self.set_description("Stopped")?;
        Ok(())
    }

    pub(crate) fn prepare_taildrop(&self, dir: &Path) {
        let host_dir = resolve_taildrop_storage_path(dir);
        // Do not create Android shared-storage roots before they are mounted.
        let root = storage_root_for(dir);
        if root.is_none_or(|root| root.is_dir()) {
            let _ = fs::create_dir_all(&host_dir);
        }
        if taildrop_dir_ready(dir) {
            return;
        }
        let message = format!(
            "{} [WARN] daemon: Taildrop storage not writable; awaiting storage readiness path={dir:?}\n",
            sys::local_timestamp(),
        );
        let written = OpenOptions::new()
            .append(true)
            .create(true)
            .mode(0o600)
            .custom_flags(libc::O_NOFOLLOW | libc::O_NONBLOCK)
            .open(self.run.join("service.log"))
            .and_then(|mut log| {
                if !log.metadata()?.is_file() {
                    return Err(io::Error::other("service.log is not a regular file"));
                }
                log.write_all(message.as_bytes())
            });
        if written.is_err() {
            eprint!("{message}");
        }
    }

    fn wait_until_stopped(&self, pid: i32, timeout: Duration) -> io::Result<bool> {
        Ok(wait_for(timeout, || Ok((!self.is_daemon(pid)).then_some(())))?.is_some())
    }
}

fn storage_root_for(path: &Path) -> Option<std::path::PathBuf> {
    let matched = ["/sdcard", "/storage/emulated/0"]
        .into_iter()
        .map(Path::new)
        .find(|root| path.starts_with(root))?;
    Some(
        std::env::var_os("TAILDROID_STORAGE_ROOT")
            .filter(|value| !value.is_empty())
            .map_or_else(|| matched.to_path_buf(), std::path::PathBuf::from),
    )
}

fn resolve_taildrop_storage_path(path: &Path) -> std::borrow::Cow<'_, Path> {
    let Some(override_root) =
        std::env::var_os("TAILDROID_STORAGE_ROOT").filter(|value| !value.is_empty())
    else {
        return std::borrow::Cow::Borrowed(path);
    };
    for prefix in ["/sdcard", "/storage/emulated/0"] {
        if let Ok(rest) = path.strip_prefix(prefix) {
            return std::borrow::Cow::Owned(Path::new(&override_root).join(rest));
        }
    }
    std::borrow::Cow::Borrowed(path)
}

pub(crate) fn taildrop_dir_ready(path: &Path) -> bool {
    let resolved = resolve_taildrop_storage_path(path);
    resolved.is_dir() && sys::accessible(&resolved, libc::W_OK | libc::X_OK)
}

fn log_failed_child(child: &mut Child) {
    match child.try_wait() {
        Ok(Some(status)) => eprintln!(
            "tailscaled pid={} exited during startup: {status}",
            child.id()
        ),
        _ => {
            let _ = child.kill();
            let _ = child.wait();
        }
    }
}

fn strip_status_tags(mut description: &[u8]) -> &[u8] {
    while let Some(end) = description.windows(2).position(|pair| pair == b"] ") {
        let tag = &description[..end];
        if !matches!(
            tag,
            b"[Running" | b"[Stopped" | b"[Starting" | b"[Needs Login"
        ) && !tag
            .strip_prefix(b"[Active | ")
            .and_then(|ip| std::str::from_utf8(ip).ok())
            .is_some_and(|ip| ip.parse::<std::net::IpAddr>().is_ok())
        {
            break;
        }
        description = &description[end + 2..];
    }
    description
}

fn wait_for<T>(
    timeout: Duration,
    mut check: impl FnMut() -> io::Result<Option<T>>,
) -> io::Result<Option<T>> {
    let deadline = Instant::now() + timeout;
    loop {
        if let Some(result) = check()? {
            return Ok(Some(result));
        }
        let remaining = deadline.saturating_duration_since(Instant::now());
        if remaining.is_zero() {
            return Ok(None);
        }
        thread::sleep(CHECK_INTERVAL.min(remaining));
    }
}
