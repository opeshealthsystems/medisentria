import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { NATIONAL_CAPS, REGION, stubHomes, type HomeStub } from './homesStub';

// The National overview home (/national-overview). Stubbed synthetic API: proves rendering and behaviour, NOT authorisation.
const open = async (page: Page, o: Partial<HomeStub> = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubHomes(page, { caps: NATIONAL_CAPS, ...o });
  await page.goto('/national-overview');
  await page.getByRole('heading', { level: 1 }).waitFor();
};

test('officer sees scope, indicators, reporting, outbreaks, emergencies and programme areas', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('National overview');
  await expect(page.getByText(/Synthetic Region One/).first()).toBeVisible();
  await expect(page.getByText('not a country-wide total')).toBeVisible();
  await expect(page.getByText('87.4 %')).toBeVisible();                                   // 874 tenths of a percent
  await expect(page.locator('.mw-kpi', { hasText: 'Outbreak responses open' })).toContainText('2');
  await expect(page.locator('.mw-kpi', { hasText: 'Escalations waiting for a decision' })).toContainText('2');
  await expect(page.getByText('Withheld (small count)')).toBeVisible();                   // a withheld figure is a word, never 0
  await expect(page.getByText('Reporting completeness as a percentage')).toHaveCount(0);  // no box that can never be filled
  await expect(page.getByRole('heading', { name: 'Programme areas' })).toBeVisible();
  await expect(page.getByRole('region', { name: 'Programme areas' }).getByRole('link').first()).toBeVisible();
  const body = await page.locator('main, body').first().innerText();
  expect(body).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d|nv[A-Z][A-Za-z]+|nav\.nationalOverview/);
});

test('area picker re-reads the figures for the chosen area', async ({ page }) => {
  await open(page);
  const req = page.waitForRequest((r) => r.url().includes('/dashboard/region?area=R2'));
  await page.getByLabel('Area', { exact: true }).selectOption('R2');
  await req;
});

test('while another area loads: the picker keeps the new choice and the old area\'s name and figures are not shown under it', async ({ page }) => {
  await open(page);
  await expect(page.locator('strong', { hasText: 'Synthetic Region One' })).toBeVisible();
  let release!: () => void;
  const held = new Promise<void>((r) => { release = r; });
  await page.route((u) => u.pathname.endsWith('/dashboard/region') && u.searchParams.get('area') === 'R2', async (r) => {
    await held;
    const body = JSON.parse(JSON.stringify(REGION));
    body.areaCode = 'R2'; body.areaName = 'Synthetic Region Two'; body.total.name = 'Synthetic Region Two'; body.total.code = 'R2';
    await r.fulfill({ json: body });
  });
  const picker = page.getByLabel('Area', { exact: true });
  await picker.selectOption('R2');
  await expect(picker).toHaveValue('R2');                                                      // does not snap back to the old area
  await expect(page.locator('strong', { hasText: 'Synthetic Region One' })).toHaveCount(0);   // the old area's name is gone while loading
  await expect(page.getByText('87.4', { exact: false })).toHaveCount(0);                      // and so are its figures
  release();
  await expect(page.locator('strong', { hasText: 'Synthetic Region Two' })).toBeVisible();
  await expect(picker).toHaveValue('R2');
});

test('empty state: no figures say so in words, never 0', async ({ page }) => {
  await open(page, { empty: true });
  await expect(page.getByText('No figures are available for this area yet.').first()).toBeVisible();
});

test('error state: a failed section is "Not available" with retry, the rest still shows', async ({ page }) => {
  await open(page, { fail: { '/surveillance/outbreaks/report': 500 } });
  await expect(page.getByText('Some sections could not be loaded. The rest is shown.')).toBeVisible();
  await expect(page.locator('.mw-kpi', { hasText: 'Outbreak responses open' })).toContainText('Not available');
  await expect(page.locator('.mw-kpi', { hasText: 'Emergencies open' })).toContainText('1');
});

test('no-access state: a person without these capabilities cannot open the page and has no sidebar entry', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubHomes(page, { caps: ['facilities.submit'] });
  await page.goto('/national-overview');
  await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('National overview');
  await expect(page.getByRole('link', { name: 'National overview' })).toHaveCount(0);
});

test('capability-gated: only the permitted sections show', async ({ page }) => {
  await open(page, { caps: ['emergencies.coordination.read', 'emergencies.coordination.report.read'] });
  await expect(page.getByRole('heading', { name: 'Outbreaks and emergencies' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Programme indicators' })).toHaveCount(0);
  await expect(page.locator('.mw-kpi', { hasText: 'Outbreak responses open' })).toHaveCount(0);
});

for (const [lang, width] of [['en', 390], ['fr', 390], ['en', 1440], ['fr', 1440]] as const) {
  test(`axe, no overflow, targets >= 44px (${lang} ${width})`, async ({ page }) => {
    await open(page, { lang }, width);
    await expect(page.locator('.mw-kpi').first()).toBeVisible();
    const r = await new AxeBuilder({ page }).analyze();
    expect(r.violations.map((v) => v.id)).toEqual([]);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    for (const b of await page.locator('main a.mc-btn, main button.mc-btn').all()) { const bb = await b.boundingBox(); if (bb) expect(bb.height).toBeGreaterThanOrEqual(43.5); }
  });
}
