---
trigger: glob
globs: "AGENTS.md, CONTEXT.md, docs/**/*.md, .pi/rules/**/*.md, .agents/prompts/**/*.md"
description: Keep taildroid's durable agent documentation, standards, proposals, and role prompts authoritative in English.
---

- Write `AGENTS.md`, `CONTEXT.md`, `docs/standards/`, `docs/adr/`, `docs/design/`, `docs/guides/`, `docs/proposals/`, `docs/research/`, `.pi/rules/`, and `.agents/prompts/` in English.
- Follow `wow-docsify` taxonomy and `docs/README.md` bucket rules: keep cross-cutting normative standards in `docs/standards/` (decoupled from volatile source paths), present-tense current reality in `docs/design/` and `docs/guides/`, and frozen records in `docs/proposals/` and `docs/research/`.
- Preserve exact code identifiers and quote source-language text only when the distinction itself matters.
- Do not maintain bilingual copies of durable docs; developer-owned root `README.md` / `README_zh.md`, live conversation, and transient notes may remain bilingual or Chinese.
