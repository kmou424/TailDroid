# Sub-Proposal 02: Event-Driven Root Module Runtime and 2-in-1 Unified Packaging

Parent proposal: [proposal.md](proposal.md)

## Scope

Implement the KernelSU / Magisk / APatch **Root module** runtime (`module/`) and the **Unified release package** pipeline (`scripts/` + `justfile`) producing a single signed 2-in-1 `arm64-v8a` APK.

### 1. Canonical Filesystem & Control Contract

All runtime components (`module/`, `tailscaled/`, and `app/`) bind to one immutable path layout:

- **Module installation directory** (`/data/adb/modules/taildroid`):
  - `module.prop` (rendered at packaging time from `module/module.prop.in` using `aapt2` APK version metadata)
  - `customize.sh` (selective payload extraction + `BOOTMODE` self-install)
  - `service.sh` (boot-time startup and `inotifyd` registration)
  - `uninstall.sh` (clean daemon stop and optional state preservation)
  - `bin/tailscaled` (ARM64 multicall binary from Sub-Proposal 01)
  - `bin/tailscale` (symlink -> `tailscaled`, created in `customize.sh`)
  - `bin/taildroid-ctl` (single root control entrypoint)
  - `scripts/inotify-handler.sh` (module enable/disable event handler)
  - `THIRD_PARTY_NOTICES.txt` (bundled third-party license notices)
- **Persistent runtime & state directory** (`/data/adb/taildroid`):
  - `runtime.conf` — strict allowlisted `KEY=VALUE` configuration file (never `source`d directly; parsed via allowlisted `case` parser to prevent shell injection). Keys for Core v1:
    - `AUTO_START` (`true` | `false`, default `true`)
    - `TUN_MODE` (`kernel` | `userspace`, default `kernel`)
    - `TUN_NAME` (default `tailscale0`)
    - `PORT` (default `41641`, `0` for random)
    - `TAILDROP_DIR` (default `/sdcard/Download/Taildrop`)
    - `TAILDROP_AUTO_RECEIVE` (`true` | `false`, default `true`) — enables event-driven zero-polling Taildrop reception via `tailscale file get --loop --conflict=rename` (`AwaitWaitingFiles`) while `tailscaled` is running
    - `VERBOSE` (`0`..`2`, default `0`)
    - `EXTRA_DAEMON_FLAGS` (optional validated flags)
    - Reserved Wake Enhancer seam: `WAKE_MODE` (`off`, reserved for follow-up proposal)
  - `state/tailscaled.state` — persistent Tailscale node identity/state (survives module upgrades)
  - `run/tailscaled.sock` — canonical LocalAPI Unix domain socket
  - `run/tailscaled.pid` — active daemon PID
  - `run/taildrop-receiver.pid` — active event-driven `tailscale file get --loop` PID (when `TAILDROP_AUTO_RECEIVE=true`)
  - `run/daemon.wanted` — desired state (`running` | `stopped` | reserved `wake-standby`)
  - `run/tailscaled.log` (+ `.bak` on restart) and `run/service.log`

### 2. Zero-Polling Event-Driven Lifecycle

- **`service.sh`**:
  - Stays inside `$MODDIR` (never copied into `/data/adb/service.d/`).
  - Waits for `getprop sys.boot_completed = 1` with a bounded 180 s ceiling, logs cleanly, checks `runtime.conf` `AUTO_START` and `disable` marker, and invokes `taildroid-ctl start` when enabled.
  - Starts a single `inotifyd "$MODDIR/scripts/inotify-handler.sh" "$MODDIR:dn"` watcher so toggling the module in KernelSU / Magisk / APatch managers starts/stops `tailscaled` immediately.
  - Strictly **zero** periodic `sleep`-loop keepalive daemons, **zero** background Taildrop polling daemons, and **zero** scheduled update pollers.
- **`taildroid-ctl`**:
  - Deterministic POSIX `/system/bin/sh` CLI invoked by `service.sh`, `inotifyd`, and the Companion app (`libsu`):
    - `start` / `stop` / `restart` — manages `tailscaled` with exact PID verification (matching `/proc/$pid/comm` against `tailscaled`, never `pgrep -f`), graceful `SIGTERM` -> bounded wait -> `SIGKILL` fallback, log rotation, `daemon.wanted` recording, and atomic `module.prop` `description=` status update (`[Running]` / `[Stopped]` with zero background polling; finer-grained live `BackendState`/IP updates via an edge-triggered `tailscaled` patch are scheduled for the follow-up Wake Enhancer proposal).
    - `status --json` — emits a compact machine-readable JSON snapshot (`moduleVersion`, `moduleVersionCode`, `daemonRunning`, `daemonPid`, `daemonWanted`, `socketReady`, `taildropAutoReceiveRunning`, `tailscaleVersion`, `wakeMode`, `config`) so the Companion app reads module health in one root call.
    - `config get` / `config set <KEY> <VALUE>` — validated atomic read/write of `/data/adb/taildroid/runtime.conf` (`tmp` + `mv`); changing `TAILDROP_AUTO_RECEIVE` or `TAILDROP_DIR` reconciles the event-driven Taildrop receiver immediately without restarting `tailscaled`.
    - `taildrop receive [--once]` — on-demand manual Taildrop pull via `tailscale --socket=... file get --conflict=rename "$TAILDROP_DIR"`.
    - `logs <daemon|service> [--lines N]` — bounded log tailing.
    - `doctor --json` — checks root manager, `/dev/net/tun`, `ip`/`iptables`/`ip6tables`, binary executable bit, socket availability, and `CONFIG_WIREGUARD` presence (informational readiness check for future Wake Enhancer).

### 3. Single Signed 2-in-1 APK Packaging Pipeline

Modeled on `Sakiko`'s proven `scripts/package_two_in_one.py` workflow:

- `scripts/toolchain.py` — discovers Android SDK (`aapt2`, `zipalign`, `apksigner`), Go, and canonical paths.
- `scripts/package_two_in_one.py`:
  - Reads `versionCode` and `versionName` directly from the assembled Companion APK via `aapt2 dump badging` and renders `module/module.prop.in` (`id=taildroid`, `name=TailDroid`, `author=kmou424`, version synced from APK) so Companion `BuildConfig` and `module.prop` cannot drift.
  - Strips existing APK v1 signing entries, copies APK entries, and injects the Root module payload (`module.prop`, `customize.sh`, `service.sh`, `uninstall.sh`, `META-INF/com/google/android/update-binary`, `META-INF/com/google/android/updater-script`, `bin/tailscaled`, `bin/taildroid-ctl`, `scripts/inotify-handler.sh`, `THIRD_PARTY_NOTICES.txt`) with deterministic timestamps (`1980-01-01`).
  - Runs `zipalign -P 16 -f 4` -> `apksigner sign` (debug keystore for `debug` profile; `app/keystore.properties` for `release` profile) -> post-sign `zipalign -c -P 16 -v 4` and `apksigner verify --verbose`.
  - Emits `dist/TailDroid-<version>[-<suffix>].apk` (plus `.idsig` / `.sha256`).
- `module/customize.sh`:
  - Sets `SKIPUNZIP=1` so the APK's DEX/resources are never unpacked into `$MODPATH`.
  - Extracts only module payload entries, creates `bin/tailscale -> tailscaled` symlink, sets exact `0755`/`0644` permissions, initializes `/data/adb/taildroid/` without overwriting existing `state/` or `runtime.conf`.
  - In `BOOTMODE=true`, installs itself as the Companion app via `pm install -r -S "$APK_SIZE" < "$ZIPFILE"`, skipping self-reinstall when `moe.kmou424.taildroid` is already running in the foreground at the exact same `versionCode`.
- `scripts/verify_release.py` & `scripts/orchestrate.py` & `justfile`:
  - Unified recipes: `just tailscale`, `just app`, `just package`, `just test`, `just test-scripts`, `just verify`, `just lint`, `just fmt`.
  - Release verification audits: ZIP entry inventory, zero accidental debug/host binaries, 16 KB `PT_LOAD` alignment of `bin/tailscaled` and any `.so` in `lib/arm64-v8a/`, `zipalign -c -P 16`, `apksigner verify`, and SHA-256 digest generation.

## Inputs

- Compiled ARM64 `build/tailscale/tailscaled` from Sub-Proposal 01.
- Assembled Companion APK from Sub-Proposal 03 (`app/build/outputs/apk/...`).
- `Sakiko`'s 2-in-1 packaging reference (`package_two_in_one.py` and `customize.sh`).

## Non-Goals

- Implementing Wake Enhancer kernel WireGuard or TCP `SocketKeepalive` daemons (only reserving `WAKE_MODE` and `wake-standby` contract keys).
- Supporting non-ARM64 ABIs.
- Bundling third-party busybox binaries or external shell frameworks.

## Done Condition

- `scripts/test_build_scripts.py` passes covering `module.prop` rendering, `aapt2` badging parsing, v1 signature stripping, payload injection, `taildroid-ctl` config parser/validation tests (via POSIX `sh`), and release verifier assertions.
- `shellcheck` passes on all `module/` shell scripts (`customize.sh`, `service.sh`, `uninstall.sh`, `bin/taildroid-ctl`, `scripts/inotify-handler.sh`).
- `just package profile=debug` (and `release` when keystore is configured) produces a verified 2-in-1 APK passing `zipalign -c -P 16`, `apksigner verify`, and `verify_release.py`.
