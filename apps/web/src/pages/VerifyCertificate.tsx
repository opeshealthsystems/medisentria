import { useCallback, useEffect, useRef, useState } from 'react';
import { Ban, CircleCheck, CircleX, Clock, ScanLine } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { useSession } from '../session';
import { getConfig } from '../runtimeConfig';
import { check, NUMBER, scanned, type Result, type Trust, type Verdict } from '../certificates/codec';
import { design } from '../certificates/designs';
import { rosette } from '../certificates/art';
import { certText, type CertKey } from '../certificates/text';
import '../certificates/certificate.css';
import { loc } from '../format';

const STORE = 'medisentria.certificateTrust', DAY = 24 * 3600 * 1000;
const open = (path: string) => `${getConfig().apiBase}/api/v1/public/${path}`;
const saved = (): Trust | null => { try { const v = JSON.parse(localStorage.getItem(STORE) ?? 'null') as Trust | null; return v && Array.isArray(v.keys) && Array.isArray(v.cancelled) ? v : null; } catch { return null; } };

const TONE: Record<string, 'good' | 'wait' | 'bad'> = { VALID: 'good', NOT_YET_VALID: 'wait', EXPIRED: 'wait', RENEW: 'wait', UNKNOWN: 'wait', NOT_A_CERTIFICATE: 'wait', CANCELLED: 'bad', NOT_GENUINE: 'bad' };
const ICON = { good: CircleCheck, wait: Clock, bad: CircleX };
/** test, for a number: said by the server only once the installation issues live certificates; before that the public list says it for all. */
type Shown = Result | { verdict: Verdict | 'UNKNOWN'; number: string; test?: boolean };

/** Finds a code in a picture. A small or a very large picture is tried at more than one size: a screenshot holds a small, dense code. */
async function decode(source: CanvasImageSource, w: number, h: number, sizes: number[]): Promise<string | null> {
  const { default: jsQR } = await import('jsqr');
  const canvas = document.createElement('canvas'), g = canvas.getContext('2d', { willReadFrequently: true }); if (!g || !w || !h) return null;
  for (const size of sizes) {
    const scale = Math.min(4, size / Math.max(w, h)); canvas.width = Math.round(w * scale); canvas.height = Math.round(h * scale);
    g.drawImage(source, 0, 0, canvas.width, canvas.height);
    const found = jsQR(g.getImageData(0, 0, canvas.width, canvas.height).data, canvas.width, canvas.height)?.data; if (found) return found;
  }
  return null;
}

/** Open to everyone. A certificate is checked here in the browser; only a typed number is sent, and only its state comes back. */
export function VerifyCertificate() {
  const { lang } = useSession();
  const t = (k: CertKey) => certText(lang, k);
  usePublicTitle(t('v.title'));
  const [trust, setTrust] = useState<Trust | null>(saved), [asked, setAsked] = useState(false);
  const [shown, setShown] = useState<Shown | null>(null), [error, setError] = useState<CertKey | null>(null), [number, setNumber] = useState(''), [camera, setCamera] = useState(false);
  const video = useRef<HTMLVideoElement>(null), result = useRef<HTMLHeadingElement>(null);

  const load = useCallback(async (): Promise<Trust | null> => {
    try { const r = await fetch(open('certificate-trust')); if (!r.ok) throw new Error(); const v = (await r.json()) as Trust; if (!Array.isArray(v.keys) || !Array.isArray(v.cancelled)) throw new Error(); localStorage.setItem(STORE, JSON.stringify(v)); setTrust(v); return v; }
    catch { return saved(); } finally { setAsked(true); }
  }, []);
  const show = useCallback((s: Shown) => { setCamera(false); setError(null); setShown(s); }, []);
  const byNumber = useCallback(async (n: string) => {
    setError(null);
    if (!NUMBER.test(n)) { setError('v.badNumber'); return; }
    try { const r = await fetch(open(`certificate-status/${encodeURIComponent(n)}`)); if (!r.ok) throw new Error(); const v = (await r.json()) as { state: Verdict | 'UNKNOWN'; test?: boolean }; show({ verdict: v.state, number: n, test: v.test }); } catch { setError('v.failed'); }
  }, [show]);
  const take = useCallback(async (value: string) => {
    const s = scanned(value);
    if (s && 'number' in s) { await byNumber(s.number); return; }
    const list = (await load()) ?? null;
    if (!list) { setCamera(false); setError('v.noList'); return; }
    if (!list.configured) { setCamera(false); setError('v.off'); return; }
    show(await check(s ? s.certificate : value, list));
  }, [byNumber, load, show]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => { if (shown) result.current?.focus(); }, [shown]);
  useEffect(() => { // the small code opens this page with a number; the part after # never reaches a server
    const read = () => { const s = scanned(window.location.href); if (s && 'number' in s) { setNumber(s.number); void byNumber(s.number); } };
    read(); window.addEventListener('hashchange', read); return () => window.removeEventListener('hashchange', read);
  }, [byNumber]);
  useEffect(() => {
    if (!camera) return;
    let stream: MediaStream | null = null, stopped = false, timer = 0;
    const look = async () => {
      const v = video.current;
      if (stopped) return;
      if (v && v.videoWidth) { const code = await decode(v, v.videoWidth, v.videoHeight, [1200]).catch(() => null); if (code && !stopped && scanned(code)) { stopped = true; await take(code); return; } }
      timer = window.setTimeout(() => void look(), 180);
    };
    (async () => {
      try { stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } }); if (stopped) { stream.getTracks().forEach((x) => x.stop()); return; } if (video.current) { video.current.srcObject = stream; await video.current.play(); } void look(); }
      catch { if (!stopped) { setCamera(false); setError('v.noCamera'); } }
    })();
    return () => { stopped = true; window.clearTimeout(timer); stream?.getTracks().forEach((x) => x.stop()); };
  }, [camera, take]);
  const picture = async (file: File | undefined) => {
    if (!file) return; setError(null);
    try { const im = await createImageBitmap(file); const code = await decode(im, im.width, im.height, [1400, Math.max(im.width, im.height), 2600, 3600, 900]); im.close(); if (code) await take(code); else setError('v.noCode'); } catch { setError('v.noCode'); }
  };
  const again = () => { setShown(null); setError(null); setNumber(''); if (window.location.hash) window.history.replaceState(null, '', window.location.pathname); };

  const reading = shown && 'reading' in shown ? shown.reading : null, tone = shown ? TONE[shown.verdict] ?? 'wait' : 'wait', Icon = shown?.verdict === 'CANCELLED' ? Ban : ICON[tone], d = design(reading?.disease);
  const listTime = trust ? new Date(trust.asOf) : null, old = listTime ? Date.now() - listTime.getTime() > DAY : false;
  const fact = (k: CertKey, v: string | null | undefined) => <div key={k}><dt>{t(k)}</dt><dd>{v || t('notStated')}</dd></div>;
  return (
    <PublicShell>
      <div className="p-container ck">
        <header className="p-stack-3"><h1 className="p-h2">{t('v.title')}</h1>{!shown && <p className="p-lead">{t('v.lead')}</p>}</header>
        {error && <p className="ck__error" role="alert">{t(error)}</p>}
        {shown ? (<>
          <div className="ck__result" data-tone={tone}><Icon size={48} strokeWidth={2} aria-hidden="true" focusable="false" /><div><h2 ref={result} tabIndex={-1}>{t(`state.${shown.verdict}` as CertKey)}</h2><p>{t(`say.${shown.verdict}` as CertKey)}</p></div></div>
          {'number' in shown && shown.verdict !== 'UNKNOWN' && (shown.test ?? trust?.test ?? true) && <p className="ck__test">{t('test')}</p>}
          {'number' in shown && <p><b className="cert-num">{shown.number}</b><br />{t('numberOnly')}</p>}
          {reading && (<>
            {reading.test && <p className="ck__test">{t('test')}</p>}
            <dl className="ck__facts">{!reading.test && fact('issuer', [lang === 'fr' ? reading.issuerNameFr : reading.issuerNameEn, reading.issuerCountry].filter(Boolean).join(', '))}{fact('name', reading.name)}{fact('birth', reading.birthDate)}{fact('document', reading.documentNumber)}{fact('vaccination', lang === 'fr' ? d.fr : d.en)}{fact('vaccine', reading.product ?? reading.productId)}{fact('batch', reading.batch)}{fact('given', reading.givenOn)}{fact('institution', [reading.institution, reading.institutionCode].filter(Boolean).join(', '))}{fact('from', reading.validFrom)}{fact('until', reading.validTo ?? t('life'))}</dl>
            {shown && 'fingerprint' in shown && shown.fingerprint && <div className="ck__own"><svg viewBox="0 0 160 160" role="img" aria-label={t('v.rosette')}><path d={rosette(80, 80, 78, shown.fingerprint)} fill="none" stroke={d.ink} strokeWidth=".9" /></svg><p><b>{t('v.rosette')}</b><br />{t('v.rosetteSay')}</p></div>}
          </>)}
          <p><button type="button" className="p-btn p-btn--primary" onClick={again}>{t('v.again')}</button></p>
        </>) : (<>
          <div className="ck__cam">{camera
            ? <div className="p-stack-3"><video ref={video} muted playsInline aria-label={t('v.point')} /><p>{t('v.point')}</p><button type="button" className="p-btn p-btn--ghost p-on-ink" onClick={() => setCamera(false)}>{t('v.stop')}</button></div>
            : <button type="button" className="p-btn p-btn--primary p-on-ink" onClick={() => { setError(null); setCamera(true); }}><ScanLine size={24} aria-hidden="true" focusable="false" /> {t('v.start')}</button>}</div>
          <div className="ck__other">
            <div><label htmlFor="ck-file">{t('v.file')}</label><input id="ck-file" type="file" accept="image/*" aria-describedby="ck-file-hint" onChange={(e) => { void picture(e.target.files?.[0]); e.target.value = ''; }} /><p id="ck-file-hint" className="p-small p-muted">{t('v.fileHint')}</p></div>
            <form className="ck__row" onSubmit={(e) => { e.preventDefault(); void byNumber(number.trim().toUpperCase()); }}><div><label htmlFor="ck-number">{t('v.type')}</label><input id="ck-number" type="text" value={number} onChange={(e) => setNumber(e.target.value)} autoComplete="off" autoCapitalize="characters" spellCheck={false} aria-describedby="ck-number-hint" /><p id="ck-number-hint" className="p-small p-muted">{t('v.typeHint')}</p></div><button type="submit" className="p-btn p-btn--ghost">{t('v.check')}</button></form>
          </div>
        </>)}
        {trust?.configured && listTime && <p className="p-small p-muted" role={old ? 'status' : undefined}>{t('v.listAt')} {listTime.toLocaleString(loc(lang) === 'fr' ? 'fr-FR' : 'en-GB', { dateStyle: 'medium', timeStyle: 'short' })}.{old && <> <b>{t('v.old')}</b></>}</p>}
        {asked && trust && !trust.configured && <p className="p-muted">{t('v.off')}</p>}
      </div>
    </PublicShell>
  );
}
