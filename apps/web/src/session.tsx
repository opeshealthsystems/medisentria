import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { api, ApiError, decodeName, decodeSubject, getToken, onSessionExpired, setToken } from './api';
import { endProviderSession, isCitizenSession, oidcConfigured, RETURN_KEY, setCitizenSession } from './oidc';
import { inCitizenApp, CITIZEN_PATH, SIGN_IN_PATH } from './routes';
import { clearUnsaved } from './hooks/unsavedRegistry';
import { translate, type Key, type Lang } from './i18n';
import { DEFAULT_PROFILE, loadProfile, type CountryProfile } from './profile';

interface Session {
  /** The installation's country and data controller. */
  profile: CountryProfile;
  lang: Lang; setLang: (l: Lang) => void; t: (k: Key, v?: Record<string, string | number>) => string;
  token: string | null; subject: string | null; /** What to call the person on screen: their name, or the account when the provider gives none. */ displayName: string; roles: string[]; capabilities: string[]; ready: boolean; unreachable: boolean; can: (key: string) => boolean;
  signIn: (token: string) => boolean; signOut: () => void;
  /** True after an explicit sign-out: the shell then goes to sign-in without a returnTo. */
  signedOut: boolean;
}

const Ctx = createContext<Session | null>(null);
export const useSession = (): Session => {
  const v = useContext(Ctx);
  if (!v) throw new Error('No session');
  return v;
};

export function SessionProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<Lang>(() => (localStorage.getItem('medisentria.lang') === 'fr' ? 'fr' : 'en'));
  const [token, setTokenState] = useState<string | null>(getToken());
  const [roles, setRoles] = useState<string[]>([]);
  const [capabilities, setCapabilities] = useState<string[]>([]);
  const [ready, setReady] = useState(false), [answeredAs, setAnsweredAs] = useState<boolean | null>(null);
  const [unreachable, setUnreachable] = useState(false);
  const [signedOut, setSignedOut] = useState(false);
  const navigate = useNavigate();
  // A citizen's sign-in has no staff rights to ask for: the server refuses it on every staff address, this question included.
  const citizen = inCitizenApp(useLocation().pathname) || isCitizenSession();
  const [profile, setProfile] = useState<CountryProfile>(DEFAULT_PROFILE);
  useEffect(() => { let off = false; void loadProfile().then((p) => { if (!off) setProfile(p); }); return () => { off = true; }; }, []);

  // Any 401 during use: api() has already cleared the token, set the notice and aborted in-flight requests. Drop all
  // session state (the shell unmounts the page, so page state goes with it) and send the person to sign-in, keeping where they were.
  useEffect(() => {
    onSessionExpired(() => {
      clearUnsaved();
      setTokenState(null); setRoles([]); setCapabilities([]); setSignedOut(false);
      const here = window.location.pathname;
      if (here !== SIGN_IN_PATH) navigate(`${SIGN_IN_PATH}?returnTo=${encodeURIComponent(here)}`, { replace: true });
    });
    return () => onSessionExpired(null);
  }, [navigate]);

  const setLang = useCallback((l: Lang) => { localStorage.setItem('medisentria.lang', l); setLangState(l); }, []);
  useEffect(() => { document.documentElement.lang = lang; }, [lang]);

  useEffect(() => {
    let cancelled = false;
    setReady(false); setUnreachable(false); setAnsweredAs(citizen);
    if (!token || citizen) { setRoles([]); setCapabilities([]); setReady(true); return; }
    api<{ subject: string; roles: string[]; capabilities: string[] }>('GET', '/access/me')
      .then((me) => { if (!cancelled) { setRoles(me.roles); setCapabilities(me.capabilities ?? []); } })
      .catch((e) => {
        if (cancelled) return;
        setRoles([]); setCapabilities([]);
        // Cannot reach the server (or it is down): keep the token and say so. Any other refusal means the session is not valid.
        if (e instanceof ApiError && (e.status === 0 || e.status >= 500)) { setUnreachable(true); return; }
        sessionStorage.setItem('medisentria.notice', 'sessionEnded');
        setToken(null); setTokenState(null);
      })
      .finally(() => { if (!cancelled) setReady(true); });
    return () => { cancelled = true; };
  }, [token, citizen]);

  const value = useMemo<Session>(() => ({
    lang, setLang, t: (k, v) => translate(lang, k, { country: lang === 'fr' ? profile.countryNameFr : profile.countryNameEn, timezone: profile.timezone, currency: profile.currency, ...v }), profile, token, subject: token ? decodeSubject(token) : null, displayName: decodeName(token) ?? (token ? decodeSubject(token) : null) ?? '', roles, capabilities, ready: ready && answeredAs === citizen, unreachable, can: (k) => capabilities.includes(k),
    signIn: (raw) => {
      const clean = raw.trim();
      if (!decodeSubject(clean)) return false;
      setToken(clean); setTokenState(clean); setSignedOut(false); return true;
    },
    signOut: () => {
      // No self-service revoke endpoint exists on the server (identity revocations are an administrator containment action),
      // so sign-out ends the browser session and, when an identity provider is configured, its session too.
      const wasCitizen = isCitizenSession() || inCitizenApp(window.location.pathname);
      clearUnsaved(); setCitizenSession(false);
      if (!wasCitizen) sessionStorage.setItem('medisentria.notice', 'signedOut');
      setSignedOut(true);
      setToken(null); setTokenState(null); setRoles([]); setCapabilities([]); localStorage.removeItem('medisentria.lastRoute');
      navigate(wasCitizen ? CITIZEN_PATH : SIGN_IN_PATH, { replace: true });
      if (oidcConfigured(wasCitizen)) { if (wasCitizen) sessionStorage.setItem(RETURN_KEY, CITIZEN_PATH); void endProviderSession(wasCitizen).catch(() => undefined); }
    },
    signedOut,
  }), [lang, setLang, token, roles, capabilities, ready, answeredAs, citizen, unreachable, signedOut, navigate, profile]);

  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}
