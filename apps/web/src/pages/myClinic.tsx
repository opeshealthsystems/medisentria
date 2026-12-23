import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Baby, CheckCircle2, ClipboardList, HeartPulse, Inbox, Link2, RefreshCw, Ruler, Stethoscope } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { ErrorLine, Skeleton, StatusPill } from '../components/pattern/kit';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { shortRef } from '../format';
import { NextWork } from './nextWork';
import { HomeFigure, KpiStrip, num, type HomeKpi, calendarDate } from './homeParts';

/** Shapes of the existing server replies (see pages/childHealth.tsx, pages/maternal.tsx, pages/surveillance.tsx). The server limits every list to the facilities this person is granted. */
interface Referral { referralId: string; referralRef: string; assignee: string; dueOn: string; outcome: string | null; overdue: boolean }
interface Child { childId: string; familyName: string; givenName: string; referrals?: Referral[] }
interface ChildPage { items?: Child[]; unverifiedMeasurements?: number; openReferrals?: number }

const CHILDREN = '/programmes/child-health/records';
const unwrapChildren = (body: unknown): { items: Child[]; head: ChildPage } => { const b = (body ?? {}) as ChildPage; return { items: Array.isArray(b.items) ? b.items : [], head: b }; };
interface MaternalReport { unverifiedEvents?: number; unverifiedNewbornLinks?: number }
interface Signal { signalId: string; state: string }

type Filter = 'all' | 'overdue';

export function MyClinic() {
  const { t, lang, can, capabilities } = useSession();
  const canChild = can('programmes.child-health.read');
  // The figures come from the maternal report, which needs its own permission: reading records alone is refused by the server.
  const canMaternal = can('programmes.maternal-health.report.read');
  const canCases = can('surveillance.cases.read');

  const child = usePagedList<Child, ChildPage>(canChild ? `${CHILDREN}?status=REFERRAL_OPEN` : null, 50, undefined, unwrapChildren);
  const maternal = useLoad<MaternalReport | null>(() => (canMaternal ? api<MaternalReport>('GET', '/programmes/maternal-health/report') : Promise.resolve(null)), [canMaternal]);
  // The report counts the waiting signals; without it the newest page is counted, with a plus sign when there are more.
  const canCount = can('surveillance.overview.read');
  const cases = useLoad<{ signalsPendingClassification?: number } | null>(() => (canCount ? api('GET', '/surveillance/report') : Promise.resolve(null)), [canCount]);
  const signals = usePagedList<Signal>(canCases && !canCount ? '/surveillance/signals?state=CANDIDATE' : null);
  const [filter, setFilter] = useState<Filter>('all');
  useEffect(() => { document.title = `${t('nav.myClinic')} · ${t('appName')}`; }, [t]);

  const NA = t('mwNA');
  const ok = (key: 'programmesChildHealth' | 'programmesMaternal' | 'surveillanceCases') => allowed(area(key), 'workspace', capabilities);
  const toChild = ok('programmesChildHealth') ? paths.area('programmesChildHealth') : undefined;
  const toMaternal = ok('programmesMaternal') ? paths.area('programmesMaternal') : undefined;
  const toCases = ok('surveillanceCases') ? paths.area('surveillanceCases') : undefined;
  const si = { size: 20, 'aria-hidden': true, focusable: false } as const;

  const open = useMemo(() => (child.data ?? []).flatMap((c) => (c.referrals ?? []).filter((r) => r.outcome === null).map((r) => ({ c, r })))
    .sort((a, b) => a.r.dueOn.localeCompare(b.r.dueOn)), [child.data]);
  const rows = filter === 'overdue' ? open.filter((x) => x.r.overdue) : open;
  const waiting = (signals.data ?? []).filter((s) => s.state === 'CANDIDATE').length;
  const totals = child.error ? undefined : child.head;
  const fig = (v: unknown, l: { loading: boolean; error: string | null }) => <HomeFigure value={num(v)} loading={l.loading} error={!!l.error} na={NA} />;

  const kpis: HomeKpi[] = [];
  if (canChild) {
    kpis.push({ key: 'ref', icon: <Baby {...si} />, tone: 'warning', label: t('mclKpiReferrals'), value: fig(totals?.openReferrals, child), to: toChild });
    kpis.push({ key: 'meas', icon: <Ruler {...si} />, tone: 'info', label: t('mclKpiMeasurements'), value: fig(totals?.unverifiedMeasurements, child), to: toChild });
  }
  if (canMaternal) {
    kpis.push({ key: 'ev', icon: <HeartPulse {...si} />, tone: 'info', label: t('mclKpiVisits'), value: fig(maternal.data?.unverifiedEvents, maternal), to: toMaternal });
    kpis.push({ key: 'nb', icon: <Link2 {...si} />, tone: 'neutral', label: t('mclKpiNewborn'), value: fig(maternal.data?.unverifiedNewbornLinks, maternal), to: toMaternal });
  }
  if (canCases) kpis.push({ key: 'sig', icon: <Inbox {...si} />, tone: 'warning', label: t('mclKpiSignals'), value: canCount ? fig(cases.data?.signalsPendingClassification, cases) : <>{fig(waiting, signals)}{signals.hasMore ? '+' : ''}</>, to: toCases });

  const reload = () => { child.reload(); maternal.reload(); cases.reload(); signals.reload(); };
  const attention: { key: string; label: string; n: number; to?: string }[] = [];
  const unverified = num(totals?.unverifiedMeasurements);
  if (unverified) attention.push({ key: 'm', label: t('mclAttMeasurements'), n: unverified, to: toChild });
  const mv = num(maternal.data?.unverifiedEvents);
  if (mv) attention.push({ key: 'v', label: t('mclAttVisits'), n: mv, to: toMaternal });
  const mn = num(maternal.data?.unverifiedNewbornLinks);
  if (mn) attention.push({ key: 'n', label: t('mclAttNewborn'), n: mn, to: toMaternal });
  const overdueN = open.filter((x) => x.r.overdue).length;
  if (overdueN) attention.unshift({ key: 'o', label: t('mclAttOverdue'), n: overdueN, to: toChild });

  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.myClinic')}</h1><p className="mc-muted mw-lead" title={t('desc.myClinic')}>{t('desc.myClinic')}</p></div>
        <div className="mw-tools">
        {toChild && <Link className="mc-btn mc-btn--navy" to={toChild}><Baby size={20} aria-hidden="true" focusable="false" />{t('mclActChild')}</Link>}
        {toMaternal && <Link className="mc-btn" to={toMaternal}><HeartPulse size={20} aria-hidden="true" focusable="false" />{t('mclActMaternal')}</Link>}
        {toCases && <Link className="mc-btn" to={toCases}><ClipboardList size={20} aria-hidden="true" focusable="false" />{t('mclActCases')}</Link>}
        <button type="button" className="mc-btn mw-icon-btn" onClick={reload} aria-label={t('mwRefresh')} title={t('mwRefresh')}><RefreshCw size={20} aria-hidden="true" focusable="false" /></button></div>
      </header>

      {kpis.length > 0 && <KpiStrip kpis={kpis} label={t('mclFigures')} />}

      <div className="mw-cols mw-gap">
        <section className="mc-card mw-queue" aria-labelledby="mcl-q-h">
          <div className="mc-card-head"><h2 id="mcl-q-h" className="mc-h2">{t('mclQueue')}</h2>{toChild && <Link className="mc-btn" to={toChild}>{t('mwViewAll')}</Link>}</div>
          {!canChild ? <p className="mc-muted">{t('mwForbidden')}</p> : (
            <>
              <p className="mc-small mc-muted">{t('mclQueueHelp')}</p>
              <div className="mw-chips" role="group" aria-label={t('mclFilter')}>
                {(['all', 'overdue'] as Filter[]).map((f) => (
                  <button key={f} type="button" className="mw-chip" aria-pressed={filter === f} onClick={() => setFilter(f)}>
                    {t(f === 'all' ? 'mclFilterAll' : 'mclFilterOverdue')} <span className="mw-chip-n">{child.data ? (f === 'all' ? open.length : overdueN) : NA}</span>
                  </button>
                ))}
              </div>
              {child.error ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={child.reload} />
                : child.loading ? <div aria-busy="true"><span className="sr-only" role="status">{t('mwLoading')}</span>{[0, 1, 2].map((i) => <Skeleton key={i} h={56} />)}</div>
                : rows.length === 0 ? (
                  <div className="mc-empty"><Stethoscope size={32} aria-hidden="true" focusable="false" /><p><strong>{t('mclEmpty')}</strong></p><p className="mc-small">{t('mclEmptyNext')}</p></div>
                ) : (
                  <table className="mw-table">
                    <caption className="sr-only">{t('mclCaption')}</caption>
                    <thead><tr><th scope="col">{t('mclColChild')}</th><th scope="col">{t('mclColReferral')}</th><th scope="col">{t('mclColDue')}</th><th scope="col">{t('mwColStatus')}</th><th scope="col">{t('mwColAction')}</th></tr></thead>
                    <tbody>{rows.map(({ c, r }) => (
                      <tr key={r.referralId} className={r.overdue ? 'is-urgent' : undefined}>
                        <td data-label={t('mclColChild')}><strong>{c.givenName} {c.familyName}</strong></td>
                        <td data-label={t('mclColReferral')} className="mw-mono" title={r.referralRef}>{shortRef(r.referralRef)}</td>
                        <td data-label={t('mclColDue')}>{calendarDate(r.dueOn, lang)}</td>
                        <td data-label={t('mwColStatus')}><StatusPill tone={r.overdue ? 'danger' : 'info'}>{r.overdue ? t('mclOverdue') : t('mclOpen')}</StatusPill></td>
                        <td data-label={t('mwColAction')}><Link className="mc-btn mc-btn--navy" to={paths.record('programmesChildHealth', c.childId)}>{t('mclOpenRecord')}</Link></td>
                      </tr>
                    ))}</tbody>
                  </table>
                )}
              {child.hasMore && !child.error && <div className="pager"><p className="mc-small mc-muted" role="note">{t('mclPartial', { n: String(child.data?.length ?? 0) })}</p>
                {child.moreError && <ErrorLine text={child.moreError} retryLabel={t('retry')} onRetry={child.loadMore} />}
                <button type="button" className="mc-btn" disabled={child.loadingMore} onClick={child.loadMore}>{child.loadingMore ? t('loading') : t('cmdMore')}</button></div>}
            </>
          )}
        </section>

        <div className="mw-side-col">
          <section className="mc-card" aria-labelledby="mcl-a-h">
            <div className="mc-card-head"><h2 id="mcl-a-h" className="mc-h2">{t('mwAttention')}</h2></div>
            {!canChild && !canMaternal ? <p className="mc-muted">{t('mwForbidden')}</p>
              : (child.error || maternal.error) ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={reload} />
              : (child.loading || maternal.loading) ? <Skeleton h={56} />
              : attention.length === 0 ? <p className="mw-ok"><CheckCircle2 size={20} aria-hidden="true" focusable="false" />{t('mclAttNone')}</p> : (
                <ul className="mw-att">{attention.map((a) => (
                  <li key={a.key}><div><strong>{a.label}</strong><StatusPill tone={a.key === 'o' ? 'danger' : 'warning'}>{a.n}</StatusPill></div>{a.to && <Link className="mc-btn" to={a.to}>{t('mwOpen')}</Link>}</li>
                ))}</ul>
              )}
          </section>
          {canCount && <NextWork narrow />}
        </div>
      </div>
    </div>
  );
}
