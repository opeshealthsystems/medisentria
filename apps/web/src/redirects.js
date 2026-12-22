import { AREAS, SIGN_IN_PATH } from './routes';
/**
 * Old paths that people may have bookmarked, each sent to its exact equivalent. Only these exact prefixes are redirected
 * (never arbitrary strings), the destination is still guarded as usual, and the old query string is dropped.
 */
export const LEGACY_REDIRECTS = {
    '/regions': '/administrative-areas',
    '/terminology': '/code-sets',
    '/access': '/team-access',
    '/audit': '/audit-trail',
    '/home': '/overview',
};
const KNOWN_BASES = [SIGN_IN_PATH, ...AREAS.map((a) => a.base)].sort((a, b) => b.length - a.length);
/** Replaces `prefix` (whole segments, any letter case) with `target`, keeping the rest of the path exactly as written. */
function swapPrefix(path, prefix, target) {
    const lower = path.toLowerCase();
    if (lower !== prefix && !lower.startsWith(`${prefix}/`))
        return null;
    return target + path.slice(prefix.length);
}
/**
 * Canonical form of a browser path, or null when it is already canonical: trailing slashes removed, a registered area
 * prefix written in lower case (record identifiers after it are kept as written) and legacy paths mapped.
 * Returns path plus the query string to keep.
 */
export function canonicalRedirect(pathname, search = '') {
    if (!pathname.startsWith('/') || pathname.startsWith('//'))
        return null;
    let path = pathname.length > 1 ? pathname.replace(/\/+$/, '') || '/' : pathname;
    let keepSearch = true;
    for (const [old, target] of Object.entries(LEGACY_REDIRECTS)) {
        const swapped = swapPrefix(path, old, target);
        if (swapped !== null) {
            path = swapped;
            keepSearch = false;
            break;
        }
    }
    for (const base of KNOWN_BASES) {
        const swapped = swapPrefix(path, base, base);
        if (swapped !== null) {
            path = swapped;
            break;
        }
    }
    if (path === pathname)
        return null;
    return path + (keepSearch ? search : '');
}
