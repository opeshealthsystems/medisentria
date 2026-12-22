import { jsx as _jsx, jsxs as _jsxs, Fragment as _Fragment } from "react/jsx-runtime";
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, ArrowLeft, CheckCircle2, FlaskConical, KeyRound, LifeBuoy, LogIn, LogOut, ShieldCheck, UserPlus, XCircle } from 'lucide-react';
import { Field, Form, Notice } from '../components/ui';
import { LanguageSwitch, usePub, usePublicTitle } from '../components/PublicShell';
import { Logo } from '../components/Seal';
import { SentinelScene } from '../components/SentinelScene';
import { useAuthText } from '../authText';
import { useSession } from '../session';
import { RETURN_KEY, beginSignIn, completeSignIn, isLocalTestIssuer, oidcConfigured, tokenPasteAllowed } from '../oidc';
import '../auth.css';
const readNotice = () => {
    const v = sessionStorage.getItem('medisentria.notice');
    return v === 'sessionEnded' || v === 'signedOut' ? v : null;
};
const ICONS = { warning: AlertTriangle, success: CheckCircle2, error: XCircle, info: ShieldCheck, danger: XCircle };
/** Shared Notice with a leading icon so meaning never rests on colour alone. */
function AuthNotice({ kind, role, label, icon, children }) {
    const I = ICONS[kind];
    return _jsx(Notice, { kind: kind, role: role, label: label, children: _jsxs("div", { className: "auth-notice", children: [_jsx("span", { className: "auth-notice-icon", children: icon ?? _jsx(I, { size: 20, "aria-hidden": "true", focusable: "false" }) }), _jsx("div", { className: "auth-notice-body", children: children })] }) });
}
/**
 * Sign-in page. The identity provider authenticates; the server decides what the person may do on every request.
 * onCallbackDone is called once a one-time code from the provider has been exchanged and the fresh token stored
 * (this also covers re-verification for a sensitive action, when an older token still exists).
 */
export function SignIn({ onCallbackDone } = {}) {
    const { t, signIn } = useSession();
    const p = usePub();
    const a = useAuthText();
    const [token, setToken] = useState('');
    const [bad, setBad] = useState(false);
    const [failed, setFailed] = useState(false);
    const [busy, setBusy] = useState(false);
    const oidc = oidcConfigured();
    const tokenPaste = !oidc && tokenPasteAllowed();
    const testProvider = oidc && isLocalTestIssuer();
    usePublicTitle(t('signInTitle'));
    const [notice] = useState(readNotice);
    useEffect(() => { sessionStorage.removeItem('medisentria.notice'); }, []);
    useEffect(() => {
        // Returning from the identity provider: exchange the one-time code once, then drop it from the address bar.
        const params = new URLSearchParams(window.location.search);
        if (!oidc || !params.has('code'))
            return;
        window.history.replaceState(null, '', window.location.pathname);
        setBusy(true);
        completeSignIn(params).then((tok) => { if (signIn(tok))
            onCallbackDone?.();
        else
            setFailed(true); }).catch(() => setFailed(true)).finally(() => setBusy(false));
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);
    const start = () => {
        setFailed(false);
        setBusy(true);
        const back = new URLSearchParams(window.location.search).get('returnTo');
        if (back)
            sessionStorage.setItem(RETURN_KEY, back);
        beginSignIn().catch(() => { setFailed(true); setBusy(false); });
    };
    const icon = { size: 20, 'aria-hidden': true, focusable: false };
    return (_jsxs("div", { className: "auth", children: [_jsxs("aside", { className: "auth-aside", children: [_jsx(Link, { to: "/", "aria-label": p('pub.home'), className: "auth-logo", children: _jsx(Logo, { variant: "dark", markSize: 36, tagline: false }) }), _jsx(SentinelScene, { variant: "band" }), _jsxs("div", { className: "auth-aside-body", children: [_jsx(SentinelScene, { variant: "panel" }), _jsx("p", { className: "auth-statement", children: a('auth.statement') }), _jsx("p", { className: "auth-statement-sub", children: a('auth.statementSub') })] }), _jsxs("p", { className: "auth-aside-foot", children: [_jsx(FlaskConical, { ...icon }), _jsx("span", { children: p('pub.footerPilot') })] })] }), _jsxs("main", { className: "auth-main", id: "main", children: [_jsxs("div", { className: "auth-top", children: [_jsxs(Link, { className: "auth-link", to: "/", children: [_jsx(ArrowLeft, { ...icon }), p('pub.siBack')] }), _jsx(LanguageSwitch, {})] }), _jsxs("div", { className: "auth-content", children: [_jsx("p", { className: "auth-eyebrow", children: a('auth.eyebrow') }), _jsx("h1", { children: p('pub.siTitle') }), notice === 'sessionEnded' && _jsxs(AuthNotice, { kind: "warning", label: p('pub.siEnded'), children: [_jsx("strong", { className: "auth-notice-title", children: a('auth.endedTitle') }), _jsxs("p", { children: [t('sessionEnded'), " ", a('auth.endedLead')] })] }), notice === 'signedOut' && _jsxs(AuthNotice, { kind: "success", label: p('pub.siSignedOut'), icon: _jsx(LogOut, { ...icon }), children: [_jsxs("strong", { className: "auth-notice-title", children: [p('pub.siSignedOut'), "."] }), _jsx("p", { children: a('auth.signedOutLead') })] }), testProvider && _jsxs(AuthNotice, { kind: "warning", role: "note", icon: _jsx(FlaskConical, { ...icon }), children: [_jsx("span", { className: "auth-tag", children: a('auth.testInfra') }), _jsx("p", { children: a('auth.testLead') })] }), oidc ? (_jsxs(_Fragment, { children: [_jsx("p", { className: "auth-lead", children: p('pub.siBody') }), _jsxs("button", { className: "btn primary auth-button", disabled: busy, onClick: start, children: [_jsx(LogIn, { ...icon }), busy ? t('signingIn') : p('pub.siButton')] }), _jsxs("p", { className: "auth-hint", children: [_jsx(ShieldCheck, { ...icon }), _jsx("span", { children: p('pub.siSecure') })] })] })) : tokenPaste ? (_jsxs("div", { className: "test-box", children: [_jsxs("span", { className: "auth-tag", children: [_jsx(KeyRound, { size: 14, "aria-hidden": "true", focusable: "false" }), " ", a('auth.testOnly')] }), _jsxs("p", { className: "auth-lead", children: [_jsxs("strong", { children: [p('pub.siTokenTitle'), "."] }), " ", a('auth.tokenLead')] }), _jsx(Form, { busy: false, submitLabel: t('signIn'), onSubmit: () => setBad(!signIn(token)), children: _jsx(Field, { label: t('token'), children: (id) => _jsx("textarea", { id: id, rows: 4, value: token, onChange: (e) => setToken(e.target.value), autoComplete: "off", spellCheck: false, required: true }) }) })] })) : _jsx("p", { className: "auth-lead", children: t('signInUnavailable') }), failed && _jsx(AuthNotice, { kind: "error", children: t('signInFailed') }), bad && _jsx(AuthNotice, { kind: "error", children: t('invalidToken') }), _jsxs("div", { className: "auth-links", children: [_jsxs(Link, { className: "auth-link", to: "/request-access", children: [_jsx(UserPlus, { ...icon }), a('auth.requestLink')] }), _jsxs("span", { className: "auth-hint auth-help", children: [_jsx(LifeBuoy, { ...icon }), _jsx("span", { children: p('pub.siHelp') })] })] }), _jsxs("p", { className: "auth-hint auth-pilot", children: [_jsx(FlaskConical, { ...icon }), _jsx("span", { children: p('pub.footerPilot') })] })] })] })] }));
}
