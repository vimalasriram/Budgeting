# CLAUDE.md

Guidance for Claude Code and other AI assistants working in this repository.

## Project

**Budgeting** — track your expenses against your budget.

That one line from `README.md` is the entire specification that currently exists.

## Current state: greenfield

**This repository has no code yet.** As of the latest commit, the working tree is:

```
.
├── README.md    # two lines: title + tagline
└── CLAUDE.md    # this file
```

There is no source directory, no package manifest, no dependency lockfile, no
test suite, no linter config, no CI workflow, and no chosen language or
framework. A single commit (`Initial commit`) makes up the whole history.

**Do not infer a stack.** If a task requires build, test, or run commands, they
do not exist yet — say so and ask the user which stack to use, or propose one
and get agreement before scaffolding. Never write a command into a file or a
reply as if it works here; nothing does.

**Keep this file honest.** The sections below marked _Not yet established_ are
placeholders. When you introduce the thing they describe — a package manager, a
test runner, a directory layout — replace the placeholder in the same commit
that introduces it. A CLAUDE.md that describes tooling the repo doesn't have is
worse than one that admits the gap.

## Git workflow

- Default branch: `main`.
- Remote: `origin` → `vimalasriram/Budgeting` (GitHub).
- Work happens on feature branches; push with `git push -u origin <branch>`.
- Do not commit directly to `main`, and do not push to a branch other than the
  one assigned for the current task.
- Open a pull request only when the user explicitly asks for one.

## Conventions

### Commits
Short imperative subject line describing the change ("Add expense model", not
"Added" / "Adding"). Body only when the *why* isn't obvious from the diff.

### Code style
_Not yet established._ Once a language is chosen, adopt that ecosystem's
standard formatter and linter (e.g. Prettier + ESLint, Black + Ruff, gofmt) and
record the exact invocation here rather than describing style rules by hand.

### Testing
_Not yet established._ When a test runner is added, document the command to run
the full suite and the command to run a single test file here.

### Build & run
_Not yet established._ Document the install, dev-server, and production-build
commands here once they exist.

## Domain notes

The problem space is personal budgeting: expenses recorded against budget
targets. Nothing about the data model, categories, time periods, currency
handling, or persistence has been decided. Treat all of it as open design
space and confirm choices with the user before building on them — especially:

- **Money representation.** Use integer minor units (cents) or a decimal type.
  Never binary floating point for currency amounts.
- **Time periods.** Budgets are usually scoped to a period (monthly, weekly);
  which one, and how period boundaries and rollover work, is undecided.
- **Persistence and privacy.** Financial records are sensitive. Do not add
  telemetry, third-party analytics, or external data forwarding without an
  explicit request. Keep any credentials or account identifiers out of the
  repository.

## Working in this repo

- Read before you write: the repo is small enough to inspect fully, so there's
  no excuse for guessing at existing contents.
- Prefer the smallest change that satisfies the request. There is no legacy
  code to work around, but there is also no established structure to lean on —
  avoid building speculative layers ahead of a concrete need.
- Add configuration (linter, CI, dependencies) when a task actually needs it,
  not preemptively.
