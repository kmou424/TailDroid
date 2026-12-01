# Always-On `tailscaled` Idle Wakeup Attribution and Android Mobile Network Audit (`v1.104.7`)

Date: 2026-12-02
Status: Frozen research report
Related prior reports: [`2026-12-02-pandora-s2idle-and-wake-validation.md`](2026-12-02-pandora-s2idle-and-wake-validation.md), [`2026-11-26-tailscale-android-sleep-and-wake-on-connect.md`](2026-11-26-tailscale-android-sleep-and-wake-on-connect.md)

## Research Question

After confirming that stopping `tailscaled` for external-broker `TcpSocketKeepalive` standby (`Option D`) drops the Tailscale Admin Panel `Online` state (disconnecting `controlplane` `MapSession`) and requires a custom silent TCP broker, how can `TailDroid` maximize Android `s2idle` deep sleep, weak-network resilience, and mobile handoff reliability **directly inside `tailscaled` and `taildroid-ctl`** while preserving continuous `Online` status, zero self-hosted broker dependency, immediate reachability (`ssh` / `tailscale ping` / `Taildrop`), and intact core features (including Wi-Fi `portmapper` and Services reporting)?

## Sources and Read Dates

- Live 5-minute unplugged attribution pass on physical `pandora` (`SM8850`, Android 17, kernel `6.12.69`, `TailDroid 0.1.0 (1041)`, `mihomo` paused, `deviceidle force-idle`, zero-polling `CLOCK_BOOTTIME_ALARM` runner + isolated `ftrace` instance + `tailscale debug metrics` + `ss -tinp` + `/proc/<pid>` + `tailscaled.log` deltas), collected `2026-12-02 02:30–02:35 (+08:00)`.
- Prepared upstream Tailscale `v1.104.7` Android source tree (`build/tailscale-src/`), pinned `wireguard-go@9e0ab45c16ca`, Go `1.27.4` Linux ARM64 runtime, `tailscaled/patches/*.patch`, `tailscaled/transforms.json`, `tailscaled/manifest.json`, and `ctl/src/`, audited `2026-12-02` across two independent read-only deep source audits (456 total source inspections).

## 1. Live 5-Minute Unplugged Attribution on `pandora`

With `tailscaled` (PID `1217`) continuously `Online` on Wi-Fi (`192.168.8.36`, Control Plane `192.200.0.113:80`, custom DERP 900 `47.108.54.87:1206`), `usb/online == 0` at both `T0` and `T1`:

- **Suspend residency:** `wall = 303.3 s`, `s2idle = 212.1 s` (**`69.9%`**), `awake = 91.2 s`, `suspend_stats/success = +90` (`17.8/min`), `suspend_stats/fail = +49` (`last_failed_dev = alarmtimer.2.auto`).
- **TCP socket activity (`ss -tinp` delta `T0 -> T1`):**
  - Control Plane (`192.200.0.113:80`): `segs_in = +10` (`data_segs_in = +9`, matching `controlclient_map_response_keepalive = +6`), `data_segs_out = +2` (1 lite map update after `netcheck`).
  - Home DERP 900 (`47.108.54.87:1206`): `segs_in = +10` (`data_segs_in = +10`), `data_segs_out = +0`.
- **Primary external traffic burst (`tailscale debug metrics` + `tailscaled.log` delta):**
  - LAN peer `pve` (`100.88.16.2`, `[cdl7q]`) initiated 2 `CallMeMaybe` + WireGuard handshakes (`02:30:36`, `02:32:44`), triggering **160 UDP Disco packets** (`magicsock_disco_send_udp = +81`, `magicsock_disco_recv_udp = +79`: `44` recv ping / `44` sent pong / `37` sent ping / `35` recv pong), `2` `magicsock_restun_calls`, `2` `netcheck_report`, `4` `netcheck_stun_send_ipv4`, and `1` `controlclient_map_requests_lite`.
  - Both `netcheck` runs logged `netcheck.runProbe: named node "VnetLink" has no v6 address` and took **8 s** (`02:31:07 -> 02:31:15`) and **16 s** (`02:32:15 -> 02:32:31`) to complete.
  - `portmap_*` counters changed by **`0`** during the 5-minute window.
- **Process wakeup profile (`ftrace` `sched_wakeup` filtered to `comm == "tailscaled"` + `/proc/1217`):**
  - `2,995` total thread wakeups across `144` distinct wake episodes (`>250 ms` apart) during `91.2 s` of AP awake time (`syscr +239`, `syscw +213`, `voluntary_ctxt_switches +153`).
  - `22` episode gaps landed directly at **`~1.0 s`** (`0.85–1.15 s`), and `108` episodes were triggered by `binder:1168_4` (`/system/bin/hw/android.system.suspend-service` freeze/thaw cycles), directly matching the two 1 Hz local polling loops identified in source below.

## 2. Idle Wakeup & Sleep Audit Findings (Source-Verified)

### Already Handled by Existing TailDroid Android Port (Do Not Duplicate)

- `tailscaled/manifest.json:14–19` and `tailscaled/transforms.json:23–28,46` already strip `logtail`/`netlog`/`usermetrics`, default `--no-logs-no-support=true`, swap Android `netmon` from `pollingMon` to Linux RTNL netlink (`net/netmon/netmon_linux.go`), and disable Android wall-clock polling (`net/netmon/netmon.go:721–726`).
- Upstream `net/netknob/netknob.go:12–26` already disables TCP `KeepAlive=-1` on Android main-path `netns` dialers (DERP and Control Plane).
- `util/cloudinfo/cloudinfo_nocloud.go:4–24` compiles to a no-op on Android (zero AWS/GCP/Azure IMDS probes). `net/speedtest` runs only in `cmd/speedtest`.

### Confirmed Idle Polling Loops to Optimize (Preserve Features, Fix Trigger Logic)

1. **`feature/portlist` 1 Hz empty poll (`feature/portlist/portlist.go:70–86,111–148`, `portlist/portlist_linux.go:27–34,85–107`):**
   - On Android, `portlist.PollInterval()` is **1 second**. Even when `CollectServices` is disabled (default) or `ShieldsUp` is enabled, the poller goroutine keeps a 1-second ticker running permanently just to re-check a boolean (acknowledged by an upstream `TODO` at `feature/portlist/portlist.go:132–140`). When scanning is active, Android also bypasses the `inet-diag` fast path and scans `/proc/net/*`.
   - **Fix:** Make `portlist` event-driven on `CollectServices` / `ShieldsUp` changes — keep the ticker stopped while disabled and start it only when service collection is actually active (preserving 100% of Services reporting functionality while dropping idle polling to 0 Hz).
2. **`wireguard-go` 1 Hz zero-byte TUN write (`wireguard-go@9e0ab45c16ca/tun/tun_linux.go:118–164,227–250,665–677,757–778`):**
   - `tun.CreateTUN` runs both an RTNL listener and `routineHackListener`, which performs a zero-length `write()` on the `tailscale0` TUN FD **every 1 second** solely to detect link up/down across Linux network namespaces.
   - **Fix:** Add an explicit, same-netns event-driven mode using initial link-state snapshot plus RTNL up/down/MTU events (with safe resync on RTNL overflow and preserving `hackListenerClosed` shutdown coordination), keeping cross-netns fallback untouched.

### Refuted Sleep Paths (Do Not Pursue)

- **`OmitPeers` / `ReadOnly` / `Stream:false` / `KeepAlive:false` on `MapSession`:** Refuted (`tailcfg/tailcfg.go:1427–1527`, `control/controlclient/direct.go:1221–1365`). `OmitPeers:true, Stream:false` is a one-shot lite endpoint upload, not an `Online`-only delta filter; `KeepAlive:false` risks tripping the 120 s client read watchdog.
- **`TcpSocketKeepalive` offload on `Home DERP` or `MapSession`:** Refuted (`derp/derpserver/derpserver.go:1237,2635–2690`, `derp/derp_client.go:478–541`). Unmodified DERP servers unconditionally transmit `FrameKeepAlive` every `60–65 s`, and `MapSession` transmits periodic `MapResponse{KeepAlive:true}`; hardware TCP offload exits on any inbound payload (`TCP_REPAIR` also forbids concurrent `read()`).
- **`SIGSTOP` / `cgroup.freeze` pulsing:** Refuted. Cannot prevent radio RX wakeups from server frames, stalls inbound first packets, and races with 120 s client deadlines and DERP write timeouts.
- **Unconditionally disabling `portmapper` or `TS_DISABLE_UPNP=true` alone:** `portmapper` remains valuable on Wi-Fi routers (UPnP/NAT-PMP/PCP for direct P2P), and `TS_DISABLE_UPNP=true` alone does not block SSDP in `Probe()` (`net/portmapper/upnp.go:460–475`). Optimize its per-uplink gating and caching instead of removing the feature.

## 3. Android Mobile Network, Weak-Network & Platform Audit Findings (Source-Verified)

### High Priority — Network Handoff, Weak-Network Stalls & Core Correctness

1. **Android default-network handoff blind spot (`net/netmon/interfaces_linux.go:129–235`, `netmon_linux.go:59–69,227–250`, `state.go:541–627`):**
   - `DefaultRouteInterface()` reads `/proc/net/route` first match or RTNL gateway-bearing routes without evaluating Android `ip rule` tables, ignoring IPv6 and gateway-less `dev` default routes. Meanwhile `netmon_linux.go` subscribes only to IPv4 rule groups and ignores `RTM_NEWRULE`. When both `wlan0` and `rmnet_data*` hold IPs and `netd` switches active default routing, `tailscaled` can miss the switch completely — leaving `MapSession`, DERP, UDP endpoints, and DNS bound to the old network until the 120 s watchdog/read deadline expires.
2. **`SO_MARK` bypass silently skipped on unreliable route guess (`net/netns/netns_linux.go:56–75,94–141`, `02-android-netmon-and-netns.patch:89–95`):**
   - On every non-loopback socket creation, `RawConn.Control` calls `DefaultRouteInterface()` and silently omits `SO_MARK` (`0x10020000`) on failure, allowing control/DERP sockets to get captured by table 52 Exit Node or DNS rules, while repeating route lookups on every socket during bursts/cold boot.
3. **Synchronous DNS reconfiguration blocks UDP `Rebind` and DERP recovery (`wgengine/userspace.go:1155–1224`, `net/dns/manager_android.go:117–163`, `feature/taildroid/ext.go:70–75,116–159`, `magicsock.go:926–936,1045–1049`):**
   - `linkChange` synchronously runs Android DNS refresh (up to two sequential 3 s `dumpsys` calls plus iptables) before `SetNetworkUp` / `Rebind` / `ReSTUN`, compounded by a second `RecompileDNSConfig` listener in `feature/taildroid/ext.go`. Separately, `updateNetInfo` collapses "IPv4 not probed", "no IPv4 DNS target", and "IPv4 socket send error" into `noV4Send`, triggering spurious `Rebind` loops.
4. **Silent drop recovery gaps on Control Plane and DERP (`net/tsdial/tsdial.go:296–346,539–575`, `wgengine/magicsock/derp.go:558–593,905–949`, `magicsock.go:2755–2772,3880–3914`):**
   - DERP does not share `tsdial.SystemDial` connection tracking, and its 3 s post-rebind DERP Ping is skipped whenever IPv4 UDP `Rebind` fails or the guessed default interface has no IP.
5. **`netcheck` stalls (8–16 s observed on `pandora`) and weak-network Disco fanout (`net/netcheck/netcheck.go:57–83,455–580,924–1062,1585–1754`, `magicsock/endpoint.go:1376–1461`, `endpoint_tracker.go:107–147`):**
   - When `nodeAddrPort` hits `"has no v6 address"` (e.g., `VnetLink`), `runProbe` returns without advancing probe-set completion, stalling until STUN timeout; `PortMapper.Probe(context.Background())` blocks in an unbounded `Wait()`, and Portal/DNS hooks can exceed the 5 s `GetReport` budget.
   - Across handoffs, `endpoint_tracker` retains old public endpoints for `5m10s`, and `CallMeMaybe` resets `lastPing` across all candidates (contributing to the 160-packet Disco burst observed on `pandora`).

### High Priority — Android DNS, Captive Portal, Exit Node, Tethering & 464XLAT

6. **Upstream DNS discovery singleflight & cache gaps (`net/dns/manager_android.go:41–100,117–163`, `cmd/tailscaled/resolver_android.go:28–68`):**
   - No singleflight on 5 s cache misses; `getprop` reuses an exhausted context after two sequential `dumpsys` calls; `dnsproxyd` availability is probed only once at init; DNS refresh clears only global `dnscache` (leaving private `UseLastGood` caches in `netcheck`/`controlclient` stale); racing direct UDP DNS accepts `SERVFAIL`/`REFUSED` as winning answers.
7. **Android Exit Node PeerAPI DoH bypasses Android resolver patch (`ipn/ipnlocal/peerapi.go:886`, `net/dns/resolver/tsdns.go:474–496,545–658`):**
   - Passes `nil` on Android, creating a bare `new(net.Resolver)` that ignores `net.DefaultResolver.Dial` and fails on static Android builds without `/etc/resolv.conf`.
8. **Kernel MagicDNS, Captive Portal & Tethering scope leaks (`net/dns/manager_android.go:207–285`, `netstack.go:862–906`, `net/captivedetection/rawconn.go:4–18`, `router_linux.go:1698–1789`, `iptables_runner.go:252–283,405–424`):**
   - `PREROUTING` UDP/TCP 53 DNAT does not exclude tethering interfaces (`ap0`/`wlan1`/`rndis0`) and ignores Android `netId`/explicit network binding; non-service-IP UDP 53 entering TUN is intercepted in userspace regardless of `DNS_MODE`.
   - TailDroid's `captivedetection` interface bind is a no-op on Android and fails to exclude `v4-rmnet*`/`ap0`/`rndis0`; its 200 ms `netcheck` hook cannot cancel in-flight probes on `stop()`.
   - Subnet/Exit Node forwarding (`13001`/`13002`) relies on `androidDefaultNetdTable` guessing and delete-before-add updates; Android `nat/ts-postrouting` uses `-i <tun>` in `POSTROUTING` and unconditional `-o <tun> -j MASQUERADE` inside `AddBase`, conflicting with `--snat-subnet-routes=false`.
9. **5G / 464XLAT MTU & candidate hygiene (`net/tstun/mtu.go:77–160`, `03-android-routing-and-iptables.patch:187–200`, `net/netmon/state.go:60–144`):**
   - Default `tailscale0` MTU is `1280` with one-way `mangle/PREROUTING -i <tun> --set-mss 1200` (not bidirectional or path-aware); CLAT `192.0.0.4/32` is advertised as a local IPv4 endpoint candidate (keep outbound IPv4-via-CLAT, stop advertising `192.0.0.4/32` as a peer-reachable LAN candidate).

### Medium / Low Priority — Portmapper Hygiene, Cold Boot / Direct Boot & Resources

10. **`portmapper` uplink-aware caching (`net/portmapper/portmapper.go:321–346,482–519,896–981`, `interfaces_linux.go:42–126`):**
    - First `/proc/net/route` read error permanently locks out gateway discovery for the process lifetime; negative probe results are not cached per uplink generation; cellular point-to-point links have no explicit LAN-gateway gate. Preserve full Wi-Fi UPnP/NAT-PMP/PCP while gating non-LAN cellular links and binding mappings to uplink generation.
11. **Cold boot, supervisor recovery & Direct Boot (`ctl/src/supervise.rs:104–170,273–340`, `ctl/src/daemon.rs:111–249`, `ipn/store/stores.go:157–222`):**
    - `sys.boot_completed` wait gives up permanently after 180 s; child reaper does not perform bounded backoff restart when `daemon.wanted=running`; Direct Boot `/sdcard/Download/Taildrop` unwritability fails silently until receive time; `stateEncrypted()` unconditionally reports `true` on Android despite plain `0600` JSON storage; minor desktop leftovers (`mwan3` check, IPv6 NAT `modprobe`, unbounded `hostinfo` `getprop`, unused `Kernel WireGuard` / `Hardware SocketKeepalive` probes in `ctl/src/report.rs`).
12. **Memory/buffer & offload calibration (`magicsock.go:3322–3328,3526–3535`, `wgcfg/mem_notios.go:14–42`, `netstack_tcpbuf_default.go:11–19`):**
    - `magicsock` requests `7 MiB` UDP socket buffers (kernel ceiling, not pre-allocated Go heap) and `netstack` uses `8 MiB / 6 MiB` TCP buffers, while `GOOS=android` forces `BatchSize=1` and skips Linux TUN GRO/offload controls. Measure real `smaps`/PSS/throughput/drop rates before tuning.

## Architectural Decision

- **Discard external-broker `Option D` (`WAKE_MODE=tcp-offload`) as primary path:** Stopping `tailscaled` drops Tailscale Admin Panel `Online` status and requires an external silent TCP broker — unacceptable for the primary TailDroid experience.
- **Remove orphaned hardware capability probes:** Drop `Kernel WireGuard` and `Hardware SocketKeepalive` probes from `ctl/` and Companion `Device Capabilities` (eliminating extra `dumpsys connectivity` overhead when unknown).
- **Adopt 3-Wave Android Mobile Deep Adaptation:** Optimize `tailscaled` itself and `taildroid-ctl` for mobile sleep, instant Wi-Fi↔5G handoff, weak-network recovery, Android routing/DNS/Portal/Tethering/464XLAT correctness, and cold-boot resilience — preserving 100% of Tailscale's online status, Taildrop, SSH, direct P2P, and Wi-Fi `portmapper` capabilities.
