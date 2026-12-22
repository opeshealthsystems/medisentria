import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const C = '/programmes/child-health';
const UNITS = { WEIGHT: ['kg', 'g'], LENGTH_HEIGHT: ['cm'], MUAC: ['mm', 'cm'], HEAD_CIRCUMFERENCE: ['cm'], BILATERAL_OEDEMA: ['grade'] };
const STATUSES = ['REGISTERED', 'AWAITING_VERIFICATION', 'SCREENED', 'REFERRAL_OPEN', 'REFERRAL_CLOSED'];
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const st = (lang, v) => label(STATE_LABELS, v, lang);
export function ChildHealthWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const reg = useAction();
    const key = useRequestKey();
    const [filter, setFilter] = useState({ status: '', periodStart: '', periodEnd: '', search: '' });
    const [applied, setApplied] = useState(filter);
    const [f, setF] = useState({ familyName: '', givenName: '', birthDate: '', gender: 'female', areaCode: '' });
    const [candidates, setCandidates] = useState(null);
    const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v)).toString();
    const records = usePagedList(`${C}/records${qs ? `?${qs}` : ''}`, undefined, undefined, (b) => { const { items, ...head } = b; return { items: items ?? [], head }; });
    const body = (requestId) => ({ requestId, ...f });
    const submit = async (decision) => {
        const requestId = key.forContent({ f, decision });
        const x = await reg.run(() => api('POST', `${C}/records`, { child: body(requestId), decision: decision ? { ...decision, reasonCode: 'REVIEWED_IN_PERSON' } : null }));
        if (x) {
            key.done();
            nav(paths.record('programmesChildHealth', x.childId));
            return;
        }
        if (can('programmes.child-health.register')) {
            const c = await api('POST', `${C}/candidates`, body(requestId)).catch(() => null);
            if (c && c.length > 0)
                setCandidates(c);
        }
    };
    const reviewer = can('programmes.child-health.criteria.propose');
    return (_jsxs(Page, { areaKey: "programmesChildHealth", kind: "workspace", title: t('nav.programmesChildHealth'), description: t('desc.programmesChildHealth'), children: [_jsx(Section, { title: t('chFilter'), children: _jsxs(Form, { busy: false, submitLabel: t('chApply'), onSubmit: () => setApplied(filter), children: [_jsx(Field, { label: t('status'), children: (id) => _jsxs("select", { id: id, value: filter.status, onChange: (e) => setFilter({ ...filter, status: e.target.value }), children: [_jsx("option", { value: "", children: "\u2014" }), STATUSES.map((s) => _jsx("option", { value: s, children: st(lang, s) }, s))] }) }), _jsx(Field, { label: t('chPeriodStart'), children: (id) => _jsx("input", { id: id, type: "date", value: filter.periodStart, onChange: (e) => setFilter({ ...filter, periodStart: e.target.value }) }) }), _jsx(Field, { label: t('chPeriodEnd'), children: (id) => _jsx("input", { id: id, type: "date", value: filter.periodEnd, onChange: (e) => setFilter({ ...filter, periodEnd: e.target.value }) }) }), _jsx(Field, { label: t('chSearch'), children: (id) => _jsx("input", { id: id, value: filter.search, maxLength: 120, onChange: (e) => setFilter({ ...filter, search: e.target.value }) }) })] }) }), can('programmes.child-health.register') && (_jsxs(Section, { title: t('chRegister'), children: [_jsxs(Form, { busy: reg.busy, submitLabel: t('chRegister'), onSubmit: () => submit(), children: [_jsx(Field, { label: t('chFamily'), children: (id) => _jsx("input", { id: id, value: f.familyName, maxLength: 120, onChange: (e) => setF({ ...f, familyName: e.target.value }), required: true }) }), _jsx(Field, { label: t('chGiven'), children: (id) => _jsx("input", { id: id, value: f.givenName, maxLength: 120, onChange: (e) => setF({ ...f, givenName: e.target.value }), required: true }) }), _jsx(Field, { label: t('chBirth'), children: (id) => _jsx("input", { id: id, type: "date", value: f.birthDate, onChange: (e) => setF({ ...f, birthDate: e.target.value }), required: true }) }), _jsx(Field, { label: t('chGender'), children: (id) => _jsx("select", { id: id, value: f.gender, onChange: (e) => setF({ ...f, gender: e.target.value }), children: ['female', 'male', 'other', 'unknown'].map((g) => _jsx("option", { value: g, children: t(`chg.${g}`) }, g)) }) }), _jsx(Field, { label: t('chArea'), children: (id) => _jsx("input", { id: id, value: f.areaCode, onChange: (e) => setF({ ...f, areaCode: e.target.value }), required: true, pattern: CODE }) })] }), reg.status, candidates && (_jsx(Table, { caption: t('chCandidates'), head: [t('chFamily'), t('chGiven'), t('chBirth'), t('chScore'), t('actions')], rows: candidates.map((c) => [c.familyName, c.givenName, c.birthDate, c.score?.toFixed(2),
                            reviewer ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", onClick: () => submit({ type: 'SAME', targetChildId: c.childId }), children: t('chSame') }), _jsx("button", { className: "btn small", onClick: () => submit({ type: 'DIFFERENT' }), children: t('chDifferent') })] }, "a") : t('chNeedsReview')]) }))] })), (can('programmes.child-health.read') || can('programmes.child-health.criteria.propose') || can('programmes.child-health.criteria.decide')) && _jsx(ChildHealthCriteria, {}), _jsxs(Section, { title: t('chList'), children: [_jsx(Async, { load: records, children: (items) => (_jsxs(_Fragment, { children: [records.head && _jsx("p", { className: "muted", children: t('chFreshness', { when: when(records.head.asOf, lang), unverified: String(records.head.unverifiedMeasurements), open: String(records.head.openReferrals) }) }), _jsx(Table, { paged: true, caption: t('chList'), head: [t('chChild'), t('chBirth'), t('chArea'), t('status'), t('actions')], rows: items.map((r) => [`${r.familyName} ${r.givenName}`, r.birthDate, r.areaCode, _jsx(StatusBadge, { text: st(lang, r.status), tone: toneOf(r.status === 'REFERRAL_OPEN' ? 'PENDING' : r.status === 'AWAITING_VERIFICATION' ? 'PENDING' : 'ACTIVE') }, "s"), _jsx(Link, { className: "btn small", to: paths.record('programmesChildHealth', r.childId), children: t('openRecord') }, r.childId)]) })] })) }), _jsx(Pager, { list: records, count: records.data?.length ?? 0 })] })] }));
}
const EMPTY_RULE = { measurementCode: 'MUAC', unit: 'mm', method: 'TAPE', minAgeMonths: '6', maxAgeMonths: '59', lowerBound: '', upperBound: '', classification: '' };
const UPPER = '[A-Z][A-Z0-9_]{1,59}';
/** Governed age-specific classification criteria: one officer proposes a versioned rule set, a different clinician approves it (step-up), bound to the active programme definition. */
function ChildHealthCriteria() {
    const { t, lang, can, subject } = useSession();
    const list = usePagedList(`${C}/criteria`);
    const propose = useAction();
    const decide = useAction();
    const key = useRequestKey();
    const [version, setVersion] = useState('');
    const [rules, setRules] = useState([{ ...EMPTY_RULE }]);
    const [approvalRef, setApprovalRef] = useState('');
    const setRule = (i, k, v) => setRules(rules.map((r, j) => (j === i ? { ...r, [k]: v, ...(k === 'measurementCode' ? { unit: UNITS[v]?.[0] ?? '' } : {}) } : r)));
    const num = (v) => (v.trim() === '' ? null : Number(v));
    const doPropose = async () => {
        const body = { versionLabel: version, rules: rules.map((r) => ({ measurementCode: r.measurementCode, unit: r.unit, method: r.method, minAgeMonths: Number(r.minAgeMonths), maxAgeMonths: Number(r.maxAgeMonths),
                lowerBound: num(r.lowerBound), upperBound: num(r.upperBound), classification: r.classification })) };
        const criteriaId = key.forContent(body);
        const x = await propose.run(() => api('POST', `${C}/criteria`, { criteriaId, ...body }));
        if (x) {
            key.done();
            setVersion('');
            setRules([{ ...EMPTY_RULE }]);
            list.reload();
        }
    };
    const doDecide = async (id, decision) => { if (await decide.run(() => api('POST', `${C}/criteria/${encodeURIComponent(id)}/decision`, { decision, approvalRef })))
        list.reload(); };
    const bound = (r) => `${r.lowerBound ?? '—'} – ${r.upperBound ?? '—'} ${r.unit}`;
    return (_jsxs(Section, { title: t('chCriteria'), children: [_jsx("p", { className: "muted", children: t('chCriteriaHelp') }), _jsx(Async, { load: list, children: (sets) => sets.length === 0 ? _jsx("p", { className: "muted", children: t('chCriteriaNone') }) : (_jsxs(_Fragment, { children: [can('programmes.child-health.criteria.decide') && sets.some((c) => c.state === 'PROPOSED' && c.proposedBy !== subject) && _jsxs(_Fragment, { children: [_jsx(Notice, { kind: "info", role: "note", children: t('chDecideStepUp') }), _jsx(Field, { label: t('chApprovalRef'), children: (id) => _jsx("input", { id: id, value: approvalRef, onChange: (e) => setApprovalRef(e.target.value), pattern: REF }) })] }), sets.map((c) => (_jsx(Table, { paged: true, caption: `${c.versionLabel} · ${st(lang, c.state)}${c.packVersion ? ` · ${c.packVersion}` : ''}`, head: [t('chMeasureCode'), t('chMethod'), t('chAgeRange'), t('chBounds'), t('chClassification')], rows: [...(c.rules ?? []).map((r) => [r.measurementCode, r.method, `${r.minAgeMonths}–${r.maxAgeMonths}`, bound(r), r.classification]),
                                ...(c.state !== 'PROPOSED' ? [[t('chDecidedBy', { who: c.decidedBy ?? '—', ref: c.approvalRef ?? '—' }), '', '', '', '']] : []),
                                ...(c.state === 'PROPOSED' && can('programmes.child-health.criteria.decide') && c.proposedBy === subject ? [[t('chProposedBy', { who: c.proposedBy }), '', '', '', t('chOwnProposal')]] : []),
                                ...(c.state === 'PROPOSED' && !can('programmes.child-health.criteria.decide') ? [[t('chProposedBy', { who: c.proposedBy }), '', '', '', t('chAwaitingDecision')]] : []),
                                ...(c.state === 'PROPOSED' && can('programmes.child-health.criteria.decide') && c.proposedBy !== subject ? [[t('chProposedBy', { who: c.proposedBy }), '', '', '', _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: decide.busy || !approvalRef, onClick: () => doDecide(c.criteriaId, 'APPROVE'), children: t('chApproveCriteria') }), _jsx("button", { className: "btn small", disabled: decide.busy || !approvalRef, onClick: () => doDecide(c.criteriaId, 'REJECT'), children: t('chRejectCriteria') })] }, "d")]] : [])] }, c.criteriaId))), decide.status] })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 }), can('programmes.child-health.criteria.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('chProposeCriteria'), onSubmit: doPropose, children: [_jsx(Field, { label: t('chCriteriaVersion'), children: (id) => _jsx("input", { id: id, value: version, onChange: (e) => setVersion(e.target.value), required: true, pattern: CODE }) }), rules.map((r, i) => (_jsxs("fieldset", { className: "row-actions", children: [_jsx("legend", { children: t('chRuleN', { n: String(i + 1) }) }), _jsx(Field, { label: t('chMeasureCode'), children: (id) => _jsx("select", { id: id, value: r.measurementCode, onChange: (e) => setRule(i, 'measurementCode', e.target.value), children: Object.keys(UNITS).map((m) => _jsx("option", { value: m, children: m }, m)) }) }), _jsx(Field, { label: t('chUnit'), children: (id) => _jsx("select", { id: id, value: r.unit, onChange: (e) => setRule(i, 'unit', e.target.value), children: (UNITS[r.measurementCode] ?? []).map((u) => _jsx("option", { value: u, children: u }, u)) }) }), _jsx(Field, { label: t('chMethod'), children: (id) => _jsx("input", { id: id, value: r.method, onChange: (e) => setRule(i, 'method', e.target.value), required: true, pattern: UPPER }) }), _jsx(Field, { label: t('chMinAge'), children: (id) => _jsx("input", { id: id, type: "number", min: 0, max: 216, value: r.minAgeMonths, onChange: (e) => setRule(i, 'minAgeMonths', e.target.value), required: true }) }), _jsx(Field, { label: t('chMaxAge'), children: (id) => _jsx("input", { id: id, type: "number", min: 0, max: 216, value: r.maxAgeMonths, onChange: (e) => setRule(i, 'maxAgeMonths', e.target.value), required: true }) }), _jsx(Field, { label: t('chLower'), children: (id) => _jsx("input", { id: id, type: "number", step: "any", value: r.lowerBound, onChange: (e) => setRule(i, 'lowerBound', e.target.value) }) }), _jsx(Field, { label: t('chUpper'), children: (id) => _jsx("input", { id: id, type: "number", step: "any", value: r.upperBound, onChange: (e) => setRule(i, 'upperBound', e.target.value) }) }), _jsx(Field, { label: t('chClassification'), children: (id) => _jsx("input", { id: id, value: r.classification, onChange: (e) => setRule(i, 'classification', e.target.value), required: true, pattern: UPPER }) }), rules.length > 1 && _jsx("button", { type: "button", className: "btn small", onClick: () => setRules(rules.filter((_, j) => j !== i)), children: t('chRemoveRule') })] }, i))), _jsx("button", { type: "button", className: "btn small", onClick: () => setRules([...rules, { ...EMPTY_RULE }]), children: t('chAddRule') })] })), propose.status] }));
}
export function ChildHealthRecordPage({ id }) {
    const { t, lang, can, subject } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${C}/records/${rid}`), [id]);
    const add = useAction(), verify = useAction(), evaluate = useAction(), refer = useAction(), outcome = useAction();
    const addKey = useRequestKey(), refKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [m, setM] = useState({ measurementCode: 'MUAC', measurement: '', unit: 'mm', measurementMethod: '', sourceEvidence: '', measuredOn: '' });
    const [reason, setReason] = useState('SOURCE_CHECKED');
    const [r, setR] = useState({ evaluationId: '', referralRef: '', assignee: '', dueOn: '' });
    const [o, setO] = useState({ outcome: 'COMPLETED', reasonCode: 'ATTENDED_FACILITY' });
    const v = current ?? rec.data;
    const submitMeasurement = async () => {
        const measurementId = addKey.forContent(m);
        const x = await add.run(() => api('POST', `${C}/records/${rid}/measurements`, { ...m, measurement: Number(m.measurement), measurementId }));
        if (x) {
            addKey.done();
            setCurrent(x);
        }
    };
    const decide = async (mid, decision) => {
        const x = await verify.run(() => api('POST', `${C}/records/${rid}/measurements/${encodeURIComponent(mid)}/verification`, { decision, reasonCode: reason }));
        if (x)
            setCurrent(x);
    };
    const runEvaluation = async (mid) => {
        const x = await evaluate.run(() => api('POST', `${C}/records/${rid}/measurements/${encodeURIComponent(mid)}/evaluation`, { evaluationId: crypto.randomUUID() }));
        if (x)
            setCurrent(x);
    };
    const submitReferral = async () => {
        const referralId = refKey.forContent(r);
        const x = await refer.run(() => api('POST', `${C}/records/${rid}/referrals`, { ...r, referralId }));
        if (x) {
            refKey.done();
            setCurrent(x);
        }
    };
    const submitOutcome = async (referralId) => {
        const x = await outcome.run(() => api('POST', `${C}/records/${rid}/referrals/${encodeURIComponent(referralId)}/outcome`, o));
        if (x)
            setCurrent(x);
    };
    const referable = v ? (v.measurements ?? []).filter((x) => x.evaluationId && x.classification && x.classification !== 'NO_CRITERION_MET' && !(v.referrals ?? []).some((y) => y.evaluationId === x.evaluationId)) : [];
    return (_jsxs(Page, { areaKey: "programmesChildHealth", kind: "record", title: t('recordTitle', { area: t('nav.programmesChildHealth') }), recordLabel: v ? `${v.familyName} ${v.givenName}` : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsx(Section, { title: `${v.familyName} ${v.givenName}`, children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('chBirth') }), _jsx("dd", { children: v.birthDate }), _jsx("dt", { children: t('chArea') }), _jsx("dd", { children: v.areaCode }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: st(lang, v.status) }), _jsx("dt", { children: t('chImmunisation') }), _jsx("dd", { children: v.immunisation?.linked ? t('chImmSummary', { overdue: String(v.immunisation?.overdue), due: String(v.immunisation?.due), given: String(v.immunisation?.given) }) : t('chImmNotLinked') })] }) }), _jsxs(Section, { title: t('chMeasurements'), children: [_jsx("p", { className: "muted", children: t('chNoManualClass') }), can('programmes.child-health.verify') && _jsx(Field, { label: t('chVerifyReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), (v.measurements ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('chNoMeasurements') }) : (_jsx(Table, { caption: t('chMeasurements'), head: [t('chKind'), t('chValue'), t('chMethod'), t('chSource'), t('chAge'), t('chVerification'), t('chClassification')], rows: (v.measurements ?? []).map((x) => [st(lang, x.measurementCode), `${x.measurement} ${x.unit}`, x.measurementMethod, x.sourceEvidence, t('chMonths', { n: String(x.ageAtEventMonths) }),
                                    x.verification ? _jsx(StatusBadge, { text: st(lang, x.verification), tone: x.verification === 'VERIFIED' ? 'success' : 'danger' }, "s")
                                        : can('programmes.child-health.verify')
                                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(x.measurementId, 'VERIFIED'), children: t('chVerify') }), _jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(x.measurementId, 'REJECTED'), children: t('chReject') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('chPending'), tone: toneOf('PENDING') }, "p"),
                                    x.classification ? `${st(lang, x.classification)} (${x.criteriaVersion ?? ''})`
                                        : x.verification === 'VERIFIED' && can('programmes.child-health.evaluate')
                                            ? _jsx("button", { className: "btn small", disabled: evaluate.busy, onClick: () => runEvaluation(x.measurementId), children: t('chEvaluate') }, "e") : '—']) })), verify.status, evaluate.status, can('programmes.child-health.measure') && (_jsxs(Form, { busy: add.busy, submitLabel: t('chAddMeasurement'), onSubmit: submitMeasurement, children: [_jsx(Field, { label: t('chKind'), children: (fid) => _jsx("select", { id: fid, value: m.measurementCode, onChange: (e) => setM({ ...m, measurementCode: e.target.value, unit: UNITS[e.target.value][0] }), children: Object.keys(UNITS).map((k) => _jsx("option", { value: k, children: st(lang, k) }, k)) }) }), _jsx(Field, { label: t('chValue'), children: (fid) => _jsx("input", { id: fid, type: "number", step: "0.001", min: "0", value: m.measurement, onChange: (e) => setM({ ...m, measurement: e.target.value }), required: true }) }), _jsx(Field, { label: t('chUnit'), children: (fid) => _jsx("select", { id: fid, value: m.unit, onChange: (e) => setM({ ...m, unit: e.target.value }), children: UNITS[m.measurementCode].map((u) => _jsx("option", { value: u, children: u }, u)) }) }), _jsx(Field, { label: t('chMethod'), children: (fid) => _jsx("input", { id: fid, value: m.measurementMethod, onChange: (e) => setM({ ...m, measurementMethod: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('chSource'), children: (fid) => _jsx("input", { id: fid, value: m.sourceEvidence, onChange: (e) => setM({ ...m, sourceEvidence: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('chMeasuredOn'), children: (fid) => _jsx("input", { id: fid, type: "date", value: m.measuredOn, onChange: (e) => setM({ ...m, measuredOn: e.target.value }), required: true }) })] })), add.status] }), _jsxs(Section, { title: t('chReferrals'), children: [(v.referrals ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('chNoReferrals') }) : (_jsx(Table, { caption: t('chReferrals'), head: [t('chReferralRef'), t('chAssignee'), t('chDue'), t('chOutcome')], rows: (v.referrals ?? []).map((x) => [x.referralRef, x.assignee, x.dueOn,
                                    x.outcome ? st(lang, x.outcome)
                                        : can('programmes.child-health.referral.outcome') && subject === x.assignee
                                            ? _jsx("button", { className: "btn small", disabled: outcome.busy, onClick: () => submitOutcome(x.referralId), children: t('chRecordOutcome') }, "o")
                                            : _jsx(StatusBadge, { text: x.overdue ? t('chOverdue') : t('chOpen'), tone: x.overdue ? 'danger' : toneOf('PENDING') }, "w")]) })), can('programmes.child-health.referral.outcome') && (v.referrals ?? []).some((x) => !x.outcome) && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('chOutcome'), children: (fid) => _jsx("select", { id: fid, value: o.outcome, onChange: (e) => setO({ ...o, outcome: e.target.value }), children: ['COMPLETED', 'NOT_COMPLETED', 'DECLINED'].map((x) => _jsx("option", { value: x, children: st(lang, x) }, x)) }) }), _jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: o.reasonCode, onChange: (e) => setO({ ...o, reasonCode: e.target.value }), pattern: CODE }) })] })), outcome.status, can('programmes.child-health.referral.assign') && referable.length > 0 && (_jsxs(Form, { busy: refer.busy, submitLabel: t('chAssign'), onSubmit: submitReferral, children: [_jsx(Field, { label: t('chClassification'), children: (fid) => _jsxs("select", { id: fid, value: r.evaluationId, onChange: (e) => setR({ ...r, evaluationId: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), referable.map((x) => _jsx("option", { value: x.evaluationId, children: `${st(lang, x.classification)} · ${x.measuredOn}` }, x.evaluationId))] }) }), _jsx(Field, { label: t('chReferralRef'), children: (fid) => _jsx("input", { id: fid, value: r.referralRef, onChange: (e) => setR({ ...r, referralRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('chAssignee'), children: (fid) => _jsx("input", { id: fid, value: r.assignee, onChange: (e) => setR({ ...r, assignee: e.target.value }), required: true }) }), _jsx(Field, { label: t('chDue'), children: (fid) => _jsx("input", { id: fid, type: "date", value: r.dueOn, onChange: (e) => setR({ ...r, dueOn: e.target.value }), required: true }) })] })), refer.status] })] }))] }));
}
export function ChildHealthReports() {
    const { t, lang } = useSession();
    const [q, setQ] = useState({ periodStart: '', periodEnd: '', areaCode: '' });
    const [applied, setApplied] = useState(q);
    const qs = new URLSearchParams(Object.entries(applied).filter(([, v]) => v)).toString();
    const report = useLoad(() => api('GET', `${C}/report${qs ? `?${qs}` : ''}`), [qs]);
    return (_jsxs(Page, { areaKey: "programmesChildHealth", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesChildHealth') }), children: [_jsx("p", { className: "muted", children: t('chRepHelp') }), _jsxs(Form, { busy: false, submitLabel: t('chApply'), onSubmit: () => setApplied(q), children: [_jsx(Field, { label: t('chPeriodStart'), children: (id) => _jsx("input", { id: id, type: "date", value: q.periodStart, onChange: (e) => setQ({ ...q, periodStart: e.target.value }) }) }), _jsx(Field, { label: t('chPeriodEnd'), children: (id) => _jsx("input", { id: id, type: "date", value: q.periodEnd, onChange: (e) => setQ({ ...q, periodEnd: e.target.value }) }) }), _jsx(Field, { label: t('chArea'), children: (id) => _jsx("input", { id: id, value: q.areaCode, onChange: (e) => setQ({ ...q, areaCode: e.target.value }), pattern: CODE }) })] }), _jsx(ExportCsv, { path: `${C}/report/export${qs ? `?${qs}` : ''}`, filename: "child-health-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsx(Section, { title: t('chRepTitle'), children: _jsx(Table, { caption: t('chRepTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                            ...(r.cells ?? []).map((c) => [t(`chc.${c.indicator}`), c.suppressed ? t('chRepWithheld') : String(c.value)]),
                            [t('chRepCoverage'), r.screeningCoveragePercent ?? t('repNoData')],
                            [t('chRepDenominator'), r.denominatorAvailable ? `${r.denominatorSource ?? ''} (${r.denominatorYear ?? ''})` : t('chRepNoDenominator')],
                            [t('chRepCompletion'), r.referralCompletionPercent ?? t('repNoData')],
                            [t('chRepUnverified'), String(r.unverifiedMeasurements)],
                            [t('chRepVersion'), r.definitionVersion ? `${r.definitionVersion} / ${r.packVersion ?? ''}` : t('repNoData')],
                            [t('chRepPeriod'), `${r.periodStart} – ${r.periodEnd}`],
                            [t('chRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]
                        ] }) })) })] }));
}
