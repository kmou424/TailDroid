use std::env;

fn valid_zone_name(zone: &str) -> bool {
    !zone.is_empty()
        && zone.len() <= 40
        && !zone.starts_with('/')
        && !zone.contains("..")
        && zone.bytes().all(|b| b.is_ascii_graphic())
}

pub(crate) fn system_timezone_name() -> Option<String> {
    let zone = match env::var("TAILDROID_TZ") {
        Ok(value) if !value.trim().is_empty() => value,
        Ok(_) | Err(env::VarError::NotPresent) => {
            #[cfg(target_os = "linux")]
            {
                let output = std::process::Command::new("/system/bin/getprop")
                    .arg("persist.sys.timezone")
                    .output()
                    .ok()?;
                if !output.status.success() {
                    return None;
                }
                String::from_utf8(output.stdout).ok()?
            }
            #[cfg(not(target_os = "linux"))]
            return None;
        }
        Err(env::VarError::NotUnicode(_)) => return None,
    };
    let zone = zone.trim();
    valid_zone_name(zone).then(|| zone.to_owned())
}

#[cfg(any(target_os = "linux", test))]
pub(crate) use offsets::{load_tzif_from_android_tzdata, tzif_offset_at};

#[cfg(any(target_os = "linux", test))]
pub(crate) fn local_offset_secs(unix_secs: i64) -> Option<i32> {
    use std::path::Path;

    let zone = system_timezone_name()?;
    let resolve = |path: &Path| {
        let blob = load_tzif_from_android_tzdata(path, &zone)?;
        tzif_offset_at(&blob, unix_secs)
    };
    if let Some(path) = env::var_os("TAILDROID_TZDATA_PATH") {
        return resolve(Path::new(&path));
    }
    resolve(Path::new("/apex/com.android.tzdata/etc/tz/tzdata"))
        .or_else(|| resolve(Path::new("/system/usr/share/zoneinfo/tzdata")))
}

#[cfg(any(target_os = "linux", test))]
mod offsets {
    use std::{fs, path::Path};

    use super::valid_zone_name;

    fn read_u32(bytes: &[u8]) -> Option<u32> {
        Some(u32::from_be_bytes(bytes.try_into().ok()?))
    }

    pub(crate) fn load_tzif_from_android_tzdata(path: &Path, zone: &str) -> Option<Vec<u8>> {
        const HEADER_LEN: usize = 24;
        const ENTRY_LEN: usize = 52;
        if !valid_zone_name(zone) {
            return None;
        }
        let bytes = fs::read(path).ok()?;
        let header = bytes.get(..HEADER_LEN)?;
        if &header[..6] != b"tzdata" {
            return None;
        }
        let index_start = usize::try_from(read_u32(&header[12..16])?).ok()?;
        let data_start = usize::try_from(read_u32(&header[16..20])?).ok()?;
        if index_start < HEADER_LEN
            || !data_start
                .checked_sub(index_start)?
                .is_multiple_of(ENTRY_LEN)
        {
            return None;
        }
        for entry in bytes
            .get(index_start..data_start)?
            .as_chunks::<ENTRY_LEN>()
            .0
        {
            let name = &entry[..40];
            let end = name.iter().position(|&b| b == 0).unwrap_or(name.len());
            if &name[..end] == zone.as_bytes() {
                let offset = usize::try_from(read_u32(&entry[40..44])?).ok()?;
                let length = usize::try_from(read_u32(&entry[44..48])?).ok()?;
                let start = data_start.checked_add(offset)?;
                return Some(bytes.get(start..start.checked_add(length)?)?.to_vec());
            }
        }
        None
    }

    struct Header {
        version: u8,
        isutcnt: usize,
        isstdcnt: usize,
        leapcnt: usize,
        timecnt: usize,
        typecnt: usize,
        charcnt: usize,
    }

    impl Header {
        fn read(bytes: &[u8]) -> Option<(Self, &[u8])> {
            let (header, rest) = bytes.split_at_checked(44)?;
            if &header[..4] != b"TZif" || !matches!(header[4], 0 | b'2' | b'3') {
                return None;
            }
            let mut counts = header[20..].as_chunks::<4>().0.iter().copied();
            let mut count = || usize::try_from(u32::from_be_bytes(counts.next()?)).ok();
            Some((
                Self {
                    version: header[4],
                    isutcnt: count()?,
                    isstdcnt: count()?,
                    leapcnt: count()?,
                    timecnt: count()?,
                    typecnt: count()?,
                    charcnt: count()?,
                },
                rest,
            ))
        }

        fn block_len(&self, time_width: usize) -> Option<usize> {
            self.timecnt
                .checked_mul(time_width + 1)?
                .checked_add(self.typecnt.checked_mul(6)?)?
                .checked_add(self.charcnt)?
                .checked_add(self.leapcnt.checked_mul(time_width + 4)?)?
                .checked_add(self.isstdcnt)?
                .checked_add(self.isutcnt)
        }
    }

    pub(crate) fn tzif_offset_at(tzif: &[u8], unix_secs: i64) -> Option<i32> {
        let (first, rest) = Header::read(tzif)?;
        let (header, rest, time_width) = if first.version == 0 {
            (first, rest, 4)
        } else {
            let (second, rest) = Header::read(rest.get(first.block_len(4)?..)?)?;
            if second.version != first.version {
                return None;
            }
            (second, rest, 8)
        };
        if !(1..=256).contains(&header.typecnt) {
            return None;
        }
        let (block, footer) = rest.split_at_checked(header.block_len(time_width)?)?;
        let (times, rest) = block.split_at_checked(header.timecnt.checked_mul(time_width)?)?;
        let (indices, rest) = rest.split_at_checked(header.timecnt)?;
        let types = rest
            .get(..header.typecnt.checked_mul(6)?)?
            .as_chunks::<6>()
            .0;
        let default = types
            .iter()
            .find(|record| record[4] == 0)
            .unwrap_or(types.first()?);
        let mut offset = ttinfo_offset(default)?;
        let mut previous = None;
        for (time, &index) in times.chunks_exact(time_width).zip(indices) {
            let time = if time_width == 8 {
                i64::from_be_bytes(time.try_into().ok()?)
            } else {
                i64::from(i32::from_be_bytes(time.try_into().ok()?))
            };
            if previous.is_some_and(|previous| previous >= time) {
                return None;
            }
            previous = Some(time);
            let record = types.get(usize::from(index))?;
            if time <= unix_secs {
                offset = ttinfo_offset(record)?;
            }
        }
        if header.version != 0
            && previous.is_none_or(|last| unix_secs > last)
            && let Some(footer) = footer
                .strip_prefix(b"\n")
                .and_then(|line| line.strip_suffix(b"\n"))
            && let Some(offset) = posix_offset_at(footer, unix_secs)
        {
            return Some(offset);
        }
        Some(offset)
    }

    fn ttinfo_offset(record: &[u8]) -> Option<i32> {
        Some(i32::from_be_bytes(record.get(..4)?.try_into().ok()?))
    }

    fn posix_offset_at(footer: &[u8], unix_secs: i64) -> Option<i32> {
        let mut input = footer;
        take_name(&mut input)?;
        // POSIX offsets are seconds west of UTC; TZif offsets are seconds east.
        let standard = -take_hms(&mut input, 24)?;
        if input.is_empty() {
            return Some(standard);
        }
        take_name(&mut input)?;
        let daylight = if input.starts_with(b",") {
            standard + 3600
        } else {
            -take_hms(&mut input, 24)?
        };
        input = input.strip_prefix(b",")?;
        let start = MonthRule::read(&mut input)?;
        input = input.strip_prefix(b",")?;
        let end = MonthRule::read(&mut input)?;
        if !input.is_empty() {
            return None;
        }

        // Gregorian dates and weekdays repeat every 400 years. Work in one cycle
        // starting on 2000-01-01 to keep even extreme Unix timestamps in range.
        const DAY: i64 = 86_400;
        const CYCLE: i64 = 146_097 * DAY;
        const EPOCH_2000: i64 = 946_684_800;
        let seconds = (unix_secs.rem_euclid(CYCLE) - EPOCH_2000).rem_euclid(CYCLE);
        let day = seconds / DAY;
        let mut year = 2000 + day / 365;
        if year_start(year) > day {
            year -= 1;
        }
        // Signed rule times and UTC offsets can move a transition into an adjacent year.
        (year - 2..=year + 1)
            .flat_map(|year| {
                [
                    (
                        start.day_of_cycle(year) * DAY + start.time - i64::from(standard),
                        daylight,
                    ),
                    (
                        end.day_of_cycle(year) * DAY + end.time - i64::from(daylight),
                        standard,
                    ),
                ]
            })
            .filter(|&(transition, _)| transition <= seconds)
            .max_by_key(|&(transition, _)| transition)
            .map(|(_, offset)| offset)
    }

    fn take_number(input: &mut &[u8]) -> Option<i32> {
        let end = input
            .iter()
            .position(|b| !b.is_ascii_digit())
            .unwrap_or(input.len());
        let number = std::str::from_utf8(&input[..end]).ok()?.parse().ok()?;
        *input = &input[end..];
        Some(number)
    }

    fn take_name(input: &mut &[u8]) -> Option<()> {
        let name = if let Some(rest) = input.strip_prefix(b"<") {
            let end = rest.iter().position(|&b| b == b'>')?;
            let (name, rest) = rest.split_at(end);
            if !name
                .iter()
                .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'+' | b'-'))
            {
                return None;
            }
            *input = rest.strip_prefix(b">")?;
            name
        } else {
            let end = input
                .iter()
                .position(|b| !b.is_ascii_alphabetic())
                .unwrap_or(input.len());
            let (name, rest) = input.split_at(end);
            *input = rest;
            name
        };
        (name.len() >= 3).then_some(())
    }

    fn take_hms(input: &mut &[u8], max_hours: i32) -> Option<i32> {
        let sign = if let Some(rest) = input.strip_prefix(b"-") {
            *input = rest;
            -1
        } else {
            if let Some(rest) = input.strip_prefix(b"+") {
                *input = rest;
            }
            1
        };
        let hours = take_number(input)?;
        let mut minutes = 0;
        let mut seconds = 0;
        if let Some(rest) = input.strip_prefix(b":") {
            *input = rest;
            minutes = take_number(input)?;
            if let Some(rest) = input.strip_prefix(b":") {
                *input = rest;
                seconds = take_number(input)?;
            }
        }
        (hours <= max_hours && minutes < 60 && seconds < 60)
            .then(|| sign * (hours * 3600 + minutes * 60 + seconds))
    }

    fn year_start(year: i64) -> i64 {
        fn leap_days_before(year: i64) -> i64 {
            let previous = year - 1;
            previous / 4 - previous / 100 + previous / 400
        }
        365 * (year - 2000) + leap_days_before(year) - leap_days_before(2000)
    }

    struct MonthRule {
        month: usize,
        week: i64,
        weekday: i64,
        time: i64,
    }

    impl MonthRule {
        fn read(input: &mut &[u8]) -> Option<Self> {
            *input = input.strip_prefix(b"M")?;
            let month = usize::try_from(take_number(input)?).ok()?;
            *input = input.strip_prefix(b".")?;
            let week = i64::from(take_number(input)?);
            *input = input.strip_prefix(b".")?;
            let weekday = i64::from(take_number(input)?);
            if !(1..=12).contains(&month) || !(1..=5).contains(&week) || weekday > 6 {
                return None;
            }
            let time = if let Some(rest) = input.strip_prefix(b"/") {
                *input = rest;
                i64::from(take_hms(input, 167)?)
            } else {
                7200
            };
            Some(Self {
                month,
                week,
                weekday,
                time,
            })
        }

        fn day_of_cycle(&self, year: i64) -> i64 {
            let first = year_start(year);
            let feb = 28 + i64::from(year_start(year + 1) - first == 366);
            let lengths = [31, feb, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
            let month = self.month - 1;
            let first = first + lengths[..month].iter().sum::<i64>();
            // 2000-01-01 was Saturday (6 when Sunday is 0).
            let mut day = (self.weekday - (first + 6)).rem_euclid(7) + (self.week - 1) * 7;
            if day >= lengths[month] {
                day -= 7;
            }
            first + day
        }
    }
}
