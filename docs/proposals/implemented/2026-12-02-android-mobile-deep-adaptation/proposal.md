# Proposal: Android Mobile Deep Adaptation for `tailscaled` and Root Module

Accepted: 2026-12-02
Governing ADRs, Design & Research: [`ADR-0001`](../../../adr/0001-source-built-patch-driven-tailscaled-port.md), [`ADR-0002`](../../../adr/0002-canonical-module-contract-and-zero-polling-lifecycle.md), [`ADR-0004`](../../../adr/0004-clean-room-dual-theme-companion-app.md), [`docs/design/ui-screens.md`](../../../design/ui-screens.md), [`docs/research/wake-on-connect-sleep/2026-12-02-tailscaled-mobile-sleep-and-network-audit.md`](../../../research/wake-on-connect-sleep/2026-12-02-tailscaled-mobile-sleep-and-network-audit.md), [`docs/research/wake-on-connect-sleep/2026-12-02-pandora-s2idle-and-wake-validation.md`](../../../research/wake-on-connect-sleep/2026-12-02-pandora-s2idle-and-wake-validation.md)

## Problem

Hardware validation and two deep source audits of `TailDroid`'s prepared `v1.104.7` `tailscaled` port ([`2026-12-02-tailscaled-mobile-sleep-and-network-audit.md`](../../../research/wake-on-connect-sleep/2026-12-02-tailscaled-mobile-sleep-and-network-audit.md)) established two decisive conclusions:

1. **Stopping `tailscaled` for external-broker `TcpSocketKeepalive` standby (`Option D`) is unsuitable as `TailDroid`'s primary path:** stopping `tailscaled` drops `controlplane` `MapSession` (marking the phone `Offline` in the Tailscale Admin Panel and hiding it from Taildrop target pickers) and requires a custom silent TCP broker plus out-of-band wake triggers.
2. **`tailscaled` itself carries concrete desktop-Linux and unrooted-`VpnService` assumptions that directly degrade Android sleep residency, Wi-Fi↔5G handoff speed, weak-network stability, DNS/Portal/Tethering correctness, and cold-boot reliability:**
   - Two permanent **1 Hz local polling loops** (`feature/portlist` empty ticker even when `CollectServices=false`, and `wireguard-go` `routineHackListener` 1 s zero-byte TUN writes) generated `2,995` thread wakeups (`144` wake episodes, `108` colliding with `android.system.suspend-service`) in a 5-minute unplugged `pandora` trace.
   - `DefaultRouteInterface()` and IPv4-only RTNL rule monitoring miss Android default-network switches when both `wlan0` and `rmnet_data*` hold IPs, stalling `MapSession`/DERP recovery for up to `120 s` and causing `SO_MARK` bypass to be silently skipped on transient lookup failure.
   - Synchronous DNS reconfiguration (up to two sequential `3 s` `dumpsys` calls) blocks UDP `Rebind` on link change; `netcheck` stalls (`8–16 s` observed on `pandora`) on missing v6 targets (`VnetLink`) and unbounded `PortMapper`/`Portal` waits; `CallMeMaybe` and `5m10s` stale candidates fan out aggressively across weak links (`160` UDP Disco packets in 5 min from one LAN peer).
   - Several Android-specific correctness gaps remain across DNS/PeerAPI DoH (Android Exit Node), Kernel MagicDNS/Tethering/Captive Portal scoping, `nat/ts-postrouting` SNAT contracts, 464XLAT (`192.0.0.4/32` candidate leakage and one-way MSS clamping), `portmapper` caching, and cold-boot/Direct Boot supervision.
   - Orphaned hardware probes (`Kernel WireGuard` and `Hardware SocketKeepalive`) remain in `ctl/` and `RuntimeScreen` even though Options B and D are not shipped, causing unnecessary `dumpsys connectivity` invocations when unknown.

## Design Principles

- **Continuous `Online` & zero external broker:** Keep `MapSession`, `Home DERP`, Taildrop reachability, SSH, and direct P2P continuously functional without any external wake broker or manual wake command.
- **Optimize trigger, polling, and recovery logic — never blindly strip useful features:** Keep `portmapper` working on Wi-Fi routers, keep `portlist` functional when `CollectServices` is enabled, keep direct P2P and NAT traversal intact.
- **Evidence-driven gating:** Every sleep, handoff, or resource optimization must be A/B verified on physical hardware (`pandora`) before claiming residency or latency improvements.
- **Zero disruption to active sessions:** Never throttle, rebind unnecessarily, or tear down active SSH, Taildrop, or established Tailnet connections.

## Proposal

Deliver Android mobile deep adaptation across **three independent, verifiable waves**.

### Wave 1 — Sleep Polling Elimination, Uplink Generation Handoff, Bounded `netcheck`/Weak-Net & Capability Cleanup

1. **Eliminate both permanent 1 Hz idle polling loops (`tailscaled/patches/`):**
   - **Event-driven `feature/portlist`:** Update `feature/portlist/portlist.go:111–148` so the poller ticker runs *only* while `CollectServices && !ShieldsUp` is true (stopping the ticker when disabled and waking on NetMap/profile changes). Preserves 100% of Services collection while eliminating 1 Hz idle wakeups.
   - **Same-netns RTNL TUN monitoring in `wireguard-go`:** Patch the vendored/locked `wireguard-go` Linux TUN path (`tun/tun_linux.go:118–164,227–250,757–778`) to add an explicit same-netns event-driven mode (initial link-state snapshot + RTNL up/down/MTU events + overflow resync, preserving `hackListenerClosed` shutdown coordination), removing the 1 s zero-byte `write()` on `tailscale0` while keeping cross-netns fallback intact.
2. **Android Uplink Generation & Fast Wi-Fi↔5G Handoff Recovery (`tailscaled/patches/02-android-netmon-and-netns.patch`, `04-android-dns-and-netstack.patch`, `07-android-taildroid-extension.patch`):**
   - Introduce a per-address-family **Android Uplink Generation** snapshot tracking active default `netId`/routing table, `ifindex`, valid source IPs, CLAT (`v4-rmnet*`) association, and DNS generation; subscribe to both IPv4 and IPv6 RTNL route/rule changes (including `RTM_NEWRULE`/`RTM_DELRULE`) so dual-IP `wlan0`↔`rmnet_data*` switches are always detected immediately.
   - Decouple `linkChange` recovery from slow DNS refreshes: apply the new uplink generation, evict stale `MapSession` connections, run bounded DERP quick-check/reconnect (without requiring IPv4 UDP `Rebind` success first), and trigger UDP `Rebind` **immediately**, while running Android upstream DNS discovery asynchronously via generation-scoped singleflight (dropping stale results from superseded generations and removing duplicate `RecompileDNSConfig` races in `feature/taildroid/ext.go`).
   - Stop calling `DefaultRouteInterface()` inside per-socket `RawConn.Control` (`net/netns/netns_linux.go:56–141`): apply `SO_MARK` (`0x10020000`) deterministically from the cached uplink snapshot for remote/bypass traffic instead of silently skipping the mark and letting sockets leak into table 52.
   - Distinguish `"IPv4 not probed"`, `"DNS missing"`, and `"socket send error"` in `magicsock.updateNetInfo` (`magicsock.go:926–936,1045–1049`) so non-socket-error reports do not cause spurious `Rebind` loops.
3. **Bounded `netcheck` & Weak-Network Disco Restraint (`tailscaled/patches/`):**
   - Fix `net/netcheck/netcheck.go` so missing-address probe failures (e.g., `"VnetLink" has no v6 address`) advance probe-set completion immediately instead of stalling to STUN timeout, and bound `PortMapper.Probe`, Portal hook, and DNS bootstrap within the `GetReport` call budget.
   - Isolate stale public endpoint candidates from superseded uplinks on confirmed uplink generation changes (instead of retaining dead-uplink candidates for `5m10s`), coalesce duplicate `CallMeMaybe` candidate sets over a short dedup window, and use a lightweight Home DERP + 1 fallback STUN refresh for peering without blocking DERP data flow.
4. **Remove Orphaned Hardware Capability Probes (`ctl/`, `app/`, `docs/design/ui-screens.md`):**
   - Remove `kernelWireGuard` and `socketKeepaliveOffload` probes from `ctl/src/report.rs` (`status --json` `capabilities` schema and `capabilities.cache`, eliminating extra `dumpsys connectivity` calls when unknown) and remove the corresponding `Kernel WireGuard` and `Hardware SocketKeepalive` rows from `RuntimeScreen`'s `Device Capabilities` group (keeping `Kernel TUN`, `UID Split Tunneling`, `Live Hot-Reload`, and `IPv6 Global`, plus removing the unused `Standby mode` placeholder row or updating `Session & Standby` cleanly in `RuntimeScreen` and `docs/design/ui-screens.md`).

### Wave 2 — Android DNS, Captive Portal, Exit Node, Tethering, 464XLAT & `portmapper` Precision

1. **Android DNS & Exit Node PeerAPI DoH (`tailscaled/patches/04-android-dns-and-netstack.patch`):**
   - Wire the Android upstream resolver explicitly into `ipn/ipnlocal/peerapi.go:886` so `TailDroid` acting as an Exit Node resolves PeerAPI DoH cleanly on static Android builds.
   - Fix direct UDP DNS racing so retryable failures (`SERVFAIL`/`REFUSED`) never beat valid responses; flush private `UseLastGood` DNS caches (`netcheck` / `controlclient`) on uplink generation changes; allow `dnsproxyd` availability to recover after early init failure; avoid reusing an exhausted context for `getprop` fallback.
2. **Kernel MagicDNS, Captive Portal & Tethering Scoping (`03-android-routing-and-iptables.patch`, `04-android-dns-and-netstack.patch`):**
   - Clarify and enforce consistent scoping between device DNS, Portal validation DNS, tethering (`ap0`/`wlan1`/`rndis0`) DNS, and Tailnet/Exit Node DNS across both `kernel` and `userspace` `DNS_MODE`; exclude tethering interfaces from global `PREROUTING` UDP/TCP 53 DNAT unless explicitly configured, and bound TUN UDP-53 interception before goroutine allocation.
   - Bind TailDroid's `captivedetection` probes to the active Wi-Fi network (excluding `v4-rmnet*`/`ap0`/`rndis0`) and make in-flight probes cancellable when `netcheck` finishes early.
   - Align Android Exit Node / Subnet routing rules (`13001`/`13002`) with the validated per-family uplink table using idempotent updates (never delete-before-add races), and fix `nat/ts-postrouting` (`iptables_runner.go:252–283,405–424`) to match marked forwarding traffic instead of `-i <tun>` in `POSTROUTING` and unconditional `MASQUERADE` when `--snat-subnet-routes=false`.
3. **5G / 464XLAT & Wi-Fi-Preserving `portmapper`:**
   - Keep outbound IPv4-via-CLAT (`v4-rmnet*`) functional while filtering CLAT `192.0.0.4/32` out of advertised peer-reachable LAN endpoint candidates.
   - Replace one-way `mangle/PREROUTING -i <tun> --set-mss 1200` with bidirectional path-aware MSS clamping on `tailscale0` while preserving `1280` minimum IPv6 TUN MTU and DERP fallback.
   - Upgrade `portmapper` (`net/portmapper/portmapper.go`) to cache both positive and negative probe results per uplink generation, skip probing on non-LAN cellular point-to-point links, retain full UPnP/NAT-PMP/PCP support on Wi-Fi, and recover cleanly from transient `/proc/net/route` read errors instead of locking out discovery for the process lifetime.

### Wave 3 — Cold Boot / Direct Boot Resilience & Measured Resource Calibration

1. **Event-Driven Supervisor & Direct Boot Hardening (`ctl/`, `tailscaled/patches/01-android-paths-and-hostinfo.patch`):**
   - Replace the one-shot 180 s `sys.boot_completed` give-up in `ctl/src/supervise.rs` with event-driven boot/readiness handling and bounded exponential backoff restart in the child reaper whenever `daemon.wanted == "running"` and the module is enabled.
   - Surface explicit Direct Boot / unwritable storage status for `/sdcard/Download/Taildrop` before first unlock instead of silent failure; fix Android `stateEncrypted()` (`ipn/store/stores.go:157–222`) to report actual storage encryption state rather than assuming `VpnService` Keystore; add command timeouts to `hostinfo` `getprop` calls and skip irrelevant OpenWRT `mwan3` / IPv6 NAT `modprobe` calls.
   - Coordinate late-arriving DNS and firewall restoration against real kernel rule state (`SetDNS` / split-tunnel / router rules) rather than cached markers alone.
2. **Measured Mobile Memory, Buffer & Offload Calibration:**
   - Measure `smaps`/PSS, Go heap, UDP socket memory/drops, TCP throughput, and high-RTT Taildrop transfers on `pandora` before tuning `magicsock` `7 MiB` UDP buffers, `netstack` `8/6 MiB` TCP buffers, idle forwarded-session keepalive knobs, or `GOOS=android` TUN `BatchSize=1` / GRO/GSO paths.

## Alternatives

- **Option D (`TcpSocketKeepalive` hardware offload + external silent Wake Broker):** Rejected as primary architecture because stopping `tailscaled` drops Tailscale Admin Panel `Online` status (`MapSession` closed), hides the phone from Taildrop pickers, and requires an external custom TCP broker plus manual wake calls.
- **Option B (kernel `CONFIG_WIREGUARD=y` over inbound IPv6):** Rejected because `pandora` Phase 2B proved carrier 5G stateful UPF firewalls drop 100% of unsolicited inbound IPv6 packets.
- **DERP-only wake proxy (stopping `tailscaled` while keeping `/derp` open):** Rejected because disconnecting `MapSession` still drops Admin Panel `Online` status while still waking every `60–65 s` for `FrameKeepAlive`.
- **Blanket feature removal (disabling `portmapper`, `nattraversal`, or forcing DERP-only):** Rejected; degrades Wi-Fi direct P2P traversal and throughput without addressing the actual 1 Hz local polling and handoff root causes.

## Acceptance Criteria

- **Wave 1:**
  - `Online` status stays continuously true in Tailscale Admin Panel and peer lists; Taildrop targets remain visible and transferable; cold inbound `ssh` and `tailscale ping` succeed without pre-warming.
  - Unplugged A/B comparison on `pandora` (`stock` vs Wave 1) verifies elimination of both 1 Hz `portlist` and `wireguard-go` TUN polling wakeups and quantifies real `s2idle` / CPU / `ftrace` reduction.
  - Dual-IP Wi-Fi↔5G handoff test confirms immediate uplink generation switch, DERP/Control Plane recovery without waiting for `120 s` timeouts, and zero `SO_MARK` bypass leaks.
  - `netcheck` completes cleanly within its bounded budget even with missing v6 targets (`VnetLink`); `Device Capabilities` and `status --json` cleanly drop `Kernel WireGuard` and `Hardware SocketKeepalive` with updated tests (`TaildroidCtlParserTest`, Rust `ctl` tests).
- **Wave 2:**
  - Remote peer using Android `TailDroid` as Exit Node resolves PeerAPI DoH (A, AAAA, NXDOMAIN) cleanly.
  - Test matrix across Kernel/Userspace `MagicDNS`, Exit Node (client & server), UID split tunneling, unauthenticated Captive Portal Wi-Fi (with cellular up), Wi-Fi/USB tethering clients, strict Private DNS, and 5G/464XLAT passes without route or DNS leaks.
  - Wi-Fi `portmapper` still establishes router mappings; cellular skips unnecessary LAN probes.
- **Wave 3:**
  - Cold boot (>180 s delay), unexpected `tailscaled` crash recovery (`daemon.wanted=running`), network-less boot followed by connectivity arrival, and Direct Boot pre-unlock Taildrop reporting all pass.
  - Resource/buffer adjustments are backed by before/after `smaps`, throughput, and packet-drop measurements.
- **Release Gate:** Two-pass review (`50-delegation.md`), `just verify release`, and live `emulator-5580` + `pandora` E2E pass.

## Risks

- **Patch maintenance surface against upstream `tailscaled` (`ADR-0001`):** Modifying `wireguard-go` (locked dependency) and core `netmon`/`netcheck`/`magicsock` paths increases rebase effort on upstream Tailscale upgrades. Mitigate by keeping patches modular, small, well-tested, and upstreamable where practical.
- **Android OEM routing/tethering variance:** `ip rule` priorities and tethering offload paths vary across HyperOS, Pixel/AOSP, and ColorOS. Mitigate by deriving active uplink tables dynamically from netlink/system state rather than hardcoding OEM table numbers, and verifying on both `emulator-5580` (AOSP) and `pandora` (HyperOS 4).
- **Over-aggressive weak-network throttling:** Cutting probes too far can slow P2P upgrade or delay recovery on lossy 5G. Mitigate by preserving DERP fallback and validating cold inbound + direct P2P upgrade latency after every change.

## Checklist

- [x] Owner reviews and approves this 3-wave proposal and accompanying research report ([`2026-12-02-tailscaled-mobile-sleep-and-network-audit.md`](../../../research/wake-on-connect-sleep/2026-12-02-tailscaled-mobile-sleep-and-network-audit.md))
- [x] **Wave 1 (Sleep Polling, Handoff Generation, Bounded `netcheck`, Capability Cleanup):**
  - [x] Slice 1A (`tailscaled/`): Event-driven `feature/portlist` + same-netns RTNL TUN mode in `wireguard-go` (eliminate both 1 Hz loops)
  - [x] Slice 1B (`tailscaled/`): Android Uplink Generation (`netmon` IPv4/IPv6 RTNL + `RTM_NEWRULE`), deterministic `SO_MARK`, async singleflight DNS decoupled from `Rebind`, non-IPv4-gated DERP quick-check, `noV4Send` split
  - [x] Slice 1C (`tailscaled/`): Bounded `netcheck` (`VnetLink` no-v6 probe convergence + budgeted mapper/portal/DNS) & weak-net Disco candidate isolation / `CallMeMaybe` dedup
  - [x] Slice 1D (`ctl/`, `app/`, `docs/`): Remove orphaned `Kernel WireGuard` & `Hardware SocketKeepalive` probes from `ctl` and Companion `Device Capabilities` + sync tests & `docs/design/ui-screens.md`
  - [x] Wave 1 Verification: Unplugged A/B on `pandora` + Wi-Fi↔5G dual-IP handoff test + `just verify release`
- [x] **Wave 2 (DNS/PeerAPI DoH, Portal/Tethering Scope, 464XLAT, `portmapper`):**
  - [x] Slice 2A (`tailscaled/`): Android Exit Node PeerAPI DoH upstream resolver, DNS racing error filter, private `dnscache` flush on handoff, recoverable `dnsproxyd`
  - [x] Slice 2B (`tailscaled/`): Kernel/Userspace DNS & Portal/Tethering scoping, cancellable Wi-Fi-bound `captivedetection`, idempotent `13001`/`13002` forwarding rules, `nat/ts-postrouting` SNAT fix
  - [x] Slice 2C (`tailscaled/`): 464XLAT `192.0.0.4/32` candidate filtering + bidirectional MSS clamping + generation-scoped Wi-Fi-preserving `portmapper`
  - [x] Wave 2 Verification: Portal/Tethering/Exit Node/464XLAT unit + live verification + `just verify release`
- [x] **Wave 3 (Cold Boot / Direct Boot & Measured Resource Calibration):**
  - [x] Slice 3A (`ctl/`, `tailscaled/`): Event-driven boot & reaper backoff, Direct Boot Taildrop status, honest `stateEncrypted()`, `hostinfo` timeouts, skip `mwan3`/`modprobe`, rule-generation verification
  - [x] Slice 3B (`tailscaled/`): Measured `smaps`/heap/buffer/GRO calibration on `pandora` (measured `22.2 MiB` PSS; buffer reduction intentionally skipped)
  - [x] Final two-pass review, `just verify release`, live E2E, doc sync, archive proposal

## Result

Shipped in `TailDroid v1.0.0` (commits `b281fb6`..`b1ab8af`):

- **Wave 1 & Wave 2 (`tailscaled/patches/08-android-mobile-sleep-and-handoff.patch`, `09-android-dns-portal-tethering-and-464xlat.patch`):** Eliminated both 1 Hz idle polling loops (`feature/portlist` event-driven; `net/tstun/tun_android.go` same-netns RTNL TUN with `TUNSETIFF` + `O_NONBLOCK` before `os.NewFile` netpoller registration), added dual-stack RTNL uplink generation handoff, deterministic `SO_MARK` (including physical UDP DNS forwarder bypass), raw wire-format `androiddns` (`dnsproxyd` `resnsend`) PeerAPI DoH primary path with raw wire fallback, `netcheck` missing-v6 convergence and generation-scoped commit, isolated `dnscache` resolver rotation, wildcard tethering exclusions, `mangle/ts-forward` + `mangle/ts-postrouting` bidirectional PMTU MSS clamping, idempotent `13001`/`13002` rules + standalone `--cleanup` policy-rule removal, 464XLAT `192.0.0.4/32` candidate filtering, Wi-Fi-preserving generation-scoped `portmapper`, and removed orphaned `Kernel WireGuard` / `Hardware SocketKeepalive` / `Standby mode` probes from `ctl/`, `app/`, and `docs/design/ui-screens.md`.
- **Wave 3A (`ctl/src/supervise.rs`, `report.rs`, `daemon.rs`, `sys.rs`):** Removed the 180 s boot wait cutoff, added bounded crash recovery with Linux `pidfd_open` supervision for externally started/restarted daemons, added 2 s timeouts to `getprop sys.boot_completed` probes, enforced real Taildrop storage writability across all runtime probe branches, and bound `build_tailscale.py verify` metadata to the current patch input fingerprint.
- **Verification & Wave 3B decision:** Aggregate two-pass review completed with all confirmed findings fixed; `just verify release` passed; live Android 17 verification passed on `emulator-5580` (`netcheck 0.58 s`, MagicDNS without loop, `pidfd` `kill -9` auto-recovery, `--cleanup` rule clearing, clean 4-row `Device Capabilities` UI) and physical `pandora` (`0.30 s` `netcheck`, Wi-Fi `portmap=UMC`, owner-verified immediate Wi-Fi↔cellular handoff, and 5-minute unplugged idle attribution showing `50 ms` CPU, `syscw -93.4%`, `syscr -77.0%`, `ftrace` wakeups `-81.6%`, `0` outbound Control/DERP segments, `0` log lines, and `22.2 MiB` PSS — confirming socket buffer reductions in Slice 3B are unnecessary). See [`2026-12-02-pandora-post-adaptation-sleep-validation.md`](../../../research/wake-on-connect-sleep/2026-12-02-pandora-post-adaptation-sleep-validation.md).
