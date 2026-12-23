import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { AreaStrip, Entry } from '../components/AreaBoard';
import { Bars, CareList, cellBars, Clip, DueSoon, Facts, NextStep, Person, useAreaReport, useDay, type CareRow } from '../components/Programme';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { FacilityPicker } from '../components/FacilityPicker';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { cohortChoice, conditionName } from './ncdConditions';

interface Monitoring { monitoringId: string; kind: string; sourceEvidence: string; resultCode: string; occurredOn: string; actor: string; verification: string | null; verifiedBy: string | null }
interface FollowUp { assignmentId: string; assignee: string; dueOn: string; reasonCode: string; actor: string; done: boolean; overdue: boolean }
interface NcdRecord { recordId: string; enrolmentRef: string; carePlanRef: string; episodeId: string; patientLink: string; programmeRef: string; packId: string; policyVersion: string;
  caseClassification: string | null; stillConfirmed: boolean; latestOutcome: string | null; active: boolean; monitoring: Monitoring[]; followUp: FollowUp | null; enrolledBy: string }
interface Eligible { episodeId: string; patientLink: string; conditionCode: string }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface NcdReport { programmeRef: string; definitionVersion: string | null; suppressionThreshold: number; cells: Cell[]; followUpAdherencePercent: string | null; activeByCondition?: Cell[];
  unverifiedMonitoring: number; sourceWatermark: string | null }

const N = '/programmes/noncommunicable-diseases';
const NS = 'programmes.noncommunicable-diseases';
const RESULTS: Record<string, string[]> = {
  MONITORING_VISIT: ['ATTENDED', 'MISSED'], BLOOD_PRESSURE_CONTROL: ['CONTROLLED', 'NOT_CONTROLLED'], GLYCAEMIC_CONTROL: ['CONTROLLED', 'NOT_CONTROLLED'],
  OUTCOME: ['TRANSFERRED_OUT', 'DIED', 'LOST_TO_FOLLOW_UP', 'DISCHARGED'],
};
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const k = (code: string) => `ncdk.${code}` as Key;

export function NcdWorkspace() {
  const { t, can, lang } = useSession();
  const nav = useNavigate();
  const enrol = useAction();
  const key = useRequestKey();
  const [pick, setPick] = useState('');
  const [ref, setRef] = useState('');
  const [plan, setPlan] = useState('');
  const [facility, setFacility] = useState('');
  const records = usePagedList<NcdRecord>(`${N}/records`, undefined, 200);
  const report = useAreaReport<NcdReport>('programmesNcd');
  const care = (r: NcdRecord): CareRow => { const m = [...(r.monitoring ?? [])].sort((x, y) => (x.occurredOn ?? '').localeCompare(y.occurredOn ?? '')).at(-1); return { id: r.recordId, ref: r.enrolmentRef, confirmed: r.stillConfirmed,
    outcome: r.latestOutcome ? t(k(r.latestOutcome)) : null, last: m ? `${t(k(m.kind))}: ${t(k(m.resultCode))}` : null, lastOn: m?.occurredOn ?? null, follow: r.followUp, toCheck: (r.monitoring ?? []).filter((x) => !x.verification).length }; };
  const cohort = useLoad(() => api<Eligible[]>('GET', `${N}/cohort`));
  const submit = async () => {
    const recordId = key.forContent({ pick, ref, plan, facility });
    const v = await enrol.run(() => api<NcdRecord>('POST', `${N}/records`, { recordId, episodeId: pick, enrolmentRef: ref, carePlanRef: plan, facilityRef: facility || null }));
    if (v) { key.done(); nav(paths.record('programmesNcd', v.recordId)); }
  };
  return (
    <Page areaKey="programmesNcd" kind="workspace" title={t('nav.programmesNcd')} description={t('desc.programmesNcd')}>
      <AreaStrip areaKey="programmesNcd" />
      <div className="pg-cols">
        {report && <Section title={t('ncdRepTitle')}><Bars label={t('ncdRepTitle')} bars={cellBars(report.cells, (c) => t(`ncdc.${c}` as Key), t('ncdRepWithheld'), ['FOLLOW_UP_OVERDUE'])} /></Section>}
        {report && (report.activeByCondition ?? []).length > 0 && <Section title={t('ncdRepByCondition')}><Bars label={t('ncdRepByCondition')} bars={cellBars(report.activeByCondition, (c) => conditionName(c, lang), t('ncdRepWithheld'))} /></Section>}
        <DueSoon areaKey="programmesNcd" list={records} of={care} />
      </div>
      <CareList areaKey="programmesNcd" list={records} of={care} title={t('ncdList')} refLabel={t('ncdEnrolRef')} emptyTitle={t('pgx.noPeople')} emptyText={t('pgx.noPeopleSay')} />
      <Section title={t('ncdCohort')}>
        <Async load={cohort}>{(rows) => rows.length === 0 ? <p className="muted">{t('ncdNoCohort')}</p> : (
          <Table paged caption={t('ncdCohort')} head={[t('ncdEpisodeId'), t('ncdRepCondition'), t('ncdStill')]} rows={rows.slice(0, 25).map((e) => [e.patientLink, conditionName(e.conditionCode, lang), t('ncdYes')])} />)}</Async>
        <p className="muted pg-note">{t('ncdCohortHelp')}</p>
      </Section>
      {can(`${NS}.enrol`) && (cohort.data ?? []).length > 0 && (
        <Entry title={t('ncdEnrol')}>
          <Async load={cohort}>{(rows) => (
            <Form busy={enrol.busy} submitLabel={t('ncdEnrol')} onSubmit={submit}>
              <Field label={t('ncdEpisodeId')}>{(id) => (
                <select id={id} value={pick} onChange={(e) => setPick(e.target.value)} required>
                  <option value="">—</option>
                  {rows.map((e) => <option key={e.episodeId} value={e.episodeId}>{cohortChoice(e, lang)}</option>)}
                </select>)}</Field>
              <Field label={t('ncdEnrolRef')}>{(id) => <input id={id} value={ref} onChange={(e) => setRef(e.target.value)} required pattern={REF} />}</Field>
              <Field label={t('ncdCarePlan')}>{(id) => <input id={id} value={plan} onChange={(e) => setPlan(e.target.value)} required pattern={REF} />}</Field>
              <FacilityPicker base={N} value={facility} onChange={setFacility} />
            </Form>
          )}</Async>
        </Entry>)}
      {enrol.status}
    </Page>
  );
}

export function NcdRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const day = useDay();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<NcdRecord>('GET', `${N}/records/${rid}`), [id]);
  const add = useAction();
  const verify = useAction();
  const assign = useAction();
  const addKey = useRequestKey();
  const assignKey = useRequestKey();
  const [current, setCurrent] = useState<NcdRecord | null>(null);
  const [f, setF] = useState({ kind: 'MONITORING_VISIT', sourceEvidence: '', resultCode: 'ATTENDED', occurredOn: '' });
  const [reason, setReason] = useState('SOURCE_CHECKED');
  const [a, setA] = useState({ assignee: '', dueOn: '', reasonCode: 'ROUTINE_REVIEW' });
  const v = current ?? rec.data;
  const waiting = (v?.monitoring ?? []).filter((m) => !m.verification).length;
  const submitEntry = async () => {
    const monitoringId = addKey.forContent(f);
    const x = await add.run(() => api<NcdRecord>('POST', `${N}/records/${rid}/monitoring`, { ...f, monitoringId, occurredOn: new Date(f.occurredOn).toISOString() }));
    if (x) { addKey.done(); setCurrent(x); }
  };
  const decide = async (monitoringId: string, decision: 'VERIFIED' | 'REJECTED') => {
    const x = await verify.run(() => api<NcdRecord>('POST', `${N}/records/${rid}/monitoring/${encodeURIComponent(monitoringId)}/verification`, { decision, reasonCode: reason }));
    if (x) setCurrent(x);
  };
  const submitAssign = async () => {
    const assignmentId = assignKey.forContent(a);
    const x = await assign.run(() => api<NcdRecord>('POST', `${N}/records/${rid}/follow-up`, { ...a, assignmentId }));
    if (x) { assignKey.done(); setCurrent(x); }
  };
  return (
    <Page areaKey="programmesNcd" kind="record" title={t('recordTitle', { area: t('nav.programmesNcd') })} recordLabel={v?.enrolmentRef}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.enrolmentRef}>
          <Facts items={[[t('ncdActive'), v.active ? t('ncdYes') : t('ncdNo')], [t('ncdStill'), v.stillConfirmed ? t('ncdYes') : t('ncdNo')], [t('ncdOutcome'), v.latestOutcome ? t(k(v.latestOutcome)) : t('ncdNoOutcome')],
            [t('ncdFollowUp'), v.followUp ? <StatusBadge text={t(v.followUp.done ? 'ncdFollowDone' : v.followUp.overdue ? 'ncdFollowOverdue' : 'ncdFollowOpen')} tone={v.followUp.done ? 'success' : v.followUp.overdue ? 'danger' : 'info'} /> : t('ncdNoFollowUp')],
            v.followUp && [t('ncdDue'), day(v.followUp.dueOn)], v.followUp && [t('ncdAssignee'), <Person key="p">{v.followUp.assignee}</Person>], [t('ncdCarePlan'), <Clip key="c">{v.carePlanRef}</Clip>], [t('ncdPack'), <Clip key="k">{v.policyVersion}</Clip>]]} />
          <NextStep>{waiting > 0 ? t('pgx.doCheck', { n: waiting }) : v.latestOutcome ? t('pgx.doNothing') : !v.stillConfirmed ? t('pgx.doReview') : v.followUp?.overdue && !v.followUp.done ? t('pgx.doSee') : v.followUp && !v.followUp.done ? t('pgx.doVisit') : t('pgx.doPlan')}</NextStep>
        </Section>
        {can(`${NS}.monitoring`) && v.latestOutcome === null && <Entry title={t('ncdAdd')} open={waiting === 0}>
            <Form busy={add.busy} submitLabel={t('ncdAdd')} onSubmit={submitEntry}>
              <Field label={t('ncdKind')}>{(fid) => <select id={fid} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value, resultCode: RESULTS[e.target.value][0] })}>
                {Object.keys(RESULTS).map((x) => <option key={x} value={x}>{t(k(x))}</option>)}</select>}</Field>
              <Field label={t('ncdSource')}>{(fid) => <input id={fid} value={f.sourceEvidence} onChange={(e) => setF({ ...f, sourceEvidence: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('ncdResult')}>{(fid) => <select id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })}>
                {RESULTS[f.kind].map((x) => <option key={x} value={x}>{t(k(x))}</option>)}</select>}</Field>
              <Field label={t('ncdDate')}>{(fid) => <input id={fid} type="datetime-local" value={f.occurredOn} onChange={(e) => setF({ ...f, occurredOn: e.target.value })} required />}</Field>
            </Form>
          {add.status}
        </Entry>}
        {can(`${NS}.follow-up.assign`) && v.latestOutcome === null && <Entry title={t('ncdAssign')}>
            <Form busy={assign.busy} submitLabel={t('ncdAssign')} onSubmit={submitAssign}>
              <Field label={t('ncdAssignee')}>{(fid) => <input id={fid} value={a.assignee} onChange={(e) => setA({ ...a, assignee: e.target.value })} required />}</Field>
              <Field label={t('ncdDue')}>{(fid) => <input id={fid} type="date" value={a.dueOn} onChange={(e) => setA({ ...a, dueOn: e.target.value })} required />}</Field>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={a.reasonCode} onChange={(e) => setA({ ...a, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>
          {assign.status}
        </Entry>}
        <Section title={t('ncdMonitoring')}>
          {can(`${NS}.verify`) && waiting > 0 && <div className="pg-reason"><Field label={t('ncdVerifyReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field></div>}
          {(v.monitoring ?? []).length === 0 ? <p className="muted">{t('ncdNoMonitoring')}</p> : (
            <Table caption={t('ncdMonitoring')} head={[t('ncdKind'), t('ncdSource'), t('ncdResult'), t('ncdDate'), t('ncdVerification')]}
              rows={[...(v.monitoring ?? [])].sort((x, y) => Number(!!x.verification) - Number(!!y.verification) || (y.occurredOn ?? '').localeCompare(x.occurredOn ?? '')).map((m) => [t(k(m.kind)), <Clip key="e">{m.sourceEvidence}</Clip>, t(k(m.resultCode)), when(m.occurredOn, lang),
                m.verification ? <StatusBadge key="s" text={t(k(m.verification))} tone={m.verification === 'VERIFIED' ? 'success' : 'danger'} />
                  : can(`${NS}.verify`)
                    ? <span key="a" className="row-actions"><button className="btn small" disabled={verify.busy} onClick={() => decide(m.monitoringId, 'VERIFIED')}>{t('ncdVerify')}</button>
                      <button className="btn small" disabled={verify.busy} onClick={() => decide(m.monitoringId, 'REJECTED')}>{t('ncdReject')}</button></span>
                    : <StatusBadge key="p" text={t('ncdPending')} tone={toneOf('PENDING')} />])} />)}
          {verify.status}
          <p className="muted pg-note">{t('ncdNoClinical')}</p>
        </Section>
      </>)}
    </Page>
  );
}

export function NcdReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<NcdReport>('GET', `${N}/report`));
  return (
    <Page areaKey="programmesNcd" kind="reports" title={t('reportsTitle', { area: t('nav.programmesNcd') })}>
      <ReportExport path={`${N}/report/export`} filename="noncommunicable-diseases-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('ncdRepTitle')}>
          <div className="pg-report-chart"><Bars label={t('ncdRepTitle')} bars={cellBars(r.cells, (c) => t(`ncdc.${c}` as Key), t('ncdRepWithheld'), ['FOLLOW_UP_OVERDUE'])} /></div>
          <Table caption={t('ncdRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.cells ?? []).map((c) => [t(`ncdc.${c.indicator}` as Key), c.suppressed ? t('ncdRepWithheld') : String(c.value)]),
            [t('ncdRepAdherence'), r.followUpAdherencePercent ? `${r.followUpAdherencePercent} %` : t('repNoData')],
            [t('ncdRepUnverified'), String(r.unverifiedMonitoring)],
            [t('ncdRepVersion'), r.definitionVersion ?? t('repNoData')], [t('ncdRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]]} />
          <Table caption={t('ncdRepByCondition')} head={[t('ncdRepCondition'), t('sumCount')]} numeric={[1]}
            rows={(r.activeByCondition ?? []).map((c) => [conditionName(c.indicator, lang), c.suppressed ? t('ncdRepWithheld') : String(c.value)])} />
          <p className="muted pg-note">{t('ncdRepHelp')}</p>
        </Section>)}</Async>
    </Page>
  );
}
