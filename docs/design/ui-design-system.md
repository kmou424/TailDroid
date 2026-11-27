# TailDroid UI Design System

This document is the authoritative project-level UI/UX design system for the `TailDroid` Companion app (`moe.kmou424.taildroid`). It codifies the dual-theme architecture (**Miuix** and **Material 3 Expressive**), brand iconography, semantic tokens, navigation chrome, multi-language architecture, and toolkit-isolation guardrails.

- Interactive visual prototype: [`ui-prototype.html`](../proposals/proposed/2026-11-27-taildroid-initial-architecture/ui-prototype.html)
- Screen-by-screen specifications: [`ui-screens.md`](ui-screens.md)
- Architectural constraints: [`ADR 0004`](../adr/0004-clean-room-dual-theme-companion-app.md)

## 1. Design Principles

1. **Native Fidelity Over Cross-Toolkit Averaging:** `UiMode.Miuix` follows `compose-miuix-ui/miuix` (HyperOS) conventions and `UiMode.Material` follows official Material Design 3 Expressive (`m3.material.io` / `androidx.compose.material3` 1.5.x) conventions. Neither mode mimics the other, neither mode uses Bento grids, and neither mode copies third-party layouts wholesale.
2. **Breathing Room and Layered Disclosure:** Top-level screens use clean vertical card rhythm showing high-signal status and primary actions only. Operational telemetry, daemon controls, diagnostic checks, and detailed configuration belong in focused secondary screens instead of crowding the Overview or Settings root tabs.
3. **Domain-Native Tailscale Framing:** Every surface reflects real Tailscale and Root `tailscaled` workflows (connection state, MagicDNS/IP identity, exit node, network path/DERP, daemon runtime, Taildrop transfers, subnet routes) rather than Xposed/hook-manager conventions.
4. **Strict Runtime Isolation:** Miuix and Material 3 renderers never share theme wrappers, navigation hosts, pull-to-refresh chrome, or widgets across a `UiMode` boundary.

## 2. Dependency Alignment & Runtime Safety Contract

Pin compatible Compose, Material 3 Expressive, MaterialKolor, and Miuix releases in `gradle/libs.versions.toml` to prevent binary or runtime mismatches when switching `UiMode`:

- `compose-bom`: `2026.09.00` (or newer aligned release matching `miuix` transitive Compose artifacts)
- `androidx.compose.material3:material3`: `1.5.0-alpha28` (aligned with `compose-bom` `2026.09.00` and `KernelSU`'s verified dual-theme baseline)
- `com.materialkolor:material-kolor`: `5.0.1`
- `top.yukonga.miuix.kmp:*`: `0.9.5-beta03`
- `tools:overrideLibrary="top.yukonga.miuix.kmp.blur"` in `AndroidManifest.xml`, gated at runtime by `supportsMiuixGlass()` (`Build.VERSION.SDK_INT >= 33`) with native non-blur Miuix components (`TopAppBar`, `FloatingNavigationBar`, `NavigationBar`) on API 31–32.

### Zero Cross-Toolkit Contamination (`ToolkitIsolationTest`)

A JVM unit test (`ToolkitIsolationTest`) enforces source-level toolkit boundaries on every test run:

- `ui/shell/MaterialShell.kt`, `ui/component/material/**`, `ui/component/**/*Material.kt`, and `ui/screen/**/*Material.kt` MUST contain **zero** `top.yukonga.miuix.*` imports.
- `ui/shell/MiuixShell.kt`, `ui/component/miuix/**`, `ui/component/**/*Miuix.kt`, and `ui/screen/**/*Miuix.kt` MUST contain **zero** `androidx.compose.material3.*` imports.
- `TaildroidApp.kt` keys root shell composition on `appearance.uiMode` and dispatches to `MiuixShell` or `MaterialShell`. Never wrap `UiMode` switches in `movableContentOf`; ViewModel `StateFlow` preserves runtime state cleanly across switches without carrying stale toolkit nodes or `CompositionLocal` state.
- `MiuixShell` owns `miuix-nav` (`NavDisplay` with `NavTransitions.MiuixDefault`). `MaterialShell` owns a pure-Compose back-stack (`rememberSaveable` / snapshot state list + `BackHandler` + `AnimatedContent` driven by `MaterialTheme.motionScheme`), with zero `miuix-nav` dependency and zero reflection-dependent serialization.

## 3. Adaptive Launcher Icon & System Glyphs

The `TailDroid` emblem is a **3×3 Mesh Constellation** inside Android's `66dp` Adaptive Icon safe zone (`108dp` viewport): the top row and center column illuminate as a crisp geometric **`T`** joined by rounded capsule bridges, flanked by softer translucent peer nodes representing a Tailscale mesh network.

- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` & `ic_launcher_round.xml`:
  - `<background android:drawable="@drawable/ic_launcher_background" />` — Deep midnight-to-royal-indigo gradient (`#141F42` → `#2743A6` → `#4C6EF5`) with subtle top-right ambient cyan highlight (`#38BDF8` at 16% alpha).
  - `<foreground android:drawable="@drawable/ic_launcher_foreground" />` — Pure white `#FFFFFF` active `T` bridges (`strokeWidth=5.5`, rounded caps) and nodes (`r=7.5`) at `(34,36)`, `(54,36)`, `(74,36)`, `(54,56)`, `(54,76)`, flanked by translucent ice-blue (`#93C5FD`) passive mesh nodes (`r=6.5`, 42%/28% alpha) and subtle horizontal link lines.
  - `<monochrome android:drawable="@drawable/ic_launcher_monochrome" />` — Single-color Android 13+ themed icon preserving the exact active/passive hierarchy through opacity tiers (`1.0` vs `0.38`/`0.28`).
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
- `keyColor`: `0` (Dynamic Wallpaper / Monet) or curated seed palette (`#3B5BDB` Indigo default, `#007D68` Teal, `#0284C7` Ocean, `#8D4386` Orchid, `#B45116` Terracotta)
- `language`: `AppLanguage.System` | `AppLanguage.Chinese` (`"zh"`) | `AppLanguage.English` (`"en"`)

## 5. Dual-Theme Component Contract

| Pattern | `UiMode.Miuix` (`compose-miuix-ui/miuix`) | `UiMode.Material` (Material 3 Expressive) |
| --- | --- | --- |
| **Theme Wrapper** | `MiuixTheme(ThemeController)` + `GlassDefaults.style(dark)` on API 33+ | `MaterialExpressiveTheme(colorScheme = animateColorScheme(...), motionScheme = MotionScheme.expressive())` |
| **Top App Bar** | `GlassTopAppBar(expandable = true, progressiveBlur = true)` on API 33+; `TopAppBar` on API 31–32; wired to `MiuixScrollBehavior` | `LargeFlexibleTopAppBar` (top-level tabs) / `TopAppBar` (drill-down) with `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` |
| **Pull to Refresh** | Miuix `PullToRefresh(topAppBarScrollBehavior = scroll)` + `overScrollVertical()` + `scrollEndHaptic()` | M3 `PullToRefreshBox` with custom `Indicator` offset by `innerPadding.calculateTopPadding()` |
| **Bottom Navigation (`floatingBottomBar = true`, default)** | API 33+: centered `GlassNavigationBar` capsule (`widthIn(max = 320.dp)`, `24.dp` horizontal inset, `10.dp` bottom gap) over opaque `layerBackdrop`. API 31–32: `FloatingNavigationBar` + `FloatingNavigationBarItem` (`FloatingNavigationBarDefaults`) | Official M3 Expressive **`HorizontalFloatingToolbar`** (`expanded = true`, `CircleShape` pill container floating `16.dp` above navigation bar insets, `FloatingToolbarDefaults.standardFloatingToolbarColors()`, hosting 4 destination pill toggles with Filled/Outlined icons and `secondaryContainer` active pill) |
| **Bottom Navigation (`floatingBottomBar = false`)** | Docked full-width Miuix `NavigationBar(color = MiuixTheme.colorScheme.surface, showDivider = true)` + `NavigationBarItem` (HyperOS style: top hairline divider, **zero** pill indicator behind icons, full-opacity selected `onSurfaceContainer` vs `0.4f` alpha unselected) | Official M3 Expressive **`ShortNavigationBar`** + `ShortNavigationBarItem` (`surfaceContainer` with no hairline divider, `secondaryContainer` active pill indicator behind Filled/Outlined icons, vertical items in Compact / horizontal in Medium) |
| **Wide Layout (`>= 600.dp`)** | `GlassNavigationRail` (API 33+) / `NavigationRail` (API 31–32) | M3 `NavigationRail` (`surfaceContainer`) |
| **Primary Buttons & Switches** | Miuix `Button` (`ButtonDefaults.CornerRadius = 16.dp` rounded rectangle) + native Miuix `Switch` (flat HyperOS track, no outline border or thumb checkmark) | M3 Expressive full-pill `Button` (`CircleShape`) + native M3 `Switch` (outlined track when off, expanded thumb with checkmark when on) |
| **Content Cards** | Miuix `Card(insideMargin = PaddingValues(16.dp))` | M3 tonal `Card` (`primaryContainer` for active hero, `surfaceContainerLow` for standard cards, `28.dp` hero / `20.dp` standard radius) |
| **Grouped Lists & Settings** | `SmallTitle` outside `Card` wrapping `ArrowPreference` / `SwitchPreference` / `BasicComponent` / `GlassDropdownPreference` (default `0.dp` card `insideMargin` per official Miuix example) | M3 Expressive segmented `ListItem` groups using `ListItemDefaults.segmentedShapes(index, count)` + `ListItemDefaults.segmentedColors()` + `ListItemDefaults.SegmentedGap` (`2.dp`), with leading Material Rounded icons and trailing chevrons |
| **Inline Filter / Mode Selectors** | Official Miuix `TabRow` / `TabRowWithContour` (HyperOS rounded segmented track with elevated active tab card) | Official M3 Expressive **Connected Button Group** (`ButtonGroupDefaults.connectedLeading/Middle/TrailingButtonShapes` + `ToggleButton`) |
| **Dialogs & Sheets** | `OverlayDialog` / `OverlayBottomSheet` mounted outside `layerBackdrop` | `AlertDialog` / `ModalBottomSheet` |

## 6. Verified Icon Mapping

| Slot | `UiMode.Miuix` (`MiuixIcons.*`) | `UiMode.Material` (`Icons.*`) |
| --- | --- | --- |
| Tab: Overview | `MiuixIcons.Home` | `Icons.Filled.Home` / `Icons.Outlined.Home` |
| Tab: Peers | `MiuixIcons.MindMap` | `Icons.Filled.Hub` / `Icons.Outlined.Hub` |
| Tab: Taildrop | `MiuixIcons.Send` | `Icons.Filled.SwapVert` / `Icons.Outlined.SwapVert` |
| Tab: Settings | `MiuixIcons.Settings` | `Icons.Filled.Settings` / `Icons.Outlined.Settings` |
| Topbar Appearance | `MiuixIcons.Theme` | `Icons.Outlined.Palette` |
| Exit Node | `MiuixIcons.Location` | `Icons.Rounded.Public` |
| Network Path / Netcheck | `MiuixIcons.CloudFill` | `Icons.Rounded.Bolt` |
| Daemon & Runtime | `MiuixIcons.Tasks` | `Icons.Rounded.Memory` |
| Standby / Wake Seam | `MiuixIcons.Alarm` | `Icons.Rounded.Bedtime` |
| Accounts | `MiuixIcons.ContactsCircle` | `Icons.Rounded.ManageAccounts` |
| Subnets / Routing | `MiuixIcons.Link` | `Icons.Rounded.Route` |
| Logs | `MiuixIcons.File` | `Icons.Rounded.Terminal` |
| Language | `MiuixIcons.Translate` | `Icons.Rounded.Translate` |
| About | `MiuixIcons.Info` | `Icons.Rounded.Info` |
| Device OS (Android / Desktop / Server) | `MiuixIcons.Phone` / `ScreenMirroring` / `CloudFill` | `Icons.Rounded.Smartphone` / `Laptop` / `Dns` |

## 7. Multi-Language (i18n) Architecture

- **Resource Directories:** Default English strings live in `app/src/main/res/values/strings.xml`; Simplified Chinese strings live in **`app/src/main/res/values-zh/strings.xml`** (never `values-zh-rCN`, which AGP strips when `localeFilters += listOf("en", "zh")` is configured).
- **Per-App Language Config:** `app/src/main/res/xml/locales_config.xml` declares `en` and `zh` and is registered via `android:localeConfig="@xml/locales_config"` in `AndroidManifest.xml`.
- **In-App Language Switcher:** Settings → Appearance provides `Follow System` / `简体中文` / `English`:
  - API 33+: delegates to `LocaleManager.setApplicationLocales(LocaleList.forLanguageTags(...))`.
  - API 31–32: persists language tag in DataStore / SharedPreferences and applies it in `ComponentActivity.attachBaseContext` with activity recreation.
- **Release Gate:** `scripts/verify_release.py` inspects the final `TailDroid-*.apk` via `aapt2 dump resources` and fails the build if either default (`en`) or `zh` string configurations are missing.
