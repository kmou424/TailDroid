# TailDroid UI Design System

Authoritative normative UI/UX standard for the `TailDroid` Companion app. It defines the dual-theme architecture (**Miuix** and **Material 3 Expressive**), brand emblem geometry, semantic tokens, WCAG AA contrast redlines, dual-theme component contracts, icon mapping, and multi-language rules.

- Current screens and flows: [`ui-screens.md`](../design/ui-screens.md)
- System and Companion app architecture: [`architecture.md`](../design/architecture.md)
- Architectural constraints: [`ADR 0004`](../adr/0004-clean-room-dual-theme-companion-app.md)

## 1. Design Principles

1. **Native Fidelity Over Cross-Toolkit Averaging:** `UiMode.Miuix` follows `compose-miuix-ui/miuix` (HyperOS) conventions and `UiMode.Material` follows official Material Design 3 Expressive (`androidx.compose.material3` 1.5.x) conventions. Neither mode mimics the other, neither mode uses Bento grids, and neither mode copies third-party layouts wholesale.
2. **Breathing Room and Layered Disclosure:** Top-level screens use clean vertical card rhythm showing high-signal status and primary actions only. Operational telemetry, daemon controls, diagnostic checks, and detailed configuration belong in focused secondary screens instead of crowding the Overview or Settings root tabs.
3. **Domain-Native Tailscale Framing:** Every surface reflects real Tailscale and Root `tailscaled` workflows (connection state, MagicDNS/IP identity, exit node, network path/DERP, daemon runtime, Taildrop transfers, subnet routes) rather than Xposed/hook-manager conventions.
4. **Strict Runtime Isolation:** Miuix and Material 3 renderers never share theme wrappers, navigation hosts, pull-to-refresh chrome, or widgets across a `UiMode` boundary.

## 2. Toolkit Isolation & Runtime Safety Contract

- **Zero Cross-Toolkit Contamination (Tier 0 check: `ToolkitIsolationTest`):** Files named for one toolkit and files in its component directory may reference only that toolkit. Shared files across the Companion app may reference neither toolkit directly (enforced on both imports and fully qualified references).
- **Root Shell Dispatch:** The root shell keys composition on `appearance.uiMode` and dispatches to `MiuixShell` or `MaterialShell`. Never wrap `UiMode` switches in `movableContentOf`; ViewModel `StateFlow` preserves runtime state cleanly across switches without carrying stale toolkit nodes or `CompositionLocal` state.
- **Navigation Isolation:** `MiuixShell` owns `miuix-nav` (`NavDisplay` with `NavTransitions.MiuixDefault`). `MaterialShell` owns a pure-Compose back-stack (`rememberSaveable` / snapshot state list + `BackHandler` + `AnimatedContent` driven by `MaterialTheme.motionScheme`), with zero `miuix-nav` dependency and zero reflection-dependent serialization.
- **API-Level Glass Gating:** `supportsMiuixGlass()` gates Miuix glass components at Android API 33+, falling back to native non-glass Miuix components on API 31–32.
- **Material 3 Color Scheme Generation:** Material 3 generates Tonal Spot seed schemes directly via `material-color-utilities` (`SPEC_2025`); the separate `material-kolor` wrapper stays absent from the runtime classpath.

## 3. Brand Emblem & System Glyph Geometry

- **Adaptive Launcher Icon:** A **3×3 Mesh Constellation** centered in the Adaptive Icon's `72dp` visible window (`18..90` on the `108dp` layer), fitting inside the central `66dp` safe circle. The top row and center column illuminate as a geometric **`T`** in white with rounded bridges, flanked by translucent ice-blue peer nodes over a midnight-to-royal-indigo gradient with an upper-right cyan highlight.
- **Monochrome Themed Icon (Android 13+):** Uses the identical 3×3 mesh geometry, distinguishing active `T` nodes from passive peer nodes by opacity.
- **System Status Glyph (`24×24`):** High-contrast monochrome 3×3 mesh `T` glyph shared by the Quick Settings tile and foreground Taildrop transfer notifications.

## 4. Three-Layer Design Tokens

### Layer 1 & 2 — Spacing, Radii & Typography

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

### Typography & Microcopy Redlines

- Avoid inline middle-dot (`·`, U+00B7) separators inside Companion UI labels and summaries; separate metadata with multi-line hierarchy, compact single-line pills, natural localized punctuation, or whitespace.
- Keep compact profile/status badges single-line (`maxLines = 1, softWrap = false`) and let adjacent primary labels ellipsize cleanly (`weight(1f, fill = false)`).

### WCAG AA Semantic Status Tones (Tier 0 check: `TaildroidContrastTest`)

Every status foreground/background pair must meet WCAG AA (`>= 4.5:1`). Both renderers show a foreground-colored dot before each `StatusTag` label.

| `StatusTone` | Light (`fg` on `bg`) | Dark (`fg` on `bg`) | Semantic Meaning |
| --- | --- | --- | --- |
| `POSITIVE` | `#0E4F28` on `#D8F5E2` | `#A6F4C5` on `#143524` | Connected, Direct P2P, Daemon Running, Healthy |
| `INFO` | `#174EA6` on `#DCE8FF` | `#A8C7FA` on `#172C4D` | DERP Relayed, Syncing, Active Transfer |
| `WARNING` | `#7D3400` on `#FFEED6` | `#FFD699` on `#3A2510` | Needs Login, Module Mismatch, Degraded |
| `ERROR` | `#93000A` on `#FFDAD6` | `#FFB4AB` on `#42171B` | Daemon Down, Root Denied, Failed |
| `NEUTRAL` | `#334155` on `#ECEFF4` | `#DCE1EA` on `#23262C` | Stopped, Offline, Reserved Seam |

### Theme & Surface Palette Rules

- **Miuix:** Uses fixed HyperOS Light, Dark, and AMOLED palettes without Monet. Light cards sit brighter than the page; AMOLED uses a pure-black page with raised card surfaces.
- **Material 3 Expressive:** Supports Dynamic Wallpaper (`keyColor = 0`) and curated seed palettes, applying identical pure-black AMOLED surface overrides across both sources.
- **Hero & Alert Surfaces:** Overview alerts use warning or error palettes with an outlined tint, a `42.dp` icon badge, and a distinct title and summary. Overview and Runtime share semantic hero palettes for running (green in Miuix, indigo in Material 3), offline (slate), and authentication (amber), each with explicit gradient stops, text, medallion, and action pairs verified across Light, Dark, and AMOLED by `TaildroidContrastTest`.

## 5. Dual-Theme Component Contract

| Pattern | `UiMode.Miuix` (`compose-miuix-ui/miuix`) | `UiMode.Material` (Material 3 Expressive) |
| --- | --- | --- |
| **Theme Wrapper** | `MiuixTheme(ThemeController)` + `GlassDefaults.style(dark)` on API 33+ | `MaterialExpressiveTheme(colorScheme = …, motionScheme = MotionScheme.expressive())` |
| **Top App Bar** | Expandable on primary tabs; `GlassTopAppBar(progressiveBlur = true)` on API 33+, `TopAppBar` on API 31–32, wired to `MiuixScrollBehavior` | `LargeFlexibleTopAppBar` (top-level tabs) / `TopAppBar` (drill-down) with `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` |
| **Page Actions & Menus** | `GlassIconButton` for enabled top-bar actions on API 33+, `IconButton` for fallback/disabled states; `WindowListPopup` with native `DropdownImpl` rows outside the glass backdrop | `IconButton` for top-bar actions and anchored `DropdownMenu` with leading icons |
| **Pull to Refresh** | Miuix `PullToRefresh(topAppBarScrollBehavior = scroll)` + `overScrollVertical()` + `scrollEndHaptic()` | M3 `PullToRefreshBox` with custom `Indicator` offset by `innerPadding.calculateTopPadding()` |
| **Bottom Navigation (Floating, default)** | API 33+: centered `GlassNavigationBar` capsule (`widthIn(max = 320.dp)`, `24.dp` horizontal inset, `10.dp` bottom gap) over opaque `layerBackdrop`. API 31–32: `FloatingNavigationBar` + `FloatingNavigationBarItem` (`FloatingNavigationBarDefaults`) | `HorizontalFloatingToolbar` with standard color roles, centered `16.dp` above the navigation inset, capped at `332.dp` with `20.dp` side gutters; four equal `52.dp` slots showing a `22.dp` icon over a single-line label where selection changes pill tint and icon style, not measured width |
| **Bottom Navigation (Docked)** | Docked full-width Miuix `NavigationBar(color = MiuixTheme.colorScheme.surface, showDivider = true)` + `NavigationBarItem` (HyperOS style: top hairline divider, zero pill indicator behind icons, full-opacity selected `onSurfaceContainer` vs `0.4f` alpha unselected) | Official M3 Expressive **`ShortNavigationBar`** + `ShortNavigationBarItem` (`surfaceContainer`, no hairline divider, `secondaryContainer` active pill indicator behind Filled/Outlined icons, vertical items in Compact / horizontal in Medium) |
| **Wide Layout (`>= 600.dp`)** | `GlassNavigationRail` (API 33+) / `NavigationRail` (API 31–32) | M3 `NavigationRail` (`surfaceContainer`) |
| **Primary Buttons & Switches** | Miuix `Button` (`ButtonDefaults.CornerRadius = 16.dp` rounded rectangle) + native Miuix `Switch` (flat HyperOS track, no outline border or thumb checkmark) | M3 Expressive full-pill `Button` (`CircleShape`) + native M3 `Switch` (outlined track when off, expanded thumb with checkmark when on) |
| **Content Cards** | Miuix `Card(insideMargin = PaddingValues(16.dp))`; status heroes use a semantic gradient and a circular `44.dp` medallion | M3 tonal `Card` for standard content; status heroes use a semantic gradient and a rounded-square `46.dp` medallion |
| **Grouped Lists & Settings** | `SmallTitle` outside a zero-inset `Card` wrapping native preference rows; choices use `GlassDropdownPreference` or `WindowDropdownPreference` | M3 Expressive segmented `ListItem` groups using `ListItemDefaults.segmentedShapes`, colors, and gap; whole-row choices anchor a `DropdownMenu` and mark the active option |
| **Empty States** | Centered domain icon in a softly tinted circular badge, followed by a title and one line of guidance | Same hierarchy, with Material typography and container roles |
| **Inline Filter / Mode Selectors** | Native `TabRowWithContour`; inline controls draw inside the page backdrop source | Official M3 Expressive **Connected Button Group** (`ButtonGroupDefaults.connectedLeading/Middle/TrailingButtonShapes` + `ToggleButton`) |
| **Dialogs & Sheets** | `GlassDialog` / `GlassBottomSheet` on API 33+, with a progressive blur sheet header where content scrolls; `OverlayDialog` / `OverlayBottomSheet` on API 31–32. Popups mount outside `layerBackdrop`. | `AlertDialog` / `ModalBottomSheet` |

### About Branding

The Miuix About screen uses an edge-to-edge Canvas gradient with slowly drifting radial orbs whose Light, Dark, and AMOLED palettes fade into the page surface behind the status bar and fixed transparent top bar. A floating hero sits behind the list with a measured spacer scaled for active font size; dragging the list fades the gradient and lifts the hero while the version pill, name, and icon shrink and fade in sequence, revealing the top bar title and surface together. Material 3 Expressive uses a rounded gradient card for the hero.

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

## 7. Multi-Language (i18n) Rules

- **Supported Locales:** Maintain complete typed resource, array and format-argument parity between default English (`en`), Simplified Chinese (`zh-Hans`) and general Traditional Chinese (`zh-Hant`). Use `values-b+zh+Hans` and `values-b+zh+Hant` for the Chinese script baselines, matching the Gradle locale filters. Taiwan, Hong Kong and Macau share the Traditional Chinese catalog. Plural quantities follow each language's grammar and retain matching format arguments.
- **In-App Language Switching:** Settings → Appearance offers `Follow System`, `简体中文`, `繁體中文`, and `English`, delegating to Android's per-app `LocaleManager` on API 33+ and SharedPreferences configuration Context fallback on API 31–32. The legacy explicit `zh` choice resolves to Simplified Chinese. The platform resolves follow-system locales and script matching, with English as the ultimate fallback. Independently running processes on API 31–32 read the updated preference at their next process startup.
- **Release Gate:** Source catalog tests check key, array and format parity. Release verification inspects packaged APK resources via `aapt2 dump resources`, requiring default English, Hans and Hant configurations on core navigation strings and the Traditional Chinese language label, plus the three supported locales in the compiled locale declaration.
