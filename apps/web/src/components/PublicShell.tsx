import { useEffect, type ReactNode } from 'react';
import '../public-header.css';
import { Link, NavLink } from 'react-router-dom';
import { pubText, type PubKey } from '../publicText';
import { useSession } from '../session';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';

/** Translator for the public pages (landing and sign-in family). */
export function usePub(): (key: PubKey) => string {
  const { lang } = useSession();
  return (key) => pubText(lang, key);
}

/** Sets the browser tab title for a public page. */
export function usePublicTitle(title: string): void {
  const { t } = useSession();
  useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
}

export function LanguageSwitch() {
  const { lang, setLang } = useSession();
  const p = usePub();
  return (
    <div className="lang" role="group" aria-label={p('pub.language')}>
      {(['en', 'fr'] as const).map((l) => <button key={l} type="button" lang={l} className={`btn small${lang === l ? ' active' : ''}`} aria-pressed={lang === l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>)}
    </div>
  );
}

/** Shared frame for the public landing page: skip link, header with language and sign-in, main, footer with the pilot notice. */
export function PublicShell({ children, showSignIn = true }: { children: ReactNode; showSignIn?: boolean }) {
  const { t } = useSession();
  const p = usePub();
  return (
    <div className="public">
      <a className="skip" href="#main">{p('pub.skip')}</a>
      <header className="public-header">
        <Link className="public-brand" to="/" aria-label={p('pub.home')}>{t('appName')}</Link>
        <nav className="public-nav" aria-label={p('pub.navLabel')}>
          <NavLink to={PUBLIC_PATHS.about}>{p('pub.navAbout')}</NavLink>
          <NavLink to={PUBLIC_PATHS.monitor}>{p('pub.navMonitor')}</NavLink>
          <NavLink to={PUBLIC_PATHS.audience}>{p('pub.navWho')}</NavLink>
        </nav>
        <LanguageSwitch />
        {showSignIn && <Link className="btn" to={SIGN_IN_PATH}>{p('pub.signIn')}</Link>}
      </header>
      <main id="main" tabIndex={-1} className="public-main">{children}</main>
      <footer className="public-footer">
        <p><strong>{t('appName')}</strong> · {p('pub.footerPilot')}</p>
        <p>{p('pub.footerNoData')}</p>
      </footer>
    </div>
  );
}
