// node saves.mjs [js|wasm] [own|files] : (own: lists, limits, deleting; files: downloads and loading; neither: both)
// the browser saves, in hidden Edges of their own
import { createRequire } from 'node:module'; import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path'; import { execFileSync } from 'node:child_process';
const pp = createRequire('E:/Projects/WebstormProjects/Achievements/package.json')('puppeteer-core'), wait = ms => new Promise(r => setTimeout(r, ms));
const kind = process.argv[2] || 'js', part = process.argv[3] || '', url = 'http://localhost:3020/?seed=63730' + (kind === 'wasm' ? '&wasm' : ''), tmp = n => fs.mkdtempSync(path.join(os.tmpdir(), 'ssweb-' + n + '-')); let bad = 0;
const ok = (what, yes, more = '') => { if (!yes) bad++; console.log(kind, yes ? 'ok  ' : 'FAIL', what, yes ? '' : more); };
async function play(dir, before) {
  const b = await pp.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true, userDataDir: dir, args: ['--mute-audio', '--no-first-run'], defaultViewport: { width: 1280, height: 720 } });
  const p = (await b.pages())[0], g = { b, p, errs: [] }; p.on('pageerror', e => g.errs.push(String(e).slice(0, 200)));
  const c = await b.target().createCDPSession(); g.down = tmp('down'); await c.send('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: g.down });
  if (before) await p.evaluateOnNewDocument(before);
  g.open = async () => { await p.goto(url); await p.waitForFunction('HB.start', { timeout: 60000 }); await wait(1200); };
  // everything written on screen, with its place
  g.texts = () => p.evaluate(() => new Promise(done => { const f = HB.drawText, c = document.getElementById('game').getContext('2d'), l = []; HB.drawText = (...a) => { const m = c.getTransform(); l.push([a[0], m.a * a[1] + m.e, m.d * a[2] + m.f]); return f(...a); }; setTimeout(() => { HB.drawText = f; done(l); }, 150); }));
  g.sees = async t => (await g.texts()).some(x => x[0].includes(t));
  g.soon = async (...t) => { for (let i = 0; i < 40; i++) { const now = await g.texts(); if (now.some(x => t.some(y => x[0].includes(y)))) return true; await wait(100); } return false; }; // the computer may be busy
  g.click = async (t, nth = 0) => { await g.soon(t); const u = []; for (const x of await g.texts()) if (x[0] === t && !u.some(y => Math.abs(y[1] - x[1]) + Math.abs(y[2] - x[2]) < 8)) u.push(x); const at = u.at(nth); if (!at) throw new Error(`no "${t}" on screen: ` + [...new Set((await g.texts()).map(x => x[0]))].slice(0, 40).join(' | ')); await p.mouse.click(at[1], at[2] - 3); await wait(700); };
  g.shot = n => p.screenshot({ path: `build/shots/save-${kind}-${n}.png` });
  g.saves = async () => { await g.open(); await g.click('Singleplayer'); await g.click('Saved Galaxies'); };
  g.make = async () => { await g.open(); await g.click('Singleplayer'); await g.click('New Galaxy'); await p.mouse.click(950, 665); await wait(4500); await p.keyboard.press('Escape', { delay: 80 }); await wait(700); };
  g.pick = async (button, f) => { await g.soon(button); const w = p.waitForFileChooser({ timeout: 15000 }); w.catch(() => {}); await g.click(button); await (await w).accept([f]); await g.soon('Load this galaxy?', 'Load these galaxies?', 'OK'); };
  g.file = f => g.pick('Load from file', f);
  g.store = () => p.evaluate(() => HB.storeGet('solarsim') || '');
  g.slots = async () => (/^slots=(.*)$/m.exec(await g.store()) || [, ''])[1].split(',').filter(Boolean);
  await g.open(); return g;
}
const a = await play(tmp('a')), x = await play(tmp('b'));
try {
  if (part !== 'files') {
  for (let i = 0; i < 3; i++) await a.make();
  await a.saves(); await a.shot('list'); ok('three galaxies kept after a reload', (await a.slots()).length === 3, await a.slots()); ok('warning shown', await a.sees('It may be deleted'));
  const was = await a.store(); await a.open(); await a.click('Singleplayer'); ok('count shown', await a.sees('3 of 3 in this browser')); await a.click('New Galaxy'); await a.shot('full');
  ok('a fourth is refused', await a.sees('All 3 saves are in use')); await a.click('Cancel'); ok('nothing was deleted', (await a.slots()).length === 3 && (await a.store()).match(/^civ\.\d+=/gm).length === was.match(/^civ\.\d+=/gm).length);
  // a second tab may not open it too
  const t2 = await a.b.newPage(); await t2.goto(url); await wait(4000); ok('second tab refused', (await t2.evaluate(() => document.getElementById('load')?.textContent || '')).includes('another tab')); await t2.close();
  } else await a.make();
  if (part !== 'own') {
  await a.saves(); await a.click('Download'); for (let i = 0; i < 40 && !fs.readdirSync(a.down).some(f => f.endsWith('.ssworld')); i++) await wait(150); const name = fs.readdirSync(a.down)[0], file = path.join(a.down, name || '-'); ok('downloaded', /^[^.]+\.ssworld$/.test(name), name); const py = (code, ...a) => execFileSync('python', ['-I', '-c', 'import sys,zipfile,os\n' + code, ...a], { encoding: 'utf8' });
  const list = py('z=zipfile.ZipFile(sys.argv[1]); assert z.testzip() is None; z.extractall(sys.argv[2]); print("\\n".join(z.namelist()))', file, a.down).trim().split(/\r?\n/); ok('a zip any program opens, with the folder in it', list.length === 2 && /^[^/]+\/world\.txt$/.test(list[0]) && /^[^/]+\/world\.json$/.test(list[1]), list);
  const dir = path.join(a.down, list[0].split('/')[0]), text = fs.readFileSync(path.join(dir, 'world.txt'), 'utf8'); ok('world.json is right', JSON.parse(fs.readFileSync(path.join(dir, 'world.json'), 'utf8')).seed === '63730');
  const again = path.join(a.down, 'again.zip'); py('z=zipfile.ZipFile(sys.argv[1],"w",zipfile.ZIP_STORED)\nfor r,d,f in os.walk(sys.argv[2]):\n  for n in f: z.write(os.path.join(r,n),"deep/er/"+n)\nz.close()', again, dir);
  ok('one galaxy in the file, and nothing else', text.match(/^slot=/gm).length === 1 && text.split('\n').every(l => !l || /^((slot|state|gstate|worldgen|civ|civ\.mods|guide|syslist|orbit\.rate|mods\.slot)=|sys\.\d+=)/.test(l)));
  // the installed games' own code: reads what the browser wrote, and writes what the browser will read
  const game = (...a) => execFileSync('java', ['-cp', ['build/check', ...['server/build/classes/java/main'].map(x => path.resolve('../../SaveFolders-windows', x))].join(';'), 'net.notaglitch.SolarSim.WorldCheck', ...a], { encoding: 'utf8' }).trim(), made = path.join(a.down, 'made.ssworld');
  ok('the installed games read it', game('read', file) === 'ok', game('read', file)); game('write', file, made);
  // another browser
  await x.saves(); await x.shot('empty'); await x.file(file); await x.shot('ask'); ok('asks before loading', await x.sees('Load this galaxy?')); await x.click('Cancel'); ok('cancel loads nothing', (await x.slots()).length === 0);
  await x.file(file); { const at = (await x.texts()).filter(q => q[0] === 'Load').at(-1); await x.p.mouse.click(at[1], at[2] - 3); await x.p.waitForFunction(() => /^slots=\d/m.test(HB.storeGet('solarsim') || '')); } await x.open(); ok('kept though the page closed at once', (await x.slots()).length === 1); await x.saves(); ok('loaded', (await x.slots()).length === 1); const key = s => l => new RegExp(`^${s}(?:\\.\\d+)?=(.*)$`, 'm').exec(l)?.[1];
  const un = s => s?.replace(/\\(.)/g, (_, c) => c === 't' ? '\t' : c === 'n' ? '\n' : c); const st = await x.store(); ok('same civilization text', un(key('civ')(st)) === un(key('civ')(text)) && un(key('slot')(st)) === un(key('slot')(text)));
  await x.open(); await x.click('Singleplayer'); await x.click('Continue Galaxy'); await wait(3500); await x.shot('continued'); ok('it opens after a reload', !await x.sees('Continue Galaxy') && !await x.sees('New Galaxy'));
  await x.saves(); await x.pick('Load a folder', dir); ok('a folder', await x.sees('Load this galaxy?')); await x.click('Cancel'); await x.file(made); ok('a file from the installed games', await x.sees('Load this galaxy?')); await x.click('Cancel'); await x.file(path.join(dir, 'world.txt')); ok('world.txt alone', await x.sees('Load this galaxy?')); await x.click('Cancel'); await x.file(again); ok('a .zip made elsewhere', await x.sees('Load this galaxy?')); await x.click('Load'); ok('two now', (await x.slots()).length === 2); { const del = (await x.texts()).find(q => q[0] === 'Download'); for (let i = 0; i < 2; i++) { await x.p.mouse.click(966, del[2] - 3); await wait(300); } await wait(600); ok('one again', (await x.slots()).length === 1); }
  const bomb = path.join(a.down, 'bomb.zip'); py('z=zipfile.ZipFile(sys.argv[1],"w",zipfile.ZIP_DEFLATED); z.writestr("x/world.txt", b"a"*60000000); z.close()', bomb);
  const w = (n, t) => { const f = path.join(x.down, n); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.writeFileSync(f, t); return f; };
  await x.saves(); for (const [n, t, say] of [['cut.ssworld', fs.readFileSync(file).subarray(0, 900), 'no SolarSim Civ galaxy'], ['bomb.zip', fs.readFileSync(bomb), 'no SolarSim Civ galaxy'], ['junk.png', Buffer.from([137, 80, 78, 71, 0, 1, 2, 255]), 'no SolarSim Civ galaxy'], ['cut/world.txt', text.replace(/^slot=.*$/m, 'slot=Broken\\t1'), 'damaged'], ['huge/world.txt', text.replace(/^(slot=[^\\]*\\t\d+\\t)\d+/m, '$1999999999'), 'damaged'], ['civ/world.txt', text.replace(/^civ=civ\d+/m, 'civ=civ99'), 'damaged']]) { await x.file(w(n, t)); ok('refused ' + n, await x.sees(say), (await x.texts()).map(q => q[0]).slice(-8).join(' | ')); if (n === 'junk.png') await x.shot('refused'); await x.click('OK'); }
  ok('still one', (await x.slots()).length === 1);
  await x.file(w('vers/world.txt', text.trimEnd() + '\nmods.slot=ores\nmods.versions=ores 1.2.0 More Ores;\n')); await x.click('Load'); await x.saves(); const had = new Set(fs.readdirSync(x.down)); await x.click('Download'); let got; for (let i = 0; i < 40 && !(got = fs.readdirSync(x.down).find(f => f.endsWith('.ssworld') && !had.has(f))); i++) await wait(150);
  ok('mods and their versions stay with a galaxy', /^mods\.versions=ores 1\.2\.0 More Ores;$/m.test(py('print(zipfile.ZipFile(sys.argv[1]).read(sys.argv[2]).decode())', path.join(x.down, got || '-'), got.replace(/( \(\d+\))?\.ssworld$/, '') + '/world.txt').replace(/\r/g, '')), got);
  { const del = (await x.texts()).find(q => q[0] === 'Download'); for (let i = 0; i < 2; i++) { await x.p.mouse.click(966, del[2] - 3); await wait(300); } await wait(600); ok('and go with it', (await x.slots()).length === 1 && !await x.p.evaluate(() => /mods\.versions/.test(JSON.stringify([HB.storeGet('solarsim'), HB.storeGet('solarsim_worlds')])))); }
  const pc = process.env.PC_SAVE; if (pc) { const before = await x.store(); await x.file(pc); await x.shot('pc'); ok('a whole PC file: the newest that fit', await x.sees('Load these galaxies?')); await x.click('Load'); ok('two came in', (await x.slots()).length === 3); const now = await x.store(); ok('no other settings taken', !/nag|token|session/i.test(now.split('\n').filter(l => !before.includes(l)).map(l => l.split('=')[0]).join())); ok('the one before is unchanged', key('civ')(before) && now.includes(key('civ')(before)));
    await x.open(); await x.click('Singleplayer'); await x.click('Saved Galaxies'); await x.shot('pc-list'); await x.click('Test'); await wait(3500); await x.shot('pc-open'); ok('a PC galaxy opens', !await x.sees('Load from file')); }
  }
  if (part !== 'files') {
  // deleting leaves nothing behind
  const n0 = (await a.slots()).length; await a.saves(); await a.shot('before-delete'); const del = (await a.texts()).find(q => q[0] === 'Download'); await a.p.mouse.click(966, del[2] - 3); await wait(300); await a.p.mouse.click(966, del[2] - 3); await wait(800); const left = await a.slots();
  ok('deleted after two presses', left.length === n0 - 1, left); ok('nothing of it is left', (await a.store()).match(/^(?:slot|civ|guide|civ\.mods|state|gstate)\.(\d+)=/gm).every(l => left.includes(/\.(\d+)=/.exec(l)[1]))); await a.open(); ok('gone after a reload too', (await a.slots()).length === left.length);
  // a browser that keeps nothing
  const q = await play(tmp('q'), () => { indexedDB.open = () => { throw new Error('off'); }; }); await q.make(); await q.click('Saved Galaxies').catch(() => {}); ok('says so when it can\'t save', await q.p.evaluate(() => HB.storeFailed())); await q.shot('cant'); ok('no errors then', !q.errs.length, q.errs[0]); await q.b.close();
  }
} catch (e) { bad++; console.log(kind, 'FAIL', e.message); await a.shot('err-a'); await x.shot('err-b'); }
ok('no page errors', !a.errs.length && !x.errs.length, a.errs[0] || x.errs[0]); await a.b.close(); await x.b.close(); console.log(kind, bad ? bad + ' FAILED' : 'all passed');
