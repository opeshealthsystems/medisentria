import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, FilterBar, Notice } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, Clip, Facts, NextStep, Person, Two, useAreaReport, useDay, WorkList } from '../components/Programme';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { codeText, refText, today } from '../format';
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

/** Not visited and the date has passed. */
const late = (x: Task) => x.status === 'ASSIGNED' && x.dueDate < today();
/** The next allowed step of a visit; an urgent referral always comes first. */
const nextStep = (x: Task): Key => ((x.referrals ?? []).some((r) => !r.acknowledged) ? 'pgx.chwReferral' : x.status === 'VISITED' ? 'pgx.chwReview' : x.status === 'RETURNED' ? 'pgx.chwCorrect' : x.status === 'ASSIGNED' ? 'pgx.chwVisit' : 'pgx.nothing');

export function CommunityHealthWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const [filter, setFilter] = useState({ status: '', search: '' });
  const [applied, setApplied] = useState(filter);
  const list = usePagedList<Task>(`${A}/tasks?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`, 25);
  const report = useAreaReport<Rep>('communityHealthWorkers');
  const day = useDay();
  const assign = useAction();
  const [f, setF] = useState({ workerId: '', catchmentRef: '', householdLink: '', dueDate: '' });
  const doAssign = async () => { const taskId = key.forContent(f); const v = await assign.run(() => api<Task>('POST', `${A}/tasks`, { taskId, ...f })); if (v) { key.done(); nav(paths.record('communityHealthWorkers', v.taskId)); } };
  return (
    <Page areaKey="communityHealthWorkers" kind="workspace" title={t('nav.communityHealthWorkers')} description={t('desc.communityHealthWorkers')}>
      <AreaStrip areaKey="communityHealthWorkers" />
      {report && <div className="pg-cols">
        <Section title={t('pgx.chwVisits')}><Bars label={t('pgx.chwVisits')} bars={[{ name: t('chws.ASSIGNED'), value: report.assigned }, { name: t('chwrOverdue'), value: report.overdue, act: true }, { name: t('chwrVisits'), value: report.visitsCompleted }, { name: t('chws.RETURNED'), value: report.returned }, { name: t('chws.REVIEWED'), value: report.reviewed }]} /></Section>
        <Section title={t('chwReferrals')}><Bars label={t('chwReferrals')} bars={[{ name: t('chwReferrals'), value: report.referrals }, { name: t('chwAcknowledged'), value: report.referralsAcknowledged }, { name: t('chwAwaiting'), value: report.referralsUnacknowledged, act: true }, { name: t('chwrFallback'), value: report.referralsByFallback }]} /></Section>
      </div>}
      <Section title={t('chwList')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); setApplied(filter); }}>
          <Field label={t('status')}>{(id) => <select id={id} value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}><option value="">{t('chwAny')}</option>{STATUSES.map((s) => <option key={s} value={s}>{t(`chws.${s}` as Key)}</option>)}</select>}</Field>
          <Field label={t('chwSearch')}>{(id) => <input id={id} value={filter.search} maxLength={100} onChange={(e) => setFilter({ ...filter, search: e.target.value })} />}</Field>
          <div className="row-actions"><button type="submit" className="btn small">{t('chwFilterDo')}</button></div>
        </FilterBar>
        <WorkList list={list} caption={t('chwList')} filtered={!!(applied.status || applied.search)} emptyTitle={t('pgx.chwNone')} emptyText={t('pgx.chwNoneSay')}
          head={[t('chwHousehold'), t('pgx.worker'), t('chwDue'), t('status'), t('chwReferrals'), t('pgx.next'), t('actions')]}
          row={(x) => { const open = (x.referrals ?? []).filter((r) => !r.acknowledged).length; return [<Two key="h" main={<strong>{refText(x.householdLink)}</strong>} sub={refText(x.catchmentRef)} />, <Person key="w">{x.workerRef}</Person>, day(x.dueDate),
            late(x) ? <StatusBadge key="s" text={t('pgx.chwLate')} tone="danger" /> : <TStatus key="s" s={x.status} />, open > 0 ? <StatusBadge key="r" text={t('pgx.waiting', { n: open })} tone="danger" /> : (x.referrals ?? []).length > 0 ? t('chwAcknowledged') : '—', t(nextStep(x)),
            <Link key={x.taskId} className="btn small" to={paths.record('communityHealthWorkers', x.taskId)}>{t('openRecord')}</Link>]; }} />
        <p className="muted pg-note">{t('chwNote')}</p>
      </Section>
      {can('community.health-workers.assign') && <Entry title={t('chwAssign')}>
          <Form busy={assign.busy} submitLabel={t('chwAssignDo')} onSubmit={doAssign}>
            <Field label={t('chwWorker')}>{(id) => <input id={id} value={f.workerId} onChange={(e) => setF({ ...f, workerId: e.target.value })} required pattern={UUIDP} />}</Field>
            <Field label={t('chwCatchment')}>{(id) => <input id={id} value={f.catchmentRef} onChange={(e) => setF({ ...f, catchmentRef: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('chwHousehold')}>{(id) => <input id={id} value={f.householdLink} onChange={(e) => setF({ ...f, householdLink: e.target.value })} required pattern={REF} />}</Field>
            <Field label={t('chwDue')}>{(id) => <input id={id} type="date" value={f.dueDate} onChange={(e) => setF({ ...f, dueDate: e.target.value })} required />}</Field>
          </Form>{assign.status}
      </Entry>}
    </Page>
  );
}

export function CommunityHealthRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const day = useDay();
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
    <Page areaKey="communityHealthWorkers" kind="record" title={t('recordTitle', { area: t('nav.communityHealthWorkers') })} recordLabel={v ? refText(v.householdLink) : undefined}>
      <Async load={w}>{() => null}</Async>
      {v && (<>
        <Section title={`${refText(v.catchmentRef)} · ${refText(v.householdLink)}`}>
          {(v.referrals ?? []).some((r) => !r.acknowledged) && <Notice kind="warning" role="status">{t('chwOpenReferral')}</Notice>}
          <Facts items={[[t('status'), late(v) ? <StatusBadge key="s" text={t('pgx.chwLate')} tone="danger" /> : <TStatus key="s" s={v.status} />], [t('chwDue'), day(v.dueDate)], [t('chwWorker'), <Person key="w">{v.workerRef}</Person>], [t('chwVisitTime'), v.visitTime ? when(v.visitTime, lang) : '—'],
            [t('chwOutcome'), v.outcomeCode ? t(`chwo.${v.outcomeCode}` as Key) : '—'], [t('chwSyncLag'), lag(v.syncLagSeconds, '—')], [t('chwReviewedBy'), <Person key="r">{v.reviewedBy}</Person>]]} />
          <NextStep>{t(nextStep(v))}</NextStep>
        </Section>
        {supervisor && v.status === 'VISITED' && (
          <Section title={t('chwReview')}>
            <div className="row-actions">
              <button className="btn small" disabled={step.busy} onClick={() => post('review', { decision: 'ACCEPTED' })}>{t('chwAccept')}</button>
              <button className="btn small" disabled={step.busy} onClick={() => post('review', { decision: 'RETURNED' })}>{t('chwReturn')}</button>
            </div>
            <p className="muted pg-note">{t('chwReviewHelp')}</p>
          </Section>)}
        {worker && (v.status === 'ASSIGNED' || v.status === 'RETURNED') && (
          <Entry title={t('chwCapture')} open>
            <Form busy={step.busy} submitLabel={t('chwCaptureDo')} onSubmit={capture}>
              <Field label={t('chwSignedRecord')} hint={t('chwSignedHint')}>{(fid) => <textarea id={fid} rows={6} value={signed} onChange={(e) => setSigned(e.target.value)} required />}</Field>
            </Form>
            {signedError && <p role="alert" className="error">{signedError}</p>}
            <p className="muted pg-note">{t('chwCaptureHelp')}</p>
          </Entry>)}
        {(v.referrals ?? []).length > 0 && <Section title={t('chwReferrals')}>
          {(v.referrals ?? []).length > 0 && (
            <Table caption={t('chwReferrals')} head={[t('chwReferralRef'), t('chwChannel'), t('status'), t('actions')]}
              rows={(v.referrals ?? []).map((r) => [<Clip key="r">{r.referralRef}</Clip>, t(`chwc.${r.channel}` as Key), <StatusBadge key="a" text={r.acknowledged ? t('chwAcknowledged') : t('chwAwaiting')} tone={r.acknowledged ? 'success' : 'danger'} />,
                supervisor && !r.acknowledged ? <button key="b" className="btn small" disabled={step.busy} onClick={() => post('referrals/acknowledge', { referralRef: r.referralRef })}>{t('chwAcknowledgeDo')}</button> : '—'])} />)}
        </Section>}
        {referrer && <Entry title={t('chwRefer')} open={!(worker && (v.status === 'ASSIGNED' || v.status === 'RETURNED'))}>
            <Form busy={step.busy} submitLabel={t('chwReferDo')} onSubmit={() => post('referrals', rf)}>
              <Field label={t('chwReferralRef')}>{(fid) => <input id={fid} value={rf.referralRef} onChange={(e) => setRf({ ...rf, referralRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('chwChannel')}>{(fid) => <select id={fid} value={rf.channel} onChange={(e) => setRf({ ...rf, channel: e.target.value })}>{CHANNELS.map((c) => <option key={c} value={c}>{t(`chwc.${c}` as Key)}</option>)}</select>}</Field>
            </Form>
          <p className="muted pg-note">{t('chwReferHelp')}</p>
        </Entry>}
        {step.status}
        <Section title={t('chwTimeline')}>
          <Table caption={t('chwTimeline')} head={[t('what'), t('chwRef'), t('chwBy'), t('chwWhen')]}
            rows={(v.timeline ?? []).map((e) => [t(`chwe.${e.kind}` as Key), <Clip key="r">{e.ref && codeText(refText(e.ref))}</Clip>, <Person key="a">{e.actor}</Person>, when(e.at, lang)])} />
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
