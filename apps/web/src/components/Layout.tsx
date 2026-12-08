import { useEffect, useRef, useState } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { visibleRoutes } from '../routes';
import { useSession } from '../session';
import { label, ROLE_LABELS } from '../labels';
import type { Key } from '../i18n';

export function Layout() {
  const { t, lang, setLang, subject, roles, signOut } = useSession();
  const [open, setOpen] = useState(false);
  const location = useLocation();
  const first = useRef(true);
  useEffect(() => {
    setOpen(false);
    if (first.current) { first.current = false; return; }
    document.getElementById('page-title')?.focus();
  }, [location.pathname]);

  return (
    <div className="shell">
      <a className="skip" href="#main">{t('skip')}</a>
      <header className="topbar">
        <button className="btn icon menu-toggle" aria-expanded={open} aria-controls="sidebar" onClick={() => setOpen(!open)}>
          <span aria-hidden="true">☰</span><span className="sr-only">{t('menu')}</span>
        </button>
        <strong className="brand">{t('appName')}</strong>
        <div className="spacer" />
        <div role="group" aria-label={t('language')} className="lang">
          {(['en', 'fr'] as const).map((l) => (
            <button key={l} className={`btn small${lang === l ? ' active' : ''}`} aria-pressed={lang === l} lang={l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>
          ))}
        </div>
      </header>
      <nav id="sidebar" className={`sidebar${open ? ' open' : ''}`} aria-label={t('navLabel')}>
        <ul>
          {visibleRoutes(roles).map((r) => (
            <li key={r.key}>
              <NavLink to={r.path} className={({ isActive }) => (isActive ? 'active' : '')}>{t(`nav.${r.key}` as Key)}</NavLink>
            </li>
          ))}
        </ul>
        <div className="who">
          <div className="muted">{t('signedInAs')}</div><div className="subject">{subject}</div>
          <div className="muted">{t('roles')}</div>
          <div>{roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles')}</div>
          <button className="btn small" onClick={signOut}>{t('signOut')}</button>
        </div>
      </nav>
      <main id="main" className="main"><Outlet /></main>
    </div>
  );
}
