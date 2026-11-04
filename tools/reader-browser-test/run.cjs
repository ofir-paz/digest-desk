#!/usr/bin/env node
/*
 * Browser tests for the reader page (core/reader/src/main/assets/reader), run in real Chromium, which is
 * the engine inside Android's WebView. A small local server plays the part of the app's asset loader:
 * it serves the shell, the fonts and the editions from the same URLs the app uses, and anything else is a failure.
 *
 *   NODE_PATH=$(npm root -g) node tools/reader-browser-test/run.cjs [--shots <dir>]
 *
 * Needs Playwright with Chromium installed. Uses synthetic editions, and also the owner's real editions
 * when they exist locally (git-ignored); screenshots of real editions go to --shots only and are never committed.
 */
const http = require('http');
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

const ROOT = path.resolve(__dirname, '..', '..');
const ASSETS = path.join(ROOT, 'core/reader/src/main/assets/reader');
const FONTS = path.join(ROOT, 'core/designsystem/src/main/res/font');
const SYNTHETIC = path.join(ROOT, 'core/data/src/test/resources/synthetic');
const REAL = path.join(ROOT, 'seed-data-repo/editions');
const PARSER = path.join(ROOT, 'core/data/src/main/kotlin/com/ofirpaz/digestdesk/core/data/importer/EditionParser.kt');
const shotsDir = process.argv.includes('--shots') ? process.argv[process.argv.indexOf('--shots') + 1] : null;

const hasReal = fs.existsSync(REAL) && fs.readdirSync(REAL).length > 0;

// ---- the stand-in for the app's asset loader -----------------------------------------------------------
function longSynthetic() {
  // Repeats the synthetic issue's body so there is enough text to scroll through and reflow.
  const html = fs.readFileSync(path.join(SYNTHETIC, 'issue-9/edition.html'), 'utf8');
  const start = html.indexOf('<div class="wrap">') + '<div class="wrap">'.length;
  const end = html.indexOf('</div>\n<svg');
  const inner = html.slice(start, end);
  const tail = html.slice(end + '</div>'.length);
  return '<div class="wrap">' + inner.repeat(14) + '</div>' + tail;
}

function longParagraph() {
  // One paragraph several screens tall, so that reading its middle is common.
  const words = Array.from({ length: 2600 }, (_, i) => `word${i}`).join(' ');
  return `<div class="wrap"><header class="mast"><div class="kicker"><span>T</span></div><h1>Long paragraph</h1></header>
<p class="p" id="big">${words}</p><p class="p">After the long paragraph.</p></div>`;
}

function editionHtml(id) {
  if (id === 'long-1') return longSynthetic();
  if (id === 'long-para') return longParagraph();
  for (const base of [SYNTHETIC, REAL]) {
    const f = path.join(base, id, 'edition.html');
    if (fs.existsSync(f)) return fs.readFileSync(f, 'utf8');
  }
  return null;
}

const requests = [];
const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  requests.push(url.pathname);
  const send = (code, type, body) => { res.writeHead(code, { 'Content-Type': type, 'Cache-Control': 'no-store' }); res.end(body); };
  let m;
  if (url.pathname === '/reader.html') return send(200, 'text/html', fs.readFileSync(path.join(ASSETS, 'reader.html')));
  if (['/reader.css', '/reader.js', '/charts.js', '/desk.js', '/mathjax/tex-svg.js'].includes(url.pathname)) {
    const type = url.pathname.endsWith('.css') ? 'text/css' : 'text/javascript';
    return send(200, type, fs.readFileSync(path.join(ASSETS, url.pathname.slice(1))));
  }
  if ((m = /^\/fonts\/([a-z0-9-]+\.woff2)$/.exec(url.pathname)) && fs.existsSync(path.join(ASSETS, 'fonts', m[1]))) {
    return send(200, 'font/woff2', fs.readFileSync(path.join(ASSETS, 'fonts', m[1])));
  }
  if ((m = /^\/fonts\/([a-z0-9_]+\.ttf)$/.exec(url.pathname)) && fs.existsSync(path.join(FONTS, m[1]))) {
    return send(200, 'font/ttf', fs.readFileSync(path.join(FONTS, m[1])));
  }
  if ((m = /^\/edition\/([A-Za-z0-9._-]+)\.html$/.exec(url.pathname))) {
    const html = editionHtml(m[1]);
    if (html) return send(200, 'text/html', html);
  }
  return send(404, 'text/plain', 'not found');
});

// ---- tiny test runner ----------------------------------------------------------------------------------
let passed = 0, failed = 0;
const failures = [];
async function test(name, fn) {
  try { await fn(); passed++; console.log('ok    ' + name); }
  catch (e) { failed++; failures.push(name); console.log('FAIL  ' + name + '\n      ' + String(e.message).split('\n').join('\n      ')); }
}
function eq(actual, expected, what) { if (actual !== expected) throw new Error(`${what}: expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`); }
function near(actual, expected, tol, what) { if (!(Math.abs(actual - expected) <= tol)) throw new Error(`${what}: expected ${expected} ±${tol}, got ${actual}`); }
function truthy(v, what) { if (!v) throw new Error(what); }

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function openReader(browser, { width = 411, height = 891, reducedMotion = 'no-preference' } = {}) {
  const context = await browser.newContext({ viewport: { width, height }, deviceScaleFactor: 2, reducedMotion });
  const page = await context.newPage();
  page.errors = [];
  page.on('pageerror', (e) => page.errors.push('pageerror: ' + e.message));
  page.on('console', (m) => { if (m.type() === 'error') page.errors.push('console: ' + m.text()); });
  await page.addInitScript(() => {
    window.__msgs = [];
    window.DeskBridge = { postMessage: (s) => window.__msgs.push(JSON.parse(s)) };
  });
  await page.goto(`http://127.0.0.1:${server.address().port}/reader.html`);
  await page.waitForFunction(() => window.DeskReader && window.__msgs.some((m) => m.t === 'shell'));
  return page;
}
const msgs = (page, t) => page.evaluate((t) => window.__msgs.filter((m) => m.t === t), t);
async function loadEdition(page, id, opts) {
  await page.evaluate(([id, opts]) => { window.__msgs.length = 0; window.DeskReader.load(id, opts); }, [id, opts || {}]);
  await page.waitForFunction(() => window.__msgs.some((m) => m.t === 'ready' || m.t === 'error'), null, { timeout: 15000 });
  const ready = (await msgs(page, 'ready'))[0];
  if (!ready) throw new Error('edition did not load: ' + JSON.stringify(await msgs(page, 'error')));
  return ready;
}

// The place is the text at the reading line, so that is what tests follow: mark a word, check it later.
const LINE = 36;   // one line of body text is about 29px; allow a little more
async function markWord(page, y = 260) {
  return page.evaluate((y) => {
    const r = document.caretRangeFromPoint(Math.round(innerWidth / 2), y);
    const n = r.startContainer;
    const range = document.createRange(); range.setStart(n, r.startOffset); range.setEnd(n, Math.min(r.startOffset + 1, n.nodeValue.length));
    window.__w = range; return range.getBoundingClientRect().top;
  }, y);
}
const wordTop = (page) => page.evaluate(() => window.__w.getBoundingClientRect().top);
const blockTop = (page, b) => page.evaluate((b) => document.querySelector(`[data-b="${b}"]`).getBoundingClientRect().top, b);

(async () => {
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const browser = await chromium.launch();
  console.log(`Chromium ${browser.version()}, real editions ${hasReal ? 'present' : 'absent (synthetic only)'}\n`);

  // ---------------------------------------------------------------------------------------------
  await test('the numbering rule in reader.js is identical to EditionParser.BLOCK_SELECTOR', async () => {
    const kt = fs.readFileSync(PARSER, 'utf8');
    const body = kt.slice(kt.indexOf('BLOCK_SELECTOR: String ='), kt.indexOf('public fun parse'));
    const fromKotlin = [...body.matchAll(/"((?:[^"\\]|\\.)*)"/g)].map((m) => m[1]).join('');
    const page = await openReader(browser);
    const fromJs = await page.evaluate(() => window.DeskReader.blockSelector);
    eq(fromJs, fromKotlin, 'selector');
    await page.context().close();
  });

  await test('synthetic issue: loads, numbers 38 blocks like the importer, hides leftovers, no errors', async () => {
    const page = await openReader(browser);
    const ready = await loadEdition(page, 'issue-9');
    eq(ready.blocks, 38, 'block count (same as the importer test)');
    const nums = await page.evaluate(() => [...document.querySelectorAll('[data-b]')].map((e) => +e.dataset.b));
    eq(JSON.stringify(nums), JSON.stringify([...Array(38).keys()]), 'data-b runs 0..37 in order');
    eq(await page.evaluate(() => getComputedStyle(document.querySelector('.quiz .end')).display), 'none', '.quiz .end');
    eq(await page.evaluate(() => document.documentElement.classList.contains('is-loading')), false, 'loading class removed');
    const cache = await page.evaluate(() => { const r = document.getElementById('MJX-SVG-global-cache').getBoundingClientRect(); return [r.width, r.height]; });
    eq(JSON.stringify(cache), '[0,0]', 'glyph cache takes no room');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join(' | '));
    await page.context().close();
  });

  if (hasReal) {
    await test('real editions: block counts match what the importer counted (75, 80, 94, 81, 88)', async () => {
      const expected = { 'issue-1': 75, 'issue-2': 80, 'issue-3': 94, 'issue-4': 81, 'issue-5': 88 };
      const page = await openReader(browser);
      for (const [id, n] of Object.entries(expected)) {
        const ready = await loadEdition(page, id);
        eq(ready.blocks, n, id);
      }
      eq(page.errors.length, 0, 'page errors: ' + page.errors.join(' | '));
      await page.context().close();
    });

    await test('real editions: the chart scripts ran and drew their charts', async () => {
      const page = await openReader(browser);
      let drawn = 0;
      for (const id of ['issue-1', 'issue-2', 'issue-3', 'issue-4', 'issue-5']) {
        await loadEdition(page, id);
        const figs = await page.evaluate(() => [...document.querySelectorAll('.fig .plot')].map((p) => p.querySelector('svg') !== null));
        truthy(figs.every(Boolean), `${id}: a chart has no drawing`);
        drawn += figs.length;
      }
      truthy(drawn >= 3, 'expected at least 3 charts across the editions, got ' + drawn);
      await page.context().close();
    });

    await test('real editions: math renders (every <use> glyph resolves)', async () => {
      const page = await openReader(browser);
      for (const id of ['issue-1', 'issue-3', 'issue-5']) {
        await loadEdition(page, id);
        const missing = await page.evaluate(() => {
          const bad = [];
          document.querySelectorAll('use').forEach((u) => {
            const href = u.getAttribute('xlink:href') || u.getAttribute('href') || '';
            if (href.startsWith('#') && !document.getElementById(href.slice(1))) bad.push(href);
          });
          return bad.length;
        });
        eq(missing, 0, `${id}: unresolved math glyph references`);
      }
      await page.context().close();
    });
  }

  await test('nothing is requested except the shell, its fonts and the edition (no network)', async () => {
    requests.length = 0;
    const page = await openReader(browser);
    await loadEdition(page, hasReal ? 'issue-3' : 'issue-9');
    const allowed = /^\/(reader\.html|reader\.css|reader\.js|charts\.js|desk\.js|mathjax\/tex-svg\.js|fonts\/[a-z0-9_]+\.ttf|edition\/[A-Za-z0-9._-]+\.html)$/;
    const odd = requests.filter((r) => !allowed.test(r));
    eq(JSON.stringify(odd), '[]', 'unexpected requests');
    await page.context().close();
  });

  await test('theme: variables are applied, and hostile values or names are ignored', async () => {
    requests.length = 0;
    const page = await openReader(browser);
    await loadEdition(page, 'issue-9');
    await page.evaluate(() => window.DeskReader.setTheme({
      '--bg': '#101010', '--ink': '#fafafa', 'color-scheme': 'dark',
      'background': 'red',                                  // not a custom property: ignored
      '--accent': 'url(http://evil.example/x.png)',          // would fetch if it ever reached a background
      '--rule': 'red;} body{display:none',                   // an attempt to break out of the declaration
    }));
    await sleep(100);
    eq(await page.evaluate(() => getComputedStyle(document.body).backgroundColor), 'rgb(16, 16, 16)', 'body background');
    eq(await page.evaluate(() => document.documentElement.dataset.theme), 'dark', 'theme flag');
    eq(await page.evaluate(() => getComputedStyle(document.documentElement).getPropertyValue('--accent').trim()), '#1e5a96', '--accent keeps its default; the url() value was refused');
    eq(await page.evaluate(() => getComputedStyle(document.body).display), 'block', 'body still shown');
    truthy(!requests.some((r) => r.includes('evil')), 'a hostile url was requested');
    await page.context().close();
  });

  await test('links: external links go to the app, other schemes do nothing, the page never navigates', async () => {
    const page = await openReader(browser);
    await loadEdition(page, 'issue-9');
    const startUrl = page.url();
    await page.evaluate(() => {
      const wrap = document.querySelector('.wrap');
      const mk = (href, id) => { const a = document.createElement('a'); a.href = href; a.id = id; a.textContent = id; wrap.appendChild(a); };
      mk('javascript:alert(1)', 'js'); mk('file:///etc/passwd', 'file'); mk('intent://x#Intent;end', 'intent'); mk('data:text/html,hi', 'data');
      window.__msgs.length = 0;
    });
    await page.click('.meta a[href^="https://arxiv.org"]');
    for (const id of ['js', 'file', 'intent', 'data']) await page.click('#' + id);
    await sleep(100);
    const links = await msgs(page, 'link');
    eq(links.length, 1, 'only the https link is passed to the app');
    eq(links[0].url, 'https://arxiv.org/abs/2601.00001', 'link url');
    eq(page.url(), startUrl, 'the page did not navigate');
    await page.context().close();
  });

  await test('"Go deeper" opens and closes with an animation, and instantly with reduced motion', async () => {
    for (const reducedMotion of ['no-preference', 'reduce']) {
      const page = await openReader(browser, { reducedMotion });
      await loadEdition(page, 'issue-9');
      const sel = 'details.deeper';
      eq(await page.evaluate((s) => document.querySelector(s).open, sel), false, 'starts closed');
      await page.click(`${sel} > summary`);
      await sleep(reducedMotion === 'reduce' ? 50 : 400);
      eq(await page.evaluate((s) => document.querySelector(s).open, sel), true, `opened (${reducedMotion})`);
      await page.click(`${sel} > summary`);
      await sleep(reducedMotion === 'reduce' ? 50 : 400);
      eq(await page.evaluate((s) => document.querySelector(s).open, sel), false, `closed (${reducedMotion})`);
      eq(await page.evaluate((s) => document.querySelector(s).style.overflow, sel), '', 'overflow restored');
      await page.context().close();
    }
  });

  await test('older / newer buttons post the edition to open, and a missing neighbour is disabled', async () => {
    const page = await openReader(browser);
    await loadEdition(page, 'issue-9', { nav: { older: { id: 'issue-1', label: 'Issue 1', title: 'The first' }, newer: null } });
    const state = await page.evaluate(() => [...document.querySelectorAll('#foot button')].map((b) => ({ d: b.disabled, t: b.textContent })));
    eq(state.length, 2, 'two buttons');
    eq(state[0].d, false, 'older enabled'); eq(state[1].d, true, 'newer disabled');
    truthy(state[0].t.includes('Issue 1 · The first'), 'older label');
    await page.click('#foot button:not([disabled])');
    eq((await msgs(page, 'nav'))[0].id, 'issue-1', 'nav message');
    await page.context().close();
  });

  // ---- position: the reason this layer exists -----------------------------------------------------
  const longId = hasReal ? 'issue-3' : 'long-1';

  await test('FOLD: unfolding and folding again keeps the same words at the same place on screen', async () => {
    const page = await openReader(browser, { width: 411, height: 891 });         // cover screen
    await loadEdition(page, longId);
    await page.evaluate(() => window.scrollTo(0, Math.floor((document.documentElement.scrollHeight - innerHeight) * 0.43)));
    await sleep(500);
    const before = await markWord(page);
    const scrollBefore = await page.evaluate(() => window.scrollY);
    for (const [w, h] of [[840, 900], [411, 891], [700, 1000], [411, 891]]) {         // unfold, fold, tablet-ish, fold
      await page.setViewportSize({ width: w, height: h });
      await sleep(450);
      near(await wordTop(page), before, LINE, `the marked words after resizing to ${w}x${h}`);
    }
    await page.setViewportSize({ width: 840, height: 900 });
    await sleep(450);
    truthy(Math.abs((await page.evaluate(() => window.scrollY)) - scrollBefore) > 100, 'the page really reflowed (so this test means something)');
    await page.context().close();
  });

  await test('FOLD: in the middle of a very long paragraph, the same words stay at the same height', async () => {
    const page = await openReader(browser, { width: 411, height: 891 });
    await loadEdition(page, 'long-para');
    const probeY = 260;   // about where the reader looks: upper part of the screen
    await page.evaluate(() => window.scrollTo(0, 1500));          // deep inside the paragraph
    await sleep(500);
    // Remember the word on the line at probeY, independently of the reader's own bookkeeping.
    const word = await page.evaluate((y) => {
      const r = document.caretRangeFromPoint(Math.round(innerWidth / 2), y);
      const n = r.startContainer;
      const range = document.createRange(); range.setStart(n, r.startOffset); range.setEnd(n, Math.min(r.startOffset + 1, n.nodeValue.length));
      window.__w = range; return { text: n.nodeValue.slice(Math.max(0, r.startOffset - 8), r.startOffset + 8), top: range.getBoundingClientRect().top };
    }, probeY);
    const topNow = () => page.evaluate(() => window.__w.getBoundingClientRect().top);
    for (const [w, h] of [[840, 900], [411, 891], [721, 850], [411, 891], [900, 700], [411, 891]]) {
      await page.setViewportSize({ width: w, height: h });
      await sleep(450);
      near(await topNow(), word.top, 3, `the words "${word.text}" after resizing to ${w}x${h}`);
    }
    await page.context().close();
  });

  await test('FOLD: a text-size change in the same moment as the fold does not move the place', async () => {
    // The app changes text size (18 sp on the cover screen, 19 on the inner one) while the width changes.
    const page = await openReader(browser, { width: 411, height: 891 });
    await loadEdition(page, 'long-para');
    await page.evaluate(() => window.scrollTo(0, 1500));
    await sleep(500);
    const word = await page.evaluate(() => {
      const r = document.caretRangeFromPoint(Math.round(innerWidth / 2), 260);
      const range = document.createRange(); range.setStart(r.startContainer, r.startOffset); range.setEnd(r.startContainer, r.startOffset + 1);
      window.__w = range; return range.getBoundingClientRect().top;
    });
    // Resize and issue the app's commands back to back, without waiting between them.
    await page.setViewportSize({ width: 840, height: 900 });
    await page.evaluate(() => { window.DeskReader.setInsets({ top: 96, bottom: 34, left: 0, right: 0 }); window.DeskReader.setFontSize(19); });
    await sleep(600);
    // The text is 19 px now rather than 18, so allow for one line of difference, but not half a screen.
    near(await page.evaluate(() => window.__w.getBoundingClientRect().top), word, 45, 'the word after fold + text size change');
    await page.context().close();
  });

  await test('FOLD: folding with a paragraph partly scrolled off the top keeps the words there', async () => {
    const page = await openReader(browser, { width: 840, height: 900 });
    await loadEdition(page, longId);
    await page.evaluate(() => { const el = document.querySelector('[data-b="20"]'); window.scrollBy(0, el.getBoundingClientRect().top + 37); });
    await sleep(500);
    const before = await markWord(page);
    await page.setViewportSize({ width: 411, height: 891 });
    await sleep(450);
    near(await wordTop(page), before, LINE, 'the marked words after folding');
    await page.context().close();
  });

  await test('FOLD: many folds in a row do not make the place creep', async () => {
    const page = await openReader(browser, { width: 411, height: 891 });
    await loadEdition(page, 'long-para');
    await page.evaluate(() => window.scrollTo(0, 1500));
    await sleep(500);
    const before = await markWord(page);
    for (let i = 0; i < 8; i++) {
      await page.setViewportSize({ width: 840, height: 900 }); await sleep(350);
      await page.setViewportSize({ width: 411, height: 891 }); await sleep(350);
    }
    near(await wordTop(page), before, LINE, 'the marked words after eight fold/unfold cycles');
    await page.context().close();
  });

  await test('restores the saved position on load, without a visible jump', async () => {
    const page = await openReader(browser);
    await loadEdition(page, longId, { anchor: { block: 20, offset: -12 } });
    near(await blockTop(page, 20), -12, 2, 'block 20 top after load');
    eq(await page.evaluate(() => document.documentElement.classList.contains('is-loading')), false, 'revealed only after restoring');
    const a = (await msgs(page, 'anchor')).pop();
    truthy(a.block === 20 || a.block === 19, 'the first reported anchor is the restored one: ' + JSON.stringify(a));
    await page.context().close();
  });

  await test('text size, column width, insets and theme changes keep the place', async () => {
    const page = await openReader(browser);
    await loadEdition(page, longId, { anchor: { block: 25, offset: 40 } });
    await sleep(300);
    const before = await markWord(page);
    const hBefore = await page.evaluate(() => document.documentElement.scrollHeight);
    await page.evaluate(() => window.DeskReader.setFontSize(24));
    await sleep(450);
    truthy((await page.evaluate(() => document.documentElement.scrollHeight)) > hBefore * 1.1, 'bigger text makes the page longer');
    near(await wordTop(page), before, 2 * LINE, 'after enlarging text');
    await page.evaluate(() => window.DeskReader.setFontSize(15));
    await sleep(450);
    near(await wordTop(page), before, 3 * LINE, 'after shrinking text');
    await page.evaluate(() => window.DeskReader.setMeasure('60rem'));
    await sleep(450);
    near(await wordTop(page), before, 3 * LINE, 'after widening the column');
    await page.evaluate(() => window.DeskReader.setInsets({ top: 96, bottom: 34, left: 0, right: 0 }));
    await sleep(450);
    near(await wordTop(page), before, 3 * LINE, 'after the insets changed');
    await page.evaluate(() => window.DeskReader.setTheme({ '--serif': '"Source Serif 4", Georgia, serif', '--ink': '#222222' }));
    await sleep(450);
    near(await wordTop(page), before, 3 * LINE, 'after the theme changed');
    await page.context().close();
  });

  await test('scrolling reports a position at most about 4 times a second, and progress reaches 1 at the end', async () => {
    const page = await openReader(browser);
    await loadEdition(page, longId);
    await page.evaluate(() => { window.__msgs.length = 0; });
    const t0 = Date.now();
    for (let i = 0; i < 30; i++) { await page.mouse.wheel(0, 120); await sleep(30); }
    await sleep(400);
    const n = (await msgs(page, 'anchor')).length;
    const seconds = (Date.now() - t0) / 1000;
    truthy(n >= 1 && n <= Math.ceil(seconds * 4) + 2, `${n} anchor messages in ${seconds.toFixed(1)}s`);
    await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
    await sleep(500);
    eq((await msgs(page, 'anchor')).pop().progress, 1, 'progress at the end');
    await page.context().close();
  });

  await test('blocks scrolled with scrollToBlock land just below the top bar', async () => {
    const page = await openReader(browser);
    await loadEdition(page, longId);
    await page.evaluate(() => window.DeskReader.setInsets({ top: 100, bottom: 0, left: 0, right: 0 }));
    await sleep(200);
    await page.evaluate(() => window.DeskReader.scrollToBlock(30));
    await sleep(300);
    near(await blockTop(page, 30), 108, 3, 'block 30 sits 8px under the 100px bar');
    await page.context().close();
  });

  // ---- pictures for people (never committed) ------------------------------------------------------
  // ---- desk.js: saves, quizzes, feedback, helpers, read aloud ----

  await test('save buttons appear on paper headings, post the paper, and do not change the numbering', async () => {
    const page = await openReader(browser);
    const ready = await loadEdition(page, 'issue-9');
    const block = await page.evaluate(() => +document.querySelector('section.deep h2').dataset.b);
    await page.evaluate((b) => window.DeskReader.setExtras({ id: 'issue-9', papers: [{ key: 'arxiv:1', block: b, saved: false }] }), block);
    await sleep(100);
    eq(await page.evaluate(() => document.querySelectorAll('button.bm').length), 1, 'save buttons');
    await page.click('button.bm');
    const saves = await msgs(page, 'save');
    eq(JSON.stringify(saves[0]), JSON.stringify({ t: 'save', key: 'arxiv:1', on: true }), 'save message');
    eq(await page.evaluate(() => document.querySelectorAll('[data-b]').length), ready.blocks, 'block count unchanged');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  await test('multiple choice: a tap shows right or wrong with text, posts the answer, and saved answers come back', async () => {
    const page = await openReader(browser);
    await loadEdition(page, 'spotlight-9');
    await page.evaluate(() => window.DeskReader.setExtras({ id: 'spotlight-9', papers: [], quiz: { id: 's9', type: 'mcq', answers: { 2: 'A' } } }));
    await sleep(100);
    const q1 = await page.$$('.mcq-q');
    const right = await q1[0].evaluate((q) => q.dataset.answer);
    await (await q1[0].$(`.mcq-opt[data-k="${right}"]`)).click();
    const sent = await msgs(page, 'mcq');
    eq(JSON.stringify(sent[0]), JSON.stringify({ t: 'mcq', quiz: 's9', q: '1', k: right }), 'mcq message');
    truthy((await q1[0].$eval('.mcq-verdict', (v) => v.textContent)).includes('Correct'), 'verdict says correct');
    truthy(await q1[1].evaluate((q) => q.dataset.done === '1'), 'restored answer shown');
    truthy((await page.$eval('.mcq-score', (e) => e.textContent)).includes('of'), 'score shown');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  await test('multiple choice runs one question at a time: answer, read why, Next, then the score', async () => {
    const page = await openReader(browser);
    await loadEdition(page, 'spotlight-9');
    await page.evaluate(() => window.DeskReader.setExtras({ id: 'spotlight-9', papers: [], quiz: { id: 's9', type: 'mcq', answers: {} } }));
    await sleep(100);
    const visible = () => page.evaluate(() => [...document.querySelectorAll('.mcq-q')].map((q) => !q.classList.contains('step-hidden')));
    eq(JSON.stringify(await visible()), JSON.stringify([true, false]), 'only the first question shows');
    truthy((await page.$eval('.mcq-prog', (e) => e.textContent)).includes('Question 1 of 2'), 'progress line');
    eq(await page.$eval('.mcq-q .mcq-next', (b) => b.hidden), true, 'no Next before answering');
    // A wrong answer still shows the explanation.
    const wrong = await page.$eval('.mcq-q', (q) => ['A', 'B', 'C', 'D'].find((k) => k !== q.dataset.answer));
    await page.click(`.mcq-q .mcq-opt[data-k="${wrong}"]`);
    truthy(await page.$eval('.mcq-q .mcq-why', (w) => !w.hidden), 'explanation shown after a wrong answer');
    await page.click('.mcq-q .mcq-next');
    eq(JSON.stringify(await visible()), JSON.stringify([false, true]), 'second question shows');
    const right = await page.$eval('.mcq-q ~ .mcq-q', (q) => q.dataset.answer);
    await page.click(`.mcq-q ~ .mcq-q .mcq-opt[data-k="${right}"]`);
    await page.click('.mcq-q ~ .mcq-q .mcq-next');
    eq(await page.$eval('.mcq-big', (e) => e.textContent), '1 of 2', 'score at the end');
    if (shotsDir) await page.screenshot({ path: path.join(shotsDir, 'reader-quiz-score.png') });
    await page.click('.mcq-review');
    eq(JSON.stringify(await visible()), JSON.stringify([true, true]), 'review shows every question');
    eq((await msgs(page, 'mcq')).length, 2, 'both answers posted');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  await test('written answers: fields appear, drafts post as you type, submit posts, and feedback with maths renders', async () => {
    const page = await openReader(browser);
    await loadEdition(page, 'issue-9');
    await page.evaluate(() => window.DeskReader.setExtras({ id: 'issue-9', papers: [], quiz: { id: 'q9', type: 'open', texts: { 1: 'earlier draft' }, done: false,
      feedback: { md: '**Q1.** Good. The bound is $O(\\sqrt{n})$, and\n\n- it holds for $L \\ge 2$', summary: 'Nice work', score: 3, total: 4 } } }));
    await sleep(100);
    eq(await page.$eval('textarea.qa', (t) => t.value), 'earlier draft', 'restored draft');
    await page.fill('textarea.qa', 'my new answer');
    await sleep(900);
    const drafts = await msgs(page, 'draft');
    truthy(drafts.some((d) => d.text === 'my new answer' && d.quiz === 'q9' && d.q === '1'), 'draft posted: ' + JSON.stringify(drafts));
    await page.click('.qsubmit');
    eq((await msgs(page, 'submit')).length, 1, 'submit posted');
    await page.waitForFunction(() => document.querySelector('.fb mjx-container svg'), null, { timeout: 10000 });
    truthy(await page.$eval('.fb', (f) => f.textContent.includes('Nice work')), 'feedback summary shown');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  await test('helpers: ruler, spotlight, bolding, tint and spacing apply and undo without breaking maths or numbering', async () => {
    const page = await openReader(browser);
    const id = hasReal ? 'issue-5' : 'issue-9';
    const ready = await loadEdition(page, id);
    const glyphsBefore = await page.evaluate(() => document.querySelectorAll('mjx-container use').length);
    await page.evaluate(() => window.DeskReader.setHelpers({ font: 'atkinson', lineHeight: 1.9, letter: 0.04, word: 0.1, para: 1.2, tint: 'cream', tintStrength: 70,
      ruler: { on: true, lines: 2, dim: 45, pos: 40 }, spotlight: { on: true, dim: 60, pos: 40 }, bold: { on: true, strength: 40 } }));
    await sleep(300);
    truthy(await page.evaluate(() => document.querySelectorAll('.fx .fxb').length > 50), 'words bolded');
    truthy(await page.evaluate(() => document.documentElement.classList.contains('ruler') && document.documentElement.classList.contains('spot')), 'ruler and spotlight on');
    eq(await page.evaluate(() => document.querySelectorAll('mjx-container use').length), glyphsBefore, 'maths untouched');
    eq(await page.evaluate(() => document.querySelectorAll('[data-b]').length), ready.blocks, 'numbering unchanged');
    if (shotsDir) await page.screenshot({ path: path.join(shotsDir, 'reader-helpers.png') });
    await page.evaluate(() => window.DeskReader.setHelpers({}));
    await sleep(200);
    eq(await page.evaluate(() => document.querySelectorAll('.fx').length), 0, 'bolding undone');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  await test('one section at a time: shows one section with Previous/Next, and a jump reveals the right section', async () => {
    const page = await openReader(browser);
    await loadEdition(page, 'issue-9');
    await page.evaluate(() => window.DeskReader.setHelpers({ sections: { on: true } }));
    await sleep(200);
    truthy(await page.$('.secnav .sn-next'), 'section nav shown');
    const hidden = await page.evaluate(() => document.querySelectorAll('.sec-hidden').length);
    truthy(hidden > 0, 'other sections hidden');
    await page.click('.sn-next');
    truthy((await page.$eval('.sn-label', (e) => e.textContent)).startsWith('Section 2'), 'moved to section 2');
    const last = await page.evaluate(() => document.querySelectorAll('[data-b]').length - 1);
    await page.evaluate((b) => window.DeskReader.scrollToBlock(b), last);
    truthy(await page.evaluate((b) => !document.querySelector(`[data-b="${b}"]`).closest('.sec-hidden'), last), 'jump target visible');
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  await test('read aloud: sentences come from the reading line on, equations read their "In words" line, highlight works', async () => {
    const page = await openReader(browser);
    await loadEdition(page, hasReal ? 'issue-5' : 'issue-9');
    const list = JSON.parse(await page.evaluate(() => window.DeskReader.sentences()));
    truthy(list.length > 10, 'sentences: ' + list.length);
    truthy(!list.some((t) => /MJX|\\frac/.test(t)), 'no raw maths read');
    await page.evaluate(() => window.DeskReader.speakAt(3));
    truthy(await page.evaluate(() => CSS.highlights.has('speak')), 'highlight set');
    await page.evaluate(() => window.DeskReader.speakEnd());
    eq(page.errors.length, 0, 'page errors: ' + page.errors.join('; '));
    await page.context().close();
  });

  if (shotsDir) {
    fs.mkdirSync(shotsDir, { recursive: true });
    const themes = {
      light: { '--bg': '#f5f6f8', '--surface': '#ffffff', '--chrome': '#eceef2', '--ink': '#1b1e25', '--muted': '#5a616e', '--rule': '#d8dce3', '--accent': '#1e5a96', '--accent-soft': '#e2ebf5', '--you': '#2c7550', '--angle': '#9c6215', '--eqrule': '#8b93b8', '--s1': '#2a78d6', '--s2': '#eb6834', '--s3': '#189d6d', '--grid': '#e3e6ec' },
      dark: { '--bg': '#121419', '--surface': '#1a1d24', '--chrome': '#16191f', '--ink': '#e7e9ee', '--muted': '#9ba2ae', '--rule': '#2d323b', '--accent': '#86b6ea', '--accent-soft': '#1d2b3b', '--you': '#6fc593', '--angle': '#e2aa5c', '--eqrule': '#6a7299', '--s1': '#3987e5', '--s2': '#d95926', '--s3': '#199e70', '--grid': '#2a2f38', 'color-scheme': 'dark' },
    };
    const id = hasReal ? 'issue-5' : 'long-1';
    for (const [name, vars] of Object.entries(themes)) {
      const page = await openReader(browser, { width: 411, height: 891 });
      await loadEdition(page, id);
      await page.evaluate(([v]) => { window.DeskReader.setTheme(v); window.DeskReader.setInsets({ top: 96, bottom: 34, left: 0, right: 0 }); }, [vars]);
      await sleep(300);
      await page.screenshot({ path: path.join(shotsDir, `reader-${name}-top.png`) });
      await page.evaluate(() => window.DeskReader.scrollToBlock(Math.floor(window.DeskReader.blockSelector ? document.querySelectorAll('[data-b]').length * 0.18 : 10)));
      await sleep(300);
      await page.screenshot({ path: path.join(shotsDir, `reader-${name}-body.png`) });
      await page.context().close();
    }
    const wide = await openReader(browser, { width: 840, height: 900 });
    await loadEdition(wide, id);
    await wide.evaluate(([v]) => window.DeskReader.setTheme(v), [themes.light]);
    await sleep(300);
    await wide.screenshot({ path: path.join(shotsDir, 'reader-inner-top.png') });
    await wide.context().close();
    console.log(`\nscreenshots written to ${shotsDir}`);
  }

  await browser.close();
  server.close();
  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(2); });
