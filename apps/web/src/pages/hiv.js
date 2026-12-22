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
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const H = '/programmes/hiv';
const RESULTS = {
    TREATMENT_START: ['STARTED'], VIRAL_LOAD: ['SUPPRESSED', 'NOT_SUPPRESSED', 'INVALID_SAMPLE'], FOLLOW_UP_VISIT: ['ATTENDED', 'MISSED'],
    OUTCOME: ['TRANSFERRED_OUT', 'DIED', 'LOST_TO_FOLLOW_UP', 'STOPPED_TREATMENT'],
};
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
export function HivWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const enrol = useAction();
    const key = useRequestKey();
    const [pick, setPick] = useState('');
    const [ref, setRef] = useState('');
    const [facility, setFacility] = useState('');
    const records = usePagedList(`${H}/records`, undefined, 200);
    const eligible = useLoad(() => (can('programmes.hiv.enrol') ? api('GET', `${H}/eligible-episodes`) : Promise.resolve([])));
    const submit = async () => {
        const recordId = key.forContent({ pick, ref, facility });
        const v = await enrol.run(() => api('POST', `${H}/records`, { recordId, episodeId: pick, enrolmentRef: ref, facilityRef: facility || null }));
        if (v) {
            key.done();
            nav(paths.record('programmesHiv', v.recordId));
        }
    };
    return (_jsxs(Page, { areaKey: "programmesHiv", kind: "workspace", title: t('nav.programmesHiv'), description: t('desc.programmesHiv'), children: [can('programmes.hiv.enrol') && (_jsxs(Section, { title: t('hivEnrol'), children: [_jsx(Async, { load: eligible, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('hivNoneEligible') }) : (_jsxs(Form, { busy: enrol.busy, submitLabel: t('hivEnrol'), onSubmit: submit, children: [_jsx(Field, { label: t('hivEpisode'), children: (id) => (_jsxs("select", { id: id, value: pick, onChange: (e) => setPick(e.target.value), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((e) => _jsx("option", { value: e.episodeId, children: e.patientLink }, e.episodeId))] })) }), _jsx(Field, { label: t('hivEnrolRef'), children: (id) => _jsx("input", { id: id, value: ref, onChange: (e) => setRef(e.target.value), required: true, pattern: REF }) }), _jsx(FacilityPicker, { base: H, value: facility, onChange: setFacility })] })) }), enrol.status] })), _jsxs(Section, { title: t('hivList'), children: [_jsx(Async, { load: records, children: (rows) => (_jsx(Table, { paged: true, caption: t('hivList'), head: [t('hivEnrolRef'), t('hivStill'), t('hivOutcome'), t('hivFollowUp'), t('actions')], rows: rows.map((r) => [r.enrolmentRef, r.stillConfirmed ? t('hivYes') : t('hivNo'), r.latestOutcome ? label(STATE_LABELS, r.latestOutcome, lang) : t('hivNoOutcome'),
                                r.followUp ? t(r.followUp?.done ? 'hivFollowDone' : r.followUp?.overdue ? 'hivFollowOverdue' : 'hivFollowOpen') : '—', _jsx(Link, { className: "btn small", to: paths.record('programmesHiv', r.recordId), children: t('openRecord') }, r.recordId)]) })) }), _jsx(Pager, { list: records, count: records.data?.length ?? 0 })] })] }));
}
export function HivRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${H}/records/${rid}`), [id]);
    const add = useAction();
    const verify = useAction();
    const assign = useAction();
    const addKey = useRequestKey();
    const assignKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [f, setF] = useState({ kind: 'TREATMENT_START', sourceEvidence: '', resultCode: 'STARTED', occurredOn: '' });
    const [reason, setReason] = useState('SOURCE_CHECKED');
    const [a, setA] = useState({ assignee: '', dueOn: '', reasonCode: 'OVERDUE' });
    const v = current ?? rec.data;
    const submitMilestone = async () => {
        const milestoneId = addKey.forContent(f);
        const x = await add.run(() => api('POST', `${H}/records/${rid}/milestones`, { ...f, milestoneId, occurredOn: new Date(f.occurredOn).toISOString() }));
        if (x) {
            addKey.done();
            setCurrent(x);
        }
    };
    const decide = async (milestoneId, decision) => {
        const x = await verify.run(() => api('POST', `${H}/records/${rid}/milestones/${encodeURIComponent(milestoneId)}/verification`, { decision, reasonCode: reason }));
        if (x)
            setCurrent(x);
    };
    const submitAssign = async () => {
        const assignmentId = assignKey.forContent(a);
        const x = await assign.run(() => api('POST', `${H}/records/${rid}/follow-up`, { ...a, assignmentId }));
        if (x) {
            assignKey.done();
            setCurrent(x);
        }
    };
    return (_jsxs(Page, { areaKey: "programmesHiv", kind: "record", title: t('recordTitle', { area: t('nav.programmesHiv') }), recordLabel: v?.enrolmentRef, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsx(Section, { title: v.enrolmentRef, children: _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('hivStill') }), _jsx("dd", { children: v.stillConfirmed ? t('hivYes') : t('hivNo') }), _jsx("dt", { children: t('hivPack') }), _jsx("dd", { children: v.policyVersion }), _jsx("dt", { children: t('hivOutcome') }), _jsx("dd", { children: v.latestOutcome ? label(STATE_LABELS, v.latestOutcome, lang) : t('hivNoOutcome') })] }) }), _jsxs(Section, { title: t('hivMilestones'), children: [_jsx("p", { className: "muted", children: t('hivNoClinical') }), can('programmes.hiv.verify') && _jsx(Field, { label: t('hivVerifyReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), (v.milestones ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('hivNoMilestones') }) : (_jsx(Table, { caption: t('hivMilestones'), head: [t('hivKind'), t('hivSource'), t('hivResult'), t('hivDate'), t('hivVerification')], rows: (v.milestones ?? []).map((m) => [label(STATE_LABELS, m.kind, lang), m.sourceEvidence, label(STATE_LABELS, m.resultCode, lang), when(m.occurredOn, lang),
                                    m.verification ? _jsx(StatusBadge, { text: label(STATE_LABELS, m.verification, lang), tone: m.verification === 'VERIFIED' ? 'success' : 'danger' }, "s")
                                        : can('programmes.hiv.verify')
                                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(m.milestoneId, 'VERIFIED'), children: t('hivVerify') }), _jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(m.milestoneId, 'REJECTED'), children: t('hivRejectMilestone') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('hivPending'), tone: toneOf('PENDING') }, "p")]) })), verify.status, can('programmes.hiv.milestone') && (_jsxs(Form, { busy: add.busy, submitLabel: t('hivAdd'), onSubmit: submitMilestone, children: [_jsx(Field, { label: t('hivKind'), children: (fid) => _jsx("select", { id: fid, value: f.kind, onChange: (e) => setF({ ...f, kind: e.target.value, resultCode: RESULTS[e.target.value][0] }), children: Object.keys(RESULTS).map((k) => _jsx("option", { value: k, children: label(STATE_LABELS, k, lang) }, k)) }) }), _jsx(Field, { label: t('hivSource'), children: (fid) => _jsx("input", { id: fid, value: f.sourceEvidence, onChange: (e) => setF({ ...f, sourceEvidence: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('hivResult'), children: (fid) => _jsx("select", { id: fid, value: f.resultCode, onChange: (e) => setF({ ...f, resultCode: e.target.value }), children: RESULTS[f.kind].map((x) => _jsx("option", { value: x, children: label(STATE_LABELS, x, lang) }, x)) }) }), _jsx(Field, { label: t('hivDate'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: f.occurredOn, onChange: (e) => setF({ ...f, occurredOn: e.target.value }), required: true }) })] })), add.status] }), _jsxs(Section, { title: t('hivFollowUp'), children: [v.followUp ? (_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('hivAssignee') }), _jsx("dd", { children: v.followUp?.assignee }), _jsx("dt", { children: t('hivDue') }), _jsx("dd", { children: v.followUp?.dueOn }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: t(v.followUp?.done ? 'hivFollowDone' : v.followUp?.overdue ? 'hivFollowOverdue' : 'hivFollowOpen') })] })) : _jsx("p", { className: "muted", children: t('hivNoFollowUp') }), can('programmes.hiv.follow-up.assign') && (_jsxs(Form, { busy: assign.busy, submitLabel: t('hivAssign'), onSubmit: submitAssign, children: [_jsx(Field, { label: t('hivAssignee'), children: (fid) => _jsx("input", { id: fid, value: a.assignee, onChange: (e) => setA({ ...a, assignee: e.target.value }), required: true }) }), _jsx(Field, { label: t('hivDue'), children: (fid) => _jsx("input", { id: fid, type: "date", value: a.dueOn, onChange: (e) => setA({ ...a, dueOn: e.target.value }), required: true }) }), _jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: a.reasonCode, onChange: (e) => setA({ ...a, reasonCode: e.target.value }), required: true, pattern: CODE }) })] })), assign.status] })] }))] }));
}
export function HivReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `${H}/report`));
    return (_jsxs(Page, { areaKey: "programmesHiv", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesHiv') }), children: [_jsx("p", { className: "muted", children: t('hivRepHelp') }), _jsx(ReportExport, { path: `${H}/report/export`, filename: "hiv-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsx(Section, { title: t('hivRepTitle'), children: _jsx(Table, { caption: t('hivRepTitle'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [
                            ...(r.cascade ?? []).map((c) => [t(`hivc.${c.indicator}`), c.suppressed ? t('hivRepWithheld') : String(c.value)]),
                            [t('hivRepPercent'), r.suppressedPercentOfTested ?? t('repNoData')],
                            [t('hivRepUnverified'), String(r.unverifiedMilestones)], [t('hivRepOverdue'), String(r.followUpOverdue)],
                            [t('hivRepVersion'), r.definitionVersion ?? t('repNoData')], [t('hivRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]
                        ] }) })) })] }));
}
