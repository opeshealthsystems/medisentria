import { PrintButton } from '../print/PrintButton';
import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { AlertOctagon, ArrowRight, RefreshCw, Siren, Globe, FileText, Syringe } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { Banner, ErrorLine, NotAvailable, Skeleton } from '../components/pattern/kit';
import type { Key } from '../i18n';
import { allowed, AREAS, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import './homes.css';
import { loc } from '../format';

/** Shapes of the existing server replies: /dashboard/region (pages/dashboards.tsx), the outbreak report and the emergency report. */
interface Figure { key: string; value: number | null; status: string; source: string; freshness: string }
interface Row { name: string | null; facilities: number; figures: Figure[] }
interface View { areaCode: string | null; areaName: string | null; areas: { code: string; name: string }[]; total: Row | null; facilityCount: number; generatedAt: string; smallCellThreshold: number }
interface OutbreakRep { openIncidents: number; investigating: number; confirmed: number; tasksOverdue: number }
interface EmergencyRep { open: number; level3: number; escalationsPending: number; actionsOverdue: number; resourcesUnfulfilled: number }

const PERCENT = new Set(['IMM_FIRST_DOSE_COVERAGE', 'IMM_LAST_DOSE_COVERAGE', 'IMM_DROPOUT']);
const REPORTING_SOURCES = ['REPORTING', 'QUALITY'];
const asObject = <T,>(d: unknown): T | null => (d && typeof d === 'object' && !Array.isArray(d) ? (d as T) : null);

/** A number only when the server returned one and says it is OK; every other state is a word, never a zero. */
function FigureValue({ f, lang, t }: { f: Figure; lang: string; t: (k: Key) => string }) {
  if (f.status === 'OK' && f.value !== null) {
    return <>{PERCENT.has(f.key) ? `${(f.value / 10).toLocaleString(loc(lang), { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %` : f.value.toLocaleString(loc(lang))}</>;
  }
  return <NotAvailable>{t(`areas.${f.status}` as Key)}</NotAvailable>;
}

function Count({ value, loading, error, na }: { value: number | undefined; loading: boolean; error: boolean; na: string }) {
  if (error) return <NotAvailable>{na}</NotAvailable>;
  if (loading || value === undefined) return <Skeleton w={64} h={32} />;
  return <>{value.toLocaleString()}</>;
}

function Tile({ icon, label, value, to }: { icon: ReactNode; label: string; value: ReactNode; to?: string }) {
  const body = (
    <>
      <span className="mw-dot mw-dot--neutral" aria-hidden="true">{icon}</span>
      {to && <ArrowRight className="mw-kpi-go" size={16} aria-hidden="true" focusable="false" />}
      <span className="mw-kpi-body"><span className="mc-small mc-muted">{label}</span><span className="mw-num">{value}</span></span>
    </>
  );
  return <li>{to ? <Link className="mc-card mw-kpi mw-kpi--link" to={to}>{body}</Link> : <div className="mc-card mw-kpi">{body}</div>}</li>;
}

export function NationalOverview() {
  const { t, lang, can, capabilities } = useSession();
  const canDash = can('dashboard.region.read');
  const canOutbreaks = can('surveillance.outbreaks.report.read');
  const canEmergencies = can('emergencies.coordination.report.read');
  const [areaPick, setAreaPick] = useState('');

  // Each answer is tagged with the area that was asked for, so a late or stale answer is never shown under another area's name.
  const dash = useLoad<{ pick: string; body: unknown } | null>(() => (canDash ? api<unknown>('GET', areaPick ? `/dashboard/region?area=${encodeURIComponent(areaPick)}` : '/dashboard/region').then((body) => ({ pick: areaPick, body })) : Promise.resolve(null)), [canDash, areaPick], { keepPrevious: true });
  /** True while the person has picked another area and its figures have not arrived: the old figures must not stay on screen. */
  const switching = dash.data !== null && dash.data.pick !== areaPick;
  const outbreaks = useLoad<unknown>(() => (canOutbreaks ? api<unknown>('GET', '/surveillance/outbreaks/report') : Promise.resolve(null)), [canOutbreaks]);
  const emergencies = useLoad<unknown>(() => (canEmergencies ? api<unknown>('GET', '/emergencies/coordination/report') : Promise.resolve(null)), [canEmergencies]);

  useEffect(() => { document.title = `${t('nav.nationalOverview')} · ${t('appName')}`; }, [t]);

  const view = switching ? null : asObject<View>(dash.data?.body);
  const lastAreas = asObject<View>(dash.data?.body)?.areas ?? [];
  const total = view?.total ?? null;
  const ob = asObject<OutbreakRep>(outbreaks.data);
  const em = asObject<EmergencyRep>(emergencies.data);
  const NA = t('mwNA');
  const refresh = () => { dash.reload(); outbreaks.reload(); emergencies.reload(); };
  const partial = [canDash && dash.error, canOutbreaks && outbreaks.error, canEmergencies && emergencies.error].some(Boolean);
  const ok = (key: AreaKey) => allowed(AREAS.find((a) => a.key === key)!, 'workspace', capabilities);

  const bySource = useMemo(() => {
    const g = new Map<string, Figure[]>();
    for (const f of total?.figures ?? []) g.set(f.source, [...(g.get(f.source) ?? []), f]);
    return g;
  }, [total]);
  const indicatorSources = [...bySource.keys()].filter((s) => !REPORTING_SOURCES.includes(s));
  const reportingSources = [...bySource.keys()].filter((s) => REPORTING_SOURCES.includes(s));
  const figureList = (sources: string[]) => (
    <ul className="mw-kpis">
      {sources.flatMap((s) => bySource.get(s) ?? []).map((f) => (
        <Tile key={f.key} icon={f.key.startsWith('IMM') ? <Syringe size={20} aria-hidden="true" focusable="false" /> : <FileText size={20} aria-hidden="true" focusable="false" />}
          label={t(`areafig.${f.key}` as Key)} value={<FigureValue f={f} lang={lang} t={t as (k: Key) => string} />} />
      ))}
    </ul>
  );

  const programmes = AREAS.filter((a) => a.group === 'programmes' && a.inSidebar && allowed(a, 'workspace', capabilities));
  const none = !canDash && !canOutbreaks && !canEmergencies;

  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.nationalOverview')}</h1><p className="mc-muted mw-lead" title={t('desc.nationalOverview')}>{t('desc.nationalOverview')}</p></div>
        <div className="mw-tools"><PrintButton areaKey="nationalOverview" className="mc-btn" /><button type="button" className="mc-btn" onClick={refresh}><RefreshCw size={16} aria-hidden="true" focusable="false" />{t('mwRefresh')}</button></div>
      </header>

      {none && <p className="mc-muted">{t('mwForbidden')}</p>}
      {partial && <Banner tone="warning">{t('mwPartial')}</Banner>}

      {canDash && (
        <section className="mc-card mw-gap" aria-labelledby="nv-scope-h">
          <div className="mc-card-head"><h2 id="nv-scope-h" className="mc-h2">{t('nvScope')}</h2></div>
          {dash.error ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={dash.reload} />
            : dash.loading ? <Skeleton h={56} />
            : switching ? (
              <>
                {lastAreas.length > 1 && (
                  <div className="hm-picker">
                    <label htmlFor="nv-area">{t('areaPick')}</label>
                    <select id="nv-area" value={areaPick} onChange={(e) => setAreaPick(e.target.value)}>{lastAreas.map((a) => <option key={a.code} value={a.code}>{a.name}</option>)}</select>
                  </div>
                )}
                <Skeleton h={56} />
              </>
            )
            : !view ? <p className="mc-muted">{t('nvNoData')}</p> : (
              <>
                <p><strong>{view.areaName ?? t('areaUnassigned')}</strong> · {t('areaFacilityCount', { n: String(view.facilityCount) })}</p>
                <p className="mc-small mc-muted">{t('nvScopeNote')}</p>
                {(view.areas ?? []).length > 1 && (
                  <div className="hm-picker">
                    <label htmlFor="nv-area">{t('areaPick')}</label>
                    <select id="nv-area" value={areaPick || (view.areaCode ?? '')} onChange={(e) => setAreaPick(e.target.value)}>{view.areas.map((a) => <option key={a.code} value={a.code}>{a.name}</option>)}</select>
                  </div>
                )}
                <p className="mc-small mc-muted">{t('nvAsOf', { when: new Date(view.generatedAt).toLocaleString(loc(lang), { dateStyle: 'medium', timeStyle: 'short' }) })}</p>
              </>
            )}
        </section>
      )}

      {canDash && (
        <div className="hm-grid hm-grid--2">
          <section className="mc-card" aria-labelledby="nv-ind-h">
            <div className="mc-card-head"><h2 id="nv-ind-h" className="mc-h2">{t('nvIndicators')}</h2></div>
            {dash.error ? <p><NotAvailable>{NA}</NotAvailable></p> : dash.loading || switching ? <Skeleton h={80} />
              : indicatorSources.length === 0 ? <p className="mc-muted">{t('nvNoData')}</p> : figureList(indicatorSources)}
          </section>
          <section className="mc-card" aria-labelledby="nv-rep-h">
            <div className="mc-card-head"><h2 id="nv-rep-h" className="mc-h2">{t('nvReporting')}</h2></div>
            {dash.error ? <p><NotAvailable>{NA}</NotAvailable></p> : dash.loading || switching ? <Skeleton h={80} />
              : reportingSources.length === 0 ? <p className="mc-muted">{t('nvNoData')}</p> : figureList(reportingSources)}
            <p className="mc-small mc-muted"><NotAvailable>{t('nvCompletenessNA')}</NotAvailable></p>
          </section>
        </div>
      )}

      {(canOutbreaks || canEmergencies) && (
        <section className="mc-card mw-gap" aria-labelledby="nv-out-h">
          <div className="mc-card-head"><h2 id="nv-out-h" className="mc-h2">{t('nvOutbreaksEmergencies')}</h2></div>
          <p className="mc-small mc-muted">{t('nvServerScope')}</p>
          <ul className="mw-kpis">
            {canOutbreaks && <Tile icon={<Siren size={20} aria-hidden="true" focusable="false" />} label={t('nvOutbreaksOpen')} value={<Count value={ob?.openIncidents} loading={outbreaks.loading} error={!!outbreaks.error || (!outbreaks.loading && !ob)} na={NA} />} to={ok('surveillanceOutbreaks') ? paths.area('surveillanceOutbreaks') : undefined} />}
            {canOutbreaks && <Tile icon={<AlertOctagon size={20} aria-hidden="true" focusable="false" />} label={t('nvOutbreakTasksOverdue')} value={<Count value={ob?.tasksOverdue} loading={outbreaks.loading} error={!!outbreaks.error || (!outbreaks.loading && !ob)} na={NA} />} to={ok('surveillanceOutbreaks') ? paths.area('surveillanceOutbreaks') : undefined} />}
            {canEmergencies && <Tile icon={<Globe size={20} aria-hidden="true" focusable="false" />} label={t('nvEmergenciesOpen')} value={<Count value={em?.open} loading={emergencies.loading} error={!!emergencies.error || (!emergencies.loading && !em)} na={NA} />} to={ok('emergenciesCoordination') ? paths.area('emergenciesCoordination') : undefined} />}
            {canEmergencies && <Tile icon={<AlertOctagon size={20} aria-hidden="true" focusable="false" />} label={t('nvEscalationsPending')} value={<Count value={em?.escalationsPending} loading={emergencies.loading} error={!!emergencies.error || (!emergencies.loading && !em)} na={NA} />} to={ok('emergenciesCoordination') ? paths.area('emergenciesCoordination') : undefined} />}
          </ul>
        </section>
      )}

      <section className="mc-card mw-gap" aria-labelledby="nv-prog-h">
        <div className="mc-card-head"><h2 id="nv-prog-h" className="mc-h2">{t('nvProgrammes')}</h2></div>
        {programmes.length === 0 ? <p className="mc-muted">{t('nvNoProgrammes')}</p> : (
          <ul className="hm-list">{programmes.map((a) => <li key={a.key}><div><strong>{t(`nav.${a.key}` as Key)}</strong><span className="mc-small mc-muted">{t(`desc.${a.key}` as Key)}</span></div><Link className="mc-btn" to={a.base}>{t('mwOpen')}</Link></li>)}</ul>
        )}
      </section>
    </div>
  );
}
