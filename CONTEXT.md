# taildroid

Canonical domain terminology for `taildroid`'s runtime boundaries and components.

## Runtime boundaries

**Root module**:
The Magisk / KernelSU / APatch module layer shipped by `taildroid`, containing boot/service orchestration scripts, compiled Android ARM64 binaries, and install-time hooks.
_Avoid_: Magisk zip, shell layer

**Companion app**:
The Android management application that controls `taildroid`, displays status and diagnostics, handles Taildrop, and configures optional wake-on-connect features.
_Avoid_: Manager APK, TailBridge, reborn app

**Upstream `tailscaled` port**:
The patch-driven Android build of upstream `tailscale.com` (`tailscaled` + `tailscale` CLI) built from pinned upstream source.
_Avoid_: Hacked tailscaled

**Wake Enhancer**:
The optional `taildroid` subsystem that preserves Android deep sleep (`s2idle` / Suspend-to-RAM) while idle and restores external reachability on demand via kernel-native WireGuard (`CONFIG_WIREGUARD=y`) over reachable IPv6 or a hardware-offloaded TCP wake beacon (`SocketKeepalive`).
_Avoid_: Always-on VPN hack, baseband driver patch

**Unified release package**:
The single installable release artifact that bundles the Companion app and the Root module payload together.
_Avoid_: Fat zip, split bundle
