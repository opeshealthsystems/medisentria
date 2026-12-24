import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { PageHero, RingLines } from '../components/PageHero';
import { ContactBand, FaqSection, NumberedSteps, RuledList, useBi } from '../components/PublicSections';
import { SignInLink } from '../components/SignInLink';
import { CONTROLS, COUNTRIES as C, PROBLEMS, RECEIVES, STEPS } from '../content/countries';
import { LICENCES } from '../content/licensing';
import { PUBLIC_PATHS } from '../routes';

const Arrow = () => <ArrowRight size={18} aria-hidden="true" focusable="false" />;

/** For governments and organisations that want to launch their own national platform. */
export function ForCountries() {
  const x = useBi();
  usePublicTitle(x(C.title));
  return (
    <PublicShell>
      <PageHero id="fc-title" title={x(C.title)} lead={x(C.lead)} art={<RingLines />} caption={x(C.figure)}>
        <div className="mk-actions">
          <a className="p-btn p-btn--primary p-on-ink" href="#contact">{x(C.talk)}<Arrow /></a>
          <SignInLink className="p-btn p-btn--ghost p-on-ink">{x(C.signIn)}</SignInLink>
        </div>
      </PageHero>

      <section className="p-surface-paper p-section" aria-labelledby="fc-problem">
        <div className="p-container p-grid-12">
          <div className="mk-stack p-col-4-lg"><h2 id="fc-problem" className="p-h2">{x(C.problemTitle)}</h2><p>{x(C.problemLead)}</p></div>
          <div className="p-col-8-lg"><RuledList items={PROBLEMS} /></div>
        </div>
      </section>

      <section className="p-surface-bone p-section" aria-labelledby="fc-get">
        <div className="p-container">
          <div className="mk-head"><h2 id="fc-get" className="p-h2">{x(C.getTitle)}</h2><p className="p-lead">{x(C.getLead)}</p></div>
          <ul className="mk-diseases mk-four">
            {RECEIVES.map((r) => <li key={r.name.en}><h3 className="p-h3">{x(r.name)}</h3><p>{x(r.body)}</p></li>)}
          </ul>
          <div className="mk-links">
            <Link className="p-link" to={PUBLIC_PATHS.platform}>{x(C.seePlatform)}<Arrow /></Link>
            <Link className="p-link" to={PUBLIC_PATHS.monitor}>{x(C.seeDiseases)}<Arrow /></Link>
          </div>
        </div>
      </section>

      <section className="p-surface-paper p-section" aria-labelledby="fc-steps">
        <div className="p-container">
          <div className="mk-head"><h2 id="fc-steps" className="p-h2">{x(C.stepsTitle)}</h2><p className="p-lead">{x(C.stepsLead)}</p></div>
          <NumberedSteps items={STEPS} columns={3} />
          <div className="mk-notice mk-gap"><h3 className="p-h3">{x(C.gateTitle)}</h3><p>{x(C.gate)}</p></div>
        </div>
      </section>

      <section className="p-surface-bone p-section" aria-labelledby="fc-control">
        <div className="p-container p-grid-12">
          <div className="mk-stack p-col-4-lg"><h2 id="fc-control" className="p-h2">{x(C.controlTitle)}</h2><p>{x(C.controlLead)}</p></div>
          <div className="p-col-8-lg"><RuledList items={CONTROLS} /></div>
        </div>
      </section>

      <section className="p-surface-paper p-section" aria-labelledby="fc-licence">
        <div className="p-container p-grid-12">
          <div className="mk-stack p-col-4-lg">
            <h2 id="fc-licence" className="p-h2">{x(C.licenceTitle)}</h2><p>{x(C.licenceLead)}</p>
            <Link className="p-link" to={PUBLIC_PATHS.licensing}>{x(C.seeLicences)}<Arrow /></Link>
          </div>
          <div className="p-col-8-lg"><RuledList items={LICENCES.map((l) => ({ name: l.name, body: l.suits }))} /></div>
        </div>
      </section>

      <FaqSection path="/for-countries" surface="bone" />
      <ContactBand />
    </PublicShell>
  );
}
