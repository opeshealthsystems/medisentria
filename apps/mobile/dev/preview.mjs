// Development only: serves the browser preview (npm run web) and relays the demonstration's sign-in and data, because a browser
// may not read another site's sign-in reply. The phone app talks to the demonstration directly and does not use this.
import http from 'node:http';
import { readFile } from 'node:fs/promises';
import path from 'node:path';

const DEMO = 'https://demo.medisentria.com';
const ROOT = path.resolve(process.argv[2] ?? 'dist');
const PORT = Number(process.env.PORT ?? 4631);
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.png': 'image/png', '.ttf': 'font/ttf', '.ico': 'image/x-icon', '.json': 'application/json' };

http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url, `http://127.0.0.1:${PORT}`);
    if (/^\/(api|synthetic)\//.test(url.pathname)) {
      const body = req.method === 'POST' ? await new Promise((r) => { const parts = []; req.on('data', (c) => parts.push(c)); req.on('end', () => r(Buffer.concat(parts))); }) : undefined;
      const headers = Object.fromEntries(['authorization', 'content-type'].filter((h) => req.headers[h]).map((h) => [h, req.headers[h]]));
      const r = await fetch(DEMO + url.pathname + url.search, { method: req.method, headers, body, redirect: 'manual' });
      const out = { 'content-type': r.headers.get('content-type') ?? 'application/json' };
      if (r.headers.has('location')) out.location = r.headers.get('location').replace(DEMO, '');
      if (r.headers.has('x-next-cursor')) out['x-next-cursor'] = r.headers.get('x-next-cursor');
      res.writeHead(r.status, out); return res.end(Buffer.from(await r.arrayBuffer()));
    }
    const file = path.join(ROOT, path.normalize(url.pathname));
    const wanted = file.startsWith(ROOT) && path.extname(file) ? file : path.join(ROOT, 'index.html');
    const data = await readFile(wanted);
    res.writeHead(200, { 'content-type': TYPES[path.extname(wanted)] ?? 'application/octet-stream' }); res.end(data);
  } catch { res.writeHead(502); res.end('unavailable'); }
}).listen(PORT, '127.0.0.1', () => console.log(`app preview on http://127.0.0.1:${PORT}`));
