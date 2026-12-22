import { describe, expect, it } from 'vitest';
import { lastMonths, period } from './dashboardExplore';
import { isoMonth, registerCode, validFilter } from '../hooks/useUrlFilters';

describe('dashboard period', () => {
  const months = lastMonths(36, 'UTC', new Date('2026-01-31T23:30:00Z'));
  it('offers whole months across a year end', () => { expect(months.slice(0, 3)).toEqual(['2026-01', '2025-12', '2025-11']); expect(months).toHaveLength(36); });
  it('uses the country’s month, not the browser’s or UTC', () => { expect(lastMonths(1, 'Africa/Douala', new Date('2026-01-31T23:30:00Z'))).toEqual(['2026-02']); });
  it('defaults to twelve months and never ends before it starts', () => {
    expect(period('', '', months)).toEqual({ from: '2025-02', to: '2026-01' });
    expect(period('2025-12', '2025-10', months)).toEqual({ from: '2025-10', to: '2025-10' });
    expect(period('1999-01', '2999-01', months)).toEqual({ from: '2025-02', to: '2026-01' });
    expect(period('', months[35], months)).toEqual({ from: months[35], to: months[35] });
  });
  it('accepts only months and register codes from the address bar', () => {
    expect(validFilter(isoMonth, '2026-13')).toBe(''); expect(validFilter(isoMonth, '2026-12')).toBe('2026-12');
    expect(validFilter(registerCode, 'R1<script>')).toBe(''); expect(validFilter(registerCode, 'CM-CE')).toBe('CM-CE');
  });
});
