import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { createContext, useCallback, useContext, useEffect, useId, useMemo, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { Bell, ChevronDown, HelpCircle, LogOut, Menu, Search, User, X } from 'lucide-react';
import { PageBoundary } from '../PageBoundary';
import { UnsavedChangesGuard } from '../../hooks/useUnsavedChanges';
import { apiPage } from '../../api';
import { useLoad } from '../useLoad';
import { activeArea, LAST_ROUTE_KEY, matchPath, paths, sidebar } from '../../routes';
import { useSession } from '../../session';
import { label, ROLE_LABELS } from '../../labels';
import { Icon } from '../icons';
import { SealMark } from './Seal';
import './pattern.css';
const Ctx = createContext(null);
export const usePattern = () => { const v = useContext(Ctx); if (!v)
    throw new Error('Not inside the pattern shell'); return v; };
const FOCUSABLE = 'a[href],button:not([disabled]),input,select,textarea,[tabindex]:not([tabindex="-1"])';
const OPEN_STATES = ['PREPARED', 'SENT', 'ESCALATED'];
const typing = (el) => el instanceof HTMLElement && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT' || el.isContentEditable);
/** The Medicuria frame: white top bar, navy sidebar, warm canvas. Menus come from the same capability-filtered route registry as the existing shell. */
export function PatternShell() {
    const { t, lang, setLang, subject, roles, capabilities, signOut, unreachable, can } = useSession();
    const location = useLocation();
    const navigate = useNavigate();
    const active = activeArea(location.pathname);
    const [drawer, setDrawer] = useState(false);
    const [pop, setPop] = useState(null);
    const [q, setQ] = useState('');
    const [hit, setHit] = useState(0);
    const toggle = useRef(null);
    const side = useRef(null);
    const searchRef = useRef(null);
    const first = useRef(true);
    const listId = useId();
    const [online, setOnline] = useState(() => (typeof navigator === 'undefined' ? true : navigator.onLine));
    const canNotifications = can('surveillance.notifications.read');
    // Only the newest page is read on every screen; when the server says more exist, counts from it are shown as a minimum ("3+").
    const newest = useLoad(() => (canNotifications ? apiPage('/surveillance/notifications') : Promise.resolve(null)), [canNotifications]);
    const notifications = useMemo(() => ({ ...newest, data: newest.data?.items ?? null, more: !!newest.data?.next }), [newest]);
    const ctx = useMemo(() => ({ notifications, canNotifications }), [notifications, canNotifications]);
    useEffect(() => {
        setDrawer(false);
        setPop(null);
        setQ('');
        const m = matchPath(location.pathname);
        if (m && m.kind === 'workspace' && m.area.key !== 'overview')
            localStorage.setItem(LAST_ROUTE_KEY, location.pathname);
        if (first.current) {
            first.current = false;
            return;
        }
        document.getElementById('page-title')?.focus();
    }, [location.pathname]);
    useEffect(() => {
        const up = () => setOnline(true), down = () => setOnline(false);
        window.addEventListener('online', up);
        window.addEventListener('offline', down);
        return () => { window.removeEventListener('online', up); window.removeEventListener('offline', down); };
    }, []);
    // Keyboard: Ctrl+K or "/" focuses search, "?" toggles help, Escape closes whatever is open.
    useEffect(() => {
        const onKey = (e) => {
            if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
                e.preventDefault();
                searchRef.current?.focus();
                return;
            }
            if (typing(e.target)) {
                if (e.key === 'Escape') {
                    setPop(null);
                    e.target.blur();
                }
                return;
            }
            if (e.key === '/') {
                e.preventDefault();
                searchRef.current?.focus();
            }
            else if (e.key === '?') {
                e.preventDefault();
                setPop((p) => (p === 'help' ? null : 'help'));
            }
            else if (e.key === 'Escape')
                setPop(null);
        };
        document.addEventListener('keydown', onKey);
        return () => document.removeEventListener('keydown', onKey);
    }, []);
    // Mobile drawer: Escape closes, focus is trapped, focus returns to the menu button.
    useEffect(() => {
        if (!drawer)
            return;
        if (!window.matchMedia('(max-width: 1023px)').matches)
            return;
        const nodes = () => Array.from(side.current?.querySelectorAll(FOCUSABLE) ?? []);
        nodes()[0]?.focus();
        const onKey = (e) => {
            if (e.key === 'Escape') {
                setDrawer(false);
                toggle.current?.focus();
                return;
            }
            if (e.key !== 'Tab')
                return;
            const l = nodes();
            if (!l.length)
                return;
            if (e.shiftKey && document.activeElement === l[0]) {
                e.preventDefault();
                l[l.length - 1].focus();
            }
            else if (!e.shiftKey && document.activeElement === l[l.length - 1]) {
                e.preventDefault();
                l[0].focus();
            }
        };
        document.addEventListener('keydown', onKey);
        return () => document.removeEventListener('keydown', onKey);
    }, [drawer]);
    // Close a floating panel on an outside click.
    useEffect(() => {
        if (!pop)
            return;
        const click = (e) => { if (!e.target.closest('[data-pop]'))
            setPop(null); };
        document.addEventListener('mousedown', click);
        return () => document.removeEventListener('mousedown', click);
    }, [pop]);
    const groups = sidebar(capabilities);
    const pages = groups.flatMap((g) => g.items);
    const results = useMemo(() => {
        const needle = q.trim().toLowerCase();
        if (!needle)
            return [];
        const name = (a) => String(t(`nav.${a.key}`) ?? '').toLowerCase();
        const desc = (a) => String(t(`desc.${a.key}`) ?? '').toLowerCase();
        const byName = pages.filter((a) => name(a).includes(needle));
        const byText = pages.filter((a) => !name(a).includes(needle) && desc(a).includes(needle));
        return [...byName, ...byText].slice(0, 8);
    }, [q, pages, t]);
    useEffect(() => setHit(0), [q]);
    const go = useCallback((a) => { setQ(''); setPop(null); navigate(paths.area(a.key)); }, [navigate]);
    const closeDrawer = () => { setDrawer(false); toggle.current?.focus(); };
    const open = (notifications.data ?? []).filter((n) => OPEN_STATES.includes(n.state));
    const bell = open.length;
    const initials = (subject ?? '?').split(/[.\s_-]/).filter(Boolean).slice(0, 2).map((w) => w[0]?.toUpperCase()).join('') || '?';
    const roleText = roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles');
    return (_jsxs("div", { className: "mc mc-app", children: [_jsx("a", { className: "mc-skip", href: "#main", children: t('skip') }), _jsxs("header", { className: "mc-top", children: [_jsxs("button", { ref: toggle, type: "button", className: "mc-iconbtn mc-menu-btn", "aria-expanded": drawer, "aria-controls": "mc-side", onClick: () => setDrawer(!drawer), children: [_jsx(Menu, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsx("span", { className: "sr-only", children: t('menu') })] }), _jsxs(Link, { className: "mc-brand", to: paths.home(), "aria-label": t('appName'), children: [_jsx(SealMark, { size: 40, decorative: true }), _jsx("span", { className: "mc-brand-word", children: t('appName') })] }), _jsxs("div", { className: "mc-brand-scope", "aria-label": t('scopeLabel'), children: [_jsx("strong", { children: t('scopeValue') }), _jsx("span", { children: roleText })] }), _jsx("div", { className: "mc-spacer" }), _jsxs("div", { className: "mc-search mc-rel", "data-pop": true, children: [_jsx(Search, { className: "mc-search-icon", size: 20, "aria-hidden": "true", focusable: "false" }), _jsx("input", { ref: searchRef, type: "search", role: "combobox", "aria-expanded": results.length > 0, "aria-controls": listId, "aria-autocomplete": "list", "aria-label": t('mwSearchLabel'), placeholder: t('mwSearchPlaceholder'), value: q, autoComplete: "off", onChange: (e) => { setQ(e.target.value); setPop('search'); }, onKeyDown: (e) => {
                                    if (e.key === 'ArrowDown') {
                                        e.preventDefault();
                                        setHit((h) => Math.min(h + 1, Math.max(results.length - 1, 0)));
                                    }
                                    else if (e.key === 'ArrowUp') {
                                        e.preventDefault();
                                        setHit((h) => Math.max(h - 1, 0));
                                    }
                                    else if (e.key === 'Enter' && results[hit]) {
                                        e.preventDefault();
                                        go(results[hit]);
                                    }
                                } }), _jsx("span", { className: "mc-kbd", "aria-hidden": "true", children: "Ctrl K" }), q.trim() && pop === 'search' && (_jsx("div", { className: "mc-pop mc-pop--left", style: { top: 'calc(100% + 4px)', width: '100%', maxWidth: 'none' }, children: results.length === 0 ? _jsx("p", { className: "mc-small mc-muted", style: { margin: 12 }, role: "status", children: t('mwNoResults') }) : (_jsx("ul", { id: listId, role: "listbox", "aria-label": t('mwSearchLabel'), children: results.map((a, i) => (_jsx("li", { role: "option", "aria-selected": i === hit, children: _jsxs("a", { href: paths.area(a.key), onClick: (e) => { e.preventDefault(); go(a); }, children: [_jsx(Icon, { name: a.icon, size: 20 }), _jsx("span", { children: _jsx("strong", { children: t(`nav.${a.key}`) }) })] }) }, a.key))) })) }))] }), _jsx("div", { className: "mc-lang", role: "group", "aria-label": t('language'), children: ['en', 'fr'].map((l) => _jsx("button", { type: "button", lang: l, "aria-pressed": lang === l, onClick: () => setLang(l), children: l.toUpperCase() }, l)) }), _jsxs("div", { className: "mc-rel mc-help-wrap", "data-pop": true, children: [_jsx("button", { type: "button", className: "mc-iconbtn", "aria-haspopup": "true", "aria-expanded": pop === 'help', "aria-label": t('mwHelp'), onClick: () => setPop(pop === 'help' ? null : 'help'), children: _jsx(HelpCircle, { size: 20, "aria-hidden": "true", focusable: "false" }) }), pop === 'help' && (_jsxs("div", { className: "mc-pop mc-pop--right mc-help", role: "dialog", "aria-label": t('mwHelp'), children: [_jsx("h3", { children: t('mwHelp') }), _jsxs("dl", { children: [_jsxs("dt", { children: [_jsx("kbd", { children: "Ctrl" }), " ", _jsx("kbd", { children: "K" }), " \u00B7 ", _jsx("kbd", { children: "/" })] }), _jsx("dd", { children: t('mwHelpSearch') }), _jsx("dt", { children: _jsx("kbd", { children: "?" }) }), _jsx("dd", { children: t('mwHelpToggle') }), _jsx("dt", { children: _jsx("kbd", { children: "Esc" }) }), _jsx("dd", { children: t('mwHelpClose') })] })] }))] }), canNotifications && (_jsxs("div", { className: "mc-rel", "data-pop": true, children: [_jsxs("button", { type: "button", className: "mc-iconbtn", "aria-haspopup": "true", "aria-expanded": pop === 'bell', onClick: () => setPop(pop === 'bell' ? null : 'bell'), children: [_jsx(Bell, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsx("span", { className: "sr-only", children: t('mwNotifications') }), (bell > 0 || notifications.more) && _jsx("span", { className: "mc-count", children: notifications.more ? `${bell}+` : bell })] }), pop === 'bell' && (_jsxs("div", { className: "mc-pop mc-pop--right", role: "dialog", "aria-label": t('mwNotifTitle'), children: [_jsx("h3", { children: t('mwNotifTitle') }), notifications.error ? _jsx("p", { className: "mc-small", role: "alert", style: { margin: 12 }, children: notifications.error }) : open.length === 0 ? _jsx("p", { className: "mc-small mc-muted", style: { margin: 12 }, children: t('mwNotifNone') }) : (_jsx("ul", { children: open.slice(0, 5).map((n) => (_jsx("li", { children: _jsxs(Link, { to: paths.record('surveillanceNotifications', n.notificationId), children: [_jsx(Bell, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsxs("span", { children: [_jsx("strong", { children: n.overdue ? t('mwNotifOverdue') : t(`mwNt.${n.state}`) }), _jsx("span", { className: "mc-pop-meta", children: t('mwNotifDue', { when: new Date(n.deadline).toLocaleString(lang, { dateStyle: 'medium', timeStyle: 'short' }) }) })] })] }) }, n.notificationId))) })), _jsx(Link, { className: "mc-btn", style: { margin: '8px 4px 4px', width: 'calc(100% - 8px)' }, to: paths.area('surveillanceNotifications'), children: t('mwNotifAll') })] }))] })), _jsxs("div", { className: "mc-rel", "data-pop": true, children: [_jsxs("button", { type: "button", className: "mc-user", "aria-haspopup": "true", "aria-expanded": pop === 'user', onClick: () => setPop(pop === 'user' ? null : 'user'), children: [_jsx("span", { className: "mc-avatar", "aria-hidden": "true", children: initials }), _jsxs("span", { className: "mc-user-text", children: [_jsx("strong", { children: subject }), _jsx("span", { children: roleText })] }), _jsx(ChevronDown, { size: 16, "aria-hidden": "true", focusable: "false" })] }), pop === 'user' && (_jsx("div", { className: "mc-pop mc-pop--right", role: "menu", "aria-label": t('mwUserMenu'), children: _jsxs("ul", { children: [_jsx("li", { children: _jsxs(Link, { role: "menuitem", to: paths.area('account'), children: [_jsx(User, { size: 20, "aria-hidden": "true", focusable: "false" }), t('nav.account')] }) }), _jsx("li", { children: _jsxs("button", { role: "menuitem", type: "button", className: "mc-pop-item", onClick: signOut, children: [_jsx(LogOut, { size: 20, "aria-hidden": "true", focusable: "false" }), t('signOut')] }) })] }) }))] })] }), drawer && _jsx("button", { type: "button", className: "mc-backdrop", tabIndex: -1, "aria-label": t('closeMenu'), onClick: closeDrawer }), _jsx("nav", { id: "mc-side", ref: side, className: `mc-side${drawer ? ' open' : ''}`, "aria-label": t('navLabel'), role: drawer ? 'dialog' : undefined, "aria-modal": drawer ? true : undefined, children: _jsxs("div", { className: "mc-side-in", children: [_jsxs("button", { type: "button", className: "mc-iconbtn mc-side-close", onClick: closeDrawer, children: [_jsx(X, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsx("span", { className: "sr-only", children: t('closeMenu') })] }), _jsx("div", { className: "mc-side-scroll", children: groups.map((g) => (_jsxs("div", { children: [_jsx("h2", { children: t(`group.${g.group}`) }), _jsx("ul", { children: g.items.map((a) => (_jsx("li", { children: _jsxs(NavLink, { to: a.base, end: false, className: () => '', "aria-current": active === a.key ? 'page' : 'false', children: [_jsx(Icon, { name: a.icon }), _jsx("span", { children: t(`nav.${a.key}`) })] }) }, a.key))) })] }, g.group))) }), _jsxs("div", { className: "mc-who", children: [_jsx("div", { className: "mc-who-label", children: t('signedInAs') }), _jsx("div", { className: "mc-who-subject", children: subject }), _jsx("div", { className: "mc-who-label", children: t('roles') }), _jsx("div", { className: "mc-who-roles", children: roleText }), _jsxs(Link, { to: paths.area('account'), "aria-current": active === 'account' ? 'page' : undefined, children: [_jsx(User, { size: 20, "aria-hidden": "true", focusable: "false" }), t('nav.account')] }), _jsxs("button", { type: "button", onClick: signOut, children: [_jsx(LogOut, { size: 20, "aria-hidden": "true", focusable: "false" }), t('signOut')] })] })] }) }), _jsxs("main", { id: "main", className: "mc-main", tabIndex: -1, children: [unreachable && _jsx("div", { className: "mc-banner mc-banner--danger", role: "alert", style: { marginBottom: 16 }, children: t('serverUnreachable') }), !online && _jsx("div", { className: "mc-banner mc-banner--warning", role: "status", style: { marginBottom: 16 }, children: t('mwOffline') }), _jsx(UnsavedChangesGuard, {}), _jsx(Ctx.Provider, { value: ctx, children: _jsx(PageBoundary, { title: t('pageCrashedTitle'), message: t('pageCrashed'), retry: t('retry'), children: _jsx(Outlet, { context: ctx }) }, location.pathname) })] })] }));
}
