import { Link } from 'react-router-dom';
import { Activity, ArrowRight, BellRing, ClipboardCheck, FlaskConical, Gauge, Handshake, Hospital, Info, Landmark, Languages, Lock, Map as MapIcon, Send, ScrollText, ShieldCheck, Siren, Stethoscope, UserCheck } from 'lucide-react';
import type { ReactElement } from 'react';
import { DnaHelix, PathogenField } from '../components/BioArt';
import { HeroCarousel } from '../components/HeroCarousel';
import { PublicShell, usePub, usePublicTitle } from '../components/PublicShell';
import { SIGN_IN_PATH } from '../routes';
import type { PubKey } from '../publicText';

type IconType = typeof Activity;
const Tile = ({ icon: I }: { icon: IconType }) => <span className="icon-tile"><I size={24} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span>;

const DO: [IconType, string][] = [[Siren, '1'], [Gauge, '2'], [Activity, '3'], [ClipboardCheck, '4']];
const HOW: IconType[] = [Send, ShieldCheck, BellRing, Handshake];
const WHO: IconType[] = [Hospital, MapIcon, Stethoscope, Landmark];
const TRUST: IconType[] = [Lock, UserCheck, ScrollText, Languages];

export function Landing(): ReactElement {
  const p = usePub();
  usePublicTitle(p('pub.heroTitle'));
  const k = (key: string) => key as PubKey;
  return (
    <PublicShell>
      <section className="hero" aria-labelledby="hero-title">
        <div className="hero-dna-strip bio-dark" aria-hidden="true"><DnaHelix orientation="horizontal" periods={22} size={32} /></div>
        <div className="hero-inner">
          <div className="hero-dna bio-dark" aria-hidden="true"><DnaHelix periods={8} size="100%" /></div>
          <div className="hero-copy">
            <span className="pilot-badge"><FlaskConical size={16} aria-hidden="true" focusable="false" />{p('pub.pilotBadge')}</span>
            <h1 id="hero-title">{p('pub.heroTitle')}</h1>
            <p className="hero-lead">{p('pub.heroBody')}</p>
            <div className="hero-actions">
              <Link className="btn hero-primary" to={SIGN_IN_PATH}>{p('pub.heroCta')}<ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
              <a className="btn hero-secondary" href="#how">{p('pub.heroMore')}</a>
            </div>
            <p className="hero-note"><Info size={16} aria-hidden="true" focusable="false" /><span>{p('pub.heroNote')}</span></p>
          </div>
          <div className="hero-stage"><div className="hero-field bio-dark" aria-hidden="true"><PathogenField layout="band" /></div><HeroCarousel /></div>
        </div>
      </section>

      <section className="band" aria-labelledby="do-title">
        <h2 id="do-title">{p('pub.doTitle')}</h2>
        <p className="muted band-intro">{p('pub.doIntro')}</p>
        <ul className="feature-grid">
          {DO.map(([I, n]) => <li key={n} className="feature"><Tile icon={I} /><h3>{p(k(`pub.do${n}Title`))}</h3><p className="muted">{p(k(`pub.do${n}Body`))}</p></li>)}
        </ul>
      </section>

      <section className="band band-alt" id="how" aria-labelledby="how-title">
        <h2 id="how-title">{p('pub.howTitle')}</h2>
        <ol className="steps">
          {HOW.map((I, i) => (
            <li key={i} className="step"><div className="step-head"><Tile icon={I} /><span className="step-num" aria-hidden="true">{i + 1}</span></div><h3>{p(k(`pub.how${i + 1}Title`))}</h3><p className="muted">{p(k(`pub.how${i + 1}Body`))}</p></li>
          ))}
        </ol>
      </section>

      <section className="band" aria-labelledby="who-title">
        <h2 id="who-title">{p('pub.whoTitle')}</h2>
        <ul className="feature-grid">
          {WHO.map((I, i) => <li key={i} className="feature"><Tile icon={I} /><h3>{p(k(`pub.who${i + 1}Title`))}</h3><p className="muted">{p(k(`pub.who${i + 1}Body`))}</p></li>)}
        </ul>
      </section>

      <section className="band band-alt" aria-labelledby="trust-title">
        <h2 id="trust-title">{p('pub.trustTitle')}</h2>
        <ul className="trust-list">
          {TRUST.map((I, i) => <li key={i}><Tile icon={I} /><span>{p(k(`pub.trust${i + 1}`))}</span></li>)}
        </ul>
      </section>

      <section className="band cta-band" aria-labelledby="access-title">
        <div className="cta-card">
          <div>
            <h2 id="access-title">{p('pub.accessTitle')}</h2>
            <p>{p('pub.accessBody')}</p>
          </div>
          <Link className="btn hero-primary" to={SIGN_IN_PATH}>{p('pub.signIn')}<ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
        </div>
      </section>
    </PublicShell>
  );
}
