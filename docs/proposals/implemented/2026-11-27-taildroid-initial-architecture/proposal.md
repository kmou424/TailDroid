# Proposal: `TailDroid` Core Architecture (v1)

Accepted: 2026-11-27

## Problem

Running Tailscale as a root module on modern Android devices (KernelSU / Magisk / APatch on Android 15–17) currently faces three practical issues across existing community solutions:

1. **Unreproducible upstream patching:** Existing forks couple monolithic patches with opaque prebuilt binaries and self-updating hooks, making upstream Tailscale upgrades hard to audit and rebase.
2. **Polling overhead and fragmented lifecycle:** Root module scripts, Taildrop receivers, and management GUIs live in separate repositories with implicit `PATH` assumptions, periodic shell polling loops (`keepalive` / update / receive watchers) that wake the CPU needlessly, and mismatched contracts.
3. **Licensing and UX mismatch:** Existing third-party root Tailscale GUIs are either dated `su` wrappers or copyleft (`AGPL-3.0`) projects targeting a single visual toolkit, making them incompatible with a non-commercial release and unable to deliver native HyperOS (Miuix) and Android Material 3 experiences side by side.

Underlying evidence lives in `2026-11-26-tailscaled-android-port-and-gui-baseline.md` and `2026-11-26-tailscale-android-sleep-and-wake-on-connect.md`.

## Proposal

Build `TailDroid` Core v1 as a single source-built repository integrating three layers into one **Unified release package** (`dist/TailDroid-<version>[-<suffix>].apk`, a single signed 2-in-1 `arm64-v8a` APK that is both installable as the **Companion app** and flashable as a KernelSU / Magisk / APatch **Root module**), while reserving explicit runtime and UI extension seams for the follow-up **Wake Enhancer** proposal:

1. **Patch-driven upstream `tailscaled` port (`01-tailscale-port.md`):**
   - Pin upstream `tailscale.com` by tag, commit SHA, and source archive SHA-256 in `tailscaled/manifest.json`.
   - Maintain declarative fail-loud build-tag transforms (`tailscaled/transforms.json`) and small topical patches (`tailscaled/patches/`) targeting rooted Android without upstream self-updater hooks.
   - Build a single multicall `arm64-v8a` Android binary (`tailscaled` compiled with the `cli` feature tag, symlinked as `tailscale`) from source via `GOOS=android GOARCH=arm64 CGO_ENABLED=0` and verify ELF architecture and 16 KB `PT_LOAD` alignment.
2. **Event-driven Root module and 2-in-1 unified packaging (`02-root-module-and-packaging.md`):**
   - Establish the canonical filesystem and control contract under `/data/adb/modules/taildroid` and `/data/adb/taildroid/` with a single deterministic root entrypoint (`taildroid-ctl`) and explicit LocalAPI socket path.
   - Replace periodic shell polling loops with event-driven boot startup (`service.sh`) and module-toggle supervision (`inotifyd`), atomically updating `module.prop` `description=` on `taildroid-ctl` start/stop transitions while reserving `daemon.wanted` and `runtime.conf` keys for the future **Wake Enhancer**.
   - Orchestrate Go, Gradle, and 2-in-1 APK assembly (`scripts/package_two_in_one.py`, `scripts/verify_release.py`, `scripts/orchestrate.py`, `justfile`) outputting `dist/TailDroid-<version>[-<suffix>].apk`, deriving module metadata from APK `aapt2` badging, and verifying 16 KB `zipalign`, `apksigner`, ELF alignment, and footprint checks.
3. **Clean-room Companion app with dual Miuix + Material 3 Expressive themes (`03-companion-app.md`):**
   - Implement `TailDroid` (`moe.kmou424.taildroid`) cleanly from scratch in Kotlin / Jetpack Compose with zero copied code from `AGPL-3.0` or `GPL-3.0` projects (crediting `ArchChen1/Magisk-Tailscaled-GUI` solely as functional inspiration in notices/acknowledgements).
   - Follow the proven `KernelSU` Manager dual-UI pattern (`UiMode` / `LocalUiMode`, shared immutable `<Feature>UiState` + `<Feature>Actions` + thin `<Feature>Screen` dispatcher routing to authentic `<Feature>Miuix` and `<Feature>Material` renderers) paired with `Sakiko`'s Miuix glass/backdrop conventions and WCAG-verified semantic tokens.
   - Cover full daily Tailscale root operations: Overview dashboard & power control, Peers list & detail, on-demand Taildrop send/receive & Android share target, Account/Exit Node/Subnet/DNS/SSH configuration, Netcheck & live logs, Quick Settings tile, and a reserved Standby / Wake Enhancer section.
4. **Standard repository licensing (`LICENSE` + `THIRD_PARTY_NOTICES.md`):**
   - Adopt an unmodified standard off-the-shelf license — recommended: **`PolyForm-Noncommercial-1.0.0`** (standard SPDX software non-commercial license with explicit patent grant and mandatory `Required Notice:` author attribution; no custom license drafting).
   - Ship `THIRD_PARTY_NOTICES.md` (and in-app open-source notices) preserving upstream permissive notices (Tailscale `BSD-3-Clause`, `anet` `MIT`, Miuix / `libsu` / Jetpack Compose / `materialKolor` `Apache-2.0`).

### Explicit Scope Boundary (Deferred to Follow-Up Proposal)

- **Wake Enhancer** (kernel `CONFIG_WIREGUARD=y` over reachable IPv6 and hardware-offloaded TCP `SocketKeepalive` CGNAT fallback) is intentionally excluded from Core v1 delivery and deferred to a dedicated follow-up proposal once unplugged on-device `s2idle` and carrier IPv6 / `PACKET_KEEPALIVE_OFFLOAD` measurements are recorded under `docs/research/wake-on-connect-sleep/`.
- **Real-time Tailscale `BackendState` / IP updates in `module.prop` `description=`** via an edge-triggered, deduplicated state-transition patch in `tailscaled` (`ipn/ipnlocal`) are also deferred to that same follow-up proposal so that zero-polling live status updates unify `[Active | 100.x.y.z]`, `[Needs Login]`, `[Standby | Wake Armed]`, and `[Stopped]` without introducing a separate watcher daemon or waking `s2idle`. Core v1 updates `module.prop` `description=` atomically on `taildroid-ctl start/stop` transitions with zero runtime overhead.

## Alternatives

- **Fork `ArchChen1/Magisk-Tailscaled-GUI` directly:** Rejected because its `AGPL-3.0` license legally prohibits adding non-commercial restrictions and locks the app into a single Material 3 structure rather than a dual Miuix + Material 3 architecture.
- **Fork `tailscaled-reborn` directly:** Rejected because decoupling its monolithic patch, polling shell wrappers (`keepalive.sh`, `tailscaled.update`, `tailscaled.receive`), and legacy `TailBridge.apk` carries more maintenance baggage than a clean-room implementation.
- **Ship a module ZIP embedding a separate Companion APK:** Rejected in favor of a single signed 2-in-1 APK (`TailDroid-<version>.apk`, matching `Sakiko`'s model) so users download, verify, flash, or sideload one unified artifact without `versionCode` drift.
- **Poll `tailscale status` or run a background `WatchIPNBus` watcher for `module.prop` `description=`:** Rejected because periodic polling or an extra resident watcher daemon adds overhead and risks interfering with deep sleep; Core v1 updates `description=` on `taildroid-ctl` transitions, and full live `BackendState`/IP updates move to an edge-triggered `tailscaled` patch in the Wake Enhancer proposal.
- **Keep Wake Enhancer inside this initial proposal:** Rejected because Core v1 is deterministic engineering work while Wake Enhancer depends on unexecuted unplugged hardware experiments; splitting allows Core v1 to ship and archive cleanly into `implemented/`.
- **Draft a custom license or use `CC-BY-NC-SA-4.0` for code:** Rejected in favor of an unmodified standard software license (`PolyForm-Noncommercial-1.0.0`), because custom licenses carry drafting/enforcement risk and Creative Commons explicitly advises against using CC licenses on software.

## Acceptance Criteria

- A single documented `just` command fetches and checksum-verifies pinned upstream Tailscale source, applies transforms and topical patches, compiles ARM64 `tailscaled` (multicall with `cli`), builds the clean-room Companion APK, and emits a verified signed 2-in-1 release APK in `dist/`.
- Automated host verification checks pass: Python build/packaging unit tests, Gradle JVM unit tests (including WCAG contrast conformance and config/CLI parser tests), `ktlintCheck`, runtime dependency audit, 16 KB ELF `PT_LOAD` alignment, `zipalign -c -P 16`, and `apksigner verify`.
- Flashing the 2-in-1 APK in KernelSU / Magisk / APatch extracts only the Root module payload into `/data/adb/modules/taildroid`, installs the Companion app cleanly in `BOOTMODE`, and starts `tailscaled` on boot without any periodic shell polling daemons.
- Opening the Companion app on a rooted ARM64 Android 15–17 device provides full control of `tailscaled` (connect/disconnect, login, peers, exit node, routes, DNS, Taildrop send/receive, netcheck, logs, Quick Settings tile) and switches cleanly at runtime between **Miuix** and **Material 3** themes with no layout overlap or visual regressions.

## Risks

- **Upstream Tailscale rebase churn:** Mitigated by declarative exact-match build-tag transforms (fail-loud on upstream refactors) and small topical patches scoped to single subsystems.
- **Dual-theme maintenance drift (Miuix vs. Material 3):** Mitigated by keeping all ViewModels, domain models, and `<Feature>UiState`/`<Feature>Actions` contracts single-sourced, enforcing strict parity between `<Feature>Miuix` and `<Feature>Material` against the shared state contract, and running automated contrast/parser unit tests.
- **2-in-1 APK installation edge cases across KernelSU / Magisk / APatch:** Mitigated by `SKIPUNZIP=1` selective payload extraction, foreground self-reinstall guard in `customize.sh`, and explicit `zipalign` + `apksigner` post-injection checks.
- **Standard license boundary on Git history:** Standard software licenses (`PolyForm-Noncommercial-1.0.0`) enforce non-commercial use and mandatory copyright/author `Required Notice:` attribution, rather than VCS `.git` history internals; repository guidelines can state Git history expectations as community policy without mutating the standard license text.

## Binding ADRs

Approved and recorded under `docs/adr/`:

- [`ADR-0001`](../../../adr/0001-source-built-patch-driven-tailscaled-port.md): Clean-room, patch-driven upstream `tailscaled` source build
- [`ADR-0002`](../../../adr/0002-canonical-module-contract-and-zero-polling-lifecycle.md): Canonical Root module contract and zero-polling lifecycle
- [`ADR-0003`](../../../adr/0003-single-signed-two-in-one-release-apk.md): Single signed 2-in-1 release APK packaging
- [`ADR-0004`](../../../adr/0004-clean-room-dual-theme-companion-app.md): Clean-room Companion app with dual Miuix and Material 3 Expressive design systems

## Checklist

- [x] Owner reviews and approves Core v1 proposal, sub-proposals (`01`–`03`), license terms (`PolyForm-Noncommercial-1.0.0`), and ADRs (`ADR-0001`–`ADR-0004`), stamping `Accepted: 2026-11-27`
- [x] [`01-tailscale-port.md`](01-tailscale-port.md): Upstream `tailscaled` manifest, fail-loud transforms, topical Android patches, and verified ARM64 multicall build
- [x] [`02-root-module-and-packaging.md`](02-root-module-and-packaging.md): Event-driven Root module runtime (`module/`), `taildroid-ctl` contract, `justfile`, and 2-in-1 APK packaging & verification scripts
- [x] [`03-companion-app.md`](03-companion-app.md): Clean-room Companion app (`app/`) with dual Miuix + Material 3 design systems, full Tailscale/Taildrop features, and automated checks
- [x] On-device verification on rooted ARM64 Android 16/17 (flash 2-in-1 APK, boot startup, dual-theme UI walkthrough, Tailscale + Taildrop E2E) and move proposal to `implemented/`

## Result

Shipped in `TailDroid v1.0.0`. The patch-driven `tailscaled` Android ARM64 multicall port (`tailscaled/`), event-driven Rust `taildroid-ctl` Root module runtime (`ctl/`, `module/`), unified 16 KB aligned signed 2-in-1 release packaging (`scripts/`, `justfile`), dual-theme Miuix and Material 3 Expressive Companion app (`app/`), and `PolyForm-Noncommercial-1.0.0` + `THIRD_PARTY_NOTICES.md` licensing are implemented and verified across automated host checks (`just verify release`) and live Android 17 hardware (`pandora` / KernelSU) plus Android 17 emulator (`emulator-5580`). The deferred sleep/handoff optimization work was delivered via `2026-12-02-android-mobile-deep-adaptation` rather than external-broker standby.
