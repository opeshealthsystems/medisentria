import { useMemo, type ReactElement } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import '../home.css';
import { FigEarly, FigPicture, FigProgrammes, FigRecords } from '../components/HomeFigures';
import { HeroCarousel } from '../components/HeroCarousel';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { AUDIENCE_GROUP_IDS, audienceRoleCount } from '../audience';
import { landingDictionaries, useLanding, type LandingKey } from '../landingText';
import { SignInLink } from '../components/SignInLink';
import { AREAS, PUBLIC_PATHS } from '../routes';
import { getConfig } from '../runtimeConfig';
import { useSession } from '../session';

const ACCESS_PATH = (PUBLIC_PATHS as Record<string, string>).access ?? '/request-access';
const FIGURES = [FigEarly, FigPicture, FigProgrammes, FigRecords] as const;

/** Counts shown in the hero are computed from the same lists the rest of the app uses, so they cannot drift. */
function useCounts() {
  return useMemo(() => {
    const listed = AREAS.filter((a) => a.group !== 'overview' && a.key !== 'account');
    return { areas: listed.length, groups: new Set(listed.map((a) => a.group)).size, roles: audienceRoleCount(), audienceGroups: AUDIENCE_GROUP_IDS.length, langs: Object.keys(landingDictionaries).length };
  }, []);
}

export function Landing(): ReactElement {
  const l = useLanding();
  const { lang } = useSession();
  const counts = useCounts();
  const demo = getConfig().demoUrl !== '';
  const n = (v: number) => v.toLocaleString(lang);
  usePublicTitle(`${l('hero.titleA')}${l('hero.titleEm')}${l('hero.titleB')}`);
  const k = (key: string) => key as LandingKey;

  return (
    <PublicShell>
      <div className="hm">
        <section className="hm-hero p-surface-ink" aria-labelledby="hm-title">
          <div className="p-container">
            <div className="hm-hero-grid">
              <div className="hm-copy">
                <p className="p-kicker">{l('hero.eyebrow')}</p>
                <h1 id="hm-title" className="p-display">{l('hero.titleA')}<em>{l('hero.titleEm')}</em>{l('hero.titleB')}</h1>
                <p className="p-lead p-muted">{l('hero.lead')}</p>
                <div className="hm-actions">
                  <SignInLink className="p-btn p-btn--primary p-on-ink" arrow>{l('hero.cta')}</SignInLink>
                  <a className="p-btn p-btn--ghost p-on-ink" href="#how">{l('hero.more')}</a>
                </div>
                <p className="hm-note p-small p-muted">{l(demo ? 'hero.noteDemo' : 'hero.note')}</p>
              </div>
              <HeroCarousel />
            </div>
            <dl className="hm-stats">
              {([['stat.areas', counts.areas], ['stat.groups', counts.groups], ['stat.roles', counts.roles], ['stat.langs', counts.langs]] as const).map(([label, value]) => (
                <div key={label}><dt>{l(label)}</dt><dd>{n(value)}</dd></div>
              ))}
            </dl>
          </div>
        </section>

        <section className="hm-sec p-section" id="what" aria-labelledby="what-title">
          <div className="p-container">
            <div className="hm-head"><p className="p-kicker">{l('do.eyebrow')}</p><h2 id="what-title" className="p-h2">{l('do.title')}</h2></div>
            <ol className="hm-figs">
              {FIGURES.map((Fig, i) => (
                <li key={i}>
                  <figure className="hm-fig">
                    <div className="hm-figbox"><Fig /></div>
                    <figcaption>
                      <span className="p-caption hm-fignum">Fig. {String(i + 1).padStart(2, '0')}</span>
                      <h3 className="p-h3">{l(k(`do.f${i + 1}t`))}</h3>
                      <p>{l(k(`do.f${i + 1}d`))}</p>
                    </figcaption>
                  </figure>
                </li>
              ))}
            </ol>
            <Link className="p-link hm-link" to={PUBLIC_PATHS.monitor}>{l('do.more')}<ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
          </div>
        </section>

        <section className="hm-sec hm-sec-alt p-section p-surface-bone" id="how" aria-labelledby="how-title">
          <div className="p-container">
            <div className="hm-head"><p className="p-kicker">{l('how.eyebrow')}</p><h2 id="how-title" className="p-h2">{l('how.title')}</h2></div>
            <ol className="hm-flow">
              {[1, 2, 3, 4].map((i) => (
                <li key={i}>
                  <span className="hm-fn" aria-hidden="true">{i}</span>
                  <div><h3 className="p-h3">{l(k(`how.s${i}t`))}</h3><p>{l(k(`how.s${i}d`))}</p></div>
                </li>
              ))}
            </ol>
          </div>
        </section>

        <section className="hm-sec p-section" aria-labelledby="who-title">
          <div className="p-container hm-who">
            <div>
              <p className="p-kicker">{l('who.eyebrow')}</p>
              <h2 id="who-title" className="p-h2">{l('who.title')}</h2>
              <p className="hm-who-lead p-lead p-muted">{l('who.lead')}</p>
              <p className="hm-count">{l('who.count', { roles: n(counts.roles), groups: n(counts.audienceGroups) })}</p>
              <Link className="p-link hm-link" to={PUBLIC_PATHS.audience}>{l('who.link')}<ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
            </div>
            <ol className="hm-roles">
              {[1, 2, 3, 4].map((i) => <li key={i}><span aria-hidden="true">{String(i).padStart(2, '0')}</span>{l(k(`who.i${i}`))}</li>)}
            </ol>
          </div>
        </section>

        <section className="hm-cta p-surface-ink p-section" aria-labelledby="cta-title">
          <div className="p-container hm-cta-grid">
            <div><h2 id="cta-title" className="p-h2">{l(demo ? 'cta.titleDemo' : 'cta.title')}</h2><p className="p-lead p-muted">{l(demo ? 'cta.bodyDemo' : 'cta.body')}</p></div>
            <div className="hm-actions">
              <SignInLink className="p-btn p-btn--primary p-on-ink" arrow>{l('cta.signin')}</SignInLink>
              <Link className="p-btn p-btn--ghost p-on-ink" to={ACCESS_PATH}>{l('cta.request')}</Link>
            </div>
          </div>
        </section>
      </div>
    </PublicShell>
  );
}
