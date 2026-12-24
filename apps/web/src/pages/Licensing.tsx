import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { HelixLines, PageHero } from '../components/PageHero';
import { ContactBand, FaqSection, RuledList, useBi } from '../components/PublicSections';
import { IP_PARTS, LICENCES, LICENSING as L } from '../content/licensing';

/** Licence options compared. They are starting points for a discussion: only a signed contract sets terms. */
export function Licensing() {
  const x = useBi();
  usePublicTitle(x(L.title));
  return (
    <PublicShell>
      <PageHero id="li-title" title={x(L.title)} lead={x(L.lead)} art={<HelixLines />} caption={x(L.figure)} />

      <section className="p-surface-paper p-section" aria-labelledby="li-types">
        <div className="p-container">
          <h2 id="li-types" className="p-h2">{x(L.tableTitle)}</h2>
          <table className="mk-table" role="table">
            <caption>{x(L.tableCaption)}</caption>
            <thead role="rowgroup"><tr role="row">{[L.colOption, L.colSuits, L.colCode, L.colOwner].map((c) => <th key={c.en} role="columnheader" scope="col">{x(c)}</th>)}</tr></thead>
            <tbody role="rowgroup">
              {LICENCES.map((l) => (
                <tr key={l.id} role="row">
                  <th role="rowheader" scope="row">{x(l.name)}</th>
                  <td role="cell" data-label={x(L.colSuits)}>{x(l.short)}</td>
                  <td role="cell" data-label={x(L.colCode)}>{x(l.code)}</td>
                  <td role="cell" data-label={x(L.colOwner)}>{x(l.owner)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="mk-notice mk-gap"><h3 className="p-h3">{x(L.noteTitle)}</h3><p>{x(L.note)}</p></div>
        </div>
      </section>

      <section className="p-surface-bone p-section" aria-labelledby="li-detail">
        <div className="p-container">
          <h2 id="li-detail" className="p-h2">{x(L.detailTitle)}</h2>
          <div className="mk-areas">
            {LICENCES.map((l) => (
              <article key={l.id} id={l.id} className="mk-area mk-licence" aria-labelledby={`li-${l.id}`}>
                <h3 id={`li-${l.id}`} className="p-h3">{x(l.name)}</h3>
                <dl>
                  <div><dt>{x(L.dSuits)}</dt><dd>{x(l.suits)}</dd></div>
                  <div><dt>{x(L.dIncluded)}</dt><dd>{x(l.included)}</dd></div>
                  <div><dt>{x(L.dOwner)}</dt><dd>{x(l.owner)}</dd></div>
                </dl>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="p-surface-paper p-section" aria-labelledby="li-ip">
        <div className="p-container p-grid-12">
          <div className="mk-stack p-col-4-lg"><h2 id="li-ip" className="p-h2">{x(L.ipTitle)}</h2><p>{x(L.ipLead)}</p></div>
          <div className="p-col-8-lg"><RuledList items={IP_PARTS} /></div>
        </div>
      </section>

      <section className="p-surface-bone p-section" aria-labelledby="li-data">
        <div className="p-container p-grid-12">
          <h2 id="li-data" className="p-h2 p-col-4-lg">{x(L.dataTitle)}</h2>
          <p className="p-lead p-col-8-lg">{x(L.data)}</p>
        </div>
      </section>

      <FaqSection path="/licensing" />
      <ContactBand />
    </PublicShell>
  );
}
