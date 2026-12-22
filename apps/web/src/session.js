import { jsx as _jsx } from "react/jsx-runtime";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, ApiError, decodeSubject, getToken, onSessionExpired, setToken } from './api';
import { endProviderSession, oidcConfigured } from './oidc';
import { SIGN_IN_PATH } from './routes';
import { clearUnsaved } from './hooks/unsavedRegistry';
import { translate } from './i18n';
const Ctx = createContext(null);
export const useSession = () => {
    const v = useContext(Ctx);
    if (!v)
        throw new Error('No session');
    return v;
};
export function SessionProvider({ children }) {
    const [lang, setLangState] = useState(() => (localStorage.getItem('medisentria.lang') === 'fr' ? 'fr' : 'en'));
    const [token, setTokenState] = useState(getToken());
    const [roles, setRoles] = useState([]);
    const [capabilities, setCapabilities] = useState([]);
    const [ready, setReady] = useState(false);
    const [unreachable, setUnreachable] = useState(false);
    const [signedOut, setSignedOut] = useState(false);
    const navigate = useNavigate();
    // Any 401 during use: api() has already cleared the token, set the notice and aborted in-flight requests. Drop all
    // session state (the shell unmounts the page, so page state goes with it) and send the person to sign-in, keeping where they were.
    useEffect(() => {
        onSessionExpired(() => {
            clearUnsaved();
            setTokenState(null);
            setRoles([]);
            setCapabilities([]);
            setSignedOut(false);
            const here = window.location.pathname;
            if (here !== SIGN_IN_PATH)
                navigate(`${SIGN_IN_PATH}?returnTo=${encodeURIComponent(here)}`, { replace: true });
        });
        return () => onSessionExpired(null);
    }, [navigate]);
    const setLang = useCallback((l) => { localStorage.setItem('medisentria.lang', l); setLangState(l); }, []);
    useEffect(() => { document.documentElement.lang = lang; }, [lang]);
    useEffect(() => {
        let cancelled = false;
        setReady(false);
        setUnreachable(false);
        if (!token) {
            setRoles([]);
            setCapabilities([]);
            setReady(true);
            return;
        }
        api('GET', '/access/me')
            .then((me) => { if (!cancelled) {
            setRoles(me.roles);
            setCapabilities(me.capabilities ?? []);
        } })
            .catch((e) => {
            if (cancelled)
                return;
            setRoles([]);
            setCapabilities([]);
            // Cannot reach the server (or it is down): keep the token and say so. Any other refusal means the session is not valid.
            if (e instanceof ApiError && (e.status === 0 || e.status >= 500)) {
                setUnreachable(true);
                return;
            }
            sessionStorage.setItem('medisentria.notice', 'sessionEnded');
            setToken(null);
            setTokenState(null);
        })
            .finally(() => { if (!cancelled)
            setReady(true); });
        return () => { cancelled = true; };
    }, [token]);
    const value = useMemo(() => ({
        lang, setLang, t: (k, v) => translate(lang, k, v), token, subject: token ? decodeSubject(token) : null, roles, capabilities, ready, unreachable, can: (k) => capabilities.includes(k),
        signIn: (raw) => {
            const clean = raw.trim();
            if (!decodeSubject(clean))
                return false;
            setToken(clean);
            setTokenState(clean);
            setSignedOut(false);
            return true;
        },
        signOut: () => {
            // No self-service revoke endpoint exists on the server (identity revocations are an administrator containment action),
            // so sign-out ends the browser session and, when an identity provider is configured, its session too.
            clearUnsaved();
            sessionStorage.setItem('medisentria.notice', 'signedOut');
            setSignedOut(true);
            setToken(null);
            setTokenState(null);
            setRoles([]);
            setCapabilities([]);
            localStorage.removeItem('medisentria.lastRoute');
            navigate(SIGN_IN_PATH, { replace: true });
            if (oidcConfigured())
                void endProviderSession().catch(() => undefined);
        },
        signedOut,
    }), [lang, setLang, token, roles, capabilities, ready, unreachable, signedOut, navigate]);
    return _jsx(Ctx.Provider, { value: value, children: children });
}
