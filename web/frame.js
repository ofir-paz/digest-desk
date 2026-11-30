/* Digest Desk web reader: the bridge inside the edition frame (frame.html).
 *
 * The reader page itself is the app's own (core/reader/src/main/assets/reader), unchanged. In the app it fetches
 * /edition/<id>.html from the app and talks through window.DeskBridge; here both come from the parent page:
 *  - the parent posts {cmd: 'load', id, html, ...}; the page's fetch of /edition/<id>.html is answered from that
 *    message, and every other fetch fails (the frame's policy blocks the network too);
 *  - the page's messages go to the parent with postMessage, which treats them as untrusted.
 *
 * It refuses to work unless it really is the sandboxed frame: an opaque origin with a parent. Opened on its own,
 * or framed without the sandbox, it would share the site's origin (and storage), so it accepts nothing.
 */
(function () {
  'use strict';
  if (window.origin !== 'null' || window.parent === window) return;

  var parentWin = window.parent;
  var page = null;   // {id, html}: the one edition this frame shows

  window.fetch = function (url) {
    var m = /^\/edition\/([^/?#]+)\.html$/.exec(String(url));
    if (m && page && decodeURIComponent(m[1]) === page.id) {
      return Promise.resolve(new Response(page.html, { status: 200, headers: { 'Content-Type': 'text/html' } }));
    }
    return Promise.reject(new TypeError('The reader has no network'));
  };

  function send(msg) { parentWin.postMessage(typeof msg === 'string' ? msg : JSON.stringify(msg), '*'); }

  window.DeskBridge = {
    postMessage: function (s) {
      send(String(s));
      // Once the edition is in place, also send its outline (same rules as the app's EditionParser.buildOutline).
      try { if (JSON.parse(s).t === 'ready') send({ t: 'outline', id: page && page.id, items: outline() }); } catch (e) { /* not JSON */ }
    }
  };

  function outline() {
    var ed = document.getElementById('ed');
    var items = [];
    var first = ed.querySelector('[data-b]');
    if (!first) return items;
    var mast = ed.querySelector('header.mast h1');
    items.push({ title: (mast && mast.textContent.trim()) || 'Overview', kind: 'overview', block: Number(first.getAttribute('data-b')) });
    var hs = ed.querySelectorAll('h2.h2[data-b]');
    for (var i = 0; i < hs.length && items.length < 80; i++) {
      var h = hs[i];
      var title = h.textContent.replace(/\s+/g, ' ').trim();
      var kind = h.closest('.mcq, .quiz') ? 'quiz'
        : (h.parentElement && h.parentElement.matches('section.deep')) ? 'deep'
        : /^quick takes/i.test(title) ? 'quick'
        : 'other';
      items.push({ title: title.replace(/^\d+[.)]\s*/, '').slice(0, 200), kind: kind, block: Number(h.getAttribute('data-b')) });
    }
    return items;
  }

  // Ctrl+\ (or Cmd+\) toggles the library even while the edition has the keyboard.
  window.addEventListener('keydown', function (e) {
    if ((e.ctrlKey || e.metaKey) && e.key === '\\') { e.preventDefault(); send({ t: 'key', key: 'sidebar' }); }
  });

  // reader.js says 'shell' before desk.js has run, so commands wait until every script on the page has.
  window.addEventListener('message', function (e) {
    if (e.source !== parentWin) return;
    var m = e.data;
    if (document.readyState === 'loading') {
      document.addEventListener('DOMContentLoaded', function () { handle(m); });
    } else {
      handle(m);
    }
  });

  function handle(m) {
    var R = window.DeskReader;
    if (!m || typeof m !== 'object' || !R) return;
    switch (m.cmd) {
      case 'load':
        // One edition per frame: the parent makes a fresh frame for each one.
        if (page || typeof m.id !== 'string' || typeof m.html !== 'string') return;
        page = { id: m.id, html: m.html };
        if (m.extras && R.setExtras) R.setExtras(m.extras);
        R.load(m.id, { nav: m.nav || null, anchor: m.anchor || null });
        break;
      case 'theme': R.setTheme(m.vars || {}); break;
      case 'fontSize': R.setFontSize(m.px); break;
      case 'measure': R.setMeasure(m.css); break;
      case 'jump': if (Number.isInteger(m.block) && m.block >= 0) R.scrollToBlock(m.block); break;
    }
  }
})();
