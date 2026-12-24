import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, EmptyState, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When } from '../components/SurvBoard';
import { codeText, who } from '../names';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';

interface OutcomeEvent { outcomeId: string; outcome: string; reviewRef: string; actor: string; at: string }
interface AefiReport {
  reportId: string; reportRef: string; patientLink: string; exposure: string; doseId: string | null; vaccineCode: string | null; doseAdministeredAt: string | null; onsetTime: string; hoursFromDoseToOnset: number | null;
  eventCode: string; seriousness: string; association: string; causality: string; status: string; urgency: string | null; urgentCare: boolean; submittedBy: string; triagedBy: string | null; assessor: string | null;
  assessedBy: string | null; reviewRef: string | null; assessedAt: string | null; officialOutcome: string | null; outcomes: OutcomeEvent[]; createdAt: string;
}
interface Rep { reports: number; serious: number; nonSerious: number; unknownExposure: number; awaitingAssessment: number; urgentAwaitingAssessment: number; assessed: number; meanHoursToAssessment: number | null; byStatus: { seriousness: string; status: string; reports: number }[] }

const V = '/surveillance/vaccine-safety';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'OUTCOME_RECORDED' || s === 'ASSESSED' ? 'success' : s === 'SUBMITTED' ? 'warning' : 'info') as 'success' | 'warning' | 'info';
const STEP: Record<string, string> = { SUBMITTED: 'TRIAGE', TRIAGED: 'ASSIGN', ASSIGNED: 'ASSESS', ASSESSED: 'OUTCOME' };
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`vss.${s}` as Key)} tone={sTone(s)} />; }
function Seriousness({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`vsr.${s}` as Key)} tone={s === 'SERIOUS' ? 'danger' : 'info'} />; }
/** Causality is shown only from an assessment; before that the record says plainly that it has not been assessed. */
function causalityText(t: ReturnType<typeof useSession>['t'], c: string) { return t(`vsc.${c}` as Key); }

function SubmitForm({ onDone }: { onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const submit = useAction();
  const [f, setF] = useState({ reportRef: '', patientLink: '', exposure: 'UNKNOWN', doseId: '', onsetTime: '', eventCode: '', seriousness: 'NON_SERIOUS' });
  const go = async () => {
    const reportId = key.forContent(f);
    const body = { reportId, reportRef: f.reportRef, patientLink: f.patientLink, exposure: f.exposure, doseId: f.exposure === 'LINKED_DOSE' ? f.doseId : null, onsetTime: new Date(f.onsetTime).toISOString(), eventCode: f.eventCode, seriousness: f.seriousness };
    const v = await submit.run(() => api<AefiReport>('POST', `${V}/reports`, body));
    if (v) { key.done(); onDone(v.reportId); }
  };
  return (
    <Form busy={submit.busy} submitLabel={t('vsSubmitDo')} onSubmit={go}>
      <Field label={t('vsRef')}>{(id) => <input id={id} value={f.reportRef} onChange={(e) => setF({ ...f, reportRef: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
      <Field label={t('vsPatient')}>{(id) => <input id={id} value={f.patientLink} onChange={(e) => setF({ ...f, patientLink: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
      <Field label={t('vsExposure')}>{(id) => (
        <select id={id} value={f.exposure} onChange={(e) => setF({ ...f, exposure: e.target.value })}>
          <option value="UNKNOWN">{t('vsx.UNKNOWN')}</option><option value="LINKED_DOSE">{t('vsx.LINKED_DOSE')}</option>
        </select>)}</Field>
      {f.exposure === 'LINKED_DOSE' && <Field label={t('vsDoseId')}>{(id) => <input id={id} value={f.doseId} onChange={(e) => setF({ ...f, doseId: e.target.value })} required pattern="[0-9a-fA-F\-]{36}" />}</Field>}
      <Field label={t('vsOnset')}>{(id) => <input id={id} type="datetime-local" value={f.onsetTime} onChange={(e) => setF({ ...f, onsetTime: e.target.value })} required />}</Field>
      <Field label={t('vsEvent')}>{(id) => <input id={id} value={f.eventCode} onChange={(e) => setF({ ...f, eventCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
      <Field label={t('vsSeriousness')}>{(id) => (
        <select id={id} value={f.seriousness} onChange={(e) => setF({ ...f, seriousness: e.target.value })}>
          <option value="NON_SERIOUS">{t('vsr.NON_SERIOUS')}</option><option value="SERIOUS">{t('vsr.SERIOUS')}</option>
        </select>)}</Field>
    </Form>
  );
}

export function VaccineSafetyWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const list = usePagedList<AefiReport>(`${V}/reports`, 15);
  return (
    <Page areaKey="surveillanceVaccineSafety" kind="workspace" title={t('nav.surveillanceVaccineSafety')} description={t('desc.surveillanceVaccineSafety')}>
      <ReportTop<Rep> areaKey="surveillanceVaccineSafety" charts={(r) => safetyCharts(r, t)} />
      <Section title={t('vsReports')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <EmptyState title={t('sv.emptyReports')}>{t('sv.emptyReportsText')}</EmptyState> : (
          <Table paged caption={t('vsReports')} head={[t('vsRef'), t('vsEvent'), t('vsSeriousness'), t('vsStatus'), t('vsOnset'), t('vsCausality'), t('sv.next'), t('actions')]}
            rows={rows.map((x) => [<Clip key="p">{x.reportRef}</Clip>, codeText(x.eventCode, lang), <Seriousness key="r" s={x.seriousness} />, <Stage key="s" s={x.status} />, <When key="w9" at={x.onsetTime} />, causalityText(t, x.causality), <Step key="n" of={STEP[x.status]} />,
              <Link key={x.reportId} className="btn small" to={paths.record('surveillanceVaccineSafety', x.reportId)}>{t('openRecord')}</Link>])} />)}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      {can('surveillance.vaccine-safety.submit') && <Entry title={t('vsSubmitTitle')}><SubmitForm onDone={(id) => nav(paths.record('surveillanceVaccineSafety', id))} /></Entry>}
      <Foot>{t('vsNote')}</Foot>
    </Page>
  );
}

const STAGES = ['SUBMITTED', 'TRIAGED', 'ASSIGNED', 'ASSESSED', 'OUTCOME_RECORDED'];
const safetyCharts = (r: Rep, t: ReturnType<typeof useSession>['t']): Chart[] => {
  const sum = (test: (b: Rep['byStatus'][number]) => boolean) => (r.byStatus ?? []).filter(test).reduce((a, b) => a + b.reports, 0);
  return [
    { title: t('sv.stages'), bars: STAGES.map((s) => ({ label: t(`vss.${s}` as Key), value: sum((b) => b.status === s), tone: s === 'SUBMITTED' ? 'wait' : s === 'OUTCOME_RECORDED' ? 'ok' : undefined })) },
    { title: t('sv.seriousness'), bars: [{ label: t('vsr.SERIOUS'), value: r.serious, tone: 'act' }, { label: t('vsr.NON_SERIOUS'), value: r.nonSerious }, { label: t('vsRepUrgent'), value: r.urgentAwaitingAssessment, tone: 'act' }] },
  ];
};

export function VaccineSafetyRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<AefiReport>('GET', `${V}/reports/${rid}`), [id]);
  const step = useAction();
  const outcomeKey = useRequestKey();
  const [cur, setCur] = useState<AefiReport | null>(null);
  const [tri, setTri] = useState({ urgency: 'ROUTINE', reasonCode: '' });
  const [assessor, setAssessor] = useState('');
  const [asm, setAsm] = useState({ causality: 'INDETERMINATE', reviewRef: '' });
  const [out, setOut] = useState({ outcome: 'RECOVERING', reviewRef: '' });
  const v = cur ?? rec.data;
  const send = async (path: string, body: unknown, after?: () => void) => { const r = await step.run(() => api<AefiReport>('POST', `${V}/reports/${rid}/${path}`, body)); if (r) { setCur(r); after?.(); } };
  return (
    <Page areaKey="surveillanceVaccineSafety" kind="record" title={t('recordTitle', { area: t('nav.surveillanceVaccineSafety') })} recordLabel={v ? `${v.reportRef} · ${codeText(v.eventCode, lang)}` : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        {v.urgentCare && <Notice kind="warning" role="alert">{t('vsUrgent')}</Notice>}
        <Section title={`${v.reportRef} · ${codeText(v.eventCode, lang)}`}>
          <dl className="facts sb-facts">
            <div><dt>{t('vsStatus')}</dt><dd><Stage s={v.status} /></dd></div>
            <div><dt>{t('vsSeriousness')}</dt><dd><Seriousness s={v.seriousness} /></dd></div>
            <div><dt>{t('vsPatient')}</dt><dd>{v.patientLink}</dd></div>
            <div><dt>{t('vsExposure')}</dt><dd>{t(`vsx.${v.exposure}` as Key)}{v.vaccineCode ? ` · ${codeText(v.vaccineCode, lang)}` : ''}</dd></div>
            {v.doseId && <><div><dt>{t('vsDoseId')}</dt><dd><Clip>{v.doseId}</Clip></dd></div></>}
            <div><dt>{t('vsOnset')}</dt><dd>{when(v.onsetTime, lang)}</dd></div>
            {v.hoursFromDoseToOnset !== null && <><div><dt>{t('vsHours')}</dt><dd>{v.hoursFromDoseToOnset} h</dd></div></>}
            <div><dt>{t('vsAssociation')}</dt><dd>{t(`vsa.${v.association}` as Key)}</dd></div>
            <div><dt>{t('vsCausality')}</dt><dd>{causalityText(t, v.causality)}</dd></div>
            <div><dt>{t('vsUrgencyIs')}</dt><dd>{v.urgency ? t(`vsu.${v.urgency}` as Key) : '—'}</dd></div>
            <div><dt>{t('vsAssessorIs')}</dt><dd>{who(v.assessor)}</dd></div>
            <div><dt>{t('vsReviewIs')}</dt><dd><Clip>{v.reviewRef}</Clip></dd></div>
            <div><dt>{t('vsOfficialOutcome')}</dt><dd>{v.officialOutcome ? t(`vso.${v.officialOutcome}` as Key) : '—'}</dd></div>
          </dl>
          <p className="muted">{t('vsAssocNote')}</p>
          {step.status}
        </Section>
        {can('surveillance.vaccine-safety.triage') && v.status === 'SUBMITTED' && (
          <Section title={t('vsTriage')}>
            <Form busy={step.busy} submitLabel={t('vsTriageDo')} onSubmit={() => send('triage', tri)}>
              <Field label={t('vsUrgencyIs')}>{(fid) => (
                <select id={fid} value={tri.urgency} onChange={(e) => setTri({ ...tri, urgency: e.target.value })}><option value="ROUTINE">{t('vsu.ROUTINE')}</option><option value="URGENT">{t('vsu.URGENT')}</option></select>)}</Field>
              <Field label={t('vsReason')}>{(fid) => <input id={fid} value={tri.reasonCode} onChange={(e) => setTri({ ...tri, reasonCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            </Form>
          </Section>)}
        {can('surveillance.vaccine-safety.assign') && v.status === 'TRIAGED' && (
          <Section title={t('vsAssign')}>
            <Form busy={step.busy} submitLabel={t('vsAssignDo')} onSubmit={() => send('assignment', { assessor })}>
              <Field label={t('vsAssessorId')}>{(fid) => <input id={fid} value={assessor} onChange={(e) => setAssessor(e.target.value)} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            </Form>
          </Section>)}
        {can('surveillance.vaccine-safety.assess') && v.status === 'ASSIGNED' && subject === v.assessor && (
          <Section title={t('vsAssess')}>
            <Form busy={step.busy} submitLabel={t('vsAssessDo')} onSubmit={() => send('assessment', asm)}>
              <Field label={t('vsCausality')}>{(fid) => (
                <select id={fid} value={asm.causality} onChange={(e) => setAsm({ ...asm, causality: e.target.value })}>
                  {['CONSISTENT_WITH_VACCINE', 'INDETERMINATE', 'COINCIDENTAL', 'UNCLASSIFIABLE'].map((c) => <option key={c} value={c}>{causalityText(t, c)}</option>)}
                </select>)}</Field>
              <Field label={t('vsReviewRef')}>{(fid) => <input id={fid} value={asm.reviewRef} onChange={(e) => setAsm({ ...asm, reviewRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>
          </Section>)}
        <Section title={t('vsOutcomes')}>
          {(v.outcomes ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
            <Table caption={t('vsOutcomes')} head={[t('vsOutcome'), t('vsReviewRef'), t('vsBy'), t('vsAt')]}
              rows={(v.outcomes ?? []).map((o) => [t(`vso.${o.outcome}` as Key), o.reviewRef, who(o.actor), <When key="w10" at={o.at} />])} />)}
          {can('surveillance.vaccine-safety.outcome') && (v.status === 'ASSESSED' || v.status === 'OUTCOME_RECORDED') && (
            <Form busy={step.busy} submitLabel={t('vsOutcomeDo')} onSubmit={() => send('outcomes', { outcomeId: outcomeKey.forContent(out), ...out }, () => { outcomeKey.done(); setOut({ outcome: 'RECOVERING', reviewRef: '' }); })}>
              <Field label={t('vsOutcome')}>{(fid) => (
                <select id={fid} value={out.outcome} onChange={(e) => setOut({ ...out, outcome: e.target.value })}>
                  {['RECOVERED', 'RECOVERING', 'NOT_RECOVERED', 'SEQUELAE', 'DIED', 'UNKNOWN'].map((o) => <option key={o} value={o}>{t(`vso.${o}` as Key)}</option>)}
                </select>)}</Field>
              <Field label={t('vsReviewRef')}>{(fid) => <input id={fid} value={out.reviewRef} onChange={(e) => setOut({ ...out, reviewRef: e.target.value })} required pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
            </Form>)}
        </Section>
      </>)}
    </Page>
  );
}

export function VaccineSafetyReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${V}/report`));
  return (
    <Page areaKey="surveillanceVaccineSafety" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceVaccineSafety') })}>
      <Async load={r}>{(x) => (<>
        <Side>{safetyCharts(x, t).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Side><Section title={t('vsSummary')}>
          <Table caption={t('vsSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('vsRepTotal'), String(x.reports)], [t('vsRepSerious'), String(x.serious)], [t('vsRepNonSerious'), String(x.nonSerious)], [t('vsRepUnknown'), String(x.unknownExposure)],
            [t('vsRepAwaiting'), String(x.awaitingAssessment)], [t('vsRepUrgent'), String(x.urgentAwaitingAssessment)], [t('vsRepAssessed'), String(x.assessed)],
            [t('vsRepLatency'), x.meanHoursToAssessment === null ? t('vsNoLatency') : `${x.meanHoursToAssessment} h`]]} />
        </Section>
        <Section title={t('vsByStatus')}>
          {(x.byStatus ?? []).length === 0 ? <p className="muted">{t('vsNone')}</p> : (
            <Table caption={t('vsByStatus')} head={[t('vsSeriousness'), t('vsStatus'), t('sumCount')]} numeric={[2]} rows={(x.byStatus ?? []).map((b) => [t(`vsr.${b.seriousness}` as Key), t(`vss.${b.status}` as Key), String(b.reports)])} />)}
        </Section></Side></>)}</Async>
      <Entry title={t('sv.export')}><ReportExport path={`${V}/report/export`} filename="vaccine-safety-report.csv" /></Entry>
    </Page>
  );
}
