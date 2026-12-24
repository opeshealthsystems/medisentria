import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// The landing page for countries: real screens, coverage, countries, mobile app and closing. No server is needed.
const DEMO = 'https://demo.example.test/demo';
const asWebsite = (page: Page) => page.route('**/config.js', (r) => r.fulfill({ contentType: 'text/javascript', body: `window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "", oidcClientId: "", apiBase: "", demoUrl: "${DEMO}" };` }));
/** On the public website the address decides the language. */
const HOME = { en: '/', fr: '/fr' } as const;
const WIDTHS = [320, 390, 768, 1024, 1280, 1440];

test.beforeEach(async ({ page }) => { await asWebsite(page); });

for (const lang of ['en', 'fr'] as const) {
  test(`every picture loads, is described and is labelled as invented data (${lang})`, async ({ page }) => {
    for (const width of [390, 1280]) {
      await page.setViewportSize({ width, height: 900 });
      await page.goto(HOME[lang]);
      const shots = page.locator('#screens img');
      await expect(shots).toHaveCount(5);
      await expect(page.getByText(lang === 'en' ? 'Demonstration, invented data' : 'Démonstration, données fictives', { exact: true })).toHaveCount(5);
      for (let i = 0; i < 5; i++) {
        const img = shots.nth(i);
        await expect(img).toHaveAttribute('loading', 'lazy');
        expect(((await img.getAttribute('alt')) ?? '').length).toBeGreaterThan(40);
        const before = await img.boundingBox();
        await img.scrollIntoViewIfNeeded();
        await expect.poll(() => img.evaluate((e: HTMLImageElement) => e.complete && e.naturalWidth)).toBe(width < 768 ? 780 : 1600);
        const after = await img.boundingBox();
        expect(Math.abs(after!.height - before!.height), 'no layout shift when a picture arrives').toBeLessThan(1);
      }
    }
  });

  test(`no accessibility violations with everything loaded (${lang})`, async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    for (const width of [390, 1280]) {
      await page.setViewportSize({ width, height: 900 });
      await page.goto(HOME[lang]);
      await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
      await expect(page.locator('html')).toHaveAttribute('lang', lang);
      expect((await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice']).analyze()).violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(' ')}`), `width ${width}`).toEqual([]);
    }
  });

  test(`no overflow and no short targets from 320 to 1440 (${lang})`, async ({ page }) => {
    for (const width of WIDTHS) {
      await page.setViewportSize({ width, height: 900 });
      await page.goto(HOME[lang]);
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth), `overflow at ${width}`).toBe(true);
      expect(await page.locator('main a:visible, main button:visible').evaluateAll((els) => els.filter((e) => e.getBoundingClientRect().height < 43.5).map((e) => e.textContent)), `targets at ${width}`).toEqual([]);
    }
  });
}

test('the legend of the hero drawing keeps clear of its frame', async ({ page }) => {
  await page.goto('/');
  const inset = await page.evaluate(() => document.querySelector('.hm-legend li')!.getBoundingClientRect().left - document.querySelector('.hm-plates')!.getBoundingClientRect().left);
  expect(inset).toBeGreaterThanOrEqual(16);
});

test('leads countries to the deployment, licence and platform pages, and to a person', async ({ page }) => {
  await page.goto('/');
  const countries = page.locator('#countries');
  for (const path of ['/for-countries', '/licensing', '/platform']) await expect(countries.locator(`a[href="${path}"]`)).toHaveCount(1);
  await expect(countries).toContainText('not in national use');
  await expect(page.getByRole('main').getByRole('link', { name: 'Contact us' })).toHaveAttribute('href', /^https:\/\/opeshealthsystems\.com\//);
  await countries.getByRole('link', { name: /Licences and intellectual property/ }).click();
  await expect(page).toHaveURL(/\/licensing$/);
});

test('offers the Android demonstration app and says there is none for iPhone', async ({ page }) => {
  await page.goto('/');
  const app = page.locator('#mobile-app');
  await expect(app.getByRole('link', { name: 'Download for Android' })).toHaveAttribute('href', '/downloads/medisentria-demo.apk');
  await expect(app.getByRole('link', { name: 'Licences of the open-source parts' })).toHaveAttribute('href', '/downloads/medisentria-demo-licences.txt');
  await expect(app).toContainText('Demonstration app');
  await expect(app).toContainText('invented data');
  await expect(app).toContainText('iPhone: not available yet');
});

test('no text starts invisible: nothing on the page fades in', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  const fades = await page.evaluate(() => document.getAnimations().flatMap((a) => (a.effect as KeyframeEffect).getKeyframes()).filter((k) => k.opacity !== undefined).length);
  expect(fades).toBe(0);
  expect((await new AxeBuilder({ page }).include('.hm-hero').withRules(['color-contrast']).analyze()).violations).toEqual([]);
});

for (const home of ['/', '/fr']) {
  test(`${home}: sections can be linked to, and links keep the language`, async ({ page }) => {
    await page.goto(`${home}#mobile-app`);
    await expect(page.locator('#mobile-app')).toBeInViewport();
    await expect(page.locator('#mobile-app a[download]')).toHaveAttribute('href', '/downloads/medisentria-demo.apk');
    const base = home === '/' ? '' : home;
    await page.locator(`#countries a[href="${base}/platform"]`).click();
    await expect(page).toHaveURL(new RegExp(`//[^/]+${base}/platform$`));
  });
}
