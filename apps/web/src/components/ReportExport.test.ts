import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '../api';
import { fetchReportCsv } from './ReportExport';

describe('fetchReportCsv', () => {
  it('returns the CSV body on success with one request', async () => {
    const f = vi.fn(async () => new Response('a,b\r\n', { status: 200 }));
    const b = await fetchReportCsv('/programmes/hiv/report/export', f as unknown as typeof fetch);
    expect(await b.text()).toBe('a,b\r\n');
    expect(f).toHaveBeenCalledTimes(1);
  });
  it('raises the original HTTP failure without a second export request', async () => {
    const f = vi.fn(async () => new Response(JSON.stringify({ reason: 'DENIED' }), { status: 403 }));
    const e = await fetchReportCsv('/x', f as unknown as typeof fetch).catch((x: unknown) => x);
    expect(e).toBeInstanceOf(ApiError);
    expect((e as ApiError).status).toBe(403);
    expect((e as ApiError).reason).toBe('DENIED');
    expect(f).toHaveBeenCalledTimes(1);
  });
  it('turns a network rejection into a reportable error', async () => {
    const f = vi.fn(async () => { throw new TypeError('offline'); });
    const e = await fetchReportCsv('/x', f as unknown as typeof fetch).catch((x: unknown) => x);
    expect(e).toBeInstanceOf(ApiError);
    expect((e as ApiError).status).toBe(0);
  });
});
