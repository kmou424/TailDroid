# Sub-Proposal 01: Non-Intrusive `feature/taildroid` Extension and Android Network Resilience

Parent proposal: `2026-11-30-android-runtime-and-ux-adaptation` (Wave 1)

## Scope

Add a dedicated topical patch (`tailscaled/patches/07-android-taildroid-extension.patch`) introducing `feature/taildroid` as a self-contained Tailscale `ipnext.Extension` on `GOOS=android`, plus targeted Android roaming/DNS resilience hardening in `tailscaled/patches/03-android-routing-and-iptables.patch` and `04-android-dns-and-netstack.patch`:

1. **`feature/taildroid` extension registration:**
   - Register via `ipnext.RegisterExtension("taildroid", newExtension)` and import `_ "tailscale.com/feature/taildroid"` in `cmd/tailscaled/tailscaled.go` under `android` build tag.
   - Register root-scoped LocalAPI handlers under `/localapi/v0/taildroid/`:
     - `GET /localapi/v0/taildroid/runtime`: returns live extension state (`directFileRoot`, `directFileModeActive`, `backendState`, `tailscaleIPs`, `extensionVersion`).
     - `POST /localapi/v0/taildroid/taildrop`: accepts JSON `{"directFileRoot": "<path-or-empty>"}` and invokes a new thread-safe `ReloadDirectFileRoot(root string) error` method on `feature/taildrop.Extension` (holding `e.mu`, updating `e.directFileRoot`, and rebuilding `e.mgr` via `setMgrLocked` when the current profile is active). Rejects non-empty paths outside `/sdcard/` or `/storage/emulated/0/` or containing traversal segments.
2. **Edge-triggered `module.prop` live status sync:**
   - Hook `h.Hooks().BackendStateChange` and `h.Hooks().OnSelfChange` inside `feature/taildroid`.
   - Derive a concise status tag:
     - `ipn.Running` with primary IPv4 (or IPv6 fallback): `[Active | 100.x.y.z]`
     - `ipn.NeedsLogin`: `[Needs Login]`
     - `ipn.Starting`: `[Starting]`
     - `ipn.Stopped` / `ipn.NoState` / shutdown: `[Stopped]`
   - Deduplicate against the last written tag and atomically replace `description=` in `${TAILDROID_MODDIR:-/data/adb/modules/taildroid}/module.prop` (`0644`), stripping any previous `[...]` prefix (`[Running]`, `[Stopped]`, `[Active | ...]`, `[Needs Login]`, `[Starting]`). Never poll.
3. **Event-driven `DirectFileMode` file-received hook:**
   - Add an optional `SetDirectFileReceivedHook(fn func(finalPath string))` on `feature/taildrop.Extension` invoked right after `fileOps.Rename(partialPath, baseName)` succeeds in `DirectFileMode` (`feature/taildrop/send.go:156-163`).
   - Inside `feature/taildroid`, dispatch a non-blocking, bounded goroutine executing `/system/bin/am broadcast --user 0 --include-stopped-packages -n moe.kmou424.taildroid/.transfer.TaildropReceivedReceiver -a moe.kmou424.taildroid.ACTION_TAILDROP_RECEIVED --es path <finalPath>`. Errors are logged at debug/info level and never fail the Taildrop transfer.
4. **Wi-Fi ↔ 5G and Doze network-handoff resilience:**
   - Audit `net/dns/manager_android.go` (`04-android-dns-and-netstack.patch`) and `wgengine/router/osrouter/router_linux.go` (`03-android-routing-and-iptables.patch`).
   - Trigger Android upstream nameserver refresh and `dnscache.Get().FlushCaches()` on `netmon` major link changes so switching from Wi-Fi (`192.168.x.x` DNS) to 5G cellular immediately switches forwarders without stale DNS timeouts.
   - Verify `androidIPRules` and `syncAndroidExitRule` cleanly survive physical network table changes and rule deletion events.

## Inputs

- Existing topical patches `01` through `06` under `tailscaled/patches/`
- Upstream `feature/taildrop` (`ext.go`, `paths.go`, `send.go`) and `ipn/ipnext` / `ipn/localapi` in pinned `v1.104.7`
- `ADR-0001` (patch-driven source build) and `ADR-0002` (zero-polling lifecycle)

## Non-Goals

- Modifying upstream `tailscale` CLI flags or introducing non-Android platforms to `feature/taildroid`
- Implementing Wake Enhancer `s2idle` suspend/resume or `SocketKeepalive` offload (deferred to follow-up proposal)
- Changing `ctl/` or `app/` files (owned by Waves 2 and 3)

## Done Condition

- `python3 scripts/build_tailscale.py all` cleanly applies all patches and builds a 16 KB-aligned AArch64 `tailscaled` binary.
- Go unit tests cover `feature/taildroid` (`module.prop` atomic formatting/deduplication, `POST /localapi/v0/taildroid/taildrop` validation & live `ReloadDirectFileRoot`, and `DirectFileMode` received hook invocation) and `feature/taildrop` (`go test ./feature/taildrop/... ./feature/taildroid/...`).
- `scripts/test_build_tailscale.py` is updated for the new topical patch count and passes.
