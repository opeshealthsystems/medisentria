import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Notice, Section, StatusBadge, Table, useAction, useRequestKey, uuid, when, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
import { ExportCsv } from '../components/ExportCsv';
const V = '/surveillance/one-health';
const AREA = 'surveillanceOneHealth';
const CODE = '[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}';
const REF = '[A-Za-z0-9_.:/#\\-]{1,200}';
const SECTORS = ['HUMAN', 'ANIMAL', 'ENVIRONMENT'];
const CONF = ['LOW', 'MEDIUM', 'HIGH'];
const STATUSES = ['CAPTURED', 'VALIDATED', 'REJECTED', 'REFERRED', 'LINKED', 'FEEDBACK_RECEIVED'];
const AUTHORITIES = ['ANIMAL_HEALTH', 'ENVIRONMENT', 'AGRICULTURE', 'WILDLIFE', 'HUMAN_HEALTH', 'WATER'];
const FEEDBACK = ['CONFIRMED', 'NOT_CONFIRMED', 'ACTION_TAKEN', 'NO_ACTION_NEEDED'];
const tone = (s) => (s === 'FEEDBACK_RECEIVED' || s === 'LINKED' ? 'success' : s === 'CAPTURED' ? 'warning' : s === 'REJECTED' ? 'danger' : 'info');
function Stage({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`ohs.${s}`), tone: tone(s) }); }
function CaptureForm({ onDone }) {
    const { t } = useSession();
    const key = useRequestKey();
    const act = useAction();
    const [f, setF] = useState({ signalRef: '', sector: 'ANIMAL', sourceRef: '', signalType: '', areaCode: '', observedAt: '', confidence: 'LOW', evidenceRef: '', labResultId: '' });
    const go = async () => {
        const signalId = key.forContent(f);
        const body = { ...f, signalId, observedAt: new Date(f.observedAt).toISOString(), labResultId: f.labResultId || null };
        const v = await act.run(() => api('POST', `${V}/signals`, body));
        if (v) {
            key.done();
            onDone(v.signalId);
        }
    };
    return (_jsxs(Form, { busy: act.busy, submitLabel: t('ohCaptureDo'), onSubmit: go, children: [_jsx(Field, { label: t('ohRef'), children: (id) => _jsx("input", { id: id, value: f.signalRef, onChange: (e) => setF({ ...f, signalRef: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('ohSector'), children: (id) => (_jsx("select", { id: id, value: f.sector, onChange: (e) => setF({ ...f, sector: e.target.value }), children: SECTORS.map((s) => _jsx("option", { value: s, children: t(`ohsec.${s}`) }, s)) })) }), _jsx(Field, { label: t('ohSource'), children: (id) => _jsx("input", { id: id, value: f.sourceRef, onChange: (e) => setF({ ...f, sourceRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('ohType'), children: (id) => _jsx("input", { id: id, value: f.signalType, onChange: (e) => setF({ ...f, signalType: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('ohArea'), children: (id) => _jsx("input", { id: id, value: f.areaCode, onChange: (e) => setF({ ...f, areaCode: e.target.value }), required: true, pattern: CODE }) }), _jsx(Field, { label: t('ohObserved'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.observedAt, onChange: (e) => setF({ ...f, observedAt: e.target.value }), required: true }) }), _jsx(Field, { label: t('ohConfidence'), children: (id) => (_jsx("select", { id: id, value: f.confidence, onChange: (e) => setF({ ...f, confidence: e.target.value }), children: CONF.map((c) => _jsx("option", { value: c, children: t(`ohc.${c}`) }, c)) })) }), _jsx(Field, { label: t('ohEvidence'), children: (id) => _jsx("input", { id: id, value: f.evidenceRef, onChange: (e) => setF({ ...f, evidenceRef: e.target.value }), required: true, pattern: REF }) }), _jsx(Field, { label: t('ohLab'), children: (id) => _jsx("input", { id: id, value: f.labResultId, onChange: (e) => setF({ ...f, labResultId: e.target.value }), pattern: "[0-9a-fA-F\\-]{36}" }) })] }));
}
export function OneHealthWorkspace() {
    const { t, can, lang } = useSession();
    const nav = useNavigate();
    const [flt, setFlt] = useState({ status: '', areaCode: '', from: '', to: '' });
    const [q, setQ] = useState(flt);
    const qs = new URLSearchParams();
    if (q.status)
        qs.set('status', q.status);
    if (q.areaCode)
        qs.set('areaCode', q.areaCode);
    if (q.from)
        qs.set('from', new Date(q.from).toISOString());
    if (q.to)
        qs.set('to', new Date(q.to).toISOString());
    const query = qs.toString();
    const list = usePagedList(`${V}/signals${query ? `?${query}` : ''}`);
    return (_jsxs(Page, { areaKey: AREA, kind: "workspace", title: t('nav.surveillanceOneHealth'), description: t('desc.surveillanceOneHealth'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('ohNote') }), can('surveillance.one-health.capture') && _jsx(Section, { title: t('ohCaptureTitle'), children: _jsx(CaptureForm, { onDone: (id) => nav(paths.record(AREA, id)) }) }), _jsx(Section, { title: t('ohFilter'), children: _jsxs(Form, { busy: false, submitLabel: t('ohFilterDo'), onSubmit: () => setQ(flt), children: [_jsx(Field, { label: t('ohStatus'), children: (id) => (_jsxs("select", { id: id, value: flt.status, onChange: (e) => setFlt({ ...flt, status: e.target.value }), children: [_jsx("option", { value: "", children: t('ohAny') }), STATUSES.map((s) => _jsx("option", { value: s, children: t(`ohs.${s}`) }, s))] })) }), _jsx(Field, { label: t('ohArea'), children: (id) => _jsx("input", { id: id, value: flt.areaCode, onChange: (e) => setFlt({ ...flt, areaCode: e.target.value }), pattern: CODE }) }), _jsx(Field, { label: t('ohFrom'), children: (id) => _jsx("input", { id: id, type: "date", value: flt.from, onChange: (e) => setFlt({ ...flt, from: e.target.value }) }) }), _jsx(Field, { label: t('ohTo'), children: (id) => _jsx("input", { id: id, type: "date", value: flt.to, onChange: (e) => setFlt({ ...flt, to: e.target.value }) }) })] }) }), _jsx(Async, { load: list, children: (rows) => (_jsx(Section, { title: t('ohSignals'), children: rows.length === 0 ? _jsx("p", { className: "muted", children: t('ohNone') }) : (_jsx(Table, { paged: true, caption: t('ohSignals'), head: [t('ohRef'), t('ohSector'), t('ohType'), t('ohArea'), t('ohObserved'), t('ohStatus'), t('actions')], rows: rows.map((x) => [x.signalRef, t(`ohsec.${x.sector}`), x.signalType, `${x.areaName} (${x.areaCode})`, when(x.observedAt, lang), _jsx(Stage, { s: x.status }, "s"), _jsx(Link, { className: "btn small", to: paths.record(AREA, x.signalId), children: t('openRecord') }, x.signalId)]) })) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] }));
}
export function OneHealthRecordPage({ id }) {
    const { t, lang, can, subject } = useSession();
    const sid = encodeURIComponent(id ?? '');
    const rec = useLoad(() => api('GET', `${V}/signals/${sid}`), [id]);
    const step = useAction();
    const refKey = useRequestKey();
    const fbKey = useRequestKey();
    const [cur, setCur] = useState(null);
    const [val, setVal] = useState({ decision: 'VALIDATED', confidence: 'MEDIUM', reasonCode: '' });
    const [ref, setRef] = useState({ authority: 'ANIMAL_HEALTH', authorityRef: '' });
    const [incident, setIncident] = useState('');
    const [fb, setFb] = useState({ referralId: '', outcome: 'CONFIRMED', feedbackRef: '' });
    const v = cur ?? rec.data;
    const send = async (path, body, after) => { const r = await step.run(() => api('POST', `${V}/signals/${sid}/${path}`, body)); if (r) {
        setCur(r);
        after?.();
    } };
    const validated = v?.validation?.decision === 'VALIDATED';
    return (_jsxs(Page, { areaKey: AREA, kind: "record", title: t('recordTitle', { area: t('nav.surveillanceOneHealth') }), recordLabel: v ? `${v.signalRef} ${v.signalType}` : undefined, children: [_jsx(Async, { load: rec, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.signalRef} · ${v.signalType}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('ohStatus') }), _jsx("dd", { children: _jsx(Stage, { s: v.status }) }), _jsx("dt", { children: t('ohSector') }), _jsx("dd", { children: t(`ohsec.${v.sector}`) }), _jsx("dt", { children: t('ohSource') }), _jsx("dd", { children: v.sourceRef }), _jsx("dt", { children: t('ohArea') }), _jsxs("dd", { children: [v.areaName, " (", v.areaCode, ") \u00B7 ", t(`ohlvl.${v.areaLevel}`)] }), _jsx("dt", { children: t('ohObserved') }), _jsx("dd", { children: when(v.observedAt, lang) }), _jsx("dt", { children: t('ohClaimed') }), _jsx("dd", { children: t(`ohc.${v.claimedConfidence}`) }), _jsx("dt", { children: t('ohEvidence') }), _jsx("dd", { children: v.evidenceRef }), _jsx("dt", { children: t('ohLab') }), _jsx("dd", { children: v.labResultId ?? '—' }), _jsx("dt", { children: t('ohValidated') }), _jsx("dd", { children: v.validation ? `${t(`ohs.${v.validation?.decision}`)}${v.validation?.confidence ? ` · ${t(`ohc.${v.validation?.confidence}`)}` : ''} · ${v.validation?.actor}` : '—' }), _jsx("dt", { children: t('ohAttribution') }), _jsx("dd", { children: t('ohAttributionNone') }), _jsx("dt", { children: t('ohCapturedBy') }), _jsx("dd", { children: v.capturedBy })] }), step.status] }), can('surveillance.one-health.validate') && !v.validation && subject !== v.capturedBy && (_jsx(Section, { title: t('ohValidate'), children: _jsxs(Form, { busy: step.busy, submitLabel: t('ohValidateDo'), onSubmit: () => send('validation', { decision: val.decision, confidence: val.decision === 'VALIDATED' ? val.confidence : null, reasonCode: val.reasonCode }), children: [_jsx(Field, { label: t('ohDecision'), children: (fid) => (_jsxs("select", { id: fid, value: val.decision, onChange: (e) => setVal({ ...val, decision: e.target.value }), children: [_jsx("option", { value: "VALIDATED", children: t('ohs.VALIDATED') }), _jsx("option", { value: "REJECTED", children: t('ohs.REJECTED') })] })) }), val.decision === 'VALIDATED' && _jsx(Field, { label: t('ohConfidence'), children: (fid) => (_jsx("select", { id: fid, value: val.confidence, onChange: (e) => setVal({ ...val, confidence: e.target.value }), children: CONF.map((c) => _jsx("option", { value: c, children: t(`ohc.${c}`) }, c)) })) }), _jsx(Field, { label: t('ohReason'), children: (fid) => _jsx("input", { id: fid, value: val.reasonCode, onChange: (e) => setVal({ ...val, reasonCode: e.target.value }), required: true, pattern: CODE }) })] }) })), !v.validation && subject === v.capturedBy && _jsx(Notice, { kind: "info", children: t('ohOwnSignal') }), _jsxs(Section, { title: t('ohReferrals'), children: [(v.referrals ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('ohReferrals'), head: [t('ohAuthority'), t('ohAuthorityRef'), t('ohBy'), t('ohAt'), t('ohDispatch'), t('actions')], rows: (v.referrals ?? []).map((r) => [t(`oha.${r.authority}`), r.authorityRef, r.actor, when(r.at, lang),
                                    r.dispatch ? `${t(`ohd.${r.dispatch}`)} (${r.dispatchAttempts})` : t('ohNotSent'),
                                    can('surveillance.one-health.refer') && r.dispatch !== 'ACCEPTED'
                                        ? _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => send(`referrals/${encodeURIComponent(r.referralId)}/dispatch`, { attemptId: uuid() }), children: r.dispatch ? t('ohDispatchRetry') : t('ohDispatchDo') }, "d") : '']) })), can('surveillance.one-health.refer') && validated && (_jsxs(Form, { busy: step.busy, submitLabel: t('ohReferDo'), onSubmit: () => send('referrals', { referralId: refKey.forContent(ref), ...ref }, () => { refKey.done(); setRef({ authority: 'ANIMAL_HEALTH', authorityRef: '' }); }), children: [_jsx(Field, { label: t('ohAuthority'), children: (fid) => (_jsx("select", { id: fid, value: ref.authority, onChange: (e) => setRef({ ...ref, authority: e.target.value }), children: AUTHORITIES.map((a) => _jsx("option", { value: a, children: t(`oha.${a}`) }, a)) })) }), _jsx(Field, { label: t('ohAuthorityRef'), children: (fid) => _jsx("input", { id: fid, value: ref.authorityRef, onChange: (e) => setRef({ ...ref, authorityRef: e.target.value }), required: true, pattern: REF }) })] }))] }), _jsxs(Section, { title: t('ohIncidents'), children: [(v.incidents ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('ohIncidents'), head: [t('ohIncident'), t('ohBy'), t('ohAt')], rows: (v.incidents ?? []).map((l) => [l.incidentRef, l.actor, when(l.at, lang)]) })), can('surveillance.one-health.link') && validated && (_jsx(Form, { busy: step.busy, submitLabel: t('ohLinkDo'), onSubmit: () => send('incidents', { incidentId: incident }, () => setIncident('')), children: _jsx(Field, { label: t('ohIncidentId'), children: (fid) => _jsx("input", { id: fid, value: incident, onChange: (e) => setIncident(e.target.value), required: true, pattern: "[0-9a-fA-F\\-]{36}" }) }) }))] }), _jsxs(Section, { title: t('ohFeedback'), children: [(v.feedback ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('none') }) : (_jsx(Table, { caption: t('ohFeedback'), head: [t('ohAuthority'), t('ohOutcome'), t('ohFeedbackRef'), t('ohAt')], rows: (v.feedback ?? []).map((f) => [t(`oha.${(v.referrals ?? []).find((r) => r.referralId === f.referralId)?.authority ?? 'HUMAN_HEALTH'}`), t(`ohf.${f.outcome}`), f.feedbackRef, when(f.at, lang)]) })), can('surveillance.one-health.refer') && (v.referrals ?? []).length > 0 && (_jsxs(Form, { busy: step.busy, submitLabel: t('ohFeedbackDo'), onSubmit: () => send('feedback', { feedbackId: fbKey.forContent(fb), referralId: fb.referralId || v.referrals?.[0].referralId, outcome: fb.outcome, feedbackRef: fb.feedbackRef }, () => { fbKey.done(); setFb({ referralId: '', outcome: 'CONFIRMED', feedbackRef: '' }); }), children: [_jsx(Field, { label: t('ohAuthority'), children: (fid) => (_jsx("select", { id: fid, value: fb.referralId || v.referrals?.[0].referralId, onChange: (e) => setFb({ ...fb, referralId: e.target.value }), children: (v.referrals ?? []).map((r) => _jsx("option", { value: r.referralId, children: t(`oha.${r.authority}`) }, r.referralId)) })) }), _jsx(Field, { label: t('ohOutcome'), children: (fid) => (_jsx("select", { id: fid, value: fb.outcome, onChange: (e) => setFb({ ...fb, outcome: e.target.value }), children: FEEDBACK.map((o) => _jsx("option", { value: o, children: t(`ohf.${o}`) }, o)) })) }), _jsx(Field, { label: t('ohFeedbackRef'), children: (fid) => _jsx("input", { id: fid, value: fb.feedbackRef, onChange: (e) => setFb({ ...fb, feedbackRef: e.target.value }), required: true, pattern: REF }) })] }))] })] }))] }));
}
export function OneHealthReports() {
    const { t, lang } = useSession();
    const r = useLoad(() => api('GET', `${V}/report`));
    return (_jsxs(Page, { areaKey: AREA, kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceOneHealth') }), children: [_jsx(ExportCsv, { path: `${V}/report/export`, filename: "one-health-report.csv" }), _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('ohRepSummary'), children: [_jsxs("p", { className: "muted", children: [t('ohRepFresh', { fresh: t(`ohfr.${x.freshness}`), when: x.sourceWatermark ? when(x.sourceWatermark, lang) : '—' }), " \u00B7 ", x.definitionVersion] }), _jsx(Table, { caption: t('ohRepSummary'), head: [t('sumItem'), t('sumCount')], numeric: [1], rows: (x.figures ?? []).map((f) => [t(`ohfig.${f.key}`), f.status === 'OK' ? String(f.value) : t(`ohfs.${f.status}`)]) })] }), _jsx(Section, { title: t('ohRepBySector'), children: (x.bySectorAndStatus ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('ohNone') }) : (_jsx(Table, { caption: t('ohRepBySector'), head: [t('ohSector'), t('ohStatus'), t('sumCount')], numeric: [2], rows: (x.bySectorAndStatus ?? []).map((b) => [t(`ohsec.${b.sector}`), t(`ohs.${b.status}`), b.suppressed ? t('ohfs.SUPPRESSED') : String(b.signals)]) })) }), (x.figures ?? []).some((f) => f.status === 'SUPPRESSED') && _jsx(Notice, { kind: "info", children: t('ohRepSuppressed') })] })) })] }));
}
