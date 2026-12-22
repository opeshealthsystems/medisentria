import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { label, parseLines, ROLE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const W = '/administration/workflows';
const tone = (s) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info');
export function FlowsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const defs = usePagedList(can('administration.workflows.definitions.read') ? `${W}/definitions` : null);
    const insts = usePagedList(`${W}/instances`);
    const propose = useAction();
    const decide = useAction();
    const start = useAction();
    const sim = useAction();
    const [df, setDf] = useState({ workflowKey: '', version: '1', states: '', transitions: '' });
    const [approval, setApproval] = useState('');
    const [sf, setSf] = useState({ defId: '', subjectRef: '' });
    const [pf, setPf] = useState({ defId: '', path: '' });
    const [result, setResult] = useState(null);
    const doPropose = async () => {
        const states = parseLines(df.states).map(([k, kind, h]) => ({ key: k, kind, timeoutHours: h ? Number(h) : null }));
        const transitions = parseLines(df.transitions).map(([from, to, role]) => ({ from, to, role }));
        const defId = key.forContent(df);
        const v = await propose.run(() => api('POST', `${W}/definitions`, { defId, workflowKey: df.workflowKey, version: Number(df.version), states, transitions }));
        if (v) {
            key.done();
            defs.reload();
        }
    };
    const doDecide = async (id, decision) => { const v = await decide.run(() => api('POST', `${W}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (v)
        defs.reload(); };
    const doStart = async () => { const instanceId = key.forContent(sf); const v = await start.run(() => api('POST', `${W}/instances`, { instanceId, ...sf })); if (v) {
        key.done();
        nav(paths.record('workflows', v.instanceId));
    } };
    const doSim = async () => { const r = await sim.run(() => api('POST', `${W}/definitions/${pf.defId}/simulation`, { path: pf.path.split(',').map((x) => x.trim()).filter(Boolean) })); if (r)
        setResult(r.valid ? t('wfPathOk') : t('wfPathBad', { n: String(r.firstInvalidStep + 1) })); };
    return (_jsxs(Page, { areaKey: "workflows", kind: "workspace", title: t('nav.workflows'), description: t('desc.workflows'), children: [can('administration.workflows.design') && (_jsxs(Section, { title: t('wfDesign'), children: [_jsx("p", { className: "muted", children: t('wfDesignHelp') }), _jsxs(Form, { busy: propose.busy, submitLabel: t('wfProposeDo'), onSubmit: doPropose, children: [_jsx(Field, { label: t('wfKey'), children: (id) => _jsx("input", { id: id, value: df.workflowKey, onChange: (e) => setDf({ ...df, workflowKey: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('wfVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: df.version, onChange: (e) => setDf({ ...df, version: e.target.value }), required: true }) }), _jsx(Field, { label: t('wfStates'), children: (id) => _jsx("textarea", { id: id, rows: 4, value: df.states, onChange: (e) => setDf({ ...df, states: e.target.value }), required: true }) }), _jsx(Field, { label: t('wfTransitions'), children: (id) => _jsx("textarea", { id: id, rows: 4, value: df.transitions, onChange: (e) => setDf({ ...df, transitions: e.target.value }), required: true }) })] }), propose.status] })), _jsxs(Section, { title: t('wfDefinitions'), children: [can('administration.workflows.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: defs, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('wfNone') }) : (_jsx(Table, { caption: t('wfDefinitions'), head: [t('wfKey'), t('wfStates'), t('wfTransitions'), t('status'), t('actions')], rows: rows.map((d) => [`${d.workflowKey} v${d.version}`, (d.states ?? []).map((s) => s.key).join(' → '), (d.transitions ?? []).map((x) => `${x.from}→${x.to} (${label(ROLE_LABELS, x.role, 'en')})`).join('; '), _jsx(StatusBadge, { text: t(`wfs.${d.state}`), tone: tone(d.state) }, "s"), d.state === 'PROPOSED' && can('administration.workflows.decide') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(d.defId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(d.defId, 'REJECT'), children: t('reject') })] }, "a") : '']), paged: true })) }), _jsx(Pager, { list: defs, count: defs.data?.length ?? 0 }), decide.status] }), _jsx(Async, { load: defs, children: (rows) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('wfDryRun'), children: [_jsxs(Form, { busy: sim.busy, submitLabel: t('wfDryRunDo'), onSubmit: doSim, children: [_jsx(Field, { label: t('wfDefinition'), children: (id) => _jsxs("select", { id: id, value: pf.defId, onChange: (e) => setPf({ ...pf, defId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((d) => _jsxs("option", { value: d.defId, children: [d.workflowKey, " v", d.version] }, d.defId))] }) }), _jsx(Field, { label: t('wfPath'), children: (id) => _jsx("input", { id: id, value: pf.path, onChange: (e) => setPf({ ...pf, path: e.target.value }), required: true }) })] }), result && _jsx("p", { role: "status", children: result }), sim.status] }), can('administration.workflows.start') && (_jsxs(Section, { title: t('wfStart'), children: [_jsxs(Form, { busy: start.busy, submitLabel: t('wfStartDo'), onSubmit: doStart, children: [_jsx(Field, { label: t('wfApprovedDef'), children: (id) => _jsxs("select", { id: id, value: sf.defId, onChange: (e) => setSf({ ...sf, defId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.filter((d) => d.state === 'APPROVED').map((d) => _jsxs("option", { value: d.defId, children: [d.workflowKey, " v", d.version] }, d.defId))] }) }), _jsx(Field, { label: t('wfSubject'), children: (id) => _jsx("input", { id: id, value: sf.subjectRef, onChange: (e) => setSf({ ...sf, subjectRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] }), start.status] }))] })) }), _jsxs(Section, { title: t('wfInstances'), children: [_jsx(Async, { load: insts, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('wfNone') }) : (_jsx(Table, { caption: t('wfInstances'), head: [t('wfSubject'), t('wfKey'), t('wfCurrent'), t('actions')], rows: rows.map((i) => [i.subjectRef, `${i.workflowKey} v${i.version}`, i.current, _jsx(Link, { className: "btn small", to: paths.record('workflows', i.instanceId), children: t('openRecord') }, i.instanceId)]), paged: true })) }), _jsx(Pager, { list: insts, count: insts.data?.length ?? 0 })] })] }));
}
export function FlowsRecordPage({ id }) {
    const { t, lang } = useSession();
    const inst = useLoad(() => api('GET', `${W}/instances/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const v = cur ?? inst.data;
    const go = async (to) => { const r = await step.run(() => api('POST', `${W}/instances/${encodeURIComponent(id ?? '')}/transitions`, { toState: to })); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "workflows", kind: "record", title: t('recordTitle', { area: t('nav.workflows') }), recordLabel: v?.subjectRef, children: [_jsx(Async, { load: inst, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.subjectRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('wfKey') }), _jsxs("dd", { children: [v.workflowKey, " v", v.version] }), _jsx("dt", { children: t('wfCurrent') }), _jsx("dd", { children: _jsx(StatusBadge, { text: v.current, tone: v.terminal ? 'success' : 'info' }) })] }), _jsx("p", { className: "muted", children: t('wfPinned') }), v.terminal ? _jsx(Notice, { kind: "info", role: "status", children: t('wfFinished') }) : (_jsx("div", { className: "row-actions", "aria-live": "polite", children: (v.next ?? []).map((x) => _jsxs("button", { className: "btn small", disabled: step.busy, onClick: () => go(x.to), children: [x.to, " (", label(ROLE_LABELS, x.role, lang), ")"] }, x.to)) })), step.status] }), _jsx(Section, { title: t('wfHistory'), children: _jsx(Table, { caption: t('wfHistory'), head: [t('wfFrom'), t('wfTo'), t('wfBy'), t('ntWhen')], rows: (v.history ?? []).map((h) => [h.fromState ?? '—', h.toState, h.actor, when(h.at, lang)]) }) })] }))] }));
}
export function FlowsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${W}/report`));
    return (_jsx(Page, { areaKey: "workflows", kind: "reports", title: t('reportsTitle', { area: t('nav.workflows') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('wfSummary'), children: _jsx(Table, { caption: t('wfSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('wfRunning'), String(x.running)], [t('wfFinished'), String(x.finished)], [t('wfStuckCount'), String((x.stuck ?? []).length)]] }) }), _jsx(Section, { title: t('wfStuck'), children: (x.stuck ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('wfNone') }) : (_jsx(Table, { caption: t('wfStuck'), head: [t('wfSubject'), t('wfKey'), t('wfCurrent'), t('wfHours'), t('actions')], rows: (x.stuck ?? []).map((s) => [s.subjectRef, s.workflowKey, s.state, `${s.hoursInState} / ${s.timeoutHours}`, _jsx(Link, { className: "btn small", to: paths.record('workflows', s.instanceId), children: t('openRecord') }, s.instanceId)]) })) })] })) }) }));
}
