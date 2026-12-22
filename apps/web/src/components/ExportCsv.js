import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { useState } from 'react';
import { Download } from 'lucide-react';
import { downloadExport, explain } from '../api';
import { useSession } from '../session';
/** Governed report export button: the server applies the same scope, gate and small-cell suppression as the on-screen report. */
export function ExportCsv({ path, filename }) {
    const { t, lang } = useSession();
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState(null);
    return (_jsxs("p", { children: [_jsxs("button", { type: "button", className: "btn", disabled: busy, onClick: async () => {
                    setBusy(true);
                    setError(null);
                    try {
                        await downloadExport(path, filename);
                    }
                    catch (e) {
                        setError(`${t('exportFailed')} ${explain(e, lang)}`);
                    }
                    finally {
                        setBusy(false);
                    }
                }, children: [_jsx(Download, { size: 16, strokeWidth: 2, "aria-hidden": "true", focusable: "false" }), t('exportCsv')] }), error && _jsxs("span", { role: "alert", className: "error", children: [" ", error] })] }));
}
