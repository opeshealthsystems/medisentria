// Builds src/demo/catalog.ts: every API call the pages make (method, path pattern, response shape), read from the
// real page code with the TypeScript compiler. Run: node scripts/gen-demo-catalog.mjs. The output is committed.
import ts from 'typescript';
import { readFileSync, writeFileSync, readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const files = ['pages', 'components'].flatMap((d) => readdirSync(join(root, 'src', d), { recursive: true }).map(String).filter((f) => /\.tsx?$/.test(f) && !/\.test\./.test(f)).map((f) => join(root, 'src', d, f)));
const cfg = ts.getParsedCommandLineOfConfigFile(join(root, 'tsconfig.json'), {}, { ...ts.sys, onUnRecoverableConfigFileDiagnostic: () => {} });
const program = ts.createProgram(files, cfg.options);
const checker = program.getTypeChecker();
const SENTINEL = '\u0001';

function constText(node, depth = 0) {
  if (depth > 6 || !node) return null;
  if (ts.isStringLiteralLike(node)) return node.text;
  if (ts.isParenthesizedExpression(node) || ts.isAsExpression(node)) return constText(node.expression, depth + 1);
  if (ts.isTemplateExpression(node)) {
    let out = node.head.text;
    for (const sp of node.templateSpans) { const v = constText(sp.expression, depth + 1); out += (v === null ? SENTINEL : v) + sp.literal.text; }
    return out;
  }
  if (ts.isIdentifier(node)) {
    const sym = checker.getSymbolAtLocation(node);
    const d = sym?.valueDeclaration;
    if (d && ts.isVariableDeclaration(d) && d.initializer && (d.parent.flags & ts.NodeFlags.Const)) return constText(d.initializer, depth + 1);
    return null;
  }
  if (ts.isBinaryExpression(node) && node.operatorToken.kind === ts.SyntaxKind.PlusToken) { const a = constText(node.left, depth + 1), b = constText(node.right, depth + 1); return a === null || b === null ? null : a + b; }
  return null;
}
function pattern(node) {
  let s = constText(node);
  if (s === null) return null;
  s = s.split('?')[0].replace(/\/+$/, '');
  // an unresolved piece directly after "/" is an id segment; anywhere else it is a suffix or query and is dropped
  s = s.replace(/\/\u0001/g, '/:p').replace(/\u0001/g, '');
  if (!s.startsWith('/') && !s.startsWith(':')) return null;
  return s.startsWith(':') ? null : s;
}

const seen = new Map();
function schemaOf(type, depth = 0) {
  if (depth > 5) return { t: 'any' };
  const f = type.flags;
  if (type.isUnion()) {
    const parts = type.types;
    const nullable = parts.some((p) => p.flags & (ts.TypeFlags.Null | ts.TypeFlags.Undefined | ts.TypeFlags.Void));
    const rest = parts.filter((p) => !(p.flags & (ts.TypeFlags.Null | ts.TypeFlags.Undefined | ts.TypeFlags.Void)));
    if (rest.length && rest.every((p) => p.isStringLiteral())) return { t: 'e', v: rest.map((p) => p.value), n: nullable ? 1 : 0 };
    if (rest.length && rest.every((p) => p.flags & ts.TypeFlags.BooleanLiteral)) return { t: 'b', n: nullable ? 1 : 0 };
    if (rest.length === 1) return { ...schemaOf(rest[0], depth), n: nullable ? 1 : 0 };
    if (rest.length && rest.every((p) => p.flags & ts.TypeFlags.NumberLike)) return { t: 'n', n: nullable ? 1 : 0 };
    if (rest.length) return { ...schemaOf(rest[0], depth), n: nullable ? 1 : 0 };
    return { t: 'any' };
  }
  if (f & ts.TypeFlags.StringLiteral) return { t: 'e', v: [type.value] };
  if (f & ts.TypeFlags.StringLike) return { t: 's' };
  if (f & ts.TypeFlags.NumberLike) return { t: 'n' };
  if (f & ts.TypeFlags.BooleanLike) return { t: 'b' };
  if (f & (ts.TypeFlags.Null | ts.TypeFlags.Undefined)) return { t: 'any', n: 1 };
  if (checker.isArrayType(type)) return { t: 'a', i: schemaOf(checker.getTypeArguments(type)[0], depth + 1) };
  if (checker.isTupleType(type)) return { t: 'a', i: { t: 's' } };
  if (f & ts.TypeFlags.Object) {
    const props = checker.getPropertiesOfType(type);
    const idx = type.getStringIndexType?.();
    if (!props.length && idx) return { t: 'r', i: schemaOf(idx, depth + 1) };
    const p = {}; const opt = [];
    for (const sym of props) {
      const pt = checker.getTypeOfSymbol(sym);
      if (pt.getCallSignatures().length) continue;
      p[sym.name] = schemaOf(pt, depth + 1);
      if (sym.flags & ts.SymbolFlags.Optional) opt.push(sym.name);
    }
    return { t: 'o', p, ...(opt.length ? { o: opt } : {}) };
  }
  return { t: 'any' };
}
const typeArgSchema = (call, i) => { const ta = call.typeArguments?.[i]; return ta ? schemaOf(checker.getTypeFromTypeNode(ta)) : null; };

// Per-file lists of upper-case state words (const STATUSES = ['A','B']) used to give plain string fields valid values.
function hintsOf(sf) {
  const h = {};
  const visit = (n) => {
    if (ts.isVariableDeclaration(n) && ts.isIdentifier(n.name) && n.initializer && (ts.isArrayLiteralExpression(n.initializer) || (ts.isAsExpression(n.initializer) && ts.isArrayLiteralExpression(n.initializer.expression)))) {
      const arr = ts.isArrayLiteralExpression(n.initializer) ? n.initializer : n.initializer.expression;
      const vals = arr.elements.filter(ts.isStringLiteralLike).map((e) => e.text);
      if (vals.length >= 2 && vals.length === arr.elements.length && vals.every((v) => /^[A-Z][A-Z0-9_]+$/.test(v))) h[n.name.text.toLowerCase().replace(/s$/, '')] = vals;
    }
    ts.forEachChild(n, visit);
  };
  visit(sf); return h;
}

// Calls whose path is built from a prop (not a constant): the real paths, so the demo can answer them.
const ALIASES = { 'pages/accountSecurity.tsx': ['/identity/accounts'], 'pages/dashboards.tsx': ['/dashboard/facility', '/dashboard/district', '/dashboard/region'] };
const calls = [];
const hints = {};
const caps = new Set();
for (const sf of program.getSourceFiles()) {
  if (!files.includes(resolve(sf.fileName))) continue;
  const file = sf.fileName.replace(root + '/src/', '');
  hints[file] = hintsOf(sf);
  const visit = (n) => {
    if (ts.isCallExpression(n) && ts.isIdentifier(n.expression)) {
      const fn = n.expression.text; const a = n.arguments;
      if (fn === 'can' && a[0] && ts.isStringLiteralLike(a[0])) caps.add(a[0].text);
      let method = 'GET', pathNode = null, kind = null, schema = null, head = null;
      if (fn === 'api') { method = a[0] && ts.isStringLiteralLike(a[0]) ? a[0].text : 'GET'; pathNode = a[1]; kind = 'api'; schema = typeArgSchema(n, 0); }
      else if (fn === 'apiPage' || fn === 'apiAll') { pathNode = a[0]; kind = 'list'; const s = typeArgSchema(n, 0); schema = s && { t: 'a', i: s }; }
      else if (fn === 'usePagedList') { pathNode = a[0]; const s = typeArgSchema(n, 0); const hd = typeArgSchema(n, 1); if (hd && a[3]) { kind = 'headlist'; schema = { t: 'a', i: s }; head = hd; } else { kind = 'list'; schema = s && { t: 'a', i: s }; } }
      else if (fn === 'apiText' || fn === 'downloadCsv') { pathNode = a[0]; kind = 'text'; }
      if (kind && pathNode) {
        let pat = pattern(pathNode);
        // usePagedList(cond ? path : null): look inside conditionals
        if (!pat && ts.isConditionalExpression(pathNode)) pat = pattern(pathNode.whenTrue);
        if (pat) calls.push({ file, method, path: pat, kind, schema, head });
        else if (ALIASES[file] && kind === 'api') for (const path of ALIASES[file]) calls.push({ file, method, path, kind, schema, head });
      }
    }
    ts.forEachChild(n, visit);
  };
  visit(sf);
}
const routes = readFileSync(join(root, 'src/routes.ts'), 'utf8');
for (const m of routes.matchAll(/cap\('([^']+)'((?:,\s*'[^']+')+)\)/g)) for (const o of m[2].matchAll(/'([^']+)'/g)) caps.add(`${m[1]}.${o[1]}`);

// Calls that go through a helper the compiler cannot follow: the shapes the pages read from them.
const auditRow = calls.find((c) => c.path === '/audit/register/:p')?.schema;
if (auditRow) calls.push({ file: 'pages/audit.tsx', method: 'GET', path: '/audit/register', kind: 'api', schema: { t: 'o', p: { items: { t: 'a', i: auditRow }, nextBeforeSeq: { t: 'any', n: 1 } } }, head: null });
// Merge duplicates (same method+path): keep the richest schema.
const by = new Map();
for (const c of calls) {
  const k = `${c.method} ${c.path}`; const old = by.get(k);
  if (!old || JSON.stringify(c.schema ?? 0).length > JSON.stringify(old.schema ?? 0).length) by.set(k, c);
}
const out = { calls: [...by.values()], hints, caps: [...caps].sort() };
writeFileSync(join(root, 'src/demo/catalog.ts'), `// Generated by scripts/gen-demo-catalog.mjs from the page code. Do not edit.\nimport type { Catalog } from './types';\nexport const CATALOG: Catalog = ${JSON.stringify(out)};\n`);
console.log(out.calls.length, 'calls;', out.caps.length, 'capabilities;', JSON.stringify(out).length, 'bytes');
