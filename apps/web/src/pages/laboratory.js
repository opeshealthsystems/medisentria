import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Pager, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { paths } from '../routes';
import { useSession } from '../session';
const A = '/surveillance/laboratory';
const sTone = (s) => (s === 'VERIFIED' ? 'success' : s === 'REJECTED' ? 'danger' : s === 'SUPERSEDED' ? 'warning' : 'info');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`lbs.${s}`), tone: sTone(s) }); }
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const thisMonth = () => new Date().toISOString().slice(0, 7);
export function LaboratoryWorkspace() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const key = useRequestKey();
    const dkey = useRequestKey();
    const results = usePagedList(`${A}/results`);
    const dens = usePagedList(`${A}/denominators`);
    const recv = useAction();
    const propose = useAction();
    const decide = useAction();
    const [rf, setRf] = useState({ specimenRef: '', testCode: '', systemUri: 'https://synthetic.example/lab-tests', methodCode: '', resultValue: '', interpretation: 'POSITIVE', resultKind: 'FINAL', sourceVersion: '1' });
    const [df, setDf] = useState({ testCode: '', period: thisMonth(), testsPerformed: '', basisRef: '' });
    const [approval, setApproval] = useState('');
    const doReceive = async () => {
        const resultId = key.forContent(rf);
        const v = await recv.run(() => api('POST', `${A}/results`, { resultId, ...rf, sourceVersion: Number(rf.sourceVersion) }));
        if (v) {
            key.done();
            nav(paths.record('surveillanceLaboratory', v.resultId));
        }
    };
    const doPropose = async () => {
        const denominatorId = dkey.forContent(df);
        const v = await propose.run(() => api('POST', `${A}/denominators`, { denominatorId, ...df, testsPerformed: Number(df.testsPerformed) }));
        if (v) {
            dkey.done();
            dens.reload();
        }
    };
    const doDecide = async (id, decision) => { const v = await decide.run(() => api('POST', `${A}/denominators/${id}/decision`, { decision, approvalRef: approval })); if (v)
        dens.reload(); };
    return (_jsxs(Page, { areaKey: "surveillanceLaboratory", kind: "workspace", title: t('nav.surveillanceLaboratory'), description: t('desc.surveillanceLaboratory'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('lbNote') }), can('surveillance.laboratory.receive') && (_jsxs(Section, { title: t('lbReceive'), children: [_jsxs(Form, { busy: recv.busy, submitLabel: t('lbReceiveDo'), onSubmit: doReceive, children: [_jsx(Field, { label: t('lbSpecimen'), children: (id) => _jsx("input", { id: id, value: rf.specimenRef, onChange: (e) => setRf({ ...rf, specimenRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('lbTest'), children: (id) => _jsx("input", { id: id, value: rf.testCode, onChange: (e) => setRf({ ...rf, testCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('lbSystem'), children: (id) => _jsx("input", { id: id, value: rf.systemUri, onChange: (e) => setRf({ ...rf, systemUri: e.target.value }), required: true }) }), _jsx(Field, { label: t('lbMethod'), children: (id) => _jsx("input", { id: id, value: rf.methodCode, onChange: (e) => setRf({ ...rf, methodCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('lbValue'), children: (id) => _jsx("input", { id: id, value: rf.resultValue, onChange: (e) => setRf({ ...rf, resultValue: e.target.value }), required: true, maxLength: 200 }) }), _jsx(Field, { label: t('lbInterp'), children: (id) => _jsx("select", { id: id, value: rf.interpretation, onChange: (e) => setRf({ ...rf, interpretation: e.target.value }), children: ['POSITIVE', 'NEGATIVE', 'INDETERMINATE'].map((x) => _jsx("option", { value: x, children: t(`lbi.${x}`) }, x)) }) }), _jsx(Field, { label: t('lbKind'), children: (id) => _jsx("select", { id: id, value: rf.resultKind, onChange: (e) => setRf({ ...rf, resultKind: e.target.value }), children: ['FINAL', 'AMENDED'].map((x) => _jsx("option", { value: x, children: t(`lbk.${x}`) }, x)) }) }), _jsx(Field, { label: t('lbVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: rf.sourceVersion, onChange: (e) => setRf({ ...rf, sourceVersion: e.target.value }), required: true }) })] }), recv.status] })), _jsxs(Section, { title: t('lbResults'), children: [_jsx(Async, { load: results, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('lbNone') }) : (_jsx(Table, { paged: true, caption: t('lbResults'), head: [t('lbSpecimen'), t('lbTest'), t('lbVersion'), t('lbInterp'), t('status'), t('actions')], rows: rows.map((x) => [x.specimenRef, x.testCode, String(x.sourceVersion), t(`lbi.${x.interpretation}`), _jsx(State, { s: x.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('surveillanceLaboratory', x.resultId), children: t('openRecord') }, x.resultId)]) })) }), _jsx(Pager, { list: results, count: results.data?.length ?? 0 })] }), _jsxs(Section, { title: t('lbDenominators'), children: [_jsx("p", { className: "muted", children: t('lbDenHelp') }), can('surveillance.laboratory.denominators.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('lbDenProposeDo'), onSubmit: doPropose, children: [_jsx(Field, { label: t('lbDenCode'), children: (id) => _jsx("input", { id: id, value: df.testCode, onChange: (e) => setDf({ ...df, testCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('lbPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: df.period, onChange: (e) => setDf({ ...df, period: e.target.value }), required: true }) }), _jsx(Field, { label: t('lbDenTests'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: df.testsPerformed, onChange: (e) => setDf({ ...df, testsPerformed: e.target.value }), required: true }) }), _jsx(Field, { label: t('lbDenBasis'), children: (id) => _jsx("input", { id: id, value: df.basisRef, onChange: (e) => setDf({ ...df, basisRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] })), propose.status, can('surveillance.laboratory.denominators.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: dens, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('lbNone') }) : (_jsx(Table, { paged: true, caption: t('lbDenominators'), head: [t('lbTest'), t('lbPeriod'), t('lbDenTests'), t('status'), t('actions')], rows: rows.map((x) => [x.testCode, x.period, String(x.testsPerformed), _jsx(StatusBadge, { text: t(`alts.${x.state}`), tone: x.state === 'APPROVED' ? 'success' : x.state === 'REJECTED' ? 'danger' : 'info' }, "s"), x.state === 'PROPOSED' && can('surveillance.laboratory.denominators.decide') ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(x.denominatorId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => doDecide(x.denominatorId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: dens, count: dens.data?.length ?? 0 }), decide.status] })] }));
}
export function LaboratoryRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const res = useLoad(() => api('GET', `${A}/results/${rid}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [reason, setReason] = useState('');
    const [episode, setEpisode] = useState('');
    const v = cur ?? res.data;
    const verify = async (decision) => { const r = await step.run(() => api('POST', `${A}/results/${rid}/verification`, { decision, reasonCode: decision === 'REJECT' ? reason : null })); if (r)
        setCur(r); };
    const link = async () => { const r = await step.run(() => api('POST', `${A}/results/${rid}/episode`, { episodeId: episode })); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "surveillanceLaboratory", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceLaboratory') }), recordLabel: v ? `${v.specimenRef} v${v.sourceVersion}` : undefined, children: [_jsx(Async, { load: res, children: () => null }), v && (_jsxs(Section, { title: `${v.testCode} · ${v.specimenRef} · v${v.sourceVersion}`, children: [v.state === 'UNVERIFIED' && _jsx(Notice, { kind: "warning", role: "status", children: t('lbUnverifiedNote') }), v.state === 'SUPERSEDED' && _jsx(Notice, { kind: "warning", role: "status", children: t('lbSupersededNote', { version: String(v.supersededByVersion ?? '') }) }), v.episodeId && !v.linkStillConfirms && _jsx(Notice, { kind: "warning", role: "status", children: t('lbStaleLink') }), _jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsxs("dd", { children: [_jsx(State, { s: v.state }), v.reasonCode ? ` (${v.reasonCode})` : ''] }), _jsx("dt", { children: t('lbTest') }), _jsx("dd", { children: v.testCode }), _jsx("dt", { children: t('lbSystem') }), _jsx("dd", { children: v.systemUri }), _jsx("dt", { children: t('lbSpecimen') }), _jsx("dd", { children: v.specimenRef }), _jsx("dt", { children: t('lbMethod') }), _jsx("dd", { children: v.methodCode }), _jsx("dt", { children: t('lbValue') }), _jsx("dd", { children: v.resultValue }), _jsx("dt", { children: t('lbInterp') }), _jsx("dd", { children: t(`lbi.${v.interpretation}`) }), _jsx("dt", { children: t('lbKind') }), _jsx("dd", { children: t(`lbk.${v.resultKind}`) }), _jsx("dt", { children: t('lbVersion') }), _jsx("dd", { children: v.sourceVersion }), _jsx("dt", { children: t('lbEffective') }), _jsx("dd", { children: v.effective ? t('fmYes') : t('fmNo') }), _jsx("dt", { children: t('lbConfirms') }), _jsx("dd", { children: v.confirmsCase ? t('fmYes') : t('fmNo') }), _jsx("dt", { children: t('lbReceivedAt') }), _jsx("dd", { children: when(v.receivedAt, lang) }), _jsx("dt", { children: t('lbVerifiedAt') }), _jsx("dd", { children: v.verifiedAt ? when(v.verifiedAt, lang) : '—' }), _jsx("dt", { children: t('lbEpisode') }), _jsx("dd", { children: v.episodeId ?? '—' })] }), v.state === 'UNVERIFIED' && can('surveillance.laboratory.verify') && (_jsxs("div", { className: "row-actions", "aria-live": "polite", children: [_jsx("button", { className: "btn small", disabled: step.busy, onClick: () => verify('VERIFY'), children: t('lbVerify') }), _jsx(Field, { label: t('lbRejectReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: CODE }) }), _jsx("button", { className: "btn small", disabled: !reason || step.busy, onClick: () => verify('REJECT'), children: t('lbRejectDo') })] })), v.state === 'VERIFIED' && !v.episodeId && can('surveillance.laboratory.link') && (_jsx(Form, { busy: step.busy, submitLabel: t('lbLinkDo'), onSubmit: link, children: _jsx(Field, { label: t('lbEpisodeId'), children: (fid) => _jsx("input", { id: fid, value: episode, onChange: (e) => setEpisode(e.target.value), required: true, pattern: "[0-9a-fA-F-]{36}" }) }) })), step.status] }))] }));
}
export function LaboratoryReports() {
    const { t } = useSession();
    const [period, setPeriod] = useState(thisMonth());
    const r = useLoad(() => api('GET', `${A}/report?period=${encodeURIComponent(period)}`), [period]);
    const n = (v) => (v === null ? '—' : String(v));
    return (_jsxs(Page, { areaKey: "surveillanceLaboratory", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceLaboratory') }), children: [_jsx(Field, { label: t('lbPeriod'), children: (id) => _jsx("input", { id: id, type: "month", value: period, onChange: (e) => setPeriod(e.target.value) }) }), _jsx(Async, { load: r, children: (x) => (_jsxs(Section, { title: t('lbPositivity'), children: [_jsx("p", { className: "muted", children: t('lbReportHelp') }), (x.rows ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('lbNone') }) : (_jsx(Table, { caption: t('lbPositivity'), head: [t('lbTest'), t('lbVerifiedTotal'), t('lbPositive'), t('lbNegative'), t('lbIndeterminate'), t('lbPending'), t('lbCorrected'), t('lbDenominator'), t('lbPositivityPct'), t('lbBasis')], rows: (x.rows ?? []).map((w) => [w.testCode, String(w.verifiedEffective), String(w.positive), String(w.negative), String(w.indeterminate), String(w.pendingVerification), String(w.corrected), n(w.denominator), w.positivityPercent === null ? '—' : `${w.positivityPercent} %`, t(`lbn.${w.note}`)]) }))] })) })] }));
}
