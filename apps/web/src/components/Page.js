import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { allowed, area, paths } from '../routes';
import { useSession } from '../session';
import { PageHeader } from './ui';
/** Breadcrumbs, title, and links between an area's workspace and its reports. Titles never contain record content. */
export function Page({ areaKey, kind, title, description, recordLabel, children }) {
    const { t, capabilities } = useSession();
    const a = area(areaKey);
    const areaName = t(`nav.${areaKey}`);
    useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
    const crumbs = [{ label: t('nav.overview'), to: paths.home() }];
    if (areaKey !== 'overview')
        crumbs.push({ label: areaName, to: kind === 'workspace' ? undefined : paths.area(areaKey) });
    if (kind === 'record')
        crumbs.push({ label: recordLabel ?? t('viewDetails') });
    if (kind === 'reports')
        crumbs.push({ label: t('viewReports') });
    return (_jsxs(_Fragment, { children: [areaKey !== 'overview' && (_jsx("nav", { "aria-label": t('breadcrumb'), className: "breadcrumbs", children: _jsx("ol", { children: crumbs.map((c, i) => (_jsx("li", { children: c.to ? _jsx(Link, { to: c.to, children: c.label }) : _jsx("span", { "aria-current": i === crumbs.length - 1 ? 'page' : undefined, children: c.label }) }, i))) }) })), _jsx(PageHeader, { title: title, description: description }), a.hasReports && (_jsxs("div", { className: "action-bar", role: "group", "aria-label": areaName, children: [_jsx(Link, { className: `btn small${kind === 'workspace' ? ' active' : ''}`, to: paths.area(areaKey), "aria-current": kind === 'workspace' ? 'page' : undefined, children: areaName }), allowed(a, 'reports', capabilities) && _jsx(Link, { className: `btn small${kind === 'reports' ? ' active' : ''}`, to: paths.reports(areaKey), "aria-current": kind === 'reports' ? 'page' : undefined, children: t('viewReports') })] })), children] }));
}
