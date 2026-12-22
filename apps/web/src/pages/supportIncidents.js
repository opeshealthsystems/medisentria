import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
const B = '/support/incidents';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const STATUSES = ['OPENED', 'CLASSIFIED', 'RESOLVED'];
const CATEGORIES = ['GENERAL', 'ACCESS', 'DATA_QUALITY', 'PERFORMANCE', 'INTEGRATION', 'SECURITY'];
const SEVERITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];
const tone = (s) => (s === 'RESOLVED' ? 'success' : s === 'OPENED' ? 'warning' : 'info');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`sups.${s}`), tone: tone(s) }); }
function OpenForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ ticketRef: '', category: 'GENERAL', severity: 'MEDIUM', summary: '', attachmentRef: '', redactionRef: '' });
    const go = async () => {
        const body = { ticketRef: f.ticketRef, category: f.category, severity: f.severity, summary: f.summary, attachmentRef: f.attachmentRef || null, redactionRef: f.redactionRef || null };
        const v = await act.run(() => api('POST', `${B}/cases`, { caseId: key.forContent(body), ...body }));
        if (v) {
            key.done();
            onDone(v.caseId);
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('supOpenDo'), onSubmit: go, children: [_jsx(Field, { label: t('supTicket'), children: (id) => _jsx("input", { id: id, value: f.ticketRef, onChange: (e) => setF({ ...f, ticketRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('supCategory'), children: (id) => _jsx("select", { id: id, value: f.category, onChange: (e) => setF({ ...f, category: e.target.value }), children: CATEGORIES.map((c) => _jsx("option", { value: c, children: t(`supc.${c}`) }, c)) }) }), _jsx(Field, { label: t('supSeverity'), children: (id) => _jsx("select", { id: id, value: f.severity, onChange: (e) => setF({ ...f, severity: e.target.value }), children: SEVERITIES.map((c) => _jsx("option", { value: c, children: t(`supv.${c}`) }, c)) }) }), _jsx(Field, { label: t('supSummary'), hint: t('supSummaryHint'), children: (id) => _jsx("textarea", { id: id, value: f.summary, onChange: (e) => setF({ ...f, summary: e.target.value }), required: true, maxLength: 2000 }) }), _jsx(Field, { label: t('supAttachment'), children: (id) => _jsx("input", { id: id, value: f.attachmentRef, onChange: (e) => setF({ ...f, attachmentRef: e.target.value }), pattern: REF }) }), _jsx(Field, { label: t('supRedaction'), hint: t('supRedactionHint'), children: (id) => _jsx("input", { id: id, value: f.redactionRef, onChange: (e) => setF({ ...f, redactionRef: e.target.value }), pattern: REF, required: !!f.attachmentRef }) }), act.status] }));
}
const FILTERS = { status: oneOf(STATUSES) };
export function SupportIncidentsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const [{ status }, setFilters] = useUrlFilters(FILTERS);
    const setStatus = (v) => setFilters({ status: v });
    const [search, setSearch] = useState('');
    const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(search ? { search } : {}) }).toString();
    const list = usePagedList(`${B}/cases${qs ? `?${qs}` : ''}`);
    return (_jsxs(Page, { areaKey: "supportIncidents", kind: "workspace", title: t('nav.supportIncidents'), description: t('desc.supportIncidents'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('supNote') }), can('support.incidents.open') && _jsx(Section, { title: t('supOpenTitle'), children: _jsx(OpenForm, { onDone: (id) => nav(paths.record('supportIncidents', id)) }) }), _jsxs(Section, { title: t('supList'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('supStatus'), children: (id) => _jsxs("select", { id: id, value: status, onChange: (e) => setStatus(e.target.value), children: [_jsx("option", { value: "", children: t('supAll') }), STATUSES.map((s) => _jsx("option", { value: s, children: t(`sups.${s}`) }, s))] }) }), _jsx(Field, { label: t('supSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: search, onChange: (e) => setSearch(e.target.value), maxLength: 200 }) })] }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('supNone') }) : (_jsx(Table, { paged: true, caption: t('supList'), head: [t('supTicket'), t('supCategory'), t('supSeverity'), t('supStatus'), t('actions')], rows: rows.map((x) => [x.ticketRef, t(`supc.${x.category}`), t(`supv.${x.severity}`), _jsx(Stage, { s: x.status }, "s"), _jsx(Link, { className: "btn small", to: paths.record('supportIncidents', x.caseId), children: t('openRecord') }, x.caseId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function SupportIncidentsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${B}/cases/${rid}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [cls, setCls] = useState({ category: '', severity: '', routeRef: '', responsePlanRef: '' });
    const [acc, setAcc] = useState({ scopeRef: '', minutes: '60', justificationRef: '' });
    const [approvalRef, setApprovalRef] = useState('');
    const [reasonCode, setReasonCode] = useState('');
    const [closureRef, setClosureRef] = useState('');
    const v = cur ?? rec.data;
    const send = async (path, body) => { const r = await step.run(() => api('POST', `${B}/cases/${rid}/${path}`, body)); if (r)
        setCur(r); };
    const handle = can('support.incidents.handle');
    const category = cls.category || v?.category || 'GENERAL';
    const [live, setLive] = useState(null);
    const scope = v?.accessStatus === 'GRANTED' ? v.accessScopeRef : null;
    useEffect(() => {
        setLive(null);
        if (!scope)
            return;
        let on = true;
        api('GET', `${B}/cases/${rid}/access/active?scopeRef=${encodeURIComponent(scope)}`).then((r) => { if (on)
            setLive(r.active); }, () => { if (on)
            setLive(false); });
        return () => { on = false; };
    }, [rid, scope]);
    return (_jsxs(Page, { areaKey: "supportIncidents", kind: "record", title: t('recordTitle', { area: t('nav.supportIncidents') }), recordLabel: v ? v.ticketRef : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.ticketRef, children: [v.category === 'SECURITY' && _jsx(Notice, { kind: "warning", role: "status", children: t('supSecurityNote', { ref: v.responsePlanRef ?? '—' }) }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('supStatus') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('supCategory') }), _jsx("dd", { children: t(`supc.${v.category}`) }), _jsx("dt", { children: t('supSeverity') }), _jsx("dd", { children: t(`supv.${v.severity}`) }), _jsx("dt", { children: t('supSummary') }), _jsx("dd", { children: v.summary }), _jsx("dt", { children: t('supAttachment') }), _jsx("dd", { children: v.attachmentRef ? `${v.attachmentRef} (${v.redactionRef})` : '—' }), _jsx("dt", { children: t('supRoute') }), _jsx("dd", { children: v.routeRef ?? '—' }), _jsx("dt", { children: t('supAccess') }), _jsxs("dd", { children: [t(`supa.${v.accessStatus}`), v.accessScopeRef ? ` · ${v.accessScopeRef}` : '', v.accessExpiresAt ? ` · ${t('supUntil')} ${when(v.accessExpiresAt, lang)}` : ''] }), v.accessStatus === 'GRANTED' && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('supSession') }), _jsx("dd", { children: live === null ? '…' : t(live ? 'supSessionLive' : 'supSessionEnded') })] }), _jsx("dt", { children: t('supClosure') }), _jsx("dd", { children: v.closureRef ?? '—' }), _jsx("dt", { children: t('supOpenedBy') }), _jsx("dd", { children: v.openedBy }), _jsx("dt", { children: t('supCreated') }), _jsx("dd", { children: when(v.createdAt, lang) })] }), step.status] }), handle && v.status !== 'RESOLVED' && (_jsx(Section, { title: t('supClassifyTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('supClassifyDo'), onSubmit: () => send('classify', { category, severity: cls.severity || v.severity, routeRef: cls.routeRef, responsePlanRef: cls.responsePlanRef || null }), children: [_jsx(Field, { label: t('supCategory'), children: (fid) => _jsx("select", { id: fid, value: category, onChange: (e) => setCls({ ...cls, category: e.target.value }), children: CATEGORIES.map((c) => _jsx("option", { value: c, children: t(`supc.${c}`) }, c)) }) }), _jsx(Field, { label: t('supSeverity'), children: (fid) => _jsx("select", { id: fid, value: cls.severity || v.severity, onChange: (e) => setCls({ ...cls, severity: e.target.value }), children: SEVERITIES.map((c) => _jsx("option", { value: c, children: t(`supv.${c}`) }, c)) }) }), _jsx(Field, { label: t('supRoute'), children: (fid) => _jsx("input", { id: fid, value: cls.routeRef, onChange: (e) => setCls({ ...cls, routeRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('supPlan'), hint: t('supPlanHint'), children: (fid) => _jsx("input", { id: fid, value: cls.responsePlanRef, onChange: (e) => setCls({ ...cls, responsePlanRef: e.target.value }), required: category === 'SECURITY', pattern: REF }) })] }) })), handle && v.status === 'CLASSIFIED' && (v.accessStatus === 'NONE' || v.accessStatus === 'REVOKED' || v.accessStatus === 'EXPIRED') && (_jsxs(Section, { title: t('supAccessTitle'), children: [_jsx("p", { className: "muted", children: t('supAccessNote') }), _jsxs(Form, { busy: step.busy, submitLabel: t('supAccessDo'), onSubmit: () => send('access', { scopeRef: acc.scopeRef, minutes: Number(acc.minutes), justificationRef: acc.justificationRef }), children: [_jsx(Field, { label: t('supScope'), children: (fid) => _jsx("input", { id: fid, value: acc.scopeRef, onChange: (e) => setAcc({ ...acc, scopeRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('supMinutes'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 1, max: 480, value: acc.minutes, onChange: (e) => setAcc({ ...acc, minutes: e.target.value }), required: true }) }), _jsx(Field, { label: t('supJustification'), children: (fid) => _jsx("input", { id: fid, value: acc.justificationRef, onChange: (e) => setAcc({ ...acc, justificationRef: e.target.value }), required: true, pattern: REF }) })] })] })), can('support.incidents.access.approve') && v.status === 'CLASSIFIED' && v.accessStatus === 'REQUESTED' && (_jsx(Section, { title: t('supApproveTitle'), children: _jsx(Form, { busy: step.busy, submitLabel: t('supApproveDo'), onSubmit: () => send('access/approve', { approvalRef }), children: _jsx(Field, { label: t('supApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: approvalRef, onChange: (e) => setApprovalRef(e.target.value), required: true, pattern: REF }) }) }) })), can('support.incidents.access.revoke') && (v.accessStatus === 'REQUESTED' || v.accessStatus === 'GRANTED' || v.accessStatus === 'EXPIRED') && (_jsx(Section, { title: t('supRevokeTitle'), children: _jsx(Form, { busy: step.busy, confirm: true, submitLabel: t('supRevokeDo'), onSubmit: () => send('access/revoke', { reasonCode }), children: _jsx(Field, { label: t('supReason'), children: (fid) => _jsx("input", { id: fid, value: reasonCode, onChange: (e) => setReasonCode(e.target.value), required: true, pattern: CODE }) }) }) })), handle && v.status === 'CLASSIFIED' && (_jsxs(Section, { title: t('supResolveTitle'), children: [_jsx("p", { className: "muted", children: t('supResolveNote') }), _jsx(Form, { busy: step.busy, submitLabel: t('supResolveDo'), onSubmit: () => send('resolve', { closureRef }), children: _jsx(Field, { label: t('supClosure'), children: (fid) => _jsx("input", { id: fid, value: closureRef, onChange: (e) => setClosureRef(e.target.value), required: true, pattern: REF }) }) })] })), _jsx(Section, { title: t('supTimeline'), children: (v.timeline ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('supTimeline'), head: [t('what'), t('who'), t('when'), t('supEvidence')], rows: (v.timeline ?? []).map((e) => [t(`supe.${e.type}`), e.actor, when(e.at, lang), [e.scopeRef, e.evidenceRef, e.minutes ? `${e.minutes} min` : null].filter(Boolean).join(' · ') || '—']) })) })] }))] }));
}
export function SupportIncidentsReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${B}/report`));
    return (_jsx(Page, { areaKey: "supportIncidents", kind: "reports", title: t('reportsTitle', { area: t('nav.supportIncidents') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('supSummaryTitle'), children: [_jsxs("p", { className: "muted", children: [t('supWatermark'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : '—', " \u00B7 ", t('supDefinition'), ": ", x.definitionVersion] }), _jsx(Table, { caption: t('supSummaryTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('supRepCases'), String(x.cases)], [t('supRepOpen'), String(x.open)], [t('sups.RESOLVED'), String(x.resolved)],
                                    [t('supRepResponded'), String(x.responded)], [t('supRepWithin'), String(x.withinSla)], [t('supRepBreached'), String(x.breached)],
                                    [t('supRepMean'), x.meanHoursToResponse === null ? t('supNotYet') : `${x.meanHoursToResponse} h`], [t('supRepSecurity'), String(x.securityIncidents)], [t('supRepGrants'), String(x.accessGrants)]] })] }), _jsx(Section, { title: t('supRecurring'), children: (x.recurring ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('supNoRecurring') }) : (_jsx(Table, { caption: t('supRecurring'), head: [t('supCategory'), t('sumCount')], numeric: [1], rows: (x.recurring ?? []).map((c) => [t(`supc.${c.category}`), String(c.cases)]) })) })] })) }) }));
}
