import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, useLocation } from 'react-router-dom';
import { Menu, X } from 'lucide-react';
import '../public.css';
import '../public-header.css';
import { pubText } from '../publicText';
import { useSession } from '../session';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { Logo } from './Seal';
/** Request-access page path. Agent 5 registers it in routes.ts; kept local so this shell has no dependency on that edit. */
const REQUEST_ACCESS_PATH = '/request-access';
/** Translator for the public pages (landing, information pages and the sign-in family). */
export function usePub() {
    const { lang } = useSession();
    return (key) => pubText(lang, key);
}
/** Sets the browser tab title for a public page. */
export function usePublicTitle(title) {
    const { t } = useSession();
    useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
}
/** EN / FR segmented control. Inherits its colours (currentColor), so it works on paper and on ink. */
export function LanguageSwitch() {
    const { lang, setLang } = useSession();
    const p = usePub();
    return (_jsx("div", { className: "p-lang", role: "group", "aria-label": p('pub.language'), children: ['en', 'fr'].map((l) => (_jsx("button", { type: "button", lang: l, className: "p-lang__btn", "aria-pressed": lang === l, onClick: () => setLang(l), children: l.toUpperCase() }, l))) }));
}
/**
 * Frame for every public page: skip link, header, main, footer with the pilot notice.
 * tone 'dark' puts the header on ink (use when the page opens with an ink hero); 'light' (default) uses paper.
 */
export function PublicShell({ children, showSignIn = true, tone = 'light' }) {
    const p = usePub();
    const [open, setOpen] = useState(false);
    const button = useRef(null);
    const location = useLocation();
    useEffect(() => { setOpen(false); }, [location.pathname]);
    useEffect(() => {
        if (!open)
            return;
        const onKey = (e) => { if (e.key === 'Escape') {
            setOpen(false);
            button.current?.focus();
        } };
        document.addEventListener('keydown', onKey);
        return () => document.removeEventListener('keydown', onKey);
    }, [open]);
    const links = [
        [PUBLIC_PATHS.about, 'pub.navAbout'], [PUBLIC_PATHS.monitor, 'pub.navMonitor'], [PUBLIC_PATHS.audience, 'pub.navWho'], [REQUEST_ACCESS_PATH, 'pub.navAccess'],
    ];
    return (_jsxs("div", { className: "public", children: [_jsx("a", { className: "skip", href: "#main", children: p('pub.skip') }), _jsx("header", { className: "public-header", "data-tone": tone, "data-open": open, children: _jsxs("div", { className: "p-container public-header__bar", children: [_jsx(Link, { className: "public-header__brand", to: "/", children: _jsx(Logo, { variant: tone === 'dark' ? 'dark' : 'light', tagline: p('pub.tagline') }) }), _jsx("nav", { id: "public-menu", className: "public-nav", "aria-label": p('pub.navLabel'), children: links.map(([to, key]) => _jsx(NavLink, { to: to, children: p(key) }, to)) }), _jsx("div", { className: "public-header__lang", children: _jsx(LanguageSwitch, {}) }), showSignIn && _jsx(Link, { className: "p-btn p-btn--ghost public-header__cta", to: SIGN_IN_PATH, children: p('pub.signIn') }), _jsxs("button", { ref: button, type: "button", className: "public-header__menu", "aria-expanded": open, "aria-controls": "public-menu", onClick: () => setOpen(!open), children: [open ? _jsx(X, { size: 22, "aria-hidden": "true", focusable: "false" }) : _jsx(Menu, { size: 22, "aria-hidden": "true", focusable: "false" }), _jsx("span", { className: "sr-only", children: open ? p('pub.menuClose') : p('pub.menuOpen') })] })] }) }), _jsx("main", { id: "main", tabIndex: -1, className: "public-main", children: children }), _jsx("footer", { className: "public-footer p-surface-ink", children: _jsxs("div", { className: "p-container public-footer__inner", children: [_jsxs("div", { className: "public-footer__brand", children: [_jsx(Logo, { variant: "dark", tagline: false }), _jsx("p", { className: "p-small p-muted", children: p('pub.footerLang') })] }), _jsxs("nav", { className: "public-footer__nav", "aria-label": p('pub.footerNav'), children: [links.map(([to, key]) => _jsx(Link, { to: to, children: p(key) }, to)), showSignIn && _jsx(Link, { to: SIGN_IN_PATH, children: p('pub.signIn') })] }), _jsxs("div", { className: "public-footer__notice p-small", children: [_jsx("p", { children: p('pub.footerPilot') }), _jsx("p", { children: p('pub.footerNoData') })] })] }) })] }));
}
