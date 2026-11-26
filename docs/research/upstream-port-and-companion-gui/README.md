# Upstream `tailscaled` Android Port and Companion GUI Baseline

Question: What upstream patches are required to build a clean Android port of `tailscaled` from source, and what is the technical and licensing baseline of `ArchChen1/Magisk-Tailscaled-GUI` for `taildroid`'s Companion app?

Conclusion: Confirmed on `2026-11-26` from primary-source inspection of `tailscaled-reborn` (`v1.104.7-android`) and `ArchChen1/Magisk-Tailscaled-GUI` (`master`, inspected `2026-11-26`).

1. **Upstream `tailscaled` port surface:** Re-porting upstream `tailscale.com` (`v1.104.7`, commit `cbc74fe48ef1b1649f69a4d9a602319427e25102`) for `GOOS=android GOARCH=arm64 CGO_ENABLED=0` requires a compact patch set (~24 upstream files plus `BieHDC/anet` for Android netlink interface enumeration) covering Android build tags, default socket/state/cert/log/Taildrop paths, `SO_MARK` / Android policy routing / `iptables`, DNS/netstack forwarding, and SSH user/group mapping.
2. **Companion app baseline (`ArchChen1/Magisk-Tailscaled-GUI`):** Modern Kotlin (`2.3.21`), AGP (`9.2.0`), Jetpack Compose (BOM `2026.03.00`, Material 3), Hilt, `kotlinx.serialization`, and `libsu` (`6.0.0`), communicating with `tailscaled` through `RootShell` (`tailscale status --json`, `tailscale up/down`, Taildrop, quick settings tiles). Its repository license is **AGPL-3.0**, which imposes copyleft/source-disclosure and attribution obligations on any derivative Companion app.

## Reports

- [2026-11-26-tailscaled-android-port-and-gui-baseline.md](2026-11-26-tailscaled-android-port-and-gui-baseline.md)
