import { describe, expect, it } from 'vitest';
import { AUDIENCE_GROUP_IDS, AUDIENCE_ROLES, NON_INTERACTIVE_ROLES, audienceRoleCount, unplacedRoles } from './audience';
import { audienceDictionaries } from './audienceText';
import { ROLE_LABELS } from './labels';
const CODE = /\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d+/;
describe('audience groups', () => {
    it('places every role exactly once (people) or marks it as a system', () => {
        const all = [...NON_INTERACTIVE_ROLES, ...AUDIENCE_GROUP_IDS.flatMap((g) => AUDIENCE_ROLES[g])];
        expect(new Set(all).size).toBe(all.length);
        expect(unplacedRoles()).toEqual([]);
        for (const k of all)
            expect(ROLE_LABELS[k], k).toBeDefined();
        expect(all.length).toBe(Object.keys(ROLE_LABELS).length);
        expect(audienceRoleCount()).toBe(Object.keys(ROLE_LABELS).length - NON_INTERACTIVE_ROLES.length);
    });
    it('every group has people and a name and description in both languages', () => {
        for (const id of AUDIENCE_GROUP_IDS) {
            expect(AUDIENCE_ROLES[id].length).toBeGreaterThan(0);
            for (const lang of ['en', 'fr']) {
                expect(audienceDictionaries[lang][`aud.g.${id}.name`].length).toBeGreaterThan(0);
                expect(audienceDictionaries[lang][`aud.g.${id}.does`].length).toBeGreaterThan(0);
                expect(audienceDictionaries[lang][`aud.g.${id}.sees`].length).toBeGreaterThan(0);
            }
        }
    });
});
describe('audience safeguards', () => {
    it('has exactly four numbered statements in both languages', () => {
        for (const lang of ['en', 'fr']) {
            const keys = Object.keys(audienceDictionaries[lang]).filter((k) => /^aud\.safe\d$/.test(k));
            expect(keys.sort()).toEqual(['aud.safe1', 'aud.safe2', 'aud.safe3', 'aud.safe4']);
        }
    });
});
describe('audience text', () => {
    const en = audienceDictionaries.en, fr = audienceDictionaries.fr;
    it('English and French have the same keys, none empty, and no module codes', () => {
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
});
