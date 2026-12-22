import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, CheckCircle2, RefreshCw } from 'lucide-react';
import { Banner, ErrorLine, NotAvailable, Skeleton, StatusPill } from '../components/pattern/kit';
import { useSession } from '../session';
/** A figure is a number only when the server returned one; anything else is the words "Not available", never 0. */
export const num = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);
export function Figure({ value, state, unit }) {
    const { t } = useSession();
    if (state.error)
        return _jsx(NotAvailable, { children: t('mwNA') });
    if (state.loading)
        return _jsx(Skeleton, { w: 64, h: 32 });
    if (value === undefined)
        return _jsx(NotAvailable, { children: t('mwNA') });
    return _jsxs(_Fragment, { children: [value, unit ?? ''] });
}
export function KpiGrid({ kpis, label }) {
    if (kpis.length === 0)
        return null;
    return (_jsx("section", { className: "mw-gap", "aria-label": label, children: _jsx("ul", { className: "mw-kpis", children: kpis.map((k) => {
                const body = (_jsxs(_Fragment, { children: [_jsx("span", { className: `mw-dot mw-dot--${k.tone}`, "aria-hidden": "true", children: k.icon }), k.to && _jsx(ArrowRight, { className: "mw-kpi-go", size: 16, "aria-hidden": "true", focusable: "false" }), _jsxs("span", { className: "mw-kpi-body", children: [_jsx("span", { className: "mc-small mc-muted", children: k.label }), _jsx("span", { className: "mw-num", children: k.value })] })] }));
                return _jsx("li", { children: k.to ? _jsx(Link, { className: "mc-card mw-kpi mw-kpi--link", to: k.to, children: body }) : _jsx("div", { className: "mc-card mw-kpi", children: body }) }, k.key);
            }) }) }));
}
export function SectionCard({ s }) {
    const { t } = useSession();
    const id = `hm-${s.key}`;
    return (_jsxs("section", { className: "mc-card", "aria-labelledby": id, children: [_jsxs("div", { className: "mc-card-head", children: [_jsx("h2", { id: id, className: "mc-h2", children: s.title }), s.to && _jsx(Link, { className: "mc-btn", to: s.to, children: s.toLabel })] }), s.state.error ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: s.state.reload })
                : s.state.loading ? _jsx(Skeleton, { h: 80 })
                    : s.rows.length === 0 ? _jsx("p", { className: "mc-muted", children: s.empty ?? t('hmEmpty') })
                        : _jsx("dl", { className: "hm-rows", children: s.rows.map((r) => _jsxs("div", { children: [_jsx("dt", { className: "mc-small mc-muted", children: r.label }), _jsx("dd", { children: r.value })] }, r.key)) })] }));
}
export function AttentionCard({ items, ready, error, partial, unknown, title, none }) {
    const { t } = useSession();
    return (_jsxs("section", { className: "mc-card", "aria-labelledby": "hm-att-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "hm-att-h", className: "mc-h2", children: title }) }), error ? _jsx("p", { children: _jsx(NotAvailable, { children: t('mwNA') }) }) : !ready ? _jsx(Skeleton, { h: 56 })
                : items.length === 0 && (partial || unknown) ? _jsx("p", { className: "mc-muted", children: t(partial ? 'hmAttPartial' : 'hmAttUnknown') })
                    : items.length === 0 ? _jsxs("p", { className: "mw-ok", children: [_jsx(CheckCircle2, { size: 20, "aria-hidden": "true", focusable: "false" }), none] }) : (_jsx("ul", { className: "mw-att", children: items.map((a) => (_jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: a.label }), _jsx(StatusPill, { tone: a.tone, children: a.n })] }), a.to && _jsx(Link, { className: "mc-btn", to: a.to, children: t('mwOpen') })] }, a.key))) })), !error && ready && (partial || unknown) && items.length > 0 && _jsx("p", { className: "mc-small mc-muted", children: t(partial ? 'hmAttPartial' : 'hmAttUnknown') })] }));
}
/** Page frame: title, lead, refresh, partial-failure banner, the no-access state. */
export function HomeFrame({ title, lead, anyAllowed, partial, onRefresh, updated, children }) {
    const { t, lang } = useSession();
    useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
    const [busy, setBusy] = useState(false);
    useEffect(() => { setBusy(false); }, [updated]);
    const time = updated ? updated.toLocaleTimeString(lang, { hour: '2-digit', minute: '2-digit' }) : null;
    return (_jsxs("div", { className: "mw", children: [_jsxs("header", { className: "mw-head", children: [_jsxs("div", { children: [_jsx("h1", { id: "page-title", tabIndex: -1, className: "mc-h1", children: title }), _jsx("p", { className: "mc-muted mw-lead", children: lead })] }), _jsxs("div", { className: "mw-tools", children: [_jsx("span", { className: "mc-small mc-muted", role: "status", children: busy ? t('mwRefreshing') : time ? t('mwUpdated', { time }) : '' }), _jsxs("button", { type: "button", className: "mc-btn", disabled: busy, onClick: () => { setBusy(true); onRefresh(); window.setTimeout(() => setBusy(false), 1500); }, children: [_jsx(RefreshCw, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwRefresh')] })] })] }), !anyAllowed ? _jsx("div", { className: "mc-card", children: _jsx("p", { className: "mc-muted", children: t('mwForbidden') }) }) : (_jsxs(_Fragment, { children: [partial && _jsx(Banner, { tone: "warning", children: t('mwPartial') }), children] }))] }));
}
