# TailDroid System Architecture

Current runtime topology, build boundaries, and cross-component contracts for `TailDroid` (`moe.kmou424.taildroid`). Canonical domain terms live in [CONTEXT.md](../../CONTEXT.md), binding trade-offs live in [`docs/adr/`](../adr/0001-source-built-patch-driven-tailscaled-port.md), and Companion UI screens are detailed in [`ui-screens.md`](ui-screens.md).

## Component Topology

`TailDroid` consists of four cooperating layers packaged into one signed APK per [supported ABI](../adr/0005-android-abi-packages.md):

```text
TailDroid-<version>-<ABI>.apk (Unified release package)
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

- **Pinned Upstream Source:** [`tailscaled/manifest.json`](../../tailscaled/manifest.json) pins upstream `tailscale.com` (`v1.106.7`), its archive SHA-256, `BieHDC/anet` netlink replacement, removed desktop/cloud feature tags, and the added `cli` multicall tag (`GOOS=android`, `GOARCH=arm64` with CGO off or `amd64` and `arm` with CGO on, `GOARM=7` for ARMv7).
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

### Android ABI selection

Run `adb shell getprop ro.product.cpu.abi` and select the exact matching APK. GitHub Releases offer only APK downloads. Compare the downloaded file's SHA-256 and signing certificate fingerprint with the release notes. The Root module installer rejects a different primary ABI before extraction, including translated secondary ABIs.

| Android ABI | Go target | Rust target |
| --- | --- | --- |
| `arm64-v8a` | `android/arm64` | `aarch64-unknown-linux-musl` |
| `x86_64` | `android/amd64` | `x86_64-unknown-linux-musl` |
| `armeabi-v7a` | `android/arm`, ARMv7 | `armv7-unknown-linux-musleabi` |

`just verify debug` and `just verify release` build all three packages on Linux x86-64. Install all three Rust targets and SDK component `ndk;30.0.16248370` for the API 31 cross-linkers. For a single debug package use `python3 scripts/orchestrate.py verify --profile=debug --abi=x86_64`. The Companion build supplies JNI for all supported targets. Packaging selects only the requested ABI before alignment and signing. Native outputs live under `build/tailscale/<ABI>/` and `build/ctl/<ABI>/`.

### Official releases

[Release](../../.github/workflows/release.yml) reconciles protected default-branch pushes and release tags only when enabled. [The resolver](../../scripts/release_version.py) uses the closest canonical stable tag on the first-parent chain and counts commits that change production inputs. A merge counts once relative to parent one. Tests and notices in separate files wait for the next qualifying change. `v1.0.0+1.df58c4b` identifies the first such change after `v1.0.0`. Its seven-digit suffix refers to the last effective commit, even after subsequent docs changes. Use the full SHA and checksums in release notes to verify a download. `rolling` is a fixed prerelease anchor. Ignore automatic source archives and unselected assets. At zero changes, use the stable release.

The Companion app and Root module share a certificate and package but have separate numeric upgrade sequences. Never sort build metadata as SemVer. An app-only release can retain an older bundled module label, including a rolling label after a stable tag. An installed rolling app can upgrade to a newer stable code. Local builds without an official reservation retain development versioning.

#### Operator prerequisites and recovery

Before migration, leave both `TAILDROID_RELEASE_ENABLED` and `TAILDROID_RELEASE_MIGRATED` unset. Only a version tag push or a tag dispatch on the default branch can use the original signing job. Its tag must point into default-branch history and the remote must have neither `release-state` nor the `rolling` tag. A failed remote query blocks publication. An explicit `false` pauses publication.

Drain existing jobs before migration. Set `TAILDROID_RELEASE_MIGRATED=true` permanently before initializing the ledger, even during recovery. Enable `TAILDROID_RELEASE_ENABLED=true` only after initialization. Missing state, disabled publication or unprotected refs must never route migrated tags back to history-based counters.

Keep `TAILDROID_RELEASE_ENABLED` unset until an authorized sandbox verifies protected default and tag refs, a single writer on the append-only `release-state` branch, mutable prereleases, asset digest support and stable latest selection. Limit `release-publisher` and `release-signing` environments to protected refs. Keep release keys exclusively in the signing environment. Review all workflow and production build inputs before admitting them to those refs. Allow workflow dispatch for post-tag reconciliation. An earlier source must support `TAILDROID_RELEASE_VERSION` before it can be built officially.

Local and CI verification require all three APKs, their SHA-256 files and their v4 signatures. The signing and publishing jobs exchange all nine files internally. The publisher uploads only the APKs, checks GitHub sizes and SHA-256 digests before selection and after the edit, and records the APK evidence and combined runtime digest in the ledger. Before migration the tag job builds the tagged source and uses the default branch publisher pinned at routing time. A retry resumes the managed draft or verifies the live release without replacing it. Old ledger entries with complete sidecar sets remain readable. Keep the generation comment at the end of managed notes.

For migration, collect the original APKs for each canonical mainline tag in an isolated directory. Compare each SHA-256 with the trusted release inventory. For older archives include either all detached verification files or none. The APK-only import still verifies alignment, payloads, metadata, embedded v2/v3 signatures and the trusted signer. A partial detached set or a failed verification stops import. Supply a JSON inventory with `tip` (reviewed full migration SHA), `signer` (trusted lowercase SHA-256), `app_floor` and `module_floor` (verified maximum distributed codes), and `releases` keyed by tag. Each entry requires the numeric GitHub Release `id`, relative `apk` path for a historical ARM64-only release or `directory` containing all three APKs for a multi-ABI release and the original `native` toolchain identity. Run `python3 -m scripts.release_ci seed --inventory /path/to/inventory.json` from a complete checkout. Independently compare the resulting `state.json` to the distribution inventory and back it up before separately authorized initialization as the only file on `release-state`. Never reseed an existing or missing production ledger from guesses.

For ledger recovery use a fresh default-branch dispatch without inputs. Never rerun a historical workflow run, which can execute the former sidecar publisher. Import the ARM64-only `v1.0.0` through `seed` with `apk` set to `TailDroid-1.0.0.apk`. Once migrated, verify that tag against its ledger entry without rebuilding or signing it.

A tag or first rolling draft containing files outside the current reservation stops publication. Preserve and review unexpected files, including uploads from a quarantined reservation. Have the owner move them out of the draft before retrying. Retries can replace a mismatched staged APK and remove detached files for the current APK names. [The publisher](../../scripts/rolling_release.py) checks the selected generation, verifies matching staged assets and recovers a lost edit response. Changed signed bytes quarantine a reservation. Dispatch again to allocate fresh codes. For rewrites, inspect both complete histories and the recorded release first. After independent review supply `recovery` as the exact default tip SHA, `@`, and ledger SHA. Moved or missing recorded stable tags must be restored before resuming. A historical `tag` dispatch verifies that release. To pause, disable the repository variable and wait for active writers to stop. Preserve the ledger and stable assets. Ship corrections with higher codes, including a forward revert if the old tree predates official version support.

### Local build and verification

- **Orchestration:** [`justfile`](../../justfile) delegates multi-toolchain workflows to [`scripts/orchestrate.py`](../../scripts/orchestrate.py), combining Go (`build_tailscale.py`), Rust static musl targets (`build_ctl.py`), Gradle (`:app:assemble*`, `:app:testDebugUnitTest`, `:app:ktlintCheck`), and Python unit tests.
- **Unified 2-in-1 Packaging:** [`scripts/package_two_in_one.py`](../../scripts/package_two_in_one.py) injects the module payload into the assembled APK, renders `module.prop` from [`module/module.prop.in`](../../module/module.prop.in) using `aapt2` metadata (`appVersionCode` and `MODULE_VERSION_*`), runs `zipalign -P 16`, and signs with `apksigner` as the final step.
- **Release Audit:** [`scripts/verify_release.py`](../../scripts/verify_release.py) verifies ZIP payload completeness, 16 KB ELF LOAD and zipalign alignment, APK v2/v3 signing, version metadata agreement, and default English, Simplified Chinese and Traditional Chinese resource presence and locale declarations.
