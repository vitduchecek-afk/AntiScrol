/*
 * AntiScrol page script. Injected at document start into every page the WebView loads.
 *
 * It decides nothing itself. Every URL change is reported to the app (AntiScrolBridge),
 * the app answers with a verdict, and this script only applies it: it refuses blocked
 * in-page navigations, hides the feed, hides the site's own bottom bar and keeps a reel
 * somebody sent from turning into an endless row of reels. Selectors and CSS come from rules.json (bridge.getConfig());
 * the values below are fallbacks for when a key is missing.
 *
 * Performance matters: the site itself is heavy, so this script never does layout work on
 * every frame. DOM checks are throttled, and the touch listener that can cancel a scroll
 * (which makes the browser wait for JavaScript on every touch) is only attached while
 * scrolling really is locked.
 */
(function () {
  'use strict';

  if (window.top !== window.self) return;
  if (window.__antiscrol) return;
  var bridge = window.AntiScrolBridge;
  if (!bridge || typeof bridge.check !== 'function') return;

  var BASE_CSS =
    '#antiscrol-cover{position:fixed;left:0;right:0;bottom:0;top:0;z-index:2147483000;' +
    'background:#fff;color:#6b6b6b;display:none;align-items:flex-start;justify-content:center;' +
    'box-sizing:border-box;padding:56px 32px 0;text-align:center;' +
    'font:15px/1.45 system-ui,-apple-system,Roboto,sans-serif;touch-action:none}' +
    '#antiscrol-cover .as-badge{width:64px;height:64px;margin:0 auto 18px;border-radius:50%;' +
    'display:flex;align-items:center;justify-content:center;font-size:30px;' +
    'background:rgba(31,94,78,.10);color:#1f5e4e}' +
    '#antiscrol-cover .as-title{font-size:20px;font-weight:650;color:#161616;margin-bottom:6px;letter-spacing:-.01em}' +
    '#antiscrol-cover .as-sub{max-width:300px;margin:0 auto}' +
    '@media (prefers-color-scheme:dark){#antiscrol-cover{background:#000;color:#a3a3a3}' +
    '#antiscrol-cover .as-title{color:#f2f2f2}#antiscrol-cover .as-badge{background:rgba(142,216,191,.14);color:#8ed8bf}}' +
    'html[data-antiscrol-mode="content"] .antiscrol-hidden,' +
    'html[data-antiscrol-mode="reelsViewer"] .antiscrol-hidden' +
    '{visibility:hidden!important;pointer-events:none!important}' +
    'html[data-antiscrol-nav="hide"] .antiscrol-nav-hidden{display:none!important}' +
    'html[data-antiscrol-curtain] article{visibility:hidden!important}' +
    '#antiscrol-cover.as-curtain{pointer-events:none}#antiscrol-cover.as-curtain>div{display:none}';

  var DEFAULTS = {
    css: {
      global: 'a[href="/explore/"],a[href="/reels/"]{display:none!important}',
      home: 'article{visibility:hidden!important}html,body{overflow:hidden!important;overscroll-behavior:none!important}',
      reelsViewer: 'html,body{overflow:hidden!important;overscroll-behavior:none!important}',
      blocked: 'html{visibility:hidden!important}'
    },
    selectors: {
      storyTray: ['[role="menu"]'],
      dialog: ['[role="dialog"]'],
      leak: ['article', 'img', 'video'],
      addStory: [],
      bottomNav: []
    },
    navLinkHrefs: ['/', '/explore/', '/reels/', '/direct/inbox/'],
    hideNavModes: ['home', 'feed', 'stories', 'direct', 'create', 'profile', 'content', 'reelsViewer'],
    contentLinkPattern: '/(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)',
    addStoryTextPattern: 'your story|add to (?:your )?story',
    lockScrollModes: ['home', 'reelsViewer'],
    reelLockModes: ['content', 'reelsViewer', 'direct', 'profile'],
    // Addresses that show one reel: locked even before its video is found.
    reelPathPattern: '/(?:reel|reels|tv)/[A-Za-z0-9_-]+/?$',
    reelMinWidthRatio: 0.85,
    reelMinHeightRatio: 0.72,
    curtainMaxMs: 4000,
    safeTopPx: 56,
    trayPadPx: 30,
    leakMinWidthRatio: 0.45,
    texts: {
      coverTitle: 'Tady scrollování končí',
      cover: 'Feed je skrytý.',
      coverSafe: 'Feed je skrytý (bezpečný režim).'
    }
  };

  var MIN_GAP_MS = 150;       // at most ~6 DOM checks per second
  var NAV_SCAN_GAP_MS = 300;  // looking for the site's bottom bar costs style work

  var cfg = DEFAULTS;
  var mode = 'plain';      // plain | home | feed | stories | direct | create | profile | content | reelsViewer | blocked
  var contentId = null;    // id of the one post/reel the user may see in content modes
  var lastHref = null;
  var styleDirty = true;
  var startedAt = Date.now();

  function isObject(v) { return v !== null && typeof v === 'object' && !Array.isArray(v); }

  function merge(base, extra) {
    var out = {}, k;
    for (k in base) out[k] = base[k];
    if (!isObject(extra)) return out;
    for (k in extra) {
      if (!Object.prototype.hasOwnProperty.call(extra, k)) continue;
      out[k] = isObject(base[k]) && isObject(extra[k]) ? merge(base[k], extra[k]) : extra[k];
    }
    return out;
  }

  function loadConfig() {
    try {
      cfg = merge(DEFAULTS, JSON.parse(String(bridge.getConfig() || '{}')));
    } catch (e) {
      cfg = DEFAULTS;
    }
    styleDirty = true;
    navQuery = null;
  }

  function list(v) { return Array.isArray(v) ? v : []; }

  function report(event, detail) {
    try { bridge.report(String(event), String(detail || '')); } catch (e) { /* ignore */ }
  }

  // ---------------------------------------------------------------- verdicts

  function applyVerdict(verdict) {
    var parts = String(verdict || '').split(':');
    var newMode = 'plain', newId = null;
    if (parts[0] === 'allow') {
      newMode = parts[1] || 'plain';
      newId = parts[2] || null;
    } else if (parts[0] === 'block' || parts[0] === 'external') {
      newMode = 'blocked';
    }
    if (newMode !== mode || newId !== contentId) {
      if (mode === 'home' && newMode !== 'home') {
        if (newMode === 'plain' || newMode === 'feed' || newMode === 'blocked') dropCurtain();
        else raiseCurtain();
      }
      mode = newMode;
      contentId = newId;
      styleDirty = true;
      navRetryUntil = Date.now() + 5000;
      reelPin = null;
      updateReelLock();
      updateLockListeners();
    }
  }

  /** The location changed (or may have): tell the app and apply its answer. */
  function commitLocation(force) {
    var href = location.href;
    if (!force && href === lastHref) return;
    lastHref = href;
    try { applyVerdict(bridge.commit(href)); } catch (e) { /* ignore */ }
    enforce();
  }

  /** Re-asks without side effects; catches e.g. logging in without a URL change. */
  function recheck() {
    var before = mode;
    try { applyVerdict(bridge.check(location.href)); } catch (e) { /* ignore */ }
    if (mode !== before) enforce();
  }

  // ---------------------------------------------------------------- navigation

  /** Asks the app before an in-page navigation. Returns false when it must not happen. */
  function navigationAllowed(url) {
    if (url === undefined || url === null) return true;
    var abs;
    try { abs = new URL(String(url), location.href).href; } catch (e) { return true; }
    if (abs === location.href) return true;
    var verdict;
    try { verdict = String(bridge.check(abs)); } catch (e) { return true; }
    if (verdict.indexOf('allow') === 0) {
      if (!handedOver('handOver', abs)) return true;
      // The site may still draw the page it asked for before the app moves on: no posts, please.
      var root = document.documentElement;
      root.setAttribute('data-antiscrol-curtain', 'on');
      setTimeout(function () { if (!curtainUntil) root.removeAttribute('data-antiscrol-curtain'); }, 2500);
      return false;
    }
    try { bridge.blocked(abs); } catch (e) { /* ignore */ }
    return false;
  }

  /**
   * Stories and messages live in two separate pages that the app keeps side by side. When this
   * page wants to go to what belongs to the other one, the app shows that one instead.
   */
  function handedOver(method, url) {
    if (typeof bridge[method] !== 'function') return false;
    try { return bridge[method](url) === true; } catch (e) { return false; }
  }

  window.addEventListener('click', function (e) {
    var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
    if (!a || a.origin !== location.origin) return;
    if (a.pathname !== '/' && a.pathname.indexOf('/direct/') !== 0) return;
    if (!handedOver('openTab', a.href)) return;
    e.preventDefault();
    e.stopImmediatePropagation();
  }, true);

  function wrapHistory(name) {
    var proto = window.History && window.History.prototype;
    if (!proto) return;
    var original = proto[name];
    if (typeof original !== 'function' || original.__antiscrol) return;
    var wrapped = function (state, title, url) {
      // A blocked page never enters the history, so the back button cannot land on it.
      if (!navigationAllowed(url)) return undefined;
      var result = original.apply(this, arguments);
      commitLocation(false);
      return result;
    };
    wrapped.__antiscrol = true;
    try { proto[name] = wrapped; } catch (e) { /* ignore */ }
  }

  wrapHistory('pushState');
  wrapHistory('replaceState');
  window.addEventListener('popstate', function () { commitLocation(false); }, true);
  window.addEventListener('hashchange', function () { commitLocation(false); }, true);
  window.addEventListener('pageshow', function () { commitLocation(true); }, true);

  /**
   * Switches to `path` the way a tap on the site's own link would: the single-page app
   * swaps the view without reloading everything. Returns false when no such link exists.
   */
  function go(path) {
    var links = queryAll('a[href="' + String(path).replace(/["\\]/g, '') + '"]');
    for (var i = 0; i < links.length; i++) {
      if (cover && cover.contains(links[i])) continue;
      try {
        links[i].click();
        return true;
      } catch (e) { /* try the next one */ }
    }
    return false;
  }

  // ---------------------------------------------------------------- CSS

  var sheet = null;
  var styleEl = null;

  function applyCss(css) {
    // A constructed stylesheet is not subject to the page's Content-Security-Policy.
    try {
      if (!sheet) sheet = new CSSStyleSheet();
      var adopted = Array.from(document.adoptedStyleSheets || []);
      if (adopted.indexOf(sheet) < 0) document.adoptedStyleSheets = adopted.concat([sheet]);
      sheet.replaceSync(css);
      return;
    } catch (e) {
      sheet = null;
    }
    var root = document.documentElement;
    if (!root) return;
    if (!styleEl || !styleEl.isConnected) {
      styleEl = document.createElement('style');
      styleEl.id = 'antiscrol-style';
      (document.head || root).appendChild(styleEl);
    }
    if (styleEl.textContent !== css) styleEl.textContent = css;
  }

  function styleDetached() {
    if (sheet) {
      var adopted = document.adoptedStyleSheets;
      return !adopted || adopted.indexOf(sheet) < 0;
    }
    return !styleEl || !styleEl.isConnected;
  }

  function ensureStyle() {
    var root = document.documentElement;
    if (!root) return;
    if (root.getAttribute('data-antiscrol-mode') !== mode) root.setAttribute('data-antiscrol-mode', mode);
    var nav = list(cfg.hideNavModes).indexOf(mode) >= 0 ? 'hide' : 'show';
    if (root.getAttribute('data-antiscrol-nav') !== nav) root.setAttribute('data-antiscrol-nav', nav);
    if (!styleDirty && !styleDetached()) return;
    var css = cfg.css || {};
    applyCss(BASE_CSS + '\n' + (css.global || '') + '\n' + (css[mode] || ''));
    styleDirty = false;
  }

  // ---------------------------------------------------------------- helpers

  function isVisible(el) {
    var r = el.getBoundingClientRect();
    if (r.width <= 0 || r.height <= 0) return false;
    var cs = getComputedStyle(el);
    return cs.visibility !== 'hidden' && cs.display !== 'none' && cs.opacity !== '0';
  }

  function queryAll(selector) {
    try { return document.querySelectorAll(selector); } catch (e) { return []; }
  }

  function closestAny(el, selectors) {
    if (!el || typeof el.closest !== 'function') return null;
    for (var i = 0; i < selectors.length; i++) {
      try {
        var hit = el.closest(selectors[i]);
        if (hit) return hit;
      } catch (e) { /* invalid selector */ }
    }
    return null;
  }

  function dialogOpen() {
    var selectors = list(cfg.selectors.dialog);
    for (var i = 0; i < selectors.length; i++) {
      var els = queryAll(selectors[i]);
      for (var j = 0; j < els.length; j++) if (isVisible(els[j])) return true;
    }
    return false;
  }

  // ---------------------------------------------------------------- the site's bottom bar

  var navEl = null;
  var navScanAt = 0;
  var navQuery = null;
  var navRetryUntil = 0;   // keep looking for a while after a page change, then only on DOM changes

  function navLinkQuery() {
    if (navQuery === null) {
      navQuery = list(cfg.navLinkHrefs).map(function (h) {
        return 'a[href="' + String(h).replace(/["\\]/g, '') + '"]';
      }).join(',');
    }
    return navQuery;
  }

  /** The site's own tab bar: a full-width bar fixed to the bottom with several tab links. */
  function findNav() {
    var i, els;
    var selectors = list(cfg.selectors.bottomNav);
    for (i = 0; i < selectors.length; i++) {
      els = queryAll(selectors[i]);
      if (els.length) return els[0];
    }
    var q = navLinkQuery();
    if (!q) return null;
    var vw = window.innerWidth, vh = window.innerHeight;
    var links = queryAll(q);
    for (i = 0; i < links.length && i < 40; i++) {
      var el = links[i].parentElement;
      for (var depth = 0; el && el !== document.body && depth < 12; depth++, el = el.parentElement) {
        var pos = getComputedStyle(el).position;
        if (pos !== 'fixed' && pos !== 'sticky') continue;
        var r = el.getBoundingClientRect();
        if (r.width >= vw * 0.8 && r.bottom >= vh - 6 && r.top >= vh * 0.6 && el.querySelectorAll(q).length >= 2) {
          return el;
        }
        break;
      }
    }
    return null;
  }

  function hideNav() {
    if (list(cfg.hideNavModes).indexOf(mode) < 0) return;
    if (navEl && navEl.isConnected && navEl.classList.contains('antiscrol-nav-hidden')) return;
    if (!document.body) return;
    var now = Date.now();
    if (now - navScanAt < NAV_SCAN_GAP_MS) return;
    navScanAt = now;
    var el = findNav();
    if (el) {
      el.classList.add('antiscrol-nav-hidden');
      navEl = el;
    } else if (timer === null && now < navRetryUntil) {
      // Not rendered yet: look again soon, without waiting for the next page change.
      setTimeout(schedule, NAV_SCAN_GAP_MS);
    }
  }

  // ---------------------------------------------------------------- home: stories only

  var cover = null;
  var coverTitle = null;
  var coverText = null;
  var coverState = '';
  var trayRect = null;
  var safeReported = false;

  // The curtain: the address changes before the site draws the new view, so for a moment the
  // home page is still on screen although its rules are off. The cover stays until it is gone.
  var curtainUntil = 0;
  var curtainOld = [];

  function raiseCurtain() {
    if (!document.body) return;
    curtainOld = [];
    var posts = queryAll(list(cfg.selectors.leak).join(',') || 'article');
    var vw = window.innerWidth;
    for (var i = 0; i < posts.length && curtainOld.length < 12; i++) {
      var r = posts[i].getBoundingClientRect();
      if (r.width >= vw * (Number(cfg.leakMinWidthRatio) || 0.45) && r.height >= 80) curtainOld.push(posts[i]);
    }
    if (!curtainOld.length) return;
    curtainUntil = Date.now() + (Number(cfg.curtainMaxMs) || 4000);
    document.documentElement.setAttribute('data-antiscrol-curtain', 'on');
    ensureCover().classList.add('as-curtain');
    setTimeout(checkCurtain, 40);
  }

  function dropCurtain() {
    if (!curtainUntil) return;
    curtainUntil = 0;
    curtainOld = [];
    document.documentElement.removeAttribute('data-antiscrol-curtain');
    if (cover) cover.classList.remove('as-curtain');
  }

  /** Is what lies under (x, y) still the old home page? */
  function oldViewAt(x, y, old) {
    var els = document.elementsFromPoint(x, y);
    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (cover && (el === cover || cover.contains(el))) continue;
      for (var j = 0; j < old.length; j++) if (el.contains(old[j]) || old[j].contains(el)) return true;
      return false;
    }
    return true;
  }

  function checkCurtain() {
    if (!curtainUntil) return;
    var old = curtainOld.filter(function (el) {
      return el.isConnected && el.getBoundingClientRect().height > 0;
    });
    var x = window.innerWidth / 2, vh = window.innerHeight;
    if (!old.length || Date.now() > curtainUntil ||
        (!oldViewAt(x, vh * 0.45, old) && !oldViewAt(x, vh * 0.7, old))) {
      dropCurtain();
      updateCover();
    } else {
      setTimeout(checkCurtain, 40);
    }
  }

  /** Finds the stories row. Returns {top, bottom} in viewport pixels, or null. */
  function findTray() {
    var vw = window.innerWidth, i, j, r;
    var selectors = list(cfg.selectors.storyTray);
    for (i = 0; i < selectors.length; i++) {
      var els = queryAll(selectors[i]);
      for (j = 0; j < els.length; j++) {
        r = els[j].getBoundingClientRect();
        if (r.height >= 40 && r.height <= 280 && r.width >= vw * 0.5 && r.top < 420 && r.bottom > 0) {
          return { top: r.top, bottom: r.bottom };
        }
      }
    }
    // Fallback that does not depend on markup: story rings are small square canvases near the top.
    var canvases = document.querySelectorAll('canvas');
    var top = Infinity, bottom = -Infinity, found = 0;
    for (i = 0; i < canvases.length; i++) {
      r = canvases[i].getBoundingClientRect();
      if (r.width >= 36 && r.width <= 130 && Math.abs(r.width - r.height) <= 8 && r.top < 420 && r.bottom > 0) {
        found++;
        top = Math.min(top, r.top);
        bottom = Math.max(bottom, r.bottom);
      }
    }
    if (found > 0) return { top: top - 8, bottom: bottom + (Number(cfg.trayPadPx) || 0) };
    return null;
  }

  /** Is something feed-like visible below `top` although the CSS should have hidden it? */
  function leakBelow(top) {
    var selectors = list(cfg.selectors.leak);
    if (!selectors.length) return false;
    var els = queryAll(selectors.join(','));
    var vw = window.innerWidth, vh = window.innerHeight;
    var minWidth = vw * (Number(cfg.leakMinWidthRatio) || 0.45);
    var dialogs = list(cfg.selectors.dialog);
    for (var i = 0; i < els.length && i < 400; i++) {
      var el = els[i];
      var r = el.getBoundingClientRect();
      if (r.width < minWidth || r.height < 80) continue;
      if (r.bottom <= top + 4 || r.top >= vh) continue;
      if (closestAny(el, dialogs)) continue;
      if (!isVisible(el)) continue;
      return true;
    }
    return false;
  }

  function ensureCover() {
    if (cover && cover.isConnected) return cover;
    cover = document.createElement('div');
    cover.id = 'antiscrol-cover';
    var inner = document.createElement('div');
    var badge = document.createElement('div');
    badge.className = 'as-badge';
    badge.textContent = '\u2713';
    coverTitle = document.createElement('div');
    coverTitle.className = 'as-title';
    coverText = document.createElement('div');
    coverText.className = 'as-sub';
    inner.appendChild(badge);
    inner.appendChild(coverTitle);
    inner.appendChild(coverText);
    cover.appendChild(inner);
    document.documentElement.appendChild(cover);
    coverState = '';
    return cover;
  }

  function updateCover() {
    if (!document.documentElement || !document.body) return;
    if (mode !== 'home') {
      trayRect = null;
      if (curtainUntil) return;
      if (cover && coverState !== 'off') {
        cover.style.setProperty('display', 'none');
        coverState = 'off';
      }
      return;
    }
    dropCurtain();
    var c = ensureCover();
    trayRect = findTray();
    var vh = window.innerHeight;
    // Safe mode: without a stories row to anchor to, cover everything below the header.
    var top = trayRect ? Math.max(0, Math.min(Math.round(trayRect.bottom), vh)) : (Number(cfg.safeTopPx) || 0);
    // A dialog (cookie consent, "save login info") must stay usable. The cover is lifted
    // for it only while the CSS really hides the feed behind the dialog.
    var show = !dialogOpen() || leakBelow(top);
    var text = trayRect ? cfg.texts.cover : cfg.texts.coverSafe;
    var bg = '';
    try {
      var bodyBg = getComputedStyle(document.body).backgroundColor;
      if (bodyBg && bodyBg !== 'transparent' && bodyBg !== 'rgba(0, 0, 0, 0)') bg = bodyBg;
    } catch (e) { /* ignore */ }

    var state = [show ? 'on' : 'hidden', top, text, bg].join('|');
    if (state !== coverState) {
      c.style.setProperty('top', top + 'px');
      c.style.setProperty('display', show ? 'flex' : 'none');
      if (bg) c.style.setProperty('background', bg);
      coverTitle.textContent = cfg.texts.coverTitle || '';
      if (coverText.textContent !== text) coverText.textContent = text || '';
      coverState = state;
    }

    // Autoplaying feed videos must not keep playing behind the cover.
    var videos = document.querySelectorAll('article video');
    for (var i = 0; i < videos.length; i++) {
      try { if (!videos[i].paused) videos[i].pause(); } catch (e) { /* ignore */ }
    }

    if (!trayRect && !safeReported && document.readyState === 'complete' && Date.now() - startedAt > 6000) {
      safeReported = true;
      report('safeMode', 'stories row not found');
    }
  }

  // ---------------------------------------------------------------- reel / post from messages

  /** On a post or reel page, hides links to every other post or reel ("more like this"). */
  function hideOtherContent() {
    if (mode !== 'content' && mode !== 'reelsViewer') return;
    var re;
    try { re = new RegExp(cfg.contentLinkPattern); } catch (e) { return; }
    var links = document.querySelectorAll('a[href*="/p/"],a[href*="/reel"],a[href*="/tv/"]');
    for (var i = 0; i < links.length; i++) {
      var a = links[i];
      var m = re.exec(a.getAttribute('href') || '');
      var hide = !!(m && m[1] && m[1] !== contentId);
      if (a.classList.contains('antiscrol-hidden') !== hide) a.classList.toggle('antiscrol-hidden', hide);
    }
  }

  // Feed videos behind the cover would only cost data and battery, and make the page stutter.
  // The same while this page is in the background (the other tab is showing).
  var asleep = false;
  var pausedBySleep = [];
  (function () {
    var proto = window.HTMLMediaElement && window.HTMLMediaElement.prototype;
    var original = proto && proto.play;
    if (typeof original !== 'function') return;
    proto.play = function () {
      if (asleep || (mode === 'home' && this.closest && this.closest('article'))) {
        // What a browser answers when autoplay is not allowed; sites are ready for it.
        return Promise.reject(new DOMException('play() is not allowed now', 'NotAllowedError'));
      }
      return original.apply(this, arguments);
    };
  })();

  function setAsleep(value) {
    if (asleep === value) return;
    asleep = value;
    if (value) {
      pausedBySleep = Array.prototype.filter.call(queryAll('video,audio'), function (m) { return !m.paused; });
      pausedBySleep.forEach(function (m) { m.pause(); });
    } else {
      pausedBySleep.forEach(function (m) {
        var p = m.isConnected ? m.play() : null;
        if (p && p.catch) p.catch(function () { /* ignore */ });
      });
      pausedBySleep = [];
      commitLocation(false);
      enforce();
    }
  }

  function silenceBlockedPage() {
    if (mode !== 'blocked') return;
    var media = document.querySelectorAll('video,audio');
    for (var i = 0; i < media.length; i++) {
      try { media[i].pause(); } catch (e) { /* ignore */ }
    }
  }

  // ---------------------------------------------------------------- scroll lock

  function scrollLocked() {
    return !reelLocked && list(cfg.lockScrollModes).indexOf(mode) >= 0;
  }

  /** Scrolling stays possible inside dialogs (comments) and sideways in the stories row. */
  function scrollFree(target, clientY) {
    if (closestAny(target, list(cfg.selectors.dialog))) return true;
    if (mode === 'home' && trayRect && clientY >= trayRect.top && clientY <= trayRect.bottom) return true;
    return false;
  }

  function onTouchMove(e) {
    if (!scrollLocked()) return;
    var t = e.touches && e.touches[0];
    if (scrollFree(e.target, t ? t.clientY : -1)) return;
    if (e.cancelable) e.preventDefault();
  }

  function onWheel(e) {
    if (!scrollLocked()) return;
    if (scrollFree(e.target, e.clientY)) return;
    if (e.cancelable) e.preventDefault();
  }

  // Attached only while needed: a non-passive touch listener makes every scroll wait for
  // the page's (busy) main thread, which is what makes scrolling stutter.
  var lockListening = false;
  function updateLockListeners() {
    var want = scrollLocked();
    if (want === lockListening) return;
    lockListening = want;
    if (want) {
      document.addEventListener('touchmove', onTouchMove, { capture: true, passive: false });
      document.addEventListener('wheel', onWheel, { capture: true, passive: false });
    } else {
      document.removeEventListener('touchmove', onTouchMove, { capture: true });
      document.removeEventListener('wheel', onWheel, { capture: true });
    }
  }

  var SCROLL_KEYS = ['ArrowDown', 'ArrowUp', 'PageDown', 'PageUp', 'Home', 'End', ' '];
  document.addEventListener('keydown', function (e) {
    if (!scrollLocked() || SCROLL_KEYS.indexOf(e.key) < 0) return;
    var t = e.target;
    var tag = t && t.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || (t && t.isContentEditable)) return;
    if (closestAny(t, list(cfg.selectors.dialog))) return;
    e.preventDefault();
  }, true);

  // ---------------------------------------------------------------- one reel, not a row of them

  // A reel from a friend opens in a player that goes on to other reels when swiped. While such a
  // player is on screen, vertical swipes do not reach the site at all and the reel is held in
  // place. Scrolling the comments, tapping and swiping sideways still work.
  var reelLocked = false;
  var reelListening = false;
  var reelPin = null;      // {video, scroller, top, at}
  var gesture = null;      // {x, y, kind: null | 'free' | 'blocked'}

  var fullWidth = 0, fullHeight = 0;   // the tallest this window has been at its current width

  function isReelSized(r) {
    var vw = window.innerWidth, vh = window.innerHeight;
    // The keyboard makes the window short; a video in a message must not count as a player then.
    if (vw !== fullWidth) { fullWidth = vw; fullHeight = 0; }
    fullHeight = Math.max(fullHeight, vh);
    var tall = Math.max(fullHeight, vw > vh ? 0 : (window.screen && window.screen.height) * 0.85 || 0);
    if (r.width < vw * 0.45 && r.height < fullHeight * 0.95) return false;
    if ((mode !== 'content' || onReelPage()) && r.width >= vw * (Number(cfg.reelMinWidthRatio) || 0.85)) return true;
    return r.height >= tall * (Number(cfg.reelMinHeightRatio) || 0.72);
  }

  /** The reel-sized video that is on screen, or null. */
  function findReel() {
    var videos = document.getElementsByTagName('video');
    var vh = window.innerHeight, vw = window.innerWidth, best = null, bestSeen = 0;
    for (var i = 0; i < videos.length; i++) {
      var r = videos[i].getBoundingClientRect();
      if (!isReelSized(r)) continue;
      var seen = Math.min(r.bottom, vh) - Math.max(r.top, 0);
      if (seen < r.height * 0.4 || r.right <= vw * 0.3 || r.left >= vw * 0.7) continue;
      if (seen > bestSeen && isVisible(videos[i])) { best = videos[i]; bestSeen = seen; }
    }
    return best;
  }

  function onReelPage() {
    if (mode === 'reelsViewer') return true;
    if (mode !== 'content') return false;
    try { return new RegExp(cfg.reelPathPattern).test(location.pathname); } catch (e) { return false; }
  }

  function scrollsVertically(el) {
    if (el.scrollHeight <= el.clientHeight + 4) return false;
    var o = getComputedStyle(el).overflowY;
    return o === 'auto' || o === 'scroll';
  }

  function holdsReel(el) {
    var videos = el.getElementsByTagName('video');
    for (var i = 0; i < videos.length; i++) {
      if (videos[i].getBoundingClientRect().width >= window.innerWidth * 0.45) return true;
    }
    return false;
  }

  /** Comments and similar panels may scroll; what holds the reel may not. */
  function reelScrollFree(target) {
    var reel = findReel();
    for (var el = target; el && el !== document.body && el !== document.documentElement; el = el.parentElement) {
      if (holdsReel(el)) return false;
      if (scrollsVertically(el)) {
        // The player itself, before its video has loaded.
        if (!reel && el.clientHeight >= window.innerHeight * 0.8) return false;
        // The end of the comments must not carry on into the reels behind them.
        el.style.overscrollBehaviorY = 'contain';
        return true;
      }
      if (closestAny(el, list(cfg.selectors.dialog)) === el) return true;
    }
    return false;
  }

  function updateReelLock() {
    var reel = null, want = false;
    if (list(cfg.reelLockModes).indexOf(mode) >= 0 && document.body) {
      reel = findReel();
      want = !!reel || onReelPage();
    }
    if (want !== reelLocked) {
      reelLocked = want;
      updateLockListeners();
    }
    if (want !== reelListening) {
      reelListening = want;
      var act = want ? 'addEventListener' : 'removeEventListener';
      window[act]('touchstart', onReelStart, { capture: true, passive: true });
      window[act]('pointerdown', onReelStart, { capture: true, passive: true });
      window[act]('touchmove', onReelMove, { capture: true, passive: false });
      window[act]('pointermove', onReelMove, { capture: true, passive: true });
      window[act]('touchend', onReelEnd, { capture: true, passive: false });
      window[act]('pointerup', onReelEnd, { capture: true, passive: true });
      window[act]('wheel', onReelWheel, { capture: true, passive: false });
      window[act]('scroll', onReelScroll, { capture: true, passive: true });
      if (!want) gesture = null;
    }
    if (!reel) return;
    if (reelPin && reelPin.video.isConnected) {
      holdReel();
      return;
    }
    var scroller = reel.parentElement;
    while (scroller && scroller !== document.body && !scrollsVertically(scroller)) scroller = scroller.parentElement;
    if (!scroller || scroller === document.body) scroller = document.scrollingElement;
    // The player first moves to the reel that was opened; hold it only once it has settled.
    reelPin = { video: reel, scroller: scroller, top: null, at: Date.now() + 700 };
    setTimeout(settleReel, 750);
  }

  function settleReel() {
    if (!reelPin || reelPin.top !== null) return;
    if (Date.now() < reelPin.at) { setTimeout(settleReel, 100); return; }
    var shown = findReel();
    if (!shown) { reelPin = null; return; }
    reelPin.video = shown;
    reelPin.top = shown.getBoundingClientRect().top;
  }

  function holdReel() {
    var pin = reelPin;
    if (!pin || pin.top === null || !pin.scroller || !pin.video.isConnected) return;
    var off = pin.video.getBoundingClientRect().top - pin.top;
    // Small shifts are the layout breathing; another reel is most of a screen away.
    if (Math.abs(off) > 24) pin.scroller.scrollTop += off;
  }

  function onReelScroll(e) {
    if (reelPin && (e.target === reelPin.scroller || e.target === document)) holdReel();
  }

  window.addEventListener('resize', function () {
    // Keyboard, rotation: the reel's place on screen changes, find it again.
    if (reelPin) { reelPin.top = null; reelPin.at = Date.now() + 400; setTimeout(settleReel, 450); }
  }, true);

  function pointOf(e) {
    var t = (e.touches && e.touches[0]) || (e.changedTouches && e.changedTouches[0]) || e;
    return { x: t.clientX, y: t.clientY };
  }

  function onReelStart(e) {
    if (e.touches && e.touches.length > 1) return;
    if (e.type === 'touchstart' && gesture && Date.now() - gesture.at < 60) return;  // pointerdown came first
    var p = pointOf(e);
    gesture = { x: p.x, y: p.y, at: Date.now(), kind: reelScrollFree(e.target) ? 'free' : null };
  }

  /** The site has seen the finger go down: tell it the gesture is over, not that it moved. */
  function cancelForSite(e) {
    try {
      if (e.touches) {
        e.target.dispatchEvent(new TouchEvent('touchcancel', {
          bubbles: true, touches: [], targetTouches: [], changedTouches: Array.prototype.slice.call(e.touches)
        }));
      } else {
        e.target.dispatchEvent(new PointerEvent('pointercancel', { bubbles: true, pointerId: e.pointerId, pointerType: e.pointerType }));
      }
    } catch (err) { /* ignore */ }
  }

  function onReelMove(e) {
    if (e.type === 'pointermove' && e.pointerType === 'mouse' && !e.buttons) return;
    if (gesture && gesture.kind === 'free') return;
    if (e.touches && e.touches.length > 1) return;    // pinch
    var p = pointOf(e);
    if (!gesture) gesture = { x: p.x, y: p.y, at: 0, kind: reelScrollFree(e.target) ? 'free' : 'blocked' };
    if (gesture.kind === 'free') return;
    if (gesture.kind === null) {
      var dx = Math.abs(p.x - gesture.x), dy = Math.abs(p.y - gesture.y);
      if (dx < 6 && dy < 6) {
        if (e.touches && e.cancelable) e.preventDefault();
        return;
      }
      if (dx > dy * 1.2) { gesture.kind = 'free'; return; }
      gesture.kind = 'blocked';
    }
    var flag = e.touches ? 'touchCancelled' : 'pointerCancelled';
    if (!gesture[flag]) { gesture[flag] = true; cancelForSite(e); }
    if (e.cancelable) e.preventDefault();
    e.stopImmediatePropagation();
  }

  function onReelEnd(e) {
    var blocked = gesture && gesture.kind === 'blocked';
    if (e.type === 'touchend' || e.pointerType === 'mouse') gesture = null;
    if (!blocked) return;
    if (e.cancelable) e.preventDefault();
    e.stopImmediatePropagation();
  }

  function onReelWheel(e) {
    if (Math.abs(e.deltaX) > Math.abs(e.deltaY) || reelScrollFree(e.target)) return;
    if (e.cancelable) e.preventDefault();
    e.stopImmediatePropagation();
  }

  document.addEventListener('keydown', function (e) {
    if (!reelLocked || SCROLL_KEYS.indexOf(e.key) < 0 || e.key === ' ') return;
    var t = e.target, tag = t && t.tagName;
    if (tag === 'INPUT' || tag === 'TEXTAREA' || (t && t.isContentEditable)) return;
    if (t !== document.body && reelScrollFree(t)) return;
    e.preventDefault();
    e.stopImmediatePropagation();
  }, true);

  // ---------------------------------------------------------------- add story

  /** The page's own "your story" control, or null. */
  function findAddStory() {
    var el = null, i;
    var selectors = list(cfg.selectors.addStory);
    for (i = 0; i < selectors.length && !el; i++) {
      var found = queryAll(selectors[i]);
      for (var j = 0; j < found.length && !el; j++) if (isVisible(found[j])) el = found[j];
    }
    if (!el) {
      var re = null;
      try { re = new RegExp(cfg.addStoryTextPattern, 'i'); } catch (e) { re = null; }
      var candidates = re ? document.querySelectorAll('[role="button"],button,[aria-label]') : [];
      for (i = 0; i < candidates.length && !el; i++) {
        var c = candidates[i];
        if (cover && cover.contains(c)) continue;
        var label = (c.getAttribute('aria-label') || '') + ' ' + (c.textContent || '').slice(0, 80);
        if (!re.test(label) || !isVisible(c)) continue;
        if (c.getBoundingClientRect().top < 420) el = c;
      }
    }
    return el ? (closestAny(el, ['[role="button"]', 'button', 'a']) || el) : null;
  }

  /**
   * Where the "your story" control is, as JSON {x, y, vw} in CSS pixels, or ''.
   * The app taps that spot like a finger would: a file picker opens only for a real tap.
   */
  function addStoryTarget() {
    var el = findAddStory();
    if (!el) {
      report('addStory', 'notfound');
      return '';
    }
    var r = el.getBoundingClientRect();
    report('addStory', 'found');
    return JSON.stringify({ x: r.left + r.width / 2, y: r.top + r.height / 2, vw: window.innerWidth });
  }

  /** Fallback: a script click (works only where the site does not need a real tap). */
  function addStory() {
    var el = findAddStory();
    if (!el) {
      report('addStory', 'notfound');
      return false;
    }
    try { el.click(); } catch (e) { /* ignore */ }
    report('addStory', 'clicked');
    return true;
  }

  // ---------------------------------------------------------------- main loop

  function enforce() {
    try {
      ensureStyle();
      updateCover();
      hideNav();
      updateReelLock();
      hideOtherContent();
      silenceBlockedPage();
    } catch (e) { /* never break the page */ }
  }

  function needsDomWork() {
    return mode === 'home' || mode === 'content' || mode === 'reelsViewer' || mode === 'blocked' ||
      list(cfg.hideNavModes).indexOf(mode) >= 0;
  }

  // Throttled: at most one run per MIN_GAP_MS however much the page changes.
  var timer = null;
  var lastRun = 0;
  function schedule() {
    if (timer !== null) return;
    var wait = Math.max(0, MIN_GAP_MS - (Date.now() - lastRun));
    timer = setTimeout(function () {
      timer = null;
      lastRun = Date.now();
      enforce();
    }, wait);
  }

  var observer = null;
  function startObserver() {
    if (observer || !document.documentElement || typeof MutationObserver !== 'function') return;
    observer = new MutationObserver(function (mutations) {
      if (timer !== null || !needsDomWork()) return;
      for (var i = 0; i < mutations.length; i++) {
        var target = mutations[i].target;
        if (cover && (target === cover || cover.contains(target))) continue;
        schedule();
        return;
      }
    });
    observer.observe(document.documentElement, { childList: true, subtree: true });
  }

  var ticks = 0;
  setInterval(function () {
    if (document.hidden) return;
    ticks++;
    startObserver();
    commitLocation(false);            // catches navigations that bypass the history wrappers
    // Catches a login/logout that does not change the URL; only "/" depends on it.
    if (ticks % 2 === 0 && (mode === 'plain' || mode === 'home' || mode === 'feed')) recheck();
    enforce();
  }, 1000);

  document.addEventListener('DOMContentLoaded', function () { startObserver(); enforce(); }, true);
  window.addEventListener('scroll', function () { if (mode === 'home') schedule(); }, true);
  window.addEventListener('resize', schedule, true);

  Object.defineProperty(window, '__antiscrol', {
    value: {
      /** Re-reads rules.json and the verdict from the app (new rules, feed opened/closed). */
      refresh: function () { loadConfig(); recheck(); enforce(); },
      go: go,
      /** The app put this page in the background / brought it back. */
      sleep: function () { setAsleep(true); },
      wake: function () { setAsleep(false); },
      addStory: addStory,
      addStoryTarget: addStoryTarget,
      state: function () {
        return { mode: mode, contentId: contentId, tray: trayRect, cover: coverState, nav: !!(navEl && navEl.isConnected),
          reel: reelLocked, curtain: curtainUntil > 0, asleep: asleep };
      }
    },
    enumerable: false
  });

  loadConfig();
  updateLockListeners();
  startObserver();
  commitLocation(true);
  report('ready', mode);
})();
