import { useState } from 'react';
import { Link } from 'react-router-dom';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { useSession } from '../session';
import { PUBLIC_PATHS } from '../routes';
import { CertificatePhone, FittedPage } from '../certificates/CertificateCard';
import { HologramArt, UvPreview, UvSeal, UvSquares } from '../certificates/SecurityPaper';
import { design, DISEASES, specimen } from '../certificates/designs';
import { certText, type CertKey } from '../certificates/text';

/** Public page: every design, the ways to check one, and what protects it. Specimens only; it reads nothing from the server. */
export function VaccineCertificates() {
  const { lang } = useSession();
  const t = (k: CertKey) => certText(lang, k);
  usePublicTitle(t('c.title'));
  const [code, setCode] = useState(DISEASES[0]);
  const items = (keys: readonly string[]) => <ul className="vc-list">{keys.map((k) => <li key={k}><h3>{t(`c.${k}` as CertKey)}</h3><p>{t(`c.${k}s` as CertKey)}</p></li>)}</ul>;
  return (
    <PublicShell>
      <section className="p-container p-section--tight p-stack-6"><h1 className="p-display">{t('c.title')}</h1><p className="p-lead">{t('c.lead')}</p><div><Link className="p-btn p-btn--primary" to={PUBLIC_PATHS.verify}>{t('c.go')}</Link></div></section>
      <section className="p-container p-section--tight" aria-labelledby="vc-designs"><h2 id="vc-designs" className="p-h2">{t('c.designs')}</h2><div className="vc-grid">{DISEASES.map((d, i) => <CertificatePhone key={d} c={specimen(d, i)} lang={lang} />)}</div></section>
      <section className="p-container p-section--tight" aria-labelledby="vc-full"><h2 id="vc-full" className="p-h2">{t('c.full')}</h2><p className="p-lead">{t('c.fullSay')}</p>
        <div className="vc-pick"><label htmlFor="vc-code">{t('c.choose')}</label><select id="vc-code" value={code} onChange={(e) => setCode(e.target.value)}>{DISEASES.map((d) => <option key={d} value={d}>{lang === 'fr' ? design(d).fr : design(d).en}</option>)}</select></div>
        <FittedPage c={specimen(code, DISEASES.indexOf(code))} lang={lang} /></section>
      <section className="p-surface-bone p-section--tight" aria-labelledby="vc-ways"><div className="p-container"><h2 id="vc-ways" className="p-h2">{t('c.ways')}</h2>{items(['w1', 'w2', 'w3', 'w4'])}</div></section>
      <section className="p-container p-section--tight" aria-labelledby="vc-layers"><h2 id="vc-layers" className="p-h2">{t('c.layers')}</h2>{items(['l1', 'l2', 'l3', 'l4', 'l5', 'l6'])}</section>
      <section className="p-container p-section--tight" aria-labelledby="vc-paper"><h2 id="vc-paper" className="p-h2">{t('c.paper')}</h2><p className="p-lead">{t('c.paperSay')}</p>
        <div className="vc-uvpage"><UvPreview code={code} lang={lang} /><h3 className="p-h3">{t('c.uv')}{lang === 'fr' ? ' : ' : ': '}{lang === 'fr' ? design(code).fr : design(code).en}</h3><p>{t('c.uvSay')}</p></div>
        <h3 className="p-h3">{t('c.uvSeals')}</h3><p>{t('c.uvSealsSay')}</p>
        <ul className="vc-uv">{DISEASES.map((d, i) => <li key={d}><div className="cert-night"><UvSeal code={d} lang={lang} number={specimen(d, i).number} /></div><UvSquares code={d} lang={lang} /><p>{lang === 'fr' ? design(d).fr : design(d).en}</p></li>)}</ul>
        <div className="vc-holo"><HologramArt /><h3 className="p-h3">{t('c.holo')}</h3><p>{t('c.holoSay')}</p></div></section>
    </PublicShell>
  );
}
