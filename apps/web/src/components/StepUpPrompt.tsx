import { useState } from 'react';
import { KeyRound, ShieldAlert } from 'lucide-react';
import { beginSignIn, oidcConfigured, RETURN_KEY } from '../oidc';
import { usePub } from './PublicShell';
import { Notice } from './ui';

/**
 * Shown next to an error when the server refuses a sensitive action for want of a recent two-step sign-in.
 * Sends the person to the organisation's identity provider to verify again, then back to this page. The server
 * still decides on every request: this prompt only helps the person obtain the fresh check.
 */
export function StepUpPrompt() {
  const p = usePub();
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  if (!oidcConfigured()) return null;
  const go = () => {
    setBusy(true); setFailed(false);
    sessionStorage.setItem(RETURN_KEY, window.location.pathname);
    beginSignIn({ reauth: true }).catch(() => { setBusy(false); setFailed(true); });
  };
  return (
    <section className="stepup" aria-labelledby="stepup-title">
      <span className="stepup-icon"><ShieldAlert size={24} aria-hidden="true" focusable="false" /></span>
      <div className="stepup-body">
        <h2 id="stepup-title">{p('pub.suTitle')}</h2>
        <p>{p('pub.suBody')}</p>
        <p className="muted">{p('pub.suWarn')}</p>
        <button type="button" className="btn primary" disabled={busy} onClick={go}><KeyRound size={20} aria-hidden="true" focusable="false" />{busy ? p('pub.suBusy') : p('pub.suButton')}</button>
        {failed && <Notice kind="error">{p('pub.suFailed')}</Notice>}
      </div>
    </section>
  );
}
