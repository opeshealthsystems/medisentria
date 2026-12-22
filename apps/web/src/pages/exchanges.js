import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const X = '/integrations/exchanges';
const iTone = (s) => (s === 'APPLIED' ? 'success' : s === 'QUARANTINED' ? 'warning' : 'danger');
const oTone = (s) => (s === 'ACKNOWLEDGED' ? 'success' : s === 'SENT' ? 'info' : s === 'DEAD_LETTERED' ? 'danger' : s === 'FAILED' ? 'warning' : 'neutral');
function OState({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`exo.${s}`), tone: oTone(s) }); }
export function ExchangesWorkspace() {
    const { t, lang, can } = useSession();
    const key = useRequestKey();
    const inbox = usePagedList(`${X}/inbound`);
    const outbox = usePagedList(`${X}/outbound`);
    const act = useAction();
    const enq = useAction();
    const [f, setF] = useState({ destination: 'mock:ok', purpose: '', payload: '' });
    const [note, setNote] = useState(null);
    const redrive = async () => { const n = await act.run(() => api('POST', `${X}/inbound/redrive`, {})); if (n !== undefined) {
        setNote(t('exApplied', { n: String(n) }));
        inbox.reload();
    } };
    const deliver = async (o) => { const r = await act.run(() => api('POST', `${X}/outbound/${o.eventId}/delivery`, { attemptId: key.forContent({ id: o.eventId, n: o.attempts }) })); if (r)
        outbox.reload(); };
    const ack = async (o) => { const r = await act.run(() => api('POST', `${X}/outbound/${o.eventId}/acknowledgement`, { receiptRef: `receipt:${Date.now()}` })); if (r)
        outbox.reload(); };
    const requeue = async (o) => { const r = await act.run(() => api('POST', `${X}/outbound/${o.eventId}/requeue`, {})); if (r)
        outbox.reload(); };
    const doEnq = async () => { const eventId = key.forContent(f); const r = await enq.run(() => api('POST', `${X}/outbound`, { eventId, ...f, contractVersion: 'v1' })); if (r) {
        key.done();
        outbox.reload();
    } };
    return (_jsxs(Page, { areaKey: "integrationsExchanges", kind: "workspace", title: t('nav.integrationsExchanges'), description: t('desc.integrationsExchanges'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('exTestRoute') }), _jsxs(Section, { title: t('exInbound'), children: [can('integrations.exchanges.operate') && _jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn small", disabled: act.busy, onClick: redrive, children: t('exRedrive') }) }), note && _jsx("p", { role: "status", children: note }), _jsx(Async, { load: inbox, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('exNone') }) : (_jsx(Table, { caption: t('exInbound'), head: [t('exSource'), t('exRecord'), t('exVersion'), t('status'), t('ntWhen')], rows: rows.map((i) => [i.sourceNamespace, i.sourceRef, `v${i.sourceVersion}`, _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`exi.${i.outcome}`), tone: iTone(i.outcome) }), i.reason ? ` ${t(`exr.${i.reason}`)}` : ''] }, "s"), when(i.receivedAt, lang)]), paged: true })) }), _jsx(Pager, { list: inbox, count: inbox.data?.length ?? 0 })] }), can('integrations.exchanges.operate') && (_jsxs(Section, { title: t('exEnqueue'), children: [_jsxs(Form, { busy: enq.busy, submitLabel: t('exEnqueueDo'), onSubmit: doEnq, children: [_jsx(Field, { label: t('exDestination'), children: (id) => _jsx("select", { id: id, value: f.destination, onChange: (e) => setF({ ...f, destination: e.target.value }), children: ['mock:ok', 'mock:fail', 'mock:down'].map((d) => _jsx("option", { value: d, children: d }, d)) }) }), _jsx(Field, { label: t('exPurpose'), children: (id) => _jsx("input", { id: id, value: f.purpose, onChange: (e) => setF({ ...f, purpose: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('exPayload'), children: (id) => _jsx("textarea", { id: id, rows: 3, value: f.payload, onChange: (e) => setF({ ...f, payload: e.target.value }), required: true, maxLength: 4000 }) })] }), enq.status] })), _jsxs(Section, { title: t('exOutbound'), children: [_jsx(Async, { load: outbox, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('exNone') }) : (_jsx(Table, { caption: t('exOutbound'), head: [t('exDestination'), t('exPurpose'), t('exAttempts'), t('status'), t('actions')], rows: rows.map((o) => [o.destination, o.purpose, String(o.attempts), _jsx(OState, { s: o.state }, "s"), _jsxs("span", { className: "row-actions", children: [_jsx(Link, { className: "btn small", to: paths.record('integrationsExchanges', o.eventId), children: t('openRecord') }), can('integrations.exchanges.operate') && ['PENDING', 'FAILED', 'REQUEUED'].includes(o.state) && _jsx("button", { className: "btn small", disabled: act.busy, onClick: () => deliver(o), children: t('exDeliver') }), can('integrations.exchanges.operate') && o.state === 'SENT' && _jsx("button", { className: "btn small", disabled: act.busy, onClick: () => ack(o), children: t('exAck') }), can('integrations.exchanges.operate') && o.state === 'DEAD_LETTERED' && _jsx("button", { className: "btn small", disabled: act.busy, onClick: () => requeue(o), children: t('exRequeue') })] }, "a")]), paged: true })) }), _jsx(Pager, { list: outbox, count: outbox.data?.length ?? 0 }), act.status] })] }));
}
export function ExchangesRecordPage({ id }) {
    const { t, lang } = useSession();
    const list = useLoad(() => api('GET', `${X}/outbound/${encodeURIComponent(id ?? '')}`), [id]);
    return (_jsx(Page, { areaKey: "integrationsExchanges", kind: "record", title: t('recordTitle', { area: t('nav.integrationsExchanges') }), recordLabel: id?.slice(0, 8), children: _jsx(Async, { load: list, children: (o) => {
                return (_jsxs(Section, { title: o.destination, children: [_jsx(Notice, { kind: "info", role: "note", children: t('exTestRoute') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(OState, { s: o.state }) }), _jsx("dt", { children: t('exPurpose') }), _jsx("dd", { children: o.purpose }), _jsx("dt", { children: t('exAttempts') }), _jsx("dd", { children: o.attempts }), _jsx("dt", { children: t('ntWhen') }), _jsx("dd", { children: when(o.createdAt, lang) })] }), o.state === 'ACKNOWLEDGED' && _jsx(Notice, { kind: "info", role: "status", children: t('exAckNote') })] }));
            } }) }));
}
export function ExchangesReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${X}/report`));
    return (_jsx(Page, { areaKey: "integrationsExchanges", kind: "reports", title: t('reportsTitle', { area: t('nav.integrationsExchanges') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('exLag'), children: _jsx(Table, { caption: t('exLag'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('exPending'), String(x.outboxPending)], [t('exDead'), String(x.outboxDeadLettered)], [t('exOldest'), `${x.oldestPendingSeconds} s`], [t('exQuarantined'), String(x.quarantined)]] }) }), _jsx(Section, { title: t('exRejected'), children: Object.keys(x.rejectedByReason ?? {}).length === 0 ? _jsx("p", { className: "muted", children: t('exNone') }) : _jsx(Table, { caption: t('exRejected'), head: [t('perfReason'), t('sumCount')], numeric: [1], rows: Object.entries(x.rejectedByReason ?? {}).map(([k, n]) => [t(`exr.${k}`), String(n)]) }) }), _jsx(Section, { title: t('exCompleteness'), children: _jsx(Table, { caption: t('exCompleteness'), head: [t('exSource'), t('exAppliedCount'), t('exHighest')], rows: Object.entries(x.appliedBySource ?? {}).map(([k, n]) => [k, String(n), `v${x.highestVersionBySource?.[k]}`]) }) })] })) }) }));
}
