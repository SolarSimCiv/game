// node bench.mjs [js|wasm] [software] : plays the test in a hidden Edge of its own and times each view
import { createRequire } from 'node:module'; import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path';
const pp = createRequire('E:/Projects/WebstormProjects/Achievements/package.json')('puppeteer-core');
const kind = process.argv[2] || 'js', soft = process.argv[3] === 'software', shots = 'build/shots'; fs.mkdirSync(shots, { recursive: true });
const b = await pp.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true, userDataDir: fs.mkdtempSync(path.join(os.tmpdir(), 'ssweb-')),
  args: ['--window-size=1280,720', '--mute-audio', '--no-first-run', '--disable-features=msEdgeSync', ...(soft ? ['--disable-gpu'] : ['--enable-gpu', '--use-angle=d3d11', '--ignore-gpu-blocklist'])], defaultViewport: { width: 1280, height: 720 } });
const p = (await b.pages())[0], errs = []; p.on('pageerror', e => errs.push(String(e).slice(0, 300)));
const wait = ms => new Promise(r => setTimeout(r, ms));
const time = async (name, ms = 2500, during) => { await p.evaluate(() => HB.resetStats()); if (during) await during(); else await wait(ms); const s = await p.evaluate(() => HB.stats()); console.log(kind, name.padEnd(22), `${s.fps} FPS`.padEnd(11), `game ${s.workMid} ms, 95%: ${s.work95}, max ${s.workMax}; frame gap 95%: ${s.gap95}`); await p.screenshot({ path: `${shots}/${kind}-${name.replace(/\W+/g, '-')}.png` }); };
const wheel = async (n, x, y, d = -100) => { await p.mouse.move(x, y); for (let i = 0; i < n; i++) { await p.mouse.wheel({ deltaY: d }); await wait(90); } };
try {
  await p.goto('http://localhost:3020/' + '?seed=63730' + (kind === 'wasm' ? '&wasm' : '')); await p.waitForFunction('HB.start', { timeout: 30000 }); await wait(1500);
  console.log(kind, await p.evaluate(() => { const g = document.createElement('canvas').getContext('webgl'), d = g && g.getExtension('WEBGL_debug_renderer_info'); return `load ${HB.boot | 0} ms, start ${HB.start - HB.boot | 0} ms, ${d ? g.getParameter(d.UNMASKED_RENDERER_WEBGL) : 'no gpu'}`; }));
  await time('menu'); await p.mouse.click(970, 248); await wait(600); await p.mouse.click(970, 236); await wait(1200); await time('create');
  await p.mouse.click(950, 665); await time('making the galaxy', 3000); await time('home world');
  await p.mouse.click(930, 672); await wait(2500); await time('globe', 2000);
  // the capital's name: the text in the middle of the globe
  const capital = () => p.evaluate(() => new Promise(ok => { const f = HB.drawText, c = document.getElementById('game').getContext('2d'); let best = null; HB.drawText = (...a) => { const m = c.getTransform(), x = m.a * a[1] + m.e, y = m.d * a[2] + m.f; if (y > 90 && y < 640 && Math.abs(x - 640) < 30 && (!best || Math.abs(x - 640) < Math.abs(best[0] - 640))) best = [x, y - 20, a[0]]; return f(...a); }; setTimeout(() => { HB.drawText = f; ok(best); }, 120); }));
  const title = () => p.evaluate(() => new Promise(ok => { const f = HB.drawText; let t = ''; HB.drawText = (...a) => { if (a[2] < 40 && a[1] < 60) t = a[0]; return f(...a); }; setTimeout(() => { HB.drawText = f; ok(t); }, 120); }));
  const world = await title(); let at = await capital(); console.log(kind, 'world', world, 'capital', at);
  await time('down to the city', 0, async () => { for (let i = 0; i < 14; i++) { if (await title() !== world) break; at = await capital() || at; await wheel(3, at[0], at[1]); } }); await wait(1500); console.log(kind, 'now in', await title()); await time('city', 2000);
  const city = await title(); await time('down to the street', 0, async () => { for (let i = 0; i < 40; i++) { if (await title() !== city) break; await wheel(3, 560, 400); } }); await wait(2500); console.log(kind, 'now in', await title()); await time('street', 3000);
  await time('along the street', 0, async () => { await p.mouse.move(900, 200); await p.mouse.down(); for (let i = 0; i < 50; i++) { await p.mouse.move(900 - i * 14, 200); await wait(30); } await p.mouse.up(); });
  await p.mouse.click(510, 400); await wait(2000); await time('inside', 2000);
} catch (e) { console.log('failed', e.message); }
console.log('errors', errs.length, errs[0] || ''); await b.close();
