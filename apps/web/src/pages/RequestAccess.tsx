import { Link } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { PublicShell, usePublicTitle } from '../components/PublicShell';
import { PageHero, RingLines } from '../components/PageHero';
import { useSession } from '../session';
import { PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';
import { accessText, type AccessKey } from '../accessText';
import './access.css';

const pad = (n: number): string => String(n).padStart(2, '0');

/**
 * Explains how access is obtained. There is no sign-up here: accounts are issued by the organisation and access is
 * granted by approval, so this page shows no form and collects nothing.
 */
export function RequestAccess() {
  const { lang } = useSession();
  const a = (k: AccessKey, v?: Record<string, string | number>) => accessText(lang, k, v);
  usePublicTitle(a('ra.title'));
  return (
    <PublicShell>
      <PageHero id="ra-title" title={a('ra.title')} lead={a('ra.lead')} art={<RingLines />} caption={a('ra.figCaption')} />

      <section className="p-surface-paper p-section" aria-labelledby="ra-how">
        <div className="p-container">
          <h2 id="ra-how" className="p-h2">{a('ra.howTitle')}</h2>
          <ol className="ra-steps">
            {([1, 2, 3, 4] as const).map((n) => (
              <li key={n} className="ra-step">
                <span className="ra-num p-num" aria-hidden="true">{pad(n)}</span>
                <p className="sr-only">{a('ra.step', { n })}</p>
                <h3 className="p-h3">{a(`ra.s${n}.title` as AccessKey)}</h3>
                <p>{a(`ra.s${n}.body` as AccessKey)}</p>
              </li>
            ))}
          </ol>
        </div>
      </section>

      <section className="p-surface-bone p-section" aria-labelledby="ra-prep">
        <div className="p-container p-grid-12">
          <div className="p-col-4-lg ra-prep-intro">
            <h2 id="ra-prep" className="p-h2">{a('ra.prepTitle')}</h2>
            <Link className="p-link" to={PUBLIC_PATHS.audience}>{a('ra.rolesLink')} <ArrowRight size={16} aria-hidden="true" focusable="false" /></Link>
          </div>
          <ul className="ra-prep p-col-8-lg">
            {([1, 2, 3] as const).map((n) => (
              <li key={n}><h3 className="p-h3">{a(`ra.prep${n}.title` as AccessKey)}</h3><p>{a(`ra.prep${n}.body` as AccessKey)}</p></li>
            ))}
          </ul>
        </div>
      </section>

      <section className="p-surface-paper p-section" aria-labelledby="ra-why">
        <div className="p-container p-grid-12">
          <div className="p-col-6-lg ra-stack">
            <h2 id="ra-why" className="p-h2">{a('ra.whyTitle')}</h2>
            <p className="p-lead">{a('ra.why')}</p>
          </div>
          <div className="p-col-6-lg ra-notsure">
            <h3 className="p-h3">{a('ra.notSureTitle')}</h3>
            <p>{a('ra.notSureBody')}</p>
          </div>
        </div>
      </section>

      <section className="p-surface-ink p-section" aria-labelledby="ra-have">
        <div className="p-container ra-cta">
          <div className="ra-stack">
            <h2 id="ra-have" className="p-h2">{a('ra.haveTitle')}</h2>
            <p className="p-lead p-muted">{a('ra.haveBody')}</p>
          </div>
          <Link className="p-btn p-btn--primary p-on-ink" to={SIGN_IN_PATH}>{a('ra.signIn')} <ArrowRight size={18} aria-hidden="true" focusable="false" /></Link>
        </div>
      </section>
    </PublicShell>
  );
}
