import { describe, expect, it } from 'vitest';
import { afterSubmitTarget, queueCursor, queuePath, validMoves } from './facilities';
describe('facility review steps', () => {
    it('offers only the transition valid for the current state', () => {
        expect(validMoves('SUBMITTED')).toEqual(['approval']);
        expect(validMoves('DUPLICATE_FLAGGED')).toEqual(['duplicate-resolution']);
        expect(validMoves('APPROVED')).toEqual(['activation']);
        for (const s of ['ACTIVATED', 'REJECTED', 'SUSPENDED'])
            expect(validMoves(s)).toEqual([]);
    });
    it('does not send a submitter without read access to a record they cannot open', () => {
        expect(afterSubmitTarget(false, 'abc')).toBeNull();
        expect(afterSubmitTarget(true, 'abc')).toBe('/facilities/records/abc');
    });
    it('builds the queue query with state and cursor', () => {
        expect(queuePath('', null)).toBe('/facilities/review-queue?limit=50');
        expect(queuePath('APPROVED', 'x~y')).toBe('/facilities/review-queue?state=APPROVED&cursor=x%7Ey&limit=50');
    });
});
describe('review queue cursor after a stage change', () => {
    const page = (nextCursor) => ({ items: [], nextCursor });
    it('gives no cursor while the first page for the newly selected stage is still loading', () => {
        expect(queueCursor('APPROVED', { state: '', page: page('old~cursor') }, null)).toBeNull();
        expect(queueCursor('APPROVED', null, null)).toBeNull();
    });
    it('uses the first page cursor, then the latest more-page cursor, of the selected stage only', () => {
        expect(queueCursor('APPROVED', { state: 'APPROVED', page: page('a1') }, null)).toBe('a1');
        expect(queueCursor('APPROVED', { state: 'APPROVED', page: page('a1') }, { state: 'APPROVED', next: 'a2' })).toBe('a2');
        expect(queueCursor('APPROVED', { state: 'APPROVED', page: page('a1') }, { state: '', next: 'x' })).toBe('a1');
    });
});
