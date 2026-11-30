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
 *
 * Layout follows the app's inner screen: a library sidebar (newest first, grouped by month, the two newest
 * months open) beside the reader. The sidebar can be shown or hidden (button, Ctrl+\), resized by dragging its
 * edge, and moved to either side. Below 840 px it slides over the reader instead, as in the app.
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
  var READ_AT = 0.93;                 // as in the app: an edition counts as read at 93%
  var SIDE_MIN = 260, SIDE_DEFAULT = 360, READER_MIN = 380;
  var NARROW = window.matchMedia('(max-width: 839px)');

  // The app's palettes (core/designsystem Palette.kt), as the reader page's CSS variables (ReaderTheme.kt).
  var PALETTES = {
    light: { bg: '#f5f6f8', surface: '#ffffff', chrome: '#eceef2', ink: '#1b1e25', muted: '#5a616e', faint: '#858c98', rule: '#d8dce3', accent: '#1e5a96', 'accent-ink': '#ffffff', 'accent-soft': '#e2ebf5', you: '#2c7550', angle: '#9c6215', eqrule: '#8b93b8', ok: '#2c7550', okbg: '#e6f2ea', bad: '#b0412e', badbg: '#f8e8e4', warn: '#9a5f12', warnbg: '#f6eedf', s1: '#2a78d6', s2: '#eb6834', s3: '#189d6d', grid: '#e3e6ec', scheme: 'light' },
    dark: { bg: '#121419', surface: '#1a1d24', chrome: '#16191f', ink: '#e7e9ee', muted: '#9ba2ae', faint: '#737a86', rule: '#2d323b', accent: '#86b6ea', 'accent-ink': '#0d1826', 'accent-soft': '#1d2b3b', you: '#6fc593', angle: '#e2aa5c', eqrule: '#6a7299', ok: '#6fc593', okbg: '#17291f', bad: '#e8826f', badbg: '#311b17', warn: '#e2aa5c', warnbg: '#2c2316', s1: '#3987e5', s2: '#d95926', s3: '#199e70', grid: '#2a2f38', scheme: 'dark' },
    sepia: { bg: '#f3ebdd', surface: '#faf4e8', chrome: '#eae0cc', ink: '#2e2618', muted: '#6b5e4a', faint: '#8a7c64', rule: '#dccfb8', accent: '#1e5a96', 'accent-ink': '#ffffff', 'accent-soft': '#e9dfcb', you: '#2c7550', angle: '#9c6215', eqrule: '#8b93b8', ok: '#2c7550', okbg: '#e6f2ea', bad: '#b0412e', badbg: '#f8e8e4', warn: '#9a5f12', warnbg: '#f6eedf', s1: '#2a78d6', s2: '#df6231', s3: '#189d6d', grid: '#dccfb8', scheme: 'light' }
  };
  var MEASURES = ['34rem', '40rem', '48rem'];

  var $ = function (id) { return document.getElementById(id); };
  var root = document.documentElement;

  // ---- Storage: every access can throw (private windows, blocked site data) --------------------------------
  function store(kind) { try { return kind === 'local' ? window.localStorage : window.sessionStorage; } catch (e) { return null; } }
  function get(kind, k) { try { var s = store(kind); return s ? s.getItem(k) : null; } catch (e) { return null; } }
  function put(kind, k, v) { try { var s = store(kind); if (s) s.setItem(k, v); } catch (e) { /* not kept */ } }
  function drop(kind, k) { try { var s = store(kind); if (s) s.removeItem(k); } catch (e) { /* nothing */ } }

  // Settings that are not secret: look and layout.
  var prefs = {
    theme: get('local', 'desk.theme') || 'system',
    fs: Number(get('local', 'desk.fs')) || 18,
    measure: get('local', 'desk.measure') || '40rem',
    sideOpen: get('local', 'desk.side') !== 'closed',
    sideW: Number(get('local', 'desk.sideW')) || SIDE_DEFAULT,
    dock: get('local', 'desk.dock') === 'right' ? 'right' : 'left'
  };
  if (!PALETTES[prefs.theme] && prefs.theme !== 'system') prefs.theme = 'system';
  if (!(prefs.fs >= 14 && prefs.fs <= 26)) prefs.fs = 18;
  if (MEASURES.indexOf(prefs.measure) === -1) prefs.measure = '40rem';

  // ---- State -----------------------------------------------------------------------------------------------
  var auth = null;          // {repo, key, where: 'session' | 'local'}
  var editions = [];        // catalog entries, newest first
  var pages = new Map();    // id -> edition.html text, this tab only
  var filter = { kind: 'all', q: '' };
  var current = null;       // {id, frame, entry, html, sent, outline, block}
  var loadedAt = 0;
  var loading = false;
  var listToken = 0;
  var monthToggles = {};    // month key -> true when the reader flipped it from its default
  var drawerOpen = false;   // narrow screens: the library sliding over the reader
  var progress = {};        // id -> {p, r}: how far, and whether ever read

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
  function saveAuth(a) { forgetAuth(); put(a.where, AUTH_KEY, JSON.stringify({ repo: a.repo, key: a.key })); }
  function forgetAuth() { drop('session', AUTH_KEY); drop('local', AUTH_KEY); }

  // Reading places and progress are kept where the key is kept, so "not remembered" leaves nothing behind.
  function placeKey(id) { return 'desk.place.' + auth.repo + '.' + id; }
  function readPlace(id) {
    try {
      var p = JSON.parse(get(auth.where, placeKey(id)));
      if (p && Number.isInteger(p.block) && p.block >= 0 && typeof p.offset === 'number' && isFinite(p.offset)) return { block: p.block, offset: p.offset };
    } catch (e) { /* none */ }
    return null;
  }
  function savePlace(id, block, offset) { put(auth.where, placeKey(id), JSON.stringify({ block: block, offset: offset })); }

  function progressKey() { return 'desk.progress.' + auth.repo; }
  function loadProgress() {
    progress = {};
    try {
      var p = JSON.parse(get(auth.where, progressKey()));
      if (p && typeof p === 'object') {
        Object.keys(p).forEach(function (id) {
          var v = p[id];
          if (ID_RE.test(id) && v && typeof v.p === 'number') progress[id] = { p: Math.min(1, Math.max(0, v.p)), r: !!v.r };
        });
      }
    } catch (e) { /* none */ }
  }
  var progressTimer = 0;
  function saveProgressSoon() {
    if (progressTimer) return;
    progressTimer = setTimeout(function () { progressTimer = 0; if (auth) put(auth.where, progressKey(), JSON.stringify(progress)); }, 800);
  }

  function forgetReading() {
    ['session', 'local'].forEach(function (kind) {
      try {
        var s = store(kind);
        if (!s) return;
        for (var i = s.length - 1; i >= 0; i--) {
          var k = s.key(i);
          if (k && (k.indexOf('desk.place.') === 0 || k.indexOf('desk.progress.') === 0)) s.removeItem(k);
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
  function contentPath(rel) { return repoPath(auth.repo) + '/contents/' + rel.split('/').map(encodeURIComponent).join('/'); }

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
      return { title: str(p && p.title, 300), authors: str(p && p.authors, 300), field: str(p && p.field, 120).trim() };
    }) : [];
    var subjects = [];
    papers.forEach(function (p) { if (p.field && subjects.indexOf(p.field) === -1) subjects.push(p.field); });
    var quiz = j.quiz && typeof j.quiz === 'object' && typeof j.quiz.id === 'string' ? { id: str(j.quiz.id, 60), type: str(j.quiz.type, 10) } : null;
    var mins = (str(j.rt, 120).match(/\d+/g) || []).map(Number);
    return {
      id: id,
      kind: str(j.kind, 30),
      n: Number.isInteger(j.n) ? j.n : null,
      date: /^\d{4}-\d{2}-\d{2}$/.test(j.date) ? j.date : '',
      title: str(j.title, 300) || id,
      dek: str(j.dek, 600),
      minutes: mins.length ? (mins[1] && mins[1] !== mins[0] ? mins[0] + '–' + mins[1] + ' min' : mins[0] + ' min') : '',
      papers: papers,
      subjects: subjects,
      also: Array.isArray(j.also) ? j.also.slice(0, 20).map(function (a) { return str(a, 200); }) : [],
      quiz: quiz,
      createdAt: str(j.createdAt, 40)
    };
  }

  function loadCatalog() {
    var token = ++listToken;
    loading = true;
    if (!editions.length) renderList();
    setStatus(editions.length ? 'Checking for new editions…' : 'Loading editions…');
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
      // Newest first, as in the app: by date, then by when it was written, then Issue before Spotlight number.
      editions.sort(function (a, b) {
        return (b.date || '').localeCompare(a.date || '') || (b.createdAt || '').localeCompare(a.createdAt || '') ||
          ((b.n || 0) - (a.n || 0)) || b.id.localeCompare(a.id);
      });
      loadedAt = Date.now();
      loading = false;
      renderList();
      route();
    });

    return Promise.all([titleDone, listDone]).catch(function (e) {
      if (token !== listToken) return;
      loading = false;
      if (e instanceof GitHubError && e.status === 401) { signOut(e.message); return; }
      renderList();
      setStatus(e instanceof GitHubError ? e.message : 'Something went wrong while loading editions.', true);
    }).then(function () { if (token === listToken) $('refresh').disabled = false; });
  }

  // ---- Words and dates -------------------------------------------------------------------------------------
  var DAYS = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT'];
  var MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

  function label(e) {
    var kind = e.kind === 'issue' ? 'Issue' : e.kind === 'spotlight' ? 'Spotlight' : (e.kind ? e.kind.charAt(0).toUpperCase() + e.kind.slice(1) : 'Edition');
    return e.n != null ? kind + ' ' + e.n : kind;
  }
  function parts(d) { var p = d.split('-').map(Number); return new Date(Date.UTC(p[0], p[1] - 1, p[2])); }
  function dayLabel(d) {   // THU 29 OCT, as on the app's cards
    if (!d) return '';
    var x = parts(d);
    return DAYS[x.getUTCDay()] + ' ' + x.getUTCDate() + ' ' + MONTHS[x.getUTCMonth()].slice(0, 3).toUpperCase();
  }
  function monthTitle(key) {
    if (!key) return 'Undated';
    var p = key.split('-').map(Number);
    return MONTHS[p[1] - 1] + ' ' + p[0];
  }
  function clock(t) { var d = new Date(t); return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0'); }

  function isRead(id) { return !!(progress[id] && progress[id].r); }

  // ---- Library ---------------------------------------------------------------------------------------------
  function matches(e) {
    if (filter.kind === 'unread' && isRead(e.id)) return false;
    if ((filter.kind === 'issue' || filter.kind === 'spotlight') && e.kind !== filter.kind) return false;
    if (!filter.q) return true;
    var hay = [e.title, e.dek, label(e), e.subjects.join(' '), e.also.join(' ')]
      .concat(e.papers.map(function (p) { return p.title + ' ' + p.authors; })).join(' ').toLowerCase();
    return filter.q.split(/\s+/).every(function (w) { return hay.indexOf(w) !== -1; });
  }

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text != null) n.textContent = text;
    return n;
  }
  function svgIcon(path) {
    var s = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('aria-hidden', 'true');
    var p = document.createElementNS('http://www.w3.org/2000/svg', 'path');
    p.setAttribute('d', path);
    s.appendChild(p);
    return s;
  }

  function renderList() {
    var list = $('list');
    list.replaceChildren();
    if (loading && !editions.length) {
      for (var i = 0; i < 4; i++) {
        var sk = el('div', 'card skeleton');
        sk.setAttribute('aria-hidden', 'true');
        ['w35', 'w90', 'w60', 'w80'].forEach(function (w) { sk.appendChild(el('span', 'bone ' + w)); });
        list.appendChild(sk);
      }
      return;
    }
    var shown = editions.filter(matches);
    var narrowed = !!filter.q || filter.kind !== 'all';

    // Group by month, newest first. The two newest months are open; older ones fold into one line each,
    // so the list stays short however many editions there are. A search or a filter shows every match.
    var months = [];
    shown.forEach(function (e) {
      var key = e.date.slice(0, 7);
      var m = months.length && months[months.length - 1].key === key ? months[months.length - 1] : null;
      if (!m) { m = { key: key, items: [] }; months.push(m); }
      m.items.push(e);
    });
    var monthIndex = {};
    editions.forEach(function (e) { var k = e.date.slice(0, 7); if (!(k in monthIndex)) monthIndex[k] = Object.keys(monthIndex).length; });

    months.forEach(function (m) {
      var holdsCurrent = current && m.items.some(function (e) { return e.id === current.id; });
      var byDefault = monthIndex[m.key] < 2;
      var open = narrowed || holdsCurrent || (monthToggles[m.key] ? !byDefault : byDefault);
      var group = el('section', 'month');
      var head = el(narrowed ? 'div' : 'button', 'month-head');
      if (!narrowed) {
        head.type = 'button';
        head.setAttribute('aria-expanded', String(open));
        head.addEventListener('click', function () { monthToggles[m.key] = !monthToggles[m.key]; renderList(); });
      }
      head.appendChild(el('span', 'month-title', monthTitle(m.key)));
      head.appendChild(el('span', 'month-count', m.items.length === 1 ? '1 edition' : m.items.length + ' editions'));
      if (!narrowed) { var chev = svgIcon('m7 10 5 5 5-5'); chev.setAttribute('class', 'chev'); head.appendChild(chev); }
      group.appendChild(head);
      if (open) {
        var ul = el('ul', 'cards');
        m.items.forEach(function (e) { ul.appendChild(card(e)); });
        group.appendChild(ul);
      }
      list.appendChild(group);
    });

    if (!editions.length) setStatus('No editions yet. They appear here as soon as your digest writes one.');
    else if (!shown.length) setStatus(filter.q ? 'Nothing matches “' + filter.q + '”.' : filter.kind === 'unread' ? "Nothing unread. You're all caught up." : 'None yet.');
    else {
      var unread = editions.filter(function (e) { return !isRead(e.id); }).length;
      setStatus((editions.length === 1 ? '1 edition' : editions.length + ' editions') + (unread ? ' · ' + unread + ' unread' : '') + (loadedAt ? ' · checked ' + clock(loadedAt) : ''));
    }
  }

  function card(e) {
    var li = el('li');
    var a = el('a', 'card');
    a.href = '#' + e.id;
    a.dataset.id = e.id;
    if (current && current.id === e.id) a.setAttribute('aria-current', 'page');

    var kicker = el('span', 'kicker');
    kicker.appendChild(el('span', 'kind kind-' + (e.kind === 'spotlight' ? 'spotlight' : 'issue'), label(e).toUpperCase()));
    if (e.date) kicker.appendChild(el('span', 'day', dayLabel(e.date)));
    a.appendChild(kicker);
    a.appendChild(el('span', 'title', e.title));
    if (e.dek) a.appendChild(el('span', 'dek', e.dek));
    if (e.subjects.length) {
      var tags = el('span', 'tags');
      e.subjects.slice(0, 4).forEach(function (s) { tags.appendChild(el('span', 'tag', s)); });
      a.appendChild(tags);
    }
    var foot = el('span', 'foot');
    foot.appendChild(el('span', 'time', e.minutes));
    if (e.quiz) foot.appendChild(el('span', 'quiz', e.quiz.type === 'mcq' ? 'Quiz' : 'Written quiz'));
    foot.appendChild(readBadge(e.id));
    a.appendChild(foot);
    li.appendChild(a);
    return li;
  }

  // Read state with a symbol and a word, never colour alone (as in the app).
  function readBadge(id) {
    var p = progress[id];
    if (p && p.r) {
      var done = el('span', 'badge read');
      done.appendChild(svgIcon('m5 12.5 4.5 4.5L19 7.5'));
      done.appendChild(el('span', null, 'Read'));
      return done;
    }
    if (p && p.p >= 0.02) {
      var part = el('span', 'badge part');
      var ring = el('i', 'ring');
      ring.style.setProperty('--p', String(Math.round(p.p * 100)));
      part.appendChild(ring);
      part.appendChild(el('span', null, Math.round(p.p * 100) + '%'));
      return part;
    }
    return el('span', 'badge unread', 'Unread');
  }

  function setStatus(t, problem) {
    $('status').textContent = t;
    $('status').classList.toggle('problem', !!problem);
  }

  // ---- Contents (the open edition's outline) ---------------------------------------------------------------
  var KIND_LABEL = { overview: 'Overview', deep: 'Deep dive', quick: 'Quick takes', quiz: 'Quiz', other: '' };

  function renderOutline() {
    var ol = $('outline');
    ol.replaceChildren();
    var items = current && current.outline;
    $('tab-contents').disabled = !items;
    $('outline-btn').disabled = !items;
    if (!items) { if (sideTab === 'contents') showTab('library'); return; }
    $('contents-title').textContent = current.entry ? label(current.entry) + ' · ' + dayLabel(current.entry.date) : '';
    items.forEach(function (it, i) {
      var li = el('li');
      var b = el('button', 'toc toc-' + it.kind);
      b.type = 'button';
      b.dataset.i = String(i);
      if (KIND_LABEL[it.kind]) b.appendChild(el('span', 'toc-kind', KIND_LABEL[it.kind]));
      b.appendChild(el('span', 'toc-title', it.title));
      b.addEventListener('click', function () {
        tell({ cmd: 'jump', block: it.block });
        if (NARROW.matches) setDrawer(false);
      });
      li.appendChild(b);
      ol.appendChild(li);
    });
    markSection();
  }

  function markSection() {
    if (!current || !current.outline) return;
    var at = 0;
    current.outline.forEach(function (it, i) { if (current.block != null && it.block <= current.block) at = i; });
    var bs = $('outline').querySelectorAll('.toc');
    for (var i = 0; i < bs.length; i++) {
      if (i === at) bs[i].setAttribute('aria-current', 'location');
      else bs[i].removeAttribute('aria-current');
    }
  }

  // ---- Sidebar: tabs, show/hide, width, side ---------------------------------------------------------------
  var sideTab = 'library';
  function showTab(name) {
    sideTab = name;
    $('tab-library').setAttribute('aria-selected', String(name === 'library'));
    $('tab-contents').setAttribute('aria-selected', String(name === 'contents'));
    $('library').hidden = name !== 'library';
    $('contents').hidden = name !== 'contents';
  }

  function sideVisible() { return NARROW.matches ? (!current || drawerOpen) : prefs.sideOpen; }

  function layout() {
    var panes = $('panes');
    var narrow = NARROW.matches;
    var home = narrow && !current;
    document.body.classList.toggle('home', home);
    panes.classList.toggle('dock-right', prefs.dock === 'right');
    panes.classList.toggle('side-closed', !narrow && !prefs.sideOpen);
    panes.classList.toggle('drawer-open', narrow && !!current && drawerOpen);
    $('scrim').hidden = !(narrow && current && drawerOpen);
    var visible = sideVisible();
    $('side').inert = !visible;
    var t = $('side-toggle');
    t.setAttribute('aria-expanded', String(visible));
    t.hidden = home;
    $('side-toggle-label').textContent = visible ? 'Hide the library' : 'Show the library';
    var dockText = prefs.dock === 'right' ? 'Move the library to the left' : 'Move the library to the right';
    $('dock-label').textContent = dockText;
    $('dock-menu').textContent = dockText;
    applyWidth();
  }

  function maxWidth() { return Math.max(SIDE_MIN, Math.min(640, window.innerWidth - READER_MIN)); }
  function applyWidth() {
    var w = Math.round(Math.max(SIDE_MIN, Math.min(maxWidth(), prefs.sideW)));
    root.style.setProperty('--side-w', w + 'px');
    var g = $('grip');
    g.setAttribute('aria-valuemin', String(SIDE_MIN));
    g.setAttribute('aria-valuemax', String(maxWidth()));
    g.setAttribute('aria-valuenow', String(w));
  }

  function toggleSide() {
    if (NARROW.matches) { if (current) setDrawer(!drawerOpen); return; }
    prefs.sideOpen = !prefs.sideOpen;
    put('local', 'desk.side', prefs.sideOpen ? 'open' : 'closed');
    layout();
  }
  function openSide(tab) {
    if (tab) showTab(tab);
    if (NARROW.matches) setDrawer(true);
    else if (!prefs.sideOpen) toggleSide();
  }
  function setDrawer(open) { drawerOpen = open; layout(); }

  function setDock(side) {
    prefs.dock = side;
    put('local', 'desk.dock', side);
    layout();
  }

  function setWidth(w, save) {
    prefs.sideW = Math.max(SIDE_MIN, Math.min(maxWidth(), w));
    applyWidth();
    if (save) put('local', 'desk.sideW', String(Math.round(prefs.sideW)));
  }

  // Dragging the edge: the reader's frame would swallow the pointer, so it ignores the pointer while dragging.
  // Dragging the library almost shut closes it.
  (function grip() {
    var g = $('grip'), drag = null;
    g.addEventListener('pointerdown', function (e) {
      if (e.button !== 0) return;
      e.preventDefault();
      g.setPointerCapture(e.pointerId);
      var r = $('side').getBoundingClientRect();
      drag = { edge: prefs.dock === 'right' ? r.right : r.left };
      document.body.classList.add('dragging');
    });
    g.addEventListener('pointermove', function (e) {
      if (!drag) return;
      var w = prefs.dock === 'right' ? drag.edge - e.clientX : e.clientX - drag.edge;
      drag.w = w;
      document.body.classList.toggle('drag-closing', w < SIDE_MIN - 80);
      setWidth(w, false);
    });
    function end() {
      if (!drag) return;
      document.body.classList.remove('dragging', 'drag-closing');
      if (drag.w != null && drag.w < SIDE_MIN - 80) { toggleSide(); }
      else put('local', 'desk.sideW', String(Math.round(prefs.sideW)));
      drag = null;
    }
    g.addEventListener('pointerup', end);
    g.addEventListener('pointercancel', end);
    g.addEventListener('dblclick', function () { setWidth(SIDE_DEFAULT, true); });
    g.addEventListener('keydown', function (e) {
      var step = e.shiftKey ? 64 : 16, dir = prefs.dock === 'right' ? -1 : 1;
      if (e.key === 'ArrowRight') { setWidth(prefs.sideW + step * dir, true); e.preventDefault(); }
      else if (e.key === 'ArrowLeft') { setWidth(prefs.sideW - step * dir, true); e.preventDefault(); }
      else if (e.key === 'Home') { setWidth(SIDE_MIN, true); e.preventDefault(); }
      else if (e.key === 'End') { setWidth(maxWidth(), true); e.preventDefault(); }
      else if (e.key === 'Enter') { toggleSide(); e.preventDefault(); }
    });
  })();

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
    if (prefs.theme === 'system') root.removeAttribute('data-theme');
    else root.setAttribute('data-theme', prefs.theme);
    var sw = document.querySelectorAll('[data-theme-choice]');
    for (var i = 0; i < sw.length; i++) sw[i].setAttribute('aria-pressed', String(sw[i].dataset.themeChoice === prefs.theme));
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
    if (current && current.id === id) { layout(); return; }
    closeFrame();
    current = { id: id, frame: null, entry: entry, outline: null, block: null };
    drawerOpen = false;
    $('placeholder').hidden = true;
    $('reader-error').hidden = true;
    $('now-reading').textContent = label(entry) + ' · ' + entry.title;
    setProgress(progress[id] ? progress[id].p : 0);
    document.title = entry.title + ' · Digest Desk';
    renderList();
    renderOutline();
    layout();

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
    try { m = typeof ev.data === 'string' && ev.data.length < 60000 ? JSON.parse(ev.data) : null; } catch (e) { m = null; }
    if (!m || typeof m.t !== 'string') return;
    switch (m.t) {
      case 'shell':
        if (current.sent) return;
        current.sent = true;
        tell({ cmd: 'theme', vars: themeVars() });
        tell({ cmd: 'fontSize', px: prefs.fs });
        tell({ cmd: 'measure', css: prefs.measure });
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
      case 'outline':
        if (m.id !== current.id || !Array.isArray(m.items)) return;
        current.outline = m.items.slice(0, 80).filter(function (it) {
          return it && typeof it.title === 'string' && Number.isInteger(it.block) && it.block >= 0;
        }).map(function (it) {
          return { title: it.title.slice(0, 200), block: it.block, kind: KIND_LABEL.hasOwnProperty(it.kind) ? it.kind : 'other' };
        });
        renderOutline();
        break;
      case 'anchor':
        if (m.id !== current.id || !Number.isInteger(m.block) || m.block < 0 || typeof m.offset !== 'number' || !isFinite(m.offset)) return;
        savePlace(current.id, m.block, m.offset);
        current.block = m.block;
        markSection();
        if (typeof m.progress === 'number' && isFinite(m.progress)) noteProgress(current.id, Math.min(1, Math.max(0, m.progress)));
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
      case 'key':
        if (m.key === 'sidebar') toggleSide();
        break;
      case 'error':
        showReaderError("This edition couldn't be shown.");
        break;
    }
  }

  function noteProgress(id, p) {
    var was = progress[id] || { p: 0, r: false };
    var nowRead = was.r || p >= READ_AT;
    progress[id] = { p: p, r: nowRead };
    setProgress(p);
    saveProgressSoon();
    if (nowRead !== was.r || Math.round(was.p * 20) !== Math.round(p * 20)) {
      // Update this edition's badge (and the counts) without rebuilding the list on every scroll.
      var a = $('list').querySelector('a.card[data-id="' + id + '"] .badge');
      if (a) a.replaceWith(readBadge(id));
      if (nowRead !== was.r) renderList();
    }
  }

  function setProgress(p) { $('progress-fill').style.setProperty('--p', String(p)); }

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
    $('placeholder').hidden = false;
    $('reader-error').hidden = true;
    $('now-reading').textContent = '';
    setProgress(0);
    document.title = 'Digest Desk';
    renderOutline();
    renderList();
    layout();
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
    loadProgress();
    layout();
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
      return loadCatalog().then(function () {
        if (info && info.private === false) setStatus('This repository is public, so anyone can read your editions. You can make it private in its settings on GitHub.', true);
      });
    }).catch(function (e) {
      showConnect(e instanceof GitHubError ? e.message : 'Something went wrong. Try again.');
    }).then(function () {
      go.disabled = false;
      go.textContent = 'Open my digest';
    });
  }

  function signOut(message) {
    forgetAuth();
    forgetReading();
    hidePops();
    auth = null;
    editions = [];
    progress = {};
    pages.clear();
    loadedAt = 0;
    listToken++;
    closeFrame();
    $('list').replaceChildren();
    if (location.hash) history.replaceState(null, '', location.pathname + location.search);
    showConnect(typeof message === 'string' ? message : '');
  }

  function hidePops() {
    ['text-pop', 'more-pop'].forEach(function (id) { try { $(id).hidePopover(); } catch (e) { /* closed or unsupported */ } });
  }

  // ---- Wiring ----------------------------------------------------------------------------------------------
  window.addEventListener('message', onFrameMessage);
  window.addEventListener('hashchange', route);
  window.addEventListener('resize', applyWidth);
  NARROW.addEventListener('change', function () { drawerOpen = false; layout(); });

  $('connect-form').addEventListener('submit', connect);
  $('signout').addEventListener('click', function () { signOut(); });
  $('refresh').addEventListener('click', function () { hidePops(); pages.clear(); loadCatalog(); });

  $('side-toggle').addEventListener('click', toggleSide);
  $('scrim').addEventListener('click', function () { setDrawer(false); });
  $('dock').addEventListener('click', function () { setDock(prefs.dock === 'right' ? 'left' : 'right'); });
  $('dock-menu').addEventListener('click', function () { hidePops(); setDock(prefs.dock === 'right' ? 'left' : 'right'); });
  $('outline-btn').addEventListener('click', function () {
    if (sideVisible() && sideTab === 'contents' && !NARROW.matches) { showTab('library'); return; }
    openSide('contents');
  });
  $('tab-library').addEventListener('click', function () { showTab('library'); });
  $('tab-contents').addEventListener('click', function () { showTab('contents'); });
  $('tab-library').parentElement.addEventListener('keydown', function (e) {
    if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
    var next = sideTab === 'library' && !$('tab-contents').disabled ? 'contents' : 'library';
    showTab(next);
    $('tab-' + next).focus();
  });

  // Picking an edition on a narrow screen closes the sliding library.
  $('list').addEventListener('click', function (e) {
    var a = e.target.closest('a.card');
    if (a && NARROW.matches) { drawerOpen = false; layout(); }
  });

  $('search').addEventListener('input', function () {
    filter.q = $('search').value.trim().toLowerCase();
    renderList();
  });
  Array.prototype.forEach.call(document.querySelectorAll('.chip'), function (c) {
    c.addEventListener('click', function () {
      filter.kind = c.dataset.filter;
      Array.prototype.forEach.call(document.querySelectorAll('.chip'), function (o) { o.setAttribute('aria-pressed', String(o === c)); });
      renderList();
    });
  });

  Array.prototype.forEach.call(document.querySelectorAll('[data-theme-choice]'), function (b) {
    b.addEventListener('click', function () {
      prefs.theme = PALETTES[b.dataset.themeChoice] ? b.dataset.themeChoice : 'system';
      put('local', 'desk.theme', prefs.theme);
      applyTheme();
    });
  });
  if (window.matchMedia) {
    window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', function () { if (prefs.theme === 'system') applyTheme(); });
  }

  function setSize(px) {
    prefs.fs = Math.max(14, Math.min(26, px));
    put('local', 'desk.fs', String(prefs.fs));
    $('smaller').disabled = prefs.fs <= 14;
    $('larger').disabled = prefs.fs >= 26;
    $('size-out').textContent = String(prefs.fs);
    tell({ cmd: 'fontSize', px: prefs.fs });
  }
  $('smaller').addEventListener('click', function () { setSize(prefs.fs - 1); });
  $('larger').addEventListener('click', function () { setSize(prefs.fs + 1); });

  function setMeasure(css) {
    prefs.measure = MEASURES.indexOf(css) === -1 ? '40rem' : css;
    put('local', 'desk.measure', prefs.measure);
    Array.prototype.forEach.call(document.querySelectorAll('[data-measure]'), function (b) { b.setAttribute('aria-pressed', String(b.dataset.measure === prefs.measure)); });
    tell({ cmd: 'measure', css: prefs.measure });
  }
  Array.prototype.forEach.call(document.querySelectorAll('[data-measure]'), function (b) {
    b.addEventListener('click', function () { setMeasure(b.dataset.measure); });
  });

  document.addEventListener('keydown', function (e) {
    if (!auth) return;
    if ((e.ctrlKey || e.metaKey) && e.key === '\\') { e.preventDefault(); toggleSide(); return; }
    var typing = e.target && (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA');
    if (e.key === '/' && !typing && !e.ctrlKey && !e.metaKey) { e.preventDefault(); openSide('library'); $('search').focus(); }
    if (e.key === 'Escape' && NARROW.matches && drawerOpen) setDrawer(false);
  });

  // Coming back to the tab after a while: look for new editions.
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible' && auth && loadedAt && Date.now() - loadedAt > 15 * 60 * 1000) loadCatalog();
  });

  // ---- Start -----------------------------------------------------------------------------------------------
  applyTheme();
  setSize(prefs.fs);
  setMeasure(prefs.measure);
  auth = readAuth();
  if (auth) {
    showDesk();
    loadCatalog();
  } else {
    showConnect('');
  }
})();
