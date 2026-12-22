import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
const O = '/administration/organisations';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const STATUSES = ['REQUESTED', 'VERIFIED', 'ACTIVE', 'SUSPENDED', 'OFFBOARDED', 'REJECTED'];
const tone = (s) => (s === 'ACTIVE' ? 'success' : s === 'SUSPENDED' ? 'warning' : s === 'REJECTED' || s === 'OFFBOARDED' ? 'neutral' : 'info');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`tls.${s}`), tone: tone(s) }); }
const scopes = (v) => v.split(/[\s,]+/).map((x) => x.trim()).filter(Boolean);
function RequestForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ organisationRef: '', registrationRef: '', tenantId: '', controllerRef: '', scopes: '' });
    const go = async () => {
        const body = { organisationRef: f.organisationRef, registrationRef: f.registrationRef, tenantId: f.tenantId, controllerRef: f.controllerRef, productEntitlements: scopes(f.scopes) };
        const v = await act.run(() => api('POST', `${O}/tenancies`, { requestId: key.forContent(body), ...body }));
        if (v) {
            key.done();
            onDone(v.requestId);
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('tlRequestDo'), onSubmit: go, children: [_jsx(Field, { label: t('tlOrganisation'), children: (id) => _jsx("input", { id: id, value: f.organisationRef, onChange: (e) => setF({ ...f, organisationRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tlRegistration'), children: (id) => _jsx("input", { id: id, value: f.registrationRef, onChange: (e) => setF({ ...f, registrationRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tlTenant'), children: (id) => _jsx("input", { id: id, value: f.tenantId, onChange: (e) => setF({ ...f, tenantId: e.target.value }), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }), _jsx(Field, { label: t('tlController'), children: (id) => _jsx("input", { id: id, value: f.controllerRef, onChange: (e) => setF({ ...f, controllerRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tlScopes'), hint: t('tlScopesHint'), children: (id) => _jsx("input", { id: id, value: f.scopes, onChange: (e) => setF({ ...f, scopes: e.target.value }), required: true }) }), act.status] }));
}
const FILTERS = { status: oneOf(STATUSES) };
export function OrganisationsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const [{ status }, setFilters] = useUrlFilters(FILTERS);
    const setStatus = (v) => setFilters({ status: v });
    const [search, setSearch] = useState('');
    const qs = new URLSearchParams({ ...(status ? { status } : {}), ...(search ? { search } : {}) }).toString();
    const list = usePagedList(`${O}/tenancies${qs ? `?${qs}` : ''}`);
    return (_jsxs(Page, { areaKey: "organisations", kind: "workspace", title: t('nav.organisations'), description: t('desc.organisations'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('tlNote') }), can('administration.organisations.request') && _jsx(Section, { title: t('tlRequestTitle'), children: _jsx(RequestForm, { onDone: (id) => nav(paths.record('organisations', id)) }) }), _jsxs(Section, { title: t('tlList'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('tlStatus'), children: (id) => _jsxs("select", { id: id, value: status, onChange: (e) => setStatus(e.target.value), children: [_jsx("option", { value: "", children: t('tlAll') }), STATUSES.map((s) => _jsx("option", { value: s, children: t(`tls.${s}`) }, s))] }) }), _jsx(Field, { label: t('tlSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: search, onChange: (e) => setSearch(e.target.value), maxLength: 200 }) })] }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('tlNone') }) : (_jsx(Table, { paged: true, caption: t('tlList'), head: [t('tlOrganisation'), t('tlRegistration'), t('tlStatus'), t('tlGranted'), t('actions')], rows: rows.map((x) => [x.organisationRef, x.registrationRef, _jsx(Stage, { s: x.status }, "s"), (x.productEntitlements ?? []).join(', ') || '—', _jsx(Link, { className: "btn small", to: paths.record('organisations', x.requestId), children: t('openRecord') }, x.requestId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function OrganisationsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${O}/tenancies/${rid}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [verify, setVerify] = useState({ authorityRef: '', legalEntityRef: '' });
    const [approval, setApproval] = useState({ approvalRef: '', scopes: '' });
    const [reason, setReason] = useState({ reasonCode: '', continuityRef: '' });
    const [amend, setAmend] = useState({ scopes: '', continuityRef: '' });
    const [off, setOff] = useState({ exportRef: '', revocationRef: '' });
    const v = cur ?? rec.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${O}/tenancies/${rid}/${path}`, body)); if (r) {
        setCur(r);
        after?.();
    } };
    const admin = can('administration.organisations.administer');
    return (_jsxs(Page, { areaKey: "organisations", kind: "record", title: t('recordTitle', { area: t('nav.organisations') }), recordLabel: v ? v.organisationRef : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.organisationRef, children: [v.status === 'SUSPENDED' && _jsx(Notice, { kind: "warning", role: "status", children: v.continuityRef ? t('tlSuspendedContinuity', { ref: v.continuityRef }) : t('tlSuspendedNoWrites') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('tlStatus') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('tlRegistration') }), _jsx("dd", { children: v.registrationRef }), _jsx("dt", { children: t('tlTenant') }), _jsx("dd", { children: v.tenantId }), _jsx("dt", { children: t('tlController') }), _jsx("dd", { children: v.controllerRef }), _jsx("dt", { children: t('tlRequested') }), _jsx("dd", { children: (v.requestedEntitlements ?? []).join(', ') }), _jsx("dt", { children: t('tlGranted') }), _jsx("dd", { children: (v.productEntitlements ?? []).join(', ') || '—' }), _jsx("dt", { children: t('tlRequestedBy') }), _jsx("dd", { children: v.requestedBy }), _jsx("dt", { children: t('tlCreated') }), _jsx("dd", { children: when(v.createdAt, lang) })] }), step.status] }), can('administration.organisations.verify') && v.status === 'REQUESTED' && (_jsx(Section, { title: t('tlVerifyTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('tlVerifyDo'), onSubmit: () => send('verify', verify), children: [_jsx(Field, { label: t('tlAuthority'), children: (fid) => _jsx("input", { id: fid, value: verify.authorityRef, onChange: (e) => setVerify({ ...verify, authorityRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tlLegalEntity'), children: (fid) => _jsx("input", { id: fid, value: verify.legalEntityRef, onChange: (e) => setVerify({ ...verify, legalEntityRef: e.target.value }), required: true, pattern: REF }) })] }) })), admin && v.status === 'VERIFIED' && (_jsx(Section, { title: t('tlApproveTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('tlApproveDo'), onSubmit: () => send('approve', { approvalRef: approval.approvalRef, productEntitlements: scopes(approval.scopes) }), children: [_jsx(Field, { label: t('tlApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: approval.approvalRef, onChange: (e) => setApproval({ ...approval, approvalRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tlScopes'), hint: t('tlScopesHint'), children: (fid) => _jsx("input", { id: fid, value: approval.scopes, onChange: (e) => setApproval({ ...approval, scopes: e.target.value }), required: true }) })] }) })), can('administration.organisations.reject') && (v.status === 'REQUESTED' || v.status === 'VERIFIED') && (_jsx(Section, { title: t('tlRejectTitle'), children: _jsx(Form, { busy: step.busy, submitLabel: t('tlRejectDo'), onSubmit: () => send('reject', { reasonCode: reason.reasonCode }), children: _jsx(Field, { label: t('tlReason'), children: (fid) => _jsx("input", { id: fid, value: reason.reasonCode, onChange: (e) => setReason({ ...reason, reasonCode: e.target.value }), required: true, pattern: CODE }) }) }) })), admin && v.status === 'ACTIVE' && (_jsx(Section, { title: t('tlSuspendTitle'), children: _jsxs(Form, { busy: step.busy, confirm: true, submitLabel: t('tlSuspendDo'), onSubmit: () => send('suspend', { reasonCode: reason.reasonCode, continuityRef: reason.continuityRef || null }), children: [_jsx(Field, { label: t('tlReason'), children: (fid) => _jsx("input", { id: fid, value: reason.reasonCode, onChange: (e) => setReason({ ...reason, reasonCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('tlContinuity'), hint: t('tlContinuityHint'), children: (fid) => _jsx("input", { id: fid, value: reason.continuityRef, onChange: (e) => setReason({ ...reason, continuityRef: e.target.value }), pattern: REF }) })] }) })), admin && v.status === 'SUSPENDED' && (_jsx(Section, { title: t('tlReactivateTitle'), children: _jsx(Form, { busy: step.busy, submitLabel: t('tlReactivateDo'), onSubmit: () => send('reactivate', { approvalRef: approval.approvalRef }), children: _jsx(Field, { label: t('tlApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: approval.approvalRef, onChange: (e) => setApproval({ ...approval, approvalRef: e.target.value }), required: true, pattern: REF }) }) }) })), admin && (v.status === 'ACTIVE' || v.status === 'SUSPENDED') && (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('tlAmendTitle'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('tlAmendDo'), onSubmit: () => send('entitlements', { productEntitlements: scopes(amend.scopes), continuityRef: amend.continuityRef || null }), children: [_jsx(Field, { label: t('tlScopes'), hint: t('tlScopesHint'), children: (fid) => _jsx("input", { id: fid, value: amend.scopes, onChange: (e) => setAmend({ ...amend, scopes: e.target.value }), required: true }) }), v.status === 'SUSPENDED' && _jsx(Field, { label: t('tlContinuity'), children: (fid) => _jsx("input", { id: fid, value: amend.continuityRef, onChange: (e) => setAmend({ ...amend, continuityRef: e.target.value }), pattern: REF }) })] }) }), _jsxs(Section, { title: t('tlOffboardTitle'), children: [_jsx("p", { className: "muted", children: t('tlOffboardNote') }), _jsxs(Form, { busy: step.busy, confirm: true, submitLabel: t('tlOffboardDo'), onSubmit: () => send('offboard', off), children: [_jsx(Field, { label: t('tlExport'), children: (fid) => _jsx("input", { id: fid, value: off.exportRef, onChange: (e) => setOff({ ...off, exportRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tlRevocation'), children: (fid) => _jsx("input", { id: fid, value: off.revocationRef, onChange: (e) => setOff({ ...off, revocationRef: e.target.value }), required: true, pattern: REF }) })] })] })] })), _jsx(Section, { title: t('tlTimeline'), children: (v.timeline ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('tlTimeline'), head: [t('tlStatus'), t('tlBy'), t('tlWhen'), t('tlEvidence')], rows: (v.timeline ?? []).map((e, i) => [_jsx(Stage, { s: e.state }, `s${i}`), e.actor, when(e.at, lang), [e.evidenceRef, e.secondaryRef, e.reasonCode].filter(Boolean).join(' · ') || '—']) })) })] }))] }));
}
export function OrganisationsReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${O}/report`));
    return (_jsx(Page, { areaKey: "organisations", kind: "reports", title: t('reportsTitle', { area: t('nav.organisations') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('tlSummary'), children: [_jsxs("p", { className: "muted", children: [t('tlWatermark'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : '—'] }), _jsx(Table, { caption: t('tlSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('tlRepAll'), String(x.tenancies)], [t('tlRepAwaiting'), String(x.awaitingDecision)], [t('tls.REQUESTED'), String(x.requested)], [t('tls.VERIFIED'), String(x.verified)],
                            [t('tls.ACTIVE'), String(x.active)], [t('tls.SUSPENDED'), String(x.suspended)], [t('tlRepContinuity'), String(x.suspendedWithContinuity)], [t('tls.OFFBOARDED'), String(x.offboarded)], [t('tls.REJECTED'), String(x.rejected)],
                            [t('tlRepLatency'), x.meanHoursRequestToActive === null ? t('tlNotYet') : `${x.meanHoursRequestToActive} h`]] })] })) }) }));
}
