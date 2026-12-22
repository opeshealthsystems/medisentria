import { describe, expect, it } from 'vitest';
import { accessDictionaries } from './accessText';
const CODE = /\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d+/;
// This page must not present any contact detail or form: none exists, and inventing one would mislead visitors.
const CONTACT = /@|https?:|www\.|\+\d|\b\d{3}[ -]\d{2,}/i;
describe('request access text', () => {
    const en = accessDictionaries.en, fr = accessDictionaries.fr;
    it('English and French have the same keys, none empty, no module codes', () => {
        expect(Object.keys(fr).sort()).toEqual(Object.keys(en).sort());
        for (const d of [en, fr])
            for (const v of Object.values(d)) {
                expect(v.trim().length).toBeGreaterThan(0);
                expect(v).not.toMatch(CODE);
            }
    });
    it('French is translated, not copied', () => {
        const same = Object.keys(en).filter((k) => en[k] === fr[k] && en[k].length > 12);
        expect(same).toEqual([]);
    });
    it('invents no email, phone, link or form', () => {
        for (const d of [en, fr])
            for (const v of Object.values(d))
                expect(v).not.toMatch(CONTACT);
    });
    it('says plainly that there is no public sign-up and nothing is collected', () => {
        expect(en['ra.lead']).toMatch(/no public sign-up/i);
        expect(en['ra.lead']).toMatch(/nothing is collected/i);
        expect(fr['ra.lead']).toMatch(/pas d’inscription publique/i);
    });
});
