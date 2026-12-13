import type { CSSProperties, ReactElement } from 'react';
import '../bioart.css';

/**
 * Decorative scientific-diagram art: flat solid fills and 2px strokes in project tokens, no gradients, shadows or glow.
 * Everything is aria-hidden and contains no text. Motion is transform-only and switched off by prefers-reduced-motion
 * (resting state is fully visible).
 */
interface ArtProps { size?: number | string; className?: string; style?: CSSProperties; /** Position when nested inside another svg (PathogenField). */ x?: number; y?: number }
const base = (cls: string, a: ArtProps) => ({ className: `bio ${cls}${a.className ? ` ${a.className}` : ''}`, style: a.style, x: a.x, y: a.y, 'aria-hidden': true as const, focusable: false as const });

const PERIOD = 96; // one full turn of the helix, in drawing units

/** Double helix. orientation: the direction it runs. periods: visible turns. One extra turn is drawn so the loop is seamless. */
export function DnaHelix({ orientation = 'vertical', periods = 3, size = '100%', animated = true, className, style }: ArtProps & { orientation?: 'vertical' | 'horizontal'; periods?: number; animated?: boolean }): ReactElement {
  const A = 22, W = 60, n = periods + 1, len = n * PERIOD;
  const pt = (t: number, s: number) => ({ u: W / 2 + s * A * Math.sin((t / PERIOD) * 2 * Math.PI), v: t });
  const strand = (s: number) => {
    const pts: string[] = [];
    for (let t = 0; t <= len; t += 4) { const { u, v } = pt(t, s); pts.push(`${orientation === 'vertical' ? u : v},${orientation === 'vertical' ? v : u}`); }
    return `M${pts.join(' L')}`;
  };
  const rungs: ReactElement[] = [];
  for (let t = 6; t < len; t += 12) {
    const a = pt(t, 1), b = pt(t, -1);
    if (Math.abs(a.u - b.u) < 6) continue;
    const x1 = orientation === 'vertical' ? a.u : a.v, y1 = orientation === 'vertical' ? a.v : a.u, x2 = orientation === 'vertical' ? b.u : b.v, y2 = orientation === 'vertical' ? b.v : b.u;
    rungs.push(<g key={t}><line className="dna-rung" x1={x1} y1={y1} x2={x2} y2={y2} /><circle className="dna-node-a" cx={x1} cy={y1} r={3.2} /><circle className="dna-node-b" cx={x2} cy={y2} r={3.2} /></g>);
  }
  const vb = orientation === 'vertical' ? `0 0 ${W} ${periods * PERIOD}` : `0 0 ${periods * PERIOD} ${W}`;
  // Vertical: fixed width, height follows the drawing. Horizontal: fixed height, fills the width and clips at the container's edge.
  const dim = orientation === 'vertical' ? { width: size, height: 'auto' } : { width: '100%', height: size };
  return (
    <svg {...base(`dna dna-${orientation}`, { className, style })} viewBox={vb} preserveAspectRatio={orientation === 'vertical' ? 'xMidYMin slice' : 'xMinYMid slice'} {...dim}>
      <g className={animated ? 'dna-flow' : undefined}>
        <path className="dna-strand-b" d={strand(-1)} />
        {rungs}
        <path className="dna-strand-a" d={strand(1)} />
      </g>
    </svg>
  );
}

/** Enveloped virus: round body, evenly spaced spike stalks with heads, surface proteins and an inner core. flagged marks it as the detected signal. */
export function VirusParticle({ size = 120, flagged = false, className, style, x, y }: ArtProps & { flagged?: boolean }): ReactElement {
  const spikes = Array.from({ length: 18 }, (_, i) => (i * 360) / 18);
  return (
    <svg {...base('virus', { className, style, x, y })} viewBox="0 0 120 120" width={size} height={size}>
      {spikes.map((deg) => (
        <g key={deg} transform={`rotate(${deg} 60 60)`}>
          <line className="v-stalk" x1="60" y1="27" x2="60" y2="14" />
          <circle className={flagged && deg % 90 === 0 ? 'v-head flagged' : 'v-head'} cx="60" cy="11" r="4.2" />
        </g>
      ))}
      <circle className="v-body" cx="60" cy="60" r="33" />
      <circle className="v-core" cx="60" cy="60" r="15" />
      {[0, 72, 144, 216, 288].map((deg) => <circle key={deg} className="v-protein" cx="60" cy="38" r="3.4" transform={`rotate(${deg + 20} 60 60)`} />)}
      {[36, 108, 180, 252, 324].map((deg) => <circle key={deg} className="v-protein small" cx="60" cy="45" r="2.2" transform={`rotate(${deg + 20} 60 60)`} />)}
    </svg>
  );
}

/** Rod-shaped bacterium with a capsule outline, internal granules and flagella. */
export function Bacterium({ size = 140, className, style, x, y }: ArtProps): ReactElement {
  return (
    <svg {...base('bacterium', { className, style, x, y })} viewBox="0 0 160 70" width={size} height={Number.isFinite(Number(size)) ? Number(size) * 0.4375 : undefined}>
      <path className="b-flagellum" d="M30 35 C18 24 12 46 2 35" /><path className="b-flagellum" d="M30 28 C20 14 10 30 4 20" /><path className="b-flagellum" d="M30 42 C20 56 10 40 4 52" />
      <rect className="b-capsule" x="28" y="12" width="124" height="46" rx="23" />
      <rect className="b-body" x="34" y="18" width="112" height="34" rx="17" />
      {[62, 88, 114, 134].map((x, i) => <circle key={x} className="b-granule" cx={x} cy={i % 2 ? 40 : 30} r="3.4" />)}
      <path className="b-nucleoid" d="M52 35 C62 24 72 46 82 35 S102 24 112 35" />
    </svg>
  );
}

/** A cell: membrane, nucleus and two organelles. */
export function Cell({ size = 110, className, style, x, y }: ArtProps): ReactElement {
  return (
    <svg {...base('cell', { className, style, x, y })} viewBox="0 0 120 120" width={size} height={size}>
      <circle className="c-membrane" cx="60" cy="60" r="46" />
      <circle className="c-nucleus" cx="52" cy="56" r="18" />
      <circle className="c-nucleolus" cx="52" cy="56" r="6" />
      <ellipse className="c-organelle" cx="86" cy="80" rx="9" ry="5" transform="rotate(-30 86 80)" />
      <ellipse className="c-organelle" cx="80" cy="36" rx="7" ry="4" transform="rotate(20 80 36)" />
      <circle className="c-organelle" cx="42" cy="88" r="4.5" />
    </svg>
  );
}

/** Monitoring display: concentric range rings, a rotating sweep and a few detected signals (one flagged). */
export function MonitorRings({ size = 220, sweep = true, className, style, x, y }: ArtProps & { sweep?: boolean }): ReactElement {
  return (
    <svg {...base('rings', { className, style, x, y })} viewBox="0 0 200 200" width={size} height={size}>
      <circle className="r-disc" cx="100" cy="100" r="86" />
      {[28, 57, 86].map((r) => <circle key={r} className="r-ring" cx="100" cy="100" r={r} />)}
      <line className="r-axis" x1="14" y1="100" x2="186" y2="100" /><line className="r-axis" x1="100" y1="14" x2="100" y2="186" />
      <g className={sweep ? 'r-sweep' : undefined}><path className="r-wedge" d="M100 100 L186 100 A86 86 0 0 0 161 39 Z" /><line className="r-arm" x1="100" y1="100" x2="186" y2="100" /></g>
      <circle className="r-dot" cx="66" cy="62" r="4.5" /><circle className="r-dot" cx="138" cy="130" r="4.5" /><circle className="r-dot" cx="72" cy="140" r="3.5" />
      <circle className="r-flag-ring" cx="142" cy="58" r="11" /><circle className="r-flag" cx="142" cy="58" r="5.5" />
      <circle className="r-center" cx="100" cy="100" r="4" />
    </svg>
  );
}

/** Calm composed art for hero and section backgrounds. 'cluster' is square, 'band' is a wide strip. Fills its container and clips inside it. */
export function PathogenField({ layout = 'cluster', className, style, animated = true }: ArtProps & { layout?: 'cluster' | 'band'; animated?: boolean }): ReactElement {
  const d = (n: string) => (animated ? ` drift ${n}` : '');
  if (layout === 'band') {
    return (
      <svg {...base('field field-band', { className, style })} viewBox="0 0 640 200" width="100%" height="100%" preserveAspectRatio="xMidYMid slice">
        <g className={`f-item${d('d1')}`}><Cell size={104} x={18} y={50} /></g>
        <g className={`f-item${d('d2')}`}><VirusParticle size={150} flagged x={150} y={22} /></g>
        <g className={`f-item${d('d3')}`}><g transform="rotate(-12 400 100)"><Bacterium size={190} x={305} y={70} /></g></g>
        <g className={`f-item${d('d2')}`}><VirusParticle size={96} x={500} y={14} /></g>
        <g className={`f-item${d('d1')}`}><Cell size={64} x={566} y={118} /></g>
        <g className={`f-item${d('d3')}`}><VirusParticle size={52} x={118} y={136} /></g>
        {[[300, 36, 4], [470, 164, 5], [620, 60, 4], [250, 176, 3.5], [140, 12, 3]].map(([cx, cy, r]) => <circle key={`${cx}-${cy}`} className="f-dot" cx={cx} cy={cy} r={r} />)}
      </svg>
    );
  }
  return (
    <svg {...base('field', { className, style })} viewBox="0 0 420 420" width="100%" height="100%" preserveAspectRatio="xMidYMid slice">
      <g className={`f-item${d('d1')}`}><Cell size={150} x={16} y={34} /></g>
      <g className={`f-item${d('d2')}`}><VirusParticle size={210} flagged x={190} y={20} /></g>
      <g className={`f-item${d('d3')}`}><g transform="rotate(-18 130 335)"><Bacterium size={190} x={40} y={300} /></g></g>
      <g className={`f-item${d('d2')}`}><VirusParticle size={84} x={300} y={250} /></g>
      <g className={`f-item${d('d1')}`}><Cell size={78} x={246} y={340} /></g>
      <g className={`f-item${d('d3')}`}><VirusParticle size={56} x={150} y={196} /></g>
      {[[28, 214, 5], [370, 190, 4], [120, 392, 4], [388, 120, 5], [214, 304, 3.5]].map(([cx, cy, r]) => <circle key={`${cx}-${cy}`} className="f-dot" cx={cx} cy={cy} r={r} />)}
    </svg>
  );
}
