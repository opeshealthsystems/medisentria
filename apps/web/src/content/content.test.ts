import { describe, expect, it } from 'vitest';
import * as contact from './contact';
import * as countries from './countries';
import * as diseases from './diseases';
import { FAQ } from './faq';
import * as licensing from './licensing';
import * as platform from './platform';
import type { Bi } from './bi';

/** Every two-language text found anywhere inside a content module. */
function texts(value: unknown, out: Bi[] = []): Bi[] {
  if (value && typeof value === 'object') {
    const v = value as Record<string, unknown>;
    if (typeof v.en === 'string' && typeof v.fr === 'string') out.push(v as unknown as Bi);
    else Object.values(v).forEach((x) => texts(x, out));
  }
  return out;
}
const all = texts([contact, countries, diseases, FAQ, licensing, platform].map((m) => ({ ...m })));
const CODE = /\b(CORE|MS|MF|SCR|REL|P0\d)[-_ ]?\d+/;

describe('pages for countries and organisations', () => {
  it('have text in both languages, translated', () => {
    expect(all.length).toBeGreaterThan(150);
    for (const t of all) { expect(t.en.trim()).not.toBe(''); expect(t.fr.trim()).not.toBe(''); }
    expect(all.filter((t) => t.en === t.fr && t.en.length > 12).map((t) => t.en)).toEqual([]);
  });
  it('show no internal codes', () => { for (const t of all) { expect(t.en).not.toMatch(CODE); expect(t.fr).not.toMatch(CODE); } });
  it('claim no certification, endorsement or national approval while the release gates are open', () => {
    // The one permitted use is the plain denial, as in publicText.test.ts.
    for (const t of all.filter((x) => !/not yet been approved/.test(x.en))) {
      expect(t.en).not.toMatch(/\b(certified|approved for national|production[- ]ready|fully compliant|endorsed|trusted by|WHO[- ]approved|guaranteed)\b/i);
      expect(t.fr).not.toMatch(/\b(certifiée?s?|homologuée?s?|entièrement conforme|recommandée? par l’OMS|garantie?)(?![\p{L}])/iu);
    }
  });
  it('publish no price, e-mail address, telephone number or server address', () => {
    for (const s of all.flatMap((t) => [t.en, t.fr])) expect(s).not.toMatch(/[$€£]|\bUSD\b|\bXAF\b|@|\+\d{6,}|\b\d{1,3}(\.\d{1,3}){3}\b/);
  });
  it('ask real questions and give each a direct answer', () => {
    for (const list of Object.values(FAQ)) {
      expect(list.length).toBeGreaterThanOrEqual(4);
      expect(new Set(list.map((f) => f.q.en)).size).toBe(list.length);
      for (const { q, a } of list) { expect(q.en).toMatch(/\?$/); expect(q.fr).toMatch(/\?$/); expect(a.en.length).toBeGreaterThan(60); }
    }
  });
  it('say that third-party parts cannot be transferred and that approval comes before live use', () => {
    const en = all.map((t) => t.en).join('\n');
    expect(en).toMatch(/third-party parts keep their own licences/i);
    expect(en).toMatch(/signed contract/i);
    expect(en).toMatch(/acceptance, security and legal approval before any real patient information/i);
  });
  it('make no ownership promise that legal review has not confirmed', () => {
    const en = all.map((t) => t.en).join('\n');
    expect(en).toMatch(/identified and confirmed by legal review before any contract/);
    expect(en).toMatch(/does not transfer ownership/);
    expect(en).not.toMatch(/keeps ownership|stays the owner|proof of ownership|full ownership|100%|all rights|exclusive|patented|registered trademark|confidential source|legally cleared/i);
  });
});
