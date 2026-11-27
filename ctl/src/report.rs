use std::{
    env,
    fmt::Write as _,
    fs::{self, File, Metadata},
    io::{BufRead, BufReader},
    os::unix::fs::{FileTypeExt, MetadataExt},
    path::Path,
    process::Stdio,
};

use flate2::read::GzDecoder;

use crate::{Result, Runtime, atomic_write, command, decimal, json, sys};

impl Runtime {
    pub(crate) fn status_json(&self) -> Result<String> {
        let config = self.config()?;
        let prop = fs::read(self.prop()).unwrap_or_default();
        let prop = String::from_utf8_lossy(&prop);
        let (mut version, mut version_code) = ("", "0");
        for line in prop.split('\n') {
            if let Some(value) = line.strip_prefix("version=") {
                version = value;
            } else if let Some(value) = line.strip_prefix("versionCode=").and_then(decimal) {
                version_code = value;
            }
        }
        let pid = self.read_daemon_pid();
        let receiving = pid.and_then(|pid| self.daemon_taildrop_dir(pid)).is_some();
        let wanted = fs::read_to_string(self.run.join("daemon.wanted")).unwrap_or_default();
        let wanted = wanted
            .split_once('\n')
            .map(|(value, _)| value)
            .filter(|value| matches!(*value, "running" | "wake-standby"))
            .unwrap_or("stopped");
        let mut out = String::from(r#"{"moduleVersion":"#);
        json::string(&mut out, version);
        let _ = write!(
            out,
            r#","moduleVersionCode":{version_code},"daemonRunning":{},"daemonPid":{},"daemonWanted":"{wanted}","socketReady":{},"taildropAutoReceiveRunning":{receiving},"tailscaleVersion":"#,
            pid.is_some(),
            pid.map_or_else(|| "null".into(), |pid| pid.to_string()),
            socket_ready(&self.socket()),
        );
        json::string(&mut out, &self.tailscale_version());
        out.push_str(r#","wakeMode":"#);
        json::string(&mut out, &config["WAKE_MODE"]);
        out.push_str(r#","config":{"#);
        for (i, (key, value)) in config.iter().enumerate() {
            if i > 0 {
                out.push(',');
            }
            json::string(&mut out, key);
            out.push(':');
            json::string(&mut out, value);
        }
        out.push_str("}}");
        Ok(out)
    }

    pub(crate) fn tailscale_version(&self) -> String {
        fn stamp(meta: &Metadata) -> String {
            format!(
                "{} {} {} {} {} {} {}",
                meta.dev(),
                meta.ino(),
                meta.ctime(),
                meta.ctime_nsec(),
                meta.mtime(),
                meta.mtime_nsec(),
                meta.size(),
            )
        }

        let binary = self.daemon_bin();
        if !sys::executable(&binary) {
            return String::new();
        }
        let Ok(meta) = fs::metadata(&binary) else {
            return String::new();
        };
        let key = stamp(&meta);
        let cache = self.run.join("tailscaled.version.cache");
        if let Ok(cached) = fs::read_to_string(&cache)
            && let Some((header, version)) = cached.split_once('\n')
            && header == key
            && !version.contains('\n')
            && fs::metadata(&binary).is_ok_and(|now| stamp(&now) == key)
        {
            return version.to_owned();
        }
        let Ok(output) = command(&binary)
            .arg("--version")
            .stderr(Stdio::null())
            .output()
        else {
            return String::new();
        };
        let first = output
            .stdout
            .split(|b| *b == b'\n')
            .next()
            .unwrap_or_default();
        let version = String::from_utf8_lossy(first);
        if output.status.success()
            && fs::metadata(&binary).is_ok_and(|now| stamp(&now) == key)
            && fs::create_dir_all(&self.run).is_ok()
        {
            let _ = atomic_write(&cache, format!("{key}\n{version}").as_bytes(), 0o600);
        }
        version.into_owned()
    }

    pub(crate) fn doctor_json(&self) -> String {
        let mut out = String::from(r#"{"checks":["#);
        let mut check = |id: &str, title: &str, status: &str, detail: &str| {
            if !out.ends_with('[') {
                out.push(',');
            }
            out.push_str(r#"{"id":"#);
            json::string(&mut out, id);
            out.push_str(r#","title":"#);
            json::string(&mut out, title);
            out.push_str(r#","status":"#);
            json::string(&mut out, status);
            out.push_str(r#","detail":"#);
            json::string(&mut out, detail);
            out.push('}');
        };

        let (status, detail) = if sys::is_root() {
            let manager = [
                ("/data/adb/magisk", "Magisk"),
                ("/data/adb/ksu", "KernelSU"),
                ("/data/adb/ap", "APatch"),
            ]
            .into_iter()
            .find(|(path, _)| Path::new(path).is_dir());
            (
                "pass",
                manager.map_or("root access available", |(_, name)| name),
            )
        } else {
            ("fail", "Run diagnostics as root")
        };
        check("root", "Root access", status, detail);
        let prop = self.prop();
        if fs::read(&prop).is_ok_and(|text| {
            text.split(|b| *b == b'\n')
                .any(|line| line == b"id=taildroid")
        }) {
            check(
                "module",
                "Root module",
                "pass",
                &self.module.to_string_lossy(),
            );
        } else {
            check(
                "module",
                "Root module",
                "fail",
                &format!("Missing TailDroid metadata: {}", prop.display()),
            );
        }
        let binary = self.daemon_bin();
        if sys::executable(&binary) && sys::executable(&self.module.join("bin/tailscale")) {
            check(
                "binary",
                "Tailscale binary",
                "pass",
                &binary.to_string_lossy(),
            );
        } else {
            check(
                "binary",
                "Tailscale binary",
                "fail",
                &format!(
                    "Missing executable or CLI link: {}",
                    self.module.join("bin").display()
                ),
            );
        }
        if fs::metadata("/dev/net/tun").is_ok_and(|m| m.file_type().is_char_device()) {
            check("tun", "Kernel TUN", "pass", "/dev/net/tun");
        } else {
            check(
                "tun",
                "Kernel TUN",
                "warn",
                "/dev/net/tun unavailable; userspace mode is available",
            );
        }
        let missing: Vec<_> = ["ip", "iptables", "ip6tables"]
            .into_iter()
            .filter(|name| !on_path(name))
            .collect();
        if missing.is_empty() {
            check(
                "iptables",
                "Routing tools",
                "pass",
                "ip, iptables and ip6tables available",
            );
        } else {
            check(
                "iptables",
                "Routing tools",
                "warn",
                &format!("Missing: {}", missing.join(" ")),
            );
        }
        let socket = self.socket();
        if socket_ready(&socket) {
            check(
                "socket",
                "LocalAPI socket",
                "pass",
                &socket.to_string_lossy(),
            );
        } else {
            check(
                "socket",
                "LocalAPI socket",
                "warn",
                &format!("Socket unavailable: {}", socket.display()),
            );
        }
        if Path::new("/sys/module/wireguard").is_dir()
            || wireguard_config(&self.proc.join("config.gz"))
        {
            check(
                "wireguard",
                "Kernel WireGuard",
                "pass",
                "Kernel WireGuard support detected",
            );
        } else {
            check(
                "wireguard",
                "Kernel WireGuard",
                "warn",
                "Kernel WireGuard support could not be confirmed",
            );
        }
        out.push_str("]}");
        out
    }
}

fn on_path(name: &str) -> bool {
    env::var_os("PATH").is_some_and(|path| {
        env::split_paths(&path).any(|dir| {
            let path = dir.join(name);
            path.is_file() && sys::executable(&path)
        })
    })
}

pub(crate) fn socket_ready(socket: &Path) -> bool {
    fs::metadata(socket).is_ok_and(|m| m.file_type().is_socket())
}

pub(crate) fn wireguard_config(path: &Path) -> bool {
    let Ok(file) = File::open(path) else {
        return false;
    };
    let mut config = BufReader::new(GzDecoder::new(file));
    let mut line = Vec::new();
    while config.read_until(b'\n', &mut line).is_ok_and(|n| n > 0) {
        let line_text = line.strip_suffix(b"\n").unwrap_or(&line);
        if matches!(line_text, b"CONFIG_WIREGUARD=y" | b"CONFIG_WIREGUARD=m") {
            return true;
        }
        line.clear();
    }
    false
}
