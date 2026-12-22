import { describe, expect, it } from 'vitest';
import { mayBeCapped } from './ui';
describe('list size notice', () => {
    it('flags only lists whose size equals a server load limit', () => {
        for (const n of [100, 200, 300, 500, 1000])
            expect(mayBeCapped(n)).toBe(true);
        for (const n of [0, 1, 7, 99, 101, 199, 201, 499])
            expect(mayBeCapped(n)).toBe(false);
    });
});
