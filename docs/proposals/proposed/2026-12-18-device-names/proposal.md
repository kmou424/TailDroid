# Show the dashboard machine name in Peers and distinguish the reported hostname in Peer Detail

Accepted: 2026-12-18

## Problem and evidence

At `ad55a9f`, a dashboard rename from `pixel` to `travel-phone` can leave `HostName=pixel` and `DNSName=travel-phone.lab.ts.net.`. Even after that update arrives, `Peer.name` prefers the hostname, so both headings still say `pixel`. This follows directly from the mapping. No live account was used to attribute the problem to propagation or caching.

- The [admin console](https://tailscale.com/docs/concepts/machine-names) derives a machine name from the OS hostname by default and allows manual edits. [MagicDNS](https://tailscale.com/docs/features/magicdns) combines that name with the tailnet DNS suffix. Keep normalization and duplicate numbering such as `-1` supplied by the control plane.
- In [pinned v1.104.7](../../../../tailscaled/manifest.json), [tailcfg.Node.Name](https://github.com/tailscale/tailscale/blob/cbc74fe48ef1b1649f69a4d9a602319427e25102/tailcfg/tailcfg.go#L374-L377) is a rooted FQDN. [Status construction](https://github.com/tailscale/tailscale/blob/cbc74fe48ef1b1649f69a4d9a602319427e25102/ipn/ipnlocal/local.go#L1536-L1653) maps `SelfName()` and `p.Name()` to `Self.DNSName` and `Peer[*].DNSName`. [PeerStatus.HostName](https://github.com/tailscale/tailscale/blob/cbc74fe48ef1b1649f69a4d9a602319427e25102/ipn/ipnstate/ipnstate.go#L242-L246) comes from Hostinfo and may reflect [--hostname](https://tailscale.com/docs/reference/tailscale-cli/up). The snapshot cannot prove manual entry or recover an overridden OS hostname.
- [TailscaleClient](../../../../app/src/main/java/moe/kmou424/taildroid/core/TailscaleClient.kt) already reads both fields via `status --json`. `User.DisplayName` identifies an account.

## Proposal and delivery order

1. Derive names for Self and remote peers from the same snapshot in shared toolkit-independent presentation logic. Prefer nonblank `CurrentTailnet.MagicDNSSuffix`, falling back to legacy `MagicDNSSuffix`, independently of local DNS settings and `MagicDNSEnabled`.
2. Following the [CLI](https://github.com/tailscale/tailscale/blob/cbc74fe48ef1b1649f69a4d9a602319427e25102/cmd/tailscale/cli/status.go#L281-L292), trim surrounding whitespace and trailing root dots and remove a matching `.<suffix>` once at a label boundary, ignoring case. Keep single labels intact. For unknown or mismatched suffixes retain the entire domain as the heading and leave the machine-name field unavailable. Splitting at the first dot or hard-coding `.ts.net` would truncate shared or custom names.
3. Use the machine name, unresolved full domain, reported hostname, stable ID, first nonblank Tailscale IP, then localized `unknown` for list, top bar and identity card. Show both detail fields even when equal. Use `peer_spec_unavailable` for missing fields. Keep the full unrooted MagicDNS address for copying.

| Resource | Default | Simplified Chinese | Traditional Chinese when supported |
| --- | --- | --- | --- |
| `peer_machine_name` | Machine name | 设备名 | 裝置名稱 |
| `peer_reported_hostname` | Reported hostname | 上报主机名 | 回報的主機名稱 |

4. Pin matching Self first. Order remote peers online first, then case-insensitive heading and stable ID. Search both names, full domain, addresses, routes, tags, OS and owner. Keep IP and Self indicators. Preserve distinct rows, ID navigation, IP targets, probe identity and [current snapshot lookup](../../../../app/src/main/java/moe/kmou424/taildroid/ui/TaildroidApp.kt) including missing peers.
5. Follow the [dual-theme ADR](../../../adr/0004-clean-room-dual-theme-companion-app.md) and [localization standard](../../../standards/ui-design-system.md). Update the [screen guide](../../../design/ui-screens.md). Keep the existing refresh cadence without new requests, alias storage or rename controls.

## Alternatives, boundaries and risks

Changing `Peer.name` globally would affect Taildrop, Exit Node and Live Ping. Keep the new headings and ordering local to Peers and Peer Detail, avoid sorting twice and retain the Overview address. No Root module, upstream patch, transfer or routing changes. Revert presentation and resource changes to roll back without data migration. Recheck the status contract when the core upgrade lands. Coordinate the two keys with the separate Traditional Chinese change. Neither change is a prerequisite.

## Acceptance criteria

| Case | Observable outcome |
| --- | --- |
| Self and remote, `pixel`, `travel-phone.lab.ts.net.`, suffix `lab.ts.net` | Both headings say `travel-phone`, detail fields show `travel-phone` and `pixel`, copy gives `travel-phone.lab.ts.net`. Search matches all three. |
| Same ID, DNS-only change with details open | First updated snapshot replaces the heading and fields. Returning shows new ordering and search results. The old machine name alone stops matching and the hostname still matches. Check manual, foreground and resumed refresh without assuming instant propagation. |
| Duplicate names or hostnames and `pixel-1` | Separate rows with IPs and stable targets across reordering, navigation and online changes. Keep numbering and omit remote actions on Self. |
| Equal names, missing fields, blank values, root dot, missing Self or remote map | Preserve independent fields and heading fallback. No blank copy target or synthetic Self row. Self remains available without remote peers. |
| Suffix `LAB.TS.NET.` and `a.b.lab.ts.net`, `xlab.ts.net.`, `n.other.net.`, `n` | Headings `a.b`, `xlab.ts.net`, `n.other.net`, `n`. Cover conflicting, legacy-only and missing suffixes, disabled MagicDNS and long names. |

## Checklist and verification

- [x] Exercise sanitized status samples and successive snapshots in JVM tests, including `PeerDetailUiStateTest`, sorting, search, target identity and missing values.
- [x] Pass the focused JVM tests, style and dual-theme checks below.

```sh
./gradlew :app:ktlintCheck :app:testDebugUnitTest \
  --tests '*TailscaleStatusParserTest' --tests '*PeerIdentityTest' \
  --tests '*TaildroidViewModelTest' --tests '*PeersUiStateTest' --tests '*PeerDetailUiStateTest' \
  --tests '*TaildropTargetTest' --tests '*ExitNodeUiStateTest' --tests '*PeerPingControllerTest' \
  --tests '*ToolkitIsolationTest' --tests '*TaildroidContrastTest'
```

- [ ] Run `just verify debug`. With a separately authorized test network and device, compare dashboard renames for Self and remote peers against `tailscale status --json` and both screens, then restore original names and automatic naming. Check Miuix and Material 3 Expressive, English, Simplified Chinese and any supported Traditional Chinese locale, long names and copying. Record only sanitized differences and identify any missing runtime checks.
- [x] Update screen guidance and verify proposal navigation.

## Progress

The focused JVM run including `LivePingUiModelTest` passed 54 tests. `just lint` and `just verify debug` passed with 59 Rust, 82 Python and 232 JVM tests. `aapt2 dump resources` confirmed both English and Simplified Chinese labels in the unified debug APK. The proposal audit and documentation checks passed.

Live admin-console changes and Android device access were outside the authorized scope. Snapshot tests cover the naming transitions, but actual refresh timing, rendering in both themes and clipboard behavior remain unverified. Traditional Chinese resources are tracked separately.
