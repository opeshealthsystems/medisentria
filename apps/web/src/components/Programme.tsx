import { useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { dayText, loc, personText, placeText } from '../format';
import { vaccine } from '../citizen/words';
import type { Key, Lang } from '../i18n';
import { HOME_CARDS } from '../pages/homeCards';
import { area, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import { loadAllFacilities, type FacilityOption } from './FacilityPicker';
import { Async, Chips, EmptyState, Field, KpiCard, Pager, Section, StatusBadge, Table } from './ui';
import { useLoad } from './useLoad';
import { usePagedList, type PagedList } from './usePagedList';
import '../pages/dashboards.css';
import './programme.css';

/** Rows shown at first, and added by each "Show more". */
export const STEP = 15;

/** The area's own report, read only with the area's report permission (the one the server checks). Null without it or while it cannot be read. */
export function useAreaReport<T>(areaKey: AreaKey): T | null {
  const { can } = useSession();
  const path = HOME_CARDS[areaKey]?.path;
  const ask = !!path && can(`${area(areaKey).namespace}.report.read`);
  return useLoad<T | null>(() => (ask ? api<T>('GET', path) : Promise.resolve(null)), [ask, path]).data;
}

export interface Bar { name: string; /** null = no figure: the word is shown and no bar is drawn. */ value: number | null; word?: string; text?: string; title?: string; act?: boolean }
/** One measure over a few categories. The number is always written; a missing or withheld figure is a word. max: the full length of the bar (100 for percentages). */
export function Bars({ label, bars, max }: { label: string; bars: Bar[]; max?: number }) {
  const { t, lang } = useSession();
  const top = max ?? Math.max(0, ...bars.map((b) => b.value ?? 0));
  return (
    <ul className="pg-bars" aria-label={label}>
      {bars.map((b, i) => (
        <li key={`${b.name}${i}`} title={b.title}>
          <span className="pg-bar-name">{b.name}</span>
          {b.value === null ? <span className="pg-bar-value is-word">{b.word ?? t('areas.NO_DATA')}</span> : <span className="pg-bar-value">{b.text ?? b.value.toLocaleString(loc(lang))}</span>}
          {b.value !== null && <span className="pg-bar-track" aria-hidden="true"><i className={b.act ? 'act' : undefined} style={{ width: `${top > 0 ? Math.min(100, (100 * b.value) / top) : 0}%` }} /></span>}
        </li>))}
    </ul>
  );
}
interface Protected { indicator: string; value: number | null; suppressed: boolean }
/** Protected counts of a programme report as bars: a withheld count stays a word. */
export const cellBars = (cells: Protected[] | undefined, name: (c: string) => string, withheld: string, act: string[] = []): Bar[] =>
  (cells ?? []).map((c) => ({ name: name(c.indicator), value: c.suppressed ? null : c.value, word: c.suppressed ? withheld : undefined, act: act.includes(c.indicator) }));

/** Figures that come from what the page itself has read (areas without a report). */
export function Figures({ items }: { items: { label: string; value: number | null; /** What to say when there is no exact figure. */ word?: string; tone?: 'info' | 'warning' | 'danger' | 'success' }[] }) {
  const { t, lang } = useSession();
  return <ul className="dash-headline area-strip" aria-label={t('dashHeadline')}>{items.map((x) => <li key={x.label}><KpiCard label={x.label} value={x.value === null ? '' : x.value.toLocaleString(loc(lang))} unavailable={x.value === null ? x.word ?? t('areas.NO_DATA') : undefined} tone={x.value === null ? 'neutral' : x.value === 0 && x.tone !== 'info' ? 'success' : x.tone ?? 'info'} /></li>)}</ul>;
}

/** The facts of one record in a compact grid across the page. Empty facts are left out by the caller, never shown as zero. */
export function Facts({ items }: { items: ([string, ReactNode] | false | null | undefined)[] }) {
  return <dl className="facts pg-facts">{items.filter((x): x is [string, ReactNode] => !!x).map(([k, v]) => <div key={k}><dt>{k}</dt><dd>{v}</dd></div>)}</dl>;
}
/** A long technical reference: cut with an ellipsis, whole on hover and for assistive technology. */
export function Clip({ children }: { children: string | null | undefined }) { return children ? <span className="pg-clip" title={children}>{children}</span> : <>—</>; }
/** A main value with a small second line. */
export function Two({ main, sub }: { main: ReactNode; sub?: ReactNode }) { return <span className="pg-cell"><span>{main}</span>{sub ? <small>{sub}</small> : null}</span>; }
/** A day in one piece: it never breaks over two lines. */
export function useDay() { const { lang } = useSession(); return (iso: string | null | undefined) => dayText(iso, lang).replaceAll(' ', '\u00a0'); }
export function Person({ children }: { children: string | null | undefined }) { return children ? <span className="pg-clip" title={children}>{personText(children)}</span> : <>—</>; }
/** What to do next on a record, in one line. */
export function NextStep({ children }: { children: ReactNode }) { const { t } = useSession(); return <p className="pg-next"><strong>{t('pgx.next')}</strong><span>{children}</span></p>; }

/** The permission each facility list asks for on the server, and its address. */
const PLACES = [['programmes.hiv.enrol', '/programmes/hiv'], ['programmes.noncommunicable-diseases.enrol', '/programmes/noncommunicable-diseases'], ['programmes.neglected-tropical-diseases.register', '/programmes/neglected-tropical-diseases']] as const;
/** Reads facility references as the register's own code when the person may read the facility options of a programme; otherwise a short form of the reference. */
export function usePlaces(): (ref: string | null | undefined) => ReactNode {
  const { t, can } = useSession();
  const base = PLACES.find(([needs]) => can(needs))?.[1];
  const known = useLoad<FacilityOption[]>(() => (base ? loadAllFacilities((page) => api<FacilityOption[]>('GET', `${base}/facilities?page=${page}`)) : Promise.resolve([])), [base]);
  return (ref) => {
    if (!ref) return '—';
    const code = Array.isArray(known.data) ? known.data.find((o) => o.facilityRef === ref || o.facilityRef === `facility:${ref}`)?? null : null;
    return <span title={ref}>{code?.name ?? code?.officialCode ?? placeText(ref, t('pgx.facility'))}</span>;
  };
}

/** Reads an area code as its name in the administrative register when the person may read that register; otherwise the code stays. */
export function useAreas(): (code: string | null | undefined) => string {
  const { can } = useSession();
  const ask = can('administrative-areas.read');
  const known = useLoad<{ code: string; name: string }[]>(() => (ask ? api<{ code: string; name: string }[]>('GET', `/geography/units?asOf=${new Date().toISOString().slice(0, 10)}`) : Promise.resolve([])), [ask]);
  return (code) => (code ? (Array.isArray(known.data) ? known.data.find((u) => u.code === code)?.name : undefined) ?? code : '—');
}

export interface Remote { show: string; search: string; set: (v: { show?: string; search?: string }) => void }
/** The choices of a list narrowed by the server, and the address to read (a page of STEP rows). */
export function useRemote(path: string): Remote & { path: string } {
  const [v, setV] = useState({ show: '', search: '' });
  const q = new URLSearchParams({ limit: String(STEP), ...(v.show ? { show: v.show } : {}), ...(v.search.trim() ? { search: v.search.trim() } : {}) });
  return { ...v, set: (x) => setV({ ...v, ...x }), path: `${path}?${q.toString()}` };
}
export interface Chip<T> { value: string; label: string; test: (r: T) => boolean }
/**
 * A working list: chips and a search over the rows read so far, fifteen rows first, then "Show more" (which also asks the server for its next page).
 * Counts are shown on the chips only when every row is here, so a count is never a part passed off as the whole.
 */
export function WorkList<T>({ list, caption, head, row, chips, text, searchLabel, emptyTitle, emptyText, action, filtered = false, numeric, remote, chip: kept, onChip }: {
  list: Omit<PagedList<T>, 'head'> & { head?: unknown }; caption: string; head: string[]; row: (r: T) => ReactNode[]; chips?: Chip<T>[]; text?: (r: T) => string; searchLabel?: string;
  emptyTitle: string; emptyText?: string; action?: ReactNode; /** The server narrows the list: choices and search are sent with it, and what is shown is everything it returned. */ remote?: Remote; /** The choice kept by the page, for example in the address. */ chip?: string; onChip?: (v: string) => void; /** The server already applied filters: an empty answer means "nothing matches". */ filtered?: boolean; numeric?: number[];
}) {
  const { t } = useSession();
  const [ownChip, setChip] = useState('');
  const [q, setQ] = useState('');
  const chip = remote ? remote.show : kept ?? ownChip;
  const [n, setN] = useState(STEP);
  const all = Array.isArray(list.data) ? list.data : [];
  const test = chips?.find((c) => c.value === chip)?.test;
  const wanted = q.trim().toLowerCase();
  const hits = remote ? all : all.filter((r) => (!test || test(r)) && (!wanted || !text || text(r).toLowerCase().includes(wanted)));
  const shown = remote ? hits : hits.slice(0, n);
  const pick = (v: string) => { if (remote) remote.set({ show: v }); else if (onChip) onChip(v); else setChip(v); setN(STEP); };
  const more = remote ? list : { hasMore: hits.length > n || list.hasMore, loadingMore: list.loadingMore, refreshing: list.refreshing, moreError: list.moreError,
    loadMore: () => { setN(n + STEP); if (hits.length < n + STEP && list.hasMore) list.loadMore(); } };
  const whole = !list.hasMore && !remote;
  const narrowed = remote ? !!(remote.show || remote.search) : filtered;
  return (<>
    {(chips || text) && (all.length > 0 || narrowed) && <div className="pg-tools">
      {chips && <Chips label={t('pgx.show')} value={chip} onChange={pick} options={[{ value: '', label: t('pgx.all'), count: whole ? all.length : undefined }, ...chips.map((c) => ({ value: c.value, label: c.label, count: whole ? all.filter(c.test).length : undefined }))]} />}
      {text && <Field label={searchLabel ?? t('pgx.search')}>{(id) => remote
        ? <input id={id} type="search" value={q} maxLength={100} onChange={(e) => { setQ(e.target.value); if (e.target.value === '') remote.set({ search: '' }); }} onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); remote.set({ search: q }); } }} onBlur={() => { if (q !== remote.search) remote.set({ search: q }); }} />
        : <input id={id} type="search" value={q} maxLength={100} onChange={(e) => { setQ(e.target.value); setN(STEP); }} />}</Field>}
    </div>}
    <Async load={list}>{() => (all.length === 0
      ? narrowed ? <p className="muted">{t('filterNoMatch')}</p> : <EmptyState title={emptyTitle} action={action}>{emptyText}</EmptyState>
      : hits.length === 0 ? <p className="muted">{t('filterNoMatch')}</p> : <Table paged caption={caption} head={head} rows={shown.map(row)} numeric={numeric} />)}</Async>
    {!list.error && <Pager list={more} count={shown.length} />}
  </>);
}

export interface CareRow { id: string; ref: string; place?: string | null; confirmed: boolean; outcome: string | null; last: string | null; lastOn: string | null; follow: { dueOn: string; done: boolean; overdue: boolean } | null; toCheck: number; /** Something more urgent than the usual steps. */ first?: string }
/** The people followed by a programme, the same way for HIV, tuberculosis and noncommunicable diseases: state, last entry, follow-up date and what to do next. */
export function CareList<T>({ areaKey, url, of, title, emptyTitle, emptyText, refLabel }: { areaKey: AreaKey; /** The programme's records address: read in pages by number, narrowed by the server. */ url: string; of: (r: T) => CareRow; title: string; emptyTitle: string; emptyText: string; refLabel: string }) {
  const { t } = useSession();
  const day = useDay(), place = usePlaces();
  const remote = useRemote(url);
  const list = usePagedList<T>(remote.path, undefined, STEP);
  const late = (r: CareRow) => !!r.follow && r.follow.overdue && !r.follow.done;
  const next = (r: CareRow) => r.first ?? (r.toCheck > 0 ? t('pgx.doCheck', { n: r.toCheck }) : r.outcome ? t('pgx.doNothing') : !r.confirmed ? t('pgx.doReview') : late(r) ? t('pgx.doSee') : r.follow && !r.follow.done ? t('pgx.doVisit') : t('pgx.doPlan'));
  return (
    <Section title={title}>
      <WorkList list={list} remote={remote} caption={title} text={(r) => of(r).ref} emptyTitle={emptyTitle} emptyText={emptyText}
        chips={[{ value: 'CHECK', label: t('pgx.toCheck'), test: (r) => of(r).toCheck > 0 }, { value: 'LATE', label: t('pgx.late'), test: (r) => late(of(r)) }, { value: 'IN', label: t('pgx.inCare'), test: (r) => !of(r).outcome }, { value: 'END', label: t('pgx.ended'), test: (r) => !!of(r).outcome }]}
        head={[refLabel, t('status'), t('pgx.last'), t('pgx.followUp'), t('pgx.next'), t('actions')]}
        row={(x) => { const r = of(x); return [
          <Two key="r" main={<strong>{r.ref}</strong>} sub={r.place ? place(r.place) : undefined} />,
          <StatusBadge key="s" text={r.outcome ?? (r.confirmed ? t('pgx.inCare') : t('pgx.notConfirmed'))} tone={r.outcome ? 'neutral' : r.confirmed ? 'info' : 'warning'} />,
          r.last ? <Two key="l" main={r.last} sub={day(r.lastOn)} /> : <span key="l" className="muted">{t('pgx.noEntry')}</span>,
          r.follow ? <Two key="f" main={<StatusBadge text={t(r.follow.done ? 'hivFollowDone' : r.follow.overdue ? 'hivFollowOverdue' : 'pgx.planned')} tone={r.follow.done ? 'success' : r.follow.overdue ? 'danger' : 'info'} />} sub={day(r.follow.dueOn)} /> : <span key="f" className="muted">{t('pgx.noFollow')}</span>,
          next(r),
          <Link key="o" className="btn small" to={paths.record(areaKey, r.id)}>{t('openRecord')}</Link>]; }} />
    </Section>
  );
}

/** Up to six people whose follow-up date has passed. */
export function DueSoon<T>({ areaKey, url, of }: { areaKey: AreaKey; url: string; of: (r: T) => CareRow }) {
  const { t } = useSession();
  const day = useDay();
  const load = useLoad(() => api<T[]>('GET', `${url}?show=LATE&limit=6`), [url]);
  const rows = (Array.isArray(load.data) ? load.data : []).map(of).filter((r) => !r.outcome && r.follow?.overdue && !r.follow.done).sort((a, b) => a.follow!.dueOn.localeCompare(b.follow!.dueOn)).slice(0, 6);
  return (
    <Section title={t('pgx.dueTitle')}>
      <Async load={{ ...load, data: load.data ? rows : load.data }}>{() => rows.length === 0 ? <p className="muted">{t('pgx.dueNone')}</p> : (
        <ul className="pg-due">{rows.map((r) => <li key={r.id}><Link to={paths.record(areaKey, r.id)}>{r.ref}</Link><span className="muted">{day(r.follow!.dueOn)}</span><StatusBadge text={t('hivFollowOverdue')} tone="danger" /></li>)}</ul>)}</Async>
    </Section>
  );
}
/** The everyday name of a vaccine with its code after it; an unknown code stays as it is. */
export function vaccineText(code: string | null | undefined, lang: Lang): string { if (!code) return '—'; const n = vaccine(code, lang); return n === code ? code : `${n} (${code})`; }
export const tk = (k: string) => k as Key;
