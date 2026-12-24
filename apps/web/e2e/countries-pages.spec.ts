import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Pages for governments and organisations: open to anyone, in English and French, at phone and desktop width.
const PAGES = ['/for-countries', '/licensing', '/platform', '/what-we-monitor'];
const CODE = /\b(CORE|MS|MF)[-_ ]?\d+|\b[MS]\d{2}\b/;
const open = async (page: Page, path: string, lang: 'en' | 'fr', width: number) => {
  await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.setViewportSize({ width, height: 900 });
  await page.goto(path);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
};

for (const path of PAGES) for (const lang of ['en', 'fr'] as const) for (const width of [360, 1280]) {
  test(`${path} (${lang}, ${width}px): one h1, ordered headings, no overflow, readable, 44px targets, accessible`, async ({ page }) => {
    await open(page, path, lang, width);
    await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
    const r = await page.evaluate(() => {
      const levels = [...document.querySelectorAll('main h1, main h2, main h3, main h4')].map((h) => Number(h.tagName[1]));
      const visible = (e: HTMLElement) => e.offsetParent !== null && !e.classList.contains('skip');
      return {
        lang: document.documentElement.lang,
        skips: levels.filter((l, i) => i > 0 && l > levels[i - 1] + 1).length,
        overflow: document.documentElement.scrollWidth > document.documentElement.clientWidth,
        small: [...document.querySelectorAll<HTMLElement>('main *')].filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).length,
        short: [...document.querySelectorAll<HTMLElement>('main a[href], main button, main input')].filter(visible).filter((e) => e.getBoundingClientRect().height < 43.5).map((e) => e.textContent!.trim().slice(0, 30)),
        text: document.body.innerText,
        deadAnchors: [...document.querySelectorAll('main a[href^="#"]')].map((a) => a.getAttribute('href')!.slice(1)).filter((id) => !document.getElementById(id)),
      };
    });
    expect(r.lang).toBe(lang);
    expect(r.skips, 'skipped heading levels').toBe(0);
    expect(r.overflow, 'overflow').toBe(false);
    expect(r.small, 'text under 14px').toBe(0);
    expect(r.short, 'short targets').toEqual([]);
    expect(r.deadAnchors, 'links to a missing section').toEqual([]);
    expect(r.text).not.toMatch(CODE);
    expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => `${v.id}: ${v.nodes[0].target}`)).toEqual([]);
    if (process.env.SHOTS_DIR) await page.screenshot({ path: `${process.env.SHOTS_DIR}/${path.slice(1)}-${lang}-${width}.png`, fullPage: true });
  });
}

test('the pages lead to each other and none of them collects anything', async ({ page }) => {
  await open(page, '/for-countries', 'en', 1280);
  const main = page.getByRole('main');
  await main.getByRole('link', { name: 'Compare licences' }).click();
  await expect(page).toHaveURL(/\/licensing$/);
  await expect(main.getByRole('table').getByRole('rowheader')).toHaveCount(6);
  await page.goto('/for-countries');
  await main.getByRole('link', { name: 'See every feature' }).click();
  await expect(page).toHaveURL(/\/platform$/);
  await page.goto('/for-countries');
  await main.getByRole('link', { name: 'See diseases and outbreaks' }).click();
  await expect(page).toHaveURL(/\/what-we-monitor$/);
  for (const path of ['/for-countries', '/licensing', '/platform']) { await page.goto(path); await expect(page.locator('main form, main input, main textarea, main select')).toHaveCount(0); }
});

test('the licence table is still a table for screen readers on a phone', async ({ page }) => {
  await open(page, '/licensing', 'en', 360);
  await expect(page.getByRole('table').getByRole('row')).toHaveCount(7);
  await expect(page.getByRole('table').getByRole('columnheader')).toHaveCount(4);
});

test('on the presentation website every way in leads to the demonstration', async ({ page }) => {
  await page.route('**/config.js', (r) => r.fulfill({ contentType: 'text/javascript', body: 'window.__MEDISENTRIA_CONFIG__ = { demoUrl: "https://demo.example.test/demo" };' }));
  for (const path of PAGES) {
    await page.goto(path);
    await expect(page.getByRole('main').getByRole('link', { name: 'Try the demo' }).first()).toHaveAttribute('href', 'https://demo.example.test/demo');
    await expect(page.locator('a[href*="/sign-in"]')).toHaveCount(0);
    await page.goto(`/fr${path}`);
    await expect(page.getByRole('main').getByRole('link', { name: 'Voir la démonstration' }).first()).toHaveAttribute('href', 'https://demo.example.test/demo');
    await expect(page.locator('a[href*="/sign-in"]')).toHaveCount(0);
  }
});

test('the way to start a conversation is the publisher’s contact page, in the reader’s language', async ({ page }) => {
  for (const path of ['/for-countries', '/licensing', '/platform']) {
    await page.goto(path);
    await page.getByRole('button', { name: 'EN', exact: true }).click();
    await expect(page.getByRole('main').getByRole('link', { name: 'Contact Opes Health Systems' })).toHaveAttribute('href', 'https://opeshealthsystems.com/en/contact');
    await page.getByRole('button', { name: 'FR', exact: true }).click();
    await expect(page.getByRole('main').getByRole('link', { name: 'Contacter Opes Health Systems' })).toHaveAttribute('href', 'https://opeshealthsystems.com/fr/contact');
  }
});
