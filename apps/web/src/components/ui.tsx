import { useCallback, useState, type FormEvent, type ReactNode } from 'react';
import { explain } from '../api';
import { useSession } from '../session';

export function PageHeader({ title, description }: { title: string; description?: string }) {
  return <header className="page-header"><h1 tabIndex={-1} id="page-title">{title}</h1>{description && <p className="muted">{description}</p>}</header>;
}

export function Section({ title, children }: { title: string; children: ReactNode }) {
  return <section className="card" aria-label={title}><h2>{title}</h2>{children}</section>;
}

export function Field({ label, children, hint }: { label: string; children: (id: string) => ReactNode; hint?: string }) {
  const id = 'f-' + label.replace(/\W+/g, '-').toLowerCase();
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

export function Form({ onSubmit, busy, submitLabel, children }: { onSubmit: () => void; busy: boolean; submitLabel: string; children: ReactNode }) {
  const handle = (e: FormEvent) => { e.preventDefault(); onSubmit(); };
  return <form onSubmit={handle} className="form">{children}<button type="submit" className="btn primary" disabled={busy}>{submitLabel}</button></form>;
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
