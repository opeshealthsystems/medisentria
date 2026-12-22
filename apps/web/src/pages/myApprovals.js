import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { BadgeCheck, Clock, RefreshCw, ShieldCheck } from 'lucide-react';
import { usePagedList } from '../components/usePagedList';
import { Banner, ErrorLine, Skeleton, StatusPill } from '../components/pattern/kit';
import { allowed, AREAS, paths } from '../routes';
import { useSession } from '../session';
import './homes.css';
const s = (v) => (typeof v === 'string' ? v : '');
const DEFS = [
    { key: 'policy', area: 'surveillanceCases', cap: 'surveillance.cases.policies.decide', path: '/surveillance/policies', pending: 'PROPOSED', who: 'proposedBy', idKey: 'policyId', label: (r) => s(r.diseaseCode) },
    { key: 'threshold', area: 'surveillanceAlerts', cap: 'surveillance.alerts.decide', path: '/surveillance/alerts/thresholds', pending: 'PROPOSED', who: 'proposedBy', idKey: 'thresholdId', label: (r) => `${s(r.conditionCode)} ${s(r.versionLabel)}`.trim() },
    { key: 'protocol', area: 'surveillanceOutbreaks', cap: 'surveillance.outbreaks.protocols.decide', path: '/surveillance/outbreaks/protocols', pending: 'PROPOSED', who: 'proposedBy', idKey: 'protocolId', label: (r) => s(r.title) || s(r.protocolRef) },
    { key: 'template', area: 'notificationsAdmin', cap: 'administration.notifications.decide', path: '/administration/notifications/templates', pending: 'PROPOSED', who: 'proposedBy', idKey: 'templateId', label: (r) => s(r.templateKey) },
    { key: 'workflow', area: 'workflows', cap: 'administration.workflows.decide', path: '/administration/workflows/definitions', pending: 'PROPOSED', who: 'proposedBy', idKey: 'defId', label: (r) => s(r.workflowKey) },
    { key: 'form', area: 'forms', cap: 'administration.forms.decide', path: '/administration/forms/definitions', pending: 'PROPOSED', who: 'proposedBy', idKey: 'formId', label: (r) => s(r.formKey) },
    { key: 'grant', area: 'teamAccess', cap: 'team-access.decide', path: '/access/grants', pending: 'REQUESTED', who: 'requestedBy', idKey: 'grantId', label: (r) => `${s(r.subject)} · ${s(r.role)}` },
    { key: 'export', area: 'auditTrail', cap: 'audit-trail.export.decide', path: '/audit/exports', pending: 'REQUESTED', who: 'requestedBy', idKey: 'exportId', label: (r) => s(r.recipientRef) },
];
export const APPROVAL_CAPS = DEFS.map((d) => d.cap);
/** The rule, in one place: a person never decides a request they made themselves. Compared case-insensitively on the stored requester. */
export function isOwnRequest(requester, subject) {
    return !!subject && typeof requester === 'string' && requester.trim().toLowerCase() === subject.trim().toLowerCase();
}
function useSource(d, can) {
    const list = usePagedList(can(d.cap) ? d.path : null);
    const rows = Array.isArray(list.data) ? list.data.filter((r) => r && s(r.state) === d.pending) : [];
    return { def: d, enabled: can(d.cap), list, rows };
}
export function MyApprovals() {
    const { t, subject, can, capabilities } = useSession();
    useEffect(() => { document.title = `${t('nav.myApprovals')} · ${t('appName')}`; }, [t]);
    const sources = [useSource(DEFS[0], can), useSource(DEFS[1], can), useSource(DEFS[2], can), useSource(DEFS[3], can), useSource(DEFS[4], can), useSource(DEFS[5], can), useSource(DEFS[6], can), useSource(DEFS[7], can)];
    const active = sources.filter((x) => x.enabled);
    const loading = active.some((x) => x.list.loading);
    const failed = active.filter((x) => x.list.error);
    const refresh = () => active.forEach((x) => x.list.reload());
    const open = (key) => allowed(AREAS.find((a) => a.key === key), 'workspace', capabilities);
    const items = active.flatMap((x) => x.rows.map((r) => ({ src: x.def, id: s(r[x.def.idKey]), label: x.def.label(r), own: isOwnRequest(r[x.def.who], subject) })));
    const mine = items.filter((i) => !i.own);
    const own = items.filter((i) => i.own);
    const capped = active.some((x) => x.list.hasMore);
    const typeName = (d) => t(`apType.${d.key}`);
    const row = (i, ownRow) => (_jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: i.label || typeName(i.src) }), _jsxs("span", { className: "mc-small mc-muted", children: [typeName(i.src), " \u00B7 ", t(`nav.${i.src.area}`)] })] }), _jsxs("span", { className: "mw-act", children: [_jsx(StatusPill, { tone: ownRow ? 'neutral' : 'warning', children: ownRow ? t('apOwnPill') : t('apWaitingPill') }), !ownRow && open(i.src.area) && _jsx(Link, { className: "mc-btn mc-btn--navy", to: paths.area(i.src.area), children: t('apReview') })] })] }, `${i.src.key}-${i.id}`));
    return (_jsxs("div", { className: "mw", children: [_jsxs("header", { className: "mw-head", children: [_jsxs("div", { children: [_jsx("h1", { id: "page-title", tabIndex: -1, className: "mc-h1", children: t('nav.myApprovals') }), _jsx("p", { className: "mc-muted mw-lead", children: t('desc.myApprovals') })] }), _jsx("div", { className: "mw-tools", children: _jsxs("button", { type: "button", className: "mc-btn", onClick: refresh, children: [_jsx(RefreshCw, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwRefresh')] }) })] }), _jsxs("div", { className: "mc-card mw-gap hm-rule", role: "note", children: [_jsx(ShieldCheck, { size: 24, "aria-hidden": "true", focusable: "false" }), _jsxs("p", { children: [_jsx("strong", { children: t('apRule') }), " ", t('apRuleBody')] })] }), active.length === 0 && _jsx("p", { className: "mc-muted mw-gap", children: t('mwForbidden') }), failed.length > 0 && _jsx("div", { className: "mw-gap", children: active.length === failed.length ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: refresh }) : _jsx(Banner, { tone: "warning", children: t('apPartial', { n: String(failed.length) }) }) }), active.length > 0 && (_jsxs(_Fragment, { children: [_jsxs("section", { className: "mc-card mw-gap", "aria-labelledby": "ap-wait-h", children: [_jsxs("div", { className: "mc-card-head", children: [_jsx("h2", { id: "ap-wait-h", className: "mc-h2", children: t('apWaiting') }), !loading && _jsx(StatusPill, { tone: mine.length ? 'warning' : 'success', children: mine.length })] }), loading ? _jsx(Skeleton, { h: 80 }) : mine.length === 0
                                ? _jsxs("div", { className: "mc-empty", children: [_jsx(BadgeCheck, { size: 32, "aria-hidden": "true", focusable: "false" }), _jsx("p", { children: _jsx("strong", { children: failed.length === active.length ? t('mwNA') : t('apNone') }) })] })
                                : _jsx("ul", { className: "hm-list", children: mine.map((i) => row(i, false)) }), capped && _jsx("p", { className: "mc-small mc-muted", children: t('apCapped') })] }), _jsxs("section", { className: "mc-card mw-gap", "aria-labelledby": "ap-own-h", children: [_jsxs("div", { className: "mc-card-head", children: [_jsx("h2", { id: "ap-own-h", className: "mc-h2", children: t('apOwn') }), !loading && _jsx(StatusPill, { tone: "neutral", children: own.length })] }), _jsxs("p", { className: "mc-small mc-muted", children: [_jsx(Clock, { size: 16, "aria-hidden": "true", focusable: "false" }), " ", t('apOwnHelp')] }), loading ? _jsx(Skeleton, { h: 56 }) : own.length === 0 ? _jsx("p", { className: "mc-muted", children: t('apOwnNone') }) : _jsx("ul", { className: "hm-list", children: own.map((i) => row(i, true)) })] }), _jsxs("section", { className: "mc-card mw-gap", "aria-labelledby": "ap-by-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "ap-by-h", className: "mc-h2", children: t('apByArea') }) }), _jsx("ul", { className: "hm-list", children: active.map((x) => (_jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: typeName(x.def) }), _jsx("span", { className: "mc-small mc-muted", children: t(`nav.${x.def.area}`) })] }), _jsxs("span", { className: "mw-act", children: [x.list.error ? _jsx(StatusPill, { tone: "neutral", children: t('mwNA') }) : x.list.loading ? _jsx(Skeleton, { w: 48, h: 24 }) : _jsx(StatusPill, { tone: x.rows.length ? 'warning' : 'success', children: x.rows.length }), open(x.def.area) && _jsx(Link, { className: "mc-btn", to: paths.area(x.def.area), children: t('mwOpen') })] })] }, x.def.key))) })] })] }))] }));
}
