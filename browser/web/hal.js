// The browser's side of the game: drawing (canvas), input, sound, text entry and saved data.
'use strict';
const HB = (() => {
  const cv = document.getElementById('game'), main = cv.getContext('2d', { alpha: false });
  const texs = [null]; let g = main, depth = { main: 0 }, cur = null;
  const TAU = Math.PI * 2, CAPS = ['butt', 'round', 'square'], JOINS = ['miter', 'round', 'bevel'];
  const css = new Map();
  const color = c => { let s = css.get(c); if (!s) { if (css.size > 20000) css.clear(); css.set(c, s = '#' + ((c << 8 | c >>> 24) >>> 0).toString(16).padStart(8, '0')); } return s; };
  const H = {};
  // ---- the screen
  let W = 0, HH = 0, dens = 1;
  function size() {
    const r = Math.min(devicePixelRatio || 1, 2) * (H.pixels || 1);
    const w = Math.max(1, Math.round(cv.clientWidth * r)), h = Math.max(1, Math.round(cv.clientHeight * r));
    if (w !== W || h !== HH) { W = cv.width = w; HH = cv.height = h; main.miterLimit = 4; }
    dens = r * Math.max(0.8, Math.min(1.6, Math.min(cv.clientWidth, cv.clientHeight) / 560)); H.ratio = r;
  }
  H.screenWidth = () => W; H.screenHeight = () => HH; H.screenDensity = () => dens; H.platformInit = size;
  // the whole screen where the browser allows it; an iPhone, or a press it doesn't trust (a controller's), only fills the page
  const stage = document.getElementById('stage'), root = document.documentElement, full = () => document.fullscreenElement || document.webkitFullscreenElement, wide = on => { root.classList.toggle('wide', on); told(); }, told = () => dispatchEvent(new Event('solarsim-fullscreen'));
  // opened from a phone's Home Screen: no browser around it, and nothing to leave. There the picture goes under the notch, the buttons don't
  const mode = m => matchMedia(`(display-mode: ${m})`).matches, home = navigator.standalone === true || mode('standalone') || mode('fullscreen') && /[?&]app\b/.test(location.search);
  const ios = /iPhone|iPad|iPod/.test(navigator.userAgent) || navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1;
  if (home) root.classList.add('wide'); if (home || ios) document.querySelector('meta[name=viewport]').content += ',viewport-fit=cover';
  // an iPhone has real fullscreen for nothing but videos, so there the button tells about the Home Screen
  const iphone = () => !home && !stage.requestFullscreen && !stage.webkitRequestFullscreen && H.touchDevice(), help = document.getElementById('homehelp');
  H.fullscreenMode = () => home ? 2 : !iphone() && (full() || root.classList.contains('wide')) ? 1 : 0;
  help.addEventListener('click', e => { if (e.target === help || e.target.value === 'ok') help.hidden = true; if (e.target.value === 'bar') { help.hidden = true; wide(!root.classList.contains('wide')); } cv.focus(); });
  // the safe zone, as in the installed iOS game: the world fills the screen, the controls keep clear of the notch, the corners and whatever the browser covers
  const edge = document.createElement('i'); edge.style.cssText = 'position:fixed;visibility:hidden;padding:env(safe-area-inset-top,0px) env(safe-area-inset-right,0px) env(safe-area-inset-bottom,0px) env(safe-area-inset-left,0px)'; document.body.append(edge);
  let safe = [0, 0, 0, 0]; const measure = () => {
    if (!home && !ios) return; const s = getComputedStyle(edge), v = window.visualViewport, whole = !v || Math.abs(v.scale - 1) > .01, r = stage.getBoundingClientRect(), n = x => parseFloat(x) || 0;
    if (ios && !ime.open && (window.scrollX || window.scrollY)) window.scrollTo(0, 0); // turning the phone can leave the page shifted
    const lie = innerWidth > innerHeight, round = ios && lie && window.screen.width && Math.max(window.screen.width, window.screen.height) / Math.min(window.screen.width, window.screen.height) > 2 ? 20 : 0; // phones with round corners, should the browser say nothing
    const l = Math.max(n(s.paddingLeft), round, whole ? 0 : v.offsetLeft) - r.left, t = n(s.paddingTop) - r.top, R = Math.max(n(s.paddingRight), round, whole ? 0 : innerWidth - v.offsetLeft - v.width) - (innerWidth - r.right), b = n(s.paddingBottom) - (innerHeight - r.bottom);
    const turned = matchMedia('(pointer: coarse)').matches && r.height > r.width; // the game lies on its side then
    safe = (!turned ? [l, t, R, b] : stage.classList.contains('flip') ? [t, R, b, l] : [b, l, t, R]).map(x => Math.max(0, x));
  };
  setInterval(measure, 400); for (const t of ['resize', 'orientationchange']) addEventListener(t, measure); window.visualViewport?.addEventListener('resize', measure); // a phone knows its new edges only a moment after turning
  H.safeInset = i => safe[i] * H.ratio; requestAnimationFrame(measure);
  let wanted = false, soon = false; const unfill = () => { wanted = soon = false; if (full()) (document.exitFullscreen || document.webkitExitFullscreen).call(document); wide(home); };
  const whole = async () => { // true when the browser really gave the whole screen
    try { const go = stage.requestFullscreen || stage.webkitRequestFullscreen; if (!go) return false; await Promise.race([go.call(stage, { navigationUI: 'hide' }), new Promise((_, no) => setTimeout(no, 1200))]); } catch {} if (full() && !wanted) unfill(); return !!full();
  };
  H.fullscreen = async () => {
    if (home) return; if (iphone()) { help.hidden = false; help.querySelector('[value=bar]').textContent = root.classList.contains('wide') ? 'Show the site\'s menu' : 'Hide the site\'s menu'; push(9, 0, 0, 0, 0); return; }
    if (H.fullscreenMode()) return unfill(); wanted = true;
    if (!await whole()) { if (wanted) wide(true); return; } window.screen.orientation?.lock?.('landscape').catch(() => {}); navigator.keyboard?.lock?.(['Escape']).catch(() => {}); // locked: Esc stays the game's own key, holding it unfills
  };
  // turning a phone on its side goes fullscreen, turning it back shows the website's bar again. A browser that wants a touch first gets it with the next one
  const turn = async () => {
    if (!matchMedia('(pointer: coarse)').matches) return; if (!(window.screen.orientation ? window.screen.orientation.type.startsWith('landscape') : Math.abs(window.orientation) === 90)) return unfill();
    if (full() || root.classList.contains('wide')) return; wanted = true; wide(true); soon = !await whole() && wanted;
  };
  if (window.screen.orientation) window.screen.orientation.addEventListener('change', turn); else addEventListener('orientationchange', turn);
  addEventListener('pointerup', () => { if (soon) { soon = false; whole(); } }, true);
  for (const t of ['fullscreenchange', 'webkitfullscreenchange']) document.addEventListener(t, () => { if (full()) root.classList.remove('wide'); else { wanted = false; navigator.keyboard?.unlock?.(); } told(); });
  let hidden = 0; addEventListener('visibilitychange', () => { if (document.hidden) hidden = 1; });
  const ask = document.getElementById('rotate'); ask.querySelector('button').onclick = () => { stage.classList.add('sideways'); cv.focus(); tilt(); };
  // a phone that turns its screen itself shows both ways right side up. For one that doesn't, the tilt says which long edge is on top
  const rad = Math.PI / 180, lean = e => { if (e.gamma == null) return; const x = -Math.cos(e.beta * rad) * Math.sin(e.gamma * rad); if (Math.abs(x) > .5 && !fingers.length) stage.classList.toggle('flip', x > 0); };
  const tilt = async () => { try { const D = window.DeviceOrientationEvent; if (!D || D.requestPermission && await D.requestPermission() !== 'granted') return; addEventListener('deviceorientation', lean); } catch {} }; // an iPhone asks the player first
  new ResizeObserver(() => { if (getComputedStyle(ask).display !== 'none') push(9, 0, 0, 0, 0); }).observe(stage); // the game waits while it asks for a turn
  H.consumePauseRequest = () => { const h = hidden; hidden = 0; return h; };
  H.requestExit = H.platformShutdown = () => {}; H.openUrl = u => { const w = window.open(u, '_blank'); if (w) w.opener = null; return w ? 1 : 0; };
  H.deviceInfo = () => navigator.userAgent; H.logLine = m => console.log(m); H.now = () => performance.now();
  H.startSeed = () => Math.max(0, Math.min(999999, parseInt(new URLSearchParams(location.search).get('seed')) || 0)); H.randomInt = () => crypto.getRandomValues(new Int32Array(1))[0]; H.touchDevice = () => matchMedia('(pointer: coarse)').matches;
  // how long the game's own work takes, and how long from one frame to the next
  const T = H.times = { work: new Float32Array(240), gap: new Float32Array(240), n: 0, t0: 0, last: 0, calls: 0, lastCalls: 0 };
  H.beginFrame = () => { size(); const t = performance.now(); T.gap[T.n % 240] = t - T.last; T.last = T.t0 = t; while (open.length) { g = screen; cur = null; H.restore(); } g = screen = main; cur = null; left = 4; main.setTransform(1, 0, 0, 1, 0, 0); main.globalAlpha = 1; main.fillStyle = '#000'; main.fillRect(0, 0, W, HH); };
  H.endFrame = () => { T.work[T.n % 240] = performance.now() - T.t0; T.n++; };
  H.stats = () => { if (!T.n) return { frames: 0, fps: 0 }; const n = Math.min(T.n, 240), s = a => Array.from(a.subarray(0, n)).sort((x, y) => x - y), w = s(T.work), p = s(T.gap), r = (a, q) => +a[Math.floor((n - 1) * q)].toFixed(1); return { frames: n, workMid: r(w, .5), work95: r(w, .95), workMax: r(w, 1), fps: +(1000 / (p.reduce((a, b) => a + b, 0) / n)).toFixed(1), gap95: r(p, .95) }; };
  H.resetStats = () => { T.n = 0; };
  // ---- state
  H.bindTarget = t => { const x = t ? texs[t] : null; if (x !== cur) { cur = x; g = x ? x.g : screen; } if (x) x.v++; return 1; };
  H.texFresh = t => { const x = texs[t]; if (!x) return; while (x.d > 0) { x.g.restore(); x.d--; } x.g.setTransform(1, 0, 0, 1, 0, 0); x.g.globalAlpha = 1; };
  // a layer on the screen is drawn apart and laid over it at the end, so what overlaps in it doesn't show through
  let screen = main, left = 0; const open = [], spare = [];
  H.save = () => { g.save(); if (cur) cur.d++; else open.push(null); return 1; };
  H.restore = () => {
    if (cur) { g.restore(); if (cur.d) cur.d--; return; }
    const l = open.pop();
    if (l) { const c = g.canvas; g.restore(); screen = g = l.g; g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.globalAlpha *= l.a; g.drawImage(c, 0, 0); g.restore(); spare.push(c); }
    g.restore();
  };
  H.saveLayerAlpha = a => {
    H.save();
    if (cur || a >= 255 || a <= 0 || left-- <= 0) { g.globalAlpha *= a / 255; return 1; }
    const c = spare.pop() || document.createElement('canvas'); if (c.width !== W || c.height !== HH) { c.width = W; c.height = HH; }
    const n = c.getContext('2d'), m = g.getTransform(); open[open.length - 1] = { g, a: a / 255 };
    n.save(); n.setTransform(1, 0, 0, 1, 0, 0); n.globalAlpha = 1; n.clearRect(0, 0, W, HH); n.miterLimit = 4; n.setTransform(m); screen = g = n; return 1;
  };
  H.translate = (x, y) => g.translate(x, y); H.rotate = d => g.rotate(d * Math.PI / 180); H.scale = (x, y) => g.scale(x, y);
  H.concat = (a, b, c, d, e, f) => g.transform(a, d, b, e, c, f);
  H.clipRect = (l, t, r, b) => { g.beginPath(); g.rect(l, t, Math.max(0, r - l), Math.max(0, b - t)); g.clip(); return r > l && b > t ? 1 : 0; };
  H.clipPath = (o, n, c, rule) => { path(o, n, c); g.clip(rule ? 'evenodd' : 'nonzero'); return 1; };
  // ---- what things are filled with
  let sh = null, mat = null, compose = 1, dashed = false;
  H.clearShader = () => { sh = mat = null; compose = 1; }; H.setComposeAlpha = a => { compose = a; };
  H.setShaderMatrix = (a, b, c, d, e, f) => { mat = [a, d, b, e, c, f]; };
  const stops = (gr, cs, ps, n) => { let at = 0; for (let i = 0; i < n; i++) { at = Math.max(at, Math.min(1, ps[i] || 0)); gr.addColorStop(at, color(cs[i])); } sh = gr; mat = null; };
  H.setLinearGradient = (a, b, c, d, cs, ps, n) => stops(g.createLinearGradient(a, b, c, d), cs, ps, n);
  H.setRadialGradient = (x, y, r, cs, ps, n) => stops(g.createRadialGradient(x, y, 0, x, y, Math.max(r, 1e-4)), cs, ps, n);
  H.setSweepGradient = (x, y, cs, ps, n) => stops(g.createConicGradient(0, x, y), cs, ps, n);
  H.setBitmapShader = (t, rx) => { const x = texs[t]; mat = null; if (!x) { sh = null; return; } if (x.pv !== x.v) { x.pat = g.createPattern(x.c, rx === 1 ? 'repeat' : 'no-repeat'); x.pv = x.v; } sh = x.pat; };
  H.setDash = (a, b, n, phase) => { if (n) { g.setLineDash([a, b]); g.lineDashOffset = phase; dashed = true; } else if (dashed) { g.setLineDash([]); dashed = false; } };
  const unit = () => { const m = g.getTransform(); return 1 / (Math.sqrt(Math.abs(m.a * m.d - m.b * m.c)) || 1); };
  function paint(style, w, argb, cap, join, rule) { // fills and/or strokes the current path
    const a0 = g.globalAlpha; let a = a0 * compose;
    if (sh) a *= (argb >>> 24) / 255;
    if (a !== a0) g.globalAlpha = a;
    if (style !== 1) {
      g.fillStyle = sh || color(argb);
      if (mat && sh) { const m = g.getTransform(); g.transform(...mat); g.fill(rule ? 'evenodd' : 'nonzero'); g.setTransform(m); } else g.fill(rule ? 'evenodd' : 'nonzero');
    }
    if (style !== 0) { g.strokeStyle = sh || color(argb); g.lineWidth = w > 0 ? w : unit(); g.lineCap = CAPS[cap]; g.lineJoin = JOINS[join]; g.stroke(); }
    if (a !== a0) g.globalAlpha = a0;
  }
  function path(o, n, c) {
    g.beginPath();
    for (let i = 0, k = 0; i < n; i++) switch (o[i]) {
      case 1: g.moveTo(c[k], c[k + 1]); k += 2; break;
      case 2: g.lineTo(c[k], c[k + 1]); k += 2; break;
      case 3: g.quadraticCurveTo(c[k], c[k + 1], c[k + 2], c[k + 3]); k += 4; break;
      case 4: g.bezierCurveTo(c[k], c[k + 1], c[k + 2], c[k + 3], c[k + 4], c[k + 5]); k += 6; break;
      case 5: g.closePath();
    }
  }
  // ---- shapes
  H.drawColor = c => { const m = g.getTransform(); g.setTransform(1, 0, 0, 1, 0, 0); g.fillStyle = color(c); g.fillRect(0, 0, g.canvas.width, g.canvas.height); g.setTransform(m); };
  H.drawPoint = (x, y, s, c, cap) => { sh = mat = null; if (cap === 1 && s > 2.5) { g.beginPath(); g.arc(x, y, s / 2, 0, TAU); paint(0, 0, c, 0, 0); } else { g.fillStyle = color(c); g.fillRect(x - s / 2, y - s / 2, s, s); } };
  H.drawLine = (a, b, c, d, w, col, cap) => { g.beginPath(); g.moveTo(a, b); g.lineTo(c, d); paint(1, w, col, cap, 0); };
  H.drawLines = (p, o, n, w, col, cap) => { g.beginPath(); for (let i = o; i + 3 < o + n; i += 4) { g.moveTo(p[i], p[i + 1]); g.lineTo(p[i + 2], p[i + 3]); } paint(1, w, col, cap, 0); };
  H.drawRect = (l, t, r, b, st, w, c) => {
    if (!sh && st === 0 && compose === 1) { g.fillStyle = color(c); g.fillRect(l, t, r - l, b - t); return; }
    g.beginPath(); g.rect(l, t, r - l, b - t); paint(st, w, c, 0, 0);
  };
  H.drawRoundRect = (l, t, r, b, rx, ry, st, w, c) => { const q = Math.max(0, Math.min(rx, (r - l) / 2, (b - t) / 2)); g.beginPath(); g.roundRect(l, t, r - l, b - t, q); paint(st, w, c, 0, 0); };
  H.drawCircle = (x, y, r, st, w, c) => { g.beginPath(); g.arc(x, y, r, 0, TAU); paint(st, w, c, 0, 0); };
  H.drawOval = (l, t, r, b, st, w, c) => { g.beginPath(); g.ellipse((l + r) / 2, (t + b) / 2, Math.abs(r - l) / 2, Math.abs(b - t) / 2, 0, 0, TAU); paint(st, w, c, 0, 0); };
  H.drawArc = (l, t, r, b, s, sw, mid, st, w, c, cap) => {
    const x = (l + r) / 2, y = (t + b) / 2, a = s * Math.PI / 180, full = Math.abs(sw) >= 360;
    g.beginPath(); if (mid && !full) g.moveTo(x, y);
    g.ellipse(x, y, (r - l) / 2, (b - t) / 2, 0, a, full ? a + TAU : a + sw * Math.PI / 180, !full && sw < 0);
    if (mid && !full) g.closePath(); paint(st, w, c, cap, 0);
  };
  H.drawPath = (o, n, c, rule, st, w, col, cap, join) => { path(o, n, c); paint(st, w, col, cap, join, rule); };
  // ---- pictures
  const add = (w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; const x = { c, g: c.getContext('2d'), v: 0, pv: -1, d: 0, pat: null }; x.g.miterLimit = 4; for (let i = 1; i < texs.length; i++) if (!texs[i]) { texs[i] = x; return i; } return texs.push(x) - 1; };
  H.texCreate = (w, h) => add(w, h);
  H.texCreateArgb = (w, h, p) => {
    const t = add(w, h), im = new ImageData(w, h), o = new Uint32Array(im.data.buffer);
    for (let i = 0, n = w * h; i < n; i++) { const c = p[i]; o[i] = c & 0xFF00FF00 | c >>> 16 & 255 | (c & 255) << 16; }
    texs[t].g.putImageData(im, 0, 0); return t;
  };
  H.texPng = (b, w, h) => { const t = add(w, h), x = texs[t]; createImageBitmap(new Blob([new Uint8Array(b)], { type: 'image/png' })).then(i => { x.g.drawImage(i, 0, 0); x.v++; }); return t; };
  H.texErase = (t, c) => { const x = texs[t]; if (!x) return; const m = x.g.getTransform(); x.g.setTransform(1, 0, 0, 1, 0, 0); x.g.clearRect(0, 0, x.c.width, x.c.height); if (c >>> 24) { x.g.fillStyle = color(c); x.g.fillRect(0, 0, x.c.width, x.c.height); } x.g.setTransform(m); x.v++; };
  H.texDestroy = t => { const x = texs[t]; if (x) { x.c.width = x.c.height = 0; texs[t] = null; } };
  H.drawBitmap = (t, sl, st, sr, sb, dl, dt, dr, db, a, f) => {
    const x = texs[t]; if (!x || !x.c.width || sr <= sl || sb <= st) return;
    const a0 = g.globalAlpha; if (a < 255) g.globalAlpha = a0 * a / 255;
    g.drawImage(x.c, sl, st, sr - sl, sb - st, dl, dt, dr - dl, db - dt); g.globalAlpha = a0;
  };
  // ---- letters
  const mg = document.createElement('canvas').getContext('2d'), widths = new Map(), FONT = ['px SolarSim, sans-serif', 'px SolarSim, sans-serif', 'px monospace'];
  const font = (s, f) => (f === 1 ? 'bold ' : '') + Math.round(s * 8) / 8 + FONT[f];
  H.fontMeasure = (t, s, f, sp) => {
    const k = f + t; let w = widths.get(k);
    if (w === undefined) { if (widths.size > 30000) widths.clear(); mg.font = font(64, f); widths.set(k, w = mg.measureText(t).width / 64); }
    return (w + sp * t.length) * s;
  };
  H.drawText = (t, x, y, s, c, f, al, sp) => {
    if (s <= 0.5) return;
    g.font = font(s, f); g.letterSpacing = sp ? sp * s + 'px' : '0px'; g.fillStyle = color(c);
    if (al) x -= H.fontMeasure(t, s, f, sp) * (al === 1 ? .5 : 1);
    g.fillText(t, x, y);
  };
  // what mods bring: their sounds, by the name of the file the game thinks it wrote
  const own = new Map(); H.filePut = (p, d) => { own.set(p, URL.createObjectURL(new Blob([Int8Array.from(d)], { type: 'audio/ogg' }))); }; H.fileDrop = p => { const u = own.get(p); if (u) setTimeout(() => URL.revokeObjectURL(u), 5000); own.delete(p); };
  const from = n => n.startsWith('file:') ? own.get(n.slice(5)) : 'assets/' + n;
  // ---- files of the game
  let files = {}; const loaded = new Map();
  H.assetExists = p => p in files ? 1 : 0;
  H.readAsset = p => {
    if (!(p in files)) return null;
    let b = loaded.get(p);
    if (!b) { // a picture wanted now: a browser can only wait for it this way
      const q = new XMLHttpRequest(); q.open('GET', 'assets/' + p, false); q.overrideMimeType('text/plain; charset=x-user-defined'); q.send();
      const s = q.responseText; b = new Int8Array(s.length); for (let i = 0; i < s.length; i++) b[i] = s.charCodeAt(i); loaded.set(p, b);
    }
    return b;
  };
  // ---- saved data: read whole at the start, written behind the game's back
  let db = null; const kept = new Map(), dirty = new Set();
  const openDb = () => new Promise(ok => { try { const q = indexedDB.open('solarsim', 1); q.onupgradeneeded = () => q.result.createObjectStore('data'); q.onsuccess = () => ok(q.result); q.onerror = () => ok(null); } catch { ok(null); } });
  let failed = false; const going = new Set(); // failed: the last write didn't work, or this browser keeps nothing at all. going: being written
  const LAST = 'solarsim-last', forget = () => { try { localStorage.removeItem(LAST); } catch {} };
  const flush = () => {
    if (!dirty.size) return; if (!db) { failed = true; return; }
    const ks = [...dirty], bad = () => { failed = true; for (const k of ks) { going.delete(k); dirty.add(k); } setTimeout(flush, 3000); }; dirty.clear();
    try { const t = db.transaction('data', 'readwrite'), s = t.objectStore('data'); t.oncomplete = () => { failed = false; for (const k of ks) going.delete(k); if (!dirty.size && !going.size) forget(); }; t.onabort = bad; for (const k of ks) { going.add(k); s.put(kept.get(k), k); } } catch { bad(); }
  };
  // a closing page's unfinished writes are dropped by the browser, so they also go into a note the next start reads
  const leave = () => { const ks = new Set([...dirty, ...going]); if (ks.size) { try { localStorage.setItem(LAST, JSON.stringify([...ks].map(k => [k, kept.get(k)]))); } catch {} } flush(); };
  const note = () => { try { for (const [k, t] of JSON.parse(localStorage.getItem(LAST) || '[]')) { kept.set(k, t); dirty.add(k); } } catch {} flush(); };
  // mods: each file under its own name, written at once
  const mods = new Map(), lost = () => { modLost = true; }, modDb = f => { if (!db) return lost(); try { const t = db.transaction('data', 'readwrite'); t.onabort = lost; f(t.objectStore('data')); } catch { lost(); } }; let modLost = false, modNow = null; const modsIn = [], MAXMOD = 24 << 20;
  H.modNames = () => [...mods.keys()].join('\n'); H.modBytes = n => { if (n) { const d = mods.get(n); mods.delete(n); return d || null; } const d = modNow; modNow = null; return d; };
  H.modPut = (n, d) => { const b = Int8Array.from(d); modDb(s => s.put(b, 'mod:' + n)); }; H.modDrop = n => modDb(s => s.delete('mod:' + n)); H.modsFailed = () => { const l = modLost; modLost = false; return l; };
  H.modNext = () => { const m = modsIn.shift(); if (!m) return null; modNow = m[1]; return m[0]; };
  H.storeFailed = () => failed;
  H.keep = () => { navigator.storage?.persist?.().catch(() => {}); }; // asks the browser not to clear it; it may still say no
  // ---- galaxies as files: a .ssworld is a zip of the galaxy's save folder, as the installed games keep it (SaveFolders.java): world.txt and up to three more
  const FILES = ['world.txt', 'players.txt', 'mods.txt', 'backup.txt'], SAVE = 'solarsim.properties' /* every galaxy of a PC, up to 0.9.0 */, MAXF = 32 << 20, utf = new TextEncoder(), through = (b, st) => new Response(new Blob([b]).stream().pipeThrough(st)).arrayBuffer().then(x => new Uint8Array(x));
  const crcs = Uint32Array.from({ length: 256 }, (_, n) => { for (let i = 0; i < 8; i++) n = n & 1 ? n >>> 1 ^ 0xEDB88320 : n >>> 1; return n; }), crc = b => { let c = -1; for (const x of b) c = crcs[(c ^ x) & 255] ^ c >>> 8; return ~c >>> 0; };
  const zip = async entries => {
    const parts = [], dir = []; let at = 0; const d = new Date(), time = d.getHours() << 11 | d.getMinutes() << 5 | d.getSeconds() >> 1, day = d.getFullYear() - 1980 << 9 | d.getMonth() + 1 << 5 | d.getDate();
    const head = (sig, n) => { const v = new DataView(new ArrayBuffer(n)); v.setUint32(0, sig, true); return v; };
    for (const [name, text] of entries) {
      const n = utf.encode(name), raw = utf.encode(text), z = await through(raw, new CompressionStream('deflate-raw')), l = head(0x04034b50, 30), c = head(0x02014b50, 46);
      for (const [v, o] of [[l, 4], [c, 6]]) { v.setUint16(o, 20, true); v.setUint16(o + 2, 0x800, true); v.setUint16(o + 4, 8, true); v.setUint16(o + 6, time, true); v.setUint16(o + 8, day, true); v.setUint32(o + 10, crc(raw), true); v.setUint32(o + 14, z.length, true); v.setUint32(o + 18, raw.length, true); v.setUint16(o + 22, n.length, true); }
      c.setUint16(4, 20, true); c.setUint32(42, at, true); parts.push(l, n, z); dir.push(c, n); at += 30 + n.length + z.length;
    }
    const size = dir.reduce((s, x) => s + x.byteLength, 0), e = head(0x06054b50, 22); e.setUint16(8, entries.length, true); e.setUint16(10, entries.length, true); e.setUint32(12, size, true); e.setUint32(16, at, true);
    return new Blob([...parts, ...dir, e], { type: 'application/x-solarsim-world' });
  };
  const cut = p => { const q = p.replace(/\\/g, '/'), i = q.lastIndexOf('/') + 1; return [q.slice(0, i), q.slice(i).toLowerCase()]; }, known = n => n === SAVE || FILES.includes(n);
  /** the files of a zip: [path, a way to read it that never unpacks more than is left] */
  const unzip = buf => {
    const b = new Uint8Array(buf), v = new DataView(buf), all = []; let e = b.length - 22; while (e >= 0 && v.getUint32(e, true) !== 0x06054b50) e--; if (e < 0) return all;
    for (let n = v.getUint16(e + 10, true), at = v.getUint32(e + 16, true); n-- > 0 && all.length < 2000;) {
      if (v.getUint32(at, true) !== 0x02014b50) return []; const nl = v.getUint16(at + 28, true), how = v.getUint16(at + 10, true), sum = v.getUint32(at + 16, true), len = v.getUint32(at + 20, true), from = v.getUint32(at + 42, true);
      all.push([new TextDecoder().decode(b.subarray(at + 46, at + 46 + nl)), async left => {
        const start = from + 30 + v.getUint16(from + 26, true) + v.getUint16(from + 28, true), got = []; let size = 0; if (how && how !== 8) throw 0;
        const r = new Blob([b.subarray(start, start + len)]).stream().pipeThrough(how ? new DecompressionStream('deflate-raw') : new TransformStream()).getReader(); for (;;) { const x = await r.read(); if (x.done) break; if ((size += x.value.length) > left) { r.cancel(); throw 0; } got.push(x.value); }
        const out = new Uint8Array(await new Blob(got).arrayBuffer()); if (crc(out) !== sum) throw 0; return out;
      }]); at += 46 + nl + v.getUint16(at + 30, true) + v.getUint16(at + 32, true);
    }
    return all;
  };
  /** what the game gets: every galaxy folder's files as one text, each after a line "#ssworld"; or else the old file */
  const gather = async all => {
    let left = MAXF; const read = async get => { const d = await get(left); if ((left -= d.length) < 0) throw 0; return new TextDecoder().decode(d); }, by = new Map(), old = [];
    for (const [p, get] of all) { const [dir, n] = cut(p); if (n === SAVE) old.push([dir.split('/').length, get]); else if (FILES.includes(n)) by.set(dir, [...by.get(dir) || [], [n, get]]); }
    let text = ''; for (const f of by.values()) if (f.some(x => x[0] === FILES[0])) { text += '#ssworld\n'; for (const x of f) text += (await read(x[1])).replace(/^\uFEFF/, '') + '\n'; }
    return text || (old.length ? read(old.sort((a, b) => a[0] - b[0])[0][1]) : '');
  };
  const reader = f => async left => { if (f.size > left) throw 0; return new Uint8Array(await f.arrayBuffer()); };
  let chosen = null; const take = async fs => {
    const isMod = f => /\.(ssmod|jar)$/i.test(f.name), give = async f => { modsIn.push([f.name, f.size > MAXMOD ? null : new Int8Array(await f.arrayBuffer())]); };
    for (const f of fs) if (!f.webkitRelativePath && isMod(f)) await give(f); fs = fs.filter(f => f.webkitRelativePath || !isMod(f));
    if (!fs.length) return; try {
      const f = fs[0]; if (fs.length > 1 || f.webkitRelativePath) chosen = await gather(fs.map(x => [x.webkitRelativePath || x.name, reader(x)]));
      else if (f.size > MAXF) chosen = ''; else { const b = await f.arrayBuffer(), h = new Uint8Array(b, 0, Math.min(2, b.byteLength)); chosen = h[0] === 80 && h[1] === 75 ? unzip(b).some(x => x[0] === 'mod.json') ? (await give(f), null) : await gather(unzip(b)) : cut(f.name)[1] === FILES[0] ? await gather([[f.name, reader(f)]]) : new TextDecoder().decode(b); }
    } catch { chosen = ''; }
  };
  const chooser = dir => { const c = document.createElement('input'); c.type = 'file'; c.hidden = true; c.webkitdirectory = dir; c.onchange = () => { const f = [...c.files]; c.value = ''; take(f); }; document.documentElement.append(c); return c; }, one = chooser(false), folder = chooser(true);
  H.fileOpen = dir => { letGo(); (dir ? folder : one).click(); }; H.hasFolders = () => 'webkitdirectory' in folder && !H.touchDevice();
  // a file or a folder dropped on the page
  addEventListener('dragover', e => e.preventDefault()); addEventListener('drop', async e => {
    e.preventDefault(); const es = [...e.dataTransfer.items].map(i => i.webkitGetAsEntry?.()).filter(Boolean), fs = [...e.dataTransfer.files]; if (!es.some(x => x.isDirectory)) return take(fs.some(f => /\.(ssmod|jar)$/i.test(f.name)) ? fs : fs.slice(0, 1));
    let left = 2000; const found = [], look = async d => { const r = d.createReader(), dirs = []; for (;;) { const l = await new Promise((ok, no) => r.readEntries(ok, no)); if (!l.length) break; for (const x of l) { if (!left--) throw 0; if (x.isDirectory) dirs.push(x); else if (known(x.name.toLowerCase())) { const f = await new Promise((ok, no) => x.file(ok, no)); found.push([x.fullPath, reader(f)]); } } } for (const x of dirs) await look(x); };
    try { for (const x of es) if (x.isDirectory) await look(x); chosen = await gather(found); } catch { chosen = ''; }
  });
  H.fileText = () => { const t = chosen; chosen = null; return t; };
  const world = async (name, info, text) => { const n = name.replace(/[^\p{L}\p{N} ._-]+/gu, '').replace(/^[. ]+|[. ]+$/g, '').slice(0, 60) || 'galaxy';
    return [n, await zip([...FILES.map(f => [n + '/' + f, text.split('\n').filter(l => l && f === (l.startsWith('vs.') ? 'players.txt' : l.startsWith('wrd.') ? 'mods.txt' : l.slice(0, l.indexOf('=')).includes('.backup') ? 'backup.txt' : 'world.txt')).map(l => l + '\n').join('')]).filter(x => x[1]), [n + '/world.json', info]])]; };
  H.fileSave = async (name, info, text) => { const [n, z] = await world(name, info, text), a = document.createElement('a'); a.download = n + '.ssworld'; a.href = URL.createObjectURL(z); a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 60000); };
  // ---- cloud saves, on the website only: three .ssworld files of the signed-in player. state: 0 there are none, 1 signed out, 2 asking, 3 here, 4 no answer
  const cloud = { state: 0, rows: [], max: 0, answer: null, n: 0 }, CLOUD = '/api/cloud-saves', line = s => String(s ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').slice(0, 60);
  const call = (method, slot, json) => fetch(CLOUD + (slot ? '/' + slot : ''), { method, body: json && JSON.stringify(json), headers: json ? { 'content-type': 'application/json' } : {}, credentials: 'same-origin', redirect: 'error', cache: 'no-store', signal: AbortSignal.timeout(60000) });
  H.cloudState = () => H.site ? cloud.state : 0; H.cloudSignIn = () => { leave(); location.href = '/auth/nag/start?return_to=' + encodeURIComponent(location.pathname + location.search); };
  H.cloudList = () => cloud.rows.map(r => [r.slot, +r.size || 0, +r.savedAt || 0, line(r.version), line(r.name) || 'Galaxy'].join('\t')).join('\n');
  H.cloudRefresh = async () => { if (!H.site) return; const n = ++cloud.n; if (cloud.state !== 3) cloud.state = 2; let s = 4; try { const r = await call('GET'); if (r.ok) { const d = await r.json(); if (n === cloud.n) { cloud.rows = d.saves.filter(x => x.slot >= 1 && x.slot <= 3); cloud.max = d.maxBytes; } s = 3; } else s = r.status === 401 ? 1 : r.status === 404 ? 0 : 4; } catch {} if (n === cloud.n) cloud.state = s; };
  H.cloudAsk = async (what, slot, info, text) => { // the answer: "+" and what came, "=" someone else was first, "!" and why not, "?" nobody knows whether it was saved
    let a = "!solarsim.fun didn't answer.", sent = false; cloud.answer = null; try {
      const base = cloud.rows.find(r => r.slot === slot).revision; let r;
      if (what === 'get') r = await call('GET', slot); else if (what === 'del') r = await call('DELETE', slot, { base });
      else { // first this browser has written down everything it holds, as a swap counts on that
        flush(); for (let i = 0; (dirty.size || going.size) && i < 100; i++) await new Promise(ok => setTimeout(ok, 50)); if (failed || dirty.size || going.size) throw new Error("This browser can't save right now.");
        const z = (await world(JSON.parse(info).name, info, text))[1]; if (cloud.max && z.size > cloud.max) throw new Error('This galaxy is too big for a cloud save.');
        const file = await new Promise((ok, no) => { const f = new FileReader(); f.onload = () => ok(f.result.slice(f.result.indexOf(',') + 1)); f.onerror = no; f.readAsDataURL(z); }); sent = true; r = await call('PUT', slot, { base, file }); sent = r.status >= 500;
      }
      if (r.ok) a = '+' + (what === 'get' ? await gather(unzip(await r.arrayBuffer())) : ''); else if (r.status === 409) a = '='; else if (r.status === 401) a = '!You are signed out.'; else { const e = await r.json().catch(() => null); if (e && typeof e.error === 'string') a = '!' + line(e.error).replace(/\.?$/, '.'); }
    } catch (e) { if (e instanceof Error && /^Th(is)/.test(e.message)) a = '!' + e.message; }
    if (sent) a = '?'; if (what !== 'get' || a[0] !== '+') await H.cloudRefresh(); cloud.answer = a;
  };
  H.cloudAnswer = () => { const a = cloud.answer; cloud.answer = null; return a; };
  H.storeGet = n => kept.has(n) ? kept.get(n) : null;
  H.storePut = (n, t) => { kept.set(n, t); if (!dirty.size) setTimeout(flush, 200); dirty.add(n); };
  addEventListener('pagehide', leave); document.addEventListener('visibilitychange', () => { if (document.hidden) leave(); });
  // ---- network: everything goes to the gateway beside this page
  const gate = new URL('.', location.href), NAGO = 'https://accounts.notaglitch.net/', asks = new Map(), socks = new Map(); let ids = 0;
  const HUB = 'https://mods.solarsim.fun/';
  H.httpRequest = (method, url, bearer, json) => {
    if (url.startsWith(HUB) && method === 'GET' && asks.size < 32) { // the mod site answers every page
      const id = ++ids, a = { status: 0 }; asks.set(id, a); fetch(url, { credentials: 'omit', signal: AbortSignal.timeout(180000) }).then(async r => { if (+r.headers.get('content-length') > MAXMOD) throw 0; a.bytes = new Int8Array(await r.arrayBuffer()); a.status = r.status; }).catch(() => { a.status = -1; }); return id;
    }
    const to = url.startsWith(NAGO) ? 'nag/' + url.slice(NAGO.length) : url === 'https://solarsim.fun/api/relays' ? 'relays' : null; if (!to || asks.size >= 32) return -1;
    if (H.site && to === 'nag/api/device/code') { leave(); location.href = '/auth/nag/start?return_to=' + encodeURIComponent(location.pathname + location.search); asks.set(++ids, { status: 0, body: '' }); return ids; }
    const id = ++ids, a = { status: 0, body: '' }; asks.set(id, a); const h = { 'x-solarsim': '1' }; if (bearer) h.authorization = 'Bearer ' + bearer; if (json) h['content-type'] = 'application/json';
    fetch(new URL(to, gate), { method, headers: h, body: json || undefined, credentials: 'same-origin', redirect: 'error', signal: AbortSignal.timeout(25000) }).then(async r => { a.body = await r.text(); a.status = r.status; }).catch(() => { a.status = -1; }); return id;
  };
  H.httpPollStatus = id => asks.has(id) ? asks.get(id).status : -1; H.httpBytes = id => { const a = asks.get(id); return a ? a.bytes || new Int8Array(utf.encode(a.body || '').buffer) : null; }; H.httpPollBody = id => { const a = asks.get(id); return a ? a.bytes ? new TextDecoder().decode(a.bytes) : a.body || '' : ''; }; H.httpPollBodyLen = id => H.httpPollBody(id).length; H.httpRelease = id => { asks.delete(id); };
  // state: 0 connecting, 1 open, 2 ended, 3 never got there
  H.sockConnect = (host, port) => {
    if (socks.size >= 64) return -1; const id = ++ids, s = { state: 0, err: 0, buf: new Uint8Array(4096), from: 0, to: 0, wait: [], heard: performance.now(), sent: performance.now(), idle: null }; socks.set(id, s);
    const u = new URL('net', gate); u.protocol = gate.protocol === 'https:' ? 'wss:' : 'ws:'; u.searchParams.set('to', host + ':' + port); const w = s.ws = new WebSocket(u); w.binaryType = 'arraybuffer';
    w.onopen = () => { for (const d of s.wait) w.send(d); s.wait = []; if (s.hang) w.close(); };
    w.onmessage = e => { const d = new Uint8Array(e.data), n = s.to - s.from; s.state = 1; s.heard = performance.now(); if (s.to + d.length > s.buf.length) { const b = n + d.length > s.buf.length ? new Uint8Array(Math.max(s.buf.length * 2, n + d.length)) : s.buf; b.set(s.buf.subarray(s.from, s.to)); s.buf = b; s.from = 0; s.to = n; } s.buf.set(d, s.to); s.to += d.length; };
    w.onclose = e => { s.err = !navigator.onLine ? 1 : e.code === 4001 ? 2 : 3; s.state = s.state === 1 ? 2 : 3; if (s.hang) socks.delete(id); }; return id;
  };
  const S = id => socks.get(id), put = (s, d) => { if (!s || s.state > 1 || s.hang || s.ws.bufferedAmount > 3.2e7) return false; s.sent = performance.now(); s.ws.readyState === 0 ? s.wait.push(d) : s.ws.send(d); return true; };
  H.sockState = id => { const s = S(id); return s ? s.plain === 0 && s.state === 2 ? 1 : s.state : 3; }; H.sockError = id => S(id)?.err || 3; H.sockQuietMs = id => performance.now() - (S(id)?.heard ?? 0) | 0;
  H.sockWrite = (id, d) => put(S(id), Int8Array.from(d)); H.sockSend = (id, d) => { const b = new Uint8Array(d.length + 4); new DataView(b.buffer).setUint32(0, d.length); b.set(new Uint8Array(Int8Array.from(d).buffer), 4); return put(S(id), b); };
  const pop = (s, n) => { const d = s.buf.slice(s.from, s.from + n); s.from += n; if (s.from === s.to) { s.from = s.to = 0; if (s.buf.length > 1e6) s.buf = new Uint8Array(4096); } return d; };
  H.sockText = id => { const s = S(id); if (!s) return null; const i = s.buf.subarray(s.from, s.to).indexOf(10); return i < 0 ? null : new TextDecoder().decode(pop(s, i + 1)).replace(/\r?\n$/, ''); };
  // a message: its length, then its text. Below zero: gzip, which the PC and server versions use for whole galaxies. Unpacking takes a moment, so it's "not yet" until then
  const unpack = async (s, n) => {
    const all = []; let size = 0; try { const r = new Blob([s.buf.slice(s.from + 4, s.from + 4 + n)]).stream().pipeThrough(new DecompressionStream('gzip')).getReader(); for (;;) { const x = await r.read(); if (x.done) break; if ((size += x.value.length) > 1 << 26) throw 0; all.push(x.value); } } catch { s.plain = null; s.broken = true; return; }
    const o = new Uint8Array(size); let at = 0; for (const x of all) { o.set(x, at); at += x.length; } pop(s, n + 4); s.plain = o;
  };
  H.sockNext = id => {
    const s = S(id); if (!s) return -1; if (s.broken) return -2; if (s.plain) return s.plain.length; if (s.plain === 0 || s.to - s.from < 4) return -1;
    const v = new DataView(s.buf.buffer, s.from).getInt32(0), n = Math.abs(v); if (n > 1 << 25) return -2; if (s.to - s.from < n + 4) return -1; if (v >= 0) return n;
    s.plain = 0; unpack(s, n); return -1;
  };
  H.sockBytes = id => { const n = H.sockNext(id), s = S(id); if (n < 0) return null; if (s.plain) { const d = s.plain; s.plain = null; return new Int8Array(d.buffer); } return new Int8Array(pop(s, n + 4).buffer, 4).slice(); };
  H.sockIdle = (id, d, ms) => { const s = S(id); if (s) s.idle = { d: Int8Array.from(d), ms }; };
  H.sockClose = (id, after) => { const s = S(id); if (!s) return; if (after && s.state === 0 && s.ws.readyState === 0) { s.hang = true; return; } s.ws.close(); socks.delete(id); };
  const big = a => { let h = '0x0'; for (const x of a) h += (x & 255).toString(16).padStart(2, '0'); return BigInt(h); };
  H.modPow = (b, e, m) => { const M = big(m); if (M < 2n) return null; let x = big(b) % M, r = 1n; for (let y = big(e); y; y >>= 1n) { if (y & 1n) r = r * x % M; x = x * x % M; } const h = r.toString(16).padStart(m.length * 2, '0'); return Int8Array.from({ length: m.length }, (_, i) => parseInt(h.substr(i * 2, 2), 16)); };
  // a page in the background gets no frames and slow timers; while connected, a worker's ticks keep the game going for the others
  let next = null, real = 0; const go = () => { const f = next; next = null; f?.(); };
  H.nextFrame = f => { next = f; if (!real) real = requestAnimationFrame(() => { real = 0; go(); }); };
  try { new Worker('tick.js').onmessage = () => { const t = performance.now(); for (const s of socks.values()) if (s.idle && s.state < 2 && t - s.sent > s.idle.ms) put(s, s.idle.d); if (document.hidden && socks.size) go(); }; } catch {}
  // ---- input
  let ev = [], now = []; const fingers = [], KEYS = {};
  const push = (t, i, a, b, c) => ev.push([t, i, a, b, c]);
  'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('').forEach((l, i) => { KEYS['Key' + l] = 29 + i; });
  for (let i = 0; i < 10; i++) { KEYS['Digit' + i] = 7 + i; KEYS['Numpad' + i] = 144 + i; } for (let i = 1; i < 13; i++) KEYS['F' + i] = 130 + i;
  Object.assign(KEYS, { ArrowUp: 19, ArrowDown: 20, ArrowLeft: 21, ArrowRight: 22, Comma: 55, Period: 56, Tab: 61, Space: 62, Enter: 66, Backspace: 67, Minus: 69, Equal: 70, PageUp: 92, PageDown: 93, Escape: 111, NumpadSubtract: 156, NumpadAdd: 157, NumpadEnter: 160, ShiftLeft: 59, ShiftRight: 60, ControlLeft: 113, AltLeft: 57, Slash: 76, Semicolon: 74, BracketLeft: 71, BracketRight: 72, Backquote: 68 });
  const tell = a => fingers.forEach((f, i) => push(6, i, a | fingers.length << 8 | (i === fingers.length - 1 ? 0x1000 : 0), f.x, f.y));
  const at = e => { const r = cv.getBoundingClientRect(); return Math.abs(r.width - cv.clientWidth) > 1 ? stage.classList.contains('flip') ? [(e.clientY - r.top) * H.ratio, (r.right - e.clientX) * H.ratio] : [(r.bottom - e.clientY) * H.ratio, (e.clientX - r.left) * H.ratio] : [(e.clientX - r.left) * H.ratio, (e.clientY - r.top) * H.ratio]; } /* turned a quarter on an upright phone */, elsewhere = e => e.target instanceof Element && e.target !== document.body && e.target !== root && !stage.contains(e.target); // the website's own bar
  const using = e => push(100, 0, e.pointerType === 'touch' || e.pointerType === 'pen' ? 0 : 1, 0, 0);
  cv.addEventListener('pointerdown', e => { wake(); using(e); if (e.pointerType === 'mouse' && e.button) { push(8, 0, e.button === 1 ? 1001 : 1002, 1, 0); return; } if (fingers.length > 3) return; try { cv.setPointerCapture(e.pointerId); } catch {} const [x, y] = at(e); fingers.push({ id: e.pointerId, x, y }); tell(fingers.length > 1 ? 5 : 0); });
  cv.addEventListener('pointermove', e => { const f = fingers.find(f => f.id === e.pointerId); if (!f) return; [f.x, f.y] = at(e); f.moved = true; });
  const up = (e, a) => { if (e.pointerType === 'mouse' && e.button > 0) { push(8, 0, e.button === 1 ? 1001 : 1002, 0, 0); return; } const i = fingers.findIndex(f => f.id === e.pointerId); if (i < 0) return; moves(); const f = fingers.splice(i, 1)[0]; fingers.push(f); tell(fingers.length > 1 ? 6 : a); fingers.pop(); };
  cv.addEventListener('pointerup', e => up(e, 1)); cv.addEventListener('pointercancel', e => up(e, 3)); cv.addEventListener('contextmenu', e => e.preventDefault());
  const moves = () => { if (fingers.some(f => f.moved)) { fingers.forEach(f => { f.moved = false; }); tell(2); } };
  cv.addEventListener('wheel', e => { e.preventDefault(); using(e); const [x, y] = at(e), d = -e.deltaY / (e.deltaMode === 1 ? 3 : 100); push(7, Math.round(Math.max(-5, Math.min(5, d)) * 1000), 0, x, y); }, { passive: false });
  const key = d => e => { if (ime.open || e.ctrlKey || e.metaKey || d && elsewhere(e)) return; const k = KEYS[e.code]; if (!k) return; if (!/^F([5]|1[12])$/.test(e.code)) e.preventDefault(); wake(); if (!e.repeat) using(e); if (!e.repeat) { d ? heldKeys.add(k) : heldKeys.delete(k); push(8, 0, k, d, 0); } };
  const heldKeys = new Set(), letGo = () => { for (const k of heldKeys) push(8, 0, k, 0, 0); heldKeys.clear(); }; // a release the page never hears of
  addEventListener('blur', letGo);
  addEventListener('keydown', key(1)); addEventListener('keyup', key(0));
  // controllers: the browser only shows them once a button was pressed. Its own order of buttons -> the game's
  const pads = new Map(), BTN = [1, 2, 3, 4, 5, 6, 0, 0, 15, 16, 9, 10, 11, 12, 13, 14], axisOf = v => Math.abs(v) < 0.02 ? 0 : v;
  const family = id => /057e|nintendo|joy-con|pro controller/i.test(id) ? 3 : /0ce6|0df2|dualsense/i.test(id) ? 4 : /054c|dualshock/i.test(id) ? 5 : 6;
  const pollPads = () => {
    const seen = new Set();
    if (!document.hidden) for (const p of navigator.getGamepads ? navigator.getGamepads() : []) {
      if (!p || !p.connected || p.mapping !== 'standard') continue;
      seen.add(p.index); let s = pads.get(p.index);
      if (!s) { pads.set(p.index, s = { b: [], a: [0, 0, 0, 0, 0, 0] }); push(1, p.index, family(p.id), 0, 0); }
      const axes = [...p.axes.slice(0, 4).map(axisOf), p.buttons[6] ? p.buttons[6].value : 0, p.buttons[7] ? p.buttons[7].value : 0];
      axes.forEach((v, i) => { if (v !== s.a[i]) { s.a[i] = v; push(4, p.index, i, v, 0); } });
      BTN.forEach((b, i) => { const d = !!(p.buttons[i] && p.buttons[i].pressed); if (b && d !== !!s.b[i]) { s.b[i] = d; if (d) wake(); push(3, p.index, b, d ? 1 : 0, 0); } });
    }
    for (const i of pads.keys()) if (!seen.has(i)) { pads.delete(i); push(2, i, 0, 0, 0); }
  };
  H.inputPoll = () => { moves(); pollPads(); now = ev; ev = []; };
  H.inputEventCount = () => now.length; H.inputEventType = i => now[i][0]; H.inputEventId = i => now[i][1]; H.inputEventA = i => now[i][2]; H.inputEventB = i => now[i][3]; H.inputEventC = i => now[i][4];
  H.setRearZoom = () => {};
  // ---- typing
  const ime = { open: false, state: 0, text: '' }, box = document.getElementById('ime'), field = box.querySelector('input');
  const closeIme = s => { if (!ime.open) return; ime.open = false; ime.state = s; ime.text = field.value; box.hidden = true; cv.focus(); };
  H.openIme = (t, v, kind) => { letGo(); box.querySelector('label').textContent = t; field.type = kind === 2 ? 'password' : 'text'; field.inputMode = kind === 1 ? 'decimal' : 'text'; field.hidden = kind === 3; field.value = v; ime.open = true; ime.state = 0; box.hidden = false; field.focus(); field.select(); return 1; };
  H.imeState = () => { const s = ime.state; ime.state = 0; return s; }; H.imeText = () => ime.text;
  box.addEventListener('submit', e => { e.preventDefault(); closeIme(1); }); box.querySelector('[type=button]').onclick = () => closeIme(2);
  box.addEventListener('keydown', e => { e.stopPropagation(); if (e.key === 'Escape') closeIme(2); });
  // ---- sound: browsers stay silent until the first click or key
  let ac = null, out = null, mus = null, ahead = null; const sfx = [null];
  const on = m => { m.waiting = false; m.play().catch(e => { if (e.name === 'NotAllowedError') m.waiting = true; }); };
  const wake = () => { if (ac && ac.state !== 'running') ac.resume().catch(() => {}); if (mus && mus.waiting) on(mus); };
  for (const t of ['pointerup', 'touchend', 'keydown', 'click']) addEventListener(t, wake, true); // a finger only counts once it's lifted
  H.audioInit = () => { if (!ac) try { ac = new AudioContext(); out = ac.createGain(); out.connect(ac.destination); H.audio = { ac, out }; } catch { ac = null; } };
  H.sfxLoad = n => { const s = { buf: null }; sfx.push(s); if (ac && (n in files || n.startsWith('file:'))) fetch(from(n)).then(r => r.arrayBuffer()).then(b => ac.decodeAudioData(b)).then(b => { s.buf = b; }).catch(e => console.warn('sound', n, e)); return sfx.length - 1; };
  H.sfxUnload = i => { sfx[i] = null; };
  H.sfxPlay = (i, l, r) => {
    const s = sfx[i]; if (!s || !s.buf || !ac || ac.state !== 'running' || document.hidden) return; const n = ac.createBufferSource(), v = ac.createGain(); n.buffer = s.buf; v.gain.value = Math.max(l, r); n.connect(v);
    if (Math.abs(l - r) > .01 && ac.createStereoPanner) { const p = ac.createStereoPanner(); p.pan.value = (r - l) / Math.max(l, r); v.connect(p).connect(out); } else v.connect(out); n.start();
  };
  // music: streamed, and through the same mixer as the rest, as an iPhone ignores a player's own volume
  const level = v => Math.max(0, Math.min(1, v)), piece = n => { const m = new Audio(from(n)); m.name = n; m.preload = 'auto'; m.onerror = () => { m.bad = true; }; if (ac) { m.vol = ac.createGain(); ac.createMediaElementSource(m).connect(m.vol).connect(out); } return m; };
  const loud = (m, v, t = .02) => { if (m.vol) m.vol.gain.setTargetAtTime(level(v), ac.currentTime, t); else m.volume = level(v); }, drop = m => { m.pause(); m.onerror = null; m.removeAttribute('src'); m.load(); m.vol?.disconnect(); };
  H.musicStop = () => { const m = mus; mus = null; if (!m) return; if (m.paused || m.ended || !m.vol || document.hidden) drop(m); else { loud(m, 0, .25); setTimeout(drop, 1500, m); } };
  H.musicPlay = (n, v, loop) => {
    H.musicStop(); const m = mus = ahead && ahead.name === n ? ahead : piece(n); if (ahead && ahead !== m) drop(ahead); ahead = null; m.loop = !!loop; if (m.vol) m.vol.gain.value = level(v); else m.volume = level(v); if (document.hidden) m.back = true; else on(m);
    if (!loop && /_(intro|loop)\.ogg$/.test(n)) ahead = piece(n.replace('_intro', '_loop')); // it follows at once, so it has to be here by then
  };
  H.musicVolume = v => { if (mus) loud(mus, v); }; H.musicPause = p => { if (mus) p ? mus.pause() : on(mus); };
  H.musicEnded = () => !mus || mus.ended || mus.bad ? 1 : 0; H.musicPosMs = () => mus ? mus.currentTime * 1000 | 0 : 0; H.musicDurMs = () => mus && mus.duration ? mus.duration * 1000 | 0 : 0;
  // nothing is heard from a tab nobody is looking at
  document.addEventListener('visibilitychange', () => { const m = mus; if (!m) return; if (document.hidden) { m.back = !m.paused || m.waiting; m.pause(); } else if (m.back) { m.back = false; on(m); } });
  // ---- before the game starts
  const SITE = 'site' + '-'.repeat(60);
  /** on solarsim.fun the website's own sign-in counts; anywhere else there is no such answer and the game shows its code */
  async function website() {
    const r = await fetch(new URL('nag/site', gate), { headers: { 'x-solarsim': '1' }, signal: AbortSignal.timeout(5000) }).catch(() => null), had = (kept.get('nag_prefs') || '').includes('refresh_token=' + SITE); if (!r) return;
    const w = r.ok ? await r.json().catch(() => null) : null; H.site = !!(w && w.site); if (H.site && w.user) H.storePut('nag_prefs', 'refresh_token=' + SITE + '\n'); else if (had && (H.site || r.status === 404)) H.storePut('nag_prefs', '');
  }
  H.ready = async () => {
    size(); files = await (await fetch('assets.json')).json();
    const f = (u, w) => new FontFace('SolarSim', `url(assets/fonts/${u})`, { weight: w }).load().then(x => document.fonts.add(x));
    const keep = async p => loaded.set(p, new Int8Array(await (await fetch('assets/' + p)).arrayBuffer()));
    await Promise.all([f('SSTTypwRg.TTF', '400'), f('SSTTypwBd.TTF', '700'), ...Object.keys(files).filter(p => p.endsWith('.txt') || p.startsWith('prompts/key/')).map(keep), (async () => {
      db = await openDb(); if (!db) return;
      await new Promise(ok => { const q = db.transaction('data').objectStore('data').openCursor(); q.onsuccess = () => { const c = q.result; if (c) { if (c.key.startsWith('mod:')) mods.set(c.key.slice(4), c.value); else kept.set(c.key, c.value); c.continue(); } else ok(); }; q.onerror = ok; });
      note();
    })()]);
    await website();
  };
  return H;
})();
