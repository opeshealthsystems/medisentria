import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, authFetch, getToken } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const A = '/administration/subscriptions';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const FEATURES = ['analytics_workspace', 'advanced_dashboards', 'api_access', 'bulk_export', 'research_workspace', 'custom_forms', 'sms_notifications'];
const CHECKS = ['analytics_workspace', 'api_access', 'statutory_reporting', 'urgent_alerts'];
const tone = (s) => (s === 'ACTIVE' ? 'success' : s === 'EXPIRED' ? 'danger' : 'info');
function EStatus({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`subs.${s}`), tone: tone(s) }); }
function FeaturePicker({ value, onChange }) {
    const { t } = useSession();
    return (_jsxs("fieldset", { children: [_jsx("legend", { children: t('subFeatures') }), FEATURES.map((f) => (_jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: value.includes(f), onChange: (e) => onChange(e.target.checked ? [...value, f] : value.filter((x) => x !== f)) }), " ", t(`subf.${f}`)] }, f)))] }));
}
export function SubscriptionsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const [filter, setFilter] = useState({ status: '', search: '' });
    const [applied, setApplied] = useState(filter);
    const list = usePagedList(`${A}/entitlements?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`);
    const sel = useAction();
    const today = new Date().toISOString().slice(0, 10);
    const [f, setF] = useState({ orgRef: '', planRef: '', planKind: 'SPONSORED', sponsorRef: '', contractRef: '', seats: '1', features: [], validFrom: today, validTo: '' });
    const doSelect = async () => {
        const body = { ...f, seats: Number(f.seats), sponsorRef: f.sponsorRef || null, contractRef: f.contractRef || null };
        const entitlementId = key.forContent(body);
        const v = await sel.run(() => api('POST', `${A}/entitlements`, { entitlementId, ...body }));
        if (v) {
            key.done();
            nav(paths.record('subscriptions', v.entitlementId));
        }
    };
    const exportCsv = async () => {
        const q = `${A}/entitlements/export?status=${encodeURIComponent(applied.status)}&search=${encodeURIComponent(applied.search)}`;
        const r = await authFetch(`/api/v1${q}`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
        if (!r.ok) {
            await sel.run(() => api('GET', q));
            return;
        }
        const url = URL.createObjectURL(await r.blob());
        const a = document.createElement('a');
        a.href = url;
        a.download = 'subscriptions.csv';
        a.click();
        URL.revokeObjectURL(url);
    };
    return (_jsxs(Page, { areaKey: "subscriptions", kind: "workspace", title: t('nav.subscriptions'), description: t('desc.subscriptions'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('subNote') }), can('administration.subscriptions.select') && (_jsxs(Section, { title: t('subSelect'), children: [_jsxs(Form, { busy: sel.busy, submitLabel: t('subSelectDo'), onSubmit: doSelect, children: [_jsx(Field, { label: t('subOrg'), children: (id) => _jsx("input", { id: id, value: f.orgRef, onChange: (e) => setF({ ...f, orgRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('subPlan'), children: (id) => _jsx("input", { id: id, value: f.planRef, onChange: (e) => setF({ ...f, planRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('subKind'), children: (id) => _jsx("select", { id: id, value: f.planKind, onChange: (e) => setF({ ...f, planKind: e.target.value }), children: ['SPONSORED', 'CONTRACTED'].map((k) => _jsx("option", { value: k, children: t(`subk.${k}`) }, k)) }) }), _jsx(Field, { label: t('subSponsor'), children: (id) => _jsx("input", { id: id, value: f.sponsorRef, onChange: (e) => setF({ ...f, sponsorRef: e.target.value }), required: f.planKind === 'SPONSORED', pattern: REF }) }), _jsx(Field, { label: t('subContract'), children: (id) => _jsx("input", { id: id, value: f.contractRef, onChange: (e) => setF({ ...f, contractRef: e.target.value }), required: f.planKind === 'CONTRACTED', pattern: REF }) }), _jsx(Field, { label: t('subSeats'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 1000000, value: f.seats, onChange: (e) => setF({ ...f, seats: e.target.value }), required: true }) }), _jsx(FeaturePicker, { value: f.features, onChange: (features) => setF({ ...f, features }) }), _jsx(Field, { label: t('subFrom'), children: (id) => _jsx("input", { id: id, type: "date", value: f.validFrom, onChange: (e) => setF({ ...f, validFrom: e.target.value }), required: true }) }), _jsx(Field, { label: t('subTo'), children: (id) => _jsx("input", { id: id, type: "date", value: f.validTo, onChange: (e) => setF({ ...f, validTo: e.target.value }), required: true }) })] }), sel.status] })), _jsxs(Section, { title: t('subList'), children: [_jsxs(Form, { busy: false, submitLabel: t('subFilterDo'), onSubmit: async () => setApplied(filter), children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => setFilter({ ...filter, status: e.target.value }), children: [_jsx("option", { value: "", children: t('subAny') }), ['SELECTED', 'APPROVED', 'ACTIVE', 'EXPIRED'].map((s) => _jsx("option", { value: s, children: t(`subs.${s}`) }, s))] }) }), _jsx(Field, { label: t('subSearch'), children: (id) => _jsx("input", { id: id, value: filter.search, maxLength: 100, onChange: (e) => setFilter({ ...filter, search: e.target.value }) }) })] }), _jsx("button", { className: "btn small", onClick: exportCsv, children: t('subExport') }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('subNone') }) : (_jsx(Table, { paged: true, caption: t('subList'), head: [t('subOrg'), t('subPlan'), t('subKind'), t('subSeats'), t('status'), t('subValidity'), t('actions')], rows: rows.map((x) => [x.orgRef, x.planRef, t(`subk.${x.planKind}`), String(x.seats), _jsx(EStatus, { s: x.status }, "s"), `${x.validFrom} – ${x.validTo}`, _jsx(Link, { className: "btn small", to: paths.record('subscriptions', x.entitlementId), children: t('openRecord') }, x.entitlementId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function SubscriptionsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const enc = encodeURIComponent(id ?? '');
    const w = useLoad(() => api('GET', `${A}/entitlements/${enc}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [acc, setAcc] = useState([]);
    const [decision, setDecision] = useState('');
    const [renew, setRenew] = useState({ validTo: '', contractRef: '' });
    const [chg, setChg] = useState(null);
    const [reason, setReason] = useState('');
    const v = cur ?? w.data;
    const post = async (path, body) => { const r = await step.run(() => api('POST', `${A}/entitlements/${enc}/${path}`, body)); if (r) {
        setCur(r);
        setAcc([]);
        setChg(null);
    } };
    const check = async () => { if (!v)
        return; setAcc(await Promise.all(CHECKS.map((c) => api('GET', `${A}/access?orgRef=${encodeURIComponent(v.orgRef)}&feature=${c}`)))); };
    const admin = can('administration.subscriptions.select'), approver = can('administration.subscriptions.approve');
    const c = chg ?? (v ? { seats: String(v.seats), features: v.features } : { seats: '1', features: [] });
    return (_jsxs(Page, { areaKey: "subscriptions", kind: "record", title: t('recordTitle', { area: t('nav.subscriptions') }), recordLabel: v ? v.orgRef : undefined, children: [_jsx(Async, { load: w, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.orgRef} · ${v.planRef}`, children: [v.paymentLapsed && _jsx(Notice, { kind: "warning", role: "status", children: t('subLapsedNote') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(EStatus, { s: v.status }) }), _jsx("dt", { children: t('subKind') }), _jsx("dd", { children: t(`subk.${v.planKind}`) }), _jsx("dt", { children: t('subSponsor') }), _jsx("dd", { children: v.sponsorRef ?? '—' }), _jsx("dt", { children: t('subContract') }), _jsx("dd", { children: v.contractRef ?? '—' }), _jsx("dt", { children: t('subSeats') }), _jsx("dd", { children: v.seats }), _jsx("dt", { children: t('subFeatures') }), _jsx("dd", { children: (v.features ?? []).map((x) => t(`subf.${x}`)).join(', ') }), _jsx("dt", { children: t('subValidity') }), _jsx("dd", { children: `${v.validFrom} – ${v.validTo}` }), _jsx("dt", { children: t('subDecision') }), _jsx("dd", { children: v.decisionRef ?? '—' })] }), _jsx("button", { className: "btn small", onClick: check, children: t('subCheckAccess') }), acc.length > 0 && (_jsx(Table, { caption: t('subAccess'), head: [t('subFeature'), t('status')], rows: acc.map((a) => [t(`subf.${a.feature}`), _jsx(StatusBadge, { text: a.allowed ? t('subAllowed') : `${reasonText(a.reasonCode, lang)} · ${t('subFallback')}`, tone: a.allowed ? 'success' : 'danger' }, "a")]) }))] }), v.status === 'SELECTED' && approver && (_jsxs(Section, { title: t('subApprove'), children: [_jsx("p", { className: "muted", children: t('subApproveHelp') }), _jsx(Form, { busy: step.busy, submitLabel: t('subApproveDo'), onSubmit: () => post('approve', { decisionRef: decision }), children: _jsx(Field, { label: t('subDecision'), children: (fid) => _jsx("input", { id: fid, value: decision, onChange: (e) => setDecision(e.target.value), required: true, pattern: REF }) }) })] })), v.status === 'APPROVED' && admin && (_jsx(Section, { title: t('subActivate'), children: _jsx("button", { className: "btn", disabled: step.busy, onClick: () => post('activate', {}), children: t('subActivateDo') }) })), v.status === 'ACTIVE' && admin && (_jsx(Section, { title: t('subRenew'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('subRenewDo'), onSubmit: () => post('renew', { validTo: renew.validTo, contractRef: renew.contractRef || null }), children: [_jsx(Field, { label: t('subTo'), children: (fid) => _jsx("input", { id: fid, type: "date", value: renew.validTo, onChange: (e) => setRenew({ ...renew, validTo: e.target.value }), required: true }) }), _jsx(Field, { label: t('subContract'), children: (fid) => _jsx("input", { id: fid, value: renew.contractRef, onChange: (e) => setRenew({ ...renew, contractRef: e.target.value }), pattern: REF }) })] }) })), v.status === 'ACTIVE' && approver && (_jsx(Section, { title: t('subChange'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('subChangeDo'), onSubmit: () => post('change', { seats: Number(c.seats), features: c.features, decisionRef: decision }), children: [_jsx(Field, { label: t('subSeats'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 1, max: 1000000, value: c.seats, onChange: (e) => setChg({ ...c, seats: e.target.value }), required: true }) }), _jsx(FeaturePicker, { value: c.features, onChange: (features) => setChg({ ...c, features }) }), _jsx(Field, { label: t('subDecision'), children: (fid) => _jsx("input", { id: fid, value: decision, onChange: (e) => setDecision(e.target.value), required: true, pattern: REF }) })] }) })), v.status !== 'EXPIRED' && admin && (_jsxs(Section, { title: t('subEnd'), children: [_jsx("p", { className: "muted", children: t('subEndHelp') }), _jsx(Field, { label: t('subReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), _jsxs("div", { className: "row-actions", children: [v.status === 'ACTIVE' && !v.paymentLapsed && _jsx("button", { className: "btn small", disabled: !reason || step.busy, onClick: () => post('payment-lapse', { reasonCode: reason }), children: t('subLapse') }), v.status === 'ACTIVE' && v.paymentLapsed && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => post('payment-restore', {}), children: t('subRestore') }), _jsx("button", { className: "btn small", disabled: !reason || step.busy, onClick: () => post('expire', { reasonCode: reason }), children: t('subExpire') })] })] })), step.status, _jsx(Section, { title: t('subTimeline'), children: _jsx(Table, { caption: t('subTimeline'), head: [t('what'), t('subRef'), t('subBy'), t('subWhen')], rows: (v.timeline ?? []).map((e) => [t(`sube.${e.kind}`), e.ref ?? '—', e.actor, when(e.at, lang)]) }) })] }))] }));
}
export function SubscriptionsReports() {
    const { t, lang } = useSession();
    const [period, setPeriod] = useState({ start: '', end: '' });
    const [applied, setApplied] = useState(period);
    const r = useLoad(() => api('GET', `${A}/report?periodStart=${encodeURIComponent(applied.start)}&periodEnd=${encodeURIComponent(applied.end)}`), [applied.start, applied.end]);
    return (_jsxs(Page, { areaKey: "subscriptions", kind: "reports", title: t('reportsTitle', { area: t('nav.subscriptions') }), children: [_jsx(Section, { title: t('subPeriod'), children: _jsxs(Form, { busy: false, submitLabel: t('subFilterDo'), onSubmit: async () => setApplied(period), children: [_jsx(Field, { label: t('subFrom'), children: (id) => _jsx("input", { id: id, type: "date", value: period.start, onChange: (e) => setPeriod({ ...period, start: e.target.value }) }) }), _jsx(Field, { label: t('subTo'), children: (id) => _jsx("input", { id: id, type: "date", value: period.end, onChange: (e) => setPeriod({ ...period, end: e.target.value }) }) })] }) }), _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('subSummary'), children: [_jsxs("p", { className: "muted", children: [t('subWatermark'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : t('subNoData'), " \u00B7 ", t('subDefinition'), ": ", x.definitionVersion, " \u00B7 ", x.periodStart, " \u2013 ", x.periodEnd] }), _jsx(Table, { caption: t('subSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('subrActiveTenants'), String(x.activeTenants)], [t('subrSponsoredSeats'), String(x.sponsoredSeats)], [t('subrContractedSeats'), String(x.contractedSeats)],
                                [t('subrEntitlements'), String(x.entitlements)], [t('subs.SELECTED'), String(x.selected)], [t('subs.APPROVED'), String(x.approved)], [t('subs.ACTIVE'), String(x.active)], [t('subs.EXPIRED'), String(x.expired)],
                                [t('subrLapsed'), String(x.paymentLapsed)], [t('subrExpiring', { n: x.expiringDays }), String(x.expiringSoon)]] })] })) })] }));
}
