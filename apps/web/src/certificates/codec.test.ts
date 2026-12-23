import { describe, expect, it } from 'vitest';
import fixture from './fixture.json';
import live from './fixture.live.json';
import { check, scanned, signedCountry, type Trust } from './codec';
import { design, DISEASES } from './designs';
import { rosette } from './art';

const trust = (over: Partial<Trust> = {}): Trust => ({ configured: true, test: true, asOf: '2026-12-23T12:00:00Z', keys: [{ keyId: fixture.keyId, publicKey: fixture.publicKey }], cancelled: [], institutions: [], products: [{ productId: 'YellowFeverProduct223330a7c15da86b21cc363f591de002', name: 'YELLOW_FEVER|Stabilized Yellow Fever Vaccine', manufacturer: 'Institut Pasteur de Dakar' }], ...over });
const now = new Date('2026-12-24T12:00:00Z');

describe('checking a certificate signed by the server', () => {
  it('reads it and says it is valid', async () => {
    const r = await check(fixture.text, trust(), now);
    expect(r.verdict).toBe('VALID');
    expect(r.fingerprint).toBe(fixture.fingerprint);
    expect(r.reading).toMatchObject({ name: 'EXEMPLE Amina', birthDate: '1994-05-04', disease: 'YELLOW_FEVER', batch: 'YF-1', nationality: 'CMR', validTo: null, test: true });
  });
  it('refuses it when any character is changed', async () => {
    for (let i = 4; i < fixture.text.length; i += 7) {
      const changed = fixture.text.slice(0, i) + (fixture.text[i] === 'A' ? 'B' : 'A') + fixture.text.slice(i + 1);
      expect((await check(changed, trust(), now)).verdict, `position ${i}`).toBe('NOT_GENUINE');
    }
  });
  it('refuses an unknown key, and one key under another name', async () => {
    expect((await check(fixture.text, trust({ keys: [] }), now)).verdict).toBe('NOT_GENUINE');
    const pair = await crypto.subtle.generateKey({ name: 'ECDSA', namedCurve: 'P-256' }, true, ['sign', 'verify']);
    const other = btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.exportKey('spki', pair.publicKey))));
    expect((await check(fixture.text, trust({ keys: [{ keyId: fixture.keyId, publicKey: other }] }), now)).verdict).toBe('NOT_GENUINE');
  });
  it('says cancelled, too early and code too old', async () => {
    expect((await check(fixture.text, trust({ cancelled: [fixture.fingerprint.slice(0, 32)] }), now)).verdict).toBe('CANCELLED');
    expect((await check(fixture.text, trust(), new Date('2026-11-25T12:00:00Z'))).verdict).toBe('NOT_YET_VALID');
    expect((await check(fixture.text, trust(), new Date('2030-01-01T12:00:00Z'))).verdict).toBe('RENEW');
  });
  it('knows what is not a certificate', async () => {
    for (const t of ['', 'https://example.org', 'HC1', 'x'.repeat(9000)]) expect((await check(t, trust(), now)).verdict).toBe('NOT_A_CERTIFICATE');
    for (const t of ['HC1:', 'HC1:abc', 'HC1:AAA', 'HC1:' + 'A'.repeat(3000)]) expect((await check(t, trust(), now)).verdict).toBe('NOT_GENUINE');
  });
  it('tells the large code from the small one', () => {
    expect(scanned(fixture.text)).toEqual({ certificate: fixture.text });
    expect(scanned('https://demo.medisentria.com/verify#n=vc-7k4q-92xd')).toEqual({ number: 'VC-7K4Q-92XD' });
    expect(scanned('https://example.org/')).toBeNull();
  });
});

describe('test or live is read from the signed content', () => {
  const key = { keyId: live.keyId, publicKey: live.publicKey, test: false, issuerNameEn: 'Invented Ministry of Health', issuerNameFr: 'Ministère inventé de la Santé' };
  const list = (over: Partial<Trust> = {}) => trust({ test: false, keys: [key, { keyId: fixture.keyId, publicKey: fixture.publicKey, test: true }], ...over });
  it('names the issuer of a live certificate and does not call it a test', async () => {
    const r = await check(live.text, list(), now);
    expect(r.verdict).toBe('VALID');
    expect(r.reading).toMatchObject({ test: false, issuerCountry: 'CM', issuerNameEn: 'Invented Ministry of Health', issuerNameFr: 'Ministère inventé de la Santé' });
  });
  it('still calls a test a test, whatever the server says', async () => {
    for (const t of [list(), trust({ test: false }), trust({ test: false, keys: [{ keyId: fixture.keyId, publicKey: fixture.publicKey, test: false, issuerNameEn: 'X', issuerNameFr: 'X' }] })]) {
      const r = await check(fixture.text, t, now);
      expect(r.verdict).toBe('VALID'); expect(r.reading).toMatchObject({ test: true, issuerNameEn: null, issuerCountry: null });
    }
  });
  it('refuses a certificate that claims to be live but was signed with a key for tests, or one nobody vouches for', async () => {
    for (const k of [{ ...key, test: true }, { keyId: live.keyId, publicKey: live.publicKey }]) expect((await check(live.text, list({ test: true, keys: [k] }), now)).verdict).toBe('NOT_GENUINE');
  });
  it('knows which codes belong to no country', () => {
    for (const c of ['XX', 'AA', 'QM', 'QZ', 'XA', 'ZZ', 'cm', 'CMR', '', null, undefined, 7]) expect(signedCountry(c), String(c)).toBeNull();
    for (const c of ['CM', 'FR', 'QA', 'ZA']) expect(signedCountry(c)).toBe(c);
  });
});

const channel = (h: string, i: number) => { const v = parseInt(h.slice(i, i + 2), 16) / 255; return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; };
const light = (h: string) => 0.2126 * channel(h, 1) + 0.7152 * channel(h, 3) + 0.0722 * channel(h, 5);
describe('designs', () => {
  it('have readable ink on their paper and white on their ink, and no two are alike', () => {
    const all = [...DISEASES, 'SOMETHING_NEW'].map(design);
    for (const d of all) { expect((light(d.paper) + 0.05) / (light(d.ink) + 0.05), d.en).toBeGreaterThan(4.5); expect(1.05 / (light(d.ink) + 0.05), d.en).toBeGreaterThan(4.5); }
    expect(new Set(all.map((d) => d.ink)).size).toBe(all.length);
    expect(design('SOMETHING_NEW').en).toBe('Something new');
  });
  it('give each certificate its own rosette, always the same one', () => {
    expect(rosette(0, 0, 100, fixture.fingerprint)).toBe(rosette(0, 0, 100, fixture.fingerprint));
    expect(rosette(0, 0, 100, fixture.fingerprint)).not.toBe(rosette(0, 0, 100, 'a1' + fixture.fingerprint.slice(2)));
  });
});
