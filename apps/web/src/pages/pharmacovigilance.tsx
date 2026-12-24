import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll } from '../api';
import { SubSection, Async, EmptyState, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Clip, Foot, ReportTop, Side, Step, type Chart, When, Two } from '../components/SurvBoard';
import { codeText, dayOf, who } from '../names';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
import { today } from '../format';

interface OutcomeEvent { outcomeId: string; outcome: string; reviewRef: string; actor: string; at: string }
interface Product { productId: string; productRef: string; medicineCode: string; batchRef: string; registeredBy: string }
interface PvReport {
  reportId: string; reportRef: string; reportType: string; patientLink: string | null; exposure: string; productRef: string | null; medicineCode: string; batchRef: string | null; reactionCode: string | null; defectCode: string | null;
  exposureStart: string | null; onsetTime: string; seriousness: string; association: string; finding: string; status: string; urgency: string | null; urgentCare: boolean; submittedBy: string; triagedBy: string | null;
  assessor: string | null; assessedBy: string | null; reviewRef: string | null; assessedAt: string | null; officialOutcome: string | null; outcomes: OutcomeEvent[]; createdAt: string;
}
interface Threshold { thresholdId: string; medicineCode: string; reactionCode: string; windowDays: number; minPatients: number; versionLabel: string; state: string; proposedBy: string }
interface Submission { submissionId: string; authorityRef: string; contractVersion: string; payloadHash: string; approvalRef: string; state: string; recordedBy: string; createdAt: string }
interface Evaluation {
  evaluationId: string; thresholdId: string; medicineCode: string; reactionCode: string; asOf: string; windowStart: string; reportCount: number; patientCount: number; coincidentalExcluded: number; outcome: string;
  review: string | null; reviewReason: string | null; evaluatedBy: string; note: string; submission: Submission | null; createdAt: string;
}
interface Rep {
  reports: number; adr: number; quality: number; serious: number; awaitingAssessment: number; urgentAwaitingAssessment: number; assessed: number; meanHoursToAssessment: number | null; signalsForReview: number;
  signalsReviewed: number; signalsInvestigated: number; signalsDismissed: number; submissionsRecorded: number; byStatus: { reportType: string; status: string; reports: number }[];
}

const V = '/surveillance/pharmacovigilance';
const A = 'surveillancePharmacovigilance' as const;
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const sTone = (s: string) => (s === 'OUTCOME_RECORDED' || s === 'ASSESSED' ? 'success' : s === 'SUBMITTED' ? 'warning' : 'info') as 'success' | 'warning' | 'info';
const STEP: Record<string, string> = { SUBMITTED: 'TRIAGE', TRIAGED: 'ASSIGN', ASSIGNED: 'ASSESS', ASSESSED: 'OUTCOME' };
function Stage({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`pvs.${s}` as Key)} tone={sTone(s)} />; }
function Seriousness({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`pvr.${s}` as Key)} tone={s === 'SERIOUS' ? 'danger' : 'info'} />; }
function Verdict({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`pve.${s}` as Key)} tone={s === 'SIGNAL_FOR_REVIEW' ? 'warning' : 'neutral'} />; }

/** At most this many server pages (200 rows each) are read for a chooser. */
const CHOICE_PAGES = 5;
const TOO_MANY = CHOICE_PAGES * 200;

function ProductForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [f, setF] = useState({ productRef: '', medicineCode: '', batchRef: '' });
  const go = async () => {
    const v = await act.run(() => api<Product>('POST', `${V}/products`, { productId: key.forContent(f), ...f }));
    if (v) { key.done(); setF({ productRef: '', medicineCode: '', batchRef: '' }); onDone(); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('pvProductDo')} onSubmit={go}>
      <Field label={t('pvProductRef')}>{(id) => <input id={id} value={f.productRef} onChange={(e) => setF({ ...f, productRef: e.target.value })} required pattern={REF} />}</Field>
      <Field label={t('pvMedicine')}>{(id) => <input id={id} value={f.medicineCode} onChange={(e) => setF({ ...f, medicineCode: e.target.value })} required pattern={CODE} />}</Field>
      <Field label={t('pvBatch')}>{(id) => <input id={id} value={f.batchRef} onChange={(e) => setF({ ...f, batchRef: e.target.value })} required pattern={REF} />}</Field>
      {act.status}
    </Form>
  );
}

function SubmitForm({ products, onDone }: { products: Product[]; onDone: (id: string) => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const submit = useAction();
  const [f, setF] = useState({ reportType: 'ADR', reportRef: '', patientLink: '', productRef: '', medicineCode: '', reactionCode: '', defectCode: '', exposureStart: '', onsetTime: '', seriousness: 'NON_SERIOUS' });
  const adr = f.reportType === 'ADR';
  const go = async () => {
    const reportId = key.forContent(f);
    const body = {
      reportId, reportRef: f.reportRef, reportType: f.reportType, patientLink: adr ? f.patientLink : null, productRef: f.productRef || null, medicineCode: f.productRef ? null : f.medicineCode,
      reactionCode: adr ? f.reactionCode : null, defectCode: adr ? null : f.defectCode, exposureStart: f.exposureStart ? new Date(f.exposureStart).toISOString() : null, onsetTime: new Date(f.onsetTime).toISOString(), seriousness: f.seriousness,
    };
    const v = await submit.run(() => api<PvReport>('POST', `${V}/reports`, body));
    if (v) { key.done(); onDone(v.reportId); }
  };
  return (
    <Form busy={submit.busy} submitLabel={t('pvSubmitDo')} onSubmit={go}>
      <Field label={t('pvType')}>{(id) => (
        <select id={id} value={f.reportType} onChange={(e) => setF({ ...f, reportType: e.target.value })}><option value="ADR">{t('pvt.ADR')}</option><option value="QUALITY">{t('pvt.QUALITY')}</option></select>)}</Field>
      <Field label={t('pvRef')}>{(id) => <input id={id} value={f.reportRef} onChange={(e) => setF({ ...f, reportRef: e.target.value })} required pattern={CODE} />}</Field>
      {adr && <Field label={t('pvPatient')}>{(id) => <input id={id} value={f.patientLink} onChange={(e) => setF({ ...f, patientLink: e.target.value })} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>}
      <Field label={t('pvProduct')}>{(id) => products.length >= TOO_MANY ? <input id={id} value={f.productRef} onChange={(e) => setF({ ...f, productRef: e.target.value })} pattern={REF} /> : (
        <select id={id} value={f.productRef} onChange={(e) => setF({ ...f, productRef: e.target.value })}>
          <option value="">{t('pvProductNone')}</option>{products.map((p) => <option key={p.productId} value={p.productRef}>{`${p.productRef} · ${p.medicineCode} · ${p.batchRef}`}</option>)}
        </select>)}</Field>
      {!f.productRef && <Field label={t('pvMedicine')}>{(id) => <input id={id} value={f.medicineCode} onChange={(e) => setF({ ...f, medicineCode: e.target.value })} required pattern={CODE} />}</Field>}
      {adr
        ? <Field label={t('pvReaction')}>{(id) => <input id={id} value={f.reactionCode} onChange={(e) => setF({ ...f, reactionCode: e.target.value })} required pattern={CODE} />}</Field>
        : <Field label={t('pvDefect')}>{(id) => <input id={id} value={f.defectCode} onChange={(e) => setF({ ...f, defectCode: e.target.value })} required pattern={CODE} />}</Field>}
      <Field label={t('pvExposureStart')}>{(id) => <input id={id} type="datetime-local" value={f.exposureStart} onChange={(e) => setF({ ...f, exposureStart: e.target.value })} />}</Field>
      <Field label={t('pvOnset')}>{(id) => <input id={id} type="datetime-local" value={f.onsetTime} onChange={(e) => setF({ ...f, onsetTime: e.target.value })} required />}</Field>
      <Field label={t('pvSeriousness')}>{(id) => (
        <select id={id} value={f.seriousness} onChange={(e) => setF({ ...f, seriousness: e.target.value })}><option value="NON_SERIOUS">{t('pvr.NON_SERIOUS')}</option><option value="SERIOUS">{t('pvr.SERIOUS')}</option></select>)}</Field>
    </Form>
  );
}

function ThresholdForm({ onDone }: { onDone: () => void }) {
  const { t } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [f, setF] = useState({ medicineCode: '', reactionCode: '', windowDays: '30', minPatients: '3', versionLabel: '' });
  const go = async () => {
    const v = await act.run(() => api<Threshold>('POST', `${V}/thresholds`, { thresholdId: key.forContent(f), ...f, windowDays: Number(f.windowDays), minPatients: Number(f.minPatients) }));
    if (v) { key.done(); onDone(); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('pvThresholdDo')} onSubmit={go}>
      <Field label={t('pvMedicine')}>{(id) => <input id={id} value={f.medicineCode} onChange={(e) => setF({ ...f, medicineCode: e.target.value })} required pattern={CODE} />}</Field>
      <Field label={t('pvReaction')}>{(id) => <input id={id} value={f.reactionCode} onChange={(e) => setF({ ...f, reactionCode: e.target.value })} required pattern={CODE} />}</Field>
      <Field label={t('pvWindow')}>{(id) => <input id={id} type="number" min={1} max={730} value={f.windowDays} onChange={(e) => setF({ ...f, windowDays: e.target.value })} required />}</Field>
      <Field label={t('pvMinPatients')}>{(id) => <input id={id} type="number" min={2} max={100000} value={f.minPatients} onChange={(e) => setF({ ...f, minPatients: e.target.value })} required />}</Field>
      <Field label={t('pvVersion')}>{(id) => <input id={id} value={f.versionLabel} onChange={(e) => setF({ ...f, versionLabel: e.target.value })} required pattern={CODE} />}</Field>
      {act.status}
    </Form>
  );
}

function DecideForm({ id, onDone }: { id: string; onDone: () => void }) {
  const { t } = useSession();
  const act = useAction();
  const [f, setF] = useState({ decision: 'APPROVE', approvalRef: '' });
  const go = async () => { const v = await act.run(() => api<Threshold>('POST', `${V}/thresholds/${encodeURIComponent(id)}/decision`, f)); if (v) onDone(); };
  return (
    <Form busy={act.busy} submitLabel={t('pvDecideDo')} onSubmit={go}>
      <Field label={t('pvDecision')}>{(fid) => (
        <select id={fid} value={f.decision} onChange={(e) => setF({ ...f, decision: e.target.value })}><option value="APPROVE">{t('pvApprove')}</option><option value="REJECT">{t('pvReject')}</option></select>)}</Field>
      <Field label={t('pvApprovalRef')}>{(fid) => <input id={fid} value={f.approvalRef} onChange={(e) => setF({ ...f, approvalRef: e.target.value })} required pattern={REF} />}</Field>
      {act.status}
    </Form>
  );
}

function EvaluateForm({ thresholds, onDone }: { thresholds: Threshold[]; onDone: () => void }) {
  const { t, lang } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const approved = thresholds.filter((x) => x.state === 'APPROVED');
  const [f, setF] = useState({ thresholdId: '', asOf: today() });
  const go = async () => {
    const body = { evaluationId: key.forContent(f), thresholdId: f.thresholdId || approved[0]?.thresholdId, asOf: f.asOf };
    const v = await act.run(() => api<Evaluation>('POST', `${V}/evaluations`, body));
    if (v) { key.done(); onDone(); }
  };
  return (
    <Form busy={act.busy} submitLabel={t('pvEvaluateDo')} onSubmit={go}>
      <Field label={t('pvThresholdPick')}>{(id) => (
        <select id={id} value={f.thresholdId} onChange={(e) => setF({ ...f, thresholdId: e.target.value })} required>
          {approved.map((x) => <option key={x.thresholdId} value={x.thresholdId}>{`${codeText(x.medicineCode, lang)} · ${codeText(x.reactionCode, lang)} · ${x.versionLabel}`}</option>)}
        </select>)}</Field>
      <Field label={t('pvAsOf')}>{(id) => <input id={id} type="date" value={f.asOf} onChange={(e) => setF({ ...f, asOf: e.target.value })} required />}</Field>
      {act.status}
    </Form>
  );
}

function SignalActions({ e, onDone }: { e: Evaluation; onDone: () => void }) {
  const { t, can } = useSession();
  const rev = useAction();
  const sub = useAction();
  const [r, setR] = useState({ decision: 'INVESTIGATE', reasonCode: '' });
  const [s, setS] = useState({ authorityRef: '', approvalRef: '' });
  const subKey = useRequestKey();
  const id = encodeURIComponent(e.evaluationId);
  return (<>
    {can('surveillance.pharmacovigilance.signal.review') && e.outcome === 'SIGNAL_FOR_REVIEW' && !e.review && (
      <Form busy={rev.busy} submitLabel={t('pvReviewDo')} onSubmit={async () => { const v = await rev.run(() => api<Evaluation>('POST', `${V}/evaluations/${id}/review`, { decision: r.decision, reasonCode: r.decision === 'DISMISS' ? r.reasonCode : null })); if (v) onDone(); }}>
        <Field label={t('pvDecision')}>{(fid) => (
          <select id={fid} value={r.decision} onChange={(x) => setR({ ...r, decision: x.target?.value })}><option value="INVESTIGATE">{t('pvrv.INVESTIGATE')}</option><option value="DISMISS">{t('pvrv.DISMISS')}</option></select>)}</Field>
        {r.decision === 'DISMISS' && <Field label={t('pvReason')}>{(fid) => <input id={fid} value={r.reasonCode} onChange={(x) => setR({ ...r, reasonCode: x.target?.value })} required pattern={CODE} />}</Field>}
        {rev.status}
      </Form>)}
    {can('surveillance.pharmacovigilance.submission') && e.review === 'INVESTIGATE' && !e.submission && (
      <Form busy={sub.busy} submitLabel={t('pvSubmissionDo')} onSubmit={async () => { const v = await sub.run(() => api<Evaluation>('POST', `${V}/evaluations/${id}/submission`, { submissionId: subKey.forContent(s), contractVersion: 'v1', ...s })); if (v) { subKey.done(); onDone(); } }}>
        <p className="muted">{t('pvSubmissionNote')}</p>
        <Field label={t('pvAuthority')}>{(fid) => <input id={fid} value={s.authorityRef} onChange={(x) => setS({ ...s, authorityRef: x.target?.value })} required pattern={REF} />}</Field>
        <Field label={t('pvApprovalRef')}>{(fid) => <input id={fid} value={s.approvalRef} onChange={(x) => setS({ ...s, approvalRef: x.target?.value })} required pattern={REF} />}</Field>
        {sub.status}
      </Form>)}
  </>);
}

export function PharmacovigilanceWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const list = usePagedList<PvReport>(`${V}/reports`, 15);
  const products = usePagedList<Product>(`${V}/products`, 10);
  const thresholds = usePagedList<Threshold>(`${V}/thresholds`);
  const evals = usePagedList<Evaluation>(`${V}/evaluations`, 10);
  // The chooser offers every registered product while the register is small enough to choose from; past that its reference is typed.
  const productChoices = useLoad(() => (can('surveillance.pharmacovigilance.submit') ? apiAll<Product>(`${V}/products`, CHOICE_PAGES) : Promise.resolve([] as Product[])));
  const reloadSignals = () => { thresholds.reload(); evals.reload(); };
  return (
    <Page areaKey={A} kind="workspace" title={t('nav.surveillancePharmacovigilance')} description={t('desc.surveillancePharmacovigilance')}>
      <ReportTop<Rep> areaKey={A} charts={(r) => pvCharts(r, t)} />
      <Section title={t('pvReports')}>
        <Async load={list}>{(rows) => rows.length === 0 ? <EmptyState title={t('sv.emptyReports')}>{t('sv.emptyReportsText')}</EmptyState> : (
          <Table paged caption={t('pvReports')} head={[t('pvRef'), t('pvMedicine'), t('sv.what'), t('pvSeriousness'), t('pvStatus'), t('pvFinding'), t('sv.next'), t('actions')]}
            rows={rows.map((x) => [<Two key="p" main={x.reportRef} sub={t(`pvt.${x.reportType}` as Key)} />, codeText(x.medicineCode, lang), codeText(x.reactionCode ?? x.defectCode, lang), <Seriousness key="r" s={x.seriousness} />, <Stage key="s" s={x.status} />, t(`pvf.${x.finding}` as Key), <Step key="n" of={x.reportType === 'QUALITY' && x.status === 'ASSESSED' ? null : STEP[x.status]} />,
              <Link key={x.reportId} className="btn small" to={paths.record(A, x.reportId)}>{t('openRecord')}</Link>])} />)}</Async>
        <Pager list={list} count={list.data?.length ?? 0} />
      </Section>
      <Section title={t('pvEvaluations')}>
        <Async load={evals}>{(rows) => rows.length === 0 ? <p className="muted">{t('pvNoEvals')}</p> : (
          <Table paged caption={t('pvEvaluations')} head={[t('pvMedicine'), t('pvReaction'), t('pvAsOf'), t('pvEvOutcome'), t('pvPatients'), t('pvReportCount'), t('pvExcluded'), t('pvSignalReview'), t('pvSubmissionState')]} numeric={[4, 5, 6]}
            rows={rows.map((e) => [codeText(e.medicineCode, lang), codeText(e.reactionCode, lang), <When key="w11" at={e.asOf} />, <Verdict key="v" s={e.outcome} />, String(e.patientCount), String(e.reportCount), String(e.coincidentalExcluded),
              e.review ? t(`pvrv.${e.review}` as Key) : <Step key="n" of={e.outcome === 'SIGNAL_FOR_REVIEW' ? 'REVIEW' : null} />, e.submission ? `${t('pvRecordedNotSent')} · ${e.submission.authorityRef} · ${when(e.submission.createdAt, lang)}` : '—'])} />)}</Async>
        <Pager list={evals} count={evals.data?.length ?? 0} />
        {(evals.data ?? []).filter((e) => (can('surveillance.pharmacovigilance.signal.review') && e.outcome === 'SIGNAL_FOR_REVIEW' && !e.review) || (can('surveillance.pharmacovigilance.submission') && e.review === 'INVESTIGATE' && !e.submission)).map((e) => (
          <SubSection key={e.evaluationId} title={`${codeText(e.medicineCode, lang)} · ${codeText(e.reactionCode, lang)} · ${dayOf(e.asOf, lang)}`}>
            <SignalActions e={e} onDone={reloadSignals} />
          </SubSection>))}
        <p className="muted">{t('pvSignalNote')}</p>
      </Section>
      {can('surveillance.pharmacovigilance.submit') && <Entry title={t('pvSubmitTitle')}><SubmitForm products={productChoices.data ?? []} onDone={(id) => nav(paths.record(A, id))} /></Entry>}
      {can('surveillance.pharmacovigilance.evaluate') && <Entry title={t('pvEvaluateTitle')}><EvaluateForm thresholds={thresholds.data ?? []} onDone={reloadSignals} /></Entry>}
      {can('surveillance.pharmacovigilance.threshold.propose') && <Entry title={t('pvThresholdTitle')}><ThresholdForm onDone={reloadSignals} /></Entry>}
      {can('surveillance.pharmacovigilance.product') && <Entry title={t('pvProductTitle')}><ProductForm onDone={() => { products.reload(); productChoices.reload(); }} /></Entry>}
      {can('surveillance.pharmacovigilance.threshold.decide') && (thresholds.data ?? []).filter((x) => x.state === 'PROPOSED').map((x) => (
        <Section key={x.thresholdId} title={`${t('pvDecide')}: ${codeText(x.medicineCode, lang)} · ${codeText(x.reactionCode, lang)} · ${x.versionLabel}`}><DecideForm id={x.thresholdId} onDone={reloadSignals} /></Section>))}
      <Side>
        <Section title={t('pvThresholds')}>
          <Async load={thresholds}>{(rows) => rows.length === 0 ? <p className="muted">{t('pvNoThresholds')}</p> : (
            <Table paged caption={t('pvThresholds')} head={[t('pvMedicine'), t('pvReaction'), t('pvWindow'), t('pvMinPatients'), t('pvStatus')]} numeric={[2, 3]}
              rows={rows.map((x) => [<Two key="m" main={codeText(x.medicineCode, lang)} sub={x.versionLabel} />, codeText(x.reactionCode, lang), String(x.windowDays), String(x.minPatients), t(`pvth.${x.state}` as Key)])} />)}</Async>
          <Pager list={thresholds} count={thresholds.data?.length ?? 0} />
        </Section>
        <Section title={t('pvProducts')}>
          <Async load={products}>{(rows) => rows.length === 0 ? <p className="muted">{t('pvNoProducts')}</p> : (
            <Table paged caption={t('pvProducts')} head={[t('pvProductRef'), t('pvMedicine'), t('pvBatch')]} rows={rows.map((p) => [<Clip key="r">{p.productRef}</Clip>, codeText(p.medicineCode, lang), p.batchRef])} />)}</Async>
          <Pager list={products} count={products.data?.length ?? 0} />
        </Section>
      </Side>
      <Foot>{t('pvNote')}</Foot>
    </Page>
  );
}

const STAGES = ['SUBMITTED', 'TRIAGED', 'ASSIGNED', 'ASSESSED', 'OUTCOME_RECORDED'];
const pvCharts = (r: Rep, t: ReturnType<typeof useSession>['t']): Chart[] => [
  { title: t('sv.stages'), bars: STAGES.map((s) => ({ label: t(`pvs.${s}` as Key), value: (r.byStatus ?? []).filter((b) => b.status === s).reduce((a, b) => a + b.reports, 0), tone: s === 'SUBMITTED' ? 'wait' : s === 'OUTCOME_RECORDED' ? 'ok' : undefined })) },
  { title: t('sv.signalStates'), bars: [{ label: t('pvRepSignals'), value: r.signalsForReview, tone: 'act' }, { label: t('pvRepSignalsReviewed'), value: r.signalsReviewed }, { label: t('pvRepInvestigated'), value: r.signalsInvestigated }, { label: t('pvRepDismissed'), value: r.signalsDismissed }, { label: t('pvRepSubmissions'), value: r.submissionsRecorded, tone: 'ok' }] },
];

export function PharmacovigilanceRecordPage({ id }: { id?: string }) {
  const { t, lang, can, subject } = useSession();
  const rid = encodeURIComponent(id ?? '');
  const rec = useLoad(() => api<PvReport>('GET', `${V}/reports/${rid}`), [id]);
  const step = useAction();
  const outcomeKey = useRequestKey();
  const [cur, setCur] = useState<PvReport | null>(null);
  const [tri, setTri] = useState({ urgency: 'ROUTINE', reasonCode: '' });
  const [assessor, setAssessor] = useState('');
  const [asm, setAsm] = useState({ finding: '', reviewRef: '' });
  const [out, setOut] = useState({ outcome: 'RECOVERING', reviewRef: '' });
  const v = cur ?? rec.data;
  const send = async (path: string, body: unknown, after?: () => void) => { const r = await step.run(() => api<PvReport>('POST', `${V}/reports/${rid}/${path}`, body)); if (r) { setCur(r); after?.(); } };
  const adr = v?.reportType === 'ADR';
  const findings = adr ? ['CONSISTENT_WITH_MEDICINE', 'INDETERMINATE', 'COINCIDENTAL', 'UNCLASSIFIABLE'] : ['DEFECT_CONFIRMED', 'DEFECT_NOT_CONFIRMED', 'INCONCLUSIVE'];
  return (
    <Page areaKey={A} kind="record" title={t('recordTitle', { area: t('nav.surveillancePharmacovigilance') })} recordLabel={v ? `${v.reportRef} · ${codeText(v.reactionCode ?? v.defectCode, lang)}` : undefined}>
      <Async load={rec}>{() => null}</Async>
      {v && (<>
        {v.urgentCare && <Notice kind="warning" role="alert">{t('pvUrgent')}</Notice>}
        <Section title={`${v.reportRef} · ${codeText(v.reactionCode ?? v.defectCode, lang)}`}>
          <dl className="facts sb-facts">
            <div><dt>{t('pvType')}</dt><dd>{t(`pvt.${v.reportType}` as Key)}</dd></div>
            <div><dt>{t('pvStatus')}</dt><dd><Stage s={v.status} /></dd></div>
            <div><dt>{t('pvSeriousness')}</dt><dd><Seriousness s={v.seriousness} /></dd></div>
            {v.patientLink && <><div><dt>{t('pvPatient')}</dt><dd>{v.patientLink}</dd></div></>}
            <div><dt>{t('pvExposure')}</dt><dd>{t(`pvx.${v.exposure}` as Key)}</dd></div>
            {v.productRef && <><div><dt>{t('pvProductRef')}</dt><dd>{v.productRef}</dd></div></>}
            <div><dt>{t('pvMedicine')}</dt><dd>{codeText(v.medicineCode, lang)}</dd></div>
            <div><dt>{t('pvBatch')}</dt><dd>{v.batchRef ?? t('pvBatchUnknown')}</dd></div>
            {v.exposureStart && <><div><dt>{t('pvExposureStart')}</dt><dd>{when(v.exposureStart, lang)}</dd></div></>}
            <div><dt>{t('pvOnset')}</dt><dd>{when(v.onsetTime, lang)}</dd></div>
            <div><dt>{t('pvAssociation')}</dt><dd>{t(`pva.${v.association}` as Key)}</dd></div>
            <div><dt>{t('pvFinding')}</dt><dd>{t(`pvf.${v.finding}` as Key)}</dd></div>
            <div><dt>{t('pvUrgencyIs')}</dt><dd>{v.urgency ? t(`pvu.${v.urgency}` as Key) : '—'}</dd></div>
            <div><dt>{t('pvAssessorIs')}</dt><dd>{who(v.assessor)}</dd></div>
            <div><dt>{t('pvReviewIs')}</dt><dd><Clip>{v.reviewRef}</Clip></dd></div>
            {adr && <><div><dt>{t('pvOfficialOutcome')}</dt><dd>{v.officialOutcome ? t(`pvo.${v.officialOutcome}` as Key) : '—'}</dd></div></>}
          </dl>
          <p className="muted">{t('pvAssocNote')}</p>
          {step.status}
        </Section>
        {can('surveillance.pharmacovigilance.triage') && v.status === 'SUBMITTED' && (
          <Section title={t('pvTriage')}>
            <Form busy={step.busy} submitLabel={t('pvTriageDo')} onSubmit={() => send('triage', tri)}>
              <Field label={t('pvUrgencyIs')}>{(fid) => (
                <select id={fid} value={tri.urgency} onChange={(e) => setTri({ ...tri, urgency: e.target.value })}><option value="ROUTINE">{t('pvu.ROUTINE')}</option><option value="URGENT">{t('pvu.URGENT')}</option></select>)}</Field>
              <Field label={t('pvReason')}>{(fid) => <input id={fid} value={tri.reasonCode} onChange={(e) => setTri({ ...tri, reasonCode: e.target.value })} required pattern={CODE} />}</Field>
            </Form>
          </Section>)}
        {can('surveillance.pharmacovigilance.assign') && v.status === 'TRIAGED' && (
          <Section title={t('pvAssign')}>
            <Form busy={step.busy} submitLabel={t('pvAssignDo')} onSubmit={() => send('assignment', { assessor })}>
              <Field label={t('pvAssessorId')}>{(fid) => <input id={fid} value={assessor} onChange={(e) => setAssessor(e.target.value)} required pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
            </Form>
          </Section>)}
        {can('surveillance.pharmacovigilance.assess') && v.status === 'ASSIGNED' && subject === v.assessor && (
          <Section title={t('pvAssess')}>
            <Form busy={step.busy} submitLabel={t('pvAssessDo')} onSubmit={() => send('assessment', { finding: asm.finding || findings[1], reviewRef: asm.reviewRef })}>
              <Field label={t('pvFinding')}>{(fid) => (
                <select id={fid} value={asm.finding || findings[1]} onChange={(e) => setAsm({ ...asm, finding: e.target.value })}>
                  {findings.map((c) => <option key={c} value={c}>{t(`pvf.${c}` as Key)}</option>)}
                </select>)}</Field>
              <Field label={t('pvReviewRef')}>{(fid) => <input id={fid} value={asm.reviewRef} onChange={(e) => setAsm({ ...asm, reviewRef: e.target.value })} required pattern={REF} />}</Field>
            </Form>
          </Section>)}
        {adr && (
          <Section title={t('pvOutcomes')}>
            {(v.outcomes ?? []).length === 0 ? <p className="muted">{t('none')}</p> : (
              <Table caption={t('pvOutcomes')} head={[t('pvOutcome'), t('pvReviewRef'), t('pvBy'), t('pvAt')]}
                rows={(v.outcomes ?? []).map((o) => [t(`pvo.${o.outcome}` as Key), o.reviewRef, who(o.actor), <When key="w12" at={o.at} />])} />)}
            {can('surveillance.pharmacovigilance.outcome') && (v.status === 'ASSESSED' || v.status === 'OUTCOME_RECORDED') && (
              <Form busy={step.busy} submitLabel={t('pvOutcomeDo')} onSubmit={() => send('outcomes', { outcomeId: outcomeKey.forContent(out), ...out }, () => { outcomeKey.done(); setOut({ outcome: 'RECOVERING', reviewRef: '' }); })}>
                <Field label={t('pvOutcome')}>{(fid) => (
                  <select id={fid} value={out.outcome} onChange={(e) => setOut({ ...out, outcome: e.target.value })}>
                    {['RECOVERED', 'RECOVERING', 'NOT_RECOVERED', 'SEQUELAE', 'DIED', 'UNKNOWN'].map((o) => <option key={o} value={o}>{t(`pvo.${o}` as Key)}</option>)}
                  </select>)}</Field>
                <Field label={t('pvReviewRef')}>{(fid) => <input id={fid} value={out.reviewRef} onChange={(e) => setOut({ ...out, reviewRef: e.target.value })} required pattern={REF} />}</Field>
              </Form>)}
          </Section>)}
      </>)}
    </Page>
  );
}

export function PharmacovigilanceReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${V}/report`));
  return (
    <Page areaKey={A} kind="reports" title={t('reportsTitle', { area: t('nav.surveillancePharmacovigilance') })}>
      <Async load={r}>{(x) => (<>
        <Side>{pvCharts(x, t).map((c) => <BarChart key={c.title} chart={c} />)}</Side>
        <Side><Section title={t('pvSummary')}>
          <Table caption={t('pvSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('pvRepTotal'), String(x.reports)], [t('pvRepAdr'), String(x.adr)], [t('pvRepQuality'), String(x.quality)], [t('pvRepSerious'), String(x.serious)],
            [t('pvRepAwaiting'), String(x.awaitingAssessment)], [t('pvRepUrgent'), String(x.urgentAwaitingAssessment)], [t('pvRepAssessed'), String(x.assessed)],
            [t('pvRepLatency'), x.meanHoursToAssessment === null ? t('pvNoLatency') : `${x.meanHoursToAssessment} h`]]} />
        </Section>
        <Section title={t('pvSignalsSummary')}>
          <Table caption={t('pvSignalsSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('pvRepSignals'), String(x.signalsForReview)], [t('pvRepSignalsReviewed'), String(x.signalsReviewed)], [t('pvRepInvestigated'), String(x.signalsInvestigated)],
            [t('pvRepDismissed'), String(x.signalsDismissed)], [t('pvRepSubmissions'), String(x.submissionsRecorded)]]} />
          <p className="muted">{t('pvSignalNote')}</p>
        </Section></Side>
        <Section title={t('pvByStatus')}>
          {(x.byStatus ?? []).length === 0 ? <p className="muted">{t('pvNone')}</p> : (
            <Table caption={t('pvByStatus')} head={[t('pvType'), t('pvStatus'), t('sumCount')]} numeric={[2]} rows={(x.byStatus ?? []).map((b) => [t(`pvt.${b.reportType}` as Key), t(`pvs.${b.status}` as Key), String(b.reports)])} />)}
        </Section></>)}</Async>
      <Entry title={t('sv.export')}><ExportCsv path={`${V}/report/export`} filename="pharmacovigilance-report.csv" /></Entry>
    </Page>
  );
}
