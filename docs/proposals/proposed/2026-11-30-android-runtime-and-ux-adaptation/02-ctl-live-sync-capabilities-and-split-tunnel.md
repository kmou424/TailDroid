# Sub-Proposal 02: Rust `taildroid-ctl` Live Sync, Capability Probing, and Exit-Node Split Tunneling

Parent proposal: `2026-11-30-android-runtime-and-ux-adaptation` (Wave 2; depends on Wave 1 LocalAPI contract)

## Scope

Extend the static Rust binary under `ctl/` (keeping zero heavy crate bloat and 16 KB static `musl` ELF compliance):

1. **Zero-restart LocalAPI live sync (`ctl/src/localapi.rs`):**
   - Implement a tiny synchronous HTTP/1.1 client over `std::os::unix::net::UnixStream` targeting `rt.socket()` (`/data/adb/taildroid/run/tailscaled.sock`) with short connect/read timeouts (2 s).
   - In `config set TAILDROP_AUTO_RECEIVE` / `TAILDROP_DIR`: when `tailscaled` is running, send `POST /localapi/v0/taildroid/taildrop` with the new effective `directFileRoot` (`""` when disabled). On HTTP 200, skip daemon restart completely! Only fall back to `stop_daemon` + `start_daemon` if the endpoint returns 404/unsupported (e.g., older `tailscaled`).
   - In `status --json`: read `taildropAutoReceiveRunning` from `GET /localapi/v0/taildroid/runtime` when `socketReady` is true (falling back to `/proc/<pid>/environ` if unavailable), so live hot-toggled state is always reflected accurately even though `/proc/<pid>/environ` stays immutable from process start.
2. **Structured Capability Probing (`ctl/src/report.rs`):**
   - Add a `capabilities` object to `status --json`:
     ```json
     "capabilities": {
       "kernelTun": true,
       "kernelWireGuard": true,
       "uidSplitTunnel": true,
       "liveHotReload": true,
       "ipv6Global": true,
       "socketKeepaliveOffload": { "wifiSlots": 3, "cellularSlots": 1 }
     }
     ```
   - Probe mechanisms (strictly read-only, bounded latency, cached where static like `CONFIG_WIREGUARD` / `uidrange` kernel support):
     - `kernelTun`: `/dev/net/tun` char device check.
     - `kernelWireGuard`: `/sys/module/wireguard` or `/proc/config.gz` (`CONFIG_WIREGUARD=y|m`).
     - `uidSplitTunnel`: verify kernel `ip rule` supports `uidrange` (and `goto` if used) via netlink or single non-mutating probe.
     - `liveHotReload`: true when `GET /localapi/v0/taildroid/runtime` responds 200 (or `false` when daemon stopped/older).
     - `ipv6Global`: inspect `/proc/net/if_inet6` for non-link-local, non-loopback, non-ULA (`2000::/3`) addresses on non-`tailscale0` interfaces.
     - `socketKeepaliveOffload`: optional/cached parse (or `null` when unavailable) laying the readiness seam for the follow-up Wake Enhancer proposal without blocking `status --json` latency (must keep `status --json` under ~20 ms warm).
3. **Exit-Node-scoped Per-App Split Tunneling (`ctl/src/split_tunnel.rs` + `ctl/src/config.rs`):**
   - Add two validated `runtime.conf` keys:
     - `APP_SPLIT_MODE`: `off` | `exclude` | `include` (default `off`).
     - `APP_SPLIT_PACKAGES`: comma-separated validated Android package names (`[a-zA-Z0-9._]+`, max bounded length, no shell metacharacters, empty by default).
   - Resolve package names to Android UIDs by parsing `/data/system/packages.list` directly in Rust (supporting multi-user offset or user 0 UIDs cleanly without shelling out to slow `pm list packages`).
   - Reconcile Exit-Node bypass policy rules live via `/system/bin/ip` (or Linux netlink `RTM_NEWRULE`/`RTM_DELRULE`) **without restarting `tailscaled`**:
     - Priority band **`18000`** (strictly after `12500` `androidTailnetPriority` so `100.64.0.0/10`, `fd7a:115c:a1e0::/48`, and `100.100.100.100` MagicDNS ALWAYS stay routed through Tailscale, and strictly before `18500` `androidFallbackPriority` where Exit Node default routes live).
     - In `exclude` mode: add IPv4 & IPv6 `pref 18000 uidrange <uid>-<uid> goto 19000` (jumping cleanly past `18500` directly to Android `netd`'s `19000–31000` rules so Wi-Fi ↔ 5G switches follow automatically without rule rewrites; if a kernel lacks `FRA_GOTO`, fall back to looking up the active physical `netd` table).
     - In `include` mode: add `pref 18000 uidrange <uid>-<uid> lookup 52` (or bypass all non-included UID ranges `[0..u-1]`, `[u+1..max]` via `pref 18000 uidrange ... goto 19000` — single-band complement ranges keep `18500` untouched in `tailscaled`!). Using sorted complement `uidrange` `goto 19000` spans means `tailscaled`'s `18500` rule needs ZERO edits!
     - Reconcile automatically on `taildroid-ctl start`, `config set APP_SPLIT_MODE`, `config set APP_SPLIT_PACKAGES`, and clean up all `pref 18000` rules on `taildroid-ctl stop`.
   - Expose `taildroid-ctl split-tunnel sync` (idempotent manual reconcile) and report active split rule count / applied mode in `status --json`.

## Inputs

- Wave 1 `/localapi/v0/taildroid/runtime` and `/localapi/v0/taildroid/taildrop` endpoints
- Existing `ctl/src/` crate and `scripts/test_build_scripts.py`
- `03-android-routing-and-iptables.patch` priority layout (`12500`, `13001`, `13002`, `18500`, `19000–31000`)

## Non-Goals

- Controlling non-Exit-Node Tailnet traffic (`100.64.0.0/10` / MagicDNS) — all apps keep Tailnet access by design
- Modifying Companion app Kotlin code (owned by Wave 3)
- Adding heavy external Rust dependencies (no `reqwest`/`tokio`/`serde`; preserve ~500–600 KB static binary footprint)

## Done Condition

- `cargo fmt --check`, `cargo clippy --all-targets --target aarch64-unknown-linux-musl -- -D warnings`, and `cargo test` pass, covering:
  - Unix-socket LocalAPI client (mock `UnixListener` testing 200 live reload, 404 fallback, and live status reading).
  - `/data/system/packages.list` parser & complement `uidrange` span builder for `off`, `exclude`, and `include` modes (edge cases: empty list, adjacent UIDs, UID 0, duplicate/missing packages).
  - `capabilities` JSON schema and serialization.
- `python3 scripts/build_ctl.py all` produces a verified static 16 KB-aligned AArch64 ELF64 binary; `scripts/test_build_scripts.py` passes.
- Warm `taildroid-ctl status --json` latency on `emulator-5580` remains < 25 ms.
