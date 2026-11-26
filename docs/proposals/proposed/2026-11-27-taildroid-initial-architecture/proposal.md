# Proposal: `taildroid` Initial Architecture

## Problem

Running Tailscale as a root module on modern Android devices (KernelSU / Magisk / APatch on Android 15–17) currently faces three practical issues across existing community solutions:

1. **Unreproducible upstream patching:** Existing forks couple monolithic patches with opaque prebuilt artifacts, making upstream Tailscale upgrades hard to audit and rebase.
2. **Standby battery drain:** Always-on `tailscaled` keeps a persistent TLS/TCP DERP connection where the remote DERP server emits `FrameKeepAlive` frames every ~60 seconds, alongside wrapper-script polling and periodic Go probes, preventing sustained `s2idle` / Suspend-to-RAM residency.
3. **Fragmented lifecycle:** Root module scripts and management GUI live in separate repositories with mismatched paths, CLI hooks, and Taildrop contracts.

Underlying evidence lives in `2026-11-26-tailscale-android-sleep-and-wake-on-connect.md` and `2026-11-26-tailscaled-android-port-and-gui-baseline.md`.

## Proposal

Build `taildroid` as a single source-built repository integrating three layers into one unified release package:

1. **Patch-driven upstream `tailscaled` port (`tailscale-port/`):**
   - Pin upstream `tailscale.com` by tag, commit SHA, and archive checksum; maintain small, topical Android patches (build tags, interface enumeration, Android paths/certs, policy routing/`SO_MARK`/`iptables`, DNS/netstack, optional Taildrop/SSH) and build `aarch64-linux-android` `tailscaled` and `tailscale` from source.
2. **Root module runtime and optional Wake Enhancer (`module/`):**
   - Event-driven root module lifecycle (`customize.sh`, `post-fs-data.sh` / `service.sh`, `inotifyd` / lockfile supervision) supporting KernelSU, Magisk, and APatch.
   - Optional **Wake Enhancer** for zero-heartbeat standby and inbound wake-on-connect:
     - **Primary path:** Kernel-native `CONFIG_WIREGUARD=y` over reachable IPv6 with `PersistentKeepalive = 0` and event-driven address sync.
     - **CGNAT fallback:** Hardware-offloaded TCP wake beacon (`ConnectivityManager.createSocketKeepalive` / `TcpKeepalivePacketData`) waking the AP on a broker-authenticated byte and starting `tailscaled` or WireGuard on demand.
3. **Companion app (`app/`):**
   - Adapt the Kotlin / Jetpack Compose / Material 3 / `libsu` baseline audited in `2026-11-26-tailscaled-android-port-and-gui-baseline.md` (with proper upstream acknowledgement and AGPL-3.0 compliance) against `taildroid`'s canonical module contract, adding controls and diagnostics for the optional Wake Enhancer.
4. **Unified packaging (`scripts/` + `justfile`):**
   - Assemble the Companion APK and Root module payload together into one installable release artifact with automated ELF/alignment and unit-test verification.

## Alternatives

- **Fork `tailscaled-reborn` directly:** Rejected because decoupling its monolithic patches, polling shell wrappers, and `TailBridge.apk` carries more maintenance baggage than starting clean.
- **Patch `tailscaled` client timers alone for deep sleep:** Rejected because upstream DERP servers still transmit `FrameKeepAlive` every ~60 seconds, waking the radio RX path regardless of client timers.
- **Use Android UDP 4500 NAT-T offload with kernel WireGuard:** Rejected because AOSP `NattKeepalivePacketData` binds IPv4 port `4500` to an `IpSecManager.UdpEncapsulationSocket`, which kernel WireGuard's UDP socket cannot share.

## Open Decisions Before Acceptance

1. **Packaging format:** Single 2-in-1 signed APK (APK + flashable root module, like Sakiko) vs. a flashable module ZIP embedding the built Companion APK.
2. **License boundary:** `ArchChen1/Magisk-Tailscaled-GUI` uses `AGPL-3.0`; confirm whole-repo `AGPL-3.0` vs. per-directory licensing (`AGPL-3.0` for `app/`).
3. **Initial ADRs to approve once accepted:** canonical module/app contract and Wake Enhancer scope boundary.

## Acceptance Criteria

- A single documented build command fetches/verifies pinned upstream Tailscale source, applies topical patches, builds ARM64 `tailscaled` + `tailscale` and the Companion APK, and emits a verified unified release package.
- Installing the unified package on a rooted ARM64 Android 16/17 device brings up `tailscaled` cleanly with full Companion app control and Taildrop support.
- With the optional Wake Enhancer enabled while idle, an unplugged device records clean `s2idle` residency (`/sys/power/suspend_stats/success`, `wakeup_count`) and wakes on an external inbound connection.

## Risks

- **Upstream Tailscale rebase churn:** Mitigated by keeping patches small, topical, and checked by an automated patch-apply script.
- **Carrier IPv6 inbound filtering:** Mitigated by validating Wi-Fi and cellular IPv6 inbound reachability first and keeping the hardware TCP offload wake beacon as CGNAT fallback.
- **Privileged `SocketKeepalive` firmware behavior:** Requires isolated on-device verification (`PACKET_KEEPALIVE_OFFLOAD` + zero periodic AP wakeups under `onStarted`) before adopting Option D.
- **Upstream GUI code audit:** Importing `Magisk-Tailscaled-GUI` requires auditing root-shell command quoting, error handling, and service lifecycles.

## Checklist

- [ ] Resolve open decisions (packaging format, licensing boundary, initial ADRs) and stamp `Accepted: YYYY-MM-DD`
- [ ] Phase 1: Establish `tailscale-port/` manifest, topical Android patches, and ARM64 Go build
- [ ] Phase 2: Build event-driven Root module runtime (`module/`) and unified packaging pipeline (`scripts/` + `justfile`)
- [ ] Phase 3: Import, audit, rebrand, and adapt the Companion app into `app/` against `taildroid`'s contract
- [ ] Phase 4: Run unplugged `s2idle` wake experiments and implement optional Wake Enhancer + Companion UI
