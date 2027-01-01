// node parity.mjs : sixty days with the parity mod (../console/nettest/parity) must come out as on every other version
// first: PARITY=1 node prepare.mjs && ./gradlew --offline -Pparity generateJavaScript generateWasmGC copyWasmGCRuntime
import { createRequire } from 'node:module'; import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path'; import { execFileSync, spawn } from 'node:child_process';
const pp = createRequire('E:/Projects/WebstormProjects/Achievements/package.json')('puppeteer-core'), wait = ms => new Promise(r => setTimeout(r, ms)), at = '../console/nettest/parity', tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'sspar-')), mod = path.join(tmp, 'parity.ssmod');
execFileSync('python', ['-I', '-c', `import os,sys,zipfile
with zipfile.ZipFile(sys.argv[1],'w',zipfile.ZIP_DEFLATED) as z:
  for d,_,fs in os.walk(sys.argv[2]):
    for f in sorted(fs):
      p=os.path.join(d,f); z.writestr(os.path.relpath(p,sys.argv[2]).replace(os.sep,'/'),open(p,'rb').read().replace(b'\\r\\n',b'\\n'))`, mod, at + '/mod']);
const want = fs.readFileSync(at + '/expected.txt', 'utf8').replace(/\r/g, '').trim().split('\n'), web = spawn('node', ['serve.mjs'], { env: { ...process.env, PORT: 3060, BUILD: 'build-parity' }, stdio: 'inherit' }); await wait(600); let bad = 0;
await Promise.all(['js', 'wasm'].map(async kind => {
  const b = await pp.launch({ executablePath: 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', headless: true, userDataDir: fs.mkdtempSync(path.join(os.tmpdir(), 'ssweb-')), args: ['--mute-audio', '--no-first-run'] }), p = (await b.pages())[0], log = []; p.on('console', m => log.push(...m.text().split('\n'))); p.on('pageerror', e => log.push('ERR ' + e));
  await p.goto('http://localhost:3060/?seed=63730' + (kind === 'wasm' ? '&wasm' : '')); await p.waitForFunction('HB.start', { timeout: 60000 });
  await p.evaluate(b64 => { const d = new DataTransfer(); d.items.add(new File([Uint8Array.from(atob(b64), c => c.charCodeAt(0))], 'parity.ssmod')); dispatchEvent(new DragEvent('drop', { dataTransfer: d, cancelable: true })); }, fs.readFileSync(mod).toString('base64'));
  for (let i = 0; i < 160 && !log.some(l => /PARITY DONE|^ERR/.test(l)); i++) await wait(250); const got = log.filter(l => /^\[(Mod:)?parity\]/.test(l)).slice(0, want.length), i = want.findIndex((l, i) => l !== got[i]);
  if (i < 0) console.log(kind, 'ok   the same,', want.length, 'lines'); else { bad++; console.log(kind, 'FAIL line', i + 1, '\nwant', want[i], '\ngot ', got[i], '\n', log.filter(l => !l.startsWith('[')).slice(0, 8).join('\n')); } await b.close();
})); web.kill(); process.exit(bad ? 1 : 0);
