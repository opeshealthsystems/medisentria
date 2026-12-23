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
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import type { Key } from '../i18n';

interface Milestone { milestoneId: string; kind: string; sourceEvidence: string; resultCode: string; occurredOn: string; actor: string; verification: string | null; verifiedBy: string | null }
interface FollowUp { assignmentId: string; assignee: string; dueOn: string; reasonCode: string; actor: string; done: boolean; overdue: boolean }
interface HivRecord { recordId: string; enrolmentRef: string; episodeId: string; patientLink: string; programmeRef: string; packId: string; policyVersion: string;
  caseClassification: string | null; stillConfirmed: boolean; latestOutcome: string | null; milestones: Milestone[]; followUp: FollowUp | null; enrolledBy: string }
interface Eligible { episodeId: string; patientLink: string; conditionCode: string }
interface Cell { indicator: string; value: number | null; suppressed: boolean }
interface HivReport { programmeRef: string; definitionVersion: string | null; suppressionThreshold: number; cascade: Cell[]; suppressedPercentOfTested: string | null;
  unverifiedMilestones: number; followUpOverdue: number; sourceWatermark: string | null }

const H = '/programmes/hiv';
const RESULTS: Record<string, string[]> = {
  TREATMENT_START: ['STARTED'], VIRAL_LOAD: ['SUPPRESSED', 'NOT_SUPPRESSED', 'INVALID_SAMPLE'], FOLLOW_UP_VISIT: ['ATTENDED', 'MISSED'],
  OUTCOME: ['TRANSFERRED_OUT', 'DIED', 'LOST_TO_FOLLOW_UP', 'STOPPED_TREATMENT'],
};
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';

export function HivWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const enrol = useAction();
  const key = useRequestKey();
  const [pick, setPick] = useState('');
  const [ref, setRef] = useState('');
  const [facility, setFacility] = useState('');
  const records = usePagedList<HivRecord>(`${H}/records`, undefined, 200);
  const report = useAreaReport<HivReport>('programmesHiv');
  const eligible = useLoad(() => (can('programmes.hiv.enrol') ? api<Eligible[]>('GET', `${H}/eligible-episodes`) : Promise.resolve([] as Eligible[])));
  const care = (r: HivRecord): CareRow => { const m = [...(r.milestones ?? [])].sort((x, y) => (x.occurredOn ?? '').localeCompare(y.occurredOn ?? '')).at(-1); return { id: r.recordId, ref: r.enrolmentRef, confirmed: r.stillConfirmed,
    outcome: r.latestOutcome ? label(STATE_LABELS, r.latestOutcome, lang) : null, last: m ? `${label(STATE_LABELS, m.kind, lang)}: ${label(STATE_LABELS, m.resultCode, lang)}` : null, lastOn: m?.occurredOn ?? null, follow: r.followUp, toCheck: (r.milestones ?? []).filter((x) => !x.verification).length }; };
  const submit = async () => {
    const recordId = key.forContent({ pick, ref, facility });
    const v = await enrol.run(() => api<HivRecord>('POST', `${H}/records`, { recordId, episodeId: pick, enrolmentRef: ref, facilityRef: facility || null }));
    if (v) { key.done(); nav(paths.record('programmesHiv', v.recordId)); }
  };
  return (
    <Page areaKey="programmesHiv" kind="workspace" title={t('nav.programmesHiv')} description={t('desc.programmesHiv')}>
      <AreaStrip areaKey="programmesHiv" />
      <div className="pg-cols">
        {report && <Section title={t('hivRepTitle')}><Bars label={t('hivRepTitle')} bars={cellBars(report.cascade, (c) => t(`hivc.${c}` as Key), t('hivRepWithheld'))} /></Section>}
        <DueSoon areaKey="programmesHiv" list={records} of={care} />
      </div>
      <CareList areaKey="programmesHiv" list={records} of={care} title={t('hivList')} refLabel={t('hivEnrolRef')} emptyTitle={t('pgx.noPeople')} emptyText={t('pgx.noPeopleSay')} />
      {can('programmes.hiv.enrol') && (
        <Entry title={t('hivEnrol')}>
          <Async load={eligible}>{(rows) => rows.length === 0 ? <p className="muted">{t('hivNoneEligible')}</p> : (
            <Form busy={enrol.busy} submitLabel={t('hivEnrol')} onSubmit={submit}>
              <Field label={t('hivEpisode')}>{(id) => (
                <select id={id} value={pick} onChange={(e) => setPick(e.target.value)} required>
                  <option value="">—</option>
                  {rows.map((e) => <option key={e.episodeId} value={e.episodeId}>{e.patientLink}</option>)}
                </select>)}</Field>
              <Field label={t('hivEnrolRef')}>{(id) => <input id={id} value={ref} onChange={(e) => setRef(e.target.value)} required pattern={REF} />}</Field>
              <FacilityPicker base={H} value={facility} onChange={setFacility} />
            </Form>)}</Async>
          {enrol.status}
        </Entry>
      )}
    </Page>
  );
}

export function HivRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const day = useDay();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<HivRecord>('GET', `${H}/records/${rid}`), [id]);
  const add = useAction();
  const verify = useAction();
  const assign = useAction();
  const addKey = useRequestKey();
  const assignKey = useRequestKey();
  const [current, setCurrent] = useState<HivRecord | null>(null);
  const [f, setF] = useState({ kind: 'TREATMENT_START', sourceEvidence: '', resultCode: 'STARTED', occurredOn: '' });
  const [reason, setReason] = useState('SOURCE_CHECKED');
  const [a, setA] = useState({ assignee: '', dueOn: '', reasonCode: 'OVERDUE' });
  const v = current ?? rec.data;
  const waiting = (v?.milestones ?? []).filter((m) => !m.verification).length;
  const submitMilestone = async () => {
    const milestoneId = addKey.forContent(f);
    const x = await add.run(() => api<HivRecord>('POST', `${H}/records/${rid}/milestones`, { ...f, milestoneId, occurredOn: new Date(f.occurredOn).toISOString() }));
    if (x) { addKey.done(); setCurrent(x); }
  };
  const decide = async (milestoneId: string, decision: 'VERIFIED' | 'REJECTED') => {
    const x = await verify.run(() => api<HivRecord>('POST', `${H}/records/${rid}/milestones/${encodeURIComponent(milestoneId)}/verification`, { decision, reasonCode: reason }));
    if (x) setCurrent(x);
  };
  const submitAssign = async () => {
    const assignmentId = assignKey.forContent(a);
    const x = await assign.run(() => api<HivRecord>('POST', `${H}/records/${rid}/follow-up`, { ...a, assignmentId }));
    if (x) { assignKey.done(); setCurrent(x); }
  };
  return (
    <Page areaKey="programmesHiv" kind="record" title={t('recordTitle', { area: t('nav.programmesHiv') })} recordLabel={v?.enrolmentRef}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        <Section title={v.enrolmentRef}>
          <Facts items={[[t('hivStill'), v.stillConfirmed ? t('hivYes') : t('hivNo')], [t('hivOutcome'), v.latestOutcome ? label(STATE_LABELS, v.latestOutcome, lang) : t('hivNoOutcome')],
            [t('hivFollowUp'), v.followUp ? <StatusBadge text={t(v.followUp.done ? 'hivFollowDone' : v.followUp.overdue ? 'hivFollowOverdue' : 'hivFollowOpen')} tone={v.followUp.done ? 'success' : v.followUp.overdue ? 'danger' : 'info'} /> : t('hivNoFollowUp')],
            v.followUp && [t('hivDue'), day(v.followUp.dueOn)], v.followUp && [t('hivAssignee'), <Person key="p">{v.followUp.assignee}</Person>], [t('hivPack'), <Clip key="k">{v.policyVersion}</Clip>]]} />
          <NextStep>{waiting > 0 ? t('pgx.doCheck', { n: waiting }) : v.latestOutcome ? t('pgx.doNothing') : !v.stillConfirmed ? t('pgx.doReview') : v.followUp?.overdue && !v.followUp.done ? t('pgx.doSee') : v.followUp && !v.followUp.done ? t('pgx.doVisit') : t('pgx.doPlan')}</NextStep>
        </Section>
        {can('programmes.hiv.milestone') && <Entry title={t('hivAdd')} open={waiting === 0 && !v.latestOutcome}>
            <Form busy={add.busy} submitLabel={t('hivAdd')} onSubmit={submitMilestone}>
              <Field label={t('hivKind')}>{(fid) => <select id={fid} value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value, resultCode: RESULTS[e.target.value][0] })}>
                {Object.keys(RESULTS).map((k) => <option key={k} value={k}>{label(STATE_LABELS, k, lang)}</option>)}</select>}</Field>
              <Field label={t('hivSource')}>{(fid) => <input id={fid} value={f.sourceEvidence} onChange={(e) => setF({ ...f, sourceEvidence: e.target.value })} required pattern={REF} />}</Field>
              <Field label={t('hivResult')}>{(fid) => <select id={fid} value={f.resultCode} onChange={(e) => setF({ ...f, resultCode: e.target.value })}>
                {RESULTS[f.kind].map((x) => <option key={x} value={x}>{label(STATE_LABELS, x, lang)}</option>)}</select>}</Field>
              <Field label={t('hivDate')}>{(fid) => <input id={fid} type="datetime-local" value={f.occurredOn} onChange={(e) => setF({ ...f, occurredOn: e.target.value })} required />}</Field>
            </Form>
          {add.status}
        </Entry>}
        {can('programmes.hiv.follow-up.assign') && <Entry title={t('hivAssign')}>
            <Form busy={assign.busy} submitLabel={t('hivAssign')} onSubmit={submitAssign}>
              <Field label={t('hivAssignee')}>{(fid) => <input id={fid} value={a.assignee} onChange={(e) => setA({ ...a, assignee: e.target.value })} required />}</Field>
              <Field label={t('hivDue')}>{(fid) => <input id={fid} type="date" value={a.dueOn} onChange={(e) => setA({ ...a, dueOn: e.target.value })} required />}</Field>
              <Field label={t('sigReason')}>{(fid) => <input id={fid} value={a.reasonCode} onChange={(e) => setA({ ...a, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>
          {assign.status}
        </Entry>}
        <Section title={t('hivMilestones')}>
          {can('programmes.hiv.verify') && waiting > 0 && <div className="pg-reason"><Field label={t('hivVerifyReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern={CODE} />}</Field></div>}
          {(v.milestones ?? []).length === 0 ? <p className="muted">{t('hivNoMilestones')}</p> : (
            <Table caption={t('hivMilestones')} head={[t('hivKind'), t('hivSource'), t('hivResult'), t('hivDate'), t('hivVerification')]}
              rows={[...(v.milestones ?? [])].sort((x, y) => Number(!!x.verification) - Number(!!y.verification) || (y.occurredOn ?? '').localeCompare(x.occurredOn ?? '')).map((m) => [label(STATE_LABELS, m.kind, lang), <Clip key="e">{m.sourceEvidence}</Clip>, label(STATE_LABELS, m.resultCode, lang), when(m.occurredOn, lang),
                m.verification ? <StatusBadge key="s" text={label(STATE_LABELS, m.verification, lang)} tone={m.verification === 'VERIFIED' ? 'success' : 'danger'} />
                  : can('programmes.hiv.verify')
                    ? <span key="a" className="row-actions"><button className="btn small" disabled={verify.busy} onClick={() => decide(m.milestoneId, 'VERIFIED')}>{t('hivVerify')}</button>
                      <button className="btn small" disabled={verify.busy} onClick={() => decide(m.milestoneId, 'REJECTED')}>{t('hivRejectMilestone')}</button></span>
                    : <StatusBadge key="p" text={t('hivPending')} tone={toneOf('PENDING')} />])} />)}
          {verify.status}
          <p className="muted pg-note">{t('hivNoClinical')}</p>
        </Section>
      </>)}
    </Page>
  );
}

export function HivReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<HivReport>('GET', `${H}/report`));
  return (
    <Page areaKey="programmesHiv" kind="reports" title={t('reportsTitle', { area: t('nav.programmesHiv') })}>
      <ReportExport path={`${H}/report/export`} filename="hiv-report.csv" />
      <Async load={report}>{(r) => (
        <Section title={t('hivRepTitle')}>
          <div className="pg-report-chart"><Bars label={t('hivRepTitle')} bars={cellBars(r.cascade, (c) => t(`hivc.${c}` as Key), t('hivRepWithheld'))} /></div>
          <Table caption={t('hivRepTitle')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            ...(r.cascade ?? []).map((c) => [t(`hivc.${c.indicator}` as Key), c.suppressed ? t('hivRepWithheld') : String(c.value)]),
            [t('hivRepPercent'), r.suppressedPercentOfTested ?? t('repNoData')],
            [t('hivRepUnverified'), String(r.unverifiedMilestones)], [t('hivRepOverdue'), String(r.followUpOverdue)],
            [t('hivRepVersion'), r.definitionVersion ?? t('repNoData')], [t('hivRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]]} />
          <p className="muted pg-note">{t('hivRepHelp')}</p>
        </Section>)}</Async>
    </Page>
  );
}
