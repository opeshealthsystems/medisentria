import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import './pageWidgets.css';
import { useState } from 'react';
import { ArrowRight } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';
const D = '/dashboard';
const fTone = (f) => (f === 'FRESH' ? 'success' : f === 'STALE' ? 'warning' : 'danger');
function Fresh({ f }) { const { t } = useSession(); return _jsx(StatusBadge, { text: t(`dashf.${f}`), tone: fTone(f) }); }
function FigureCell({ f }) {
    const { t } = useSession();
    if (f.status === 'OK')
        return _jsx(_Fragment, { children: String(f.value) });
    return _jsx("span", { className: "muted", children: t(`dashs.${f.status}`) }); // never a zero for something missing or withheld
}
function Feeds({ feeds }) {
    const { t, lang } = useSession();
    return (_jsx(Table, { caption: t('dashFeeds'), head: [t('dashSource'), t('dashLast'), t('dashFreshness')], rows: feeds.map((f) => [t(`dashsrc.${f.source}`), f.lastReceived ? when(f.lastReceived, lang) : t('dashNever'), _jsx(Fresh, { f: f.freshness }, "f")]) }));
}
function Figures({ figures }) {
    const { t } = useSession();
    return (_jsx(Table, { caption: t('dashFigures'), head: [t('dashFigure'), t('dashValue'), t('dashSource'), t('dashFreshness')], rows: figures.map((f) => [t(`gri.${f.key}`), _jsx(FigureCell, { f: f }, "v"), t(`dashsrc.${f.source}`), _jsx(Fresh, { f: f.freshness }, "f")]) }));
}
/** What every aggregate on this page covers: scope, period, freshness and completeness (missing is never shown as zero). */
function MetaStrip({ d }) {
    const { t, lang } = useSession();
    const allFresh = (d.feeds ?? []).every((f) => f.freshness === 'FRESH');
    return (_jsxs("dl", { className: "meta-strip", "aria-label": t('dashMetaScope'), children: [_jsxs("div", { children: [_jsx("dt", { children: t('dashMetaScope') }), _jsx("dd", { children: t('dashMetaScopeValue', { n: String(d.smallCellThreshold) }) })] }), _jsxs("div", { children: [_jsx("dt", { children: t('dashMetaPeriod') }), _jsxs("dd", { children: [t('dashMetaPeriodValue'), " \u00B7 ", when(d.generatedAt, lang)] })] }), _jsxs("div", { children: [_jsx("dt", { children: t('dashMetaFresh') }), _jsx("dd", { children: allFresh ? t('dashMetaFreshAll') : t('dashMetaFreshSome') })] }), _jsxs("div", { children: [_jsx("dt", { children: t('dashMetaComplete') }), _jsx("dd", { children: t('dashMetaCompleteValue') })] })] }));
}
export function DashboardWorkspace() {
    const { t, lang, can } = useSession();
    const d = useLoad(() => api('GET', `${D}/figures`));
    return (_jsx(Page, { areaKey: "dashboard", kind: "workspace", title: t('nav.dashboard'), description: t('desc.dashboard'), children: _jsx(Async, { load: d, children: (x) => (_jsxs(_Fragment, { children: [_jsx(MetaStrip, { d: x }), _jsx(Notice, { kind: "info", role: "note", children: t('dashAggregateNote', { n: String(x.smallCellThreshold) }) }), (x.feeds ?? []).some((f) => f.freshness !== 'FRESH') && _jsx(Notice, { kind: "warning", role: "status", children: t('dashStaleWarning') }), _jsxs(Section, { title: t('dashFigures'), children: [_jsx(Figures, { figures: x.figures ?? [] }), _jsx("p", { className: "muted", children: t('dashAsOf', { when: when(x.generatedAt, lang) }) })] }), _jsx(Section, { title: t('dashFeeds'), children: _jsx(Feeds, { feeds: x.feeds ?? [] }) }), _jsx(Section, { title: t('dashQueues'), children: can('dashboard.snapshot.generate') || can('reports.facility-performance.read') || can('surveillance.notifications.read') ? _jsxs("ul", { className: "queue-list", children: [can('dashboard.snapshot.generate') && _jsx("li", { children: _jsxs(Link, { to: paths.area('dashboard') + '/reports', children: [t('dashQueueSnapshots'), _jsx(ArrowRight, { size: 16, "aria-hidden": "true", focusable: "false" })] }) }), can('reports.facility-performance.read') && _jsx("li", { children: _jsxs(Link, { to: paths.area('reportsFacilityPerformance'), children: [t('dashQueuePerformance'), _jsx(ArrowRight, { size: 16, "aria-hidden": "true", focusable: "false" })] }) }), can('surveillance.notifications.read') && _jsx("li", { children: _jsxs(Link, { to: paths.area('surveillanceNotifications'), children: [t('dashQueueNotifications'), _jsx(ArrowRight, { size: 16, "aria-hidden": "true", focusable: "false" })] }) })] }) : _jsx("p", { className: "muted", children: t('nothingWaiting') }) })] })) }) }));
}
export function DashboardRecordPage({ id }) {
    const { t, can } = useSession();
    const s = useLoad(() => api('GET', `${D}/snapshots/${encodeURIComponent(id ?? '')}`), [id]);
    const step = useAction();
    const [cur, setCur] = useState(null);
    const [approval, setApproval] = useState('');
    const [ack, setAck] = useState(false);
    const v = cur ?? s.data;
    const base = `${D}/snapshots/${encodeURIComponent(id ?? '')}`;
    const run = async (path, body) => { const r = await step.run(() => api('POST', `${base}/${path}`, body)); if (r)
        setCur(r); };
    return (_jsxs(Page, { areaKey: "dashboard", kind: "record", title: t('recordTitle', { area: t('nav.dashboard') }), recordLabel: v ? `${v.definitionVersion} · ${v.recipientRef}` : undefined, children: [_jsx(Async, { load: s, children: () => null }), v && (_jsxs(_Fragment, { children: [_jsxs(Section, { title: `${v.definitionVersion} · ${v.recipientRef}`, children: [_jsxs("dl", { className: "facts", children: [_jsx("dt", { children: t('status') }), _jsx("dd", { children: _jsx(StatusBadge, { text: t(`dashst.${v.state}`), tone: v.state === 'APPROVED' ? 'success' : v.state === 'REJECTED' ? 'danger' : 'info' }) }), _jsx("dt", { children: t('dashThreshold') }), _jsx("dd", { children: v.smallCellThreshold }), _jsx("dt", { children: t('dashExports') }), _jsx("dd", { children: v.exports })] }), v.hasStaleOrSilentFeed && _jsx(Notice, { kind: "warning", role: "status", children: t('dashStaleWarning') }), v.state === 'DRAFT' && can('dashboard.snapshot.review') && (_jsxs("div", { className: "row-actions", children: [_jsx(Field, { label: t('grantApproval'), children: (fid) => _jsx("input", { id: fid, value: approval, onChange: (e) => setApproval(e.target.value), pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) }), v.hasStaleOrSilentFeed && _jsxs("label", { children: [_jsx("input", { type: "checkbox", checked: ack, onChange: (e) => setAck(e.target.checked) }), " ", t('dashAcknowledge')] }), _jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: () => run('decision', { decision: 'APPROVE', approvalRef: approval, acknowledgeLimits: ack }), children: t('approve') }), _jsx("button", { className: "btn small", disabled: !approval || step.busy, onClick: () => run('decision', { decision: 'REJECT', approvalRef: approval, acknowledgeLimits: false }), children: t('reject') })] })), v.state === 'APPROVED' && can('dashboard.snapshot.export') && _jsx("div", { className: "row-actions", children: _jsx("button", { className: "btn small", disabled: step.busy, onClick: () => run('export', {}), children: t('dashExportDo') }) }), step.status] }), _jsx(Section, { title: t('dashFigures'), children: _jsx(Figures, { figures: v.figures ?? [] }) }), _jsx(Section, { title: t('dashFeeds'), children: _jsx(Feeds, { feeds: v.feeds ?? [] }) }), _jsx("p", { className: "muted", children: t('dashSnapshotNote') })] }))] }));
}
export function DashboardReports() {
    const { t, can } = useSession();
    const nav = useNavigate();
    const list = usePagedList(`${D}/snapshots`);
    const gen = useAction();
    const key = useRequestKey();
    const [f, setF] = useState({ definitionVersion: 'v1', recipientRef: '' });
    const submit = async () => {
        const snapshotId = key.forContent(f);
        const v = await gen.run(() => api('POST', `${D}/snapshots`, { snapshotId, ...f }));
        if (v) {
            key.done();
            nav(paths.record('dashboard', v.snapshotId));
        }
    };
    return (_jsxs(Page, { areaKey: "dashboard", kind: "reports", title: t('reportsTitle', { area: t('nav.dashboard') }), children: [can('dashboard.snapshot.generate') && (_jsxs(Section, { title: t('dashGenerate'), children: [_jsx("p", { className: "muted", children: t('dashGenerateHelp') }), _jsxs(Form, { busy: gen.busy, submitLabel: t('dashGenerateDo'), onSubmit: submit, children: [_jsx(Field, { label: t('dashDefinition'), children: (id) => _jsx("input", { id: id, value: f.definitionVersion, onChange: (e) => setF({ ...f, definitionVersion: e.target.value }), required: true, pattern: "[A-Za-z0-9][A-Za-z0-9_.\\-]{0,59}" }) }), _jsx(Field, { label: t('dashRecipient'), children: (id) => _jsx("input", { id: id, value: f.recipientRef, onChange: (e) => setF({ ...f, recipientRef: e.target.value }), required: true, pattern: "[A-Za-z0-9_.:/#\\-]{1,200}" }) })] }), gen.status] })), _jsxs(Section, { title: t('dashSnapshots'), children: [_jsx(Async, { load: list, children: (rows) => rows.length === 0 ? _jsx("p", { className: "muted", children: t('dashNone') }) : (_jsx(Table, { paged: true, caption: t('dashSnapshots'), head: [t('dashDefinition'), t('dashRecipient'), t('status'), t('dashExports'), t('actions')], rows: rows.map((r) => [r.definitionVersion, r.recipientRef, t(`dashst.${r.state}`), String(r.exports), _jsx(Link, { className: "btn small", to: paths.record('dashboard', r.snapshotId), children: t('openRecord') }, r.snapshotId)]) })) }), _jsx(Pager, { list: list, count: list.data?.length ?? 0 })] })] }));
}
