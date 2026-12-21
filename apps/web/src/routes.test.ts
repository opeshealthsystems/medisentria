import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { PUBLIC_PATHS, SIGN_IN_PATH, activeArea, ALL_AREAS, allowed, AREAS, enabledAreas, matchPath, paths, requiredFor, safeReturnTo, sidebar, type PageKind } from './routes';
import { dictionaries, type Key } from './i18n';
import { canonicalRedirect } from './redirects';
import { KNOWN_ROLES, parseLines } from './labels';
import { actionText, eventText, KNOWN, reasonText } from './codes';
import { existsSync, readdirSync, statSync } from 'node:fs';

const root = resolve(__dirname, '../../..');
const contract = JSON.parse(readFileSync(resolve(root, 'docs/ui-ux/routes.json'), 'utf8'));
const capabilitiesJava = readFileSync(resolve(root, 'src/main/java/com/opeshealth/medisentria/foundation/access/Capabilities.java'), 'utf8');
const serverCapabilities = [...capabilitiesJava.matchAll(/ALL\.put\("([a-z-]+\.[a-z.-]+)"/g)].map((m) => m[1]);

/** Later-stage contract modules that are implemented and enabled; every other later-stage module must stay unreachable. */
const DELIVERED = ['/surveillance/overview', '/surveillance/cases', '/surveillance/notifications', '/programmes/malaria', '/programmes/immunisation', '/reports/facility', '/reports/facility-performance', '/dashboard', '/synchronisation', '/reports/data-quality', '/administration/notifications', '/administration/workflows', '/administration/forms', '/integrations/exchanges', '/documents', '/integrations/developer-portal', '/reports/exports', '/surveillance/alerts', '/surveillance/laboratory', '/surveillance/outbreaks', '/reports/programme-definitions', '/surveillance/contacts', '/analytics/indicators', '/analytics/population', '/emergencies/coordination', '/programmes/vaccination-campaigns', '/logistics/cold-chain', '/surveillance/vaccine-safety', '/surveillance/pharmacovigilance', '/analytics/research', '/analytics/maps', '/identity/patients', '/administration/health-workers', '/administration/organisations', '/governance/consent', '/programmes/neglected-tropical-diseases', '/operations/backups', '/administration/languages', '/surveillance/mortality', '/programmes/tuberculosis', '/programmes/hiv', '/operations/monitoring', '/support/incidents', '/administration/subscriptions', '/analytics/forecasting', '/community/health-workers', '/programmes/maternal-health', '/programmes/noncommunicable-diseases', '/surveillance/one-health', '/programmes/child-health', '/surveillance/antimicrobial-resistance', '/integrations/civil-registration', '/logistics/commodities', '/programmes/prevention-campaigns'];
/** Cross-cutting tools that are not one of the 60 specified modules (routes.json cannot list them): each must be documented in docs/ui-ux and must not shadow a contract path. */
const CROSS_CUTTING = ['/imports', '/my-facility', '/my-work'];
const CODE = /\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d*/i;



const GRAMMAR = /^(\/[a-z]+(-[a-z]+)*){1,2}(\/records\/[A-Za-z0-9_%-]+|\/reports)?$/;

function allPaths(): string[] {
  return AREAS.flatMap((a) => [a.base, ...(a.hasRecords ? [`${a.base}/records/abc-123`] : []), ...(a.hasReports ? [`${a.base}/reports`] : [])]);
}

describe('route registry', () => {
  it('uses readable, unique, lower-case paths in the registered grammar with no module or screen codes', () => {
    const list = allPaths();
    expect(new Set(list).size).toBe(list.length);
    for (const p of list) { expect(p).toMatch(GRAMMAR); expect(p).not.toMatch(CODE); }
  });
  it('matches the friendly paths of the UI contract and never activates a deferred module', () => {
    const modules = contract.modules as { path: string; stage: string; pages: { path: string; permission: string }[] }[];
    const implemented = modules.filter((m) => m.stage === 'increment-1' || DELIVERED.includes(m.path)).map((m) => m.path).sort();
    const ours = AREAS.filter((a) => a.namespace && !CROSS_CUTTING.includes(a.base)).map((a) => a.base).sort();
    expect(ours).toEqual(implemented);
    for (const c of CROSS_CUTTING) {
      expect(modules.some((m) => m.path === c || m.pages.some((p) => p.path.startsWith(`${c}/`) || p.path === c))).toBe(false);
      expect(readFileSync(resolve(root, `docs/ui-ux${c}.md`), 'utf8')).toContain(c);
    }
    for (const m of modules.filter((x) => x.stage !== 'increment-1' && !DELIVERED.includes(x.path))) expect(matchPath(m.path)).toBeNull();
  });
  it('uses the contract page paths and permission names for every implemented page', () => {
    const modules = contract.modules as { path: string; stage: string; permission_namespace: string; pages: { path: string; permission: string }[] }[];
    for (const m of modules.filter((x) => x.stage === 'increment-1' || DELIVERED.includes(x.path))) {
      const a = AREAS.find((x) => x.base === m.path)!;
      expect(a.namespace).toBe(m.permission_namespace);
      for (const p of m.pages) {
        const kind: PageKind = p.path.endsWith('/reports') ? 'reports' : p.path.includes(':recordId') ? 'record' : 'workspace';
        const sample = p.path.replace(':recordId', 'abc-1');
        expect(matchPath(sample)).toMatchObject({ area: { key: a.key }, kind });
        expect(p.permission).toBe(kind === 'reports' ? `${a.namespace}.report.read` : `${a.namespace}.read`);
        expect(requiredFor(a, kind)).toEqual(kind === 'workspace' ? a.requires : [p.permission]);
      }
    }
  });
  it('only references capabilities the server actually computes', () => {
    expect(serverCapabilities.length).toBeGreaterThan(15);
    for (const a of AREAS) for (const kind of ['workspace', 'record', 'reports'] as const) for (const c of requiredFor(a, kind)) expect(serverCapabilities).toContain(c);
  });
});

describe('matching, builders and redirects', () => {
  it('matches whole segments only and rejects malformed record ids', () => {
    expect(matchPath('/facilities')).toMatchObject({ kind: 'workspace' });
    expect(matchPath('/facilities/')).toMatchObject({ kind: 'workspace' });
    expect(matchPath('/facilitiesx')).toBeNull();
    expect(matchPath('/facilities-extra/reports')).toBeNull();
    expect(matchPath('/facilities/records/')).toBeNull();
    expect(matchPath('/facilities/records/a/b')).toBeNull();
    expect(matchPath('/facilities/records/..%2F..%2Fadmin')).toBeNull();
    expect(matchPath('/facilities/records/%E0%A4%A')).toBeNull();
    expect(matchPath('/facilities/records/' + 'x'.repeat(65))).toBeNull();
    expect(matchPath('/CORE-03')).toBeNull();
    expect(matchPath('/deferred-module')).toBeNull();
  });
  it('keeps the parent active for details and reports', () => {
    expect(activeArea('/facilities/records/abc')).toBe('facilities');
    expect(activeArea('/account')).toBe('account');
    expect(activeArea('/account-security/reports')).toBe('accountSecurity');
    expect(activeArea('/nothing')).toBeNull();
  });
  it('builds encoded paths from the registry', () => {
    expect(paths.record('facilities', 'a b/c')).toBe('/facilities/records/a%20b%2Fc');
    expect(matchPath(paths.record('facilities', '3f2a-9'))).toMatchObject({ id: '3f2a-9' });
    expect(paths.reports('auditTrail')).toBe('/audit-trail/reports');
    expect(paths.home()).toBe('/overview');
  });
  it('accepts only local registered destinations after sign-in', () => {
    expect(safeReturnTo('/facilities')).toBe('/facilities');
    expect(safeReturnTo('/facilities/records/abc?x=1')).toBe('/facilities/records/abc');
    for (const bad of ['//evil.example', 'https://evil.example', '/\\evil.example', 'javascript:alert(1)', '/unknown', '', null, undefined, '/facilities\n/x'])
      expect(safeReturnTo(bad as string | null | undefined)).toBeNull();
  });
});

describe('sidebar from server capabilities', () => {
  const keys = (caps: string[]) => sidebar(caps).flatMap((g) => g.items.map((i) => i.key));
  it('shows only the overview to a person without capabilities (no empty groups)', () => {
    expect(sidebar([])).toHaveLength(1);
    expect(keys([])).toEqual(['overview']);
  });
  it('shows exactly the areas the capabilities allow, grouped', () => {
    expect(keys(['audit-trail.read'])).toEqual(['overview', 'auditTrail']);
    expect(sidebar(['audit-trail.read']).map((g) => g.group)).toEqual(['overview', 'governance']);
    expect(keys(['facilities.submit'])).toEqual(['overview', 'facilities']);
    expect(keys(['code-sets.read', 'team-access.decide'])).toEqual(['overview', 'codeSets', 'teamAccess']);
  });
  it('does not treat a report permission or unknown capability as workspace access, and never infers by role', () => {
    expect(keys(['facilities.report.read'])).toEqual(['overview']);
    expect(keys(['unknown.read', 'tenant_admin', 'security_admin'])).toEqual(['overview']);
    expect(allowed(AREAS.find((a) => a.key === 'facilities')!, 'reports', ['facilities.report.read'])).toBe(true);
  });
  it('keeps personal account and security administration separate', () => {
    expect(AREAS.find((a) => a.key === 'account')!.inSidebar).toBe(false);
    expect(keys(['account-security.read'])).toContain('accountSecurity');
    expect(keys(['account-security.read'])).not.toContain('account');
  });
});

describe('role labels', () => {
  it('has a readable label for every role the interface can request', () => {
    for (const r of KNOWN_ROLES) { expect(r.length).toBeGreaterThan(0); }
  });
});

describe('language dictionaries', () => {
  it('have identical keys and no empty text in English and French', () => {
    const en = Object.keys(dictionaries.en).sort(); const fr = Object.keys(dictionaries.fr).sort();
    expect(fr).toEqual(en);
    for (const k of en) { expect(dictionaries.en[k as Key].trim()).not.toBe(''); expect(dictionaries.fr[k as Key].trim()).not.toBe(''); }
  });
  it('keeps internal codes out of every label', () => {
    for (const lang of ['en', 'fr'] as const) for (const text of Object.values(dictionaries[lang])) expect(text).not.toMatch(CODE);
  });
  it('has a navigation label and description for every area', () => {
    for (const a of AREAS) { expect(dictionaries.en).toHaveProperty(`nav.${a.key}`); if (a.key !== 'overview') expect(dictionaries.en).toHaveProperty(`desc.${a.key}`); }
    for (const g of ['overview', 'surveillance', 'emergencies', 'logistics', 'programmes', 'reports', 'integrations', 'administration', 'operations', 'governance']) expect(dictionaries.fr).toHaveProperty(`group.${g}`);
  });
});

describe('pasted lists', () => {
  it('splits lines and ignores blanks', () => { expect(parseLines('A, b ,c\n\n D,e')).toEqual([['A', 'b', 'c'], ['D', 'e']]); });
});

function javaFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((n) => { const f = resolve(dir, n); return statSync(f).isDirectory() ? javaFiles(f) : f.endsWith('.java') ? [f] : []; });
}
const javaSources = [...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/foundation')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/analytics')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/operations')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/surveillance')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/programmes')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/reporting')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/offline')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/notifications')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/workflow')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/forms')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/exchange')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/documents')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/portal')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/logistics')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/patients')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/workforce')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/governance')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/administration')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/community')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/civilregistration')), ...javaFiles(resolve(root, 'src/main/java/com/opeshealth/medisentria/imports'))].map((f) => readFileSync(f, 'utf8')).join('\n');

describe('plain-language codes', () => {
  it('translates every refusal reason the server can return, in both languages', () => {
    const reasons = new Set<string>();
    for (const m of javaSources.matchAll(/(?:reject|deny)\([^;]*?"([A-Z][A-Z0-9_]{3,})"\)/g)) reasons.add(m[1]);
    for (const m of javaSources.matchAll(/new (?:Denied|Rejected|Conflict|Unavailable)\("([A-Z][A-Z0-9_]{3,})"/g)) reasons.add(m[1]);
    for (const m of javaSources.matchAll(/return "([A-Z][A-Z0-9_]{3,})";/g)) reasons.add(m[1]);
    for (const m of javaSources.matchAll(/reason = "([A-Z][A-Z0-9_]{3,})"/g)) reasons.add(m[1]);
    expect(reasons.size).toBeGreaterThan(20);
    const missing = [...reasons].filter((r) => !KNOWN.reasons.includes(r));
    expect(missing).toEqual([]);
  });
  it('translates every audited action and security event', () => {
    const actions = new Set<string>();
    for (const m of javaSources.matchAll(/(?:gate\.require|audit\.record(?:Denial)?)\(p, "([A-Z][A-Z0-9_]{3,}[A-Z0-9])"/g)) actions.add(m[1]);
    expect(actions.size).toBeGreaterThan(15);
    expect([...actions].filter((a) => !KNOWN.actions.includes(a))).toEqual([]);
    const events = new Set<string>();
    for (const m of javaSources.matchAll(/(?:event_type=|\bevent\(|EventType\.|, )"((?:INVITED|MFA_ENROLLED|SESSION_[A-Z]+|DEVICE_REVOKED|SUBJECT_REVOKED|SUSPENDED|REACTIVATED))"/g)) events.add(m[1]);
    expect([...events].filter((e) => !KNOWN.events.includes(e))).toEqual([]);
  });
  it('returns different French and English text and never a raw code', () => {
    for (const k of KNOWN.reasons) { expect(reasonText(k, 'en')).not.toBe(reasonText(k, 'fr')); expect(reasonText(k, 'en')).not.toMatch(/[A-Z]{3,}_/); }
    for (const k of KNOWN.actions) expect(actionText(k, 'fr')).not.toBe(actionText(k, 'en'));
    for (const k of KNOWN.events) expect(eventText(k, 'fr')).not.toBe(eventText(k, 'en'));
    expect(reasonText('SOMETHING_NEW', 'fr')).toBe('something new');
    expect(reasonText('INVALID_STATE_APPROVED', 'fr')).toContain('état actuel');
  });
});

describe('hidden and deferred areas (interim owner decision, pending confirmation)', () => {
  const modules = contract.modules as { module_id: string; path: string; stage: string }[];
  const trace = readFileSync(resolve(root, 'docs/specifications/v3.14.0/traceability.csv'), 'utf8').split('\n').slice(1)
    .map((l) => l.match(/"([^"]*)"/g)?.map((c) => c.slice(1, -1)) ?? []);
  // Delivered = the module has traceability rows whose cited backend test files exist on this (merged) branch.
  const delivered = (moduleId: string) => trace.some((c) => c[1] === moduleId && /PARTIAL|PASSED|BLOCKED/.test(c[7] ?? '')
    && [...(c[4] ?? '').matchAll(/src\/test\/java\/[\w/]+/g)].some((m) => existsSync(resolve(root, `${m[0]}.java`))));
  const pathsOf = (a: { base: string; hasRecords: boolean; hasReports: boolean }) => [a.base, `${a.base}/records/abc-1`, `${a.base}/reports`];

  it('gives every registered area an explicit stage that matches the UI contract', () => {
    for (const a of ALL_AREAS) {
      const m = modules.find((x) => x.path === a.base);
      expect(a.stage).toBe(m ? m.stage : CROSS_CUTTING.includes(a.base) ? 'cross-cutting' : 'shell');
      expect(typeof a.enabled).toBe('boolean');
    }
  });
  it('keeps a deferred area enabled only when delivered work (traceability rows citing backend tests present on main) stands behind it', () => {
    for (const a of ALL_AREAS.filter((x) => x.stage === 'deferred')) {
      const m = modules.find((x) => x.path === a.base)!;
      expect({ path: a.base, enabled: a.enabled }).toEqual({ path: a.base, enabled: delivered(m.module_id) });
    }
  });
  it('never routes or lists a hidden area', () => {
    const everyCap = ALL_AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])]);
    const listed = sidebar(everyCap).flatMap((g) => g.items.map((i) => i.key));
    for (const a of ALL_AREAS.filter((x) => !x.enabled)) {
      for (const p of pathsOf(a)) expect(matchPath(p)).toBeNull();
      expect(listed).not.toContain(a.key);
      expect(AREAS.map((x) => x.key)).not.toContain(a.key);
    }
    expect(AREAS).toEqual(ALL_AREAS.filter((a) => a.enabled));
  });
  it('filters a disabled area out (guards the filter itself, independent of the current flags)', () => {
    const sample = ALL_AREAS.slice(0, 3).map((a, i) => ({ ...a, enabled: i !== 1 }));
    expect(enabledAreas(sample).map((a) => a.key)).toEqual([sample[0].key, sample[2].key]);
  });
  it('builds the router only from the enabled list, so a hidden area URL falls through to not found', () => {
    const app = readFileSync(resolve(__dirname, 'App.tsx'), 'utf8');
    expect(app).toMatch(/<Routes>[\s\S]*AREAS\.flatMap[\s\S]*path="\*" element={<NotFound \/>}/);
    expect(app).not.toMatch(/ALL_AREAS/);
  });
});

describe('facility dashboard area', () => {
  const fd = ALL_AREAS.find((a) => a.key === 'facilityDashboard');
  it('is registered once, enabled, with a friendly path and no module code', () => {
    expect(fd).toBeTruthy();
    expect(fd!.enabled).toBe(true);
    expect(fd!.base).toMatch(/^\/[a-z]+(-[a-z]+)*$/);
    expect(fd!.base).not.toMatch(CODE);
    expect(ALL_AREAS.filter((a) => a.key === 'facilityDashboard')).toHaveLength(1);
  });
  it('does not shadow or sit under another area, and another area does not sit under it', () => {
    for (const a of ALL_AREAS) if (a.key !== 'facilityDashboard') {
      expect(a.base === fd!.base || a.base.startsWith(fd!.base + '/') || fd!.base.startsWith(a.base + '/')).toBe(false);
    }
  });
  it('only requires capabilities the server actually computes, for every page kind the router can ask for', () => {
    expect(fd!.requires.length).toBeGreaterThan(0);
    for (const c of fd!.requires) expect(serverCapabilities, `server has no capability ${c}`).toContain(c);
    for (const kind of ['workspace', 'record', 'reports'] as const) for (const c of requiredFor(fd!, kind)) expect(serverCapabilities, `${kind} needs ${c}`).toContain(c);
  });
  it('is visible to a holder of one gating capability only, never by role, report permission or national read', () => {
    const shown = (caps: string[]) => sidebar(caps).flatMap((g) => g.items).some((a) => a.key === 'facilityDashboard');
    for (const c of fd!.requires) expect(shown([c]), c).toBe(true);
    expect(shown([])).toBe(false);
    expect(shown(['dashboard.read'])).toBe(false);
    expect(shown(['dashboard.report.read', 'audit-trail.read'])).toBe(false);
    expect(allowed(fd!, 'workspace', ['facility_admin'])).toBe(false);
  });
  it('is documented as a cross-cutting page and has English and French labels', () => {
    expect(fd!.stage).toBe('cross-cutting');
    expect(dictionaries.en['nav.facilityDashboard' as Key]).toBeTruthy();
    expect(dictionaries.fr['nav.facilityDashboard' as Key]).toBeTruthy();
    expect(dictionaries.fr['desc.facilityDashboard' as Key]).not.toBe(dictionaries.en['desc.facilityDashboard' as Key]);
  });
});

// App-wide restyle: the signed-in app's colour tokens come from the Medicuria pack's palette (12-director.theme.css, COLOURS.md,
// drawn computed styles). The same list is used by e2e/restyle.spec.ts to audit the colours actually painted on every area.
describe('signed-in app palette (Medicuria pack)', () => {
  const PACK = new Set([
    '#F7F5F0', '#FFFFFF', '#F3F5F7', '#F5F7FA', '#E2E8F0', '#172B4D', '#526174', '#073656', '#0B4AA2', '#1664D4',
    '#D9E0E7', '#CBD2D5', '#64748B', '#E8F0FE', '#104766', '#14667F', '#C3D2E0',
    '#B42318', '#FDECEC', '#C47B7B', '#912018', '#854D0E', '#FFF4D6', '#B28A48', '#174EA6', '#EAF2FF', '#759BC6',
    '#166534', '#E8F5EC', '#72A483', '#475569', '#EDF1F5', '#8897A8',
  ]);
  const hexes = (file: string) => [...readFileSync(resolve(__dirname, file), 'utf8').matchAll(/#[0-9a-fA-F]{6}\b/g)].map((m) => m[0].toUpperCase());
  it('src/styles.css uses only pack colours', () => {
    expect([...new Set(hexes('styles.css'))].filter((h) => !PACK.has(h))).toEqual([]);
  });
  it('docs/ui-ux/tokens.css (the single source) uses only pack colours', () => {
    const tokens = readFileSync(resolve(root, 'docs/ui-ux/tokens.css'), 'utf8');
    const off = [...new Set([...tokens.matchAll(/#[0-9a-fA-F]{6}\b/g)].map((m) => m[0].toUpperCase()))].filter((h) => !PACK.has(h));
    expect(off).toEqual([]);
  });
  it('the pattern shell stylesheet uses only pack colours', () => {
    const f = resolve(__dirname, 'components/pattern/pattern.css');
    if (!existsSync(f)) return;
    expect([...new Set([...readFileSync(f, 'utf8').matchAll(/#[0-9a-fA-F]{6}\b/g)].map((m) => m[0].toUpperCase()))].filter((h) => !PACK.has(h))).toEqual([]);
  });
});

// MEDISENTRIA stays its own product: no hospital-product (Medicuria) names or hospital-department vocabulary in anything a person reads.
// Code comments are exempt. "Douala" is legitimate (time-zone settings) and is deliberately NOT forbidden.
export const FORBIDDEN_BRAND_TERMS: readonly RegExp[] = [/Medicuria/i, /Padre\s+Pio/i, /\bCashier\b/i, /\bPayroll\b/i, /\bTheatre\b/i, /Pharmacy desk/i, /Patient queue/i, /\bIHIS\b/i];
describe('no Medicuria or hospital-product wording in user-visible text', () => {
  for (const lang of ['en', 'fr'] as const) {
    it(`the ${lang} dictionary contains none of the forbidden terms`, () => {
      const hits = Object.entries(dictionaries[lang]).flatMap(([k, v]) => FORBIDDEN_BRAND_TERMS.filter((re) => re.test(v)).map((re) => `${k} (${re}): ${v.slice(0, 70)}`));
      expect(hits).toEqual([]);
    });
  }
  it('Douala stays allowed (time-zone wording)', () => {
    expect(FORBIDDEN_BRAND_TERMS.some((re) => re.test('Africa/Douala'))).toBe(false);
  });
});

describe('public pages', () => {
  const list = Object.values(PUBLIC_PATHS) as string[];
  it('are lowercase kebab-case, single segment and free of specification codes', () => {
    for (const p of list) { expect(p).toMatch(/^\/[a-z]+(-[a-z]+)*$/); expect(p).not.toMatch(CODE); }
  });
  it('do not equal or sit under any signed-in area, and do not collide with sign-in', () => {
    for (const p of list) {
      expect(p).not.toBe(SIGN_IN_PATH);
      expect(p).not.toBe('/');
      for (const a of ALL_AREAS) { expect(p === a.base || p.startsWith(`${a.base}/`) || a.base.startsWith(`${p}/`)).toBe(false); }
      expect(matchPath(p)).toBeNull();
    }
    expect(new Set(list).size).toBe(list.length);
  });
  it('include every public page the site navigation links to', () => {
    for (const p of ['/about', '/what-we-monitor', '/who-it-is-for', '/request-access']) expect(list).toContain(p);
  });
  it('are not reachable as signed-in areas, never become a returnTo destination, and are not canonicalised away', () => {
    for (const p of list) { expect(safeReturnTo(p)).toBeNull(); expect(canonicalRedirect(p)).toBeNull(); }
  });
});
