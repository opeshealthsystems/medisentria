import { describe, expect, it } from 'vitest';
import { pubDictionaries } from './publicText';
import { isLocalTestIssuer, tokenPasteAllowed } from './oidc';
import { ApiError, isStepUpRequired } from './api';
const CODE = /\b(CORE|MS|MF|SCR|P0\d)[-_ ]?\d+/;
const BANNED_CLAIMS = /\b(certified|approved for national|production[- ]ready|fully compliant)\b/i;
describe('public text', () => {
    const en = pubDictionaries.en, fr = pubDictionaries.fr;
    it('English and French have exactly the same keys and no empty text', () => {
        expect(Object.keys(fr).sort()).toEqual(Object.keys(en).sort());
        for (const lang of [en, fr])
            for (const v of Object.values(lang))
                expect(v.trim().length).toBeGreaterThan(0);
    });
    it('French is actually translated, not a copy of English (apart from names)', () => {
        const same = Object.keys(en).filter((k) => en[k] === fr[k] && en[k].length > 12);
        expect(same).toEqual([]);
    });
    it('shows no module or screen codes', () => {
        for (const lang of [en, fr])
            for (const v of Object.values(lang))
                expect(v).not.toMatch(CODE);
    });
    it('makes no readiness or certification claim while the release gates are open', () => {
        for (const v of Object.values(en))
            if (!/not yet been approved/.test(v))
                expect(v).not.toMatch(BANNED_CLAIMS);
        expect(en['pub.footerPilot']).toMatch(/pilot/i);
        expect(fr['pub.footerPilot']).toMatch(/pilote/i);
    });
});
describe('sign-in helpers', () => {
    it('treats only a provider on this machine as the test provider', () => {
        expect(isLocalTestIssuer('http://127.0.0.1:9999/synthetic')).toBe(true);
        expect(isLocalTestIssuer('http://localhost:9999/synthetic')).toBe(true);
        expect(isLocalTestIssuer('https://login.example.org/realms/health')).toBe(false);
        expect(isLocalTestIssuer('https://localhost.evil.example/x')).toBe(false);
        expect(isLocalTestIssuer('not a url')).toBe(false);
        expect(isLocalTestIssuer(undefined)).toBe(false);
    });
    it('token paste stays off in a production build', () => {
        expect(tokenPasteAllowed({ DEV: false })).toBe(false);
        expect(tokenPasteAllowed({ DEV: false, VITE_ALLOW_TOKEN_SIGNIN: 'true' })).toBe(true);
    });
    it('recognises only the exact step-up refusal', () => {
        expect(isStepUpRequired(new ApiError(403, 'STEP_UP_REQUIRED'))).toBe(true);
        expect(isStepUpRequired(new ApiError(403, 'FORBIDDEN'))).toBe(false);
        expect(isStepUpRequired(new ApiError(401, 'STEP_UP_REQUIRED'))).toBe(false);
        expect(isStepUpRequired(new Error('x'))).toBe(false);
    });
});
