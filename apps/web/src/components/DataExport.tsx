import { useState, type ReactNode } from 'react';
import { api, apiText } from '../api';
import type { Key } from '../i18n';
import { label, STATE_LABELS } from '../labels';
import { useSession } from '../session';
import { recipientRef, recipientValid } from './ReportExport';
import { Async, Field, Form, Pager, Section, StatusBadge, Table, toneOf, useAction, useRequestKey, when } from './ui';
import { usePagedList } from './usePagedList';

interface Row { exportId: string; kind: string; selection: string; recipientRef: string; rowCount: number; contentHash: string; requestedBy: string; requestedAt: string; state: string; decidedBy: string | null; mine: boolean }
export type DataExportKind = 'ACCOUNT_SECURITY' | 'TEAM_ACCESS' | 'ADMINISTRATIVE_AREAS' | 'CODE_SETS';
const FILE: Record<DataExportKind, string> = { ACCOUNT_SECURITY: 'account-security-events', TEAM_ACCESS: 'team-access-register', ADMINISTRATIVE_AREAS: 'administrative-areas', CODE_SETS: 'code-set-changes' };

/** What was chosen, in words; named gives the words for a value that is only a reference (a release). */
export function selectionText(selection: string, t: (k: Key) => string, named?: (value: string) => string | undefined): string {
  if (!selection) return t('dxAll');
  return selection.split(';').map((p) => { const [k, v] = p.split('='); return `${t(`dxSel.${k}` as Key)}: ${named?.(v) ?? v}`; }).join(', ');
}

/**
 * Row-level export of a register: someone asks for the file and names its recipient, a second person releases it, then it can be downloaded. children: the fields that choose the rows;
 * selection: their values (null while the choice is incomplete).
 */
export function DataExport({ kind, selection, canRequest, canDecide, children, named }: { kind: DataExportKind; selection: Record<string, string> | null; canRequest: boolean; canDecide: boolean; children?: ReactNode; named?: (value: string) => string | undefined }) {
  const { t, lang } = useSession();
  const list = usePagedList<Row>(canRequest || canDecide ? `/data-exports?kind=${kind}` : null);
  const step = useAction();
  const key = useRequestKey();
  const [recipient, setRecipient] = useState('');
  const [approval, setApproval] = useState('');
  if (!canRequest && !canDecide) return null;
  const rows = list.data ?? [];
  const wrong = recipient.trim() !== '' && !recipientValid(recipient);
  const ask = async () => {
    if (!selection || !recipientValid(recipient)) return;
    const body = { kind, recipientRef: recipientRef(recipient), ...selection };
    if (await step.run(() => api<Row>('POST', '/data-exports', { exportId: key.forContent(body), ...body }))) { key.done(); setRecipient(''); list.reload(); }
  };
  const decide = async (r: Row, decision: 'APPROVE' | 'REJECT') => { if (await step.run(() => api<Row>('POST', `/data-exports/${encodeURIComponent(r.exportId)}/decision`, { decision, approvalRef: approval }))) list.reload(); };
  const download = async (r: Row) => {
    const text = await step.run(() => apiText(`/foundation/data-exports/${encodeURIComponent(r.exportId)}/download`));
    if (!text) return;
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
    const a = document.createElement('a'); a.href = url; a.download = `${FILE[kind]}.csv`; a.click(); URL.revokeObjectURL(url);
  };
  return (
    <Section title={t('dxTitle')}>
      <p className="muted">{t('dxHelp')}</p>
      {canRequest && (
        <Form busy={step.busy || wrong || !selection} submitLabel={t('dxAsk')} onSubmit={ask}>
          {children}
          <Field label={t('exRecipient')} hint={t('exRecipientHint')}>{(id) => <input id={id} value={recipient} onChange={(e) => setRecipient(e.target.value)} required maxLength={200} aria-invalid={wrong || undefined} />}</Field>
        </Form>)}
      {wrong && <p role="alert" className="error">{t('exRecipientWrong')}</p>}
      {canDecide && rows.some((r) => r.state === 'REQUESTED' && !r.mine) && <Field label={t('auApprovalRef')}>{(id) => <input id={id} value={approval} onChange={(e) => setApproval(e.target.value)} pattern="[A-Za-z0-9_.:/#\-]{1,200}" />}</Field>}
      {step.status}
      <Async load={list}>{(all) => all.length === 0 ? <p className="muted">{t('dxNone')}</p> : (
        <Table paged caption={t('dxTitle')} head={[t('dxAsked'), t('dxFor'), t('dxChoice'), t('dxRows'), t('auState'), t('actions')]} numeric={[3]}
          rows={all.map((r) => [`${when(r.requestedAt, lang)} · ${r.requestedBy}`, r.recipientRef, selectionText(r.selection, t, named), String(r.rowCount), <StatusBadge key="s" text={label(STATE_LABELS, r.state, lang)} tone={toneOf(r.state)} />,
            r.state === 'APPROVED' && canRequest ? <button key="d" type="button" className="btn small" style={{ whiteSpace: 'nowrap' }} disabled={step.busy} onClick={() => download(r)}>{t('auDownload')}</button>
              : r.state !== 'REQUESTED' ? '' : r.mine ? <span key="m" className="muted">{t('dxWaiting')}</span>
                : !canDecide ? '' : <span key="x" className="row-actions">
                  <button type="button" className="btn small" disabled={!approval || step.busy} onClick={() => decide(r, 'APPROVE')}>{t('auApprove')}</button>
                  <button type="button" className="btn small" disabled={!approval || step.busy} onClick={() => decide(r, 'REJECT')}>{t('auReject')}</button></span>])} />)}</Async>
      <Pager list={list} count={rows.length} />
    </Section>
  );
}
