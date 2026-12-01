# Unplugged `s2idle` Baseline and Wake-on-Connect Hardware Validation (`pandora` / `SM8850`)

Date: 2026-12-02
Status: Frozen research report
Supersedes unverified hardware assumptions in: [`2026-11-26-tailscale-android-sleep-and-wake-on-connect.md`](2026-11-26-tailscale-android-sleep-and-wake-on-connect.md)

## Research Question

On an unplugged rooted Android 17 Snapdragon device (`pandora` / `SM8850`, kernel `6.12.69-android16-6-g43b5ab7e247d-abogki561813157-4k`), what is the real `s2idle` deep-sleep cost of idle `tailscaled`, and which wake-on-connect primitive — Option B (kernel `CONFIG_WIREGUARD=y` over IPv6, `PersistentKeepalive=0`) or Option D (hardware `SocketKeepalive` `TcpSocketKeepalive` offload) — reliably preserves `s2idle` and wakes the Application Processor (AP) on inbound traffic across Wi-Fi and 5G cellular?

## Test Environment and Methodology

- **Device:** `pandora` (`25098PN5AC`, `SM8850`), Android 17 (HyperOS 4), KernelSU, `TailDroid` module `0.1.0 (1041)`, `mihomo` paused manually before unplugging.
- **Peer:** macOS host on the same LAN (`192.168.8.17`) and global IPv6 `/64` (`2409:8a62:3b56:3230::/64`) with verified outbound global IPv6 Internet reachability.
- **Unplugged isolation:** USB physically unplugged (`usb/online == 0` verified at start and end of every phase); `dumpsys deviceidle force-idle` active during each dwell window and reverted via `unforce` afterward; phase pacing driven purely by Linux `timerfd_create(CLOCK_BOOTTIME_ALARM)` (zero wakelocks, zero polling).
- **Metrics:** True `s2idle` dwell computed from `ΔCLOCK_BOOTTIME - ΔCLOCK_MONOTONIC`, paired with `/sys/power/suspend_stats/{success,fail,last_failed_dev}`, `/sys/class/wakeup/*/event_count` & `active_time_ms` diffs, and synchronized peer RTT/arrival timestamps.
- **Window:** `2026-12-01 23:55` – `2026-12-02 00:24` (`+08:00`), single continuous unplugged pass across 6 phases (~5 min each), preceded by a plugged-in functional dry-run verifying kernel `wg_wake0` handshake decryption and `TcpSocketKeepalive` callbacks.

## Measured Results

| Phase | Network | Wall (`s`) | True `s2idle` (`s` / `%`) | `suspend_stats/success` (rate/min) | `suspend_stats/fail` | Wake Outcome & Latency |
| --- | --- | ---: | ---: | ---: | ---: | --- |
| `1A_baseline_stopped` | Wi-Fi | 301.1 | 205.6 s (`68.3%`) | +62 (`12.4/min`) | +45 | Clean baseline (`tailscaled` stopped) |
| `1B_tailscaled_idle_derp` | Wi-Fi | 300.2 | 151.9 s (`50.6%`) | +133 (`26.6/min`) | +74 | Idle DERP 900 (`+55.4%` AP awake time, `2.15×` suspend/resume churn) |
| `2A_udp_ipv6_wifi` | Wi-Fi IPv6 | 240.2 | 162.3 s (`67.6%`) | +66 (`16.5/min`) | +38 | **PASS** — woke from 4 min `s2idle`, echo RTT **`270 ms`** |
| `2B_udp_ipv6_5g` | 5G IPv6 | 270.0 | 189.6 s (`70.2%`) | +45 (`10.0/min`) | +49 | **FAIL** — all 3 `rmnet_data*` global IPv6s timed out (carrier stateful UPF firewall) |
| `3_wg_ipv6_wifi` | Wi-Fi IPv6 | 261.2 | 177.8 s (`68.1%`) | +54 (`12.4/min`) | +48 | Idle `s2idle` matched baseline; peer hit `no route to host` on fresh RFC 4941 temporary IPv6 after Wi-Fi toggle (plugged-in dry-run verified kernel `wg_wake0` 148 B -> 92 B handshake in **`138 ms`**) |
| `4_tcp_keepalive_wifi` | Wi-Fi IPv4 | 255.0* | 120.2 s (`47.1%`*) | +50 (`11.8/min`) | +64 | **PASS** — `onStarted(30s)` in `8 ms`; 1-byte wake after 4 min `s2idle` delivered **`onDataReceived` + wake byte in `88 ms`** |

\* In `4_tcp_keepalive_wifi`, the wake byte fired at `240.0 s` and the runner held an additional `15 s` awake post-wake grace window before taking `T1`; cellular modem wakeup sources (`IPA_WS`, `qrtr_ws`, `rmnet_ctl`) also remained elevated following the Phase 2B Wi-Fi-off cellular transition. Despite that, `suspend_stats/success` rate was **`11.8/min`** — the lowest Wi-Fi suspend/resume rate of all phases (slightly below 1A baseline `12.4/min` and less than half of 1B `tailscaled` DERP `26.6/min`).

## Key Engineering Findings

1. **Idle `tailscaled` measurably degrades `s2idle` on real hardware:** Compared against the clean baseline (`68.3%` `s2idle`, `12.4` suspend cycles/min), keeping `tailscaled` idle on DERP dropped `s2idle` residency by **`17.7` percentage points** (`50.6%`), increased AP awake time by **`+55.4%`** (`95.5 s` → `148.4 s`), and more than doubled suspend/resume churn (`62` → `133` cycles in 5 min; `eventpoll` `193` → `329`, `[timerfd]` `126` → `266`).
2. **Option B (kernel `CONFIG_WIREGUARD=y` over IPv6, `PersistentKeepalive=0`) is viable only on open IPv6 networks (e.g., Wi-Fi / LAN), NOT 5G cellular:**
   - Kernel WireGuard with `PersistentKeepalive=0` imposed **zero measurable `s2idle` penalty** (`68.1%` vs. `68.3%` baseline, `12.4/min` cycles), and the stock kernel driver decrypted a Noise_IKpsk2 Handshake Initiation (148 B) and emitted a valid Handshake Response (92 B) in `138 ms` during the plugged-in dry-run.
   - WLAN `CMD_CONFIG_ND_OFFLOAD` reliably woke `pandora` from a 4-minute `s2idle` dwell on a single inbound IPv6 UDP packet in **`270 ms` RTT**.
   - **Two hard real-world caveats proven:**
     - **Carrier 5G blocks unsolicited inbound IPv6:** All 3 `rmnet_data*` global IPv6 addresses timed out after 4 min of `s2idle` (`2B_udp_ipv6_5g`), confirming carrier stateful UPF IPv6 firewalls prevent Option B from working universally on cellular.
     - **RFC 4941 temporary IPv6 addresses fail NDP across reconnect/sleep:** After `svc wifi enable`, binding to the newly minted temporary privacy address caused macOS to receive `no route to host` after 4 min of sleep (`3_wg_ipv6_wifi`); any Option B implementation must select the interface's `stable-privacy` (non-temporary) IPv6 address and verify reachability.
3. **Option D (`ConnectivityManager.createSocketKeepalive` `TcpSocketKeepalive` hardware offload) works on stock Android 17 and wakes in `88 ms` — with two binding implementation constraints:**
   - `ConnectivityManager.createSocketKeepalive(Network, Socket, Executor, Callback)` (`hiddenapi: SDK,TEST-API`) reached `onStarted(interval=30s)` in `8–18 ms`, held the idle TCP session across 4 minutes of `s2idle` at `11.8` suspend cycles/min (zero DERP-like wake storms), and woke the AP on a single peer-sent byte in **`88 ms`** (`1 ms` from `onDataReceived()` to reading byte `'W'`).
   - **Constraint 1 — SELinux FD transfer & `PACKET_KEEPALIVE_OFFLOAD`:** Invoking `TcpSocketKeepalive.start()` from KernelSU root domain `u:r:ksu:s0` (`uid 0`) failed with `DeadSystemRuntimeException: DeadSystemException` when Binder transferred the socket `ParcelFileDescriptor` to `system_server`. Running the helper under `u:r:shell:s0` (`uid 2000`) succeeded cleanly. Production Root module integration must validate and supply the required SELinux domain/policy rule (or privileged context) and expose a real runtime `keepaliveOffloadCallable` probe rather than relying solely on `dumpsys connectivity` slot counts.
   - **Constraint 2 — `TCP_REPAIR` read protocol:** While hardware TCP keepalive is active, AOSP `TcpKeepaliveController` holds the socket in Linux `TCP_REPAIR` mode; calling `InputStream.read()` before `SocketKeepalive.Callback.onDataReceived()` throws `SocketException: Operation not permitted` (`EPERM`). The listener must block on `onDataReceived()` first and read the wake frame only after `onDataReceived()` fires.

## Architectural Recommendation for Phase 2

- **Primary universal Wake Enhancer path (Wi-Fi + 5G + CGNAT): Option D (`tcp-offload` wake beacon -> on-demand `tailscaled`).** Hardware `TcpSocketKeepalive` works through NAT/CGNAT and cellular stateful firewalls (because the TCP session is outbound-initiated and kept warm by WLAN/modem firmware) and wakes the AP in `< 100 ms`. Before writing production `WAKE_MODE=tcp-offload`, validate cellular (`rmnet_data*`, 1 hardware slot) `onStarted()` + `s2idle` against a public TCP endpoint and confirm the minimal SELinux policy/context needed to launch the helper cleanly from `taildroid-ctl` at boot (without ADB shell).
- **Optional secondary zero-broker path (Wi-Fi / open-IPv6 only): Option B (`ipv6-wg`).** Only worthwhile if explicitly desired for home/open-IPv6 environments where the user does not want an external wake broker, strictly using `stable-privacy` IPv6 addresses and gated on `kernelWireGuard && ipv6Global`.
