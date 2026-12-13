import { useEffect, useState, type ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, ArrowLeft, CheckCircle2, FlaskConical, LifeBuoy, LogIn, LogOut, ShieldCheck, Activity, XCircle } from 'lucide-react';
import { Field, Form, Notice, type NoticeKind } from '../components/ui';
import { LanguageSwitch, usePub, usePublicTitle } from '../components/PublicShell';
import { useSession } from '../session';
import { RETURN_KEY, beginSignIn, completeSignIn, isLocalTestIssuer, oidcConfigured, tokenPasteAllowed } from '../oidc';

/** One-shot message left for the sign-in page by an earlier action (session expiry or sign-out). Read once, then cleared. */
type Notice1 = 'sessionEnded' | 'signedOut' | null;
const readNotice = (): Notice1 => {
  const v = sessionStorage.getItem('medisentria.notice');
  return v === 'sessionEnded' || v === 'signedOut' ? v : null;
};

const ICONS = { warning: AlertTriangle, success: CheckCircle2, error: XCircle, info: ShieldCheck, danger: XCircle } as const;
/** Shared Notice with a leading icon so meaning never rests on colour alone. */
function AuthNotice({ kind, role, label, icon, children }: { kind: NoticeKind; role?: 'alert' | 'status' | 'note'; label?: string; icon?: ReactNode; children: ReactNode }) {
  const I = ICONS[kind];
  return <Notice kind={kind} role={role} label={label}><span className="auth-notice"><span className="auth-notice-icon">{icon ?? <I size={20} aria-hidden="true" focusable="false" />}</span><span>{children}</span></span></Notice>;
}

export function SignIn({ onCallbackDone }: { onCallbackDone?: () => void } = {}) {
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
    completeSignIn(params).then((tok) => { if (signIn(tok)) onCallbackDone?.(); else setFailed(true); }).catch(() => setFailed(true)).finally(() => setBusy(false));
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
      <aside className="auth-panel">
        <Link className="auth-brand on-dark" to="/" aria-label={p('pub.home')}><Activity size={24} aria-hidden="true" focusable="false" />{t('appName')}</Link>
        <div className="auth-panel-copy">
          <span className="auth-panel-icon"><ShieldCheck size={28} aria-hidden="true" focusable="false" /></span>
          <p className="auth-panel-title">{p('pub.siPanelTitle')}</p>
          <p>{p('pub.siPanelBody')}</p>
        </div>
        <p className="auth-panel-foot">{p('pub.footerPilot')}</p>
      </aside>
      <main className="auth-main" id="main">
        <div className="auth-top">
          <Link className="auth-brand on-light" to="/" aria-label={p('pub.home')}><Activity size={24} aria-hidden="true" focusable="false" />{t('appName')}</Link>
          <LanguageSwitch />
        </div>
        <div className="auth-card">
          <h1>{p('pub.siTitle')}</h1>
          {notice === 'sessionEnded' && <AuthNotice kind="warning" label={p('pub.siEnded')}><strong>{p('pub.siEnded')}.</strong> {t('sessionEnded')}</AuthNotice>}
          {notice === 'signedOut' && <AuthNotice kind="success" label={p('pub.siSignedOut')} icon={<LogOut size={20} aria-hidden="true" focusable="false" />}><strong>{p('pub.siSignedOut')}.</strong> {p('pub.siSignedOutBody')}</AuthNotice>}
          {testProvider && <AuthNotice kind="warning" role="note" icon={<FlaskConical size={20} aria-hidden="true" focusable="false" />}><strong>{p('pub.siTestTag')}.</strong> {p('pub.siTestBody')}</AuthNotice>}
          {oidc ? (
            <>
              <p className="auth-lead">{p('pub.siBody')}</p>
              <button className="btn primary auth-button" disabled={busy} onClick={start}><LogIn size={20} aria-hidden="true" focusable="false" />{busy ? t('signingIn') : p('pub.siButton')}</button>
              <p className="auth-hint"><ShieldCheck size={20} aria-hidden="true" focusable="false" /><span>{p('pub.siSecure')}</span></p>
            </>
          ) : tokenPaste ? (
            <div className="test-box">
              <h2><FlaskConical size={20} aria-hidden="true" focusable="false" /><span className="badge warning">{p('pub.siTokenTag')}</span></h2>
              <p className="auth-lead"><strong>{p('pub.siTokenTitle')}.</strong> {p('pub.siTokenBody')}</p>
              <Form busy={false} submitLabel={t('signIn')} onSubmit={() => setBad(!signIn(token))}>
                <Field label={t('token')}>{(id) => <textarea id={id} rows={4} value={token} onChange={(e) => setToken(e.target.value)} autoComplete="off" spellCheck={false} required />}</Field>
              </Form>
            </div>
          ) : <p className="auth-lead">{t('signInUnavailable')}</p>}
          {failed && <AuthNotice kind="error">{t('signInFailed')}</AuthNotice>}
          {bad && <AuthNotice kind="error">{t('invalidToken')}</AuthNotice>}
          <p className="auth-hint auth-help"><LifeBuoy size={20} aria-hidden="true" focusable="false" /><span>{p('pub.siHelp')}</span></p>
          <Link className="auth-back" to="/"><ArrowLeft size={20} aria-hidden="true" focusable="false" />{p('pub.siBack')}</Link>
        </div>
      </main>
    </div>
  );
}
