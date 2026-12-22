import { expect, test, type Page } from '@playwright/test';
import { AREAS } from '../src/routes';

// Three ways a page can mislead: a count or chooser built from the first page of a paged list only, an old answer left
// under a new filter while the new one loads, and a "none" message when only part of a list was read. The API is stubbed.
const caps = Array.from(new Set(AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])));
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;

interface Reply { json: unknown; next?: string; hold?: Promise<void>; status?: number }
type Stubs = Record<string, (u: URL) => Reply>;

/** Stubbed API: paths are matched after /api/v1[/foundation]; everything else answers []. */
async function open(page: Page, path: string, stubs: Stubs) {
  await page.addInitScript((token) => sessionStorage.setItem('medisentria.token', token), jwt);
  await page.route((u) => u.pathname.startsWith('/api/'), async (r) => {
    const u = new URL(r.request().url());
    const p = u.pathname.replace(/^\/api\/v1(\/foundation)?/, '');
    if (p === '/access/me') return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    const reply = stubs[p]?.(u) ?? { json: [] };
    if (reply.hold) await reply.hold;
    return r.fulfill({ status: reply.status ?? 200, json: reply.json, headers: reply.next ? { 'X-Next-Cursor': reply.next } : {} });
  });
  await page.goto(path);
}
/** Two pages: the first answers with a cursor, the second ends the list. */
const two = (first: unknown[], second: unknown[]) => (u: URL): Reply => (u.searchParams.get('cursor') ? { json: second } : { json: first, next: 'c2' });
const gate = () => { let release!: () => void; const held = new Promise<void>((r) => { release = r; }); return { held, release }; };

test('My work counts every page, and the bell says when there are more notifications than it read', async ({ page }) => {
  const lab = (n: number) => ({ resultId: `r${n}`, effective: true, episodeId: null });
  const note = (n: number) => ({ notificationId: `00000000-0000-4000-8000-00000000000${n}`, signalId: `s${n}`, deadline: '2026-01-03T10:00:00Z', state: 'SENT', overdue: false });
  await open(page, '/my-work', {
    '/surveillance/laboratory/results': two([lab(1), lab(2)], [lab(3)]),
    '/surveillance/outbreaks/incidents': two([{ incidentId: 'i1', status: 'CONFIRMED' }], [{ incidentId: 'i2', status: 'INVESTIGATING' }]),
    '/surveillance/notifications': two([note(1), note(2)], [note(3)]),
  });
  const figure = (label: string) => page.locator('.mw-kpi', { hasText: label }).locator('.mw-num');
  await expect(figure('Lab results not yet linked')).toHaveText('3');
  await expect(figure('Outbreak responses open')).toHaveText('2');
  await expect(page.locator('.mc-count')).toHaveText('2+');
});

test('an overdue notification on a later page still raises the alert when there is no report figure', async ({ page }) => {
  const note = (n: number, overdue: boolean) => ({ notificationId: `00000000-0000-4000-8000-00000000000${n}`, signalId: `s${n}`, deadline: '2026-01-03T10:00:00Z', state: 'SENT', overdue });
  await open(page, '/my-work', {
    '/surveillance/report': () => ({ json: {}, status: 500 }),
    '/surveillance/notifications': two([note(1, false)], [note(2, true)]),
  });
  await expect(page.locator('.mc-alert')).toContainText('overdue');
});

test('malaria case definition chooser offers an approved policy from the second page', async ({ page }) => {
  const policy = (n: number) => ({ policyId: `p${n}`, diseaseCode: `DIS${n}`, codeSystem: 'ICD-10-WHO', codeVersion: '2019', state: 'APPROVED' });
  await open(page, '/programmes/malaria', { '/surveillance/policies': two([policy(1)], [policy(2)]) });
  await expect(page.locator('option', { hasText: 'DIS2' })).toHaveCount(1);
});

test('medicine report chooser offers a product from the second page', async ({ page }) => {
  const product = (n: number) => ({ productId: `p${n}`, productRef: `PRODUCT${n}`, medicineCode: 'MED', batchRef: 'B' });
  await open(page, '/surveillance/pharmacovigilance', { '/surveillance/pharmacovigilance/products': two([product(1)], [product(2)]) });
  await expect(page.locator('option', { hasText: 'PRODUCT2' })).toHaveCount(1);
});

test('forecast run chooser offers an approved model and its series from the second page', async ({ page }) => {
  const model = (n: number) => ({ modelId: `m${n}`, modelKey: 'seasonal-naive', modelVersion: `v${n}`, indicatorKey: 'K', seasonLength: 52, maxHorizon: 4, state: 'APPROVED', flagged: false });
  const series = (n: number) => ({ seriesId: `s${n}`, description: `SERIES${n}`, indicatorKey: 'K', seasonLength: 52, unit: 'WEEK', firstPeriod: '2026-01-05', pointCount: 10, missingCount: 0, completenessPercent: 100 });
  await open(page, '/analytics/forecasting', { '/analytics/forecasting/models': two([model(1)], [model(2)]), '/analytics/forecasting/series': two([series(1)], [series(2)]) });
  await expect(page.locator('option', { hasText: 'v2' })).toHaveCount(1);
  await expect(page.locator('option', { hasText: 'SERIES2' })).toHaveCount(1);
});

test('open-exception count says it is a minimum while more results are unloaded', async ({ page }) => {
  const row = { observationId: 'o1', isolateRef: 'ISO1', organismCode: 'ORG', antimicrobialCode: 'AMX', interpretation: 'R', state: 'QUARANTINED', receivedAt: '2026-01-02T10:00:00Z' };
  await open(page, '/surveillance/antimicrobial-resistance', { '/surveillance/antimicrobial-resistance/observations': () => ({ json: [row], next: 'c2' }) });
  await expect(page.getByText('At least 1 results still need validation')).toBeVisible();
});

test('"no approved schedule" is not claimed while more schedules are unloaded', async ({ page }) => {
  const schedule = { scheduleId: 'a', name: 'SCHED-ONE', versionLabel: 'v1', doses: [], state: 'PROPOSED' };
  await open(page, '/programmes/immunisation', { '/programmes/immunisation/schedules': () => ({ json: [schedule], next: 'c2' }) });
  await expect(page.getByRole('cell', { name: 'SCHED-ONE' })).toBeVisible();
  await expect(page.getByText('No schedule is approved yet', { exact: false })).toHaveCount(0);
});

test('report period change: the old period\'s figures are not shown under the new one while it loads', async ({ page }) => {
  const g = gate();
  const row = (testCode: string) => ({ testCode, verifiedEffective: 1, positive: 1, negative: 0, indeterminate: 0, pendingVerification: 0, corrected: 0, denominator: null, positivityPercent: null, note: 'NO_DENOMINATOR' });
  await open(page, '/surveillance/laboratory/reports', {
    '/surveillance/laboratory/report': (u) => (u.searchParams.get('period') === '2025-01' ? { json: { rows: [row('NEWTEST')] }, hold: g.held } : { json: { rows: [row('OLDTEST')] } }),
  });
  await expect(page.getByRole('cell', { name: 'OLDTEST' })).toBeVisible();
  await page.locator('input[type="month"]').fill('2025-01');
  await expect(page.getByRole('status').filter({ hasText: 'Loading' })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'OLDTEST' })).toHaveCount(0);
  g.release();
  await expect(page.getByRole('cell', { name: 'NEWTEST' })).toBeVisible();
});

test('district dashboard area change: the picker stays on the new area and the old figures go', async ({ page }) => {
  const g = gate();
  const view = (code: string, name: string) => ({ level: 'DISTRICT', areaCode: code, areaName: name, areas: [{ code: 'D1', name: 'District one' }, { code: 'D2', name: 'District two' }], total: null, facilityCount: 1,
    rows: [{ code: `${code}-f`, name: `FACILITY-OF-${code}`, facilities: 1, figures: [] }], feeds: [], generatedAt: '2026-01-02T10:00:00Z', smallCellThreshold: 5, rowsCapped: false });
  await open(page, '/dashboard/district', { '/dashboard/district': (u) => (u.searchParams.get('area') === 'D2' ? { json: view('D2', 'District two'), hold: g.held } : { json: view('D1', 'District one') }) });
  await expect(page.getByText('FACILITY-OF-D1')).toBeVisible();
  const picker = page.getByLabel('Area', { exact: true });
  await picker.selectOption('D2');
  await expect(picker).toHaveValue('D2');
  await expect(page.getByText('FACILITY-OF-D1')).toHaveCount(0);
  g.release();
  await expect(page.getByText('FACILITY-OF-D2')).toBeVisible();
});

test('epidemic curve: the previous condition\'s curve goes as soon as another is asked for', async ({ page }) => {
  const g = gate();
  const curve = (day: string) => ({ casesWithoutOnset: 0, days: [{ onsetDate: day, cases: 1 }] });
  await open(page, '/surveillance/alerts/reports', { '/surveillance/alerts/epi-curve': (u) => (u.searchParams.get('conditionCode') === 'B' ? { json: curve('2026-02-02'), hold: g.held } : { json: curve('2026-01-01') }) });
  const condition = page.locator('form', { has: page.getByRole('button', { name: 'Show curve' }) }).getByLabel('Condition code');
  const show = page.getByRole('button', { name: 'Show curve' });
  await condition.fill('A'); await show.click();
  await expect(page.getByRole('cell', { name: '2026-01-01' })).toBeVisible();
  await condition.fill('B'); await show.click();
  await expect(page.getByRole('cell', { name: '2026-01-01' })).toHaveCount(0);
  g.release();
  await expect(page.getByRole('cell', { name: '2026-02-02' })).toBeVisible();
});
