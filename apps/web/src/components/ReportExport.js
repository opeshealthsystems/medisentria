import { jsx as _jsx, jsxs as _jsxs } from "react/jsx-runtime";
import { Download } from 'lucide-react';
import { ApiError, getToken } from '../api';
import { useAction } from './ui';
import { useSession } from '../session';
/** Fetches the CSV once; any failure (network or HTTP) is raised as an ApiError from that single response. */
export async function fetchReportCsv(path, fetcher = fetch) {
    const token = typeof sessionStorage === 'undefined' ? '' : (getToken() ?? '');
    let r;
    try {
        r = await fetcher(`/api/v1${path}`, { headers: { Authorization: `Bearer ${token}` } });
    }
    catch {
        throw new ApiError(0, 'NETWORK');
    }
    if (!r.ok) {
        let reason = '';
        try {
            const j = await r.json();
            reason = String(j.reason ?? j.message ?? j.detail ?? '');
        }
        catch { /* no body */ }
        throw new ApiError(r.status, reason);
    }
    try {
        return await r.blob();
    }
    catch {
        throw new ApiError(0, 'NETWORK');
    }
}
/** Downloads the aggregate CSV of a programme report. The server applies the same suppression and records the export. */
export function ReportExport({ path, filename }) {
    const { t } = useSession();
    const step = useAction();
    const download = () => step.run(async () => {
        const url = URL.createObjectURL(await fetchReportCsv(path));
        const a = document.createElement('a');
        a.href = url;
        a.download = filename;
        a.click();
        URL.revokeObjectURL(url);
    });
    return (_jsxs("div", { className: "actions", children: [_jsx("p", { className: "muted", children: t('reportExportHelp') }), _jsxs("button", { type: "button", className: "btn", onClick: () => { void download(); }, disabled: step.busy, children: [_jsx(Download, { size: 16, strokeWidth: 2, "aria-hidden": "true", focusable: "false" }), t('reportExportCsv')] }), step.status] }));
}
