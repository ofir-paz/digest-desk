# 02: Architecture

These are recommendations from the handoff. Where the device or current libraries say otherwise, they win. **Look up current stable versions; don't copy versions from anywhere in these docs.**

## Stack

| Concern | Choice | Notes |
|---|---|---|
| Language and UI | Kotlin, Jetpack Compose, Material 3 | Compose BOM. Use Material 3 Expressive components where they're stable. |
| Adaptive layout | `material3-adaptive` (`ListDetailPaneScaffold`, `NavigationSuiteScaffold`), `WindowSizeClass`, Jetpack WindowManager | Posture, hinge, fold state. Never hard-code Fold dimensions. |
| Navigation | Navigation Compose with type-safe routes, or Navigation 3 if it's stable | Deep links to `#issue-6` (see 04 → Links). |
| DI | Hilt (KSP) | |
| Storage | Room (with FTS4 for search), DataStore (preferences) | Room schemas exported; migrations tested. |
| Background work | WorkManager | Sync and notifications. |
| Network | OkHttp, plus Retrofit or Ktor, plus kotlinx.serialization | GitHub REST, Zotero, arXiv API, optional Anthropic API. |
| HTML parsing | Jsoup | Parse `edition.html` at import: papers, quiz, blocks, search text. |
| Edition rendering | System WebView with `androidx.webkit` | `WebViewAssetLoader` and `addWebMessageListener`. Details below. |
| Images | Coil, with the SVG decoder if needed | |
| Secrets | Android Keystore AES-GCM key, encrypting values in DataStore (or Tink) | `androidx.security:security-crypto` is deprecated, so don't use it. |
| Read-aloud | `android.speech.tts.TextToSpeech` | `onRangeStart` for word highlighting. |
| Performance | Baseline Profiles, Macrobenchmark, R8 | |
| Tests | JUnit, Turbine, MockWebServer, Room testing, Compose UI tests, Roborazzi | Roborazzi does JVM screenshot tests at both screen sizes. |

## Modules (suggested; merge any that don't earn their keep)

```
:app                    Application, MainActivity, navigation graph, DI wiring
:core:model             pure Kotlin data classes for the contract (04) and domain types
:core:data              Room, DAOs, repositories (Flow-based), importer (edition.html → tables)
:core:sync              GitHub client, SyncEngine (pull and push), outbox, WorkManager workers
:core:designsystem      theme, typography, color, motion specs, shared components
:core:reader            WebView renderer, bundled reader assets (HTML/CSS/JS/fonts/MathJax), JS bridge
:feature:library        editions list, search, filters
:feature:reader         reader screen, outline, helpers sheet, read-aloud
:feature:papers         saved and all papers, Zotero
:feature:quiz           MCQ and written quizzes, history
:feature:schedule       slots, skip/delay/pause, requests
:feature:settings       onboarding, settings
```

## Offline-first data flow

```
 GitHub data repo ⇄ SyncEngine (WorkManager) ⇄ Room / DataStore → Repositories (Flow) → ViewModels (StateFlow) → Compose
                          ↑                          ↑
                       outbox  ←──── user actions write here and to Room in ONE transaction
```

- **One network client.** The UI never talks to the network. Repositories expose `Flow`s from Room.
- **Instant local writes.** A user action (save, answer, skip, request) writes the domain row **and** an outbox row in one Room transaction. The UI updates at once, even offline.
- **Owned files.** Only the SyncEngine reads and writes the data repo. It writes only under `user/`.

### Local tables (sketch)

| Table | Holds |
|---|---|
| `edition` | id, kind, n, date, title, dek, rt, audience, request, createdAt, file path, html blob sha |
| `edition_fts` (FTS4) | editionId, title, dek, body text (from Jsoup), paper titles/authors |
| `paper` | key, editionId, title, authors, lab, url, arxiv, slot, field, venue, role, section index |
| `quiz_question` | quizId, n, kind (mcq/open/challenge), stem HTML, options, answer, concept, why HTML |
| `saved_paper` | key + contract fields + Zotero item key and status |
| `quiz_answer` | quizId + contract fields (mcq or open) |
| `feedback` | quizId + contract fields (from the task) |
| `reading` | editionId, read, readAt, progress, anchor (block index and offset), updatedAt |
| `schedule` | single row: skips, delays, pausedUntil |
| `request`, `request_status` | requests the app created / outcomes the task wrote |
| `run_status`, `task_info` | the task's last run, and its schedule definition |
| `file_index` | path → blob sha, size, raw JSON: what we hold from the repo |
| `outbox` | path, op (put/delete), content, createdAt, attempts, lastError |
| `sync_state` | head commit sha, ETag, last success, last error |

**Forward compatibility.** Keep the raw JSON of every contract file you read, so fields the app doesn't know yet round-trip untouched when the app rewrites a file it owns.

## Sync engine (GitHub)

The data repo is private, on branch `main`, laid out as in 04. It is authenticated with a fine-grained token (see "Auth" below).

### Pull

1. Fetch the head commit's sha: `GET /repos/{o}/{r}/commits/main`, with `Accept: application/vnd.github.sha` and `If-None-Match: <etag>`.
   - A `304` means nothing changed. Per GitHub's docs, a 304 answer to a conditional request doesn't count against the primary rate limit; verify this.
2. If the sha changed, get the full tree: `GET /repos/{o}/{r}/git/trees/{sha}?recursive=1` (check `truncated`).
3. Diff its (path, sha) pairs against `file_index`.
4. Fetch each new or changed blob: `GET /repos/{o}/{r}/git/blobs/{sha}` with `Accept: application/vnd.github.raw+json`. Keep concurrency around 4.
5. Parse and import.
   - Editions import in one transaction per edition: the JSON and the HTML, through Jsoup, into `edition`, `paper`, `quiz_question` and `edition_fts`.
   - The HTML is stored as a file in app storage, served to the WebView (see Renderer).
   - Removed paths delete their rows.
6. Save the new head sha and ETag.

### Push (from the outbox)

1. Read the outbox. If it's empty, stop.
2. Get the head commit and its tree sha.
3. Create a tree: `POST /git/trees` with `base_tree = <head tree>` and one entry per outbox row.
   - A put is `{path, mode:"100644", type:"blob", content}`.
   - A delete is `{path, mode:"100644", type:"blob", sha:null}`.
4. Create the commit: `POST /git/commits` with message `app: <summary>` and `parents:[head]`.
5. Fast-forward main: `PATCH /git/refs/heads/main` with `{sha, force:false}`.
6. On a `422`, the cloud task pushed in between. Re-read the head and rebuild the tree on top of it. No content merge is ever needed, because each file has one writer. Retry up to 3 times with backoff.
7. On success, delete those outbox rows, update `file_index` from the new tree, and record the head.

To write one small file, the Contents API (`PUT /contents/{path}` with the file's current sha) is fine. Batches use the Git Data API above.

### When sync runs

- **Foreground:** on app start or return to foreground (expedited work), and on pull-to-refresh.
- **After local writes:** debounced by about 5 seconds, when the network is available.
- **Periodic:** every 2–4 hours, when connected.
- **Around slots:** one-off runs about 20 and 45 minutes after each Monday or Thursday 07:46 slot, and after a delayed slot's new time. Recompute after each sync. A "Get it now" request adds checks at roughly +15, +25 and +40 minutes.
- **New editions:** if a pull adds an edition, post one notification: channel "New editions", text "Issue #6 is here: <title>". Ofir can turn it off. No other notifications.

### Errors and status

- **Show state, never block.** The UI shows the sync state ("Updated 3 min ago", "Offline", "Sync failed · Retry") and never blocks reading.
- **Recoverable errors:** 401 or 403 (bad token) leads to a settings prompt. Rate limits (403 or 429 with reset headers) back off until the reset time.
- **Parse failures:** if an `edition.html` fails to parse, keep the previous copy, log it, and show a small notice on that edition.

### Auth

- **Phone token:** a **fine-grained personal access token** limited to the data repo. GitHub → Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate:
  - Repository access: *Only select repositories*, then pick the data repo.
  - Permissions → Repository → **Contents: Read and write**. Metadata (read) is added automatically. Contents covers the Git Data endpoints used above.
  - Expiration: the longest Ofir accepts. Show the expiry in Settings and warn 7 days ahead.
- **Getting the token onto the phone:** paste it in onboarding, or scan a QR code generated on the Mac. **Never** bundle it in the APK.
- **Storage:** encrypt the token with a Keystore AES-GCM key and store it in DataStore. Redact `Authorization` in all logging (custom OkHttp interceptor; no logging in release builds).
- **Rotation:** Settings → Replace token → validate with `GET /repos/{o}/{r}` → swap. Local data is untouched.
- **The task's own access** to the repo is set up from the Cowork chat (05). Don't design the app around it.

## Edition renderer: a WebView done right

**Why a WebView.** Edition bodies are HTML with:

- pre-rendered MathJax SVG, where glyphs are `<use>` references into a global cache `<svg id="MJX-SVG-global-cache">` at the end of the fragment;
- tables;
- interactive charts written in JS (`charts.js` plus an inline `<script>` per edition).

Rebuilding that natively isn't worth it. Polished readers use a tuned WebView, and it must not feel like one.

### Shell and assets

- **Asset server:** serve everything from `https://appassets.androidplatform.net/`.
  - `WebViewAssetLoader` with `AssetsPathHandler` serves the bundled shell: `reader.html`, `reader.css`, `charts.js`, `reader.js`, `helpers.js`, fonts, and MathJax for feedback rendering.
  - An `InternalStoragePathHandler` (or a custom handler) serves `/editions/<id>/edition.html` from app storage.
- **Porting the CSS into `reader.css`** (the classes are listed in 04):
  - the `.ed` rules in `reference/web-desk/css-parts/app.base.css`, lines 244–333;
  - the theme tokens at the top of that file (lines 1–30);
  - all of `charts.css`;
  - all of `mj.css`.
- **Theming:** drive the theme with CSS variables set from native (light, dark, sepia, tints, font, size, spacing, measure).
- **Inject, don't navigate:** load the shell once, then inject each edition with JS (`innerHTML`), and re-run its inline scripts (`runScripts()` in `reference/web-desk/app.js`). Switching editions never reloads the page.
- **No remote loads:** `shouldInterceptRequest` refuses every host except the asset host. External links are intercepted in `shouldOverrideUrlLoading` and opened in a Custom Tab, or the browser, outside the reader.

### WebView settings

- JavaScript on, because the charts need it.
- `allowFileAccess`, `allowContentAccess` and zoom off.
- `textZoom = 100`. Apply system font scale × the user's size through CSS instead, so math SVG (sized in `ex`) scales with the text.
- Algorithmic darkening off (`WebSettingsCompat.setAlgorithmicDarkeningAllowed(false)`). We supply dark CSS.
- Background transparent, set to the theme background before the first paint, so there's no white flash.
- Overscroll and scroll behavior matched to Compose: native-feel stretch overscroll. No browser text-selection callouts unless we add a native "Copy" or "Highlight" action.
- `WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`.
- **Pre-warm** one WebView after the first frame and reuse it in the reader pane.

### Bridge

Use `WebViewCompat.addWebMessageListener`, restricted to the asset origin. JSON messages in both directions:

- **web → native:**
  - `anchor` (first visible block index plus offset, throttled to about 4 per second, and on demand before resize)
  - `progress`
  - `sectionVisible` (for the outline and chunked mode)
  - `saveTap{paperKey}`
  - `quizAnswer{quizId,n,k}`
  - `openLink{url}`
  - `ttsSegments`
  - `ready`
- **native → web**, through `postMessage` or `evaluateJavascript`:
  - `setTheme`
  - `setTypography`
  - `setHelpers`
  - `setSaved{keys}`
  - `scrollToAnchor`
  - `scrollToSection`
  - `highlightRange` (read-aloud)
  - `setQuizState`

### Position anchoring and fold continuity

- **Blocks.** At load, give every leaf block a `data-b` index. Start from the Desk's selector in `reference/web-desk/app.js`: search for `blocks = $$(`.
- **Saving.** The anchor is the first block whose bottom is below the top of the viewport, plus that block's top offset. Save it to `reading` on pause, and report it on every resize.
- **Restoring.** After any width change (fold, unfold, sidebar toggle, wide mode, font change), restore the anchor in the next animation frame, after the reflow. The Desk did exactly this with a `ResizeObserver`.
- **Configuration changes.** Prefer handling size changes without recreating the Activity (`configChanges` for `screenSize|smallestScreenSize|screenLayout|orientation`), so the WebView survives. Check on the device whether folding also changes density. Whatever happens, the restore path must work from saved state too, for process death.
- **Sidebar toggle animation.** Animate the reader width. Don't reflow the WebView on every frame. A good approach:
  1. Keep the WebView's width at the target width.
  2. Animate a clip or translation of the pane, then re-anchor once at the end.
  3. Or animate the text column's max-width inside the WebView with a CSS transition, re-anchoring per frame.

  Pick whichever is smoother on the device.

### Quizzes inside editions

Quiz stems and options contain math SVG that references the edition's glyph cache.

- **v1 (recommended):** render the quiz inside the edition WebView with native-looking components. Events go over the bridge, and Room is the source of truth. The Quizzes screen opens a quiz-only view: the same shell, with just the quiz markup plus the glyph cache.
- **Later, optional:** a fully native Compose quiz. Turn each math SVG into a standalone SVG by inlining the referenced `<path>` glyphs from `#MJX-SVG-global-cache`, and render it inline with Coil.

### Feedback rendering

Feedback is markdown with `$…$` and `$$…$$` TeX. Render it in a small WebView with the bundled MathJax 3 (`tex-svg`, offline, from npm `mathjax@3`) and a small markdown renderer.

## Zotero

**Prerequisites.**

- Ofir has a zotero.org account with sync turned on in Zotero desktop. A Zotero folder exists on his Mac.
- In Settings he enters his **userID** and an **API key**. Both come from https://www.zotero.org/settings/keys; the key needs library access and write access.

**Adding an item:**

1. Fetch full metadata from the arXiv API (`https://export.arxiv.org/api/query?id_list=<id>`, an Atom feed). The catalog's `authors` field has last names only. This gives full names, the abstract and the date.
2. Get the item template: `GET https://api.zotero.org/items/new?itemType=preprint`. Use the field names it returns. Expected fields:
   - `title`
   - `creators[{creatorType:"author",firstName,lastName}]`
   - `abstractNote`
   - `repository: "arXiv"`
   - `archiveID: "arXiv:<id>"`
   - `date`
   - `DOI: "10.48550/arXiv.<id>"`
   - `url`
   - `collections:[<key>]`
3. Create the item: `POST https://api.zotero.org/users/<userID>/items`, with headers `Zotero-API-Key`, `Zotero-API-Version: 3` and `Zotero-Write-Token` (random 32 hex, for idempotency). The body is an array of up to 50 items.
4. The collection "ML Paper Digest": find it with `GET /users/<id>/collections`, or create it with `POST /users/<id>/collections`.

**Afterwards.**

- Store the returned item key and the time on the saved paper (`zoteroKey`, `zoteroAt`, `zotero:true`). This syncs through `user/saved/…` (04).
- When offline, queue the Zotero work in its own retry queue. It is not part of the GitHub outbox.

**Fallback:** copy the identifiers, one per line, for Zotero's "Add by identifier".

## Optional instant grading of written answers

By default, the digest session grades written answers on its next run and writes `feedback/<quizId>.json`.

If Ofir adds an Anthropic API key (billed separately from his Claude subscription), the app can grade on demand:

- `POST https://api.anthropic.com/v1/messages`, with headers `x-api-key` and `anthropic-version`, using a current Claude model.
- Reuse the rubric and JSON shape from `grade()` in `reference/web-desk/app.js`.
- The result goes into `user/quiz/<id>.json` → `grading`, with `by:"app"` (04).
- Off by default. The key is stored like the GitHub token.

## Testing and verification

**Unit tests:**

- **Importer.** Fixtures are `seed-data-repo/editions/*`. Check paper-to-section mapping, quiz parsing for written quizzes (MCQ fixtures are in 04), and block indexing.
- **Schedule logic.** Slot generation in Asia/Jerusalem across DST changes (Israel moves clocks in late March and late October). Delay presets and limits, and pause semantics.
- **Sync.** Use MockWebServer playing GitHub:
  - 304 answers;
  - tree diffs;
  - blob fetches;
  - a 422 non-fast-forward, then retry;
  - 401;
  - rate limits;
  - a truncated tree.

**Room:** migration tests from version 1 onward.

**Screenshots:** Roborazzi for the library, the reader and the helpers sheet, at cover and inner sizes, light and dark, with helpers on and off.

**On the device, every phase:**

- install over wireless adb;
- fold and unfold mid-paragraph;
- toggle the sidebar;
- airplane mode, then write, then reconnect and confirm the sync;
- TalkBack;
- font scale 1.3 and 2.0.

**Performance.** Baseline profiles for startup and reader scroll. A Macrobenchmark `FrameTimingMetric` on library scroll, reader scroll and the sidebar toggle. The target is no visible jank at 120 Hz.

## Build and signing

- **Debug:** `applicationIdSuffix ".dev"`, signed with the default debug key. It installs beside the release app.
- **Release:** sign with `signing/desk-signing.p12` (PKCS12, alias `desk`; the password is in `signing/desk-signing.pass`). It can then **install over the current wrapper app** (same applicationId, `com.ofirpaz.digestdesk`). The wrapper is versionCode 1, so use 2 or higher.
  - Read the keystore path and passwords from `~/.gradle/gradle.properties` or `local.properties`, never from the repo.
  - Alternatively, uninstall the wrapper once (`adb uninstall com.ofirpaz.digestdesk`) and use a new key.
- **Distribution:** installs over adb aren't subject to Google's upcoming developer-verification checks for sideloaded apps. That makes adb, or Android Studio's Run, the simplest way to install release builds too.
