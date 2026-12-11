import { api, getToken } from '../api';
import { useAction } from './ui';
import { useSession } from '../session';

/** Downloads the aggregate CSV of a programme report. The server applies the same suppression and records the export. */
export function ReportExport({ path, filename }: { path: string; filename: string }) {
  const { t } = useSession();
  const step = useAction();
  const download = async () => {
    const r = await fetch(`/api/v1${path}`, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!r.ok) { await step.run(() => api('GET', path)); return; }
    const url = URL.createObjectURL(await r.blob());
    const a = document.createElement('a'); a.href = url; a.download = filename; a.click(); URL.revokeObjectURL(url);
  };
  return (
    <div className="actions">
      <p className="muted">{t('reportExportHelp')}</p>
      <button type="button" onClick={() => { void download(); }} disabled={step.busy}>{t('reportExportCsv')}</button>
      {step.status}
    </div>
  );
}
