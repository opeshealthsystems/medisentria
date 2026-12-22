import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { canonicalRedirect, LEGACY_REDIRECTS } from './redirects';
import { GROUP_ORDER, matchPath } from './routes';
import { isoDate, oneOf, pageNumber, parseFilters, validFilter, writeFilters } from './hooks/useUrlFilters';
import { endSessionUrl, tokenPasteAllowed } from './oidc';
import { shouldBlock } from './hooks/useUnsavedChanges';
import { anyUnsaved, clearUnsaved, justSaved, markSubmitting, settleSubmit, sources } from './hooks/unsavedRegistry';
import { dictionaries } from './i18n';
describe('canonical and legacy redirects', () => {
    it('lower-cases a registered area prefix and drops trailing slashes, keeping the query', () => {
        expect(canonicalRedirect('/Facilities')).toBe('/facilities');
        expect(canonicalRedirect('/FACILITIES/reports/')).toBe('/facilities/reports');
        expect(canonicalRedirect('/facilities/')).toBe('/facilities');
        expect(canonicalRedirect('/facilities//', '?status=ACTIVE')).toBe('/facilities?status=ACTIVE');
        expect(canonicalRedirect('/Surveillance/Cases')).toBe('/surveillance/cases');
    });
    it('keeps record identifiers exactly as written', () => {
        expect(canonicalRedirect('/Facilities/records/AbC-12')).toBe('/facilities/records/AbC-12');
        expect(canonicalRedirect('/facilities/records/AbC-12')).toBeNull();
    });
    it('leaves canonical, root and unknown paths alone', () => {
        expect(canonicalRedirect('/')).toBeNull();
        expect(canonicalRedirect('/facilities')).toBeNull();
        expect(canonicalRedirect('/sign-in', '?returnTo=%2Ffacilities')).toBeNull();
        expect(canonicalRedirect('/Not-A-Route')).toBeNull();
        expect(canonicalRedirect('//evil.example/x')).toBeNull();
    });
    it('maps each old path to its registered equivalent and drops the old query', () => {
        expect(canonicalRedirect('/regions')).toBe('/administrative-areas');
        expect(canonicalRedirect('/terminology')).toBe('/code-sets');
        expect(canonicalRedirect('/access')).toBe('/team-access');
        expect(canonicalRedirect('/audit')).toBe('/audit-trail');
        expect(canonicalRedirect('/home', '?x=1')).toBe('/overview');
        expect(canonicalRedirect('/Regions/records/R-1/')).toBe('/administrative-areas/records/R-1');
        for (const target of Object.values(LEGACY_REDIRECTS))
            expect(matchPath(target)).not.toBeNull();
    });
    it('only maps whole segments, never look-alike paths', () => {
        expect(canonicalRedirect('/auditing')).toBeNull();
        expect(canonicalRedirect('/access-security')).toBeNull();
        expect(canonicalRedirect('/audit-trail')).toBeNull();
        expect(canonicalRedirect('/homepage')).toBeNull();
    });
});
describe('sidebar group order and labels', () => {
    it('follows the agreed order', () => {
        expect(GROUP_ORDER).toEqual(['overview', 'surveillance', 'programmes', 'reports', 'analytics', 'community', 'logistics', 'emergencies', 'governance', 'integrations', 'administration', 'operations']);
    });
    it('gives the two notification areas distinct labels in both languages', () => {
        for (const d of Object.values(dictionaries))
            expect(d['nav.surveillanceNotifications']).not.toBe(d['nav.notificationsAdmin']);
        expect(dictionaries.en['nav.surveillanceNotifications']).toBe('Surveillance notifications');
        expect(dictionaries.en['nav.notificationsAdmin']).toBe('Notification settings');
        expect(dictionaries.fr['nav.surveillanceNotifications']).toBe('Notifications de surveillance');
        expect(dictionaries.fr['nav.notificationsAdmin']).toBe('Paramètres des notifications');
        for (const k of ['unsavedConfirm', 'breadcrumb', 'signInUnavailable'])
            expect(dictionaries.fr[k]).not.toBe(dictionaries.en[k]);
    });
});
describe('URL filters', () => {
    const SPEC = { status: oneOf(['OPEN', 'CLOSED']), from: isoDate, page: pageNumber };
    it('reads only allowlisted keys and valid values', () => {
        const v = parseFilters(new URLSearchParams('status=OPEN&from=2026-01-31&page=3&search=Jane+Doe'), SPEC);
        expect(v).toEqual({ status: 'OPEN', from: '2026-01-31', page: '3' });
        expect(parseFilters(new URLSearchParams('status=open&from=2026-13-01&page=-1'), SPEC)).toEqual({ status: '', from: '', page: '' });
    });
    it('clamps page numbers and rejects junk', () => {
        expect(validFilter(pageNumber, '0')).toBe('1');
        expect(validFilter(pageNumber, '999999')).toBe('10000');
        expect(validFilter(pageNumber, '1e3')).toBe('');
        expect(validFilter(isoDate, '2026-02-30T00:00')).toBe('');
    });
    it('writes only allowlisted, valid keys and never carries other keys such as free-text search', () => {
        const q = writeFilters(SPEC, { status: 'CLOSED', from: 'bad', page: '2', search: 'Jane' });
        expect(q.toString()).toBe('status=CLOSED&page=2');
        expect(writeFilters(SPEC, {}).toString()).toBe('');
    });
});
describe('sign-in and sign-out', () => {
    it('allows token paste only in development or when the test flag is set', () => {
        expect(tokenPasteAllowed({ DEV: false })).toBe(false);
        expect(tokenPasteAllowed({ DEV: false, VITE_ALLOW_TOKEN_SIGNIN: 'false' })).toBe(false);
        expect(tokenPasteAllowed({ DEV: false, VITE_ALLOW_TOKEN_SIGNIN: 'true' })).toBe(true);
        expect(tokenPasteAllowed({ DEV: true })).toBe(true);
    });
    it('builds the identity provider sign-out URL only from a published, secure endpoint', () => {
        const url = new URL(endSessionUrl('https://idp.example.test/logout', 'https://app.example.test', 'web'));
        expect(url.origin + url.pathname).toBe('https://idp.example.test/logout');
        expect(url.searchParams.get('client_id')).toBe('web');
        expect(url.searchParams.get('post_logout_redirect_uri')).toBe('https://app.example.test/sign-in');
        expect(endSessionUrl(undefined, 'https://app.example.test')).toBeNull();
        expect(endSessionUrl('http://idp.example.test/logout', 'https://app.example.test')).toBeNull();
        expect(endSessionUrl('javascript:alert(1)', 'https://app.example.test')).toBeNull();
    });
});
describe('unsaved changes', () => {
    const here = { pathname: '/facilities', search: '' };
    it('blocks only when dirty and leaving the page or view', () => {
        expect(shouldBlock(false, here, { pathname: '/overview', search: '' })).toBe(false);
        expect(shouldBlock(true, here, { pathname: '/overview', search: '' })).toBe(true);
        expect(shouldBlock(true, here, { pathname: '/facilities', search: '?status=ACTIVE' })).toBe(true);
        expect(shouldBlock(true, here, here)).toBe(false);
    });
    it('tracks every registered form and clears them together', () => {
        const a = { current: false };
        const b = { current: true };
        sources.add(a);
        sources.add(b);
        expect(anyUnsaved()).toBe(true);
        clearUnsaved();
        expect(anyUnsaved()).toBe(false);
        sources.delete(a);
        sources.delete(b);
    });
    it('a submitted form stays dirty while pending and after a failed save; only success clears it', () => {
        const f = { current: true };
        sources.add(f);
        markSubmitting(f);
        expect(anyUnsaved()).toBe(true);
        settleSubmit(false);
        expect(f.current).toBe(true);
        markSubmitting(f);
        settleSubmit(true);
        expect(f.current).toBe(false);
        sources.delete(f);
    });
    it('the page may navigate on its own right after a successful save, not later', () => {
        settleSubmit(true, 10_000);
        expect(justSaved(10_500)).toBe(true);
        expect(justSaved(20_000)).toBe(false);
        settleSubmit(false, 30_000);
        expect(justSaved(30_100)).toBe(false);
    });
});
describe('session expiry during use', () => {
    const store = new Map();
    beforeEach(() => {
        store.clear();
        vi.stubGlobal('sessionStorage', { getItem: (k) => store.get(k) ?? null, setItem: (k, v) => { store.set(k, v); }, removeItem: (k) => { store.delete(k); } });
    });
    afterEach(() => { vi.unstubAllGlobals(); vi.resetModules(); });
    it('on a 401 clears the token, sets the notice, aborts other requests and notifies the session', async () => {
        const mod = await import('./api');
        mod.setToken('header.payload.sig');
        let pendingSignal;
        vi.stubGlobal('fetch', vi.fn((url, init) => {
            if (url.endsWith('/slow')) {
                pendingSignal = init.signal ?? undefined;
                return new Promise((_, reject) => init.signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError'))));
            }
            return Promise.resolve(new Response('{}', { status: 401 }));
        }));
        const expired = vi.fn();
        mod.onSessionExpired(expired);
        const slow = mod.api('GET', '/slow');
        await expect(mod.api('GET', '/access/me')).rejects.toMatchObject({ status: 401 });
        await expect(slow).rejects.toMatchObject({ status: 401 });
        expect(pendingSignal?.aborted).toBe(true);
        expect(mod.getToken()).toBeNull();
        expect(store.get('medisentria.notice')).toBe('sessionEnded');
        expect(expired).toHaveBeenCalledTimes(1);
        expect(mod.explain(new mod.ApiError(401, ''), 'en')).toBe(dictionaries.en.sessionEnded);
        expect(mod.explain(new mod.ApiError(403, ''), 'en')).toBe(dictionaries.en.errDenied);
        expect(mod.explain(new mod.ApiError(403, 'STEP_UP_REQUIRED'), 'en')).toBe(dictionaries.en.errStepUp);
        expect(mod.explain(new mod.ApiError(403, 'STEP_UP_REQUIRED'), 'fr')).toBe(dictionaries.fr.errStepUp);
        mod.onSessionExpired(null);
    });
    it('a browser abort (leaving the page mid-request) is a network failure and keeps the session', async () => {
        const mod = await import('./api');
        mod.setToken('header.payload.sig');
        vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new DOMException('aborted', 'AbortError'))));
        const expired = vi.fn();
        mod.onSessionExpired(expired);
        await expect(mod.api('GET', '/access/me')).rejects.toMatchObject({ status: 0 });
        expect(mod.getToken()).toBe('header.payload.sig');
        expect(store.get('medisentria.notice')).toBeUndefined();
        expect(expired).not.toHaveBeenCalled();
        mod.onSessionExpired(null);
    });
    it('a 403 is a refusal, not the end of the session', async () => {
        const mod = await import('./api');
        mod.setToken('header.payload.sig');
        vi.stubGlobal('fetch', vi.fn(() => Promise.resolve(new Response('{}', { status: 403 }))));
        const expired = vi.fn();
        mod.onSessionExpired(expired);
        await expect(mod.api('GET', '/x')).rejects.toMatchObject({ status: 403 });
        expect(mod.getToken()).toBe('header.payload.sig');
        expect(expired).not.toHaveBeenCalled();
        mod.onSessionExpired(null);
    });
});
