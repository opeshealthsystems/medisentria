import { Link } from 'react-router-dom';
import { PublicShell, usePub, usePublicTitle } from '../components/PublicShell';
import { SIGN_IN_PATH } from '../routes';

/**
 * Public "page not found". Not wired to the router on purpose: for a signed-out visitor an unknown address still goes to sign-in
 * (existing, tested behaviour), and a signed-in person keeps the in-app NotFound. Use it where a public page needs a clear dead end.
 */
export function PublicNotFound() {
  const p = usePub();
  usePublicTitle(p('pub.nfTitle'));
  return (
    <PublicShell>
      <section className="p-section">
        <div className="p-container p-stack-6" style={{ maxWidth: '44rem', marginInline: 0 }}>
          <p className="p-kicker">404</p>
          <h1 className="p-display">{p('pub.nfTitle')}</h1>
          <p className="p-lead p-muted">{p('pub.nfBody')}</p>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 'var(--p-s-3)' }}>
            <Link className="p-btn p-btn--primary" to="/">{p('pub.nfHome')}</Link>
            <Link className="p-btn p-btn--ghost" to={SIGN_IN_PATH}>{p('pub.signIn')}</Link>
          </div>
        </div>
      </section>
    </PublicShell>
  );
}
