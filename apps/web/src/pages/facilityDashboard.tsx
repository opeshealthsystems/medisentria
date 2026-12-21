import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { AlertOctagon, ArrowRight, Bell, CheckCircle2, Inbox, Lock, RefreshCw, Siren, Timer, HeartPulse } from 'lucide-react';
import { api } from '../api';
import { when } from '../components/ui';
import { Icon } from '../components/icons';
import { useLoad } from '../components/useLoad';
import { Banner, ErrorLine, NotAvailable, Skeleton, StatusPill, type Tone } from '../components/pattern/kit';
import type { Key } from '../i18n';
import { label, ROLE_LABELS } from '../labels';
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
const BIG = 3;
const SOON_DAYS = 90;
const DAY = 86_400_000;
const si = { size: 20, 'aria-hidden': true, focusable: false } as const;

function Card({ id, title, help, viewAll, children }: { id: string; title: string; help?: string; viewAll?: AreaKey; children: ReactNode }) {
  const { t, capabilities } = useSession();
  return (
    <section className="mc-card" aria-labelledby={id}>
      <div className="mc-card-head">
        <h2 id={id} className="mc-h2">{title}</h2>
        {viewAll && allowed(area(viewAll), 'workspace', capabilities) && <Link className="mc-btn" to={paths.area(viewAll)}>{t('fdViewAll')}: {t(`nav.${viewAll}` as Key)}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>}
      </div>
      {help && <p className="mc-small mc-muted fd-help">{help}</p>}
      {children}
    </section>
  );
}

/** One figure card in the pack's KPI style: coloured dot, small label, large tabular number. Missing is never shown as zero. */
function Kpi({ tone, icon, label: text, children, flag }: { tone: Tone; icon: ReactNode; label: string; children: ReactNode; flag?: string }) {
  return (
    <li>
      <div className="mc-card mw-kpi fd-kpi">
        <span className={`mw-dot mw-dot--${tone}`} aria-hidden="true">{icon}</span>
        <span className="mw-kpi-body"><span className="mc-small mc-muted">{text}</span><span className="mw-num">{children}</span>{flag && <span className="fd-flag">{flag}</span>}</span>
      </div>
    </li>
  );
}

export function FacilityDashboard() {
  const { t, lang, subject, roles, can, capabilities } = useSession();
  const canSurv = can('surveillance.overview.read');
  const canMaternal = can('programmes.maternal-health.report.read');
  const canStock = can('logistics.commodities.read');

  const surv = useLoad<SurvReport | null>(() => (canSurv ? api<SurvReport>('GET', '/surveillance/report') : Promise.resolve(null)), [canSurv]);
  const maternal = useLoad<MaternalReport | null>(() => (canMaternal ? api<MaternalReport>('GET', '/programmes/maternal-health/report') : Promise.resolve(null)), [canMaternal]);
  const stock = useLoad<PositionPage | null>(() => (canStock ? api<PositionPage>('GET', '/logistics/commodities/positions') : Promise.resolve(null)), [canStock]);
  const [loadedAt, setLoadedAt] = useState<Date>(() => new Date());
  const [busy, setBusy] = useState(false);
  const refresh = useCallback(() => { setBusy(true); surv.reload(); maternal.reload(); stock.reload(); }, [surv, maternal, stock]);
  const settled = [canSurv ? surv : null, canMaternal ? maternal : null, canStock ? stock : null].every((l) => !l || !l.loading);
  useEffect(() => {
    if (busy && settled) { setBusy(false); setLoadedAt(new Date()); }
  }, [busy, settled]);

  const failed = [canSurv && surv.error, canMaternal && maternal.error, canStock && stock.error].some(Boolean);
  const actions = ACTIONS.filter((k) => allowed(area(k), 'workspace', capabilities));
  const big = actions.slice(0, BIG);
  const rest = actions.slice(BIG);
  useEffect(() => { document.title = `${t('nav.facilityDashboard')} · ${t('appName')}`; }, [t]);

  const now = Date.now();
  const expiring = (stock.data?.items ?? [])
    .filter((p) => p.expiryDate)
    .map((p) => ({ ...p, days: Math.floor((Date.parse(p.expiryDate as string) - now) / DAY) }))
    .filter((p) => p.days <= SOON_DAYS)
    .sort((a, b) => a.days - b.days)
    .slice(0, 6);
  const watermark = stock.data?.sourceWatermark ?? null;

  const s = surv.data;
  const nothing = s && s.signalsPendingClassification === 0 && s.quarantined === 0 && s.notificationsAwaitingReceipt === 0 && s.notificationsOverdue === 0 && s.notificationsEscalated === 0;
  const roleText = roles.length ? roles.map((x) => label(ROLE_LABELS, x, lang)).join(', ') : t('noRoles');
  const dateText = new Date().toLocaleDateString(lang, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  const toNotif = allowed(area('surveillanceNotifications'), 'workspace', capabilities) ? paths.area('surveillanceNotifications') : undefined;
  const num = (v: number | undefined) => (v === undefined ? <Skeleton w={64} h={32} /> : <>{v}</>);

  return (
    <div className="mw fd">
      <nav aria-label={t('breadcrumb')} className="breadcrumbs">
        <ol><li><Link to={paths.home()}>{t('nav.overview')}</Link></li><li><span aria-current="page">{t('nav.facilityDashboard')}</span></li></ol>
      </nav>
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.facilityDashboard')}</h1><p className="mc-muted mw-lead">{t('desc.facilityDashboard')}</p></div>
        <div className="mw-tools">
          <span className="mc-small mc-muted" role="status">{busy ? t('mwRefreshing') : `${t('fdAsOf')}: ${when(loadedAt.toISOString(), lang)}`} · {t('fdSynthetic')}</span>
          <button type="button" className="mc-btn" onClick={refresh} disabled={busy}><RefreshCw size={16} aria-hidden="true" focusable="false" />{t('mwRefresh')}</button>
        </div>
      </header>

      {failed && <Banner tone="warning">{t('fdPartial')}</Banner>}

      <section className="mw-hero" aria-labelledby="fd-today">
        <h2 id="fd-today" className="sr-only">{t('fdToday')}</h2>
        <div className="mw-welcome">
          <p className="mc-small">{t('mwWelcome')}</p>
          <p className="mw-name">{subject}</p>
          <p className="mc-small mc-muted">{roleText} · {dateText}</p>
          <p className="mc-small mc-muted"><strong>{t('fdScope')}:</strong> {t('fdScopeValue')}</p>
        </div>
        {big.length === 0 ? <p className="mc-muted fd-noactions">{t('fdNoActions')}</p> : big.map((k, i) => (
          <Link key={k} className={`mc-btn${i === 0 ? ' mc-btn--navy' : ''} mw-big`} to={paths.area(k)}><Icon name={area(k).icon} />{t(`nav.${k}` as Key)}</Link>
        ))}
      </section>

      {s && s.notificationsOverdue > 0 && toNotif && (
        <div className="mc-alert mw-gap" role="alert">
          <AlertOctagon size={24} aria-hidden="true" focusable="false" />
          <div className="mc-alert-text"><strong>{s.notificationsOverdue === 1 ? t('mwAlertOne') : t('mwAlertMany', { n: s.notificationsOverdue })}</strong> <span>{t('mwAlertBody')}</span></div>
          <Link className="mc-btn mc-btn--danger" to={toNotif}>{t('mwAlertOpen')}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>
        </div>
      )}

      <div className="mw-cols mw-gap">
        <div className="mw-side-col">
          {canSurv && (
            <Card id="fd-attention" title={t('fdAttention')} help={t('fdAttentionHelp')} viewAll="surveillanceNotifications">
              {surv.error ? <ErrorLine text={surv.error} retryLabel={t('fdRetry')} onRetry={surv.reload} /> : surv.loading || !s ? <p className="mc-muted" role="status">{t('loading')}</p> : (
                <>
                  {nothing && <p className="mw-ok"><CheckCircle2 size={20} aria-hidden="true" focusable="false" />{t('fdNothingWaiting')}</p>}
                  <ul className="mw-kpis fd-kpis">
                    <Kpi tone="warning" icon={<Inbox {...si} />} label={t('fdSigPending')}>{num(s.signalsPendingClassification)}</Kpi>
                    <Kpi tone="warning" icon={<Timer {...si} />} label={t('fdQuarantined')}>{num(s.quarantined)}</Kpi>
                    <Kpi tone="info" icon={<Bell {...si} />} label={t('fdNotifAwaiting')}>{num(s.notificationsAwaitingReceipt)}</Kpi>
                    <Kpi tone="danger" icon={<AlertOctagon {...si} />} label={t('fdNotifOverdue')} flag={s.notificationsOverdue > 0 ? t('fdOverdueText') : undefined}>{num(s.notificationsOverdue)}</Kpi>
                    <Kpi tone="danger" icon={<Siren {...si} />} label={t('fdNotifEscalated')}>{num(s.notificationsEscalated)}</Kpi>
                    <Kpi tone="success" icon={<CheckCircle2 {...si} />} label={t('fdNotifOnTime')}>{num(s.notificationsAcknowledgedOnTime)}</Kpi>
                  </ul>
                </>)}
            </Card>
          )}

          {canStock && (
            <Card id="fd-stock" title={t('fdStock')} help={t('fdStockHelp')} viewAll="logisticsCommodities">
              {stock.error ? <ErrorLine text={stock.error} retryLabel={t('fdRetry')} onRetry={stock.reload} /> : stock.loading || !stock.data ? <p className="mc-muted" role="status">{t('loading')}</p> : (stock.data.items ?? []).length === 0 ? <p className="mc-muted">{t('fdNoStock')}</p> : (
                <>
                  <p className="mc-small mc-muted">{t('cmdWatermark')}: {watermark ? when(watermark, lang) : t('cmdNoData')}</p>
                  <ul className="fd-ledger">{expiring.map((p) => (
                    <li key={p.snapshotId} className={p.days < 0 ? 'is-urgent' : undefined}>
                      <span className="fd-product">{p.productCode}</span>
                      <span className="fd-detail">{t('fdLot', { lot: p.lotRef })} · {p.quantity} {p.unit} · {t('fdExpires', { date: new Date(p.expiryDate as string).toLocaleDateString(lang) })}</span>
                      <span className="fd-status"><StatusPill tone={p.days < 0 ? 'danger' : 'warning'}>{p.days < 0 ? t('fdExpired') : t('fdExpiresSoon')}</StatusPill></span>
                    </li>))}
                  </ul>
                </>)}
            </Card>
          )}
        </div>

        <div className="mw-side-col">
          {canMaternal && (
            <Card id="fd-programmes" title={`${t('fdProgrammes')}: ${t('fdMaternal')}`} viewAll="programmesMaternal">
              {maternal.error ? <ErrorLine text={maternal.error} retryLabel={t('fdRetry')} onRetry={maternal.reload} /> : maternal.loading || !maternal.data ? <p className="mc-muted" role="status">{t('loading')}</p> : (maternal.data.indicators ?? []).length === 0 ? <p className="mc-muted">{t('fdNoIndicators')}</p> : (
                <>
                  <ul className="mw-kpis fd-kpis">{maternal.data.indicators.map((c) => (
                    <Kpi key={c.indicator} tone="info" icon={<HeartPulse {...si} />} label={t(`mni.${c.indicator}` as Key)}>
                      {c.suppressed ? <span className="fd-withheld"><Lock size={16} aria-hidden="true" focusable="false" />{t('mnRepWithheld')}</span> : c.value === null ? <NotAvailable>{t('fdNA')}</NotAvailable> : c.value}
                    </Kpi>))}
                  </ul>
                  <p className="mc-small mc-muted fd-caption">{t('fdDefVersion')}: {maternal.data.definitionVersion ?? t('fdNA')} · {t('fdUnverified')}: {maternal.data.unverifiedEvents}</p>
                </>)}
            </Card>
          )}

          {rest.length > 0 && (
            <section className="mc-card" aria-labelledby="fd-more-h">
              <div className="mc-card-head"><h2 id="fd-more-h" className="mc-h2">{t('fdMorePlaces')}</h2></div>
              <ul className="mw-att">{rest.map((k) => (
                <li key={k}><Link className="fd-link" to={paths.area(k)}><Icon name={area(k).icon} />{t(`nav.${k}` as Key)}<ArrowRight size={16} aria-hidden="true" focusable="false" /></Link></li>
              ))}</ul>
            </section>
          )}

          <Card id="fd-reporting" title={t('fdReporting')}>
            <Banner tone="info"><strong>{t('fdReportingNA')}</strong><br />{t('fdReportingWhy')}</Banner>
          </Card>
        </div>
      </div>
    </div>
  );
}
