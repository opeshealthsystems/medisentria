import { readFileSync, readdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { CATALOGUE, offered } from './catalogue';
import { canonical, csvCell, sha256, toCsv, toFhir } from './data';
import { DEFINITIONS } from './definitions';
import { cell, kit, toneFor } from './definitions/kit';
import { readFont, textWidth, type Face, type FontSet, type Fonts } from './font';
import { layout, type Sheet } from './layout';
import { num, type Block, type Doc, type Paper } from './model';
import { parsePath } from './path';
import { toPdf } from './pdf';
import { WORDS } from './words';

const file = (f: string) => { const b = readFileSync(fileURLToPath(new URL(f, import.meta.url))); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength) as ArrayBuffer; };
const bytes: Record<Face, ArrayBuffer> = { r: file('./fonts/docinter-400.ttf'), b: file('./fonts/docinter-650.ttf'), s: file('./fonts/docnewsreader-600.ttf') };
const metrics = { r: readFont(bytes.r), b: readFont(bytes.b), s: readFont(bytes.s) } as Fonts;
const set: FontSet = { metrics, bytes };
const HEAD = { countryEn: 'Cameroon', countryFr: 'Cameroun', organisation: 'Invented Ministry', authority: '', contact: 'contact@example.test' };
const paper = (o: Partial<Paper> = {}): Paper => ({ letterhead: HEAD, demonstration: true, copy: false, landscape: false, registration: { documentId: 'x', number: 'DOC-7K3M-9QXA', checkCode: '7F3A-91C2', issuedAt: '2026-12-23T10:00:00Z' }, verifyUrl: 'https://example.test/verify-document', ...o });
const make = (blocks: Block[], o: Partial<Doc> = {}): Doc => ({ kind: 'MALARIA_REPORT', capability: 'programmes.malaria.report.read', lang: 'en', title: 'Malaria report', classification: 'INTERNAL', sources: [{ name: 'Register', at: '2026-12-22T09:00:00Z', stale: true }], preparedBy: 'Grace Ekani', preparedAt: '2026-12-23T10:00:00Z', period: { label: 'December 2026', start: '2026-12-01', end: '2026-12-31' }, place: 'Littoral', aggregate: true, blocks, ...o });
const words = (sheets: Sheet[]) => sheets.map((s) => [...s.back, ...s.ops].flatMap((o) => (o.k === 't' ? [o.s] : [])).join(' '));
const TEXTS = (s: Sheet) => s.ops.filter((o) => o.k === 't');

const rows = (n: number) => Array.from({ length: n }, (_, i) => [`Facility ${i + 1} with a rather long name in the district of the same name`, num(i), i % 7 === 0 ? num(null, 'WITHHELD') : num(i * 3), i % 5 === 0 ? { text: 'Overdue', tone: 'critical' as const } : { text: 'In order', tone: 'good' as const }]);
const big = make([{ type: 'table', title: 'Facilities', columns: [{ label: 'Facility', grow: 1 }, { label: 'Cases', align: 'right' }, { label: 'Deaths', align: 'right' }, { label: 'State' }], rows: rows(260), total: 81204 }, { type: 'text', title: 'Last words', text: 'word '.repeat(300) }]);

describe('layout', () => {
  it('keeps every word inside the page and never cuts a row in two', () => {
    for (const landscape of [false, true]) for (const lang of ['en', 'fr'] as const) {
      const sheets = layout({ ...big, lang }, paper({ landscape }), metrics);
      expect(sheets.length).toBeGreaterThan(5);
      const all = words(sheets).join(' ');
      for (let i = 1; i <= 260; i++) expect(all).toContain(`Facility ${i} `);
      for (const s of sheets) {
        for (const o of TEXTS(s)) { if (o.k !== 't') continue; expect(o.x).toBeGreaterThanOrEqual(41.9); expect(o.x + (o.rot ? 0 : textWidth(o.s, o.z, metrics[o.f]))).toBeLessThanOrEqual(s.w - 41.4); expect(o.y).toBeLessThan(s.h - 15); }
        // The content stops above the foot: nothing but the foot itself is drawn there.
        const foot = s.ops.filter((o) => o.k === 't' && o.y > s.h - 45); expect(foot.length).toBeLessThanOrEqual(4);
      }
    }
  });
  it('repeats the heading of a table on every page and numbers the pages', () => {
    const w = words(layout(big, paper(), metrics)), withTable = w.filter((x) => /Facility \d+ /.test(x));
    for (const x of withTable) expect(x).toContain('Deaths');
    w.forEach((x, i) => { expect(x).toContain(`Page ${i + 1} of ${w.length}`); expect(x).toContain('DOC-7K3M-9QXA'); expect(x).toContain('DEMONSTRATION'); });
  });
  it('never leaves a heading alone at the foot of a page', () => {
    for (let n = 1; n < 60; n++) {
      const sheets = layout(make([{ type: 'table', columns: [{ label: 'A' }], rows: Array.from({ length: n }, () => ['x']) }, { type: 'table', title: 'ORPHAN', columns: [{ label: 'HEADCELL' }], rows: [['r1'], ['r2']] }]), paper(), metrics);
      const page = words(sheets).find((x) => x.includes('ORPHAN'))!; expect(page).toContain('HEADCELL'); expect(page).toContain('r1'); expect(page).toContain('r2');
    }
  });
  it('says how many rows are printed out of how many', () => {
    expect(words(layout(big, paper(), metrics))[0]).toContain('First 260 of 81,204.');
    expect(words(layout({ ...big, lang: 'fr' }, paper(), metrics))[0]).toMatch(/260 premières lignes sur 81.204\./);
  });
  it('breaks a word that is wider than its column instead of cutting it, and a row longer than a page goes on', () => {
    const long = 'facility:0123456789abcdef'.repeat(12), wide = make([{ type: 'table', columns: Array.from({ length: 12 }, (_, i) => ({ label: `Column number ${i}` })), rows: [Array.from({ length: 12 }, () => long)] }]);
    const got = layout(wide, paper(), metrics); expect(words(got).join('').replace(/\s/g, '').split('0123456789').length).toBeGreaterThan(1);
    for (const s of got) for (const o of TEXTS(s)) if (o.k === 't' && !o.rot) expect(o.x + textWidth(o.s, o.z, metrics[o.f])).toBeLessThanOrEqual(s.w - 41.4);
    const tall = make([{ type: 'table', columns: [{ label: 'Note' }], rows: [['endless '.repeat(3000) + 'LASTWORD']] }]);
    expect(words(layout(tall, paper(), metrics)).join(' ')).toContain('LASTWORD');
  });
  it('says every colour in a word and a shape', () => {
    const s = layout(make([{ type: 'figures', items: (['critical', 'waiting', 'good', 'info'] as const).map((tone) => ({ label: tone, value: num(3), tone })) }]), paper(), metrics)[0];
    for (const x of ['Critical', 'Waiting', 'In order', 'Information']) expect(words([s])[0]).toContain(x);
    expect(new Set(s.ops.flatMap((o) => (o.k === 'p' && o.d.length < 300 && o.y > 200 ? [o.d] : []))).size).toBeGreaterThanOrEqual(4);
  });
  it('marks people, copies and previews', () => {
    const w = words(layout({ ...big, classification: 'CONFIDENTIAL', personal: true }, paper({ copy: true, registration: null, demonstration: false }), metrics))[0];
    expect(w).toContain('CONFIDENTIAL · COPY'); expect(w).toContain('Preview, not registered'); expect(w).not.toContain('DEMONSTRATION');
  });
});

describe('withheld and missing figures', () => {
  const doc = make([
    { type: 'figures', title: 'Now', items: [{ label: 'Deaths', value: num(null, 'WITHHELD') }, { label: 'Tested', value: num(undefined) }, { label: 'Cases', value: num(12), tone: 'critical' }, { label: 'Coverage', value: num(82.5, 'MISSING', '%') }] },
    { type: 'months', title: 'By month', points: [{ label: 'Nov|2026', key: '2026-11', value: num(null, 'WITHHELD') }, { label: 'Dec|2026', key: '2026-12', value: num(0) }] },
    { type: 'table', title: 'By place', columns: [{ label: 'Place' }, { label: 'Cases', align: 'right' }], rows: [['Littoral', num(null, 'WITHHELD')], ['Centre', num(0)]] },
  ]);
  it('come from the server as a word, never as zero', () => {
    expect(cell({ value: null, status: 'SUPPRESSED' })).toEqual({ n: null, gap: 'WITHHELD' }); expect(cell({ value: null, status: 'LINKED' }).gap).toBe('WITHHELD'); expect(cell({ value: 3, suppressed: true }).n).toBeNull();
    expect(cell({ value: null, status: 'NO_DATA' })).toEqual({ n: null, gap: 'MISSING' }); expect(toneFor(num(null), 'act')).toBe('plain');
  });
  it('stay withheld on paper, in the PDF, in the CSV and in FHIR', async () => {
    const w = words(layout(doc, paper(), metrics)).join(' '); expect(w.split('Withheld').length).toBe(4); expect(w).toContain('No data');
    const csv = toCsv(doc, null); expect(csv).toContain('Now,,Deaths,,,withheld,'); expect(csv).toContain('Now,,Tested,,,missing,'); expect(csv).toContain('By month,2026-12,By month,0,,reported,'); expect(csv).toContain('By place,Littoral,Cases,,,withheld,');
    const f = JSON.stringify(toFhir(doc, null, HEAD, 'https://example.test')); expect(f.split('"masked"').length).toBe(4); expect(f).toContain('"unknown"'); expect(f).toContain('{"code":{"text":"Cases"},"count":0}'); expect(f).not.toContain('"count":null');
    const pdf = await toPdf(layout(doc, paper(), metrics), set, { title: 'T', author: 'A', lang: 'en', subject: '' }); expect(pdf.size).toBeGreaterThan(20000);
  });
  it('FHIR is a MeasureReport as R4 asks', () => {
    const r = toFhir(doc, paper().registration, HEAD, 'https://example.test') as Record<string, never> & { group: { population?: { code: { text: string }; count?: number; _count?: unknown }[]; measureScore?: { value?: number }; stratifier?: { stratum: { value: { text: string }; population?: unknown[] }[] }[] }[]; period: Record<string, string>; identifier: { value: string }[] };
    expect(r).toMatchObject({ resourceType: 'MeasureReport', status: 'complete', type: 'summary', period: { start: '2026-12-01', end: '2026-12-31' } }); expect(String(r.measure)).toMatch(/^https:/); expect(r.identifier[0].value).toBe('DOC-7K3M-9QXA');
    expect(r.group.some((g) => g.measureScore?.value === 82.5)).toBe(true);
    for (const g of r.group) for (const q of [...(g.population ?? []), ...(g.stratifier ?? []).flatMap((s) => s.stratum.flatMap((x) => (x.population ?? []) as { count?: number; _count?: unknown }[]))]) expect((q.count === undefined) !== (q._count === undefined)).toBe(true);
    const ALLOWED = new Set(['resourceType', 'language', 'extension', 'identifier', 'status', 'type', 'measure', 'subject', 'date', 'reporter', 'period', 'improvementNotation', 'group', 'evaluatedResource']); for (const k of Object.keys(r)) expect(ALLOWED.has(k), k).toBe(true);
    expect(() => toFhir({ ...doc, personal: true }, null, HEAD, 'https://example.test')).toThrow();
  });
  it('a cell that a spreadsheet would run stays text', () => { expect(csvCell('=HYPERLINK("x")')).toBe('"\'=HYPERLINK(""x"")"'); expect(csvCell('-12')).toBe('-12'); expect(csvCell('+237 600')).toBe("'+237 600"); });
});

describe('fingerprint', () => {
  it('depends on the content only', async () => {
    const a = canonical(big); expect(canonical({ ...big, preparedAt: '2027-01-01T00:00:00Z', preparedBy: 'Somebody else' })).toBe(a); expect(canonical({ ...big, place: 'Centre' })).not.toBe(a);
    expect(await sha256(a)).toMatch(/^[0-9a-f]{64}$/);
  });
});

describe('drawing', () => {
  it('reads all the paths it is given', () => { expect(parsePath('M1 2h3v4H0V0q1 1 2 0Z').map((s) => s[0]).join('')).toBe('MLLLLCZ'); expect(() => parsePath('M0 0A1 1 0 0 0 1 1')).toThrow(); });
  it('has every letter of French and a name from the north in its fonts', () => { for (const f of Object.values(metrics)) for (const ch of 'éèêëàâäçùûüîïôöœæÉÈÊÀÇÙŒ’«»–·°€0123456789') expect(f.has(ch.codePointAt(0)!), ch).toBe(true); });
  it('uses flat colours only', () => { for (const f of ['print.css', 'layout.ts', 'SheetView.tsx']) expect(readFileSync(fileURLToPath(new URL(`./${f}`, import.meta.url)), 'utf8')).not.toMatch(/gradient|box-shadow|text-shadow|blur\(|filter:/i); });
});

describe('catalogue', () => {
  const server = readFileSync(fileURLToPath(new URL('../../../../src/main/java/com/opeshealth/medisentria/printing/PrintedDocumentService.java', import.meta.url)), 'utf8');
  it('names the same permission as the server for every kind', () => {
    for (const e of CATALOGUE) { expect(DEFINITIONS[e.id], e.id).toBeDefined(); expect(DEFINITIONS[e.id]).toMatchObject({ kind: e.kind, capability: e.capability }); if (e.kind !== 'FORM') { const m = new RegExp(`k\\.put\\("${e.kind}", Set\\.of\\(([^)]*)\\)`).exec(server); expect(m?.[1], e.kind).toContain(`"${e.capability}"`); } }
    expect(Object.keys(DEFINITIONS).sort()).toEqual(CATALOGUE.map((e) => e.id).sort());
  });
  it('offers nothing without the permission, and the page itself only to who may read it', () => {
    expect(offered('programmesMalaria', 'reports', 'programmes.malaria', [])).toEqual([]);
    expect(offered('programmesMalaria', 'reports', 'programmes.malaria', ['programmes.malaria.report.read']).map((e) => e.id)).toEqual(['malaria-report', 'page']);
    expect(offered('teamAccess', 'workspace', 'team-access', ['team-access.read']).map((e) => e.kind)).toEqual(['LIST']); expect(offered('account', 'workspace', null, ['team-access.read'])).toEqual([]);
  });
  it('has every word in both languages', () => { for (const [k, [en, fr]] of Object.entries(WORDS)) { if (k === 'plain') continue; expect(en, k).not.toBe(''); expect(fr, k).not.toBe(''); const slots = (s: string) => (s.match(/\{\w+\}/g) ?? []).sort(); expect(slots(fr)).toEqual(slots(en)); } });
  it('shows no internal code in its words', () => { const dir = fileURLToPath(new URL('./definitions/', import.meta.url)); for (const f of readdirSync(dir)) expect(readFileSync(dir + f, 'utf8')).not.toMatch(/\b(CORE|MS|MF)-\d\d/); });
  it('makes the empty forms, in both languages, on whole pages', async () => {
    for (const id of Object.keys(DEFINITIONS).filter((x) => x.startsWith('form-'))) for (const lang of ['en', 'fr'] as const) {
      const c = { lang, profile: { countryNameEn: 'Cameroon', countryNameFr: 'Cameroun' }, person: 'x', can: () => true, search: new URLSearchParams(), areaKey: 'surveillanceCases', pageKind: 'workspace' } as unknown as Parameters<typeof kit>[0];
      const d = await DEFINITIONS[id].build(c, {}), s = layout(d, paper({ registration: null, landscape: !!d.landscape }), metrics); expect(s.length, id).toBeLessThanOrEqual(2); expect(d.form).toBe(true);
    }
  });
});
