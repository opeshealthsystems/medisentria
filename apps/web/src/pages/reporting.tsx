import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiPage } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList, type PagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Element { indicatorKey: string; elementRef: string }
interface Mapping { mappingId: string; versionLabel: string; recipientRef: string; state: string; proposedBy: string; elements: Element[] }
interface Value { indicatorKey: string; elementRef: string; value: number | null }
interface Attempt { attemptId: string; httpStatus: number; receiptRef: string | null; imported: number | null; ignored: number | null; conflicts: number | null; occurredAt: string }
interface GReport { reportId: string; mappingId: string; recipientRef: string; period: string; orgUnitRef: string; dueAt: string; version: number; supersedes: string | null; state: string; detail: string | null; preparedBy: string; values: Value[]; attempts: Attempt[] }
interface Summary { drafts: number; validated: number; validationFailed: number; approved: number; sendFailed: number; awaitingReconciliation: number; accepted: number; acceptedOnTime: number; reconciliationErrors: number }

const G = '/reports/government';
const KEYS = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
const ROUTES = ['mock:accept', 'mock:partial', 'mock:conflict', 'mock:down'];
const stateTone = (s: string) => (['ACCEPTED', 'APPROVED', 'VALIDATED'].includes(s) ? 'success' : ['VALIDATION_FAILED', 'SEND_FAILED', 'RECONCILIATION_ERROR', 'REJECTED'].includes(s) ? 'danger' : ['SENT', 'PROPOSED'].includes(s) ? 'info' : toneOf(s));
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const REPORT_STATES = ['DRAFT', 'VALIDATED', 'VALIDATION_FAILED', 'APPROVED', 'SEND_FAILED', 'SENT', 'ACCEPTED', 'RECONCILIATION_ERROR'];
function State({ state }: { state: string }) {
  const { t, lang } = useSession();
  return <StatusBadge text={REPORT_STATES.includes(state) ? t(`grs.${state}` as Key) : label(STATE_LABELS, state, lang)} tone={stateTone(state)} />;
}

export function ReportsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const prepare = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ mappingId: '', period: '', orgUnitRef: 'orgunit:national-synthetic', dueAt: '' });
  const filters = useListFilters(REPORT_STATES);
  const reports = usePagedList<GReport>(`${G}/submissions${filters.query}`);
  const mappings = usePagedList<Mapping>(`${G}/mappings`);
  const submit = async () => {
    const reportId = key.forContent(f);
    const v = await prepare.run(() => api<GReport>('POST', `${G}/submissions`, { ...f, reportId, dueAt: new Date(f.dueAt).toISOString() }));
    if (v) { key.done(); nav(paths.record('reportsFacility', v.reportId)); }
  };
  return (
    <Page areaKey="reportsFacility" kind="workspace" title={t('nav.reportsFacility')} description={t('desc.reportsFacility')}>
      <Notice kind="info" role="note">{t('grTestRoute')}</Notice>
      {can('reports.facility.prepare') && (
        <Section title={t('grPrepare')}>
          <Async load={mappings}>{(rows) => (
            <Form busy={prepare.busy} submitLabel={t('grPrepareDo')} onSubmit={submit}>
              <Field label={t('grMapping')}>{(id) => <select id={id} value={f.mappingId} onChange={(e) => setF({ ...f, mappingId: e.target.value })} required><option value="">—</option>{rows.filter((m) => m.state === 'APPROVED').map((m) => <option key={m.mappingId} value={m.mappingId}>{m.versionLabel} · {m.recipientRef}</option>)}</select>}</Field>
              <Field label={t('grPeriod')}>{(id) => <input id={id} type="month" value={f.period} onChange={(e) => setF({ ...f, period: e.target.value })} required />}</Field>
              <Field label={t('grOrgUnit')}>{(id) => <input id={id} value={f.orgUnitRef} onChange={(e) => setF({ ...f, orgUnitRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('grDue')}>{(id) => <input id={id} type="datetime-local" value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} required />}</Field>
            </Form>)}</Async><Pager list={mappings} count={mappings.data?.length ?? 0} />
          {prepare.status}
        </Section>)}
      <Section title={t('grList')}>
        <ListFilters filters={filters} statusLabel={t('grState')} statusText={(s) => t(`grs.${s}` as Key)} searchLabel={t('lfSearchReport')} dateHint={t('lfDatePrepared')} />
        <Async load={reports}>{(rows) => rows.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'grNone')}</p> : (
          <Table paged caption={t('grList')} head={[t('grPeriod'), t('grRecipient'), t('grVersionN'), t('grState'), t('actions')]}
            rows={rows.map((r) => [r.period, r.recipientRef, String(r.version), <State key="s" state={r.state} />, <Link key={r.reportId} className="btn small" to={paths.record('reportsFacility', r.reportId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={reports} count={reports.data?.length ?? 0} />
      </Section>
      <MappingSection mappings={mappings} />
    </Page>
  );
}

function MappingSection({ mappings }: { mappings: PagedList<Mapping> }) {
  const { t, can } = useSession();
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ versionLabel: '', recipientRef: ROUTES[0], lines: '' });
  const [approval, setApproval] = useState('');
  const submit = async () => {
    const elements = parseLines(f.lines).map(([indicatorKey, elementRef]) => ({ indicatorKey, elementRef }));
    const mappingId = key.forContent(f);
    const v = await propose.run(() => api<Mapping>('POST', `${G}/mappings`, { mappingId, versionLabel: f.versionLabel, recipientRef: f.recipientRef, elements }));
    if (v) { key.done(); mappings.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Mapping>('POST', `${G}/mappings/${id}/decision`, { decision, approvalRef: approval })); if (r) mappings.reload(); };
  return (
    <Section title={t('grMappings')}>
      <p className="muted">{t('grMapHelp')}</p>
      <details><summary>{t('grAvailable')}</summary><ul>{KEYS.map((k) => <li key={k}><code>{k}</code>: {t(`gri.${k}` as Key)}</li>)}</ul></details>
      {can('reports.facility.mappings.propose') && (
        <Form busy={propose.busy} submitLabel={t('grPropose')} onSubmit={submit}>
          <Field label={t('grVersion')}>{(id) => <input id={id} value={f.versionLabel} onChange={(e) => setF({ ...f, versionLabel: e.target.value })} required maxLength={80} />}</Field>
          <Field label={t('grRecipient')}>{(id) => <select id={id} value={f.recipientRef} onChange={(e) => setF({ ...f, recipientRef: e.target.value })}>{ROUTES.map((r) => <option key={r} value={r}>{r}</option>)}</select>}</Field>
          <Field label={t('grLines')}>{(id) => <textarea id={id} rows={4} value={f.lines} onChange={(e) => setF({ ...f, lines: e.target.value })} required />}</Field>
        </Form>)}
      {propose.status}
      {can('reports.facility.mappings.decide') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={mappings}>{(rows) => (
        <Table paged caption={t('grMappings')} head={[t('grVersion'), t('grRecipient'), t('grLines'), t('status'), t('actions')]}
          rows={rows.map((m) => [m.versionLabel, m.recipientRef, String((m.elements ?? []).length), <State key="s" state={m.state} />,
            m.state === 'PROPOSED' && can('reports.facility.mappings.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(m.mappingId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(m.mappingId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async><Pager list={mappings} count={mappings.data?.length ?? 0} />
      {decide.status}
    </Section>
  );
}

export function ReportsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const rep = useLoad(() => api<GReport>('GET', `${G}/submissions/${encodeURIComponent(id ?? '')}`), [id]);
  const mappings = useLoad(() => apiPage<Mapping>(`${G}/mappings`));
  const step = useAction();
  const key = useRequestKey();
  const [current, setCurrent] = useState<GReport | null>(null);
  const v = current ?? rep.data;
  const base = `${G}/submissions/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body?: unknown) => { const r = await step.run(() => api<GReport>('POST', `${base}/${path}`, body ?? {})); if (r) setCurrent(r); };
  const send = async () => run('dispatch', { attemptId: key.forContent({ id, n: (v?.attempts ?? []).length ?? 0 }) });
  const revise = async () => { const r = await step.run(() => api<GReport>('POST', `${base}/revision`, { reportId: key.forContent({ id, revise: true }) })); if (r) { key.done(); nav(paths.record('reportsFacility', r.reportId)); } };
  return (
    <Page areaKey="reportsFacility" kind="record" title={t('recordTitle', { area: t('nav.reportsFacility') })} recordLabel={v ? `${v.period} v${v.version}` : undefined}>
      <Async load={rep}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.period} · ${t('grVersionN')} ${v.version}`}>
          <Notice kind="info" role="note">{t('grTestRoute')}</Notice>
          <dl className="facts">
            <dt>{t('grState')}</dt><dd><State state={v.state} /></dd>
            <dt>{t('grMapping')}</dt><dd>{mappings.data?.items.find((m) => m.mappingId === v.mappingId)?.versionLabel ?? v.mappingId}</dd>
            <dt>{t('grRecipient')}</dt><dd>{v.recipientRef}</dd><dt>{t('grOrgUnit')}</dt><dd>{v.orgUnitRef}</dd><dt>{t('grDue')}</dt><dd>{when(v.dueAt, lang)}</dd>
          </dl>
          {v.detail && <p className="muted">{v.detail}</p>}
          {v.state === 'SENT' && <Notice kind="info" role="status">{t('grNotAccepted')}</Notice>}
          <div className="row-actions" aria-live="polite">
            {v.state === 'DRAFT' && can('reports.facility.prepare') && <button className="btn small" disabled={step.busy} onClick={() => run('validation')}>{t('grValidate')}</button>}
            {v.state === 'VALIDATED' && can('reports.facility.review') && <button className="btn small" disabled={step.busy} onClick={() => run('approval')}>{t('grApprove')}</button>}
            {['APPROVED', 'SEND_FAILED'].includes(v.state) && can('reports.facility.send') && <button className="btn small" disabled={step.busy} onClick={send}>{t('grSend')}</button>}
            {v.state === 'SENT' && can('reports.facility.send') && <button className="btn small" disabled={step.busy} onClick={() => run('reconciliation')}>{t('grReconcile')}</button>}
            {['ACCEPTED', 'RECONCILIATION_ERROR', 'VALIDATION_FAILED'].includes(v.state) && can('reports.facility.prepare') && <button className="btn small" disabled={step.busy} onClick={revise}>{t('grRevise')}</button>}
          </div>
          {step.status}
        </Section>
        <Section title={t('grValues')}>
          <Table caption={t('grValues')} head={[t('what'), t('grElement'), t('grValue')]} rows={(Array.isArray(v.values) ? v.values : []).map((x) => [t(`gri.${x.indicatorKey}` as Key), x.elementRef, x.value === null ? t('grMissing') : String(x.value)])} />
        </Section>
        <Section title={t('grAttempts')}>
          {(v.attempts ?? []).length === 0 ? <p className="muted">{t('grNone')}</p> : (
            <Table caption={t('grAttempts')} head={[t('grHttp'), t('grReceipt'), t('grImported'), t('grIgnored'), t('grConflicts')]}
              rows={(v.attempts ?? []).map((a) => [String(a.httpStatus), a.receiptRef ?? '—', a.imported === null ? '—' : String(a.imported), a.ignored === null ? '—' : String(a.ignored), a.conflicts === null ? '—' : String(a.conflicts)])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function ReportsReports() {
  const { t } = useSession();
  const s = useLoad(() => api<Summary>('GET', `${G}/summary`));
  return (
    <Page areaKey="reportsFacility" kind="reports" title={t('reportsTitle', { area: t('nav.reportsFacility') })}>
      <Notice kind="info" role="note">{t('grTestRoute')}</Notice>
      <ReportExport path={`${G}/report/export`} filename="facility-reporting-report.csv" />
      <Async load={s}>{(r) => (
        <Section title={t('grSummary')}>
          <Table caption={t('grSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('grDrafts'), String(r.drafts)], [t('grValidated'), String(r.validated)], [t('grValFailed'), String(r.validationFailed)], [t('grApproved'), String(r.approved)], [t('grSendFailed'), String(r.sendFailed)],
            [t('grAwaiting'), String(r.awaitingReconciliation)], [t('grAccepted'), String(r.accepted)], [t('grOnTime'), String(r.acceptedOnTime)], [t('grRecErrors'), String(r.reconciliationErrors)]]} />
        </Section>)}</Async>
    </Page>
  );
}
