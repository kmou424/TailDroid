<div align="center">
  <img src="docs/assets/icon.svg" width="96" height="96" alt="TailDroid logo">

  # TailDroid

  *Yet another rootful, full-featured Tailscale client for Android.*

  [![CI](https://img.shields.io/github/actions/workflow/status/kmou424/TailDroid/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/kmou424/TailDroid/actions/workflows/ci.yml)
  [![Release](https://img.shields.io/github/v/release/kmou424/TailDroid?style=flat-square)](https://github.com/kmou424/TailDroid/releases)
  [![Android](https://img.shields.io/badge/Android-12%E2%80%9317-3DDC84?style=flat-square&logo=android&logoColor=white)](#requirements)
  [![License](https://img.shields.io/badge/License-PolyForm--Noncommercial--1.0.0-blue?style=flat-square)](LICENSE)

  **English** · [简体中文](README_zh.md)

  [Features](#features) · [Requirements](#requirements) · [Installation](#installation) · [CLI](#cli) · [Building](#building-from-source)
</div>

---

TailDroid runs a mobile-adapted `tailscaled` build directly on rooted Android without using `VpnService`, paired with a Rust control binary and a Companion app.

## Features

- **Root-level networking without `VpnService`** — Routes Tailnet traffic through kernel TUN (`tailscale0`) and Linux policy rules (`ip rule`), with independent Kernel/Userspace toggles for Tailnet and MagicDNS, per-app UID split tunneling, and coexistence with root TPROXY proxies.
- **Android mobile adaptation for `tailscaled`** — Built from pinned upstream `tailscaled` source with Android-specific changes: event-driven `portlist` and RTNL TUN link monitoring instead of 1 Hz idle polling, dual-stack Wi-Fi / cellular uplink handoff, 464XLAT endpoint filtering, raw `dnsproxyd` forwarding for Exit Node DoH (respecting Private DNS), tethering DNS exclusions, and Wi-Fi `portmapper` support.
- **Event-driven Rust controller (`taildroid-ctl`)** — A static Rust binary using Linux `inotify` and `pidfd` to supervise `tailscaled`, wait for boot completion, restart on crashes with backoff, and apply LocalAPI config updates without shell polling.
- **Dual-theme Companion app** — Supports **Miuix** and **Material 3** themes at runtime for managing peers, Exit Nodes, subnet routes, latency checks, Taildrop (auto-receive and Android Share), diagnostics, logs, and a Quick Settings tile.
- **2-in-1 package** — Packaged as a single APK that can be flashed in KernelSU, Magisk, or APatch to install both the Root module and Companion app together, with in-app module updates for subsequent releases.

## Requirements

- Rooted `arm64-v8a`, `x86_64` or `armeabi-v7a` device on **Android 12–17** (SDK 31–37)
- **KernelSU**, **Magisk**, or **APatch**

> [!NOTE]
> Running alongside a root TPROXY core such as `mihomo`? See the [TPROXY coexistence guide](docs/guides/tproxy-coexistence.md) for routing setup notes.

## Installation

1. Run `adb shell getprop ro.product.cpu.abi` and download the matching `TailDroid-<version>-<ABI>.apk` from [GitHub Releases](https://github.com/kmou424/TailDroid/releases).
2. Flash the APK as a module in **KernelSU**, **Magisk**, or **APatch** to install both the Root module and the Companion app.
3. Reboot once, open **TailDroid**, grant root access, and sign in to your Tailnet.

> [!TIP]
> For subsequent releases, you can either flash the new APK again or install it as a regular APK and apply the bundled Root module update from **Settings → Daemon & Status**.

## CLI

`taildroid-ctl` is the root CLI for daemon control, configuration, and diagnostics:

```sh
taildroid-ctl status --json          # Daemon state, capabilities, and active config
taildroid-ctl doctor --json          # Environment readiness check
taildroid-ctl start | stop | restart # Supervised lifecycle control
taildroid-ctl config get [KEY]       # Read runtime.conf
taildroid-ctl config set KEY VALUE   # Validate and apply config changes
taildroid-ctl split-tunnel sync      # Reconcile per-app UID routing rules
taildroid-ctl logs daemon --lines 200
```

## Building from Source

Requires **Go 1.27+**, **Rust 1.100+** (`aarch64-unknown-linux-musl`, `x86_64-unknown-linux-musl`, `armv7-unknown-linux-musleabi`, `mold`, `clang`), **JDK 21**, **Android SDK** (`platforms;android-37.2`, `build-tools;36.1.0`, `ndk;30.0.16248370`), **Python 3**, **just**, and **shellcheck**.

```bash
just test            # Run Rust, Python, and Kotlin unit tests + ktlint
just verify debug    # Build and verify the debug 2-in-1 APK
just verify release  # Build, sign, and verify the release 2-in-1 APK
```

> [!IMPORTANT]
> Release builds require full Git history (`git fetch --unshallow` on shallow clones) and a local `app/keystore.properties` (`keystore.path`, `keystore.password`, `key.alias`, `key.password`). See [docs/README.md](docs/README.md) for architecture docs, ADRs, and hardware validation notes.
