import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Public pages (landing, about, what we monitor, who it is for): open to anyone, no health data, no API needed.
const PAGES = [
  { path: '/', nav: null },
  { path: '/about', nav: { en: 'About', fr: 'À propos' } },
  { path: '/what-we-monitor', nav: { en: 'What we monitor', fr: 'Ce que nous surveillons' } },
  { path: '/who-it-is-for', nav: { en: 'Who it is for', fr: 'À qui cela s’adresse' } },
];
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];
const CODE = /\b(CORE|MS|MF)[-_ ]?\d+|\b[MS]\d{2}\b/;
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;

const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
const smallText = (page: Page) => page.evaluate(() => [...document.querySelectorAll('body *')].filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).map((e) => `${e.tagName}:${e.textContent!.trim().slice(0, 20)}`));
const overlaps = (page: Page) => page.evaluate(() => {
  const els = [...document.querySelectorAll<HTMLElement>('a[href], button, input, select, textarea, [tabindex="0"]')].filter((e) => e.offsetParent !== null && !e.closest('[inert]') && getComputedStyle(e).visibility !== 'hidden' && !e.classList.contains('skip'));
  const rects = els.map((e) => ({ t: (e.textContent ?? '').trim().slice(0, 18), r: e.getBoundingClientRect() })).filter((x) => x.r.width > 0 && x.r.height > 0);
  const out: string[] = [];
  for (let i = 0; i < rects.length; i++) for (let j = i + 1; j < rects.length; j++) {
    const a = rects[i].r, b = rects[j].r;
    if (a.left < b.right - 1 && b.left < a.right - 1 && a.top < b.bottom - 1 && b.top < a.bottom - 1) out.push(`${rects[i].t} / ${rects[j].t}`);
  }
  return out;
});
const shortTargets = (page: Page) => page.evaluate(() => [...document.querySelectorAll<HTMLElement>('a[href], button, input, select, textarea')]
  .filter((e) => e.offsetParent !== null && !e.closest('[inert]') && !e.classList.contains('skip') && !(e instanceof HTMLInputElement && (e.type === 'checkbox' || e.type === 'radio')))
  // Links inside running text are exempt (WCAG 2.5.8 inline exception); everything else must be 44px high.
  .filter((e) => !(e.tagName === 'A' && e.closest('p, li') && getComputedStyle(e).display === 'inline'))
  .filter((e) => e.getBoundingClientRect().height < 43.5).map((e) => `${e.tagName}:${(e.textContent ?? '').trim().slice(0, 18)}`));

for (const { path } of PAGES) {
  test(`${path}: opens signed out without redirect, one h1, titled`, async ({ page }) => {
    await page.goto(path);
    await expect(page).toHaveURL(new RegExp(`${path === '/' ? '/$' : path + '$'}`));
    await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
    expect((await page.title()).replace(/\s·\s.*/, '').trim().length).toBeGreaterThan(2);
    expect(await page.title()).toContain('MEDISENTRIA');
  });

  test(`${path}: no module codes in text, links or title`, async ({ page }) => {
    await page.goto(path);
    const text = await page.locator('body').innerText();
    const hrefs = await page.locator('a[href]').evaluateAll((els) => els.map((e) => e.getAttribute('href') ?? ''));
    expect(text).not.toMatch(CODE);
    expect(hrefs.join('\n')).not.toMatch(CODE);
    expect(await page.title()).not.toMatch(CODE);
  });

  test(`${path}: no accessibility violations (normal and reduced motion)`, async ({ page }) => {
    await page.goto(path);
    await page.waitForTimeout(1800);
    expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => v.id)).toEqual([]);
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.reload();
    expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => v.id)).toEqual([]);
  });

  test(`${path}: keyboard starts at the skip link and shows a visible focus ring`, async ({ page }) => {
    await page.goto(path);
    await page.keyboard.press('Tab');
    await expect(page.getByRole('link', { name: /skip to main content/i })).toBeFocused();
    await page.keyboard.press('Tab');
    const outline = await page.evaluate(() => { const s = getComputedStyle(document.activeElement!); return { w: parseFloat(s.outlineWidth), style: s.outlineStyle }; });
    expect(outline.style).not.toBe('none');
    expect(outline.w).toBeGreaterThanOrEqual(2);
  });

  for (const lang of ['en', 'fr'] as const) {
    test(`${path}: layout at six widths (${lang}) has no overflow, small text, overlap or short targets`, async ({ page }) => {
      await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
      for (const w of WIDTHS) {
        await page.setViewportSize({ width: w, height: 900 });
        await page.goto(path);
        await page.emulateMedia({ reducedMotion: 'reduce' });
        await page.waitForTimeout(200);
        expect(await noOverflow(page), `overflow at ${w}`).toBe(true);
        expect(await smallText(page), `small text at ${w}`).toEqual([]);
        expect(await overlaps(page), `overlap at ${w}`).toEqual([]);
        expect(await shortTargets(page), `short targets at ${w}`).toEqual([]);
        // The header must never grow into a tall block of stacked links on narrow screens.
        const h = await page.locator('.public-header').evaluate((e) => e.getBoundingClientRect().height);
        expect(h, `header height at ${w}`).toBeLessThanOrEqual(w < 768 ? 200 : w < 1024 ? 140 : 100);
      }
    });
  }
}

test('header nav reaches every public page and marks the current one', async ({ page }) => {
  await page.goto('/');
  const nav = page.getByRole('navigation', { name: 'About the platform' });
  for (const { path, nav: label } of PAGES.filter((p) => p.nav)) {
    await nav.getByRole('link', { name: label!.en, exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`${path}$`));
    await expect(nav.getByRole('link', { name: label!.en, exact: true })).toHaveAttribute('aria-current', 'page');
    for (const other of PAGES.filter((p) => p.nav && p.path !== path)) await expect(nav.getByRole('link', { name: other.nav!.en, exact: true })).not.toHaveAttribute('aria-current', 'page');
  }
  await page.getByRole('link', { name: 'MEDISENTRIA home' }).click();
  await expect(page).toHaveURL(/\/$/);
});

test('nav is reachable by keyboard', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/about');
  const link = page.getByRole('navigation', { name: 'About the platform' }).getByRole('link', { name: 'What we monitor', exact: true });
  for (let i = 0; i < 12; i++) { await page.keyboard.press('Tab'); if (await link.evaluate((e) => e === document.activeElement)) break; }
  await expect(link).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/what-we-monitor$/);
});

test('language choice switches the page, nav and persists across public pages', async ({ page }) => {
  await page.goto('/about');
  await page.getByRole('button', { name: 'FR' }).click();
  expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  const nav = page.getByRole('navigation', { name: 'À propos de la plateforme' });
  await expect(nav.getByRole('link', { name: 'Ce que nous surveillons', exact: true })).toBeVisible();
  await nav.getByRole('link', { name: 'Ce que nous surveillons', exact: true }).click();
  await expect(page).toHaveURL(/\/what-we-monitor$/);
  expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  await nav.getByRole('link', { name: 'À qui cela s’adresse', exact: true }).click();
  expect(await page.evaluate(() => localStorage.getItem('medisentria.lang'))).toBe('fr');
  await page.getByRole('button', { name: 'EN' }).click();
  await expect(page.getByRole('navigation', { name: 'About the platform' })).toBeVisible();
});

test('a signed-in person can still open the public pages', async ({ page }) => {
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    return /\/access\/me$/.test(new URL(r.request().url()).pathname) ? r.fulfill({ json: { subject: 'tester', roles: [], capabilities: ['audit-trail.read'] } }) : r.fulfill({ json: [] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.goto('/about');
  await expect(page).toHaveURL(/\/about$/);
  await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
  await expect(page.getByRole('navigation', { name: 'About the platform' })).toBeVisible();
});

test('an unknown path while signed out still goes to sign-in', async ({ page }) => {
  await page.goto('/nothing-here');
  await expect(page).toHaveURL(/\/sign-in/);
});
