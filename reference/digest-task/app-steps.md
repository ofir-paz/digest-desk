# Digest task: the instructions that touch the app

These are excerpts from the scheduled digest task's instructions as of 2026-11-01. They are verbatim apart from the headings.

- Today they target the **web Desk** (an artifact database and its files).
- The native app's contract is `docs/04-data-contract.md`. At cutover, the Cowork chat rewrites these steps to use the data repo (`docs/05-digest-task.md`).
- Read them to understand behavior. Don't treat them as the contract.


## Step 0: schedule controls and requests

The app: https://claude.ai/artifact/MDLJ8Dg48Aqg9LGU1E331S. Use the ArtifactData tool (load it with ToolSearch) with url = the app for every read and write below. Pin every change to an existing document with `if_version` = the `version` you read (omit it only when creating a document). Times are Asia/Jerusalem (`TZ=Asia/Jerusalem date`). A "slot" is a scheduled start, Monday 07:46 (Spotlight) or Thursday 07:46 (Issue); its slot date is that day's date (YYYY-MM-DD).
1. Read the controls: action "get", collection "control", doc_id "schedule". Fields (any may be missing): `skips` (slot dates to skip), `delays` (an object mapping a slot date to a new local start time "YYYY-MM-DDTHH:MM"), `pausedUntil` (a date; every slot dated before it is skipped).
2. Read open requests: action "query", collection "requests", query {"where": [["status", "==", "pending"]]}. Each has `type` ("now" or "next"), `text` (a focus or wish, may be empty) and `createdAt`; a "now" request also has `format` ("spotlight" or "issue") and `audience` ("me" or "all").
3. Decide what this run is (first match wins):
   a. **Delayed slot**: this session was woken by a message starting "Delayed edition" → produce that slot's edition now (Monday slot → Spotlight, Thursday slot → Issue), for everyone as usual.
   b. **On-demand**: a pending "now" request created less than 30 minutes ago (the oldest, if several) → claim it: action "update", data {"status": "running", "startedAt": "<ISO now>"}, with its version as if_version (if that fails because the version changed, read it again and claim it only if it is still pending). Produce an edition in its `format`. Audience "me" means Ofir only: skip the friends' page and the friends' email (Steps 5.9 and 6.2). Its `text`, if any, is the focus: pick the paper(s) that best serve it, still under every verification and no-repeat rule. Numbering continues the normal sequence (the next Issue or Spotlight number).
   c. **Scheduled slot**: otherwise, if now is within 45 minutes after today's slot: if the slot date is in `skips`, or `pausedUntil` is later than the slot date, write the status (item 5) with state "skipped" and stop: no edition, no emails, no log change. If the slot date has an entry in `delays`, call send_later (initiation "human_schedule") at that local time converted to UTC, with the message "Delayed edition for slot <date> (<Spotlight|Issue>): produce it now (Step 0, case a).", write the status with state "delayed" and `until` = the new time, and stop. Otherwise produce the slot's edition.
   d. **Anything else** (a manual run with no fresh request): produce the edition for today's weekday (Monday → Spotlight, any other day → Issue).
4. Pending "next" requests are Ofir's wishes for upcoming regular editions (cases a, c and d, not b). Weigh them in Step 3 when they fit the edition and the verification rules. After delivery, set each one you used to {"status": "done", "result": {"edition": "<edition id>", "note": "<one line on how it was used>"}} and each one that can never be met to {"status": "declined", "result": {"note": "<why, one line>"}}; leave the rest pending. When a claimed "now" request's edition is out, set it to {"status": "done", "result": {"edition": "<edition id>"}}.
5. Status for the app (it shows "being written" from this): collection "control", doc_id "status" (read it first; pass its version, or omit if_version if it doesn't exist). Once you know the edition number (after Step 1), set {"state": "writing", "edition": "<edition id>", "kind": "issue" or "spotlight", "slot": "<slot date or null>", "at": "<ISO now>"}; after delivery set state "done" with the same fields; for a skip or delay {"state": "skipped" or "delayed", "slot": "<date>", "until": "<new local time, delays only>", "at": "<ISO now>"}; if the edition cannot go out, {"state": "failed", "note": "<one line>", "at": "<ISO now>"}.
If the app can't be read at all, carry on as a normal run by weekday and say so at the top of the session output.
Edition ids are `issue-<N>` and `spotlight-<K>`; quiz ids stay `q<N>` and `s<K>`.


## Step 1 (app parts): closing the previous quiz, reading saved papers

**Close the previous edition's quiz.** Find the most recent edition whose quiz is still PENDING and read its saved answers from the app: ArtifactData action "get", url = the app, collection "quiz", doc_id = its quiz id (Issues #1–#5 have written-answer quizzes with ids q1–q5; Ofir can answer those in the app too, and the app grades them with the same fields). If the document exists and `answered` is above 0, record "Quiz <id>: <score>/<total>" (add "(partial)" if `done` is false) and add its `wrongConcepts` to Weak concepts; otherwise mark it "EXPIRED (unanswered)". For a quiz that lived on its own page before the app, fall back to that page's URL when the app has no document. Remember whether it went unanswered (needed in Step 4).
**Read Ofir's saved papers**: ArtifactData action "list", url = the app, collection "saved". These are papers he flagged as important: use them as a signal of his interests ("For you" links, follow-ups, choosing between candidates), and never cover a saved paper again as a main paper.


## Step 4: the quiz rules and markup

Questions test understanding, not recall: why something works, what changes if an assumption changes, which reading of an equation is right, how a result connects to another idea. Rules:
- Exactly 4 options (A–D) and exactly one correct answer. Each distractor encodes a specific, plausible misconception (e.g. confusing the zero-init and random-init solutions), never filler. Options have similar length and style, so length gives nothing away. Spread the correct letters across A–D.
- If the log lists Weak concepts, one question may revisit one (spaced repetition); set its `data-concept` to that same concept.
- Every question has a "Why" explanation of 2–4 sentences: intuition first, then the key fact or math (any symbol defined), and one clause saying why the most tempting wrong option fails.
- LaTeX is allowed in stems, options and explanations (it goes through MathJax with the rest of the page).
- `data-concept` is a short name for what the question tests (used for the Weak-concepts log).
- The quiz id is `q<N>` for Issue #N and `s<K>` for Spotlight #K.
Markup, placed last inside `.wrap` in body_src.html:
```html
<div class="mcq" data-quiz="q6">
<h2 class="h2">Check your understanding — Quiz #6</h2>
<p class="mcq-intro">Tap an answer to see whether it's right and why · 5 questions · ~4 min</p>
<div class="mcq-q" data-answer="C" data-concept="short concept name">
<p class="mcq-stem"><span class="n">1</span>Question stem…</p>
<div class="mcq-opts">
<button type="button" class="mcq-opt" data-k="A"><span class="k">A</span><span>Option text…</span></button>
<button type="button" class="mcq-opt" data-k="B"><span class="k">B</span><span>…</span></button>
<button type="button" class="mcq-opt" data-k="C"><span class="k">C</span><span>…</span></button>
<button type="button" class="mcq-opt" data-k="D"><span class="k">D</span><span>…</span></button>
</div>
<p class="mcq-verdict" aria-live="polite"></p>
<div class="mcq-why" hidden><b>Why:</b> …</div>
</div>
<!-- more .mcq-q blocks -->
<div class="mcq-bar"><span class="mcq-score"></span><span class="mcq-status" aria-live="polite"></span></div>
</div>
```
For a Spotlight the heading is "Check your understanding — Spotlight #K quiz". The app makes the options tappable, shows right/wrong and the explanation at once, and saves answers to the app's database document `quiz/<quiz id>` with fields `answers`, `correct`, `answered`, `score`, `total`, `done`, `wrongConcepts`, `updatedAt` (plus `feedback` once feedback exists). The quiz component in Step 5 does the same on the standalone page used for the check and the fallback.


## Step 5, item 2: edition HTML class names

2. Write Ofir's edition body to /tmp/digest/body_src.html, with math as LaTeX: `$...$` inline and `$$...$$` display (one equation per `$$…$$`). Never use `$` for anything else. Use these class names, which the stylesheet below styles:
   - Masthead: `<header class="mast"><div class="kicker"><span>ML Paper Digest · Issue N</span><span>Thu 5 Nov 2026</span></div><h1>THEME AS A HEADLINE</h1><p class="theme">One-sentence dek.</p><p class="rt-total">8 min · 17 min with all deep sections</p></header>` (Spotlight kicker: "ML Paper Digest · Spotlight #K").
   - Unanswered-quiz line: `<p class="p" style="font-style:italic;color:var(--muted)">The quiz from Issue #N went unanswered.</p>`
   - `<div class="angle"><b>Your angle this issue.</b> …</div>`
   - `<div class="tldr"><b>This issue in 60 seconds</b><ul class="ul"><li>…</li></ul></div>`
   - Deep dive / spotlight: `<section class="deep"><h2 class="h2">1. Title</h2><div class="meta">[FRESH] · Field · <a href="…">arxiv.org/abs/…</a> · Venue/status · <span class="rt">4 min</span></div><p class="p"><b>The gist:</b> …</p><p class="p"><b>The idea:</b> …</p><div class="eqbox">$$…$$<p class="where"><b>where</b> θ is …, λ is …</p><p class="reads">In words: …</p></div><p class="p"><b>Why it matters:</b> …</p><div class="foryou"><b>For you:</b> …</div><details class="deeper"><summary>Go deeper <span class="rt">· 6 min</span></summary> … </details></section>` (on a Spotlight, drop the "1." from the title).
   - Inside "Go deeper": `<h3 class="h3">The math</h3>`, `<h3 class="h3">Results</h3>`, `<h3 class="h3">Caveats</h3>`, `<h3 class="h3">Authors &amp; lab</h3>`, using `<p class="p">`, `<div class="eqbox">` (each with its own `p.where` and `p.reads`), `<ul class="ul">`, tables as `<div class="tblwrap"><table class="tbl"><tr><th class="th">…</th></tr><tr><td class="td">…</td></tr></table></div>`, and chart placeholders `<div data-fig="NAME"></div>`.
   - Quick takes (Thursday): `<h2 class="h2">Quick takes</h2>` then per paper `<div class="quick"><h3 class="h3">Title</h3><div class="meta">[ACCEPTED] · Field · <a href="…">link</a> · Venue · <span class="rt">1 min</span></div><p class="p">…</p></div>`.
   - Sections: `<h2 class="h2">Also major since last issue</h2>` (Monday: "Also major since Thursday"), then On the calendar, then Did you know? (Thursday only).
   - The quiz markup from Step 4, last.
   - Wrap everything in `<div class="wrap">…</div>`.

## Step 5, item 8: adding the edition to the app (web Desk today)

8. **Add the edition to Ofir's app** (instead of a separate page):
   - Work under the session's working directory or scratchpad (the Artifact tool only accepts files there). Copy body_svg.html with the figures filled in to `<dir>/app/<edition id>.html`, and nothing else: no head template, charts.txt or quiz.txt (the app supplies the styles, the chart code and the quiz logic). It must still start with the MathJax `<style>` block and keep the `.wrap` div and the MathJax global-cache `<svg>` exactly as tex2svg-page.js wrote them.
   - Read the app twice with the Artifact tool: action "read", url = the app, with no `path` (this counts as viewing it); then action "read", url = the app, paths ["index.html"] (this saves the page file locally and says where). Publish: Artifact tool, file_path = that saved index.html, unchanged; url = the app; files {"editions/<edition id>.html": "<dir>/app/<edition id>.html"}. Do not pass icon or capabilities; the app's other files (app.js, app.css, charts.js and earlier editions) are kept automatically. Never edit the app's own files.
   - Add the catalog entry: ArtifactData action "set", url = the app, collection "editions", doc_id = the edition id, data {"id": "issue-6", "kind": "issue" or "spotlight", "n": 6, "date": "YYYY-MM-DD", "title": "<headline>", "dek": "<dek>", "rt": "<the masthead reading times, e.g. 8 min · 17 min with all deep sections>", "file": "editions/issue-6.html", "papers": [{"title": "…", "authors": "Last, Last, Last", "lab": "<lab or \"\">", "url": "https://arxiv.org/abs/…", "arxiv": "<bare id like 2611.01234, or \"\">", "slot": "FRESH, ACCEPTED or FOUNDATIONAL", "field": "<as on the page>", "venue": "<as on the page>", "role": "deep, quick or spotlight"}], "quiz": {"id": "q6", "type": "mcq", "count": 5}, "also": ["<Also major titles>"], "dyk": "<Did-you-know topic on Thursdays, else \"\">", "audience": "all" or "me", "request": "<request id or null>", "createdAt": "<ISO now>"}. Authors and labs only from sources you checked.
   - Check: ArtifactData action "get" returns that entry. Ofir's link for this edition is `https://claude.ai/artifact/MDLJ8Dg48Aqg9LGU1E331S#<edition id>`.
   - Fallback: if the app publish or the catalog write fails, publish /tmp/digest/<edition>/index.html as a NEW artifact (icon "article", capabilities {"db": {}}, description "Issue #N of Ofir's ML Paper Digest with typeset LaTeX math and a tap-to-answer quiz: <theme>." or "Spotlight #K of Ofir's ML Paper Digest: <paper title>."), use its URL as Ofir's link (the quiz then saves on that page), and say so at the top of the session output and in the log.

## Step 8: quiz follow-up

All reminders go out by push notification only, using the PushNotification tool (status "proactive", one line, under 200 characters). Never send them by email. If PushNotification is unavailable or reports "not sent", just post the reminder as a short message in this session. Do not fall back to email.

Use the send_later tool (Claude Code Remote scheduled-task tools; initiation "human_schedule") to wake this same session at reminder checkpoints. Compute times in Asia/Jerusalem (check with `TZ=Asia/Jerusalem date` in bash) and pass them as UTC RFC3339. Each checkpoint message must name the quiz id, the app URL (or the fallback page URL) and the Gmail thread ID, so the woken session has what it needs.
Default checkpoint schedule after the edition goes out:
- 13:00 the same day
- 20:30 the same day
- then 08:30 and 20:30 each following day, but never at or after the next edition's start (Monday or Thursday 07:46 Tel Aviv).
Always keep at most one pending checkpoint. Remember its trigger ID so you can cancel it with delete_trigger.

### At each checkpoint (when a send_later message wakes you)
1. Read the log. If a newer edition exists, or this quiz is no longer PENDING, stop: notify nothing and schedule nothing.
2. Read the saved answers: ArtifactData (load with ToolSearch), action "get", url = the app (or the fallback page), collection "quiz", doc_id = the quiz id. Also look in this conversation for answers he typed (e.g. "1B 2D 3A") and treat them the same way.
3. If `done` is true (every question answered): give feedback (below). Otherwise send a push notification, e.g. "ML Digest quiz: 0 of 5 answered, ~4 min. Tap your answers in your Digest Desk (Issue #6)." (use the real counts), then schedule the next checkpoint if one fits before the next edition.

### When Ofir writes in this session
- **Answers typed as letters:** score them against the key in the log/page, give feedback, cancel the pending checkpoint.
- **"done" / "answered":** read the saved answers and give feedback; if nothing is saved, say so and tell him to answer in the Digest Desk while signed in to the Claude app.
- **"snooze" / "snooze until HH:MM" / "snooze Nh":** cancel the pending checkpoint. Schedule a new one at the requested time (default +3h, never later than the next edition). Confirm in one line, and say how many snoozes remain. After 3 snoozes, refuse further snoozes politely and keep the normal schedule.

### Feedback (when the quiz is complete)
The app already showed right/wrong and a short explanation for each question, so keep this short and add only what the page didn't:
- Score line: "<score>/<total>".
- For each wrong answer: name the misconception behind the option he chose, then give the correct reasoning, intuition first, then the math (LaTeX in markdown) with every symbol defined, concisely.
- If all are right, one line saying so, plus one follow-up thought or harder variant to consider (no new quiz).
- If the quiz document already has `feedback` from the app (`feedbackBy` "app": Ofir asked for it there), don't write new feedback; post one line with the score in this session. Otherwise write the feedback into the app so it shows under the quiz: ArtifactData action "update", url = the app, collection "quiz", doc_id = the quiz id, if_version = the version you read, data {"feedback": "<the markdown, with $…$ LaTeX>", "feedbackBy": "session", "feedbackAt": "<ISO now>"}; post it in this session too.
- Send one push notification: "ML Digest quiz: <score>/<total>. Notes on the misses are in your Digest Desk." (skip the push if he is clearly in the session right now).
Then update the log (recreate it as in Step 7): change "Quiz <id>: PENDING" to "Quiz <id>: <score>/<total>", add the `wrongConcepts` to WEAK CONCEPTS (used for future review questions), drop weak concepts he has now answered correctly in a review question, and extend the ANSWERED STREAK (reset it to 0 when a quiz expires unanswered).
After feedback, cancel any pending checkpoint and stop scheduling checkpoints.
