import { openForms } from './forms';
import { expect, test, type Page, type Route } from '@playwright/test';
import { AREAS } from '../src/routes';

// Keyset paging controls on the lists that used to be cut off at a fixed size. The API is stubbed with a small page size
// (3 of 7 rows) so the Load more behaviour, the counts, keyboard use, French text and a failed page are all exercised.
// Server paging itself is proven by KeysetPagingIntegrationTest and the real-stack run.
const caps = Array.from(new Set(AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])));
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const TOTAL = 7, SIZE = 3;
const uid = (i: number) => `00000000-0000-4000-8000-${String(i).padStart(12, '0')}`;

interface Case { name: string; path: string; api: string; q?: string; row: (i: number) => unknown; cell: (i: number) => string }
const CASES: Case[] = [
  { name: 'case signals', path: '/surveillance/cases', api: '/api/v1/surveillance/signals', cell: (i) => `COND${i}`,
    row: (i) => ({ signalId: uid(i), evidenceRef: `e:${i}`, sourceVersion: 'v1', patientLink: 'l', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: `COND${i}`, eventTime: '2026-01-02T10:00:00Z', state: 'CANDIDATE', classification: null, reasonCode: null, ingestedBy: 'o', ingestedAt: '2026-01-02T11:00:00Z', notificationId: null, notificationState: null }) },
  { name: 'notifications', path: '/surveillance/notifications', api: '/api/v1/surveillance/notifications', cell: (i) => `authority:${i}`,
    row: (i) => ({ notificationId: uid(i), signalId: uid(i), recipientRef: `authority:${i}`, legalBasis: 'b', deadline: '2026-01-03T10:00:00Z', version: 1, state: 'SENT', route: 'FACILITY', receiptRef: null, overdue: false }) },
  { name: 'documents', path: '/documents', api: '/api/v1/documents', cell: (i) => `subject:${i}`,
    row: (i) => ({ docId: uid(i), ownerRef: 'o', subjectRef: `subject:${i}`, classification: 'INTERNAL', contentType: 'text/plain', retentionUntil: '2030-01-01', state: 'ACTIVE', legalHold: false, latestVersion: 1, sha256: 'a', sizeBytes: 3, createdAt: '2026-01-02T11:00:00Z' }) },
  { name: 'workflow instances', path: '/administration/workflows', api: '/api/v1/administration/workflows/instances', cell: (i) => `subject-wf:${i}`,
    row: (i) => ({ instanceId: uid(i), defId: uid(99), workflowKey: 'WF', version: 1, subjectRef: `subject-wf:${i}`, current: 'OPEN', terminal: false, enteredAt: '2026-01-02T11:00:00Z', next: [], history: [] }) },
  { name: 'form definitions', path: '/administration/forms', api: '/api/v1/administration/forms/definitions', cell: (i) => `FORMKEY${i} v1`,
    row: (i) => ({ formId: uid(i), formKey: `FORMKEY${i}`, version: 1, state: 'APPROVED', proposedBy: 'p', fields: [], responses: 0 }) },
  { name: 'team access grants', path: '/team-access', api: '/api/v1/foundation/access/grants', cell: (i) => `person-${i}@example.test`,
    row: (i) => ({ grantId: uid(i), subject: `person-${i}@example.test`, role: 'auditor', resourceScope: 'tenant', purpose: 'audit_review', validFrom: '2026-01-01T00:00:00Z', validTo: '2027-01-01T00:00:00Z', requestedBy: 'r', state: 'APPROVED' }) },
  { name: 'cold chain lots', path: '/logistics/cold-chain', api: '/api/v1/logistics/cold-chain/lots', cell: (i) => `LOTREF${i}`,
    row: (i) => ({ lotId: uid(i), lotRef: `LOTREF${i}`, productRef: 'VAC', locationRef: 'store-1', sourceOwner: 'o' }) },
  { name: 'exchange outbox', path: '/integrations/exchanges', api: '/api/v1/integrations/exchanges/outbound', cell: (i) => `Dest${i}`,
    row: (i) => ({ eventId: uid(i), destination: `mock:dest${i}`, purpose: 'p', contractVersion: 'v1', state: 'PENDING', attempts: 0, createdAt: '2026-01-02T11:00:00Z' }) },
  { name: 'developer portal clients', path: '/integrations/developer-portal', api: '/api/v1/integrations/developer-portal/clients', cell: (i) => `CLIENT${i}`,
    row: (i) => ({ clientId: uid(i), name: `CLIENT${i}`, environment: 'SANDBOX', contractVersion: 'v1', certFingerprint: null, rateLimitPerMinute: 60, scopes: ['reports.read'], state: 'ACTIVE', requestedBy: 'p', activeCredentials: 1, conformancePassed: true }) },
  { name: 'cold chain sensors', path: '/logistics/cold-chain', api: '/api/v1/logistics/cold-chain/sensors', cell: (i) => `SENSOR${i}`,
    row: (i) => ({ sensorRef: `SENSOR${i}`, locationRef: 'store-1', calibrationRef: null, calibratedUntil: null, calibrationState: 'CALIBRATED', lastReadingAt: null, freshness: 'FRESH' }) },
  { name: 'mortality records', path: '/surveillance/mortality', api: '/api/v1/surveillance/mortality/records', cell: (i) => `MORT${i}`,
    row: (i) => ({ recordId: uid(i), recordRef: `MORT${i}`, outcome: 'DIED', eventTime: '2026-01-02T10:00:00Z', status: 'CODED', discrepancies: [], createdAt: '2026-01-02T10:00:00Z' }) },
  { name: 'civil registration notices', path: '/integrations/civil-registration', api: '/api/v1/integrations/civil-registration/notices', cell: (i) => `NOTICE${i}`,
    row: (i) => ({ noticeId: uid(i), noticeRef: `NOTICE${i}`, eventType: 'BIRTH', eventDate: '2026-01-02', state: 'PREPARED', superseded: false, createdAt: '2026-01-02T10:00:00Z' }) },
  { name: 'prevention campaigns', path: '/programmes/prevention-campaigns', api: '/api/v1/programmes/prevention-campaigns/campaigns', cell: (i) => `PCREF${i}`,
    row: (i) => ({ campaignId: uid(i), campaignRef: `PCREF${i}`, name: 'Net distribution', interventionCode: 'ITN', roundRef: 'R1', status: 'PLANNED', coveragePercent: null }) },
  { name: 'health workers', path: '/administration/health-workers', api: '/api/v1/administration/health-workers/workers', q: 'status=&search=', cell: (i) => `PRACT${i}`,
    row: (i) => ({ workerId: uid(i), practitionerRef: `PRACT${i}`, facilityRef: 'facility:syn', cadreCode: 'NURSE', status: 'INVITED', licenceRef: null, licenceExpiry: null, licenceStatus: 'NONE', assignmentEnd: null }) },
  { name: 'monitoring incidents', path: '/operations/monitoring', api: '/api/v1/operations/monitoring/incidents', cell: (i) => `SVC${i}`,
    row: (i) => ({ incidentId: uid(i), serviceRef: `SVC${i}`, tenantScope: 'tenant', severity: 'SEV3', metricRef: 'm', sloTarget: 0.99, observedValue: 0.5, burnRate: 2, status: 'DETECTED' }) },
];

/** Serves rows newest first, SIZE per page; the cursor is the index of the next row. failSecond makes the first request for page two fail. */
async function boot(page: Page, c: Case, opts: { failSecond?: boolean; lang?: 'fr' } = {}) {
  const urls: string[] = [];
  let failed = false;
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    const u = new URL(r.request().url());
    if (u.pathname.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    return r.fulfill({ json: [] });
  });
  await page.route((u) => u.pathname === c.api, (r: Route) => {
    const u = new URL(r.request().url());
    // The page asks for its own number of rows; what this test proves is which cursor it asks for.
    u.searchParams.delete('limit');
    urls.push(u.pathname + u.search);
    const from = Number(u.searchParams.get('cursor') ?? 0);
    if (opts.failSecond && from > 0 && !failed) { failed = true; return r.fulfill({ status: 503, json: {} }); }
    const to = Math.min(from + SIZE, TOTAL);
    return r.fulfill({ json: Array.from({ length: to - from }, (_, k) => c.row(from + k + 1)), headers: to < TOTAL ? { 'X-Next-Cursor': String(to) } : {} });
  });
  if (opts.lang) await page.addInitScript(() => localStorage.setItem('medisentria.lang', 'fr'));
  await page.goto('/sign-in');
  await page.getByLabel(/access token|jeton d'accès/i).fill(jwt);
  await page.getByRole('button', { name: /continue|continuer/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.goto(c.path);
  return urls;
}

for (const c of CASES) {
  test.describe(`paging: ${c.name}`, () => {
    test('shows a first page, loads the rest by keyboard, never repeats a row and drops the cut-off notice', async ({ page }) => {
      const urls = await boot(page, c);
      const rows = page.locator('tbody tr, .subsection');
      await expect(page.getByText(c.cell(1), { exact: false }).first()).toBeVisible();
      await expect(page.getByText(c.cell(SIZE + 1), { exact: false })).toHaveCount(0);
      await expect(page.getByRole('status').filter({ hasText: 'Showing 3 entries' })).toBeVisible();
      await expect(page.getByText(/most the page loads at once/)).toHaveCount(0);
      const more = page.getByRole('button', { name: 'Show more' });
      await more.focus();
      await page.keyboard.press('Enter');
      await expect(page.getByText(c.cell(2 * SIZE), { exact: false }).first()).toBeVisible();
      await expect(page.getByRole('status').filter({ hasText: 'Showing 6 entries' })).toBeVisible();
      await more.focus();
      await page.keyboard.press('Space');
      await expect(page.getByRole('status').filter({ hasText: 'All 7 entries are shown' })).toBeVisible();
      await expect(page.getByRole('button', { name: 'Show more' })).toHaveCount(0);
      for (let i = 1; i <= TOTAL; i++) await expect(page.getByText(c.cell(i), { exact: true })).toHaveCount(1);
      const asked = urls.map((u) => u.replace(/([?&])limit=\d+(&|$)/, (_, a: string, b: string) => (b ? a : ''))); // the page size is the page's own choice
      const base = c.q ? `${c.api}?${c.q}` : c.api, join = c.q ? '&' : '?';
      // the signed-in shell reads the same list once for the bell, so count the bare request once
      const seen = asked.filter((u, i) => u !== base || asked.indexOf(u) === i);
      expect(seen).toEqual([base, `${base}${join}cursor=3`, `${base}${join}cursor=6`]);
      expect(await rows.count()).toBeGreaterThanOrEqual(TOTAL);
    });

    test('a failed page keeps the rows shown and offers a retry; French text; no horizontal scroll at 390px', async ({ page }) => {
      await page.setViewportSize({ width: 390, height: 844 });
      await boot(page, c, { failSecond: true, lang: 'fr' });
      await expect(page.getByRole('status').filter({ hasText: '3 entrées affichées' })).toBeVisible();
      await page.getByRole('button', { name: 'Afficher plus' }).click();
      await expect(page.getByRole('alert').first()).toBeVisible();
      await expect(page.getByText(c.cell(1), { exact: false }).first()).toBeVisible();
      await page.getByRole('button', { name: 'Réessayer' }).last().click();
      await expect(page.getByText(c.cell(2 * SIZE), { exact: false }).first()).toBeVisible();
      await expect(page.getByRole('status').filter({ hasText: '6 entrées affichées' })).toBeVisible();
      const target = await page.getByRole('button', { name: 'Afficher plus' }).boundingBox();
      expect(target!.height).toBeGreaterThanOrEqual(44);
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    });
  });
}

test('programme registers that page by number: another page is offered while the last one is full', async ({ page }) => {
  const asked: string[] = [];
  const row = (i: number) => ({ recordId: uid(i), enrolmentRef: `ENROL${i}`, episodeId: uid(1), patientLink: 'l', programmeRef: 'p', packId: uid(2), policyVersion: 'v1', stillConfirmed: true, latestOutcome: null, followUp: null });
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    if (new URL(r.request().url()).pathname.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    return r.fulfill({ json: [] });
  });
  await page.route((u) => u.pathname === '/api/v1/programmes/hiv/records', (r) => {
    const q = new URL(r.request().url()).searchParams;
    if (q.get('show') === 'LATE') return r.fulfill({ json: [] }); // the short list of late follow-ups above it
    expect(q.get('limit')).toBe('15');
    const n = Number(q.get('page') ?? 0);
    asked.push(String(n));
    return r.fulfill({ json: n === 0 ? Array.from({ length: 15 }, (_, k) => row(k + 1)) : [row(16), row(17), row(18)] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.goto('/programmes/hiv');
  await expect(page.getByRole('status').filter({ hasText: 'Showing 15 entries' })).toBeVisible();
  await expect(page.getByText(/most the page loads at once/)).toHaveCount(0);
  await page.getByRole('button', { name: 'Show more' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'All 18 entries are shown' })).toBeVisible();
  await expect(page.getByText('ENROL18', { exact: true })).toHaveCount(1);
  expect(asked).toEqual(['0', '1']);
});

test('a reload while later pages are open turns Show more off until the first page is back, so no page is skipped', async ({ page }) => {
  const exch = CASES.find((c) => c.name === 'exchange outbox')!;
  const asked: string[] = [];
  let release: () => void = () => undefined;
  let hold = false;
  const gate = new Promise<void>((res) => { release = res; });
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    if (new URL(r.request().url()).pathname.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    return r.fulfill({ json: [] });
  });
  await page.route((u) => u.pathname === exch.api, async (r) => {
    if (r.request().method() === 'POST') { hold = true; return r.fulfill({ json: exch.row(100) }); }
    const u = new URL(r.request().url());
    const from = Number(u.searchParams.get('cursor') ?? 0);
    asked.push(String(from));
    if (hold && from === 0) await gate;
    const to = Math.min(from + SIZE, TOTAL);
    return r.fulfill({ json: Array.from({ length: to - from }, (_, k) => exch.row(from + k + 1)), headers: to < TOTAL ? { 'X-Next-Cursor': String(to) } : {} });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.goto(exch.path);
  await page.getByRole('button', { name: 'Show more' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Showing 6 entries' })).toBeVisible();
  await openForms(page);
  await page.getByLabel('Purpose', { exact: true }).fill('case_notification');
  await page.getByLabel('Content', { exact: true }).fill('{"case":"syn-1"}');
  await page.getByRole('button', { name: 'Queue message' }).click();
  // The first page is being read again and is held: Show more must be off, not usable.
  await expect(page.getByRole('button', { name: 'Show more' })).toBeDisabled();
  release();
  await expect(page.getByRole('status').filter({ hasText: 'Showing 3 entries' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Show more' })).toBeEnabled();
  await page.getByRole('button', { name: 'Show more' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Showing 6 entries' })).toBeVisible();
  await expect(page.getByText(exch.cell(4), { exact: true })).toHaveCount(1);
  expect(asked).toEqual(['0', '3', '0', '3']);
});

test('the child-health register (an object body with the cursor in a header) pages and keeps its freshness line', async ({ page }) => {
  const asked: string[] = [];
  const row = (i: number) => ({ childId: uid(i), familyName: `CHFAM${i}`, givenName: 'Given', birthDate: '2024-01-01', gender: 'female', areaCode: 'SYN-D1', status: 'REGISTERED' });
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    if (new URL(r.request().url()).pathname.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    return r.fulfill({ json: [] });
  });
  await page.route((u) => u.pathname === '/api/v1/programmes/child-health/records', (r) => {
    const from = Number(new URL(r.request().url()).searchParams.get('cursor') ?? 0);
    asked.push(String(from));
    const to = Math.min(from + SIZE, TOTAL);
    return r.fulfill({ json: { items: Array.from({ length: to - from }, (_, k) => row(from + k + 1)), asOf: '2026-01-02T10:00:00Z', unverifiedMeasurements: 4, openReferrals: 2 }, headers: to < TOTAL ? { 'X-Next-Cursor': String(to) } : {} });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.goto('/programmes/child-health');
  await expect(page.getByText('CHFAM1 Given', { exact: true })).toBeVisible();
  await expect(page.getByText('CHFAM4 Given', { exact: true })).toHaveCount(0);
  await expect(page.getByRole('status').filter({ hasText: 'Showing 3 entries' })).toBeVisible();
  await page.getByRole('button', { name: 'Show more' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Showing 6 entries' })).toBeVisible();
  await page.getByRole('button', { name: 'Show more' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'All 7 entries are shown' })).toBeVisible();
  for (let i = 1; i <= TOTAL; i++) await expect(page.getByText(`CHFAM${i} Given`, { exact: true })).toHaveCount(1);
  await expect(page.getByText(/most the page loads at once/)).toHaveCount(0);
  expect(asked).toEqual(['0', '3', '6']);
});
