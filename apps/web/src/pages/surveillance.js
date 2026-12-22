import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api, ApiError } from '../api';
import { Async, Pager, Field, FilterBar, Form, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when, Notice } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { usePagedList } from '../components/usePagedList';
import { label, STATE_LABELS } from '../labels';
import { paths } from '../routes';
import { useSession } from '../session';
const S = '/surveillance';
const CLASSES = ['SUSPECTED', 'PROBABLE', 'CONFIRMED'];
const stateTone = (s) => (['CLASSIFIED', 'ACKNOWLEDGED', 'APPROVED'].includes(s) ? 'success' : ['QUARANTINED', 'ESCALATED', 'REJECTED', 'RETRACTED', 'WITHDRAWN'].includes(s) ? 'danger' : ['SENT', 'CANDIDATE', 'PROPOSED'].includes(s) ? 'info' : toneOf(s));
function Badge({ state }) {
    const { lang } = useSession();
    return _jsx(StatusBadge, { text: label(STATE_LABELS, state, lang), tone: stateTone(state) });
}
// ---------------------------------------------------------------- case signals
export function CasesWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const ingest = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ evidenceRef: '', sourceVersion: 'v1', patientLink: '', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: '', eventTime: '', onsetDate: '' });
    const [filter, setFilter] = useState('');
    const signals = usePagedList(`${S}/signals${filter ? `?state=${filter}` : ''}`);
    const policies = usePagedList(`${S}/policies`);
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async () => {
        const signalId = key.forContent(f);
        const v = await ingest.run(() => api('POST', `${S}/signals`, { ...f, signalId, eventTime: new Date(f.eventTime).toISOString(), onsetDate: f.onsetDate || null }));
        if (v) {
            key.done();
            nav(paths.record('surveillanceCases', v.signalId));
        }
    };
    return (_jsxs(Page, { areaKey: "surveillanceCases", kind: "workspace", title: t('nav.surveillanceCases'), description: t('desc.surveillanceCases'), children: [can('surveillance.cases.ingest') && (_jsxs(Section, { title: t('sigReport'), children: [_jsxs(Form, { busy: ingest.busy, submitLabel: t('sigReport'), onSubmit: submit, children: [_jsx(Field, { label: t('sigEvidence'), children: (id) => _jsx("input", { id: id, value: f.evidenceRef, onChange: set('evidenceRef'), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('sigSourceVersion'), children: (id) => _jsx("input", { id: id, value: f.sourceVersion, onChange: set('sourceVersion'), required: true }) }), _jsx(Field, { label: t('sigPatientLink'), children: (id) => _jsx("input", { id: id, value: f.patientLink, onChange: set('patientLink'), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx(Field, { label: t('sigCodeSystem'), children: (id) => _jsx("input", { id: id, value: f.codeSystem, onChange: set('codeSystem'), required: true }) }), _jsx(Field, { label: t('sigCodeVersion'), children: (id) => _jsx("input", { id: id, value: f.codeVersion, onChange: set('codeVersion'), required: true }) }), _jsx(Field, { label: t('sigCondition'), children: (id) => _jsx("input", { id: id, value: f.conditionCode, onChange: set('conditionCode'), required: true }) }), _jsx(Field, { label: t('sigEventTime'), children: (id) => _jsx("input", { id: id, type: "datetime-local", value: f.eventTime, onChange: set('eventTime'), required: true }) }), _jsx(Field, { label: t('sigOnset'), children: (id) => _jsx("input", { id: id, type: "date", max: new Date().toISOString().slice(0, 10), value: f.onsetDate, onChange: set('onsetDate') }) })] }), ingest.status] })), _jsxs(Section, { title: t('sigList'), children: [_jsx(Field, { label: t('sigFilter'), children: (id) => (_jsxs("select", { id: id, value: filter, onChange: (e) => setFilter(e.target.value), children: [_jsx("option", { value: "", children: t('sigAll') }), ['CANDIDATE', 'QUARANTINED', 'CLASSIFIED', 'RETRACTED'].map((s) => _jsx("option", { value: s, children: label(STATE_LABELS, s, lang) }, s))] })) }), _jsx(Async, { load: signals, children: (rows) => (_jsx(Table, { caption: t('sigList'), head: [t('sigCondition'), t('status'), t('sigEventTime'), t('sigIngested'), t('actions')], rows: rows.map((s) => [s.conditionCode, _jsx(Badge, { state: s.state }, "b"), when(s.eventTime, lang), when(s.ingestedAt, lang), _jsx(Link, { className: "btn small", to: paths.record('surveillanceCases', s.signalId), children: t('openRecord') }, s.signalId)]), paged: true })) }), _jsx(Pager, { list: signals, count: signals.data?.length ?? 0 })] }), _jsx(PolicySection, { policies: policies })] }));
}
function PolicySection({ policies }) {
    const { t, can } = useSession();
    const propose = useAction();
    const decide = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: '', notifyWithinHours: '24', legalBasis: '', episodeWindowDays: '21', criteria: '' });
    const [approval, setApproval] = useState('');
    const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
    const submit = async () => {
        const policyId = key.forContent(f);
        const v = await propose.run(() => api('POST', `${S}/policies`, { ...f, policyId, notifyWithinHours: Number(f.notifyWithinHours), episodeWindowDays: Number(f.episodeWindowDays) }));
        if (v) {
            key.done();
            policies.reload();
        }
    };
    const act = async (id, decision) => { const r = await decide.run(() => api('POST', `${S}/policies/${id}/decision`, { decision, approvalRef: approval })); if (r)
        policies.reload(); };
    return (_jsxs(Section, { title: t('polTitle'), children: [_jsx("p", { className: "muted", children: t('polHelp') }), can('surveillance.cases.policies.propose') && (_jsxs(Form, { busy: propose.busy, submitLabel: t('polPropose'), onSubmit: submit, children: [_jsx(Field, { label: t('polSystem'), children: (id) => _jsx("input", { id: id, value: f.codeSystem, onChange: set('codeSystem'), required: true }) }), _jsx(Field, { label: t('polVersion'), children: (id) => _jsx("input", { id: id, value: f.codeVersion, onChange: set('codeVersion'), required: true }) }), _jsx(Field, { label: t('polCondition'), children: (id) => _jsx("input", { id: id, value: f.diseaseCode, onChange: set('diseaseCode'), required: true }) }), _jsx(Field, { label: t('polHours'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 720, value: f.notifyWithinHours, onChange: set('notifyWithinHours'), required: true }) }), _jsx(Field, { label: t('polLegal'), children: (id) => _jsx("input", { id: id, value: f.legalBasis, onChange: set('legalBasis'), required: true }) }), _jsx(Field, { label: t('polWindow'), children: (id) => _jsx("input", { id: id, type: "number", min: 1, max: 365, value: f.episodeWindowDays, onChange: set('episodeWindowDays'), required: true }) }), _jsx(Field, { label: t('polCriteria'), children: (id) => _jsx("textarea", { id: id, maxLength: 2000, rows: 3, value: f.criteria, onChange: set('criteria'), required: true }) })] })), propose.status, can('surveillance.cases.policies.decide') && _jsx(Field, { label: t('grantApproval'), children: (id) => _jsx("input", { id: id, value: approval, onChange: (e) => setApproval(e.target.value) }) }), _jsx(Async, { load: policies, children: (rows) => (_jsx(Table, { paged: true, caption: t('polTitle'), head: [t('polCondition'), t('polVersion'), t('polRuleVersion'), t('polCriteria'), t('polHours'), t('polLegal'), t('status'), t('actions')], rows: rows.map((p) => [p.diseaseCode, `${p.codeSystem} ${p.codeVersion}`, _jsxs("span", { children: [`v${p.definitionVersion}`, p.effective ? _jsxs(_Fragment, { children: [" ", _jsx("strong", { children: t('polInForce') })] }) : p.state === 'APPROVED' ? _jsxs("span", { className: "muted", children: [" ", t('polSuperseded')] }) : null] }, "v"), p.criteria ?? '', String(p.notifyWithinHours), p.legalBasis, _jsx(Badge, { state: p.state }, "b"), p.state === 'PROPOSED' && can('surveillance.cases.policies.decide')
                            ? _jsxs("span", { className: "row-actions", children: [_jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(p.policyId, 'APPROVE'), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || decide.busy, onClick: () => act(p.policyId, 'REJECT'), children: t('reject') })] }, "a") : '']) })) }), _jsx(Pager, { list: policies, count: policies.data?.length ?? 0 }), decide.status] }));
}
/** Episodes have their own register and detail under the surveillance overview: /surveillance/overview/records/<episode id>. */
export const episodePath = (episodeId) => paths.record('surveillanceOverview', episodeId);
export function CasesRecord({ id }) {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const sig = useLoad(() => api('GET', `${S}/signals/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const key = useRequestKey();
    const [current, setCurrent] = useState(null);
    const [cls, setCls] = useState('PROBABLE');
    const [reason, setReason] = useState('SOURCE_RETRACTED');
    const [recipient, setRecipient] = useState('');
    const v = current ?? sig.data;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${S}/signals/${encodeURIComponent(id ?? '')}/${path}`, body ?? {})); if (r)
        setCurrent(r); };
    const prepare = async () => {
        const notificationId = key.forContent({ id, recipient });
        const r = await step.run(() => api('POST', `${S}/notifications`, { notificationId, signalId: id, recipientRef: recipient }));
        if (r) {
            key.done();
            nav(paths.record('surveillanceNotifications', r.notificationId));
        }
    };
    return (_jsxs(Page, { areaKey: "surveillanceCases", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceCases') }), recordLabel: v?.conditionCode, children: [_jsx(Async, { load: sig, children: () => null }), v && (_jsxs(Section, { title: v.conditionCode, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(Badge, { state: v.state }) }), _jsx("dt", { children: t('sigClassification') }), _jsx("dd", { children: v.classification ? label(STATE_LABELS, v.classification, lang) : '—' }), _jsx("dt", { children: t('sigCodeSystem') }), _jsxs("dd", { children: [v.codeSystem, " ", v.codeVersion] }), _jsx("dt", { children: t('sigEventTime') }), _jsx("dd", { children: when(v.eventTime, lang) }), _jsx("dt", { children: t('sigIngested') }), _jsxs("dd", { children: [when(v.ingestedAt, lang), " \u00B7 ", v.ingestedBy] }), _jsx("dt", { children: t('sigEvidence') }), _jsxs("dd", { children: [v.evidenceRef, " (", v.sourceVersion, ")"] })] }), v.state === 'QUARANTINED' && _jsx(Notice, { kind: "info", role: "status", children: t('sigQuarantineNote') }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'QUARANTINED' && can('surveillance.cases.ingest') && _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('reevaluation'), children: t('sigReevaluate') }), v.state === 'CANDIDATE' && can('surveillance.cases.review') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('sigClassification'), children: (fid) => _jsx("select", { id: fid, value: cls, onChange: (e) => setCls(e.target.value), children: CLASSES.map((c) => _jsx("option", { value: c, children: label(STATE_LABELS, c, lang) }, c)) }) }), _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('classification', { classification: cls }), children: t('sigClassify') })] }), v.state !== 'RETRACTED' && can('surveillance.cases.review') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx("button", { className: "btn small", disabled: step.busy || !reason, onClick: () => run('retraction', { reasonCode: reason }), children: t('sigRetract') })] })] }), _jsx(EpisodePanel, { signal: v, onChange: setCurrent }), v.state === 'CLASSIFIED' && !v.notificationId && can('surveillance.notifications.send') && (_jsx(Form, { busy: step.busy, submitLabel: t('notPrepare'), onSubmit: prepare, children: _jsx(Field, { label: t('notRecipient'), children: (fid) => _jsx("input", { id: fid, value: recipient, onChange: (e) => setRecipient(e.target.value), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }) })), v.notificationId && _jsxs("p", { children: [_jsx(Link, { className: "btn small", to: paths.record('surveillanceNotifications', v.notificationId), children: t('notOpen') }), " ", _jsx(Badge, { state: v.notificationState ?? 'DRAFT' })] }), step.status] }))] }));
}
function EpisodePanel({ signal, onChange }) {
    const { t, lang, can } = useSession();
    const act = useAction();
    const key = useRequestKey();
    const ep = useLoad(() => (signal.episodeId ? api('GET', `${S}/episodes/${signal.episodeId}`) : Promise.resolve(null)), [signal.episodeId]);
    const [choices, setChoices] = useState([]);
    const [target, setTarget] = useState('');
    const [reason, setReason] = useState('LAB_REVIEW');
    const [cls, setCls] = useState('PROBABLE');
    const refresh = async () => { const s = await api('GET', `${S}/signals/${signal.signalId}`); onChange(s); ep.reload(); };
    const link = async () => {
        const episodeId = key.forContent({ s: signal.signalId, target });
        const r = await act.run(async () => {
            try {
                return await api('POST', `${S}/episodes`, { episodeId, signalId: signal.signalId, targetEpisodeId: target || null });
            }
            catch (e) {
                if (e instanceof ApiError && e.reason === 'AMBIGUOUS_EPISODES')
                    setChoices(await api('GET', `${S}/signals/${signal.signalId}/episode-candidates`));
                throw e;
            }
        });
        if (r) {
            key.done();
            setChoices([]);
            await refresh();
        }
    };
    const split = async () => { const r = await act.run(() => api('POST', `${S}/signals/${signal.signalId}/split`, { episodeId: key.forContent({ split: signal.signalId }), reasonCode: reason })); if (r) {
        key.done();
        await refresh();
    } };
    const correct = async () => { const r = await act.run(() => api('POST', `${S}/episodes/${signal.episodeId}/correction`, { classification: cls, reasonCode: reason })); if (r)
        ep.reload(); };
    if (signal.state !== 'CLASSIFIED' && !signal.episodeId)
        return null;
    return (_jsxs(Section, { title: t('epTitle'), children: [!signal.episodeId ? _jsx("p", { className: "muted", children: t('epNone') }) : _jsx(Async, { load: ep, children: (e) => !e.signalIds ? _jsx("p", { className: "muted", children: "\u2026" }) : (_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('epSignals') }), _jsx("dd", { children: (e.signalIds ?? []).length }), _jsx("dt", { children: t('epStart') }), _jsx("dd", { children: e.episodeStart ?? t('repNoData') }), _jsx("dt", { children: t('epRuleVersions') }), _jsx("dd", { children: e.ruleVersions?.length ? e.ruleVersions.join(', ') : t('repNoData') }), _jsx("dt", { children: t('epDerived') }), _jsx("dd", { children: e.derivedClassification ? label(STATE_LABELS, e.derivedClassification, lang) : '—' }), _jsx("dt", { children: t('epEffective') }), _jsxs("dd", { children: [e.effectiveClassification ? label(STATE_LABELS, e.effectiveClassification, lang) : t('repNoData'), e.correctedClassification ? ` (${t('epCorrected')})` : ''] })] })) }), can('surveillance.cases.review') && _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [!signal.episodeId && signal.state === 'CLASSIFIED' && _jsxs(_Fragment, { children: [choices.length > 0 && _jsx(Field, { label: t('epChoose'), children: (fid) => _jsxs("select", { id: fid, value: target, onChange: (e) => setTarget(e.target.value), children: [_jsx("option", { value: "", children: "\u2014" }), choices.map((c, i) => _jsx("option", { value: c, children: t('epCandidate', { n: String(i + 1), ref: c.slice(0, 8) }) }, c))] }) }), _jsx("button", { className: "btn small", disabled: act.busy, onClick: link, children: t('epLink') })] }), signal.episodeId && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx("button", { className: "btn small", disabled: act.busy || !reason, onClick: split, children: t('epSplit') }), _jsx(Field, { label: t('epCorrectTo'), children: (fid) => _jsx("select", { id: fid, value: cls, onChange: (e) => setCls(e.target.value), children: CLASSES.map((c) => _jsx("option", { value: c, children: label(STATE_LABELS, c, lang) }, c)) }) }), _jsx("button", { className: "btn small", disabled: act.busy || !reason, onClick: correct, children: t('epCorrect') })] })] }), act.status] }));
}
/** Each counts table is named after its section, so no two tables on a page share one region name. */
function Counts({ keys, title }) {
    const { t } = useSession();
    return _jsx(Table, { caption: `${title}: ${t('reportCounts')}`, head: [t('sumItem'), t('sumCount')], numeric: [1], rows: keys.map((k) => [k.label, String(k.value)]) });
}
export function CasesReports() {
    const { t, lang } = useSession();
    const report = useLoad(() => api('GET', `${S}/report`));
    const episodes = useLoad(() => api('GET', `${S}/episode-report`));
    return (_jsxs(Page, { areaKey: "surveillanceCases", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceCases') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: report, children: (r) => (_jsx(Section, { title: t('repSignals'), children: _jsx(Counts, { title: t('repSignals'), keys: [
                            { label: t('repPending'), value: r.signalsPendingClassification }, { label: t('repQuarantined'), value: r.quarantined }, { label: t('repClassified'), value: r.classified },
                            { label: t('repLatency'), value: r.averageIngestionLatencyMinutes ?? t('repNoData') }
                        ] }) })) }), _jsx(Async, { load: episodes, children: (r) => (_jsx(Section, { title: t('epReport'), children: _jsx(Counts, { title: t('epReport'), keys: [...Object.entries(r.episodesByEffectiveClassification ?? {}).map(([k, v]) => ({ label: label(STATE_LABELS, k, lang), value: v })),
                            { label: t('epNoActive'), value: r.episodesWithoutActiveSignals }, { label: t('epCorrected'), value: r.corrected }] }) })) })] }));
}
// ---------------------------------------------------------------- notifications
export function NotificationsWorkspace() {
    const { t, lang } = useSession();
    const list = usePagedList(`${S}/notifications`);
    return (_jsx(Page, { areaKey: "surveillanceNotifications", kind: "workspace", title: t('nav.surveillanceNotifications'), description: t('desc.surveillanceNotifications'), children: _jsxs(Section, { title: t('notList'), children: [_jsx(Async, { load: list, children: (rows) => (_jsx(Table, { caption: t('notList'), head: [t('notRecipient'), t('status'), t('notDeadline'), t('actions')], rows: rows.map((n) => [n.recipientRef, _jsxs("span", { children: [_jsx(Badge, { state: n.state }), " ", n.overdue && _jsx(StatusBadge, { text: t('notOverdue'), tone: "danger" })] }, "s"), when(n.deadline, lang), _jsx(Link, { className: "btn small", to: paths.record('surveillanceNotifications', n.notificationId), children: t('openRecord') }, n.notificationId)]), paged: true })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] }) }));
}
export function NotificationsRecord({ id }) {
    const { t, lang, can } = useSession();
    const n = useLoad(() => api('GET', `${S}/notifications/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [current, setCurrent] = useState(null);
    const [route, setRoute] = useState('FACILITY');
    const [receipt, setReceipt] = useState('');
    const [reason, setReason] = useState('NO_RECEIPT');
    const v = current ?? n.data;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${S}/notifications/${encodeURIComponent(id ?? '')}/${path}`, body)); if (r)
        setCurrent(r); };
    return (_jsxs(Page, { areaKey: "surveillanceNotifications", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceNotifications') }), recordLabel: v?.recipientRef, children: [_jsx(Async, { load: n, children: () => null }), v && (_jsxs(Section, { title: v.recipientRef, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsxs("dd", { children: [_jsx(Badge, { state: v.state }), " ", v.overdue && _jsx(StatusBadge, { text: t('notOverdue'), tone: "danger" })] }), _jsx("dt", { children: t('notDeadline') }), _jsx("dd", { children: when(v.deadline, lang) }), _jsx("dt", { children: t('polLegal') }), _jsx("dd", { children: v.legalBasis }), _jsx("dt", { children: t('notRoute') }), _jsx("dd", { children: v.route ? label(STATE_LABELS, v.route, lang) : '—' }), _jsx("dt", { children: t('notReceipt') }), _jsx("dd", { children: v.receiptRef ?? t('notNoReceipt') })] }), _jsx("p", { children: _jsx(Link, { className: "btn small", to: paths.record('surveillanceCases', v.signalId), children: t('sigOpen') }) }), v.state === 'SENT' && !v.receiptRef && _jsx(Notice, { kind: "info", role: "status", children: t('notSentNotDone') }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [v.state === 'DRAFT' && can('surveillance.notifications.send') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('notRoute'), children: (fid) => _jsx("select", { id: fid, value: route, onChange: (e) => setRoute(e.target.value), children: ['FACILITY', 'OHN'].map((r) => _jsx("option", { value: r, children: label(STATE_LABELS, r, lang) }, r)) }) }), _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('dispatch', { route }), children: t('notSend') })] }), ['SENT', 'ESCALATED'].includes(v.state) && can('surveillance.notifications.receipt') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('notReceipt'), children: (fid) => _jsx("input", { id: fid, value: receipt, onChange: (e) => setReceipt(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsx("button", { className: "btn small", disabled: step.busy || !receipt, onClick: () => run('receipt', { receiptRef: receipt }), children: t('notRecordReceipt') })] }), v.state === 'SENT' && v.overdue && can('surveillance.notifications.receipt') && _jsxs(_Fragment, { children: [_jsx(Field, { label: t('sigReason'), children: (fid) => _jsx("input", { id: fid, value: reason, onChange: (e) => setReason(e.target.value), pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx("button", { className: "btn small", disabled: step.busy || !reason, onClick: () => run('escalation', { reasonCode: reason }), children: t('notEscalate') })] })] }), step.status] }))] }));
}
export function NotificationsReports() {
    const { t } = useSession();
    const report = useLoad(() => api('GET', `${S}/report`));
    return (_jsxs(Page, { areaKey: "surveillanceNotifications", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceNotifications') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: report, children: (r) => (_jsx(Section, { title: t('repNotifications'), children: _jsx(Counts, { title: t('repNotifications'), keys: [
                            { label: t('repOnTime'), value: r.notificationsAcknowledgedOnTime }, { label: t('repAwaiting'), value: r.notificationsAwaitingReceipt },
                            { label: t('repOverdue'), value: r.notificationsOverdue }, { label: t('repEscalated'), value: r.notificationsEscalated }
                        ] }) })) })] }));
}
// ---------------------------------------------------------------- episode register and detail
/** Episode views need a tenant-wide surveillance grant. A facility-scoped reader is refused (403): hide the section rather than show an error. */
const DENIED = 'DENIED';
const tenantWideOnly = (p) => p.catch((e) => { if (e instanceof ApiError && e.status === 403)
    return DENIED; throw e; });
/** Filters an episode list by current classification and a free-text match on condition or person link. */
export function filterEpisodes(rows, cls, search) {
    const q = search.trim().toLowerCase();
    return rows.filter((e) => (!cls || (cls === 'NONE' ? !e.effectiveClassification : e.effectiveClassification === cls))
        && (!q || e.conditionCode.toLowerCase().includes(q) || e.patientLink.toLowerCase().includes(q)));
}
function EpisodeRegister() {
    const { t, lang } = useSession();
    const list = usePagedList(`${S}/episodes`);
    const [cls, setCls] = useState('');
    const [search, setSearch] = useState('');
    if (list.denied)
        return null; // facility-scoped readers do not see the tenant-wide register
    return (_jsxs(Section, { title: t('epRegister'), children: [_jsxs(FilterBar, { children: [_jsx(Field, { label: t('epFilterClass'), children: (id) => (_jsxs("select", { id: id, value: cls, onChange: (e) => setCls(e.target.value), children: [_jsx("option", { value: "", children: t('epAll') }), CLASSES.map((c) => _jsx("option", { value: c, children: label(STATE_LABELS, c, lang) }, c)), _jsx("option", { value: "NONE", children: t('repNoData') })] })) }), _jsx(Field, { label: t('epFilterSearch'), children: (id) => _jsx("input", { id: id, type: "search", value: search, onChange: (e) => setSearch(e.target.value), maxLength: 200 }) })] }), _jsx(Async, { load: list, children: (rows) => {
                    const shown = filterEpisodes(rows, cls, search);
                    return shown.length === 0 ? _jsx("p", { className: "muted", children: t('epNoMatch') }) : (_jsx(Table, { paged: true, caption: t('epRegister'), head: [t('epCondition'), t('epPatient'), t('epSignals'), t('epEffective'), t('actions')], numeric: [2], rows: shown.map((e) => [e.conditionCode, e.patientLink, String((e.signalIds ?? []).length), _jsxs("span", { children: [e.effectiveClassification ? label(STATE_LABELS, e.effectiveClassification, lang) : t('repNoData'), e.correctedClassification ? ` (${t('epCorrected')})` : ''] }, "c"), _jsx(Link, { className: "btn small", to: episodePath(e.episodeId), children: t('epOpen') }, e.episodeId)]) }));
                } }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] }));
}
function EpisodeDetail({ id }) {
    const { t, lang } = useSession();
    const ep = useLoad(() => api('GET', `${S}/episodes/${encodeURIComponent(id)}`).catch((e) => {
        if (e instanceof ApiError && (e.status === 403 || e.status === 404))
            return DENIED;
        throw e;
    }), [id]);
    return (_jsx(Async, { load: ep, children: (e) => e === DENIED ? null : (_jsxs(Section, { title: `${t('epTitle')} · ${e.conditionCode}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('epCondition') }), _jsxs("dd", { children: [e.conditionCode, e.codeSystem ? ` (${e.codeSystem} ${e.codeVersion ?? ''})` : ''] }), _jsx("dt", { children: t('epPatient') }), _jsx("dd", { children: e.patientLink }), _jsx("dt", { children: t('epDerived') }), _jsx("dd", { children: e.derivedClassification ? label(STATE_LABELS, e.derivedClassification, lang) : '—' }), _jsx("dt", { children: t('epEffective') }), _jsxs("dd", { children: [e.effectiveClassification ? label(STATE_LABELS, e.effectiveClassification, lang) : t('repNoData'), e.correctedClassification ? ` (${t('epCorrected')})` : ''] }), _jsx("dt", { children: t('epStart') }), _jsx("dd", { children: e.episodeStart ?? t('repNoData') }), _jsx("dt", { children: t('epRuleVersions') }), _jsx("dd", { children: e.ruleVersions?.length ? e.ruleVersions.join(', ') : t('repNoData') }), e.correctionReason && _jsxs(_Fragment, { children: [_jsx("dt", { children: t('epCorrectionReason') }), _jsx("dd", { children: e.correctionReason })] })] }), _jsx(Table, { caption: t('epSignalList'), head: [t('epSignalList'), t('actions')], rows: (e.signalIds ?? []).map((s, i) => [`${i + 1}`, _jsx(Link, { className: "btn small", to: paths.record('surveillanceCases', s), children: t('sigOpen') }, s)]) })] })) }));
}
function EvidenceHistory({ episodeId }) {
    const { t, lang } = useSession();
    const hist = useLoad(() => api('GET', `/episodes/${encodeURIComponent(episodeId)}`).catch((e) => {
        if (e instanceof ApiError && e.status === 404)
            return [];
        throw e;
    }), [episodeId]);
    return (_jsxs(Section, { title: t('evTitle'), children: [_jsx("p", { className: "muted", children: t('evHelp') }), _jsx(Async, { load: hist, children: (raw) => {
                    const rows = Array.isArray(raw) ? raw : [];
                    return rows.length === 0 ? _jsx("p", { className: "muted", children: t('evNone') }) : (_jsx(Table, { caption: t('evTitle'), head: [t('evRevision'), t('epCondition'), t('evClassification'), t('evRetracted'), t('evActor')], numeric: [0], rows: rows.map((r) => [String(r.command.revision), `${r.command.diseaseCode} (${r.command.codeSystem} ${r.command.codeVersion})`,
                            label(STATE_LABELS, r.command.recordedClassification, lang), r.command.retracted ? t('evRetracted') : '—', r.actor]) }));
                } })] }));
}
function EvidenceSnapshotSection() {
    const { t } = useSession();
    const snap = useLoad(() => api('GET', '/snapshot'));
    return (_jsxs(Section, { title: t('evSnapshot'), children: [_jsx("p", { className: "muted", children: t('evHelp') }), _jsx(Async, { load: snap, children: (s) => (_jsxs(_Fragment, { children: [_jsxs("p", { children: [t('evStatus'), ": ", _jsx(StatusBadge, { text: s.evidenceStatus, tone: s.evidenceStatus === 'VALID' ? 'success' : 'warning' })] }), _jsx(Table, { caption: t('evSnapshot'), head: [t('epCondition'), t('evCases'), t('evConfirmed')], numeric: [1, 2], rows: (s.counts ?? []).map((c) => [`${c.diseaseCode} (${c.codeSystem} ${c.codeVersion})`, String(c.recordedCases), String(c.recordedConfirmedClassifications)]) })] })) })] }));
}
// ---------------------------------------------------------------- overview
export function OverviewWorkspace() {
    const { t, lang, can } = useSession();
    const nav = useNavigate();
    const report = useLoad(() => api('GET', `${S}/report`));
    const episodes = useLoad(() => tenantWideOnly(api('GET', `${S}/episode-report`)));
    const [ref, setRef] = useState('');
    const valid = /^[0-9a-fA-F-]{36}$/.test(ref.trim());
    return (_jsxs(Page, { areaKey: "surveillanceOverview", kind: "workspace", title: t('nav.surveillanceOverview'), description: t('desc.surveillanceOverview'), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: report, children: (r) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('ovSignals'), children: [_jsx(Counts, { title: t('ovSignals'), keys: [{ label: t('repPending'), value: r.signalsPendingClassification }, { label: t('repQuarantined'), value: r.quarantined },
                                        { label: t('repClassified'), value: r.classified }, { label: t('repLatency'), value: r.averageIngestionLatencyMinutes ?? t('repNoData') }] }), can('surveillance.cases.read') && _jsx("p", { children: _jsx(Link, { className: "btn small", to: paths.area('surveillanceCases'), children: t('ovGoCases') }) })] }), _jsxs(Section, { title: t('ovNotifications'), children: [_jsx(Counts, { title: t('ovNotifications'), keys: [{ label: t('repAwaiting'), value: r.notificationsAwaitingReceipt }, { label: t('repOverdue'), value: r.notificationsOverdue }, { label: t('repEscalated'), value: r.notificationsEscalated }] }), can('surveillance.notifications.read') && _jsx("p", { children: _jsx(Link, { className: "btn small", to: paths.area('surveillanceNotifications'), children: t('ovGoNotifications') }) })] })] })) }), _jsx(Async, { load: episodes, children: (r) => r !== DENIED && (_jsx(Section, { title: t('ovEpisodes'), children: _jsx(Counts, { title: t('ovEpisodes'), keys: [...Object.entries(r.episodesByEffectiveClassification ?? {}).map(([k, v]) => ({ label: label(STATE_LABELS, k, lang), value: v })),
                            { label: t('epNoActive'), value: r.episodesWithoutActiveSignals }, { label: t('epCorrected'), value: r.corrected }] }) })) }), _jsx(EpisodeRegister, {}), _jsx(Section, { title: t('evLookup'), children: _jsxs(FilterBar, { onSubmit: (e) => { e.preventDefault(); if (valid)
                        nav(paths.record('surveillanceOverview', ref.trim().toLowerCase())); }, children: [_jsx(Field, { label: t('evEpisodeId'), children: (id) => _jsx("input", { id: id, value: ref, onChange: (e) => setRef(e.target.value), pattern: "[0-9a-fA-F\\-]{36}" }) }), _jsx("button", { className: "btn small", type: "submit", disabled: !valid, children: t('evOpen') })] }) })] }));
}
export function OverviewRecord({ id }) {
    const { t } = useSession();
    return (_jsxs(Page, { areaKey: "surveillanceOverview", kind: "record", title: t('recordTitle', { area: t('nav.surveillanceOverview') }), recordLabel: id?.slice(0, 8), children: [_jsx(EpisodeDetail, { id: id ?? '' }), _jsx(EvidenceHistory, { episodeId: id ?? '' })] }));
}
export function OverviewReports() {
    const { t } = useSession();
    const report = useLoad(() => api('GET', `${S}/report`));
    return (_jsxs(Page, { areaKey: "surveillanceOverview", kind: "reports", title: t('reportsTitle', { area: t('nav.surveillanceOverview') }), children: [_jsx("p", { className: "muted", children: t('sourceNote') }), _jsx(Async, { load: report, children: (r) => (_jsx(Section, { title: t('repSignals'), children: _jsx(Counts, { title: t('repSignals'), keys: [{ label: t('repPending'), value: r.signalsPendingClassification }, { label: t('repQuarantined'), value: r.quarantined },
                            { label: t('repClassified'), value: r.classified }, { label: t('repLatency'), value: r.averageIngestionLatencyMinutes ?? t('repNoData') }] }) })) }), _jsx(EvidenceSnapshotSection, {})] }));
}
