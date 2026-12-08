import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';

interface Signal { signalId: string; evidenceRef: string; sourceVersion: string; patientLink: string; codeSystem: string; codeVersion: string; conditionCode: string; eventTime: string;
  state: string; classification: string | null; reasonCode: string | null; ingestedBy: string; ingestedAt: string; notificationId: string | null; notificationState: string | null }
interface Policy { policyId: string; codeSystem: string; codeVersion: string; diseaseCode: string; notifyWithinHours: number; legalBasis: string; proposedBy: string; state: string }
interface Notification { notificationId: string; signalId: string; recipientRef: string; legalBasis: string; deadline: string; version: number; state: string; route: string | null; receiptRef: string | null; overdue: boolean }
interface Report { signalsPendingClassification: number; quarantined: number; classified: number; averageIngestionLatencyMinutes: number | null;
  notificationsAcknowledgedOnTime: number; notificationsAwaitingReceipt: number; notificationsOverdue: number; notificationsEscalated: number }

const S = '/surveillance';
const CLASSES = ['SUSPECTED', 'PROBABLE', 'CONFIRMED'];
const stateTone = (s: string) => (['CLASSIFIED', 'ACKNOWLEDGED', 'APPROVED'].includes(s) ? 'success' : ['QUARANTINED', 'ESCALATED', 'REJECTED', 'RETRACTED', 'WITHDRAWN'].includes(s) ? 'danger' : ['SENT', 'CANDIDATE', 'PROPOSED'].includes(s) ? 'info' : toneOf(s));

function Badge({ state }: { state: string }) {
  const { lang } = useSession();
  return <StatusBadge text={label(STATE_LABELS, state, lang)} tone={stateTone(state)} />;
}

// ---------------------------------------------------------------- case signals
export function CasesWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const ingest = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ evidenceRef: '', sourceVersion: 'v1', patientLink: '', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: '', eventTime: '' });
  const [filter, setFilter] = useState('');
  const signals = useLoad(() => api<Signal[]>('GET', `${S}/signals${filter ? `?state=${filter}` : ''}`), [filter]);
  const policies = useLoad(() => api<Policy[]>('GET', `${S}/policies`));
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const signalId = key.forContent(f);
    const v = await ingest.run(() => api<Signal>('POST', `${S}/signals`, { ...f, signalId, eventTime: new Date(f.eventTime).toISOString() }));
    if (v) { key.done(); nav(paths.record('surveillanceCases', v.signalId)); }
  };
  return (
    <Page areaKey="surveillanceCases" kind="workspace" title={t('nav.surveillanceCases')} description={t('desc.surveillanceCases')}>
      {can('surveillance.cases.ingest') && (
        <Section title={t('sigReport')}>
          <Form busy={ingest.busy} submitLabel={t('sigReport')} onSubmit={submit}>
            <Field label={t('sigEvidence')}>{(id) => <input id={id} value={f.evidenceRef} onChange={set('evidenceRef')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('sigSourceVersion')}>{(id) => <input id={id} value={f.sourceVersion} onChange={set('sourceVersion')} required />}</Field>
            <Field label={t('sigPatientLink')}>{(id) => <input id={id} value={f.patientLink} onChange={set('patientLink')} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            <Field label={t('sigCodeSystem')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
            <Field label={t('sigCodeVersion')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
            <Field label={t('sigCondition')}>{(id) => <input id={id} value={f.conditionCode} onChange={set('conditionCode')} required />}</Field>
            <Field label={t('sigEventTime')}>{(id) => <input id={id} type="datetime-local" value={f.eventTime} onChange={set('eventTime')} required />}</Field>
          </Form>
          {ingest.status}
        </Section>
      )}
      <Section title={t('sigList')}>
        <Field label={t('sigFilter')}>{(id) => (
          <select id={id} value={filter} onChange={(e) => setFilter(e.target.value)}>
            <option value="">{t('sigAll')}</option>
            {['CANDIDATE', 'QUARANTINED', 'CLASSIFIED', 'RETRACTED'].map((s) => <option key={s} value={s}>{label(STATE_LABELS, s, lang)}</option>)}
          </select>)}</Field>
        <Async load={signals}>{(rows) => (
          <Table caption={t('sigList')} head={[t('sigCondition'), t('status'), t('sigEventTime'), t('sigIngested'), t('actions')]}
            rows={rows.map((s) => [s.conditionCode, <Badge key="b" state={s.state} />, when(s.eventTime, lang), when(s.ingestedAt, lang),
              <Link key={s.signalId} className="btn small" to={paths.record('surveillanceCases', s.signalId)}>{t('openRecord')}</Link>])} />
        )}</Async>
      </Section>
      <PolicySection policies={policies} />
    </Page>
  );
}

function PolicySection({ policies }: { policies: ReturnType<typeof useLoad<Policy[]>> }) {
  const { t, can } = useSession();
  const propose = useAction();
  const decide = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: '', notifyWithinHours: '24', legalBasis: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const policyId = key.forContent(f);
    const v = await propose.run(() => api<Policy>('POST', `${S}/policies`, { ...f, policyId, notifyWithinHours: Number(f.notifyWithinHours) }));
    if (v) { key.done(); policies.reload(); }
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT') => { const r = await decide.run(() => api<Policy>('POST', `${S}/policies/${id}/decision`, { decision, approvalRef: approval })); if (r) policies.reload(); };
  return (
    <Section title={t('polTitle')}>
      <p className="muted">{t('polHelp')}</p>
      {can('surveillance.cases.policies.propose') && (
        <Form busy={propose.busy} submitLabel={t('polPropose')} onSubmit={submit}>
          <Field label={t('polSystem')}>{(id) => <input id={id} value={f.codeSystem} onChange={set('codeSystem')} required />}</Field>
          <Field label={t('polVersion')}>{(id) => <input id={id} value={f.codeVersion} onChange={set('codeVersion')} required />}</Field>
          <Field label={t('polCondition')}>{(id) => <input id={id} value={f.diseaseCode} onChange={set('diseaseCode')} required />}</Field>
          <Field label={t('polHours')}>{(id) => <input id={id} type="number" min={1} max={720} value={f.notifyWithinHours} onChange={set('notifyWithinHours')} required />}</Field>
          <Field label={t('polLegal')}>{(id) => <input id={id} value={f.legalBasis} onChange={set('legalBasis')} required />}</Field>
        </Form>
      )}
      {propose.status}
      {can('surveillance.cases.policies.decide') && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
      <Async load={policies}>{(rows) => (
        <Table caption={t('polTitle')} head={[t('polCondition'), t('polVersion'), t('polHours'), t('polLegal'), t('status'), t('actions')]}
          rows={rows.map((p) => [p.diseaseCode, `${p.codeSystem} ${p.codeVersion}`, String(p.notifyWithinHours), p.legalBasis, <Badge key="b" state={p.state} />,
            p.state === 'PROPOSED' && can('surveillance.cases.policies.decide')
              ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.policyId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval || decide.busy} onClick={() => act(p.policyId, 'REJECT')}>{t('reject')}</button></span> : ''])} />
      )}</Async>
      {decide.status}
    </Section>
  );
}

export function CasesRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const sig = useLoad(() => api<Signal>('GET', `${S}/signals/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const key = useRequestKey();
  const [current, setCurrent] = useState<Signal | null>(null);
  const [cls, setCls] = useState('PROBABLE');
  const [reason, setReason] = useState('SOURCE_RETRACTED');
  const [recipient, setRecipient] = useState('');
  const v = current ?? sig.data;
  const run = async (path: string, body?: unknown) => { const r = await step.run(() => api<Signal>('POST', `${S}/signals/${encodeURIComponent(id ?? '')}/${path}`, body ?? {})); if (r) setCurrent(r); };
  const prepare = async () => {
    const notificationId = key.forContent({ id, recipient });
    const r = await step.run(() => api<Notification>('POST', `${S}/notifications`, { notificationId, signalId: id, recipientRef: recipient }));
    if (r) { key.done(); nav(paths.record('surveillanceNotifications', r.notificationId)); }
  };
  return (
    <Page areaKey="surveillanceCases" kind="record" title={t('recordTitle', { area: t('nav.surveillanceCases') })} recordLabel={v?.conditionCode}>
      <Async load={sig}>{() => null}</Async>
      {v && (
        <Section title={v.conditionCode}>
          <dl className="facts">
            <dt>{t('status')}</dt><dd><Badge state={v.state} /></dd>
            <dt>{t('sigClassification')}</dt><dd>{v.classification ? label(STATE_LABELS, v.classification, lang) : '—'}</dd>
            <dt>{t('sigCodeSystem')}</dt><dd>{v.codeSystem} {v.codeVersion}</dd>
            <dt>{t('sigEventTime')}</dt><dd>{when(v.eventTime, lang)}</dd><dt>{t('sigIngested')}</dt><dd>{when(v.ingestedAt, lang)} · {v.ingestedBy}</dd>
            <dt>{t('sigEvidence')}</dt><dd>{v.evidenceRef} ({v.sourceVersion})</dd>
          </dl>
          {v.state === 'QUARANTINED' && <p role="status" className="notice info">{t('sigQuarantineNote')}</p>}
          <div className="row-actions" aria-live="polite">
            {v.state === 'QUARANTINED' && can('surveillance.cases.ingest') && <button className="btn small" disabled={step.busy} onClick={() => run('reevaluation')}>{t('sigReevaluate')}</button>}
            {v.state === 'CANDIDATE' && can('surveillance.cases.review') && <>
              <Field label={t('sigClassification')}>{(fid) => <select id={fid} value={cls} onChange={(e) => setCls(e.target.value)}>{CLASSES.map((c) => <option key={c} value={c}>{label(STATE_LABELS, c, lang)}</option>)}</select>}</Field>
              <button className="btn small" disabled={step.busy} onClick={() => run('classification', { classification: cls })}>{t('sigClassify')}</button></>}
            {v.state !== 'RETRACTED' && can('surveillance.cases.review') && <>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <button className="btn small" disabled={step.busy || !reason} onClick={() => run('retraction', { reasonCode: reason })}>{t('sigRetract')}</button></>}
          </div>
          {v.state === 'CLASSIFIED' && !v.notificationId && can('surveillance.notifications.send') && (
            <Form busy={step.busy} submitLabel={t('notPrepare')} onSubmit={prepare}>
              <Field label={t('notRecipient')}>{(fid) => <input id={fid} value={recipient} onChange={(e) => setRecipient(e.target.value)} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>)}
          {v.notificationId && <p><Link className="btn small" to={paths.record('surveillanceNotifications', v.notificationId)}>{t('notOpen')}</Link> <Badge state={v.notificationState ?? 'DRAFT'} /></p>}
          {step.status}
        </Section>
      )}
    </Page>
  );
}

function Counts({ keys }: { keys: { label: string; value: number | string }[] }) {
  const { t } = useSession();
  return <Table caption={t('reportCounts')} head={[t('what'), '#']} rows={keys.map((k) => [k.label, String(k.value)])} />;
}

export function CasesReports() {
  const { t } = useSession();
  const report = useLoad(() => api<Report>('GET', `${S}/report`));
  return (
    <Page areaKey="surveillanceCases" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceCases') })}>
      <p className="muted">{t('sourceNote')}</p>
      <Async load={report}>{(r) => (
        <Section title={t('repSignals')}>
          <Counts keys={[
            { label: t('repPending'), value: r.signalsPendingClassification }, { label: t('repQuarantined'), value: r.quarantined }, { label: t('repClassified'), value: r.classified },
            { label: t('repLatency'), value: r.averageIngestionLatencyMinutes ?? t('repNoData') }]} />
        </Section>)}</Async>
    </Page>
  );
}

// ---------------------------------------------------------------- notifications
export function NotificationsWorkspace() {
  const { t, lang } = useSession();
  const list = useLoad(() => api<Notification[]>('GET', `${S}/notifications`));
  return (
    <Page areaKey="surveillanceNotifications" kind="workspace" title={t('nav.surveillanceNotifications')} description={t('desc.surveillanceNotifications')}>
      <Section title={t('notList')}>
        <Async load={list}>{(rows) => (
          <Table caption={t('notList')} head={[t('notRecipient'), t('status'), t('notDeadline'), t('actions')]}
            rows={rows.map((n) => [n.recipientRef, <span key="s"><Badge state={n.state} /> {n.overdue && <StatusBadge text={t('notOverdue')} tone="danger" />}</span>, when(n.deadline, lang),
              <Link key={n.notificationId} className="btn small" to={paths.record('surveillanceNotifications', n.notificationId)}>{t('openRecord')}</Link>])} />
        )}</Async>
      </Section>
    </Page>
  );
}

export function NotificationsRecord({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const n = useLoad(() => api<Notification>('GET', `${S}/notifications/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [current, setCurrent] = useState<Notification | null>(null);
  const [route, setRoute] = useState('FACILITY');
  const [receipt, setReceipt] = useState('');
  const [reason, setReason] = useState('NO_RECEIPT');
  const v = current ?? n.data;
  const run = async (path: string, body: unknown) => { const r = await step.run(() => api<Notification>('POST', `${S}/notifications/${encodeURIComponent(id ?? '')}/${path}`, body)); if (r) setCurrent(r); };
  return (
    <Page areaKey="surveillanceNotifications" kind="record" title={t('recordTitle', { area: t('nav.surveillanceNotifications') })} recordLabel={v?.recipientRef}>
      <Async load={n}>{() => null}</Async>
      {v && (
        <Section title={v.recipientRef}>
          <dl className="facts">
            <dt>{t('status')}</dt><dd><Badge state={v.state} /> {v.overdue && <StatusBadge text={t('notOverdue')} tone="danger" />}</dd>
            <dt>{t('notDeadline')}</dt><dd>{when(v.deadline, lang)}</dd><dt>{t('polLegal')}</dt><dd>{v.legalBasis}</dd>
            <dt>{t('notRoute')}</dt><dd>{v.route ? label(STATE_LABELS, v.route, lang) : '—'}</dd>
            <dt>{t('notReceipt')}</dt><dd>{v.receiptRef ?? t('notNoReceipt')}</dd>
          </dl>
          <p><Link className="btn small" to={paths.record('surveillanceCases', v.signalId)}>{t('sigOpen')}</Link></p>
          {v.state === 'SENT' && !v.receiptRef && <p role="status" className="notice info">{t('notSentNotDone')}</p>}
          <div className="row-actions" aria-live="polite">
            {v.state === 'DRAFT' && can('surveillance.notifications.send') && <>
              <Field label={t('notRoute')}>{(fid) => <select id={fid} value={route} onChange={(e) => setRoute(e.target.value)}>{['FACILITY', 'OHN'].map((r) => <option key={r} value={r}>{label(STATE_LABELS, r, lang)}</option>)}</select>}</Field>
              <button className="btn small" disabled={step.busy} onClick={() => run('dispatch', { route })}>{t('notSend')}</button></>}
            {['SENT', 'ESCALATED'].includes(v.state) && can('surveillance.notifications.receipt') && <>
              <Field label={t('notReceipt')}>{(fid) => <input id={fid} value={receipt} onChange={(e) => setReceipt(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
              <button className="btn small" disabled={step.busy || !receipt} onClick={() => run('receipt', { receiptRef: receipt })}>{t('notRecordReceipt')}</button></>}
            {v.state === 'SENT' && v.overdue && can('surveillance.notifications.receipt') && <>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <button className="btn small" disabled={step.busy || !reason} onClick={() => run('escalation', { reasonCode: reason })}>{t('notEscalate')}</button></>}
          </div>
          {step.status}
        </Section>
      )}
    </Page>
  );
}

export function NotificationsReports() {
  const { t } = useSession();
  const report = useLoad(() => api<Report>('GET', `${S}/report`));
  return (
    <Page areaKey="surveillanceNotifications" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceNotifications') })}>
      <p className="muted">{t('sourceNote')}</p>
      <Async load={report}>{(r) => (
        <Section title={t('repNotifications')}>
          <Counts keys={[
            { label: t('repOnTime'), value: r.notificationsAcknowledgedOnTime }, { label: t('repAwaiting'), value: r.notificationsAwaitingReceipt },
            { label: t('repOverdue'), value: r.notificationsOverdue }, { label: t('repEscalated'), value: r.notificationsEscalated }]} />
        </Section>)}</Async>
    </Page>
  );
}
