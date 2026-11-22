/* Digest Desk web reader: the library page (index.html).
 *
 * Reads editions straight from the reader's private data repo through the GitHub API, with a read-only,
 * fine-grained key, and keeps nothing on a server: there is none. Security rules this file keeps
 * (web/README.md explains them):
 *  - the key goes only to https://api.github.com, in the Authorization header, never in a URL;
 *  - it lives in sessionStorage (this tab only), or in localStorage when the reader asks to stay signed in;
 *  - edition content never touches this page's DOM: it goes to a fresh sandboxed frame (frame.html) per edition;
 *  - text from the repo is set with textContent only (the page's policy forbids building HTML from strings);
 *  - messages from the frame are untrusted: only known shapes are acted on, links must be http(s);
 *  - the page refuses to run inside another site's frame.
 */
(function () {
  'use strict';

  // ---- Refuse to be framed (clickjacking); GitHub Pages can't send X-Frame-Options ------------------------
  if (window.top !== window.self) {
    document.getElementById('framed').hidden = false;
    return;
  }

  var API = 'https://api.github.com';
  var AUTH_KEY = 'desk.auth';
  var REPO_RE = /^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})\/[A-Za-z0-9._-]{1,100}$/;
  var ID_RE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$/;
  var KEY_RE = /^github_pat_[A-Za-z0-9_]{20,255}$/;
  var CLASSIC_RE = /^(ghp|gho|ghu|ghs|ghr)_/;

  // The app's palettes (core/designsystem Palette.kt), as the reader page's CSS variables (ReaderTheme.kt).
  var PALETTES = {
    light: { bg: '#f5f6f8', surface: '#ffffff', chrome: '#eceef2', ink: '#1b1e25', muted: '#5a616e', faint: '#858c98', rule: '#d8dce3', accent: '#1e5a96', 'accent-ink': '#ffffff', 'accent-soft': '#e2ebf5', you: '#2c7550', angle: '#9c6215', eqrule: '#8b93b8', ok: '#2c7550', okbg: '#e6f2ea', bad: '#b0412e', badbg: '#f8e8e4', warn: '#9a5f12', warnbg: '#f6eedf', s1: '#2a78d6', s2: '#eb6834', s3: '#189d6d', grid: '#e3e6ec', scheme: 'light' },
    dark: { bg: '#121419', surface: '#1a1d24', chrome: '#16191f', ink: '#e7e9ee', muted: '#9ba2ae', faint: '#737a86', rule: '#2d323b', accent: '#86b6ea', 'accent-ink': '#0d1826', 'accent-soft': '#1d2b3b', you: '#6fc593', angle: '#e2aa5c', eqrule: '#6a7299', ok: '#6fc593', okbg: '#17291f', bad: '#e8826f', badbg: '#311b17', warn: '#e2aa5c', warnbg: '#2c2316', s1: '#3987e5', s2: '#d95926', s3: '#199e70', grid: '#2a2f38', scheme: 'dark' },
    sepia: { bg: '#f3ebdd', surface: '#faf4e8', chrome: '#eae0cc', ink: '#2e2618', muted: '#6b5e4a', faint: '#8a7c64', rule: '#dccfb8', accent: '#1e5a96', 'accent-ink': '#ffffff', 'accent-soft': '#e9dfcb', you: '#2c7550', angle: '#9c6215', eqrule: '#8b93b8', ok: '#2c7550', okbg: '#e6f2ea', bad: '#b0412e', badbg: '#f8e8e4', warn: '#9a5f12', warnbg: '#f6eedf', s1: '#2a78d6', s2: '#df6231', s3: '#189d6d', grid: '#dccfb8', scheme: 'light' }
  };

  var $ = function (id) { return document.getElementById(id); };

  // ---- Storage: every access can throw (private windows, blocked site data) --------------------------------
  function store(kind) { try { return kind === 'local' ? window.localStorage : window.sessionStorage; } catch (e) { return null; } }
  function get(kind, k) { try { var s = store(kind); return s ? s.getItem(k) : null; } catch (e) { return null; } }
  function put(kind, k, v) { try { var s = store(kind); if (s) s.setItem(k, v); } catch (e) { /* not kept */ } }
  function drop(kind, k) { try { var s = store(kind); if (s) s.removeItem(k); } catch (e) { /* nothing */ } }

  // Settings that are not secret: theme and text size.
  var prefs = { theme: get('local', 'desk.theme') || 'system', fs: Number(get('local', 'desk.fs')) || 18 };
  if (!PALETTES[prefs.theme] && prefs.theme !== 'system') prefs.theme = 'system';
  if (!(prefs.fs >= 14 && prefs.fs <= 26)) prefs.fs = 18;

  // ---- State -----------------------------------------------------------------------------------------------
  var auth = null;         // {repo, key, where: 'session' | 'local'}
  var editions = [];       // catalog entries, newest first
  var pages = new Map();   // id -> edition.html text, this tab only
  var filter = { kind: 'all', q: '' };
  var current = null;      // {id, frame}
  var loadedAt = 0;
  var listToken = 0;

  function readAuth() {
    var where = get('session', AUTH_KEY) ? 'session' : (get('local', AUTH_KEY) ? 'local' : null);
    if (!where) return null;
    try {
      var a = JSON.parse(get(where, AUTH_KEY));
      if (a && REPO_RE.test(a.repo) && KEY_RE.test(a.key)) return { repo: a.repo, key: a.key, where: where };
    } catch (e) { /* fall through */ }
    forgetAuth();
    return null;
  }

  function saveAuth(a) {
    forgetAuth();
    put(a.where, AUTH_KEY, JSON.stringify({ repo: a.repo, key: a.key }));
  }

  function forgetAuth() {
    drop('session', AUTH_KEY);
    drop('local', AUTH_KEY);
  }

  // Reading places are kept where the key is kept, so "not remembered" leaves nothing behind.
  function placeKey(id) { return 'desk.place.' + auth.repo + '.' + id; }
  function readPlace(id) {
    try {
      var p = JSON.parse(get(auth.where, placeKey(id)));
      if (p && Number.isInteger(p.block) && p.block >= 0 && typeof p.offset === 'number' && isFinite(p.offset)) {
        return { block: p.block, offset: p.offset };
      }
    } catch (e) { /* none */ }
    return null;
  }
  function savePlace(id, block, offset) {
    put(auth.where, placeKey(id), JSON.stringify({ block: block, offset: offset }));
  }
  function forgetPlaces() {
    ['session', 'local'].forEach(function (kind) {
      try {
        var s = store(kind);
        if (!s) return;
        for (var i = s.length - 1; i >= 0; i--) {
          var k = s.key(i);
          if (k && k.indexOf('desk.place.') === 0) s.removeItem(k);
        }
      } catch (e) { /* nothing */ }
    });
  }

  // ---- GitHub ----------------------------------------------------------------------------------------------
  function GitHubError(status, message) { this.status = status; this.message = message; }

  function gh(path, raw, a) {
    a = a || auth;
    return fetch(API + path, {
      method: 'GET',
      headers: {
        Accept: raw ? 'application/vnd.github.raw+json' : 'application/vnd.github+json',
        Authorization: 'Bearer ' + a.key,
        'X-GitHub-Api-Version': '2022-11-28'
      },
      cache: 'no-store',          // private content stays out of the browser's disk cache
      credentials: 'omit',
      redirect: 'error',
      referrerPolicy: 'no-referrer'
    }).then(function (r) {
      if (r.ok) return raw ? r.text() : r.json();
      throw new GitHubError(r.status, describe(r));
    }, function () {
      throw new GitHubError(0, "Couldn't reach GitHub. Check your connection and try again.");
    });
  }

  function describe(r) {
    if (r.status === 401) return "GitHub didn't accept this key. It may have expired or been deleted. Make a new one and connect again.";
    if (r.status === 403 && r.headers.get('x-ratelimit-remaining') === '0') return 'GitHub has paused requests from this key for a few minutes. Try again shortly.';
    if (r.status === 403 || r.status === 404) return "This key can't see that repository. Check the name, and that the key was given this repository with read access to contents.";
    return 'GitHub answered with an error (' + r.status + '). Try again in a moment.';
  }

  function repoPath(repo) {
    var parts = repo.split('/');
    return '/repos/' + encodeURIComponent(parts[0]) + '/' + encodeURIComponent(parts[1]);
  }

  function contentPath(rel) {
    return repoPath(auth.repo) + '/contents/' + rel.split('/').map(encodeURIComponent).join('/');
  }

  // Runs fn over items with at most n requests in flight.
  function pool(items, n, fn) {
    var out = new Array(items.length), next = 0;
    function worker() {
      if (next >= items.length) return Promise.resolve();
      var i = next++;
      return fn(items[i]).then(function (v) { out[i] = v; }, function (e) { out[i] = e instanceof GitHubError ? e : null; }).then(worker);
    }
    var workers = [];
    for (var k = 0; k < Math.min(n, items.length); k++) workers.push(worker());
    return Promise.all(workers).then(function () { return out; });
  }

  // ---- Catalog ---------------------------------------------------------------------------------------------
  function str(v, max) { return typeof v === 'string' ? v.slice(0, max || 500) : ''; }

  function clean(id, j) {
    if (!j || typeof j !== 'object') return null;
    var papers = Array.isArray(j.papers) ? j.papers.slice(0, 50).map(function (p) {
      return { title: str(p && p.title, 300), authors: str(p && p.authors, 300), field: str(p && p.field, 120) };
    }) : [];
    var quiz = j.quiz && typeof j.quiz === 'object' && typeof j.quiz.id === 'string' ? { id: str(j.quiz.id, 60), type: str(j.quiz.type, 10) } : null;
    return {
      id: id,
      kind: str(j.kind, 30),
      n: Number.isInteger(j.n) ? j.n : null,
      date: /^\d{4}-\d{2}-\d{2}$/.test(j.date) ? j.date : '',
      title: str(j.title, 300) || id,
      dek: str(j.dek, 600),
      rt: str(j.rt, 120),
      papers: papers,
      quiz: quiz,
      createdAt: str(j.createdAt, 40)
    };
  }

  function loadCatalog() {
    var token = ++listToken;
    setStatus('Loading editions…');
    $('refresh').disabled = true;
    var titleDone = gh(contentPath('user/profile.json'), true).then(function (t) {
      var p = JSON.parse(t);
      if (p && typeof p.title === 'string' && p.title.trim()) $('digest-title').textContent = p.title.trim().slice(0, 80);
    }).catch(function () { /* the default title stays */ });

    var listDone = gh(contentPath('editions'), false).catch(function (e) {
      if (e.status === 404) return [];   // no editions folder yet
      throw e;
    }).then(function (entries) {
      var ids = (Array.isArray(entries) ? entries : [])
        .filter(function (x) { return x && x.type === 'dir' && ID_RE.test(x.name); })
        .map(function (x) { return x.name; });
      return pool(ids, 6, function (id) {
        return gh(contentPath('editions/' + id + '/edition.json'), true).then(function (t) { return clean(id, JSON.parse(t)); });
      });
    }).then(function (list) {
      if (token !== listToken) return;
      var auth401 = list.filter(function (x) { return x instanceof GitHubError && x.status === 401; })[0];
      if (auth401) throw auth401;
      editions = list.filter(function (x) { return x && !(x instanceof GitHubError); });
      editions.sort(function (a, b) {
        return (b.date || '').localeCompare(a.date || '') || (b.createdAt || '').localeCompare(a.createdAt || '') || b.id.localeCompare(a.id);
      });
      loadedAt = Date.now();
      renderList();
      route();
    });

    return Promise.all([titleDone, listDone]).catch(function (e) {
      if (token !== listToken) return;
      if (e instanceof GitHubError && e.status === 401) { signOut(e.message); return; }
      setStatus(e instanceof GitHubError ? e.message : 'Something went wrong while loading editions.');
    }).then(function () { if (token === listToken) $('refresh').disabled = false; });
  }

  // ---- Library ---------------------------------------------------------------------------------------------
  function label(e) {
    var kind = e.kind === 'issue' ? 'Issue' : e.kind === 'spotlight' ? 'Spotlight' : (e.kind ? e.kind.charAt(0).toUpperCase() + e.kind.slice(1) : 'Edition');
    return e.n != null ? kind + ' ' + e.n : kind;
  }

  function niceDate(d) {
    if (!d) return '';
    var p = d.split('-').map(Number);
    var date = new Date(Date.UTC(p[0], p[1] - 1, p[2]));
    if (isNaN(date)) return '';
    return date.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
  }

  function matches(e) {
    if (filter.kind !== 'all' && e.kind !== filter.kind) return false;
    if (!filter.q) return true;
    var hay = [e.title, e.dek, label(e)].concat(e.papers.map(function (p) { return p.title + ' ' + p.authors + ' ' + p.field; })).join(' ').toLowerCase();
    return filter.q.split(/\s+/).every(function (w) { return hay.indexOf(w) !== -1; });
  }

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text != null) n.textContent = text;
    return n;
  }

  function renderList() {
    var list = $('list');
    list.replaceChildren();
    var shown = editions.filter(matches);
    shown.forEach(function (e) {
      var li = el('li');
      var a = el('a', 'card');
      a.href = '#' + e.id;
      a.dataset.id = e.id;
      if (current && current.id === e.id) a.setAttribute('aria-current', 'page');
      var eyebrow = el('span', 'eyebrow');
      eyebrow.appendChild(el('span', 'kind kind-' + (e.kind === 'spotlight' ? 'spotlight' : 'issue'), label(e)));
      if (e.date) eyebrow.appendChild(el('span', 'date', niceDate(e.date)));
      a.appendChild(eyebrow);
      a.appendChild(el('span', 'title', e.title));
      if (e.dek) a.appendChild(el('span', 'dek', e.dek));
      if (e.rt) a.appendChild(el('span', 'rt', e.rt));
      li.appendChild(a);
      list.appendChild(li);
    });
    if (!editions.length) setStatus('No editions yet. They appear here as soon as your digest writes one.');
    else if (!shown.length) setStatus('No editions match.');
    else setStatus(editions.length === 1 ? '1 edition' : editions.length + ' editions');
  }

  function setStatus(t) { $('status').textContent = t; }

  // ---- Reader ----------------------------------------------------------------------------------------------
  function effectiveTheme() {
    if (prefs.theme !== 'system') return prefs.theme;
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
  }

  function themeVars() {
    var p = PALETTES[effectiveTheme()], v = {};
    Object.keys(p).forEach(function (k) { if (k !== 'scheme') v['--' + k] = p[k]; });
    v['color-scheme'] = p.scheme;
    return v;
  }

  function applyTheme() {
    var root = document.documentElement;
    if (prefs.theme === 'system') root.removeAttribute('data-theme');
    else root.setAttribute('data-theme', prefs.theme);
    tell({ cmd: 'theme', vars: themeVars() });
  }

  function tell(msg) {
    // The frame has an opaque origin, so '*' is the only target that reaches it. Each frame shows one edition
    // and is replaced for the next, so a frame can only ever be told about its own edition.
    if (current && current.frame && current.frame.contentWindow) current.frame.contentWindow.postMessage(msg, '*');
  }

  function neighbours(id) {
    var i = editions.findIndex(function (e) { return e.id === id; });
    if (i === -1) return null;
    function ref(e) { return e ? { id: e.id, label: label(e), title: e.title } : null; }
    return { newer: ref(editions[i - 1]), older: ref(editions[i + 1]) };
  }

  function open(id) {
    var entry = editions.find(function (e) { return e.id === id; });
    if (!entry) { close(); return; }
    if (current && current.id === id) { document.body.classList.add('reading'); return; }
    closeFrame();
    current = { id: id, frame: null, ready: false };
    document.body.classList.add('reading');
    $('placeholder').hidden = true;
    $('reader-error').hidden = true;
    markCurrent();
    document.title = entry.title + ' · Digest Desk';

    var mine = current;
    var html = pages.has(id) ? Promise.resolve(pages.get(id)) : gh(contentPath('editions/' + id + '/edition.html'), true).then(function (t) { pages.set(id, t); return t; });
    html.then(function (text) {
      if (current !== mine) return;
      var f = document.createElement('iframe');
      f.setAttribute('sandbox', 'allow-scripts');
      f.setAttribute('referrerpolicy', 'no-referrer');
      f.setAttribute('allow', "camera 'none'; microphone 'none'; geolocation 'none'; clipboard-read 'none'; clipboard-write 'none'; payment 'none'; usb 'none'");
      f.title = entry.title;
      f.className = 'frame is-loading';
      mine.frame = f;
      mine.html = text;
      mine.entry = entry;
      f.src = 'frame.html';
      $('frame-slot').appendChild(f);
    }).catch(function (e) {
      if (current !== mine) return;
      if (e instanceof GitHubError && e.status === 401) { signOut(e.message); return; }
      showReaderError(e instanceof GitHubError ? e.message : "This edition couldn't be opened.");
    });
  }

  function onFrameMessage(ev) {
    if (!current || !current.frame || ev.source !== current.frame.contentWindow) return;
    var m;
    try { m = typeof ev.data === 'string' && ev.data.length < 20000 ? JSON.parse(ev.data) : null; } catch (e) { m = null; }
    if (!m || typeof m.t !== 'string') return;
    switch (m.t) {
      case 'shell':
        if (current.sent) return;
        current.sent = true;
        tell({ cmd: 'theme', vars: themeVars() });
        tell({ cmd: 'fontSize', px: prefs.fs });
        tell({
          cmd: 'load', id: current.id, html: current.html, nav: neighbours(current.id), anchor: readPlace(current.id),
          // Multiple-choice quizzes work in the page (answers are not saved on the web); written ones stay as text.
          extras: current.entry.quiz && current.entry.quiz.type === 'mcq' ? { id: current.id, papers: [], quiz: { id: current.entry.quiz.id, answers: {} } } : null
        });
        break;
      case 'ready':
        if (m.id !== current.id) return;
        current.frame.classList.remove('is-loading');
        break;
      case 'anchor':
        if (m.id === current.id && Number.isInteger(m.block) && m.block >= 0 && typeof m.offset === 'number' && isFinite(m.offset)) {
          savePlace(current.id, m.block, m.offset);
        }
        break;
      case 'link':
        if (typeof m.url === 'string' && /^https?:\/\/[^\s]+$/i.test(m.url)) {
          var w = window.open(m.url, '_blank', 'noopener,noreferrer');
          if (w) w.opener = null;
        }
        break;
      case 'nav':
        if (typeof m.id === 'string' && ID_RE.test(m.id)) location.hash = m.id;
        break;
      case 'error':
        showReaderError("This edition couldn't be shown.");
        break;
    }
  }

  function showReaderError(t) {
    $('reader-error').textContent = t;
    $('reader-error').hidden = false;
  }

  function closeFrame() {
    if (current && current.frame) current.frame.remove();
    current = null;
  }

  function close() {
    closeFrame();
    document.body.classList.remove('reading');
    $('placeholder').hidden = false;
    $('reader-error').hidden = true;
    document.title = 'Digest Desk';
    markCurrent();
  }

  function markCurrent() {
    var cards = $('list').querySelectorAll('a.card');
    for (var i = 0; i < cards.length; i++) {
      if (current && cards[i].dataset.id === current.id) cards[i].setAttribute('aria-current', 'page');
      else cards[i].removeAttribute('aria-current');
    }
  }

  function route() {
    if (!auth || !loadedAt) return;
    var id = decodeURIComponent(location.hash.slice(1));
    if (id && ID_RE.test(id)) open(id);
    else close();
  }

  // ---- Connect and sign out --------------------------------------------------------------------------------
  function showConnect(message) {
    $('desk').hidden = true;
    $('connect').hidden = false;
    var err = $('connect-error');
    err.textContent = message || '';
    err.hidden = !message;
  }

  function showDesk() {
    $('connect').hidden = true;
    $('desk').hidden = false;
    $('repo-name').textContent = auth.repo;
    $('digest-title').textContent = 'ML Paper Digest';
  }

  function connect(ev) {
    ev.preventDefault();
    var repo = $('repo').value.trim().replace(/^https:\/\/github\.com\//i, '').replace(/\.git$/, '').replace(/\/+$/, '');
    var key = $('key').value.trim();
    var where = $('remember').checked ? 'local' : 'session';
    if (!REPO_RE.test(repo)) { showConnect('Enter the repository as owner/name, for example your-name/digest-data.'); return; }
    if (CLASSIC_RE.test(key)) { showConnect('This is a classic key, which can reach every repository you can. Make a fine-grained key limited to your digest repository instead (see below).'); return; }
    if (!KEY_RE.test(key)) { showConnect('That doesn\'t look like a fine-grained GitHub key. It starts with github_pat_.'); return; }

    var a = { repo: repo, key: key, where: where };
    var go = $('connect-go');
    go.disabled = true;
    go.textContent = 'Checking…';
    gh(repoPath(repo), false, a).then(function (info) {
      $('key').value = '';
      auth = a;
      saveAuth(a);
      showDesk();
      if (info && info.private === false) setStatus('This repository is public, so anyone can read your editions. You can make it private in its settings on GitHub.');
      return loadCatalog();
    }).catch(function (e) {
      showConnect(e instanceof GitHubError ? e.message : 'Something went wrong. Try again.');
    }).then(function () {
      go.disabled = false;
      go.textContent = 'Open my digest';
    });
  }

  function signOut(message) {
    forgetAuth();
    forgetPlaces();
    auth = null;
    editions = [];
    pages.clear();
    loadedAt = 0;
    listToken++;
    close();
    $('list').replaceChildren();
    if (location.hash) history.replaceState(null, '', location.pathname + location.search);
    showConnect(typeof message === 'string' ? message : '');
  }

  // ---- Wiring ----------------------------------------------------------------------------------------------
  window.addEventListener('message', onFrameMessage);
  window.addEventListener('hashchange', route);

  $('connect-form').addEventListener('submit', connect);
  $('signout').addEventListener('click', function () { signOut(); });
  $('refresh').addEventListener('click', function () { pages.clear(); loadCatalog(); });
  $('back').addEventListener('click', function () {
    if (location.hash) history.replaceState(null, '', location.pathname + location.search);
    close();
  });

  $('search').addEventListener('input', function () {
    filter.q = $('search').value.trim().toLowerCase();
    renderList();
  });
  Array.prototype.forEach.call(document.querySelectorAll('.chip'), function (c) {
    c.addEventListener('click', function () {
      filter.kind = c.dataset.kind;
      Array.prototype.forEach.call(document.querySelectorAll('.chip'), function (o) { o.setAttribute('aria-pressed', String(o === c)); });
      renderList();
    });
  });

  $('theme').value = prefs.theme;
  $('theme').addEventListener('change', function () {
    prefs.theme = PALETTES[$('theme').value] ? $('theme').value : 'system';
    put('local', 'desk.theme', prefs.theme);
    applyTheme();
  });
  if (window.matchMedia) {
    window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', function () { if (prefs.theme === 'system') applyTheme(); });
  }

  function setSize(px) {
    prefs.fs = Math.max(14, Math.min(26, px));
    put('local', 'desk.fs', String(prefs.fs));
    $('smaller').disabled = prefs.fs <= 14;
    $('larger').disabled = prefs.fs >= 26;
    tell({ cmd: 'fontSize', px: prefs.fs });
  }
  $('smaller').addEventListener('click', function () { setSize(prefs.fs - 1); });
  $('larger').addEventListener('click', function () { setSize(prefs.fs + 1); });

  // Coming back to the tab after a while: look for new editions.
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible' && auth && loadedAt && Date.now() - loadedAt > 15 * 60 * 1000) loadCatalog();
  });

  // ---- Start -----------------------------------------------------------------------------------------------
  applyTheme();
  setSize(prefs.fs);
  auth = readAuth();
  if (auth) {
    showDesk();
    loadCatalog();
  } else {
    showConnect('');
  }
})();
