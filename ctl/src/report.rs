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

use crate::{Result, Runtime, atomic_write, command, decimal, json, localapi, split_tunnel, sys};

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
        let socket = self.socket();
        let ready = socket_ready(&socket);
        let probe = if pid.is_some() && ready {
            localapi::get_runtime(&socket)
        } else {
            localapi::RuntimeProbe::Unavailable
        };
        let (live_hot_reload, receiving) = match probe {
            localapi::RuntimeProbe::Supported(api) => (true, api.direct_file_mode_active),
            localapi::RuntimeProbe::Unsupported => (
                false,
                pid.and_then(|pid| self.daemon_taildrop_dir(pid)).is_some(),
            ),
            localapi::RuntimeProbe::Unavailable => {
                (false, pid.is_some() && config.direct_taildrop().is_some())
            }
        };
        let split_active = pid.is_some()
            && config.tun() != "userspace-networking"
            && &config["APP_SPLIT_MODE"] != "off"
            && self.split_tunnel_active();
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
            r#","moduleVersionCode":{version_code},"daemonRunning":{},"daemonPid":{},"daemonWanted":"{wanted}","socketReady":{ready},"taildropAutoReceiveRunning":{receiving},"tailscaleVersion":"#,
            pid.is_some(),
            pid.map_or_else(|| "null".into(), |pid| pid.to_string()),
        );
        json::string(&mut out, &self.tailscale_version());
        out.push_str(r#","wakeMode":"#);
        json::string(&mut out, &config["WAKE_MODE"]);
        let _ = write!(
            out,
            r#","splitTunnelActive":{split_active},"capabilities":"#
        );
        self.write_capabilities(&mut out, live_hot_reload);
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

    fn write_capabilities(&self, out: &mut String, live_hot_reload: bool) {
        let skip_dumpsys = env::var_os("TAILDROID_SKIP_DUMPSYS").is_some_and(|s| s == "1");
        let cached = self.boot_capabilities(skip_dumpsys);
        let tun = kernel_tun();
        let wireguard = Path::new("/sys/module/wireguard").is_dir() || cached.wireguard_config;
        let ipv6 =
            fs::read_to_string(self.proc.join("net/if_inet6")).is_ok_and(|text| ipv6_global(&text));
        let _ = write!(
            out,
            r#"{{"kernelTun":{tun},"kernelWireGuard":{wireguard},"uidSplitTunnel":{},"liveHotReload":{live_hot_reload},"ipv6Global":{ipv6},"socketKeepaliveOffload":"#,
            cached.uid_split_tunnel,
        );
        if !skip_dumpsys && let KeepaliveCache::Slots(cellular, wifi) = cached.keepalives {
            let _ = write!(out, r#"{{"wifiSlots":{wifi},"cellularSlots":{cellular}}}"#);
        } else {
            out.push_str("null");
        }
        out.push('}');
    }

    fn boot_capabilities(&self, skip_dumpsys: bool) -> BootCapabilities {
        let boot =
            fs::read_to_string(self.proc.join("sys/kernel/random/boot_id")).unwrap_or_default();
        let boot = match boot.trim() {
            "" => "host",
            id => id,
        };
        let path = self.run.join("capabilities.cache");
        let load = || {
            let text = fs::read_to_string(&path).ok()?;
            let (header, values) = text.split_once('\n')?;
            (header == boot).then_some(())?;
            BootCapabilities::decode(values)
        };
        let ready =
            |cache: &BootCapabilities| skip_dumpsys || cache.keepalives != KeepaliveCache::Unknown;
        if let Some(cache) = load().filter(ready) {
            return cache;
        }
        let lock = self.lock("capabilities.lock", false);
        let mut cache = match load() {
            Some(cache) if ready(&cache) => return cache,
            Some(cache) => cache,
            None => BootCapabilities {
                wireguard_config: wireguard_config(&self.proc.join("config.gz")),
                uid_split_tunnel: self.uid_rule_supported(),
                keepalives: KeepaliveCache::Unknown,
            },
        };
        if let Ok(_lock) = lock {
            if !skip_dumpsys {
                cache.keepalives = probe_keepalives();
            }
            let _ = atomic_write(&path, cache.encode(boot).as_bytes(), 0o600);
        }
        cache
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
        if kernel_tun() {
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
            .filter(|name| split_tunnel::find_on_path(name).is_none())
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
        let (status, detail) = if self.boot_capabilities(true).uid_split_tunnel {
            ("pass", "IPv4 and IPv6 uidrange policy rules supported")
        } else {
            (
                "warn",
                "Kernel or ip tool lacks IPv4/IPv6 uidrange policy rule support",
            )
        };
        check("split_tunnel", "Split tunneling", status, detail);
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

struct BootCapabilities {
    wireguard_config: bool,
    uid_split_tunnel: bool,
    keepalives: KeepaliveCache,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum KeepaliveCache {
    Unknown,
    ConfirmedNone,
    Slots(u32, u32),
}

impl BootCapabilities {
    fn decode(values: &str) -> Option<Self> {
        let mut lines = values.lines();
        let wireguard_config = lines.next()?.parse().ok()?;
        let uid_split_tunnel = lines.next()?.parse().ok()?;
        let keepalives = match lines.next()? {
            "unknown" => KeepaliveCache::Unknown,
            "none" => KeepaliveCache::ConfirmedNone,
            counts => {
                let (cellular, wifi) = counts.split_once(',')?;
                KeepaliveCache::Slots(cellular.parse().ok()?, wifi.parse().ok()?)
            }
        };
        lines.next().is_none().then_some(Self {
            wireguard_config,
            uid_split_tunnel,
            keepalives,
        })
    }

    fn encode(&self, boot: &str) -> String {
        let slots = match self.keepalives {
            KeepaliveCache::Unknown => "unknown".into(),
            KeepaliveCache::ConfirmedNone => "none".into(),
            KeepaliveCache::Slots(cellular, wifi) => format!("{cellular},{wifi}"),
        };
        format!(
            "{boot}\n{}\n{}\n{slots}\n",
            self.wireguard_config, self.uid_split_tunnel
        )
    }
}

fn kernel_tun() -> bool {
    fs::metadata("/dev/net/tun").is_ok_and(|m| m.file_type().is_char_device())
}

fn ipv6_global(text: &str) -> bool {
    const IFA_F_TENTATIVE: u8 = 0x40;
    const IFA_F_DADFAILED: u8 = 0x08;

    text.lines().any(|line| {
        let mut fields = line.split_ascii_whitespace();
        let address = fields.next().unwrap_or_default();
        address.len() == 32
            && address.bytes().all(|byte| byte.is_ascii_hexdigit())
            && u8::from_str_radix(&address[..2], 16).is_ok_and(|byte| (0x20..=0x3f).contains(&byte))
            && fields.nth(2) == Some("00")
            && fields
                .next()
                .and_then(|flags| u8::from_str_radix(flags, 16).ok())
                .is_some_and(|flags| flags & (IFA_F_TENTATIVE | IFA_F_DADFAILED) == 0)
            && fields
                .next()
                .is_some_and(|interface| interface != "lo" && !interface.starts_with("tailscale"))
    })
}

fn probe_keepalives() -> KeepaliveCache {
    let path = Path::new("/system/bin/dumpsys");
    if matches!(path.try_exists(), Ok(false)) {
        return KeepaliveCache::ConfirmedNone;
    }
    match command(path)
        .args(["-t", "3", "connectivity", "--short"])
        .stdin(Stdio::null())
        .output()
    {
        Ok(output) if output.status.success() => parse_keepalives(
            &String::from_utf8_lossy(&output.stdout),
            &String::from_utf8_lossy(&output.stderr),
        ),
        _ => KeepaliveCache::Unknown,
    }
}

fn parse_keepalives(stdout: &str, stderr: &str) -> KeepaliveCache {
    if stdout.trim().is_empty()
        || stdout.contains("[writeDump]")
        || stderr.contains("[writeDump]")
        || stdout.contains("Can't find service:")
        || stderr.contains("Can't find service:")
    {
        return KeepaliveCache::Unknown;
    }
    stdout
        .lines()
        .find_map(|line| {
            let counts = line.trim().strip_prefix("Supported Socket keepalives:")?;
            let mut counts = counts
                .trim()
                .strip_prefix('[')?
                .strip_suffix(']')?
                .split(',');
            let cellular = counts.next()?.trim().parse().ok()?;
            let wifi = counts.next()?.trim().parse().ok()?;
            (cellular != 0 || wifi != 0).then_some(KeepaliveCache::Slots(cellular, wifi))
        })
        .unwrap_or(KeepaliveCache::ConfirmedNone)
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

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_keepalive_slots_in_android_transport_order() {
        assert_eq!(
            parse_keepalives("other\n  Supported Socket keepalives: [1, 3, 0]", ""),
            KeepaliveCache::Slots(1, 3)
        );
        assert_eq!(
            parse_keepalives("Supported Socket keepalives: [0, 0, 2]", ""),
            KeepaliveCache::ConfirmedNone
        );
        assert_eq!(
            parse_keepalives("Supported Socket keepalives: [2]", ""),
            KeepaliveCache::ConfirmedNone
        );
        assert_eq!(
            parse_keepalives("Active default network: 100\n[writeDump] poll TIMEOUT", ""),
            KeepaliveCache::Unknown
        );
        assert_eq!(
            parse_keepalives("Active default network: 100", "[writeDump] poll TIMEOUT"),
            KeepaliveCache::Unknown
        );
        assert_eq!(
            parse_keepalives("Can't find service: connectivity", ""),
            KeepaliveCache::Unknown
        );
        assert_eq!(parse_keepalives("", ""), KeepaliveCache::Unknown);
    }

    #[test]
    fn excludes_loopback_tailnet_non_global_and_non_internet_addresses() {
        let excluded = "\
20010db8000000000000000000000001 01 40 00 80 lo
30010db8000000000000000000000001 02 40 00 80 tailscaleX
20010db8000000000000000000000001 03 40 20 80 wlan0
fc000000000000000000000000000001 03 40 00 80 wlan0
fe800000000000000000000000000001 03 40 20 80 wlan0
40000000000000000000000000000001 03 40 00 80 wlan0";
        assert!(!ipv6_global(excluded));
        assert!(ipv6_global(&format!(
            "{excluded}\n3fff0000000000000000000000000001 04 40 00 80 rmnet0"
        )));
    }

    #[test]
    fn excludes_tentative_and_dad_failed_ipv6_addresses() {
        for (flags, global) in [("40", false), ("08", false), ("c8", false), ("80", true)] {
            assert_eq!(
                ipv6_global(&format!(
                    "20010db8000000000000000000000001 03 40 00 {flags} wlan0"
                )),
                global,
                "flags {flags}"
            );
        }
    }
}
