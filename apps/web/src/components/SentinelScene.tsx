import { useId, type ReactElement } from 'react';
import { useAuthText, type AuthKey } from '../authText';
import '../sentinel.css';

/**
 * Animated sign-in scene: a large ground-station dish, carried on a DNA-helix pillar, sweeps a scan beam across the sky.
 * The beam leaves a stepped trailing sweep, sends pulse waves outward, and a lock-on reticle snaps onto each microbe the
 * moment the beam crosses it. Pure SVG + CSS (no library, no data). Decorative: the SVG is aria-hidden; the scan log is real text.
 * Flat only: solid fills and strokes, no gradient, glow, blur or shadow. Under reduced motion everything rests.
 *
 * Timing: the beam sweeps from 78 to 10 degrees above the horizon in 7 s and returns in 1 s (8 s cycle). A target at elevation
 * phi is crossed at (78-phi)/68 x 7 s, so its lock animation is delayed by that time and repeats every 8 s.
 */
const PIVOT = { x: 150, y: 290 };
const GROUND_Y = 446;
const SWEEP_SECONDS = 7;
const rad = (d: number) => (d * Math.PI) / 180;

type Kind = 'virus' | 'bacterium' | 'parasite' | 'cocci' | 'blood';
interface Target { kind: Kind; elevation: number; radius: number; label: AuthKey; bob: number }
const TARGETS: Target[] = [
  { kind: 'virus', elevation: 62, radius: 270, label: 'auth.scanVirus', bob: 9 },
  { kind: 'blood', elevation: 52, radius: 200, label: 'auth.scanBlood', bob: 11 },
  { kind: 'bacterium', elevation: 44, radius: 340, label: 'auth.scanBacterium', bob: 13 },
  { kind: 'parasite', elevation: 30, radius: 310, label: 'auth.scanParasite', bob: 10 },
  { kind: 'cocci', elevation: 20, radius: 250, label: 'auth.scanCocci', bob: 12 },
];
const place = (t: Target) => ({ x: PIVOT.x + t.radius * Math.cos(rad(t.elevation)), y: PIVOT.y - t.radius * Math.sin(rad(t.elevation)) });
const delayOf = (t: Target) => Math.max(0, ((78 - t.elevation) / 68) * SWEEP_SECONDS - 0.3);

function Virus() {
  const spikes = Array.from({ length: 14 }, (_, i) => rad((360 / 14) * i));
  return (
    <g>
      {spikes.map((a, i) => <g key={i}><line x1={15 * Math.cos(a)} y1={15 * Math.sin(a)} x2={23 * Math.cos(a)} y2={23 * Math.sin(a)} className="sn-line" /><circle cx={25 * Math.cos(a)} cy={25 * Math.sin(a)} r="2.4" className="sn-dot-fill" /></g>)}
      <circle r="15" className="sn-body" /><circle r="7" className="sn-line sn-thin" /><circle cx="-4" cy="-3" r="1.6" className="sn-dot-fill" /><circle cx="4" cy="4" r="1.6" className="sn-dot-fill" />
    </g>
  );
}
function Bacterium() {
  return (
    <g>
      <path d="M26 2 C38 -8 46 10 58 0 S72 8 80 0" className="sn-line sn-thin sn-dim" />
      <path d="M26 7 C36 14 48 -2 60 8 S72 2 78 8" className="sn-line sn-thin sn-dim" />
      <rect x="-28" y="-10" width="56" height="20" rx="10" className="sn-body" />
      <path d="M-16 0 C-10 -5 -4 5 2 0 S12 -4 18 1" className="sn-line sn-thin sn-dim" />
    </g>
  );
}
function Parasite() {
  return (
    <g>
      <path d="M-34 8 C-24 -16 -10 16 2 -6 S24 10 34 -10" className="sn-line sn-thick" />
      <path d="M-34 14 C-24 -10 -10 22 2 0 S24 16 34 -4" className="sn-line sn-thin sn-dim" />
      <ellipse cx="-4" cy="-1" rx="5" ry="3.4" className="sn-body" />
      <path d="M34 -10 C44 -24 54 -14 62 -26" className="sn-line sn-thin" />
    </g>
  );
}
function Cocci() {
  return <g>{[-26, -9, 8, 25].map((x, i) => <circle key={x} cx={x} cy={i % 2 ? 5 : -5} r="9.5" className="sn-body" />)}</g>;
}
function BloodStage() {
  return (
    <g>
      <circle r="22" className="sn-body" /><circle r="13" className="sn-line sn-thin sn-dim" />
      <circle cx="-4" cy="-2" r="7" className="sn-ring-accent" /><circle cx="2" cy="-2" r="2.6" className="sn-accent-fill" />
    </g>
  );
}
const ART: Record<Kind, () => ReactElement> = { virus: Virus, bacterium: Bacterium, parasite: Parasite, cocci: Cocci, blood: BloodStage };

/** A double helix drawn over extra periods so translating by exactly one period loops seamlessly. */
function Helix({ x, top, bottom, period, amp, rung, className }: { x: number; top: number; bottom: number; period: number; amp: number; rung: number; className: string }) {
  const pts = (phase: number) => { const out: string[] = []; for (let y = top - period; y <= bottom + period; y += 4) out.push(`${(x + amp * Math.sin((2 * Math.PI * y) / period + phase)).toFixed(1)} ${y}`); return 'M' + out.join(' L'); };
  const rungs: ReactElement[] = [];
  for (let y = top - period; y <= bottom + period; y += rung) { const dx = amp * Math.sin((2 * Math.PI * y) / period); rungs.push(<line key={y} x1={x + dx} y1={y} x2={x - dx} y2={y} className="sn-rung" />); }
  return <g className={className}>{rungs}<path d={pts(0)} className="sn-strand" /><path d={pts(Math.PI)} className="sn-strand sn-strand-b" /></g>;
}

function Dish({ core, soft }: { core: string; soft: string }) {
  const ribs = [-72, -48, -24, 0, 24, 48, 72].map((d) => ({ x: 16 * Math.cos(rad(d - 90 + 90)) , y: 92 * Math.sin(rad(d)) }));
  return (
    <g>
      {/* the scan beam is light: a cone that is brightest at the feed and fades with distance, with a bright core and soft outer cone */}
      <path d="M164 0 L418 -48 A258 258 0 0 1 418 48 Z" fill={`url(#${soft})`} className="sn-trail sn-trail-3" />
      <path d="M164 0 L418 -48 A258 258 0 0 1 418 48 Z" fill={`url(#${soft})`} className="sn-trail sn-trail-2" />
      <path d="M164 0 L418 -48 A258 258 0 0 1 418 48 Z" fill={`url(#${soft})`} className="sn-trail sn-trail-1" />
      <path d="M164 0 L418 -34 A256 256 0 0 1 418 34 Z" fill={`url(#${soft})`} />
      <path d="M164 0 L418 -16 A255 255 0 0 1 418 16 Z" fill={`url(#${core})`} />
      <line x1="164" y1="0" x2="418" y2="0" stroke={`url(#${core})`} strokeWidth="2.5" strokeLinecap="round" />
      {/* pulse waves leaving the feed along the beam */}
      {[0, 0.6, 1.2].map((d) => <path key={d} d="M0 -40 A46 46 0 0 1 0 40" className="sn-pulse" style={{ animationDelay: `${d}s` }} />)}
      <g transform="scale(1.32)">
      {/* reflector: bowl back, front face with ribs, rim */}
      <path d="M0 -92 C-62 -44 -62 44 0 92 Z" className="sn-bowl" />
      <ellipse cx="0" cy="0" rx="17" ry="92" className="sn-face" />
      <ellipse cx="0" cy="0" rx="11" ry="60" className="sn-line sn-thin sn-dim" /><ellipse cx="0" cy="0" rx="5" ry="28" className="sn-line sn-thin sn-dim" />
      {ribs.map((r, i) => <line key={i} x1="0" y1="0" x2={r.x} y2={r.y} className="sn-rib" />)}
      <ellipse cx="0" cy="0" rx="17" ry="92" className="sn-rim" />
      {/* feed: boom, struts, horn */}
      <line x1="0" y1="0" x2="112" y2="0" className="sn-line sn-thick" />
      <line x1="14" y1="-88" x2="112" y2="0" className="sn-line" /><line x1="14" y1="88" x2="112" y2="0" className="sn-line" />
      <polygon points="104,-8 122,-4 122,4 104,8" className="sn-body" />
      <circle cx="124" cy="0" r="4.5" className="sn-accent-fill" />
      </g>
    </g>
  );
}

export function SentinelScene({ variant = 'panel' }: { variant?: 'panel' | 'band' }) {
  const a = useAuthText();
  const uid = useId().replace(/:/g, '');
  const clipSide = `sn-clip-${uid}`, clipPillar = `sn-pillar-${uid}`;
  const stars = [[40, 40], [96, 150], [210, 52], [330, 30], [480, 70], [520, 150], [60, 250], [250, 130], [455, 215], [395, 30], [560, 40], [30, 330]];
  const ticks = Array.from({ length: 15 }, (_, i) => 10 + i * 5); // elevation ticks on the outer range ring
  return (
    <figure className={`sn sn-${variant}`}>
      <svg className="sn-svg" viewBox="0 0 640 496" preserveAspectRatio="xMidYMid meet" aria-hidden="true" focusable="false">
        <defs>
          <clipPath id={clipSide}><rect x="560" y="30" width="80" height="416" /></clipPath>
          <linearGradient id={`sn-core-${uid}`} gradientUnits="userSpaceOnUse" x1="164" y1="0" x2="418" y2="0">
            <stop offset="0" stopColor="#FFF4D8" stopOpacity="0.95" /><stop offset="0.4" stopColor="#F8D28A" stopOpacity="0.55" /><stop offset="1" stopColor="#F0A640" stopOpacity="0" />
          </linearGradient>
          <linearGradient id={`sn-soft-${uid}`} gradientUnits="userSpaceOnUse" x1="164" y1="0" x2="418" y2="0">
            <stop offset="0" stopColor="#F8D28A" stopOpacity="0.34" /><stop offset="0.5" stopColor="#F0A640" stopOpacity="0.12" /><stop offset="1" stopColor="#F0A640" stopOpacity="0" />
          </linearGradient>
          <clipPath id={clipPillar}><rect x={PIVOT.x - 36} y={PIVOT.y + 8} width="72" height={GROUND_Y - PIVOT.y - 8} /></clipPath>
        </defs>
        {stars.map(([x, y]) => <circle key={`${x}${y}`} cx={x} cy={y} r="1.6" className="sn-star" />)}
        {/* range rings and elevation ticks centred on the dish */}
        {[120, 220, 320].map((r) => <circle key={r} cx={PIVOT.x} cy={PIVOT.y} r={r} className="sn-range" />)}
        {ticks.map((d) => <line key={d} x1={PIVOT.x + 322 * Math.cos(rad(d))} y1={PIVOT.y - 322 * Math.sin(rad(d))} x2={PIVOT.x + (d % 10 === 0 ? 312 : 316) * Math.cos(rad(d))} y2={PIVOT.y - (d % 10 === 0 ? 312 : 316) * Math.sin(rad(d))} className="sn-tick-ring" />)}
        {/* orbit and satellite */}
        <circle cx="320" cy="456" r="250" className="sn-orbit" />
        <g className="sn-orbit-swing"><g transform="translate(320 206)">
          <rect x="-9" y="-6" width="18" height="12" className="sn-body" />
          <rect x="-40" y="-4" width="28" height="8" className="sn-solar" /><rect x="12" y="-4" width="28" height="8" className="sn-solar" />
          <line x1="-26" y1="-4" x2="-26" y2="4" className="sn-line sn-thin" /><line x1="26" y1="-4" x2="26" y2="4" className="sn-line sn-thin" />
          <path d="M-5 8 Q0 15 5 8" className="sn-line sn-thin" /><line x1="0" y1="6" x2="0" y2="-12" className="sn-line sn-thin" />
        </g></g>
        <g clipPath={`url(#${clipSide})`}><Helix x={604} top={30} bottom={446} period={120} amp={24} rung={15} className="sn-helix" /></g>
        {/* targets: a lock-on reticle snaps onto each one as the beam crosses it */}
        {TARGETS.map((t, i) => { const { x, y } = place(t); const Art = ART[t.kind]; const delay = { animationDelay: `${delayOf(t).toFixed(2)}s` }; return (
          <g key={t.kind} transform={`translate(${x.toFixed(1)} ${y.toFixed(1)})`} className={i === 0 ? 'sn-target sn-rest' : 'sn-target'}>
            <g className="sn-bob" style={{ animationDuration: `${t.bob}s`, animationDelay: `-${i * 2.3}s` }}>
              <Art />
              <g className="sn-flag" style={delay}>
                <circle r="30" className="sn-ping" style={delay} />
                <g className="sn-lock" style={delay}>
                  <circle r="44" className="sn-marker sn-spin" />
                  {[[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([sx, sy]) => <path key={`${sx}${sy}`} d={`M${sx * 38} ${sy * 22} L${sx * 38} ${sy * 38} L${sx * 22} ${sy * 38}`} className="sn-bracket" />)}
                  <line x1="-7" y1="0" x2="7" y2="0" className="sn-cross" /><line x1="0" y1="-7" x2="0" y2="7" className="sn-cross" />
                </g>
              </g>
            </g>
          </g>); })}
        {/* ground, DNA pillar and dish */}
        <rect x="0" y={GROUND_Y} width="640" height="50" className="sn-ground" /><line x1="0" y1={GROUND_Y} x2="640" y2={GROUND_Y} className="sn-horizon" />
        {Array.from({ length: 32 }, (_, i) => <line key={i} x1={i * 20 + 10} y1={GROUND_Y} x2={i * 20 + 10} y2={i % 4 === 0 ? GROUND_Y + 12 : GROUND_Y + 6} className="sn-tick" />)}
        <g clipPath={`url(#${clipPillar})`}><Helix x={PIVOT.x} top={PIVOT.y} bottom={GROUND_Y} period={48} amp={22} rung={12} className="sn-helix-pillar" /></g>
        <rect x={PIVOT.x - 46} y={GROUND_Y - 8} width="92" height="8" className="sn-body" />
        <rect x={PIVOT.x - 24} y={PIVOT.y + 2} width="48" height="8" className="sn-body" />
        <g transform={`translate(${PIVOT.x} ${PIVOT.y})`}>
          <g className="sn-sweep"><Dish core={`sn-core-${uid}`} soft={`sn-soft-${uid}`} /></g>
          <circle r="10" className="sn-body" /><circle r="3" className="sn-accent-fill" />
        </g>
      </svg>
      {variant === 'panel' && (
        <figcaption className="sn-log">
          <p className="sn-log-title">{a('auth.scanTitle')}</p>
          <ul>{TARGETS.map((t) => (
            <li key={t.kind}><span className="sn-log-dot" style={{ animationDelay: `${delayOf(t).toFixed(2)}s` }} aria-hidden="true" /><span>{a(t.label)}</span><span className="sn-log-hit" style={{ animationDelay: `${delayOf(t).toFixed(2)}s` }}>{a('auth.scanDetected')}</span></li>
          ))}</ul>
        </figcaption>
      )}
    </figure>
  );
}
