import { useEffect, useId, useMemo, useRef, useState } from 'react';
import { annulus, arc, beads, edge, emblem, fullArc, own, weave } from './seal';
import { certText } from './text';

const WEAVE = [weave(1), weave(-1)];

/**
 * The seal of the certificate. It fills the width it is given. Below 120 px the tiny text is left out on screens, because it could only blur; paper always has it.
 * live: the woven bands turn against each other and follow the finger or the tilt of the phone, and the 60 beads count the seconds. A screenshot stands still.
 * The words on it are decoration here: the certificate says in ordinary text that it is a test.
 */
export function CertificateSeal({ ink, paper, lang, number, fingerprint, live = false }: { ink: string; paper: string; lang: string; number: string; fingerprint: string; live?: boolean }) {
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
        <defs><path id={`${id}a`} d={arc(119, false)} /><path id={`${id}b`} d={arc(134.5, true)} /><path id={`${id}c`} d={fullArc(88)} /></defs>
        <path d={edge} fill={ink} /><circle cx="200" cy="200" r="185" fill={paper} />
        <g fill="none" stroke={ink} strokeWidth=".9"><path className="cert-seal__a" d={WEAVE[0]} /><path className="cert-seal__b" d={WEAVE[1]} /></g>
        <circle cx="200" cy="200" r="184" fill="none" stroke={ink} strokeWidth="2.5" />
        <path d={annulus(149, 107)} fill={ink} fillRule="evenodd" /><path d={annulus(144.5, 144) + annulus(111.5, 111)} fill={paper} fillRule="evenodd" />
        <g fill={paper} fontWeight="700" textAnchor="middle"><text fontSize="27" letterSpacing="5"><textPath href={`#${id}a`} startOffset="50%">MEDISENTRIA</textPath></text>
          <text fontSize="19" letterSpacing="2"><textPath href={`#${id}b`} startOffset="50%">{certText(lang, 'sealText')}</textPath></text></g>
        <g>{beads.map((b, i) => <circle key={i} cx={b.x} cy={b.y} r={i % 5 ? 2 : 3.2} fill={on(i) ? ink : paper} stroke={ink} strokeWidth=".8" />)}</g>
        <text className="cert-seal__tiny" fontSize="6" fill={ink}><textPath href={`#${id}c`} textLength="548" lengthAdjust="spacing">{`${number} MEDISENTRIA `.repeat(5)}</textPath></text>
        <path d={pattern} fill="none" stroke={ink} strokeWidth=".6" />
        <circle cx="200" cy="200" r="65.5" fill={ink} /><circle cx="200" cy="200" r="62" fill="none" stroke={paper} strokeWidth="1.2" />
        <g transform="translate(200 202) scale(.92) translate(-206 -201)" fill={paper} strokeLinejoin="round"><path d={emblem.back} />
          <g stroke={ink} strokeWidth="2.6"><path d={emblem.staff} /><circle cx="200" cy={emblem.knob.y} r={emblem.knob.r} /><path d={emblem.front} /></g>
          <path d={emblem.bends} /><path d={emblem.head} /><circle cx={emblem.eye.x} cy={emblem.eye.y} r="1.8" fill={ink} /><path d={emblem.tongue} fill="none" stroke={paper} strokeWidth="1.6" /></g>
      </svg>
    </div>
  );
}
