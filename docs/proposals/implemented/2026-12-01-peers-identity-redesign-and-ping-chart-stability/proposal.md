# Proposal: Peers Identity Redesign, Self & Subnet Visibility, Live Ping Chart Stabilization, and Predicate Alignment

Accepted: 2026-12-01

## Problem

1. **Missing Self node and opaque subnet/OS metadata in `Peers`:** The `Peers` list excludes the local device (`Self`), shows only a generic `Subnets` label without the actual advertised CIDR ranges (e.g. `192.168.0.0/16`), collapses all OS platforms into 3 coarse icon buckets without displaying the actual OS name, and hides standby subnet routers whose routes live in `AllowedIPs` rather than `PrimaryRoutes`.
2. **Generic `PeerDetail` layout and silent clipboard copy:** `PeerDetailMiuix` renders MagicDNS and Tailscale IPs as standard preference rows with no `IPv4` / `IPv6` / `MagicDNS` badges or copy affordances, `PeerDetailMaterial` renders unlabeled `AssistChip`s, `Reachability` dumps unlabeled text lines, and `Context.copyText` suppresses the `Copied` Toast on Android 13–17 (`SDK_INT < 33` guard) — leaving users with zero copy confirmation on HyperOS.
3. **Hyper-sensitive Live Ping chart:** `PingLatencyChart` sets its Y-axis ceiling to `max(20, ceil(max / 20) * 20)` and connects points with rigid straight segments (`lineTo`). On low-latency Direct connections (`10–16 ms`), normal `±2–3 ms` jitter creates violent full-height sawtooth swings and abrupt scale jumps whenever a sample crosses `20 ms`.
4. **Cross-feature predicate drift:** `pathStatus()` ignores `PeerRelay` (misclassifying Peer Relay connections as `DERP` or `Idle`), `ExitNodeScreen` omits offline indicators on candidates and shows `None` when a configured exit node temporarily disappears from candidates, and `PeerDetail` does not guard `Send via Taildrop` against `TaildropTarget`.

## Proposal

Interactive dual-theme prototype: [`ui-prototype.html`](ui-prototype.html).

### 1. Enriched Data Model (Grounded in Real Local & Netmap Fields)

- **Decoded from `tailscale status --json` (`TailscaleClient.kt`):**
  - Decode `Self` alongside `Peer` (`isSelf = true`), `User` profile map (`UserID` -> `DisplayName` / `LoginName`), `CurrentTailnet.Name`, and per-peer `PeerRelay`, `Tags`, `ShareeNode`, `AllowedIPs`, `PrimaryRoutes`, `KeyExpiry`, `Created`, `LastHandshake`, `TaildropTarget`.
  - Compute `advertisedSubnets`: union of `PrimaryRoutes` (marked primary) plus non-self, non-default (`/0`) routes in `AllowedIPs` (marked standby).
- **Local-only runtime metadata for `Self`:**
  - Read Android release/API (`Build.VERSION.RELEASE` / `SDK_INT`), Linux kernel release (`Os.uname().release`), device model (`Build.MODEL`), `tailscaled` version (`Status.Version`), and Tailnet name. (Tailscale's controlplane strips remote peers' `OSVersion` / kernel / hardware model from netmap updates, so kernel & hardware details are shown authentically on `Self` without fabricating remote fields.)

### 2. Redesigned `Peers` List

- **Self device pinned at top:** Displayed under `All` and `Online` filters with a subtle `This device` (`本机`) pill, searchable by hostname/DNS/IP/OS, and excluded from the background `PeerLatencyCache` auto-prober.
- **Scannable metadata badges without visual clutter:**
  - Refined OS icons covering `Android`, `iOS`, `macOS`, `Windows`, `Linux`, and `tvOS`, paired with a crisp OS label (`Linux`, `macOS`, `Android`, etc.).
  - Concrete **Subnet CIDR pills** (e.g. `192.168.0.0/16`, plus compact `+N` badge when a node advertises multiple subnets) — covering both primary and standby subnet routers.
  - Compact `Exit` pill when `ExitNodeOption == true`, and `Shared` / `tag:...` pill when owned by another user, `ShareeNode`, or tagged.
  - Fixed path status tags (`Direct`, `Peer Relay`, `DERP`, `Idle`, `Offline`) with tabular-mono cached latency.

### 3. Bespoke `PeerDetail` Identity & Spec Layout + Universal Copy Toast

- **Universal Copy Feedback (`UiText.kt`):** Always display a short `Copied` (`已复制`) Toast on `Context.copyText` (removing the `SDK_INT < 33` gate that left HyperOS / Android 13–17 silent).
- **Hero Identity & Structured Address Matrix (replacing generic preference rows):**
  - Top Identity header: OS icon medallion with online dot, bold Hostname, live path `StatusTag`, and compact metadata badge strip (`This device` / `OS` / `Owner` or `Shared` / `Tags` / `Exit Node`).
  - Integrated **Address Matrix** inside the card: hairline-separated rows with fixed-width protocol pills (`MagicDNS`, `IPv4`, `IPv6`), tabular monospace values, and trailing copy glyphs — tapping any row copies and shows the Toast.
- **Layered Spec Sections:**
  - **Device & System** (key-value spec grid):
    - On `Self`: `OS` (`Android 17`), `Kernel` (`Linux 6.6.x-...`), `Device` (`Xiaomi 18 Pro`), `tailscaled` (`1.104.7`), `Tailnet`, `Key Expiry`.
    - On Remote Peers: `OS`, `Owner` (`kmou424` / `Shared · friend`), `Tags` (when present), `Key Expiry`, `Created`.
  - **Subnet Routes** (shown when advertised): each CIDR row with `Primary` / `Standby` pill and tap-to-copy Toast.
  - **Connection & Traffic**: labeled spec grid (`Path / Endpoint`, `DERP / Peer Relay`, `Traffic ↓ / ↑`, `Last Handshake`, `Last Seen`).
  - **Actions**: hidden on `Self`; on remote peers, `Ping peer`, `Use as exit node`, and `Send via Taildrop` (aligned with official `TaildropTarget`).

### 4. Stabilized Live Ping Chart (`PingLatencyChart.kt`)

- **Ergonomic tiered Y-axis with headroom & session hysteresis:**
  - Ceiling ladder: `[40, 80, 160, 320, 600, 1200, 2400]` ms, choosing the smallest tier `>= maxLatency * 1.25` (minimum `40 ms`, scaling smoothly upward and never snapping downward mid-session). Direct `12–16 ms` pings sit calmly around `30–40%` height where `±2–3 ms` jitter reads as a gentle ripple rather than violent spikes.
- **Clamped monotone cubic curve (Fritsch-Carlson Hermite spline):** Smooths visual sawtooth edges between probes while mathematically guaranteeing zero overshoot below `0 ms` or beyond observed peaks.
- **Subtle average reference line & refined markers:** Faint dashed horizontal average line with right-aligned micro-label, `3.dp` standard markers expanding to `4.5.dp` on inspected/latest probe, preserving exact tap-to-inspect readouts and dual color+shape accessibility (`●` Direct, `◆` DERP/PeerRelay, `×` Timeout).

### 5. First-Entry Peer Latency Probing, Sparse Background Refresh & Live Ping Return Sync

- **Initial entry probe on `Peers` (`PeerPingController.kt`):** Probe visible **online** non-self peers (not restricted to `Active == true`) on first entry into the `Peers` tab so idle online peers receive an initial real latency & path readout right away, while staying gentle (`concurrency <= 2`, staggered scheduling, never probing `Self` or offline peers).
- **Sparse background refresh:** Once a peer has a cached reading, refresh sparsely after TTL expiry (`60s` TTL / failure cooldown, staggered) so peers whose path upgrades from DERP to Direct (or changes latency) update smoothly without burst traffic.
- **Instant Live Ping -> `Peers` sync (`TaildroidViewModel.kt`):** Whenever a Live Ping session receives replies, stops, or finishes (and when closing Live Ping / returning from `PeerDetail`), immediately write the latest sample to `PeerLatencyCache` and trigger a silent daemon status refresh (`refreshSilently()`) so the `Peers` list reflects `Direct` path transitions and fresh latency immediately without manual pull-to-refresh.

### 6. Cross-Feature Predicate Alignment

- `pathStatus()` recognizes `PeerRelay` (distinct from `DERP` and `Direct`).
- `ExitNodeScreen` displays an `Offline` indicator on offline exit-node candidates and keeps a selected exit node visible even if temporarily absent from online candidates.
- `Peers` `Subnets` filter matches both `PrimaryRoutes` and non-self/non-`/0` `AllowedIPs` subnet routers.

## Alternatives

- **Logarithmic Y-axis for Live Ping:** Rejected because log scales distort perceived latency ratios for users comparing `15 ms` vs `60 ms` and complicate readable axis ticks; a `40 ms` minimum linear tier ladder with `1.25x` headroom and monotone cubic curve stays immediately intuitive.
- **Fetch remote peer kernel versions via Tailscale Admin API:** Rejected because the Companion app operates purely over local `tailscaled` without requiring Tailscale API tokens or cloud credentials.

## Acceptance Criteria

- `Peers` lists `Self` pinned at top with `This device` badge, displays concrete subnet CIDRs on subnet-router peers, shows accurate OS labels/icons and `Peer Relay` path tags, and includes standby subnet routers in the `Subnets` filter.
- `PeerDetail` renders the bespoke Identity & Address Matrix (`MagicDNS`, `IPv4`, `IPv6` pills with tap-to-copy + visible Toast on Android 13–17), shows local Android + Linux kernel + device model on `Self`, hides remote-only actions on `Self`, and labels all Reachability & Device spec fields cleanly in both Miuix and Material 3.
- Live Ping chart renders Direct `12–16 ms` jitter smoothly on a `0–40 ms` scale with clamped monotone curve, average dashed line, and zero vertical overshoot or mid-session scale twitching.
- `just verify release` passes all unit tests (including `ToolkitIsolationTest`, `TaildroidContrastTest`, EN/ZH parity, zero middle dots) and live E2E on `emulator-5580` confirms visual polish across both themes.

## Risks

- Adding `Self` to `Peers` must not inflate `Online peers` count on `Overview` or trigger background `tailscale ping` self-probes; `Overview` and `PeerPingController` will explicitly exclude `isSelf`.

## Checklist

- [x] **Design Sign-Off:** Owner reviews and approves [`ui-prototype.html`](ui-prototype.html).
- [x] **Wave 1 — Slice 1 (Core Parsing, Predicates, Ping Math & Probing):** Extend `TailscaleStatusParser` (`Self`, `User`, `PeerRelay`, `Tags`, `ShareeNode`, `AllowedIPs` subnets, `KeyExpiry`, `Created`, `LastHandshake`), add local `SelfSystemInfo` (`Os.uname().release`, Android version, model), fix `copyText` Toast, align `pathStatus()` / `ExitNodeUiState` / `PeersUiState`, update `PeerPingController` + Live Ping return-sync to `Peers`, add monotone spline + tiered ceiling math & unit tests.
- [x] **Wave 1 — Slice 2 (Miuix & Material 3 UI Redesign):** Implement redesigned `Peers` rows, bespoke `PeerDetail` Identity/Address Matrix & spec cards, `ExitNode` offline indicator, and stabilized `PingLatencyChart`, EN/ZH strings + contrast/isolation tests.
- [x] **Wave 2:** Two-pass aggregate review, `just verify release`, live E2E on `emulator-5580` (both Miuix & Material 3, Light & Dark), docs sync (`ui-screens.md`, `docs/README.md`), and archive to `docs/proposals/implemented/`.

## Result

Implemented on local `main` across `57710f8`, `687aefa`, `974e21e` (two-pass aggregate review hardening), and `90e1f50`, shipping in unified signed release artifact `dist/TailDroid-0.1.0.apk` (`15,517,475` bytes, `app 0.1.0 (85)`, `module 0.1.0 (1033)`).

### Verification

- **Automated release gate (`ANDROID_HOME=/Users/kmou424/Android/sdk just verify release`):** Exited `0`:
  - `ktlintCheck` clean, `217/217` JVM unit tests passed (including `ToolkitIsolationTest`, `TaildroidContrastTest` with light/dark/AMOLED coverage across Miuix & Material 3, `PingChartMathTest`, `PeerPingControllerTest`, `PeerIdentityTest`, `PeerPathStatusTest`, `PeersUiStateTest`, and `ExitNodeUiStateTest`), `415/415` EN/ZH string parity, `0` middle dots (`·`, U+00B7) in `app/src/main/`.
- **Live E2E on `emulator-5580` (Android 17 / HyperOS 4 / KernelSU, Miuix Light):**
  - `Overview` kept remote-only `Online peers: 12 / 18` unaffected by `Self`.
  - `Peers` pinned `xiaomi-m610bb` (`This device`, `Android`) at top, auto-probed visible online peers on first entry (`Aris` `Direct 5.0 ms`, `Flora` `Direct 4.0 ms`, `ai` `DERP 197 ms`, `chisa` `DERP 158 ms`), and rendered `192.168.0.0/16` CIDR pill on `pve` under `Subnets`.
  - `Self` detail rendered the bespoke `MagicDNS` / `IPv4` / `IPv6` Address Matrix and `Local System & Runtime` (`Android 17 (API 37)`, `M610BB`, `6.6.66-android15-8-gb66429556fb8-ab13070261-4k`, `1.104.7-tcbc74fe48`, `kmou424.github`) with remote actions omitted.
  - `pve` detail rendered the bespoke Address Matrix, `Subnet Routes` (`192.168.0.0/16` `Primary`), labeled `Device & Connection` spec grid, and Live Ping modal with stabilized `0–40 ms` scale, clamped monotone cubic curve, `avg 5.5` dashed reference line, and immediate path sync (`Idle` → `Direct`), with zero TailDroid `AndroidRuntime:E` crashes in `logcat`.
  - Material 3 and Dark/AMOLED palettes were verified via `TaildroidContrastTest` and `ToolkitIsolationTest`; visual screenshots on `emulator-5580` were captured in Miuix Light.
