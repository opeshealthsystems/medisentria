import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, FilterBar } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { FacilityPicker } from '../components/FacilityPicker';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { oneOf, useUrlFilters } from '../hooks/useUrlFilters';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const N = '/programmes/neglected-tropical-diseases';
const NS = 'programmes.neglected-tropical-diseases';
const INTERVENTION_EVENTS = ['SCREENED', 'TREATED', 'REFUSED', 'ABSENT'];
const CASE_EVENTS = ['TREATED', 'FOLLOW_UP', 'DISABILITY_CARE'];
const tone = (s) => (s === 'ACTIVE' || s === 'VERIFIED' ? 'success' : s === 'REJECTED' || s === 'PACK_NOT_IN_FORCE' ? 'danger' : toneOf(s));
const Badge = ({ state }) => { const { lang } = useSession(); return _jsx(StatusBadge, { text: label(STATE_LABELS, state, lang), tone: tone(state) }); };
const FILTERS = { status: oneOf(['ACTIVE', 'PACK_NOT_IN_FORCE']) };
export function NtdWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const act = useAction();
    const key = useRequestKey();
    const [pack, setPack] = useState('');
    const [indicator, setIndicator] = useState('');
    const [{ status }, setFilters] = useUrlFilters(FILTERS);
    const setStatus = (v) => setFilters({ status: v });
    const [search, setSearch] = useState('');
    const list = usePagedList(`${N}/records`, undefined, 200);
    const options = useLoad(() => (can(`${NS}.activate`) ? api('GET', `${N}/packages`) : Promise.resolve([])));
    const submit = async () => {
        const programmeId = key.forContent({ pack, indicator });
        const v = await act.run(() => api('POST', `${N}/records`, { programmeId, packId: pack, indicatorVersion: indicator }));
        if (v) {
            key.done();
            nav(paths.record('programmesNtd', v.programmeId));
        }
    };
    return (_jsxs(Page, { areaKey: "programmesNtd", kind: "workspace", title: t('nav.programmesNtd'), description: t('desc.programmesNtd'), children: [can(`${NS}.activate`) && (_jsxs(Section, { title: t('ntdActivate'), children: [_jsx("p", { className: "muted", children: t('ntdActivateHelp') }), _jsx(Async, { load: options, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ntdNoPackages') }) : (_jsxs(Form, { busy: act.busy, submitLabel: t('ntdActivate'), onSubmit: submit, children: [_jsx(Field, { label: t('ntdPackage'), children: (id) => (_jsxs("select", { id: id, value: pack, onChange: (e) => setPack(e.target.value), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((o) => _jsxs("option", { value: o.packId, children: [o.programmeRef, " \u00B7 ", o.versionLabel, " \u00B7 ", o.conditionCode] }, o.packId))] })) }), _jsx(Field, { label: t('ntdIndicator'), children: (id) => _jsx("input", { id: id, value: indicator, onChange: (e) => setIndicator(e.target.value), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) })] })) }), act.status] })), _jsxs(Section, { title: t('ntdList'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('status'), children: (id) => (_jsxs("select", { id: id, value: status, onChange: (e) => setStatus(e.target.value), children: [_jsx("option", { value: "", children: "\u2014" }), ['ACTIVE', 'PACK_NOT_IN_FORCE'].map((s) => _jsx("option", { value: s, children: label(STATE_LABELS, s, lang) }, s))] })) }), _jsx(Field, { label: t('ntdSearch'), children: (id) => _jsx("input", { id: id, value: search, onChange: (e) => setSearch(e.target.value) }) })] }), _jsx(Async, { load: list, children: (rows) => {
                            const shown = rows.filter((r) => (!status || r.status === status) && (!search || `${r.programmeRef} ${r.conditionCode}`.toLowerCase().includes(search.toLowerCase())));
                            return shown.length === 0 ? _jsx("p", { className: "muted", children: t('ntdNone') }) : (_jsx(Table, { paged: true, caption: t('ntdList'), head: [t('ntdProgramme'), t('ntdCondition'), t('ntdIndicator'), t('status'), t('actions')], rows: shown.map((r) => [`${r.programmeRef} · ${r.packVersion}`, r.conditionCode, r.indicatorVersion, _jsx(Badge, { state: r.status }, "b"), _jsx(Link, { className: "btn small", to: paths.record('programmesNtd', r.programmeId), children: t('openRecord') }, r.programmeId)]) }));
                        } }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function NtdRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${N}/records/${rid}`), [id]);
    const eligible = useLoad(() => (can(`${NS}.register`) ? api('GET', `${N}/records/${rid}/eligible-episodes`) : Promise.resolve([])), [id]);
    const [current, setCurrent] = useState(null);
    const cohortAct = useAction();
    const caseAct = useAction();
    const eventAct = useAction();
    const reviewAct = useAction();
    const cohortKey = useRequestKey();
    const caseKey = useRequestKey();
    const eventKey = useRequestKey();
    const reviewKey = useRequestKey();
    const [c, setC] = useState({ kind: 'INTERVENTION', cohortRef: '', areaCode: '', ageBand: 'all', sex: 'all', referenceYear: String(new Date().getFullYear() - 1), facilityRef: '' });
    const [k, setK] = useState({ cohortId: '', episodeId: '' });
    const [e, setE] = useState({ cohortId: '', kind: 'TREATED', peopleCount: '', eventRef: '', occurredOn: '' });
    const [reason, setReason] = useState('TALLY_CHECKED');
    const v = current ?? rec.data;
    const done = (x) => { if (x) {
        setCurrent(x);
        eligible.reload();
    } return !!x; };
    const submitCohort = async () => {
        const cohortId = cohortKey.forContent(c);
        const facilityRef = c.facilityRef || null;
        const body = c.kind === 'CASE' ? { cohortId, kind: c.kind, cohortRef: c.cohortRef, facilityRef } : { cohortId, ...c, referenceYear: Number(c.referenceYear), facilityRef };
        if (done(await cohortAct.run(() => api('POST', `${N}/records/${rid}/cohorts`, body))))
            cohortKey.done();
    };
    const submitCase = async () => {
        const caseId = caseKey.forContent(k);
        if (done(await caseAct.run(() => api('POST', `${N}/records/${rid}/cohorts/${encodeURIComponent(k.cohortId)}/cases`, { caseId, episodeId: k.episodeId }))))
            caseKey.done();
    };
    const submitEvent = async () => {
        const eventId = eventKey.forContent(e);
        if (done(await eventAct.run(() => api('POST', `${N}/records/${rid}/cohorts/${encodeURIComponent(e.cohortId)}/events`, { eventId, kind: e.kind, peopleCount: Number(e.peopleCount), eventRef: e.eventRef, occurredOn: e.occurredOn }))))
            eventKey.done();
    };
    const review = async (eventId, decision) => {
        const reviewId = reviewKey.forContent({ eventId, decision, reason });
        if (done(await reviewAct.run(() => api('POST', `${N}/records/${rid}/events/${encodeURIComponent(eventId)}/review`, { reviewId, decision, reasonCode: reason }))))
            reviewKey.done();
    };
    const caseCohorts = (v?.cohorts ?? []).filter((x) => x.kind === 'CASE') ?? [];
    const chosen = (v?.cohorts ?? []).find((x) => x.cohortId === e.cohortId);
    const kinds = chosen?.kind === 'CASE' ? CASE_EVENTS : INTERVENTION_EVENTS;
    return (_jsxs(Page, { areaKey: "programmesNtd", kind: "record", title: t('recordTitle', { area: t('nav.programmesNtd') }), recordLabel: v ? `${v.programmeRef} · ${v.packVersion}` : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.programmeRef} · ${v.packVersion}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(Badge, { state: v.status }) }), _jsx("dt", { children: t('ntdCondition') }), _jsxs("dd", { children: [v.conditionCode, " \u00B7 ", v.codeSystem, " ", v.codeVersion] }), _jsx("dt", { children: t('ntdIndicator') }), _jsx("dd", { children: v.indicatorVersion }), _jsx("dt", { children: t('ntdActivatedBy') }), _jsx("dd", { children: v.activatedBy })] }), _jsx("p", { className: "muted", children: t('ntdSeparate') })] }), _jsxs(Section, { title: t('ntdCohorts'), children: [(v.cohorts ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('ntdNoCohorts') }) : (_jsx(Table, { caption: t('ntdCohorts'), head: [t('ntdCohortRef'), t('ntdCohortKind'), t('ntdCases'), t('ntdTreated'), t('ntdDenominator'), t('ntdCoverage')], rows: (v.cohorts ?? []).map((x) => [x.cohortRef, label(STATE_LABELS, x.kind, lang), x.kind === 'CASE' ? String((x.cases ?? []).filter((y) => y.stillConfirmed).length) : '—',
                                    x.kind === 'INTERVENTION' ? String(x.verifiedTreated) : '—', x.kind === 'INTERVENTION' ? (x.approvedDenominator == null ? t('ntdNoDenominator') : String(x.approvedDenominator)) : '—',
                                    x.kind === 'INTERVENTION' ? (x.coveragePercent ?? t('repNoData')) : '—']) })), can(`${NS}.register`) && v.status === 'ACTIVE' && (_jsxs(Form, { busy: cohortAct.busy, submitLabel: t('ntdRegisterCohort'), onSubmit: submitCohort, children: [_jsx(Field, { label: t('ntdCohortKind'), children: (fid) => _jsx("select", { id: fid, value: c.kind, onChange: (x) => setC({ ...c, kind: x.target?.value }), children: ['INTERVENTION', 'CASE'].map((y) => _jsx("option", { value: y, children: label(STATE_LABELS, y, lang) }, y)) }) }), _jsx(Field, { label: t('ntdCohortRef'), children: (fid) => _jsx("input", { id: fid, value: c.cohortRef, onChange: (x) => setC({ ...c, cohortRef: x.target?.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), c.kind === 'INTERVENTION' && (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('ntdArea'), children: (fid) => _jsx("input", { id: fid, value: c.areaCode, onChange: (x) => setC({ ...c, areaCode: x.target?.value }), required: true }) }), _jsx(Field, { label: t('ntdAgeBand'), children: (fid) => _jsx("input", { id: fid, value: c.ageBand, onChange: (x) => setC({ ...c, ageBand: x.target?.value }), required: true }) }), _jsx(Field, { label: t('ntdSex'), children: (fid) => _jsx("select", { id: fid, value: c.sex, onChange: (x) => setC({ ...c, sex: x.target?.value }), children: ['all', 'female', 'male'].map((y) => _jsx("option", { value: y, children: t(`ntdSex.${y}`) }, y)) }) }), _jsx(Field, { label: t('ntdYear'), children: (fid) => _jsx("input", { id: fid, type: "number", value: c.referenceYear, onChange: (x) => setC({ ...c, referenceYear: x.target?.value }), required: true }) })] })), _jsx(FacilityPicker, { base: N, value: c.facilityRef, onChange: (f) => setC({ ...c, facilityRef: f }) })] })), cohortAct.status] }), can(`${NS}.register`) && v.status === 'ACTIVE' && caseCohorts.length > 0 && (_jsxs(Section, { title: t('ntdRegisterCase'), children: [_jsx(Async, { load: eligible, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ntdNoneEligible') }) : (_jsxs(Form, { busy: caseAct.busy, submitLabel: t('ntdRegisterCase'), onSubmit: submitCase, children: [_jsx(Field, { label: t('ntdCohort'), children: (fid) => _jsxs("select", { id: fid, value: k.cohortId, onChange: (x) => setK({ ...k, cohortId: x.target?.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), caseCohorts.map((x) => _jsx("option", { value: x.cohortId, children: x.cohortRef }, x.cohortId))] }) }), _jsx(Field, { label: t('ntdEpisode'), children: (fid) => _jsxs("select", { id: fid, value: k.episodeId, onChange: (x) => setK({ ...k, episodeId: x.target?.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((x) => _jsxs("option", { value: x.episodeId, children: [x.conditionCode, " \u00B7 ", x.patientLink] }, x.episodeId))] }) })] })) }), caseAct.status] })), _jsxs(Section, { title: t('ntdEvents'), children: [_jsx("p", { className: "muted", children: t('ntdAggregate') }), can(`${NS}.verify`) && _jsx(Field, { label: t('ntdReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (x) => setReason(x.target?.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), (v.cohorts ?? []).flatMap((x) => x.events).length === 0 ? _jsx("p", { className: "muted", children: t('ntdNoEvents') }) : (_jsx(Table, { caption: t('ntdEvents'), head: [t('ntdCohort'), t('ntdEventKind'), t('ntdPeople'), t('ntdEventRef'), t('ntdDate'), t('ntdReview'), t('actions')], rows: (v.cohorts ?? []).flatMap((x) => (x.events ?? []).map((y) => [x.cohortRef, label(STATE_LABELS, y.kind, lang), String(y.peopleCount), y.eventRef, y.occurredOn,
                                    y.review ? _jsx(Badge, { state: y.review }, "r") : t('ntdAwaiting'),
                                    !y.review && can(`${NS}.verify`) ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: reviewAct.busy || !reason, onClick: () => review(y.eventId, 'VERIFY'), children: t('ntdVerify') }), _jsx("button", { className: "btn small", disabled: reviewAct.busy || !reason, onClick: () => review(y.eventId, 'REJECT'), children: t('reject') })] }, "a") : ''])) })), reviewAct.status, can(`${NS}.record`) && v.status === 'ACTIVE' && (v.cohorts ?? []).length > 0 && (_jsxs(Form, { busy: eventAct.busy, submitLabel: t('ntdRecordEvent'), onSubmit: submitEvent, children: [_jsx(Field, { label: t('ntdCohort'), children: (fid) => _jsxs("select", { id: fid, value: e.cohortId, onChange: (x) => setE({ ...e, cohortId: x.target?.value, kind: 'TREATED' }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), (v.cohorts ?? []).map((x) => _jsx("option", { value: x.cohortId, children: x.cohortRef }, x.cohortId))] }) }), _jsx(Field, { label: t('ntdEventKind'), children: (fid) => _jsx("select", { id: fid, value: e.kind, onChange: (x) => setE({ ...e, kind: x.target?.value }), children: kinds.map((y) => _jsx("option", { value: y, children: label(STATE_LABELS, y, lang) }, y)) }) }), _jsx(Field, { label: t('ntdPeople'), children: (fid) => _jsx("input", { id: fid, type: "number", min: 0, value: e.peopleCount, onChange: (x) => setE({ ...e, peopleCount: x.target?.value }), required: true }) }), _jsx(Field, { label: t('ntdEventRef'), children: (fid) => _jsx("input", { id: fid, value: e.eventRef, onChange: (x) => setE({ ...e, eventRef: x.target?.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('ntdDate'), children: (fid) => _jsx("input", { id: fid, type: "date", value: e.occurredOn, onChange: (x) => setE({ ...e, occurredOn: x.target?.value }), required: true }) })] })), eventAct.status] })] }))] }));
}
export function NtdReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `${N}/report`));
    return (_jsxs(Page, { areaKey: "programmesNtd", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesNtd') }), children: [_jsx("p", { className: "muted", children: t('ntdRepSource') }), _jsx(ReportExport, { path: `${N}/report/export`, filename: "tropical-diseases-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsxs(Section, { title: t('ntdRepTitle'), children: [(r.programmes ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('ntdNone') }) : (_jsx(Table, { caption: t('ntdRepTitle'), head: [t('ntdProgramme'), t('status'), t('ntdRepConfirmed'), t('ntdRepTreated'), t('ntdDenominator'), t('ntdCoverage'), t('ntdRepUnverified'), t('ntdRepNoDen')], rows: (r.programmes ?? []).map((x) => [`${x.programmeRef} · ${x.packVersion} · ${x.indicatorVersion}`, label(STATE_LABELS, x.status, lang), String(x.confirmedCases), String(x.verifiedTreated),
                                x.approvedDenominator == null ? t('ntdNoDenominator') : String(x.approvedDenominator), x.coveragePercent ?? t('repNoData'), String(x.unverifiedEvents), String(x.cohortsWithoutApprovedDenominator)]) })), _jsx("p", { className: "muted", children: t('ntdWatermark', { n: String(r.sourceWatermark) }) })] })) })] }));
}
