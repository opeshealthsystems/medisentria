import { readFileSync, readdirSync } from 'node:fs';
import { resolve } from 'node:path';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { api, apiUrl } from './api';
const root = resolve(__dirname, '../../..');
const java = (rel) => readFileSync(resolve(root, 'src/main/java/com/opeshealth/medisentria', rel), 'utf8');
/** Server routes ("GET /api/v1/...") declared by a Spring controller: class-level @RequestMapping plus method mappings. */
function routesOf(source) {
    const base = source.match(/@RequestMapping\("([^"]+)"\)/)[1];
    return [...source.matchAll(/@(Get|Post)Mapping\((?:value = )?"([^"]*)"/g)].map((m) => `${m[1].toUpperCase()} ${base}${m[2]}`);
}
const serverRoutes = [...routesOf(java('foundation/identity/IdentityController.java')), ...routesOf(java('patients/PatientIdentityController.java'))];
const matches = (route, method, url) => {
    const [m, pattern] = route.split(' ');
    return m === method && new RegExp(`^${pattern.replace(/\{[^}]+\}/g, '[^/]+')}$`).test(url.split('?')[0]);
};
describe('API path resolution', () => {
    afterEach(() => vi.unstubAllGlobals());
    it('sends account-security calls to the foundation identity controller, not patient identity', () => {
        for (const p of ['/identity/report', '/identity/invitations', '/identity/mfa-enrollments', '/identity/revocations', '/identity/suspensions', '/identity/accounts/u-1', '/identity/report?from=x'])
            expect(apiUrl(p)).toBe(`/api/v1/foundation${p}`);
    });
    it('keeps patient identity and other top-level families at /api/v1', () => {
        expect(apiUrl('/identity/patients/records')).toBe('/api/v1/identity/patients/records');
        expect(apiUrl('/identity/patients/report')).toBe('/api/v1/identity/patients/report');
        expect(apiUrl('/surveillance/signals')).toBe('/api/v1/surveillance/signals');
        expect(apiUrl('/documents')).toBe('/api/v1/documents');
        expect(apiUrl('/facilities')).toBe('/api/v1/foundation/facilities');
    });
    it('fetches the resolved URL', async () => {
        const fetch = vi.fn(async () => new Response('{}', { status: 200 }));
        vi.stubGlobal('fetch', fetch);
        vi.stubGlobal('sessionStorage', { getItem: () => null });
        await api('POST', '/identity/suspensions', { subject: 's', suspended: true });
        expect(fetch).toHaveBeenCalledWith('/api/v1/foundation/identity/suspensions', expect.anything());
    });
    it('every identity call written in the pages reaches a real server route', () => {
        const dir = resolve(__dirname, 'pages');
        const calls = [];
        for (const f of readdirSync(dir).filter((x) => x.endsWith('.tsx'))) {
            const src = readFileSync(resolve(dir, f), 'utf8');
            const consts = Object.fromEntries([...src.matchAll(/const (\w+) = '([^']+)';/g)].map((m) => [m[1], m[2]]));
            for (const m of src.matchAll(/api(?:<[^>]*>)?\('(GET|POST)', [`'](\$\{(\w+)\})?([^`']*)[`']/g)) {
                const path = (m[3] ? consts[m[3]] ?? '' : '') + m[4].replace(/\/\$\{[^}]+\}/g, '/x1').split('${')[0].replace(/\/$/, '/x1');
                if (path.startsWith('/identity/'))
                    calls.push({ method: m[1], path, file: f });
            }
        }
        expect(calls.length).toBeGreaterThan(5);
        for (const c of calls)
            expect({ ...c, url: apiUrl(c.path), routed: serverRoutes.some((r) => matches(r, c.method, apiUrl(c.path))) }).toEqual({ ...c, url: apiUrl(c.path), routed: true });
    });
});
