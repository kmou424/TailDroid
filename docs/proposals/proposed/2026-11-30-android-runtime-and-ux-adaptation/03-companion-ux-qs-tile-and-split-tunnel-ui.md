# Sub-Proposal 03: Companion UX Polish, Quick Settings Long-Press, Taildrop Notifications, and Split Tunneling UI

Parent proposal: `2026-11-30-android-runtime-and-ux-adaptation` (Wave 3; depends on Wave 2 `taildroid-ctl` contract and explicit owner sign-off on the UI prototype per `55-ui-ux-design.md`)

## Scope

Deliver the Companion app (`app/`) Android system integrations, navigation fixes, and dual Miuix / Material 3 UI updates while preserving `ADR-0004` parity:

1. **Quick Settings tile long-press (`QS_TILE_PREFERENCES`):**
   - Add `<action android:name="android.service.quicksettings.action.QS_TILE_PREFERENCES" />` and `<category android:name="android.intent.category.DEFAULT" />` to `MainActivity` in `app/src/main/AndroidManifest.xml`.
   - Handle `ACTION_QS_TILE_PREFERENCES` in `MainActivity` / `TaildroidApp` (including `onNewIntent` with `launchMode="singleTop"` or equivalent state reset) so long-pressing `TailscaleTileService` always opens `TailDroid` at `Tab.Overview` with any stale detail stack cleared cleanly.
2. **Intuitive top-level tab Back navigation:**
   - Add a `BackHandler` in both `MiuixShell` and `MaterialShell`: when the route stack is at `Route.Home` and `pager.currentPage != Tab.Overview.ordinal`, pressing Back smoothly scrolls back to `Tab.Overview` instead of exiting the app. Pressing Back while already on `Tab.Overview` exits normally.
3. **Overview screen de-duplication:**
   - Remove the redundant bottom `Service & Network` (`Netcheck` and `Daemon & Runtime`) section from `OverviewMiuix.kt` and `OverviewMaterial.kt`.
   - Keep `Settings -> Service & Diagnostics` (`Daemon & Runtime`, `Netcheck`, `Logs`) as the single canonical entry point, while retaining `Overview`'s top alert `SemanticBanner` (direct jump to `RuntimeScreen` when root/module/daemon needs attention) and its 3-row live summary card (`Tailscale IP`, `Online Peers`, `Exit Node`).
   - Update `docs/design/ui-screens.md` to match the cleaned Overview hierarchy.
4. **DirectFileMode arrival BroadcastReceiver (`TaildropReceivedReceiver`):**
   - Add `moe.kmou424.taildroid.transfer.TaildropReceivedReceiver` (registered in `AndroidManifest.xml`, guarded to validate canonical path under `/sdcard/` or `/storage/emulated/0/` and reject `.partial`/`.deleted` or symlinks).
   - On `moe.kmou424.taildroid.ACTION_TAILDROP_RECEIVED`, invoke `MediaScannerConnection.scanFile` on the received file path and post a clickable system notification on a dedicated `taildrop_received` notification channel (if `POST_NOTIFICATIONS` is granted) allowing the user to open or share the received file immediately.
5. **Capability Probing indicators & Exit-Node Split Tunneling UI (Miuix + Material 3):**
   - Extend `TaildroidCtlClient.kt` (`ModuleStatus`, `ModuleConfig`, `ConfigKey`) with backwards-compatible defaults for `capabilities`, `APP_SPLIT_MODE`, and `APP_SPLIT_PACKAGES`.
   - Update `RuntimeScreen` (`RuntimeMiuix` + `RuntimeMaterial`) to surface hardware/kernel capability readiness (`Kernel TUN`, `Kernel WireGuard`, `UID Split Tunneling`, `Live Hot-Reload`, `IPv6 / Offload Readiness` under the `Session & Standby` / `Diagnostics` section) with clear supported / active status tags.
   - Add `SettingsPage.SplitTunnel` under `Settings -> Tailscale` (right next to `Exit Node`) with shared `SplitTunnelUiState` / `SplitTunnelActions` and parity `SplitTunnelMiuix` + `SplitTunnelMaterial` screens:
     - Mode selector (`Off`, `Exclude Selected Apps`, `Include Only Selected Apps`) with concise explanation that Tailnet (`100.x`) and MagicDNS remain accessible to all apps.
     - Disabled/gated gracefully with clear reason if `capabilities.uidSplitTunnel == false`.
     - Installed app picker using `PackageManager` (with search bar, optional "Show System Apps" toggle, app icons + package names, and immediate live sync via `taildroid-ctl config set` without daemon restart).
     - Note: Add `<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />` (non-Play Store sideloaded root app) so installed apps enumerate accurately on Android 11+.

## Inputs

- Signed-off interactive UI prototype [`ui-prototype.html`](ui-prototype.html) (approved by owner on 2026-12-01 per `55-ui-ux-design.md`)
- Wave 2 `taildroid-ctl status --json` (`capabilities`, `APP_SPLIT_MODE`, `APP_SPLIT_PACKAGES`)
- `ADR-0004` dual-theme design contract and `docs/design/ui-design-system.md`

## Non-Goals

- Implementing Wake Enhancer standby toggles or `s2idle` controls (still read-only readiness preview until the Wake Enhancer proposal)
- Rewriting unrelated screens (`Peers`, `Accounts`, `Logs`, `About`)

## Done Condition

- Interactive UI prototype approved explicitly by the owner before implementation begins.
- `./gradlew :app:testDebugUnitTest :app:ktlintCheck :app:verifyRuntimeDependencies :app:assembleRelease` passes, including parser unit tests for `capabilities` and `APP_SPLIT_*` wire payloads and WCAG contrast checks.
- Verified live on `emulator-5580` in both Miuix and Material 3 modes:
  - Long-pressing Quick Settings tile opens `Overview`.
  - Tapping `Online Peers` -> pressing Back returns to `Overview` cleanly.
  - `Overview` renders cleanly without duplicate `Service & Network` rows.
  - Live Taildrop transfer triggers MediaStore scan + arrival notification.
  - Split Tunneling UI lists apps, toggles excluded/included apps live without changing `tailscaled` PID, and reflects capability status accurately.
