import { ConfirmInline, useConfirmStep } from './ConfirmButton';
import { useCallback, useId, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { explain } from '../api';
import { isEmpty } from './useLoad';
import { useSession } from '../session';

export function PageHeader({ title, description }: { title: string; description?: string }) {
  return <header className="page-header"><h1 tabIndex={-1} id="page-title">{title}</h1>{description && <p className="muted">{description}</p>}</header>;
}

export function Section({ title, children }: { title: string; children: ReactNode }) {
  return <section className="card" aria-label={title}><h2>{title}</h2>{children}</section>;
}

export function Field({ label, children, hint }: { label: string; children: (id: string) => ReactNode; hint?: string }) {
  const id = useId();
  return <div className="field"><label htmlFor={id}>{label}</label>{children(id)}{hint && <small className="muted">{hint}</small>}</div>;
}

export function Notice({ kind, children }: { kind: 'error' | 'success' | 'info'; children: ReactNode }) {
  return <div className={`notice ${kind}`} role={kind === 'error' ? 'alert' : 'status'}>{children}</div>;
}

/** Runs an async action and exposes busy/error/done state in the user's language. */
export function useAction() {
  const { lang, t } = useSession();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const run = useCallback(async <T,>(fn: () => Promise<T>): Promise<T | undefined> => {
    setBusy(true); setError(null); setDone(false);
    try { const r = await fn(); setDone(true); return r; }
    catch (e) { setError(explain(e, lang)); return undefined; }
    finally { setBusy(false); }
  }, [lang]);
  const status = <>{error && <Notice kind="error">{error}</Notice>}{done && !error && <Notice kind="success">{t('done')}</Notice>}</>;
  return { run, busy, status };
}

/**
 * A form with one submit button. With `confirm`, the submit is destructive: after the browser's own validation passes, the
 * button asks for confirmation inline, and only "Confirm" calls onSubmit; cancelling changes nothing and refocuses the button.
 */
export function Form({ onSubmit, busy, submitLabel, children, confirm = false }: { onSubmit: () => void; busy: boolean; submitLabel: string; children: ReactNode; confirm?: boolean }) {
  const step = useConfirmStep<HTMLButtonElement>(busy);
  const handle = (e: FormEvent) => { e.preventDefault(); if (confirm) step.ask(); else onSubmit(); };
  return (
    <form onSubmit={handle} className="form">{children}
      {confirm && step.asking
        ? <ConfirmInline label={submitLabel} disabled={busy} onCancel={step.cancel} onConfirm={() => { step.done(); onSubmit(); }} />
        : <button ref={step.opener} type="submit" className="btn primary" disabled={busy}>{submitLabel}</button>}
    </form>
  );
}

export function Table({ caption, head, rows }: { caption: string; head: string[]; rows: ReactNode[][] }) {
  const { t } = useSession();
  if (rows.length === 0) return <p className="muted">{t('none')}</p>;
  return (
    <div className="table-wrap" tabIndex={0} role="region" aria-label={caption}>
      <table><caption className="sr-only">{caption}</caption>
        <thead><tr>{head.map((h) => <th key={h} scope="col">{h}</th>)}</tr></thead>
        <tbody>{rows.map((r, i) => <tr key={i}>{r.map((c, j) => <td key={j} data-label={head[j]}>{c}</td>)}</tr>)}</tbody>
      </table>
    </div>
  );
}

export const uuid = (): string => crypto.randomUUID();
export const when = (iso: string | undefined, lang: string) => (iso ? new Date(iso).toLocaleString(lang) : '');

export function StatusBadge({ text, tone }: { text: string; tone: 'neutral' | 'info' | 'warning' | 'success' | 'danger' }) {
  const mark = { neutral: '○', info: '◔', warning: '!', success: '✓', danger: '✕' }[tone];
  return <span className={`badge ${tone}`}><span aria-hidden="true">{mark}</span> {text}</span>;
}

export const toneOf = (state: string): 'neutral' | 'info' | 'warning' | 'success' | 'danger' =>
  ['APPROVED', 'ACTIVE', 'VERIFIED', 'PUBLISHED'].includes(state) ? 'success' : ['REJECTED', 'REVOKED', 'EXPIRED'].includes(state) ? 'danger'
    : ['REQUESTED', 'SUBMITTED', 'IMPORTED'].includes(state) ? 'info' : 'neutral';

/** Shows loading, a failure with a retry button, or the data. A failed or pending request is never displayed as "no records". */
export function Async<T>({ load, children }: { load: { data: T | null | undefined; error: string | null; loading: boolean; reload: () => void }; children: (data: T) => ReactNode }) {
  const { t } = useSession();
  if (load.error) return <div role="alert" className="notice error">{load.error} <button className="btn small" onClick={load.reload}>{t('retry')}</button></div>;
  if (load.loading) return <p className="muted" role="status">{t('loading')}</p>;
  // undefined (a 204 or empty body) is treated exactly like null: nothing to show, never passed to the page.
  if (isEmpty(load.data)) return <p className="muted" role="status">{t('none')}</p>;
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
