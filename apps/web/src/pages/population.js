import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useThreshold } from '../components/useThreshold';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { parseLines } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const P = '/analytics/population';
const tone = (s) => (s === 'APPROVED' ? 'success' : s === 'REJECTED' ? 'danger' : 'neutral');
function State({ x }) {
    const { t } = useSession();
    return _jsxs("span", { children: [_jsx(StatusBadge, { text: t(`popstate.${x.state}`), tone: tone(x.state) }), " ", x.superseded && _jsx(StatusBadge, { text: t('popReplaced'), tone: "warning" })] });
}
function Kind({ k }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`popkind.${k}`), tone: k === 'PROJECTION' ? 'info' : 'neutral' }); }
const sexText = (t, s) => t(`popsex.${s}`);
const bandText = (t, b) => (b === 'all' ? t('popsex.all') : b);
export function PopulationWorkspace() {
    const threshold = useThreshold();
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const list = usePagedList(P);
    const create = useAction();
    const look = useAction();
    const [found, setFound] = useState(null);
    const year = new Date().getFullYear();
    const [q, setQ] = useState({ areaCode: '', ageBand: 'all', sex: 'all', year: String(year) });
    const [f, setF] = useState({ referenceYear: String(year - 1), kind: 'ESTIMATE', source: '', method: '', projectionMethod: '', confidenceLevel: '95', supersedesVersionId: '', supersessionReason: '', lines: '' });
    const lookup = async () => {
        setFound(null);
        const r = await look.run(() => api('GET', `${P}/denominator?areaCode=${encodeURIComponent(q.areaCode)}&ageBand=${encodeURIComponent(q.ageBand)}&sex=${q.sex}&year=${encodeURIComponent(q.year)}`));
        setFound(r ?? null);
    };
    const submit = async () => {
        const lines = parseLines(f.lines).map(([areaCode, ageBand, sex, population, ciLower, ciUpper]) => ({ areaCode, ageBand, sex, population: Number(population), ciLower: Number(ciLower), ciUpper: Number(ciUpper) }));
        const body = { ...f, referenceYear: Number(f.referenceYear), confidenceLevel: Number(f.confidenceLevel), projectionMethod: f.kind === 'PROJECTION' ? f.projectionMethod : null,
            supersedesVersionId: f.supersedesVersionId.trim() || null, supersessionReason: f.supersedesVersionId.trim() ? f.supersessionReason : null, lines };
        const versionId = key.forContent(body);
        const v = await create.run(() => api('POST', P, { versionId, ...body }));
        if (v) {
            key.done();
            nav(paths.record('analyticsPopulation', v.versionId));
        }
    };
    return (_jsxs(Page, { areaKey: "analyticsPopulation", kind: "workspace", title: t('nav.analyticsPopulation'), description: t('desc.analyticsPopulation'), children: [_jsxs(Section, { title: t('popLookup'), children: [_jsx("p", { className: "muted", children: t('popLookupHelp') }), _jsxs(Form, { busy: look.busy, submitLabel: t('popLookupDo'), onSubmit: lookup, children: [_jsx(Field, { label: t('popArea'), children: (id) => _jsx("input", { id: id, value: q.areaCode, maxLength: 60, onChange: (e) => setQ({ ...q, areaCode: e.target.value }), required: true }) }), _jsx(Field, { label: t('popBand'), hint: t('popBandHint'), children: (id) => _jsx("input", { id: id, value: q.ageBand, maxLength: 10, onChange: (e) => setQ({ ...q, ageBand: e.target.value }), required: true }) }), _jsx(Field, { label: t('popSex'), children: (id) => _jsx("select", { id: id, value: q.sex, onChange: (e) => setQ({ ...q, sex: e.target.value }), children: ['female', 'male', 'all'].map((s) => _jsx("option", { value: s, children: sexText(t, s) }, s)) }) }), _jsx(Field, { label: t('popYear'), children: (id) => _jsx("input", { id: id, type: "number", min: 1950, max: 2100, value: q.year, onChange: (e) => setQ({ ...q, year: e.target.value }), required: true }) })] }), look.status, found && (found.available && found.line ? (_jsxs("div", { role: "status", children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('popPopulation') }), _jsx("dd", { children: found.line.suppressed ? t('popWithheld', { n: threshold ?? '…' }) : _jsx("strong", { children: found.line.population }) }), !found.line.suppressed && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('popInterval') }), _jsxs("dd", { children: [found.line.ciLower, " \u2013 ", found.line.ciUpper, " (", found.confidenceLevel, "%)"] })] }), _jsx("dt", { children: t('popKind') }), _jsx("dd", { children: _jsx(Kind, { k: found.kind ?? 'ESTIMATE' }) }), _jsx("dt", { children: t('popSource') }), _jsx("dd", { children: found.source }), _jsx("dt", { children: t('popMethod') }), _jsx("dd", { children: found.method }), found.projectionMethod && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('popProjMethod') }), _jsx("dd", { children: found.projectionMethod })] })] }), found.versionId && _jsx(Link, { className: "btn small", to: paths.record('analyticsPopulation', found.versionId), children: t('openRecord') })] })) : _jsx(Notice, { kind: "info", role: "note", children: t('popNotAvailable') }))] }), can('analytics.population.propose') && (_jsxs(Section, { title: t('popCreate'), children: [_jsx("p", { className: "muted", children: t('popCreateHelp') }), _jsxs(Form, { busy: create.busy, submitLabel: t('popCreateDo'), onSubmit: submit, children: [_jsx(Field, { label: t('popKind'), children: (id) => _jsx("select", { id: id, value: f.kind, onChange: (e) => setF({ ...f, kind: e.target.value }), children: ['ESTIMATE', 'PROJECTION'].map((k) => _jsx("option", { value: k, children: t(`popkind.${k}`) }, k)) }) }), _jsx(Field, { label: t('popYear'), children: (id) => _jsx("input", { id: id, type: "number", min: 1950, max: 2100, value: f.referenceYear, onChange: (e) => setF({ ...f, referenceYear: e.target.value }), required: true }) }), _jsx(Field, { label: t('popSource'), children: (id) => _jsx("input", { id: id, value: f.source, maxLength: 200, onChange: (e) => setF({ ...f, source: e.target.value }), required: true }) }), _jsx(Field, { label: t('popMethod'), children: (id) => _jsx("textarea", { id: id, value: f.method, maxLength: 500, onChange: (e) => setF({ ...f, method: e.target.value }), required: true }) }), f.kind === 'PROJECTION' && _jsx(Field, { label: t('popProjMethod'), children: (id) => _jsx("textarea", { id: id, value: f.projectionMethod, maxLength: 500, onChange: (e) => setF({ ...f, projectionMethod: e.target.value }), required: true }) }), _jsx(Field, { label: t('popConfidence'), children: (id) => _jsx("input", { id: id, type: "number", min: 50, max: 99.9, step: "0.1", value: f.confidenceLevel, onChange: (e) => setF({ ...f, confidenceLevel: e.target.value }), required: true }) }), _jsx(Field, { label: t('popSupersedes'), hint: t('popSupersedesHint'), children: (id) => _jsx("input", { id: id, value: f.supersedesVersionId, pattern: "[0-9a-fA-F-]{36}", onChange: (e) => setF({ ...f, supersedesVersionId: e.target.value }) }) }), f.supersedesVersionId.trim() !== '' && _jsx(Field, { label: t('popSupersedesReason'), children: (id) => _jsx("input", { id: id, value: f.supersessionReason, maxLength: 300, onChange: (e) => setF({ ...f, supersessionReason: e.target.value }), required: true }) }), _jsx(Field, { label: t('popLinesLabel'), hint: t('popLinesHint'), children: (id) => _jsx("textarea", { id: id, rows: 6, value: f.lines, onChange: (e) => setF({ ...f, lines: e.target.value }), required: true }) })] }), create.status] })), _jsxs(Section, { title: t('popList'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('popNone') }) : (_jsx(Table, { paged: true, caption: t('popList'), head: [t('popYear'), t('popKind'), t('popSource'), t('status'), t('actions')], rows: rows.map((x) => [String(x.referenceYear), _jsx(Kind, { k: x.kind }, "k"), x.source, _jsx(State, { x: x }, "s"), _jsx(Link, { className: "btn small", to: paths.record('analyticsPopulation', x.versionId), children: t('openRecord') }, x.versionId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function PopulationRecordPage({ id }) {
    const threshold = useThreshold();
    const { t, lang, can } = useSession();
    const base = `${P}/${encodeURIComponent(id ?? '')}`;
    const ver = useLoad(() => api('GET', base), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [ref, setRef] = useState('');
    const v = cur ?? ver.data;
    const run = async (decision) => { const r = await step.run(() => api('POST', `${base}/decision`, { decision, approvalRef: ref })); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "analyticsPopulation", kind: "record", title: t('recordTitle', { area: t('nav.analyticsPopulation') }), recordLabel: v ? `${t(`popkind.${v.kind}`)} ${v.referenceYear}` : undefined, children: [_jsx(Async, { load: ver, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${t(`popkind.${v.kind}`)} · ${v.referenceYear}`, children: [v.projection && _jsx(Notice, { kind: "warning", role: "note", children: t('popProjectionNote', { method: v.projectionMethod ?? '' }) }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { x: v }) }), _jsx("dt", { children: t('popSource') }), _jsx("dd", { children: v.source }), _jsx("dt", { children: t('popMethod') }), _jsx("dd", { children: v.method }), v.projectionMethod && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('popProjMethod') }), _jsx("dd", { children: v.projectionMethod })] }), _jsx("dt", { children: t('popConfidence') }), _jsx("dd", { children: v.confidenceLevel }), v.supersedesVersionId && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('popCorrects') }), _jsxs("dd", { children: [_jsx(Link, { to: paths.record('analyticsPopulation', v.supersedesVersionId), children: t('openRecord') }), " \u00B7 ", v.supersessionReason] })] }), _jsx("dt", { children: t('popProposedBy') }), _jsxs("dd", { children: [v.proposedBy, " \u00B7 ", when(v.proposedAt, lang)] }), _jsx("dt", { children: t('popGeoVersion') }), _jsx("dd", { children: v.geographyVersionId ?? '—' }), v.decidedBy && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('popDecidedBy') }), _jsx("dd", { children: v.decidedBy })] }), _jsx("dt", { children: t('popHash') }), _jsx("dd", { children: _jsx("code", { children: v.contentHash }) })] }), _jsx("p", { className: "muted", children: t('popVersionNote') }), v.state === 'PROPOSED' && can('analytics.population.decide') && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('popReference'), children: (fid) => _jsx("input", { id: fid, value: ref, onChange: (e) => setRef(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [_jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('APPROVE'), children: t('popApprove') }), _jsx("button", { className: "btn small", disabled: !ref || step.busy, onClick: () => run('REJECT'), children: t('reject') })] })] })), step.status] }), _jsxs(Section, { title: t('popLines'), children: [(v.lines ?? []).some((l) => l.suppressed) && _jsx(Notice, { kind: "info", role: "note", children: t('popThresholdNote', { n: threshold ?? '…' }) }), _jsx(Table, { caption: t('popLines'), head: [t('popArea'), t('popBand'), t('popSex'), t('popPopulation'), t('popLower'), t('popUpper')], rows: (v.lines ?? []).map((l) => [l.areaCode, bandText(t, l.ageBand), sexText(t, l.sex), l.suppressed ? t('popWithheldShort') : String(l.population), l.suppressed ? '—' : String(l.ciLower), l.suppressed ? '—' : String(l.ciUpper)]) })] })] }))] }));
}
export function PopulationReports() {
    const { t } = useSession();
    const [years, setYears] = useState('5');
    const r = useLoad(() => api('GET', `${P}/report?staleYears=${encodeURIComponent(years)}`), [years]);
    return (_jsx(Page, { areaKey: "analyticsPopulation", kind: "reports", title: t('reportsTitle', { area: t('nav.analyticsPopulation') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('popSummary'), children: [_jsx(Table, { caption: t('popSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                    [t('popCoverage'), x.totalAreas === 0 ? t('popNoGeography') : `${x.coveredAreas} / ${x.totalAreas} (${x.coveragePercent}%)`],
                                    [t('popPending'), String(x.pendingVersions)], [t('popApprovedCurrent'), String(x.approvedVersions)], [t('popReplacedCount'), String(x.supersededVersions)], [t('popRejectedCount'), String(x.rejectedVersions)]
                                ] }), _jsx("p", { className: "muted", children: t('popThresholdNote', { n: x.smallCountThreshold }) })] }), _jsx(Section, { title: t('popUncovered'), children: (x.uncoveredAreas ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('popNoneListed') }) : _jsx("p", { children: (x.uncoveredAreas ?? []).join(', ') }) }), _jsxs(Section, { title: t('popStale'), children: [_jsx(Field, { label: t('popStaleYears'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 50, value: years, onChange: (e) => setYears(e.target.value) }) }), (x.staleVersions ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('popNoneListed') }) : (_jsx(Table, { caption: t('popStale'), head: [t('popYear'), t('popAge'), t('actions')], rows: (x.staleVersions ?? []).map((s) => [String(s.referenceYear), String(s.ageYears), _jsx(Link, { className: "btn small", to: paths.record('analyticsPopulation', s.versionId), children: t('openRecord') }, s.versionId)]) }))] })] })) }) }));
}
