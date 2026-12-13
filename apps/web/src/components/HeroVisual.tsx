import { Globe, Hospital, Map as MapIcon, Users } from 'lucide-react';
import { usePub } from './PublicShell';

/** Illustration of a report travelling from a facility to the national level. Illustrative only; no data. */
export function HeroVisual() {
  const p = usePub();
  return (
    <figure className="journey-card" aria-label={p('pub.visualLabel')}>
      <ol className="journey">
        <li className="journey-step"><span className="journey-dot"><Hospital size={20} aria-hidden="true" focusable="false" /></span><span className="journey-name">{p('pub.lvlFacility')}</span><span className="journey-tag raised">{p('pub.visualSignal')}</span></li>
        <li className="journey-step"><span className="journey-dot"><Users size={20} aria-hidden="true" focusable="false" /></span><span className="journey-name">{p('pub.lvlDistrict')}</span></li>
        <li className="journey-step"><span className="journey-dot"><MapIcon size={20} aria-hidden="true" focusable="false" /></span><span className="journey-name">{p('pub.lvlRegion')}</span></li>
        <li className="journey-step"><span className="journey-dot"><Globe size={20} aria-hidden="true" focusable="false" /></span><span className="journey-name">{p('pub.lvlNational')}</span><span className="journey-tag done">{p('pub.visualResponse')}</span></li>
      </ol>
      <figcaption>{p('pub.visualCaption')}</figcaption>
    </figure>
  );
}
