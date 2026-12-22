import { expect, test, type Page } from '@playwright/test';
import { RECORDS_CAPS, stubHomes, type HomesOptions } from './myHomesStub';

// The Records home (/my-records). The API is stubbed with synthetic data: this proves rendering and behaviour, NOT authorisation.
const open = async (page: Page, o: Partial<HomesOptions> = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubHomes(page, { caps: RECORDS_CAPS, ...o });
  await page.goto('/my-records');
  await page.getByRole('heading', { level: 1 }).waitFor();
};

test('a records officer sees figures, person records and what needs checking', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Records');
  await expect(page.getByRole('link', { name: 'Open person register' })).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Possible duplicates' })).toContainText('2');
  await expect(page.locator('.mw-kpi', { hasText: 'Corrections recorded' })).toContainText('5');
  await expect(page.locator('.mw-kpi', { hasText: 'Child measurements to verify' })).toContainText('4');
  await expect(page.locator('.mw-table tbody tr')).toHaveCount(2);
  await expect(page.getByRole('heading', { name: 'Needs checking' })).toBeVisible();
  await expect(page.locator('.mw-att li').first()).toBeVisible();
});

test('the menu lists Records at a friendly address with no module code', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('navigation', { name: /main navigation/i }).getByRole('link', { name: 'Records', exact: true })).toHaveAttribute('href', '/my-records');
  expect(await page.locator('body').innerText()).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d+/);
});

test('empty state explains what happens next', async ({ page }) => {
  await open(page, {
    people: { items: [], openCandidates: 0 }, report: { openCandidates: 0, pendingChanges: 0, unmatchedSources: 0, correctionsRecorded: 0 },
    children: { items: [], unverifiedMeasurements: 0, openReferrals: 0 }, maternal: { unverifiedEvents: 0, unverifiedNewbornLinks: 0 },
  });
  await expect(page.getByText('No person records yet.')).toBeVisible();
  await expect(page.getByText('Nothing needs checking right now.')).toBeVisible();
});

test('a failed section says so and a missing figure is "Not available", never 0', async ({ page }) => {
  await open(page, { fail: { '/identity/patients/report': 500, '/identity/patients/records': 500 } });
  await expect(page.getByRole('alert').filter({ hasText: 'could not be loaded' }).first()).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Possible duplicates' })).toContainText('Not available');
});

test('a person with no grants does not see Records in the menu and cannot open it', async ({ page }) => {
  await open(page, { caps: [] }).catch(() => undefined);
  await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('Records');
  await expect(page.getByRole('link', { name: 'Records', exact: true })).toHaveCount(0);
});

test('with only the child grant the person register says the grant is missing', async ({ page }) => {
  await open(page, { caps: ['programmes.child-health.read'] });
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Records');
  await expect(page.getByText('Your grants do not include this section.').first()).toBeVisible();
  await expect(page.getByRole('table')).toHaveCount(0);
  await expect(page.locator('.mw-kpi', { hasText: 'Possible duplicates' })).toHaveCount(0);
});

test('French is complete and the page fits a phone', async ({ page }) => {
  await open(page, { lang: 'fr' }, 360);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Dossiers');
  expect(await page.locator('body').innerText()).not.toMatch(/\bmrc[A-Z]\w+|nav\.myRecords|desc\.myRecords/);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
});

test.describe('calendar dates do not shift in a browser behind UTC', () => {
  test.use({ timezoneId: 'America/Los_Angeles' });
  test('a birth date of 1990-03-04 reads 4 Mar, not 3 Mar', async ({ page }) => {
    await open(page);
    await expect(page.getByRole('cell', { name: /Mar 4, 1990/ })).toBeVisible();
  });
});
