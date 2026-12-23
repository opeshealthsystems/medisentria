import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote, Mono } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Ev { state: string; evidenceRef: string | null; secondaryRef: string | null; reasonCode: string | null; approvedEntitlements: string[] | null; actor: string; at: string }
interface Tenancy {
  requestId: string; organisationRef: string; registrationRef: string; tenantId: string; controllerRef: string; requestedEntitlements: string[]; productEntitlements: string[];
  status: string; requestedBy: string; verifiedBy: string | null; approvedBy: string | null; continuityRef: string | null; timeline: Ev[]; createdAt: string;
}
interface Rep { tenancies: number; requested: number; verified: number; active: number; suspended: number; suspendedWithContinuity: number; offboarded: number; rejected: number; meanHoursRequestToActive: number | null; awaitingDecision: number; sourceWatermark: string | null }

const O = '/administration/organisations';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const STATUSES = ['REQUESTED', 'VERIFIED', 'ACTIVE', 'SUSPENDED', 'OFFBOARDED', 'REJECTED'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'ACTIVE' ? 'success' : s === 'SUSPENDED' ? 'warning' : s === 'REJECTED' || s === 'OFFBOARDED' ? 'neutral' : 'info') as 'success' | 'warning' | 'neutral' | 'info';
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`tls.${s}` as Key)} tone={tone(s)} />; }
const scopes = (v: string) => v.split(/[\s,]+/).map((x) => x.trim()).filter(Boolean);

function RequestForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [f, setF] = useState({ organisationRef: '', registrationRef: '', tenantId: '', controllerRef: '', scopes: '' });
  const go = async () => {
    const body = { organisationRef: f.organisationRef, registrationRef: f.registrationRef, tenantId: f.tenantId, controllerRef: f.controllerRef, productEntitlements: scopes(f.scopes) };
    const v = await act.run(() => api<Tenancy>('POST', `${O}/tenancies`, { requestId: key.forContent(body), ...body }));
    if (v) { key.done(); onDone(v.requestId); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('tlRequestDo')} onSubmit={go}>
      <Field label={t('tlOrganisation')}>{(id) => <input id={id} value={f.organisationRef} onChange={(e) => setF({ ...f, organisationRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('tlRegistration')}>{(id) => <input id={id} value={f.registrationRef} onChange={(e) => setF({ ...f, registrationRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('tlTenant')}>{(id) => <input id={id} value={f.tenantId} onChange={(e) => setF({ ...f, tenantId: e.target.value })} required pattern="[0-9a-fA-F\-]{36}" />}</Field>
      <Field label={t('tlController')}>{(id) => <input id={id} value={f.controllerRef} onChange={(e) => setF({ ...f, controllerRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('tlScopes')} hint={t('tlScopesHint')}>{(id) => <input id={id} value={f.scopes} onChange={(e) => setF({ ...f, scopes: e.target.value })} required />}</Field>
      {act.status}
    </Form>
  );
}
const FILTERS = { status: oneOf(STATUSES) };

export function OrganisationsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const [{ status }, setFilters] = useUrlFilters(FILTERS);
  const setStatus = (v: string) => setFilters({ status: v });
  const [search, setSearch] = useState('');
  const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(search ? { search } : {}) }).toString();
  const list = usePagedList<Tenancy>(`${O}/tenancies${qs ? `?${qs}` : ''}`, 15);
  return (
    <Page areaKey="organisations" kind="workspace" title={t('nav.organisations')} description={t('desc.organisations')}>
      <ReportBoard<Rep> areaKey="organisations" charts={(r) => [{ title: t('opsOrgsByState'), rows: [
        { label: t('tls.REQUESTED'), value: r.requested, tone: 'wait' }, { label: t('tls.VERIFIED'), value: r.verified, tone: 'wait' }, { label: t('tls.ACTIVE'), value: r.active, tone: 'ok' },
        { label: t('tls.SUSPENDED'), value: r.suspended, tone: 'act' }, { label: t('tls.OFFBOARDED'), value: r.offboarded }, { label: t('tls.REJECTED'), value: r.rejected }], note: r.meanHoursRequestToActive === null ? undefined : `${t('tlRepLatency')}: ${r.meanHoursRequestToActive} h` }]} />
      <Section title={t('tlList')}>
        <FilterBar>
          <Field label={t('tlStatus')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}><option value="">{t('tlAll')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`tls.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('tlSearch')}>{(id) => <input id={id} type="search" value={search} onChange={(e) => setSearch(e.target.value)} maxLength={200} />}</Field>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('tlNone')}</p> : (
          <Table paged caption={t('tlList')} head={[t('tlOrganisation'), t('tlRegistration'), t('tlStatus'), t('tlGranted'), t('actions')]}
            rows={rows.map((x) => [readable(x.organisationRef), x.registrationRef, <Stage key="s" s={x.status} />, (x.productEntitlements ?? []).map(readable).join(', ') || '—', <Link key={x.requestId} className="btn small" to={paths.record('organisations', x.requestId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('administration.organisations.request') && <Entry title={t('tlRequestTitle')}><RequestForm onDone={(id) => nav(paths.record('organisations', id))} /></Entry>}
      <PageNote>{t('tlNote')}</PageNote>
    </Page>
  );
}

export function OrganisationsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<Tenancy>('GET', `${O}/tenancies/${rid}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Tenancy | null>(null);
  const [verify, setVerify] = useState({ authorityRef: '', legalEntityRef: '' });
  const [approval, setApproval] = useState({ approvalRef: '', scopes: '' });
  const [reason, setReason] = useState({ reasonCode: '', continuityRef: '' });
  const [amend, setAmend] = useState({ scopes: '', continuityRef: '' });
  const [off, setOff] = useState({ exportRef: '', revocationRef: '' });
  const v = cur ?? rec.data;
  const send = async (path: string, body: unknown, after?: () => void) => { const r = await step.run(() => api<Tenancy>('POST', `${O}/tenancies/${rid}/${path}`, body)); if (r) { setCur(r); after?.(); } };
  const admin = can('administration.organisations.administer');
  return (
    <Page areaKey="organisations" kind="record" title={t('recordTitle', { area: t('nav.organisations') })} recordLabel={v ? v.organisationRef : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={readable(v.organisationRef)}>
          {v.status === 'SUSPENDED' && <Notice kind="warning" role="status">{v.continuityRef ? t('tlSuspendedContinuity', { ref: v.continuityRef }) : t('tlSuspendedNoWrites')}</Notice>}
          <dl className="facts across">
            <div><dt>{t('tlStatus')}</dt><dd><Stage s={v.status} /></dd></div>
            <div><dt>{t('tlRegistration')}</dt><dd>{v.registrationRef}</dd></div>
            <div><dt>{t('tlTenant')}</dt><dd><Mono>{v.tenantId ?? '—'}</Mono></dd></div>
            <div><dt>{t('tlController')}</dt><dd>{readable(v.controllerRef)}</dd></div>
            <div><dt>{t('tlRequested')}</dt><dd>{(v.requestedEntitlements ?? []).map(readable).join(', ')}</dd></div>
            <div><dt>{t('tlGranted')}</dt><dd>{(v.productEntitlements ?? []).map(readable).join(', ') || '—'}</dd></div>
            <div><dt>{t('tlRequestedBy')}</dt><dd>{personText(v.requestedBy)}</dd></div>
            <div><dt>{t('tlCreated')}</dt><dd>{when(v.createdAt, lang)}</dd></div>
          </dl>
          {step.status}
        </Section>
        {can('administration.organisations.verify') && v.status === 'REQUESTED' && (
          <Section title={t('tlVerifyTitle')}>
            <Form busy={step.busy} submitLabel={t('tlVerifyDo')} onSubmit={() => send('verify', verify)}>
              <Field label={t('tlAuthority')}>{(fid) => <input id={fid} value={verify.authorityRef} onChange={(e) => setVerify({ ...verify, authorityRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('tlLegalEntity')}>{(fid) => <input id={fid} value={verify.legalEntityRef} onChange={(e) => setVerify({ ...verify, legalEntityRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {admin && v.status === 'VERIFIED' && (
          <Section title={t('tlApproveTitle')}>
            <Form busy={step.busy} submitLabel={t('tlApproveDo')} onSubmit={() => send('approve', { approvalRef: approval.approvalRef, productEntitlements: scopes(approval.scopes) })}>
              <Field label={t('tlApprovalRef')}>{(fid) => <input id={fid} value={approval.approvalRef} onChange={(e) => setApproval({ ...approval, approvalRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('tlScopes')} hint={t('tlScopesHint')}>{(fid) => <input id={fid} value={approval.scopes} onChange={(e) => setApproval({ ...approval, scopes: e.target.value })} required />}</Field>
            </Form>
          </Section>)}
        {can('administration.organisations.reject') && (v.status === 'REQUESTED' || v.status === 'VERIFIED') && (
          <Section title={t('tlRejectTitle')}>
            <Form busy={step.busy} submitLabel={t('tlRejectDo')} onSubmit={() => send('reject', { reasonCode: reason.reasonCode })}>
              <Field label={t('tlReason')}>{(fid) => <input id={fid} value={reason.reasonCode} onChange={(e) => setReason({ ...reason, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>
          </Section>)}
        {admin && v.status === 'ACTIVE' && (
          <Section title={t('tlSuspendTitle')}>
            <Form busy={step.busy} confirm submitLabel={t('tlSuspendDo')} onSubmit={() => send('suspend', { reasonCode: reason.reasonCode, continuityRef: reason.continuityRef || null })}>
              <Field label={t('tlReason')}>{(fid) => <input id={fid} value={reason.reasonCode} onChange={(e) => setReason({ ...reason, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
              <Field label={t('tlContinuity')} hint={t('tlContinuityHint')}>{(fid) => <input id={fid} value={reason.continuityRef} onChange={(e) => setReason({ ...reason, continuityRef: e.target.value })} pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {admin && v.status === 'SUSPENDED' && (
          <Section title={t('tlReactivateTitle')}>
            <Form busy={step.busy} submitLabel={t('tlReactivateDo')} onSubmit={() => send('reactivate', { approvalRef: approval.approvalRef })}>
              <Field label={t('tlApprovalRef')}>{(fid) => <input id={fid} value={approval.approvalRef} onChange={(e) => setApproval({ ...approval, approvalRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {admin && (v.status === 'ACTIVE' || v.status === 'SUSPENDED') && (<>
          <Section title={t('tlAmendTitle')}>
            <Form busy={step.busy} submitLabel={t('tlAmendDo')} onSubmit={() => send('entitlements', { productEntitlements: scopes(amend.scopes), continuityRef: amend.continuityRef || null })}>
              <Field label={t('tlScopes')} hint={t('tlScopesHint')}>{(fid) => <input id={fid} value={amend.scopes} onChange={(e) => setAmend({ ...amend, scopes: e.target.value })} required />}</Field>
              {v.status === 'SUSPENDED' && <Field label={t('tlContinuity')}>{(fid) => <input id={fid} value={amend.continuityRef} onChange={(e) => setAmend({ ...amend, continuityRef: e.target.value })} pattern={REF} />}</Field>}
            </Form>
          </Section>
          <Section title={t('tlOffboardTitle')}>
            <p className="muted">{t('tlOffboardNote')}</p>
            <Form busy={step.busy} confirm submitLabel={t('tlOffboardDo')} onSubmit={() => send('offboard', off)}>
              <Field label={t('tlExport')}>{(fid) => <input id={fid} value={off.exportRef} onChange={(e) => setOff({ ...off, exportRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('tlRevocation')}>{(fid) => <input id={fid} value={off.revocationRef} onChange={(e) => setOff({ ...off, revocationRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>
        </>)}
        <Section title={t('tlTimeline')}>
          {(v.timeline ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('tlTimeline')} head={[t('tlStatus'), t('tlBy'), t('tlWhen'), t('tlEvidence')]}
              rows={(v.timeline ?? []).map((e, i) => [<Stage key={`s${i}`} s={e.state} />, personText(e.actor), when(e.at, lang), [e.evidenceRef, e.secondaryRef, e.reasonCode].filter(Boolean).join(' · ') || '—'])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function OrganisationsReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${O}/report`));
  return (
    <Page areaKey="organisations" kind="reports" title={t('reportsTitle', { area: t('nav.organisations') })}>
      <Async load={r}>{(x) => (
        <Section title={t('tlSummary')}>
          <p className="muted">{t('tlWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : '—'}</p>
          <Table caption={t('tlSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('tlRepAll'), String(x.tenancies)], [t('tlRepAwaiting'), String(x.awaitingDecision)], [t('tls.REQUESTED'), String(x.requested)], [t('tls.VERIFIED'), String(x.verified)],
            [t('tls.ACTIVE'), String(x.active)], [t('tls.SUSPENDED'), String(x.suspended)], [t('tlRepContinuity'), String(x.suspendedWithContinuity)], [t('tls.OFFBOARDED'), String(x.offboarded)], [t('tls.REJECTED'), String(x.rejected)],
            [t('tlRepLatency'), x.meanHoursRequestToActive === null ? t('tlNotYet') : `${x.meanHoursRequestToActive} h`]]} />
        </Section>)}</Async>
      {r.data && <ReportExport path={`${O}/report/export`} filename="organisations-report.csv" />}
    </Page>
  );
}
