import { expect, test } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// A website that only presents the platform: config.js sets demoUrl, so every way in leads to the demonstration.
const DEMO = 'https://demo.example.test/demo';
const PAGES = ['/', '/about', '/what-we-monitor', '/who-it-is-for', '/request-access', '/certificates'];

test.beforeEach(async ({ page }) => {
  await page.route('**/config.js', (r) => r.fulfill({ contentType: 'text/javascript', body: `window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "", oidcClientId: "", apiBase: "", demoUrl: "${DEMO}" };` }));
  await page.route(`${DEMO}**`, (r) => r.fulfill({ contentType: 'text/html', body: '<h1>Demonstration</h1>' }));
});

/** The French address of a page: /fr/about, and /fr for the home page. */
const french = (path: string) => `/fr${path === '/' ? '' : path}`;

for (const path of [...PAGES, ...PAGES.map(french)]) {
  test(`${path} offers the demo and never the sign-in`, async ({ page }) => {
    await page.goto(path);
    await expect(page.getByRole('banner').locator(`a[href="${DEMO}"]`)).toHaveCount(1);
    await expect(page.locator('a[href*="/sign-in"]')).toHaveCount(0);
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
  await page.getByRole('link', { name: 'FR', exact: true }).click();
  await expect(page).toHaveURL(/\/fr$/);
  await expect(page.getByRole('main').getByRole('link', { name: 'Voir la démonstration' })).toHaveCount(2);
});

// Every public page has an address in each language, and the address decides: the switch leads to the same page and back, and a
// language stored earlier (here always the other one) never wins over the address.
const ALL_PAGES = [...PAGES, '/for-countries', '/licensing', '/platform'];
for (const path of ALL_PAGES) {
  test(`${path}: the language switch leads to the same page in the other language and back`, async ({ page }) => {
    const lang = page.getByRole('banner').getByRole('group', { name: /^(Language|Langue)$/ });
    const h1 = page.getByRole('heading', { level: 1 });
    const pathname = () => new URL(page.url()).pathname;
    const store = (l: string) => page.evaluate((v) => localStorage.setItem('medisentria.lang', v), l);
    const shows = async (l: 'en' | 'fr') => {
      await expect.poll(pathname).toBe(l === 'fr' ? french(path) : path);
      await expect(page.locator('html')).toHaveAttribute('lang', l);
      await expect(lang.getByRole('link')).toHaveCount(2);
      await expect(lang.locator('[aria-current="true"]')).toHaveText(l.toUpperCase());
      await expect(page.getByRole('contentinfo')).toContainText(l === 'fr' ? 'Chaque page est disponible en français' : 'Every page is available in English');
    };
    await page.goto(path);
    await store('fr');
    await page.reload();
    await shows('en');
    const english = await h1.innerText();
    await lang.getByRole('link', { name: 'FR', exact: true }).click();
    await shows('fr');
    await store('en');
    await page.reload();
    await shows('fr');
    expect(await h1.innerText()).not.toBe(english);
    await lang.getByRole('link', { name: 'EN', exact: true }).click();
    await shows('en');
    await expect(h1).toHaveText(english, { useInnerText: true });
  });
}

for (const path of ['/sign-in', '/verify', '/my-health', '/overview']) {
  test(`${path} leads to the demonstration`, async ({ page }) => { await page.goto(path); await expect(page).toHaveURL(DEMO); });
}

test('no overflow at any width and no accessibility violations', async ({ page }) => {
  for (const home of ['/', '/fr']) {
    for (const width of [360, 768, 1024, 1440]) {
      await page.setViewportSize({ width, height: 800 });
      await page.goto(home);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth), `${home} width ${width}`).toBe(true);
    }
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  }
});
