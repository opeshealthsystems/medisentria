import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, CareList, cellBars, Clip, DueSoon, Facts, NextStep, Person, useAreaReport, useDay, usePlaces, type CareRow } from '../components/Programme';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';

interface Milestone { milestoneId: string; kind: string; sourceEvidence: string; resultCode: string; occurredOn: string; actor: string; verification: string | null; verifiedBy: string | null }
interface Transfer { transferId: string; transferRef: string; fromFacility: string; toFacility: string; actor: string; occurredAt: string; decision: string | null; decidedBy: string | null }
interface FollowUp { assignmentId: string; assignee: string; dueOn: string; reasonCode: string; actor: string; done: boolean; overdue: boolean }
interface TbRecord { recordId: string; enrolmentRef: string; episodeId: string; patientLink: string; programmeRef: string; packId: string; policyVersion: string;
  caseClassification: string | null; stillConfirmed: boolean; holdingFacility: string; pendingTransfer: Transfer | null; outcome: string | null;
  milestones: Milestone[]; transfers: Transfer[]; followUp: FollowUp | null; enrolledBy: string }
interface Eligible { episodeId: string; patientLink: string; conditionCode: string }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface FacilityCell { facilityRef: string; enrolled: number | null; suppressed: boolean }
interface TbReport { programmeRef: string; definitionVersion: string | null; suppressionThreshold: number; indicators: Cell[]; treatmentSuccessPercent: string | null;
  byFacility: FacilityCell[]; pendingTransfers: number; unverifiedMilestones: number; followUpOverdue: number; sourceWatermark: string | null }

const B = '/programmes/tuberculosis';
const RESULTS: Record<string, string[]> = {
  DIAGNOSTIC_TEST: ['POSITIVE', 'NEGATIVE', 'INVALID_SAMPLE'], TREATMENT_START: ['STARTED'], FOLLOW_UP_VISIT: ['ATTENDED', 'MISSED'],
  OUTCOME: ['CURED', 'TREATMENT_COMPLETED', 'TREATMENT_FAILED', 'DIED', 'LOST_TO_FOLLOW_UP', 'NOT_EVALUATED'],
};
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const k = (code: string) => `tbk.${code}` as Key;

export function TbWorkspace() {
  const { t, can } = useSession();
  const nav = useNavigate();
  const enrol = useAction();
  const key = useRequestKey();
  const [f, setF] = useState({ pick: '', ref: '', facility: '' });
  const records = usePagedList<TbRecord>(`${B}/records`, undefined, 200);
  const report = useAreaReport<TbReport>('programmesTuberculosis');
  const care = (r: TbRecord): CareRow => { const m = [...(r.milestones ?? [])].sort((x, y) => (x.occurredOn ?? '').localeCompare(y.occurredOn ?? '')).at(-1); return { id: r.recordId, ref: r.enrolmentRef, place: r.holdingFacility, confirmed: r.stillConfirmed,
    outcome: r.outcome ? t(k(r.outcome)) : null, last: m ? `${t(k(m.kind))}: ${t(k(m.resultCode))}` : null, lastOn: m?.occurredOn ?? null, follow: r.followUp, toCheck: (r.milestones ?? []).filter((x) => !x.verification).length, first: r.pendingTransfer ? t('pgx.doTransfer') : undefined }; };
  const eligible = useLoad(() => (can('programmes.tuberculosis.enrol') ? api<Eligible[]>('GET', `${B}/eligible-episodes`) : Promise.resolve([] as Eligible[])));
  const submit = async () => {
    const recordId = key.forContent(f);
    const v = await enrol.run(() => api<TbRecord>('POST', `${B}/records`, { recordId, episodeId: f.pick, enrolmentRef: f.ref, facilityRef: f.facility }));
    if (v) { key.done(); nav(paths.record('programmesTuberculosis', v.recordId)); }
  };
  return (
    <Page areaKey="programmesTuberculosis" kind="workspace" title={t('nav.programmesTuberculosis')} description={t('desc.programmesTuberculosis')}>
      <AreaStrip areaKey="programmesTuberculosis" />
      <div className="pg-cols">
        {report && <Section title={t('tbRepTitle')}><Bars label={t('tbRepTitle')} bars={cellBars(report.indicators, (c) => t(`tbc.${c}` as Key), t('tbRepWithheld'), ['OUTCOME_DIED', 'OUTCOME_LOST_TO_FOLLOW_UP', 'OUTCOME_TREATMENT_FAILED'])} /></Section>}
        <DueSoon areaKey="programmesTuberculosis" list={records} of={care} />
      </div>
      <CareList areaKey="programmesTuberculosis" list={records} of={care} title={t('tbList')} refLabel={t('tbEnrolRef')} emptyTitle={t('pgx.noPeople')} emptyText={t('pgx.noPeopleSay')} />
      {can('programmes.tuberculosis.enrol') && (
        <Entry title={t('tbEnrol')}>
          <Async load={eligible}>{(rows) => rows.length === 0 ? <p className="muted">{t('tbNoneEligible')}</p> : (
            <Form busy={enrol.busy} submitLabel={t('tbEnrol')} onSubmit={submit}>
              <Field label={t('tbEpisode')}>{(id) => (
                <select id={id} value={f.pick} onChange={(e) => setF({ ...f, pick: e.target.value })} required>
                  <option value="">—</option>
                  {rows.map((e) => <option key={e.episodeId} value={e.episodeId}>{e.patientLink}</option>)}
                </select>)}</Field>
              <Field label={t('tbEnrolRef')}>{(id) => <input id={id} value={f.ref} onChange={(e) => setF({ ...f, ref: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('tbFacility')}>{(id) => <input id={id} value={f.facility} onChange={(e) => setF({ ...f, facility: e.target.value })} required pattern={REF} />}</Field>
            </Form>)}</Async>
          {enrol.status}
        </Entry>
      )}
    </Page>
  );
}

export function TbRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const day = useDay(), place = usePlaces();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<TbRecord>('GET', `${B}/records/${rid}`), [id]);
  const add = useAction();
  const verify = useAction();
  const transfer = useAction();
  const ack = useAction();
  const assign = useAction();
  const addKey = useRequestKey();
  const transferKey = useRequestKey();
  const assignKey = useRequestKey();
  const [current, setCurrent] = useState<TbRecord | null>(null);
  const [f, setF] = useState({ kind: 'DIAGNOSTIC_TEST', sourceEvidence: '', resultCode: 'POSITIVE', occurredOn: '' });
  const [reason, setReason] = useState('SOURCE_CHECKED');
  const [tr, setTr] = useState({ transferRef: '', toFacility: '' });
  const [a, setA] = useState({ assignee: '', dueOn: '', reasonCode: 'OVERDUE' });
  const v = current ?? rec.data;
  const waiting = (v?.milestones ?? []).filter((m) => !m.verification).length;
  const submitMilestone = async () => {
    const milestoneId = addKey.forContent(f);
    const x = await add.run(() => api<TbRecord>('POST', `${B}/records/${rid}/milestones`, { ...f, milestoneId, occurredOn: new Date(f.occurredOn).toISOString() }));
    if (x) { addKey.done(); setCurrent(x); }
  };
  const decide = async (milestoneId: string, decision: 'VERIFIED' | 'REJECTED') => {
    const x = await verify.run(() => api<TbRecord>('POST', `${B}/records/${rid}/milestones/${encodeURIComponent(milestoneId)}/verification`, { decision, reasonCode: reason }));
    if (x) setCurrent(x);
  };
  const submitTransfer = async () => {
    const transferId = transferKey.forContent(tr);
    const x = await transfer.run(() => api<TbRecord>('POST', `${B}/records/${rid}/transfers`, { ...tr, transferId }));
    if (x) { transferKey.done(); setCurrent(x); }
  };
  const acknowledge = async (transferId: string, decision: 'ACCEPTED' | 'DECLINED') => {
    const x = await ack.run(() => api<TbRecord>('POST', `${B}/records/${rid}/transfers/${encodeURIComponent(transferId)}/acknowledgement`, { decision, reasonCode: reason }));
    if (x) setCurrent(x);
  };
  const submitAssign = async () => {
    const assignmentId = assignKey.forContent(a);
    const x = await assign.run(() => api<TbRecord>('POST', `${B}/records/${rid}/follow-up`, { ...a, assignmentId }));
    if (x) { assignKey.done(); setCurrent(x); }
  };
  const canDecide = can('programmes.tuberculosis.verify') || can('programmes.tuberculosis.transfer');
  return (
    <Page areaKey="programmesTuberculosis" kind="record" title={t('recordTitle', { area: t('nav.programmesTuberculosis') })} recordLabel={v?.enrolmentRef}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.enrolmentRef}>
          <Facts items={[[t('tbStill'), v.stillConfirmed ? t('tbYes') : t('tbNo')], [t('tbFacility'), place(v.holdingFacility)], [t('tbOutcome'), v.outcome ? t(k(v.outcome)) : t('tbNoOutcome')],
            [t('tbFollowUp'), v.followUp ? <StatusBadge text={t(v.followUp.done ? 'tbFollowDone' : v.followUp.overdue ? 'tbFollowOverdue' : 'tbFollowOpen')} tone={v.followUp.done ? 'success' : v.followUp.overdue ? 'danger' : 'info'} /> : t('tbNoFollowUp')],
            v.followUp && [t('tbDue'), day(v.followUp.dueOn)], v.followUp && [t('tbAssignee'), <Person key="p">{v.followUp.assignee}</Person>], [t('tbPack'), <Clip key="k">{v.policyVersion}</Clip>]]} />
          <NextStep>{v.pendingTransfer ? t('pgx.doTransfer') : waiting > 0 ? t('pgx.doCheck', { n: waiting }) : v.outcome ? t('pgx.doNothing') : !v.stillConfirmed ? t('pgx.doReview') : v.followUp?.overdue && !v.followUp.done ? t('pgx.doSee') : v.followUp && !v.followUp.done ? t('pgx.doVisit') : t('pgx.doPlan')}</NextStep>
        </Section>
        {canDecide && (waiting > 0 || v.pendingTransfer) && <div className="pg-reason"><Field label={t('tbDecisionReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field></div>}
        {(v.transfers ?? []).length > 0 && <Section title={t('tbTransfers')}>
          {(v.transfers ?? []).length === 0 ? <p className="muted">{t('tbNoTransfers')}</p> : (
            <Table caption={t('tbTransfers')} head={[t('tbTransferRef'), t('tbFrom'), t('tbTo'), t('tbDate'), t('status')]}
              rows={(v.transfers ?? []).map((x) => [<Clip key="t">{x.transferRef}</Clip>, place(x.fromFacility), place(x.toFacility), when(x.occurredAt, lang),
                x.decision ? <StatusBadge key="d" text={t(k(x.decision))} tone={x.decision === 'ACCEPTED' ? 'success' : 'danger'} />
                  : can('programmes.tuberculosis.transfer')
                    ? <span key="a" className="row-actions"><button className="btn small" disabled={ack.busy} onClick={() => acknowledge(x.transferId, 'ACCEPTED')}>{t('tbAccept')}</button>
                      <button className="btn small" disabled={ack.busy} onClick={() => acknowledge(x.transferId, 'DECLINED')}>{t('tbDecline')}</button></span>
                    : <StatusBadge key="p" text={t('tbTransferWaiting')} tone={toneOf('PENDING')} />])} />)}
          {ack.status}
        </Section>}
        {can('programmes.tuberculosis.milestone') && !v.outcome && <Entry title={t('tbAdd')} open={waiting === 0 && !v.pendingTransfer}>
            <Form busy={add.busy} submitLabel={t('tbAdd')} onSubmit={submitMilestone}>
              <Field label={t('tbKind')}>{(fid) => <select id={fid} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value, resultCode: RESULTS[e.target.value][0] })}>
                {Object.keys(RESULTS).map((x) => <option key={x} value={x}>{t(k(x))}</option>)}</select>}</Field>
              <Field label={t('tbSource')}>{(fid) => <input id={fid} value={f.sourceEvidence} onChange={(e) => setF({ ...f, sourceEvidence: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('tbResult')}>{(fid) => <select id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })}>
                {RESULTS[f.kind].map((x) => <option key={x} value={x}>{t(k(x))}</option>)}</select>}</Field>
              <Field label={t('tbDate')}>{(fid) => <input id={fid} type="datetime-local" value={f.occurredOn} onChange={(e) => setF({ ...f, occurredOn: e.target.value })} required />}</Field>
            </Form>
          {add.status}
        </Entry>}
        {can('programmes.tuberculosis.follow-up.assign') && !v.outcome && <Entry title={t('tbAssign')}>
            <Form busy={assign.busy} submitLabel={t('tbAssign')} onSubmit={submitAssign}>
              <Field label={t('tbAssignee')}>{(fid) => <input id={fid} value={a.assignee} onChange={(e) => setA({ ...a, assignee: e.target.value })} required />}</Field>
              <Field label={t('tbDue')}>{(fid) => <input id={fid} type="date" value={a.dueOn} onChange={(e) => setA({ ...a, dueOn: e.target.value })} required />}</Field>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={a.reasonCode} onChange={(e) => setA({ ...a, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>
          {assign.status}
        </Entry>}
        {can('programmes.tuberculosis.transfer') && !v.outcome && !v.pendingTransfer && <Entry title={t('tbRequestTransfer')}>
            <Form busy={transfer.busy} submitLabel={t('tbRequestTransfer')} onSubmit={submitTransfer}>
              <Field label={t('tbTransferRef')}>{(fid) => <input id={fid} value={tr.transferRef} onChange={(e) => setTr({ ...tr, transferRef: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('tbTo')}>{(fid) => <input id={fid} value={tr.toFacility} onChange={(e) => setTr({ ...tr, toFacility: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          <p className="muted pg-note">{t('tbTransferHelp')}</p>
        </Entry>}
        {transfer.status}
        <Section title={t('tbMilestones')}>
          {(v.milestones ?? []).length === 0 ? <p className="muted">{t('tbNoMilestones')}</p> : (
            <Table caption={t('tbMilestones')} head={[t('tbKind'), t('tbSource'), t('tbResult'), t('tbDate'), t('tbVerification')]}
              rows={[...(v.milestones ?? [])].sort((x, y) => Number(!!x.verification) - Number(!!y.verification) || (y.occurredOn ?? '').localeCompare(x.occurredOn ?? '')).map((m) => [t(k(m.kind)), <Clip key="e">{m.sourceEvidence}</Clip>, t(k(m.resultCode)), when(m.occurredOn, lang),
                m.verification ? <StatusBadge key="s" text={t(k(m.verification))} tone={m.verification === 'VERIFIED' ? 'success' : 'danger'} />
                  : can('programmes.tuberculosis.verify')
                    ? <span key="a" className="row-actions"><button className="btn small" disabled={verify.busy} onClick={() => decide(m.milestoneId, 'VERIFIED')}>{t('tbVerify')}</button>
                      <button className="btn small" disabled={verify.busy} onClick={() => decide(m.milestoneId, 'REJECTED')}>{t('tbRejectMilestone')}</button></span>
                    : <StatusBadge key="p" text={t('tbPending')} tone={toneOf('PENDING')} />])} />)}
          {verify.status}
          <p className="muted pg-note">{t('tbNoClinical')}</p>
        </Section>
      </>)}
    </Page>
  );
}

export function TbReports() {
  const { t, lang } = useSession();
  const place = usePlaces();
  const report = useLoad(() => api<TbReport>('GET', `${B}/report`));
  const num = (value: number | null, suppressed: boolean) => (suppressed ? t('tbRepWithheld') : String(value));
  return (
    <Page areaKey="programmesTuberculosis" kind="reports" title={t('reportsTitle', { area: t('nav.programmesTuberculosis') })}>
      <ReportExport path={`${B}/report/export`} filename="tuberculosis-report.csv" />
      <Async load={report}>{(r) => (<>
        <Section title={t('tbRepTitle')}>
          <div className="pg-report-chart"><Bars label={t('tbRepTitle')} bars={cellBars(r.indicators, (c) => t(`tbc.${c}` as Key), t('tbRepWithheld'), ['OUTCOME_DIED', 'OUTCOME_LOST_TO_FOLLOW_UP', 'OUTCOME_TREATMENT_FAILED'])} /></div>
          <Table caption={t('tbRepTitle')} head={[t('tbRepIndicator'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.indicators ?? []).map((c) => [t(`tbc.${c.indicator}` as Key), num(c.value, c.suppressed)]),
            [t('tbRepSuccess'), r.treatmentSuccessPercent ?? t('repNoData')],
            [t('tbRepPendingTransfers'), String(r.pendingTransfers)], [t('tbRepUnverified'), String(r.unverifiedMilestones)], [t('tbRepOverdue'), String(r.followUpOverdue)],
            [t('tbRepVersion'), r.definitionVersion ?? t('repNoData')], [t('tbRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]]} />
          <p className="muted pg-note">{t('tbRepHelp')}</p>
        </Section>
        <Section title={t('tbRepByFacility')}>
          {(r.byFacility ?? []).length === 0 ? <p className="muted">{t('repNoData')}</p> : (
            <Table caption={t('tbRepByFacility')} head={[t('tbFacility'), t('sumCount')]} numeric={[1]} rows={(r.byFacility ?? []).map((x) => [place(x.facilityRef), num(x.enrolled, x.suppressed)])} />)}
        </Section>
      </>)}</Async>
    </Page>
  );
}
