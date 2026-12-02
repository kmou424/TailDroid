mod config;
mod daemon;
mod json;
mod localapi;
mod report;
mod split_tunnel;
mod supervise;
mod sys;
mod tz;

#[cfg(test)]
mod tests;

use std::{
    env,
    ffi::{OsStr, OsString},
    fs::{self, File, OpenOptions},
    io::{self, Read, Seek, SeekFrom, Write},
    os::unix::{fs::OpenOptionsExt, process::ExitStatusExt},
    path::{Path, PathBuf},
    process::{Child, Command, ExitCode, ExitStatus, Output},
    sync::atomic::{AtomicUsize, Ordering},
    thread,
    time::Duration,
};

use config::Config;

type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;

const USAGE: &str = "Usage: taildroid-ctl {start|stop|restart|status --json|config get [KEY]|config set KEY VALUE|logs daemon|service [--lines N]|taildrop receive [--once]|split-tunnel sync|doctor --json|supervise}";
const DIRECT_TAILDROP_ENV: &str = "TAILDROID_TAILDROP_DIR";

struct Runtime {
    module: PathBuf,
    data: PathBuf,
    run: PathBuf,
    proc: PathBuf,
    ip_override: Option<OsString>,
}

impl Runtime {
    fn new(module: PathBuf, data: PathBuf, proc: PathBuf, ip_override: Option<OsString>) -> Self {
        let run = data.join("run");
        Self {
            module,
            data,
            run,
            proc,
            ip_override,
        }
    }

    fn from_env() -> Self {
        fn path(key: &str, default: &str) -> PathBuf {
            env::var_os(key)
                .filter(|s| !s.is_empty())
                .map_or_else(|| default.into(), PathBuf::from)
        }
        Self::new(
            path("TAILDROID_MODDIR", "/data/adb/modules/taildroid"),
            path("TAILDROID_DATA_DIR", "/data/adb/taildroid"),
            path("TAILDROID_PROC_DIR", "/proc"),
            env::var_os("TAILDROID_IP_BIN").filter(|value| !value.is_empty()),
        )
    }

    fn prop(&self) -> PathBuf {
        self.module.join("module.prop")
    }

    fn config_path(&self) -> PathBuf {
        self.data.join("runtime.conf")
    }

    fn config(&self) -> Result<Config> {
        Config::load(&self.config_path())
    }

    fn socket(&self) -> PathBuf {
        self.run.join("tailscaled.sock")
    }

    fn socket_arg(&self) -> OsString {
        path_arg("--socket=", &self.socket())
    }

    fn control_lock(&self) -> Result<File> {
        self.lock("control.lock", false)
    }

    fn lock(&self, name: &str, nonblocking: bool) -> Result<File> {
        fs::create_dir_all(&self.run)
            .map_err(|error| format!("Cannot create runtime directory: {error}"))?;
        sys::lock(&self.run.join(name), nonblocking)
            .map_err(|error| format!("Cannot lock {name}: {error}").into())
    }

    fn with_control_lock<T>(&self, f: impl FnOnce() -> Result<T>) -> Result<T> {
        let _lock = self.control_lock()?;
        f()
    }

    fn config_set(&self, key: &str, value: &str) -> Result<()> {
        let previous = self.config()?;
        let previous_value = previous.get(key).map(str::to_owned);
        let mut config = previous;
        config.set(key, value)?;
        if key == "TAILDROP_DIR" {
            create_taildrop_dir(&config["TAILDROP_DIR"])?;
        }
        let path = self.config_path();
        config.write(&path)?;
        let applied = match key {
            "TAILDROP_AUTO_RECEIVE" | "TAILDROP_DIR" => {
                let Some(pid) = self.read_daemon_pid() else {
                    return Ok(());
                };
                let target = config.direct_taildrop();
                match localapi::set_taildrop(&self.socket(), target.unwrap_or("")) {
                    localapi::TaildropReloadResult::Reloaded => Ok(()),
                    localapi::TaildropReloadResult::Unsupported => {
                        let current_dir = self.daemon_taildrop_dir(pid);
                        let normalized_current = current_dir
                            .as_deref()
                            .map(|dir| dir.strip_suffix(b"/").unwrap_or(dir));
                        if target.map(str::as_bytes) != normalized_current {
                            self.stop_daemon()
                                .and_then(|()| self.start_daemon().map(|_| ()))
                        } else {
                            Ok(())
                        }
                    }
                    localapi::TaildropReloadResult::Rejected(message) => {
                        Err(format!("Taildrop live reload failed: {message}").into())
                    }
                }
            }
            "APP_SPLIT_MODE" | "APP_SPLIT_PACKAGES" if self.read_daemon_pid().is_some() => {
                self.reconcile_split_tunnel(Some(&config))
            }
            _ => Ok(()),
        };
        if let Err(error) = applied {
            config.set(key, &previous_value.expect("validated config key"))?;
            if let Err(restore) = config.write(&path) {
                return Err(
                    format!("{error}; failed to restore previous config: {restore}").into(),
                );
            }
            return Err(error);
        }
        Ok(())
    }

    fn receive(&self, destination: &Path) -> Result<u8> {
        create_taildrop_dir(destination)?;
        let mut cmd = command(self.module.join("bin/tailscale"));
        cmd.arg(self.socket_arg())
            .args(["file", "get", "--conflict=rename"])
            .arg(destination);
        let status = command_status(&mut cmd);
        Ok(match status {
            Ok(status) => shell_status(status),
            Err(error) => {
                eprintln!("Cannot run tailscale: {error}");
                if error.kind() == io::ErrorKind::NotFound {
                    127
                } else {
                    126
                }
            }
        })
    }
}

fn command(program: impl AsRef<OsStr>) -> Command {
    let mut cmd = Command::new(program);
    cmd.env("LC_ALL", "C");
    cmd
}

// Retry transient ETXTBSY when a concurrent fork briefly holds an inherited write fd before exec.
fn retry_etxtbsy<T>(mut op: impl FnMut() -> io::Result<T>) -> io::Result<T> {
    for attempt in 0..10 {
        match op() {
            Err(error) if error.raw_os_error() == Some(libc::ETXTBSY) && attempt < 9 => {
                thread::sleep(Duration::from_millis(5 * (attempt + 1)));
            }
            result => return result,
        }
    }
    unreachable!()
}

fn spawn_command(cmd: &mut Command) -> io::Result<Child> {
    retry_etxtbsy(|| cmd.spawn())
}

fn command_output(cmd: &mut Command) -> io::Result<Output> {
    retry_etxtbsy(|| cmd.output())
}

fn command_status(cmd: &mut Command) -> io::Result<ExitStatus> {
    retry_etxtbsy(|| cmd.status())
}

fn shell_status(status: ExitStatus) -> u8 {
    status
        .code()
        .unwrap_or_else(|| 128 + status.signal().unwrap_or_default()) as u8
}

fn create_taildrop_dir(path: impl AsRef<Path>) -> Result<()> {
    fs::create_dir_all(path)
        .map_err(|error| format!("Cannot create Taildrop directory: {error}").into())
}

fn path_arg(key: &str, path: &Path) -> OsString {
    let mut arg = OsString::from(key);
    arg.push(path);
    arg
}

fn decimal(value: &str) -> Option<&str> {
    if value.is_empty() || !value.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let normalized = value.trim_start_matches('0');
    Some(if normalized.is_empty() {
        "0"
    } else {
        normalized
    })
}

fn atomic_write(path: &Path, content: &[u8], mode: u32) -> io::Result<()> {
    use std::os::unix::fs::PermissionsExt;
    static NEXT: AtomicUsize = AtomicUsize::new(0);
    let mut temp = path.to_path_buf();
    let mut file = loop {
        let mut name = OsString::from(".");
        name.push(path.file_name().ok_or(io::ErrorKind::InvalidInput)?);
        name.push(format!(
            ".{}.{}",
            std::process::id(),
            NEXT.fetch_add(1, Ordering::Relaxed)
        ));
        temp.set_file_name(name);
        match OpenOptions::new()
            .write(true)
            .create_new(true)
            .mode(0o600)
            .open(&temp)
        {
            Ok(file) => break file,
            Err(error) if error.kind() == io::ErrorKind::AlreadyExists => continue,
            Err(error) => return Err(error),
        }
    };
    let result = (|| {
        file.write_all(content)?;
        file.set_permissions(fs::Permissions::from_mode(mode))?;
        drop(file);
        fs::rename(&temp, path)
    })();
    if result.is_err() {
        let _ = fs::remove_file(temp);
    }
    result
}

fn remove_file(path: &Path) -> io::Result<()> {
    match fs::remove_file(path) {
        Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(()),
        result => result,
    }
}

fn log_count(value: &str) -> Result<usize> {
    let value = decimal(value).ok_or(USAGE)?;
    value
        .parse::<usize>()
        .ok()
        .filter(|n| *n <= 2000)
        .ok_or_else(|| "Log line count must be 0–2000".into())
}

fn logs(path: &Path, mut lines: usize, out: &mut impl Write) -> io::Result<()> {
    let mut file = match File::open(path) {
        Err(error) if error.kind() == io::ErrorKind::NotFound => return Ok(()),
        result => result?,
    };
    if lines == 0 {
        return Ok(());
    }
    let end = file.seek(SeekFrom::End(0))?;
    let mut offset = end;
    let mut buffer = [0; 8192];
    'scan: while offset > 0 {
        let size = offset.min(buffer.len() as u64) as usize;
        offset -= size as u64;
        file.seek(SeekFrom::Start(offset))?;
        file.read_exact(&mut buffer[..size])?;
        for i in (0..size).rev() {
            let after = offset + i as u64 + 1;
            if buffer[i] == b'\n' && after != end {
                lines -= 1;
                if lines == 0 {
                    offset = after;
                    break 'scan;
                }
            }
        }
    }
    file.seek(SeekFrom::Start(offset))?;
    io::copy(&mut file.take(end - offset), out)?;
    Ok(())
}

fn run(rt: &Runtime, args: &[&str], out: &mut impl Write) -> Result<u8> {
    match args {
        ["start"] => {
            rt.with_control_lock(|| rt.start_daemon())?;
        }
        ["stop"] => rt.with_control_lock(|| rt.stop_daemon())?,
        ["restart"] => rt.with_control_lock(|| {
            rt.stop_daemon()?;
            rt.start_daemon()?;
            Ok(())
        })?,
        ["status", "--json"] => writeln!(out, "{}", rt.status_json()?)?,
        ["doctor", "--json"] => writeln!(out, "{}", rt.doctor_json())?,
        ["config", "get"] => write!(out, "{}", rt.config()?.text())?,
        ["config", "get", key] => {
            let config = rt.config()?;
            let value = config
                .get(key)
                .ok_or_else(|| format!("Unknown config key: {key}"))?;
            writeln!(out, "{value}")?;
        }
        ["config", "set", key, value] => rt.with_control_lock(|| rt.config_set(key, value))?,
        ["logs", source @ ("daemon" | "service")]
        | ["logs", source @ ("daemon" | "service"), "--lines", _] => {
            let file = if *source == "daemon" {
                "tailscaled.log"
            } else {
                "service.log"
            };
            let lines = args.get(3).map_or(Ok(200), |value| log_count(value))?;
            logs(&rt.run.join(file), lines, out)?;
        }
        ["taildrop", "receive"] | ["taildrop", "receive", "--once"] => {
            return rt.receive(Path::new(&rt.config()?["TAILDROP_DIR"]));
        }
        ["split-tunnel", "sync"] => rt.with_control_lock(|| {
            if rt.read_daemon_pid().is_none() {
                return rt.reconcile_split_tunnel(None);
            }
            let config = rt.config()?;
            rt.reconcile_split_tunnel(Some(&config))
        })?,
        ["supervise"] => supervise::run(rt)?,
        _ => return Err(USAGE.into()),
    }
    Ok(0)
}

fn main() -> ExitCode {
    sys::private_umask();
    let mut args = [const { String::new() }; 4];
    let count = env::args_os().skip(1).try_fold(0, |count, arg| {
        *args.get_mut(count)? = arg.into_string().ok()?;
        Some(count + 1)
    });
    let Some(count) = count else {
        eprintln!("{USAGE}");
        return ExitCode::FAILURE;
    };
    let args = args.each_ref().map(String::as_str);
    match run(&Runtime::from_env(), &args[..count], &mut io::stdout()) {
        Ok(code) => ExitCode::from(code),
        Err(error) => {
            eprintln!("{error}");
            ExitCode::FAILURE
        }
    }
}
