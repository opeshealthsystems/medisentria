import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, uuid, when, Notice, FilterBar, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { isoDate, oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const C = '/logistics/commodities';
const REF = '[A-Za-z0-9_.:\\-]{1,255}';
const NOTE = '[A-Za-z0-9_.:/#\\-]{1,200}';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const UNIT = '[A-Za-z0-9_]{1,30}';
const STATUSES = ['UNIT_NOT_APPROVED', 'STALE', 'STOCKOUT', 'EXPIRED', 'EXPIRY_RISK', 'OK'];
const tone = (s) => (['STOCKOUT', 'EXPIRED', 'DISCREPANCY', 'REJECTED', 'DECLINED', 'UNDERSTOCK'].includes(s) ? 'danger'
    : ['STALE', 'EXPIRY_RISK', 'UNIT_NOT_APPROVED', 'PROPOSED', 'REQUESTED', 'OVERSTOCK', 'UNKNOWN'].includes(s) ? 'warning'
        : ['OK', 'APPROVED', 'ACCEPTED', 'RECONCILED', 'ADEQUATE', 'NORMALIZED'].includes(s) ? 'success' : 'info');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`cmds.${s}`), tone: tone(s) }); }
const num = (v, unit) => (v === null || v === undefined ? '—' : `${v}${unit ? ` ${unit}` : ''}`);
function Text({ label, value, set, pattern, type, required = true }) {
    return _jsx(Field, { label: label, children: (id) => _jsx("input", { id: id, type: type, value: value, onChange: (e) => set(e.target.value), required: required, pattern: pattern, step: type === 'number' ? 'any' : undefined }) });
}
function SnapshotForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const empty = { productCode: '', lotRef: '', locationRef: '', quantity: '', unit: '', observedAt: '', sourceVersion: '', expiryDate: '', avgDailyUse: '' };
    const [f, setF] = useState(empty);
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('cmdReceiveDo'), onSubmit: async () => {
            const body = { snapshotId: key.forContent(f), productCode: f.productCode, lotRef: f.lotRef, locationRef: f.locationRef, quantity: Number(f.quantity), unit: f.unit, observedAt: new Date(f.observedAt).toISOString(),
                sourceVersion: Number(f.sourceVersion), expiryDate: f.expiryDate || null, avgDailyUse: f.avgDailyUse === '' ? null : Number(f.avgDailyUse) };
            if (await act.run(() => api('POST', `${C}/snapshots`, body))) {
                key.done();
                setF(empty);
                onDone();
            }
        }, children: [_jsx(Text, { label: t('cmdProduct'), value: f.productCode, set: (v) => setF({ ...f, productCode: v }), pattern: CODE }), _jsx(Text, { label: t('cmdLot'), value: f.lotRef, set: (v) => setF({ ...f, lotRef: v }), pattern: REF }), _jsx(Text, { label: t('cmdLocation'), value: f.locationRef, set: (v) => setF({ ...f, locationRef: v }), pattern: REF }), _jsx(Text, { label: t('cmdQuantity'), value: f.quantity, set: (v) => setF({ ...f, quantity: v }), type: "number" }), _jsx(Text, { label: t('cmdUnit'), value: f.unit, set: (v) => setF({ ...f, unit: v }), pattern: UNIT }), _jsx(Text, { label: t('cmdObservedAt'), value: f.observedAt, set: (v) => setF({ ...f, observedAt: v }), type: "datetime-local" }), _jsx(Text, { label: t('cmdSourceVersion'), value: f.sourceVersion, set: (v) => setF({ ...f, sourceVersion: v }), type: "number" }), _jsx(Text, { label: t('cmdExpiry'), value: f.expiryDate, set: (v) => setF({ ...f, expiryDate: v }), type: "date", required: false }), _jsx(Text, { label: t('cmdDailyUse'), value: f.avgDailyUse, set: (v) => setF({ ...f, avgDailyUse: v }), type: "number", required: false }), act.status] }));
}
function ConversionForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const empty = { productCode: '', fromUnit: '', baseUnit: '', factor: '' };
    const [f, setF] = useState(empty);
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('cmdConversionDo'), onSubmit: async () => {
            if (await act.run(() => api('POST', `${C}/conversions`, { conversionId: key.forContent(f), ...f, factor: Number(f.factor) }))) {
                key.done();
                setF(empty);
                onDone();
            }
        }, children: [_jsx(Text, { label: t('cmdProduct'), value: f.productCode, set: (v) => setF({ ...f, productCode: v }), pattern: CODE }), _jsx(Text, { label: t('cmdFromUnit'), value: f.fromUnit, set: (v) => setF({ ...f, fromUnit: v }), pattern: UNIT }), _jsx(Text, { label: t('cmdBaseUnit'), value: f.baseUnit, set: (v) => setF({ ...f, baseUnit: v }), pattern: UNIT }), _jsx(Text, { label: t('cmdFactor'), value: f.factor, set: (v) => setF({ ...f, factor: v }), type: "number" }), act.status] }));
}
const FILTERS = { status: oneOf(STATUSES), periodStart: isoDate, periodEnd: isoDate };
export function CommoditiesWorkspace() {
    const { t, lang, can } = useSession();
    // Applied status and period are kept in the address bar (validated); the free-text search stays in page state only.
    const [url, setUrl] = useUrlFilters(FILTERS);
    const [filter, setFilter] = useState({ status: url.status, search: '', periodStart: url.periodStart, periodEnd: url.periodEnd });
    const [appliedSearch, setAppliedSearch] = useState('');
    const applied = { status: url.status, search: appliedSearch, periodStart: url.periodStart, periodEnd: url.periodEnd };
    const setApplied = (f) => { setAppliedSearch(f.search); setUrl({ status: f.status, periodStart: f.periodStart, periodEnd: f.periodEnd }); };
    const [cursor, setCursor] = useState(null);
    const qs = new URLSearchParams(Object.entries({ ...applied, cursor: cursor === null ? '' : String(cursor) }).filter(([, v]) => v !== '')).toString();
    const positions = useLoad(() => api('GET', `${C}/positions${qs ? `?${qs}` : ''}`), [qs]);
    const conversions = usePagedList(`${C}/conversions`);
    const redistributions = usePagedList(`${C}/redistributions`);
    const decide = useAction();
    const [approval, setApproval] = useState('');
    const judge = async (id, decision) => { if (await decide.run(() => api('POST', `${C}/conversions/${id}/decision`, { decision, approvalRef: approval })))
        conversions.reload(); };
    return (_jsxs(Page, { areaKey: "logisticsCommodities", kind: "workspace", title: t('nav.logisticsCommodities'), description: t('desc.logisticsCommodities'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('cmdNote') }), _jsxs(Section, { title: t('cmdPositions'), children: [_jsxs(FilterBar, { onSubmit: (e) => { e.preventDefault(); setCursor(null); setApplied(filter); }, children: [_jsx(Field, { label: t('cmdStatus'), children: (id) => (_jsxs("select", { id: id, value: filter.status, onChange: (e) => setFilter({ ...filter, status: e.target.value }), children: [_jsx("option", { value: "", children: t('cmdAll') }), STATUSES.map((s) => _jsx("option", { value: s, children: t(`cmds.${s}`) }, s))] })) }), _jsx(Text, { label: t('cmdSearch'), value: filter.search, set: (v) => setFilter({ ...filter, search: v }), pattern: REF, required: false }), _jsx(Text, { label: t('cmdPeriodStart'), value: filter.periodStart, set: (v) => setFilter({ ...filter, periodStart: v }), type: "date", required: false }), _jsx(Text, { label: t('cmdPeriodEnd'), value: filter.periodEnd, set: (v) => setFilter({ ...filter, periodEnd: v }), type: "date", required: false }), _jsx("button", { className: "btn", type: "submit", children: t('cmdApply') })] }), _jsx(Async, { load: positions, children: (pg) => (_jsxs(_Fragment, { children: [_jsxs("p", { className: "muted", children: [t('cmdWatermark'), ": ", pg.sourceWatermark ? when(pg.sourceWatermark, lang) : t('cmdNoData')] }), (pg.items ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('cmdNoPositions') }) : (_jsx(Table, { caption: t('cmdPositions'), head: [t('cmdProduct'), t('cmdLot'), t('cmdLocation'), t('cmdBaseQuantity'), t('cmdDaysOfStock'), t('cmdExpiry'), t('cmdStatus'), t('actions')], rows: (pg.items ?? []).map((s) => [s.productCode, s.lotRef, s.locationRef, num(s.baseQuantity, s.baseUnit), s.daysOfStock === null ? t('cmdUnknown') : String(s.daysOfStock), s.expiryDate ?? '—', _jsx(State, { s: s.status }, "s"), _jsx(Link, { className: "btn small", to: paths.record('logisticsCommodities', s.snapshotId), children: t('openRecord') }, s.snapshotId)]) })), pg.nextCursor !== null && _jsx("button", { className: "btn", onClick: () => setCursor(pg.nextCursor), children: t('cmdMore') })] })) })] }), can('logistics.commodities.ingest') && _jsx(Section, { title: t('cmdReceive'), children: _jsx(SnapshotForm, { onDone: positions.reload }) }), can('logistics.commodities.source.pull') && _jsx(Section, { title: t('cmdSourcePulls'), children: _jsx(SourcePulls, { onDone: positions.reload }) }), _jsxs(Section, { title: t('cmdRedistributions'), children: [_jsx(Async, { load: redistributions, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('cmdNoRedistributions') }) : (_jsx(Table, { paged: true, caption: t('cmdRedistributions'), head: [t('cmdProduct'), t('cmdLot'), t('cmdFrom'), t('cmdTo'), t('cmdBaseQuantity'), t('cmdStatus'), t('actions')], rows: rows.map((r) => [r.productCode, r.lotRef, r.fromLocationRef, r.toLocationRef, num(r.baseQuantity, r.baseUnit), _jsx(State, { s: r.state }, "s"), r.state === 'ACCEPTED' && can('logistics.commodities.redistribute')
                                    ? _jsx(ReceiptForm, { requestId: r.requestId, onDone: redistributions.reload }, r.requestId)
                                    : _jsx(Link, { className: "btn small", to: paths.record('logisticsCommodities', r.snapshotId), children: t('openRecord') }, r.requestId)]) }))) }), _jsx(Pager, { list: redistributions, count: redistributions.data?.length ?? 0 })] }), _jsxs(Section, { title: t('cmdConversions'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('cmdConversionNote') }), _jsx(Async, { load: conversions, children: (rows) => (_jsxs(_Fragment, { children: [_jsx(Table, { paged: true, caption: t('cmdConversions'), head: [t('cmdProduct'), t('cmdFromUnit'), t('cmdBaseUnit'), t('cmdFactor'), t('cmdStatus'), t('actions')], rows: rows.map((c) => [c.productCode, c.fromUnit, c.baseUnit, String(c.factor), _jsx(State, { s: c.state }, "s"), c.state === 'PROPOSED' && can('logistics.commodities.decide') ? (_jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => judge(c.conversionId, 'APPROVE'), children: t('cmdApprove') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => judge(c.conversionId, 'REJECT'), children: t('cmdReject') })] }, "a")) : c.approvalRef ?? '']) }), can('logistics.commodities.decide') && rows.some((c) => c.state === 'PROPOSED') && _jsx(Text, { label: t('cmdApprovalRef'), value: approval, set: setApproval, pattern: NOTE, required: false }), decide.status] })) }), _jsx(Pager, { list: conversions, count: conversions.data?.length ?? 0 }), can('logistics.commodities.ingest') && _jsx(ConversionForm, { onDone: conversions.reload })] })] }));
}
// The receiving facility confirms a delivery from the redistribution list itself: it need not (and, when facility-scoped, cannot) open the source snapshot.
function ReceiptForm({ requestId, onDone }) {
    const { t } = useSession();
    const step = useAction();
    const [ref, setRef] = useState('');
    const [qty, setQty] = useState('');
    return (_jsxs(Form, { busy: step.busy, submitLabel: t('cmdReceiptDo'), onSubmit: async () => { if (await step.run(() => api('POST', `${C}/redistributions/${encodeURIComponent(requestId)}/receipt`, { receiptRef: ref, receivedBaseQuantity: Number(qty) })))
            onDone(); }, children: [_jsx(Text, { label: t('cmdReceiptRef'), value: ref, set: setRef, pattern: NOTE }), _jsx(Text, { label: t('cmdReceivedQuantity'), value: qty, set: setQty, type: "number" }), step.status] }));
}
// Pull authoritative stock from a source system through its secured contract connector. An unreachable source is shown as such, never as zero stock.
function SourcePulls({ onDone }) {
    const { t, lang } = useSession();
    const list = usePagedList(`${C}/source-pulls`);
    const step = useAction();
    const [sourceRef, setSourceRef] = useState('');
    const [runId, setRunId] = useState(uuid);
    const pull = async () => { if (await step.run(() => api('POST', `${C}/source-pulls`, { runId, sourceRef }))) {
        setRunId(uuid());
        list.reload();
        onDone();
    } };
    return (_jsxs(_Fragment, { children: [_jsx(Notice, { kind: "info", role: "note", children: t('cmdSourceNote') }), _jsx(Form, { busy: step.busy, submitLabel: t('cmdSourcePullDo'), onSubmit: pull, children: _jsx(Text, { label: t('cmdSourceRef'), value: sourceRef, set: (x) => { setSourceRef(x); setRunId(uuid()); }, pattern: NOTE }) }), step.status, _jsx(Async, { load: list, children: (rows) => (rows.length === 0 ? _jsx("p", { className: "muted", children: t('cmdNoSourcePulls') }) : (_jsx(Table, { paged: true, caption: t('cmdSourcePulls'), head: [t('cmdSourceRef'), t('cmdStatus'), t('cmdSourceReceived'), t('cmdSourceUnchanged'), t('cmdSourceStale'), t('cmdSourceRefused'), t('cmdSourceAt')], rows: rows.map((r) => [r.sourceRef, t(`cmdo.${r.outcome}`), String(r.received), String(r.unchanged), String(r.stale), String(r.refused), when(r.at, lang)]) }))) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] }));
}
export function CommoditiesRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const sid = encodeURIComponent(id ?? '');
    const d = useLoad(() => api('GET', `${C}/snapshots/${sid}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [req, setReq] = useState({ toLocationRef: '', baseQuantity: '', reasonCode: '' });
    const [resp, setResp] = useState({});
    const [rcpt, setRcpt] = useState({});
    const send = async (path, body, after) => { if (await step.run(() => api('POST', `${C}/${path}`, body))) {
        after?.();
        d.reload();
    } };
    const v = d.data;
    return (_jsxs(Page, { areaKey: "logisticsCommodities", kind: "record", title: t('recordTitle', { area: t('nav.logisticsCommodities') }), recordLabel: v ? `${v.snapshot?.productCode} · ${v.snapshot?.lotRef}` : undefined, children: [_jsx(Async, { load: d, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.snapshot?.productCode} · ${v.snapshot?.lotRef} · ${v.snapshot?.locationRef}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('cmdStatus') }), _jsx("dd", { children: _jsx(State, { s: v.snapshot?.status }) }), _jsx("dt", { children: t('cmdQuantity') }), _jsx("dd", { children: num(v.snapshot?.quantity, v.snapshot?.unit) }), _jsx("dt", { children: t('cmdBaseQuantity') }), _jsxs("dd", { children: [num(v.snapshot?.baseQuantity, v.snapshot?.baseUnit), " \u00B7 ", _jsx(State, { s: v.snapshot?.normalization })] }), _jsx("dt", { children: t('cmdDaysOfStock') }), _jsxs("dd", { children: [v.snapshot?.daysOfStock === null ? t('cmdUnknown') : String(v.snapshot?.daysOfStock), " \u00B7 ", _jsx(State, { s: v.snapshot?.health })] }), _jsx("dt", { children: t('cmdExpiry') }), _jsx("dd", { children: v.snapshot?.expiryDate ?? '—' }), _jsx("dt", { children: t('cmdObservedAt') }), _jsx("dd", { children: when(v.snapshot?.observedAt, lang) }), _jsx("dt", { children: t('cmdSourceVersion') }), _jsxs("dd", { children: [v.snapshot?.sourceVersion, v.snapshot?.current ? '' : ` (${t('cmdSuperseded')})`] }), _jsx("dt", { children: t('cmdReceivedBy') }), _jsxs("dd", { children: [v.snapshot?.receivedBy, " \u00B7 ", when(v.snapshot?.receivedAt, lang)] })] }), step.status] }), _jsx(Section, { title: t('cmdHistory'), children: _jsx(Table, { caption: t('cmdHistory'), head: [t('cmdSourceVersion'), t('cmdQuantity'), t('cmdObservedAt'), t('cmdStatus')], rows: (v.history ?? []).map((h) => [String(h.sourceVersion), num(h.quantity, h.unit), when(h.observedAt, lang), _jsx(State, { s: h.status }, "s")]) }) }), _jsx(Section, { title: t('cmdFefo'), children: _jsx(Table, { caption: t('cmdFefo'), head: [t('cmdLot'), t('cmdExpiry'), t('cmdBaseQuantity'), t('cmdStatus')], rows: (v.lotsAtLocation ?? []).map((l) => [l.lotRef, l.expiryDate ?? '—', num(l.baseQuantity, l.baseUnit), _jsx(State, { s: l.status }, "s")]) }) }), _jsxs(Section, { title: t('cmdRedistributions'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('cmdRedistributionNote') }), _jsx(Table, { caption: t('cmdRedistributions'), head: [t('cmdTo'), t('cmdBaseQuantity'), t('cmdReason'), t('cmdRequestedBy'), t('cmdStatus'), t('cmdReference')], rows: (v.redistributions ?? []).map((r) => [r.toLocationRef, num(r.baseQuantity, r.baseUnit), r.reasonCode, r.requestedBy, _jsx(State, { s: r.state }, "s"), [r.responseRef, r.receiptRef && `${r.receiptRef} (${num(r.receivedBaseQuantity)})`].filter(Boolean).join(' · ')]) }), (v.redistributions ?? []).map((r) => (_jsxs("div", { children: [can('logistics.commodities.respond') && r.state === 'REQUESTED' && (_jsxs(_Fragment, { children: [_jsx(Text, { label: t('cmdResponseRef'), value: resp[r.requestId] ?? '', set: (x) => setResp({ ...resp, [r.requestId]: x }), pattern: NOTE, required: false }), _jsxs("div", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !resp[r.requestId] || step.busy, onClick: () => send(`redistributions/${r.requestId}/response`, { decision: 'ACCEPT', ref: resp[r.requestId] }), children: t('cmdAccept') }), _jsx("button", { className: "btn small", disabled: !resp[r.requestId] || step.busy, onClick: () => send(`redistributions/${r.requestId}/response`, { decision: 'DECLINE', ref: resp[r.requestId] }), children: t('cmdDecline') })] })] })), can('logistics.commodities.redistribute') && r.state === 'ACCEPTED' && (_jsxs(Form, { busy: step.busy, submitLabel: t('cmdReceiptDo'), onSubmit: () => send(`redistributions/${r.requestId}/receipt`, { receiptRef: rcpt[r.requestId]?.ref, receivedBaseQuantity: Number(rcpt[r.requestId]?.qty) }), children: [_jsx(Text, { label: t('cmdReceiptRef'), value: rcpt[r.requestId]?.ref ?? '', set: (x) => setRcpt({ ...rcpt, [r.requestId]: { ref: x, qty: rcpt[r.requestId]?.qty ?? '' } }), pattern: NOTE }), _jsx(Text, { label: t('cmdReceivedQuantity'), value: rcpt[r.requestId]?.qty ?? '', set: (x) => setRcpt({ ...rcpt, [r.requestId]: { ref: rcpt[r.requestId]?.ref ?? '', qty: x } }), type: "number" })] }))] }, r.requestId))), can('logistics.commodities.redistribute') && v.snapshot?.current && v.snapshot?.normalization === 'NORMALIZED' && (_jsxs(Form, { busy: step.busy, submitLabel: t('cmdRequestDo'), onSubmit: () => send(`snapshots/${sid}/redistributions`, { requestId: key.forContent(req), toLocationRef: req.toLocationRef, baseQuantity: Number(req.baseQuantity), reasonCode: req.reasonCode }, () => { key.done(); setReq({ toLocationRef: '', baseQuantity: '', reasonCode: '' }); }), children: [_jsx(Text, { label: t('cmdTo'), value: req.toLocationRef, set: (x) => setReq({ ...req, toLocationRef: x }), pattern: REF }), _jsx(Text, { label: t('cmdBaseQuantity'), value: req.baseQuantity, set: (x) => setReq({ ...req, baseQuantity: x }), type: "number" }), _jsx(Text, { label: t('cmdReason'), value: req.reasonCode, set: (x) => setReq({ ...req, reasonCode: x }), pattern: CODE })] }))] })] }))] }));
}
export function CommoditiesReports() {
    const { t, lang } = useSession();
    const [period, setPeriod] = useState({ periodStart: '', periodEnd: '' });
    const [applied, setApplied] = useState(period);
    const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v !== '')).toString();
    const r = useLoad(() => api('GET', `${C}/report${qs ? `?${qs}` : ''}`), [qs]);
    return (_jsxs(Page, { areaKey: "logisticsCommodities", kind: "reports", title: t('reportsTitle', { area: t('nav.logisticsCommodities') }), children: [_jsxs(FilterBar, { onSubmit: (e) => { e.preventDefault(); setApplied(period); }, children: [_jsx(Text, { label: t('cmdPeriodStart'), value: period.periodStart, set: (v) => setPeriod({ ...period, periodStart: v }), type: "date", required: false }), _jsx(Text, { label: t('cmdPeriodEnd'), value: period.periodEnd, set: (v) => setPeriod({ ...period, periodEnd: v }), type: "date", required: false }), _jsx("button", { className: "btn", type: "submit", children: t('cmdApply') })] }), _jsx(ExportCsv, { path: `${C}/report/export${qs ? `?${qs}` : ''}`, filename: "commodity-report.csv" }), _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('cmdSummary'), children: [_jsxs("p", { className: "muted", children: [t('cmdDefinition'), ": ", x.definitionVersion, " \u00B7 ", t('cmdWatermark'), ": ", x.sourceWatermark ? when(x.sourceWatermark, lang) : t('cmdNoData')] }), _jsx(Table, { caption: t('cmdSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                [t('cmdRepPositions'), `${x.counted} / ${x.positions}`], [t('cmdRepUnitNotApproved'), String(x.unitNotApproved)], [t('cmdRepStale'), String(x.stale)],
                                [t('cmdRepStockouts'), String(x.stockouts)], [t('cmdRepExpired'), String(x.expired)], [t('cmdRepExpiryRisk'), String(x.expiryRisk)],
                                [t('cmdRepUnderstock'), String(x.understock)], [t('cmdRepOverstock'), String(x.overstock)], [t('cmdRepDaysUnknown'), String(x.daysOfStockUnknown)],
                                [t('cmdRepMedianDays'), x.medianDaysOfStock === null ? t('cmdUnknown') : String(x.medianDaysOfStock)],
                                [t('cmdRepNotReporting'), `${x.activeFacilitiesNotReporting} / ${x.activeFacilities}`],
                                [t('cmdRepOpen'), String(x.redistributionsOpen)], [t('cmdRepReconciled'), String(x.redistributionsReconciled)], [t('cmdRepDiscrepancy'), String(x.redistributionsDiscrepancy)]
                            ] }), _jsx(Notice, { kind: "info", role: "note", children: t('cmdExportNote') })] })) })] }));
}
