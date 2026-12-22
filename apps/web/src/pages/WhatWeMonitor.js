import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useId, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Search, X } from 'lucide-react';
import { PublicShell, usePublicTitle, usePub } from '../components/PublicShell';
import { PageHero, RingLines } from '../components/PageHero';
import { Icon } from '../components/icons';
import { monitorText } from '../monitorText';
import { AREAS, GROUP_ORDER, SIGN_IN_PATH } from '../routes';
import { useSession } from '../session';
import './monitor.css';
/** Groups that are not "things we monitor" on this page (the personal home and account area). */
const SKIPPED = ['overview'];
const fold = (s) => s.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');
export function WhatWeMonitor() {
    const { t, lang } = useSession();
    const p = usePub();
    const m = (key, vars) => monitorText(lang, key, vars);
    usePublicTitle(m('mon.title'));
    const [query, setQuery] = useState('');
    const filterId = useId();
    const hintId = useId();
    // Data-driven: every enabled area, grouped in the platform's own order, named and described by the shared dictionary.
    const listed = useMemo(() => AREAS.filter((a) => !SKIPPED.includes(a.group) && a.key !== 'account'), []);
    const nameOf = (a) => t(`nav.${a.key}`);
    const descOf = (a) => t(`desc.${a.key}`);
    const needle = fold(query.trim());
    const visible = needle ? listed.filter((a) => fold(`${nameOf(a)} ${descOf(a)}`).includes(needle)) : listed;
    const groups = GROUP_ORDER.filter((g) => !SKIPPED.includes(g)).map((g) => ({ group: g, items: visible.filter((a) => a.group === g) })).filter((g) => g.items.length > 0);
    const groupTotal = new Set(listed.map((a) => a.group)).size;
    return (_jsxs(PublicShell, { children: [_jsx(PageHero, { id: "mon-title", title: m('mon.title'), lead: m('mon.intro'), art: _jsx(RingLines, {}), caption: m('mon.figCaption'), children: _jsxs("dl", { className: "mon-stats", children: [_jsxs("div", { children: [_jsx("dt", { children: m('mon.statAreas') }), _jsx("dd", { className: "p-num", children: listed.length })] }), _jsxs("div", { children: [_jsx("dt", { children: m('mon.statGroups') }), _jsx("dd", { className: "p-num", children: groupTotal })] })] }) }), _jsxs("div", { className: "p-container mon-layout", children: [_jsxs("aside", { className: "mon-side", children: [_jsxs("div", { className: "mon-filter", role: "search", "aria-label": m('mon.filterLabel'), children: [_jsx("label", { htmlFor: filterId, className: "mon-label", children: m('mon.filterLabel') }), _jsxs("span", { className: "mon-box", children: [_jsx(Search, { size: 18, strokeWidth: 1.75, "aria-hidden": "true", focusable: "false" }), _jsx("input", { id: filterId, type: "search", value: query, onChange: (e) => setQuery(e.target.value), "aria-describedby": hintId, autoComplete: "off", spellCheck: false }), query && _jsx("button", { type: "button", className: "mon-clear", onClick: () => setQuery(''), "aria-label": m('mon.filterClear'), children: _jsx(X, { size: 18, strokeWidth: 1.75, "aria-hidden": "true", focusable: "false" }) })] }), _jsx("small", { id: hintId, className: "p-muted p-small", children: m('mon.filterHint') }), _jsx("p", { className: "p-small p-muted mon-count", role: "status", "aria-live": "polite", children: m('mon.results', { shown: visible.length, total: listed.length }) })] }), groups.length > 0 && (_jsxs("nav", { className: "mon-index", "aria-label": m('mon.jumpTo'), children: [_jsx("p", { className: "p-kicker", children: m('mon.indexNote') }), _jsx("ul", { children: groups.map(({ group, items }) => (_jsx("li", { children: _jsxs("a", { href: `#mon-${group}`, children: [_jsx("span", { children: t(`group.${group}`) }), _jsx("span", { className: "p-num mon-n", children: items.length })] }) }, group))) })] }))] }), _jsx("div", { className: "mon-main", children: groups.length === 0 ? (_jsx("p", { className: "mon-empty", role: "note", children: m('mon.empty') })) : groups.map(({ group, items }) => (_jsxs("section", { id: `mon-${group}`, className: "mon-group", "aria-labelledby": `mon-h-${group}`, children: [_jsxs("header", { children: [_jsx("h2", { id: `mon-h-${group}`, className: "p-h2", children: t(`group.${group}`) }), _jsx("p", { className: "p-muted mon-blurb", children: m(`mon.g.${group}`) })] }), _jsx("ul", { className: "mon-list", children: items.map((a) => (_jsxs("li", { className: "mon-item", children: [_jsx("span", { className: "mon-icon", children: _jsx(Icon, { name: a.icon, size: 20 }) }), _jsxs("div", { children: [_jsx("h3", { className: "mon-name", children: nameOf(a) }), _jsx("p", { className: "p-muted p-small mon-desc", children: descOf(a) })] })] }, a.key))) })] }, group))) })] }), _jsx("section", { className: "p-surface-bone", "aria-labelledby": "mon-note", children: _jsxs("div", { className: "p-section p-container mon-notes", children: [_jsx("h2", { id: "mon-note", className: "p-h2", children: m('mon.noteTitle') }), _jsx("ul", { className: "mon-note-list", children: ['mon.note1', 'mon.note2', 'mon.note3'].map((k) => _jsx("li", { children: m(k) }, k)) })] }) }), _jsx("section", { className: "p-surface-ink", "aria-labelledby": "mon-cta", children: _jsxs("div", { className: "p-section p-container mon-cta", children: [_jsxs("div", { children: [_jsx("h2", { id: "mon-cta", className: "p-h2", children: m('mon.ctaTitle') }), _jsx("p", { className: "p-muted mon-cta-body", children: m('mon.ctaBody') })] }), _jsxs(Link, { className: "p-btn p-btn--primary p-on-ink", to: SIGN_IN_PATH, children: [p('pub.signIn'), " ", _jsx(ArrowRight, { size: 18, "aria-hidden": "true", focusable: "false" })] })] }) })] }));
}
