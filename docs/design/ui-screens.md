# TailDroid Companion Screen Specifications

This document specifies the Companion app's information hierarchy, navigation flows, and per-screen behavior. Each screen binds shared immutable `<Feature>UiState` and `<Feature>Actions` and renders natively under `UiMode.Miuix` and `UiMode.Material` per [`ui-design-system.md`](../standards/ui-design-system.md).

Interactive references: [`2026-11-27-taildroid-initial-architecture/ui-prototype.html`](../proposals/implemented/2026-11-27-taildroid-initial-architecture/ui-prototype.html), [`2026-11-30-android-runtime-and-ux-adaptation/ui-prototype.html`](../proposals/implemented/2026-11-30-android-runtime-and-ux-adaptation/ui-prototype.html), [`2026-12-01-split-tunnel-and-typography-polish/ui-prototype.html`](../proposals/implemented/2026-12-01-split-tunnel-and-typography-polish/ui-prototype.html), [`2026-12-01-decoupled-tailnet-and-magicdns-modes/ui-prototype.html`](../proposals/implemented/2026-12-01-decoupled-tailnet-and-magicdns-modes/ui-prototype.html), [`2026-12-01-cancellable-login-and-live-ping/ui-prototype.html`](../proposals/implemented/2026-12-01-cancellable-login-and-live-ping/ui-prototype.html), [`2026-12-01-taildrop-notifications-share-overlay-and-target-parity/ui-prototype.html`](../proposals/implemented/2026-12-01-taildrop-notifications-share-overlay-and-target-parity/ui-prototype.html), and [`2026-12-01-peers-identity-redesign-and-ping-chart-stability/ui-prototype.html`](../proposals/implemented/2026-12-01-peers-identity-redesign-and-ping-chart-stability/ui-prototype.html).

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
    ├── → RuntimeScreen (Daemon & Status: Daemon control, Session, Device Capabilities, Environment Readiness)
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

- **Machine names:** For both this device and other devices, show the admin console machine name, including automatic numbering and manual edits. Strip the matching tailnet DNS suffix at a label boundary, ignoring case and the trailing root dot. Preserve the full domain for shared devices with an unfamiliar suffix or when the suffix is unavailable. With no DNS name, fall back to the reported hostname, stable ID, first available Tailscale IP, then `Unknown`. Names update on the first refreshed snapshot containing the change, even with MagicDNS disabled.
- **Search Bar:** Rounded pill search input filtering by machine name, reported hostname, full DNS name, IP, advertised subnet CIDRs, OS, tags, or owner.
- **Filter Strip:** `All`, `Online`, `Exit Nodes`, `Subnets` (`Connected Button Group` in Material 3 Expressive; compact pill filter strip in Miuix — never oversized `TextButton`s). `Subnets` matches both `PrimaryRoutes` and non-self/non-default `AllowedIPs` standby subnet routers.
- **Peer List (grouped card in Miuix / segmented list in Material 3):**
  - Pins the local device (`Self`, marked `This device`) at the top when matching the active filter (`All`/`Online`/`Subnets`) while keeping `Overview` `Online peers` counts remote-only. Remote peers sort online first, then alphabetically by displayed name, with stable IDs breaking ties. Devices with the same name remain separate and retain their IPs and actions.
  - Each row shows: `40.dp` OS icon container (`Mobile`/`Desktop`/`Server`/`Television`) with online/offline dot indicator, bold machine name, tabular-mono primary IP, compact metadata pills (OS label, concrete subnet CIDR + `+N` overflow badge, `Exit`, `Shared`, first `tag:...`), and for remote peers a trailing `StatusTag` (`Direct` / `Peer Relay` / `DERP` / `Idle` / `Offline`, immediately upgraded by fresher cached probe paths) stacked above a compact tabular-mono cached latency readout (`5.0 ms`) when fresh.
  - While the `Peers` tab is actively settled in the foreground (`Lifecycle.State.STARTED`), a gentle staggered scheduler outside `TaildroidViewModel.mutex` probes visible online non-self peers on first entry (`tailscale ping -c 1 --timeout=2s --until-direct=false -- <ip>`, concurrency <= 2, 350ms launch stagger, 60-second TTL with sparse expiry re-probing and failure cooldown), sharing `PeerLatencyCache` bidirectionally with the Live Ping modal and cancelling immediately on tab departure or backgrounding.
  - Tapping a row opens `PeerDetailScreen`.
  - Miuix separates peers with inset dividers within one card. Both themes use an icon-led empty state, with distinct guidance for an empty peer list and a search or filter with no matches.

### 2.3 Taildrop (`ui/screen/taildrop/` + `ShareToTaildropActivity`)

- **Transfer Card:** A single `Send Files` CTA with an upload glyph (SAF `OpenMultipleDocuments` → official-parity `TaildropTarget` peer picker excluding ineligible cross-user `OwnedByOtherUser` devices → foreground `TaildropTransferService`). The download icon in the top bar checks for pending files (`taildroid-ctl taildrop receive --once` and a MediaStore scan).
- **Receive Settings Group:**
  - `Auto-Receive` toggle (**default ON** on supporting Root modules) — saves files on arrival in `DirectFileMode`. The Root module passes `TAILDROID_TAILDROP_DIR` to `tailscaled` at startup and hot-reloads changes live via `/localapi/v0/taildroid/taildrop` without restarting `tailscaled`, with zero resident receiver processes or periodic polling. The toggle is off and disabled when the setting is unavailable.
  - `Save Folder` (default `/sdcard/Download/Taildrop`): tapping opens Android's system folder picker (`OpenDocumentTree`, pre-pointed to the current shared-storage folder) directly without an intermediate dialog—cancelling leaves the path unchanged while selecting a supported folder applies immediately via live LocalAPI hot-reload. Long-pressing the row opens a quick menu offering `Reset default` when using a custom folder.
- **Recently Received Group:** File-icon rows show filename, size, and timestamp. Tap a row to open the file directly or its trailing icon to share it. Long-press a row for a quick menu with `Locate file` (opens the containing folder in Android system Files via `ACTION_VIEW` + `vnd.android.document/directory`), `Share`, and `Delete` (secondary `ConfirmDialog` followed by canonical non-symlink `mtime + size` verified root removal, MediaStore scan, and list refresh). An icon-led empty state explains where saved files appear. The active `Taildrop` tab refreshes on resume and on cross-process `ContentObserver` arrival notifications from `:push`, independent of notification access.
- **Share Sheet (`ShareToTaildropActivity`):** Translucent overlay activity (`Theme.TailDroid.ShareOverlay`) handling `ACTION_SEND` and `ACTION_SEND_MULTIPLE` by presenting the native Miuix/Material target-picker sheet directly over the source app with a shared-files count/size badge and official-parity `TaildropTarget` list; dismissing finishes the activity immediately.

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
2. **Session Group:** Shows `Session traffic` (`↓` / `↑` formatted bytes in `tnum`) in both Miuix and Material 3.
3. **Device Capabilities Group (backed by `taildroid-ctl status --json` `capabilities`):**
   - Shows status pills for `Kernel TUN`, `UID Split Tunneling`, `Live Hot-Reload`, and `IPv6 Global`.
4. **Environment Readiness Section (secondary troubleshooting list backed by `taildroid-ctl doctor --json`):**
   - The bottom group expands to show strictly the 5 actionable installation/runtime prerequisite checks (`root`, `module`, `binary`, `iptables`, `socket`) plus the Companion app `Notifications` check (`6 / 6` when healthy), keeping hardware/kernel probes exclusively in **Device Capabilities** with zero overlap. The notification check contributes to the pass count once a doctor report is available; its warning row opens Android App Notification Settings directly. `Re-check environment` in `More` expands the group and reruns the checks; pull to refresh also reruns the checks when the module is available.

### 3.3 Appearance (`ui/screen/appearance/`)

1. **UI Style Selector (2-column visual preview cards):**
   - Equal-height wireframes compare **Miuix** (green header and unified card) and **Material 3** (tonal indigo header and segmented rows) in the active color mode, with a primary border and check badge on the selected card.
2. **Theme Group:**
   - The `Color mode` row opens a native dropdown for System, Light, Dark, and AMOLED.
   - Material 3 also shows `Accent color` with Dynamic Wallpaper and curated seed swatches. Miuix uses its fixed HyperOS palettes.
3. **Navigation Group:**
   - **`Floating Bottom Bar`** (`悬浮底栏`) switch — default **ON** (`true`). When ON, Miuix renders `GlassNavigationBar`/`FloatingNavigationBar` and Material 3 renders `HorizontalFloatingToolbar`. When OFF, Miuix renders docked `NavigationBar` and Material 3 renders docked `ShortNavigationBar`.
4. **Language Group:**
   - The `App Language` row opens a dropdown for `Follow System`, `简体中文`, `繁體中文`, and `English`. Both Chinese options use script-level locale tags, so Taiwan, Hong Kong and Macau system locales match Traditional Chinese. The Settings summary reflects the selected app override or `Follow System`.

### 3.4 Access & Security (`ui/screen/networkaccess/`)

- **Inbound Access:** `Tailscale SSH` and `Shields up` toggles.

### 3.5 Peer Detail (`ui/screen/peerdetail/`)

- **Names:** The top bar and identity card follow the same heading rules as Peers. The specification card shows `Machine name` and `Reported hostname` separately for both local and remote devices, even when equal. An unavailable field shows `—`, including the machine name when the tailnet suffix cannot be identified. The reported hostname may reflect a Tailscale override. Copying the MagicDNS address retains the full domain without its root dot.

- **Hero Identity Card & Address Matrix:** OS icon medallion with online dot, bold machine name, live path `StatusTag`, compact metadata pills (`This device` / OS / owner or `Shared` / tags / `Exit`), and an integrated hairline-separated Address Matrix with fixed-width `MagicDNS`, `IPv4`, and `IPv6` protocol pills and trailing copy glyphs; tapping any row copies and always displays a confirmation Toast across Android 12–17.
- **Subnet Routes Group:** Shown when the node advertises subnets, listing each CIDR with a `Primary` / `Standby` pill and tap-to-copy Toast.
- **Device & Connection / Local System & Runtime Spec Card:** Structured two-column labeled key-value grid. On `Self`, shows local Android version/API, device model, Linux kernel (`Os.uname().release`), `tailscaled` version, Tailnet name, key expiry, and home DERP relay. On remote peers, shows OS, owner, key expiry (`Never expires` when unset), creation time, direct endpoint, DERP / Peer Relay, RX/TX session traffic, and last handshake / last seen.
- **Actions Group:** Omitted on `Self`. On remote peers, renders `Ping peer` (showing latest cached latency and path summary), `Use as exit node` / `Clear exit node` when applicable, and `Send via Taildrop` (strictly aligned with official `TaildropTarget` eligibility, explaining when unavailable on cross-user shared devices).
- **Live Ping Modal (`LivePingContent` + toolkit-free `PingLatencyChart` / `PingChartMath`):** Tapping `Ping peer` opens a native sheet (`MiuixSheet` in Miuix, `ModalBottomSheet` in Material 3) that streams `tailscale ping --until-direct=false -c 20 --timeout=3s -- <target>` in an isolated process group (`setsid` + stdin-EOF watcher, zero leaked child processes on Stop, dismiss, Back, peer switch, or `ON_STOP`). The Canvas chart uses a `40 ms`-floor tiered Y-axis with `1.25x` headroom and upward-only session hysteresis (`40 / 80 / 160 / 320 / 600 / 1200 / 2400 ms`), clamped Fritsch-Carlson monotone cubic curves, a dashed horizontal average reference line, dual color + shape markers (`●` Direct, `◆` DERP/PeerRelay, `×` Timeout), and tap-to-inspect readout alongside a 3-stat tabular monospace strip, fixed-height Path Verdict card, and fixed `116.dp` 5-row scrollable replies log. Path transitions and session stop/completion/dismiss trigger a silent daemon status sync so `Peers` updates immediately upon return.

### 3.6 Accounts, Exit Node, Split Tunneling, Subnet Routes, Netcheck, Logs, About

- **Accounts (`ui/screen/accounts/`):** Grouped accounts from `tailscale switch --list`, an active tag, tap to switch (tolerating `tailscale switch` exit code `1` on `Stopped` accounts by verifying `selected == true`), and a **Control Server** section hosting `Custom control server` (Headscale URL, displaying `Default (Tailscale)` for standard Tailscale URLs). When a cancellable pending OAuth login is active, `PendingNew`/`StartingAttempt` renders a highlighted `Pending sign-in` row at the top of the list (even when no saved accounts exist) and `PendingReauth` overlays the active saved row; tapping opens the sign-in URL (disabled while mutating) and the trailing `48.dp` `×` button opens the same secondary confirmation dialog synced with `Overview`. The top-bar plus icon adds an account (showing a native spinner while fetching a sign-in link, alongside a top linear progress indicator during account mutations); `More` contains `Refresh` and `Sign out` with confirmation. An icon-led card guides users when the list is empty.
- **Exit Node (`ui/screen/exitnode/`):** `None`, `Suggested`, eligible exit-node peers (marking offline candidates clearly and preserving a configured `ExitNodeID`/`ExitNodeIP` fallback entry if temporarily absent from candidates), and `Allow LAN Access`. An icon-led card explains how to enable an exit node when there are no candidates.
- **Split Tunneling (`ui/screen/splittunnel/`):** Per-app Exit Node routing controlled via `APP_SPLIT_MODE` (`Off`, `Exclude`, `Include Only`) and `APP_SPLIT_PACKAGES` (backward-compatible `packageName` for user 0 and `userId:packageName` for Dual Apps / Work Profile users), applied live without restarting `tailscaled`. A tinted scope notice explains that split tunneling applies to Exit Node traffic only, apps sharing a Linux UID are routed together, and all apps retain Tailnet and MagicDNS access (switching to a warning banner when `TUN_MODE=userspace` is active). Controls require explicit `capabilities.uidSplitTunnel == true` confirmation from the Root module; unsupported kernels display an unavailability notice and legacy modules without `capabilities` display a module-upgrade notice. Mode selection uses a native dropdown preference (`GlassDropdownPreference`/`WindowDropdownPreference` in Miuix; `ExpressiveRow` + `DropdownMenu` in Material 3); choosing `Off` hides the search bar and app list and shows a calm off-state card. When active (`Exclude` or `Include Only`), the page supports pull-to-refresh, places a `Show system apps` `Checkbox` inside the top-right overflow menu, provides a native `SearchBar` matching app label, package name, UID, or profile label, and lists apps in three-line `Checkbox` rows (label with compact non-wrapping Dual App / Work / System pills, monospace package name on Line 2, monospace `UID <uid>` on Line 3) keyed by `storageKey`.
- **Subnet Routes (`ui/screen/subnets/`):** `Accept routes` and an editable advertised CIDR list. A loaded list with no routes points to `Advertise routes`. Before preferences are available, the card shows loading or daemon availability guidance.
- **Netcheck (`ui/screen/netcheck/`):** Top-bar refresh and pull-to-refresh, the network capability summary, and one grouped list of DERP regions sorted by latency with tabular values and progress bars. Running, daemon-unavailable, and empty states use the standard icon-led empty-state card.
- **Logs (`ui/screen/logs/`):** Native segmented source switcher (`Daemon` / `Service`), native `SearchBar` keyword filter (highlighting matches inline), `All` / `Warn` / `Error` severity quick-filter chips with live tabular counts, and a zero-dependency virtualized formatted log console (`LogSyntax` + `LogConsole`) supporting both `tailscaled.log` and rotated structured `service.log`. Displays right-aligned `tnum` original 1-based line numbers pinned in a hairline-separated gutter, WCAG AA (`>= 4.5:1`) Light/Dark/AMOLED syntax highlighting (timestamps, severity/verbosity tags, subsystems, IP/CIDR/ports, `key=value`, quoted strings, error phrases) with subtle `Warn`/`Error` row bars and tints, an in-console toolbar (`N lines` / `M / N matched`, `Wrap` / `No wrap` synchronized horizontal scroll toggle, and `Bottom` anchor jump), and tap-to-copy single line with Toast confirmation. `More` contains `Copy logs`, `Export logs`, and `Refresh`. An icon-led card covers empty sources and filters with no matches.
- **About (`ui/screen/about/`):** The hero shows the app icon, `TailDroid`, and a version pill using the [toolkit-specific About pattern](../standards/ui-design-system.md#about-branding). The standalone author card displays `椛` and `Github@kmou424` in every locale and opens the author's GitHub profile. Its circular avatar loads from GitHub only when the card is composed, using the in-memory and disk cache in [`AuthorAvatarCache.kt`](../../app/src/main/java/moe/kmou424/taildroid/ui/screen/about/AuthorAvatarCache.kt). Stale avatars stay visible during revalidation or offline; a gradient `椛` monogram marks an empty cache. **Version & Runtime** lists the Companion app version (`<version> (<appVersionCode>)`), installed/staged Root module version (`<version> (<moduleVersionCode>)`), bundled module version, and `tailscaled` version separately. **Legal & Licenses** opens the project license, author notice, third-party notices, and generated dependency license catalog in the standard notice reader.

## 4. System Integration

- **Quick Settings Tile (`TailscaleTileService` in `android:process=":tile"`):** Uses `ic_qs_taildroid`, displays the current connection state, and toggles `tailscale up` / `tailscale down` via root shell without launching or thawing the main `MainActivity` Compose UI process (`ACTIVE_TILE` remains unset so `:tile` binds only while the shade is open and stays freezable/killable when idle). A tap while the daemon is stopped starts it before bringing Tailscale up. `MainActivity` declares `android.service.quicksettings.action.QS_TILE_PREFERENCES`, so long-pressing the tile opens TailDroid at `Tab.Overview`.
- **Notification Access:** On Android 13 and newer, the main app entry requests `POST_NOTIFICATIONS` once when needed. The Companion app rechecks access when returning to the foreground.
- **Taildrop Arrival Provider (`TaildropArrivalProvider` in `android:process=":push"`):** Exported `ContentProvider` (`authority = "${applicationId}.push"`, `android:permission="android.permission.DUMP"`, plus explicit `enforceCallingPermission(DUMP)` inside `call()`) invoked via synchronous Binder RPC (`/system/bin/content call --user 0 --uri content://moe.kmou424.taildroid.push --method notify_received --arg <path> [--extra sender:s:<sender>]`) from `tailscaled`'s `feature/taildroid` extension (drained through a bounded 64-item queue with 4 workers, validating `Result: Bundle[{ok=true}]` and stderr). This lets Tombstone / `cgroup v2` freezers with Binder wake support deliver notifications without requiring a Tombstone whitelist or thawing the main UI process. It validates the shared-storage path, posts the `IMPORTANCE_HIGH` `CATEGORY_MESSAGE` (`VISIBILITY_PRIVATE`) alert on channel `taildrop_received` (titled `Received <file> from <sender>` / `收到来自 <sender> 的文件 <file>` with unknown-sender fallback and relative save folder subtitle; tap intent `ACTION_OPEN_TAILDROP` navigates directly to `Tab.Taildrop`), emits `contentResolver.notifyChange(ARRIVAL_URI, null)` for cross-process foreground `ContentObserver` refresh, awaits `MediaScannerConnection.scanFile` (bounded to `2500 ms`), and returns `{ok=true}`.
