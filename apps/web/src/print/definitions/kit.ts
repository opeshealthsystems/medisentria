import { api, apiPage, apiPageBody, pagedPath } from '../../api';
import { loc } from '../../format';
import { translate, type Key } from '../../i18n';
import { label, STATE_LABELS } from '../../labels';
import type { Choice, Ctx, Definition } from '../catalogue';
import { num, type Block, type Cell, type Doc, type FigureItem, type Num, type Point, type Source, type TextCell, type Tone } from '../model';
import { p, type Word } from '../words';

export type { Ctx, Definition, Choice, Block, Doc, Cell, Point, Num, FigureItem };
/** What a figure means: act = somebody must act when it is above zero; wait = work is waiting; plain = information. The same weights as on the start page. */
export type Weight = 'act' | 'wait' | 'plain';
export const toneFor = (v: Num, weight: Weight): Tone => (v.n === null || weight === 'plain' ? 'plain' : v.n > 0 ? (weight === 'act' ? 'critical' : 'waiting') : 'good');

export const kit = (c: Ctx) => {
  const l = c.lang;
  const t = (k: string, v?: Record<string, string | number>) => (translate(l, k as Key, { country: l === 'fr' ? c.profile.countryNameFr : c.profile.countryNameEn, timezone: c.profile.timezone, currency: c.profile.currency, ...v }) as string | undefined) ?? k;
  const date = (iso: string | null | undefined) => (iso ? new Date(iso.length === 10 ? `${iso}T00:00:00` : iso).toLocaleDateString(loc(l), { day: 'numeric', month: 'short', year: 'numeric' }) : '');
  const time = (iso: string | null | undefined) => (iso ? new Date(iso).toLocaleString(loc(l), { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' }) : '');
  const monthLabel = (m: string) => new Date(`${m}-01T00:00:00Z`).toLocaleDateString(loc(l), { month: 'short', timeZone: 'UTC' }) + `|${m.slice(0, 4)}`;
  const monthLong = (m: string) => new Date(`${m}-01T00:00:00Z`).toLocaleDateString(loc(l), { month: 'long', year: 'numeric', timeZone: 'UTC' });
  const f = (key: string, value: unknown, weight: Weight = 'plain', unit?: string): FigureItem => { const v = isShaped(value) ? value : num(value, 'MISSING', unit); return { label: t(key), value: v, tone: toneFor(v, weight) }; };
  const nation = l === 'fr' ? c.profile.countryNameFr : c.profile.countryNameEn;
  return {
    l, t, w: (k: Word, v?: Record<string, string>) => p(l, k, v), date, time, monthLabel, monthLong, f, nation,
    state: (s: string | null | undefined) => (s ? label(STATE_LABELS, s, l) : ''),
    /** English, French: for words that only the documents use. */
    s: (en: string, fr: string) => (l === 'fr' ? fr : en),
    doc: (d: Partial<Doc> & Pick<Doc, 'kind' | 'capability' | 'title' | 'blocks'>): Doc => ({ lang: l, classification: d.personal ? 'CONFIDENTIAL' : 'INTERNAL', sources: [], preparedBy: c.person, preparedAt: new Date().toISOString(), ...d }),
  };
};
const isShaped = (v: unknown): v is Num => !!v && typeof v === 'object' && 'n' in v;

/** A published figure with the server's word for why it is not there. Withheld stays withheld. */
export const cell = (x: { value: number | null; status?: string; suppressed?: boolean } | null | undefined, unit?: string): Num =>
  !x ? num(null) : x.suppressed || x.status === 'SUPPRESSED' || x.status === 'LINKED' ? num(null, 'WITHHELD', unit) : x.status && x.status !== 'OK' ? num(null, 'MISSING', unit) : num(x.value, 'MISSING', unit);
/** Percentages that the server sends as text ("85.0") or not at all. */
export const pct = (v: unknown): Num => num(typeof v === 'string' ? v.replace(/\s*%$/, '') : v, 'MISSING', '%');

export const get = <T,>(path: string) => api<T>('GET', path);
/** The first rows of a list, page by page up to a limit, and whether more exist. Never everything. */
export async function first<T>(path: string, limit: number, filter?: string): Promise<{ items: T[]; more: boolean }> {
  const items: T[] = []; let cursor: string | null = null;
  do { const r: { items: T[]; next: string | null } = await apiPage<T>(pagedPath(path, cursor, Math.min(200, limit - items.length)), filter); items.push(...r.items); cursor = r.next; } while (cursor && items.length < limit);
  return { items: items.slice(0, limit), more: cursor !== null || items.length > limit };
}
/** The same for an address whose answer is one object that carries the rows. */
export async function firstIn<B, T>(path: string, limit: number, pick: (b: B) => T[]): Promise<{ body: B | null; items: T[]; more: boolean }> {
  const items: T[] = []; let cursor: string | null = null, body: B | null = null;
  do { const r: { body: B | null; next: string | null } = await apiPageBody<B>(pagedPath(path, cursor, Math.min(200, limit - items.length))); body ??= r.body; if (r.body) items.push(...pick(r.body)); cursor = r.next; } while (cursor && items.length < limit);
  return { body, items: items.slice(0, limit), more: cursor !== null || items.length > limit };
}
export const MAX_ROWS = 500;
export const rowsChoice = (c: Ctx): Choice => ({ id: 'rows', label: p(c.lang, 'rowLimit'), kind: 'select', value: '100', options: [50, 100, 250, MAX_ROWS].map((n) => ({ value: String(n), label: n.toLocaleString(loc(c.lang)) })) });
export const rowsOf = (v: Record<string, string>) => Math.min(MAX_ROWS, Math.max(1, Number(v.rows) || 100));

const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
export const today = () => iso(new Date());
export const daysAgo = (n: number, from = new Date()) => { const d = new Date(from); d.setDate(d.getDate() - n); return iso(d); };
export const dates = (c: Ctx, from: string, to: string): Choice[] => [{ id: 'from', label: p(c.lang, 'from'), kind: 'date', value: c.search.get('from') ?? from }, { id: 'to', label: p(c.lang, 'to'), kind: 'date', value: c.search.get('to') ?? to }];
export const query = (o: Record<string, string | undefined>) => { const q = new URLSearchParams(Object.entries(o).filter((e): e is [string, string] => !!e[1])).toString(); return q ? `?${q}` : ''; };
export const thisMonth = () => today().slice(0, 7);
export const monthsBack = (n: number): string[] => { const d = new Date(), out: string[] = []; for (let i = 0; i < n; i++) out.push(`${new Date(d.getFullYear(), d.getMonth() - i, 1).getFullYear()}-${String(new Date(d.getFullYear(), d.getMonth() - i, 1).getMonth() + 1).padStart(2, '0')}`); return out; };
export const endOfMonth = (m: string) => { const [y, n] = m.split('-').map(Number); return `${m}-${String(new Date(y, n, 0).getDate()).padStart(2, '0')}`; };

export const sourceOf = (name: string, at?: string | null, freshness?: string): Source => ({ name, at: at === undefined ? undefined : at, stale: freshness === 'STALE' });
export const toned = (text: string, tone: Tone): TextCell => ({ text, tone });
/** A name for a facility or any plain reference: "facility:<id>" becomes the register's name when it was asked for, otherwise a readable reference. */
export const shortRef = (ref: string | null | undefined): string => (ref ?? '').replace(/^(?:[a-z-]+:)?([0-9a-f]{8})-[0-9a-f-]{27}$/i, '$1');
