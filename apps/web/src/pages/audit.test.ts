import { describe, expect, it } from 'vitest';
import { exportActions, exportDownloadPath, periodFromDates } from './audit';
import { actionText, reasonText } from '../codes';

describe('audit evidence export helpers', () => {
  it('turns inclusive dates into a half-open UTC period', () => {
    expect(periodFromDates('2026-01-01', '2026-01-31')).toEqual({ start: '2026-01-01T00:00:00.000Z', end: '2026-02-01T00:00:00.000Z' });
    expect(periodFromDates('2026-02-01', '2026-01-01')).toBeNull();
    expect(periodFromDates('', '2026-01-01')).toBeNull();
  });
  it('downloads from the foundation audit path served by the backend', () => {
    expect('/api/v1' + exportDownloadPath('abc')).toBe('/api/v1/foundation/audit/exports/abc/download');
  });
  it('never offers the requester an approval, and only approved exports are downloadable', () => {
    expect(exportActions({ state: 'REQUESTED', requestedBy: 'me' }, 'me', true)).toEqual([]);
    expect(exportActions({ state: 'REQUESTED', requestedBy: 'other' }, 'me', true)).toEqual(['decide']);
    expect(exportActions({ state: 'REQUESTED', requestedBy: 'other' }, 'me', false)).toEqual([]);
    expect(exportActions({ state: 'APPROVED', requestedBy: 'me' }, 'me', false)).toEqual(['download']);
    expect(exportActions({ state: 'REJECTED', requestedBy: 'other' }, 'me', true)).toEqual([]);
  });
  it('explains every new action and reason in both languages without raw codes', () => {
    for (const a of ['AUDIT_SEARCH', 'AUDIT_EXPORT_REQUEST', 'AUDIT_EXPORT_DECIDE', 'AUDIT_EXPORT_LIST', 'AUDIT_EXPORT_DOWNLOAD'])
      for (const l of ['en', 'fr'] as const) expect(actionText(a, l)).not.toMatch(/[A-Z]{3,}_/);
    for (const r of ['AUDIT_INVALID_PERIOD', 'AUDIT_CHAIN_BROKEN', 'AUDIT_EXPORT_NO_DATA', 'AUDIT_EXPORT_NOT_APPROVED', 'AUDIT_REQUESTER_CANNOT_APPROVE_EXPORT'])
      for (const l of ['en', 'fr'] as const) expect(reasonText(r, l)).not.toMatch(/[A-Z]{3,}_/);
  });
});
