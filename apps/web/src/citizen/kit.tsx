import { useEffect, useId, useRef, type ReactNode } from 'react';
import { Link, NavLink, useLocation, useNavigate, useNavigationType } from 'react-router-dom';
import { ChevronLeft, ChevronRight, House, MapPin, MessageCircle, ShieldCheck, UserRound, type LucideIcon } from 'lucide-react';
import { useSession } from '../session';
import { PoweredBy } from '../components/PoweredBy';
import { BASE } from './model';
import { words, type Word } from './words';

export const useWords = () => { const { lang } = useSession(); return words(lang); };
export const Icon = ({ of: I, size = 24 }: { of: LucideIcon; size?: number }) => <I size={size} strokeWidth={1.8} aria-hidden="true" focusable="false" />;
const TABS: [string, Word, LucideIcon][] = [[BASE, 'home', House], [`${BASE}/vaccines`, 'vaccines', ShieldCheck], [`${BASE}/messages`, 'messages', MessageCircle], [`${BASE}/area`, 'area', MapPin], [`${BASE}/me`, 'me', UserRound]];

/**
 * One screen. big: a tab page with a large title that scrolls away; otherwise a top bar with a way back to `up`.
 * foot: the one main action, always in reach of the thumb.
 */
export function Screen({ title, big = false, up = BASE, tabs = false, unread = 0, foot, top, children, className = '' }: { title: string; big?: boolean; up?: string; tabs?: boolean; unread?: number; foot?: ReactNode; top?: ReactNode; children: ReactNode; className?: string }) {
  const w = useWords(), go = useNavigate(), at = useLocation(), how = useNavigationType(), head = useRef<HTMLHeadingElement>(null), main = useRef<HTMLElement>(null);
  useEffect(() => { document.title = `${title} · MEDISENTRIA`; }, [title]);
  useEffect(() => { main.current?.scrollTo(0, 0); if (at.key !== 'default') head.current?.focus({ preventScroll: true }); }, [at.key]);
  return (
    <>
      {!big && <header className="ca-bar"><button type="button" className="ca-bar__back" onClick={() => (at.key === 'default' ? go(up) : go(-1))}><Icon of={ChevronLeft} size={26} /><span className="sr-only">{w('back')}</span></button><h1 ref={head} tabIndex={-1}>{title}</h1><span /></header>}
      <main id="main" ref={main} tabIndex={0} aria-label={title} className={`ca-main ${className}`}><div key={at.key} className={how === 'POP' ? 'ca-in ca-in--back' : 'ca-in'}>{top}{big && <h1 ref={head} tabIndex={-1} className="ca-title">{title}</h1>}{children}{tabs && <PoweredBy className="ca-powered" />}</div></main>
      {foot && <section className="ca-foot" aria-label={w('actions')}>{foot}</section>}
      {tabs && <nav className="ca-tabs" aria-label={w('tabs')}>{TABS.map(([to, k, I]) => <NavLink key={to} to={to} end={to === BASE}><Icon of={I} /><span>{w(k)}</span>{k === 'messages' && unread > 0 && <em>{unread}<span className="sr-only"> {w('isNew')}</span></em>}</NavLink>)}</nav>}
    </>
  );
}
export const Group = ({ title, children, plain = false }: { title?: string; children: ReactNode; plain?: boolean }) => <section className="ca-group">{title && <h2>{title}</h2>}{plain ? children : <ul className="ca-list">{children}</ul>}</section>;
/** A row of a list. With `to` or `onClick` the whole row is the target. */
export function Row({ icon, title, say, tag, tone = 'plain', to, onClick }: { icon?: LucideIcon; title: ReactNode; say?: ReactNode; tag?: string; tone?: 'plain' | 'good' | 'wait' | 'new'; to?: string; onClick?: () => void }) {
  const body = <>{icon && <Icon of={icon} />}<span className="ca-row__text"><b>{title}</b>{say && <span>{say}</span>}</span>{tag && <em className={`ca-tag ca-tag--${tone}`}>{tag}</em>}{(to || onClick) && <Icon of={ChevronRight} size={20} />}</>;
  return <li>{to ? <Link className="ca-row" to={to}>{body}</Link> : onClick ? <button type="button" className="ca-row" onClick={onClick}>{body}</button> : <div className="ca-row">{body}</div>}</li>;
}
/** A fact: the name of a thing above its value. */
export const Fact = ({ k, v }: { k: string; v: ReactNode }) => <div className="ca-fact"><dt>{k}</dt><dd>{v}</dd></div>;
export const Note = ({ title, children, tone = 'wait', role }: { title?: string; children?: ReactNode; tone?: 'wait' | 'bad' | 'good'; role?: string }) => <div className={`ca-note ca-note--${tone}`} role={role}>{title && <b>{title}</b>}{children && <p>{children}</p>}</div>;
export const Say = ({ children }: { children: ReactNode }) => <p className="ca-say">{children}</p>;
export function Button({ children, kind = 'main', ...rest }: { children: ReactNode; kind?: 'main' | 'line' | 'red' } & Omit<React.ButtonHTMLAttributes<HTMLButtonElement>, 'className'>) { return <button type="button" {...rest} className={`ca-btn ca-btn--${kind}`}>{children}</button>; }
export const LinkButton = ({ to, children, kind = 'main' }: { to: string; children: ReactNode; kind?: 'main' | 'line' }) => <Link to={to} className={`ca-btn ca-btn--${kind}`}>{children}</Link>;
export function Field({ label, hint, children }: { label: string; hint?: string; children: (p: { id: string; 'aria-describedby'?: string }) => ReactNode }) {
  const id = useId();
  return <div className="ca-field"><label htmlFor={id}>{label}</label>{children({ id, 'aria-describedby': hint ? `${id}h` : undefined })}{hint && <p id={`${id}h`}>{hint}</p>}</div>;
}
/** One choice out of a few, or several (many). The whole row is the target. */
export function Choices<T extends string>({ legend, name, options, value, onChange, hideLegend = false }: { legend: string; name: string; options: [T, string][]; value: T | null; onChange: (v: T) => void; hideLegend?: boolean }) {
  return <fieldset className="ca-choices"><legend className={hideLegend ? 'sr-only' : undefined}>{legend}</legend><div>{options.map(([v, t]) => <label key={v}><span>{t}</span><input type="radio" name={name} checked={value === v} onChange={() => onChange(v)} /></label>)}</div></fieldset>;
}
export const Switch = ({ label, say, on, onChange }: { label: string; say?: string; on: boolean; onChange: (v: boolean) => void }) => { const id = useId(); return <div className="ca-switch"><label htmlFor={id}><b>{label}</b></label><input id={id} type="checkbox" role="switch" aria-describedby={say ? `${id}s` : undefined} checked={on} onChange={(e) => onChange(e.target.checked)} />{say && <p id={`${id}s`}>{say}</p>}</div>; };
/** A question that rises from the bottom, for something that cannot be undone. */
export function Sheet({ open, title, children, onClose }: { open: boolean; title: string; children: ReactNode; onClose: () => void }) {
  const d = useRef<HTMLDialogElement>(null), id = useId();
  useEffect(() => { const el = d.current; if (!el) return; if (open && !el.open) el.showModal(); if (!open && el.open) el.close(); }, [open]);
  return <dialog ref={d} className="ca-sheet" aria-labelledby={id} onClose={onClose} onClick={(e) => { if (e.target === d.current) onClose(); }}><div><h2 id={id}>{title}</h2>{children}</div></dialog>;
}
/** The four states of every page that asks the server: waiting, failed, empty (left to the page) and ready. */
export function Loaded<T>({ of, children }: { of: { data: T | null; error: string | null; loading: boolean; reload: () => void }; children: (d: T) => ReactNode }) {
  const w = useWords();
  if (of.error) return <Note tone="bad" title={of.error} role="alert"><button type="button" className="ca-link" onClick={of.reload}>{w('retry')}</button></Note>;
  if (of.loading || of.data === null) return <div className="ca-wait" role="status"><span className="sr-only">{w('loading')}</span><i /><i /><i /></div>;
  return <>{children(of.data)}</>;
}
