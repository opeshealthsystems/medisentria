import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const V = '/integrations/civil-registration';
const tone = (s) => (s === 'REGISTERED' ? 'success' : s === 'REJECTED' || s === 'SEND_FAILED' ? 'danger' : s === 'SENT' ? 'info' : 'warning');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`cvs.${s}`), tone: tone(s) }); }
function PrepareForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const go = useAction();
    const [f, setF] = useState({ noticeRef: '', eventType: 'BIRTH', eventDate: '', personLink: '', mortalityRecordId: '', evidenceRef: '', recipientRef: 'mock:registry', facilityRef: '' });
    const submit = async () => {
        const noticeId = key.forContent(f);
        const body = { noticeId, noticeRef: f.noticeRef, eventType: f.eventType, eventDate: f.eventDate, personLink: f.personLink, mortalityRecordId: f.eventType === 'DEATH' ? f.mortalityRecordId : null, evidenceRef: f.evidenceRef, recipientRef: f.recipientRef, correctsNoticeId: null, facilityRef: f.facilityRef || null };
        const v = await go.run(() => api('POST', `${V}/notices`, body));
        if (v) {
            key.done();
            onDone(v.noticeId);
        }
    };
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    return (_jsxs(Form, { busy: go.busy, submitLabel: t('cvPrepareDo'), onSubmit: submit, children: [_jsx(Field, { label: t('cvRef'), children: (id) => _jsx("input", { id: id, value: f.noticeRef, onChange: set('noticeRef'), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('cvEventType'), children: (id) => _jsxs("select", { id: id, value: f.eventType, onChange: set('eventType'), children: [_jsx("option", { value: "BIRTH", children: t('cvt.BIRTH') }), _jsx("option", { value: "DEATH", children: t('cvt.DEATH') })] }) }), _jsx(Field, { label: t('cvEventDate'), children: (id) => _jsx("input", { id: id, type: "date", value: f.eventDate, onChange: set('eventDate'), required: true }) }), _jsx(Field, { label: t('cvPerson'), hint: t('cvPersonHint'), children: (id) => _jsx("input", { id: id, value: f.personLink, onChange: set('personLink'), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), f.eventType === 'DEATH' && _jsx(Field, { label: t('cvDeathRecord'), children: (id) => _jsx("input", { id: id, value: f.mortalityRecordId, onChange: set('mortalityRecordId'), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }), _jsx(Field, { label: t('cvEvidence'), children: (id) => _jsx("input", { id: id, value: f.evidenceRef, onChange: set('evidenceRef'), required: true, maxLength: 120, pattern: "[A-Za-z0-9_.:/#\\-]{1,120}" }) }), _jsx(Field, { label: t('cvRecipient'), hint: t('cvRecipientHint'), children: (id) => _jsx("input", { id: id, value: f.recipientRef, onChange: set('recipientRef'), required: true, maxLength: 120, pattern: "[A-Za-z0-9_.:/#\\-]{1,120}" }) }), _jsx(Field, { label: t('mnFacility'), hint: t('mnFacilityHint'), children: (id) => _jsx("input", { id: id, value: f.facilityRef, onChange: set('facilityRef'), pattern: "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}" }) }), go.status] }));
}
export function CivilWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const [state, setState] = useState('');
    const list = usePagedList(`${V}/notices${state ? `?state=${state}` : ''}`);
    const rc = usePagedList(`${V}/receipts`);
    return (_jsxs(Page, { areaKey: "integrationsCivilRegistration", kind: "workspace", title: t('nav.integrationsCivilRegistration'), description: t('desc.integrationsCivilRegistration'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('cvNote') }), can('integrations.civil-registration.prepare') && _jsx(Section, { title: t('cvPrepareTitle'), children: _jsx(PrepareForm, { onDone: (id) => nav(paths.record('integrationsCivilRegistration', id)) }) }), _jsxs(Section, { title: t('cvNotices'), children: [_jsx(Field, { label: t('cvFilter'), children: (id) => (_jsxs("select", { id: id, value: state, onChange: (e) => setState(e.target.value), children: [_jsx("option", { value: "", children: t('cvAll') }), ['PREPARED', 'VALIDATED', 'SEND_FAILED', 'SENT', 'REGISTERED', 'REJECTED'].map((s) => _jsx("option", { value: s, children: t(`cvs.${s}`) }, s))] })) }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('cvNone') }) : (_jsx(Table, { paged: true, caption: t('cvNotices'), head: [t('cvRef'), t('cvEventType'), t('cvEventDate'), t('cvStage'), t('actions')], rows: rows.map((x) => [x.noticeRef, t(`cvt.${x.eventType}`), x.eventDate, _jsxs("span", { children: [_jsx(Stage, { s: x.state }), x.superseded ? ` ${t('cvSuperseded')}` : ''] }, "s"), _jsx(Link, { className: "btn small", to: paths.record('integrationsCivilRegistration', x.noticeId), children: t('openRecord') }, x.noticeId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] }), _jsxs(Section, { title: t('cvQuarantine'), children: [_jsx(Async, { load: rc, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('cvNoQuarantine') }) : (_jsx(Table, { paged: true, caption: t('cvQuarantine'), head: [t('cvRef'), t('cvMatch'), t('cvMatchReason'), t('cvReceivedAt')], rows: rows.map((x) => [x.noticeRef, t(`cvm.${x.matchStatus}`), x.matchReason ? t(`cvr.${x.matchReason}`) : '—', when(x.receivedAt, lang)]) })) }), _jsx(Pager, { list: rc, count: rc.data?.length ?? 0 })] })] }));
}
export function CivilRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${V}/notices/${rid}`), [id]);
    const [cur, setCur] = useState(null);
    const v = cur ?? rec.data;
    const step = useAction();
    const attempt = useRequestKey();
    const receiptKey = useRequestKey();
    const [issuer, setIssuer] = useState('');
    const [rc, setRc] = useState({ outcome: 'REGISTERED', registrationReference: '', reasonCode: '', registryPersonLink: '' });
    const post = async (path, body) => (await step.run(() => api('POST', `${V}/${path}`, body))) ?? null;
    const validate = async () => { const r = await post(`notices/${rid}/validation`, { issuerRef: issuer }); if (r)
        setCur(r); };
    const send = async () => { const r = await post(`notices/${rid}/dispatch`, { attemptId: attempt.forContent({ id, n: v?.attempts }) }); if (r) {
        attempt.done();
        setCur(r);
    } };
    const receive = async () => {
        if (!v)
            return;
        const body = { receiptId: receiptKey.forContent({ rc, ref: v.noticeRef }), noticeRef: v.noticeRef, outcome: rc.outcome, registrationReference: rc.outcome === 'REGISTERED' ? rc.registrationReference : null, reasonCode: rc.outcome === 'REJECTED' ? rc.reasonCode : null,
            eventType: v.eventType, eventDate: v.eventDate, registryPersonLink: rc.registryPersonLink || null };
        const r = await post('receipts', body);
        if (r) {
            receiptKey.done();
            const fresh = await api('GET', `${V}/notices/${rid}`);
            setCur(fresh);
        }
    };
    return (_jsxs(Page, { areaKey: "integrationsCivilRegistration", kind: "record", title: t('recordTitle', { area: t('nav.integrationsCivilRegistration') }), recordLabel: v?.noticeRef, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsx(Notice, { kind: "info", role: "note", children: t('cvNote') }), _jsxs(Section, { title: v.noticeRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('cvStage') }), _jsx("dd", { children: _jsx(Stage, { s: v.state }) }), _jsx("dt", { children: t('cvOfficial') }), _jsx("dd", { children: v.officialRegistration ? t('cvOfficialYes') : t('cvOfficialNo') }), _jsx("dt", { children: t('cvRegRef') }), _jsx("dd", { children: v.registrationReference ?? '—' }), _jsx("dt", { children: t('cvEventType') }), _jsx("dd", { children: t(`cvt.${v.eventType}`) }), _jsx("dt", { children: t('cvEventDate') }), _jsx("dd", { children: v.eventDate }), _jsx("dt", { children: t('cvPerson') }), _jsx("dd", { children: v.personLink }), _jsx("dt", { children: t('cvRecipient') }), _jsx("dd", { children: v.recipientRef }), _jsx("dt", { children: t('cvPreparedBy') }), _jsx("dd", { children: v.preparedBy }), _jsx("dt", { children: t('cvValidatedBy') }), _jsx("dd", { children: v.validatedBy ? `${v.validatedBy} · ${v.issuerRef}` : '—' }), _jsx("dt", { children: t('cvAttempts') }), _jsx("dd", { children: v.attempts })] }), v.supersededBy && _jsx("p", { className: "muted", children: t('cvSupersededNote') }), v.rejectionReason && _jsx(Notice, { kind: "warning", role: "alert", children: t('cvRejected', { reason: v.rejectionReason }) }), step.status] }), can('integrations.civil-registration.validate') && v.state === 'PREPARED' && !v.supersededBy && (_jsx(Section, { title: t('cvValidate'), children: _jsx(Form, { busy: step.busy, submitLabel: t('cvValidateDo'), onSubmit: validate, children: _jsx(Field, { label: t('cvIssuer'), children: (fid) => _jsx("input", { id: fid, value: issuer, onChange: (e) => setIssuer(e.target.value), required: true, maxLength: 120, pattern: "[A-Za-z0-9_.:/#\\-]{1,120}" }) }) }) })), can('integrations.civil-registration.send') && (v.state === 'VALIDATED' || v.state === 'SEND_FAILED') && !v.supersededBy && (_jsxs(Section, { title: t('cvSend'), children: [_jsx("p", { className: "muted", children: t('cvSendNote') }), _jsx(Form, { busy: step.busy, submitLabel: t('cvSendDo'), onSubmit: send, children: _jsx("span", {}) })] })), can('integrations.civil-registration.receipt') && v.state === 'SENT' && (_jsxs(Section, { title: t('cvReceipt'), children: [_jsx("p", { className: "muted", children: t('cvReceiptNote') }), _jsxs(Form, { busy: step.busy, submitLabel: t('cvReceiptDo'), onSubmit: receive, children: [_jsx(Field, { label: t('cvOutcome'), children: (fid) => _jsxs("select", { id: fid, value: rc.outcome, onChange: (e) => setRc({ ...rc, outcome: e.target.value }), children: [_jsx("option", { value: "REGISTERED", children: t('cvo.REGISTERED') }), _jsx("option", { value: "REJECTED", children: t('cvo.REJECTED') })] }) }), rc.outcome === 'REGISTERED'
                                        ? _jsx(Field, { label: t('cvRegRef'), children: (fid) => _jsx("input", { id: fid, value: rc.registrationReference, onChange: (e) => setRc({ ...rc, registrationReference: e.target.value }), required: true, maxLength: 120, pattern: "[A-Za-z0-9_.:/#\\-]{1,120}" }) })
                                        : _jsx(Field, { label: t('cvReasonCode'), children: (fid) => _jsx("input", { id: fid, value: rc.reasonCode, onChange: (e) => setRc({ ...rc, reasonCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('cvRegistryLink'), children: (fid) => _jsx("input", { id: fid, value: rc.registryPersonLink, onChange: (e) => setRc({ ...rc, registryPersonLink: e.target.value }), pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) })] })] })), _jsx(Section, { title: t('cvTimeline'), children: (v.events ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('cvTimeline'), head: [t('cvStage'), t('cvDetail'), t('cvBy'), t('cvAt')], rows: (v.events ?? []).map((e) => [t(`cvs.${e.state}`), e.ref ?? '—', e.actor, when(e.at, lang)]) })) }), _jsx(Section, { title: t('cvReceipts'), children: (v.receipts ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('cvReceipts'), head: [t('cvOutcome'), t('cvMatch'), t('cvMatchReason'), t('cvRegistryLink'), t('cvReceivedAt')], rows: (v.receipts ?? []).map((r) => [t(`cvo.${r.outcome}`), t(`cvm.${r.matchStatus}`), r.matchReason ? t(`cvr.${r.matchReason}`) : '—', r.registryPersonLink ?? '—', when(r.receivedAt, lang)]) })) })] }))] }));
}
export function CivilReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${V}/report`));
    return (_jsxs(Page, { areaKey: "integrationsCivilRegistration", kind: "reports", title: t('reportsTitle', { area: t('nav.integrationsCivilRegistration') }), children: [_jsx(ExportCsv, { path: `${V}/report/export`, filename: "civil-registration-report.csv" }), _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('cvRepPending'), children: [_jsx("p", { className: "muted", children: t('cvRepFresh', { fresh: t(`mofr.${x.freshness}`), when: x.sourceWatermark ? when(x.sourceWatermark, lang) : '—' }) }), _jsx(Table, { caption: t('cvRepPending'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('cvs.PREPARED'), String(x.prepared)], [t('cvs.VALIDATED'), String(x.validated)], [t('cvs.SEND_FAILED'), String(x.sendFailed)], [t('cvRepPendingReg'), String(x.pendingRegistration)], [t('cvs.REGISTERED'), String(x.registered)],
                                        [t('cvRepRejected'), String(x.rejected)], [t('cvRepOldest'), x.oldestPendingSeconds === null ? t('moUnknown') : `${Math.round(x.oldestPendingSeconds / 3600)} h`], [t('cvRepUnmatched'), String(x.unmatchedReceipts)], [t('cvRepConflicts'), String(x.conflictingReceipts)]] })] }), _jsx(Section, { title: t('cvRepRejectedBy'), children: (x.rejectedByReason ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('cvNone') }) : (_jsx(Table, { caption: t('cvRepRejectedBy'), head: [t('cvReasonCode'), t('sumCount')], numeric: [1], rows: (x.rejectedByReason ?? []).map((b) => [b.reasonCode, b.suppressed ? t('mofs.SUPPRESSED') : String(b.notices)]) })) }), _jsxs(Section, { title: t('cvRepCompleteness'), children: [_jsx(Table, { caption: t('cvRepCompleteness'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [...(x.deathCompleteness ?? []).map((f) => [t(`cvfig.${f.key}`), f.status === 'OK' ? String(f.value) : t(`mofs.${f.status}`)]), [t('cvRepPercent'), x.registeredCompletenessPercent === null ? t('moUnknown') : `${x.registeredCompletenessPercent}%`]] }), _jsx("p", { className: "muted", children: t('cvRepNote') })] })] })) })] }));
}
