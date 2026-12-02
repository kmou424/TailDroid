use std::{
    collections::{BTreeMap, BTreeSet, HashMap, HashSet},
    env,
    fmt::Write as _,
    fs,
    io::{self, Read as _},
    path::{Path, PathBuf},
    process::{Output, Stdio},
    thread,
    time::{Duration, Instant},
};

use crate::{
    Config, Result, Runtime, atomic_write, command, command_output, command_status,
    config::parse_split_packages, decimal, remove_file, spawn_command, sys,
};

const PER_USER_UID_RANGE: u32 = 100_000;
const MAX_USER_ID: u32 = (u32::MAX - (PER_USER_UID_RANGE - 1)) / PER_USER_UID_RANGE;
const PM_TIMEOUT: Duration = Duration::from_secs(5);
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

pub(crate) fn parse_user_id(value: &str) -> Option<u32> {
    let canonical = decimal(value)?;
    if canonical != value {
        return None;
    }
    let user = canonical.parse().ok()?;
    (user <= MAX_USER_ID).then_some(user)
}

fn pm_output_with_timeout(pm: Option<&Path>, args: &[&str], timeout: Duration) -> Option<Vec<u8>> {
    let mut cmd = command(pm?);
    cmd.args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::null());
    let mut child = spawn_command(&mut cmd).ok()?;
    let mut stdout = child.stdout.take()?;
    let reader = thread::spawn(move || {
        let mut buf = Vec::new();
        stdout.read_to_end(&mut buf).ok().map(|_| buf)
    });
    let deadline = Instant::now() + timeout;
    let status = loop {
        match child.try_wait().ok()? {
            Some(status) => break status,
            None if Instant::now() >= deadline => {
                let _ = child.kill();
                let _ = child.wait();
                return None;
            }
            None => thread::sleep(Duration::from_millis(20)),
        }
    };
    let output = reader.join().ok()??;
    status.success().then_some(output)
}

fn pm_output(pm: Option<&Path>, args: &[&str]) -> Option<Vec<u8>> {
    pm_output_with_timeout(pm, args, PM_TIMEOUT)
}

fn users_dir_ids(dir: &Path) -> Vec<u32> {
    let Ok(entries) = fs::read_dir(dir) else {
        return Vec::new();
    };
    entries
        .filter_map(|entry| {
            let entry = entry.ok()?;
            entry.file_type().ok()?.is_dir().then_some(())?;
            parse_user_id(entry.file_name().to_str()?)
        })
        .collect()
}

fn pm_users(output: &str) -> impl Iterator<Item = u32> {
    output.lines().filter_map(|line| {
        let info = line.trim_start().strip_prefix("UserInfo{")?;
        parse_user_id(info.split_once('}')?.0.split_once(':')?.0)
    })
}

fn pm_uids<'a>(
    output: &'a str,
    user: u32,
    wanted: &'a HashSet<&str>,
) -> impl Iterator<Item = u32> + 'a {
    output.lines().filter_map(move |line| {
        let mut fields = line.split_ascii_whitespace();
        let package = fields.next()?.strip_prefix("package:")?;
        wanted.contains(package).then_some(())?;
        let uid: u32 = decimal(fields.next()?.strip_prefix("uid:")?)?
            .parse()
            .ok()?;
        (uid / PER_USER_UID_RANGE == user).then_some(uid)
    })
}

fn packages_list_app_ids(list: &[u8]) -> impl Iterator<Item = (&[u8], u32)> {
    list.split(|&b| b == b'\n').filter_map(|line| {
        let mut fields = line
            .split(|b| b.is_ascii_whitespace())
            .filter(|s| !s.is_empty());
        let package = fields.next()?;
        let app_id: u32 = decimal(std::str::from_utf8(fields.next()?).ok()?)?
            .parse()
            .ok()?;
        (app_id < PER_USER_UID_RANGE).then_some((package, app_id))
    })
}

fn resolve_uids(
    wanted: &BTreeMap<u32, HashSet<&str>>,
    pm: Option<&Path>,
    packages_list: &Path,
) -> Result<Vec<u32>> {
    let mut uids = Vec::new();
    let mut fallback = Vec::new();
    for (&user, packages) in wanted {
        if let Some(output) =
            pm_output(pm, &["list", "packages", "--user", &user.to_string(), "-U"])
        {
            uids.extend(pm_uids(&String::from_utf8_lossy(&output), user, packages));
        } else {
            fallback.push((user, packages));
        }
    }
    if !fallback.is_empty() {
        let list = fs::read(packages_list)
            .map_err(|error| format!("Cannot read {}: {error}", packages_list.display()))?;
        let app_ids: HashMap<_, _> = packages_list_app_ids(&list).collect();
        for (user, packages) in fallback {
            uids.extend(
                packages
                    .iter()
                    .filter_map(|package| app_ids.get(package.as_bytes()))
                    .map(|app_id| user * PER_USER_UID_RANGE + app_id),
            );
        }
    }
    Ok(uids)
}

fn push_range(ranges: &mut Vec<(u32, u32)>, start: u32, end: u32) {
    match ranges.last_mut() {
        Some((_, last)) if last.checked_add(1) == Some(start) => *last = end,
        _ => ranges.push((start, end)),
    }
}

fn bypass_uid_ranges(mode: &str, mut uids: Vec<u32>, users: &BTreeSet<u32>) -> Vec<(u32, u32)> {
    uids.sort_unstable();
    uids.dedup();

    let mut ranges = Vec::new();
    match mode {
        "exclude" => {
            for uid in uids {
                push_range(&mut ranges, uid, uid);
            }
        }
        "include" => {
            for user in users {
                let start = user * PER_USER_UID_RANGE;
                let end = start + (PER_USER_UID_RANGE - 1);
                let mut next = start;
                for &uid in uids[uids.partition_point(|&uid| uid < start)..]
                    .iter()
                    .take_while(|&&uid| uid <= end)
                {
                    if next < uid {
                        push_range(&mut ranges, next, uid - 1);
                    }
                    next = uid + 1;
                }
                if next <= end {
                    push_range(&mut ranges, next, end);
                }
            }
        }
        _ => {}
    }
    ranges
}

fn split_tunnel_ranges(
    mode: &str,
    packages: &str,
    pm: Option<&Path>,
    packages_list: &Path,
    users_dir: Option<&Path>,
) -> Result<Vec<(u32, u32)>> {
    let mut wanted = BTreeMap::<_, HashSet<_>>::new();
    for (user, package) in parse_split_packages(packages).ok_or("Invalid APP_SPLIT_PACKAGES")? {
        wanted.entry(user).or_default().insert(package);
    }
    let uids = resolve_uids(&wanted, pm, packages_list)?;
    let mut users = BTreeSet::new();
    if mode == "include" {
        users.insert(0);
        users.extend(wanted.keys().copied());
        let pm_discovered: Vec<u32> = pm_output(pm, &["list", "users"])
            .map(|output| pm_users(&String::from_utf8_lossy(&output)).collect())
            .unwrap_or_default();
        if pm_discovered.is_empty() {
            if let Some(dir) = users_dir {
                users.extend(users_dir_ids(dir));
            }
        } else {
            users.extend(pm_discovered);
        }
    }
    Ok(bypass_uid_ranges(mode, uids, &users))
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
                    let mut cmd = command(&ip);
                    cmd.args([family, "rule", "show", "uidrange", "0-0"])
                        .stdin(Stdio::null())
                        .stdout(Stdio::null())
                        .stderr(Stdio::null());
                    command_status(&mut cmd).is_ok_and(|status| status.success())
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
                let pm = env::var_os("TAILDROID_PM_BIN")
                    .filter(|path| !path.is_empty())
                    .map(PathBuf::from)
                    .or_else(|| find_on_path("pm"))
                    .or_else(|| {
                        let path = PathBuf::from("/system/bin/pm");
                        (path.is_file() && sys::executable(&path)).then_some(path)
                    });
                let list = env::var_os("TAILDROID_PACKAGES_LIST")
                    .filter(|path| !path.is_empty())
                    .map_or_else(
                        || PathBuf::from("/data/system/packages.list"),
                        PathBuf::from,
                    );
                let users_dir = env::var_os("TAILDROID_USERS_DIR")
                    .filter(|path| !path.is_empty())
                    .map_or_else(|| PathBuf::from("/data/user"), PathBuf::from);
                split_tunnel_ranges(
                    &config["APP_SPLIT_MODE"],
                    &config["APP_SPLIT_PACKAGES"],
                    pm.as_deref(),
                    &list,
                    Some(&users_dir),
                )
                .and_then(|ranges| self.apply_split_tunnel(ranges))
            }
            _ => self.apply_split_tunnel(Vec::new()),
        };
        result.map_err(|error| format!("Cannot sync split tunnel: {error}").into())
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
            if start > end || ranges.last().is_some_and(|&(_, last)| start <= last) {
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
    let mut cmd = command(ip);
    cmd.args([family, "rule"]).args(args).stdin(Stdio::null());
    command_output(&mut cmd)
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
    use crate::tests::Fixture;

    const PACKAGES: &str = "com.tencent.mm,999:com.tencent.mm,10:com.Slack";
    const EXCLUDED: [(u32, u32); 3] = [
        (10_248, 10_248),
        (1_010_402, 1_010_402),
        (99_910_248, 99_910_248),
    ];

    #[test]
    fn resolves_pm_uids_once_per_user_and_includes_discovered_users() {
        let f = Fixture::new();
        let pm = f.stub(
            "pm",
            r#"
printf '%s\n' "$*" >> "$0.calls"
case "$*" in
    'list packages --user 0 -U') printf 'package:com.tencent.mm uid:10248\n' ;;
    'list packages --user 10 -U') printf 'package:com.Slack uid:1010402\n' ;;
    'list packages --user 999 -U')
        printf '%s\n' 'package:com.tencent.mm uid:99910248' \
            'package:com.tencent.mm uid:10248' 'package:com.tencent.mm uid:-1' \
            'package:a.other uid:99910000'
        ;;
    'list users')
        printf 'Users:\n\tUserInfo{10:Work Profile:30} running\n\tUserInfo{11:Other:10}\n'
        ;;
    *) exit 1 ;;
esac
"#,
        );
        let list = pm.with_extension("missing");
        assert_eq!(
            split_tunnel_ranges(
                "exclude",
                "com.tencent.mm,999:com.tencent.mm,10:com.Slack,999:a.missing",
                Some(&pm),
                &list,
                None,
            )
            .unwrap(),
            EXCLUDED
        );
        assert_eq!(
            split_tunnel_ranges("include", "999:com.tencent.mm", Some(&pm), &list, None).unwrap(),
            [
                (0, 99_999),
                (1_000_000, 1_199_999),
                (99_900_000, 99_910_247),
                (99_910_249, 99_999_999),
            ]
        );
        assert_eq!(
            fs::read_to_string(pm.with_extension("calls")).unwrap(),
            concat!(
                "list packages --user 0 -U\nlist packages --user 10 -U\n",
                "list packages --user 999 -U\nlist packages --user 999 -U\nlist users\n",
            )
        );
    }

    #[test]
    fn falls_back_when_pm_is_missing_or_exits_with_error() {
        let f = Fixture::new();
        let pm = f.stub(
            "pm",
            r#"
case "$*" in
    'list packages --user 999 -U') printf 'package:com.tencent.mm uid:99910249\n' ;;
    *) exit 1 ;;
esac
"#,
        );
        let list = pm.with_extension("packages");
        fs::write(
            &list,
            b"com.tencent.mm\t10248 extra\ncom.tencent.mm 99910248\ncom.Slack 10402 \xff\n\
              a.invalid -1\na.invalid 100000\n",
        )
        .unwrap();
        for (pm, dual_uid) in [(None, 99_910_248), (Some(pm.as_path()), 99_910_249)] {
            assert_eq!(
                split_tunnel_ranges("exclude", PACKAGES, pm, &list, None).unwrap(),
                [EXCLUDED[0], EXCLUDED[1], (dual_uid, dual_uid)]
            );
            assert_eq!(
                split_tunnel_ranges("include", PACKAGES, pm, &list, None).unwrap(),
                [
                    (0, 10_247),
                    (10_249, 99_999),
                    (1_000_000, 1_010_401),
                    (1_010_403, 1_099_999),
                    (99_900_000, dual_uid - 1),
                    (dual_uid + 1, 99_999_999),
                ]
            );
        }
        assert_eq!(
            split_tunnel_ranges("include", "999:com.tencent.mm", None, &list, None).unwrap(),
            [
                (0, 99_999),
                (99_900_000, 99_910_247),
                (99_910_249, 99_999_999),
            ]
        );
        assert_eq!(
            split_tunnel_ranges(
                "exclude",
                "a.invalid,999:a.invalid,10:a.missing",
                None,
                &list,
                None,
            )
            .unwrap(),
            []
        );
    }

    #[test]
    fn falls_back_to_users_dir_and_kills_timed_out_pm() {
        let f = Fixture::new();
        let slow_pm = f.stub("slow-pm", "exec sleep 10");
        let users_dir = slow_pm.with_extension("users");
        fs::create_dir_all(users_dir.join("0")).unwrap();
        fs::create_dir_all(users_dir.join("10")).unwrap();
        fs::create_dir_all(users_dir.join("999")).unwrap();
        fs::create_dir_all(users_dir.join("not-a-user")).unwrap();
        let list = slow_pm.with_extension("packages");
        fs::write(&list, b"com.tencent.mm 10248\n").unwrap();
        assert_eq!(
            split_tunnel_ranges("include", "com.tencent.mm", None, &list, Some(&users_dir))
                .unwrap(),
            [
                (0, 10_247),
                (10_249, 99_999),
                (1_000_000, 1_099_999),
                (99_900_000, 99_999_999),
            ]
        );
        let started = Instant::now();
        let timeout = Duration::from_millis(120);
        assert_eq!(
            pm_output_with_timeout(Some(&slow_pm), &["list", "users"], timeout),
            None
        );
        assert!((timeout..Duration::from_secs(5)).contains(&started.elapsed()));
    }

    #[test]
    fn builds_minimal_ranges_at_uid_space_boundaries() {
        let users = BTreeSet::from([0, 1, MAX_USER_ID]);
        let max = MAX_USER_ID * PER_USER_UID_RANGE + PER_USER_UID_RANGE - 1;
        let uids = vec![2, 3, 0, 2, 4, 99_999, 100_000, max];
        assert_eq!(bypass_uid_ranges("off", uids.clone(), &users), []);
        assert_eq!(bypass_uid_ranges("exclude", Vec::new(), &users), []);
        assert_eq!(
            bypass_uid_ranges("include", Vec::new(), &users),
            [(0, 199_999), (max - 99_999, max)]
        );
        assert_eq!(
            bypass_uid_ranges("exclude", uids.clone(), &users),
            [(0, 0), (2, 4), (99_999, 100_000), (max, max)]
        );
        assert_eq!(
            bypass_uid_ranges("include", uids, &users),
            [
                (1, 1),
                (5, 99_998),
                (100_001, 199_999),
                (max - 99_999, max - 1)
            ]
        );
        assert_eq!(
            bypass_uid_ranges("exclude", vec![u32::MAX, u32::MAX - 1], &users),
            [(u32::MAX - 1, u32::MAX)]
        );
    }

    #[test]
    fn split_state_round_trips_high_uids_and_rejects_invalid_ranges() {
        let state = SplitState {
            slot: 18_000,
            anchor: 18_600,
            ranges: vec![(99_910_248, 99_910_248), (u32::MAX - 1, u32::MAX)],
        };
        let encoded = state.encode();
        let decoded = SplitState::decode(encoded.as_bytes()).unwrap();
        assert_eq!(decoded.ranges, state.ranges);
        assert_eq!(decoded.encode(), encoded);
        for invalid in [
            "range=99910249-99910248\n",
            "range=99910248-99910249\nrange=99910249-99910250\n",
            "range=99910248-99910249\nrange=0-1\n",
            "range=4294967296-4294967296\n",
        ] {
            assert!(
                SplitState::decode(format!("slot=18000\nanchor=18600\n{invalid}").as_bytes())
                    .is_err(),
                "{invalid:?}"
            );
        }
    }
}
