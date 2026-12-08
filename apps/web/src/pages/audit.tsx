import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { paths } from '../routes';
import { useSession } from '../session';

interface Row { seq: number; actor: string; action: string; resourceType: string; decision: string; reasonCode: string | null; purpose: string; occurredAt: string; hash: string }
interface Verification { valid: boolean; verifiedCount: number; brokenAtSeq: number | null }
interface Coverage { total: number; allowed: number; denied: number; byAction: Record<string, number>; integrity: Verification }
const plain = (s: string) => s.replaceAll('_', ' ').toLowerCase();

export function AuditWorkspace() {
  const { t, lang } = useSession();
  const events = useLoad(() => api<Row[]>('GET', '/audit/events?limit=50'));
  const verify = useAction();
  const [result, setResult] = useState<Verification | null>(null);
  return (
    <Page areaKey="auditTrail" kind="workspace" title={t('nav.auditTrail')} description={t('desc.auditTrail')}>
      <Section title={t('verify')}>
        <button className="btn primary" disabled={verify.busy} onClick={async () => { const v = await verify.run(() => api<Verification>('GET', '/audit/verification')); if (v) setResult(v); }}>{t('verify')}</button>
        {verify.status}
        {result && <p role="status" className={result.valid ? 'ok' : 'bad'}>{result.valid ? t('intact') : t('broken', { seq: result.brokenAtSeq ?? '?' })} {t('checked', { n: result.verifiedCount })}</p>}
      </Section>
      <Section title={t('events')}>
        {events.error && <p role="alert">{events.error}</p>}
        <Table caption={t('events')} head={[t('when'), t('who'), t('what'), t('result'), t('actions')]}
          rows={(events.data ?? []).map((e) => [when(e.occurredAt, lang), e.actor, plain(e.action), e.decision === 'DENY' ? `${t('denied')}: ${plain(e.reasonCode ?? '')}` : t('allowed'),
            <Link key={e.seq} className="btn small" to={paths.record('auditTrail', e.seq)}>{t('openRecord')}</Link>])} />
      </Section>
    </Page>
  );
}

export function AuditRecord({ id }: { id?: string }) {
  const { t, lang } = useSession();
  const seq = Number(id);
  const ev = useLoad(() => api<Row[]>('GET', `/audit/events?afterSeq=${Math.max(0, seq - 1)}&limit=1`), [id]);
  const e = ev.data?.find((x) => x.seq === seq);
  return (
    <Page areaKey="auditTrail" kind="record" title={t('recordTitle', { area: t('nav.auditTrail') })} recordLabel={e ? `#${e.seq}` : undefined}>
      {ev.data && !e && <p role="alert">{t('recordMissing')}</p>}
      {e && <Section title={plain(e.action)}>
        <dl className="facts">
          <dt>{t('eventNo')}</dt><dd>{e.seq}</dd><dt>{t('when')}</dt><dd>{when(e.occurredAt, lang)}</dd><dt>{t('who')}</dt><dd>{e.actor}</dd>
          <dt>{t('what')}</dt><dd>{plain(e.action)}</dd><dt>{t('grantPurpose')}</dt><dd>{plain(e.purpose)}</dd>
          <dt>{t('result')}</dt><dd><StatusBadge text={e.decision === 'DENY' ? t('denied') : t('allowed')} tone={e.decision === 'DENY' ? 'danger' : 'success'} /> {e.reasonCode ? plain(e.reasonCode) : ''}</dd>
          <dt>{t('integrityDigest')}</dt><dd className="mono">{e.hash}</dd>
        </dl>
      </Section>}
    </Page>
  );
}

export function AuditReports() {
  const { t } = useSession();
  const cov = useLoad(() => api<Coverage>('GET', '/audit/coverage'));
  return (
    <Page areaKey="auditTrail" kind="reports" title={t('reportsTitle', { area: t('nav.auditTrail') })}>
      {cov.error && <p role="alert">{cov.error}</p>}
      <p className="muted">{t('sourceNote')}</p>
      {cov.data && <>
        <Section title={t('coverage')}><p>{t('allowed')}: {cov.data.allowed} · {t('denied')}: {cov.data.denied} · Σ {cov.data.total}</p>
          <p role="status" className={cov.data.integrity.valid ? 'ok' : 'bad'}>{cov.data.integrity.valid ? t('intact') : t('broken', { seq: cov.data.integrity.brokenAtSeq ?? '?' })} {t('checked', { n: cov.data.integrity.verifiedCount })}</p></Section>
        <Section title={t('what')}><Table caption={t('what')} head={[t('what'), '#']} rows={Object.entries(cov.data.byAction).map(([k, v]) => [plain(k), String(v)])} /></Section>
      </>}
    </Page>
  );
}
