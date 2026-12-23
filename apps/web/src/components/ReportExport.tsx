import { Download } from 'lucide-react';
import { ApiError, getToken } from '../api';
import { useState } from 'react';
import { Field, FilterBar, useAction } from './ui';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { getConfig } from '../runtimeConfig';

/** The reference the server accepts for who receives a file: accents are dropped and spaces become hyphens, so "Ministère de la Santé" can be typed as it is said. */
export const recipientRef = (typed: string): string => typed.normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().replace(/[\s’']+/g, '-');
const VALID_RECIPIENT = /^[A-Za-z0-9_.:/#-]{1,200}$/;
export const recipientValid = (typed: string): boolean => VALID_RECIPIENT.test(recipientRef(typed));

/** Fetches the CSV once, naming its recipient; any failure (network or HTTP) is raised as an ApiError from that single response. */
export async function fetchReportCsv(path: string, recipient: string, fetcher: typeof fetch = fetch): Promise<Blob> {
  const token = typeof sessionStorage === 'undefined' ? '' : (getToken() ?? '');
  let r: Response;
  try { r = await fetcher(`${getConfig().apiBase}/api/v1${path}`, { headers: { Authorization: `Bearer ${token}`, 'X-Export-Recipient': recipientRef(recipient) } }); }
  catch { throw new ApiError(0, 'NETWORK'); }
  if (!r.ok) {
    let reason = '';
    try { const j = await r.json(); reason = String(j.reason ?? j.message ?? j.detail ?? ''); } catch { /* no body */ }
    throw new ApiError(r.status, reason);
  }
  try { return await r.blob(); } catch { throw new ApiError(0, 'NETWORK'); }
}

/** Downloads the aggregate CSV of a report for a recipient the person names. The server applies the same suppression, writes the recipient, scope, period and rules into the file, and records the export. */
export function ReportExport({ path, filename, label = 'reportExportCsv', help = 'reportExportHelp' }: { path: string; filename: string; label?: Key; help?: Key }) {
  const { t } = useSession();
  const step = useAction();
  const [recipient, setRecipient] = useState('');
  const wrong = recipient.trim() !== '' && !recipientValid(recipient);
  const download = () => step.run(async () => {
    const url = URL.createObjectURL(await fetchReportCsv(path, recipient));
    const a = document.createElement('a'); a.href = url; a.download = filename; a.click(); URL.revokeObjectURL(url);
  });
  return (
    <div className="actions">
      <p className="muted">{t(help)}</p>
      <FilterBar onSubmit={(e) => { e.preventDefault(); if (recipientValid(recipient)) void download(); }}>
        <Field label={t('exRecipient')} hint={t('exRecipientHint')}>{(id) => <input id={id} value={recipient} onChange={(e) => setRecipient(e.target.value)} required maxLength={200} aria-invalid={wrong || undefined} />}</Field>
        <div className="row-actions"><button type="submit" className="btn" disabled={step.busy || wrong}><Download size={16} strokeWidth={2} aria-hidden="true" focusable="false" />{t(label)}</button></div>
      </FilterBar>
      {wrong && <p role="alert" className="error">{t('exRecipientWrong')}</p>}
      {step.status}
    </div>
  );
}
