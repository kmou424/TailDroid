# Proposal: Split Tunneling Redesign, Multi-User/Dual-App Support, Typography Polish & Tailnet CIDR De-Hardcoding

- **Status:** Implemented (`efba5ee`..`37675f9`)
- **Date:** 2026-12-01
- **Interactive Prototype:** [`ui-prototype.html`](ui-prototype.html)
- **Governing Design System:** [`docs/standards/ui-design-system.md`](../../../standards/ui-design-system.md) & [`docs/design/ui-screens.md`](../../../design/ui-screens.md)

## 1. Motivation & Scope

Physical-device feedback on HyperOS (running Dual Apps + custom Tailnet IP pool + `mihomo` dual-proxy) identified four areas requiring a structured redesign and hardening pass:

1. **Split Tunneling UI Redesign (`SplitTunnelScreen`):** Replace the rough segmented-tab + Switch + middle-dot layout with native dropdown preference mode selection, native `Checkbox` app rows, separate package name and UID lines, top-right overflow menu `Checkbox` for "Show system apps", native `SearchBar`, and Pull-to-Refresh.
2. **Multi-User & Dual Apps Support (`ctl` + Companion App):** Support HyperOS Dual Apps (User 999, `UID = 999 * 100_000 + appId`) and Android Work Profiles (User 10+) end-to-end across root package/UID enumeration, UI presentation, backward-compatible config persistence, and kernel `ip [-6] rule uidrange` generation.
3. **App-Wide Middle-Dot (`·`) Typography Cleanup:** Replace all 9 inline middle-dot separators across `app/src/main/` with structured multi-line hierarchy, compact badges, natural punctuation, or clean whitespace separation.
4. **Remove Hardcoded Tailnet CIDRs & Remove Unnecessary `mihomo` Config Generator:**
   - Replace hardcoded `100.64.0.0/10` / `fd7a:115c:a1e0::/48` in `03-android-routing-and-iptables.patch` (`androidIPRules` `pref 12500`) with `lookup 52 suppress_prefixlength 0` so arbitrary custom Tailnet IPv4/IPv6 pools route natively in `Kernel TUN` mode.
   - Remove the hardcoded `(100.x)` / `user 0` wording in `split_tunnel_scope`.
   - Remove the unnecessary `Copy mihomo Config` action and `mihomoConfigSnippet` YAML generator from `RuntimeScreen` (`Local Proxy & MagicDNS` stays generic and focused on `PROXY_LISTEN` and `DNS_LISTEN`).

---

## 2. Exact Component Mapping & Implementation Guardrails (Mandatory for Workers)

Workers implementing UI code MUST follow this exact component contract and MUST NOT substitute generic widgets or cross toolkit boundaries (`ToolkitIsolationTest` enforces strict Miuix vs. Material 3 isolation).

### 2.1 Split Tunneling Screen (`ui/screen/splittunnel/`)

| UI Slot | `UiMode.Miuix` (`SplitTunnelMiuix.kt`) | `UiMode.Material` (`SplitTunnelMaterial.kt`) | Mandatory Guardrails & Anti-Patterns |
| --- | --- | --- | --- |
| **Page Scaffold & Pull-to-Refresh** | `MiuixPageScaffold(title, back, refreshing = state.refreshing, refresh = actions.refresh, actions = { ... }, itemSpacing = 0.dp)` | `ExpressiveScaffold(title, back, refreshing = state.refreshing, refresh = actions.refresh, actions = { ... }, itemSpacing = 0.dp)` | Always wire `refreshing` and `refresh` to re-scan installed apps across all Android users. Never wrap a second nested `PullToRefresh` inside the scaffold. |
| **Top-Right Overflow Menu (`Show system apps`)** | `Box` + `MiuixPageIconButton(MiuixTaildroidIcons.More, ...)` + `WindowListPopup(show, alignment = PopupPositionProvider.Align.End, enableWindowDim = false)` containing `ListPopupColumn` with a single full-row `Modifier.toggleable(state.showSystem, role = Role.Checkbox)` item rendering label + subtitle + `top.yukonga.miuix.kmp.basic.Checkbox(state = ToggleableState(state.showSystem), onClick = null)` | `Box` + `MaterialPageIconButton(Icons.Rounded.MoreVert, ...)` + `DropdownMenu` containing `DropdownMenuItem(text = { ... }, trailingIcon = { androidx.compose.material3.Checkbox(checked = state.showSystem, onCheckedChange = null) }, onClick = { actions.showSystem(!state.showSystem) })` | **DO NOT** place "Show system apps" inline above the app list. **DO NOT** use `Switch` or `FilterChip` for this toggle; it MUST be a `Checkbox` inside the top-right overflow menu. Keep the menu open or cleanly toggleable with `Role.Checkbox` semantics; ensure the `WindowListPopup` stays outside `layerBackdrop` (handled automatically by `MiuixPageScaffold` top bar). |
| **Scope / Warning Notice Banner** | `SplitTunnelNotice(state)` using `StatusTone.WARNING` when unsupported, module-upgrade-required, module-unavailable, or `TUN_MODE=userspace`; otherwise `StatusTone.INFO` | Same shared `SplitTunnelNotice(state)` with Material `bodySmall` typography | **DO NOT** hardcode `100.64.0.0/10`, `100.x`, or `user 0` in notice copy. When `TUN_MODE == "userspace"` and split tunneling is supported, show a clear warning notice that kernel UID split rules apply only in Kernel TUN mode. |
| **Mode Selector (Dropdown Preference)** | Inside `MiuixSettingGroup { ... }`, use `GlassDropdownPreference` (when `supportsMiuixGlass()`) / `WindowDropdownPreference` (fallback) via an extended `MiuixChoice` supporting `summary: String?` and `enabled: Boolean`. Title: `split_tunnel_mode`, Summary: active mode description, Items: `Off`, `Exclude`, `Include only`. | Single-item `ExpressiveRow(0, 1, onClick = { expanded = true }, supporting = { Text(modeDesc) }, trailing = { Row { Text(modeLabel); Icon(Icons.Rounded.UnfoldMore, null) } })` + anchored `DropdownMenu` marking active option with `Icons.Filled.Check` (respecting `state.enabled`). | **DO NOT** use `TabRowWithContour` or `ExpressiveSegments` / `ToggleButton`. Mode MUST be a dropdown preference. When `state.mode == SplitTunnelMode.Off`, **DO NOT** render the search bar, selection counter, or app list — render only a calm off-state card (or keep the screen minimal with notice + mode dropdown + off-state guidance card). |
| **Search Bar (only when `showPicker`)** | `top.yukonga.miuix.kmp.basic.SearchBar` + `top.yukonga.miuix.kmp.basic.InputField` (identical pattern to `PeersMiuix.kt:50-63`, using `query: String` + `onQueryChange` state and trailing clear icon when non-empty) | `androidx.compose.material3.SearchBar` + `SearchBarDefaults.InputField` (identical pattern to `PeersMaterial.kt:65-81`, full pill filled container, zero outline border, trailing clear `IconButton` when non-empty) | **DO NOT** use raw `TextField` or `OutlinedTextField`. Match `PeersMiuix` / `PeersMaterial` SearchBar geometry exactly. Search MUST match app label, package name, numeric UID string, and profile tag (`Dual App` / `Work` / `应用分身` / `工作资料`). |
| **Selection Counter Row (only when `showPicker`)** | Compact horizontal `Row`: left shows `split_tunnel_selected` count (+ subtle `System included` pill only when `showSystem == true`); right shows visible item count with `TaildroidDesignTokens.Numerals` | Same structure using `MaterialTheme.typography.labelMedium` + `onSurfaceVariant` | Keep single-line compact; no toggles or switches in this row. |
| **App List Container & Dividers** | Single rounded group visually: `itemsIndexed(state.visibleApps, key = { _, app -> app.storageKey })` inside `MiuixSettingGroup` clipped with `18.dp` top corners on index 0 and `18.dp` bottom corners on last index, `HorizontalDivider(Modifier.padding(start = 62.dp, end = 14.dp))` for `index > 0` | `segmentedList(apps.size, key = { apps[it].storageKey })` + `ExpressiveRow(index, apps.size, ...)` (`20.dp` outer, `4.dp` inner, `2.dp` `SegmentedGap`, zero hairlines) | **CRITICAL:** Lazy list `key` MUST be `app.storageKey` (`"com.tencent.mm"` for user 0, `"999:com.tencent.mm"` for user 999), NEVER bare `app.packageName`, otherwise Dual App clones crash Compose `LazyColumn` with duplicate keys! |
| **App Row Layout (3 Lines + Checkbox)** | Full-row `Modifier.toggleable(checked, enabled = state.enabled, role = Role.Checkbox, onValueChange = { actions.setPackage(app.storageKey, it) })`:<br>• **Leading:** `38.dp` `InstalledAppIcon` with tiny `16.dp` corner sub-badge for user 999 (amber `2`) or work user >= 10 (blue `W`)<br>• **Center `Column(Modifier.weight(1f))`:**<br>  - **Line 1 `Row(verticalAlignment = CenterVertically, spacedBy(6.dp))`:** `Text(app.label, maxLines = 1, overflow = Ellipsis, modifier = Modifier.weight(1f, fill = false))` + compact `nowrap` (`maxLines = 1, softWrap = false`) semantic pill ONLY when `app.userId != 0` (`Dual App` / `Work`) or `app.isSystem` (`System`)<br>  - **Line 2:** `Text(app.packageName, maxLines = 1, overflow = Ellipsis, fontFamily = FontFamily.Monospace)`<br>  - **Line 3:** `Text("UID ${app.uid}", maxLines = 1, style = TaildroidDesignTokens.Numerals)`<br>• **Trailing:** `top.yukonga.miuix.kmp.basic.Checkbox(state = ToggleableState(checked), onClick = null, enabled = state.enabled)` | Same 3-line structure inside `ExpressiveRow` (`leading`, `content` = Line 1 Row, `supporting` = `Column` of Line 2 package + Line 3 UID, `trailing` = `androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null, enabled = state.enabled)`), with `Modifier.toggleable(..., role = Role.Checkbox)` | **DO NOT** use `Switch` or `ExpressiveSwitch`. **DO NOT** concatenate package name and UID with `·` or put them on the same line. **DO NOT** let profile/system pills wrap to two lines; give `app.label` `Modifier.weight(1f, fill = false)` so long app names ellipsize while the badge stays intact. |

---

### 2.2 All 9 Middle-Dot (`·`) Typography Replacements

Every occurrence of `·` across `app/src/main/` MUST be replaced as specified below (verified via `rg "[·・•‧]" app/src/main/` returning zero matches after implementation, excluding vertical list bullets `•` in `RuntimeScreen.kt:91`):

| # | Location | Current (with `·`) | Replacement (ZH / EN) & Layout Note |
| --- | --- | --- | --- |
| 1 | `SplitTunnelMiuix.kt` / `SplitTunnelMaterial.kt` (`split_tunnel_package_uid`) | `%1$s · UID %2$d` | Delete `split_tunnel_package_uid`; render `app.packageName` on Line 2 and `stringResource(R.string.split_tunnel_uid_value, app.uid)` (`UID %1$d`) on Line 3. |
| 2 | `SettingsUiState.kt:62` (Appearance summary) | Reused `daemon_summary` (`Miuix · 跟随系统`) | Dedicated `appearance_summary`: ZH `%1$s，%2$s` / EN `%1$s, %2$s`. |
| 3 | `OverviewScreen.kt:32` & `SettingsUiState.kt` (`daemon_summary`) | `%1$s · %2$s` (`tailscaled v1.104.7 · 运行中`) | ZH `%1$s（%2$s）` / EN `%1$s (%2$s)`. |
| 4 | `SettingsUiState.kt:71` (`subnet_summary`) | `接受：%1$s · 发布：%2$s` / `Accept: %1$s · Advertise: %2$s` | ZH `接受：%1$s，发布：%2$s` / EN `Accept: %1$s, Advertise: %2$s`. |
| 5 | `PeersMiuix.kt:95` | `listOfNotNull(target, exitNode, subnets).joinToString(" · ")` | Replace `ArrowPreference` flat string summary with structured row content (matching `PeersMaterial.kt`): monospace `peer.target` on Line 2 + compact `FlowRow` of tinted single-line pills for `Exit node` / `Subnets` when present. Also give `PeersMaterial.kt` matching tinted pill styling. |
| 6 | `RuntimeScreen.kt:130` (`daemonSubtitle()`) | `listOfNotNull(version, pid, socketLabel).joinToString(" · ")` | Two structured lines inside the Runtime Hero subtitle: Line 1 (mono `tnum`): `v1.104.7 (PID 17670)` (or whichever parts exist); Line 2: `Unix socket ready` / `Unix 套接字就绪`. |
| 7 | `RuntimeScreen.kt:108` (`capabilityRows`) | `"ip rule uidrange · pref 18000"` | `"ip rule uidrange (pref 18000)"`. |
| 8 | `RuntimeScreen.kt:121` (`capability_slots`) | `Wi-Fi %1$d 槽 · 蜂窝 %2$d 槽` / `Wi-Fi %1$d · Cellular %2$d` | ZH `Wi-Fi %1$d 槽，蜂窝 %2$d 槽` / EN `Wi-Fi %1$d, Cellular %2$d`. |
| 9 | `RuntimeScreen.kt:138` & `PeerDetailScreen.kt:27` (`traffic_summary`) + `TaildropScreen.kt:50` (`file_size_date`) | `接收 %1$s · 发送 %2$s` / `RX %1$s · TX %2$s` and `%1$s · %2$s` | `traffic_summary`: `↓ %1$s  ↑ %2$s` (compact tabular-numeral directional pair, universal across EN/ZH). `file_size_date`: replace dot string with structured two-part `Row(horizontalArrangement = spacedBy(10.dp))` displaying formatted file size + softer-contrast timestamp (or space-separated metadata if inside a single-string preference). |

---

## 3. Multi-User & Dual Apps Backend Specification

### 3.1 Root Enumeration in Companion App (`TaildroidViewModel.kt` / `RootAccess.kt`)

- Primary user (`user 0`) app labels, system flags, and icons load via `PackageManager` (`getInstalledApplications(0)`).
- When root is available, enumerate all Android users via `pm list users` (parsing `UserInfo{<id>:<name>:<flags>}`) and for each user ID run `pm list packages --user <id> -U` (parsing `package:<pkg> uid:<uid>`).
- Map each `(userId, packageName, uid)` to `InstalledApp(packageName, label, uid, userId, profileKind, isSystem)`:
  - `profileKind`: `Primary` (`userId == 0`), `DualApp` (`userId == 999` or name matches MIUI/HyperOS dual/clone markers), `Work` (other non-zero user IDs).
  - Resolve `label`, `isSystem`, and `icon` from user 0's `PackageManager` metadata for the same `packageName` (falling back to `packageName` if installed exclusively in a secondary user).
  - `storageKey = if (userId == 0) packageName else "$userId:$packageName"`.
- If root is unavailable, degrade gracefully to `PackageManager` user 0 list (preserving current non-root behavior).

### 3.2 `APP_SPLIT_PACKAGES` Format & `ctl/src/split_tunnel.rs`

- **Backward-compatible entry syntax:** Each comma-separated token in `APP_SPLIT_PACKAGES` accepts either:
  - `<packageName>` (shorthand for user 0, e.g. `com.tencent.mm`), or
  - `<userId>:<packageName>` (explicit non-zero user, e.g. `999:com.tencent.mm`, `10:com.Slack`).
  - Canonical normalization strips `0:` prefix (`0:com.tencent.mm` → `com.tencent.mm`).
- **UID resolution in `ctl/src/split_tunnel.rs`:**
  - Read base `appId`s from `/data/system/packages.list` (fast, zero-binder fallback for user 0) AND compute exact multi-user UID as `user_id * 100_000 + app_id` when `user_id > 0` (also validating via `pm list packages --user <id> -U` when available so packages installed only in secondary users are resolved accurately!).
  - Remove the `MAX_USER0_UID = 99_999` ceiling from `resolve_uids`, `bypass_uid_ranges`, and `SplitState::decode`!
  - In `exclude` mode: coalesce exact resolved UIDs across all users into minimal `(start, end)` bypass ranges (`ip [-6] rule add pref <slot> uidrange <start>-<end> goto <anchor>`).
  - In `include` mode: build complement bypass ranges covering every active user's UID space `[user_id * 100_000, user_id * 100_000 + 99_999]` (for user 0 plus every active/selected user ID discovered from `pm list users` or selected entries) minus the included UIDs, so unselected Dual Apps / Work Profile apps also bypass the Exit Node cleanly!

---

## 4. Tailnet CIDR De-Hardcoding & Runtime Cleanup

1. **`tailscaled/patches/03-android-routing-and-iptables.patch` (`androidIPRules`):**
   - Replace hardcoded `prefix := "100.64.0.0/10"` / `"fd7a:115c:a1e0::/48"` at `androidTailnetPriority` (`12500`) with a prefix-length-suppressed lookup rule into `tailscaleRouteTable` (table 52):
     - `tailnet.Family = family.netlinkInt()`
     - `tailnet.Priority = androidTailnetPriority` (`12500`)
     - `tailnet.Table = tailscaleRouteTable.Num` (`52`)
     - `tailnet.SuppressPrefixlen = 0` (matches all non-default Tailnet peer, custom IP pool, MagicDNS, and accepted subnet routes installed in table 52, while skipping `/0` Exit Node default routes so Split Tunneling `18000` and Exit Node `18500` remain unaffected)
     - `tailnet.Mark = tsconst.LinuxBypassMarkNum & tsconst.LinuxFwmarkMaskNum`, `tailnet.Mask = tsconst.LinuxFwmarkMaskNum`, `tailnet.Invert = true` (prevents `tailscaled`'s own marked sockets from looping).
   - Update unit tests in `03-android-routing-and-iptables.patch` to verify `SuppressPrefixlen == 0`, `Dst == nil`, and `Invert == true` for both IPv4 and IPv6.
2. **Remove `Copy mihomo Config` Generator:**
   - Remove `mihomoConfigSnippet()`, `copyMihomoConfig` action/callback, and the `Copy mihomo Config` row from `RuntimeScreen.kt`, `RuntimeMiuix.kt`, `RuntimeMaterial.kt`, `TaildroidApp.kt`, `strings.xml`, `values-zh/strings.xml`, and `RuntimeUiStateTest.kt`.
   - Keep `Local Proxy & MagicDNS` clean with `Mixed Proxy (SOCKS5 / HTTP)` (`PROXY_LISTEN`) and `MagicDNS Forwarder` (`DNS_LISTEN`).
3. **Update `split_tunnel_scope` Strings:**
   - Remove `(100.x)` and `primary user (user 0)` limitations from both `values/strings.xml` and `values-zh/strings.xml`.

---

## 5. Verification Plan

1. Rust unit tests (`cargo test` + `cargo clippy --all-targets -- -D warnings`): multi-user `APP_SPLIT_PACKAGES` validation, `userId:packageName` UID resolution (`user 0`, `user 999`, `user 10`), `exclude` and `include` multi-user UID ranges, `SplitState` encode/decode with high UIDs (`99_910_248`).
2. Go unit tests (`go test -race ./wgengine/router/osrouter ./feature/taildroid`): verify `androidIPRules` uses `SuppressPrefixlen == 0` with zero hardcoded `100.64.0.0/10` / `fd7a:115c:a1e0::/48`.
3. Gradle checks (`ktlintCheck`, `testDebugUnitTest`, `ToolkitIsolationTest`, `TaildroidContrastTest`, `just verify release`) + `rg "[·・•‧]" app/src/main/` returning zero matches.
4. Live on-device verification on `emulator-5580`: verify `ip -4 rule list` / `ip -6 rule list` shows `pref 12500 ... lookup 52 suppress_prefixlength 0`, verify `SplitTunnelScreen` renders Mode dropdown, Off hides list, top-right `⋮` menu has `Show system apps` `Checkbox`, 3-line app rows with `Checkbox`, Pull-to-Refresh, and zero `Copy mihomo Config` row on `RuntimeScreen`.

## Result

Implemented in commits `efba5ee`..`37675f9` (backfilled closure section during `wow-docsify` migration): shipped the redesigned `SplitTunnelScreen`, multi-user/Dual App UID resolution in `ctl/src/split_tunnel.rs`, middle-dot (`·`) typography cleanup across `app/src/main/`, `lookup 52 suppress_prefixlength 0` Tailnet CIDR de-hardcoding in `03-android-routing-and-iptables.patch`, and removal of the `Copy mihomo Config` helper.
