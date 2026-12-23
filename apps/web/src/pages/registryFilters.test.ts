import { describe, expect, it } from 'vitest';
import { listQuery } from '../components/ListFilters';

describe('registry filter bars', () => {
  it('sends the filters of a register to the server, encoded, only when set', () => {
    expect(`/terminology/releases${listQuery({ from: '', to: '', status: '', system: '' }, '')}`).toBe('/terminology/releases');
    expect(listQuery({ from: '', to: '', status: 'ACTIVE', system: 'http://loinc.org' }, '')).toBe('?status=ACTIVE&system=http%3A%2F%2Floinc.org');
    expect(listQuery({ from: '2026-01-01', to: '', status: '', role: 'auditor' }, ' Alpha ')).toBe('?from=2026-01-01&role=auditor&search=Alpha');
  });
});
