import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';

// Browser-level evidence. The API is stubbed at the network layer: this proves the interface, routing and permission display,
// not the server (server permissions are proven by the Java integration tests in CI).
const jwt = (sub: string) => `x.${Buffer.from(JSON.stringify({ sub })).toString('base64url')}.y`;

const sidebar = (page: Page) => page.getByRole('navigation', { name: /main navigation|navigation principale/i });

async function start(page: Page, roles: string[], extra: (p: Page) => Promise<void> = async () => {}) {
  await page.route('**/api/v1/foundation/access/me', (r) => r.fulfill({ json: { subject: 'tester', roles } }));
  await extra(page);
  await page.goto('/sign-in');
  await page.getByLabel(/access token|jeton d'accès/i).fill(jwt('tester'));
  await page.getByRole('button', { name: /continue|continuer/i }).click();
}

test('signed-out visitors are sent to sign-in from any area', async ({ page }) => {
  await page.goto('/audit-trail');
  await expect(page).toHaveURL(/\/sign-in$/);
});

test('menu shows only the areas for the signed-in role, with readable addresses', async ({ page }) => {
  await start(page, ['auditor']);
  const nav = page.getByRole('navigation', { name: /main navigation/i });
  await expect(nav.getByRole('link', { name: 'Audit trail' })).toHaveAttribute('href', '/audit-trail');
  await expect(nav.getByRole('link', { name: 'Account security' })).toBeVisible();
  await expect(nav.getByRole('link', { name: 'Health facilities' })).toHaveCount(0);
  await expect(nav.getByRole('link', { name: 'Team access' })).toHaveCount(0);
  for (const href of await nav.getByRole('link').evaluateAll((els) => els.map((e) => e.getAttribute('href')))) expect(href).not.toMatch(/core|ms-|mf-/i);
});

test('typing the address of a hidden area shows a clear no-access page', async ({ page }) => {
  await start(page, ['auditor']);
  await page.goto('/facilities');
  await expect(page.getByRole('heading', { name: 'You do not have access to this area' })).toBeVisible();
});

test('language switch translates the menu and persists', async ({ page }) => {
  await start(page, ['auditor']);
  await page.getByRole('button', { name: 'FR' }).click();
  await expect(sidebar(page).getByRole('link', { name: "Journal d'audit" })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', 'fr');
  await page.reload();
  await expect(sidebar(page).getByRole('link', { name: "Journal d'audit" })).toBeVisible();
});

test('team access workflow: request, then approve with a reference', async ({ page }) => {
  const grant = { grantId: '11111111-1111-1111-1111-111111111111', subject: 'new.user', role: 'auditor', resourceScope: 'tenant', purpose: 'audit_review',
    validFrom: '2026-01-01T00:00:00Z', validTo: '2026-02-01T00:00:00Z', requestedBy: 'tester', state: 'REQUESTED' };
  let posted: unknown = null; let decided: unknown = null;
  await start(page, ['security_admin'], async (p) => {
    await p.route('**/access/grants', (r) => { if (r.request().method() === 'POST') { posted = r.request().postDataJSON(); return r.fulfill({ json: grant }); } return r.fulfill({ json: [grant] }); });
    await p.route('**/access/grants/*/decision', (r) => { decided = r.request().postDataJSON(); return r.fulfill({ json: { ...grant, state: 'APPROVED' } }); });
    await p.route('**/access/report', (r) => r.fulfill({ json: { expiringWithin30Days: [], deniedAccessesByReason: {} } }));
  });
  await sidebar(page).getByRole('link', { name: 'Team access' }).click();
  await expect(page).toHaveURL(/\/team-access$/);
  await page.getByLabel('Person (account ID)').fill('new.user');
  await page.getByLabel('Starts').fill('2026-01-01T00:00');
  await page.getByLabel('Ends').fill('2026-02-01T00:00');
  await page.getByRole('button', { name: 'Request access' }).click();
  await expect(page.getByText('Done.').first()).toBeVisible();
  expect(posted).toMatchObject({ subject: 'new.user', role: 'auditor', resourceScope: 'tenant' });
  const approve = page.getByRole('button', { name: 'Approve' });
  await expect(approve).toBeDisabled();
  await page.getByLabel('Approval reference').fill('approval:1');
  await approve.click();
  expect(decided).toMatchObject({ decision: 'APPROVE', approvalRef: 'approval:1' });
});

test('server refusals are explained in plain language', async ({ page }) => {
  await start(page, ['auditor'], async (p) => {
    await p.route('**/audit/events*', (r) => r.fulfill({ json: [] }));
    await p.route('**/audit/coverage', (r) => r.fulfill({ json: { total: 0, allowed: 0, denied: 0 } }));
    await p.route('**/audit/verification', (r) => r.fulfill({ status: 403, json: { error: 'FORBIDDEN', reason: 'STEP_UP_REQUIRED' } }));
  });
  await sidebar(page).getByRole('link', { name: 'Audit trail' }).click();
  await page.getByRole('button', { name: 'Verify the record' }).click();
  await expect(page.getByRole('alert')).toContainText('two-step sign-in');
});

test('mobile layout: menu opens from a button and the page does not scroll sideways', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 700 });
  await start(page, ['auditor']);
  await expect(sidebar(page).getByRole('link', { name: 'Audit trail' })).toBeHidden();
  await page.getByRole('button', { name: 'Menu' }).click();
  await expect(sidebar(page).getByRole('link', { name: 'Audit trail' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
});

for (const role of [['security_admin'], ['auditor']]) {
  test(`no serious accessibility violations on overview (${role})`, async ({ page }) => {
    await start(page, role);
    await expect(page.getByRole('heading', { name: 'Welcome' })).toBeVisible();
    const result = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze();
    expect(result.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')).toEqual([]);
  });
}
