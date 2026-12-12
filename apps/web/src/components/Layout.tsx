import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom';
import { Menu, X } from 'lucide-react';
import { activeArea, LAST_ROUTE_KEY, matchPath, paths, sidebar } from '../routes';
import { useSession } from '../session';
import { label, ROLE_LABELS } from '../labels';
import type { Key } from '../i18n';
import { Icon } from './icons';
import { PageBoundary } from './PageBoundary';
import { UnsavedChangesGuard } from '../hooks/useUnsavedChanges';

const FOCUSABLE = 'a[href],button:not([disabled]),input,select,textarea,[tabindex]:not([tabindex="-1"])';

export function Layout() {
  const { t, lang, setLang, subject, roles, capabilities, signOut, unreachable } = useSession();
  const [open, setOpen] = useState(false);
  const location = useLocation();
  const toggle = useRef<HTMLButtonElement>(null);
  const drawer = useRef<HTMLElement>(null);
  const first = useRef(true);
  const active = activeArea(location.pathname);

  useEffect(() => {
    setOpen(false);
    const m = matchPath(location.pathname);
    if (m && m.kind === 'workspace' && m.area.key !== 'overview') localStorage.setItem(LAST_ROUTE_KEY, location.pathname);
    if (first.current) { first.current = false; return; }
    document.getElementById('page-title')?.focus();
  }, [location.pathname]);

  // Mobile drawer: Escape closes, focus is trapped while open and returns to the menu button.
  useEffect(() => {
    if (!open) return;
    const mobile = window.matchMedia('(max-width: 1023px)').matches;
    if (!mobile) return;
    const nodes = () => Array.from(drawer.current?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? []);
    nodes()[0]?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') { setOpen(false); toggle.current?.focus(); return; }
      if (e.key !== 'Tab') return;
      const list = nodes();
      if (list.length === 0) return;
      const firstEl = list[0], lastEl = list[list.length - 1];
      if (e.shiftKey && document.activeElement === firstEl) { e.preventDefault(); lastEl.focus(); }
      else if (!e.shiftKey && document.activeElement === lastEl) { e.preventDefault(); firstEl.focus(); }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [open]);

  const groups = sidebar(capabilities);
  const close = () => { setOpen(false); toggle.current?.focus(); };

  return (
    <div className="shell">
      <a className="skip" href="#main">{t('skip')}</a>
      <header className="topbar">
        <button ref={toggle} className="btn icon menu-toggle" aria-expanded={open} aria-controls="sidebar" onClick={() => setOpen(!open)}>
          <Menu size={20} aria-hidden="true" /><span className="sr-only">{t('menu')}</span>
        </button>
        <strong className="brand">{t('appName')}</strong>
        <span className="scope" aria-label={t('scopeLabel')}>{t('scopeValue')}</span>
        <div className="spacer" />
        <div role="group" aria-label={t('language')} className="lang">
          {(['en', 'fr'] as const).map((l) => (
            <button key={l} className={`btn small${lang === l ? ' active' : ''}`} aria-pressed={lang === l} lang={l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>
          ))}
        </div>
      </header>
      {open && <div className="backdrop" onClick={close} aria-hidden="true" />}
      <nav id="sidebar" ref={drawer} className={`sidebar${open ? ' open' : ''}`} aria-label={t('navLabel')} role={open ? 'dialog' : undefined} aria-modal={open ? true : undefined}>
        <button className="btn icon drawer-close" onClick={close}><X size={20} aria-hidden="true" /><span className="sr-only">{t('closeMenu')}</span></button>
        {groups.map((g) => (
          <div key={g.group} className="nav-group">
            <h2 className="nav-heading">{t(`group.${g.group}` as Key)}</h2>
            <ul>
              {g.items.map((a) => (
                <li key={a.key}>
                  <NavLink to={a.base} end={false} className={() => (active === a.key ? 'active' : '')} aria-current={active === a.key ? 'page' : false}>
                    <Icon name={a.icon} /><span>{t(`nav.${a.key}` as Key)}</span>
                  </NavLink>
                </li>
              ))}
            </ul>
          </div>
        ))}
        <div className="who">
          <div className="muted">{t('signedInAs')}</div><div className="subject">{subject}</div>
          <div className="muted">{t('roles')}</div>
          <div>{roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles')}</div>
          <Link className={`btn small${active === 'account' ? ' active' : ''}`} to={paths.area('account')} aria-current={active === 'account' ? 'page' : undefined}><Icon name="user" size={16} /> {t('nav.account')}</Link>
          <button className="btn small" onClick={signOut}>{t('signOut')}</button>
        </div>
      </nav>
      <main id="main" className="main" tabIndex={-1}><UnsavedChangesGuard />{unreachable && <p role="alert" className="notice error">{t('serverUnreachable')}</p>}<PageBoundary key={location.pathname} title={t('pageCrashedTitle')} message={t('pageCrashed')} retry={t('retry')}><Outlet /></PageBoundary></main>
    </div>
  );
}
