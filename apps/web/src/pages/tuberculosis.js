import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from '../components/ui';
import { Page } from '../components/Page';
import { ReportExport } from '../components/ReportExport';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const B = '/programmes/tuberculosis';
const RESULTS = {
    DIAGNOSTIC_TEST: ['POSITIVE', 'NEGATIVE', 'INVALID_SAMPLE'], TREATMENT_START: ['STARTED'], FOLLOW_UP_VISIT: ['ATTENDED', 'MISSED'],
    OUTCOME: ['CURED', 'TREATMENT_COMPLETED', 'TREATMENT_FAILED', 'DIED', 'LOST_TO_FOLLOW_UP', 'NOT_EVALUATED'],
};
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const k = (code) => `tbk.${code}`;
export function TbWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const enrol = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ pick: '', ref: '', facility: '' });
    const records = usePagedList(`${B}/records`, undefined, 200);
    const eligible = useLoad(() => (can('programmes.tuberculosis.enrol') ? api('GET', `${B}/eligible-episodes`) : Promise.resolve([])));
    const submit = async () => {
        const recordId = key.forContent(f);
        const v = await enrol.run(() => api('POST', `${B}/records`, { recordId, episodeId: f.pick, enrolmentRef: f.ref, facilityRef: f.facility }));
        if (v) {
            key.done();
            nav(paths.record('programmesTuberculosis', v.recordId));
        }
    };
    return (_jsxs(Page, { areaKey: "programmesTuberculosis", kind: "workspace", title: t('nav.programmesTuberculosis'), description: t('desc.programmesTuberculosis'), children: [can('programmes.tuberculosis.enrol') && (_jsxs(Section, { title: t('tbEnrol'), children: [_jsx(Async, { load: eligible, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('tbNoneEligible') }) : (_jsxs(Form, { busy: enrol.busy, submitLabel: t('tbEnrol'), onSubmit: submit, children: [_jsx(Field, { label: t('tbEpisode'), children: (id) => (_jsxs("select", { id: id, value: f.pick, onChange: (e) => setF({ ...f, pick: e.target.value }), required: true, children: [_jsx("option", { value: "", children: "\u2014" }), rows.map((e) => _jsx("option", { value: e.episodeId, children: e.patientLink }, e.episodeId))] })) }), _jsx(Field, { label: t('tbEnrolRef'), children: (id) => _jsx("input", { id: id, value: f.ref, onChange: (e) => setF({ ...f, ref: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tbFacility'), children: (id) => _jsx("input", { id: id, value: f.facility, onChange: (e) => setF({ ...f, facility: e.target.value }), required: true, pattern: REF }) })] })) }), enrol.status] })), _jsxs(Section, { title: t('tbList'), children: [_jsx(Async, { load: records, children: (rows) => (_jsx(Table, { paged: true, caption: t('tbList'), head: [t('tbEnrolRef'), t('tbFacility'), t('tbStill'), t('tbOutcome'), t('tbFollowUp'), t('actions')], rows: rows.map((r) => [r.enrolmentRef, r.pendingTransfer ? `${r.holdingFacility} (${t('tbTransferWaiting')})` : r.holdingFacility,
                                r.stillConfirmed ? t('tbYes') : t('tbNo'), r.outcome ? t(k(r.outcome)) : t('tbNoOutcome'),
                                r.followUp ? t(r.followUp?.done ? 'tbFollowDone' : r.followUp?.overdue ? 'tbFollowOverdue' : 'tbFollowOpen') : '—', _jsx(Link, { className: "btn small", to: paths.record('programmesTuberculosis', r.recordId), children: t('openRecord') }, r.recordId)]) })) }), _jsx(Pager, { list: records, count: records.data?.length ?? 0 })] })] }));
}
export function TbRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${B}/records/${rid}`), [id]);
    const add = useAction();
    const verify = useAction();
    const transfer = useAction();
    const ack = useAction();
    const assign = useAction();
    const addKey = useRequestKey();
    const transferKey = useRequestKey();
    const assignKey = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [f, setF] = useState({ kind: 'DIAGNOSTIC_TEST', sourceEvidence: '', resultCode: 'POSITIVE', occurredOn: '' });
    const [reason, setReason] = useState('SOURCE_CHECKED');
    const [tr, setTr] = useState({ transferRef: '', toFacility: '' });
    const [a, setA] = useState({ assignee: '', dueOn: '', reasonCode: 'OVERDUE' });
    const v = current ?? rec.data;
    const submitMilestone = async () => {
        const milestoneId = addKey.forContent(f);
        const x = await add.run(() => api('POST', `${B}/records/${rid}/milestones`, { ...f, milestoneId, occurredOn: new Date(f.occurredOn).toISOString() }));
        if (x) {
            addKey.done();
            setCurrent(x);
        }
    };
    const decide = async (milestoneId, decision) => {
        const x = await verify.run(() => api('POST', `${B}/records/${rid}/milestones/${encodeURIComponent(milestoneId)}/verification`, { decision, reasonCode: reason }));
        if (x)
            setCurrent(x);
    };
    const submitTransfer = async () => {
        const transferId = transferKey.forContent(tr);
        const x = await transfer.run(() => api('POST', `${B}/records/${rid}/transfers`, { ...tr, transferId }));
        if (x) {
            transferKey.done();
            setCurrent(x);
        }
    };
    const acknowledge = async (transferId, decision) => {
        const x = await ack.run(() => api('POST', `${B}/records/${rid}/transfers/${encodeURIComponent(transferId)}/acknowledgement`, { decision, reasonCode: reason }));
        if (x)
            setCurrent(x);
    };
    const submitAssign = async () => {
        const assignmentId = assignKey.forContent(a);
        const x = await assign.run(() => api('POST', `${B}/records/${rid}/follow-up`, { ...a, assignmentId }));
        if (x) {
            assignKey.done();
            setCurrent(x);
        }
    };
    const canDecide = can('programmes.tuberculosis.verify') || can('programmes.tuberculosis.transfer');
    return (_jsxs(Page, { areaKey: "programmesTuberculosis", kind: "record", title: t('recordTitle', { area: t('nav.programmesTuberculosis') }), recordLabel: v?.enrolmentRef, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: v.enrolmentRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('tbStill') }), _jsx("dd", { children: v.stillConfirmed ? t('tbYes') : t('tbNo') }), _jsx("dt", { children: t('tbPack') }), _jsx("dd", { children: v.policyVersion }), _jsx("dt", { children: t('tbFacility') }), _jsx("dd", { children: v.holdingFacility }), _jsx("dt", { children: t('tbOutcome') }), _jsx("dd", { children: v.outcome ? t(k(v.outcome)) : t('tbNoOutcome') })] }), canDecide && _jsx(Field, { label: t('tbDecisionReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) })] }), _jsxs(Section, { title: t('tbMilestones'), children: [_jsx("p", { className: "muted", children: t('tbNoClinical') }), (v.milestones ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('tbNoMilestones') }) : (_jsx(Table, { caption: t('tbMilestones'), head: [t('tbKind'), t('tbSource'), t('tbResult'), t('tbDate'), t('tbVerification')], rows: (v.milestones ?? []).map((m) => [t(k(m.kind)), m.sourceEvidence, t(k(m.resultCode)), when(m.occurredOn, lang),
                                    m.verification ? _jsx(StatusBadge, { text: t(k(m.verification)), tone: m.verification === 'VERIFIED' ? 'success' : 'danger' }, "s")
                                        : can('programmes.tuberculosis.verify')
                                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(m.milestoneId, 'VERIFIED'), children: t('tbVerify') }), _jsx("button", { className: "btn small", disabled: verify.busy, onClick: () => decide(m.milestoneId, 'REJECTED'), children: t('tbRejectMilestone') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('tbPending'), tone: toneOf('PENDING') }, "p")]) })), verify.status, can('programmes.tuberculosis.milestone') && !v.outcome && (_jsxs(Form, { busy: add.busy, submitLabel: t('tbAdd'), onSubmit: submitMilestone, children: [_jsx(Field, { label: t('tbKind'), children: (fid) => _jsx("select", { id: fid, value: f.kind, onChange: (e) => setF({ ...f, kind: e.target.value, resultCode: RESULTS[e.target.value][0] }), children: Object.keys(RESULTS).map((x) => _jsx("option", { value: x, children: t(k(x)) }, x)) }) }), _jsx(Field, { label: t('tbSource'), children: (fid) => _jsx("input", { id: fid, value: f.sourceEvidence, onChange: (e) => setF({ ...f, sourceEvidence: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tbResult'), children: (fid) => _jsx("select", { id: fid, value: f.resultCode, onChange: (e) => setF({ ...f, resultCode: e.target.value }), children: RESULTS[f.kind].map((x) => _jsx("option", { value: x, children: t(k(x)) }, x)) }) }), _jsx(Field, { label: t('tbDate'), children: (fid) => _jsx("input", { id: fid, type: "datetime-local", value: f.occurredOn, onChange: (e) => setF({ ...f, occurredOn: e.target.value }), required: true }) })] })), add.status] }), _jsxs(Section, { title: t('tbTransfers'), children: [_jsx("p", { className: "muted", children: t('tbTransferHelp') }), (v.transfers ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('tbNoTransfers') }) : (_jsx(Table, { caption: t('tbTransfers'), head: [t('tbTransferRef'), t('tbFrom'), t('tbTo'), t('tbDate'), t('status')], rows: (v.transfers ?? []).map((x) => [x.transferRef, x.fromFacility, x.toFacility, when(x.occurredAt, lang),
                                    x.decision ? _jsx(StatusBadge, { text: t(k(x.decision)), tone: x.decision === 'ACCEPTED' ? 'success' : 'danger' }, "d")
                                        : can('programmes.tuberculosis.transfer')
                                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: ack.busy, onClick: () => acknowledge(x.transferId, 'ACCEPTED'), children: t('tbAccept') }), _jsx("button", { className: "btn small", disabled: ack.busy, onClick: () => acknowledge(x.transferId, 'DECLINED'), children: t('tbDecline') })] }, "a")
                                            : _jsx(StatusBadge, { text: t('tbTransferWaiting'), tone: toneOf('PENDING') }, "p")]) })), ack.status, can('programmes.tuberculosis.transfer') && !v.outcome && !v.pendingTransfer && (_jsxs(Form, { busy: transfer.busy, submitLabel: t('tbRequestTransfer'), onSubmit: submitTransfer, children: [_jsx(Field, { label: t('tbTransferRef'), children: (fid) => _jsx("input", { id: fid, value: tr.transferRef, onChange: (e) => setTr({ ...tr, transferRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('tbTo'), children: (fid) => _jsx("input", { id: fid, value: tr.toFacility, onChange: (e) => setTr({ ...tr, toFacility: e.target.value }), required: true, pattern: REF }) })] })), transfer.status] }), _jsxs(Section, { title: t('tbFollowUp'), children: [v.followUp ? (_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('tbAssignee') }), _jsx("dd", { children: v.followUp?.assignee }), _jsx("dt", { children: t('tbDue') }), _jsx("dd", { children: v.followUp?.dueOn }), _jsx("dt", { children: t('status') }), _jsx("dd", { children: t(v.followUp?.done ? 'tbFollowDone' : v.followUp?.overdue ? 'tbFollowOverdue' : 'tbFollowOpen') })] })) : _jsx("p", { className: "muted", children: t('tbNoFollowUp') }), can('programmes.tuberculosis.follow-up.assign') && !v.outcome && (_jsxs(Form, { busy: assign.busy, submitLabel: t('tbAssign'), onSubmit: submitAssign, children: [_jsx(Field, { label: t('tbAssignee'), children: (fid) => _jsx("input", { id: fid, value: a.assignee, onChange: (e) => setA({ ...a, assignee: e.target.value }), required: true }) }), _jsx(Field, { label: t('tbDue'), children: (fid) => _jsx("input", { id: fid, type: "date", value: a.dueOn, onChange: (e) => setA({ ...a, dueOn: e.target.value }), required: true }) }), _jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: a.reasonCode, onChange: (e) => setA({ ...a, reasonCode: e.target.value }), required: true, pattern: CODE }) })] })), assign.status] })] }))] }));
}
export function TbReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `${B}/report`));
    const num = (value, suppressed) => (suppressed ? t('tbRepWithheld') : String(value));
    return (_jsxs(Page, { areaKey: "programmesTuberculosis", kind: "reports", title: t('reportsTitle', { area: t('nav.programmesTuberculosis') }), children: [_jsx("p", { className: "muted", children: t('tbRepHelp') }), _jsx(ReportExport, { path: `${B}/report/export`, filename: "tuberculosis-report.csv" }), _jsx(Async, { load: report, children: (r) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('tbRepTitle'), children: _jsx(Table, { caption: t('tbRepTitle'), head: [t('tbRepIndicator'), t('sumCount')], numeric: [1], rows: [
                                    ...(r.indicators ?? []).map((c) => [t(`tbc.${c.indicator}`), num(c.value, c.suppressed)]),
                                    [t('tbRepSuccess'), r.treatmentSuccessPercent ?? t('repNoData')],
                                    [t('tbRepPendingTransfers'), String(r.pendingTransfers)], [t('tbRepUnverified'), String(r.unverifiedMilestones)], [t('tbRepOverdue'), String(r.followUpOverdue)],
                                    [t('tbRepVersion'), r.definitionVersion ?? t('repNoData')], [t('tbRepWatermark'), r.sourceWatermark ? when(r.sourceWatermark, lang) : t('repNoData')]
                                ] }) }), _jsx(Section, { title: t('tbRepByFacility'), children: (r.byFacility ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('repNoData') }) : (_jsx(Table, { caption: t('tbRepByFacility'), head: [t('tbFacility'), t('sumCount')], numeric: [1], rows: (r.byFacility ?? []).map((x) => [x.facilityRef, num(x.enrolled, x.suppressed)]) })) })] })) })] }));
}
