import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '../api';
import { fetchReportCsv, recipientRef, recipientValid } from './ReportExport';

describe('fetchReportCsv', () => {
  it('returns the CSV body on success with one request', async () => {
    const f = vi.fn(async () => new Response('a,b\r\n', { status: 200 }));
    const b = await fetchReportCsv('/programmes/hiv/report/export', 'Ministry of Health', f as unknown as typeof fetch);
    expect(await b.text()).toBe('a,b\r\n');
    expect(f).toHaveBeenCalledTimes(1);
    expect((f.mock.calls as unknown as [string, RequestInit][])[0][1].headers).toMatchObject({ 'X-Export-Recipient': 'Ministry-of-Health' });
  });
  it('turns a typed recipient into a reference the server accepts', () => {
    expect(recipientRef(' Ministère de la Santé ')).toBe('Ministere-de-la-Sante');
    expect(recipientValid('Direction régionale, Centre')).toBe(false);
    expect(recipientValid('   ')).toBe(false);
  });
  it('raises the original HTTP failure without a second export request', async () => {
    const f = vi.fn(async () => new Response(JSON.stringify({ reason: 'DENIED' }), { status: 403 }));
    const e = await fetchReportCsv('/x', 'moh', f as unknown as typeof fetch).catch((x: unknown) => x);
    expect(e).toBeInstanceOf(ApiError);
    expect((e as ApiError).status).toBe(403);
    expect((e as ApiError).reason).toBe('DENIED');
    expect(f).toHaveBeenCalledTimes(1);
  });
  it('turns a network rejection into a reportable error', async () => {
    const f = vi.fn(async () => { throw new TypeError('offline'); });
    const e = await fetchReportCsv('/x', 'moh', f as unknown as typeof fetch).catch((x: unknown) => x);
    expect(e).toBeInstanceOf(ApiError);
    expect((e as ApiError).status).toBe(0);
  });
});
