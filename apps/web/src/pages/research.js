import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { useThreshold } from '../components/useThreshold';
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const R = '/analytics/research';
/** The governed aggregate figures a study may ask for. The server holds the authoritative list and refuses anything else. */
const VARIABLES = ['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE_NOTIFICATIONS_ON_TIME', 'SURVEILLANCE_NOTIFICATIONS_OVERDUE', 'MALARIA_CONFIRMED_CASES', 'MALARIA_TESTED', 'MALARIA_TESTED_POSITIVE', 'MALARIA_DEATHS', 'IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'];
const tone = (s) => (['APPROVED', 'RECONCILED'].includes(s) ? 'success' : ['SENT'].includes(s) ? 'info' : ['REJECTED', 'REVOKED', 'EXPIRED', 'SEND_FAILED'].includes(s) ? 'danger' : 'neutral');
function ReqState({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`resstate.${s}`), tone: tone(s) }); }
function OutState({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`resout.${s}`), tone: tone(s) }); }
function EvalState({ x }) { const { t } = useSession(); return _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`reseval.${x.state}`), tone: tone(x.state) }), x.superseded ? _jsxs(_Fragment, { children: [" ", _jsx(StatusBadge, { text: t('resSuperseded'), tone: "warning" })] }) : null] }); }
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
export function ResearchWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const evKey = useRequestKey();
    const list = usePagedList(R);
    const evals = usePagedList(`${R}/evaluations`);
    const create = useAction();
    const createEval = useAction();
    const decideEval = useAction();
    const [f, setF] = useState({ title: '', researchQuestion: '', protocolRef: '', ethicsRef: '', dataUseAgreementRef: '', recipientRef: 'mock:ok', retentionDays: '365', expiresOn: '', variables: [] });
    const [e, setE] = useState({ evaluationKey: '', version: '1', question: '', comparisonStart: '', comparisonEnd: '', indicatorIds: '', findings: '' });
    const [ref, setRef] = useState('');
    const [picked, setPicked] = useState(null);
    const toggle = (v) => setF({ ...f, variables: f.variables.includes(v) ? (f.variables ?? []).filter((x) => x !== v) : [...f.variables, v] });
    const submit = async () => {
        const body = { ...f, retentionDays: Number(f.retentionDays) };
        const requestId = key.forContent(body);
        const v = await create.run(() => api('POST', R, { requestId, ...body }));
        if (v) {
            key.done();
            nav(paths.record('analyticsResearch', v.requestId));
        }
    };
    const submitEval = async () => {
        const body = { ...e, version: Number(e.version), indicatorIds: e.indicatorIds.split(/[\s,]+/).filter(Boolean) };
        const evaluationId = evKey.forContent(body);
        const v = await createEval.run(() => api('POST', `${R}/evaluations`, { evaluationId, ...body }));
        if (v) {
            evKey.done();
            setPicked(v);
            evals.reload();
        }
    };
    const decide = async (decision) => {
        if (!picked)
            return;
        const r = await decideEval.run(() => api('POST', `${R}/evaluations/${picked.evaluationId}/decision`, { decision, approvalRef: ref }));
        if (r) {
            setPicked(r);
            evals.reload();
        }
    };
    return (_jsxs(Page, { areaKey: "analyticsResearch", kind: "workspace", title: t('nav.analyticsResearch'), description: t('desc.analyticsResearch'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('resAggregateOnly') }), can('analytics.research.propose') && (_jsxs(Section, { title: t('resCreate'), children: [_jsx("p", { className: "muted", children: t('resCreateHelp') }), _jsxs(Form, { busy: create.busy, submitLabel: t('resCreateDo'), onSubmit: submit, children: [_jsx(Field, { label: t('resTitle'), children: (id) => _jsx("input", { id: id, value: f.title, maxLength: 200, onChange: (ev) => setF({ ...f, title: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resQuestion'), children: (id) => _jsx("textarea", { id: id, value: f.researchQuestion, maxLength: 1000, onChange: (ev) => setF({ ...f, researchQuestion: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resProtocol'), children: (id) => _jsx("input", { id: id, value: f.protocolRef, pattern: REF, onChange: (ev) => setF({ ...f, protocolRef: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEthics'), children: (id) => _jsx("input", { id: id, value: f.ethicsRef, pattern: REF, onChange: (ev) => setF({ ...f, ethicsRef: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resDua'), children: (id) => _jsx("input", { id: id, value: f.dataUseAgreementRef, pattern: REF, onChange: (ev) => setF({ ...f, dataUseAgreementRef: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resRecipient'), hint: t('resRecipientHint'), children: (id) => _jsx("select", { id: id, value: f.recipientRef, onChange: (ev) => setF({ ...f, recipientRef: ev.target.value }), children: ['mock:ok', 'mock:fail', 'mock:down'].map((r) => _jsx("option", { value: r, children: r }, r)) }) }), _jsx(Field, { label: t('resRetention'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 3650, value: f.retentionDays, onChange: (ev) => setF({ ...f, retentionDays: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resExpires'), children: (id) => _jsx("input", { id: id, type: "date", value: f.expiresOn, onChange: (ev) => setF({ ...f, expiresOn: ev.target.value }), required: true }) }), _jsxs("fieldset", { children: [_jsx("legend", { children: t('resVariables') }), _jsx("p", { className: "muted", children: t('resVariablesHint') }), VARIABLES.map((v) => _jsx("div", { children: _jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: f.variables.includes(v), onChange: () => toggle(v) }), " ", t(`gri.${v}`)] }) }, v))] })] }), create.status] })), _jsxs(Section, { title: t('resList'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('resNone') }) : (_jsx(Table, { paged: true, caption: t('resList'), head: [t('resTitle'), t('resRecipient'), t('resExpires'), t('status'), t('actions')], rows: rows.map((x) => [x.title, x.recipientRef, x.expiresOn, _jsx(ReqState, { s: x.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('analyticsResearch', x.requestId), children: t('openRecord') }, x.requestId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] }), _jsxs(Section, { title: t('resEvaluations'), children: [_jsx("p", { className: "muted", children: t('resEvaluationsHelp') }), _jsx(Async, { load: evals, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('resEvalNone') }) : (_jsx(Table, { paged: true, caption: t('resEvaluations'), head: [t('resEvalKey'), t('resEvalVersion'), t('resEvalPeriod'), t('status'), t('actions')], rows: rows.map((x) => [x.evaluationKey, String(x.version), `${x.comparisonStart} – ${x.comparisonEnd}`, _jsx(EvalState, { x: x }, "s"), _jsx("button", { className: "btn small", onClick: () => setPicked(x), children: t('resShow') }, x.evaluationId)]) })) }), _jsx(Pager, { list: evals, count: evals.data?.length ?? 0 }), picked && (_jsxs("div", { role: "region", "aria-label": t('resEvalDetail'), children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('resEvalKey') }), _jsxs("dd", { children: [picked.evaluationKey, " \u00B7 ", t('resEvalVersion'), " ", picked.version] }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(EvalState, { x: picked }) }), _jsx("dt", { children: t('resEvalQuestion') }), _jsx("dd", { children: picked.question }), _jsx("dt", { children: t('resEvalPeriod') }), _jsxs("dd", { children: [picked.comparisonStart, " \u2013 ", picked.comparisonEnd] }), _jsx("dt", { children: t('resEvalIndicators') }), _jsx("dd", { children: (picked.indicators ?? []).map((i) => `${i.name} (v${i.version})`).join('; ') }), _jsx("dt", { children: t('resEvalFindings') }), _jsx("dd", { children: picked.findings }), _jsx("dt", { children: t('resProposedBy') }), _jsx("dd", { children: picked.createdBy }), picked.decidedBy && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('resDecidedBy') }), _jsx("dd", { children: picked.decidedBy })] })] }), picked.state === 'PROPOSED' && can('analytics.research.decide') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('resReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (ev) => setRef(ev.target.value), pattern: REF }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [_jsx("button", { className: "btn small", disabled: !ref || decideEval.busy, onClick: () => decide('APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !ref || decideEval.busy, onClick: () => decide('REJECT'), children: t('reject') })] })] })), decideEval.status] }))] }), can('analytics.research.propose') && (_jsxs(Section, { title: t('resEvalCreate'), children: [_jsx("p", { className: "muted", children: t('resEvalCreateHelp') }), _jsxs(Form, { busy: createEval.busy, submitLabel: t('resEvalDo'), onSubmit: submitEval, children: [_jsx(Field, { label: t('resEvalKey'), hint: t('resEvalKeyHint'), children: (id) => _jsx("input", { id: id, value: e.evaluationKey, pattern: "[a-z][a-z0-9_\\-]{1,59}", onChange: (ev) => setE({ ...e, evaluationKey: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEvalVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: e.version, onChange: (ev) => setE({ ...e, version: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEvalQuestion'), children: (id) => _jsx("textarea", { id: id, value: e.question, maxLength: 1000, onChange: (ev) => setE({ ...e, question: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEvalStart'), children: (id) => _jsx("input", { id: id, type: "month", value: e.comparisonStart, onChange: (ev) => setE({ ...e, comparisonStart: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEvalEnd'), children: (id) => _jsx("input", { id: id, type: "month", value: e.comparisonEnd, onChange: (ev) => setE({ ...e, comparisonEnd: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEvalIndicators'), hint: t('resEvalIndicatorsHint'), children: (id) => _jsx("textarea", { id: id, value: e.indicatorIds, onChange: (ev) => setE({ ...e, indicatorIds: ev.target.value }), required: true }) }), _jsx(Field, { label: t('resEvalFindings'), children: (id) => _jsx("textarea", { id: id, rows: 5, value: e.findings, maxLength: 4000, onChange: (ev) => setE({ ...e, findings: ev.target.value }), required: true }) })] }), createEval.status] }))] }));
}
export function ResearchRecordPage({ id }) {
    const threshold = useThreshold();
    const { t, lang, can } = useSession();
    const base = `${R}/${encodeURIComponent(id ?? '')}`;
    const req = useLoad(() => api('GET', base), [id]);
    const step = useAction();
    const outAct = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [out, setOut] = useState(null);
    const [ref, setRef] = useState('');
    const [o, setO] = useState({ period: '', variables: [] });
    const v = cur ?? req.data;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    const reload = async () => { const r = await api('GET', base); setCur(r); };
    const show = async (outputId) => { const r = await outAct.run(() => api('GET', `${R}/outputs/${outputId}`)); if (r)
        setOut(r); };
    const act = async (path, body) => { if (!out)
        return; const r = await outAct.run(() => api('POST', `${R}/outputs/${out.outputId}/${path}`, body)); if (r) {
        setOut(r);
        key.done();
        reload();
    } };
    const prepare = async () => {
        const body = { level: 'AGGREGATE', period: o.period, variables: o.variables };
        const outputId = key.forContent({ id, ...body });
        const r = await outAct.run(() => api('POST', `${base}/outputs`, { outputId, ...body }));
        if (r) {
            key.done();
            setOut(r);
            reload();
        }
    };
    const toggle = (x) => setO({ ...o, variables: o.variables.includes(x) ? (o.variables ?? []).filter((y) => y !== x) : [...o.variables, x] });
    return (_jsxs(Page, { areaKey: "analyticsResearch", kind: "record", title: t('recordTitle', { area: t('nav.analyticsResearch') }), recordLabel: v ? v.title : undefined, children: [_jsx(Async, { load: req, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.title, children: [_jsx(Notice, { kind: "info", role: "note", children: t('resAggregateOnly') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(ReqState, { s: v.state }) }), _jsx("dt", { children: t('resQuestion') }), _jsx("dd", { children: v.researchQuestion }), _jsx("dt", { children: t('resProtocol') }), _jsx("dd", { children: v.protocolRef }), _jsx("dt", { children: t('resEthics') }), _jsx("dd", { children: v.ethicsRef }), _jsx("dt", { children: t('resDua') }), _jsx("dd", { children: v.dataUseAgreementRef }), _jsx("dt", { children: t('resRecipient') }), _jsx("dd", { children: v.recipientRef }), _jsx("dt", { children: t('resVariables') }), _jsx("dd", { children: (v.variables ?? []).map((x) => t(`gri.${x}`)).join('; ') }), _jsx("dt", { children: t('resRetention') }), _jsx("dd", { children: v.retentionDays }), _jsx("dt", { children: t('resExpires') }), _jsx("dd", { children: v.expiresOn }), _jsx("dt", { children: t('resProposedBy') }), _jsxs("dd", { children: [v.proposedBy, " \u00B7 ", when(v.proposedAt, lang)] }), v.decidedBy && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('resDecidedBy') }), _jsx("dd", { children: v.decidedBy })] }), _jsx("dt", { children: t('resHash') }), _jsx("dd", { children: _jsx("code", { children: v.contentHash }) })] }), ['PROPOSED', 'APPROVED'].includes(v.state) && can('analytics.research.decide') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('resReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (ev) => setRef(ev.target.value), pattern: REF }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'PROPOSED' && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('decision', { decision: 'APPROVE', approvalRef: ref }), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('decision', { decision: 'REJECT', approvalRef: ref }), children: t('reject') })] })), v.state === 'APPROVED' && _jsx(ConfirmButton, { label: t('resRevoke'), disabled: !ref || step.busy, onConfirm: () => run('revocation', { approvalRef: ref }) })] })] })), step.status] }), _jsxs(Section, { title: t('resOutputs'), children: [(v.outputs ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('resOutputsNone') }) : (_jsx(Table, { caption: t('resOutputs'), head: [t('resPeriod'), t('status'), t('actions')], rows: (v.outputs ?? []).map((x) => [x.period, _jsx(OutState, { s: x.state }, "s"), _jsx("button", { className: "btn small", onClick: () => show(x.outputId), children: t('resShow') }, x.outputId)]) })), v.state === 'APPROVED' && can('analytics.research.propose') && (_jsxs(Form, { busy: outAct.busy, submitLabel: t('resOutputDo'), onSubmit: prepare, children: [_jsx("p", { className: "muted", children: t('resOutputHelp') }), _jsx(Field, { label: t('resPeriod'), children: (fid) => _jsx("input", { id: fid, type: "month", value: o.period, onChange: (ev) => setO({ ...o, period: ev.target.value }), required: true }) }), _jsxs("fieldset", { children: [_jsx("legend", { children: t('resVariables') }), (v.variables ?? []).map((x) => _jsx("div", { children: _jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: o.variables.includes(x), onChange: () => toggle(x) }), " ", t(`gri.${x}`)] }) }, x))] })] })), outAct.status] }), out && (_jsxs(Section, { title: `${t('resOutput')} · ${out.period}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(OutState, { s: out.state }) }), _jsx("dt", { children: t('resHash') }), _jsx("dd", { children: _jsx("code", { children: out.definitionHash }) }), _jsx("dt", { children: t('resAttempts') }), _jsx("dd", { children: out.attempts })] }), out.state === 'SENT' && _jsx(Notice, { kind: "info", role: "status", children: t('resSentNote') }), (out.figures ?? []).some((x) => x.status === 'SUPPRESSED') && _jsx(Notice, { kind: "info", role: "note", children: t('resSuppressedNote', { n: threshold ?? '…' }) }), (out.figures ?? []).some((x) => x.status === 'NOT_CONFIGURED') && _jsx(Notice, { kind: "info", role: "note", children: t('resMissingNote') }), _jsx(Table, { caption: t('resFigures'), head: [t('what'), t('dashValue')], rows: (out.figures ?? []).map((x) => [t(`gri.${x.variable}`), x.status === 'OK' ? String(x.value) : t(`dashs.${x.status}`)]) }), _jsx("p", { className: "muted", children: t('resFeedsAt', { when: (out.feeds ?? []).map((x) => `${t(`dashsrc.${x.source}`)}: ${x.lastReceived ? when(x.lastReceived, lang) : t('dashNever')}`).join('; ') }) }), _jsx(Field, { label: t('resReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (ev) => setRef(ev.target.value), pattern: REF }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [out.state === 'DRAFT' && can('analytics.research.decide') && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !ref || outAct.busy, onClick: () => act('decision', { decision: 'APPROVE', approvalRef: ref }), children: t('resApproveOutput') }), _jsx("button", { className: "btn small", disabled: !ref || outAct.busy, onClick: () => act('decision', { decision: 'REJECT', approvalRef: ref }), children: t('reject') })] })), ['APPROVED', 'SEND_FAILED'].includes(out.state) && can('analytics.research.release') && _jsx("button", { className: "btn small", disabled: outAct.busy, onClick: () => act('dispatch', { attemptId: key.forContent({ id: out.outputId, n: out.attempts }) }), children: t('resSend') }), out.state === 'SENT' && can('analytics.research.release') && _jsx("button", { className: "btn small", disabled: !ref || outAct.busy, onClick: () => act('reconciliation', { receiptRef: ref }), children: t('resReconcile') })] })] }))] }))] }));
}
export function ResearchReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${R}/report`));
    const rows = (m, prefix) => Object.entries(m ?? {}).map(([k, n]) => [t(`${prefix}.${k}`), String(n)]);
    return (_jsx(Page, { areaKey: "analyticsResearch", kind: "reports", title: t('reportsTitle', { area: t('nav.analyticsResearch') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('resSummary'), children: [_jsx(Table, { caption: t('resSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [...rows(x.requestsByState, 'resstate'), ...rows(x.outputsByState, 'resout'), ...rows(x.evaluationsByState, 'reseval'), [t('resFiguresSuppressed'), String(x.figuresSuppressed)], [t('resFiguresMissing'), String(x.figuresNotConfigured)]] }), _jsx("p", { className: "muted", children: t('resSuppressedNote', { n: x.smallCountThreshold }) })] }), _jsx(Section, { title: t('resStudies'), children: (x.approvedStudies ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('resNone') }) : (_jsx(Table, { caption: t('resStudies'), head: [t('resTitle'), t('resRecipient'), t('resExpires'), t('status'), t('resReleased'), t('resPending'), t('actions')], rows: (x.approvedStudies ?? []).map((s) => [s.title, s.recipientRef, s.expiresOn, _jsx(ReqState, { s: s.state }, "s"), String(s.outputsReleased), String(s.outputsPending), _jsx(Link, { className: "btn small", to: paths.record('analyticsResearch', s.requestId), children: t('openRecord') }, s.requestId)]) })) }), _jsx(Section, { title: t('resExpiringSoon'), children: (x.expiringWithin30Days ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('resNoneListed') }) : (_jsx(Table, { caption: t('resExpiringSoon'), head: [t('resTitle'), t('resExpires'), t('actions')], rows: (x.expiringWithin30Days ?? []).map((s) => [s.title, s.expiresOn, _jsx(Link, { className: "btn small", to: paths.record('analyticsResearch', s.requestId), children: t('openRecord') }, s.requestId)]) })) })] })) }) }));
}
