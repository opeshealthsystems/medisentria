import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiPage } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList, type PagedList } from '../components/usePagedList';
import { ListFilters, useListFilters } from '../components/ListFilters';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { reasonText } from '../codes';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { CoverageSection, FilesSection, type RouteInfo } from './recipientCodes';

interface Element { indicatorKey: string; elementRef: string }
interface Mapping { mappingId: string; versionLabel: string; recipientRef: string; state: string; proposedBy: string; elements: Element[] }
interface Value { indicatorKey: string; elementRef: string; value: number | null }
interface Attempt { attemptId: string; httpStatus: number; receiptRef: string | null; imported: number | null; updated?: number | null; notes?: string[]; ignored: number | null; conflicts: number | null; occurredAt: string }
interface GReport { reportId: string; mappingId: string; recipientRef: string; period: string; orgUnitRef: string; dueAt: string; version: number; supersedes: string | null; state: string; detail: string | null; preparedBy: string; values: Value[]; attempts: Attempt[]; externalOrgUnit?: string | null; partial?: boolean; withheld?: string[]; review?: Review; malariaReportId?: string | null }
interface Roster { expected: number; complete: number; notRegistered: number; missing: string[]; leftOutCount?: number; leftOut?: string[] }
interface Decision { decisionId: string; kind: string; decision: string; basisRef: string; actor: string; occurredAt: string }
interface Review { smallCountThreshold: number; smallCounts: string[]; zeros: string[]; roster: Roster | null; decisions: Decision[]; outstanding: string[] }
interface OrgUnit { mapId: string; recipientRef: string; sourceRef: string; facilityCode: string | null; externalOrgUnit: string; version: number; state: string; inForce: boolean; basisRef: string; proposedBy: string; batchId?: string | null }
interface Summary { drafts: number; validated: number; validationFailed: number; approved: number; sendFailed: number; awaitingReconciliation: number; accepted: number; acceptedOnTime: number; reconciliationErrors: number; outcomeUnknown?: number }

const REVISABLE = ['ACCEPTED', 'RECONCILIATION_ERROR', 'VALIDATION_FAILED', 'VALIDATED', 'SEND_FAILED'];
const G = '/reports/government';
const KEYS = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
const isTest = (recipientRef?: string | null) => (recipientRef ?? '').startsWith('mock:');
const stateTone = (s: string) => (['ACCEPTED', 'APPROVED', 'VALIDATED'].includes(s) ? 'success' : ['VALIDATION_FAILED', 'SEND_FAILED', 'RECONCILIATION_ERROR', 'REJECTED'].includes(s) ? 'danger' : s === 'OUTCOME_UNKNOWN' ? 'warning' : ['SENT', 'PROPOSED'].includes(s) ? 'info' : toneOf(s));
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const REPORT_STATES = ['DRAFT', 'VALIDATED', 'VALIDATION_FAILED', 'APPROVED', 'SEND_FAILED', 'SENT', 'OUTCOME_UNKNOWN', 'ACCEPTED', 'RECONCILIATION_ERROR'];
function State({ state }: { state: string }) {
  const { t, lang } = useSession();
  return <StatusBadge text={REPORT_STATES.includes(state) ? t(`grs.${state}` as Key) : label(STATE_LABELS, state, lang)} tone={stateTone(state)} />;
}

const sourceText = (u: OrgUnit, whole: string) => u.facilityCode ?? (u.sourceRef.startsWith('orgunit:') ? `${whole} (${u.sourceRef.slice(8)})` : u.sourceRef.slice(u.sourceRef.indexOf(':') + 1));

export function ReportsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const prepare = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ mappingId: '', period: '', orgUnitRef: 'orgunit:national', dueAt: '' });
  const [files, setFiles] = useState(0); // a file changes the codes the other two sections show
  const filters = useListFilters(REPORT_STATES);
  const reports = usePagedList<GReport>(`${G}/submissions${filters.query}`);
  const mappings = usePagedList<Mapping>(`${G}/mappings`);
  const routes = useLoad(() => api<RouteInfo[]>('GET', `${G}/routes`));
  const recipient = mappings.data?.find((m) => m.mappingId === f.mappingId)?.recipientRef;
  const units = usePagedList<OrgUnit>(recipient ? `${G}/org-units?usable=true&recipientRef=${encodeURIComponent(recipient)}` : null);
  const mapped = (units.data?.length ?? 0) > 0 || (!!recipient && (!isTest(recipient) || (routes.data ?? []).some((r) => r.recipientRef === recipient && r.requiresOrgUnitMap)));
  const connected = (routes.data ?? []).some((r) => !r.test);
  const submit = async () => {
    const reportId = key.forContent(f);
    const v = await prepare.run(() => api<GReport>('POST', `${G}/submissions`, { ...f, reportId, dueAt: new Date(f.dueAt).toISOString() }));
    if (v) { key.done(); nav(paths.record('reportsFacility', v.reportId)); }
  };
  return (
    <Page areaKey="reportsFacility" kind="workspace" title={t('nav.reportsFacility')} description={t('desc.reportsFacility')}>
      <Notice kind={connected ? 'warning' : 'info'} role="note">{t(connected ? 'grConnected' : 'grTestRoute')}</Notice>
      {can('reports.facility.prepare') && (
        <Section title={t('grPrepare')}>
          <Async load={mappings}>{(rows) => (
            <Form busy={prepare.busy} submitLabel={t('grPrepareDo')} onSubmit={submit}>
              <Field label={t('grMapping')}>{(id) => <select id={id} value={f.mappingId} onChange={(e) => setF({ ...f, mappingId: e.target.value })} required><option value="">—</option>{rows.filter((m) => m.state === 'APPROVED').map((m) => <option key={m.mappingId} value={m.mappingId}>{m.versionLabel} · {m.recipientRef}</option>)}</select>}</Field>
              <Field label={t('grPeriod')}>{(id) => <input id={id} type="month" value={f.period} onChange={(e) => setF({ ...f, period: e.target.value })} required />}</Field>
              <Field label={t('grOrgUnit')}>{(id) => mapped ? <select id={id} value={(units.data ?? []).some((u) => u.sourceRef === f.orgUnitRef) ? f.orgUnitRef : ''} onChange={(e) => setF({ ...f, orgUnitRef: e.target.value })} required><option value="">—</option>{(units.data ?? []).map((u) => <option key={u.mapId} value={u.sourceRef}>{sourceText(u, t('grWhole'))} · {u.externalOrgUnit}</option>)}</select>
                : <input id={id} value={f.orgUnitRef} onChange={(e) => setF({ ...f, orgUnitRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <Field label={t('grDue')}>{(id) => <input id={id} type="datetime-local" value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} required />}</Field>
            </Form>)}</Async><Pager list={mappings} count={mappings.data?.length ?? 0} /><Pager list={units} count={units.data?.length ?? 0} />
          {prepare.status}
        </Section>)}
      {can('reports.facility.prepare') && <FromMalaria mappings={mappings.data ?? []} />}
      <Section title={t('grList')}>
        <ListFilters filters={filters} statusLabel={t('grState')} statusText={(s) => t(`grs.${s}` as Key)} searchLabel={t('lfSearchReport')} dateHint={t('lfDatePrepared')} />
        <Async load={reports}>{(rows) => rows.length === 0 ? <p className="muted">{t(filters.active ? 'filterNoMatch' : 'grNone')}</p> : (
          <Table paged caption={t('grList')} head={[t('grPeriod'), t('grRecipient'), t('grVersionN'), t('grState'), t('actions')]}
            rows={rows.map((r) => [r.period, r.recipientRef, String(r.version), <span key="s" className="row-actions"><State state={r.state} />{r.partial && <StatusBadge text={t('grPartial')} tone="warning" />}</span>, <Link key={r.reportId} className="btn small" to={paths.record('reportsFacility', r.reportId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={reports} count={reports.data?.length ?? 0} />
      </Section>
      <MappingSection mappings={mappings} routes={routes.data ?? []} />
      <OrgUnitSection key={files} routes={routes.data ?? []} />
      <FilesSection routes={routes.data ?? []} onChange={() => setFiles(files + 1)} />
      <CoverageSection key={`c${files}`} routes={routes.data ?? []} />
    </Page>
  );
}

interface MalariaSource { reportId: string; facilityCode: string; period: string; version: number }
/** A government report made from a facility malaria report that someone already reviewed. */
function FromMalaria({ mappings }: { mappings: Mapping[] }) {
  const { t } = useSession();
  const nav = useNavigate();
  const sources = useLoad(() => api<MalariaSource[]>('GET', `${G}/malaria-reports`));
  const act = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ malariaReportId: '', mappingId: '', dueAt: '' });
  const usable = mappings.filter((m) => m.state === 'APPROVED' && (m.elements ?? []).some((e) => e.indicatorKey.startsWith('MALARIA_')));
  const submit = async () => {
    const v = await act.run(() => api<GReport>('POST', `${G}/submissions/from-malaria-report`, { ...f, reportId: key.forContent(f), dueAt: new Date(f.dueAt).toISOString() }));
    if (v) { key.done(); nav(paths.record('reportsFacility', v.reportId)); }
  };
  const rows = Array.isArray(sources.data) ? sources.data : [];
  if (rows.length === 0) return null; // nothing reviewed yet: the ordinary form above is enough
  return (
    <Section title={t('grcMalariaTitle')}>
      <p className="muted">{t('grcMalariaHelp')}</p>
      <Form busy={act.busy} submitLabel={t('grPrepareDo')} onSubmit={submit}>
        <Field label={t('grcMalariaReport')}>{(id) => <select id={id} value={f.malariaReportId} onChange={(e) => setF({ ...f, malariaReportId: e.target.value })} required><option value="">—</option>{rows.map((r) => <option key={r.reportId} value={r.reportId}>{r.facilityCode} · {r.period} · v{r.version}</option>)}</select>}</Field>
        <Field label={t('grcMalariaMapping')}>{(id) => <select id={id} value={f.mappingId} onChange={(e) => setF({ ...f, mappingId: e.target.value })} required><option value="">—</option>{usable.map((m) => <option key={m.mappingId} value={m.mappingId}>{m.versionLabel} · {m.recipientRef}</option>)}</select>}</Field>
        <Field label={t('grcMalariaDue')}>{(id) => <input id={id} type="datetime-local" value={f.dueAt} onChange={(e) => setF({ ...f, dueAt: e.target.value })} required />}</Field>
      </Form>
      {act.status}
    </Section>
  );
}

/** Which facility, area or whole organisation is which organisation unit at the recipient. */
function OrgUnitSection({ routes }: { routes: RouteInfo[] }) {
  const { t, can } = useSession();
  const units = usePagedList<OrgUnit>(`${G}/org-units`);
  const act = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ recipientRef: '', kind: 'facility', code: '', externalOrgUnit: '', basisRef: '' });
  const [approval, setApproval] = useState('');
  const recipientRef = f.recipientRef || routes[0]?.recipientRef || '';
  const submit = async () => {
    const source = f.kind === 'facility' ? { facilityCode: f.code.trim() } : { sourceRef: f.kind === 'area' ? `area:${f.code.trim()}` : 'orgunit:national' };
    const body = { recipientRef, ...source, externalOrgUnit: f.externalOrgUnit.trim(), basisRef: f.basisRef.trim() };
    if (await act.run(() => api<OrgUnit>('POST', `${G}/org-units`, { mapId: key.forContent(body), ...body }))) { key.done(); setF({ ...f, code: '', externalOrgUnit: '' }); units.reload(); }
  };
  const decide = async (id: string, decision: 'APPROVE' | 'REJECT') => { if (await act.run(() => api<OrgUnit>('POST', `${G}/org-units/${id}/decision`, { decision, approvalRef: approval }))) units.reload(); };
  const review = can('reports.facility.mappings.decide');
  return (
    <Section title={t('grOuTitle')}>
      <p className="muted">{t('grOuHelp')}</p>
      {can('reports.facility.mappings.propose') && (
        <Form busy={act.busy} submitLabel={t('grOuPropose')} onSubmit={submit}>
          <Field label={t('grOuRoute')}>{(id) => <select id={id} value={recipientRef} onChange={(e) => setF({ ...f, recipientRef: e.target.value })} required>{routes.map((r) => <option key={r.recipientRef} value={r.recipientRef}>{r.recipientRef}</option>)}</select>}</Field>
          <Field label={t('grOuKind')}>{(id) => <select id={id} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value, code: '' })}><option value="facility">{t('grOuFacility')}</option><option value="area">{t('grOuArea')}</option><option value="whole">{t('grWhole')}</option></select>}</Field>
          {f.kind !== 'whole' && <Field label={t(f.kind === 'area' ? 'grOuAreaCode' : 'grOuCode')}>{(id) => <input id={id} value={f.code} onChange={(e) => setF({ ...f, code: e.target.value })} required maxLength={180} />}</Field>}
          <Field label={t('grOuExternal')}>{(id) => <input id={id} value={f.externalOrgUnit} onChange={(e) => setF({ ...f, externalOrgUnit: e.target.value })} required maxLength={100} />}</Field>
          <Field label={t('grOuBasis')}>{(id) => <input id={id} value={f.basisRef} onChange={(e) => setF({ ...f, basisRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
        </Form>)}
      {review && (units.data ?? []).some((u) => u.state === 'PROPOSED' && !u.batchId) && <Field label={t('grOuApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      {act.status}
      <Async load={units}>{(rows) => (
        <Table paged caption={t('grOuTitle')} head={[t('grOuKind'), t('grRecipient'), t('grOuExternal'), t('grVersionN'), t('status'), t('actions')]}
          rows={rows.map((u) => [sourceText(u, t('grWhole')), u.recipientRef, u.externalOrgUnit, String(u.version), u.inForce ? <StatusBadge key="s" text={t('grOuInForce')} tone="success" /> : <State key="s" state={u.state} />,
            u.state === 'PROPOSED' && u.batchId ? t('grcInFile') : u.state === 'PROPOSED' && review ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || act.busy} onClick={() => decide(u.mapId, 'APPROVE')}>{t('approve')}</button>
              <button className="btn small" disabled={!approval || act.busy} onClick={() => decide(u.mapId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async><Pager list={units} count={units.data?.length ?? 0} />
    </Section>
  );
}

function MappingSection({ mappings, routes }: { mappings: PagedList<Mapping>; routes: RouteInfo[] }) {
  const { t, can } = useSession();
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ versionLabel: '', recipientRef: '', lines: '' });
  const recipientRef = f.recipientRef || routes[0]?.recipientRef || '';
  const [approval, setApproval] = useState('');
  const submit = async () => {
    const elements = parseLines(f.lines).map(([indicatorKey, elementRef]) => ({ indicatorKey, elementRef }));
    const mappingId = key.forContent({ ...f, recipientRef });
    const v = await propose.run(() => api<Mapping>('POST', `${G}/mappings`, { mappingId, versionLabel: f.versionLabel, recipientRef, elements }));
    if (v) { key.done(); mappings.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Mapping>('POST', `${G}/mappings/${id}/decision`, { decision, approvalRef: approval })); if (r) mappings.reload(); };
  return (
    <Section title={t('grMappings')}>
      <p className="muted">{t('grMapHelp')}</p>
      {routes.some((r) => !r.test) && <p className="muted">{t('grMapHelpDhis2')}</p>}
      <details><summary>{t('grAvailable')}</summary><ul>{KEYS.map((k) => <li key={k}><code>{k}</code>: {t(`gri.${k}` as Key)}</li>)}</ul></details>
      {can('reports.facility.mappings.propose') && (
        <Form busy={propose.busy} submitLabel={t('grPropose')} onSubmit={submit}>
          <Field label={t('grVersion')}>{(id) => <input id={id} value={f.versionLabel} onChange={(e) => setF({ ...f, versionLabel: e.target.value })} required maxLength={80} />}</Field>
          <Field label={t('grRecipient')}>{(id) => <select id={id} value={recipientRef} onChange={(e) => setF({ ...f, recipientRef: e.target.value })} required>{routes.map((r) => <option key={r.recipientRef} value={r.recipientRef}>{r.recipientRef}</option>)}</select>}</Field>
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

/** What must be settled, and by whom, before a report can be approved. */
function ReviewSection({ v, base, onChange }: { v: GReport; base: string; onChange: (r: GReport) => void }) {
  const { t, lang, can } = useSession();
  const act = useAction();
  const key = useRequestKey();
  const [basis, setBasis] = useState('');
  const r = v.review;
  if (!r || v.state === 'DRAFT' || v.state === 'VALIDATION_FAILED') return null;
  const roster = r.roster;
  const names = (keys: string[]) => <ul>{keys.map((k) => <li key={k}>{t(`gri.${k}` as Key)}: {v.values.find((x) => x.indicatorKey === k)?.value}</li>)}</ul>;
  const decide = async (kind: string, decision: string) => {
    const body = { kind, decision, basisRef: basis.trim() };
    const n = await act.run(() => api<GReport>('POST', `${base}/review-decisions`, { decisionId: key.forContent({ id: v.reportId, n: r.decisions.length, ...body }), ...body }));
    if (n) { key.done(); onChange(n); }
  };
  const open = v.state === 'VALIDATED', prepare = open && can('reports.facility.prepare'), review = open && can('reports.facility.review');
  const button = (kind: string, decision: string, text: string) => <button className="btn small" disabled={act.busy || !basis.trim()} onClick={() => decide(kind, decision)}>{text}</button>;
  return (
    <Section title={t('grChecks')}>
      {open && (r.outstanding.length === 0 ? <Notice kind="success">{t('grNothingOpen')}</Notice> : <Notice kind="warning" role="note"><ul>{r.outstanding.map((o) => <li key={o}>{reasonText(o, lang)}</li>)}</ul></Notice>)}
      {((prepare && r.zeros.length > 0) || (review && (r.smallCounts.length > 0 || r.outstanding.includes('ROSTER_UNDECIDED')))) && <Field label={t('grBasisRef')}>{(id) => <input id={id} value={basis} onChange={(e) => setBasis(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" maxLength={200} />}</Field>}
      <h3>{t('grRoster')}</h3>
      <p>{roster ? t('grRosterCount', { complete: String(roster.complete), expected: String(roster.expected), none: String(roster.notRegistered) }) : t('grRosterUnknown')}</p>
      {roster && roster.missing.length > 0 && <details><summary>{t('grRosterMissing')}</summary><ul>{roster.missing.map((c) => <li key={c}>{c}</li>)}</ul></details>}
      {roster && (roster.leftOutCount ?? 0) > 0 && <><p>{t('grcReportLeftOut', { n: String(roster.leftOutCount) })}</p><details><summary>{t('grcReportLeftOutList')}</summary><ul>{(roster.leftOut ?? []).map((c) => <li key={c}>{c}</li>)}</ul></details></>}
      {review && r.outstanding.includes('ROSTER_UNDECIDED') && button('ROSTER', 'SEND_PARTIAL', t('grRosterAllow'))}
      {r.zeros.length > 0 && (<><h3>{t('grZeros')}</h3><p>{t('grZerosHelp')}</p>{names(r.zeros)}{prepare && r.outstanding.includes('ZEROS_NOT_ATTESTED') && button('ZERO_ATTESTATION', 'ATTESTED', t('grZerosDo'))}</>)}
      {r.smallCounts.length > 0 && (<><h3>{t('grSmall')}</h3><p>{t('grSmallHelp', { n: String(r.smallCountThreshold) })}</p>{names(r.smallCounts)}
        {review && <div className="row-actions">{button('SMALL_COUNTS', 'WITHHOLD', t('grSmallWithhold'))}{button('SMALL_COUNTS', 'SEND_WITH_BASIS', t('grSmallSend'))}</div>}</>)}
      {act.status}
      {r.decisions.length > 0 && <Table caption={t('grDecisionsMade')} head={[t('grDecisionsMade'), t('grDecidedBy'), t('grDecisionBasis'), t('grDecisionAt')]} rows={r.decisions.map((d) => [t(`grd.${d.decision}` as Key), d.actor, d.basisRef, when(d.occurredAt, lang)])} />}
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
  const [newMapping, setNewMapping] = useState('');
  const v = current ?? rep.data;
  const base = `${G}/submissions/${encodeURIComponent(id ?? '')}`;
  const run = async (path: string, body?: unknown) => { const r = await step.run(() => api<GReport>('POST', `${base}/${path}`, body ?? {})); if (r) setCurrent(r); };
  const send = async () => run('dispatch', { attemptId: key.forContent({ id, n: (v?.attempts ?? []).length ?? 0 }) });
  const revise = async () => { const r = await step.run(() => api<GReport>('POST', `${base}/revision`, { reportId: key.forContent({ id, revise: true, newMapping }), ...(newMapping ? { mappingId: newMapping } : {}) })); if (r) { key.done(); nav(paths.record('reportsFacility', r.reportId)); } };
  return (
    <Page areaKey="reportsFacility" kind="record" title={t('recordTitle', { area: t('nav.reportsFacility') })} recordLabel={v ? `${v.period} v${v.version}` : undefined}>
      <Async load={rep}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.period} · ${t('grVersionN')} ${v.version}`}>
          <Notice kind={isTest(v.recipientRef) ? 'info' : 'warning'} role="note">{t(isTest(v.recipientRef) ? 'grTestRoute' : 'grRealRoute')}</Notice>
          {v.partial && <Notice kind="warning" role="note" label={t('grPartial')}>{t('grPartialNote')}</Notice>}
          <dl className="facts">
            <dt>{t('grState')}</dt><dd><State state={v.state} /></dd>
            <dt>{t('grMapping')}</dt><dd>{mappings.data?.items.find((m) => m.mappingId === v.mappingId)?.versionLabel ?? v.mappingId}</dd>
            <dt>{t('grRecipient')}</dt><dd>{v.recipientRef}</dd><dt>{t('grOrgUnit')}</dt><dd>{v.orgUnitRef}{v.externalOrgUnit ? ` · ${v.externalOrgUnit}` : ''}</dd><dt>{t('grDue')}</dt><dd>{when(v.dueAt, lang)}</dd>
          </dl>
          {v.malariaReportId && <p>{can('programmes.malaria-facility-reports.read') ? <Link to={paths.record('programmesMalariaFacility', v.malariaReportId)}>{t('grcFromMalaria')}</Link> : t('grcFromMalaria')}</p>}
          {v.detail && <p className="muted">{v.detail}</p>}
          {v.state === 'SENT' && <Notice kind="info" role="status">{t('grNotAccepted')}</Notice>}
          {v.state === 'OUTCOME_UNKNOWN' && <Notice kind="warning" role="status">{t('grUnknownNote')}</Notice>}
          {REVISABLE.includes(v.state) && can('reports.facility.prepare') && (mappings.data?.items ?? []).some((m) => m.state === 'APPROVED' && m.recipientRef === v.recipientRef && m.mappingId !== v.mappingId) && (
            <Field label={t('grMapping')}>{(fid) => <select id={fid} value={newMapping || v.mappingId} onChange={(e) => setNewMapping(e.target.value === v.mappingId ? '' : e.target.value)}>{mappings.data?.items.filter((m) => m.state === 'APPROVED' && m.recipientRef === v.recipientRef).map((m) => <option key={m.mappingId} value={m.mappingId}>{m.versionLabel}</option>)}</select>}</Field>)}
          <div className="row-actions" aria-live="polite">
            {v.state === 'DRAFT' && can('reports.facility.prepare') && <button className="btn small" disabled={step.busy} onClick={() => run('validation')}>{t('grValidate')}</button>}
            {v.state === 'VALIDATED' && can('reports.facility.review') && <button className="btn small" disabled={step.busy || (v.review?.outstanding.length ?? 0) > 0} onClick={() => run('approval')}>{t('grApprove')}</button>}
            {['APPROVED', 'SEND_FAILED'].includes(v.state) && can('reports.facility.send') && <button className="btn small" disabled={step.busy} onClick={send}>{t('grSend')}</button>}
            {['SENT', 'OUTCOME_UNKNOWN'].includes(v.state) && can('reports.facility.send') && <button className="btn small" disabled={step.busy} onClick={() => run('reconciliation')}>{t('grReconcile')}</button>}
            {REVISABLE.includes(v.state) && can('reports.facility.prepare') && <button className="btn small" disabled={step.busy} onClick={revise}>{t('grRevise')}</button>}
          </div>
          {step.status}
        </Section>
        <ReviewSection v={v} base={base} onChange={setCurrent} />
        <Section title={t('grValues')}>
          <Table caption={t('grValues')} head={[t('what'), t('grElement'), t('grValue')]} rows={(Array.isArray(v.values) ? v.values : []).map((x) => [t(`gri.${x.indicatorKey}` as Key), x.elementRef, x.value === null ? t('grMissing') : `${x.value}${v.withheld?.includes(x.indicatorKey) ? ` (${t('grWithheldFig')})` : ''}`])} />
        </Section>
        <Section title={t('grAttempts')}>
          {(v.attempts ?? []).length === 0 ? <p className="muted">{t('grNone')}</p> : (
            <Table caption={t('grAttempts')} head={[t('grHttp'), t('grReceipt'), t('grImported'), t('grUpdated'), t('grIgnored'), t('grConflicts'), t('grNotes')]}
              rows={(v.attempts ?? []).map((a) => [String(a.httpStatus), a.receiptRef ?? '—', a.imported === null ? '—' : String(a.imported), a.updated == null ? '—' : String(a.updated), a.ignored === null ? '—' : String(a.ignored), a.conflicts === null ? '—' : String(a.conflicts), (a.notes ?? []).join('; ') || '—'])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function ReportsReports() {
  const { t } = useSession();
  const [months, setMonths] = useState({ periodStart: '', periodEnd: '' });
  const wrong = Boolean(months.periodStart && months.periodEnd && months.periodStart > months.periodEnd);
  const asked = wrong ? '' : new URLSearchParams(Object.entries(months).filter(([, m]) => m)).toString();
  const query = asked && `?${asked}`;
  const s = useLoad(() => api<Summary>('GET', `${G}/summary${query}`), [query]);
  const routes = useLoad(() => api<RouteInfo[]>('GET', `${G}/routes`));
  const connected = (routes.data ?? []).some((r) => !r.test);
  return (
    <Page areaKey="reportsFacility" kind="reports" title={t('reportsTitle', { area: t('nav.reportsFacility') })}>
      <Notice kind={connected ? 'warning' : 'info'} role="note">{t(connected ? 'grConnected' : 'grTestRoute')}</Notice>
      <FilterBar>
        <Field label={t('repMonthFrom')} hint={t('repHintMonths')}>{(id) => <input id={id} type="month" value={months.periodStart} onChange={(e) => setMonths({ ...months, periodStart: e.target.value })} />}</Field>
        <Field label={t('repMonthTo')}>{(id) => <input id={id} type="month" value={months.periodEnd} onChange={(e) => setMonths({ ...months, periodEnd: e.target.value })} />}</Field>
      </FilterBar>
      {wrong && <p role="alert">{t('acctPeriodInvalid')}</p>}
      <ReportExport path={`${G}/report/export${query}`} filename="facility-reporting-report.csv" />
      <Async load={s}>{(r) => (
        <Section title={t('grSummary')}>
          <Table caption={t('grSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('grDrafts'), String(r.drafts)], [t('grValidated'), String(r.validated)], [t('grValFailed'), String(r.validationFailed)], [t('grApproved'), String(r.approved)], [t('grSendFailed'), String(r.sendFailed)],
            [t('grAwaiting'), String(r.awaitingReconciliation)], [t('grAccepted'), String(r.accepted)], [t('grOnTime'), String(r.acceptedOnTime)], [t('grRecErrors'), String(r.reconciliationErrors)], [t('grOutcomeUnknown'), String(r.outcomeUnknown ?? 0)]]} />
        </Section>)}</Async>
    </Page>
  );
}
