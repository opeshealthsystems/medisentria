import { Fragment as _Fragment, jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { AlertOctagon, ArrowRight, RefreshCw, Siren, Globe, FileText, Syringe } from 'lucide-react';
import { api } from '../api';
import { useLoad } from '../components/useLoad';
import { Banner, ErrorLine, NotAvailable, Skeleton } from '../components/pattern/kit';
import { allowed, AREAS, paths } from '../routes';
import { useSession } from '../session';
import './homes.css';
const PERCENT = new Set(['IMM_FIRST_DOSE_COVERAGE', 'IMM_LAST_DOSE_COVERAGE', 'IMM_DROPOUT']);
const REPORTING_SOURCES = ['REPORTING', 'QUALITY'];
const asObject = (d) => (d && typeof d === 'object' && !Array.isArray(d) ? d : null);
/** A number only when the server returned one and says it is OK; every other state is a word, never a zero. */
function FigureValue({ f, lang, t }) {
    if (f.status === 'OK' && f.value !== null) {
        return _jsx(_Fragment, { children: PERCENT.has(f.key) ? `${(f.value / 10).toLocaleString(lang, { minimumFractionDigits: 1, maximumFractionDigits: 1 })} %` : f.value.toLocaleString(lang) });
    }
    return _jsx(NotAvailable, { children: t(`areas.${f.status}`) });
}
function Count({ value, loading, error, na }) {
    if (error)
        return _jsx(NotAvailable, { children: na });
    if (loading || value === undefined)
        return _jsx(Skeleton, { w: 64, h: 32 });
    return _jsx(_Fragment, { children: value.toLocaleString() });
}
function Tile({ icon, label, value, to }) {
    const body = (_jsxs(_Fragment, { children: [_jsx("span", { className: "mw-dot mw-dot--neutral", "aria-hidden": "true", children: icon }), to && _jsx(ArrowRight, { className: "mw-kpi-go", size: 16, "aria-hidden": "true", focusable: "false" }), _jsxs("span", { className: "mw-kpi-body", children: [_jsx("span", { className: "mc-small mc-muted", children: label }), _jsx("span", { className: "mw-num", children: value })] })] }));
    return _jsx("li", { children: to ? _jsx(Link, { className: "mc-card mw-kpi mw-kpi--link", to: to, children: body }) : _jsx("div", { className: "mc-card mw-kpi", children: body }) });
}
export function NationalOverview() {
    const { t, lang, can, capabilities } = useSession();
    const canDash = can('dashboard.region.read');
    const canOutbreaks = can('surveillance.outbreaks.report.read');
    const canEmergencies = can('emergencies.coordination.report.read');
    const [areaPick, setAreaPick] = useState('');
    // Each answer is tagged with the area that was asked for, so a late or stale answer is never shown under another area's name.
    const dash = useLoad(() => (canDash ? api('GET', areaPick ? `/dashboard/region?area=${encodeURIComponent(areaPick)}` : '/dashboard/region').then((body) => ({ pick: areaPick, body })) : Promise.resolve(null)), [canDash, areaPick], { keepPrevious: true });
    /** True while the person has picked another area and its figures have not arrived: the old figures must not stay on screen. */
    const switching = dash.data !== null && dash.data.pick !== areaPick;
    const outbreaks = useLoad(() => (canOutbreaks ? api('GET', '/surveillance/outbreaks/report') : Promise.resolve(null)), [canOutbreaks]);
    const emergencies = useLoad(() => (canEmergencies ? api('GET', '/emergencies/coordination/report') : Promise.resolve(null)), [canEmergencies]);
    useEffect(() => { document.title = `${t('nav.nationalOverview')} · ${t('appName')}`; }, [t]);
    const view = switching ? null : asObject(dash.data?.body);
    const lastAreas = asObject(dash.data?.body)?.areas ?? [];
    const total = view?.total ?? null;
    const ob = asObject(outbreaks.data);
    const em = asObject(emergencies.data);
    const NA = t('mwNA');
    const refresh = () => { dash.reload(); outbreaks.reload(); emergencies.reload(); };
    const partial = [canDash && dash.error, canOutbreaks && outbreaks.error, canEmergencies && emergencies.error].some(Boolean);
    const ok = (key) => allowed(AREAS.find((a) => a.key === key), 'workspace', capabilities);
    const bySource = useMemo(() => {
        const g = new Map();
        for (const f of total?.figures ?? [])
            g.set(f.source, [...(g.get(f.source) ?? []), f]);
        return g;
    }, [total]);
    const indicatorSources = [...bySource.keys()].filter((s) => !REPORTING_SOURCES.includes(s));
    const reportingSources = [...bySource.keys()].filter((s) => REPORTING_SOURCES.includes(s));
    const figureList = (sources) => (_jsx("ul", { className: "mw-kpis", children: sources.flatMap((s) => bySource.get(s) ?? []).map((f) => (_jsx(Tile, { icon: f.key.startsWith('IMM') ? _jsx(Syringe, { size: 20, "aria-hidden": "true", focusable: "false" }) : _jsx(FileText, { size: 20, "aria-hidden": "true", focusable: "false" }), label: t(`areafig.${f.key}`), value: _jsx(FigureValue, { f: f, lang: lang, t: t }) }, f.key))) }));
    const programmes = AREAS.filter((a) => a.group === 'programmes' && a.inSidebar && allowed(a, 'workspace', capabilities));
    const none = !canDash && !canOutbreaks && !canEmergencies;
    return (_jsxs("div", { className: "mw", children: [_jsxs("header", { className: "mw-head", children: [_jsxs("div", { children: [_jsx("h1", { id: "page-title", tabIndex: -1, className: "mc-h1", children: t('nav.nationalOverview') }), _jsx("p", { className: "mc-muted mw-lead", children: t('desc.nationalOverview') })] }), _jsx("div", { className: "mw-tools", children: _jsxs("button", { type: "button", className: "mc-btn", onClick: refresh, children: [_jsx(RefreshCw, { size: 16, "aria-hidden": "true", focusable: "false" }), t('mwRefresh')] }) })] }), none && _jsx("p", { className: "mc-muted", children: t('mwForbidden') }), partial && _jsx(Banner, { tone: "warning", children: t('mwPartial') }), canDash && (_jsxs("section", { className: "mc-card mw-gap", "aria-labelledby": "nv-scope-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "nv-scope-h", className: "mc-h2", children: t('nvScope') }) }), dash.error ? _jsx(ErrorLine, { text: t('mwError'), retryLabel: t('retry'), onRetry: dash.reload })
                        : dash.loading ? _jsx(Skeleton, { h: 56 })
                            : switching ? (_jsxs(_Fragment, { children: [lastAreas.length > 1 && (_jsxs("div", { className: "hm-picker", children: [_jsx("label", { htmlFor: "nv-area", children: t('areaPick') }), _jsx("select", { id: "nv-area", value: areaPick, onChange: (e) => setAreaPick(e.target.value), children: lastAreas.map((a) => _jsx("option", { value: a.code, children: a.name }, a.code)) })] })), _jsx(Skeleton, { h: 56 })] }))
                                : !view ? _jsx("p", { className: "mc-muted", children: t('nvNoData') }) : (_jsxs(_Fragment, { children: [_jsxs("p", { children: [_jsx("strong", { children: view.areaName ?? t('areaUnassigned') }), " \u00B7 ", t('areaFacilityCount', { n: String(view.facilityCount) })] }), _jsx("p", { className: "mc-small mc-muted", children: t('nvScopeNote') }), (view.areas ?? []).length > 1 && (_jsxs("div", { className: "hm-picker", children: [_jsx("label", { htmlFor: "nv-area", children: t('areaPick') }), _jsx("select", { id: "nv-area", value: areaPick || (view.areaCode ?? ''), onChange: (e) => setAreaPick(e.target.value), children: view.areas.map((a) => _jsx("option", { value: a.code, children: a.name }, a.code)) })] })), _jsx("p", { className: "mc-small mc-muted", children: t('nvAsOf', { when: new Date(view.generatedAt).toLocaleString(lang, { dateStyle: 'medium', timeStyle: 'short' }) }) })] }))] })), canDash && (_jsxs("div", { className: "hm-grid hm-grid--2", children: [_jsxs("section", { className: "mc-card", "aria-labelledby": "nv-ind-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "nv-ind-h", className: "mc-h2", children: t('nvIndicators') }) }), dash.error ? _jsx("p", { children: _jsx(NotAvailable, { children: NA }) }) : dash.loading || switching ? _jsx(Skeleton, { h: 80 })
                                : indicatorSources.length === 0 ? _jsx("p", { className: "mc-muted", children: t('nvNoData') }) : figureList(indicatorSources)] }), _jsxs("section", { className: "mc-card", "aria-labelledby": "nv-rep-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "nv-rep-h", className: "mc-h2", children: t('nvReporting') }) }), dash.error ? _jsx("p", { children: _jsx(NotAvailable, { children: NA }) }) : dash.loading || switching ? _jsx(Skeleton, { h: 80 })
                                : reportingSources.length === 0 ? _jsx("p", { className: "mc-muted", children: t('nvNoData') }) : figureList(reportingSources), _jsx("p", { className: "mc-small mc-muted", children: _jsx(NotAvailable, { children: t('nvCompletenessNA') }) })] })] })), (canOutbreaks || canEmergencies) && (_jsxs("section", { className: "mc-card mw-gap", "aria-labelledby": "nv-out-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "nv-out-h", className: "mc-h2", children: t('nvOutbreaksEmergencies') }) }), _jsx("p", { className: "mc-small mc-muted", children: t('nvServerScope') }), _jsxs("ul", { className: "mw-kpis", children: [canOutbreaks && _jsx(Tile, { icon: _jsx(Siren, { size: 20, "aria-hidden": "true", focusable: "false" }), label: t('nvOutbreaksOpen'), value: _jsx(Count, { value: ob?.openIncidents, loading: outbreaks.loading, error: !!outbreaks.error || (!outbreaks.loading && !ob), na: NA }), to: ok('surveillanceOutbreaks') ? paths.area('surveillanceOutbreaks') : undefined }), canOutbreaks && _jsx(Tile, { icon: _jsx(AlertOctagon, { size: 20, "aria-hidden": "true", focusable: "false" }), label: t('nvOutbreakTasksOverdue'), value: _jsx(Count, { value: ob?.tasksOverdue, loading: outbreaks.loading, error: !!outbreaks.error || (!outbreaks.loading && !ob), na: NA }), to: ok('surveillanceOutbreaks') ? paths.area('surveillanceOutbreaks') : undefined }), canEmergencies && _jsx(Tile, { icon: _jsx(Globe, { size: 20, "aria-hidden": "true", focusable: "false" }), label: t('nvEmergenciesOpen'), value: _jsx(Count, { value: em?.open, loading: emergencies.loading, error: !!emergencies.error || (!emergencies.loading && !em), na: NA }), to: ok('emergenciesCoordination') ? paths.area('emergenciesCoordination') : undefined }), canEmergencies && _jsx(Tile, { icon: _jsx(AlertOctagon, { size: 20, "aria-hidden": "true", focusable: "false" }), label: t('nvEscalationsPending'), value: _jsx(Count, { value: em?.escalationsPending, loading: emergencies.loading, error: !!emergencies.error || (!emergencies.loading && !em), na: NA }), to: ok('emergenciesCoordination') ? paths.area('emergenciesCoordination') : undefined })] })] })), _jsxs("section", { className: "mc-card mw-gap", "aria-labelledby": "nv-prog-h", children: [_jsx("div", { className: "mc-card-head", children: _jsx("h2", { id: "nv-prog-h", className: "mc-h2", children: t('nvProgrammes') }) }), programmes.length === 0 ? _jsx("p", { className: "mc-muted", children: t('nvNoProgrammes') }) : (_jsx("ul", { className: "hm-list", children: programmes.map((a) => _jsxs("li", { children: [_jsxs("div", { children: [_jsx("strong", { children: t(`nav.${a.key}`) }), _jsx("span", { className: "mc-small mc-muted", children: t(`desc.${a.key}`) })] }), _jsx(Link, { className: "mc-btn", to: a.base, children: t('mwOpen') })] }, a.key)) }))] })] }));
}
