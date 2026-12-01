# Proposal: Isolated `:push` / `:tile` Binder Helper Processes and Capability/Readiness Deduplication

Accepted: 2026-12-01 (Clean break: remove legacy TaildropReceivedReceiver broadcast path; zero compatibility shim)
Governing ADRs & Design Docs: [`ADR-0001`](../../../adr/0001-source-built-patch-driven-tailscaled-port.md), [`ADR-0002`](../../../adr/0002-canonical-module-contract-and-zero-polling-lifecycle.md), [`docs/design/ui-screens.md`](../../../design/ui-screens.md)

## Problem

1. **Tombstone / `cgroup v2` freezer drops background Taildrop broadcasts and causes main-process zRAM thrashing:**
   - Live inspection on `pandora` (`SM8850`, Android 17 HyperOS with `cgroup v2` Tombstone `nep.timeline.freezer`) proved two concrete issues:
     - `ACTION_TAILDROP_RECEIVED` delivered via `cmd activity broadcast` is dropped at enqueue time inside `system_server` with `SKIPPED ... reason: Skipping deliver [Freezer]: frozen process` whenever `moe.kmou424.taildroid` is frozen in the background.
     - Both `TaildropReceivedReceiver` and `TailscaleTileService` currently run in the default Compose UI process (`moe.kmou424.taildroid`), so pulling down Quick Settings or receiving a file forces the OS to thaw and decompress the entire Compose / Miuix / Material 3 UI process out of zRAM, defeating Tombstone memory compression.
2. **Duplicate checks between `Device Capabilities` and `Environment Readiness`:**
   - `Kernel TUN` (`/dev/net/tun`), `Kernel WireGuard` (`CONFIG_WIREGUARD`), and `Split tunneling` (`ip rule uidrange`) are probed and rendered redundantly in both `status --json` (`capabilities` → `Device Capabilities`) and `doctor --json` (`Environment Readiness`), blurring the line between actionable operational health and hardware/kernel capability gating needed for upcoming Android deep-adaptation features.

## Proposal

### 1. Three-Process Binder-Driven Architecture (`app/` + `tailscaled/`)

Split the Companion app into three zero-residency processes so **none of the three processes require a Tombstone whitelist** and all three can be freely frozen or reclaimed when idle:

| Process | Components | Wake Trigger | Idle Behavior |
| --- | --- | --- | --- |
| Default (`moe.kmou424.taildroid`) | `MainActivity`, `ShareToTaildropActivity`, `TaildropTransferService` (active upload FGS only) | User launch / Share sheet | Fully frozen & zRAM-compressed in Tombstone; never woken by QS shade pulldown or incoming Taildrop files |
| `android:process=":tile"` | `TailscaleTileService` (`ACTIVE_TILE` remains unset) | SystemUI Binder bind on Quick Settings shade pulldown | Zero Compose UI loaded; unbound & freezable/killable the moment the shade closes |
| `android:process=":push"` | `TaildropArrivalProvider` (`ContentProvider`, authority `${applicationId}.push`, `exported="true"`, `android:permission="android.permission.DUMP"`) | Synchronous Binder RPC via `/system/bin/content call` from `tailscaled` | Zero Compose UI loaded; Binder-woken on demand by Tombstone or cold-started by AMS, then freezable/killable immediately after returning |

- **`TaildropArrivalProvider` (`app/src/main/java/moe/kmou424/taildroid/transfer/TaildropArrivalProvider.kt`):**
  - Runs in `android:process=":push"` (never loads `androidx.startup` default-process initializers or Compose UI).
  - Implements `call(method, arg, extras)`:
    - Accepts `method == "notify_received"`, `arg = finalPath` (immune to `:` in filenames), and optional `extras?.getString("sender")`.
    - Validates `finalPath` via shared `validateTaildropPath(path)`.
    - Synchronously posts the `IMPORTANCE_HIGH` `CATEGORY_MESSAGE` `VISIBILITY_PRIVATE` arrival notification on channel `taildrop_received` (shared helper extracted from `TaildropReceivedReceiver`).
    - Calls `context.contentResolver.notifyChange(TAILDROP_ARRIVAL_URI, null)` for cross-process foreground UI refresh.
    - Awaits `MediaScannerConnection.scanFile` on the Binder worker thread via `CountDownLatch(1)` bounded to `2500 ms` before returning `Bundle.EMPTY`, ensuring MediaStore indexing finishes before the freezer re-freezes `:push`.
- **Cross-Process Foreground Refresh (`TaildroidViewModel.kt`):**
  - Replace the single-process `TaildropArrivalEvents` `MutableSharedFlow` with a lightweight `ContentObserver` registered on `TAILDROP_ARRIVAL_URI` (unregistered in `onCleared()`), refreshing `received` files live whenever `MainActivity` is in the foreground without waking it when frozen/stopped.
- **`tailscaled` Binder Notification Dispatch (`tailscaled/patches/07-android-taildroid-extension.patch`):**
  - Update `feature/taildroid/notify.go` and `notify_android.go` to invoke `/system/bin/content call --user 0 --uri content://moe.kmou424.taildroid.push --method notify_received --arg <finalPath> [--extra sender:s:<sender>]` (sanitizing NUL/newline in `sender`; omitting `--extra` if `sender` is empty).
  - *Compatibility choice (settled at owner approval):* Either remove `TaildropReceivedReceiver` cleanly (zero shim) OR retain `TaildropReceivedReceiver` on `:push` with a fallback in `notify_android.go` only when `content call` fails on an un-updated app during `PendingReboot`.
- **`:tile` Isolation (`AndroidManifest.xml`):**
  - Add `android:process=":tile"` to `TailscaleTileService` (verified zero shared in-memory ViewModel state; uses its own `LibsuRunner` and API 33+ `LocaleManager`).

### 2. Clear Standard & Deduplication Between `Environment Readiness` and `Device Capabilities` (`ctl/` + `app/`)

Codify the permanent separation criterion for all current and upcoming Android deep-adaptation probes:

- **`Environment Readiness` (`taildroid-ctl doctor --json` + Companion `Notifications`):** Strictly **actionable installation, permission, and live runtime health checks** (if warning/error, the user can fix it):
  1. `root` — Root access (`Magisk` / `KernelSU` / `APatch`)
  2. `module` — Root module metadata intact
  3. `binary` — `tailscaled` + `tailscale` executable
  4. `iptables` — `ip`, `iptables`, `ip6tables` routing tools available
  5. `socket` — LocalAPI Unix socket ready
  6. `Notifications` (Companion-side) — `POST_NOTIFICATIONS` granted
- **`Device Capabilities` (`taildroid-ctl status --json` `capabilities`):** Strictly **kernel, hardware, ROM, and runtime feature probes** that gate feature switches or automatically enable pure-benefit optimizations when supported:
  - `kernelTun` (`/dev/net/tun`)
  - `kernelWireGuard` (`CONFIG_WIREGUARD`)
  - `uidSplitTunnel` (`ip rule uidrange` IPv4/IPv6)
  - `liveHotReload` (`/localapi/v0/taildroid`)
  - `ipv6Global` (`2000::/3`)
  - `socketKeepaliveOffload` (`Wi-Fi` / `Cellular` hardware slots)

Remove the three redundant checks (`tun`, `wireguard`, `split_tunnel`) from `ctl/src/report.rs` `doctor_json()`, updating `ctl/src/tests.rs`, `scripts/test_build_scripts.py`, `app/.../RuntimeScreen.kt`, `RuntimeUiStateTest.kt`, and `docs/design/ui-screens.md`.

## Alternatives

- **Keep a single `:bg` process for both Tile and Push:** Rejected by owner in favor of distinct `:tile` and `:push` processes for maximal isolation and independent memory/lifecycle reclamation.
- **Keep `TaildropReceivedReceiver` on `BroadcastQueue` and require Tombstone whitelisting:** Rejected because it defeats Tombstone zRAM memory compression on the main UI process and breaks out of the box for rooted users running `Freezer` / `NoActive` / `Millet`.
- **Keep duplicate `tun`/`wireguard`/`split_tunnel` rows in `doctor --json`:** Rejected because hardware/kernel probes belong solely in `Device Capabilities`, keeping `Environment Readiness` focused on actionable setup/runtime faults.

## Acceptance Criteria

- Sending a Taildrop file triggers `/system/bin/content call` to `TaildropArrivalProvider` in `moe.kmou424.taildroid:push`, posts the `taildrop_received` notification, indexes MediaStore, and refreshes an open `Taildrop` tab via `ContentObserver`—without starting or thawing the main `moe.kmou424.taildroid` process when closed/frozen.
- Pulling down Quick Settings spawns/binds `moe.kmou424.taildroid:tile` without spawning or thawing `moe.kmou424.taildroid`, and tapping toggles Tailscale cleanly.
- `taildroid-ctl doctor --json` emits strictly the 5 actionable root checks (`root`, `module`, `binary`, `iptables`, `socket`), `RuntimeScreen` `Environment Readiness` shows `6 / 6` when healthy (including `Notifications`), and `Device Capabilities` continues showing all 6 hardware/kernel capability rows with zero overlap.
- Full `just verify release` passes (`cargo test`, Python tests, Go `-race` tests on `feature/taildroid`, `ktlintCheck`, JVM unit tests including `ToolkitIsolationTest` and `TaildroidContrastTest`) and live E2E verification passes on `emulator-5580` (verifying `ps -A | grep taildroid` shows separate `:push` and `:tile` processes cleanly).

## Checklist

- [x] Owner reviews proposal, settles mixed-version broadcast fallback choice (clean break, zero shim), and authorizes local commits
- [x] **Wave 1 (Parallel, disjoint worktrees):**
  - [x] Slice A (`tailscaled/`): Switch `feature/taildroid` arrival notification to `/system/bin/content call` (+ unit tests & ARM64 build verify)
  - [x] Slice B (`ctl/` + `scripts/`): Remove duplicate `tun`/`wireguard`/`split_tunnel` from `doctor_json()`, update Rust and Python tests
  - [x] Slice C (`app/`): Add `:push` `TaildropArrivalProvider`, isolate `TailscaleTileService` to `:tile`, wire `ContentObserver` cross-process refresh, clean up `RuntimeScreen` doctor mappings & JVM tests
- [x] **Wave 2:** Two-pass review (fixed burst queue overflow, `content call` `{ok=true}` + stderr verification, and stale `module-doctor.json` wire fixture), `just verify release`, live `emulator-5580` process-isolation & E2E verification, sync `docs/design/ui-screens.md` & `docs/README.md`, move proposal to `docs/proposals/implemented/`

## Result

Implemented cleanly on local `main` across `ed9ae44`, `629c669`, `5a9a93b`, and `6a4f227` (clean break with legacy `TaildropReceivedReceiver` removed and zero compatibility shims):

- **`ctl/` & `scripts/` (`ed9ae44`):** Removed duplicate hardware/kernel checks (`tun`, `split_tunnel`, `wireguard`) from `taildroid-ctl doctor --json` so `Environment Readiness` emits strictly the 5 actionable checks (`root`, `module`, `binary`, `iptables`, `socket`), leaving all 6 hardware/kernel probes exclusively in `status --json` `capabilities` → `Device Capabilities`.
- **`tailscaled/` (`629c669`, `6a4f227`):** Replaced legacy `cmd activity broadcast` with synchronous Binder RPC via `/system/bin/content call --user 0 --uri content://moe.kmou424.taildroid.push --method notify_received --arg <path> [--extra sender:s:<sender>]`, drained through a bounded 64-item queue with 4 workers (`arrivalNotifier`) that cancels cleanly on `Shutdown()`, logs queue overflow without blocking transfers, and validates `Result: Bundle[{ok=true}]` + stderr (guarding against `/system/bin/content` returning exit code `0` on provider failures).
- **`app/` (`5a9a93b`, `6a4f227`):** Added `TaildropArrivalProvider` in `android:process=":push"` (`exported="true"`, `android:permission="android.permission.DUMP"` plus runtime `enforceCallingPermission(DUMP)`, returning `{ok=true}`, posting `IMPORTANCE_HIGH` `CATEGORY_MESSAGE` `VISIBILITY_PRIVATE` notifications, emitting `contentResolver.notifyChange(ARRIVAL_URI, null)`, and awaiting `MediaScannerConnection.scanFile` bounded to `2500 ms`); isolated `TailscaleTileService` in `android:process=":tile"` (`ACTIVE_TILE` unset); wired cross-process foreground refresh via `taildropArrivalFlow()` `ContentObserver`; removed legacy doctor check mappings and synced `module-doctor.json` + `TaildroidCtlParserTest` + `RuntimeUiStateTest`.
- **Verification:**
  - `go test -race -count=1 ./feature/taildroid` and `GOOS=android GOARCH=arm64 go vet ./feature/taildroid` passed cleanly.
  - `ANDROID_HOME=/Users/kmou424/Android/sdk just verify release` (`103.84s`) and clean `just package release` (`119.37s`) passed on `6a4f227`, producing signed 16 KB aligned `dist/TailDroid-0.1.0.apk` (`15,587,107` bytes, `app 0.1.0 (96)`, `module 0.1.0 (1039)`), `41/41` Rust tests, `81/82` Python tests (`1` Linux-inotify skip on macOS), `ktlintCheck` clean, and all Companion JVM unit tests passing.
  - Live E2E on `emulator-5580` (HyperOS 4 / Android 17 / KernelSU): verified `doctor --json` returns strictly 5 checks and `RuntimeScreen` displays `6 / 6 checks passed` alongside all 6 `Device Capabilities` rows; verified cold Binder `content call` spawns only `moe.kmou424.taildroid:push` (leaving main UI process unstarted), returns `Result: Bundle[{ok=true}]`, posts the `IMPORTANCE_HIGH` `VISIBILITY_PRIVATE` notification, and rejects invalid paths (`Result: null`); verified Quick Settings shade expansion spawns only `moe.kmou424.taildroid:tile` (leaving main UI process unstarted); verified `ACTION_OPEN_TAILDROP` lands on `Taildrop` and a subsequent `:push` arrival refreshes `e2e-push-live2.txt` live via cross-process `ContentObserver` with zero crashes in `logcat -d -b crash`.
- **Not checked on host/emulator:** Real Tombstone (`nep.timeline.freezer`) `cgroup v2` freeze/thaw Binder wakeup on the owner's physical device (`pandora`) remains to be confirmed by the owner after installing `dist/TailDroid-0.1.0.apk`; `shellcheck` is not installed on the macOS host.
