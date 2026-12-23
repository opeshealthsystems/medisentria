import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { NotAvailable, Skeleton, type Tone } from '../components/pattern/kit';
import { loc } from '../format';

/** A figure is a number only when the server returned one; anything else is the words "Not available", never 0. */
export const num = (v: unknown): number | undefined => (typeof v === 'number' && Number.isFinite(v) ? v : undefined);

export function HomeFigure({ value, loading, error, na }: { value: number | undefined; loading: boolean; error: boolean; na: string }) {
  if (error) return <NotAvailable>{na}</NotAvailable>;
  if (loading) return <Skeleton w={64} h={32} />;
  if (value === undefined) return <NotAvailable>{na}</NotAvailable>;
  return <>{value}</>;
}

export interface HomeKpi { key: string; icon: ReactNode; tone: Tone; label: string; value: ReactNode; to?: string }

/** The figures strip shared by the role homes (same look as My work). */
export function KpiStrip({ kpis, label }: { kpis: HomeKpi[]; label: string }) {
  return (
    <section className="mw-gap" aria-label={label}>
      <ul className={`mw-kpis${kpis.length > 5 ? ' mw-kpis--tight' : ''}`}>{kpis.map((k) => {
        const body = (
          <>
            <span className={`mw-dot mw-dot--${k.tone}`} aria-hidden="true">{k.icon}</span>
            {k.to && <ArrowRight className="mw-kpi-go" size={16} aria-hidden="true" focusable="false" />}
            <span className="mw-kpi-body"><span className="mc-small mc-muted">{k.label}</span><span className="mw-num">{k.value}</span></span>
          </>
        );
        return <li key={k.key}>{k.to ? <Link className="mc-card mw-kpi mw-kpi--link" to={k.to}>{body}</Link> : <div className="mc-card mw-kpi">{body}</div>}</li>;
      })}</ul>
    </section>
  );
}

/** A calendar date from the server ("2026-03-04", no time or zone) shown as that same day in every time zone. Parsed as UTC midnight and formatted in UTC, so a browser behind UTC never shows the day before. */
export const calendarDate = (iso: string, lang: string): string => {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(loc(lang), { timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric' });
};
