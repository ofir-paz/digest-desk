# digest-data

This is the sync hub for Ofir's ML Paper Digest. The cloud digest task publishes editions here, and the Digest Desk Android app syncs reading state, saved papers, quiz answers, schedule controls and requests here.

**Keep this repository private.** Editions contain personal notes.

The full contract is in the app repo: `docs/04-data-contract.md` (version 1). JSON Schemas for every file are in `schema/`.

## Who writes what (exactly one writer per path)

| Path | Written by |
|---|---|
| `editions/<edition-id>/edition.json`, `edition.html` | the digest task |
| `feedback/<quiz-id>.json` | the digest task (session feedback on a quiz) |
| `status/run.json`, `status/requests/<id>.json`, `status/task.json` | the digest task |
| `user/saved/`, `user/quiz/`, `user/reading/`, `user/control/schedule.json`, `user/requests/` | the Android app |

Empty folders don't exist in git. A missing folder or file means "nothing yet".

## Snapshot

This repo was created from the web Desk's state on 2026-11-01:

- **Editions:** Issues #1–#5, from Wed 14 Oct to Thu 29 Oct 2026. All five have written-answer quizzes q1–q5.
- **Saved papers:** one, *Revisiting the Volume Hypothesis* (arXiv 2606.31282).
- **Reading state:** Issue #1 marked read.
- **Schedule controls:** skips for 2026-11-02 and 2026-11-05.
- **Quiz answers and requests:** none yet.
