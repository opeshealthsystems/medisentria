import { useEffect, useState, type ReactNode } from 'react';
import { Link, Navigate } from 'react-router-dom';
import { AlertTriangle, ArrowLeft, CheckCircle2, FlaskConical, KeyRound, LifeBuoy, LogIn, LogOut, ShieldCheck, UserPlus, XCircle } from 'lucide-react';
import { Field, Form, Notice, type NoticeKind } from '../components/ui';
import { LanguageSwitch, usePub, usePublicTitle } from '../components/PublicShell';
import { Logo, Seal } from '../components/Seal';
import { SentinelScene } from '../components/SentinelScene';
import { useAuthText } from '../authText';
import { useSession } from '../session';
import { RETURN_KEY, beginSignIn, completeSignIn, isLocalTestIssuer, oidcConfigured, oidcIssuer, setCitizenSession, tokenPasteAllowed } from '../oidc';
import { CITIZEN_PATH, inCitizenApp } from '../routes';
import '../auth.css';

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
  return <Notice kind={kind} role={role} label={label}><div className="auth-notice"><span className="auth-notice-icon">{icon ?? <I size={20} aria-hidden="true" focusable="false" />}</span><div className="auth-notice-body">{children}</div></div></Notice>;
}

/**
 * Sign-in page. The identity provider authenticates; the server decides what the person may do on every request.
 * onCallbackDone is called once a one-time code from the provider has been exchanged and the fresh token stored
 * (this also covers re-verification for a sensitive action, when an older token still exists).
 */
export function SignIn({ onCallbackDone }: { onCallbackDone?: () => void } = {}) {
  const { t, signIn } = useSession();
  const p = usePub();
  const a = useAuthText();
  const [token, setToken] = useState('');
  const [bad, setBad] = useState(false);
  const [failed, setFailed] = useState(false);
  const [busy, setBusy] = useState(false);
  // Where the person was going decides which sign-in starts: citizens may have their own.
  const [asked] = useState(() => new URLSearchParams(window.location.search)), back = asked.get('returnTo'), citizen = inCitizenApp((back ?? '').split('?')[0]);
  // Back from the citizens' own sign-out, or from a sign-in they gave up: this page is for staff, so take them home to their app.
  const [home] = useState(() => !back && !asked.has('code') && inCitizenApp(sessionStorage.getItem(RETURN_KEY) ?? ''));
  useEffect(() => { if (home) sessionStorage.removeItem(RETURN_KEY); }, [home]);
  const oidc = oidcConfigured(citizen);
  const tokenPaste = !oidc && tokenPasteAllowed();
  const testProvider = oidc && isLocalTestIssuer(oidcIssuer(citizen));
  usePublicTitle(t('signInTitle'));
  const [notice] = useState<Notice1>(readNotice);
  useEffect(() => { sessionStorage.removeItem('medisentria.notice'); }, []);
  useEffect(() => {
    // Returning from the identity provider: exchange the one-time code once, then drop it from the address bar.
    const params = new URLSearchParams(window.location.search);
    if (!(oidc || oidcConfigured(true)) || !params.has('code')) return;
    window.history.replaceState(null, '', window.location.pathname);
    setBusy(true);
    completeSignIn(params).then((tok) => { if (signIn(tok)) onCallbackDone?.(); else setFailed(true); }).catch(() => setFailed(true)).finally(() => setBusy(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const start = () => {
    setFailed(false); setBusy(true);
    if (back) sessionStorage.setItem(RETURN_KEY, back);
    beginSignIn({ citizen }).catch(() => { setFailed(true); setBusy(false); });
  };
  if (home) return <Navigate to={CITIZEN_PATH} replace />;
  const icon = { size: 20, 'aria-hidden': true, focusable: false } as const;
  return (
    <div className="auth">
      <aside className="auth-aside">
        <Link to="/" aria-label={p('pub.home')} className="auth-logo"><Logo variant="dark" markSize={36} tagline={false} /></Link>
        <SentinelScene variant="band" />
        <div className="auth-aside-body">
          <SentinelScene variant="panel" />
          <div className="auth-official">
            <Seal size={168} tone="paper" decorative className="auth-seal" />
            <div><p className="auth-statement">{a('auth.statement')}</p><p className="auth-statement-sub">{a('auth.statementSub')}</p></div>
          </div>
        </div>
        <p className="auth-aside-foot"><FlaskConical {...icon} /><span>{p('pub.footerPilot')}</span></p>
      </aside>
      <main className="auth-main" id="main">
        <div className="auth-top">
          <Link className="auth-link" to="/"><ArrowLeft {...icon} />{p('pub.siBack')}</Link>
          <LanguageSwitch />
        </div>
        <div className="auth-content">
          <Seal size={112} tone="ink" className="auth-seal-top" label={t('appName')} />
          <p className="auth-eyebrow">{a('auth.eyebrow')}</p>
          <h1>{p('pub.siTitle')}</h1>
          {notice === 'sessionEnded' && <AuthNotice kind="warning" label={p('pub.siEnded')}><strong className="auth-notice-title">{a('auth.endedTitle')}</strong><p>{t('sessionEnded')} {a('auth.endedLead')}</p></AuthNotice>}
          {notice === 'signedOut' && <AuthNotice kind="success" label={p('pub.siSignedOut')} icon={<LogOut {...icon} />}><strong className="auth-notice-title">{p('pub.siSignedOut')}.</strong><p>{a('auth.signedOutLead')}</p></AuthNotice>}
          {testProvider && <AuthNotice kind="warning" role="note" icon={<FlaskConical {...icon} />}><span className="auth-tag">{a('auth.testInfra')}</span><p>{a('auth.testLead')}</p></AuthNotice>}
          {oidc ? (
            <>
              <p className="auth-lead">{p('pub.siBody')}</p>
              <button className="btn primary auth-button" disabled={busy} onClick={start}><LogIn {...icon} />{busy ? t('signingIn') : p('pub.siButton')}</button>
              <p className="auth-hint"><ShieldCheck {...icon} /><span>{p('pub.siSecure')}</span></p>
            </>
          ) : tokenPaste ? (
            <div className="test-box">
              <span className="auth-tag"><KeyRound size={14} aria-hidden="true" focusable="false" /> {a('auth.testOnly')}</span>
              <p className="auth-lead"><strong>{p('pub.siTokenTitle')}.</strong> {a('auth.tokenLead')}</p>
              <Form busy={false} submitLabel={t('signIn')} onSubmit={() => { setCitizenSession(citizen); setBad(!signIn(token)); }}>
                <Field label={t('token')}>{(id) => <textarea id={id} rows={4} value={token} onChange={(e) => setToken(e.target.value)} autoComplete="off" spellCheck={false} required />}</Field>
              </Form>
            </div>
          ) : <p className="auth-lead">{t('signInUnavailable')}</p>}
          {failed && <AuthNotice kind="error">{t('signInFailed')}</AuthNotice>}
          {bad && <AuthNotice kind="error">{t('invalidToken')}</AuthNotice>}
          <div className="auth-links">
            <Link className="auth-link" to="/request-access"><UserPlus {...icon} />{a('auth.requestLink')}</Link>
            <span className="auth-hint auth-help"><LifeBuoy {...icon} /><span>{p('pub.siHelp')}</span></span>
          </div>
          <p className="auth-hint auth-pilot"><FlaskConical {...icon} /><span>{p('pub.footerPilot')}</span></p>
        </div>
      </main>
    </div>
  );
}

