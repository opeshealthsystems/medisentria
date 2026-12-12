import { translate, type Lang } from './i18n';
import { reasonText } from './codes';

const TOKEN_KEY = 'medisentria.token';
export const getToken = (): string | null => sessionStorage.getItem(TOKEN_KEY);
export const setToken = (t: string | null) => (t ? sessionStorage.setItem(TOKEN_KEY, t) : sessionStorage.removeItem(TOKEN_KEY));

export class ApiError extends Error {
  constructor(public status: number, public reason: string) { super(`${status} ${reason}`); }
}

const BASE = '/api/v1/foundation';

export async function api<T>(method: 'GET' | 'POST', path: string, body?: unknown): Promise<T> {
  let response: Response;
  try {
    response = await fetch(((path.startsWith('/surveillance/') || path.startsWith('/support/') || path.startsWith('/emergencies/') || path.startsWith('/logistics/') || path.startsWith('/programmes/') || path.startsWith('/reports/') || path.startsWith('/dashboard/') || path.startsWith('/synchronisation/') || path.startsWith('/administration/') || path.startsWith('/integrations/') || path.startsWith('/documents') || path.startsWith('/analytics/') || path.startsWith('/identity/') || path.startsWith('/governance/') || path.startsWith('/community/') || path.startsWith('/operations/') || path.startsWith('/imports/') || path.startsWith('/integrations/')) ? '/api/v1' : BASE) + path, {
      method,
      headers: { Authorization: `Bearer ${getToken() ?? ''}`, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'NETWORK');
  }
  if (!response.ok) {
    let reason = '';
    try { const j = await response.json(); reason = String(j.reason ?? j.message ?? j.detail ?? ''); } catch { /* no body */ }
    throw new ApiError(response.status, reason);
  }
  return (response.status === 204 ? undefined : await response.json()) as T;
}

/** Fetch a governed CSV export (server audits it) and hand it to the browser as a file. */
export async function downloadCsv(path: string, filename: string): Promise<string> {
  let response: Response;
  try {
    response = await fetch(((path.startsWith('/governance/')) ? '/api/v1' : BASE) + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
  } catch {
    throw new ApiError(0, 'NETWORK');
  }
  if (!response.ok) throw new ApiError(response.status, '');
  const text = await response.text();
  if (typeof URL.createObjectURL === 'function') {
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
    const a = document.createElement('a'); a.href = url; a.download = filename; a.click();
    URL.revokeObjectURL(url);
  }
  return text;
}

/** Fetches a governed file (for example an approved CSV export) as text, with the same authorisation and error handling as api(). */
export async function apiText(path: string): Promise<string> {
  let response: Response;
  try { response = await fetch('/api/v1' + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } }); } catch { throw new ApiError(0, 'NETWORK'); }
  if (!response.ok) {
    let reason = '';
    try { const j = await response.json(); reason = String(j.reason ?? j.message ?? j.detail ?? ''); } catch { /* no body */ }
    throw new ApiError(response.status, reason);
  }
  return response.text();
}

export function explain(error: unknown, lang: Lang): string {
  if (!(error instanceof ApiError)) return translate(lang, 'errNetwork');
  const reason = reasonText(error.reason, lang);
  switch (error.status) {
    case 0: return translate(lang, 'errNetwork');
    case 401: case 403: return translate(lang, 'errDenied');
    case 404: return translate(lang, 'errMissing');
    case 409: return translate(lang, 'errConflict', { reason });
    case 422: case 400: return translate(lang, 'errRejected', { reason });
    default: return translate(lang, 'errUnavailable');
  }
}

export function decodeSubject(token: string): string | null {
  try {
    const part = token.split('.')[1];
    const json = JSON.parse(atob(part.replaceAll('-', '+').replaceAll('_', '/')));
    return typeof json.sub === 'string' ? json.sub : null;
  } catch { return null; }
}

/** Downloads a server-generated, already-gated and suppressed report export. The server re-checks access on every call. */
export async function downloadExport(path: string, filename: string): Promise<void> {
  let response: Response;
  try {
    response = await fetch('/api/v1' + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
  } catch { throw new ApiError(0, 'NETWORK'); }
  if (!response.ok) throw new ApiError(response.status, '');
  const url = URL.createObjectURL(await response.blob());
  const a = document.createElement('a');
  a.href = url; a.download = filename; a.rel = 'noopener';
  document.body.appendChild(a); a.click(); a.remove();
  URL.revokeObjectURL(url);
}
