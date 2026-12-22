import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const G = '/reports/government';
const KEYS = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
const ROUTES = ['mock:accept', 'mock:partial', 'mock:conflict', 'mock:down'];
const stateTone = (s) => (['ACCEPTED', 'APPROVED', 'VALIDATED'].includes(s) ? 'success' : ['VALIDATION_FAILED', 'SEND_FAILED', 'RECONCILIATION_ERROR', 'REJECTED'].includes(s) ? 'danger' : ['SENT', 'PROPOSED'].includes(s) ? 'info' : toneOf(s));
const REPORT_STATES = ['DRAFT', 'VALIDATED', 'VALIDATION_FAILED', 'APPROVED', 'SEND_FAILED', 'SENT', 'ACCEPTED', 'RECONCILIATION_ERROR'];
function State({ state }) {
    const { t, lang } = useSession();
    return _jsx(StatusBadge, { text: REPORT_STATES.includes(state) ? t(`grs.${state}`) : label(STATE_LABELS, state, lang), tone: stateTone(state) });
}
export function ReportsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const prepare = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ mappingId: '', period: '', orgUnitRef: 'orgunit:national-synthetic', dueAt: '' });
    const reports = usePagedList(`${G}/submissions`);
    const mappings = usePagedList(`${G}/mappings`);
    const submit = async () => {
        const reportId = key.forContent(f);
        const v = await prepare.run(() => api('POST', `${G}/submissions`, { ...f, reportId, dueAt: new Date(f.dueAt).toISOString() }));
        if (v) {
            key.done();
            nav(paths.record('reportsFacility', v.reportId));
        }
    };
    return (_jsxs(Page, { areaKey: "reportsFacility", kind: "workspace", title: t('nav.reportsFacility'), description: t('desc.reportsFacility'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('grTestRoute') }), can('reports.facility.prepare') && (_jsxs(Section, { title: t('grPrepare'), children: [_jsx(Async, { load: mappings, children: (rows) => (_jsxs(Form, { busy: prepare.busy, submitLabel: t('grPrepareDo'), onSubmit: submit, children: [_jsx(Field, { label: t('grMapping'), children: (id) => _jsxs("select", { id: id, value: f.mappingId, onChange: (e) => setF({ ...f, mappingId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.filter((m) => m.state === 'APPROVED').map((m) => _jsxs("option", { value: m.mappingId, children: [m.versionLabel, " \u00B7 ", m.recipientRef] }, m.mappingId))] }) }), _jsx(Field, { label: t('grPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: f.period, onChange: (e) => setF({ ...f, period: e.target.value }), required: true }) }), _jsx(Field, { label: t('grOrgUnit'), children: (id) => _jsx("input", { id: id, value: f.orgUnitRef, onChange: (e) => setF({ ...f, orgUnitRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('grDue'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.dueAt, onChange: (e) => setF({ ...f, dueAt: e.target.value }), required: true }) })] })) }), _jsx(Pager, { list: mappings, count: mappings.data?.length ?? 0 }), prepare.status] })), _jsxs(Section, { title: t('grList'), children: [_jsx(Async, { load: reports, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('grNone') }) : (_jsx(Table, { paged: true, caption: t('grList'), head: [t('grPeriod'), t('grRecipient'), t('grVersionN'), t('grState'), t('actions')], rows: rows.map((r) => [r.period, r.recipientRef, String(r.version), _jsx(State, { state: r.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('reportsFacility', r.reportId), children: t('openRecord') }, r.reportId)]) })) }), _jsx(Pager, { list: reports, count: reports.data?.length ?? 0 })] }), _jsx(MappingSection, { mappings: mappings })] }));
}
function MappingSection({ mappings }) {
    const { t, can } = useSession();
    const propose = useAction();
    const decide = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ versionLabel: '', recipientRef: ROUTES[0], lines: '' });
    const [approval, setApproval] = useState('');
    const submit = async () => {
        const elements = parseLines(f.lines).map(([indicatorKey, elementRef]) => ({ indicatorKey, elementRef }));
        const mappingId = key.forContent(f);
        const v = await propose.run(() => api('POST', `${G}/mappings`, { mappingId, versionLabel: f.versionLabel, recipientRef: f.recipientRef, elements }));
        if (v) {
            key.done();
            mappings.reload();
        }
    };
    const act = async (id, decision) => { const r = await decide.run(() => api('POST', `${G}/mappings/${id}/decision`, { decision, approvalRef: approval })); if (r)
        mappings.reload(); };
    return (_jsxs(Section, { title: t('grMappings'), children: [_jsx("p", { className: "muted", children: t('grMapHelp') }), _jsxs("details", { children: [_jsx("summary", { children: t('grAvailable') }), _jsx("ul", { children: KEYS.map((k) => _jsxs("li", { children: [_jsx("code", { children: k }), ": ", t(`gri.${k}`)] }, k)) })] }), can('reports.facility.mappings.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('grPropose'), onSubmit: submit, children: [_jsx(Field, { label: t('grVersion'), children: (id) => _jsx("input", { id: id, value: f.versionLabel, onChange: (e) => setF({ ...f, versionLabel: e.target.value }), required: true, maxLength: 80 }) }), _jsx(Field, { label: t('grRecipient'), children: (id) => _jsx("select", { id: id, value: f.recipientRef, onChange: (e) => setF({ ...f, recipientRef: e.target.value }), children: ROUTES.map((r) => _jsx("option", { value: r, children: r }, r)) }) }), _jsx(Field, { label: t('grLines'), children: (id) => _jsx("textarea", { id: id, rows: 4, value: f.lines, onChange: (e) => setF({ ...f, lines: e.target.value }), required: true }) })] })), propose.status, can('reports.facility.mappings.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: mappings, children: (rows) => (_jsx(Table, { paged: true, caption: t('grMappings'), head: [t('grVersion'), t('grRecipient'), t('grLines'), t('status'), t('actions')], rows: rows.map((m) => [m.versionLabel, m.recipientRef, String((m.elements ?? []).length), _jsx(State, { state: m.state }, "s"), m.state === 'PROPOSED' && can('reports.facility.mappings.decide')
                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(m.mappingId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(m.mappingId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: mappings, count: mappings.data?.length ?? 0 }), decide.status] }));
}
export function ReportsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const rep = useLoad(() => api('GET', `${G}/submissions/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [current, setCurrent] = useState(null);
    const v = current ?? rep.data;
    const base = `${G}/submissions/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body ?? {})); if (r)
        setCurrent(r); };
    const send = async () => run('dispatch', { attemptId: key.forContent({ id, n: (v?.attempts ?? []).length ?? 0 }) });
    const revise = async () => { const r = await step.run(() => api('POST', `${base}/revision`, { reportId: key.forContent({ id, revise: true }) })); if (r) {
        key.done();
        nav(paths.record('reportsFacility', r.reportId));
    } };
    return (_jsxs(Page, { areaKey: "reportsFacility", kind: "record", title: t('recordTitle', { area: t('nav.reportsFacility') }), recordLabel: v ? `${v.period} v${v.version}` : undefined, children: [_jsx(Async, { load: rep, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.period} · ${t('grVersionN')} ${v.version}`, children: [_jsx(Notice, { kind: "info", role: "note", children: t('grTestRoute') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('grState') }), _jsx("dd", { children: _jsx(State, { state: v.state }) }), _jsx("dt", { children: t('grRecipient') }), _jsx("dd", { children: v.recipientRef }), _jsx("dt", { children: t('grOrgUnit') }), _jsx("dd", { children: v.orgUnitRef }), _jsx("dt", { children: t('grDue') }), _jsx("dd", { children: when(v.dueAt, lang) })] }), v.detail && _jsx("p", { className: "muted", children: v.detail }), v.state === 'SENT' && _jsx(Notice, { kind: "info", role: "status", children: t('grNotAccepted') }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'DRAFT' && can('reports.facility.prepare') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('validation'), children: t('grValidate') }), v.state === 'VALIDATED' && can('reports.facility.review') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('approval'), children: t('grApprove') }), ['APPROVED', 'SEND_FAILED'].includes(v.state) && can('reports.facility.send') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: send, children: t('grSend') }), v.state === 'SENT' && can('reports.facility.send') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('reconciliation'), children: t('grReconcile') }), ['ACCEPTED', 'RECONCILIATION_ERROR', 'VALIDATION_FAILED'].includes(v.state) && can('reports.facility.prepare') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: revise, children: t('grRevise') })] }), step.status] }), _jsx(Section, { title: t('grValues'), children: _jsx(Table, { caption: t('grValues'), head: [t('what'), t('grElement'), t('grValue')], rows: (Array.isArray(v.values) ? v.values : []).map((x) => [t(`gri.${x.indicatorKey}`), x.elementRef, x.value === null ? t('grMissing') : String(x.value)]) }) }), _jsx(Section, { title: t('grAttempts'), children: (v.attempts ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('grNone') }) : (_jsx(Table, { caption: t('grAttempts'), head: [t('grHttp'), t('grReceipt'), t('grImported'), t('grIgnored'), t('grConflicts')], rows: (v.attempts ?? []).map((a) => [String(a.httpStatus), a.receiptRef ?? '—', a.imported === null ? '—' : String(a.imported), a.ignored === null ? '—' : String(a.ignored), a.conflicts === null ? '—' : String(a.conflicts)]) })) })] }))] }));
}
export function ReportsReports() {
    const { t } = useSession();
    const s = useLoad(() => api('GET', `${G}/summary`));
    return (_jsxs(Page, { areaKey: "reportsFacility", kind: "reports", title: t('reportsTitle', { area: t('nav.reportsFacility') }), children: [_jsx(Notice, { kind: "info", role: "note", children: t('grTestRoute') }), _jsx(Async, { load: s, children: (r) => (_jsx(Section, { title: t('grSummary'), children: _jsx(Table, { caption: t('grSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                            [t('grDrafts'), String(r.drafts)], [t('grValidated'), String(r.validated)], [t('grValFailed'), String(r.validationFailed)], [t('grApproved'), String(r.approved)], [t('grSendFailed'), String(r.sendFailed)],
                            [t('grAwaiting'), String(r.awaitingReconciliation)], [t('grAccepted'), String(r.accepted)], [t('grOnTime'), String(r.acceptedOnTime)], [t('grRecErrors'), String(r.reconciliationErrors)]
                        ] }) })) })] }));
}
