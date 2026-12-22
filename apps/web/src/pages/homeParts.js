import { jsx as _jsx, Fragment as _Fragment, jsxs as _jsxs } from "react/jsx-runtime";
import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { NotAvailable, Skeleton } from '../components/pattern/kit';
/** A figure is a number only when the server returned one; anything else is the words "Not available", never 0. */
export const num = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);
export function HomeFigure({ value, loading, error, na }) {
    if (error)
        return _jsx(NotAvailable, { children: na });
    if (loading)
        return _jsx(Skeleton, { w: 64, h: 32 });
    if (value === undefined)
        return _jsx(NotAvailable, { children: na });
    return _jsx(_Fragment, { children: value });
}
/** The figures strip shared by the role homes (same look as My work). */
export function KpiStrip({ kpis, label }) {
    return (_jsx("section", { className: "mw-gap", "aria-label": label, children: _jsx("ul", { className: "mw-kpis", children: kpis.map((k) => {
                const body = (_jsxs(_Fragment, { children: [_jsx("span", { className: `mw-dot mw-dot--${k.tone}`, "aria-hidden": "true", children: k.icon }), k.to && _jsx(ArrowRight, { className: "mw-kpi-go", size: 16, "aria-hidden": "true", focusable: "false" }), _jsxs("span", { className: "mw-kpi-body", children: [_jsx("span", { className: "mc-small mc-muted", children: k.label }), _jsx("span", { className: "mw-num", children: k.value })] })] }));
                return _jsx("li", { children: k.to ? _jsx(Link, { className: "mc-card mw-kpi mw-kpi--link", to: k.to, children: body }) : _jsx("div", { className: "mc-card mw-kpi", children: body }) }, k.key);
            }) }) }));
}
/** A calendar date from the server ("2026-03-04", no time or zone) shown as that same day in every time zone. Parsed as UTC midnight and formatted in UTC, so a browser behind UTC never shows the day before. */
export const calendarDate = (iso, lang) => {
    const d = new Date(iso);
    return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(lang, { timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric' });
};
