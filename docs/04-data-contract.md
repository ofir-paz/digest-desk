# 04: Data contract (version 1)

The **data repo** is the sync hub between the phone app and the cloud digest task.

- **Repo:** a private GitHub repo (suggested name `digest-data`), branch `main`. Its initial contents are in `seed-data-repo/`, and JSON Schemas for every file type are in `seed-data-repo/schema/`.
- **Who uses it:** this document is shared with the cloud task, which the Cowork chat maintains. Don't rename paths or fields. Make additive changes only, and record them in the changelog at the end.

## Ownership: one writer per path

| Path | Writer | Reader |
|---|---|---|
| `editions/<edition-id>/edition.json` | task | app |
| `editions/<edition-id>/edition.html` | task | app |
| `editions/<edition-id>/assets/*` (reserved; unused today) | task | app |
| `feedback/<quiz-id>.json` | task | app |
| `status/run.json` | task | app |
| `status/requests/<request-id>.json` | task | app |
| `status/task.json` | task (or the Cowork chat) | app |
| `user/saved/<paper-file-key>.json` | **app** | task |
| `user/quiz/<quiz-id>.json` | **app** | task |
| `user/reading/<edition-id>.json` | **app** | task (optional) |
| `user/control/schedule.json` | **app** | task |
| `user/requests/<request-id>.json` | **app** | task |
| `user/profile.json` (added in v1.1) | **app** | task |
| `DIGEST.md`, `README.md` (added in v1.2) | **app**, once at setup; the person may edit them | task |
| `status/log.md` (added in v1.2) | task | task |
| `schema/*`, `README.md` | humans, with coordination | both |

Because every file has exactly one writer, a push only ever needs a rebase onto the new head, never a content merge (02 → Push).

## Conventions

- **JSON:** UTF-8 with 2-space indent. Every JSON file has `"schema": 1`. Readers ignore unknown fields, and writers preserve unknown fields in files they rewrite.
- **Instants:** UTC ISO-8601 with `Z`, such as `"2026-11-05T05:46:00Z"`. Milliseconds are allowed.
- **Local dates and times:** in the digest's time zone, `tz` in `status/task.json` (Asia/Jerusalem for the original digest). The app falls back to the phone's zone.
  - A slot date is `"YYYY-MM-DD"`.
  - A local start time is `"YYYY-MM-DDTHH:MM"`, with no offset.
- **Slots:** Monday 07:46 is the Spotlight and Thursday 07:46 is the Issue. A slot's date is that day's local date.
- **IDs:**
  - edition `issue-<N>` / `spotlight-<K>`
  - quiz `q<N>` / `s<K>`
  - request `r<base36 time><4 random>` for "now" and `n<…>` for "next"
  - Any unique string is valid; the app should use the same pattern.
- **Paper key** (`pid`), the same rule the web Desk used:
  - **arXiv paper:** `arxiv:<id>`.
  - **Anything else:** `web:<slug>`, where the slug is the URL without the scheme, with every run of characters outside `[A-Za-z0-9._~-]` replaced by `-`, leading or trailing `-` and `.` trimmed, and a maximum of 120 characters.
  - **File key:** the pid with its first `:` replaced by `-` and every `/` replaced by `_` (old-style arXiv IDs such as `hep-th/9901001` contain a slash). For example: `arxiv-2606.31282.json`. Colons are awkward in file names.
- **Deleting:** removing a file is meaningful. An unsaved paper or a cancelled request is deleted.

---

## Task-owned files

### `editions/<id>/edition.json`: the catalog entry

```json
{
  "schema": 1,
  "id": "issue-5",
  "kind": "issue",
  "n": 5,
  "date": "2026-10-29",
  "title": "How many bits is a trained network?",
  "dek": "A training run that measures its own complexity, …",
  "rt": "10 min · 19 min with all deep sections",
  "file": "edition.html",
  "papers": [
    {"title": "Does Compression Imply Generalization? A Minimum Description Length Perspective",
     "authors": "Yang, Shi, Pu, Pelt, van Leeuwen, Li, Yu", "lab": "Leiden University (LIACS)",
     "url": "https://arxiv.org/abs/2610.21376", "arxiv": "2610.21376",
     "slot": "ACCEPTED", "field": "Learning theory & generalization",
     "venue": "NeurIPS 2026 (poster)", "role": "deep"}
  ],
  "quiz": {"id": "q5", "type": "open", "count": 3, "challenge": true},
  "also": ["OpenAI's three claimed AI-produced results", "…"],
  "dyk": "MML vs MDL, and the word \"prequential\"",
  "audience": "all",
  "request": null,
  "createdAt": "2026-10-29T06:00:00Z"
}
```

| Field | Meaning |
|---|---|
| `kind` | `"issue"` or `"spotlight"`. |
| `n` | Its number within that kind. Issues and Spotlights are numbered separately. |
| `date` | Local date of the edition. |
| `rt` | The masthead's two reading times: the visible layer, and with every "Go deeper" open. Parse the minutes if you need numbers. |
| `file` | The HTML file, relative to this folder. Always `"edition.html"`. |
| `papers[].role` | `"deep"`, `"quick"` or `"spotlight"`. |
| `papers[].slot` | `"FRESH"`, `"ACCEPTED"` or `"FOUNDATIONAL"`; for a general digest (v1.4) `"FRESH"`, `"ANALYSIS"` or `"BACKGROUND"`. `papers[]` then lists articles: `authors` the authors or the outlet, `lab` the outlet, `arxiv` empty. |
| `papers[].arxiv` | The bare arXiv ID, or `""`. |
| `papers[].authors` | **Last names only**, comma-separated. |
| `quiz` | `{id, type: "mcq" or "open", count, challenge?}`, or `null` for an edition without a quiz. Issues #1–#5 are `"open"`; Spotlight #1 onward are `"mcq"`. |
| `also` | Titles from "Also major". |
| `dyk` | The "Did you know?" topic, or `""`. |
| `audience` | `"all"` (normal), or `"me"` for an on-demand edition only Ofir received. |
| `request` | The request ID that produced it, or `null`. |

### `editions/<id>/edition.html`: the reading fragment

It is an HTML **fragment**: no doctype, `<html>`, `<head>` or `<body>`. It is exactly what the task already publishes to the web Desk. Its structure:

1. It may start with a MathJax `<style>` block. Issues #1–#5 don't; newer editions may. The reader supplies the MathJax CSS anyway (`mj.css`).
2. Then `<div class="wrap">…</div>` with the whole edition.
3. Then, last, the MathJax glyph cache: `<svg … ><defs><path id="MJX-TEX-…" d="…"/>…</defs></svg>`. Every math SVG references these glyphs with `<use xlink:href="#MJX-TEX-…">`, so **the cache must be in the same document** as any math you render.
4. Zero or more inline `<script>` blocks, which build the charts. They need `charts.js`: `window.digestLineChart`, `digestSeg`, `digestSup`, `digestErf`. Run them after inserting the HTML.

There is no remote content: no external images, fonts or scripts.

#### Structure and class names

```
div.wrap
  header.mast
    div.kicker            <span>ML Paper Digest · Issue 5</span><span>Thu 29 Oct 2026</span>
    h1                    headline
    p.theme               the dek
    p.rt-total            "10 min · 19 min with all deep sections"
  p.p (italic)            optional: "The quiz from Issue #4 went unanswered."
  div.angle               Issues only, optional: "Your angle this issue." (personal note)
  div.tldr                "This issue in 60 seconds" + ul.ul > li
  section.deep            one per deep dive (Spotlight: exactly one, title without "1.")
    h2.h2                 "1. Paper title"
    div.meta              "[FRESH] · Field · <a href=…>arxiv.org/abs/…</a> · Venue · <span class=rt>4 min</span>"
    p.p                   "The gist:", "The idea:", "Why it matters:"
    div.eqbox             math + p.where (symbols) + p.reads ("In words: …")
    div.foryou            "For you:" personal note
    details.deeper        <summary>Go deeper · 5 min</summary>, then h3.h3 sections:
                          The math / Results / Caveats / Authors & lab, with p.p, div.eqbox, ul.ul,
                          div.tblwrap > table.tbl (th.th, td.td), figure.fig (charts)
  h2.h2 "Quick takes"     Issues
  div.quick               one per quick take: h3.h3 title, div.meta, p.p
  h2.h2 "Also major since last issue" (Spotlight: "since Thursday") + ul.ul
  h2.h2 "On the calendar" + ul.ul
  h2.h2 "Did you know?" + p.p          Issues
  div.mcq | div.quiz      the quiz, last (see below)
```

#### Charts

```html
<figure class="fig" id="fig-preq">
  <h3>…title…</h3>
  <p class="src">…source line…</p>
  <div class="ctl"><label>… <input type="range" id="…"></label><span class="val" id="…"></span></div>
  <div class="seg">…</div>            <!-- optional segmented control (digestSeg) -->
  <div class="plot" id="…"></div>     <!-- filled by digestLineChart(svg) -->
  <p class="cap" id="…"></p>
</figure>
```

Chart scripts use the CSS variables `--s1`, `--s2`, `--s3`, `--grid`, `--ink`, `--muted` and `--surface`. Give them values for every theme.

#### Mapping papers to sections

This is how the web Desk does it (`enhance()` in `reference/web-desk/app.js`). For each `section.deep` (title in `h2.h2`) and each `div.quick` (title in `h3.h3`):

1. Take the first `.meta a[href]`. If it's an arXiv URL, match `papers[].arxiv`; otherwise match `papers[].url`, ignoring trailing slashes.
2. If nothing matched, match the title: normalized, with the leading `"1. "` stripped.
3. Fallback: build a paper from the section itself. The slot is the `[TAG]` in `.meta` and the field is the text after the first `·`.

The save button goes at the end of that heading.

#### Quiz markup: multiple choice (Spotlight #1 onward)

```html
<div class="mcq" data-quiz="s1">
  <h2 class="h2">Check your understanding — Spotlight #1 quiz</h2>
  <p class="mcq-intro">Tap an answer to see whether it's right and why · 3 questions · ~2 min</p>
  <div class="mcq-q" data-answer="C" data-concept="short concept name">
    <p class="mcq-stem"><span class="n">1</span>Question stem (may contain math)</p>
    <div class="mcq-opts">
      <button type="button" class="mcq-opt" data-k="A"><span class="k">A</span><span>Option…</span></button>
      … B, C, D …
    </div>
    <p class="mcq-verdict" aria-live="polite"></p>
    <div class="mcq-why" hidden><b>Why:</b> explanation (may contain math)</div>
  </div>
  … more .mcq-q …
  <div class="mcq-bar"><span class="mcq-score"></span><span class="mcq-status" aria-live="polite"></span></div>
</div>
```

Every question has exactly four options and one correct answer (`data-answer`). `data-concept` names what the question tests, and it feeds the weak-concepts list. There's a fixture with real math in `reference/fixtures/mcq-quiz.html`.

#### Quiz markup: written answers (Issues #1–#5)

```html
<div class="quiz">
  <h2 class="h2">Check your understanding — Quiz #5</h2>
  <ol class="ol"><li class="qi">Question 1 …</li><li class="qi">…</li></ol>
  <details class="deeper"><summary>Challenge question (optional)</summary><p class="p">…</p></details>
  <p class="end">Answer in today's ML Paper Digest session … max 3 snoozes.</p>
</div>
```

- The question keys are `"1"`, `"2"`, … in `li.qi` order, plus `"challenge"` for the `details` block.
- **Hide `p.end`.** It's leftover instructions from before the app.

### `feedback/<quiz-id>.json`: written by the digest session

```json
{
  "schema": 1,
  "quiz": "s1",
  "by": "session",
  "at": "2026-11-02T18:30:00Z",
  "score": 2, "total": 3,
  "feedback": "**Q2.** markdown with $\\LaTeX$ …",
  "scores": {"1": 2, "2": 1},
  "challengeScore": null,
  "feedbackItems": {"1": "markdown", "2": "markdown"},
  "challengeFeedback": "",
  "summary": "one plain sentence",
  "wrongConcepts": ["concept name"]
}
```

- For multiple choice, only `feedback` (the notes on misses, or one line if everything was right), `score`, `total` and `wrongConcepts` are expected.
- For written answers, `scores`, `challengeScore`, `feedbackItems`, `challengeFeedback` and `summary` are also present.
- **The app shows** this under the quiz, labelled "Notes from your digest session".
- **Precedence:** if `user/quiz/<id>.json` has app-side `grading`, show the newer of the two.

### `status/run.json`: the task's current or last run

```json
{"schema": 1, "state": "writing", "edition": "issue-6", "kind": "issue", "slot": "2026-11-05", "at": "2026-11-05T05:47:10Z"}
```

| `state` | Extra fields | Meaning |
|---|---|---|
| `writing` | `edition`, `kind`, `slot` (date or `null` for on-demand) | Being written now. Treat it as stale after 2 h. |
| `done` | same | Delivered. |
| `skipped` | `slot` | The slot was skipped (skips or pause). |
| `delayed` | `slot`, `until` (local time) | Moved; it will run at `until`. |
| `failed` | `note` | It could not go out. |

### `status/requests/<request-id>.json`: the outcome of an app request

```json
{"schema": 1, "id": "r3k9x2ab1", "status": "done", "startedAt": "…", "at": "…",
 "result": {"edition": "spotlight-2", "note": "one line"}}
```

- **Status:** `running` (claimed by a run) → `done` | `declined` | `failed`.
- **No file means pending.**

### `status/task.json`: the schedule's definition

The app computes upcoming slots from this file.

```json
{
  "schema": 1,
  "taskId": "trig_01MjcnVg1CFauQPJDLamP7Hr",
  "tz": "Asia/Jerusalem",
  "slots": [
    {"weekday": 1, "time": "07:46", "kind": "spotlight"},
    {"weekday": 4, "time": "07:46", "kind": "issue"}
  ],
  "enabled": true,
  "arrivalMinutes": [15, 25],
  "updatedAt": "2026-11-01T00:00:00Z"
}
```

- `weekday` is ISO (1 = Monday).
- `arrivalMinutes` is the typical range after the start time; the app uses it to time syncs.

---

## App-owned files (`user/`)

### `user/saved/<paper-file-key>.json`

```json
{
  "schema": 1,
  "pid": "arxiv:2606.31282",
  "title": "Revisiting the Volume Hypothesis",
  "authors": "Pakman, Kreimer, Berchenko",
  "lab": "Ben-Gurion University",
  "url": "https://arxiv.org/abs/2606.31282",
  "arxiv": "2606.31282",
  "slot": "ACCEPTED",
  "field": "Learning theory & generalization",
  "venue": "ICML 2026 (PMLR 306)",
  "role": "deep",
  "edition": {"id": "issue-1", "kind": "issue", "n": 1, "date": "2026-10-14"},
  "savedAt": "2026-10-31T23:12:01.518Z",
  "zotero": false,
  "zoteroAt": null,
  "zoteroKey": null,
  "note": ""
}
```

- **Saving** writes this file; **unsaving** deletes it.
- **The task reads every file here.** It uses them as interest signals, and it never covers a saved paper again as a main paper.
- `note` is optional and free text, for a future feature.

### `user/quiz/<quiz-id>.json`

**Multiple choice.** The app writes it as Ofir answers, keeping the same fields the web Desk used:

```json
{"schema": 1, "quiz": "s1", "type": "mcq",
 "answers": {"1": "C", "2": "A"}, "correct": {"1": true, "2": false},
 "answered": 2, "score": 1, "total": 3, "done": false,
 "wrongConcepts": ["Mamba gate timing"], "updatedAt": "…"}
```

**Written answers.** `done: true` means submitted for feedback:

```json
{"schema": 1, "quiz": "q5", "type": "open",
 "answersText": {"1": "…", "2": "…", "3": "", "challenge": "…"},
 "answered": 2, "done": true, "submittedAt": "…", "updatedAt": "…",
 "grading": null}
```

- `grading` is optional app-side instant grading (02):
  ```json
  {"by":"app","gradedAt":"…","scores":{"1":2,"2":1},"challengeScore":1,"score":3,"total":6,"feedbackItems":{"1":"md"},"challengeFeedback":"md","summary":"…","wrongConcepts":["…"]}
  ```
- Each question scores 0–2, so `total` = 2 × the number of questions.
- The challenge is a bonus outside the total.
- **How the task uses it:**
  - It closes the previous edition's quiz by recording `score/total` (or "partial") and adding `wrongConcepts` to its log.
  - It writes `feedback/<quiz-id>.json`.
  - If `grading` exists, it doesn't write new feedback; it only records the score.

### `user/reading/<edition-id>.json`

```json
{"schema": 1, "read": true, "readAt": "2026-10-31T23:10:26.881Z",
 "progress": 0.42, "anchor": {"block": 37, "offset": -12}, "updatedAt": "…"}
```

- `anchor.block` is the `data-b` index. It's stable while `edition.html` is unchanged; the importer assigns it deterministically in document order.
- `offset` is in CSS px at write time. Treat it as approximate across devices.

### `user/control/schedule.json`

```json
{"schema": 1, "skips": ["2026-11-02"], "delays": {"2026-11-05": "2026-11-05T19:46"},
 "pausedUntil": null, "updatedAt": "…"}
```

How the task applies it when a slot fires (this is the task's Step 0):

- If the slot date is in `skips`, or `pausedUntil` is later than the slot date: **skip.** The task writes `status/run.json` with state `skipped`.
- If the slot date is in `delays`: the task schedules a one-off run at that local time and writes state `delayed` with `until`. At that time it produces the slot's edition.
- Otherwise it produces the edition as usual.

Rules for the app:

- **Delays:** the new time must be at least 15 minutes from now and end at least 1 hour before the next slot.
- **Pruning:** drop entries older than 7 days when rewriting the file.
- **Pause:** `pausedUntil` is a date. Every slot dated before it is skipped.

### `user/requests/<request-id>.json`

```json
{"schema": 1, "id": "r3k9x2ab1", "type": "now", "format": "spotlight", "audience": "me",
 "text": "optional focus", "createdAt": "…", "source": "android"}
```

```json
{"schema": 1, "id": "n3k9x2cd2", "type": "next", "text": "More on SSM generalization", "createdAt": "…", "source": "android"}
```

- **Immutable** once written.
- **Cancel** a request by deleting the file before `status/requests/<id>.json` exists. Requests that are done, declined or failed stay; the app may hide old ones.
- **"now"** asks for an edition immediately, in a `format` (`"spotlight"` or `"issue"`) for an `audience` (`"me"` skips the friends' copy). The task takes the oldest pending "now" request created less than 30 minutes before the run. Firing the task: see 05.
- **"next"** is a wish for upcoming regular editions. The task uses it when it fits, then writes an outcome.

### `user/profile.json` (added in v1.1)

The reader's profile and topic weights, edited in the app under Settings → Profile & interests.

```json
{"schema": 1,
 "about": "who the reader is: studies, lab, job, what they are fluent in",
 "research": "their current research",
 "knows": "what they already know well",
 "wants": "what they want from the digest, and topics that win a tie",
 "interests": [
   {"topic": "Learning theory & generalization", "level": 5, "detail": "PAC-Bayes, NTK, double descent"},
   {"topic": "Representation learning & geometry", "level": 2.5, "detail": "self-supervised/contrastive"}
 ],
 "updatedAt": "2026-11-03T10:00:00Z"}
```

- `level` is 1–5 in steps of 0.5. It replaces the hard-coded weights in the task's topic selection: treat it as sampling frequency across editions, exactly as the task's ratings work today. Landmarks are covered whatever the level.
- `about`, `research`, `knows` and `wants` replace the task's "Who Ofir is" section. They are personal: never put them in the friends' copy.
- If the file is missing, the task keeps using its built-in profile and weights.
- `schedule` (added in v1.2, optional): `{"tz": "Asia/Jerusalem", "issue": {"weekday": 4, "time": "07:46"}, "spotlight": {"weekday": 1, "time": "07:46"}}`. ISO weekdays; either slot may be `null` (off). It is what the person chose at setup; the scheduled task's own schedule is set from it. Since v1.3 it also has `issueDays` and `spotlightDays`: every chosen weekday for each kind (either may be empty), all at the same start time; `issue` and `spotlight` are then the first of each, kept for older readers.
- Since v1.4, optional and left out while unset: `title` (the digest's name, on every masthead; default "ML Paper
  Digest"), `focus` (`"papers"`, the default: research papers; or `"general"`: articles, news, blogs, anything the
  subjects call for), `sources` (free text: sources liked and avoided), `style` (free text: depth, math, length,
  tone) and `quiz` (`false` for editions without a quiz). The app fills them from an interview in Claude.
- Read it at the start of every run (with the schedule and requests).

### Digests set up from the app (added in v1.2)

The app's guided setup makes a new private repo and writes `DIGEST.md` (the scheduled task's full instructions,
from `app/src/main/assets/setup/DIGEST.md`) and `README.md` into it. The person's scheduled task is created with the
prompt "Read DIGEST.md in the repository and follow it exactly. Push to the main branch." It keeps its log in
`status/log.md` and never sends email.

**Starting a run now.** After writing `user/requests/<id>.json` with `type: "now"`, the app opens a GitHub issue
labeled `digest-now` (title "Digest request: …", body naming the request id). The scheduled task has a GitHub
trigger on "issue opened" with that label, takes the request as usual, and closes the issue when done. The API
trigger (05) still works for digests that have one.

---

## Links into the app

- **Email links:** each edition's email links to `https://claude.ai/artifact/MDLJ8Dg48Aqg9LGU1E331S#<edition-id>`, the web Desk.
- **Intent filter:** the app keeps an intent filter for that exact path, like the wrapper's `LinkActivity`, and routes `#<edition-id>` to the reader.
- **Opening by default:** claude.ai can't be verified for App Links. Android opens these links in the browser until Ofir enables them under Settings → Apps → Digest Desk → Set as default → Supported web addresses. The app should explain this once, with a button to that settings screen (`Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS`, API 31+).
- **Custom scheme:** also support `digestdesk://edition/<edition-id>` for in-app or widget use.

## Migrating from the web Desk database

| Desk (artifact database) | Data repo |
|---|---|
| `editions/<id>` doc + published file `editions/<id>.html` | `editions/<id>/edition.json` (with `file: "edition.html"`) + `editions/<id>/edition.html` |
| `saved/<pid>` | `user/saved/<file key>.json` (see Conventions → File key) |
| `quiz/<id>` (mcq or open, including app grading fields) | `user/quiz/<id>.json`. Open-quiz grading fields move under `grading`, and session feedback moves to `feedback/<id>.json`. |
| `reading/<id>` | `user/reading/<id>.json` |
| `control/schedule` | `user/control/schedule.json` |
| `control/status` | `status/run.json` |
| `requests/<id>` with a `status` field | `user/requests/<id>.json` (no status) + `status/requests/<id>.json` once claimed |

`seed-data-repo/` is this migration applied to the Desk's state on 2026-11-01. The Cowork chat will re-run it at cutover, to bring over anything added since.

## Changelog

- **v1** (2026-11-01): initial contract.
- **v1.2** (2026-11-04): digests set up from the app: `DIGEST.md` and `README.md` written by the app at setup, `status/log.md` kept by the task, `schedule` in `user/profile.json`, and `digest-now` issues to start a run. Nothing changes for a task that doesn't use them.
- **v1.1** (2026-11-03): add `user/profile.json` (app-owned): the reader's profile and 1–5 topic weights. The task reads it each run and uses it in place of its built-in "Who Ofir is" section and Step 3 ratings; it falls back to those when the file is missing.
- **v1.3** (2026-11-05): `issueDays` and `spotlightDays` in the profile's `schedule`, so a reader can have several Issue or Spotlight days, or none of one kind. Additive: `issue` and `spotlight` stay.
- **v1.4** (2026-11-08): general digests. Optional `title`, `focus`, `sources`, `style` and `quiz` in `user/profile.json`; with `focus: "general"` the items in `papers[]` are articles, tagged FRESH, ANALYSIS or BACKGROUND, and `quiz` may be `null` when the reader wants none. Additive: a profile without these fields is an ML Paper Digest with a quiz, as before. The app now connects with a fine-grained key limited to the one repository (contents and issues), instead of signing in with access to every repository.
