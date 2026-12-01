# TailDroid Documentation Profile

This profile maps `TailDroid`'s documentation onto the `docs-engineering` homes.

## Homes

| Home | Layer | Purpose |
| --- | --- | --- |
| `docs/design/` | Current | Code-grounded system topology, upstream `tailscaled` port, Wake Enhancer, Companion app, and build/packaging pipeline |
| `docs/reference/` | Current | Exact specifications to look up (paths, CLI/IPC contracts, configuration keys, patch manifest format) |
| `docs/guides/` | Current | Step-by-step build, verification, and on-device testing procedures |
| `docs/adr/` | Current | Binding architectural constraints (`NNNN-slug.md`); owner approves every create, edit, or delete |
| `docs/proposals/` | Record | Three-state change proposals (`proposed/` -> `implemented/` or `archived/`); each proposal is a `YYYY-MM-DD-slug/` directory |
| `docs/research/<topic>/README.md` | Current | Per-topic research question, live conclusion, and report index |
| `docs/research/<topic>/YYYY-MM-DD-slug.md` | Record | Frozen dated investigation reports and verbatim sources |

## Outside `docs/`

- **Glossary:** `CONTEXT.md` at repository root
- **Instruction file:** `AGENTS.md` at repository root
- **Harness-loaded agent rules:** `.pi/rules/`
- **Language:** Durable docs (`AGENTS.md`, `CONTEXT.md`, `docs/**/*.md`, `.pi/rules/**/*.md`) are maintained in English per [`.pi/rules/durable-doc-language.md`](../.pi/rules/durable-doc-language.md)
- **Workspace scratch:** `.scratch/` is the ignored workspace for disposable probes and drafts; it is outside the documentation contract

## Guides

- [Coexisting with Root TPROXY proxy cores (`mihomo` / `boxproxy`)](guides/tproxy-coexistence.md)

## Design documents

- [UI design system](design/ui-design-system.md)
- [Companion screen specifications](design/ui-screens.md)

## Research topics

- [Wake-on-connect and Android deep sleep](research/wake-on-connect-sleep/README.md)
- [Upstream `tailscaled` Android port and Companion GUI baseline](research/upstream-port-and-companion-gui/README.md)

## Open proposals

- [2026-11-27-taildroid-initial-architecture](proposals/proposed/2026-11-27-taildroid-initial-architecture/proposal.md)
- [2026-12-02-android-mobile-deep-adaptation](proposals/proposed/2026-12-02-android-mobile-deep-adaptation/proposal.md)

## Implemented proposals

- [2026-11-30-android-runtime-and-ux-adaptation](proposals/implemented/2026-11-30-android-runtime-and-ux-adaptation/proposal.md)
- [2026-12-01-split-tunnel-and-typography-polish](proposals/implemented/2026-12-01-split-tunnel-and-typography-polish/proposal.md)
- [2026-12-01-decoupled-tailnet-and-magicdns-modes](proposals/implemented/2026-12-01-decoupled-tailnet-and-magicdns-modes/proposal.md)
- [2026-12-01-cancellable-login-and-live-ping](proposals/implemented/2026-12-01-cancellable-login-and-live-ping/proposal.md)
- [2026-12-01-split-app-module-versioning-and-health-banner](proposals/implemented/2026-12-01-split-app-module-versioning-and-health-banner/proposal.md)
- [2026-12-01-taildrop-notifications-share-overlay-and-target-parity](proposals/implemented/2026-12-01-taildrop-notifications-share-overlay-and-target-parity/proposal.md)
- [2026-12-01-peers-identity-redesign-and-ping-chart-stability](proposals/implemented/2026-12-01-peers-identity-redesign-and-ping-chart-stability/proposal.md)
- [2026-12-01-structured-service-log-and-formatted-log-viewer](proposals/implemented/2026-12-01-structured-service-log-and-formatted-log-viewer/proposal.md)
- [2026-12-01-isolated-binder-processes-and-capability-dedup](proposals/implemented/2026-12-01-isolated-binder-processes-and-capability-dedup/proposal.md)
