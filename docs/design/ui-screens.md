# TailDroid Companion Screen Specifications

This document specifies the Companion app's information hierarchy, navigation flows, and per-screen behavior. Each screen binds shared immutable `<Feature>UiState` and `<Feature>Actions` and renders natively under `UiMode.Miuix` and `UiMode.Material` per [`ui-design-system.md`](ui-design-system.md).

Interactive references: [`2026-11-27-taildroid-initial-architecture/ui-prototype.html`](../proposals/proposed/2026-11-27-taildroid-initial-architecture/ui-prototype.html), [`2026-11-30-android-runtime-and-ux-adaptation/ui-prototype.html`](../proposals/implemented/2026-11-30-android-runtime-and-ux-adaptation/ui-prototype.html), [`2026-12-01-split-tunnel-and-typography-polish/ui-prototype.html`](../proposals/implemented/2026-12-01-split-tunnel-and-typography-polish/ui-prototype.html), [`2026-12-01-decoupled-tailnet-and-magicdns-modes/ui-prototype.html`](../proposals/implemented/2026-12-01-decoupled-tailnet-and-magicdns-modes/ui-prototype.html), and [`2026-12-01-cancellable-login-and-live-ping/ui-prototype.html`](../proposals/implemented/2026-12-01-cancellable-login-and-live-ping/ui-prototype.html).

## 1. Navigation Map

Four top-level tabs inside a shared `HorizontalPager`, paired with focused secondary screens so top-level pages remain calm and scannable. Pressing Back from `Peers`, `Taildrop`, or `Settings` at root stack depth returns to `Overview` before exiting the app. While the activity is in the foreground (`Lifecycle.State.STARTED`), an adaptive silent polling loop refreshes status at a fast transition cadence (`1.5s`, backing off to `5s` after 20 ticks on `NeedsLogin`/`NeedsMachineAuth`) when connecting or awaiting login, and every `10s` while connected (`Running`) so controlplane updates (such as Tailnet IP changes) appear automatically without pull-to-refresh; backgrounding stops polling completely. One-shot launch intents reset any open secondary stack directly to `Overview` (`QS_TILE_PREFERENCES`) or `Taildrop` (`ACTION_OPEN_TAILDROP`, triggering a received-files refresh):

```text
Top-Level Tabs (HorizontalPager)
├── Overview (Tab 1)
│   ├── → AppearanceScreen
│   ├── → ExitNodeScreen
│   ├── → RuntimeScreen (via conditional health banner)
│   └── → Android App Notification Settings (via notification warning)
├── Peers (Tab 2)
│   └── → PeerDetailScreen
├── Taildrop (Tab 3)
│   └── ShareToTaildropActivity (external Android Share sheet entry)
└── Settings (Tab 4)
    ├── → AppearanceScreen (UI Style, Theme, Navigation, Language)
    ├── → AccountsScreen (Accounts + Custom Control Server)
    ├── → CoreSettingsScreen (Auto-start, Tailnet mode/proxy, decoupled MagicDNS)
    ├── → NetworkAccessScreen (Access & Security: Tailscale SSH, Shields up)
    ├── → ExitNodeScreen
    ├── → SplitTunnelScreen (Per-app Exit Node split tunneling)
    ├── → SubnetsScreen
    ├── → RuntimeScreen (Daemon & Status: Daemon control, Session & Standby, Device Capabilities, Environment Readiness)
    ├── → NetcheckScreen
    ├── → LogsScreen
    └── → AboutScreen → LicenseDetailScreen
```

## 2. Top-Level Screens

### 2.1 Overview (`ui/screen/overview/`)

Designed with **pure vertical native card rhythm (zero Bento grids)** — keeping high-signal Tailnet status inside each design system's standard card and list patterns while delegating heavy daemon controls and troubleshooting to secondary screens:

1. **Top Bar:** Collapsing title (`Overview`) with a circular Appearance action in Miuix and a filled tonal icon action in Material 3.
2. **Conditional Banner:** Surfaces a single highest-priority banner across the `ModuleHealth` state machine (`RootDenied`, `PendingRemoval`, `Disabled`, `PendingReboot`, `Missing`, `Outdated`, `Newer`, `Error`) and `Ready + DaemonDown`, opening `RuntimeScreen` on tap. When the Root module is `Ready` and the daemon is not down, disabled notifications show a warning banner that opens Android App Notification Settings directly.
3. **Card 1 — Primary Connection Status Card:**
   - Running, Connecting, Needs Login, Stopped, Daemon Down, and Unknown each use a state icon in a medallion, a prominent state title, and a top-right status tag. The subtitle shows the MagicDNS name or Tailscale IP when connected, and guidance otherwise.
   - The semantic gradient distinguishes running, offline, and authentication. The full-width primary action follows the current state: connect, disconnect, start the daemon, open sign-in, or open Runtime. When a sign-in URL is available, a compact trailing icon copies it. Whenever a cancellable pending OAuth login (`PendingLoginState`, excluding `NeedsMachineAuth`) is active, a `48.dp` trailing `×` cancel button opens a secondary confirmation dialog (naming the previous saved account to restore when available, or local profile reset otherwise), interrupting any in-flight CLI login and syncing with `AccountsScreen`.
4. **Card 2 — Tailnet Summary Card (vertical stacked info — NO Bento grid):**
   - **Miuix:** One padded card with leading domain icons, stacked labels and values, and trailing copy or chevron affordances:
     - **Tailscale IP:** `100.84.12.9` + `fd7a:115c::4a2` (`tnum` monospace, tap to copy)
     - **Online Peers:** `6 / 9 Online` (taps to `Peers` tab)
     - **Exit Node:** `None` or active node name (taps to `ExitNodeScreen`)
   - **Material 3 Expressive:** Official segmented `ListItem` group (`ListItemDefaults.segmentedShapes(index, 3)`, `surfaceContainer`, `20.dp` outer / `4.dp` inner / `2.dp` gap, zero hairlines) with leading Material Rounded icons (`Dns`, `Hub`, `Public`) and trailing copy action / chevrons.

### 2.2 Peers (`ui/screen/peers/`)

- **Search Bar:** Rounded pill search input filtering by hostname, DNSName, IP, or OS.
- **Filter Strip:** `All`, `Online`, `Exit Nodes`, `Subnets` (`Connected Button Group` in Material 3 Expressive; compact pill filter strip in Miuix — never oversized `TextButton`s).
- **Peer List (grouped card in Miuix / segmented list in Material 3):**
  - Sorted online first, alphabetical within group.
  - Each row shows: `40.dp` OS icon container with online/offline dot indicator, bold hostname, tabular-mono primary IP + optional `Exit` / `Subnet` capability badge, trailing `StatusTag` (`Direct` / `DERP` / `Idle` / `Offline`) stacked above a compact tabular-mono cached latency readout (`5.0 ms`) when fresh, and chevron.
  - While the `Peers` tab is actively settled in the foreground (`Lifecycle.State.STARTED`), a gentle scheduler outside `TaildroidViewModel.mutex` probes only visible `Online && Active` peers (`tailscale ping -c 1 --timeout=2s --until-direct=false -- <ip>`, concurrency <= 2, 60-second TTL with exact expiry refresh, 60-second failure cooldown, zero wakeup of `Idle` peers), sharing `PeerLatencyCache` bidirectionally with the Live Ping modal and cancelling immediately on tab departure or backgrounding.
  - Tapping a row opens `PeerDetailScreen`.
  - Miuix separates peers with inset dividers within one card. Both themes use an icon-led empty state, with distinct guidance for an empty peer list and a search or filter with no matches.

### 2.3 Taildrop (`ui/screen/taildrop/` + `ShareToTaildropActivity`)

- **Transfer Card:** A single `Send Files` CTA with an upload glyph (SAF `OpenMultipleDocuments` → online peer picker → foreground `TaildropTransferService`). The download icon in the top bar checks for pending files (`taildroid-ctl taildrop receive --once` and a MediaStore scan).
- **Receive Settings Group:**
  - `Auto-Receive` toggle (**default ON** on supporting Root modules) — saves files on arrival in `DirectFileMode`. The Root module passes `TAILDROID_TAILDROP_DIR` to `tailscaled` at startup and hot-reloads changes live via `/localapi/v0/taildroid/taildrop` without restarting `tailscaled`, with zero resident receiver processes or periodic polling. The toggle is off and disabled when the setting is unavailable.
  - `Save Folder` (displays `/sdcard/Download/Taildrop`, opens edit dialog)
- **Recently Received Group:** File-icon rows show filename, size, and timestamp. Tap a row to open it or its trailing icon to share it. Long-press a row for a quick menu with `Open` and `Share`. An icon-led empty state explains where saved files appear. The active `Taildrop` tab refreshes on resume and on in-process arrival events, independent of notification access.
- **Share Sheet (`ShareToTaildropActivity`):** Handles `ACTION_SEND` and `ACTION_SEND_MULTIPLE` with an idiomatic peer-picker sheet matching the active `UiMode`.

### 2.4 Settings (`ui/screen/settings/`)

Organized into 5 non-overlapping domain groups (11 navigable rows) so users scan and drill down effortlessly:

1. **Personalization:**
   - `Appearance` (summary: current UI style + language) → `AppearanceScreen`
2. **Connection & Core:**
   - `Accounts` → `AccountsScreen`
   - `Core Settings` (two-line summary: `Tailnet: <TUN|Userspace>` and `MagicDNS: <Off|Kernel|Userspace>`) → `CoreSettingsScreen`
   - `Access & Security` → `NetworkAccessScreen`
3. **Traffic & Routing:**
   - `Exit Node` (summary: current exit node) → `ExitNodeScreen`
   - `Split Tunneling` (summary: current mode and selected app count) → `SplitTunnelScreen`
   - `Subnet Routes` (summary: accepted/advertised state) → `SubnetsScreen`
4. **Service & Diagnostics:**
   - `Daemon & Status` (summary: running state + version) → `RuntimeScreen`
   - `Netcheck` → `NetcheckScreen`
   - `Logs` → `LogsScreen`
5. **About:**
   - `About TailDroid` (summary: `v<version>`) → `AboutScreen`

## 3. Secondary Screens

### 3.1 Core Settings (`ui/screen/coresettings/`)

Dedicated minimalist screen for startup behavior, Tailnet transport, local proxy, and decoupled MagicDNS configuration:

1. **Startup Group:** `Auto-start on boot` (`AUTO_START`, applied immediately).
2. **Tailnet Group:**
   - `Tailnet mode` (`TUN_MODE`: `TUN` / `Userspace`, staged as draft until saved and restarted).
   - `Local proxy` (`PROXY_LISTEN`: loopback-only `127.0.0.1:<port>` or `[::1]:<port>` mixed SOCKS5 / HTTP proxy, staged as draft).
3. **MagicDNS Group:**
   - `MagicDNS` (`Accept DNS` / `CorpDNS`, applied live without daemon restart).
   - `MagicDNS mode` (`DNS_MODE`: `Kernel` / `Userspace`, staged as draft): disabled and greyed out when `MagicDNS` is Off (preserving the saved value); locked to `Userspace` with a concise `Requires TUN mode` hint when `Tailnet mode` is `Userspace`.
   - `MagicDNS forwarder` (`DNS_LISTEN`: loopback-only UDP + TCP forwarder via `TAILDROID_DNS_LISTEN`, validated not to overlap `PROXY_LISTEN`, staged as draft): editable only when `MagicDNS` is On and effective `MagicDNS mode` is `Userspace`; disabled and greyed out otherwise while preserving the saved value.
4. **Draft-Save & Restart Retry Flow:** Pending changes to restart-requiring keys (`TUN_MODE`, `PROXY_LISTEN`, `DNS_MODE`, `DNS_LISTEN`) reveal a top-bar `Save` action and a `StatusTone.WARNING` banner; pressing Back opens a 3-choice confirmation dialog (`Save & restart` / `Discard` / `Keep editing`). If config writes succeed while daemon restart fails, a warning banner persists to retry `Restart daemon`.

### 3.2 Daemon & Status (`ui/screen/runtime/`)

Dedicated read-only diagnostics and operational control screen for `tailscaled` and the Root module:

1. **Top Bar, Module Health Banner, and Daemon Status Card:** The `More` menu contains `Restart daemon` and `Re-check environment`. When root access is granted and the installed APK bundles a Root module, `Missing` or `Outdated` adds `Install module` / `Update module` (both in the top banner and `More` menu, protected by a confirmation dialog), while `PendingReboot` hides install/update and offers an in-app `Reboot device` action (in the top banner and `More` menu, protected by a secondary `ConfirmDialog`). The status card shares Overview's semantic gradient and uses a chip medallion, status tag, and stacked metadata lines (`v<version> (PID <pid>)`, socket readiness, installed module version, and staged module version when staged).
2. **Session & Standby Group:**
   - Session traffic (`↓` / `↑` formatted bytes in `tnum`)
   - Standby Mode: `Standard (Always-On)` (read-only extension seam reserved for the follow-up Wake Enhancer proposal)
3. **Device Capabilities Group (backed by `taildroid-ctl status --json` `capabilities`):**
   - Renders structured hardware and runtime readiness rows with status pills for `Kernel TUN`, `Kernel WireGuard`, `UID Split Tunneling`, `Live Hot-Reload`, `IPv6 Global`, and `SocketKeepalive Offload` (`Wi-Fi` and `Cellular` slot counts when available).
4. **Environment Readiness Section (secondary troubleshooting list backed by `taildroid-ctl doctor --json`):**
   - The bottom group expands to show pass/warn/fail checks for daemon prerequisites (including `split_tunnel` dual-stack `uidrange` policy rule support) and a Companion app notification check. The notification check contributes to the pass count once a doctor report is available; its warning row opens Android App Notification Settings directly. `Re-check environment` in `More` expands the group and reruns the checks; pull to refresh also reruns the checks when the module is available.

### 3.3 Appearance (`ui/screen/appearance/`)

1. **UI Style Selector (2-column visual preview cards):**
   - Equal-height wireframes compare **Miuix** (green header and unified card) and **Material 3** (tonal indigo header and segmented rows) in the active color mode, with a primary border and check badge on the selected card.
2. **Theme Group:**
   - The `Color mode` row opens a native dropdown for System, Light, Dark, and AMOLED.
   - Material 3 also shows `Accent color` with Dynamic Wallpaper and curated seed swatches. Miuix uses its fixed HyperOS palettes.
3. **Navigation Group:**
   - **`Floating Bottom Bar`** (`悬浮底栏`) switch — default **ON** (`true`). When ON, Miuix renders `GlassNavigationBar`/`FloatingNavigationBar` and Material 3 renders `HorizontalFloatingToolbar`. When OFF, Miuix renders docked `NavigationBar` and Material 3 renders docked `ShortNavigationBar`.
4. **Language Group:**
   - The `App Language` row opens a dropdown for `Follow System`, `简体中文`, and `English`.

### 3.4 Access & Security (`ui/screen/networkaccess/`)

- **Inbound Access:** `Tailscale SSH` and `Shields up` toggles.

### 3.5 Peer Detail (`ui/screen/peerdetail/`)

- **Identity Card:** Hostname, MagicDNS name, OS badge, Tailscale IPv4 & IPv6 with one-tap copy.
- **Reachability Group:** Endpoint / DERP relay, RX/TX counters, and last seen.
- **Actions Group:** A native grouped list with leading icons and trailing chevrons for `Ping peer` (showing the latest cached latency and path summary when available), `Use as exit node` / `Clear exit node` when applicable, and `Send via Taildrop`.
- **Live Ping Modal (`LivePingContent` + toolkit-free `PingLatencyChart`):** Tapping `Ping peer` opens a native sheet/dialog (`MiuixSheet` in Miuix, `ModalBottomSheet` in Material 3) that streams `tailscale ping --until-direct=false -c 20 --timeout=3s -- <target>` in an isolated process group (`setsid` + stdin-EOF watcher, zero leaked child processes on Stop, dismiss, Back, peer switch, or `ON_STOP`). The modal renders a real-time Canvas latency chart with dual color + shape markers (`●` Direct, `◆` DERP/PeerRelay, `×` Timeout) and tap-to-inspect readout, a 3-stat tabular monospace strip (`Latest` / `Average` / `Min / Max` + Loss %), a fixed-height Path Verdict card locking into an explicit Direct vs Relayed final verdict (preserving fatal error details if probing fails after partial replies), and a fixed `116.dp` 5-row scrollable replies log (zero vertical layout jump across probes `#1`–`#20`).

### 3.6 Accounts, Exit Node, Split Tunneling, Subnet Routes, Netcheck, Logs, About

- **Accounts (`ui/screen/accounts/`):** Grouped accounts from `tailscale switch --list`, an active tag, tap to switch (tolerating `tailscale switch` exit code `1` on `Stopped` accounts by verifying `selected == true`), and a **Control Server** section hosting `Custom control server` (Headscale URL, displaying `Default (Tailscale)` for standard Tailscale URLs). When a cancellable pending OAuth login is active, `PendingNew`/`StartingAttempt` renders a highlighted `Pending sign-in` row at the top of the list (even when no saved accounts exist) and `PendingReauth` overlays the active saved row; tapping opens the sign-in URL (disabled while mutating) and the trailing `48.dp` `×` button opens the same secondary confirmation dialog synced with `Overview`. The top-bar plus icon adds an account (showing a native spinner while fetching a sign-in link, alongside a top linear progress indicator during account mutations); `More` contains `Refresh` and `Sign out` with confirmation. An icon-led card guides users when the list is empty.
- **Exit Node (`ui/screen/exitnode/`):** `None`, `Suggested`, eligible exit-node peers, and `Allow LAN Access`. An icon-led card explains how to enable an exit node when there are no candidates.
- **Split Tunneling (`ui/screen/splittunnel/`):** Per-app Exit Node routing controlled via `APP_SPLIT_MODE` (`Off`, `Exclude`, `Include Only`) and `APP_SPLIT_PACKAGES` (backward-compatible `packageName` for user 0 and `userId:packageName` for Dual Apps / Work Profile users), applied live without restarting `tailscaled`. A tinted scope notice explains that split tunneling applies to Exit Node traffic only, apps sharing a Linux UID are routed together, and all apps retain Tailnet and MagicDNS access (switching to a warning banner when `TUN_MODE=userspace` is active). Controls require explicit `capabilities.uidSplitTunnel == true` confirmation from the Root module; unsupported kernels display an unavailability notice and legacy modules without `capabilities` display a module-upgrade notice. Mode selection uses a native dropdown preference (`GlassDropdownPreference`/`WindowDropdownPreference` in Miuix; `ExpressiveRow` + `DropdownMenu` in Material 3); choosing `Off` hides the search bar and app list and shows a calm off-state card. When active (`Exclude` or `Include Only`), the page supports pull-to-refresh, places a `Show system apps` `Checkbox` inside the top-right overflow menu, provides a native `SearchBar` matching app label, package name, UID, or profile label, and lists apps in three-line `Checkbox` rows (label with compact non-wrapping Dual App / Work / System pills, monospace package name on Line 2, monospace `UID <uid>` on Line 3) keyed by `storageKey`.
- **Subnet Routes (`ui/screen/subnets/`):** `Accept routes` and an editable advertised CIDR list. A loaded list with no routes points to `Advertise routes`. Before preferences are available, the card shows loading or daemon availability guidance.
- **Netcheck (`ui/screen/netcheck/`):** Top-bar refresh and pull-to-refresh, the network capability summary, and one grouped list of DERP regions sorted by latency with tabular values and progress bars. Running, daemon-unavailable, and empty states use the standard icon-led empty-state card.
- **Logs (`ui/screen/logs/`):** Native segmented source switcher (`Daemon` / `Service`), search filter, and monospace log viewer. `More` contains `Copy logs`, `Export logs`, and `Refresh`. An icon-led card covers empty sources and filters with no matches.
- **About (`ui/screen/about/`):** The hero shows the app icon, `TailDroid`, and a version pill using the [toolkit-specific About pattern](ui-design-system.md#about-branding). The standalone author card displays `椛` and `Github@kmou424` in every locale and opens the author's GitHub profile. Its circular avatar loads from GitHub only when the card is composed, using the in-memory and disk cache in [`AuthorAvatarCache.kt`](../../app/src/main/java/moe/kmou424/taildroid/ui/screen/about/AuthorAvatarCache.kt). Stale avatars stay visible during revalidation or offline; a gradient `椛` monogram marks an empty cache. **Version & Runtime** lists the Companion app version (`<version> (<appVersionCode>)`), installed/staged Root module version (`<version> (<moduleVersionCode>)`), bundled module version, and `tailscaled` version separately. **Legal & Licenses** opens the project license, author notice, third-party notices, and generated dependency license catalog in the standard notice reader.

## 4. System Integration

- **Quick Settings Tile (`TailscaleTileService`):** Uses `ic_qs_taildroid`, displays the current connection state, and toggles `tailscale up` / `tailscale down` via root shell without launching `MainActivity`. A tap while the daemon is stopped starts it before bringing Tailscale up. `MainActivity` declares `android.service.quicksettings.action.QS_TILE_PREFERENCES`, so long-pressing the tile opens TailDroid at `Tab.Overview`.
- **Notification Access:** On Android 13 and newer, the main app entry requests `POST_NOTIFICATIONS` once when needed. The Companion app rechecks access when returning to the foreground.
- **Taildrop Arrival Receiver (`TaildropReceivedReceiver`):** Exported receiver gated by `android.permission.DUMP` listening for `moe.kmou424.taildroid.ACTION_TAILDROP_RECEIVED` emitted by `tailscaled`'s `feature/taildroid` extension after a `DirectFileMode` file completes. It validates the shared-storage path, awaits `MediaScannerConnection.scanFile` (bounded by a 3-second timeout inside `goAsync()`), and emits an in-process arrival event. When notifications are enabled, it posts an alert on channel `taildrop_received` whose tap intent (`ACTION_OPEN_TAILDROP`) navigates directly to `Tab.Taildrop` and refreshes received files.
