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

  window.DeskBridge = {
    postMessage: function (s) { parentWin.postMessage(String(s), '*'); }
  };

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
    }
  }
})();
