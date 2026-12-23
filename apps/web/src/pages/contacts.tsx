import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiPageBody, explain, pagedPath } from '../api';
import { Async, EmptyState, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { dayOf, who } from '../names';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { conditionText, loc } from '../format';

interface Contact {
  contactId: string; incidentId: string; personLink: string; exposureDate: string; exposureKind: string; purposeRef: string; assignee: string | null; outcome: string | null; outcomeAt: string | null;
  escalated: boolean; escalatedAt: string | null; escalationAcknowledgedAt: string | null; createdAt: string; purposeVersion: number | null;
}
interface SetView { incidentId: string; incidentRef: string; conditionCode: string; retentionUntil: string; restricted: boolean; closedAt: string | null; contacts: number; assigned: number }
interface IncidentContacts { set: SetView; contacts: Contact[] }
interface Incident { incidentId: string; incidentRef: string; conditionCode: string; status: string }
interface Rep { sets: number; restrictedSets: number; contacts: number; assigned: number; followedUp: number; unreachable: number; escalations: number; escalationsAcknowledged: number; completionPercent: number | null; meanEscalationHours: number | null }

const C = '/surveillance/contacts';
const KINDS = ['HOUSEHOLD', 'HEALTHCARE', 'COMMUNITY', 'TRAVEL', 'OCCUPATIONAL', 'OTHER'];
const OUTCOMES = ['REACHED', 'UNREACHABLE', 'SYMPTOMATIC', 'CLEARED'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const oTone = (s: string | null) => (s === 'SYMPTOMATIC' ? 'danger' : s === 'UNREACHABLE' ? 'warning' : s === 'REACHED' || s === 'CLEARED' ? 'success' : 'neutral') as 'danger' | 'warning' | 'success' | 'neutral';
function Outcome({ s }: { s: string | null }) { const { t } = useSession(); return <StatusBadge text={s ? t(`cto.${s}` as Key) : t('ctNoOutcome')} tone={oTone(s)} />; }

function ContactRows({ rows }: { rows: Contact[] }) { // always a keyset page (or more): the Pager sits with the caller
  const { t } = useSession();
  const step = (c: Contact) => (c.escalated && !c.escalationAcknowledgedAt ? 'ACK' : !c.assignee ? 'ASSIGN_TRACER' : !c.outcome || c.outcome === 'UNREACHABLE' ? 'TRACE' : null);
  return rows.length === 0 ? <p className="muted">{t('ctNoContacts')}</p> : (
    <Table paged caption={t('ctContacts')} head={[t('ctPersonShort'), t('ctExposureDate'), t('ctKind'), t('ctAssignee'), t('ctOutcome'), t('sv.next'), t('actions')]}
      rows={rows.map((c) => [<Clip key="p">{c.personLink}</Clip>, <When key="w6" at={c.exposureDate} />, t(`ctk.${c.exposureKind}` as Key), c.assignee ? who(c.assignee) : t('ctUnassigned'), <Outcome key="o" s={c.outcome} />, <Step key="n" of={step(c)} />,
        <Link key={c.contactId} className="btn small" to={paths.record('surveillanceContacts', c.contactId)}>{t('openRecord')}</Link>])} />);
}

function RecordForm({ onDone }: { onDone: (id: string) => void }) {
  const { t, lang } = useSession();
  const key = useRequestKey();
  const incs = usePagedList<Incident>('/surveillance/outbreaks/incidents');
  const rec = useAction();
  const [f, setF] = useState({ incidentId: '', personLink: '', exposureDate: new Date().toISOString().slice(0, 10), exposureKind: 'HOUSEHOLD', purposeRef: '', retentionUntil: '' });
  const go = async () => {
    const contactId = key.forContent(f); const { incidentId, retentionUntil, ...rest } = f;
    const v = await rec.run(() => api<Contact>('POST', `${C}/incidents/${encodeURIComponent(incidentId)}/contacts`, { contactId, ...rest, retentionUntil: retentionUntil || null }));
    if (v) { key.done(); onDone(v.contactId); }
  };
  return (<>
    <Async load={incs}>{(rows) => {
      const live = rows.filter((i) => i.status === 'INVESTIGATING' || i.status === 'CONFIRMED');
      return live.length === 0 ? <p className="muted">{t('ctNoIncidents')}</p> : (
        <Form busy={rec.busy} submitLabel={t('ctRecordDo')} onSubmit={go}>
          <Field label={t('ctIncident')}>{(id) => <select id={id} value={f.incidentId} onChange={(e) => setF({ ...f, incidentId: e.target.value })} required><option value="">—</option>{live.map((i) => <option key={i.incidentId} value={i.incidentId}>{i.incidentRef} · {conditionText(i.conditionCode, lang)}</option>)}</select>}</Field>
          <Field label={t('ctPerson')}>{(id) => <input id={id} value={f.personLink} onChange={(e) => setF({ ...f, personLink: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
          <Field label={t('ctExposureDate')}>{(id) => <input id={id} type="date" value={f.exposureDate} onChange={(e) => setF({ ...f, exposureDate: e.target.value })} required />}</Field>
          <Field label={t('ctKind')}>{(id) => <select id={id} value={f.exposureKind} onChange={(e) => setF({ ...f, exposureKind: e.target.value })}>{KINDS.map((k) => <option key={k} value={k}>{t(`ctk.${k}` as Key)}</option>)}</select>}</Field>
          <Field label={t('ctPurpose')}>{(id) => <input id={id} value={f.purposeRef} onChange={(e) => setF({ ...f, purposeRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('ctRetention')} hint={t('ctRetentionHint')}>{(id) => <input id={id} type="date" value={f.retentionUntil} onChange={(e) => setF({ ...f, retentionUntil: e.target.value })} />}</Field>
        </Form>);
    }}</Async>
    {incs.hasMore && <Pager list={incs} count={incs.data?.length ?? 0} />}
  </>);
}

/** The contacts of one incident, asked for only when somebody opens them: each opening is a logged look at people. */
function SetContacts({ s }: { s: SetView }) {
  const { t, lang } = useSession();
  const [open, setOpen] = useState<IncidentContacts | null>(null);
  const [next, setNext] = useState<string | null>(null);
  const [more, setMore] = useState({ busy: false, error: null as string | null });
  const base = `${C}/incidents/${encodeURIComponent(s.incidentId)}`;
  // The body is the set with one page of its contacts; the next page's cursor travels in the X-Next-Cursor header.
  const first = useLoad(() => apiPageBody<IncidentContacts>(pagedPath(base, null, 15)), [base]);
  const shown = open ?? first.data?.body ?? null;
  const cursor = open ? next : first.data?.next ?? null;
  const loadMore = async () => {
    if (!cursor || !shown || more.busy) return;
    setMore({ busy: true, error: null });
    try { const r = await apiPageBody<IncidentContacts>(pagedPath(base, cursor, 15)); setOpen({ ...shown, contacts: [...shown.contacts, ...(r.body?.contacts ?? [])] }); setNext(r.next); setMore({ busy: false, error: null }); }
    catch (e) { setMore({ busy: false, error: explain(e, lang) }); }
  };
  return (
    <Section title={`${t('ctContacts')} · ${s.incidentRef}`}>
      <Async load={first}>{() => shown && <><ContactRows rows={shown.contacts} /><Pager list={{ hasMore: cursor !== null, loadMore, loadingMore: more.busy, moreError: more.error }} count={shown.contacts.length} /></>}</Async>
    </Section>
  );
}

const contactCharts = (r: Rep, t: ReturnType<typeof useSession>['t']): Chart[] => [
  { title: t('sv.followUp'), max: r.contacts || undefined, bars: [{ label: t('ctRepAssigned'), value: r.assigned }, { label: t('ctRepFollowed'), value: r.followedUp, tone: 'ok' }, { label: t('ctRepUnreachable'), value: r.unreachable, tone: 'wait' }] },
  { title: t('sv.escalations'), bars: [{ label: t('ctRepEsc'), value: r.escalations }, { label: t('sv.escWaiting'), value: Math.max(0, r.escalations - r.escalationsAcknowledged), tone: 'act' }] },
];

export function ContactsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const sets = usePagedList<SetView>(`${C}/sets`, 15);
  const mine = usePagedList<Contact>(can('surveillance.contacts.outcome') ? `${C}/assigned` : null, 15);
  const [chosen, setChosen] = useState<SetView | null>(null);
  const close = useAction();
  const doClose = async (s: SetView) => { const r = await close.run(() => api<SetView>('POST', `${C}/incidents/${encodeURIComponent(s.incidentId)}/close`, { reasonCode: 'retention_elapsed' })); if (r) sets.reload(); };
  return (
    <Page areaKey="surveillanceContacts" kind="workspace" title={t('nav.surveillanceContacts')} description={t('desc.surveillanceContacts')}>
      <ReportTop<Rep> areaKey="surveillanceContacts" charts={(r) => contactCharts(r, t)} />
      {can('surveillance.contacts.outcome') && (
        <Section title={t('ctMine')}><Async load={mine}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ctNoMine')}</p> : <ContactRows rows={rows} />)}</Async><Pager list={mine} count={mine.data?.length ?? 0} /></Section>)}
      <Section title={t('ctSets')}>
        <Async load={sets}>{(rows) => (rows.length === 0 ? <EmptyState title={t('sv.emptyContacts')}>{t('sv.emptyContactsText')}</EmptyState> : (
          <Table paged caption={t('ctSets')} head={[t('obRef'), t('obCondition'), t('ctSetContacts'), t('ctSetAssigned'), t('ctSetRetention'), t('ctStatus'), t('actions')]} numeric={[2, 3]}
            rows={rows.map((s) => [s.incidentRef, conditionText(s.conditionCode, lang), s.contacts.toLocaleString(loc(lang)), s.assigned.toLocaleString(loc(lang)), <When key="w7" at={s.retentionUntil} />,
              <StatusBadge key="b" text={s.closedAt ? t('ctClosed') : s.restricted ? t('ctRestricted') : t('ctActive')} tone={s.restricted ? 'warning' : 'success'} />,
              <span key="a" className="row-actions"><button type="button" className="btn small" aria-pressed={chosen?.incidentId === s.incidentId} aria-label={`${t('ctShow')} ${s.incidentRef}`} onClick={() => setChosen(s)}>{t('ctShow')}</button>
                {can('surveillance.contacts.close') && s.restricted && !s.closedAt && <ConfirmButton label={t('ctClose')} disabled={close.busy} onConfirm={() => doClose(s)} />}</span>])} />))}</Async>
        <Pager list={sets} count={sets.data?.length ?? 0} />{close.status}
      </Section>
      {chosen && <SetContacts key={chosen.incidentId} s={chosen} />}
      {can('surveillance.contacts.create') && can('surveillance.outbreaks.read') && (
        <Entry title={t('ctRecordTitle')}><RecordForm onDone={(id) => nav(paths.record('surveillanceContacts', id))} /></Entry>)}
      <PurposeSection onRetention={sets.reload} />
      <Foot>{t('ctNote')}</Foot>
    </Page>
  );
}

interface Purpose { purposeId: string; purposeRef: string; version: number; description: string; legalBasis: string; maxRetentionDays: number; proposedBy: string; state: string; inForce: boolean }
function PurposeSection({ onRetention }: { onRetention: () => void }) {
  const { t, can } = useSession();
  const list = usePagedList<Purpose>(`${C}/purposes`);
  const propose = useAction(); const decide = useAction(); const run = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ purposeRef: '', description: '', legalBasis: '', maxRetentionDays: '90' });
  const [approval, setApproval] = useState('');
  const [closed, setClosed] = useState<number | null>(null);
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const purposeId = key.forContent(f);
    const v = await propose.run(() => api<Purpose>('POST', `${C}/purposes`, { ...f, purposeId, maxRetentionDays: Number(f.maxRetentionDays) }));
    if (v) { key.done(); list.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Purpose>('POST', `${C}/purposes/${id}/decision`, { decision, approvalRef: approval })); if (r) list.reload(); };
  const retention = async () => { const r = await run.run(() => api<{ closed: number }>('POST', `${C}/retention-runs`)); if (r) { setClosed(r.closed); onRetention(); } };
  return (
    <>
    <Section title={t('ctPuTitle')}>
      {can('surveillance.contacts.purposes.decide') && (list.data ?? []).some((p) => p.state === 'PROPOSED') && <Field label={t('ctPuApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={list}>{(rows) => (
        <Table paged caption={t('ctPuTitle')} head={[t('ctPurpose'), t('ctPuVersion'), t('ctPuDescription'), t('ctPuLegal'), t('ctPuMaxDays'), t('ctStatus'), ...(can('surveillance.contacts.purposes.decide') ? [t('actions')] : [])]}
          rows={rows.map((p) => [p.purposeRef,
            <span key="v">{`v${p.version}`}{p.inForce ? <> <strong>{t('ctPuInForce')}</strong></> : p.state === 'APPROVED' ? <span className="muted"> {t('ctPuReplaced')}</span> : null}</span>,
            p.description, p.legalBasis, String(p.maxRetentionDays),
            <StatusBadge key="s" text={t(`ctPu${p.state}` as 'ctPuPROPOSED')} tone={p.state === 'APPROVED' ? 'success' : p.state === 'REJECTED' ? 'danger' : 'warning'} />,
            p.state === 'PROPOSED' && can('surveillance.contacts.purposes.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.purposeId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.purposeId, 'REJECT')}>{t('reject')}</button></span> : ''].slice(0, can('surveillance.contacts.purposes.decide') ? undefined : -1))} />
      )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      {decide.status}
      {can('surveillance.contacts.close') && (<>
        <p className="muted">{t('ctRetentionHelp')}</p>
        <button className="btn" disabled={run.busy} onClick={retention}>{t('ctRetentionRun')}</button>
        {closed !== null && <p role="status">{t('ctRetentionDone')}: <strong>{closed}</strong></p>}
        {run.status}
      </>)}
      <p className="muted">{t('ctPuHelp')}</p>
    </Section>
    {can('surveillance.contacts.purposes.propose') && (
      <Entry title={t('sv.newPurpose')}>
        <Form busy={propose.busy} submitLabel={t('ctPuPropose')} onSubmit={submit}>
          <Field label={t('ctPuRef')}>{(id) => <input id={id} value={f.purposeRef} onChange={set('purposeRef')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('ctPuDescription')}>{(id) => <textarea id={id} value={f.description} onChange={set('description')} required maxLength={2000} rows={3} />}</Field>
          <Field label={t('ctPuLegal')}>{(id) => <input id={id} value={f.legalBasis} onChange={set('legalBasis')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('ctPuMaxDays')}>{(id) => <input id={id} type="number" min={1} max={3650} value={f.maxRetentionDays} onChange={set('maxRetentionDays')} required />}</Field>
        </Form>{propose.status}
      </Entry>)}
    </>
  );
}

export function ContactsRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const cid = encodeURIComponent(id ?? '');
  const load = useLoad(() => api<Contact>('GET', `${C}/${cid}`), [id]);
  const step = useAction();
  const assignKey = useRequestKey(); const outcomeKey = useRequestKey();
  const [cur, setCur] = useState<Contact | null>(null);
  const [tracer, setTracer] = useState('');
  const [o, setO] = useState({ outcome: 'REACHED', noteRef: '' });
  const v = cur ?? load.data;
  const send = async (path: string, body: unknown, after?: () => void) => { const r = await step.run(() => api<Contact>('POST', `${C}/${cid}/${path}`, body)); if (r) { setCur(r); after?.(); } };
  return (
    <Page areaKey="surveillanceContacts" kind="record" title={t('recordTitle', { area: t('nav.surveillanceContacts') })} recordLabel={v ? v.personLink : undefined}>
      <Async load={load}>{() => null}</Async>
      {v && (<>
        <Section title={v.personLink}>
          {v.escalated && !v.escalationAcknowledgedAt && <Notice kind="warning" role="status">{t('ctEscalated')}</Notice>}
          <dl className="facts sb-facts">
            <div><dt>{t('ctExposureDate')}</dt><dd>{dayOf(v.exposureDate, lang)}</dd></div><div><dt>{t('ctKind')}</dt><dd>{t(`ctk.${v.exposureKind}` as Key)}</dd></div>
            <div><dt>{t('ctPurposeIs')}</dt><dd>{v.purposeRef}</dd></div><div><dt>{t('ctPurposeVersion')}</dt><dd>{v.purposeVersion ? `v${v.purposeVersion}` : '—'}</dd></div><div><dt>{t('ctAssignee')}</dt><dd>{v.assignee ? who(v.assignee) : t('ctUnassigned')}</dd></div>
            <div><dt>{t('ctOutcome')}</dt><dd><Outcome s={v.outcome} /></dd></div>
            <div><dt>{t('ctEscalation')}</dt><dd>{v.escalated ? (v.escalationAcknowledgedAt ? `${t('ctAcked')} · ${when(v.escalationAcknowledgedAt, lang)}` : t('ctEscalated')) : t('ctNotEscalated')}</dd></div>
          </dl>
          {can('surveillance.contacts.acknowledge') && v.escalated && !v.escalationAcknowledgedAt && <div className="row-actions"><button className="btn small" disabled={step.busy} onClick={() => send('escalation/acknowledge', {})}>{t('ctAck')}</button></div>}
          {step.status}
        </Section>
        {can('surveillance.contacts.outcome') && v.assignee === subject && (
          <Section title={t('ctOutcomeTitle')}>
            <Notice kind="info" role="note">{t('ctSymptomNote')}</Notice>
            <Form busy={step.busy} submitLabel={t('ctOutcomeDo')} onSubmit={() => send('outcomes', { outcomeId: outcomeKey.forContent(o), outcome: o.outcome, noteRef: o.noteRef || null }, () => { outcomeKey.done(); setO({ outcome: 'REACHED', noteRef: '' }); })}>
              <Field label={t('ctOutcomeSel')}>{(fid) => <select id={fid} value={o.outcome} onChange={(e) => setO({ ...o, outcome: e.target.value })}>{OUTCOMES.map((k) => <option key={k} value={k}>{t(`cto.${k}` as Key)}</option>)}</select>}</Field>
              <Field label={t('ctNoteRef')}>{(fid) => <input id={fid} value={o.noteRef} onChange={(e) => setO({ ...o, noteRef: e.target.value })} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>
          </Section>)}
        {can('surveillance.contacts.assign') && (
          <Section title={t('ctAssignTitle')}>
            <Form busy={step.busy} submitLabel={t('ctAssignDo')} onSubmit={() => send('assignments', { assignmentId: assignKey.forContent({ tracer }), assignee: tracer }, () => { assignKey.done(); setTracer(''); })}>
              <Field label={t('ctTracerId')}>{(fid) => <input id={fid} value={tracer} onChange={(e) => setTracer(e.target.value)} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            </Form>
          </Section>)}
      </>)}
    </Page>
  );
}

export function ContactsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${C}/report`));
  const num = (v: number | null, suffix = '') => (v === null ? '—' : `${v}${suffix}`);
  return (
    <Page areaKey="surveillanceContacts" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceContacts') })}>
      <Async load={r}>{(x) => (<>
        <Side>{contactCharts(x, t).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Section title={t('ctSummary')}>
          <Table caption={t('ctSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('ctRepSets'), String(x.sets)], [t('ctRepRestricted'), String(x.restrictedSets)], [t('ctRepContacts'), String(x.contacts)], [t('ctRepAssigned'), String(x.assigned)],
            [t('ctRepFollowed'), String(x.followedUp)], [t('ctRepUnreachable'), String(x.unreachable)], [t('ctRepRate'), num(x.completionPercent, ' %')], [t('ctRepEsc'), String(x.escalations)],
            [t('ctRepAck'), String(x.escalationsAcknowledged)], [t('ctRepLatency'), num(x.meanEscalationHours, ' h')]]} />
        </Section></>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${C}/report/export`} filename="contacts-report.csv" help="ctExportHelp" /></Entry>
      <Foot>{t('ctRepNote')}</Foot>
    </Page>
  );
}
