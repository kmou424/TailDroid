# TailDroid Companion Screen Specifications

This document specifies the information hierarchy, navigation flows, and per-screen behavior for `TailDroid` Companion v1. Every screen binds shared immutable `<Feature>UiState` + `<Feature>Actions` and renders natively under `UiMode.Miuix` and `UiMode.Material` per [`ui-design-system.md`](ui-design-system.md).

Interactive reference: [`ui-prototype.html`](../proposals/proposed/2026-11-27-taildroid-initial-architecture/ui-prototype.html).

## 1. Navigation Map

Four top-level tabs inside a shared `HorizontalPager`, paired with focused secondary screens so top-level pages remain calm and scannable:

```text
Top-Level Tabs (HorizontalPager)
├── Overview (Tab 1)
│   ├── → ExitNodeScreen
│   ├── → NetcheckScreen
│   └── → RuntimeScreen (Daemon control, session summary, environment readiness)
├── Peers (Tab 2)
│   └── → PeerDetailScreen
├── Taildrop (Tab 3)
│   └── ShareToTaildropActivity (external Android Share sheet entry)
└── Settings (Tab 4)
    ├── → AppearanceScreen (UI Style, Floating Bottom Bar, Language, Color Mode, Material 3 Accent)
    ├── → AccountsScreen
    ├── → ExitNodeScreen
    ├── → SubnetsScreen
    ├── → NetworkAccessScreen (Accept DNS, Tailscale SSH, Shields Up, Control Server)
    ├── → RuntimeScreen (Daemon control, Boot/TUN/Taildrop folder, Environment Check)
    ├── → NetcheckScreen
    ├── → LogsScreen
    └── → AboutScreen → LicenseDetailScreen
```

## 2. Top-Level Screens

### 2.1 Overview (`ui/screen/overview/`)

Designed with **pure vertical native card rhythm (zero Bento grids)** — keeping high-signal Tailnet status inside each design system's standard card and list patterns while delegating heavy daemon controls and troubleshooting to secondary screens:

1. **Top Bar:** Collapsing title (`Overview`) with a circular Appearance action in Miuix and a filled tonal icon action in Material 3.
2. **Conditional Health Alert (hidden when healthy):** Shown *only* when root access is denied, the Root module is missing, or `moduleVersionCode != BuildConfig.VERSION_CODE`. Offers one-tap module install/update (when `ALLOW_SELF_MODULE_INSTALL` is enabled and confirmed via dialog) and a secondary link to `RuntimeScreen`.
3. **Card 1 — Primary Connection Status Card:**
   - Both modes align the state headline and status pill on one row, place the monospace MagicDNS name below, and use a leading power glyph on the action button. `Sign In` and `Copy URL` appear when an auth URL is available.
   - **Miuix:** A green connected surface and CTA adapt to Light, Dark, and AMOLED. Other states use neutral card surfaces and the native primary CTA.
   - **Material 3 Expressive:** The tonal card uses `primaryContainer` when connected and `surfaceContainerHigh` otherwise, with a rounded status glyph and a full-pill power button.
4. **Card 2 — Tailnet Summary Card (vertical stacked info — NO Bento grid):**
   - **Miuix:** One padded card with leading domain icons, stacked labels and values, and trailing copy or chevron affordances:
     - **Tailscale IP:** `100.84.12.9` + `fd7a:115c::4a2` (`tnum` monospace, tap to copy)
     - **Online Peers:** `6 / 9 Online` (taps to `Peers` tab)
     - **Exit Node:** `None` or active node name (taps to `ExitNodeScreen`)
   - **Material 3 Expressive:** Official segmented `ListItem` group (`ListItemDefaults.segmentedShapes(index, 3)`, `surfaceContainer`, `20.dp` outer / `4.dp` inner / `2.dp` gap, zero hairlines) with leading Material Rounded icons (`Dns`, `Hub`, `Public`) and trailing copy action / chevrons.
5. **Card 3 — Service & Network Card (2 concise drill-down rows):**
   - **Network Path:** Shows `Direct · Tokyo DERP (28 ms)` (or current relay state); navigates to `NetcheckScreen`.
   - **Daemon & Runtime:** Shows `tailscaled v1.104.7 · Running` (or stopped/error state); navigates to `RuntimeScreen` (keeping PID, restart button, session traffic, Standby seam, and Environment Readiness off the home screen).
   - **Miuix:** `SmallTitle` outside a Miuix `Card` containing two native `ArrowPreference` rows with outlined domain icons.
   - **Material 3 Expressive:** Section label + 2-row segmented `ListItem` group (`ListItemDefaults.segmentedShapes(index, 2)`) with leading Material Rounded icons (`Bolt`, `Memory`) and trailing chevrons.

### 2.2 Peers (`ui/screen/peers/`)

- **Search Bar:** Rounded pill search input filtering by hostname, DNSName, IP, or OS.
- **Filter Strip:** `All`, `Online`, `Exit Nodes`, `Subnets` (`Connected Button Group` in Material 3 Expressive; compact pill filter strip in Miuix — never oversized `TextButton`s).
- **Peer List (grouped card in Miuix / segmented list in Material 3):**
  - Sorted online first, alphabetical within group.
  - Each row shows: `40.dp` OS icon container with online/offline dot indicator, bold hostname, tabular-mono primary IP + optional `Exit` / `Subnet` capability badge, trailing `StatusTag` (`Direct` / `DERP` / `Offline`) and chevron.
  - Tapping a row opens `PeerDetailScreen`.
  - Miuix separates peers with inset dividers within one card. Both themes place the empty message in a padded card.

### 2.3 Taildrop (`ui/screen/taildrop/` + `ShareToTaildropActivity`)

- **Transfer Card:** Primary `Send Files` button with an upload glyph (SAF `OpenMultipleDocuments` → online peer picker → foreground `TaildropTransferService`) and secondary `Check Pending Files` button with a download glyph (manual fallback invoking `taildroid-ctl taildrop receive --once` and scanning received files into MediaStore).
- **Receive Settings Group:**
  - `Auto-Receive` toggle (**default ON** on supporting Root modules) — event-driven automatic saving on arrival via `tailscale file get --loop`. The toggle is off and disabled if the Root module does not expose the setting. TailDroid adds no periodic receiver polling; the stock CLI renews its long LocalAPI wait and retries transient errors.
  - `Save Folder` (displays `/sdcard/Download/Taildrop`, opens edit dialog)
- **Recently Received Group:** File-icon-badged rows showing filename, size/timestamp, and explicit `Open` / `Share` actions, or a padded card when empty.
- **Share Sheet (`ShareToTaildropActivity`):** Handles `ACTION_SEND` and `ACTION_SEND_MULTIPLE` with an idiomatic peer-picker sheet matching the active `UiMode`.

### 2.4 Settings (`ui/screen/settings/`)

Kept intentionally concise (4 short groups, 9 navigable rows) so users scan and drill down effortlessly:

1. **Personalization:**
   - `Appearance` (summary: current UI style + language) → `AppearanceScreen`
2. **Tailscale:**
   - `Accounts` → `AccountsScreen`
   - `Exit Node` (summary: current exit node) → `ExitNodeScreen`
   - `Subnet Routes` (summary: accepted/advertised state) → `SubnetsScreen`
   - `Network & Access` (`Accept DNS`, `Tailscale SSH`, `Shields Up`, `Custom Control Server`) → `NetworkAccessScreen`
3. **Service & Diagnostics:**
   - `Daemon & Runtime` (summary: running state + version) → `RuntimeScreen`
   - `Netcheck` → `NetcheckScreen`
   - `Logs` → `LogsScreen`
4. **About:**
   - `About TailDroid` (summary: `v<version>`) → `AboutScreen`

## 3. Secondary Screens

### 3.1 Daemon & Runtime (`ui/screen/runtime/` — replaces standalone Doctor & Overview runtime dump)

Dedicated operational screen for `tailscaled` and the Root module:

1. **Daemon Status Card:** Chip glyph and title with the status tag to the right. The full-width monospace subtitle shows the daemon version, PID, and socket readiness. The tonal `Restart Daemon` button has a leading refresh glyph.
2. **Session & Standby Group:**
   - Session traffic (`RX` / `TX` formatted bytes in `tnum`)
   - Standby Mode: `Standard (Always-On)` (read-only extension seam reserved for the follow-up Wake Enhancer proposal)
3. **Module Behavior Group:**
   - `Auto-Start on Boot` toggle
   - `Networking Mode` picker (`Kernel TUN` / `Userspace`)
   - `Taildrop Folder` editable row
4. **Environment Readiness Section (secondary troubleshooting list backed by `taildroid-ctl doctor --json`):**
   - Collapsed or cleanly grouped at the bottom of `RuntimeScreen` with a `Re-check` action, displaying technical pass/warn/fail items (`Root access`, `Module installed`, `tailscaled binary`, `/dev/net/tun`, `Unix socket`) strictly as daemon runtime prerequisites rather than a hook-manager self-check showcase.

### 3.2 Appearance (`ui/screen/appearance/`)

1. **UI Style Selector (2-column visual preview cards):**
   - Equal-height wireframes compare **Miuix** (green header and unified card) and **Material 3** (tonal indigo header and segmented rows) in the active color mode, with a primary border and check badge on the selected card.
2. **Navigation Layout Group:**
   - **`Floating Bottom Bar`** (`悬浮底栏`) switch — default **ON** (`true`). When ON, Miuix renders `GlassNavigationBar`/`FloatingNavigationBar` and Material 3 renders `HorizontalFloatingToolbar`. When OFF, Miuix renders docked `NavigationBar` and Material 3 renders docked `ShortNavigationBar`.
3. **Language Group:**
   - `App Language` picker (`Follow System` / `简体中文` / `English`).
4. **Color Mode Selector:**
   - `Follow System`, `Light`, `Dark`, `AMOLED` (Connected Button Group in Material 3 Expressive; compact segmented/card picker in Miuix).
5. **Accent Color (Material 3 only):**
   - A tonal card holds the `Dynamic Wallpaper` swatch and curated seed colors. The selected swatch has a high-contrast checkmark.

### 3.3 Network & Access (`ui/screen/networkaccess/`)

Focused Tailscale client flags and control-plane overrides:
- `Accept DNS (MagicDNS)` toggle
- `Tailscale SSH` toggle
- `Shields Up` toggle
- `Custom Control Server` (Headscale URL) editable row

### 3.4 Peer Detail (`ui/screen/peerdetail/`)

- **Identity Card:** Hostname, MagicDNS name, OS badge, Tailscale IPv4 & IPv6 with one-tap copy.
- **Reachability Group:** Endpoint / DERP relay, RX/TX counters, last seen, and interactive `Ping Peer` (`tailscale ping -c 1`) displaying live latency in `tnum`.
- **Actions Group:** `Use as Exit Node` / `Clear Exit Node` (when peer advertises exit node), `Send File via Taildrop`.

### 3.5 Accounts, Exit Node, Subnet Routes, Netcheck, Logs, About

- **Accounts (`ui/screen/accounts/`):** Account list from `tailscale switch --list`, active marker, tap to switch, `Add Account`, and confirmed `Log Out`.
- **Exit Node (`ui/screen/exitnode/`):** `None`, `Suggested`, eligible exit-node peers, and `Allow LAN Access` toggle.
- **Subnet Routes (`ui/screen/subnets/`):** `Accept Routes` toggle + editable advertised CIDR list.
- **Netcheck (`ui/screen/netcheck/`):** Refresh action, UDP/IPv4/IPv6/Mapping-Varies/Hairpinning summary badges, and sorted DERP region latency bars in `tnum`.
- **Logs (`ui/screen/logs/`):** Native segmented source switcher (`Daemon` / `Service`), search filter, monospace log viewer, and `Copy` / `Share` actions.
- **About (`ui/screen/about/`):** Adaptive Icon preview badge, `TailDroid` version, installed module version, `tailscaled` version, project license (`PolyForm-Noncommercial-1.0.0`), `NOTICE`, `THIRD_PARTY_NOTICES.md`, and generated dependency license catalog (`LicenseDetailScreen`).

## 4. System Integration

- **Quick Settings Tile (`TailscaleTileService`):** Uses `ic_qs_taildroid`, displays the current connection state, and toggles `tailscale up` / `tailscale down` via root shell without launching `MainActivity`. A tap while the daemon is stopped starts it before bringing Tailscale up.
