# Repository Agent Guide

Lean entry map for `TailDroid` (`moe.kmou424.taildroid`). Keep detailed specifications, rules, and implementation facts in their canonical homes instead of duplicating them here.

## Documentation & Delegation

- **Documentation architecture (`wow-docsify`):** [docs/README.md](docs/README.md) declares the active `Adopt / Override / Reject` bucket profile (`standards/`, `adr/`, `design/`, `guides/`, `proposals/`, `research/`, legacy `assets/` override; `reference/` rejected in favor of direct source links).
- **Subagent duties (`wow-agentic-duties`):** [.agents/roles.yaml](.agents/roles.yaml) defines the project's `researcher`, `reviewer`, and `implementer` roles and channel bounds (with optional personal model overrides in gitignored `.agents/roles.local.yaml`).
- **Project harness rules:** `.pi/rules/` loads automatically by frontmatter trigger (including [`.pi/rules/durable-doc-language.md`](.pi/rules/durable-doc-language.md) requiring English for durable docs and role prompts).

## Core Commands

```bash
just test            # Rust, Python, and Companion JVM tests + ktlint
just lint            # ktlintCheck, cargo fmt/clippy -D warnings, shellcheck
just verify debug    # Build and audit debug 2-in-1 APK
just verify release  # Build, sign, and audit release 2-in-1 APK
```

Verify documentation and agent role config after structural edits:
- Docs: `node <wow-docsify-skill-dir>/scripts/docs-check.mjs --cwd . --check-layout docs --allow-override assets --check-links docs --check-advisories docs --agents-file AGENTS.md --next-adr docs/adr --check-events --proposals-dir docs/proposals --research-dir docs/research --check-hygiene docs --scratch .scratch`
- Duties: `node <wow-agentic-duties-skill-dir>/scripts/agentic-duties.mjs --cwd . --validate`

## Hard Invariants

- **Canonical terminology:** Use exact domain terms from [CONTEXT.md](CONTEXT.md).
- **Binding architecture (`docs/adr/`):** Source-built patch-driven `tailscaled` (`0001`), canonical Root module & zero-polling `taildroid-ctl` supervision (`0002`), single signed 16 KB aligned 2-in-1 APK (`0003`), and clean-room dual-theme Miuix / Material 3 Expressive Companion app (`0004`).
- **UI & i18n redlines:** Follow [docs/standards/ui-design-system.md](docs/standards/ui-design-system.md); `ToolkitIsolationTest` and `TaildroidContrastTest` enforce toolkit isolation and WCAG AA contrast on every test run.
- **Repo hygiene:** Never commit opaque binaries, signing material (`app/keystore.properties`, `*.jks`), personal overrides (`.agents/roles.local.yaml`), or `.scratch/` files.

## Where To Look First

- **System topology, patches, `ctl`, and packaging:** [docs/design/architecture.md](docs/design/architecture.md)
- **Companion app screens & system integration:** [docs/design/ui-screens.md](docs/design/ui-screens.md)
- **TPROXY (`mihomo`) coexistence:** [docs/guides/tproxy-coexistence.md](docs/guides/tproxy-coexistence.md)
- **Sleep & upstream port research:** [docs/research/wake-on-connect-sleep/README.md](docs/research/wake-on-connect-sleep/README.md) and [docs/research/upstream-port-and-companion-gui/README.md](docs/research/upstream-port-and-companion-gui/README.md)
