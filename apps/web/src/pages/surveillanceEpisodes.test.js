import { describe, expect, it } from 'vitest';
import { filterEpisodes } from './surveillance';
const ep = (over) => ({ episodeId: 'e1', patientLink: 'link:p1', conditionCode: 'A00', signalIds: ['s1'], derivedClassification: 'CONFIRMED', correctedClassification: null,
    correctionReason: null, effectiveClassification: 'CONFIRMED', ...over });
describe('episode register filters', () => {
    const rows = [ep({}), ep({ episodeId: 'e2', patientLink: 'link:p2', conditionCode: 'B54', effectiveClassification: 'PROBABLE' }), ep({ episodeId: 'e3', conditionCode: 'A01', effectiveClassification: null })];
    it('keeps everything with no filter', () => { expect(filterEpisodes(rows, '', '')).toHaveLength(3); });
    it('filters by current classification, including episodes with none', () => {
        expect(filterEpisodes(rows, 'PROBABLE', '').map((e) => e.episodeId)).toEqual(['e2']);
        expect(filterEpisodes(rows, 'NONE', '').map((e) => e.episodeId)).toEqual(['e3']);
    });
    it('matches condition or person link, case-insensitively', () => {
        expect(filterEpisodes(rows, '', 'b54').map((e) => e.episodeId)).toEqual(['e2']);
        expect(filterEpisodes(rows, '', ' LINK:P1 ').map((e) => e.episodeId)).toEqual(['e1', 'e3']);
        expect(filterEpisodes(rows, 'CONFIRMED', 'link:p2')).toEqual([]);
    });
});
