# Proposal: Decouple Tailnet Data-Plane Mode and MagicDNS Mode (with Core Settings & IA Reorganization)

Accepted: 2026-12-01

Interactive prototype: [`ui-prototype.html`](ui-prototype.html)

## Problem

1. **Coupled DNS hijacking:** TailDroid currently couples OS-level MagicDNS interception (`ts-android-dns` `iptables -t nat` DNAT) to `TUN_MODE`. In `TUN_MODE=kernel`, enabling `Accept DNS (MagicDNS)` unconditionally hijacks port 53 away from a primary TPROXY core (such as `mihomo`'s `NAT_DNS_FORWARD -> 1053`), while turning `Accept DNS` off disables `tailscaled`'s internal MagicDNS records so `DNS_LISTEN` cannot forward MagicDNS either.
2. **Mixed configuration and diagnostics responsibilities:** `Daemon & Runtime` (`RuntimeScreen`) currently mixes daemon status, hardware capabilities, and environment diagnostics together with core networking configuration (`AUTO_START`, `TUN_MODE`, `PROXY_LISTEN`, `DNS_LISTEN`), while `Accept DNS` sits separately inside `Network & Access`.
3. **Settings taxonomy overlap:** Once `Accept DNS` moves alongside `MagicDNS mode` and `MagicDNS forwarder`, the remaining items in `Network & Access` (`Tailscale SSH`, `Shields up`, `Custom control server`) no longer describe "Network" — creating semantic overlap with `Core Settings` while `Custom control server` (Headscale login target) belongs with `Accounts`, and routing controls (`Exit Node`, `Split Tunneling`, `Subnet Routes`) form a distinct traffic-routing domain.

## Proposal

Decouple **Tailnet data-plane mode** (`TUN_MODE`) from **MagicDNS delivery mode** (`DNS_MODE`), and reorganize `Settings` around clean, non-overlapping user mental models:

### 1. Configuration & Runtime Contract (`ctl/` + `tailscaled/`)

- Add `DNS_MODE` to `/data/adb/taildroid/runtime.conf` with allowed values:
  - `kernel` (default): install Android `iptables` `ts-android-dns` DNAT when `Accept DNS` is enabled and `TUN_MODE=kernel`.
  - `userspace`: skip OS-level `iptables` `ts-android-dns` hijacking completely (cleaning up any stale `ts-android-dns` chains) even when `TUN_MODE=kernel`, while keeping `tailscaled`'s internal `dns.Manager` active when `Accept DNS` is enabled.
- Update `tailscaled/patches/04-android-dns-and-netstack.patch` (`androidManager.SetDNS`):
  - Skip installing `ts-android-dns` rules (clear `cfg.Nameservers = nil` and remove stale chains on first call) whenever `m.tun == "userspace-networking"` **OR** `TAILDROID_DNS_MODE=userspace`.
- Update `ctl/src/daemon.rs` (`start_daemon`):
  - Pass `TAILDROID_DNS_MODE=<DNS_MODE>` to `tailscaled`.
  - Pass `TAILDROID_DNS_LISTEN=<DNS_LISTEN>` **only** when effective DNS mode is `userspace` (i.e. `DNS_MODE=userspace` or `TUN_MODE=userspace`) and `DNS_LISTEN` is non-empty, so `DNS_MODE=kernel` never binds an unused loopback port.
  - Keep `PROXY_LISTEN`, `TUN_MODE`, `DNS_MODE`, and `DNS_LISTEN` write-only on `taildroid-ctl config set` (no automatic daemon restart; staged via the Companion app's draft-save-confirm-restart flow).
  - Keep overlapping loopback endpoint validation between `PROXY_LISTEN` and `DNS_LISTEN`.

### 2. Companion App Information Architecture & Minimalist UI

Keep every preference row **concise and quiet — NO redundant explanatory paragraphs under standard toggles or dropdowns**:

1. **`Settings` (`SettingsUiState.kt`) — 5 clear domain groups:**
   - **Personalization (`个性化`):**
     - `Appearance` (`外观`)
   - **Connection & Core (`连接与核心`):**
     - `Accounts` (`账号`) — active account management + `Custom control server` (Headscale)
     - `Core Settings` (`核心设置`, two-line summary `Tailnet: <TUN|Userspace>\nMagicDNS: <Off|Kernel|Userspace>` / `Tailnet：<TUN|用户空间>\nMagicDNS：<关闭|内核|用户空间>`, falling back to `Tailnet: <TUN|Userspace>` before preferences load) — startup, Tailnet transport, local proxy, and MagicDNS
     - `Access & Security` (`访问与安全`) — inbound access & security switches (`Tailscale SSH`, `Shields up` / `屏蔽入站连接`)
   - **Traffic & Routing (`流量路由`):**
     - `Exit Node` (`出口节点`)
     - `Split Tunneling` (`分应用代理`)
     - `Subnet Routes` (`子网路由`)
   - **Service & Diagnostics (`服务与诊断`):**
     - `Daemon & Status` (`守护进程与状态`, summary `tailscaled v<ver> (Running)`) — renamed in place, operational status & diagnostics only
     - `Netcheck` (`网络检测`)
     - `Logs` (`日志`)
   - **About (`关于`):**
     - `About TailDroid` (`关于 TailDroid`)
2. **`Accounts` (`ui/screen/accounts/`):**
   - Keeps the account list, top-bar `+` add-account action, and `More` (`Refresh`, `Sign out`).
   - Adds a **`Control Server` (`控制服务器`)** section below the accounts list hosting **`Custom control server` (`自定义控制服务器`)** (reusing `EditTextDialog` -> `login(controlUrl)`), colocating Headscale server selection with account login.
3. **`Core Settings` (`ui/screen/coresettings/` — NEW dedicated screen):**
   - **Startup section (`启动`):**
     - `Auto-start on boot` (`AUTO_START`) switch (live, no subtitle).
   - **Tailnet section (`Tailnet`):**
     - `Tailnet mode` (`TUN_MODE`): dropdown (`TUN` / `Userspace`; ZH: `TUN` / `用户空间`; no redundant subtitle).
     - `Local proxy` (`PROXY_LISTEN`): loopback `host:port` row (`Off` or monospace address, e.g. `127.0.0.1:1099`; opens loopback edit dialog).
   - **MagicDNS section (`MagicDNS`):**
     - `MagicDNS` (`Accept DNS`) master switch (`tailscale set --accept-dns=true|false`, live, no daemon restart, no redundant subtitle).
     - `MagicDNS mode` (`DNS_MODE`): dropdown (`Kernel` / `Userspace`; ZH: `内核` / `用户空间`):
       - **Disabled / greyed out** when `MagicDNS` is OFF (preserves saved value).
       - **Locked to `Userspace`** (disabled with a single short reason line `Requires TUN mode` / `需要 TUN 模式`) when `MagicDNS` is ON and `draftTunMode == "userspace"`.
     - `MagicDNS forwarder` (`DNS_LISTEN`): loopback `host:port` row (`Off` or monospace address, e.g. `127.0.0.1:1054`):
       - **Enabled only** when `MagicDNS` is ON and effective `MagicDNS mode` is `Userspace`.
       - **Disabled / greyed out** when `MagicDNS` is OFF or effective `MagicDNS mode` is `Kernel` (preserves saved value).
   - **Draft-save-confirm-restart flow:**
     - Owns the top-bar `Save` action, compact `Unsaved changes` warning banner, and 3-choice Back confirmation dialog (`Save & restart` / `Discard` / `Keep editing`) exclusively for restart-requiring keys (`TUN_MODE`, `PROXY_LISTEN`, `DNS_MODE`, `DNS_LISTEN`).
4. **`Access & Security` (`ui/screen/networkaccess/` — renamed label & focused scope):**
   - Screen title & Settings entry renamed to **`Access & Security` (`访问与安全`)**.
   - Removes duplicated `Accept DNS` and moved `Custom control server`; retains one clean section (`Inbound Access` / `入站访问`) with `Tailscale SSH` and `Shields up` toggles.
5. **`Daemon & Status` (`ui/screen/runtime/` — renamed screen, diagnostics & operational control only):**
   - Keeps Daemon Status Hero + top-bar `More` menu (`Restart daemon`, `Re-check environment`, `Install/Update module`), `Session & Standby`, `Device Capabilities`, and `Environment Readiness`.
   - Removes all configuration sections (`Module Behavior`, `Local Proxy & MagicDNS`) and draft-save state/dialogs completely so the screen is purely operational status & diagnostics.

### 2b. Exact Component Mapping & Implementation Guardrails (Mandatory for Workers)

Workers implementing UI changes MUST follow this exact component contract (`ToolkitIsolationTest` enforces zero cross-toolkit imports):

| UI Slot | `UiMode.Miuix` | `UiMode.Material` | Mandatory Guardrails |
| --- | --- | --- | --- |
| **Shared Setting Model (`SettingEntry.kt`)** | Extend `SettingEntry.Link(enabled: Boolean = true)`, `SettingEntry.Toggle(summary: UiText? = null)`, `SettingEntry.Choice(summary: UiText? = null, enabled: Boolean = true)` | Same shared `SettingEntry` | Keep `SettingEntry.kt` toolkit-free. |
| **Grouped Sections (`MiuixSettingsGroup` / `ExpressiveSettingsGroup`)** | `SmallTitle` + `MiuixSettingGroup`: `MiuixToggle` -> `SwitchPreference(summary, enabled)`, `MiuixChoice` -> `GlassDropdownPreference`/`WindowDropdownPreference(summary, enabled)`, `MiuixLink` -> `ArrowPreference(title, summary, enabled, onClick)` | `Text(labelLarge)` + `SegmentedList`: `ExpressiveRow` with `Modifier.alpha(0.45f)` when `!enabled`, `onClick = null` when disabled, `ExpressiveSwitch(..., enabled)`, `ExpressiveMenu(..., enabled)` | Disabled rows MUST appear visibly greyed out and ignore clicks in BOTH Miuix and Material 3. Never wipe saved `DNS_MODE`/`DNS_LISTEN` when MagicDNS is toggled OFF. **Do NOT add verbose explanatory subtitles to standard rows.** |
| **`CoreSettingsScreen` (`ui/screen/coresettings/`)** | `MiuixPageScaffold` + `BackHandler` + top-bar `Save` `MiuixPageIconButton` when dirty + `SemanticBanner(StatusTone.WARNING)` + `MiuixSettingsGroup` for Startup / Tailnet / MagicDNS + `MiuixDialog` for loopback edit & save/unsaved confirmation | `ExpressiveScaffold` + `BackHandler` + top-bar `FilledTonalIconButton(Icons.Rounded.Check)` when dirty + `SemanticBanner(StatusTone.WARNING)` + `ExpressiveSettingsGroup` + `AlertDialog` | Load preferences on entry when `runtime.preferences == null && runtime.module?.socketReady == true`. Toggling `MagicDNS` calls `actions.setAcceptDns` live (zero restart banner). Only `TUN_MODE`, `PROXY_LISTEN`, `DNS_MODE`, `DNS_LISTEN` enter `pendingChanges`. |
| **`AccountsScreen` (`ui/screen/accounts/`)** | Keep account list + add `MiuixSettingsGroup` (`Control Server` -> `Custom control server`) + `EditTextDialog` | Keep account list + add `ExpressiveSettingsGroup` (`Control Server` -> `Custom control server`) + `EditTextDialog` | Wire `login(controlUrl)` into `AccountsActions`; load preferences if needed when entering `AccountsScreen` so current `controlUrl` displays accurately. |
| **`NetworkAccessScreen` (renamed `Access & Security`)** | Keep `MiuixPageScaffold` + `MiuixSettingsGroup` | Keep `ExpressiveScaffold` + `ExpressiveSettingsGroup` | Title `Access & Security` (`访问与安全`), single section (`Tailscale SSH`, `Shields up`), remove `Accept DNS` and `Custom control server` edit dialog from this screen. |
| **`RuntimeScreen` (renamed `Daemon & Status`)** | Keep `MiuixPageScaffold`, `SemanticHero`, `Session & Standby`, `Device Capabilities`, `Environment Readiness`, `RuntimeInstallDialog` | Keep `ExpressiveScaffold`, `SemanticHero`, `Session & Standby`, `Device Capabilities`, `Environment Readiness`, `RuntimeInstallDialog` | Remove `behavior`, `proxies`, `RuntimeDraft`, `RuntimeDialog`, and `BackHandler` from `RuntimeScreen` completely. |
| **Navigation & `Settings`** | 5 groups (`Personalization`, `Connection & Core`, `Traffic & Routing`, `Service & Diagnostics`, `About`); add `Route.CoreSettings` (`SettingsPage.CoreSettings`) across `SettingsUiState.kt`, `SettingsMiuix.kt`, `SettingsMaterial.kt`, `TaildroidApp.kt`, `MiuixShell.kt`, `MaterialShell.kt` | Same | Keep zero middle dots (`·`) anywhere in `app/src/main/`. Update icon choices to match `Core Settings` and `Access & Security` in both Miuix and Material 3. |

### 3. Documentation Sync

- Add a concise guide in `docs/guides/` covering coexistence with TPROXY proxy cores (`mihomo` / `boxproxy`) for `Kernel TUN + MagicDNS Off/Userspace` and `Userspace + SOCKS5`.
- Update `docs/design/ui-screens.md` and `docs/README.md` upon completion.

## Alternatives

1. **Keep `Network & Access` alongside `Core Settings` inside one flat `Tailscale` group:** Causes semantic overlap ("Network" vs "Core Settings") after `Accept DNS` moves out of `Network & Access`. Rejected after UI/UX IA review.
2. **Merge `SSH` and `Shields up` into `Core Settings`:** Mixes live inbound firewall toggles with restart-staged data-plane configuration on a single crowded screen. Rejected.
3. **Keep `DNS_MODE` tied to `TUN_MODE`:** Forces TPROXY users to choose between losing `Kernel TUN` performance or disabling MagicDNS completely. Rejected.

## Acceptance criteria

- `TUN_MODE=kernel`, `Accept DNS=true`, `DNS_MODE=userspace`, `DNS_LISTEN=127.0.0.1:1054`:
  - `tailscale0` and table-52 `pref 12500 lookup 52 suppress_prefixlength 0` routes are active.
  - `iptables -t nat -S OUTPUT` has **zero** `ts-android-dns` rules/chains (and cleans up any pre-existing `ts-android-dns` chain).
  - UDP and TCP DNS queries to `127.0.0.1:1054` resolve MagicDNS hostnames to live Tailscale IPs.
- `TUN_MODE=kernel`, `Accept DNS=true`, `DNS_MODE=kernel`:
  - `ts-android-dns` is installed normally and no loopback `DNS_LISTEN` socket is bound.
- `Settings` renders 5 clear groups: `Personalization`, `Connection & Core` (`Accounts`, `Core Settings`, `Access & Security`), `Traffic & Routing` (`Exit Node`, `Split Tunneling`, `Subnet Routes`), `Service & Diagnostics` (`Daemon & Status`, `Netcheck`, `Logs`), and `About`.
- `Accounts` hosts `Custom control server` (Headscale); `Access & Security` contains only `Tailscale SSH` and `Shields up`; `Daemon & Status` contains only operational status, capabilities, and environment checks.
- On `Core Settings`, turning `MagicDNS` OFF greys out both `MagicDNS mode` and `MagicDNS forwarder` while preserving saved values; turning `MagicDNS` ON with `TUN_MODE=userspace` locks `MagicDNS mode` to `Userspace`; `MagicDNS forwarder` is editable only when `MagicDNS` is ON and effective `MagicDNS mode` is `Userspace`.
- Full `just verify release` passes (Rust, Python, Go, Gradle JVM tests including `ToolkitIsolationTest` and `TaildroidContrastTest`, R8 release APK) and live E2E verification passes on `emulator-5580`.

## Risks

- Reorganizing `Settings` groups, adding `CoreSettingsScreen`, and moving `Custom control server` to `AccountsScreen` touch routes and actions in both `MiuixShell` and `MaterialShell`. Mitigation: verify navigation serialization, `ToolkitIsolationTest`, and updated JVM unit tests plus live tap-through on `emulator-5580`.

## Checklist

- [x] **Design Gate (`55-ui-ux-design.md`):** Sign off on revised standalone interactive HTML prototype (`ui-prototype.html`) covering `Settings` (5-group IA), `Accounts` (with `Custom control server`), `Core Settings`, `Access & Security`, and `Daemon & Status`.
- [x] **Wave 1 (Parallel, disjoint worktrees):**
  - [x] Slice A (`tailscaled/`): Honor `TAILDROID_DNS_MODE=userspace` in `04-android-dns-and-netstack.patch` (`androidManager.SetDNS`) + Go unit test.
  - [x] Slice B (`ctl/`): Add `DNS_MODE=kernel|userspace` config key, `TAILDROID_DNS_MODE` / conditional `TAILDROID_DNS_LISTEN` wiring in `daemon.rs`, and Rust unit tests.
  - [x] Slice C (`app/`): Implement 5-group `Settings` IA, `CoreSettingsScreen` (Miuix + Material 3), move `Custom control server` to `AccountsScreen`, focus `NetworkAccessScreen` into `Access & Security`, slim `RuntimeScreen` into `Daemon & Status`, update EN/ZH strings and JVM tests.
- [x] **Wave 2 (Aggregate Review, Release Build, Live E2E & Docs):**
  - [x] Two-pass aggregate code review (`50-delegation.md`).
  - [x] `just verify release` + live on-device E2E verification on `emulator-5580` (`TUN_MODE=kernel` + `DNS_MODE=userspace` + `DNS_LISTEN=127.0.0.1:1054` zero `ts-android-dns` + live UDP/TCP MagicDNS + UI navigation & greyed-out states).
  - [x] Add `docs/guides/` TPROXY coexistence guide, sync `docs/design/ui-screens.md` & `docs/README.md`, move proposal to `docs/proposals/implemented/` with `## Result`.

## Result

Implemented on local `main` (`b9f04da..fb83527`) alongside login timeout recovery, scoped Overview/Accounts loading spinners, adaptive foreground auto-refresh, and the `supervise` boot `logcat` stderr silence fix:

- **Commits:**
  - `d6d6f04` / `f3c059e` / `8965f53` / `fb83527`: `ctl/` `DNS_MODE` config key, `TAILDROID_DNS_MODE` + conditional `TAILDROID_DNS_LISTEN` gating, legacy default test, `supervise` `logcat` stderr fix, and parallel `control_lock` test stabilization.
  - `bf4633a`: `tailscaled/patches/04-android-dns-and-netstack.patch` skipping Android OS `ts-android-dns` NAT hijack when `TAILDROID_DNS_MODE=userspace` (while retaining stale-chain cleanup), 7 Android Go unit tests (`TestShouldSkipAndroidOSDNS`), and upstream Android test build-tag alignment.
  - `830fc5f` / `1aa48c2` / `eeb9a03`: Companion app 5-group `Settings` IA, `CoreSettingsScreen` (Miuix + Material 3, minimalist copy, disabled/greyed-out states, draft-save + restart-retry banner), `Custom control server` moved to `AccountsScreen`, `Access & Security` & `Daemon & Status` focus split, login timeout recovery + preserved non-default prefs on `--force-reauth`, scoped Hero/Accounts spinners, and adaptive foreground polling.
  - `aa5f448`: `scripts/test_build_scripts.py` updated for `DNS_MODE` default.
- **Verification:**
  - `just verify release`: passed (`35/35` Rust tests, `75/76` Python tests with 1 Linux-inotify skip on macOS, Android ARM64 `tailscaled` & `taildroid-ctl` cross-builds, `ktlintCheck`, `126/126` JVM tests including `ToolkitIsolationTest` and `TaildroidContrastTest`, R8 release build producing signed `dist/TailDroid-0.1.0.apk`, `15,357,731` bytes).
  - On-device Android 17 ARM64 verification on `emulator-5580` (`versionCode=63`):
    - `TestShouldSkipAndroidOSDNS` (`7/7` pass natively on device).
    - `service.log` boot check: `0` occurrences of `logcat: Unexpected EOF!`.
    - Live `TUN_MODE=kernel` + `DNS_MODE=userspace` + `DNS_LISTEN=127.0.0.1:1054`: `tailscale0` + `pref 12500 lookup 52 suppress_prefixlength 0` active, `0` `ts-android-dns` rules, UDP & TCP queries to `127.0.0.1:1054` resolved `xiaomi-m610bb.tailcdca3.ts.net -> [100.120.140.98]`.
    - Live transition `userspace` -> `kernel` -> `userspace`: `kernel` installed `ts-android-dns` (`1` rule) with `0` sockets on `1054`; switching back to `userspace` deleted stale `ts-android-dns` chain (`0` rules) and restored live UDP & TCP resolution on `127.0.0.1:1054`.
    - Live Companion app UI walk-through across `Settings`, `Core Settings`, `Accounts`, `Access & Security`, and `Daemon & Status` confirmed 5 groups, two-line `Core Settings` summary (`Tailnet: TUN\nMagicDNS: Userspace` -> `Off`), zero middle dots (`·`), and zero `AndroidRuntime` crashes.
- **Follow-up items (tracked outside this proposal):**
  - Interactive live streaming Ping modal with latency chart and gently cached peer-list latency.
  - Cancellable pending OAuth login (`×` action on Overview card and Accounts pending-login row with confirmation dialog).

