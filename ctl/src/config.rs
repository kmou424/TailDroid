use std::{borrow::Cow, collections::HashSet, fs, io, net::SocketAddr, path::Path};

use crate::{Result, atomic_write, decimal, split_tunnel::parse_user_id};

const DEFAULTS: [(&str, &str); 14] = [
    ("AUTO_START", "true"),
    ("TUN_MODE", "kernel"),
    ("DNS_MODE", "kernel"),
    ("TUN_NAME", "tailscale0"),
    ("PORT", "41641"),
    ("PROXY_LISTEN", ""),
    ("DNS_LISTEN", ""),
    ("TAILDROP_DIR", "/sdcard/Download/Taildrop"),
    ("TAILDROP_AUTO_RECEIVE", "true"),
    ("VERBOSE", "0"),
    ("EXTRA_DAEMON_FLAGS", ""),
    ("WAKE_MODE", "off"),
    ("APP_SPLIT_MODE", "off"),
    ("APP_SPLIT_PACKAGES", ""),
];

pub(crate) struct Config([String; DEFAULTS.len()]);

impl Default for Config {
    fn default() -> Self {
        Self(DEFAULTS.map(|(_, value)| value.to_owned()))
    }
}

impl Config {
    pub(crate) fn load(path: &Path) -> Result<Self> {
        let mut config = Self::default();
        let text = match fs::metadata(path) {
            Ok(meta) if meta.is_file() => fs::read_to_string(path),
            Err(error) if error.kind() == io::ErrorKind::NotFound => return Ok(config),
            _ => return Err("Cannot read runtime.conf".into()),
        }
        .map_err(|error| format!("Cannot read runtime.conf: {error}"))?;
        let mut seen = [false; DEFAULTS.len()];
        for line in text.split('\n') {
            if line.is_empty() || line.starts_with('#') {
                continue;
            }
            let (key, value) = line
                .split_once('=')
                .ok_or("Expected KEY=VALUE in runtime.conf")?;
            let index = Self::index(key)
                .ok_or_else(|| format!("Invalid key or value in runtime.conf: {key}"))?;
            if seen[index] {
                return Err(format!("Duplicate key in runtime.conf: {key}").into());
            }
            config.0[index] = validate(key, value)
                .ok_or_else(|| format!("Invalid key or value in runtime.conf: {key}"))?
                .into_owned();
            seen[index] = true;
        }
        validate_listeners(&config["PROXY_LISTEN"], &config["DNS_LISTEN"])?;
        Ok(config)
    }

    fn index(key: &str) -> Option<usize> {
        DEFAULTS.iter().position(|(name, _)| *name == key)
    }

    pub(crate) fn set(&mut self, key: &str, value: &str) -> Result<()> {
        if let Some((index, value)) = Self::index(key).zip(validate(key, value)) {
            match key {
                "PROXY_LISTEN" => validate_listeners(&value, &self["DNS_LISTEN"])?,
                "DNS_LISTEN" => validate_listeners(&self["PROXY_LISTEN"], &value)?,
                _ => {}
            }
            self.0[index] = value.into_owned();
            Ok(())
        } else {
            Err(format!("Unknown config key or invalid value: {key}").into())
        }
    }

    pub(crate) fn get(&self, key: &str) -> Option<&str> {
        Self::index(key).map(|i| self.0[i].as_str())
    }

    pub(crate) fn iter(&self) -> impl Iterator<Item = (&'static str, &str)> {
        DEFAULTS
            .iter()
            .zip(&self.0)
            .map(|((key, _), value)| (*key, value.as_str()))
    }

    pub(crate) fn text(&self) -> String {
        use std::fmt::Write;
        let mut text = String::new();
        for (key, value) in self.iter() {
            let _ = writeln!(text, "{key}={value}");
        }
        text
    }

    pub(crate) fn write(&self, path: &Path) -> Result<()> {
        atomic_write(path, self.text().as_bytes(), 0o600)
            .map_err(|error| format!("Cannot write runtime.conf: {error}").into())
    }

    pub(crate) fn tun(&self) -> &str {
        if self["TUN_MODE"] == *"userspace" {
            "userspace-networking"
        } else {
            &self["TUN_NAME"]
        }
    }

    pub(crate) fn effective_dns_mode(&self) -> &str {
        if self["TUN_MODE"] == *"userspace" {
            "userspace"
        } else {
            &self["DNS_MODE"]
        }
    }

    pub(crate) fn direct_taildrop(&self) -> Option<&str> {
        (&self["TAILDROP_AUTO_RECEIVE"] == "true").then(|| &self["TAILDROP_DIR"])
    }
}

impl std::ops::Index<&str> for Config {
    type Output = str;

    fn index(&self, key: &str) -> &Self::Output {
        self.get(key).expect("known runtime config key")
    }
}

fn validate_listeners(proxy: &str, dns: &str) -> Result<()> {
    if !proxy.is_empty()
        && !dns.is_empty()
        && let (Ok(proxy), Ok(dns)) = (proxy.parse::<SocketAddr>(), dns.parse::<SocketAddr>())
        && (proxy.ip(), proxy.port()) == (dns.ip(), dns.port())
    {
        return Err("PROXY_LISTEN and DNS_LISTEN cannot use the same address".into());
    }
    Ok(())
}

fn allowed(value: &str, symbols: &[u8]) -> bool {
    value
        .bytes()
        .all(|b| b.is_ascii_alphanumeric() || symbols.contains(&b))
}

pub(crate) fn parse_split_packages(value: &str) -> Option<Vec<(u32, &str)>> {
    if value.is_empty() {
        return Some(Vec::new());
    }
    if value.len() > 8192 {
        return None;
    }
    let mut seen = HashSet::new();
    let mut packages = Vec::new();
    for entry in value.split(',') {
        let (user, package) = match entry.split_once(':') {
            Some((user, package)) => (parse_user_id(user)?, package),
            None => (0, entry),
        };
        if !package
            .as_bytes()
            .first()
            .is_some_and(u8::is_ascii_alphabetic)
            || !package.contains('.')
            || !package
                .split('.')
                .all(|part| !part.is_empty() && allowed(part, b"_"))
        {
            return None;
        }
        if seen.insert((user, package)) {
            packages.push((user, package));
        }
    }
    Some(packages)
}

fn validate<'a>(key: &str, value: &'a str) -> Option<Cow<'a, str>> {
    let valid = match key {
        "AUTO_START" | "TAILDROP_AUTO_RECEIVE" => matches!(value, "true" | "false"),
        "TUN_MODE" | "DNS_MODE" => matches!(value, "kernel" | "userspace"),
        "TUN_NAME" => (1..=15).contains(&value.len()) && allowed(value, b"_-"),
        "PORT" => {
            let value = decimal(value)?;
            value.parse::<u16>().ok()?;
            return Some(value.into());
        }
        "PROXY_LISTEN" | "DNS_LISTEN" => {
            value.is_empty()
                || value
                    .parse::<SocketAddr>()
                    .is_ok_and(|addr| addr.ip().is_loopback() && addr.port() != 0)
        }
        "TAILDROP_DIR" => {
            allowed(value, b"_./+=,@%' -")
                && ["/sdcard/", "/storage/emulated/0/"].iter().any(|prefix| {
                    value
                        .strip_prefix(prefix)
                        .is_some_and(|rest| !rest.is_empty())
                })
                && value[1..]
                    .strip_suffix('/')
                    .unwrap_or(&value[1..])
                    .split('/')
                    .all(|part| !matches!(part, "" | "." | ".."))
        }
        "VERBOSE" => matches!(value, "0" | "1" | "2"),
        "EXTRA_DAEMON_FLAGS" => {
            allowed(value, b"_./:=,+@%' -")
                && value.split_ascii_whitespace().all(|flag| {
                    !matches!(
                        flag.split('=').next().unwrap_or_default(),
                        "--" | "-"
                            | "--socket"
                            | "-socket"
                            | "--state"
                            | "-state"
                            | "--statedir"
                            | "-statedir"
                            | "--tun"
                            | "-tun"
                            | "--port"
                            | "-port"
                            | "--verbose"
                            | "-verbose"
                    )
                })
        }
        "WAKE_MODE" => value == "off",
        "APP_SPLIT_MODE" => matches!(value, "off" | "exclude" | "include"),
        "APP_SPLIT_PACKAGES" => {
            use std::fmt::Write as _;
            let mut normalized = String::new();
            for (user, package) in parse_split_packages(value)? {
                if !normalized.is_empty() {
                    normalized.push(',');
                }
                if user != 0 {
                    let _ = write!(normalized, "{user}:");
                }
                normalized.push_str(package);
            }
            return Some(normalized.into());
        }
        _ => false,
    };
    valid.then_some(value.into())
}
