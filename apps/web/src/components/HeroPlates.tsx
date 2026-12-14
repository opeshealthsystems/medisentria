import { useId } from 'react';
import { useLanding } from '../landingText';

// The four plates of the home page hero. Flat linework only. All words are real HTML (not SVG text) so French wraps and the
// 14px minimum holds at every width. Everything drawn here is illustrative; it is not data and makes no claim about the platform.

type CellState = 'signal' | 'review' | 'responded';

/** Mask of a fictional country, one string per row; an X is a region cell. Odd rows are shifted half a cell (pointy-top hexagons). */
const MASK = ['...XX...', '..XXXX..', '.XXXXXX.', '.XXXXXXX', '..XXXXXX', '..XXXXX.', '...XXXX.', '...XXX..', '....XX..'];
const STATES: Record<string, CellState> = { '2,2': 'signal', '4,5': 'signal', '3,3': 'review', '1,4': 'responded', '6,4': 'responded', '5,3': 'responded' };
const QUIET_DOTS = new Set(['0,3', '2,5', '3,6', '4,3', '5,5', '7,4', '2,1', '6,5']);
const R = 24;
const W = Math.sqrt(3) * R;

const hexPoints = (cx: number, cy: number): string => Array.from({ length: 6 }, (_, i) => {
  const a = (Math.PI / 180) * (60 * i - 30);
  return `${(cx + R * Math.cos(a)).toFixed(1)},${(cy + R * Math.sin(a)).toFixed(1)}`;
}).join(' ');

const MAP_W = Math.ceil(8 * W + W / 2 + 2 * R);
const MAP_H = Math.ceil(8 * 1.5 * R + 2 * R + R);

export function MapPlate() {
  const l = useLanding();
  const pid = `hatch${useId().replace(/[^a-zA-Z0-9]/g, '')}`;
  const cells = MASK.flatMap((row, r) => [...row].flatMap((ch, c) => (ch === 'X' ? [{ r, c, key: `${r},${c}`, x: R + c * W + (r % 2 ? W / 2 : 0), y: R + r * 1.5 * R }] : [])));
  return (
    <>
      <div className="hm-art hm-art-map">
        <svg viewBox={`0 0 ${MAP_W} ${MAP_H}`} role="presentation" aria-hidden="true" focusable="false">
          <defs>
            <pattern id={pid} width="7" height="7" patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><line x1="0" y1="0" x2="0" y2="7" className="hm-hatch" strokeWidth="2" /></pattern>
          </defs>
          {Array.from({ length: Math.floor(MAP_W / 40) + 1 }, (_, i) => <line key={`v${i}`} x1={i * 40} x2={i * 40} y1="0" y2={MAP_H} className="hm-grat" />)}
          {Array.from({ length: Math.floor(MAP_H / 40) + 1 }, (_, i) => <line key={`h${i}`} y1={i * 40} y2={i * 40} x1="0" x2={MAP_W} className="hm-grat" />)}
          {cells.map((c) => {
            const s = STATES[c.key];
            return (
              <g key={c.key}>
                <polygon points={hexPoints(c.x, c.y)} className={`hm-hex${s ? ` s-${s}` : ''}`} style={s === 'review' ? { fill: `url(#${pid})` } : undefined} />
                {s === 'signal' && <><circle cx={c.x} cy={c.y} r="14" className="hm-ring" /><circle cx={c.x} cy={c.y} r="4" className="hm-pip-dark" /></>}
                {s === 'responded' && <circle cx={c.x} cy={c.y} r="4" className="hm-pip-dark" />}
                {!s && QUIET_DOTS.has(c.key) && <circle cx={c.x} cy={c.y} r="2" className="hm-pip" />}
              </g>
            );
          })}
        </svg>
      </div>
      <ul className="hm-legend hm-legend-3">
        <li><Glyph kind="signal" /><span><b>{l('map.signal')}</b><small>{l('map.sub1')}</small></span></li>
        <li><Glyph kind="review" /><span><b>{l('map.review')}</b><small>{l('map.sub2')}</small></span></li>
        <li><Glyph kind="responded" /><span><b>{l('map.responded')}</b><small>{l('map.sub3')}</small></span></li>
      </ul>
    </>
  );
}

function Glyph({ kind }: { kind: CellState | 'above' | 'within' | 'threshold' }) {
  const pid = `g${useId().replace(/[^a-zA-Z0-9]/g, '')}`;
  return (
    <svg className="hm-glyph" width="22" height="22" viewBox="0 0 22 22" aria-hidden="true" focusable="false">
      {(kind === 'signal' || kind === 'review' || kind === 'responded') && (
        <>
          {kind === 'review' && <defs><pattern id={pid} width="5" height="5" patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><line x1="0" y1="0" x2="0" y2="5" className="hm-hatch" strokeWidth="1.6" /></pattern></defs>}
          <polygon points="11,1.5 19.2,6.25 19.2,15.75 11,20.5 2.8,15.75 2.8,6.25" className={`hm-hex s-${kind}`} style={kind === 'review' ? { fill: `url(#${pid})` } : undefined} />
          {kind !== 'review' && <circle cx="11" cy="11" r="2.6" className="hm-pip-dark" />}
        </>
      )}
      {kind === 'above' && <circle cx="11" cy="11" r="4.5" className="hm-dot-hot" />}
      {kind === 'within' && <rect x="2" y="6" width="18" height="10" className="hm-band" />}
      {kind === 'threshold' && <line x1="1" x2="21" y1="11" y2="11" className="hm-thresh" />}
    </svg>
  );
}

const WEEKS = [30, 28, 31, 29, 33, 30, 32, 35, 41, 52, 68, 84, 104, 128];
const THRESHOLD = 60;

export function CurvePlate() {
  const l = useLanding();
  const x = (i: number) => 24 + (i * 432) / (WEEKS.length - 1);
  const y = (v: number) => 236 - v * 1.5;
  const points = WEEKS.map((v, i) => `${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ');
  return (
    <>
      <div className="hm-art hm-art-curve">
        <div className="hm-specimens" aria-hidden="true">
          <Virus />
          <Bacterium />
          <Cell />
        </div>
        <svg viewBox="0 0 480 250" role="presentation" aria-hidden="true" focusable="false">
          {[86, 146, 206].map((gy) => <line key={gy} x1="24" x2="456" y1={gy} y2={gy} className="hm-grat" />)}
          <rect x="24" y={y(40)} width="432" height={y(22) - y(40)} className="hm-band" />
          <line x1="24" x2="456" y1="236" y2="236" className="hm-axis" />
          <line x1="24" x2="456" y1={y(THRESHOLD)} y2={y(THRESHOLD)} className="hm-thresh" />
          <polyline points={points} pathLength="1" className="hm-trace" />
          {WEEKS.map((v, i) => (v > THRESHOLD ? <circle key={i} cx={x(i)} cy={y(v)} r="4.5" className="hm-dot-hot" /> : null))}
        </svg>
        <div className="hm-axis-labels"><span>{l('curve.wk1')}</span><span>{l('curve.wk2')}</span></div>
      </div>
      <ul className="hm-legend hm-legend-3">
        <li><Glyph kind="within" /><span><b>{l('curve.within')}</b></span></li>
        <li><Glyph kind="threshold" /><span><b>{l('curve.threshold')}</b></span></li>
        <li><Glyph kind="above" /><span><b>{l('curve.above')}</b></span></li>
      </ul>
    </>
  );
}

/** Specimen drawings in microscopy linework: purely decorative. */
function Virus() {
  const spikes = Array.from({ length: 20 }, (_, i) => {
    const a = (i * 2 * Math.PI) / 20;
    return { x1: 30 + 13 * Math.cos(a), y1: 30 + 13 * Math.sin(a), x2: 30 + 20 * Math.cos(a), y2: 30 + 20 * Math.sin(a), kx: 30 + 22 * Math.cos(a), ky: 30 + 22 * Math.sin(a) };
  });
  return (
    <svg viewBox="0 0 60 60" width="56" height="56" focusable="false" aria-hidden="true">
      {spikes.map((s, i) => <g key={i}><line x1={s.x1} y1={s.y1} x2={s.x2} y2={s.y2} className="hm-line" /><circle cx={s.kx} cy={s.ky} r="1.8" className={i === 3 ? 'hm-dot-hot' : 'hm-pip'} /></g>)}
      <circle cx="30" cy="30" r="13" className="hm-line hm-nofill" />
      <circle cx="30" cy="30" r="7" className="hm-line-dim hm-nofill" />
      <circle cx="26" cy="27" r="1.6" className="hm-pip" /><circle cx="34" cy="33" r="1.6" className="hm-pip" /><circle cx="31" cy="24" r="1.2" className="hm-pip" />
    </svg>
  );
}
function Bacterium() {
  return (
    <svg viewBox="0 0 90 60" width="84" height="56" focusable="false" aria-hidden="true">
      <rect x="22" y="18" width="60" height="24" rx="12" className="hm-line hm-nofill" />
      <path d="M30 30 q6 -8 12 0 t12 0 t12 0 t8 0" className="hm-line-dim hm-nofill" />
      <path d="M22 26 q-8 -6 -14 0 t-6 -2 M22 34 q-8 6 -14 0 t-6 2" className="hm-line-dim hm-nofill" />
      <circle cx="68" cy="26" r="1.8" className="hm-pip" /><circle cx="74" cy="33" r="1.4" className="hm-pip" />
    </svg>
  );
}
function Cell() {
  return (
    <svg viewBox="0 0 60 60" width="56" height="56" focusable="false" aria-hidden="true">
      <circle cx="30" cy="30" r="24" className="hm-line hm-nofill" />
      <circle cx="30" cy="30" r="21" className="hm-line-dim hm-nofill" />
      <circle cx="27" cy="28" r="8" className="hm-line hm-nofill" />
      <circle cx="27" cy="28" r="2.6" className="hm-pip" />
      <ellipse cx="41" cy="39" rx="4" ry="2.4" className="hm-line-dim hm-nofill" /><ellipse cx="16" cy="40" rx="3" ry="2" className="hm-line-dim hm-nofill" />
    </svg>
  );
}

const TURN = 96;
const AMP = 38;
const SAMPLES = Array.from({ length: 217 }, (_, i) => 24 + i * 2);

export function HelixPlate() {
  const l = useLanding();
  const phase = (xv: number) => Math.sin((2 * Math.PI * (xv - 24)) / TURN);
  const a = SAMPLES.map((xv) => `${xv},${(70 + AMP * phase(xv)).toFixed(1)}`).join(' ');
  const b = SAMPLES.map((xv) => `${xv},${(70 - AMP * phase(xv)).toFixed(1)}`).join(' ');
  const rungs = Array.from({ length: 46 }, (_, k) => 24 + k * (TURN / 10)).filter((xv) => Math.abs(phase(xv)) > 0.14);
  return (
    <>
      <div className="hm-art hm-art-helix">
        <svg viewBox="0 0 480 140" role="presentation" aria-hidden="true" focusable="false">
          {rungs.map((xv) => <line key={xv} x1={xv} x2={xv} y1={70 + AMP * phase(xv)} y2={70 - AMP * phase(xv)} className="hm-rung" />)}
          <polyline points={a} className="hm-strand hm-strand-a" />
          <polyline points={b} className="hm-strand hm-strand-b" />
        </svg>
        <ol className="hm-track" aria-hidden="true">
          <li><span className="hm-node" />{l('helix.assigned')}</li>
          <li><span className="hm-node hm-node-mid" />{l('helix.progress')}</li>
          <li><span className="hm-node hm-node-done" />{l('helix.done')}</li>
        </ol>
      </div>
    </>
  );
}

export function ChainPlate() {
  const l = useLanding();
  return (
    <div className="hm-art hm-art-chain">
      <ol className="hm-chain" aria-hidden="true">
        {[1, 2, 3, 4].map((n) => (
          <li key={n} className={n === 3 ? 'is-key' : undefined}><span className="hm-node hm-node-num">{n}</span><span>{l(`chain.${n}` as 'chain.1')}</span></li>
        ))}
      </ol>
    </div>
  );
}
