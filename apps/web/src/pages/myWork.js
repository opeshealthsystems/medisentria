import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { Activity, AlertOctagon, ArrowRight, Bell, CheckCircle2, ClipboardList, FileText, FlaskConical, Inbox, MoreHorizontal, Printer, RefreshCw, Siren, Stethoscope, Timer } from 'lucide-react';
import { api, apiAll } from '../api';
import { useLoad } from '../components/useLoad';
import { usePattern } from '../components/pattern/PatternShell';
import { Banner, ErrorLine, NotAvailable, Skeleton, StatusPill } from '../components/pattern/kit';
import { dictionaries } from '../i18n';
import { label, ROLE_LABELS } from '../labels';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
const LIST_CAP = 200; // the server returns the newest 200
const AUTO_REFRESH_MS = 60_000;
const GROUPS = ['waiting', 'review', 'setAside', 'escalated', 'done'];
const OPEN_NOTIFICATION = ['PREPARED', 'SENT', 'ESCALATED'];
/** Which queue group a signal belongs to, from its STORED state values. */
export function groupOf(s) {
    if (s.state === 'RETRACTED')
        return null;
    if (s.notificationState === 'ESCALATED')
        return 'escalated';
    if (s.state === 'CANDIDATE')
        return 'waiting';
    if (s.state === 'QUARANTINED')
        return 'setAside';
    if (s.state === 'CLASSIFIED')
        return s.notificationState && OPEN_NOTIFICATION.includes(s.notificationState) ? 'review' : 'done';
    return null;
}
/** Pill tone from the stored state values (never from the word on screen). */
export function toneOfSignal(s, overdue) {
    if (overdue || s.notificationState === 'ESCALATED')
        return 'danger';
    if (s.state === 'CANDIDATE' || s.state === 'QUARANTINED')
        return 'warning';
    if (s.state === 'CLASSIFIED')
        return s.notificationState && OPEN_NOTIFICATION.includes(s.notificationState) ? 'info' : 'success';
    return 'neutral';
}
const dict = (lang, key, fallback) => (dictionaries[lang][key] ?? fallback);
const chipKey = (g) => `mwChip${g[0].toUpperCase()}${g.slice(1)}`;
function Figure({ value, loading, error, na }) {
    if (error)
        return _jsx(NotAvailable, { children: na });
    if (loading || value === undefined)
        return _jsx(Skeleton, { w: 64, h: 32 });
    return _jsx(_Fragment, { children: value });
}
export function MyWork() {
    const { t, lang, subject, roles, can, capabilities } = useSession();
    const { notifications } = usePattern();
    const canOverview = can('surveillance.overview.read');
    const canCases = can('surveillance.cases.read');
    const canNotif = can('surveillance.notifications.read');
    const canLab = can('surveillance.laboratory.read');
    const canOutbreaks = can('surveillance.outbreaks.read');
    const report = useLoad(() => (canOverview ? api('GET', '/surveillance/report') : Promise.resolve(null)), [canOverview]);
    const signals = useLoad(() => (canCases ? api('GET', '/surveillance/signals') : Promise.resolve(null)), [canCases]);
    const lab = useLoad(() => (canLab ? apiAll('/surveillance/laboratory/results') : Promise.resolve(null)), [canLab]);
    const outbreaks = useLoad(() => (canOutbreaks ? apiAll('/surveillance/outbreaks/incidents') : Promise.resolve(null)), [canOutbreaks]);
    const [group, setGroup] = useState('waiting');
    const [menu, setMenu] = useState(null);
    const [updated, setUpdated] = useState(null);
    const [busy, setBusy] = useState(false);
    const chipRefs = useRef([]);
    // Without the report's overdue figure, the alert is counted from the list itself, so every page is read, not only the one the shell holds.
    const countFromList = canNotif && notifications.more && (!canOverview || !!report.error);
    const whole = useLoad(() => (countFromList ? apiAll('/surveillance/notifications') : Promise.resolve(null)), [countFromList, notifications.data]);
    const notes = whole.data ?? notifications.data;
    const partialNotes = notifications.more && !whole.data;
    useEffect(() => { document.title = `${t('nav.myWork')} · ${t('appName')}`; }, [t]);
    // Refresh re-runs every load; a response that arrives after a newer request is ignored by useLoad, so nothing stale is shown.
    const refreshAll = useCallback(() => { setBusy(true); report.reload(); signals.reload(); lab.reload(); outbreaks.reload(); notifications.reload(); }, [report, signals, lab, outbreaks, notifications]);
    const refreshRef = useRef(refreshAll);
    refreshRef.current = refreshAll;
    useEffect(() => {
        const id = window.setInterval(() => { if (!document.hidden)
            refreshRef.current(); }, AUTO_REFRESH_MS);
        return () => window.clearInterval(id);
    }, []);
    // "Updated" is when fresh data last arrived from the server, never the page-load time.
    useEffect(() => { if (report.data || signals.data || notifications.data) {
        setUpdated(new Date());
        setBusy(false);
    } }, [report.data, signals.data, notifications.data]);
    useEffect(() => { if (report.error || signals.error)
        setBusy(false); }, [report.error, signals.error]);
    const overdueBySignal = useMemo(() => new Map((notes ?? []).filter((n) => n.overdue).map((n) => [n.signalId, n])), [notes]);
    const notificationOf = useMemo(() => new Map((notes ?? []).map((n) => [n.signalId, n])), [notes]);
    const sorted = useMemo(() => [...(signals.data ?? [])].sort((a, b) => Date.parse(b.ingestedAt) - Date.parse(a.ingestedAt)), [signals.data]);
    const counts = useMemo(() => { const c = { waiting: 0, review: 0, setAside: 0, escalated: 0, done: 0 }; for (const s of sorted) {
        const g = groupOf(s);
        if (g)
            c[g]++;
    } return c; }, [sorted]);
    const rows = sorted.filter((s) => groupOf(s) === group);
    const nextWaiting = sorted.filter((s) => groupOf(s) === 'waiting').sort((a, b) => Date.parse(a.eventTime) - Date.parse(b.eventTime))[0];
    const r = report.data;
    const overdue = r?.notificationsOverdue ?? (notes ?? []).filter((n) => n.overdue).length;
    const labUnlinked = lab.data ? lab.data.filter((x) => x.effective && !x.episodeId).length : undefined;
    const openOutbreaks = outbreaks.data ? outbreaks.data.filter((i) => i.status !== 'CLOSED' && i.status !== 'RULED_OUT').length : undefined;
    const partial = [canOverview && report.error, canCases && signals.error, canNotif && notifications.error, canLab && lab.error, canOutbreaks && outbreaks.error].some(Boolean);
    const NA = t('mwNA');
    const time = updated ? updated.toLocaleTimeString(lang, { hour: '2-digit', minute: '2-digit' }) : null;
    const roleText = roles.length ? roles.map((x) => label(ROLE_LABELS, x, lang)).join(', ') : t('noRoles');
    const dateText = new Date().toLocaleDateString(lang, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
    const canReports = allowed(area('surveillanceCases'), 'reports', capabilities);
    const ok = (key) => allowed(area(key), 'workspace', capabilities);
    const toNotif = ok('surveillanceNotifications') ? paths.area('surveillanceNotifications') : undefined;
    const toCases = ok('surveillanceCases') ? paths.area('surveillanceCases') : undefined;
    const ic = (n) => n;
    const si = { size: 20, 'aria-hidden': true, focusable: false };
    const kpis = [];
    const fig = (v, l) => _jsx(Figure, { value: v, loading: l.loading, error: !!l.error, na: NA });
    if (canOverview) {
        kpis.push({ key: 'waiting', icon: ic(_jsx(Inbox, { ...si })), tone: 'warning', label: t('mwKpiWaiting'), value: fig(r?.signalsPendingClassification, report), to: toCases });
        kpis.push({ key: 'overdue', icon: ic(_jsx(AlertOctagon, { ...si })), tone: 'danger', label: t('mwKpiOverdue'), value: fig(r?.notificationsOverdue, report), to: toNotif });
        kpis.push({ key: 'awaiting', icon: ic(_jsx(Bell, { ...si })), tone: 'info', label: t('mwKpiAwaiting'), value: fig(r?.notificationsAwaitingReceipt, report), to: toNotif });
        kpis.push({ key: 'ontime', icon: ic(_jsx(CheckCircle2, { ...si })), tone: 'success', label: t('mwKpiOnTime'), value: fig(r?.notificationsAcknowledgedOnTime, report), to: toNotif });
        kpis.push({ key: 'aside', icon: ic(_jsx(Timer, { ...si })), tone: 'warning', label: t('mwKpiSetAside'), value: fig(r?.quarantined, report), to: toCases });
    }
    if (canOutbreaks)
        kpis.push({ key: 'outbreaks', icon: ic(_jsx(Siren, { ...si })), tone: 'info', label: t('mwKpiOutbreaks'), value: fig(openOutbreaks, outbreaks), to: ok('surveillanceOutbreaks') ? paths.area('surveillanceOutbreaks') : undefined });
    if (canLab)
        kpis.push({ key: 'lab', icon: ic(_jsx(FlaskConical, { ...si })), tone: 'neutral', label: t('mwKpiLab'), value: fig(labUnlinked, lab), to: ok('surveillanceLaboratory') ? paths.area('surveillanceLaboratory') : undefined });
    const attention = [];
    if (r) {
        if (r.notificationsOverdue > 0)
            attention.push({ key: 'o', tone: 'danger', label: t('mwAttOverdue'), n: r.notificationsOverdue, to: toNotif });
        if (r.notificationsEscalated > 0)
            attention.push({ key: 'e', tone: 'danger', label: t('mwAttEscalated'), n: r.notificationsEscalated, to: toNotif });
        if (r.quarantined > 0)
            attention.push({ key: 'q', tone: 'warning', label: t('mwAttSetAside'), n: r.quarantined, to: toCases });
    }
    if (labUnlinked && labUnlinked > 0)
        attention.push({ key: 'l', tone: 'warning', label: t('mwAttLab'), n: labUnlinked, to: ok('surveillanceLaboratory') ? paths.area('surveillanceLaboratory') : undefined });
    const onChipKey = (e, i) => {
        const d = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
        if (!d)
            return;
        e.preventDefault();
        const n = (i + d + GROUPS.length) % GROUPS.length;
        setGroup(GROUPS[n]);
        chipRefs.current[n]?.focus();
    };
    const pillText = (s, isOverdue) => {
        if (isOverdue)
            return t('mwNt.OVERDUE');
        if (s.notificationState === 'ESCALATED')
            return t('mwNt.ESCALATED');
        if (s.state === 'CLASSIFIED' && s.notificationState)
            return dict(lang, `mwNt.${s.notificationState}`, s.notificationState);
        return dict(lang, `mwSt.${s.state}`, s.state);
    };
    const action = (s) => (s.state === 'CANDIDATE' ? t('mwActClassify') : s.state === 'QUARANTINED' ? t('mwActReview') : t('mwActOpen'));
    return (_jsxs("div", { className: "mw", children: [_jsxs("header", { className: "mw-head", children: [_jsxs("div", { children: [_jsx("h1", { id: "page-title", tabIndex: -1, className: "mc-h1", children: t('nav.myWork') }), _jsx("p", { className: "mc-muted mw-lead", children: t('desc.myWork') })] }), _jsxs("div", { className: "mw-tools", children: [_jsx("span", { className: "mc-small mc-muted", role: "status", children: busy ? t('mwRefreshing') : time ? `${t('mwUpdated', { time })} · ${t('mwAuto')}` : '' }), _jsxs("button", { type: "button", className: "mc-btn", onClick: refreshAll, disabled: busy, children: [_jsx(RefreshCw, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwRefresh')] }), _jsxs("button", { type: "button", className: "mc-btn", onClick: () => window.print(), children: [_jsx(Printer, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwPrint')] })] })] }), partial && _jsx(Banner, { tone: "warning", children: t('mwPartial') }), _jsxs("section", { className: "mw-hero", "aria-label": t('mwWelcome'), children: [_jsxs("div", { className: "mw-welcome", children: [_jsx("p", { className: "mc-small", children: t('mwWelcome') }), _jsx("p", { className: "mw-name", children: subject }), _jsxs("p", { className: "mc-small mc-muted", children: [roleText, " \u00B7 ", dateText] }), _jsx("p", { className: "mc-small mc-muted", children: t('mwScopeLine') })] }), canCases && (nextWaiting
                        ? _jsxs(Link, { className: "mc-btn mc-btn--navy mw-big", to: paths.record('surveillanceCases', nextWaiting.signalId), children: [_jsx(Stethoscope, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mwActionReview')] })
                        : _jsx("span", { className: "mc-btn mc-btn--navy mw-big", "aria-disabled": "true", children: signals.loading ? t('mwLoading') : t('mwActionNoSignal') })), toCases && _jsxs(Link, { className: "mc-btn mw-big", to: toCases, children: [_jsx(ClipboardList, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mwActionRegister')] }), canReports && _jsxs(Link, { className: "mc-btn mw-big", to: paths.reports('surveillanceCases'), children: [_jsx(FileText, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mwActionReport')] })] }), overdue > 0 && toNotif && (_jsxs("div", { className: "mc-alert mw-gap", role: "alert", children: [_jsx(AlertOctagon, { size: 24, "aria-hidden": "true", focusable: "false" }), _jsxs("div", { className: "mc-alert-text", children: [_jsx("strong", { children: overdue === 1 && (r || !partialNotes) ? t('mwAlertOne') : t('mwAlertMany', { n: !r && partialNotes ? `${overdue}+` : overdue }) }), " ", _jsx("span", { children: t('mwAlertBody') })] }), _jsxs(Link, { className: "mc-btn mc-btn--danger", to: toNotif, children: [t('mwAlertOpen'), _jsx(ArrowRight, { size: 16, "aria-hidden": "true", focusable: "false" })] })] })), kpis.length > 0 && (_jsxs("section", { className: "mw-gap", "aria-label": t('mwBasis'), children: [_jsx("ul", { className: "mw-kpis", children: kpis.map((k) => {
                            const body = (_jsxs(_Fragment, { children: [_jsx("span", { className: `mw-dot mw-dot--${k.tone}`, "aria-hidden": "true", children: k.icon }), k.to && _jsx(ArrowRight, { className: "mw-kpi-go", size: 16, "aria-hidden": "true", focusable: "false" }), _jsxs("span", { className: "mw-kpi-body", children: [_jsx("span", { className: "mc-small mc-muted", children: k.label }), _jsx("span", { className: "mw-num", children: k.value })] })] }));
                            return _jsx("li", { children: k.to ? _jsx(Link, { className: "mc-card mw-kpi mw-kpi--link", to: k.to, children: body }) : _jsx("div", { className: "mc-card mw-kpi", children: body }) }, k.key);
                        }) }), _jsxs("p", { className: "mc-small mc-muted mw-basis", children: [t('mwBasis'), time ? ` · ${t('mwUpdated', { time })}` : ''] })] })), _jsxs("div", { className: "mw-cols mw-gap", children: [_jsxs("section", { className: "mc-card mw-queue", "aria-labelledby": "mw-queue-h", children: [_jsxs("div", { className: "mc-card-head", children: [_jsx("h2", { id: "mw-queue-h", className: "mc-h2", children: t('mwQueue') }), toCases && _jsx(Link, { className: "mc-btn", to: toCases, children: t('mwViewAll') })] }), !canCases ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') }) : (_jsxs(_Fragment, { children: [_jsx("p", { className: "mc-small mc-muted", children: t('mwQueueHelp') }), _jsx("div", { className: "mw-chips", role: "tablist", "aria-label": t('mwChips'), children: GROUPS.map((g, i) => (_jsxs("button", { ref: (el) => { chipRefs.current[i] = el; }, type: "button", role: "tab", id: `mw-tab-${g}`, "aria-selected": group === g, "aria-controls": "mw-panel", tabIndex: group === g ? 0 : -1, className: "mw-chip", onClick: () => setGroup(g), onKeyDown: (e) => onChipKey(e, i), children: [t(chipKey(g)), " ", _jsx("span", { className: "mw-chip-n", children: signals.data ? counts[g] : NA })] }, g))) }), _jsxs("div", { id: "mw-panel", role: "tabpanel", "aria-labelledby": `mw-tab-${group}`, children: [signals.error ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: signals.reload })
                                                : signals.loading ? _jsxs("div", { className: "mw-skel-rows", "aria-busy": "true", children: [_jsx("span", { className: "sr-only", role: "status", children: t('mwLoading') }), [0, 1, 2, 3].map((i) => _jsx(Skeleton, { h: 56 }, i))] })
                                                    : rows.length === 0 ? (_jsxs("div", { className: "mc-empty", children: [_jsx(Inbox, { size: 32, "aria-hidden": "true", focusable: "false" }), _jsx("p", { children: _jsx("strong", { children: t('mwEmptyQueue') }) }), _jsx("p", { className: "mc-small", children: t('mwEmptyQueueNext') }), toCases && _jsx(Link, { className: "mc-btn mc-btn--navy", to: toCases, children: t('mwActionRegister') })] })) : (_jsxs("table", { className: "mw-table", children: [_jsx("caption", { className: "sr-only", children: t('mwCaption') }), _jsx("thead", { children: _jsxs("tr", { children: [_jsx("th", { scope: "col", children: t('mwColCondition') }), _jsx("th", { scope: "col", children: t('mwColReported') }), _jsx("th", { scope: "col", children: t('mwColSource') }), _jsx("th", { scope: "col", children: t('mwColStatus') }), _jsx("th", { scope: "col", children: t('mwColAction') })] }) }), _jsx("tbody", { children: rows.slice(0, 25).map((s) => {
                                                                    const od = overdueBySignal.has(s.signalId);
                                                                    const nt = notificationOf.get(s.signalId);
                                                                    return (_jsxs("tr", { className: od || s.notificationState === 'ESCALATED' ? 'is-urgent' : undefined, children: [_jsx("td", { "data-label": t('mwColCondition'), children: _jsx("strong", { children: s.conditionCode }) }), _jsx("td", { "data-label": t('mwColReported'), children: new Date(s.eventTime).toLocaleString(lang, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) }), _jsx("td", { "data-label": t('mwColSource'), className: "mw-mono", children: s.evidenceRef }), _jsx("td", { "data-label": t('mwColStatus'), children: _jsx(StatusPill, { tone: toneOfSignal(s, od), children: pillText(s, od) }) }), _jsx("td", { "data-label": t('mwColAction'), children: _jsxs("div", { className: "mw-act", children: [_jsx(Link, { className: "mc-btn mc-btn--navy", to: paths.record('surveillanceCases', s.signalId), children: action(s) }), _jsxs("span", { className: "mc-rel", children: [_jsxs("button", { type: "button", className: "mc-btn mw-more", "aria-haspopup": "true", "aria-expanded": menu === s.signalId, onClick: () => setMenu(menu === s.signalId ? null : s.signalId), onKeyDown: (e) => { if (e.key === 'Escape')
                                                                                                        setMenu(null); }, children: [_jsx(MoreHorizontal, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsx("span", { className: "mw-more-text", children: t('mwMore') })] }), menu === s.signalId && (_jsx("div", { className: "mc-pop mc-pop--right", role: "menu", children: _jsxs("ul", { children: [_jsx("li", { children: _jsxs(Link, { role: "menuitem", to: paths.record('surveillanceCases', s.signalId), children: [_jsx(Activity, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mwOpenRecord')] }) }), nt && toNotif && _jsx("li", { children: _jsxs(Link, { role: "menuitem", to: paths.record('surveillanceNotifications', nt.notificationId), children: [_jsx(Bell, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mwOpenNotification')] }) })] }) }))] })] }) })] }, s.signalId));
                                                                }) })] })), signals.data && signals.data.length >= LIST_CAP && _jsx("p", { className: "mc-small mc-muted", children: t('mwCutOff', { n: LIST_CAP }) })] })] }))] }), _jsxs("div", { className: "mw-side-col", children: [_jsxs("section", { className: "mc-card", "aria-labelledby": "mw-att-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "mw-att-h", className: "mc-h2", children: t('mwAttention') }) }), !canOverview ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') }) : report.error ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: report.reload })
                                        : report.loading ? _jsx(Skeleton, { h: 56 })
                                            : attention.length === 0 ? _jsxs("p", { className: "mw-ok", children: [_jsx(CheckCircle2, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mwAttNone')] }) : (_jsx("ul", { className: "mw-att", children: attention.map((a) => (_jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: a.label }), _jsx(StatusPill, { tone: a.tone, children: a.n })] }), a.to && _jsx(Link, { className: "mc-btn", to: a.to, children: t('mwOpen') })] }, a.key))) }))] }), _jsxs("section", { className: "mc-card", "aria-labelledby": "mw-rep-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "mw-rep-h", className: "mc-h2", children: t('mwReporting') }) }), _jsx("p", { children: _jsx(NotAvailable, { children: t('mwReportingNA') }) })] }), _jsxs("section", { className: "mc-card", "aria-labelledby": "mw-rec-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "mw-rec-h", className: "mc-h2", children: t('mwRecent') }) }), !canCases ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') }) : signals.error ? _jsx("p", { children: _jsx(NotAvailable, { children: NA }) }) : signals.loading ? _jsx(Skeleton, { h: 80 }) : sorted.length === 0 ? _jsx("p", { className: "mc-muted", children: t('mwRecentNone') }) : (_jsx("ol", { className: "mw-timeline", children: sorted.slice(0, 5).map((s) => (_jsxs("li", { children: [_jsx("span", { className: "mw-tl-dot", "aria-hidden": "true" }), _jsxs("div", { children: [_jsx("span", { children: t('mwRecentItem', { code: s.conditionCode }) }), _jsx("span", { className: "mc-small mc-muted", children: new Date(s.ingestedAt).toLocaleString(lang, { dateStyle: 'medium', timeStyle: 'short' }) })] })] }, s.signalId))) }))] })] })] }), _jsxs("section", { className: "mc-print-only", "aria-hidden": "true", children: [_jsx("h2", { children: t('mwPrintTitle') }), _jsxs("p", { children: [dateText, " \u00B7 ", t('mwScopeLine'), time ? ` · ${t('mwUpdated', { time })}` : ''] }), _jsx("table", { children: _jsxs("tbody", { children: [kpis.map((k) => _jsxs("tr", { children: [_jsx("th", { scope: "row", children: k.label }), _jsx("td", { children: k.value })] }, k.key)), GROUPS.map((g) => _jsxs("tr", { children: [_jsx("th", { scope: "row", children: t(chipKey(g)) }), _jsx("td", { children: signals.data ? counts[g] : NA })] }, g))] }) }), _jsx("p", { className: "mc-print-mark", children: t('mwPrintWatermark') })] })] }));
}
