# Upstream `tailscaled` Android Port Surface and `Magisk-Tailscaled-GUI` Baseline Audit

Date: 2026-11-26
Status: Frozen research report

## Research Question

What is the minimal, clean patch surface required to build upstream `tailscaled` for rooted Android from source, and what architecture, interfaces, and constraints does `ArchChen1/Magisk-Tailscaled-GUI` bring as the base for `taildroid`'s Companion app?

## Sources and Read Dates

- Local repository `tailscaled-reborn` (`v1.104.7-android`, upstream Tailscale commit `cbc74fe48ef1b1649f69a4d9a602319427e25102`), read `2026-11-26`: `tailscale-latest.json`, `.github/workflows/build-android.yml`, `builder/build-binaries.sh`, `builder/port-android.sh`, `builder/patches/android-core.patch`, `builder/build-module.sh`, `customize.sh`, `tailscale/scripts/*`.
- Upstream GitHub repository [`ArchChen1/Magisk-Tailscaled-GUI`](https://github.com/ArchChen1/Magisk-Tailscaled-GUI) (`master` branch, updated `2026-10-28`), inspected via GitHub API and raw source files on `2026-11-26`: repository metadata, `LICENSE`, `readme_en.md`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/src/main/java/top/cenmin/tailcontrol/core/data/TailscaleRepository.kt`, `app/src/main/java/top/cenmin/tailcontrol/core/shell/RootShell.kt`.

## 1. Upstream `tailscaled` Android Port Surface

### Build Target and Toolchain

- Upstream `tailscale.com` compiles cleanly as static Go binaries for rooted Android using `GOOS=android GOARCH=arm64 CGO_ENABLED=0` (with `-trimpath` and stripped debug symbols in release builds).
- Upstream `tailscaled` assumes either standard Linux (`/var/run`, `/var/lib`, `net.Interfaces()` via netlink permitted by non-Android SELinux) or Android's unprivileged `VpnService` app mode (`libtailscale`). Rooted Android CLI/daemon mode bridges those two worlds.

### Minimal Patch Areas Observed Against Upstream `v1.104.7`

Auditing `tailscaled-reborn`'s `builder/port-android.sh` and `builder/patches/android-core.patch` (24 touched files) reveals the exact functional areas a clean-room `taildroid` port must address:

1. **Android build tags (`GOOS=android`):** Enable Linux-equivalent daemon code paths for `netmon`, `netns`, `dns`, `localapi`, `taildrop`, `tun`, `ssh`, and CLI where upstream excludes `android` due to `VpnService` assumptions.
2. **Interface enumeration (`BieHDC/anet` or equivalent):** Go's standard `net.Interfaces()` fails under Android's bionic/netlink restrictions (`RTM_GETLINK` behavior on Android 11+); replacing or shimming interface enumeration restores `netmon` route/interface discovery.
3. **Android filesystem paths:** Redirect default socket (`tailscaled.sock`), state (`tailscaled.state`), logs, system CA certificate roots (`/system/etc/security/cacerts` and APEX conscrypt certs), and Taildrop receive paths to Android root-module directories (e.g. `/data/adb/taildroid/`).
4. **Routing, `SO_MARK`, and `iptables`:** Integrate with Android's multi-table policy routing (`ip rule` priorities, `fwmark` / `SO_MARK`, `ts-input` / `ts-forward` chains) without colliding with Android `netd` or proxy TUN interfaces.
5. **TUN default and DNS forwarding:** Default TUN candidate (`tailscale0`) and Android-compatible DNS configuration / netstack DNS forwarding.
6. **SSH user/group mapping (optional):** Map Android UIDs (`0` root / `2000` shell) if Tailscale SSH is enabled.
7. **Updater decoupling:** Remove or redirect upstream self-updater hooks so updates are controlled strictly by `taildroid`'s package lifecycle.

### Porting Baseline Takeaways

- `tailscaled-reborn` ships a monolithic 24-file patch (`android-core.patch`), fixed-interval shell polling (`keepalive.sh` 300 s checks, 6 h update checks, 30 s fallback polling in `tailscaled.receive`), and a separate `TailBridge.apk` built around `su` shell wrappers rather than a modern Compose UI.
- A clean-room port can separate upstream adaptation into a pinned upstream source manifest (version/tag, commit SHA, archive checksum), small topical patch files grouped by concern, and reproducible build scripts that compile ARM64 ELFs from source.

## 2. Companion App Baseline: `ArchChen1/Magisk-Tailscaled-GUI`

### Repository Metadata and Stack

- **Repository:** `https://github.com/ArchChen1/Magisk-Tailscaled-GUI` (`master`, v2.1.1 as of `2026-10-28`).
- **License:** **GNU Affero General Public License v3.0 (`AGPL-3.0`)**. Any derivative Companion app in `taildroid` must preserve AGPL-3.0 compliance (copyright/license notices and corresponding source availability). The licensing boundary between the Companion app (`app/`) and the independently built Root module / Go patch scripts should be explicitly decided in the architecture proposal.
- **Package / Namespace:** `top.cenmin.tailcontrol` (to be renamed for `taildroid`).
- **Build stack (`gradle/libs.versions.toml` & `app/build.gradle.kts`):**
  - Kotlin `2.3.21`, AGP `9.2.0`, KSP `2.3.7`, Hilt `2.59.2`
  - Jetpack Compose BOM `2026.03.00`, Material 3 (with adaptive navigation suite), Navigation Compose `2.9.8`
  - `kotlinx-serialization-json` `1.11.0`, DataStore Preferences `1.2.1`, Timber `5.0.1`
  - `com.github.topjohnwu.libsu:core` and `libsu:service` `6.0.0`
  - `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36` (16 KB / Android 16–17 compatibility to be checked during porting).

### Current Integration Surface and Adaptation Needs

- **Command execution (`RootShell.kt`):** Uses `libsu` `Shell.cmd(...)` for one-shot commands and dedicated `Shell.Builder.create().build()` instances for streaming output, with a `which tailscale` + fallback `PATH` lookup.
- **Repository layer (`TailscaleRepository.kt`):**
  - Reads state via `tailscale status --json` and decodes via `kotlinx.serialization`.
  - Connects/disconnects via `tailscale up` / `tailscale down` with an optional `altRepoOptimizationEnabled` toggle that invokes `tailscaled.tun start/stop`.
- **Feature screens already available to build upon:**
  - `Home`, `Accounts`, `PeerDetail`, `Netcheck`, `Traffic` (with `SpeedChart`), `Drop` (Taildrop + `FileShareActivity` + `FileTransferService` + `DropProtectService`), `Log`, `Settings` (`ExitNodePicker`, `SubnetEditor`, `Experimental`, `NavBarCustomizer`), plus Quick Settings tiles (`TailscaleTileService`, `DropTileService`).
- **Required adaptations for `taildroid`:**
  1. Replace implicit `PATH` assumptions and legacy `Magisk-Tailscaled` script conventions (`tailscaled.tun`, `UpdateChecker` pointing to upstream GitHub releases) with `taildroid`'s canonical module contract and explicit paths.
  2. Add first-class UI and configuration seams for the optional **Wake Enhancer** (idle deep-sleep mode, kernel WireGuard IPv6 wake configuration, or hardware TCP wake-beacon status/diagnostics).
  3. Integrate with `taildroid`'s **Unified release package** pipeline (single Gradle + Go + Python build assembling the Companion APK and Root module payload together).
  4. Verify Android 16/17 (`targetSdk`, 16 KB page alignment, `libsu` / KernelSU root shell compatibility) and remove unused third-party update/ABI bloat (e.g., `armeabi-v7a` splits if `taildroid` targets `arm64-v8a` only).
