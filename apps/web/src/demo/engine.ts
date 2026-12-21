import { CATALOG } from './catalog';
import type { CallDef } from './types';
import { capabilitiesOf, personaOfToken } from './personas';
import { gen, type Ctx } from './synth';

/**
 * The demo server: answers the API calls the pages make with synthetic data that never leaves the browser.
 * Reads are generated from the response shapes the pages parse; writes change an in-memory store that a reload resets.
 */
const ROWS = 14;
const PAGE = 10;
type Row = Record<string, unknown>;
const segs = (p: string) => p.split('/').filter(Boolean);

const calls = CATALOG.calls.map((c) => ({ c, s: segs(c.path) }));
const unmatched = new Set<string>();
(window as unknown as { __demoUnmatched: Set<string> }).__demoUnmatched = unmatched;

function find(method: string, path: string, minLiteral = 0): { c: CallDef; s: string[] } | null {
  const ps = segs(path);
  let best: { c: CallDef; s: string[] } | null = null; let bestScore = -1;
  for (const x of calls) {
    if (x.c.method !== method || x.s.length !== ps.length) continue;
    let score = 0; let ok = true;
    for (let k = 0; k < ps.length; k++) {
      if (x.s[k] === ':p') continue;
      if (x.s[k] !== ps[k]) { ok = false; break; }
      score++;
    }
    if (ok && score > bestScore) { best = x; bestScore = score; }
  }
  return bestScore >= minLiteral ? best : null;
}

export type DemoMode = 'on' | 'empty' | 'error';
export function demoMode(): DemoMode {
  try {
    const q = new URLSearchParams(window.location.search).get('demo');
    if (q === 'empty' || q === 'error') sessionStorage.setItem('medisentria.demo.mode', q);
    else if (q === 'on') sessionStorage.removeItem('medisentria.demo.mode');
    const m = sessionStorage.getItem('medisentria.demo.mode');
    return m === 'empty' || m === 'error' ? m : 'on';
  } catch { return 'on'; }
}
const lang = (): 'en' | 'fr' => { try { return localStorage.getItem('medisentria.lang') === 'fr' ? 'fr' : 'en'; } catch { return 'en'; } };

// In-memory store: rows created by forms and changes made by decisions. A reload starts clean.
const created = new Map<string, Row[]>();
const patches = new Map<string, Row>();
const hintsOf = (c: CallDef) => CATALOG.hints[c.file] ?? {};
const ctxOf = (c: CallDef, collection: string, i: number, empty: boolean): Ctx => ({ collection, i, hints: hintsOf(c), lang: lang(), empty });
const idxOf = (id: string): number | null => { const m = /(?:-|^)(\d+)$/.exec(id); return m ? Math.max(0, Number(m[1]) - 1) : null; };

function patched(row: Row): Row {
  for (const v of Object.values(row)) if (typeof v === 'string' && patches.has(v)) Object.assign(row, patches.get(v));
  return row;
}
const idsOf = (row: Row) => Object.entries(row).filter(([k, v]) => typeof v === 'string' && (/(^|[a-z])Id$|^id$|Ref$/.test(k))).map(([, v]) => v as string);

function listItemSchema(c: CallDef) { return c.schema && c.schema.t === 'a' ? c.schema.i! : null; }
function genRow(c: CallDef, i: number, empty: boolean): Row | null {
  const it = listItemSchema(c);
  return it ? patched(gen(it, ctxOf(c, c.path, i, empty)) as Row) : null;
}
function findList(path: string) { return find('GET', path, 1); }

function json(body: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return new Response(status === 204 ? null : JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } });
}
const problem = (status: number, reason: string) => json({ reason }, status);

function csv(): Response {
  const rows = Array.from({ length: 6 }, (_, i) => `demo-${String(i + 1).padStart(2, '0')},Demo item ${i + 1},ACTIVE`);
  return new Response(['id,name,state', ...rows].join('\n'), { status: 200, headers: { 'Content-Type': 'text/csv' } });
}

const ACTION: [RegExp, string][] = [[/approve|accept|certify|sign/i, 'APPROVED'], [/reject|decline|deny/i, 'REJECTED'], [/activate|enable|start|go-?live/i, 'ACTIVE'], [/retire|close|complete|finish/i, 'CLOSED'],
  [/cancel|withdraw/i, 'CANCELLED'], [/verify|confirm/i, 'VERIFIED'], [/submit|propose|request/i, 'SUBMITTED'], [/send|publish|release/i, 'PUBLISHED'], [/review/i, 'IN_REVIEW'], [/suspend|revoke|contain/i, 'REVOKED']];
function nextState(action: string, body: Row): string | null {
  const d = typeof body.decision === 'string' ? body.decision : typeof body.outcome === 'string' ? body.outcome : action;
  for (const [re, s] of ACTION) if (re.test(d)) return s;
  return typeof body.decision === 'string' ? body.decision : null;
}

function handleGet(path: string, query: URLSearchParams, mode: DemoMode): Response {
  // A programme's facility chooser asks <programme>/facilities; every one has the same shape as the facility list.
  const hit = find('GET', path) ?? (/\/facilities$/.test(path) ? find('GET', '/facilities') : null);
  if (!hit) { unmatched.add(`GET ${path}`); return problem(404, 'DEMO_NOT_COVERED'); }
  const { c } = hit; const empty = mode === 'empty';
  if (c.kind === 'text') return csv();
  if (c.kind === 'list' || c.kind === 'headlist') {
    const all: Row[] = empty ? [] : Array.from({ length: ROWS }, (_, i) => genRow(c, i, false)!).filter(Boolean);
    let rows = [...(created.get(c.path) ?? []), ...all];
    for (const k of ['status', 'state']) { const f = query.get(k); if (f) rows = rows.filter((r) => String(r[k] ?? '').toLowerCase() === f.toLowerCase() || r[k] === undefined); }
    if (query.has('page')) {
      const n = Number(query.get('page')) || 0;
      return json(n === 0 ? rows : []);
    }
    const start = Number(query.get('cursor')) || 0; const lim = Math.min(Number(query.get('limit')) || PAGE, 50);
    const slice = rows.slice(start, start + lim); const next = start + lim < rows.length ? String(start + lim) : null;
    const headers: Record<string, string> = next ? { 'X-Next-Cursor': next } : {};
    if (c.kind === 'headlist') {
      const head = c.head ? (gen(c.head, ctxOf(c, c.path, 0, empty)) as Row) : {};
      const key = c.path === '/identity/report' ? 'revocationsAndSuspensions' : 'items';
      return json({ ...head, [key]: slice }, 200, headers);
    }
    return json(slice, 200, headers);
  }
  // one object (record page, report, summary) or a plain array
  if (!c.schema) return json({});
  const last = segs(path).pop() ?? '';
  const isDetail = hit.s[hit.s.length - 1] === ':p';
  if (isDetail) {
    if (empty) return problem(404, 'NOT_FOUND');
    const parent = '/' + segs(path).slice(0, -1).join('/');
    const list = findList(parent);
    const made = (created.get(list?.c.path ?? parent) ?? []).find((r) => idsOf(r).includes(last));
    if (made) return json(made);
    const i = idxOf(last);
    if (i === null || i >= ROWS) return problem(404, 'NOT_FOUND');
    const row = patched(gen(c.schema, ctxOf(c, list?.c.path ?? parent, i, false), '', '', true) as Row);
    return json(row);
  }
  const body = gen(c.schema, ctxOf(c, c.path, 0, empty), '', '', true);
  return json(Array.isArray(body) ? body : patched(body as Row));
}

function handlePost(path: string, body: Row): Response {
  const clean: Row = Object.fromEntries(Object.entries(body).filter(([k]) => k !== 'requestId'));
  const ps = segs(path);
  const post = find('POST', path, 1);
  // 1. create: POST to a collection that is also a readable list
  const list = findList(path);
  if (list && (list.c.kind === 'list' || list.c.kind === 'headlist')) {
    const mine = created.get(list.c.path) ?? [];
    const row = genRow(list.c, 100 + mine.length, false)!;
    const first = (k: string) => { const h = hintsOf(list.c)[k.toLowerCase()]; return h ? h[0] : null; };
    for (const [k, v] of Object.entries(clean)) if (k in row && !/(^|[a-z])Id$|^id$/.test(k) && typeof v !== 'object') row[k] = v;
    for (const k of ['status', 'state']) if (k in row) row[k] = first(k) ?? 'SUBMITTED';
    created.set(list.c.path, [row, ...mine]);
    const resp = post?.c.schema ? (gen(post.c.schema, ctxOf(post.c, list.c.path, 100 + mine.length, false), '', '', true) as Row) : {};
    for (const k of Object.keys(resp)) if (k in row) resp[k] = row[k];
    return json(Object.keys(resp).length ? resp : row, 201);
  }
  // 2. act on a row: .../<collection>/<id>/<action>[/...]
  for (let k = ps.length - 1; k >= 2; k--) {
    const parentPath = '/' + ps.slice(0, k - 1).join('/'); const id = ps[k - 1];
    const lst = findList(parentPath);
    if (!lst || (lst.c.kind !== 'list' && lst.c.kind !== 'headlist')) continue;
    const mine = created.get(lst.c.path) ?? [];
    const idx = mine.findIndex((r) => idsOf(r).includes(id));
    const i = idxOf(id);
    const base = idx >= 0 ? mine[idx] : i !== null && i < ROWS ? genRow(lst.c, i, false) : null;
    if (!base) break;
    const change: Row = {};
    for (const [kk, v] of Object.entries(clean)) if (kk in base && !/(^|[a-z])Id$|^id$/.test(kk) && typeof v !== 'object') change[kk] = v;
    const s = nextState(ps[k] ?? '', clean);
    if (s) for (const f of ['status', 'state']) if (f in base) change[f] = s;
    if (idx >= 0) mine[idx] = { ...base, ...change }; else for (const idv of idsOf(base)) patches.set(idv, { ...(patches.get(idv) ?? {}), ...change });
    const out = { ...base, ...change };
    if (post?.c.schema && post.c.schema.t === 'o') {
      const resp = gen(post.c.schema, ctxOf(post.c, lst.c.path, i ?? 0, false), '', '', true) as Row;
      for (const kk of Object.keys(resp)) if (kk in out) resp[kk] = out[kk];
      return json(resp);
    }
    return json(out);
  }
  // 3. anything else (a request that makes a new thing outside a list): answer with a plausible object
  if (post?.c.schema) {
    const n = (created.get('__other') ?? []).length;
    const resp = gen(post.c.schema, ctxOf(post.c, post.c.path, 100 + n, false), '', '', true) as Row;
    if (!Array.isArray(resp)) for (const [k, v] of Object.entries(clean)) if (k in resp && typeof v !== 'object' && !/(^|[a-z])Id$|^id$/.test(k)) resp[k] = v;
    created.set('__other', [...(created.get('__other') ?? []), {}]);
    return json(resp, 201);
  }
  if (!post) unmatched.add(`POST ${path}`);
  return json({});
}

export async function demoRespond(url: string, init: RequestInit = {}): Promise<Response> {
  const u = new URL(url, window.location.origin);
  const path = u.pathname.replace(/^\/api\/v1\/foundation/, '').replace(/^\/api\/v1/, '') || '/';
  const method = (init.method ?? 'GET').toUpperCase();
  if (path === '/access/me') {
    const auth = new Headers(init.headers).get('Authorization') ?? '';
    const p = personaOfToken(auth.replace(/^Bearer\s+/i, ''));
    return json({ subject: `demo.${p.id}@example.test`, roles: p.roles, capabilities: capabilitiesOf(p) });
  }
  const mode = demoMode();
  if (mode === 'error') return problem(503, 'DEMO_SERVER_UNAVAILABLE');
  if (method === 'GET') return handleGet(path, u.searchParams, mode);
  let body: Row = {};
  try { body = typeof init.body === 'string' ? (JSON.parse(init.body) as Row) : {}; } catch { /* no body */ }
  return handlePost(path, body);
}
