import { api } from '../api';
import { Section, useAction } from '../components/ui';
import { Page } from '../components/Page';
import '../components/opsBoard.css';
import { label, ROLE_LABELS } from '../labels';
import { useSession } from '../session';

/** Personal account only. Privileged security administration lives under the account-security area. */
export function Account() {
  const { t, lang, subject, roles, signOut, profile } = useSession();
  const mfa = useAction();
  return (
    <Page areaKey="account" kind="workspace" title={t('accountTitle')} description={t('desc.account')}>
      <div className="ops-charts">
      <Section title={t('signedInAs')}>
        <p className="subject">{subject}</p>
        {roles.length ? <ul className="ops-roles" aria-label={t('roles')}>{roles.map((r) => <li key={r} className="badge neutral">{label(ROLE_LABELS, r, lang)}</li>)}</ul> : <p>{t('noRoles')}</p>}
      </Section>
      <Section title={t('ctlTitle')}>
        {profile.dataControllerName ? <p>{[profile.dataControllerName, profile.dataControllerContact].filter(Boolean).join(' · ')}</p> : <p className="muted">{t('ctlNotSet')}</p>}
        {profile.dataProtectionOfficerContact && <p>{t('ctlDpo')}: {profile.dataProtectionOfficerContact}</p>}
      </Section>
      <Section title={t('enrol')}>
        <button className="btn primary" disabled={mfa.busy} onClick={() => mfa.run(() => api('POST', '/identity/mfa-enrollments'))}>{t('enrol')}</button>
        {mfa.status}
      </Section>
      </div>
      <button className="btn" onClick={signOut}>{t('signOut')}</button>
    </Page>
  );
}
