import { api } from '../api';
import { Section, useAction } from '../components/ui';
import { Page } from '../components/Page';
import { label, ROLE_LABELS } from '../labels';
import { useSession } from '../session';
import { IssuedDocuments } from '../print/IssuedDocuments';

/** Personal account only. Privileged security administration lives under the account-security area. */
export function Account() {
  const { t, lang, subject, roles, signOut, profile } = useSession();
  const mfa = useAction();
  return (
    <Page areaKey="account" kind="workspace" title={t('accountTitle')} description={t('desc.account')}>
      <Section title={t('signedInAs')}>
        <p className="subject">{subject}</p>
        <p>{t('roles')}: {roles.length ? roles.map((r) => label(ROLE_LABELS, r, lang)).join(', ') : t('noRoles')}</p>
      </Section>
      <Section title={t('ctlTitle')}>
        {profile.dataControllerName ? <p>{[profile.dataControllerName, profile.dataControllerContact].filter(Boolean).join(' · ')}</p> : <p className="muted">{t('ctlNotSet')}</p>}
        {profile.dataProtectionOfficerContact && <p>{t('ctlDpo')}: {profile.dataProtectionOfficerContact}</p>}
      </Section>
      <Section title={t('enrol')}>
        <button className="btn primary" disabled={mfa.busy} onClick={() => mfa.run(() => api('POST', '/identity/mfa-enrollments'))}>{t('enrol')}</button>
        {mfa.status}
      </Section>
      <IssuedDocuments />
      <button className="btn" onClick={signOut}>{t('signOut')}</button>
    </Page>
  );
}
