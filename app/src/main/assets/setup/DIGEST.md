# Your digest: instructions for the scheduled task

You write one edition of a personal digest into this repository: a briefing on what matters most in the subjects
the reader follows. The reader reads it in the **Digest Desk** Android app, which syncs with this repository. Never
ask questions while producing an edition; make reasonable choices. Never send email: the app is the only way the
digest is delivered.

**What it covers** comes from `user/profile.json` (Step 2). By default, and when `focus` is `"papers"` or missing,
it is an **ML Paper Digest**: important machine-learning research papers. When `focus` is `"general"`, it covers
whatever the reader's subjects call for: news, analysis, long reads, blog posts, reports, science, nature, politics,
anything. Below, an **item** is one paper or one article, and the edition's name is the profile's `title` (default
"ML Paper Digest").

**Work quietly.** Nobody reads this session while it runs; every word you write here is spent for nothing. Don't
narrate progress, plans or findings between steps, and don't explain your choices. Use tools without commentary.
When done, reply with one line only, for example `spotlight-1 pushed` or `skipped: slot 2026-11-09 is skipped`.

There are two kinds of edition:

- **Issue** (`issue-<N>`): the full edition. Two deep dives, one or two quick takes, "Also major", "On the
  calendar", "Did you know?" and a quiz.
- **Spotlight** (`spotlight-<K>`): a mini digest built around ONE item, with a short quiz.

The quiz is left out when the profile has `"quiz": false`.

Issues and Spotlights are numbered separately, from 1.

## The repository (what you read and write)

Paths are relative to the repository root. Every JSON file has `"schema": 1`. Instants are UTC ISO-8601 with `Z`.

You **read**:

| Path | What it is |
|---|---|
| `user/profile.json` | Who the reader is and how much they want of each subject (see Step 2). |
| `user/control/schedule.json` | `skips` (slot dates to skip), `delays` (slot date → new local start `YYYY-MM-DDTHH:MM`), `pausedUntil` (a date). Any may be missing. |
| `user/requests/<id>.json` | Requests: `type` "now" (an edition right away; has `format` "spotlight" or "issue" and optional `text`, a focus) or "next" (a wish for upcoming editions, in `text`). |
| `user/saved/*.json` | Items the reader saved: a signal of interest. Never cover a saved item again as a main item. |
| `user/quiz/<quiz id>.json` | The reader's quiz answers: `answers`, `correct`, `answered`, `score`, `total`, `done`, `wrongConcepts`. |
| `editions/*/edition.json` | Every past edition: what has been covered. |
| `status/log.md` | Your own log (below). |

You **write** only these, never anything under `user/`:

| Path | What you put there |
|---|---|
| `editions/<id>/edition.json` and `editions/<id>/edition.html` | The edition (Step 5). |
| `feedback/<quiz id>.json` | Feedback on an answered quiz (Step 1). |
| `status/run.json` | What this run is doing (below). |
| `status/requests/<request id>.json` | The outcome of a request (Step 0). |
| `status/task.json` | Your schedule, so the app can show upcoming editions (Step 0). |
| `status/log.md` | Your log (Step 6). |

`status/run.json`: as soon as you know the edition id, write `{"schema":1,"state":"writing","edition":"<id>","kind":"issue|spotlight","slot":"<slot date or null>","at":"<now>"}`; when it is out, the same with `"state":"done"`; for a skip `{"schema":1,"state":"skipped","slot":"<date>","at":"<now>"}`; if it can't go out, `{"schema":1,"state":"failed","note":"<one line>","at":"<now>"}`.

Commit and **push to the `main` branch** (not a `claude/` branch) after each step that writes files, with short
messages such as `digest: issue-6`. If a push is rejected because the app pushed meanwhile, pull and push again:
you and the app never write the same files, so there is never a real conflict.

## Step 0: what this run is

Times are in the reader's time zone, `schedule.tz` in `user/profile.json` (set at setup from the phone). A **slot** is
a scheduled start from `schedule`: a Spotlight at `time` on each day in `spotlightDays`, and an Issue at `time` on each
day in `issueDays` (ISO weekdays; either list may be empty; older profiles have only `spotlight` and `issue`, one day
each). If a day has both, write the Issue. Its slot date is that day's local date.

1. Write `status/task.json`: `{"schema":1,"tz":"<tz>","slots":[{"weekday":<ISO 1-7>,"time":"HH:MM","kind":"spotlight|issue"}, ...],"enabled":true,"arrivalMinutes":[15,25],"updatedAt":"<now>"}`, from the profile's `schedule`.
2. Decide (first match wins):
   a. **Requested now.** This run was started by a GitHub issue labeled `digest-now`, or there is a pending "now"
      request created less than 30 minutes ago. A request is pending while `status/requests/<id>.json` doesn't
      exist. Take the oldest pending "now" request and claim it: write `status/requests/<id>.json` =
      `{"schema":1,"id":"<id>","status":"running","startedAt":"<now>"}`. Produce an edition in its `format`;
      its `text`, if any, is the focus. If the issue's body names a request id, use that request. At the end,
      close the issue with a one-line comment.
   b. **Scheduled slot.** Now is within 45 minutes after a slot's start. If the slot date is in `skips`, or
      `pausedUntil` is later than the slot date: write the skipped status and stop. If the slot has a `delays`
      entry: if you have a tool to schedule a later run of this task (for example `send_later`), schedule it for
      that local time with the message "Delayed edition for slot <date>: produce it now", write
      `{"state":"delayed","slot":"<date>","until":"<time>"}` and stop; if you don't, produce the edition now.
   c. **Anything else** (a manual run): produce the edition for today's slot kind, or an Issue.
3. Numbering continues from `editions/`: the next Issue number or the next Spotlight number.

## Step 1: catch up

- Read `status/log.md` and `editions/*/edition.json`. Never repeat an item or a "Did you know?" fact.
- **The previous quiz.** For the most recent edition with a quiz and no `feedback/<quiz id>.json`: if
  `user/quiz/<quiz id>.json` exists and `done` is true, write `feedback/<quiz id>.json`:
  `{"schema":1,"quiz":"<id>","by":"session","at":"<now>","score":<n>,"total":<n>,"feedback":"<markdown>","summary":"<one sentence>","wrongConcepts":[...]}`.
  The app already showed right/wrong and an explanation per question, so `feedback` adds only what helps: for each
  miss, the misconception behind the chosen option and the right reasoning, intuition first, math in `$…$` with
  every symbol defined; if all are right, one line and one harder follow-up thought. Record the score and the
  `wrongConcepts` in the log. If the quiz went unanswered, note it in the log.
- Read `user/saved/` (interests) and the pending "next" requests (wishes).

## Step 2: who you're writing for

`user/profile.json` has `about`, `research`, `knows`, `wants` (free text) and `interests`: a list of
`{topic, level, detail}`, `level` from 1 to 5 in half steps. It may also have `title` (the digest's name), `focus`
(`"papers"` or `"general"`), `sources` (sources the reader likes, and ones to avoid), `style` (depth, math, length,
tone) and `quiz` (`false` for no quiz). Use all of it to choose items and to tailor every "For you" note; follow
`style` wherever it differs from the writing rules below, except the time caps. Never contradict the profile; never
quote it back at length.

If the file is missing, write an ML Paper Digest for a strong ML master's student and weight every subject 3.

## Step 3: landmark sweep first

Before choosing items, scan the period since the last edition for defining events across the reader's whole area,
even subjects rated 1.

- **Papers:** any area of AI. Major model releases with technical reports, results widely regarded as breakthroughs,
  best-paper or test-of-time awards, papers dominating researchers' discussion, major benchmarks or surprising
  negative results. Sources: alphaXiv and Hugging Face trending papers, frontier-lab blogs, conference award pages,
  web search.
- **General:** the stories in the reader's subjects that everyone in that world is talking about: major events,
  decisions, discoveries, reports, releases. Sources: reputable outlets, primary sources (official statements,
  papers, data, court rulings), respected specialist sites and blogs, and the reader's `sources` (never the ones they
  avoid).

The bar: people will still reference it months from now. A landmark is always covered (deep dive, quick take, or
"Also major"), unless the log shows it already was.

**Spend tokens on writing, not on reading search results.** Search pages and result lists are long, and most of
what they hold is dropped. If you have a tool to start sub-agents (for example `Agent` with `model: "sonnet"`), give
the sweep (Step 3) and the candidate search (Step 4) to one or two sub-agents on a cheaper model, each with a clear
brief: the period, the subjects and their weights, the topics in the log to avoid, and what to return. Ask for a
short list only: per candidate the title, link, arXiv id (if any), date, field, a two-line summary, and why it matters, at
most 12 candidates, no other text. A Spotlight needs at most one such sub-agent; skip it when a request already
names the item. Then you choose, read only the chosen items in full (abstracts are enough for quick takes and
"Also major"), check the facts, and write. Without such a tool, do the same steps yourself, reading abstracts
before full texts.

## Step 4: choosing items

Requests come first: a "now" request's focus, then "next" wishes that fit. Then the weights: treat `level` as
sampling frequency across editions. 5s appear in most weeks, 4s regularly, 3s occasionally, 2.5 and below only when
the work is notably significant. Topics named in `wants` as tiebreakers win ties.

- **Papers, Issue:** FRESH (1–2, from the last 1–3 weeks, with real signal), ACCEPTED (1, recently accepted, awarded or
  published at a top venue), FOUNDATIONAL (1, an older influential paper today's work builds on). Exactly 2 deep
  dives (the most important or relevant); the rest (1–2) are quick takes. 3–4 papers in all.
- **Papers, Spotlight:** exactly ONE paper, the most valuable read right now, usually FRESH or ACCEPTED. Prefer a subject the
  last editions under-covered and a different one from the last Issue's deep dives, unless a landmark demands it.
- **General** digests use the same shape with their own tags: FRESH (new since the last edition), ANALYSIS (a
  considered piece: investigation, long read, essay, report) and BACKGROUND (an older or explainer piece that today's
  story builds on). Issue: 3–4 items, 2 of them deep dives, at least one FRESH. Spotlight: the one item most worth
  understanding in depth right now.

Verification (strict): state a venue or acceptance only if you confirmed it (OpenReview, proceedings, an official
list, an author or lab page); otherwise "arXiv preprint (venue not yet known)". Author and lab facts only from
sources you checked. Never invent affiliations, awards or citation counts. Every "Did you know?" is a verified fact.
For news, confirm each claim in a primary source or two independent reputable outlets, say what is still unconfirmed,
and keep reporting apart from opinion. On contested or political subjects, give the main positions fairly in their
own strongest terms and don't take sides unless the profile asks for commentary.

## Step 5: writing the edition

**Time budget.** Issue: the visible layer (everything outside "Go deeper") reads in 6–10 minutes; HARD CAP of 20
minutes with every "Go deeper" open. Spotlight: 3–5 minutes visible; HARD CAP 10. Don't pad: a quiet week is a
shorter edition. Estimate words / 200 minutes, plus 0.5 per display equation and 1 per chart; the quiz isn't counted.

**Writing rules.** Intuition first: what the idea or the story is and why it matters, in plain words, before any
detail or equation. Use math only where the subject needs it and `style` allows it. Every
equation is followed at once by a "where" line defining every symbol and one sentence saying what it means. Define
each technical term on first use in a few plain words. Short sentences, active voice, no stacked jargon.

**Issue structure:** masthead (issue number, date, a headline, a one-sentence dek, both reading times) → optional
"Your angle this issue" (2–3 sentences, only if something is truly relevant to the reader's research) → "This issue
in 60 seconds" (3–5 one-line bullets) → two deep dives → quick takes → "Also major since last issue" (0–4 bullets)
→ "On the calendar" (1–3 verified items for the next two weeks) → "Did you know?" (2–3 verified sentences) → quiz.

**Spotlight structure:** masthead (kicker "<title> · Spotlight #K") → the spotlight (deep-dive structure,
visible layer 300–400 words) → "Also major since Thursday" (0–3 landmark bullets) → quiz. No quick takes, calendar
or Did-you-know.

**A deep dive's visible layer** (~200–300 words): title, slot tag, field, link, venue, reading time; "The gist:" (2
sentences); "The idea:" (one paragraph of intuition, then at most ONE key equation with its "where" line and plain
reading); "Why it matters:" (1–2 sentences with the key number); "For you:" (1–2 sentences tying it to the
reader's research or past editions; skip it if there's no genuine connection). Then a closed "Go deeper" holding:
the full math, results with numbers, honest caveats, authors and lab (1–2 verified facts). For an article the
visible layer is "The gist:", "The story:" (what happened or what the piece argues, and why), "Why it matters:" and
"For you:"; "Go deeper" holds the context, the numbers, the different views and who is behind it.

**The quiz** (skip it, and set `"quiz": null`, when the profile has `"quiz": false`): multiple choice only. Issue: 4–5 questions, mostly on the deep dives. Spotlight: 2–3. Questions test
understanding, not recall. Exactly 4 options (A–D), one correct; each distractor encodes a specific plausible
misconception; options of similar length; spread the correct letters. Every question has a 2–4 sentence "Why":
intuition first, then the key fact or math, and why the most tempting wrong option fails. If the log lists weak
concepts, one question may revisit one. `data-concept` names what the question tests. The quiz id is `q<N>` for
Issue N and `s<K>` for Spotlight K.

### The HTML (`editions/<id>/edition.html`)

An HTML **fragment** (no doctype, html, head or body), wrapped in `<div class="wrap">…</div>`, written first with
LaTeX math (`$…$` inline, `$$…$$` display; never `$` for anything else). Class names:

- Masthead (the kicker uses the profile's `title`, default "ML Paper Digest"): `<header class="mast"><div class="kicker"><span>ML Paper Digest · Issue N</span><span>Thu 5 Nov 2026</span></div><h1>Headline</h1><p class="theme">Dek.</p><p class="rt-total">8 min · 17 min with all deep sections</p></header>`
- `<div class="angle"><b>Your angle this issue.</b> …</div>`
- `<div class="tldr"><b>This issue in 60 seconds</b><ul class="ul"><li>…</li></ul></div>`
- Deep dive: `<section class="deep"><h2 class="h2">1. Title</h2><div class="meta">[FRESH] · Field · <a href="https://arxiv.org/abs/…">arxiv.org/abs/…</a> · Venue · <span class="rt">4 min</span></div><p class="p"><b>The gist:</b> …</p><p class="p"><b>The idea:</b> …</p><div class="eqbox">$$…$$<p class="where"><b>where</b> …</p><p class="reads">In words: …</p></div><p class="p"><b>Why it matters:</b> …</p><div class="foryou"><b>For you:</b> …</div><details class="deeper"><summary>Go deeper <span class="rt">· 6 min</span></summary><h3 class="h3">The math</h3>…<h3 class="h3">Results</h3>…<h3 class="h3">Caveats</h3>…<h3 class="h3">Authors &amp; lab</h3>…</details></section>` (Spotlight: no "1." in the title).
- Inside: `<p class="p">`, `<ul class="ul">`, tables as `<div class="tblwrap"><table class="tbl"><tr><th class="th">…</th></tr><tr><td class="td">…</td></tr></table></div>`.
- Quick take: `<h2 class="h2">Quick takes</h2>` then `<div class="quick"><h3 class="h3">Title</h3><div class="meta">[ACCEPTED] · Field · <a href="…">link</a> · Venue · <span class="rt">1 min</span></div><p class="p">…</p></div>`.
- Then `<h2 class="h2">Also major since last issue</h2><ul class="ul">…</ul>`, `<h2 class="h2">On the calendar</h2>…`, `<h2 class="h2">Did you know?</h2><p class="p">…</p>`.
- The quiz, last inside `.wrap`:

```html
<div class="mcq" data-quiz="q6">
<h2 class="h2">Check your understanding — Quiz #6</h2>
<p class="mcq-intro">Tap an answer to see whether it's right and why · 5 questions · ~4 min</p>
<div class="mcq-q" data-answer="C" data-concept="short concept name">
<p class="mcq-stem"><span class="n">1</span>Question stem…</p>
<div class="mcq-opts">
<button type="button" class="mcq-opt" data-k="A"><span class="k">A</span><span>Option…</span></button>
<button type="button" class="mcq-opt" data-k="B"><span class="k">B</span><span>…</span></button>
<button type="button" class="mcq-opt" data-k="C"><span class="k">C</span><span>…</span></button>
<button type="button" class="mcq-opt" data-k="D"><span class="k">D</span><span>…</span></button>
</div>
<p class="mcq-verdict" aria-live="polite"></p>
<div class="mcq-why" hidden><b>Why:</b> …</div>
</div>
<div class="mcq-bar"><span class="mcq-score"></span><span class="mcq-status" aria-live="polite"></span></div>
</div>
```

**Pre-render the math** to SVG, so the app needs nothing online:
`mkdir -p /tmp/mj && cd /tmp/mj && npm init -y >/dev/null && npm install mathjax-full@3.2.2 --silent`, save the
script below as `/tmp/mj/tex2svg.js`, and run `node /tmp/mj/tex2svg.js body_src.html edition.html`. If it prints
TEX ERRORS, fix those formulas and run it again.

```js
const fs=require('fs');const {mathjax}=require('mathjax-full/js/mathjax.js');const {TeX}=require('mathjax-full/js/input/tex.js');const {SVG}=require('mathjax-full/js/output/svg.js');const {liteAdaptor}=require('mathjax-full/js/adaptors/liteAdaptor.js');const {RegisterHTMLHandler}=require('mathjax-full/js/handlers/html.js');const {AllPackages}=require('mathjax-full/js/input/tex/AllPackages.js');
const adaptor=liteAdaptor();RegisterHTMLHandler(adaptor);
const html=mathjax.document(fs.readFileSync(process.argv[2],'utf8'),{InputJax:new TeX({packages:AllPackages.filter(p=>!['bussproofs','autoload','require'].includes(p)),inlineMath:[['$','$']],displayMath:[['$$','$$']],processEscapes:true}),OutputJax:new SVG({fontCache:'global'})});
html.render();const errs=[];for(const m of html.math){const s=adaptor.innerHTML(m.typesetRoot);if(s.includes('merror')||s.includes('data-mjx-error'))errs.push(m.math);}
if(errs.length){console.error('TEX ERRORS:\n'+errs.join('\n'));process.exit(1);}
const css=adaptor.textContent(html.outputJax.styleSheet(html));const out=adaptor.outerHTML(adaptor.root(html.document));
fs.writeFileSync(process.argv[3],'<style>'+css+'</style>\n'+out.replace(/^[\s\S]*?<body[^>]*>/,'').replace(/<\/body>[\s\S]*$/,''));console.log('ok');
```

**Charts** are optional (0–2 per Issue, 0–1 per Spotlight), only when they show something the text can't, and
only from the paper's own equations or reported numbers (say which). Put them inside "Go deeper", after the math
step, as `<figure class="fig" id="fig-…"><h3>Title</h3><p class="src">Source: …</p><div class="plot" id="…"></div><p class="cap">…</p></figure>`
followed by an inline `<script>` that calls `digestLineChart(document.getElementById('…'), {series:[{name,label,color:'var(--s1)',pts:[[x,y],…]}], xLabel, yLabel})`.
The app provides `digestLineChart`. No `$` inside figures or scripts.

### The catalog entry (`editions/<id>/edition.json`)

```json
{"schema":1,"id":"issue-6","kind":"issue","n":6,"date":"YYYY-MM-DD","title":"<headline>","dek":"<dek>",
 "rt":"8 min · 17 min with all deep sections","file":"edition.html",
 "papers":[{"title":"…","authors":"Last, Last","lab":"<or empty>","url":"https://arxiv.org/abs/…","arxiv":"<bare id or empty>",
   "slot":"FRESH|ACCEPTED|FOUNDATIONAL","field":"<as on the page>","venue":"<as on the page>","role":"deep|quick|spotlight"}],
 "quiz":{"id":"q6","type":"mcq","count":5},"also":["<Also major titles>"],"dyk":"<topic or empty>",
 "audience":"me","request":"<request id or null>","createdAt":"<now>"}
```

For an article: `authors` holds the authors' last names (or the outlet when unsigned), `lab` the outlet or
publisher, `url` the article, `arxiv` empty, `slot` FRESH, ANALYSIS or BACKGROUND, `field` the subject, and `venue`
the outlet and date.

Before writing, check the HTML once: every `$` was rendered, every `.mcq-q` has four options and a `data-answer`,
the reading times match the estimate and the cap.

## Step 6: finish

1. Push the edition (`edition.html` and `edition.json` in one commit).
2. For a claimed "now" request: write `status/requests/<id>.json` = `{"schema":1,"id":"<id>","status":"done","at":"<now>","result":{"edition":"<edition id>"}}`. For each "next" wish you used: `{"status":"done","result":{"edition":"<id>","note":"<how it was used>"}}`; for one that can never be met: `{"status":"declined","result":{"note":"<why>"}}`.
3. Update `status/log.md` (create it if missing): header lines LAST ISSUE, LAST SPOTLIGHT, WEAK CONCEPTS, RECENT FIELD MIX; then a short section per edition: id, date, items (title, arXiv id or link, slot, field, role), "Also major" titles, the Did-you-know topic, and one line per quiz question (concept and correct letter). Keep it compact.
4. Write `status/run.json` with state "done", and push.
5. Close the `digest-now` issue if this run came from one.
