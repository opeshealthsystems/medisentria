import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useState } from 'react';
import { api } from '../api';
import { AlertOctagon, BellRing, Package, Syringe } from 'lucide-react';
import { Async, Field, KpiCard, Notice, Section, StatusBadge, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';
import './dashboards.css';
/** Percentages arrive as tenths of a percent. */
const PERCENT = new Set(['IMM_FIRST_DOSE_COVERAGE', 'IMM_LAST_DOSE_COVERAGE', 'IMM_DROPOUT']);
const tone = (f) => (f === 'FRESH' ? 'success' : f === 'STALE' ? 'warning' : 'neutral');
function Fresh({ f }) {
    const { t } = useSession();
    return _jsx(StatusBadge, { text: t(`dashf.${f}`), tone: tone(f) });
}
function Value({ f }) {
    const { t, lang } = useSession();
    // A figure is a number only when it is OK. Missing, withheld and not-permitted are words, never a zero.
    if (f.status === 'OK' && f.value !== null) {
        const shown = PERCENT.has(f.key) ? `${(f.value / 10).toLocaleString(lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %` : f.value.toLocaleString(lang);
        return _jsx("dd", { children: _jsx("span", { className: "dash-num", children: shown }) });
    }
    return _jsx("dd", { className: "dash-missing", children: t(`areas.${f.status}`) });
}
/** One card: a facility, a district, or the whole area. Figures are grouped by their source, each group with its own freshness. */
function Card({ row, whole }) {
    const { t } = useSession();
    const sources = [...new Set(row.figures.map((f) => f.source))];
    const where = [row.district, row.region].filter(Boolean).join(' · ');
    const heading = whole ?? row.name ?? t('areaUnassigned');
    return (_jsxs("article", { className: `dash-card${whole ? ' total' : ''}`, "aria-label": heading, children: [_jsx("h3", { children: heading }), where && !whole && _jsx("p", { className: "muted dash-where", children: where }), whole && row.name && _jsxs("p", { className: "muted dash-where", children: [row.name, " \u00B7 ", t('areaFacilityCount', { n: String(row.facilities) })] }), sources.map((s) => {
                const figs = row.figures.filter((f) => f.source === s);
                const denied = figs.every((f) => f.status === 'NOT_PERMITTED');
                return (_jsxs("section", { className: "dash-source", "aria-label": t(`areasrc.${s}`), children: [_jsxs("h4", { className: "dash-source-head", children: [_jsx("span", { children: t(`areasrc.${s}`) }), !denied && _jsx(Fresh, { f: figs[0].freshness })] }), denied ? _jsx("p", { className: "dash-denied", children: t('areaNoSource') }) : (_jsx("dl", { className: "dash-figs", children: figs.map((f) => (_jsxs("div", { className: "dash-pair", children: [_jsx("dt", { children: t(`areafig.${f.key}`) }), _jsx(Value, { f: f })] }, f.key))) }))] }, s));
            })] }));
}
/** The few figures that matter first, from the whole area (or the one facility). Numbers only when OK; anything else is a word, never a zero. */
const HEADLINE = [
    { key: 'REPORTS_OVERDUE', icon: AlertOctagon, bad: true },
    { key: 'NOTIFICATIONS_OVERDUE', icon: BellRing, bad: true },
    { key: 'STOCKOUTS', icon: Package, bad: true },
    { key: 'IMM_FIRST_DOSE_COVERAGE', icon: Syringe, bad: false },
];
function Headline({ row }) {
    const { t, lang } = useSession();
    const items = HEADLINE.map((h) => ({ h, f: row.figures.find((x) => x.key === h.key) })).filter((x) => !!x.f);
    if (items.length === 0)
        return null;
    return (_jsx("ul", { className: "dash-headline", "aria-label": t('dashHeadline'), children: items.map(({ h, f }) => {
            const ok = f.status === 'OK' && f.value !== null;
            const shown = ok ? (PERCENT.has(f.key) ? `${(f.value / 10).toLocaleString(lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %` : f.value.toLocaleString(lang)) : '';
            const tone = !ok ? 'neutral' : h.bad ? (f.value > 0 ? 'danger' : 'success') : 'info';
            const Ic = h.icon;
            return _jsx("li", { children: _jsx(KpiCard, { label: t(`areafig.${f.key}`), value: shown, tone: tone, unavailable: ok ? undefined : t(`areas.${f.status}`), icon: _jsx(Ic, { size: 20, "aria-hidden": "true", focusable: "false" }) }) }, f.key);
        }) }));
}
function Feeds({ feeds }) {
    const { t, lang } = useSession();
    return (_jsx("ul", { className: "dash-feeds", children: feeds.map((f) => (_jsxs("li", { children: [_jsx("span", { children: t(`areasrc.${f.source}`) }), _jsx("span", { className: "muted", children: f.lastReceived ? `${t('areaLastData')}: ${when(f.lastReceived, lang)}` : t('dashNever') }), _jsx(Fresh, { f: f.freshness })] }, f.source))) }));
}
function AreaDashboard({ areaKey, level, url }) {
    const { t, lang } = useSession();
    const [area, setArea] = useState('');
    // Each answer is tagged with the area asked for: while another area loads, the picker stays and the old figures do not.
    const loaded = useLoad(() => api('GET', area ? `${url}?area=${encodeURIComponent(area)}` : url).then((view) => ({ pick: area, view })), [area], { keepPrevious: true });
    const last = loaded.data?.view;
    const switching = !!loaded.data && loaded.data.pick !== area;
    const d = { data: switching ? null : last, error: loaded.error, loading: loaded.loading || (switching && !loaded.error), reload: loaded.reload };
    return (_jsxs(Page, { areaKey: areaKey, kind: "workspace", title: t(`nav.${areaKey}`), description: t(`desc.${areaKey}`), children: [level !== 'FACILITY' && (last?.areas ?? []).length > 1 && (_jsx("div", { className: "dash-picker", children: _jsx(Field, { label: t('areaPick'), children: (id) => (_jsx("select", { id: id, value: area || (last.areaCode ?? ''), onChange: (e) => setArea(e.target.value), children: last.areas.map((a) => _jsx("option", { value: a.code, children: a.name }, a.code)) })) }) })), _jsx(Async, { load: d, children: (v) => (_jsxs(_Fragment, { children: [_jsx("div", { className: "dash-note", children: _jsx(Notice, { kind: "info", role: "note", children: level === 'FACILITY' ? t('areaNoteFacility') : t('areaNoteArea', { n: String(v.smallCellThreshold) }) }) }), (v.feeds ?? []).some((f) => f.freshness !== 'FRESH') && _jsx("div", { className: "dash-note", children: _jsx(Notice, { kind: "warning", role: "status", children: t('areaStale') }) }), _jsxs("ul", { className: "dash-meta muted", children: [_jsx("li", { children: t('dashAsOf', { when: when(v.generatedAt, lang) }) }), level !== 'FACILITY' && _jsx("li", { children: t('areaFacilityCount', { n: String(v.facilityCount) }) })] }), v.tracerVaccine && _jsx("p", { className: "muted dash-tracer", role: "note", children: t('areaTracer', { vaccine: v.tracerVaccine, year: String(v.coverageYear ?? new Date(v.generatedAt).getUTCFullYear()) }) }), (v.total ?? (level === 'FACILITY' && (v.rows ?? []).length === 1 ? v.rows[0] : null)) && _jsx(Headline, { row: (v.total ?? v.rows[0]) }), v.total && _jsx(Section, { title: t(`areaWhole.${level}`), children: _jsx("div", { className: "dash-grid", children: _jsx(Card, { row: v.total, whole: v.total.name ?? t(`areaWhole.${level}`) }) }) }), _jsxs(Section, { title: t(`areaBreakdown.${level}`), children: [(v.rows ?? []).length === 0 ? _jsx("p", { className: "muted", children: t('areaNoRows') }) : _jsx("div", { className: "dash-grid", children: v.rows.map((r) => _jsx(Card, { row: r }, r.facilityRef ?? r.code ?? 'none')) }), v.rowsCapped && _jsx("p", { className: "muted", role: "note", children: t('areaCapped') })] }), _jsx(Section, { title: t('dashFeeds'), children: _jsx(Feeds, { feeds: v.feeds ?? [] }) })] })) })] }));
}
export function DashboardFacilityWorkspace() { return _jsx(AreaDashboard, { areaKey: "dashboardFacility", level: "FACILITY", url: "/dashboard/facility" }); }
export function DashboardDistrictWorkspace() { return _jsx(AreaDashboard, { areaKey: "dashboardDistrict", level: "DISTRICT", url: "/dashboard/district" }); }
export function DashboardRegionWorkspace() { return _jsx(AreaDashboard, { areaKey: "dashboardRegion", level: "REGION", url: "/dashboard/region" }); }
