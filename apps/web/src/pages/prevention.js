import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiText } from '../api';
import { reasonText } from '../codes';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const C = '/programmes/prevention-campaigns';
const AREA = 'programmesPreventionCampaigns';
const tone = (s) => (s === 'APPROVED' || s === 'CLOSED' ? 'success' : s === 'REJECTED' ? 'danger' : 'info');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`pcs.${s}`), tone: tone(s) }); }
/** A missing figure is shown as unavailable, never as zero. */
const pct = (v, na) => (v === null ? na : `${v} %`);
const REFRE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const OPAQUE = '[A-Za-z0-9_.:\\-]{1,255}';
/** A site is an activated facility of the registry, referenced as facility:<id>. */
const SITERE = 'facility:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
const CODERE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
function PlanForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const plan = useAction();
    const [f, setF] = useState({ campaignRef: '', name: '', interventionCode: '', roundRef: '', areaCode: '', ageBand: 'all', sex: 'all', populationYear: '', startsOn: '', endsOn: '' });
    const go = async () => {
        const campaignId = key.forContent(f);
        const v = await plan.run(() => api('POST', `${C}/campaigns`, { campaignId, ...f, populationYear: Number(f.populationYear) }));
        if (v) {
            key.done();
            onDone(v.campaignId);
        }
    };
    const text = (k, label, pattern) => (_jsx(Field, { label: t(label), children: (id) => _jsx("input", { id: id, value: f[k], onChange: (e) => setF({ ...f, [k]: e.target.value }), required: true, pattern: pattern, maxLength: 200 }) }));
    return (_jsxs(_Fragment, { children: [_jsxs(Form, { busy: plan.busy, submitLabel: t('pcPlanDo'), onSubmit: go, children: [text('campaignRef', 'pcRef', CODERE), text('name', 'pcName'), text('interventionCode', 'pcIntervention', CODERE), text('roundRef', 'pcRound', CODERE), text('areaCode', 'pcArea', CODERE), text('ageBand', 'pcAgeBand'), _jsx(Field, { label: t('pcSex'), children: (id) => _jsxs("select", { id: id, value: f.sex, onChange: (e) => setF({ ...f, sex: e.target.value }), children: [_jsx("option", { value: "all", children: t('pcSexAll') }), _jsx("option", { value: "female", children: t('pcSexFemale') }), _jsx("option", { value: "male", children: t('pcSexMale') })] }) }), _jsx(Field, { label: t('pcYear'), children: (id) => _jsx("input", { id: id, type: "number", min: 1900, max: 2200, value: f.populationYear, onChange: (e) => setF({ ...f, populationYear: e.target.value }), required: true }) }), _jsx(Field, { label: t('pcStarts'), children: (id) => _jsx("input", { id: id, type: "date", value: f.startsOn, onChange: (e) => setF({ ...f, startsOn: e.target.value }), required: true }) }), _jsx(Field, { label: t('pcEnds'), children: (id) => _jsx("input", { id: id, type: "date", value: f.endsOn, onChange: (e) => setF({ ...f, endsOn: e.target.value }), required: true }) })] }), plan.status] }));
}
export function PreventionWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const [status, setStatus] = useState('');
    const list = usePagedList(`${C}/campaigns${status ? `?status=${encodeURIComponent(status)}` : ''}`);
    return (_jsxs(Page, { areaKey: AREA, kind: "workspace", title: t(`nav.${AREA}`), description: t(`desc.${AREA}`), children: [_jsx(Notice, { kind: "info", role: "note", children: t('pcNote') }), can('programmes.prevention-campaigns.plan') && _jsx(Section, { title: t('pcPlanTitle'), children: _jsx(PlanForm, { onDone: (id) => nav(paths.record(AREA, id)) }) }), _jsxs(Section, { title: t('pcList'), children: [_jsx(Field, { label: t('pcStatus'), children: (id) => _jsxs("select", { id: id, value: status, onChange: (e) => setStatus(e.target.value), children: [_jsx("option", { value: "", children: t('pcAll') }), ['PLANNED', 'APPROVED', 'REJECTED', 'CLOSED'].map((s) => _jsx("option", { value: s, children: t(`pcs.${s}`) }, s))] }) }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('pcNone') }) : (_jsx(Table, { paged: true, caption: t('pcList'), head: [t('pcRef'), t('pcName'), t('pcRound'), t('pcIntervention'), t('pcCoverage'), t('pcStatus'), t('actions')], rows: rows.map((x) => [x.campaignRef, x.name, x.roundRef, x.interventionCode, pct(x.coveragePercent, t('pcNotAvailable')), _jsx(State, { s: x.status }, "s"), _jsx(Link, { className: "btn small", to: paths.record(AREA, x.campaignId), children: t('openRecord') }, x.campaignId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function PreventionRecordPage({ id }) {
    const { t, can } = useSession();
    const cid = encodeURIComponent(id ?? '');
    const camp = useLoad(() => api('GET', `${C}/campaigns/${cid}`), [id]);
    const step = useAction();
    const keys = { alloc: useRequestKey(), deliver: useRequestKey() };
    const [cur, setCur] = useState(null);
    const [approval, setApproval] = useState('');
    const [al, setAl] = useState({ siteRef: '', lotRef: '', supervisor: '', quantity: '' });
    const [dv, setDv] = useState({ allocationId: '', deliveryRef: '', evidenceKind: 'AGGREGATE', cohortRef: '', personsReached: '1', quantity: '1', day: '' });
    const [unused, setUnused] = useState({});
    const [reason, setReason] = useState('');
    const [review, setReview] = useState('');
    const [voidReason, setVoidReason] = useState({});
    const v = cur ?? camp.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${C}/campaigns/${cid}/${path}`, body ?? {})); if (r) {
        setCur(r);
        after?.();
    } };
    const live = v && v.status !== 'CLOSED';
    const na = t('pcNotAvailable');
    const ind = dv.evidenceKind === 'INDIVIDUAL';
    return (_jsxs(Page, { areaKey: AREA, kind: "record", title: t('recordTitle', { area: t(`nav.${AREA}`) }), recordLabel: v ? `${v.campaignRef} ${v.name}` : undefined, children: [_jsx(Async, { load: camp, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.campaignRef} · ${v.name}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('pcStatus') }), _jsx("dd", { children: _jsx(State, { s: v.status }) }), _jsx("dt", { children: t('pcIntervention') }), _jsx("dd", { children: v.interventionCode }), _jsx("dt", { children: t('pcRound') }), _jsx("dd", { children: v.roundRef }), _jsx("dt", { children: t('pcCohort') }), _jsx("dd", { children: `${v.areaCode} · ${v.ageBand} · ${v.sex} · ${v.populationYear}` }), _jsx("dt", { children: t('pcStarts') }), _jsx("dd", { children: v.startsOn }), _jsx("dt", { children: t('pcEnds') }), _jsx("dd", { children: v.endsOn }), _jsx("dt", { children: t('pcPlanner') }), _jsx("dd", { children: v.plannedBy }), _jsx("dt", { children: t('pcApprovedBy') }), _jsx("dd", { children: v.approvedBy ?? '—' }), _jsx("dt", { children: t('pcDenominator') }), _jsx("dd", { children: v.denominator === null ? na : String(v.denominator) }), _jsx("dt", { children: t('pcReachedAggregate') }), _jsx("dd", { children: v.personsAggregate }), _jsx("dt", { children: t('pcReachedIndividual') }), _jsx("dd", { children: v.personsIndividual }), _jsx("dt", { children: t('pcCoverage') }), _jsx("dd", { children: pct(v.coveragePercent, na) }), _jsx("dt", { children: t('pcReviewIs') }), _jsx("dd", { children: v.reviewRef ?? '—' })] }), v.denominator === null && _jsx(Notice, { kind: "info", role: "note", children: t('pcNoDenominator') }), v.reachExceedsDenominator && _jsx(Notice, { kind: "info", role: "note", children: t('pcReachExceeds') }), v.status === 'PLANNED' && can('programmes.prevention-campaigns.approve') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('pcApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value), pattern: REFRE }) }), _jsxs("div", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: () => send('decision', { decision: 'APPROVE', approvalRef: approval }), children: t('pcApprove') }), _jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: () => send('decision', { decision: 'REJECT', approvalRef: approval }), children: t('pcReject') })] })] })), step.status] }), _jsxs(Section, { title: t('pcAllocations'), children: [(v.allocations ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('pcAllocations'), head: [t('pcSite'), t('pcLot'), t('pcSupervisor'), t('pcQuantity'), t('pcDelivered'), t('pcUnused'), t('pcWrittenOff'), t('pcUnaccounted'), t('actions')], rows: (v.allocations ?? []).map((a) => [a.siteRef, a.lotRef, a.supervisor, String(a.quantity), String(a.delivered), String(a.unusedReturned), String(a.writtenOff), String(a.unaccounted),
                                    a.reconciled ? _jsx(StatusBadge, { text: t('pcReconciled'), tone: "success" }, "r") : live && can('programmes.prevention-campaigns.reconcile') ? (_jsxs("span", { className: "row-actions", children: [_jsx("input", { "aria-label": `${t('pcUnused')} ${a.siteRef}`, type: "number", min: 0, value: unused[a.allocationId] ?? '', onChange: (e) => setUnused({ ...unused, [a.allocationId]: e.target.value }) }), _jsx("button", { className: "btn small", disabled: step.busy || unused[a.allocationId] === undefined || unused[a.allocationId] === '', onClick: () => send('reconcile', { allocationId: a.allocationId, unusedReturned: Number(unused[a.allocationId]), reasonCode: reason || null }), children: t('pcReconcile') })] }, "b")) : '']) })), live && can('programmes.prevention-campaigns.reconcile') && (v.allocations ?? []).some((a) => !a.reconciled) && _jsx(Field, { label: t('pcWriteOffReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODERE }) }), live && v.status === 'APPROVED' && can('programmes.prevention-campaigns.allocate') && (_jsxs(Form, { busy: step.busy, submitLabel: t('pcAllocate'), onSubmit: () => send('allocations', { allocationId: keys.alloc.forContent(al), ...al, quantity: Number(al.quantity) }, () => { keys.alloc.done(); setAl({ siteRef: '', lotRef: '', supervisor: '', quantity: '' }); }), children: [_jsx(Field, { label: t('pcSite'), children: (fid) => _jsx("input", { id: fid, value: al.siteRef, onChange: (e) => setAl({ ...al, siteRef: e.target.value }), required: true, pattern: SITERE, placeholder: "facility:\u2026", "aria-describedby": "pc-site-hint" }) }), _jsx("p", { id: "pc-site-hint", className: "muted", children: t('pcSiteHint') }), _jsx(Field, { label: t('pcLot'), children: (fid) => _jsx("input", { id: fid, value: al.lotRef, onChange: (e) => setAl({ ...al, lotRef: e.target.value }), required: true, pattern: OPAQUE }) }), _jsx(Field, { label: t('pcSupervisor'), children: (fid) => _jsx("input", { id: fid, value: al.supervisor, onChange: (e) => setAl({ ...al, supervisor: e.target.value }), required: true, pattern: OPAQUE }) }), _jsx(Field, { label: t('pcQuantity'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 1, value: al.quantity, onChange: (e) => setAl({ ...al, quantity: e.target.value }), required: true }) })] }))] }), _jsxs(Section, { title: t('pcDeliveries'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('pcDeliveryNote') }), (v.deliveries ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('pcDeliveries'), head: [t('pcDay'), t('pcSite'), t('pcKind'), t('pcDeliveryRef'), t('pcCohortRef'), t('pcPersons'), t('pcQuantity'), t('pcStatus')], rows: (v.deliveries ?? []).map((d) => {
                                    const reconciled = (v.allocations ?? []).find((a) => a.allocationId === d.allocationId)?.reconciled ?? false;
                                    const status = d.voided ? _jsx(StatusBadge, { text: `${t('pcVoided')}: ${d.voidReason ?? ''}`, tone: "danger" }, "v")
                                        : live && !reconciled && can('programmes.prevention-campaigns.void') ? (_jsxs("span", { className: "row-actions", children: [_jsx("input", { "aria-label": `${t('pcVoidReason')} ${d.deliveryRef}`, value: voidReason[d.deliveryId] ?? '', onChange: (e) => setVoidReason({ ...voidReason, [d.deliveryId]: e.target.value }), pattern: CODERE }), _jsx(ConfirmButton, { className: "btn small", label: t('pcVoid'), disabled: step.busy || !voidReason[d.deliveryId], onConfirm: () => send('voids', { deliveryId: d.deliveryId, reasonCode: voidReason[d.deliveryId] }) })] }, "a")) : _jsx(StatusBadge, { text: t('pcCounted'), tone: "success" }, "k");
                                    return [d.day, (v.allocations ?? []).find((a) => a.allocationId === d.allocationId)?.siteRef ?? '', t(`pcs.${d.evidenceKind}`), d.deliveryRef, d.cohortRef ?? '—', String(d.personsReached), String(d.quantity), status];
                                }) })), live && can('programmes.prevention-campaigns.deliver') && (v.allocations ?? []).length > 0 && (_jsxs(Form, { busy: step.busy, submitLabel: t('pcRecord'), onSubmit: () => send('deliveries', { deliveryId: keys.deliver.forContent(dv), allocationId: dv.allocationId, deliveryRef: dv.deliveryRef, evidenceKind: dv.evidenceKind, cohortRef: ind ? dv.cohortRef : null, personsReached: ind ? 1 : Number(dv.personsReached), quantity: Number(dv.quantity), day: dv.day }, () => { keys.deliver.done(); setDv({ ...dv, deliveryRef: '', cohortRef: '', personsReached: '1', quantity: '1' }); }), children: [_jsx(Field, { label: t('pcSite'), children: (fid) => _jsxs("select", { id: fid, value: dv.allocationId, onChange: (e) => setDv({ ...dv, allocationId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), (v.allocations ?? []).map((a) => _jsx("option", { value: a.allocationId, children: `${a.siteRef} / ${a.lotRef}` }, a.allocationId))] }) }), _jsx(Field, { label: t('pcKind'), children: (fid) => _jsxs("select", { id: fid, value: dv.evidenceKind, onChange: (e) => setDv({ ...dv, evidenceKind: e.target.value }), children: [_jsx("option", { value: "AGGREGATE", children: t('pcs.AGGREGATE') }), _jsx("option", { value: "INDIVIDUAL", children: t('pcs.INDIVIDUAL') })] }) }), _jsx(Field, { label: t('pcDeliveryRef'), children: (fid) => _jsx("input", { id: fid, value: dv.deliveryRef, onChange: (e) => setDv({ ...dv, deliveryRef: e.target.value }), required: true, pattern: REFRE }) }), ind ? _jsx(Field, { label: t('pcCohortRef'), children: (fid) => _jsx("input", { id: fid, value: dv.cohortRef, onChange: (e) => setDv({ ...dv, cohortRef: e.target.value }), required: true, pattern: OPAQUE }) })
                                        : _jsx(Field, { label: t('pcPersons'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 1, value: dv.personsReached, onChange: (e) => setDv({ ...dv, personsReached: e.target.value }), required: true }) }), _jsx(Field, { label: t('pcQuantity'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 1, value: dv.quantity, onChange: (e) => setDv({ ...dv, quantity: e.target.value }), required: true }) }), _jsx(Field, { label: t('pcDay'), children: (fid) => _jsx("input", { id: fid, type: "date", value: dv.day, onChange: (e) => setDv({ ...dv, day: e.target.value }), required: true }) })] }))] }), live && v.status === 'APPROVED' && can('programmes.prevention-campaigns.close') && (_jsxs(Section, { title: t('pcClose'), children: [_jsx(Field, { label: t('pcReviewRef'), children: (fid) => _jsx("input", { id: fid, value: review, onChange: (e) => setReview(e.target.value), pattern: REFRE }) }), _jsx("div", { className: "row-actions", children: _jsx(ConfirmButton, { className: "btn small", label: t('pcCloseDo'), disabled: !review || step.busy, onConfirm: () => send('close', { reviewRef: review }) }) })] }))] }))] }));
}
function Exports() {
    const { t, can } = useSession();
    const canRequest = can('programmes.prevention-campaigns.export.request'), canDecide = can('programmes.prevention-campaigns.export.decide');
    const list = usePagedList(canRequest ? `${C}/exports` : null);
    const step = useAction();
    const key = useRequestKey();
    const [recipient, setRecipient] = useState('');
    const [approval, setApproval] = useState('');
    const rows = list.data ?? [];
    const reload = async () => { list.reload(); };
    const download = async (e) => {
        const text = await step.run(() => apiText(`${C}/exports/${encodeURIComponent(e.exportId)}/download`));
        if (text === undefined || text === null)
            return;
        const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
        const a = document.createElement('a');
        a.href = url;
        a.download = `prevention-coverage-${e.exportId}.csv`;
        a.click();
        URL.revokeObjectURL(url);
    };
    if (!canRequest)
        return null;
    return (_jsxs(Section, { title: t('pcExports'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('pcExportNote') }), _jsx(Form, { busy: step.busy, submitLabel: t('pcExportRequest'), onSubmit: async () => { const r = await step.run(() => api('POST', `${C}/exports`, { exportId: key.forContent({ recipient }), recipientRef: recipient })); if (r) {
                    key.done();
                    setRecipient('');
                    await reload();
                } }, children: _jsx(Field, { label: t('pcRecipient'), children: (fid) => _jsx("input", { id: fid, value: recipient, onChange: (e) => setRecipient(e.target.value), required: true, pattern: REFRE }) }) }), canDecide && rows.some((e) => e.state === 'REQUESTED') && _jsx(Field, { label: t('pcApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value), pattern: REFRE }) }), step.status, list.error && _jsxs("div", { role: "alert", className: "notice error", children: [list.error, " ", _jsx("button", { className: "btn small", onClick: list.reload, children: t('retry') })] }), list.loading && _jsx("p", { className: "muted", role: "status", children: t('loading') }), !list.error && !list.loading && rows.length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : rows.length === 0 ? null : (_jsx(Table, { paged: true, caption: t('pcExports'), head: [t('pcRecipient'), t('pcStatus'), t('pcRequestedBy'), t('pcApprovedBy'), t('pcHash'), t('actions')], rows: rows.map((e) => [e.recipientRef, t(`pcs.${e.state}`), e.requestedBy, e.decidedBy ?? '—', e.contentHash.slice(0, 12),
                    e.state === 'APPROVED' ? _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => download(e), children: t('pcDownload') }, "d")
                        : e.state === 'REQUESTED' && canDecide ? (_jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: async () => { if (await step.run(() => api('POST', `${C}/exports/${encodeURIComponent(e.exportId)}/decision`, { decision: 'APPROVE', approvalRef: approval })))
                                        await reload(); }, children: t('pcApprove') }), _jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: async () => { if (await step.run(() => api('POST', `${C}/exports/${encodeURIComponent(e.exportId)}/decision`, { decision: 'REJECT', approvalRef: approval })))
                                        await reload(); }, children: t('pcReject') })] }, "x")) : '']) })), _jsx(Pager, { list: list, count: rows.length })] }));
}
export function PreventionReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${C}/report`));
    const na = t('pcNotAvailable');
    return (_jsx(Page, { areaKey: AREA, kind: "reports", title: t('reportsTitle', { area: t(`nav.${AREA}`) }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('pcByRound'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('pcCoverageNote') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('pcDefinition') }), _jsx("dd", { children: x.definitionVersion }), _jsx("dt", { children: t('pcFreshness') }), _jsx("dd", { children: t(`pcs.${x.freshness}`) }), _jsx("dt", { children: t('pcWatermark') }), _jsx("dd", { children: x.sourceWatermark ?? na })] }), (x.rounds ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('pcNone') }) : (_jsx(Table, { caption: t('pcByRound'), head: [t('pcRound'), t('pcCampaigns'), t('pcQuantity'), t('pcDelivered'), t('pcUnused'), t('pcWrittenOff'), t('pcUnaccounted'), t('pcReachedAggregate'), t('pcReachedIndividual'), t('pcDenominator'), t('pcCoverage'), t('pcVariance')], rows: (x.rounds ?? []).map((o) => [o.roundRef, `${o.closed} / ${o.campaigns}`, String(o.allocated), String(o.delivered), String(o.unusedReturned), String(o.writtenOff), String(o.unaccounted), String(o.personsAggregate), String(o.personsIndividual),
                                    o.denominator === null ? na : String(o.denominator), pct(o.coveragePercent, na), pct(o.deliveryVariancePercent, na)]) }))] }), _jsx(Section, { title: t('pcExceptions'), children: (x.exceptions ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('pcNoExceptions') }) : (_jsx(Table, { caption: t('pcExceptions'), head: [t('pcRef'), t('pcSite'), t('pcLot'), t('pcQuantity'), t('pcDifference'), t('what'), t('pcReason')], rows: (x.exceptions ?? []).map((e) => [e.campaignRef, e.siteRef ?? '—', e.lotRef ?? '—', String(e.quantity), String(e.difference), reasonText(e.code, lang), e.reasonCode ?? '—']) })) }), _jsx(Exports, {})] })) }) }));
}
