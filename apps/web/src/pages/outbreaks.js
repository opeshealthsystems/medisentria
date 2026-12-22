import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const O = '/surveillance/outbreaks';
const sTone = (s) => (s === 'CONFIRMED' ? 'danger' : s === 'INVESTIGATING' ? 'warning' : s === 'CLOSED' || s === 'RULED_OUT' ? 'success' : 'info');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`obs.${s}`), tone: sTone(s) }); }
function OpenForm({ taken, onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const evs = usePagedList('/surveillance/alerts/evaluations');
    const open = useAction();
    const [f, setF] = useState({ signalRef: '', incidentRef: '', commander: '' });
    const go = async () => { const incidentId = key.forContent(f); const v = await open.run(() => api('POST', `${O}/incidents`, { incidentId, ...f })); if (v) {
        key.done();
        onDone(v.incidentId);
    } };
    return (_jsxs(_Fragment, { children: [_jsx(Async, { load: evs, children: (rows) => {
                    const ready = rows.filter((e) => e.outcome === 'THRESHOLD_EXCEEDED' && e.review === 'INVESTIGATE' && !taken.has(e.evaluationId));
                    return ready.length === 0 ? _jsx("p", { className: "muted", children: t('obNoSignals') }) : (_jsxs(Form, { busy: open.busy, submitLabel: t('obOpenDo'), onSubmit: go, children: [_jsx(Field, { label: t('obSignal'), children: (id) => _jsxs("select", { id: id, value: f.signalRef, onChange: (e) => setF({ ...f, signalRef: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), ready.map((e) => _jsxs("option", { value: e.evaluationId, children: [e.conditionCode, " \u00B7 ", e.asOf] }, e.evaluationId))] }) }), _jsx(Field, { label: t('obRef'), children: (id) => _jsx("input", { id: id, value: f.incidentRef, onChange: (e) => setF({ ...f, incidentRef: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('obCommander'), children: (id) => _jsx("input", { id: id, value: f.commander, onChange: (e) => setF({ ...f, commander: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) })] }));
                } }), _jsx(Pager, { list: evs, count: evs.data?.length ?? 0 })] }));
}
export function OutbreaksWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const list = usePagedList(`${O}/incidents`);
    return (_jsxs(Page, { areaKey: "surveillanceOutbreaks", kind: "workspace", title: t('nav.surveillanceOutbreaks'), description: t('desc.surveillanceOutbreaks'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('obNote') }), _jsx(Async, { load: list, children: (rows) => (_jsxs(_Fragment, { children: [can('surveillance.outbreaks.open') && can('surveillance.alerts.read') && (_jsx(Section, { title: t('obOpenTitle'), children: _jsx(OpenForm, { taken: new Set(rows.map((r) => r.signalRef)), onDone: (id) => nav(paths.record('surveillanceOutbreaks', id)) }) })), _jsx(Section, { title: t('obIncidents'), children: rows.length === 0 ? _jsx("p", { className: "muted", children: t('obNone') }) : (_jsx(Table, { paged: true, caption: t('obIncidents'), head: [t('obRef'), t('obCondition'), t('obStatus'), t('obCommanderIs'), t('actions')], rows: rows.map((x) => [x.incidentRef, x.conditionCode, _jsx(Stage, { s: x.status }, "s"), x.commander, _jsx(Link, { className: "btn small", to: paths.record('surveillanceOutbreaks', x.incidentId), children: t('openRecord') }, x.incidentId)]) })) })] })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 }), _jsx(ProtocolSection, {})] }));
}
function ProtocolSection() {
    const { t, can } = useSession();
    const list = usePagedList(`${O}/protocols`);
    const propose = useAction();
    const decide = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ protocolRef: '', conditionCode: '', title: '', steps: '' });
    const [approval, setApproval] = useState('');
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async () => {
        const protocolId = key.forContent(f);
        const v = await propose.run(() => api('POST', `${O}/protocols`, { ...f, protocolId }));
        if (v) {
            key.done();
            list.reload();
        }
    };
    const act = async (id, decision) => { const r = await decide.run(() => api('POST', `${O}/protocols/${id}/decision`, { decision, approvalRef: approval })); if (r)
        list.reload(); };
    return (_jsxs(Section, { title: t('obProtoTitle'), children: [_jsx("p", { className: "muted", children: t('obProtoHelp') }), can('surveillance.outbreaks.protocols.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('obProtoPropose'), onSubmit: submit, children: [_jsx(Field, { label: t('obProtoRef'), children: (id) => _jsx("input", { id: id, value: f.protocolRef, onChange: set('protocolRef'), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('obCondition'), children: (id) => _jsx("input", { id: id, value: f.conditionCode, onChange: set('conditionCode'), required: true, pattern: "[A-Za-z0-9_.\\-]{1,80}" }) }), _jsx(Field, { label: t('obProtoName'), children: (id) => _jsx("input", { id: id, value: f.title, onChange: set('title'), required: true, maxLength: 200 }) }), _jsx(Field, { label: t('obProtoSteps'), children: (id) => _jsx("textarea", { id: id, value: f.steps, onChange: set('steps'), required: true, maxLength: 4000, rows: 4 }) })] })), propose.status, can('surveillance.outbreaks.protocols.decide') && _jsx(Field, { label: t('obProtoApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: list, children: (rows) => (_jsx(Table, { paged: true, caption: t('obProtoTitle'), head: [t('obProtoRef'), t('obCondition'), t('obProtoVersion'), t('obProtoName'), t('obProtoSteps'), t('obStatus'), t('actions')], rows: rows.map((p) => [p.protocolRef, p.conditionCode, _jsxs("span", { children: [`v${p.version}`, p.inForce ? _jsxs(_Fragment, { children: [" ", _jsx("strong", { children: t('obProtoInForce') })] }) : p.state === 'APPROVED' ? _jsxs("span", { className: "muted", children: [" ", t('obProtoReplaced')] }) : null] }, "v"), p.title, p.steps, _jsx(StatusBadge, { text: t(`obProto${p.state}`), tone: p.state === 'APPROVED' ? 'success' : p.state === 'REJECTED' ? 'danger' : 'warning' }, "s"), p.state === 'PROPOSED' && can('surveillance.outbreaks.protocols.decide')
                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(p.protocolId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(p.protocolId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 }), decide.status] }));
}
export function OutbreaksRecordPage({ id }) {
    const { t, lang, can, subject } = useSession();
    const iid = encodeURIComponent(id ?? '');
    const inc = useLoad(() => api('GET', `${O}/incidents/${iid}`), [id]);
    const step = useAction();
    const taskKey = useRequestKey();
    const transferKey = useRequestKey();
    const [cur, setCur] = useState(null);
    const [caseId, setCaseId] = useState('');
    const [sample, setSample] = useState('');
    const [task, setTask] = useState({ title: '', actionOwner: '', dueAt: '' });
    const [outcome, setOutcome] = useState('');
    const [tr, setTr] = useState({ toCommander: '', reasonCode: '' });
    const [protocol, setProtocol] = useState('');
    const [review, setReview] = useState('');
    const v = cur ?? inc.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${O}/incidents/${iid}/${path}`, body ?? {})); if (r) {
        setCur(r);
        after?.();
    } };
    const live = v && v.status !== 'CLOSED' && v.status !== 'RULED_OUT';
    const manage = can('surveillance.outbreaks.manage');
    return (_jsxs(Page, { areaKey: "surveillanceOutbreaks", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceOutbreaks') }), recordLabel: v ? `${v.incidentRef} ${v.conditionCode}` : undefined, children: [_jsx(Async, { load: inc, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.incidentRef} · ${v.conditionCode}`, children: [v.status === 'CONFIRMED' && _jsx(Notice, { kind: "warning", role: "status", children: t('obs.CONFIRMED') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('obStatus') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('obCommanderIs') }), _jsx("dd", { children: v.commander }), _jsx("dt", { children: t('obOpenedAt') }), _jsx("dd", { children: when(v.createdAt, lang) }), _jsx("dt", { children: t('obProtocol') }), _jsx("dd", { children: v.protocolRef ?? '—' }), _jsx("dt", { children: t('obProtocolVersion') }), _jsx("dd", { children: v.protocolVersion ? `v${v.protocolVersion}` : '—' }), _jsx("dt", { children: t('obReviewIs') }), _jsx("dd", { children: v.reviewRef ?? '—' })] }), manage && v.status === 'OPEN' && _jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => send('investigate'), children: t('obStart') }) }), step.status] }), _jsxs(Section, { title: t('obCases'), children: [(v.caseRefs ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : _jsx("ul", { children: (v.caseRefs ?? []).map((c) => _jsx("li", { children: c.ref }, c.ref)) }), manage && live && (_jsx(Form, { busy: step.busy, submitLabel: t('obLinkCase'), onSubmit: () => send('cases', { episodeId: caseId }, () => setCaseId('')), children: _jsx(Field, { label: t('obCaseId'), children: (fid) => _jsx("input", { id: fid, value: caseId, onChange: (e) => setCaseId(e.target.value), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }) })), _jsx("h3", { children: t('obSamples') }), (v.sampleRefs ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : _jsx("ul", { children: (v.sampleRefs ?? []).map((c) => _jsx("li", { children: c.ref }, c.ref)) }), manage && live && (_jsx(Form, { busy: step.busy, submitLabel: t('obLinkSample'), onSubmit: () => send('samples', { sampleRef: sample }, () => setSample('')), children: _jsx(Field, { label: t('obSampleRef'), children: (fid) => _jsx("input", { id: fid, value: sample, onChange: (e) => setSample(e.target.value), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }) }))] }), _jsxs(Section, { title: t('obTasks'), children: [_jsx(Table, { caption: t('obTasks'), head: [t('obTask'), t('obTaskOwner'), t('obTaskDue'), t('obStatus'), t('actions')], rows: (v.tasks ?? []).map((k) => [k.title, k.actionOwner, when(k.dueAt, lang), _jsx(StatusBadge, { text: k.done ? t('obDone') : k.overdue ? t('obOverdue') : t('obPendingTask'), tone: k.done ? 'success' : k.overdue ? 'danger' : 'info' }, "s"), !k.done && can('surveillance.outbreaks.task') ? _jsx("button", { className: "btn small", disabled: !outcome || step.busy, onClick: () => send(`tasks/${k.taskId}/complete`, { outcomeRef: outcome }), children: t('obComplete') }, "c") : k.outcomeRef ?? '']) }), can('surveillance.outbreaks.task') && (v.tasks ?? []).some((k) => !k.done) && _jsx(Field, { label: t('obOutcomeRef'), children: (fid) => _jsx("input", { id: fid, value: outcome, onChange: (e) => setOutcome(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), manage && live && (_jsxs(Form, { busy: step.busy, submitLabel: t('obAssign'), onSubmit: () => send('tasks', { taskId: taskKey.forContent(task), ...task, dueAt: new Date(task.dueAt).toISOString() }, () => { taskKey.done(); setTask({ title: '', actionOwner: '', dueAt: '' }); }), children: [_jsx(Field, { label: t('obTask'), children: (fid) => _jsx("input", { id: fid, value: task.title, onChange: (e) => setTask({ ...task, title: e.target.value }), required: true, maxLength: 200 }) }), _jsx(Field, { label: t('obTaskOwner'), children: (fid) => _jsx("input", { id: fid, value: task.actionOwner, onChange: (e) => setTask({ ...task, actionOwner: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('obTaskDue'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: task.dueAt, onChange: (e) => setTask({ ...task, dueAt: e.target.value }), required: true }) })] }))] }), live && (manage || v.pendingTransferId) && (_jsx(Section, { title: t('obTransfer'), children: v.pendingTransferId ? (_jsxs(_Fragment, { children: [_jsx(Notice, { kind: "info", role: "status", children: t('obWaiting', { who: v.pendingTransferTo ?? '' }) }), manage && subject === v.pendingTransferTo && _jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => send(`transfers/${v.pendingTransferId}/acknowledge`), children: t('obAck') }) }), manage && subject === v.commander && _jsx("div", { className: "row-actions", children: _jsx(ConfirmButton, { className: "btn small", label: t('obCancelTransfer'), disabled: step.busy, onConfirm: () => send(`transfers/${v.pendingTransferId}/cancel`, { reasonCode: 'withdrawn_by_sender' }) }) })] })) : manage && (_jsxs(Form, { busy: step.busy, submitLabel: t('obTransferDo'), onSubmit: () => send('transfers', { transferId: transferKey.forContent(tr), ...tr }, () => { transferKey.done(); setTr({ toCommander: '', reasonCode: '' }); }), children: [_jsx(Field, { label: t('obToCommander'), children: (fid) => _jsx("input", { id: fid, value: tr.toCommander, onChange: (e) => setTr({ ...tr, toCommander: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('obReason'), children: (fid) => _jsx("input", { id: fid, value: tr.reasonCode, onChange: (e) => setTr({ ...tr, reasonCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) })] })) })), can('surveillance.outbreaks.decide') && v.status === 'INVESTIGATING' && (_jsxs(Section, { title: t('obDecision'), children: [_jsx(Field, { label: t('obProtocolRef'), children: (fid) => _jsx("input", { id: fid, value: protocol, onChange: (e) => setProtocol(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !protocol || step.busy, onClick: () => send('decision', { decision: 'CONFIRM', protocolRef: protocol }), children: t('obConfirm') }), _jsx("button", { className: "btn small", disabled: !protocol || step.busy, onClick: () => send('decision', { decision: 'RULE_OUT', protocolRef: protocol }), children: t('obRuleOut') })] })] })), can('surveillance.outbreaks.decide') && (v.status === 'CONFIRMED' || v.status === 'RULED_OUT') && (_jsxs(Section, { title: t('obClose'), children: [_jsx(Field, { label: t('obReviewRef'), children: (fid) => _jsx("input", { id: fid, value: review, onChange: (e) => setReview(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx("div", { className: "row-actions", children: _jsx(ConfirmButton, { className: "btn small", label: t('obClose'), disabled: !review || step.busy, onConfirm: () => send('close', { reviewRef: review }) }) })] }))] }))] }));
}
export function OutbreaksReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${O}/report`));
    return (_jsx(Page, { areaKey: "surveillanceOutbreaks", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceOutbreaks') }), children: _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('obSummary'), children: _jsx(Table, { caption: t('obSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('obRepOpen'), String(x.openIncidents)], [t('obRepInv'), String(x.investigating)], [t('obRepConf'), String(x.confirmed)], [t('obRepOut'), String(x.ruledOut)], [t('obRepClosed'), String(x.closed)],
                        [t('obRepNoAction'), String(x.noActionYet)], [t('obRepTasks'), String(x.tasks)], [t('obRepDone'), String(x.tasksDone)], [t('obRepOverdue'), String(x.tasksOverdue)], [t('obRepLatency'), `${x.meanHoursToFirstAction} h`]] }) })) }) }));
}
