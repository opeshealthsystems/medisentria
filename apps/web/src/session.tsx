import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, decodeSubject, getToken, setToken } from './api';
import { translate, type Key, type Lang } from './i18n';

interface Session {
  lang: Lang; setLang: (l: Lang) => void; t: (k: Key, v?: Record<string, string | number>) => string;
  token: string | null; subject: string | null; roles: string[]; ready: boolean;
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
  const [ready, setReady] = useState(false);

  const setLang = useCallback((l: Lang) => { localStorage.setItem('medisentria.lang', l); setLangState(l); }, []);
  useEffect(() => { document.documentElement.lang = lang; }, [lang]);

  useEffect(() => {
    let cancelled = false;
    setReady(false);
    if (!token) { setRoles([]); setReady(true); return; }
    api<{ subject: string; roles: string[] }>('GET', '/access/me')
      .then((me) => { if (!cancelled) setRoles(me.roles); })
      .catch(() => { if (!cancelled) setRoles([]); })
      .finally(() => { if (!cancelled) setReady(true); });
    return () => { cancelled = true; };
  }, [token]);

  const value = useMemo<Session>(() => ({
    lang, setLang, t: (k, v) => translate(lang, k, v), token, subject: token ? decodeSubject(token) : null, roles, ready,
    signIn: (raw) => {
      const clean = raw.trim();
      if (!decodeSubject(clean)) return false;
      setToken(clean); setTokenState(clean); return true;
    },
    signOut: () => { setToken(null); setTokenState(null); setRoles([]); },
  }), [lang, setLang, token, roles, ready]);

  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}
