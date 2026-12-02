# TailDroid UI Design System

This document is the authoritative project-level UI/UX design system for the `TailDroid` Companion app (`moe.kmou424.taildroid`). It codifies the dual-theme architecture (**Miuix** and **Material 3 Expressive**), brand iconography, semantic tokens, navigation chrome, multi-language architecture, and toolkit-isolation guardrails.

- Interactive visual prototype: [`ui-prototype.html`](../proposals/implemented/2026-11-27-taildroid-initial-architecture/ui-prototype.html)
- Screen-by-screen specifications: [`ui-screens.md`](ui-screens.md)
- Architectural constraints: [`ADR 0004`](../adr/0004-clean-room-dual-theme-companion-app.md)

## 1. Design Principles

1. **Native Fidelity Over Cross-Toolkit Averaging:** `UiMode.Miuix` follows `compose-miuix-ui/miuix` (HyperOS) conventions and `UiMode.Material` follows official Material Design 3 Expressive (`m3.material.io` / `androidx.compose.material3` 1.5.x) conventions. Neither mode mimics the other, neither mode uses Bento grids, and neither mode copies third-party layouts wholesale.
2. **Breathing Room and Layered Disclosure:** Top-level screens use clean vertical card rhythm showing high-signal status and primary actions only. Operational telemetry, daemon controls, diagnostic checks, and detailed configuration belong in focused secondary screens instead of crowding the Overview or Settings root tabs.
3. **Domain-Native Tailscale Framing:** Every surface reflects real Tailscale and Root `tailscaled` workflows (connection state, MagicDNS/IP identity, exit node, network path/DERP, daemon runtime, Taildrop transfers, subnet routes) rather than Xposed/hook-manager conventions.
4. **Strict Runtime Isolation:** Miuix and Material 3 renderers never share theme wrappers, navigation hosts, pull-to-refresh chrome, or widgets across a `UiMode` boundary.

## 2. Dependency Alignment & Runtime Safety Contract

The [version catalog](../../gradle/libs.versions.toml) pins compatible Compose, Material 3 Expressive, and HyperOS 4 Miuix releases. Material 3 generates Tonal Spot seed schemes directly with `com.materialkolor:material-color-utilities` 6.0.0 (`SPEC_2025`); the separate `material-kolor` wrapper is absent from the runtime classpath. The [Android manifest](../../app/src/main/AndroidManifest.xml) overrides the Miuix blur library's minimum API; `supportsMiuixGlass()` gates glass components at API 33, with native non-glass Miuix components on API 31–32.

### Zero Cross-Toolkit Contamination (`ToolkitIsolationTest`)

A JVM unit test (`ToolkitIsolationTest`) enforces source-level toolkit boundaries on every test run:

- Files named for one toolkit and files in its component directory may reference only that toolkit. Shared files across the Companion app may reference neither toolkit directly. The test checks imports and fully qualified references.
- `TaildroidApp.kt` keys root shell composition on `appearance.uiMode` and dispatches to `MiuixShell` or `MaterialShell`. Never wrap `UiMode` switches in `movableContentOf`; ViewModel `StateFlow` preserves runtime state cleanly across switches without carrying stale toolkit nodes or `CompositionLocal` state.
- `MiuixShell` owns `miuix-nav` (`NavDisplay` with `NavTransitions.MiuixDefault`). `MaterialShell` owns a pure-Compose back-stack (`rememberSaveable` / snapshot state list + `BackHandler` + `AnimatedContent` driven by `MaterialTheme.motionScheme`), with zero `miuix-nav` dependency and zero reflection-dependent serialization.

## 3. Adaptive Launcher Icon & System Glyphs

The `TailDroid` emblem is a **3×3 Mesh Constellation** centered in the Adaptive Icon's `72dp` visible window (`18..90` on the `108dp` layer). Its full silhouette fits inside the central `66dp` safe circle: the top row and center column illuminate as a geometric **`T`**, flanked by softer peer nodes representing a Tailscale mesh network.

- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` & `ic_launcher_round.xml`:
  - [`ic_launcher_background`](../../app/src/main/res/drawable/ic_launcher_background.xml) — Midnight-to-royal-indigo gradient across the visible window, with a cyan highlight near its upper-right corner.
  - [`ic_launcher_foreground`](../../app/src/main/res/drawable/ic_launcher_foreground.xml) — White active nodes and rounded bridges with translucent ice-blue peer nodes and horizontal links.
  - [`ic_launcher_monochrome`](../../app/src/main/res/drawable/ic_launcher_monochrome.xml) — Android 13+ themed icon using the same geometry and opacity to distinguish active and passive nodes.
- `app/src/main/res/drawable/ic_qs_taildroid.xml` (`24×24`): High-contrast monochrome 3×3 mesh `T` glyph used for `TailscaleTileService` (Quick Settings tile) and `TaildropTransferService` foreground notifications.
- `AndroidManifest.xml` references `android:icon="@mipmap/ic_launcher"`, `android:roundIcon="@mipmap/ic_launcher_round"`, and `android:icon="@drawable/ic_qs_taildroid"` on `TailscaleTileService`.

## 4. Three-Layer Design Tokens (`TaildroidDesignTokens.kt`)

### Layer 1 & 2 — Spacing, Radii, Typography & Semantic Status Tones

| Token | `UiMode.Miuix` | `UiMode.Material` | Usage |
| --- | --- | --- | --- |
| `PageHorizontal` | `12.dp` | `16.dp` | Outer horizontal page gutter |
| `SectionGap` | `12.dp` | `16.dp` | Vertical rhythm between cards and grouped sections |
| `HeroPadding` | `18.dp` | `20.dp` | Internal padding of primary status cards |
| `CardPadding` | `16.dp` | `16.dp` | Standard `Card` `insideMargin` / container padding (never `0.dp` on custom content cards) |
| `HeroRadius` | `20.dp` (Miuix squircle) | `28.dp` (M3 Expressive extra-large) | Primary overview / runtime status card |
| `GroupOuterRadius` | `16.dp` (Miuix `Card`) | `20.dp` (`ListItemDefaults.segmentedShapes` outer) | Grouped settings and summary lists |
| `GroupInnerRadius` | N/A (single `Card`) | `4.dp` (`ListItemDefaults.segmentedShapes` inner, `2.dp` gap) | M3 Expressive segmented list rows |
| `IconBadgeSize` | `32.dp` circular tint | `36.dp` `RoundedCornerShape(12.dp)` tonal badge | Leading icons in navigation/settings lists |
| `TouchTargetMin` | `48.dp` | `48.dp` | Minimum interactive target size |
| `Numerals` | `fontFeatureSettings = "tnum"` (monospace for IPs/PIDs/CIDRs) | Same | Prevents layout jitter on live latency/address/traffic updates |

### WCAG AA Verified Semantic Status Tones (`>= 4.5:1`, tested by `TaildroidContrastTest`)

Both renderers show a foreground-colored dot before each `StatusTag` label.

| `StatusTone` | Light (`fg` on `bg`) | Dark (`fg` on `bg`) | Semantic Meaning |
| --- | --- | --- | --- |
| `POSITIVE` | `#0E4F28` on `#D8F5E2` | `#A6F4C5` on `#143524` | Connected, Direct P2P, Daemon Running, Healthy |
| `INFO` | `#174EA6` on `#DCE8FF` | `#A8C7FA` on `#172C4D` | DERP Relayed, Syncing, Active Transfer |
| `WARNING` | `#7D3400` on `#FFEED6` | `#FFD699` on `#3A2510` | Needs Login, Module Mismatch, Degraded |
| `ERROR` | `#93000A` on `#FFDAD6` | `#FFB4AB` on `#42171B` | Daemon Down, Root Denied, Failed |
| `NEUTRAL` | `#334155` on `#ECEFF4` | `#DCE1EA` on `#23262C` | Stopped, Offline, Reserved Seam |

### Theme Preferences (`AppThemeSettings`)

Persisted in Jetpack DataStore (`appearance`):

- `uiMode`: `Miuix("miuix")` | `Material("material")` (first-launch default: `Miuix` when `ro.miui.ui.version.name` is non-empty, otherwise `Material`)
- `floatingBottomBar`: `Boolean` (default **`true`**) — controls floating vs docked bottom navigation across **both** themes
- `colorMode`: `System` | `Light` | `Dark` | `Amoled`
- `keyColor` (Material 3 only): `0` follows Android's wallpaper colors; other choices use the curated `AppThemeSettings.seeds` palette. Both sources receive the same pure-black AMOLED surface overrides.

Miuix uses fixed HyperOS Light, Dark, and AMOLED palettes without Monet. Light cards are brighter than the page, and AMOLED uses a pure-black page with raised card surfaces. `TaildroidContrastTest` verifies WCAG AA (`≥ 4.5:1`) for Miuix primary and secondary buttons, their disabled states, and card text, plus key foreground/background roles across all Material 3 seeds and color modes.

Overview alerts use warning or error palettes with an outlined tint, a 42dp icon badge, and a distinct title and summary. Overview and Runtime share semantic hero palettes for running (green in Miuix, indigo in Material 3), offline (slate), and authentication (amber). Each palette has separate gradient stops, text, and medallion colors; running and authentication also have explicit action pairs. `TaildroidContrastTest` checks the foreground pairs against the gradients, banners, badges, and actions in Light, Dark, and AMOLED.

The language selection uses Android's locale storage described below.

## 5. Dual-Theme Component Contract

| Pattern | `UiMode.Miuix` (`compose-miuix-ui/miuix`) | `UiMode.Material` (Material 3 Expressive) |
| --- | --- | --- |
| **Theme Wrapper** | `MiuixTheme(ThemeController)` + `GlassDefaults.style(dark)` on API 33+ | `MaterialExpressiveTheme(colorScheme = …, motionScheme = MotionScheme.expressive())` |
| **Top App Bar** | Expandable on primary tabs; `GlassTopAppBar(progressiveBlur = true)` on API 33+, `TopAppBar` on API 31–32, wired to `MiuixScrollBehavior` | `LargeFlexibleTopAppBar` (top-level tabs) / `TopAppBar` (drill-down) with `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` |
| **Page Actions & Menus** | `GlassIconButton` for enabled top-bar actions on API 33+, `IconButton` for the fallback and disabled states; `WindowListPopup` with native `DropdownImpl` rows outside the glass backdrop | `IconButton` for top-bar actions and anchored `DropdownMenu` with leading icons |
| **Pull to Refresh** | Miuix `PullToRefresh(topAppBarScrollBehavior = scroll)` + `overScrollVertical()` + `scrollEndHaptic()` | M3 `PullToRefreshBox` with custom `Indicator` offset by `innerPadding.calculateTopPadding()` |
| **Bottom Navigation (`floatingBottomBar = true`, default)** | API 33+: centered `GlassNavigationBar` capsule (`widthIn(max = 320.dp)`, `24.dp` horizontal inset, `10.dp` bottom gap) over opaque `layerBackdrop`. API 31–32: `FloatingNavigationBar` + `FloatingNavigationBarItem` (`FloatingNavigationBarDefaults`) | `HorizontalFloatingToolbar` with its standard color roles, centered `16.dp` above the navigation inset, capped at `332.dp` with `20.dp` side gutters. Four equal `52.dp` high slots consistently show a `22.dp` icon over a single-line label; selection changes the pill tint and icon style, not measured width. |
| **Bottom Navigation (`floatingBottomBar = false`)** | Docked full-width Miuix `NavigationBar(color = MiuixTheme.colorScheme.surface, showDivider = true)` + `NavigationBarItem` (HyperOS style: top hairline divider, **zero** pill indicator behind icons, full-opacity selected `onSurfaceContainer` vs `0.4f` alpha unselected) | Official M3 Expressive **`ShortNavigationBar`** + `ShortNavigationBarItem` (`surfaceContainer` with no hairline divider, `secondaryContainer` active pill indicator behind Filled/Outlined icons, vertical items in Compact / horizontal in Medium) |
| **Wide Layout (`>= 600.dp`)** | `GlassNavigationRail` (API 33+) / `NavigationRail` (API 31–32) | M3 `NavigationRail` (`surfaceContainer`) |
| **Primary Buttons & Switches** | Miuix `Button` (`ButtonDefaults.CornerRadius = 16.dp` rounded rectangle) + native Miuix `Switch` (flat HyperOS track, no outline border or thumb checkmark) | M3 Expressive full-pill `Button` (`CircleShape`) + native M3 `Switch` (outlined track when off, expanded thumb with checkmark when on) |
| **Content Cards** | Miuix `Card(insideMargin = PaddingValues(16.dp))`; status heroes use a semantic gradient and a circular `44.dp` medallion | M3 tonal `Card` for standard content; status heroes use a semantic gradient and a rounded-square `46.dp` medallion |
| **Grouped Lists & Settings** | `SmallTitle` outside a zero-inset `Card` wrapping native preference rows; choices use `GlassDropdownPreference` or `WindowDropdownPreference` | M3 Expressive segmented `ListItem` groups using `ListItemDefaults.segmentedShapes`, colors, and gap; whole-row choices anchor a `DropdownMenu` and mark the active option |
| **Empty States** | Centered domain icon in a softly tinted circular badge, followed by a title and one line of guidance | Same hierarchy, with Material typography and container roles |
| **Inline Filter / Mode Selectors** | Native `TabRowWithContour`; inline controls are drawn inside the page backdrop source | Official M3 Expressive **Connected Button Group** (`ButtonGroupDefaults.connectedLeading/Middle/TrailingButtonShapes` + `ToggleButton`) |
| **Dialogs & Sheets** | `GlassDialog` / `GlassBottomSheet` on API 33+, with a progressive blur sheet header where content scrolls; `OverlayDialog` / `OverlayBottomSheet` on API 31–32. Popups mount outside `layerBackdrop`. | `AlertDialog` / `ModalBottomSheet` |

### About Branding

The Miuix About overview uses an edge-to-edge Canvas gradient with slowly drifting radial orbs. Its Light, Dark, and AMOLED palettes fade into the page surface behind the status bar and a fixed transparent top bar. A floating hero sits behind the list; a measured spacer fits its content at the active font scale, and the About details reserve enough scroll range to collapse it on tall screens. Dragging the list fades the gradient and lifts the hero while the version pill, name, and icon shrink and fade in sequence. The top bar title and surface appear together as the hero collapses, with a glass back button where supported. Material 3 Expressive uses a rounded gradient card for the hero.

## 6. Verified Icon Mapping

| Slot | `UiMode.Miuix` | `UiMode.Material` (`Icons.*`) |
| --- | --- | --- |
| Tab: Overview | `MiuixTaildroidIcons.Home` | `Icons.Filled.Home` / `Icons.Outlined.Home` |
| Tab: Peers | `MiuixTaildroidIcons.MeshNodes` | `Icons.Filled.Hub` / `Icons.Outlined.Hub` |
| Tab: Taildrop | `MiuixIcons.Send` | `Icons.Filled.SwapVert` / `Icons.Outlined.SwapVert` |
| Tab: Settings | `MiuixIcons.Settings` | `Icons.Filled.Settings` / `Icons.Outlined.Settings` |
| Topbar Appearance | `MiuixTaildroidIcons.Palette` | `Icons.Outlined.Palette` |
| Exit Node | `MiuixTaildroidIcons.Globe` | `Icons.Rounded.Public` |
| Network Path / Netcheck | `MiuixTaildroidIcons.Bolt` | `Icons.Rounded.Bolt` |
| Daemon & Runtime | `MiuixTaildroidIcons.Chip` | `Icons.Rounded.Memory` |
| Session Traffic / Standby | `MiuixTaildroidIcons.Traffic` / `Standby` | `Icons.Rounded.SwapVert` / `Nightlight` |
| Accounts | `MiuixTaildroidIcons.AccountCircle` | `Icons.Rounded.ManageAccounts` |
| Subnets / Routing | `MiuixTaildroidIcons.Route` | `Icons.Rounded.Route` |
| Network & Access | `MiuixTaildroidIcons.Shield` | `Icons.Rounded.Shield` |
| Logs | `MiuixTaildroidIcons.Terminal` | `Icons.Rounded.Terminal` |
| Language | `MiuixIcons.Translate` | `Icons.Rounded.Translate` |
| About | `MiuixIcons.Info` | `Icons.Rounded.Info` |
| Device OS (Mobile / Desktop / Server) | `MiuixIcons.Phone` / `MiuixTaildroidIcons.Laptop` / `MiuixTaildroidIcons.ServerRack` | `Icons.Rounded.Smartphone` / `Laptop` / `Dns` |

## 7. Multi-Language (i18n) Architecture

- **Resource Directories:** Default English strings live in `app/src/main/res/values/strings.xml`; Simplified Chinese strings live in **`app/src/main/res/values-zh/strings.xml`** (never `values-zh-rCN`, which AGP strips when `localeFilters += listOf("en", "zh")` is configured).
- **Per-App Language Config:** `app/src/main/res/xml/locales_config.xml` declares `en` and `zh` and is registered via `android:localeConfig="@xml/locales_config"` in `AndroidManifest.xml`.
- **In-App Language Switcher:** Settings → Appearance provides `Follow System` / `简体中文` / `English`:
  - API 33+: delegates to `LocaleManager.setApplicationLocales(LocaleList.forLanguageTags(...))`.
  - API 31–32: persists the language tag in `taildroid_locale` SharedPreferences and applies it in `ComponentActivity.attachBaseContext` with activity recreation.
- **Release Gate:** `scripts/verify_release.py` inspects the final `TailDroid-*.apk` via `aapt2 dump resources` and fails the build if either default (`en`) or `zh` string configurations are missing.
