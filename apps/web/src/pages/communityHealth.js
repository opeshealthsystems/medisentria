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
const A = '/community/health-workers';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const UUIDP = '[0-9a-fA-F\\-]{36}';
const STATUSES = ['ASSIGNED', 'VISITED', 'RETURNED', 'REVIEWED'];
const OUTCOMES = ['VISIT_COMPLETED', 'FOLLOW_UP_NEEDED', 'NOT_AT_HOME', 'VISIT_DECLINED'];
const CHANNELS = ['APP', 'SMS_FALLBACK', 'PHONE_FALLBACK'];
const tone = (s) => (s === 'REVIEWED' ? 'success' : s === 'RETURNED' ? 'danger' : 'info');
function TStatus({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`chws.${s}`), tone: tone(s) }); }
const lag = (s, none) => (s == null ? none : s < 120 ? `${s} s` : s < 7200 ? `${Math.round(s / 60)} min` : `${Math.round(s / 3600)} h`);
export function CommunityHealthWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const [filter, setFilter] = useState({ status: '', search: '' });
    const [applied, setApplied] = useState(filter);
    const list = usePagedList(`${A}/tasks?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`);
    const assign = useAction();
    const [f, setF] = useState({ workerId: '', catchmentRef: '', householdLink: '', dueDate: '' });
    const doAssign = async () => { const taskId = key.forContent(f); const v = await assign.run(() => api('POST', `${A}/tasks`, { taskId, ...f })); if (v) {
        key.done();
        nav(paths.record('communityHealthWorkers', v.taskId));
    } };
    return (_jsxs(Page, { areaKey: "communityHealthWorkers", kind: "workspace", title: t('nav.communityHealthWorkers'), description: t('desc.communityHealthWorkers'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('chwNote') }), can('community.health-workers.assign') && (_jsxs(Section, { title: t('chwAssign'), children: [_jsxs(Form, { busy: assign.busy, submitLabel: t('chwAssignDo'), onSubmit: doAssign, children: [_jsx(Field, { label: t('chwWorker'), children: (id) => _jsx("input", { id: id, value: f.workerId, onChange: (e) => setF({ ...f, workerId: e.target.value }), required: true, pattern: UUIDP }) }), _jsx(Field, { label: t('chwCatchment'), children: (id) => _jsx("input", { id: id, value: f.catchmentRef, onChange: (e) => setF({ ...f, catchmentRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('chwHousehold'), children: (id) => _jsx("input", { id: id, value: f.householdLink, onChange: (e) => setF({ ...f, householdLink: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('chwDue'), children: (id) => _jsx("input", { id: id, type: "date", value: f.dueDate, onChange: (e) => setF({ ...f, dueDate: e.target.value }), required: true }) })] }), assign.status] })), _jsxs(Section, { title: t('chwList'), children: [_jsxs(Form, { busy: false, submitLabel: t('chwFilterDo'), onSubmit: async () => setApplied(filter), children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => setFilter({ ...filter, status: e.target.value }), children: [_jsx("option", { value: "", children: t('chwAny') }), STATUSES.map((s) => _jsx("option", { value: s, children: t(`chws.${s}`) }, s))] }) }), _jsx(Field, { label: t('chwSearch'), children: (id) => _jsx("input", { id: id, value: filter.search, maxLength: 100, onChange: (e) => setFilter({ ...filter, search: e.target.value }) }) })] }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('chwNone') }) : (_jsx(Table, { paged: true, caption: t('chwList'), head: [t('chwCatchment'), t('chwHousehold'), t('chwDue'), t('status'), t('chwReferrals'), t('actions')], rows: rows.map((x) => [x.catchmentRef, x.householdLink, x.dueDate, _jsx(TStatus, { s: x.status }, "s"), String((x.referrals ?? []).filter((r) => !r.acknowledged).length), _jsx(Link, { className: "btn small", to: paths.record('communityHealthWorkers', x.taskId), children: t('openRecord') }, x.taskId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function CommunityHealthRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const enc = encodeURIComponent(id ?? '');
    const w = useLoad(() => api('GET', `${A}/tasks/${enc}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [signed, setSigned] = useState('');
    const [signedError, setSignedError] = useState(null);
    const [rf, setRf] = useState({ referralRef: '', channel: 'APP' });
    const v = cur ?? w.data;
    const post = async (path, body) => { const r = await step.run(() => api('POST', `${A}/tasks/${enc}/${path}`, body)); if (r)
        setCur(r); };
    // The enrolled device signs the visit offline; the record is passed through exactly as signed (any change invalidates the signature on the server).
    const capture = async () => {
        setSignedError(null);
        let rec;
        try {
            rec = JSON.parse(signed);
        }
        catch {
            setSignedError(t('chwSignedInvalid'));
            return;
        }
        if (![rec.visitTime, rec.capturedAt, rec.deviceRef, rec.outcomeCode, rec.signature].every((x) => typeof x === 'string' && x.length > 0) || !OUTCOMES.includes(String(rec.outcomeCode)) || !new RegExp(`^${UUIDP}$`).test(String(rec.deviceRef))) {
            setSignedError(t('chwSignedInvalid'));
            return;
        }
        await post('visit', { visitTime: rec.visitTime, capturedAt: rec.capturedAt, deviceRef: rec.deviceRef, outcomeCode: rec.outcomeCode, signature: rec.signature });
    };
    const worker = can('community.health-workers.capture'), referrer = can('community.health-workers.refer'), supervisor = can('community.health-workers.review');
    return (_jsxs(Page, { areaKey: "communityHealthWorkers", kind: "record", title: t('recordTitle', { area: t('nav.communityHealthWorkers') }), recordLabel: v ? v.householdLink : undefined, children: [_jsx(Async, { load: w, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.catchmentRef} · ${v.householdLink}`, children: [(v.referrals ?? []).some((r) => !r.acknowledged) && _jsx(Notice, { kind: "warning", role: "status", children: t('chwOpenReferral') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(TStatus, { s: v.status }) }), _jsx("dt", { children: t('chwWorker') }), _jsx("dd", { children: v.workerRef }), _jsx("dt", { children: t('chwDue') }), _jsx("dd", { children: v.dueDate }), _jsx("dt", { children: t('chwVisitTime') }), _jsx("dd", { children: v.visitTime ? when(v.visitTime, lang) : '—' }), _jsx("dt", { children: t('chwOutcome') }), _jsx("dd", { children: v.outcomeCode ? t(`chwo.${v.outcomeCode}`) : '—' }), _jsx("dt", { children: t('chwSyncLag') }), _jsx("dd", { children: lag(v.syncLagSeconds, '—') }), _jsx("dt", { children: t('chwReviewedBy') }), _jsx("dd", { children: v.reviewedBy ?? '—' })] })] }), _jsxs(Section, { title: t('chwRefer'), children: [_jsx("p", { className: "muted", children: t('chwReferHelp') }), (v.referrals ?? []).length > 0 && (_jsx(Table, { caption: t('chwReferrals'), head: [t('chwReferralRef'), t('chwChannel'), t('status'), t('actions')], rows: (v.referrals ?? []).map((r) => [r.referralRef, t(`chwc.${r.channel}`), _jsx(StatusBadge, { text: r.acknowledged ? t('chwAcknowledged') : t('chwAwaiting'), tone: r.acknowledged ? 'success' : 'danger' }, "a"), supervisor && !r.acknowledged ? _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => post('referrals/acknowledge', { referralRef: r.referralRef }), children: t('chwAcknowledgeDo') }, "b") : '—']) })), referrer && (_jsxs(Form, { busy: step.busy, submitLabel: t('chwReferDo'), onSubmit: () => post('referrals', rf), children: [_jsx(Field, { label: t('chwReferralRef'), children: (fid) => _jsx("input", { id: fid, value: rf.referralRef, onChange: (e) => setRf({ ...rf, referralRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('chwChannel'), children: (fid) => _jsx("select", { id: fid, value: rf.channel, onChange: (e) => setRf({ ...rf, channel: e.target.value }), children: CHANNELS.map((c) => _jsx("option", { value: c, children: t(`chwc.${c}`) }, c)) }) })] }))] }), worker && (v.status === 'ASSIGNED' || v.status === 'RETURNED') && (_jsxs(Section, { title: t('chwCapture'), children: [_jsx("p", { className: "muted", children: t('chwCaptureHelp') }), _jsx(Form, { busy: step.busy, submitLabel: t('chwCaptureDo'), onSubmit: capture, children: _jsx(Field, { label: t('chwSignedRecord'), hint: t('chwSignedHint'), children: (fid) => _jsx("textarea", { id: fid, rows: 6, value: signed, onChange: (e) => setSigned(e.target.value), required: true }) }) }), signedError && _jsx("p", { role: "alert", className: "error", children: signedError })] })), supervisor && v.status === 'VISITED' && (_jsxs(Section, { title: t('chwReview'), children: [_jsx("p", { className: "muted", children: t('chwReviewHelp') }), _jsxs("div", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: step.busy, onClick: () => post('review', { decision: 'ACCEPTED' }), children: t('chwAccept') }), _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => post('review', { decision: 'RETURNED' }), children: t('chwReturn') })] })] })), step.status, _jsx(Section, { title: t('chwTimeline'), children: _jsx(Table, { caption: t('chwTimeline'), head: [t('what'), t('chwRef'), t('chwBy'), t('chwWhen')], rows: (v.timeline ?? []).map((e) => [t(`chwe.${e.kind}`), e.ref ?? '—', e.actor, when(e.at, lang)]) }) })] }))] }));
}
export function CommunityHealthReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${A}/report`));
    return (_jsxs(Page, { areaKey: "communityHealthWorkers", kind: "reports", title: t('reportsTitle', { area: t('nav.communityHealthWorkers') }), children: [_jsx(ExportCsv, { path: `${A}/report/export`, filename: "community-health-workers-report.csv" }), _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('chwSummary'), children: [_jsxs("p", { className: "muted", children: [t('chwWatermark'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : t('chwNoData')] }), _jsx(Table, { caption: t('chwSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('chwrTasks'), String(x.tasks)], [t('chws.ASSIGNED'), String(x.assigned)], [t('chwrOverdue'), String(x.overdue)],
                                [t('chwrVisits'), String(x.visitsCompleted)], [t('chws.REVIEWED'), String(x.reviewed)], [t('chws.RETURNED'), String(x.returned)],
                                [t('chwReferrals'), String(x.referrals)], [t('chwAcknowledged'), String(x.referralsAcknowledged)], [t('chwAwaiting'), String(x.referralsUnacknowledged)], [t('chwrFallback'), String(x.referralsByFallback)],
                                [t('chwrLagMedian'), lag(x.medianSyncLagSeconds, t('chwNoData'))], [t('chwrLagMax'), lag(x.maxSyncLagSeconds, t('chwNoData'))]] })] })) })] }));
}
