import { useEffect, useLayoutEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import qrcode from 'qrcode-generator';
import { border, dna, germ, heartbeat, rosette, type GermKey } from './art';
import { design, type CertificateData } from './designs';
import { certText, isCertKey, type CertKey } from './text';
import { CertificateSeal } from './CertificateSeal';
import './certificate.css';

/** The platform's mark, in the middle of the large code. Error correction Q leaves room for it; the browser test scans the rendered picture. */
export function QrCode({ text, size, logo = true, label }: { text: string; size: number; logo?: boolean; label: string }) {
  const { n, d, a, k } = useMemo(() => {
    const q = qrcode(0, logo ? 'Q' : 'M'); q.addData(text, /^[0-9A-Z $%*+\-./:]+$/.test(text) ? 'Alphanumeric' : 'Byte'); q.make();
    const n = q.getModuleCount(); let k = logo ? Math.round(n * 0.19) : 0; if (k && (n - k) % 2) k++;
    const a = (n - k) / 2; let d = '';
    for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (q.isDark(y, x) && !(k && x >= a && x < a + k && y >= a && y < a + k)) d += `M${x} ${y}h1v1h-1z`;
    return { n, d, a, k };
  }, [text, logo]);
  return (
    <svg className="cert-qr" role="img" aria-label={label} viewBox={`-4 -4 ${n + 8} ${n + 8}`} width={size} height={size} shapeRendering="crispEdges">
      <rect x={-4} y={-4} width={n + 8} height={n + 8} fill="#fff" /><path d={d} fill="#08202B" />
      {k > 0 && <image href="/mark.svg" x={a + 0.6} y={a + 0.6} width={k - 1.2} height={k - 1.2} />}
    </svg>
  );
}

export function Germ({ k, ink, size }: { k: GermKey; ink: string; size: number }) {
  return <svg aria-hidden="true" focusable="false" viewBox="0 0 100 100" width={size} height={size}><g fill="none" stroke={ink} strokeWidth="1.3" strokeLinejoin="round" dangerouslySetInnerHTML={{ __html: germ(k, ink) }} /></svg>;
}

/** On a phone: the live seal with the time under it. */
function LiveSeal({ c, lang }: { c: CertificateData; lang: string }) {
  const [now, setNow] = useState(() => new Date()), d = design(c.diseaseCode);
  useEffect(() => { const h = window.setInterval(() => setNow(new Date()), 1000); return () => window.clearInterval(h); }, []);
  return <><CertificateSeal ink={d.ink} paper={d.paper} lang={lang} number={c.number} fingerprint={c.fingerprint} live /><p className="cert-live"><span>{certText(lang, 'liveNow')}</span><b className="cert-num">{now.toLocaleTimeString(lang === 'fr' ? 'fr-FR' : 'en-GB')}</b></p></>;
}

const TINY = 'MEDISENTRIA TEST CERTIFICATE NOT VALID FOR TRAVEL ';
const tiny = (width: number) => <text x="0" y="5.4" fontSize="3.4" letterSpacing=".25" textLength={width} lengthAdjust="spacing">{TINY.repeat(Math.round(width / 126))}</text>;
/** The address people check at: the one this page is served from, so the demonstration and the live site each point to themselves. */
export const checkAddress = () => `${window.location.host}/verify`;
const numberLink = (n: string) => `${window.location.origin}/verify#n=${n}`;

function useWords(lang: string, c: CertificateData) {
  const t = (k: CertKey) => certText(lang, k), other = lang === 'fr' ? 'en' : 'fr', isTest = c.state !== 'SPECIMEN';
  const sexKey = (c.sex ?? 'unknown').toLowerCase();
  return { t, o: (k: CertKey) => (certText('en', k) === certText('fr', k) ? '' : certText(other, k)), warning: t(isTest ? 'test' : 'specimen'), sex: t(isCertKey(sexKey) ? sexKey : 'unknown'), from: c.validFrom || t('byRule'), until: c.validFrom ? c.validTo ?? t('life') : t('byRule') };
}
function Field({ k, value, lang, wide }: { k: CertKey; value: ReactNode; lang: string; wide?: boolean }) {
  const other = certText('en', k) === certText('fr', k) ? '' : certText(lang === 'fr' ? 'en' : 'fr', k);
  return <div className={wide ? 'cert-field cert-field--wide' : 'cert-field'}><dt>{certText(lang, k)}{other && <i lang={lang === 'fr' ? 'en' : 'fr'}>{other}</i>}</dt><dd>{value}</dd></div>;
}
function fields(c: CertificateData, lang: string, w: ReturnType<typeof useWords>) {
  const none = w.t('notStated');
  return {
    person: <><Field k="name" value={c.holderName} lang={lang} /><Field k="birth" value={c.birthDate} lang={lang} /><Field k="sex" value={w.sex} lang={lang} /><Field k="nationality" value={c.nationality ?? none} lang={lang} /><Field k="document" value={c.documentNumber ?? none} lang={lang} /><Field k="guardian" value={c.guardianName ?? none} lang={lang} /></>,
    vaccination: <><Field k="vaccine" value={c.productName} lang={lang} /><Field k="maker" value={c.manufacturer} lang={lang} /><Field k="batch" value={c.batchRef} lang={lang} /><Field k="dose" value={c.doseNumber} lang={lang} /><Field k="given" value={c.givenOn} lang={lang} /><Field k="institution" value={<>{c.institutionName}<br />{c.institutionCode}</>} lang={lang} /></>,
  };
}
const inkOf = (c: CertificateData): CSSProperties => { const d = design(c.diseaseCode); return { '--ink': d.ink, '--paper': d.paper } as CSSProperties; };

export const A4 = { w: 1123, h: 794 };
/** One A4 page, landscape. Measures: docs/design/vaccination-certificates.md. */
export function CertificatePage({ c, lang }: { c: CertificateData; lang: string }) {
  const d = design(c.diseaseCode), w = useWords(lang, c), f = fields(c, lang, w), { w: W, h: H } = A4;
  const art = useMemo(() => ({ frame: border(W, H, 30), strand: dna(98, H - 106, 3.5), beat: heartbeat(881, 24, 22, 6), own: rosette(W - 128, 118, 82, c.fingerprint) }), [c.fingerprint, W, H]);
  return (
    <article className="cert-page" style={inkOf(c)} aria-label={`${w.t('title')}: ${lang === 'fr' ? d.fr : d.en}`}>
      <svg className="cert-art" aria-hidden="true" focusable="false" viewBox={`0 0 ${W} ${H}`}>
        <g fill="none" stroke={d.ink} strokeWidth=".6">
          <path d={art.frame} opacity=".8" /><g transform="translate(53 53)"><path d={art.strand.rungs} opacity=".38" /><path d={art.strand.sides} opacity=".62" /></g>
          <path d={art.own} strokeWidth=".5" opacity=".34" /><path d={art.beat} transform="translate(174 112)" opacity=".36" />
          <g transform="translate(300 220) scale(4.1)" strokeWidth="1.3" opacity=".08" dangerouslySetInnerHTML={{ __html: germ(d.key, d.ink) }} />
        </g>
        <g transform="translate(174 150)" fill={d.ink}><path d="M0 0h881M0 8h881" stroke={d.ink} strokeWidth=".7" />{tiny(881)}</g>
      </svg>
      <div className="cert-page__in">
        <header><img src="/mark.svg" alt="" width="50" height="50" /><div><p className="cert-page__title">{w.t('title')}</p><p lang={lang === 'fr' ? 'en' : 'fr'}>{w.o('title')}</p></div><div className="cert-page__no"><span>{w.t('number')}</span><b className="cert-num">{c.number}</b></div></header>
        <div className="cert-page__name"><p className="cert-disease">{lang === 'fr' ? d.fr : d.en}{d.en !== d.fr && <small lang={lang === 'fr' ? 'en' : 'fr'}>{lang === 'fr' ? d.en : d.fr}</small>}</p><p className="cert-scope">{w.t(c.international ? 'intl' : 'natl')}</p></div>
        <div className="cert-page__body">
          <div><h3>{w.t('person')}</h3><dl>{f.person}</dl><h3>{w.t('vaccination')}</h3><dl>{f.vaccination}</dl></div>
          <aside><QrCode text={c.signedText} size={174} label={w.t('v.title')} /><p>{w.t('scan')} <b>{checkAddress()}</b></p><div className="cert-germ"><Germ k={d.key} ink={d.ink} size={60} />{d.germEn && <span>{lang === 'fr' ? d.germFr : d.germEn}</span>}</div><div className="cert-page__seal"><CertificateSeal ink={d.ink} paper={d.paper} lang={lang} number={c.number} fingerprint={c.fingerprint} /></div></aside>
        </div>
        <div className="cert-page__foot"><dl><Field k="from" value={w.from} lang={lang} /><Field k="until" value={w.until} lang={lang} /><Field k="clinician" value={c.clinicianName} lang={lang} /><div className="cert-field cert-sign"><dt>{w.t('holder')}<i lang={lang === 'fr' ? 'en' : 'fr'}>{w.o('holder')}</i></dt><dd aria-hidden="true" /></div></dl>
          <div className="cert-small"><QrCode text={numberLink(c.number)} size={78} logo={false} label={w.t('phoneCode')} /></div></div>
      </div>
      <p className="cert-page__bar"><b>{w.warning}</b>{c.keyId && <span className="cert-num">{w.t('issued')} {c.issuedOn} · {w.t('signedKey')} {c.keyId.slice(0, 4).toUpperCase()} · {w.t('codeEnds')} {c.signatureEnds}</span>}</p>
    </article>
  );
}

/** The same certificate for a phone. {@code live}: the seal turns and shows the time. */
export function CertificatePhone({ c, lang, live = false }: { c: CertificateData; lang: string; live?: boolean }) {
  const d = design(c.diseaseCode), w = useWords(lang, c), f = fields(c, lang, w);
  const art = useMemo(() => ({ strand: dna(48, 1000, 6), beat: heartbeat(390, 20, 13, 3, 4), own: rosette(80, 80, 78, c.fingerprint) }), [c.fingerprint]);
  return (
    <article className="cert-phone" style={inkOf(c)} aria-label={`${w.t('title')}: ${lang === 'fr' ? d.fr : d.en}`}>
      <svg className="cert-phone__own" aria-hidden="true" focusable="false" viewBox="0 0 160 160"><path d={art.own} fill="none" stroke={d.ink} strokeWidth=".6" opacity=".34" /></svg>
      <svg className="cert-phone__dna" aria-hidden="true" focusable="false" viewBox="0 0 48 1000" preserveAspectRatio="xMidYMin slice"><g fill="none" stroke={d.ink} strokeWidth=".6"><path d={art.strand.rungs} opacity=".32" /><path d={art.strand.sides} opacity=".5" /></g></svg>
      <header><img src="/mark.svg" alt="" width="34" height="34" /><p><b>{w.t('title')}</b><span>{w.t(c.international ? 'intl' : 'natl')}</span></p></header>
      <svg className="cert-phone__line" aria-hidden="true" focusable="false" viewBox="0 0 390 36" preserveAspectRatio="xMidYMid slice"><path d={art.beat} fill="none" stroke={d.ink} strokeWidth=".6" opacity=".4" /><g transform="translate(0 28)" fill={d.ink}><path d="M0 0h390M0 8h390" stroke={d.ink} strokeWidth=".7" />{tiny(390)}</g></svg>
      <div className="cert-phone__in">
        <div className="cert-phone__name"><p className="cert-disease">{lang === 'fr' ? d.fr : d.en}{d.en !== d.fr && <small lang={lang === 'fr' ? 'en' : 'fr'}>{lang === 'fr' ? d.en : d.fr}</small>}</p><Germ k={d.key} ink={d.ink} size={76} /></div>
        <QrCode text={c.signedText} size={260} label={w.t('v.title')} /><p className="cert-num cert-phone__no">{c.number}</p>
        <dl className="cert-phone__valid"><div><dt>{w.t('from')}</dt><dd>{w.from}</dd></div><div><dt>{w.t('until')}</dt><dd>{w.until}</dd></div></dl>
        <h3>{w.t('person')}</h3><dl className="cert-phone__fields">{f.person}</dl><h3>{w.t('vaccination')}</h3><dl className="cert-phone__fields">{f.vaccination}<Field k="clinician" value={c.clinicianName} lang={lang} /></dl>
        <div className="cert-phone__seal">{live ? <LiveSeal c={c} lang={lang} /> : <CertificateSeal ink={d.ink} paper={d.paper} lang={lang} number={c.number} fingerprint={c.fingerprint} />}</div>
      </div>
      <p className="cert-phone__bar"><b>{w.warning}</b><span>{w.t('scan')} {checkAddress()}</span></p>
    </article>
  );
}

/** The A4 page, sized to fit the space it is given. Printing always uses the full size. */
export function FittedPage({ c, lang }: { c: CertificateData; lang: string }) {
  const box = useRef<HTMLDivElement>(null), [scale, setScale] = useState(1);
  useLayoutEffect(() => {
    const el = box.current; if (!el) return;
    const fit = () => setScale(Math.min(1.1, el.clientWidth / A4.w)); fit();
    const o = new ResizeObserver(fit); o.observe(el); return () => o.disconnect();
  }, []);
  return <div ref={box} className="cert-fit" style={{ height: A4.h * scale }}><div style={{ transform: `scale(${scale})` }}><CertificatePage c={c} lang={lang} /></div></div>;
}

/** What a UV lamp shows on security paper. A flat preview of the artwork, never part of a certificate on a screen. */
export function UvPreview({ code, lang }: { code: string; lang: string }) {
  const d = design(code), s = useMemo(() => dna(98, 688, 3.5, Math.PI / 2), []);
  const threads = Array.from({ length: 40 }, (_, i) => { const x = (i * 271) % 1100, y = (i * 173) % 780, a = i * 1.7; return `M${x} ${y}l${(26 * Math.cos(a)).toFixed(1)} ${(26 * Math.sin(a)).toFixed(1)}`; });
  return (
    <svg className="cert-uv" role="img" aria-label={`${certText(lang, 'c.uv')}: ${lang === 'fr' ? d.fr : d.en}`} viewBox={`0 0 ${A4.w} ${A4.h}`}>
      <rect width={A4.w} height={A4.h} fill="#0E1B3A" /><g fill="none" stroke="#B7E34B" strokeWidth="1.1"><g transform="translate(53 53)"><path d={s.sides} /><path d={s.rungs} opacity=".6" /></g><path d={threads.filter((_, i) => i % 2).join('')} strokeWidth="2" /></g>
      <g transform="translate(440 150) scale(3.4)" fill="none" stroke="#B7E34B" strokeWidth="1.1" dangerouslySetInnerHTML={{ __html: germ(d.key, '#B7E34B') }} />
      <path d={threads.filter((_, i) => !(i % 2)).join('')} stroke="#FF8D7E" strokeWidth="2" /><text x="610" y="640" textAnchor="middle" fontSize="74" fontWeight="700" fill="#FF8D7E">{(lang === 'fr' ? d.fr : d.en).toUpperCase()}</text>
    </svg>
  );
}
export function HologramArt() {
  const s = dna(60, 120, 1.5), box = (x: number, body: ReactNode) => <g transform={`translate(${x} 0)`}><rect x="1" y="1" width="118" height="118" fill="#fff" stroke="#073656" strokeWidth="1.5" />{body}</g>;
  return <svg className="cert-holo" aria-hidden="true" focusable="false" viewBox="0 0 400 120">{box(0, <image href="/mark.svg" x="22" y="22" width="76" height="76" />)}{box(140, <text x="60" y="79" textAnchor="middle" fontSize="54" fontWeight="700" fill="none" stroke="#073656" strokeWidth="1.4">MS</text>)}{box(280, <g transform="translate(30 0)" fill="none" stroke="#073656" strokeWidth=".8"><path d={s.sides} /><path d={s.rungs} /></g>)}</svg>;
}
