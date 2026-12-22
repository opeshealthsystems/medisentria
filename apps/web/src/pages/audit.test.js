import { describe, expect, it } from 'vitest';
import { appendPage, asRegisterPage, EMPTY_FILTER, exportActions, exportDownloadPath, periodFromDates, registerQuery } from './audit';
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
            for (const l of ['en', 'fr'])
                expect(actionText(a, l)).not.toMatch(/[A-Z]{3,}_/);
        for (const r of ['AUDIT_INVALID_PERIOD', 'AUDIT_CHAIN_BROKEN', 'AUDIT_EXPORT_NO_DATA', 'AUDIT_EXPORT_NOT_APPROVED', 'AUDIT_REQUESTER_CANNOT_APPROVE_EXPORT'])
            for (const l of ['en', 'fr'])
                expect(reasonText(r, l)).not.toMatch(/[A-Z]{3,}_/);
    });
});
describe('audit register query', () => {
    it('asks newest-first with no filters and no cursor', () => {
        expect(registerQuery(EMPTY_FILTER, null)).toBe('/audit/register?limit=50');
    });
    it('sends period, actor, action, record type, result and the cursor', () => {
        const q = registerQuery({ from: '2026-01-01', to: '2026-01-31', actor: ' user-1 ', action: 'FACILITY_APPROVE', resourceType: 'facility', decision: 'DENY' }, 42);
        const u = new URLSearchParams(q.split('?')[1]);
        expect(u.get('from')).toBe('2026-01-01T00:00:00.000Z');
        expect(u.get('to')).toBe('2026-02-01T00:00:00.000Z');
        expect(u.get('actor')).toBe('user-1');
        expect(u.get('action')).toBe('FACILITY_APPROVE');
        expect(u.get('resourceType')).toBe('facility');
        expect(u.get('decision')).toBe('DENY');
        expect(u.get('beforeSeq')).toBe('42');
    });
    it('refuses a half-filled or reversed period', () => {
        expect(registerQuery({ ...EMPTY_FILTER, from: '2026-01-01' }, null)).toBeNull();
        expect(registerQuery({ ...EMPTY_FILTER, from: '2026-02-01', to: '2026-01-01' }, null)).toBeNull();
    });
});
describe('older-page responses after a filter change', () => {
    it('drops a page requested under the previous filter', () => {
        const before = registerQuery(EMPTY_FILTER, null);
        const after = registerQuery({ ...EMPTY_FILTER, action: 'FACILITY_APPROVE' }, null);
        expect(appendPage(null, before, after, { items: [1, 2], nextBeforeSeq: 5 })).toBeNull();
    });
    it('appends pages for the current filter and never mixes in rows kept from another filter', () => {
        const k = registerQuery(EMPTY_FILTER, null);
        const one = appendPage(null, k, k, { items: [3], nextBeforeSeq: 3 });
        expect(appendPage(one, k, k, { items: [2], nextBeforeSeq: null })).toEqual({ key: k, items: [3, 2], next: null });
        expect(appendPage({ key: 'old', items: [9], next: 9 }, k, k, { items: [1], nextBeforeSeq: null })).toEqual({ key: k, items: [1], next: null });
    });
});
describe('empty or malformed register responses', () => {
    it('treats [], null, an empty body or a missing items list as an empty page', () => {
        for (const x of [[], null, undefined, '', {}, { items: null }])
            expect(asRegisterPage(x)).toEqual({ items: [], nextBeforeSeq: null });
    });
    it('keeps a well-formed page', () => {
        expect(asRegisterPage({ items: [1], nextBeforeSeq: 4 })).toEqual({ items: [1], nextBeforeSeq: 4 });
    });
});
