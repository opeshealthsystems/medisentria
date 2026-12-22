import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { CheckCircle2, FilePen, FileSearch, GitMerge, HeartPulse, IdCard, Baby, RefreshCw, Ruler, UserX, Users } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { ErrorLine, Skeleton, StatusPill } from '../components/pattern/kit';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { HomeFigure, KpiStrip, num, calendarDate } from './homeParts';
export function MyRecords() {
    const { t, lang, subject, can, capabilities } = useSession();
    const canId = can('identity.patients.read');
    const canChild = can('programmes.child-health.read');
    // The figures come from the maternal report, which needs its own permission: reading records alone is refused by the server.
    const canMaternal = can('programmes.maternal-health.report.read');
    const report = useLoad(() => (canId ? api('GET', '/identity/patients/report') : Promise.resolve(null)), [canId]);
    const people = useLoad(() => (canId ? api('GET', '/identity/patients/records') : Promise.resolve(null)), [canId]);
    const child = useLoad(() => (canChild ? api('GET', '/programmes/child-health/records') : Promise.resolve(null)), [canChild]);
    const maternal = useLoad(() => (canMaternal ? api('GET', '/programmes/maternal-health/report') : Promise.resolve(null)), [canMaternal]);
    useEffect(() => { document.title = `${t('nav.myRecords')} · ${t('appName')}`; }, [t]);
    const NA = t('mwNA');
    const ok = (key) => allowed(area(key), 'workspace', capabilities);
    const toId = ok('identityPatients') ? paths.area('identityPatients') : undefined;
    const toChild = ok('programmesChildHealth') ? paths.area('programmesChildHealth') : undefined;
    const toMaternal = ok('programmesMaternal') ? paths.area('programmesMaternal') : undefined;
    const si = { size: 20, 'aria-hidden': true, focusable: false };
    const fig = (v, l) => _jsx(HomeFigure, { value: num(v), loading: l.loading, error: !!l.error, na: NA });
    const kpis = [];
    if (canId) {
        kpis.push({ key: 'dup', icon: _jsx(Users, { ...si }), tone: 'warning', label: t('mrcKpiDuplicates'), value: fig(report.data?.openCandidates, report), to: toId });
        kpis.push({ key: 'chg', icon: _jsx(GitMerge, { ...si }), tone: 'info', label: t('mrcKpiChanges'), value: fig(report.data?.pendingChanges, report), to: toId });
        kpis.push({ key: 'unm', icon: _jsx(UserX, { ...si }), tone: 'neutral', label: t('mrcKpiUnmatched'), value: fig(report.data?.unmatchedSources, report), to: toId });
        kpis.push({ key: 'cor', icon: _jsx(FilePen, { ...si }), tone: 'success', label: t('mrcKpiCorrections'), value: fig(report.data?.correctionsRecorded, report), to: toId });
    }
    if (canChild)
        kpis.push({ key: 'meas', icon: _jsx(Ruler, { ...si }), tone: 'info', label: t('mrcKpiMeasurements'), value: fig(child.data?.unverifiedMeasurements, child), to: toChild });
    if (canMaternal) {
        kpis.push({ key: 'ev', icon: _jsx(HeartPulse, { ...si }), tone: 'info', label: t('mrcKpiVisits'), value: fig(maternal.data?.unverifiedEvents, maternal), to: toMaternal });
        kpis.push({ key: 'nb', icon: _jsx(Baby, { ...si }), tone: 'neutral', label: t('mrcKpiNewborn'), value: fig(maternal.data?.unverifiedNewbornLinks, maternal), to: toMaternal });
    }
    const reload = () => { report.reload(); people.reload(); child.reload(); maternal.reload(); };
    const items = Array.isArray(people.data?.items) ? people.data.items : [];
    const dateText = new Date().toLocaleDateString(lang, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
    const checks = [];
    const add = (key, label, v, to) => { const n = num(v); if (n)
        checks.push({ key, label, n, to }); };
    add('d', t('mrcKpiDuplicates'), report.data?.openCandidates, toId);
    add('c', t('mrcKpiChanges'), report.data?.pendingChanges, toId);
    add('m', t('mrcKpiMeasurements'), child.data?.unverifiedMeasurements, toChild);
    add('v', t('mrcKpiVisits'), maternal.data?.unverifiedEvents, toMaternal);
    add('n', t('mrcKpiNewborn'), maternal.data?.unverifiedNewbornLinks, toMaternal);
    const anyAccess = canId || canChild || canMaternal;
    const checking = report.loading || child.loading || maternal.loading;
    const failed = !!(report.error || child.error || maternal.error);
    return (_jsxs("div", { className: "mw", children: [_jsxs("header", { className: "mw-head", children: [_jsxs("div", { children: [_jsx("h1", { id: "page-title", tabIndex: -1, className: "mc-h1", children: t('nav.myRecords') }), _jsx("p", { className: "mc-muted mw-lead", children: t('desc.myRecords') })] }), _jsx("div", { className: "mw-tools", children: _jsxs("button", { type: "button", className: "mc-btn", onClick: reload, children: [_jsx(RefreshCw, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwRefresh')] }) })] }), _jsxs("section", { className: "mw-hero", "aria-label": t('mwWelcome'), children: [_jsxs("div", { className: "mw-welcome", children: [_jsx("p", { className: "mc-small", children: t('mwWelcome') }), _jsx("p", { className: "mw-name", children: subject }), _jsx("p", { className: "mc-small mc-muted", children: dateText }), _jsx("p", { className: "mc-small mc-muted", children: t('mwScopeLine') })] }), toId && _jsxs(Link, { className: "mc-btn mc-btn--navy mw-big", to: toId, children: [_jsx(IdCard, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mrcActPeople')] }), toChild && _jsxs(Link, { className: "mc-btn mw-big", to: toChild, children: [_jsx(Baby, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mrcActChild')] }), toMaternal && _jsxs(Link, { className: "mc-btn mw-big", to: toMaternal, children: [_jsx(HeartPulse, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mrcActMaternal')] })] }), kpis.length > 0 && _jsx(KpiStrip, { kpis: kpis, label: t('mrcFigures') }), _jsxs("div", { className: "mw-cols mw-gap", children: [_jsxs("section", { className: "mc-card mw-queue", "aria-labelledby": "mrc-q-h", children: [_jsxs("div", { className: "mc-card-head", children: [_jsx("h2", { id: "mrc-q-h", className: "mc-h2", children: t('mrcList') }), toId && _jsx(Link, { className: "mc-btn", to: toId, children: t('mwViewAll') })] }), !canId ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') })
                                : people.error ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: people.reload })
                                    : people.loading ? _jsxs("div", { "aria-busy": "true", children: [_jsx("span", { className: "sr-only", role: "status", children: t('mwLoading') }), [0, 1, 2].map((i) => _jsx(Skeleton, { h: 56 }, i))] })
                                        : items.length === 0 ? (_jsxs("div", { className: "mc-empty", children: [_jsx(FileSearch, { size: 32, "aria-hidden": "true", focusable: "false" }), _jsx("p", { children: _jsx("strong", { children: t('mrcEmpty') }) }), _jsx("p", { className: "mc-small", children: t('mrcEmptyNext') })] })) : (_jsxs("table", { className: "mw-table", children: [_jsx("caption", { className: "sr-only", children: t('mrcCaption') }), _jsx("thead", { children: _jsxs("tr", { children: [_jsx("th", { scope: "col", children: t('mrcColPerson') }), _jsx("th", { scope: "col", children: t('mrcColBirth') }), _jsx("th", { scope: "col", children: t('mrcColSource') }), _jsx("th", { scope: "col", children: t('mwColStatus') }), _jsx("th", { scope: "col", children: t('mwColAction') })] }) }), _jsx("tbody", { children: items.slice(0, 10).map((p) => (_jsxs("tr", { children: [_jsx("td", { "data-label": t('mrcColPerson'), children: _jsxs("strong", { children: [p.givenName, " ", p.familyName] }) }), _jsx("td", { "data-label": t('mrcColBirth'), children: calendarDate(p.birthDate, lang) }), _jsx("td", { "data-label": t('mrcColSource'), className: "mw-mono", children: p.sourceNamespace }), _jsx("td", { "data-label": t('mwColStatus'), children: _jsx(StatusPill, { tone: "neutral", children: p.status }) }), _jsx("td", { "data-label": t('mwColAction'), children: _jsx(Link, { className: "mc-btn mc-btn--navy", to: paths.record('identityPatients', p.recordId), children: t('mrcOpenRecord') }) })] }, p.recordId))) })] }))] }), _jsx("div", { className: "mw-side-col", children: _jsxs("section", { className: "mc-card", "aria-labelledby": "mrc-a-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "mrc-a-h", className: "mc-h2", children: t('mrcChecks') }) }), !anyAccess ? _jsx("p", { className: "mc-muted", children: t('mwForbidden') })
                                    : failed ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: reload })
                                        : checking ? _jsx(Skeleton, { h: 56 })
                                            : checks.length === 0 ? _jsxs("p", { className: "mw-ok", children: [_jsx(CheckCircle2, { size: 20, "aria-hidden": "true", focusable: "false" }), t('mrcChecksNone')] }) : (_jsx("ul", { className: "mw-att", children: checks.map((a) => (_jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: a.label }), _jsx(StatusPill, { tone: "warning", children: a.n })] }), a.to && _jsx(Link, { className: "mc-btn", to: a.to, children: t('mwOpen') })] }, a.key))) }))] }) })] })] }));
}
