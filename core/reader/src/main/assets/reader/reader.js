/* Digest Desk reader page.
 *
 * Runs inside the app's WebView (and inside Chromium for the browser tests in tools/reader-browser-test).
 * It loads one edition at a time into #ed without navigating, numbers the reading blocks, keeps the
 * reader's place steady through folds, text-size changes and theme changes, and talks to the app through
 * window.DeskBridge.postMessage(JSON). It requests nothing but /edition/<id>.html from its own origin.
 *
 * Messages to the app ({t: ...}):
 *   shell                         the page is ready for commands
 *   ready  {id, blocks}           an edition is in place
 *   anchor {id, block, offset, progress}   where the reader is (throttled)
 *   link   {url}                  an external http(s) link was tapped (the app decides what to do)
 *   nav    {id}                   the reader chose an older/newer edition
 *   error  {id, what}
 */
(function () {
  'use strict';

  // Which elements are reading blocks. MUST stay identical to EditionParser.BLOCK_SELECTOR in
  // core/data: reading positions are saved as block numbers. A unit test compares the two.
  var BLOCK_SELECTOR =
    '.wrap > :not(section):not(details):not(.quick):not(.quiz):not(.mcq):not(.tldr):not(.ul):not(.ol), ' +
    '.wrap > section > :not(details), ' +
    '.wrap details > :not(summary):not(.ul):not(.ol), ' +
    '.wrap details > summary, ' +
    '.wrap .quick > *, ' +
    '.wrap .tldr li, ' +
    '.wrap .ul > li, ' +
    '.wrap .ol > li, ' +
    '.wrap .quiz > :not(.ol), ' +
    '.wrap .mcq > :not(.mcq-q), ' +
    '.wrap .mcq-q';

  var root = document.documentElement;
  var ed = document.getElementById('ed');
  var foot = document.getElementById('foot');

  var blocks = [];
  // The reader's place. It has two parts. `el`, `i`, `off`: the first block still on screen and where its top
  // is (this is what gets saved, because block numbers are stable). `word`: the exact character at the reading
  // line, which is what keeps the place through a reflow. A block's top edge is no good for that: in the middle
  // of a long paragraph it is hundreds of pixels off screen, and when the paragraph changes height the text
  // you were reading moves by a large fraction of a screen.
  var anchor = null;
  var sizeAtCapture = { w: 0, h: 0 };
  var quietUntil = 0;
  var currentId = null;
  var nav = null;
  var loadToken = 0;
  var insets = { top: 0, bottom: 0, left: 0, right: 0 };
  var lastReport = 0;
  var reportTimer = 0;
  var frame = 0;

  function post(msg) {
    try {
      if (window.DeskBridge) window.DeskBridge.postMessage(JSON.stringify(msg));
    } catch (e) { /* the app is gone; nothing to do */ }
  }

  // ---- Loading an edition -------------------------------------------------------------------

  function load(id, opts) {
    opts = opts || {};
    var token = ++loadToken;
    currentId = id;
    nav = opts.nav || null;
    anchor = null;
    root.classList.add('is-loading');

    return fetch('/edition/' + encodeURIComponent(id) + '.html', { cache: 'no-store' })
      .then(function (r) {
        if (!r.ok) throw new Error('status ' + r.status);
        return r.text();
      })
      .then(function (html) {
        if (token !== loadToken) return;
        ed.innerHTML = html;
        ed.dataset.id = id;
        runScripts(ed);          // before numbering: scripts stay in place, so block numbers don't move
        number();
        tidy();
        renderFoot();
        if (window.DeskReader._onLoaded) window.DeskReader._onLoaded(id, opts);   // desk.js: quizzes, helpers
        window.scrollTo(0, 0);
        void ed.offsetHeight;    // layout now, so the fonts the page uses start loading
        return fontsReady().then(function () {
          if (token !== loadToken) return;
          if (opts.anchor) { beforeJump(opts.anchor.block); scrollToAnchor(opts.anchor); }
          captureAnchor();
          root.classList.remove('is-loading');
          report(true);
          post({ t: 'ready', id: id, blocks: blocks.length });
        });
      })
      .catch(function () {
        if (token === loadToken) post({ t: 'error', id: id, what: 'load' });
      });
  }

  // Waits for web fonts so text doesn't reflow after the position is restored. Gives up after a moment.
  function fontsReady() {
    var timeout = new Promise(function (resolve) { setTimeout(resolve, 1500); });
    var ready = document.fonts && document.fonts.ready ? document.fonts.ready : Promise.resolve();
    return Promise.race([ready, timeout]);
  }

  // Edition scripts (the charts) arrive as inert text; replace each with a live copy in the same place.
  function runScripts(container) {
    var old = container.querySelectorAll('script');
    for (var i = 0; i < old.length; i++) {
      var s = document.createElement('script');
      s.textContent = old[i].textContent;
      old[i].parentNode.replaceChild(s, old[i]);
    }
  }

  function number() {
    blocks = Array.prototype.slice.call(document.querySelectorAll(BLOCK_SELECTOR));
    for (var i = 0; i < blocks.length; i++) blocks[i].setAttribute('data-b', String(i));
  }

  function tidy() {
    var links = ed.querySelectorAll('a[href]');
    for (var i = 0; i < links.length; i++) links[i].setAttribute('rel', 'noopener noreferrer');
  }

  // ---- Reading position ---------------------------------------------------------------------

  // How far down the screen the reading line is: the upper part, where the eye rests.
  function probeY() { return Math.min(window.innerHeight * 0.3, 260); }

  // The character at the reading line, or null if that is not text (a chart, a formula).
  function wordAtReadingLine() {
    if (!document.caretRangeFromPoint) return null;
    var r = document.caretRangeFromPoint(Math.round(window.innerWidth / 2), probeY());
    if (!r || r.startContainer.nodeType !== 3 || !ed.contains(r.startContainer)) return null;
    var node = r.startContainer, at = r.startOffset, len = node.nodeValue.length;
    if (!len) return null;
    var range = document.createRange();
    if (at < len) { range.setStart(node, at); range.setEnd(node, at + 1); }
    else { range.setStart(node, len - 1); range.setEnd(node, len); }
    var rect = range.getBoundingClientRect();
    return rect.height ? { range: range, top: rect.top } : null;
  }

  function pageSize() { return { w: ed.clientWidth, h: window.innerHeight }; }

  // If the page changed size since the place was noted, the text has reflowed and the place has not been put
  // back yet. Put it back first, so that nothing ever measures "where am I" on a reflowed page.
  function settle() {
    if (anchor && (ed.clientWidth !== sizeAtCapture.w || window.innerHeight !== sizeAtCapture.h)) restoreAnchor();
  }

  // The first block still on screen and where its top edge is. This is what gets saved.
  // Starts from the last block found and walks, so a scroll frame touches a few blocks, not all of them.
  function visible(i) { var r = blocks[i].getBoundingClientRect(); return r.height && r.bottom > 4 ? r : null; }
  function firstVisibleBlock() {
    if (!blocks.length) return null;
    var i = anchor && anchor.i < blocks.length ? anchor.i : 0, r = visible(i);
    if (r) {
      while (i > 0 && visible(i - 1)) i--;
    } else {
      while (i < blocks.length - 1 && !(r = visible(i))) i++;
      if (!r) return null;
    }
    r = visible(i);
    return r ? { el: blocks[i], i: i, off: r.top } : null;
  }

  // Notes where the reader is.
  function captureAnchor() {
    settle();
    var found = firstVisibleBlock();
    if (found) found.word = wordAtReadingLine();
    anchor = found;
    sizeAtCapture = pageSize();
  }

  // Puts the reader's place back where it was on screen, after anything changed the layout.
  function restoreAnchor() {
    if (!anchor) return;
    var delta = null;
    if (anchor.word && anchor.word.range.startContainer.isConnected) {
      var rect = anchor.word.range.getBoundingClientRect();
      if (rect.height) delta = rect.top - anchor.word.top;
    }
    if (delta === null && anchor.el.isConnected) delta = anchor.el.getBoundingClientRect().top - anchor.off;
    if (delta !== null && Math.abs(delta) > 0.5) {
      window.scrollBy(0, delta);
      // The scroll that follows is ours, not the reader's. Keep the same reference word until they scroll
      // themselves, otherwise each fold could pick a slightly different word and the place would creep.
      quietUntil = Date.now() + 150;
    }
    // What gets saved follows the page as it is now; the reference word stays.
    var block = firstVisibleBlock();
    if (block) { anchor.el = block.el; anchor.i = block.i; anchor.off = block.off; }
    sizeAtCapture = pageSize();
  }

  // Runs a change that can reflow the page (theme, text size, insets) and keeps the reader's place.
  // Several changes in the same moment (the app sends insets and text size together when you fold) share one
  // measurement taken before any of them, and one restore after all of them. Measuring again in between would
  // measure a page that is already half changed.
  var keeping = null;
  function keepPlace(change) {
    if (!keeping) {
      captureAnchor();
      keeping = anchor;
      requestAnimationFrame(function () {
        anchor = keeping;
        keeping = null;
        restoreAnchor();
        requestAnimationFrame(function () { captureAnchor(); report(false); });
      });
    }
    change();
  }

  function scrollToAnchor(a) {
    var el = blocks[a.block];
    if (!el) return;
    var delta = el.getBoundingClientRect().top - (a.offset || 0);
    window.scrollBy(0, delta);
  }

  function beforeJump(index) { if (window.DeskReader._beforeJump) window.DeskReader._beforeJump(index); }

  function scrollToBlock(index) {
    beforeJump(index);
    var el = blocks[index];
    if (!el) return;
    var top = el.getBoundingClientRect().top + window.scrollY - insets.top - 8;
    window.scrollTo(0, Math.max(0, top));
    captureAnchor();
    report(true);
  }

  function progress() {
    var max = root.scrollHeight - window.innerHeight;
    return max > 0 ? Math.min(1, Math.max(0, window.scrollY / max)) : 0;
  }

  // Tells the app where the reader is. At most about four times a second, plus once more when scrolling stops.
  function report(force) {
    var now = Date.now();
    if (!force && now - lastReport < 250) {
      if (!reportTimer) {
        reportTimer = setTimeout(function () { reportTimer = 0; report(true); }, 250 - (now - lastReport));
      }
      return;
    }
    lastReport = now;
    if (!anchor) return;
    post({
      t: 'anchor', id: currentId, block: anchor.i,
      offset: Math.round(anchor.off * 10) / 10, progress: Math.round(progress() * 1000) / 1000
    });
  }

  // While scrolling, each frame notes only the block (cheap). The exact word at the reading line, which is
  // what keeps the place through a fold, is noted once scrolling pauses.
  var idle = 0;
  window.addEventListener('scroll', function () {
    if (frame) return;
    frame = requestAnimationFrame(function () {
      frame = 0;
      if (Date.now() < quietUntil) { report(false); return; }   // our own restore, not the reader scrolling
      settle();
      var found = firstVisibleBlock();
      if (found) { found.word = null; anchor = found; sizeAtCapture = pageSize(); }
      report(false);
      clearTimeout(idle);
      idle = setTimeout(function () { if (Date.now() >= quietUntil) captureAnchor(); }, 120);
    });
  }, { passive: true });

  // A width change (fold, unfold, sidebar, rotation) reflows the text. Put the same words back where they were.
  if (window.ResizeObserver) {
    new ResizeObserver(function () {
      if (!anchor || Math.abs(ed.clientWidth - sizeAtCapture.w) <= 1) return;
      requestAnimationFrame(restoreAnchor);
    }).observe(ed);
  }

  // Late-arriving fonts can change line breaks; keep the place if that happens after the edition is shown.
  if (document.fonts && document.fonts.addEventListener) {
    document.fonts.addEventListener('loadingdone', function () { requestAnimationFrame(function () { restoreAnchor(); }); });
  }

  // ---- Taps: links and "Go deeper" -----------------------------------------------------------

  ed.addEventListener('click', function (e) {
    var target = e.target;
    if (!target || !target.closest) return;

    var link = target.closest('a[href]');
    if (link) {
      e.preventDefault();
      var href = link.getAttribute('href') || '';
      if (/^https?:\/\//i.test(href)) post({ t: 'link', url: href });
      else if (href.charAt(0) === '#') jumpToId(href.slice(1));
      return;   // any other scheme (javascript:, data:, file:, intent:) is ignored
    }

    var summary = target.closest('details.deeper > summary');
    if (summary) {
      e.preventDefault();
      toggleDetails(summary.parentNode);
    }
  });

  function jumpToId(id) {
    var el = id ? document.getElementById(id) : null;
    if (!el) return;
    window.scrollTo(0, Math.max(0, el.getBoundingClientRect().top + window.scrollY - insets.top - 8));
    captureAnchor();
    report(true);
  }

  // Expands or collapses a "Go deeper" section with a short height animation. The DOM is not changed
  // (no wrapper elements), because that would change which elements count as reading blocks.
  function toggleDetails(d) {
    var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    var summary = d.querySelector('summary');
    var opening = !d.open;
    if (d._anim) { d._anim.cancel(); d._anim = null; }

    if (reduce || !d.animate) { d.open = opening; return; }

    var from = d.offsetHeight;
    if (opening) d.open = true;
    var to = opening ? d.offsetHeight : summary.offsetHeight;
    d.style.overflow = 'hidden';
    var anim = d.animate(
      [{ height: from + 'px' }, { height: to + 'px' }],
      { duration: 220, easing: 'cubic-bezier(.2,.8,.2,1)' }
    );
    d._anim = anim;
    var done = function () {
      if (d._anim !== anim) return;
      d._anim = null;
      d.style.overflow = '';
      if (!opening) d.open = false;
    };
    anim.onfinish = done;
    anim.oncancel = function () { d.style.overflow = ''; };
  }

  // ---- Older / newer ------------------------------------------------------------------------

  function renderFoot() {
    var old = foot.querySelector('.nav');
    if (old) old.remove();
    if (nav && (nav.older || nav.newer)) {
      var row = document.createElement('div');
      row.className = 'nav';
      row.appendChild(navButton('Older', nav.older));
      row.appendChild(navButton('Newer', nav.newer));
      foot.appendChild(row);
    }
    foot.hidden = !foot.firstChild;
  }

  function navButton(label, target) {
    var b = document.createElement('button');
    b.type = 'button';
    var small = document.createElement('small');
    small.textContent = label;
    var span = document.createElement('span');
    b.appendChild(small);
    b.appendChild(span);
    if (target) {
      span.textContent = target.label + ' · ' + target.title;
      b.addEventListener('click', function () { post({ t: 'nav', id: target.id }); });
    } else {
      b.disabled = true;
    }
    return b;
  }

  // ---- Commands from the app -----------------------------------------------------------------

  function setTheme(vars) {
    keepPlace(function () {
      var style = root.style;
      for (var k in vars) {
        if (!Object.prototype.hasOwnProperty.call(vars, k) || !/^--[a-z0-9-]+$/.test(k)) continue;
        var v = String(vars[k]);
        // Colours, sizes and font names only. Anything that could fetch a file or break out of the declaration is dropped.
        if (/[;{}\\<>]|url\(|@import|expression/i.test(v)) continue;
        style.setProperty(k, v);
      }
      if (vars['color-scheme']) root.dataset.theme = vars['color-scheme'];
    });
  }

  function setFontSize(px) {
    var n = Number(px);
    if (!(n >= 10 && n <= 40)) return;
    keepPlace(function () { root.style.setProperty('--ed-fs', n + 'px'); });
  }

  function setMeasure(css) {
    if (!/^[0-9.]+(rem|ch|px|em)$/.test(String(css))) return;
    keepPlace(function () { root.style.setProperty('--measure', String(css)); });
  }

  function setInsets(i) {
    keepPlace(function () {
      ['top', 'bottom', 'left', 'right'].forEach(function (side) {
        var v = Number(i && i[side]);
        insets[side] = v >= 0 ? v : 0;
        root.style.setProperty('--inset-' + side, insets[side] + 'px');
      });
    });
  }

  function setNav(n) {
    nav = n || null;
    renderFoot();
  }

  window.DeskReader = {
    load: load,
    setTheme: setTheme,
    setFontSize: setFontSize,
    setMeasure: setMeasure,
    setInsets: setInsets,
    setNav: setNav,
    scrollToBlock: scrollToBlock,
    scrollToAnchor: function (a) { beforeJump(a.block); scrollToAnchor(a); captureAnchor(); report(true); },
    blockSelector: BLOCK_SELECTOR,
    // For desk.js, which adds quizzes, helpers and read-aloud on top of this file.
    _post: post,
    _keepPlace: keepPlace,
    _recapture: function () { captureAnchor(); report(true); },
    _anchorBlock: function () { settle(); var b = firstVisibleBlock(); return b ? b.i : null; }
  };

  post({ t: 'shell' });
})();
