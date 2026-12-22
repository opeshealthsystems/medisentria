import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { FacilityPicker } from '../components/FacilityPicker';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
import { cohortChoice, conditionName } from './ncdConditions';
const N = '/programmes/noncommunicable-diseases';
const NS = 'programmes.noncommunicable-diseases';
const RESULTS = {
    MONITORING_VISIT: ['ATTENDED', 'MISSED'], BLOOD_PRESSURE_CONTROL: ['CONTROLLED', 'NOT_CONTROLLED'], GLYCAEMIC_CONTROL: ['CONTROLLED', 'NOT_CONTROLLED'],
    OUTCOME: ['TRANSFERRED_OUT', 'DIED', 'LOST_TO_FOLLOW_UP', 'DISCHARGED'],
};
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const k = (code) => `ncdk.${code}`;
export function NcdWorkspace() {
    const { t, can, lang } = useSession();
    const nav = useNavigate();
    const enrol = useAction();
    const key = useRequestKey();
    const [pick, setPick] = useState('');
    const [ref, setRef] = useState('');
    const [plan, setPlan] = useState('');
    const [facility, setFacility] = useState('');
    const records = usePagedList(`${N}/records`, undefined, 200);
    const cohort = useLoad(() => api('GET', `${N}/cohort`));
    const submit = async () => {
        const recordId = key.forContent({ pick, ref, plan, facility });
        const v = await enrol.run(() => api('POST', `${N}/records`, { recordId, episodeId: pick, enrolmentRef: ref, carePlanRef: plan, facilityRef: facility || null }));
        if (v) {
            key.done();
            nav(paths.record('programmesNcd', v.recordId));
        }
    };
    return (_jsxs(Page, { areaKey: "programmesNcd", kind: "workspace", title: t('nav.programmesNcd'), description: t('desc.programmesNcd'), children: [_jsxs(Section, { title: t('ncdCohort'), children: [_jsx("p", { className: "muted", children: t('ncdCohortHelp') }), _jsx(Async, { load: cohort, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('ncdNoCohort') }) : (_jsxs(_Fragment, { children: [_jsx(Table, { caption: t('ncdCohort'), head: [t('ncdEpisodeId'), t('ncdRepCondition'), t('ncdStill')], rows: rows.map((e) => [e.patientLink, conditionName(e.conditionCode, lang), t('ncdYes')]) }), can(`${NS}.enrol`) && (_jsxs(Form, { busy: enrol.busy, submitLabel: t('ncdEnrol'), onSubmit: submit, children: [_jsx(Field, { label: t('ncdEpisodeId'), children: (id) => (_jsxs("select", { id: id, value: pick, onChange: (e) => setPick(e.target.value), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((e) => _jsx("option", { value: e.episodeId, children: cohortChoice(e, lang) }, e.episodeId))] })) }), _jsx(Field, { label: t('ncdEnrolRef'), children: (id) => _jsx("input", { id: id, value: ref, onChange: (e) => setRef(e.target.value), required: true, pattern: REF }) }), _jsx(Field, { label: t('ncdCarePlan'), children: (id) => _jsx("input", { id: id, value: plan, onChange: (e) => setPlan(e.target.value), required: true, pattern: REF }) }), _jsx(FacilityPicker, { base: N, value: facility, onChange: setFacility })] }))] })) }), enrol.status] }), _jsxs(Section, { title: t('ncdList'), children: [_jsx(Async, { load: records, children: (rows) => (_jsx(Table, { paged: true, caption: t('ncdList'), head: [t('ncdEnrolRef'), t('ncdActive'), t('ncdOutcome'), t('ncdFollowUp'), t('actions')], rows: rows.map((r) => [r.enrolmentRef, r.active ? t('ncdYes') : t('ncdNo'), r.latestOutcome ? t(k(r.latestOutcome)) : t('ncdNoOutcome'),
                                r.followUp ? t(r.followUp?.done ? 'ncdFollowDone' : r.followUp?.overdue ? 'ncdFollowOverdue' : 'ncdFollowOpen') : '—', _jsx(Link, { className: "btn small", to: paths.record('programmesNcd', r.recordId), children: t('openRecord') }, r.recordId)]) })) }), _jsx(Pager, { list: records, count: records.data?.length ?? 0 })] })] }));
}
export function NcdRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${N}/records/${rid}`), [id]);
    const add = useAction();
    const verify = useAction();
    const assign = useAction();
    const addKey = useRequestKey();
    const assignKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [f, setF] = useState({ kind: 'MONITORING_VISIT', sourceEvidence: '', resultCode: 'ATTENDED', occurredOn: '' });
    const [reason, setReason] = useState('SOURCE_CHECKED');
    const [a, setA] = useState({ assignee: '', dueOn: '', reasonCode: 'ROUTINE_REVIEW' });
    const v = current ?? rec.data;
    const submitEntry = async () => {
        const monitoringId = addKey.forContent(f);
        const x = await add.run(() => api('POST', `${N}/records/${rid}/monitoring`, { ...f, monitoringId, occurredOn: new Date(f.occurredOn).toISOString() }));
        if (x) {
            addKey.done();
            setCurrent(x);
        }
    };
    const decide = async (monitoringId, decision) => {
        const x = await verify.run(() => api('POST', `${N}/records/${rid}/monitoring/${encodeURIComponent(monitoringId)}/verification`, { decision, reasonCode: reason }));
        if (x)
            setCurrent(x);
    };
    const submitAssign = async () => {
        const assignmentId = assignKey.forContent(a);
        const x = await assign.run(() => api('POST', `${N}/records/${rid}/follow-up`, { ...a, assignmentId }));
        if (x) {
            assignKey.done();
            setCurrent(x);
        }
    };
    return (_jsxs(Page, { areaKey: "programmesNcd", kind: "record", title: t('recordTitle', { area: t('nav.programmesNcd') }), recordLabel: v?.enrolmentRef, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsx(Section, { title: v.enrolmentRef, children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('ncdCarePlan') }), _jsx("dd", { children: v.carePlanRef }), _jsx("dt", { children: t('ncdStill') }), _jsx("dd", { children: v.stillConfirmed ? t('ncdYes') : t('ncdNo') }), _jsx("dt", { children: t('ncdActive') }), _jsx("dd", { children: v.active ? t('ncdYes') : t('ncdNo') }), _jsx("dt", { children: t('ncdPack') }), _jsx("dd", { children: v.policyVersion }), _jsx("dt", { children: t('ncdOutcome') }), _jsx("dd", { children: v.latestOutcome ? t(k(v.latestOutcome)) : t('ncdNoOutcome') })] }) }), _jsxs(Section, { title: t('ncdMonitoring'), children: [_jsx("p", { className: "muted", children: t('ncdNoClinical') }), can(`${NS}.verify`) && _jsx(Field, { label: t('ncdVerifyReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), (v.monitoring ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('ncdNoMonitoring') }) : (_jsx(Table, { caption: t('ncdMonitoring'), head: [t('ncdKind'), t('ncdSource'), t('ncdResult'), t('ncdDate'), t('ncdVerification')], rows: (v.monitoring ?? []).map((m) => [t(k(m.kind)), m.sourceEvidence, t(k(m.resultCode)), when(m.occurredOn, lang),
                                    m.verification ? _jsx(StatusBadge, { text: t(k(m.verification)), tone: m.verification === 'VERIFIED' ? 'success' : 'danger' }, "s")
                                        : can(`${NS}.verify`)
                                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(m.monitoringId, 'VERIFIED'), children: t('ncdVerify') }), _jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(m.monitoringId, 'REJECTED'), children: t('ncdReject') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('ncdPending'), tone: toneOf('PENDING') }, "p")]) })), verify.status, can(`${NS}.monitoring`) && v.latestOutcome === null && (_jsxs(Form, { busy: add.busy, submitLabel: t('ncdAdd'), onSubmit: submitEntry, children: [_jsx(Field, { label: t('ncdKind'), children: (fid) => _jsx("select", { id: fid, value: f.kind, onChange: (e) => setF({ ...f, kind: e.target.value, resultCode: RESULTS[e.target.value][0] }), children: Object.keys(RESULTS).map((x) => _jsx("option", { value: x, children: t(k(x)) }, x)) }) }), _jsx(Field, { label: t('ncdSource'), children: (fid) => _jsx("input", { id: fid, value: f.sourceEvidence, onChange: (e) => setF({ ...f, sourceEvidence: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('ncdResult'), children: (fid) => _jsx("select", { id: fid, value: f.resultCode, onChange: (e) => setF({ ...f, resultCode: e.target.value }), children: RESULTS[f.kind].map((x) => _jsx("option", { value: x, children: t(k(x)) }, x)) }) }), _jsx(Field, { label: t('ncdDate'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: f.occurredOn, onChange: (e) => setF({ ...f, occurredOn: e.target.value }), required: true }) })] })), add.status] }), _jsxs(Section, { title: t('ncdFollowUp'), children: [v.followUp ? (_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('ncdAssignee') }), _jsx("dd", { children: v.followUp?.assignee }), _jsx("dt", { children: t('ncdDue') }), _jsx("dd", { children: v.followUp?.dueOn }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: t(v.followUp?.done ? 'ncdFollowDone' : v.followUp?.overdue ? 'ncdFollowOverdue' : 'ncdFollowOpen') })] })) : _jsx("p", { className: "muted", children: t('ncdNoFollowUp') }), can(`${NS}.follow-up.assign`) && v.latestOutcome === null && (_jsxs(Form, { busy: assign.busy, submitLabel: t('ncdAssign'), onSubmit: submitAssign, children: [_jsx(Field, { label: t('ncdAssignee'), children: (fid) => _jsx("input", { id: fid, value: a.assignee, onChange: (e) => setA({ ...a, assignee: e.target.value }), required: true }) }), _jsx(Field, { label: t('ncdDue'), children: (fid) => _jsx("input", { id: fid, type: "date", value: a.dueOn, onChange: (e) => setA({ ...a, dueOn: e.target.value }), required: true }) }), _jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: a.reasonCode, onChange: (e) => setA({ ...a, reasonCode: e.target.value }), required: true, pattern: CODE }) })] })), assign.status] })] }))] }));
}
export function NcdReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `${N}/report`));
    return (_jsxs(Page, { areaKey: "programmesNcd", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesNcd') }), children: [_jsx("p", { className: "muted", children: t('ncdRepHelp') }), _jsx(ReportExport, { path: `${N}/report/export`, filename: "noncommunicable-diseases-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsxs(Section, { title: t('ncdRepTitle'), children: [_jsx(Table, { caption: t('ncdRepTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                                ...(r.cells ?? []).map((c) => [t(`ncdc.${c.indicator}`), c.suppressed ? t('ncdRepWithheld') : String(c.value)]),
                                [t('ncdRepAdherence'), r.followUpAdherencePercent ? `${r.followUpAdherencePercent} %` : t('repNoData')],
                                [t('ncdRepUnverified'), String(r.unverifiedMonitoring)],
                                [t('ncdRepVersion'), r.definitionVersion ?? t('repNoData')], [t('ncdRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]
                            ] }), _jsx(Table, { caption: t('ncdRepByCondition'), head: [t('ncdRepCondition'), t('sumCount')], numeric: [1], rows: (r.activeByCondition ?? []).map((c) => [conditionName(c.indicator, lang), c.suppressed ? t('ncdRepWithheld') : String(c.value)]) })] })) })] }));
}
