import { expect, test, type Page } from '@playwright/test';
import { CLINIC_CAPS, stubHomes, type HomesOptions } from './myHomesStub';

// The Clinician home (/my-clinic). The API is stubbed with synthetic data: this proves rendering and behaviour, NOT authorisation.
const open = async (page: Page, o: Partial<HomesOptions> = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubHomes(page, { caps: CLINIC_CAPS, ...o });
  await page.goto('/my-clinic');
  await page.getByRole('heading', { level: 1 }).waitFor();
};

test('a clinician sees figures, the follow-up queue and what needs checking', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Clinician');
  await expect(page.getByRole('link', { name: 'Open child health' })).toBeVisible();
  await expect(page.getByRole('link', { name: /Open child health|Clinician/ }).first()).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Open referrals' })).toContainText('2');
  await expect(page.locator('.mw-kpi', { hasText: 'Measurements to verify' })).toContainText('4');
  await expect(page.locator('.mw-kpi', { hasText: 'Signals waiting' })).toContainText('2');
  await expect(page.locator('.mw-table tbody tr')).toHaveCount(2);                  // the completed referral is not listed
  await expect(page.locator('.mw-table tbody tr.is-urgent')).toHaveCount(1);
  await page.getByRole('button', { name: /Overdue/ }).click();
  await expect(page.locator('.mw-table tbody tr')).toHaveCount(1);
  await expect(page.getByText('Not available. Open the child health reports')).toBeVisible();
});

test('the menu lists Clinician at a friendly address with no module code', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('navigation', { name: /main navigation/i }).getByRole('link', { name: 'Clinician' })).toHaveAttribute('href', '/my-clinic');
  expect(await page.locator('body').innerText()).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d+/);
});

test('empty state explains what happens next', async ({ page }) => {
  await open(page, { children: { items: [], unverifiedMeasurements: 0, openReferrals: 0 } });
  await expect(page.getByText('No open referrals.')).toBeVisible();
  await expect(page.getByRole('table')).toHaveCount(0);
});

test('a failed section says so and a missing figure is "Not available", never 0', async ({ page }) => {
  await open(page, { fail: { '/programmes/child-health/records': 500 } });
  await expect(page.getByRole('alert').filter({ hasText: 'could not be loaded' }).first()).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Open referrals' })).toContainText('Not available');
  await expect(page.locator('.mw-kpi', { hasText: 'Open referrals' })).not.toHaveText(/\b0\b/);
});

test('a person with no grants does not see Clinician in the menu and cannot open it', async ({ page }) => {
  await open(page, { caps: [] }).catch(() => undefined);
  await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('Clinician');
  await expect(page.getByRole('link', { name: 'Clinician' })).toHaveCount(0);
});

test('with only the surveillance grant the child and mother sections say the grant is missing', async ({ page }) => {
  await open(page, { caps: ['surveillance.cases.read'] });
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Clinician');
  await expect(page.getByText('Your grants do not include this section.').first()).toBeVisible();
  await expect(page.getByRole('table')).toHaveCount(0);
  await expect(page.locator('.mw-kpi', { hasText: 'Open referrals' })).toHaveCount(0);
});

test('French is complete and the page fits a phone', async ({ page }) => {
  await open(page, { lang: 'fr' }, 360);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Clinicien');
  expect(await page.locator('body').innerText()).not.toMatch(/\bmcl[A-Z]\w+|nav\.myClinic|desc\.myClinic/);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
});
