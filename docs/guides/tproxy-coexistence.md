# Coexisting with Root TPROXY Proxy Cores (`mihomo` / `boxproxy`)

This guide explains how to run `TailDroid` alongside a Root TPROXY transparent proxy core (such as `mihomo` managed by `boxproxy` or similar Root modules) without `iptables` or DNS conflicts.

## Why Conflicts Normally Happen

1. **Port 53 DNS hijacking:** When `TailDroid` runs in `TUN_MODE=kernel` with `Accept DNS (MagicDNS)` enabled and `DNS_MODE=kernel`, `tailscaled` installs `iptables -t nat` `ts-android-dns` rules in `OUTPUT` that DNAT UDP/TCP port 53 traffic to `100.100.100.100`. That competes directly with a TPROXY module's own `NAT` DNS redirect (for example `mihomo` listening on `*:1053`).
2. **UDP port 53 Fake-IP + `gid 0` bypass asymmetry:** Many TPROXY wrappers (`boxproxy` / `mihomo`) redirect outbound UDP port 53 (`NAT_DNS_FORWARD`) for all processes except the proxy core's own GID, while simultaneously exempting `gid 0` (`root`, which `tailscaled` runs as) from TPROXY forwarding (`BOX_TP_OUT_APP`). If `mihomo` returns a Fake-IP (`198.18.0.0/15` or `2001:db8::/32`) for a Tailscale control server or custom DERP hostname, `tailscaled` dials that Fake-IP directly over the physical interface and times out. `TailDroid`'s Android resolver automatically retries over TCP port 53 when a UDP DNS reply contains only Fake-IP answers, and you should also add Tailscale control/DERP domains to `dns.fake-ip-filter` (`real-ip`) so UDP queries resolve cleanly on the first attempt.
3. **Routing and `fwmark` coexistence:**
   - `TailDroid` marks its own outbound traffic with `0x10000000/0x1e000000` and routes non-default Tailnet and subnet routes through `ip rule pref 12500 lookup 52 suppress_prefixlength 0`.
   - Typical TPROXY setups mark redirected traffic with a lower bit (for example `0x1000000/0x1000000`), which does not overlap `0x10000000/0x1e000000`, and bypass `gid 0` (so `tailscaled` running as root is not looped back into the proxy) as well as RFC 1918 and CGNAT (`100.64.0.0/10`) ranges.

## Recommended Setup A: `TUN` Data Plane + Decoupled MagicDNS (Best Performance & Battery)

Keep full kernel `tailscale0` data-plane routing (Tailnet IPs and advertised LAN/subnet routes work directly for all apps without proxy hops), while preventing `tailscaled` from touching port 53:

1. Open **Settings → Connection & Core → Core Settings**:
   - **Tailnet mode (`TUN_MODE`):** `TUN` (`kernel`)
   - **MagicDNS:**
     - **Option A1 (No MagicDNS needed — using your own DNS/domain names):** turn **MagicDNS** **Off**.
     - **Option A2 (Forward MagicDNS to `mihomo`):** turn **MagicDNS** **On**, set **MagicDNS mode (`DNS_MODE`)** to **Userspace** (`userspace`), and set **MagicDNS forwarder (`DNS_LISTEN`)** to an unused loopback port such as `127.0.0.1:1054` (choose a port that does not collide with `mihomo`'s own DNS listener, e.g. `1053`).
2. Tap **Save** and confirm **Save & restart**.
3. If using **Option A2**, point your Tailnet suffix in `mihomo`'s `dns.nameserver-policy` to the loopback forwarder:

```yaml
dns:
  nameserver-policy:
    '+.your-tailnet.ts.net':
      - '127.0.0.1:1054'
```

4. Ensure your TPROXY bypass rules do not hijack Tailnet or advertised subnet CIDRs (for example `100.64.0.0/10` or your custom Tailnet pool, plus advertised LAN CIDRs such as `192.168.0.0/16`) and bypass `gid 0` (`root`).
5. If your proxy core runs in `fake-ip` mode, add Tailscale control and DERP domains (including any custom DERP domain) to `dns.fake-ip-filter` (`real-ip` under `fake-ip-filter-mode: rule`, e.g. `DOMAIN-SUFFIX,tailscale.com,real-ip`, `DOMAIN-SUFFIX,tailscale.io,real-ip`, `DOMAIN-SUFFIX,ts.net,real-ip`, and your custom DERP suffix).

### What This Guarantees

- `tailscale0` and `pref 12500 lookup 52 suppress_prefixlength 0` stay active for low-overhead kernel forwarding.
- `iptables -t nat -S OUTPUT` contains **zero** `ts-android-dns` rules, leaving your primary TPROXY DNS pipeline untouched.
- In Option A2, `tailscaled` serves MagicDNS over both UDP and TCP on `127.0.0.1:1054` (loopback only).

## Alternative Setup B: `Userspace` Tailnet + Local Mixed Proxy (`SOCKS5 / HTTP`)

Use this mode if you want zero kernel `tailscale0` interface or routing rules on Android and prefer routing selected Tailnet traffic explicitly through your proxy core:

1. Open **Settings → Connection & Core → Core Settings**:
   - **Tailnet mode (`TUN_MODE`):** `Userspace` (`userspace`)
   - **Local proxy (`PROXY_LISTEN`):** e.g. `127.0.0.1:1099` (serves both SOCKS5 and HTTP CONNECT on loopback)
   - **MagicDNS (optional):** turn **On** (mode is automatically locked to **Userspace**) and set **MagicDNS forwarder (`DNS_LISTEN`)** to a distinct loopback port such as `127.0.0.1:1054`.
2. Tap **Save** and confirm **Save & restart**.
3. Add a `socks5` proxy entry in `mihomo` pointing at `127.0.0.1:1099`, route your Tailnet CIDR/domain rules to it, and optionally add `127.0.0.1:1054` under `dns.nameserver-policy`.

## Verification Commands (Root Shell)

```sh
# Confirm zero ts-android-dns iptables hijack rules in OUTPUT:
iptables -t nat -S OUTPUT | grep ts-android-dns || echo "clean"

# Confirm loopback forwarder / local proxy sockets (when configured):
ss -ulnp -tlnp | grep tailscaled

# Confirm active TailDroid config:
/data/adb/modules/taildroid/bin/taildroid-ctl config get
```
