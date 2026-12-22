import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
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
const S = '/synchronisation';
const dTone = (s) => (s === 'ENROLLED' ? 'success' : s === 'EXPIRED' ? 'warning' : 'danger');
const oTone = (s) => (s === 'APPLIED' ? 'success' : s === 'CONFLICT' ? 'warning' : 'danger');
function DState({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`syncd.${s}`), tone: dTone(s) }); }
const reasonLabel = (t, r) => t(`syncr.${r}`);
export function SyncWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const devices = usePagedList(`${S}/devices`);
    const rep = useLoad(() => api('GET', `${S}/report`));
    const enrol = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ label: '', operatorSubject: '', publicKey: '', expiresAt: '' });
    const submit = async () => {
        const deviceRef = key.forContent(f);
        const v = await enrol.run(() => api('POST', `${S}/devices`, { deviceRef, ...f, publicKey: f.publicKey.trim(), expiresAt: new Date(f.expiresAt).toISOString() }));
        if (v) {
            key.done();
            nav(paths.record('synchronisation', v.deviceRef));
        }
    };
    return (_jsxs(Page, { areaKey: "synchronisation", kind: "workspace", title: t('nav.synchronisation'), description: t('desc.synchronisation'), children: [_jsx(Async, { load: rep, children: (r) => (_jsxs(_Fragment, { children: [r.conflictsOpen > 0 && _jsx(Notice, { kind: "warning", role: "status", children: t('syncOpenConflicts', { n: String(r.conflictsOpen) }) }), r.wipeOutstanding > 0 && _jsx(Notice, { kind: "warning", role: "status", children: t('syncWipeOutstanding', { n: String(r.wipeOutstanding) }) })] })) }), _jsx(Notice, { kind: "info", role: "note", children: t('syncNotOfflineReady') }), can('synchronisation.enroll') && (_jsxs(Section, { title: t('syncEnrol'), children: [_jsx("p", { className: "muted", children: t('syncEnrolHelp') }), _jsxs(Form, { busy: enrol.busy, submitLabel: t('syncEnrolDo'), onSubmit: submit, children: [_jsx(Field, { label: t('syncLabel'), children: (id) => _jsx("input", { id: id, value: f.label, onChange: (e) => setF({ ...f, label: e.target.value }), required: true, maxLength: 120 }) }), _jsx(Field, { label: t('syncOperator'), children: (id) => _jsx("input", { id: id, value: f.operatorSubject, onChange: (e) => setF({ ...f, operatorSubject: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('syncPublicKey'), children: (id) => _jsx("textarea", { id: id, rows: 3, value: f.publicKey, onChange: (e) => setF({ ...f, publicKey: e.target.value }), required: true }) }), _jsx(Field, { label: t('syncExpires'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.expiresAt, onChange: (e) => setF({ ...f, expiresAt: e.target.value }), required: true }) })] }), enrol.status] })), _jsxs(Section, { title: t('syncDevices'), children: [_jsx(Async, { load: devices, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('syncNone') }) : (_jsx(Table, { paged: true, caption: t('syncDevices'), head: [t('syncLabel'), t('syncOperator'), t('status'), t('syncExpires'), t('syncLastSeq'), t('actions')], rows: rows.map((d) => [d.label, d.operatorSubject, _jsx(DState, { s: d.state }, "s"), when(d.expiresAt, lang), String(d.lastLocalSeq), _jsx(Link, { className: "btn small", to: paths.record('synchronisation', d.deviceRef), children: t('openRecord') }, d.deviceRef)]) })) }), _jsx(Pager, { list: devices, count: devices.data?.length ?? 0 })] })] }));
}
export function SyncRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const dev = useLoad(() => api('GET', `${S}/devices/${encodeURIComponent(id ?? '')}`), [id]);
    const txs = usePagedList(`${S}/devices/${encodeURIComponent(id ?? '')}/transactions`);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [ref, setRef] = useState('');
    const v = cur ?? dev.data;
    const base = `${S}/devices/${encodeURIComponent(id ?? '')}`;
    const device = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    const resolve = async (seq, decision) => { const r = await step.run(() => api('POST', `${base}/transactions/${seq}/resolution`, { decision, rationaleRef: ref })); if (r)
        txs.reload(); };
    return (_jsxs(Page, { areaKey: "synchronisation", kind: "record", title: t('recordTitle', { area: t('nav.synchronisation') }), recordLabel: v?.label, children: [_jsx(Async, { load: dev, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.label, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(DState, { s: v.state }) }), _jsx("dt", { children: t('syncOperator') }), _jsx("dd", { children: v.operatorSubject }), _jsx("dt", { children: t('syncKeyId') }), _jsx("dd", { children: _jsx("code", { children: v.keyId }) }), _jsx("dt", { children: t('syncExpires') }), _jsx("dd", { children: when(v.expiresAt, lang) })] }), _jsx(Field, { label: t('syncReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (e) => setRef(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", children: [['ENROLLED', 'EXPIRED'].includes(v.state) && can('synchronisation.revoke') && _jsx(ConfirmButton, { label: t('syncRevoke'), disabled: !ref || step.busy, onConfirm: () => device('revocation', { reasonRef: ref }) }), v.state === 'REVOKED' && can('synchronisation.revoke') && _jsx(ConfirmButton, { label: t('syncWipe'), disabled: !ref || step.busy, onConfirm: () => device('wipe-confirmation', { evidenceRef: ref }) })] }), v.state === 'REVOKED' && _jsx(Notice, { kind: "warning", role: "status", children: t('syncWipeNote') }), step.status] }), _jsxs(Section, { title: t('syncTransactions'), children: [_jsx(Async, { load: txs, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('syncNone') }) : (_jsx(Table, { paged: true, caption: t('syncTransactions'), head: [t('syncSeq'), t('syncSubject'), t('syncCaptured'), t('syncOutcome'), t('actions')], rows: rows.map((x) => [String(x.localSeq), `${x.subjectRef} (v${x.baseVersion}${x.appliedVersion ? ` → v${x.appliedVersion}` : ''})`, when(x.capturedAt, lang), _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`synco.${x.outcome}`), tone: oTone(x.outcome) }), x.reason ? ` ${reasonLabel(t, x.reason)}` : '', x.resolution ? ` · ${t(`syncres.${x.resolution}`)}` : ''] }, "o"), x.outcome === 'CONFLICT' && !x.resolution && can('synchronisation.resolve')
                                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => resolve(x.localSeq, 'ACCEPT_DEVICE'), children: t('syncAccept') }), _jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => resolve(x.localSeq, 'KEEP_SERVER'), children: t('syncKeep') })] }, "a") : '']) })) }), _jsx(Pager, { list: txs, count: txs.data?.length ?? 0 }), _jsx("p", { className: "muted", children: t('syncOrderNote') })] })] }))] }));
}
const age = (s) => (s >= 86400 ? `${Math.floor(s / 86400)} d` : s >= 3600 ? `${Math.floor(s / 3600)} h` : `${s} s`);
export function SyncReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${S}/report`));
    return (_jsx(Page, { areaKey: "synchronisation", kind: "reports", title: t('reportsTitle', { area: t('nav.synchronisation') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('syncBacklog'), children: _jsx(Table, { caption: t('syncBacklog'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                [t('syncTotal'), String(x.transactions)], [t('syncApplied'), String(x.applied)], [t('syncConflictsOpen'), String(x.conflictsOpen)],
                                [t('syncOldest'), age(x.maxBacklogSeconds)], [t('syncWipeOut'), String(x.wipeOutstanding)]
                            ] }) }), _jsxs(Section, { title: t('syncRejected'), children: [Object.keys(x.rejectedByReason ?? {}).length === 0 ? _jsx("p", { className: "muted", children: t('syncNone') }) : (_jsx(Table, { caption: t('syncRejected'), head: [t('perfReason'), t('sumCount')], numeric: [1], rows: Object.entries(x.rejectedByReason ?? {}).map(([k, n]) => [reasonLabel(t, k), String(n)]) })), _jsx(Table, { caption: t('syncDeviceStates'), head: [t('status'), t('sumCount')], numeric: [1], rows: Object.entries(x.devicesByState ?? {}).map(([k, n]) => [t(`syncd.${k}`), String(n)]) }), (x.rejectedDevices ?? []).length > 0 && _jsx("ul", { children: (x.rejectedDevices ?? []).map((d) => _jsx("li", { children: _jsx(Link, { to: paths.record('synchronisation', d), children: t('syncRevokedDevice') }) }, d)) })] })] })) }) }));
}
