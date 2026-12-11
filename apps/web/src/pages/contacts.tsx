import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';

interface Contact {
  contactId: string; incidentId: string; personLink: string; exposureDate: string; exposureKind: string; purposeRef: string; assignee: string | null; outcome: string | null; outcomeAt: string | null;
  escalated: boolean; escalatedAt: string | null; escalationAcknowledgedAt: string | null; createdAt: string;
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

function ContactRows({ rows }: { rows: Contact[] }) {
  const { t } = useSession();
  return rows.length === 0 ? <p className="muted">{t('ctNoContacts')}</p> : (
    <Table caption={t('ctContacts')} head={[t('ctPersonShort'), t('ctExposureDate'), t('ctKind'), t('ctAssignee'), t('ctOutcome'), t('actions')]}
      rows={rows.map((c) => [c.personLink, c.exposureDate, t(`ctk.${c.exposureKind}` as Key), c.assignee ?? t('ctUnassigned'), <Outcome key="o" s={c.outcome} />,
        <Link key={c.contactId} className="btn small" to={paths.record('surveillanceContacts', c.contactId)}>{t('openRecord')}</Link>])} />);
}

function RecordForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const incs = useLoad(() => api<Incident[]>('GET', '/surveillance/outbreaks/incidents'));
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
  const show = useAction(); const close = useAction();
  const load = async () => { const r = await show.run(() => api<IncidentContacts>('GET', `${C}/incidents/${encodeURIComponent(s.incidentId)}`)); if (r) setOpen(r); };
  const doClose = async () => { const r = await close.run(() => api<SetView>('POST', `${C}/incidents/${encodeURIComponent(s.incidentId)}/close`, { reasonCode: 'retention_elapsed' })); if (r) onClosed(); };
  return (
    <>
      <div className="row-actions">
        <button className="btn small" disabled={show.busy} onClick={load} aria-label={`${t('ctShow')} ${s.incidentRef}`}>{t('ctShow')}</button>
        {can('surveillance.contacts.close') && s.restricted && !s.closedAt && <ConfirmButton label={t('ctClose')} disabled={close.busy} onConfirm={doClose} />}
      </div>
      {show.status}{close.status}
      {open && <ContactRows rows={open.contacts} />}
    </>
  );
}

export function ContactsWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const sets = useLoad(() => api<SetView[]>('GET', `${C}/sets`));
  const mine = useLoad(() => (can('surveillance.contacts.outcome') ? api<Contact[]>('GET', `${C}/assigned`) : Promise.resolve([] as Contact[])));
  return (
    <Page areaKey="surveillanceContacts" kind="workspace" title={t('nav.surveillanceContacts')} description={t('desc.surveillanceContacts')}>
      <p role="note" className="notice info">{t('ctNote')}</p>
      {can('surveillance.contacts.create') && can('surveillance.outbreaks.read') && (
        <Section title={t('ctRecordTitle')}><RecordForm onDone={(id) => nav(paths.record('surveillanceContacts', id))} /></Section>)}
      {can('surveillance.contacts.outcome') && (
        <Section title={t('ctMine')}><Async load={mine}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ctNoMine')}</p> : <ContactRows rows={rows} />)}</Async></Section>)}
      <Section title={t('ctSets')}>
        <Async load={sets}>{(rows) => (rows.length === 0 ? <p className="muted">{t('ctNoSets')}</p> : (
          <>{rows.map((s) => (
            <div key={s.incidentId} className="card" role="group" aria-label={s.incidentRef}>
              <h3>{s.incidentRef} · {s.conditionCode}</h3>
              <dl className="facts">
                <dt>{t('ctSetRetention')}</dt><dd>{s.retentionUntil}</dd>
                <dt>{t('ctSetContacts')}</dt><dd>{s.contacts}</dd><dt>{t('ctSetAssigned')}</dt><dd>{s.assigned}</dd>
                <dt>{t('ctStatus')}</dt><dd><StatusBadge text={s.closedAt ? t('ctClosed') : s.restricted ? t('ctRestricted') : t('ctActive')} tone={s.restricted ? 'warning' : 'success'} /></dd>
              </dl>
              <SetCard s={s} onClosed={sets.reload} />
            </div>))}</>))}</Async>
      </Section>
    </Page>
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
          {v.escalated && !v.escalationAcknowledgedAt && <p role="status" className="notice warning">{t('ctEscalated')}</p>}
          <dl className="facts">
            <dt>{t('ctExposureDate')}</dt><dd>{v.exposureDate}</dd><dt>{t('ctKind')}</dt><dd>{t(`ctk.${v.exposureKind}` as Key)}</dd>
            <dt>{t('ctPurposeIs')}</dt><dd>{v.purposeRef}</dd><dt>{t('ctAssignee')}</dt><dd>{v.assignee ?? t('ctUnassigned')}</dd>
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
            <p role="note" className="notice info">{t('ctSymptomNote')}</p>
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
      <p role="note" className="notice info">{t('ctRepNote')}</p>
      <Async load={r}>{(x) => (
        <Section title={t('ctSummary')}>
          <Table caption={t('ctSummary')} head={[t('what'), '#']} rows={[[t('ctRepSets'), String(x.sets)], [t('ctRepRestricted'), String(x.restrictedSets)], [t('ctRepContacts'), String(x.contacts)], [t('ctRepAssigned'), String(x.assigned)],
            [t('ctRepFollowed'), String(x.followedUp)], [t('ctRepUnreachable'), String(x.unreachable)], [t('ctRepRate'), num(x.completionPercent, ' %')], [t('ctRepEsc'), String(x.escalations)],
            [t('ctRepAck'), String(x.escalationsAcknowledged)], [t('ctRepLatency'), num(x.meanEscalationHours, ' h')]]} />
        </Section>)}</Async>
    </Page>
  );
}
