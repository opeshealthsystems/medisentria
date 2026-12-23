import type { Block, Doc, Gap, Letterhead, Num, Registration } from './model';
import { isNum } from './model';
import { cellText, rowsShown } from './layout';

/** The content in one fixed order, whatever the browser: what the fingerprint in the register is made of. Time of printing and paper are not part of it. */
export function canonical(doc: Doc): string {
  const sort = (v: unknown): unknown => (Array.isArray(v) ? v.map(sort) : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).filter(([, x]) => x !== undefined).sort(([a], [b]) => (a < b ? -1 : 1)).map(([k, x]) => [k, sort(x)])) : v);
  const { preparedAt: _at, preparedBy: _by, noData: _n, landscape: _l, ...content } = doc;
  void _at; void _by; void _n; void _l;
  return JSON.stringify(sort(content));
}
export async function sha256(s: string): Promise<string> {
  const d = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(s));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

// ------------------------------------------------------------------ CSV
/** A cell that a spreadsheet would run as a formula is made plain text, as the server's own exports do. */
export const csvCell = (raw: string): string => { const s = /^[=+\-@\t\r]/.test(raw) && !/^-?\d+([.,]\d+)?$/.test(raw) ? `'${raw}` : raw; return /[",\r\n]/.test(s) ? `"${s.replaceAll('"', '""')}"` : s; };
const line = (cells: string[]) => cells.map(csvCell).join(',') + '\r\n';
const GAP: Record<Gap, string> = { WITHHELD: 'withheld', MISSING: 'missing' };
const raw = (v: Num) => (v.n === null ? '' : String(v.n));
const state = (v: Num) => (v.n === null ? GAP[v.gap ?? 'MISSING'] : 'reported');

/**
 * The figures of the document. A list keeps its columns. Everything else is one figure a line: section, item, measure, value, unit, state. A figure that is not there has an empty value and says why in "state"; it is never zero.
 */
export function toCsv(doc: Doc, reg: Registration | null): string {
  const tables = doc.blocks.filter((b): b is Extract<Block, { type: 'table' }> => b.type === 'table' && !b.blank), others = doc.blocks.some((b) => b.type === 'figures' || b.type === 'months' || b.type === 'bars');
  if (tables.length === 1 && !others && !tables[0].rows.some((r) => r.some(isNum))) return line(tables[0].columns.map((c) => c.label)) + tables[0].rows.map((r) => line(r.map((c) => cellText(c, doc.lang)))).join('');
  let out = line(['document', 'period', 'place', 'section', 'item', 'measure', 'value', 'unit', 'state', 'tone']);
  const lead = [reg?.number ?? '', doc.period?.start && doc.period.end ? `${doc.period.start}/${doc.period.end}` : doc.period?.label ?? '', doc.place ?? ''];
  const put = (section: string, item: string, measure: string, v: Num, tone?: string) => { out += line([...lead, section, item, measure, raw(v), v.unit ?? '', state(v), tone && tone !== 'plain' ? tone : '']); };
  for (const b of doc.blocks) {
    if (b.type === 'figures') for (const f of b.items) put(b.title ?? '', '', f.label, f.value, f.value.n === null ? '' : f.tone);
    else if (b.type === 'months' || b.type === 'bars') for (const q of b.type === 'months' ? b.points : b.items) put(b.title, q.key ?? q.label.replace('|', ' '), b.title, q.value, q.value.n === null ? '' : q.tone);
    else if (b.type === 'table' && !b.blank) for (const r of b.rows) r.forEach((c, i) => {
      if (i === 0) return; const item = cellText(r[0], doc.lang), t = typeof c === 'object' && !isNum(c) ? c.tone : undefined;
      if (isNum(c)) put(b.title ?? '', item, b.columns[i].label, c, c.tone); else out += line([...lead, b.title ?? '', item, b.columns[i].label, cellText(c, doc.lang), '', 'text', t && t !== 'plain' ? t : '']);
    });
  }
  return out;
}

// ------------------------------------------------------------------ FHIR R4
type Json = Record<string, unknown>;
const ABSENT = 'http://hl7.org/fhir/StructureDefinition/data-absent-reason';
const absent = (v: Num): Json => ({ extension: [{ url: ABSENT, valueCode: v.gap === 'WITHHELD' ? 'masked' : 'unknown' }] });
const whole = (v: Num) => v.n === null ? !v.unit : Number.isInteger(v.n) && v.n >= 0 && !v.unit;
const population = (label: string, v: Num): Json => ({ code: { text: label }, ...(v.n === null ? { _count: absent(v) } : { count: v.n }) });
const quantity = (v: Num): Json => (v.n === null ? absent(v) : { value: v.n, ...(v.unit === '%' ? { unit: '%', system: 'http://unitsofmeasure.org', code: '%' } : v.unit ? { unit: v.unit } : {}) });

/**
 * A FHIR R4 MeasureReport (type "summary") of the figures the person can see. A count is a population; a percentage or a measured value is a score; places and months are strata. A withheld figure keeps its place and says "masked".
 * Only the first rows of a shortened table are in it, as on the paper, and a note says so. Offered for exchange: no receiving system has accepted it yet.
 */
export function toFhir(doc: Doc, reg: Registration | null, head: Letterhead, origin: string): Json {
  if (!doc.aggregate || doc.personal) throw new Error('figures only');
  const group: Json[] = [], notes: string[] = [];
  const strata = (title: string, items: { label: string; cells: { measure: string; v: Num }[] }[]) => {
    const counts = items.flatMap((i) => i.cells).every((c) => whole(c.v));
    if (counts && items.length) group.push({ code: { text: title }, stratifier: [{ code: [{ text: title }], stratum: items.map((i) => ({ value: { text: i.label }, population: i.cells.map((c) => population(c.measure, c.v)) })) }] });
    else if (items.length) for (const m of [...new Set(items.flatMap((i) => i.cells.map((c) => c.measure)))]) group.push({ code: { text: `${title}: ${m}` }, stratifier: [{ code: [{ text: title }], stratum: items.flatMap((i) => i.cells.filter((c) => c.measure === m).map((c) => (whole(c.v) ? { value: { text: i.label }, population: [population(m, c.v)] } : { value: { text: i.label }, measureScore: quantity(c.v) }))) }] });
  };
  for (const b of doc.blocks) {
    if (b.type === 'figures') {
      const counts = b.items.filter((f) => whole(f.value)), scores = b.items.filter((f) => !whole(f.value));
      if (counts.length) group.push({ code: { text: b.title ?? doc.title }, population: counts.map((f) => population(f.label, f.value)) });
      for (const f of scores) group.push({ code: { text: f.label }, measureScore: quantity(f.value) });
    } else if (b.type === 'months' || b.type === 'bars') strata(b.title, (b.type === 'months' ? b.points : b.items).map((q) => ({ label: q.key ?? q.label, cells: [{ measure: b.title, v: q.value }] })));
    else if (b.type === 'table' && !b.blank) {
      const cols = b.columns.map((_, i) => i).filter((i) => i > 0 && b.rows.length > 0 && b.rows.every((r) => isNum(r[i])));
      if (cols.length) strata(b.title ?? doc.title, b.rows.map((r) => ({ label: cellText(r[0], doc.lang), cells: cols.map((i) => ({ measure: b.columns[i].label, v: r[i] as Num })) })));
      const cut = rowsShown(b.rows.length, b.total, b.more, doc.lang); if (cut) notes.push(`${b.title ?? doc.title}: ${cut}`);
    }
  }
  const day = doc.preparedAt.slice(0, 10), code = doc.kind.toLowerCase().replaceAll('_', '-');
  return {
    resourceType: 'MeasureReport', language: doc.lang, ...(notes.length ? { extension: notes.map((s) => ({ url: `${origin}/fhir/StructureDefinition/shortened-table`, valueString: s })) } : {}),
    ...(reg ? { identifier: [{ system: `${origin}/verify-document`, value: reg.number }] } : {}),
    status: 'complete', type: 'summary', measure: `${origin}/fhir/Measure/${code}`, date: doc.preparedAt, reporter: { display: head.organisation || head.authority || head.countryEn }, ...(doc.place ? { subject: { display: doc.place } } : {}),
    period: { start: doc.period?.start ?? day, end: doc.period?.end ?? day }, group,
  };
}
