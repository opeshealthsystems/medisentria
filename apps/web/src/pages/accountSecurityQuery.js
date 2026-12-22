/** Query helpers for the account-security register and reports. Pure functions so they are unit-tested; the server re-validates everything. */
export const ACCOUNT_STATUSES = ['ACTIVE', 'SUSPENDED', 'REVOKED'];
export function accountsPath(f, limit = 50) {
    const q = new URLSearchParams();
    if (f.status)
        q.set('status', f.status);
    if (f.search.trim())
        q.set('search', f.search.trim());
    if (f.cursor)
        q.set('cursor', f.cursor);
    q.set('limit', String(limit));
    return `/identity/accounts?${q.toString()}`;
}
/** Converts date inputs (yyyy-mm-dd, local) to an ISO period; 'to' is exclusive so it is moved to the next day. */
export function periodQuery(from, to) {
    const q = new URLSearchParams();
    if (from)
        q.set('from', new Date(`${from}T00:00:00Z`).toISOString());
    if (to) {
        const d = new Date(`${to}T00:00:00Z`);
        d.setUTCDate(d.getUTCDate() + 1);
        q.set('to', d.toISOString());
    }
    const s = q.toString();
    return s ? `?${s}` : '';
}
export function periodValid(from, to) { return !from || !to || from <= to; }
/** Record ids: accounts use an explicit "account-" prefix so an account identifier can never be mistaken for a security event number. */
export const ACCOUNT_PREFIX = 'account-';
export const accountRecordId = (subject) => `${ACCOUNT_PREFIX}${subject}`;
export function parseRecordId(id) {
    const v = id ?? '';
    return v.startsWith(ACCOUNT_PREFIX) ? { kind: 'account', subject: v.slice(ACCOUNT_PREFIX.length) } : { kind: 'event', seq: v };
}
