import { PrintButton } from '../print/PrintButton';
import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { BadgeCheck, Clock, RefreshCw, ShieldCheck } from 'lucide-react';
import { usePagedList } from '../components/usePagedList';
import { Banner, ErrorLine, Skeleton, StatusPill } from '../components/pattern/kit';
import type { Key } from '../i18n';
import { allowed, AREAS, paths, type AreaKey } from '../routes';
import { useSession } from '../session';
import './homes.css';

/**
 * Every maker-checker queue the app already has, read from the lists those pages already read. A source is read only when the server
 * grants this person the decide capability for it; the server still scopes every list and enforces who may decide.
 * The status words and proposer fields are the stored ones shown on each area's own page.
 */
interface Def { key: string; area: AreaKey; cap: string; path: string; pending: string; who: 'proposedBy' | 'requestedBy'; idKey: string; label: (r: Record<string, unknown>) => string }
const s = (v: unknown) => (typeof v === 'string' ? v : '');
const DEFS: Def[] = [
  { key: 'policy', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/policies', pending: 'PROPOSED', who: 'proposedBy', idKey: 'policyId', label: (r) => s(r.diseaseCode) },
  { key: 'threshold', area: 'surveillanceAlerts', cap: 'surveillance.alerts.decide', path: '/surveillance/alerts/thresholds', pending: 'PROPOSED', who: 'proposedBy', idKey: 'thresholdId', label: (r) => `${s(r.conditionCode)} ${s(r.versionLabel)}`.trim() },
  { key: 'protocol', area: 'surveillanceOutbreaks', cap: 'surveillance.outbreaks.protocols.decide', path: '/surveillance/outbreaks/protocols', pending: 'PROPOSED', who: 'proposedBy', idKey: 'protocolId', label: (r) => s(r.title) || s(r.protocolRef) },
  { key: 'template', area: 'notificationsAdmin', cap: 'administration.notifications.decide', path: '/administration/notifications/templates', pending: 'PROPOSED', who: 'proposedBy', idKey: 'templateId', label: (r) => s(r.templateKey) },
  { key: 'workflow', area: 'workflows', cap: 'administration.workflows.decide', path: '/administration/workflows/definitions', pending: 'PROPOSED', who: 'proposedBy', idKey: 'defId', label: (r) => s(r.workflowKey) },
  { key: 'form', area: 'forms', cap: 'administration.forms.decide', path: '/administration/forms/definitions', pending: 'PROPOSED', who: 'proposedBy', idKey: 'formId', label: (r) => s(r.formKey) },
  { key: 'grant', area: 'teamAccess', cap: 'team-access.decide', path: '/access/grants', pending: 'REQUESTED', who: 'requestedBy', idKey: 'grantId', label: (r) => `${s(r.subject)} · ${s(r.role)} · ${s(r.resourceScope)}` },
  { key: 'export', area: 'auditTrail', cap: 'audit-trail.export.decide', path: '/audit/exports', pending: 'REQUESTED', who: 'requestedBy', idKey: 'exportId', label: (r) => s(r.recipientRef) },
  { key: 'labLink', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/laboratory-links', pending: 'PROPOSED', who: 'proposedBy', idKey: 'linkId', label: (r) => `${s(r.testCode)} · ${s(r.conditionCode)}` },
  { key: 'ohRule', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/one-health/alert-rules', pending: 'PROPOSED', who: 'proposedBy', idKey: 'ruleId', label: (r) => `${s(r.signalType)} · ${s(r.conditionCode)}` },
];
export const APPROVAL_CAPS = DEFS.map((d) => d.cap);

/** The rule, in one place: a person never decides a request they made themselves. Compared case-insensitively on the stored requester. */
export function isOwnRequest(requester: unknown, subject: string | null): boolean {
  return !!subject && typeof requester === 'string' && requester.trim().toLowerCase() === subject.trim().toLowerCase();
}

function useSource(d: Def, can: (k: string) => boolean) {
  const list = usePagedList<Record<string, unknown>>(can(d.cap) ? d.path : null);
  const rows = Array.isArray(list.data) ? list.data.filter((r) => r && s(r.state) === d.pending) : [];
  return { def: d, enabled: can(d.cap), list, rows };
}

export function MyApprovals() {
  const { t, subject, can, capabilities } = useSession();
  useEffect(() => { document.title = `${t('nav.myApprovals')} · ${t('appName')}`; }, [t]);
  const sources = [useSource(DEFS[0], can), useSource(DEFS[1], can), useSource(DEFS[2], can), useSource(DEFS[3], can), useSource(DEFS[4], can), useSource(DEFS[5], can), useSource(DEFS[6], can), useSource(DEFS[7], can), useSource(DEFS[8], can), useSource(DEFS[9], can)];
  const active = sources.filter((x) => x.enabled);
  const loading = active.some((x) => x.list.loading);
  const failed = active.filter((x) => x.list.error);
  const refresh = () => active.forEach((x) => x.list.reload());
  const open = (key: AreaKey) => allowed(AREAS.find((a) => a.key === key)!, 'workspace', capabilities);

  type Item = { src: Def; id: string; label: string; own: boolean };
  const items: Item[] = active.flatMap((x) => x.rows.map((r) => ({ src: x.def, id: s(r[x.def.idKey]), label: x.def.label(r), own: isOwnRequest(r[x.def.who], subject) })));
  const mine = items.filter((i) => !i.own);
  const own = items.filter((i) => i.own);
  const capped = active.some((x) => x.list.hasMore);
  const typeName = (d: Def) => t(`apType.${d.key}` as Key);

  const row = (i: Item, ownRow: boolean) => (
    <li key={`${i.src.key}-${i.id}`}>
      <div><strong>{i.label || typeName(i.src)}</strong><span className="mc-small mc-muted">{typeName(i.src)} · {t(`nav.${i.src.area}` as Key)}</span></div>
      <span className="mw-act">
        <StatusPill tone={ownRow ? 'neutral' : 'warning'}>{ownRow ? t('apOwnPill') : t('apWaitingPill')}</StatusPill>
        {!ownRow && open(i.src.area) && <Link className="mc-btn mc-btn--navy" to={paths.area(i.src.area)}>{t('apReview')}</Link>}
      </span>
    </li>
  );

  return (
    <div className="mw">
      <header className="mw-head">
        <div><h1 id="page-title" tabIndex={-1} className="mc-h1">{t('nav.myApprovals')}</h1><p className="mc-muted mw-lead" title={t('desc.myApprovals')}>{t('desc.myApprovals')}</p></div>
        <div className="mw-tools"><PrintButton areaKey="myApprovals" className="mc-btn" /><button type="button" className="mc-btn" onClick={refresh}><RefreshCw size={16} aria-hidden="true" focusable="false" />{t('mwRefresh')}</button></div>
      </header>

      <div className="mc-card mw-gap hm-rule" role="note"><ShieldCheck size={24} aria-hidden="true" focusable="false" /><p><strong>{t('apRule')}</strong> {t('apRuleBody')}</p></div>

      {active.length === 0 && <p className="mc-muted mw-gap">{t('mwForbidden')}</p>}
      {failed.length > 0 && <div className="mw-gap">{active.length === failed.length ? <ErrorLine text={t('mwError')} retryLabel={t('retry')} onRetry={refresh} /> : <Banner tone="warning">{t('apPartial', { n: String(failed.length) })}</Banner>}</div>}

      {active.length > 0 && (
        <>
          <section className="mc-card mw-gap" aria-labelledby="ap-wait-h">
            <div className="mc-card-head"><h2 id="ap-wait-h" className="mc-h2">{t('apWaiting')}</h2>{!loading && <StatusPill tone={mine.length ? 'warning' : 'success'}>{mine.length}</StatusPill>}</div>
            {loading ? <Skeleton h={80} /> : mine.length === 0
              ? <div className="mc-empty"><BadgeCheck size={32} aria-hidden="true" focusable="false" /><p><strong>{failed.length === active.length ? t('mwNA') : t('apNone')}</strong></p></div>
              : <ul className="hm-list">{mine.map((i) => row(i, false))}</ul>}
            {capped && <p className="mc-small mc-muted">{t('apCapped')}</p>}
          </section>

          <section className="mc-card mw-gap" aria-labelledby="ap-own-h">
            <div className="mc-card-head"><h2 id="ap-own-h" className="mc-h2">{t('apOwn')}</h2>{!loading && <StatusPill tone="neutral">{own.length}</StatusPill>}</div>
            <p className="mc-small mc-muted"><Clock size={16} aria-hidden="true" focusable="false" /> {t('apOwnHelp')}</p>
            {loading ? <Skeleton h={56} /> : own.length === 0 ? <p className="mc-muted">{t('apOwnNone')}</p> : <ul className="hm-list">{own.map((i) => row(i, true))}</ul>}
          </section>

          <section className="mc-card mw-gap" aria-labelledby="ap-by-h">
            <div className="mc-card-head"><h2 id="ap-by-h" className="mc-h2">{t('apByArea')}</h2></div>
            <ul className="hm-list">{active.map((x) => (
              <li key={x.def.key}><div><strong>{typeName(x.def)}</strong><span className="mc-small mc-muted">{t(`nav.${x.def.area}` as Key)}</span></div>
                <span className="mw-act">{x.list.error ? <StatusPill tone="neutral">{t('mwNA')}</StatusPill> : x.list.loading ? <Skeleton w={48} h={24} /> : <StatusPill tone={x.rows.length ? 'warning' : 'success'}>{x.rows.length}</StatusPill>}
                  {open(x.def.area) && <Link className="mc-btn" to={paths.area(x.def.area)}>{t('mwOpen')}</Link>}</span></li>
            ))}</ul>
          </section>
        </>
      )}
    </div>
  );
}
