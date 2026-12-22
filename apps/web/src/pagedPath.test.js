import { describe, expect, it } from 'vitest';
import { pagedPath } from './api';
describe('pagedPath', () => {
    it('leaves the first page path alone and adds the cursor with the right separator', () => {
        expect(pagedPath('/surveillance/signals', null)).toBe('/surveillance/signals');
        expect(pagedPath('/surveillance/signals', '123_abc')).toBe('/surveillance/signals?cursor=123_abc');
        expect(pagedPath('/surveillance/signals?state=CANDIDATE', '123_abc')).toBe('/surveillance/signals?state=CANDIDATE&cursor=123_abc');
        expect(pagedPath('/x', null, 5)).toBe('/x?limit=5');
        expect(pagedPath('/x?lang=fr', 'a b', 5)).toBe('/x?lang=fr&cursor=a%20b&limit=5');
    });
});
