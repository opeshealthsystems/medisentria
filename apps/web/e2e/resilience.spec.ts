import { expect, test, type Page } from '@playwright/test';
import { AREAS } from '../src/routes';

// Every delivered page must survive empty or unexpected API answers: [] , {} , and 204 No Content (undefined body).
// The API is stubbed, so this is rendering evidence only; server behaviour is proven by the Java integration tests.
const caps = Array.from(new Set(AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])));
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const ID = '11111111-1111-1111-1111-111111111111';
type Shape = 'array' | 'object' | 'no-content';

async function boot(page: Page, shape: () => Shape, crashes: string[]) {
  page.on('pageerror', (e) => crashes.push(`pageerror: ${e.message}`));
  page.on('console', (m) => { if (m.type() === 'error' && /Page failed to render|Uncaught/.test(m.text())) crashes.push(m.text()); });
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    if (/\/access\/me$/.test(new URL(r.request().url()).pathname)) return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    return shape() === 'no-content' ? r.fulfill({ status: 204, body: '' }) : r.fulfill({ json: shape() === 'array' ? [] : {} });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}

for (const a of AREAS) {
  const urls = [a.base, ...(a.hasReports ? [`${a.base}/reports`] : []), ...(a.hasRecords ? [`${a.base}/records/${ID}`] : [])];
  test(`${a.base} renders without crashing on [], {} and empty responses`, async ({ page }) => {
    test.setTimeout(90_000);
    const failures: unknown[] = [];
    const crashes: string[] = [];
    let current: Shape = 'array';
    await boot(page, () => current, crashes);
    for (const shape of ['array', 'object', 'no-content'] as const) {
      current = shape;
      for (const url of urls) {
        crashes.length = 0;
        await page.goto(url);
        await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
        // Let every stubbed request settle; pages that poll never go idle, so this wait is bounded.
        await page.waitForLoadState('networkidle', { timeout: 3_000 }).catch(() => undefined);
        const boundary = await page.locator('.page-error').count();
        if (boundary || crashes.length) failures.push({ shape, url, boundary, crashes: crashes.map((c) => c.slice(0, 400)) });
      }
    }
    expect(failures).toEqual([]);
  });
}
