import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api, apiText } from '../api';
import { Async, Field, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice } from '../components/ui';
import type { Key } from '../i18n';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { actionText, reasonText } from '../codes';
import { paths } from '../routes';
import { label, PURPOSE_LABELS } from '../labels';
import { useSession } from '../session';

interface Row { seq: number; actor: string; action: string; resourceType: string; decision: string; reasonCode: string | null; purpose: string; occurredAt: string; hash: string }
interface Verification { valid: boolean; verifiedCount: number; brokenAtSeq: number | null }
interface Exp { exportId: string; recipientRef: string; periodStart: string; periodEnd: string; firstSeq: number; lastSeq: number; contentHash: string; requestedBy: string; state: 'REQUESTED' | 'APPROVED' | 'REJECTED'; decidedBy: string | null }
const REFRE = '[A-Za-z0-9_.:/#\\-]{1,200}';

/** Date inputs (YYYY-MM-DD, end inclusive) to the server's half-open UTC instant period, or null when incomplete or reversed. */
export function periodFromDates(from: string, to: string): { start: string; end: string } | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !/^\d{4}-\d{2}-\d{2}$/.test(to)) return null;
  const start = new Date(`${from}T00:00:00Z`), end = new Date(`${to}T00:00:00Z`);
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) return null;
  end.setUTCDate(end.getUTCDate() + 1);
  return end > start ? { start: start.toISOString(), end: end.toISOString() } : null;
}

/** Download path for apiText, which prefixes only /api/v1: the controller lives under /api/v1/foundation/audit. */
export function exportDownloadPath(exportId: string): string { return `/foundation/audit/exports/${encodeURIComponent(exportId)}/download`; }

/** Which actions the page offers for an export; the server still checks each one (role, step-up, requester never approves). */
export function exportActions(e: Pick<Exp, 'state' | 'requestedBy'>, me: string | undefined, canDecide: boolean): ('download' | 'decide')[] {
  if (e.state === 'APPROVED') return ['download'];
  if (e.state === 'REQUESTED' && canDecide && e.requestedBy !== me) return ['decide'];
  return [];
}

interface Coverage { total: number; allowed: number; denied: number; byAction: Record<string, number>; integrity: Verification }

export function AuditWorkspace() {
  const { t, lang } = useSession();
  const events = useLoad(() => api<Row[]>('GET', '/audit/events?limit=50'));
  const [from, setFrom] = useState(''); const [to, setTo] = useState(''); const [decision, setDecision] = useState('');
  const filter = useAction();
  const [filtered, setFiltered] = useState<Row[] | null>(null);
  const period = periodFromDates(from, to);
  const verify = useAction();
  const [result, setResult] = useState<Verification | null>(null);
  return (
    <Page areaKey="auditTrail" kind="workspace" title={t('nav.auditTrail')} description={t('desc.auditTrail')}>
      <Section title={t('verify')}>
        <button className="btn primary" disabled={verify.busy} onClick={async () => { const v = await verify.run(() => api<Verification>('GET', '/audit/verification')); if (v) setResult(v); }}>{t('verify')}</button>
        {verify.status}
        {result && <p role="status"><StatusBadge tone={result.valid ? 'success' : 'danger'} text={`${result.valid ? t('intact') : t('broken', { seq: result.brokenAtSeq ?? '?' })} ${t('checked', { n: result.verifiedCount })}`} /></p>}
      </Section>
      <Section title={t('auFilter')}>
        <Form busy={filter.busy} submitLabel={t('auApply')} onSubmit={async () => { if (!period) return; const r = await filter.run(() => api<Row[]>('GET', `/audit/search?from=${encodeURIComponent(period.start)}&to=${encodeURIComponent(period.end)}${decision ? `&decision=${decision}` : ''}&limit=200`)); if (r) setFiltered(r); }}>
          <Field label={t('auFrom')}>{(fid) => <input id={fid} type="date" value={from} onChange={(e) => setFrom(e.target.value)} required />}</Field>
          <Field label={t('auTo')}>{(fid) => <input id={fid} type="date" value={to} onChange={(e) => setTo(e.target.value)} required />}</Field>
          <Field label={t('auDecision')}>{(fid) => <select id={fid} value={decision} onChange={(e) => setDecision(e.target.value)}><option value="">{t('auAny')}</option><option value="ALLOW">{t('allowed')}</option><option value="DENY">{t('denied')}</option></select>}</Field>
        </Form>
        {filter.status}
      </Section>
      <Section title={t('events')}>
        <Async load={events}>{(loaded) => { const list = filtered ?? loaded; return (
        <Table caption={t('events')} head={[t('when'), t('who'), t('what'), t('result'), t('actions')]}
          rows={list.map((e) => [when(e.occurredAt, lang), e.actor, actionText(e.action, lang), e.decision === 'DENY' ? `${t('denied')}: ${reasonText(e.reasonCode, lang)}` : t('allowed'),
            <Link key={e.seq} className="btn small" to={paths.record('auditTrail', e.seq)}>{t('openRecord')}</Link>])} />
        ); }}</Async>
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
          <p role="status"><StatusBadge tone={c.integrity?.valid ? 'success' : 'danger'} text={`${c.integrity?.valid ? t('intact') : t('broken', { seq: c.integrity?.brokenAtSeq ?? '?' })} ${t('checked', { n: c.integrity?.verifiedCount })}`} /></p></Section>
        <Section title={t('what')}><Table caption={t('what')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={Object.entries(c.byAction ?? {}).map(([k, v]) => [actionText(k, lang), String(v)])} /></Section>
      </>}</Async>
      <EvidenceExports />
    </Page>
  );
}

function EvidenceExports() {
  const { t, can, lang, subject } = useSession();
  const canRequest = can('audit-trail.export.request'), canDecide = can('audit-trail.export.decide');
  const list = useLoad(() => (canRequest ? api<Exp[]>('GET', '/audit/exports') : Promise.resolve([] as Exp[])), [canRequest]);
  const step = useAction();
  const key = useRequestKey();
  const [cur, setCur] = useState<Exp[] | null>(null);
  const [from, setFrom] = useState(''); const [to, setTo] = useState('');
  const [recipient, setRecipient] = useState(''); const [approval, setApproval] = useState('');
  const rows = cur ?? list.data ?? [];
  const reload = async () => { const r = await step.run(() => api<Exp[]>('GET', '/audit/exports')); if (r) setCur(r); };
  const decide = async (e: Exp, decision: 'APPROVE' | 'REJECT') => { if (await step.run(() => api<Exp>('POST', `/audit/exports/${encodeURIComponent(e.exportId)}/decision`, { decision, approvalRef: approval }))) await reload(); };
  const download = async (e: Exp) => {
    const text = await step.run(() => apiText(exportDownloadPath(e.exportId)));
    if (text === undefined || text === null) return;
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
    const a = document.createElement('a'); a.href = url; a.download = `audit-evidence-${e.exportId}.csv`; a.click(); URL.revokeObjectURL(url);
  };
  if (!canRequest) return null;
  const period = periodFromDates(from, to);
  return (
    <Section title={t('auExports')}>
      <Notice kind="info" role="note">{t('auExportNote')}</Notice>
      <Form busy={step.busy} submitLabel={t('auExportRequest')} onSubmit={async () => {
        if (!period) return;
        const r = await step.run(() => api<Exp>('POST', '/audit/exports', { exportId: key.forContent({ period, recipient }), periodStart: period.start, periodEnd: period.end, recipientRef: recipient }));
        if (r) { key.done(); setRecipient(''); await reload(); }
      }}>
        <Field label={t('auFrom')}>{(fid) => <input id={fid} type="date" value={from} onChange={(e) => setFrom(e.target.value)} required />}</Field>
        <Field label={t('auTo')}>{(fid) => <input id={fid} type="date" value={to} onChange={(e) => setTo(e.target.value)} required />}</Field>
        <Field label={t('auRecipient')}>{(fid) => <input id={fid} value={recipient} onChange={(e) => setRecipient(e.target.value)} required pattern={REFRE} />}</Field>
      </Form>
      {canDecide && rows.some((e) => e.state === 'REQUESTED') && <Field label={t('auApprovalRef')}>{(fid) => <input id={fid} value={approval} onChange={(e) => setApproval(e.target.value)} pattern={REFRE} />}</Field>}
      {step.status}
      {rows.length === 0 ? <p className="muted">{t('none')}</p> : (
        <Table caption={t('auExports')} head={[t('auRecipient'), t('auPeriod'), t('auEntries'), t('auState'), t('auRequestedBy'), t('auDecidedBy'), t('integrityDigest'), t('actions')]}
          rows={rows.map((e) => {
            const acts = exportActions(e, subject ?? undefined, canDecide);
            return [e.recipientRef, `${when(e.periodStart, lang)} – ${when(e.periodEnd, lang)}`, `${e.firstSeq}–${e.lastSeq}`, t(`aus.${e.state}` as Key), e.requestedBy, e.decidedBy ?? '—', e.contentHash.slice(0, 12),
              acts.includes('download') ? <button key="d" className="btn small" disabled={step.busy} onClick={() => download(e)}>{t('auDownload')}</button>
                : acts.includes('decide') ? (
                  <span key="x" className="row-actions">
                    <button className="btn small" disabled={!approval || step.busy} onClick={() => decide(e, 'APPROVE')}>{t('auApprove')}</button>
                    <button className="btn small" disabled={!approval || step.busy} onClick={() => decide(e, 'REJECT')}>{t('auReject')}</button>
                  </span>) : ''];
          })} />)}
    </Section>
  );
}
