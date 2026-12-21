# Issue tracker: Local Markdown

Engineering skills store issues and specs as Markdown files in `.scratch/`.

Existing Jira requirements for branches, commits, PRs and Xray
traceability still apply. Local ticket numbers do not replace Jira keys.

## Conventions

- One feature per directory: `.scratch/<feature-slug>/`
- The spec is `.scratch/<feature-slug>/spec.md`
- Implementation issues are one file per ticket at
  `.scratch/<feature-slug>/issues/<NN>-<slug>.md`, numbered from `01`.
  Never combine tickets into a single file.
- Record triage state as a `Status:` line near the top of each issue
  file (see `triage-labels.md` for the role strings).
- Append comments and conversation history to the bottom of the file
  under a `## Comments` heading.

## When a skill says "publish to the issue tracker"

Create a new file under `.scratch/<feature-slug>/`, creating the
directory if needed.

## When a skill says "fetch the relevant ticket"

Read the file at the referenced path. The user will normally pass
the path or the issue number directly.

## Wayfinding operations

Used by `/wayfinder`. The map is a file with one child file per ticket.

- **Map**: `.scratch/<effort>/map.md` containing Notes, Decisions so far
  and Fog.
- **Child ticket**: `.scratch/<effort>/issues/NN-<slug>.md`, numbered
  from `01`, with the question in the body. A `Type:` line records
  `research`, `prototype`, `grilling` or `task`. A `Status:` line
  records `claimed` or `resolved` when applicable.
- **Blocking**: a `Blocked by: NN, NN` line near the top. A ticket is
  unblocked when every file it lists is `resolved`.
- **Frontier**: scan `.scratch/<effort>/issues/` for open, unblocked
  and unclaimed tickets. First by number wins.
- **Claim**: set `Status: claimed` and save before any work.
- **Resolve**: append the answer under `## Answer`, set
  `Status: resolved`, then add a context pointer (summary and link)
  under `## Decisions so far` in `map.md`.
