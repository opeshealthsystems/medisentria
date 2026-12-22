import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const P = '/reports/performance';
const REASONS = ['MISSING_REPORT', 'LATE_REPORT', 'INCOMPLETE_REPORT'];
const tone = (s) => (s === 'ON_TRACK' || s === 'VERIFIED' ? 'success' : s === 'NO_REPORT_RECEIVED' ? 'danger' : s === 'NOT_YET_DUE' ? 'neutral' : s === 'OPEN' || s === 'DONE' ? 'info' : 'warning');
function Status({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`perfs.${s}`), tone: tone(s) }); }
export function PerformanceWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const reg = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ facilityRef: '', period: '', expectedCount: '1', dueAt: '' });
    const list = usePagedList(`${P}/obligations`);
    const facilities = useLoad(() => api('GET', `${P}/eligible-facilities`));
    const submit = async () => {
        const obligationId = key.forContent(f);
        const v = await reg.run(() => api('POST', `${P}/obligations`, { obligationId, facilityRef: f.facilityRef, period: f.period, expectedCount: Number(f.expectedCount), dueAt: new Date(f.dueAt).toISOString() }));
        if (v) {
            key.done();
            nav(paths.record('reportsFacilityPerformance', v.obligationId));
        }
    };
    return (_jsxs(Page, { areaKey: "reportsFacilityPerformance", kind: "workspace", title: t('nav.reportsFacilityPerformance'), description: t('desc.reportsFacilityPerformance'), children: [can('reports.facility-performance.register') && (_jsxs(Section, { title: t('perfRegister'), children: [_jsx("p", { className: "muted", children: t('perfEligibleHelp') }), _jsx(Async, { load: facilities, children: (rows) => (_jsxs(Form, { busy: reg.busy, submitLabel: t('perfRegisterDo'), onSubmit: submit, children: [_jsx(Field, { label: t('perfFacility'), children: (id) => _jsxs("select", { id: id, value: f.facilityRef, onChange: (e) => setF({ ...f, facilityRef: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((x) => _jsx("option", { value: x.facilityRef, children: x.officialCode }, x.facilityRef))] }) }), _jsx(Field, { label: t('perfPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: f.period, onChange: (e) => setF({ ...f, period: e.target.value }), required: true }) }), _jsx(Field, { label: t('perfExpected'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 31, value: f.expectedCount, onChange: (e) => setF({ ...f, expectedCount: e.target.value }), required: true }) }), _jsx(Field, { label: t('perfDue'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.dueAt, onChange: (e) => setF({ ...f, dueAt: e.target.value }), required: true }) })] })) }), reg.status] })), _jsxs(Section, { title: t('perfList'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('perfNone') }) : (_jsx(Table, { paged: true, caption: t('perfList'), head: [t('perfFacility'), t('perfPeriod'), t('perfReceived'), t('status'), t('actions')], rows: rows.map((o) => [o.officialCode ?? '—', o.period, `${(o.receipts ?? []).length} / ${o.expected}`, _jsx(Status, { s: o.status }, "s"), _jsx(Link, { className: "btn small", to: paths.record('reportsFacilityPerformance', o.obligationId), children: t('openRecord') }, o.obligationId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function PerformanceRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const o = useLoad(() => api('GET', `${P}/obligations/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [r, setR] = useState({ reportRef: '', reportedCases: '0', quality: 'COMPLETE' });
    const [tk, setTk] = useState({ reasonCode: REASONS[0], assignedTo: '' });
    const [evidence, setEvidence] = useState('');
    const v = cur ?? o.data;
    const post = async (path, body) => { const x = await step.run(() => api('POST', path, body)); if (x) {
        setCur(x);
        key.done();
    } };
    const base = `${P}/obligations/${encodeURIComponent(id ?? '')}`;
    return (_jsxs(Page, { areaKey: "reportsFacilityPerformance", kind: "record", title: t('recordTitle', { area: t('nav.reportsFacilityPerformance') }), recordLabel: v ? `${v.officialCode ?? ''} ${v.period}` : undefined, children: [_jsx(Async, { load: o, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.officialCode ?? ''} · ${v.period}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(Status, { s: v.status }) }), _jsx("dt", { children: t('perfReceived') }), _jsxs("dd", { children: [(v.receipts ?? []).length, " / ", v.expected] }), _jsx("dt", { children: t('perfDue') }), _jsx("dd", { children: when(v.dueAt, lang) })] }), !v.eligible && _jsx(Notice, { kind: "warning", role: "status", children: t('perfNotEligible') }), v.status === 'NO_REPORT_RECEIVED' && _jsx("p", { className: "muted", children: t('perfNoReportNote') })] }), _jsxs(Section, { title: t('perfReceipts'), children: [(v.receipts ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('perfNone') }) : (_jsx(Table, { caption: t('perfReceipts'), head: [t('perfReportRef'), t('perfCases'), t('perfQuality'), t('perfTiming')], rows: (v.receipts ?? []).map((x) => [x.reportRef, String(x.reportedCases), t(`perfq.${x.quality}`), x.onTime ? t('perfOnTime') : t('perfLate')]) })), can('reports.facility-performance.receive') && v.eligible && (_jsxs(Form, { busy: step.busy, submitLabel: t('perfReceiveDo'), onSubmit: () => post(`${base}/receipts`, { receiptId: key.forContent({ id, ...r }), ...r, reportedCases: Number(r.reportedCases) }), children: [_jsx(Field, { label: t('perfReportRef'), children: (fid) => _jsx("input", { id: fid, value: r.reportRef, onChange: (e) => setR({ ...r, reportRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('perfCases'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: r.reportedCases, onChange: (e) => setR({ ...r, reportedCases: e.target.value }), required: true }) }), _jsx(Field, { label: t('perfQuality'), children: (fid) => _jsxs("select", { id: fid, value: r.quality, onChange: (e) => setR({ ...r, quality: e.target.value }), children: [_jsx("option", { value: "COMPLETE", children: t('perfq.COMPLETE') }), _jsx("option", { value: "INCOMPLETE", children: t('perfq.INCOMPLETE') })] }) })] }))] }), _jsxs(Section, { title: t('perfTasks'), children: [(v.tasks ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('perfNone') }) : (_jsx(Table, { caption: t('perfTasks'), head: [t('perfReason'), t('perfAssignee'), t('status'), t('actions')], rows: (v.tasks ?? []).map((x) => [t(`perfr.${x.reasonCode}`), x.assignedTo, _jsx(Status, { s: x.state }, "s"), _jsxs("span", { className: "row-actions", children: [['OPEN', 'REOPENED'].includes(x.state) && can('reports.facility-performance.complete') && (_jsxs(_Fragment, { children: [_jsx("input", { "aria-label": t('perfEvidence'), value: evidence, onChange: (e) => setEvidence(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }), _jsx("button", { className: "btn small", disabled: !evidence || step.busy, onClick: () => post(`${P}/tasks/${x.taskId}/completion`, { evidenceRef: evidence }), children: t('perfCompleteDo') })] })), x.state === 'DONE' && can('reports.facility-performance.verify') && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: step.busy, onClick: () => post(`${P}/tasks/${x.taskId}/verification`, { accept: true }), children: t('perfVerify') }), _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => post(`${P}/tasks/${x.taskId}/verification`, { accept: false }), children: t('perfReopen') })] }))] }, "a")]) })), can('reports.facility-performance.assign') && (_jsxs(Form, { busy: step.busy, submitLabel: t('perfAssignDo'), onSubmit: () => post(`${base}/tasks`, { taskId: key.forContent({ id, ...tk }), ...tk }), children: [_jsx(Field, { label: t('perfReason'), children: (fid) => _jsx("select", { id: fid, value: tk.reasonCode, onChange: (e) => setTk({ ...tk, reasonCode: e.target.value }), children: REASONS.map((c) => _jsx("option", { value: c, children: t(`perfr.${c}`) }, c)) }) }), _jsx(Field, { label: t('perfAssignee'), children: (fid) => _jsx("input", { id: fid, value: tk.assignedTo, onChange: (e) => setTk({ ...tk, assignedTo: e.target.value }), required: true, maxLength: 120 }) })] })), step.status] })] }))] }));
}
export function PerformanceReports() {
    const { t } = useSession();
    const [period, setPeriod] = useState('');
    const [asked, setAsked] = useState('');
    const rep = useLoad(() => (asked ? api('GET', `${P}/report?period=${encodeURIComponent(asked)}`) : Promise.resolve(null)), [asked]);
    return (_jsxs(Page, { areaKey: "reportsFacilityPerformance", kind: "reports", title: t('reportsTitle', { area: t('nav.reportsFacilityPerformance') }), children: [_jsx(Section, { title: t('perfReportFor'), children: _jsx(Form, { busy: false, submitLabel: t('perfShow'), onSubmit: () => setAsked(period), children: _jsx(Field, { label: t('perfPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: period, onChange: (e) => setPeriod(e.target.value), required: true }) }) }) }), _jsx(Async, { load: rep, children: (r) => r && (_jsxs(Section, { title: `${t('perfReportFor')} ${r.period}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('perfOverall') }), _jsx("dd", { children: r.overallCompletenessPercent === null ? '—' : `${r.overallCompletenessPercent} %` }), _jsx("dt", { children: t('perfNoReportCount') }), _jsx("dd", { children: r.facilitiesNoReport }), _jsx("dt", { children: t('perfExcluded') }), _jsx("dd", { children: r.excludedIneligible })] }), _jsx(Table, { caption: t('perfReportFor'), head: [t('perfFacility'), t('perfReceived'), t('perfCompleteness'), t('perfTimeliness'), t('perfCasesReported'), t('status'), t('perfOpenTasks')], rows: (r.rows ?? []).map((x) => [x.officialCode ?? '—', `${x.received} / ${x.expected}`, `${x.completenessPercent} %`, x.timelinessPercent === null ? '—' : `${x.timelinessPercent} %`, x.casesReported === null ? t('perfNoReport') : String(x.casesReported), _jsx(Status, { s: x.status }, "s"), String(x.openTasks)]) })] })) })] }));
}
