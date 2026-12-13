import { useCallback, useEffect, useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode } from 'react';
import { Activity, BellRing, Check, ChevronLeft, ChevronRight, ClipboardCheck, FileText, Gauge, Lock, Pause, Play, ScrollText, Siren, UserCheck, type LucideIcon } from 'lucide-react';
import { Bacterium, Cell, DnaHelix, MonitorRings, VirusParticle } from './BioArt';
import { usePub } from './PublicShell';
import type { PubKey } from '../publicText';

const COUNT = 4;
const INTERVAL_MS = 7000;
const SWIPE_PX = 48;
const ic = { size: 20, strokeWidth: 1.75, 'aria-hidden': true, focusable: false } as const;

/** Slide 1: a flat monitoring trace that draws in, with one flagged point. */
function ChartPanel({ flag }: { flag: string }) {
  return (
    <div className="panel panel-chart" aria-hidden="true">
      <svg viewBox="0 0 320 160" preserveAspectRatio="none" focusable="false">
        {[40, 80, 120].map((y) => <line key={y} x1="0" x2="320" y1={y} y2={y} className="chart-grid" />)}
        <polyline className="chart-trace" points="0,120 40,112 80,118 120,100 160,106 200,88 240,92 262,40" />
      </svg>
      <span className="chart-point" />
      <span className="chart-flag"><BellRing size={16} aria-hidden="true" focusable="false" />{flag}</span>
      <div className="panel-detect"><Cell size={52} /><VirusParticle size={76} flagged /><Bacterium size={96} /><VirusParticle size={44} /></div>
    </div>
  );
}

function LevelsPanel({ rows }: { rows: [string, number][] }) {
  return (
    <div className="panel panel-levels" aria-hidden="true">
      <div className="rings-wrap"><MonitorRings size={128} /></div>
      <ul className="levels-list">
        {rows.map(([name, pct], i) => (
          <li key={name}><span className="level-name">{name}</span><span className="level-track"><span className="level-fill" style={{ width: `${pct}%`, animationDelay: `${200 + i * 160}ms` }} /></span></li>
        ))}
      </ul>
    </div>
  );
}

function TasksPanel({ rows }: { rows: [string, string][] }) {
  return (
    <ul className="panel panel-tasks" aria-hidden="true">
      <li className="panel-dna-h" aria-hidden="true"><DnaHelix orientation="horizontal" periods={14} size={28} /></li>
      {rows.map(([label, tone], i) => (
        <li key={label} className={`task ${tone}`}><span className="task-box"><Check size={16} strokeWidth={2.5} className="task-tick" style={{ animationDelay: `${400 + i * 600}ms` }} aria-hidden="true" focusable="false" /></span><span>{label}</span></li>
      ))}
    </ul>
  );
}

function ChainPanel({ rows }: { rows: [LucideIcon, string][] }) {
  return (
    <div className="panel panel-chain" aria-hidden="true">
      <div className="panel-dna-v"><DnaHelix periods={5} size={44} /></div>
      <span className="chain-lock"><Lock size={24} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span>
      <ol>
        {rows.map(([I, label], i) => (
          <li key={label} style={{ animationDelay: `${250 + i * 300}ms` }}><span className="chain-node"><I size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span><span>{label}</span></li>
        ))}
      </ol>
    </div>
  );
}

export function HeroCarousel() {
  const p = usePub();
  const reduced = typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const [index, setIndex] = useState(0);
  const [playing, setPlaying] = useState(!reduced);
  const [hover, setHover] = useState(false);
  const [inside, setInside] = useState(false);
  const [hidden, setHidden] = useState(typeof document !== 'undefined' && document.hidden);
  const toggle = useRef<HTMLButtonElement>(null);
  const tabs = useRef<(HTMLButtonElement | null)[]>([]);
  const startX = useRef<number | null>(null);
  const go = useCallback((n: number) => setIndex(((n % COUNT) + COUNT) % COUNT), []);

  useEffect(() => {
    const onVis = () => setHidden(document.hidden);
    document.addEventListener('visibilitychange', onVis);
    return () => document.removeEventListener('visibilitychange', onVis);
  }, []);
  useEffect(() => {
    if (!playing || hover || inside || hidden) return;
    const id = window.setTimeout(() => go(index + 1), INTERVAL_MS);
    return () => window.clearTimeout(id);
  }, [index, playing, hover, inside, hidden, go]);

  const slides: { icon: LucideIcon; n: 1 | 2 | 3 | 4; art: ReactNode }[] = [
    { icon: Siren, n: 1, art: <ChartPanel flag={p('pub.visualSignal')} /> },
    { icon: Gauge, n: 2, art: <LevelsPanel rows={[[p('pub.lvlFacility'), 38], [p('pub.lvlDistrict'), 58], [p('pub.lvlRegion'), 80], [p('pub.lvlNational'), 100]]} /> },
    { icon: Activity, n: 3, art: <TasksPanel rows={[[p('pub.carAssigned'), 'neutral'], [p('pub.carInProgress'), 'info'], [p('pub.carDone'), 'success']]} /> },
    { icon: ClipboardCheck, n: 4, art: <ChainPanel rows={[[FileText, p('pub.carPrepared')], [UserCheck, p('pub.carApproved')], [ScrollText, p('pub.carRecorded')]]} /> },
  ];
  const fill = (key: PubKey, v: Record<string, string | number>) => Object.entries(v).reduce((t, [k, x]) => t.replace(`{${k}}`, String(x)), p(key));

  const onTabKey = (e: KeyboardEvent) => {
    const next = e.key === 'ArrowRight' ? index + 1 : e.key === 'ArrowLeft' ? index - 1 : e.key === 'Home' ? 0 : e.key === 'End' ? COUNT - 1 : null;
    if (next === null) return;
    e.preventDefault();
    const n = ((next % COUNT) + COUNT) % COUNT;
    go(n); tabs.current[n]?.focus();
  };
  const down = (e: PointerEvent) => { startX.current = e.pointerType === 'mouse' ? null : e.clientX; };
  const up = (e: PointerEvent) => {
    if (startX.current === null) return;
    const dx = e.clientX - startX.current; startX.current = null;
    if (Math.abs(dx) >= SWIPE_PX) go(index + (dx < 0 ? 1 : -1));
  };

  return (
    <section className="carousel" role="region" aria-roledescription="carousel" aria-label={p('pub.carLabel')}
      onMouseEnter={() => setHover(true)} onMouseLeave={() => setHover(false)}
      onFocus={(e) => setInside(e.target !== toggle.current)}
      onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setInside(false); }}>
      <div className="slides" aria-live={playing ? 'off' : 'polite'} onPointerDown={down} onPointerUp={up} onPointerCancel={() => { startX.current = null; }}>
        {slides.map(({ icon: I, n, art }, i) => (
          <div key={n} id={`slide-${n}`} className={`slide${i === index ? ' active' : ''}`} role="group" aria-roledescription="slide" aria-label={fill('pub.carOf', { n, total: COUNT })} inert={i !== index}>
            {art}
            <div className="slide-head"><span className="icon-tile"><I size={24} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span><h2 className="slide-title">{p(`pub.do${n}Title` as PubKey)}</h2></div>
            <p className="slide-text">{p(`pub.do${n}Body` as PubKey)}</p>
          </div>
        ))}
      </div>
      <div className="car-controls">
        <button type="button" className="btn icon" onClick={() => go(index - 1)} aria-label={p('pub.carPrev')}><ChevronLeft {...ic} /></button>
        <div className="car-dots" role="tablist" aria-label={p('pub.carLabel')} onKeyDown={onTabKey}>
          {slides.map(({ n }, i) => (
            <button key={n} type="button" role="tab" ref={(el) => { tabs.current[i] = el; }} className={`car-dot${i === index ? ' on' : ''}`} aria-selected={i === index} aria-controls={`slide-${n}`} tabIndex={i === index ? 0 : -1} aria-label={fill('pub.carShow', { n })} onClick={() => go(i)}><span aria-hidden="true" /></button>
          ))}
        </div>
        <button type="button" className="btn icon" onClick={() => go(index + 1)} aria-label={p('pub.carNext')}><ChevronRight {...ic} /></button>
        <button type="button" ref={toggle} className="btn car-toggle" onClick={() => setPlaying(!playing)}>{playing ? <Pause {...ic} /> : <Play {...ic} />}{playing ? p('pub.carPause') : p('pub.carPlay')}</button>
      </div>
      <p className="car-caption">{p('pub.visualCaption')}</p>
    </section>
  );
}
