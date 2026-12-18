# Upgrade the Upstream `tailscaled` port to v1.106.7

Accepted: 2026-12-18

Upgrade the Root module's `tailscaled` and built-in `tailscale` CLI together. Preserve Android behavior, user data and Companion app interfaces.

## Evidence

At TailDroid `ad55a9f8214a29a78c3cf66df5d8fa2a9eb3b02f`, the official [latest release API](https://api.github.com/repos/tailscale/tailscale/releases/latest) returned [v1.106.7](https://github.com/tailscale/tailscale/releases/tag/v1.106.7) on 2026-12-18. GitHub published it at 2026-12-16 21:35:46 UTC with both `draft` and `prerelease` false. The [ref](https://api.github.com/repos/tailscale/tailscale/git/ref/tags/v1.106.7) resolves through an [annotated tag](https://api.github.com/repos/tailscale/tailscale/git/tags/6e0a772fa5d9d98389f6d118a464d6e7a571eb9d).

| Source | Commit | Measured GitHub tag archive SHA-256 |
| --- | --- | --- |
| [Baseline v1.104.7](https://api.github.com/repos/tailscale/tailscale/commits/v1.104.7) | `cbc74fe48ef1b1649f69a4d9a602319427e25102` | `fa1c922b33d0f6db6b073800d7a62fa84081323d247b21547c63a98ed7ecac14` |
| [Target archive](https://github.com/tailscale/tailscale/archive/refs/tags/v1.106.7.tar.gz) · [v1.106.7](https://github.com/tailscale/tailscale/commit/d2641f8fb86254fe12d145ff57e6846603ef0257) | `d2641f8fb86254fe12d145ff57e6846603ef0257` | `2d94275c1370e6cf1e759fb292ba2b9907cf96de53094b9af19b12ae52abc38e` |

The [builder](../../../../scripts/build_tailscale.py) applied all [45 transforms](../../../../tailscaled/transforms.json) to both archives. Sequential `git apply --no-index --check` and `git apply --no-index` succeeded for 01–09 on the baseline. The target first failed in 01 at `feature/taildrop/fileops_fs.go:21`. [Upstream](https://github.com/tailscale/tailscale/compare/v1.104.7...v1.106.7) changed the struct layout and moved to `os.OpenRoot`, removing per-path directory creation.

## Patch scope

Counts below come from sequential `--reject` diagnostics on a disposable copy. Earlier failures can affect later counts. Text matches still require semantic checks. Production preparation must stop at the first mismatch. Retain all [nine topics](../../../../tailscaled/patches/) and remove only redundant or obsolete hunks. Staying on the baseline defers upstream improvements. Prebuilt binaries lose Root module routing, CLI and update guarantees.

| Patch | Rejects | Decision and required checks |
| --- | ---: | --- |
| 01 paths and hostinfo | 3 | Keep Android paths, time zone and `hostinfo`. Apply Android directory policy at initialization and reopen. Drop obsolete `OpenWriter` and `Rename` directory edits. Preserve containment and test first unlock, recreation, collisions and escape rejection. |
| 02 netmon and netns | 0 | Keep `anet` and Linux `SO_MARK`. Check dual-stack enumeration, marks after handoff and startup without VPN callbacks. |
| 03 routing and iptables | 1 | Use `openIPTables` for IPv6 with upstream degradation on initialization failure. Check IPv4 without `ip6tables`, dual-stack rules, table 52, app bypass and cleanup. |
| 04 DNS and netstack | 1 | Combine cache generations with `expireIPCache` and `ErrNoFallback`. Keep Android resolver and netstack. Check missing fallback, late results across handoff and MagicDNS toggles. |
| 05 SSH and osuser | 0 | Keep Android user, group and child process handling. Check known and unknown UIDs, SSH disabled and authorized test sessions. |
| 06 disable self-update | 0 | Keep Android `NewUpdater` rejection per [ADR 0001](../../../adr/0001-source-built-patch-driven-tailscaled-port.md). Check message, nonzero exit and unchanged binary digest. |
| 07 TailDroid extension | 1 | Reuse upstream shutdown locking and `setMgrLocked(nil)`. Set `closed = true` under the lock to prevent manager recreation. Check concurrent reload and shutdown, LocalAPI, direct and staged transfers and one Binder notification per file through `/system/bin/content` to `:push`. |
| 08 mobile sleep and handoff | 6 | Adapt `ipnext`, `ipnlocal`, `netcheck`, tests and `tstun` to `tun.WithQueues`, `QueuesOf` and `CanServeDERP`. Keep Android single-queue RTNL events and bounded probes, preserving upstream multiqueue elsewhere. Check packet I/O, close, idle without periodic polling and handoff recovery. |
| 09 DNS, portal, tethering and 464XLAT | 9 | Replay after 04 and 08. Preserve `resolver.Response` mapping, query limits and Wi-Fi binding through `ControlContext`. Check backend, cache and probe interactions, Exit Node DoH, tethering exclusions, concurrent portal and cellular, `192.0.0.4/32` filtering, bidirectional MSS and stale mapping invalidation. |

## Build and compatibility boundaries

- Both modules require Go `1.27.4`. The [target](https://github.com/tailscale/tailscale/blob/v1.106.7/go.mod) updates `wireguard-go` from `9e0ab45c16ca` to `5d2f71d36889` and `go.toolchain.rev` from `1635316a95598e9fe1bff7267604daa94aa1c8ec` to `ee691292343f9e120054d09de48b27f42af2af6c`. Keep direct Go builds, [CI](../../../../.github/workflows/ci.yml) and [release](../../../../.github/workflows/release.yml) at `1.27.4` with `GOTOOLCHAIN=auto`. Record the actual compiler. Local `go1.27.5-X:nodwarf5` alone cannot verify CI parity.
- Preserve `GOWORK=off`, empty `GOFLAGS`, `BieHDC/anet` replacement and feature trimming. Confirm `cli` via `cmd/featuretags` and one `GOOS=android GOARCH=arm64 CGO_ENABLED=0` multicall binary. Check CLI symlink, Unix socket, `taildroid-ctl`, LocalAPI fields and Binder calls. Avoid JNI, NDK and `VpnService` dependencies.
- Device naming policy belongs to its separate proposal. [PeerStatus](https://github.com/tailscale/tailscale/blob/v1.106.7/ipn/ipnstate/ipnstate.go) retains `HostName` and `DNSName`, [populated](https://github.com/tailscale/tailscale/blob/v1.106.7/ipn/ipnlocal/local.go) from `hostinfo.Hostname()` and `p.Name()`. Keep 01's manufacturer/model fallback for empty, `node` or `localhost` names, the 63-byte limit and custom names. Keep [Companion app](../../../../app/src/main/java/moe/kmou424/taildroid/core/TailscaleClient.kt) precedence `HostName` → `DNSName` without trailing dots → `ID`. Use stable IDs for identity. Preserve any separately approved naming changes integrated first. Test old and new `Self` and `Peer` samples with duplicate names, missing fields, distinct DNS names and extra fields.
- Traditional Chinese resources belong to their separate proposal. Preserve versions, hostnames, CLI arguments and JSON keys. After integration check status parsing, version and Taildrop notifications under that locale without deriving runtime state from localized strings.
- Pin only v1.106.7. Seek a separate decision with rollback impact if a new toolchain, bridge dependency or state migration proves necessary.

## Acceptance and rollback

- [x] Update all five [manifest](../../../../tailscaled/manifest.json) inputs, [pin assertions](../../../../scripts/test_build_tailscale.py) and [architecture](../../../design/architecture.md). Retain baseline fixtures. Run `just test-scripts`. Bad digest, missing or ambiguous transforms, corrupted patch context and stale fingerprints must fail without reuse of invalid artifacts.
- [x] Run `python3 scripts/build_tailscale.py fetch` and `python3 scripts/build_tailscale.py prepare` from clean inputs. Verify digest, 45 transforms, strict 01–09 order, pinned `anet` and repeatability. Remove transforms only with evidence of upstream equivalence.
- [x] In `build/tailscale-src` run `GOWORK=off GOFLAGS='' go test ./feature/taildrop ./feature/taildroid ./net/dnscache ./net/dns ./net/netcheck ./net/captivedetection ./net/netmon ./net/tstun`. At repository root run `just tailscale` and `go version -m build/tailscale/tailscaled`. Verify architecture, CGO, dependencies and `build/tailscale/metadata.json` commit, fingerprint, digest and `1.106.7-td2641f8fb`.
- [ ] Run `just test-app`, `just test-ctl` and `just verify debug` for status compatibility, CLI lifecycle, Unified release package signing and 16 KB alignment. Before release run `just verify release` in a signing environment. Publication is out of scope.
- [ ] On an authorized rooted ARM64 test device, check upgrade and cold start. As root in `/data/adb/modules/taildroid/bin`, run `./tailscale version`, `./tailscale --socket=/data/adb/taildroid/run/tailscaled.sock status --json`, `./taildroid-ctl status --json` and `./taildroid-ctl doctor --json`. Verify login, node ID, configuration, version and socket, all matrix scenarios and Companion app integration.
- [ ] Stop services before upgrade and keep the old package, configuration and state protected locally on the test device. Never log keys or upload raw state. Stop delivery on any replay, build, compatibility or device failure. Restore the baseline manifest, transforms, patches and assertions together and rerun `just tailscale` and `just verify debug`. Recover with an installable same-signer package containing the previous core, rebuilding with an allowed version code if necessary. If state is incompatible, stop services and restore the same device's snapshot. Recheck identity, connectivity, routing, DNS and Taildrop without clearing user data.

## Progress

2026-12-18 — Local verification only. Release signing is pending because this checkout has no release signing configuration. Physical device, account, locale integration and on-device rollback checks remain open. No deployment or publication was performed.

- The upstream Taildrop symlink test now supplies the sender argument and passes with the original confinement checks. Non-Android portal detection retains upstream host-and-port endpoints. Android keeps literal addresses and per-request interface binding. A late failed dial cannot expire an answer from a newer uplink generation.
- Clean preparation applied 45 transforms and 01–09 in order with matching input fingerprints on repeat. A deliberately damaged patch failed at the strict check and preserved the previous prepared marker. The original 02, 05 and 06 applied unchanged.
- The eight listed Go packages passed on Linux with Go 1.27.5, as did the androiddns and portlist packages and selected tests in ipnlocal, netcheckhook, portmapper, resolver, magicsock, controlclient, osrouter and tailscaled. Go 1.27.4 cross-compiled Android ARM64 test binaries for tstun, dnscache, dns, taildrop, taildroid, captivedetection and netcheck. Cross-compilation does not verify runtime behavior.
- `just test-scripts` (82), `just test-ctl` (59), `just test-app` (229 JVM tests and ktlint), `GOTOOLCHAIN=go1.27.4 just tailscale` and `RUSTUP_TOOLCHAIN=1.100.0 GOTOOLCHAIN=go1.27.4 just verify debug` passed. The pinned Rust installation supplied the musl target missing from the default installation. The signed debug package passed alignment and payload audit. Its daemon matched the standalone SHA-256 `f7d4b9032dd9524d6d252deef33dcd5ec07bc90455414ddd3c38589faa871a14`. Build information confirmed the pinned commit stamp, Android ARM64, CGO disabled, CLI feature, wireguard-go revision and anet replacement.
