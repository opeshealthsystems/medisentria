import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, authFetch, getToken } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const D = '/documents';
const tone = (s) => (s === 'CLEAN' ? 'success' : s === 'INFECTED' ? 'danger' : s === 'DISPOSED' ? 'neutral' : 'warning');
function State({ d }) { const { t } = useSession(); return _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`docs.${d.state}`), tone: tone(d.state) }), d.legalHold ? _jsxs(_Fragment, { children: [" ", _jsx(StatusBadge, { text: t('docHold'), tone: "warning" })] }) : null] }); }
const toBase64 = (f) => new Promise((res, rej) => { const r = new FileReader(); r.onload = () => res(String(r.result).split(',')[1] ?? ''); r.onerror = () => rej(r.error); r.readAsDataURL(f); });
export function DocumentsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const [subject, setSubject] = useState('');
    const list = usePagedList(`${D}${subject ? `?subjectRef=${encodeURIComponent(subject)}` : ''}`);
    const up = useAction();
    const [f, setF] = useState({ subjectRef: '', classification: 'RESTRICTED', contentType: 'application/pdf', retentionUntil: '' });
    const [file, setFile] = useState(null);
    const submit = async () => {
        if (!file)
            return;
        const contentBase64 = await toBase64(file);
        const docId = key.forContent({ ...f, contentBase64: contentBase64.slice(0, 64), n: contentBase64.length });
        const v = await up.run(() => api('POST', D, { docId, ...f, contentBase64 }));
        if (v) {
            key.done();
            nav(paths.record('documents', v.docId));
        }
    };
    return (_jsxs(Page, { areaKey: "documents", kind: "workspace", title: t('nav.documents'), description: t('desc.documents'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('docTestScanner') }), can('documents.upload') && (_jsxs(Section, { title: t('docUpload'), children: [_jsx("p", { className: "muted", children: t('docUploadHelp') }), _jsxs(Form, { busy: up.busy, submitLabel: t('docUploadDo'), onSubmit: submit, children: [_jsx(Field, { label: t('docSubject'), children: (id) => _jsx("input", { id: id, value: f.subjectRef, onChange: (e) => setF({ ...f, subjectRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('docClass'), children: (id) => _jsx("select", { id: id, value: f.classification, onChange: (e) => setF({ ...f, classification: e.target.value }), children: ['INTERNAL', 'RESTRICTED', 'CONFIDENTIAL'].map((c) => _jsx("option", { value: c, children: t(`docc.${c}`) }, c)) }) }), _jsx(Field, { label: t('docType'), children: (id) => _jsx("select", { id: id, value: f.contentType, onChange: (e) => setF({ ...f, contentType: e.target.value }), children: ['application/pdf', 'image/png', 'image/jpeg', 'text/plain'].map((c) => _jsx("option", { value: c, children: c }, c)) }) }), _jsx(Field, { label: t('docRetention'), children: (id) => _jsx("input", { id: id, type: "date", value: f.retentionUntil, onChange: (e) => setF({ ...f, retentionUntil: e.target.value }), required: true }) }), _jsx(Field, { label: t('docFile'), children: (id) => _jsx("input", { id: id, type: "file", onChange: (e) => setFile(e.target.files?.[0] ?? null), required: true }) })] }), up.status] })), _jsxs(Section, { title: t('docList'), children: [_jsx(Field, { label: t('docFilter'), children: (id) => _jsx("input", { id: id, value: subject, onChange: (e) => setSubject(e.target.value) }) }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('docNone') }) : (_jsx(Table, { caption: t('docList'), head: [t('docSubject'), t('docClass'), t('docRetention'), t('status'), t('actions')], rows: rows.map((d) => [d.subjectRef, t(`docc.${d.classification}`), d.retentionUntil, _jsx(State, { d: d }, "s"), _jsx(Link, { className: "btn small", to: paths.record('documents', d.docId), children: t('openRecord') }, d.docId)]), paged: true })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function DocumentsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const doc = useLoad(() => api('GET', `${D}/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [text, setText] = useState('');
    const v = cur ?? doc.data;
    const base = `${D}/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    const download = async () => {
        const r = await authFetch(`/api/v1${base}/content`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
        if (!r.ok) {
            await step.run(() => api('GET', `${base}/content`));
            return;
        }
        const url = URL.createObjectURL(await r.blob());
        const a = document.createElement('a');
        a.href = url;
        a.download = 'document';
        a.click();
        URL.revokeObjectURL(url);
    };
    return (_jsxs(Page, { areaKey: "documents", kind: "record", title: t('recordTitle', { area: t('nav.documents') }), recordLabel: v?.subjectRef, children: [_jsx(Async, { load: doc, children: () => null }), v && (_jsxs(Section, { title: v.subjectRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { d: v }) }), _jsx("dt", { children: t('docClass') }), _jsx("dd", { children: t(`docc.${v.classification}`) }), _jsx("dt", { children: t('docType') }), _jsx("dd", { children: v.contentType }), _jsx("dt", { children: t('docRetention') }), _jsx("dd", { children: v.retentionUntil }), _jsx("dt", { children: t('docSize') }), _jsxs("dd", { children: [v.sizeBytes, " B"] }), _jsx("dt", { children: t('docHash') }), _jsx("dd", { children: _jsx("code", { children: v.sha256 }) }), _jsx("dt", { children: t('docUploaded') }), _jsx("dd", { children: when(v.createdAt, lang) })] }), v.state === 'QUARANTINED' && _jsx(Notice, { kind: "warning", role: "status", children: t('docQuarantineNote') }), v.state === 'INFECTED' && _jsx(Notice, { kind: "danger", role: "alert", children: t('docInfectedNote') }), _jsx(Field, { label: t('docReference'), children: (fid) => _jsx("input", { id: fid, value: text, onChange: (e) => setText(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'QUARANTINED' && can('documents.upload') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('scan', {}), children: t('docScan') }), v.state === 'CLEAN' && can('documents.read') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: download, children: t('docDownload') }), v.state !== 'DISPOSED' && can('documents.privacy') && _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('hold', { place: !v.legalHold, reference: text }), children: v.legalHold ? t('docReleaseHold') : t('docPlaceHold') }), v.state !== 'DISPOSED' && can('documents.dispose') && _jsx(ConfirmButton, { label: t('docDispose'), disabled: !text || step.busy, onConfirm: () => run('disposal', { approvalRef: text }) })] }), step.status] }))] }));
}
export function DocumentsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${D}/report`));
    return (_jsx(Page, { areaKey: "documents", kind: "reports", title: t('reportsTitle', { area: t('nav.documents') }), children: _jsx(Async, { load: r, children: (x) => (_jsx(Section, { title: t('docExceptions'), children: _jsx(Table, { caption: t('docExceptions'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('docQuarantined'), String(x.quarantined)], [t('docInfected'), String(x.infected)], [t('docHeldPast'), String(x.heldPastRetention)], [t('docExpired'), String(x.retentionExpiredNotDisposed)],
                        ...Object.entries(x.byState ?? {}).map(([k, n]) => [t(`docs.${k}`), String(n)])] }) })) }) }));
}
