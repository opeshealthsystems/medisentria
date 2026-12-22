import { Download } from 'lucide-react';
import { ApiError, getToken } from '../api';
import { useAction } from './ui';
import { useSession } from '../session';
import type { Key } from '../i18n';
import { getConfig } from '../runtimeConfig';

/** Fetches the CSV once; any failure (network or HTTP) is raised as an ApiError from that single response. */
export async function fetchReportCsv(path: string, fetcher: typeof fetch = fetch): Promise<Blob> {
  const token = typeof sessionStorage === 'undefined' ? '' : (getToken() ?? '');
  let r: Response;
  try { r = await fetcher(`${getConfig().apiBase}/api/v1${path}`, { headers: { Authorization: `Bearer ${token}` } }); }
  catch { throw new ApiError(0, 'NETWORK'); }
  if (!r.ok) {
    let reason = '';
    try { const j = await r.json(); reason = String(j.reason ?? j.message ?? j.detail ?? ''); } catch { /* no body */ }
    throw new ApiError(r.status, reason);
  }
  try { return await r.blob(); } catch { throw new ApiError(0, 'NETWORK'); }
}

/** Downloads the aggregate CSV of a report. The server applies the same suppression and records the export. */
export function ReportExport({ path, filename, label = 'reportExportCsv', help = 'reportExportHelp' }: { path: string; filename: string; label?: Key; help?: Key }) {
  const { t } = useSession();
  const step = useAction();
  const download = () => step.run(async () => {
    const url = URL.createObjectURL(await fetchReportCsv(path));
    const a = document.createElement('a'); a.href = url; a.download = filename; a.click(); URL.revokeObjectURL(url);
  });
  return (
    <div className="actions">
      <p className="muted">{t(help)}</p>
      <button type="button" className="btn" onClick={() => { void download(); }} disabled={step.busy}><Download size={16} strokeWidth={2} aria-hidden="true" focusable="false" />{t(label)}</button>
      {step.status}
    </div>
  );
}
