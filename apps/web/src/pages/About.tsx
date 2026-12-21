import { Link } from 'react-router-dom';
import { ArrowRight, ArrowUpRight } from 'lucide-react';
import { PublicShell, usePublicTitle, usePub } from '../components/PublicShell';
import { PageHero, HelixLines } from '../components/PageHero';
import { aboutText, type AboutKey } from '../aboutText';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { useSession } from '../session';
import './about.css';

const n2 = (n: number) => String(n).padStart(2, '0');
const PRINCIPLES = ['p1', 'p2', 'p3', 'p4', 'p5'] as const;
const FLOW = ['flow1', 'flow2', 'flow3', 'flow4'] as const;

export function About() {
  const { lang } = useSession();
  const p = usePub();
  const a = (k: AboutKey) => aboutText(lang, k);
  usePublicTitle(a('about.title'));
  return (
    <PublicShell>
      <PageHero id="about-title" title={a('about.title')} lead={a('about.lead')} art={<HelixLines />} caption={a('about.figCaption')} />

      <section className="p-section p-container about-block" aria-labelledby="about-problem">
        <div className="p-grid-12">
          <div className="p-col-4-lg"><p className="about-num p-num" aria-hidden="true">01</p><h2 id="about-problem" className="p-h2">{a('about.problemTitle')}</h2></div>
          <div className="p-col-8-lg about-prose p-stack-4"><p className="p-lead">{a('about.problemBody1')}</p><p className="p-body">{a('about.problemBody2')}</p></div>
        </div>
      </section>

      <section className="p-surface-bone" aria-labelledby="about-roles">
        <div className="p-section p-container about-block">
          <div className="p-grid-12">
            <div className="p-col-4-lg"><p className="about-num p-num" aria-hidden="true">02</p><h2 id="about-roles" className="p-h2">{a('about.roleTitle')}</h2></div>
            <div className="p-col-8-lg about-levels">
              {(['field', 'ministry'] as const).map((g) => (
                <div key={g} className="about-level">
                  <h3 className="p-h3">{a(`about.${g}Title` as AboutKey)}</h3>
                  <ul className="about-lines">{[1, 2, 3].map((i) => <li key={i}>{a(`about.${g}${i}` as AboutKey)}</li>)}</ul>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>

      <section className="p-section p-container about-block" aria-labelledby="about-principles">
        <div className="p-grid-12">
          <div className="p-col-4-lg"><p className="about-num p-num" aria-hidden="true">03</p><h2 id="about-principles" className="p-h2">{a('about.principlesTitle')}</h2><p className="p-muted about-intro">{a('about.principlesIntro')}</p></div>
          <ol className="p-col-8-lg about-rows">
            {PRINCIPLES.map((k, i) => (
              <li key={k} className="about-row">
                <span className="about-row-num p-num" aria-hidden="true">{n2(i + 1)}</span>
                <h3 className="p-h3">{a(`about.${k}Title` as AboutKey)}</h3>
                <p className="p-muted">{a(`about.${k}Body` as AboutKey)}</p>
              </li>
            ))}
          </ol>
        </div>
      </section>

      <section className="p-surface-ink" aria-labelledby="about-flow">
        <div className="p-section p-container">
          <p className="about-num p-num" aria-hidden="true">04</p>
          <h2 id="about-flow" className="p-h2">{a('about.flowTitle')}</h2>
          <ol className="about-flow">
            {FLOW.map((k, i) => (
              <li key={k} className="about-step">
                <span className="about-step-mark p-num" aria-hidden="true">{n2(i + 1)}</span>
                <h3 className="p-h3">{a(`about.${k}Title` as AboutKey)}</h3>
                <p className="p-muted">{a(`about.${k}Body` as AboutKey)}</p>
              </li>
            ))}
          </ol>
        </div>
      </section>

      <section className="p-section p-container about-block" aria-labelledby="about-status">
        <div className="p-grid-12">
          <div className="p-col-4-lg"><p className="about-num p-num" aria-hidden="true">05</p><h2 id="about-status" className="p-h2">{a('about.statusTitle')}</h2></div>
          <div className="p-col-8-lg about-status p-stack-4"><p className="p-lead">{a('about.statusBody')}</p><p className="p-muted">{a('about.statusNote')}</p></div>
        </div>
      </section>

      <section className="p-surface-bone" aria-labelledby="about-more">
        <div className="p-section p-container about-block">
          <h2 id="about-more" className="p-h2">{a('about.moreTitle')}</h2>
          <ul className="about-links">
            <li><Link className="about-link" to={PUBLIC_PATHS.monitor}><span><strong className="p-h3">{a('about.moreMonitor')}</strong><span className="p-muted">{a('about.moreMonitorBody')}</span></span><ArrowUpRight size={24} strokeWidth={1.5} aria-hidden="true" focusable="false" /></Link></li>
            <li><Link className="about-link" to={PUBLIC_PATHS.audience}><span><strong className="p-h3">{a('about.moreWho')}</strong><span className="p-muted">{a('about.moreWhoBody')}</span></span><ArrowUpRight size={24} strokeWidth={1.5} aria-hidden="true" focusable="false" /></Link></li>
          </ul>
        </div>
      </section>

      <section className="p-surface-ink" aria-labelledby="about-cta">
        <div className="p-section p-container about-cta">
          <div><h2 id="about-cta" className="p-h2">{a('about.ctaTitle')}</h2><p className="p-muted about-cta-body">{a('about.ctaBody')}</p></div>
          <Link className="p-btn p-btn--primary p-on-ink" to={SIGN_IN_PATH}>{p('pub.signIn')} <ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
        </div>
      </section>
    </PublicShell>
  );
}
