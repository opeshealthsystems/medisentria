import { Fragment as _Fragment, jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import './pageWidgets.css';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const P = '/analytics/maps';
const tone = (s) => (s === 'APPROVED' || s === 'EXPORTED' ? 'success' : s === 'REJECTED' ? 'danger' : 'neutral');
const cellTone = (s) => (s === 'OK' ? 'success' : s === 'SUPPRESSED' ? 'warning' : 'neutral');
/** Colour bands are relative to the highest shown rate in this snapshot; the tile always states its value in words. */
function band(c, max) {
    if (c.status !== 'OK' || c.ratePer100k === null)
        return 'band-none';
    const r = max === 0 ? 0 : c.ratePer100k / max;
    return r > 2 / 3 ? 'band-high' : r > 1 / 3 ? 'band-mid' : 'band-low';
}
function CellText({ c }) {
    const { t } = useSession();
    if (c.status === 'OK')
        return _jsx(_Fragment, { children: t('mapRateValue', { n: String(c.ratePer100k) }) });
    return _jsx(_Fragment, { children: t(`mapcell.${c.status}`) });
}
/** An area tile map: administrative areas only, no boundaries drawn and no points. Every tile is also a row of the table below it. */
function AreaTiles({ cells }) {
    const { t } = useSession();
    const max = Math.max(0, ...cells.map((c) => (c.status === 'OK' && c.ratePer100k !== null ? c.ratePer100k : 0)));
    return (_jsxs(_Fragment, { children: [_jsx("p", { className: "muted", children: t('mapTilesHelp') }), _jsxs("ul", { className: "map-legend", "aria-hidden": "true", children: [_jsxs("li", { children: [_jsx("i", { className: "band-low" }), t('mapLegendLow')] }), _jsxs("li", { children: [_jsx("i", { className: "band-high" }), t('mapLegendHigh')] }), _jsxs("li", { children: [_jsx("i", { className: "band-none" }), t('mapLegendNone')] })] }), _jsx("ul", { className: "map-tiles", "aria-label": t('mapTiles'), children: cells.map((c) => (_jsxs("li", { className: `map-tile ${band(c, max)}`, children: [_jsx("strong", { children: c.areaName }), _jsx("span", { children: c.areaCode }), _jsx("br", {}), _jsx(CellText, { c: c })] }, c.areaCode))) })] }));
}
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`mapstate.${s}`), tone: tone(s) }); }
export function MapsWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const list = usePagedList(P);
    const rep = useLoad(() => api('GET', `${P}/report`));
    const create = useAction();
    const today = new Date().toISOString().slice(0, 10);
    const [f, setF] = useState({ geographyVersionId: '', level: 'DISTRICT', indicatorRef: 'CASE_SIGNALS_CLASSIFIED', conditionCode: '', periodStart: today.slice(0, 4) + '-01-01', periodEnd: today });
    const submit = async () => {
        const body = { geographyVersionId: f.geographyVersionId || null, level: f.level, indicatorRef: f.indicatorRef, conditionCode: f.conditionCode.trim() || null, periodStart: f.periodStart, periodEnd: f.periodEnd };
        const snapshotId = key.forContent(body);
        const s = await create.run(() => api('POST', P, { snapshotId, ...body }));
        if (s) {
            key.done();
            nav(paths.record('analyticsMaps', s.snapshotId));
        }
    };
    return (_jsxs(Page, { areaKey: "analyticsMaps", kind: "workspace", title: t('nav.analyticsMaps'), description: t('desc.analyticsMaps'), children: [can('analytics.maps.create') && (_jsxs(Section, { title: t('mapCreate'), children: [_jsx("p", { className: "muted", children: t('mapCreateHelp') }), _jsxs(Form, { busy: create.busy, submitLabel: t('mapCreateDo'), onSubmit: submit, children: [_jsx(Field, { label: t('mapGeography'), hint: t('mapGeographyHint'), children: (id) => (_jsxs("select", { id: id, value: f.geographyVersionId, onChange: (e) => setF({ ...f, geographyVersionId: e.target.value }), children: [_jsx("option", { value: "", children: t('mapGeographyLatest') }), (rep.data?.geographies ?? []).map((g) => _jsx("option", { value: g.versionId, children: `${g.authorityRef} · ${g.effectiveFrom}` }, g.versionId))] })) }), (rep.loading || rep.error) && _jsx(Async, { load: rep, children: () => null }), _jsx(Field, { label: t('mapLevel'), children: (id) => _jsx("select", { id: id, value: f.level, onChange: (e) => setF({ ...f, level: e.target.value }), children: ['REGION', 'DISTRICT', 'HEALTH_AREA'].map((l) => _jsx("option", { value: l, children: t(`maplevel.${l}`) }, l)) }) }), _jsx(Field, { label: t('mapIndicator'), children: (id) => _jsx("select", { id: id, value: f.indicatorRef, onChange: (e) => setF({ ...f, indicatorRef: e.target.value }), children: _jsx("option", { value: "CASE_SIGNALS_CLASSIFIED", children: t('mapind.CASE_SIGNALS_CLASSIFIED') }) }) }), _jsx(Field, { label: t('mapCondition'), hint: t('mapConditionHint'), children: (id) => _jsx("input", { id: id, value: f.conditionCode, maxLength: 80, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,79}", onChange: (e) => setF({ ...f, conditionCode: e.target.value }) }) }), _jsx(Field, { label: t('mapPeriodStart'), children: (id) => _jsx("input", { id: id, type: "date", value: f.periodStart, onChange: (e) => setF({ ...f, periodStart: e.target.value }), required: true }) }), _jsx(Field, { label: t('mapPeriodEnd'), children: (id) => _jsx("input", { id: id, type: "date", value: f.periodEnd, onChange: (e) => setF({ ...f, periodEnd: e.target.value }), required: true }) })] }), create.status] })), _jsxs(Section, { title: t('mapList'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('mapNone') }) : (_jsx(Table, { paged: true, caption: t('mapList'), head: [t('mapLevel'), t('mapPeriod'), t('mapGeographyUsed'), t('status'), t('actions')], rows: rows.map((x) => [t(`maplevel.${x.level}`), `${x.periodStart} – ${x.periodEnd}`, `${x.geographyAuthorityRef} · ${x.geographyEffectiveFrom}`, _jsx(State, { s: x.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('analyticsMaps', x.snapshotId), children: t('openRecord') }, x.snapshotId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function MapsRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const base = `${P}/${encodeURIComponent(id ?? '')}`;
    const snap = useLoad(() => api('GET', base), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [ref, setRef] = useState('');
    const [recipient, setRecipient] = useState('');
    const v = cur ?? snap.data;
    const decide = async (decision) => { const r = await step.run(() => api('POST', `${base}/decision`, { decision, approvalRef: ref })); if (r)
        setCur(r); };
    const release = async () => { const r = await step.run(() => api('POST', `${base}/export`, { recipientRef: recipient })); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "analyticsMaps", kind: "record", title: t('recordTitle', { area: t('nav.analyticsMaps') }), recordLabel: v ? `${t(`maplevel.${v.level}`)} ${v.periodStart}` : undefined, children: [_jsx(Async, { load: snap, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${t(`maplevel.${v.level}`)} · ${v.periodStart} – ${v.periodEnd}`, children: [_jsx(Notice, { kind: "info", role: "note", children: t('mapNoPins') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { s: v.state }) }), _jsx("dt", { children: t('mapIndicator') }), _jsxs("dd", { children: [t(`mapind.${v.indicatorRef}`), v.conditionCode ? ` · ${v.conditionCode}` : ''] }), _jsx("dt", { children: t('mapGeographyUsed') }), _jsxs("dd", { children: [v.geographyAuthorityRef, " \u00B7 ", v.geographyEffectiveFrom, " \u00B7 ", _jsx("code", { children: v.geographyVersionId })] }), _jsx("dt", { children: t('mapPopulationYear') }), _jsx("dd", { children: v.populationYear }), _jsx("dt", { children: t('mapFreshness') }), _jsxs("dd", { children: [t(`mapfresh.${v.freshness}`), v.sourceWatermark ? ` · ${when(v.sourceWatermark, lang)}` : ''] }), _jsx("dt", { children: t('mapUnmapped') }), _jsx("dd", { children: v.unmappedSignals }), _jsx("dt", { children: t('mapPreparedBy') }), _jsx("dd", { children: v.createdBy }), v.decidedBy && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('mapDecidedBy') }), _jsx("dd", { children: v.decidedBy })] }), _jsx("dt", { children: t('mapHash') }), _jsx("dd", { children: _jsx("code", { children: v.contentHash }) })] }), _jsx("p", { className: "muted", children: t('mapThresholdNote', { n: v.smallCountThreshold }) }), v.state === 'DRAFT' && can('analytics.maps.decide') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('mapReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (e) => setRef(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => decide('APPROVE'), children: t('mapApprove') }), _jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => decide('REJECT'), children: t('reject') })] })] })), v.state === 'APPROVED' && can('analytics.maps.export') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('mapRecipient'), hint: t('mapRecipientHint'), children: (fid) => _jsx("input", { id: fid, value: recipient, onChange: (e) => setRecipient(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx("div", { className: "row-actions", "aria-live": "polite", children: _jsx("button", { className: "btn small", disabled: !recipient || step.busy, onClick: release, children: t('mapRelease') }) })] })), step.status] }), _jsx(Section, { title: t('mapTiles'), children: _jsx(AreaTiles, { cells: v.cells ?? [] }) }), _jsx(Section, { title: t('mapRates'), children: _jsx(Table, { caption: t('mapRates'), head: [t('mapArea'), t('mapCases'), t('mapPopulation'), t('mapRate'), t('mapFacilities'), t('status')], rows: (v.cells ?? []).map((c) => [`${c.areaName} (${c.areaCode})`, c.numerator === null ? '—' : String(c.numerator), c.denominator === null ? '—' : String(c.denominator), c.ratePer100k === null ? '—' : String(c.ratePer100k), String(c.reportingFacilities), _jsx(StatusBadge, { text: t(`mapcell.${c.status}`), tone: cellTone(c.status) }, "b")]) }) })] }))] }));
}
export function MapsReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${P}/report`));
    return (_jsx(Page, { areaKey: "analyticsMaps", kind: "reports", title: t('reportsTitle', { area: t('nav.analyticsMaps') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('mapSummary'), children: [_jsx(Table, { caption: t('mapSummary'), head: [t('mapMeasure'), t('sumValue')], numeric: [1], rows: [
                                    ...Object.entries(x.snapshotsByState ?? {}).map(([k, n]) => [t(`mapstate.${k}`), String(n)]),
                                    ...Object.entries(x.cellsByStatus ?? {}).map(([k, n]) => [t(`mapcell.${k}`), String(n)]),
                                    [t('mapUnmappedSnapshots'), String(x.snapshotsWithUnmappedSignals)]
                                ] }), _jsx("p", { className: "muted", children: t('mapThresholdNote', { n: x.smallCountThreshold }) })] }), _jsx(Section, { title: t('mapPublishedGeo'), children: (x.geographies ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('mapNoGeography') }) : (_jsx(Table, { caption: t('mapPublishedGeo'), head: [t('mapGeographyUsed'), t('mapEffectiveFrom')], rows: (x.geographies ?? []).map((g) => [g.authorityRef, g.effectiveFrom]) })) })] })) }) }));
}
