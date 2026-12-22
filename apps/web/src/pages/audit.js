import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import './pageWidgets.css';
import { useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, apiText } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { actionText, reasonText } from '../codes';
import { paths } from '../routes';
import { label, PURPOSE_LABELS } from '../labels';
import { useSession } from '../session';
const REFRE = '[A-Za-z0-9_.:/#\\-]{1,200}';
/** Date inputs (YYYY-MM-DD, end inclusive) to the server's half-open UTC instant period, or null when incomplete or reversed. */
export function periodFromDates(from, to) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to))
        return null;
    const start = new Date(`${from}T00:00:00Z`), end = new Date(`${to}T00:00:00Z`);
    if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime()))
        return null;
    end.setUTCDate(end.getUTCDate() + 1);
    return end > start ? { start: start.toISOString(), end: end.toISOString() } : null;
}
/** Download path for apiText, which prefixes only /api/v1: the controller lives under /api/v1/foundation/audit. */
export function exportDownloadPath(exportId) { return `/foundation/audit/exports/${encodeURIComponent(exportId)}/download`; }
/** Which actions the page offers for an export; the server still checks each one (role, step-up, requester never approves). */
export function exportActions(e, me, canDecide) {
    if (e.state === 'APPROVED')
        return ['download'];
    if (e.state === 'REQUESTED' && canDecide && e.requestedBy !== me)
        return ['decide'];
    return [];
}
export const EMPTY_FILTER = { from: '', to: '', actor: '', action: '', resourceType: '', decision: '' };
/** Query string for the newest-first register; the server applies every filter before its page cap. Null when the period is half-filled or reversed. */
export function registerQuery(f, beforeSeq, limit = 50) {
    const q = new URLSearchParams();
    if (f.from || f.to) {
        const p = periodFromDates(f.from, f.to);
        if (!p)
            return null;
        q.set('from', p.start);
        q.set('to', p.end);
    }
    for (const k of ['actor', 'action', 'resourceType', 'decision'])
        if (f[k].trim())
            q.set(k, f[k].trim());
    if (beforeSeq !== null)
        q.set('beforeSeq', String(beforeSeq));
    q.set('limit', String(limit));
    return `/audit/register?${q.toString()}`;
}
/** Tolerate an empty or malformed response (e.g. [] or no body): treat it as an empty page rather than crash. */
export function asRegisterPage(x) {
    const o = x && typeof x === 'object' && !Array.isArray(x) ? x : {};
    return { items: Array.isArray(o.items) ? o.items : Array.isArray(x) ? x : [], nextBeforeSeq: typeof o.nextBeforeSeq === 'number' ? o.nextBeforeSeq : null };
}
/** Append an older page only if it was requested for the filter still applied; a response for an earlier filter is dropped. */
export function appendPage(prev, requestKey, currentKey, page) {
    if (requestKey !== currentKey)
        return prev;
    const base = prev && prev.key === currentKey ? prev.items : [];
    return { key: currentKey, items: [...base, ...(page.items ?? [])], next: page.nextBeforeSeq };
}
export function AuditWorkspace() {
    const { t, lang } = useSession();
    const [draft, setDraft] = useState(EMPTY_FILTER);
    const [applied, setApplied] = useState(EMPTY_FILTER);
    const first = useLoad(() => api('GET', registerQuery(applied, null) ?? registerQuery(EMPTY_FILTER, null)).then((x) => asRegisterPage(x)), [applied]);
    const [more, setMore] = useState(null);
    const appliedKey = registerQuery(applied, null) ?? '';
    const keyRef = useRef(appliedKey);
    keyRef.current = appliedKey;
    const page = useAction();
    const verify = useAction();
    const [result, setResult] = useState(null);
    const set = (k) => (e) => setDraft((d) => ({ ...d, [k]: e.target.value }));
    const cur = more && more.key === appliedKey ? more : null;
    const next = cur ? cur.next : first.data?.nextBeforeSeq ?? null;
    return (_jsxs(Page, { areaKey: "auditTrail", kind: "workspace", title: t('nav.auditTrail'), description: t('desc.auditTrail'), children: [_jsxs(Section, { title: t('verify'), children: [_jsx("button", { className: "btn primary", disabled: verify.busy, onClick: async () => { const v = await verify.run(() => api('GET', '/audit/verification')); if (v)
                            setResult(v); }, children: t('verify') }), verify.status, result && _jsx("p", { role: "status", className: "audit-verdict", children: _jsx(StatusBadge, { tone: result.valid ? 'success' : 'danger', text: `${result.valid ? t('intact') : t('broken', { seq: result.brokenAtSeq ?? '?' })} ${t('checked', { n: result.verifiedCount })}` }) })] }), _jsx(Section, { title: t('auFilter'), children: _jsxs(FilterBar, { onSubmit: (e) => { e.preventDefault(); if (registerQuery(draft, null) === null)
                        return; setMore(null); setApplied({ ...draft }); }, children: [_jsx(Field, { label: t('auFrom'), children: (fid) => _jsx("input", { id: fid, type: "date", value: draft.from, onChange: set('from'), required: !!draft.to }) }), _jsx(Field, { label: t('auTo'), children: (fid) => _jsx("input", { id: fid, type: "date", value: draft.to, onChange: set('to'), required: !!draft.from }) }), _jsx(Field, { label: t('auActor'), children: (fid) => _jsx("input", { id: fid, value: draft.actor, onChange: set('actor'), pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('auAction'), children: (fid) => _jsx("input", { id: fid, value: draft.action, onChange: set('action'), pattern: "[A-Za-z0-9_.:\\-]{1,100}" }) }), _jsx(Field, { label: t('auScope'), children: (fid) => _jsx("input", { id: fid, value: draft.resourceType, onChange: set('resourceType'), pattern: "[A-Za-z0-9_.:\\-]{1,100}" }) }), _jsx(Field, { label: t('auDecision'), children: (fid) => _jsxs("select", { id: fid, value: draft.decision, onChange: set('decision'), children: [_jsx("option", { value: "", children: t('auAny') }), _jsx("option", { value: "ALLOW", children: t('allowed') }), _jsx("option", { value: "DENY", children: t('denied') })] }) }), _jsx("button", { type: "submit", className: "btn", disabled: first.loading, children: t('auApply') })] }) }), _jsx(Section, { title: t('events'), children: _jsx(Async, { load: first, children: (loaded) => {
                        const list = [...(loaded.items ?? []), ...(cur?.items ?? [])];
                        return (_jsxs(_Fragment, { children: [list.length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('events'), head: [t('when'), t('who'), t('what'), t('result'), t('actions')], rows: list.map((e) => [when(e.occurredAt, lang), e.actor, actionText(e.action, lang), e.decision === 'DENY' ? `${t('denied')}: ${reasonText(e.reasonCode, lang)}` : t('allowed'), _jsx(Link, { className: "btn small", to: paths.record('auditTrail', e.seq), children: t('openRecord') }, e.seq)]) })), next !== null && _jsx("button", { className: "btn", disabled: page.busy, onClick: async () => {
                                        const requestKey = appliedKey;
                                        const r = await page.run(() => api('GET', registerQuery(applied, next)).then((x) => asRegisterPage(x)));
                                        if (r)
                                            setMore((m) => appendPage(m, requestKey, keyRef.current, r));
                                    }, children: t('auMore') }), page.status] }));
                    } }) })] }));
}
export function AuditRecord({ id }) {
    const { t, lang } = useSession();
    const seq = Number(id);
    const ev = useLoad(() => api('GET', `/audit/register/${encodeURIComponent(String(seq))}`), [id]);
    const e = ev.data;
    return (_jsxs(Page, { areaKey: "auditTrail", kind: "record", title: t('recordTitle', { area: t('nav.auditTrail') }), recordLabel: e ? `#${e.seq}` : undefined, children: [_jsx(Async, { load: ev, children: () => null }), e && _jsx(Section, { title: actionText(e.action, lang), children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('eventNo') }), _jsx("dd", { children: e.seq }), _jsx("dt", { children: t('when') }), _jsx("dd", { children: when(e.occurredAt, lang) }), _jsx("dt", { children: t('who') }), _jsx("dd", { children: e.actor }), _jsx("dt", { children: t('what') }), _jsx("dd", { children: actionText(e.action, lang) }), _jsx("dt", { children: t('grantPurpose') }), _jsx("dd", { children: label(PURPOSE_LABELS, e.purpose, lang) }), _jsx("dt", { children: t('auScope') }), _jsx("dd", { children: e.resourceType }), _jsx("dt", { children: t('auResourceRef') }), _jsx("dd", { className: "mono", children: e.resourceRef }), _jsx("dt", { children: t('auCorrelation') }), _jsx("dd", { className: "mono", children: e.correlationId }), _jsx("dt", { children: t('result') }), _jsxs("dd", { children: [_jsx(StatusBadge, { text: e.decision === 'DENY' ? t('denied') : t('allowed'), tone: e.decision === 'DENY' ? 'danger' : 'success' }), " ", e.reasonCode ? reasonText(e.reasonCode, lang) : ''] }), _jsx("dt", { children: t('integrityDigest') }), _jsx("dd", { className: "mono", children: e.hash })] }) })] }));
}
export function AuditReports() {
    const { t, lang } = useSession();
    const cov = useLoad(() => api('GET', '/audit/coverage'));
    return (_jsxs(Page, { areaKey: "auditTrail", kind: "reports", title: t('reportsTitle', { area: t('nav.auditTrail') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: cov, children: (c) => _jsxs(_Fragment, { children: [_jsxs(Section, { title: t('coverage'), children: [_jsxs("p", { children: [t('allowed'), ": ", c.allowed, " \u00B7 ", t('denied'), ": ", c.denied, " \u00B7 \u03A3 ", c.total] }), _jsx("p", { role: "status", className: "audit-verdict", children: _jsx(StatusBadge, { tone: c.integrity?.valid ? 'success' : 'danger', text: `${c.integrity?.valid ? t('intact') : t('broken', { seq: c.integrity?.brokenAtSeq ?? '?' })} ${t('checked', { n: c.integrity?.verifiedCount })}` }) })] }), _jsx(Section, { title: t('what'), children: _jsx(Table, { caption: t('what'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: Object.entries(c.byAction ?? {}).map(([k, v]) => [actionText(k, lang), String(v)]) }) })] }) }), _jsx(EvidenceExports, {})] }));
}
function EvidenceExports() {
    const { t, can, lang, subject } = useSession();
    const canRequest = can('audit-trail.export.request'), canDecide = can('audit-trail.export.decide');
    const list = usePagedList(canRequest ? '/audit/exports' : null);
    const step = useAction();
    const key = useRequestKey();
    const [from, setFrom] = useState('');
    const [to, setTo] = useState('');
    const [recipient, setRecipient] = useState('');
    const [approval, setApproval] = useState('');
    const rows = list.data ?? [];
    const reload = async () => { list.reload(); };
    const decide = async (e, decision) => { if (await step.run(() => api('POST', `/audit/exports/${encodeURIComponent(e.exportId)}/decision`, { decision, approvalRef: approval })))
        await reload(); };
    const download = async (e) => {
        const text = await step.run(() => apiText(exportDownloadPath(e.exportId)));
        if (text === undefined || text === null)
            return;
        const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
        const a = document.createElement('a');
        a.href = url;
        a.download = `audit-evidence-${e.exportId}.csv`;
        a.click();
        URL.revokeObjectURL(url);
    };
    if (!canRequest)
        return null;
    const period = periodFromDates(from, to);
    return (_jsxs(Section, { title: t('auExports'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('auExportNote') }), _jsxs(Form, { busy: step.busy, submitLabel: t('auExportRequest'), onSubmit: async () => {
                    if (!period)
                        return;
                    const r = await step.run(() => api('POST', '/audit/exports', { exportId: key.forContent({ period, recipient }), periodStart: period.start, periodEnd: period.end, recipientRef: recipient }));
                    if (r) {
                        key.done();
                        setRecipient('');
                        await reload();
                    }
                }, children: [_jsx(Field, { label: t('auFrom'), children: (fid) => _jsx("input", { id: fid, type: "date", value: from, onChange: (e) => setFrom(e.target.value), required: true }) }), _jsx(Field, { label: t('auTo'), children: (fid) => _jsx("input", { id: fid, type: "date", value: to, onChange: (e) => setTo(e.target.value), required: true }) }), _jsx(Field, { label: t('auRecipient'), children: (fid) => _jsx("input", { id: fid, value: recipient, onChange: (e) => setRecipient(e.target.value), required: true, pattern: REFRE }) })] }), canDecide && rows.some((e) => e.state === 'REQUESTED') && _jsx(Field, { label: t('auApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value), pattern: REFRE }) }), step.status, list.error && _jsxs("div", { role: "alert", className: "notice error", children: [list.error, " ", _jsx("button", { className: "btn small", onClick: list.reload, children: t('retry') })] }), list.loading && _jsx("p", { className: "muted", role: "status", children: t('loading') }), !list.error && !list.loading && rows.length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : rows.length === 0 ? null : (_jsx(Table, { paged: true, caption: t('auExports'), head: [t('auRecipient'), t('auPeriod'), t('auEntries'), t('auState'), t('auRequestedBy'), t('auDecidedBy'), t('integrityDigest'), t('actions')], rows: rows.map((e) => {
                    const acts = exportActions(e, subject ?? undefined, canDecide);
                    return [e.recipientRef, `${when(e.periodStart, lang)} – ${when(e.periodEnd, lang)}`, `${e.firstSeq}–${e.lastSeq}`, t(`aus.${e.state}`), e.requestedBy, e.decidedBy ?? '—', e.contentHash.slice(0, 12),
                        acts.includes('download') ? _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => download(e), children: t('auDownload') }, "d")
                            : acts.includes('decide') ? (_jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: () => decide(e, 'APPROVE'), children: t('auApprove') }), _jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: () => decide(e, 'REJECT'), children: t('auReject') })] }, "x")) : ''];
                }) })), _jsx(Pager, { list: list, count: rows.length })] }));
}
