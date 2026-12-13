import { Link } from 'react-router-dom';
import { ArrowRight, BookOpenCheck, ClipboardCheck, Gauge, Globe, Hospital, Landmark, Languages, Lock, Plug, ScrollText, Send, ShieldCheck, Siren, Users, type LucideIcon } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { aboutText, type AboutKey } from '../aboutText';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { useSession } from '../session';
import { usePub } from '../components/PublicShell';
import { PageHero } from '../components/PageHero';
import { DnaHelix } from '../components/BioArt';
import './about.css';

const ART_ABOUT = <DnaHelix orientation="horizontal" periods={3} />;

const Tile = ({ icon: I }: { icon: LucideIcon }) => <span className="icon-tile"><I size={24} strokeWidth={1.75} aria-hidden="true" focusable="false" /></span>;
const Dot = ({ icon: I }: { icon: LucideIcon }) => <I size={20} strokeWidth={1.75} aria-hidden="true" focusable="false" />;

export function About() {
  const { lang } = useSession();
  const p = usePub();
  const a = (k: AboutKey) => aboutText(lang, k);
  usePublicTitle(a('about.title'));
  const principles: [LucideIcon, string][] = [[Lock, 'p1'], [Gauge, 'p2'], [ScrollText, 'p3'], [Languages, 'p4'], [Plug, 'p5']];
  const flow: [LucideIcon, string][] = [[Send, 'flow1'], [ClipboardCheck, 'flow2'], [Siren, 'flow3'], [Users, 'flow4']];
  return (
    <PublicShell>
      <PageHero id="about-title" title={a('about.title')} lead={a('about.lead')} art={ART_ABOUT} />

      <section className="band band-alt" aria-labelledby="about-problem">
        <div className="about-prose">
          <h2 id="about-problem">{a('about.problemTitle')}</h2>
          <p>{a('about.problemBody1')}</p>
          <p>{a('about.problemBody2')}</p>
        </div>
      </section>

      <section className="band" aria-labelledby="about-roles">
        <h2 id="about-roles">{a('about.roleTitle')}</h2>
        <div className="about-split">
          <div className="card about-card">
            <h3 className="about-card-title"><Tile icon={Hospital} />{a('about.fieldTitle')}</h3>
            <ul className="about-list">{['field1', 'field2', 'field3'].map((k) => <li key={k}><Dot icon={ShieldCheck} /><span>{a(`about.${k}` as AboutKey)}</span></li>)}</ul>
          </div>
          <div className="card about-card">
            <h3 className="about-card-title"><Tile icon={Landmark} />{a('about.ministryTitle')}</h3>
            <ul className="about-list">{['ministry1', 'ministry2', 'ministry3'].map((k) => <li key={k}><Dot icon={ShieldCheck} /><span>{a(`about.${k}` as AboutKey)}</span></li>)}</ul>
          </div>
        </div>
      </section>

      <section className="band band-alt" aria-labelledby="about-principles">
        <h2 id="about-principles">{a('about.principlesTitle')}</h2>
        <p className="muted band-intro">{a('about.principlesIntro')}</p>
        <ul className="feature-grid about-principles">
          {principles.map(([icon, k]) => <li key={k} className="card feature"><Tile icon={icon} /><h3>{a(`about.${k}Title` as AboutKey)}</h3><p className="muted">{a(`about.${k}Body` as AboutKey)}</p></li>)}
        </ul>
      </section>

      <section className="band" aria-labelledby="about-flow">
        <h2 id="about-flow">{a('about.flowTitle')}</h2>
        <ol className="steps">
          {flow.map(([icon, k], i) => (
            <li key={k} className="step"><div className="step-head"><Tile icon={icon} /><span className="step-num" aria-hidden="true">{i + 1}</span></div><h3>{a(`about.${k}Title` as AboutKey)}</h3><p className="muted">{a(`about.${k}Body` as AboutKey)}</p></li>
          ))}
        </ol>
      </section>

      <section className="band band-alt" aria-labelledby="about-status">
        <div className="about-status">
          <Tile icon={BookOpenCheck} />
          <div>
            <h2 id="about-status">{a('about.statusTitle')}</h2>
            <p>{a('about.statusBody')}</p>
            <p className="muted">{a('about.statusNote')}</p>
          </div>
        </div>
      </section>

      <section className="band" aria-labelledby="about-more">
        <h2 id="about-more">{a('about.moreTitle')}</h2>
        <ul className="about-links">
          <li><Link className="card about-link" to={PUBLIC_PATHS.monitor}><Tile icon={Globe} /><span className="about-link-text"><strong>{a('about.moreMonitor')}</strong><span className="muted">{a('about.moreMonitorBody')}</span></span><ArrowRight size={20} aria-hidden="true" focusable="false" /></Link></li>
          <li><Link className="card about-link" to={PUBLIC_PATHS.audience}><Tile icon={Users} /><span className="about-link-text"><strong>{a('about.moreWho')}</strong><span className="muted">{a('about.moreWhoBody')}</span></span><ArrowRight size={20} aria-hidden="true" focusable="false" /></Link></li>
        </ul>
      </section>

      <section className="band cta-band" aria-labelledby="about-cta">
        <div className="cta-card">
          <div><h2 id="about-cta">{a('about.ctaTitle')}</h2><p>{a('about.ctaBody')}</p></div>
          <Link className="btn primary" to={SIGN_IN_PATH}>{p('pub.signIn')} <ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
        </div>
      </section>
    </PublicShell>
  );
}
