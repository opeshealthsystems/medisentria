import { getConfig } from './runtimeConfig';
import { translate, type Lang } from './i18n';
import { reasonText } from './codes';

const TOKEN_KEY = 'medisentria.token';
export const getToken = (): string | null => sessionStorage.getItem(TOKEN_KEY);
export const setToken = (t: string | null) => (t ? sessionStorage.setItem(TOKEN_KEY, t) : sessionStorage.removeItem(TOKEN_KEY));

export class ApiError extends Error {
  constructor(public status: number, public reason: string) { super(`${status} ${reason}`); }
}

/** The server refused a sensitive action because the person has no recent two-step sign-in. */
export const isStepUpRequired = (e: unknown): boolean => e instanceof ApiError && e.status === 403 && e.reason === 'STEP_UP_REQUIRED';

/** Where the API lives: the same address as the app unless config.js sets apiBase. */
const v1 = (): string => getConfig().apiBase + '/api/v1';
const foundation = (): string => v1() + '/foundation';

/** Top-level API families served at /api/v1/<family>/...; everything else (including account security at /identity/report etc.) is a foundation endpoint. */
const TOP_LEVEL = ['/surveillance/', '/episodes/', '/snapshot', '/support/', '/emergencies/', '/logistics/', '/programmes/', '/reports/', '/dashboard/', '/synchronisation/',
  '/administration/', '/integrations/', '/documents', '/analytics/', '/governance/', '/community/', '/my-health', '/operations/', '/imports/',
  // Only patient identity lives under /api/v1/identity; account security (/identity/report, /identity/invitations, ...) is /api/v1/foundation/identity.
  '/identity/patients'];

/** Resolves a page-relative API path to the server URL. */
export function apiUrl(path: string): string {
  const top = TOP_LEVEL.some((p) => path.startsWith(p) && (p.endsWith('/') || p === '/documents' || p === '/my-health' || path.length === p.length || '/?'.includes(path[p.length])));
  return (top ? v1() : foundation()) + path;
}

/**
 * Session expiry while the app is in use. Every request shares one AbortController; a 401 on any call clears the token,
 * aborts every other in-flight request (so no page keeps rendering data from the ended session) and tells the session
 * provider, which sends the person to sign-in with a validated returnTo.
 */
let inflight = new AbortController();
let expiredHandler: (() => void) | null = null;
export const onSessionExpired = (handler: (() => void) | null): void => { expiredHandler = handler; };
export const requestSignal = (): AbortSignal => inflight.signal;
/** Called on any 401: ends the browser session once and cancels every request still running. */
export function sessionExpired(): void {
  const hadToken = getToken() !== null;
  setToken(null);
  inflight.abort();
  inflight = new AbortController();
  if (hadToken) sessionStorage.setItem('medisentria.notice', 'sessionEnded');
  expiredHandler?.();
}
/** Wraps fetch with the shared abort signal and the 401 handling. Aborted requests surface as 401, never as network failures. */
export async function authFetch(url: string, init: RequestInit = {}): Promise<Response> {
  const signal = inflight.signal;
  let response: Response;
  try {
    response = await fetch(url, { ...init, signal });
  } catch {
    // Only our own abort (the session ended) is a 401. A browser abort, for example leaving the page mid-request, is a
    // network failure: it must never end the session.
    if (signal.aborted) throw new ApiError(401, 'SESSION_ENDED');
    throw new ApiError(0, 'NETWORK');
  }
  if (response.status === 401) { sessionExpired(); throw new ApiError(401, 'SESSION_ENDED'); }
  return response;
}

export async function api<T>(method: 'GET' | 'POST', path: string, body?: unknown): Promise<T> {
  const response = await authFetch(apiUrl(path), {
      method,
      headers: { Authorization: `Bearer ${getToken() ?? ''}`, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  if (!response.ok) {
    let reason = '';
    try { const j = await response.json(); reason = String(j.reason ?? j.message ?? j.detail ?? ''); } catch { /* no body */ }
    throw new ApiError(response.status, reason);
  }
  return (response.status === 204 ? undefined : await response.json()) as T;
}

/** One page of a keyset-paged list: the array body plus the opaque cursor of the next page (X-Next-Cursor), or null at the end. */
export interface PageResult<T> { items: T[]; next: string | null }
/** filter (JSON): sent as a POST body, for a list whose filter may hold a name and so must stay out of the address. */
export async function apiPageBody<T>(path: string, filter?: string): Promise<{ body: T | null; next: string | null }> {
  const headers = { Authorization: `Bearer ${getToken() ?? ''}` };
  const response = await authFetch(apiUrl(path), filter === undefined ? { headers } : { method: 'POST', headers: { ...headers, 'Content-Type': 'application/json' }, body: filter });
  if (!response.ok) {
    let reason = '';
    try { const j = await response.json(); reason = String(j.reason ?? j.message ?? j.detail ?? ''); } catch { /* no body */ }
    throw new ApiError(response.status, reason);
  }
  let body: unknown = null;
  try { body = response.status === 204 ? [] : await response.json(); } catch { /* empty body */ }
  return { body: body as T | null, next: response.headers.get('X-Next-Cursor') };
}
/** A page whose body is an array. */
export async function apiPage<T>(path: string, filter?: string): Promise<PageResult<T>> {
  const r = await apiPageBody<unknown>(path, filter);
  return { items: Array.isArray(r.body) ? (r.body as T[]) : [], next: r.next };
}
/** Reads every page of a keyset-paged list (for a chooser that must offer every row, never only the first page). */
export async function apiAll<T>(path: string, maxPages = 200): Promise<T[]> {
  const all: T[] = [];
  let cursor: string | null = null;
  for (let i = 0; i < maxPages; i++) {
    const page: PageResult<T> = await apiPage<T>(pagedPath(path, cursor));
    all.push(...page.items);
    if (!page.next) break;
    cursor = page.next;
  }
  return all;
}

/** Appends the cursor and page-size parameters to a list path that may already carry a query string. */
export function pagedPath(path: string, cursor: string | null, limit?: number): string {
  const q = [cursor ? `cursor=${encodeURIComponent(cursor)}` : '', limit ? `limit=${limit}` : ''].filter(Boolean).join('&');
  return q ? `${path}${path.includes('?') ? '&' : '?'}${q}` : path;
}

/** Fetch a governed CSV export (server audits it) and hand it to the browser as a file. */
export async function downloadCsv(path: string, filename: string): Promise<string> {
  const response = await authFetch(((path.startsWith('/governance/')) ? v1() : foundation()) + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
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
  const response = await authFetch(v1() + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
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
  // Some refusals (a plain invalid value) carry no reason code: never print an empty one.
  if ((error.status === 400 || error.status === 422) && !error.reason) return translate(lang, 'errRejectedNoReason');
  switch (error.status) {
    case 0: return translate(lang, 'errNetwork');
    case 401: return translate(lang, 'sessionEnded');
    // Two-step sign-in is mentioned only when that is the actual reason: otherwise it sends people to retry something their role never allows.
    case 403: return translate(lang, error.reason === 'STEP_UP_REQUIRED' ? 'errStepUp' : 'errDenied');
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

/** The name the identity provider gave for this person, for greeting them. Shown only, never used to decide anything; the account identifier stays what records carry. */
export function decodeName(token: string | null): string | null {
  try {
    const bytes = Uint8Array.from(atob(token!.split('.')[1].replaceAll('-', '+').replaceAll('_', '/')), (c) => c.charCodeAt(0));
    const j = JSON.parse(new TextDecoder().decode(bytes));
    return [j.name, j.preferred_username].find((v): v is string => typeof v === 'string' && v.trim() !== '' && v.length <= 120)?.trim() ?? null;
  } catch { return null; }
}

/** Downloads a server-generated, already-gated and suppressed report export. The server re-checks access on every call. */
export async function downloadExport(path: string, filename: string): Promise<void> {
  const response = await authFetch(v1() + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
  if (!response.ok) throw new ApiError(response.status, '');
  const url = URL.createObjectURL(await response.blob());
  const a = document.createElement('a');
  a.href = url; a.download = filename; a.rel = 'noopener';
  document.body.appendChild(a); a.click(); a.remove();
  URL.revokeObjectURL(url);
}
