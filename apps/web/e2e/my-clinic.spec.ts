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

// --- review findings: paging and calendar dates -------------------------------------------------------------------------
const child = (id: string, given: string, referralRef: string, dueOn: string, overdue: boolean) => ({
  childId: id, familyName: 'Pagefamily', givenName: given, birthDate: '2025-01-10', gender: 'female', areaCode: 'A1', status: 'ACTIVE', measurements: [],
  referrals: [{ referralId: `ref-${id}`, evaluationId: `ev-${id}`, referralRef, assignee: 'clinic.synthetic', dueOn, outcome: null, overdue }],
});

test('the follow-up queue follows every page of child records: an overdue referral on a later page is in it', async ({ page }) => {
  await open(page);
  const cursors: (string | null)[] = [];
  await page.route((u) => u.pathname.endsWith('/programmes/child-health/records'), (r) => {
    const cursor = new URL(r.request().url()).searchParams.get('cursor');
    cursors.push(cursor);
    if (!cursor) return r.fulfill({ headers: { 'x-next-cursor': 'P2' }, json: { items: [child('c-a', 'Alpha', 'REF-PAGE-ONE', '2030-01-01', false)], openReferrals: 2, unverifiedMeasurements: 0 } });
    return r.fulfill({ json: { items: [child('c-b', 'Beta', 'REF-PAGE-TWO-LATE', '2020-01-01', true)], openReferrals: 2, unverifiedMeasurements: 0 } });
  });
  await page.reload();
  await page.getByRole('heading', { level: 1 }).waitFor();
  await expect(page.getByText('REF-PAGE-TWO-LATE')).toBeVisible();
  expect(cursors).toContain('P2');
  await expect(page.getByText(/covers the first/)).toHaveCount(0);   // everything was read: no partial warning
});

test('if the pages never end, the queue says it is partial instead of passing itself off as complete', async ({ page }) => {
  await open(page);
  await page.route((u) => u.pathname.endsWith('/programmes/child-health/records'), (r) => r.fulfill({ headers: { 'x-next-cursor': 'MORE' }, json: { items: [child(`c-${Math.random()}`, 'Loop', `REF-${Math.random()}`, '2030-01-01', false)], openReferrals: 99, unverifiedMeasurements: 0 } }));
  await page.reload();
  await page.getByRole('heading', { level: 1 }).waitFor();
  await expect(page.getByText(/covers the first \d+ child records/)).toBeVisible();
});

test('the signals figure counts every page of signals', async ({ page }) => {
  await open(page);
  const seen: (string | null)[] = [];
  await page.route((u) => u.pathname.endsWith('/surveillance/signals'), (r) => {
    const cursor = new URL(r.request().url()).searchParams.get('cursor');
    seen.push(cursor);
    if (!cursor) return r.fulfill({ headers: { 'x-next-cursor': 'S2' }, json: [{ signalId: 's1', state: 'CANDIDATE' }] });
    return r.fulfill({ json: [{ signalId: 's2', state: 'CANDIDATE' }, { signalId: 's3', state: 'CANDIDATE' }] });
  });
  await page.reload();
  await page.getByRole('heading', { level: 1 }).waitFor();
  await expect(page.getByText('Signals waiting to be classified').first().locator('xpath=ancestor::*[contains(@class,"kpi") or self::li][1]')).toContainText('3');
  expect(seen).toContain('S2');
});

test.describe('calendar dates do not shift in a browser behind UTC', () => {
  test.use({ timezoneId: 'America/Los_Angeles' });
  test('a due date of 2026-01-05 reads 5 Jan, not 4 Jan', async ({ page }) => {
    await open(page);
    await page.route((u) => u.pathname.endsWith('/programmes/child-health/records'), (r) => r.fulfill({ json: { items: [child('c-d', 'Dateline', 'REF-DATE', '2026-01-05', false)], openReferrals: 1, unverifiedMeasurements: 0 } }));
    await page.reload();
    await page.getByRole('heading', { level: 1 }).waitFor();
    await expect(page.getByText('REF-DATE')).toBeVisible();
    await expect(page.getByRole('cell', { name: /Jan 5, 2026/ })).toBeVisible();
  });
});

test('a midwife who may read records but not the maternal report sees no failed section', async ({ page }) => {
  const asked: string[] = [];
  page.on('request', (r) => asked.push(new URL(r.url()).pathname));
  await open(page, { caps: ['programmes.maternal-health.read'], fail: { '/programmes/maternal-health/report': 403 } });
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Try again' })).toHaveCount(0);
  expect(asked.filter((p) => p.endsWith('/maternal-health/report'))).toEqual([]);
});
