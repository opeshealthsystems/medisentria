import { expect, test } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// A website that only presents the platform: config.js sets demoUrl, so every way in leads to the demonstration.
const DEMO = 'https://demo.example.test/demo';
const PAGES = ['/', '/about', '/what-we-monitor', '/who-it-is-for', '/request-access', '/certificates'];

test.beforeEach(async ({ page }) => {
  await page.route('**/config.js', (r) => r.fulfill({ contentType: 'text/javascript', body: `window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "", oidcClientId: "", apiBase: "", demoUrl: "${DEMO}" };` }));
  await page.route(`${DEMO}**`, (r) => r.fulfill({ contentType: 'text/html', body: '<h1>Demonstration</h1>' }));
});

for (const path of PAGES) {
  test(`${path} offers the demo and never the sign-in`, async ({ page }) => {
    await page.goto(path);
    await expect(page.getByRole('banner').locator(`a[href="${DEMO}"]`)).toHaveCount(1);
    await expect(page.locator('a[href^="/sign-in"]')).toHaveCount(0);
  });
}

test('the main button opens the demonstration, and the page warns against real details', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('main')).toContainText('invented data only');
  await page.getByRole('main').getByRole('link', { name: 'Try the demo' }).first().click();
  await expect(page).toHaveURL(DEMO);
});

test('French visitors get the French button', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'FR', exact: true }).click();
  await expect(page.getByRole('main').getByRole('link', { name: 'Essayer la démonstration' })).toHaveCount(2);
});

for (const path of ['/sign-in', '/verify', '/my-health', '/overview']) {
  test(`${path} leads to the demonstration`, async ({ page }) => { await page.goto(path); await expect(page).toHaveURL(DEMO); });
}

test('no overflow at any width and no accessibility violations', async ({ page }) => {
  for (const width of [360, 768, 1024, 1440]) {
    await page.setViewportSize({ width, height: 800 });
    await page.goto('/');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth), `width ${width}`).toBe(true);
  }
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
});
