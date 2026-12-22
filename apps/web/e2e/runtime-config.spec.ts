import { expect, test } from '@playwright/test';

// One build, many environments: /config.js decides where the API lives and which identity provider is used.
const js = (obj: unknown) => `window.__MEDISENTRIA_CONFIG__ = ${JSON.stringify(obj)};`;
const serve = (body: string, status = 200, contentType = 'application/javascript') => (r: import('@playwright/test').Route) => r.fulfill({ status, contentType, body });

test('config.js redirects API calls to the configured server', async ({ page }) => {
  await page.route('**/config.js', serve(js({ apiBase: 'https://api.example.test' })));
  const hit: string[] = [];
  page.on('request', (rq) => { if (rq.url().includes('/api/v1/')) hit.push(rq.url()); });
  await page.route('https://api.example.test/**', (r) => r.fulfill({ status: 401, headers: { 'access-control-allow-origin': '*' }, json: {} }));
  await page.addInitScript(() => sessionStorage.setItem('medisentria.token', 'x.' + btoa(JSON.stringify({ sub: 'tester' })).replace(/=/g, '') + '.y'));
  await page.goto('/');
  await expect.poll(() => hit.length).toBeGreaterThan(0);
  expect(hit.every((u) => u.startsWith('https://api.example.test/api/v1/'))).toBe(true);
});

test('config.js sets the sign-in provider; the organisation button appears and goes to that provider', async ({ page }) => {
  await page.route('**/config.js', serve(js({ oidcIssuer: 'https://idp.example.test', oidcClientId: 'live-web' })));
  await page.route('https://idp.example.test/.well-known/openid-configuration', (r) => r.fulfill({ headers: { 'access-control-allow-origin': '*' }, json: { authorization_endpoint: 'https://idp.example.test/authorize', token_endpoint: 'https://idp.example.test/token' } }));
  let authorize = '';
  await page.route('https://idp.example.test/authorize**', (r) => { authorize = r.request().url(); return r.fulfill({ status: 200, body: 'ok' }); });
  await page.goto('/sign-in');
  await page.getByRole('button', { name: /organisation|organization/i }).first().click();
  await expect.poll(() => authorize).toContain('client_id=live-web');
});

test('a hostile config.js never stops the app starting and is never used', async ({ page }) => {
  await page.route('**/config.js', serve(js({ oidcIssuer: 'javascript:alert(1)', apiBase: 'http://evil.example.test' })));
  const external: string[] = [];
  page.on('request', (rq) => { if (rq.url().includes('evil.example.test')) external.push(rq.url()); });
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
  expect(external).toEqual([]);
});

test('a missing config.js (404, or an HTML catch-all page) still starts the app', async ({ page }) => {
  await page.route('**/config.js', serve('<html></html>', 200, 'text/html'));
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
  await page.unroute('**/config.js');
  await page.route('**/config.js', serve('not found', 404, 'text/plain'));
  await page.reload();
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
});

test('the app is drawn by the time the page has loaded (no waiting on a separate settings request)', async ({ page }) => {
  await page.goto('/');
  // goto resolves at the load event: the app must already be drawn then (settings arrive with the page, not in a later request).
  expect(await page.locator('#root').evaluate((el) => el.childElementCount)).toBeGreaterThan(0);
});
