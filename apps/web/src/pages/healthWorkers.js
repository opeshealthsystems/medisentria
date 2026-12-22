import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const A = '/administration/health-workers';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const sTone = (s) => (s === 'ACTIVE' ? 'success' : s === 'REVOKED' ? 'danger' : 'info');
const lTone = (s) => (s === 'VALID' ? 'success' : s === 'UNVERIFIED' ? 'info' : 'danger');
function WStatus({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`hws.${s}`), tone: sTone(s) }); }
function LStatus({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`hwl.${s}`), tone: lTone(s) }); }
export function HealthWorkersWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const [filter, setFilter] = useState({ status: '', search: '' });
    const [applied, setApplied] = useState(filter);
    const list = usePagedList(`${A}/workers?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`);
    const invite = useAction();
    const [f, setF] = useState({ practitionerRef: '', facilityRef: '', cadreCode: '' });
    const doInvite = async () => { const workerId = key.forContent(f); const v = await invite.run(() => api('POST', `${A}/workers`, { workerId, ...f })); if (v) {
        key.done();
        nav(paths.record('healthWorkers', v.workerId));
    } };
    return (_jsxs(Page, { areaKey: "healthWorkers", kind: "workspace", title: t('nav.healthWorkers'), description: t('desc.healthWorkers'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('hwNote') }), can('administration.health-workers.invite') && (_jsxs(Section, { title: t('hwInvite'), children: [_jsxs(Form, { busy: invite.busy, submitLabel: t('hwInviteDo'), onSubmit: doInvite, children: [_jsx(Field, { label: t('hwPractitioner'), children: (id) => _jsx("input", { id: id, value: f.practitionerRef, onChange: (e) => setF({ ...f, practitionerRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('hwFacility'), children: (id) => _jsx("input", { id: id, value: f.facilityRef, onChange: (e) => setF({ ...f, facilityRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('hwCadre'), children: (id) => _jsx("input", { id: id, value: f.cadreCode, onChange: (e) => setF({ ...f, cadreCode: e.target.value }), required: true, pattern: CODE }) })] }), invite.status] })), _jsxs(Section, { title: t('hwList'), children: [_jsxs(Form, { busy: false, submitLabel: t('hwFilterDo'), onSubmit: async () => setApplied(filter), children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => setFilter({ ...filter, status: e.target.value }), children: [_jsx("option", { value: "", children: t('hwAny') }), ['INVITED', 'VERIFIED', 'ACTIVE', 'REVOKED'].map((s) => _jsx("option", { value: s, children: t(`hws.${s}`) }, s))] }) }), _jsx(Field, { label: t('hwSearch'), children: (id) => _jsx("input", { id: id, value: filter.search, maxLength: 100, onChange: (e) => setFilter({ ...filter, search: e.target.value }) }) })] }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('hwNone') }) : (_jsx(Table, { paged: true, caption: t('hwList'), head: [t('hwPractitioner'), t('hwFacility'), t('hwCadre'), t('status'), t('hwLicence'), t('actions')], rows: rows.map((x) => [x.practitionerRef, x.facilityRef, x.cadreCode, _jsx(WStatus, { s: x.status }, "s"), _jsx(LStatus, { s: x.licenceStatus }, "l"), _jsx(Link, { className: "btn small", to: paths.record('healthWorkers', x.workerId), children: t('openRecord') }, x.workerId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function HealthWorkersRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const enc = encodeURIComponent(id ?? '');
    const w = useLoad(() => api('GET', `${A}/workers/${enc}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [auth, setAuth] = useState([]);
    const [vf, setVf] = useState({ licenceRef: '', licenceExpiry: '', appointmentRef: '' });
    const [gf, setGf] = useState({ scopeRef: '', assignmentStart: new Date().toISOString().slice(0, 10), assignmentEnd: '' });
    const [reason, setReason] = useState('');
    const v = cur ?? w.data;
    const post = async (path, body) => { const r = await step.run(() => api('POST', `${A}/workers/${enc}/${path}`, body)); if (r) {
        setCur(r);
        setAuth([]);
    } };
    const check = async () => { const r = await Promise.all(['RESTRICTED_SIGNATURE', 'EMERGENCY_ESCALATION'].map((c) => api('GET', `${A}/workers/${enc}/authority?actionClass=${c}`))); setAuth(r); };
    const admin = can('administration.health-workers.invite'), steward = can('administration.health-workers.verify');
    return (_jsxs(Page, { areaKey: "healthWorkers", kind: "record", title: t('recordTitle', { area: t('nav.healthWorkers') }), recordLabel: v ? v.practitionerRef : undefined, children: [_jsx(Async, { load: w, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.practitionerRef} · ${v.facilityRef}`, children: [v.status === 'INVITED' && _jsx(Notice, { kind: "warning", role: "status", children: t('hwInvitedNote') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(WStatus, { s: v.status }) }), _jsx("dt", { children: t('hwCadre') }), _jsx("dd", { children: v.cadreCode }), _jsx("dt", { children: t('hwLicence') }), _jsxs("dd", { children: [_jsx(LStatus, { s: v.licenceStatus }), v.licenceRef ? ` ${v.licenceRef}` : ''] }), _jsx("dt", { children: t('hwLicenceExpiry') }), _jsx("dd", { children: v.licenceExpiry ?? '—' }), _jsx("dt", { children: t('hwAppointment') }), _jsx("dd", { children: v.appointmentRef ?? '—' }), _jsx("dt", { children: t('hwScope') }), _jsx("dd", { children: v.scopeRef ?? '—' }), _jsx("dt", { children: t('hwAssignment') }), _jsx("dd", { children: v.assignmentStart ? `${v.assignmentStart} – ${v.assignmentEnd}` : '—' }), v.revokeReason && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('hwRevokeReason') }), _jsx("dd", { children: v.revokeReason })] })] }), _jsx("button", { className: "btn small", onClick: check, children: t('hwCheckAuthority') }), auth.length > 0 && (_jsx(Table, { caption: t('hwAuthority'), head: [t('what'), t('status')], rows: auth.map((a) => [t(`hwac.${a.actionClass}`), _jsx(StatusBadge, { text: a.allowed ? t('hwAllowed') : reasonText(a.reasonCode, lang), tone: a.allowed ? 'success' : 'danger' }, "a")]) }))] }), v.status !== 'REVOKED' && steward && (_jsxs(Section, { title: t('hwVerify'), children: [_jsx("p", { className: "muted", children: t('hwVerifyHelp') }), _jsxs(Form, { busy: step.busy, submitLabel: t('hwVerifyDo'), onSubmit: () => post('verify', vf), children: [_jsx(Field, { label: t('hwLicenceRef'), children: (fid) => _jsx("input", { id: fid, value: vf.licenceRef, onChange: (e) => setVf({ ...vf, licenceRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('hwLicenceExpiry'), children: (fid) => _jsx("input", { id: fid, type: "date", value: vf.licenceExpiry, onChange: (e) => setVf({ ...vf, licenceExpiry: e.target.value }), required: true }) }), _jsx(Field, { label: t('hwAppointment'), children: (fid) => _jsx("input", { id: fid, value: vf.appointmentRef, onChange: (e) => setVf({ ...vf, appointmentRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] })] })), (v.status === 'VERIFIED' || v.status === 'ACTIVE') && admin && (_jsx(Section, { title: t('hwGrant'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('hwGrantDo'), onSubmit: () => post('grant', gf), children: [_jsx(Field, { label: t('hwScope'), children: (fid) => _jsx("input", { id: fid, value: gf.scopeRef, onChange: (e) => setGf({ ...gf, scopeRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('hwStart'), children: (fid) => _jsx("input", { id: fid, type: "date", value: gf.assignmentStart, onChange: (e) => setGf({ ...gf, assignmentStart: e.target.value }), required: true }) }), _jsx(Field, { label: t('hwEnd'), children: (fid) => _jsx("input", { id: fid, type: "date", value: gf.assignmentEnd, onChange: (e) => setGf({ ...gf, assignmentEnd: e.target.value }), required: true }) })] }) })), v.status !== 'REVOKED' && (admin || (steward && v.licenceStatus !== 'UNVERIFIED' && v.licenceStatus !== 'REVOKED')) && (_jsxs(Section, { title: t('hwEnd2'), children: [_jsx(Field, { label: t('hwReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), _jsxs("div", { className: "row-actions", children: [steward && v.licenceStatus !== 'UNVERIFIED' && v.licenceStatus !== 'REVOKED' && _jsx(ConfirmButton, { label: t('hwRevokeLicence'), disabled: !reason || step.busy, onConfirm: () => post('licence-revocation', { reasonCode: reason }) }), admin && _jsx(ConfirmButton, { label: t('hwRevoke'), disabled: !reason || step.busy, onConfirm: () => post('revoke', { reasonCode: reason }) })] })] })), step.status, _jsx(Section, { title: t('hwTimeline'), children: _jsx(Table, { caption: t('hwTimeline'), head: [t('what'), t('hwRef'), t('hwBy'), t('hwWhen')], rows: (v.timeline ?? []).map((e) => [t(`hwe.${e.kind}`), e.ref ?? '—', e.actor, when(e.at, lang)]) }) })] }))] }));
}
export function HealthWorkersReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${A}/report`));
    return (_jsx(Page, { areaKey: "healthWorkers", kind: "reports", title: t('reportsTitle', { area: t('nav.healthWorkers') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('hwSummary'), children: [_jsxs("p", { className: "muted", children: [t('hwWatermark'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : t('hwNoData')] }), _jsx(Table, { caption: t('hwSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('hwrWorkers'), String(x.workers)], [t('hws.INVITED'), String(x.invited)], [t('hws.VERIFIED'), String(x.verified)], [t('hws.ACTIVE'), String(x.active)], [t('hws.REVOKED'), String(x.revoked)],
                            [t('hwrExpired'), String(x.licenceExpired)], [t('hwrLicRevoked'), String(x.licenceRevoked)], [t('hwrExpiring', { n: x.expiringDays }), String(x.licenceExpiringSoon)], [t('hwrActiveInvalid'), String(x.activeWithInvalidLicence)],
                            [t('hwrAsgExpiring', { n: x.expiringDays }), String(x.assignmentsExpiringSoon)], [t('hwrAsgLapsed'), String(x.assignmentsLapsed)]] })] })) }) }));
}
