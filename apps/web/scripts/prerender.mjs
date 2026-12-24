// Makes the public website from a finished application build. The build itself is not changed: the product and the demonstration keep using it.
//   node scripts/prerender.mjs --in dist --out <new or empty folder>
// Beside the folder it writes <folder>.csp-hash.txt: the hash the web server's Content-Security-Policy needs for the inline start script.
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { gzipSync } from 'node:zlib';
import { dirname, extname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';

process.env.NODE_ENV = 'production';
const { createServer } = await import('vite');
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const { values } = parseArgs({ options: { in: { type: 'string', default: join(root, 'dist') }, out: { type: 'string' } } });
if (!values.out) throw new Error('Say where to write: --out <new or empty folder>');
const from = resolve(values.in), to = resolve(values.out);
if (!existsSync(join(from, 'index.html'))) throw new Error(`No build in ${from}. Run "npm run build" first.`);
if (existsSync(to) && readdirSync(to).length) throw new Error(`${to} is not empty. Choose a new folder.`);

const vite = await createServer({ root, mode: 'production', appType: 'custom', logLevel: 'error', server: { middlewareMode: true, hmr: false, ws: false }, optimizeDeps: { noDiscovery: true } });
try {
  const { publicFiles, startScriptHash } = await vite.ssrLoadModule('/src/seo/prerenderEntry.tsx');
  const files = publicFiles(readFileSync(join(from, 'index.html'), 'utf8'));
  cpSync(from, to, { recursive: true });
  for (const [name, text] of Object.entries(files)) {
    mkdirSync(dirname(join(to, name)), { recursive: true });
    writeFileSync(join(to, name), text);
    console.log(`${String(Buffer.byteLength(text)).padStart(9)}  ${name}`);
  }
  // Ready-made .gz copies for nginx gzip_static. Not of config.js: it may be edited on the server, and an old copy would then be served.
  const TEXT = new Set(['.html', '.js', '.css', '.svg', '.txt', '.xml', '.json', '.webmanifest']);
  let zipped = 0;
  for (const e of readdirSync(to, { recursive: true, withFileTypes: true })) {
    if (!e.isFile() || !TEXT.has(extname(e.name)) || e.name === 'config.js') continue;
    const file = join(e.parentPath, e.name);
    writeFileSync(`${file}.gz`, gzipSync(readFileSync(file), { level: 9 }));
    zipped += 1;
  }
  console.log(`${zipped} .gz copies`);
  writeFileSync(`${to}.csp-hash.txt`, `'${startScriptHash()}'\n`);
  console.log(`CSP script-src hash (also in ${to}.csp-hash.txt): '${startScriptHash()}'`);
  console.log(`Public website written to ${to}`);
} finally {
  await vite.close();
}
