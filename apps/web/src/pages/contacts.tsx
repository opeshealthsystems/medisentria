import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll, apiPageBody, explain, pagedPath } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { conditionText } from '../format';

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
  return rows.length === 0 ? <p className="muted">{t('ctNoContacts')}</p> : (
    <Table paged caption={t('ctContacts')} head={[t('ctPersonShort'), t('ctExposureDate'), t('ctKind'), t('ctAssignee'), t('ctOutcome'), t('actions')]}
      rows={rows.map((c) => [c.personLink, c.exposureDate, t(`ctk.${c.exposureKind}` as Key), c.assignee ?? t('ctUnassigned'), <Outcome key="o" s={c.outcome} />,
        <Link key={c.contactId} className="btn small" to={paths.record('surveillanceContacts', c.contactId)}>{t('openRecord')}</Link>])} />);
}

function RecordForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const incs = useLoad(() => apiAll<Incident>('/surveillance/outbreaks/incidents'));
  const rec = useAction();
  const [f, setF] = useState({ incidentId: '', personLink: '', exposureDate: new Date().toISOString().slice(0, 10), exposureKind: 'HOUSEHOLD', purposeRef: '', retentionUntil: '' });
  const go = async () => {
    const contactId = key.forContent(f); const { incidentId, retentionUntil, ...rest } = f;
    const v = await rec.run(() => api<Contact>('POST', `${C}/incidents/${encodeURIComponent(incidentId)}/contacts`, { contactId, ...rest, retentionUntil: retentionUntil || null }));
    if (v) { key.done(); onDone(v.contactId); }
  };
  return (
    <Async load={incs}>{(rows) => {
      const live = rows.filter((i) => i.status === 'INVESTIGATING' || i.status === 'CONFIRMED');
      return live.length === 0 ? <p className="muted">{t('ctNoIncidents')}</p> : (
        <Form busy={rec.busy} submitLabel={t('ctRecordDo')} onSubmit={go}>
          <Field label={t('ctIncident')}>{(id) => <select id={id} value={f.incidentId} onChange={(e) => setF({ ...f, incidentId: e.target.value })} required><option value="">—</option>{live.map((i) => <option key={i.incidentId} value={i.incidentId}>{i.incidentRef} · {i.conditionCode}</option>)}</select>}</Field>
          <Field label={t('ctPerson')}>{(id) => <input id={id} value={f.personLink} onChange={(e) => setF({ ...f, personLink: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
          <Field label={t('ctExposureDate')}>{(id) => <input id={id} type="date" value={f.exposureDate} onChange={(e) => setF({ ...f, exposureDate: e.target.value })} required />}</Field>
          <Field label={t('ctKind')}>{(id) => <select id={id} value={f.exposureKind} onChange={(e) => setF({ ...f, exposureKind: e.target.value })}>{KINDS.map((k) => <option key={k} value={k}>{t(`ctk.${k}` as Key)}</option>)}</select>}</Field>
          <Field label={t('ctPurpose')}>{(id) => <input id={id} value={f.purposeRef} onChange={(e) => setF({ ...f, purposeRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('ctRetention')} hint={t('ctRetentionHint')}>{(id) => <input id={id} type="date" value={f.retentionUntil} onChange={(e) => setF({ ...f, retentionUntil: e.target.value })} />}</Field>
        </Form>);
    }}</Async>
  );
}

function SetCard({ s, onClosed }: { s: SetView; onClosed: () => void }) {
  const { t, can } = useSession();
  const [open, setOpen] = useState<IncidentContacts | null>(null);
  const [next, setNext] = useState<string | null>(null);
  const [more, setMore] = useState({ busy: false, error: null as string | null });
  const { lang } = useSession();
  const show = useAction(); const close = useAction();
  const base = `${C}/incidents/${encodeURIComponent(s.incidentId)}`;
  // The body is the set with one page of its contacts; the next page's cursor travels in the X-Next-Cursor header.
  const load = async () => { const r = await show.run(() => apiPageBody<IncidentContacts>(base)); if (r?.body) { setOpen(r.body); setNext(r.next); } };
  const loadMore = async () => {
    if (!next || more.busy) return;
    setMore({ busy: true, error: null });
    try { const r = await apiPageBody<IncidentContacts>(pagedPath(base, next)); if (r.body) setOpen((cur) => (cur ? { ...cur, contacts: [...cur.contacts, ...r.body!.contacts] } : r.body)); setNext(r.next); setMore({ busy: false, error: null }); }
    catch (e) { setMore({ busy: false, error: explain(e, lang) }); }
  };
  const doClose = async () => { const r = await close.run(() => api<SetView>('POST', `${C}/incidents/${encodeURIComponent(s.incidentId)}/close`, { reasonCode: 'retention_elapsed' })); if (r) onClosed(); };
  return (
    <>
      <div className="row-actions">
        <button className="btn small" disabled={show.busy} onClick={load} aria-label={`${t('ctShow')} ${s.incidentRef}`}>{t('ctShow')}</button>
        {can('surveillance.contacts.close') && s.restricted && !s.closedAt && <ConfirmButton label={t('ctClose')} disabled={close.busy} onConfirm={doClose} />}
      </div>
      {show.status}{close.status}
      {open && <><ContactRows rows={open.contacts} /><Pager list={{ hasMore: next !== null, loadMore, loadingMore: more.busy, moreError: more.error }} count={open.contacts.length} /></>}
    </>
  );
}

export function ContactsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const sets = usePagedList<SetView>(`${C}/sets`);
  const mine = usePagedList<Contact>(can('surveillance.contacts.outcome') ? `${C}/assigned` : null);
  return (
    <Page areaKey="surveillanceContacts" kind="workspace" title={t('nav.surveillanceContacts')} description={t('desc.surveillanceContacts')}>
      <Notice kind="info" role="note">{t('ctNote')}</Notice>
      {can('surveillance.contacts.create') && can('surveillance.outbreaks.read') && (
        <Section title={t('ctRecordTitle')}><RecordForm onDone={(id) => nav(paths.record('surveillanceContacts', id))} /></Section>)}
      {can('surveillance.contacts.outcome') && (
        <Section title={t('ctMine')}><Async load={mine}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ctNoMine')}</p> : <ContactRows rows={rows} />)}</Async><Pager list={mine} count={mine.data?.length ?? 0} /></Section>)}
      <Section title={t('ctSets')}>
        <Async load={sets}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ctNoSets')}</p> : (
          <>{rows.map((s) => (
            <div key={s.incidentId} className="subsection" role="group" aria-label={s.incidentRef}>
              <h3>{s.incidentRef} · {conditionText(s.conditionCode, lang)}</h3>
              <dl className="facts">
                <dt>{t('ctSetRetention')}</dt><dd>{s.retentionUntil}</dd>
                <dt>{t('ctSetContacts')}</dt><dd>{s.contacts}</dd><dt>{t('ctSetAssigned')}</dt><dd>{s.assigned}</dd>
                <dt>{t('ctStatus')}</dt><dd><StatusBadge text={s.closedAt ? t('ctClosed') : s.restricted ? t('ctRestricted') : t('ctActive')} tone={s.restricted ? 'warning' : 'success'} /></dd>
              </dl>
              <SetCard s={s} onClosed={sets.reload} />
            </div>))}</>))}</Async>
        <Pager list={sets} count={sets.data?.length ?? 0} />
      </Section>
      <PurposeSection onRetention={sets.reload} />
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
    <Section title={t('ctPuTitle')}>
      <p className="muted">{t('ctPuHelp')}</p>
      {can('surveillance.contacts.purposes.propose') && (
        <Form busy={propose.busy} submitLabel={t('ctPuPropose')} onSubmit={submit}>
          <Field label={t('ctPuRef')}>{(id) => <input id={id} value={f.purposeRef} onChange={set('purposeRef')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('ctPuDescription')}>{(id) => <textarea id={id} value={f.description} onChange={set('description')} required maxLength={2000} rows={3} />}</Field>
          <Field label={t('ctPuLegal')}>{(id) => <input id={id} value={f.legalBasis} onChange={set('legalBasis')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
          <Field label={t('ctPuMaxDays')}>{(id) => <input id={id} type="number" min={1} max={3650} value={f.maxRetentionDays} onChange={set('maxRetentionDays')} required />}</Field>
        </Form>)}
      {propose.status}
      {can('surveillance.contacts.purposes.decide') && <Field label={t('ctPuApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={list}>{(rows) => (
        <Table paged caption={t('ctPuTitle')} head={[t('ctPurpose'), t('ctPuVersion'), t('ctPuDescription'), t('ctPuLegal'), t('ctPuMaxDays'), t('ctStatus'), t('actions')]}
          rows={rows.map((p) => [p.purposeRef,
            <span key="v">{`v${p.version}`}{p.inForce ? <> <strong>{t('ctPuInForce')}</strong></> : p.state === 'APPROVED' ? <span className="muted"> {t('ctPuReplaced')}</span> : null}</span>,
            p.description, p.legalBasis, String(p.maxRetentionDays),
            <StatusBadge key="s" text={t(`ctPu${p.state}` as 'ctPuPROPOSED')} tone={p.state === 'APPROVED' ? 'success' : p.state === 'REJECTED' ? 'danger' : 'warning'} />,
            p.state === 'PROPOSED' && can('surveillance.contacts.purposes.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.purposeId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.purposeId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      {decide.status}
      {can('surveillance.contacts.close') && (<>
        <p className="muted">{t('ctRetentionHelp')}</p>
        <button className="btn" disabled={run.busy} onClick={retention}>{t('ctRetentionRun')}</button>
        {closed !== null && <p role="status">{t('ctRetentionDone')}: <strong>{closed}</strong></p>}
        {run.status}
      </>)}
    </Section>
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
          <dl className="facts">
            <dt>{t('ctExposureDate')}</dt><dd>{v.exposureDate}</dd><dt>{t('ctKind')}</dt><dd>{t(`ctk.${v.exposureKind}` as Key)}</dd>
            <dt>{t('ctPurposeIs')}</dt><dd>{v.purposeRef}</dd><dt>{t('ctPurposeVersion')}</dt><dd>{v.purposeVersion ? `v${v.purposeVersion}` : '—'}</dd><dt>{t('ctAssignee')}</dt><dd>{v.assignee ?? t('ctUnassigned')}</dd>
            <dt>{t('ctOutcome')}</dt><dd><Outcome s={v.outcome} /></dd>
            <dt>{t('ctEscalation')}</dt><dd>{v.escalated ? (v.escalationAcknowledgedAt ? `${t('ctAcked')} · ${when(v.escalationAcknowledgedAt, lang)}` : t('ctEscalated')) : t('ctNotEscalated')}</dd>
          </dl>
          {can('surveillance.contacts.acknowledge') && v.escalated && !v.escalationAcknowledgedAt && <div className="row-actions"><button className="btn small" disabled={step.busy} onClick={() => send('escalation/acknowledge', {})}>{t('ctAck')}</button></div>}
          {step.status}
        </Section>
        {can('surveillance.contacts.assign') && (
          <Section title={t('ctAssignTitle')}>
            <Form busy={step.busy} submitLabel={t('ctAssignDo')} onSubmit={() => send('assignments', { assignmentId: assignKey.forContent({ tracer }), assignee: tracer }, () => { assignKey.done(); setTracer(''); })}>
              <Field label={t('ctTracerId')}>{(fid) => <input id={fid} value={tracer} onChange={(e) => setTracer(e.target.value)} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            </Form>
          </Section>)}
        {can('surveillance.contacts.outcome') && v.assignee === subject && (
          <Section title={t('ctOutcomeTitle')}>
            <Notice kind="info" role="note">{t('ctSymptomNote')}</Notice>
            <Form busy={step.busy} submitLabel={t('ctOutcomeDo')} onSubmit={() => send('outcomes', { outcomeId: outcomeKey.forContent(o), outcome: o.outcome, noteRef: o.noteRef || null }, () => { outcomeKey.done(); setO({ outcome: 'REACHED', noteRef: '' }); })}>
              <Field label={t('ctOutcomeSel')}>{(fid) => <select id={fid} value={o.outcome} onChange={(e) => setO({ ...o, outcome: e.target.value })}>{OUTCOMES.map((k) => <option key={k} value={k}>{t(`cto.${k}` as Key)}</option>)}</select>}</Field>
              <Field label={t('ctNoteRef')}>{(fid) => <input id={fid} value={o.noteRef} onChange={(e) => setO({ ...o, noteRef: e.target.value })} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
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
      <Notice kind="info" role="note">{t('ctRepNote')}</Notice>
      <ReportExport path={`${C}/report/export`} filename="contacts-report.csv" help="ctExportHelp" />
      <Async load={r}>{(x) => (
        <Section title={t('ctSummary')}>
          <Table caption={t('ctSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('ctRepSets'), String(x.sets)], [t('ctRepRestricted'), String(x.restrictedSets)], [t('ctRepContacts'), String(x.contacts)], [t('ctRepAssigned'), String(x.assigned)],
            [t('ctRepFollowed'), String(x.followedUp)], [t('ctRepUnreachable'), String(x.unreachable)], [t('ctRepRate'), num(x.completionPercent, ' %')], [t('ctRepEsc'), String(x.escalations)],
            [t('ctRepAck'), String(x.escalationsAcknowledged)], [t('ctRepLatency'), num(x.meanEscalationHours, ' h')]]} />
        </Section>)}</Async>
    </Page>
  );
}
