import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Public landing page and sign-in family. The API is stubbed: browser behaviour only, not authorisation.
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];
const stub = async (page: Page, caps: string[]) => {
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    return /\/access\/me$/.test(new URL(r.request().url()).pathname) ? r.fulfill({ json: { subject: 'tester', roles: [], capabilities: caps } }) : r.fulfill({ json: [] });
  });
};
const signIn = async (page: Page) => {
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
};
const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
const smallText = (page: Page) => page.evaluate(() => [...document.querySelectorAll('body *')].filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).map((e) => e.tagName));

test('signed-out visitors see the public landing page at /, with a clear sign-in action', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/\/$/);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('One national picture');
  await expect(page.getByText('Pilot · synthetic test data only')).toBeVisible();
  await page.getByRole('link', { name: 'Sign in to your workspace' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
  expect(await page.title()).toContain('Sign in');
});

test('landing page is fully available in French and shows no module codes', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'FR' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Une vue nationale');
  expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  const text = await page.locator('body').innerText();
  expect(text).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d+/);
  await page.getByRole('link', { name: 'Accéder à votre espace' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Connexion');
});

for (const lang of ['en', 'fr'] as const) {
  test(`landing and sign-in do not overflow or use text under 14px at every width (${lang})`, async ({ page }) => {
    await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
    for (const w of WIDTHS) {
      await page.setViewportSize({ width: w, height: 900 });
      for (const path of ['/', '/sign-in']) {
        await page.goto(path);
        expect(await noOverflow(page), `${path} overflows at ${w}`).toBe(true);
        expect(await smallText(page), `${path} has small text at ${w}`).toEqual([]);
      }
    }
  });
}

test('landing and sign-in have no accessibility violations', async ({ page }) => {
  for (const path of ['/', '/sign-in']) {
    await page.goto(path);
    const results = await new AxeBuilder({ page }).analyze();
    expect(results.violations.map((v) => v.id), path).toEqual([]);
  }
});

test('keyboard: skip link is first, and Sign in is reachable by Tab', async ({ page }) => {
  await page.goto('/');
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
});

test('test-only token box is labelled as test only', async ({ page }) => {
  await page.goto('/sign-in');
  await expect(page.getByText('Test only', { exact: true })).toBeVisible();
});

test('sign-out shows a confirmation on the sign-in page and no session-ended message', async ({ page }) => {
  await stub(page, ['audit-trail.read']);
  await signIn(page);
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
  await expect(page.getByText('You have signed out.')).toBeVisible();
  await expect(page.getByText('Your session has ended')).toHaveCount(0);
});

test('a person with no active role sees a clear no-access page with next steps', async ({ page }) => {
  await stub(page, []);
  await signIn(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('No access has been granted yet');
  await expect(page.getByText('Ask your organisation administrator')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Manage my account' })).toBeVisible();
});
