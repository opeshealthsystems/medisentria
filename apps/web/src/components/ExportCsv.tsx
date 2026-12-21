import { useState } from 'react';
import { Download } from 'lucide-react';
import { downloadExport, explain } from '../api';
import { useSession } from '../session';

/** Governed report export button: the server applies the same scope, gate and small-cell suppression as the on-screen report. */
export function ExportCsv({ path, filename }: { path: string; filename: string }) {
  const { t, lang } = useSession();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  return (
    <p>
      <button type="button" className="btn" disabled={busy} onClick={async () => {
        setBusy(true); setError(null);
        try { await downloadExport(path, filename); } catch (e) { setError(`${t('exportFailed')} ${explain(e, lang)}`); } finally { setBusy(false); }
      }}><Download size={16} strokeWidth={2} aria-hidden="true" focusable="false" />{t('exportCsv')}</button>
      {error && <span role="alert" className="error"> {error}</span>}
    </p>
  );
}
