import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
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
const P = '/analytics/forecasting';
const KEYS = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
const tone = (s) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'SUSPENDED' ? 'warning' : 'neutral');
const day = (iso, lang) => new Date(`${iso}T00:00:00Z`).toLocaleDateString(lang, { timeZone: 'UTC' });
const indicator = (t, k) => t(`fcind.${k}`);
function Disclaimer() { const { t } = useSession(); return _jsx(Notice, { kind: "warning", role: "note", children: t('fcDisclaimer') }); }
function ModelState({ m }) {
    const { t } = useSession();
    return _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`fcstate.${m.state}`), tone: tone(m.state) }), " ", m.flagged && _jsx(StatusBadge, { text: t('fcFlagged'), tone: "danger" })] });
}
/** Numbers typed by a person: separated by commas or new lines; ? is a missing period. Returns null when something is not a number. */
function parseValues(text, allowMissing) {
    const out = [];
    for (const raw of text.split(/[\n,;]+/)) {
        const tok = raw.trim();
        if (tok === '')
            continue;
        if (tok === '?') {
            if (!allowMissing)
                return null;
            out.push(null);
            continue;
        }
        const n = Number(tok);
        if (!Number.isFinite(n))
            return null;
        out.push(n);
    }
    return out;
}
export function ForecastingWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const models = usePagedList(`${P}/models`);
    const series = usePagedList(`${P}/series`);
    const runs = usePagedList(`${P}/runs`);
    const mKey = useRequestKey();
    const sKey = useRequestKey();
    const rKey = useRequestKey();
    const mAct = useAction();
    const sAct = useAction();
    const rAct = useAction();
    const [badValues, setBadValues] = useState(false);
    const [m, setM] = useState({ modelKey: 'seasonal-naive', indicatorKey: KEYS[4], seasonLength: '52', maxHorizon: '4', purpose: '', inputs: '', assumptions: '', knownLimits: '', holdoutStart: '', holdoutEnd: '', validationMae: '', validationCoverage: '', validationNote: '', toleranceMae: '' });
    const [s, setS] = useState({ indicatorKey: KEYS[4], unit: 'WEEK', seasonLength: '52', firstPeriod: '', description: '', values: '' });
    const [r, setR] = useState({ modelId: '', seriesId: '', horizon: '4' });
    // The run form chooses from every model and series, not only the first page of each table.
    const modelChoices = useLoad(() => (can('analytics.forecasting.propose') ? apiAll(`${P}/models`) : Promise.resolve([])));
    const seriesChoices = useLoad(() => (can('analytics.forecasting.propose') ? apiAll(`${P}/series`) : Promise.resolve([])));
    const approved = (modelChoices.data ?? []).filter((x) => x.state === 'APPROVED');
    const chosen = approved.find((x) => x.modelId === r.modelId);
    const usable = (seriesChoices.data ?? []).filter((x) => !chosen || (x.indicatorKey === chosen.indicatorKey && x.seasonLength === chosen.seasonLength));
    const proposeModel = async () => {
        const body = { ...m, seasonLength: Number(m.seasonLength), maxHorizon: Number(m.maxHorizon), validationMae: Number(m.validationMae), validationCoverage: Number(m.validationCoverage), toleranceMae: Number(m.toleranceMae) };
        const modelId = mKey.forContent(body);
        const v = await mAct.run(() => api('POST', `${P}/models`, { modelId, ...body }));
        if (v) {
            mKey.done();
            nav(paths.record('analyticsForecasting', v.modelId));
        }
    };
    const registerSeries = async () => {
        const values = parseValues(s.values, true);
        setBadValues(values === null);
        if (values === null)
            return;
        const body = { indicatorKey: s.indicatorKey, unit: s.unit, seasonLength: Number(s.seasonLength), firstPeriod: s.firstPeriod, description: s.description, values };
        const seriesId = sKey.forContent(body);
        const v = await sAct.run(() => api('POST', `${P}/series`, { seriesId, ...body }));
        if (v) {
            sKey.done();
            series.reload();
            seriesChoices.reload();
            setS({ ...s, values: '', description: '' });
        }
    };
    const runModel = async () => {
        const body = { modelId: r.modelId, seriesId: r.seriesId, horizon: Number(r.horizon) };
        const runId = rKey.forContent(body);
        const v = await rAct.run(() => api('POST', `${P}/runs`, { runId, ...body }));
        if (v) {
            rKey.done();
            nav(paths.record('analyticsForecasting', v.runId));
        }
    };
    const num = (id, key, extra = {}) => _jsx("input", { id: id, type: "number", step: "any", value: m[key], onChange: (e) => setM({ ...m, [key]: e.target.value }), required: true, ...extra });
    const txt = (id, key, max) => _jsx("textarea", { id: id, value: m[key], maxLength: max, onChange: (e) => setM({ ...m, [key]: e.target.value }), required: true });
    return (_jsxs(Page, { areaKey: "analyticsForecasting", kind: "workspace", title: t('nav.analyticsForecasting'), description: t('desc.analyticsForecasting'), children: [_jsx(Disclaimer, {}), _jsxs(Section, { title: t('fcModels'), children: [_jsx(Async, { load: models, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('fcModelNone') }) : (_jsx(Table, { paged: true, caption: t('fcModels'), head: [t('fcModelKey'), t('fcVersion'), t('fcIndicator'), t('status'), t('actions')], rows: rows.map((x) => [t(`fcmodel.${x.modelKey}`), x.modelVersion, indicator(t, x.indicatorKey), _jsx(ModelState, { m: x }, "s"), _jsx(Link, { className: "btn small", to: paths.record('analyticsForecasting', x.modelId), children: t('openRecord') }, x.modelId)]) })) }), _jsx(Pager, { list: models, count: models.data?.length ?? 0 })] }), can('analytics.forecasting.propose') && (_jsxs(Section, { title: t('fcPropose'), children: [_jsx("p", { className: "muted", children: t('fcProposeHelp') }), _jsxs(Form, { busy: mAct.busy, submitLabel: t('fcProposeDo'), onSubmit: proposeModel, children: [_jsx(Field, { label: t('fcModelKey'), children: (id) => _jsxs("select", { id: id, value: m.modelKey, onChange: (e) => setM({ ...m, modelKey: e.target.value }), children: [_jsx("option", { value: "seasonal-naive", children: t('fcmodel.seasonal-naive') }), _jsx("option", { value: "seasonal-mean", children: t('fcmodel.seasonal-mean') })] }) }), _jsx(Field, { label: t('fcIndicator'), children: (id) => _jsx("select", { id: id, value: m.indicatorKey, onChange: (e) => setM({ ...m, indicatorKey: e.target.value }), children: KEYS.map((k) => _jsx("option", { value: k, children: indicator(t, k) }, k)) }) }), _jsx(Field, { label: t('fcSeason'), children: (id) => num(id, 'seasonLength', { min: 1, max: 60 }) }), _jsx(Field, { label: t('fcMaxHorizon'), children: (id) => num(id, 'maxHorizon', { min: 1, max: 120 }) }), _jsx(Field, { label: t('fcPurpose'), children: (id) => txt(id, 'purpose', 500) }), _jsx(Field, { label: t('fcInputs'), children: (id) => txt(id, 'inputs', 500) }), _jsx(Field, { label: t('fcAssumptions'), children: (id) => txt(id, 'assumptions', 1000) }), _jsx(Field, { label: t('fcLimits'), children: (id) => txt(id, 'knownLimits', 1000) }), _jsx(Field, { label: t('fcHoldoutStart'), children: (id) => _jsx("input", { id: id, type: "date", value: m.holdoutStart, onChange: (e) => setM({ ...m, holdoutStart: e.target.value }), required: true }) }), _jsx(Field, { label: t('fcHoldoutEnd'), children: (id) => _jsx("input", { id: id, type: "date", value: m.holdoutEnd, onChange: (e) => setM({ ...m, holdoutEnd: e.target.value }), required: true }) }), _jsx(Field, { label: t('fcValMae'), children: (id) => num(id, 'validationMae', { min: 0 }) }), _jsx(Field, { label: t('fcValCoverage'), children: (id) => num(id, 'validationCoverage', { min: 0, max: 100 }) }), _jsx(Field, { label: t('fcValNote'), children: (id) => txt(id, 'validationNote', 500) }), _jsx(Field, { label: t('fcTolerance'), hint: t('fcToleranceHint'), children: (id) => num(id, 'toleranceMae', { min: 0.0001 }) })] }), mAct.status] })), _jsxs(Section, { title: t('fcSeries'), children: [_jsx("p", { className: "muted", children: t('fcSeriesHelp') }), _jsx(Async, { load: series, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('fcSeriesNone') }) : (_jsx(Table, { paged: true, caption: t('fcSeries'), head: [t('fcIndicator'), t('fcUnit'), t('fcFirstPeriod'), t('fcPoints'), t('fcMissing'), t('fcComplete')], rows: rows.map((x) => [indicator(t, x.indicatorKey), t(`fcunit.${x.unit}`), day(x.firstPeriod, lang), String(x.pointCount), String(x.missingCount), String(x.completenessPercent)]) })) }), _jsx(Pager, { list: series, count: series.data?.length ?? 0 }), can('analytics.forecasting.propose') && (_jsxs(Form, { busy: sAct.busy, submitLabel: t('fcSeriesDo'), onSubmit: registerSeries, children: [_jsx(Field, { label: t('fcIndicator'), children: (id) => _jsx("select", { id: id, value: s.indicatorKey, onChange: (e) => setS({ ...s, indicatorKey: e.target.value }), children: KEYS.map((k) => _jsx("option", { value: k, children: indicator(t, k) }, k)) }) }), _jsx(Field, { label: t('fcUnit'), children: (id) => _jsx("select", { id: id, value: s.unit, onChange: (e) => setS({ ...s, unit: e.target.value }), children: ['WEEK', 'MONTH'].map((u) => _jsx("option", { value: u, children: t(`fcunit.${u}`) }, u)) }) }), _jsx(Field, { label: t('fcSeason'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 60, value: s.seasonLength, onChange: (e) => setS({ ...s, seasonLength: e.target.value }), required: true }) }), _jsx(Field, { label: t('fcFirstPeriod'), children: (id) => _jsx("input", { id: id, type: "date", value: s.firstPeriod, onChange: (e) => setS({ ...s, firstPeriod: e.target.value }), required: true }) }), _jsx(Field, { label: t('fcDescription'), children: (id) => _jsx("input", { id: id, value: s.description, maxLength: 300, onChange: (e) => setS({ ...s, description: e.target.value }), required: true }) }), _jsx(Field, { label: t('fcValues'), hint: t('fcValuesHint'), children: (id) => _jsx("textarea", { id: id, rows: 5, value: s.values, onChange: (e) => setS({ ...s, values: e.target.value }), required: true }) })] })), badValues && _jsx(Notice, { kind: "error", role: "alert", children: t('fcValuesHint') }), sAct.status] }), can('analytics.forecasting.propose') && (_jsxs(Section, { title: t('fcRun'), children: [_jsx("p", { className: "muted", children: t('fcRunHelp') }), _jsxs(Form, { busy: rAct.busy, submitLabel: t('fcRunDo'), onSubmit: runModel, children: [_jsx(Field, { label: t('fcRunModel'), children: (id) => _jsxs("select", { id: id, value: r.modelId, onChange: (e) => setR({ ...r, modelId: e.target.value, seriesId: '' }), required: true, children: [_jsx("option", { value: "" }), approved.map((x) => _jsx("option", { value: x.modelId, children: `${t(`fcmodel.${x.modelKey}`)} ${x.modelVersion} · ${indicator(t, x.indicatorKey)}` }, x.modelId))] }) }), _jsx(Field, { label: t('fcRunSeries'), children: (id) => _jsxs("select", { id: id, value: r.seriesId, onChange: (e) => setR({ ...r, seriesId: e.target.value }), required: true, children: [_jsx("option", { value: "" }), usable.map((x) => _jsx("option", { value: x.seriesId, children: `${x.description} (${x.pointCount})` }, x.seriesId))] }) }), _jsx(Field, { label: t('fcHorizon'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: chosen?.maxHorizon ?? 120, value: r.horizon, onChange: (e) => setR({ ...r, horizon: e.target.value }), required: true }) })] }), rAct.status] })), _jsxs(Section, { title: t('fcRuns'), children: [_jsx(Async, { load: runs, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('fcRunNone') }) : (_jsx(Table, { paged: true, caption: t('fcRuns'), head: [t('fcIndicator'), t('fcVersion'), t('fcHorizon'), t('status'), t('actions')], rows: rows.map((x) => [indicator(t, x.indicatorKey), x.modelVersion, String(x.horizon), x.visible ? _jsx(StatusBadge, { text: t('fcstate.APPROVED'), tone: "success" }, "v") : _jsx(StatusBadge, { text: t(`fcstate.${x.modelState}`), tone: tone(x.modelState) }, "v"), _jsx(Link, { className: "btn small", to: paths.record('analyticsForecasting', x.runId), children: t('openRecord') }, x.runId)]) })) }), _jsx(Pager, { list: runs, count: runs.data?.length ?? 0 })] })] }));
}
function MonitorTable({ x }) {
    const { t, lang } = useSession();
    return (_jsx(Table, { caption: t('fcMonitoring'), head: [t('fcMae'), t('fcTolerant'), t('fcCoverage'), t('status'), t('fcRecordedBy')], rows: [[String(x.mae), String(x.toleranceMae), String(x.intervalCoverage), _jsx(StatusBadge, { text: t(x.exceedsTolerance ? 'fcAbove' : 'fcWithin'), tone: x.exceedsTolerance ? 'danger' : 'success' }, "s"), `${x.recordedBy} · ${when(x.recordedAt, lang)}`]] }));
}
function ModelRecord({ model, reload }) {
    const { t, lang, can } = useSession();
    const step = useAction();
    const [ref, setRef] = useState('');
    const [why, setWhy] = useState('');
    const run = async (decision) => { const v = await step.run(() => api('POST', `${P}/models/${encodeURIComponent(model.modelId)}/decision`, { decision, approvalRef: ref, reason: decision === 'SUSPEND' ? why : null })); if (v)
        reload(); };
    return (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${t(`fcmodel.${model.modelKey}`)} · ${model.modelVersion}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(ModelState, { m: model }) }), _jsx("dt", { children: t('fcIndicator') }), _jsx("dd", { children: indicator(t, model.indicatorKey) }), _jsx("dt", { children: t('fcSeason') }), _jsx("dd", { children: model.seasonLength }), _jsx("dt", { children: t('fcMaxHorizon') }), _jsx("dd", { children: model.maxHorizon }), _jsx("dt", { children: t('fcPurpose') }), _jsx("dd", { children: model.purpose }), _jsx("dt", { children: t('fcInputs') }), _jsx("dd", { children: model.inputs }), _jsx("dt", { children: t('fcAssumptions') }), _jsx("dd", { children: model.assumptions }), _jsx("dt", { children: t('fcLimits') }), _jsx("dd", { children: model.knownLimits }), _jsx("dt", { children: t('fcHoldoutStart') }), _jsx("dd", { children: day(model.holdoutStart, lang) }), _jsx("dt", { children: t('fcHoldoutEnd') }), _jsx("dd", { children: day(model.holdoutEnd, lang) }), _jsx("dt", { children: t('fcValMae') }), _jsx("dd", { children: model.validationMae }), _jsx("dt", { children: t('fcValCoverage') }), _jsx("dd", { children: model.validationCoverage }), _jsx("dt", { children: t('fcValNote') }), _jsx("dd", { children: model.validationNote }), _jsx("dt", { children: t('fcTolerance') }), _jsx("dd", { children: model.toleranceMae }), _jsx("dt", { children: t('fcRecordedBy') }), _jsxs("dd", { children: [model.proposedBy, " \u00B7 ", when(model.proposedAt, lang)] }), model.decidedBy && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('fcDecidedBy') }), _jsx("dd", { children: model.decidedBy })] }), model.suspensionReason && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('fcSuspendedWhy') }), _jsx("dd", { children: model.suspensionReason })] }), _jsx("dt", { children: t('fcFingerprint') }), _jsx("dd", { children: _jsx("code", { children: model.contentHash }) })] }), _jsx("p", { className: "muted", children: t('fcModelNote') }), (model.state === 'PROPOSED' || model.state === 'APPROVED') && can('analytics.forecasting.decide') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('fcReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (e) => setRef(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), model.state === 'APPROVED' && _jsx(Field, { label: t('fcSuspendReason'), children: (fid) => _jsx("input", { id: fid, value: why, maxLength: 300, onChange: (e) => setWhy(e.target.value) }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [model.state === 'PROPOSED' && _jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('APPROVE'), children: t('fcApprove') }), _jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('REJECT'), children: t('reject') })] }), model.state === 'APPROVED' && _jsx(ConfirmButton, { label: t('fcSuspend'), disabled: !ref || !why.trim() || step.busy, onConfirm: () => run('SUSPEND') })] })] })), step.status] }), _jsx(Section, { title: t('fcMonitoring'), children: (model.monitoring ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('fcMonitoringNone') }) : (model.monitoring ?? []).map((x) => _jsx(MonitorTable, { x: x }, x.monitoringId)) })] }));
}
function RunRecord({ run, reload }) {
    const { t, lang, can } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [text, setText] = useState('');
    const [bad, setBad] = useState(false);
    const submit = async () => {
        const actuals = parseValues(text, false);
        setBad(actuals === null || actuals.length !== run.horizon);
        if (actuals === null || actuals.length !== run.horizon)
            return;
        const body = { actuals };
        const monitoringId = key.forContent(body);
        const v = await act.run(() => api('POST', `${P}/runs/${encodeURIComponent(run.runId)}/monitoring`, { monitoringId, ...body }));
        if (v) {
            key.done();
            reload();
        }
    };
    return (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${t('fcForecastRecord')} · ${indicator(t, run.indicatorKey)}`, children: [_jsx(Disclaimer, {}), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('fcRunModel') }), _jsxs("dd", { children: [t(`fcmodel.${run.modelKey}`), " ", run.modelVersion, " \u00B7 ", _jsx(StatusBadge, { text: t(`fcstate.${run.modelState}`), tone: tone(run.modelState) }), " \u00B7 ", _jsx(Link, { to: paths.record('analyticsForecasting', run.modelId), children: t('fcOpenModel') })] }), _jsx("dt", { children: t('fcHorizon') }), _jsx("dd", { children: run.horizon }), _jsx("dt", { children: t('fcLevel') }), _jsx("dd", { children: run.levelPercent }), _jsx("dt", { children: t('fcPoints') }), _jsx("dd", { children: run.inputPoints }), _jsx("dt", { children: t('fcComplete') }), _jsx("dd", { children: run.completenessPercent }), _jsx("dt", { children: t('fcWatermark') }), _jsx("dd", { children: run.sourceWatermark ? when(run.sourceWatermark, lang) : t('fcWatermarkUnknown') }), _jsx("dt", { children: t('fcFingerprint') }), _jsx("dd", { children: _jsx("code", { children: run.seriesHash }) }), _jsx("dt", { children: t('fcRecordedBy') }), _jsxs("dd", { children: [run.createdBy, " \u00B7 ", when(run.createdAt, lang)] })] })] }), _jsx(Section, { title: t('fcRuns'), children: run.visible && run.point && run.lower && run.upper ? (_jsx(Table, { caption: t('fcRuns'), head: [t('fcPeriod'), t('fcPoint'), t('fcLower'), t('fcUpper')], rows: (run.periods ?? []).map((d, i) => [day(d, lang), String(run.point?.[i]), String(run.lower?.[i]), String(run.upper?.[i])]) })) : _jsx(Notice, { kind: "warning", role: "note", children: t(`fcwithheld.${run.withheldReason ?? 'MODEL_SUSPENDED'}`) }) }), _jsxs(Section, { title: t('fcMonitoring'), children: [run.monitoring ? _jsx(MonitorTable, { x: run.monitoring }) : _jsx("p", { className: "muted", children: t('fcMonitoringNone') }), !run.monitoring && can('analytics.forecasting.propose') && (_jsxs(_Fragment, { children: [_jsx("p", { className: "muted", children: t('fcMonitorHelp') }), _jsx(Form, { busy: act.busy, submitLabel: t('fcMonitorDo'), onSubmit: submit, children: _jsx(Field, { label: t('fcActuals'), hint: t('fcMonitorHelp'), children: (id) => _jsx("textarea", { id: id, rows: 3, value: text, onChange: (e) => setText(e.target.value), required: true }) }) }), bad && _jsx(Notice, { kind: "error", role: "alert", children: t('fcMonitorHelp') }), act.status] }))] })] }));
}
export function ForecastingRecordPage({ id }) {
    const { t } = useSession();
    const rec = useLoad(() => api('GET', `${P}/records/${encodeURIComponent(id ?? '')}`), [id]);
    const d = rec.data;
    return (_jsxs(Page, { areaKey: "analyticsForecasting", kind: "record", title: t('recordTitle', { area: t('nav.analyticsForecasting') }), recordLabel: d ? t(d.kind === 'MODEL' ? 'fcModelRecord' : 'fcForecastRecord') : undefined, children: [_jsx(Async, { load: rec, children: () => null }), d?.kind === 'MODEL' && d.model && _jsx(ModelRecord, { model: d.model, reload: rec.reload }), d?.kind === 'RUN' && d.run && _jsx(RunRecord, { run: d.run, reload: rec.reload })] }));
}
export function ForecastingReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${P}/report`));
    return (_jsxs(Page, { areaKey: "analyticsForecasting", kind: "reports", title: t('reportsTitle', { area: t('nav.analyticsForecasting') }), children: [_jsx(Disclaimer, {}), _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('fcSummary'), children: _jsx(Table, { caption: t('fcSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                    [t('fcModelsTotal'), String(x.models)], ...['PROPOSED', 'APPROVED', 'REJECTED', 'SUSPENDED'].map((s) => [t(`fcstate.${s}`), String(x.modelsByState?.[s] ?? 0)]),
                                    [t('fcFlaggedCount'), String(x.flaggedModels)], [t('fcRunsTotal'), String(x.runs)], [t('fcRunsVisible'), String(x.visibleRuns)], [t('fcRunsMonitored'), String(x.monitoredRuns)], [t('fcRunsUnmonitored'), String(x.unmonitoredRuns)]
                                ] }) }), _jsx(Section, { title: t('fcAccuracy'), children: (x.accuracy ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('fcModelNone') }) : (_jsx(Table, { caption: t('fcAccuracy'), head: [t('fcModelKey'), t('status'), t('fcMae'), t('fcTolerant'), t('fcCoverage'), t('fcRuns'), t('fcLimits')], rows: (x.accuracy ?? []).map((a) => [_jsx(Link, { to: paths.record('analyticsForecasting', a.modelId), children: `${t(`fcmodel.${a.modelKey}`)} ${a.modelVersion}` }, a.modelId), _jsx(ModelState, { m: a }, "s"), a.meanAbsoluteError === null ? t('fcNotCompared') : String(a.meanAbsoluteError), String(a.toleranceMae), a.meanIntervalCoverage === null ? t('fcNotCompared') : String(a.meanIntervalCoverage), `${a.monitoredRuns} / ${a.runs}`, a.knownLimits]) })) }), _jsx(Section, { title: t('fcSources'), children: _jsx(Table, { caption: t('fcSources'), head: [t('what'), t('fcWatermark')], rows: Object.entries(x.sourceWatermarks ?? {}).map(([k, v]) => [t(`fcsource.${k}`), v ? when(v, lang) : t('fcWatermarkUnknown')]) }) })] })) })] }));
}
