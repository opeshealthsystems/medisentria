import { useEffect, useId, useRef, useState, type FocusEvent, type ReactNode } from 'react';
import { Link, NavLink, useLocation, useNavigationType } from 'react-router-dom';
import { ChevronDown, Menu, X } from 'lucide-react';
import '../public.css';
import '../public-header.css';
import { pubText, type PubKey } from '../publicText';
import { ENQUIRY_URL } from '../content/contact';
import { PUBLIC_PATHS } from '../routes';
import { getConfig } from '../runtimeConfig';
import { useSession } from '../session';
import { SHELL, type ShellKey } from '../shellText';
import { switchedPath } from '../seo/address';
import { useRouteMeta } from '../seo/useRouteMeta';
import { PoweredBy } from './PoweredBy';
import { SignInLink } from './SignInLink';
import { Logo } from './Seal';

/** Translator for the public pages (landing, information pages and the sign-in family). */
export function usePub(): (key: PubKey) => string {
  const { lang } = useSession();
  return (key) => pubText(lang, key);
}

/** Sets the browser tab title for a public page. */
export function usePublicTitle(title: string): void {
  const { t } = useSession();
  useEffect(() => { document.title = `${title} · ${t('appName')}`; }, [title, t]);
  useRouteMeta();
}

/** EN / FR segmented control. Inherits its colours (currentColor), so it works on paper and on ink. */
export function LanguageSwitch() {
  const { lang, setLang } = useSession();
  const p = usePub();
  const { pathname, hash } = useLocation();
  const website = getConfig().demoUrl !== '';
  return (
    <div className="p-lang" role="group" aria-label={p('pub.language')}>
      {(['en', 'fr'] as const).map((l) => (website
        // Each language has its own address: real links, to the same page.
        ? <a key={l} lang={l} hrefLang={l} className="p-lang__btn" aria-current={lang === l ? 'true' : undefined} href={switchedPath(pathname, l) + hash}>{l.toUpperCase()}</a>
        : <button key={l} type="button" lang={l} className="p-lang__btn" aria-pressed={lang === l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>
      ))}
    </div>
  );
}

type Tone = 'light' | 'dark';

const PLATFORM_MENU: readonly { to: string; label: ShellKey; note: ShellKey }[] = [
  { to: PUBLIC_PATHS.platform, label: 'features', note: 'featuresNote' },
  { to: PUBLIC_PATHS.monitor, label: 'monitor', note: 'monitorNote' },
  { to: PUBLIC_PATHS.audience, label: 'audience', note: 'audienceNote' },
  { to: PUBLIC_PATHS.certificates, label: 'certificates', note: 'certificatesNote' },
];
const MENU: readonly { to: string; label: ShellKey }[] = [
  { to: PUBLIC_PATHS.countries, label: 'countries' }, { to: PUBLIC_PATHS.licensing, label: 'licensing' },
  { to: PUBLIC_PATHS.about, label: 'about' }, { to: PUBLIC_PATHS.access, label: 'access' },
];

const HOME = '/';
/** The address of every page link in the header and footer: the one place to change when a language gets its own addresses. */
const pageAddress = (path: string, section?: string): string => (section ? `${path}#${section}` : path);

function useShellText(): (key: ShellKey) => string {
  const { lang } = useSession();
  return (key) => SHELL[key][lang];
}

/**
 * After a link is followed, start the new page at its top (or at the section named in the address) and move the keyboard there.
 * Without this a footer link opens the next page at its footer. Back and forward keep the browser's own position.
 */
function useStartOfPage(): void {
  const { key, hash } = useLocation();
  const how = useNavigationType();
  useEffect(() => {
    const target = hash ? document.getElementById(hash.slice(1)) : null;
    if (target && (how !== 'POP' || key === 'default')) { target.scrollIntoView(); return; }
    if (how === 'POP') return; // first load, back and forward; a link to the page already open counts as REPLACE
    window.scrollTo(0, 0);
    document.getElementById('main')?.focus({ preventScroll: true });
  }, [key, hash, how]);
}

/** Runs `close` when the keyboard moves out of the element; a pointer press on blank space (no new focus) is left alone. */
const onLeave = (close: () => void) => (e: FocusEvent<HTMLElement>) => {
  if (e.relatedTarget && !e.currentTarget.contains(e.relatedTarget as Node)) close();
};

/** The Platform pages: a drop-down opened by click, tap, Enter or Space on wide screens; a plain titled list in the phone menu. */
function PlatformMenu() {
  const x = useShellText();
  const id = useId();
  const { pathname, key } = useLocation();
  const [open, setOpen] = useState(false);
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const here = PLATFORM_MENU.some((i) => pageAddress(i.to) === pathname);

  useEffect(() => { setOpen(false); }, [key]);
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') { setOpen(false); button.current?.focus(); } };
    const onPress = (e: PointerEvent) => { if (!root.current?.contains(e.target as Node)) setOpen(false); };
    document.addEventListener('keydown', onKey);
    document.addEventListener('pointerdown', onPress);
    return () => { document.removeEventListener('keydown', onKey); document.removeEventListener('pointerdown', onPress); };
  }, [open]);

  return (
    <div ref={root} className="public-nav__group" data-open={open} onBlur={onLeave(() => setOpen(false))}>
      <button ref={button} type="button" className="public-nav__toggle" aria-expanded={open} data-current={here} onClick={() => setOpen(!open)}>
        {x('groupPlatform')}<ChevronDown size={18} aria-hidden="true" focusable="false" />
      </button>
      <p className="public-nav__label" id={`${id}t`}>{x('groupPlatform')}</p>
      <ul className="public-nav__list" aria-labelledby={`${id}t`}>
        {PLATFORM_MENU.map(({ to, label, note }) => (
          <li key={to}>
            <NavLink to={pageAddress(to)} aria-describedby={`${id}${label}`}>{x(label)}</NavLink>
            <p className="public-nav__note" id={`${id}${label}`}>{x(note)}</p>
          </li>
        ))}
      </ul>
    </div>
  );
}

function FooterColumn({ title, children }: { title: string; children: ReactNode }) {
  return <div className="public-footer__col"><h2>{title}</h2><ul>{children}</ul></div>;
}

function PublicFooter({ showSignIn }: { showSignIn: boolean }) {
  const p = usePub();
  const x = useShellText();
  const { lang } = useSession();
  const demo = getConfig().demoUrl !== '';
  const item = (path: string, label: ShellKey, section?: string) => <li><Link to={pageAddress(path, section)}>{x(label)}</Link></li>;
  return (
    <footer className="public-footer p-surface-ink">
      <div className="p-container">
        <div className="public-footer__top">
          <div className="public-footer__brand">
            <Logo variant="dark" tagline={false} />
            <p>{x('footerIntro')}</p>
          </div>
          <nav className="public-footer__nav" aria-label={p('pub.footerNav')}>
            <FooterColumn title={x('colPlatform')}>
              {item(PUBLIC_PATHS.platform, 'features')}
              {item(PUBLIC_PATHS.monitor, 'monitor')}
              {item(PUBLIC_PATHS.audience, 'audience')}
            </FooterColumn>
            <FooterColumn title={x('colCountries')}>
              {item(PUBLIC_PATHS.countries, 'launch')}
              {item(PUBLIC_PATHS.licensing, 'licences')}
              <li><a href={ENQUIRY_URL[lang]}>{x('contact')}</a></li>
            </FooterColumn>
            <FooterColumn title={x(demo ? 'colDemo' : 'colAccess')}>
              {showSignIn && <li><SignInLink>{p('pub.signIn')}</SignInLink></li>}
              {demo && item(HOME, 'app', 'mobile-app')}
              {item(PUBLIC_PATHS.access, 'access')}
            </FooterColumn>
            <FooterColumn title={x('colTrust')}>
              {item(PUBLIC_PATHS.certificates, 'certificates')}
              {/* On a presentation website this address only leads to the demonstration (DemoOr), so it is not offered as a check. */}
              {!demo && item(PUBLIC_PATHS.verify, 'verify')}
              {item(PUBLIC_PATHS.licensing, 'dataOwner', 'li-data')}
              {item(PUBLIC_PATHS.about, 'aboutLong')}
            </FooterColumn>
          </nav>
        </div>
        <div className="public-footer__notice" role="note" aria-label={x('noticeLabel')}>
          <p>{p('pub.footerPilot')}</p>
          <p>{p('pub.footerNoData')}</p>
        </div>
        <div className="public-footer__base">
          <p>© {new Date().getFullYear()} Opes Health Systems</p>
          <p>{p('pub.footerLang')}</p>
          <PoweredBy />
        </div>
      </div>
    </footer>
  );
}

/**
 * Frame for every public page: skip link, header, main, footer with the pilot notice.
 * tone 'dark' puts the header on ink (use when the page opens with an ink hero); 'light' (default) uses paper.
 */
export function PublicShell({ children, showSignIn = true, tone = 'light' }: { children: ReactNode; showSignIn?: boolean; tone?: Tone }) {
  const p = usePub();
  const x = useShellText();
  const [open, setOpen] = useState(false);
  const button = useRef<HTMLButtonElement>(null);
  const { key } = useLocation();
  // The demonstration is the invitation on a presentation website, so it is solid; signing in to an installation stays quiet.
  const demo = getConfig().demoUrl !== '';
  const action = `p-btn ${demo ? 'p-btn--primary' : 'p-btn--ghost'}${tone === 'dark' ? ' p-on-ink' : ''} public-header__cta`;

  useStartOfPage();
  useEffect(() => { setOpen(false); }, [key]);
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') { setOpen(false); button.current?.focus(); } };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open]);

  return (
    <div className="public">
      <a className="skip" href="#main">{p('pub.skip')}</a>
      <header className="public-header" data-tone={tone} data-open={open} onBlur={onLeave(() => setOpen(false))}>
        <div className="p-container public-header__bar">
          <Link className="public-header__brand" to={pageAddress(HOME)}><Logo variant={tone === 'dark' ? 'dark' : 'light'} tagline={p('pub.tagline')} /></Link>
          <button ref={button} type="button" className="public-header__menu" aria-expanded={open} aria-controls="public-menu" onClick={() => setOpen(!open)}>
            {open ? <X size={22} aria-hidden="true" focusable="false" /> : <Menu size={22} aria-hidden="true" focusable="false" />}
            <span className="sr-only">{open ? p('pub.menuClose') : p('pub.menuOpen')}</span>
          </button>
          <nav id="public-menu" className="public-nav" aria-label={p('pub.navLabel')}>
            <PlatformMenu />
            {MENU.map(({ to, label }) => <NavLink key={to} to={pageAddress(to)}>{x(label)}</NavLink>)}
          </nav>
          <div className="public-header__lang"><LanguageSwitch /></div>
          {showSignIn && <SignInLink className={action} demoLabel={x('demoShort')}>{p('pub.signIn')}</SignInLink>}
        </div>
      </header>
      <main id="main" tabIndex={-1} className="public-main">{children}</main>
      <PublicFooter showSignIn={showSignIn} />
    </div>
  );
}
