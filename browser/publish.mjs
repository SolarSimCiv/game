// node publish.mjs [website folder] : puts the built game into a copy of the website, as its /play/ page. Changes nothing that is live
import fs from 'node:fs'; import path from 'node:path'; import crypto from 'node:crypto';
const site = path.resolve(process.argv[2] || '../../SolarSimCiv-website'), to = path.join(site, 'play'), home = fs.readFileSync(path.join(site, 'index.html'), 'utf8'), from = [['web', ''], ['build/generated/teavm', '']], files = [];
const walk = (root, d) => { for (const e of fs.readdirSync(path.join(root, d), { withFileTypes: true })) { const p = path.join(d, e.name); if (e.isDirectory()) walk(root, p); else if (!(root === 'web' && p === 'index.html')) files.push([path.join(root, p), p]); } };
for (const [r, d] of from) walk(r, d); files.sort((a, b) => a[1] < b[1] ? -1 : 1);
// the folder is named after everything in it, so browsers and Cloudflare may keep it for good
const h = crypto.createHash('sha256'); for (const [f, p] of files) h.update(p.replaceAll('\\', '/') + '\0').update(fs.readFileSync(f)); const id = h.digest('hex').slice(0, 12), dir = path.join(to, id);
if (!fs.existsSync(dir)) { const part = dir + '.part'; fs.rmSync(part, { recursive: true, force: true }); for (const [f, p] of files) { fs.mkdirSync(path.dirname(path.join(part, p)), { recursive: true }); fs.copyFileSync(f, path.join(part, p)); } for (let i = 0; ; i++) try { fs.renameSync(part, dir); break; } catch (e) { if (i > 20) throw e; await new Promise(r => setTimeout(r, 500)); } } // Windows holds on to new files for a moment
const use = re => { const m = re.exec(home); if (!m) throw new Error('index.html has no ' + re); return m[0]; }, swap = (s, a, b) => { if (!s.includes(a)) throw new Error('not found: ' + a); return s.replace(a, () => b); };
let page = fs.readFileSync('web/index.html', 'utf8');
page = swap(page, '<html lang="en">', '<html lang="en" data-theme="solarsim" data-default-theme="solarsim">');
page = swap(page, '<head>', `<head><base href="/play/${id}/">`);
page = swap(page, '<title>SolarSim Civ</title><meta name="description" content="Play SolarSim Civ in your browser.">', `<title>Play in your browser | SolarSim Civ</title><meta name="description" content="Play SolarSim Civ in your browser, with nothing to install: solar systems with real orbits, a galaxy of rival peoples, co-op and mods.">
<link rel="manifest" href="/play/app.webmanifest"><meta name="apple-mobile-web-app-capable" content="yes"><meta name="apple-mobile-web-app-title" content="SolarSim Civ"><meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">
<link rel="canonical" href="https://solarsim.fun/play/"><meta property="og:type" content="website">
<meta property="og:site_name" content="SolarSim Civ">
<meta property="og:title" content="Play SolarSim Civ in your browser">
<meta property="og:description" content="Nothing to install. Real orbits, living worlds and rival civilisations, solo or with friends, on a computer, phone or tablet.">
<meta property="og:url" content="https://solarsim.fun/play/">
<meta property="og:image" content="https://solarsim.fun/images/og-solarsim-civ.png?v=2">
<meta property="og:image:type" content="image/png">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="SolarSim Civ — real orbits, living worlds, rival peoples.">
<meta property="og:locale" content="en_US">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:site" content="@JustNotaGlitch">
<meta name="twitter:title" content="Play SolarSim Civ in your browser">
<meta name="twitter:description" content="Nothing to install. Real orbits, living worlds and rival civilisations, solo or with friends, on a computer, phone or tablet.">
<meta name="twitter:image" content="https://solarsim.fun/images/og-solarsim-civ.png?v=2">
<meta name="twitter:image:alt" content="SolarSim Civ — real orbits, living worlds, rival peoples.">
<script type="application/ld+json">{"@context": "https://schema.org", "@type": ["VideoGame", "WebApplication"], "name": "SolarSim Civ", "url": "https://solarsim.fun/play/", "description": "Play SolarSim Civ in your browser, with nothing to install: solar systems with real orbits, a galaxy of rival peoples, co-op and mods.", "image": "https://solarsim.fun/images/og-solarsim-civ.png?v=2", "inLanguage": "en", "genre": ["Strategy", "Simulation", "Sandbox"], "playMode": ["SinglePlayer", "CoOp", "MultiPlayer"], "gamePlatform": "Web browser", "applicationCategory": "GameApplication", "operatingSystem": "Any", "browserRequirements": "Requires JavaScript", "isAccessibleForFree": true, "offers": {"@type": "Offer", "price": "0", "priceCurrency": "USD"}, "publisher": {"@type": "Organization", "name": "Not a Glitch Studios", "url": "https://www.notaglitch.net/"}}</script>
${use(/<link rel="stylesheet" href="\/styles\.css[^>]*>/)}${use(/<script src="\/nav\.js[^>]*><\/script>/)}`);
// the website's bar on top, the game in all the room below it
page = swap(page, '</style></head>', `
html[data-theme]{--top:var(--nav-height)}html.wide{--top:0px}.wide .custom-navbar{display:none}@media(pointer:coarse){.custom-navbar{padding-left:max(2%,env(safe-area-inset-left,0px));padding-right:max(2%,env(safe-area-inset-right,0px))}}@media(max-height:520px){html[data-theme]{--nav-height:52px}.nav-brand img{height:36px}.brand-by{display:none!important}}
#full{display:flex;align-items:center;gap:8px;margin-left:10px;flex-shrink:0;font:700 .9rem system-ui,sans-serif;padding:9px 13px;border-radius:10px;border:1px solid var(--border-color);background:rgba(255,255,255,.08);color:var(--text-primary);cursor:pointer}#full:hover,#full:focus-visible{border-color:var(--accent-color);color:var(--accent-color)}#full svg{width:17px;height:17px}
@media(max-width:1180px){#full{margin:0 18px 0 auto}}@media(max-width:1440px){#full span{display:none}}</style></head>`);
page = swap(page, '<!--site-->', `<div id="site-nav"></div>${use(/<script src="\/js\/chrome\.js[^>]*><\/script>/)}
<script>if (/iPhone|iPad|iPod/.test(navigator.userAgent) || navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1) document.title = 'SolarSim Civ'; // Chrome there names a Home Screen icon after the page, not the app
(() => { const b = document.createElement('button'); b.id = 'full'; b.type = 'button'; b.title = 'Fullscreen'; b.setAttribute('aria-label', 'Fullscreen'); b.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5"/></svg><span>Fullscreen</span>';
  b.onclick = () => { HB.fullscreen(); document.getElementById('game').focus(); }; document.querySelector('.nav-toggle').before(b); })();</script>
`);
// to be added to a Home Screen: opens without the browser around it
fs.writeFileSync(path.join(to, 'app.webmanifest'), JSON.stringify({ id: '/play/', name: 'SolarSim Civ', short_name: 'SolarSim Civ', description: 'Build worlds. Break stars. Explore the galaxy.', start_url: '/play/?app', scope: '/', display: 'standalone', display_override: ['fullscreen', 'standalone'], orientation: 'landscape', background_color: '#05070d', theme_color: '#05070d', icons: [192, 512].map(n => ({ src: `/images/solarsim-icon-${n}.png`, sizes: `${n}x${n}`, type: 'image/png' })) }, null, 1));
fs.writeFileSync(path.join(to, 'index.html'), page);
// the folder before this one stays for pages that are still open
const old = fs.readdirSync(to).filter(d => /^[0-9a-f]{12}$/.test(d) && d !== id).sort((a, b) => fs.statSync(path.join(to, b)).mtimeMs - fs.statSync(path.join(to, a)).mtimeMs); for (const d of old.slice(1)) fs.rmSync(path.join(to, d), { recursive: true });
console.log(`${files.length} files in ${dir}`);
