import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Link } from 'react-router-dom';
import { PublicShell, usePub, usePublicTitle } from '../components/PublicShell';
import { SIGN_IN_PATH } from '../routes';
/**
 * Public "page not found". Not wired to the router on purpose: for a signed-out visitor an unknown address still goes to sign-in
 * (existing, tested behaviour), and a signed-in person keeps the in-app NotFound. Use it where a public page needs a clear dead end.
 */
export function PublicNotFound() {
    const p = usePub();
    usePublicTitle(p('pub.nfTitle'));
    return (_jsx(PublicShell, { children: _jsx("section", { className: "p-section", children: _jsxs("div", { className: "p-container p-stack-6", style: { maxWidth: '44rem', marginInline: 0 }, children: [_jsx("p", { className: "p-kicker", children: "404" }), _jsx("h1", { className: "p-display", children: p('pub.nfTitle') }), _jsx("p", { className: "p-lead p-muted", children: p('pub.nfBody') }), _jsxs("div", { style: { display: 'flex', flexWrap: 'wrap', gap: 'var(--p-s-3)' }, children: [_jsx(Link, { className: "p-btn p-btn--primary", to: "/", children: p('pub.nfHome') }), _jsx(Link, { className: "p-btn p-btn--ghost", to: SIGN_IN_PATH, children: p('pub.signIn') })] })] }) }) }));
}
