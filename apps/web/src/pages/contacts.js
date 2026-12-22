import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll, apiPageBody, explain, pagedPath } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const C = '/surveillance/contacts';
const KINDS = ['HOUSEHOLD', 'HEALTHCARE', 'COMMUNITY', 'TRAVEL', 'OCCUPATIONAL', 'OTHER'];
const OUTCOMES = ['REACHED', 'UNREACHABLE', 'SYMPTOMATIC', 'CLEARED'];
const oTone = (s) => (s === 'SYMPTOMATIC' ? 'danger' : s === 'UNREACHABLE' ? 'warning' : s === 'REACHED' || s === 'CLEARED' ? 'success' : 'neutral');
function Outcome({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: s ? t(`cto.${s}`) : t('ctNoOutcome'), tone: oTone(s) }); }
function ContactRows({ rows }) {
    const { t } = useSession();
    return rows.length === 0 ? _jsx("p", { className: "muted", children: t('ctNoContacts') }) : (_jsx(Table, { paged: true, caption: t('ctContacts'), head: [t('ctPersonShort'), t('ctExposureDate'), t('ctKind'), t('ctAssignee'), t('ctOutcome'), t('actions')], rows: rows.map((c) => [c.personLink, c.exposureDate, t(`ctk.${c.exposureKind}`), c.assignee ?? t('ctUnassigned'), _jsx(Outcome, { s: c.outcome }, "o"), _jsx(Link, { className: "btn small", to: paths.record('surveillanceContacts', c.contactId), children: t('openRecord') }, c.contactId)]) }));
}
function RecordForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const incs = useLoad(() => apiAll('/surveillance/outbreaks/incidents'));
    const rec = useAction();
    const [f, setF] = useState({ incidentId: '', personLink: '', exposureDate: new Date().toISOString().slice(0, 10), exposureKind: 'HOUSEHOLD', purposeRef: '', retentionUntil: '' });
    const go = async () => {
        const contactId = key.forContent(f);
        const { incidentId, retentionUntil, ...rest } = f;
        const v = await rec.run(() => api('POST', `${C}/incidents/${encodeURIComponent(incidentId)}/contacts`, { contactId, ...rest, retentionUntil: retentionUntil || null }));
        if (v) {
            key.done();
            onDone(v.contactId);
        }
    };
    return (_jsx(Async, { load: incs, children: (rows) => {
            const live = rows.filter((i) => i.status === 'INVESTIGATING' || i.status === 'CONFIRMED');
            return live.length === 0 ? _jsx("p", { className: "muted", children: t('ctNoIncidents') }) : (_jsxs(Form, { busy: rec.busy, submitLabel: t('ctRecordDo'), onSubmit: go, children: [_jsx(Field, { label: t('ctIncident'), children: (id) => _jsxs("select", { id: id, value: f.incidentId, onChange: (e) => setF({ ...f, incidentId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), live.map((i) => _jsxs("option", { value: i.incidentId, children: [i.incidentRef, " \u00B7 ", i.conditionCode] }, i.incidentId))] }) }), _jsx(Field, { label: t('ctPerson'), children: (id) => _jsx("input", { id: id, value: f.personLink, onChange: (e) => setF({ ...f, personLink: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('ctExposureDate'), children: (id) => _jsx("input", { id: id, type: "date", value: f.exposureDate, onChange: (e) => setF({ ...f, exposureDate: e.target.value }), required: true }) }), _jsx(Field, { label: t('ctKind'), children: (id) => _jsx("select", { id: id, value: f.exposureKind, onChange: (e) => setF({ ...f, exposureKind: e.target.value }), children: KINDS.map((k) => _jsx("option", { value: k, children: t(`ctk.${k}`) }, k)) }) }), _jsx(Field, { label: t('ctPurpose'), children: (id) => _jsx("input", { id: id, value: f.purposeRef, onChange: (e) => setF({ ...f, purposeRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('ctRetention'), hint: t('ctRetentionHint'), children: (id) => _jsx("input", { id: id, type: "date", value: f.retentionUntil, onChange: (e) => setF({ ...f, retentionUntil: e.target.value }) }) })] }));
        } }));
}
function SetCard({ s, onClosed }) {
    const { t, can } = useSession();
    const [open, setOpen] = useState(null);
    const [next, setNext] = useState(null);
    const [more, setMore] = useState({ busy: false, error: null });
    const { lang } = useSession();
    const show = useAction();
    const close = useAction();
    const base = `${C}/incidents/${encodeURIComponent(s.incidentId)}`;
    // The body is the set with one page of its contacts; the next page's cursor travels in the X-Next-Cursor header.
    const load = async () => { const r = await show.run(() => apiPageBody(base)); if (r?.body) {
        setOpen(r.body);
        setNext(r.next);
    } };
    const loadMore = async () => {
        if (!next || more.busy)
            return;
        setMore({ busy: true, error: null });
        try {
            const r = await apiPageBody(pagedPath(base, next));
            if (r.body)
                setOpen((cur) => (cur ? { ...cur, contacts: [...cur.contacts, ...r.body.contacts] } : r.body));
            setNext(r.next);
            setMore({ busy: false, error: null });
        }
        catch (e) {
            setMore({ busy: false, error: explain(e, lang) });
        }
    };
    const doClose = async () => { const r = await close.run(() => api('POST', `${C}/incidents/${encodeURIComponent(s.incidentId)}/close`, { reasonCode: 'retention_elapsed' })); if (r)
        onClosed(); };
    return (_jsxs(_Fragment, { children: [_jsxs("div", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: show.busy, onClick: load, "aria-label": `${t('ctShow')} ${s.incidentRef}`, children: t('ctShow') }), can('surveillance.contacts.close') && s.restricted && !s.closedAt && _jsx(ConfirmButton, { label: t('ctClose'), disabled: close.busy, onConfirm: doClose })] }), show.status, close.status, open && _jsxs(_Fragment, { children: [_jsx(ContactRows, { rows: open.contacts }), _jsx(Pager, { list: { hasMore: next !== null, loadMore, loadingMore: more.busy, moreError: more.error }, count: open.contacts.length })] })] }));
}
export function ContactsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const sets = usePagedList(`${C}/sets`);
    const mine = usePagedList(can('surveillance.contacts.outcome') ? `${C}/assigned` : null);
    return (_jsxs(Page, { areaKey: "surveillanceContacts", kind: "workspace", title: t('nav.surveillanceContacts'), description: t('desc.surveillanceContacts'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ctNote') }), can('surveillance.contacts.create') && can('surveillance.outbreaks.read') && (_jsx(Section, { title: t('ctRecordTitle'), children: _jsx(RecordForm, { onDone: (id) => nav(paths.record('surveillanceContacts', id)) }) })), can('surveillance.contacts.outcome') && (_jsxs(Section, { title: t('ctMine'), children: [_jsx(Async, { load: mine, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('ctNoMine') }) : _jsx(ContactRows, { rows: rows })) }), _jsx(Pager, { list: mine, count: mine.data?.length ?? 0 })] })), _jsxs(Section, { title: t('ctSets'), children: [_jsx(Async, { load: sets, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('ctNoSets') }) : (_jsx(_Fragment, { children: rows.map((s) => (_jsxs("div", { className: "subsection", role: "group", "aria-label": s.incidentRef, children: [_jsxs("h3", { children: [s.incidentRef, " \u00B7 ", s.conditionCode] }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('ctSetRetention') }), _jsx("dd", { children: s.retentionUntil }), _jsx("dt", { children: t('ctSetContacts') }), _jsx("dd", { children: s.contacts }), _jsx("dt", { children: t('ctSetAssigned') }), _jsx("dd", { children: s.assigned }), _jsx("dt", { children: t('ctStatus') }), _jsx("dd", { children: _jsx(StatusBadge, { text: s.closedAt ? t('ctClosed') : s.restricted ? t('ctRestricted') : t('ctActive'), tone: s.restricted ? 'warning' : 'success' }) })] }), _jsx(SetCard, { s: s, onClosed: sets.reload })] }, s.incidentId))) }))) }), _jsx(Pager, { list: sets, count: sets.data?.length ?? 0 })] }), _jsx(PurposeSection, { onRetention: sets.reload })] }));
}
function PurposeSection({ onRetention }) {
    const { t, can } = useSession();
    const list = usePagedList(`${C}/purposes`);
    const propose = useAction();
    const decide = useAction();
    const run = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ purposeRef: '', description: '', legalBasis: '', maxRetentionDays: '90' });
    const [approval, setApproval] = useState('');
    const [closed, setClosed] = useState(null);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async () => {
        const purposeId = key.forContent(f);
        const v = await propose.run(() => api('POST', `${C}/purposes`, { ...f, purposeId, maxRetentionDays: Number(f.maxRetentionDays) }));
        if (v) {
            key.done();
            list.reload();
        }
    };
    const act = async (id, decision) => { const r = await decide.run(() => api('POST', `${C}/purposes/${id}/decision`, { decision, approvalRef: approval })); if (r)
        list.reload(); };
    const retention = async () => { const r = await run.run(() => api('POST', `${C}/retention-runs`)); if (r) {
        setClosed(r.closed);
        onRetention();
    } };
    return (_jsxs(Section, { title: t('ctPuTitle'), children: [_jsx("p", { className: "muted", children: t('ctPuHelp') }), can('surveillance.contacts.purposes.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('ctPuPropose'), onSubmit: submit, children: [_jsx(Field, { label: t('ctPuRef'), children: (id) => _jsx("input", { id: id, value: f.purposeRef, onChange: set('purposeRef'), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('ctPuDescription'), children: (id) => _jsx("textarea", { id: id, value: f.description, onChange: set('description'), required: true, maxLength: 2000, rows: 3 }) }), _jsx(Field, { label: t('ctPuLegal'), children: (id) => _jsx("input", { id: id, value: f.legalBasis, onChange: set('legalBasis'), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('ctPuMaxDays'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 3650, value: f.maxRetentionDays, onChange: set('maxRetentionDays'), required: true }) })] })), propose.status, can('surveillance.contacts.purposes.decide') && _jsx(Field, { label: t('ctPuApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: list, children: (rows) => (_jsx(Table, { paged: true, caption: t('ctPuTitle'), head: [t('ctPurpose'), t('ctPuVersion'), t('ctPuDescription'), t('ctPuLegal'), t('ctPuMaxDays'), t('ctStatus'), t('actions')], rows: rows.map((p) => [p.purposeRef, _jsxs("span", { children: [`v${p.version}`, p.inForce ? _jsxs(_Fragment, { children: [" ", _jsx("strong", { children: t('ctPuInForce') })] }) : p.state === 'APPROVED' ? _jsxs("span", { className: "muted", children: [" ", t('ctPuReplaced')] }) : null] }, "v"), p.description, p.legalBasis, String(p.maxRetentionDays), _jsx(StatusBadge, { text: t(`ctPu${p.state}`), tone: p.state === 'APPROVED' ? 'success' : p.state === 'REJECTED' ? 'danger' : 'warning' }, "s"), p.state === 'PROPOSED' && can('surveillance.contacts.purposes.decide')
                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(p.purposeId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(p.purposeId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 }), decide.status, can('surveillance.contacts.close') && (_jsxs(_Fragment, { children: [_jsx("p", { className: "muted", children: t('ctRetentionHelp') }), _jsx("button", { className: "btn", disabled: run.busy, onClick: retention, children: t('ctRetentionRun') }), closed !== null && _jsxs("p", { role: "status", children: [t('ctRetentionDone'), ": ", _jsx("strong", { children: closed })] }), run.status] }))] }));
}
export function ContactsRecordPage({ id }) {
    const { t, lang, can, subject } = useSession();
    const cid = encodeURIComponent(id ?? '');
    const load = useLoad(() => api('GET', `${C}/${cid}`), [id]);
    const step = useAction();
    const assignKey = useRequestKey();
    const outcomeKey = useRequestKey();
    const [cur, setCur] = useState(null);
    const [tracer, setTracer] = useState('');
    const [o, setO] = useState({ outcome: 'REACHED', noteRef: '' });
    const v = cur ?? load.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${C}/${cid}/${path}`, body)); if (r) {
        setCur(r);
        after?.();
    } };
    return (_jsxs(Page, { areaKey: "surveillanceContacts", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceContacts') }), recordLabel: v ? v.personLink : undefined, children: [_jsx(Async, { load: load, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.personLink, children: [v.escalated && !v.escalationAcknowledgedAt && _jsx(Notice, { kind: "warning", role: "status", children: t('ctEscalated') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('ctExposureDate') }), _jsx("dd", { children: v.exposureDate }), _jsx("dt", { children: t('ctKind') }), _jsx("dd", { children: t(`ctk.${v.exposureKind}`) }), _jsx("dt", { children: t('ctPurposeIs') }), _jsx("dd", { children: v.purposeRef }), _jsx("dt", { children: t('ctPurposeVersion') }), _jsx("dd", { children: v.purposeVersion ? `v${v.purposeVersion}` : '—' }), _jsx("dt", { children: t('ctAssignee') }), _jsx("dd", { children: v.assignee ?? t('ctUnassigned') }), _jsx("dt", { children: t('ctOutcome') }), _jsx("dd", { children: _jsx(Outcome, { s: v.outcome }) }), _jsx("dt", { children: t('ctEscalation') }), _jsx("dd", { children: v.escalated ? (v.escalationAcknowledgedAt ? `${t('ctAcked')} · ${when(v.escalationAcknowledgedAt, lang)}` : t('ctEscalated')) : t('ctNotEscalated') })] }), can('surveillance.contacts.acknowledge') && v.escalated && !v.escalationAcknowledgedAt && _jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => send('escalation/acknowledge', {}), children: t('ctAck') }) }), step.status] }), can('surveillance.contacts.assign') && (_jsx(Section, { title: t('ctAssignTitle'), children: _jsx(Form, { busy: step.busy, submitLabel: t('ctAssignDo'), onSubmit: () => send('assignments', { assignmentId: assignKey.forContent({ tracer }), assignee: tracer }, () => { assignKey.done(); setTracer(''); }), children: _jsx(Field, { label: t('ctTracerId'), children: (fid) => _jsx("input", { id: fid, value: tracer, onChange: (e) => setTracer(e.target.value), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }) }) })), can('surveillance.contacts.outcome') && v.assignee === subject && (_jsxs(Section, { title: t('ctOutcomeTitle'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ctSymptomNote') }), _jsxs(Form, { busy: step.busy, submitLabel: t('ctOutcomeDo'), onSubmit: () => send('outcomes', { outcomeId: outcomeKey.forContent(o), outcome: o.outcome, noteRef: o.noteRef || null }, () => { outcomeKey.done(); setO({ outcome: 'REACHED', noteRef: '' }); }), children: [_jsx(Field, { label: t('ctOutcomeSel'), children: (fid) => _jsx("select", { id: fid, value: o.outcome, onChange: (e) => setO({ ...o, outcome: e.target.value }), children: OUTCOMES.map((k) => _jsx("option", { value: k, children: t(`cto.${k}`) }, k)) }) }), _jsx(Field, { label: t('ctNoteRef'), children: (fid) => _jsx("input", { id: fid, value: o.noteRef, onChange: (e) => setO({ ...o, noteRef: e.target.value }), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] })] }))] }))] }));
}
export function ContactsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${C}/report`));
    const num = (v, suffix = '') => (v === null ? '—' : `${v}${suffix}`);
    return (_jsxs(Page, { areaKey: "surveillanceContacts", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceContacts') }), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ctRepNote') }), _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('ctSummary'), children: _jsx(Table, { caption: t('ctSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('ctRepSets'), String(x.sets)], [t('ctRepRestricted'), String(x.restrictedSets)], [t('ctRepContacts'), String(x.contacts)], [t('ctRepAssigned'), String(x.assigned)],
                            [t('ctRepFollowed'), String(x.followedUp)], [t('ctRepUnreachable'), String(x.unreachable)], [t('ctRepRate'), num(x.completionPercent, ' %')], [t('ctRepEsc'), String(x.escalations)],
                            [t('ctRepAck'), String(x.escalationsAcknowledged)], [t('ctRepLatency'), num(x.meanEscalationHours, ' h')]] }) })) })] }));
}
