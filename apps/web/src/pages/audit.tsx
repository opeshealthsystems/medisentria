import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api';
import { Async, Section, StatusBadge, Table, useAction, when } from '../components/ui';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { actionText, reasonText } from '../codes';
import { paths } from '../routes';
import { label, PURPOSE_LABELS } from '../labels';
import { useSession } from '../session';

interface Row { seq: number; actor: string; action: string; resourceType: string; decision: string; reasonCode: string | null; purpose: string; occurredAt: string; hash: string }
interface Verification { valid: boolean; verifiedCount: number; brokenAtSeq: number | null }
interface Coverage { total: number; allowed: number; denied: number; byAction: Record<string, number>; integrity: Verification }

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
        <Async load={events}>{(list) => (
        <Table caption={t('events')} head={[t('when'), t('who'), t('what'), t('result'), t('actions')]}
          rows={list.map((e) => [when(e.occurredAt, lang), e.actor, actionText(e.action, lang), e.decision === 'DENY' ? `${t('denied')}: ${reasonText(e.reasonCode, lang)}` : t('allowed'),
            <Link key={e.seq} className="btn small" to={paths.record('auditTrail', e.seq)}>{t('openRecord')}</Link>])} />
        )}</Async>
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
      <Async load={ev}>{() => !e ? <p role="alert">{t('recordMissing')}</p> : null}</Async>
      {e && <Section title={actionText(e.action, lang)}>
        <dl className="facts">
          <dt>{t('eventNo')}</dt><dd>{e.seq}</dd><dt>{t('when')}</dt><dd>{when(e.occurredAt, lang)}</dd><dt>{t('who')}</dt><dd>{e.actor}</dd>
          <dt>{t('what')}</dt><dd>{actionText(e.action, lang)}</dd><dt>{t('grantPurpose')}</dt><dd>{label(PURPOSE_LABELS, e.purpose, lang)}</dd>
          <dt>{t('result')}</dt><dd><StatusBadge text={e.decision === 'DENY' ? t('denied') : t('allowed')} tone={e.decision === 'DENY' ? 'danger' : 'success'} /> {e.reasonCode ? reasonText(e.reasonCode, lang) : ''}</dd>
          <dt>{t('integrityDigest')}</dt><dd className="mono">{e.hash}</dd>
        </dl>
      </Section>}
    </Page>
  );
}

export function AuditReports() {
  const { t, lang } = useSession();
  const cov = useLoad(() => api<Coverage>('GET', '/audit/coverage'));
  return (
    <Page areaKey="auditTrail" kind="reports" title={t('reportsTitle', { area: t('nav.auditTrail') })}>
      <p className="muted">{t('sourceNote')}</p>
      <Async load={cov}>{(c) => <>
        <Section title={t('coverage')}><p>{t('allowed')}: {c.allowed} · {t('denied')}: {c.denied} · Σ {c.total}</p>
          <p role="status" className={c.integrity.valid ? 'ok' : 'bad'}>{c.integrity.valid ? t('intact') : t('broken', { seq: c.integrity.brokenAtSeq ?? '?' })} {t('checked', { n: c.integrity.verifiedCount })}</p></Section>
        <Section title={t('what')}><Table caption={t('what')} head={[t('what'), '#']} rows={Object.entries(c.byAction).map(([k, v]) => [actionText(k, lang), String(v)])} /></Section>
      </>}</Async>
    </Page>
  );
}
