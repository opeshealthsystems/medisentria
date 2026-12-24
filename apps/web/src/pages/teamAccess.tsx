import { PeriodBar, usePeriod } from '../components/ReportPeriod';
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { oneOf } from '../hooks/useUrlFilters';
import { DataExport } from '../components/DataExport';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, barsOf } from '../components/OpsBoard';
import { personText } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { KNOWN_ROLES } from '../labels';
import { label, PURPOSE_LABELS, ROLE_LABELS, STATE_LABELS } from '../labels';
import { reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';

interface Grant { grantId: string; subject: string; role: string; resourceScope: string; purpose: string; validFrom: string; validTo: string; requestedBy: string; state: string }
interface Decision { state: string; actor: string; approvalRef: string | null; occurredAt: string }
interface GrantDetail { grant: Grant; requestedAt: string; decisions: Decision[] }
interface Report { expiringWithin30Days: Grant[]; deniedAccessesByReason: Record<string, number> }
const PURPOSES = ['foundation_administration', 'registry_management', 'terminology_management', 'audit_review', 'disease_surveillance', 'malaria_programme', 'immunisation_programme', 'government_reporting', 'facility_performance', 'national_dashboard', 'offline_operations', 'data_quality', 'communication', 'workflow_operations', 'form_collection', 'data_exchange', 'document_management', 'api_access', 'report_export', 'outbreak_detection', 'laboratory_surveillance', 'outbreak_response', 'programme_definitions', 'contact_tracing', 'national_indicators', 'emergency_coordination', 'population_denominators', 'vaccination_campaigns', 'cold_chain_monitoring', 'vaccine_safety', 'pharmacovigilance', 'research_evaluation', 'geospatial_analysis', 'patient_identity', 'workforce_registry', 'tenant_lifecycle', 'information_governance', 'ntd_programme', 'backup_recovery', 'localisation', 'mortality_surveillance', 'tb_programme', 'hiv_programme', 'system_monitoring', 'support_operations', 'subscription_licensing', 'forecasting', 'community_health', 'maternal_health', 'ncd_programme', 'one_health_surveillance', 'child_health_programme', 'antimicrobial_resistance', 'civil_registration', 'commodity_monitoring', 'prevention_campaigns', 'area_dashboard'];

const GRANT_STATES = ['REQUESTED', 'APPROVED', 'REJECTED', 'REVOKED', 'EXPIRED'] as const;
const ROLE_FILTER = { role: oneOf(KNOWN_ROLES) };

/** What a grant opens, in words: an approver must see this before deciding. */
export function scopeText(scope: string | undefined, t: (k: 'scopeTenant' | 'scopeFacility' | 'scopeArea', v?: Record<string, string>) => string): string {
  if (!scope) return '–';
  if (scope === 'tenant') return t('scopeTenant');
  if (scope.startsWith('facility:')) return t('scopeFacility', { ref: scope.slice('facility:'.length) });
  if (scope.startsWith('area:')) return t('scopeArea', { ref: scope.slice('area:'.length) });
  return scope;
}

export function TeamAccessWorkspace() {
  const { t, lang, can } = useSession();
  const filters = useListFilters(GRANT_STATES, ROLE_FILTER);
  const grants = usePagedList<Grant>(`/access/grants${filters.query}`, 15);
  const create = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ subject: '', role: 'auditor', purpose: 'audit_review', scope: 'tenant', from: '', to: '' });
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const requestId = key.forContent(f);
    const ok = await create.run(() => api('POST', '/access/grants', {
      requestId, subject: f.subject, role: f.role, resourceScope: f.scope.trim(), purpose: f.purpose,
      validFrom: new Date(f.from).toISOString(), validTo: new Date(f.to).toISOString(),
    }));
    if (ok !== undefined) key.done();
    grants.reload();
  };
  return (
    <Page areaKey="teamAccess" kind="workspace" title={t('nav.teamAccess')} description={t('desc.teamAccess')}>
      <ReportBoard<Report> areaKey="teamAccess" charts={(r) => {
        const roles: Record<string, number> = {};
        for (const g of r.expiringWithin30Days ?? []) roles[g.role] = (roles[g.role] ?? 0) + 1;
        return [{ title: t('opsExpiringByRole'), empty: t('opsNoExpiring'), rows: barsOf(roles, (k) => label(ROLE_LABELS, k, lang), () => 'wait') },
          { title: t('opsDeniedByReason'), empty: t('opsNoRefusals'), rows: barsOf(r.deniedAccessesByReason, (k) => reasonText(k, lang), () => 'act') }];
      }} />
      {can('team-access.read') && (
        <Section title={t('grants')}>
          <ListFilters filters={filters} statusText={(s) => label(STATE_LABELS, s, lang)} searchLabel={t('lfSearchAccount')} dateHint={t('lfDateRequested')}>
            <Field label={t('lfRole')}>{(id) => <select id={id} value={filters.v.role} onChange={(e) => filters.set({ role: e.target.value })}><option value="">{t('filterAll')}</option>{KNOWN_ROLES.map((r) => <option key={r} value={r}>{label(ROLE_LABELS, r, lang)}</option>)}</select>}</Field>
          </ListFilters>
          <Async load={grants}>{(list) => list.length === 0 && filters.active ? <p className="muted">{t('filterNoMatch')}</p> : (
          <Table caption={t('grants')} head={[t('grantSubject'), t('grantRole'), t('grantPurpose'), t('grantScope'), t('grantTo'), t('status'), t('actions')]}
            rows={list.map((g) => [<span key="p" title={g.subject}>{personText(g.subject)}</span>, label(ROLE_LABELS, g.role, lang), label(PURPOSE_LABELS, g.purpose, lang), scopeText(g.resourceScope, t), when(g.validTo, lang),
              <StatusBadge key="s" text={label(STATE_LABELS, g.state, lang)} tone={toneOf(g.state)} />,
              <Link key={g.grantId} className="btn small" to={paths.record('teamAccess', g.grantId)}>{t('openRecord')}</Link>])} paged />
          )}</Async>
          <Pager list={grants} count={grants.data?.length ?? 0} />
        </Section>
      )}
      {can('team-access.request') && (
        <Entry title={t('opsNewGrant')} open={!can('team-access.read')}>
          <Form busy={create.busy} submitLabel={t('grantRequest')} onSubmit={submit}>
            <Field label={t('grantSubject')}>{(id) => <input id={id} value={f.subject} onChange={set('subject')} required />}</Field>
            <Field label={t('grantRole')}>{(id) => <select id={id} value={f.role} onChange={set('role')}>{KNOWN_ROLES.map((r) => <option key={r} value={r}>{label(ROLE_LABELS, r, lang)}</option>)}</select>}</Field>
            <Field label={t('grantPurpose')}>{(id) => <select id={id} value={f.purpose} onChange={set('purpose')}>{PURPOSES.map((p) => <option key={p} value={p}>{label(PURPOSE_LABELS, p, lang)}</option>)}</select>}</Field>
            <Field label={t('grantScope')} hint={t('grantScopeHint')}>{(id) => <input id={id} value={f.scope} onChange={set('scope')} required pattern="tenant|facility:[0-9a-fA-F-]{36}|area:[A-Z0-9][A-Z0-9_.\-]{1,39}" />}</Field>
            <Field label={t('grantFrom')}>{(id) => <input id={id} type="datetime-local" value={f.from} onChange={set('from')} required />}</Field>
            <Field label={t('grantTo')}>{(id) => <input id={id} type="datetime-local" value={f.to} onChange={set('to')} required />}</Field>
          </Form>
          {create.status}
        </Entry>
      )}
    </Page>
  );
}

export function TeamAccessRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const decide = useAction();
  const [approval, setApproval] = useState('');
  const history = useLoad(() => (can('team-access.read') ? api<GrantDetail>('GET', `/access/grants/${encodeURIComponent(id ?? '')}`) : Promise.resolve(null)), [id]);
  const g = history.data?.grant;
  const act = async (decision: 'APPROVE' | 'REJECT' | 'REVOKE') => {
    await decide.run(() => api('POST', `/access/grants/${encodeURIComponent(id ?? '')}/decision`, { decision, approvalRef: approval }));
    history.reload();
  };
  return (
    <Page areaKey="teamAccess" kind="record" title={t('recordTitle', { area: t('nav.teamAccess') })} recordLabel={g?.subject}>
      <Async load={history}>{() => !g ? <p role="alert">{t('recordMissing')}</p> : null}</Async>
      {g && (
        <Section title={g.subject}>
          <dl className="facts across">
            <div><dt>{t('grantSubject')}</dt><dd>{g.subject}</dd></div><div><dt>{t('grantRole')}</dt><dd>{label(ROLE_LABELS, g.role, lang)}</dd></div>
            <div><dt>{t('grantScope')}</dt><dd>{scopeText(g.resourceScope, t)}</dd></div>
            <div><dt>{t('grantPurpose')}</dt><dd>{label(PURPOSE_LABELS, g.purpose, lang)}</dd></div><div><dt>{t('grantFrom')}</dt><dd>{when(g.validFrom, lang)}</dd></div><div><dt>{t('grantTo')}</dt><dd>{when(g.validTo, lang)}</dd></div>
            <div><dt>{t('requestedBy')}</dt><dd>{personText(g.requestedBy)}</dd></div><div><dt>{t('status')}</dt><dd><StatusBadge text={label(STATE_LABELS, g.state, lang)} tone={toneOf(g.state)} /></dd></div>
          </dl>
          {can('team-access.decide') && (g.state === 'REQUESTED' || g.state === 'APPROVED') && <>
            <Field label={t('grantApproval')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>
            {!approval && <p className="muted">{t('decisionNeedsRef')}</p>}
            <div className="row-actions">
              {g.state === 'REQUESTED' && <><button className="btn small" disabled={!approval || decide.busy} onClick={() => act('APPROVE')}>{t('approve')}</button>
                <ConfirmButton className="btn small" label={t('reject')} disabled={!approval || decide.busy} onConfirm={() => act('REJECT')} /></>}
              {g.state === 'APPROVED' && <ConfirmButton label={t('revoke')} disabled={!approval || decide.busy} onConfirm={() => act('REVOKE')} />}
            </div>
            {decide.status}
          </>}
        </Section>
      )}
      {g && history.data && (
        <Section title={t('grantHistory')}>
          <Table caption={t('grantHistory')} head={[t('when'), t('status'), t('grantApproval'), t('requestedBy')]}
            rows={[[when(history.data.requestedAt, lang), label(STATE_LABELS, 'REQUESTED', lang), '–', g.requestedBy],
              ...(history.data.decisions ?? []).map((d) => [when(d.occurredAt, lang), label(STATE_LABELS, d.state, lang), d.approvalRef ?? '–', personText(d.actor)])]} />
        </Section>
      )}
    </Page>
  );
}

export function TeamAccessReports() {
  const { t, lang, can } = useSession();
  const period = usePeriod();
  const report = useLoad(() => api<Report>('GET', `/access/report${period.query}`), [period.query]);
  return (
    <Page areaKey="teamAccess" kind="reports" title={t('reportsTitle', { area: t('nav.teamAccess') })}>
      <p className="muted">{t('sourceNote')}</p>
      <PeriodBar period={period} hint="repHintAccess" />
      <Async load={report}>{(r) => <>
        <Section title={t('deniedByReason')}><Table caption={t('deniedByReason')} head={[t('result'), t('sumCount')]} numeric={[1]} rows={Object.entries(r.deniedAccessesByReason ?? {}).map(([k, v]) => [reasonText(k, lang), String(v)])} /></Section>
        <Section title={t('expiring')}><Table caption={t('expiring')} head={[t('grantSubject'), t('grantRole'), t('grantScope'), t('grantTo')]}
          rows={(r.expiringWithin30Days ?? []).map((g) => [g.subject, label(ROLE_LABELS, g.role, lang), scopeText(g.resourceScope, t), when(g.validTo, lang)])} /></Section>
      </>}</Async>
      <DataExport kind="TEAM_ACCESS" canRequest={can('team-access.export')} canDecide={can('team-access.export')} selection={Object.fromEntries(Object.entries(period.v).filter(([, d]) => d))} />
    </Page>
  );
}
