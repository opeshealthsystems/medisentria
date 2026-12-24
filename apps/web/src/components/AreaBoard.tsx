import { useState, type ReactNode } from 'react';
import { ChartColumn, ChevronDown, CircleAlert, CircleCheck, Clock, Plus } from 'lucide-react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { loc } from '../format';
import type { Key } from '../i18n';
import { HOME_CARDS, missingWord, readFigure } from '../pages/homeCards';
import { area, type AreaKey } from '../routes';
import { useSession } from '../session';
import { KpiCard } from './ui';
import { useLoad } from './useLoad';
import '../pages/dashboards.css';

const ICON = { danger: CircleAlert, warning: Clock, info: ChartColumn, success: CircleCheck, neutral: ChartColumn } as const;
const TONE = { act: 'danger', wait: 'warning', plain: 'info' } as const;

/** The area's own report, asked for only with its report permission; null data without it. One load serves the figures and the charts of a page. */
export function useAreaReport<T = unknown>(areaKey: AreaKey) {
  const { can } = useSession();
  const source = HOME_CARDS[areaKey];
  const ns = area(areaKey).namespace;
  const ask = !!source && !!ns && can(`${ns}.report.read`);
  return useLoad<T | null>(() => (ask ? api<T>('GET', source.path) : Promise.resolve(null)), [ask, source?.path]);
}

/** The area's own figures at the top of its page: the same ones as on the start page. Shows nothing without the report permission or when the report cannot be read. report: the page's own load, when it draws charts from the same report. */
export function AreaStrip({ areaKey, report, loaded }: { areaKey: AreaKey; report?: { data: unknown; error: string | null }; /** The report itself, when the page has already read it. */ loaded?: unknown }) {
  if (loaded !== undefined && loaded !== null) return <Strip areaKey={areaKey} report={{ data: loaded, error: null }} />;
  return report ? <Strip areaKey={areaKey} report={report} /> : <LoadedStrip areaKey={areaKey} />;
}
function LoadedStrip({ areaKey }: { areaKey: AreaKey }) { return <Strip areaKey={areaKey} report={useAreaReport(areaKey)} />; }
function Strip({ areaKey, report }: { areaKey: AreaKey; report: { data: unknown; error: string | null } }) {
  const { t, lang } = useSession();
  const source = HOME_CARDS[areaKey];
  if (!source || report.error || !report.data) return null;
  return (
    <ul className="dash-headline area-strip" aria-label={t('dashHeadline')}>
      {source.figures.map((x) => {
        const n = readFigure(report.data, x.at);
        const weight = x.weight ?? 'plain';
        const tone = n === null ? 'neutral' : weight === 'plain' ? 'info' : n > 0 ? TONE[weight] : 'success';
        const Ic = ICON[tone];
        return <li key={x.at}><KpiCard label={t(x.label as Key)} value={n === null ? '' : `${n.toLocaleString(loc(lang))}${x.percent ? ' %' : ''}`} unavailable={n === null ? t(missingWord(report.data, x.at)) : undefined} tone={tone} icon={<Ic size={20} aria-hidden="true" focusable="false" />} /></li>;
      })}
    </ul>
  );
}

export interface Bar { key: string; label: string; /** null: no number to show; word says why. */ value: number | null; word?: string; /** The number as written, when it needs a unit. */ text?: string; tone?: 'act' | 'wait' | 'good'; to?: string }
/** One set of numbers as flat horizontal bars. The number is always written; a missing one is a word and has no bar. max: the end of the scale when it is known (100 for percentages). */
export function BarList({ title, bars, max, note }: { title: string; bars: Bar[]; max?: number; note?: string }) {
  const { lang } = useSession();
  const top = max ?? Math.max(0, ...bars.map((b) => b.value ?? 0));
  if (bars.length === 0) return null;
  return (
    <figure className="bars">
      <figcaption>{title}</figcaption>
      <ul>{bars.map((b) => (
        <li key={b.key}>
          <span className="bars-label">{b.to ? <Link to={b.to}>{b.label}</Link> : b.label}</span>
          <span className={b.value === null ? 'bars-word' : 'bars-n'}>{b.value === null ? (b.word ?? '—') : (b.text ?? b.value.toLocaleString(loc(lang)))}</span>
          <span className="dash-bar-t" aria-hidden="true">{b.value !== null && <i className={b.tone} style={{ width: `${top > 0 ? Math.min(100, (100 * b.value) / top) : 0}%` }} />}</span>
        </li>
      ))}</ul>
      {note && <p className="muted">{note}</p>}
    </figure>
  );
}

/** Charts side by side; as many columns as fit. */
export function Charts({ children }: { children: ReactNode }) { return <div className="viz-grid">{children}</div>; }

/** The facts of a record across the width of the page: a small label above its value. wide: text that needs a whole line. Entries without a value are left out by the caller, never shown empty. */
export function Facts({ items }: { items: ({ label: string; value: ReactNode; wide?: boolean } | false | null | undefined | '')[] }) {
  return <dl className="fact-grid">{items.map((x) => x && <div key={x.label} className={x.wide ? 'is-wide' : undefined}><dt>{x.label}</dt><dd>{x.value}</dd></div>)}</dl>;
}

/** The first rows of a list the page already holds, and a button for more, so a long report does not put thousands of rows on the screen at once. */
export function MoreRows<T>({ rows, step = 25, children }: { rows: T[]; step?: number; children: (shown: T[]) => ReactNode }) {
  const { t } = useSession();
  const [n, setN] = useState(step);
  return (<>
    {children(rows.slice(0, n))}
    {rows.length > step && <div className="pager"><p className="muted" role="status">{t('vizShown', { n: String(Math.min(n, rows.length)), all: String(rows.length) })}</p>{n < rows.length && <button type="button" className="btn" onClick={() => setN(n + step * 4)}>{t('cmdMore')}</button>}</div>}
  </>);
}

/** A form that is not part of reading the page stays folded behind one button, so figures and lists come first. The form keeps what was typed while it is folded. */
export function Entry({ title, children, open = false }: { title: string; children: ReactNode; open?: boolean }) {
  const [shown, setShown] = useState(open);
  return (
    <section className={`card entry${shown ? ' is-open' : ''}`} aria-label={title}>
      <h2 className="entry-head"><button type="button" className="entry-toggle" aria-expanded={shown} onClick={() => setShown(!shown)}><Plus size={20} aria-hidden="true" focusable="false" /><span>{title}</span><ChevronDown className="entry-arrow" size={20} aria-hidden="true" focusable="false" /></button></h2>
      <div className="entry-body" hidden={!shown}>{children}</div>
    </section>
  );
}
