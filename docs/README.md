# TailDroid Documentation Profile

This profile maps `TailDroid`'s documentation onto the `wow-docsify` `2 + 2 + 3` canonical buckets.

## Buckets (`Adopt / Override / Reject`)

| Bucket | Status | Layer / Force | Contents & Index |
| --- | --- | --- | --- |
| `standards/` | **Adopt** | Current / Normative | [UI design system](standards/ui-design-system.md) |
| `adr/` | **Adopt** | Current / Normative | Binding architectural decisions (`0001`–`0006`, listed below) |
| `design/` | **Adopt** | Current / Descriptive | [System architecture](design/architecture.md), [Companion screen specifications](design/ui-screens.md) |
| `reference/` | **Reject** | — | Omitted; exact config keys, CLI flags, upstream manifest, and build recipes live in [`ctl/src/config.rs`](../ctl/src/config.rs), [`ctl/src/main.rs`](../ctl/src/main.rs), [`tailscaled/manifest.json`](../tailscaled/manifest.json), and [`justfile`](../justfile) |
| `guides/` | **Adopt** | Current / Descriptive | [Coexisting with Root TPROXY proxy cores](guides/tproxy-coexistence.md) |
| `proposals/` | **Adopt** | Record (Frozen) | `proposed/`, `implemented/`, `archived/` |
| `research/` | **Adopt** | Record (Frozen) | [Wake-on-connect and Android deep sleep](research/wake-on-connect-sleep/README.md), [Upstream `tailscaled` Android port and Companion GUI baseline](research/upstream-port-and-companion-gui/README.md) |
| `assets/` | **Override** | Legacy static asset | Branding SVG ([`assets/icon.svg`](assets/icon.svg)) referenced by developer-owned root `README.md` / `README_zh.md`; pass `--allow-override assets` to `docs-check.mjs` |

## Binding Architectural Decisions (`adr/`)

- [0001 — Source-built patch-driven `tailscaled` port](adr/0001-source-built-patch-driven-tailscaled-port.md)
- [0002 — Canonical Root module contract and zero-polling lifecycle](adr/0002-canonical-module-contract-and-zero-polling-lifecycle.md)
- [0003 — Single signed 2-in-1 release APK](adr/0003-single-signed-two-in-one-release-apk.md)
- [0004 — Clean-room dual-theme Companion app](adr/0004-clean-room-dual-theme-companion-app.md)

- [0005 — Android ABI packages](adr/0005-android-abi-packages.md)
- [0006 — APK-only release assets](adr/0006-apk-only-release-assets.md)

## Proposals (`proposals/`)

### Accepted
- [2026-12-18-multi-abi-packages](proposals/proposed/2026-12-18-multi-abi-packages/proposal.md)
- [2026-12-18-device-names](proposals/proposed/2026-12-18-device-names/proposal.md)
- [2026-12-18-traditional-chinese-localization](proposals/proposed/2026-12-18-traditional-chinese-localization/proposal.md)
- [2026-12-18-tailscale-core-update](proposals/proposed/2026-12-18-tailscale-core-update/proposal.md)
- [2026-12-18-rolling-head-release](proposals/proposed/2026-12-18-rolling-head-release/proposal.md)

### Implemented
- [2026-12-18-apk-only-releases](proposals/implemented/2026-12-18-apk-only-releases/proposal.md)
- [2026-11-27-taildroid-initial-architecture](proposals/implemented/2026-11-27-taildroid-initial-architecture/proposal.md)
- [2026-11-30-android-runtime-and-ux-adaptation](proposals/implemented/2026-11-30-android-runtime-and-ux-adaptation/proposal.md)
- [2026-12-01-split-tunnel-and-typography-polish](proposals/implemented/2026-12-01-split-tunnel-and-typography-polish/proposal.md)
- [2026-12-01-decoupled-tailnet-and-magicdns-modes](proposals/implemented/2026-12-01-decoupled-tailnet-and-magicdns-modes/proposal.md)
- [2026-12-01-cancellable-login-and-live-ping](proposals/implemented/2026-12-01-cancellable-login-and-live-ping/proposal.md)
- [2026-12-01-split-app-module-versioning-and-health-banner](proposals/implemented/2026-12-01-split-app-module-versioning-and-health-banner/proposal.md)
- [2026-12-01-taildrop-notifications-share-overlay-and-target-parity](proposals/implemented/2026-12-01-taildrop-notifications-share-overlay-and-target-parity/proposal.md)
- [2026-12-01-peers-identity-redesign-and-ping-chart-stability](proposals/implemented/2026-12-01-peers-identity-redesign-and-ping-chart-stability/proposal.md)
- [2026-12-01-structured-service-log-and-formatted-log-viewer](proposals/implemented/2026-12-01-structured-service-log-and-formatted-log-viewer/proposal.md)
- [2026-12-01-isolated-binder-processes-and-capability-dedup](proposals/implemented/2026-12-01-isolated-binder-processes-and-capability-dedup/proposal.md)
- [2026-12-02-android-mobile-deep-adaptation](proposals/implemented/2026-12-02-android-mobile-deep-adaptation/proposal.md)

### Archived
- [2026-12-01-wake-enhancer-s2idle-validation-and-architecture](proposals/archived/2026-12-01-wake-enhancer-s2idle-validation-and-architecture/proposal.md)

## Outside `docs/` & Verification

- **Glossary:** [CONTEXT.md](../CONTEXT.md)
- **Agent map:** [AGENTS.md](../AGENTS.md)
- **Subagent duties:** [.agents/roles.yaml](../.agents/roles.yaml) (personal overrides in gitignored `.agents/roles.local.yaml`)
- **Harness rules:** [`.pi/rules/durable-doc-language.md`](../.pi/rules/durable-doc-language.md) (durable docs and prompts stay in English; root `README.md` / `README_zh.md` remain developer-owned)
- **Scratch workspace:** `.scratch/` is gitignored and never linked from committed docs.
- **Doc check:** Run from repository root after documentation edits:

```bash
node <wow-docsify-skill-dir>/scripts/docs-check.mjs \
  --cwd . \
  --check-layout docs --allow-override assets \
  --check-links docs \
  --check-advisories docs \
  --agents-file AGENTS.md \
  --next-adr docs/adr \
  --check-events --proposals-dir docs/proposals --research-dir docs/research \
  --check-hygiene docs --scratch .scratch
```
