import { useMemo, type ReactNode } from 'react';
import { api } from '../api';
import { loc } from '../format';
import type { Key } from '../i18n';
import { HOME_CARDS } from '../pages/homeCards';
import { readable } from '../pages/opsText';
import { area, type AreaKey } from '../routes';
import { useSession } from '../session';
import { AreaStrip } from './AreaBoard';
import { useLoad } from './useLoad';
import './opsBoard.css';

export interface BarRow { label: string; value: number | null; /** Written in place of the number (withheld, unknown, a unit). */ text?: string; tone?: 'act' | 'wait' | 'ok' }
export interface BoardChart { title: string; rows: BarRow[]; note?: string; empty?: string }
const TOP = 7;

/** One flat bar per row, longest first in the caller's order; the number is always written, so colour and length only support it. */
export function Bars({ rows }: { rows: BarRow[] }) {
  const { lang } = useSession();
  const max = Math.max(0, ...rows.map((r) => r.value ?? 0));
  return (
    <ul className="ops-bars">
      {rows.map((r, i) => (
        <li key={`${r.label}${i}`}>
          <span className="ops-bar-l" title={r.label}>{r.label}</span>
          <strong className="ops-bar-n">{r.text ?? (r.value === null ? '—' : r.value.toLocaleString(loc(lang)))}</strong>
          <span className="ops-bar-t" aria-hidden="true">{r.value ? <i className={r.tone} style={{ width: `${Math.max(2, (100 * r.value) / max)}%` }} /> : null}</span>
        </li>))}
    </ul>
  );
}

export function ChartCard({ chart }: { chart: BoardChart }) {
  const { t } = useSession();
  const shown = chart.rows.slice(0, TOP);
  return (
    <section className="card ops-chart" aria-label={chart.title}>
      <h2>{chart.title}</h2>
      {shown.length === 0 ? <p className="muted">{chart.empty ?? t('opsChartEmpty')}</p> : <Bars rows={shown} />}
      {chart.rows.length > TOP && <p className="muted">{t('opsChartMore', { n: chart.rows.length - TOP })}</p>}
      {chart.note && <p className="muted">{chart.note}</p>}
    </section>
  );
}
/** Charts side by side; one column on a phone. */
export function ChartRow({ children }: { children: ReactNode }) { return <div className="ops-charts">{children}</div>; }

/**
 * The figures and charts at the top of an area, read once from the area's own report. Asked for only with the area's report permission (the one the server checks); without it, or when the
 * report cannot be read, the page starts with its list.
 */
export function ReportBoard<T>({ areaKey, charts, children }: { areaKey: AreaKey; charts?: (report: T) => BoardChart[]; children?: (report: T) => ReactNode }) {
  const { can } = useSession();
  const path = HOME_CARDS[areaKey]?.path;
  const ask = !!path && can(`${area(areaKey).namespace}.report.read`);
  const load = useLoad<T | null>(() => (ask ? api<T>('GET', path) : Promise.resolve(null)), [ask, path]);
  const report = load.data;
  if (!ask || load.error || !report || Array.isArray(report)) return null;
  const list = charts?.(report) ?? [];
  return (<>
    <AreaStrip areaKey={areaKey} loaded={report} />
    {(list.length > 0 || children) && <ChartRow>{list.map((c) => <ChartCard key={c.title} chart={c} />)}{children?.(report)}</ChartRow>}
  </>);
}

/** Bars from a report's own counts by state or reason, largest first. */
export const barsOf = (counts: Record<string, number> | null | undefined, name: (k: string) => string, tone?: (k: string) => BarRow['tone']): BarRow[] =>
  Object.entries(counts ?? {}).map(([k, v]) => ({ label: name(k), value: Number(v), tone: tone?.(k) })).sort((a, b) => (b.value ?? 0) - (a.value ?? 0));

/** One short line of explanation at the end of a page. */
export function PageNote({ children }: { children: ReactNode }) { return <p className="muted ops-note" role="note">{children}</p>; }

/** A long technical reference on one line: cut with an ellipsis, whole in its title. */
export function Mono({ children }: { children: string }) { return <span className="ops-mono mono" title={children}>{children}</span>; }

const FACILITY = /^(?:facility:)?([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$/;
export type PlaceName = (ref: string | null | undefined) => string;
/** Names of the facilities this person may read here, in place of their references. Without a name the page says "Facility" and the end of the reference. */
export function usePlaceNames(capability: string): PlaceName {
  const { t, can } = useSession();
  const ask = can(capability);
  const names = useLoad(() => (ask ? api<{ facilityRef: string; name: string }[]>('GET', `/access/facility-names?capability=${encodeURIComponent(capability)}`) : Promise.resolve([])), [ask, capability]);
  return useMemo(() => {
    const known = new Map((Array.isArray(names.data) ? names.data : []).map((x) => [x.facilityRef, x.name]));
    return (ref) => {
      const m = ref ? FACILITY.exec(ref) : null;
      return m ? known.get(m[1]) ?? `${t('dashPlace' as Key)} …${m[1].slice(-4)}` : readable(ref);
    };
  }, [names.data, t]);
}

/** Names of the administrative areas in force today, for people who may read them; otherwise the area's code. */
export function useAreaNames(): (code: string) => string {
  const { can } = useSession();
  const ask = can('administrative-areas.read');
  const units = useLoad(() => (ask ? api<{ code: string; name: string }[]>('GET', `/geography/units?asOf=${new Date().toISOString().slice(0, 10)}`) : Promise.resolve([])), [ask]);
  return useMemo(() => {
    const known = new Map((Array.isArray(units.data) ? units.data : []).map((u) => [u.code, u.name]));
    return (code) => known.get(code) ?? readable(code);
  }, [units.data]);
}
