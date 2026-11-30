# Digest Desk (Android)

Digest Desk is a native Android reader for Ofir's ML Paper Digest. A scheduled Claude task in the cloud writes the digest twice a week: a Spotlight on Monday and an Issue on Thursday, both at 07:46 Asia/Jerusalem.

Ofir reads it on a Galaxy Z Fold 8 Ultra and switches between the cover screen and the inner screen. He is a data scientist and an ML master's student in deep-learning theory, with a strong math background. The project came from a Cowork chat that built the web version (a claude.ai artifact) and a Custom Tab wrapper. The app is under construction; see Status.

## Read before planning anything

1. `docs/01-product-brief.md`: what to build, Ofir's requests verbatim, acceptance criteria, phases
2. `docs/02-architecture.md`: stack, offline-first data flow, sync engine, edition renderer, testing
3. `docs/03-design.md`: visual direction, Fold layouts, sidebar toggle, ADHD reading helpers
4. `docs/04-data-contract.md`: the sync repo layout and file formats, shared with the cloud task
5. `docs/05-digest-task.md`: how the cloud task works and the cutover plan

Reference material is in `reference/`. It covers behavior, not design: the old UI is what Ofir rejected. Sample data is in `seed-data-repo/`. Use it for development and as test fixtures.

## Non-negotiables

- **Native.** Use Kotlin, Jetpack Compose and Material 3, with no browser chrome anywhere. The only WebView is the edition-body renderer inside the reader, and it must not look or behave like a browser (see 02 → Edition renderer).
- **Offline-first.** The UI reads only from Room and DataStore. Only the sync layer touches the network. Every downloaded edition must open in airplane mode.
- **The data contract is shared.** A cloud task you don't control reads and writes the same repo. Don't rename paths or fields. Make additive changes only, and log each one in the changelog at the end of `docs/04-data-contract.md`, so Ofir can relay them to the Cowork chat that maintains the task.
- **One writer per file.** The app writes only under `user/`. The task writes `editions/`, `feedback/` and `status/`. This is what keeps sync conflict-free.
- **Never fire, edit or delete the scheduled digest task.** Each run writes a real edition and emails Ofir's friends. Leave it to the Cowork chat.
- **Secrets.** Never commit signing keys, tokens or API keys. `signing/` and `local.properties` are git-ignored. Tokens on the device live in Keystore-backed encrypted storage and must never reach logs. The **app repo is public** (Ofir's decision), so nothing personal may be committed to it: no edition content, reading state, saved papers or screenshots of them. `seed-data-repo/{editions,user,status}/`, `reference/desk-export/` and `reference/web-desk/screenshots/` are git-ignored for that reason. They exist only on Ofir's machine, for development and tests. The separate **data repo stays private**, because editions contain personal notes. Fresh clones won't have the seed data, so tests that need it must skip cleanly or use synthetic fixtures committed under the app's test sources.
- **Verify on the real device.** Install with adb on the Fold over wireless debugging. Before calling reader work done:
  - check both screens;
  - fold and unfold mid-paragraph;
  - toggle the sidebar mid-paragraph;
  - test airplane mode.

  Take screenshots with `adb exec-out screencap -p > /tmp/shot.png`, then look at the image. Show Ofir screenshots at each milestone.

## Conventions

- applicationId and code package `app.digestdesk` (neutral on purpose; it can never change once on Google Play). Debug and preview builds use the suffix `.dev` so both can be installed side by side.
- Release signing: one permanent key (`CN=Digest Desk`, alias `desk`, SHA-256 `90:10:F8:A0:…:98:E4`), kept by Ofir, never in the repo. Gradle reads it from `~/.gradle/gradle.properties` (`DESK_STORE_FILE`, `DESK_STORE_PASSWORD`) or, in a cloud session, from the environment variables `DESK_KEYSTORE_B64` and `DESK_STORE_PASSWORD`. Without it, release builds are unsigned and must not be shared: a build signed with another key can't update installed copies.
- minSdk 31. compileSdk and targetSdk are the latest stable.
- Use a Gradle version catalog (`gradle/libs.versions.toml`). Look up current stable versions; don't trust any version written in these docs.
- The UI is English-only and left-to-right on purpose: `supportsRtl="false"` in the manifest and `DeskTheme` pins the layout direction. A Hebrew phone otherwise mirrors the layout and misplaces punctuation in English text (seen on the Fold). Revisit if a Hebrew translation is added.
- Schedule logic runs in the digest's zone (`tz` in `status/task.json`, else the phone's); nothing is tied to one country. Stored instants are UTC ISO-8601 (`2026-11-05T05:46:00Z`).
- Kotlin style: official conventions, explicit API visibility in core modules, no `!!` in production code.
- Commits are small, with messages that say why.

## Commands

One-time setup after cloning: `./tools/install-hooks.sh`. It makes git run the safety check before every commit and push. The Android SDK path goes in `local.properties` (`sdk.dir=…`, git-ignored) or in `ANDROID_HOME`. Needs JDK 17 or newer.

| What | Command |
|---|---|
| Debug build | `./gradlew :app:assembleDebug` |
| Optimised build that installs over the dev app (judge smoothness with this one, not debug) | `./gradlew :app:assemblePreview` |
| Unit tests | `./gradlew testDebugUnitTest` |
| Lint | `./gradlew lint` |
| Shrunk release build (R8) | `./gradlew :app:assembleRelease` (unsigned unless `DESK_STORE_FILE` and friends are in `~/.gradle/gradle.properties`) |
| Install on the Fold | `adb install -r app/build/outputs/apk/debug/app-debug.apk` |
| APK to share (signed with the permanent key) | `./gradlew :app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk` |
| On-device security self-test | Open the debug app and tap "Run security self-test" |
| Safety check | `tools/check-repo-safety.sh` (`--tracked`, `--history`, `--public-review`); its tests: `tools/test-check-repo-safety.sh` |
| Screenshot tests (JVM, no device) | `./gradlew :core:designsystem:recordRoborazziDebug` writes PNGs to `core/designsystem/build/outputs/roborazzi/`. They approximate a phone; they do not replace the Fold. |
| Reader page tests (real Chromium) | `NODE_PATH=$(npm root -g) node tools/reader-browser-test/run.cjs [--shots <dir>]` (needs Playwright + Chromium; uses the real editions too when present) |
| Web reader: build / tests (real Chromium, fake GitHub) | `tools/build-web.sh <empty-dir> <origin>` / `NODE_PATH=$(npm root -g) node tools/web-reader-test/run.cjs [--shots <dir>]` |
| Baseline profile | not set up yet |

In Claude's cloud container, Maven Central can answer HTTP 429. A user-level Gradle init script (`~/.gradle/init.d`, not in the repo) that tries Google's Maven Central mirror first fixes it. Robolectric downloads its own Android runtime, so there also pass `-Drobolectric.dependency.repo.url=https://maven-central.storage-download.googleapis.com/maven2/` through `JAVA_TOOL_OPTIONS`.

## Status

- [ ] Phase 1: foundation and offline reader (seed data, both screens, sidebar toggle, position continuity)
  - [x] 1a foundation: project, design system, encrypted vault and database. 30 unit tests, lint and the R8 release build pass. Confirmed on the Fold on 2026-11-01: all 13 on-device self-test checks pass, master key in StrongBox.
  - [x] 1b importer and library: importer matches real Chromium block-for-block, encrypted database and files, zip import, library screen with search and filters; 121 unit tests pass, including end to end on the real editions. Confirmed on the Fold on 2026-11-01: five real issues imported, pages decrypt, papers map, 75 blocks in Issue 1.
  - [~] 1c reader: web page tested in real Chromium (16 tests), secure web view host, reader screen with outline, text size, saved position, read at 93%, older/newer; 166 unit tests pass. Still to confirm on the Fold, including fold/unfold mid-paragraph and airplane mode.
  - [~] 1d adaptive layouts: one pane on the cover screen; on the inner screen rail + list + reader, sidebar toggle (button, Ctrl+\\, edge swipe) remembered per posture, overlay instead of push below 840 dp. The reader stays one web view through fold/unfold. To confirm on the Fold.
  - [~] 1e personal data: "Your data" screen with an editable profile, export (optionally locked with a passphrase, AES-256-GCM), import with a preview and newest-wins merge, and wipe. 185 unit tests pass. To confirm on the Fold.
- [~] Phase 2: sync with the private data repo (pull, push from an outbox, retry on a race with the task; tested end to end against a fake GitHub), connect flow with live checks, background sync (WorkManager: periodic, after local changes, around slots), optional new-edition notification, sync status line and pull to refresh. Built 2026-11-01; to confirm on the Fold against the real repo. Then tell Ofir: "cutover stage B is ready".
- [~] Phase 3: reading helpers in the Aa sheet (presets, fonts, spacing, tint, focus ruler, paragraph spotlight, fixation bolding, one section at a time, focus timer, distraction-free, minutes left, ticks in the outline) and read-aloud with sentence highlight. Page side tested in Chromium; to confirm on the Fold.
- [~] Phase 4: save buttons on paper headings, Papers screen (saved and all, field filters, search, Zotero per paper and in bulk, copy identifiers), quizzes in the reader (multiple choice and written answers with autosave and submit), feedback with maths (bundled MathJax), Quizzes screen with history and weak concepts. Instant grading with an API key is not built (optional in the brief).
- [~] Phase 5: Schedule screen (next slots with state, skip, delay with the contract's limits, pause and resume), "Get it now" (writes the request and opens a `digest-now` issue, which starts the run), wishes with outcomes. Then tell Ofir: "cutover stage C is ready".
- [~] Phase 6: polish, performance, release build. Done: fixed opaque bars with a right-hand action column on the inner screen, Text and Focus sheets, theme swatches, full-width library with a topic cloud, subjects on cards, smooth-scrolling work (preview build, no per-scroll database churn, 120 Hz), Profile & interests (user/profile.json, contract v1.1), privacy policy. Guided first-run setup for new readers (the person makes the private repo and a fine-grained key limited to it from pre-filled GitHub pages, then pastes the key; the app seeds DIGEST.md; the profile comes from an interview in Claude, pasted back as JSON; one message to paste into Claude; Get it now by a `digest-now` issue; contracts v1.2 and v1.4). General digests (contract v1.4): `focus: "general"` in the profile turns papers into articles, in DIGEST.md and in the app's wording (the Papers tab becomes Saved). Neutral app id `app.digestdesk`, permanent release key, version 1.0.0 (1.0.1: several days per edition kind, arrival clock, sign-in survives the trip to the browser), bottom-bar labels that shrink instead of wrapping, sync into an empty repo, screens above the taskbar, schedule in the digest's own time zone. Left: store listing, baseline profile (needs a device).
- [~] Web reader (`web/`, see `web/README.md`): a read-only static site on GitHub Pages that reads editions straight from the visitor's own data repo with their own fine-grained read-only key, so it never needs updating and works for any digest. It uses the app's reader page in a sandboxed frame. Library sidebar like the app's inner screen: toggle (button, Ctrl+\\), drag to resize, either side, grouped by month, Contents tab, read marks. Live at https://ofir-paz.github.io/digest-desk/ (deployed by `.github/workflows/web.yml` from `main`); 13 browser tests including the security checks. To do: a check against the real repo.
