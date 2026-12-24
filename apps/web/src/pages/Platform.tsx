import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { PageHero, RingLines } from '../components/PageHero';
import { ContactBand, FaqSection, useBi } from '../components/PublicSections';
import type { Bi } from '../content/bi';
import { BUILT, COUNTRY_SETS, FEATURE_GROUPS, NOT_YET, PLATFORM as P } from '../content/platform';

/** Every feature, grouped by area, with what is not available stated as plainly as what is. */
export function Platform() {
  const x = useBi();
  usePublicTitle(x(P.title));
  const list = (items: Bi[]) => <ul className="mk-list">{items.map((i) => <li key={i.en}>{x(i)}</li>)}</ul>;
  return (
    <PublicShell>
      <PageHero id="pf-title" title={x(P.title)} lead={x(P.lead)} art={<RingLines />} caption={x(P.figure)} />

      <section className="p-surface-paper p-section" aria-labelledby="pf-features">
        <div className="p-container">
          <div className="mk-head"><h2 id="pf-features" className="p-h2">{x(P.listTitle)}</h2><p className="p-lead">{x(P.listLead)}</p></div>
          <nav className="mk-jump" aria-label={x(P.jump)}>
            <ul>{FEATURE_GROUPS.map((g) => <li key={g.id}><a href={`#${g.id}`}>{x(g.name)}</a></li>)}</ul>
          </nav>
          <div className="mk-areas">
            {FEATURE_GROUPS.map((g) => (
              <section key={g.id} id={g.id} className="mk-area" aria-labelledby={`pf-${g.id}`}>
                <div><h3 id={`pf-${g.id}`} className="p-h3">{x(g.name)}</h3><p className="p-muted">{x(g.lead)}</p></div>
                {list(g.features)}
              </section>
            ))}
          </div>
        </div>
      </section>

      <section className="p-surface-bone p-section" aria-labelledby="pf-split">
        <div className="p-container">
          <div className="mk-head"><h2 id="pf-split" className="p-h2">{x(P.splitTitle)}</h2><p className="p-lead">{x(P.splitLead)}</p></div>
          <div className="p-grid-12 mk-gap">
            <div className="mk-block p-col-6-md"><h3 className="p-h3">{x(P.builtTitle)}</h3>{list(BUILT)}</div>
            <div className="mk-block p-col-6-md"><h3 className="p-h3">{x(P.setTitle)}</h3>{list(COUNTRY_SETS)}</div>
          </div>
        </div>
      </section>

      <section className="p-surface-paper p-section" aria-labelledby="pf-not">
        <div className="p-container p-grid-12">
          <div className="mk-stack p-col-4-lg"><h2 id="pf-not" className="p-h2">{x(P.notTitle)}</h2><p>{x(P.notLead)}</p></div>
          <div className="p-col-8-lg">{list(NOT_YET)}</div>
        </div>
      </section>

      <FaqSection path="/platform" surface="bone" />
      <ContactBand />
    </PublicShell>
  );
}
