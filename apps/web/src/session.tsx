import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, ApiError, decodeSubject, getToken, setToken } from './api';
import { translate, type Key, type Lang } from './i18n';

interface Session {
  lang: Lang; setLang: (l: Lang) => void; t: (k: Key, v?: Record<string, string | number>) => string;
  token: string | null; subject: string | null; roles: string[]; capabilities: string[]; ready: boolean; unreachable: boolean; can: (key: string) => boolean;
  signIn: (token: string) => boolean; signOut: () => void;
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
  const [ready, setReady] = useState(false);
  const [unreachable, setUnreachable] = useState(false);

  const setLang = useCallback((l: Lang) => { localStorage.setItem('medisentria.lang', l); setLangState(l); }, []);
  useEffect(() => { document.documentElement.lang = lang; }, [lang]);

  useEffect(() => {
    let cancelled = false;
    setReady(false); setUnreachable(false);
    if (!token) { setRoles([]); setCapabilities([]); setReady(true); return; }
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
  }, [token]);

  const value = useMemo<Session>(() => ({
    lang, setLang, t: (k, v) => translate(lang, k, v), token, subject: token ? decodeSubject(token) : null, roles, capabilities, ready, unreachable, can: (k) => capabilities.includes(k),
    signIn: (raw) => {
      const clean = raw.trim();
      if (!decodeSubject(clean)) return false;
      setToken(clean); setTokenState(clean); return true;
    },
    signOut: () => { setToken(null); setTokenState(null); setRoles([]); setCapabilities([]); localStorage.removeItem('medisentria.lastRoute'); },
  }), [lang, setLang, token, roles, capabilities, ready, unreachable]);

  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}
