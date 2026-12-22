import { describe, expect, it } from 'vitest';
import { MAX_BYTES, problemText } from './imports';
import { reasonText } from '../codes';
const cols = [{ key: 'facility_ref', labelEn: 'Facility identifier', labelFr: 'Identifiant de l’établissement', type: 'UUID', required: true, allowed: [], formatEn: '', formatFr: '', example: '' }];
describe('import problem text', () => {
    it('names the column in the reader language and explains the code', () => {
        expect(problemText('facility_ref:UNKNOWN_FACILITY', cols, 'en')).toBe(`Facility identifier: ${reasonText('UNKNOWN_FACILITY', 'en')}`);
        expect(problemText('facility_ref:UNKNOWN_FACILITY', cols, 'fr')).toContain('Identifiant de l’établissement');
        expect(problemText('DUPLICATE_IN_FILE', cols, 'fr')).toBe(reasonText('DUPLICATE_IN_FILE', 'fr'));
        expect(problemText('FILE:sex:INVALID_VALUE', cols, 'en')).toBe(`sex: ${reasonText('INVALID_VALUE', 'en')}`);
    });
    it('never shows a raw row code', () => {
        for (const c of ['REQUIRED', 'OUT_OF_SCOPE', 'ALREADY_EXISTS', 'EXAMPLE_ROW', 'WRONG_CELL_COUNT', 'STALE_SOURCE_VERSION'])
            expect(problemText(c, cols, 'en')).not.toMatch(/[A-Z]{3,}_/);
    });
    it('limits uploads to 2 MB, like the server', () => { expect(MAX_BYTES).toBe(2_000_000); });
});
