import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const CELL_LABELS = { CONFIRMED_CASES: 'malRepConfirmed', LINKED_NO_LONGER_CONFIRMED: 'malRepNoLonger', TESTED: 'malRepTested', TESTED_POSITIVE: 'malRepPositive', TREATMENT_RECORDED: 'malRepTreated',
    DEATHS: 'malRepDeaths', WITHOUT_OUTCOME: 'malRepNoOutcome', PREVENTION_RECORDED: 'malRepPrevention', RECURRENCE_NOT_RECONCILED: 'malRepRecurrence' };
const M = '/programmes/malaria';
const KINDS = ['TEST', 'TREATMENT', 'PREVENTION', 'OUTCOME', 'FOLLOW_UP'];
const RESULTS = { TEST: ['POSITIVE', 'NEGATIVE', 'INCONCLUSIVE'], OUTCOME: ['RECOVERED', 'DIED', 'REFERRED', 'LOST_TO_FOLLOW_UP', 'UNKNOWN'], TREATMENT: null, PREVENTION: null, FOLLOW_UP: null };
const tone = (s) => (['APPROVED'].includes(s) ? 'success' : ['REJECTED'].includes(s) ? 'danger' : ['PROPOSED'].includes(s) ? 'info' : toneOf(s));
const Badge = ({ state }) => { const { lang } = useSession(); return _jsx(StatusBadge, { text: label(STATE_LABELS, state, lang), tone: tone(state) }); };
export function MalariaWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const link = useAction();
    const key = useRequestKey();
    const [pick, setPick] = useState('');
    const records = usePagedList(`${M}/records`, undefined, 200);
    const eligible = useLoad(() => (can('programmes.malaria.link') ? api('GET', `${M}/eligible-episodes`) : Promise.resolve([])));
    const definitions = usePagedList(`${M}/definitions`);
    const submit = async () => {
        const chosen = eligible.data?.find((e) => e.episodeId === pick);
        if (!chosen)
            return;
        const recordId = key.forContent({ pick });
        const v = await link.run(() => api('POST', `${M}/records`, { recordId, episodeId: chosen.episodeId, definitionId: chosen.definitionId }));
        if (v) {
            key.done();
            nav(paths.record('programmesMalaria', v.recordId));
        }
    };
    return (_jsxs(Page, { areaKey: "programmesMalaria", kind: "workspace", title: t('nav.programmesMalaria'), description: t('desc.programmesMalaria'), children: [can('programmes.malaria.link') && (_jsxs(Section, { title: t('malLink'), children: [_jsx(Async, { load: eligible, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('malNoneEligible') }) : (_jsx(Form, { busy: link.busy, submitLabel: t('malLink'), onSubmit: submit, children: _jsx(Field, { label: t('malEpisode'), children: (id) => (_jsxs("select", { id: id, value: pick, onChange: (e) => setPick(e.target.value), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((e) => _jsxs("option", { value: e.episodeId, children: [e.conditionCode, " \u00B7 ", e.patientLink] }, e.episodeId))] })) }) })) }), link.status] })), _jsxs(Section, { title: t('malList'), children: [_jsx(Async, { load: records, children: (rows) => (_jsx(Table, { paged: true, caption: t('malList'), head: [t('sigCondition'), t('malStill'), t('malOutcome'), t('actions')], rows: rows.map((r) => [r.patientLink, r.stillConfirmed ? t('malStillYes') : t('malStillNo'), r.latestOutcome ? label(STATE_LABELS, r.latestOutcome, lang) : t('malNoOutcome'), _jsx(Link, { className: "btn small", to: paths.record('programmesMalaria', r.recordId), children: t('openRecord') }, r.recordId)]) })) }), _jsx(Pager, { list: records, count: records.data?.length ?? 0 })] }), _jsx(DefinitionSection, { definitions: definitions })] }));
}
function DefinitionSection({ definitions }) {
    const { t, can } = useSession();
    const propose = useAction();
    const decide = useAction();
    const key = useRequestKey();
    const [policy, setPolicy] = useState('');
    const [approval, setApproval] = useState('');
    const policies = useLoad(() => (can('programmes.malaria.definitions.propose') ? apiAll('/surveillance/policies') : Promise.resolve([])));
    const submit = async () => {
        const definitionId = key.forContent({ policy });
        const v = await propose.run(() => api('POST', `${M}/definitions`, { definitionId, policyId: policy }));
        if (v) {
            key.done();
            definitions.reload();
        }
    };
    const act = async (id, decision) => { const r = await decide.run(() => api('POST', `${M}/definitions/${id}/decision`, { decision, approvalRef: approval })); if (r)
        definitions.reload(); };
    return (_jsxs(Section, { title: t('malDefs'), children: [_jsx("p", { className: "muted", children: t('malDefHelp') }), can('programmes.malaria.definitions.propose') && (_jsx(Async, { load: policies, children: (rows) => (_jsx(Form, { busy: propose.busy, submitLabel: t('malPropose'), onSubmit: submit, children: _jsx(Field, { label: t('malPolicy'), children: (id) => (_jsxs("select", { id: id, value: policy, onChange: (e) => setPolicy(e.target.value), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.filter((p) => p.state === 'APPROVED').map((p) => _jsxs("option", { value: p.policyId, children: [p.diseaseCode, " \u00B7 ", p.codeSystem, " ", p.codeVersion] }, p.policyId))] })) }) })) })), propose.status, can('programmes.malaria.definitions.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: definitions, children: (rows) => (_jsx(Table, { paged: true, caption: t('malDefs'), head: [t('polCondition'), t('polVersion'), t('status'), t('actions')], rows: rows.map((d) => [d.conditionCode, `${d.codeSystem} ${d.codeVersion}`, _jsx(Badge, { state: d.state }, "b"), d.state === 'PROPOSED' && can('programmes.malaria.definitions.decide')
                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(d.definitionId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(d.definitionId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: definitions, count: definitions.data?.length ?? 0 }), decide.status] }));
}
export function MalariaRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rec = useLoad(() => api('GET', `${M}/records/${encodeURIComponent(id ?? '')}`), [id]);
    const add = useAction();
    const review = useAction();
    const addKey = useRequestKey();
    const reviewKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [f, setF] = useState({ kind: 'TEST', evidenceRef: '', resultCode: 'POSITIVE', occurredOn: '' });
    const [r, setR] = useState({ decision: 'RECURRENCE', relatedRecordId: '', reasonCode: 'SAME_ILLNESS' });
    const v = current ?? rec.data;
    const results = RESULTS[f.kind];
    const setKind = (kind) => setF({ ...f, kind, resultCode: RESULTS[kind]?.[0] ?? 'RECORDED' });
    const submitEvidence = async () => {
        const evidenceId = addKey.forContent(f);
        const x = await add.run(() => api('POST', `${M}/records/${encodeURIComponent(id ?? '')}/evidence`, { ...f, evidenceId, occurredOn: new Date(f.occurredOn).toISOString() }));
        if (x) {
            addKey.done();
            setCurrent(x);
        }
    };
    const submitReview = async () => {
        const reconciliationId = reviewKey.forContent(r);
        const x = await review.run(() => api('POST', `${M}/records/${encodeURIComponent(id ?? '')}/reconciliation`, { ...r, reconciliationId, relatedRecordId: r.relatedRecordId || null }));
        if (x) {
            reviewKey.done();
            setCurrent(x);
        }
    };
    return (_jsxs(Page, { areaKey: "programmesMalaria", kind: "record", title: t('recordTitle', { area: t('nav.programmesMalaria') }), recordLabel: v?.patientLink, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsx(Section, { title: v.patientLink, children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('malStill') }), _jsxs("dd", { children: [v.stillConfirmed ? t('malStillYes') : t('malStillNo'), v.caseClassification ? ` · ${label(STATE_LABELS, v.caseClassification, lang)}` : ''] }), _jsx("dt", { children: t('polVersion') }), _jsx("dd", { children: v.policyVersion }), _jsx("dt", { children: t('malOutcome') }), _jsx("dd", { children: v.latestOutcome ? label(STATE_LABELS, v.latestOutcome, lang) : t('malNoOutcome') }), _jsx("dt", { children: t('malPossible') }), _jsx("dd", { children: (v.possibleRecurrences ?? []).length === 0 ? '—' : (v.possibleRecurrences ?? []).map((x) => _jsxs(Link, { to: paths.record('programmesMalaria', x), children: [x.slice(0, 8), " "] }, x)) })] }) }), _jsxs(Section, { title: t('malEvidence'), children: [_jsx("p", { className: "muted", children: t('malNoDose') }), (v.evidence ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('malNoEvidence') }) : (_jsx(Table, { caption: t('malEvidence'), head: [t('malKind'), t('malRef'), t('malResult'), t('malDate')], rows: (v.evidence ?? []).map((e) => [label(STATE_LABELS, e.kind, lang), e.evidenceRef, label(STATE_LABELS, e.resultCode, lang), when(e.occurredOn, lang)]) })), can('programmes.malaria.link') && (_jsxs(Form, { busy: add.busy, submitLabel: t('malAdd'), onSubmit: submitEvidence, children: [_jsx(Field, { label: t('malKind'), children: (fid) => _jsx("select", { id: fid, value: f.kind, onChange: (e) => setKind(e.target.value), children: KINDS.map((k) => _jsx("option", { value: k, children: label(STATE_LABELS, k, lang) }, k)) }) }), _jsx(Field, { label: t('malRef'), children: (fid) => _jsx("input", { id: fid, value: f.evidenceRef, onChange: (e) => setF({ ...f, evidenceRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('malResult'), children: (fid) => results
                                            ? _jsx("select", { id: fid, value: f.resultCode, onChange: (e) => setF({ ...f, resultCode: e.target.value }), children: results.map((x) => _jsx("option", { value: x, children: label(STATE_LABELS, x, lang) }, x)) })
                                            : _jsx("input", { id: fid, value: f.resultCode, onChange: (e) => setF({ ...f, resultCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('malDate'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: f.occurredOn, onChange: (e) => setF({ ...f, occurredOn: e.target.value }), required: true }) })] })), add.status] }), _jsxs(Section, { title: t('malReviews'), children: [(v.reconciliations ?? []).length > 0 && _jsx(Table, { caption: t('malReviews'), head: [t('malDecision'), t('sigReason')], rows: (v.reconciliations ?? []).map((x) => [label(STATE_LABELS, x.decision, lang), x.reasonCode]) }), can('programmes.malaria.reconcile') && (_jsxs(Form, { busy: review.busy, submitLabel: t('malReconcileDo'), onSubmit: submitReview, children: [_jsx(Field, { label: t('malDecision'), children: (fid) => _jsx("select", { id: fid, value: r.decision, onChange: (e) => setR({ ...r, decision: e.target.value }), children: ['RECURRENCE', 'NEW_ILLNESS', 'FOLLOW_UP_DONE'].map((k) => _jsx("option", { value: k, children: label(STATE_LABELS, k, lang) }, k)) }) }), _jsx(Field, { label: t('malRelated'), children: (fid) => _jsxs("select", { id: fid, value: r.relatedRecordId, onChange: (e) => setR({ ...r, relatedRecordId: e.target.value }), children: [_jsx("option", { value: "", children: "\u2014" }), (v.possibleRecurrences ?? []).map((x) => _jsx("option", { value: x, children: x.slice(0, 8) }, x))] }) }), _jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: r.reasonCode, onChange: (e) => setR({ ...r, reasonCode: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) })] })), review.status] })] }))] }));
}
export function MalariaReports() {
    const { t } = useSession();
    const report = useLoad(() => api('GET', `${M}/report`));
    return (_jsxs(Page, { areaKey: "programmesMalaria", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesMalaria') }), children: [_jsx("p", { className: "muted", children: t('malRepSource') }), _jsx(ReportExport, { path: `${M}/report/export`, filename: "malaria-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsxs(Section, { title: t('malRepTitle'), children: [_jsx(Table, { caption: t('malRepTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                ...(r.cells ?? []).map((c) => [t(CELL_LABELS[c.indicator] ?? 'what'), c.suppressed ? t('ncdRepWithheld') : String(c.value)]),
                                [t('malRepCoverage'), r.interventionCoveragePercent ?? t('repNoData')]
                            ] }), (r.cells ?? []).some((c) => c.suppressed) && _jsx("p", { className: "muted", children: t('moRepSuppressed') })] })) })] }));
}
