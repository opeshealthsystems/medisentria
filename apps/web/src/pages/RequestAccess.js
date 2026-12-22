import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { PageHero, RingLines } from '../components/PageHero';
import { useSession } from '../session';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { accessText } from '../accessText';
import './access.css';
const pad = (n) => String(n).padStart(2, '0');
/**
 * Explains how access is obtained. There is no sign-up here: accounts are issued by the organisation and access is
 * granted by approval, so this page shows no form and collects nothing.
 */
export function RequestAccess() {
    const { lang } = useSession();
    const a = (k, v) => accessText(lang, k, v);
    usePublicTitle(a('ra.title'));
    return (_jsxs(PublicShell, { children: [_jsx(PageHero, { id: "ra-title", title: a('ra.title'), lead: a('ra.lead'), art: _jsx(RingLines, {}), caption: a('ra.figCaption') }), _jsx("section", { className: "p-surface-paper p-section", "aria-labelledby": "ra-how", children: _jsxs("div", { className: "p-container", children: [_jsx("h2", { id: "ra-how", className: "p-h2", children: a('ra.howTitle') }), _jsx("ol", { className: "ra-steps", children: [1, 2, 3, 4].map((n) => (_jsxs("li", { className: "ra-step", children: [_jsx("span", { className: "ra-num p-num", "aria-hidden": "true", children: pad(n) }), _jsx("p", { className: "sr-only", children: a('ra.step', { n }) }), _jsx("h3", { className: "p-h3", children: a(`ra.s${n}.title`) }), _jsx("p", { children: a(`ra.s${n}.body`) })] }, n))) })] }) }), _jsx("section", { className: "p-surface-bone p-section", "aria-labelledby": "ra-prep", children: _jsxs("div", { className: "p-container p-grid-12", children: [_jsxs("div", { className: "p-col-4-lg ra-prep-intro", children: [_jsx("h2", { id: "ra-prep", className: "p-h2", children: a('ra.prepTitle') }), _jsxs(Link, { className: "p-link", to: PUBLIC_PATHS.audience, children: [a('ra.rolesLink'), " ", _jsx(ArrowRight, { size: 16, "aria-hidden": "true", focusable: "false" })] })] }), _jsx("ul", { className: "ra-prep p-col-8-lg", children: [1, 2, 3].map((n) => (_jsxs("li", { children: [_jsx("h3", { className: "p-h3", children: a(`ra.prep${n}.title`) }), _jsx("p", { children: a(`ra.prep${n}.body`) })] }, n))) })] }) }), _jsx("section", { className: "p-surface-paper p-section", "aria-labelledby": "ra-why", children: _jsxs("div", { className: "p-container p-grid-12", children: [_jsxs("div", { className: "p-col-6-lg ra-stack", children: [_jsx("h2", { id: "ra-why", className: "p-h2", children: a('ra.whyTitle') }), _jsx("p", { className: "p-lead", children: a('ra.why') })] }), _jsxs("div", { className: "p-col-6-lg ra-notsure", children: [_jsx("h3", { className: "p-h3", children: a('ra.notSureTitle') }), _jsx("p", { children: a('ra.notSureBody') })] })] }) }), _jsx("section", { className: "p-surface-ink p-section", "aria-labelledby": "ra-have", children: _jsxs("div", { className: "p-container ra-cta", children: [_jsxs("div", { className: "ra-stack", children: [_jsx("h2", { id: "ra-have", className: "p-h2", children: a('ra.haveTitle') }), _jsx("p", { className: "p-lead p-muted", children: a('ra.haveBody') })] }), _jsxs(Link, { className: "p-btn p-btn--primary p-on-ink", to: SIGN_IN_PATH, children: [a('ra.signIn'), " ", _jsx(ArrowRight, { size: 18, "aria-hidden": "true", focusable: "false" })] })] }) })] }));
}
