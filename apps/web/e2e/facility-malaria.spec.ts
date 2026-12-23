import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Facility malaria reports and recipient codes from a file (stubbed API, invented codes). The server rules are proved by its integration tests.
const ID = '3f0c8a52-7c4e-4f0a-9d53-0b6f3a1c2d11', N = 'programmes.malaria-facility-reports', M = '/programmes/malaria-facility-reports', R = '/reports/facility';
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const calls: { url: string; body: Record<string, unknown> }[] = [];
type Reply = object | ((body: Record<string, unknown>) => object);
async function open(page: Page, caps: string[], replies: Record<string, Reply>, path: string, lang = 'en') {
  calls.length = 0;
  await page.route('**/api/v1/**', (r) => {
    const u = new URL(r.request().url()), p = u.pathname.replace('/api/v1', ''), post = r.request().method() === 'POST', body = post ? r.request().postDataJSON() as Record<string, unknown> : {};
    if (post) calls.push({ url: p, body });
    if (p.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: [], capabilities: caps } });
    if (p.endsWith('/access/view-scope')) return r.fulfill({ json: { organisation: 'org', wholeOrganisation: false, facilities: ['SYN-001'], areas: [] } });
    const reply = replies[`${post ? 'POST ' : ''}${p}`];
    return r.fulfill({ json: typeof reply === 'function' ? reply(body) : reply ?? [] });
  });
  await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
  await page.goto('/sign-in');
  await page.getByLabel(/access token|jeton/i).fill(jwt);
  await Promise.all([page.waitForResponse((r) => r.url().includes('/access/me')), page.locator('form button[type=submit]').click()]);
  await page.goto(path);
}
const sideways = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
const known = ['SUSPECTED_CASES', 'PEOPLE_TESTED', 'CONFIRMED_CASES', 'TESTED', 'DEATHS'];
const options = { periodType: 'MONTH', everyFacility: false, facilities: ['SYN-001'], indicators: ['SUSPECTED_CASES', 'CONFIRMED_CASES', 'DEATHS'], standardList: true, known, notCollected: ['SUSPECTED_CASES', 'PEOPLE_TESTED'] };
const report = { reportId: ID, facilityCode: 'SYN-001', periodType: 'MONTH', period: '2026-11', from: '2026-11-01', to: '2026-11-30', version: 1, latest: true, state: 'PREPARED', reason: null, exact: true, smallCountThreshold: 5, newestRecordAt: '2026-12-02T08:00:00Z', note: null, preparedBy: 'someone-else', preparedAt: '2026-12-02T09:00:00Z', reviewedBy: null, reviewedAt: null,
  figures: [{ indicator: 'SUSPECTED_CASES', value: null, status: 'NOT_COLLECTED' }, { indicator: 'CONFIRMED_CASES', value: 12, status: 'OK' }, { indicator: 'DEATHS', value: 0, status: 'OK' }] };

test.describe('facility malaria report', () => {
  test('a report is prepared for the own facility, and what is not collected is never a zero', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await open(page, [`${N}.read`, `${N}.prepare`], { [`${M}/options`]: options, [`POST ${M}`]: report, [`${M}/${ID}`]: report }, M);
    await expect(page.getByLabel('Official facility code', { exact: true })).toHaveValue('SYN-001');
    await page.getByLabel('Month', { exact: true }).fill('2026-11');
    await page.getByRole('button', { name: 'Prepare the report' }).click();
    await expect(page).toHaveURL(new RegExp(`/records/${ID}$`));
    expect(calls.at(-1)).toMatchObject({ url: M, body: { facilityCode: 'SYN-001', period: '2026-11', note: null } });
    await expect(page.getByRole('row', { name: /Suspected cases.*Not collected/ })).toBeVisible(); await expect(page.getByRole('row', { name: /Confirmed cases.*12/ })).toBeVisible();
    await expect(page.getByText('Not reviewed. Do not use these figures as a final report.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Print', exact: true })).toHaveCount(0); await expect(page.getByRole('button', { name: 'The figures are right' })).toHaveCount(0);
    expect(await sideways(page)).toBeLessThanOrEqual(0);
    expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => v.id)).toEqual([]);
  });
  test('another person reviews it; returning needs a reason; print and download follow', async ({ page }) => {
    await open(page, [`${N}.read`, `${N}.review`], { [`${M}/${ID}`]: report, [`POST ${M}/${ID}/decision`]: { ...report, state: 'APPROVED', reviewedBy: 'tester', reviewedAt: '2026-12-03T09:00:00Z' } }, `${M}/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Return for correction' })).toBeDisabled();
    await page.getByRole('button', { name: 'The figures are right' }).click();
    await expect(page.getByRole('button', { name: 'Print', exact: true })).toBeVisible(); await expect(page.getByLabel(/who will receive|recipient/i).first()).toBeVisible();
    expect(calls.at(-1)!.body).toEqual({ decision: 'APPROVE', reason: null });
    await page.emulateMedia({ media: 'print' });
    await expect(page.getByRole('button', { name: 'Print', exact: true })).toBeHidden(); await expect(page.getByRole('heading', { name: 'Download' })).toBeHidden(); await expect(page.getByRole('row', { name: /Confirmed cases.*12/ })).toBeVisible();
  });
  test('the preparer cannot review, and outside the facility the page says counts are rounded', async ({ page }) => {
    await open(page, [`${N}.read`, `${N}.review`], { [`${M}/${ID}`]: { ...report, preparedBy: 'tester', exact: false, figures: [{ indicator: 'DEATHS', value: null, status: 'SUPPRESSED' }] } }, `${M}/records/${ID}`);
    await expect(page.getByText('You prepared this report, so another person must review it.')).toBeVisible(); await expect(page.getByRole('button', { name: 'The figures are right' })).toHaveCount(0);
    await expect(page.getByText('counts are rounded to the nearest 5')).toBeVisible(); await expect(page.getByText('Withheld (small count)')).toBeVisible();
  });
  test('weeks when the organisation chose them, and a new order of figures is proposed (French)', async ({ page }) => {
    await open(page, [`${N}.read`, `${N}.prepare`, `${N}.indicators.propose`], { [`${M}/options`]: { ...options, periodType: 'WEEK', everyFacility: true, facilities: [] } }, M, 'fr');
    await expect(page.getByRole('heading', { level: 1, name: 'Rapports paludisme des formations' })).toBeVisible();
    await expect(page.getByLabel('Semaine', { exact: true })).toHaveAttribute('type', 'week');
    await page.getByText('Proposer une autre liste').click();
    await page.getByRole('button', { name: 'Monter : Décès enregistrés' }).click(); await page.getByRole('checkbox', { name: /Cas suspects/ }).uncheck();
    await page.getByLabel('Référence de la décision ou du formulaire').fill('note:1'); await page.getByRole('button', { name: 'Proposer cette liste' }).click();
    await expect.poll(() => calls.at(-1)?.body).toMatchObject({ indicators: ['DEATHS', 'CONFIRMED_CASES'], basisRef: 'note:1' });
  });
});

test.describe('recipient codes from a file', () => {
  const routes = [{ recipientRef: 'dhis2:national', test: false, requiresOrgUnitMap: true }];
  const coverage = { recipientRef: 'dhis2:national', codesRequired: true, blocks: false, facilities: 3, mapped: 1, unmappedCount: 2, unmapped: [{ code: 'SYN-002', area: 'CE' }, { code: 'SYN-003', area: 'CE' }], areasMapped: 1, wholeOrganisationMapped: false, waiting: 2,
    duplicateCount: 1, duplicates: [{ externalOrgUnit: 'ImspTQPwCqd', units: ['SYN-002', 'SYN-003'] }], closedCount: 1, closed: [{ kind: 'facility', code: 'SYN-009', externalOrgUnit: 'DiszpKrYNg8', reason: 'SUSPENDED' }] };
  const batch = { batchId: ID, recipientRef: 'dhis2:national', fileName: 'codes.csv', basisRef: 'list:1', changes: 1, unchanged: 0, blank: 0, state: 'PROPOSED', proposedBy: 'someone-else', proposedAt: '2026-12-02T09:00:00Z', decidedBy: null };
  const G = '/reports/government', change = { kind: 'facility', code: 'SYN-002', from: null, to: 'ImspTQPwCqd' };
  test('a file with a wrong row cannot be proposed; a sound one is proposed as a whole', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    let bad = true;
    await open(page, ['reports.facility.read', 'reports.facility.mappings.propose'], { [`${G}/routes`]: routes, [`${G}/org-units/coverage`]: coverage, [`POST ${G}/org-units/files`]: batch,
      [`POST ${G}/org-units/files/check`]: () => bad ? { rows: 2, blank: 0, unchanged: 0, changeCount: 1, changes: [change], problemCount: 1, problems: [{ row: 2, problem: 'INVALID_RECEIVER_CODE' }] } : { rows: 1, blank: 0, unchanged: 0, changeCount: 1, changes: [change], problemCount: 0, problems: [] } }, R);
    const files = page.getByRole('region', { name: 'Recipient codes from a file', exact: true });
    const content = 'kind,code,external_org_unit\nfacility,SYN-002,ImspTQPwCqd\n';
    await files.getByLabel('CSV file').setInputFiles({ name: 'codes.csv', mimeType: 'text/csv', buffer: Buffer.from(content) });
    await files.getByLabel('Where the list comes from (reference)').fill('list:1'); await files.getByRole('button', { name: 'Check the file' }).click();
    await expect(files.getByText('the code does not have the form this recipient uses')).toBeVisible(); await expect(files.getByRole('button', { name: 'Propose these codes' })).toHaveCount(0);
    bad = false; await files.getByRole('button', { name: 'Check the file' }).click(); await files.getByRole('button', { name: 'Propose these codes' }).click();
    await expect.poll(() => calls.at(-1)).toMatchObject({ url: `${G}/org-units/files`, body: { recipientRef: 'dhis2:national', fileName: 'codes.csv', basisRef: 'list:1', content } });
    const cover = page.getByRole('region', { name: 'Missing and doubtful recipient codes', exact: true });
    await expect(cover.getByText('1 of 3')).toBeVisible(); await expect(cover.getByText('Facilities without a code: 2')).toBeVisible(); await expect(cover.getByText('SYN-002, SYN-003')).toBeVisible(); await expect(cover.getByText('Facility suspended')).toBeVisible();
    expect(await sideways(page)).toBeLessThanOrEqual(0);
    expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => v.id)).toEqual([]);
  });
  test('a second person sees every code and decides on the file, never on one row', async ({ page }) => {
    await open(page, ['reports.facility.read', 'reports.facility.mappings.decide'], { [`${G}/routes`]: routes, [`${G}/org-units/coverage`]: coverage, [`${G}/org-units/files`]: [batch], [`${G}/org-units/files/${ID}/changes`]: [change], [`POST ${G}/org-units/files/${ID}/decision`]: { ...batch, state: 'APPROVED' },
      [`${G}/org-units`]: [{ mapId: ID, recipientRef: 'dhis2:national', sourceRef: `facility:${ID}`, facilityCode: 'SYN-002', externalOrgUnit: 'ImspTQPwCqd', version: 1, state: 'PROPOSED', inForce: false, basisRef: 'list:1', proposedBy: 'someone-else', batchId: ID }] }, R);
    await expect(page.getByText('Decided with its file, below')).toBeVisible();
    const files = page.getByRole('region', { name: 'Recipient codes from a file', exact: true });
    await files.getByText(/codes\.csv/).click(); await expect(files.getByRole('row', { name: /SYN-002.*ImspTQPwCqd/ })).toBeVisible();
    await files.getByLabel('Decision reference for codes').fill('minute:1'); await files.getByRole('button', { name: 'Approve all codes' }).click();
    await expect.poll(() => calls.at(-1)).toMatchObject({ url: `${G}/org-units/files/${ID}/decision`, body: { decision: 'APPROVE', approvalRef: 'minute:1' } });
  });
  test('a government report is made from a reviewed facility report', async ({ page }) => {
    await open(page, ['reports.facility.read', 'reports.facility.prepare'], { [`${G}/routes`]: routes, [`${G}/org-units/coverage`]: coverage, [`${G}/malaria-reports`]: [{ reportId: ID, facilityCode: 'SYN-001', period: '2026-11', version: 2 }],
      [`${G}/mappings`]: [{ mappingId: ID, versionLabel: 'v1', recipientRef: 'dhis2:national', state: 'APPROVED', proposedBy: 'x', elements: [{ indicatorKey: 'MALARIA_DEATHS', elementRef: 'x' }] }] }, R);
    const s = page.getByRole('region', { name: 'Prepare from a facility malaria report', exact: true });
    await s.getByLabel('Reviewed report').selectOption(ID); await s.getByLabel('Mapping with malaria figures').selectOption(ID); await s.getByLabel('Report due').fill('2026-12-31T10:00'); await s.getByRole('button').click();
    await expect.poll(() => calls.at(-1)).toMatchObject({ url: `${G}/submissions/from-malaria-report`, body: { malariaReportId: ID, mappingId: ID } });
  });
});
