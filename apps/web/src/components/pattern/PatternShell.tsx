import { createContext, useCallback, useContext, useEffect, useId, useMemo, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { Bell, ChevronDown, HelpCircle, LogOut, Menu, Search, User, X } from 'lucide-react';
import { PageBoundary } from '../PageBoundary';
import { UnsavedChangesGuard } from '../../hooks/useUnsavedChanges';
import { apiPage, type PageResult } from '../../api';
import { useLoad } from '../useLoad';
import { activeArea, LAST_ROUTE_KEY, matchPath, paths, sidebar, type AreaDef } from '../../routes';
import { useSession } from '../../session';
import { label, ROLE_LABELS } from '../../labels';
import type { Key } from '../../i18n';
import { PoweredBy } from '../PoweredBy';
import { Icon } from '../icons';
import { SealMark } from './Seal';
import './pattern.css';
import { loc } from '../../format';

export interface PatternNotification { notificationId: string; signalId: string; deadline: string; state: string; overdue: boolean }
export interface PatternContext { notifications: { data: PatternNotification[] | null; error: string | null; loading: boolean; reload: () => void; more: boolean }; canNotifications: boolean }
const Ctx = createContext<PatternContext | null>(null);
export const usePattern = (): PatternContext => { const v = useContext(Ctx); if (!v) throw new Error('Not inside the pattern shell'); return v; };

const FOCUSABLE = 'a[href],button:not([disabled]),input,select,textarea,[tabindex]:not([tabindex="-1"])';
const OPEN_STATES = ['PREPARED', 'SENT', 'ESCALATED'];
const typing = (el: EventTarget | null) => el instanceof HTMLElement && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT' || el.isContentEditable);

/** The Medicuria frame: white top bar, navy sidebar, warm canvas. Menus come from the same capability-filtered route registry as the existing shell. */
export function PatternShell() {
  const { t, lang, setLang, displayName, roles, capabilities, signOut, unreachable, can } = useSession();
  const location = useLocation();
  const navigate = useNavigate();
  const active = activeArea(location.pathname);
  const [drawer, setDrawer] = useState(false);
  const [pop, setPop] = useState<null | 'bell' | 'user' | 'help' | 'search'>(null);
  const [q, setQ] = useState('');
  const [hit, setHit] = useState(0);
  const toggle = useRef<HTMLButtonElement>(null);
  const side = useRef<HTMLElement>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const first = useRef(true);
  const listId = useId();
  const [online, setOnline] = useState(() => (typeof navigator === 'undefined' ? true : navigator.onLine));

  const canNotifications = can('surveillance.notifications.read');
  // Only the newest page is read on every screen; when the server says more exist, counts from it are shown as a minimum ("3+").
  const newest = useLoad<PageResult<PatternNotification> | null>(() => (canNotifications ? apiPage<PatternNotification>('/surveillance/notifications') : Promise.resolve(null)), [canNotifications]);
  const notifications = useMemo(() => ({ ...newest, data: newest.data?.items ?? null, more: !!newest.data?.next }), [newest]);
  const ctx = useMemo<PatternContext>(() => ({ notifications, canNotifications }), [notifications, canNotifications]);

  useEffect(() => {
    setDrawer(false); setPop(null); setQ('');
    const m = matchPath(location.pathname);
    if (m && m.kind === 'workspace' && m.area.key !== 'overview') localStorage.setItem(LAST_ROUTE_KEY, location.pathname);
    if (first.current) { first.current = false; return; }
    document.getElementById('page-title')?.focus();
  }, [location.pathname]);

  useEffect(() => {
    const up = () => setOnline(true), down = () => setOnline(false);
    window.addEventListener('online', up); window.addEventListener('offline', down);
    return () => { window.removeEventListener('online', up); window.removeEventListener('offline', down); };
  }, []);

  // Keyboard: Ctrl+K or "/" focuses search, "?" toggles help, Escape closes whatever is open.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); searchRef.current?.focus(); return; }
      if (typing(e.target)) { if (e.key === 'Escape') { setPop(null); (e.target as HTMLElement).blur(); } return; }
      if (e.key === '/') { e.preventDefault(); searchRef.current?.focus(); }
      else if (e.key === '?') { e.preventDefault(); setPop((p) => (p === 'help' ? null : 'help')); }
      else if (e.key === 'Escape') setPop(null);
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);

  // Mobile drawer: Escape closes, focus is trapped, focus returns to the menu button.
  useEffect(() => {
    if (!drawer) return;
    if (!window.matchMedia('(max-width: 1023px)').matches) return;
    const nodes = () => Array.from(side.current?.querySelectorAll<HTMLElement>(FOCUSABLE) ?? []);
    nodes()[0]?.focus();
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') { setDrawer(false); toggle.current?.focus(); return; }
      if (e.key !== 'Tab') return;
      const l = nodes(); if (!l.length) return;
      if (e.shiftKey && document.activeElement === l[0]) { e.preventDefault(); l[l.length - 1].focus(); }
      else if (!e.shiftKey && document.activeElement === l[l.length - 1]) { e.preventDefault(); l[0].focus(); }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [drawer]);

  // Close a floating panel on an outside click.
  useEffect(() => {
    if (!pop) return;
    const click = (e: MouseEvent) => { if (!(e.target as HTMLElement).closest('[data-pop]')) setPop(null); };
    document.addEventListener('mousedown', click);
    return () => document.removeEventListener('mousedown', click);
  }, [pop]);

  const groups = sidebar(capabilities);
  const pages: AreaDef[] = groups.flatMap((g) => g.items);
  const results = useMemo(() => {
    const needle = q.trim().toLowerCase();
    if (!needle) return [];
    const name = (a: AreaDef) => String(t(`nav.${a.key}` as Key) ?? '').toLowerCase();
    const desc = (a: AreaDef) => String(t(`desc.${a.key}` as Key) ?? '').toLowerCase();
    const byName = pages.filter((a) => name(a).includes(needle));
    const byText = pages.filter((a) => !name(a).includes(needle) && desc(a).includes(needle));
    return [...byName, ...byText].slice(0, 8);
  }, [q, pages, t]);
  useEffect(() => setHit(0), [q]);
  const go = useCallback((a: AreaDef) => { setQ(''); setPop(null); navigate(paths.area(a.key)); }, [navigate]);
  const closeDrawer = () => { setDrawer(false); toggle.current?.focus(); };

  const open = (notifications.data ?? []).filter((n) => OPEN_STATES.includes(n.state));
  const bell = open.length;
  const initials = (displayName || '?').replace(/^Dr\.? /, '').split(/[.\s_-]/).filter(Boolean).slice(0, 2).map((w) => w[0]?.toUpperCase()).join('') || '?';
  // The bar and the menu name the first roles and count the others; the account page lists them all.
  const roleNames = roles.map((r) => label(ROLE_LABELS, r, lang));
  const roleText = roleNames.length ? roleNames.slice(0, 2).join(', ') + (roleNames.length > 2 ? ` +${roleNames.length - 2}` : '') : t('noRoles');

  return (
    <div className="mc mc-app">
      <a className="mc-skip" href="#main">{t('skip')}</a>
      <header className="mc-top">
        <button ref={toggle} type="button" className="mc-iconbtn mc-menu-btn" aria-expanded={drawer} aria-controls="mc-side" onClick={() => setDrawer(!drawer)}>
          <Menu size={20} aria-hidden="true" focusable="false" /><span className="sr-only">{t('menu')}</span>
        </button>
        <Link className="mc-brand" to={paths.home()} aria-label={t('appName')}>
          <SealMark size={40} decorative />
          <span className="mc-brand-word">{t('appName')}</span>
        </Link>
        <div className="mc-brand-scope" aria-label={t('scopeLabel')}><strong>{t('scopeValue')}</strong><span title={roleNames.join(', ')}>{roleText}</span></div>
        <div className="mc-spacer" />
        <div className="mc-search mc-rel" data-pop>
          <Search className="mc-search-icon" size={20} aria-hidden="true" focusable="false" />
          <input ref={searchRef} type="search" role="combobox" aria-expanded={results.length > 0} aria-controls={listId} aria-autocomplete="list" aria-label={t('mwSearchLabel')} placeholder={t('mwSearchPlaceholder')} value={q} autoComplete="off"
            onChange={(e) => { setQ(e.target.value); setPop('search'); }}
            onKeyDown={(e) => {
              if (e.key === 'ArrowDown') { e.preventDefault(); setHit((h) => Math.min(h + 1, Math.max(results.length - 1, 0))); }
              else if (e.key === 'ArrowUp') { e.preventDefault(); setHit((h) => Math.max(h - 1, 0)); }
              else if (e.key === 'Enter' && results[hit]) { e.preventDefault(); go(results[hit]); }
            }} />
          <span className="mc-kbd" aria-hidden="true">Ctrl K</span>
          {q.trim() && pop === 'search' && (
            <div className="mc-pop mc-pop--left" style={{ top: 'calc(100% + 4px)', width: '100%', maxWidth: 'none' }}>
              {results.length === 0 ? <p className="mc-small mc-muted" style={{ margin: 12 }} role="status">{t('mwNoResults')}</p> : (
                <ul id={listId} role="listbox" aria-label={t('mwSearchLabel')}>
                  {results.map((a, i) => (
                    <li key={a.key} role="option" aria-selected={i === hit}>
                      <a href={paths.area(a.key)} onClick={(e) => { e.preventDefault(); go(a); }}><Icon name={a.icon} size={20} /><span><strong>{t(`nav.${a.key}` as Key)}</strong></span></a>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </div>
        <div className="mc-lang" role="group" aria-label={t('language')}>
          {(['en', 'fr'] as const).map((l) => <button key={l} type="button" lang={l} aria-pressed={lang === l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>)}
        </div>
        <div className="mc-rel mc-help-wrap" data-pop>
          <button type="button" className="mc-iconbtn" aria-haspopup="true" aria-expanded={pop === 'help'} aria-label={t('mwHelp')} onClick={() => setPop(pop === 'help' ? null : 'help')}><HelpCircle size={20} aria-hidden="true" focusable="false" /></button>
          {pop === 'help' && (
            <div className="mc-pop mc-pop--right mc-help" role="dialog" aria-label={t('mwHelp')}>
              <h3>{t('mwHelp')}</h3>
              <dl><dt><kbd>Ctrl</kbd> <kbd>K</kbd> · <kbd>/</kbd></dt><dd>{t('mwHelpSearch')}</dd><dt><kbd>?</kbd></dt><dd>{t('mwHelpToggle')}</dd><dt><kbd>Esc</kbd></dt><dd>{t('mwHelpClose')}</dd></dl>
            </div>
          )}
        </div>
        {canNotifications && (
          <div className="mc-rel" data-pop>
            <button type="button" className="mc-iconbtn" aria-haspopup="true" aria-expanded={pop === 'bell'} onClick={() => setPop(pop === 'bell' ? null : 'bell')}>
              <Bell size={20} aria-hidden="true" focusable="false" /><span className="sr-only">{t('mwNotifications')}</span>{(bell > 0 || notifications.more) && <span className="mc-count">{notifications.more ? `${bell}+` : bell}</span>}
            </button>
            {pop === 'bell' && (
              <div className="mc-pop mc-pop--right" role="dialog" aria-label={t('mwNotifTitle')}>
                <h3>{t('mwNotifTitle')}</h3>
                {notifications.error ? <p className="mc-small" role="alert" style={{ margin: 12 }}>{notifications.error}</p> : open.length === 0 ? <p className="mc-small mc-muted" style={{ margin: 12 }}>{t('mwNotifNone')}</p> : (
                  <ul>{open.slice(0, 5).map((n) => (
                    <li key={n.notificationId}><Link to={paths.record('surveillanceNotifications', n.notificationId)}>
                      <Bell size={20} aria-hidden="true" focusable="false" />
                      <span><strong>{n.overdue ? t('mwNotifOverdue') : t(`mwNt.${n.state}` as Key)}</strong><span className="mc-pop-meta">{t('mwNotifDue', { when: new Date(n.deadline).toLocaleString(loc(lang), { dateStyle: 'medium', timeStyle: 'short' }) })}</span></span>
                    </Link></li>
                  ))}</ul>
                )}
                <Link className="mc-btn" style={{ margin: '8px 4px 4px', width: 'calc(100% - 8px)' }} to={paths.area('surveillanceNotifications')}>{t('mwNotifAll')}</Link>
              </div>
            )}
          </div>
        )}
        <div className="mc-rel" data-pop>
          <button type="button" className="mc-user" aria-haspopup="true" aria-expanded={pop === 'user'} onClick={() => setPop(pop === 'user' ? null : 'user')}>
            <span className="mc-avatar" aria-hidden="true">{initials}</span>
            <span className="mc-user-text"><strong>{displayName}</strong><span>{roleText}</span></span>
            <ChevronDown size={16} aria-hidden="true" focusable="false" />
          </button>
          {pop === 'user' && (
            <div className="mc-pop mc-pop--right" role="menu" aria-label={t('mwUserMenu')}>
              <ul>
                <li><Link role="menuitem" to={paths.area('account')}><User size={20} aria-hidden="true" focusable="false" />{t('nav.account')}</Link></li>
                <li><button role="menuitem" type="button" className="mc-pop-item" onClick={signOut}><LogOut size={20} aria-hidden="true" focusable="false" />{t('signOut')}</button></li>
              </ul>
            </div>
          )}
        </div>
      </header>

      {drawer && <button type="button" className="mc-backdrop" tabIndex={-1} aria-label={t('closeMenu')} onClick={closeDrawer} />}
      <nav id="mc-side" ref={side} className={`mc-side${drawer ? ' open' : ''}`} aria-label={t('navLabel')} role={drawer ? 'dialog' : undefined} aria-modal={drawer ? true : undefined}>
        <div className="mc-side-in">
        <button type="button" className="mc-iconbtn mc-side-close" onClick={closeDrawer}><X size={20} aria-hidden="true" focusable="false" /><span className="sr-only">{t('closeMenu')}</span></button>
        <div className="mc-side-scroll">
        {groups.map((g) => (
          <div key={g.group}>
            <h2>{t(`group.${g.group}` as Key)}</h2>
            <ul>{g.items.map((a) => (
              <li key={a.key}><NavLink to={a.base} end={false} className={() => ''} aria-current={active === a.key ? 'page' : 'false'}><Icon name={a.icon} /><span>{t(`nav.${a.key}` as Key)}</span></NavLink></li>
            ))}</ul>
          </div>
        ))}
        </div>
        <div className="mc-who">
          <div className="mc-who-label">{t('signedInAs')}</div><div className="mc-who-subject">{displayName}</div>
          <div className="mc-who-label">{t('roles')}</div><div className="mc-who-roles">{roleText}</div>
          <Link to={paths.area('account')} aria-current={active === 'account' ? 'page' : undefined}><User size={20} aria-hidden="true" focusable="false" />{t('nav.account')}</Link>
          <button type="button" onClick={signOut}><LogOut size={20} aria-hidden="true" focusable="false" />{t('signOut')}</button>
        </div>
        </div>
      </nav>

      <main id="main" className="mc-main" tabIndex={-1}>
        {unreachable && <div className="mc-banner mc-banner--danger" role="alert" style={{ marginBottom: 16 }}>{t('serverUnreachable')}</div>}
        {!online && <div className="mc-banner mc-banner--warning" role="status" style={{ marginBottom: 16 }}>{t('mwOffline')}</div>}
        <UnsavedChangesGuard />
        <Ctx.Provider value={ctx}><PageBoundary key={location.pathname} title={t('pageCrashedTitle')} message={t('pageCrashed')} retry={t('retry')}><Outlet context={ctx} /></PageBoundary></Ctx.Provider>
        <footer className="mc-foot"><PoweredBy /></footer>
      </main>
    </div>
  );
}
