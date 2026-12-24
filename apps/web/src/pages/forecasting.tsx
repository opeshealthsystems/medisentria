import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ReportExport } from '../components/ReportExport';
import { AreaStrip, BarList, Charts, Entry, Facts, useAreaReport } from '../components/AreaBoard';
import { dayText, loc } from '../format';

interface Mon { monitoringId: string; runId: string; actuals: number[]; mae: number; intervalCoverage: number; toleranceMae: number; exceedsTolerance: boolean; recordedBy: string; recordedAt: string }
interface Model { modelId: string; modelKey: string; modelVersion: string; indicatorKey: string; seasonLength: number; maxHorizon: number; purpose: string; inputs: string; assumptions: string; knownLimits: string;
  holdoutStart: string; holdoutEnd: string; validationMae: number; validationCoverage: number; validationNote: string; toleranceMae: number; state: string; flagged: boolean; contentHash: string; proposedBy: string; proposedAt: string;
  decidedBy: string | null; suspensionReason: string | null; runCount: number; monitoring: Mon[] }
interface Ser { seriesId: string; indicatorKey: string; source: string; unit: string; seasonLength: number; firstPeriod: string; description: string; values: (number | null)[]; pointCount: number; missingCount: number;
  completenessPercent: number; sourceWatermark: string | null; contentHash: string; createdBy: string; createdAt: string }
interface Run { runId: string; modelId: string; modelKey: string; modelVersion: string; modelState: string; seriesId: string; indicatorKey: string; unit: string; horizon: number; levelPercent: number; visible: boolean;
  withheldReason: string | null; periods: string[]; point: number[] | null; lower: number[] | null; upper: number[] | null; inputPoints: number; completenessPercent: number; sourceWatermark: string | null; seriesHash: string;
  disclaimerCode: string; disclaimer: string; createdBy: string; createdAt: string; monitoring: Mon | null }
interface Rec { kind: 'MODEL' | 'RUN'; model: Model | null; run: Run | null }
interface Acc { modelId: string; modelKey: string; modelVersion: string; state: string; flagged: boolean; toleranceMae: number; runs: number; monitoredRuns: number; meanAbsoluteError: number | null; meanIntervalCoverage: number | null; knownLimits: string }
interface Rep { models: number; modelsByState: Record<string, number>; flaggedModels: number; runs: number; visibleRuns: number; monitoredRuns: number; unmonitoredRuns: number; accuracy: Acc[]; sourceWatermarks: Record<string, string | null> }

const P = '/analytics/forecasting';
const KEYS = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
type Key = Parameters<ReturnType<typeof useSession>['t']>[0];
type T = ReturnType<typeof useSession>['t'];
const tone = (s: string) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'SUSPENDED' ? 'warning' : 'neutral') as 'success' | 'danger' | 'warning' | 'neutral';
const day = dayText;
const indicator = (t: T, k: string) => t(`fcind.${k}` as Key);

function Disclaimer() { const { t } = useSession(); return <Notice kind="warning" role="note">{t('fcDisclaimer')}</Notice>; }
function ModelState({ m }: { m: { state: string; flagged: boolean } }) {
  const { t } = useSession();
  return <span><StatusBadge text={t(`fcstate.${m.state}` as Key)} tone={tone(m.state)} /> {m.flagged && <StatusBadge text={t('fcFlagged')} tone="danger" />}</span>;
}
/** Numbers typed by a person: separated by commas or new lines; ? is a missing period. Returns null when something is not a number. */
function parseValues(text: string, allowMissing: boolean): (number | null)[] | null {
  const out: (number | null)[] = [];
  for (const raw of text.split(/[\n,;]+/)) {
    const tok = raw.trim();
    if (tok === '') continue;
    if (tok === '?') { if (!allowMissing) return null; out.push(null); continue; }
    const n = Number(tok);
    if (!Number.isFinite(n)) return null;
    out.push(n);
  }
  return out;
}

/** Each period of one forecast: the expected number, and the range it should fall in drawn on one scale. */
function ForecastBars({ run }: { run: Run }) {
  const { t, lang } = useSession();
  const point = run.point ?? [], lower = run.lower ?? [], upper = run.upper ?? [];
  const top = Math.max(1, ...upper);
  return (
    <figure className="fc-chart">
      <figcaption className="muted">{t('vizForecastHelp', { level: String(run.levelPercent) })}</figcaption>
      <ul>{(run.periods ?? []).map((d, i) => (
        <li key={d}><span>{day(d, lang)}</span>
          <span className="fc-track" aria-hidden="true"><i style={{ left: `${(100 * lower[i]) / top}%`, width: `${(100 * (upper[i] - lower[i])) / top}%` }} /><b style={{ left: `${(100 * point[i]) / top}%` }} /></span>
          <span><strong>{point[i]?.toLocaleString(loc(lang))}</strong> <span className="muted">({lower[i]?.toLocaleString(loc(lang))} – {upper[i]?.toLocaleString(loc(lang))})</span></span></li>
      ))}</ul>
    </figure>
  );
}
/** How far each model was off on average, as a share of the error allowed for it. A model never compared is a word. */
function Accuracy({ rows }: { rows: Acc[] }) {
  const { t, lang } = useSession();
  if (!rows.some((a) => a.meanAbsoluteError !== null)) return null;
  return (
    <Charts><BarList title={t('fcAccuracy')} note={t('vizAccuracyHelp')} max={100} bars={rows.slice(0, 8).map((a) => ({ key: a.modelId, label: `${t(`fcmodel.${a.modelKey}` as Key)} ${a.modelVersion}`, to: paths.record('analyticsForecasting', a.modelId),
      value: a.meanAbsoluteError === null ? null : (100 * a.meanAbsoluteError) / a.toleranceMae, word: t('fcNotCompared'), text: a.meanAbsoluteError === null ? undefined : `${a.meanAbsoluteError.toLocaleString(loc(lang), { maximumFractionDigits: 1 })} / ${a.toleranceMae.toLocaleString(loc(lang))}`, tone: a.meanAbsoluteError !== null && a.meanAbsoluteError > a.toleranceMae ? 'act' : 'good' }))} /></Charts>
  );
}

export function ForecastingWorkspace() {
  const { t, lang, can } = useSession();
  const nav = useNavigate();
  const models = usePagedList<Model>(`${P}/models`, 25);
  const series = usePagedList<Ser>(`${P}/series`, 25);
  const runs = usePagedList<Run>(`${P}/runs`, 25);
  const report = useAreaReport<Rep>('analyticsForecasting');
  const newest = (runs.data ?? []).find((x) => x.visible && x.point);
  const mKey = useRequestKey(); const sKey = useRequestKey(); const rKey = useRequestKey();
  const mAct = useAction(); const sAct = useAction(); const rAct = useAction();
  const [badValues, setBadValues] = useState(false);
  const [m, setM] = useState({ modelKey: 'seasonal-naive', indicatorKey: KEYS[4], seasonLength: '52', maxHorizon: '4', purpose: '', inputs: '', assumptions: '', knownLimits: '', holdoutStart: '', holdoutEnd: '', validationMae: '', validationCoverage: '', validationNote: '', toleranceMae: '' });
  const [s, setS] = useState({ indicatorKey: KEYS[4], unit: 'WEEK', seasonLength: '52', firstPeriod: '', description: '', values: '' });
  const [r, setR] = useState({ modelId: '', seriesId: '', horizon: '4' });
  // The run form chooses from every model and series, not only the first page of each table.
  const modelChoices = useLoad(() => (can('analytics.forecasting.propose') ? apiAll<Model>(`${P}/models`) : Promise.resolve([] as Model[])));
  const seriesChoices = useLoad(() => (can('analytics.forecasting.propose') ? apiAll<Ser>(`${P}/series`) : Promise.resolve([] as Ser[])));
  const approved = (modelChoices.data ?? []).filter((x) => x.state === 'APPROVED');
  const chosen = approved.find((x) => x.modelId === r.modelId);
  const usable = (seriesChoices.data ?? []).filter((x) => !chosen || (x.indicatorKey === chosen.indicatorKey && x.seasonLength === chosen.seasonLength));

  const proposeModel = async () => {
    const body = { ...m, seasonLength: Number(m.seasonLength), maxHorizon: Number(m.maxHorizon), validationMae: Number(m.validationMae), validationCoverage: Number(m.validationCoverage), toleranceMae: Number(m.toleranceMae) };
    const modelId = mKey.forContent(body);
    const v = await mAct.run(() => api<Model>('POST', `${P}/models`, { modelId, ...body }));
    if (v) { mKey.done(); nav(paths.record('analyticsForecasting', v.modelId)); }
  };
  const registerSeries = async () => {
    const values = parseValues(s.values, true);
    setBadValues(values === null);
    if (values === null) return;
    const body = { indicatorKey: s.indicatorKey, unit: s.unit, seasonLength: Number(s.seasonLength), firstPeriod: s.firstPeriod, description: s.description, values };
    const seriesId = sKey.forContent(body);
    const v = await sAct.run(() => api<Ser>('POST', `${P}/series`, { seriesId, ...body }));
    if (v) { sKey.done(); series.reload(); seriesChoices.reload(); setS({ ...s, values: '', description: '' }); }
  };
  const runModel = async () => {
    const body = { modelId: r.modelId, seriesId: r.seriesId, horizon: Number(r.horizon) };
    const runId = rKey.forContent(body);
    const v = await rAct.run(() => api<Run>('POST', `${P}/runs`, { runId, ...body }));
    if (v) { rKey.done(); nav(paths.record('analyticsForecasting', v.runId)); }
  };
  const num = (id: string, key: keyof typeof m, extra: object = {}) => <input id={id} type="number" step="any" value={m[key]} onChange={(e) => setM({ ...m, [key]: e.target.value })} required {...extra} />;
  const txt = (id: string, key: keyof typeof m, max: number) => <textarea id={id} value={m[key]} maxLength={max} onChange={(e) => setM({ ...m, [key]: e.target.value })} required />;
  return (
    <Page areaKey="analyticsForecasting" kind="workspace" title={t('nav.analyticsForecasting')} description={t('desc.analyticsForecasting')}>
      <AreaStrip areaKey="analyticsForecasting" report={report} />
      {newest?.point && newest.lower && newest.upper && <Section title={`${t('vizNewestForecast')}: ${indicator(t, newest.indicatorKey)}`}><ForecastBars run={newest} /><p className="row-actions"><Link className="btn small" to={paths.record('analyticsForecasting', newest.runId)}>{t('openRecord')}</Link></p></Section>}
      {report.data && !report.error && <Accuracy rows={report.data.accuracy ?? []} />}
      <Section title={t('fcRuns')}>
        <Async load={runs}>{(rows) => rows.length === 0 ? <p className="muted">{t('fcRunNone')}</p> : (
          <Table paged caption={t('fcRuns')} head={[t('fcIndicator'), t('fcRunModel'), t('vizMadeOn'), t('fcHorizon'), t('vizCompared'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="i">{indicator(t, x.indicatorKey)}</strong>, `${t(`fcmodel.${x.modelKey}` as Key)} ${x.modelVersion}`, when(x.createdAt, lang), String(x.horizon), x.monitoring ? <StatusBadge key="m" text={t(x.monitoring.exceedsTolerance ? 'fcAbove' : 'fcWithin')} tone={x.monitoring.exceedsTolerance ? 'danger' : 'success'} /> : t('fcNotCompared'), x.visible ? <StatusBadge key="v" text={t('fcstate.APPROVED')} tone="success" /> : <StatusBadge key="v" text={t(`fcstate.${x.modelState}` as Key)} tone={tone(x.modelState)} />,
              <Link key={x.runId} className="btn small" to={paths.record('analyticsForecasting', x.runId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={runs} count={runs.data?.length ?? 0} />
      </Section>
      <Section title={t('fcModels')}>
        <Async load={models}>{(rows) => rows.length === 0 ? <p className="muted">{t('fcModelNone')}</p> : (
          <Table paged caption={t('fcModels')} head={[t('fcModelKey'), t('fcVersion'), t('fcIndicator'), t('status'), t('actions')]}
            rows={rows.map((x) => [<strong key="n">{t(`fcmodel.${x.modelKey}` as Key)}</strong>, x.modelVersion, indicator(t, x.indicatorKey), <ModelState key="s" m={x} />,
              <Link key={x.modelId} className="btn small" to={paths.record('analyticsForecasting', x.modelId)}>{t('openRecord')}</Link>])} />
        )}</Async><Pager list={models} count={models.data?.length ?? 0} />
      </Section>
      <Section title={t('fcSeries')}>
        <p className="muted">{t('fcSeriesHelp')}</p>
        <Async load={series}>{(rows) => rows.length === 0 ? <p className="muted">{t('fcSeriesNone')}</p> : (
          <Table paged caption={t('fcSeries')} head={[t('fcIndicator'), t('fcUnit'), t('fcFirstPeriod'), t('fcPoints'), t('fcMissing'), t('fcComplete')]}
            rows={rows.map((x) => [indicator(t, x.indicatorKey), t(`fcunit.${x.unit}` as Key), day(x.firstPeriod, lang), String(x.pointCount), String(x.missingCount), String(x.completenessPercent)])} />
        )}</Async><Pager list={series} count={series.data?.length ?? 0} />
      </Section>
      {can('analytics.forecasting.propose') && (
        <Entry title={t('fcRun')}>
          <p className="muted">{t('fcRunHelp')}</p>
          <Form busy={rAct.busy} submitLabel={t('fcRunDo')} onSubmit={runModel}>
            <Field label={t('fcRunModel')}>{(id) => <select id={id} value={r.modelId} onChange={(e) => setR({ ...r, modelId: e.target.value, seriesId: '' })} required><option value="" />{approved.map((x) => <option key={x.modelId} value={x.modelId}>{`${t(`fcmodel.${x.modelKey}` as Key)} ${x.modelVersion} · ${indicator(t, x.indicatorKey)}`}</option>)}</select>}</Field>
            <Field label={t('fcRunSeries')}>{(id) => <select id={id} value={r.seriesId} onChange={(e) => setR({ ...r, seriesId: e.target.value })} required><option value="" />{usable.map((x) => <option key={x.seriesId} value={x.seriesId}>{`${x.description} (${x.pointCount})`}</option>)}</select>}</Field>
            <Field label={t('fcHorizon')}>{(id) => <input id={id} type="number" min={1} max={chosen?.maxHorizon ?? 120} value={r.horizon} onChange={(e) => setR({ ...r, horizon: e.target.value })} required />}</Field>
          </Form>{rAct.status}
        </Entry>)}
      {can('analytics.forecasting.propose') && (
        <Entry title={t('vizNewSeries')}>
          <Form busy={sAct.busy} submitLabel={t('fcSeriesDo')} onSubmit={registerSeries}>
            <Field label={t('fcIndicator')}>{(id) => <select id={id} value={s.indicatorKey} onChange={(e) => setS({ ...s, indicatorKey: e.target.value })}>{KEYS.map((k) => <option key={k} value={k}>{indicator(t, k)}</option>)}</select>}</Field>
            <Field label={t('fcUnit')}>{(id) => <select id={id} value={s.unit} onChange={(e) => setS({ ...s, unit: e.target.value })}>{['WEEK', 'MONTH'].map((u) => <option key={u} value={u}>{t(`fcunit.${u}` as Key)}</option>)}</select>}</Field>
            <Field label={t('fcSeason')}>{(id) => <input id={id} type="number" min={1} max={60} value={s.seasonLength} onChange={(e) => setS({ ...s, seasonLength: e.target.value })} required />}</Field>
            <Field label={t('fcFirstPeriod')}>{(id) => <input id={id} type="date" value={s.firstPeriod} onChange={(e) => setS({ ...s, firstPeriod: e.target.value })} required />}</Field>
            <Field label={t('fcDescription')}>{(id) => <input id={id} value={s.description} maxLength={300} onChange={(e) => setS({ ...s, description: e.target.value })} required />}</Field>
            <Field label={t('fcValues')} hint={t('fcValuesHint')}>{(id) => <textarea id={id} rows={5} value={s.values} onChange={(e) => setS({ ...s, values: e.target.value })} required />}</Field>
          </Form>
        {badValues && <Notice kind="error" role="alert">{t('fcValuesHint')}</Notice>}{sAct.status}
        </Entry>)}
      {can('analytics.forecasting.propose') && (
        <Entry title={t('fcPropose')}>
          <p className="muted">{t('fcProposeHelp')}</p>
          <Form busy={mAct.busy} submitLabel={t('fcProposeDo')} onSubmit={proposeModel}>
            <Field label={t('fcModelKey')}>{(id) => <select id={id} value={m.modelKey} onChange={(e) => setM({ ...m, modelKey: e.target.value })}><option value="seasonal-naive">{t('fcmodel.seasonal-naive')}</option><option value="seasonal-mean">{t('fcmodel.seasonal-mean')}</option></select>}</Field>
            <Field label={t('fcIndicator')}>{(id) => <select id={id} value={m.indicatorKey} onChange={(e) => setM({ ...m, indicatorKey: e.target.value })}>{KEYS.map((k) => <option key={k} value={k}>{indicator(t, k)}</option>)}</select>}</Field>
            <Field label={t('fcSeason')}>{(id) => num(id, 'seasonLength', { min: 1, max: 60 })}</Field>
            <Field label={t('fcMaxHorizon')}>{(id) => num(id, 'maxHorizon', { min: 1, max: 120 })}</Field>
            <Field label={t('fcPurpose')}>{(id) => txt(id, 'purpose', 500)}</Field>
            <Field label={t('fcInputs')}>{(id) => txt(id, 'inputs', 500)}</Field>
            <Field label={t('fcAssumptions')}>{(id) => txt(id, 'assumptions', 1000)}</Field>
            <Field label={t('fcLimits')}>{(id) => txt(id, 'knownLimits', 1000)}</Field>
            <Field label={t('fcHoldoutStart')}>{(id) => <input id={id} type="date" value={m.holdoutStart} onChange={(e) => setM({ ...m, holdoutStart: e.target.value })} required />}</Field>
            <Field label={t('fcHoldoutEnd')}>{(id) => <input id={id} type="date" value={m.holdoutEnd} onChange={(e) => setM({ ...m, holdoutEnd: e.target.value })} required />}</Field>
            <Field label={t('fcValMae')}>{(id) => num(id, 'validationMae', { min: 0 })}</Field>
            <Field label={t('fcValCoverage')}>{(id) => num(id, 'validationCoverage', { min: 0, max: 100 })}</Field>
            <Field label={t('fcValNote')}>{(id) => txt(id, 'validationNote', 500)}</Field>
            <Field label={t('fcTolerance')} hint={t('fcToleranceHint')}>{(id) => num(id, 'toleranceMae', { min: 0.0001 })}</Field>
          </Form>{mAct.status}
        </Entry>)}
      <Disclaimer />
    </Page>
  );
}

function MonitorTable({ x }: { x: Mon }) {
  const { t, lang } = useSession();
  return (
    <Table caption={t('fcMonitoring')} head={[t('fcMae'), t('fcTolerant'), t('fcCoverage'), t('status'), t('fcRecordedBy')]}
      rows={[[String(x.mae), String(x.toleranceMae), String(x.intervalCoverage), <StatusBadge key="s" text={t(x.exceedsTolerance ? 'fcAbove' : 'fcWithin')} tone={x.exceedsTolerance ? 'danger' : 'success'} />, `${x.recordedBy} · ${when(x.recordedAt, lang)}`]]} />
  );
}

function ModelRecord({ model, reload }: { model: Model; reload: () => void }) {
  const { t, lang, can } = useSession();
  const step = useAction();
  const [ref, setRef] = useState('');
  const [why, setWhy] = useState('');
  const run = async (decision: string) => { const v = await step.run(() => api<Model>('POST', `${P}/models/${encodeURIComponent(model.modelId)}/decision`, { decision, approvalRef: ref, reason: decision === 'SUSPEND' ? why : null })); if (v) reload(); };
  return (<>
    <Section title={`${t(`fcmodel.${model.modelKey}` as Key)} · ${model.modelVersion}`}>
      <Facts items={[{ label: t('status'), value: <ModelState m={model} /> }, { label: t('fcIndicator'), value: indicator(t, model.indicatorKey) }, { label: t('fcSeason'), value: model.seasonLength }, { label: t('fcMaxHorizon'), value: model.maxHorizon },
        { label: t('fcValMae'), value: model.validationMae.toLocaleString(loc(lang)) }, { label: t('fcTolerance'), value: model.toleranceMae.toLocaleString(loc(lang)) }, { label: t('fcValCoverage'), value: `${model.validationCoverage.toLocaleString(loc(lang))} %` }, { label: t('fcHoldoutStart'), value: day(model.holdoutStart, lang) }, { label: t('fcHoldoutEnd'), value: day(model.holdoutEnd, lang) },
        { label: t('fcRecordedBy'), value: `${model.proposedBy} · ${when(model.proposedAt, lang)}` }, model.decidedBy && { label: t('fcDecidedBy'), value: model.decidedBy }, model.suspensionReason && { label: t('fcSuspendedWhy'), value: model.suspensionReason },
        { label: t('fcLimits'), value: model.knownLimits, wide: true }, { label: t('fcPurpose'), value: model.purpose, wide: true }, { label: t('fcInputs'), value: model.inputs, wide: true }, { label: t('fcAssumptions'), value: model.assumptions, wide: true }, { label: t('fcValNote'), value: model.validationNote, wide: true }]} />
      {(model.state === 'PROPOSED' || model.state === 'APPROVED') && can('analytics.forecasting.decide') && (<div className="next-step">
        <Field label={t('fcReference')}>{(fid) => <input id={fid} value={ref} onChange={(e) => setRef(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>
        {model.state === 'APPROVED' && <Field label={t('fcSuspendReason')}>{(fid) => <input id={fid} value={why} maxLength={300} onChange={(e) => setWhy(e.target.value)} />}</Field>}
        <div className="row-actions" aria-live="polite">
          {model.state === 'PROPOSED' && <><button className="btn small" disabled={!ref || step.busy} onClick={() => run('APPROVE')}>{t('fcApprove')}</button>
            <button className="btn small" disabled={!ref || step.busy} onClick={() => run('REJECT')}>{t('reject')}</button></>}
          {model.state === 'APPROVED' && <ConfirmButton label={t('fcSuspend')} disabled={!ref || !why.trim() || step.busy} onConfirm={() => run('SUSPEND')} />}
        </div></div>)}
      {step.status}
      <p className="muted">{t('fcModelNote')}</p>
      <details><summary>{t('vizTechnical')}</summary><p>{t('fcFingerprint')}: <code>{model.contentHash}</code></p></details>
    </Section>
    <Section title={t('fcMonitoring')}>
      {(model.monitoring ?? []).length === 0 ? <p className="muted">{t('fcMonitoringNone')}</p> : (model.monitoring ?? []).map((x) => <MonitorTable key={x.monitoringId} x={x} />)}
    </Section>
  </>);
}

function RunRecord({ run, reload }: { run: Run; reload: () => void }) {
  const { t, lang, can } = useSession();
  const key = useRequestKey();
  const act = useAction();
  const [text, setText] = useState('');
  const [bad, setBad] = useState(false);
  const submit = async () => {
    const actuals = parseValues(text, false);
    setBad(actuals === null || actuals.length !== run.horizon);
    if (actuals === null || actuals.length !== run.horizon) return;
    const body = { actuals };
    const monitoringId = key.forContent(body);
    const v = await act.run(() => api<Run>('POST', `${P}/runs/${encodeURIComponent(run.runId)}/monitoring`, { monitoringId, ...body }));
    if (v) { key.done(); reload(); }
  };
  return (<>
    <Section title={`${t('fcForecastRecord')} · ${indicator(t, run.indicatorKey)}`}>
      <Facts items={[{ label: t('fcRunModel'), value: <><Link to={paths.record('analyticsForecasting', run.modelId)}>{t(`fcmodel.${run.modelKey}` as Key)} {run.modelVersion}</Link> <StatusBadge text={t(`fcstate.${run.modelState}` as Key)} tone={tone(run.modelState)} /></> }, { label: t('fcHorizon'), value: run.horizon }, { label: t('fcLevel'), value: `${run.levelPercent} %` }, { label: t('fcPoints'), value: run.inputPoints }, { label: t('fcComplete'), value: `${run.completenessPercent} %` },
        { label: t('fcWatermark'), value: run.sourceWatermark ? when(run.sourceWatermark, lang) : t('fcWatermarkUnknown') }, { label: t('fcRecordedBy'), value: `${run.createdBy} · ${when(run.createdAt, lang)}` }]} />
      {run.visible && run.point && run.lower && run.upper && <ForecastBars run={run} />}
      <Disclaimer />
      <details><summary>{t('vizTechnical')}</summary><p>{t('fcFingerprint')}: <code>{run.seriesHash}</code></p></details>
    </Section>
    <Section title={t('fcRuns')}>
      {run.visible && run.point && run.lower && run.upper ? (
        <Table caption={t('fcRuns')} head={[t('fcPeriod'), t('fcPoint'), t('fcLower'), t('fcUpper')]}
          rows={(run.periods ?? []).map((d, i) => [day(d, lang), String(run.point?.[i]), String(run.lower?.[i]), String(run.upper?.[i])])} />
      ) : <Notice kind="warning" role="note">{t(`fcwithheld.${run.withheldReason ?? 'MODEL_SUSPENDED'}` as Key)}</Notice>}
    </Section>
    <Section title={t('fcMonitoring')}>
      {run.monitoring ? <MonitorTable x={run.monitoring} /> : <p className="muted">{t('fcMonitoringNone')}</p>}
      {!run.monitoring && can('analytics.forecasting.propose') && (<>
        <p className="muted">{t('fcMonitorHelp')}</p>
        <Form busy={act.busy} submitLabel={t('fcMonitorDo')} onSubmit={submit}>
          <Field label={t('fcActuals')} hint={t('fcMonitorHelp')}>{(id) => <textarea id={id} rows={3} value={text} onChange={(e) => setText(e.target.value)} required />}</Field>
        </Form>
        {bad && <Notice kind="error" role="alert">{t('fcMonitorHelp')}</Notice>}{act.status}</>)}
    </Section>
  </>);
}

export function ForecastingRecordPage({ id }: { id?: string }) {
  const { t } = useSession();
  const rec = useLoad(() => api<Rec>('GET', `${P}/records/${encodeURIComponent(id ?? '')}`), [id]);
  const d = rec.data;
  return (
    <Page areaKey="analyticsForecasting" kind="record" title={t('recordTitle', { area: t('nav.analyticsForecasting') })} recordLabel={d ? t(d.kind === 'MODEL' ? 'fcModelRecord' : 'fcForecastRecord') : undefined}>
      <Async load={rec}>{() => null}</Async>
      {d?.kind === 'MODEL' && d.model && <ModelRecord model={d.model} reload={rec.reload} />}
      {d?.kind === 'RUN' && d.run && <RunRecord run={d.run} reload={rec.reload} />}
    </Page>
  );
}

export function ForecastingReports() {
  const { t, lang } = useSession();
  const r = useLoad(() => api<Rep>('GET', `${P}/report`));
  return (
    <Page areaKey="analyticsForecasting" kind="reports" title={t('reportsTitle', { area: t('nav.analyticsForecasting') })}>
      <Disclaimer />
      <Async load={r}>{(x) => (<>
        <Section title={t('fcSummary')}>
          <Table caption={t('fcSummary')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={[
            [t('fcModelsTotal'), String(x.models)], ...['PROPOSED', 'APPROVED', 'REJECTED', 'SUSPENDED'].map((s) => [t(`fcstate.${s}` as Key), String(x.modelsByState?.[s] ?? 0)]),
            [t('fcFlaggedCount'), String(x.flaggedModels)], [t('fcRunsTotal'), String(x.runs)], [t('fcRunsVisible'), String(x.visibleRuns)], [t('fcRunsMonitored'), String(x.monitoredRuns)], [t('fcRunsUnmonitored'), String(x.unmonitoredRuns)]]} />
        </Section>
        <Accuracy rows={x.accuracy ?? []} />
        <Section title={t('fcAccuracy')}>
          {(x.accuracy ?? []).length === 0 ? <p className="muted">{t('fcModelNone')}</p> : (
            <Table caption={t('fcAccuracy')} head={[t('fcModelKey'), t('status'), t('fcMae'), t('fcTolerant'), t('fcCoverage'), t('fcRuns'), t('fcLimits')]}
              rows={(x.accuracy ?? []).map((a) => [<Link key={a.modelId} to={paths.record('analyticsForecasting', a.modelId)}>{`${t(`fcmodel.${a.modelKey}` as Key)} ${a.modelVersion}`}</Link>, <ModelState key="s" m={a} />,
                a.meanAbsoluteError === null ? t('fcNotCompared') : String(a.meanAbsoluteError), String(a.toleranceMae), a.meanIntervalCoverage === null ? t('fcNotCompared') : String(a.meanIntervalCoverage), `${a.monitoredRuns} / ${a.runs}`, a.knownLimits])} />)}
        </Section>
        <Section title={t('fcSources')}>
          <Table caption={t('fcSources')} head={[t('what'), t('fcWatermark')]}
            rows={Object.entries(x.sourceWatermarks ?? {}).map(([k, v]) => [t(`fcsource.${k}` as Key), v ? when(v, lang) : t('fcWatermarkUnknown')])} />
        </Section>
      </>)}</Async>
      {r.data && <ReportExport path={`${P}/report/export`} filename="forecasting-report.csv" />}
    </Page>
  );
}
