/* ML Digest Desk — Ofir's reader for the ML Paper Digest.
   Data lives in this artifact's database (editions catalog, saved papers,
   quiz answers, schedule controls, requests); edition pages are files under
   editions/. The digest task writes new editions here and reads the controls. */
(function () {
  'use strict';

  var TZ = 'Asia/Jerusalem';
  var TASK_ID = 'trig_01MjcnVg1CFauQPJDLamP7Hr';
  var MCP = 'Claude Code Remote';
  var MJ_SRC = 'https://cdnjs.cloudflare.com/ajax/libs/mathjax/3.2.2/es5/tex-svg.js';

  /* ---------------- utilities ---------------- */
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); }
  var ls = {
    get: function (k, d) { try { var v = localStorage.getItem('desk.' + k); return v == null ? d : JSON.parse(v); } catch (e) { return d; } },
    set: function (k, v) { try { localStorage.setItem('desk.' + k, JSON.stringify(v)); } catch (e) { /* storage unavailable */ } },
    del: function (k) { try { localStorage.removeItem('desk.' + k); } catch (e) { /* ignore */ } }
  };
  function nowIso() { return new Date().toISOString(); }
  function pad(n) { return (n < 10 ? '0' : '') + n; }
  function plural(n, one, many) { return n + ' ' + (n === 1 ? one : (many || one + 's')); }
  function normT(s) { return String(s || '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim(); }

  var ICON = {
    editions: '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M8 3.5h10.5a1 1 0 0 1 1 1V17"/><path d="M5.5 6.5h10a1 1 0 0 1 1 1v13H6.5a1 1 0 0 1-1-1z"/><path d="M8.5 10.5h5M8.5 13.5h5M8.5 16.5h3"/></svg>',
    papers: '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round" aria-hidden="true"><path d="M7 3.5h10a1 1 0 0 1 1 1v16l-6-4.2-6 4.2v-16a1 1 0 0 1 1-1z"/></svg>',
    quiz: '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="8.5"/><path d="M8.3 12.4l2.6 2.6 4.8-5.2"/></svg>',
    schedule: '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3.5" y="5" width="17" height="15.5" rx="2"/><path d="M3.5 10h17M8.5 3v4M15.5 3v4M12 13v3.2l2.2 1.3"/></svg>',
    bm: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path class="f" d="M7 3.5h10a1 1 0 0 1 1 1v16l-6-4.2-6 4.2v-16a1 1 0 0 1 1-1z"/></svg>',
    bmOn: '<svg viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path d="M7 3.5h10a1 1 0 0 1 1 1v16l-6-4.2-6 4.2v-16a1 1 0 0 1 1-1z"/></svg>',
    back: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 5l-7 7 7 7"/></svg>',
    outline: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true"><path d="M5 7h14M5 12h14M5 17h9"/></svg>',
    search: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4.5 4.5"/></svg>',
    check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>',
    smaller: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 18l4.5-11L13 18M5.6 14h5.8"/><path d="M15.5 12.5h5"/></svg>',
    larger: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3.5 19l5.5-13.5L14.5 19M5.5 14.5h7"/><path d="M15.5 9.5h5M18 7v5"/></svg>'
  };

  /* ---------------- time in Tel Aviv ---------------- */
  var F = {
    parts: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23', weekday: 'short' }),
    day: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, weekday: 'short', day: 'numeric', month: 'short' }),
    dayLong: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, weekday: 'long', day: 'numeric', month: 'long' }),
    month: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, month: 'long', year: 'numeric' }),
    time: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }),
    wd: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, weekday: 'short' }),
    dnum: new Intl.DateTimeFormat('en-GB', { timeZone: TZ, day: 'numeric' })
  };
  var WD = { Sun: 0, Mon: 1, Tue: 2, Wed: 3, Thu: 4, Fri: 5, Sat: 6 };
  function tzp(d) {
    var o = {};
    F.parts.formatToParts(d).forEach(function (p) { o[p.type] = p.value; });
    return { y: +o.year, m: +o.month, d: +o.day, H: (+o.hour) % 24, M: +o.minute, wd: o.weekday };
  }
  function zoned(y, m, d, H, M) {
    var target = Date.UTC(y, m - 1, d, H, M), g = target;
    for (var i = 0; i < 3; i++) {
      var p = tzp(new Date(g));
      var diff = target - Date.UTC(p.y, p.m - 1, p.d, p.H, p.M);
      if (!diff) break;
      g += diff;
    }
    return new Date(g);
  }
  function ymd(p) { return p.y + '-' + pad(p.m) + '-' + pad(p.d); }
  function noonOf(s) { var a = s.split('-').map(Number); return zoned(a[0], a[1], a[2], 12, 0); }
  function dayStr(d) { var o = {}; F.day.formatToParts(d).forEach(function (x) { o[x.type] = x.value; }); return o.weekday + ' ' + o.day + ' ' + o.month; }
  function fmtDay(s) { return dayStr(noonOf(s)); }
  function todayStr() { return ymd(tzp(new Date())); }
  function addDays(s, n) { return ymd(tzp(new Date(noonOf(s).getTime() + n * 864e5))); }
  function localToDate(v) { var d = v.split('T'), a = d[0].split('-').map(Number), t = (d[1] || '07:46').split(':').map(Number); return zoned(a[0], a[1], a[2], t[0], t[1]); }
  function dateToLocal(dt) { var p = tzp(dt); return ymd(p) + 'T' + pad(p.H) + ':' + pad(p.M); }
  function fmtLocal(v) { var dt = localToDate(v); return dayStr(dt) + ', ' + F.time.format(dt); }
  function ago(iso) {
    var t = Date.parse(iso); if (!t) return '';
    var m = Math.round((Date.now() - t) / 60000);
    if (m < 1) return 'just now'; if (m < 60) return m + ' min ago';
    var h = Math.round(m / 60); if (h < 24) return h + ' h ago';
    return dayStr(new Date(t));
  }
  function freshWithin(iso, minutes) { var t = Date.parse(iso || ''); return t && Date.now() - t < minutes * 60000; }

  /* ---------------- state ---------------- */
  var S = {
    editions: [], byId: new Map(), saved: new Map(), quiz: new Map(), reading: new Map(),
    schedule: null, status: null, requests: [],
    tab: ls.get('tab', 'editions'), edFilter: ls.get('edFilter', 'all'), ppView: ls.get('ppView', 'saved'), ppField: 'all', q: '',
    openId: null, explicit: false, dual: false, pending: null,
    db: null, sample: null, mcp: null, perm: null,
    dbState: 'loading', ready: false, edLoaded: false,
    fs: ls.get('fs', 17),
    form: { format: 'spotlight', audience: 'me', text: '', next: '', confirm: false, busy: false, msg: '' },
    task: { state: 'idle' }, readMarked: {}
  };
  if (['editions', 'papers', 'quizzes', 'schedule'].indexOf(S.tab) < 0) S.tab = 'editions';

  var shell, listHead, listBody, tabbar, readBar, readScroll, edEl, footEl, progI, sheet, sheetBody, scrim, toastEl;

  /* ---------------- model helpers ---------------- */
  function kindName(e) { return e.kind === 'spotlight' ? 'Spotlight' : 'Issue'; }
  function edLabel(e) { return kindName(e) + ' #' + e.n; }
  function edSort(a, b) { return (b.date || '').localeCompare(a.date || '') || (b.createdAt || '').localeCompare(a.createdAt || '') || (b.n || 0) - (a.n || 0); }
  function edRef(e) { return { id: e.id, kind: e.kind, n: e.n, date: e.date }; }
  function arxivFrom(url) { var m = /arxiv\.org\/(?:abs|pdf)\/([0-9]{4}\.[0-9]{4,5})/i.exec(url || ''); return m ? m[1] : ''; }
  function pkey(p) {
    if (p.arxiv) return 'arxiv:' + p.arxiv;
    var u = String(p.url || p.title || 'paper').replace(/^https?:\/\//, '').replace(/[^A-Za-z0-9._~-]+/g, '-').replace(/^[-.]+|[-.]+$/g, '').slice(0, 120);
    return 'web:' + (u || 'paper');
  }
  var FIELDS = [
    ['dynamics', 'Training dynamics', /training dynamics|optimi[sz]/i],
    ['theory', 'Learning theory', /learning theory|generaliz/i],
    ['interp', 'Interpretability', /interpretab/i],
    ['rl', 'RL & world models', /\bRL\b|reinforcement|world model/i],
    ['arch', 'Architectures', /architect|SSM|mamba|transformer|attention|efficien/i],
    ['gen', 'Generative theory', /generative|diffusion|flow matching|score match/i],
    ['vision', 'Vision & multimodal', /vision|multimodal|VLM|video|3D/i],
    ['repr', 'Representations', /representation/i],
    ['reason', 'Reasoning & post-training', /reasoning|post-training|RLHF|RLVR|test-time/i],
    ['multi', 'Multilingual', /multilingual|cross-lingual/i]
  ];
  function fieldKey(f) { for (var i = 0; i < FIELDS.length; i++) if (FIELDS[i][2].test(f || '')) return FIELDS[i][0]; return 'other'; }
  function fieldName(k) { for (var i = 0; i < FIELDS.length; i++) if (FIELDS[i][0] === k) return FIELDS[i][1]; return 'Other'; }
  function allPapers() {
    var m = new Map();
    S.editions.forEach(function (e) {
      (e.papers || []).forEach(function (p) {
        var k = pkey(p);
        if (!m.has(k)) m.set(k, Object.assign({}, p, { pid: k, edition: edRef(e) }));
      });
    });
    return m;
  }
  var domPapers = new Map();
  function findPaper(pid) { return allPapers().get(pid) || domPapers.get(pid) || S.saved.get(pid) || null; }
  function latestQuizEd() { for (var i = 0; i < S.editions.length; i++) if (S.editions[i].quiz && S.editions[i].quiz.id) return S.editions[i]; return null; }
  function quizState(e) {
    if (!e.quiz || !e.quiz.id) return null;
    var d = S.quiz.get(e.quiz.id), latest = latestQuizEd();
    if (d && d.done) return { k: 'done', d: d };
    if (d && d.answered) return { k: 'partial', d: d };
    return { k: latest && latest.id === e.id ? 'open' : 'practice', d: d || null };
  }
  function maxN(kind) { var n = 0; S.editions.forEach(function (e) { if (e.kind === kind && e.n > n) n = e.n; }); return n; }
  function isRead(id) { var r = S.reading.get(id); return !!(r && r.read); }

  /* ---------------- schedule model ---------------- */
  function upcomingSlots(count) {
    var out = [], now = Date.now(), p = tzp(new Date()), base = zoned(p.y, p.m, p.d, 12, 0).getTime();
    for (var i = 0; i < 80 && out.length < count; i++) {
      var q = tzp(new Date(base + i * 864e5)), w = WD[q.wd];
      if (w !== 1 && w !== 4) continue;
      var date = ymd(q), kind = w === 1 ? 'spotlight' : 'issue';
      var at = zoned(q.y, q.m, q.d, 7, 46).getTime();
      if (at + 45 * 60000 < now) continue;
      if (S.editions.some(function (e) { return e.date === date && e.kind === kind && !e.request; })) continue;
      out.push({ date: date, at: at, kind: kind });
    }
    return out;
  }
  function slotInfo(sl) {
    var sc = S.schedule || {}, st = S.status;
    if ((sc.skips || []).indexOf(sl.date) >= 0) return { k: 'skip', label: 'Skipped' };
    if (sc.pausedUntil && sl.date < sc.pausedUntil) return { k: 'paused', label: 'Paused' };
    var dl = (sc.delays || {})[sl.date];
    if (st && st.slot === sl.date && st.state === 'writing' && freshWithin(st.at, 120)) return { k: 'writing', label: 'Being written now' };
    if (dl) return { k: 'delay', to: dl, label: 'Moved to ' + fmtLocal(dl) };
    return { k: 'on', label: 'Scheduled' };
  }
  function numbered(list) {
    var iN = maxN('issue'), sN = maxN('spotlight');
    return list.map(function (sl) {
      var inf = slotInfo(sl), num = null;
      if (inf.k !== 'skip' && inf.k !== 'paused') num = sl.kind === 'issue' ? ++iN : ++sN;
      return Object.assign({}, sl, { inf: inf, num: num });
    });
  }
  function slotTitle(sl) { return (sl.kind === 'issue' ? 'Issue' : 'Spotlight') + (sl.num ? ' #' + sl.num : ''); }

  /* ---------------- database ---------------- */
  var chains = new Map();
  function write(path, op, data) {
    if (!S.db) return Promise.reject({ code: 'not_granted' });
    var prev = chains.get(path) || Promise.resolve();
    var p = prev.catch(function () { }).then(function () {
      var ref = S.db.doc(path);
      return op === 'delete' ? ref.delete() : op === 'update' ? ref.update(data) : ref.set(data);
    });
    chains.set(path, p);
    return p;
  }
  function dbError(e) {
    var c = e && e.code;
    if (c === 'quota_exceeded') return 'The app’s storage is full. Remove some saved papers or old requests.';
    if (c === 'resource_exhausted') return 'Too many changes at once. Wait a moment and try again.';
    if (c === 'revoked' || c === 'not_granted') return 'This view can’t save changes.';
    return 'Couldn’t save that change. Check your connection and try again.';
  }
  function subscribe() {
    var db = S.db, timer = setTimeout(function () { if (!S.ready) { S.dbState = 'slow'; render(); } }, 10000);
    function ok(snap) { if (!snap.metadata.fromCache && !S.ready) { S.ready = true; S.dbState = 'ready'; clearTimeout(timer); } }
    function bad(e) { clearTimeout(timer); S.dbState = 'error'; S.dbErr = e && e.code; render(); }
    db.collection('editions').onSnapshot(function (snap) {
      S.editions = snap.docs.map(function (d) { return Object.assign({ id: d.id }, d.data()); }).filter(function (e) { return e.file; }).sort(edSort);
      S.byId = new Map(S.editions.map(function (e) { return [e.id, e]; }));
      S.edLoaded = true; ok(snap); render(); afterEditions();
    }, bad);
    db.collection('saved').onSnapshot(function (snap) {
      S.saved = new Map(snap.docs.map(function (d) { return [d.id, d.data()]; }));
      render(); syncSaveButtons();
    }, function () { });
    db.collection('quiz').onSnapshot(function (snap) {
      S.quiz = new Map(snap.docs.map(function (d) { return [d.id, d.data()]; }));
      render(); syncQuiz();
    }, function () { });
    db.collection('reading').onSnapshot(function (snap) {
      S.reading = new Map(snap.docs.map(function (d) { return [d.id, d.data()]; }));
      render(); paintFootRead();
    }, function () { });
    db.doc('control/schedule').onSnapshot(function (s) { S.schedule = s.exists ? s.data() : {}; render(); }, function () { });
    db.doc('control/status').onSnapshot(function (s) { S.status = s.exists ? s.data() : null; render(); }, function () { });
    db.collection('requests').orderBy('createdAt', 'desc').limit(40).onSnapshot(function (snap) {
      S.requests = snap.docs.map(function (d) { return Object.assign({ id: d.id }, d.data()); });
      render();
    }, function () { });
  }
  function afterEditions() {
    if (S.pending && S.byId.has(S.pending.id)) { var p = S.pending; S.pending = null; openEdition(p.id, p.o); return; }
    var h = location.hash.replace(/^#/, '');
    if (h && S.byId.has(h) && S.openId !== h) { openEdition(h, { explicit: true, fromHash: true }); return; }
    if (S.dual && !S.openId && S.editions.length) openEdition(S.editions[0].id, { explicit: false });
    if (S.openId) setReadBar(S.byId.get(S.openId));
  }

  /* ---------------- rendering: list pane ---------------- */
  var rq = 0;
  function render() { if (rq) return; rq = requestAnimationFrame(function () { rq = 0; renderBody(); paintBrand(); paintTabs(); }); }
  function paintBrand() {
    var el = $('#live'); if (!el) return;
    var st = S.dbState, cls = '', txt = 'Connecting…';
    if (st === 'ready') { cls = 'on'; txt = 'Synced'; }
    else if (st === 'slow') { cls = 'warn'; txt = 'Still connecting'; }
    else if (st === 'absent' || st === 'error') { cls = 'warn'; txt = 'Not connected'; }
    el.className = 'live ' + cls; el.innerHTML = '<i></i>' + txt;
  }
  function paintTabs() {
    $$('.tab', tabbar).forEach(function (t) { t.setAttribute('aria-selected', t.dataset.tab === S.tab ? 'true' : 'false'); });
    var waiting = S.editions.filter(function (e) { var q = quizState(e); return q && (q.k === 'open' || (q.k === 'partial' && latestQuizEd() && latestQuizEd().id === e.id)); }).length;
    var b = $('.tab[data-tab="quizzes"] .badge', tabbar);
    if (b) { b.hidden = !waiting; b.textContent = waiting; }
  }
  function setTab(t) {
    if (t === S.tab) { listBody.scrollTop = 0; return; }
    S.tab = t; ls.set('tab', t); S.q = '';
    renderHead(); renderBody(true); paintTabs(); listBody.scrollTop = 0;
    if (t === 'schedule') taskOnOpen();
  }
  function renderHead() {
    var t = S.tab, h = '<div class="brand"><span>ML Paper Digest</span><span id="live" class="live"><i></i>Connecting…</span></div>';
    var titles = { editions: 'Editions', papers: 'Papers', quizzes: 'Quizzes', schedule: 'Schedule' };
    h += '<h1 class="view-title">' + titles[t] + '</h1><p class="view-sub" id="viewSub"></p>';
    if (t === 'editions' || t === 'papers') {
      h += '<label class="search"><span class="sr">Search</span>' + ICON.search + '<input id="q" type="search" autocomplete="off" placeholder="' +
        (t === 'editions' ? 'Search editions and papers' : 'Search titles, authors, arXiv IDs') + '"></label>';
      h += '<div class="chips" id="chips" role="toolbar" aria-label="Filters"></div>';
    }
    listHead.innerHTML = h;
    var q = $('#q', listHead);
    if (q) { q.value = S.q; q.addEventListener('input', function () { S.q = q.value; renderBody(); }); }
    paintBrand();
  }
  function chip(act, val, label, on, count) {
    return '<button type="button" class="chip" data-act="' + act + '" data-v="' + esc(val) + '" aria-pressed="' + (on ? 'true' : 'false') + '">' + esc(label) + (count != null ? ' <span class="ct">' + count + '</span>' : '') + '</button>';
  }
  function renderBody(full) {
    var sub = $('#viewSub', listHead), chips = $('#chips', listHead);
    if (S.dbState === 'absent' || (S.dbState === 'error' && !S.edLoaded)) {
      if (sub) sub.textContent = '';
      if (chips) chips.innerHTML = '';
      listBody.innerHTML = '<div class="empty"><h3>Your library lives in Claude</h3><p>Editions, saved papers and quiz answers are stored in this app’s private database. Open the Digest Desk in the Claude app or at claude.ai, signed in, to load them.</p>' +
        (S.dbState === 'error' ? '<p class="note warn">The database answered with an error (' + esc(S.dbErr || 'unknown') + '). Reload the app to try again.</p>' : '') + '</div>';
      return;
    }
    if (S.tab === 'editions') return renderEditions(sub, chips);
    if (S.tab === 'papers') return renderPapers(sub, chips);
    if (S.tab === 'quizzes') return renderQuizzes(sub);
    return renderSchedule(sub, full);
  }
  function loadingRows() { return '<div class="skel"></div><div class="skel"></div><div class="skel"></div><p class="note">' + (S.dbState === 'slow' ? 'Still waiting for your library. It may be out of date until it connects.' : 'Loading your editions…') + '</p>'; }

  function nextUpHtml() {
    var st = S.status;
    if (st && st.state === 'writing' && freshWithin(st.at, 120)) {
      var e = st.edition || '';
      return '<button type="button" class="nextup writing" data-act="tab" data-tab="schedule"><span><span class="k">Writing now<span class="pulse" aria-hidden="true"><i></i><i></i><i></i></span></span><span class="v">' +
        esc(e.replace(/^issue-/, 'Issue #').replace(/^spotlight-/, 'Spotlight #') || 'A new edition') + '</span><span class="s">Started ' + esc(ago(st.at)) + '. It appears here when it’s done.</span></span></button>';
    }
    var sl = numbered(upcomingSlots(3)).filter(function (x) { return x.inf.k !== 'skip' && x.inf.k !== 'paused'; })[0];
    if (!sl) return '';
    var when = sl.inf.k === 'delay' ? fmtLocal(sl.inf.to) : dayStr(new Date(sl.at)) + ', ' + F.time.format(new Date(sl.at));
    var sc = S.schedule || {};
    var paused = sc.pausedUntil && sc.pausedUntil > todayStr() ? ' · paused until ' + fmtDay(sc.pausedUntil) : '';
    return '<button type="button" class="nextup" data-act="tab" data-tab="schedule"><span><span class="k">Next edition' + esc(paused) + '</span><span class="v">' + esc(slotTitle(sl)) + ' · ' + esc(when) + '</span><span class="s">' +
      (sl.inf.k === 'delay' ? 'Delayed at your request' : sl.kind === 'spotlight' ? 'One paper, about 5 minutes' : 'The full issue, about 10–20 minutes') + '</span></span><span class="btn sm ghost">Change</span></button>';
  }
  function editionMatches(e, q) {
    if (!q) return true;
    var hay = [e.title, e.dek, edLabel(e)].concat((e.papers || []).map(function (p) { return p.title + ' ' + (p.authors || '') + ' ' + (p.arxiv || '') + ' ' + (p.lab || ''); })).join(' ').toLowerCase();
    return q.toLowerCase().split(/\s+/).every(function (w) { return hay.indexOf(w) >= 0; });
  }
  function quizPill(e) {
    var q = quizState(e); if (!q) return '';
    if (q.k === 'done') { var good = q.d.score / Math.max(1, q.d.total) >= 0.7; return '<span class="pill ' + (good ? 'ok' : 'bad') + '">Quiz ' + q.d.score + '/' + q.d.total + '</span>'; }
    if (q.k === 'partial') return '<span class="pill warn">Quiz ' + q.d.answered + '/' + (q.d.total || e.quiz.count || '?') + ' answered</span>';
    if (q.k === 'open') return '<span class="pill warn">Quiz waiting</span>';
    return '';
  }
  function renderEditions(sub, chips) {
    var nI = S.editions.filter(function (e) { return e.kind === 'issue'; }).length, nS = S.editions.length - nI;
    var unread = S.editions.filter(function (e) { return !isRead(e.id); }).length;
    if (sub) sub.textContent = S.edLoaded ? plural(nI, 'issue') + ' · ' + plural(nS, 'spotlight') + (unread ? ' · ' + unread + ' unread' : '') : '';
    if (chips) chips.innerHTML = chip('edf', 'all', 'All', S.edFilter === 'all') + chip('edf', 'issue', 'Issues', S.edFilter === 'issue', nI) + chip('edf', 'spotlight', 'Spotlights', S.edFilter === 'spotlight', nS) + chip('edf', 'unread', 'Unread', S.edFilter === 'unread', unread);
    if (!S.edLoaded) { listBody.innerHTML = loadingRows(); return; }
    var list = S.editions.filter(function (e) {
      if (S.edFilter === 'issue' && e.kind !== 'issue') return false;
      if (S.edFilter === 'spotlight' && e.kind !== 'spotlight') return false;
      if (S.edFilter === 'unread' && isRead(e.id)) return false;
      return editionMatches(e, S.q);
    });
    var h = S.q ? '' : nextUpHtml();
    if (!S.editions.length) h += '<div class="empty"><h3>No editions yet</h3><p>New editions arrive here on Monday and Thursday mornings.</p></div>';
    else if (!list.length) h += '<div class="empty"><h3>Nothing matches</h3><p>Try another word, or clear the filter.</p></div>';
    var month = '';
    list.forEach(function (e) {
      var m = F.month.format(noonOf(e.date));
      if (m !== month) {
        var ct = list.filter(function (x) { return F.month.format(noonOf(x.date)) === m; }).length;
        h += '<div class="group-h"><span>' + esc(m) + '</span><span class="ct">' + plural(ct, 'edition') + '</span></div>'; month = m;
      }
      var saved = (e.papers || []).filter(function (p) { return S.saved.has(pkey(p)); }).length;
      var spot = e.kind === 'spotlight';
      h += '<button type="button" class="erow' + (S.dual && S.openId === e.id ? ' on' : '') + '" data-act="open" data-id="' + esc(e.id) + '">' +
        '<span class="num' + (spot ? ' spot' : '') + '"><small>' + (spot ? 'Spot' : 'Issue') + '</small><b>' + esc(e.n) + '</b></span>' +
        '<span style="min-width:0"><span class="when">' + (!isRead(e.id) ? '<span class="dot" title="Unread"></span>' : '') + esc(fmtDay(e.date)) + (e.rt ? ' · ' + esc(String(e.rt).split('·')[0].trim()) : '') + (e.audience === 'me' ? ' · just you' : '') + '</span>' +
        '<span class="t" style="display:block">' + esc(e.title) + '</span>' +
        (e.dek ? '<span class="d">' + esc(e.dek) + '</span>' : '') +
        '<span class="tags">' + quizPill(e) + (saved ? '<span class="pill acc">' + saved + ' saved</span>' : '') + '<span class="pill">' + plural((e.papers || []).length, 'paper') + '</span></span></span></button>';
    });
    listBody.innerHTML = h;
  }

  function paperRow(p, savedView) {
    var on = S.saved.has(p.pid), sd = S.saved.get(p.pid) || {};
    var ed = p.edition ? (p.edition.kind === 'spotlight' ? 'Spotlight ' : 'Issue ') + p.edition.n : '';
    var h = '<div class="prow"><button type="button" class="main" data-act="openp" data-ed="' + esc(p.edition && p.edition.id || '') + '" data-pid="' + esc(p.pid) + '">' +
      '<span class="t">' + esc(p.title) + '</span>' +
      (p.authors || p.lab ? '<span class="a">' + esc([p.authors, p.lab].filter(Boolean).join(' · ')) + '</span>' : '') +
      '<span class="ids">' + (p.slot ? '<span class="slot ' + esc(p.slot) + '">' + esc(p.slot) + '</span>' : '') +
      (p.arxiv ? '<span class="mono">arXiv:' + esc(p.arxiv) + '</span>' : '') +
      '<span>' + esc(fieldName(fieldKey(p.field))) + '</span>' + (ed ? '<span>' + esc(ed) + (p.role === 'deep' ? ' · deep dive' : p.role === 'quick' ? ' · quick take' : '') + '</span>' : '') + '</span></button>' +
      '<div class="acts"><button type="button" class="iconbtn" data-act="save" data-pid="' + esc(p.pid) + '" aria-pressed="' + (on ? 'true' : 'false') + '" aria-label="' + (on ? 'Remove from Saved' : 'Save') + '">' + (on ? ICON.bmOn : ICON.bm) + '</button>' +
      (savedView ? (sd.zotero ? '<button type="button" class="zchip done" data-act="zotero" data-pid="' + esc(p.pid) + '">' + '<svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5"/></svg>In Zotero</button>' : '<button type="button" class="zchip" data-act="zotero" data-pid="' + esc(p.pid) + '">Add to Zotero</button>') : '') +
      '</div></div>';
    return h;
  }
  function paperMatches(p, q) {
    if (S.ppField !== 'all' && fieldKey(p.field) !== S.ppField) return false;
    if (!q) return true;
    var hay = (p.title + ' ' + (p.authors || '') + ' ' + (p.lab || '') + ' ' + (p.arxiv || '') + ' ' + (p.field || '') + ' ' + (p.venue || '')).toLowerCase();
    return q.toLowerCase().split(/\s+/).every(function (w) { return hay.indexOf(w) >= 0; });
  }
  function renderPapers(sub, chips) {
    var all = allPapers();
    var savedList = Array.from(S.saved.values()).map(function (d) { return Object.assign({}, all.get(d.pid) || {}, d, { pid: d.pid, edition: d.edition || (all.get(d.pid) || {}).edition }); })
      .sort(function (a, b) { return (b.savedAt || '').localeCompare(a.savedAt || ''); });
    var allList = Array.from(all.values());
    if (sub) sub.textContent = S.edLoaded ? plural(savedList.length, 'saved paper') + ' · ' + allList.length + ' covered so far' : '';
    var base = S.ppView === 'saved' ? savedList : allList;
    var fieldsSeen = {}; base.forEach(function (p) { var k = fieldKey(p.field); fieldsSeen[k] = (fieldsSeen[k] || 0) + 1; });
    if (S.ppField !== 'all' && !fieldsSeen[S.ppField]) S.ppField = 'all';
    if (chips) {
      var c = chip('ppv', 'saved', 'Saved', S.ppView === 'saved', savedList.length) + chip('ppv', 'all', 'All papers', S.ppView === 'all', allList.length);
      FIELDS.concat([['other', 'Other']]).forEach(function (f) { if (fieldsSeen[f[0]]) c += chip('ppf', f[0], f[1], S.ppField === f[0]); });
      chips.innerHTML = c;
    }
    if (!S.edLoaded) { listBody.innerHTML = loadingRows(); return; }
    var list = base.filter(function (p) { return paperMatches(p, S.q); });
    var h = '';
    if (S.ppView === 'saved') {
      var notInZ = savedList.filter(function (p) { return !p.zotero; });
      if (savedList.length) {
        h += '<div class="card" style="margin-top:14px"><div class="taskline"><span><b style="color:var(--ink)">Zotero</b> · ' + (notInZ.length ? plural(notInZ.length, 'saved paper') + ' not added yet' : 'everything saved is in Zotero') + '</span></div>' +
          (notInZ.length ? '<div class="btn-row"><button type="button" class="btn sm" data-act="zbatch">Copy their IDs for Zotero</button></div>' : '') + '</div>';
      }
      if (!savedList.length) h += '<div class="empty"><h3>Nothing saved yet</h3><p>Tap the bookmark next to any paper, here or while reading, to keep it for later. Saved papers can go to Zotero in two taps.</p><div class="btn-row"><button type="button" class="btn" data-act="ppv" data-v="all">Browse all papers</button></div></div>';
    }
    if (base.length && !list.length) h += '<div class="empty"><h3>Nothing matches</h3><p>Try another word, or clear the field filter.</p></div>';
    list.forEach(function (p) { h += paperRow(p, S.ppView === 'saved'); });
    listBody.innerHTML = h;
  }

  function renderQuizzes(sub) {
    var eds = S.editions.filter(function (e) { return e.quiz && e.quiz.id; });
    var done = eds.filter(function (e) { var q = quizState(e); return q && q.k === 'done'; });
    var waiting = eds.filter(function (e) { var q = quizState(e); return q && q.k === 'open'; });
    if (sub) sub.textContent = S.edLoaded ? (waiting.length ? waiting.length + ' waiting for you' : 'Nothing waiting') + ' · ' + done.length + ' answered' : '';
    if (!S.edLoaded) { listBody.innerHTML = loadingRows(); return; }
    var pts = 0, tot = 0, streak = 0, counting = true, weak = [];
    eds.forEach(function (e) {
      var q = quizState(e);
      if (q.k === 'done') { pts += q.d.score; tot += q.d.total; (q.d.wrongConcepts || []).forEach(function (c) { if (weak.indexOf(c) < 0) weak.push(c); }); if (counting) streak++; }
      else if (q.k !== 'open') counting = false;
    });
    var h = '<div class="statline"><div class="stat"><div class="v">' + done.length + '</div><div class="k">Answered</div></div>' +
      '<div class="stat"><div class="v">' + (tot ? Math.round(100 * pts / tot) + '%' : '–') + '</div><div class="k">Average</div></div>' +
      '<div class="stat"><div class="v">' + streak + '</div><div class="k">Streak</div></div></div>';
    if (weak.length) h += '<div class="review"><h3>Worth another look</h3><ul>' + weak.slice(0, 8).map(function (c) { return '<li>' + esc(c) + '</li>'; }).join('') + '</ul></div>';
    var groups = [['Waiting for you', function (q) { return q.k === 'open' || q.k === 'partial'; }], ['Answered', function (q) { return q.k === 'done'; }], ['Closed, open for practice', function (q) { return q.k === 'practice'; }]];
    groups.forEach(function (g) {
      var rows = eds.filter(function (e) { return g[1](quizState(e)); });
      if (!rows.length) return;
      h += '<div class="group-h"><span>' + g[0] + '</span><span class="ct">' + rows.length + '</span></div>';
      rows.forEach(function (e) {
        var q = quizState(e), n = e.quiz.count || (q.d && q.d.total) || 0, mcq = e.quiz.type === 'mcq';
        var s, meter = '';
        if (q.k === 'done') {
          s = 'Scored ' + q.d.score + ' of ' + q.d.total + (q.d.gradedAt ? ' · graded ' + ago(q.d.gradedAt) : q.d.updatedAt ? ' · ' + ago(q.d.updatedAt) : '');
          if (mcq) { meter = '<span class="meter">'; for (var i = 1; i <= (q.d.total || n); i++) meter += '<i class="' + (q.d.correct && q.d.correct[i] ? 'r' : 'w') + '"></i>'; meter += '</span>'; }
          else if (q.d.scores) { meter = '<span class="meter">'; Object.keys(q.d.scores).forEach(function (k) { var v = q.d.scores[k]; meter += '<i class="' + (v >= 2 ? 'r' : v >= 1 ? 'p' : 'w') + '"></i>'; }); meter += '</span>'; }
        } else if (q.k === 'partial') s = q.d.answered + ' of ' + (q.d.total || n) + ' answered';
        else s = (mcq ? plural(n, 'tap question') : plural(n, 'written question')) + (e.quiz.challenge ? ' + a challenge' : '') + (q.k === 'open' ? '' : ' · practice');
        h += '<button type="button" class="qrow" data-act="openq" data-id="' + esc(e.id) + '"><span><span class="t">' + esc(edLabel(e)) + ' quiz</span><span class="s">' + esc(s) + '</span>' + meter + '</span><span class="btn sm' + (q.k === 'open' || q.k === 'partial' ? ' primary' : ' ghost') + '">' + (q.k === 'done' ? 'Review' : q.k === 'practice' ? 'Practice' : 'Answer') + '</span></button>';
      });
    });
    if (!eds.length) h += '<div class="empty"><h3>No quizzes yet</h3><p>Every edition ends with a short quiz. It shows up here.</p></div>';
    listBody.innerHTML = h;
  }

  /* ---------------- schedule view ---------------- */
  function renderSchedule(sub, full) {
    if (sub) sub.textContent = 'Spotlight on Mondays, the full Issue on Thursdays, both at 07:46 Tel Aviv time';
    if (full || !$('#sch-up', listBody)) {
      listBody.innerHTML =
        '<div id="sch-pausebar"></div>' +
        '<h2 class="sec-h">Coming up</h2><p class="sec-p">Skip or delay a single edition. A delayed edition is written at the new time instead.</p><div id="sch-up"></div>' +
        '<h2 class="sec-h">Get an edition now</h2><p class="sec-p">Starts a run right away. It usually arrives in 15–25 minutes, in this app and by email.</p>' +
        '<div class="card" id="sch-now"></div><div id="sch-nowlist"></div>' +
        '<h2 class="sec-h">Requests for upcoming editions</h2><p class="sec-p">A topic, a paper, or a question for the next regular edition. It’s used when it fits and can be verified; you’ll see what happened to each request.</p>' +
        '<div class="card" id="sch-next"><label class="field"><span>Your request</span><textarea id="nextText" class="input" rows="3" placeholder="e.g. Cover the new flow-matching theory paper from DeepMind, or explain where µP fits in"></textarea></label><div class="btn-row"><button type="button" class="btn primary" data-act="addnext">Add request</button></div></div><div id="sch-nextlist"></div>' +
        '<h2 class="sec-h">Pause</h2><p class="sec-p">Stop all editions until a date, for a trip or a busy week. Quizzes stay open.</p><div class="card" id="sch-pause"></div>' +
        '<h2 class="sec-h">Digest task</h2><div class="card" id="sch-task"></div>';
      var nt = $('#nextText', listBody);
      nt.value = S.form.next;
      nt.addEventListener('input', function () { S.form.next = nt.value; });
      paintNowForm();
    }
    paintPauseBar(); paintUpcoming(); paintNowList(); paintNextList(); paintPause(); paintTask();
  }
  function paintPauseBar() {
    var el = $('#sch-pausebar', listBody); if (!el) return;
    var sc = S.schedule || {};
    el.innerHTML = sc.pausedUntil && sc.pausedUntil > todayStr() ? '<div class="paused"><span><b>Paused</b> until ' + esc(F.dayLong.format(noonOf(sc.pausedUntil))) + '.</span><button type="button" class="btn sm" data-act="resume">Resume now</button></div>' : '';
  }
  function paintUpcoming() {
    var el = $('#sch-up', listBody); if (!el) return;
    var list = numbered(upcomingSlots(5));
    var h = '';
    list.forEach(function (sl, i) {
      var dt = new Date(sl.at), k = sl.inf.k, off = k === 'skip' || k === 'paused';
      var next = list[i + 1];
      var acts = '';
      if (k === 'writing') acts = '<span class="pill acc">Writing<span class="pulse" aria-hidden="true"><i></i><i></i><i></i></span></span>';
      else if (k === 'skip') acts = '<button type="button" class="btn sm" data-act="unskip" data-d="' + sl.date + '">Undo</button>';
      else if (k === 'paused') acts = '<span class="pill warn">Paused</span>';
      else if (k === 'delay') acts = '<button type="button" class="btn sm" data-act="undelay" data-d="' + sl.date + '">Undo</button>';
      else if (sl.at - Date.now() < 5 * 60000) acts = '<span class="pill acc">Starting</span>';
      else acts = '<button type="button" class="btn sm ghost" data-act="skip" data-d="' + sl.date + '">Skip</button><button type="button" class="btn sm" data-act="delay" data-d="' + sl.date + '" data-next="' + (next ? next.at : '') + '">Delay</button>';
      var s = k === 'delay' ? 'Moved to ' + fmtLocal(sl.inf.to) : k === 'skip' ? 'Skipped. No email that day' : k === 'paused' ? 'Paused' : F.time.format(dt) + ' · ' + (sl.kind === 'spotlight' ? 'one paper' : 'full issue');
      h += '<div class="slot-row' + (off ? ' off' : '') + '"><div class="cal"><small>' + esc(F.wd.format(dt)) + '</small><b>' + esc(F.dnum.format(dt)) + '</b></div><div style="min-width:0"><div class="t">' + esc(slotTitle(sl)) + '</div><div class="s">' + esc(s) + '</div></div><div class="slot-acts">' + acts + '</div></div>';
    });
    el.innerHTML = h || '<p class="note">No upcoming editions.</p>';
  }
  function seg(act, val, label, on) { return '<button type="button" data-act="' + act + '" data-v="' + val + '" aria-pressed="' + (on ? 'true' : 'false') + '">' + label + '</button>'; }
  function paintNowForm() {
    var el = $('#sch-now', listBody); if (!el) return;
    var f = S.form;
    el.innerHTML = '<div class="field"><span>Format</span><div class="segctl">' + seg('fmt', 'spotlight', 'Spotlight · one paper', f.format === 'spotlight') + seg('fmt', 'issue', 'Full issue', f.format === 'issue') + '</div></div>' +
      '<div class="field"><span>Who gets it</span><div class="segctl">' + seg('aud', 'me', 'Just me', f.audience === 'me') + seg('aud', 'all', 'Me and my friends', f.audience === 'all') + '</div></div>' +
      '<label class="field"><span>Focus (optional)</span><textarea id="nowText" class="input" rows="2" placeholder="e.g. a spotlight on the newest Mamba theory paper"></textarea></label>' +
      (f.confirm ? '<div class="confirm">This starts the digest task now and spends your Claude usage like a normal edition. ' + (f.audience === 'all' ? 'Your friends get it too.' : 'Only you get it.') + '<div class="btn-row"><button type="button" class="btn primary" data-act="nowgo"' + (f.busy ? ' disabled' : '') + '>' + (f.busy ? 'Starting…' : 'Start now') + '</button><button type="button" class="btn ghost" data-act="nowcancel">Cancel</button></div></div>'
        : '<div class="btn-row"><button type="button" class="btn primary" data-act="now">Get it now…</button></div>') +
      (f.msg ? '<p class="note' + (f.msgWarn ? ' warn' : '') + '" role="status">' + esc(f.msg) + '</p>' : '');
    var ta = $('#nowText', el);
    ta.value = f.text;
    ta.addEventListener('input', function () { S.form.text = ta.value; });
  }
  function reqStatus(r) {
    var st = r.status, res = r.result || {};
    if (st === 'done') return { cls: 'ok', txt: res.edition ? 'Delivered as ' + res.edition.replace(/^issue-/, 'Issue #').replace(/^spotlight-/, 'Spotlight #') : 'Done', ed: res.edition };
    if (st === 'running') return { cls: 'acc', txt: 'Being written' };
    if (st === 'declined') return { cls: 'bad', txt: 'Not used' };
    if (st === 'failed') return { cls: 'bad', txt: 'Didn’t start' };
    if (r.type === 'now') return { cls: 'warn', txt: freshWithin(r.createdAt, 30) ? 'Starting' : 'Not picked up' };
    return { cls: 'warn', txt: 'Waiting for the next edition' };
  }
  function reqRow(r) {
    var s = reqStatus(r), res = r.result || {};
    var title = r.type === 'now' ? (r.format === 'issue' ? 'Full issue' : 'Spotlight') + ' now · ' + (r.audience === 'all' ? 'you and friends' : 'just you') : 'For an upcoming edition';
    return '<div class="req"><div style="min-width:0"><div class="t">' + esc(r.text || title) + '</div><div class="s">' + (r.text ? esc(title) + ' · ' : '') + esc(ago(r.createdAt)) + (res.note ? ' · ' + esc(res.note) : r.note ? ' · ' + esc(r.note) : '') + '</div></div>' +
      '<div style="display:flex;flex-direction:column;align-items:flex-end;gap:6px"><span class="pill ' + s.cls + '">' + esc(s.txt) + '</span>' +
      (s.ed && S.byId.has(s.ed) ? '<button type="button" class="btn sm ghost" data-act="open" data-id="' + esc(s.ed) + '">Open</button>' : '') +
      (r.status === 'pending' && (r.type === 'next' || !freshWithin(r.createdAt, 30)) ? '<button type="button" class="btn sm ghost danger" data-act="cancelreq" data-id="' + esc(r.id) + '">Remove</button>' : '') + '</div></div>';
  }
  function paintNowList() {
    var el = $('#sch-nowlist', listBody); if (!el) return;
    var rows = S.requests.filter(function (r) { return r.type === 'now'; }).slice(0, 5);
    el.innerHTML = rows.map(reqRow).join('');
  }
  function paintNextList() {
    var el = $('#sch-nextlist', listBody); if (!el) return;
    var rows = S.requests.filter(function (r) { return r.type === 'next'; }).slice(0, 12);
    el.innerHTML = rows.map(reqRow).join('');
  }
  function paintPause() {
    var el = $('#sch-pause', listBody); if (!el) return;
    var sc = S.schedule || {}, paused = sc.pausedUntil && sc.pausedUntil > todayStr();
    var min = addDays(todayStr(), 1), max = addDays(todayStr(), 120);
    if (paused) el.innerHTML = '<div class="taskline"><span>Editions resume on <b style="color:var(--ink)">' + esc(F.dayLong.format(noonOf(sc.pausedUntil))) + '</b>.</span></div><div class="btn-row"><button type="button" class="btn" data-act="resume">Resume now</button></div>';
    else el.innerHTML = '<label class="field"><span>Resume on</span><input id="pauseDate" class="input" type="date" min="' + min + '" max="' + max + '" value="' + addDays(todayStr(), 7) + '"></label><div class="btn-row"><button type="button" class="btn" data-act="pause">Pause editions</button></div>';
  }
  function paintTask() {
    var el = $('#sch-task', listBody); if (!el) return;
    var t = S.task, h = '';
    if (!S.mcp) h = '<p class="note">Live task status and “Get it now” need the Claude app with this page’s connector access. Your schedule changes above still work.</p>';
    else if (t.state === 'ok') {
      var x = t.t, lr = x.last_run || {};
      h = '<div class="taskline"><span class="pill ' + (x.enabled ? 'ok' : 'bad') + '">' + (x.enabled ? 'On' : 'Off') + '</span>' +
        (x.next_run_at ? '<span>Next run ' + esc(dayStr(new Date(x.next_run_at)) + ', ' + F.time.format(new Date(x.next_run_at))) + '</span>' : '') +
        (lr.fired_at ? '<span>Last run ' + esc(dayStr(new Date(lr.fired_at)) + ', ' + F.time.format(new Date(lr.fired_at))) + (lr.status ? ' · ' + esc(String(lr.status).replace('ROUTINE_RUN_STATUS_', '').toLowerCase()) : '') + '</span>' : '') + '</div>' +
        (x.enabled ? '' : '<p class="note warn">The digest task is turned off in your scheduled tasks, so nothing will arrive until it’s turned back on.</p>') +
        '<p class="note">The task always starts on schedule; skips, delays and pauses are applied when it starts. Checked ' + esc(ago(new Date(t.at).toISOString())) + '.</p><div class="btn-row"><button type="button" class="btn sm ghost" data-act="task">Refresh</button></div>';
    } else if (t.state === 'loading') h = '<p class="note">Checking the digest task…</p>';
    else if (t.state === 'missing') h = '<p class="note warn">The ML Paper Digest task wasn’t found among your scheduled tasks.</p>';
    else if (t.state === 'error') h = '<p class="note warn">' + esc(t.msg) + '</p>' + (t.code === 'not_in_manifest' ? '<div class="btn-row"><button type="button" class="btn sm" data-act="perm">Open permissions</button></div>' : '<div class="btn-row"><button type="button" class="btn sm ghost" data-act="task">Try again</button></div>');
    else if (t.state === 'denied') h = '<p class="note">Task status is turned off for this page.</p><div class="btn-row"><button type="button" class="btn sm" data-act="perm">Open permissions</button></div>';
    else h = '<p class="note">See whether the digest task is on and when it last ran. The first check asks you to allow this page to use your scheduled tasks.</p><div class="btn-row"><button type="button" class="btn sm" data-act="task">Show task status</button></div>';
    el.innerHTML = h;
  }

  /* ---------------- reader ---------------- */
  var pushed = false, loadToken = 0, anchor = null, blocks = [], posTimer = 0;
  function setReadBar(e) {
    var lab = $('#readLabel');
    if (!e) { lab.innerHTML = '<b>Reader</b><span>Pick an edition</span>'; return; }
    lab.innerHTML = '<b>' + esc(edLabel(e)) + ' · ' + esc(fmtDay(e.date)) + '</b><span>' + esc(e.title) + '</span>';
  }
  function openEdition(id, o) {
    o = o || {};
    if (!S.byId.has(id)) { S.pending = { id: id, o: o }; return; }
    var e = S.byId.get(id), same = S.openId === id && edEl.dataset.id === id;
    S.openId = id; S.explicit = o.explicit !== false || (same && S.explicit);
    if (!o.fromHash && o.explicit !== false && location.hash.replace(/^#/, '') !== id) {
      if (o.replace && location.hash) { try { history.replaceState(null, '', '#' + id); } catch (err) { /* ignore */ } }
      else { pushed = true; try { location.hash = id; } catch (err) { pushed = false; } }
    }
    shell.classList.add('reading');
    setReadBar(e);
    if (same) { if (o.anchor) jump(o.anchor); render(); return; }
    loadInto(e, o); render();
  }
  function closeReader() {
    if (S.dual) return;
    if (pushed) { pushed = false; history.back(); return; }
    S.openId = null; shell.classList.remove('reading'); render();
    if (location.hash) { try { history.replaceState(null, '', location.pathname + location.search); } catch (err) { /* ignore */ } }
  }
  function onHash() {
    var h = location.hash.replace(/^#/, '');
    if (h && S.byId.has(h)) { if (S.openId !== h) openEdition(h, { explicit: true, fromHash: true }); }
    else if (!h) { pushed = false; if (!S.dual && S.openId) { S.openId = null; shell.classList.remove('reading'); render(); } }
  }
  var htmlCache = new Map();
  function fetchEdition(file) {
    if (htmlCache.has(file)) return Promise.resolve(htmlCache.get(file));
    return fetch(file).then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.text(); }).then(function (t) { htmlCache.set(file, t); return t; });
  }
  function loadInto(e, o) {
    var token = ++loadToken;
    edEl.dataset.id = '';
    edEl.innerHTML = '<div class="loadline">Opening ' + esc(edLabel(e)) + '…</div>';
    footEl.hidden = true; readScroll.scrollTop = 0; anchor = null; blocks = [];
    fetchEdition(e.file).then(function (html) {
      if (token !== loadToken) return;
      edEl.innerHTML = html; edEl.dataset.id = e.id;
      runScripts(edEl);
      enhance(edEl, e);
      renderFoot(e); footEl.hidden = false;
      blocks = $$('.wrap > :not(section):not(details):not(.quick):not(.quiz):not(.mcq):not(.tldr):not(.ul):not(.ol), .wrap > section > :not(details), .wrap details > :not(summary):not(.ul):not(.ol), .wrap details > summary, .wrap .quick > *, .wrap .tldr li, .wrap .ul > li, .wrap .ol > li, .wrap .quiz > :not(.ol), .wrap .mcq > :not(.mcq-q), .wrap .mcq-q', edEl);
      requestAnimationFrame(function () {
        if (token !== loadToken) return;
        if (o.anchor) jump(o.anchor); else restorePos(e.id);
        captureAnchor(); updateProgress();
      });
    }, function () {
      if (token !== loadToken) return;
      edEl.innerHTML = '<div class="loadline">This edition’s page didn’t load. Check your connection, then open it again.</div>';
    });
  }
  function runScripts(root) {
    $$('script', root).forEach(function (old) {
      var s = document.createElement('script');
      s.textContent = old.textContent;
      old.parentNode.replaceChild(s, old);
    });
  }
  function enhance(root, e) {
    var papers = e.papers || [];
    $$('section.deep, .quick', root).forEach(function (sec) {
      var h = sec.querySelector(sec.classList.contains('deep') ? 'h2.h2' : 'h3.h3');
      if (!h || h.classList.contains('has-save')) return;
      var a = sec.querySelector('.meta a[href]'), url = a ? a.getAttribute('href') : '', ax = arxivFrom(url);
      var title = h.textContent.replace(/^\s*\d+\.\s*/, '').trim();
      var p = papers.filter(function (x) { return (ax && x.arxiv === ax) || (url && x.url && x.url.replace(/\/$/, '') === url.replace(/\/$/, '')); })[0] ||
        papers.filter(function (x) { return normT(x.title) === normT(title) || normT(title).indexOf(normT(x.title)) === 0; })[0];
      if (!p) {
        var m = sec.querySelector('.meta'), slot = m ? (m.textContent.match(/\[(FRESH|ACCEPTED|FOUNDATIONAL)\]/) || [])[1] : '';
        p = { title: title, url: url, arxiv: ax, authors: '', slot: slot || '', field: m ? (m.textContent.split('·')[1] || '').trim() : '', venue: '', role: sec.classList.contains('deep') ? 'deep' : 'quick' };
      }
      var k = pkey(p);
      domPapers.set(k, Object.assign({}, p, { pid: k, edition: edRef(e) }));
      sec.dataset.pid = k;
      var span = document.createElement('span'); span.className = 'hs-t';
      while (h.firstChild) span.appendChild(h.firstChild);
      h.appendChild(span); h.classList.add('has-save');
      var b = document.createElement('button');
      b.type = 'button'; b.className = 'save-btn'; b.dataset.act = 'save'; b.dataset.pid = k;
      h.appendChild(b);
    });
    syncSaveButtons();
    var mcq = root.querySelector('.mcq');
    if (mcq) initMCQ(mcq, e);
    else { var oq = root.querySelector('.quiz'); if (oq) initOpenQuiz(oq, e); }
    $$('a[href^="http"]', root).forEach(function (x) { x.target = '_blank'; x.rel = 'noopener'; });
  }
  function syncSaveButtons() {
    $$('.save-btn', edEl).forEach(function (b) {
      var on = S.saved.has(b.dataset.pid);
      b.setAttribute('aria-pressed', on ? 'true' : 'false');
      b.setAttribute('aria-label', on ? 'Remove from Saved' : 'Save this paper');
      b.innerHTML = on ? ICON.bmOn : ICON.bm;
    });
  }
  function renderFoot(e) {
    var i = S.editions.indexOf(e), older = S.editions[i + 1], newer = S.editions[i - 1];
    footEl.innerHTML = '<div class="btn-row" id="readRow"></div><div class="nav">' +
      '<button type="button" data-act="open" data-replace="1" data-id="' + esc(older ? older.id : '') + '"' + (older ? '' : ' disabled') + '><small>Older</small><span>' + (older ? esc(edLabel(older) + ' · ' + older.title) : '') + '</span></button>' +
      '<button type="button" data-act="open" data-replace="1" data-id="' + esc(newer ? newer.id : '') + '"' + (newer ? '' : ' disabled') + '><small>Newer</small><span>' + (newer ? esc(edLabel(newer) + ' · ' + newer.title) : '') + '</span></button></div>';
    paintFootRead();
  }
  function paintFootRead() {
    var row = $('#readRow', footEl); if (!row || !S.openId) return;
    var r = isRead(S.openId);
    row.innerHTML = '<button type="button" class="btn' + (r ? ' ghost' : '') + '" data-act="read">' + (r ? 'Read · mark as unread' : 'Mark as read') + '</button>';
  }
  function markRead(id, val) {
    if (!S.db || !id) return;
    if (val === undefined) { if (isRead(id) || S.readMarked[id]) return; S.readMarked[id] = 1; val = true; }
    var d = { read: !!val, readAt: val ? nowIso() : null };
    S.reading.set(id, d); paintFootRead(); render();
    write('reading/' + id, 'set', d).catch(function () { });
  }
  function captureAnchor() {
    var top = readScroll.getBoundingClientRect().top;
    for (var i = 0; i < blocks.length; i++) {
      var r = blocks[i].getBoundingClientRect();
      if (r.height && r.bottom > top + 4) { anchor = { el: blocks[i], off: r.top - top }; return; }
    }
  }
  function restoreAnchor() {
    if (!anchor || !anchor.el.isConnected) return;
    var now = anchor.el.getBoundingClientRect().top - readScroll.getBoundingClientRect().top;
    readScroll.scrollTop += now - anchor.off;
  }
  function updateProgress() {
    var max = readScroll.scrollHeight - readScroll.clientHeight, f = max > 0 ? Math.min(1, readScroll.scrollTop / max) : 0;
    progI.style.transform = 'scaleX(' + f.toFixed(4) + ')';
    if (f > 0.93 && S.openId && edEl.dataset.id === S.openId) markRead(S.openId);
  }
  function savePos() {
    if (!S.openId || edEl.dataset.id !== S.openId) return;
    var h = readScroll.scrollHeight; if (!h) return;
    var all = ls.get('pos', {}); all[S.openId] = +(readScroll.scrollTop / h).toFixed(4); ls.set('pos', all);
  }
  function restorePos(id) { var all = ls.get('pos', {}), f = all[id]; readScroll.scrollTop = f ? f * readScroll.scrollHeight : 0; }
  function jump(a) {
    var el = null;
    if (a === 'quiz') el = $('.mcq, .quiz', edEl);
    else if (a.indexOf('p:') === 0) { var pid = a.slice(2); el = $$('[data-pid]', edEl).filter(function (x) { return x.dataset.pid === pid && x.tagName !== 'BUTTON'; })[0]; }
    else if (a.indexOf('h:') === 0) el = $$('.wrap > h2.h2, .wrap > section > h2.h2, .wrap h2.h2', edEl)[+a.slice(2)];
    if (!el) return;
    readScroll.scrollTop = el.getBoundingClientRect().top - readScroll.getBoundingClientRect().top + readScroll.scrollTop - 8;
  }
  function changeFs(d) {
    var steps = [15, 16, 17, 18, 19, 20, 22], i = steps.indexOf(S.fs); if (i < 0) i = 2;
    i = Math.max(0, Math.min(steps.length - 1, i + d));
    S.fs = steps[i]; ls.set('fs', S.fs);
    document.documentElement.style.setProperty('--ed-fs', S.fs + 'px');
    requestAnimationFrame(restoreAnchor);
    toast('Text size ' + S.fs);
  }

  /* ---------------- math → TeX (for prompts) ---------------- */
  var SPECIAL = { 0x1D53C: '\\mathbb{E}', 0x211D: '\\mathbb{R}', 0x2115: '\\mathbb{N}', 0x2124: '\\mathbb{Z}', 0x2119: '\\mathbb{P}', 0x221E: '\\infty' };
  var ACC = { '5E': '\\hat', '2C6': '\\hat', '7E': '\\tilde', '2DC': '\\tilde', 'AF': '\\bar', '2C9': '\\bar', '203E': '\\bar', '2192': '\\vec', '2D9': '\\dot', 'A8': '\\ddot' };
  function glyph(c) {
    var cp = parseInt(c, 16);
    if (cp >= 0xE000 && cp <= 0xF8FF) return '';
    if (SPECIAL[cp]) return SPECIAL[cp];
    var s = String.fromCodePoint(cp);
    try { s = s.normalize('NFKC'); } catch (e) { /* keep */ }
    return s;
  }
  function kids(g) { return Array.prototype.filter.call(g.children, function (c) { return c.hasAttribute && c.hasAttribute('data-mml-node'); }); }
  function glyphs(g) { return $$('use[data-c]', g).map(function (u) { return glyph(u.getAttribute('data-c')); }).join(''); }
  function br(s) { return s.length > 1 ? '{' + s + '}' : s; }
  function mml(g) {
    if (!g) return '';
    var t = g.getAttribute('data-mml-node'), k = kids(g), f = mml;
    switch (t) {
      case 'mi': case 'mn': case 'mtext': case 'mo': return glyphs(g);
      case 'mspace': return ' ';
      case 'msub': case 'munder': return f(k[0]) + '_' + br(f(k[1]));
      case 'msup': return f(k[0]) + '^' + br(f(k[1]));
      case 'msubsup': case 'munderover': return f(k[0]) + '_' + br(f(k[1])) + '^' + br(f(k[2]));
      case 'mover':
        var oc = k[1] ? $$('use[data-c]', k[1]).map(function (u) { return u.getAttribute('data-c').toUpperCase(); }) : [];
        if (oc.length === 1 && ACC[oc[0]]) return ACC[oc[0]] + '{' + f(k[0]) + '}';
        return f(k[0]) + '^' + br(f(k[1]));
      case 'mfrac': return '\\frac{' + f(k[0]) + '}{' + f(k[1]) + '}';
      case 'msqrt': return '\\sqrt{' + k.map(f).join('') + '}';
      case 'mroot': return '\\sqrt[' + f(k[1]) + ']{' + f(k[0]) + '}';
      case 'mtable': return k.map(f).join(' \\\\ ');
      case 'mtr': case 'mlabeledtr': return k.map(f).join(' & ');
      default: return k.length ? k.map(f).join('') : glyphs(g);
    }
  }
  function toText(node, skip) {
    var out = '';
    (function walk(n) {
      if (n.nodeType === 3) { out += n.nodeValue; return; }
      if (n.nodeType !== 1) return;
      var tag = n.tagName.toLowerCase();
      if (tag === 'mjx-container') {
        var tex = mml(n.querySelector('[data-mml-node="math"]')).replace(/\s+/g, ' ').trim();
        out += n.getAttribute('display') === 'true' ? '\n$$' + tex + '$$\n' : '$' + tex + '$';
        return;
      }
      if (/^(script|style|svg|button|textarea|figure|input)$/.test(tag)) return;
      if (skip && n.matches && n.matches(skip)) return;
      var block = /^(p|div|li|h[1-6]|section|details|summary|ul|ol|table|tr|header|br)$/.test(tag);
      if (block) out += '\n';
      if (tag === 'li') out += '- ';
      for (var c = n.firstChild; c; c = c.nextSibling) walk(c);
      if (block) out += '\n';
    })(node);
    return out.replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
  }

  /* ---------------- markdown + MathJax (for feedback) ---------------- */
  function md(src) {
    var math = [];
    src = String(src || '').replace(/\$\$[\s\S]+?\$\$|\\\[[\s\S]+?\\\]|\\\([\s\S]+?\\\)|\$(?!\s)[^$\n]+?\$/g, function (m) { math.push(m); return '\u0001' + (math.length - 1) + '\u0002'; });
    var lines = esc(src).split(/\r?\n/), out = '', list = null, para = [];
    function inl(s) {
      return s.replace(/`([^`]+)`/g, '<code>$1</code>').replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>')
        .replace(/(^|[\s(])\*([^*\s][^*]*?)\*(?=[\s).,;:!?]|$)/g, '$1<i>$2</i>')
        .replace(/\[([^\]]+)\]\((https?:[^)\s]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>');
    }
    function flushP() { if (para.length) { out += '<p>' + inl(para.join(' ')) + '</p>'; para = []; } }
    function flushL() { if (list) { out += '<' + list.t + '>' + list.items.map(function (x) { return '<li>' + inl(x) + '</li>'; }).join('') + '</' + list.t + '>'; list = null; } }
    lines.forEach(function (raw) {
      var l = raw.trim(), m;
      if (!l) { flushP(); flushL(); return; }
      if ((m = /^#{1,4}\s+(.*)$/.exec(l))) { flushP(); flushL(); out += '<p><b>' + inl(m[1]) + '</b></p>'; return; }
      if ((m = /^[-*•]\s+(.*)$/.exec(l))) { flushP(); if (!list || list.t !== 'ul') { flushL(); list = { t: 'ul', items: [] }; } list.items.push(m[1]); return; }
      if ((m = /^\d+[.)]\s+(.*)$/.exec(l))) { flushP(); if (!list || list.t !== 'ol') { flushL(); list = { t: 'ol', items: [] }; } list.items.push(m[1]); return; }
      if (list) { list.items[list.items.length - 1] += ' ' + l; return; }
      para.push(l);
    });
    flushP(); flushL();
    return out.replace(/\u0001(\d+)\u0002/g, function (_, i) { return esc(math[+i]); });
  }
  var mjP = null;
  function loadMathJax() {
    if (mjP) return mjP;
    mjP = new Promise(function (res, rej) {
      window.MathJax = { tex: { inlineMath: [['$', '$'], ['\\(', '\\)']], displayMath: [['$$', '$$'], ['\\[', '\\]']], processEscapes: true }, svg: { fontCache: 'local' }, options: { enableMenu: false }, startup: { typeset: false } };
      var s = document.createElement('script');
      s.src = MJ_SRC; s.async = true;
      s.onload = function () { var p = window.MathJax && window.MathJax.startup && window.MathJax.startup.promise; (p || Promise.resolve()).then(res, res); };
      s.onerror = function () { mjP = null; rej(new Error('mathjax')); };
      document.head.appendChild(s);
    });
    return mjP;
  }
  function typeset(el) {
    if (!/\$|\\\(|\\\[/.test(el.textContent)) return;
    loadMathJax().then(function () { if (window.MathJax && window.MathJax.typesetPromise) return window.MathJax.typesetPromise([el]); }).catch(function () { /* math stays as TeX source */ });
  }
  function sampleMsg(e) {
    var c = e && e.code;
    if (c === 'cancelled') return 'Stopped.';
    if (c === 'rate_limited') return 'Claude is busy, or you’ve reached a usage limit. Try again in a little while.';
    if (c === 'session_expired') return 'Sign in to Claude again, then retry.';
    if (c === 'not_granted' || c === 'sampling_disabled' || c === 'not_declared' || c === 'capability_disabled' || c === 'capability_removed') return 'This page isn’t allowed to ask Claude, so it can’t grade here. Allow it from the artifact’s permissions, or send your answers in the digest session.';
    if (c === 'prompt_too_large') return 'This quiz is too long to grade in one request.';
    if (c === 'invalid_json' || c === 'empty_completion' || c === 'refused') return 'Claude’s reply couldn’t be used. Try again.';
    return 'Grading was interrupted. Try again.';
  }
  function editionContext(e) {
    var w = $('.wrap', edEl); if (!w) return '';
    return toText(w, '.mcq, .quiz, .fig, .tldr').slice(0, 42000);
  }

  /* ---------------- quiz: tap-to-answer ---------------- */
  function initMCQ(box, e) {
    var id = box.getAttribute('data-quiz') || (e.quiz && e.quiz.id); if (!id) return;
    box.dataset.qid = id;
    var qs = $$('.mcq-q', box), scoreEl = $('.mcq-score', box), statusEl = $('.mcq-status', box), st = {};
    var fb = document.createElement('div'); fb.className = 'qfb'; box.appendChild(fb);
    function ans(q) { return q.getAttribute('data-answer'); }
    function apply(i, k) {
      var q = qs[i]; if (!q || st[i + 1]) return; st[i + 1] = k;
      var a = ans(q);
      $$('.mcq-opt', q).forEach(function (b) {
        var kk = b.getAttribute('data-k'); b.disabled = true; b.setAttribute('aria-pressed', kk === k ? 'true' : 'false');
        if (kk === a) b.classList.add('is-right'); else if (kk === k) b.classList.add('is-wrong');
      });
      var v = $('.mcq-verdict', q); if (v) { v.textContent = k === a ? 'Correct.' : 'Not quite. The answer is ' + a + '.'; v.className = 'mcq-verdict ' + (k === a ? 'ok' : 'bad'); }
      var w = $('.mcq-why', q); if (w) w.hidden = false;
    }
    function tally() { var n = 0, c = 0; qs.forEach(function (q, i) { var k = st[i + 1]; if (k) { n++; if (k === ans(q)) c++; } }); return { n: n, c: c }; }
    function payload() {
      var t = tally(), answers = {}, correct = {}, wrong = [];
      qs.forEach(function (q, i) { var k = st[i + 1]; if (!k) return; var ok = k === ans(q); answers[String(i + 1)] = k; correct[String(i + 1)] = ok; if (!ok) wrong.push(q.getAttribute('data-concept') || ('Q' + (i + 1))); });
      return { quiz: id, type: 'mcq', answers: answers, correct: correct, answered: t.n, score: t.c, total: qs.length, done: t.n === qs.length, wrongConcepts: wrong, updatedAt: nowIso() };
    }
    function paint() {
      var t = tally();
      if (scoreEl) scoreEl.textContent = t.n + ' of ' + qs.length + ' answered · ' + t.c + ' correct';
      if (statusEl && !statusEl.dataset.err) statusEl.textContent = !S.db ? 'Answers can’t be saved in this view.' : t.n === qs.length ? 'All answers saved.' : t.n ? 'Saved as you go.' : 'Your answers save as you tap.';
      var d = S.quiz.get(id) || {}, h = '';
      if (t.n === qs.length) {
        var wrong = qs.length - t.c;
        if (d.feedback) h = '<h3 class="h3">' + (d.feedbackBy === 'session' ? 'Notes from your digest session' : 'Claude on your misses') + '</h3><div class="fb md">' + md(d.feedback) + '</div>';
        else if (wrong && S.sample) h = '<div class="qbar"><button type="button" class="btn" data-q="explain">Explain my misses</button><span class="qstat" aria-live="polite"></span></div>';
        else if (!wrong) h = '<p class="qsum">All ' + qs.length + ' correct.</p>';
      }
      if (fb.dataset.h !== h) { fb.dataset.h = h; fb.innerHTML = h; typeset(fb); }
    }
    function save() {
      if (!S.db) return;
      var exists = S.quiz.has(id), data = payload();
      S.quiz.set(id, Object.assign({}, S.quiz.get(id) || {}, data));
      write('quiz/' + id, exists ? 'update' : 'set', data).then(function () { delete statusEl.dataset.err; paint(); render(); }, function (err) {
        statusEl.dataset.err = '1'; statusEl.textContent = 'Couldn’t save (' + ((err && err.code) || 'error') + '). Your answers still show here.';
      });
    }
    qs.forEach(function (q, i) {
      $$('.mcq-opt', q).forEach(function (b) {
        b.setAttribute('aria-pressed', 'false');
        b.addEventListener('click', function () { if (st[i + 1]) return; apply(i, b.getAttribute('data-k')); paint(); save(); });
      });
    });
    fb.addEventListener('click', function (ev) {
      var b = ev.target.closest('[data-q="explain"]'); if (!b || !S.sample) return;
      var stat = $('.qstat', fb); b.disabled = true; stat.textContent = 'Thinking… usually under a minute.';
      var misses = [];
      qs.forEach(function (q, i) {
        var k = st[i + 1]; if (!k || k === ans(q)) return;
        var opts = $$('.mcq-opt', q).map(function (o) { return o.getAttribute('data-k') + ') ' + toText($('span:last-child', o)); }).join('\n');
        misses.push('Question ' + (i + 1) + ': ' + toText($('.mcq-stem', q)).replace(/^\d+/, '') + '\nOptions:\n' + opts + '\nOfir chose ' + k + '; the correct answer is ' + ans(q) + '.\nThe page’s explanation: ' + toText($('.mcq-why', q)).replace(/^Why:\s*/, ''));
      });
      var prompt = 'Ofir, a strong ML master’s student, missed these multiple-choice questions in his ML Paper Digest (' + edLabel(e) + ', “' + e.title + '”). For each miss: name the misconception behind the option he chose, then explain the correct reasoning — intuition first, then the key math in LaTeX ($…$ inline, $$…$$ display) with every symbol defined. Keep each miss under 170 words. Use short Markdown paragraphs; start each with a bold “Q<n>”. No preamble, no praise.\n\nThe edition, for reference:\n<<<\n' + editionContext(e) + '\n>>>\n\n' + misses.join('\n\n');
      S.sample(prompt, { modelTier: 'default' }).then(function (r) {
        var text = r.text.trim(); S.quiz.set(id, Object.assign({}, S.quiz.get(id) || {}, { feedback: text, feedbackBy: 'app' }));
        paint();
        write('quiz/' + id, 'update', { feedback: text, feedbackBy: 'app', feedbackAt: nowIso() }).catch(function () { toast('The explanation shows here but wasn’t saved.'); });
      }, function (err) { b.disabled = false; stat.textContent = sampleMsg(err); });
    });
    box._sync = function () { var d = S.quiz.get(id); if (d && d.answers) Object.keys(d.answers).forEach(function (k) { apply(+k - 1, d.answers[k]); }); paint(); };
    box._sync();
  }

  /* ---------------- quiz: written answers (Issues #1–#5) ---------------- */
  function initOpenQuiz(box, e) {
    var id = (e.quiz && e.quiz.id) || ('q' + e.n); box.dataset.qid = id;
    var items = $$('li.qi', box), chal = $('details.deeper', box), end = $('.end', box);
    if (end) end.parentNode.removeChild(end);
    var latest = latestQuizEd(), isLatest = latest && latest.id === e.id;
    var head = $('h2', box), note = document.createElement('p'); note.className = 'qnote';
    note.textContent = isLatest ? 'Write your answers below, then ask for feedback. Claude grades each one 0–2 and explains anything you missed, usually within two minutes.' : 'This quiz has closed, but you can still answer it for practice. Claude grades it here.';
    if (head) head.parentNode.insertBefore(note, head.nextSibling);
    var sum = document.createElement('div'); sum.className = 'qsum-wrap'; note.parentNode.insertBefore(sum, note.nextSibling);
    var fields = [];
    function addField(host, key, label) {
      var wrap = document.createElement('div'); wrap.className = 'oq';
      var ta = document.createElement('textarea'); ta.id = 'oq-' + id + '-' + key; ta.setAttribute('aria-label', label); ta.placeholder = 'Your answer…';
      var sc = document.createElement('div'); sc.className = 'oq-score'; sc.hidden = true;
      var fbx = document.createElement('div'); fbx.className = 'fb md'; fbx.hidden = true;
      wrap.appendChild(ta); wrap.appendChild(sc); wrap.appendChild(fbx); host.appendChild(wrap);
      fields.push({ key: key, ta: ta, sc: sc, fb: fbx, host: host });
      ta.addEventListener('input', saveDraft);
    }
    items.forEach(function (li, i) { addField(li, String(i + 1), 'Your answer to question ' + (i + 1)); });
    if (chal) addField(chal, 'challenge', 'Your answer to the challenge question');
    var bar = document.createElement('div'); bar.className = 'qbar';
    bar.innerHTML = '<button type="button" class="btn primary" data-q="grade">Get feedback</button><button type="button" class="btn ghost" data-q="stop" hidden>Stop</button><span class="qstat" aria-live="polite"></span>';
    box.appendChild(bar);
    var gradeBtn = $('[data-q="grade"]', bar), stopBtn = $('[data-q="stop"]', bar), stat = $('.qstat', bar), ctl = null, editing = false;
    if (!S.sample) { stat.textContent = 'Grading needs Claude, which this view can’t reach yet.'; }
    var dt = 0;
    function saveDraft() { clearTimeout(dt); dt = setTimeout(function () { var o = {}; fields.forEach(function (f) { o[f.key] = f.ta.value; }); ls.set('draft.' + id, o); }, 400); }
    function fillDraft() { var o = ls.get('draft.' + id, null); if (o) fields.forEach(function (f) { if (o[f.key] != null && !f.ta.value) f.ta.value = o[f.key]; }); }
    function show(d) {
      var graded = d && d.done && d.type === 'open' && !editing;
      fields.forEach(function (f) {
        if (d && d.answersText && d.answersText[f.key] != null && (graded || !f.ta.value)) f.ta.value = d.answersText[f.key];
        f.ta.readOnly = !!graded;
        var s = graded ? (f.key === 'challenge' ? d.challengeScore : d.scores && d.scores[f.key]) : null;
        if (graded && s != null) { f.sc.hidden = false; f.sc.className = 'oq-score s' + s; f.sc.textContent = (f.key === 'challenge' ? 'Challenge: ' : '') + s + ' / 2'; } else f.sc.hidden = true;
        var txt = graded ? (f.key === 'challenge' ? d.challengeFeedback : d.feedbackItems && d.feedbackItems[f.key]) : '';
        if (txt) { if (f.fb.dataset.t !== txt) { f.fb.dataset.t = txt; f.fb.innerHTML = md(txt); typeset(f.fb); } f.fb.hidden = false; } else f.fb.hidden = true;
      });
      if (graded) {
        sum.innerHTML = '<p class="qsum">Scored ' + d.score + ' of ' + d.total + (d.challengeScore != null ? ', plus ' + d.challengeScore + '/2 on the challenge' : '') + '.</p>' + (d.summary ? '<p class="qnote">' + esc(d.summary) + '</p>' : '');
        gradeBtn.textContent = 'Edit and regrade';
      } else { sum.innerHTML = ''; gradeBtn.textContent = 'Get feedback'; }
    }
    function busy(b) { gradeBtn.disabled = b; stopBtn.hidden = !b; fields.forEach(function (f) { f.ta.readOnly = b; }); }
    bar.addEventListener('click', function (ev) {
      var b = ev.target.closest('[data-q]'); if (!b) return;
      if (b.dataset.q === 'stop') { if (ctl) ctl.abort(); return; }
      var d = S.quiz.get(id);
      if (d && d.done && d.type === 'open' && !editing) { editing = true; show(d); fields[0] && fields[0].ta.focus(); stat.textContent = 'Edit your answers, then tap Get feedback.'; gradeBtn.textContent = 'Get feedback'; return; }
      grade();
    });
    function grade() {
      if (!S.sample) { stat.textContent = 'Grading needs Claude, which this view can’t reach. Open the Digest Desk in the Claude app.'; return; }
      var answers = {}, n = 0, qn = 0;
      fields.forEach(function (f) { var v = f.ta.value.trim(); answers[f.key] = v; if (f.key !== 'challenge') { qn++; if (v) n++; } });
      if (!n) { stat.textContent = 'Write at least one answer first.'; return; }
      var qtext = fields.map(function (f) {
        var t = f.key === 'challenge' ? toText($('.p', chal) || chal, 'summary') : toText(f.host, '.oq');
        return (f.key === 'challenge' ? 'Challenge (optional)' : 'Question ' + f.key) + ': ' + t;
      }).join('\n\n');
      var atext = fields.map(function (f) { return (f.key === 'challenge' ? 'Challenge' : 'Answer ' + f.key) + ': ' + (answers[f.key] || '(not answered)'); }).join('\n\n');
      var keys = fields.filter(function (f) { return f.key !== 'challenge'; }).map(function (f) { return '"' + f.key + '": 0-2'; }).join(', ');
      var prompt = 'You are grading Ofir’s written answers to the quiz in his ML Paper Digest (' + edLabel(e) + ', “' + e.title + '”). He is a strong ML master’s student in deep-learning theory.\n' +
        'Be rigorous and honest; do not inflate. Score each answer 0–2: 0 = wrong or missing, 1 = partial, 2 = solid. Grade the optional challenge only if he answered it (0–2, a bonus outside the total; null if unanswered).\n' +
        'For each answer below 2: name the exact misconception or gap, then give the correct reasoning — intuition first, then the math in LaTeX ($…$ inline, $$…$$ display) with every symbol defined — in under 170 words. For a 2, one short sentence on what was right; no flattery.\n' +
        'Reply with only JSON of this shape: {"scores": {' + keys + '}, "challenge": 0-2 or null, "feedback": {"1": "markdown", …}, "challengeFeedback": "markdown or empty", "summary": "one plain sentence overall", "wrongConcepts": ["short name of each concept he got wrong or only partly right"]}\n\n' +
        'The edition, for reference:\n<<<\n' + editionContext(e) + '\n>>>\n\n' + qtext + '\n\nOfir’s answers:\n' + atext;
      ctl = new AbortController(); busy(true); stat.textContent = 'Grading… usually 30–90 seconds.';
      S.sample.json(prompt, { modelTier: 'complex', signal: ctl.signal }).then(function (r) {
        r = r || {};
        var scores = {}, score = 0, items2 = {}, wrong = Array.isArray(r.wrongConcepts) ? r.wrongConcepts.map(String).slice(0, 8) : [];
        fields.forEach(function (f) {
          if (f.key === 'challenge') return;
          var v = Math.max(0, Math.min(2, Math.round(Number((r.scores || {})[f.key]) || 0)));
          scores[f.key] = v; score += v; items2[f.key] = String((r.feedback || {})[f.key] || '');
        });
        var ch = r.challenge == null || !answers.challenge ? null : Math.max(0, Math.min(2, Math.round(Number(r.challenge) || 0)));
        var combined = fields.filter(function (f) { return f.key !== 'challenge'; }).map(function (f) { return '**Q' + f.key + ' — ' + scores[f.key] + '/2.** ' + items2[f.key]; }).join('\n\n') + (ch != null && r.challengeFeedback ? '\n\n**Challenge — ' + ch + '/2.** ' + r.challengeFeedback : '');
        var doc = { quiz: id, type: 'open', answersText: answers, scores: scores, challengeScore: ch, answered: n, score: score, total: 2 * qn, done: true, wrongConcepts: wrong,
          feedbackItems: items2, challengeFeedback: ch != null ? String(r.challengeFeedback || '') : '', summary: String(r.summary || ''), feedback: combined, feedbackBy: 'app', gradedAt: nowIso(), updatedAt: nowIso() };
        editing = false; S.quiz.set(id, doc); show(doc); stat.textContent = '';
        ls.del('draft.' + id);
        write('quiz/' + id, 'set', doc).then(function () { render(); }, function (err) { stat.textContent = dbError(err) + ' The feedback still shows here.'; });
      }, function (err) { stat.textContent = sampleMsg(err); }).then(function () { busy(false); ctl = null; var d = S.quiz.get(id); if (d && d.done && !editing) fields.forEach(function (f) { f.ta.readOnly = true; }); });
    }
    fillDraft();
    box._sync = function () { if (!ctl) show(S.quiz.get(id)); };
    box._sync();
  }
  function syncQuiz() { var b = $('[data-qid]', edEl); if (b && b._sync) b._sync(); }

  /* ---------------- sheets & toast ---------------- */
  var lastFocus = null, toastT = 0;
  function openSheet(html) {
    lastFocus = document.activeElement;
    sheetBody.innerHTML = html; scrim.hidden = false; sheet.hidden = false;
    requestAnimationFrame(function () { scrim.classList.add('open'); sheet.classList.add('open'); var f = $('button, a[href], input, textarea', sheetBody); if (f) f.focus({ preventScroll: true }); });
  }
  function closeSheet() {
    if (sheet.hidden) return;
    scrim.classList.remove('open'); sheet.classList.remove('open');
    setTimeout(function () { scrim.hidden = true; sheet.hidden = true; sheetBody.innerHTML = ''; }, 260);
    if (lastFocus && lastFocus.focus) lastFocus.focus({ preventScroll: true });
  }
  function toast(msg) {
    toastEl.textContent = msg; toastEl.classList.add('show');
    clearTimeout(toastT); toastT = setTimeout(function () { toastEl.classList.remove('show'); }, 2200);
  }
  function copyText(text, label) {
    var p;
    try { p = navigator.clipboard && navigator.clipboard.writeText(text); } catch (e) { p = null; }
    if (p && p.then) p.then(function () { toast((label || 'Copied') + ''); }, function () { copyFallback(text); });
    else copyFallback(text);
  }
  function copyFallback(text) {
    openSheet('<div class="sheet-grip"></div><h2>Copy this</h2><p class="sub">Your browser blocked copying from the page. Select the text below and copy it.</p><textarea class="input" rows="4" readonly id="cpy">' + esc(text) + '</textarea><div class="btn-row"><button type="button" class="btn" data-act="sheet-close">Done</button></div>');
    var t = $('#cpy', sheetBody); if (t) { t.focus(); t.select(); }
  }
  function zoteroSheet(pid) {
    var p = Object.assign({}, findPaper(pid) || {}, S.saved.get(pid) || {}), ax = p.arxiv, doi = ax ? '10.48550/arXiv.' + ax : '';
    var inZ = !!(S.saved.get(pid) || {}).zotero;
    var rows = ax ? '<div class="copyrow"><div><div class="k">arXiv ID</div><div class="v">arXiv:' + esc(ax) + '</div></div><button type="button" class="btn sm" data-act="copy" data-text="arXiv:' + esc(ax) + '">Copy</button></div>' +
      '<div class="copyrow"><div><div class="k">DOI</div><div class="v">' + esc(doi) + '</div></div><button type="button" class="btn sm" data-act="copy" data-text="' + esc(doi) + '">Copy</button></div>'
      : '<div class="copyrow"><div><div class="k">Link</div><div class="v">' + esc(p.url || '') + '</div></div><button type="button" class="btn sm" data-act="copy" data-text="' + esc(p.url || '') + '">Copy</button></div>';
    openSheet('<div class="sheet-grip"></div><h2>Add to Zotero</h2><p class="sub">' + esc(p.title || '') + '</p>' +
      '<ol class="steps">' + (ax ? '<li>Copy the arXiv ID (or the DOI).</li><li>In the Zotero app, tap <b>+</b>, then <b>Add by identifier</b>, and paste.</li>' : '<li>Open the page below.</li><li>Share it from your browser to Zotero.</li>') + '</ol>' + rows +
      '<p class="note">' + (ax ? 'Or open the paper and share it from your browser to Zotero.' : 'This one has no arXiv ID, so saving the web page is the way in.') + '</p>' +
      '<div class="btn-row">' + (p.url ? '<a class="btn" href="' + esc(p.url) + '" target="_blank" rel="noopener">Open the paper ↗</a>' : '') +
      '<button type="button" class="btn ' + (inZ ? 'ghost' : 'primary') + '" data-act="zmark" data-pid="' + esc(pid) + '" data-v="' + (inZ ? '0' : '1') + '">' + (inZ ? 'Mark as not in Zotero' : 'Mark as added') + '</button></div>');
  }
  function zoteroBatch() {
    var list = Array.from(S.saved.values()).filter(function (d) { return !d.zotero; });
    var ids = list.map(function (d) { return d.arxiv ? 'arXiv:' + d.arxiv : (d.url || ''); }).filter(Boolean);
    if (!ids.length) return;
    copyText(ids.join('\n'), 'Copied ' + plural(ids.length, 'identifier'));
    openSheet('<div class="sheet-grip"></div><h2>' + plural(ids.length, 'identifier') + ' copied</h2><p class="sub">One per line. In Zotero, tap <b>+</b>, then <b>Add by identifier</b>, and paste them all. On a computer, Zotero’s “Add Item by Identifier” takes the same list.</p>' +
      '<textarea class="input" rows="' + Math.min(6, ids.length + 1) + '" readonly>' + esc(ids.join('\n')) + '</textarea>' +
      '<div class="btn-row"><button type="button" class="btn primary" data-act="zmarkall">Mark ' + (ids.length === 1 ? 'it' : 'all ' + ids.length) + ' as added</button><button type="button" class="btn ghost" data-act="sheet-close">Not yet</button></div>');
  }
  function setZotero(pid, v) {
    var d = S.saved.get(pid);
    if (!d) { toggleSave(pid); d = S.saved.get(pid); if (!d) return; }
    var upd = { zotero: !!v, zoteroAt: v ? nowIso() : null };
    S.saved.set(pid, Object.assign({}, d, upd)); render();
    write('saved/' + pid, 'update', upd).catch(function (err) { toast(dbError(err)); });
  }
  function outlineSheet() {
    var hs = $$('.wrap h2.h2', edEl);
    if (!hs.length) return;
    openSheet('<div class="sheet-grip"></div><h2>In this edition</h2><nav class="outline">' + hs.map(function (h, i) {
      var sec = h.closest('section.deep'), t = (h.querySelector('.hs-t') || h).textContent.trim();
      var kind = sec ? 'Deep dive' : /quiz|understanding/i.test(t) ? 'Quiz' : 'Section';
      return '<a href="#" data-act="jump" data-a="h:' + i + '"><small>' + kind + '</small>' + esc(t) + '</a>';
    }).join('') + '</nav>');
  }
  function delaySheet(date, nextAt) {
    var at = zoned.apply(null, date.split('-').map(Number).concat([7, 46])).getTime();
    var limit = nextAt ? +nextAt - 60 * 60000 : at + 3 * 864e5;
    var opts = [
      ['Three hours later', at + 3 * 3600000],
      ['That evening', localToDate(date + 'T19:46').getTime()],
      ['The next morning', localToDate(addDays(date, 1) + 'T07:46').getTime()],
      ['Two days later', localToDate(addDays(date, 2) + 'T07:46').getTime()]
    ].filter(function (o) { return o[1] > Date.now() + 10 * 60000 && o[1] < limit; });
    var min = dateToLocal(new Date(Math.max(at + 15 * 60000, Date.now() + 15 * 60000))), max = dateToLocal(new Date(limit));
    openSheet('<div class="sheet-grip"></div><h2>Delay the ' + esc(fmtDay(date)) + ' edition</h2><p class="sub">It will be written and sent at the new time, Tel Aviv time.</p>' +
      opts.map(function (o) { var v = dateToLocal(new Date(o[1])); return '<button type="button" class="opt" data-act="delayto" data-d="' + date + '" data-v="' + v + '"><span>' + o[0] + '</span><small>' + esc(fmtLocal(v)) + '</small></button>'; }).join('') +
      '<label class="field"><span>Or pick a time</span><input id="delayAt" class="input" type="datetime-local" min="' + min + '" max="' + max + '" value="' + (opts[0] ? dateToLocal(new Date(opts[0][1])) : min) + '"></label>' +
      '<div class="btn-row"><button type="button" class="btn primary" data-act="delaypick" data-d="' + date + '">Delay to this time</button><button type="button" class="btn ghost" data-act="sheet-close">Cancel</button></div>' +
      '<p class="note">Delays must end at least an hour before the next edition.</p>');
  }

  /* ---------------- schedule & requests: actions ---------------- */
  function setSchedule(mut, msg) {
    if (!S.db) { toast('This view can’t change the schedule.'); return; }
    var cur = S.schedule || {}, today = todayStr(), cutoff = addDays(today, -7);
    var next = { skips: (cur.skips || []).filter(function (d) { return d >= cutoff; }), delays: {}, pausedUntil: cur.pausedUntil && cur.pausedUntil > today ? cur.pausedUntil : null };
    Object.keys(cur.delays || {}).forEach(function (k) { if (k >= cutoff) next.delays[k] = cur.delays[k]; });
    mut(next); next.updatedAt = nowIso();
    S.schedule = next; render();
    write('control/schedule', 'set', next).then(function () { if (msg) toast(msg); }, function (err) { toast(dbError(err)); });
  }
  function mcpMsg(e, isWrite) {
    var c = e && e.code;
    if (c === 'needs_reauth') return 'Reconnect Claude Code Remote in claude.ai Settings → Connectors, then try again.';
    if (c === 'server_not_connected' || c === 'selection_required' || c === 'server_not_found') return 'Your scheduled tasks aren’t reachable from this page. Open the Digest Desk in the Claude app and try again.';
    if (c === 'not_in_manifest') return 'Access to your scheduled tasks is turned off for this page. Turn it on in the artifact’s permissions.';
    if (c === 'approval_required') return 'This needs your approval. Tap again and allow it when Claude asks.';
    if (c === 'blocked_by_policy') return 'Your organization’s policy blocks this.';
    if (c === 'not_granted' || c === 'capability_disabled' || c === 'capability_removed') return 'This view can’t reach your scheduled tasks. Open the Digest Desk in the Claude app.';
    if (c === 'tool_error') return 'The scheduled-task service refused: ' + String(e.message || '').slice(0, 160);
    if (isWrite && (c === 'server_unavailable' || c === 'upstream_error' || c === 'cancelled')) return 'Couldn’t confirm the run started. If nothing shows up as being written within 10 minutes, try again.';
    return 'The scheduled-task service didn’t answer. Try again in a moment.';
  }
  function firstJson(s) {
    var i = s.indexOf('{'); if (i < 0) return null;
    var d = 0, inS = false, bs = false;
    for (var j = i; j < s.length; j++) {
      var c = s[j];
      if (inS) { if (bs) bs = false; else if (c === '\\') bs = true; else if (c === '"') inS = false; continue; }
      if (c === '"') inS = true; else if (c === '{') d++; else if (c === '}') { d--; if (!d) { try { return JSON.parse(s.slice(i, j + 1)); } catch (e) { return null; } } }
    }
    return null;
  }
  function payloadOf(r) { var p = r && r.payload; if (typeof p === 'string') p = firstJson(p); return p || null; }
  function taskOnOpen() {
    if (!S.mcp || S.task.state === 'ok' || S.task.state === 'loading') return;
    permState().then(function (st) {
      if (st === 'granted') loadTask();
      else if (st === 'denied') { S.task = { state: 'denied' }; paintTask(); }
    });
  }
  function permState() {
    if (!window.claude || !window.claude.use) return Promise.resolve('unavailable');
    return window.claude.use('permissions').then(function (p) { return p ? p.state('mcp:' + MCP) : 'unavailable'; }).catch(function () { return 'unavailable'; });
  }
  function loadTask() {
    if (!S.mcp) return;
    S.task = { state: 'loading' }; paintTask();
    S.mcp.callTool(MCP, 'list_triggers', { recurring: true, limit: 20 }, { cache: false }).then(function (r) {
      var data = payloadOf(r), list = (data && data.data) || [], t = list.filter(function (x) { return x.id === TASK_ID; })[0];
      S.task = t ? { state: 'ok', t: t, at: Date.now() } : { state: 'missing' };
    }, function (err) { S.task = { state: 'error', msg: mcpMsg(err, false), code: err && err.code }; }).then(paintTask);
  }
  function requestNow() {
    var f = S.form;
    if (!S.db) { f.msg = 'This view can’t save requests.'; f.msgWarn = true; paintNowForm(); return; }
    var rid = 'r' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
    var doc = { type: 'now', format: f.format, audience: f.audience, text: (f.text || '').trim(), status: 'pending', createdAt: nowIso(), source: 'app' };
    f.busy = true; f.msg = ''; paintNowForm();
    write('requests/' + rid, 'set', doc).then(function () {
      if (!S.mcp) {
        f.busy = false; f.confirm = false; f.msg = 'Saved, but this view can’t start the task. Open the Digest Desk in the Claude app to start it now.'; f.msgWarn = true; paintNowForm();
        return write('requests/' + rid, 'update', { status: 'failed', note: 'Couldn’t start from this view' }).catch(function () { });
      }
      return S.mcp.callTool(MCP, 'fire_trigger', { trigger_id: TASK_ID, text: 'On-demand request ' + rid + ' from the Digest Desk app.' }).then(function () {
        f.busy = false; f.confirm = false; f.text = ''; f.msg = 'Started. Watch for it here; it usually arrives in 15–25 minutes.'; f.msgWarn = false; paintNowForm();
        write('requests/' + rid, 'update', { firedAt: nowIso() }).catch(function () { });
      }, function (err) {
        var amb = err && (err.code === 'server_unavailable' || err.code === 'upstream_error' || err.code === 'cancelled');
        f.busy = false; f.confirm = false; f.msg = mcpMsg(err, true); f.msgWarn = true; paintNowForm();
        if (!amb) write('requests/' + rid, 'update', { status: 'failed', note: 'Didn’t start: ' + ((err && err.code) || 'error') }).catch(function () { });
      });
    }, function (err) { f.busy = false; f.msg = dbError(err); f.msgWarn = true; paintNowForm(); });
  }
  function addNext() {
    var t = (S.form.next || '').trim();
    if (!t) { toast('Write your request first.'); return; }
    if (!S.db) { toast('This view can’t save requests.'); return; }
    var rid = 'n' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
    write('requests/' + rid, 'set', { type: 'next', text: t, status: 'pending', createdAt: nowIso(), source: 'app' }).then(function () {
      S.form.next = ''; var nt = $('#nextText', listBody); if (nt) nt.value = ''; toast('Request added');
    }, function (err) { toast(dbError(err)); });
  }
  function toggleSave(pid) {
    if (!S.db) { toast('This view can’t save papers.'); return; }
    if (S.saved.has(pid)) {
      S.saved.delete(pid); syncSaveButtons(); render();
      write('saved/' + pid, 'delete').then(function () { toast('Removed from Saved'); }, function (err) { toast(dbError(err)); });
      return;
    }
    var p = findPaper(pid) || {};
    var doc = { pid: pid, title: p.title || '', authors: p.authors || '', lab: p.lab || '', url: p.url || '', arxiv: p.arxiv || '', slot: p.slot || '', field: p.field || '', venue: p.venue || '', role: p.role || '', edition: p.edition || null, savedAt: nowIso(), zotero: false, zoteroAt: null };
    S.saved.set(pid, doc); syncSaveButtons(); render();
    write('saved/' + pid, 'set', doc).then(function () { toast('Saved'); }, function (err) { toast(dbError(err)); });
  }

  /* ---------------- events ---------------- */
  function onClick(ev) {
    var el = ev.target.closest('[data-act]'); if (!el) return;
    var a = el.dataset.act, d = el.dataset.d;
    switch (a) {
      case 'tab': setTab(el.dataset.tab); break;
      case 'open': if (el.dataset.id) openEdition(el.dataset.id, { explicit: true, replace: el.dataset.replace === '1' }); break;
      case 'openq': openEdition(el.dataset.id, { explicit: true, anchor: 'quiz' }); break;
      case 'openp': if (el.dataset.ed) openEdition(el.dataset.ed, { explicit: true, anchor: 'p:' + el.dataset.pid }); break;
      case 'save': toggleSave(el.dataset.pid); break;
      case 'zotero': zoteroSheet(el.dataset.pid); break;
      case 'zmark': setZotero(el.dataset.pid, el.dataset.v !== '0'); closeSheet(); toast(el.dataset.v !== '0' ? 'Marked as in Zotero' : 'Marked as not in Zotero'); break;
      case 'zmarkall': Array.from(S.saved.values()).filter(function (x) { return !x.zotero; }).forEach(function (x) { setZotero(x.pid, true); }); closeSheet(); toast('Marked as in Zotero'); break;
      case 'zbatch': zoteroBatch(); break;
      case 'copy': copyText(el.dataset.text); break;
      case 'sheet-close': closeSheet(); break;
      case 'back': closeReader(); break;
      case 'fs': changeFs(+el.dataset.d); break;
      case 'outline': outlineSheet(); break;
      case 'jump': ev.preventDefault(); closeSheet(); jump(el.dataset.a); break;
      case 'read': markRead(S.openId, !isRead(S.openId)); break;
      case 'edf': S.edFilter = el.dataset.v; ls.set('edFilter', S.edFilter); renderBody(); break;
      case 'ppv': S.ppView = el.dataset.v; ls.set('ppView', S.ppView); S.ppField = 'all'; renderBody(); listBody.scrollTop = 0; break;
      case 'ppf': S.ppField = S.ppField === el.dataset.v ? 'all' : el.dataset.v; renderBody(); break;
      case 'skip': setSchedule(function (n) { if (n.skips.indexOf(d) < 0) n.skips.push(d); delete n.delays[d]; }, 'The ' + fmtDay(d) + ' edition is skipped'); break;
      case 'unskip': setSchedule(function (n) { n.skips = n.skips.filter(function (x) { return x !== d; }); }, 'Back on the schedule'); break;
      case 'delay': delaySheet(d, el.dataset.next); break;
      case 'delayto': setSchedule(function (n) { n.delays[d] = el.dataset.v; n.skips = n.skips.filter(function (x) { return x !== d; }); }, 'Delayed to ' + fmtLocal(el.dataset.v)); closeSheet(); break;
      case 'delaypick':
        var inp = $('#delayAt', sheetBody), v = inp && inp.value;
        if (!v) { toast('Pick a time first'); break; }
        if ((inp.min && v < inp.min) || (inp.max && v > inp.max)) { toast('Pick a time between ' + fmtLocal(inp.min) + ' and ' + fmtLocal(inp.max)); break; }
        setSchedule(function (n) { n.delays[d] = v; n.skips = n.skips.filter(function (x) { return x !== d; }); }, 'Delayed to ' + fmtLocal(v)); closeSheet(); break;
      case 'undelay': setSchedule(function (n) { delete n.delays[d]; }, 'Back to 07:46'); break;
      case 'pause':
        var pd = $('#pauseDate', listBody), pv = pd && pd.value;
        if (!pv || pv <= todayStr()) { toast('Pick a date after today'); break; }
        setSchedule(function (n) { n.pausedUntil = pv; }, 'Paused until ' + fmtDay(pv)); break;
      case 'resume': setSchedule(function (n) { n.pausedUntil = null; }, 'Editions resumed'); break;
      case 'fmt': S.form.format = el.dataset.v; paintNowForm(); break;
      case 'aud': S.form.audience = el.dataset.v; paintNowForm(); break;
      case 'now': S.form.confirm = true; S.form.msg = ''; paintNowForm(); break;
      case 'nowcancel': S.form.confirm = false; paintNowForm(); break;
      case 'nowgo': if (!S.form.busy) requestNow(); break;
      case 'addnext': addNext(); break;
      case 'cancelreq': if (S.db) write('requests/' + el.dataset.id, 'delete').then(function () { toast('Request removed'); }, function (err) { toast(dbError(err)); }); break;
      case 'task': loadTask(); break;
      case 'perm':
        window.claude && window.claude.use && window.claude.use('permissions').then(function (p) { if (!p) throw 0; return p.manage(); }).then(function () { S.task = { state: 'idle' }; taskOnOpen(); paintTask(); }, function () { toast('Open the artifact’s Permissions menu to turn it on.'); });
        break;
    }
  }

  var mq, rzT = 0;
  function setMode(dual, initial) {
    S.dual = dual; shell.dataset.mode = dual ? 'dual' : 'single';
    if (!initial) { shell.classList.add('resizing'); clearTimeout(rzT); rzT = setTimeout(function () { shell.classList.remove('resizing'); }, 380); }
    if (dual) { if (!S.openId && S.editions.length) openEdition(S.editions[0].id, { explicit: false }); else if (!S.openId) setReadBar(null); }
    else if (S.openId && !S.explicit) { S.openId = null; shell.classList.remove('reading'); }
    render();
  }

  function boot() {
    shell = $('#app'); listHead = $('#listHead'); listBody = $('#listBody'); tabbar = $('#tabbar');
    readBar = $('#readBar'); readScroll = $('#readScroll'); edEl = $('#ed'); footEl = $('#readFoot'); progI = $('#readProg i');
    sheet = $('#sheet'); sheetBody = $('#sheetBody'); scrim = $('#scrim'); toastEl = $('#toast');
    document.documentElement.style.setProperty('--ed-fs', S.fs + 'px');
    $('.tab[data-tab="editions"] .ic', tabbar).innerHTML = ICON.editions;
    $('.tab[data-tab="papers"] .ic', tabbar).innerHTML = ICON.papers;
    $('.tab[data-tab="quizzes"] .ic', tabbar).innerHTML = ICON.quiz;
    $('.tab[data-tab="schedule"] .ic', tabbar).innerHTML = ICON.schedule;
    $('[data-act="back"]', readBar).innerHTML = ICON.back;
    $('[data-act="outline"]', readBar).innerHTML = ICON.outline;
    $('[data-act="fs"][data-d="-1"]', readBar).innerHTML = ICON.smaller;
    $('[data-act="fs"][data-d="1"]', readBar).innerHTML = ICON.larger;
    document.addEventListener('click', onClick);
    scrim.addEventListener('click', closeSheet);
    document.addEventListener('keydown', function (ev) { if (ev.key === 'Escape') closeSheet(); });
    window.addEventListener('hashchange', onHash);
    var rafS = 0;
    readScroll.addEventListener('scroll', function () {
      if (rafS) return;
      rafS = requestAnimationFrame(function () {
        rafS = 0; captureAnchor(); updateProgress();
        if (readScroll.scrollTop > 240) S.explicit = true;
        clearTimeout(posTimer); posTimer = setTimeout(savePos, 300);
      });
    }, { passive: true });
    readScroll.addEventListener('pointerdown', function () { if (S.openId) S.explicit = true; }, { passive: true });
    if (window.ResizeObserver) {
      var lastW = 0;
      new ResizeObserver(function (en) { var w = en[0].contentRect.width; if (lastW && Math.abs(w - lastW) > 1) restoreAnchor(); lastW = w; }).observe(readScroll);
    }
    document.addEventListener('visibilitychange', function () { if (document.hidden) savePos(); });
    mq = window.matchMedia('(min-width: 700px)');
    setMode(mq.matches, true);
    var onMq = function (e) { setMode(e.matches); };
    if (mq.addEventListener) mq.addEventListener('change', onMq); else if (mq.addListener) mq.addListener(onMq);
    renderHead(); renderBody(true); paintTabs(); setReadBar(null);

    var c = window.claude;
    if (!c || !c.use) { S.dbState = 'absent'; render(); return; }
    c.use('db').then(function (db) { if (!db) { S.dbState = 'absent'; render(); return; } S.db = db; subscribe(); }, function () { S.dbState = 'absent'; render(); });
    c.use('sample').then(function (s) { S.sample = s; syncQuiz(); }, function () { });
    c.use('mcp').then(function (m) { S.mcp = m; if (S.tab === 'schedule') { taskOnOpen(); paintTask(); } }, function () { });
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot); else boot();
})();
