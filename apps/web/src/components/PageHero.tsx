import type { ReactNode } from 'react';
import { usePub } from './PublicShell';
import '../pages/pageHero.css';

/**
 * Shared header for the public information pages (atlas direction): dark ink band, small kicker, the one h1 in the serif face,
 * a calm lead paragraph and one restrained linework figure. The figure is decorative (aria-hidden); its caption is plain text.
 */
export function PageHero({ id, title, lead, art, caption, children }: { id: string; title: string; lead: string; art?: ReactNode; caption?: string; children?: ReactNode }) {
  const p = usePub();
  return (
    <section className="p-surface-ink page-hero" aria-labelledby={id}>
      <div className="p-container page-hero-inner">
        <div className="page-hero-copy">
          <p className="p-kicker p-rise">{p('pub.pilotBadge')}</p>
          <h1 id={id} className="page-hero-title p-rise">{title}</h1>
          <p className="p-lead page-hero-lead p-rise">{lead}</p>
          {children}
        </div>
        {art && (
          <figure className="p-figure page-hero-figure p-rise">
            <div className="page-hero-art" aria-hidden="true">{art}</div>
            {caption && <figcaption className="p-caption">{caption}</figcaption>}
          </figure>
        )}
      </div>
    </section>
  );
}

/* ---- Linework figures (decorative, flat, stroke-only; colour comes from CSS so they follow the surface) ---- */

const TAU = Math.PI * 2;

/** Double helix as precise linework: two strands, base-pair rungs at even spacing, one amber base pair. */
export function HelixLines() {
  const W = 360, H = 220, cy = 110, amp = 62, period = 120, rungs = 36;
  const pts = (sign: 1 | -1) => Array.from({ length: 73 }, (_, i) => { const x = (i / 72) * W; return `${x.toFixed(1)},${(cy + sign * amp * Math.sin((x / period) * TAU)).toFixed(1)}`; }).join(' ');
  return (
    <svg viewBox={`0 0 ${W} ${H}`} className="fig-svg" focusable="false">
      {Array.from({ length: rungs }, (_, i) => {
        const x = ((i + 0.5) / rungs) * W; const y = amp * Math.sin((x / period) * TAU);
        return <line key={i} x1={x} x2={x} y1={cy - y} y2={cy + y} className={i === 21 ? 'fig-accent' : 'fig-fine'} />;
      })}
      <polyline points={pts(1)} className="fig-line" fill="none" />
      <polyline points={pts(-1)} className="fig-line" fill="none" />
    </svg>
  );
}

/** Concentric rings with graduated ticks, one sweep line and a few signal points. */
export function RingLines() {
  const C = 110, radii = [28, 52, 76, 100];
  const ticks = Array.from({ length: 72 }, (_, i) => { const a = (i / 72) * TAU, r1 = 100, r2 = i % 6 === 0 ? 108 : 104; return { i, x1: C + r1 * Math.cos(a), y1: C + r1 * Math.sin(a), x2: C + r2 * Math.cos(a), y2: C + r2 * Math.sin(a) }; });
  const dots: [number, number, boolean][] = [[0.62, -0.4, true], [-0.5, 0.35, false], [0.2, 0.7, false], [-0.15, -0.65, false]];
  return (
    <svg viewBox="0 0 220 220" className="fig-svg fig-square" focusable="false">
      {radii.map((r) => <circle key={r} cx={C} cy={C} r={r} className="fig-fine" fill="none" />)}
      {ticks.map((t) => <line key={t.i} x1={t.x1} y1={t.y1} x2={t.x2} y2={t.y2} className="fig-fine" />)}
      <line x1={C - 100} y1={C} x2={C + 100} y2={C} className="fig-fine" /><line x1={C} y1={C - 100} x2={C} y2={C + 100} className="fig-fine" />
      <line x1={C} y1={C} x2={C + 90 * Math.cos(-0.7)} y2={C + 90 * Math.sin(-0.7)} className="fig-accent" />
      {dots.map(([dx, dy, hot], i) => <circle key={i} cx={C + dx * 100} cy={C + dy * 100} r={hot ? 5 : 3.5} className={hot ? 'fig-dot-hot' : 'fig-dot'} />)}
    </svg>
  );
}
