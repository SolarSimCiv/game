// node inputs.mjs : touch, keyboard and a made-up controller, each in a hidden Edge
import { createRequire } from 'node:module'; import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path';
const pp = createRequire('E:/Projects/WebstormProjects/Achievements/package.json')('puppeteer-core'), wait = ms => new Promise(r => setTimeout(r, ms));
await Promise.all(['touch', 'keys', 'pad'].map(async kind => {
  const b = await pp.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true, userDataDir: fs.mkdtempSync(path.join(os.tmpdir(), 'ssweb-')), args: ['--mute-audio', '--no-first-run'],
    defaultViewport: kind === 'touch' ? { width: 844, height: 390, hasTouch: true, isMobile: true, deviceScaleFactor: 2 } : { width: 1280, height: 720 } });
  try {
    const p = (await b.pages())[0], errs = []; p.on('pageerror', e => errs.push(String(e).slice(0, 200)));
    if (kind === 'pad') await p.evaluateOnNewDocument(() => { const btn = () => ({ pressed: false, value: 0 }); window.pad = null; window.plug = () => { window.pad = { index: 0, id: 'Xbox Wireless Controller (STANDARD GAMEPAD)', connected: true, mapping: 'standard', axes: [0, 0, 0, 0], buttons: Array.from({ length: 17 }, btn) }; }; navigator.getGamepads = () => [window.pad]; });
    await p.goto('http://localhost:3020/?seed=63730&wasm'); await p.waitForFunction('HB.start', { timeout: 60000 }); await wait(1200);
    const shot = n => p.screenshot({ path: `build/shots/in-${kind}-${n}.png` });
    const press = async i => { await p.evaluate(i => { pad.buttons[i] = { pressed: true, value: 1 }; }, i); await wait(120); await p.evaluate(i => { pad.buttons[i] = { pressed: false, value: 0 }; }, i); await wait(500); };
    const key = async k => { await p.keyboard.press(k, { delay: 80 }); await wait(500); };
    if (kind === 'touch') {
      await shot(1); const c = await p.createCDPSession(), t = (type, ps) => c.send('Input.dispatchTouchEvent', { type, touchPoints: ps.map(([x, y], id) => ({ x, y, id })) });
      const tap = async (x, y) => { await t('touchStart', [[x, y]]); await wait(60); await t('touchEnd', []); await wait(900); };
      await tap(640, 118); await shot(2); await tap(640, 128); await shot(3); await tap(640, 362); await wait(5000); await shot(4);
      await t('touchStart', [[380, 180], [460, 180]]); for (let i = 0; i < 25; i++) { await t('touchMove', [[380 - i * 5, 180], [460 + i * 5, 180]]); await wait(25); } await t('touchEnd', []); await wait(500); await shot(5);
    } else if (kind === 'pad') {
      await p.evaluate(() => plug()); await press(13); await shot(1); await press(0); await shot(2); await press(0); await shot(3); await press(9); await wait(4500); await shot(4);
      await p.evaluate(() => { pad.axes = [0, 0, 0.9, 0]; }); await wait(700); await p.evaluate(() => { pad.axes = [0, 0, 0, 0]; }); await shot(5);
    } else { await p.mouse.click(970, 248); await wait(700); await p.mouse.click(970, 236); await wait(900); await p.mouse.click(950, 108); await wait(400); await p.keyboard.type('Browser Test'); await shot(1); await key('Enter'); await shot(2); await p.mouse.click(950, 665); await wait(4500); await shot(3); await key('Escape'); await shot(4); }
    console.log(kind, 'errors', errs.length, errs[0] || '');
  } catch (e) { console.log(kind, 'failed', e.message); } finally { await b.close(); }
}));
