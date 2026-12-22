import { describe, expect, it } from 'vitest';
import { filterVersions } from './regions';
import { releaseQuery } from './codeSets';
describe('registry filter bars', () => {
    const v = (status, authorityRef, countryCode = 'CM') => ({ status, authorityRef, countryCode });
    it('filters area versions by status and authority or country text', () => {
        const rows = [v('DRAFT', 'synthetic-authority'), v('PUBLISHED', 'other-board'), v('PUBLISHED', 'synthetic-authority', 'GA')];
        expect(filterVersions(rows, '', '')).toHaveLength(3);
        expect(filterVersions(rows, 'PUBLISHED', '')).toHaveLength(2);
        expect(filterVersions(rows, 'PUBLISHED', ' SYNTHETIC ')).toEqual([rows[2]]);
        expect(filterVersions(rows, '', 'ga')).toEqual([rows[2]]);
    });
    it('sends code set filters to the server, encoded, only when set', () => {
        expect(releaseQuery('', '')).toBe('/terminology/releases');
        expect(releaseQuery('http://loinc.org', 'ACTIVE')).toBe('/terminology/releases?system=http%3A%2F%2Floinc.org&status=ACTIVE');
        expect(releaseQuery('', 'IMPORTED')).toBe('/terminology/releases?status=IMPORTED');
    });
});
