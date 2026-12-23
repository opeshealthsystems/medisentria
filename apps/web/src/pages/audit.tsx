import './pageWidgets.css';
import { GovernanceRequestSection } from './governanceRequests';
import { useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, apiText } from '../api';
import { Async, Field, FilterBar, Form, Section, StatusBadge, Table, useAction, useRequestKey, when, Notice, Pager } from '../components/ui';
import { usePagedList } from '../components/usePagedList';
import type { Key } from '../i18n';
import { ReportBoard, Mono, barsOf } from '../components/OpsBoard';
import { personText, readable } from './opsText';
import { Page } from '../components/Page';
import { useLoad } from '../components/useLoad';
import { actionText, reasonText } from '../codes';
import { paths } from '../routes';
import { label, PURPOSE_LABELS } from '../labels';
import { useSession } from '../session';

interface Row { seq: number; actor: string; action: string; resourceType: string; resourceRef: string; correlationId: string; decision: string; reasonCode: string | null; purpose: string; occurredAt: string; hash: string }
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

export interface RegisterFilter { from: string; to: string; actor: string; action: string; resourceType: string; decision: string }
export const EMPTY_FILTER: RegisterFilter = { from: '', to: '', actor: '', action: '', resourceType: '', decision: '' };

/** Query string for the newest-first register; the server applies every filter before its page cap. Null when the period is half-filled or reversed. */
export function registerQuery(f: RegisterFilter, beforeSeq: number | null, limit = 25): string | null {
  const q = new URLSearchParams();
  if (f.from || f.to) { const p = periodFromDates(f.from, f.to); if (!p) return null; q.set('from', p.start); q.set('to', p.end); }
  for (const k of ['actor', 'action', 'resourceType', 'decision'] as const) if (f[k].trim()) q.set(k, f[k].trim());
  if (beforeSeq !== null) q.set('beforeSeq', String(beforeSeq));
  q.set('limit', String(limit));
  return `/audit/register?${q.toString()}`;
}


/** Tolerate an empty or malformed response (e.g. [] or no body): treat it as an empty page rather than crash. */
export function asRegisterPage<R>(x: unknown): { items: R[]; nextBeforeSeq: number | null } {
  const o = x && typeof x === 'object' && !Array.isArray(x) ? (x as { items?: unknown; nextBeforeSeq?: unknown }) : {};
  return { items: Array.isArray(o.items) ? (o.items as R[]) : Array.isArray(x) ? (x as R[]) : [], nextBeforeSeq: typeof o.nextBeforeSeq === 'number' ? o.nextBeforeSeq : null };
}

export interface MorePages<R> { key: string; items: R[]; next: number | null }
/** Append an older page only if it was requested for the filter still applied; a response for an earlier filter is dropped. */
export function appendPage<R>(prev: MorePages<R> | null, requestKey: string, currentKey: string, page: { items: R[]; nextBeforeSeq: number | null }): MorePages<R> | null {
  if (requestKey !== currentKey) return prev;
  const base = prev && prev.key === currentKey ? prev.items : [];
  return { key: currentKey, items: [...base, ...(page.items ?? [])], next: page.nextBeforeSeq };
}

export function AuditWorkspace() {
  const { t, lang } = useSession();
  const [draft, setDraft] = useState<RegisterFilter>(EMPTY_FILTER);
  const [applied, setApplied] = useState<RegisterFilter>(EMPTY_FILTER);
  const first = useLoad(() => api<unknown>('GET', registerQuery(applied, null) ?? registerQuery(EMPTY_FILTER, null)!).then((x) => asRegisterPage<Row>(x)), [applied]);
  const [more, setMore] = useState<MorePages<Row> | null>(null);
  const appliedKey = registerQuery(applied, null) ?? '';
  const keyRef = useRef(appliedKey); keyRef.current = appliedKey;
  const page = useAction();
  const verify = useAction();
  const [result, setResult] = useState<Verification | null>(null);
  const set = (k: keyof RegisterFilter) => (e: { target: { value: string } }) => setDraft((d) => ({ ...d, [k]: e.target.value }));
  const cur = more && more.key === appliedKey ? more : null;
  const next = cur ? cur.next : first.data?.nextBeforeSeq ?? null;
  return (
    <Page areaKey="auditTrail" kind="workspace" title={t('nav.auditTrail')} description={t('desc.auditTrail')}>
      <ReportBoard<Coverage> areaKey="auditTrail" charts={(r) => [
        { title: t('opsAuditActions'), rows: barsOf(r.byAction, (k) => actionText(k, lang)) },
        { title: t('result'), rows: [{ label: t('allowed'), value: r.allowed, tone: 'ok' }, { label: t('denied'), value: r.denied, tone: 'act' }] }]} />
      <Section title={t('events')}>
        <FilterBar onSubmit={(e) => { e.preventDefault(); if (registerQuery(draft, null) === null) return; setMore(null); setApplied({ ...draft }); }}>
          <Field label={t('auFrom')}>{(fid) => <input id={fid} type="date" value={draft.from} onChange={set('from')} required={!!draft.to} />}</Field>
          <Field label={t('auTo')}>{(fid) => <input id={fid} type="date" value={draft.to} onChange={set('to')} required={!!draft.from} />}</Field>
          <Field label={t('auActor')}>{(fid) => <input id={fid} value={draft.actor} onChange={set('actor')} pattern="[A-Za-z0-9_.:\-]{1,255}" />}</Field>
          <Field label={t('auAction')}>{(fid) => <input id={fid} value={draft.action} onChange={set('action')} pattern="[A-Za-z0-9_.:\-]{1,100}" />}</Field>
          <Field label={t('auScope')}>{(fid) => <input id={fid} value={draft.resourceType} onChange={set('resourceType')} pattern="[A-Za-z0-9_.:\-]{1,100}" />}</Field>
          <Field label={t('auDecision')}>{(fid) => <select id={fid} value={draft.decision} onChange={set('decision')}><option value="">{t('auAny')}</option><option value="ALLOW">{t('allowed')}</option><option value="DENY">{t('denied')}</option></select>}</Field>
          <button type="submit" className="btn" disabled={first.loading}>{t('auApply')}</button>
        </FilterBar>
        <Async load={first}>{(loaded) => { const list = [...(loaded.items ?? []), ...(cur?.items ?? [])]; return (<>
          {list.length === 0 ? <p className="muted">{t('none')}</p> : (
          <Table caption={t('events')} head={[t('when'), t('who'), t('what'), t('result'), t('actions')]}
            rows={list.map((e) => [when(e.occurredAt, lang), <span key="a" title={e.actor}>{personText(e.actor)}</span>, actionText(e.action, lang), <StatusBadge key="d" text={e.decision === 'DENY' ? `${t('denied')}: ${reasonText(e.reasonCode, lang)}` : t('allowed')} tone={e.decision === 'DENY' ? 'danger' : 'success'} />,
              <Link key={e.seq} className="btn small" to={paths.record('auditTrail', e.seq)}>{t('openRecord')}</Link>])} />)}
          {next !== null && <button className="btn" disabled={page.busy} onClick={async () => {
            const requestKey = appliedKey;
            const r = await page.run(() => api<unknown>('GET', registerQuery(applied, next)!).then((x) => asRegisterPage<Row>(x)));
            if (r) setMore((m) => appendPage(m, requestKey, keyRef.current, r));
          }}>{t('auMore')}</button>}
          {page.status}
        </>); }}</Async>
      </Section>
      <GovernanceRequestSection />
      <Section title={t('verify')}>
        <button className="btn primary" disabled={verify.busy} onClick={async () => { const v = await verify.run(() => api<Verification>('GET', '/audit/verification')); if (v) setResult(v); }}>{t('verify')}</button>
        {verify.status}
        {result && <p role="status" className="audit-verdict"><StatusBadge tone={result.valid ? 'success' : 'danger'} text={`${result.valid ? t('intact') : t('broken', { seq: result.brokenAtSeq ?? '?' })} ${t('checked', { n: result.verifiedCount })}`} /></p>}
      </Section>
    </Page>
  );
}

export function AuditRecord({ id }: { id?: string }) {
  const { t, lang } = useSession();
  const seq = Number(id);
  const ev = useLoad(() => api<Row>('GET', `/audit/register/${encodeURIComponent(String(seq))}`), [id]);
  const e = ev.data;
  return (
    <Page areaKey="auditTrail" kind="record" title={t('recordTitle', { area: t('nav.auditTrail') })} recordLabel={e ? `#${e.seq}` : undefined}>
      <Async load={ev}>{() => null}</Async>
      {e && <Section title={actionText(e.action, lang)}>
        <dl className="facts across">
          <div><dt>{t('eventNo')}</dt><dd>{e.seq}</dd></div><div><dt>{t('when')}</dt><dd>{when(e.occurredAt, lang)}</dd></div><div><dt>{t('who')}</dt><dd>{e.actor}</dd></div>
          <div><dt>{t('what')}</dt><dd>{actionText(e.action, lang)}</dd></div><div><dt>{t('grantPurpose')}</dt><dd>{label(PURPOSE_LABELS, e.purpose, lang)}</dd></div>
          <div><dt>{t('auScope')}</dt><dd>{readable(e.resourceType)}</dd></div><div><dt>{t('auResourceRef')}</dt><dd><Mono>{e.resourceRef}</Mono></dd></div>
          <div><dt>{t('auCorrelation')}</dt><dd><Mono>{e.correlationId}</Mono></dd></div>
          <div><dt>{t('result')}</dt><dd><StatusBadge text={e.decision === 'DENY' ? t('denied') : t('allowed')} tone={e.decision === 'DENY' ? 'danger' : 'success'} /> {e.reasonCode ? reasonText(e.reasonCode, lang) : ''}</dd></div>
          <div><dt>{t('integrityDigest')}</dt><dd><Mono>{e.hash}</Mono></dd></div>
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
          <p role="status" className="audit-verdict"><StatusBadge tone={c.integrity?.valid ? 'success' : 'danger'} text={`${c.integrity?.valid ? t('intact') : t('broken', { seq: c.integrity?.brokenAtSeq ?? '?' })} ${t('checked', { n: c.integrity?.verifiedCount })}`} /></p></Section>
        <Section title={t('what')}><Table caption={t('what')} head={[t('sumItem'), t('sumCount')]} numeric={[1]} rows={Object.entries(c.byAction ?? {}).map(([k, v]) => [actionText(k, lang), String(v)])} /></Section>
      </>}</Async>
      <EvidenceExports />
    </Page>
  );
}

function EvidenceExports() {
  const { t, can, lang, subject } = useSession();
  const canRequest = can('audit-trail.export.request'), canDecide = can('audit-trail.export.decide');
  const list = usePagedList<Exp>(canRequest ? '/audit/exports' : null);
  const step = useAction();
  const key = useRequestKey();
  const [from, setFrom] = useState(''); const [to, setTo] = useState('');
  const [recipient, setRecipient] = useState(''); const [approval, setApproval] = useState('');
  const rows = list.data ?? [];
  const reload = async () => { list.reload(); };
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
      {list.error && <div role="alert" className="notice error">{list.error} <button className="btn small" onClick={list.reload}>{t('retry')}</button></div>}
      {list.loading && <p className="muted" role="status">{t('loading')}</p>}
      {!list.error && !list.loading && rows.length === 0 ? <p className="muted">{t('none')}</p> : rows.length === 0 ? null : (
        <Table paged caption={t('auExports')} head={[t('auRecipient'), t('auPeriod'), t('auEntries'), t('auState'), t('auRequestedBy'), t('auDecidedBy'), t('integrityDigest'), t('actions')]}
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
      <Pager list={list} count={rows.length} />
    </Section>
  );
}
