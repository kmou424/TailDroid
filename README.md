# TailDroid

Root-level Tailscale module and clean-room dual-theme Companion app for rooted ARM64 Android devices (KernelSU / Magisk / APatch, Android 12–17 / SDK 31–37).

## Highlights

- **Single unified 2-in-1 release package (`TailDroid-<version>.apk`):** One signed, 16 KB aligned `arm64-v8a` APK that can be flashed directly in KernelSU / Magisk / APatch as a Root module and installed as the Companion app (`moe.kmou424.taildroid`).
- **Source-built, patch-driven `tailscaled` Android port (`v1.104.7`):** Checksum-verified upstream source with declarative build-tag transforms and topical Android mobile patches — eliminating 1 Hz idle polling (`portlist` and same-netns RTNL TUN), dual-stack Wi-Fi/5G uplink generation handoff, deterministic `SO_MARK` bypass, bounded `netcheck`, raw wire-format `dnsproxyd` PeerAPI DoH for Exit Node mode, wildcard tethering exclusions, bidirectional PMTU MSS clamping, 464XLAT filtering, and Wi-Fi-preserving `portmapper`.
- **Event-driven Rust control runtime (`taildroid-ctl`):** Static 16 KB aligned `aarch64-unknown-linux-musl` binary using Linux `inotify` and `pidfd_open` supervision with capped crash recovery backoff, UID split tunneling (`ip rule uidrange`), live LocalAPI Taildrop hot-reload, and structured local-timezone logs.
- **Dual-theme Companion app:** Switch at runtime between **Miuix** (HyperOS-native) and **Material 3 Expressive** themes with full overview, peers & live ping charts, Taildrop send/receive/share overlay, Exit Node & Subnet routing, decoupled Kernel/Userspace TUN and MagicDNS controls, per-app split tunneling, diagnostics, log viewer, and Quick Settings tile.

## Installation

Download `TailDroid-<version>.apk` from [GitHub Releases](https://github.com/kmou424/TailDroid/releases):

1. Flash `TailDroid-<version>.apk` in KernelSU, Magisk, or APatch (installs the Root module to `/data/adb/modules/taildroid` and installs/updates the Companion app).
2. Reboot once (or update directly from **Settings → Daemon & Status** inside the Companion app).
3. Open **TailDroid**, grant root access, and sign in to your Tailnet.

## Building from Source

Requirements: Go `1.27.4`, Rust (`1.100+` with `aarch64-unknown-linux-musl`, `rustfmt`, `clippy`, `mold`), JDK 21, Android SDK (`platforms;android-37.2`, `build-tools;36.1.0`), Python 3, `just`, and `shellcheck`.

```bash
# Run all unit tests (Rust, Python, Kotlin JVM + ktlint)
just test

# Build and verify the debug 2-in-1 APK
just verify debug

# Build, sign, and verify the release 2-in-1 APK (requires app/keystore.properties)
just verify release
```

## Documentation & License

- Project documentation map: [docs/README.md](docs/README.md)
- Changelog: [CHANGELOG.md](CHANGELOG.md)
- License: [PolyForm-Noncommercial-1.0.0](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
