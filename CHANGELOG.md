# Changelog

All notable changes to **TailDroid** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.1.0] - 2026-12-18

### Added

- Download the APK matching your device's primary ABI. Run `adb shell getprop ro.product.cpu.abi` and choose `TailDroid-1.1.0-arm64-v8a.apk`, `TailDroid-1.1.0-x86_64.apk` or `TailDroid-1.1.0-armeabi-v7a.apk` (32-bit ARMv7). Each APK includes the Companion app and Root module. Its `.sha256` and `.idsig` files are verification sidecars. The module installer rejects mismatched devices.
- Select Traditional Chinese in either Companion theme or follow the system language.

### Changed

- Show the dashboard machine name in Peers and distinguish the reported hostname in Peer Detail.
- Upgrade the Android Tailscale core to `v1.106.7`.

## [1.0.0] - 2026-12-02

Initial stable release of **TailDroid** — a source-built Tailscale Root module (`v1.104.7`) and clean-room dual-theme Companion app packaged as a single signed, 16 KB aligned ARM64 2-in-1 APK for KernelSU, Magisk, and APatch.

### Added

- **Unified 2-in-1 Release Package (`TailDroid-1.0.0.apk`):** Single signed `arm64-v8a` APK that installs as the Companion app (`moe.kmou424.taildroid`) and flashes directly in KernelSU, Magisk, or APatch as a Root module (`/data/adb/modules/taildroid`), with 16 KB ELF and `zipalign` verification plus APK Signature Scheme v1–v4 verification.
- **Patch-Driven Upstream `tailscaled` Android Port (`v1.104.7`):** Reproducible, checksum-verified upstream build with declarative build-tag transforms and 9 topical Android patches compiling a single multicall `arm64-v8a` binary (`tailscaled` + `tailscale` CLI).
- **Android Mobile Sleep & Network Deep Adaptation:**
  - Eliminated both permanent 1 Hz idle polling loops (`feature/portlist` converted to event-driven on `CollectServices`/`ShieldsUp`; same-netns RTNL `androidTUN` replacing `wireguard-go` 1 s zero-byte TUN polling), reducing idle `tailscaled` overhead to ~50 ms CPU per 5 minutes while staying continuously `Online` on Control Plane and Home DERP.
  - Added dual-stack IPv4/IPv6 RTNL (`RTM_NEWRULE`/`RTM_DELRULE`) uplink generation handoff, deterministic `SO_MARK` bypass (including physical UDP DNS forwarding), async generation-scoped DNS discovery decoupled from UDP `Rebind`, bounded `netcheck` with immediate missing-v6 probe convergence, stale-uplink endpoint isolation, and `CallMeMaybe` burst deduplication.
  - Wired raw wire-format `androiddns` (`dnsproxyd` `resnsend`) into Exit Node PeerAPI DoH to respect Android strict Private DNS and preserve `NOERROR`/NODATA and all record types, with raw wire forwarding fallback.
  - Scoped Android MagicDNS firewall rules with wildcard tethering interface exclusions (`ap+`, `swlan+`, `rndis+`, `ncm+`, `usb+`, `bt-pan`), Wi-Fi-bound cancellable captive portal detection, idempotent `13001`/`13002` forwarding rules with `--cleanup` removal, mark-based `nat/ts-postrouting` SNAT, bidirectional PMTU MSS clamping (`mangle/ts-forward` + `mangle/ts-postrouting`), 464XLAT `192.0.0.4/32` candidate filtering, and Wi-Fi-preserving generation-scoped `portmapper`.
- **Event-Driven Rust Root Control Runtime (`taildroid-ctl`):** Static `aarch64-unknown-linux-musl` binary featuring zero-polling `inotify` + `pidfd_open` supervision, unbounded cold-boot readiness wait with bounded `getprop` probe timeouts, capped exponential crash recovery backoff (including externally started/restarted daemons), UID split tunneling (`ip rule uidrange`), live LocalAPI Taildrop hot-reload with real Direct Boot storage writability checks, and structured local-timezone logs.
- **Clean-Room Dual-Theme Companion App:** Runtime switchable **Miuix** (HyperOS-native) and **Material 3 Expressive** themes covering Overview dashboard, Peers list & live ping charts, Taildrop send/receive/Android share overlay & notifications, Exit Node & Subnet routing, decoupled Kernel/Userspace TUN and MagicDNS configuration, per-app split tunneling, Netcheck, environment readiness diagnostics, formatted log viewer, in-app module updater, and Quick Settings tile.
- **Automated CI & Release Pipeline:** GitHub Actions workflows for continuous verification (`ci.yml`) and signed 2-in-1 GitHub Releases (`release.yml`) with standard changelog publishing and SHA-256 checksums.

[1.1.0]: https://github.com/kmou424/TailDroid/releases/tag/v1.1.0
[1.0.0]: https://github.com/kmou424/TailDroid/releases/tag/v1.0.0
