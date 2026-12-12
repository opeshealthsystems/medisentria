import { useEffect, useState } from 'react';
import { Field, Form, Notice } from '../components/ui';
import { useSession } from '../session';
import { RETURN_KEY, beginSignIn, completeSignIn, oidcConfigured, tokenPasteAllowed } from '../oidc';

export function SignIn() {
  const { t, lang, setLang, signIn } = useSession();
  const [token, setToken] = useState('');
  const [bad, setBad] = useState(false);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState(false);
  const oidc = oidcConfigured();
  const tokenPaste = !oidc && tokenPasteAllowed();
  useEffect(() => { document.title = `${t('signInTitle')} · ${t('appName')}`; }, [t]);
  const [ended] = useState(() => sessionStorage.getItem('medisentria.notice') === 'sessionEnded');
  useEffect(() => { sessionStorage.removeItem('medisentria.notice'); }, []);
  useEffect(() => {
    // Returning from the identity provider: exchange the one-time code once, then drop it from the address bar.
    const params = new URLSearchParams(window.location.search);
    if (!oidc || !params.has('code')) return;
    window.history.replaceState(null, '', window.location.pathname);
    setBusy(true);
    completeSignIn(params).then((token) => { if (!signIn(token)) setFailed(true); }).catch(() => setFailed(true)).finally(() => setBusy(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return (
    <main className="signin">
      <div className="card">
        <div className="lang" role="group" aria-label={t('language')}>
          {(['en', 'fr'] as const).map((l) => <button key={l} lang={l} className={`btn small${lang === l ? ' active' : ''}`} aria-pressed={lang === l} onClick={() => setLang(l)}>{l.toUpperCase()}</button>)}
        </div>
        <h1>{t('appName')}</h1>
        <h2>{t('signInTitle')}</h2>
        <p className="muted">{oidc ? t('signInOrgHelp') : tokenPaste ? t('signInHelp') : t('signInUnavailable')}</p>
        {oidc ? (
          <button className="btn primary" disabled={busy} onClick={() => { setFailed(false); setBusy(true); const back = new URLSearchParams(window.location.search).get('returnTo'); if (back) sessionStorage.setItem(RETURN_KEY, back); beginSignIn().catch(() => { setFailed(true); setBusy(false); }); }}>{busy ? t('signingIn') : t('signInOrg')}</button>
        ) : tokenPaste && (
          <Form busy={false} submitLabel={t('signIn')} onSubmit={() => setBad(!signIn(token))}>
            <Field label={t('token')}>{(id) => <textarea id={id} rows={4} value={token} onChange={(e) => setToken(e.target.value)} autoComplete="off" spellCheck={false} required />}</Field>
          </Form>
        )}
        {failed && <Notice kind="error">{t('signInFailed')}</Notice>}
        {ended && <Notice kind="info">{t('sessionEnded')}</Notice>}
        {bad && <Notice kind="error">{t('invalidToken')}</Notice>}
      </div>
    </main>
  );
}
