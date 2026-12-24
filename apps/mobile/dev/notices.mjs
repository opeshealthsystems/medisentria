// Writes the licence notices of everything inside the app: node dev/notices.mjs <output file>
// Our own app has no notice here: this list is only about parts made by others.
import { execSync } from 'node:child_process';
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';

const out = process.argv[2];
if (!out) throw new Error('Say where to write the notices.');
const dirs = [...new Set(execSync('npm ls --omit=dev --all --parseable', { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).split(/\r?\n/).filter((d) => d.includes('node_modules')))];
const groups = new Map(), missing = [];
for (const dir of dirs) {
  const p = JSON.parse(readFileSync(path.join(dir, 'package.json'), 'utf8')), name = `${p.name} ${p.version}`;
  const files = readdirSync(dir).filter((f) => /^(licen[cs]e|copying|notice)/i.test(f));
  if (!files.length) { missing.push(`${name}: ${typeof p.license === 'string' ? p.license : p.license?.type ?? 'see its website'}`); continue; }
  const text = files.map((f) => readFileSync(path.join(dir, f), 'utf8').replace(/\r\n/g, '\n').trim()).join('\n\n');
  groups.set(text, [...(groups.get(text) ?? []), name]);
}
// SQLCipher's own notice must accompany the app; it is read from the source that is compiled into it.
const c = readFileSync('node_modules/expo-sqlite/vendor/sqlcipher/sqlite3.c', 'utf8').replace(/\r\n/g, '\n');
const at = c.search(/\*\*? Copyright \(c\) [^\n]*(zetetic)/i);
if (at < 0) throw new Error('The SQLCipher notice was not found.');
const zetetic = c.slice(at, c.indexOf('*/', at)).split('\n').map((l) => l.replace(/^\s*\*+ ?/, '')).join('\n').trim();
const line = `\n${'-'.repeat(78)}\n`;
writeFileSync(out, [`MEDISENTRIA Demo for Android: notices for parts made by others`, `SQLCipher\n\n${zetetic}`,
  'OpenSSL (libcrypto, used by SQLCipher), React Native, Hermes, AndroidX and Kotlin libraries\n\nOpenSSL 3, AndroidX and Kotlin: Apache License 2.0, https://www.apache.org/licenses/LICENSE-2.0\nReact Native and Hermes: MIT License, copyright (c) Meta Platforms, Inc. and affiliates.\nSQLite: public domain.',
  ...[...groups].map(([text, names]) => `${names.join('\n')}\n\n${text}`),
  `Packages that name their licence but include no licence file\n\n${missing.join('\n')}`].join(line) + '\n');
console.log(`${dirs.length} packages, ${groups.size} different notices, ${missing.length} without a file`);
