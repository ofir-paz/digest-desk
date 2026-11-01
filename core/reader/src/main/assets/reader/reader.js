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
  var anchor = null;          // { el, i, off }: the first block that is still on screen, and where its top is
  var currentId = null;
  var nav = null;
  var loadToken = 0;
  var insets = { top: 0, bottom: 0, left: 0, right: 0 };
  var lastWidth = 0;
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
        window.scrollTo(0, 0);
        void ed.offsetHeight;    // layout now, so the fonts the page uses start loading
        return fontsReady().then(function () {
          if (token !== loadToken) return;
          if (opts.anchor) scrollToAnchor(opts.anchor);
          captureAnchor();
          lastWidth = ed.clientWidth;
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

  // The first block whose bottom is below the top of the screen, and where its top edge is (can be negative).
  function captureAnchor() {
    for (var i = 0; i < blocks.length; i++) {
      var r = blocks[i].getBoundingClientRect();
      if (r.height && r.bottom > 4) {
        anchor = { el: blocks[i], i: i, off: r.top };
        return;
      }
    }
    anchor = null;
  }

  // Puts the anchored block back where it was on screen, after anything changed the layout.
  function restoreAnchor() {
    if (!anchor || !anchor.el.isConnected) return;
    var delta = anchor.el.getBoundingClientRect().top - anchor.off;
    if (Math.abs(delta) > 0.5) window.scrollBy(0, delta);
  }

  // Runs a change that can reflow the page (theme, text size, insets) and keeps the reader's place.
  function keepPlace(change) {
    captureAnchor();
    change();
    var a = anchor;
    requestAnimationFrame(function () {
      anchor = a;
      restoreAnchor();
      requestAnimationFrame(function () { captureAnchor(); report(false); });
    });
  }

  function scrollToAnchor(a) {
    var el = blocks[a.block];
    if (!el) return;
    var delta = el.getBoundingClientRect().top - (a.offset || 0);
    window.scrollBy(0, delta);
  }

  function scrollToBlock(index) {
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

  window.addEventListener('scroll', function () {
    if (frame) return;
    frame = requestAnimationFrame(function () {
      frame = 0;
      captureAnchor();
      report(false);
    });
  }, { passive: true });

  // A width change (fold, unfold, sidebar, rotation) reflows the text. Put the same paragraph back where it was.
  if (window.ResizeObserver) {
    new ResizeObserver(function () {
      var w = ed.clientWidth;
      if (!anchor || Math.abs(w - lastWidth) <= 1) { lastWidth = w; return; }
      lastWidth = w;
      requestAnimationFrame(restoreAnchor);
    }).observe(ed);
  }

  // Late-arriving fonts can change line breaks; keep the place if that happens after the edition is shown.
  if (document.fonts && document.fonts.addEventListener) {
    document.fonts.addEventListener('loadingdone', function () { requestAnimationFrame(restoreAnchor); });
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
    foot.textContent = '';
    if (!nav || (!nav.older && !nav.newer)) { foot.hidden = true; return; }
    var row = document.createElement('div');
    row.className = 'nav';
    row.appendChild(navButton('Older', nav.older));
    row.appendChild(navButton('Newer', nav.newer));
    foot.appendChild(row);
    foot.hidden = false;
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
    scrollToAnchor: function (a) { scrollToAnchor(a); captureAnchor(); report(true); },
    blockSelector: BLOCK_SELECTOR
  };

  post({ t: 'shell' });
})();
