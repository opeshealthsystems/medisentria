import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import './pageWidgets.css';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const A = '/surveillance/alerts';
const oTone = (s) => (s === 'THRESHOLD_EXCEEDED' ? 'danger' : s === 'INCONCLUSIVE_LOW_COMPLETENESS' ? 'warning' : 'success');
function Outcome({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`alo.${s}`), tone: oTone(s) }); }
const pct = (v) => (v === null ? '—' : `${v} %`);
export function AlertsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const ths = usePagedList(`${A}/thresholds`);
    const evs = usePagedList(`${A}/evaluations`);
    const propose = useAction();
    const decide = useAction();
    const evalA = useAction();
    const [tf, setTf] = useState({ conditionCode: '', windowDays: '14', minCases: '3', minCompletenessPercent: '80', versionLabel: '' });
    const [approval, setApproval] = useState('');
    const [ef, setEf] = useState({ thresholdId: '', asOf: new Date().toISOString().slice(0, 10) });
    const doPropose = async () => { const thresholdId = key.forContent(tf); const v = await propose.run(() => api('POST', `${A}/thresholds`, { thresholdId, ...tf, windowDays: Number(tf.windowDays), minCases: Number(tf.minCases), minCompletenessPercent: Number(tf.minCompletenessPercent) })); if (v) {
        key.done();
        ths.reload();
    } };
    const doDecide = async (id, decision) => { const v = await decide.run(() => api('POST', `${A}/thresholds/${id}/decision`, { decision, approvalRef: approval })); if (v)
        ths.reload(); };
    const doEval = async () => { const evaluationId = key.forContent(ef); const v = await evalA.run(() => api('POST', `${A}/evaluations`, { evaluationId, ...ef })); if (v) {
        key.done();
        nav(paths.record('surveillanceAlerts', v.evaluationId));
    } };
    return (_jsxs(Page, { areaKey: "surveillanceAlerts", kind: "workspace", title: t('nav.surveillanceAlerts'), description: t('desc.surveillanceAlerts'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('alNote') }), can('surveillance.alerts.propose') && (_jsxs(Section, { title: t('alPropose'), children: [_jsxs(Form, { busy: propose.busy, submitLabel: t('alProposeDo'), onSubmit: doPropose, children: [_jsx(Field, { label: t('alCondition'), children: (id) => _jsx("input", { id: id, value: tf.conditionCode, onChange: (e) => setTf({ ...tf, conditionCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('alWindow'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 90, value: tf.windowDays, onChange: (e) => setTf({ ...tf, windowDays: e.target.value }), required: true }) }), _jsx(Field, { label: t('alMinCases'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: tf.minCases, onChange: (e) => setTf({ ...tf, minCases: e.target.value }), required: true }) }), _jsx(Field, { label: t('alMinComp'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 100, value: tf.minCompletenessPercent, onChange: (e) => setTf({ ...tf, minCompletenessPercent: e.target.value }), required: true }) }), _jsx(Field, { label: t('alVersion'), children: (id) => _jsx("input", { id: id, value: tf.versionLabel, onChange: (e) => setTf({ ...tf, versionLabel: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) })] }), propose.status] })), _jsxs(Section, { title: t('alThresholds'), children: [can('surveillance.alerts.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: ths, children: (rows) => (_jsxs(_Fragment, { children: [rows.length === 0 ? _jsx("p", { className: "muted", children: t('alNone') }) : (_jsx(Table, { paged: true, caption: t('alThresholds'), head: [t('alCondition'), t('alWindow'), t('alMinCases'), t('alMinComp'), t('status'), t('actions')], rows: rows.map((x) => [`${x.conditionCode} ${x.versionLabel}`, String(x.windowDays), String(x.minCases), `${x.minCompletenessPercent} %`, _jsx(StatusBadge, { text: t(`alts.${x.state}`), tone: x.state === 'APPROVED' ? 'success' : x.state === 'REJECTED' ? 'danger' : 'info' }, "s"), x.state === 'PROPOSED' && can('surveillance.alerts.decide') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(x.thresholdId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(x.thresholdId, 'REJECT'), children: t('reject') })] }, "a") : '']) })), can('surveillance.alerts.evaluate') && (_jsxs(Form, { busy: evalA.busy, submitLabel: t('alEvaluateDo'), onSubmit: doEval, children: [_jsx(Field, { label: t('alApproved'), children: (id) => _jsxs("select", { id: id, value: ef.thresholdId, onChange: (e) => setEf({ ...ef, thresholdId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.filter((x) => x.state === 'APPROVED').map((x) => _jsxs("option", { value: x.thresholdId, children: [x.conditionCode, " ", x.versionLabel] }, x.thresholdId))] }) }), _jsx(Field, { label: t('alAsOf'), children: (id) => _jsx("input", { id: id, type: "date", value: ef.asOf, onChange: (e) => setEf({ ...ef, asOf: e.target.value }), required: true }) })] }))] })) }), _jsx(Pager, { list: ths, count: ths.data?.length ?? 0 }), decide.status, evalA.status] }), _jsxs(Section, { title: t('alEvaluations'), children: [_jsx(Async, { load: evs, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('alNone') }) : (_jsx(Table, { paged: true, caption: t('alEvaluations'), head: [t('alCondition'), t('alAsOf'), t('alCases'), t('alCompleteness'), t('status'), t('actions')], rows: rows.map((x) => [x.conditionCode, x.asOf, String(x.caseCount), pct(x.completenessPercent), _jsx(Outcome, { s: x.outcome }, "o"), _jsx(Link, { className: "btn small", to: paths.record('surveillanceAlerts', x.evaluationId), children: t('openRecord') }, x.evaluationId)]) })) }), _jsx(Pager, { list: evs, count: evs.data?.length ?? 0 })] })] }));
}
export function AlertsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const ev = useLoad(() => api('GET', `${A}/evaluations/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [reason, setReason] = useState('');
    const v = cur ?? ev.data;
    const go = async (decision) => { const r = await step.run(() => api('POST', `${A}/evaluations/${encodeURIComponent(id ?? '')}/review`, { decision, reasonCode: decision === 'DISMISS' ? reason : null })); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "surveillanceAlerts", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceAlerts') }), recordLabel: v ? `${v.conditionCode} ${v.asOf}` : undefined, children: [_jsx(Async, { load: ev, children: () => null }), v && (_jsxs(Section, { title: `${v.conditionCode} · ${v.asOf}`, children: [_jsx("p", { role: "status", className: `notice ${v.outcome === 'THRESHOLD_EXCEEDED' ? 'warning' : 'info'}`, children: t(`aln.${v.note}`) }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(Outcome, { s: v.outcome }) }), _jsx("dt", { children: t('alCases') }), _jsx("dd", { children: v.caseCount }), _jsx("dt", { children: t('alCompleteness') }), _jsx("dd", { children: pct(v.completenessPercent) }), _jsx("dt", { children: t('alWindowFrom') }), _jsx("dd", { children: v.windowStart }), _jsx("dt", { children: t('alEvaluatedAt') }), _jsx("dd", { children: when(v.createdAt, lang) }), _jsx("dt", { children: t('alReview') }), _jsxs("dd", { children: [v.review ? t(`alr.${v.review}`) : '—', v.reviewReason ? ` (${v.reviewReason})` : ''] })] }), !v.review && v.outcome !== 'BELOW_THRESHOLD' && can('surveillance.alerts.evaluate') && (_jsxs("div", { className: "row-actions", "aria-live": "polite", children: [_jsx("button", { className: "btn small", disabled: step.busy, onClick: () => go('INVESTIGATE'), children: t('alInvestigate') }), _jsx(Field, { label: t('alDismissReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx("button", { className: "btn small", disabled: !reason || step.busy, onClick: () => go('DISMISS'), children: t('alDismiss') })] })), step.status] }))] }));
}
export function AlertsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${A}/report`));
    return (_jsxs(Page, { areaKey: "surveillanceAlerts", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceAlerts') }), children: [_jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('alSummary'), children: _jsx(Table, { caption: t('alSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('alEvalCount'), String(x.evaluations)], [t('alSignals'), String(x.signals)], [t('alInconclusive'), String(x.inconclusive)], [t('alReviewed'), String(x.reviewed)], [t('alInvestigated'), String(x.investigated)], [t('alDismissed'), String(x.dismissed)], [t('alLatency'), `${x.meanHoursToReview} h`], [t('alFalse'), `${x.falseSignalPercent} %`]] }) })) }), _jsx(EpiCurveSection, {})] }));
}
function EpiCurveSection() {
    const { t } = useSession();
    const today = new Date().toISOString().slice(0, 10);
    const [f, setF] = useState({ conditionCode: '', from: new Date(Date.now() - 27 * 86400000).toISOString().slice(0, 10), to: today });
    const [curve, setCurve] = useState(null);
    const load = useAction();
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async () => {
        const q = new URLSearchParams(f).toString();
        setCurve(null);
        const v = await load.run(() => api('GET', `${A}/epi-curve?${q}`));
        if (v)
            setCurve(v);
    };
    const max = curve ? Math.max(1, ...(curve.days ?? []).map((d) => d.cases)) : 1;
    return (_jsxs(Section, { title: t('alCurve'), children: [_jsx("p", { className: "muted", children: t('alCurveHelp') }), _jsxs(Form, { busy: load.busy, submitLabel: t('alCurveShow'), onSubmit: submit, children: [_jsx(Field, { label: t('alCondition'), children: (id) => _jsx("input", { id: id, value: f.conditionCode, onChange: set('conditionCode'), required: true, pattern: "[A-Za-z0-9_.\\-]{1,80}" }) }), _jsx(Field, { label: t('alFrom'), children: (id) => _jsx("input", { id: id, type: "date", value: f.from, onChange: set('from'), required: true }) }), _jsx(Field, { label: t('alTo'), children: (id) => _jsx("input", { id: id, type: "date", max: today, value: f.to, onChange: set('to'), required: true }) })] }), load.status, curve && _jsxs(_Fragment, { children: [_jsxs("p", { children: [t('alCurveNoOnset'), ": ", _jsx("strong", { children: curve.casesWithoutOnset })] }), _jsx(Table, { caption: t('alCurve'), head: [t('alCurveDay'), t('alCurveCases'), ''], rows: (curve.days ?? []).map((d) => [d.onsetDate, String(d.cases), _jsx("span", { "aria-hidden": "true", className: "inline-bar", style: { '--w': `${(100 * d.cases) / max}%`, '--min': d.cases ? '4px' : '0' } }, "b")]) })] })] }));
}
