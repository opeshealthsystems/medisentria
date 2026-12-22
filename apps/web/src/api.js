import { getConfig } from './runtimeConfig';
import { translate } from './i18n';
import { reasonText } from './codes';
const TOKEN_KEY = 'medisentria.token';
export const getToken = () => sessionStorage.getItem(TOKEN_KEY);
export const setToken = (t) => (t ? sessionStorage.setItem(TOKEN_KEY, t) : sessionStorage.removeItem(TOKEN_KEY));
export class ApiError extends Error {
    status;
    reason;
    constructor(status, reason) {
        super(`${status} ${reason}`);
        this.status = status;
        this.reason = reason;
    }
}
/** The server refused a sensitive action because the person has no recent two-step sign-in. */
export const isStepUpRequired = (e) => e instanceof ApiError && e.status === 403 && e.reason === 'STEP_UP_REQUIRED';
/** Where the API lives: the same address as the app unless config.js sets apiBase. */
const v1 = () => getConfig().apiBase + '/api/v1';
const foundation = () => v1() + '/foundation';
/** Top-level API families served at /api/v1/<family>/...; everything else (including account security at /identity/report etc.) is a foundation endpoint. */
const TOP_LEVEL = ['/surveillance/', '/episodes/', '/snapshot', '/support/', '/emergencies/', '/logistics/', '/programmes/', '/reports/', '/dashboard/', '/synchronisation/',
    '/administration/', '/integrations/', '/documents', '/analytics/', '/governance/', '/community/', '/operations/', '/imports/',
    // Only patient identity lives under /api/v1/identity; account security (/identity/report, /identity/invitations, ...) is /api/v1/foundation/identity.
    '/identity/patients'];
/** Resolves a page-relative API path to the server URL. */
export function apiUrl(path) {
    const top = TOP_LEVEL.some((p) => path.startsWith(p) && (p.endsWith('/') || p === '/documents' || path.length === p.length || '/?'.includes(path[p.length])));
    return (top ? v1() : foundation()) + path;
}
/**
 * Session expiry while the app is in use. Every request shares one AbortController; a 401 on any call clears the token,
 * aborts every other in-flight request (so no page keeps rendering data from the ended session) and tells the session
 * provider, which sends the person to sign-in with a validated returnTo.
 */
let inflight = new AbortController();
let expiredHandler = null;
export const onSessionExpired = (handler) => { expiredHandler = handler; };
export const requestSignal = () => inflight.signal;
/** Called on any 401: ends the browser session once and cancels every request still running. */
export function sessionExpired() {
    const hadToken = getToken() !== null;
    setToken(null);
    inflight.abort();
    inflight = new AbortController();
    if (hadToken)
        sessionStorage.setItem('medisentria.notice', 'sessionEnded');
    expiredHandler?.();
}
/** Wraps fetch with the shared abort signal and the 401 handling. Aborted requests surface as 401, never as network failures. */
export async function authFetch(url, init = {}) {
    const signal = inflight.signal;
    let response;
    try {
        response = await fetch(url, { ...init, signal });
    }
    catch {
        // Only our own abort (the session ended) is a 401. A browser abort, for example leaving the page mid-request, is a
        // network failure: it must never end the session.
        if (signal.aborted)
            throw new ApiError(401, 'SESSION_ENDED');
        throw new ApiError(0, 'NETWORK');
    }
    if (response.status === 401) {
        sessionExpired();
        throw new ApiError(401, 'SESSION_ENDED');
    }
    return response;
}
export async function api(method, path, body) {
    const response = await authFetch(apiUrl(path), {
        method,
        headers: { Authorization: `Bearer ${getToken() ?? ''}`, ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
        body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (!response.ok) {
        let reason = '';
        try {
            const j = await response.json();
            reason = String(j.reason ?? j.message ?? j.detail ?? '');
        }
        catch { /* no body */ }
        throw new ApiError(response.status, reason);
    }
    return (response.status === 204 ? undefined : await response.json());
}
export async function apiPageBody(path) {
    const response = await authFetch(apiUrl(path), { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!response.ok) {
        let reason = '';
        try {
            const j = await response.json();
            reason = String(j.reason ?? j.message ?? j.detail ?? '');
        }
        catch { /* no body */ }
        throw new ApiError(response.status, reason);
    }
    let body = null;
    try {
        body = response.status === 204 ? [] : await response.json();
    }
    catch { /* empty body */ }
    return { body: body, next: response.headers.get('X-Next-Cursor') };
}
/** A page whose body is an array. */
export async function apiPage(path) {
    const r = await apiPageBody(path);
    return { items: Array.isArray(r.body) ? r.body : [], next: r.next };
}
/** Reads every page of a keyset-paged list (for a chooser that must offer every row, never only the first page). */
export async function apiAll(path, maxPages = 200) {
    const all = [];
    let cursor = null;
    for (let i = 0; i < maxPages; i++) {
        const page = await apiPage(pagedPath(path, cursor));
        all.push(...page.items);
        if (!page.next)
            break;
        cursor = page.next;
    }
    return all;
}
/** Appends the cursor and page-size parameters to a list path that may already carry a query string. */
export function pagedPath(path, cursor, limit) {
    const q = [cursor ? `cursor=${encodeURIComponent(cursor)}` : '', limit ? `limit=${limit}` : ''].filter(Boolean).join('&');
    return q ? `${path}${path.includes('?') ? '&' : '?'}${q}` : path;
}
/** Fetch a governed CSV export (server audits it) and hand it to the browser as a file. */
export async function downloadCsv(path, filename) {
    const response = await authFetch(((path.startsWith('/governance/')) ? v1() : foundation()) + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!response.ok)
        throw new ApiError(response.status, '');
    const text = await response.text();
    if (typeof URL.createObjectURL === 'function') {
        const url = URL.createObjectURL(new Blob([text], { type: 'text/csv' }));
        const a = document.createElement('a');
        a.href = url;
        a.download = filename;
        a.click();
        URL.revokeObjectURL(url);
    }
    return text;
}
/** Fetches a governed file (for example an approved CSV export) as text, with the same authorisation and error handling as api(). */
export async function apiText(path) {
    const response = await authFetch(v1() + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!response.ok) {
        let reason = '';
        try {
            const j = await response.json();
            reason = String(j.reason ?? j.message ?? j.detail ?? '');
        }
        catch { /* no body */ }
        throw new ApiError(response.status, reason);
    }
    return response.text();
}
export function explain(error, lang) {
    if (!(error instanceof ApiError))
        return translate(lang, 'errNetwork');
    const reason = reasonText(error.reason, lang);
    switch (error.status) {
        case 0: return translate(lang, 'errNetwork');
        case 401: return translate(lang, 'sessionEnded');
        // Two-step sign-in is mentioned only when that is the actual reason: otherwise it sends people to retry something their role never allows.
        case 403: return translate(lang, error.reason === 'STEP_UP_REQUIRED' ? 'errStepUp' : 'errDenied');
        case 404: return translate(lang, 'errMissing');
        case 409: return translate(lang, 'errConflict', { reason });
        case 422:
        case 400: return translate(lang, 'errRejected', { reason });
        default: return translate(lang, 'errUnavailable');
    }
}
export function decodeSubject(token) {
    try {
        const part = token.split('.')[1];
        const json = JSON.parse(atob(part.replaceAll('-', '+').replaceAll('_', '/')));
        return typeof json.sub === 'string' ? json.sub : null;
    }
    catch {
        return null;
    }
}
/** Downloads a server-generated, already-gated and suppressed report export. The server re-checks access on every call. */
export async function downloadExport(path, filename) {
    const response = await authFetch(v1() + path, { headers: { Authorization: `Bearer ${getToken() ?? ''}` } });
    if (!response.ok)
        throw new ApiError(response.status, '');
    const url = URL.createObjectURL(await response.blob());
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    a.rel = 'noopener';
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
}
