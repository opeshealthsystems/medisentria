import { api } from '../api';
import { PageHeader, Section, Table, useAction, when } from '../components/ui';
import { useLoad } from '../components/useLoad';
import { useState } from 'react';
import { useSession } from '../session';

interface Row { seq: number; actor: string; action: string; resourceType: string; decision: string; reasonCode: string | null; occurredAt: string }
interface Verification { valid: boolean; verifiedCount: number; brokenAtSeq: number | null }
interface Coverage { total: number; allowed: number; denied: number }

export function AuditTrail() {
  const { t, lang } = useSession();
  const events = useLoad(() => api<Row[]>('GET', '/audit/events?limit=50'));
  const coverage = useLoad(() => api<Coverage>('GET', '/audit/coverage'));
  const verify = useAction();
  const [result, setResult] = useState<Verification | null>(null);
  return (
    <>
      <PageHeader title={t('nav.auditTrail')} description={t('desc.auditTrail')} />
      <Section title={t('verify')}>
        <button className="btn primary" disabled={verify.busy} onClick={async () => { const v = await verify.run(() => api<Verification>('GET', '/audit/verification')); if (v) setResult(v); }}>{t('verify')}</button>
        {verify.status}
        {result && <p role="status" className={result.valid ? 'ok' : 'bad'}>{result.valid ? t('intact') : t('broken', { seq: result.brokenAtSeq ?? '?' })} {t('checked', { n: result.verifiedCount })}</p>}
      </Section>
      {coverage.data && <Section title={t('coverage')}><p>{t('allowed')}: {coverage.data.allowed} · {t('denied')}: {coverage.data.denied} · Σ {coverage.data.total}</p></Section>}
      <Section title={t('events')}>
        {events.error && <p role="alert">{events.error}</p>}
        <Table caption={t('events')} head={[t('when'), t('who'), t('what'), t('result')]}
          rows={(events.data ?? []).map((e) => [when(e.occurredAt, lang), e.actor, e.action.replaceAll('_', ' ').toLowerCase(), e.decision === 'DENY' ? `${t('denied')}: ${(e.reasonCode ?? '').replaceAll('_', ' ').toLowerCase()}` : t('allowed')])} />
      </Section>
    </>
  );
}
