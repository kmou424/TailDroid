# Sub-Proposal 03: Clean-Room Companion App with Dual Miuix + Material 3 Expressive Design Systems

Parent proposal: [proposal.md](proposal.md)

## Scope

Build the `TailDroid` **Companion app** (`TailDroid`, `moe.kmou424.taildroid`) cleanly from scratch in Kotlin + Jetpack Compose with zero copied code or assets from `AGPL-3.0` projects, featuring runtime-switchable **Miuix** and **Material 3 Expressive** design systems modeled on `KernelSU` Manager's proven dual-UI architecture and `Sakiko`'s Miuix visual discipline.

## 1. Technical Stack & Build Baseline

- **Display Name / Application ID:** `TailDroid` / `moe.kmou424.taildroid`
- **Target platform:** `arm64-v8a` only, `minSdk = 31` (native Android 12+ dynamic color / Monet and modern edge-to-edge APIs), `compileSdk = release(37) { minorApiLevel = 2 }`, `targetSdk = 37`, `buildToolsVersion = "36.1.0"`, Java 21 bytecode.
- **Core libraries (pinned in `gradle/libs.versions.toml`):**
  - Kotlin `2.4.x`, AGP `9.x`, Compose BOM `2026.05.00`+
  - `kotlinx-serialization-json` (for `tailscale status --json`, `tailscale netcheck --format=json`, and `taildroid-ctl status --json`)
  - `androidx.datastore:datastore-preferences` (UI mode, color mode, seed color, palette style, local app preferences)
  - `com.github.topjohnwu.libsu:core` `6.0.0` (root shell execution against canonical `/data/adb/modules/taildroid/bin/*` paths; zero implicit `PATH` probing)
  - **Miuix stack** (`top.yukonga.miuix.kmp` `0.9.5-beta03` or latest verified release): `miuix-ui-android`, `miuix-preference-android`, `miuix-icons-android`, `miuix-glass-android`, `miuix-blur-android`, `miuix-nav-android`
  - **Material 3 Expressive stack:** `androidx.compose.material3:material3` (`1.5.x` Expressive release providing `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `ShortNavigationBar`), `com.materialkolor:material-kolor` (unified dynamic/AMOLED/seed color generation matching `KernelSU`), `androidx.compose.material:material-icons-extended` (R8-shrunk in release)
  - Build-time quality & hygiene: `ktlint`, `aboutlibraries` (build-time license catalog generation, audited via a `verifyRuntimeDependencies` Gradle task matching `Sakiko` so runtime bloat never ships in release APKs).

## 2. Dual-Theme UI/UX Design Specification (Authoritative Contract)

The Coordinator owns the UI/UX specification; implementation workers execute strictly against the durable design docs and interactive prototype without inventing alternate layouts, ad-hoc colors, or hybrid widgets:

- Project UI design system: [docs/standards/ui-design-system.md](../../../standards/ui-design-system.md)
- Per-screen specifications: [docs/design/ui-screens.md](../../../design/ui-screens.md)
- Interactive dual-theme prototype: [ui-prototype.html](ui-prototype.html)

The summary below captures the initial Core v1 baseline; where details were refined during UI polish (native Miuix/Material 3 Expressive floating bottom bar with `floatingBottomBar = true` toggle, calm Overview with dedicated `RuntimeScreen`, `values-zh` i18n, Adaptive Icon, and `ToolkitIsolationTest`), `docs/design/ui-design-system.md` and `docs/design/ui-screens.md` are authoritative.

### 2.1 Architecture: `KernelSU`-Style `UiMode` Dispatch with Shared Immutable State

Abstracting Miuix and Material 3 behind a single lowest-common-denominator widget wrapper flattens both design languages — breaking Material 3 Expressive's grouped segmented surfaces (`SegmentedList`, `TonalCard`, `ShortNavigationBar`, `ExpressiveSwitch`) and Miuix's HyperOS glass/backdrop ergonomics (`GlassTopAppBar`, `layerBackdrop`, `GlassNavigationBar`, squircle `Card`, `SwitchPreference`/`GlassDropdownPreference`).

Instead, `taildroid` follows `KernelSU` Manager's proven 3-layer separation:

1. **Layer 1 — Shared Domain, Repositories, and Screen State (`core/` + `ui/screen/<feature>/<Feature>UiState.kt` & `<Feature>Screen.kt`):**
   - Zero `miuix` or `material3` UI imports inside ViewModels, repositories, or `<Feature>UiState` / `<Feature>Actions`.
   - Each screen package owns:
     - `<Feature>UiState.kt`: immutable UI state + `<Feature>Actions` callback bundle.
     - `<Feature>Screen.kt`: binds ViewModel / `StateFlow` / navigator and dispatches purely on `LocalUiMode.current`:
       ```kotlin
       when (LocalUiMode.current) {
           UiMode.Miuix -> <Feature>ScreenMiuix(state, actions)
           UiMode.Material -> <Feature>ScreenMaterial(state, actions)
       }
       ```
   - Lifecycle-aware foreground refresh only (`repeatOnLifecycle(Lifecycle.State.STARTED)`); zero background polling timers or wakelocks when the app is not visible.
2. **Layer 2 — Shared Theme Settings & Semantic Tokens (`ui/theme/`):**
   - `UiMode`: `Miuix("miuix")` | `Material("material")`, provided via `LocalUiMode = staticCompositionLocalOf { UiMode.Miuix }`.
   - Default `UiMode` on first launch: detect HyperOS/MIUI (`ro.miui.ui.version.name` non-empty -> `UiMode.Miuix`; otherwise `UiMode.Material`), always runtime-switchable in Settings without restarting the Activity or losing back-stack/ViewModel state.
   - Unified `AppThemeSettings` driving **both** `MiuixTaildroidTheme` (`MiuixTheme` + `ThemeController(colorSchemeMode, keyColor, paletteStyle, colorSpec)`) and `MaterialTaildroidTheme` (`MaterialExpressiveTheme(motionScheme = MotionScheme.expressive())` + `materialKolor` animated scheme):
     - `uiMode`: `Miuix` | `Material`
     - `colorMode`: `System` | `Light` | `Dark` | `Amoled`
     - `keyColor`: `0` (Dynamic Wallpaper Monet / Material You) or curated seed color palette (default slate-indigo `#3B5BDB`)
   - `TaildroidDesignTokens`: single source of truth for non-brand semantic status tones, spacing scale, touch targets (`>= 48.dp`), icon sizes, and tabular numeral typography (`fontFeatureSettings = "tnum"` for IPv4/IPv6 addresses, latency `ms`, throughput, and PIDs).
   - Five WCAG AA (`>= 4.5:1`) verified `StatusTone` pairs (light + dark), guarded by a JVM unit test (`TaildroidContrastTest`):
     - `POSITIVE`: Connected / Direct P2P / Healthy (`#0E4F28` on `#D8F5E2` light; `#A6F4C5` on `#143524` dark)
     - `INFO`: DERP Relayed / Syncing / Active Transfer (`#174EA6` on `#DCE8FF` light; `#A8C7FA` on `#172C4D` dark)
     - `WARNING`: Needs Login / Module Mismatch / Stopped (`#7D3400` on `#FFEED6` light; `#FFD699` on `#3A2510` dark)
     - `ERROR`: Daemon Failed / Root Denied (`#93000A` on `#FFDAD6` light; `#FFB4AB` on `#42171B` dark)
     - `NEUTRAL`: Offline / Idle / Reserved Seam (`#334155` on `#ECEFF4` light; `#DCE1EA` on `#23262C` dark)
3. **Layer 3 — Dual Idiomatic Renderers (`<Feature>Miuix.kt` / `<Feature>Material.kt` + `ui/component/`):**
   - Cross-mode dispatched shell components: `ui/component/bottombar/` (`BottomBar` + `BottomBarMiuix` / `BottomBarMaterial` + `NavigationRailMiuix` / `NavigationRailMaterial`), `ui/component/dialog/` (`DialogMiuix` / `DialogMaterial`), `ui/component/statustag/` (`StatusTagMiuix` / `StatusTagMaterial`).
   - Mode-specific component libraries:
     - `ui/component/miuix/`: `MiuixPageScaffold` (adapted from `SakikoPageScaffold` with opaque `layerBackdrop`, `GlassTopAppBar(expandable = true, progressiveBlur = true)`, `overScrollVertical()`, `scrollEndHaptic()`, `PullToRefresh`, sibling `overlay` outside backdrop), `MiuixCircleIcon`, `MiuixSettingRows` (`SwitchPreference`, `ArrowPreference`, `GlassDropdownPreference`), `SuperSearchBar`.
     - `ui/component/material/`: `ExpressiveScaffold` (`LargeTopAppBar` / `TopAppBar` with `exitUntilCollapsedScrollBehavior` + `PullToRefreshBox`), `SegmentedList` (Expressive grouped items with outer `20.dp` / inner `4.dp` corners and `2.dp` gaps), `TonalCard` (`surfaceContainerLow` / `surfaceContainer`), `ExpressiveSwitch`, `ExpressiveDialog`, `ExpressiveMenu`.

| Surface / Pattern | `UiMode.Miuix` (HyperOS Idiom — `Sakiko` + `KernelSU`) | `UiMode.Material` (Material 3 Expressive Idiom — `KernelSU` + Official Compose M3) |
| --- | --- | --- |
| **Theme Wrapper** | `MiuixTheme` (`ThemeController` + `GlassDefaults.style(isDark)`) | `MaterialExpressiveTheme` (`MotionScheme.expressive()`, `materialKolor` animated scheme, AMOLED support) |
| **Top-Level Navigation** | Shared `HorizontalPager` + floating centered `GlassNavigationBar` capsule over `layerBackdrop` (Compact) / `NavigationRailMiuix` (Medium/Expanded split-pane) | Shared `HorizontalPager` + `ShortNavigationBar` (`surfaceContainer`, Filled/Outlined icon pairs, Compact) / `NavigationRailMaterial` (Medium/Expanded) |
| **Drill-Down Navigation** | Shared type-safe `NavDisplay` / `Navigator` with `NavTransitions.MiuixDefault` | Shared type-safe `NavDisplay` / `Navigator` with M3 shared-axis horizontal transitions & predictive back |
| **Page Chrome & Scroll** | `GlassTopAppBar(expandable = true, progressiveBlur = true)` + `MiuixScrollBehavior` + `overScrollVertical()` + `scrollEndHaptic()` + `PullToRefresh` | `LargeTopAppBar` (top-level) / `TopAppBar` (drill-down) with `exitUntilCollapsedScrollBehavior` + M3 `PullToRefreshBox` + edge-to-edge `WindowInsets` |
| **Cards & Settings Groups** | Miuix squircle `Card` (`12.dp` horizontal margin, `12.dp` gap) + `SmallTitle` + `SwitchPreference` / `ArrowPreference` / `GlassDropdownPreference` | M3 Expressive `SegmentedList` (`16.dp` horizontal padding, outer `20.dp` / inner `4.dp` corners) + `TonalCard` + `ExpressiveSwitch` + `ExpressiveMenu` |
| **Hero & Status** | Soft-tinted Hero `Card` with cropped status emblem, `StatusTagMiuix` pill, tactile Miuix `Button` | Elevated tonal Hero `TonalCard` (`RoundedCornerShape(24.dp)`), `StatusTagMaterial` pill, M3 Expressive pill `Button` / `FilledTonalButton` |
| **Sheets & Dialogs** | `OverlayBottomSheet` / `GlassBottomSheet` & `OverlayDialog` / `GlassDialog` mounted as siblings outside `layerBackdrop` | M3 `ModalBottomSheet` & `ExpressiveDialog` (`AlertDialog`) |

### 2.2 Information Architecture & Screen Specifications

Four top-level tabs inside the shared `HorizontalPager`, plus focused drill-down screens:

1. **Overview (Tab 1 — `screen/overview/`):**
   - **Module Health Gate Banner** (visible only when root is denied, module is missing, or `moduleVersionCode != BuildConfig.VERSION_CODE`): Explains mismatch clearly and offers one-tap in-app module self-install/update (flashing the Companion APK via root manager CLI when `ALLOW_SELF_MODULE_INSTALL` is true) or `Open Doctor`.
   - **Hero Connection Card:**
     - Displays state title (`Connected`, `Connecting`, `Needs Login`, `Stopped`, `Daemon Down`), semantic `StatusTag` (`Direct` / `DERP <region>` / `Offline`), Tailnet name & MagicDNS hostname, and a primary power action (`Connect` / `Disconnect` / `Start Daemon`).
     - Inline `Needs Login` banner with auth URL copy & open-in-browser action when backend state is `NeedsLogin`.
     - Compact one-tap copy chips for Tailscale IPv4 (`100.x.y.z`) and IPv6 (`fd7a:...`) in tabular monospace.
   - **2x2 Telemetry Bento Grid:**
     - Online Peers (`online / total`, jumps to Peers tab)
     - Exit Node (`None` or active node name, opens Exit Node picker)
     - Home DERP (`<region>` + latency `ms`, opens Netcheck)
     - Session Traffic (compact `RX` / `TX` formatted bytes)
   - **Runtime & Standby Card:**
     - `tailscaled` daemon status + PID + version, quick `Restart Daemon` action.
     - Reserved **Standby / Wake Enhancer** row displaying `Standard (Always-On)` in Core v1 (informational badge marking the extension seam for the follow-up Wake Enhancer proposal).

2. **Peers (Tab 2 — `screen/peers/`):**
   - Search bar (`SuperSearchBar` in Miuix / M3 `SearchBar` in Material) + filter chips (`All`, `Online`, `Exit Nodes`, `Subnets`).
   - Sorted list (online first, alphabetical within group): hostname, OS indicator, primary Tailscale IP (tabular mono), path `StatusTag` (`Direct`, `DERP`, `Idle`), and Exit Node / Subnet markers.
   - **Peer Detail (`PeerDetailScreen`):**
     - Identity block (hostname, DNSName, OS, Tailscale IPv4 & IPv6 with one-tap copy).
     - Path & Reachability block (endpoint / DERP relay, RX/TX counters, last seen, interactive `Ping Peer` running `tailscale ping -c 1` with live latency readout).
     - Actions: `Use as Exit Node` / `Clear Exit Node` (when peer offers exit node), `Send File via Taildrop` (opens SAF picker targeting this peer).

3. **Taildrop (Tab 3 — `screen/taildrop/` + `ShareToTaildropActivity`):**
   - **Receive Panel:** Shows configured receive directory (`/sdcard/Download/Taildrop`), on-demand `Receive Waiting Files` button (invokes `taildroid-ctl taildrop receive --once` and scans received files into MediaStore), plus an explicit foreground receive toggle while expecting files (no permanent background polling).
   - **Send Panel:** Pick files via Android SAF (`OpenMultipleDocuments`) -> select online target peer -> push via `tailscale file cp` inside foreground `TaildropTransferService` with progress notification and cancel action.
   - **Android Share Target (`ShareToTaildropActivity`):** Handles `ACTION_SEND` and `ACTION_SEND_MULTIPLE` cleanly with a peer-picker sheet matching the active `UiMode`.
   - **Recent Received Files:** Lists recently received files with open/share actions.

4. **Settings (Tab 4 — `screen/settings/` + Drill-Downs):**
   - **Appearance (`ColorPaletteScreen` / inline section):**
     - `UI Style` (`Miuix` / `Material 3 Expressive`) with live instant switch
     - `Color Mode` (`Follow System` / `Light` / `Dark` / `AMOLED Dark`)
     - `Accent Color` (`Dynamic Wallpaper` + curated seed swatches)
   - **Tailscale Account & Routing:**
     - `Accounts` (`AccountsScreen`: list/switch accounts via `tailscale switch --list`, add account, logout)
     - `Exit Node` (`ExitNodePickerScreen`: None, Suggested, peer list, `Allow LAN Access` toggle)
     - `Subnet Routes` (`SubnetRoutesScreen`: `Accept Routes` toggle + advertise CIDR editor)
     - `DNS & Access`: `Accept DNS (MagicDNS)`, `Tailscale SSH`, `Shields Up`
   - **Daemon & Module:**
     - `Auto-Start on Boot`, `Networking Mode` (`Kernel TUN` / `Userspace`), `Custom Control Server` (Headscale URL), `Taildrop Folder`
     - `Diagnostics`:
       - `NetcheckScreen` (`tailscale netcheck --format=json` — UDP, IPv4/IPv6, mapping varies, hairpinning, sorted DERP latency bars)
       - `LogViewerScreen` (segmented switch between `Daemon` and `Service` logs from `taildroid-ctl logs`, search filter, copy/export)
       - `ModuleDoctorScreen` (`taildroid-ctl doctor --json` checklist with pass/warn/fail pills)
   - **About (`AboutScreen` + `LicenseListScreen` + `LicenseDetailScreen`):**
     - App version, installed module version, `tailscaled` version, repository attribution, third-party open-source notices (Tailscale `BSD-3-Clause`, `anet` `MIT`, Miuix / `libsu` / Jetpack Compose / `materialKolor` `Apache-2.0`, and functional inspiration acknowledgement for `ArchChen1/Magisk-Tailscaled-GUI`), and `taildroid` license viewer.

5. **System Integration:**
   - **Quick Settings Tile (`TailscaleTileService`):** Displays `Connected` / `Disconnected` / `Unavailable` state and toggles `tailscale up` / `tailscale down` via root shell without launching the Activity.

## 3. Clean-Room & Compliance Guardrails

- Zero source files, Kotlin classes, XML layouts, drawables, or string catalogs copied from `ArchChen1/Magisk-Tailscaled-GUI`, `tailscaled-reborn`, or `KernelSU` (KernelSU is studied solely for architectural reference; all `TailDroid` code is written clean-room under `TailDroid`'s chosen standard license).
- All root commands invoke canonical `/data/adb/modules/taildroid/bin/taildroid-ctl` and `/data/adb/modules/taildroid/bin/tailscale --socket=/data/adb/taildroid/run/tailscaled.sock` with strict argument escaping/validation — no unescaped shell interpolation.
- Release builds enable R8 (`isMinifyEnabled = true`, `isShrinkResources = true`), `localeFilters += listOf("en", "zh")`, and pass `verifyRuntimeDependencies` ensuring zero forbidden libraries reach `releaseRuntimeClasspath`.

## Inputs

- Canonical Root module contract from Sub-Proposal 02 (`taildroid-ctl` JSON schema and `/data/adb/taildroid/` layout).
- `KernelSU` Manager architectural reference (`UiMode` / `LocalUiMode`, per-screen `<Feature>UiState` + `<Feature>Screen` -> `<Feature>Miuix` & `<Feature>Material`, `MaterialExpressiveTheme` + `MiuixTheme` `ThemeController`, `SegmentedList`, `ShortNavigationBar`).
- `Sakiko` Miuix visual discipline (`miuix 0.9.5-beta03` glass backdrop sampling, `GlassTopAppBar`, `GlassNavigationBar`, WCAG-verified `StatusTone` tokens).

## Non-Goals

- Implementing Wake Enhancer control UI beyond the reserved read-only status seam in Overview/Settings.
- Shipping an in-app GitHub self-update downloader.
- Supporting 32-bit `armeabi-v7a` ABIs.

## Done Condition

- `./gradlew :app:ktlintCheck :app:testDebugUnitTest :app:verifyRuntimeDependencies :app:assembleDebug` passes with exit code `0`.
- Unit tests cover: `tailscale status --json` and `netcheck` JSON parsers, `taildroid-ctl` response/config codecs, shell-argument escaping, `AppThemeSettings` / `UiMode` persistence, and WCAG AA contrast conformance across all static `StatusTone` pairs.
- On-device UI verification confirms every top-level tab, drill-down screen, sheet/dialog, and live runtime toggle between `UiMode.Miuix` and `UiMode.Material` (in Light, Dark, and AMOLED modes) renders cleanly with no overlapping bars, broken blur sampling, or parity gaps.
