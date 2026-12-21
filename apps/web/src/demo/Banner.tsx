import { useEffect, useRef, useState } from 'react';
import { getToken, setToken } from '../api';
import { PERSONAS, demoToken, personaOfToken } from './personas';
import { demoMode } from './engine';
import './demo.css';

const TEXT = {
  en: { msg: 'Demo data: synthetic, nothing is saved', who: 'Viewing as', view: 'Data', on: 'Full', empty: 'Empty', error: 'Error', none: 'Choose a person', aria: 'Demonstration notice' },
  fr: { msg: 'Données de démonstration : synthétiques, rien n’est enregistré', who: 'Vue en tant que', view: 'Données', on: 'Complètes', empty: 'Vides', error: 'Erreur', none: 'Choisir une personne', aria: 'Avis de démonstration' },
};
const readLang = (): 'en' | 'fr' => (document.documentElement.lang === 'fr' ? 'fr' : 'en');

/** Always-visible notice for demo builds, with the person switcher and the empty / error views. */
export function DemoBanner() {
  const [lang, setLang] = useState(readLang);
  const ref = useRef<HTMLDivElement>(null);
  const x = TEXT[lang];
  const token = getToken();
  const current = token ? personaOfToken(token).id : '';
  const mode = demoMode();
  useEffect(() => {
    const mo = new MutationObserver(() => setLang(readLang()));
    mo.observe(document.documentElement, { attributes: true, attributeFilter: ['lang'] });
    return () => mo.disconnect();
  }, []);
  useEffect(() => {
    const el = ref.current; if (!el) return;
    const fit = () => document.body.style.setProperty('--demo-banner-h', `${el.offsetHeight}px`);
    fit(); const ro = new ResizeObserver(fit); ro.observe(el);
    return () => ro.disconnect();
  }, []);
  const view = (m: string) => { const u = new URL(window.location.href); u.searchParams.set('demo', m); window.location.assign(u.toString()); };
  return (
    <div className="demo-banner" role="region" aria-label={x.aria} ref={ref}>
      <strong className="demo-banner-msg">{x.msg}</strong>
      <label className="demo-banner-field">
        <span>{x.who}</span>
        <select value={current} onChange={(e) => { const p = PERSONAS.find((q) => q.id === e.target.value); if (p) { setToken(demoToken(p)); window.location.reload(); } }}>
          {!current && <option value="">{x.none}</option>}
          {PERSONAS.map((p) => <option key={p.id} value={p.id}>{lang === 'fr' ? p.fr : p.en}</option>)}
        </select>
      </label>
      <label className="demo-banner-field">
        <span>{x.view}</span>
        <select value={mode} onChange={(e) => view(e.target.value)}>
          <option value="on">{x.on}</option><option value="empty">{x.empty}</option><option value="error">{x.error}</option>
        </select>
      </label>
    </div>
  );
}
