import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Public pages (landing, about, what we monitor, who it is for): open to anyone, no health data, no API needed.
const PAGES = [
  { path: '/', nav: null },
  { path: '/about', nav: { en: 'About', fr: 'À propos' } },
  { path: '/what-we-monitor', nav: { en: 'What we monitor', fr: 'Ce que nous surveillons' } },
  { path: '/who-it-is-for', nav: { en: 'Who it is for', fr: 'Publics concernés' } },
  { path: '/certificates', nav: null },
  { path: '/verify', nav: null },
  { path: '/request-access', nav: { en: 'Request access', fr: /demander un acc[eè]s/i } },
];
type NavLabel = string | RegExp;
const label = (n: { en: string; fr: NavLabel }, lang: 'en' | 'fr'): NavLabel => (lang === 'en' ? n.en : n.fr);
/** The header landmark and its page navigation. Resilient to markup changes: found by role, not by class. */
const header = (page: Page) => page.getByRole('banner');
const pageNav = (page: Page) => header(page).getByRole('navigation');
/** On narrow screens the page links sit behind a menu button (a disclosure); on wide screens they are always visible. */
const openMenuIfNeeded = async (page: Page) => {
  const toggle = header(page).locator('button[aria-expanded][aria-controls]');
  if (await toggle.count() && await toggle.first().isVisible() && (await toggle.first().getAttribute('aria-expanded')) !== 'true') await toggle.first().click();
};
/** On wide screens the Platform pages sit in a drop-down: open it when the wanted link is inside and not yet shown. */
const navLink = async (page: Page, name: NavLabel) => {
  const link = pageNav(page).getByRole('link', { name, exact: typeof name === 'string' });
  const group = pageNav(page).getByRole('button', { name: /^(Platform|Plateforme)$/ });
  const inside = pageNav(page).getByRole('list', { includeHidden: true }).getByRole('link', { name, exact: typeof name === 'string', includeHidden: true });
  if (await group.isVisible() && await group.getAttribute('aria-expanded') === 'false' && await inside.count()) await group.click();
  await expect(link).toBeVisible();
  return link;
};
/** Following a link closes the Platform drop-down. The address changes just before the new page is drawn, so wait for this before using the menu again. */
const menuClosed = (page: Page) => expect(pageNav(page).getByRole('button', { name: /^(Platform|Plateforme)$/ })).toHaveAttribute('aria-expanded', 'false');
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];
const CODE = /\b(CORE|MS|MF)[-_ ]?\d+|\b[MS]\d{2}\b/;
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;

const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
const smallText = (page: Page) => page.evaluate(() => [...document.querySelectorAll('body *')]
  // The microprinting and the lettering of a drawn seal are engraving, hidden from screen readers and repeated as ordinary text on the certificate.
  .filter((e) => !e.closest('.cert-seal svg, .cert-phone__line, .cert-art')).filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).map((e) => `${e.tagName}:${e.textContent!.trim().slice(0, 20)}`));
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
    await page.getByRole('link', { name: /skip to main content/i }).waitFor(); // the app must have rendered before Tab is pressed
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
        const h = await header(page).evaluate((e) => e.getBoundingClientRect().height);
        expect(h, `header height at ${w}`).toBeLessThanOrEqual(w < 768 ? 200 : w < 1024 ? 140 : 100);
      }
    });
  }
}

test('header nav reaches every public page and marks the current one', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/');
  for (const { path, nav: l } of PAGES.filter((p) => p.nav)) {
    await (await navLink(page, label(l!, 'en'))).click();
    await expect(page).toHaveURL(new RegExp(`${path}$`));
    await menuClosed(page);
    await expect(await navLink(page, label(l!, 'en'))).toHaveAttribute('aria-current', 'page');
    for (const other of PAGES.filter((p) => p.nav && p.path !== path)) await expect(await navLink(page, label(other.nav!, 'en'))).not.toHaveAttribute('aria-current', 'page');
  }
  await header(page).getByRole('link', { name: /MEDISENTRIA/ }).first().click();
  await expect(page).toHaveURL(/\/$/);
});

test('mobile menu: opens from a button, lists every page, Escape closes it and returns focus to the button', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/about');
  const toggle = header(page).locator('button[aria-expanded][aria-controls]').first();
  await expect(toggle).toBeVisible();
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  expect((await toggle.boundingBox())!.height).toBeGreaterThanOrEqual(43.5);
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-expanded', 'true');
  for (const { nav: l } of PAGES.filter((p) => p.nav)) await expect(pageNav(page).getByRole('link', { name: label(l!, 'en') })).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await expect(toggle).toBeFocused();
  await expect(pageNav(page).getByRole('link', { name: 'What we monitor' })).toBeHidden();
  // choosing a page from the open menu navigates and closes the menu
  await toggle.click();
  await pageNav(page).getByRole('link', { name: 'Who it is for' }).click();
  await expect(page).toHaveURL(/\/who-it-is-for$/);
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
});

test('wide screens reach every page link without the phone menu button', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/about');
  await expect(header(page).locator('button[aria-expanded][aria-controls]:visible')).toHaveCount(0);
  for (const { nav: l } of PAGES.filter((p) => p.nav)) await navLink(page, label(l!, 'en'));
});

test('nav is reachable by keyboard, including the Platform drop-down', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/about');
  const group = pageNav(page).getByRole('button', { name: 'Platform' });
  const link = pageNav(page).getByRole('link', { name: 'What we monitor', exact: true });
  await expect(group).toBeVisible();
  for (let i = 0; i < 14; i++) { await page.keyboard.press('Tab'); if (await group.evaluate((e) => e === document.activeElement)) break; }
  await expect(group).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(group).toHaveAttribute('aria-expanded', 'true');
  // Escape closes it and gives the focus back; moving on past the last link closes it too.
  await page.keyboard.press('Tab');
  await page.keyboard.press('Escape');
  await expect(group).toBeFocused();
  await expect(link).toBeHidden();
  await page.keyboard.press('Space');
  for (let i = 0; i < 5; i++) await page.keyboard.press('Tab');
  await expect(pageNav(page).getByRole('link', { name: 'For countries' })).toBeFocused();
  await expect(link).toBeHidden();
  await group.focus();
  await page.keyboard.press('Enter');
  for (let i = 0; i < 2; i++) await page.keyboard.press('Tab');
  await expect(link).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/what-we-monitor$/);
  await expect(group).toHaveAttribute('aria-expanded', 'false');
  await expect(page.getByRole('main')).toBeFocused();
});

test('language choice switches the page, nav and persists across public pages', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.goto('/about');
  await header(page).getByRole('button', { name: 'FR' }).click();
  expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  await navLink(page, 'Ce que nous surveillons');
  await (await navLink(page, 'Ce que nous surveillons')).click();
  await expect(page).toHaveURL(/\/what-we-monitor$/);
  await menuClosed(page);
  expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  await (await navLink(page, 'Publics concernés')).click();
  await pageNav(page).getByRole('link', { name: /demander un acc[eè]s/i }).click();
  await expect(page).toHaveURL(/\/request-access$/);
  expect(await page.evaluate(() => localStorage.getItem('medisentria.lang'))).toBe('fr');
  await header(page).getByRole('button', { name: 'EN' }).click();
  await expect(pageNav(page).getByRole('link', { name: 'Request access' })).toBeVisible();
});

test('every public page has exactly one h1 and its own title', async ({ page }) => {
  const titles: string[] = [];
  for (const { path } of PAGES) {
    await page.goto(path);
    await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
    titles.push(await page.title());
  }
  expect(new Set(titles).size, titles.join(' | ')).toBe(PAGES.length);
});

test('English and French have the same page structure and different words', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  for (const { path } of PAGES) {
    const read = async (lang: 'en' | 'fr') => {
      await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
      await page.goto(path);
      await page.evaluate((l) => localStorage.setItem('medisentria.lang', l), lang);
      await page.reload();
      return page.evaluate(() => ({ lang: document.documentElement.lang, h1: document.querySelector('h1')!.textContent!.trim(), h2: document.querySelectorAll('h2').length, h3: document.querySelectorAll('h3').length, links: document.querySelectorAll('a[href]').length }));
    };
    const en = await read('en');
    const fr = await read('fr');
    expect(en.lang, path).toBe('en');
    expect(fr.lang, path).toBe('fr');
    expect(fr.h1, `${path} h1 must be translated`).not.toBe(en.h1);
    expect(fr.h2, `${path} h2 count`).toBe(en.h2);
    expect(fr.links, `${path} link count`).toBe(en.links);
    await page.context().clearCookies();
  }
});

test('the logo or seal is present, named, and its text is not clipped, at phone and desktop widths', async ({ page }) => {
  for (const w of [360, 1440]) {
    await page.setViewportSize({ width: w, height: 900 });
    for (const { path } of PAGES) {
      await page.goto(path);
      const home = header(page).getByRole('link', { name: /MEDISENTRIA/ }).first();
      await expect(home, `${path} @${w}`).toBeVisible();
      const info = await home.evaluate((el) => {
        const r = el.getBoundingClientRect(); const h = el.closest('header')!.getBoundingClientRect();
        const graphic = el.querySelector('svg, img');
        const g = graphic?.getBoundingClientRect();
        const texts = [...el.querySelectorAll('svg text, span, strong')].map((t) => t.getBoundingClientRect()).filter((b) => b.width > 0);
        return { inside: r.left >= 0 && r.right <= window.innerWidth + 0.5 && r.top >= h.top - 0.5 && r.bottom <= h.bottom + 0.5, hasGraphic: !!graphic, gw: g?.width ?? 0, gh: g?.height ?? 0, clipped: el.scrollWidth > el.clientWidth + 1, textOutside: texts.some((b) => b.left < r.left - 1 || b.right > r.right + 1), overflowHidden: getComputedStyle(el).overflow === 'hidden' && el.scrollWidth > el.clientWidth };
      });
      expect(info.hasGraphic, `${path} @${w} logo graphic`).toBe(true);
      expect(info.gw, `${path} @${w} logo width`).toBeGreaterThanOrEqual(24);
      expect(Math.abs(info.gw - info.gh) < 1 || info.gw > info.gh, `${path} @${w} logo is not squeezed (w=${info.gw} h=${info.gh})`).toBe(true);
      expect(info.inside, `${path} @${w} logo inside header`).toBe(true);
      expect(info.clipped || info.textOutside || info.overflowHidden, `${path} @${w} logo text clipped`).toBe(false);
    }
  }
});

test('a favicon is declared and loads', async ({ page, request }) => {
  await page.goto('/');
  const hrefs = await page.locator('link[rel~="icon"]').evaluateAll((els) => els.map((e) => (e as HTMLLinkElement).href));
  expect(hrefs.length).toBeGreaterThan(0);
  for (const href of hrefs) { const r = await request.get(href); expect(r.status(), href).toBe(200); expect(r.headers()['content-type'] ?? '', href).toMatch(/image\//); }
});

test('request access explains the process and collects nothing', async ({ page }) => {
  await page.goto('/request-access');
  await expect(page.locator('main form, main input, main textarea, main select')).toHaveCount(0);
  const hrefs = await page.locator('a[href]').evaluateAll((els) => els.map((e) => e.getAttribute('href') ?? ''));
  expect(hrefs.filter((h) => /^(mailto|tel|sms):/i.test(h))).toEqual([]);
  await expect(page.getByRole('link', { name: /sign in/i }).first()).toBeVisible();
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
  await expect(page.getByRole('banner')).toBeVisible();
});

test('an unknown path while signed out still goes to sign-in', async ({ page }) => {
  await page.goto('/nothing-here');
  await expect(page).toHaveURL(/\/sign-in/);
});
