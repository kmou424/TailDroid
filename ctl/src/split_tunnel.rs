use std::{
    collections::HashSet,
    env,
    fmt::Write as _,
    fs, io,
    path::{Path, PathBuf},
    process::{Output, Stdio},
};

use crate::{Config, Result, Runtime, atomic_write, command, decimal, remove_file, sys};

const MAX_USER0_UID: u32 = 99_999;
const SLOTS: std::ops::Range<u32> = 18000..18500;
const ANCHORS: std::ops::RangeInclusive<u32> = 18600..=18999;
const FAMILIES: [&str; 2] = ["-4", "-6"];
// The jump target falls through to netd for traffic without this reserved mark.
const ANCHOR_MARK: &str = "0x06000000/0x1e000000";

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
            (uid <= MAX_USER0_UID).then_some(uid)
        })
        .collect()
}

fn bypass_uid_ranges(mode: &str, uids: &[u32]) -> Vec<(u32, u32)> {
    if !matches!(mode, "exclude" | "include") {
        return Vec::new();
    }
    let mut uids = uids.to_vec();
    uids.retain(|&uid| uid <= MAX_USER0_UID);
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
        if next <= MAX_USER0_UID {
            ranges.push((next, MAX_USER0_UID));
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
            FAMILIES
                .map(|family| {
                    command(&ip)
                        .args([family, "rule", "show", "uidrange", "0-0"])
                        .stdin(Stdio::null())
                        .stdout(Stdio::null())
                        .stderr(Stdio::null())
                        .status()
                        .is_ok_and(|status| status.success())
                })
                .into_iter()
                .all(|supported| supported)
        })
    }

    fn split_tunnel_marker(&self) -> PathBuf {
        self.run.join("split-tunnel.active")
    }

    pub(crate) fn split_tunnel_active(&self) -> bool {
        fs::read(self.split_tunnel_marker()).is_ok_and(|value| value == b"1\n")
    }

    pub(crate) fn reconcile_split_tunnel(&self, config: Option<&Config>) -> Result<()> {
        let result = match config {
            Some(config)
                if config.tun() != "userspace-networking" && &config["APP_SPLIT_MODE"] != "off" =>
            {
                self.split_tunnel_ranges(&config["APP_SPLIT_MODE"], &config["APP_SPLIT_PACKAGES"])
                    .and_then(|ranges| self.apply_split_tunnel(ranges))
            }
            _ => self.apply_split_tunnel(Vec::new()),
        };
        result.map_err(|error| format!("Cannot sync split tunnel: {error}").into())
    }

    fn split_tunnel_ranges(&self, mode: &str, packages: &str) -> Result<Vec<(u32, u32)>> {
        let uids = if packages.is_empty() {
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
        Ok(bypass_uid_ranges(mode, &uids))
    }

    fn apply_split_tunnel(&self, ranges: Vec<(u32, u32)>) -> Result<()> {
        let marker = self.split_tunnel_marker();
        let state_file = self.run.join("split-tunnel.rules");
        let previous_bytes = read_optional(&state_file)?;
        let previous = previous_bytes
            .as_deref()
            .map(SplitState::decode)
            .transpose()?;
        let ip = || self.ip_bin().ok_or("ip is missing or not executable");
        if ranges.is_empty() {
            if let Some(previous) = previous {
                return clear_rules(&ip()?, &previous, &state_file, &marker);
            }
            remove_file(&marker)?;
            return Ok(());
        }

        let ip = ip()?;
        let lists = list_rules(&ip)?;
        let free = |pref| {
            lists
                .iter()
                .all(|rules| at_priority(rules, pref).next().is_none())
        };
        let slot = SLOTS
            .filter(|&pref| previous.as_ref().is_none_or(|old| pref != old.slot))
            .find(|&pref| free(pref))
            .ok_or("No free split tunnel slot")?;
        let reused_anchor = previous
            .as_ref()
            .map(|old| old.anchor)
            .filter(|&pref| lists.iter().all(|rules| has_anchor(rules, pref)));
        let anchor = reused_anchor
            .or_else(|| ANCHORS.into_iter().find(|&pref| free(pref)))
            .ok_or("No free split tunnel anchor")?;
        let new = SplitState {
            slot,
            anchor,
            ranges,
        };
        let previous_marker = read_optional(&marker)?;
        let (mut added, mut retired) = (Vec::new(), Vec::new());
        let (mut state_written, mut marker_written) = (false, false);

        let update = (|| {
            for rule in new.rules(reused_anchor.is_none()) {
                rule.add(&ip)?;
                added.push(rule);
            }
            for (family, rules) in FAMILIES.into_iter().zip(list_rules(&ip)?) {
                let mut count = 0;
                for line in at_priority(&rules, slot) {
                    if line.contains("[unresolved]") {
                        return Err(
                            format!("ip {family} rule slot {slot} has an unresolved goto").into(),
                        );
                    }
                    count += 1;
                }
                if count != new.ranges.len() {
                    return Err(format!(
                        "ip {family} rule slot {slot} has {count} rules, expected {}",
                        new.ranges.len()
                    )
                    .into());
                }
                if !has_anchor(&rules, anchor) {
                    return Err(
                        format!("ip {family} rule anchor {anchor} is missing or occupied").into(),
                    );
                }
            }
            atomic_write(&state_file, new.encode().as_bytes(), 0o600)?;
            state_written = true;
            if previous_marker.as_deref() != Some(b"1\n") {
                atomic_write(&marker, b"1\n", 0o600)?;
                marker_written = true;
            }
            if let Some(previous) = &previous {
                retire_rules(
                    &ip,
                    previous.rules(previous.anchor != anchor).rev(),
                    &mut retired,
                )?;
            }
            Ok(())
        })();
        if update.is_err() {
            for rule in retired.into_iter().rev() {
                warn_rollback(rule.add(&ip));
            }
            for rule in added.into_iter().rev() {
                warn_rollback(rule.delete(&ip));
            }
            if state_written {
                warn_rollback(restore_file(&state_file, previous_bytes.as_deref()));
            }
            if marker_written {
                warn_rollback(restore_file(&marker, previous_marker.as_deref()));
            }
        }
        update
    }
}

fn clear_rules(ip: &Path, previous: &SplitState, state: &Path, marker: &Path) -> Result<()> {
    let previous_marker = read_optional(marker)?;
    let mut retired = Vec::new();
    let mut marker_removed = false;
    let clear = (|| {
        retire_rules(ip, previous.rules(true).rev(), &mut retired)?;
        remove_file(marker)?;
        marker_removed = true;
        remove_file(state)?;
        Ok(())
    })();
    if clear.is_err() {
        for rule in retired.into_iter().rev() {
            warn_rollback(rule.add(ip));
        }
        if marker_removed {
            warn_rollback(restore_file(marker, previous_marker.as_deref()));
        }
    }
    clear
}

fn retire_rules(
    ip: &Path,
    rules: impl Iterator<Item = Rule>,
    retired: &mut Vec<Rule>,
) -> Result<()> {
    for rule in rules {
        if rule.delete(ip)? {
            retired.push(rule);
        }
    }
    Ok(())
}

struct SplitState {
    slot: u32,
    anchor: u32,
    ranges: Vec<(u32, u32)>,
}

impl SplitState {
    fn decode(bytes: &[u8]) -> Result<Self> {
        const INVALID: &str = "Invalid split-tunnel.rules";
        let mut lines = std::str::from_utf8(bytes)?.lines();
        let mut pref = |prefix| -> Result<u32> {
            Ok(lines
                .next()
                .and_then(|line| line.strip_prefix(prefix))
                .ok_or(INVALID)?
                .parse()?)
        };
        let slot = pref("slot=")?;
        let anchor = pref("anchor=")?;
        if !SLOTS.contains(&slot) || !ANCHORS.contains(&anchor) {
            return Err(INVALID.into());
        }
        let mut ranges = Vec::new();
        for line in lines {
            let (start, end) = line
                .strip_prefix("range=")
                .and_then(|span| span.split_once('-'))
                .ok_or(INVALID)?;
            let (start, end) = (start.parse()?, end.parse()?);
            if start > end
                || end > MAX_USER0_UID
                || ranges.last().is_some_and(|&(_, last)| start <= last)
            {
                return Err(INVALID.into());
            }
            ranges.push((start, end));
        }
        if ranges.is_empty() {
            return Err(INVALID.into());
        }
        Ok(Self {
            slot,
            anchor,
            ranges,
        })
    }

    fn encode(&self) -> String {
        let mut text = format!("slot={}\nanchor={}\n", self.slot, self.anchor);
        for (start, end) in &self.ranges {
            let _ = writeln!(text, "range={start}-{end}");
        }
        text
    }

    fn rules(&self, include_anchor: bool) -> impl DoubleEndedIterator<Item = Rule> + '_ {
        FAMILIES
            .into_iter()
            .filter(move |_| include_anchor)
            .map(|family| Rule {
                family,
                pref: self.anchor,
                bypass: None,
            })
            .chain(FAMILIES.into_iter().flat_map(move |family| {
                self.ranges.iter().map(move |&(start, end)| Rule {
                    family,
                    pref: self.slot,
                    bypass: Some((start, end, self.anchor)),
                })
            }))
    }
}

struct Rule {
    family: &'static str,
    pref: u32,
    bypass: Option<(u32, u32, u32)>,
}

impl Rule {
    fn run(&self, ip: &Path, action: &str) -> Result<bool> {
        let (range, target);
        let pref = self.pref.to_string();
        let args = if let Some((start, end, anchor)) = self.bypass {
            range = format!("{start}-{end}");
            target = anchor.to_string();
            [action, "pref", &pref, "uidrange", &range, "goto", &target]
        } else {
            [
                action,
                "pref",
                &pref,
                "fwmark",
                ANCHOR_MARK,
                "lookup",
                "local",
            ]
        };
        let output = ip_rule(ip, self.family, &args)?;
        if action == "del"
            && !output.status.success()
            && String::from_utf8_lossy(&output.stderr).lines().any(|line| {
                matches!(
                    line.trim(),
                    "RTNETLINK answers: No such file or directory"
                        | "RTNETLINK answers: No such process"
                )
            })
        {
            return Ok(false);
        }
        checked(output, self.family, &args)?;
        Ok(true)
    }

    fn add(&self, ip: &Path) -> Result<()> {
        self.run(ip, "add").map(|_| ())
    }

    fn delete(&self, ip: &Path) -> Result<bool> {
        self.run(ip, "del")
    }
}

fn read_optional(path: &Path) -> io::Result<Option<Vec<u8>>> {
    match fs::read(path) {
        Ok(bytes) => Ok(Some(bytes)),
        Err(error) if error.kind() == io::ErrorKind::NotFound => Ok(None),
        Err(error) => Err(error),
    }
}

fn restore_file(path: &Path, previous: Option<&[u8]>) -> io::Result<()> {
    match previous {
        Some(bytes) => atomic_write(path, bytes, 0o600),
        None => remove_file(path),
    }
}

fn warn_rollback<T, E: std::fmt::Display>(result: std::result::Result<T, E>) {
    if let Err(error) = result {
        eprintln!("Warning: Cannot roll back split tunnel: {error}");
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

fn list_rules(ip: &Path) -> Result<[String; 2]> {
    let list = |family| -> Result<String> {
        Ok(String::from_utf8(checked(
            ip_rule(ip, family, &["list"])?,
            family,
            &["list"],
        )?)?)
    };
    Ok([list(FAMILIES[0])?, list(FAMILIES[1])?])
}

fn at_priority(rules: &str, pref: u32) -> impl Iterator<Item = &str> {
    rules.lines().filter_map(move |line| {
        let (priority, rule) = line.split_once(':')?;
        (priority.trim().parse() == Ok(pref)).then_some(rule)
    })
}

fn has_anchor(rules: &str, pref: u32) -> bool {
    let mut at_pref = at_priority(rules, pref);
    let Some(line) = at_pref.next() else {
        return false;
    };
    // A goto targets the first rule at its priority, so the anchor must be alone.
    if at_pref.next().is_some() {
        return false;
    }
    let mut fields = line.split_ascii_whitespace();
    matches!(
        (
            fields.next(),
            fields.next(),
            fields.next(),
            fields.next(),
            fields.next(),
            fields.next(),
            fields.next()
        ),
        (
            Some("from"),
            Some("all"),
            Some("fwmark"),
            Some("0x6000000/0x1e000000" | ANCHOR_MARK),
            Some("lookup"),
            Some("local" | "255"),
            None
        )
    )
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
                  d.invalid -1\n d.invalid 100000\n e.max 99999 \xff\nz.other 1\n",
            ),
            [0, 0, 11_001, MAX_USER0_UID]
        );
    }

    #[test]
    fn builds_minimal_ranges_including_uid_space_boundaries() {
        let max = MAX_USER0_UID;
        let uids = [max, 3, 2, 0, 2, 4, max - 1, max + 1];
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
