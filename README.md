# Digest Desk

A native Android reader for the ML Paper Digest: a scheduled Claude task writes a digest twice a week, and Digest Desk keeps every edition offline, syncs through a private GitHub data repo, and is built for both screens of a foldable phone.

Kotlin · Jetpack Compose · Material 3 · Room · offline-first.

**Status:** planning complete, no app code yet. Phase 1 (foundation and offline reader) is next. See [`CLAUDE.md`](CLAUDE.md) for the phase checklist.

## Where to start

| Doc | What it covers |
|---|---|
| [`START-HERE.md`](START-HERE.md) | Setup and the kickoff prompt |
| [`docs/01-product-brief.md`](docs/01-product-brief.md) | Features, acceptance criteria, phases |
| [`docs/02-architecture.md`](docs/02-architecture.md) | Stack, offline storage, sync engine, edition renderer |
| [`docs/03-design.md`](docs/03-design.md) | Visual direction, foldable layouts, reading helpers |
| [`docs/04-data-contract.md`](docs/04-data-contract.md) | Sync repo layout and file formats |
| [`docs/05-digest-task.md`](docs/05-digest-task.md) | How the scheduled digest works |

`reference/` holds the old web Desk and wrapper app, for behavior only. `seed-data-repo/schema/` holds the JSON Schemas for the sync format.

## Privacy

This repo is public and contains no personal data, tokens or signing keys. Edition content and reading state live in a separate private data repo.
