import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Entry } from '../components/AreaBoard';
import { ReportBoard, PageNote } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface Ev { type: string; category: string | null; severity: string | null; evidenceRef: string | null; scopeRef: string | null; minutes: number | null; actor: string; at: string }
interface SupportCase {
  caseId: string; ticketRef: string; summary: string; attachmentRef: string | null; redactionRef: string | null; openedCategory: string; openedSeverity: string;
  category: string; severity: string; routeRef: string | null; responsePlanRef: string | null; status: string; accessStatus: string; accessScopeRef: string | null;
  accessExpiresAt: string | null; accessRequestedBy: string | null; accessApprovedBy: string | null; closureRef: string | null; openedBy: string; timeline: Ev[]; createdAt: string;
}
interface Rep {
  definitionVersion: string; cases: number; open: number; resolved: number; responded: number; withinSla: number; breached: number; meanHoursToResponse: number | null;
  securityIncidents: number; accessGrants: number; recurring: { category: string; cases: number }[]; sourceWatermark: string | null;
}

const B = '/support/incidents';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const STATUSES = ['OPENED', 'CLASSIFIED', 'RESOLVED'];
const CATEGORIES = ['GENERAL', 'ACCESS', 'DATA_QUALITY', 'PERFORMANCE', 'INTEGRATION', 'SECURITY'];
const SEV: Record<string, 'neutral' | 'info' | 'warning' | 'danger'> = { LOW: 'neutral', MEDIUM: 'info', HIGH: 'warning', CRITICAL: 'danger' };
const SEVERITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'RESOLVED' ? 'success' : s === 'OPENED' ? 'warning' : 'info') as 'success' | 'warning' | 'info';
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`sups.${s}` as Key)} tone={tone(s)} />; }

function OpenForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [f, setF] = useState({ ticketRef: '', category: 'GENERAL', severity: 'MEDIUM', summary: '', attachmentRef: '', redactionRef: '' });
  const go = async () => {
    const body = { ticketRef: f.ticketRef, category: f.category, severity: f.severity, summary: f.summary, attachmentRef: f.attachmentRef || null, redactionRef: f.redactionRef || null };
    const v = await act.run(() => api<SupportCase>('POST', `${B}/cases`, { caseId: key.forContent(body), ...body }));
    if (v) { key.done(); onDone(v.caseId); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('supOpenDo')} onSubmit={go}>
      <Field label={t('supTicket')}>{(id) => <input id={id} value={f.ticketRef} onChange={(e) => setF({ ...f, ticketRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('supCategory')}>{(id) => <select id={id} value={f.category} onChange={(e) => setF({ ...f, category: e.target.value })}>{CATEGORIES.map((c) => <option key={c} value={c}>{t(`supc.${c}` as Key)}</option>)}</select>}</Field>
      <Field label={t('supSeverity')}>{(id) => <select id={id} value={f.severity} onChange={(e) => setF({ ...f, severity: e.target.value })}>{SEVERITIES.map((c) => <option key={c} value={c}>{t(`supv.${c}` as Key)}</option>)}</select>}</Field>
      <Field label={t('supSummary')} hint={t('supSummaryHint')}>{(id) => <textarea id={id} value={f.summary} onChange={(e) => setF({ ...f, summary: e.target.value })} required maxLength={2000} />}</Field>
      <Field label={t('supAttachment')}>{(id) => <input id={id} value={f.attachmentRef} onChange={(e) => setF({ ...f, attachmentRef: e.target.value })} pattern={REF} />}</Field>
      <Field label={t('supRedaction')} hint={t('supRedactionHint')}>{(id) => <input id={id} value={f.redactionRef} onChange={(e) => setF({ ...f, redactionRef: e.target.value })} pattern={REF} required={!!f.attachmentRef} />}</Field>
      {act.status}
    </Form>
  );
}
const FILTERS = { status: oneOf(STATUSES) };

export function SupportIncidentsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const [{ status }, setFilters] = useUrlFilters(FILTERS);
  const setStatus = (v: string) => setFilters({ status: v });
  const [search, setSearch] = useState('');
  const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(search ? { search } : {}) }).toString();
  const list = usePagedList<SupportCase>(`${B}/cases${qs ? `?${qs}` : ''}`, 15);
  return (
    <Page areaKey="supportIncidents" kind="workspace" title={t('nav.supportIncidents')} description={t('desc.supportIncidents')}>
      <ReportBoard<Rep> areaKey="supportIncidents" charts={(r) => [
        { title: t('opsAnswersInTime'), rows: [{ label: t('supRepWithin'), value: r.withinSla, tone: 'ok' }, { label: t('supRepBreached'), value: r.breached, tone: 'act' }, { label: t('supRepOpen'), value: r.open, tone: 'wait' }, { label: t('sups.RESOLVED'), value: r.resolved }],
          note: r.meanHoursToResponse === null ? undefined : `${t('supRepMean')}: ${r.meanHoursToResponse} h` },
        { title: t('supRecurring'), empty: t('supNoRecurring'), rows: (r.recurring ?? []).map((x) => ({ label: t(`supc.${x.category}` as Key), value: x.cases })) }]} />
      <Section title={t('supList')}>
        <FilterBar>
          <Field label={t('supStatus')}>{(id) => <select id={id} value={status} onChange={(e) => setStatus(e.target.value)}><option value="">{t('supAll')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`sups.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('supSearch')}>{(id) => <input id={id} type="search" value={search} onChange={(e) => setSearch(e.target.value)} maxLength={200} />}</Field>
        </FilterBar>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('supNone')}</p> : (
          <Table paged caption={t('supList')} head={[t('supTicket'), t('supCategory'), t('supSeverity'), t('supCreated'), t('supStatus'), t('actions')]}
            rows={rows.map((x) => [<span key="t"><strong>{x.ticketRef}</strong><span className="ops-sub">{x.summary}</span></span>, t(`supc.${x.category}` as Key), <StatusBadge key="v" text={t(`supv.${x.severity}` as Key)} tone={SEV[x.severity] ?? 'neutral'} />, when(x.createdAt, lang), <Stage key="s" s={x.status} />, <Link key={x.caseId} className="btn small" to={paths.record('supportIncidents', x.caseId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('support.incidents.open') && <Entry title={t('supOpenTitle')}><OpenForm onDone={(id) => nav(paths.record('supportIncidents', id))} /></Entry>}
      <PageNote>{t('supNote')}</PageNote>
    </Page>
  );
}

export function SupportIncidentsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<SupportCase>('GET', `${B}/cases/${rid}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<SupportCase | null>(null);
  const [cls, setCls] = useState({ category: '', severity: '', routeRef: '', responsePlanRef: '' });
  const [acc, setAcc] = useState({ scopeRef: '', minutes: '60', justificationRef: '' });
  const [approvalRef, setApprovalRef] = useState('');
  const [reasonCode, setReasonCode] = useState('');
  const [closureRef, setClosureRef] = useState('');
  const v = cur ?? rec.data;
  const send = async (path: string, body: unknown) => { const r = await step.run(() => api<SupportCase>('POST', `${B}/cases/${rid}/${path}`, body)); if (r) setCur(r); };
  const handle = can('support.incidents.handle');
  const category = cls.category || v?.category || 'GENERAL';
  const [live, setLive] = useState<boolean | null>(null);
  const scope = v?.accessStatus === 'GRANTED' ? v.accessScopeRef : null;
  useEffect(() => {
    setLive(null);
    if (!scope) return;
    let on = true;
    api<{ active: boolean }>('GET', `${B}/cases/${rid}/access/active?scopeRef=${encodeURIComponent(scope)}`).then((r) => { if (on) setLive(r.active); }, () => { if (on) setLive(false); });
    return () => { on = false; };
  }, [rid, scope]);
  return (
    <Page areaKey="supportIncidents" kind="record" title={t('recordTitle', { area: t('nav.supportIncidents') })} recordLabel={v ? v.ticketRef : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.ticketRef}>
          {v.category === 'SECURITY' && <Notice kind="warning" role="status">{t('supSecurityNote', { ref: v.responsePlanRef ?? '—' })}</Notice>}
          <dl className="facts across">
            <div><dt>{t('supStatus')}</dt><dd><Stage s={v.status} /></dd></div>
            <div><dt>{t('supCategory')}</dt><dd>{t(`supc.${v.category}` as Key)}</dd></div>
            <div><dt>{t('supSeverity')}</dt><dd>{t(`supv.${v.severity}` as Key)}</dd></div>
            <div className="wide"><dt>{t('supSummary')}</dt><dd>{v.summary}</dd></div>
            <div><dt>{t('supAttachment')}</dt><dd>{v.attachmentRef ? `${v.attachmentRef} (${v.redactionRef})` : '—'}</dd></div>
            <div><dt>{t('supRoute')}</dt><dd>{readable(v.routeRef)}</dd></div>
            <div><dt>{t('supAccess')}</dt><dd>{t(`supa.${v.accessStatus}` as Key)}{v.accessScopeRef ? ` · ${v.accessScopeRef}` : ''}{v.accessExpiresAt ? ` · ${t('supUntil')} ${when(v.accessExpiresAt, lang)}` : ''}</dd></div>
            {v.accessStatus === 'GRANTED' && <><div><dt>{t('supSession')}</dt><dd>{live === null ? '…' : t(live ? 'supSessionLive' : 'supSessionEnded')}</dd></div></>}
            <div><dt>{t('supClosure')}</dt><dd>{v.closureRef ?? '—'}</dd></div>
            <div><dt>{t('supOpenedBy')}</dt><dd>{personText(v.openedBy)}</dd></div>
            <div><dt>{t('supCreated')}</dt><dd>{when(v.createdAt, lang)}</dd></div>
          </dl>
          {step.status}
        </Section>
        {handle && v.status !== 'RESOLVED' && (
          <Section title={t('supClassifyTitle')}>
            <Form busy={step.busy} submitLabel={t('supClassifyDo')} onSubmit={() => send('classify', { category, severity: cls.severity || v.severity, routeRef: cls.routeRef, responsePlanRef: cls.responsePlanRef || null })}>
              <Field label={t('supCategory')}>{(fid) => <select id={fid} value={category} onChange={(e) => setCls({ ...cls, category: e.target.value })}>{CATEGORIES.map((c) => <option key={c} value={c}>{t(`supc.${c}` as Key)}</option>)}</select>}</Field>
              <Field label={t('supSeverity')}>{(fid) => <select id={fid} value={cls.severity || v.severity} onChange={(e) => setCls({ ...cls, severity: e.target.value })}>{SEVERITIES.map((c) => <option key={c} value={c}>{t(`supv.${c}` as Key)}</option>)}</select>}</Field>
              <Field label={t('supRoute')}>{(fid) => <input id={fid} value={cls.routeRef} onChange={(e) => setCls({ ...cls, routeRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('supPlan')} hint={t('supPlanHint')}>{(fid) => <input id={fid} value={cls.responsePlanRef} onChange={(e) => setCls({ ...cls, responsePlanRef: e.target.value })} required={category === 'SECURITY'} pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {handle && v.status === 'CLASSIFIED' && (v.accessStatus === 'NONE' || v.accessStatus === 'REVOKED' || v.accessStatus === 'EXPIRED') && (
          <Section title={t('supAccessTitle')}>
            <p className="muted">{t('supAccessNote')}</p>
            <Form busy={step.busy} submitLabel={t('supAccessDo')} onSubmit={() => send('access', { scopeRef: acc.scopeRef, minutes: Number(acc.minutes), justificationRef: acc.justificationRef })}>
              <Field label={t('supScope')}>{(fid) => <input id={fid} value={acc.scopeRef} onChange={(e) => setAcc({ ...acc, scopeRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('supMinutes')}>{(fid) => <input id={fid} type="number" min={1} max={480} value={acc.minutes} onChange={(e) => setAcc({ ...acc, minutes: e.target.value })} required />}</Field>
              <Field label={t('supJustification')}>{(fid) => <input id={fid} value={acc.justificationRef} onChange={(e) => setAcc({ ...acc, justificationRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {can('support.incidents.access.approve') && v.status === 'CLASSIFIED' && v.accessStatus === 'REQUESTED' && (
          <Section title={t('supApproveTitle')}>
            <Form busy={step.busy} submitLabel={t('supApproveDo')} onSubmit={() => send('access/approve', { approvalRef })}>
              <Field label={t('supApprovalRef')}>{(fid) => <input id={fid} value={approvalRef} onChange={(e) => setApprovalRef(e.target.value)} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {can('support.incidents.access.revoke') && (v.accessStatus === 'REQUESTED' || v.accessStatus === 'GRANTED' || v.accessStatus === 'EXPIRED') && (
          <Section title={t('supRevokeTitle')}>
            <Form busy={step.busy} confirm submitLabel={t('supRevokeDo')} onSubmit={() => send('access/revoke', { reasonCode })}>
              <Field label={t('supReason')}>{(fid) => <input id={fid} value={reasonCode} onChange={(e) => setReasonCode(e.target.value)} required pattern={CODE} />}</Field>
            </Form>
          </Section>)}
        {handle && v.status === 'CLASSIFIED' && (
          <Section title={t('supResolveTitle')}>
            <p className="muted">{t('supResolveNote')}</p>
            <Form busy={step.busy} submitLabel={t('supResolveDo')} onSubmit={() => send('resolve', { closureRef })}>
              <Field label={t('supClosure')}>{(fid) => <input id={fid} value={closureRef} onChange={(e) => setClosureRef(e.target.value)} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        <Section title={t('supTimeline')}>
          {(v.timeline ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('supTimeline')} head={[t('what'), t('who'), t('when'), t('supEvidence')]}
              rows={(v.timeline ?? []).map((e) => [t(`supe.${e.type}` as Key), personText(e.actor), when(e.at, lang), [e.scopeRef, e.evidenceRef, e.minutes ? `${e.minutes} min` : null].filter(Boolean).join(' · ') || '—'])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function SupportIncidentsReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${B}/report`));
  return (
    <Page areaKey="supportIncidents" kind="reports" title={t('reportsTitle', { area: t('nav.supportIncidents') })}>
      <Async load={r}>{(x) => (<>
        <Section title={t('supSummaryTitle')}>
          <p className="muted">{t('supWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : '—'} · {t('supDefinition')}: {x.definitionVersion}</p>
          <Table caption={t('supSummaryTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('supRepCases'), String(x.cases)], [t('supRepOpen'), String(x.open)], [t('sups.RESOLVED'), String(x.resolved)],
            [t('supRepResponded'), String(x.responded)], [t('supRepWithin'), String(x.withinSla)], [t('supRepBreached'), String(x.breached)],
            [t('supRepMean'), x.meanHoursToResponse === null ? t('supNotYet') : `${x.meanHoursToResponse} h`], [t('supRepSecurity'), String(x.securityIncidents)], [t('supRepGrants'), String(x.accessGrants)]]} />
        </Section>
        <Section title={t('supRecurring')}>
          {(x.recurring ?? []).length === 0 ? <p className="muted">{t('supNoRecurring')}</p> : (
            <Table caption={t('supRecurring')} head={[t('supCategory'), t('sumCount')]} numeric={[1]} rows={(x.recurring ?? []).map((c) => [t(`supc.${c.category}` as Key), String(c.cases)])} />)}
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${B}/report/export`} filename="support-incidents-report.csv" />}
    </Page>
  );
}
