import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { BadgeCheck, Clock, RefreshCw, ShieldCheck } from 'lucide-react';
import { usePagedList } from '../components/usePagedList';
import { Banner, ErrorLine, Skeleton, StatusPill } from '../components/pattern/kit';
import { translate, type Key, type Lang } from '../i18n';
import { conditionText, dayRange, monthText, recipientText } from '../format';
import { label, ROLE_LABELS } from '../labels';
import { allowed, AREAS, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import { MoreRows } from '../components/AreaBoard';
import './homes.css';
import { About } from '../components/ui';

/**
 * Every maker-checker queue the app already has, read from the lists those pages already read. A source is read only when the server
 * grants this person the decide capability for it; the server still scopes every list and enforces who may decide.
 * The status words and proposer fields are the stored ones shown on each area's own page.
 */
interface Def { key: string; area: AreaKey; cap: string; path: string; pending: string; who: 'proposedBy' | 'requestedBy' | 'createdBy' | 'preparedBy' | 'generatedBy'; /** The request has a page of its own: Review opens it. */ record?: true; idKey: string; label: (r: Record<string, unknown>, lang: Lang) => string }
const s = (v: unknown) => (typeof v === 'string' ? v : '');
const DEFS: Def[] = [
  { key: 'policy', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/policies', pending: 'PROPOSED', who: 'proposedBy', idKey: 'policyId', label: (r, lang) => conditionText(s(r.diseaseCode), lang) },
  { key: 'threshold', area: 'surveillanceAlerts', cap: 'surveillance.alerts.decide', path: '/surveillance/alerts/thresholds', pending: 'PROPOSED', who: 'proposedBy', idKey: 'thresholdId', label: (r, lang) => `${conditionText(s(r.conditionCode), lang)} ${s(r.versionLabel)}`.trim() },
  { key: 'protocol', area: 'surveillanceOutbreaks', cap: 'surveillance.outbreaks.protocols.decide', path: '/surveillance/outbreaks/protocols', pending: 'PROPOSED', who: 'proposedBy', idKey: 'protocolId', label: (r) => s(r.title) || s(r.protocolRef) },
  { key: 'template', area: 'notificationsAdmin', cap: 'administration.notifications.decide', path: '/administration/notifications/templates', pending: 'PROPOSED', who: 'proposedBy', idKey: 'templateId', label: (r) => s(r.templateKey) },
  { key: 'workflow', area: 'workflows', cap: 'administration.workflows.decide', path: '/administration/workflows/definitions', pending: 'PROPOSED', who: 'proposedBy', idKey: 'defId', label: (r) => s(r.workflowKey) },
  { key: 'form', area: 'forms', cap: 'administration.forms.decide', path: '/administration/forms/definitions', pending: 'PROPOSED', who: 'proposedBy', idKey: 'formId', label: (r) => s(r.formKey) },
  { key: 'grant', area: 'teamAccess', cap: 'team-access.decide', path: '/access/grants?status=REQUESTED', pending: 'REQUESTED', who: 'requestedBy', idKey: 'grantId', label: (r, lang) => `${s(r.subject)} · ${label(ROLE_LABELS, s(r.role), lang)}` },
  { key: 'export', area: 'auditTrail', cap: 'audit-trail.export.decide', path: '/audit/exports', pending: 'REQUESTED', who: 'requestedBy', idKey: 'exportId', label: (r, lang) => recipientText(s(r.recipientRef), lang) },
  { key: 'labLink', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/laboratory-links', pending: 'PROPOSED', who: 'proposedBy', idKey: 'linkId', label: (r, lang) => `${s(r.testCode)} · ${conditionText(s(r.conditionCode), lang)}` },
  { key: 'ohRule', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/one-health/alert-rules', pending: 'PROPOSED', who: 'proposedBy', idKey: 'ruleId', label: (r, lang) => `${s(r.signalType)} · ${conditionText(s(r.conditionCode), lang)}` },
  { key: 'report', area: 'reportsFacility', cap: 'reports.facility.review', path: '/reports/government/submissions?status=VALIDATED', pending: 'VALIDATED', who: 'preparedBy', idKey: 'reportId', record: true, label: (r, lang) => `${monthText(s(r.period), lang)} · ${recipientText(s(r.recipientRef), lang)}` },
  { key: 'mapping', area: 'reportsFacility', cap: 'reports.facility.mappings.decide', path: '/reports/government/mappings', pending: 'PROPOSED', who: 'proposedBy', idKey: 'mappingId', label: (r) => s(r.versionLabel) },
  { key: 'orgUnit', area: 'reportsFacility', cap: 'reports.facility.mappings.decide', path: '/reports/government/org-units', pending: 'PROPOSED', who: 'proposedBy', idKey: 'mapId', label: (r) => s(r.externalOrgUnit) },
  { key: 'calendar', area: 'reportsFacilityPerformance', cap: 'reports.facility-performance.calendar.decide', path: '/reports/performance/calendar', pending: 'PROPOSED', who: 'proposedBy', idKey: 'ruleId', label: (r, lang) => monthText(s(r.firstPeriod), lang) },
  { key: 'figures', area: 'reportsExports', cap: 'reports.exports.decide', path: '/reports/exports', pending: 'DRAFT', who: 'createdBy', idKey: 'exportId', record: true, label: (r, lang) => `${monthText(s(r.period), lang)} · ${recipientText(s(r.recipientRef), lang)}` },
  { key: 'snapshot', area: 'dashboard', cap: 'dashboard.snapshot.review', path: '/dashboard/snapshots?status=DRAFT', pending: 'DRAFT', who: 'generatedBy', idKey: 'snapshotId', record: true, label: (r, lang) => { const x = r.selection as { from?: string; to?: string } | null; return [recipientText(s(r.recipientRef), lang), x?.from && (x.from === x.to ? monthText(x.from, lang) : `${monthText(x.from, lang)} – ${monthText(x.to, lang)}`)].filter(Boolean).join(' · '); } },
  { key: 'indicator', area: 'analyticsIndicators', cap: 'analytics.indicators.decide', path: '/analytics/indicators', pending: 'DRAFT', who: 'createdBy', idKey: 'indicatorId', record: true, label: (r) => s(r.name) },
  { key: 'population', area: 'analyticsPopulation', cap: 'analytics.population.decide', path: '/analytics/population', pending: 'PROPOSED', who: 'proposedBy', idKey: 'versionId', record: true, label: (r) => `${String(r.referenceYear ?? '')} · ${s(r.source)}` },
  { key: 'map', area: 'analyticsMaps', cap: 'analytics.maps.decide', path: '/analytics/maps', pending: 'DRAFT', who: 'createdBy', idKey: 'snapshotId', record: true, label: (r, lang) => `${conditionText(s(r.conditionCode), lang)} · ${dayRange(s(r.periodStart), s(r.periodEnd), lang)}` },
  { key: 'model', area: 'analyticsForecasting', cap: 'analytics.forecasting.decide', path: '/analytics/forecasting/models', pending: 'PROPOSED', who: 'proposedBy', idKey: 'modelId', record: true, label: (r, lang) => translate(lang, `fcind.${s(r.indicatorKey)}` as Key) },
  { key: 'study', area: 'analyticsResearch', cap: 'analytics.research.decide', path: '/analytics/research', pending: 'PROPOSED', who: 'proposedBy', idKey: 'requestId', record: true, label: (r) => s(r.title) },
];
export const APPROVAL_CAPS = DEFS.map((d) => d.cap);

/** The rule, in one place: a person never decides a request they made themselves. Compared case-insensitively on the stored requester. */
export function isOwnRequest(requester: unknown, subject: string | null): boolean {
  return !!subject && typeof requester === 'string' && requester.trim().toLowerCase() === subject.trim().toLowerCase();
}

function useSource(d: Def, can: (k: string) => boolean) {
  const list = usePagedList<Record<string, unknown>>(can(d.cap) ? d.path : null, 50);
  const rows = Array.isArray(list.data) ? list.data.filter((r) => r && s(r.state) === d.pending) : [];
  return { def: d, enabled: can(d.cap), list, rows };
}

export function MyApprovals() {
  const { t, lang, subject, can, capabilities } = useSession();
  useEffect(() => { document.title = `${t('nav.myApprovals')} · ${t('appName')}`; }, [t]);
  // The list of sources is a constant, so the hooks run in the same order every time.
  const sources = DEFS.map((d) => useSource(d, can)); // eslint-disable-line react-hooks/rules-of-hooks
  const active = sources.filter((x) => x.enabled);
  const loading = active.some((x) => x.list.loading);
  const failed = active.filter((x) => x.list.error);
  const refresh = () => active.forEach((x) => x.list.reload());
  const open = (key: AreaKey) => allowed(AREAS.find((a) => a.key === key)!, 'workspace', capabilities);

  type Item = { src: Def; id: string; label: string; own: boolean };
  const items: Item[] = active.flatMap((x) => x.rows.map((r) => ({ src: x.def, id: s(r[x.def.idKey]), label: x.def.label(r, lang), own: isOwnRequest(r[x.def.who], subject) })));
  const mine = items.filter((i) => !i.own);
  const own = items.filter((i) => i.own);
  const capped = active.some((x) => x.list.hasMore);
  const typeName = (d: Def) => t(`apType.${d.key}` as Key);

  const row = (i: Item, ownRow: boolean) => (
    <li key={`${i.src.key}-${i.id}`}>
      <div><strong>{i.label || typeName(i.src)}</strong><span className="mc-small mc-muted">{typeName(i.src)} · {t(`nav.${i.src.area}` as Key)}</span></div>
      <span className="mw-act">
        <StatusPill tone={ownRow ? 'neutral' : 'warning'}>{ownRow ? t('apOwnPill') : t('apWaitingPill')}</StatusPill>
        {!ownRow && open(i.src.area) && <Link className="mc-btn mc-btn--navy" to={i.src.record ? paths.record(i.src.area, i.id) : paths.area(i.src.area)}>{t('apReview')}</Link>}
      </span>
    </li>
  );

  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.myApprovals')}</h1><About text={t('desc.myApprovals')} /></div>
        <div className="mw-tools"><button type="button" className="mc-btn mw-icon-btn" onClick={refresh} aria-label={t('mwRefresh')} title={t('mwRefresh')}><RefreshCw size={20} aria-hidden="true" focusable="false" /></button></div>
      </header>

      {active.length === 0 && <p className="mc-muted mw-gap">{t('mwForbidden')}</p>}
      {failed.length > 0 && <div className="mw-gap">{active.length === failed.length ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={refresh} /> : <Banner tone="warning">{t('apPartial', { n: String(failed.length) })}</Banner>}</div>}

      {active.length > 0 && (
        <div className="mw-cols">
          <section className="mc-card" aria-labelledby="ap-wait-h">
            <div className="mc-card-head"><h2 id="ap-wait-h" className="mc-h2">{t('apWaiting')}</h2>{!loading && <StatusPill tone={mine.length ? 'warning' : 'success'}>{mine.length}</StatusPill>}</div>
            {loading && mine.length === 0 ? <Skeleton h={80} /> : mine.length === 0
              ? <div className="mc-empty"><BadgeCheck size={32} aria-hidden="true" focusable="false" /><p><strong>{failed.length === active.length ? t('mwNA') : t('apNone')}</strong></p></div>
              : <MoreRows rows={mine} step={15}>{(shown) => <ul className="hm-list">{shown.map((i) => row(i, false))}</ul>}</MoreRows>}
            {capped && <p className="mc-small mc-muted">{t('apCapped')}</p>}
          </section>

          <div className="mw-side-col">
          <section className="mc-card" aria-labelledby="ap-by-h">
            <div className="mc-card-head"><h2 id="ap-by-h" className="mc-h2">{t('apByArea')}</h2></div>
            <ul className="ap-kinds">{active.map((x) => {
              const body = <><span><strong>{typeName(x.def)}</strong><span className="mc-small mc-muted">{t(`nav.${x.def.area}` as Key)}</span></span>
                {x.list.error ? <StatusPill tone="neutral">{t('mwNA')}</StatusPill> : x.list.loading ? <Skeleton w={48} h={24} /> : x.rows.length ? <StatusPill tone="warning">{x.rows.length}{x.list.hasMore ? '+' : ''}</StatusPill> : <span className="mc-muted">0</span>}</>;
              return <li key={x.def.key}>{open(x.def.area) ? <Link to={paths.area(x.def.area)}>{body}</Link> : <div>{body}</div>}</li>;
            })}</ul>
          </section>
          <section className="mc-card" aria-labelledby="ap-own-h">
            <div className="mc-card-head"><h2 id="ap-own-h" className="mc-h2">{t('apOwn')}</h2>{!loading && <StatusPill tone="neutral">{own.length}</StatusPill>}</div>
            <p className="mc-small mc-muted"><Clock size={16} aria-hidden="true" focusable="false" /> {t('apOwnHelp')}</p>
            {loading ? <Skeleton h={56} /> : own.length === 0 ? <p className="mc-muted">{t('apOwnNone')}</p> : <MoreRows rows={own} step={5}>{(shown) => <ul className="hm-list">{shown.map((i) => row(i, true))}</ul>}</MoreRows>}
          </section>
          </div>
        </div>
      )}
      <p className="mc-small mc-muted mw-gap hm-rule" role="note"><ShieldCheck size={20} aria-hidden="true" focusable="false" /><span><strong>{t('apRule')}</strong> {t('apRuleBody')}</span></p>
    </div>
  );
}
