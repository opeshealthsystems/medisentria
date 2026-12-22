import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, downloadCsv } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, parseLines, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { dictionaries } from '../i18n';
export const SYSTEMS = [
    ['http://loinc.org', 'LOINC'], ['http://snomed.info/sct', 'SNOMED CT'], ['http://hl7.org/fhir/sid/icd-10', 'ICD-10 (WHO)'],
    ['http://hl7.org/fhir/sid/icd-10-cm', 'ICD-10-CM'], ['http://id.who.int/icd/release/11/mms', 'ICD-11'], ['http://www.nlm.nih.gov/research/umls/rxnorm', 'RxNorm'],
    ['http://www.whocc.no/atc', 'ATC'], ['http://hl7.org/fhir/sid/cvx', 'CVX'],
];
const systemName = (uri) => SYSTEMS.find(([u]) => u === uri)?.[1] ?? uri;
const editionName = (edition, lang) => dictionaries[lang][`csed.${edition}`] ?? edition;
const editionOf = (system) => (system.endsWith('/icd-10') ? 'WHO_ICD10' : system.endsWith('/icd-10-cm') ? 'ICD10_CM' : 'STANDARD');
const RELEASE_STATUSES = ['ACTIVE', 'IMPORTED', 'SUPERSEDED'];
const CODE_SET_FILTERS = { system: oneOf(SYSTEMS.map(([u]) => u)), status: oneOf(RELEASE_STATUSES) };
/** Server-side release filter query (system and status are filtered in SQL before the limit). */
export function releaseQuery(system, status) {
    const qs = new URLSearchParams({ ...(system ? { system } : {}), ...(status ? { status } : {}) }).toString();
    return `/terminology/releases${qs ? `?${qs}` : ''}`;
}
export function CodeSetsWorkspace() {
    const { t, lang, can } = useSession();
    const [{ system, status }, setFilters] = useUrlFilters(CODE_SET_FILTERS);
    const releases = usePagedList(releaseQuery(system, status));
    const imp = useAction();
    const look = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ system: SYSTEMS[0][0], version: '', licence: '', concepts: '' });
    const [lk, setLk] = useState({ system: SYSTEMS[0][0], code: '' });
    const [found, setFound] = useState(null);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const doImport = async () => {
        const releaseId = key.forContent(f);
        const ok = await imp.run(() => api('POST', '/terminology/releases', {
            releaseId, systemUri: f.system, version: f.version, edition: editionOf(f.system), sourceLicence: f.licence,
            concepts: parseLines(f.concepts).map(([code, display, language]) => ({ code, display, language: language || 'en' })), mappings: [],
        }));
        if (ok !== undefined)
            key.done();
        releases.reload();
    };
    return (_jsxs(Page, { areaKey: "codeSets", kind: "workspace", title: t('nav.codeSets'), description: t('desc.codeSets'), children: [can('code-sets.import') && (_jsxs(Section, { title: t('csImport'), children: [_jsxs(Form, { busy: imp.busy, submitLabel: t('csImport'), onSubmit: doImport, children: [_jsx(Field, { label: t('csSystem'), children: (id) => _jsx("select", { id: id, value: f.system, onChange: set('system'), children: SYSTEMS.map(([u, n]) => _jsx("option", { value: u, children: n }, u)) }) }), _jsx(Field, { label: t('csVersion'), children: (id) => _jsx("input", { id: id, value: f.version, onChange: set('version'), required: true }) }), _jsx(Field, { label: t('csLicence'), children: (id) => _jsx("input", { id: id, value: f.licence, onChange: set('licence'), required: true }) }), _jsx(Field, { label: t('csConcepts'), children: (id) => _jsx("textarea", { id: id, rows: 5, value: f.concepts, onChange: set('concepts'), required: true, placeholder: t('csConceptsExample') }) })] }), imp.status] })), _jsxs(Section, { title: t('csReleases'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('csSystem'), children: (id) => _jsxs("select", { id: id, value: system, onChange: (e) => setFilters({ system: e.target.value }), children: [_jsx("option", { value: "", children: t('filterAll') }), SYSTEMS.map(([u, n]) => _jsx("option", { value: u, children: n }, u))] }) }), _jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: status, onChange: (e) => setFilters({ status: e.target.value }), children: [_jsx("option", { value: "", children: t('filterAll') }), RELEASE_STATUSES.map((s) => _jsx("option", { value: s, children: label(STATE_LABELS, s, lang) }, s))] }) })] }), _jsx(Async, { load: releases, children: (list) => list.length === 0 ? _jsx("p", { className: "muted", children: t('filterNoMatch') }) : (_jsx(Table, { paged: true, caption: t('csReleases'), head: [t('csSystem'), t('csVersion'), t('csEdition'), t('status'), t('actions')], rows: list.map((r) => [systemName(r.systemUri), r.version, editionName(r.edition, lang), _jsx(StatusBadge, { text: label(STATE_LABELS, r.status, lang), tone: toneOf(r.status) }, "s"), _jsx(Link, { className: "btn small", to: paths.record('codeSets', r.releaseId), children: t('openRecord') }, r.releaseId)]) })) }), _jsx(Pager, { list: releases, count: releases.data?.length ?? 0 })] }), _jsxs(Section, { title: t('csLookup'), children: [_jsxs(Form, { busy: look.busy, submitLabel: t('csLookup'), onSubmit: async () => { setFound(null); const c = await look.run(() => api('GET', `/terminology/codes?system=${encodeURIComponent(lk.system)}&code=${encodeURIComponent(lk.code)}`)); if (c)
                            setFound(c); }, children: [_jsx(Field, { label: t('csSystem'), children: (id) => _jsx("select", { id: id, value: lk.system, onChange: (e) => setLk({ ...lk, system: e.target.value }), children: SYSTEMS.map(([u, n]) => _jsx("option", { value: u, children: n }, u)) }) }), _jsx(Field, { label: t('csCode'), children: (id) => _jsx("input", { id: id, value: lk.code, onChange: (e) => setLk({ ...lk, code: e.target.value }), required: true }) })] }), look.status, found && _jsx(Table, { caption: t('csLookup'), head: [t('csCode'), t('colDisplay'), t('csVersion')], rows: found.map((c) => [c.code, c.display, c.version]) })] })] }));
}
export function CodeSetsRecord({ id }) {
    const { t, lang, can } = useSession();
    const rel = useLoad(() => api('GET', `/terminology/releases/${encodeURIComponent(id ?? '')}`), [id]);
    const impact = useLoad(() => api('GET', `/terminology/releases/${encodeURIComponent(id ?? '')}/impact`), [id]);
    const act = useAction();
    const [approval, setApproval] = useState('');
    const r = rel.data;
    const history = useLoad(() => (r ? api('GET', `/terminology/history?system=${encodeURIComponent(r.systemUri)}`) : Promise.resolve([])), [r?.systemUri]);
    const exp = useAction();
    const post = async (path, body) => { await act.run(() => api('POST', path, body)); rel.reload(); impact.reload(); history.reload(); };
    return (_jsxs(Page, { areaKey: "codeSets", kind: "record", title: t('recordTitle', { area: t('nav.codeSets') }), recordLabel: r ? `${systemName(r.systemUri)} ${r.version}` : undefined, children: [_jsx(Async, { load: rel, children: () => null }), r && (_jsx(Section, { title: `${systemName(r.systemUri)} ${r.version}`, children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('csSystem') }), _jsx("dd", { children: systemName(r.systemUri) }), _jsx("dt", { children: t('csEdition') }), _jsx("dd", { children: editionName(r.edition, lang) }), _jsx("dt", { children: t('csLicence') }), _jsx("dd", { children: r.sourceLicence }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(StatusBadge, { text: label(STATE_LABELS, r.status, lang), tone: toneOf(r.status) }) }), _jsx("dt", { children: t('integrityDigest') }), _jsx("dd", { className: "mono", children: r.contentSha256 })] }) })), _jsxs(Section, { title: t('csImpact'), children: [_jsx(Async, { load: impact, children: (i) => _jsxs(_Fragment, { children: [_jsxs("p", { children: [t('added'), ": ", (i.added ?? []).join(', ') || '–'] }), _jsxs("p", { children: [t('removed'), ": ", (i.removed ?? []).join(', ') || '–'] }), _jsxs("p", { children: [t('displayChanged'), ": ", (i.displayChanged ?? []).join(', ') || '–'] }), _jsxs("p", { children: [t('unmappedCodes'), ": ", (i.unmappedCodes ?? []).join(', ') || '–'] })] }) }), can('code-sets.export') && _jsxs("p", { children: [_jsx("button", { className: "btn small", disabled: exp.busy, onClick: () => exp.run(() => downloadCsv(`/terminology/releases/${encodeURIComponent(id ?? '')}/impact/export`, 'code-set-release-impact.csv')), children: t('downloadCsvLabel') }), exp.status] })] }), r && history.data && (history.data ?? []).length > 0 && (_jsx(Section, { title: t('csHistory'), children: _jsx(Table, { caption: t('csHistory'), head: [t('when'), t('what'), t('grantApproval'), t('requestedBy')], rows: (history.data ?? []).map((h) => [when(h.occurredAt, lang), h.action === 'ROLLBACK' ? t('csRollback') : t('csPublish'), h.approvalRef, h.actor]) }) })), r && can('code-sets.publish') && (_jsxs(Section, { title: t('csPublish'), children: [_jsx(Field, { label: t('grantApproval'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value) }) }), !approval && _jsx("p", { className: "muted", children: t('decisionNeedsRef') }), _jsxs("div", { className: "row-actions", children: [r.status === 'IMPORTED' && _jsx("button", { className: "btn primary", disabled: !approval || act.busy, onClick: () => post(`/terminology/releases/${encodeURIComponent(r.releaseId)}/publication`, { approvalRef: approval }), children: t('csPublish') }), r.status === 'ACTIVE' && _jsx(ConfirmButton, { className: "btn", label: t('csRollback'), disabled: !approval || act.busy, onConfirm: () => post('/terminology/rollbacks', { systemUri: r.systemUri, approvalRef: approval }) })] }), act.status] }))] }));
}
export function CodeSetsReports() {
    const { t, lang, can } = useSession();
    const releases = usePagedList('/terminology/releases');
    const exp = useAction();
    const canExport = can('code-sets.export');
    return (_jsxs(Page, { areaKey: "codeSets", kind: "reports", title: t('reportsTitle', { area: t('nav.codeSets') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsxs(Section, { title: t('csReleases'), children: [_jsx(Async, { load: releases, children: (list) => (_jsx(Table, { paged: true, caption: t('csReleases'), head: [t('csSystem'), t('csVersion'), t('csEdition'), t('status'), t('sumCount'), t('integrityDigest'), ...(canExport ? [t('actions')] : [])], numeric: [4], rows: list.map((r) => [systemName(r.systemUri), r.version, editionName(r.edition, lang), label(STATE_LABELS, r.status, lang), String(r.conceptCount), _jsxs("span", { className: "mono", children: [r.contentSha256?.slice(0, 12), "\u2026"] }, "d"), ...(canExport ? [_jsx("button", { type: "button", className: "btn small", disabled: exp.busy, "aria-label": `${t('downloadCsvLabel')} ${systemName(r.systemUri)} ${r.version}`, onClick: () => exp.run(() => downloadCsv(`/terminology/releases/${encodeURIComponent(r.releaseId)}/impact/export`, `code-set-release-impact-${r.version}.csv`)), children: t('downloadCsvLabel') }, "x")] : [])]) })) }), _jsx(Pager, { list: releases, count: releases.data?.length ?? 0 }), canExport && _jsx("p", { className: "muted", children: t('repExportHelp') }), exp.status] })] }));
}
