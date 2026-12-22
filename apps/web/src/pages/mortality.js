import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Notice, Section, StatusBadge, Table, useAction, useRequestKey, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const V = '/surveillance/mortality';
const OUTCOMES = ['DISCHARGED_ALIVE', 'TRANSFERRED', 'DIED', 'LOST_TO_FOLLOW_UP'];
const KINDS = ['FACILITY_DISCHARGE_RECORD', 'FACILITY_DEATH_RECORD', 'MEDICAL_CERTIFICATE', 'CIVIL_REGISTRATION_RECEIPT', 'FOLLOW_UP_ATTEMPT_LOG'];
const tone = (s) => (s === 'REVIEWED' ? 'success' : s === 'CODED' ? 'info' : s === 'OUTCOME_RECORDED' ? 'neutral' : 'warning');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`mos.${s}`), tone: tone(s) }); }
function OutcomeFields({ f, set }) {
    const { t } = useSession();
    return (_jsxs(_Fragment, { children: [_jsx(Field, { label: t('moOutcome'), children: (id) => _jsx("select", { id: id, value: f.outcome, onChange: (e) => set({ ...f, outcome: e.target.value }), children: OUTCOMES.map((o) => _jsx("option", { value: o, children: t(`moo.${o}`) }, o)) }) }), _jsx(Field, { label: t('moEventTime'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.eventTime, onChange: (e) => set({ ...f, eventTime: e.target.value }), required: true }) }), _jsx(Field, { label: t('moEvidenceKind'), children: (id) => _jsx("select", { id: id, value: f.evidenceKind, onChange: (e) => set({ ...f, evidenceKind: e.target.value }), children: KINDS.map((o) => _jsx("option", { value: o, children: t(`mok.${o}`) }, o)) }) }), _jsx(Field, { label: t('moEvidenceRef'), children: (id) => _jsx("input", { id: id, value: f.evidenceRef, onChange: (e) => set({ ...f, evidenceRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('moSourceVersion'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, value: f.sourceVersion, onChange: (e) => set({ ...f, sourceVersion: e.target.value }), required: true }) })] }));
}
const blankOutcome = { outcome: 'DIED', eventTime: '', evidenceKind: 'FACILITY_DEATH_RECORD', evidenceRef: '', sourceVersion: '1' };
function ReceiveForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const go = useAction();
    const [f, setF] = useState({ recordRef: '', episodeId: '' });
    const [o, setO] = useState(blankOutcome);
    const submit = async () => {
        const content = { ...f, ...o };
        const recordId = key.forContent(content);
        const body = { recordId, recordRef: f.recordRef, episodeId: f.episodeId, outcomeId: recordId, outcome: o.outcome, eventTime: new Date(o.eventTime).toISOString(), evidenceKind: o.evidenceKind, evidenceRef: o.evidenceRef, sourceVersion: Number(o.sourceVersion) };
        const v = await go.run(() => api('POST', `${V}/records`, body));
        if (v) {
            key.done();
            onDone(v.recordId);
        }
    };
    return (_jsxs(Form, { busy: go.busy, submitLabel: t('moReceiveDo'), onSubmit: submit, children: [_jsx(Field, { label: t('moRef'), children: (id) => _jsx("input", { id: id, value: f.recordRef, onChange: (e) => setF({ ...f, recordRef: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('moEpisode'), children: (id) => _jsx("input", { id: id, value: f.episodeId, onChange: (e) => setF({ ...f, episodeId: e.target.value }), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }), _jsx(OutcomeFields, { f: o, set: setO }), go.status] }));
}
export function MortalityWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const [status, setStatus] = useState('');
    const list = usePagedList(`${V}/records${status ? `?status=${status}` : ''}`);
    return (_jsxs(Page, { areaKey: "surveillanceMortality", kind: "workspace", title: t('nav.surveillanceMortality'), description: t('desc.surveillanceMortality'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('moNote') }), can('surveillance.mortality.receive') && _jsx(Section, { title: t('moReceiveTitle'), children: _jsx(ReceiveForm, { onDone: (id) => nav(paths.record('surveillanceMortality', id)) }) }), _jsxs(Section, { title: t('moRecords'), children: [_jsx(Field, { label: t('moFilter'), children: (id) => (_jsxs("select", { id: id, value: status, onChange: (e) => setStatus(e.target.value), children: [_jsx("option", { value: "", children: t('moAll') }), ['OUTCOME_RECORDED', 'AWAITING_CERTIFICATE', 'AWAITING_CODING', 'CODED', 'REVIEWED'].map((s) => _jsx("option", { value: s, children: t(`mos.${s}`) }, s))] })) }), _jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('moNone') }) : (_jsx(Table, { paged: true, caption: t('moRecords'), head: [t('moRef'), t('moOutcome'), t('moEventTime'), t('moStage'), t('moExceptions'), t('actions')], rows: rows.map((x) => [x.recordRef, t(`moo.${x.outcome}`), when(x.eventTime, lang), _jsx(Stage, { s: x.status }, "s"), String((x.discrepancies ?? []).length), _jsx(Link, { className: "btn small", to: paths.record('surveillanceMortality', x.recordId), children: t('openRecord') }, x.recordId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
function CertifyForm({ rid, cur, onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const go = useAction();
    const blank = { text: '', value: '', unit: 'DAYS' };
    const [f, setF] = useState({ certifierRef: '', manner: 'DISEASE', pregnancy: 'NOT_APPLICABLE', autopsy: 'NOT_DONE', reason: '' });
    const [p1, setP1] = useState([{ ...blank }, { ...blank }, { ...blank }, { ...blank }]);
    const [p2, setP2] = useState([{ text: '' }, { text: '' }]);
    const submit = async () => {
        const lines = [
            ...p1.map((l, i) => ({ l, i })).filter(({ l }) => l.text.trim()).map(({ l, i }) => ({ section: 'PART1', lineNo: i + 1, text: l.text, intervalValue: l.value === '' ? null : Number(l.value), intervalUnit: l.value === '' ? null : l.unit })),
            ...p2.map((l, i) => ({ l, i })).filter(({ l }) => l.text.trim()).map(({ l, i }) => ({ section: 'PART2', lineNo: i + 1, text: l.text, intervalValue: null, intervalUnit: null })),
        ];
        const body = { certificateId: key.forContent({ f, lines, cur: cur?.certificateId }), supersedesCertificateId: cur ? cur.certificateId : null, reasonCode: cur ? f.reason : null, certifierRef: f.certifierRef, manner: f.manner, pregnancy: f.pregnancy, autopsy: f.autopsy, lines };
        const r = await go.run(() => api('POST', `${V}/records/${rid}/certificates`, body));
        if (r) {
            key.done();
            onDone(r);
        }
    };
    const pick = (k, opts, pre, label) => (_jsx(Field, { label: t(label), children: (id) => _jsx("select", { id: id, value: f[k], onChange: (e) => setF({ ...f, [k]: e.target.value }), children: opts.map((o) => _jsx("option", { value: o, children: t(`${pre}.${o}`) }, o)) }) }));
    return (_jsxs(Form, { busy: go.busy, submitLabel: cur ? t('moCertifyCorrect') : t('moCertifyDo'), onSubmit: submit, children: [_jsx(Field, { label: t('moCertifierRef'), children: (id) => _jsx("input", { id: id, value: f.certifierRef, onChange: (e) => setF({ ...f, certifierRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), pick('manner', ['DISEASE', 'ACCIDENT', 'INTENTIONAL_SELF_HARM', 'ASSAULT', 'LEGAL_INTERVENTION', 'WAR', 'PENDING_INVESTIGATION', 'COULD_NOT_BE_DETERMINED'], 'mom', 'moManner'), pick('pregnancy', ['NOT_APPLICABLE', 'NOT_PREGNANT', 'PREGNANT_AT_DEATH', 'WITHIN_42_DAYS', 'DAYS_43_TO_1_YEAR', 'UNKNOWN'], 'mop', 'moPregnancy'), pick('autopsy', ['NOT_DONE', 'DONE_FINDINGS_USED', 'DONE_FINDINGS_PENDING', 'UNKNOWN'], 'moa', 'moAutopsy'), p1.map((l, i) => (_jsxs("fieldset", { className: "field-row", children: [_jsx("legend", { children: t('moPart1Legend', { n: String(i + 1) }) }), _jsx(Field, { label: t('moPart1Line', { n: String(i + 1) }), children: (id) => _jsx("input", { id: id, value: l.text, maxLength: 300, onChange: (e) => setP1(p1.map((x, j) => (j === i ? { ...x, text: e.target.value } : x))) }) }), _jsx(Field, { label: t('moInterval', { n: String(i + 1) }), children: (id) => _jsx("input", { id: id, type: "number", min: 0, value: l.value, onChange: (e) => setP1(p1.map((x, j) => (j === i ? { ...x, value: e.target.value } : x))) }) }), _jsx(Field, { label: t('moUnit', { n: String(i + 1) }), children: (id) => _jsx("select", { id: id, value: l.unit, onChange: (e) => setP1(p1.map((x, j) => (j === i ? { ...x, unit: e.target.value } : x))), children: ['MINUTES', 'HOURS', 'DAYS', 'WEEKS', 'MONTHS', 'YEARS'].map((u) => _jsx("option", { value: u, children: t(`mou.${u}`) }, u)) }) })] }, i))), p2.map((l, i) => (_jsx(Field, { label: t('moPart2Line', { n: String(i + 1) }), children: (id) => _jsx("input", { id: id, value: l.text, maxLength: 300, onChange: (e) => setP2(p2.map((x, j) => (j === i ? { text: e.target.value } : x))) }) }, i))), cur && _jsx(Field, { label: t('moReason'), children: (id) => _jsx("input", { id: id, value: f.reason, onChange: (e) => setF({ ...f, reason: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), go.status] }));
}
function CodeForm({ rid, cert, cur, onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const go = useAction();
    const [f, setF] = useState({ releaseId: '', underlying: '', contributing: '', reason: '' });
    const submit = async () => {
        const body = { codingId: key.forContent({ f, cert: cert.certificateId }), certificateId: cert.certificateId, releaseId: f.releaseId, supersedesCodingId: cur ? cur.codingId : null, reasonCode: cur ? f.reason : null,
            underlyingCauseCode: f.underlying, contributing: f.contributing.split(',').map((c) => c.trim()).filter(Boolean) };
        const r = await go.run(() => api('POST', `${V}/records/${rid}/codings`, body));
        if (r) {
            key.done();
            onDone(r);
        }
    };
    return (_jsxs(Form, { busy: go.busy, submitLabel: cur ? t('moCodeCorrect') : t('moCodeDo'), onSubmit: submit, children: [_jsx(Field, { label: t('moRelease'), hint: t('moReleaseHint'), children: (id) => _jsx("input", { id: id, value: f.releaseId, onChange: (e) => setF({ ...f, releaseId: e.target.value }), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }), _jsx(Field, { label: t('moUnderlying'), children: (id) => _jsx("input", { id: id, value: f.underlying, onChange: (e) => setF({ ...f, underlying: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('moContributing'), hint: t('moContributingHint'), children: (id) => _jsx("input", { id: id, value: f.contributing, onChange: (e) => setF({ ...f, contributing: e.target.value }) }) }), cur && _jsx(Field, { label: t('moReason'), children: (id) => _jsx("input", { id: id, value: f.reason, onChange: (e) => setF({ ...f, reason: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), go.status] }));
}
export function MortalityRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const rid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${V}/records/${rid}`), [id]);
    const [cur, setCur] = useState(null);
    const v = cur ?? rec.data;
    const key = useRequestKey();
    const step = useAction();
    const [o, setO] = useState({ ...blankOutcome, sourceVersion: '2' });
    const [reason, setReason] = useState('');
    const [rv, setRv] = useState({ finding: 'NO_DISCREPANCY', reviewRef: '' });
    const rvKey = useRequestKey();
    const rvAct = useAction();
    const cert = (v?.certificates ?? []).find((c) => c.current);
    const coding = (v?.codings ?? []).find((c) => c.current);
    const currentOutcome = v?.outcomes?.[(v.outcomes ?? []).length - 1];
    const correct = async () => {
        if (!v || !currentOutcome)
            return;
        const body = { outcomeId: key.forContent({ o, reason }), supersedesOutcomeId: currentOutcome.outcomeId, outcome: o.outcome, eventTime: new Date(o.eventTime).toISOString(), evidenceKind: o.evidenceKind, evidenceRef: o.evidenceRef, sourceVersion: Number(o.sourceVersion), reasonCode: reason };
        const r = await step.run(() => api('POST', `${V}/records/${rid}/outcomes`, body));
        if (r) {
            key.done();
            setCur(r);
            setO({ ...blankOutcome, sourceVersion: String(Number(o.sourceVersion) + 1) });
            setReason('');
        }
    };
    const review = async () => {
        const r = await rvAct.run(() => api('POST', `${V}/records/${rid}/reviews`, { reviewId: rvKey.forContent(rv), finding: rv.finding, reviewRef: rv.reviewRef }));
        if (r) {
            rvKey.done();
            setCur(r);
        }
    };
    return (_jsxs(Page, { areaKey: "surveillanceMortality", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceMortality') }), recordLabel: v?.recordRef, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsx(Notice, { kind: "info", role: "note", children: t('moNote') }), _jsxs(Section, { title: v.recordRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('moStage') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('moOutcome') }), _jsx("dd", { children: t(`moo.${v.outcome}`) }), _jsx("dt", { children: t('moEventTime') }), _jsx("dd", { children: when(v.eventTime, lang) }), _jsx("dt", { children: t('moPerson') }), _jsx("dd", { children: v.patientLink }), _jsx("dt", { children: t('moCondition') }), _jsx("dd", { children: v.conditionCode ?? '—' })] }), v.outcome === 'LOST_TO_FOLLOW_UP' && _jsx("p", { className: "muted", children: t('moLostNote') }), v.causeRestricted && _jsx(Notice, { kind: "info", role: "note", children: t('moRestricted') }), step.status] }), _jsxs(Section, { title: t('moExceptions'), children: [(v.discrepancies ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('moNoExceptions') }) : _jsx("ul", { children: (v.discrepancies ?? []).map((d) => _jsx("li", { children: t(`mod.${d}`) }, d)) }), v.latestReview && _jsx("p", { className: "muted", children: t('moLastReview', { finding: t(`mof.${v.latestReview?.finding}`), who: v.latestReview?.actor }) })] }), _jsxs(Section, { title: t('moOutcomeHistory'), children: [_jsx(Table, { caption: t('moOutcomeHistory'), head: [t('moOutcome'), t('moEventTime'), t('moEvidenceKind'), t('moEvidenceRef'), t('moSourceVersion'), t('moReason')], rows: (v.outcomes ?? []).map((x) => [t(`moo.${x.outcome}`), when(x.eventTime, lang), t(`mok.${x.evidenceKind}`), x.evidenceRef, String(x.sourceVersion), x.reasonCode ?? '—']) }), can('surveillance.mortality.receive') && (_jsxs(Form, { busy: step.busy, submitLabel: t('moCorrectDo'), onSubmit: correct, children: [_jsx(OutcomeFields, { f: o, set: setO }), _jsx(Field, { label: t('moReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) })] }))] }), _jsxs(Section, { title: t('moCertificate'), children: [(v.certificates ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('moNoCertificate') }) : (v.certificates ?? []).map((c) => (_jsxs("div", { children: [_jsxs("p", { children: [c.current ? t('moCurrent') : t('moSuperseded'), " \u00B7 ", when(c.certifiedAt, lang), c.reasonCode ? ` · ${c.reasonCode}` : ''] }), (c.lines ?? []).length > 0 && _jsx(Table, { caption: t('moCertificate'), head: [t('moSection'), t('moLine'), t('moCondition'), t('moIntervalShort')], rows: (c.lines ?? []).map((l) => [t(`mos2.${l.section}`), String(l.lineNo), l.text, l.intervalValue === null ? '—' : `${l.intervalValue} ${t(`mou.${l.intervalUnit}`)}`]) }), c.manner && _jsxs("p", { className: "muted", children: [t(`mom.${c.manner}`), " \u00B7 ", t(`mop.${c.pregnancy}`), " \u00B7 ", t(`moa.${c.autopsy}`)] })] }, c.certificateId))), can('surveillance.mortality.certify') && v.outcome === 'DIED' && _jsx(CertifyForm, { rid: rid, cur: cert, onDone: setCur })] }), _jsxs(Section, { title: t('moCoding'), children: [(v.codings ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('moNoCoding') }) : (_jsx(Table, { caption: t('moCoding'), head: [t('moSystem'), t('moVersion'), t('moUnderlying'), t('moContributing'), t('moCurrent')], rows: (v.codings ?? []).map((c) => [c.systemUri, `${c.codeVersion} (${c.edition})`, c.underlyingCauseCode ? `${c.underlyingCauseCode}${c.causeDisplay ? ` ${c.causeDisplay}` : ''}` : '—', (c.contributing ?? []).join(', ') || '—', c.current ? t('moCurrent') : t('moSuperseded')]) })), can('surveillance.mortality.code') && cert && _jsx(CodeForm, { rid: rid, cert: cert, cur: coding, onDone: setCur })] }), can('surveillance.mortality.review') && (_jsx(Section, { title: t('moReview'), children: _jsxs(Form, { busy: rvAct.busy, submitLabel: t('moReviewDo'), onSubmit: review, children: [_jsx(Field, { label: t('moFinding'), children: (fid) => _jsx("select", { id: fid, value: rv.finding, onChange: (e) => setRv({ ...rv, finding: e.target.value }), children: ['NO_DISCREPANCY', 'DISCREPANCY_RESOLVED', 'DISCREPANCY_REFERRED'].map((x) => _jsx("option", { value: x, children: t(`mof.${x}`) }, x)) }) }), _jsx(Field, { label: t('moReviewRef'), children: (fid) => _jsx("input", { id: fid, value: rv.reviewRef, onChange: (e) => setRv({ ...rv, reviewRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), rvAct.status] }) }))] }))] }));
}
export function MortalityReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${V}/report`));
    return (_jsxs(Page, { areaKey: "surveillanceMortality", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceMortality') }), children: [_jsx(ExportCsv, { path: `${V}/report/export`, filename: "mortality-report.csv" }), _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('moRepSummary'), children: [_jsxs("p", { className: "muted", children: [t('moRepFresh', { fresh: t(`mofr.${x.freshness}`), when: x.sourceWatermark ? when(x.sourceWatermark, lang) : '—' }), " \u00B7 ", x.definitionVersion] }), _jsx(Table, { caption: t('moRepSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: [...(x.figures ?? []).map((f) => [t(`mofig.${f.key}`), f.status === 'OK' ? String(f.value) : t(`mofs.${f.status}`)]),
                                        [t('moRepCompleteness'), x.outcomeCompletenessPercent === null ? t('moUnknown') : `${x.outcomeCompletenessPercent}%`], [t('moRepOpen'), String(x.openDiscrepancies)]] }), _jsx("p", { className: "muted", children: t('moRepNote') })] }), _jsx(Section, { title: t('moRepByCause'), children: (x.byCause ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('moNone') }) : (_jsx(Table, { caption: t('moRepByCause'), head: [t('moSystem'), t('moVersion'), t('moCategory'), t('moRepDeaths')], rows: (x.byCause ?? []).map((c) => [c.systemUri, c.codeVersion, c.category, c.suppressed ? t('mofs.SUPPRESSED') : String(c.deaths)]) })) }), (x.figures ?? []).some((f) => f.status === 'SUPPRESSED') && _jsx(Notice, { kind: "info", children: t('moRepSuppressed') })] })) })] }));
}
