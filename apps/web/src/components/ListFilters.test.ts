import { describe, expect, it } from 'vitest';
import { listQuery } from './ListFilters';

describe('list filters', () => {
  it('sends only what was chosen, encoded', () => {
    expect(listQuery({ from: '', to: '', status: '' }, '  ')).toBe('');
    expect(listQuery({ from: '2026-01-01', to: '', status: 'SENT' }, ' a&b ')).toBe('?from=2026-01-01&status=SENT&search=a%26b');
  });
});
