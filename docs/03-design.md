# 03: Design

## Direction

The app should be **editorial, calm and precise**: a reading instrument for a mathematician, not a dashboard. For feel (not to copy), look at Readwise Reader, Google Play Books, Matter, and Google's own Material 3 Expressive apps.

**Principles:**

- **Native components and motion.** Standard Material 3 components and motion. The personality comes from typography, spacing and a restrained palette, not custom widgets.
- **Chrome recedes while reading.** The top bar collapses, bars hide on scroll, and immersive mode is available.
- **Every state is designed:** loading (skeletons shaped like the real layout), empty, offline, error, syncing, first run. Nothing blocks content with a spinner.
- **No web tells:**
  - no tap-highlight flashes;
  - no blue browser selection handles in odd places;
  - no white flash before content;
  - no text that reflows after the page appears;
  - no browser-style focus rings on touch.

What Ofir rejected was a web page with tabs that looked like an artifact, inside a Chrome tab. Bottom navigation is fine when it's a real Material 3 `NavigationBar`, with proper icons, an indicator pill, haptics and correct insets.

## Typography

- **Reading:** Source Serif 4, a variable font with an optical-size axis. It's what the editions were designed with.
  - Body: 18 sp on the cover screen and 19 sp on the inner screen, with line height 1.6.
  - Headings: semibold, using the display optical sizes.
- **UI:** IBM Plex Sans for body UI. IBM Plex Sans Condensed (600) for kickers and labels, such as "ISSUE 5 · THU 29 OCT" in small caps with letter-spacing of about 0.08em. Both match the editions.
- **Mono:** IBM Plex Mono for arXiv IDs and DOIs.
- **Bundling:** bundle every font under `res/font` (all are OFL), plus copies for the WebView shell. Downloadable fonts aren't an option, because the app works offline.
- **Helper fonts:** Atkinson Hyperlegible, Lexend and OpenDyslexic, all under free licenses.

## Color

Start from the existing tokens in `reference/web-desk/css-parts/app.base.css` and refine them.

| Token | Light | Dark | Sepia |
|---|---|---|---|
| background | `#F5F6F8` | `#121419` | `#F3EBDD` |
| surface | `#FFFFFF` | `#1A1D24` | `#FAF4E8` |
| ink (text) | `#1B1E25` | `#E7E9EE` | `#2E2618` |
| muted | `#5A616E` | `#9BA2AE` | `#6B5E4A` |
| rule (dividers) | `#D8DCE3` | `#2D323B` | `#DCCFB8` |
| accent | `#1E5A96` | `#86B6EA` | `#1E5A96` |
| accent-soft | `#E2EBF5` | `#1D2B3B` | `#E9DFCB` |
| chart series s1/s2/s3 | `#2A78D6` `#EB6834` `#1BAF7A` | `#3987E5` `#D95926` `#199E70` | the light values |

- **Contrast adjustments (made in code, 2026-11-01).** `ContrastTest` showed three of the colors above and in the web Desk missed the 4.5:1 text or 3:1 chart minimum, so they were darkened by the smallest passing step. Amber "angle" text `#A86A17` is now `#9C6215` (light and sepia), chart series 3 on light is `#189D6D` instead of `#1BAF7A`, and on sepia series 2 is `#DF6231` and series 3 is `#189D6D`. Dark is unchanged. The source of truth is `Palette.kt`.
- **Brand:** ink blue `#1E5A96` (the icon's color) on paper.
- **Dark theme:** dark gray, not pure black. Add an optional "true black" switch for OLED. Reading text in dark is slightly softer than pure white.
- **Dynamic color** (Material You) is an optional toggle, **off by default**, to keep the editorial identity.
- **Contrast:** check it for every theme and every reading tint. Text needs at least 4.5:1.

## Layouts

Use window size classes and WindowManager, never device checks.

### Cover screen (compact width)

```
┌──────────────────────────────┐   ┌──────────────────────────────┐
│ Library               ⌕   ⟳ │   │ ←  Issue 5           Aa   ☰ │  ← hides on scroll down,
│ All  Unread  Issues  Spot…  │   │▔▔▔▔▔▔▔▔▔▔▔▔▔▔▔ progress       │    returns on scroll up
│ NOVEMBER                     │   │                              │
│ SPOTLIGHT 1 · MON 2 NOV      │   │  ML PAPER DIGEST · ISSUE 5   │
│ Title in serif, two lines    │   │  How many bits is a trained  │
│ max, balanced                │   │  network?                    │
│ Dek in muted serif, two…     │   │  …text column…               │
│ 6 min · ◔ 40% · Quiz to do   │   │                              │
│──────────────────────────────│   │                              │
│ ISSUE 5 · THU 29 OCT         │   │                              │
│ …                            │   │                              │
├──────────────────────────────┤   └──────────────────────────────┘
│ Library  Papers  Quizzes  Schedule │  ← Material 3 NavigationBar
└──────────────────────────────┘
```

- **List to reader:** a shared-element transition. The title and the kicker morph into the masthead.
- **Back:** predictive back on Android 14+.
- **Reader top bar:**
  - back;
  - edition label (it collapses into the bar as you scroll);
  - **Aa**: reading settings and helpers;
  - outline;
  - overflow menu: mark read or unread, open on the web, share link.

### Inner screen (medium or expanded width)

```
┌────┬────────────────────┬───────────────────────────────────────────┐
│ ▣  │ Library        ⌕  │ ⇤  Issue 5 · How many bits…      Aa   ☰ │
│ ◇  │ ISSUE 5 · THU 29…  │                                           │
│ ?  │ How many bits is…  │          text column, max ≈ 72ch          │
│ ⏱  │──────────────────  │                                           │
│    │ ISSUE 4 · …        │                                           │
│rail│ list pane ("sidebar", 320–380 dp)                             │
└────┴────────────────────┴───────────────────────────────────────────┘

Sidebar hidden (⇥ restores it):
┌──────────────────────────────────────────────────────────────────────┐
│ ⇥  Issue 5 · How many bits…                                  Aa   ☰ │
│                 text column, max ≈ 72ch (or "wide" ≈ 100ch)          │
└──────────────────────────────────────────────────────────────────────┘
```

- **Panes:** use `NavigationSuiteScaffold` (a rail on the inner screen, a bar on the cover) plus `ListDetailPaneScaffold`. The list pane is the sidebar.
- **Sidebar toggle:**
  - **Controls:** an icon button at the left of the reader's top bar (⇤ / ⇥); Ctrl+\ on a keyboard; a swipe in from the reader's left edge reveals it.
  - **Width:** hiding it also hides the rail, so the reader gets the full width.
  - **Measure:** the text column stays centered at the reading measure. **Wide mode** (in Aa) lets text use up to about 100ch, and charts always use the full width.
  - **Memory:** remember the state per posture (inner portrait, inner landscape).
  - **Motion:** animate with a spatial spring. The paragraph being read must not move (see 02 → anchoring).
- **Tabletop posture** (half-open with a horizontal hinge), optional: the reader sits on the top half, and the controls for read-aloud, the ruler and the helpers on the bottom half.
- **Edge-to-edge:** correct insets for the status bar, navigation bar, display cutout and hinge.

## Motion, feel, details

- **Motion:** use Material motion tokens, springs for anything spatial, and 120 Hz everywhere. Follow the system's reduce-motion setting.
- **Haptics:**
  - a light tick on save, on the sidebar toggle, and on reaching the end of a section;
  - success and error patterns on quiz answers.
- **Splash:** use the SplashScreen API with the icon, and don't show it longer than the first frame.
- **Lists:** stable keys and no recomposition storms. Images and SVG are decoded off the main thread.
- **Copy:** short, plain, sentence case. Error messages say what happened and what to do next.

## Key components

- **Edition card:**
  - a kind and number kicker;
  - the date;
  - a serif title (max 2 lines, balanced);
  - the dek (2 lines, muted);
  - a meta row: reading time · progress ring · quiz chip (To do / 3 of 5 / 4/5 · feedback).
- **Paper row:** title, authors, slot tag (FRESH / ACCEPTED / FOUNDATIONAL), field, venue, a save toggle, and a Zotero status chip.
- **Reading settings sheet (Aa):** a modal bottom sheet on the cover screen, a side sheet on the inner screen. The text behind it previews changes live. Sections:
  - Theme
  - Text
  - Helpers
  - Presets
- **Quiz option:**
  - full-width buttons, at least 48 dp tall;
  - the letter in a circle, then the option text (which may include math);
  - the states (selected, correct, wrong) show an icon and text, never color alone;
  - the explanation expands below.
- **Schedule timeline:**
  - **Rows:** the next 4 slots, each with a state chip; tapping one opens an action sheet (skip, delay, undo).
  - **Pause:** a pause banner when paused.
  - **Get it now:** an extended FAB. Its sheet has a format toggle, an audience toggle (just me / me + friends), focus text and a confirm button. A status card follows the request: pending → running → done (it opens the edition).

## Reading helpers (ADHD): spec

**Rules for every helper:**

- **Settings:** each one is switched on separately and has its own adjustments.
- **Defaults:** all are off by default, apart from good default typography.
- **Feedback:** changes preview live.
- **Scope:** settings are stored in DataStore, local to the device. Syncing them is out of scope for v1.
- **Quick toggle:** the reader's top bar has one (a reading-glasses icon) that switches the current preset on and off. A long press opens the sheet.
- **Safe for content:** helpers never alter math SVG, chart internals, code, link targets or position memory.

| Helper | What it does | Adjustments (default) | Implementation notes |
|---|---|---|---|
| Focus ruler | A clear band over the line(s) being read; everything above and below is dimmed | band height 1–5 lines (2); dim 0–80% (45%); band position fixed at 25–60% of screen height (40%), or "follow tap" | Two overlay masks in the WebView, updated with rAF. The band snaps to line boxes (Range rects) so lines aren't cut. |
| Paragraph spotlight | Dims every block except the one in the focus zone | dim 0–80% (60%); zone position | IntersectionObserver on `data-b` blocks; 150 ms opacity transition (instant with reduce motion). |
| Fixation bolding (bionic-style) | Bolds the first part of each word | strength 20–60% of letters (40%); every word or every other word; weight 600/700 | Text-node transform in `helpers.js` that skips math, code, headings (optional) and the quiz. Reversible; cache the transformed DOM per edition. |
| Spacing | Line, letter, word and paragraph spacing | line 1.4–2.2 (1.6); letter 0–0.12em (0); word 0–0.32em (0); paragraph 0.6–2em (1em) | CSS variables. Math sizes follow the font size, not the spacing. |
| Measure | Maximum line length | 45–100ch (68ch); "wide" on the inner screen | CSS `max-width` on `.wrap`. |
| Font and size | Reading font and size | Source Serif 4 · Atkinson Hyperlegible · Lexend · OpenDyslexic · IBM Plex Sans; 14–28 sp (18 cover, 19 inner) | Bundled fonts. The size also scales math, which is sized in ex. |
| Tint | Background tint | none · cream · sepia · soft blue · soft green · gray; strength 0–100% | Per-theme variants. Keep contrast at least 4.5:1. |
| One section at a time | Shows a single section, with Next and Prev at the bottom and progress dots | collapse "Go deeper" by default (on); show the "60 seconds" summary first (on) | Sections: overview (masthead, angle, TL;DR), each `section.deep`, Quick takes, Also major, On the calendar, Did you know?, Quiz. A native bottom bar shows "Section 3 of 8 · 4 min". |
| Read aloud | Reads the edition with the current sentence or word highlighted | rate 0.7–2.0× (1.0); voice; highlight sentence or word; skip "Go deeper" (off) | Sentences come from the DOM (BreakIterator) and queue to TextToSpeech; `onRangeStart` drives `highlightRange`. **Math:** skip the SVG and read the equation box's "In words: …" line (`p.reads`), which every equation has. Media-style controls; keeps playing with the screen off only if Ofir allows it. |
| Focus timer | A timed reading session with a gentle end | 10 / 15 / 25 / 45 min (15); optional break reminder | A small countdown chip in the top bar. At the end, a soft haptic and the prompt "Take a 3-minute break? · Keep going". Foreground only, never a notification. |
| Distraction-free | Hides bars, sidebar, rail and chips; immersive mode | toggle; tap the top edge to peek | `WindowInsetsControllerCompat`, with system bars shown transiently by swipe. |
| Progress cues | Check marks on finished sections, "≈ 6 min left", time per section | on | From word counts at import and the editions' own `span.rt` values. |

**Presets:**

- **Off**
- **Calm:** spacing plus tint
- **Focus:** ruler, spotlight and spacing
- **Deep focus:** one section at a time, ruler, timer and distraction-free
- **Listen:** read-aloud with sentence highlight
- **Custom:** one saved preset

**Keep the copy honest.** Present the helpers as preferences to try ("Try Focus"), never as treatments. The evidence differs by helper:

- **Letter spacing:** extra letter spacing improved reading for children with dyslexia in a well-known study (Zorzi et al., PNAS 2012). Effects for adults and for ADHD are less clear.
- **Bionic-style bolding:** published tests haven't shown reliable gains in speed or comprehension, though some readers prefer it.
- **The rest:** rulers, spotlighting, chunking, timers and read-aloud are comfort and focus aids with mixed or mostly anecdotal evidence.

## Accessibility

- **TalkBack:** content descriptions, sensible reading order, and quiz options announced as buttons with their state. WebView content uses semantic HTML. Equation boxes announce their "In words" line.
- **Font scale:** layouts survive system font scale up to 200%.
- **Touch targets:** at least 48 dp.
- **Focus:** visible focus for keyboard use on the inner screen (Ctrl shortcuts: \ for the sidebar, F for search, ←/→ for the previous and next edition).

## Icon

Keep the current adaptive icon from `reference/wrapper-apk/res/`:

- a blue `#1E5A96` background;
- a serif "D" from Source Serif 4 Semibold in `#F5F6F8`, with a double masthead rule;
- a monochrome layer for themed icons.

A preview is in `reference/icon/`. Refine it if needed, but it's already recognizably Ofir's.
