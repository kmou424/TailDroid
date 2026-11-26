# Tailscale Android Deep Sleep and Kernel/Hardware Wake-on-Connect Feasibility

Date: 2026-11-26
Status: Frozen research report

## Research Question

How can a rooted Android device running `tailscaled` or WireGuard stay in deep sleep (`s2idle` / Suspend-to-RAM) when idle with zero periodic CPU wakeups, yet remain reachable for inbound external connections (for example remote SSH or wireless ADB)?

## Sources and Read Dates

- Local repository `tailscaled-reborn` (`v1.104.7-android`, upstream commit `cbc74fe48ef1b1649f69a4d9a602319427e25102`), read `2026-11-26`: `builder/build-binaries.sh`, `builder/port-android.sh`, `builder/patches/android-core.patch`, `service.sh`, `tailscale/scripts/start.sh`, `tailscale/scripts/keepalive.sh`, `tailscale/scripts/tailscaled.service`, `tailscale/scripts/tailscaled.receive`, `share-app/java/com/paras/tailbridge/MainActivity.java`, `share-app/java/com/paras/tailbridge/Root.java`.
- Go ARM64 Linux runtime source (`runtime/sys_linux_arm64.s`, `runtime/netpoll_epoll.go`), read `2026-11-26`.
- Tailscale DERP protocol constants (`tailscale/derp`: `const KeepAlive = 60 * time.Second`, `FrameKeepAlive`), read `2026-11-26`.
- AOSP Connectivity framework references (`ConnectivityManager.createSocketKeepalive`, `NattKeepalivePacketData`, `TcpKeepalivePacketData`, `KeepaliveTracker`, `TcpKeepaliveController`, `android.permission.PACKET_KEEPALIVE_OFFLOAD`), read `2026-11-26`.
- RFC 3948 §2.3 (*NAT-Keepalive Packet Format*, 1-byte `0xff` payload over UDP port `4500`), read `2026-11-26`.
- Live read-only probes on target device (`adb -d shell "su -c '...'"`), collected `2026-11-26`.

## On-Device Read-Only Evidence (`pandora` / `SM8850`)

All commands were executed read-only while connected over USB (USB wakelock active; unplugged `s2idle` dwell was not measured in this pass).

### Platform and Kernel Capabilities

- Device / SoC / Android / Kernel: `pandora`, `SM8850`, Android `17`, `6.12.69-android16-6-g43b5ab7e247d-abogki561813157-4k`.
- Kernel config (`/proc/config.gz`):
  - `CONFIG_IKCONFIG=y`
  - `CONFIG_SUSPEND=y`
  - `CONFIG_PM_SLEEP=y`
  - `CONFIG_WIREGUARD=y`
- `/sys/module/wireguard` directory exists (built-in kernel WireGuard driver is present).
- `/sys/power/mem_sleep`: `[s2idle] deep` (device targets `s2idle`).
- `/sys/power/suspend_stats/success`: `0` (expected while USB ADB cable holds wakelock).

### Host Firewall and Interface State

- `ip6tables -S fw_INPUT`: empty chain (`-N fw_INPUT` only).
- `ip6tables -S oem_in`: empty chain (`-N oem_in` only).
- `iptables -S fw_INPUT`: empty chain (`-N fw_INPUT` only).
- `ip6tables -S ts-input`: accepts `tailscale0`, loopback self-address, and the Tailscale UDP port.
- Global IPv6 addresses are assigned on both WLAN (`wlan0`, `<global-ipv6>/64` with stable-privacy and temporary addresses) and cellular (`rmnet_data4`, `<global-ipv6>/64`).
- `tailscale0` exposes `/sys/class/net/tailscale0/type == 65534` (`ARPHRD_NONE`) and `flags == 0x1091` (`IFF_UP | IFF_POINTOPOINT | IFF_NOARP | IFF_MULTICAST`).

### Radio Offload and Android Connectivity Services

- `dumpsys connectivity`:
  - `Supported Socket keepalives: [1, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0]` (`TRANSPORT_CELLULAR = 1` hardware slot, `TRANSPORT_WIFI = 3` hardware slots).
  - `Reserved Privileged keepalives: 2`
  - `Allowed Unprivileged keepalives per uid: 2`
  - `AutomaticOnOff enabled: true`
  - `KeepaliveStatsTracker enabled: true` (active durations observed in telemetry, proving system-level hardware offload is operational on this ROM/firmware).
- `dumpsys wifi`:
  - `CMD_CONFIG_ND_OFFLOAD` enabled on connection.
  - `CMD_SET_SUSPEND_OPT_ENABLED screen=off 1 1` and `mSuspendOptimizationsEnabled true`.
  - WLAN firmware handles IPv6 Neighbor Discovery offload and screen-off suspend optimization autonomously.
- `service list | grep -E "connectivity|ipsec|netd"`:
  - `connectivity` (`android.net.IConnectivityManager`)
  - `connectivity_native` (`android.net.connectivity.aidl.ConnectivityNative`)
  - `ipsec` (`android.net.IIpSecService`)
  - `netd` (`android.net.INetd`) and `android.system.net.netd.INetd/default`

## Analysis of Candidate Architectures

### Option A: Patching `tailscaled` Timers Alone

- **Why it is insufficient for deep sleep:**
  - `tailscaled`'s Go runtime uses `CLOCK_MONOTONIC` (`runtime/sys_linux_arm64.s`) and normal `epoll` timeouts (`runtime/netpoll_epoll.go`), which are not suspend wakeup alarms by themselves; however, once the AP is awake or woken by network RX, Go timers and probes (`netcheck`, STUN, disco, control map updates) add extra active work.
  - The hard external blocker is the **DERP server**: `derp` sends unidirectional `FrameKeepAlive` packets over the persistent TLS/TCP connection at `const KeepAlive = 60 * time.Second` (with jitter). Suppressing client-side timers does not stop the remote DERP server from transmitting encrypted frames every ~60 seconds. Each inbound packet wakes the WLAN/cellular radio RX path and the AP.
  - Disconnecting from the home DERP avoids those packets, but eliminates inbound DERP reachability during sleep.
- **Role in `taildroid`:** Still valuable for hygiene (reducing redundant probes, avoiding polling loops in wrapper scripts, supporting clean on-demand start/stop), but cannot replace an idle-zero-heartbeat wake path.

### Option B: Kernel WireGuard (`CONFIG_WIREGUARD=y`) + Direct Inbound IPv6 (Recommended Primary Experiment)

- **Mechanism:**
  - Configure a dedicated kernel WireGuard interface (`ip link add ... type wireguard` / netlink) with a fixed UDP listen port and `PersistentKeepalive = 0` on the phone.
  - When idle, the phone emits zero packets and runs zero userspace VPN daemons; the AP enters `s2idle`.
  - When an external peer initiates a connection to the phone's global IPv6 address and WireGuard port, the WLAN/cellular radio receives the inbound UDP packet, raises an RX interrupt to resume the AP, and Linux's in-kernel WireGuard decrypts the handshake and packet directly.
- **Confirmed advantages:**
  - Zero userspace daemon overhead while idle.
  - `CONFIG_WIREGUARD=y` is already compiled into the stock GKI kernel.
  - Host `ip6tables` does not block inbound IPv6; WLAN firmware supports `CMD_CONFIG_ND_OFFLOAD` so IPv6 NDP stays alive during screen-off.
- **Risks and unverified variables:**
  - Home broadband IPv6 routers may have stateful IPv6 firewalls unless the WireGuard UDP port is permitted.
  - Cellular carriers (e.g., China Mobile 5G) frequently apply stateful IPv6 firewalls at the UPF/gateway that drop unsolicited inbound packets once idle state expires.
  - Dynamic IPv6 prefixes/addresses change across networks and RA rotations, requiring an event-driven address update mechanism (e.g., lightweight DDNS push only on address change, never polling).
  - Pure kernel WireGuard is independent of Tailscale's control plane, DERP, and ACLs unless paired with an on-demand trigger that starts `tailscaled`.

### Option C: Kernel WireGuard + Android UDP 4500 NAT-T Keepalive Offload (Refuted)

- **Why this path fails under standard Android APIs:**
  - AOSP `NattKeepalivePacketData` strictly validates IPv4 addresses and destination port `4500` (`NattSocketKeepalive.NATT_PORT`), throwing `ERROR_INVALID_PORT` (`-22`) otherwise, and constructs a 1-byte `0xff` payload per RFC 3948 §2.3.
  - `ConnectivityManager.createSocketKeepalive` for NAT-T requires an `IpSecManager.UdpEncapsulationSocket`.
  - Linux kernel WireGuard creates and owns its own kernel UDP socket; it cannot share an `IpSecManager.UdpEncapsulationSocket` file descriptor. Opening a second UDP socket for offload would bind a different local port and refresh a different NAT mapping than WireGuard's active tunnel socket.

### Option D: Hardware-Offloaded TCP Wake Beacon (`SocketKeepalive`) -> On-Demand `tailscaled` / WireGuard (Recommended CGNAT Fallback)

- **Mechanism:**
  - The phone maintains a single established, **completely idle** TCP connection (zero application-layer heartbeat traffic) to a user-controlled always-on broker/VPS.
  - A privileged helper registers that TCP socket with `ConnectivityManager.createSocketKeepalive` (`TcpKeepalivePacketData`), offloading TCP ACK keepalives to WLAN (3 slots) or cellular modem (1 slot) firmware while the AP stays in `s2idle`.
  - When the user wants external access, the user authenticates to the broker; the broker writes a small authenticated wake frame on the idle TCP stream.
  - The radio RX interrupt wakes the AP; the helper validates the wake request (with anti-replay / timestamp checks), starts `tailscaled` (or brings up WireGuard), and tears it down after an idle timeout before re-arming the TCP offload beacon.
- **Unverified prerequisites requiring an isolated prototype:**
  - Confirming whether a root (`uid 0`) `app_process` helper or privileged companion component satisfies `android.permission.PACKET_KEEPALIVE_OFFLOAD` and receives `SocketKeepalive.Callback.onStarted()` on both Wi-Fi and cellular networks.
  - Measuring actual `suspend_stats/success` and `wakeup_count` while `onStarted()` is active to verify hardware offload does not trigger periodic AP resumes on vendor firmware.
  - Verifying teardown/re-arm behavior when real TCP payload arrives (`onStopped` / `AutomaticOnOff`) and across Wi-Fi <-> cellular handoffs.

## Recommended On-Device Validation Sequence

Execute strictly in order on an unplugged device with natural screen-off sleep (no active USB ADB polling during measurement windows):

1. **Baseline `s2idle` check:** Measure idle `suspend_stats/success` and `wakeup_count` with `tailscaled` stopped to establish the clean sleep baseline.
2. **Validate Option B primitive (radio RX wakeup on Wi-Fi IPv6, then cellular IPv6):** Send a single external UDP packet to a test port on the sleeping phone; verify AP resume timestamp, packet arrival, and cold/warm IPv6 NDP behavior.
3. **Validate Option B with kernel WireGuard:** Configure a kernel WireGuard peer with `PersistentKeepalive = 0`; measure first-packet handshake success rate, wake latency, and idle `s2idle` residency.
4. **Validate Option D primitive (for CGNAT environments):** Prototype a minimal TCP `SocketKeepalive` offload helper; verify `onStarted()`, zero periodic AP wakeups while idle, and immediate AP resume on a single broker-sent TCP byte before integrating on-demand `tailscaled` startup.
