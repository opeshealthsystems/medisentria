import { ConfirmButton } from '../components/ConfirmButton';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Field, Form, Section, Table, useAction, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { eventText, reasonText } from '../codes';
import { paths } from '../routes';
import { useSession } from '../session';

interface Ev { seq: number; eventType: string; subject: string | null; sessionRef: string | null; deviceRef: string | null; purpose: string; occurredAt: string; actor: string }
interface Report { revocationsAndSuspensions: Ev[]; deniedByReason: Record<string, number>; registeredSessions: number }

export function AccountSecurityWorkspace() {
  const { t, lang, can } = useSession();
  const report = useLoad(() => api<Report>('GET', '/identity/report'));
  const invite = useAction(); const mfa = useAction(); const end = useAction(); const susp = useAction();
  const [inv, setInv] = useState({ subject: '', ref: '' });
  const [rev, setRev] = useState({ kind: 'SESSION', target: '' });
  const [sub, setSub] = useState('');
  return (
    <Page areaKey="accountSecurity" kind="workspace" title={t('nav.accountSecurity')} description={t('desc.accountSecurity')}>
      {can('account-security.invite') && (
        <Section title={t('invite')}>
          <Form busy={invite.busy} submitLabel={t('invite')} onSubmit={async () => { await invite.run(() => api('POST', '/identity/invitations', { subject: inv.subject, invitationRef: inv.ref })); report.reload(); }}>
            <Field label={t('grantSubject')}>{(id) => <input id={id} value={inv.subject} onChange={(e) => setInv({ ...inv, subject: e.target.value })} required />}</Field>
            <Field label={t('inviteRef')}>{(id) => <input id={id} value={inv.ref} onChange={(e) => setInv({ ...inv, ref: e.target.value })} required />}</Field>
          </Form>{invite.status}
        </Section>
      )}
      <Section title={t('enrol')}>
        <button className="btn primary" disabled={mfa.busy} onClick={() => mfa.run(() => api('POST', '/identity/mfa-enrollments'))}>{t('enrol')}</button>{mfa.status}
      </Section>
      {can('account-security.contain') && <>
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
            <ConfirmButton label={t('suspend')} disabled={!sub || susp.busy} onConfirm={async () => { await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: true })); report.reload(); }} />
            <button className="btn" disabled={!sub || susp.busy} onClick={async () => { await susp.run(() => api('POST', '/identity/suspensions', { subject: sub, suspended: false })); report.reload(); }}>{t('reactivate')}</button>
          </div>{susp.status}
        </Section>
      </>}
      {can('account-security.read') && (
        <Section title={t('securityEvents')}>
          <Async load={report}>{(r) => (
          <Table caption={t('securityEvents')} head={[t('when'), t('who'), t('what'), t('actions')]}
            rows={r.revocationsAndSuspensions.map((e) => [when(e.occurredAt, lang), e.subject ?? '', eventText(e.eventType, lang),
              <Link key={e.seq} className="btn small" to={paths.record('accountSecurity', e.seq)}>{t('openRecord')}</Link>])} />
          )}</Async>
        </Section>
      )}
    </Page>
  );
}

export function AccountSecurityRecord({ id }: { id?: string }) {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/identity/report'));
  const e = report.data?.revocationsAndSuspensions.find((x) => String(x.seq) === id);
  return (
    <Page areaKey="accountSecurity" kind="record" title={t('recordTitle', { area: t('nav.accountSecurity') })} recordLabel={e ? `#${e.seq}` : undefined}>
      <Async load={report}>{() => !e ? <p role="alert">{t('recordMissing')}</p> : null}</Async>
      {e && <Section title={eventText(e.eventType, lang)}>
        <dl className="facts">
          <dt>{t('eventNo')}</dt><dd>{e.seq}</dd><dt>{t('what')}</dt><dd>{eventText(e.eventType, lang)}</dd><dt>{t('who')}</dt><dd>{e.subject ?? '–'}</dd>
          <dt>{t('requestedBy')}</dt><dd>{e.actor}</dd><dt>{t('when')}</dt><dd>{when(e.occurredAt, lang)}</dd>
        </dl>
      </Section>}
    </Page>
  );
}

export function AccountSecurityReports() {
  const { t, lang } = useSession();
  const report = useLoad(() => api<Report>('GET', '/identity/report'));
  return (
    <Page areaKey="accountSecurity" kind="reports" title={t('reportsTitle', { area: t('nav.accountSecurity') })}>
      <p className="muted">{t('sourceNote')}</p>
      <Async load={report}>{(r) => <>
        <Section title={t('sessionsRegistered')}><p><strong>{r.registeredSessions}</strong></p></Section>
        <Section title={t('deniedByReason')}><Table caption={t('deniedByReason')} head={[t('result'), '#']} rows={Object.entries(r.deniedByReason).map(([k, v]) => [reasonText(k, lang), String(v)])} /></Section>
        <Section title={t('securityEvents')}><Table caption={t('securityEvents')} head={[t('when'), t('who'), t('what')]}
          rows={r.revocationsAndSuspensions.map((e) => [when(e.occurredAt, lang), e.subject ?? '', eventText(e.eventType, lang)])} /></Section>
      </>}</Async>
    </Page>
  );
}
