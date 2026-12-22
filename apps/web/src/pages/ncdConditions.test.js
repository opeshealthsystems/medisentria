import { describe, expect, it } from 'vitest';
import { cohortChoice, conditionName } from './ncdConditions';
describe('NCD cohort choices', () => {
    it('tells apart two conditions of the same person', () => {
        const a = cohortChoice({ patientLink: 'link:p1', conditionCode: 'I10' }, 'en');
        const b = cohortChoice({ patientLink: 'link:p1', conditionCode: 'E11' }, 'en');
        expect(a).not.toEqual(b);
        expect(a).toBe('link:p1 — Hypertension (I10)');
        expect(b).toBe('link:p1 — Type 2 diabetes (E11)');
    });
    it('names conditions in French and falls back to the code', () => {
        expect(conditionName('E11', 'fr')).toBe('Diabète de type 2 (E11)');
        expect(conditionName('X99', 'fr')).toBe('X99');
    });
});
