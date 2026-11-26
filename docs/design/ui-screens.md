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
    ├── → AppearanceScreen (UI Style, Floating Bottom Bar, Language, Color Mode, Accent)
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

Designed for **calm, at-a-glance status** with generous vertical rhythm — no multi-card Bento grid and no low-level daemon diagnostics dumped onto the home screen:

1. **Top Bar:** Collapsing title (`TailDroid` or `Overview`) with a single quick-action icon button to open `AppearanceScreen`.
2. **Conditional Health Alert (hidden when healthy):** Shown *only* when root access is denied, the Root module is missing, or `moduleVersionCode != BuildConfig.VERSION_CODE`. Offers one-tap module install/update (when `ALLOW_SELF_MODULE_INSTALL` is enabled and confirmed via dialog) and a secondary link to `RuntimeScreen`.
3. **Primary Connection Card:**
   - Top row: semantic `StatusTag` (`Connected · Direct` / `Connected · DERP` / `Needs Login` / `Stopped` / `Daemon Down`) and compact online-peer count chip (taps to `Peers` tab).
   - Headline: bold state title + tailnet name & MagicDNS hostname (omitted cleanly when empty).
   - Identity row: one-tap copy chips for Tailscale IPv4 (`100.x.y.z`) and IPv6 (`fd7a:...`) in tabular monospace with copy feedback.
   - Primary CTA: pill-shaped `Connect` / `Disconnect` / `Start Daemon` button (`>= 48.dp` height). When `BackendState == NeedsLogin`, also surfaces `Sign In` (opens auth URL) and `Copy URL`.
4. **Quick Status & Routing Group (3 clean navigable rows):**
   - **Exit Node:** Shows `None` or active node hostname; navigates to `ExitNodeScreen`.
   - **Network Path:** Shows `Direct` or home DERP region + latency (`Tokyo · 28 ms`); navigates to `NetcheckScreen`.
   - **Daemon & Runtime:** Shows `Running · v1.104.7` (or stopped/error state) with status dot; navigates to `RuntimeScreen`.

### 2.2 Peers (`ui/screen/peers/`)

- **Search Bar:** Rounded pill search input filtering by hostname, DNSName, IP, or OS.
- **Filter Strip:** `All`, `Online`, `Exit Nodes`, `Subnets` (`Connected Button Group` in Material 3 Expressive; compact pill filter strip in Miuix — never oversized `TextButton`s).
- **Peer List (grouped card in Miuix / segmented list in Material 3):**
  - Sorted online first, alphabetical within group.
  - Each row shows: `40.dp` OS icon container with online/offline dot indicator, bold hostname, tabular-mono primary IP + optional `Exit` / `Subnet` capability badge, trailing `StatusTag` (`Direct` / `DERP` / `Offline`) and chevron.
  - Tapping a row opens `PeerDetailScreen`.

### 2.3 Taildrop (`ui/screen/taildrop/` + `ShareToTaildropActivity`)

- **Transfer Card:** Concise two-action card with primary `Receive Waiting Files` button (invokes `taildroid-ctl taildrop receive --once` and scans received files into MediaStore) and secondary tonal `Pick Files to Send` button (SAF `OpenMultipleDocuments` → online peer picker → foreground `TaildropTransferService`).
- **Receive Settings Group:**
  - `Save Folder` (displays `/sdcard/Download/Taildrop`, opens edit dialog)
  - `Auto-Receive in Foreground` toggle (explicit foreground receive only; zero permanent background polling)
- **Recently Received Group:** File-icon-badged rows showing filename, size/timestamp, and explicit `Open` / `Share` actions.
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

1. **Daemon Status Card:** Running state `StatusTag`, `tailscaled` version, PID (tabular mono), socket readiness, and `Restart Daemon` action button.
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
   - Graphical wireframe previews comparing **Miuix** and **Material 3 Expressive**, with primary border + check badge on the active card and instant runtime switch.
2. **Navigation Layout Group:**
   - **`Floating Bottom Bar`** (`悬浮底栏`) switch — default **ON** (`true`). When ON, Miuix renders `GlassNavigationBar`/`FloatingNavigationBar` and Material 3 renders `HorizontalFloatingToolbar`. When OFF, Miuix renders docked `NavigationBar` and Material 3 renders docked `ShortNavigationBar`.
3. **Language Group:**
   - `App Language` picker (`Follow System` / `简体中文` / `English`).
4. **Color Mode Selector:**
   - `Follow System`, `Light`, `Dark`, `AMOLED` (Connected Button Group in Material 3 Expressive; compact segmented/card picker in Miuix).
5. **Accent Color Swatches:**
   - Horizontal row of circular `44.dp` swatches (`Dynamic Wallpaper` gradient circle + 5 curated seed colors) with high-contrast checkmark overlay on the selected circle — replacing legacy switch lists.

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
- **Logs (`ui/screen/logs/`):** Source switcher (`Daemon` / `Service` — Connected Button Group in Material 3, segmented selector in Miuix), search filter, monospace log viewer, and `Copy` / `Share` actions.
- **About (`ui/screen/about/`):** Adaptive Icon preview badge, `TailDroid` version, installed module version, `tailscaled` version, project license (`PolyForm-Noncommercial-1.0.0`), `NOTICE`, `THIRD_PARTY_NOTICES.md`, and generated dependency license catalog (`LicenseDetailScreen`).

## 4. System Integration

- **Quick Settings Tile (`TailscaleTileService`):** Uses `ic_qs_taildroid`, displays `Connected` / `Disconnected` / `Unavailable`, and toggles `tailscale up` / `tailscale down` via root shell without launching `MainActivity`.
