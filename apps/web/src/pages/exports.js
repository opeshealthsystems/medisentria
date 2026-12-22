import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const E = '/reports/exports';
const tone = (s) => (s === 'RECONCILED' ? 'success' : ['SENT', 'APPROVED'].includes(s) ? 'info' : ['SEND_FAILED', 'REJECTED'].includes(s) ? 'danger' : 'neutral');
function State({ x }) { const { t } = useSession(); return _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`exps.${x.state}`), tone: tone(x.state) }), x.superseded ? _jsxs(_Fragment, { children: [" ", _jsx(StatusBadge, { text: t('expSuperseded'), tone: "warning" })] }) : null] }); }
export function ExportsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const list = usePagedList(E);
    const create = useAction();
    const [f, setF] = useState({ period: '', recipientRef: 'mock:ok', revision: false });
    const submit = async () => { const exportId = key.forContent(f); const v = await create.run(() => api('POST', E, { exportId, level: 'AGGREGATE', ...f })); if (v) {
        key.done();
        nav(paths.record('reportsExports', v.exportId));
    } };
    return (_jsxs(Page, { areaKey: "reportsExports", kind: "workspace", title: t('nav.reportsExports'), description: t('desc.reportsExports'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('expTestRoute') }), can('reports.exports.create') && (_jsxs(Section, { title: t('expCreate'), children: [_jsx("p", { className: "muted", children: t('expCreateHelp') }), _jsxs(Form, { busy: create.busy, submitLabel: t('expCreateDo'), onSubmit: submit, children: [_jsx(Field, { label: t('expPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: f.period, onChange: (e) => setF({ ...f, period: e.target.value }), required: true }) }), _jsx(Field, { label: t('expRecipient'), children: (id) => _jsx("select", { id: id, value: f.recipientRef, onChange: (e) => setF({ ...f, recipientRef: e.target.value }), children: ['mock:ok', 'mock:fail', 'mock:down'].map((r) => _jsx("option", { value: r, children: r }, r)) }) }), _jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: f.revision, onChange: (e) => setF({ ...f, revision: e.target.checked }) }), " ", t('expRevision')] })] }), create.status] })), _jsxs(Section, { title: t('expList'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('expNone') }) : (_jsx(Table, { paged: true, caption: t('expList'), head: [t('expPeriod'), t('expRecipient'), t('expRev'), t('status'), t('actions')], rows: rows.map((x) => [x.period, x.recipientRef, `r${x.revision}`, _jsx(State, { x: x }, "s"), _jsx(Link, { className: "btn small", to: paths.record('reportsExports', x.exportId), children: t('openRecord') }, x.exportId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function ExportsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const exp = useLoad(() => api('GET', `${E}/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [text, setText] = useState('');
    const v = cur ?? exp.data;
    const base = `${E}/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r) {
        setCur(r);
        key.done();
    } };
    return (_jsxs(Page, { areaKey: "reportsExports", kind: "record", title: t('recordTitle', { area: t('nav.reportsExports') }), recordLabel: v ? `${v.period} r${v.revision}` : undefined, children: [_jsx(Async, { load: exp, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.period} · ${v.recipientRef} · r${v.revision}`, children: [_jsx(Notice, { kind: "info", role: "note", children: t('expTestRoute') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { x: v }) }), _jsx("dt", { children: t('expHash') }), _jsx("dd", { children: _jsx("code", { children: v.definitionHash }) }), _jsx("dt", { children: t('expAttempts') }), _jsx("dd", { children: v.attempts })] }), v.state === 'SENT' && _jsx(Notice, { kind: "info", role: "status", children: t('expSentNote') }), _jsx(Field, { label: t('expReference'), children: (fid) => _jsx("input", { id: fid, value: text, onChange: (e) => setText(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'DRAFT' && !v.superseded && can('reports.exports.decide') && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('decision', { decision: 'APPROVE', approvalRef: text }), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('decision', { decision: 'REJECT', approvalRef: text }), children: t('reject') })] })), ['APPROVED', 'SEND_FAILED'].includes(v.state) && !v.superseded && can('reports.exports.send') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('dispatch', { attemptId: key.forContent({ id, n: v.attempts }) }), children: t('expSend') }), v.state === 'SENT' && can('reports.exports.send') && _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('reconciliation', { receiptRef: text }), children: t('expReconcile') })] }), step.status] }), _jsxs(Section, { title: t('expFigures'), children: [_jsx(Table, { caption: t('expFigures'), head: [t('what'), t('dashValue'), t('dashFreshness')], rows: (v.figures ?? []).map((f) => [t(`gri.${f.key}`), f.status === 'OK' ? String(f.value) : t(`dashs.${f.status}`), t(`dashf.${f.freshness}`)]) }), _jsx("p", { className: "muted", children: t('expFeedsAt', { when: (v.feeds ?? []).map((x) => `${t(`dashsrc.${x.source}`)}: ${x.lastReceived ? when(x.lastReceived, lang) : t('dashNever')}`).join('; ') }) })] })] }))] }));
}
export function ExportsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${E}/report`));
    return (_jsx(Page, { areaKey: "reportsExports", kind: "reports", title: t('reportsTitle', { area: t('nav.reportsExports') }), children: _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('expSummary'), children: _jsx(Table, { caption: t('expSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('exps.DRAFT'), String(x.drafts)], [t('exps.APPROVED'), String(x.approved)], [t('exps.SENT'), String(x.sent)], [t('exps.RECONCILED'), String(x.reconciled)], [t('exps.SEND_FAILED'), String(x.sendFailed)], [t('exps.REJECTED'), String(x.rejected)], [t('expSuperseded'), String(x.supersededRevisions)]] }) })) }) }));
}
