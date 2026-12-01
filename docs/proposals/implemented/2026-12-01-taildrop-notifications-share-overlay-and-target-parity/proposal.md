# Proposal: Taildrop Notifications, Folder Picker, Translucent Share Overlay, and Official Target Parity

Accepted: 2026-12-01

## Problem

1. **Missing sender context and low-visibility arrival alerts:** `feature/taildroid` invokes `ACTION_TAILDROP_RECEIVED` with only `path`, so arrival notifications cannot identify which Tailnet device sent the file. The notification channel (`taildrop_received`) uses `IMPORTANCE_DEFAULT`, preventing Android / HyperOS heads-up banners on arrival, and the copy repeats the "Taildrop" brand name instead of emphasizing sender + filename.
2. **File-location gap in Taildrop list:** Tapping a received file opens it directly, while long-pressing offers only `Open` and `Share`; there is no quick way to locate the saved file's folder in the system file manager.
3. **Rough custom save-folder UX and edge-case bugs:** `Save Folder` already hot-reloads `tailscaled` via `POST /localapi/v0/taildroid/taildrop`, but its dialog offers only a plain text box with no folder browser (`ACTION_OPEN_DOCUMENT_TREE`), no quick reset to `/sdcard/Download/Taildrop`, and no inline path validation. In addition, `ctl`'s legacy-daemon fallback can skip config rollback if restart fails, and `TaildropReceivedReceiver.validateTaildropPath` rejects canonicalized symlink paths accepted by `ctl` and `ReceivedFiles`.
4. **Legacy Share Sheet backdrop and non-official Taildrop target filtering:** `ShareToTaildropActivity` renders bare unstyled `Text` + `TextButton` content behind the peer-picker sheet (`shareOnly` mode). Across `Taildrop`, `ShareToTaildropActivity`, and `PeerDetail`, target eligibility checks `online && target != null` instead of Tailscale's official `PeerStatus.TaildropTarget` rules — displaying ineligible cross-user shared devices (which `tailscale file cp` later rejects) while omitting eligible offline targets.
5. **Remaining bare legacy empty states:** A full-app UI scan identified one other bare-text fallback (`SplitTunnelMiuix` / `SplitTunnelMaterial` empty picker message rendering raw `Text` instead of `MiuixEmptyState` / `MaterialEmptyState`).

## Proposal

Interactive dual-theme prototype: [`ui-prototype.html`](ui-prototype.html).

### 1. Sender Hostname in `DirectFileMode` & Heads-Up Arrival Notification

- **`tailscaled` (`tailscaled/patches/07-android-taildroid-extension.patch`):**
  - Thread the authenticated sender node's Tailnet hostname (`h.Peer().ComputedName()`, falling back to empty string when unavailable) from `feature/taildrop`'s DirectFileMode PUT handler into `SetDirectFileReceivedHook(func(path, sender string))`.
  - Pass `--es sender <hostname>` as separate `exec.CommandContext` argv entries on `ACTION_TAILDROP_RECEIVED` (zero shell interpolation; omit or pass empty when unavailable or containing NUL).
- **Companion (`TaildropReceivedReceiver.kt`):**
  - Keep channel ID `taildrop_received` (cleanly refreshed on uninstall/reinstall) and raise importance from `IMPORTANCE_DEFAULT` to `NotificationManager.IMPORTANCE_HIGH` so Android / HyperOS display heads-up banners on arrival without abusing call/ongoing/live-update categories.
  - Notification layout:
    - With sender: Title = `收到来自 <sender> 的文件 <filename>` (EN: `Received <filename> from <sender>`), Subtitle = `已保存至 <shortFolder>` (EN: `Saved to <shortFolder>`), with `BigTextStyle` so long filenames/paths expand cleanly.
    - Without sender (fallback): Title = `收到文件 <filename>` (EN: `Received <filename>`), Subtitle = `已保存至 <shortFolder>`.
    - Tapping the notification continues to open TailDroid directly on `Tab.Taildrop` (`ACTION_OPEN_TAILDROP`).

### 2. Received Files Interactions & System File Manager Location

- **Tap row:** Continues to **open the file** directly (`ACTION_VIEW` via MediaStore / `FileProvider`).
- **Trailing quick icon:** Continues to **Share** (`ACTION_SEND`).
- **Long-press menu:** Offers **`Locate file` (`定位文件`)** and **`Share` (`分享`)** (removing redundant `Open` since tapping the row already opens).
- **`Locate file` intent (`ReceivedFiles.kt`):**
  - Launches `Intent(Intent.ACTION_VIEW)` with `DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:<relativeParentDir>")` and MIME type `DocumentsContract.Document.MIME_TYPE_DIR` (`vnd.android.document/directory`), verified on `emulator-5580` to open directly inside `/sdcard/Download/Taildrop` or any custom `/sdcard/...` folder.
  - Falls back cleanly to `DownloadManager.ACTION_VIEW_DOWNLOADS` or a non-crashing Toast if a ROM lacks `DocumentsUI`.

### 3. Custom Taildrop Save Folder Polish & Hardening

- **Enhanced Save Folder dialog (`TaildropScreen` / `TaildropMiuix` / `TaildropMaterial`):**
  - Keeps inline editable path input (default `/sdcard/Download/Taildrop`) with real-time validation matching `ctl` / `tailscaled` path rules (must be under `/sdcard/...` or `/storage/emulated/0/...`, safe segments, no `..` or control chars).
  - Adds a **`Pick folder` (`选择文件夹`)** action launching `ActivityResultContracts.OpenDocumentTree` and mapping primary-storage tree URIs (`primary:<rel>`) cleanly into `/sdcard/<rel>`.
  - Adds a **`Default` (`恢复默认`)** quick-reset button when the current draft differs from `/sdcard/Download/Taildrop`.
  - Saving continues to run `taildroid-ctl config set TAILDROP_DIR <path>` which persists `runtime.conf` and hot-reloads `tailscaled` via `POST /localapi/v0/taildroid/taildrop`.
- **Edge-case fixes:**
  - Fix `ctl/src/main.rs` fallback rollback so a restart error restores the prior `TAILDROP_DIR` config before returning.
  - Normalize `/sdcard/...` vs `/storage/emulated/0/...` consistently across `ctl`, `ReceivedFiles`, and `TaildropReceivedReceiver`.

### 4. Official Taildrop Target Parity & Translucent Share Sheet Overlay

- **Official target eligibility (`TailscaleClient.kt`, `TaildroidApp.kt`, `ShareToTaildropActivity.kt`, `PeerDetailUiState.kt`):**
  - Decode `PeerStatus.TaildropTarget` (`Int` enum from `ipnstate`) in `TailscaleStatusParser`.
  - Eligible Taildrop targets match official Tailscale rules: `TaildropTarget == 0 (Available)` (online & ready) or `TaildropTarget == 4 (Offline)` (eligible same-user / explicitly granted peer currently offline, shown clearly as `Offline` and sorted below online targets; strictly excluding `OwnedByOtherUser` (`6`), `NoPeerAPI` (`1`), `MissingCap` (`3`), `UnsupportedOS` (`8`), etc.).
  - Re-validate target eligibility when returning from file selection in `PeerDetail`.
- **Translucent Share Overlay (`ShareToTaildropActivity.kt`, `AndroidManifest.xml`, `res/values/styles.xml`):**
  - Configure `ShareToTaildropActivity` with a dedicated translucent overlay theme (`Theme.TailDroid.ShareOverlay`: `windowIsTranslucent=true`, transparent window background, edge-to-edge).
  - Remove the legacy `shareOnly` bare `Text` + `TextButton` scaffold completely.
  - Present the native `MiuixSheet` / `ModalBottomSheet` directly over the caller app with a compact shared-files summary pill (`1 file · report.pdf` or `3 files · 4.2 MB`), modernized target rows (OS icon badge + online/offline dot + hostname + IP + `Offline` tag if offline), icon-led empty state when no eligible targets exist, and immediate `finish()` on scrim dismiss or Back.
- **App-wide legacy cleanup (`SplitTunnelMiuix.kt`, `SplitTunnelMaterial.kt`):**
  - Replace the bare `Text` empty-search placeholder with `MiuixEmptyState` / `MaterialEmptyState`.

## Alternatives

- **Use Android Live Updates / Ongoing / Call notification category for arrival alerts:** Rejected because those categories are reserved for active calls, navigation, or ongoing progress; standard `IMPORTANCE_HIGH` is the canonical Android heads-up banner mechanism for one-shot arrivals.
- **Keep a full opaque page behind `ShareToTaildropActivity`:** Rejected by the owner in favor of a zero-clutter translucent sheet directly over the source app.
- **Rename notification channel ID to `taildrop_received_v2`:** Declined by the owner since only the owner's devices currently have the app installed and uninstall/reinstall refreshes `taildrop_received` cleanly.

## Acceptance Criteria

- Sending a file via Taildrop from another Tailnet node (e.g. `kotone`) triggers an `IMPORTANCE_HIGH` heads-up banner titled `收到来自 kotone 的文件 <filename>` (EN: `Received <filename> from kotone`) with subtitle showing the save folder, and tapping opens `Tab.Taildrop`.
- Tapping a received file row opens the file directly; long-pressing offers `Locate file` (opening the parent folder in system Files) and `Share`.
- Changing `Save Folder` via either the folder picker or typed path validates inline, updates `runtime.conf`, hot-reloads `tailscaled` via LocalAPI, and saves subsequent arrivals to the new folder without restarting `tailscaled`.
- Friend/cross-user shared devices with `TaildropTarget == 6 (OwnedByOtherUser)` never appear as Taildrop targets in `Taildrop`, `ShareToTaildropActivity`, or `PeerDetail`.
- Sharing files from another Android app opens a translucent Miuix / Material 3 bottom sheet directly over the source app with zero bare legacy background UI; dismissing finishes the activity cleanly.

## Risks

- Android does not provide a universal public Intent to highlight a specific file inside third-party file managers; `Locate file` opens the containing directory (`vnd.android.document/directory`), which is standard across AOSP and HyperOS `DocumentsUI`.
- Devices upgrading in-place without uninstalling keep the existing `IMPORTANCE_DEFAULT` setting for `taildrop_received` until the user enables floating notifications in system settings or reinstalls (explicitly accepted by the owner).

## Checklist

- [x] **Design Sign-Off:** Owner reviews and approves [`ui-prototype.html`](ui-prototype.html).
- [x] **Wave 1 — Slice 1 (`tailscaled` + `ctl`):** Thread sender hostname through `feature/taildrop` -> `feature/taildroid` -> `ACTION_TAILDROP_RECEIVED`, fix `ctl` fallback rollback and path normalization, verify Go & Rust tests.
- [x] **Wave 1 — Slice 2 (Companion Taildrop, Notifications & Share Overlay):** Parse `TaildropTarget`, upgrade `taildrop_received` to `IMPORTANCE_HIGH` + new copy, add `Locate file` intent + swapped long-press menu, add Save Folder picker/validation/reset, convert `ShareToTaildropActivity` to translucent overlay, clean `SplitTunnel` bare empty text, EN/ZH strings + JVM tests.
- [x] **Wave 2:** Two-pass aggregate review, `just verify release`, live E2E on `emulator-5580`, docs sync (`ui-screens.md`, `docs/README.md`), and archive to `docs/proposals/implemented/`.

## Result

Implemented on local `main` across `57710f8`, `1a9b0c8`, `9ed15ed`, `974e21e`, and `90e1f50`, shipping in unified signed release artifact `dist/TailDroid-0.1.0.apk` (`15,517,475` bytes, `app 0.1.0 (85)`, `module 0.1.0 (1033)`). Also included the owner-reported flagless reconnect fix (`TailscaleClient.up()` invoking bare `tailscale up` when no flags are passed, preventing `"changing settings via 'tailscale up' requires mentioning all non-default flags"` on devices with non-default prefs such as `--accept-routes=true`).

### Verification

- **Automated release gate (`ANDROID_HOME=/Users/kmou424/Android/sdk just verify release`):** Exited `0`:
  - Go: `feature/taildrop` and `feature/taildroid` tests + `-race` + `GOOS=android GOARCH=arm64` cross-compile passed.
  - Rust: `cargo fmt --check`, `cargo clippy --all-targets -- -D warnings`, and `37/37` tests passed.
  - Python: `81/82` passed (`1` skipped Linux-only inotify check), including CLDR plural-aware EN/ZH resource catalog parity.
  - Gradle / Android: `ktlintCheck` clean, `217/217` JVM unit tests passed (including `ToolkitIsolationTest` and `TaildroidContrastTest`), `0` middle dots (`·`, U+00B7) in `app/src/main/`, and `verify_release.py` passed 16 KB ELF/zipalign and APK v2/v3 signing checks.
- **Live E2E on `emulator-5580` (Android 17 / HyperOS 4 / KernelSU):**
  - Clean uninstall + reinstall of `dist/TailDroid-0.1.0.apk` (`app=85`, `module=1033`): `ACTION_TAILDROP_RECEIVED` broadcast with `--es sender kotone` created channel `taildrop_received` at `importance=4` (`mImportance=HIGH`, `isNoisy=true`) with title `Received demo.pdf from kotone` and subtitle `Saved to Download/Taildrop`.
  - Verified `ACTION_VIEW` + `vnd.android.document/directory` opens `DocumentsUI` directly into `Download/Taildrop`.
  - Verified `ShareToTaildropActivity` renders as a true translucent overlay sheet (`Theme.TailDroid.ShareOverlay`) directly over the dimmed caller app with zero legacy backdrop and official-parity `TaildropTarget` rows.
  - Verified Disconnect → Connect with `--accept-routes=true` reconnects cleanly to `Connected` with zero `tailscale up` flag errors and zero TailDroid `AndroidRuntime:E` crashes in `logcat`.
