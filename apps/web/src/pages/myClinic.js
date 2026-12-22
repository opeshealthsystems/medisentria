import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { AlertOctagon, Baby, CheckCircle2, ClipboardList, HeartPulse, Inbox, Link2, RefreshCw, Ruler, Stethoscope } from 'lucide-react';
import { api, apiAll, apiPageBody, pagedPath } from '../api';
import { useLoad } from '../components/useLoad';
import { ErrorLine, NotAvailable, Skeleton, StatusPill } from '../components/pattern/kit';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { HomeFigure, KpiStrip, num, calendarDate } from './homeParts';
/** Child records are keyset-paged by the server. The follow-up queue must see every record, so follow the cursor; if a safety cap is reached, say so instead of presenting a partial queue as complete. */
const CHILD_PAGE_CAP = 25;
async function loadAllChildren() {
    const path = '/programmes/child-health/records';
    const first = await apiPageBody(path);
    const head = first.body ?? {};
    const items = [...(Array.isArray(head.items) ? head.items : [])];
    let next = first.next;
    for (let i = 1; next && i < CHILD_PAGE_CAP; i++) {
        const page = await apiPageBody(pagedPath(path, next));
        if (Array.isArray(page.body?.items))
            items.push(...page.body.items);
        next = page.next;
    }
    return { ...head, items, partial: Boolean(next) };
}
export function MyClinic() {
    const { t, lang, subject, can, capabilities } = useSession();
    const canChild = can('programmes.child-health.read');
    // The figures come from the maternal report, which needs its own permission: reading records alone is refused by the server.
    const canMaternal = can('programmes.maternal-health.report.read');
    const canCases = can('surveillance.cases.read');
    const child = useLoad(() => (canChild ? loadAllChildren() : Promise.resolve(null)), [canChild]);
    const maternal = useLoad(() => (canMaternal ? api('GET', '/programmes/maternal-health/report') : Promise.resolve(null)), [canMaternal]);
    const signals = useLoad(() => (canCases ? apiAll('/surveillance/signals') : Promise.resolve(null)), [canCases]);
    const [filter, setFilter] = useState('all');
    useEffect(() => { document.title = `${t('nav.myClinic')} · ${t('appName')}`; }, [t]);
    const NA = t('mwNA');
    const ok = (key) => allowed(area(key), 'workspace', capabilities);
    const toChild = ok('programmesChildHealth') ? paths.area('programmesChildHealth') : undefined;
    const toMaternal = ok('programmesMaternal') ? paths.area('programmesMaternal') : undefined;
    const toCases = ok('surveillanceCases') ? paths.area('surveillanceCases') : undefined;
    const si = { size: 20, 'aria-hidden': true, focusable: false };
    const open = useMemo(() => (Array.isArray(child.data?.items) ? child.data.items : []).flatMap((c) => (c.referrals ?? []).filter((r) => r.outcome === null).map((r) => ({ c, r })))
        .sort((a, b) => a.r.dueOn.localeCompare(b.r.dueOn)), [child.data]);
    const rows = filter === 'overdue' ? open.filter((x) => x.r.overdue) : open;
    const waiting = Array.isArray(signals.data) ? signals.data.filter((s) => s.state === 'CANDIDATE').length : undefined;
    const fig = (v, l) => _jsx(HomeFigure, { value: num(v), loading: l.loading, error: !!l.error, na: NA });
    const kpis = [];
    if (canChild) {
        kpis.push({ key: 'ref', icon: _jsx(Baby, { ...si }), tone: 'warning', label: t('mclKpiReferrals'), value: fig(child.data?.openReferrals, child), to: toChild });
        kpis.push({ key: 'meas', icon: _jsx(Ruler, { ...si }), tone: 'info', label: t('mclKpiMeasurements'), value: fig(child.data?.unverifiedMeasurements, child), to: toChild });
    }
    if (canMaternal) {
        kpis.push({ key: 'ev', icon: _jsx(HeartPulse, { ...si }), tone: 'info', label: t('mclKpiVisits'), value: fig(maternal.data?.unverifiedEvents, maternal), to: toMaternal });
        kpis.push({ key: 'nb', icon: _jsx(Link2, { ...si }), tone: 'neutral', label: t('mclKpiNewborn'), value: fig(maternal.data?.unverifiedNewbornLinks, maternal), to: toMaternal });
    }
    if (canCases)
        kpis.push({ key: 'sig', icon: _jsx(Inbox, { ...si }), tone: 'warning', label: t('mclKpiSignals'), value: fig(waiting, signals), to: toCases });
    const reload = () => { child.reload(); maternal.reload(); signals.reload(); };
    const dateText = new Date().toLocaleDateString(lang, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
    const attention = [];
    const unverified = num(child.data?.unverifiedMeasurements);
    if (unverified)
        attention.push({ key: 'm', label: t('mclAttMeasurements'), n: unverified, to: toChild });
    const mv = num(maternal.data?.unverifiedEvents);
    if (mv)
        attention.push({ key: 'v', label: t('mclAttVisits'), n: mv, to: toMaternal });
    const mn = num(maternal.data?.unverifiedNewbornLinks);
    if (mn)
        attention.push({ key: 'n', label: t('mclAttNewborn'), n: mn, to: toMaternal });
    const overdueN = open.filter((x) => x.r.overdue).length;
    if (overdueN)
        attention.unshift({ key: 'o', label: t('mclAttOverdue'), n: overdueN, to: toChild });
    return (_jsxs("div", { className: "mw", children: [_jsxs("header", { className: "mw-head", children: [_jsxs("div", { children: [_jsx("h1", { id: "page-title", tabIndex: -1, className: "mc-h1", children: t('nav.myClinic') }), _jsx("p", { className: "mc-muted mw-lead", children: t('desc.myClinic') })] }), _jsx("div", { className: "mw-tools", children: _jsxs("button", { type: "button", className: "mc-btn", onClick: reload, children: [_jsx(RefreshCw, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwRefresh')] }) })] }), _jsxs("section", { className: "mw-hero", "aria-label": t('mwWelcome'), children: [_jsxs("div", { className: "mw-welcome", children: [_jsx("p", { className: "mc-small", children: t('mwWelcome') }), _jsx("p", { className: "mw-name", children: subject }), _jsx("p", { className: "mc-small mc-muted", children: dateText }), _jsx("p", { className: "mc-small mc-muted", children: t('mwScopeLine') })] }), toChild && _jsxs(Link, { className: "mc-btn mc-btn--navy mw-big", to: toChild, children: [_jsx(Baby, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mclActChild')] }), toMaternal && _jsxs(Link, { className: "mc-btn mw-big", to: toMaternal, children: [_jsx(HeartPulse, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mclActMaternal')] }), toCases && _jsxs(Link, { className: "mc-btn mw-big", to: toCases, children: [_jsx(ClipboardList, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mclActCases')] })] }), kpis.length > 0 && _jsx(KpiStrip, { kpis: kpis, label: t('mclFigures') }), _jsxs("div", { className: "mw-cols mw-gap", children: [_jsxs("section", { className: "mc-card mw-queue", "aria-labelledby": "mcl-q-h", children: [_jsxs("div", { className: "mc-card-head", children: [_jsx("h2", { id: "mcl-q-h", className: "mc-h2", children: t('mclQueue') }), toChild && _jsx(Link, { className: "mc-btn", to: toChild, children: t('mwViewAll') })] }), !canChild ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') }) : (_jsxs(_Fragment, { children: [_jsx("p", { className: "mc-small mc-muted", children: t('mclQueueHelp') }), _jsx("div", { className: "mw-chips", role: "group", "aria-label": t('mclFilter'), children: ['all', 'overdue'].map((f) => (_jsxs("button", { type: "button", className: "mw-chip", "aria-pressed": filter === f, onClick: () => setFilter(f), children: [t(f === 'all' ? 'mclFilterAll' : 'mclFilterOverdue'), " ", _jsx("span", { className: "mw-chip-n", children: child.data ? (f === 'all' ? open.length : overdueN) : NA })] }, f))) }), child.data?.partial && _jsx("p", { className: "mc-small mc-muted", role: "note", children: t('mclPartial', { n: String(child.data.items?.length ?? 0) }) }), child.error ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: child.reload })
                                        : child.loading ? _jsxs("div", { "aria-busy": "true", children: [_jsx("span", { className: "sr-only", role: "status", children: t('mwLoading') }), [0, 1, 2].map((i) => _jsx(Skeleton, { h: 56 }, i))] })
                                            : rows.length === 0 ? (_jsxs("div", { className: "mc-empty", children: [_jsx(Stethoscope, { size: 32, "aria-hidden": "true", focusable: "false" }), _jsx("p", { children: _jsx("strong", { children: t('mclEmpty') }) }), _jsx("p", { className: "mc-small", children: t('mclEmptyNext') })] })) : (_jsxs("table", { className: "mw-table", children: [_jsx("caption", { className: "sr-only", children: t('mclCaption') }), _jsx("thead", { children: _jsxs("tr", { children: [_jsx("th", { scope: "col", children: t('mclColChild') }), _jsx("th", { scope: "col", children: t('mclColReferral') }), _jsx("th", { scope: "col", children: t('mclColDue') }), _jsx("th", { scope: "col", children: t('mwColStatus') }), _jsx("th", { scope: "col", children: t('mwColAction') })] }) }), _jsx("tbody", { children: rows.slice(0, 25).map(({ c, r }) => (_jsxs("tr", { className: r.overdue ? 'is-urgent' : undefined, children: [_jsx("td", { "data-label": t('mclColChild'), children: _jsxs("strong", { children: [c.givenName, " ", c.familyName] }) }), _jsx("td", { "data-label": t('mclColReferral'), className: "mw-mono", children: r.referralRef }), _jsx("td", { "data-label": t('mclColDue'), children: calendarDate(r.dueOn, lang) }), _jsx("td", { "data-label": t('mwColStatus'), children: _jsx(StatusPill, { tone: r.overdue ? 'danger' : 'info', children: r.overdue ? t('mclOverdue') : t('mclOpen') }) }), _jsx("td", { "data-label": t('mwColAction'), children: _jsx(Link, { className: "mc-btn mc-btn--navy", to: paths.record('programmesChildHealth', c.childId), children: t('mclOpenRecord') }) })] }, r.referralId))) })] }))] }))] }), _jsxs("div", { className: "mw-side-col", children: [_jsxs("section", { className: "mc-card", "aria-labelledby": "mcl-a-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "mcl-a-h", className: "mc-h2", children: t('mwAttention') }) }), !canChild && !canMaternal ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') })
                                        : (child.error || maternal.error) ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: reload })
                                            : (child.loading || maternal.loading) ? _jsx(Skeleton, { h: 56 })
                                                : attention.length === 0 ? _jsxs("p", { className: "mw-ok", children: [_jsx(CheckCircle2, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mclAttNone')] }) : (_jsx("ul", { className: "mw-att", children: attention.map((a) => (_jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: a.label }), _jsx(StatusPill, { tone: a.key === 'o' ? 'danger' : 'warning', children: a.n })] }), a.to && _jsx(Link, { className: "mc-btn", to: a.to, children: t('mwOpen') })] }, a.key))) }))] }), _jsxs("section", { className: "mc-card", "aria-labelledby": "mcl-n-h", children: [_jsx("div", { className: "mc-card-head", children: _jsxs("h2", { id: "mcl-n-h", className: "mc-h2", children: [_jsx(AlertOctagon, { size: 20, "aria-hidden": "true", focusable: "false" }), " ", t('mclCoverage')] }) }), _jsx("p", { children: _jsx(NotAvailable, { children: t('mclCoverageNA') }) })] })] })] })] }));
}
