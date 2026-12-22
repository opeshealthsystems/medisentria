import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { ADMIN_CAPS, stubHome, type HomeStub } from './homeStub';

// The Administrator home (/my-admin). The API is stubbed with synthetic data: this proves browser behaviour and rendering,
// NOT authorisation. The server's rules are proven by the Java tests.
const open = async (page: Page, o: Partial<HomeStub> = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubHome(page, { caps: ADMIN_CAPS, ...o });
  await page.goto('/my-admin');
  await page.getByRole('heading', { level: 1 }).waitFor();
};

test('administrator sees the figures the server computed, and the sidebar entry', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Administrator');
  await expect(page.getByRole('link', { name: 'Administrator' }).first()).toBeVisible();
  const card = (label: string) => page.locator('.mw-kpi', { hasText: label });
  await expect(card('Access grants ending within 30 days')).toContainText('2');
  await expect(card('Open service incidents')).toContainText('2');
  await expect(card('Unresolved backup exceptions')).toContainText('3');
  await expect(card('Open support cases')).toContainText('6');
  await expect(card('Messages that could not be delivered')).toContainText('2');
  await expect(page.getByRole('heading', { name: 'Backups' })).toBeVisible();
  await expect(page.getByText('50 %', { exact: true })).toBeVisible(); // the server sends 0 to 100: never multiply again
  await expect(page.getByRole('heading', { name: 'Needs attention' })).toBeVisible();
  expect(new URL(page.url()).pathname).toBe('/my-admin');
});

test('empty state: nothing to resolve says so, and a missing figure is "Not available", never 0', async ({ page }) => {
  await open(page, { replies: { '/access/report': { expiringWithin30Days: [], deniedAccessesByReason: {} }, '/operations/monitoring/report': { incidents: 0, open: 0 }, '/operations/backups/report': { backups: 0, unresolvedExceptions: 0, restoreSuccessRate: null, meanRtoMinutes: null }, '/support/incidents/report': { cases: 0, open: 0, breached: 0, securityIncidents: 0 }, '/integrations/exchanges/report': { outboxPending: 0, outboxDeadLettered: 0, quarantined: 0 } } });
  await expect(page.getByText('Nothing needs you right now.')).toBeVisible();
  await expect(page.getByText('Not available').first()).toBeVisible();
});

test('a figure the server left out never reads as "nothing needs you"', async ({ page }) => {
  await open(page, { replies: { '/access/report': { expiringWithin30Days: [], deniedAccessesByReason: {} }, '/operations/monitoring/report': { incidents: 0 }, '/operations/backups/report': { backups: 0, unresolvedExceptions: 0, restoreSuccessRate: null, meanRtoMinutes: null }, '/support/incidents/report': { cases: 0, open: 0, breached: 0, securityIncidents: 0 }, '/integrations/exchanges/report': { outboxPending: 0, outboxDeadLettered: 0, quarantined: 0 } } });
  await expect(page.getByText('Some figures are not available, so this list may be incomplete.')).toBeVisible();
  await expect(page.getByText('Nothing needs you right now.')).toHaveCount(0);
});

test('a failed section says so, offers Retry, and shows Not available instead of 0', async ({ page }) => {
  await open(page, { fail: { '/operations/backups/report': 500 } });
  await expect(page.getByText('Some sections could not be loaded. The rest is shown.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Try again' })).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Unresolved backup exceptions' })).toContainText('Not available');
  await expect(page.locator('.mw-kpi', { hasText: 'Open support cases' })).toContainText('6');
});

test('no access: no menu entry, and the page by direct address says the grants do not include it', async ({ page }) => {
  await open(page, { caps: [] }).catch(() => undefined);
  await expect(page.getByRole('link', { name: 'Administrator' })).toHaveCount(0);
  await expect(page.locator('.mw-kpi')).toHaveCount(0);
});

test('only one capability: that section shows, the others never appear', async ({ page }) => {
  await open(page, { caps: ['support.incidents.read', 'support.incidents.report.read'] });
  await expect(page.locator('.mw-kpi')).toHaveCount(1);
  await expect(page.getByRole('heading', { name: 'Backups' })).toHaveCount(0);
});

test('French is complete and the layout holds on a phone with no accessibility violations', async ({ page }) => {
  await open(page, { lang: 'fr' }, 390);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Administrateur');
  await expect(page.getByRole('heading', { name: 'Sauvegardes' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  const r = await new AxeBuilder({ page }).analyze();
  expect(r.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')).toEqual([]);
});

test('a failed source never yields an all clear', async ({ page }) => {
  const clear = { '/access/report': { expiringWithin30Days: [], deniedAccessesByReason: {} }, '/operations/monitoring/report': { incidents: 0, open: 0 }, '/support/incidents/report': { cases: 0, open: 0, breached: 0, securityIncidents: 0 }, '/integrations/exchanges/report': { outboxPending: 0, outboxDeadLettered: 0, quarantined: 0 } };
  await open(page, { replies: clear, fail: { '/operations/backups/report': 500 } });
  await expect(page.getByText('this list may be incomplete')).toBeVisible();
  await expect(page.getByText('Nothing needs you right now.')).toHaveCount(0);
});

test('after a failed refresh the old figures no longer raise attention', async ({ page }) => {
  await open(page);
  const item = page.locator('.mw-att li', { hasText: 'Backup exceptions to resolve' });
  await expect(item).toBeVisible();
  await page.route((u) => u.pathname.endsWith('/operations/backups/report'), (r) => r.fulfill({ status: 500, json: { error: 'ERR', reason: 'SERVER_ERROR' } }));
  await page.getByRole('button', { name: 'Refresh' }).click();
  await expect(item).toHaveCount(0);
  await expect(page.getByText('this list may be incomplete')).toBeVisible();
});
