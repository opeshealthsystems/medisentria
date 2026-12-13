import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, Clock, Hospital, PackageCheck, Stethoscope } from 'lucide-react';
import { api } from '../api';
import { Page } from '../components/Page';
import { Icon } from '../components/icons';
import { StatusBadge, when } from '../components/ui';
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

function Unavailable() {
  const { t } = useSession();
  return <span className="fd-na" title={t('fdNAWhy')}>{t('fdNA')}</span>;
}

function Panel({ id, title, icon, help, children, viewAll }: { id: string; title: string; icon: ReactNode; help?: string; children: ReactNode; viewAll?: AreaKey }) {
  const { t, capabilities } = useSession();
  return (
    <section className="fd-panel" aria-labelledby={id}>
      <h2 id={id}>{icon}<span>{title}</span></h2>
      {help && <p className="fd-help muted">{help}</p>}
      {children}
      {viewAll && allowed(area(viewAll), 'workspace', capabilities) && <p className="fd-more"><Link to={paths.area(viewAll)}>{t('fdViewAll')}: {t(`nav.${viewAll}` as Key)}</Link></p>}
    </section>
  );
}

function Figure({ label, value, alert }: { label: string; value: ReactNode; alert?: string }) {
  return <div className="fd-kpi"><dt>{label}</dt><dd className="fd-figure">{value}</dd>{alert && <dd className="fd-alert"><AlertTriangle size={16} aria-hidden="true" focusable="false" /> {alert}</dd>}</div>;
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

  return (
    <Page areaKey="facilityDashboard" kind="workspace" title={t('nav.facilityDashboard')} description={t('desc.facilityDashboard')}>
      <header className="fd-head">
        <span className="fd-mark"><Hospital size={24} aria-hidden="true" focusable="false" /></span>
        <p className="fd-context">
          <span><strong>{t('fdScope')}:</strong> {t('fdScopeValue')}</span>
          <span><strong>{t('fdAsOf')}:</strong> {survAt ? when(survAt.toISOString(), lang) : t('fdNA')}</span>
          <StatusBadge text={t('fdSynthetic')} tone="info" />
        </p>
      </header>
      {failed && <div className="notice warning" role="status">{t('fdPartial')}</div>}

      <Panel id="fd-today" title={t('fdToday')} icon={<Clock size={20} aria-hidden="true" focusable="false" />} help={t('fdTodayHelp')}>
        {actions.length === 0 ? <p className="muted">{t('fdNoActions')}</p> : (
          <ul className="fd-actions">{actions.map((k) => <li key={k}><Link className="fd-action" to={paths.area(k)}><Icon name={area(k).icon} /><span>{t(`nav.${k}` as Key)}</span></Link></li>)}</ul>)}
      </Panel>

      {canSurv && (
        <Panel id="fd-attention" title={t('fdAttention')} icon={<AlertTriangle size={20} aria-hidden="true" focusable="false" />} help={t('fdAttentionHelp')} viewAll="surveillanceNotifications">
          {surv.error ? retry(surv) : surv.loading || !s ? <p className="muted" role="status">{t('loading')}</p> : (
            <>
              {nothing && <p className="muted">{t('fdNothingWaiting')}</p>}
              <dl className="fd-kpis">
                <Figure label={t('fdSigPending')} value={s.signalsPendingClassification} />
                <Figure label={t('fdQuarantined')} value={s.quarantined} />
                <Figure label={t('fdNotifAwaiting')} value={s.notificationsAwaitingReceipt} />
                <Figure label={t('fdNotifOverdue')} value={s.notificationsOverdue} alert={s.notificationsOverdue > 0 ? t('fdOverdueText') : undefined} />
                <Figure label={t('fdNotifEscalated')} value={s.notificationsEscalated} />
                <Figure label={t('fdNotifOnTime')} value={s.notificationsAcknowledgedOnTime} />
              </dl>
            </>)}
        </Panel>
      )}

      {canMaternal && (
        <Panel id="fd-programmes" title={`${t('fdProgrammes')}: ${t('fdMaternal')}`} icon={<Stethoscope size={20} aria-hidden="true" focusable="false" />} viewAll="programmesMaternal">
          {maternal.error ? retry(maternal) : maternal.loading || !maternal.data ? <p className="muted" role="status">{t('loading')}</p> : (maternal.data.indicators ?? []).length === 0 ? <p className="muted">{t('fdNoIndicators')}</p> : (
            <>
              <dl className="fd-kpis">{maternal.data.indicators.map((c) => (
                <Figure key={c.indicator} label={t(`mni.${c.indicator}` as Key)} value={c.suppressed ? <span className="fd-na">{t('mnRepWithheld')}</span> : c.value === null ? <Unavailable /> : c.value} />
              ))}</dl>
              <p className="muted fd-small">{t('fdDefVersion')}: {maternal.data.definitionVersion ?? t('fdNA')} · {t('fdUnverified')}: {maternal.data.unverifiedEvents}</p>
            </>)}
        </Panel>
      )}

      {canStock && (
        <Panel id="fd-stock" title={t('fdStock')} icon={<PackageCheck size={20} aria-hidden="true" focusable="false" />} help={t('fdStockHelp')} viewAll="logisticsCommodities">
          {stock.error ? retry(stock) : stock.loading || !stock.data ? <p className="muted" role="status">{t('loading')}</p> : (stock.data.items ?? []).length === 0 ? <p className="muted">{t('fdNoStock')}</p> : (
            <>
              <p className="muted fd-small">{t('cmdWatermark')}: {watermark ? when(watermark, lang) : t('cmdNoData')}</p>
              <ul className="fd-list">{expiring.map((p) => (
                <li key={p.snapshotId}>
                  <StatusBadge text={p.days < 0 ? t('fdExpired') : t('fdExpiresSoon')} tone={p.days < 0 ? 'danger' : 'warning'} />
                  <span><strong>{p.productCode}</strong> · {t('fdLot', { lot: p.lotRef })} · {p.quantity} {p.unit} · {t('fdExpires', { date: new Date(p.expiryDate as string).toLocaleDateString(lang) })}</span>
                </li>))}
              </ul>
            </>)}
        </Panel>
      )}

      <Panel id="fd-reporting" title={t('fdReporting')} icon={<Clock size={20} aria-hidden="true" focusable="false" />}>
        <p><strong>{t('fdReportingNA')}</strong></p>
        <p className="muted fd-small">{t('fdReportingWhy')}</p>
      </Panel>
    </Page>
  );
}
