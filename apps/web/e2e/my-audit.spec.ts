import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { AUDIT_CAPS, REPLIES, stubHome, type HomeStub } from './homeStub';

// The Auditor home (/my-audit). The API is stubbed with synthetic data: this proves rendering, NOT authorisation.
const open = async (page: Page, o: Partial<HomeStub> = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubHome(page, { caps: AUDIT_CAPS, ...o });
  await page.goto('/my-audit');
  await page.getByRole('heading', { level: 1 }).waitFor();
};

test('auditor sees integrity, entry counts, access reviews and exports', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Auditor');
  await expect(page.locator('.mw-kpi', { hasText: 'Audit trail integrity' })).toContainText('Chain intact');
  await expect(page.locator('.mw-kpi', { hasText: 'Audit entries recorded' })).toContainText('1204');
  await expect(page.locator('.mw-kpi', { hasText: 'Access attempts denied' })).toContainText('104');
  await expect(page.locator('.mw-kpi', { hasText: 'Access grants ending within 30 days' })).toContainText('2');
  await expect(page.getByRole('heading', { name: 'Access reviews' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Auditor' }).first()).toBeVisible();
});

test('a broken chain is flagged as needing attention', async ({ page }) => {
  await open(page, { replies: { ...REPLIES, '/audit/verification': { valid: false, verifiedCount: 10, brokenAtSeq: 11 } } });
  await expect(page.locator('.mw-kpi', { hasText: 'Audit trail integrity' })).toContainText('Chain broken');
  await expect(page.getByText('Audit chain broken at entry')).toBeVisible();
});

test('empty state: nothing to review says so', async ({ page }) => {
  await open(page, { replies: { '/audit/verification': { valid: true, verifiedCount: 0, brokenAtSeq: null }, '/audit/coverage': { total: 0, allowed: 0, denied: 0, byAction: {} }, '/access/report': { expiringWithin30Days: [], deniedAccessesByReason: {} }, '/reports/exports/report': { drafts: 0, approved: 0, sent: 0, sendFailed: 0 } } });
  await expect(page.getByText('Nothing needs your review right now.')).toBeVisible();
});

test('a failed section says so and offers Retry; its figure is Not available, never 0', async ({ page }) => {
  await open(page, { fail: { '/audit/coverage': 500 } });
  await expect(page.getByText('Some sections could not be loaded. The rest is shown.')).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Audit entries recorded' })).toContainText('Not available');
  await expect(page.locator('.mw-kpi', { hasText: 'Exports awaiting a decision' })).toContainText('2');
});

test('no access: no menu entry and no figures', async ({ page }) => {
  await open(page, { caps: [] }).catch(() => undefined);
  await expect(page.getByRole('link', { name: 'Auditor' })).toHaveCount(0);
  await expect(page.locator('.mw-kpi')).toHaveCount(0);
});

test('French is complete and the layout holds on a phone with no accessibility violations', async ({ page }) => {
  await open(page, { lang: 'fr' }, 390);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Auditeur');
  await expect(page.getByRole('heading', { name: 'Journal d’audit' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  const r = await new AxeBuilder({ page }).analyze();
  expect(r.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')).toEqual([]);
});

test('a failed source never yields an all clear', async ({ page }) => {
  await open(page, { replies: { '/audit/verification': { valid: true, verifiedCount: 0, brokenAtSeq: null }, '/audit/coverage': { total: 0, allowed: 0, denied: 0, byAction: {} }, '/access/report': { expiringWithin30Days: [], deniedAccessesByReason: {} } }, fail: { '/reports/exports/report': 500 } });
  await expect(page.getByText('this list may be incomplete')).toBeVisible();
  await expect(page.getByText('Nothing needs your review right now.')).toHaveCount(0);
});
