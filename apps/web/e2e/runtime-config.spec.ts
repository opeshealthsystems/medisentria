import { expect, test } from '@playwright/test';

// One build, many environments: /config.json decides where the API lives and which identity provider is used.
test('config.json redirects API calls to the configured server', async ({ page }) => {
  await page.route('**/config.json', (r) => r.fulfill({ json: { apiBase: 'https://api.example.test' } }));
  const hit: string[] = [];
  page.on('request', (rq) => { if (rq.url().includes('/api/v1/')) hit.push(rq.url()); });
  await page.route('https://api.example.test/**', (r) => r.fulfill({ status: 401, headers: { 'access-control-allow-origin': '*' }, json: {} }));
  await page.addInitScript(() => sessionStorage.setItem('medisentria.token', 'x.' + btoa(JSON.stringify({ sub: 'tester' })).replace(/=/g, '') + '.y'));
  await page.goto('/');
  await expect.poll(() => hit.length).toBeGreaterThan(0);
  expect(hit.every((u) => u.startsWith('https://api.example.test/api/v1/'))).toBe(true);
});

test('config.json sets the sign-in provider; the organisation button appears and goes to that provider', async ({ page }) => {
  await page.route('**/config.json', (r) => r.fulfill({ json: { oidcIssuer: 'https://idp.example.test', oidcClientId: 'live-web' } }));
  await page.route('https://idp.example.test/.well-known/openid-configuration', (r) => r.fulfill({ headers: { 'access-control-allow-origin': '*' }, json: { authorization_endpoint: 'https://idp.example.test/authorize', token_endpoint: 'https://idp.example.test/token' } }));
  let authorize = '';
  await page.route('https://idp.example.test/authorize**', (r) => { authorize = r.request().url(); return r.fulfill({ status: 200, body: 'ok' }); });
  await page.goto('/sign-in');
  await page.getByRole('button', { name: /organisation|organization/i }).first().click();
  await expect.poll(() => authorize).toContain('client_id=live-web');
});

test('a broken or hostile config.json never stops the app starting and is never used', async ({ page }) => {
  await page.route('**/config.json', (r) => r.fulfill({ contentType: 'application/json', body: '{"oidcIssuer":"javascript:alert(1)","apiBase":"http://evil.example.test"}' }));
  const external: string[] = [];
  page.on('request', (rq) => { if (rq.url().includes('evil.example.test')) external.push(rq.url()); });
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
  expect(external).toEqual([]);
});

test('a missing config.json (404 or an HTML catch-all) still starts the app', async ({ page }) => {
  await page.route('**/config.json', (r) => r.fulfill({ status: 200, contentType: 'text/html', body: '<html></html>' }));
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
});
