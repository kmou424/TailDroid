# Repository Agent Guide

This file is the routing layer for agent-facing project knowledge. Keep detailed rules and implementation facts in the pointed-to documents instead of duplicating them here.

Documentation follows the `docs-engineering` skill; [docs/README.md](docs/README.md) maps where each kind of document lives.

## Project knowledge

- Use canonical domain terminology from [CONTEXT.md](CONTEXT.md) and respect binding architectural constraints in `docs/adr/`.
- Read [docs/README.md](docs/README.md) and the relevant `docs/design/` or `docs/proposals/` documents before changing runtime topology, the upstream `tailscaled` port, Wake Enhancer behavior, the Companion app, or packaging.
- Project coding and documentation rules live under `.pi/rules/` and load according to their frontmatter triggers.
