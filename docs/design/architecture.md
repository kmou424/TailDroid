# TailDroid System Architecture

Current runtime topology, build boundaries, and cross-component contracts for `TailDroid` (`moe.kmou424.taildroid`). Canonical domain terms live in [CONTEXT.md](../../CONTEXT.md), binding trade-offs live in [`docs/adr/`](../adr/0001-source-built-patch-driven-tailscaled-port.md), and Companion UI screens are detailed in [`ui-screens.md`](ui-screens.md).

## Component Topology

`TailDroid` consists of four cooperating layers packaged into one signed `arm64-v8a` APK:

```text
TailDroid-<version>.apk (Unified release package)
├── Companion app (app/, Kotlin + Jetpack Compose, Dual Miuix / Material 3)
│   ├── MainActivity (default process: UI, ViewModel, DataStore theme prefs)
│   ├── ShareToTaildropActivity (translucent Android Share overlay)
│   ├── TaildropTransferService (foreground dataSync outbound sender)
│   ├── TailscaleTileService (android:process=":tile", root shell toggle)
│   └── TaildropArrivalProvider (android:process=":push", DUMP-guarded Binder arrival)
└── Root module payload (module/, flashed to /data/adb/modules/taildroid/)
    ├── service.sh -> exec bin/taildroid-ctl supervise (ctl/, static Rust)
    ├── bin/tailscaled (tailscaled/, multicall Go binary; symlinked as bin/tailscale)
    └── customize.sh / uninstall.sh / module.prop
```

## 1. Upstream `tailscaled` Android Port (`tailscaled/`)

- **Pinned Upstream Source:** [`tailscaled/manifest.json`](../../tailscaled/manifest.json) pins upstream `tailscale.com` (`v1.106.7`), its archive SHA-256, `BieHDC/anet` netlink replacement, removed desktop/cloud feature tags, and the added `cli` multicall tag (`GOOS=android GOARCH=arm64 CGO_ENABLED=0`).
- **Declarative Transforms & Topical Patches:** [`tailscaled/transforms.json`](../../tailscaled/transforms.json) performs fail-loud build-tag updates, followed by numbered topical patches under `tailscaled/patches/`:
  - `01`–`06`: Android filesystem paths and `hostinfo` timeouts, `netmon`/`netns`, policy routing (`table 52`, `pref 12500 suppress_prefixlength 0`, `fwmark 0x10000000/0x1e000000`) and `iptables`, Android DNS/netstack, SSH/osuser, and disabled self-update.
  - `07`: `feature/taildroid` LocalAPI extension (live Taildrop directory reload and Binder arrival notifications to `:push`).
  - `08`: Mobile sleep and handoff adaptation (event-driven `feature/portlist`, same-netns RTNL `net/tstun/tun_android.go` replacing 1 Hz polling, dual-stack RTNL uplink generation handoff, deterministic `SO_MARK`, bounded `netcheck`).
  - `09`: Android Exit Node PeerAPI DoH via `dnsproxyd`, tethering DNS exclusions, Wi-Fi-bound `captivedetection`, 464XLAT `192.0.0.4/32` candidate filtering, bidirectional MSS clamping, and generation-scoped `portmapper`.
- **Build & Verification:** [`scripts/build_tailscale.py`](../../scripts/build_tailscale.py) fetches into `.cache/`, applies transforms and patches into `build/`, builds the binary, and validates patch fingerprints.

## 2. Root Module & Rust Controller (`ctl/`, `module/`)

- **On-Device Paths:** Packaged binaries and scripts live under `/data/adb/modules/taildroid/`; persistent configuration (`runtime.conf`), state (`state/tailscaled.state`), Unix socket (`run/tailscaled.sock`), desired state (`run/daemon.wanted`), and logs live under `/data/adb/taildroid/`.
- **Zero-Polling Supervision:** [`module/service.sh`](../../module/service.sh) hands off via `exec` to `taildroid-ctl supervise` ([`ctl/src/supervise.rs`](../../ctl/src/supervise.rs)), which holds an exclusive `flock`, monitors `sys.boot_completed` without fixed cutoffs, watches module `disable`/`remove` markers via Linux `inotify`, and supervises `tailscaled` via `pidfd_open` with bounded restart backoff.
- **Configuration & CLI Contract:** [`ctl/src/config.rs`](../../ctl/src/config.rs) defines the 14 validated `runtime.conf` keys (`AUTO_START`, `TUN_MODE`, `DNS_MODE`, `TUN_NAME`, `PORT`, `PROXY_LISTEN`, `DNS_LISTEN`, `TAILDROP_DIR`, `TAILDROP_AUTO_RECEIVE`, `VERBOSE`, `EXTRA_DAEMON_FLAGS`, `WAKE_MODE`, `APP_SPLIT_MODE`, `APP_SPLIT_PACKAGES`). [`ctl/src/main.rs`](../../ctl/src/main.rs) exposes all root operations (`start`, `stop`, `restart`, `status --json`, `config get|set`, `logs`, `taildrop receive`, `split-tunnel sync`, `doctor --json`, `supervise`).
- **Per-App Split Tunneling:** [`ctl/src/split_tunnel.rs`](../../ctl/src/split_tunnel.rs) resolves multi-user UIDs (user 0, Dual Apps user 999, Work Profiles) and installs coalesced `ip [-6] rule uidrange` Exit Node bypass rules.

## 3. Companion App (`app/`)

- **Manifest & Process Isolation:** [`AndroidManifest.xml`](../../app/src/main/AndroidManifest.xml) splits lightweight background entry points into dedicated processes (`:tile` for `TailscaleTileService` and `:push` for `DUMP`-guarded `TaildropArrivalProvider`) so Quick Settings toggles and Taildrop arrival notifications run without thawing the main Compose UI process.
- **Dual-Theme Rendering & State:** Shared domain logic and ViewModels expose immutable `<Feature>UiState` and `<Feature>Actions`, while thin screen dispatchers route to isolated `Miuix` and `Material` renderers governed by [`ui-design-system.md`](../standards/ui-design-system.md). Version alignment is pinned in [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml); theme preferences (`uiMode`, `floatingBottomBar`, `colorMode`, `keyColor`) persist in Jetpack DataStore (`appearance`).
- **Resources & Branding Assets:** Adaptive launcher layers live in `app/src/main/res/mipmap-anydpi-v26/` and `app/src/main/res/drawable/ic_launcher_*.xml`, the QS/notification glyph lives in `app/src/main/res/drawable/ic_qs_taildroid.xml`, per-app locales are declared in `app/src/main/res/xml/locales_config.xml`, and strings live in `app/src/main/res/values/strings.xml` (default English), `app/src/main/res/values-b+zh+Hans/strings.xml` (Simplified Chinese) and `app/src/main/res/values-b+zh+Hant/strings.xml` (Traditional Chinese).

## 4. Build, Packaging & Verification Pipeline (`justfile`, `scripts/`)

- **Orchestration:** [`justfile`](../../justfile) delegates multi-toolchain workflows to [`scripts/orchestrate.py`](../../scripts/orchestrate.py), combining Go (`build_tailscale.py`), Rust `aarch64-unknown-linux-musl` (`build_ctl.py`), Gradle (`:app:assemble*`, `:app:testDebugUnitTest`, `:app:ktlintCheck`), and Python unit tests.
- **Unified 2-in-1 Packaging:** [`scripts/package_two_in_one.py`](../../scripts/package_two_in_one.py) injects the module payload into the assembled APK, renders `module.prop` from [`module/module.prop.in`](../../module/module.prop.in) using `aapt2` metadata (`appVersionCode` and `MODULE_VERSION_*`), runs `zipalign -P 16`, and signs with `apksigner` as the final step.
- **Release Audit:** [`scripts/verify_release.py`](../../scripts/verify_release.py) verifies ZIP payload completeness, 16 KB ELF LOAD and zipalign alignment, APK v2/v3 signing, version metadata agreement, and default English, Simplified Chinese and Traditional Chinese resource presence and locale declarations.
