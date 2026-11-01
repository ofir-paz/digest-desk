# Reference material

**Use this for behavior, not design.** The old UI is what Ofir rejected as "an artifact with tabs".

| Folder | What it is | Use it for |
|---|---|---|
| `web-desk/` | The current web Desk: `index.html`, `app.js` (about 97 KB of vanilla JS), the built `app.css`, `charts.js`, and the CSS sources in `css-parts/` | How each feature behaves. In `app.js`, start with: `enhance()` (paper↔section mapping and save buttons), `initMCQ()` and `initOpenQuiz()` (the quiz flows), `grade()` (the written-answer rubric), `upcomingSlots()`, `slotInfo()` and `delaySheet()` (schedule rules), `requestNow()` and `addNext()` (requests), `captureAnchor()` and `restoreAnchor()` (position across fold and unfold), `runScripts()` (running chart scripts after injection). |
| `web-desk/css-parts/` | `app.base.css` (theme tokens at lines 1–30, edition styles `.ed …` at lines 244–333), `charts.css`, `mj.css` | Porting into the reader WebView's `reader.css`. |
| `web-desk/screenshots/` | The web Desk on cover and inner viewports | What the content looks like: masthead, math, charts, quiz. |
| `wrapper-apk/` | The Custom Tab wrapper: manifest, Java, resources, a Gradle-free build script | The adaptive icon resources (`res/drawable`, `res/mipmap-anydpi-v26`, `res/values/colors.xml`) and `LinkActivity`'s intent filter for email links. |
| `icon/` | Icon previews | |
| `fixtures/mcq-quiz.html` | A real multiple-choice quiz fragment with pre-rendered math and its glyph cache (2 questions) | Importer and quiz-UI tests, until real MCQ editions exist (from Spotlight #1). |
| `digest-task/app-steps.md` | Verbatim excerpts of the cloud task's instructions that touch the app | Understanding what the task does today. |
| `desk-export/` | A raw export of the web Desk's database on 2026-11-01 (editions, saved, reading, control) | Already converted into `seed-data-repo/`. |
