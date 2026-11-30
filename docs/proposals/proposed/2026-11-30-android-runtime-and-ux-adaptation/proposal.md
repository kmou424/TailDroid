# Proposal: Android Runtime Integration, Live Control, and Companion UX Adaptation

Accepted: 2026-11-30

## Problem

Core v1 established a source-built `tailscaled` port, a static Rust `taildroid-ctl` binary with event-driven `inotify_init1` supervision, `DirectFileMode` Taildrop, and a dual-theme Companion app. Everyday use on rooted Android 15–17 phones now exposes six concrete Android-specific gaps:

1. **Daemon restarts on runtime toggles:** Changing `TAILDROP_AUTO_RECEIVE` or `TAILDROP_DIR` restarts `tailscaled`, dropping active WireGuard sessions and DERP connections. Upcoming hardware-gated features (Split Tunneling, Wake Enhancer) need graceful live synchronization rather than restart-driven reconfiguration.
2. **No structured capability probing:** Hardware- and kernel-dependent Android features (kernel TUN, `CONFIG_WIREGUARD`, `ip rule uidrange`, `DirectFileMode` hot-reload, global IPv6, hardware `SocketKeepalive` offload) lack a unified probe contract reporting both device support and active runtime state.
3. **Static Root-manager status and silent DirectFileMode arrivals:** `module.prop` `description=` only updates on `taildroid-ctl start`/`stop` (`[Running]` / `[Stopped]`), never reflecting real Tailscale `BackendState` or Tailscale IP. Files written directly to `/sdcard/Download/Taildrop` by `DirectFileMode` do not automatically trigger Android MediaStore indexing or user notifications until the Companion app is manually opened.
4. **Mobile network handoff fragility and missing per-app Exit Node routing:** Switching between Wi-Fi and 5G cellular can leave `tailscaled` querying stale upstream nameservers or stale routing rules until restarted. Root global routing also sends every installed app through an active Exit Node, with no per-app split tunneling to keep local banking, gaming, or domestic apps on the physical network while preserving Tailnet (`100.64.0.0/10`, `fd7a:115c:a1e0::/48`, MagicDNS) reachability.
5. **Quick Settings tile long-press fallback:** `MainActivity` does not declare `android.service.quicksettings.action.QS_TILE_PREFERENCES`, so long-pressing the `TailscaleTileService` tile falls back to Android's system App Info page instead of opening TailDroid.
6. **Companion navigation and screen duplication:** The bottom `Service & Network` section (`Netcheck` and `Daemon & Runtime`) on `Overview` duplicates `Settings -> Service & Diagnostics`, and pressing Back on non-`Overview` top-level tabs (`Peers`, `Taildrop`, `Settings`) exits the app immediately rather than returning to `Overview` first.

This proposal addresses deterministic Android runtime and UX adaptations first. Deep-sleep hardware verification (`s2idle`, kernel WireGuard IPv6 wake, and `SocketKeepalive` offload) and the full **Wake Enhancer** subsystem remain in a dedicated follow-up proposal once unplugged on-device measurements are recorded under `docs/research/wake-on-connect-sleep/`, building directly on the capability-probe and live LocalAPI control seams introduced here.

## Proposal

Introduce a modular, non-intrusive Android runtime extension inside `tailscaled`, extend `taildroid-ctl` with live LocalAPI synchronization, capability probing, and Exit-Node-scoped per-app split tunneling, and refine the Companion app's navigation, Quick Settings integration, Taildrop arrival notifications, and dual-theme UI:

1. **Non-intrusive `feature/taildroid` `tailscaled` extension and network resilience (`01-tailscaled-android-extension.md`):**
   - Register a self-contained `ipnext.Extension` (`feature/taildroid`) with minimal upstream touchpoints (one blank import in `cmd/tailscaled/tailscaled.go` and small callback/reload hooks in `feature/taildrop`).
   - Expose a root-only LocalAPI endpoint (`/localapi/v0/taildroid/...` over `/data/adb/taildroid/run/tailscaled.sock`) to hot-update `DirectFileMode` (`SetDirectFileRoot` + atomic manager rebuild) and query live extension status without restarting `tailscaled`.
   - Subscribe to `BackendStateChange` and `OnSelfChange` hooks to atomically update `module.prop` `description=` on state/IP edges (`[Active | 100.x.y.z]`, `[Needs Login]`, `[Stopped]`) with strict deduplication and zero polling.
   - Hook `DirectFileMode` file completion (`finalPath`) to emit an explicit Android broadcast to `moe.kmou424.taildroid`, enabling instant MediaStore indexing and arrival notifications without any resident watcher.
   - Harden Wi-Fi ↔ 5G cellular transitions and Doze wakeups by refreshing Android upstream DNS configuration (`net/dns`) and routing rules (`wgengine/router/osrouter`) on `netmon` link changes.
2. **Rust `taildroid-ctl` live LocalAPI sync, capability probing, and Exit-Node split tunneling (`02-ctl-live-sync-capabilities-and-split-tunnel.md`):**
   - Add a minimal zero-dependency HTTP/1.1-over-`UnixStream` client in `ctl/` so `config set TAILDROP_AUTO_RECEIVE` and `config set TAILDROP_DIR` hot-sync live via `/localapi/v0/taildroid/taildrop` when supported, falling back to daemon restart only if the running binary predates the endpoint.
   - Expose a structured `capabilities` object in `taildroid-ctl status --json` (and matching checks in `doctor --json`) probing `kernelTun`, `kernelWireGuard`, `uidSplitTunnel`, `liveHotReload`, `ipv6Global`, and `socketKeepaliveOffload` so Companion UI toggles accurately show hardware/kernel readiness alongside enabled state.
   - Implement Exit-Node-scoped per-app Split Tunneling (`APP_SPLIT_MODE=off|exclude|include`, `APP_SPLIT_PACKAGES=...`) in `taildroid-ctl` by resolving installed package UIDs from `/data/system/packages.list` and managing `ip [-6] rule` entries between `androidTailnetPriority` (`12500`) and `androidFallbackPriority` (`18500`) without restarting `tailscaled`. Tailnet (`100.64.0.0/10`, `fd7a:115c:a1e0::/48`) and MagicDNS (`100.100.100.100`) remain reachable for all apps regardless of split mode.
3. **Companion app UX, QS tile long-press, Taildrop notifications, and dual-theme Split Tunneling UI (`03-companion-ux-qs-tile-and-split-tunnel-ui.md`):**
   - Declare `android.service.quicksettings.action.QS_TILE_PREFERENCES` on `MainActivity` so long-pressing the Quick Settings tile opens `Tab.Overview`.
   - Add top-level tab `BackHandler` behavior in both `MiuixShell` and `MaterialShell` so pressing Back on `Peers`, `Taildrop`, or `Settings` navigates smoothly to `Overview` before exiting.
   - Remove the redundant bottom `Service & Network` group (`Netcheck` and `Daemon & Runtime`) from `OverviewMiuix` and `OverviewMaterial`, keeping `Settings -> Service & Diagnostics` as the single canonical home while retaining the top alert banner on `Overview`.
   - Add an explicit `TaildropReceivedReceiver` in the Companion app to run `MediaScannerConnection.scanFile` and post a clickable arrival notification when `DirectFileMode` saves a file.
   - Design and implement dual Miuix / Material 3 UI for **Per-App Exit Node Split Tunneling** (app picker with search, system-app filter, exclude/include mode) and **Capability & Standby Readiness indicators** in `RuntimeScreen`, gated on explicit owner sign-off on a concrete interactive prototype prior to UI code edits.

## Alternatives

- **Restart `tailscaled` on every runtime configuration toggle:** Rejected because restarting drops active WireGuard tunnels, SSH sessions, and Taildrop transfers, and creates poor UX for toggles such as Taildrop auto-receive, split-tunnel app lists, and future Wake Enhancer modes.
- **Run a separate resident `WatchIPNBus` or `inotify` daemon for `module.prop` and Taildrop notifications:** Rejected because it violates `ADR-0002`'s minimal-process, zero-polling supervision model and adds unnecessary resident memory and wakeups compared to native `ipnext.Extension` hooks inside `tailscaled`.
- **Isolate excluded apps from all Tailscale traffic (including Tailnet `100.64.0.0/10` and MagicDNS) by default:** Rejected as the default semantic because rooted Android users primarily use split tunneling to keep local/banking/gaming apps off an Exit Node while still reaching their own Tailnet services and MagicDNS hostnames.
- **Keep `Netcheck` and `Daemon & Runtime` duplicated on both `Overview` and `Settings`:** Rejected because it clutters the Overview landing screen with duplicate navigation rows already grouped under `Settings -> Service & Diagnostics`.
- **Bundle Wake Enhancer implementation into this proposal:** Rejected because Wake Enhancer depends on unplugged physical-device `s2idle` and carrier/Wi-Fi hardware-offload experiments, whereas all items in this proposal are deterministic and immediately verifiable.

## Acceptance Criteria

- Toggling `TAILDROP_AUTO_RECEIVE` or updating `TAILDROP_DIR` via `taildroid-ctl config set` applies live via `/localapi/v0/taildroid/taildrop` with the same `tailscaled` PID preserved before and after, verified both in host/container tests and live on `emulator-5580`.
- `module.prop` `description=` reflects live Tailscale state (`[Active | 100.x.y.z]`, `[Needs Login]`, `[Stopped]`) on state transitions without extra processes or polling, verified on `emulator-5580`.
- Sending a file to `emulator-5580` in `DirectFileMode` saves directly into `/sdcard/Download/Taildrop/`, invokes the explicit Companion broadcast, indexes the file in MediaStore, and posts an arrival notification.
- `taildroid-ctl status --json` emits the structured `capabilities` object accurately matching device probes on `emulator-5580`, and Companion `RuntimeScreen` renders capability readiness cleanly in both Miuix and Material 3 modes.
- Enabling Exit-Node split tunneling (`exclude` or `include` mode) installs deterministic `ip [-6] rule` entries between priorities `12500` and `18500` without restarting `tailscaled`, keeps Tailnet (`100.64.0.0/10`) reachable for excluded UIDs, and cleans up rules cleanly on `off` or `stop`.
- Long-pressing the Quick Settings tile opens `TailDroid` at `Tab.Overview`; pressing Back from `Peers`, `Taildrop`, or `Settings` returns to `Overview`; `Overview` no longer renders the duplicate `Service & Network` section; all existing and new Rust, Python, Go, and Gradle tests plus `just verify release` pass.

## Risks

- **Upstream `tailscale.com` `ipnext` hook signature churn:** Mitigated by keeping all TailDroid logic inside a dedicated `feature/taildroid` package with minimal 1–3 line touchpoints in upstream files, matching `ADR-0001`.
- **Android kernel support variance for `FRA_GOTO` vs table-based `ip rule uidrange`:** Mitigated by probing `ip rule uidrange` support explicitly in `capabilities` and verifying the exact rule mechanism (`FRA_GOTO` vs dynamic default-table rule) on Android 16/17 kernels before locking Wave 2 implementation.
- **Broadcast delivery under strict OEM background restrictions (HyperOS):** Mitigated by sending an explicit component broadcast with `FLAG_INCLUDE_STOPPED_PACKAGES` (`am broadcast --include-stopped-packages -n moe.kmou424.taildroid/.transfer.TaildropReceivedReceiver`) from root, and falling back silently to on-open scanning if the Companion app is not installed.
- **Dual-theme UI drift across Miuix and Material 3:** Mitigated by the UI/UX design-first prototype gate (`55-ui-ux-design.md`) and strict `UiState` / `Actions` single-sourcing (`ADR-0004`).

## Binding ADRs

Aligned with existing ADRs (`ADR-0001`, `ADR-0002`, `ADR-0003`, `ADR-0004`). No ADR changes are required unless `APP_SPLIT_*` or live LocalAPI control introduces a new lasting cross-component constraint worthy of an ADR update at completion.

## Checklist

- [x] Owner reviews and approves this proposal, stamping `Accepted: 2026-11-30`
- [x] **Wave 1** — [`01-tailscaled-android-extension.md`](01-tailscaled-android-extension.md): `feature/taildroid` `ipnext.Extension` (live DirectFileMode hot-reload LocalAPI, edge-triggered `module.prop` sync, DirectFileMode arrival broadcast hook) and Wi-Fi ↔ 5G / Doze DNS & routing resilience
- [ ] **Wave 2** — [`02-ctl-live-sync-capabilities-and-split-tunnel.md`](02-ctl-live-sync-capabilities-and-split-tunnel.md): Rust `taildroid-ctl` Unix-socket LocalAPI client, structured capability probing, and Exit-Node per-app Split Tunneling (`ip rule uidrange`)
- [x] **Wave 3 (Design Gate)** — Present concrete interactive UI prototype ([`ui-prototype.html`](ui-prototype.html)) for Overview cleanup, Capability Probing rows, and Per-App Split Tunneling (Miuix + Material 3) and obtain explicit owner sign-off (approved 2026-12-01)
- [ ] **Wave 3 (Implementation)** — [`03-companion-ux-qs-tile-and-split-tunnel-ui.md`](03-companion-ux-qs-tile-and-split-tunnel-ui.md): QS tile long-press (`QS_TILE_PREFERENCES`), tab Back-to-Overview navigation, Overview deduplication, `TaildropReceivedReceiver`, and signed-off Split Tunneling & Capability UI
- [ ] **Verification & Closure** — Two-pass aggregate review, `just verify release`, live E2E verification on `emulator-5580`, sync `docs/design/ui-screens.md` and `docs/reference/` if applicable, and move proposal to `implemented/`
