import { useEffect, useMemo, type ReactElement } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ArrowRight, Download } from 'lucide-react';
import '../home.css';
import appIcon from '../assets/landing/app-icon.svg';
import { FigEarly, FigPhone, FigPicture, FigProgrammes, FigRecords } from '../components/HomeFigures';
import { HeroCarousel } from '../components/HeroCarousel';
import { LandingScreens } from '../components/LandingScreens';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { AUDIENCE_GROUP_IDS, audienceRoleCount } from '../audience';
import { ENQUIRY_URL } from '../content/contact';
import { DISEASE_GROUPS } from '../content/diseases';
import type { Key } from '../i18n';
import { landingDictionaries, MOBILE_APP, useLanding, type LandingKey } from '../landingText';
import { monitorText, type MonitorKey } from '../monitorText';
import { SignInLink } from '../components/SignInLink';
import { AREAS, GROUP_ORDER, PUBLIC_PATHS, type AreaKey } from '../routes';
import { getConfig } from '../runtimeConfig';
import { useSession } from '../session';
import { loc } from '../format';

const FIGURES = [FigEarly, FigPicture, FigProgrammes, FigRecords] as const;
const PROGRAMMES: readonly AreaKey[] = ['programmesMalaria', 'programmesHiv', 'programmesTuberculosis', 'programmesImmunisation', 'programmesMaternal', 'programmesChildHealth', 'programmesNcd', 'programmesNtd'];
const EPIDEMIC = DISEASE_GROUPS.find((g) => g.id === 'epidemic')?.items ?? [];
const DOORS = [['l1', PUBLIC_PATHS.countries], ['l2', PUBLIC_PATHS.licensing], ['l3', PUBLIC_PATHS.platform]] as const;
const LISTED = AREAS.filter((a) => a.group !== 'overview' && a.key !== 'account');
const GROUPS = GROUP_ORDER.map((id) => ({ id, count: LISTED.filter((a) => a.group === id).length })).filter((g) => g.count > 0);
const Arrow = () => <ArrowRight size={18} aria-hidden="true" focusable="false" />;

/** Counts shown in the hero are computed from the same lists the rest of the app uses, so they cannot drift. */
function useCounts() {
  return useMemo(() => {
    return { areas: LISTED.length, groups: GROUPS.length, roles: audienceRoleCount(), audienceGroups: AUDIENCE_GROUP_IDS.length, langs: Object.keys(landingDictionaries).length };
  }, []);
}

export function Landing(): ReactElement {
  const l = useLanding();
  const { lang, t } = useSession();
  const counts = useCounts();
  const demo = getConfig().demoUrl !== '';
  const n = (v: number) => v.toLocaleString(loc(lang));
  usePublicTitle(`${l('hero.titleA')}${l('hero.titleEm')}${l('hero.titleB')}`);
  const k = (key: string) => key as LandingKey;
  const { hash } = useLocation();
  // The sections do not exist yet when the browser looks for the address's #section, so go there once they do.
  useEffect(() => { if (hash) document.getElementById(hash.slice(1))?.scrollIntoView(); }, [hash]);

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
                  <Link className="p-btn p-btn--ghost p-on-ink" to={PUBLIC_PATHS.countries}>{l('hero.more')}</Link>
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
            <Link className="p-link hm-link" to={PUBLIC_PATHS.monitor}>{l('do.more')}<Arrow /></Link>
          </div>
        </section>

        <LandingScreens />

        <section className="hm-sec p-section" id="how" aria-labelledby="how-title">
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

        <section className="hm-cov p-section p-surface-ink" id="covers" aria-labelledby="cov-title">
          <div className="p-container">
            <div className="hm-head"><p className="p-kicker">{l('cov.eyebrow')}</p><h2 id="cov-title" className="p-h2">{l('cov.title')}</h2><p className="p-lead p-muted">{l('cov.lead')}</p></div>
            <div className="hm-cov-grid">
              <div>
                <h3 className="hm-label">{l('cov.programmes')}</h3>
                <ul className="hm-names">{PROGRAMMES.map((key) => <li key={key}>{t(`nav.${key}` as Key)}</li>)}</ul>
              </div>
              <div>
                <h3 className="hm-label">{l('cov.epidemic')}</h3>
                <ul className="hm-run">{EPIDEMIC.map((d) => <li key={d.en}>{d[lang]}</li>)}</ul>
                <p className="hm-cov-note p-muted">{l('cov.epidemicNote')}</p>
                <p className="hm-cov-note p-muted">{l('cov.demo')}</p>
              </div>
            </div>
            <h3 className="hm-label hm-index-title">{l('cov.index')}</h3>
            <ul className="hm-index">
              {GROUPS.map(({ id, count }) => (
                <li key={id}><h4>{t(`group.${id}` as Key)}</h4><span className="hm-index-n p-num" aria-hidden="true">{n(count)}</span><p>{monitorText(lang, `mon.g.${id}` as MonitorKey)}</p></li>
              ))}
            </ul>
            <Link className="p-link hm-link" to={PUBLIC_PATHS.monitor}>{l('cov.more')}<Arrow /></Link>
          </div>
        </section>

        <section className="hm-sec p-section" aria-labelledby="who-title">
          <div className="p-container hm-who">
            <div>
              <p className="p-kicker">{l('who.eyebrow')}</p>
              <h2 id="who-title" className="p-h2">{l('who.title')}</h2>
              <p className="hm-who-lead p-lead p-muted">{l('who.lead')}</p>
              <p className="hm-count">{l('who.count', { roles: n(counts.roles), groups: n(counts.audienceGroups) })}</p>
              <Link className="p-link hm-link" to={PUBLIC_PATHS.audience}>{l('who.link')}<Arrow /></Link>
            </div>
            <ol className="hm-roles">
              {[1, 2, 3, 4].map((i) => <li key={i}><span aria-hidden="true">{String(i).padStart(2, '0')}</span>{l(k(`who.i${i}`))}</li>)}
            </ol>
          </div>
        </section>

        <section className="hm-cty p-section p-surface-bone hm-sec-alt" id="countries" aria-labelledby="cty-title">
          <div className="p-container hm-who">
            <div>
              <p className="p-kicker">{l('cty.eyebrow')}</p>
              <h2 id="cty-title" className="p-h2">{l('cty.title')}</h2>
              <p className="p-lead p-muted">{l('cty.lead')}</p>
              <div className="hm-status"><h3>{l('cty.statusT')}</h3><p>{l('cty.status')}</p></div>
            </div>
            <ul className="hm-doors">
              {DOORS.map(([key, to]) => (
                <li key={key}>
                  <Link to={to}><span className="p-h3">{l(`cty.${key}t`)}</span><span className="hm-door-d">{l(`cty.${key}d`)}</span><ArrowRight size={24} aria-hidden="true" focusable="false" /></Link>
                </li>
              ))}
            </ul>
          </div>
        </section>

        {/* The app opens the demonstration, and its file is only on the website that presents the platform. */}
        {demo && <section className="hm-app p-section" id="mobile-app" aria-labelledby="app-title">
          <div className="p-container hm-app-grid">
            <div className="hm-app-copy">
              <p className="p-kicker">{l('app.eyebrow')}</p>
              <h2 id="app-title" className="p-h2">{l('app.title')}</h2>
              <p className="p-lead p-muted">{l('app.lead')}</p>
              <dl className="hm-app-points">
                {([1, 2, 3, 4] as const).map((i) => <div key={i}><dt>{l(`app.f${i}t`)}</dt><dd>{l(`app.f${i}d`)}</dd></div>)}
              </dl>
            </div>
            <div className="hm-app-card">
              <div className="hm-figbox"><FigPhone /></div>
              <div className="hm-app-get">
                <img src={appIcon} width={72} height={72} alt="" loading="lazy" decoding="async" />
                <p className="hm-app-meta">{l('app.meta', { version: MOBILE_APP.version })}{MOBILE_APP.sizeMb !== null && ` · ${l('app.size', { size: n(MOBILE_APP.sizeMb) })}`}</p>
              </div>
              <a className="p-btn p-btn--primary hm-app-btn" href={MOBILE_APP.href} download><Download size={18} aria-hidden="true" focusable="false" />{l('app.get')}</a>
              <p className="p-small p-muted">{l('app.note')}</p>
              <p className="p-small p-muted">{l('app.iphone')}</p>
              <a className="p-link hm-app-notices" href={MOBILE_APP.notices}>{l('app.notices')}</a>
            </div>
          </div>
        </section>}

        <section className="hm-cta p-surface-ink p-section" aria-labelledby="cta-title">
          <div className="p-container">
            <p className="p-kicker">{l('cta.kicker')}</p>
            <h2 id="cta-title" className="hm-cta-title">{l(demo ? 'cta.titleTalk' : 'cta.title')}</h2>
            {demo
              ? <ol className="hm-next">{([1, 2, 3] as const).map((i) => <li key={i}><h3 className="p-h3">{l(`cta.s${i}t`)}</h3><p className="p-muted">{l(`cta.s${i}d`)}</p></li>)}</ol>
              : <p className="p-lead p-muted">{l('cta.body')}</p>}
            <div className="hm-actions">
              <SignInLink className="p-btn p-btn--primary p-on-ink" arrow>{l('cta.signin')}</SignInLink>
              <a className="p-btn p-btn--ghost p-on-ink" href={ENQUIRY_URL[lang]}>{l('cta.contact')}</a>
            </div>
            <p className="hm-note p-small p-muted">{l('cta.contactNote')}</p>
            <Link className="p-link hm-link" to={PUBLIC_PATHS.access}>{l('cta.staff')}<Arrow /></Link>
          </div>
        </section>
      </div>
    </PublicShell>
  );
}
