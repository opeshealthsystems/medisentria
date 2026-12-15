import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';

interface EventView { state: string; ref: string | null; actor: string; at: string }
interface ReceiptView { receiptId: string; noticeRef: string; outcome: string; registrationReference: string | null; reasonCode: string | null; eventType: string; eventDate: string; registryPersonLink: string | null; matchStatus: string; matchReason: string | null; noticeId: string | null; receivedAt: string }
interface NoticeView {
  noticeId: string; noticeRef: string; eventType: string; eventDate: string; personLink: string; mortalityRecordId: string | null; evidenceRef: string; recipientRef: string; correctsNoticeId: string | null; supersededBy: string | null;
  preparedBy: string; validatedBy: string | null; issuerRef: string | null; state: string; officialRegistration: boolean; registrationReference: string | null; rejectionReason: string | null; attempts: number; events: EventView[]; receipts: ReceiptView[]; createdAt: string;
}
interface Summary { noticeId: string; noticeRef: string; eventType: string; eventDate: string; state: string; superseded: boolean; createdAt: string }
interface Figure { key: string; value: number | null; status: string }
interface Rep {
  freshness: string; sourceWatermark: string | null; prepared: number; validated: number; sendFailed: number; pendingRegistration: number; registered: number; rejected: number; oldestPendingSeconds: number | null;
  rejectedByReason: { reasonCode: string; notices: number | null; suppressed: boolean }[]; unmatchedReceipts: number; conflictingReceipts: number; deathCompleteness: Figure[]; registeredCompletenessPercent: number | null;
}

const V = '/integrations/civil-registration';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const tone = (s: string) => (s === 'REGISTERED' ? 'success' : s === 'REJECTED' || s === 'SEND_FAILED' ? 'danger' : s === 'SENT' ? 'info' : 'warning') as 'success' | 'danger' | 'info' | 'warning';
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`cvs.${s}` as Key)} tone={tone(s)} />; }

function PrepareForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey(); const go = useAction();
  const [f, setF] = useState({ noticeRef: '', eventType: 'BIRTH', eventDate: '', personLink: '', mortalityRecordId: '', evidenceRef: '', recipientRef: 'mock:registry', facilityRef: '' });
  const submit = async () => {
    const noticeId = key.forContent(f);
    const body = { noticeId, noticeRef: f.noticeRef, eventType: f.eventType, eventDate: f.eventDate, personLink: f.personLink, mortalityRecordId: f.eventType === 'DEATH' ? f.mortalityRecordId : null, evidenceRef: f.evidenceRef, recipientRef: f.recipientRef, correctsNoticeId: null, facilityRef: f.facilityRef || null };
    const v = await go.run(() => api<NoticeView>('POST', `${V}/notices`, body));
    if (v) { key.done(); onDone(v.noticeId); }
  };
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  return (
    <Form busy={go.busy} submitLabel={t('cvPrepareDo')} onSubmit={submit}>
      <Field label={t('cvRef')}>{(id) => <input id={id} value={f.noticeRef} onChange={set('noticeRef')} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
      <Field label={t('cvEventType')}>{(id) => <select id={id} value={f.eventType} onChange={set('eventType')}><option value="BIRTH">{t('cvt.BIRTH')}</option><option value="DEATH">{t('cvt.DEATH')}</option></select>}</Field>
      <Field label={t('cvEventDate')}>{(id) => <input id={id} type="date" value={f.eventDate} onChange={set('eventDate')} required />}</Field>
      <Field label={t('cvPerson')} hint={t('cvPersonHint')}>{(id) => <input id={id} value={f.personLink} onChange={set('personLink')} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
      {f.eventType === 'DEATH' && <Field label={t('cvDeathRecord')}>{(id) => <input id={id} value={f.mortalityRecordId} onChange={set('mortalityRecordId')} required pattern="[0-9a-fA-F\-]{36}" />}</Field>}
      <Field label={t('cvEvidence')}>{(id) => <input id={id} value={f.evidenceRef} onChange={set('evidenceRef')} required maxLength={120} pattern="[A-Za-z0-9_.:/#\-]{1,120}" />}</Field>
      <Field label={t('cvRecipient')} hint={t('cvRecipientHint')}>{(id) => <input id={id} value={f.recipientRef} onChange={set('recipientRef')} required maxLength={120} pattern="[A-Za-z0-9_.:/#\-]{1,120}" />}</Field>
      <Field label={t('mnFacility')} hint={t('mnFacilityHint')}>{(id) => <input id={id} value={f.facilityRef} onChange={set('facilityRef')} pattern="[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}" />}</Field>
      {go.status}
    </Form>
  );
}

export function CivilWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const [state, setState] = useState('');
  const list = usePagedList<Summary>(`${V}/notices${state ? `?state=${state}` : ''}`);
  const rc = usePagedList<ReceiptView>(`${V}/receipts`);
  return (
    <Page areaKey="integrationsCivilRegistration" kind="workspace" title={t('nav.integrationsCivilRegistration')} description={t('desc.integrationsCivilRegistration')}>
      <Notice kind="info" role="note">{t('cvNote')}</Notice>
      {can('integrations.civil-registration.prepare') && <Section title={t('cvPrepareTitle')}><PrepareForm onDone={(id) => nav(paths.record('integrationsCivilRegistration', id))} /></Section>}
      <Section title={t('cvNotices')}>
        <Field label={t('cvFilter')}>{(id) => (
          <select id={id} value={state} onChange={(e) => setState(e.target.value)}>
            <option value="">{t('cvAll')}</option>
            {['PREPARED', 'VALIDATED', 'SEND_FAILED', 'SENT', 'REGISTERED', 'REJECTED'].map((s) => <option key={s} value={s}>{t(`cvs.${s}` as Key)}</option>)}
          </select>)}</Field>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('cvNone')}</p> : (
          <Table paged caption={t('cvNotices')} head={[t('cvRef'), t('cvEventType'), t('cvEventDate'), t('cvStage'), t('actions')]}
            rows={rows.map((x) => [x.noticeRef, t(`cvt.${x.eventType}` as Key), x.eventDate, <span key="s"><Stage s={x.state} />{x.superseded ? ` ${t('cvSuperseded')}` : ''}</span>,
              <Link key={x.noticeId} className="btn small" to={paths.record('integrationsCivilRegistration', x.noticeId)}>{t('openRecord')}</Link>])} />)}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      <Section title={t('cvQuarantine')}>
        <Async load={rc}>{(rows) => rows.length === 0 ? <p className="muted">{t('cvNoQuarantine')}</p> : (
          <Table paged caption={t('cvQuarantine')} head={[t('cvRef'), t('cvMatch'), t('cvMatchReason'), t('cvReceivedAt')]}
            rows={rows.map((x) => [x.noticeRef, t(`cvm.${x.matchStatus}` as Key), x.matchReason ? t(`cvr.${x.matchReason}` as Key) : '—', when(x.receivedAt, lang)])} />)}</Async><Pager list={rc} count={rc.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function CivilRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<NoticeView>('GET', `${V}/notices/${rid}`), [id]);
  const [cur, setCur] = useState<NoticeView | null>(null);
  const v = cur ?? rec.data;
  const step = useAction();
  const attempt = useRequestKey(); const receiptKey = useRequestKey();
  const [issuer, setIssuer] = useState('');
  const [rc, setRc] = useState({ outcome: 'REGISTERED', registrationReference: '', reasonCode: '', registryPersonLink: '' });
  const post = async <T,>(path: string, body: unknown): Promise<T | null> => (await step.run(() => api<T>('POST', `${V}/${path}`, body))) ?? null;
  const validate = async () => { const r = await post<NoticeView>(`notices/${rid}/validation`, { issuerRef: issuer }); if (r) setCur(r); };
  const send = async () => { const r = await post<NoticeView>(`notices/${rid}/dispatch`, { attemptId: attempt.forContent({ id, n: v?.attempts }) }); if (r) { attempt.done(); setCur(r); } };
  const receive = async () => {
    if (!v) return;
    const body = { receiptId: receiptKey.forContent({ rc, ref: v.noticeRef }), noticeRef: v.noticeRef, outcome: rc.outcome, registrationReference: rc.outcome === 'REGISTERED' ? rc.registrationReference : null, reasonCode: rc.outcome === 'REJECTED' ? rc.reasonCode : null,
      eventType: v.eventType, eventDate: v.eventDate, registryPersonLink: rc.registryPersonLink || null };
    const r = await post<ReceiptView>('receipts', body);
    if (r) { receiptKey.done(); const fresh = await api<NoticeView>('GET', `${V}/notices/${rid}`); setCur(fresh); }
  };
  return (
    <Page areaKey="integrationsCivilRegistration" kind="record" title={t('recordTitle', { area: t('nav.integrationsCivilRegistration') })} recordLabel={v?.noticeRef}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Notice kind="info" role="note">{t('cvNote')}</Notice>
        <Section title={v.noticeRef}>
          <dl className="facts">
            <dt>{t('cvStage')}</dt><dd><Stage s={v.state} /></dd>
            <dt>{t('cvOfficial')}</dt><dd>{v.officialRegistration ? t('cvOfficialYes') : t('cvOfficialNo')}</dd>
            <dt>{t('cvRegRef')}</dt><dd>{v.registrationReference ?? '—'}</dd>
            <dt>{t('cvEventType')}</dt><dd>{t(`cvt.${v.eventType}` as Key)}</dd>
            <dt>{t('cvEventDate')}</dt><dd>{v.eventDate}</dd>
            <dt>{t('cvPerson')}</dt><dd>{v.personLink}</dd>
            <dt>{t('cvRecipient')}</dt><dd>{v.recipientRef}</dd>
            <dt>{t('cvPreparedBy')}</dt><dd>{v.preparedBy}</dd>
            <dt>{t('cvValidatedBy')}</dt><dd>{v.validatedBy ? `${v.validatedBy} · ${v.issuerRef}` : '—'}</dd>
            <dt>{t('cvAttempts')}</dt><dd>{v.attempts}</dd>
          </dl>
          {v.supersededBy && <p className="muted">{t('cvSupersededNote')}</p>}
          {v.rejectionReason && <Notice kind="warning" role="alert">{t('cvRejected', { reason: v.rejectionReason })}</Notice>}
          {step.status}
        </Section>
        {can('integrations.civil-registration.validate') && v.state === 'PREPARED' && !v.supersededBy && (
          <Section title={t('cvValidate')}>
            <Form busy={step.busy} submitLabel={t('cvValidateDo')} onSubmit={validate}>
              <Field label={t('cvIssuer')}>{(fid) => <input id={fid} value={issuer} onChange={(e) => setIssuer(e.target.value)} required maxLength={120} pattern="[A-Za-z0-9_.:/#\-]{1,120}" />}</Field>
            </Form>
          </Section>)}
        {can('integrations.civil-registration.send') && (v.state === 'VALIDATED' || v.state === 'SEND_FAILED') && !v.supersededBy && (
          <Section title={t('cvSend')}>
            <p className="muted">{t('cvSendNote')}</p>
            <Form busy={step.busy} submitLabel={t('cvSendDo')} onSubmit={send}><span /></Form>
          </Section>)}
        {can('integrations.civil-registration.receipt') && v.state === 'SENT' && (
          <Section title={t('cvReceipt')}>
            <p className="muted">{t('cvReceiptNote')}</p>
            <Form busy={step.busy} submitLabel={t('cvReceiptDo')} onSubmit={receive}>
              <Field label={t('cvOutcome')}>{(fid) => <select id={fid} value={rc.outcome} onChange={(e) => setRc({ ...rc, outcome: e.target.value })}><option value="REGISTERED">{t('cvo.REGISTERED')}</option><option value="REJECTED">{t('cvo.REJECTED')}</option></select>}</Field>
              {rc.outcome === 'REGISTERED'
                ? <Field label={t('cvRegRef')}>{(fid) => <input id={fid} value={rc.registrationReference} onChange={(e) => setRc({ ...rc, registrationReference: e.target.value })} required maxLength={120} pattern="[A-Za-z0-9_.:/#\-]{1,120}" />}</Field>
                : <Field label={t('cvReasonCode')}>{(fid) => <input id={fid} value={rc.reasonCode} onChange={(e) => setRc({ ...rc, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>}
              <Field label={t('cvRegistryLink')}>{(fid) => <input id={fid} value={rc.registryPersonLink} onChange={(e) => setRc({ ...rc, registryPersonLink: e.target.value })} pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            </Form>
          </Section>)}
        <Section title={t('cvTimeline')}>
          {(v.events ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('cvTimeline')} head={[t('cvStage'), t('cvDetail'), t('cvBy'), t('cvAt')]} rows={(v.events ?? []).map((e) => [t(`cvs.${e.state}` as Key), e.ref ?? '—', e.actor, when(e.at, lang)])} />)}
        </Section>
        <Section title={t('cvReceipts')}>
          {(v.receipts ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('cvReceipts')} head={[t('cvOutcome'), t('cvMatch'), t('cvMatchReason'), t('cvRegistryLink'), t('cvReceivedAt')]}
              rows={(v.receipts ?? []).map((r) => [t(`cvo.${r.outcome}` as Key), t(`cvm.${r.matchStatus}` as Key), r.matchReason ? t(`cvr.${r.matchReason}` as Key) : '—', r.registryPersonLink ?? '—', when(r.receivedAt, lang)])} />)}
        </Section>
      </>)}
    </Page>
  );
}

export function CivilReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${V}/report`));
  return (
    <Page areaKey="integrationsCivilRegistration" kind="reports" title={t('reportsTitle', { area: t('nav.integrationsCivilRegistration') })}>
      <ExportCsv path={`${V}/report/export`} filename="civil-registration-report.csv" />
      <Async load={r}>{(x) => (<>
        <Section title={t('cvRepPending')}>
          <p className="muted">{t('cvRepFresh', { fresh: t(`mofr.${x.freshness}` as Key), when: x.sourceWatermark ? when(x.sourceWatermark, lang) : '—' })}</p>
          <Table caption={t('cvRepPending')} head={[t('sumItem'), t('sumCount')]} numeric={[1]}
            rows={[[t('cvs.PREPARED'), String(x.prepared)], [t('cvs.VALIDATED'), String(x.validated)], [t('cvs.SEND_FAILED'), String(x.sendFailed)], [t('cvRepPendingReg'), String(x.pendingRegistration)], [t('cvs.REGISTERED'), String(x.registered)],
              [t('cvRepRejected'), String(x.rejected)], [t('cvRepOldest'), x.oldestPendingSeconds === null ? t('moUnknown') : `${Math.round(x.oldestPendingSeconds / 3600)} h`], [t('cvRepUnmatched'), String(x.unmatchedReceipts)], [t('cvRepConflicts'), String(x.conflictingReceipts)]]} />
        </Section>
        <Section title={t('cvRepRejectedBy')}>
          {(x.rejectedByReason ?? []).length === 0 ? <p className="muted">{t('cvNone')}</p> : (
            <Table caption={t('cvRepRejectedBy')} head={[t('cvReasonCode'), t('sumCount')]} numeric={[1]} rows={(x.rejectedByReason ?? []).map((b) => [b.reasonCode, b.suppressed ? t('mofs.SUPPRESSED') : String(b.notices)])} />)}
        </Section>
        <Section title={t('cvRepCompleteness')}>
          <Table caption={t('cvRepCompleteness')} head={[t('sumItem'), t('sumCount')]} numeric={[1]}
            rows={[...(x.deathCompleteness ?? []).map((f) => [t(`cvfig.${f.key}` as Key), f.status === 'OK' ? String(f.value) : t(`mofs.${f.status}` as Key)]), [t('cvRepPercent'), x.registeredCompletenessPercent === null ? t('moUnknown') : `${x.registeredCompletenessPercent}%`]]} />
          <p className="muted">{t('cvRepNote')}</p>
        </Section>
      </>)}</Async>
    </Page>
  );
}
