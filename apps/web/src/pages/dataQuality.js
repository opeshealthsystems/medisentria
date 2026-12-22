import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Section, StatusBadge, Table, useAction, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const Q = '/reports/data-quality';
const sTone = (s) => (s === 'RESOLVED' ? 'success' : s === 'CORRECTED' ? 'info' : s === 'REOPENED' ? 'danger' : 'warning');
function State({ s }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`dqs.${s}`), tone: sTone(s) }); }
export function QualityWorkspace() {
    const { t, can } = useSession();
    const list = usePagedList(`${Q}/issues`);
    const detect = useAction();
    const [found, setFound] = useState(null);
    const run = async () => { const r = await detect.run(() => api('POST', `${Q}/detections`, {})); if (r) {
        setFound(t('dqFound', { n: String(r.newIssues), k: String(r.alreadyKnown) }));
        list.reload();
    } };
    return (_jsxs(Page, { areaKey: "reportsDataQuality", kind: "workspace", title: t('nav.reportsDataQuality'), description: t('desc.reportsDataQuality'), children: [_jsx(Notice, { kind: "info", role: "note", children: t('dqNote') }), can('reports.data-quality.detect') && (_jsxs(Section, { title: t('dqDetect'), children: [_jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn", disabled: detect.busy, onClick: run, children: t('dqDetectDo') }) }), found && _jsx("p", { role: "status", children: found }), detect.status] })), _jsxs(Section, { title: t('dqIssues'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('dqNone') }) : (_jsx(Table, { paged: true, caption: t('dqIssues'), head: [t('dqRule'), t('dqSeverity'), t('dqObserved'), t('status'), t('actions')], rows: rows.map((i) => [t(`dqr.${i.ruleCode}`), t(`dqv.${i.severity}`), i.observed, _jsx(State, { s: i.state }, "s"), _jsx(Link, { className: "btn small", to: paths.record('reportsDataQuality', i.issueId), children: t('openRecord') }, i.issueId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
export function QualityRecordPage({ id }) {
    const { t, lang, can } = useSession();
    const iss = useLoad(() => api('GET', `${Q}/issues/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [text, setText] = useState('');
    const v = cur ?? iss.data;
    const base = `${Q}/issues/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "reportsDataQuality", kind: "record", title: t('recordTitle', { area: t('nav.reportsDataQuality') }), recordLabel: v ? t(`dqr.${v.ruleCode}`) : undefined, children: [_jsx(Async, { load: iss, children: () => null }), v && (_jsxs(Section, { title: t(`dqr.${v.ruleCode}`), children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(State, { s: v.state }) }), _jsx("dt", { children: t('dqSeverity') }), _jsx("dd", { children: t(`dqv.${v.severity}`) }), _jsx("dt", { children: t('dqObserved') }), _jsx("dd", { children: v.observed }), _jsx("dt", { children: t('dqOwner') }), _jsx("dd", { children: v.owner ?? '—' }), _jsx("dt", { children: t('dqCorrection') }), _jsx("dd", { children: v.correctionRef ?? '—' }), _jsx("dt", { children: t('dqDetected') }), _jsx("dd", { children: when(v.createdAt, lang) })] }), _jsx("p", { className: "muted", children: t('dqSourceNote') }), _jsx(Field, { label: t('dqInput'), children: (fid) => _jsx("input", { id: fid, value: text, onChange: (e) => setText(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), _jsxs("div", { className: "row-actions", "aria-live": "polite", children: [['OPEN', 'ASSIGNED', 'REOPENED'].includes(v.state) && can('reports.data-quality.detect') && _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('assignment', { owner: text }), children: t('dqAssign') }), v.state === 'ASSIGNED' && can('reports.data-quality.correct') && _jsx("button", { className: "btn small", disabled: !text || step.busy, onClick: () => run('correction', { correctionRef: text }), children: t('dqReportFix') }), v.state === 'CORRECTED' && can('reports.data-quality.detect') && (_jsxs(_Fragment, { children: [_jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('verification', { accept: true }), children: t('dqVerify') }), _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('verification', { accept: false }), children: t('dqReopen') })] }))] }), step.status] }))] }));
}
export function QualityReports() {
    const { t } = useSession();
    const r = useLoad(() => api('GET', `${Q}/report`));
    return (_jsx(Page, { areaKey: "reportsDataQuality", kind: "reports", title: t('reportsTitle', { area: t('nav.reportsDataQuality') }), children: _jsx(Async, { load: r, children: (x) => (_jsxs(_Fragment, { children: [_jsxs(Section, { title: t('dqUnresolved'), children: [Object.keys(x.unresolvedByRule ?? {}).length === 0 ? _jsx("p", { className: "muted", children: t('dqNone') }) : (_jsx(Table, { caption: t('dqUnresolved'), head: [t('dqRule'), t('sumCount')], numeric: [1], rows: Object.entries(x.unresolvedByRule ?? {}).map(([k, n]) => [t(`dqr.${k}`), String(n)]) })), _jsx(Table, { caption: t('dqBySeverity'), head: [t('dqSeverity'), t('sumCount')], numeric: [1], rows: Object.entries(x.unresolvedBySeverity ?? {}).map(([k, n]) => [t(`dqv.${k}`), String(n)]) }), _jsxs("p", { children: [t('dqResolved'), ": ", x.resolved] })] }), _jsx(Section, { title: t('dqTrend'), children: _jsx(Table, { caption: t('dqTrend'), head: [t('perfPeriod'), t('sumCount')], numeric: [1], rows: Object.entries(x.detectedByMonth ?? {}).map(([k, n]) => [k, String(n)]) }) })] })) }) }));
}
