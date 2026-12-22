import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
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
import { ExportCsv } from '../components/ExportCsv';
const A = '/surveillance/antimicrobial-resistance';
const AREA = 'surveillanceAntimicrobialResistance';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const UUID_RE = '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
const SCOPE_RE = `scope:national|facility:${UUID_RE}`;
const tone = (s) => (s === 'VALIDATED' || s === 'APPROVED' ? 'success' : s === 'QUARANTINED' || s === 'RETURNED' ? 'warning' : s === 'REJECTED' ? 'danger' : 'info');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`amrs.${s}`), tone: tone(s) }); }
const pct = (v) => (v === null ? '—' : `${v} %`);
const thisMonth = () => new Date().toISOString().slice(0, 7);
export function AntimicrobialResistanceWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const [filter, setFilter] = useState({ period: thisMonth(), status: '', search: '' });
    const list = usePagedList(`${A}/observations?period=${encodeURIComponent(filter.period)}${filter.status ? `&state=${filter.status}` : ''}`);
    const recv = useAction();
    const [f, setF] = useState({ labResultId: '', isolateRef: '', organismCode: '', antimicrobialCode: '', method: '', breakpointVersion: '', interpretation: 'R', collectedOn: new Date().toISOString().slice(0, 10), facilityRef: '' });
    const doReceive = async () => {
        const observationId = key.forContent(f);
        const v = await recv.run(() => api('POST', `${A}/observations`, { observationId, ...f, method: f.method || null, breakpointVersion: f.breakpointVersion || null, facilityRef: f.facilityRef || null }));
        if (v) {
            key.done();
            nav(paths.record(AREA, v.observationId));
        }
    };
    const q = filter.search.trim().toLowerCase();
    return (_jsxs(Page, { areaKey: AREA, kind: "workspace", title: t('nav.surveillanceAntimicrobialResistance'), description: t('desc.surveillanceAntimicrobialResistance'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('amrNote') }), _jsx(Section, { title: t('amrFilter'), children: _jsxs("div", { className: "row-actions", children: [_jsx(Field, { label: t('amrPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: filter.period, onChange: (e) => setFilter({ ...filter, period: e.target.value }) }) }), _jsx(Field, { label: t('amrStatus'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => setFilter({ ...filter, status: e.target.value }), children: [_jsx("option", { value: "", children: t('amrAll') }), ['RECEIVED', 'QUARANTINED', 'VALIDATED', 'REJECTED'].map((s) => _jsx("option", { value: s, children: t(`amrs.${s}`) }, s))] }) }), _jsx(Field, { label: t('amrSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: filter.search, onChange: (e) => setFilter({ ...filter, search: e.target.value }) }) })] }) }), can('surveillance.antimicrobial-resistance.receive') && (_jsxs(Section, { title: t('amrReceive'), children: [_jsxs(Form, { busy: recv.busy, submitLabel: t('amrReceiveDo'), onSubmit: doReceive, children: [_jsx(Field, { label: t('amrLabResult'), children: (id) => _jsx("input", { id: id, value: f.labResultId, onChange: (e) => setF({ ...f, labResultId: e.target.value }), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }), _jsx(Field, { label: t('amrIsolate'), children: (id) => _jsx("input", { id: id, value: f.isolateRef, onChange: (e) => setF({ ...f, isolateRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('amrOrganism'), hint: t('amrOrganismHint'), children: (id) => _jsx("input", { id: id, value: f.organismCode, onChange: (e) => setF({ ...f, organismCode: e.target.value }), required: true, pattern: "[0-9]{6,18}" }) }), _jsx(Field, { label: t('amrDrug'), hint: t('amrDrugHint'), children: (id) => _jsx("input", { id: id, value: f.antimicrobialCode, onChange: (e) => setF({ ...f, antimicrobialCode: e.target.value }), required: true, pattern: "[A-Z][0-9]{2}[A-Z]{2}[0-9]{2}" }) }), _jsx(Field, { label: t('amrMethod'), children: (id) => _jsxs("select", { id: id, value: f.method, onChange: (e) => setF({ ...f, method: e.target.value }), children: [_jsx("option", { value: "", children: t('amrNotGiven') }), ['DISK_DIFFUSION', 'BROTH_MICRODILUTION', 'GRADIENT_STRIP', 'AUTOMATED'].map((m) => _jsx("option", { value: m, children: t(`amrm.${m}`) }, m))] }) }), _jsx(Field, { label: t('amrBreakpoint'), children: (id) => _jsx("input", { id: id, value: f.breakpointVersion, onChange: (e) => setF({ ...f, breakpointVersion: e.target.value }), pattern: REF }) }), _jsx(Field, { label: t('amrInterp'), children: (id) => _jsx("select", { id: id, value: f.interpretation, onChange: (e) => setF({ ...f, interpretation: e.target.value }), children: ['S', 'I', 'R'].map((m) => _jsx("option", { value: m, children: t(`amri.${m}`) }, m)) }) }), _jsx(Field, { label: t('amrCollected'), children: (id) => _jsx("input", { id: id, type: "date", value: f.collectedOn, onChange: (e) => setF({ ...f, collectedOn: e.target.value }), required: true }) }), _jsx(Field, { label: t('amrFacility'), hint: t('amrFacilityHint'), children: (id) => _jsx("input", { id: id, value: f.facilityRef, onChange: (e) => setF({ ...f, facilityRef: e.target.value }), pattern: UUID_RE }) })] }), recv.status] })), _jsxs(Section, { title: t('amrList'), children: [_jsx(Async, { load: list, children: (rows) => {
                            const shown = rows.filter((x) => !q || `${x.isolateRef} ${x.organismCode} ${x.antimicrobialCode}`.toLowerCase().includes(q));
                            const open = rows.filter((x) => x.state === 'QUARANTINED' || x.state === 'RECEIVED').length;
                            return (_jsxs(_Fragment, { children: [_jsx("p", { className: "muted", children: t(list.hasMore ? 'amrOpenExceptionsPartial' : 'amrOpenExceptions', { n: open }) }), shown.length === 0 ? _jsx("p", { className: "muted", children: t('amrNone') }) : (_jsx(Table, { paged: true, caption: t('amrList'), head: [t('amrIsolate'), t('amrOrganism'), t('amrDrug'), t('amrInterp'), t('amrStatus'), t('amrReceivedAt'), t('amrOpen')], rows: shown.map((x) => [x.isolateRef, x.organismCode, x.antimicrobialCode, t(`amri.${x.interpretation}`), _jsx(State, { s: x.state }, "s"), when(x.receivedAt, lang), _jsx(Link, { className: "btn small", to: paths.record(AREA, x.observationId), children: t('openRecord') }, x.observationId)]) }))] }));
                        } }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function AntimicrobialResistanceRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const ob = useLoad(() => api('GET', `${A}/observations/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [reason, setReason] = useState('');
    const [confirm, setConfirm] = useState(null);
    const v = cur ?? ob.data;
    const go = async (decision) => {
        const r = await step.run(() => api('POST', `${A}/observations/${encodeURIComponent(id ?? '')}/validation`, { decision, reasonCode: decision === 'REJECT' ? reason : null }));
        setConfirm(null);
        if (r)
            setCur(r);
    };
    return (_jsxs(Page, { areaKey: AREA, kind: "record", title: t('recordTitle', { area: t('nav.surveillanceAntimicrobialResistance') }), recordLabel: v ? `${v.isolateRef} ${v.antimicrobialCode}` : undefined, children: [_jsx(Async, { load: ob, children: () => null }), v && (_jsxs(Section, { title: `${v.isolateRef} · ${v.organismCode} · ${v.antimicrobialCode}`, children: [_jsx(Notice, { kind: "info", role: "note", children: t('amrNote') }), v.quarantineReason && _jsx(Notice, { kind: "warning", role: "status", children: t('amrQuarantined', { reason: reasonText(v.quarantineReason, lang) }) }), v.labResultEffective === false && _jsx(Notice, { kind: "warning", role: "status", children: reasonText('LAB_RESULT_SUPERSEDED', lang) }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('amrStatus') }), _jsxs("dd", { children: [_jsx(State, { s: v.state }), v.duplicate ? ` ${t('amrDuplicate')}` : ''] }), _jsx("dt", { children: t('amrCounted') }), _jsx("dd", { children: v.counted ? t('amrYes') : t('amrNo') }), _jsx("dt", { children: t('amrOrganism') }), _jsxs("dd", { children: [v.organismCode, " (", reasonText(v.organismCodeSet, lang), ")"] }), _jsx("dt", { children: t('amrDrug') }), _jsxs("dd", { children: [v.antimicrobialCode, " (", reasonText(v.antimicrobialCodeSet, lang), ")"] }), _jsx("dt", { children: t('amrMethod') }), _jsx("dd", { children: v.method ? t(`amrm.${v.method}`) : t('amrNotGiven') }), _jsx("dt", { children: t('amrBreakpoint') }), _jsx("dd", { children: v.breakpointVersion ?? t('amrNotGiven') }), _jsx("dt", { children: t('amrInterp') }), _jsx("dd", { children: t(`amri.${v.interpretation}`) }), _jsx("dt", { children: t('amrCollected') }), _jsx("dd", { children: v.collectedOn }), _jsx("dt", { children: t('amrLabResult') }), _jsx("dd", { children: v.labResultId }), _jsx("dt", { children: t('amrReceivedAt') }), _jsxs("dd", { children: [when(v.receivedAt, lang), " \u00B7 ", v.receivedBy] }), _jsx("dt", { children: t('amrValidatedAt') }), _jsxs("dd", { children: [v.validatedAt ? `${when(v.validatedAt, lang)} · ${v.validatedBy}` : '—', v.reasonCode ? ` (${v.reasonCode})` : ''] })] }), (v.state === 'RECEIVED' || v.state === 'QUARANTINED') && can('surveillance.antimicrobial-resistance.validate') && (_jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'RECEIVED' && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => setConfirm('VALIDATE'), children: t('amrValidate') }), _jsx(Field, { label: t('amrRejectReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), _jsx("button", { className: "btn small", disabled: !reason || step.busy, onClick: () => setConfirm('REJECT'), children: t('amrReject') })] })), confirm && (_jsxs(Notice, { kind: "info", role: "dialog", label: t('amrConfirm'), children: [_jsx("p", { children: t(confirm === 'VALIDATE' ? 'amrConfirmValidate' : 'amrConfirmReject') }), _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: step.busy, onClick: () => go(confirm), children: t('amrConfirm') }), _jsx("button", { className: "btn small", onClick: () => setConfirm(null), children: t('amrCancel') })] })] })), step.status] }))] }));
}
function Rates({ a }) {
    const { t } = useSession();
    return (_jsx(Table, { caption: `${a.scopeRef} · ${a.period}`, head: [t('amrOrganism'), t('amrDrug'), t('amrTested'), t('amrResistant'), t('amrIntermediate'), t('amrSusceptible'), t('amrRate')], rows: (a.rows ?? []).map((r) => [r.organismCode, r.antimicrobialCode, String(r.tested), String(r.resistant), String(r.intermediate), String(r.susceptible), pct(r.resistancePercent)]) }));
}
export function AntimicrobialResistanceReports() {
    const { t, lang, can } = useSession();
    const key = useRequestKey();
    const [period, setPeriod] = useState(thisMonth());
    const r = useLoad(() => api('GET', `${A}/report?period=${encodeURIComponent(period)}`), [period]);
    const aggs = usePagedList(`${A}/aggregates`);
    const submit = useAction();
    const decide = useAction();
    const [sf, setSf] = useState({ scopeRef: '', definitionVersion: 'FIRST_ISOLATE_MONTHLY_V1' });
    const [approval, setApproval] = useState('');
    const doSubmit = async () => { const body = { period, ...sf }; const aggregateId = key.forContent(body); const v = await submit.run(() => api('POST', `${A}/aggregates`, { aggregateId, ...body })); if (v) {
        key.done();
        aggs.reload();
        r.reload();
    } };
    const doDecide = async (id, decision) => { const v = await decide.run(() => api('POST', `${A}/aggregates/${id}/decision`, { decision, approvalRef: approval })); if (v) {
        aggs.reload();
        r.reload();
    } };
    return (_jsxs(Page, { areaKey: AREA, kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceAntimicrobialResistance') }), children: [_jsx(Notice, { kind: "info", role: "note", children: t('amrNote') }), _jsx(Field, { label: t('amrPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: period, onChange: (e) => setPeriod(e.target.value) }) }), _jsx(ExportCsv, { path: `${A}/report/export?period=${encodeURIComponent(period)}`, filename: "antimicrobial-resistance-report.csv" }), _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('amrCompleteness'), children: _jsx(Table, { caption: t('amrCompleteness'), head: [t('amrWhat'), t('amrCount')], rows: [[t('amrReceivedCount'), String(x.completeness?.received)], [t('amrQuarantinedCount'), String(x.completeness?.quarantined)], [t('amrPending'), String(x.completeness?.pendingValidation)],
                                    [t('amrValidatedCount'), String(x.completeness?.validated)], [t('amrRejectedCount'), String(x.completeness?.rejected)], [t('amrDuplicates'), String(x.completeness?.duplicates)], [t('amrCountedCount'), String(x.completeness?.counted)],
                                    [t('amrCompletenessPct'), pct(x.completeness?.completenessPercent)], [t('amrAwaiting'), String(x.awaitingApproval)]] }) }), _jsx(Section, { title: t('amrApprovedRates'), children: (x.approved ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('amrNoApproved') }) : (x.approved ?? []).map((a) => _jsx(Rates, { a: a }, a.aggregateId)) })] })) }), can('surveillance.antimicrobial-resistance.aggregate.submit') && (_jsxs(Section, { title: t('amrSubmit'), children: [_jsxs(Form, { busy: submit.busy, submitLabel: t('amrSubmitDo'), onSubmit: doSubmit, children: [_jsx(Field, { label: t('amrScope'), hint: t('amrScopeHint'), children: (id) => _jsx("input", { id: id, value: sf.scopeRef, onChange: (e) => setSf({ ...sf, scopeRef: e.target.value }), required: true, pattern: SCOPE_RE, placeholder: "scope:national" }) }), _jsx(Field, { label: t('amrDefinition'), children: (id) => _jsx("select", { id: id, value: sf.definitionVersion, onChange: (e) => setSf({ ...sf, definitionVersion: e.target.value }), children: _jsx("option", { value: "FIRST_ISOLATE_MONTHLY_V1", children: t('amrDefFirstIsolate') }) }) })] }), submit.status] })), _jsxs(Section, { title: t('amrAggregates'), children: [can('surveillance.antimicrobial-resistance.aggregate.decide') && _jsx(Field, { label: t('amrApprovalRef'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value), pattern: REF }) }), _jsx(Async, { load: aggs, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('amrNone') }) : (_jsx(Table, { paged: true, caption: t('amrAggregates'), head: [t('amrPeriod'), t('amrScope'), t('amrCount'), t('amrStatus'), t('amrSubmittedAt'), t('amrActions')], rows: rows.map((a) => [a.period, a.scopeRef, String(a.observations), _jsx(State, { s: a.state }, "s"), when(a.createdAt, lang),
                                a.state === 'SUBMITTED' && can('surveillance.antimicrobial-resistance.aggregate.decide') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(a.aggregateId, 'APPROVE'), children: t('amrApprove') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(a.aggregateId, 'RETURN'), children: t('amrReturn') })] }, "a") : '']) })) }), _jsx(Pager, { list: aggs, count: aggs.data?.length ?? 0 }), decide.status] })] }));
}
