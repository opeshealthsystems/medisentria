import { ConfirmInline, useConfirmStep } from './ConfirmButton';
import { useCallback, useId, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { explain, isStepUpRequired } from '../api';
import { StepUpPrompt } from './StepUpPrompt';
import { isEmpty } from './useLoad';
import { useSession } from '../session';
import { useUnsavedChanges } from '../hooks/useUnsavedChanges';
import { markSubmitting, settleSubmit } from '../hooks/unsavedRegistry';
import { Circle, CircleAlert, CircleCheck, Clock, Info, Inbox, TriangleAlert } from 'lucide-react';
import './components.css';
import { loc } from '../format';

export function PageHeader({ title, description }: { title: string; description?: string }) {
  return <header className="page-header"><h1 tabIndex={-1} id="page-title">{title}</h1>{description && <About text={description} />}</header>;
}

/** What a page is for, one tap away beside its title, so the page itself starts with its content. */
export function About({ text }: { text: string }) {
  const { t } = useSession();
  const [open, setOpen] = useState(false);
  return <details className="page-about" onToggle={(e) => setOpen(e.currentTarget.open)} onKeyDown={(e) => { if (e.key === 'Escape') { e.currentTarget.open = false; e.currentTarget.querySelector('summary')?.focus(); } }}>
    <summary aria-label={t('aboutPage')} title={t('aboutPage')}><Info size={20} aria-hidden="true" focusable="false" /></summary>{open && <p>{text}</p>}</details>;
}

export function Section({ title, children }: { title: string; children: ReactNode }) {
  return <section className="card" aria-label={title}><h2>{title}</h2>{children}</section>;
}

export function Field({ label, children, hint }: { label: string; children: (id: string) => ReactNode; hint?: string }) {
  const id = useId();
  return <div className="field"><label htmlFor={id}>{label}</label>{children(id)}{hint && <small className="muted">{hint}</small>}</div>;
}

export type NoticeKind = 'error' | 'success' | 'info' | 'warning' | 'danger';
/** Shared message box. Errors and dangers announce as alerts by default; pass role to override (e.g. "note" for static guidance). */
export function Notice({ kind, role, label, children }: { kind: NoticeKind; role?: 'alert' | 'status' | 'note' | 'dialog'; label?: string; children: ReactNode }) {
  return <div className={`notice ${kind}`} role={role ?? (kind === 'error' || kind === 'danger' ? 'alert' : 'status')} aria-label={label}><NoticeIcon kind={kind} /><div className="notice-body">{children}</div></div>;
}

const NOTICE_ICON = { error: CircleAlert, danger: TriangleAlert, warning: TriangleAlert, success: CircleCheck, info: Info } as const;
/** Leading icon of a notice or banner: the word says the same thing, the icon and colour only support it. */
export function NoticeIcon({ kind }: { kind: NoticeKind }) {
  const I = NOTICE_ICON[kind];
  return <span className="notice-icon"><I size={20} strokeWidth={2} aria-hidden="true" focusable="false" /></span>;
}

/** Runs an async action and exposes busy/error/done state in the user's language. */
export function useAction() {
  const { lang, t } = useSession();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [stepUp, setStepUp] = useState(false);
  const run = useCallback(async <T,>(fn: () => Promise<T>): Promise<T | undefined> => {
    setBusy(true); setError(null); setDone(false); setStepUp(false);
    try { const r = await fn(); settleSubmit(true); setDone(true); return r; }
    catch (e) { settleSubmit(false); setError(explain(e, lang)); setStepUp(isStepUpRequired(e)); return undefined; }
    finally { setBusy(false); }
  }, [lang]);
  const status = <>{error && <Notice kind="error">{error}</Notice>}{error && stepUp && <StepUpPrompt />}{done && !error && <Notice kind="success">{t('done')}</Notice>}</>;
  return { run, busy, status };
}

/**
 * A form with one submit button. With `confirm`, the submit is destructive: after the browser's own validation passes, the
 * button asks for confirmation inline, and only "Confirm" calls onSubmit; cancelling changes nothing and refocuses the button.
 */
export function Form({ onSubmit, busy, submitLabel, children, confirm = false }: { onSubmit: () => void; busy: boolean; submitLabel: string; children: ReactNode; confirm?: boolean }) {
  // Any edit marks the form dirty (warns before leaving). It stays dirty while the save is pending and after a failed save;
  // only a successful action (useAction) clears it, before the page navigates away.
  const dirty = useRef(false);
  useUnsavedChanges(dirty);
  const step = useConfirmStep<HTMLButtonElement>(busy);
  const formRef = useRef<HTMLFormElement>(null);
  const send = () => { markSubmitting(dirty); onSubmit(); };
  const handle = (e: FormEvent) => { e.preventDefault(); if (confirm) step.ask(); else send(); };
  return (
    <form ref={formRef} onSubmit={handle} onInput={() => { dirty.current = true; }} onChange={() => { dirty.current = true; }} className="form">{children}
      {confirm && step.asking
        ? <div className="form-actions"><ConfirmInline label={submitLabel} disabled={busy} onCancel={step.cancel} onConfirm={() => {
          // Fields may have changed while the prompt was open: re-run the browser's validation before sending.
          const valid = formRef.current?.reportValidity() ?? true;
          step.done();
          if (valid) send();
        }} /></div>
        : <div className="form-actions"><button ref={step.opener} type="submit" className="btn primary" disabled={busy}>{submitLabel}</button></div>}
    </form>
  );
}

/** numeric lists the column indexes holding numbers; those columns are right-aligned. */
/** The server loads lists up to a fixed size (newest first). A list of exactly that size may have older entries that are not shown. */
export const LIST_LIMITS: readonly number[] = [100, 200, 300, 500, 1000];
export const mayBeCapped = (n: number): boolean => LIST_LIMITS.includes(n);

/** paged: the list is keyset-paged (see Pager), so a full page is not a cut-off and the cut-off notice is not shown. */
export function Table({ caption, head, rows, numeric = [], paged = false }: { caption: string; head: string[]; rows: ReactNode[][]; numeric?: number[]; paged?: boolean }) {
  const num = (j: number) => (numeric.includes(j) ? 'num' : undefined);
  const { t } = useSession();
  if (rows.length === 0) return <p className="muted">{t('none')}</p>;
  return (
    <>
    <div className="table-wrap" tabIndex={0} role="region" aria-label={caption}>
      <table><caption className="sr-only">{caption}</caption>
        <thead><tr>{head.map((h) => <th key={h} scope="col" className={num(head.indexOf(h))}>{h}</th>)}</tr></thead>
        <tbody>{rows.map((r, i) => <tr key={i}>{r.map((c, j) => <td key={j} data-label={head[j]} className={num(j)}>{c}</td>)}</tr>)}</tbody>
      </table>
    </div>
    {!paged && mayBeCapped(rows.length) && <p className="muted" role="note">{t('listCapNote', { n: rows.length })}</p>}
    </>
  );
}

/** Load more / count line under a paged list. A real button (keyboard and touch), a polite status for assistive technology, and a retry that keeps the rows already shown. */
export function Pager({ list, count }: { list: { hasMore: boolean; loadMore: () => void; loadingMore: boolean; refreshing?: boolean; moreError: string | null }; count: number }) {
  const { t } = useSession();
  if (count === 0 && !list.hasMore) return null;
  return (
    <div className="pager">
      <p className="muted" role="status" aria-live="polite">{list.hasMore ? t('pagerShown', { n: count }) : t('pagerEnd', { n: count })}</p>
      {list.moreError && <div role="alert" className="notice error">{list.moreError}</div>}
      {list.hasMore && <button type="button" className="btn" disabled={list.loadingMore || list.refreshing} aria-busy={list.loadingMore || list.refreshing} onClick={list.loadMore}>{list.loadingMore ? t('loading') : t(list.moreError ? 'retry' : 'cmdMore')}</button>}
    </div>
  );
}

export const uuid = (): string => crypto.randomUUID();
export const when = (iso: string | undefined, lang: string) => (iso ? new Date(iso).toLocaleString(loc(lang), { dateStyle: 'medium', timeStyle: 'short' }) : '');

const BADGE_ICON = { neutral: Circle, info: Info, warning: Clock, success: CircleCheck, danger: CircleAlert } as const;
export function StatusBadge({ text, tone }: { text: string; tone: 'neutral' | 'info' | 'warning' | 'success' | 'danger' }) {
  const I = BADGE_ICON[tone];
  return <span className={`badge ${tone}`}><I size={16} strokeWidth={2} aria-hidden="true" focusable="false" /> {text}</span>;
}

export const toneOf = (state: string): 'neutral' | 'info' | 'warning' | 'success' | 'danger' =>
  ['APPROVED', 'ACTIVE', 'VERIFIED', 'PUBLISHED'].includes(state) ? 'success' : ['REJECTED', 'REVOKED', 'EXPIRED'].includes(state) ? 'danger'
    : ['REQUESTED', 'SUBMITTED', 'IMPORTED'].includes(state) ? 'info'
      : ['SUSPENDED', 'DUPLICATE_FLAGGED', 'PENDING', 'PENDING_REVIEW', 'OVERDUE'].includes(state) ? 'warning' : 'neutral';

/** Shows loading, a failure with a retry button, or the data. A failed or pending request is never displayed as "no records". */
export function Async<T>({ load, children }: { load: { data: T | null | undefined; error: string | null; loading: boolean; reload: () => void }; children: (data: T) => ReactNode }) {
  const { t } = useSession();
  if (load.error) return <div role="alert" className="notice error"><NoticeIcon kind="error" /><div className="notice-body">{load.error} <button className="btn small" onClick={load.reload}>{t('retry')}</button></div></div>;
  if (load.loading) return <div className="state state-loading muted" role="status"><span className="skeleton-rows" aria-hidden="true"><i /><i /><i /></span><span>{t('loading')}</span></div>;
  // undefined (a 204 or empty body) is treated exactly like null: nothing to show, never passed to the page.
  if (isEmpty(load.data)) return <div className="state state-empty muted" role="status"><Inbox size={20} strokeWidth={2} aria-hidden="true" focusable="false" /><span>{t('none')}</span></div>;
  return <>{children(load.data as T)}</>;
}

/**
 * Stable idempotency key per submission. The same form content reuses the same key, so a retry after a lost response is the same
 * request; changing the content, or a confirmed success, starts a new one.
 */
export function useRequestKey() {
  const ref = useRef<{ fp: string; id: string } | null>(null);
  return {
    forContent: (content: unknown): string => {
      const fp = JSON.stringify(content);
      if (!ref.current || ref.current.fp !== fp) ref.current = { fp, id: uuid() };
      return ref.current.id;
    },
    done: () => { ref.current = null; },
  };
}

/** Filter controls above a list: a responsive grid that collapses to one column on small screens. Pass onSubmit to render a form. */
export function FilterBar({ children, onSubmit }: { children: ReactNode; onSubmit?: (e: FormEvent<HTMLFormElement>) => void }) {
  return onSubmit ? <form className="filter-bar" onSubmit={onSubmit}>{children}</form> : <div className="filter-bar">{children}</div>;
}

/** A single checkbox with its label correctly associated by id. */
export function CheckboxField({ label, checked, onChange, hint }: { label: string; checked: boolean; onChange: (checked: boolean) => void; hint?: string }) {
  const id = useId();
  return <div className="field checkbox-field"><span className="checkbox-row"><input id={id} type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} /><label htmlFor={id}>{label}</label></span>{hint && <small className="muted">{hint}</small>}</div>;
}

/** A titled group inside a card. Use instead of nesting a Section (card) inside another card. */
export function SubSection({ title, children }: { title: string; children: ReactNode }) {
  return <section className="subsection" aria-label={title}><h3>{title}</h3>{children}</section>;
}

/** Filter chips with counts: a toggle group (aria-pressed). Unselected white with dark text, selected solid navy. */
export function Chips<T extends string>({ label, value, onChange, options }: { label: string; value: T; onChange: (v: T) => void; options: { value: T; label: string; count?: number }[] }) {
  return (
    <div className="chips" role="group" aria-label={label}>
      {options.map((o) => (
        <button key={o.value} type="button" className="chip" aria-pressed={o.value === value} onClick={() => onChange(o.value)}>
          {o.label}{o.count !== undefined && <span className="chip-count">{o.count}</span>}
        </button>
      ))}
    </div>
  );
}

const KPI_ICON = { neutral: Circle, info: Info, warning: Clock, success: CircleCheck, danger: CircleAlert } as const;
/** One figure: small label, large tabular number, optional status dot and link. A missing figure is "Not available", never 0. */
export function KpiCard({ label, value, tone = 'neutral', unavailable, icon, hint }: { label: string; value: ReactNode; tone?: 'neutral' | 'info' | 'warning' | 'success' | 'danger'; unavailable?: string; icon?: ReactNode; hint?: string }) {
  const Fallback = KPI_ICON[tone];
  return (
    <div className={`kpi ${tone}`}>
      <span className="kpi-dot" aria-hidden="true">{icon ?? <Fallback size={20} aria-hidden="true" focusable="false" />}</span>
      <div className="kpi-body">
        <span className="kpi-label">{label}</span>
        {unavailable ? <span className="kpi-value kpi-na">{unavailable}</span> : <span className="kpi-value">{value}</span>}
        {hint && <small className="muted">{hint}</small>}
      </div>
    </div>
  );
}

/** A full-width banner with one action, for something that needs attention now (red for critical, amber for late). */
export function AlertBanner({ kind, title, children, action }: { kind: 'danger' | 'warning' | 'info'; title: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className={`banner ${kind}`} role={kind === 'danger' ? 'alert' : 'status'}>
      <NoticeIcon kind={kind} />
      <div className="banner-text"><strong>{title}</strong>{children && <span> {children}</span>}</div>
      {action && <div className="banner-action">{action}</div>}
    </div>
  );
}

/** Nothing to show yet: says why and offers the next permitted action. */
export function EmptyState({ title, children, action }: { title: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className="empty-state">
      <Inbox size={24} strokeWidth={2} aria-hidden="true" focusable="false" />
      <strong>{title}</strong>
      {children && <p className="muted">{children}</p>}
      {action}
    </div>
  );
}

/** Placeholder bars while data loads (decorative; pair with a status text for screen readers). */
export function SkeletonRows({ rows = 3 }: { rows?: number }) {
  return <span className="skeleton-rows" aria-hidden="true">{Array.from({ length: rows }, (_, i) => <i key={i} />)}</span>;
}
