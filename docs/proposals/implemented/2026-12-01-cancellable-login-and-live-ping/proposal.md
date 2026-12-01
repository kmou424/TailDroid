# Proposal: Cancellable Pending OAuth Login, Live Streaming Ping Chart, and Gentle Cached Peer-List Latency

Accepted: 2026-12-01

Interactive prototype: [`ui-prototype.html`](ui-prototype.html)

## Roadmap Alignment (Android Optimization Schedule)

This proposal covers two high-frequency Companion App UX gaps surfaced during real-device daily use. It executes **directly ahead of** the scheduled **Android Deep Sleep & Wake Enhancer** milestone (`WAKE_MODE`, unplugged physical-device `s2idle` testing, kernel `CONFIG_WIREGUARD=y` IPv6 wake, and hardware `SocketKeepalive` TCP wake beacon documented in [`docs/research/wake-on-connect-sleep/README.md`](../../../research/wake-on-connect-sleep/README.md)), keeping the runtime/ctl surface untouched (`app/`-only scope, zero changes to `WAKE_MODE` or `capabilities` seams).

## Problem

1. **Irreversible pending OAuth login lock-in:** Calling `Add account` (`+`) or setting a `Custom control server` runs `tailscale login`, which invokes `SwitchToEmptyProfile` before opening OAuth — disconnecting the currently active account and leaving the device on an unpersisted empty profile (`BackendState=NeedsLogin`, `AuthURL=https://...`). Neither `Overview` nor `Accounts` offers a way to cancel/discard that pending OAuth attempt, and `tailscale logout` / `tailscale down` do **not** clear `AuthURL` when `HaveNodeKey=false`.
2. **Barebones single-packet Ping and missing peer latency visibility:** `PeerDetailScreen` runs a single blocking `tailscale ping -c 1` inside `TaildroidViewModel.mutex` (blocking unrelated actions and failing when a single DERP reply exits 1 with `direct connection not established`) and stuffs raw text into a static row subtitle. Users cannot watch live DERP → Direct hole-punching progression on a latency chart, cannot stop a probe mid-flight with guaranteed process-tree cleanup, and cannot see recent latency directly in `Peers` without opening every peer individually.

## Proposal

### Part 1: Cancellable Pending OAuth Login & Synchronized Overview / Accounts State

Grounded in upstream Tailscale `1.104.7` source verification (`cmd/tailscale/cli/{login,up,switch,logout,down}.go`, `ipn/ipnlocal/{profiles,local}.go`):

1. **Single reconciled auth state (`PendingLoginState`):**
   - Both `Overview` and `Accounts` consume the same reconciled snapshot (`status`, `accounts`, `preferences`, and derived `pendingLogin`):
     - `PendingNew(authUrl, controlUrl, previousAccountId)`: `BackendState == "NeedsLogin"`, valid non-empty `AuthURL`, and reconciled `accounts` has zero `selected == true` entries.
     - `PendingReauth(accountId, authUrl)`: `BackendState == "NeedsLogin"`, valid non-empty `AuthURL`, and reconciled `accounts` has an active `selected == true` entry.
     - `StartingAttempt(previousAccountId, controlUrl)`: in-flight `login` / `up` attempt before `AuthURL` has arrived.
   - `NeedsMachineAuth` is explicitly excluded from OAuth cancellation.
2. **Exact verified cancel mechanics (never restarting `tailscaled` and never relying on `logout`/`down` when `HaveNodeKey=false`):**
   - Capture `previousAccountId` from a fresh account snapshot right before `addAccount()` starts (bound to a monotonic `loginAttemptId`).
   - **Interrupt in-flight command without `mutex` deadlock:** Keep an independent cancellable `Job` + `loginAttemptId` for interactive login attempts. Clicking Cancel immediately invalidates `loginAttemptId` (preventing stale buffered `authUrls` intents from opening the browser), cancels the in-flight CLI runner outside `mutex`, waits for process-tree cleanup, and then runs a serialized reconcile → cancel → re-read step:
     - **Case A — Previously saved account exists (`previousAccountId` still in `accounts`, or the single remaining saved account if process restarted mid-login):** run `tailscale switch -- <id>`. Verify switch completion by re-reading `tailscale switch --list --json` (`selected == true`) and `status --json` rather than trusting exit code `0` alone (upstream `tailscale switch` commits the switch to a `WantRunning=false` account and still exits `1` printing `"Tailscale is stopped."`).
     - **Case B — No restorable previous account (or multiple saved accounts with no recorded `previousAccountId` after restart):** run `tailscale --socket=/data/adb/taildroid/run/tailscaled.sock debug localapi PUT /localapi/v0/profiles/` (HTTP `201` -> `NewProfile()`, resets backend state and clears `AuthURL` locally without deleting any saved profiles or calling `reset-auth`).
     - **Race with browser completion:** If re-reading state before cancel shows `BackendState == "Running"` (user already finished in browser), abort cancellation cleanly and report completion instead of discarding the newly signed-in account.
3. **Synchronized UI with secondary confirmation (`55-ui-ux-design.md`):**
   - **Overview Hero Card:** When `pendingLogin` is active (`PendingNew`, `PendingReauth`, or `StartingAttempt`), display a `48dp` trailing **`×` cancel button** alongside `Open sign-in page` and `Copy`.
   - **Accounts Screen:**
     - When `PendingNew` (or `StartingAttempt` for a new account): show a highlighted **Pending sign-in (`等待登录`)** row at the top of the accounts list. Tapping the row opens the OAuth `AuthURL`; a `48dp` trailing **`×` button** cancels it.
     - When `PendingReauth(accountId)`: the active saved account row displays a warning `Pending` (`等待登录`) tag, tapping opens `AuthURL`, and its trailing **`×` button** triggers cancellation.
   - **Secondary confirmation dialog (both Overview and Accounts):** Always prompt before cancelling ("Cancel sign-in?" / "取消本次登录？"), explicitly stating whether cancelling will restore the previous account (`<name>`) or discard the pending OAuth link locally.

### Part 2: Live Streaming Ping Modal & Gentle Cached Peer-List Latency

Grounded in upstream Tailscale `1.104.7` source verification (`cmd/tailscale/cli/ping.go`, `wgengine/magicsock/endpoint.go`, `app/core/RootAccess.kt`):

1. **Leak-free streaming runner & process-group termination (`RootAccess.kt`):**
   - Add a dedicated streaming line API (`streamLines`) separate from `TaildroidViewModel.mutex` and global `busy` (so Ping and peer-list probes **never** block `Overview`, `Settings`, or `refreshSilently()`).
   - Run the child command in its own process group (bounded `TERM` → `KILL` → explicit `wait` on both child process group and watcher, verifying cleanup rather than fire-and-forget `kill "$watcher"`), reading `stdout` and `stderr` independently without invoking callbacks under an I/O read lock.
   - Cancel automatically on: user tapping **Stop**, closing/dismissing the modal, pressing Back, navigating away from `PeerDetail`, switching peers, or app leaving foreground (`ON_STOP`).
2. **Live Streaming Ping Modal (`PeerDetail` → `Ping peer`):**
   - Command: `tailscale ping --until-direct=false -c 20 --timeout=3s -- <target>` (default protocol in `1.104.7` is `disco`; no `-t`/`--type` flag exists; no 20-second outer timeout cap since 20 probes can legitimately run up to ~80s).
   - Typed line parser handling all verified `1.104.7` formats:
     - `pong from <name> (<nodeIP>[, <port>]) via <via> in <duration>` (`peer-relay(...)` -> `PeerRelay`, `DERP(...)` -> `Derp`, `<ip:port>` -> `Direct`, protocol fallback -> `Unknown`; parses Go `Duration.String()` including `0s`, `1ms`, `1.234s`, `1m2.003s` — `0 ms` is valid).
     - `ping "<ip>" timed out` -> `Timeout` sample (plotted as a red `×` gap on the chart).
     - Hard errors (`no matching peer`, `Tailscale is stopped.`, etc.) -> surface clearly and stop session.
   - **UI (`MiuixDialog` / Miuix bottom sheet & Material 3 `ModalBottomSheet`):**
     - Header: peer hostname, monospace target IP, live probe progress badge (`Probing 7/20` / `Stopped` / `Completed`), close `×`.
     - **Real-time Canvas Line Chart (zero external chart library):** horizontal dashed gridlines with Y-axis `ms` labels, smooth polyline + subtle translucent area fill, **dual color + shape encoding** (`●` green filled circle for Direct, `◆` blue/amber diamond for DERP/PeerRelay, `×` red marker for Timeout), inline legend above chart, tap/inspect sample readout.
     - **3-stat monospace strip (`tnum`):** Latest / Average / Min–Max + Loss %.
     - **Path Verdict card:** shows live path while running and locks into a prominent Final Verdict once stopped or completed (explicitly answering whether a **Direct connection** was established — e.g. `Direct established (switched from DERP(hkg) on #4)` vs `DERP relay only (no direct connection)` vs `No reply`).
     - **Recent replies compact log** (fixed 5-row height container, e.g. `116.dp`, scrollable newest-first so arriving packets `#1`–`#20` NEVER cause vertical modal height jumps; paired with a fixed-height 2-line Path Verdict card) + **Stop** / **Run again** + **Close** footer controls.
3. **Gentle Cached Peer-List Latency (`Peers` tab):**
   - **Single-probe command:** `tailscale ping -c 1 --timeout=2s --until-direct=false -- <ip>` (`--until-direct=false` is mandatory so a valid DERP reply does not exit `1` as an error!).
   - **Shared in-memory latency cache (`PeerLatencyCache`):**
     - Schema: `peerId -> CachedLatency(ms: Double, path: Direct|Derp|PeerRelay|Unknown, endpoint: String?, relay: String?, probedAtElapsedMs: Long, targetIp: String, generation: Long)`.
     - Monotonic-clock **TTL = 60 seconds**, **60-second failure cooldown** per peer (no tight retry loops).
     - **Bidirectional sharing:** every newer successful `disco` pong streamed inside the live Ping modal immediately updates `PeerLatencyCache` for that peer; opening the modal cancels/dedupes any in-flight list probe for that peer.
   - **Strict non-burst scheduling (zero background polling):**
     - Runs **only** while `Peers` tab is active in the foreground (`ON_START` + `active`).
     - Auto-probes **only** visible peers that are `Online && Active` with a valid target IP and missing/expired cache entry (`Active == false` idle peers are NOT auto-probed so we avoid waking idle peer heartbeat timers!).
     - Bounded concurrency: **max 2** in-flight probes at once; at most 1 in-flight probe per peer; cancelled immediately on tab switch or backgrounding.
     - **Generation invalidation:** increment `generation`, clear cache, and cancel in-flight probes on profile switch, daemon PID change, `tailscale down`, or leaving `Running`; per-peer invalidation when a peer goes offline, disappears, or changes target IP.
   - **Peers list row layout:** Display compact tabular-mono latency (e.g. `18 ms`) right below the existing `StatusTag` (`Direct` / `DERP hkg`) when cached, or a tiny subtle micro-indicator while actively probing; idle (`!Active`) and offline peers stay completely clean.

### Exact Component Mapping & Implementation Guardrails (Mandatory for Workers)

Workers implementing UI changes MUST follow this exact component contract (`ToolkitIsolationTest` enforces zero cross-toolkit imports):

| UI Slot | `UiMode.Miuix` | `UiMode.Material` | Mandatory Guardrails |
| --- | --- | --- | --- |
| **Overview Cancel `×` Button** | `IconButton` (`48.dp`, `cornerRadius = 16.dp`, `palette.badge`) with `MiuixIcons.Close` / close vector | `FilledTonalIconButton` (`48.dp`) with `Icons.Rounded.Close` | Visible whenever `pendingLogin != null`. Must open secondary `ConfirmDialog` before calling `cancelLogin()`. |
| **Accounts Pending Login Row** | `MiuixSettingGroup` item with warning-tinted icon medallion, `StatusTagMiuix(StatusTone.WARNING)`, tap row -> open `AuthURL`, trailing `48.dp` `IconButton` (`×`) -> `ConfirmDialog` | `SegmentedList` `ExpressiveRow` with warning-tinted leading badge, `StatusTagMaterial(StatusTone.WARNING)`, tap row -> open `AuthURL`, trailing `48.dp` `IconButton` (`×`) -> `ConfirmDialog` | Zero `·` middle dots; synced with `Overview` via shared `RuntimeState.pendingLogin`. |
| **Live Ping Modal** | `MiuixDialog` (full-width sheet-style card with rounded corners, `MiuixDialogAction` / `TextButton`) | `ModalBottomSheet` (`SheetState(skipPartiallyExpanded = true)`) | Must call `onStop()` on dismiss, Back press, peer change, or `Lifecycle.Event.ON_STOP`. |
| **Real-Time Latency Chart** | Shared toolkit-free `PingLatencyChart` (`androidx.compose.foundation.Canvas`, pure Compose foundation — zero Miuix/Material imports!) taking explicit palette colors | Same shared `PingLatencyChart` receiving Material 3 semantic colors | Dual encoding: `●` filled circle = Direct, `◆` diamond = DERP/PeerRelay, `×` cross = Timeout. Tabular numerals (`tnum`), visible Y-axis labels, inline legend, zero external chart library. |
| **Peers Row Latency Readout** | Right-aligned `Column` in `PeerRowMiuix` stacking `StatusTagMiuix` above compact `footnote1` + `Numerals` latency (`18 ms`) | Right-aligned `Column` in `PeersMaterial` `trailing` stacking `StatusTagMaterial` above compact `labelSmall` + `Numerals` latency (`18 ms`) | Never rely on color alone; keep `Online && !Active` peers clean without auto-probing. |

## Alternatives

1. **Use `tailscale logout` / `tailscale down` to cancel a pending login:** Refuted by upstream `1.104.7` source audit — `Logout()` is a no-op when `HaveNodeKey=false`, and `down` leaves `AuthURL` populated.
2. **Burst-ping all online peers (including `Active=false`) when opening `Peers`:** Rejected because `disco` probes wake remote endpoint heartbeat timers, turn idle peers `Active`, and spike `su` spawns and battery.
3. **Use `tailscale ping -c 1` without `--until-direct=false` for peer-list probing:** Refuted — exits `1` on valid DERP replies (`direct connection not established`).
4. **Pull in a third-party charting library for Ping:** Rejected — Compose `Canvas` renders a crisp, accessible 20-point real-time line chart in ~150 lines with zero APK bloat and exact dual-theme token parity.

## Acceptance Criteria

- Cancelling a pending login from **either** `Overview` (`×`) or `Accounts` (pending row `×`) prompts for confirmation, interrupts any in-flight `login`/`up` command immediately without waiting on `mutex`, restores the previous saved account via `tailscale switch` (even when `WantRunning=false` exits `1`) or resets to an empty cleared state via `debug localapi PUT /localapi/v0/profiles/` when no previous account exists, and keeps `Overview` and `Accounts` in sync.
- Tapping `Ping peer` opens the Live Ping modal, streams up to 20 `disco` probes in real time into the line chart (`●` Direct, `◆` DERP, `×` Timeout), shows a clear Final Direct/DERP verdict once stopped or completed, updates the peer's cached latency in `Peers`, and leaves **zero** leaked `tailscale ping` / `sh` / `sleep` child processes when stopped, dismissed, or backgrounded (verified via `ps -ef` on `emulator-5580`).
- Viewing `Peers` gently probes only visible `Online && Active` peers (concurrency ≤ 2, 60s TTL, 60s failure cooldown, zero blocking of `Overview`/`Settings`), displays cached `ms` cleanly, and cancels immediately on tab switch or backgrounding.
- Full `just verify release` passes (`ToolkitIsolationTest`, `TaildroidContrastTest`, `ktlintCheck`, new JVM unit tests for cancel state machine, ping parser, latency cache, and process-group cleanup) and live E2E verification passes on `emulator-5580`.

## Risks

- **Process-tree cleanup variance across Root managers (KernelSU / Magisk / APatch):** Mitigated by running streaming commands in an explicit process group with `TERM -> KILL -> wait` confirmation and verifying zero residual `tailscale ping` / `sh` processes on `emulator-5580` across normal completion, mid-stream Stop, modal dismiss, and rapid reopen.
- **`tailscale switch` exit code `1` on `Stopped` accounts:** Mitigated by reconciling actual `selected` profile and `status --json` rather than treating exit code `1` as failure.

## Checklist

- [x] **Design Gate (`55-ui-ux-design.md`):** Sign off on standalone interactive HTML prototype (`ui-prototype.html`) covering Overview cancel `×`, Accounts pending-login row + cancel `×`, confirmation dialog, Peers cached latency rows, and Live Streaming Ping modal with real-time line chart & final verdict.
- [x] **Wave 1 (Parallel `app/` slices or clean sequential slices):**
  - [x] Slice 1: Leak-free process-group streaming runner (`RootAccess.kt`) + `TailscaleClient` cancel/switch/ping-stream APIs + `PeerLatencyCache` + `TaildroidViewModel` state machine & JVM tests.
  - [x] Slice 2: Overview & Accounts cancellable pending-login UI + confirmation dialog + Peers cached latency UI + shared `PingLatencyChart` Canvas + Live Ping modal (Miuix & Material 3) + EN/ZH strings & JVM tests.
- [x] **Wave 2:** Two-pass aggregate code review, `just verify release`, live E2E + `ps -ef` process-leak verification on `emulator-5580`, sync `docs/design/ui-screens.md` & `docs/README.md`, close proposal to `docs/proposals/implemented/`.

## Result

Implemented, hardened via two-pass aggregate review, verified on `emulator-5580`, and closed on 2026-12-01.

- **Commits:** `3ccb55c` (proposal acceptance), `447b807` (Slice 1 core: process-group streaming ping, `PeerLatencyCache`, `PeerPingController`, `PendingLoginState`), `50bebc6` (Slice 2 UI: synchronized Overview/Accounts cancellation, Peers latency indicators, shared `PingLatencyChart`, Miuix & Material 3 Live Ping modal with fixed 5-row reply log), `39a3901` (two-pass review hardening: cancellable startup in `CancellableRootRunner`, peer-scoped `closeLivePing(peerId)`, disabling stale OAuth links during mutation, immediate tab-departure probing stop, exact 60s cache TTL expiry refresh, preserving fatal error verdicts after partial replies, accessible reply row height, dead single-shot ping cleanup), `b0a2b13` & `7e3c4e0` (root Miuix `Scaffold` popup hosting above the floating bottom bar and single-line `Open sign-in` hero CTA).
- **Verification:**
  - `ANDROID_HOME=/Users/kmou424/Android/sdk just verify release`: exit `0` (`dist/TailDroid-0.1.0.apk`, `15,443,747` bytes, Rust 35/35, Python unittest, `ktlintCheck`, 30 JVM suites / 168/168 tests including `ToolkitIsolationTest` and `TaildroidContrastTest`, zero U+00B7 middle dots in `app/src/main/`, 348/348 EN/ZH string parity), followed by `./gradlew ktlintCheck testDebugUnitTest assembleRelease` exit `0` on `7e3c4e0`.
  - Live on-device E2E (`emulator-5580`, Android 17 / HyperOS 4 / KernelSU):
    - `su -c` + `setsid` process-group wrapper verified returning exit `143` within 1s on stdin EOF with zero residual processes.
    - Live Ping modal verified across streaming, 20/20 completion, and mid-stream Stop (3 replies): zero pixels of vertical modal jump (`[445,618][676,689]` header and `[249,2288][378,2355]` footer identical between 3, 9, and 20 replies), clear `Direct connection established` final verdict, immediate `5.0 ms` cached latency propagation back to `Peers` with zero wakeup of `Idle` peers, and `ZERO_PING_LEAKS` confirmed via `ps -ef`.
    - Cancellable pending login verified end-to-end (`Accounts` `+` -> highlighted `Pending sign-in` row -> synchronized `Overview` `Open sign-in` + `Copy` + `×` -> root-hosted Miuix `GlassDialog` cleanly above floating bottom bar -> confirm `Cancel sign-in` -> `kmou424@github` (`5fa2`) restored to `Connected`, zero `AndroidRuntime:E` crashes).
