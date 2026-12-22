import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { parseLines } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const N = '/administration/notifications';
const tone = (s) => (['ACKNOWLEDGED'].includes(s) ? 'success' : ['DELIVERED', 'SENT', 'APPROVED'].includes(s) ? 'info' : ['FAILED_FINAL', 'REJECTED', 'ESCALATED', 'EXPIRED'].includes(s) ? 'danger' : ['FAILED'].includes(s) ? 'warning' : 'neutral');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`ntst.${s}`), tone: tone(s) }); }
export function CommsWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const tpls = usePagedList(can('administration.notifications.read') ? `${N}/templates` : null);
    const msgs = usePagedList(can('administration.notifications.read') ? `${N}/messages` : null);
    const inbox = usePagedList(can('administration.notifications.acknowledge') ? `${N}/inbox?lang=${lang}` : null);
    const propose = useAction();
    const decide = useAction();
    const consent = useAction();
    const queue = useAction();
    const ack = useAction();
    const [tf, setTf] = useState({ templateKey: '', version: '1', channelClass: 'PUBLIC', bodyEn: '', bodyFr: '' });
    const [approval, setApproval] = useState('');
    const [cf, setCf] = useState({ recipientRef: '', channel: 'SMS', state: 'GRANTED', evidenceRef: '' });
    const [qf, setQf] = useState({ templateId: '', recipientRef: '', address: 'mock:ok', channel: 'SMS', expiresAt: '', ackBy: '', lines: '' });
    const doPropose = async () => { const templateId = key.forContent(tf); const v = await propose.run(() => api('POST', `${N}/templates`, { templateId, ...tf, version: Number(tf.version) })); if (v) {
        key.done();
        tpls.reload();
    } };
    const doDecide = async (id, decision) => { const v = await decide.run(() => api('POST', `${N}/templates/${id}/decision`, { decision, approvalRef: approval })); if (v)
        tpls.reload(); };
    const doConsent = async () => { await consent.run(() => api('POST', `${N}/consents`, cf)); };
    const doQueue = async () => {
        const params = Object.fromEntries(parseLines(qf.lines).map(([k, v]) => [k, v]));
        const messageId = key.forContent(qf);
        const v = await queue.run(() => api('POST', `${N}/messages`, { messageId, ...qf, expiresAt: new Date(qf.expiresAt).toISOString(), ackBy: qf.ackBy ? new Date(qf.ackBy).toISOString() : null, params }));
        if (v) {
            key.done();
            nav(paths.record('notificationsAdmin', v.messageId));
        }
    };
    const doAck = async (id) => { const v = await ack.run(() => api('POST', `${N}/messages/${id}/acknowledgement`, {})); if (v)
        inbox.reload(); };
    return (_jsxs(Page, { areaKey: "notificationsAdmin", kind: "workspace", title: t('nav.notificationsAdmin'), description: t('desc.notificationsAdmin'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ntTestRoute') }), can('administration.notifications.acknowledge') && (_jsxs(Section, { title: t('ntInbox'), children: [_jsx(Async, { load: inbox, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ntNone') }) : (_jsx(Table, { caption: t('ntInbox'), head: [t('ntBody'), t('status'), t('actions')], rows: rows.map((m) => [m.body, _jsx(State, { s: m.state }, "s"), ['SENT', 'DELIVERED', 'ESCALATED'].includes(m.state) ? _jsx("button", { className: "btn small", disabled: ack.busy, onClick: () => doAck(m.messageId), children: t('ntAck') }, "a") : '']), paged: true })) }), _jsx(Pager, { list: inbox, count: inbox.data?.length ?? 0 }), ack.status] })), can('administration.notifications.propose') && (_jsxs(Section, { title: t('ntPropose'), children: [_jsx("p", { className: "muted", children: t('ntProposeHelp') }), _jsxs(Form, { busy: propose.busy, submitLabel: t('ntProposeDo'), onSubmit: doPropose, children: [_jsx(Field, { label: t('ntKey'), children: (id) => _jsx("input", { id: id, value: tf.templateKey, onChange: (e) => setTf({ ...tf, templateKey: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('ntVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: tf.version, onChange: (e) => setTf({ ...tf, version: e.target.value }), required: true }) }), _jsx(Field, { label: t('ntClass'), children: (id) => _jsxs("select", { id: id, value: tf.channelClass, onChange: (e) => setTf({ ...tf, channelClass: e.target.value }), children: [_jsx("option", { value: "PUBLIC", children: t('ntClassPUBLIC') }), _jsx("option", { value: "SECURE", children: t('ntClassSECURE') })] }) }), _jsx(Field, { label: t('ntBodyEn'), children: (id) => _jsx("textarea", { id: id, rows: 2, value: tf.bodyEn, onChange: (e) => setTf({ ...tf, bodyEn: e.target.value }), required: true, maxLength: 480 }) }), _jsx(Field, { label: t('ntBodyFr'), children: (id) => _jsx("textarea", { id: id, rows: 2, value: tf.bodyFr, onChange: (e) => setTf({ ...tf, bodyFr: e.target.value }), required: true, maxLength: 480 }) })] }), propose.status] })), can('administration.notifications.read') && (_jsxs(Section, { title: t('ntTemplates'), children: [can('administration.notifications.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: tpls, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ntNone') }) : (_jsx(Table, { paged: true, caption: t('ntTemplates'), head: [t('ntKey'), t('ntClass'), t('ntBodyEn'), t('status'), t('actions')], rows: rows.map((x) => [`${x.templateKey} v${x.version}`, t(`ntClass${x.channelClass}`), x.bodyEn, _jsx(State, { s: x.state }, "s"), x.state === 'PROPOSED' && can('administration.notifications.decide') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(x.templateId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(x.templateId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: tpls, count: tpls.data?.length ?? 0 }), decide.status] })), can('administration.notifications.operate') && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('ntConsent'), children: [_jsx("p", { className: "muted", children: t('ntConsentHelp') }), _jsxs(Form, { busy: consent.busy, submitLabel: t('ntConsentDo'), onSubmit: doConsent, children: [_jsx(Field, { label: t('ntRecipient'), children: (id) => _jsx("input", { id: id, value: cf.recipientRef, onChange: (e) => setCf({ ...cf, recipientRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('ntChannel'), children: (id) => _jsx("select", { id: id, value: cf.channel, onChange: (e) => setCf({ ...cf, channel: e.target.value }), children: ['SMS', 'EMAIL', 'IN_APP'].map((c) => _jsx("option", { value: c, children: t(`ntch.${c}`) }, c)) }) }), _jsx(Field, { label: t('ntConsentState'), children: (id) => _jsxs("select", { id: id, value: cf.state, onChange: (e) => setCf({ ...cf, state: e.target.value }), children: [_jsx("option", { value: "GRANTED", children: t('ntGranted') }), _jsx("option", { value: "WITHDRAWN", children: t('ntWithdrawn') })] }) }), _jsx(Field, { label: t('ntEvidence'), children: (id) => _jsx("input", { id: id, value: cf.evidenceRef, onChange: (e) => setCf({ ...cf, evidenceRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] }), consent.status] }), _jsxs(Section, { title: t('ntQueue'), children: [_jsx(Async, { load: tpls, children: (rows) => (_jsxs(Form, { busy: queue.busy, submitLabel: t('ntQueueDo'), onSubmit: doQueue, children: [_jsx(Field, { label: t('ntTemplate'), children: (id) => _jsxs("select", { id: id, value: qf.templateId, onChange: (e) => setQf({ ...qf, templateId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.filter((x) => x.state === 'APPROVED').map((x) => _jsxs("option", { value: x.templateId, children: [x.templateKey, " v", x.version] }, x.templateId))] }) }), _jsx(Field, { label: t('ntRecipient'), children: (id) => _jsx("input", { id: id, value: qf.recipientRef, onChange: (e) => setQf({ ...qf, recipientRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('ntAddress'), children: (id) => _jsx("input", { id: id, value: qf.address, onChange: (e) => setQf({ ...qf, address: e.target.value }), required: true }) }), _jsx(Field, { label: t('ntChannel'), children: (id) => _jsx("select", { id: id, value: qf.channel, onChange: (e) => setQf({ ...qf, channel: e.target.value }), children: ['SMS', 'EMAIL', 'IN_APP'].map((c) => _jsx("option", { value: c, children: t(`ntch.${c}`) }, c)) }) }), _jsx(Field, { label: t('ntExpires'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: qf.expiresAt, onChange: (e) => setQf({ ...qf, expiresAt: e.target.value }), required: true }) }), _jsx(Field, { label: t('ntAckBy'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: qf.ackBy, onChange: (e) => setQf({ ...qf, ackBy: e.target.value }) }) }), _jsx(Field, { label: t('ntParams'), children: (id) => _jsx("textarea", { id: id, rows: 2, value: qf.lines, onChange: (e) => setQf({ ...qf, lines: e.target.value }) }) })] })) }), queue.status] })] })), can('administration.notifications.read') && (_jsxs(Section, { title: t('ntMessages'), children: [_jsx(Async, { load: msgs, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ntNone') }) : (_jsx(Table, { caption: t('ntMessages'), head: [t('ntRecipient'), t('ntChannel'), t('ntExpires'), t('status'), t('actions')], rows: rows.map((m) => [m.recipientRef, t(`ntch.${m.channel}`), when(m.expiresAt, lang), _jsx(State, { s: m.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('notificationsAdmin', m.messageId), children: t('openRecord') }, m.messageId)]), paged: true })) }), _jsx(Pager, { list: msgs, count: msgs.data?.length ?? 0 })] }))] }));
}
export function CommsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const m = useLoad(() => api('GET', `${N}/messages/${encodeURIComponent(id ?? '')}?lang=${lang}`), [id, lang]);
    const step = useAction();
    const key = useRequestKey();
    const [cur, setCur] = useState(null);
    const [text, setText] = useState('');
    const v = cur ?? m.data;
    const base = `${N}/messages/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r) {
        setCur(r);
        key.done();
    } };
    return (_jsxs(Page, { areaKey: "notificationsAdmin", kind: "record", title: t('recordTitle', { area: t('nav.notificationsAdmin') }), recordLabel: v?.recipientRef, children: [_jsx(Async, { load: m, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.recipientRef, children: [_jsx(Notice, { kind: "info", role: "note", children: t('ntTestRoute') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { s: v.state }) }), _jsx("dt", { children: t('ntChannel') }), _jsx("dd", { children: t(`ntch.${v.channel}`) }), _jsx("dt", { children: t('ntBody') }), _jsx("dd", { children: v.body }), _jsx("dt", { children: t('ntExpires') }), _jsx("dd", { children: when(v.expiresAt, lang) }), _jsx("dt", { children: t('ntAckBy') }), _jsx("dd", { children: v.ackBy ? when(v.ackBy, lang) : '—' })] }), v.state === 'SENT' && _jsx(Notice, { kind: "info", role: "status", children: t('ntSentNotAck') }), can('administration.notifications.operate') && (_jsxs(_Fragment, { children: [_jsxs("div", { className: "row-actions", "aria-live": "polite", children: [['QUEUED', 'FAILED'].includes(v.state) && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('dispatch', { attemptId: key.forContent({ id, n: (v.attempts ?? []).length }) }), children: t('ntSend') }), v.state === 'SENT' && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('receipt', { deliveryRef: `receipt:${Date.now()}` }), children: t('ntReceipt') })] }), ['SENT', 'DELIVERED', 'FAILED_FINAL'].includes(v.state) && (_jsxs("div", { className: "row-actions", children: [_jsx(Field, { label: t('ntEscalateTo'), children: (fid) => _jsx("input", { id: fid, value: text, onChange: (e) => setText(e.target.value), pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('escalation', { toRecipient: text }), children: t('ntEscalate') })] }))] })), step.status] }), _jsx(Section, { title: t('ntAttempts'), children: (v.attempts ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('ntNone') }) : _jsx(Table, { caption: t('ntAttempts'), head: [t('ntHttp'), t('ntWhen')], rows: (v.attempts ?? []).map((a) => [String(a.httpStatus), when(a.occurredAt, lang)]) }) })] }))] }));
}
export function CommsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${N}/report`));
    return (_jsx(Page, { areaKey: "notificationsAdmin", kind: "reports", title: t('reportsTitle', { area: t('nav.notificationsAdmin') }), children: _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('ntSummary'), children: _jsx(Table, { caption: t('ntSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                        [t('ntFailures'), String(x.deliveryFailures)], [t('ntOnTime'), String(x.acknowledgedOnTime)], [t('ntLate'), String(x.acknowledgedLate)], [t('ntOverdue'), String(x.overdueUnacknowledged)],
                        ...Object.entries(x.byState ?? {}).map(([k, n]) => [t(`ntst.${k}`), String(n)])
                    ] }) })) }) }));
}
