import { useId, useMemo, type ReactNode } from 'react';
import { SEAL_CENTREHEX, SEAL_RINGHEX } from '../components/sealGeometry';
import { dna, germ } from './art';
import { A4 } from './CertificateCard';
import { CertificateSeal } from './CertificateSeal';
import { design } from './designs';
import { certText } from './text';

// Artwork for a security printer: flat pictures of what a UV lamp shows. Never part of a certificate on a screen or from an office printer.
const NIGHT = '#0E1B3A', GREEN = '#B7E34B', RED = '#FF8D7E';
const name = (code: string, lang: string) => (lang === 'fr' ? design(code).fr : design(code).en);
/** The letters in the fourth square, for a check without a language. */
const LETTERS: Record<string, string> = { YELLOW_FEVER: 'YF', POLIO: 'PV', COVID_19: 'CV', MENINGITIS: 'MC', CHOLERA: 'VC', MEASLES: 'MV', EBOLA: 'EB', MPOX: 'MX' };

/** The seal in two UV inks: everything green, the woven bands red. */
export function UvSeal({ code, lang, number = 'VC-SPEC-0001' }: { code: string; lang: string; number?: string }) {
  const seed = useMemo(() => Array.from(code + code + code).map((c) => (c.charCodeAt(0) * 7 % 256).toString(16).padStart(2, '0')).join('').slice(0, 64), [code]);
  return <CertificateSeal ink={GREEN} paper={NIGHT} band={RED} lang={lang} number={number} fingerprint={seed} />;
}

const wave = (offset: number) => { let d = ''; for (let y = -4 + offset; y < 106; y += 3) { d += `M0 ${y.toFixed(2)}`; for (let x = 0; x < 100; x += 12.5) d += `q3.125 ${x % 25 ? 1.6 : -1.6} 6.25 0t6.25 0`; } return d; };
const OUT = wave(0), IN = wave(1.5);
/**
 * One watermark square, 100 by 100. The picture is not drawn: inside it the fine lines move by half a step and change ink. A copier blurs the two sets of lines together.
 */
function Square({ x, y, size, shape }: { x: number; y: number; size: number; shape: Shape }) {
  const id = useId();
  return (
    <g transform={`translate(${x} ${y}) scale(${size / 100})`}>
      <defs><clipPath id={`${id}c`}><rect x="4" y="4" width="92" height="92" /></clipPath><mask id={`${id}i`} maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><rect width="100" height="100" fill="#000" />{shape('#fff')}</mask>
        <mask id={`${id}o`} maskUnits="userSpaceOnUse" x="0" y="0" width="100" height="100"><rect width="100" height="100" fill="#fff" />{shape('#000')}</mask></defs>
      <rect x="1" y="1" width="98" height="98" fill="none" stroke={GREEN} strokeWidth="1.4" />
      <g clipPath={`url(#${id}c)`} fill="none" strokeWidth="1.3"><path d={OUT} stroke={GREEN} mask={`url(#${id}o)`} opacity=".62" /><path d={IN} stroke={RED} strokeWidth="1.9" mask={`url(#${id}i)`} /></g>
    </g>
  );
}
/** Each picture can be drawn in white (seen) or black (left out): the two masks of a square need both. */
type Shape = (c: string) => ReactNode;
function squares(code: string): Shape[] {
  const s = dna(26, 84, 1.5, Math.PI / 2);
  return [
    (c) => <g transform="translate(50 50) scale(.4) translate(-300 -300)" fill={c} stroke={c} strokeWidth="10"><path d={SEAL_RINGHEX} fill="none" /><path d={SEAL_CENTREHEX} /></g>,
    (c) => <g transform="translate(37 8)" fill="none" stroke={c}><path d={s.sides} strokeWidth="1.8" /><path d={s.rungs} strokeWidth="2.6" /></g>,
    (c) => <g transform="translate(10 10) scale(.8)" fill="none" stroke={c} strokeWidth="4.5" dangerouslySetInnerHTML={{ __html: germ(design(code).key, c) }} />,
    (c) => <text x="50" y="68" textAnchor="middle" fontSize="50" fontWeight="800" fill={c} stroke="none">{LETTERS[code] ?? 'VC'}</text>,
  ];
}
/** The four watermark squares of one vaccine: emblem, DNA, germ, letters. */
export function UvSquares({ code, lang }: { code: string; lang: string }) {
  return <svg className="cert-uv" role="img" aria-label={`${certText(lang, 'c.squares')}${lang === 'fr' ? ' : ' : ': '}${name(code, lang)}`} viewBox="0 0 460 120"><rect width="460" height="120" fill={NIGHT} />{squares(code).map((shape, i) => <Square key={i} x={10 + i * 113.33} y={10} size={100} shape={shape} />)}</svg>;
}

/** The whole page under a UV lamp. The seal and the squares sit where they are on the certificate. */
export function UvPreview({ code, lang }: { code: string; lang: string }) {
  const d = design(code), s = useMemo(() => dna(98, 688, 3.5, Math.PI / 2), []);
  const threads = Array.from({ length: 90 }, (_, i) => { const x = (i * 271) % 1100, y = (i * 173) % 780, a = i * 1.7; return { x, y, d: `M${x} ${y}l${(26 * Math.cos(a)).toFixed(1)} ${(26 * Math.sin(a)).toFixed(1)}` }; })
    .filter(({ x, y }) => x > 30 && y > 30 && !(x < 190) && !(x > 240 && x < 840 && y > 100 && y < 560) && !(y > 520)).map((q) => q.d); // clear of the pictures
  return (
    <div className="cert-uvpage" role="img" aria-label={`${certText(lang, 'c.uv')}${lang === 'fr' ? ' : ' : ': '}${name(code, lang)}`}>
      <svg className="cert-uv" aria-hidden="true" focusable="false" viewBox={`0 0 ${A4.w} ${A4.h}`}>
        <rect width={A4.w} height={A4.h} fill={NIGHT} /><g fill="none" stroke={GREEN} strokeWidth="1.1"><g transform="translate(53 53)"><path d={s.sides} /><path d={s.rungs} opacity=".6" /></g><path d={threads.filter((_, i) => i % 2).join('')} strokeWidth="2" /></g>
        <path d={threads.filter((_, i) => !(i % 2)).join('')} stroke={RED} strokeWidth="2" />
        <g transform="translate(365 110) scale(3.2)" fill="none" stroke={GREEN} strokeWidth="1.1" dangerouslySetInnerHTML={{ __html: germ(d.key, GREEN) }} />
        <text x="525" y="512" textAnchor="middle" fontSize="66" fontWeight="700" fill={RED}>{name(code, lang).toUpperCase()}</text>
        {squares(code).map((shape, i) => <Square key={i} x={200 + i * 166} y={560} size={150} shape={shape} />)}
      </svg>
      <div className="cert-uvpage__seal"><UvSeal code={code} lang={lang} /></div>
    </div>
  );
}
export function HologramArt() {
  const s = dna(60, 120, 1.5), box = (x: number, body: ReactNode) => <g transform={`translate(${x} 0)`}><rect x="1" y="1" width="118" height="118" fill="#fff" stroke="#073656" strokeWidth="1.5" />{body}</g>;
  return <svg className="cert-holo" aria-hidden="true" focusable="false" viewBox="0 0 400 120">{box(0, <image href="/mark.svg" x="22" y="22" width="76" height="76" />)}{box(140, <text x="60" y="79" textAnchor="middle" fontSize="54" fontWeight="700" fill="none" stroke="#073656" strokeWidth="1.4">MS</text>)}{box(280, <g transform="translate(30 0)" fill="none" stroke="#073656" strokeWidth=".8"><path d={s.sides} /><path d={s.rungs} /></g>)}</svg>;
}
