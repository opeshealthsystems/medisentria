import type { CSSProperties } from 'react';
import './pageWidgets.css';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, EmptyState, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when } from '../components/ui';
import { Entry } from '../components/AreaBoard';
import { BarChart, Foot, ReportTop, Side, Step, When } from '../components/SurvBoard';
import { dayOf } from '../names';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { conditionText, loc } from '../format';

interface Threshold { thresholdId: string; conditionCode: string; windowDays: number; minCases: number; minCompletenessPercent: number; versionLabel: string; state: string; proposedBy: string }
interface Evaluation { evaluationId: string; thresholdId: string; conditionCode: string; asOf: string; windowStart: string; caseCount: number; completenessPercent: number | null; outcome: string; review: string | null; reviewReason: string | null; note: string; createdAt: string }
interface Rep { evaluations: number; signals: number; inconclusive: number; reviewed: number; investigated: number; dismissed: number; meanHoursToReview: number; falseSignalPercent: number }

const A = '/surveillance/alerts';
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
const oTone = (s: string) => (s === 'THRESHOLD_EXCEEDED' ? 'danger' : s === 'INCONCLUSIVE_LOW_COMPLETENESS' ? 'warning' : 'success') as 'danger' | 'warning' | 'success';
function Outcome({ s }: { s: string }) { const { t } = useSession(); return <StatusBadge text={t(`alo.${s}` as Key)} tone={oTone(s)} />; }
const pct = (v: number | null) => (v === null ? '—' : `${v} %`);

export function AlertsWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const key = useRequestKey();
  const ths = usePagedList<Threshold>(`${A}/thresholds`);
  const evs = usePagedList<Evaluation>(`${A}/evaluations`, 15);
  const propose = useAction(); const decide = useAction(); const evalA = useAction();
  const [tf, setTf] = useState({ conditionCode: '', windowDays: '14', minCases: '3', minCompletenessPercent: '80', versionLabel: '' });
  const [approval, setApproval] = useState('');
  const [ef, setEf] = useState({ thresholdId: '', asOf: new Date().toISOString().slice(0, 10) });
  const doPropose = async () => { const thresholdId = key.forContent(tf); const v = await propose.run(() => api<Threshold>('POST', `${A}/thresholds`, { thresholdId, ...tf, windowDays: Number(tf.windowDays), minCases: Number(tf.minCases), minCompletenessPercent: Number(tf.minCompletenessPercent) })); if (v) { key.done(); ths.reload(); } };
  const doDecide = async (id: string, decision: string) => { const v = await decide.run(() => api<Threshold>('POST', `${A}/thresholds/${id}/decision`, { decision, approvalRef: approval })); if (v) ths.reload(); };
  const doEval = async () => { const evaluationId = key.forContent(ef); const v = await evalA.run(() => api<Evaluation>('POST', `${A}/evaluations`, { evaluationId, ...ef })); if (v) { key.done(); nav(paths.record('surveillanceAlerts', v.evaluationId)); } };
  const step = (x: Evaluation) => (x.review || x.outcome === 'BELOW_THRESHOLD' ? null : 'REVIEW');
  const proposed = (ths.data ?? []).some((x) => x.state === 'PROPOSED');
  return (
    <Page areaKey="surveillanceAlerts" kind="workspace" title={t('nav.surveillanceAlerts')} description={t('desc.surveillanceAlerts')}>
      <ReportTop<Rep> areaKey="surveillanceAlerts" charts={(r) => alertCharts(r, t)} />
      <Section title={t('alEvaluations')}>
        <Async load={evs}>{(rows) => rows.length === 0 ? <EmptyState title={t('sv.emptyAlerts')}>{t('sv.emptyAlertsText')}</EmptyState> : (
          <Table paged caption={t('alEvaluations')} head={[t('alCondition'), t('alAsOf'), t('alCases'), t('alCompleteness'), t('status'), t('sv.next'), t('actions')]} numeric={[2, 3]}
            rows={rows.map((x) => [conditionText(x.conditionCode, lang), <When key="w4" at={x.asOf} />, x.caseCount.toLocaleString(loc(lang)), pct(x.completenessPercent), <Outcome key="o" s={x.outcome} />, x.review ? t(`alr.${x.review}` as Key) : <Step key="n" of={step(x)} />, <Link key={x.evaluationId} className="btn small" to={paths.record('surveillanceAlerts', x.evaluationId)}>{t('openRecord')}</Link>])} />
        )}</Async>
        <Pager list={evs} count={evs.data?.length ?? 0} />
      </Section>
      {can('surveillance.alerts.evaluate') && (
        <Entry title={t('sv.checkNow')}>
          <Form busy={evalA.busy} submitLabel={t('alEvaluateDo')} onSubmit={doEval}>
            <Field label={t('alApproved')}>{(id) => <select id={id} value={ef.thresholdId} onChange={(e) => setEf({ ...ef, thresholdId: e.target.value })} required><option value="">—</option>{(ths.data ?? []).filter((x) => x.state === 'APPROVED').map((x) => <option key={x.thresholdId} value={x.thresholdId}>{conditionText(x.conditionCode, lang)} {x.versionLabel}</option>)}</select>}</Field>
            <Field label={t('alAsOf')}>{(id) => <input id={id} type="date" value={ef.asOf} onChange={(e) => setEf({ ...ef, asOf: e.target.value })} required />}</Field>
          </Form>{evalA.status}
        </Entry>)}
      {can('surveillance.alerts.propose') && (
        <Entry title={t('alPropose')}>
          <Form busy={propose.busy} submitLabel={t('alProposeDo')} onSubmit={doPropose}>
            <Field label={t('alCondition')}>{(id) => <input id={id} value={tf.conditionCode} onChange={(e) => setTf({ ...tf, conditionCode: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
            <Field label={t('alWindow')}>{(id) => <input id={id} type="number" min={1} max={90} value={tf.windowDays} onChange={(e) => setTf({ ...tf, windowDays: e.target.value })} required />}</Field>
            <Field label={t('alMinCases')}>{(id) => <input id={id} type="number" min={1} value={tf.minCases} onChange={(e) => setTf({ ...tf, minCases: e.target.value })} required />}</Field>
            <Field label={t('alMinComp')}>{(id) => <input id={id} type="number" min={1} max={100} value={tf.minCompletenessPercent} onChange={(e) => setTf({ ...tf, minCompletenessPercent: e.target.value })} required />}</Field>
            <Field label={t('alVersion')}>{(id) => <input id={id} value={tf.versionLabel} onChange={(e) => setTf({ ...tf, versionLabel: e.target.value })} required pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
          </Form>{propose.status}
        </Entry>)}
      <Section title={t('alThresholds')}>
        {can('surveillance.alerts.decide') && proposed && <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>}
        <Async load={ths}>{(rows) => rows.length === 0 ? <p className="muted">{t('alNone')}</p> : (
          <Table paged caption={t('alThresholds')} head={[t('alCondition'), t('alVersion'), t('alWindow'), t('alMinCases'), t('alMinComp'), t('status'), ...(can('surveillance.alerts.decide') ? [t('actions')] : [])]} numeric={[2, 3, 4]}
            rows={rows.map((x) => [conditionText(x.conditionCode, lang), x.versionLabel, String(x.windowDays), String(x.minCases), `${x.minCompletenessPercent} %`, <StatusBadge key="s" text={t(`alts.${x.state}` as Key)} tone={x.state === 'APPROVED' ? 'success' : x.state === 'REJECTED' ? 'danger' : 'info'} />,
              x.state === 'PROPOSED' && can('surveillance.alerts.decide') ? <span key="a" className="row-actions"><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(x.thresholdId, 'APPROVE')}>{t('approve')}</button><button className="btn small" disabled={!approval || decide.busy} onClick={() => doDecide(x.thresholdId, 'REJECT')}>{t('reject')}</button></span> : ''].slice(0, can('surveillance.alerts.decide') ? undefined : -1))} />)}</Async>
        <Pager list={ths} count={ths.data?.length ?? 0} />{decide.status}
      </Section>
      <Foot>{t('alNote')}</Foot>
    </Page>
  );
}

const alertCharts = (r: Rep, t: ReturnType<typeof useSession>['t']) => [
  { title: t('sv.alertStates'), bars: [{ label: t('alSignals'), value: r.signals, tone: 'act' as const }, { label: t('alInconclusive'), value: r.inconclusive, tone: 'wait' as const }, { label: t('alInvestigated'), value: r.investigated }, { label: t('alDismissed'), value: r.dismissed }] },
  { title: t('sv.reviews'), bars: [{ label: t('alReviewed'), value: r.reviewed, tone: 'ok' as const }, { label: t('sv.toReview'), value: Math.max(0, r.signals + r.inconclusive - r.reviewed), tone: 'wait' as const }] },
];

export function AlertsRecordPage({ id }: { id?: string }) {
  const { t, lang, can } = useSession();
  const ev = useLoad(() => api<Evaluation>('GET', `${A}/evaluations/${encodeURIComponent(id ?? '')}`), [id]);
  const step = useAction();
  const [cur, setCur] = useState<Evaluation | null>(null);
  const [reason, setReason] = useState('');
  const v = cur ?? ev.data;
  const go = async (decision: string) => { const r = await step.run(() => api<Evaluation>('POST', `${A}/evaluations/${encodeURIComponent(id ?? '')}/review`, { decision, reasonCode: decision === 'DISMISS' ? reason : null })); if (r) setCur(r); };
  return (
    <Page areaKey="surveillanceAlerts" kind="record" title={t('recordTitle', { area: t('nav.surveillanceAlerts') })} recordLabel={v ? `${conditionText(v.conditionCode, lang)} ${dayOf(v.asOf, lang)}` : undefined}>
      <Async load={ev}>{() => null}</Async>
      {v && (
        <Section title={`${conditionText(v.conditionCode, lang)} · ${dayOf(v.asOf, lang)}`}>
          <p role="status" className={`notice ${v.outcome === 'THRESHOLD_EXCEEDED' ? 'warning' : 'info'}`}>{t(`aln.${v.note}` as Key)}</p>
          <dl className="facts sb-facts">
            <div><dt>{t('status')}</dt><dd><Outcome s={v.outcome} /></dd></div><div><dt>{t('alCases')}</dt><dd>{v.caseCount}</dd></div><div><dt>{t('alCompleteness')}</dt><dd>{pct(v.completenessPercent)}</dd></div>
            <div><dt>{t('alWindowFrom')}</dt><dd>{dayOf(v.windowStart, lang)}</dd></div><div><dt>{t('alEvaluatedAt')}</dt><dd>{when(v.createdAt, lang)}</dd></div>
            <div><dt>{t('alReview')}</dt><dd>{v.review ? t(`alr.${v.review}` as Key) : '—'}{v.reviewReason ? ` (${v.reviewReason})` : ''}</dd></div>
          </dl>
          {!v.review && v.outcome !== 'BELOW_THRESHOLD' && can('surveillance.alerts.evaluate') && (
            <div className="row-actions" aria-live="polite">
              <button className="btn small" disabled={step.busy} onClick={() => go('INVESTIGATE')}>{t('alInvestigate')}</button>
              <Field label={t('alDismissReason')}>{(fid) => <input id={fid} value={reason} onChange={(e) => setReason(e.target.value)} pattern="[A-Za-z0-9][A-Za-z0-9_.\-]{0,59}" />}</Field>
              <button className="btn small" disabled={!reason || step.busy} onClick={() => go('DISMISS')}>{t('alDismiss')}</button>
            </div>)}
          {step.status}
        </Section>)}
    </Page>
  );
}

export function AlertsReports() {
  const { t } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${A}/report`));
  return (
    <Page areaKey="surveillanceAlerts" kind="reports" title={t('reportsTitle', { area: t('nav.surveillanceAlerts') })}>
      <Async load={r}>{(x) => (<>
        <Side>{alertCharts(x, t).map((c) => <BarChart key={c.title} chart={c} />)}
        <Section title={t('alSummary')}>
          <Table caption={t('alSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[[t('alEvalCount'), String(x.evaluations)], [t('alSignals'), String(x.signals)], [t('alInconclusive'), String(x.inconclusive)], [t('alReviewed'), String(x.reviewed)], [t('alInvestigated'), String(x.investigated)], [t('alDismissed'), String(x.dismissed)], [t('alLatency'), `${x.meanHoursToReview} h`], [t('alFalse'), `${x.falseSignalPercent} %`]]} />
        </Section></Side></>)}</Async>
      <EpiCurveSection />
      <Entry title={t('sv.export')}><ReportExport path={`${A}/report/export`} filename="alerts-report.csv" /></Entry>
    </Page>
  );
}

interface Curve { conditionCode: string; from: string; to: string; days: { onsetDate: string; cases: number }[]; casesWithoutOnset: number }
function EpiCurveSection() {
  const { t } = useSession();
  const today = new Date().toISOString().slice(0, 10);
  const [f, setF] = useState({ conditionCode: '', from: new Date(Date.now() - 27 * 86400000).toISOString().slice(0, 10), to: today });
  const [curve, setCurve] = useState<Curve | null>(null);
  const load = useAction();
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });
  const submit = async () => {
    const q = new URLSearchParams(f).toString();
    setCurve(null);
    const v = await load.run(() => api<Curve>('GET', `${A}/epi-curve?${q}`));
    if (v) setCurve(v);
  };
  const max = curve ? Math.max(1, ...(curve.days ?? []).map((d) => d.cases)) : 1;
  return (
    <Section title={t('alCurve')}>
      <p className="muted">{t('alCurveHelp')}</p>
      <Form busy={load.busy} submitLabel={t('alCurveShow')} onSubmit={submit}>
        <Field label={t('alCondition')}>{(id) => <input id={id} value={f.conditionCode} onChange={set('conditionCode')} required pattern="[A-Za-z0-9_.\-]{1,80}" />}</Field>
        <Field label={t('alFrom')}>{(id) => <input id={id} type="date" value={f.from} onChange={set('from')} required />}</Field>
        <Field label={t('alTo')}>{(id) => <input id={id} type="date" max={today} value={f.to} onChange={set('to')} required />}</Field>
      </Form>
      {load.status}
      {curve && <>
        <p>{t('alCurveNoOnset')}: <strong>{curve.casesWithoutOnset}</strong></p>
        <Table caption={t('alCurve')} head={[t('alCurveDay'), t('alCurveCases'), '']}
          rows={(curve.days ?? []).map((d) => [d.onsetDate, String(d.cases), <span key="b" aria-hidden="true" className="inline-bar" style={{ '--w': `${(100 * d.cases) / max}%`, '--min': d.cases ? '4px' : '0' } as CSSProperties} />])} />
      </>}
    </Section>
  );
}
