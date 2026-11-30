# Digest Desk on the web

A read-only web reader for any digest that follows the data contract (`docs/04-data-contract.md`). It's a
static site on GitHub Pages, built from this public repo. It holds no editions and no personal data. In the
visitor's browser it reads `editions/<id>/edition.json` and `edition.html` straight from **their own** private
data repo, with **their own** read-only key. A new edition shows up as soon as the digest pushes it. The site
and the digest's setup never need updating.

Anyone with a digest can use the same link. Nothing changes in `DIGEST.md`, the scheduled task or the contract.

## Using it

1. Make a fine-grained GitHub key: **Contents: read**, limited to the one digest repository, with an expiry.
   The connect screen links to GitHub's new-key page, already filled in.
2. Open the site, enter `owner/repo` and the key.
3. "Stay signed in on this browser" is off by default.

## Security

| Threat | What stops it |
|---|---|
| The key reaching anyone but GitHub | The page's policy allows network requests to `https://api.github.com` only. The key goes in the `Authorization` header, never in a URL. Redirects are refused. Requests send no referrer and no cookies. |
| A key with too much power | Only fine-grained keys (`github_pat_…`) are accepted. Classic keys reach every repo you can, so they're refused before any request. The instructions ask for read-only access to one repo, with an expiry. |
| The key left on a shared computer | By default it's kept in `sessionStorage` and gone when the tab closes. It goes in `localStorage` only if you choose to stay signed in. **Sign out** clears both, along with saved reading places. Responses use `cache: 'no-store'`, so editions stay out of the browser's disk cache. |
| A hostile or broken edition (the edition's HTML runs its own chart scripts) | Each edition opens in a fresh `<iframe sandbox="allow-scripts">` (`frame.html`). The frame runs in an opaque origin, so it can't read the key, the site's storage or the parent page. It has no network (`connect-src 'none'`, `img-src data:`). It can't open windows, show dialogs, submit forms or navigate the tab. It gets only its own edition, and every edition gets a new frame. |
| `frame.html` misused on its own | It does nothing unless it is really the sandboxed frame (opaque origin, with a parent). Opened directly, or framed without the sandbox, it accepts no content. |
| Untrusted text from the repo (titles, summaries) | It's set with `textContent` only. Trusted Types with no policies make any `innerHTML` assignment on the page throw. |
| Messages from the frame | Only known message shapes are acted on. Links must be `http(s)` and open in a new tab with no opener. Edition ids must match `[A-Za-z0-9._-]`. |
| Clickjacking (GitHub Pages can't send `X-Frame-Options`) | The page refuses to run inside another site's frame. |
| Third-party code | None. No CDN, analytics or fonts from elsewhere. Every file comes from this repo. |
| Supply chain of the deploy | GitHub Actions are pinned to commit SHAs. The workflow has read-only permissions except the deploy job. The browser tests (security checks included) must pass before anything deploys. |

### Limits to know about

- On a personal GitHub Pages domain (`<user>.github.io`), browser storage is shared by every project site on
  that domain. A "stayed signed in" key could be read by another of the same owner's Pages sites that runs
  hostile code. Keep the default, or serve the site from its own custom domain.
- The key lives in the browser, which protects it less than the phone app's Keystore does. That's why it should
  be read-only, limited to one repo and set to expire.
- A hostile edition can still show misleading content inside its own frame. It can't reach anything outside it.

## Layout

As on the app's inner screen, the library sits beside the reader:

- **Show or hide it** with the button at the top left or <kbd>Ctrl</kbd>+<kbd>\\</kbd> (also while the edition has
  the keyboard).
- **Resize it** by dragging its edge. Double-click the edge to reset; drag it almost shut to hide it. The edge
  also takes the arrow keys.
- **Move it** to the other side with the ⇄ button or the ⋯ menu.
- It's sorted like the app's library: newest first, grouped by month, with the two newest months open and older ones
  folded. Search (titles, papers, authors, subjects) and the filters show every match.
- **Contents** lists the open edition's sections and marks the one you're in.
- Editions count as read at 93%, as in the app. Progress and read marks stay in this browser, stored where the key
  is stored.

Width, side, visibility, theme, text size and line length are remembered in this browser. Below 840 px the library
slides over the reader instead.

## Read-only for now

Saving papers, written quizzes, the schedule and requests stay in the app. Multiple-choice quizzes work in the
page, but answers given on the web are not saved.

## Development

```bash
tools/build-web.sh /tmp/web-site http://127.0.0.1:8000
```

```bash
NODE_PATH=$(npm root -g) node tools/web-reader-test/run.cjs [--shots <dir>]
```

The test builds the site, serves it locally and fakes the GitHub API with the synthetic editions. It covers
reading plus where the key goes and is kept, classic-key refusal, the sandboxed frame against a hostile
edition, `frame.html` on its own, clickjacking and link handling, as well as the sidebar (toggle, drag, sides,
memory), month grouping, contents and read marks.

The edition renderer is the app's own (`core/reader/src/main/assets/reader`), copied in at build time, so the
app and the web always show an edition the same way. `frame.js` stands in for the app's `DeskBridge` and
asset loader.
