# TailDroid

Canonical domain terminology for `TailDroid`'s runtime boundaries and components. The official product and application display name is `TailDroid`; repository paths, package/module IDs, and CLI names use lowercase `taildroid` (`moe.kmou424.taildroid`, `id=taildroid`, `/data/adb/modules/taildroid`, `/data/adb/taildroid/`, `taildroid-ctl`).

## Runtime boundaries

**Root module**:
The Magisk / KernelSU / APatch module layer shipped by `TailDroid`, containing boot/service orchestration scripts, native binaries for the selected Android ABI, and install-time hooks.
_Avoid_: Magisk zip, shell layer

**Companion app**:
The Android management application (`TailDroid`, `moe.kmou424.taildroid`) that controls `TailDroid`, displays status and diagnostics, handles Taildrop, and configures optional wake-on-connect features.
_Avoid_: Manager APK, TailBridge, reborn app

**Upstream `tailscaled` port**:
The patch-driven Android build of upstream `tailscale.com` (`tailscaled` + `tailscale` CLI) built from pinned upstream source.
_Avoid_: Hacked tailscaled

**Wake Enhancer**:
The optional `TailDroid` subsystem that preserves Android deep sleep (`s2idle` / Suspend-to-RAM) while idle and restores external reachability on demand via kernel-native WireGuard (`CONFIG_WIREGUARD=y`) over reachable IPv6 or a hardware-offloaded TCP wake beacon (`SocketKeepalive`).
_Avoid_: Always-on VPN hack, baseband driver patch

**Unified release package**:
The installable release artifact for one Android ABI (`TailDroid-<version>-<ABI>.apk`) that bundles the Companion app and the Root module payload together.
_Avoid_: Fat zip, split bundle
