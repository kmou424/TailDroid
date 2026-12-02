# Sub-Proposal 01: Patch-Driven Upstream `tailscaled` Android Port

Parent proposal: [proposal.md](proposal.md)

## Scope

Build a clean, reproducible, source-only Android `arm64-v8a` port of upstream `tailscale.com` under `tailscaled/` and `scripts/build_tailscale.py`:

- Pinned upstream release manifest (`tailscaled/manifest.json`) recording upstream `version`, `tag`, `gitCommit`, source tarball URL, SHA-256 checksum, and pinned `anet` module coordinates (`github.com/wlynxg/anet` replaced by `github.com/BieHDC/anet` at a pinned pseudo-version).
- Declarative build-tag & single-line transform table (`tailscaled/transforms.json`) applied by Python with exact-once literal match assertions so any upstream file rename or build-tag shift fails loudly instead of silently miscompiling.
- Small, topical unified diffs under `tailscaled/patches/` replacing the monolithic patch approach:
  1. `01-android-paths-and-hostinfo.patch` — default paths under `/data/adb/taildroid/` (`run/tailscaled.sock`, `state/tailscaled.state`, `run/`, `taildrop/`), Android system/APEX CA certificate paths (`/system/etc/security/cacerts`, `/apex/com.android.conscrypt/cacerts`), and `hostinfo/hostinfo_android.go` reading Android device properties cleanly.
  2. `02-android-netmon-and-netns.patch` — Linux `netmon` + `anet` interface enumeration workaround for Android netlink restrictions, plus `net/netns/netns_linux.go` `SO_MARK` handling.
  3. `03-android-routing-and-iptables.patch` — Android multi-table policy routing priorities, `fwmark` constants (`tsconst/linuxfw.go`), `util/linuxfw/iptables*.go` runner adaptation for Android `iptables`/`ip6tables` paths, and `wgengine/router/osrouter/router_linux.go`.
  4. `04-android-dns-and-netstack.patch` — `net/dns/manager_android.go`, `net/dns/resolvconfpath_android.go`, and `wgengine/netstack/netstack.go` Android DNS resolution and forwarding.
  5. `05-android-ssh-and-osuser.patch` — `util/osuser/user_android.go`, `group_ids.go`, and `ssh/tailssh/incubator.go` mapping Android UIDs (`0` root, `2000` shell) for optional Tailscale SSH.
  6. `06-disable-self-update.patch` — disable in-binary `tailscale update` on Android cleanly with a clear message directing updates to the `taildroid` release package (dropping the ~370-line third-party GitHub release updater).
- Single multicall ARM64 binary build (`cmd/tailscaled` compiled with `cmd/featuretags --add cli` and trimmed server/desktop-only tags: `aws,bird,tap,kube,completion,completion_scripts,wakeonlan,capture,systray,syspolicy,appconnectors,identityfederation,usermetrics,logtail,netlog,linuxdnsfight,tpm`), so `bin/tailscale` can be a zero-byte symlink to `bin/tailscaled` inside the module.
- Reproducible build script (`scripts/build_tailscale.py`) supporting:
  - `fetch`: download and SHA-256 verify upstream tarball into `.cache/tailscale/` (never committed).
  - `prepare`: unpack into `build/tailscale-src/`, apply transforms and topical patches, verify clean patch status, inject pinned `anet` `go.mod` replace entry.
  - `build`: compile `GOOS=android GOARCH=arm64 CGO_ENABLED=0` with `-trimpath` and version `-ldflags` (`-w -s`), emit `build/tailscale/tailscaled` + `build/tailscale/metadata.json`.
  - `verify`: verify output is `ELF 64-bit LSB ... ARM aarch64` (never host Darwin/x86_64), verify `PT_LOAD` segment alignment for Android 16 KB page-size compatibility, and confirm `--version` stamp metadata.

## Inputs

- Research report `2026-11-26-tailscaled-android-port-and-gui-baseline.md`.
- Local Go toolchain (`go1.27+`) and Python 3.13+.
- Target upstream Tailscale release (pinned at `v1.104.7` initially, or latest verified stable tag at implementation start).

## Non-Goals

- Supporting 32-bit `armeabi-v7a` (`arm`) builds (requires NDK/CGO and targets legacy devices outside `taildroid`'s Android 15–17 `arm64-v8a` focus).
- Patching `tailscaled` DERP keepalive timers for deep sleep (refuted as a standalone sleep fix in `2026-11-26-tailscale-android-sleep-and-wake-on-connect.md`).
- Adding any in-binary auto-updater or GitHub API poller.
- Committing downloaded upstream source trees or compiled binaries into Git.

## Done Condition

- `just tailscale` fetches, checksum-verifies, patches, builds, and verifies `build/tailscale/tailscaled` cleanly from a cold workspace with exit code `0`.
- `scripts/test_build_tailscale.py` unit tests pass (manifest parsing, exact-once transform assertions, failure-on-drift detection, ELF inspection).
- `git status` remains clean after a full build (all caches and outputs stay inside ignored `.cache/` and `build/`).
- Every topical patch applies cleanly with `git apply --check` and carries a concise header explaining why Android requires it.
