import { useState, type KeyboardEvent, type PointerEvent } from 'react';
import type { Key } from '../i18n';
import { loc } from '../format';
import { useSession } from '../session';
import '../pages/pageWidgets.css';

export interface TrendPoint { month: string; value: number | null; status: string }
export const monthName = (m: string, lang: string, style: 'short' | 'long' = 'short') => new Date(`${m}-01T00:00:00Z`).toLocaleDateString(loc(lang), { month: style, year: 'numeric', timeZone: 'UTC' });

/** One measure by month: a single series, so no legend. The line above always reads one month out; arrow keys and pointer choose it. */
export function Trend({ trend, name, unit = '' }: { trend: TrendPoint[]; name: string; /** Written after the number, for example " %". */ unit?: string }) {
  const { t, lang } = useSession();
  const [picked, setPicked] = useState<number | null>(null);
  const at = Math.min(picked ?? trend.length - 1, trend.length - 1);
  const max = Math.max(0, ...trend.map((p) => p.value ?? 0));
  const cell = trend[at];
  if (!cell) return null;
  const onKeyDown = (e: KeyboardEvent) => {
    const next = { ArrowLeft: at - 1, ArrowRight: at + 1, Home: 0, End: trend.length - 1 }[e.key];
    if (next === undefined) return;
    e.preventDefault(); setPicked(Math.min(Math.max(next, 0), trend.length - 1));
  };
  const onPointer = (e: PointerEvent<HTMLDivElement>) => {
    const box = e.currentTarget.getBoundingClientRect();
    setPicked(Math.min(trend.length - 1, Math.max(0, Math.floor(((e.clientX - box.left) / box.width) * trend.length))));
  };
  return (
    <figure className="trend">
      <figcaption>{name}</figcaption>
      <p className="trend-read" aria-live="polite">{cell.status === 'OK' ? <strong>{(cell.value ?? 0).toLocaleString(loc(lang))}{unit}</strong> : <span>{t(`dashs.${cell.status}` as Key)}</span>} <span className="muted">{monthName(cell.month, lang)}</span></p>
      <div className="trend-plot" role="group" tabIndex={0} aria-label={t('dashx.trendLabel', { name })} onKeyDown={onKeyDown} onPointerMove={onPointer} onPointerDown={onPointer} onPointerLeave={() => setPicked(null)}>
        <span className="trend-max" aria-hidden="true">{max > 0 ? `${max.toLocaleString(loc(lang))}${unit}` : ''}</span>
        <div className="trend-bars" aria-hidden="true">
          {trend.map((p, i) => (
            <span key={p.month} className={`trend-slot${i === at && picked !== null ? ' on' : ''}`}>
              {p.status === 'OK' ? (p.value ? <i className="trend-bar" style={{ height: `${Math.max(2, (100 * p.value) / max)}%` }} /> : null) : <i className="trend-gap" />}
            </span>
          ))}
        </div>
      </div>
      <div className="trend-axis muted" aria-hidden="true"><span>{monthName(trend[0].month, lang)}</span>{trend.length > 1 && <span>{monthName(trend[trend.length - 1].month, lang)}</span>}</div>
    </figure>
  );
}
