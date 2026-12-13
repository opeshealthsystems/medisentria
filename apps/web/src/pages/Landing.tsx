import { Link } from 'react-router-dom';
import { Activity, ClipboardCheck, ClipboardList, Gauge, Globe, Hospital, Lock, Map as MapIcon, ShieldCheck, Siren, Stethoscope } from 'lucide-react';
import type { ReactNode } from 'react';
import { HeroVisual } from '../components/HeroVisual';
import { PublicShell, usePub, usePublicTitle } from '../components/PublicShell';
import { SIGN_IN_PATH } from '../routes';
import type { PubKey } from '../publicText';

const iconProps = { size: 24, strokeWidth: 1.75, 'aria-hidden': true, focusable: false } as const;

function Block({ icon, title, body }: { icon: ReactNode; title: string; body: string }) {
  return <li className="card feature reveal"><span className="feature-icon">{icon}</span><h3>{title}</h3><p className="muted">{body}</p></li>;
}

export function Landing() {
  const p = usePub();
  usePublicTitle(p('pub.heroTitle'));
  const k = (key: string) => key as PubKey;
  return (
    <PublicShell>
      <section className="hero" aria-labelledby="hero-title">
        <div className="hero-inner">
          <div className="hero-copy">
            <span className="pilot-badge">{p('pub.pilotBadge')}</span>
            <h1 id="hero-title">{p('pub.heroTitle')}</h1>
            <p className="hero-lead">{p('pub.heroBody')}</p>
            <div className="hero-actions">
              <Link className="btn hero-primary" to={SIGN_IN_PATH}>{p('pub.heroCta')}</Link>
              <a className="btn hero-secondary" href="#how">{p('pub.heroMore')}</a>
            </div>
            <p className="hero-note">{p('pub.heroNote')}</p>
          </div>
          <HeroVisual />
        </div>
      </section>

      <section className="band" aria-labelledby="do-title">
        <h2 id="do-title">{p('pub.doTitle')}</h2>
        <p className="muted band-intro">{p('pub.doIntro')}</p>
        <ul className="feature-grid">
          <Block icon={<Siren {...iconProps} />} title={p('pub.do1Title')} body={p('pub.do1Body')} />
          <Block icon={<Gauge {...iconProps} />} title={p('pub.do2Title')} body={p('pub.do2Body')} />
          <Block icon={<Activity {...iconProps} />} title={p('pub.do3Title')} body={p('pub.do3Body')} />
          <Block icon={<ClipboardCheck {...iconProps} />} title={p('pub.do4Title')} body={p('pub.do4Body')} />
        </ul>
      </section>

      <section className="band band-alt" id="how" aria-labelledby="how-title">
        <h2 id="how-title">{p('pub.howTitle')}</h2>
        <ol className="steps">
          {[1, 2, 3, 4].map((n) => (
            <li key={n} className="step reveal"><span className="step-num" aria-hidden="true">{n}</span><h3>{p(k(`pub.how${n}Title`))}</h3><p className="muted">{p(k(`pub.how${n}Body`))}</p></li>
          ))}
        </ol>
      </section>

      <section className="band" aria-labelledby="who-title">
        <h2 id="who-title">{p('pub.whoTitle')}</h2>
        <ul className="feature-grid">
          <Block icon={<Hospital {...iconProps} />} title={p('pub.who1Title')} body={p('pub.who1Body')} />
          <Block icon={<MapIcon {...iconProps} />} title={p('pub.who2Title')} body={p('pub.who2Body')} />
          <Block icon={<Stethoscope {...iconProps} />} title={p('pub.who3Title')} body={p('pub.who3Body')} />
          <Block icon={<ClipboardList {...iconProps} />} title={p('pub.who4Title')} body={p('pub.who4Body')} />
        </ul>
      </section>

      <section className="band band-alt" aria-labelledby="trust-title">
        <h2 id="trust-title">{p('pub.trustTitle')}</h2>
        <ul className="trust-list">
          {[1, 2, 3, 4].map((n) => <li key={n}>{n === 4 ? <Globe {...iconProps} /> : n === 1 ? <Lock {...iconProps} /> : <ShieldCheck {...iconProps} />}<span>{p(k(`pub.trust${n}`))}</span></li>)}
        </ul>
      </section>

      <section className="band cta-band" aria-labelledby="access-title">
        <div className="cta-card">
          <div>
            <h2 id="access-title">{p('pub.accessTitle')}</h2>
            <p>{p('pub.accessBody')}</p>
          </div>
          <Link className="btn hero-primary" to={SIGN_IN_PATH}>{p('pub.signIn')}</Link>
        </div>
      </section>
    </PublicShell>
  );
}
