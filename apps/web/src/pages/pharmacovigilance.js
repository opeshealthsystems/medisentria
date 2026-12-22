import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, apiAll } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const V = '/surveillance/pharmacovigilance';
const A = 'surveillancePharmacovigilance';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const sTone = (s) => (s === 'OUTCOME_RECORDED' || s === 'ASSESSED' ? 'success' : s === 'SUBMITTED' ? 'warning' : 'info');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`pvs.${s}`), tone: sTone(s) }); }
function Seriousness({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`pvr.${s}`), tone: s === 'SERIOUS' ? 'danger' : 'info' }); }
function Verdict({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`pve.${s}`), tone: s === 'SIGNAL_FOR_REVIEW' ? 'warning' : 'neutral' }); }
function ProductForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ productRef: '', medicineCode: '', batchRef: '' });
    const go = async () => {
        const v = await act.run(() => api('POST', `${V}/products`, { productId: key.forContent(f), ...f }));
        if (v) {
            key.done();
            setF({ productRef: '', medicineCode: '', batchRef: '' });
            onDone();
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('pvProductDo'), onSubmit: go, children: [_jsx(Field, { label: t('pvProductRef'), children: (id) => _jsx("input", { id: id, value: f.productRef, onChange: (e) => setF({ ...f, productRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('pvMedicine'), children: (id) => _jsx("input", { id: id, value: f.medicineCode, onChange: (e) => setF({ ...f, medicineCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('pvBatch'), children: (id) => _jsx("input", { id: id, value: f.batchRef, onChange: (e) => setF({ ...f, batchRef: e.target.value }), required: true, pattern: REF }) }), act.status] }));
}
function SubmitForm({ products, onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const submit = useAction();
    const [f, setF] = useState({ reportType: 'ADR', reportRef: '', patientLink: '', productRef: '', medicineCode: '', reactionCode: '', defectCode: '', exposureStart: '', onsetTime: '', seriousness: 'NON_SERIOUS' });
    const adr = f.reportType === 'ADR';
    const go = async () => {
        const reportId = key.forContent(f);
        const body = {
            reportId, reportRef: f.reportRef, reportType: f.reportType, patientLink: adr ? f.patientLink : null, productRef: f.productRef || null, medicineCode: f.productRef ? null : f.medicineCode,
            reactionCode: adr ? f.reactionCode : null, defectCode: adr ? null : f.defectCode, exposureStart: f.exposureStart ? new Date(f.exposureStart).toISOString() : null, onsetTime: new Date(f.onsetTime).toISOString(), seriousness: f.seriousness,
        };
        const v = await submit.run(() => api('POST', `${V}/reports`, body));
        if (v) {
            key.done();
            onDone(v.reportId);
        }
    };
    return (_jsxs(Form, { busy: submit.busy, submitLabel: t('pvSubmitDo'), onSubmit: go, children: [_jsx(Field, { label: t('pvType'), children: (id) => (_jsxs("select", { id: id, value: f.reportType, onChange: (e) => setF({ ...f, reportType: e.target.value }), children: [_jsx("option", { value: "ADR", children: t('pvt.ADR') }), _jsx("option", { value: "QUALITY", children: t('pvt.QUALITY') })] })) }), _jsx(Field, { label: t('pvRef'), children: (id) => _jsx("input", { id: id, value: f.reportRef, onChange: (e) => setF({ ...f, reportRef: e.target.value }), required: true, pattern: CODE }) }), adr && _jsx(Field, { label: t('pvPatient'), children: (id) => _jsx("input", { id: id, value: f.patientLink, onChange: (e) => setF({ ...f, patientLink: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }), _jsx(Field, { label: t('pvProduct'), children: (id) => (_jsxs("select", { id: id, value: f.productRef, onChange: (e) => setF({ ...f, productRef: e.target.value }), children: [_jsx("option", { value: "", children: t('pvProductNone') }), products.map((p) => _jsx("option", { value: p.productRef, children: `${p.productRef} · ${p.medicineCode} · ${p.batchRef}` }, p.productId))] })) }), !f.productRef && _jsx(Field, { label: t('pvMedicine'), children: (id) => _jsx("input", { id: id, value: f.medicineCode, onChange: (e) => setF({ ...f, medicineCode: e.target.value }), required: true, pattern: CODE }) }), adr
                ? _jsx(Field, { label: t('pvReaction'), children: (id) => _jsx("input", { id: id, value: f.reactionCode, onChange: (e) => setF({ ...f, reactionCode: e.target.value }), required: true, pattern: CODE }) })
                : _jsx(Field, { label: t('pvDefect'), children: (id) => _jsx("input", { id: id, value: f.defectCode, onChange: (e) => setF({ ...f, defectCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('pvExposureStart'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.exposureStart, onChange: (e) => setF({ ...f, exposureStart: e.target.value }) }) }), _jsx(Field, { label: t('pvOnset'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.onsetTime, onChange: (e) => setF({ ...f, onsetTime: e.target.value }), required: true }) }), _jsx(Field, { label: t('pvSeriousness'), children: (id) => (_jsxs("select", { id: id, value: f.seriousness, onChange: (e) => setF({ ...f, seriousness: e.target.value }), children: [_jsx("option", { value: "NON_SERIOUS", children: t('pvr.NON_SERIOUS') }), _jsx("option", { value: "SERIOUS", children: t('pvr.SERIOUS') })] })) })] }));
}
function ThresholdForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ medicineCode: '', reactionCode: '', windowDays: '30', minPatients: '3', versionLabel: '' });
    const go = async () => {
        const v = await act.run(() => api('POST', `${V}/thresholds`, { thresholdId: key.forContent(f), ...f, windowDays: Number(f.windowDays), minPatients: Number(f.minPatients) }));
        if (v) {
            key.done();
            onDone();
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('pvThresholdDo'), onSubmit: go, children: [_jsx(Field, { label: t('pvMedicine'), children: (id) => _jsx("input", { id: id, value: f.medicineCode, onChange: (e) => setF({ ...f, medicineCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('pvReaction'), children: (id) => _jsx("input", { id: id, value: f.reactionCode, onChange: (e) => setF({ ...f, reactionCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('pvWindow'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 730, value: f.windowDays, onChange: (e) => setF({ ...f, windowDays: e.target.value }), required: true }) }), _jsx(Field, { label: t('pvMinPatients'), children: (id) => _jsx("input", { id: id, type: "number", min: 2, max: 100000, value: f.minPatients, onChange: (e) => setF({ ...f, minPatients: e.target.value }), required: true }) }), _jsx(Field, { label: t('pvVersion'), children: (id) => _jsx("input", { id: id, value: f.versionLabel, onChange: (e) => setF({ ...f, versionLabel: e.target.value }), required: true, pattern: CODE }) }), act.status] }));
}
function DecideForm({ id, onDone }) {
    const { t } = useSession();
    const act = useAction();
    const [f, setF] = useState({ decision: 'APPROVE', approvalRef: '' });
    const go = async () => { const v = await act.run(() => api('POST', `${V}/thresholds/${encodeURIComponent(id)}/decision`, f)); if (v)
        onDone(); };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('pvDecideDo'), onSubmit: go, children: [_jsx(Field, { label: t('pvDecision'), children: (fid) => (_jsxs("select", { id: fid, value: f.decision, onChange: (e) => setF({ ...f, decision: e.target.value }), children: [_jsx("option", { value: "APPROVE", children: t('pvApprove') }), _jsx("option", { value: "REJECT", children: t('pvReject') })] })) }), _jsx(Field, { label: t('pvApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: f.approvalRef, onChange: (e) => setF({ ...f, approvalRef: e.target.value }), required: true, pattern: REF }) }), act.status] }));
}
function EvaluateForm({ thresholds, onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const approved = thresholds.filter((x) => x.state === 'APPROVED');
    const [f, setF] = useState({ thresholdId: '', asOf: new Date().toISOString().slice(0, 10) });
    const go = async () => {
        const body = { evaluationId: key.forContent(f), thresholdId: f.thresholdId || approved[0]?.thresholdId, asOf: f.asOf };
        const v = await act.run(() => api('POST', `${V}/evaluations`, body));
        if (v) {
            key.done();
            onDone();
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('pvEvaluateDo'), onSubmit: go, children: [_jsx(Field, { label: t('pvThresholdPick'), children: (id) => (_jsx("select", { id: id, value: f.thresholdId, onChange: (e) => setF({ ...f, thresholdId: e.target.value }), required: true, children: approved.map((x) => _jsx("option", { value: x.thresholdId, children: `${x.medicineCode} · ${x.reactionCode} · ${x.versionLabel}` }, x.thresholdId)) })) }), _jsx(Field, { label: t('pvAsOf'), children: (id) => _jsx("input", { id: id, type: "date", value: f.asOf, onChange: (e) => setF({ ...f, asOf: e.target.value }), required: true }) }), act.status] }));
}
function SignalActions({ e, onDone }) {
    const { t, can } = useSession();
    const rev = useAction();
    const sub = useAction();
    const [r, setR] = useState({ decision: 'INVESTIGATE', reasonCode: '' });
    const [s, setS] = useState({ authorityRef: '', approvalRef: '' });
    const subKey = useRequestKey();
    const id = encodeURIComponent(e.evaluationId);
    return (_jsxs(_Fragment, { children: [can('surveillance.pharmacovigilance.signal.review') && e.outcome === 'SIGNAL_FOR_REVIEW' && !e.review && (_jsxs(Form, { busy: rev.busy, submitLabel: t('pvReviewDo'), onSubmit: async () => { const v = await rev.run(() => api('POST', `${V}/evaluations/${id}/review`, { decision: r.decision, reasonCode: r.decision === 'DISMISS' ? r.reasonCode : null })); if (v)
                    onDone(); }, children: [_jsx(Field, { label: t('pvDecision'), children: (fid) => (_jsxs("select", { id: fid, value: r.decision, onChange: (x) => setR({ ...r, decision: x.target?.value }), children: [_jsx("option", { value: "INVESTIGATE", children: t('pvrv.INVESTIGATE') }), _jsx("option", { value: "DISMISS", children: t('pvrv.DISMISS') })] })) }), r.decision === 'DISMISS' && _jsx(Field, { label: t('pvReason'), children: (fid) => _jsx("input", { id: fid, value: r.reasonCode, onChange: (x) => setR({ ...r, reasonCode: x.target?.value }), required: true, pattern: CODE }) }), rev.status] })), can('surveillance.pharmacovigilance.submission') && e.review === 'INVESTIGATE' && !e.submission && (_jsxs(Form, { busy: sub.busy, submitLabel: t('pvSubmissionDo'), onSubmit: async () => { const v = await sub.run(() => api('POST', `${V}/evaluations/${id}/submission`, { submissionId: subKey.forContent(s), contractVersion: 'v1', ...s })); if (v) {
                    subKey.done();
                    onDone();
                } }, children: [_jsx("p", { className: "muted", children: t('pvSubmissionNote') }), _jsx(Field, { label: t('pvAuthority'), children: (fid) => _jsx("input", { id: fid, value: s.authorityRef, onChange: (x) => setS({ ...s, authorityRef: x.target?.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('pvApprovalRef'), children: (fid) => _jsx("input", { id: fid, value: s.approvalRef, onChange: (x) => setS({ ...s, approvalRef: x.target?.value }), required: true, pattern: REF }) }), sub.status] }))] }));
}
export function PharmacovigilanceWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const list = usePagedList(`${V}/reports`);
    const products = usePagedList(`${V}/products`);
    const thresholds = usePagedList(`${V}/thresholds`);
    const evals = usePagedList(`${V}/evaluations`);
    // The chooser offers every registered product, not only the first page of the list shown below.
    const productChoices = useLoad(() => (can('surveillance.pharmacovigilance.submit') ? apiAll(`${V}/products`) : Promise.resolve([])));
    const reloadSignals = () => { thresholds.reload(); evals.reload(); };
    return (_jsxs(Page, { areaKey: A, kind: "workspace", title: t('nav.surveillancePharmacovigilance'), description: t('desc.surveillancePharmacovigilance'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('pvNote') }), can('surveillance.pharmacovigilance.submit') && _jsx(Section, { title: t('pvSubmitTitle'), children: _jsx(SubmitForm, { products: productChoices.data ?? [], onDone: (id) => nav(paths.record(A, id)) }) }), _jsx(Async, { load: list, children: (rows) => (_jsx(Section, { title: t('pvReports'), children: rows.length === 0 ? _jsx("p", { className: "muted", children: t('pvNone') }) : (_jsx(Table, { paged: true, caption: t('pvReports'), head: [t('pvRef'), t('pvType'), t('pvMedicine'), t('pvSeriousness'), t('pvStatus'), t('pvFinding'), t('actions')], rows: rows.map((x) => [x.reportRef, t(`pvt.${x.reportType}`), x.medicineCode, _jsx(Seriousness, { s: x.seriousness }, "r"), _jsx(Stage, { s: x.status }, "s"), t(`pvf.${x.finding}`), _jsx(Link, { className: "btn small", to: paths.record(A, x.reportId), children: t('openRecord') }, x.reportId)]) })) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 }), can('surveillance.pharmacovigilance.product') && _jsx(Section, { title: t('pvProductTitle'), children: _jsx(ProductForm, { onDone: () => { products.reload(); productChoices.reload(); } }) }), _jsx(Async, { load: products, children: (rows) => (_jsx(Section, { title: t('pvProducts'), children: rows.length === 0 ? _jsx("p", { className: "muted", children: t('pvNoProducts') }) : (_jsx(Table, { paged: true, caption: t('pvProducts'), head: [t('pvProductRef'), t('pvMedicine'), t('pvBatch')], rows: rows.map((p) => [p.productRef, p.medicineCode, p.batchRef]) })) })) }), _jsx(Pager, { list: products, count: products.data?.length ?? 0 }), _jsx(Notice, { kind: "info", role: "note", children: t('pvSignalNote') }), can('surveillance.pharmacovigilance.threshold.propose') && _jsx(Section, { title: t('pvThresholdTitle'), children: _jsx(ThresholdForm, { onDone: reloadSignals }) }), _jsx(Async, { load: thresholds, children: (rows) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('pvThresholds'), children: rows.length === 0 ? _jsx("p", { className: "muted", children: t('pvNoThresholds') }) : (_jsx(Table, { paged: true, caption: t('pvThresholds'), head: [t('pvMedicine'), t('pvReaction'), t('pvWindow'), t('pvMinPatients'), t('pvVersion'), t('pvStatus')], rows: rows.map((x) => [x.medicineCode, x.reactionCode, String(x.windowDays), String(x.minPatients), x.versionLabel, t(`pvth.${x.state}`)]) })) }), can('surveillance.pharmacovigilance.threshold.decide') && rows.filter((x) => x.state === 'PROPOSED').map((x) => (_jsx(Section, { title: `${t('pvDecide')}: ${x.medicineCode} · ${x.reactionCode} · ${x.versionLabel}`, children: _jsx(DecideForm, { id: x.thresholdId, onDone: reloadSignals }) }, x.thresholdId)))] })) }), _jsx(Pager, { list: thresholds, count: thresholds.data?.length ?? 0 }), can('surveillance.pharmacovigilance.evaluate') && _jsx(Section, { title: t('pvEvaluateTitle'), children: _jsx(EvaluateForm, { thresholds: thresholds.data ?? [], onDone: reloadSignals }) }), _jsx(Async, { load: evals, children: (rows) => (_jsx(Section, { title: t('pvEvaluations'), children: rows.length === 0 ? _jsx("p", { className: "muted", children: t('pvNoEvals') }) : rows.map((e) => (_jsxs("div", { className: "subsection", children: [_jsx("h3", { children: `${e.medicineCode} · ${e.reactionCode} · ${e.asOf}` }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('pvEvOutcome') }), _jsx("dd", { children: _jsx(Verdict, { s: e.outcome }) }), _jsx("dt", { children: t('pvPatients') }), _jsx("dd", { children: e.patientCount }), _jsx("dt", { children: t('pvReportCount') }), _jsx("dd", { children: e.reportCount }), _jsx("dt", { children: t('pvExcluded') }), _jsx("dd", { children: e.coincidentalExcluded }), _jsx("dt", { children: t('pvSignalReview') }), _jsx("dd", { children: e.review ? t(`pvrv.${e.review}`) : '—' }), _jsx("dt", { children: t('pvSubmissionState') }), _jsx("dd", { children: e.submission ? `${t('pvRecordedNotSent')} · ${e.submission.authorityRef} · ${when(e.submission.createdAt, lang)}` : '—' })] }), _jsx("p", { className: "muted", children: t(`pvn.${e.note}`) }), _jsx(SignalActions, { e: e, onDone: reloadSignals })] }, e.evaluationId))) })) }), _jsx(Pager, { list: evals, count: evals.data?.length ?? 0 })] }));
}
export function PharmacovigilanceRecordPage({ id }) {
    const { t, lang, can, subject } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${V}/reports/${rid}`), [id]);
    const step = useAction();
    const outcomeKey = useRequestKey();
    const [cur, setCur] = useState(null);
    const [tri, setTri] = useState({ urgency: 'ROUTINE', reasonCode: '' });
    const [assessor, setAssessor] = useState('');
    const [asm, setAsm] = useState({ finding: '', reviewRef: '' });
    const [out, setOut] = useState({ outcome: 'RECOVERING', reviewRef: '' });
    const v = cur ?? rec.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${V}/reports/${rid}/${path}`, body)); if (r) {
        setCur(r);
        after?.();
    } };
    const adr = v?.reportType === 'ADR';
    const findings = adr ? ['CONSISTENT_WITH_MEDICINE', 'INDETERMINATE', 'COINCIDENTAL', 'UNCLASSIFIABLE'] : ['DEFECT_CONFIRMED', 'DEFECT_NOT_CONFIRMED', 'INCONCLUSIVE'];
    return (_jsxs(Page, { areaKey: A, kind: "record", title: t('recordTitle', { area: t('nav.surveillancePharmacovigilance') }), recordLabel: v ? `${v.reportRef} ${v.reactionCode ?? v.defectCode ?? ''}` : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [v.urgentCare && _jsx(Notice, { kind: "warning", role: "alert", children: t('pvUrgent') }), _jsxs(Section, { title: `${v.reportRef} · ${v.reactionCode ?? v.defectCode ?? ''}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('pvType') }), _jsx("dd", { children: t(`pvt.${v.reportType}`) }), _jsx("dt", { children: t('pvStatus') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('pvSeriousness') }), _jsx("dd", { children: _jsx(Seriousness, { s: v.seriousness }) }), v.patientLink && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('pvPatient') }), _jsx("dd", { children: v.patientLink })] }), _jsx("dt", { children: t('pvExposure') }), _jsx("dd", { children: t(`pvx.${v.exposure}`) }), v.productRef && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('pvProductRef') }), _jsx("dd", { children: v.productRef })] }), _jsx("dt", { children: t('pvMedicine') }), _jsx("dd", { children: v.medicineCode }), _jsx("dt", { children: t('pvBatch') }), _jsx("dd", { children: v.batchRef ?? t('pvBatchUnknown') }), v.exposureStart && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('pvExposureStart') }), _jsx("dd", { children: when(v.exposureStart, lang) })] }), _jsx("dt", { children: t('pvOnset') }), _jsx("dd", { children: when(v.onsetTime, lang) }), _jsx("dt", { children: t('pvAssociation') }), _jsx("dd", { children: t(`pva.${v.association}`) }), _jsx("dt", { children: t('pvFinding') }), _jsx("dd", { children: t(`pvf.${v.finding}`) }), _jsx("dt", { children: t('pvUrgencyIs') }), _jsx("dd", { children: v.urgency ? t(`pvu.${v.urgency}`) : '—' }), _jsx("dt", { children: t('pvAssessorIs') }), _jsx("dd", { children: v.assessor ?? '—' }), _jsx("dt", { children: t('pvReviewIs') }), _jsx("dd", { children: v.reviewRef ?? '—' }), adr && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('pvOfficialOutcome') }), _jsx("dd", { children: v.officialOutcome ? t(`pvo.${v.officialOutcome}`) : '—' })] })] }), _jsx("p", { className: "muted", children: t('pvAssocNote') }), step.status] }), can('surveillance.pharmacovigilance.triage') && v.status === 'SUBMITTED' && (_jsx(Section, { title: t('pvTriage'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('pvTriageDo'), onSubmit: () => send('triage', tri), children: [_jsx(Field, { label: t('pvUrgencyIs'), children: (fid) => (_jsxs("select", { id: fid, value: tri.urgency, onChange: (e) => setTri({ ...tri, urgency: e.target.value }), children: [_jsx("option", { value: "ROUTINE", children: t('pvu.ROUTINE') }), _jsx("option", { value: "URGENT", children: t('pvu.URGENT') })] })) }), _jsx(Field, { label: t('pvReason'), children: (fid) => _jsx("input", { id: fid, value: tri.reasonCode, onChange: (e) => setTri({ ...tri, reasonCode: e.target.value }), required: true, pattern: CODE }) })] }) })), can('surveillance.pharmacovigilance.assign') && v.status === 'TRIAGED' && (_jsx(Section, { title: t('pvAssign'), children: _jsx(Form, { busy: step.busy, submitLabel: t('pvAssignDo'), onSubmit: () => send('assignment', { assessor }), children: _jsx(Field, { label: t('pvAssessorId'), children: (fid) => _jsx("input", { id: fid, value: assessor, onChange: (e) => setAssessor(e.target.value), required: true, pattern: "[A-Za-z0-9_.:\\-]{1,255}" }) }) }) })), can('surveillance.pharmacovigilance.assess') && v.status === 'ASSIGNED' && subject === v.assessor && (_jsx(Section, { title: t('pvAssess'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('pvAssessDo'), onSubmit: () => send('assessment', { finding: asm.finding || findings[1], reviewRef: asm.reviewRef }), children: [_jsx(Field, { label: t('pvFinding'), children: (fid) => (_jsx("select", { id: fid, value: asm.finding || findings[1], onChange: (e) => setAsm({ ...asm, finding: e.target.value }), children: findings.map((c) => _jsx("option", { value: c, children: t(`pvf.${c}`) }, c)) })) }), _jsx(Field, { label: t('pvReviewRef'), children: (fid) => _jsx("input", { id: fid, value: asm.reviewRef, onChange: (e) => setAsm({ ...asm, reviewRef: e.target.value }), required: true, pattern: REF }) })] }) })), adr && (_jsxs(Section, { title: t('pvOutcomes'), children: [(v.outcomes ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('pvOutcomes'), head: [t('pvOutcome'), t('pvReviewRef'), t('pvBy'), t('pvAt')], rows: (v.outcomes ?? []).map((o) => [t(`pvo.${o.outcome}`), o.reviewRef, o.actor, when(o.at, lang)]) })), can('surveillance.pharmacovigilance.outcome') && (v.status === 'ASSESSED' || v.status === 'OUTCOME_RECORDED') && (_jsxs(Form, { busy: step.busy, submitLabel: t('pvOutcomeDo'), onSubmit: () => send('outcomes', { outcomeId: outcomeKey.forContent(out), ...out }, () => { outcomeKey.done(); setOut({ outcome: 'RECOVERING', reviewRef: '' }); }), children: [_jsx(Field, { label: t('pvOutcome'), children: (fid) => (_jsx("select", { id: fid, value: out.outcome, onChange: (e) => setOut({ ...out, outcome: e.target.value }), children: ['RECOVERED', 'RECOVERING', 'NOT_RECOVERED', 'SEQUELAE', 'DIED', 'UNKNOWN'].map((o) => _jsx("option", { value: o, children: t(`pvo.${o}`) }, o)) })) }), _jsx(Field, { label: t('pvReviewRef'), children: (fid) => _jsx("input", { id: fid, value: out.reviewRef, onChange: (e) => setOut({ ...out, reviewRef: e.target.value }), required: true, pattern: REF }) })] }))] }))] }))] }));
}
export function PharmacovigilanceReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${V}/report`));
    return (_jsxs(Page, { areaKey: A, kind: "reports", title: t('reportsTitle', { area: t('nav.surveillancePharmacovigilance') }), children: [_jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsx(Section, { title: t('pvSummary'), children: _jsx(Table, { caption: t('pvSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('pvRepTotal'), String(x.reports)], [t('pvRepAdr'), String(x.adr)], [t('pvRepQuality'), String(x.quality)], [t('pvRepSerious'), String(x.serious)],
                                    [t('pvRepAwaiting'), String(x.awaitingAssessment)], [t('pvRepUrgent'), String(x.urgentAwaitingAssessment)], [t('pvRepAssessed'), String(x.assessed)],
                                    [t('pvRepLatency'), x.meanHoursToAssessment === null ? t('pvNoLatency') : `${x.meanHoursToAssessment} h`]] }) }), _jsxs(Section, { title: t('pvSignalsSummary'), children: [_jsx("p", { className: "muted", children: t('pvSignalNote') }), _jsx(Table, { caption: t('pvSignalsSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [[t('pvRepSignals'), String(x.signalsForReview)], [t('pvRepSignalsReviewed'), String(x.signalsReviewed)], [t('pvRepInvestigated'), String(x.signalsInvestigated)],
                                        [t('pvRepDismissed'), String(x.signalsDismissed)], [t('pvRepSubmissions'), String(x.submissionsRecorded)]] })] }), _jsx(Section, { title: t('pvByStatus'), children: (x.byStatus ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('pvNone') }) : (_jsx(Table, { caption: t('pvByStatus'), head: [t('pvType'), t('pvStatus'), t('sumCount')], numeric: [2], rows: (x.byStatus ?? []).map((b) => [t(`pvt.${b.reportType}`), t(`pvs.${b.status}`), String(b.reports)]) })) })] })) }), _jsx(ExportCsv, { path: `${V}/report/export`, filename: "pharmacovigilance-report.csv" })] }));
}
