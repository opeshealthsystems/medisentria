import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, ArrowRight, Clock, Info, Lock, XCircle } from 'lucide-react';
import { api } from '../api';
import { when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import type { Key } from '../i18n';
import { allowed, area, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import './facilityDashboard.css';

/** Shapes of the existing server replies. Every call below is limited by the server to the facilities this person is granted; nothing here is filtered or computed from wider data in the browser. */
interface SurvReport { signalsPendingClassification: number; quarantined: number; classified: number; notificationsAcknowledgedOnTime: number; notificationsAwaitingReceipt: number; notificationsOverdue: number; notificationsEscalated: number }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface MaternalReport { definitionVersion: string | null; indicators: Cell[]; unverifiedEvents: number }
interface Position { snapshotId: string; productCode: string; lotRef: string; quantity: number; unit: string; expiryDate: string | null; observedAt: string }
interface PositionPage { items: Position[]; sourceWatermark: string | null }

/** Quick actions: existing areas the registry says the person may open. The target page and the server check again. */
const ACTIONS: AreaKey[] = ['surveillanceCases', 'surveillanceNotifications', 'logisticsCommodities', 'programmesMaternal', 'programmesHiv', 'programmesTuberculosis', 'programmesNcd', 'programmesNtd'];
const SOON_DAYS = 90;
const DAY = 86_400_000;

/** A fine double helix drawn as linework: decorative only, hidden from assistive technology and from phones. */
function Helix() {
  const W = 360, H = 120, mid = H / 2, amp = 40, turns = 2.5;
  const pts = (sign: number) => Array.from({ length: 121 }, (_, i) => { const x = (i / 120) * W; return `${x.toFixed(1)},${(mid + sign * amp * Math.sin((i / 120) * turns * 2 * Math.PI)).toFixed(1)}`; }).join(' ');
  const rungs = Array.from({ length: 28 }, (_, i) => { const x = ((i + 0.5) / 28) * W; const y = amp * Math.sin(((i + 0.5) / 28) * turns * 2 * Math.PI); return <line key={i} x1={x} y1={mid - y} x2={x} y2={mid + y} />; });
  return (
    <svg className="fd-helix" viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="xMidYMid meet" aria-hidden="true" focusable="false">
      <g className="fd-helix-rungs">{rungs}</g>
      <polyline className="fd-helix-a" points={pts(1)} /><polyline className="fd-helix-b" points={pts(-1)} />
    </svg>
  );
}

function Unavailable() {
  const { t } = useSession();
  return <span className="fd-na" title={t('fdNAWhy')}>{t('fdNA')}</span>;
}

function Section({ id, title, fig, help, children, viewAll }: { id: string; title: string; fig?: number; help?: string; children: ReactNode; viewAll?: AreaKey }) {
  const { t, capabilities } = useSession();
  return (
    <section className="fd-section" aria-labelledby={id}>
      <header className="fd-section-head">
        {fig !== undefined && <p className="fd-fig">{t('fdFig', { n: String(fig).padStart(2, '0') })}</p>}
        <h2 id={id}>{title}</h2>
        {help && <p className="fd-help">{help}</p>}
      </header>
      {children}
      {viewAll && allowed(area(viewAll), 'workspace', capabilities) && <p className="fd-more"><Link to={paths.area(viewAll)}>{t('fdViewAll')}: {t(`nav.${viewAll}` as Key)} <ArrowRight size={16} aria-hidden="true" focusable="false" /></Link></p>}
    </section>
  );
}

function Figure({ label, value, alert }: { label: string; value: ReactNode; alert?: string }) {
  return (
    <div className={`fd-cell${alert ? ' is-alert' : ''}`}>
      <dt className="fd-label">{label}</dt>
      <dd className="fd-num">{value}</dd>
      {alert && <dd className="fd-flag"><AlertTriangle size={16} aria-hidden="true" focusable="false" /> {alert}</dd>}
    </div>
  );
}

/** When a load last delivered data: shown as "data as of". */
function useLoadedAt(data: unknown): Date | null {
  const [at, setAt] = useState<Date | null>(null);
  useEffect(() => { if (data) setAt(new Date()); }, [data]);
  return at;
}

export function FacilityDashboard() {
  const { t, lang, can, capabilities } = useSession();
  const canSurv = can('surveillance.overview.read');
  const canMaternal = can('programmes.maternal-health.report.read');
  const canStock = can('logistics.commodities.read');

  const surv = useLoad<SurvReport | null>(() => (canSurv ? api<SurvReport>('GET', '/surveillance/report') : Promise.resolve(null)), [canSurv]);
  const maternal = useLoad<MaternalReport | null>(() => (canMaternal ? api<MaternalReport>('GET', '/programmes/maternal-health/report') : Promise.resolve(null)), [canMaternal]);
  const stock = useLoad<PositionPage | null>(() => (canStock ? api<PositionPage>('GET', '/logistics/commodities/positions') : Promise.resolve(null)), [canStock]);
  const survAt = useLoadedAt(surv.data);
  const failed = [canSurv && surv.error, canMaternal && maternal.error, canStock && stock.error].some(Boolean);
  const actions = ACTIONS.filter((k) => allowed(area(k), 'workspace', capabilities));
  useEffect(() => { document.title = `${t('nav.facilityDashboard')} · ${t('appName')}`; }, [t]);

  const now = Date.now();
  const expiring = (stock.data?.items ?? [])
    .filter((p) => p.expiryDate)
    .map((p) => ({ ...p, days: Math.floor((Date.parse(p.expiryDate as string) - now) / DAY) }))
    .filter((p) => p.days <= SOON_DAYS)
    .sort((a, b) => a.days - b.days)
    .slice(0, 6);
  const watermark = stock.data?.sourceWatermark ?? null;

  const retry = (load: { error: string | null; reload: () => void }) => (
    <div role="alert" className="notice error">{load.error} <button className="btn small" onClick={load.reload}>{t('fdRetry')}</button></div>
  );
  const s = surv.data;
  const nothing = s && s.signalsPendingClassification === 0 && s.quarantined === 0 && s.notificationsAwaitingReceipt === 0 && s.notificationsOverdue === 0 && s.notificationsEscalated === 0;
  let fig = 0;

  return (
    <>
      <nav aria-label={t('breadcrumb')} className="breadcrumbs">
        <ol><li><Link to={paths.home()}>{t('nav.overview')}</Link></li><li><span aria-current="page">{t('nav.facilityDashboard')}</span></li></ol>
      </nav>
      <div className="fd">
        <header className="fd-mast">
          <Helix />
          <div className="fd-mast-text">
            <p className="fd-mono">{t('fdAsOf')}: {survAt ? when(survAt.toISOString(), lang) : t('fdNA')}</p>
            <h1 id="page-title" tabIndex={-1}>{t('nav.facilityDashboard')}</h1>
            <p className="fd-scope"><strong>{t('fdScope')}:</strong> {t('fdScopeValue')}</p>
            <p className="fd-lead">{t('desc.facilityDashboard')}</p>
            <p className="fd-tags"><span className="fd-tag">{t('fdSynthetic')}</span></p>
          </div>
        </header>

        <div className="fd-body">
          {failed && <div className="notice warning" role="status">{t('fdPartial')}</div>}

          <Section id="fd-today" title={t('fdToday')} help={t('fdTodayHelp')}>
            {actions.length === 0 ? <p className="fd-muted">{t('fdNoActions')}</p> : (
              <ol className="fd-actions">{actions.map((k, i) => (
                <li key={k}><Link to={paths.area(k)}><span className="fd-index">{String(i + 1).padStart(2, '0')}</span><span className="fd-action-name">{t(`nav.${k}` as Key)}</span><ArrowRight size={20} aria-hidden="true" focusable="false" /></Link></li>
              ))}</ol>)}
          </Section>

          {canSurv && (
            <Section id="fd-attention" fig={++fig} title={t('fdAttention')} help={t('fdAttentionHelp')} viewAll="surveillanceNotifications">
              {surv.error ? retry(surv) : surv.loading || !s ? <p className="fd-muted" role="status">{t('loading')}</p> : (
                <>
                  {nothing && <p className="fd-muted">{t('fdNothingWaiting')}</p>}
                  <dl className="fd-grid">
                    <Figure label={t('fdSigPending')} value={s.signalsPendingClassification} />
                    <Figure label={t('fdQuarantined')} value={s.quarantined} />
                    <Figure label={t('fdNotifAwaiting')} value={s.notificationsAwaitingReceipt} />
                    <Figure label={t('fdNotifOverdue')} value={s.notificationsOverdue} alert={s.notificationsOverdue > 0 ? t('fdOverdueText') : undefined} />
                    <Figure label={t('fdNotifEscalated')} value={s.notificationsEscalated} />
                    <Figure label={t('fdNotifOnTime')} value={s.notificationsAcknowledgedOnTime} />
                  </dl>
                </>)}
            </Section>
          )}

          {canMaternal && (
            <Section id="fd-programmes" fig={++fig} title={`${t('fdProgrammes')}: ${t('fdMaternal')}`} viewAll="programmesMaternal">
              {maternal.error ? retry(maternal) : maternal.loading || !maternal.data ? <p className="fd-muted" role="status">{t('loading')}</p> : (maternal.data.indicators ?? []).length === 0 ? <p className="fd-muted">{t('fdNoIndicators')}</p> : (
                <>
                  <dl className="fd-grid">{maternal.data.indicators.map((c) => (
                    <Figure key={c.indicator} label={t(`mni.${c.indicator}` as Key)}
                      value={c.suppressed ? <span className="fd-withheld"><Lock size={16} aria-hidden="true" focusable="false" /> {t('mnRepWithheld')}</span> : c.value === null ? <Unavailable /> : c.value} />
                  ))}</dl>
                  <p className="fd-mono fd-caption">{t('fdDefVersion')}: {maternal.data.definitionVersion ?? t('fdNA')} · {t('fdUnverified')}: {maternal.data.unverifiedEvents}</p>
                </>)}
            </Section>
          )}

          {canStock && (
            <Section id="fd-stock" fig={++fig} title={t('fdStock')} help={t('fdStockHelp')} viewAll="logisticsCommodities">
              {stock.error ? retry(stock) : stock.loading || !stock.data ? <p className="fd-muted" role="status">{t('loading')}</p> : (stock.data.items ?? []).length === 0 ? <p className="fd-muted">{t('fdNoStock')}</p> : (
                <>
                  <p className="fd-mono fd-caption">{t('cmdWatermark')}: {watermark ? when(watermark, lang) : t('cmdNoData')}</p>
                  <ul className="fd-ledger">{expiring.map((p) => (
                    <li key={p.snapshotId}>
                      <span className="fd-product">{p.productCode}</span>
                      <span className="fd-detail">{t('fdLot', { lot: p.lotRef })} · {p.quantity} {p.unit} · {t('fdExpires', { date: new Date(p.expiryDate as string).toLocaleDateString(lang) })}</span>
                      <span className="fd-status">{p.days < 0 ? <XCircle size={16} aria-hidden="true" focusable="false" /> : <Clock size={16} aria-hidden="true" focusable="false" />} {p.days < 0 ? t('fdExpired') : t('fdExpiresSoon')}</span>
                    </li>))}
                  </ul>
                </>)}
            </Section>
          )}

          <Section id="fd-reporting" title={t('fdReporting')}>
            <div className="fd-note"><Info size={20} aria-hidden="true" focusable="false" /><div><p><strong>{t('fdReportingNA')}</strong></p><p className="fd-muted">{t('fdReportingWhy')}</p></div></div>
          </Section>
        </div>
      </div>
    </>
  );
}
