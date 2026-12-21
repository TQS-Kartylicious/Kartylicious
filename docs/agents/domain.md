# Domain Docs

How engineering skills should consume Kartylicious domain documentation
when exploring the codebase.

## Before exploring, read these

- `GLOSSARY.md` at the repository root.
- Relevant architecture decision records (ADRs) under `docs/adr/`.

If any of these files do not exist, proceed silently. Do not flag
their absence or suggest creating them upfront.

The `/domain-modeling` skill, reached via `/grill-with-docs` and
`/improve-codebase-architecture`, creates them lazily when terms
or decisions are resolved.

## File structure

Single-context repository:

```
/
├── GLOSSARY.md
├── docs/
│   └── adr/
│       ├── 0001-<decision>.md
│       └── 0002-<decision>.md
├── backend/
├── frontend/
└── fleet-simulator/
```

## Use the glossary's vocabulary

When naming a domain concept in an issue title, refactor proposal,
hypothesis or test name, use the term defined in `GLOSSARY.md`.
Avoid synonyms the glossary explicitly discourages.

If a concept is missing from the glossary, reconsider whether it
belongs to the project's vocabulary or note the gap for
`/domain-modeling`.

## Flag ADR conflicts

If your output contradicts an existing ADR, surface the conflict
explicitly rather than silently overriding it:

> Contradicts ADR-0007 (<decision>), but worth reopening because…

The Product Specification remains the source of truth for business
rules BR1–BR15, as specified in `AGENTS.md`.
