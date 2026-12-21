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

interface EventView { kind: string; ref: string | null; actor: string; at: string }
interface Referral { referralRef: string; channel: string; raisedBy: string; raisedAt: string; acknowledged: boolean; acknowledgedBy: string | null; acknowledgedAt: string | null }
interface Task { taskId: string; workerId: string; workerRef: string; catchmentRef: string; householdLink: string; dueDate: string; status: string; visitTime: string | null; outcomeCode: string | null;
  deviceRef: string | null; capturedAt: string | null; syncedAt: string | null; syncLagSeconds: number | null; capturedBy: string | null; reviewedBy: string | null; assignedBy: string; createdAt: string;
  referrals: Referral[]; timeline: EventView[] }
interface Rep { tasks: number; assigned: number; visitsCompleted: number; reviewed: number; returned: number; overdue: number; referrals: number; referralsAcknowledged: number;
  referralsUnacknowledged: number; referralsByFallback: number; medianSyncLagSeconds: number | null; maxSyncLagSeconds: number | null; sourceWatermark: string | null }

const A = '/community/health-workers';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const UUIDP = '[0-9a-fA-F\\-]{36}';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const STATUSES = ['ASSIGNED', 'VISITED', 'RETURNED', 'REVIEWED'];
const OUTCOMES = ['VISIT_COMPLETED', 'FOLLOW_UP_NEEDED', 'NOT_AT_HOME', 'VISIT_DECLINED'];
const CHANNELS = ['APP', 'SMS_FALLBACK', 'PHONE_FALLBACK'];
const tone = (s: string) => (s === 'REVIEWED' ? 'success' : s === 'RETURNED' ? 'danger' : 'info') as 'success' | 'danger' | 'info';
function TStatus({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`chws.${s}` as Key)} tone={tone(s)} />; }
const lag = (s: number | null, none: string) => (s == null ? none : s < 120 ? `${s} s` : s < 7200 ? `${Math.round(s / 60)} min` : `${Math.round(s / 3600)} h`);

export function CommunityHealthWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', search: '' });
  const [applied, setApplied] = useState(filter);
  const list = usePagedList<Task>(`${A}/tasks?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`);
  const assign = useAction();
  const [f, setF] = useState({ workerId: '', catchmentRef: '', householdLink: '', dueDate: '' });
  const doAssign = async () => { const taskId = key.forContent(f); const v = await assign.run(() => api<Task>('POST', `${A}/tasks`, { taskId, ...f })); if (v) { key.done(); nav(paths.record('communityHealthWorkers', v.taskId)); } };
  return (
    <Page areaKey="communityHealthWorkers" kind="workspace" title={t('nav.communityHealthWorkers')} description={t('desc.communityHealthWorkers')}>
      <Notice kind="info" role="note">{t('chwNote')}</Notice>
      {can('community.health-workers.assign') && (
        <Section title={t('chwAssign')}>
          <Form busy={assign.busy} submitLabel={t('chwAssignDo')} onSubmit={doAssign}>
            <Field label={t('chwWorker')}>{(id) => <input id={id} value={f.workerId} onChange={(e) => setF({ ...f, workerId: e.target.value })} required pattern={UUIDP} />}</Field>
            <Field label={t('chwCatchment')}>{(id) => <input id={id} value={f.catchmentRef} onChange={(e) => setF({ ...f, catchmentRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('chwHousehold')}>{(id) => <input id={id} value={f.householdLink} onChange={(e) => setF({ ...f, householdLink: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('chwDue')}>{(id) => <input id={id} type="date" value={f.dueDate} onChange={(e) => setF({ ...f, dueDate: e.target.value })} required />}</Field>
          </Form>{assign.status}
        </Section>)}
      <Section title={t('chwList')}>
        <Form busy={false} submitLabel={t('chwFilterDo')} onSubmit={async () => setApplied(filter)}>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}><option value="">{t('chwAny')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`chws.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('chwSearch')}>{(id) => <input id={id} value={filter.search} maxLength={100} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
        </Form>
        <Async load={list}>{(rows) => rows.length === 0 ? <p className="muted">{t('chwNone')}</p> : (
          <Table paged caption={t('chwList')} head={[t('chwCatchment'), t('chwHousehold'), t('chwDue'), t('status'), t('chwReferrals'), t('actions')]}
            rows={rows.map((x) => [x.catchmentRef, x.householdLink, x.dueDate, <TStatus key="s" s={x.status} />, String((x.referrals ?? []).filter((r) => !r.acknowledged).length),
              <Link key={x.taskId} className="btn small" to={paths.record('communityHealthWorkers', x.taskId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={list} count={list.data?.length ?? 0} />
      </Section>
    </Page>
  );
}

export function CommunityHealthRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const enc = encodeURIComponent(id ?? '');
  const w = useLoad(() => api<Task>('GET', `${A}/tasks/${enc}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Task | null>(null);
  const [signed, setSigned] = useState('');
  const [signedError, setSignedError] = useState<string | null>(null);
  const [rf, setRf] = useState({ referralRef: '', channel: 'APP' });
  const v = cur ?? w.data;
  const post = async (path: string, body: object) => { const r = await step.run(() => api<Task>('POST', `${A}/tasks/${enc}/${path}`, body)); if (r) setCur(r); };
  // The enrolled device signs the visit offline; the record is passed through exactly as signed (any change invalidates the signature on the server).
  const capture = async () => {
    setSignedError(null);
    let rec: { visitTime?: unknown; capturedAt?: unknown; deviceRef?: unknown; outcomeCode?: unknown; signature?: unknown };
    try { rec = JSON.parse(signed); } catch { setSignedError(t('chwSignedInvalid')); return; }
    if (![rec.visitTime, rec.capturedAt, rec.deviceRef, rec.outcomeCode, rec.signature].every((x) => typeof x === 'string' && x.length > 0) || !OUTCOMES.includes(String(rec.outcomeCode)) || !new RegExp(`^${UUIDP}$`).test(String(rec.deviceRef))) { setSignedError(t('chwSignedInvalid')); return; }
    await post('visit', { visitTime: rec.visitTime, capturedAt: rec.capturedAt, deviceRef: rec.deviceRef, outcomeCode: rec.outcomeCode, signature: rec.signature });
  };
  const worker = can('community.health-workers.capture'), referrer = can('community.health-workers.refer'), supervisor = can('community.health-workers.review');
  return (
    <Page areaKey="communityHealthWorkers" kind="record" title={t('recordTitle', { area: t('nav.communityHealthWorkers') })} recordLabel={v ? v.householdLink : undefined}>
      <Async load={w}>{() => null}</Async>
      {v && (<>
        <Section title={`${v.catchmentRef} · ${v.householdLink}`}>
          {(v.referrals ?? []).some((r) => !r.acknowledged) && <Notice kind="warning" role="status">{t('chwOpenReferral')}</Notice>}
          <dl className="facts">
            <dt>{t('status')}</dt><dd><TStatus s={v.status} /></dd>
            <dt>{t('chwWorker')}</dt><dd>{v.workerRef}</dd>
            <dt>{t('chwDue')}</dt><dd>{v.dueDate}</dd>
            <dt>{t('chwVisitTime')}</dt><dd>{v.visitTime ? when(v.visitTime, lang) : '—'}</dd>
            <dt>{t('chwOutcome')}</dt><dd>{v.outcomeCode ? t(`chwo.${v.outcomeCode}` as Key) : '—'}</dd>
            <dt>{t('chwSyncLag')}</dt><dd>{lag(v.syncLagSeconds, '—')}</dd>
            <dt>{t('chwReviewedBy')}</dt><dd>{v.reviewedBy ?? '—'}</dd>
          </dl>
        </Section>
        <Section title={t('chwRefer')}>
          <p className="muted">{t('chwReferHelp')}</p>
          {(v.referrals ?? []).length > 0 && (
            <Table caption={t('chwReferrals')} head={[t('chwReferralRef'), t('chwChannel'), t('status'), t('actions')]}
              rows={(v.referrals ?? []).map((r) => [r.referralRef, t(`chwc.${r.channel}` as Key), <StatusBadge key="a" text={r.acknowledged ? t('chwAcknowledged') : t('chwAwaiting')} tone={r.acknowledged ? 'success' : 'danger'} />,
                supervisor && !r.acknowledged ? <button key="b" className="btn small" disabled={step.busy} onClick={() => post('referrals/acknowledge', { referralRef: r.referralRef })}>{t('chwAcknowledgeDo')}</button> : '—'])} />)}
          {referrer && (
            <Form busy={step.busy} submitLabel={t('chwReferDo')} onSubmit={() => post('referrals', rf)}>
              <Field label={t('chwReferralRef')}>{(fid) => <input id={fid} value={rf.referralRef} onChange={(e) => setRf({ ...rf, referralRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('chwChannel')}>{(fid) => <select id={fid} value={rf.channel} onChange={(e) => setRf({ ...rf, channel: e.target.value })}>{CHANNELS.map((c) => <option key={c} value={c}>{t(`chwc.${c}` as Key)}</option>)}</select>}</Field>
            </Form>)}
        </Section>
        {worker && (v.status === 'ASSIGNED' || v.status === 'RETURNED') && (
          <Section title={t('chwCapture')}>
            <p className="muted">{t('chwCaptureHelp')}</p>
            <Form busy={step.busy} submitLabel={t('chwCaptureDo')} onSubmit={capture}>
              <Field label={t('chwSignedRecord')} hint={t('chwSignedHint')}>{(fid) => <textarea id={fid} rows={6} value={signed} onChange={(e) => setSigned(e.target.value)} required />}</Field>
            </Form>
            {signedError && <p role="alert" className="error">{signedError}</p>}
          </Section>)}
        {supervisor && v.status === 'VISITED' && (
          <Section title={t('chwReview')}>
            <p className="muted">{t('chwReviewHelp')}</p>
            <div className="row-actions">
              <button className="btn small" disabled={step.busy} onClick={() => post('review', { decision: 'ACCEPTED' })}>{t('chwAccept')}</button>
              <button className="btn small" disabled={step.busy} onClick={() => post('review', { decision: 'RETURNED' })}>{t('chwReturn')}</button>
            </div>
          </Section>)}
        {step.status}
        <Section title={t('chwTimeline')}>
          <Table caption={t('chwTimeline')} head={[t('what'), t('chwRef'), t('chwBy'), t('chwWhen')]}
            rows={(v.timeline ?? []).map((e) => [t(`chwe.${e.kind}` as Key), e.ref ?? '—', e.actor, when(e.at, lang)])} />
        </Section>
      </>)}
    </Page>
  );
}

export function CommunityHealthReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${A}/report`));
  return (
    <Page areaKey="communityHealthWorkers" kind="reports" title={t('reportsTitle', { area: t('nav.communityHealthWorkers') })}>
      <ExportCsv path={`${A}/report/export`} filename="community-health-workers-report.csv" />
      <Async load={r}>{(x) => (
        <Section title={t('chwSummary')}>
          <p className="muted">{t('chwWatermark')}: {x.sourceWatermark ? when(x.sourceWatermark, lang) : t('chwNoData')}</p>
          <Table caption={t('chwSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('chwrTasks'), String(x.tasks)], [t('chws.ASSIGNED'), String(x.assigned)], [t('chwrOverdue'), String(x.overdue)],
            [t('chwrVisits'), String(x.visitsCompleted)], [t('chws.REVIEWED'), String(x.reviewed)], [t('chws.RETURNED'), String(x.returned)],
            [t('chwReferrals'), String(x.referrals)], [t('chwAcknowledged'), String(x.referralsAcknowledged)], [t('chwAwaiting'), String(x.referralsUnacknowledged)], [t('chwrFallback'), String(x.referralsByFallback)],
            [t('chwrLagMedian'), lag(x.medianSyncLagSeconds, t('chwNoData'))], [t('chwrLagMax'), lag(x.maxSyncLagSeconds, t('chwNoData'))]]} />
        </Section>)}</Async>
    </Page>
  );
}
