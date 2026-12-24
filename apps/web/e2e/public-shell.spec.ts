import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// The header menu and the footer every public page shares.
const DEMO = 'https://demo.example.test/demo';
const TEXT = {
  en: { group: 'Platform', demo: 'Try the demo', items: ['What the platform does', 'What we monitor', 'Who it is for', 'Vaccination certificates', 'For countries', 'Licensing', 'About', 'Request access'], columns: ['Platform', 'For countries', 'Demo and app', 'Trust and verification'], credit: /Powered by Opes Health Systems/ },
  fr: { group: 'Plateforme', demo: 'Voir la démo', items: ['Ce que fait la plateforme', 'Ce que nous surveillons', 'Publics concernés', 'Certificats de vaccination', 'Pour les pays', 'Licences', 'À propos', 'Demander un accès'], columns: ['La plateforme', 'Pour les pays', 'Démonstration et application', 'Confiance et vérification'], credit: /Propulsé par Opes Health Systems/ },
} as const;
type Lang = keyof typeof TEXT;

/** On the presentation website (demo) the address decides the language; on an installation it is the visitor's stored choice. */
const address = (path: string, lang: Lang, demo: boolean) => (demo && lang === 'fr' ? `/fr${path === '/' ? '' : path}` : path);
const open = async (page: Page, path: string, lang: Lang, width: number, demo = true) => {
  if (!demo) await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
  if (demo) await page.route('**/config.js', (r) => r.fulfill({ contentType: 'text/javascript', body: `window.__MEDISENTRIA_CONFIG__ = { demoUrl: "${DEMO}" };` }));
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.setViewportSize({ width, height: 800 });
  await page.goto(address(path, lang, demo));
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', lang);
};
const header = (page: Page) => page.getByRole('banner');
const footer = (page: Page) => page.getByRole('contentinfo');
const menuButton = (page: Page) => header(page).locator('button[aria-controls="public-menu"]');
/** Controls in the header and footer that are too short, overlap, are cut off or leave the screen; and any sideways scrolling. */
const problems = (page: Page) => page.evaluate(() => {
  const out: string[] = [];
  if (document.documentElement.scrollWidth > document.documentElement.clientWidth) out.push('page scrolls sideways');
  for (const root of document.querySelectorAll('.public-header, .public-footer')) {
    const els = [...root.querySelectorAll<HTMLElement>('a[href], button')].filter((e) => e.offsetParent !== null).map((e) => ({ e, t: e.textContent!.trim(), r: e.getBoundingClientRect() }));
    for (const { e, t, r } of els) {
      if (r.height < 43.5) out.push(`short: ${t}`);
      if (r.left < 0 || r.right > window.innerWidth + 0.5) out.push(`outside: ${t}`);
      if (e.scrollWidth > e.clientWidth + 1) out.push(`cut off: ${t}`);
    }
    els.forEach((a, i) => els.slice(i + 1).forEach((c) => { if (a.r.left < c.r.right - 1 && c.r.left < a.r.right - 1 && a.r.top < c.r.bottom - 1 && c.r.top < a.r.bottom - 1) out.push(`overlap: ${a.t} / ${c.t}`); }));
  }
  return out;
});
const axe = async (page: Page) => (await new AxeBuilder({ page }).include('.public-header').include('.public-footer').analyze()).violations.map((v) => `${v.id}: ${v.nodes[0].target}`);
const shot = async (page: Page, name: string, part?: 'footer') => {
  if (!process.env.SHOTS_DIR) return;
  const path = `${process.env.SHOTS_DIR}/${name}.png`;
  if (part) await footer(page).screenshot({ path }); else await page.screenshot({ path });
};

for (const lang of ['en', 'fr'] as const) {
  const T = TEXT[lang];

  test(`header and footer fit from 320px to 1440px, with the menu open and closed (${lang})`, async ({ page }) => {
    test.setTimeout(90_000); // forty layouts
    for (const demo of [true, false]) {
      if (!demo) await page.unroute('**/config.js');
      await open(page, '/licensing', lang, 320, demo);
      for (const width of [320, 375, 599, 600, 768, 1024, 1199, 1200, 1280, 1440]) {
        await page.setViewportSize({ width, height: 800 });
        const where = `${width}px, ${demo ? 'demo' : 'sign-in'}`;
        expect(await problems(page), where).toEqual([]);
        const wide = !(await menuButton(page).isVisible());
        expect(wide, where).toBe(width >= 1200);
        const opener = wide ? header(page).getByRole('button', { name: T.group }) : menuButton(page);
        await opener.click();
        for (const name of T.items) await expect(header(page).getByRole('link', { name, exact: true }), where).toBeVisible();
        expect(await problems(page), `${where}, open`).toEqual([]);
        await page.keyboard.press('Escape');
        await expect(opener).toHaveAttribute('aria-expanded', 'false');
      }
    }
  });

  for (const width of [375, 1280]) {
    test(`header and footer are accessible, open and closed (${lang}, ${width}px)`, async ({ page }) => {
      await open(page, '/what-we-monitor', lang, width);
      expect(await axe(page)).toEqual([]);
      await shot(page, `header-${lang}-${width}`);
      await (width < 1200 ? menuButton(page) : header(page).getByRole('button', { name: T.group })).click();
      expect(await axe(page)).toEqual([]);
      await shot(page, `menu-${lang}-${width}`);
      await page.keyboard.press('Escape');
      await shot(page, `footer-${lang}-${width}`, 'footer');
    });
  }

  test(`the footer has its titled columns, notices, publisher and credit (${lang})`, async ({ page }) => {
    await open(page, '/', lang, 1280);
    await expect(footer(page).getByRole('heading', { level: 2 })).toHaveText([...T.columns]);
    await expect(footer(page)).toContainText(lang === 'en' ? 'has not yet been approved for national release' : 'n’a pas encore été approuvée pour un déploiement national');
    await expect(footer(page)).toContainText(lang === 'en' ? 'No health data is shown' : 'Aucune donnée de santé n’est affichée');
    await expect(footer(page)).toContainText(new RegExp(`© ${new Date().getFullYear()} Opes Health Systems`));
    await expect(footer(page)).toContainText(T.credit);
    const credit = footer(page).getByRole('link', { name: 'Opes Health Systems', exact: true });
    await expect(credit).toBeVisible();
    await expect(credit).toHaveAttribute('href', 'https://opeshealthsystems.com');
  });
}

test('phone menu: the keyboard goes from the button into the menu, and leaving the menu closes it', async ({ page }) => {
  await open(page, '/licensing', 'en', 375);
  const button = menuButton(page);
  await button.focus();
  await page.keyboard.press('Enter');
  await expect(button).toHaveAttribute('aria-expanded', 'true');
  await expect(button).toHaveAccessibleName('Close menu');
  await expect(header(page).getByRole('link', { name: 'Licensing' })).toHaveAttribute('aria-current', 'page');
  await expect(header(page).locator('[aria-current="page"]')).toHaveCount(1);
  await page.keyboard.press('Tab');
  await expect(header(page).getByRole('link', { name: 'What the platform does' })).toBeFocused();
  await header(page).getByRole('link', { name: 'Try the demo' }).focus();
  await page.keyboard.press('Tab');
  await expect(button).toHaveAttribute('aria-expanded', 'false');
});

test('phone menu: choosing a page closes the menu and starts at the top of that page', async ({ page }) => {
  await open(page, '/about', 'en', 375);
  await menuButton(page).click();
  await header(page).getByRole('link', { name: 'For countries' }).click();
  await expect(page).toHaveURL(/\/for-countries$/);
  await expect(menuButton(page)).toHaveAttribute('aria-expanded', 'false');
  await expect(page.getByRole('main')).toBeFocused();
  expect(await page.evaluate(() => window.scrollY)).toBe(0);
});

test('the Platform drop-down closes when the visitor presses elsewhere', async ({ page }) => {
  await open(page, '/about', 'en', 1280);
  const group = header(page).getByRole('button', { name: 'Platform' });
  await group.click();
  await expect(header(page).getByRole('link', { name: 'What we monitor' })).toBeVisible();
  await page.mouse.click(1270, 700); // the empty margin of the page, clear of the open menu
  await expect(group).toHaveAttribute('aria-expanded', 'false');
});

test('the demonstration is a solid button; signing in to an installation is quiet', async ({ page }) => {
  const fill = (name: string) => header(page).getByRole('link', { name }).evaluate((e) => getComputedStyle(e).backgroundColor);
  await open(page, '/', 'en', 1280);
  await expect(header(page).getByRole('link', { name: 'Try the demo' })).toHaveAttribute('href', DEMO);
  expect(await fill('Try the demo')).toBe('rgb(8, 32, 43)');
  await page.unroute('**/config.js');
  await page.reload();
  expect(await fill('Sign in')).toBe('rgba(0, 0, 0, 0)');
});

test('every footer link leads to a real page, read from its start or the named section', async ({ page }) => {
  test.setTimeout(90_000); // about a dozen pages
  await open(page, '/about', 'en', 1280, false);
  const hrefs = await footer(page).locator('a[href^="/"]').evaluateAll((els) => els.map((e) => e.getAttribute('href')!));
  expect(hrefs.length).toBeGreaterThanOrEqual(11);
  for (const href of hrefs) {
    await page.goto('/request-access');
    await footer(page).locator(`a[href="${href}"]`).click();
    await expect(page).toHaveURL(new RegExp(`${href.replace(/[/#]/g, '\\$&')}$`));
    await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
    await expect(page.getByRole('heading', { level: 1 }), href).not.toHaveText(/not found/i);
    const id = href.split('#')[1];
    if (id) await expect(page.locator(`#${id}`), href).toBeInViewport();
    else if (href !== '/sign-in') await expect.poll(() => page.evaluate(() => window.scrollY), href).toBe(0);
  }
});
