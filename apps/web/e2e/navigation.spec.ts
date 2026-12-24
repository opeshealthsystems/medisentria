import { openForms } from './forms';
import { expect, test, type Page, type Route } from '@playwright/test';
import { AREAS } from '../src/routes';

// Session expiry, sign-out, unsaved changes, canonical and legacy redirects, URL filters and shell accessibility.
// The API is stubbed at the network layer: browser behaviour only. Server permissions are proven by the Java tests.
const caps = Array.from(new Set(AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])));
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;

async function boot(page: Page, extra: (route: Route, path: string) => boolean = () => false, width = 1280) {
  await page.setViewportSize({ width, height: 900 });
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    const path = new URL(r.request().url()).pathname;
    if (extra(r, path)) return;
    return /\/access\/me$/.test(path)
      ? r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } })
      : r.fulfill({ json: [] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}
const nav = (page: Page) => page.getByRole('navigation', { name: /main navigation/i });

test('a 401 during use ends the session and returns to sign-in with returnTo and a notice', async ({ page }) => {
  // The token "expires" for the first request made after the person picks a filter.
  await boot(page, (r) => { if (r.request().url().includes('status=FAILED')) { void r.fulfill({ status: 401, json: {} }); return true; } return false; });
  await page.goto('/operations/backups');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.getByLabel('Status').selectOption('FAILED');
  await expect(page).toHaveURL(/\/sign-in\?returnTo=%2Foperations%2Fbackups$/);
  await expect(page.getByText('Your session has ended or is no longer valid. Please sign in again.')).toBeVisible();
  expect(await page.evaluate(() => sessionStorage.getItem('medisentria.token'))).toBeNull();
  expect(await page.title()).toContain('Sign in');
});

test('explicit sign-out goes to sign-in without returnTo', async ({ page }) => {
  await boot(page);
  await page.goto('/audit-trail');
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
  await expect(page.getByText('Your session has ended')).toHaveCount(0);
});

test('canonical and legacy addresses redirect to the friendly lower-case path', async ({ page }) => {
  await boot(page);
  for (const [from, to] of [['/Facilities', '/facilities'], ['/facilities/', '/facilities'], ['/regions', '/administrative-areas'], ['/terminology', '/code-sets'], ['/access', '/team-access'], ['/audit', '/audit-trail'], ['/home', '/overview']]) {
    await page.goto(from);
    await expect(page, from).toHaveURL(new RegExp(`${to}$`));
    await expect(page.locator('h1')).toHaveCount(1);
  }
});

test('leaving a form with unsaved changes asks for confirmation; cancelling stays, confirming leaves', async ({ page }) => {
  await boot(page);
  await page.goto('/operations/backups');
  await openForms(page);
  await page.getByLabel('Backup reference').fill('draft');
  let asked = '';
  page.once('dialog', (d) => { asked = d.message(); void d.dismiss(); });
  await nav(page).getByRole('link', { name: 'Audit trail' }).click();
  await expect.poll(() => asked).toContain('unsaved changes');
  await expect(page).toHaveURL(/\/operations\/backups$/);
  page.once('dialog', (d) => void d.accept());
  await nav(page).getByRole('link', { name: 'Audit trail' }).click();
  await expect(page).toHaveURL(/\/audit-trail$/);
});

test('list filters live in validated query parameters; free-text search never does', async ({ page }) => {
  await boot(page);
  await page.goto('/operations/backups?status=NOPE&secret=x');
  await expect(page.getByLabel('Status')).toHaveValue('');
  await page.getByLabel('Status').selectOption('FAILED');
  await expect(page).toHaveURL(/\/operations\/backups\?status=FAILED$/);
  await page.getByLabel('Search backups').fill('Jane Doe');
  await page.waitForTimeout(200);
  expect(page.url()).not.toContain('Jane');
  await page.reload();
  await expect(page.getByLabel('Status')).toHaveValue('FAILED');
});

test('shell: one current item, translated landmarks and titles, focusable main, reachable sign-out', async ({ page }) => {
  await boot(page);
  await page.goto('/audit-trail');
  await expect(nav(page).locator('[aria-current="page"]')).toHaveCount(1);
  await page.getByRole('link', { name: 'My account' }).click();
  await expect(page.getByRole('link', { name: 'My account' })).toHaveAttribute('aria-current', 'page');
  await page.goto('/no-such-page');
  expect(await page.title()).toContain('Page not found');
  await expect(page.locator('main#main')).toHaveAttribute('tabindex', '-1');
  await page.goto('/operations/backups');
  await page.getByRole('button', { name: 'FR' }).click();
  await expect(page.getByRole('navigation', { name: "Fil d'Ariane" })).toBeVisible();
  await page.getByRole('button', { name: 'EN' }).click();
  // Desktop sidebar is sticky with its own scroll: sign-out stays reachable at the bottom of a long page.
  await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
  const pos = await nav(page).evaluate((n) => getComputedStyle(n).position);
  expect(pos).toBe('sticky');
  await nav(page).getByRole('button', { name: 'Sign out' }).scrollIntoViewIfNeeded();
  await expect(nav(page).getByRole('button', { name: 'Sign out' })).toBeInViewport();
});

test('a failed save keeps the unsaved-changes warning', async ({ page }) => {
  await boot(page, (r) => { if (r.request().method() === 'POST') { void r.fulfill({ status: 422, json: { reason: 'INVALID' } }); return true; } return false; });
  await page.goto('/operations/backups');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.waitForLoadState('networkidle');
  await openForms(page);
  const form = page.locator('form.form').first();
  for (const input of await form.locator('input:not([type=checkbox]), textarea').all()) {
    const type = await input.getAttribute('type');
    await input.fill(type === 'number' ? '1' : type === 'datetime-local' ? '2026-01-01T10:00' : type === 'date' ? '2026-01-01' : 'ref-1');
  }
  await expect(page.getByLabel('Backup reference')).toHaveValue('ref-1');
  await form.evaluate((f) => { (f as HTMLFormElement).noValidate = true; });
  const posted = page.waitForRequest((r) => r.method() === 'POST');
  await form.getByRole('button', { name: /schedule/i }).click();
  await posted;
  await expect(page.getByRole('alert').first()).toBeVisible();
  let asked = false;
  page.once('dialog', (d) => { asked = true; void d.dismiss(); });
  await nav(page).getByRole('link', { name: 'Audit trail' }).click();
  await expect.poll(() => asked).toBe(true);
  await expect(page).toHaveURL(/\/operations\/backups$/);
});
