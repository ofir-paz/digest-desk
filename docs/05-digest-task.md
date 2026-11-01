# 05: The digest task and the cutover

## What it is

The digest is a **Claude scheduled task** on Ofir's account: Claude Code Remote trigger `trig_01MjcnVg1CFauQPJDLamP7Hr`. It fires on Monday and Thursday at 07:46 Asia/Jerusalem. Each firing starts a fresh cloud Claude session that follows a long prompt. The parts that matter to the app are excerpted in `reference/digest-task/app-steps.md`.

What one run does:

| Step | Work |
|---|---|
| 0 | Read the schedule controls and pending requests. Decide whether this run is a scheduled slot, a delayed slot, an on-demand request, or a skip. |
| 1 | Read the log, a Google Doc called "ML Paper Digest — Log". Close the previous quiz (score and weak concepts) and read the saved papers. |
| 2–4 | Find, verify and write the edition (Spotlight or Issue). |
| 5 | Typeset it: LaTeX → MathJax SVG, plus charts. Publish Ofir's copy to his app and a stripped copy to the friends' shared page. |
| 6 | Email Ofir; email the friends by BCC. The friends are skipped for "just me" requests. |
| 7 | Update the log. |
| 8 | Stay alive. Nudge Ofir about the quiz by **push notification only** (13:00 and 20:30 the same day, then 08:30 and 20:30), and give feedback when it's done. |

**Only the Cowork chat manages the task.** Claude Code must never fire, edit or delete it. A fire produces a real edition and emails Ofir's friends; that already happened once by accident.

## Today, before cutover

The task talks to the **web Desk** (claude.ai artifact `MDLJ8Dg48Aqg9LGU1E331S`) through the artifact's database and files:

- **It reads:** `control/schedule`, `requests` (pending), `quiz/<id>`, `saved`.
- **It writes:**
  - `control/status`;
  - request outcomes;
  - `editions/<id>` catalog docs, publishing `editions/<id>.html` into the Desk's files;
  - quiz feedback.

The data contract in 04 is the same data, moved to a GitHub repo with one writer per file.

## Cutover, in stages (the Cowork chat does this)

| Stage | When | What changes |
|---|---|---|
| **A** | Now | The app is developed against `seed-data-repo/`. Ofir keeps using the web Desk. Nothing changes in the task. |
| **B** | App Phase 2 done (sync works) | The task **also** writes each new edition (`edition.json` + `edition.html`), plus `status/run.json` and `status/task.json`, to the data repo. Saves, answers, controls and requests stay on the Desk. The Cowork chat backfills any editions published since the seed. |
| **C** | App Phase 5 done | The task reads `user/` (controls, requests, quiz answers, saves) from the repo and writes `feedback/` and `status/` there. It stops writing to the web Desk. Right before switching, the Cowork chat migrates the Desk's latest state into `user/`. It also adds a rule: grade any written quiz that was submitted (`done: true`) and has no feedback or app grading, including practice quizzes from older issues. |

At each stage, Ofir tells the Cowork chat the data repo's name and that the stage is ready. The chat then:

1. sets up the task's access to the repo;
2. updates the task's instructions;
3. checks the change without firing the task.

**The task's own GitHub access** is decided in Cowork. It might be a fine-grained token limited to the data repo, through the task environment's settings if they support it, or GitHub access attached to the task's environment. The app must not depend on which.

## "Get it now": starting a run from the phone

A run starts only on schedule or when fired. Today the web Desk fires it with the Claude tool `fire_trigger`, through the artifact's connector permission. A native app can't call that tool. Research the options during Phase 5, in this order:

1. **An HTTP or GitHub-event trigger.** Check the current Claude Code docs on scheduled tasks and routines for a way to start one by an API call (with a per-task token) or by a GitHub event.
   - If an API trigger exists, the app calls it after writing the request. The token is stored like the GitHub token.
   - If a GitHub-event trigger exists, for example on a push touching `user/requests/` or on an issue opened in the data repo, the request write itself can start the run.

   Either way, the Cowork chat sets it up on the task side.
2. **Bridge through the web Desk.** After writing the request to the repo, open `https://claude.ai/artifact/MDLJ8Dg48Aqg9LGU1E331S#fire` in a Custom Tab. The Desk calls `fire_trigger` and shows "Started · you can close this"; the Cowork chat would add the `#fire` handling. It means one extra screen, only for this action.
3. **Fallback:** don't fire at all. The request waits for the next run, and the UI says so.

Whatever the mechanism:

- **Matching:** the task identifies the request from the repo (the oldest pending "now" request created less than 30 minutes ago), not from anything passed when firing.
- **Status:** the app shows progress from `status/requests/<id>.json` and `status/run.json`.
- **Sync:** the app syncs at about +15, +25 and +40 minutes.

## Quiz feedback timing (after Stage C)

- **Multiple choice:** right or wrong shows instantly in the app. At its checkpoints, the digest session checks `user/quiz/<id>.json`. If the quiz isn't done, it nudges Ofir by push. Once every question is answered, it writes `feedback/<id>.json`.
- **Written answers:** the session grades them at its next checkpoint or run after submission. With the optional API key, the app grades instantly instead.

## Rules for Claude Code

- Don't fire, edit or delete the scheduled task, and don't send email.
- Never write task-owned paths (`editions/`, `feedback/`, `status/`) in the real data repo.
- To simulate the task, create a dev copy (for example `digest-data-dev`), point a debug build at it, and commit task-style files there. Synthetic editions there are fine.
- When the app needs something new from the task, such as a field, a file or a trigger, write it up as an additive change in 04's changelog and tell Ofir to bring it to the Cowork chat.
