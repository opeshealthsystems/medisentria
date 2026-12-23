import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { CheckCircle2, FilePen, FileSearch, GitMerge, HeartPulse, IdCard, Baby, RefreshCw, Ruler, UserX, Users } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { ErrorLine, Skeleton, StatusPill } from '../components/pattern/kit';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { HomeFigure, KpiStrip, num, type HomeKpi, calendarDate } from './homeParts';
import { loc } from '../format';

/** Shapes of the existing server replies (see pages/patientIdentity.tsx, pages/childHealth.tsx, pages/maternal.tsx). The server limits every list to what this person is granted. */
interface Person { recordId: string; familyName: string; givenName: string; birthDate: string; status: string; sourceNamespace: string }
interface PersonPage { items?: Person[]; openCandidates?: number }
interface IdentityReport { openCandidates?: number; pendingChanges?: number; unmatchedSources?: number; correctionsRecorded?: number; mergesApproved?: number }
interface ChildPage { unverifiedMeasurements?: number }
interface MaternalReport { unverifiedEvents?: number; unverifiedNewbornLinks?: number }

export function MyRecords() {
  const { t, lang, displayName, can, capabilities } = useSession();
  const canId = can('identity.patients.read');
  const canChild = can('programmes.child-health.read');
  // The figures come from the maternal report, which needs its own permission: reading records alone is refused by the server.
  const canMaternal = can('programmes.maternal-health.report.read');

  const report = useLoad<IdentityReport | null>(() => (canId ? api<IdentityReport>('GET', '/identity/patients/report') : Promise.resolve(null)), [canId]);
  const people = useLoad<PersonPage | null>(() => (canId ? api<PersonPage>('GET', '/identity/patients/records') : Promise.resolve(null)), [canId]);
  const child = useLoad<ChildPage | null>(() => (canChild ? api<ChildPage>('GET', '/programmes/child-health/records') : Promise.resolve(null)), [canChild]);
  const maternal = useLoad<MaternalReport | null>(() => (canMaternal ? api<MaternalReport>('GET', '/programmes/maternal-health/report') : Promise.resolve(null)), [canMaternal]);
  useEffect(() => { document.title = `${t('nav.myRecords')} · ${t('appName')}`; }, [t]);

  const NA = t('mwNA');
  const ok = (key: 'identityPatients' | 'programmesChildHealth' | 'programmesMaternal') => allowed(area(key), 'workspace', capabilities);
  const toId = ok('identityPatients') ? paths.area('identityPatients') : undefined;
  const toChild = ok('programmesChildHealth') ? paths.area('programmesChildHealth') : undefined;
  const toMaternal = ok('programmesMaternal') ? paths.area('programmesMaternal') : undefined;
  const si = { size: 20, 'aria-hidden': true, focusable: false } as const;
  const fig = (v: unknown, l: { loading: boolean; error: string | null }) => <HomeFigure value={num(v)} loading={l.loading} error={!!l.error} na={NA} />;

  const kpis: HomeKpi[] = [];
  if (canId) {
    kpis.push({ key: 'dup', icon: <Users {...si} />, tone: 'warning', label: t('mrcKpiDuplicates'), value: fig(report.data?.openCandidates, report), to: toId });
    kpis.push({ key: 'chg', icon: <GitMerge {...si} />, tone: 'info', label: t('mrcKpiChanges'), value: fig(report.data?.pendingChanges, report), to: toId });
    kpis.push({ key: 'unm', icon: <UserX {...si} />, tone: 'neutral', label: t('mrcKpiUnmatched'), value: fig(report.data?.unmatchedSources, report), to: toId });
    kpis.push({ key: 'cor', icon: <FilePen {...si} />, tone: 'success', label: t('mrcKpiCorrections'), value: fig(report.data?.correctionsRecorded, report), to: toId });
  }
  if (canChild) kpis.push({ key: 'meas', icon: <Ruler {...si} />, tone: 'info', label: t('mrcKpiMeasurements'), value: fig(child.data?.unverifiedMeasurements, child), to: toChild });
  if (canMaternal) {
    kpis.push({ key: 'ev', icon: <HeartPulse {...si} />, tone: 'info', label: t('mrcKpiVisits'), value: fig(maternal.data?.unverifiedEvents, maternal), to: toMaternal });
    kpis.push({ key: 'nb', icon: <Baby {...si} />, tone: 'neutral', label: t('mrcKpiNewborn'), value: fig(maternal.data?.unverifiedNewbornLinks, maternal), to: toMaternal });
  }

  const reload = () => { report.reload(); people.reload(); child.reload(); maternal.reload(); };
  const items = Array.isArray(people.data?.items) ? people.data!.items! : [];
  const dateText = new Date().toLocaleDateString(loc(lang), { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const checks: { key: string; label: string; n: number; to?: string }[] = [];
  const add = (key: string, label: string, v: unknown, to?: string) => { const n = num(v); if (n) checks.push({ key, label, n, to }); };
  add('d', t('mrcKpiDuplicates'), report.data?.openCandidates, toId);
  add('c', t('mrcKpiChanges'), report.data?.pendingChanges, toId);
  add('m', t('mrcKpiMeasurements'), child.data?.unverifiedMeasurements, toChild);
  add('v', t('mrcKpiVisits'), maternal.data?.unverifiedEvents, toMaternal);
  add('n', t('mrcKpiNewborn'), maternal.data?.unverifiedNewbornLinks, toMaternal);
  const anyAccess = canId || canChild || canMaternal;
  const checking = report.loading || child.loading || maternal.loading;
  const failed = !!(report.error || child.error || maternal.error);

  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.myRecords')}</h1><p className="mc-muted mw-lead">{t('desc.myRecords')}</p></div>
        <div className="mw-tools"><button type="button" className="mc-btn" onClick={reload}><RefreshCw size={16} aria-hidden="true" focusable="false" />{t('mwRefresh')}</button></div>
      </header>

      <section className="mw-hero" aria-label={t('mwWelcome')}>
        <div className="mw-welcome">
          <p className="mc-small">{t('mwWelcome')}</p>
          <p className="mw-name">{displayName}</p>
          <p className="mc-small mc-muted">{dateText}</p>
          <p className="mc-small mc-muted">{t('mwScopeLine')}</p>
        </div>
        {toId && <Link className="mc-btn mc-btn--navy mw-big" to={toId}><IdCard size={20} aria-hidden="true" focusable="false" />{t('mrcActPeople')}</Link>}
        {toChild && <Link className="mc-btn mw-big" to={toChild}><Baby size={20} aria-hidden="true" focusable="false" />{t('mrcActChild')}</Link>}
        {toMaternal && <Link className="mc-btn mw-big" to={toMaternal}><HeartPulse size={20} aria-hidden="true" focusable="false" />{t('mrcActMaternal')}</Link>}
      </section>

      {kpis.length > 0 && <KpiStrip kpis={kpis} label={t('mrcFigures')} />}

      <div className="mw-cols mw-gap">
        <section className="mc-card mw-queue" aria-labelledby="mrc-q-h">
          <div className="mc-card-head"><h2 id="mrc-q-h" className="mc-h2">{t('mrcList')}</h2>{toId && <Link className="mc-btn" to={toId}>{t('mwViewAll')}</Link>}</div>
          {!canId ? <p className="mc-muted">{t('mwForbidden')}</p>
            : people.error ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={people.reload} />
            : people.loading ? <div aria-busy="true"><span className="sr-only" role="status">{t('mwLoading')}</span>{[0, 1, 2].map((i) => <Skeleton key={i} h={56} />)}</div>
            : items.length === 0 ? (
              <div className="mc-empty"><FileSearch size={32} aria-hidden="true" focusable="false" /><p><strong>{t('mrcEmpty')}</strong></p><p className="mc-small">{t('mrcEmptyNext')}</p></div>
            ) : (
              <table className="mw-table">
                <caption className="sr-only">{t('mrcCaption')}</caption>
                <thead><tr><th scope="col">{t('mrcColPerson')}</th><th scope="col">{t('mrcColBirth')}</th><th scope="col">{t('mrcColSource')}</th><th scope="col">{t('mwColStatus')}</th><th scope="col">{t('mwColAction')}</th></tr></thead>
                <tbody>{items.slice(0, 10).map((p) => (
                  <tr key={p.recordId}>
                    <td data-label={t('mrcColPerson')}><strong>{p.givenName} {p.familyName}</strong></td>
                    <td data-label={t('mrcColBirth')}>{calendarDate(p.birthDate, lang)}</td>
                    <td data-label={t('mrcColSource')} className="mw-mono">{p.sourceNamespace}</td>
                    <td data-label={t('mwColStatus')}><StatusPill tone="neutral">{p.status}</StatusPill></td>
                    <td data-label={t('mwColAction')}><Link className="mc-btn mc-btn--navy" to={paths.record('identityPatients', p.recordId)}>{t('mrcOpenRecord')}</Link></td>
                  </tr>
                ))}</tbody>
              </table>
            )}
        </section>

        <div className="mw-side-col">
          <section className="mc-card" aria-labelledby="mrc-a-h">
            <div className="mc-card-head"><h2 id="mrc-a-h" className="mc-h2">{t('mrcChecks')}</h2></div>
            {!anyAccess ? <p className="mc-muted">{t('mwForbidden')}</p>
              : failed ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={reload} />
              : checking ? <Skeleton h={56} />
              : checks.length === 0 ? <p className="mw-ok"><CheckCircle2 size={20} aria-hidden="true" focusable="false" />{t('mrcChecksNone')}</p> : (
                <ul className="mw-att">{checks.map((a) => (
                  <li key={a.key}><div><strong>{a.label}</strong><StatusPill tone="warning">{a.n}</StatusPill></div>{a.to && <Link className="mc-btn" to={a.to}>{t('mwOpen')}</Link>}</li>
                ))}</ul>
              )}
          </section>
        </div>
      </div>
    </div>
  );
}
