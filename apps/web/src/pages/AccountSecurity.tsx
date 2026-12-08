import { useState } from 'react';
import { api } from '../api';
import { Field, Form, PageHeader, Section, Table, useAction, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { useSession } from '../session';

interface Ev { seq: number; eventType: string; subject: string | null; occurredAt: string; actor: string }
interface Report { revocationsAndSuspensions: Ev[]; deniedByReason: Record<string, number>; registeredSessions: number }

export function AccountSecurity() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/identity/report'));
  const invite = useAction(); const mfa = useAction(); const end = useAction(); const susp = useAction();
  const [inv, setInv] = useState({ subject: '', ref: '' });
  const [rev, setRev] = useState({ kind: 'SESSION', target: '' });
  const [sub, setSub] = useState('');
  return (
    <>
      <PageHeader title={t('nav.accountSecurity')} description={t('desc.accountSecurity')} />
      <Section title={t('invite')}>
        <Form busy={invite.busy} submitLabel={t('invite')} onSubmit={async () => { await invite.run(() => api('POST', '/identity/invitations', { subject: inv.subject, invitationRef: inv.ref })); report.reload(); }}>
          <Field label={t('grantSubject')}>{(id) => <input id={id} value={inv.subject} onChange={(e) => setInv({ ...inv, subject: e.target.value })} required />}</Field>
          <Field label={t('inviteRef')}>{(id) => <input id={id} value={inv.ref} onChange={(e) => setInv({ ...inv, ref: e.target.value })} required />}</Field>
        </Form>{invite.status}
      </Section>
      <Section title={t('enrol')}>
        <button className="btn primary" disabled={mfa.busy} onClick={() => mfa.run(() => api('POST', '/identity/mfa-enrollments'))}>{t('enrol')}</button>{mfa.status}
      </Section>
      <Section title={t('endSession')}>
        <Form busy={end.busy} submitLabel={t('endSession')} onSubmit={async () => { await end.run(() => api('POST', '/identity/revocations', rev)); report.reload(); }}>
          <Field label={t('kind')}>{(id) => <select id={id} value={rev.kind} onChange={(e) => setRev({ ...rev, kind: e.target.value })}>
            <option value="SESSION">{t('kindSession')}</option><option value="DEVICE">{t('kindDevice')}</option><option value="SUBJECT">{t('kindSubject')}</option></select>}</Field>
          <Field label={t('target')}>{(id) => <input id={id} value={rev.target} onChange={(e) => setRev({ ...rev, target: e.target.value })} required />}</Field>
        </Form>{end.status}
      </Section>
      <Section title={t('suspend')}>
        <Field label={t('grantSubject')}>{(id) => <input id={id} value={sub} onChange={(e) => setSub(e.target.value)} />}</Field>
        <div className="row-actions">
          <button className="btn" disabled={!sub || susp.busy} onClick={async () => { await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: true })); report.reload(); }}>{t('suspend')}</button>
          <button className="btn" disabled={!sub || susp.busy} onClick={async () => { await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: false })); report.reload(); }}>{t('reactivate')}</button>
        </div>{susp.status}
      </Section>
      <Section title={t('securityEvents')}>
        {report.error && <p role="alert">{report.error}</p>}
        <Table caption={t('securityEvents')} head={[t('when'), t('who'), t('what')]}
          rows={(report.data?.revocationsAndSuspensions ?? []).map((e) => [when(e.occurredAt, lang), e.subject ?? '', e.eventType.replaceAll('_', ' ').toLowerCase()])} />
      </Section>
    </>
  );
}
