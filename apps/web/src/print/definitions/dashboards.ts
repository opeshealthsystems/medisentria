import { conditionText } from '../../format';
import { cell, get, kit, monthsBack, endOfMonth, query, toneFor, type Block, type Ctx, type Definition, type Weight } from './kit';
import type { Num } from '../model';

interface C { value: number | null; status: string }
interface Measure { key: string; source: string; freshness: string; total?: C; trend: ({ month: string } & C)[] }
interface Explore { from: string; to: string; area: { name: string } | null; regions: { code: string; name: string }[]; rowLevel: string; measures: Measure[]; rows: { kind: string; name: string | null; cells: C[] }[]; smallCellThreshold: number }
interface Figures { figures: ({ key: string; source: string; freshness: string } & C)[]; feeds: { source: string; lastReceived: string | null; freshness: string }[]; smallCellThreshold: number }

export const OVERDUE = /OVERDUE|STOCKOUTS|EXCURSIONS_OPEN|REJECTED$|DEATHS$/, WAITS = /AWAITING|QUALITY_ISSUES_OPEN|EXPIRY_RISK|NOT_REPORTING|NEVER/;
const weight = (k: string): Weight => (/DEATHS$/.test(k) ? 'plain' : OVERDUE.test(k) ? 'act' : WAITS.test(k) ? 'wait' : 'plain');
const measureName = (t: (k: string) => string, k: string) => t(k === 'IMMUNISATION_ACTIVE_DOSES' ? 'dashx.IMMUNISATION_ACTIVE_DOSES' : `gri.${k}`);
const trends = (c: Ctx, measures: Measure[]): Block[] => {
  const k = kit(c);
  return measures.filter((m) => m.trend.some((q) => q.status === 'OK' && (q.value ?? 0) > 0)).map((m) => ({ type: 'months', title: measureName(k.t, m.key), points: m.trend.map((q) => ({ label: k.monthLabel(q.month), key: q.month, value: cell(q), ...(weight(m.key) === 'act' ? { tone: 'critical' as const } : {}) })) }));
};

export const national: Definition = {
  kind: 'NATIONAL_DASHBOARD', capability: 'dashboard.read',
  choices: async (c) => {
    const k = kit(c), months = monthsBack(36), x = await get<Explore>('/dashboard/explore'), opt = months.map((m) => ({ value: m, label: k.monthLong(m) }));
    return [{ id: 'from', label: k.w('from'), kind: 'select', value: c.search.get('from') ?? months[11], options: opt }, { id: 'to', label: k.w('to'), kind: 'select', value: c.search.get('to') ?? months[0], options: opt },
      { id: 'area', label: k.w('place'), kind: 'select', value: c.search.get('area') ?? '', options: [{ value: '', label: k.nation }, ...x.regions.map((r) => ({ value: r.code, label: r.name }))] }];
  },
  build: async (c, v) => {
    const k = kit(c), [from, to] = v.from > v.to ? [v.to, v.from] : [v.from, v.to];
    const [x, now] = await Promise.all([get<Explore>(`/dashboard/explore${query({ from, to, area: v.area })}`), get<Figures>('/dashboard/figures')]);
    const place = x.area?.name ?? k.nation;
    return k.doc({
      kind: 'NATIONAL_DASHBOARD', capability: 'dashboard.read', aggregate: true, title: x.area ? k.s('Health situation', 'Situation sanitaire') : k.s('National health situation', 'Situation sanitaire nationale'), subtitle: k.t('dashx.note', { n: x.smallCellThreshold }), place,
      period: { label: from === to ? k.monthLong(from) : `${k.monthLong(from)} – ${k.monthLong(to)}`, start: `${from}-01`, end: endOfMonth(to) },
      sources: now.feeds.map((f) => ({ name: k.t(`dashsrc.${f.source}`), at: f.lastReceived, stale: f.freshness === 'STALE' })),
      blocks: [
        { type: 'figures', title: k.s('In this period', 'Sur la période'), items: x.measures.map((m) => { const q = cell(m.total); return { label: measureName(k.t, m.key), value: q, tone: toneFor(q, weight(m.key)) }; }) },
        ...trends(c, x.measures),
        { type: 'table', title: k.t('dashx.places'), columns: [{ label: k.t('dashx.place') }, ...x.measures.map((m) => ({ label: measureName(k.t, m.key), align: 'right' as const }))], rows: x.rows.map((r) => [r.name ?? k.t('dashx.unplaced'), ...r.cells.map((q, i): Num => ({ ...cell(q), ...(weight(x.measures[i].key) === 'act' ? { tone: toneFor(cell(q), 'act') === 'critical' ? 'critical' as const : undefined } : {}) }))]) },
        ...(x.area ? [] : [{ type: 'figures' as const, title: k.s('Whole country, all dates', 'Ensemble du pays, toutes dates'), items: now.figures.map((f) => { const q = cell(f); return { label: measureName(k.t, f.key), value: q, tone: toneFor(q, weight(f.key)) }; }) }]),
      ],
    });
  },
};

interface AreaFigure { key: string; value: number | null; status: string; source: string }
interface AreaRow { name: string | null; district: string | null; region: string | null; facilities: number; figures: AreaFigure[] }
interface View { level: string; areaCode: string | null; areaName: string | null; areas: { code: string; name: string }[]; rows: AreaRow[]; total: AreaRow | null; feeds: { source: string; lastReceived: string | null; freshness: string }[]; smallCellThreshold: number; rowsCapped: boolean; facilityCount?: number }
const TENTHS = new Set(['IMM_FIRST_DOSE_COVERAGE', 'IMM_LAST_DOSE_COVERAGE', 'IMM_DROPOUT']);
const areaNum = (f: AreaFigure): Num => { const q = cell(f); return TENTHS.has(f.key) ? { ...q, n: q.n === null ? null : q.n / 10, unit: '%' } : q; };

const areaBoard = (level: 'REGION' | 'DISTRICT' | 'FACILITY'): Definition => {
  const low = level.toLowerCase(), url = `/dashboard/${low}`, kind = `${level}_DASHBOARD`, capability = `dashboard.${low}.read`;
  return {
    kind, capability,
    choices: async (c) => { if (level === 'FACILITY') return []; const x = await get<View>(url); return x.areas.length > 1 ? [{ id: 'area', label: kit(c).w('place'), kind: 'select', value: c.search.get('area') ?? x.areaCode ?? undefined, options: x.areas.map((a) => ({ value: a.code, label: a.name })) }] : []; },
    build: async (c, v) => {
      const k = kit(c), x = await get<View>(`${url}${query({ area: v.area })}`), code = x.areaCode;
      const tr = await get<{ measures?: Measure[]; from: string; to: string }>(`/dashboard/trends${query({ level, area: code ?? undefined })}`).catch(() => null);
      const whole = x.total ?? (x.rows.length === 1 ? x.rows[0] : null), seen = (f: AreaFigure) => f.status !== 'NOT_PERMITTED';
      const place = x.areaName ?? (x.rows.length === 1 ? x.rows[0].name ?? undefined : k.t('areaBreakdown.FACILITY'));
      // One small table for each source: ten columns that can be read, instead of twenty that cannot.
      const sources = [...new Set((x.rows[0] ?? x.total)?.figures.filter(seen).map((f) => f.source) ?? [])];
      const total = (r: AreaRow | null) => (r ? r.figures.filter(seen) : []);
      const act = (q: Num, key: string): Num => (weight(key) === 'act' && (q.n ?? 0) > 0 ? { ...q, tone: 'critical' } : weight(key) === 'wait' && (q.n ?? 0) > 0 ? { ...q, tone: 'waiting' } : q);
      return k.doc({
        kind, capability, aggregate: true, place, title: { REGION: k.s('Region health situation', 'Situation sanitaire de la région'), DISTRICT: k.s('District health situation', 'Situation sanitaire du district'), FACILITY: k.s('Facility health situation', 'Situation sanitaire de l’établissement') }[level],
        subtitle: level === 'FACILITY' ? undefined : k.s(`Counts below ${x.smallCellThreshold} are withheld.`, `Les nombres inférieurs à ${x.smallCellThreshold} ne sont pas publiés.`),
        period: { label: k.s('Current position; trends over twelve months', 'Position actuelle ; tendances sur douze mois') },
        sources: x.feeds.map((f) => ({ name: areaSource(k.t, f.source), at: f.lastReceived, stale: f.freshness === 'STALE' })),
        blocks: [
          ...(whole ? [{ type: 'figures' as const, title: k.t('dashHeadline'), items: total(whole).filter((f) => weight(f.key) !== 'plain' || TENTHS.has(f.key)).map((f) => { const q = areaNum(f); return { label: k.t(`areafig.${f.key}`), value: q, tone: toneFor(q, weight(f.key)) }; }) }] : []),
          ...trends(c, tr?.measures ?? []),
          ...(x.rows.length > 1 || !whole ? sources : sources.slice(0, 0)).map((s): Block => {
            const keys = (x.rows[0] ?? x.total)!.figures.filter((f) => f.source === s && seen(f)).map((f) => f.key);
            const line = (name: string, r: AreaRow) => [name, ...keys.map((q) => { const f = r.figures.find((y) => y.key === q); return f ? act(areaNum(f), q) : cell(null); })];
            return { type: 'table', title: areaSource(k.t, s), columns: [{ label: k.t('dashx.place'), grow: 1 }, ...keys.map((q) => ({ label: k.t(`areafig.${q}`), align: 'right' as const }))], rows: [...x.rows.map((r) => line(r.name ?? k.t('dashx.unplaced'), r)), ...(x.total ? [line(k.t('dashx.total'), x.total)] : [])], ...(x.rowsCapped ? { total: x.facilityCount ?? null, more: true } : {}) };
          }),
          ...(x.rows.length <= 1 && whole ? [{ type: 'table' as const, title: k.s('All figures', 'Tous les chiffres'), columns: [{ label: k.t('sumItem'), grow: 1 }, { label: k.w('source') }, { label: k.t('sumCount'), align: 'right' as const }], rows: total(whole).map((f) => [k.t(`areafig.${f.key}`), areaSource(k.t, f.source), act(areaNum(f), f.key)]) }] : []),
        ],
      });
    },
  };
};
const areaSource = (t: (k: string) => string, s: string) => { const a = t(`areasrc.${s}`); return a !== `areasrc.${s}` ? a : t(`dashsrc.${s}`); };
export const region = areaBoard('REGION'), district = areaBoard('DISTRICT'), facility = areaBoard('FACILITY');
export { conditionText };
