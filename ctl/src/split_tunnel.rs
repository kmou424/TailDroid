use std::{
    collections::HashSet,
    env, fs,
    path::{Path, PathBuf},
    process::{Output, Stdio},
};

use crate::{Result, Runtime, atomic_write, command, decimal, remove_file, sys};

const MAX_ANDROID_UID: u32 = 999_999_999;
const SPLIT_RULE_PRIORITY: u32 = 18000;

pub(crate) fn find_on_path(name: &str) -> Option<PathBuf> {
    env::split_paths(&env::var_os("PATH")?).find_map(|dir| {
        let path = dir.join(name);
        (path.is_file() && sys::executable(&path)).then_some(path)
    })
}

fn resolve_uids(packages: &str, list: &[u8]) -> Vec<u32> {
    let wanted: HashSet<_> = packages.split(',').map(str::as_bytes).collect();
    list.split(|&b| b == b'\n')
        .filter_map(|line| {
            let mut fields = line
                .split(|b| b.is_ascii_whitespace())
                .filter(|s| !s.is_empty());
            wanted.contains(fields.next()?).then_some(())?;
            let uid = decimal(std::str::from_utf8(fields.next()?).ok()?)?
                .parse()
                .ok()?;
            (uid <= MAX_ANDROID_UID).then_some(uid)
        })
        .collect()
}

fn bypass_uid_ranges(mode: &str, uids: &[u32]) -> Vec<(u32, u32)> {
    if !matches!(mode, "exclude" | "include") {
        return Vec::new();
    }
    let mut uids = uids.to_vec();
    uids.retain(|&uid| uid <= MAX_ANDROID_UID);
    uids.sort_unstable();
    uids.dedup();

    let mut ranges = Vec::new();
    if mode == "exclude" {
        for uid in uids {
            match ranges.last_mut() {
                Some((_, end)) if *end + 1 == uid => *end = uid,
                _ => ranges.push((uid, uid)),
            }
        }
    } else {
        let mut next = 0;
        for uid in uids {
            if next < uid {
                ranges.push((next, uid - 1));
            }
            next = uid + 1;
        }
        if next <= MAX_ANDROID_UID {
            ranges.push((next, MAX_ANDROID_UID));
        }
    }
    ranges
}

impl Runtime {
    fn ip_bin(&self) -> Option<PathBuf> {
        if let Some(path) = &self.ip_override {
            let path = PathBuf::from(path);
            return (path.is_file() && sys::executable(&path)).then_some(path);
        }
        find_on_path("ip")
    }

    pub(crate) fn uid_rule_supported(&self) -> bool {
        self.ip_bin().is_some_and(|ip| {
            command(ip)
                .args(["-4", "rule", "show", "uidrange", "0-0"])
                .stdin(Stdio::null())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .status()
                .is_ok_and(|status| status.success())
        })
    }

    fn split_tunnel_marker(&self) -> PathBuf {
        self.run.join("split-tunnel.active")
    }

    pub(crate) fn split_tunnel_active(&self) -> bool {
        fs::read(self.split_tunnel_marker()).is_ok_and(|value| value == b"1\n")
    }

    pub(crate) fn reconcile_split_tunnel(&self, mode: &str, packages: &str) -> Result<()> {
        self.apply_split_tunnel(mode, packages)
            .map_err(|error| format!("Cannot sync split tunnel: {error}").into())
    }

    fn apply_split_tunnel(&self, mode: &str, packages: &str) -> Result<()> {
        let marker = self.split_tunnel_marker();
        let uids = if mode == "off" || packages.is_empty() {
            Vec::new()
        } else {
            let path = env::var_os("TAILDROID_PACKAGES_LIST")
                .filter(|path| !path.is_empty())
                .map_or_else(
                    || PathBuf::from("/data/system/packages.list"),
                    PathBuf::from,
                );
            let list = fs::read(&path)
                .map_err(|error| format!("Cannot read {}: {error}", path.display()))?;
            resolve_uids(packages, &list)
        };
        let ranges = bypass_uid_ranges(mode, &uids);
        remove_file(&marker)?;
        let ip = self.ip_bin().ok_or("ip is missing or not executable")?;
        let priority = SPLIT_RULE_PRIORITY.to_string();
        let [ipv4, ipv6] = ["-4", "-6"].map(|family| flush_rules(&ip, family, &priority));
        let [ipv4, ipv6] = [ipv4?, ipv6?];
        if ranges.is_empty() {
            return Ok(());
        }
        let install = (|| {
            for (family, old_rules) in [("-4", ipv4), ("-6", ipv6)] {
                install_rules(&ip, family, &priority, &ranges, &old_rules)?;
            }
            atomic_write(&marker, b"1\n", 0o600)?;
            Ok(())
        })();
        if install.is_err() {
            for family in ["-4", "-6"] {
                if let Err(error) = flush_rules(&ip, family, &priority) {
                    eprintln!("Warning: Cannot clean up split tunnel: {error}");
                }
            }
        }
        install
    }
}

fn ip_rule(ip: &Path, family: &str, args: &[&str]) -> Result<Output> {
    command(ip)
        .args([family, "rule"])
        .args(args)
        .stdin(Stdio::null())
        .output()
        .map_err(|error| format!("ip {family} rule {}: {error}", args.join(" ")).into())
}

fn checked(output: Output, family: &str, args: &[&str]) -> Result<Vec<u8>> {
    if !output.status.success() {
        let error = String::from_utf8_lossy(&output.stderr);
        return Err(format!(
            "ip {family} rule {} failed ({}): {}",
            args.join(" "),
            output.status,
            error.trim()
        )
        .into());
    }
    Ok(output.stdout)
}

fn flush_rules(ip: &Path, family: &str, priority: &str) -> Result<String> {
    let list = ["list"];
    let rules = String::from_utf8(checked(ip_rule(ip, family, &list)?, family, &list)?)?;
    let prefix = format!("{priority}:");
    for line in rules.lines() {
        if line.split_ascii_whitespace().next() == Some(&prefix) {
            let del = ["del", "pref", priority];
            checked(ip_rule(ip, family, &del)?, family, &del)?;
        }
    }
    Ok(rules)
}

fn default_netd_table(rules: &str) -> Option<&str> {
    ["31000:", "22000:"].into_iter().find_map(|priority| {
        rules.lines().find_map(|line| {
            let mut fields = line.split_ascii_whitespace();
            if fields.next()? != priority {
                return None;
            }
            fields.find(|field| *field == "lookup")?;
            fields.next().filter(|table| {
                !matches!(
                    *table,
                    "0" | "52" | "main" | "254" | "default" | "253" | "local" | "255"
                ) && !table.starts_with('-')
            })
        })
    })
}

fn install_rules(
    ip: &Path,
    family: &str,
    priority: &str,
    ranges: &[(u32, u32)],
    rules: &str,
) -> Result<()> {
    for &(start, end) in ranges {
        let range = format!("{start}-{end}");
        let add = ["add", "pref", priority, "uidrange", &range, "goto", "19000"];
        let output = ip_rule(ip, family, &add)?;
        if output.status.success() {
            continue;
        }
        let Some(table) = default_netd_table(rules) else {
            return checked(output, family, &add).map(|_| ());
        };
        let lookup = ["add", "pref", priority, "uidrange", &range, "lookup", table];
        checked(ip_rule(ip, family, &lookup)?, family, &lookup)?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn resolves_selected_packages_with_ascii_fields_and_bounded_uids() {
        assert_eq!(
            resolve_uids(
                "a.first,b.shared,c.multi,d.invalid,e.max,f.missing",
                b"a.first\t0 1\nb.shared 0 unrelated\nc.multi 1010001\nc.multi 11001\n\
                  d.invalid -1\n d.invalid 1000000000\n e.max 999999999 \xff\nz.other 1\n",
            ),
            [0, 0, 1_010_001, 11_001, MAX_ANDROID_UID]
        );
    }

    #[test]
    fn builds_minimal_ranges_including_uid_space_boundaries() {
        let max = MAX_ANDROID_UID;
        let uids = [max, 3, 2, 0, 2, 4, max - 1];
        assert_eq!(bypass_uid_ranges("off", &uids), []);
        assert_eq!(bypass_uid_ranges("exclude", &[]), []);
        assert_eq!(bypass_uid_ranges("include", &[]), [(0, max)]);
        assert_eq!(
            bypass_uid_ranges("exclude", &uids),
            [(0, 0), (2, 4), (max - 1, max)]
        );
        assert_eq!(bypass_uid_ranges("include", &uids), [(1, 1), (5, max - 2)]);
    }
}
