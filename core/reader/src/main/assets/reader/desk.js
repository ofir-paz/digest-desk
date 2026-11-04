/* Digest Desk reader page: everything beyond showing the edition.
 *
 *  - save buttons on paper headings          -> {t:'save', key, on}
 *  - multiple-choice quizzes, answered here  -> {t:'mcq', quiz, q, k}
 *  - written answers with autosave, submit   -> {t:'draft', quiz, q, text}, {t:'submit', quiz}
 *  - feedback from the digest session (markdown + TeX, typeset offline with the bundled MathJax)
 *  - reading helpers: fonts, spacing, tint, focus ruler, paragraph spotlight, fixation bolding,
 *    one section at a time
 *  - read aloud: sentences for the app's text-to-speech, and the sentence being read highlighted
 *
 * Nothing here adds or removes reading blocks: everything is inserted after the blocks are numbered, and
 * only inside blocks or outside the edition, so saved positions stay valid.
 */
(function () {
  'use strict';
  var R = window.DeskReader;
  if (!R) return;
  var root = document.documentElement;
  var ed = document.getElementById('ed');
  var foot = document.getElementById('foot');
  var post = R._post;

  var extras = {};          // edition id -> what the app knows: saved papers, quiz state, feedback
  var helpers = {};         // current helper settings
  var loadedId = null;

  function block(i) { return ed.querySelector('[data-b="' + i + '"]'); }
  function el(tag, cls, text) { var e = document.createElement(tag); if (cls) e.className = cls; if (text != null) e.textContent = text; return e; }

  // Called by reader.js once a new edition is in the page and numbered, before the saved place is restored.
  function onLoaded(id, opts) {
    loadedId = id;
    applyExtras();
    bold.reset();
    sections.build(opts && opts.anchor ? opts.anchor.block : null);
    applyHelpers(true);
  }

  // ---- What the app tells us about this edition --------------------------------------------

  function setExtras(e) {
    if (!e || typeof e.id !== 'string') return;
    if (extras[e.id] && JSON.stringify(extras[e.id]) === JSON.stringify(e)) return;   // nothing new
    extras[e.id] = e;
    if (e.id === loadedId) R._keepPlace(applyExtras);
  }

  function applyExtras() {
    var e = extras[loadedId];
    if (!e) return;
    papers(e.papers || []);
    if (e.quiz) quiz(e.quiz);
  }

  // ---- Save buttons ------------------------------------------------------------------------

  var BOOKMARK = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 3h12a1 1 0 0 1 1 1v17l-7-4.5L5 21V4a1 1 0 0 1 1-1z"/></svg>';

  function papers(list) {
    list.forEach(function (p) {
      var h = block(p.block);
      if (!h || !/^H[23]$/.test(h.tagName)) return;
      var b = h.querySelector('button.bm');
      if (!b) {
        b = el('button', 'bm');
        b.type = 'button';
        b.innerHTML = BOOKMARK;
        h.appendChild(b);
        b.addEventListener('click', function (ev) {
          ev.stopPropagation();
          var on = b.getAttribute('aria-pressed') !== 'true';
          mark(b, on);
          post({ t: 'save', key: b.dataset.key, on: on });
        });
      }
      b.dataset.key = p.key;
      mark(b, !!p.saved);
    });
  }

  function mark(b, on) {
    b.setAttribute('aria-pressed', on ? 'true' : 'false');
    b.setAttribute('aria-label', on ? 'Saved. Tap to unsave' : 'Save this paper');
  }

  // ---- Quizzes -----------------------------------------------------------------------------

  function quiz(q) {
    var mcq = ed.querySelector('.mcq');
    if (mcq) mcqQuiz(mcq, q);
    var open = ed.querySelector('.quiz');
    if (open) openQuiz(open, q);
    feedback(mcq || open, q.feedback);
  }

  function mcqQuiz(box, q) {
    var qs = box.querySelectorAll('.mcq-q');
    var answers = q.answers || {};
    for (var i = 0; i < qs.length; i++) {
      (function (qe, n) {
        if (!qe._wired) {
          qe._wired = true;
          var opts = qe.querySelectorAll('.mcq-opt');
          for (var j = 0; j < opts.length; j++) {
            opts[j].addEventListener('click', function (ev) {
              if (qe.dataset.done) return;
              var k = ev.currentTarget.dataset.k;
              showAnswer(qe, k, true);
              score(box);
              renderStep(box);
              post({ t: 'mcq', quiz: q.id, q: n, k: k });
            });
          }
        }
        if (answers[n] && !qe.dataset.done) showAnswer(qe, answers[n], false);
      })(qs[i], String(i + 1));
    }
    score(box);
    stepper(box);
  }

  // One question at a time, like a quiz app: answer, read why, then Next. At the end, the score, and the
  // option to look back over every question.
  function stepper(box) {
    var qs = box.querySelectorAll('.mcq-q');
    if (!qs.length) return;
    if (!box._step) {
      var first = 0;
      while (first < qs.length && qs[first].dataset.done) first++;
      box._step = { at: first, review: false };
      box._prog = el('div', 'mcq-prog');
      box.insertBefore(box._prog, qs[0]);
      box._sum = el('div', 'mcq-sum');
      box.insertBefore(box._sum, box.querySelector('.mcq-bar'));
      Array.prototype.forEach.call(qs, function (qe, i) {
        var next = el('button', 'mcq-next');
        next.type = 'button';
        next.addEventListener('click', function () { goStep(box, i + 1); });
        qe.appendChild(next);
      });
    }
    renderStep(box);
  }

  function goStep(box, i) {
    box._step.at = i;
    renderStep(box);
    var top = parseFloat(getComputedStyle(root).getPropertyValue('--inset-top')) || 0;
    window.scrollTo({ top: Math.max(0, box.getBoundingClientRect().top + window.scrollY - top - 8), behavior: 'smooth' });
    setTimeout(R._recapture, 400);
  }

  function renderStep(box) {
    var st = box._step;
    if (!st) return;
    var qs = box.querySelectorAll('.mcq-q'), n = qs.length, finished = st.at >= n;
    Array.prototype.forEach.call(qs, function (qe, i) {
      qe.classList.toggle('step-hidden', !(finished ? st.review : i === st.at));
      var next = qe.querySelector('.mcq-next');
      next.hidden = finished || !qe.dataset.done;
      next.textContent = i < n - 1 ? 'Next question ›' : 'See your score ›';
    });
    box._prog.textContent = '';
    if (!finished) {
      box._prog.appendChild(el('span', 'mcq-of', 'Question ' + (st.at + 1) + ' of ' + n));
      var dots = el('span', 'mcq-dots');
      Array.prototype.forEach.call(qs, function (qe, i) {
        var right = qe.querySelector('.mcq-opt.is-picked.is-right');
        dots.appendChild(el('span', i === st.at ? 'on' : qe.dataset.done ? (right ? 'ok' : 'bad') : ''));
      });
      box._prog.appendChild(dots);
    }
    box._sum.textContent = '';
    box._sum.hidden = !finished;
    if (finished) {
      var right = box.querySelectorAll('.mcq-opt.is-picked.is-right').length;
      box._sum.appendChild(el('div', 'mcq-big', right + ' of ' + n));
      box._sum.appendChild(el('p', 'mcq-line', right === n ? 'All right. Nicely done.' : right >= n / 2 ? 'Good. The explanations below cover the misses.' : 'Worth a second look: the explanations are below.'));
      var list = el('div', 'mcq-list');
      Array.prototype.forEach.call(qs, function (qe, i) {
        var ok = !!qe.querySelector('.mcq-opt.is-picked.is-right');
        var b = el('button', 'mcq-jump ' + (ok ? 'ok ic-ok' : 'bad ic-bad'), String(i + 1));
        b.type = 'button';
        b.setAttribute('aria-label', 'Question ' + (i + 1) + (ok ? ', right' : ', wrong'));
        b.addEventListener('click', function () { st.review = true; renderStep(box); qe.scrollIntoView({ block: 'start', behavior: 'smooth' }); });
        list.appendChild(b);
      });
      box._sum.appendChild(list);
      var rev = el('button', 'mcq-review', st.review ? 'Hide the questions' : 'Review every question');
      rev.type = 'button';
      rev.addEventListener('click', function () { st.review = !st.review; renderStep(box); });
      box._sum.appendChild(rev);
    }
  }

  function showAnswer(qe, k, fresh) {
    var right = qe.dataset.answer;
    qe.dataset.done = '1';
    var opts = qe.querySelectorAll('.mcq-opt');
    for (var i = 0; i < opts.length; i++) {
      var o = opts[i], key = o.dataset.k;
      o.disabled = true;
      if (key === right) { o.classList.add('is-right'); o.setAttribute('aria-label', key + ', correct answer'); }
      if (key === k && k !== right) { o.classList.add('is-wrong'); o.setAttribute('aria-label', key + ', your answer, wrong'); }
      if (key === k) o.classList.add('is-picked');
    }
    var v = qe.querySelector('.mcq-verdict');
    if (v) {
      var ok = k === right;
      v.textContent = ok ? 'Correct' : 'Not quite — the answer is ' + right;
      v.className = 'mcq-verdict ' + (ok ? 'ok ic-ok' : 'bad ic-bad');
    }
    var why = qe.querySelector('.mcq-why');
    if (why) why.hidden = false;
    if (fresh && navigator.vibrate) { try { navigator.vibrate(k === right ? 12 : [10, 60, 10]); } catch (e) {} }
  }

  function score(box) {
    var qs = box.querySelectorAll('.mcq-q');
    var done = 0, right = 0;
    for (var i = 0; i < qs.length; i++) {
      if (!qs[i].dataset.done) continue;
      done++;
      if (qs[i].querySelector('.mcq-opt.is-picked.is-right')) right++;
    }
    var s = box.querySelector('.mcq-score');
    if (s) s.textContent = done ? right + ' of ' + qs.length + ' right' + (done < qs.length ? ' · ' + (qs.length - done) + ' to go' : '') : '';
    var st = box.querySelector('.mcq-status');
    if (st) st.textContent = done === qs.length && qs.length ? 'Done · saved' : '';
  }

  function openQuiz(box, q) {
    var texts = q.texts || {};
    var items = box.querySelectorAll('li.qi');
    var fields = [];
    for (var i = 0; i < items.length; i++) fields.push(field(items[i], String(i + 1)));
    var ch = box.querySelector('details');
    if (ch) fields.push(field(ch, 'challenge'));
    fields.forEach(function (f) {
      if (document.activeElement !== f && texts[f.dataset.q] != null) f.value = texts[f.dataset.q];
      f.readOnly = !!q.done;
      size(f);
    });
    var bar = box.querySelector('.qbar');
    if (!bar) {
      bar = el('div', 'qbar');
      box.appendChild(bar);
    }
    bar.textContent = '';
    if (q.done) {
      bar.appendChild(el('p', 'qnote', 'Submitted. Feedback arrives with your next digest run.'));
    } else {
      var b = el('button', 'qsubmit', 'Submit for feedback');
      b.type = 'button';
      b.addEventListener('click', function () {
        if (!fields.some(function (f) { return f.value.trim(); })) { bar.querySelector('.qnote') || bar.appendChild(el('p', 'qnote', 'Write at least one answer first.')); return; }
        fields.forEach(flush);
        post({ t: 'submit', quiz: q.id });
      });
      bar.appendChild(b);
      bar.appendChild(el('p', 'qnote', 'Answers save as you type.'));
    }
    box._quizId = q.id;
  }

  function field(host, n) {
    var f = host.querySelector('textarea.qa');
    if (f) return f;
    f = el('textarea', 'qa');
    f.dataset.q = n;
    f.rows = 3;
    f.placeholder = n === 'challenge' ? 'Your answer (optional)' : 'Your answer';
    f.setAttribute('aria-label', n === 'challenge' ? 'Answer to the challenge question' : 'Answer to question ' + n);
    host.appendChild(f);
    f.addEventListener('input', function () {
      size(f);
      clearTimeout(f._t);
      f._t = setTimeout(function () { flush(f); }, 700);
    });
    f.addEventListener('blur', function () { flush(f); });
    f.addEventListener('click', function (e) { e.stopPropagation(); });
    return f;
  }

  function flush(f) {
    clearTimeout(f._t);
    if (f.readOnly || f._sent === f.value) return;
    f._sent = f.value;
    var box = f.closest('.quiz');
    if (box && box._quizId) post({ t: 'draft', quiz: box._quizId, q: f.dataset.q, text: f.value.slice(0, 20000) });
  }

  function size(f) { f.style.height = 'auto'; f.style.height = Math.max(f.scrollHeight, 72) + 'px'; }

  // ---- Feedback ----------------------------------------------------------------------------

  function feedback(box, fb) {
    if (!box) return;
    var old = box.querySelector('.fb');
    if (!fb || !(fb.md || fb.summary)) { if (old) old.remove(); return; }
    if (old && old._src === JSON.stringify(fb)) return;
    var sec = el('section', 'fb');
    sec._src = JSON.stringify(fb);
    var head = el('div', 'fb-head');
    head.appendChild(el('b', null, 'Notes from your digest session'));
    if (fb.score != null && fb.total) head.appendChild(el('span', 'fb-score', fb.score + ' / ' + fb.total));
    sec.appendChild(head);
    if (fb.summary) sec.appendChild(el('p', 'fb-sum', fb.summary));
    var body = el('div', 'fb-md');
    body.innerHTML = markdown(fb.md || '');
    sec.appendChild(body);
    if (old) old.replaceWith(sec); else box.appendChild(sec);
    typeset(body);
  }

  // A small markdown renderer: paragraphs, headings, lists, bold, italic, code, links. Math is cut out
  // first and put back untouched, so TeX like a_i*b_j is never read as emphasis.
  function markdown(src) {
    var math = [];
    src = String(src).replace(/\$\$[\s\S]+?\$\$|\\\[[\s\S]+?\\\]|\\\([\s\S]+?\\\)|\$[^$\n]+?\$/g, function (m) { math.push(m); return '\u0000' + (math.length - 1) + '\u0000'; });
    var esc = function (s) { return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;'); };
    var inline = function (s) {
      return esc(s)
        .replace(/`([^`]+)`/g, '<code>$1</code>')
        .replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>')
        .replace(/(^|[^*])\*([^*\s][^*]*)\*/g, '$1<i>$2</i>')
        .replace(/\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/g, '<a href="$2">$1</a>');
    };
    var out = [], list = null;
    src.split(/\n/).forEach(function (line) {
      var m;
      if ((m = /^\s*(?:[-*]|\d+\.)\s+(.*)$/.exec(line))) {
        var tag = /^\s*\d/.test(line) ? 'ol' : 'ul';
        if (!list || list.tag !== tag) { if (list) out.push('</' + list.tag + '>'); list = { tag: tag }; out.push('<' + tag + '>'); }
        out.push('<li>' + inline(m[1]) + '</li>');
        return;
      }
      if (list) { out.push('</' + list.tag + '>'); list = null; }
      if ((m = /^(#{1,4})\s+(.*)$/.exec(line))) out.push('<h4>' + inline(m[2]) + '</h4>');
      else if (line.trim()) out.push('<p>' + inline(line) + '</p>');
    });
    if (list) out.push('</' + list.tag + '>');
    return out.join('').replace(/<\/p><p>/g, '</p><p>').replace(/\u0000(\d+)\u0000/g, function (_, i) { return esc(math[+i]); });
  }

  var mathjax = null;
  function typeset(node) {
    if (!/\$|\\\(|\\\[/.test(node.textContent)) return;
    if (!mathjax) {
      mathjax = new Promise(function (resolve) {
        window.MathJax = {
          tex: { inlineMath: [['$', '$'], ['\\(', '\\)']], displayMath: [['$$', '$$'], ['\\[', '\\]']] },
          svg: { fontCache: 'local' },
          options: { enableMenu: false },
          loader: { paths: { mathjax: '/assets/reader/mathjax' } },
          startup: { typeset: false, ready: function () { window.MathJax.startup.defaultReady(); resolve(); } }
        };
        var s = document.createElement('script');
        s.src = 'mathjax/tex-svg.js';
        s.onerror = function () { resolve(); };
        document.head.appendChild(s);
      });
    }
    mathjax.then(function () {
      if (window.MathJax && window.MathJax.typesetPromise) R._keepPlace(function () { window.MathJax.typesetPromise([node]).catch(function () {}); });
    });
  }

  // ---- Reading helpers ---------------------------------------------------------------------

  var FONTS = {
    serif: null,
    atkinson: '"Atkinson Hyperlegible",system-ui,sans-serif',
    lexend: 'Lexend,system-ui,sans-serif',
    dyslexic: 'OpenDyslexic,system-ui,sans-serif',
    plex: '"IBM Plex Sans",system-ui,sans-serif'
  };
  var TINTS = {
    light: { cream: '#f7f0dc', sepia: '#f0e2c4', blue: '#e2ebf7', green: '#e2f1e5', gray: '#e6e7e9' },
    dark: { cream: '#2a2619', sepia: '#2e2617', blue: '#18222f', green: '#17261c', gray: '#26272a' }
  };

  function setHelpers(h) {
    helpers = h && typeof h === 'object' ? h : {};
    R._keepPlace(function () { applyHelpers(false); });
  }

  function num(v, lo, hi, d) { v = Number(v); return v >= lo && v <= hi ? v : d; }

  function applyHelpers(onLoad) {
    var h = helpers, s = root.style;
    var font = FONTS[h.font] || null;
    if (font) s.setProperty('--read-font', font); else s.removeProperty('--read-font');
    s.setProperty('--lh', String(num(h.lineHeight, 1.2, 2.4, 1.6)));
    s.setProperty('--ls', num(h.letter, 0, 0.2, 0) + 'em');
    s.setProperty('--ws', num(h.word, 0, 0.5, 0) + 'em');
    s.setProperty('--ps', num(h.para, 0.4, 2.5, 0.5) + 'em');
    var dark = root.dataset.theme === 'dark';
    var tint = h.tint && TINTS[dark ? 'dark' : 'light'][h.tint];
    if (tint) { s.setProperty('--tint', tint); s.setProperty('--tint-k', num(h.tintStrength, 0, 100, 60) + '%'); root.classList.add('tinted'); }
    else root.classList.remove('tinted');

    ruler.set(h.ruler && h.ruler.on ? h.ruler : null);
    spotlight.set(h.spotlight && h.spotlight.on ? h.spotlight : null);
    bold.set(h.bold && h.bold.on ? h.bold : null);
    if (!onLoad) sections.set(!!(h.sections && h.sections.on));
    else sections.show(!!(h.sections && h.sections.on));
  }

  // Focus ruler: a clear band over the lines being read, dimming above and below. The band snaps to
  // the top of the line at its position, so no line is cut in half.
  var ruler = (function () {
    var top = el('div', 'rl rl-top'), bot = el('div', 'rl rl-bot'), cfg = null, frame = 0;
    top.setAttribute('aria-hidden', 'true'); bot.setAttribute('aria-hidden', 'true');
    document.body.appendChild(top); document.body.appendChild(bot);
    function place() {
      frame = 0;
      if (!cfg) return;
      var lh = parseFloat(getComputedStyle(ed).lineHeight) || 28;
      var h = lh * num(cfg.lines, 1, 6, 2);
      var y = window.innerHeight * num(cfg.pos, 15, 75, 40) / 100;
      if (document.caretRangeFromPoint) {
        var r = document.caretRangeFromPoint(window.innerWidth / 2, y);
        if (r && ed.contains(r.startContainer)) {
          var rect = r.getBoundingClientRect();
          if (rect.height && Math.abs(rect.top - y) < lh) y = rect.top - (lh - rect.height) / 2;
        }
      }
      top.style.height = Math.max(0, y) + 'px';
      bot.style.top = (y + h) + 'px';
    }
    function schedule() { if (cfg && !frame) frame = requestAnimationFrame(place); }
    window.addEventListener('scroll', schedule, { passive: true });
    window.addEventListener('resize', schedule);
    return {
      set: function (c) {
        cfg = c;
        var dim = c ? num(c.dim, 0, 90, 45) / 100 : 0;
        root.style.setProperty('--rl-dim', String(dim));
        root.classList.toggle('ruler', !!c);
        if (c) requestAnimationFrame(place);
      }
    };
  })();

  // Paragraph spotlight: everything but the block in the focus zone fades back.
  var spotlight = (function () {
    var cfg = null, frame = 0, current = [];
    function update() {
      frame = 0;
      if (!cfg) return;
      var y = window.innerHeight * num(cfg.pos, 15, 75, 40) / 100;
      var hit = document.elementFromPoint(window.innerWidth / 2, y);
      var b = hit && hit.closest ? hit.closest('[data-b]') : null;
      if (!b) {
        // Between blocks: take the nearest one below the line.
        var all = ed.querySelectorAll('[data-b]');
        for (var i = 0; i < all.length; i++) { var r = all[i].getBoundingClientRect(); if (r.height && r.bottom > y) { b = all[i]; break; } }
      }
      var path = [];
      for (var p = b; p && p !== ed; p = p.parentElement) if (p.hasAttribute('data-b')) path.push(p);
      if (path.length === current.length && path.every(function (e, k) { return e === current[k]; })) return;   // same paragraph: nothing to restyle
      current.forEach(function (e) { e.classList.remove('lit'); });
      path.forEach(function (e) { e.classList.add('lit'); });
      current = path;
    }
    function schedule() { if (cfg && !frame) frame = requestAnimationFrame(update); }
    window.addEventListener('scroll', schedule, { passive: true });
    return {
      set: function (c) {
        cfg = c;
        root.style.setProperty('--spot-dim', String(1 - (c ? num(c.dim, 0, 90, 60) : 0) / 100));
        root.classList.toggle('spot', !!c);
        if (c) schedule(); else { current.forEach(function (e) { e.classList.remove('lit'); }); current = []; }
      }
    };
  })();

  // Fixation bolding: the first part of each word in bold. Skips maths, charts, code, headings and the
  // quiz, and can be undone exactly: each changed text node is kept and put back.
  var bold = (function () {
    var done = [], key = '';
    var SKIP = 'svg,mjx-container,code,pre,script,style,button,textarea,h1,h2,h3,h4,.mcq,.quiz,.fig,.kicker,.meta,.fb,.tbl';
    function undo() {
      for (var i = done.length - 1; i >= 0; i--) { var d = done[i]; if (d.span.parentNode) d.span.parentNode.replaceChild(d.text, d.span); }
      done = [];
    }
    function apply(c) {
      var strength = num(c.strength, 20, 70, 40) / 100, every = c.every === 2 ? 2 : 1, n = 0;
      var walker = document.createTreeWalker(ed, NodeFilter.SHOW_TEXT, {
        acceptNode: function (t) {
          if (!/\S/.test(t.nodeValue)) return NodeFilter.FILTER_REJECT;
          var p = t.parentElement;
          return p && !p.closest(SKIP) && p.closest('[data-b]') ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_REJECT;
        }
      });
      var texts = [];
      while (walker.nextNode()) texts.push(walker.currentNode);
      texts.forEach(function (t) {
        var span = el('span', 'fx');
        t.nodeValue.split(/(\s+)/).forEach(function (part) {
          if (!part) return;
          if (/^\s+$/.test(part) || !/[A-Za-z]/.test(part) || (n++ % every)) { span.appendChild(document.createTextNode(part)); return; }
          var k = Math.max(1, Math.round(part.length * strength));
          // A span, not <b>: the edition styles "b:first-child" as a label, which must not catch these.
          var b = el('span', 'fxb', part.slice(0, k));
          span.appendChild(b);
          span.appendChild(document.createTextNode(part.slice(k)));
        });
        t.parentNode.replaceChild(span, t);
        done.push({ span: span, text: t });
      });
      root.style.setProperty('--fx-w', String(c.weight === 600 ? 600 : 700));
    }
    return {
      reset: function () { done = []; key = ''; },
      set: function (c) {
        var k = c ? JSON.stringify(c) : '';
        if (k === key) return;
        undo();
        key = k;
        if (c) apply(c);
      }
    };
  })();

  // One section at a time: overview, each deep dive, quick takes, and so on, with Previous and Next.
  var sections = (function () {
    var groups = [], at = 0, on = false;
    function build(anchorBlock) {
      groups = [];
      var wrap = ed.querySelector('.wrap');
      if (!wrap) return;
      var cur = { title: 'Overview', els: [] };
      Array.prototype.forEach.call(wrap.children, function (c) {
        if (c.tagName === 'SCRIPT' || c.tagName === 'svg' || c.tagName === 'STYLE') { cur.els.push(c); return; }
        var starts = c.matches('section.deep, h2.h2, .mcq, .quiz');
        if (starts && cur.els.length && !(cur.els.length === 1 && cur.els[0].matches('h2.h2') && c.matches('.quick'))) {
          groups.push(cur);
          var h = c.matches('section') ? c.querySelector('h2') : c.matches('.mcq,.quiz') ? null : c;
          cur = { title: c.matches('.mcq,.quiz') ? 'Quiz' : (h ? h.textContent.replace(/^\d+\.\s*/, '').trim() : 'Section'), els: [] };
        }
        cur.els.push(c);
      });
      if (cur.els.length) groups.push(cur);
      at = anchorBlock != null ? groupOf(anchorBlock) : 0;
    }
    function groupOf(blockIndex) {
      var b = block(blockIndex);
      if (!b) return 0;
      for (var i = 0; i < groups.length; i++) if (groups[i].els.some(function (e) { return e === b || e.contains(b); })) return i;
      return 0;
    }
    function render() {
      groups.forEach(function (g, i) { g.els.forEach(function (e) { e.classList.toggle('sec-hidden', on && i !== at); }); });
      var nav = foot.querySelector('.secnav');
      if (!on || groups.length < 2) { if (nav) nav.remove(); root.classList.remove('sections'); return; }
      root.classList.add('sections');
      if (!nav) { nav = el('div', 'secnav'); foot.insertBefore(nav, foot.firstChild); foot.hidden = false; }
      nav.textContent = '';
      var prev = el('button', 'sn-prev', '‹ Previous'); prev.type = 'button'; prev.disabled = at === 0;
      var next = el('button', 'sn-next'); next.type = 'button'; next.disabled = at >= groups.length - 1;
      next.appendChild(el('small', null, at < groups.length - 1 ? 'Next ›' : 'End'));
      next.appendChild(el('span', null, at < groups.length - 1 ? groups[at + 1].title : 'That was the last section'));
      prev.addEventListener('click', function () { go(at - 1); });
      next.addEventListener('click', function () { go(at + 1); });
      var dots = el('div', 'sn-dots');
      groups.forEach(function (g, i) { var d = el('span', i === at ? 'on' : (i < at ? 'past' : '')); dots.appendChild(d); });
      var label = el('div', 'sn-label', 'Section ' + (at + 1) + ' of ' + groups.length + ' · ' + groups[at].title);
      nav.appendChild(label); nav.appendChild(dots);
      var row = el('div', 'sn-row'); row.appendChild(prev); row.appendChild(next); nav.appendChild(row);
      foot.classList.toggle('sec-notlast', at < groups.length - 1);
    }
    function go(i) {
      if (i < 0 || i >= groups.length) return;
      at = i;
      render();
      window.scrollTo(0, 0);
      R._recapture();
    }
    return {
      build: build,
      show: function (v) { on = v; render(); },
      set: function (v) {
        if (v === on) return;
        if (v) { var a = R._anchorBlock(); at = a != null ? groupOf(a) : 0; }
        on = v; render();
      },
      reveal: function (blockIndex) { if (on) { var g = groupOf(blockIndex); if (g !== at) { at = g; render(); } } },
      active: function () { return on; }
    };
  })();

  // ---- Read aloud --------------------------------------------------------------------------

  var speech = [];
  var SPEAK_SKIP = 'svg,mjx-container,script,style,button,textarea,summary,.bm,.mcq-opts,.mcq-verdict,.mcq-why,.fb,.fig,.tbl,.kicker,.rt';

  // The sentences from the reading line to the end, as [{t: text}], each kept with its Range for highlighting.
  function sentences() {
    speech = [];
    var start = R._anchorBlock() || 0;
    var all = ed.querySelectorAll('[data-b]');
    var seg = window.Intl && Intl.Segmenter ? new Intl.Segmenter('en', { granularity: 'sentence' }) : null;
    for (var i = 0; i < all.length; i++) {
      var b = all[i];
      if (+b.dataset.b < start || b.querySelector('[data-b]') || !b.getBoundingClientRect().height) continue;
      if (b.closest('.sec-hidden')) continue;
      if (b.matches('.eqbox')) { var reads = b.querySelector('.reads'); if (reads) addRange(reads, seg); continue; }
      if (b.matches('.fig, script, figure')) continue;
      addRange(b, seg);
    }
    return JSON.stringify(speech.map(function (s) { return s.t; }));
  }

  function addRange(node, seg) {
    var walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT, {
      acceptNode: function (t) { return t.parentElement && t.parentElement.closest(SPEAK_SKIP) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT; }
    });
    var nodes = [], text = '';
    while (walker.nextNode()) { nodes.push({ n: walker.currentNode, at: text.length }); text += walker.currentNode.nodeValue; }
    if (!text.trim()) return;
    var parts = seg ? Array.from(seg.segment(text)).map(function (s) { return { i: s.index, s: s.segment }; }) : [{ i: 0, s: text }];
    parts.forEach(function (p) {
      var t = p.s.replace(/\s+/g, ' ').trim();
      if (!t || !/[A-Za-z0-9]/.test(t)) return;
      var r = document.createRange();
      var a = locate(nodes, p.i), z = locate(nodes, p.i + p.s.length);
      if (!a || !z) return;
      r.setStart(a.n, a.o); r.setEnd(z.n, z.o);
      speech.push({ t: t, r: r });
    });
  }

  function locate(nodes, pos) {
    for (var i = nodes.length - 1; i >= 0; i--) if (nodes[i].at <= pos) return { n: nodes[i].n, o: Math.min(pos - nodes[i].at, nodes[i].n.nodeValue.length) };
    return null;
  }

  function speakAt(i) {
    var s = speech[i];
    if (!s || !window.CSS || !CSS.highlights) return;
    CSS.highlights.set('speak', new Highlight(s.r));
    var rect = s.r.getBoundingClientRect();
    var top = parseFloat(getComputedStyle(root).getPropertyValue('--inset-top')) || 0;
    if (rect.top < top + 20 || rect.bottom > window.innerHeight * 0.7) {
      window.scrollBy({ top: rect.top - window.innerHeight * 0.3, behavior: 'smooth' });
    }
  }

  function speakEnd() { if (window.CSS && CSS.highlights) CSS.highlights.delete('speak'); speech = []; }

  // ---- Wiring ------------------------------------------------------------------------------

  R._onLoaded = onLoaded;
  R._beforeJump = function (i) { sections.reveal(i); };
  R.setExtras = setExtras;
  R.setHelpers = setHelpers;
  R.sentences = sentences;
  R.speakAt = speakAt;
  R.speakEnd = speakEnd;
})();
