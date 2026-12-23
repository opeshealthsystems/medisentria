import { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useLocation } from 'react-router-dom';
import { Download, FileText, Minus, Plus, Printer, X } from 'lucide-react';
import { explain } from '../api';
import type { Lang } from '../i18n';
import type { AreaKey, PageKind } from '../routes';
import { getConfig } from '../runtimeConfig';
import { useSession } from '../session';
import type { Choice, Ctx, Definition, Entry } from './catalogue';
import { toCsv, toFhir } from './data';
import { loadFonts, type FontSet } from './font';
import { layout, wantsLandscape } from './layout';
import type { Doc, Letterhead, Paper, Registration } from './model';
import { Reading } from './Reading';
import { register, registered, type Output } from './register';
import { SheetView } from './SheetView';
import { p, type Word } from './words';
import './print.css';

/** The demonstration says so on every page it serves, and signs people in through its test sign-in; either is enough. Its documents always carry the word. */
export const isDemonstration = (): boolean => document.getElementById('demo-note') !== null || /\/synthetic\/?$/.test(getConfig().oidcIssuer);
const save = (blob: Blob, name: string) => { const url = URL.createObjectURL(blob), a = document.createElement('a'); a.href = url; a.download = name; document.body.appendChild(a); a.click(); a.remove(); window.setTimeout(() => URL.revokeObjectURL(url), 1000); };
const frames = () => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r())));

/** Shows a document exactly as it will be printed, then prints it, saves it as PDF or gives its figures as a file. Everything that leaves is registered first; if that fails, nothing leaves. */
export function PrintDialog({ entries, areaKey, pageKind, recordId, onClose }: { entries: Entry[]; areaKey: AreaKey; pageKind: PageKind; recordId?: string; onClose: () => void }) {
  const { lang: ui, profile, displayName, can } = useSession(), { search } = useLocation(), id = useId();
  const w = (k: Word, v?: Record<string, string>) => p(ui, k, v);
  const dialog = useRef<HTMLDialogElement>(null), view = useRef<HTMLDivElement>(null);
  const [which, setWhich] = useState(entries[0].id), [lang, setLang] = useState<Lang>(ui), [values, setValues] = useState<Record<string, string>>({}), [choices, setChoices] = useState<Choice[]>([]);
  const [page, setPage] = useState<'auto' | 'portrait' | 'landscape'>('auto'), [hidden, setHidden] = useState<ReadonlySet<string>>(new Set()), [copy, setCopy] = useState(false), [zoom, setZoom] = useState<number | null>(null), [wide, setWide] = useState(800);
  const [fonts, setFonts] = useState<FontSet | null>(null), [made, setMade] = useState<Doc | null>(null), [error, setError] = useState<string | null>(null), [busy, setBusy] = useState<Output | null>(null), [trouble, setTrouble] = useState<string | null>(null);
  const [reg, setReg] = useState<Registration | null>(null), [printing, setPrinting] = useState(false), [tick, setTick] = useState(0);
  const entry = entries.find((e) => e.id === which) ?? entries[0];
  const ctx = useMemo<Ctx>(() => ({ lang, profile, person: displayName, can, recordId, search: new URLSearchParams(search), areaKey, pageKind }), [lang, profile, displayName, can, recordId, search, areaKey, pageKind]);
  const [def, setDef] = useState<{ id: string; d: Definition } | null>(null);

  useEffect(() => { const d = dialog.current; if (d && !d.open) d.showModal(); }, []);
  useEffect(() => { loadFonts().then(setFonts).catch(() => setError(p(ui, 'failed'))); }, [ui, tick]);
  // The definition, then what can be chosen, then the document. An answer that comes after another choice was made is dropped.
  useEffect(() => {
    let live = true; setMade(null); setError(null); setChoices([]); setHidden(new Set());
    void import('./definitions').then(async (m) => { const d = m.definition(entry); const list = (await d.choices?.(ctx)) ?? []; if (live) { setChoices(list); setDef({ id: entry.id, d }); } }).catch((e) => { if (live) setError(explain(e, ui)); });
    return () => { live = false; };
  }, [entry, ctx, ui, tick]);
  const chosen = useMemo(() => Object.fromEntries(choices.map((c) => [c.id, values[c.id] !== undefined && (c.kind !== 'select' || c.options?.some((o) => o.value === values[c.id])) ? values[c.id] : c.value ?? c.options?.[0]?.value ?? ''])), [choices, values]);
  const asked = JSON.stringify(chosen);
  useEffect(() => {
    if (!def || def.id !== entry.id) return;
    let live = true; setMade(null); setError(null);
    def.d.build(ctx, JSON.parse(asked) as Record<string, string>).then((d) => { if (live) setMade(d); }).catch((e) => { if (live) setError(explain(e, ui)); });
    return () => { live = false; };
  }, [def, entry, ctx, asked, ui, tick]);
  useEffect(() => {
    const el = view.current; if (!el || typeof ResizeObserver === 'undefined') return;
    const o = new ResizeObserver(() => setWide(el.clientWidth)); o.observe(el); setWide(el.clientWidth); return () => o.disconnect();
  }, []);

  const doc = useMemo<Doc | null>(() => (made ? { ...made, blocks: made.blocks.filter((b) => !b.title || !hidden.has(b.title)) } : null), [made, hidden]);
  useEffect(() => { let live = true; setReg(null); setTrouble(null); if (doc && !doc.form) void registered(doc).then((r) => { if (live) setReg(r); }); return () => { live = false; }; }, [doc]);
  const head: Letterhead = { countryEn: profile.countryNameEn, countryFr: profile.countryNameFr, organisation: profile.dataControllerName, authority: profile.healthAuthorityName, contact: profile.dataControllerContact };
  const paper = (r: Registration | null): Paper => ({ letterhead: head, demonstration: isDemonstration(), copy, landscape: page === 'auto' ? !!doc && wantsLandscape(doc) : page === 'landscape', registration: r, verifyUrl: `${window.location.origin}/verify-document` });
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const sheets = useMemo(() => (doc && fonts ? layout(doc, paper(reg), fonts.metrics) : []), [doc, fonts, reg, page, copy, profile]);
  const sections = [...new Set((made?.blocks ?? []).map((b) => b.title).filter((s): s is string => !!s))];

  const leave = useCallback(async (output: Output) => {
    if (!doc || !fonts) return;
    setBusy(output); setTrouble(null);
    try {
      const r = doc.form && (output === 'PRINT' || output === 'PDF') ? null : await register(doc, output); // an empty form holds nothing to register
      if (r) setReg(r);
      const name = `${entry.id === 'page' ? doc.kind.toLowerCase() : entry.id}${r ? `-${r.number}` : ''}-${doc.lang}`;
      if (output === 'PRINT') { setPrinting(true); await frames(); window.print(); }
      else if (output === 'PDF') { const { toPdf } = await import('./pdf'); save(await toPdf(layout(doc, paper(r), fonts.metrics), fonts, { title: doc.title, author: head.organisation || head.authority || head.countryEn, lang: doc.lang, subject: [r?.number, doc.period?.label, doc.place].filter(Boolean).join(' · ') }), `${name}.pdf`); }
      else if (output === 'CSV') save(new Blob(['\ufeff', toCsv(doc, r)], { type: 'text/csv;charset=utf-8' }), `${name}.csv`);
      else save(new Blob([JSON.stringify(toFhir(doc, r, head, window.location.origin), null, 2)], { type: 'application/fhir+json' }), `${name}.fhir.json`);
    } catch (e) { setTrouble(e instanceof Error && 'status' in e ? explain(e, ui) : p(ui, 'failed')); } finally { setBusy(null); }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [doc, fonts, entry, ui, page, copy, profile]);
  useEffect(() => {
    if (!printing) return;
    document.body.classList.add('prn-on'); const done = () => setPrinting(false); window.addEventListener('afterprint', done);
    return () => { document.body.classList.remove('prn-on'); window.removeEventListener('afterprint', done); };
  }, [printing]);

  const first = sheets[0], fit = first ? Math.min(1.35, Math.max(0.3, (wide - 48) / first.w)) : 1, scale = zoom ?? fit;
  const step = (by: number) => setZoom(Math.min(3, Math.max(0.3, Math.round((scale + by) * 20) / 20)));
  const ready = sheets.length > 0 && !busy, data = doc && !doc.noData && !doc.form && !doc.personal;
  return createPortal(<>
    <dialog ref={dialog} className="prn" aria-labelledby={`${id}t`} onClose={onClose}>
      <header className="prn-bar">
        <h2 id={`${id}t`}>{w('title')}</h2>
        <button type="button" className="btn" onClick={() => dialog.current?.close()}><X size={18} aria-hidden="true" focusable="false" />{w('close')}</button>
      </header>
      <div className="prn-body">
        <div className="prn-side">
          <div className="field"><label htmlFor={`${id}d`}>{w('document')}</label><select id={`${id}d`} value={entry.id} onChange={(e) => { setWhich(e.target.value); setValues({}); }}>{entries.map((e) => <option key={e.id} value={e.id}>{e.name[ui === 'fr' ? 1 : 0]}</option>)}</select></div>
          {choices.map((c) => (
            <div className="field" key={c.id}><label htmlFor={`${id}${c.id}`}>{c.label}</label>{c.kind === 'select'
              ? <select id={`${id}${c.id}`} value={chosen[c.id]} onChange={(e) => setValues({ ...values, [c.id]: e.target.value })}>{c.options?.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}</select>
              : <input id={`${id}${c.id}`} type={c.kind} value={chosen[c.id]} onChange={(e) => setValues({ ...values, [c.id]: e.target.value })} />}</div>))}
          <div className="prn-two">
            {entry.id !== 'page' && <div className="field"><label htmlFor={`${id}l`}>{w('language')}</label><select id={`${id}l`} value={lang} onChange={(e) => setLang(e.target.value as Lang)}><option value="en">English</option><option value="fr">Français</option></select></div>}
            <div className="field"><label htmlFor={`${id}o`}>{w('orientation')}</label><select id={`${id}o`} value={page} onChange={(e) => setPage(e.target.value as typeof page)}><option value="auto">{w('auto')}</option><option value="portrait">{w('portrait')}</option><option value="landscape">{w('landscape')}</option></select></div>
          </div>
          {sections.length > 1 && <fieldset className="prn-sections"><legend>{w('sections')}</legend>{sections.map((s) => <label key={s}><input type="checkbox" checked={!hidden.has(s)} onChange={(e) => { const n = new Set(hidden); if (e.target.checked) n.delete(s); else n.add(s); setHidden(n); }} />{s}</label>)}</fieldset>}
          <label className="prn-check"><input type="checkbox" checked={copy} onChange={(e) => setCopy(e.target.checked)} />{w('asCopy')}</label>
          <div className="prn-go">
            <button type="button" className="btn primary" disabled={!ready} onClick={() => void leave('PRINT')}><Printer size={18} aria-hidden="true" focusable="false" />{w('print')}</button>
            <button type="button" className="btn" disabled={!ready} onClick={() => void leave('PDF')}><FileText size={18} aria-hidden="true" focusable="false" />{w('pdf')}</button>
          </div>
          {data && <div className="prn-go"><h3>{w('dataTitle')}</h3>
            <button type="button" className="btn" disabled={!ready} onClick={() => void leave('CSV')}><Download size={18} aria-hidden="true" focusable="false" />{w('csv')}</button>
            {doc.aggregate && <button type="button" className="btn" disabled={!ready} onClick={() => void leave('FHIR')}><Download size={18} aria-hidden="true" focusable="false" />{w('fhir')}</button>}</div>}
          <div role="status" className="prn-say">{busy ? w('working') : reg ? w('registered', { n: reg.number }) : ''}</div>
          {trouble && <p role="alert" className="error">{trouble}</p>}
        </div>
        <div className="prn-main">
          <div className="prn-tools" role="group" aria-label={w('zoom')}>
            <span>{sheets.length === 1 ? w('onePage') : sheets.length ? w('pages', { n: String(sheets.length) }) : ''}</span>
            <button type="button" className="btn icon" aria-label={w('zoomOut')} title={w('zoomOut')} disabled={!first} onClick={() => step(-0.15)}><Minus size={18} aria-hidden="true" focusable="false" /></button>
            <output>{Math.round(scale * 100)}{ui === 'fr' ? '\u00a0' : ''}%</output>
            <button type="button" className="btn icon" aria-label={w('zoomIn')} title={w('zoomIn')} disabled={!first} onClick={() => step(0.15)}><Plus size={18} aria-hidden="true" focusable="false" /></button>
            <button type="button" className="btn small" disabled={!first} onClick={() => setZoom(null)}>{w('fit')}</button>
          </div>
          <div className="prn-view" ref={view} tabIndex={0} role="region" aria-label={w('document')} aria-busy={!first && !error}>
            {error ? <div className="prn-none"><p role="alert">{error}</p><button type="button" className="btn" onClick={() => setTick(tick + 1)}>{w('retry')}</button></div>
              : !first ? <p className="prn-none" role="status">{w('loading')}</p>
                : <ol className="prn-pages">{sheets.map((s, i) => <li key={i} style={{ width: s.w * scale, height: s.h * scale }}><SheetView sheet={s} label={w('pageLabel', { n: String(i + 1), total: String(sheets.length), title: doc?.title ?? '' })} /></li>)}</ol>}
            {doc && first && <details className="prn-text"><summary>{w('asText')}</summary><Reading doc={doc} /></details>}
          </div>
        </div>
      </div>
    </dialog>
    {printing && first && createPortal(<div className="prn-paper" aria-hidden="true"><style>{`@page{size:${first.w > first.h ? 'A4 landscape' : 'A4 portrait'};margin:0}`}</style>{sheets.map((s, i) => <div key={i} className={first.w > first.h ? 'is-wide' : undefined}><SheetView sheet={s} /></div>)}</div>, document.body)}
  </>, document.body);
}
