# Proposal: Split Companion App & Root Module Versioning and Overview Module Health State Machine

Accepted: 2026-12-01

## Problem

1. **Monolithic version coupling:** `app/build.gradle.kts` and `scripts/package_two_in_one.py` stamp both the Companion APK and the embedded Root module (`module.prop`) with the same repository commit count (`git rev-list --count HEAD`). Every Companion UI or documentation commit bumps `BuildConfig.VERSION_CODE`, falsely triggering `Root module needs an update` banners on devices whose `tailscaled` and `taildroid-ctl` binaries have not changed.
2. **Incomplete module health detection (especially pending reboot):** `TaildroidViewModel` currently only checks whether `/data/adb/modules/taildroid/bin/taildroid-ctl` is executable and compares `moduleVersionCode == BuildConfig.VERSION_CODE`. It cannot distinguish:
   - a freshly installed or newly upgraded module staged in `/data/adb/modules_update/taildroid/` (or marked with `/data/adb/modules/taildroid/update`) where the user has not rebooted yet (`PendingReboot`),
   - a module disabled (`/data/adb/modules/taildroid/disable`) or marked for removal (`/data/adb/modules/taildroid/remove`) in Magisk / KernelSU / APatch, or
   - a Companion app that is older than the installed Root module (`Newer`) vs an outdated Root module (`Outdated`).

## Proposal

Adapted from the sibling Sakiko split-versioning contract (`517b9d5`) and extended with direct `/data/adb/modules_update/taildroid/module.prop` verification so pending-reboot detection works accurately for both in-app installs and external flashes in Magisk / KernelSU / APatch.

### 1. Independent Companion App & Root Module Version Codes

- **Companion App (`BuildConfig.VERSION_CODE` / `VERSION_NAME`):**
  - `versionCode` remains `git rev-list --count HEAD`.
  - `versionName` uses the latest `v[0-9]*` tag (default `0.1.0`), appending `-dirty` only when `app` or module runtime paths have uncommitted changes.
- **Root Module (`BuildConfig.MODULE_VERSION_CODE` / `MODULE_VERSION_NAME`):**
  - `MODULE_VERSION_CODE_OFFSET = 1000`.
  - `moduleVersionCode = 1000 + git rev-list --count HEAD -- ctl module third_party/tailscale scripts/build_ctl.py scripts/build_tailscale.py`. The `+1000` offset guarantees strict monotonicity above all prior monolithic releases (e.g. `63`).
  - `moduleVersionName` uses the latest `v[0-9]*` tag, appending `-dirty` only when those module runtime paths are dirty.
  - Exposed via `BuildConfig.MODULE_VERSION_CODE`, `BuildConfig.MODULE_VERSION_NAME`, and `AndroidManifest.xml` `<meta-data>` entries `moe.kmou424.taildroid.MODULE_VERSION_CODE` and `moe.kmou424.taildroid.MODULE_VERSION_NAME`.
- **Unified Packaging & Self-Reinstall Guard:**
  - `module/module.prop.in` adds `appVersionCode=@APP_VERSION_CODE@` alongside `version=@MODULE_VERSION@` and `versionCode=@MODULE_VERSION_CODE@`.
  - `module/customize.sh` `is_companion_self_reinstall()` compares `appVersionCode` first (falling back to `versionCode` for legacy archives).
  - `scripts/package_two_in_one.py` parses both `aapt2 dump badging` (App version) and `aapt2 dump xmltree` (Manifest `MODULE_VERSION_*`) and stamps all three fields into `module.prop`.
  - `scripts/verify_release.py` independently audits `module.prop` `version` / `versionCode` against Manifest `MODULE_VERSION_*` and `module.prop` `appVersionCode` against APK `versionCode`.

### 2. Single-Shot Root Module Probe & Pending-Reboot Detection

- **Filesystem Probe (`core/ModuleProbe.kt`):**
  - Runs a single root shell probe inspecting:
    - `/data/adb/modules/taildroid/module.prop` (live `version`, `versionCode`)
    - `/data/adb/modules/taildroid/bin/taildroid-ctl` (executable check)
    - `/data/adb/modules/taildroid/{disable,remove,update}` markers
    - `/data/adb/modules_update/taildroid/module.prop` (staged `version`, `versionCode`)
- **Companion `BOOT_COUNT` Store (`core/PendingRebootStore.kt`):**
  - Records `(stagedModuleVersionCode, Settings.Global.BOOT_COUNT)` immediately after an in-app `ModuleSelfInstaller.install()` succeeds, and auto-clears whenever `BOOT_COUNT` advances or `BuildConfig.MODULE_VERSION_CODE` changes.
- **Resolution Logic (`resolveModuleHealth`):**
  1. `RootDenied`: root access rejected.
  2. `PendingRemoval`: `/data/adb/modules/taildroid/remove` exists.
  3. `Disabled`: `/data/adb/modules/taildroid/disable` exists.
  4. `PendingReboot`: `stagedVersionCode == expectedModuleVersionCode`, OR (`updateFlag` is set and `stagedVersionCode == null` and `pendingRebootRecorded`), OR (`pendingRebootRecorded` and live module version does not yet match `expectedModuleVersionCode`). Note: if `stagedVersionCode != null && stagedVersionCode < expectedModuleVersionCode`, fall through to `Outdated` so a stale staged archive does not mask a needed upgrade.
  5. `Missing`: neither live `taildroid-ctl` nor staged `modules_update/taildroid/module.prop` exists.
  6. `Outdated`: live `moduleVersionCode < expectedModuleVersionCode`.
  7. `Newer`: live `moduleVersionCode > expectedModuleVersionCode`.
  8. `Error`: module present but `taildroid-ctl status --json` failed or `module.prop` unreadable.
  9. `Ready`: live `moduleVersionCode == expectedModuleVersionCode` and `taildroid-ctl` status succeeded.

### 3. Overview Banner State Machine, Daemon & Status, and About UI

- **Overview Top Banner (`OverviewUiState.alert`):**
  - Surfaces deterministic banners for `RootDenied` (Error), `PendingRemoval` (Warning), `Disabled` (Warning), `PendingReboot` (Info/Warning — "Reboot to activate update"), `Missing` (Error), `Outdated` (Warning), `Newer` (Warning — "Update Companion app"), `Error` (Error), and `Ready + DaemonDown` (Error).
  - Tapping any banner opens `RuntimeScreen` (`Daemon & Status`).
- **Daemon & Status (`RuntimeScreen`):**
  - Compares against `BuildConfig.MODULE_VERSION_CODE` for self-install eligibility (`Missing` and `Outdated` only — hides install/update when `PendingReboot`, `Newer`, `Disabled`, or `PendingRemoval`).
  - When `PendingReboot` is active, surfaces a clear status notice and an in-app **Reboot device** action (available in `RuntimeScreen` and its menu) protected by a **secondary `ConfirmDialog`** before executing root `svc power reboot || /system/bin/reboot`.
- **About (`AboutUiState`):**
  - Displays Companion App version (`v<appVersion> (<appCode>)`) and Root Module version separately (showing installed module `version (code)` and bundled target when differing, with zero middle dots `·`).

## Acceptance Criteria

- Pure `app/` or `docs/` commits increment `BuildConfig.VERSION_CODE` while leaving `BuildConfig.MODULE_VERSION_CODE` unchanged.
- `just verify release` stamps and verifies `appVersionCode`, `versionCode`, and `version` independently in `module.prop` and passes all Rust, Python, ktlint, and JVM tests.
- On `emulator-5580`, installing the updated Unified package via `ksud module install` without rebooting immediately transitions Overview from `Outdated` to `PendingReboot` (showing the reboot banner and hiding `Update module`), and after rebooting transitions cleanly to `Ready` with zero health banner.
- Installing an updated app-only APK after reboot leaves `ModuleHealth.Ready` intact with zero false `Outdated` banner.

## Checklist

- [ ] **Slice 1 (Build, Module & Packaging):** Split versions in `app/build.gradle.kts`, `AndroidManifest.xml`, `module/module.prop.in`, `module/customize.sh`, `scripts/{toolchain,package_two_in_one,verify_release,test_build_scripts}.py`.
- [ ] **Slice 2 (Companion Runtime Probe, State Machine & UI):** Implement `ModuleProbe`, `PendingRebootStore`, `ModuleHealth` state machine, Overview banners, Runtime pending-reboot UI + confirmed reboot action, About version display, EN/ZH strings, and JVM unit tests.
- [ ] **Wave 2:** Two-pass aggregate code review, `just verify release`, live E2E on `emulator-5580` (verifying `Outdated` -> `PendingReboot` after `ksud module install` -> `Ready` after reboot!), sync docs (`docs/design/ui-screens.md`, `docs/README.md`), and close proposal to `docs/proposals/implemented/`.
