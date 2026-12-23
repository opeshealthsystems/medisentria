import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { SEAL_CENTREHEX, SEAL_PEAK, SEAL_PULSE, SEAL_RINGHEX } from '../components/sealGeometry';
import { annulus, arc, beads, edge, fullArc, own, weave } from './seal';
import { certText } from './text';

const WEAVE = [weave(1), weave(-1)];

/** The emblem of the official MEDISENTRIA seal, from the same geometry and in one ink: honeycomb, solid middle cell and heartbeat. */
export function OfficialEmblem({ x, y, scale, line, field }: { x: number; y: number; scale: number; line: string; field: string }) {
  return (
    <g transform={`translate(${x} ${y}) scale(${scale}) translate(-300 -300)`} fill="none" stroke={line} strokeLinejoin="round" strokeLinecap="round">
      <path d={SEAL_RINGHEX} strokeWidth="6" /><path d={SEAL_CENTREHEX} fill={line} strokeWidth="4" />
      <path d={SEAL_PULSE} stroke={field} strokeWidth="18" /><path d={SEAL_PULSE} strokeWidth="8" /><circle cx={SEAL_PEAK[0]} cy={SEAL_PEAK[1]} r="8" fill={line} stroke={field} strokeWidth="4" />
    </g>
  );
}

/**
 * The seal of the certificate. It fills the width it is given. Below 120 px the tiny text is left out on screens, because it could only blur; paper always has it.
 * live: the woven bands turn against each other and follow the finger or the tilt of the phone, and the 60 beads count the seconds. A screenshot stands still.
 * band: a second ink for the woven bands (UV layer).
 * test: the tiny ring says so. The words on it are decoration here: the certificate says in ordinary text whether it is a test or who issued it.
 */
export function CertificateSeal({ ink, paper, lang, number, fingerprint, live = false, band = ink, test = true }: { ink: string; paper: string; lang: string; number: string; fingerprint: string; live?: boolean; band?: string; test?: boolean }) {
  const id = useId(), box = useRef<HTMLDivElement>(null), [second, setSecond] = useState(() => new Date().getSeconds());
  const pattern = useMemo(() => own(fingerprint), [fingerprint]);
  useEffect(() => {
    if (!live) return;
    const h = window.setInterval(() => setSecond(new Date().getSeconds()), 1000);
    const still = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const turn = (deg: number) => box.current?.style.setProperty('--turn', `${deg.toFixed(1)}deg`);
    const tilt = (e: DeviceOrientationEvent) => { if (e.gamma !== null) turn(e.gamma / 2); };
    const move = (e: PointerEvent) => { const r = box.current?.getBoundingClientRect(); if (r && r.width) turn(Math.max(-1, Math.min(1, (e.clientX - r.left - r.width / 2) / r.width)) * 22.5); };
    if (!still) { window.addEventListener('deviceorientation', tilt); window.addEventListener('pointermove', move); }
    return () => { window.clearInterval(h); window.removeEventListener('deviceorientation', tilt); window.removeEventListener('pointermove', move); };
  }, [live]);
  const on = (i: number) => !live || i <= second;
  return (
    <div ref={box} className={live ? 'cert-seal cert-seal--live' : 'cert-seal'} aria-hidden="true">
      <svg focusable="false" viewBox="0 0 400 400">
        <defs><path id={`${id}a`} d={arc(119, false)} /><path id={`${id}b`} d={arc(134.5, true)} /><path id={`${id}c`} d={fullArc(88.5)} /></defs>
        <path d={edge} fill={ink} /><circle cx="200" cy="200" r="185" fill={paper} />
        <g fill="none" stroke={band} strokeWidth=".9"><path className="cert-seal__a" d={WEAVE[0]} /><path className="cert-seal__b" d={WEAVE[1]} /></g>
        <circle cx="200" cy="200" r="184" fill="none" stroke={ink} strokeWidth="2.5" />
        <path d={annulus(149, 107)} fill={ink} fillRule="evenodd" /><path d={annulus(144.5, 144) + annulus(111.5, 111)} fill={paper} fillRule="evenodd" />
        <g fill={paper} fontWeight="700" textAnchor="middle"><text fontSize="27" letterSpacing="5"><textPath href={`#${id}a`} startOffset="50%">MEDISENTRIA</textPath></text>
          <text fontSize={lang === 'fr' ? 16 : 17.5} letterSpacing="1"><textPath href={`#${id}b`} startOffset="50%">{certText(lang, 'sealText')}</textPath></text></g>
        <g>{beads.map((b, i) => <circle key={i} cx={b.x} cy={b.y} r={i % 5 ? 2 : 3.2} fill={on(i) ? ink : paper} stroke={ink} strokeWidth=".8" />)}</g>
        <text className="cert-seal__tiny" fontSize="6" fill={ink}><textPath href={`#${id}c`} textLength="548" lengthAdjust="spacing">{`${number} ${test ? 'TEST NOT VALID FOR TRAVEL' : 'CERTIFICATE OF VACCINATION'} `.repeat(3)}</textPath></text>
        <path d={pattern} fill="none" stroke={band} strokeWidth=".6" />
        <circle cx="200" cy="200" r="73" fill={ink} /><circle cx="200" cy="200" r="70" fill="none" stroke={paper} strokeWidth="1.2" />
        <OfficialEmblem x={200} y={200} scale={0.45} line={paper} field={ink} />
      </svg>
    </div>
  );
}
