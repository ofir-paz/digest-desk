# Digest Desk for Android: start here

This folder has everything Claude Code needs to build Digest Desk as a real native Android app. The new app replaces the web Desk and the wrapper. It keeps every edition offline, syncs when online, and is built for both Fold screens.

## What's in the folder

| Path | What it is |
|---|---|
| `CLAUDE.md` | Project memory. Claude Code reads it automatically. |
| `docs/01-product-brief.md` | What to build, in your words, with acceptance criteria and phases. |
| `docs/02-architecture.md` | Tech stack, offline storage, the sync engine, and how editions render. |
| `docs/03-design.md` | Visual direction, Fold layouts, the sidebar toggle, and the ADHD reading helpers. |
| `docs/04-data-contract.md` | The sync repo's layout and every file format. The digest task uses it too. |
| `docs/05-digest-task.md` | How the scheduled digest works, and what changes when the app takes over. |
| `seed-data-repo/` | Your 5 issues, saved paper, reading state and schedule controls in the sync format. It becomes your private data repo. |
| `reference/` | The web Desk's code, the wrapper app and its icon, the digest instructions the app depends on, and a raw export of the Desk's data. |
| `signing/` | The key the wrapper app was signed with, so the new app can install over it. It's kept out of git, and the key files are not in this repo at all. Take them from the original handoff zip. |

> **The app repo is public.** The seed editions, reading state and screenshots are git-ignored and live only on your machine; copy them from the original handoff zip into `seed-data-repo/` and `reference/`. The data repo you create in Phase 2 stays private.

## One-time setup on your Mac (about 30 minutes)

1. **Android Studio.** Download the Apple Silicon build from https://developer.android.com/studio, or run `brew install --cask android-studio`. Open it once and let the setup wizard install the SDK.
2. **GitHub CLI.** Run `brew install gh`, then `gh auth login`. You need a free GitHub account. If you don't have Homebrew, see https://brew.sh.
3. **Wireless debugging on the Fold:**
   - Turn on Developer options: Settings → About phone → Software information → tap **Build number** 7 times.
   - Turn on Wireless debugging: Settings → Developer options → **Wireless debugging**.
   - Pair the phone: in Android Studio, open the device menu → **Pair Devices Using Wi‑Fi**. On the phone, tap **Wireless debugging → Pair device with QR code** and scan the code.
   - The phone and the Mac must be on the same Wi‑Fi.
4. **Move this folder** somewhere permanent, for example `~/Projects/digest-desk`.
5. **Open Claude Code in that folder.** Use the Code tab in the Claude desktop app, or run `cd ~/Projects/digest-desk && claude` in Terminal.
6. **Recommended: add Anthropic's Design plugin.** It does design critiques, accessibility reviews and UX copy. In Claude Code, run:
   ```
   /plugin marketplace add anthropics/knowledge-work-plugins
   /plugin install design@knowledge-work-plugins
   ```
   Optional community plugins:
   - KotlinSense or kotlin-lsp, for faster Kotlin error checking.
   - Android Emulator QA or Oh My Android, for inspecting the UI.

   Check these before installing them. `adb` screenshots already cover the basics.
7. **Paste the kickoff prompt below.**

Once the session is running, Claude Code's Remote Control lets you keep steering it from your phone.

## Kickoff prompt

```
Read CLAUDE.md and every file in docs/ before writing any code. Then propose a plan for
Phase 1 from docs/01-product-brief.md and wait for my approval. Phase 1 covers: the Gradle
project and module layout, the design system, and the offline library and reader using
the editions in seed-data-repo/. It must work on both Fold screens, including the
collapsible sidebar on the inner screen. Ask me only what truly blocks you. After I
approve, build it, install it on my Fold over wireless debugging, and show me screenshots
of the cover screen and the inner screen, in light and dark.
```

For later phases, use: "Continue with Phase N from docs/01-product-brief.md. Plan first, then build, install and show me."

## What stays with the Cowork chat

The scheduled digest task stays in Cowork. It keeps running and writing to the web Desk until the app can sync. After that, the Cowork chat updates the task to write to your data repo, in stages described in `docs/05-digest-task.md`.

When Claude Code finishes **Phase 2 (sync)**, and again after **Phase 5 (schedule & requests)**, tell the Cowork chat: "The app is ready for cutover stage B" (or C). Include the data repo's name.

## Things only you can do

- **Approve the data repo.** Claude Code can create it with `gh` when you approve: a private repo, for example `digest-data`.
- **Create the phone's sync token.** On GitHub, create a fine-grained token limited to that one repo, with Contents set to read and write. Paste it into the app on first launch. The steps are in `docs/02-architecture.md` → Auth.
- **Set up Zotero, optional.** You need an API key with write access from https://www.zotero.org/settings/keys, and Zotero sync turned on in the desktop app.
- **Grading written quizzes instantly, optional.** This needs an Anthropic API key, billed separately from your Claude plan. Without one, the next digest run grades your written answers.
