import { describe, expect, it } from 'vitest';
import { canSee, KNOWN_ROLES, ROUTES, routeFor, visibleRoutes } from './routes';
import { dictionaries, type Key } from './i18n';
import { parseLines } from './labels';

const CODE = /\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d*/i;

describe('route table', () => {
  it('uses readable, unique, lower-case paths with no module or screen codes', () => {
    const paths = ROUTES.map((r) => r.path);
    expect(new Set(paths).size).toBe(paths.length);
    for (const p of paths) { expect(p).toMatch(/^\/[a-z]+(-[a-z]+)*$/); expect(p).not.toMatch(CODE); }
  });
  it('lists only known roles', () => {
    for (const r of ROUTES) for (const role of r.roles) expect(KNOWN_ROLES).toContain(role);
  });
  it('shows overview to everyone and hides restricted areas from people without the role', () => {
    expect(visibleRoutes([]).map((r) => r.key)).toEqual(['overview']);
    expect(canSee(routeFor('auditTrail'), ['auditor'])).toBe(true);
    expect(canSee(routeFor('auditTrail'), ['facility_registrar'])).toBe(false);
    expect(visibleRoutes(['terminology_steward']).map((r) => r.key)).toEqual(['overview', 'codeSets']);
  });
  it('gives every area a role that can reach it', () => {
    for (const r of ROUTES) if (r.roles.length) expect(visibleRoutes([r.roles[0]]).map((v) => v.key)).toContain(r.key);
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
    for (const r of ROUTES) { expect(dictionaries.en).toHaveProperty(`nav.${r.key}`); if (r.key !== 'overview') expect(dictionaries.en).toHaveProperty(`desc.${r.key}`); }
  });
});

describe('pasted lists', () => {
  it('splits lines and ignores blanks', () => {
    expect(parseLines('A, b ,c\n\n D,e')).toEqual([['A', 'b', 'c'], ['D', 'e']]);
  });
});
