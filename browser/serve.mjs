// http://localhost:3020 : this computer only
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'; import { fileURLToPath } from 'node:url'; import { gateway } from '../../SolarSimCiv-website/server/src/play/gateway.mjs';
const here = path.dirname(fileURLToPath(import.meta.url)), types = { html: 'text/html; charset=utf-8', js: 'text/javascript', json: 'application/json', wasm: 'application/wasm', png: 'image/png', ogg: 'audio/ogg', txt: 'text/plain; charset=utf-8' };
// NAG, RELAYS: other addresses for sign-in and the relay list; LOCAL=1: relays on this computer too (tests)
const port = +process.env.PORT || 3020, server = http.createServer(), plain = gateway(server, { base: '/', origins: new Set([`http://localhost:${port}`, `http://127.0.0.1:${port}`]), nag: process.env.NAG || 'https://accounts.notaglitch.net', directory: process.env.RELAYS || 'https://solarsim.fun/api/relays', local: process.env.LOCAL === '1' });
server.on('request', (q, r) => {
  if (plain(q, r)) return;
  let p = path.posix.normalize(decodeURIComponent(new URL(q.url, 'http://x').pathname)); if (p.endsWith('/')) p += 'index.html';
  const root = /^\/(js|wasm-gc)\//.test(p) ? (process.env.BUILD || 'build') + '/generated/teavm' : 'web', f = path.join(here, root, p);
  if (!f.startsWith(here) || !fs.existsSync(f) || !fs.statSync(f).isFile()) { r.writeHead(404); return r.end(); }
  const size = fs.statSync(f).size, h = { 'content-type': types[p.split('.').pop()] || 'application/octet-stream', 'cache-control': 'no-cache', 'accept-ranges': 'bytes' }, m = /^bytes=(\d+)-(\d*)$/.exec(q.headers.range || '');
  if (m && +m[1] < size) { const a = +m[1], b = m[2] ? Math.min(+m[2], size - 1) : size - 1; r.writeHead(206, { ...h, 'content-range': `bytes ${a}-${b}/${size}`, 'content-length': b - a + 1 }); return fs.createReadStream(f, { start: a, end: b }).pipe(r); }
  r.writeHead(200, { ...h, 'content-length': size }); fs.createReadStream(f).pipe(r);
}); server.listen(port, '127.0.0.1');
