import { useState } from 'react';
import { api } from '../api';
import { Field, Form, PageHeader, Section, Table, uuid, useAction, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { KNOWN_ROLES } from '../routes';
import { label, PURPOSE_LABELS, ROLE_LABELS, STATE_LABELS } from '../labels';
import { useSession } from '../session';

interface Grant { grantId: string; subject: string; role: string; resourceScope: string; purpose: string; validFrom: string; validTo: string; requestedBy: string; state: string }
interface Report { expiringWithin30Days: Grant[]; deniedAccessesByReason: Record<string, number> }
const PURPOSES = ['foundation_administration', 'registry_management', 'terminology_management', 'audit_review'];

export function TeamAccess() {
  const { t, lang } = useSession();
  const grants = useLoad(() => api<Grant[]>('GET', '/access/grants'));
  const report = useLoad(() => api<Report>('GET', '/access/report'));
  const create = useAction(); const decide = useAction();
  const [f, setF] = useState({ subject: '', role: 'auditor', purpose: 'audit_review', from: '', to: '' });
  const [approval, setApproval] = useState('');
  const set = (k: keyof typeof f) => (e: { target: { value: string } }) => setF({ ...f, [k]: e.target.value });

  const submit = async () => {
    await create.run(() => api('POST', '/access/grants', {
      requestId: uuid(), subject: f.subject, role: f.role, resourceScope: 'tenant', purpose: f.purpose,
      validFrom: new Date(f.from).toISOString(), validTo: new Date(f.to).toISOString(),
    }));
    grants.reload();
  };
  const act = async (id: string, decision: 'APPROVE' | 'REJECT' | 'REVOKE') => {
    await decide.run(() => api('POST', `/access/grants/${id}/decision`, { decision, approvalRef: approval }));
    grants.reload(); report.reload();
  };

  return (
    <>
      <PageHeader title={t('nav.teamAccess')} description={t('desc.teamAccess')} />
      <Section title={t('grantRequest')}>
        <Form busy={create.busy} submitLabel={t('grantRequest')} onSubmit={submit}>
          <Field label={t('grantSubject')}>{(id) => <input id={id} value={f.subject} onChange={set('subject')} required />}</Field>
          <Field label={t('grantRole')}>{(id) => <select id={id} value={f.role} onChange={set('role')}>{KNOWN_ROLES.map((r) => <option key={r} value={r}>{label(ROLE_LABELS, r, lang)}</option>)}</select>}</Field>
          <Field label={t('grantPurpose')}>{(id) => <select id={id} value={f.purpose} onChange={set('purpose')}>{PURPOSES.map((p) => <option key={p} value={p}>{label(PURPOSE_LABELS, p, lang)}</option>)}</select>}</Field>
          <Field label={t('grantFrom')}>{(id) => <input id={id} type="datetime-local" value={f.from} onChange={set('from')} required />}</Field>
          <Field label={t('grantTo')}>{(id) => <input id={id} type="datetime-local" value={f.to} onChange={set('to')} required />}</Field>
        </Form>
        {create.status}
      </Section>
      <Section title={t('grants')}>
        <Field label={t('grantApproval')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} />}</Field>
        {decide.status}{grants.error && <p role="alert">{grants.error}</p>}
        <Table caption={t('grants')} head={[t('grantSubject'), t('grantRole'), t('grantPurpose'), t('grantTo'), t('status'), t('actions')]}
          rows={(grants.data ?? []).map((g) => [
            g.subject, label(ROLE_LABELS, g.role, lang), label(PURPOSE_LABELS, g.purpose, lang), when(g.validTo, lang), label(STATE_LABELS, g.state, lang),
            <span className="row-actions" key={g.grantId}>
              {g.state === 'REQUESTED' && <><button className="btn small" disabled={!approval} onClick={() => act(g.grantId, 'APPROVE')}>{t('approve')}</button>
                <button className="btn small" disabled={!approval} onClick={() => act(g.grantId, 'REJECT')}>{t('reject')}</button></>}
              {g.state === 'APPROVED' && <button className="btn small" disabled={!approval} onClick={() => act(g.grantId, 'REVOKE')}>{t('revoke')}</button>}
            </span>,
          ])} />
      </Section>
      {report.data && (
        <Section title={t('deniedByReason')}>
          <Table caption={t('deniedByReason')} head={[t('result'), '#']} rows={Object.entries(report.data.deniedAccessesByReason).map(([k, v]) => [k.replaceAll('_', ' ').toLowerCase(), String(v)])} />
          <h3>{t('expiring')}</h3>
          <Table caption={t('expiring')} head={[t('grantSubject'), t('grantRole'), t('grantTo')]}
            rows={report.data.expiringWithin30Days.map((g) => [g.subject, label(ROLE_LABELS, g.role, lang), when(g.validTo, lang)])} />
        </Section>
      )}
    </>
  );
}
