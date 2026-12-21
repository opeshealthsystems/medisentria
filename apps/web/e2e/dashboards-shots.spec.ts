import { test } from '@playwright/test';
import { stubMyWork } from './myWorkStub';

// Screenshot capture for design review only. Runs when SHOTS_DIR is set; otherwise skipped.
const dir = process.env.SHOTS_DIR;
// screenshots only when SHOTS_DIR is set; the two behaviour tests below always run
test.use({ reducedMotion: 'reduce' });

const NOW = '2026-12-14T10:00:00Z';
const fig = (key: string, source: string, value: number | null, status: string, freshness = 'FRESH') => ({ key, value, status, source, freshness });
const figs = [
  fig('SIGNALS_AWAITING', 'SURVEILLANCE', 4, 'OK'), fig('NOTIFICATIONS_AWAITING', 'SURVEILLANCE', 3, 'OK'), fig('NOTIFICATIONS_OVERDUE', 'SURVEILLANCE', 1, 'OK'),
  fig('REPORTS_DUE', 'REPORTING', 6, 'OK'), fig('REPORTS_OVERDUE', 'REPORTING', 2, 'OK'), fig('FOLLOW_UPS_MINE', 'REPORTING', 5, 'OK'),
  fig('STOCKOUTS', 'STOCK', 3, 'OK', 'STALE'), fig('STOCK_EXPIRY_RISK', 'STOCK', 7, 'OK', 'STALE'),
  fig('IMM_FIRST_DOSE_COVERAGE', 'IMMUNISATION', 912, 'OK'), fig('IMM_DROPOUT', 'IMMUNISATION', 64, 'OK'),
];
const row = (code: string, name: string, level: string) => ({ code, name, level, facilityRef: level === 'FACILITY' ? code : null, district: 'North district', region: 'Central region', facilities: 12, figures: figs });
const view = (level: string) => ({ level, areaCode: 'N', areaName: 'North district', areas: [{ code: 'N', name: 'North district' }, { code: 'S', name: 'South district' }], smallCellThreshold: 5, rowsCapped: false, facilityCount: 36, generatedAt: NOW,
  feeds: [{ source: 'SURVEILLANCE', lastReceived: NOW, freshness: 'FRESH' }, { source: 'STOCK', lastReceived: '2026-12-01T10:00:00Z', freshness: 'STALE' }],
  total: row('N', 'North district', level), rows: [row('F1', 'Clinic Alpha', 'FACILITY'), row('F2', 'Clinic Bravo', 'FACILITY'), row('F3', 'Clinic Charlie', 'FACILITY')], tracerVaccine: 'PENTA', coverageYear: 2026 });

for (const w of [1440, 390]) for (const lvl of ['facility', 'district', 'region']) {
  test(`dash ${lvl} ${w}`, async ({ page }) => {
    test.skip(!dir, 'set SHOTS_DIR to capture screenshots');
    await page.setViewportSize({ width: w, height: w > 600 ? 900 : 844 });
    await stubMyWork(page, { caps: [`dashboard.${lvl}.read`] });
    await page.route((u) => u.pathname === `/api/v1/dashboard/${lvl}`, (r) => r.fulfill({ json: view(lvl.toUpperCase()) }));
    await page.goto(`/dashboard/${lvl}`);
    await page.getByRole('heading', { level: 1 }).waitFor();
    await page.waitForTimeout(700);
    await page.screenshot({ path: `${dir}/dash-${lvl}-${w}.png`, fullPage: true });
  });
}

test('facility view with several facilities shows no headline strip (it would pass one facility off as the total)', async ({ page }) => {
  await stubMyWork(page, { caps: ['dashboard.facility.read'] });
  const v = { ...view('FACILITY'), total: null };
  await page.route((u) => u.pathname === '/api/v1/dashboard/facility', (r) => r.fulfill({ json: v }));
  await page.goto('/dashboard/facility');
  await page.getByRole('heading', { level: 1 }).waitFor();
  await page.getByText('Clinic Alpha').first().waitFor();
  const n = await page.locator('.dash-headline').count();
  if (n !== 0) throw new Error(`headline strip shown for ${v.rows.length} facilities`);
});

test('facility view with exactly one facility shows the headline strip', async ({ page }) => {
  await stubMyWork(page, { caps: ['dashboard.facility.read'] });
  const one = { ...view('FACILITY'), total: null, rows: [view('FACILITY').rows[0]] };
  await page.route((u) => u.pathname === '/api/v1/dashboard/facility', (r) => r.fulfill({ json: one }));
  await page.goto('/dashboard/facility');
  await page.getByRole('heading', { level: 1 }).waitFor();
  await page.locator('.dash-headline').waitFor();
});
