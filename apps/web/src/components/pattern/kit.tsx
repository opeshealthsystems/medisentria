import type { ReactNode } from 'react';
import { AlertOctagon, AlertTriangle, CheckCircle2, CircleDashed, Clock, Info, Send, XCircle } from 'lucide-react';

export type Tone = 'danger' | 'danger-solid' | 'warning' | 'info' | 'success' | 'neutral';
const ICON: Record<Tone, typeof Info> = { danger: AlertTriangle, 'danger-solid': AlertOctagon, warning: Clock, info: Send, success: CheckCircle2, neutral: CircleDashed };

/** Status pill: icon and word always together. The tone is chosen by the caller from the STORED status value, never by reading the word. */
export function StatusPill({ tone, children }: { tone: Tone; children: ReactNode }) {
  const I = ICON[tone];
  return <span className={`mc-pill mc-pill--${tone}`}><I size={16} aria-hidden="true" focusable="false" />{children}</span>;
}

export function Skeleton({ w = '100%', h = 20 }: { w?: string | number; h?: number }) {
  return <span className="mc-skel" style={{ width: w, height: h }} aria-hidden="true" />;
}

export function NotAvailable({ children }: { children: ReactNode }) {
  return <span className="mc-na">{children}</span>;
}

export function Banner({ tone, icon, children, role }: { tone: 'warning' | 'info'; icon?: ReactNode; children: ReactNode; role?: 'status' | 'alert' }) {
  return <div className={`mc-banner mc-banner--${tone}`} role={role ?? 'status'}>{icon ?? (tone === 'warning' ? <AlertTriangle size={20} aria-hidden="true" focusable="false" /> : <Info size={20} aria-hidden="true" focusable="false" />)}<div>{children}</div></div>;
}

export function ErrorLine({ text, retryLabel, onRetry }: { text: string; retryLabel: string; onRetry: () => void }) {
  return <div className="mc-banner mc-banner--warning" role="alert"><XCircle size={20} aria-hidden="true" focusable="false" /><div>{text} <button className="mc-btn" type="button" onClick={onRetry}>{retryLabel}</button></div></div>;
}
