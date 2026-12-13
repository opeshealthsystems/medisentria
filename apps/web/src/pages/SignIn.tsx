import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ShieldCheck } from 'lucide-react';
import { Field, Form, Notice } from '../components/ui';
import { LanguageSwitch, usePub, usePublicTitle } from '../components/PublicShell';
import { useSession } from '../session';
import { RETURN_KEY, beginSignIn, completeSignIn, isLocalTestIssuer, oidcConfigured, tokenPasteAllowed } from '../oidc';

/** One-shot message left for the sign-in page by an earlier action (session expiry or sign-out). Read once, then cleared. */
type Notice1 = 'sessionEnded' | 'signedOut' | null;
const readNotice = (): Notice1 => {
  const v = sessionStorage.getItem('medisentria.notice');
  return v === 'sessionEnded' || v === 'signedOut' ? v : null;
};

export function SignIn() {
  const { t, signIn } = useSession();
  const p = usePub();
  const [token, setToken] = useState('');
  const [bad, setBad] = useState(false);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState(false);
  const oidc = oidcConfigured();
  const tokenPaste = !oidc && tokenPasteAllowed();
  const testProvider = oidc && isLocalTestIssuer();
  usePublicTitle(t('signInTitle'));
  const [notice] = useState<Notice1>(readNotice);
  useEffect(() => { sessionStorage.removeItem('medisentria.notice'); }, []);
  useEffect(() => {
    // Returning from the identity provider: exchange the one-time code once, then drop it from the address bar.
    const params = new URLSearchParams(window.location.search);
    if (!oidc || !params.has('code')) return;
    window.history.replaceState(null, '', window.location.pathname);
    setBusy(true);
    completeSignIn(params).then((tok) => { if (!signIn(tok)) setFailed(true); }).catch(() => setFailed(true)).finally(() => setBusy(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const start = () => {
    setFailed(false); setBusy(true);
    const back = new URLSearchParams(window.location.search).get('returnTo');
    if (back) sessionStorage.setItem(RETURN_KEY, back);
    beginSignIn().catch(() => { setFailed(true); setBusy(false); });
  };
  return (
    <div className="auth">
      <aside className="auth-panel" aria-hidden="false">
        <Link className="public-brand on-dark" to="/" aria-label={p('pub.home')}>{t('appName')}</Link>
        <div className="auth-panel-copy">
          <ShieldCheck size={32} strokeWidth={1.75} aria-hidden="true" focusable="false" />
          <p className="auth-panel-title">{p('pub.siPanelTitle')}</p>
          <p>{p('pub.siPanelBody')}</p>
        </div>
        <p className="auth-panel-foot">{p('pub.footerPilot')}</p>
      </aside>
      <main className="auth-main" id="main">
        <div className="auth-top"><Link className="auth-back" to="/">{p('pub.siBack')}</Link><LanguageSwitch /></div>
        <div className="auth-card card">
          <h1>{p('pub.siTitle')}</h1>
          {notice === 'sessionEnded' && <Notice kind="warning" label={p('pub.siEnded')}><strong>{p('pub.siEnded')}.</strong> {t('sessionEnded')}</Notice>}
          {notice === 'signedOut' && <Notice kind="success" label={p('pub.siSignedOut')}><strong>{p('pub.siSignedOut')}.</strong> {p('pub.siSignedOutBody')}</Notice>}
          {testProvider && <Notice kind="warning" role="note"><strong>{p('pub.siTestTag')}.</strong> {p('pub.siTestBody')}</Notice>}
          {oidc ? (
            <>
              <p className="muted">{p('pub.siBody')}</p>
              <button className="btn primary auth-button" disabled={busy} onClick={start}>{busy ? t('signingIn') : p('pub.siButton')}</button>
              <p className="muted auth-small">{p('pub.siSecure')}</p>
            </>
          ) : tokenPaste ? (
            <div className="test-box">
              <h2><span className="badge warning">{p('pub.siTokenTag')}</span> {p('pub.siTokenTitle')}</h2>
              <p className="muted">{p('pub.siTokenBody')}</p>
              <Form busy={false} submitLabel={t('signIn')} onSubmit={() => setBad(!signIn(token))}>
                <Field label={t('token')}>{(id) => <textarea id={id} rows={4} value={token} onChange={(e) => setToken(e.target.value)} autoComplete="off" spellCheck={false} required />}</Field>
              </Form>
            </div>
          ) : <p className="muted">{t('signInUnavailable')}</p>}
          {failed && <Notice kind="error">{t('signInFailed')}</Notice>}
          {bad && <Notice kind="error">{t('invalidToken')}</Notice>}
          <p className="muted auth-small">{p('pub.siHelp')}</p>
        </div>
      </main>
    </div>
  );
}
