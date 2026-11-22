# Digest Desk

A native Android reader for the ML Paper Digest: a scheduled Claude task writes a digest twice a week, and Digest Desk keeps every edition offline, syncs through a private GitHub data repo, and is built for both screens of a foldable phone.

Kotlin · Jetpack Compose · Material 3 · Room · offline-first.

**Status:** feature-complete, in testing on a Galaxy Z Fold. See [`CLAUDE.md`](CLAUDE.md) for the checklist.

## What it does

- **Library:** every edition, offline, with full-text search, filters, the subjects of each edition and a topic cloud.
- **Reader:** typeset math, interactive charts, "Go deeper" sections, an outline, and your place kept through every fold and unfold.
- **Papers:** save papers from the reader, browse them by field, send them to Zotero.
- **Quizzes:** answer in the edition; feedback from your digest appears under the quiz.
- **Schedule:** skip, delay or pause editions, ask for one now, or wish for topics.
- **Profile & interests:** what your digest knows about you, and a 1–5 weight per subject.
- **Focus helpers:** reading ruler, paragraph spotlight, spacing, tints, one section at a time, focus timer, read aloud.

## On the web

A read-only web reader runs on GitHub Pages. It loads editions straight from your private data repo with a
read-only key that stays in your browser, so new editions appear without anyone updating the site. How it works
and how it's secured: [`web/README.md`](web/README.md).

## Your own digest

Each reader brings their own digest: a scheduled task in their own Claude account writes editions into their own private GitHub repo, and the app syncs with it. The app walks you through connecting the repo (Settings → Connect) and has a ready message for setting up the digest (Settings → Set it up for a friend). The file formats are in [`docs/04-data-contract.md`](docs/04-data-contract.md).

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

This repo is public and contains no personal data, tokens or signing keys. Edition content and reading state live in a separate private data repo. What the app stores and sends is in [`PRIVACY.md`](PRIVACY.md).
