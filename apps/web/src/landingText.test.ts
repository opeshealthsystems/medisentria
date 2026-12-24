import { readdirSync, readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { landingDictionaries, landingText, MOBILE_APP } from './landingText';

const { en, fr } = landingDictionaries;
const all = [...Object.values(en), ...Object.values(fr)].join('\n');
const dir = new URL('./assets/landing/', import.meta.url);

describe('landing page text', () => {
  it('has every text in both languages, with the same placeholders', () => {
    expect(Object.keys(fr).sort()).toEqual(Object.keys(en).sort());
    for (const k of Object.keys(en) as (keyof typeof en)[]) {
      expect(fr[k].trim(), k).not.toBe('');
      expect((fr[k].match(/\{\w+\}/g) ?? []).sort(), k).toEqual((en[k].match(/\{\w+\}/g) ?? []).sort());
    }
  });

  it('shows no module codes and makes no claim of approval, certification or use that does not exist', () => {
    expect(all).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d+|\b[MS]\d{2}\b/);
    expect(all).not.toMatch(/certified|certifiée?s?\b|endorsed|WHO[- ]approved|trusted by|award/i);
    expect(landingText('en', 'cty.status')).toMatch(/not in national use/);
    expect(landingText('fr', 'cty.status')).toMatch(/pas en usage national/);
  });

  it('says that the pictures and the app hold invented data, and that there is no iPhone app', () => {
    expect(en['scr.invented']).toBe('Demonstration, invented data');
    expect(en['app.meta']).toMatch(/demonstration/i);
    expect(en['app.iphone']).toMatch(/not available/);
    expect(MOBILE_APP.href).toMatch(/^\/downloads\/.+\.apk$/);
  });

  it('has every picture in both languages and both shapes, each a small WebP file', () => {
    const files = readdirSync(dir).filter((f) => f.endsWith('.webp'));
    const wanted = [1, 2, 3, 4, 5].flatMap((n) => ['en', 'fr'].flatMap((l) => [`screen-${n}-${l}.webp`, `screen-${n}-${l}-phone.webp`]));
    expect(files.sort()).toEqual(wanted.sort());
    for (const f of files) {
      const bytes = readFileSync(new URL(f, dir));
      expect(bytes.subarray(8, 12).toString(), f).toBe('WEBP');
      expect(bytes.length, f).toBeLessThan(160_000);
    }
  });
});
