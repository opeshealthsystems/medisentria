import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Search, X } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { PageHero, HelixLines } from '../components/PageHero';
import { useSession } from '../session';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { AUDIENCE_GROUP_IDS, AUDIENCE_ROLES, audienceRoleCount } from '../audience';
import { audienceText } from '../audienceText';
import { label, ROLE_LABELS } from '../labels';
import './audience.css';
/** Lower case without accents, so "sage-femme" and "Sage-Femme" and "sage femme" all match. */
const fold = (s) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[-_]/g, ' ');
const pad = (n) => String(n).padStart(2, '0');
export function WhoItIsFor() {
    const { lang } = useSession();
    const a = (k, v) => audienceText(lang, k, v);
    usePublicTitle(a('aud.title'));
    const [query, setQuery] = useState('');
    const text = (id) => ({ name: a(`aud.g.${id}.name`), does: a(`aud.g.${id}.does`), sees: a(`aud.g.${id}.sees`) });
    const shown = useMemo(() => {
        const q = fold(query.trim());
        return AUDIENCE_GROUP_IDS.map((id, index) => {
            const roles = AUDIENCE_ROLES[id].map((r) => ({ key: r, name: label(ROLE_LABELS, r, lang) }));
            if (!q)
                return { id, index, roles };
            const t = text(id);
            if (fold(`${t.name} ${t.does} ${t.sees}`).includes(q))
                return { id, index, roles };
            const hits = roles.filter((r) => fold(r.name).includes(q));
            return hits.length ? { id, index, roles: hits } : null;
        }).filter((g) => g !== null);
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [query, lang]);
    return (_jsxs(PublicShell, { children: [_jsx(PageHero, { id: "aud-title", title: a('aud.title'), lead: a('aud.lead'), art: _jsx(HelixLines, {}), caption: a('aud.figCaption') }), _jsx("section", { className: "p-surface-bone p-section--tight wi-tools", "aria-labelledby": "wi-tools-title", children: _jsxs("div", { className: "p-container p-grid-12", children: [_jsxs("div", { className: "p-col-5-lg wi-search", children: [_jsx("h2", { id: "wi-tools-title", className: "wi-label", children: a('aud.filterLabel') }), _jsxs("div", { className: "wi-search-row", children: [_jsx(Search, { size: 20, "aria-hidden": "true", focusable: "false", className: "wi-search-icon" }), _jsx("input", { id: "wi-q", type: "search", value: query, onChange: (e) => setQuery(e.target.value), autoComplete: "off", spellCheck: false, "aria-labelledby": "wi-tools-title", "aria-describedby": "wi-q-hint wi-status" }), query && _jsxs("button", { type: "button", className: "wi-clear", onClick: () => setQuery(''), children: [_jsx(X, { size: 20, "aria-hidden": "true", focusable: "false" }), _jsx("span", { className: "sr-only", children: a('aud.clear') })] })] }), _jsx("p", { id: "wi-q-hint", className: "p-small p-muted", children: a('aud.filterHint') }), _jsx("p", { id: "wi-status", className: "p-small wi-status p-num", role: "status", "aria-live": "polite", children: query.trim() ? a('aud.shown', { n: shown.length, total: AUDIENCE_GROUP_IDS.length }) : a('aud.counts', { groups: AUDIENCE_GROUP_IDS.length, roles: audienceRoleCount() }) })] }), shown.length > 0 && (_jsxs("nav", { className: "p-col-7-lg wi-jump", "aria-labelledby": "wi-jump-title", children: [_jsx("h2", { id: "wi-jump-title", className: "wi-label", children: a('aud.jump') }), _jsx("ol", { children: shown.map(({ id, index }) => _jsx("li", { children: _jsxs("a", { href: `#aud-${id}`, children: [_jsx("span", { className: "wi-index p-num", "aria-hidden": "true", children: pad(index + 1) }), text(id).name] }) }, id)) })] }))] }) }), _jsx("div", { className: "p-surface-paper p-section", children: _jsxs("div", { className: "p-container", children: [shown.length === 0 ? (_jsxs("div", { className: "wi-empty", children: [_jsx("p", { className: "p-lead", children: a('aud.empty') }), _jsx("button", { type: "button", className: "p-btn p-btn--ghost", onClick: () => setQuery(''), children: a('aud.clear') })] })) : (_jsx("ol", { className: "wi-list", children: shown.map(({ id, index, roles }) => {
                                const t = text(id);
                                return (_jsxs("li", { id: `aud-${id}`, className: "wi-group", children: [_jsxs("div", { className: "wi-head", children: [_jsx("span", { className: "wi-index wi-index--big p-num", "aria-hidden": "true", children: pad(index + 1) }), _jsx("h3", { className: "p-h3", children: t.name })] }), _jsxs("div", { className: "wi-body", children: [_jsx("p", { children: t.does }), _jsxs("p", { className: "wi-sees", children: [_jsx("span", { className: "wi-label", children: a('aud.seesTitle') }), t.sees] }), _jsxs("div", { children: [_jsxs("p", { className: "wi-label", children: [a('aud.rolesTitle'), " \u00B7 ", roles.length === 1 ? a('aud.rolesCountOne') : a('aud.rolesCount', { n: roles.length })] }), _jsx("ul", { className: "wi-roles", children: roles.map((r) => _jsx("li", { children: r.name }, r.key)) })] })] })] }, id));
                            }) })), _jsx("p", { className: "p-small p-muted wi-note", children: a('aud.systemsNote') })] }) }), _jsx("section", { className: "p-surface-bone p-section", "aria-labelledby": "wi-safe", children: _jsxs("div", { className: "p-container p-grid-12", children: [_jsx("h2", { id: "wi-safe", className: "p-h2 p-col-4-lg", children: a('aud.safeTitle') }), _jsx("ol", { className: "wi-safe p-col-8-lg", children: [1, 2, 3, 4].map((n) => _jsxs("li", { children: [_jsx("span", { className: "wi-num p-num", "aria-hidden": "true", children: pad(n) }), _jsx("p", { children: a(`aud.safe${n}`) })] }, n)) })] }) }), _jsx("section", { className: "p-surface-ink p-section", "aria-labelledby": "wi-access", children: _jsxs("div", { className: "p-container wi-cta", children: [_jsxs("div", { className: "wi-stack", children: [_jsx("h2", { id: "wi-access", className: "p-h2", children: a('aud.accessTitle') }), _jsx("p", { className: "p-lead p-muted", children: a('aud.accessBody') })] }), _jsxs("div", { className: "wi-cta-actions", children: [_jsxs(Link, { className: "p-btn p-btn--primary p-on-ink", to: PUBLIC_PATHS.access, children: [a('aud.accessCta'), " ", _jsx(ArrowRight, { size: 18, "aria-hidden": "true", focusable: "false" })] }), _jsx(Link, { className: "p-btn p-btn--ghost p-on-ink", to: SIGN_IN_PATH, children: a('aud.signIn') })] })] }) })] }));
}
