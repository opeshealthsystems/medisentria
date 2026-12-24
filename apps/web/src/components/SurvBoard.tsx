import type { ReactNode } from 'react';
import { api } from '../api';
import { loc } from '../format';
import { dayOf } from '../names';
import type { Key } from '../i18n';
import { HOME_CARDS } from '../pages/homeCards';
import { area, type AreaKey } from '../routes';
import { useSession } from '../session';
import { AreaStrip } from './AreaBoard';
import { useLoad } from './useLoad';
import './survBoard.css';

export interface Bar { label: string; /** null: no figure. The word is shown and no bar is drawn. */ value: number | null; /** Written in place of the number. */ text?: string; tone?: 'act' | 'wait' | 'ok' }
export interface Chart { title: string; bars: Bar[]; /** Full length of a bar (100 for percentages); otherwise the largest value. */ max?: number; note?: string }

/** A figure the report does not carry is missing, never zero. */
const number = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null);

/** One measure over a few categories, as flat bars. The number is always written, so length and colour only support it. */
export function BarChart({ chart: given, limit = 8 }: { chart: Chart; limit?: number }) {
  const { t, lang } = useSession();
  const chart = { ...given, bars: given.bars.map((b) => ({ ...b, value: number(b.value) })) };
  const top = chart.max ?? Math.max(0, ...chart.bars.map((b) => b.value ?? 0));
  const shown = chart.bars.slice(0, limit);
  return (
    <section className="card sb-chart" aria-label={chart.title}>
      <h2>{chart.title}</h2>
      {shown.length === 0 ? <p className="muted">{t('areas.NO_DATA')}</p> : (
        <ul className="sb-bars">{shown.map((b, i) => (
          <li key={`${b.label}${i}`}>
            <span className="sb-bar-label" title={b.label}>{b.label}</span>
            <strong className={b.value === null ? 'is-word' : undefined}>{b.text ?? (b.value === null ? t('areas.NO_DATA') : b.value.toLocaleString(loc(lang)))}</strong>
            <span className="sb-bar-track" aria-hidden="true">{b.value ? <i className={b.tone} style={{ width: `${Math.min(100, Math.max(1, (100 * b.value) / (top || 1)))}%` }} /> : null}</span>
          </li>))}</ul>)}
      {chart.note && <p className="muted">{chart.note}</p>}
    </section>
  );
}
/** Panels beside each other; one column on a phone. */
export function Side({ children }: { children: ReactNode }) { return <div className="sb-side">{children}</div>; }

/** A chart with nothing but withheld or missing figures says nothing: the words stand in the list of figures and in the report. */
export const drawable = (c: Chart) => c.bars.some((b) => number(b.value) !== null);

/** The figures and charts at the top of an area, read once from its own report, only with the area's report permission (the one the server checks). Without it the page starts with its list. */
export function ReportTop<T>({ areaKey, charts }: { areaKey: AreaKey; charts?: (report: T) => Chart[] }) {
  const { can } = useSession();
  const path = HOME_CARDS[areaKey]?.path;
  const ask = !!path && can(`${area(areaKey).namespace}.report.read`);
  const load = useLoad<T | null>(() => (ask ? api<T>('GET', path) : Promise.resolve(null)), [ask, path]);
  const report = load.data;
  if (!ask || load.error || !report || Array.isArray(report)) return null;
  const list = (charts?.(report) ?? []).filter(drawable);
  return (<>
    <AreaStrip areaKey={areaKey} loaded={report} />
    {list.length > 0 && <Side>{list.map((c) => <BarChart key={c.title} chart={c} />)}</Side>}
  </>);
}

/** A long technical reference: cut with an ellipsis, whole in its title. */
export function Clip({ children }: { children: string | null | undefined }) { return children ? <span className="sb-clip" title={children}>{children}</span> : <>—</>; }
/** A date in a list: the day on one line, the time under it, so a narrow column never breaks a date in the middle. */
export function When({ at }: { at: string | null | undefined }) {
  const { lang } = useSession();
  if (!at) return <>—</>;
  const time = /T/.test(at) ? new Date(at).toLocaleTimeString(loc(lang), { hour: '2-digit', minute: '2-digit' }) : null;
  return <span className="sb-two"><span>{dayOf(at, lang)}</span>{time && <small>{time}</small>}</span>;
}
/** A main value with a small second line. */
export function Two({ main, sub }: { main: ReactNode; sub: ReactNode }) { return <span className="sb-two"><span>{main}</span><small>{sub}</small></span>; }
/** What this record is waiting for, in words. "—" when nothing is. */
export function Step({ of }: { of: string | null | undefined }) { const { t } = useSession(); return of ? <span className="sb-step">{t(`sv.next.${of}` as Key)}</span> : <span className="muted">—</span>; }
/** One short explanation at the end of a page. */
export function Foot({ children }: { children: ReactNode }) { return <p className="muted sb-foot" role="note">{children}</p>; }
