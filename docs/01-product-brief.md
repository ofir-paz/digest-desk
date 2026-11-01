# 01: Product brief

## Context

**The digest.** A scheduled Claude task writes it twice a week. Both editions start at 07:46 Asia/Jerusalem, and an edition usually lands 15–25 minutes after the start.

- **Thursday Issue** (`issue-N`): two deep dives, quick takes, "Also major", "On the calendar", "Did you know?" and a quiz.
- **Monday Spotlight** (`spotlight-K`): one paper in depth plus a short quiz. Spotlight #1 is scheduled for Mon 2 Nov 2026.

**How an edition reads.** Each edition has:

- a masthead;
- a visible layer, with "Go deeper" sections that expand;
- LaTeX math, pre-rendered to SVG;
- tables and interactive charts written in JS;
- a quiz.

Issues #1–#5 have **written-answer** quizzes. From Spotlight #1 on, quizzes are **multiple choice**.

**What exists today.** There is a web "Digest Desk", hosted as a claude.ai artifact, with a database for saves, answers and controls. A wrapper APK opens it in a Chrome Custom Tab. Ofir's verdict is that it doesn't feel native: the tabs look like an artifact and the Chrome bar is visible. This app replaces both.

**The reader.** Ofir is a data scientist and ML master's student in deep-learning theory, with strong math. He uses a Galaxy Z Fold 8 Ultra and moves between the cover screen and the inner screen.

## What Ofir asked for (verbatim)

> "an app on my phone that sorts all of the paper digests and has the spot to read them, flag papers as important to save them for later (possibly have it connect with my zotero) and answer there the quizzes. I also want a way there if possible to delay/cancel the next digests, request them immediately or make special requests. My phone is zfold 8 ultra so the app should feel very smooth with the inner screen and outer one."

> "I really wish the app was separated from the claude app with a specific icon for it, instead of just an artifact"

> "The app doesn't feel like a native app. It is visible that it's just like an artifact with tabs. I want it to look more professionaly, like it was made by a senior developer. [...] You can also visibly see that it is a chrome tab from the top bar. I want a native app that uses storage for reading everything offline and that is syncing when connected to internet. I also want that you can toggle the side bar on and off when using the inner screen, so when the side bar is off you have more space for text on the screen. Ontop of that, I want ADHD reader helper options that can be toggled and adjusted."

## Goals

1. **Feels first-class native.** Instant launch, smooth at 120 Hz, polished details, no web tells.
2. **Offline by default.** Everything readable offline. Sync is automatic and nearly invisible.
3. **Built for the Fold.** Great on both screens, and through every fold and unfold.
4. **Supports focus.** Reading helpers Ofir can switch on and tune.
5. **Closes the learning loop.** Save papers, answer quizzes, see feedback.
6. **Controls the digest.** Skip, delay, pause, get one now, ask for topics.

## Non-goals for v1

- The friends' version, the emails, and writing editions: the cloud task does all of that.
- Other users, accounts, iOS, and the Play Store. The app is sideloaded or installed over adb for one person.
- Editing edition content.

## Features and acceptance criteria

### F1: Library

- Every edition, newest first and grouped by month. Issues and Spotlights are visually distinct.
- Each card shows kind and number, date, title, a 2-line dek, reading time, read progress, and quiz state (to do, answered, or feedback ready).
- Filters: All · Unread · Issues · Spotlights · Quiz to do.
- Offline full-text search over titles, deks, body text, and paper titles and authors.
- Pull to refresh runs a sync. A quiet status line reads "Updated 5 min ago" or "Offline · showing saved copies". Never a blocking spinner.
- New editions appear after a background sync, with no restart. An optional notification reads "Spotlight #2 is here: <title>".

**Accept:**
- In airplane mode, every edition opens.
- Searching a word that appears only in the body of Issue #3 finds it.

### F2: Reader

**Rendering.** The edition body renders faithfully:

- typography;
- math (pre-rendered SVG);
- tables;
- "Go deeper" sections, which expand and collapse with animation;
- charts with sliders, which work offline;
- links, which open in a Custom Tab or the browser (fine for external pages).

**Navigation.**

- The top app bar collapses on scroll.
- Thin reading progress.
- An outline that jumps to sections, papers and the quiz.
- Older and newer edition navigation at the end.

**Read state.**

- An edition is marked read automatically at about 93% scrolled, or by hand.
- Position is remembered per edition, across launches. It is synced, so a reinstall resumes too.

**Fold continuity.** Folding or unfolding keeps the same paragraph at the same place on screen. The web Desk did this by anchoring on the first visible leaf block plus its pixel offset; see 02.

**Accept:**
- Stop mid-paragraph on the cover screen and unfold: the same paragraph is at the same spot.
- Fold again: still there.
- No flash, no reload, no scroll jump.

### F3: Inner-screen layout and the sidebar toggle

- **Inner screen:** a navigation rail, the list pane (the "sidebar") and the reader.
- **Toggle:**
  - The reader's top bar has a toggle that hides the sidebar and rail, so the text gets the space.
  - It also works with Ctrl+\ (keyboard) and an edge swipe to reveal.
  - The text column stays at a comfortable measure, with an optional **wide** mode that uses more width.
- **Memory:** the state is remembered per posture (inner portrait or inner landscape).
- **Animation:** the toggle animates with a spring, and the paragraph being read stays in place.
- **Cover screen:** a single pane. The list navigates to the reader, with predictive back.

**Accept:**
- Toggle the sidebar mid-paragraph: the paragraph stays put.
- The animation drops no frames on the device.

### F4: Reading helpers (ADHD)

Every helper can be switched on and tuned from a sheet in the reader, with live preview on the text behind the sheet. There are presets and one custom preset, plus a quick toggle to switch all helpers off. The full spec is in 03-design.md.

The helpers:

- focus ruler
- paragraph spotlight
- fixation bolding
- spacing, measure and font controls
- tints
- one-section-at-a-time mode
- read-aloud with highlighting
- focus timer
- distraction-free mode
- progress cues

**Accept:**
- Each helper works alone and combined with the others.
- None of them breaks math, charts, links or position memory.
- Settings persist.

### F5: Papers

- **Saving.** Save or unsave a paper from the bookmark on its section header in the reader, or from any paper list. It works offline and syncs later.
- **Papers screen.** Saved (the default) and All papers across editions, with field filters and search. Each row opens arXiv or jumps to the paper's section in its edition.
- **Zotero.** "Add to Zotero" works per paper and in bulk, through the Zotero Web API, into an "ML Paper Digest" collection, with a status chip. The fallback copies identifiers (arXiv ID, or DOI `10.48550/arXiv.<id>`) for Zotero's "Add by identifier".

**Accept:**
- A paper saved offline appears in Saved immediately and syncs later.
- A paper added to Zotero appears in the Zotero desktop app after Zotero syncs.

### F6: Quizzes

**Multiple choice.**

- Tap an option and see right or wrong with the explanation at once.
- Answers save as you go, and the score shows.
- Selected, correct and wrong states use an icon and text, not color alone.

**Written answers** (Issues #1–#5, and any future written quiz):

- One field per question, plus the optional challenge. Drafts autosave.
- "Submit for feedback" syncs the answers. The next digest run grades them and the feedback appears after the next sync.
- Optional: instant grading with Ofir's own Anthropic API key (see 02).

**Quizzes screen.** Open quizzes first, then a history with scores and a list of weak concepts.

**Feedback.** The digest session writes feedback in markdown with LaTeX. It renders under the quiz, math included.

**Accept:** answer offline, sync, and after the task's next run its feedback shows in the app.

### F7: Schedule and requests

**Upcoming editions.**

- Upcoming slots: Monday Spotlight and Thursday Issue at 07:46 Asia/Jerusalem.
- Each slot shows its state: scheduled, skipped, delayed to <time>, paused, or being written now.

**Controls.**

- Skip a slot.
- Delay a slot: 3 hours later, that evening at 19:46, the next morning, two days later, or a custom time. A delay must end at least 1 hour before the next slot.
- Pause until a date, and resume.

**Get it now.**

- Ofir picks a format (Spotlight or Issue), an audience (just me, or me + friends) and an optional focus text.
- The app creates the request and starts the task (mechanism in 05).
- Status moves through pending → running → done. Done links to the new edition.

**Wishes for upcoming editions.** Free-text requests, each showing done or declined with the task's one-line note.

**Accept:** skipping next Monday from the cover screen offline syncs later, and the task skips that slot.

### F8: Onboarding and settings

**First run:**

1. Welcome.
2. Connect the data repo (owner/name plus a fine-grained token), validated live.
3. First sync, with progress.
4. The library.

After the first sync, everything works offline.

**Settings:**

- Sync: now, the interval, the last result.
- Reading defaults and helper presets.
- Theme: light, dark, sepia or follow system, plus a dynamic-color toggle.
- Zotero.
- Notifications.
- Optional Anthropic API key.
- About: version, data repo, last sync.

**Accept:**
- A wrong token gives a clear message.
- Rotating the token keeps all local data.

## Phases (each ends with an install on the Fold and screenshots for Ofir)

| Phase | Scope | Done when |
|---|---|---|
| **1. Foundation + reader** | Gradle project, modules, design system, themes, icon. Library and reader over the seed data, imported from bundled fixtures or a local folder. Both screens, the sidebar toggle, position memory and fold continuity. Basic font size and theme. | F1 (minus sync), F2 and F3 pass on the device. |
| **2. Sync** | GitHub sync engine (pull and push), onboarding, background sync, new-edition notification, sync status UI. Create the private data repo from `seed-data-repo/`. | Changes made on GitHub appear in the app. App writes land in the repo. Airplane-mode writes sync later. → Tell Ofir "cutover stage B is ready". |
| **3. Reading helpers** | Everything in 03 → Reading helpers, plus read-aloud. | F4 passes. |
| **4. Papers + quizzes** | F5 (Zotero included) and F6. | F5 and F6 pass. |
| **5. Schedule + requests** | F7, plus the "Get it now" firing path (05). | F7 passes. → Tell Ofir "cutover stage C is ready". |
| **6. Polish + release** | Motion pass, accessibility audit, baseline profile, macrobenchmark, release signing, optional home-screen widget ("Continue reading", "Next edition in 2 days"). | No dropped frames on the main flows. The TalkBack pass is clean. The release build installs over the old wrapper. |

## Open questions (ask Ofir when they come up, not all up front)

- Should notifications for new editions be on by default? Ofir doesn't want reminder spam. Reminders already come from the digest session by push.
- Does he want to add an Anthropic API key for instant grading?
- Which reading-helper preset should be the default once he has tried them?
