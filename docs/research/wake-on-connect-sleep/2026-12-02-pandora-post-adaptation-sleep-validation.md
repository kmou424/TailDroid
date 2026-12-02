# Post-Adaptation Unplugged `tailscaled` Sleep Attribution and Memory Validation (`pandora` / `SM8850`)

Date: 2026-12-02
Status: Frozen research report
Related prior reports: [`2026-12-02-tailscaled-mobile-sleep-and-network-audit.md`](2026-12-02-tailscaled-mobile-sleep-and-network-audit.md), [`2026-12-02-pandora-s2idle-and-wake-validation.md`](2026-12-02-pandora-s2idle-and-wake-validation.md)

## Research Question

After shipping the Android mobile deep adaptation patches (`08-android-mobile-sleep-and-handoff.patch`, `09-android-dns-portal-tethering-and-464xlat.patch`) and `taildroid-ctl` supervision updates (`b1ab8af`), did the two 1 Hz idle polling loops (`feature/portlist` and `wireguard-go` TUN zero-byte writes) drop to zero, how much CPU/syscall/wakeup activity remains on idle `tailscaled`, and does the measured RSS/PSS footprint warrant shrinking `magicsock`/`netstack` socket buffers?

## Test Environment and Methodology

- **Device:** `pandora` (`25098PN5AC`, `SM8850`), Android 17 (HyperOS 4), KernelSU, `TailDroid` module `0.1.0 (1048)` (`b1ab8af`), `tailscaled` `1.104.7` (PID `14586`), `TUN_MODE=kernel`, `DNS_MODE=kernel`, `APP_SPLIT_MODE=include`.
- **Unplugged harness:** Detached static ARM64 probe using single `timerfd_create(CLOCK_BOOTTIME_ALARM)` for `300 s` (zero wakelocks, zero polling), waiting for `usb/online == 0` plus `20 s` settle and `dumpsys deviceidle force-idle`, collecting `CLOCK_BOOTTIME`/`CLOCK_MONOTONIC`, `/sys/power/suspend_stats`, `/sys/class/wakeup`, isolated `ftrace` `sched_wakeup` filtered to `comm == "tailscaled"`, `/proc/14586/{io,status,stat,smaps_rollup}`, `ss -tinp`, `tailscale debug metrics`, and incremental `tailscaled.log`, uploading via global IPv6 and self-deleting upon completion.
- **Window:** `2026-12-02 13:25:47` – `13:30:48` (`+08:00`), `usb/online == 0` at both `T0` and `T1`.
- **Confounding system background activity noted:** Unlike the `02:30` baseline pass, `mihomo` remained active (`mihomoRunning=true`) and the display remained in Always-on Display (`mWakefulness=Dozing`), generating `+1,707` `qcom_rx_wakelock` events during the 5-minute window. Process-level metrics for `tailscaled` (`ftrace`, `/proc/14586`, `ss -tinp`, `debug metrics`, `tailscaled.log`) remain directly comparable.

## Measured Results (`T0 -> T1`, `wall = 300.50 s`)

### Process-Level `tailscaled` Idle Comparison vs. `02:30` Baseline

| Metric (5-minute unplugged idle) | Pre-adaptation (`02:30`, `1041`) | Post-adaptation (`13:25`, `1048`) | Delta |
| --- | ---: | ---: | ---: |
| `tailscaled` CPU time (`utime + stime`) | — | **`50 ms`** (`20 ms` + `30 ms`, `0.017%`) | Near-zero floor |
| `tailscaled` `syscw` (write syscalls) | `+213` | **`+14`** | **`-93.4%`** |
| `tailscaled` `syscr` (read syscalls) | `+239` | **`+55`** | **`-77.0%`** |
| Main-thread `voluntary_ctxt_switches` | `+153` | **`+0`** | **`-100%`** |
| `ftrace` `sched_wakeup` (`comm == "tailscaled"`) | `2,995` | **`552`** (`300` from `binder:1210_1` freeze/thaw) | **`-81.6%`** |
| `tailscaled.log` lines emitted | multiple (`netcheck` stalls, Disco) | **`0` lines** | Silent idle |
| `netcheck` / `portmap_*` / `magicsock_disco_*` | `2` / `0` / `160` | **`0` / `0` / `0`** | Zero idle churn |
| Control Plane `data_segs_out` / `data_segs_in` | `+2` / `+9` (`+6` keepalives) | **`+0` / `+7`** (`510 B`, `+6` keepalives) | Zero outbound |
| Home DERP 900 `data_segs_out` / `data_segs_in` | `+0` / `+10` | **`+0` / `+5`** (`135 B`, `60 s` keepalives) | Pure server keepalive |

### Memory, Live Network, and System Context

- **Memory footprint (`/proc/14586/smaps_rollup`):** `Pss: 22,101 kB -> 22,181 kB` (`22.2 MiB`, `+80 kB`), `Rss: 22,680 -> 22,760 kB`, `Pss_Dirty: 10,212 -> 10,216 kB` (`+4 kB`), `15` threads, `16` FDs.
- **Interactive & routing checks on `pandora` (`12:29`–`13:24`):**
  - Cold boot supervisor startup: `boot_completed observed elapsed=23.1s`, `tailscaled` running, `doctor --json` 5/5 pass.
  - `tailscale netcheck`: **`0.30 s`** wall time (down from `8–16 s` stalls on missing v6 `VnetLink`), with Wi-Fi `PortMapping: UPnP` (`portmap=UMC`) preserved.
  - Kernel firewall rules: `mangle/ts-forward` (`-i tailscale0`) and `mangle/ts-postrouting` (`-o tailscale0`) both installed native `TCPMSS --clamp-mss-to-pmtu`; `nat/ts-postrouting` uses mark-based SNAT (`0x8000000/0x1e000000`, `0x2000000/0x2000000`); IPv4/IPv6 `12500`/`13001`/`18500` policy rules are symmetric.
  - Owner-verified live Wi-Fi ↔ cellular handoff: immediate reconnect without stalling.
- **System-wide `s2idle` during this run:** `s2idle = 139.37 s / 300.50 s` (`46.4%`, `suspend_stats/success = +89` / `17.8/min`, `fail = +63`, `failed_freeze = +45`, `userspace-abort = +160`), dominated by non-Tailscale background traffic (`+1,707` `qcom_rx_wakelock` events while `mihomo` was running and AoD `Dozing` was active; `tailscaled` received only `12` total TCP segments over the entire 5-minute window).

## Conclusions

1. **Both 1 Hz local polling loops are eliminated in production:** Idle `tailscaled` consumed `50 ms` total CPU over `300.5 s` with zero outbound TCP segments, zero log emissions, `-93.4%` write syscalls, and zero main-thread context switches while remaining continuously `Online` on Control Plane and Home DERP 900.
2. **Buffer reduction (Wave 3B) is unnecessary:** At `22.2 MiB` PSS (`10.2 MiB` dirty) with stable memory across idle dwell, shrinking `magicsock` UDP or `netstack` TCP buffers is not justified and is intentionally skipped to preserve high-RTT / Taildrop throughput.
