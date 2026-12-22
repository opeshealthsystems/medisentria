import { describe, expect, it } from 'vitest';
import { accountRecordId, accountsPath, parseRecordId, periodQuery, periodValid } from './accountSecurityQuery';
describe('account security queries', () => {
    it('builds a filtered, paged account register path', () => {
        expect(accountsPath({ status: '', search: '' })).toBe('/identity/accounts?limit=50');
        expect(accountsPath({ status: 'SUSPENDED', search: ' alpha ', cursor: 'beta-1' }, 20)).toBe('/identity/accounts?status=SUSPENDED&search=alpha&cursor=beta-1&limit=20');
    });
    it('turns a day range into an exclusive ISO period', () => {
        expect(periodQuery('', '')).toBe('');
        expect(periodQuery('2026-12-01', '2026-12-01')).toBe('?from=2026-12-01T00%3A00%3A00.000Z&to=2026-12-02T00%3A00%3A00.000Z');
    });
    it('refuses a period that ends before it starts', () => {
        expect(periodValid('2026-12-02', '2026-12-01')).toBe(false);
        expect(periodValid('2026-12-01', '')).toBe(true);
    });
    it('never puts a module code in a path', () => {
        expect(accountsPath({ status: '', search: '' })).not.toMatch(/core-0|CORE/i);
    });
    it('keeps account and event record ids distinct, even for numeric account ids', () => {
        expect(parseRecordId(accountRecordId('3'))).toEqual({ kind: 'account', subject: '3' });
        expect(parseRecordId('3')).toEqual({ kind: 'event', seq: '3' });
        expect(parseRecordId(accountRecordId('account-x'))).toEqual({ kind: 'account', subject: 'account-x' });
    });
});
