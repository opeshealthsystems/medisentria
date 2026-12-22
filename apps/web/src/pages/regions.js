import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey } from '../components/ui';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { dictionaries } from '../i18n';
const levelName = (level, lang) => dictionaries[lang][`maplevel.${level}`] ?? level;
const VERSION_STATUSES = ['DRAFT', 'PUBLISHED'];
const REGION_FILTERS = { status: oneOf(VERSION_STATUSES) };
/** Version list filter: status (kept in the address bar) and a free-text authority match (never in the address bar). */
export function filterVersions(rows, status, search) {
    const q = search.trim().toLowerCase();
    return rows.filter((v) => (!status || v.status === status) && (!q || v.authorityRef.toLowerCase().includes(q) || v.countryCode.toLowerCase().includes(q)));
}
export function RegionsWorkspace() {
    const { t, lang, can } = useSession();
    const [{ status }, setFilters] = useUrlFilters(REGION_FILTERS);
    const [search, setSearch] = useState('');
    const report = useLoad(() => api('GET', '/geography/report'));
    const imp = useAction();
    const look = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ country: 'CM', authority: '', effective: '', units: '' });
    const [asOf, setAsOf] = useState('');
    const exp = useAction();
    const [units, setUnits] = useState([]);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const doImport = async () => {
        const versionId = key.forContent(f);
        const ok = await imp.run(() => api('POST', '/geography/versions', {
            versionId, countryCode: f.country, authorityRef: f.authority, effectiveFrom: f.effective,
            units: parseLines(f.units).map(([level, code, name, parentCode, validFrom, validTo]) => ({ level, code, name, parentCode: parentCode || null, validFrom: validFrom || f.effective, validTo: validTo || null })),
        }));
        if (ok !== undefined)
            key.done();
        report.reload();
    };
    return (_jsxs(Page, { areaKey: "regions", kind: "workspace", title: t('nav.regions'), description: t('desc.regions'), children: [can('administrative-areas.import') && (_jsxs(Section, { title: t('regImport'), children: [_jsxs(Form, { busy: imp.busy, submitLabel: t('regImport'), onSubmit: doImport, children: [_jsx(Field, { label: t('regCountry'), children: (id) => _jsx("input", { id: id, value: f.country, onChange: set('country'), required: true, maxLength: 2 }) }), _jsx(Field, { label: t('regAuthority'), children: (id) => _jsx("input", { id: id, value: f.authority, onChange: set('authority'), required: true }) }), _jsx(Field, { label: t('regEffective'), children: (id) => _jsx("input", { id: id, type: "date", value: f.effective, onChange: set('effective'), required: true }) }), _jsx(Field, { label: t('regUnits'), children: (id) => _jsx("textarea", { id: id, rows: 6, value: f.units, onChange: set('units'), required: true, placeholder: t('regUnitsExample') }) })] }), imp.status] })), _jsxs(Section, { title: t('versions'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: status, onChange: (e) => setFilters({ status: e.target.value }), children: [_jsx("option", { value: "", children: t('filterAll') }), VERSION_STATUSES.map((s) => _jsx("option", { value: s, children: label(STATE_LABELS, s, lang) }, s))] }) }), _jsx(Field, { label: t('regFilterSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: search, onChange: (e) => setSearch(e.target.value), maxLength: 120 }) })] }), _jsx(Async, { load: report, children: (r) => filterVersions(r.versions ?? [], status, search).length === 0 ? _jsx("p", { className: "muted", children: t('filterNoMatch') }) : (_jsx(Table, { caption: t('versions'), head: [t('regAuthority'), t('regEffective'), t('status'), t('actions')], rows: filterVersions(r.versions ?? [], status, search).map((v) => [v.authorityRef, v.effectiveFrom, _jsx(StatusBadge, { text: label(STATE_LABELS, v.status, lang), tone: toneOf(v.status) }, "s"), _jsx(Link, { className: "btn small", to: paths.record('regions', v.versionId), children: t('openRecord') }, v.versionId)]) })) })] }), _jsxs(Section, { title: t('regAsOf'), children: [_jsx(Form, { busy: look.busy, submitLabel: t('regShow'), onSubmit: async () => { setUnits([]); const u = await look.run(() => api('GET', `/geography/units?asOf=${encodeURIComponent(asOf)}`)); if (u)
                            setUnits(u); }, children: _jsx(Field, { label: t('regAsOf'), children: (id) => _jsx("input", { id: id, type: "date", value: asOf, onChange: (e) => setAsOf(e.target.value), required: true }) }) }), look.status, asOf && _jsx("button", { className: "btn small", disabled: exp.busy, onClick: () => exp.run(() => downloadCsv(`/geography/units/export?asOf=${encodeURIComponent(asOf)}`, `geography-units-${asOf}.csv`)), children: t('downloadCsvLabel') }), exp.status, _jsx(Table, { caption: t('regAsOf'), head: [t('colLevel'), t('csCode'), t('colName'), t('colParent')], rows: units.map((u) => [levelName(u.level, lang), u.code, u.name, u.parentCode ?? '']) })] })] }));
}
export function RegionsRecord({ id }) {
    const { t, lang, can } = useSession();
    const ver = useLoad(() => api('GET', `/geography/versions/${encodeURIComponent(id ?? '')}`), [id]);
    const diff = useLoad(() => api('GET', `/geography/versions/${encodeURIComponent(id ?? '')}/comparison`), [id]);
    const pub = useAction();
    const [approval, setApproval] = useState('');
    const v = ver.data;
    return (_jsxs(Page, { areaKey: "regions", kind: "record", title: t('recordTitle', { area: t('nav.regions') }), recordLabel: v?.authorityRef, children: [_jsx(Async, { load: ver, children: () => null }), v && (_jsx(Section, { title: t('versions'), children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('regAuthority') }), _jsx("dd", { children: v.authorityRef }), _jsx("dt", { children: t('regCountry') }), _jsx("dd", { children: v.countryCode }), _jsx("dt", { children: t('regEffective') }), _jsx("dd", { children: v.effectiveFrom }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(StatusBadge, { text: label(STATE_LABELS, v.status, lang), tone: toneOf(v.status) }) })] }) })), _jsx(Section, { title: t('regCompare'), children: _jsx(Async, { load: diff, children: (d) => _jsxs(_Fragment, { children: [_jsxs("p", { children: [t('added'), ": ", (d.added ?? []).join(', ') || '–'] }), _jsxs("p", { children: [t('removed'), ": ", (d.removed ?? []).join(', ') || '–'] }), _jsxs("p", { children: [t('changed'), ": ", (d.changed ?? []).join(', ') || '–'] })] }) }) }), v && v.status !== 'PUBLISHED' && can('administrative-areas.publish') && (_jsxs(Section, { title: t('regPublish'), children: [_jsx(Form, { busy: pub.busy, submitLabel: t('regPublish'), onSubmit: async () => { await pub.run(() => api('POST', `/geography/versions/${encodeURIComponent(v.versionId)}/publication`, { approvalRef: approval })); ver.reload(); }, children: _jsx(Field, { label: t('grantApproval'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value), required: true }) }) }), pub.status] }))] }));
}
export function RegionsReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', '/geography/report'));
    return (_jsxs(Page, { areaKey: "regions", kind: "reports", title: t('reportsTitle', { area: t('nav.regions') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: report, children: (r) => _jsxs(_Fragment, { children: [_jsx(Section, { title: t('versions'), children: _jsx(Table, { caption: t('versions'), head: [t('regAuthority'), t('regEffective'), t('status'), t('sumCount')], numeric: [3], rows: (r.versions ?? []).map((v) => [v.authorityRef, v.effectiveFrom, label(STATE_LABELS, v.status, lang), String(v.unitCount)]) }) }), _jsxs(Section, { title: t('unmapped'), children: [_jsx("p", { children: _jsx("strong", { children: r.unmappedFacilities }) }), (r.unmappedFacilityRefs ?? []).length > 0 && _jsx("ul", { children: (r.unmappedFacilityRefs ?? []).map((f) => _jsx("li", { children: _jsx(Link, { to: paths.record('facilities', f), children: f }) }, f)) })] })] }) }), _jsx(RegionsReportExport, {})] }));
}
/** Governed export from the reports page: the audited CSV of the areas in force on a chosen date (the server gates and records it). */
function RegionsReportExport() {
    const { t } = useSession();
    const exp = useAction();
    const [asOf, setAsOf] = useState(new Date().toISOString().slice(0, 10));
    return (_jsxs(Section, { title: t('repExportTitle'), children: [_jsx("p", { className: "muted", children: t('repExportHelp') }), _jsx(Form, { busy: exp.busy, submitLabel: t('downloadCsvLabel'), onSubmit: () => exp.run(() => downloadCsv(`/geography/units/export?asOf=${encodeURIComponent(asOf)}`, `geography-units-${asOf}.csv`)), children: _jsx(Field, { label: t('regAsOf'), children: (id) => _jsx("input", { id: id, type: "date", value: asOf, onChange: (e) => setAsOf(e.target.value), required: true }) }) }), exp.status] }));
}
