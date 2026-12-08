# Proposal: Wake Enhancer Unplugged `s2idle` Validation and Capability-Gated Architecture

Status: Archived (Wave 0 hardware validation completed on 2026-12-02; Phase 2 superseded by [`2026-12-02-android-mobile-deep-adaptation`](../../implemented/2026-12-02-android-mobile-deep-adaptation/proposal.md))
Governing ADRs & Research: [`ADR-0002`](../../../adr/0002-canonical-module-contract-and-zero-polling-lifecycle.md), [`docs/research/wake-on-connect-sleep/README.md`](../../../research/wake-on-connect-sleep/README.md), [`docs/research/wake-on-connect-sleep/2026-11-26-tailscale-android-sleep-and-wake-on-connect.md`](../../../research/wake-on-connect-sleep/2026-11-26-tailscale-android-sleep-and-wake-on-connect.md)

## Problem

TailDroid already probes and surfaces `kernelWireGuard`, `ipv6Global`, and `socketKeepaliveOffload` (`Wi-Fi` / `Cellular` slots) in `Device Capabilities`, and reserves `WAKE_MODE` (`runtime.conf`), `wake-standby` (`daemon.wanted`), and the `Standby mode` row on `RuntimeScreen`. However, all prior evidence on `pandora` (`SM8850`, Android 17, kernel `6.12.69`) was collected while tethered over USB ADB (wakelock active, `suspend_stats/success == 0`).

Four empirical hardware and network questions remain unverified before designing or shipping any production Wake Enhancer daemon or UI:

1. **Quantified `s2idle` cost of `tailscaled` idle DERP:** How much true `s2idle` dwell (`ΔCLOCK_BOOTTIME - ΔCLOCK_MONOTONIC`) and how many AP wakeups (`suspend_stats/success`, `wakeup_count`, `/sys/class/wakeup/*`) occur on an unplugged device with `tailscaled` stopped vs. running idle on DERP (`FrameKeepAlive = 60s`)?
2. **Option B (`CONFIG_WIREGUARD=y` over IPv6, `PersistentKeepalive=0`) real-world wakeability:** Does an unsolicited inbound IPv6 UDP WireGuard handshake reliably wake an unplugged `s2idle` device via WLAN (`CMD_CONFIG_ND_OFFLOAD`) and/or 5G cellular, and do home router or carrier UPF stateful IPv6 firewalls drop inbound packets after 5–10 minutes of idle dwell?
3. **Option D (`ConnectivityManager.createSocketKeepalive` `TcpKeepalivePacketData`) privilege & firmware fidelity:** Can a root-launched helper (`uid 0` `app_process` or privileged identity) satisfy `android.permission.PACKET_KEEPALIVE_OFFLOAD` and reach `SocketKeepalive.Callback.onStarted()` on Wi-Fi and cellular, does vendor firmware keep the TCP mapping alive with zero periodic AP resumes during `s2idle`, and does a single peer-sent byte wake the AP immediately?
4. **Capability-gating boundary:** Which runtime probes reliably distinguish devices where Option B or Option D genuinely works from devices that merely expose static kernel/framework metadata?

## Proposal

Execute Wake Enhancer delivery in **two strict phases separated by a measured hardware Evidence Gate**, ensuring zero speculative production code is written against unproven baseband or carrier behavior.

### Phase 1 (Wave 0 — Unplugged On-Device Validation Protocol on `pandora`)

Run four controlled, disposable experiments using isolated scripts/prototypes in `.scratch/` (zero persistent system modifications; all interfaces/processes cleaned up after each run). Every measurement window runs **strictly unplugged** with USB disconnected and ADB idle/disconnected during the dwell period so neither USB nor ADB holds a wakelock.

#### Shared Measurement Method (Zero-Polling Snapshots)

Each run captures snapshot **T0** right before unplugging/locking the screen and snapshot **T1** immediately after waking the phone (after a fixed `10–15 min` undisturbed screen-off window):

- **True `s2idle` dwell time:** `ΔCLOCK_BOOTTIME - ΔCLOCK_MONOTONIC` (monotonic pauses in `s2idle`; boottime continues), giving exact sleep seconds and sleep percentage.
- **Suspend counters:** `/sys/power/suspend_stats/{success,fail,failed_freeze,failed_prepare,failed_suspend,last_failed_dev}` and `/sys/power/wakeup_count`.
- **Top wakeup attribution:** Diff of `/sys/class/wakeup/*/event_count` & `active_time_ms` (and `dumpsys batterystats --unplugged` wakeup reasons) to attribute AP resumes cleanly to radio RX, timers, or unrelated OEM background tasks.

#### Experiment 1: Unplugged `s2idle` Baseline vs. Always-On `tailscaled`

- **1A (Clean Baseline):** Stop `tailscaled` (`taildroid-ctl stop`), unplug, lock screen for `10 min`, read `T1 - T0`. Confirms `pandora` enters `s2idle` cleanly (`suspend_stats/success > 0`, high sleep ratio) and establishes ambient OEM wakeup floor.
- **1B (`tailscaled` Idle on DERP):** Start `tailscaled` (`taildroid-ctl start`, connected, zero active transfers/pings), unplug, lock screen for `10 min`, read `T1 - T0`. Quantifies exact extra AP wakeups/min and sleep-ratio drop caused by DERP 60s `FrameKeepAlive` + netmon/control traffic.

#### Experiment 2: Option B Primitive — Inbound IPv6 UDP Wake (Wi-Fi, then 5G)

- With `tailscaled` stopped, bind a minimal UDP listener on a test port (e.g., `51821`) on `pandora`'s global IPv6 address, record the address, unplug, and let the phone dwell in `s2idle` for `5–10 min`.
- From an external IPv6 host (LAN peer for Wi-Fi; external VPS/IPv6 peer for Wi-Fi WAN & 5G), send a single UDP probe packet with timestamp.
- Record: packet arrival (`yes/no`), AP resume latency, `suspend_stats` delta, and whether NDP (`CMD_CONFIG_ND_OFFLOAD`) or carrier/router stateful IPv6 firewall blocks unsolicited packets after idle dwell.

#### Experiment 3: Option B End-to-End — Kernel WireGuard (`CONFIG_WIREGUARD=y`, `PersistentKeepalive=0`)

- *Gate:* Run if Experiment 2 passes on Wi-Fi and/or 5G.
- Create an isolated temporary kernel WireGuard interface (`wg_wake0`, `PersistentKeepalive=0`, zero userspace daemon) on `pandora` and a matching test peer on the external host.
- Unplug and dwell in `s2idle` for `10 min` with zero traffic: verify `s2idle` residency matches Experiment 1A (zero WireGuard-induced wakeups).
- Initiate an inbound WireGuard handshake + ICMP/TCP echo from the external peer while `pandora` is asleep: measure first-packet handshake success rate (5 trials), wake latency, and teardown cleanliness (`ip link del wg_wake0`).

#### Experiment 4: Option D Primitive — Hardware `SocketKeepalive` TCP Offload (`TcpKeepalivePacketData`)

- Build a tiny disposable DEX helper (`.scratch/keepalive-probe/`) launched via root `app_process` (`CLASSPATH=... app_process / ...`) that opens an idle TCP connection to a test echo/broker server (LAN Mac first for Wi-Fi; optional VPS for 5G), calls `ConnectivityManager.createSocketKeepalive` with `TcpKeepalivePacketData` (`interval = 25s` or `60s`), and logs `onStarted()` / `onStopped()` / `onError(code)` timestamps to `/data/local/tmp/keepalive-probe.log`.
- Verify three hard questions:
  1. **Authorization:** Does `uid 0` (or calling via `shell`/privileged binder identity) pass `PACKET_KEEPALIVE_OFFLOAD` and reach `onStarted()` without `ERROR_INSUFFICIENT_RESOURCES` or `SecurityException`?
  2. **Zero AP wakeups:** Over a `10 min` unplugged `s2idle` dwell with `onStarted()` active, does `s2idle` dwell match Experiment 1A (proving WLAN/modem firmware transmits TCP keepalives autonomously without waking AP)?
  3. **Wake on 1-byte payload:** When the server writes 1 byte on the idle TCP stream while `pandora` is asleep, does the AP resume immediately, read the byte, and report clean `onStopped` / re-arm behavior?

### Phase 2 (Evidence Gate -> Production Wake Enhancer Architecture)

After Phase 1 measurements are recorded in a dated report under `docs/research/wake-on-connect-sleep/`, open targeted implementation slices only for the path(s) proven reliable on hardware, adhering to TailDroid's capability-gating standard:

- **Strict Runtime Capability Gating:**
  - Every non-universal mode is gated by primary runtime probes aggregated in `Device Capabilities` (`status --json` `capabilities`):
    - Option B (`ipv6-wg`) requires `kernelWireGuard == true` + `ipv6Global == true` (plus optional reachability self-test).
    - Option D (`tcp-offload`) requires `socketKeepaliveOffload` slots `> 0` **plus** confirmed runtime `PACKET_KEEPALIVE_OFFLOAD` probe pass (never trusting slot counts alone if the ROM blocks registration).
  - Unsupported options stay disabled with a clear hardware/ROM explanation; pure-benefit optimizations without external setup default ON automatically when supported.
- **Canonical Module Contract (`ADR-0002`):**
  - Extend `WAKE_MODE` (`off` | `ipv6-wg` | `tcp-offload`) and `daemon.wanted = wake-standby` strictly inside `taildroid-ctl` (zero shell polling loops, event-driven wake -> `taildroid-ctl start` -> idle timeout -> return to `wake-standby`).
  - Wire `RuntimeScreen`'s existing `Standby mode` row to select and inspect active standby state (replacing the read-only `Standard (Always-On)` placeholder) only after a mode is proven and approved.
  - Keep `Standard (Always-On)` (`WAKE_MODE=off`) as the zero-config default because both Option B (peer keys/endpoint) and Option D (broker endpoint/auth) require user-provided external peer/broker configuration.

## Alternatives

- **Implement `WAKE_MODE=ipv6-wg` or `tcp-offload` directly without unplugged `s2idle` hardware tests:** Rejected because vendor WLAN/modem firmware, Android 17 `PACKET_KEEPALIVE_OFFLOAD` permission checks, and carrier IPv6 stateful firewalls cannot be reliably simulated on `emulator-5580` and would risk shipping dead toggles or waking the AP worse than DERP.
- **Measure `s2idle` while keeping USB or Tailscale wireless ADB connected:** Rejected because USB holds an unconditional suspend blocker (`suspend_stats/success == 0`) and active Tailscale ADB traffic prevents idle DERP/radio sleep, invalidating every measurement.
- **Revisit Option C (UDP 4500 NAT-T `NattKeepalivePacketData`):** Already refuted in `2026-11-26-tailscale-android-sleep-and-wake-on-connect.md` (kernel WireGuard cannot share an `IpSecManager.UdpEncapsulationSocket` FD).

## Acceptance Criteria

- **Phase 1 (Validation):**
  - Experiments 1A/1B, 2, and (where gated) 3 & 4 produce complete unplugged `T0`/`T1` logs (`ΔCLOCK_BOOTTIME - ΔCLOCK_MONOTONIC`, `suspend_stats`, `wakeup_count`, top wakeup sources, wake latency) on `pandora` with zero leftover interfaces, processes, or system changes.
  - Results and concrete go/no-go verdict for Option B (Wi-Fi vs. 5G) and Option D (Wi-Fi vs. 5G) are frozen in a dated report under `docs/research/wake-on-connect-sleep/` and reflected in `docs/research/wake-on-connect-sleep/README.md`.
- **Phase 2 (Implementation, gated by Phase 1 verdict + owner approval):**
  - Separate implementation proposal/slices approved for the winning mode(s) with capability probes, `taildroid-ctl` integration, security/anti-replay design (for Option D), and dual-theme Miuix/Material 3 UI prototype (`55-ui-ux-design.md`).

## Risks

- **OEM background noise on `pandora`:** HyperOS system services or third-party apps may trigger periodic alarms during the 10-minute window; diffing `/sys/class/wakeup/*` and comparing 1A vs. 1B on the same device isolates `tailscaled`'s delta cleanly.
- **Carrier 5G stateful IPv6 firewall:** Even with a global `/64` IPv6 address on `rmnet_data*`, Chinese mobile carriers frequently drop unsolicited inbound IPv6 UDP after 30–180 seconds; Experiment 2 tests Wi-Fi and 5G separately so Option B is never over-promised for cellular if only Wi-Fi passes.
- **Android 17 `PACKET_KEEPALIVE_OFFLOAD` / `HiddenApi` restrictions:** `TcpKeepalivePacketData` is `@SystemApi` and requires `PACKET_KEEPALIVE_OFFLOAD` (`signature|privileged`); Experiment 4 tests this early with a minimal throwaway probe before investing in Rust/Kotlin production plumbing.

## Checklist

- [x] Owner reviews proposal, confirms test prerequisites, and authorizes Phase 1 on-device experiment scripts
- [x] **Wave 0 — Phase 1 Unplugged Validation (`pandora` / `SM8850`):**
  - [x] Experiment 1A & 1B: Unplugged `s2idle` baseline (`tailscaled` stopped `68.3%` / `12.4/min` vs. idle DERP `50.6%` / `26.6/min`)
  - [x] Experiment 2: Unplugged inbound IPv6 UDP wake (Wi-Fi PASS `270 ms` RTT; 5G FAIL across all 3 `rmnet_data*` IPv6s — carrier UPF firewall)
  - [x] Experiment 3: Unplugged kernel WireGuard (`CONFIG_WIREGUARD=y`, `PersistentKeepalive=0`) (`68.1%` `s2idle` parity; dry-run 148 B -> 92 B handshake `138 ms`; temporary RFC 4941 IPv6 NDP caveat identified)
  - [x] Experiment 4: Disposable `app_process` `TcpSocketKeepalive` hardware offload probe (`onStarted(30s)` in `8–18 ms` under `u:r:shell:s0`, `11.8/min` suspend rate, 1-byte wake in **`88 ms`**; `u:r:ksu:s0` FD-transfer & `TCP_REPAIR` `onDataReceived()` constraints proven)
  - [x] Record measured evidence in `docs/research/wake-on-connect-sleep/2026-12-02-pandora-s2idle-and-wake-validation.md` & update `README.md`
- [ ] **Evidence Gate:** Present measured results to owner and confirm Phase 2 production scope (`tcp-offload` primary vs. optional Wi-Fi `ipv6-wg`, plus cellular 1-slot + boot-time SELinux check) before implementing `ctl/` and `app/` changes

Replaced by: docs/proposals/implemented/2026-12-02-android-mobile-deep-adaptation/proposal.md
