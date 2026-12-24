import { expect, test, type Page, type Route } from '@playwright/test';
import { jwt } from './myWorkStub';

// Logistics, administration and operations pages as dashboards: figures and charts from the area's own report first, then the list, then the folded forms.
// The API is stubbed: this proves rendering, order and wiring, not authorisation (the Java tests prove the server's rules).
const F1 = '55555555-5555-4555-8555-555555550001';
const REPORT = { positions: 4, counted: 4, stockouts: 1, expired: 0, expiryRisk: 1, understock: 1, overstock: 0, stale: 0, activeFacilitiesNotReporting: 2, medianDaysOfStock: 40 };

async function open(page: Page, caps: string[], path: string, api: Record<string, unknown>, o: { width?: number; lang?: string } = {}) {
  const asked: string[] = [];
  await page.setViewportSize({ width: o.width ?? 1440, height: 900 });
  await page.addInitScript(([token, lang]) => { sessionStorage.setItem('medisentria.token', token as string); localStorage.setItem('medisentria.lang', lang as string); }, [jwt('tester'), o.lang ?? 'en']);
  await page.route((u) => u.pathname.startsWith('/api/'), (r: Route) => {
    const u = new URL(r.request().url());
    asked.push(u.pathname + u.search);
    if (u.pathname.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: [], capabilities: caps } });
    const hit = Object.entries(api).find(([k]) => u.pathname.endsWith(k));
    return r.fulfill({ json: hit ? hit[1] : [] });
  });
  await page.goto(path);
  await page.getByRole('heading', { level: 1 }).waitFor();
  return asked;
}
const STOCK = {
  '/logistics/commodities/report': REPORT, '/logistics/commodities/days-of-stock': [{ productCode: 'ZINC-20', locationRef: `facility:${F1}`, days: 12 }],
  '/access/facility-names': [{ facilityRef: F1, name: 'Baobab North Health Centre' }],
  '/logistics/commodities/positions': { items: [{ snapshotId: F1, productCode: 'ZINC-20', lotRef: 'LOT-1', locationRef: `facility:${F1}`, quantity: 5, unit: 'UNIT', baseQuantity: 5, baseUnit: 'UNIT', daysOfStock: 12, expiryDate: '2027-01-05', status: 'OK', health: 'UNDERSTOCK' }], nextCursor: null, sourceWatermark: null },
};
const ALL = ['logistics.commodities.read', 'logistics.commodities.report.read', 'logistics.commodities.ingest'];

test('stock: figures, days left by product, then the list with names, then a folded form that opens from its button', async ({ page }) => {
  await open(page, ALL, '/logistics/commodities', STOCK);
  await expect(page.getByRole('list', { name: 'Headline figures' })).toContainText('Stockouts');
  await expect(page.getByRole('region', { name: 'Days of stock left, by product' })).toContainText('Zinc 20 mg · Baobab North Health Centre');
  await expect(page.getByRole('row', { name: /Zinc 20 mg/ })).toContainText('Baobab North Health Centre');
  await expect(page.getByRole('row', { name: /Zinc 20 mg/ })).toContainText('5 Jan 2027');
  const field = page.getByLabel('Source version');
  await expect(field).toBeHidden();
  const toggle = page.getByRole('button', { name: 'Receive a stock snapshot' });
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await toggle.focus();
  await page.keyboard.press('Enter');
  await expect(toggle).toHaveAttribute('aria-expanded', 'true');
  await field.fill('3');
  await toggle.click();
  await toggle.click();
  await expect(field).toHaveValue('3'); // folding keeps what was typed
  const list = await page.getByRole('region', { name: 'Current stock positions' }).first().boundingBox();
  expect(list!.y).toBeLessThan((await toggle.boundingBox())!.y);
});

test('without the report permission nothing of the report is asked for or shown', async ({ page }) => {
  const asked = await open(page, ['logistics.commodities.read'], '/logistics/commodities', STOCK);
  await expect(page.getByRole('row', { name: /Zinc 20 mg/ })).toBeVisible();
  await expect(page.getByRole('list', { name: 'Headline figures' })).toHaveCount(0);
  expect(asked.filter((u) => /\/report|days-of-stock/.test(u))).toEqual([]);
});

test('fridge temperatures are drawn against the approved limits only, and say how many readings were outside', async ({ page }) => {
  const reading = (i: number, value: number) => ({ readingId: `r${i}`, sensorRef: 'FRIDGE-1', lotRef: 'LOT-A', reading: value, unit: 'CEL', observedAt: `2026-12-05T0${i}:00:00Z`, receivedAt: `2026-12-05T0${i}:01:00Z`, sensorState: 'CALIBRATED', assessment: 'WITHIN_LIMITS', excursionId: null });
  const api = { '/cold-chain/readings': [reading(3, 5), reading(2, 11), reading(1, 4)], '/cold-chain/lots': [{ lotId: 'l', lotRef: 'LOT-A', productRef: 'vaccine:penta', locationRef: 'store:room-1', sourceOwner: 'o' }] };
  await open(page, ['logistics.cold-chain.read'], '/logistics/cold-chain', { ...api, '/cold-chain/policies': [{ policyId: 'p', productRef: 'vaccine:penta', versionLabel: '1', minC: 2, maxC: 8, maxMinutesOutside: 60, proposedBy: 'x', state: 'APPROVED', approvedBy: 'y', approvalRef: 'z' }] });
  const chart = page.getByRole('region', { name: 'Fridge temperatures' });
  await expect(chart.getByText('1 outside')).toBeVisible();
  await expect(chart.locator('.band')).toHaveCount(1);
  await page.unrouteAll();
  await open(page, ['logistics.cold-chain.read'], '/logistics/cold-chain', { ...api, '/cold-chain/policies': [{ policyId: 'p', productRef: 'vaccine:penta', versionLabel: '1', minC: 2, maxC: 8, maxMinutesOutside: 60, proposedBy: 'x', state: 'PROPOSED', approvedBy: null, approvalRef: null }] });
  await expect(chart.getByText('No approved limits').first()).toBeVisible();
  await expect(chart.locator('.band')).toHaveCount(0);
});

for (const [lang, width] of [['en', 390], ['fr', 390], ['fr', 1440]] as const) {
  test(`stock page fits its screen (${lang} ${width})`, async ({ page }) => {
    await open(page, ALL, '/logistics/commodities', STOCK, { lang, width });
    await expect(page.locator('.ops-chart').first()).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    expect(await page.evaluate(() => [...document.querySelectorAll('main *')].filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && !e.closest('.sr-only') && parseFloat(getComputedStyle(e).fontSize) < 14).length)).toBe(0);
  });
}
