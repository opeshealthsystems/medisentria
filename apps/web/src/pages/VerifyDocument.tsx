import { useCallback, useEffect, useRef, useState } from 'react';
import { Ban, CircleCheck, CircleHelp } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { useSession } from '../session';
import { getConfig } from '../runtimeConfig';
import { loc } from '../format';
import { kindName } from '../print/kinds';
import { p, type Word } from '../print/words';
import '../certificates/certificate.css';

interface Answer { state: 'GENUINE' | 'WITHDRAWN' | 'UNKNOWN'; kind: string | null; issuedAt: string | null; organisation: string | null; checkCode: string | null }
const NUMBER = /^DOC-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}$/;
const LOOK = { GENUINE: ['good', CircleCheck, 'vGenuine', 'vGenuineSay'], WITHDRAWN: ['bad', Ban, 'vWithdrawn', 'vWithdrawnSay'], UNKNOWN: ['wait', CircleHelp, 'vUnknown', 'vUnknownSay'] } as const;

/** Open to everyone. Says whether the number on a printed document is genuine, and nothing about what the document says. The number after # in the address never reaches a server log. */
export function VerifyDocument() {
  const { lang, profile } = useSession(), w = (k: Word) => p(lang, k);
  usePublicTitle(w('vTitle'));
  const [typed, setTyped] = useState(''), [error, setError] = useState<Word | null>(null), [shown, setShown] = useState<{ number: string; answer: Answer } | null>(null), [busy, setBusy] = useState(false);
  const result = useRef<HTMLHeadingElement>(null);
  const ask = useCallback(async (raw: string) => {
    const number = raw.trim().toUpperCase().replace(/\s+/g, ''); setError(null);
    if (!NUMBER.test(number)) { setShown(null); setError('vBad'); return; }
    setBusy(true);
    try { const r = await fetch(`${getConfig().apiBase}/api/v1/public/document-status/${encodeURIComponent(number)}`); if (!r.ok) throw new Error(); const a = (await r.json()) as Answer; if (!(a.state in LOOK)) throw new Error(); setShown({ number, answer: a }); } catch { setShown(null); setError('vFail'); } finally { setBusy(false); }
  }, []);
  useEffect(() => {
    const read = () => { const n = new URLSearchParams(window.location.hash.slice(1)).get('n'); if (n) { setTyped(n); void ask(n); } };
    read(); window.addEventListener('hashchange', read); return () => window.removeEventListener('hashchange', read);
  }, [ask]);
  useEffect(() => { if (shown) result.current?.focus(); }, [shown]);
  const again = () => { setShown(null); setTyped(''); setError(null); if (window.location.hash) window.history.replaceState(null, '', window.location.pathname); };
  const [tone, Icon, title, say] = LOOK[shown?.answer.state ?? 'UNKNOWN'], a = shown?.answer, by = a?.organisation || (lang === 'fr' ? profile.countryNameFr : profile.countryNameEn);
  return (
    <PublicShell>
      <div className="p-container ck">
        <header className="p-stack-3"><h1 className="p-h2">{w('vTitle')}</h1>{!shown && <p className="p-lead">{w('vLead')}</p>}</header>
        {error && <p className="ck__error" role="alert">{w(error)}</p>}
        {shown && a ? (<>
          <div className="ck__result" data-tone={tone}><Icon size={48} strokeWidth={2} aria-hidden="true" focusable="false" /><div><h2 ref={result} tabIndex={-1}>{w(title)}</h2><p>{w(say)}</p></div></div>
          <dl className="ck__facts">
            <div><dt>{w('number')}</dt><dd className="cert-num">{shown.number}</dd></div>
            {a.state !== 'UNKNOWN' && <>
              <div><dt>{w('check')}</dt><dd className="cert-num">{a.checkCode}</dd></div>
              <div><dt>{w('kind')}</dt><dd>{kindName(a.kind, lang)}</dd></div>
              <div><dt>{w('vIssued')}</dt><dd>{a.issuedAt && new Date(a.issuedAt).toLocaleDateString(loc(lang), { day: 'numeric', month: 'long', year: 'numeric' })}</dd></div>
              <div><dt>{w('vBy')}</dt><dd>{by}</dd></div></>}
          </dl>
          {a.state !== 'UNKNOWN' && <p className="p-small p-muted">{w('vLimit')}</p>}
          <p><button type="button" className="p-btn p-btn--primary" onClick={again}>{w('vAgain')}</button></p>
        </>) : (
          <form className="ck__row" onSubmit={(e) => { e.preventDefault(); void ask(typed); }}><div><label htmlFor="dk-number">{w('vNumber')}</label><input id="dk-number" type="text" value={typed} onChange={(e) => setTyped(e.target.value)} placeholder="DOC-7K3M-9QXA" autoComplete="off" autoCapitalize="characters" spellCheck={false} required /></div><button type="submit" className="p-btn p-btn--primary" disabled={busy}>{w('vGo')}</button></form>)}
      </div>
    </PublicShell>
  );
}
