import { useMemo, useState } from 'react';
import type { KeyboardEvent, PointerEvent } from 'react';
import { ChevronRight } from 'lucide-react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Notice, Section, Table } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { isoMonth, oneOf, registerCode, useUrlFilters, writeFilters } from '../hooks/useUrlFilters';
import { useSession } from '../session';

interface Cell { value: number | null; status: string }
interface Point extends Cell { month: string }
interface Measure { key: string; source: string; freshness: string; total: Cell; trend: Point[] }
interface AreaRef { code: string; name: string; level: string }
interface Row { kind: 'AREA' | 'FACILITY' | 'UNPLACED'; code: string | null; name: string | null; cells: Cell[] }
interface Explore { from: string; to: string; programme: string | null; area: AreaRef | null; path: AreaRef[]; regions: AreaRef[]; rowLevel: string; measures: Measure[]; rows: Row[]; smallCellThreshold: number }

type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const PROGRAMMES = ['SURVEILLANCE', 'MALARIA', 'IMMUNISATION'] as const;
const SPEC = { from: isoMonth, to: isoMonth, programme: oneOf(PROGRAMMES), area: registerCode };
const MAX_MONTHS = 36, DEFAULT_MONTHS = 12;

/** The last n months ending with the current month in the country's time zone, newest first, as YYYY-MM. */
export function lastMonths(n: number, timeZone: string, now = new Date()): string[] {
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone, year: 'numeric', month: '2-digit' }).formatToParts(now);
  const part = (type: string) => Number(parts.find((p) => p.type === type)?.value);
  return Array.from({ length: n }, (_, i) => new Date(Date.UTC(part('year'), part('month') - 1 - i, 1)).toISOString().slice(0, 7));
}
/** A usable period from the address bar: only offered months, and never one that ends before it starts. */
export function period(from: string, to: string, months: string[]): { from: string; to: string } {
  const end = months.includes(to) ? to : months[0];
  const start = months.includes(from) ? from : months[Math.min(months.indexOf(end) + DEFAULT_MONTHS - 1, months.length - 1)];
  return start > end ? { from: end, to: end } : { from: start, to: end };
}
export const monthName = (m: string, lang: string, style: 'short' | 'long' = 'short') => new Date(`${m}-01T00:00:00Z`).toLocaleDateString(lang, { month: style, year: 'numeric', timeZone: 'UTC' });

/** One measure by month: a single series, so no legend. The line above always reads one month out; arrow keys and pointer choose it. */
function Trend({ m, name }: { m: Measure; name: string }) {
  const { t, lang } = useSession();
  const trend = m.trend ?? [];
  const [picked, setPicked] = useState<number | null>(null);
  const at = Math.min(picked ?? trend.length - 1, trend.length - 1);
  const max = Math.max(0, ...trend.map((p) => p.value ?? 0));
  const cell = trend[at];
  if (!cell) return null;
  const onKeyDown = (e: KeyboardEvent) => {
    const next = { ArrowLeft: at - 1, ArrowRight: at + 1, Home: 0, End: trend.length - 1 }[e.key];
    if (next === undefined) return;
    e.preventDefault(); setPicked(Math.min(Math.max(next, 0), trend.length - 1));
  };
  const onPointer = (e: PointerEvent<HTMLDivElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    setPicked(Math.min(trend.length - 1, Math.max(0, Math.floor(((e.clientX - box.left) / box.width) * trend.length))));
  };
  return (
    <figure className="trend">
      <figcaption>{name}</figcaption>
      <p className="trend-read" aria-live="polite">{cell.status === 'OK' ? <strong>{(cell.value ?? 0).toLocaleString(lang)}</strong> : <span>{t(`dashs.${cell.status}` as Key)}</span>} <span className="muted">{monthName(cell.month, lang)}</span></p>
      <div className="trend-plot" role="group" tabIndex={0} aria-label={t('dashx.trendLabel', { name })} onKeyDown={onKeyDown} onPointerMove={onPointer} onPointerDown={onPointer} onPointerLeave={() => setPicked(null)}>
        <span className="trend-max" aria-hidden="true">{max > 0 ? max.toLocaleString(lang) : ''}</span>
        <div className="trend-bars" aria-hidden="true">
          {trend.map((p, i) => (
            <span key={p.month} className={`trend-slot${i === at && picked !== null ? ' on' : ''}`}>
              {p.status === 'OK' ? (p.value ? <i className="trend-bar" style={{ height: `${Math.max(2, (100 * p.value) / max)}%` }} /> : null) : <i className="trend-gap" />}
            </span>
          ))}
        </div>
      </div>
      <div className="trend-axis muted" aria-hidden="true"><span>{monthName(trend[0].month, lang)}</span>{trend.length > 1 && <span>{monthName(trend[trend.length - 1].month, lang)}</span>}</div>
    </figure>
  );
}

/** National figures by period, programme and place, with a monthly trend and drill-down from country to facility. The choices live in the address bar. */
export function DashboardExplore() {
  const { t, lang, profile } = useSession();
  const [f, set] = useUrlFilters(SPEC);
  const months = useMemo(() => lastMonths(MAX_MONTHS, profile.timezone), [profile.timezone]);
  const { from, to } = period(f.from, f.to, months);
  const query = writeFilters(SPEC, { from, to, programme: f.programme, area: f.area }).toString();
  const load = useLoad(() => api<Explore>('GET', `/dashboard/explore?${query}`), [query]);
  const cellText = (c: Cell | undefined) => (!c ? '' : c.status === 'OK' ? (c.value ?? 0).toLocaleString(lang) : <span className="muted">{t(`dashs.${c.status}` as Key)}</span>); // never a zero for something missing or withheld
  const label = (key: string) => t((key === 'IMMUNISATION_ACTIVE_DOSES' ? 'dashx.IMMUNISATION_ACTIVE_DOSES' : `gri.${key}`) as Key);
  const toArea = (code: string) => ({ search: `?${writeFilters(SPEC, { ...f, area: code }).toString()}` });
  const data = load.data;
  const filtered = Object.values(f).some(Boolean);
  return (
    <Section title={t('dashx.title')}>
      <div className="filter-bar">
        <Field label={t('dashx.from')}>{(id) => <select id={id} value={from} onChange={(e) => set({ from: e.target.value, to: e.target.value > to ? e.target.value : to })}>{months.map((m) => <option key={m} value={m}>{monthName(m, lang, 'long')}</option>)}</select>}</Field>
        <Field label={t('dashx.to')}>{(id) => <select id={id} value={to} onChange={(e) => set({ to: e.target.value, from: e.target.value < from ? e.target.value : from })}>{months.map((m) => <option key={m} value={m}>{monthName(m, lang, 'long')}</option>)}</select>}</Field>
        <Field label={t('dashx.programme')}>{(id) => <select id={id} value={f.programme} onChange={(e) => set({ programme: e.target.value })}><option value="">{t('dashx.allProgrammes')}</option>{PROGRAMMES.map((p) => <option key={p} value={p}>{t(`dashsrc.${p}` as Key)}</option>)}</select>}</Field>
        <Field label={t('dashx.region')}>{(id) => <select id={id} value={data?.path?.[0]?.code ?? ''} disabled={!data?.regions?.length} onChange={(e) => set({ area: e.target.value })}><option value="">{t('dashx.nation')}</option>{(data?.regions ?? []).map((r) => <option key={r.code} value={r.code}>{r.name}</option>)}</select>}</Field>
      </div>
      {filtered && <p><button type="button" className="btn small" onClick={() => set({ from: '', to: '', programme: '', area: '' })}>{t('dashx.reset')}</button></p>}
      <Async load={load}>{(x) => {
        const measures = x.measures ?? [];
        const rows = x.rows ?? [];
        const path = x.path ?? [];
        const months12 = measures[0]?.trend ?? [];
        return (<>
          {path.length > 0 && (
            <nav aria-label={t('dashx.path')} className="place-path"><ol>
              <li><Link to={toArea('')}>{t('dashx.nation')}</Link></li>
              {path.map((a, i) => <li key={a.code}>{i === path.length - 1 ? <span aria-current="location">{a.name}</span> : <Link to={toArea(a.code)}>{a.name}</Link>}</li>)}
            </ol></nav>
          )}
          <Notice kind="info" role="note">{x.smallCellThreshold > 1 ? t('dashx.note', { n: String(x.smallCellThreshold) }) : t('dashx.noteExact')}</Notice>
          <h3>{t('dashx.trends')}</h3>
          <div className="trend-grid">{measures.map((m) => <Trend key={m.key} m={m} name={label(m.key)} />)}</div>
          <p className="muted trend-key"><i className="trend-gap" aria-hidden="true" />{t('dashx.withheldMark')}</p>
          <details className="trend-numbers"><summary>{t('dashx.numbers')}</summary>
            <Table caption={t('dashx.trends')} head={[t('dashx.month'), ...measures.map((m) => label(m.key))]} numeric={measures.map((_, i) => i + 1)}
              rows={months12.map((p, i) => [monthName(p.month, lang), ...measures.map((m) => cellText(m.trend[i]))])} />
          </details>
          <h3>{t('dashx.places')}</h3>
          <div className="place-table"><Table caption={t('dashx.places')} head={[t('dashx.place'), ...measures.map((m) => label(m.key))]} numeric={measures.map((_, i) => i + 1)}
            rows={[
              [<strong key="t">{x.area?.name ?? t('dashx.nation')} · {t('dashx.total')}</strong>, ...measures.map((m) => cellText(m.total))],
              ...rows.map((r) => [
                r.kind === 'AREA' && r.code ? <Link key={r.code} to={toArea(r.code)} aria-label={t('dashx.openPlace', { name: r.name ?? r.code })}>{r.name}<ChevronRight size={16} aria-hidden="true" focusable="false" /></Link> : (r.name ?? t('dashx.unplaced')),
                ...(r.cells ?? []).map(cellText)])]} /></div>
          {!x.rows?.some((r) => r.kind !== 'UNPLACED') && <p className="muted">{x.rowLevel === 'FACILITY' ? t('dashx.noFacilities') : t('dashx.noPlaces')}</p>}
          <p className="muted">{t('dashx.monthNote')}</p>
        </>);
      }}</Async>
    </Section>
  );
}
