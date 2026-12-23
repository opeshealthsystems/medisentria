import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, NavLink, useLocation } from 'react-router-dom';
import { Menu, X } from 'lucide-react';
import '../public.css';
import '../public-header.css';
import { pubText, type PubKey } from '../publicText';
import { useSession } from '../session';
import { PUBLIC_PATHS } from '../routes';
import { SignInLink } from './SignInLink';
import { Logo } from './Seal';

/** Request-access page path. Agent 5 registers it in routes.ts; kept local so this shell has no dependency on that edit. */
const REQUEST_ACCESS_PATH = '/request-access';

/** Translator for the public pages (landing, information pages and the sign-in family). */
export function usePub(): (key: PubKey) => string {
  const { lang } = useSession();
  return (key) => pubText(lang, key);
}

/** Sets the browser tab title for a public page. */
export function usePublicTitle(title: string): void {
  const { t } = useSession();
  useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
}

/** EN / FR segmented control. Inherits its colours (currentColor), so it works on paper and on ink. */
export function LanguageSwitch() {
  const { lang, setLang } = useSession();
  const p = usePub();
  return (
    <div className="p-lang" role="group" aria-label={p('pub.language')}>
      {(['en', 'fr'] as const).map((l) => (
        <button key={l} type="button" lang={l} className="p-lang__btn" aria-pressed={lang === l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>
      ))}
    </div>
  );
}

type Tone = 'light' | 'dark';

/**
 * Frame for every public page: skip link, header, main, footer with the pilot notice.
 * tone 'dark' puts the header on ink (use when the page opens with an ink hero); 'light' (default) uses paper.
 */
export function PublicShell({ children, showSignIn = true, tone = 'light' }: { children: ReactNode; showSignIn?: boolean; tone?: Tone }) {
  const p = usePub();
  const [open, setOpen] = useState(false);
  const button = useRef<HTMLButtonElement>(null);
  const location = useLocation();

  useEffect(() => { setOpen(false); }, [location.pathname]);
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') { setOpen(false); button.current?.focus(); } };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open]);

  const links: [string, PubKey][] = [
    [PUBLIC_PATHS.about, 'pub.navAbout'], [PUBLIC_PATHS.monitor, 'pub.navMonitor'], [PUBLIC_PATHS.audience, 'pub.navWho'], [REQUEST_ACCESS_PATH, 'pub.navAccess'],
  ];
  const more: [string, PubKey][] = [...links, [PUBLIC_PATHS.certificates, 'pub.navCertificates'], [PUBLIC_PATHS.verify, 'pub.navVerify']];
  return (
    <div className="public">
      <a className="skip" href="#main">{p('pub.skip')}</a>
      <header className="public-header" data-tone={tone} data-open={open}>
        <div className="p-container public-header__bar">
          <Link className="public-header__brand" to="/"><Logo variant={tone === 'dark' ? 'dark' : 'light'} tagline={p('pub.tagline')} /></Link>
          <nav id="public-menu" className="public-nav" aria-label={p('pub.navLabel')}>
            {links.map(([to, key]) => <NavLink key={to} to={to}>{p(key)}</NavLink>)}
          </nav>
          <div className="public-header__lang"><LanguageSwitch /></div>
          {showSignIn && <SignInLink className="p-btn p-btn--ghost public-header__cta">{p('pub.signIn')}</SignInLink>}
          <button ref={button} type="button" className="public-header__menu" aria-expanded={open} aria-controls="public-menu" onClick={() => setOpen(!open)}>
            {open ? <X size={22} aria-hidden="true" focusable="false" /> : <Menu size={22} aria-hidden="true" focusable="false" />}
            <span className="sr-only">{open ? p('pub.menuClose') : p('pub.menuOpen')}</span>
          </button>
        </div>
      </header>
      <main id="main" tabIndex={-1} className="public-main">{children}</main>
      <footer className="public-footer p-surface-ink">
        <div className="p-container public-footer__inner">
          <div className="public-footer__brand">
            <Logo variant="dark" tagline={false} />
            <p className="p-small p-muted">{p('pub.footerLang')}</p>
          </div>
          <nav className="public-footer__nav" aria-label={p('pub.footerNav')}>
            {more.map(([to, key]) => <Link key={to} to={to}>{p(key)}</Link>)}
            {showSignIn && <SignInLink>{p('pub.signIn')}</SignInLink>}
          </nav>
          <div className="public-footer__notice p-small">
            <p>{p('pub.footerPilot')}</p>
            <p>{p('pub.footerNoData')}</p>
          </div>
        </div>
      </footer>
    </div>
  );
}
