import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page, type Route } from '@playwright/test';
import { appendFileSync, mkdirSync } from 'node:fs';

// Browser-level evidence for rendering, routing, navigation and workflow wiring. The API is stubbed at the network layer,
// so these tests do NOT prove authorisation or persistence: server permissions are proven by the Java integration tests in CI.

const jwt = (sub: string) => `x.${Buffer.from(JSON.stringify({ sub })).toString('base64url')}.y`;
const CODE = /\b(CORE|MS|MF|SCR)[-_ ]?\d+/i;
const ID = '11111111-1111-1111-1111-111111111111';

const ALL = ['administrative-areas', 'facilities', 'code-sets', 'team-access', 'account-security', 'audit-trail'];
const everything = ALL.flatMap((n) => [`${n}.read`, `${n}.report.read`]).concat([
  'administrative-areas.import', 'administrative-areas.publish', 'facilities.submit', 'facilities.review', 'code-sets.import', 'code-sets.publish',
  'team-access.request', 'team-access.decide', 'account-security.invite', 'account-security.contain']);

const grant = { grantId: ID, subject: 'new.user', role: 'auditor', resourceScope: 'tenant', purpose: 'audit_review', validFrom: '2026-01-01T00:00:00Z', validTo: '2026-02-01T00:00:00Z', requestedBy: 'tester', state: 'REQUESTED' };
const facility = { facilityRef: ID, revision: 1, officialCode: 'FAC-DEMO-1', state: 'SUBMITTED', licenceExpiry: '2027-01-01', geographyCode: 'CE-01', eligibleForOfficialReports: false };
const release = { releaseId: ID, systemUri: 'http://loinc.org', version: '2.77', edition: 'STANDARD', status: 'IMPORTED', conceptCount: 2, mappingCount: 0, sourceLicence: 'synthetic', contentSha256: 'a'.repeat(64) };
const version = { versionId: ID, countryCode: 'CM', authorityRef: 'synthetic-authority', effectiveFrom: '2026-01-01', status: 'IMPORTED', unitCount: 3 };
const auditRow = { seq: 7, actor: 'tester', action: 'ACCESS_LIST', resourceType: 'access_grant', resourceRef: 'grant-ref-7', correlationId: 'corr-7', decision: 'ALLOW', reasonCode: null, purpose: 'audit_review', occurredAt: '2026-01-02T10:00:00Z', hash: 'b'.repeat(64) };
const account = { subject: 'user-7', status: 'SUSPENDED', mfaStatus: 'ENROLLED', sessionExpiry: '2026-01-03T10:00:00Z', deviceRef: 'device-1', lastEventAt: '2026-01-02T10:00:00Z' };
const secEvent = { seq: 3, eventType: 'SESSION_REVOKED', subject: 'someone', sessionRef: null, deviceRef: null, purpose: 'foundation_administration', occurredAt: '2026-01-02T10:00:00Z', actor: 'tester' };

// Set GALLERY=<dir> to save the final screen of every stubbed test (stubbed API: layout evidence only).
// Set AUDIT=<file> to check every stubbed page for horizontal overflow, text under 14px, overlapping controls and colour contrast.
test.afterEach(async ({ page }, info) => {
  if (!process.env.AUDIT) return;
  const found = await page.evaluate(() => {
    const out: string[] = [];
    const vw = window.innerWidth;
    const vis = (e: Element) => { const r = e.getBoundingClientRect(); const cs = getComputedStyle(e); return r.width > 0 && r.height > 0 && cs.visibility !== 'hidden' && cs.display !== 'none' && !e.closest('.sr-only') && r.left > -500; };
    const name = (e: Element) => `${e.tagName.toLowerCase()}${e.className && typeof e.className === 'string' ? '.' + e.className.split(' ')[0] : ''}:${(e.textContent ?? '').trim().slice(0, 24)}`;
    if (document.documentElement.scrollWidth > vw + 1) out.push(`page scrolls sideways (${document.documentElement.scrollWidth} > ${vw})`);
    for (const e of Array.from(document.querySelectorAll('body *'))) {
      if (!vis(e)) continue;
      const own = Array.from(e.childNodes).some((n) => n.nodeType === 3 && (n.textContent ?? '').trim());
      if (own && parseFloat(getComputedStyle(e).fontSize) < 14) out.push(`small text ${getComputedStyle(e).fontSize}: ${name(e)}`);
      const r = e.getBoundingClientRect();
      if (r.right > vw + 1 && !e.closest('.table-wrap')) out.push(`wider than screen: ${name(e)}`);
      if ((e.tagName === 'INPUT' || e.tagName === 'SELECT' || e.tagName === 'BUTTON') && r.width < 44 && (e as HTMLInputElement).type !== 'checkbox' && (e as HTMLInputElement).type !== 'radio') out.push(`control narrower than 44px: ${name(e)} ${Math.round(r.width)}px`);
    }
    const ctl = Array.from(document.querySelectorAll('button, a.btn, input:not([type=checkbox]), select, textarea')).filter(vis);
    for (let i = 0; i < ctl.length; i++) for (let j = i + 1; j < ctl.length; j++) {
      if (ctl[i].contains(ctl[j]) || ctl[j].contains(ctl[i])) continue;
      const a = ctl[i].getBoundingClientRect(), b = ctl[j].getBoundingClientRect();
      const w = Math.min(a.right, b.right) - Math.max(a.left, b.left), h = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
      if (w > 4 && h > 4) out.push(`overlap: ${name(ctl[i])} with ${name(ctl[j])}`);
    }
    return Array.from(new Set(out)).slice(0, 12);
  });
  const axe = await new AxeBuilder({ page }).withRules(['color-contrast']).analyze().catch(() => ({ violations: [] as { nodes: { html: string }[] }[] }));
  for (const v of axe.violations) for (const n of v.nodes.slice(0, 3)) found.push(`contrast: ${n.html.slice(0, 80)}`);
  if (found.length) appendFileSync(process.env.AUDIT, JSON.stringify({ test: info.titlePath.slice(1).join(' > ').slice(0, 90), width: page.viewportSize()?.width, found }) + '\n');
});

test.afterEach(async ({ page }, info) => {
  if (!process.env.GALLERY) return;
  mkdirSync(process.env.GALLERY, { recursive: true });
  const name = info.title.replace(/[^a-z0-9]+/gi, '-').slice(0, 60).toLowerCase();
  await page.screenshot({ path: `${process.env.GALLERY}/${info.titlePath[1]?.replace(/[^a-z0-9]+/gi, '-').slice(0, 30).toLowerCase()}--${name}.png`, fullPage: true }).catch(() => undefined);
});

type Handler = (route: Route) => Promise<void> | void;
async function stub(page: Page, caps: string[], extra: Record<string, Handler> = {}, roles: string[] = ['auditor']) {
  const json = (data: unknown, status = 200) => (r: Route) => r.fulfill({ status, json: data });
  const table: [RegExp, Handler][] = [
    [/\/access\/view-scope\?/, json({ organisation: 'org-synthetic', wholeOrganisation: true, facilities: [], areas: [] })], [/\/data-exports\?/, json([])],
    [/\/access\/me$/, json({ subject: 'tester', roles, capabilities: caps })],
    [/\/settings\/visible$/, json({ smallCountThreshold: 5 })],
    [/\/access\/grants$/, json([grant])], [/\/access\/grants\/[0-9a-f-]{36}$/, json({ grant, requestedAt: '2026-01-01T09:00:00Z', decisions: [{ state: 'APPROVED', actor: 'approver-1', approvalRef: 'approval:history-1', occurredAt: '2026-01-01T10:00:00Z' }] })], [/\/access\/report$/, json({ expiringWithin30Days: [grant], deniedAccessesByReason: { NO_ACTIVE_GRANT: 2 } })],
    [/\/facilities\/review-queue/, json({ items: [{ ...facility, licenceRef: 'LIC-1', representativeRef: 'REP-1' }], nextCursor: null })], [/\/facilities\/report$/, json({ verified: [{ ...facility, state: 'VERIFIED' }], licenceExpiringWithin60Days: [] })], [/\/facilities\/[0-9a-f-]{36}$/, json(facility)], [/\/api\/v1\/foundation\/facilities(\?.*)?$/, json([facility])],
    [/\/geography\/versions\/[0-9a-f-]{36}\/units(\?.*)?$/, json([{ level: 'REGION', code: 'CE', name: 'Centre', parentCode: null, validFrom: '2026-01-01', validTo: null }])], [/\/terminology\/releases\/[0-9a-f-]{36}\/concepts(\?.*)?$/, json([{ systemUri: 'http://loinc.org', version: '1', code: '1-1', display: 'Synthetic wording', language: 'en', releaseId: ID }])],
    [/\/geography\/report$/, json({ versions: [version], unmappedFacilities: 1, unmappedFacilityRefs: [] })], [/\/geography\/versions(\?.*)?$/, json([version])], [/\/geography\/versions\/[0-9a-f-]{36}$/, json(version)], [/\/terminology\/releases\/[0-9a-f-]{36}$/, json(release)], [/\/geography\/versions\/.*\/comparison$/, json({ added: ['CE'], removed: [], changed: [] })],
    [/\/terminology\/releases$/, json([release])], [/\/terminology\/history\?/, json([{ seq: 1, action: 'PUBLISH', releaseId: ID, previousReleaseId: null, approvalRef: 'approval:pub-1', actor: 'reviewer-1', occurredAt: '2026-01-01T10:00:00Z' }])], [/\/terminology\/releases\/.*\/impact$/, json({ added: ['1-1'], removed: [], displayChanged: [], unmappedCodes: [] })],
    [/\/audit\/register\/\d+$/, json(auditRow)], [/\/audit\/register\?/, json({ items: [auditRow], nextBeforeSeq: null })], [/\/audit\/coverage$/, json({ total: 5, allowed: 4, denied: 1, byAction: { ACCESS_LIST: 5 }, integrity: { valid: true, verifiedCount: 5, brokenAtSeq: null } })],
    [/\/audit\/verification$/, json({ valid: true, verifiedCount: 5, brokenAtSeq: null })],
    [/\/identity\/report$/, json({ revocationsAndSuspensions: [secEvent], deniedByReason: {}, registeredSessions: 4 })],
    [/\/identity\/report\?/, json({ revocationsAndSuspensions: [secEvent], deniedByReason: {}, registeredSessions: 4 })],
    [/\/identity\/report\/events\/\d+$/, json({ error: 'NOT_FOUND' }, 404)], // routes registered later win: the general one first
    [/\/identity\/report\/events\/3$/, json(secEvent)],
    [/\/identity\/report\/events(\?.*)?$/, json([secEvent])],
    [/\/identity\/accounts\?/, json({ items: [account], nextCursor: null })],
    [/\/identity\/accounts\/user-7$/, json({ account, timeline: [secEvent] })],
    [/\/identity\/accounts\/(?!user-7$)[^/?]+$/, json({ error: 'NOT_FOUND' }, 404)],
  ];
  for (const [re, h] of table) await page.route((u) => re.test(u.pathname + u.search), h);
  for (const [pattern, h] of Object.entries(extra)) await page.route((u) => new RegExp(pattern).test(u.pathname), h);
}

async function signIn(page: Page, to = '/sign-in') {
  await page.goto(to);
  await page.getByLabel(/access token|jeton d'accès/i).fill(jwt('tester'));
  // Wait until the server-provided capabilities have arrived, so assertions never read a half-loaded menu.
  await Promise.all([
    page.waitForResponse((r) => r.url().includes('/access/me')),
    page.getByRole('button', { name: /continue|continuer/i }).click(),
  ]);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}
const sidebar = (page: Page) => page.getByRole('navigation', { name: /main navigation|navigation principale/i });
const links = async (page: Page) => (await sidebar(page).getByRole('link').evaluateAll((els) => els.map((e) => e.getAttribute('href')))).filter(Boolean) as string[];

test.describe('facility register, suspension and governed exports', () => {
  test('register lists facilities, filters by status and downloads the audited CSV export', async ({ page }) => {
    const seen: string[] = [], recipients: string[] = [];
    await stub(page, ['facilities.read', 'facilities.review'], {
      '/api/v1/foundation/facilities/export$': (r) => { seen.push('export'); recipients.push(r.request().headers()['x-export-recipient']); return r.fulfill({ status: 200, contentType: 'text/csv', body: 'facility_ref,revision\n' }); },
    });
    page.on('request', (r) => { const u = new URL(r.url()); if (u.pathname === '/api/v1/foundation/facilities') seen.push(u.search); });
    await signIn(page);
    await page.goto('/facilities');
    await expect(page.getByRole('table', { name: 'Facility register' }).getByText('FAC-DEMO-1')).toBeVisible();
    await page.getByLabel('Status').selectOption('SUSPENDED');
    await expect.poll(() => seen).toContain('?status=SUSPENDED&page=0'); // paged by number: the first page is asked for explicitly
    await expect(page.getByText('Your view covers the whole organisation.')).toBeVisible();
    await page.getByRole('button', { name: 'Download CSV' }).click();
    expect(seen).not.toContain('export'); // nobody named: the file is not asked for
    await page.getByLabel('Who will receive this file').fill('Ministry of Health');
    const file = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download CSV' }).click();
    expect((await file).suggestedFilename()).toBe('facility-register.csv');
    expect(seen).toContain('export');
    expect(recipients).toEqual(['Ministry-of-Health']);
  });

  test('reviewer queue lists pending facilities; a flagged duplicate offers only resolution; licence and representative references shown', async ({ page }) => {
    const seen: string[] = [];
    await stub(page, ['facilities.read', 'facilities.review'], {
      [`/facilities/${ID}$`]: (r) => r.fulfill({ json: { ...facility, state: 'DUPLICATE_FLAGGED', licenceRef: 'LIC-9', representativeRef: 'REP-9' } }),
    });
    page.on('request', (r) => { const u = new URL(r.url()); if (u.pathname.endsWith('/review-queue')) seen.push(u.search); });
    await signIn(page);
    await page.goto('/facilities');
    await expect(page.getByRole('table', { name: 'Review queue' }).getByText('FAC-DEMO-1')).toBeVisible();
    await page.getByLabel('Review stage').selectOption('DUPLICATE_FLAGGED');
    await expect.poll(() => seen.some((q) => q.includes('state=DUPLICATE_FLAGGED'))).toBe(true);
    await page.goto(`/facilities/records/${ID}`);
    await expect(page.getByText('LIC-9')).toBeVisible();
    await expect(page.getByText('REP-9')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Activate' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: /duplicate/i })).toBeVisible();
  });

  test('a registrar without read access stays on the page with a confirmation after submitting', async ({ page }) => {
    await stub(page, ['facilities.submit'], { '/api/v1/foundation/facilities$': (r) => r.fulfill({ json: facility }) });
    await signIn(page);
    await page.goto('/facilities');
    await page.getByLabel('Official facility code').fill('FAC-DEMO-1');
    await page.getByLabel('Licence reference').fill('LIC-1');
    await page.getByLabel('Licence expires').fill('2027-01-01');
    await page.getByLabel('Administrative area code').fill('CE-01');
    await page.getByLabel('Representative reference').fill('REP-1');
    await page.getByRole('button', { name: 'Register facility' }).click();
    await expect(page.getByText(`Reference: ${ID}`)).toBeVisible();
    await expect(page).toHaveURL(/\/facilities$/);
  });

  test('the audit trail shows an empty state, not a crash, when the register response is an empty list', async ({ page }) => {
    await stub(page, everything, { '/audit/register$': (r) => r.fulfill({ json: [] }) });
    await signIn(page);
    await page.goto('/audit-trail');
    await expect(page.getByRole('heading', { level: 1, name: 'Audit trail' })).toBeVisible();
    await expect(page.getByText('Nothing to show yet.').first()).toBeVisible();
  });

  test('an active facility can be suspended with a reason code by a reviewer', async ({ page }) => {
    let body: unknown = null;
    await stub(page, ['facilities.read', 'facilities.review'], {
      [`/facilities/${ID}$`]: (r) => r.fulfill({ status: 200, json: { ...facility, state: 'ACTIVATED', eligibleForOfficialReports: true } }),
      [`/facilities/${ID}/suspension$`]: (r) => { body = r.request().postDataJSON(); return r.fulfill({ status: 200, json: { ...facility, state: 'SUSPENDED' } }); },
    });
    await signIn(page);
    await page.goto(`/facilities/records/${ID}`);
    await page.getByLabel('Suspension reason code').fill('LICENCE_UNDER_REVIEW');
    await page.getByRole('button', { name: 'Suspend facility' }).click();
    await page.getByRole('button', { name: 'Confirm' }).click();
    await expect.poll(() => body).toEqual({ reasonCode: 'LICENCE_UNDER_REVIEW' });
  });
});

test.describe('routes and redirects', () => {
  test('signed-out visitors go to sign-in and return to the deep link afterwards', async ({ page }) => {
    await stub(page, everything);
    await page.goto('/facilities/reports');
    await expect(page).toHaveURL(/\/sign-in\?returnTo=%2Ffacilities%2Freports$/);
    await page.getByLabel('Access token').fill(jwt('tester'));
    await page.getByRole('button', { name: 'Continue' }).click();
    await expect(page).toHaveURL(/\/facilities\/reports$/);
    await expect(page.getByRole('heading', { level: 1, name: /Health facilities: reports/ })).toBeVisible();
  });

  test('an external or malformed returnTo is ignored (no open redirect)', async ({ page }) => {
    await stub(page, everything);
    for (const bad of ['https://evil.example/', '//evil.example', '/unknown-place']) {
      await page.context().clearCookies();
      await page.goto('/sign-in?returnTo=' + encodeURIComponent(bad));
      await page.evaluate(() => sessionStorage.clear());
      await page.reload();
      await page.getByLabel('Access token').fill(jwt('tester'));
      await page.getByRole('button', { name: 'Continue' }).click();
      await expect(page).not.toHaveURL(/evil/);
      await expect(page).toHaveURL(/localhost:\d+\/(overview)?$/);
      await page.evaluate(() => sessionStorage.clear());
    }
  });

  test('unknown, coded, deferred and malformed addresses show a translated 404', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    for (const bad of ['/nothing-here', '/CORE-03', '/facilities/records/..%2F..%2Fadmin', '/identity/unused-area', '/facilities/unknown-tab']) {
      await page.goto(bad);
      await expect(page.getByRole('heading', { level: 1, name: 'Page not found' }), bad).toBeVisible();
    }
    await page.getByRole('button', { name: 'FR' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Page introuvable' })).toBeVisible();
  });

  test('refresh, back and forward keep working on a nested route', async ({ page }) => {
    await stub(page, everything);
    await signIn(page, '/sign-in');
    await page.goto('/team-access');
    await page.goto(`/team-access/records/${ID}`);
    await page.reload();
    await expect(page).toHaveURL(new RegExp(`/team-access/records/${ID}$`));
    await page.goBack();
    await expect(page).toHaveURL(/\/team-access$/);
    await page.goForward();
    await expect(page.getByRole('heading', { level: 1, name: /Team access: details/ })).toBeVisible();
  });

  test('audit entry detail shows the record reference and request trace', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/audit-trail/records/7');
    await expect(page.getByText('grant-ref-7')).toBeVisible();
    await expect(page.getByText('corr-7')).toBeVisible();
    await page.goto('/audit-trail');
    await expect(page.getByLabel('Who (account reference)')).toBeVisible();
    await expect(page.getByLabel('Record type')).toBeVisible();
  });

  test('after sign-out the back button does not reveal protected content', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/audit-trail');
    await expect(page.getByRole('heading', { level: 1, name: 'Audit trail' })).toBeVisible();
    await page.getByRole('button', { name: 'Sign out' }).click();
    await page.goBack();
    await expect(page).toHaveURL(/\/sign-in/);
    await expect(page.getByText('tester')).toHaveCount(0);
  });
});

test.describe('permissions in the interface (display only; server tests prove enforcement)', () => {
  const matrix: { name: string; caps: string[]; visible: string[]; hidden: string[] }[] = [
    { name: 'auditor', caps: ['audit-trail.read', 'audit-trail.report.read'], visible: ['/audit-trail'], hidden: ['/facilities', '/team-access', '/code-sets', '/administrative-areas', '/account-security'] },
    { name: 'facility registrar', caps: ['facilities.submit'], visible: ['/facilities'], hidden: ['/audit-trail', '/team-access'] },
    { name: 'terminology steward', caps: ['code-sets.read', 'code-sets.import'], visible: ['/code-sets'], hidden: ['/facilities', '/audit-trail'] },
    { name: 'multi-role steward and security administrator', caps: ['administrative-areas.read', 'facilities.read', 'account-security.read', 'account-security.contain'], visible: ['/administrative-areas', '/facilities', '/account-security'], hidden: ['/audit-trail', '/code-sets', '/team-access'] },
    { name: 'tenant administrator without read access', caps: ['team-access.request', 'account-security.invite'], visible: ['/team-access', '/account-security'], hidden: ['/audit-trail', '/facilities'] },
    { name: 'surveillance officer', caps: ['surveillance.cases.read', 'surveillance.cases.ingest', 'surveillance.notifications.read', 'surveillance.notifications.send'], visible: ['/surveillance/cases', '/surveillance/notifications'], hidden: ['/audit-trail', '/facilities', '/team-access'] },
    { name: 'district officer without sending rights', caps: ['surveillance.cases.read', 'surveillance.cases.review', 'surveillance.notifications.read', 'surveillance.notifications.receipt'], visible: ['/surveillance/cases', '/surveillance/notifications'], hidden: ['/code-sets', '/account-security'] },
    { name: 'reviewer who only proposes reporting rules', caps: ['surveillance.cases.policies.propose'], visible: ['/surveillance/cases'], hidden: ['/surveillance/notifications', '/facilities'] },
    { name: 'malaria officer', caps: ['programmes.malaria.read', 'programmes.malaria.link', 'programmes.malaria.report.read'], visible: ['/programmes/malaria'], hidden: ['/surveillance/cases', '/audit-trail', '/facilities'] },
    { name: 'vaccinator', caps: ['programmes.immunisation.read', 'programmes.immunisation.register', 'programmes.immunisation.record'], visible: ['/programmes/immunisation'], hidden: ['/programmes/malaria', '/surveillance/cases', '/audit-trail'] },
    { name: 'reporting officer', caps: ['reports.facility.read', 'reports.facility.prepare', 'reports.facility.send'], visible: ['/reports/facility'], hidden: ['/programmes/immunisation', '/surveillance/cases', '/audit-trail'] },
    { name: 'grantless user', caps: [], visible: [], hidden: ['/audit-trail', '/facilities', '/team-access', '/code-sets', '/administrative-areas', '/account-security'] },
  ];
  for (const m of matrix) {
    test(`menu for ${m.name}`, async ({ page }) => {
      await stub(page, m.caps, {}, []);
      await signIn(page);
      const hrefs = await links(page);
      for (const v of m.visible) expect(hrefs).toContain(v);
      for (const h of m.hidden) expect(hrefs).not.toContain(h);
      expect(hrefs).toContain('/overview');
      for (const h of hrefs) expect(h).not.toMatch(CODE);
      // group headings exist only for groups that have items
      const headings = await sidebar(page).getByRole('heading').allTextContents();
      expect(new Set(headings).size).toBe(headings.length);
      if (m.visible.length === 0) expect(headings).toEqual(['Home']);
    });
  }

  test('grantless user sees a plain explanation, no protected requests, and can sign out', async ({ page }) => {
    const calls: string[] = [];
    page.on('request', (r) => { if (r.url().includes('/api/v1/foundation/')) calls.push(new URL(r.url()).pathname); });
    await stub(page, [], {}, []);
    await signIn(page);
    await expect(page.getByRole('heading', { level: 1, name: 'No access has been granted yet' })).toBeVisible();
    await page.goto('/facilities');
    await expect(page.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();
    expect([...new Set(calls)]).toEqual(['/api/v1/foundation/access/me']);
    await page.getByRole('button', { name: 'Sign out' }).click();
    await expect(page).toHaveURL(/\/sign-in/);
  });

  test('typing the address of a hidden area or of its reports shows the safe 403 page', async ({ page }) => {
    await stub(page, ['facilities.read']);
    await signIn(page);
    for (const p of ['/audit-trail', '/audit-trail/reports', '/facilities/reports']) {
      await page.goto(p);
      await expect(page.getByRole('heading', { level: 1, name: 'You do not have access to this area' }), p).toBeVisible();
    }
  });

  test('actions are shown only with the matching operation capability', async ({ page }) => {
    await stub(page, ['team-access.read']);
    await signIn(page);
    await page.goto('/team-access');
    await expect(page.getByRole('button', { name: 'Request access' })).toHaveCount(0);
    await page.goto(`/team-access/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve' })).toHaveCount(0);
  });
});

test.describe('workflows (stubbed API: wiring only)', () => {
  test('team access: request, open the record, approve with a reference', async ({ page }) => {
    let posted: unknown = null; let decided: unknown = null;
    await stub(page, everything, {
      '/access/grants$': (r) => { if (r.request().method() === 'POST') { posted = r.request().postDataJSON(); return r.fulfill({ json: grant }); } return r.fulfill({ json: [grant] }); },
      '/access/grants/.*/decision$': (r) => { decided = r.request().postDataJSON(); return r.fulfill({ json: { ...grant, state: 'APPROVED' } }); },
    });
    await signIn(page);
    await sidebar(page).getByRole('link', { name: 'Team access' }).click();
    await expect(page).toHaveURL(/\/team-access$/);
    await page.getByLabel('Person (account ID)').fill('new.user');
    await page.getByLabel('Starts').fill('2026-01-01T00:00');
    await page.getByLabel('Ends').fill('2026-02-01T00:00');
    await page.getByRole('button', { name: 'Request access' }).click();
    await expect(page.getByText('Done.').first()).toBeVisible();
    expect(posted).toMatchObject({ subject: 'new.user', role: 'auditor', resourceScope: 'tenant' });
    await page.getByRole('link', { name: 'Open' }).first().click();
    await expect(page).toHaveURL(new RegExp(`/team-access/records/${ID}$`));
    const approve = page.getByRole('button', { name: 'Approve' });
    await expect(approve).toBeDisabled();
    await page.getByLabel('Approval reference').fill('approval:1');
    await approve.click();
    expect(decided).toMatchObject({ decision: 'APPROVE', approvalRef: 'approval:1' });
  });

  test('facilities: register leads to the record page where review steps run', async ({ page }) => {
    const steps: string[] = [];
    await stub(page, everything, {
      '/api/v1/foundation/facilities$': (r) => (r.request().method() === 'POST' ? r.fulfill({ json: facility }) : r.fulfill({ json: {} })),
      '/api/v1/foundation/facilities/.*/(approval|activation|duplicate-resolution)$': (r) => { const step = new URL(r.request().url()).pathname.split('/').pop()!; steps.push(step); return r.fulfill({ json: { ...facility, state: step === 'approval' ? 'APPROVED' : 'ACTIVATED' } }); },
    });
    await signIn(page);
    await page.goto('/facilities');
    await page.getByLabel('Official facility code').fill('FAC-DEMO-1');
    await page.getByLabel('Licence reference').fill('LIC-1');
    await page.getByLabel('Licence expires').fill('2027-01-01');
    await page.getByLabel('Administrative area code').fill('CE-01');
    await page.getByLabel('Representative reference').fill('REP-1');
    await page.getByRole('button', { name: 'Register facility' }).click();
    await expect(page).toHaveURL(new RegExp(`/facilities/records/${ID}$`));
    await expect(page.getByRole('button', { name: 'Activate' })).toHaveCount(0);
    await page.getByRole('button', { name: 'Approve' }).click();
    await expect(page.getByRole('button', { name: 'Approve' })).toHaveCount(0);
    await page.getByRole('button', { name: 'Activate' }).click();
    await expect(page.getByRole('button', { name: 'Activate' })).toHaveCount(0);
    expect(steps).toEqual(['approval', 'activation']);
  });

  test('administrative areas: compare and publish on the version page', async ({ page }) => {
    let published: unknown = null;
    await stub(page, everything, { '/geography/versions/.*/publication$': (r) => { published = r.request().postDataJSON(); return r.fulfill({ json: { ...version, status: 'PUBLISHED' } }); } });
    await signIn(page);
    await page.goto('/administrative-areas');
    await page.getByRole('link', { name: 'Open' }).first().click();
    await expect(page.getByText('Added: CE')).toBeVisible();
    await page.getByLabel('Approval reference').fill('approval:geo');
    await page.getByRole('button', { name: 'Publish' }).click();
    expect(published).toEqual({ approvalRef: 'approval:geo' });
  });

  test('code sets: review impact and publish on the release page', async ({ page }) => {
    let published: unknown = null;
    await stub(page, everything, { '/terminology/releases/.*/publication$': (r) => { published = r.request().postDataJSON(); return r.fulfill({ json: { ...release, status: 'PUBLISHED' } }); } });
    await signIn(page);
    await page.goto(`/code-sets/records/${ID}`);
    await expect(page.getByText('Added: 1-1')).toBeVisible();
    const publish = page.getByRole('button', { name: 'Publish' });
    await expect(publish).toBeDisabled();
    await page.getByLabel('Approval reference').fill('approval:cs');
    await publish.click();
    expect(published).toEqual({ approvalRef: 'approval:cs' });
  });

  test('code sets: rollback is offered only on the active release; areas report lists unmapped facilities', async ({ page }) => {
    await stub(page, everything, { [`/terminology/releases/${ID}$`]: (r) => r.fulfill({ json: { ...release, status: 'ACTIVE' } }),
      '/geography/report$': (r) => r.fulfill({ json: { versions: [version], unmappedFacilities: 1, unmappedFacilityRefs: ['fac-unmapped-1'] } }) });
    await signIn(page);
    await page.goto(`/code-sets/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Roll back' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Publish' })).toHaveCount(0);
    await page.goto('/administrative-areas/reports');
    await expect(page.getByRole('link', { name: 'fac-unmapped-1' })).toBeVisible();
  });

  test('code sets: an imported release offers publish but no rollback', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto(`/code-sets/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Publish' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Roll back' })).toHaveCount(0);
  });

  test('server refusals are explained in plain language and keep the page usable', async ({ page }) => {
    await stub(page, ['audit-trail.read', 'audit-trail.report.read'], { '/audit/verification$': (r) => r.fulfill({ status: 403, json: { error: 'FORBIDDEN', reason: 'STEP_UP_REQUIRED' } }) });
    await signIn(page);
    await page.goto('/audit-trail');
    await page.getByRole('button', { name: 'Verify the record' }).click();
    await expect(page.getByRole('region', { name: 'Verify the record' }).getByRole('alert')).toContainText('two-step sign-in');
    await expect(page.getByRole('button', { name: 'Verify the record' })).toBeEnabled();
  });

  test('audit evidence export: own request cannot be approved here, approved export downloads', async ({ page }) => {
    const exp = (state: string, requestedBy: string, exportId: string) => ({ exportId, recipientRef: 'regulator:1', periodStart: '2026-01-01T00:00:00Z', periodEnd: '2026-02-01T00:00:00Z', firstSeq: 1, lastSeq: 7, chainHeadSeq: 7, chainHeadHash: 'c'.repeat(64), contentHash: 'a'.repeat(64), requestedBy, state, decidedBy: state === 'APPROVED' ? 'other' : null, approvalRef: null });
    await stub(page, ['audit-trail.read', 'audit-trail.report.read', 'audit-trail.export.request', 'audit-trail.export.decide'], {
      '/audit/exports$': (r) => r.fulfill({ json: [exp('REQUESTED', 'tester', ID), exp('APPROVED', 'other', '22222222-2222-4222-8222-222222222222')] }),
      '/api/v1/foundation/audit/exports/[0-9a-f-]{36}/download$': (r) => r.fulfill({ status: 200, contentType: 'text/csv', body: 'seq,hash\n1,abc\n' }),
    });
    await signIn(page);
    await page.goto('/audit-trail/reports');
    await expect(page.getByRole('heading', { name: 'Evidence exports' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve' })).toHaveCount(0);
    const download = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download' }).click();
    expect((await download).suggestedFilename()).toMatch(/^audit-evidence-.*\.csv$/);
  });

  test('conflict and unavailable responses are not shown as success', async ({ page }) => {
    await stub(page, everything, { '/access/grants/.*/decision$': (r) => r.fulfill({ status: 409, json: { error: 'CONFLICT', reason: 'INVALID_STATE_APPROVED' } }) });
    await signIn(page);
    await page.goto(`/team-access/records/${ID}`);
    await page.getByLabel('Approval reference').fill('approval:1');
    await page.getByRole('button', { name: 'Approve' }).click();
    await expect(page.getByRole('alert')).toContainText('conflicts with the current state');
    await expect(page.getByText('Done.')).toHaveCount(0);
  });

  test('audit and security record pages show the selected entry', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/audit-trail/records/7');
    await expect(page.getByRole('heading', { level: 2, name: 'Viewed access grants' })).toBeVisible();
    await page.goto('/account-security/records/3');
    await expect(page.getByRole('heading', { level: 2, name: 'Session ended' })).toBeVisible();
    await page.goto('/account-security/records/999');
    await expect(page.getByRole('alert')).toContainText('not found');
  });

  test('code set record shows the publication history with approval references', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto(`/code-sets/records/${ID}`);
    await expect(page.getByRole('heading', { level: 2, name: 'Publication history' })).toBeVisible();
    await expect(page.getByText('approval:pub-1')).toBeVisible();
  });

  test('account register lists accounts in plain language and opens the account history', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/account-security');
    const row = page.getByRole('row', { name: /user-7/ });
    await expect(row).toContainText('Suspended');
    await expect(row).toContainText('Enrolled');
    await row.getByRole('link').click();
    await expect(page).toHaveURL(/\/account-security\/records\/account-user-7$/);
    await expect(page.getByRole('heading', { level: 2, name: 'Account history' })).toBeVisible();
    await expect(page.getByText('device-1')).toBeVisible();
  });

  test('grant record shows the decision history with approval references', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto(`/team-access/records/${ID}`);
    await expect(page.getByRole('heading', { level: 2, name: 'Decision history' })).toBeVisible();
    await expect(page.getByText('approval:history-1')).toBeVisible();
  });

  test('personal account is separate from security administration', async ({ page }) => {
    let enrol = 0;
    await stub(page, [], { '/identity/mfa-enrollments$': (r) => { enrol++; return r.fulfill({ json: {} }); } }, []);
    await signIn(page);
    await sidebar(page).getByRole('link', { name: 'My account' }).click();
    await expect(page).toHaveURL(/\/account$/);
    await page.getByRole('button', { name: 'Enrol my sign-in verification' }).click();
    await expect(page.getByText('Done.')).toBeVisible();
    expect(enrol).toBe(1);
    await page.goto('/account-security');
    await expect(page.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();
  });
});

const AREAS_TO_CRAWL = ['/overview', '/account', '/administrative-areas', '/facilities', '/code-sets', '/team-access', '/account-security', '/audit-trail'];
const crawl = [...AREAS_TO_CRAWL, ...['/administrative-areas', '/facilities', '/code-sets', '/team-access', '/account-security', '/audit-trail'].flatMap((b) => [`${b}/reports`, `${b}/records/${ID}`])];

test.describe('language, codes and layout', () => {
  for (const lang of ['en', 'fr'] as const) {
    test(`every page renders in ${lang.toUpperCase()} without codes, raw keys or raw role ids`, async ({ page }) => {
      await stub(page, everything);
      await signIn(page);
      if (lang === 'fr') await page.getByRole('button', { name: 'FR' }).click();
      for (const p of crawl) {
        await page.goto(p);
        await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
        const text = await page.locator('body').innerText();
        expect(text, p).not.toMatch(CODE);
        expect(text, p).not.toMatch(/\b(nav|desc|group)\.[a-zA-Z]+/);
        expect(text, p).not.toMatch(/\b(security_admin|tenant_admin|registry_steward|facility_registrar)\b/);
        expect(await page.evaluate(() => document.documentElement.lang)).toBe(lang);
        expect(await page.title(), p).not.toMatch(CODE);
        expect(new URL(page.url()).pathname + new URL(page.url()).search).not.toMatch(CODE);
      }
    });
  }

  // These tests load 8 full pages and take full-page screenshots; on a loaded 2-core runner one of them occasionally stalls (it never
  // reproduces alone, 320 repeated loads in isolation had no stall). Retrying the same unchanged assertions is a runner-load workaround, not a weaker test.
  test.describe.configure({ retries: 2 });
  const sizes = [360, 390, 768, 1024, 1280, 1440];
  for (const width of sizes) {
    test(`no sideways scrolling or clipping at ${width}px in English and French`, async ({ page }) => {
      test.slow(); // eight full page loads and screenshots: allow triple time on a busy runner; every assertion is unchanged
      mkdirSync('test-results/screenshots', { recursive: true });
      await page.setViewportSize({ width, height: 900 });
      await stub(page, everything);
      await signIn(page);
      for (const lang of ['en', 'fr'] as const) {
        await page.getByRole('button', lang === 'fr' ? { name: 'FR' } : { name: 'EN' }).or(page.getByRole('button', { name: 'Menu' })).first().click().catch(() => {});
        if (lang === 'fr') { if (width < 1024) { await page.getByRole('button', { name: 'Close menu' }).click().catch(() => {}); } }
        for (const p of ['/overview', '/team-access', `/facilities/records/${ID}`, '/code-sets/reports']) {
          // The heading assertion below proves the page rendered; not waiting for the window load event keeps a busy runner from hanging here.
          await page.goto(p, { waitUntil: 'domcontentloaded' });
          if (lang === 'fr') await page.evaluate(() => localStorage.setItem('medisentria.lang', 'fr'));
          await page.reload({ waitUntil: 'domcontentloaded' });
          await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
          expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), `${p} ${width} ${lang}`).toBe(true);
          if (p === '/team-access' || p === '/overview') await page.screenshot({ path: `test-results/screenshots/${p.slice(1)}-${width}-${lang}.png`, fullPage: true });
        }
      }
    });
  }

  test('drawer: opens from the button, traps focus, closes with Escape and returns focus', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 800 });
    await stub(page, everything);
    await signIn(page);
    const menu = page.getByRole('button', { name: 'Menu' });
    await expect(sidebar(page).getByRole('link', { name: 'Overview' })).toBeHidden();
    await menu.click();
    await expect(page.getByRole('dialog', { name: 'Main navigation' })).toBeVisible();
    for (let i = 0; i < 30; i++) {
      await page.keyboard.press('Tab');
      expect(await page.evaluate(() => !!document.activeElement?.closest('#mc-side')), 'focus stays in the drawer').toBe(true);
    }
    await page.keyboard.press('Escape');
    await expect(sidebar(page).getByRole('link', { name: 'Overview' })).toBeHidden();
    await expect(menu).toBeFocused();
    await menu.click();
    await page.getByRole('dialog', { name: 'Main navigation' }).getByRole('link', { name: 'Audit trail' }).click();
    await expect(page).toHaveURL(/\/audit-trail$/);
    await expect(sidebar(page).getByRole('link', { name: 'Audit trail' })).toBeHidden();
    await expect(page.locator('#page-title')).toBeFocused();
  });

  test('skip link, one h1 per page and a single current item in the menu', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto(`/facilities/records/${ID}`);
    await page.keyboard.press('Tab');
    await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
    await expect(page.locator('h1')).toHaveCount(1);
    await expect(sidebar(page).locator('[aria-current="page"]')).toHaveCount(1);
    await expect(sidebar(page).getByRole('link', { name: 'Health facilities' })).toHaveAttribute('aria-current', 'page');
  });

  test('breadcrumbs follow the route and the sensitive record never appears in the title', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto(`/facilities/records/${ID}`);
    const crumbs = page.getByRole('navigation', { name: 'Breadcrumb' });
    await expect(crumbs.getByRole('link', { name: 'Overview' })).toHaveAttribute('href', '/overview');
    await expect(crumbs.getByRole('link', { name: 'Health facilities' })).toHaveAttribute('href', '/facilities');
    await expect(crumbs.locator('[aria-current="page"]')).toHaveText('FAC-DEMO-1');
    expect(await page.title()).not.toContain('FAC-DEMO-1');
  });

  test('print view hides navigation and marks synthetic output', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/facilities/reports');
    await page.emulateMedia({ media: 'print' });
    await expect(sidebar(page)).toBeHidden();
    await expect(page.getByRole('navigation', { name: 'Breadcrumb' })).toBeHidden();
  });
});

test.describe('review findings', () => {
  test('an invalid or revoked session returns to sign-in with an explanation; an unreachable server does not', async ({ page }) => {
    await stub(page, everything, { '/access/me$': (r) => r.fulfill({ status: 403, json: { error: 'FORBIDDEN', reason: 'SESSION_REVOKED' } }) });
    await page.goto('/sign-in');
    await page.getByLabel('Access token').fill(jwt('tester'));
    await page.getByRole('button', { name: 'Continue' }).click();
    await expect(page).toHaveURL(/\/sign-in/);
    await expect(page.getByText('Your session has ended or is no longer valid')).toBeVisible();
    expect(await page.evaluate(() => sessionStorage.getItem('medisentria.token'))).toBeNull();
  });

  test('expired token (401) also returns to sign-in', async ({ page }) => {
    await stub(page, everything, { '/access/me$': (r) => r.fulfill({ status: 401, json: {} }) });
    await page.goto('/sign-in');
    await page.getByLabel('Access token').fill(jwt('tester'));
    await page.getByRole('button', { name: 'Continue' }).click();
    await expect(page).toHaveURL(/\/sign-in/);
  });

  test('a down server keeps the token but says so', async ({ page }) => {
    await stub(page, everything, { '/access/me$': (r) => r.abort('connectionrefused') });
    await page.goto('/sign-in');
    await page.getByLabel('Access token').fill(jwt('tester'));
    await page.getByRole('button', { name: 'Continue' }).click();
    await expect(page.getByRole('alert').filter({ hasText: 'could not be reached' })).toBeVisible();
    expect(await page.evaluate(() => sessionStorage.getItem('medisentria.token'))).not.toBeNull();
  });

  test('a failed list is an error with a retry, never "nothing to show"', async ({ page }) => {
    let calls = 0;
    await stub(page, everything, { '/terminology/releases$': (r) => { calls++; return calls === 1 ? r.fulfill({ status: 503, json: { error: 'UNAVAILABLE', reason: 'X' } }) : r.fulfill({ json: [release] }); } });
    await signIn(page);
    await page.goto('/code-sets');
    await expect(page.getByRole('alert').filter({ hasText: 'not available' })).toBeVisible();
    await expect(page.getByText('Nothing to show yet.')).toHaveCount(0);
    await page.getByRole('button', { name: 'Try again' }).click();
    await expect(page.getByRole('link', { name: 'Open' }).first()).toBeVisible();
  });

  test('facility report failure is shown, not dropped', async ({ page }) => {
    await stub(page, everything, { '/facilities/report$': (r) => r.fulfill({ status: 500, json: {} }) });
    await signIn(page);
    await page.goto('/facilities/reports');
    await expect(page.getByRole('alert').filter({ hasText: 'not available' })).toBeVisible();
  });

  test('a retry after a lost response reuses the same request identifier; new content gets a new one', async ({ page }) => {
    const ids: string[] = []; let n = 0;
    await stub(page, everything, { '/access/grants$': (r) => {
      if (r.request().method() !== 'POST') return r.fulfill({ json: [] });
      ids.push(r.request().postDataJSON().requestId); n++;
      return n === 1 ? r.abort('connectionreset') : r.fulfill({ json: grant });
    } });
    await signIn(page);
    await page.goto('/team-access');
    await page.getByLabel('Person (account ID)').fill('new.user');
    await page.getByLabel('Starts').fill('2026-01-01T00:00');
    await page.getByLabel('Ends').fill('2026-02-01T00:00');
    await page.getByRole('button', { name: 'Request access' }).click();
    await expect(page.getByRole('alert')).toContainText('Could not reach the server');
    await page.getByRole('button', { name: 'Request access' }).click();
    await expect(page.getByText('Done.').first()).toBeVisible();
    expect(ids).toHaveLength(2);
    expect(ids[1]).toBe(ids[0]);
    // after success, a new submission is a new request
    await page.getByLabel('Person (account ID)').fill('another.user');
    await page.getByRole('button', { name: 'Request access' }).click();
    await expect.poll(() => ids.length).toBe(3);
    expect(ids[2]).not.toBe(ids[0]);
  });

  test('field identifiers are unique on every page', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    for (const p of crawl) {
      await page.goto(p);
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      const dupes = await page.evaluate(() => { const seen = new Map<string, number>(); document.querySelectorAll('[id]').forEach((e) => seen.set(e.id, (seen.get(e.id) ?? 0) + 1)); return [...seen].filter(([, c]) => c > 1).map(([id]) => id); });
      expect(dupes, p).toEqual([]);
    }
    await page.goto('/account-security');
    for (const label of ['Person (account ID)']) {
      const inputs = page.getByLabel(label);
      await expect(inputs.first()).toBeVisible(); // wait for the forms to load before counting them
      for (let i = 0; i < await inputs.count(); i++) await expect(inputs.nth(i)).toBeVisible();
      expect(await inputs.count()).toBeGreaterThan(1);
    }
  });

  test('French workflow shows translated headings, actions, reasons and events', async ({ page }) => {
    await stub(page, everything, {
      '/audit/register$': (r) => r.fulfill({ json: { items: [{ ...auditRow, decision: 'DENY', reasonCode: 'STEP_UP_REQUIRED', action: 'FACILITY_APPROVE' }], nextBeforeSeq: null } }),
      '/geography/units$': (r) => r.fulfill({ json: [{ level: 'REGION', code: 'CE', name: 'Centre', parentCode: null }] }),
    });
    await signIn(page);
    await page.getByRole('button', { name: 'FR' }).click();
    await page.goto('/audit-trail');
    await expect(page.getByText('Formation sanitaire approuvée')).toBeVisible();
    await expect(page.getByText(/connexion récente en deux étapes/)).toBeVisible();
    await page.goto('/account-security');
    await expect(page.getByText('Session terminée').first()).toBeVisible();
    await page.goto('/administrative-areas');
    await page.locator('section[aria-label="Afficher les zones au"] input[type=date]').fill('2026-06-01');
    await page.getByRole('button', { name: 'Afficher' }).click();
    await expect(page.getByRole('columnheader', { name: 'Niveau' })).toBeVisible();
    await expect(page.getByRole('columnheader', { name: 'Nom' })).toBeVisible();
    await expect(page.getByRole('columnheader', { name: 'Zone parente' })).toBeVisible();
  });

  test('server refusal reasons are explained in the chosen language', async ({ page }) => {
    await stub(page, everything, { '/facilities/.*/approval$': (r) => r.fulfill({ status: 422, json: { error: 'REJECTED', reason: 'UNRESOLVED_DUPLICATE' } }) });
    await signIn(page);
    await page.goto(`/facilities/records/${ID}`);
    await page.getByRole('button', { name: 'Approve' }).click();
    await expect(page.getByRole('alert')).toContainText('a possible duplicate must be resolved first');
    await page.getByRole('button', { name: 'FR' }).click();
    await page.getByRole('button', { name: 'Approuver' }).click();
    await expect(page.getByRole('alert')).toContainText('un doublon possible doit d’abord être résolu');
  });
});

test.describe('accessibility scan (automated; not a full conformance claim)', () => {
  for (const lang of ['en', 'fr'] as const) {
    test(`no serious or critical violations across key pages in ${lang.toUpperCase()}`, async ({ page }) => {
      await stub(page, everything);
      await signIn(page);
      if (lang === 'fr') await page.getByRole('button', { name: 'FR' }).click();
      for (const p of ['/overview', '/team-access', `/team-access/records/${ID}`, '/facilities', '/code-sets', '/administrative-areas/reports', '/account-security', '/audit-trail']) {
        await page.goto(p);
        await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
        const result = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa']).analyze();
        expect(result.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical').map((v) => `${p}: ${v.id}`)).toEqual([]);
      }
    });
  }
});

test.describe('surveillance pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const signal = { signalId: ID, evidenceRef: 'evidence:1', sourceVersion: 'v1', patientLink: 'link:1', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'A00', eventTime: '2026-01-02T10:00:00Z',
    state: 'CANDIDATE', classification: null, reasonCode: null, ingestedBy: 'officer', ingestedAt: '2026-01-02T11:00:00Z', notificationId: null, notificationState: null };
  const notification = { notificationId: ID, signalId: ID, recipientRef: 'authority:d1', legalBasis: 'basis', deadline: '2026-01-03T10:00:00Z', version: 1, state: 'SENT', route: 'FACILITY', receiptRef: null, overdue: true };
  const EP2 = '00000000-0000-4000-8000-0000000000e2';
  const episode = { episodeId: ID, patientLink: 'link:1', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'A00', signalIds: [ID], derivedClassification: 'CONFIRMED',
    correctedClassification: 'CONFIRMED', correctionReason: 'LAB_REVIEW', effectiveClassification: 'CONFIRMED' };
  const caps = ['surveillance.cases.read', 'surveillance.cases.report.read', 'surveillance.cases.review', 'surveillance.notifications.read', 'surveillance.notifications.report.read', 'surveillance.notifications.receipt'];
  const handlers = {
    '/api/v1/surveillance/signals$': (r: Route) => r.fulfill({ json: [signal] }),
    '/api/v1/surveillance/policies$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/signals/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: signal }),
    '/api/v1/surveillance/signals/[0-9a-f-]{36}/person$': (r: Route) => r.fulfill({ json: { status: 'REGISTERED', writtenDifferently: [{ signalId: '77777777-7777-4777-8777-777777777777', conditionCode: 'A00', eventTime: '2026-03-01T08:00:00Z', episodeId: null }], sameEpisodeAdvised: true } }),
    '/api/v1/surveillance/notifications$': (r: Route) => r.fulfill({ json: [notification] }),
    '/api/v1/surveillance/notifications/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: notification }),
    '/api/v1/surveillance/report$': (r: Route) => r.fulfill({ json: { signalsPendingClassification: 1, quarantined: 0, classified: 0, averageIngestionLatencyMinutes: null, notificationsAcknowledgedOnTime: 0, notificationsAwaitingReceipt: 0, notificationsOverdue: 1, notificationsEscalated: 0 } }),
    '/api/v1/surveillance/work$': (r: Route) => r.fulfill({ json: [
      { kind: 'NOTIFICATION', id: ID, facilityRef: ID, officialCode: 'SYN-A', recipientRef: 'authority:d1', period: null, deadline: '2026-01-02T09:00:00Z', overdue: true },
      { kind: 'FACILITY_REPORT', id: ID, facilityRef: ID, officialCode: 'SYN-B', recipientRef: null, period: '2026-01', deadline: '2099-02-10T09:00:00Z', overdue: false }] }),
    '/api/v1/surveillance/sources$': (r: Route) => r.fulfill({ json: { asOf: '2026-01-03T09:00:00Z', activeFacilities: 3, neverSent: 1, withReportsOverdue: 0, withGaps: 1, gaps: [{ facilityRef: ID, officialCode: 'SYN-B', lastSignalAt: null, reportsOverdue: 0 }] } }),
    '/api/v1/surveillance/episodes$': (r: Route) => { // filters like the server
      const q = new URL(r.request().url()).searchParams, status = q.get('status'), text = q.get('search')?.toLowerCase();
      return r.fulfill({ json: [episode, { ...episode, episodeId: EP2, conditionCode: 'B54', patientLink: 'link:2', effectiveClassification: 'PROBABLE', derivedClassification: 'PROBABLE', correctedClassification: null, correctionReason: null }].filter((e) => (!status || e.effectiveClassification === status) && (!text || e.conditionCode.toLowerCase().includes(text) || e.patientLink.toLowerCase().includes(text))) });
    },
    '/api/v1/surveillance/episodes/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: episode }),
    '/api/v1/surveillance/episode-report$': (r: Route) => r.fulfill({ json: { episodesByEffectiveClassification: { CONFIRMED: 2 }, episodesWithoutActiveSignals: 0, corrected: 1 } }),
    '/api/v1/episodes/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: [{ episodeId: ID, actor: 'clerk-1', command: { eventId: ID, revision: 1, codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: 'A00', recordedClassification: 'SUSPECTED', evidenceRef: ID, retracted: false } }] }),
    '/api/v1/snapshot$': (r: Route) => r.fulfill({ json: { counts: [{ codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: 'A00', recordedCases: 3, recordedConfirmedClassifications: 1 }], evidenceStatus: 'VALID' } }),
  };
  test('a correction owed to an authority is listed, sent and stays open until its receipt', async ({ page }) => {
    let c: Record<string, unknown> = { correctionId: EP2, notificationId: ID, signalId: ID, conditionCode: 'A00', recipientRef: 'authority:d1', kind: 'WITHDRAWN', classification: null, reasonCode: 'SOURCE_RETRACTED', state: 'TO_SEND', route: null, receiptRef: null, createdBy: 'reviewer-1', createdAt: '2026-01-03T09:00:00Z' };
    const sent: unknown[] = [];
    await stub(page, [...caps, 'surveillance.notifications.send'], { ...handlers, '/api/v1/surveillance/notification-corrections$': (r: Route) => r.fulfill({ json: [c] }),
      '/api/v1/surveillance/notification-corrections/[0-9a-f-]{36}/dispatch$': (r: Route) => { sent.push(r.request().postDataJSON()); c = { ...c, state: 'SENT', route: 'FACILITY' }; return r.fulfill({ json: c }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/notifications');
    const list = page.getByRole('table', { name: 'Corrections to send' });
    await expect(list).toContainText('Case withdrawn');
    await list.getByRole('link', { name: 'Open' }).click();
    await page.getByRole('button', { name: 'Mark correction as sent' }).click();
    await expect(page.getByRole('table', { name: 'Corrections of this notification' })).toContainText('Sent, no receipt yet');
    await expect(page.getByRole('button', { name: 'Record receipt of the correction' })).toBeDisabled();
    expect(sent).toEqual([{ route: 'FACILITY' }]);
  });
  test('automatic notifications are proposed by one person and approved by another; sending without a check carries a warning', async ({ page }) => {
    const row = (kind: string, mode: string, state: string, n: number) => ({ settingId: `00000000-0000-4000-8000-0000000000f${n}`, kind, codeSystem: kind === 'RULE' ? 'ICD-10-WHO' : null, codeVersion: kind === 'RULE' ? '2019' : null, diseaseCode: kind === 'RULE' ? 'A00' : null, mode, recipientRef: 'authority:national', proposedBy: 'reviewer-1', state, decidedBy: null, inForce: state === 'APPROVED' });
    const rows = [row('RECIPIENT', 'AUTOMATIC', 'APPROVED', 1)]; const posted: Record<string, unknown>[] = [], decided: unknown[] = [];
    await stub(page, [...caps, 'surveillance.cases.policies.propose', 'surveillance.cases.policies.decide'], { ...handlers,
      '/api/v1/surveillance/notification-settings$': (r: Route) => { if (r.request().method() === 'POST') { posted.push(r.request().postDataJSON()); rows.unshift(row('RULE', 'PREPARE_AND_SEND', 'PROPOSED', 2)); return r.fulfill({ json: rows[0] }); } return r.fulfill({ json: rows }); },
      '/api/v1/surveillance/notification-settings/[0-9a-f-]{36}/decision$': (r: Route) => { decided.push(r.request().postDataJSON()); return r.fulfill({ status: 422, json: { error: 'REJECTED', reason: 'SELF_APPROVAL' } }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    const part = page.getByRole('region', { name: 'Automatic notifications', exact: true }).first();
    await expect(part.getByRole('table')).toContainText('Sent by the system');
    await part.getByLabel('Disease code').fill('A00');
    await part.getByLabel('What the system does').selectOption('PREPARE_AND_SEND');
    await expect(part.getByText('Nobody will check these notifications before they leave.')).toBeVisible();
    await part.getByLabel('Recipient', { exact: true }).fill('authority:national');
    await part.getByRole('button', { name: 'Propose for this disease' }).click();
    await expect(part.getByRole('table')).toContainText('Prepares and sends it');
    expect(posted[0]).toMatchObject({ kind: 'RULE', mode: 'PREPARE_AND_SEND', diseaseCode: 'A00', recipientRef: 'authority:national' });
    await expect(part.getByRole('button', { name: 'Approve' })).toBeDisabled();
    await part.getByLabel('Approval reference').fill('approval:1');
    await part.getByRole('button', { name: 'Approve' }).click();
    await expect(part.getByText('you cannot approve your own request')).toBeVisible();
    expect(decided).toEqual([{ decision: 'APPROVE', approvalRef: 'approval:1' }]);
  });
  test('a draft prepared by the system says so, and why the system could not send it or prepare it', async ({ page }) => {
    const draft = { ...notification, state: 'DRAFT', route: null, overdue: false, preparedBySystem: true, sentBy: null, heldBackReason: 'NOTIFICATION_SENDING_NOT_CONFIGURED', withdrawnReason: null };
    await stub(page, [...caps, 'surveillance.overview.read', 'surveillance.notifications.send'], { ...handlers,
      '/api/v1/surveillance/notifications/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: draft }), '/api/v1/surveillance/notifications$': (r: Route) => r.fulfill({ json: [draft] }),
      '/api/v1/surveillance/signals/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { ...signal, state: 'CLASSIFIED', classification: 'CONFIRMED', notificationProblem: 'RECIPIENT_NOT_APPROVED' } }),
      '/api/v1/surveillance/work$': (r: Route) => r.fulfill({ json: [
        { kind: 'NOTIFICATION_NOT_PREPARED', id: ID, facilityRef: ID, officialCode: 'SYN-A', recipientRef: null, period: null, deadline: '2099-01-02T09:00:00Z', overdue: false, reason: 'RECIPIENT_NOT_APPROVED' },
        { kind: 'CORRECTION', id: EP2, facilityRef: ID, officialCode: 'SYN-A', recipientRef: 'authority:d1', period: null, deadline: null, overdue: false, since: '2026-01-02T09:00:00Z', status: 'FAILED', reason: 'NO_ANSWER', recordRef: ID }] }) });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/notifications');
    await expect(page.getByRole('table', { name: 'Notifications' })).toContainText('Prepared by the system');
    await page.goto(`/surveillance/notifications/records/${ID}`);
    await expect(page.getByText('The system prepared this draft. Check it, then send it.')).toBeVisible();
    await expect(page.getByText('sending to the authority is not set up for this organisation')).toBeVisible();
    await page.goto('/surveillance/overview');
    const work = page.getByRole('table', { name: 'Deadlines' });
    await expect(work).toContainText('Not delivered, no more automatic attempts');
    await expect(work.getByRole('link').nth(1)).toHaveAttribute('href', `/surveillance/notifications/records/${ID}`);
    await work.getByRole('link').first().click();
    await expect(page.getByText('The system could not prepare the notification for this case')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Prepare notification' })).toBeVisible();
  });
  test('a correction sent by the system shows its delivery and the receipt it refers to, and can be tried again', async ({ page }) => {
    const failed = { state: 'FAILED', attempts: 8, maxAttempts: 8, nextAttemptAt: null, reason: 'NO_ANSWER', authorityReason: null };
    let c: Record<string, unknown> = { correctionId: EP2, notificationId: ID, signalId: ID, conditionCode: 'A00', recipientRef: 'authority:d1', kind: 'RECLASSIFIED', classification: 'CONFIRMED', reasonCode: 'LAB_REVIEW', state: 'TO_SEND', route: null, receiptRef: null, createdBy: 'reviewer-1', createdAt: '2026-01-03T09:00:00Z',
      originalReceiptRef: 'NAT-77', sendingPossible: true, sentBy: 'system:notification-preparer', delivery: failed };
    const sent: unknown[] = [];
    await stub(page, [...caps, 'surveillance.notifications.send'], { ...handlers, '/api/v1/surveillance/notification-corrections$': (r: Route) => r.fulfill({ json: [c] }),
      '/api/v1/surveillance/notification-corrections/[0-9a-f-]{36}/dispatch$': (r: Route) => { sent.push(r.request().postDataJSON()); c = { ...c, delivery: { ...failed, state: 'QUEUED', attempts: 0, reason: null } }; return r.fulfill({ json: c }); } });
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/notifications/records/${ID}`);
    const part = page.getByRole('region', { name: 'Corrections of this notification', exact: true }).first();
    await expect(part).toContainText('NAT-77'); await expect(part).toContainText('The system'); await expect(part).toContainText('Not delivered, no more automatic attempts');
    await part.getByRole('button', { name: 'Try sending the correction again' }).click();
    await expect(part).toContainText('Queued to send');
    expect(sent).toEqual([{ route: 'DIRECT' }]);
  });
  test('the overview leads to work by deadline and names missing data without calling it zero', async ({ page }) => {
    await stub(page, [...caps, 'surveillance.overview.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/overview');
    const work = page.getByRole('table', { name: 'Deadlines' });
    await expect(work.getByRole('row')).toHaveCount(3);
    await expect(work.getByRole('row').nth(1)).toContainText('Overdue');
    await expect(work.getByRole('link')).toHaveCount(1); // no link to a report this person may not read
    await expect(page.getByText('This does not mean they have no cases.')).toBeVisible();
    await expect(page.getByRole('table', { name: 'Missing data' }).getByRole('row').filter({ hasText: 'SYN-B' })).toContainText('Nothing received');
    await work.getByRole('link', { name: 'Open' }).click();
    await expect(page).toHaveURL(new RegExp(`/surveillance/notifications/records/${ID}$`));
  });
  test('episode register filters, opens an episode at a friendly address and shows its recorded evidence', async ({ page }) => {
    await stub(page, [...caps, 'surveillance.overview.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    await expect(page.getByRole('heading', { name: 'Episode register' })).toHaveCount(0); // the case page is unchanged
    await page.goto('/surveillance/overview');
    const reg = page.getByRole('table', { name: 'Episode register' });
    await expect(reg.getByRole('row')).toHaveCount(3);
    await page.getByLabel('Current classification').selectOption('PROBABLE');
    await expect(reg.getByRole('row')).toHaveCount(2);
    await expect(reg).toContainText('B54');
    await page.getByLabel('Current classification').selectOption('');
    expect(new URL(page.url()).search).toBe('');
    await page.getByLabel('Condition or person link').fill('a00');
    await page.getByLabel('Condition or person link').press('Enter');
    await expect(reg.getByRole('row')).toHaveCount(2);
    await reg.getByRole('link', { name: 'Open episode' }).click();
    await expect(page).toHaveURL(new RegExp(`/surveillance/overview/records/${ID}$`));
    await expect(page.getByText('LAB_REVIEW')).toBeVisible();
    await expect(page.getByRole('table', { name: 'Recorded evidence history' })).toContainText('clerk-1');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a reviewer states how severe a case is and asks for a correction, on a phone too', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const sent: Record<string, unknown>[] = [];
    let view: { severity: string | null; severityBy: string | null; severityAt: string | null; messages: unknown[] } = { severity: null, severityBy: null, severityAt: null, messages: [] };
    await stub(page, caps, { ...handlers, '/api/v1/surveillance/signals/[0-9a-f-]{36}/follow-up$': (r: Route) => r.fulfill({ json: view }),
      '/api/v1/surveillance/signals/[0-9a-f-]{36}/severity$': (r: Route) => { sent.push(r.request().postDataJSON()); view = { ...view, severity: 'SEVERE', severityBy: 'reviewer-1', severityAt: '2026-01-03T09:00:00Z' }; return r.fulfill({ json: view }); },
      '/api/v1/surveillance/signals/[0-9a-f-]{36}/correction-requests$': (r: Route) => { sent.push(r.request().postDataJSON()); view = { ...view, messages: [{ messageId: ID, signalId: ID, conditionCode: 'A00', kind: 'CORRECTION_REQUEST', reasonCode: 'WRONG_DATE', sentBy: 'reviewer-1', sentAt: '2026-01-03T09:00:00Z', outcome: null, sentByMe: true }] }; return r.fulfill({ json: view }); } });
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/cases/records/${ID}`);
    const panel = page.getByRole('region', { name: 'Severity and messages', exact: true });
    await expect(panel.getByText('Not stated yet')).toBeVisible();
    await panel.getByLabel('Severity').selectOption('SEVERE');
    await panel.getByRole('button', { name: 'Save severity' }).click();
    await expect(panel.getByText(/Severe · reviewer-1/)).toBeVisible();
    await panel.getByLabel('What is wrong').fill('WRONG_DATE');
    await panel.getByRole('button', { name: 'Ask for a correction' }).click();
    await expect(panel.getByText('Waiting', { exact: true })).toBeVisible();
    await expect(panel.getByRole('button', { name: 'Send answer' })).toHaveCount(0); // the reviewer never answers for the source
    expect(sent[0]).toEqual({ severity: 'SEVERE' }); expect(sent[1]).toMatchObject({ reasonCode: 'WRONG_DATE' });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });
  test('the reporting side answers a correction request and marks a notice as seen', async ({ page }) => {
    const sent: unknown[] = [];
    const m = (kind: string, messageId: string) => ({ messageId, signalId: ID, conditionCode: 'A00', kind, reasonCode: 'WRONG_DATE', sentBy: 'reviewer-1', sentAt: '2026-01-03T09:00:00Z', outcome: null, sentByMe: false });
    const view = { severity: null, severityBy: null, severityAt: null, messages: [m('CORRECTION_REQUEST', ID), m('CASE_WITHDRAWN', EP2)] };
    await stub(page, [...caps, 'surveillance.cases.ingest'], { ...handlers, '/api/v1/surveillance/case-messages$': (r: Route) => r.fulfill({ json: view.messages }), '/api/v1/surveillance/signals/[0-9a-f-]{36}/follow-up$': (r: Route) => r.fulfill({ json: view }),
      '/api/v1/surveillance/case-messages/[0-9a-f-]{36}/answer$': (r: Route) => { sent.push(r.request().postDataJSON()); return r.fulfill({ json: view }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    const list = page.getByRole('table', { name: 'Messages waiting for an answer' });
    await expect(list.getByRole('row')).toHaveCount(3);
    await list.getByRole('link', { name: 'Open' }).first().click();
    const panel = page.getByRole('region', { name: 'Severity and messages', exact: true });
    await panel.getByRole('button', { name: 'Mark as seen' }).click();
    await expect.poll(() => sent.length).toBe(1);
    await panel.getByLabel('Reference of the corrected evidence').fill('evidence:2');
    await panel.getByRole('button', { name: 'Send answer' }).click();
    await expect.poll(() => sent).toEqual([{ outcome: 'SEEN' }, { outcome: 'CORRECTED', evidenceRef: 'evidence:2' }]);
  });
  test('an approver sees the scope of the access, and a notification names its condition and version', async ({ page }) => {
    await stub(page, [...caps, 'team-access.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/team-access/records/${ID}`);
    await expect(page.locator('dt', { hasText: /^Scope$/ })).toBeVisible();
    await page.goto(`/surveillance/notifications/records/${ID}`);
    await expect(page.getByText('A00 (ICD-10-WHO 2019)')).toBeVisible();
    await expect(page.locator('dt', { hasText: 'Notification version' })).toBeVisible();
  });
  test('the case report sends the chosen period for signals and episodes', async ({ page }) => {
    await stub(page, caps, handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases/reports');
    const asked = page.waitForRequest((r) => /\/episode-report\?from=2026-01-01$/.test(r.url()));
    await page.getByLabel('Count from').fill('2026-01-01');
    await asked;
    await expect(page.getByRole('table', { name: /Episode/ })).toBeVisible();
  });
  test('a case shows whether the person is registered and points to the same person written differently', async ({ page }) => {
    await stub(page, caps, handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/cases/records/${ID}`);
    await expect(page.getByText('Person is registered')).toBeVisible();
    await expect(page.getByText('Check whether they are one episode:')).toBeVisible();
    await expect(page.getByRole('link', { name: /^A00 · / })).toHaveAttribute('href', /77777777/);
  });
  const evidence = { status: 'AMENDED', conflictsWithClassification: true, conflictingResults: true, conflictingCases: ['77777777-7777-4777-8777-777777777777'], reviewNeeded: true, basis: 'basis1',
    results: [{ resultId: ID, testCode: 'MAL-RDT', version: 1, state: 'SUPERSEDED', interpretation: 'POSITIVE', value: 'seen', methodCode: 'RDT', receivedAt: '2026-01-02T08:00:00Z', verifiedAt: '2026-01-02T09:00:00Z', cited: true, changed: [] },
      { resultId: ID, testCode: 'MAL-RDT', version: 2, state: 'VERIFIED', interpretation: 'NEGATIVE', value: 'none seen', methodCode: 'RDT', receivedAt: '2026-01-03T08:00:00Z', verifiedAt: '2026-01-03T09:00:00Z', cited: false, changed: ['interpretation', 'value'] }],
    caseRevisions: [], reviews: [] };
  const suggestion = { suggestionId: '00000000-0000-4000-8000-0000000000a1', resultId: ID, resultVersion: 1, specimenRef: 'spec:9', testCode: 'MAL-RDT', interpretation: 'POSITIVE', conditionCode: 'B50', state: 'OPEN', signalId: null, receivedAt: '2026-01-02T08:00:00Z' };
  const labLink = { linkId: '00000000-0000-4000-8000-0000000000b1', systemUri: 'http://loinc.org', testCode: '32700-7', interpretation: 'POSITIVE', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'B50', basisRef: 'basis:manual', version: 1, state: 'PROPOSED', effective: false };
  test('a case shows amended and conflicting laboratory evidence side by side and a reviewer records a decision, on a phone too', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const sent: Record<string, unknown>[] = [];
    await stub(page, caps, { ...handlers, '/api/v1/surveillance/signals/[0-9a-f-]{36}/evidence$': (r: Route) => r.fulfill({ json: evidence }),
      '/api/v1/surveillance/signals/[0-9a-f-]{36}/evidence-review$': (r: Route) => { sent.push(r.request().postDataJSON()); return r.fulfill({ json: { ...evidence, reviewNeeded: false, reviews: [{ decision: 'CASE_TO_CHANGE', reasonCode: 'REPEAT_TEST', actor: 'reviewer-1', at: '2026-01-04T09:00:00Z', current: true }] } }); } });
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/cases/records/${ID}`);
    const part = page.getByRole('region', { name: 'Evidence check' });
    await expect(part.getByText('Amended since')).toBeVisible();
    await expect(part.getByText('does not support how this case is classified', { exact: false })).toBeVisible();
    await expect(part.getByRole('link', { name: 'Open related case 1' })).toHaveAttribute('href', /77777777/);
    await expect(part.getByRole('table', { name: 'Result versions side by side' })).toContainText('Negative (changed)');
    expect(await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBeLessThanOrEqual(1);
    await part.getByLabel('Your decision on the evidence').selectOption('CASE_TO_CHANGE');
    await part.getByLabel('Reason for the decision').fill('REPEAT_TEST');
    await part.getByRole('button', { name: 'Record the review' }).click();
    await expect(part.getByRole('table', { name: 'Evidence reviews' })).toContainText('reviewer-1');
    expect(sent[0]).toMatchObject({ basis: 'basis1', decision: 'CASE_TO_CHANGE', reasonCode: 'REPEAT_TEST' });
    await expect(part.getByRole('button', { name: 'Record the review' })).toHaveCount(0);
  });
  test('an officer accepts a case suggested by a laboratory result; result values stay hidden without laboratory access', async ({ page }) => {
    const sent: Record<string, unknown>[] = [];
    await stub(page, [...caps, 'surveillance.cases.ingest'], { ...handlers, '/api/v1/surveillance/case-suggestions$': (r: Route) => r.fulfill({ json: r.request().url().includes('state=OPEN') ? [suggestion] : [] }),
      '/api/v1/surveillance/case-suggestions/[0-9a-f-]{36}/acceptance$': (r: Route) => { sent.push(r.request().postDataJSON()); return r.fulfill({ json: { ...suggestion, state: 'ACCEPTED' } }); },
      '/api/v1/surveillance/evidence-reviews$': (r: Route) => r.fulfill({ json: [{ signalId: ID, conditionCode: 'A00', eventTime: '2026-01-02T10:00:00Z', classification: 'CONFIRMED', status: 'WITHDRAWN', conflictsWithClassification: false, conflictingResults: false }] }),
      '/api/v1/surveillance/laboratory-links$': (r: Route) => r.fulfill({ json: [] }),
      '/api/v1/surveillance/signals/[0-9a-f-]{36}/evidence$': (r: Route) => r.fulfill({ json: { ...evidence, status: 'VERIFIED', conflictsWithClassification: false, conflictingResults: false, conflictingCases: [], reviewNeeded: false, results: [{ ...evidence.results[0], resultId: null, state: 'VERIFIED', interpretation: null, value: null, methodCode: null }] } }) });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    await expect(page.getByRole('table', { name: 'Cases to review after a laboratory change' })).toContainText('Withdrawn since');
    const part = page.getByRole('region', { name: 'Cases suggested by laboratory results' }).first();
    await part.getByRole('button', { name: 'Accept or dismiss' }).click();
    await part.getByLabel('Reference of the person concerned').fill('link:synthetic-9');
    await part.getByRole('button', { name: 'Accept as a candidate case' }).click();
    await expect(page).toHaveURL(/\/surveillance\/cases\/records\/[0-9a-f-]{36}$/);
    expect(sent[0]).toMatchObject({ patientLink: 'link:synthetic-9', onsetDate: null });
    await expect(page.getByText('The results themselves are shown only to people with access to laboratory results.')).toBeVisible();
  });
  test('a laboratory link waits for a second person, with a decision reference; French labels', async ({ page }) => {
    const sent: Record<string, unknown>[] = [];
    await stub(page, [...caps, 'surveillance.cases.policies.decide', 'surveillance.cases.policies.propose'], { ...handlers, '/api/v1/surveillance/case-suggestions$': (r: Route) => r.fulfill({ json: [] }), '/api/v1/surveillance/evidence-reviews$': (r: Route) => r.fulfill({ json: [] }),
      '/api/v1/surveillance/laboratory-links$': (r: Route) => r.fulfill({ json: [labLink] }),
      '/api/v1/surveillance/laboratory-links/[0-9a-f-]{36}/decision$': (r: Route) => { sent.push(r.request().postDataJSON()); return r.fulfill({ json: { ...labLink, state: 'APPROVED', effective: true } }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    await expect(page.getByRole('button', { name: 'Approve link' })).toBeDisabled();
    await page.getByLabel('Decision reference for a link').fill('CHG-9');
    await page.getByRole('button', { name: 'Approve link' }).click();
    await expect.poll(() => sent.length).toBe(1);
    expect(sent[0]).toEqual({ decision: 'APPROVE', approvalRef: 'CHG-9' });
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { name: 'Liens de laboratoire' })).toBeVisible();
  });
  test('signal and notification lists send date, status and search filters to the server; the search text stays out of the address', async ({ page }) => {
    const asked: string[] = [];
    await stub(page, [...caps, 'surveillance.overview.read'], { ...handlers, '/api/v1/surveillance/signals$': (r: Route) => { const q = new URL(r.request().url()).search; asked.push(q); return r.fulfill({ json: q.includes('RETRACTED') ? [] : [signal] }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    await page.getByLabel('From date').fill('2026-03-10');
    await page.getByLabel('To date').fill('2026-03-01'); // before the start: the start follows
    await expect(page.getByLabel('From date')).toHaveValue('2026-03-01');
    await page.getByLabel('Condition or evidence reference').fill('evidence:x');
    await page.getByLabel('Condition or evidence reference').press('Enter');
    await expect.poll(() => asked.at(-1)).toBe('?from=2026-03-01&to=2026-03-01&search=evidence%3Ax');
    expect(page.url()).toContain('from=2026-03-01'); expect(page.url()).not.toContain('evidence');
    await page.getByLabel('Show', { exact: true }).selectOption('RETRACTED');
    await expect(page.getByText('Nothing matches these filters.')).toBeVisible();
    await page.getByRole('button', { name: 'Clear filters' }).click();
    await expect.poll(() => asked.at(-1)).toBe('');
    await expect(page.getByLabel('Condition or evidence reference')).toHaveValue('');
  });
  test('surveillance overview shows the counts, looks up recorded evidence and reports the evidence snapshot', async ({ page }) => {
    await stub(page, [...caps, 'surveillance.overview.read', 'surveillance.overview.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/overview');
    await expect(page.getByRole('heading', { level: 1, name: 'Surveillance overview' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Go to case signals' })).toBeVisible();
    await page.getByLabel('Episode reference').fill(ID);
    await page.getByRole('button', { name: 'Open history' }).click();
    await expect(page).toHaveURL(new RegExp(`/surveillance/overview/records/${ID}$`));
    await expect(page.getByRole('table', { name: 'Recorded evidence history' })).toContainText('clerk-1');
    await page.goto('/surveillance/overview/reports');
    await expect(page.getByRole('table', { name: 'Recorded evidence counts' })).toContainText('A00');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a facility-scoped reader sees the overview without the tenant-wide episode counts or register', async ({ page }) => {
    const denied = (r: Route) => r.fulfill({ status: 403, json: { error: 'FORBIDDEN', reason: 'NO_ACTIVE_GRANT' } });
    await stub(page, [...caps, 'surveillance.overview.read'], { ...handlers, '/api/v1/surveillance/episode-report$': denied, '/api/v1/surveillance/episodes$': denied, '/api/v1/surveillance/episodes/[0-9a-f-]{36}$': denied });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/overview');
    await expect(page.getByRole('heading', { name: 'Signals', exact: true })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Episodes', exact: true })).toHaveCount(0);
    await expect(page.getByRole('alert')).toHaveCount(0);
    await expect(page.getByRole('heading', { name: 'Episode register' })).toHaveCount(0);
    await page.goto(`/surveillance/overview/records/${ID}`);
    await expect(page.getByRole('table', { name: 'Recorded evidence history' })).toBeVisible();
    await expect(page.getByRole('heading', { name: /^Episode · / })).toHaveCount(0);
  });
  test('a received notification shows what counts after its corrections, and keeps the first message', async ({ page }) => {
    const item = { intakeId: ID, sender: 'client-1', notificationReference: 'ref-9', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'A00', facilityOfficialCode: 'SYN-A', eventTime: '2026-01-02T10:00:00Z', classification: 'CONFIRMED', deadline: '2026-01-03T10:00:00Z', legalBasis: 'basis',
      facilityVerified: true, state: 'ACCEPTED', problems: [], correctable: true, receiptRef: 'receipt:1', receivedAt: '2026-01-02T11:00:00Z', decisionReason: null, classificationNow: 'PROBABLE', withdrawn: false, corrections: [{ number: 1, kind: 'RECLASSIFIED', classification: 'PROBABLE', receivedAt: '2026-01-04T11:00:00Z', receiptRef: 'receipt:2' }] };
    await stub(page, [...caps, 'surveillance.notifications.intake'], { ...handlers, '/api/v1/surveillance/notification-intake$': (r: Route) => r.fulfill({ json: [item, { ...item, intakeId: EP2, notificationReference: 'ref-10', classificationNow: null, withdrawn: true }] }),
      '/api/v1/surveillance/notification-intake/summary$': (r: Route) => r.fulfill({ json: { counted: 1, byClassification: { PROBABLE: 1 }, corrected: 1, withdrawn: 1, held: 0 } }) });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/notifications');
    await expect(page.getByText('1 accepted notifications count.')).toContainText('Probable: 1.');
    const table = page.getByRole('table', { name: 'Received from other systems' });
    await expect(table.getByRole('row', { name: /ref-9/ })).toContainText('Corrected'); await expect(table.getByRole('row', { name: /ref-10/ })).toContainText('Withdrawn by the sender');
    await table.getByRole('row', { name: /ref-9/ }).getByRole('button', { name: 'Show corrections' }).click();
    const history = page.getByRole('table', { name: 'Notification and its corrections' });
    await expect(history.getByRole('row').nth(1)).toContainText('Confirmed'); await expect(history.getByRole('row').nth(2)).toContainText('receipt:2');
  });
  test('surveillance overview is hidden without its capability', async ({ page }) => {
    await stub(page, ['surveillance.cases.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/overview');
    await expect(page.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();
  });
  test('friendly addresses, no module codes, overdue and not-done states are shown', async ({ page }) => {
    await stub(page, caps, handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/notifications');
    await expect(page.getByRole('heading', { level: 1, name: 'Surveillance notifications' })).toBeVisible();
    await expect(page.getByText('Overdue').first()).toBeVisible();
    await page.goto(`/surveillance/notifications/records/${ID}`);
    await expect(page.getByText('Sent is not complete')).toBeVisible();
    await expect(page.getByText('This system does not transmit notifications.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Escalate' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record as sent' })).toHaveCount(0); // no send right, and already sent
    await page.goto('/surveillance/cases/reports');
    await expect(page.getByText('No data yet')).toBeVisible(); // missing latency is never shown as zero
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('where sending is set up, a notification is queued, sent and shown with its receipt; where it is not, the page stays manual', async ({ page }) => {
    const draft = { ...notification, state: 'DRAFT', route: null, overdue: false, sendingConfigured: true, delivery: null as unknown };
    const queued = { state: 'QUEUED', attempts: 0, maxAttempts: 8, nextAttemptAt: null, reason: null, authorityReason: null };
    let now: Record<string, unknown> = draft; const posted: unknown[] = [];
    const send = { ...handlers,
      '/api/v1/surveillance/notifications$': (r: Route) => r.fulfill({ json: [now] }),
      '/api/v1/surveillance/notifications/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: now }),
      '/api/v1/surveillance/notifications/[0-9a-f-]{36}/dispatch$': (r: Route) => { posted.push(r.request().postDataJSON()); now = { ...draft, delivery: queued }; return r.fulfill({ json: now }); },
      '/api/v1/surveillance/notification-deliveries$': (r: Route) => { now = { ...draft, state: 'ACKNOWLEDGED', route: 'DIRECT', receiptRef: 'NAT-77', delivery: { ...queued, state: 'DELIVERED', attempts: 1 } }; return r.fulfill({ json: { attempted: 1, delivered: 1, held: 0, refused: 0, unanswered: 0, stillWaiting: 0 } }); } };
    await stub(page, [...caps, 'surveillance.notifications.send'], send);
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/notifications/records/${ID}`);
    await expect(page.getByText('This system does not transmit notifications.')).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Record as sent' })).toBeVisible(); // by hand stays possible
    await page.getByRole('button', { name: 'Send to the authority' }).click();
    await expect(page.getByText('Queued to send')).toBeVisible();
    expect(posted).toEqual([{ route: 'DIRECT' }]);
    await page.getByRole('button', { name: 'Send waiting messages now' }).click();
    await expect(page.getByText('Delivered, receipt received')).toBeVisible();
    await expect(page.getByText('NAT-77')).toBeVisible();
    now = { ...draft, delivery: { ...queued, state: 'REFUSED', attempts: 1, reason: 'REFUSED_BY_AUTHORITY', authorityReason: 'FACILITY_UNKNOWN' } };
    await page.setViewportSize({ width: 390, height: 800 });
    await page.reload();
    await expect(page.getByText('the facility code is not in the register')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Try sending again' })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await page.goto('/surveillance/notifications');
    await expect(page.getByRole('table', { name: 'Notifications' })).toContainText('Refused by the authority');
    await expect(page.getByLabel('Status').locator('option', { hasText: 'Refused or not delivered' })).toHaveCount(1);
    now = { ...draft, sendingConfigured: false };
    await page.reload();
    await expect(page.getByText('This system does not transmit them.')).toBeVisible();
    await expect(page.getByLabel('Status').locator('option', { hasText: 'Refused or not delivered' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Send waiting messages now' })).toHaveCount(0);
    await page.goto(`/surveillance/notifications/records/${ID}`);
    await expect(page.getByText('This system does not transmit notifications.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record as sent' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Send to the authority' })).toHaveCount(0);
  });
  test('a reviewer accepts a held message from another system with a corrected facility, and can only reject an unusable one', async ({ page }) => {
    const held = { intakeId: ID, sender: 'client-1', notificationReference: 'ref-1', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'A00', facilityOfficialCode: 'OLD-1', eventTime: '2026-01-02T10:00:00Z', classification: 'CONFIRMED',
      deadline: '2026-01-03T10:00:00Z', legalBasis: 'basis', facilityVerified: false, state: 'HELD', problems: ['FACILITY_UNKNOWN'], correctable: true, receiptRef: null, receivedAt: '2026-01-02T11:00:00Z', decisionReason: null };
    const bad = { ...held, intakeId: EP2, notificationReference: 'ref-2', conditionCode: null, problems: ['INVALID_CONDITION'], correctable: false };
    let sent: unknown = null; const asked: string[] = [];
    const intake = { ...handlers,
      '/api/v1/surveillance/notification-intake$': (r: Route) => { asked.push(new URL(r.request().url()).search); return r.fulfill({ json: sent ? [bad] : [held, bad] }); },
      '/api/v1/surveillance/notification-intake/[0-9a-f-]{36}/decision$': (r: Route) => { sent = r.request().postDataJSON(); return r.fulfill({ json: { ...held, state: 'ACCEPTED', receiptRef: 'receipt:1' } }); } };
    await stub(page, [...caps, 'surveillance.notifications.intake'], intake);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/notifications');
    const table = page.getByRole('table', { name: 'Received from other systems' });
    await expect(table).toContainText('the facility code is not in the register');
    expect(asked[0]).toContain('state=HELD');
    await table.getByRole('row', { name: /ref-2/ }).getByRole('button', { name: 'Review' }).click();
    await expect(page.getByText('it can only be rejected')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Accept and give a receipt' })).toHaveCount(0);
    await table.getByRole('row', { name: /ref-1/ }).getByRole('button', { name: 'Review' }).click();
    await page.getByLabel('Correct facility code').fill('NEW-1');
    await expect(page.getByRole('button', { name: 'Accept and give a receipt' })).toBeDisabled(); // a reason is needed
    await page.getByLabel('Reason for the decision').fill('FACILITY_CONFIRMED');
    await page.getByRole('button', { name: 'Accept and give a receipt' }).click();
    await expect(table.getByRole('row', { name: /ref-1/ })).toHaveCount(0);
    expect(sent).toEqual({ decision: 'ACCEPT', reasonCode: 'FACILITY_CONFIRMED', facilityOfficialCode: 'NEW-1', conditionCode: null });
    expect(new URL(page.url()).search).toBe('');
  });
  test('case definitions are versioned: the version in force is marked and a proposal carries its criteria', async ({ page }) => {
    const pol = (v: number, state: string, effective: boolean) => ({ policyId: `00000000-0000-4000-8000-00000000000${v}`, codeSystem: 'ICD-10-WHO', codeVersion: '2019', diseaseCode: 'A00', notifyWithinHours: 24,
      legalBasis: 'basis', episodeWindowDays: 21, proposedBy: 'author', state, definitionVersion: v, criteria: `Criteria version ${v}`, effective });
    let posted: Record<string, unknown> | null = null;
    await stub(page, [...caps, 'surveillance.cases.policies.propose'], { ...handlers,
      '/api/v1/surveillance/policies$': (r: Route) => {
        if (r.request().method() === 'POST') { posted = r.request().postDataJSON(); return r.fulfill({ json: pol(3, 'PROPOSED', false) }); }
        return r.fulfill({ json: [pol(2, 'APPROVED', true), pol(1, 'APPROVED', false)] });
      } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/cases');
    const table = page.getByRole('table', { name: 'Reporting rules' });
    await expect(table.getByRole('row').filter({ hasText: 'v2' })).toContainText('In force');
    await expect(table.getByRole('row').filter({ hasText: 'v1' })).toContainText('Replaced by a newer version');
    await expect(table.getByText('Criteria version 2')).toBeVisible();
    await page.getByLabel('Condition code covered').fill('A00');
    await page.getByLabel('Legal basis').fill('basis');
    await page.getByLabel('Case definition (classification criteria)').fill('Suspected: acute watery diarrhoea.');
    await page.getByRole('button', { name: 'Propose a rule' }).click();
    await expect.poll(() => posted?.criteria).toBe('Suspected: acute watery diarrhoea.');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels and forbidden handling', async ({ page }) => {
    await stub(page, ['surveillance.cases.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/notifications');
    await expect(page.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/surveillance/cases');
    await expect(page.getByRole('heading', { level: 1, name: 'Signaux de cas' })).toBeVisible();
    await expect(page.getByText('Awaiting classification')).toHaveCount(0);
  });
});

test.describe('malaria programme pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rec = { recordId: ID, episodeId: ID, definitionId: ID, policyVersion: '2019', caseClassification: 'CONFIRMED', stillConfirmed: false, patientLink: 'link:1', latestOutcome: null,
    evidence: [], reconciliations: [], possibleRecurrences: [], linkedBy: 'officer' };
  const handlers = {
    '/api/v1/programmes/malaria/records$': (r: Route) => r.fulfill({ json: [rec] }),
    '/api/v1/programmes/malaria/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rec }),
    '/api/v1/programmes/malaria/definitions$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/malaria/eligible-episodes$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/malaria/report$': (r: Route) => r.fulfill({ json: { suppressionThreshold: 5, interventionCoveragePercent: null, cells: [{ indicator: 'CONFIRMED_CASES', value: 0, suppressed: false }, { indicator: 'LINKED_NO_LONGER_CONFIRMED', value: null, suppressed: true }, { indicator: 'TESTED', value: 0, suppressed: false }] } }),
  };
  test('friendly address, no dose field, a no-longer-confirmed case and missing coverage are shown plainly', async ({ page }) => {
    await stub(page, ['programmes.malaria.read', 'programmes.malaria.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/malaria');
    await expect(page.getByRole('heading', { level: 1, name: 'Malaria programme' })).toBeVisible();
    await expect(page.getByText('No longer confirmed').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Link a confirmed episode' })).toHaveCount(0); // read-only person
    await page.goto(`/programmes/malaria/records/${ID}`);
    await expect(page.getByText('No treatment dose is stored')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Add evidence' })).toHaveCount(0);
    await expect(page.getByLabel(/dose/i)).toHaveCount(0);
    await page.goto('/programmes/malaria/reports');
    await expect(page.getByText('No data yet')).toBeVisible(); // coverage with no confirmed cases is never shown as zero
    await expect(page.getByText('Withheld (small number)')).toBeVisible(); // a small count is withheld, never printed
    await expect(page.getByRole('button', { name: /CSV/i })).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  const slice = (q: URLSearchParams, more: object = {}) => {
    const ok = (value: number) => ({ value, status: 'OK' }), small = { value: null, status: 'SUPPRESSED' };
    const measures = ['CONFIRMED_CASES', 'TESTED', 'TREATMENT_RECORDED', 'DEATHS', 'DEATHS_REVIEWED_MALARIA', 'DEATHS_NOT_REVIEWED', 'WITHOUT_OUTCOME', 'FOLLOW_UP_OVERDUE'];
    const cells = [ok(120), ok(110), ok(100), ok(5), small, ok(5), ok(20), ok(15)], centre = { code: 'CE', name: 'Centre', level: 'REGION' }, inCentre = q.get('area') === 'CE';
    const rate = { per1000: 2.4, status: 'OK', population: 50000, year: 2026, versionId: '12345678-0000-4000-8000-000000000000', source: 'Synthetic census', kind: 'ESTIMATE' };
    const none = { per1000: null, status: 'NO_DENOMINATOR', population: null, year: null, versionId: null, source: null, kind: null };
    return { from: q.get('from'), to: q.get('to'), area: inCentre ? centre : null, path: inCentre ? [centre] : [], regions: [centre], rowLevel: inCentre ? 'DISTRICT' : 'REGION', measures, total: cells, incidence: inCentre ? rate : none,
      trend: [{ month: q.get('to'), cells }], rows: inCentre ? [{ kind: 'AREA', code: 'CE-01', name: 'Mfoundi', cells, incidence: none }] : [{ kind: 'AREA', code: 'CE', name: 'Centre', cells, incidence: rate }], undated: small, ageSexAllowed: false, ages: [], sexes: [],
      followUpDays: 28, completeness: { expected: 40, received: 30, percent: '75.0', facilities: 20, reportingFacilities: 12 }, definitions: [{ conditionCode: 'B50', codeSystem: 'ICD-10-WHO', codeVersion: '2019', version: 1 }], sourceWatermark: '2026-12-01T09:00:00Z', freshness: 'FRESH', smallCellThreshold: 5, ...more };
  };
  test('malaria report by period and place states its population, completeness and why there is no positivity rate', async ({ page }) => {
    const exports: string[] = [];
    await stub(page, ['programmes.malaria.read', 'programmes.malaria.report.read'], { ...handlers,
      '/api/v1/programmes/malaria/report/explore$': (r: Route) => r.fulfill({ json: slice(new URL(r.request().url()).searchParams) }),
      '/api/v1/programmes/malaria/report/export$': (r: Route) => { exports.push(new URL(r.request().url()).search); return r.fulfill({ contentType: 'text/csv', body: 'section,name,value' }); } });
    await signIn(page, '/sign-in');
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/programmes/malaria/reports');
    await expect(page.getByText('No approved population for the year')).toBeVisible();
    await expect(page.getByText('75.0% (30 of 40 due)')).toBeVisible();
    await expect(page.getByText('No positivity rate is shown.')).toBeVisible();
    await expect(page.getByText('Malaria cases carry no age or sex')).toBeVisible(); // said plainly, never guessed
    await expect(page.getByRole('table', { name: 'By place' }).getByText('Withheld').first()).toBeVisible();
    await page.getByLabel('Region', { exact: true }).selectOption('CE');
    await expect(page.getByText('50,000 (2026, Synthetic census, version 12345678)')).toBeVisible();
    await expect(page.getByRole('link', { name: 'Open Mfoundi' })).toBeVisible();
    expect(new URL(page.url()).searchParams.get('area')).toBe('CE');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth)).toBe(true);
    await page.getByLabel('Who will receive this file').fill('Ministry of Health');
    await page.getByRole('button', { name: /CSV/i }).click();
    await expect.poll(() => exports.length).toBe(1);
    expect(exports[0]).toContain('area=CE'); // the file covers what is on the screen
  });
  test('malaria report shows age groups and sex when the register may be used, in French too', async ({ page }) => {
    const cells = Array.from({ length: 8 }, () => ({ value: 40, status: 'OK' }));
    await stub(page, ['programmes.malaria.read', 'programmes.malaria.report.read'], { ...handlers,
      '/api/v1/programmes/malaria/report/explore$': (r: Route) => r.fulfill({ json: slice(new URL(r.request().url()).searchParams, { ageSexAllowed: true, ages: [{ group: '0-4', cells }, { group: 'NOT_RECORDED', cells }], sexes: [{ group: 'female', cells }] }) }) });
    await signIn(page, '/sign-in');
    await page.goto('/programmes/malaria/reports');
    await expect(page.getByRole('table', { name: 'Age group' }).getByRole('row', { name: /^Under 5 years 40/ })).toBeVisible();
    await expect(page.getByRole('table', { name: 'Age group' }).getByRole('row', { name: /^Not recorded 40/ })).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('table', { name: 'Sexe' }).getByRole('row', { name: /^Féminin 40/ })).toBeVisible();
    await expect(page.getByText('Aucun taux de positivité')).toBeVisible();
  });
  test('a death is reviewed only where one is recorded', async ({ page }) => {
    let sent: Record<string, unknown> = {};
    await stub(page, ['programmes.malaria.read', 'programmes.malaria.reconcile'], { ...handlers,
      '/api/v1/programmes/malaria/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { ...rec, latestOutcome: 'DIED' } }),
      '/api/v1/programmes/malaria/records/[0-9a-f-]{36}/reconciliation$': (r: Route) => { sent = r.request().postDataJSON(); return r.fulfill({ json: { ...rec, latestOutcome: 'DIED', reconciliations: [{ reconciliationId: ID, decision: 'DEATH_OTHER', relatedRecordId: null, reasonCode: 'SAME_ILLNESS', actor: 'c' }] } }); } });
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/malaria/records/${ID}`);
    await page.locator('select').filter({ has: page.locator('option[value="DEATH_OTHER"]') }).selectOption({ label: 'Death not due to malaria' });
    await page.locator('form').filter({ has: page.locator('option[value="DEATH_OTHER"]') }).getByRole('button').click();
    await expect(page.getByRole('cell', { name: 'Death not due to malaria' })).toBeVisible();
    expect(sent.decision).toBe('DEATH_OTHER');
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['programmes.malaria.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/programmes/malaria');
    await expect(page.getByRole('heading', { level: 1, name: 'Programme paludisme' })).toBeVisible();
  });
});

test.describe('immunisation pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const person = { personId: ID, familyName: 'Mbarga', givenName: 'Amina', birthDate: '2025-05-01', gender: 'female', scheduleVersion: null, doses: [], unknownHistory: ['PENTA'], followUp: [] };
  const handlers = {
    '/api/v1/programmes/immunisation/people$': (r: Route) => r.fulfill({ json: [person] }),
    '/api/v1/programmes/immunisation/people/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: person }),
    '/api/v1/programmes/immunisation/schedules$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/immunisation/report$': (r: Route) => r.fulfill({ json: { scheduleVersion: null, people: 0, activeDoses: 0, voidedDoses: 0, duplicateRegistrationsAbsorbed: 0, peopleWithOverdueDoses: 0, peopleWithUnknownHistory: 0, coverage: [], dropoutPercentByVaccine: {} } }),
  };
  test('no schedule means no dose entry is promised; unknown history is not zero; read-only person has no forms', async ({ page }) => {
    await stub(page, ['programmes.immunisation.read', 'programmes.immunisation.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/immunisation');
    await expect(page.getByRole('heading', { level: 1, name: 'Immunisation' })).toBeVisible();
    await expect(page.getByText('No schedule is approved yet. No dose can be recorded.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Register person' })).toHaveCount(0);
    await page.goto(`/programmes/immunisation/records/${ID}`);
    await expect(page.getByText('History unknown: this is not counted as zero doses.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record dose' })).toHaveCount(0);
    await page.route((u) => u.pathname === '/api/v1/programmes/immunisation/report/export', (r) => r.fulfill({ body: 'field,value\npeople,0\n', contentType: 'text/csv' }));
    await page.goto('/programmes/immunisation/reports');
    await expect(page.getByText('No schedule is approved yet. No dose can be recorded.')).toBeVisible();
    const download = page.waitForEvent('download');
    await page.getByLabel('Who will receive this file').fill('Ministry of Health');
    await page.getByRole('button', { name: 'Export report (CSV)' }).click();
    expect((await download).suggestedFilename()).toBe('immunisation-report.csv');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['programmes.immunisation.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/programmes/immunisation');
    await expect(page.getByRole('heading', { level: 1, name: 'Vaccination' })).toBeVisible();
  });
});

test.describe('government reporting pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const report = { reportId: ID, mappingId: ID, recipientRef: 'mock:partial', period: '2026-11', orgUnitRef: 'orgunit:n', dueAt: '2026-12-05T10:00:00Z', version: 1, supersedes: null, state: 'SENT', detail: 'HTTP 200 received; not yet reconciled', preparedBy: 'officer',
    values: [{ indicatorKey: 'MALARIA_DEATHS', elementRef: 'DE_1', value: null }, { indicatorKey: 'IMMUNISATION_PEOPLE', elementRef: 'DE_2', value: 0 }],
    attempts: [{ attemptId: ID, httpStatus: 200, receiptRef: 'MOCK-1', imported: 1, ignored: 1, conflicts: 0, occurredAt: '2026-12-01T10:00:00Z' }] };
  const handlers = {
    '/api/v1/reports/government/submissions$': (r: Route) => r.fulfill({ json: [report] }),
    '/api/v1/reports/government/submissions/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: report }),
    '/api/v1/reports/government/mappings$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/reports/government/routes$': (r: Route) => r.fulfill({ json: [{ recipientRef: 'mock:accept', test: true, requiresOrgUnitMap: false }] }),
    '/api/v1/reports/government/org-units$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/reports/government/summary$': (r: Route) => r.fulfill({ json: { drafts: 0, validated: 0, validationFailed: 0, approved: 0, sendFailed: 0, awaitingReconciliation: 1, accepted: 0, acceptedOnTime: 0, reconciliationErrors: 0 } }),
  };
  test('a sent report is not accepted, a missing figure is not zero, and the route is labelled as a test', async ({ page }) => {
    await stub(page, ['reports.facility.read', 'reports.facility.report.read', 'reports.facility.send'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/reports/facility');
    await expect(page.getByRole('heading', { level: 1, name: 'Government reporting' })).toBeVisible();
    await expect(page.getByText('Test route, not DHIS2').first()).toBeVisible();
    await page.goto(`/reports/facility/records/${ID}`);
    await expect(page.getByText('Sent is not accepted')).toBeVisible();
    await expect(page.getByText('Missing, not zero')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Reconcile with the receiver' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve report' })).toHaveCount(0);
    await page.goto('/reports/facility/reports');
    await expect(page.getByText('Sent, awaiting reconciliation')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  const review = (outstanding: string[], decisions: unknown[] = []) => ({ smallCountThreshold: 5, smallCounts: ['MALARIA_DEATHS'], zeros: ['IMMUNISATION_PEOPLE'], roster: { expected: 10, complete: 3, notRegistered: 2, missing: ['SYN-004'] }, decisions, outstanding });
  const validated = { ...report, state: 'VALIDATED', detail: null, attempts: [], values: [{ indicatorKey: 'MALARIA_DEATHS', elementRef: 'DE_1', value: 2 }, { indicatorKey: 'IMMUNISATION_PEOPLE', elementRef: 'DE_2', value: 0 }] };
  test('checks before approval: small totals, zeros and missing facilities each need a named decision', async ({ page }) => {
    const sent: Record<string, unknown>[] = [];
    let now = { ...validated, partial: false, withheld: [] as string[], review: review(['ZEROS_NOT_ATTESTED', 'SMALL_COUNTS_UNDECIDED', 'ROSTER_UNDECIDED']) };
    await stub(page, ['reports.facility.read', 'reports.facility.prepare', 'reports.facility.review'], { ...handlers,
      '/api/v1/reports/government/submissions/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: now }),
      '/api/v1/reports/government/submissions/[0-9a-f-]{36}/review-decisions$': (r: Route) => {
        const b = r.request().postDataJSON(); sent.push(b);
        const reason = { ZERO_ATTESTATION: 'ZEROS_NOT_ATTESTED', SMALL_COUNTS: 'SMALL_COUNTS_UNDECIDED', ROSTER: 'ROSTER_UNDECIDED' }[b.kind as 'ROSTER'];
        now = { ...now, partial: true, withheld: b.decision === 'WITHHOLD' ? ['MALARIA_DEATHS'] : now.withheld, review: review(now.review.outstanding.filter((o) => o !== reason), [...now.review.decisions, { ...b, indicatorKeys: [], actor: 'tester', occurredAt: '2026-12-01T10:00:00Z' }]) };
        return r.fulfill({ json: now });
      } });
    await signIn(page, '/sign-in');
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto(`/reports/facility/records/${ID}`);
    const checks = page.getByRole('region', { name: 'Checks before approval', exact: true });
    await expect(checks.getByText('3 of 10 expected facilities')).toBeVisible();
    await expect(checks.getByText('Malaria deaths: 2')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve report' })).toBeDisabled();
    await expect(checks.getByRole('button', { name: 'Withhold them' })).toBeDisabled();
    await checks.getByLabel('Legal basis or evidence reference').fill('law:1');
    await checks.getByRole('button', { name: 'Confirm true zeros' }).click();
    await checks.getByRole('button', { name: 'Withhold them' }).click();
    await checks.getByRole('button', { name: 'Allow as a partial report' }).click();
    await expect(checks.getByText('Every check is settled.')).toBeVisible();
    expect(sent.map((b) => [b.kind, b.decision, b.basisRef])).toEqual([['ZERO_ATTESTATION', 'ATTESTED', 'law:1'], ['SMALL_COUNTS', 'WITHHOLD', 'law:1'], ['ROSTER', 'SEND_PARTIAL', 'law:1']]);
    await expect(page.getByText('2 (withheld, not sent)')).toBeVisible();
    await expect(page.getByText('This is a partial report.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve report' })).toBeEnabled();
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
  });
  test('a real connection is said to be real, and an unclear send must be reconciled', async ({ page }) => {
    const unit = { mapId: ID, recipientRef: 'dhis2:national', sourceRef: `facility:${ID}`, facilityCode: 'SYN-001', externalOrgUnit: 'DiszpKrYNg8', version: 2, state: 'APPROVED', inForce: true, basisRef: 'basis:1', proposedBy: 'someone' };
    let proposed: Record<string, unknown> | null = null;
    await stub(page, ['reports.facility.read', 'reports.facility.prepare', 'reports.facility.send', 'reports.facility.mappings.propose'], { ...handlers,
      '/api/v1/reports/government/routes$': (r: Route) => r.fulfill({ json: [{ recipientRef: 'dhis2:national', test: false, requiresOrgUnitMap: true }, { recipientRef: 'mock:accept', test: true, requiresOrgUnitMap: false }] }),
      '/api/v1/reports/government/mappings$': (r: Route) => r.fulfill({ json: [{ mappingId: ID, versionLabel: 'v1', recipientRef: 'dhis2:national', state: 'APPROVED', proposedBy: 'x', elements: [] }] }),
      '/api/v1/reports/government/org-units$': (r: Route) => { if (r.request().method() === 'POST') { proposed = r.request().postDataJSON(); return r.fulfill({ json: { ...unit, state: 'PROPOSED', inForce: false } }); } return r.fulfill({ json: [unit] }); },
      '/api/v1/reports/government/submissions/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { ...report, recipientRef: 'dhis2:national', state: 'OUTCOME_UNKNOWN', detail: null, attempts: [{ ...report.attempts[0], httpStatus: 0, receiptRef: null, imported: null, updated: null, ignored: null, conflicts: null, notes: ['No answer within the time limit'] }] } }) });
    await signIn(page, '/sign-in');
    await page.goto('/reports/facility');
    await expect(page.getByText('A real connection to DHIS2 is set up.')).toBeVisible();
    await expect(page.getByText('Test route, not DHIS2')).toHaveCount(0);
    await page.getByLabel('Approved mapping', { exact: true }).selectOption(ID);
    await page.getByLabel('Organisation unit reference', { exact: true }).selectOption(`facility:${ID}`);
    await page.getByLabel('Official facility code', { exact: true }).fill('SYN-002');
    await page.getByLabel('Code at the recipient', { exact: true }).fill('ImspTQPwCqd');
    await page.getByLabel('Where the code comes from (reference)', { exact: true }).fill('basis:2');
    await page.getByRole('button', { name: 'Propose code' }).click();
    await expect.poll(() => proposed).toMatchObject({ recipientRef: 'dhis2:national', facilityCode: 'SYN-002', externalOrgUnit: 'ImspTQPwCqd', basisRef: 'basis:2' });
    await page.goto(`/reports/facility/records/${ID}`);
    await expect(page.getByText('It is not known whether the receiver stored the figures.')).toBeVisible();
    await expect(page.getByText('No answer within the time limit')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Send', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Reconcile with the receiver' })).toBeVisible();
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['reports.facility.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/reports/facility');
    await expect(page.getByRole('heading', { level: 1, name: 'Rapports officiels' })).toBeVisible();
  });
});

test('a request about a record is opened by one reviewer and decided by another, who states what happens to copies and backups', async ({ page }) => {
  const sent: unknown[] = [];
  const row = { requestId: ID, kind: 'LEGAL_HOLD', resourceType: 'doc_document', resourceRef: 'doc:1', auditSeq: null, reasonCode: 'COURT_ORDER', openedBy: 'reviewer-2', createdAt: '2026-01-03T09:00:00Z', state: 'OPEN', decisionRef: null, copiesHandling: null, backupHandling: null, decidedBy: null, decidedAt: null, onHold: false };
  await stub(page, ['audit-trail.read', 'audit-trail.export.decide'], { '/api/v1/foundation/audit/governance-requests$': (r: Route) => { if (r.request().method() === 'POST') { sent.push(r.request().postDataJSON()); return r.fulfill({ json: row }); } return r.fulfill({ json: [row] }); },
    '/api/v1/foundation/audit/governance-requests/[0-9a-f-]{36}/decision$': (r: Route) => { sent.push(r.request().postDataJSON()); return r.fulfill({ json: { ...row, state: 'APPLIED' } }); } });
  await signIn(page, '/sign-in');
  await page.goto('/audit-trail');
  await page.getByLabel('Kind of request').selectOption('INCIDENT');
  await page.getByLabel('Type of record').fill('case_signal');
  await page.getByLabel('Reference of the record').fill('signal:1');
  await page.getByLabel('Why it is asked').fill('WRONG_ACCESS');
  await page.getByRole('button', { name: 'Open request' }).click();
  await expect.poll(() => sent[0]).toMatchObject({ kind: 'INCIDENT', resourceType: 'case_signal', resourceRef: 'signal:1', reasonCode: 'WRONG_ACCESS' });
  await expect(page.getByRole('button', { name: 'Approve request' })).toBeDisabled();
  await page.getByLabel('Reference of the decision').fill('decision:1');
  await page.getByLabel('Copies elsewhere').selectOption('CLEARED');
  await page.getByRole('button', { name: 'Approve request' }).click();
  await expect.poll(() => sent[1]).toEqual({ outcome: 'APPLIED', decisionRef: 'decision:1', copiesHandling: 'CLEARED', backupHandling: 'EXPIRES' });
});

test.describe('facility performance pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const ob = { obligationId: ID, facilityRef: ID, officialCode: 'SYN-001', period: '2026-11', expected: 2, dueAt: '2026-12-05T10:00:00Z', eligible: true, receipts: [], status: 'NO_REPORT_RECEIVED', tasks: [] };
  const handlers = {
    '/api/v1/reports/performance/obligations$': (r: Route) => r.fulfill({ json: [ob] }),
    '/api/v1/reports/performance/calendar$': (r: Route) => r.fulfill({ json: [{ ruleId: ID, firstPeriod: '2026-11', expectedCount: 1, dueDays: 10, basisRef: 'basis:x', proposedBy: 'someone', state: 'PROPOSED', decidedBy: null }] }),
    '/api/v1/reports/performance/calendar/[0-9a-f-]{36}/decision$': (r: Route) => r.fulfill({ json: { ruleId: ID, firstPeriod: '2026-11', expectedCount: 1, dueDays: 10, basisRef: 'basis:x', proposedBy: 'someone', state: 'APPROVED', decidedBy: 'tester' } }),
    '/api/v1/reports/performance/calendar/openings$': (r: Route) => r.fulfill({ json: { period: '2026-11', ruleId: ID, created: 4, alreadyThere: 1, dueAt: '2026-12-10T22:59:59Z' } }),
    '/api/v1/reports/performance/obligations/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ob }),
    '/api/v1/reports/performance/eligible-facilities$': (r: Route) => r.fulfill({ json: [{ facilityRef: ID, officialCode: 'SYN-001' }] }),
    '/api/v1/reports/performance/report$': (r: Route) => r.fulfill({ json: { period: '2026-11', rows: [{ facilityRef: ID, officialCode: 'SYN-001', expected: 2, received: 0, completenessPercent: '0.0', onTime: 0, timelinessPercent: null, casesReported: null, status: 'NO_REPORT_RECEIVED', openTasks: 0 }], facilitiesNoReport: 1, excludedIneligible: 0, overallCompletenessPercent: '0.0' } }),
  };
  test('the reporting calendar: approve a rule with a reference, then open a month for every facility', async ({ page }) => {
    await stub(page, ['reports.facility-performance.read', 'reports.facility-performance.register', 'reports.facility-performance.calendar.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/reports/facility-performance');
    const calendar = page.getByRole('region', { name: 'Reporting calendar', exact: true }).first();
    await expect(calendar.getByRole('button', { name: 'Approve' })).toBeDisabled();
    await calendar.getByLabel('Approval reference').fill('approval:1');
    await calendar.getByRole('button', { name: 'Approve' }).click();
    await calendar.getByLabel('Month to open').fill('2026-11');
    await calendar.getByRole('button', { name: 'Create expected reports' }).click();
    await expect(calendar.getByText('4 expected reports created, 1 already there')).toBeVisible();
  });
  test('no report is shown as no report, never as zero cases; no module codes in the path', async ({ page }) => {
    await stub(page, ['reports.facility-performance.read', 'reports.facility-performance.report.read', 'reports.facility-performance.register'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/reports/facility-performance');
    await expect(page.getByRole('heading', { level: 1, name: 'Facility performance' })).toBeVisible();
    await expect(page.getByRole('cell', { name: 'No report received' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Register obligation' })).toBeVisible();
    await page.goto(`/reports/facility-performance/records/${ID}`);
    await expect(page.getByText('This is not the same as zero cases.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record report received' })).toHaveCount(0);
    await page.goto('/reports/facility-performance/reports');
    await page.getByLabel('Month', { exact: true }).fill('2026-11');
    await page.getByRole('button', { name: 'Show' }).click();
    await expect(page.getByRole('cell', { name: 'No report', exact: true })).toBeVisible();
    await page.getByLabel('To month').fill('2026-12');
    const range = page.waitForRequest((r) => /\/performance\/report\?period=2026-11&periodEnd=2026-12$/.test(r.url()));
    await page.getByRole('button', { name: 'Show' }).click();
    await range;
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a report of zero cases must be stated; an empty box is never sent as zero', async ({ page }) => {
    let sent: unknown = null;
    await stub(page, ['reports.facility-performance.read', 'reports.facility-performance.receive'], { ...handlers, '/api/v1/reports/performance/obligations/[0-9a-f-]{36}/receipts$': (r: Route) => { sent = r.request().postDataJSON(); return r.fulfill({ json: { ...ob, receipts: [{ receiptId: ID, reportRef: 'report:z', reportedCases: 0, quality: 'COMPLETE', receivedAt: '2026-12-01T10:00:00Z', onTime: true, zeroConfirmed: true }] } }); } });
    await signIn(page, '/sign-in');
    await page.goto(`/reports/facility-performance/records/${ID}`);
    await page.getByLabel('Report reference').fill('report:z');
    await page.getByRole('button', { name: 'Record report received' }).click();
    expect(sent).toBeNull();
    await page.getByLabel('Cases reported', { exact: true }).fill('0');
    await page.getByLabel('The facility reported zero').check();
    await page.getByRole('button', { name: 'Record report received' }).click();
    await expect.poll(() => sent).toMatchObject({ reportedCases: 0, zeroConfirmed: true });
  });
  test('a facility replaces a shortened report with a corrected version, or explains', async ({ page }) => {
    const sent: Record<string, unknown>[] = [];
    const cut = { ...ob, status: 'INCOMPLETE', receipts: [{ receiptId: '00000000-0000-4000-8000-0000000000e2', reportRef: 'report:v1', reportedCases: 12, quality: 'COMPLETE', receivedAt: '2026-12-01T10:00:00Z', onTime: true, statedRecords: 40, receivedRecords: 25, revisions: 0 }], tasks: [{ taskId: ID, reasonCode: 'SHORTENED_REPORT', assignedTo: 'tester', state: 'OPEN', createdBy: 'district-1' }] };
    const keep = (r: Route) => { sent.push({ path: new URL(r.request().url()).pathname, ...r.request().postDataJSON() }); return r.fulfill({ json: cut }); };
    await stub(page, ['reports.facility-performance.read', 'reports.facility-performance.receive', 'reports.facility-performance.complete'], { ...handlers, '/api/v1/reports/performance/obligations/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: cut }),
      '/api/v1/reports/performance/receipts/[0-9a-f-]{36}/revisions$': keep, '/api/v1/reports/performance/tasks/[0-9a-f-]{36}/completion$': keep });
    await signIn(page, '/sign-in');
    await page.goto(`/reports/facility-performance/records/${ID}`);
    await expect(page.getByText('25 of 40 records arrived')).toBeVisible();
    await page.getByLabel('New report, or corrected version of').selectOption({ label: 'report:v1' });
    await page.getByLabel('Why it is corrected').fill('FILE_CUT_SHORT');
    await page.getByLabel('Report reference').fill('report:v2');
    await page.getByLabel('Cases reported', { exact: true }).fill('19');
    await page.getByRole('button', { name: 'Record report received' }).click();
    await expect.poll(() => sent[0]).toMatchObject({ path: expect.stringContaining('/receipts/00000000-0000-4000-8000-0000000000e2/revisions'), reportRef: 'report:v2', reportedCases: 19, reasonCode: 'FILE_CUT_SHORT' });
    await page.getByLabel('Evidence reference').fill('letter:1');
    await page.getByLabel('Or a reason code, if it cannot be corrected').fill('REGISTER_LOST');
    await page.getByRole('button', { name: 'Mark done' }).click();
    await expect.poll(() => sent[1]).toMatchObject({ evidenceRef: 'letter:1', explanation: 'REGISTER_LOST' });
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['reports.facility-performance.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/reports/facility-performance');
    await expect(page.getByRole('heading', { level: 1, name: 'Performance des formations sanitaires' })).toBeVisible();
  });
});

test('area versions and code-set releases list what they hold before anyone approves them', async ({ page }) => {
  await stub(page, ['administrative-areas.read', 'code-sets.read']);
  await signIn(page, '/sign-in');
  await page.goto(`/administrative-areas/records/${ID}`);
  await expect(page.getByRole('table', { name: 'Areas in this version' })).toContainText('Centre');
  await page.goto(`/code-sets/records/${ID}`);
  await expect(page.getByRole('table', { name: 'Codes in this release' })).toContainText('Synthetic wording');
});

test.describe('national dashboard pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const feeds = [{ source: 'SURVEILLANCE', lastReceived: null, freshness: 'NO_DATA' }, { source: 'MALARIA', lastReceived: '2026-11-01T10:00:00Z', freshness: 'STALE' }, { source: 'IMMUNISATION', lastReceived: '2026-12-08T10:00:00Z', freshness: 'FRESH' }];
  const figures = [
    { key: 'SURVEILLANCE_SIGNALS_CLASSIFIED', value: null, status: 'NOT_CONFIGURED', source: 'SURVEILLANCE', freshness: 'NO_DATA' },
    { key: 'MALARIA_CONFIRMED_CASES', value: null, status: 'SUPPRESSED', source: 'MALARIA', freshness: 'STALE' },
    { key: 'IMMUNISATION_PEOPLE', value: 0, status: 'OK', source: 'IMMUNISATION', freshness: 'FRESH' }];
  const snap = { snapshotId: ID, definitionVersion: 'v1', recipientRef: 'recipient:ministry', smallCellThreshold: 5, generatedBy: 'national', state: 'DRAFT', limitsAcknowledged: false, hasStaleOrSilentFeed: true, figures, feeds, exports: 0 };
  /** Answers like the server: three months, a withheld month, a region that never reported, and the districts of a chosen region. */
  const explore = (q: URLSearchParams) => {
    const area = q.get('area'), to = q.get('to') ?? '2026-12';
    const back = (n: number) => { const [y, m] = to.split('-').map(Number); return new Date(Date.UTC(y, m - 1 - n, 1)).toISOString().slice(0, 7); };
    const ok = (value: number) => ({ value, status: 'OK' }), held = { value: null, status: 'SUPPRESSED' }, none = { value: null, status: 'NO_DATA' };
    const all = [['SURVEILLANCE_SIGNALS_CLASSIFIED', 'SURVEILLANCE', 40], ['MALARIA_CONFIRMED_CASES', 'MALARIA', 25]] as const;
    const measures = all.filter(([, s]) => !q.get('programme') || q.get('programme') === s).map(([key, source, n]) => ({ key, source, freshness: 'FRESH', total: ok(area ? n - 15 : n), trend: [{ month: back(2), ...ok(n - 5) }, { month: back(1), ...held }, { month: back(0), ...ok(5) }] }));
    const cells = (c: object) => measures.map(() => c);
    const r1 = { code: 'CM-CE', name: 'Centre', level: 'REGION' }, r2 = { code: 'CM-LT', name: 'Littoral', level: 'REGION' };
    return { from: q.get('from'), to, programme: q.get('programme'), area: area ? r1 : null, path: area ? [r1] : [], regions: [r1, r2], rowLevel: area ? 'DISTRICT' : 'REGION', measures, smallCellThreshold: 5, generatedAt: '2026-12-09T10:00:00Z',
      rows: area ? [{ kind: 'AREA', code: 'CM-CE-1', name: 'Mfou', cells: cells(ok(10)) }] : [{ kind: 'AREA', ...r1, cells: cells(ok(25)) }, { kind: 'AREA', ...r2, cells: cells(none) }, { kind: 'UNPLACED', code: null, name: null, cells: cells(held) }] };
  };
  const handlers = {
    '/api/v1/dashboard/figures$': (r: Route) => r.fulfill({ json: { figures, feeds, smallCellThreshold: 5, generatedAt: '2026-12-09T10:00:00Z' } }),
    '/api/v1/dashboard/explore$': (r: Route) => r.fulfill({ json: explore(new URL(r.request().url()).searchParams) }),
    '/api/v1/dashboard/snapshots$': (r: Route) => r.fulfill({ json: [snap] }),
    '/api/v1/dashboard/snapshots/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: snap }),
  };
  test('missing and withheld figures are never shown as zero, stale feeds are visible, and an export needs approval', async ({ page }) => {
    await stub(page, ['dashboard.read', 'dashboard.report.read', 'dashboard.snapshot.review'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/dashboard');
    await expect(page.getByRole('heading', { level: 1, name: 'National dashboard' })).toBeVisible();
    const figuresTable = page.getByRole('list', { name: 'Figures' });
    await expect(figuresTable.getByText('Not configured at the source')).toBeVisible();
    await expect(figuresTable.getByText('Withheld (small count)')).toBeVisible();
    await expect(figuresTable.getByText('0', { exact: true })).toHaveCount(1); // only the genuinely configured zero
    await expect(figuresTable.getByText('No data received').first()).toBeVisible();
    await expect(page.getByText('At least one data feed is silent or stale.').first()).toBeVisible();
    await page.goto(`/dashboard/records/${ID}`);
    await expect(page.getByText('Awaiting review').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Export reviewed snapshot' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await page.goto('/dashboard/reports');
    await expect(page.getByRole('table', { name: 'Snapshots' })).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a snapshot can be drawn up for chosen months, one programme and one region', async ({ page }) => {
    const sent: unknown[] = [];
    const chosen = { ...snap, selection: { from: '2026-10', to: '2026-11', programme: 'MALARIA', area: 'CM-CE', areaName: 'Centre' }, indicatorVersion: 'national-figures-1' };
    await stub(page, ['dashboard.read', 'dashboard.report.read', 'dashboard.snapshot.generate'], { ...handlers, '/api/v1/dashboard/snapshots$': (r: Route) => { if (r.request().method() === 'POST') { sent.push(r.request().postDataJSON()); return r.fulfill({ json: chosen }); } return r.fulfill({ json: [snap, { ...chosen, snapshotId: '00000000-0000-4000-8000-0000000000c1' }] }); },
      '/api/v1/dashboard/snapshots/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: chosen }) });
    await signIn(page, '/sign-in');
    await page.goto('/dashboard/reports');
    await expect(page.getByRole('table', { name: 'Snapshots' }).getByRole('row').nth(1)).toContainText('All dates');
    await expect(page.getByRole('table', { name: 'Snapshots' }).getByRole('row').nth(2)).toContainText('2026-10 – 2026-11 · Malaria programme · Centre');
    await page.getByLabel('Recipient reference').fill('recipient:ministry');
    await page.getByLabel('From month').fill('2026-10');
    await page.getByLabel('To month').fill('2026-11');
    await page.getByLabel('Programme', { exact: true }).selectOption('MALARIA');
    await page.getByLabel('Region', { exact: true }).selectOption('CM-CE');
    await page.getByRole('button', { name: 'Prepare snapshot' }).click();
    await expect(page.getByText('2026-10 – 2026-11')).toBeVisible();
    await expect(page.getByText('national-figures-1')).toBeVisible();
    expect(sent[0]).toMatchObject({ from: '2026-10', to: '2026-11', programme: 'MALARIA', area: 'CM-CE' });
  });
  test('period, programme and region can be chosen, places drill down, and the trend reads out by keyboard', async ({ page }) => {
    await stub(page, ['dashboard.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/dashboard');
    const places = page.getByRole('table', { name: 'By place' });
    await expect(places.getByRole('row').filter({ hasText: 'Littoral' })).toContainText('No data received'); // never a zero
    await expect(places.getByRole('row').filter({ hasText: 'Facility not registered in a region' })).toContainText('Withheld (small count)');
    const trend = page.getByRole('group', { name: /^Malaria confirmed cases, by month/ });
    await trend.focus();
    await page.keyboard.press('ArrowLeft');
    await expect(page.locator('figure', { hasText: 'Malaria confirmed cases' }).locator('.trend-read')).toContainText('Withheld (small count)');
    await page.getByText('Show the monthly numbers').click();
    await expect(page.getByRole('table', { name: 'Monthly trend' })).toContainText('35');
    await page.getByLabel('Programme', { exact: true }).selectOption('MALARIA');
    await expect(places.getByRole('columnheader')).toHaveCount(2);
    await page.getByRole('link', { name: 'Open Centre' }).click();
    await expect(places.getByRole('row').filter({ hasText: 'Mfou' })).toContainText('10');
    await expect(page).toHaveURL(/programme=MALARIA.*area=CM-CE/);
    await expect(page.getByLabel('Region', { exact: true })).toHaveValue('CM-CE');
    await page.reload(); // the choice survives a refresh
    await expect(page.getByRole('navigation', { name: 'Selected place' })).toContainText('Centre');
    await page.goBack();
    await expect(places.getByRole('row').filter({ hasText: 'Littoral' })).toBeVisible();
    const from = page.getByLabel('From month'), to = page.getByLabel('To month');
    const older = await to.locator('option').nth(20).getAttribute('value');
    await to.selectOption(older!); // before the start month: the start follows
    await expect(from).toHaveValue(older!);
    await page.getByRole('button', { name: 'Clear filters' }).click();
    expect(new URL(page.url()).search).toBe('');
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['dashboard.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/dashboard');
    await expect(page.getByRole('heading', { level: 1, name: 'Tableau de bord national' })).toBeVisible();
  });
});

test.describe('synchronisation pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const device = { deviceRef: ID, label: 'Synthetic tablet', operatorSubject: 'device.synthetic', keyId: 'a'.repeat(32), expiresAt: '2027-01-01T00:00:00Z', state: 'REVOKED', enrolledBy: 'admin', lastLocalSeq: 3 };
  const txs = [
    { localSeq: 3, subjectRef: 'subject:z', baseVersion: 0, finality: 'DRAFT', capturedAt: '2026-12-07T10:00:00Z', deviceHlc: 'x', serverHlc: 'y', outcome: 'CONFLICT', reason: null, appliedVersion: null, receivedAt: '2026-12-09T10:00:00Z', resolution: null },
    { localSeq: 2, subjectRef: 'subject:z', baseVersion: 0, finality: 'FINAL', capturedAt: '2026-12-07T09:00:00Z', deviceHlc: 'x', serverHlc: 'y', outcome: 'REJECTED', reason: 'OFFLINE_FINAL_NOT_ALLOWED', appliedVersion: null, receivedAt: '2026-12-09T10:00:00Z', resolution: null }];
  const handlers = {
    '/api/v1/synchronisation/devices$': (r: Route) => r.fulfill({ json: [device] }),
    '/api/v1/synchronisation/devices/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: device }),
    '/api/v1/synchronisation/devices/[0-9a-f-]{36}/transactions$': (r: Route) => r.fulfill({ json: txs }),
    '/api/v1/synchronisation/report$': (r: Route) => r.fulfill({ json: { devicesByState: { REVOKED: 1 }, wipeOutstanding: 1, transactions: 2, applied: 0, conflictsOpen: 1, rejectedByReason: { OFFLINE_FINAL_NOT_ALLOWED: 1 }, maxBacklogSeconds: 172800, rejectedDevices: [ID] } }),
  };
  test('conflicts wait for a person, final decisions are refused, and nothing is labelled offline-ready', async ({ page }) => {
    await stub(page, ['synchronisation.read', 'synchronisation.report.read', 'synchronisation.resolve'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/synchronisation');
    await expect(page.getByRole('heading', { level: 1, name: 'Synchronisation' })).toBeVisible();
    await expect(page.getByText('No clinical workflow is offline-ready')).toBeVisible();
    await expect(page.getByText('1 conflicting offline edits are waiting')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Enrol device' })).toHaveCount(0);
    await page.goto(`/synchronisation/records/${ID}`);
    await expect(page.getByText('final decisions cannot be made offline')).toBeVisible();
    await expect(page.getByText('Conflict, awaiting review')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Keep server version' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Revoke device' })).toHaveCount(0);
    await page.goto('/synchronisation/reports');
    await expect(page.getByText('2 d')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['synchronisation.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/synchronisation');
    await expect(page.getByRole('heading', { level: 1, name: 'Synchronisation' })).toBeVisible();
    await expect(page.getByText('Enregistrer un appareil')).toHaveCount(0);
  });
});

test.describe('data quality pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const issue = { issueId: ID, ruleCode: 'TIMELINESS_REPORT_OVERDUE', sourceRef: ID, severity: 'HIGH', observed: '0/1', state: 'CORRECTED', owner: 'dqofficer', correctionRef: 'fix:1', corrector: 'dqofficer', createdAt: '2026-12-08T10:00:00Z' };
  const handlers = {
    '/api/v1/reports/data-quality/issues$': (r: Route) => r.fulfill({ json: [issue] }),
    '/api/v1/reports/data-quality/issues/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: issue }),
    '/api/v1/reports/data-quality/report$': (r: Route) => r.fulfill({ json: { unresolvedByRule: { TIMELINESS_REPORT_OVERDUE: 1 }, unresolvedBySeverity: { HIGH: 1 }, resolved: 0, detectedByMonth: { '2026-12': 1 } } }),
  };
  test('a corrected issue waits for recalculation and the source record is never edited here', async ({ page }) => {
    await stub(page, ['reports.data-quality.read', 'reports.data-quality.report.read', 'reports.data-quality.detect'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/reports/data-quality');
    await expect(page.getByRole('heading', { level: 1, name: 'Data quality' })).toBeVisible();
    await expect(page.getByText('Corrected, awaiting recalculation')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Run quality checks' })).toBeVisible();
    await page.goto(`/reports/data-quality/records/${ID}`);
    await expect(page.getByText('The source record itself is not changed here.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Recalculate and resolve' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Report correction at source' })).toHaveCount(0);
    await page.goto('/reports/data-quality/reports');
    await expect(page.getByText('Unresolved issues').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['reports.data-quality.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/reports/data-quality');
    await expect(page.getByRole('heading', { level: 1, name: 'Qualité des données' })).toBeVisible();
  });
});

test.describe('notifications pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const msg = { messageId: ID, templateId: ID, recipientRef: 'officer.synthetic', channel: 'SMS', expiresAt: '2026-12-10T10:00:00Z', ackBy: '2026-12-09T12:00:00Z', state: 'SENT', detail: 'accepted:202', params: { facility: 'SYN-001', date: '2026-12-09' }, attempts: [{ attemptId: ID, httpStatus: 202, occurredAt: '2026-12-09T10:00:00Z' }], body: 'Report due for SYN-001 on 2026-12-09.' };
  const tpl = { templateId: ID, templateKey: 'REPORT_DUE', version: 1, channelClass: 'PUBLIC', bodyEn: 'Report due for {facility} on {date}.', bodyFr: 'Rapport attendu pour {facility} le {date}.', state: 'PROPOSED', proposedBy: 'admin' };
  const handlers = {
    '/api/v1/administration/notifications/templates$': (r: Route) => r.fulfill({ json: [tpl] }),
    '/api/v1/administration/notifications/messages$': (r: Route) => r.fulfill({ json: [msg] }),
    '/api/v1/administration/notifications/messages/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: msg }),
    '/api/v1/administration/notifications/inbox$': (r: Route) => r.fulfill({ json: [msg] }),
    '/api/v1/administration/notifications/report$': (r: Route) => r.fulfill({ json: { byState: { SENT: 1 }, deliveryFailures: 0, acknowledgedOnTime: 0, acknowledgedLate: 0, overdueUnacknowledged: 1 } }),
  };
  test('sent is not delivered or acknowledged, the route is labelled as a test, and approval needs a reference', async ({ page }) => {
    await stub(page, ['administration.notifications.read', 'administration.notifications.report.read', 'administration.notifications.decide', 'administration.notifications.acknowledge'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/notifications');
    await expect(page.getByRole('heading', { level: 1, name: 'Notification settings' })).toBeVisible();
    await expect(page.getByText('Test route: no real SMS').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Acknowledge' })).toBeVisible();
    await page.goto(`/administration/notifications/records/${ID}`);
    await expect(page.getByText('Sent is not delivered, and delivered is not acknowledged.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Send', exact: true })).toHaveCount(0);
    await page.goto('/administration/notifications/reports');
    await expect(page.getByText('Overdue, not acknowledged')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['administration.notifications.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/administration/notifications');
    await expect(page.getByRole('heading', { level: 1, name: 'Paramètres des notifications' })).toBeVisible();
    await expect(page.getByText('Route de test : aucun service SMS').first()).toBeVisible();
  });
});

test.describe('workflow pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const def = { defId: ID, workflowKey: 'CASE_REVIEW', version: 2, state: 'PROPOSED', proposedBy: 'admin', states: [{ key: 'DRAFT', kind: 'INITIAL', timeoutHours: 24 }, { key: 'REVIEW', kind: 'NORMAL', timeoutHours: null }, { key: 'DONE', kind: 'TERMINAL', timeoutHours: null }], transitions: [{ from: 'DRAFT', to: 'REVIEW', role: 'district_officer' }, { from: 'REVIEW', to: 'DONE', role: 'clinical_reviewer' }] };
  const inst = { instanceId: ID, defId: ID, workflowKey: 'CASE_REVIEW', version: 1, subjectRef: 'case:syn-1', current: 'REVIEW', terminal: false, enteredAt: '2026-12-08T10:00:00Z', next: [{ from: 'REVIEW', to: 'DONE', role: 'clinical_reviewer' }], history: [{ fromState: null, toState: 'DRAFT', actor: 'admin', at: '2026-12-08T09:00:00Z' }, { fromState: 'DRAFT', toState: 'REVIEW', actor: 'officer', at: '2026-12-08T10:00:00Z' }] };
  const handlers = {
    '/api/v1/administration/workflows/definitions$': (r: Route) => r.fulfill({ json: [def] }),
    '/api/v1/administration/workflows/instances$': (r: Route) => r.fulfill({ json: [inst] }),
    '/api/v1/administration/workflows/instances/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: inst }),
    '/api/v1/administration/workflows/report$': (r: Route) => r.fulfill({ json: { running: 1, finished: 0, stuck: [{ instanceId: ID, workflowKey: 'CASE_REVIEW', subjectRef: 'case:syn-1', state: 'REVIEW', hoursInState: 30, timeoutHours: 24 }], byDefinition: { 'CASE_REVIEW v1': 1 } } }),
  };
  test('a running case keeps its version, steps name the role that may take them, and stuck cases are listed', async ({ page }) => {
    await stub(page, ['administration.workflows.read', 'administration.workflows.definitions.read', 'administration.workflows.report.read', 'administration.workflows.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/workflows');
    await expect(page.getByRole('heading', { level: 1, name: 'Workflows' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Propose workflow' })).toHaveCount(0);
    await page.goto(`/administration/workflows/records/${ID}`);
    await expect(page.getByText('This case keeps the version it started on')).toBeVisible();
    await expect(page.getByRole('button', { name: /DONE \(Clinical reviewer\)/ })).toBeVisible();
    await page.goto('/administration/workflows/reports');
    await expect(page.getByText('30 / 24')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['administration.workflows.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/administration/workflows');
    await expect(page.getByRole('heading', { level: 1, name: 'Processus' })).toBeVisible();
  });
});

test.describe('forms pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const form = { formId: ID, formKey: 'FEVER_VISIT', version: 1, state: 'APPROVED', proposedBy: 'admin', responses: 2, fields: [
    { id: 'fever', type: 'CHOICE', required: true, labelEn: 'Fever', labelFr: 'Fièvre', choices: ['YES', 'NO'], min: null, max: null, showIfField: null, showIfValue: null, justificationRef: null },
    { id: 'fever_days', type: 'NUMBER', required: true, labelEn: 'Days of fever', labelFr: 'Jours de fièvre', choices: null, min: 0, max: 30, showIfField: 'fever', showIfValue: 'YES', justificationRef: null }] };
  const handlers = {
    '/api/v1/administration/forms/definitions$': (r: Route) => r.fulfill({ json: [form] }),
    '/api/v1/administration/forms/definitions/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: form }),
    '/api/v1/administration/forms/definitions/[0-9a-f-]{36}/responses$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/administration/forms/report$': (r: Route) => r.fulfill({ json: { formsByState: { APPROVED: 1 }, responsesByVersion: { 'FEVER_VISIT v1': 2 }, proposedNotPublished: [] } }),
  };
  test('a branch question appears only when its trigger is chosen, and French labels are used', async ({ page }) => {
    await stub(page, ['administration.forms.read', 'administration.forms.report.read', 'administration.forms.submit'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/forms');
    await expect(page.getByRole('heading', { level: 1, name: 'Forms' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Propose form' })).toHaveCount(0);
    await page.goto(`/administration/forms/records/${ID}`);
    await expect(page.getByLabel('Days of fever', { exact: true })).toHaveCount(0);
    await page.getByLabel('Fever', { exact: true }).selectOption('YES');
    await expect(page.getByLabel('Days of fever', { exact: true })).toBeVisible();
    await page.getByLabel('Fever', { exact: true }).selectOption('NO');
    await expect(page.getByLabel('Days of fever', { exact: true })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByLabel('Fièvre', { exact: true })).toBeVisible();
    await page.goto('/administration/forms/reports');
    await expect(page.getByText('FEVER_VISIT v1')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['administration.forms.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/administration/forms');
    await expect(page.getByRole('heading', { level: 1, name: 'Formulaires' })).toBeVisible();
  });
});

test.describe('data exchange pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const inbox = [{ seq: 2, sourceNamespace: 'lab-syn', eventId: 'ev-3', sourceRef: 'sample:1', sourceVersion: 3, outcome: 'QUARANTINED', reason: 'VERSION_GAP', receivedAt: '2026-12-09T10:00:00Z' }, { seq: 1, sourceNamespace: 'lab-syn', eventId: 'ev-1', sourceRef: 'sample:1', sourceVersion: 1, outcome: 'APPLIED', reason: null, receivedAt: '2026-12-09T09:00:00Z' }];
  const out = { eventId: ID, destination: 'mock:ok', purpose: 'case_notification', contractVersion: 'v1', state: 'ACKNOWLEDGED', attempts: 1, createdAt: '2026-12-09T09:00:00Z' };
  const handlers = {
    '/api/v1/integrations/exchanges/inbound$': (r: Route) => r.fulfill({ json: inbox }),
    '/api/v1/integrations/exchanges/outbound$': (r: Route) => r.fulfill({ json: [out] }),
    '/api/v1/integrations/exchanges/outbound/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: out }),
    '/api/v1/integrations/exchanges/report$': (r: Route) => r.fulfill({ json: { outboxPending: 0, outboxDeadLettered: 1, oldestPendingSeconds: 0, quarantined: 1, rejectedByReason: { HASH_MISMATCH: 2 }, appliedBySource: { 'lab-syn': 1 }, highestVersionBySource: { 'lab-syn': 1 } } }),
  };
  test('a gap is quarantined and visible, acknowledged is not approved, and the route is labelled as a test', async ({ page }) => {
    await stub(page, ['integrations.exchanges.read', 'integrations.exchanges.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/integrations/exchanges');
    await expect(page.getByRole('heading', { level: 1, name: 'Data exchanges' })).toBeVisible();
    await expect(page.getByText('Test route: no real partner system').first()).toBeVisible();
    await expect(page.getByText('an earlier version is missing')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Apply quarantined messages now' })).toHaveCount(0);
    await page.goto(`/integrations/exchanges/records/${ID}`);
    await expect(page.getByText('Acknowledged means the other system received it.')).toBeVisible();
    await page.goto('/integrations/exchanges/reports');
    await expect(page.getByText('content does not match its hash')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['integrations.exchanges.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/integrations/exchanges');
    await expect(page.getByRole('heading', { level: 1, name: 'Échanges de données' })).toBeVisible();
  });
});

test.describe('documents pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const doc = { docId: ID, ownerRef: 'officer', subjectRef: 'case:syn-1', classification: 'RESTRICTED', contentType: 'application/pdf', retentionUntil: '2027-12-01', state: 'QUARANTINED', legalHold: false, latestVersion: 1, sha256: 'a'.repeat(64), sizeBytes: 100, createdAt: '2026-12-09T10:00:00Z' };
  const handlers = {
    '/api/v1/documents$': (r: Route) => r.fulfill({ json: [doc] }),
    '/api/v1/documents/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: doc }),
    '/api/v1/documents/report$': (r: Route) => r.fulfill({ json: { byState: { QUARANTINED: 1 }, quarantined: 1, infected: 0, heldPastRetention: 0, retentionExpiredNotDisposed: 0 } }),
  };
  test('a quarantined document cannot be downloaded, and the scanner is labelled as a test', async ({ page }) => {
    await stub(page, ['documents.read', 'documents.report.read', 'documents.upload'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/documents');
    await expect(page.getByRole('heading', { level: 1, name: 'Documents' })).toBeVisible();
    await expect(page.getByText('The scanner here is a test scanner').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Upload to quarantine' })).toBeVisible();
    await page.goto(`/documents/records/${ID}`);
    await expect(page.getByText('Quarantined: it cannot be read until it has been scanned')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Download' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Scan now' })).toBeVisible();
    await page.goto('/documents/reports');
    await expect(page.getByText('Waiting in quarantine')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['documents.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/documents');
    await expect(page.getByRole('heading', { level: 1, name: 'Documents' })).toBeVisible();
    await expect(page.getByText('Déposer un document')).toHaveCount(0);
  });
});

test.describe('developer portal pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const client = { clientId: ID, name: 'Synthetic live partner', environment: 'LIVE', contractVersion: 'v1', certFingerprint: 'ab'.repeat(32), rateLimitPerMinute: 60, scopes: ['report.read'], state: 'PENDING', requestedBy: 'partner', activeCredentials: 0, conformancePassed: false };
  const handlers = {
    '/api/v1/integrations/developer-portal/clients$': (r: Route) => r.fulfill({ json: [client] }),
    '/api/v1/integrations/developer-portal/clients/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: client }),
    '/api/v1/integrations/developer-portal/report$': (r: Route) => r.fulfill({ json: { clientsByState: { 'LIVE PENDING': 1 }, liveReadiness: { NOT_CONFORMANT: 1 }, usageByOutcome: { BAD_SECRET: 2 } } }),
  };
  test('a facility system names its facility, and a closed facility is shown', async ({ page }) => {
    let sent: Record<string, unknown> | null = null;
    await stub(page, ['integrations.developer-portal.read', 'integrations.developer-portal.register'], { ...handlers, '/api/v1/integrations/developer-portal/clients$': (r: Route) => { if (r.request().method() === 'POST') { sent = r.request().postDataJSON(); return r.fulfill({ json: client }); } return r.fulfill({ json: [client] }); },
      '/api/v1/integrations/developer-portal/clients/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { ...client, facilityCode: 'SYN-001', facilityActive: false } }) });
    await signIn(page, '/sign-in');
    await page.goto('/integrations/developer-portal');
    await page.getByLabel('Client name').fill('Hospital system');
    await page.getByLabel('Health facility it sends for').fill('SYN-001');
    await page.getByLabel('sandbox.read').check();
    await page.getByRole('button', { name: 'Register client' }).click();
    await expect.poll(() => sent).toMatchObject({ facilityCode: 'SYN-001' });
    await expect(page.getByText('Not open: live access is refused')).toBeVisible();
  });
  test('a live client gets no credential before conformance and approval, and the portal offers only fixed scopes', async ({ page }) => {
    await stub(page, ['integrations.developer-portal.read', 'integrations.developer-portal.report.read', 'integrations.developer-portal.register', 'integrations.developer-portal.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/integrations/developer-portal');
    await expect(page.getByRole('heading', { level: 1, name: 'Developer portal' })).toBeVisible();
    await expect(page.getByRole('checkbox', { name: 'sandbox.read' })).toBeVisible();
    await expect(page.getByRole('checkbox', { name: 'report.read' })).toHaveCount(0);
    await page.getByLabel('Environment', { exact: true }).selectOption('LIVE');
    await expect(page.getByRole('checkbox', { name: 'report.read' })).toBeVisible();
    await page.goto(`/integrations/developer-portal/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Issue a credential' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await page.goto('/integrations/developer-portal/reports');
    await expect(page.getByText('Not yet conformant')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['integrations.developer-portal.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/integrations/developer-portal');
    await expect(page.getByRole('heading', { level: 1, name: 'Portail développeurs' })).toBeVisible();
  });
});

test.describe('report export pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const exp = { exportId: ID, period: '2026-11', recipientRef: 'mock:ok', indicatorSet: 'national-v1', definitionHash: 'a'.repeat(64), revision: 1, supersedes: null, state: 'SENT', createdBy: 'analyst', superseded: false, attempts: 1,
    figures: [{ key: 'MALARIA_DEATHS', value: null, status: 'NOT_CONFIGURED', source: 'MALARIA', freshness: 'NO_DATA' }, { key: 'IMMUNISATION_PEOPLE', value: 0, status: 'OK', source: 'IMMUNISATION', freshness: 'FRESH' }], feeds: [{ source: 'MALARIA', lastReceived: null, freshness: 'NO_DATA' }] };
  const handlers = {
    '/api/v1/reports/exports$': (r: Route) => r.fulfill({ json: [exp] }),
    '/api/v1/reports/exports/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: exp }),
    '/api/v1/reports/exports/report$': (r: Route) => r.fulfill({ json: { drafts: 0, approved: 0, sent: 1, reconciled: 0, sendFailed: 0, rejected: 0, supersededRevisions: 0, byRecipient: { 'mock:ok': 1 } } }),
  };
  test('sent is not received, a missing figure is not zero, and the route is labelled as a test', async ({ page }) => {
    await stub(page, ['reports.exports.read', 'reports.exports.report.read', 'reports.exports.send'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/reports/exports');
    await expect(page.getByRole('heading', { level: 1, name: 'Report exports' })).toBeVisible();
    await expect(page.getByText('Test route: no real recipient').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Prepare snapshot' })).toHaveCount(0);
    await page.goto(`/reports/exports/records/${ID}`);
    await expect(page.getByText('It is not received until a receipt is reconciled.')).toBeVisible();
    await expect(page.getByText('Not configured at the source')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Reconcile receipt' })).toBeDisabled();
    await page.goto('/reports/exports/reports');
    await expect(page.getByText('Sent, awaiting receipt').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['reports.exports.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/reports/exports');
    await expect(page.getByRole('heading', { level: 1, name: 'Exports de rapports' })).toBeVisible();
  });
});

test.describe('outbreak alert pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const ev = { evaluationId: ID, thresholdId: ID, conditionCode: 'B50', asOf: '2026-12-09', windowStart: '2026-11-26', caseCount: 1, completenessPercent: null, outcome: 'INCONCLUSIVE_LOW_COMPLETENESS', review: null, reviewReason: null, note: 'REPORTING_TOO_INCOMPLETE_TO_CONCLUDE', createdAt: '2026-12-09T10:00:00Z' };
  const handlers = {
    '/api/v1/surveillance/alerts/thresholds$': (r: Route) => r.fulfill({ json: [{ thresholdId: ID, conditionCode: 'B50', windowDays: 14, minCases: 3, minCompletenessPercent: 80, versionLabel: 'v1', state: 'APPROVED', proposedBy: 'epi' }] }),
    '/api/v1/surveillance/alerts/evaluations$': (r: Route) => r.fulfill({ json: [ev] }),
    '/api/v1/surveillance/alerts/evaluations/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ev }),
    '/api/v1/surveillance/alerts/report$': (r: Route) => r.fulfill({ json: { evaluations: 1, signals: 0, inconclusive: 1, reviewed: 0, investigated: 0, dismissed: 0, meanHoursToReview: 0, falseSignalPercent: 0 } }),
  };
  test('thin reporting is inconclusive and never shown as no outbreak, and a signal is never a confirmed outbreak', async ({ page }) => {
    await stub(page, ['surveillance.alerts.read', 'surveillance.alerts.report.read', 'surveillance.alerts.evaluate'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/alerts');
    await expect(page.getByRole('heading', { level: 1, name: 'Outbreak alerts' })).toBeVisible();
    await expect(page.getByText('A threshold signal is not a confirmed outbreak.').first()).toBeVisible();
    await expect(page.getByText('Inconclusive: reporting too incomplete').first()).toBeVisible();
    await page.goto(`/surveillance/alerts/records/${ID}`);
    await expect(page.getByText('This is not the same as no outbreak.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Open an investigation' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Dismiss with reason' })).toBeDisabled();
    await page.goto('/surveillance/alerts/reports');
    await expect(page.getByText('Alert latency and false signals').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('the epidemic curve is by symptom onset and counts unknown onsets separately', async ({ page }) => {
    let asked = '';
    await stub(page, ['surveillance.alerts.read', 'surveillance.alerts.report.read'], { ...handlers,
      '/api/v1/surveillance/alerts/epi-curve': (r: Route) => { asked = r.request().url(); return r.fulfill({ json: { conditionCode: 'B50', from: '2026-12-01', to: '2026-12-03',
        days: [{ onsetDate: '2026-12-01', cases: 2 }, { onsetDate: '2026-12-02', cases: 0 }, { onsetDate: '2026-12-03', cases: 1 }], casesWithoutOnset: 4 } }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/alerts/reports');
    await page.getByLabel('Condition code', { exact: true }).fill('B50');
    await page.getByRole('button', { name: 'Show curve' }).click();
    const table = page.getByRole('table', { name: 'Epidemic curve by symptom onset' });
    await expect(table.getByRole('row').filter({ hasText: '2026-12-01' })).toContainText('2');
    await expect(table.getByRole('row').filter({ hasText: '2026-12-02' })).toContainText('0');
    await expect(page.getByText('Cases without a known onset date:')).toContainText('4');
    expect(new URL(asked).searchParams.get('conditionCode')).toBe('B50');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['surveillance.alerts.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/surveillance/alerts');
    await expect(page.getByRole('heading', { level: 1, name: 'Alertes d’épidémie' })).toBeVisible();
  });
});

test.describe('programme definition pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const fx = (over: object) => ({ fixtureId: 'f1', label: 'Notified late', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'B50', hoursToNotify: 48, expectMatch: true, expectOnTime: true, passed: false, ...over });
  const pack = {
    packId: ID, programmeRef: 'malaria', versionLabel: 'v1', environment: 'SYNTHETIC', state: 'DRAFT', casePolicyId: ID, diseaseCode: 'B50', codeSystem: 'ICD-10-WHO', codeVersion: '2019', notifyWithinHours: 24,
    workflowDefId: ID, workflowKey: 'case-follow-up', workflowVersion: 1, formId: null, formKey: null, formVersion: null, valueSetReleaseId: null, valueSetSystem: null, valueSetVersion: null,
    reportPolicyRef: 'report-policy:monthly', authoredBy: 'steward', clinicalSigner: null, authorityApprover: null, approvalRef: null, effectiveFrom: null, effectiveTo: null,
    run: { runId: ID, total: 2, failed: 1, passed: false, at: '2026-12-09T10:00:00Z' }, fixtures: [fx({}), fx({ fixtureId: 'f2', label: 'Other condition', conditionCode: 'A00', hoursToNotify: null, expectMatch: false, expectOnTime: null, passed: true })], history: [],
  };
  const handlers = {
    '/api/v1/reports/programme-definitions$': (r: Route) => r.fulfill({ json: [pack] }),
    '/api/v1/reports/programme-definitions/references$': (r: Route) => r.fulfill({ json: { policies: [{ id: ID, label: 'B50 (ICD-10-WHO 2019)' }], workflows: [{ id: ID, label: 'case-follow-up v1' }], forms: [], valueSets: [] } }),
    '/api/v1/reports/programme-definitions/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: pack }),
    '/api/v1/reports/programme-definitions/active$': (r: Route) => r.fulfill({ json: { programmeRef: 'malaria', date: '2026-12-09', pack: { ...pack, state: 'ACTIVE' } } }),
    '/api/v1/reports/programme-definitions/report$': (r: Route) => r.fulfill({ json: { packs: 1, byState: { DRAFT: 1 }, fixtureRuns: 1, failedFixtureRuns: 1, active: [], approvals: [] } }),
  };
  test('a pack with failing sample cases cannot move on, and the pages use readable routes', async ({ page }) => {
    await stub(page, ['reports.programme-definitions.read', 'reports.programme-definitions.report.read', 'reports.programme-definitions.draft', 'reports.programme-definitions.fixtures', 'reports.programme-definitions.sign'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/reports/programme-definitions');
    await expect(page.getByRole('heading', { level: 1, name: 'Programme definitions' })).toBeVisible();
    await expect(page.getByText('A synthetic pack can never go live in a tenant marked as production.')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Draft a programme pack' })).toBeVisible();
    await expect(page.getByRole('table', { name: 'Programme packs' }).getByText('malaria')).toBeVisible();
    await page.getByLabel('Programme', { exact: true }).last().fill('malaria');
    await page.getByRole('button', { name: 'Look up' }).click();
    await expect(page.getByText('was governed by version v1')).toBeVisible();
    await page.goto(`/reports/programme-definitions/records/${ID}`);
    await expect(page.getByRole('alert').filter({ hasText: '1 of 2 sample cases did not behave as expected' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Run the sample cases' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Sign off clinically' })).toHaveCount(0);
    await expect(page.getByText('Not as expected').first()).toBeVisible();
    await page.goto('/reports/programme-definitions/reports');
    await expect(page.getByRole('heading', { name: 'Active packs' })).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['reports.programme-definitions.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/reports/programme-definitions');
    await expect(page.getByRole('heading', { level: 1, name: 'Définitions de programme' })).toBeVisible();
  });
});

test.describe('laboratory result pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const res = { resultId: ID, specimenRef: 'spec:001', testCode: 'RDT-1', systemUri: 'https://synthetic.example/lab-tests', methodCode: 'RDT', resultValue: 'positive', interpretation: 'POSITIVE', resultKind: 'FINAL', sourceVersion: 1, state: 'UNVERIFIED', reasonCode: null, effective: false, confirmsCase: false, supersededByVersion: null, episodeId: null, linkStillConfirms: false, receivedBy: 'officer', verifiedBy: null, receivedAt: '2026-12-09T10:00:00Z', verifiedAt: null };
  const handlers = {
    '/api/v1/surveillance/laboratory/results$': (r: Route) => r.fulfill({ json: [res] }),
    '/api/v1/surveillance/laboratory/results/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: res }),
    '/api/v1/surveillance/laboratory/denominators$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/laboratory/report': (r: Route) => r.fulfill({ json: { period: '2026-12', rows: [{ testCode: 'RDT-1', period: '2026-12', verifiedEffective: 2, positive: 1, negative: 1, indeterminate: 0, pendingVerification: 1, corrected: 0, denominator: null, positivityPercent: null, note: 'DENOMINATOR_NOT_APPROVED' }] } }),
  };
  test('an unverified result cannot confirm a case and positivity shows no figure without an approved denominator', async ({ page }) => {
    await stub(page, ['surveillance.laboratory.read', 'surveillance.laboratory.report.read', 'surveillance.laboratory.verify'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/laboratory');
    await expect(page.getByRole('heading', { level: 1, name: 'Laboratory results' })).toBeVisible();
    await expect(page.getByText('An unverified result never confirms a case', { exact: false }).first()).toBeVisible();
    await expect(page.getByText('Awaiting verification').first()).toBeVisible();
    await page.goto(`/surveillance/laboratory/records/${ID}`);
    await expect(page.getByText('This result is not verified yet. It cannot confirm a case or count in positivity.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify result' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Reject with reason' })).toBeDisabled();
    await page.goto('/surveillance/laboratory/reports');
    await expect(page.getByText('Test positivity').first()).toBeVisible();
    await expect(page.getByText('No approved denominator: no figure').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a verifier withdraws a verified result with a reason, after confirming', async ({ page }) => {
    const ok = { ...res, state: 'VERIFIED', effective: true, confirmsCase: true, verifiedBy: 'v', verifiedAt: '2026-12-09T11:00:00Z' }; const sent: unknown[] = [];
    await stub(page, ['surveillance.laboratory.read', 'surveillance.laboratory.verify'], { ...handlers, '/api/v1/surveillance/laboratory/results/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ok }),
      '/api/v1/surveillance/laboratory/results/[0-9a-f-]{36}/withdrawal$': (r: Route) => { sent.push(r.request().postDataJSON()); return r.fulfill({ json: { ...ok, state: 'WITHDRAWN', effective: false, confirmsCase: false, reasonCode: 'SPECIMEN_MIX_UP' } }); } });
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/laboratory/records/${ID}`);
    await page.getByLabel('Reason for withdrawing').fill('SPECIMEN_MIX_UP');
    await page.getByRole('button', { name: 'Withdraw this result' }).click();
    expect(sent).toEqual([]);
    await page.getByRole('button', { name: /^(Confirm|Yes)/ }).first().click();
    await expect(page.getByText('The laboratory withdrew this result.', { exact: false })).toBeVisible();
    expect(sent).toEqual([{ reasonCode: 'SPECIMEN_MIX_UP' }]);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['surveillance.laboratory.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/surveillance/laboratory');
    await expect(page.getByRole('heading', { level: 1, name: 'Résultats de laboratoire' })).toBeVisible();
  });
});

test.describe('outbreak response pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const inc = {
    incidentId: ID, incidentRef: 'OB-STUB-1', signalRef: ID, conditionCode: 'B50', status: 'INVESTIGATING', commander: 'commander.synthetic', pendingTransferId: null, pendingTransferTo: null, protocolRef: null, reviewRef: null,
    caseRefs: [{ ref: '33333333-3333-4333-8333-333333333331', at: '2026-12-09T10:00:00Z' }], sampleRefs: [{ ref: 'sample:stub-1', at: '2026-12-09T10:00:00Z' }],
    tasks: [{ taskId: ID, title: 'Trace contacts', actionOwner: 'district.synthetic', dueAt: '2026-12-01T10:00:00Z', done: false, overdue: true, outcomeRef: null, doneAt: null }], createdAt: '2026-12-08T10:00:00Z',
  };
  const handlers = {
    '/api/v1/surveillance/outbreaks/incidents$': (r: Route) => r.fulfill({ json: [inc] }),
    '/api/v1/surveillance/outbreaks/incidents/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: inc }),
    '/api/v1/surveillance/outbreaks/protocols$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/outbreaks/report$': (r: Route) => r.fulfill({ json: { incidents: 1, openIncidents: 1, investigating: 1, confirmed: 0, ruledOut: 0, closed: 0, noActionYet: 0, tasks: 1, tasksDone: 0, tasksOverdue: 1, meanHoursToFirstAction: 1.5 } }),
    '/api/v1/surveillance/alerts/evaluations$': (r: Route) => r.fulfill({ json: [] }),
  };
  test('an investigating incident shows overdue work, and only a reviewer can decide', async ({ page }) => {
    await stub(page, ['surveillance.outbreaks.read', 'surveillance.outbreaks.report.read', 'surveillance.outbreaks.manage', 'surveillance.outbreaks.task'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/outbreaks');
    await expect(page.getByRole('heading', { level: 1, name: 'Outbreak response' })).toBeVisible();
    await expect(page.getByText('An outbreak is never confirmed by the incident commander.')).toBeVisible();
    await expect(page.getByRole('row', { name: /OB-STUB-1/ }).getByText('Under investigation')).toBeVisible();
    await page.goto(`/surveillance/outbreaks/records/${ID}`);
    await expect(page.getByText('Trace contacts')).toBeVisible();
    await expect(page.getByText('Overdue').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Link case' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Confirm outbreak' })).toHaveCount(0); // deciding needs the reviewer capability
    await page.goto('/surveillance/outbreaks/reports');
    await expect(page.getByText('Mean time to first action').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('the protocol register shows the version in force and a reviewer approves with a reference', async ({ page }) => {
    const pr = (v: number, state: string, inForce: boolean) => ({ protocolId: `00000000-0000-4000-8000-00000000000${v}`, protocolRef: 'protocol:malaria-ob', version: v, conditionCode: 'B50',
      title: 'Malaria outbreak investigation', steps: `Steps of version ${v}`, proposedBy: 'author', state, inForce });
    let decided: Record<string, unknown> | null = null;
    await stub(page, ['surveillance.outbreaks.read', 'surveillance.outbreaks.protocols.decide'], { ...handlers,
      '/api/v1/surveillance/outbreaks/protocols$': (r: Route) => r.fulfill({ json: [pr(3, 'PROPOSED', false), pr(2, 'APPROVED', true), pr(1, 'APPROVED', false)] }),
      '/api/v1/surveillance/outbreaks/protocols/[0-9a-f-]{36}/decision$': (r: Route) => { decided = r.request().postDataJSON(); return r.fulfill({ json: pr(3, 'APPROVED', true) }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/outbreaks');
    const table = page.getByRole('table', { name: 'Response and investigation protocols' });
    await expect(table.getByRole('row').filter({ hasText: 'v2' })).toContainText('In force');
    await expect(table.getByRole('row').filter({ hasText: 'v1' })).toContainText('Replaced by a newer version');
    await expect(page.getByRole('button', { name: 'Propose a protocol version' })).toHaveCount(0); // no propose capability
    const approve = table.getByRole('row').filter({ hasText: 'v3' }).getByRole('button', { name: 'Approve' });
    await expect(approve).toBeDisabled(); // an approval reference is required first
    await page.getByLabel('Approval reference', { exact: true }).fill('approval:ob-1');
    await approve.click();
    await expect.poll(() => decided).toEqual({ decision: 'APPROVE', approvalRef: 'approval:ob-1' });
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a reviewer sees the decision controls; French labels', async ({ page }) => {
    await stub(page, ['surveillance.outbreaks.read', 'surveillance.outbreaks.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/outbreaks/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Confirm outbreak' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Link case' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Confirmer l’épidémie' })).toBeVisible();
    await page.goto('/surveillance/outbreaks');
    await expect(page.getByRole('heading', { level: 1, name: 'Réponse aux épidémies' })).toBeVisible();
  });
});

test.describe('contact tracing pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const contact = {
    contactId: ID, incidentId: ID, personLink: 'link:stub-contact-1', exposureDate: '2026-12-07', exposureKind: 'HOUSEHOLD', purposeRef: 'purpose:stub-1', assignee: 'tester', outcome: 'SYMPTOMATIC', outcomeAt: '2026-12-09T10:00:00Z',
    escalated: true, escalatedAt: '2026-12-09T10:00:00Z', escalationAcknowledgedAt: null, createdAt: '2026-12-08T10:00:00Z',
  };
  const set = { incidentId: ID, incidentRef: 'OB-STUB-1', conditionCode: 'B50', retentionUntil: '2027-01-08', restricted: false, closedAt: null, contacts: 1, assigned: 1 };
  const handlers = {
    '/api/v1/surveillance/contacts/sets$': (r: Route) => r.fulfill({ json: [set] }),
    '/api/v1/surveillance/contacts/purposes$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/contacts/assigned$': (r: Route) => r.fulfill({ json: [contact] }),
    '/api/v1/surveillance/contacts/incidents/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { set, contacts: [contact] } }),
    '/api/v1/surveillance/contacts/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: contact }),
    '/api/v1/surveillance/contacts/report$': (r: Route) => r.fulfill({ json: { sets: 1, restrictedSets: 0, contacts: 1, assigned: 1, followedUp: 1, unreachable: 0, escalations: 1, escalationsAcknowledged: 0, completionPercent: 100, meanEscalationHours: null } }),
    '/api/v1/surveillance/outbreaks/incidents$': (r: Route) => r.fulfill({ json: [{ incidentId: ID, incidentRef: 'OB-STUB-1', conditionCode: 'B50', status: 'INVESTIGATING' }] }),
  };
  test('the purpose register shows the version in force, a privacy officer approves, and retention restricts without deleting', async ({ page }) => {
    const pu = (v: number, state: string, inForce: boolean) => ({ purposeId: `00000000-0000-4000-8000-00000000000${v}`, purposeRef: 'purpose:tracing', version: v, description: `Use of version ${v}`,
      legalBasis: 'basis:act', maxRetentionDays: 90, proposedBy: 'author', state, inForce });
    let decided: Record<string, unknown> | null = null; let ran = false;
    await stub(page, ['surveillance.contacts.read', 'surveillance.contacts.purposes.decide', 'surveillance.contacts.close'], { ...handlers,
      '/api/v1/surveillance/contacts/purposes$': (r: Route) => r.fulfill({ json: [pu(3, 'PROPOSED', false), pu(2, 'APPROVED', true), pu(1, 'APPROVED', false)] }),
      '/api/v1/surveillance/contacts/purposes/[0-9a-f-]{36}/decision$': (r: Route) => { decided = r.request().postDataJSON(); return r.fulfill({ json: pu(3, 'APPROVED', true) }); },
      '/api/v1/surveillance/contacts/retention-runs$': (r: Route) => { ran = true; return r.fulfill({ json: { closed: 2, asOf: '2026-12-12' } }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/contacts');
    const table = page.getByRole('table', { name: 'Approved purposes and retention' });
    await expect(table.getByRole('row').filter({ hasText: 'v2' })).toContainText('In force');
    await expect(table.getByRole('row').filter({ hasText: 'v1' })).toContainText('Replaced by a newer version');
    await expect(page.getByRole('button', { name: 'Propose a purpose version' })).toHaveCount(0);
    await page.getByLabel('Approval reference', { exact: true }).fill('approval:pu-1');
    await table.getByRole('row').filter({ hasText: 'v3' }).getByRole('button', { name: 'Approve' }).click();
    await expect.poll(() => decided).toEqual({ decision: 'APPROVE', approvalRef: 'approval:pu-1' });
    await expect(page.getByText('Nothing is deleted.')).toBeVisible();
    await page.getByRole('button', { name: 'Apply retention now' }).click();
    await expect(page.getByRole('status').filter({ hasText: 'Contact sets restricted by this run' })).toContainText('2');
    expect(ran).toBe(true);
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a tracer sees assigned contacts and can record an outcome; a symptomatic contact shows its escalation', async ({ page }) => {
    await stub(page, ['surveillance.contacts.read', 'surveillance.contacts.outcome'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/contacts');
    await expect(page.getByRole('heading', { level: 1, name: 'Contact tracing' })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'My assigned contacts' })).toBeVisible();
    await expect(page.getByRole('row', { name: /link:stub-contact-1/ }).first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record contact' })).toHaveCount(0); // recording needs the create capability
    await page.goto(`/surveillance/contacts/records/${ID}`);
    await expect(page.getByText('Escalated to the incident commander').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record outcome' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Assign tracer' })).toHaveCount(0);
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a commander records, assigns and acknowledges; reports are aggregate; French labels', async ({ page }) => {
    await stub(page, ['surveillance.contacts.read', 'surveillance.contacts.report.read', 'surveillance.contacts.create', 'surveillance.contacts.assign', 'surveillance.contacts.acknowledge', 'surveillance.outbreaks.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/contacts');
    await expect(page.getByRole('button', { name: 'Record contact' })).toBeVisible();
    await page.getByRole('button', { name: 'Show contacts' }).click();
    await expect(page.getByRole('row', { name: /link:stub-contact-1/ })).toBeVisible();
    await page.goto(`/surveillance/contacts/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Acknowledge escalation' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Assign tracer' })).toBeVisible();
    await page.goto('/surveillance/contacts/reports');
    await expect(page.getByText('Mean time to acknowledge an escalation').first()).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByText('Délai moyen d’accusé de réception d’un signalement').first()).toBeVisible();
    await page.goto('/surveillance/contacts');
    await expect(page.getByRole('heading', { level: 1, name: 'Traçage des contacts' })).toBeVisible();
  });
});

test.describe('health indicator pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const fixture = (over: object) => ({ fixtureId: 'f1', label: 'Typical month', numerator: 6, denominator: 8, exclusions: 0, expectedStatus: 'VALUE', expectedValue: 75, actualStatus: 'VALUE', actualValue: 75, passed: true, ...over });
  const ind = { indicatorId: ID, key: 'dose-coverage', version: 1, name: 'Dose coverage', numeratorKey: 'IMMUNISATION_ACTIVE_DOSES', denominatorKey: 'IMMUNISATION_PEOPLE', exclusionKeys: [], scale: 'PERCENT', unit: '% of registered people', provenance: 'ref:synthetic-methods-note',
    formulaHash: 'b'.repeat(64), state: 'PUBLISHED', createdBy: 'steward', snapshots: 2, fixtures: [fixture({}), fixture({ fixtureId: 'f2', label: 'No denominator', denominator: null, expectedStatus: 'UNDEFINED', expectedValue: null, actualStatus: 'UNDEFINED', actualValue: null })] };
  const snap = (over: object) => ({ snapshotId: ID, indicatorId: ID, key: 'dose-coverage', version: 1, period: '2026-11', status: 'UNDEFINED', numerator: null, denominator: null, excluded: null, value: null, scale: 'PERCENT', unit: '% of registered people', definitionHash: 'c'.repeat(64), smallCellThreshold: 5, generatedBy: 'steward', feeds: [{ source: 'IMMUNISATION', lastReceived: null, freshness: 'NO_DATA' }], ...over });
  const handlers = {
    '/api/v1/analytics/indicators$': (r: Route) => r.fulfill({ json: [ind] }),
    '/api/v1/analytics/indicators/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ind }),
    '/api/v1/analytics/indicators/[0-9a-f-]{36}/snapshots$': (r: Route) => r.fulfill({ json: [snap({}), snap({ snapshotId: 'a'.repeat(8) + '-' + 'a'.repeat(4) + '-' + 'a'.repeat(4) + '-' + 'a'.repeat(4) + '-' + 'a'.repeat(12), period: '2026-10', status: 'SUPPRESSED' })] }),
    '/api/v1/analytics/indicators/report$': (r: Route) => r.fulfill({ json: { drafts: 0, published: 1, retired: 0, rejected: 0, snapshots: 2, undefined: 1, suppressed: 1, byKey: { 'dose-coverage': 1 } } }),
  };
  test('an undefined result is not zero, a small count is withheld, and a published version offers no editing', async ({ page }) => {
    await stub(page, ['analytics.indicators.read', 'analytics.indicators.report.read', 'analytics.indicators.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/analytics/indicators');
    await expect(page.getByRole('heading', { level: 1, name: 'Health indicators' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Save draft' })).toHaveCount(0);
    await page.goto(`/analytics/indicators/records/${ID}`);
    await expect(page.getByText('A published version never changes.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Add sample' })).toHaveCount(0);
    await expect(page.getByText('Undefined means the denominator is missing, zero or fully excluded.')).toBeVisible();
    await expect(page.getByText('Withheld results involve a small count')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Retire' })).toBeDisabled();
    await page.goto('/analytics/indicators/reports');
    await expect(page.getByText('Indicator status').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['analytics.indicators.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/analytics/indicators');
    await expect(page.getByRole('heading', { level: 1, name: 'Indicateurs de santé' })).toBeVisible();
  });
});

test.describe('emergency coordination pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const em = {
    emergencyId: ID, emergencyRef: 'EM-STUB-1', title: 'Synthetic cholera emergency', incidentId: null, status: 'OPEN', coordinator: 'emcoord.synthetic', level: 'LEVEL_2',
    levelRequests: [
      { requestId: ID, level: 'LEVEL_2', reasonCode: 'cases_rising', requestedBy: 'emcoord.synthetic', requestedAt: '2026-12-08T10:00:00Z', state: 'DECLARED', authorityRef: 'authority:stub-1', decidedBy: 'emauth.synthetic' },
      { requestId: '22222222-2222-4222-8222-222222222222', level: 'LEVEL_3', reasonCode: 'spread_to_second_region', requestedBy: 'emcoord.synthetic', requestedAt: '2026-12-09T10:00:00Z', state: 'PENDING', authorityRef: null, decidedBy: null },
    ],
    actions: [{ actionId: ID, title: 'Open treatment centre', actionOwner: 'district.synthetic', dueAt: '2026-12-01T10:00:00Z', state: 'PENDING', overdue: true, outcomeRef: null, reasonCode: null }],
    resources: [{ resourceId: ID, kind: 'oral_rehydration_kits', quantity: 500, requestedBy: 'emcoord.synthetic', state: 'REQUESTED', fulfilmentRef: null }],
    communications: [{ commId: ID, audience: 'general_public', textRef: 'text:stub-1', author: 'emcoord.synthetic', state: 'DRAFT' }],
    reviewRef: null, createdAt: '2026-12-08T10:00:00Z',
  };
  const handlers = {
    '/api/v1/emergencies/coordination/emergencies$': (r: Route) => r.fulfill({ json: [em] }),
    '/api/v1/emergencies/coordination/emergencies/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: em }),
    '/api/v1/emergencies/coordination/report$': (r: Route) => r.fulfill({ json: { emergencies: 1, open: 1, closed: 0, undeclared: 0, level1: 0, level2: 1, level3: 0, escalationsPending: 1, resourceRequests: 1, resourcesUnfulfilled: 1, actions: 1, actionsOverdue: 1, communicationsIssued: 0, communicationsPendingApproval: 1 } }),
  };
  test('a coordinator sees the level, overdue work and an unofficial draft, but cannot declare or approve', async ({ page }) => {
    await stub(page, ['emergencies.coordination.read', 'emergencies.coordination.report.read', 'emergencies.coordination.manage', 'emergencies.coordination.open'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/emergencies/coordination');
    await expect(page.getByRole('heading', { level: 1, name: 'Emergency coordination' })).toBeVisible();
    await expect(page.getByText('Nothing here is declared automatically.')).toBeVisible();
    await expect(page.getByRole('row', { name: /EM-STUB-1/ }).getByText('Level 2')).toBeVisible();
    await page.goto(`/emergencies/coordination/records/${ID}`);
    await expect(page.getByText('Open treatment centre')).toBeVisible();
    await expect(page.getByText('Overdue').first()).toBeVisible();
    await expect(page.getByText('Draft, not official')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Declare this level' })).toHaveCount(0); // declaring needs the authority capability
    await expect(page.getByRole('button', { name: 'Approve text' })).toHaveCount(0); // approving a communication needs the reviewer capability
    await expect(page.getByRole('button', { name: 'Close emergency' })).toHaveCount(0);
    await page.goto('/emergencies/coordination/reports');
    await expect(page.getByText('Communications waiting for approval').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('the authority sees the declaration controls; French labels', async ({ page }) => {
    await stub(page, ['emergencies.coordination.read', 'emergencies.coordination.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/emergencies/coordination/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Declare this level' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Assign action' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Déclarer ce niveau' })).toBeVisible();
    await page.goto('/emergencies/coordination');
    await expect(page.getByRole('heading', { level: 1, name: 'Coordination des urgences' })).toBeVisible();
  });
});

test.describe('population denominator pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const line = (over: object) => ({ areaCode: 'SYN-D1', ageBand: '0-4', sex: 'female', population: 5000, ciLower: 4980, ciUpper: 5020, suppressed: false, ...over });
  const ver = { versionId: ID, referenceYear: 2022, kind: 'PROJECTION', projection: true, source: 'census:synthetic', method: 'cohort component', projectionMethod: 'linear growth', confidenceLevel: 90, supersedesVersionId: null, supersessionReason: null,
    state: 'PROPOSED', superseded: false, contentHash: 'c'.repeat(64), lineCount: 2, proposedBy: 'popsteward', proposedAt: '2026-12-01T10:00:00Z', decidedBy: null, lines: [line({}), line({ sex: 'male', population: null, ciLower: null, ciUpper: null, suppressed: true })] };
  const handlers = {
    '/api/v1/analytics/population$': (r: Route) => r.fulfill({ json: [{ ...ver, lines: [] }] }),
    '/api/v1/analytics/population/denominator$': (r: Route) => r.fulfill({ json: r.request().url().includes('ageBand=5-14') ? { available: false } : { available: true, versionId: ID, referenceYear: 2022, kind: 'ESTIMATE', source: 'census:synthetic', method: 'cohort component', projectionMethod: null, confidenceLevel: 95, line: line({}) } }),
    '/api/v1/analytics/population/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ver }),
    '/api/v1/analytics/population/report$': (r: Route) => r.fulfill({ json: { totalAreas: 3, coveredAreas: 1, coveragePercent: 33.3, uncoveredAreas: ['SYN-D2', 'SYN-R1'], coveredAreasByYear: { '2022': 1 }, pendingVersions: 1, pendingVersionIds: [ID], approvedVersions: 1, supersededVersions: 0, rejectedVersions: 0, staleYears: 5,
      staleVersions: [{ versionId: ID, referenceYear: 2015, ageYears: 11 }], smallCountThreshold: 5 } }),
  };
  test('a missing denominator is not zero, a projection is labelled, small counts are withheld and an approver sees the decision', async ({ page }) => {
    await stub(page, ['analytics.population.read', 'analytics.population.report.read', 'analytics.population.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/analytics/population');
    await expect(page.getByRole('heading', { level: 1, name: 'Population denominators' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Save proposal' })).toHaveCount(0);
    await page.getByLabel('Area code', { exact: true }).fill('SYN-D1');
    await page.getByRole('button', { name: 'Look up', exact: true }).click();
    await expect(page.getByText('5000')).toBeVisible();
    await page.getByLabel('Age band', { exact: true }).fill('5-14');
    await page.getByRole('button', { name: 'Look up', exact: true }).click();
    await expect(page.getByText('There is no approved denominator for this area, age band, sex and year.')).toBeVisible();
    await page.goto(`/analytics/population/records/${ID}`);
    await expect(page.getByText('This is a projection, not a count or survey estimate. Method: linear growth')).toBeVisible();
    await expect(page.getByText('Counts below 5 are withheld, and so are the totals that would reveal them.')).toBeVisible();
    await expect(page.getByRole('cell', { name: 'Withheld' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await page.goto('/analytics/population/reports');
    await expect(page.getByText('Coverage and freshness').first()).toBeVisible();
    await expect(page.getByText('1 / 3 (33.3%)')).toBeVisible();
    await expect(page.getByText('SYN-D2, SYN-R1')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['analytics.population.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/analytics/population');
    await expect(page.getByRole('heading', { level: 1, name: 'Dénominateurs de population' })).toBeVisible();
  });
});

test.describe('vaccination campaign pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const camp = {
    campaignId: ID, campaignRef: 'CMP-STUB-1', name: 'Synthetic measles campaign', vaccineCode: 'PENTA', scheduleVersion: 'stub-v1', roundLabel: 'ROUND-1', startsOn: '2026-12-01', endsOn: '2026-12-10', planner: 'campplanner.synthetic', status: 'OPEN',
    targets: [{ targetId: ID, areaRef: 'area-1', targetSize: 1000, sourceRef: 'census:stub-1', proposedBy: 'campplanner.synthetic', state: 'PROPOSED', decidedBy: null, approvalRef: null }],
    assignments: [{ assignmentId: ID, siteRef: 'site-a', teamRef: 'team-1', siteLead: 'camplead.synthetic', lotRef: 'LOT-1', dosesIssued: 600, administered: 400, wasted: 20, returned: 0, writtenOff: 0, unaccounted: 180, reconciled: false, writeOffReason: null }],
    evidence: [{ evidenceId: ID, assignmentId: ID, day: '2026-12-02', administered: 400, wasted: 20, returned: 0, evidenceRef: 'tally:stub-1', recordedBy: 'camplead.synthetic', voided: false }],
    approvedDenominator: null, issued: 600, administered: 400, wasted: 20, returned: 0, coveragePercent: null, wastagePercent: '3.3', reviewRef: null,
  };
  const handlers = {
    '/api/v1/programmes/vaccination-campaigns/campaigns$': (r: Route) => r.fulfill({ json: [camp] }),
    '/api/v1/programmes/vaccination-campaigns/campaigns/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: camp }),
    '/api/v1/programmes/vaccination-campaigns/report$': (r: Route) => r.fulfill({ json: {
      rounds: [{ roundLabel: 'ROUND-1', campaigns: 1, closed: 0, issued: 600, administered: 400, wasted: 20, returned: 0, approvedDenominator: null, campaignsWithoutApprovedDenominator: 1, coveragePercent: null, wastagePercent: '3.3' }],
      exceptions: [{ campaignId: ID, campaignRef: 'CMP-STUB-1', assignmentId: ID, siteRef: 'site-a', lotRef: 'LOT-1', dosesIssued: 600, difference: 180, code: 'UNEXPLAINED_DIFFERENCE', reasonCode: null }] } }),
  };
  test('a planner sees coverage as unavailable without an approved target, and cannot approve, record counts or close', async ({ page }) => {
    await stub(page, ['programmes.vaccination-campaigns.read', 'programmes.vaccination-campaigns.report.read', 'programmes.vaccination-campaigns.plan'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/vaccination-campaigns');
    await expect(page.getByRole('heading', { level: 1, name: 'Vaccination campaigns' })).toBeVisible();
    await expect(page.getByText('They never become individual vaccination records', { exact: false })).toBeVisible();
    await expect(page.getByRole('row', { name: /CMP-STUB-1/ }).getByText('Not available')).toBeVisible();
    await page.goto(`/programmes/vaccination-campaigns/records/${ID}`);
    await expect(page.getByText('No target population is approved yet, so coverage cannot be calculated. It is not zero.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Record counts' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Close campaign' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Assign site and lot' })).toBeVisible();
    await page.route((u) => u.pathname === '/api/v1/programmes/vaccination-campaigns/report/export', (r) => r.fulfill({ body: 'field,value\n', contentType: 'text/csv' }));
    await page.goto('/programmes/vaccination-campaigns/reports');
    await expect(page.getByRole('row', { name: /ROUND-1/ }).getByText('Not available').first()).toBeVisible();
    const download = page.waitForEvent('download');
    await page.getByLabel('Who will receive this file').fill('Ministry of Health');
    await page.getByRole('button', { name: 'Export report (CSV)' }).click();
    expect((await download).suggestedFilename()).toBe('vaccination-campaigns-report.csv');
    await expect(page.getByText('doses issued do not equal administered, wasted and returned', { exact: false })).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('an epi officer sees approval, reconciliation and close controls; French labels', async ({ page }) => {
    await stub(page, ['programmes.vaccination-campaigns.read', 'programmes.vaccination-campaigns.approve', 'programmes.vaccination-campaigns.reconcile', 'programmes.vaccination-campaigns.close'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/vaccination-campaigns/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Reconcile this lot' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Close campaign' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Assign site and lot' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Clôturer la campagne' })).toBeVisible();
    await page.goto('/programmes/vaccination-campaigns');
    await expect(page.getByRole('heading', { level: 1, name: 'Campagnes de vaccination' })).toBeVisible();
  });
});

test.describe('cold chain pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const reading = { readingId: ID, sensorRef: 'SENSOR-STUB', lotRef: 'LOT-STUB', reading: 11.2, unit: 'CEL', observedAt: '2026-12-08T10:00:00Z', receivedAt: '2026-12-08T10:00:05Z', sensorState: 'CALIBRATED', calibrationRef: 'cal:stub', policyVersion: 'v1', assessment: 'EXCURSION', excursionId: ID };
  const ex = {
    excursionId: ID, lotRef: 'LOT-STUB', productRef: 'PRODUCT-STUB', sensorRef: 'SENSOR-STUB', locationRef: 'store-1', sourceOwner: 'stockowner.synthetic', policyVersion: 'v1', minC: 2, maxC: 8, maxMinutesOutside: 30,
    detectedAt: '2026-12-08T10:00:00Z', state: 'QUARANTINED', quarantines: [{ requestId: ID, reasonCode: 'temperature_excursion', requestedBy: 'coldofficer.synthetic', addressedTo: 'stockowner.synthetic', requestedAt: '2026-12-08T10:05:00Z', state: 'CONFIRMED', ref: 'location:q-1', reasonOfDecline: null, respondedBy: 'stockowner.synthetic' }],
    dispositions: [], executionRef: null, minutesToDisposition: null, readings: [reading],
  };
  const handlers = {
    '/api/v1/logistics/cold-chain/alerts$': (r: Route) => r.fulfill({ json: [{ sensorRef: 'SENSOR-GHOST', assessment: 'ALERT_UNKNOWN_SENSOR', lastObservedAt: '2026-12-08T11:00:00Z', readings: 2 }] }),
    '/api/v1/logistics/cold-chain/excursions$': (r: Route) => r.fulfill({ json: [ex] }),
    '/api/v1/logistics/cold-chain/excursions/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ex }),
    '/api/v1/logistics/cold-chain/sensors$': (r: Route) => r.fulfill({ json: [{ sensorRef: 'SENSOR-STUB', locationRef: 'store-1', calibrationRef: 'cal:stub', calibratedUntil: '2027-01-01', calibrationState: 'CALIBRATED', lastReadingAt: null, freshness: 'NO_DATA' }] }),
    '/api/v1/logistics/cold-chain/lots$': (r: Route) => r.fulfill({ json: [{ lotId: ID, lotRef: 'LOT-STUB', productRef: 'PRODUCT-STUB', locationRef: 'store-1', sourceOwner: 'stockowner.synthetic' }] }),
    '/api/v1/logistics/cold-chain/policies$': (r: Route) => r.fulfill({ json: [{ policyId: ID, productRef: 'PRODUCT-STUB', versionLabel: 'v1', minC: 2, maxC: 8, maxMinutesOutside: 30, proposedBy: 'coldofficer.synthetic', state: 'PROPOSED', approvedBy: null, approvalRef: null }] }),
    '/api/v1/logistics/cold-chain/readings$': (r: Route) => r.fulfill({ json: [reading] }),
    '/api/v1/logistics/cold-chain/report$': (r: Route) => r.fulfill({ json: { readings: 5, notAssessed: 1, excursions: 1, openExcursions: 1, awaitingQuarantineRequest: 0, openQuarantines: 1, released: 0, discarded: 0, retestPending: 0, reconciled: 0, unknownSensorAlerts: 2, uncalibratedSensorAlerts: 0, sensorsWithOpenAlert: 1, sensorsSilent: 0, sensorsNeverReported: 1, dispositioned: 0, averageMinutesToDisposition: null } }),
  };
  test('an officer sees alerts and a quarantined lot but has no decision or approval controls; missing time is not zero', async ({ page }) => {
    await stub(page, ['logistics.cold-chain.read', 'logistics.cold-chain.report.read', 'logistics.cold-chain.ingest', 'logistics.cold-chain.quarantine'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/logistics/cold-chain');
    await expect(page.getByRole('heading', { level: 1, name: 'Cold chain monitoring' })).toBeVisible();
    await expect(page.getByText('There is no standard temperature range here')).toBeVisible();
    await expect(page.getByRole('row', { name: /SENSOR-GHOST/ }).getByText('Alert: unknown sensor')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve limits' })).toHaveCount(0);
    await page.goto(`/logistics/cold-chain/records/${ID}`);
    await expect(page.getByText('In quarantine').first()).toBeVisible();
    await expect(page.getByText('Not decided yet')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Release' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Confirm quarantine' })).toHaveCount(0);
    await page.goto('/logistics/cold-chain/reports');
    await expect(page.getByText('Readings from unknown sensors')).toBeVisible();
    await expect(page.getByRole('row', { name: /Average time/ }).getByText('Not decided yet')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a reviewer sees the approval control, the disposer sees decisions; French labels', async ({ page }) => {
    await stub(page, ['logistics.cold-chain.read', 'logistics.cold-chain.decide', 'logistics.cold-chain.dispose'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/logistics/cold-chain');
    await expect(page.getByRole('button', { name: 'Approve limits' })).toBeDisabled();
    await page.goto(`/logistics/cold-chain/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Release' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Retest' })).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Libérer' })).toBeVisible();
    await page.goto('/logistics/cold-chain');
    await expect(page.getByRole('heading', { level: 1, name: 'Suivi de la chaîne du froid' })).toBeVisible();
  });
});

test.describe('vaccine safety pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rep = {
    reportId: ID, reportRef: 'AE-STUB-1', patientLink: 'link:stub-1', exposure: 'LINKED_DOSE', doseId: ID, vaccineCode: 'MEASLES', doseAdministeredAt: '2026-12-05T10:00:00Z', onsetTime: '2026-12-05T16:00:00Z', hoursFromDoseToOnset: 6,
    eventCode: 'ANAPHYLAXIS', seriousness: 'SERIOUS', association: 'TEMPORAL_ONLY', causality: 'NOT_ASSESSED', status: 'ASSIGNED', urgency: 'URGENT', urgentCare: true, submittedBy: 'vsreporter.synthetic', triagedBy: 'reviewer.synthetic',
    assessor: 'tester', assessedBy: null, reviewRef: null, assessedAt: null, officialOutcome: null, outcomes: [], createdAt: '2026-12-05T17:00:00Z',
  };
  const handlers = {
    '/api/v1/surveillance/vaccine-safety/reports$': (r: Route) => r.fulfill({ json: [rep] }),
    '/api/v1/surveillance/vaccine-safety/reports/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rep }),
    '/api/v1/surveillance/vaccine-safety/report$': (r: Route) => r.fulfill({ json: { reports: 1, serious: 1, nonSerious: 0, unknownExposure: 0, awaitingAssessment: 1, urgentAwaitingAssessment: 1, assessed: 0, meanHoursToAssessment: null, byStatus: [{ seriousness: 'SERIOUS', status: 'ASSIGNED', reports: 1 }] } }),
  };
  test('a serious event shows the urgent-care notice, timing is not causality, and the report shows missing latency as no data', async ({ page }) => {
    await stub(page, ['surveillance.vaccine-safety.read', 'surveillance.vaccine-safety.report.read', 'surveillance.vaccine-safety.submit'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/vaccine-safety');
    await expect(page.getByRole('heading', { level: 1, name: 'Vaccine safety' })).toBeVisible();
    await expect(page.getByText('Immediate care is given by the treating clinician outside this system.')).toBeVisible();
    await expect(page.getByRole('row', { name: /AE-STUB-1/ }).getByText('Not assessed')).toBeVisible();
    await page.goto(`/surveillance/vaccine-safety/records/${ID}`);
    await expect(page.getByText('Urgent care notice').first()).toBeVisible();
    await expect(page.getByText('Timing only, not proof of cause').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record assessment' })).toHaveCount(0); // needs the assess capability
    await page.goto('/surveillance/vaccine-safety/reports');
    await expect(page.getByText('No data yet (nothing assessed)')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('the assigned assessor sees the assessment form; French labels', async ({ page }) => {
    await stub(page, ['surveillance.vaccine-safety.read', 'surveillance.vaccine-safety.assess'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/vaccine-safety/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record assessment' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record triage' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Enregistrer l’évaluation' })).toBeVisible();
    await page.goto('/surveillance/vaccine-safety');
    await expect(page.getByRole('heading', { level: 1, name: 'Sécurité vaccinale' })).toBeVisible();
  });
});

test.describe('medicine safety pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rep = {
    reportId: ID, reportRef: 'PV-STUB-1', reportType: 'ADR', patientLink: 'link:stub-1', exposure: 'LISTED_PRODUCT', productRef: 'PROD-STUB', medicineCode: 'AMOXICILLIN', batchRef: 'LOT-STUB', reactionCode: 'ANAPHYLAXIS', defectCode: null,
    exposureStart: null, onsetTime: '2026-12-05T16:00:00Z', seriousness: 'SERIOUS', association: 'TEMPORAL_ONLY', finding: 'NOT_ASSESSED', status: 'ASSIGNED', urgency: 'URGENT', urgentCare: true, submittedBy: 'pvofficer.synthetic',
    triagedBy: 'reviewer.synthetic', assessor: 'tester', assessedBy: null, reviewRef: null, assessedAt: null, officialOutcome: null, outcomes: [], createdAt: '2026-12-05T17:00:00Z',
  };
  const handlers = {
    '/api/v1/surveillance/pharmacovigilance/reports$': (r: Route) => r.fulfill({ json: [rep] }),
    '/api/v1/surveillance/pharmacovigilance/reports/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rep }),
    '/api/v1/surveillance/pharmacovigilance/products$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/pharmacovigilance/thresholds$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/pharmacovigilance/evaluations$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/pharmacovigilance/report$': (r: Route) => r.fulfill({ json: { reports: 1, adr: 1, quality: 0, serious: 1, awaitingAssessment: 1, urgentAwaitingAssessment: 1, assessed: 0, meanHoursToAssessment: null, signalsForReview: 0, signalsReviewed: 0, signalsInvestigated: 0, signalsDismissed: 0, submissionsRecorded: 0, byStatus: [{ reportType: 'ADR', status: 'ASSIGNED', reports: 1 }] } }),
  };
  test('a serious report shows the urgent-care notice, timing is not a finding, and missing turnaround shows as no data', async ({ page }) => {
    await stub(page, ['surveillance.pharmacovigilance.read', 'surveillance.pharmacovigilance.report.read', 'surveillance.pharmacovigilance.submit'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/pharmacovigilance');
    await expect(page.getByRole('heading', { level: 1, name: 'Medicine safety' })).toBeVisible();
    await expect(page.getByText('Immediate care is given by the treating clinician outside this system.')).toBeVisible();
    await expect(page.getByRole('row', { name: /PV-STUB-1/ }).getByText('Not assessed')).toBeVisible();
    await page.goto(`/surveillance/pharmacovigilance/records/${ID}`);
    await expect(page.getByText('Urgent care notice').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record assessment' })).toHaveCount(0);
    await page.goto('/surveillance/pharmacovigilance/reports');
    await expect(page.getByText('No data yet (nothing assessed)')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('the assigned assessor sees the assessment form; French labels', async ({ page }) => {
    await stub(page, ['surveillance.pharmacovigilance.read', 'surveillance.pharmacovigilance.assess'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/pharmacovigilance/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record assessment' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record triage' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Enregistrer l’évaluation' })).toBeVisible();
    await page.goto('/surveillance/pharmacovigilance');
    await expect(page.getByRole('heading', { level: 1, name: 'Sécurité des médicaments' })).toBeVisible();
  });
});

test.describe('research and evaluation pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const OUT = '22222222-2222-2222-2222-222222222222';
  const req = { requestId: ID, title: 'Synthetic uptake study', researchQuestion: 'Did uptake change?', protocolRef: 'protocol:SYN-1', ethicsRef: 'ethics:SYN-IRB', dataUseAgreementRef: 'dua:SYN-3', recipientRef: 'mock:ok', variables: ['IMMUNISATION_PEOPLE', 'IMMUNISATION_ACTIVE_DOSES'],
    retentionDays: 365, expiresOn: '2027-06-30', state: 'PROPOSED', contentHash: 'd'.repeat(64), proposedBy: 'researcher', proposedAt: '2026-12-01T10:00:00Z', decidedBy: null, decisionRef: null, outputs: [{ outputId: OUT, period: '2026-11', state: 'DRAFT', createdBy: 'researcher' }] };
  const out = { outputId: OUT, requestId: ID, period: '2026-11', level: 'AGGREGATE', definitionHash: 'e'.repeat(64), state: 'DRAFT', createdBy: 'researcher', attempts: 0,
    figures: [{ variable: 'IMMUNISATION_PEOPLE', value: 8, status: 'OK' }, { variable: 'IMMUNISATION_ACTIVE_DOSES', value: null, status: 'SUPPRESSED' }, { variable: 'MALARIA_DEATHS', value: null, status: 'NOT_CONFIGURED' }],
    feeds: [{ source: 'IMMUNISATION', lastReceived: '2026-12-01T09:00:00Z', freshness: 'FRESH' }] };
  const ev = { evaluationId: ID, evaluationKey: 'uptake-evaluation', version: 1, question: 'Did coverage change?', comparisonStart: '2025-01', comparisonEnd: '2025-12', indicators: [{ indicatorId: ID, key: 'dose-coverage', version: 1, name: 'Dose coverage', state: 'PUBLISHED' }],
    findings: 'Coverage rose.', state: 'PROPOSED', superseded: false, contentHash: 'f'.repeat(64), createdBy: 'researcher', decidedBy: null };
  const handlers = {
    '/api/v1/analytics/research$': (r: Route) => r.fulfill({ json: [req] }),
    '/api/v1/analytics/research/evaluations$': (r: Route) => r.fulfill({ json: [ev] }),
    '/api/v1/analytics/research/outputs/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: out }),
    '/api/v1/analytics/research/report$': (r: Route) => r.fulfill({ json: { requestsByState: { APPROVED: 1, PROPOSED: 1 }, outputsByState: { RECONCILED: 1 }, evaluationsByState: { APPROVED: 1 },
      approvedStudies: [{ requestId: ID, title: 'Synthetic uptake study', recipientRef: 'mock:ok', state: 'APPROVED', expiresOn: '2027-06-30', retentionDays: 365, outputsReleased: 1, outputsPending: 0 }], expiringWithin30Days: [], figuresSuppressed: 1, figuresNotConfigured: 2, smallCountThreshold: 5 } }),
    '/api/v1/analytics/research/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: req }),
  };
  test('a reviewer sees aggregate-only wording, withheld and missing figures, and cannot decide without a reference', async ({ page }) => {
    await stub(page, ['analytics.research.read', 'analytics.research.report.read', 'analytics.research.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/analytics/research');
    await expect(page.getByRole('heading', { level: 1, name: 'Research and evaluation' })).toBeVisible();
    await expect(page.getByText('This module releases aggregate figures only.', { exact: false }).first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Save request' })).toHaveCount(0);
    await expect(page.getByRole('cell', { name: 'Synthetic uptake study' })).toBeVisible();
    await page.goto(`/analytics/research/records/${ID}`);
    await expect(page.getByText('ethics:SYN-IRB')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
    await page.getByRole('button', { name: 'Show', exact: true }).click();
    await expect(page.getByText('Withheld (small count)')).toBeVisible();
    await expect(page.getByText('Not configured at the source')).toBeVisible();
    await expect(page.getByText('It is not zero.', { exact: false })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve output' })).toBeDisabled();
    await expect(page.getByRole('button', { name: 'Send', exact: true })).toHaveCount(0);
    await page.goto('/analytics/research/reports');
    await expect(page.getByText('Approved studies and data-use audit').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a researcher can propose, cannot decide, and French labels exist', async ({ page }) => {
    await stub(page, ['analytics.research.read', 'analytics.research.propose'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/analytics/research');
    await expect(page.getByRole('heading', { level: 1, name: 'Recherche et évaluation' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Enregistrer la demande' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approuver', exact: true })).toHaveCount(0);
  });
});

test.describe('map snapshot pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const cell = (over: object) => ({ areaCode: 'SYN-D1', areaName: 'Synthetic district one', numerator: 12, denominator: 60000, denominatorRef: ID, ratePer100k: 20, reportingFacilities: 2, status: 'OK', ...over });
  const snap = { snapshotId: ID, geographyVersionId: ID, geographyAuthorityRef: 'authority:synthetic', geographyEffectiveFrom: '2024-01-01', level: 'DISTRICT', indicatorRef: 'CASE_SIGNALS_CLASSIFIED', conditionCode: null, periodStart: '2025-01-01', periodEnd: '2025-12-31',
    populationYear: 2025, smallCountThreshold: 5, definitionHash: 'd'.repeat(64), contentHash: 'c'.repeat(64), unmappedSignals: 2, sourceWatermark: '2026-12-01T10:00:00Z', freshness: 'STALE', state: 'DRAFT', createdBy: 'geoanalyst', decidedBy: null,
    cells: [cell({}), cell({ areaCode: 'SYN-D2', areaName: 'Synthetic district two', numerator: null, denominator: null, ratePer100k: null, reportingFacilities: 0, status: 'NOT_AVAILABLE' }),
      cell({ areaCode: 'SYN-D3', areaName: 'Synthetic district three', numerator: null, ratePer100k: null, status: 'SUPPRESSED' }), cell({ areaCode: 'SYN-D4', areaName: 'Synthetic district four', denominator: null, denominatorRef: null, ratePer100k: null, status: 'UNDEFINED' })] };
  const handlers = {
    '/api/v1/analytics/maps$': (r: Route) => r.fulfill({ json: [{ ...snap, cells: [] }] }),
    '/api/v1/analytics/maps/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: snap }),
    '/api/v1/analytics/maps/report$': (r: Route) => r.fulfill({ json: { geographies: [{ versionId: ID, authorityRef: 'authority:synthetic', effectiveFrom: '2024-01-01' }], snapshotsByState: { DRAFT: 1 }, cellsByStatus: { OK: 1, NOT_AVAILABLE: 1 }, snapshotsWithUnmappedSignals: 1, smallCountThreshold: 5 } }),
  };
  test('a missing denominator or area is never zero, small counts are withheld, there are no pins and an approver sees the decision', async ({ page }) => {
    await stub(page, ['analytics.maps.read', 'analytics.maps.report.read', 'analytics.maps.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/analytics/maps');
    await expect(page.getByRole('heading', { level: 1, name: 'Maps' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Prepare snapshot' })).toHaveCount(0);
    await page.goto(`/analytics/maps/records/${ID}`);
    await expect(page.getByText('This snapshot only holds totals for whole administrative areas. It contains no address, coordinate or point for any person.')).toBeVisible();
    await expect(page.getByRole('listitem').filter({ hasText: '20 per 100,000' })).toBeVisible();
    await expect(page.getByRole('listitem').filter({ hasText: 'Not available for this area' })).toBeVisible();
    await expect(page.getByRole('listitem').filter({ hasText: 'Withheld: small count' })).toBeVisible();
    await expect(page.getByRole('listitem').filter({ hasText: 'Rate undefined: no approved population figure' })).toBeVisible();
    await expect(page.getByRole('row', { name: /Synthetic district two/ }).getByText('Not available for this area')).toBeVisible();
    await expect(page.getByText('Counts below 5 are withheld, and so is the rate they would reveal.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve snapshot' })).toBeDisabled();
    await page.goto('/analytics/maps/reports');
    await expect(page.getByText('Snapshots and area status').first()).toBeVisible();
    await expect(page.getByText('authority:synthetic')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('French labels', async ({ page }) => {
    await stub(page, ['analytics.maps.read'], handlers);
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/analytics/maps');
    await expect(page.getByRole('heading', { level: 1, name: 'Cartes' })).toBeVisible();
  });
});

test.describe('child health pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const child = {
    childId: ID, familyName: 'Stubfamily', givenName: 'Stubchild', birthDate: '2025-06-01', gender: 'female', areaCode: 'SYN-CH-D1', status: 'REFERRAL_OPEN', createdBy: 'chw.synthetic', createdAt: '2026-12-01T10:00:00Z',
    immunisation: { linked: true, overdue: 1, due: 0, given: 3 },
    measurements: [
      { measurementId: ID, measurementCode: 'MUAC', measurement: 110, unit: 'mm', measurementMethod: 'TAPE', sourceEvidence: 'evidence:card-stub', measuredOn: '2026-12-01', ageAtEventMonths: 18, actor: 'chw.synthetic',
        verification: 'VERIFIED', verifiedBy: 'chclinician.synthetic', evaluationId: ID, classification: 'NO_CRITERION_MET', criteriaVersion: 'syn-1' },
      { measurementId: '22222222-2222-2222-2222-222222222222', measurementCode: 'WEIGHT', measurement: 9.5, unit: 'kg', measurementMethod: 'SCALE', sourceEvidence: 'evidence:scale-stub', measuredOn: '2026-12-02', ageAtEventMonths: 18,
        actor: 'chw.synthetic', verification: null, verifiedBy: null, evaluationId: null, classification: null, criteriaVersion: null }],
    referrals: [{ referralId: ID, evaluationId: ID, referralRef: 'referral:stub-1', assignee: 'chw2.synthetic', dueOn: '2026-12-05', actor: 'chofficer.synthetic', outcome: null, outcomeBy: null, overdue: true }],
  };
  const handlers = {
    '/api/v1/programmes/child-health/records(\\?.*)?$': (r: Route) => r.fulfill({ json: { items: [child], asOf: '2026-12-10T10:00:00Z', unverifiedMeasurements: 1, openReferrals: 1 } }),
    '/api/v1/programmes/child-health/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: child }),
    '/api/v1/programmes/child-health/report(\\?.*)?$': (r: Route) => r.fulfill({ json: { definitionVersion: 'syn-1', packVersion: 'v1', periodStart: '2025-12-10', periodEnd: '2026-12-10', areaCode: null, suppressionThreshold: 5,
      denominatorAvailable: false, denominatorSource: null, denominatorYear: null, screeningCoveragePercent: null, referralCompletionPercent: null, unverifiedMeasurements: 1, sourceWatermark: '2026-12-01T10:00:00Z',
      cells: [{ indicator: 'CHILDREN_REGISTERED', value: 7, suppressed: false }, { indicator: 'CHILDREN_UNDER_FIVE', value: 7, suppressed: false }, { indicator: 'CHILDREN_SCREENED', value: 6, suppressed: false },
        { indicator: 'REFERRALS_ASSIGNED', value: null, suppressed: true }, { indicator: 'REFERRALS_COMPLETED', value: 0, suppressed: false }, { indicator: 'REFERRALS_OVERDUE', value: null, suppressed: true }, { indicator: 'IMMUNISATION_OVERDUE', value: 0, suppressed: false }] } }),
  };
  test('a community health worker records evidence but cannot verify; the report withholds small cells and never shows a missing denominator as zero', async ({ page }) => {
    await stub(page, ['programmes.child-health.read', 'programmes.child-health.report.read', 'programmes.child-health.register', 'programmes.child-health.measure', 'programmes.child-health.referral.outcome'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/child-health');
    await expect(page.getByRole('heading', { level: 1, name: 'Child health and nutrition' })).toBeVisible();
    await expect(page.getByRole('row', { name: /Stubfamily/ }).getByText('Referral open')).toBeVisible();
    await page.goto(`/programmes/child-health/records/${ID}`);
    await expect(page.getByText('evidence:scale-stub')).toBeVisible();
    await expect(page.getByText('Awaiting verification').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Record measurement' })).toBeVisible();
    await expect(page.getByText('1 overdue, 0 due now, 3 given')).toBeVisible();
    await page.goto('/programmes/child-health/reports');
    await expect(page.getByText('Withheld (small number)').first()).toBeVisible();
    await expect(page.getByText('Not available for this area and year')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a clinician can verify and evaluate; French labels', async ({ page }) => {
    await stub(page, ['programmes.child-health.read', 'programmes.child-health.verify', 'programmes.child-health.evaluate'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/child-health/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record measurement' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Assign referral' })).toHaveCount(0);
  });
  test('criteria: a proposed rule set is approved only with an approval reference; a proposal posts the rules', async ({ page }) => {
    const set = { criteriaId: ID, versionLabel: 'CH-SYN-2', state: 'PROPOSED', proposedBy: 'officer.synthetic', decidedBy: null, approvalRef: null, packVersion: null,
      rules: [{ lineNo: 1, measurementCode: 'MUAC', unit: 'mm', method: 'TAPE', minAgeMonths: 6, maxAgeMonths: 59, lowerBound: null, upperBound: 115, classification: 'SAM' }] };
    const posted: { path: string; body: unknown }[] = [];
    const record = (r: Route) => { posted.push({ path: new URL(r.request().url()).pathname, body: r.request().postDataJSON() }); return r.fulfill({ json: { ...set, state: 'APPROVED' } }); };
    await stub(page, ['programmes.child-health.read', 'programmes.child-health.criteria.propose', 'programmes.child-health.criteria.decide'], {
      ...handlers,
      '/api/v1/programmes/child-health/criteria$': (r: Route) => (r.request().method() === 'POST' ? record(r) : r.fulfill({ json: [set] })),
      '/api/v1/programmes/child-health/criteria/[0-9a-f-]{36}/decision$': record,
    });
    await signIn(page, '/sign-in');
    await page.goto('/programmes/child-health');
    await expect(page.getByRole('heading', { name: 'Growth criteria' })).toBeVisible();
    await expect(page.getByText('Proposed by officer.synthetic')).toBeVisible();
    const approve = page.getByRole('button', { name: 'Approve', exact: true });
    await expect(approve).toBeDisabled();
    await page.getByLabel('Approval reference').fill('approval:syn-ch-2');
    await approve.click();
    await expect.poll(() => posted.length).toBe(1);
    expect(posted[0]).toEqual({ path: `/api/v1/programmes/child-health/criteria/${ID}/decision`, body: { decision: 'APPROVE', approvalRef: 'approval:syn-ch-2' } });
    await page.getByLabel('Version').fill('CH-SYN-3');
    await page.getByLabel('Method').fill('TAPE');
    await page.getByLabel('Minimum age (months)').fill('6');
    await page.getByLabel('Maximum age (months)').fill('59');
    await page.getByLabel('Upper bound').fill('115');
    await page.getByLabel('Result against approved criteria').fill('SAM');
    await page.getByRole('button', { name: 'Propose criteria' }).click();
    await expect.poll(() => posted.length).toBe(2);
    expect(posted[1].body).toMatchObject({ versionLabel: 'CH-SYN-3', rules: [{ measurementCode: 'MUAC', unit: 'mm', method: 'TAPE', minAgeMonths: 6, maxAgeMonths: 59, lowerBound: null, upperBound: 115, classification: 'SAM' }] });
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('criteria: the proposer cannot decide their own proposal, readers see decisions without actions', async ({ page }) => {
    const own = { criteriaId: ID, versionLabel: 'CH-SYN-4', state: 'PROPOSED', proposedBy: 'tester', decidedBy: null, approvalRef: null, packVersion: null,
      rules: [{ lineNo: 1, measurementCode: 'MUAC', unit: 'mm', method: 'TAPE', minAgeMonths: 6, maxAgeMonths: 59, lowerBound: null, upperBound: 115, classification: 'SAM' }] };
    const done = { ...own, criteriaId: '22222222-2222-4222-8222-222222222222', versionLabel: 'CH-SYN-1', state: 'APPROVED', proposedBy: 'officer.synthetic', decidedBy: 'clinician.synthetic', approvalRef: 'approval:syn-ch-1', packVersion: 'v1' };
    const extra = { ...handlers, '/api/v1/programmes/child-health/criteria$': (r: Route) => r.fulfill({ json: [own, done] }) };
    await stub(page, ['programmes.child-health.read', 'programmes.child-health.criteria.propose', 'programmes.child-health.criteria.decide'], extra);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/child-health');
    await expect(page.getByText('Your proposal: another clinician must decide')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
    await expect(page.getByText('Decided by clinician.synthetic · approval approval:syn-ch-1')).toBeVisible();
    await page.context().clearCookies();
    const reader = await page.context().newPage();
    await stub(reader, ['programmes.child-health.read'], extra);
    await signIn(reader, '/sign-in');
    await reader.goto('/programmes/child-health');
    await expect(reader.getByRole('heading', { name: 'Growth criteria' })).toBeVisible();
    await expect(reader.getByText('Awaiting a clinician decision')).toBeVisible();
    await expect(reader.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
    await expect(reader.getByRole('button', { name: 'Propose criteria' })).toHaveCount(0);
    expect(new URL(reader.url()).pathname).not.toMatch(CODE);
  });
});

test.describe('HIV programme pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rec = {
    recordId: ID, enrolmentRef: 'enrolment:stub-1', episodeId: ID, patientLink: 'link:stub-1', programmeRef: 'hiv', packId: ID, policyVersion: 'v1', caseClassification: 'CONFIRMED', stillConfirmed: true,
    latestOutcome: null, enrolledBy: 'hivofficer.synthetic', followUp: { assignmentId: ID, assignee: 'hivclinician.synthetic', dueOn: '2026-12-01', reasonCode: 'OVERDUE', actor: 'hivofficer.synthetic', done: false, overdue: true },
    milestones: [{ milestoneId: ID, kind: 'VIRAL_LOAD', sourceEvidence: 'evidence:lab-stub', resultCode: 'SUPPRESSED', occurredOn: '2026-12-01T10:00:00Z', actor: 'hivofficer.synthetic', verification: null, verifiedBy: null }],
  };
  const handlers = {
    '/api/v1/programmes/hiv/records$': (r: Route) => r.fulfill({ json: [rec] }),
    '/api/v1/programmes/hiv/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rec }),
    '/api/v1/programmes/hiv/eligible-episodes$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/hiv/report/export$': (r: Route) => r.fulfill({ status: 200, contentType: 'text/csv', body: 'section,name,value\r\nindicator,VIRAL_LOAD_SUPPRESSED,SUPPRESSED\r\n' }),
    '/api/v1/programmes/hiv/report$': (r: Route) => r.fulfill({ json: { programmeRef: 'hiv', definitionVersion: 'v1', suppressionThreshold: 5, suppressedPercentOfTested: null, unverifiedMilestones: 1, followUpOverdue: 1, sourceWatermark: '2026-12-01T10:00:00Z',
      cascade: [{ indicator: 'ENROLLED_CONFIRMED', value: 6, suppressed: false }, { indicator: 'ON_TREATMENT', value: 6, suppressed: false }, { indicator: 'VIRAL_LOAD_TESTED', value: 5, suppressed: false }, { indicator: 'VIRAL_LOAD_SUPPRESSED', value: null, suppressed: true }] } }),
  };
  test('an officer sees overdue follow-up and cannot verify; the cascade withholds small cells', async ({ page }) => {
    await stub(page, ['programmes.hiv.read', 'programmes.hiv.report.read', 'programmes.hiv.enrol', 'programmes.hiv.milestone', 'programmes.hiv.follow-up.assign'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/hiv');
    await expect(page.getByRole('heading', { level: 1, name: 'HIV programme' })).toBeVisible();
    await expect(page.getByRole('row', { name: /enrolment:stub-1/ }).getByText('Overdue')).toBeVisible();
    await page.goto(`/programmes/hiv/records/${ID}`);
    await expect(page.getByText('evidence:lab-stub')).toBeVisible();
    await expect(page.getByText('Awaiting verification')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Assign follow-up' })).toBeVisible();
    await page.goto('/programmes/hiv/reports');
    await expect(page.getByText('Withheld (small number)')).toBeVisible();
    const download = page.waitForEvent('download');
    await page.getByLabel('Who will receive this file').fill('Ministry of Health');
    await page.getByRole('button', { name: 'Download report as CSV' }).click();
    expect((await download).suggestedFilename()).toBe('hiv-report.csv');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a clinician can verify; French labels', async ({ page }) => {
    await stub(page, ['programmes.hiv.read', 'programmes.hiv.milestone', 'programmes.hiv.verify'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/hiv/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Assign follow-up' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Vérifier', exact: true })).toBeVisible();
  });
});

test.describe('languages and calendar pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rel = {
    releaseId: ID, policyRef: 'policy:cm-ui', version: '2027.1', jurisdiction: 'CM', locales: 'en-CM,fr-CM', timezone: 'Africa/Douala', currency: 'XAF', currencyMinorUnits: 0, calendarRef: 'calendar:cm-2027',
    status: 'SUBMITTED', current: false, draftedBy: 'locsteward.synthetic', approvalRef: null, labels: [{ key: 'nav.home', locale: 'en-CM', text: 'Home', actor: 'locsteward.synthetic' }],
    calendar: [{ day: '2027-05-20', nameEn: 'National Day', nameFr: 'Fete nationale' }], missingTranslations: ['nav.home'],
    events: [{ state: 'SUBMITTED', reasonCode: null, approvalRef: null, actor: 'locsteward.synthetic', at: '2026-12-10T23:30:00Z', atDouala: '2026-12-11 00:30' }], createdAt: '2026-12-10T23:00:00Z', createdAtDouala: '2026-12-11 00:00',
  };
  const handlers = {
    '/api/v1/administration/languages/releases(\\?.*)?$': (r: Route) => r.fulfill({ json: [rel] }),
    '/api/v1/administration/languages/releases/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rel }),
    '/api/v1/administration/languages/report$': (r: Route) => r.fulfill({ json: { releases: 1, active: 0, awaitingReview: 1, approvedNotActive: 0, missingTranslations: 1, policiesWithoutActive: 1, policiesDrifted: 0, rows: [{ policyRef: 'policy:cm-ui', version: '2027.1', status: 'SUBMITTED', current: false, labels: 1, missingTranslations: 1 }] } }),
  };
  test('the reviewer sees missing translations, Douala time and the review actions; the report lists drift', async ({ page }) => {
    await stub(page, ['administration.languages.read', 'administration.languages.report.read', 'administration.languages.decide', 'administration.languages.activate'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/languages');
    await expect(page.getByRole('heading', { level: 1, name: 'Languages and calendar' })).toBeVisible();
    await expect(page.getByRole('row', { name: /policy:cm-ui/ })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Draft a release' })).toHaveCount(0);
    await page.goto(`/administration/languages/records/${ID}`);
    await expect(page.getByText('Labels missing a language: nav.home')).toBeVisible();
    await expect(page.getByText('2026-12-11 00:00', { exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Add label' })).toHaveCount(0);
    await page.goto('/administration/languages/reports');
    await expect(page.getByText('Policies with no release in force')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('the steward can draft but not decide; French labels', async ({ page }) => {
    await stub(page, ['administration.languages.read', 'administration.languages.draft'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/languages');
    await expect(page.getByRole('button', { name: 'Create draft' })).toBeVisible();
    await page.goto(`/administration/languages/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/administration/languages');
    await expect(page.getByRole('heading', { level: 1, name: 'Langues et calendrier' })).toBeVisible();
  });
});

test.describe('patient identity pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const recA = { recordId: ID, sourceNamespace: 'clinic.alpha', sourcePatientRef: 'A-001', identifierIssuer: 'syn-nid', identifierValue: 'NID-SYN-1', familyName: 'Synthea', givenName: 'Mireille', birthDate: '1990-04-12', gender: 'female', linkId: ID, linkVersion: 1, status: 'REVIEW', nationalLinked: false, registeredBy: 'registrar.synthetic', createdAt: '2026-12-10T10:00:00Z' };
  const OTHER = '00000000-0000-4000-8000-0000000000b2';
  const cand = { candidateId: '00000000-0000-4000-8000-0000000000c3', recordA: ID, recordB: OTHER, score: 0.92, classification: 'AUTO_MATCH', matchEvidence: 'family=PHONETIC;given=EXACT;birthDate=EXACT;gender=SAME;phone=SAME;identifier=SAME', matcherRef: 'healthcore-mpi:FellegiSunterMatcher', state: 'OPEN', createdAt: '2026-12-10T10:01:00Z' };
  const handlers = {
    '/api/v1/identity/patients/records(\\?.*)?$': (r: Route) => r.fulfill({ json: { items: [recA], nextCursor: null, asOf: '2026-12-10T12:00:00Z', openCandidates: 1 } }),
    '/api/v1/identity/patients/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { record: recA, linkMembers: [recA], candidates: [cand], changes: [], corrections: [], asOf: '2026-12-10T12:00:00Z' } }),
    '/api/v1/identity/patients/permits$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/identity/patients/report$': (r: Route) => r.fulfill({ json: { definitionVersion: 'v1', asOf: '2026-12-10T12:00:00Z', sourceRecords: 0, links: 0, linkedRecords: 0, unmatchedSources: 0, openCandidates: 0, openAutoMatch: 0, openProbable: 0, openIdentifierOnly: 0, dismissedCandidates: 0, mergesApproved: 0, unmergesApproved: 0, changesRejected: 0, pendingChanges: 0, correctionsRecorded: 0, nationalLinks: 0, duplicateCandidatePercent: null, byNamespace: [] } }),
  };
  test('a registration officer sees records needing review but no link actions, and an empty report shows no rate', async ({ page }) => {
    await stub(page, ['identity.patients.read', 'identity.patients.report.read', 'identity.patients.register'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/identity/patients');
    await expect(page.getByRole('heading', { level: 1, name: 'Patient identity' })).toBeVisible();
    await expect(page.getByRole('row', { name: /Synthea/ }).getByText('Needs review')).toBeVisible();
    await page.goto(`/identity/patients/records/${ID}`);
    await expect(page.getByText('Strong match')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Propose link' })).toHaveCount(0);
    await page.goto('/identity/patients/reports');
    await expect(page.getByRole('row', { name: /Possible duplicates per 100 records/ }).getByText('—')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a steward sees review actions; French labels', async ({ page }) => {
    await stub(page, ['identity.patients.read', 'identity.patients.review', 'identity.patients.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/identity/patients/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Propose link' })).toBeDisabled();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Proposer la liaison' })).toBeVisible();
    await page.goto('/identity/patients');
    await expect(page.getByRole('heading', { level: 1, name: 'Identité des patients' })).toBeVisible();
  });
});

test.describe('health worker registry pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const w = {
    workerId: ID, practitionerRef: 'prac:stub-1', facilityRef: 'facility:stub-1', cadreCode: 'NURSE', status: 'ACTIVE', licenceRef: 'licence:stub-1', licenceExpiry: '2027-06-01', licenceStatus: 'REVOKED',
    appointmentRef: 'appointment:stub-1', verifiedBy: 'steward.synthetic', scopeRef: 'scope:ward-a', assignmentStart: '2026-12-01', assignmentEnd: '2027-03-01', revokeReason: null, invitedBy: 'facadmin.synthetic', createdAt: '2026-12-01T10:00:00Z',
    timeline: [{ kind: 'INVITED', ref: 'facility:stub-1', actor: 'facadmin.synthetic', at: '2026-12-01T10:00:00Z' }, { kind: 'LICENCE_REVOKED', ref: 'SUSPENDED', actor: 'steward.synthetic', at: '2026-12-02T10:00:00Z' }],
  };
  const handlers = {
    '/api/v1/administration/health-workers/workers$': (r: Route) => r.fulfill({ json: [w] }),
    '/api/v1/administration/health-workers/workers/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: w }),
    '/api/v1/administration/health-workers/workers/[0-9a-f-]{36}/authority$': (r: Route) => { const c = new URL(r.request().url()).searchParams.get('actionClass'); return r.fulfill({ json: c === 'EMERGENCY_ESCALATION' ? { actionClass: c, allowed: true, reasonCode: 'ALLOWED' } : { actionClass: c, allowed: false, reasonCode: 'LICENCE_NOT_VALID' } }); },
    '/api/v1/administration/health-workers/report$': (r: Route) => r.fulfill({ json: { workers: 1, invited: 0, verified: 0, active: 1, revoked: 0, licenceExpired: 0, licenceRevoked: 1, licenceExpiringSoon: 0, activeWithInvalidLicence: 1, assignmentsExpiringSoon: 0, assignmentsLapsed: 0, expiringDays: 30, sourceWatermark: null } }),
  };
  test('an administrator sees a revoked licence that blocks signatures but not emergency escalation', async ({ page }) => {
    await stub(page, ['administration.health-workers.read', 'administration.health-workers.report.read', 'administration.health-workers.invite'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/health-workers');
    await expect(page.getByRole('heading', { level: 1, name: 'Health workers' })).toBeVisible();
    await expect(page.getByRole('row', { name: /prac:stub-1/ }).getByText('Active assignment')).toBeVisible();
    await page.goto(`/administration/health-workers/records/${ID}`);
    await page.getByRole('button', { name: 'Check what this worker may do' }).click();
    await expect(page.getByText('the professional licence is expired or revoked')).toBeVisible();
    await expect(page.getByRole('row', { name: /Essential emergency escalation/ }).getByText('Allowed')).toBeVisible();
    await expect(page.getByRole('button', { name: 'End assignment on departure' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record verification' })).toHaveCount(0);
    await page.goto('/administration/health-workers/reports');
    await expect(page.getByText('nothing recorded yet')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a registry steward sees verification; French labels', async ({ page }) => {
    await stub(page, ['administration.health-workers.read', 'administration.health-workers.verify'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/administration/health-workers/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record verification' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'End assignment on departure' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Enregistrer la vérification' })).toBeVisible();
  });
});

test.describe('community health worker pages (stubbed API; real-API evidence is in the backend integration tests)', () => {
  const task = {
    taskId: ID, workerId: '21212121-2121-4121-8121-212121212121', workerRef: 'chw.synthetic', catchmentRef: 'catchment:stub-1', householdLink: 'household:stub-1', dueDate: '2026-12-20', status: 'VISITED',
    visitTime: '2026-12-10T08:00:00Z', outcomeCode: 'FOLLOW_UP_NEEDED', deviceRef: '21212121-2121-4121-8121-212121212122', capturedAt: '2026-12-10T08:10:00Z', syncedAt: '2026-12-10T10:10:00Z', syncLagSeconds: 7200,
    capturedBy: 'chw.synthetic', reviewedBy: null, assignedBy: 'chwsup.synthetic', createdAt: '2026-12-09T10:00:00Z',
    referrals: [{ referralRef: 'referral:stub-1', channel: 'SMS_FALLBACK', raisedBy: 'chw.synthetic', raisedAt: '2026-12-10T08:05:00Z', acknowledged: false, acknowledgedBy: null, acknowledgedAt: null }],
    timeline: [{ kind: 'ASSIGNED', ref: 'household:stub-1', actor: 'chwsup.synthetic', at: '2026-12-09T10:00:00Z' }, { kind: 'REFERRAL_RAISED', ref: 'referral:stub-1', actor: 'chw.synthetic', at: '2026-12-10T08:05:00Z' }],
  };
  const handlers = {
    '/api/v1/community/health-workers/tasks(\\?.*)?$': (r: Route) => r.fulfill({ json: [task] }),
    '/api/v1/community/health-workers/tasks/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: task }),
    '/api/v1/community/health-workers/report$': (r: Route) => r.fulfill({ json: { tasks: 1, assigned: 0, visitsCompleted: 1, reviewed: 0, returned: 0, overdue: 0, referrals: 1, referralsAcknowledged: 0, referralsUnacknowledged: 1, referralsByFallback: 1, medianSyncLagSeconds: null, maxSyncLagSeconds: null, sourceWatermark: null } }),
  };
  test('a supervisor sees an unacknowledged urgent referral and review actions; missing lag is not zero', async ({ page }) => {
    await stub(page, ['community.health-workers.read', 'community.health-workers.report.read', 'community.health-workers.assign', 'community.health-workers.refer', 'community.health-workers.review'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/community/health-workers');
    await expect(page.getByRole('heading', { level: 1, name: 'Community health workers' })).toBeVisible();
    await expect(page.getByRole('row', { name: /household:stub-1/ }).getByText('Visited, awaiting review')).toBeVisible();
    await page.goto(`/community/health-workers/records/${ID}`);
    await expect(page.getByText('An urgent referral is waiting for acknowledgement.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record acknowledgement' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Accept visit' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record visit' })).toHaveCount(0);
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
    await page.goto('/community/health-workers/reports');
    await expect(page.getByRole('row', { name: /Median synchronisation delay/ }).getByText('No data yet')).toBeVisible();
  });
  test('a worker can refer but not review; French labels', async ({ page }) => {
    await stub(page, ['community.health-workers.read', 'community.health-workers.capture', 'community.health-workers.refer'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/community/health-workers/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Raise referral' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Accept visit' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Record acknowledgement' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Émettre la référence' })).toBeVisible();
  });
});

test.describe('organisation tenancy pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const ten = {
    requestId: ID, organisationRef: 'org:stub-district', registrationRef: 'reg:stub-1', tenantId: '44444444-4444-4444-8444-444444444441', controllerRef: 'controller:stub', requestedEntitlements: ['reporting', 'surveillance'],
    productEntitlements: [], status: 'VERIFIED', requestedBy: 'tenantregistrar.synthetic', verifiedBy: 'reviewer.synthetic', approvedBy: null, continuityRef: null,
    timeline: [{ state: 'VERIFIED', evidenceRef: 'authority:stub', secondaryRef: 'legal:stub', reasonCode: null, approvedEntitlements: null, actor: 'reviewer.synthetic', at: '2026-12-09T10:00:00Z' }], createdAt: '2026-12-08T10:00:00Z',
  };
  const handlers = {
    '/api/v1/administration/organisations/tenancies(\\?.*)?$': (r: Route) => r.fulfill({ json: [ten] }),
    '/api/v1/administration/organisations/tenancies/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ten }),
    '/api/v1/administration/organisations/report$': (r: Route) => r.fulfill({ json: { tenancies: 1, requested: 0, verified: 1, active: 0, suspended: 0, suspendedWithContinuity: 0, offboarded: 0, rejected: 0, meanHoursRequestToActive: null, awaitingDecision: 1, sourceWatermark: '2026-12-09T10:00:00Z' } }),
  };
  test('an administrator sees a verified request with approval controls; missing latency is not zero', async ({ page }) => {
    await stub(page, ['administration.organisations.read', 'administration.organisations.report.read', 'administration.organisations.administer'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/organisations');
    await expect(page.getByRole('heading', { level: 1, name: 'Organisations' })).toBeVisible();
    await expect(page.getByRole('row', { name: /org:stub-district/ }).getByText('Verified')).toBeVisible();
    await page.goto(`/administration/organisations/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record verification' })).toHaveCount(0);
    await page.goto('/administration/organisations/reports');
    await expect(page.getByText('Not available yet')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a registrar cannot approve; French labels', async ({ page }) => {
    await stub(page, ['administration.organisations.read', 'administration.organisations.request'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/administration/organisations/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/administration/organisations');
    await expect(page.getByRole('button', { name: 'Envoyer la demande' })).toBeVisible();
  });
});

test.describe('maternal and newborn health pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const ep = {
    episodeId: ID, episodeRef: 'episode:stub-1', motherId: ID, motherName: 'Alice Abena', programmeRef: 'maternal', packId: ID, definitionVersion: 'v1', state: 'APPROVED',
    expectedDelivery: null, expectedDeliveryBasis: null, proposedBy: 'midwife.synthetic', decidedBy: 'maternal.synthetic', referrals: [],
    exceptions: ['EXPECTED_DELIVERY_UNKNOWN', 'EVENT_AWAITING_VERIFICATION'],
    newbornLinks: [{ linkId: ID, newbornId: '22222222-2222-2222-2222-222222222222', newbornName: 'Grace Abena', newbornBirthDate: '2026-12-01', evidenceRef: 'evidence:birth-stub', proposedBy: 'midwife.synthetic', review: 'VERIFIED', reviewedBy: 'maternal.synthetic' }],
    events: [{ eventId: ID, serviceCode: 'ANC_VISIT', visitRef: 'visit:anc-stub', newbornId: null, outcome: 'ATTENDED', eventTime: '2026-12-01T10:00:00Z', actor: 'midwife.synthetic', verification: null, verifiedBy: null }],
  };
  const handlers = {
    '/api/v1/programmes/maternal-health/records$': (r: Route) => r.fulfill({ json: [ep] }),
    '/api/v1/programmes/maternal-health/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ep }),
    '/api/v1/programmes/maternal-health/report$': (r: Route) => r.fulfill({ json: { programmeRef: 'maternal', definitionVersion: 'v1', suppressionThreshold: 5, unverifiedEvents: 1, unverifiedNewbornLinks: 0, referrals: 0, expectedDeliveryUnknown: 6, sourceWatermark: '2026-12-01T10:00:00Z',
      indicators: [{ indicator: 'EPISODES_APPROVED', value: 6, suppressed: false }, { indicator: 'STILLBIRTHS', value: 0, suppressed: false }, { indicator: 'POSTNATAL_NEWBORNS_SEEN', value: null, suppressed: true }] } }),
  };
  test('a midwife sees exceptions and can record but not verify; small cells are withheld', async ({ page }) => {
    await stub(page, ['programmes.maternal-health.read', 'programmes.maternal-health.register', 'programmes.maternal-health.record', 'programmes.maternal-health.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/maternal-health');
    await expect(page.getByRole('heading', { level: 1, name: 'Maternal and newborn health' })).toBeVisible();
    await expect(page.getByRole('row', { name: /episode:stub-1/ }).getByText(/Expected date unknown/)).toBeVisible();
    await page.goto(`/programmes/maternal-health/records/${ID}`);
    await expect(page.getByText('visit:anc-stub')).toBeVisible();
    await expect(page.getByText('Unknown (not assumed)')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Record service' })).toBeVisible();
    await page.goto('/programmes/maternal-health/reports');
    await expect(page.getByText('Withheld (small number)')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a maternal health officer can verify; French labels', async ({ page }) => {
    await stub(page, ['programmes.maternal-health.read', 'programmes.maternal-health.review', 'programmes.maternal-health.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/maternal-health/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record service' })).toHaveCount(0);
  });
  test('a possible duplicate shows candidates and a reviewer resubmits with a decision; a registrar alone cannot decide', async ({ page }) => {
    const sent: unknown[] = [];
    const people = {
      ...handlers,
      '/api/v1/programmes/maternal-health/people/candidates$': (r: Route) => r.fulfill({ json: [{ personId: ID, score: 0.8, classification: 'REVIEW', familyName: 'Abena', givenName: 'Alice', birthDate: '1985-01-01' }] }),
      '/api/v1/programmes/maternal-health/people$': (r: Route) => {
        const body = r.request().postDataJSON() as { decision: unknown };
        sent.push(body.decision);
        return body.decision ? r.fulfill({ json: { personId: ID, outcome: 'MATCHED', score: 0.8 } }) : r.fulfill({ status: 422, json: { error: 'REJECTED', reason: 'POSSIBLE_DUPLICATE_PERSON' } });
      },
    };
    await stub(page, ['programmes.maternal-health.read', 'programmes.maternal-health.register', 'programmes.maternal-health.record', 'programmes.maternal-health.review'], people);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/maternal-health');
    await page.getByLabel('Family name').fill('Abena');
    await page.getByLabel('Given name').fill('Alice');
    await page.getByLabel('Date of birth').fill('1985-01-01');
    await page.getByRole('button', { name: 'Register a mother' }).last().click();
    await expect(page.getByRole('heading', { name: 'Possible existing people' })).toBeVisible();
    await page.getByRole('button', { name: 'This is the same person' }).click();
    await expect(page.getByText('Already registered: this is the existing person.')).toBeVisible();
    expect(sent).toEqual([null, { type: 'SAME', targetPersonId: ID, reasonCode: 'REVIEWED' }]);
  });
});

test.describe('neglected tropical disease pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const prog = {
    programmeId: ID, packId: ID, programmeRef: 'lymphatic-filariasis', packVersion: 'v1', codeSystem: 'ICD-10-WHO', codeVersion: '2019', conditionCode: 'B74', indicatorVersion: 'ntd-2026.1',
    status: 'ACTIVE', activatedBy: 'ntdofficer.synthetic',
    cohorts: [{ cohortId: ID, kind: 'INTERVENTION', cohortRef: 'mda:round-1', areaCode: 'DIST-A', ageBand: 'all', sex: 'all', referenceYear: 2025, registeredBy: 'ntdmanager.synthetic', cases: [],
      events: [{ eventId: ID, kind: 'TREATED', peopleCount: 800, eventRef: 'tally:stub-1', occurredOn: '2026-12-01', recordedBy: 'ntdmanager.synthetic', review: null, reviewer: null, reviewReason: null }],
      approvedDenominator: null, denominatorVersionId: null, verifiedTreated: 0, coveragePercent: null }],
  };
  const handlers = {
    '/api/v1/programmes/neglected-tropical-diseases/records$': (r: Route) => r.fulfill({ json: [prog] }),
    '/api/v1/programmes/neglected-tropical-diseases/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: prog }),
    '/api/v1/programmes/neglected-tropical-diseases/records/[0-9a-f-]{36}/eligible-episodes$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/neglected-tropical-diseases/packages$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/neglected-tropical-diseases/report$': (r: Route) => r.fulfill({ json: { sourceWatermark: 4, programmes: [{ programmeId: ID, programmeRef: 'lymphatic-filariasis', packVersion: 'v1', conditionCode: 'B74',
      indicatorVersion: 'ntd-2026.1', status: 'ACTIVE', confirmedCases: 2, linkedNoLongerConfirmed: 0, interventionCohorts: 1, cohortsWithoutApprovedDenominator: 1, verifiedTreated: 0, unverifiedEvents: 1,
      rejectedEvents: 0, approvedDenominator: null, coveragePercent: null, coverageAboveDenominator: 0 }] } }),
  };
  test('a campaign manager records events but cannot verify or activate; coverage without an approved population is not zero', async ({ page }) => {
    await stub(page, ['programmes.neglected-tropical-diseases.read', 'programmes.neglected-tropical-diseases.report.read', 'programmes.neglected-tropical-diseases.register', 'programmes.neglected-tropical-diseases.record'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/neglected-tropical-diseases');
    await expect(page.getByRole('heading', { level: 1, name: 'Neglected tropical diseases' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Activate condition package' })).toHaveCount(0);
    await page.goto(`/programmes/neglected-tropical-diseases/records/${ID}`);
    await expect(page.getByText('No approved population', { exact: true }).first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Record event' })).toBeVisible();
    await page.goto('/programmes/neglected-tropical-diseases/reports');
    await expect(page.getByRole('heading', { name: 'Programme coverage and verified progress' })).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('an officer sees verification controls; French labels', async ({ page }) => {
    await stub(page, ['programmes.neglected-tropical-diseases.read', 'programmes.neglected-tropical-diseases.activate', 'programmes.neglected-tropical-diseases.verify'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/neglected-tropical-diseases/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record event' })).toHaveCount(0);
  });
});

test.describe('support case pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const sc = {
    caseId: ID, ticketRef: 'ticket:stub-1', summary: 'Synthetic: dashboard is slow', attachmentRef: null, redactionRef: null, openedCategory: 'PERFORMANCE', openedSeverity: 'HIGH',
    category: 'PERFORMANCE', severity: 'HIGH', routeRef: 'queue:stub', responsePlanRef: null, status: 'CLASSIFIED', accessStatus: 'REQUESTED', accessScopeRef: 'facility:stub/dashboard',
    accessExpiresAt: null, accessRequestedBy: 'supportagent.synthetic', accessApprovedBy: null, closureRef: null, openedBy: 'tenantadmin.synthetic', createdAt: '2026-12-08T10:00:00Z',
    timeline: [{ type: 'CLASSIFIED', category: 'PERFORMANCE', severity: 'HIGH', evidenceRef: null, scopeRef: 'queue:stub', minutes: null, actor: 'supportagent.synthetic', at: '2026-12-08T10:30:00Z' }],
  };
  const handlers = {
    '/api/v1/support/incidents/cases(\\?.*)?$': (r: Route) => r.fulfill({ json: [sc] }),
    '/api/v1/support/incidents/cases/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: sc }),
    '/api/v1/support/incidents/report$': (r: Route) => r.fulfill({ json: { definitionVersion: 'support-sla-v1', cases: 1, open: 1, resolved: 0, responded: 0, withinSla: 0, breached: 0, meanHoursToResponse: null, securityIncidents: 0, accessGrants: 0, recurring: [], sourceWatermark: '2026-12-09T10:00:00Z' } }),
  };
  test('a privacy officer sees a pending access request with approval; missing response time is not zero', async ({ page }) => {
    await stub(page, ['support.incidents.read', 'support.incidents.report.read', 'support.incidents.access.approve', 'support.incidents.access.revoke'], handlers);
    await signIn(page, '/support/incidents');
    await expect(page.getByRole('heading', { level: 1, name: 'Support cases' })).toBeVisible();
    await expect(page.getByRole('row', { name: /ticket:stub-1/ }).getByText('Classified')).toBeVisible();
    await page.goto(`/support/incidents/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve access', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Resolve', exact: true })).toHaveCount(0);
    await page.goto('/support/incidents/reports');
    await expect(page.getByText('Not available yet')).toBeVisible();
  });
  test('a support agent can resolve but cannot approve access', async ({ page }) => {
    await stub(page, ['support.incidents.read', 'support.incidents.handle'], handlers);
    await signIn(page, `/support/incidents/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve access', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Resolve', exact: true })).toBeVisible();
  });
});

test.describe('subscription pages (stubbed API; real-API evidence is in the backend integration tests)', () => {
  const e = {
    entitlementId: ID, orgRef: 'org:stub-district', planRef: 'plan:stub-basic', planKind: 'SPONSORED', sponsorRef: 'sponsor:stub', contractRef: null, seats: 40, features: ['analytics_workspace'],
    validFrom: '2026-12-01', validTo: '2027-12-01', status: 'ACTIVE', paymentLapsed: true, approvedBy: 'tenantadmin.synthetic', decisionRef: 'decision:stub-1', selectedBy: 'subadmin.synthetic', createdAt: '2026-12-01T10:00:00Z',
    timeline: [{ kind: 'SELECTED', ref: 'plan:stub-basic', actor: 'subadmin.synthetic', at: '2026-12-01T10:00:00Z' }, { kind: 'PAYMENT_LAPSED', ref: 'INVOICE_UNPAID', actor: 'subadmin.synthetic', at: '2026-12-02T10:00:00Z' }],
  };
  const handlers = {
    '/api/v1/administration/subscriptions/entitlements(\\?.*)?$': (r: Route) => r.fulfill({ json: [e] }),
    '/api/v1/administration/subscriptions/entitlements/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: e }),
    '/api/v1/administration/subscriptions/access(\\?.*)?$': (r: Route) => { const f = new URL(r.request().url()).searchParams.get('feature') ?? ''; const p = ['statutory_reporting', 'urgent_alerts'].includes(f); return r.fulfill({ json: { orgRef: 'org:stub-district', feature: f, allowed: p, reasonCode: p ? 'PROTECTED_CHANNEL' : 'PAYMENT_LAPSED', fallback: 'STATUTORY_ONLY', entitlementId: ID } }); },
    '/api/v1/administration/subscriptions/report(\\?.*)?$': (r: Route) => r.fulfill({ json: { entitlements: 1, selected: 0, approved: 0, active: 1, expired: 0, activeTenants: 1, sponsoredSeats: 40, contractedSeats: 0, paymentLapsed: 1, expiringSoon: 0, expiringDays: 30, periodStart: '2026-12-11', periodEnd: '2026-12-11', definitionVersion: 'active-tenants-sponsored-seats/v1', sourceWatermark: null } }),
  };
  test('a subscription administrator sees unpaid fees pause paid features but not statutory reporting', async ({ page }) => {
    await stub(page, ['administration.subscriptions.read', 'administration.subscriptions.report.read', 'administration.subscriptions.select'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/administration/subscriptions');
    await expect(page.getByRole('heading', { level: 1, name: 'Subscriptions' })).toBeVisible();
    await expect(page.getByRole('row', { name: /org:stub-district .* Active / })).toBeVisible();
    await page.goto(`/administration/subscriptions/records/${ID}`);
    await page.getByRole('button', { name: 'Check feature access' }).click();
    await expect(page.getByRole('row', { name: /Statutory reporting/ }).getByText('Available')).toBeVisible();
    await expect(page.getByRole('row', { name: /Analytics workspace/ }).getByText(/fees are recorded as unpaid/)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record payment received' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve change' })).toHaveCount(0);
    await page.goto('/administration/subscriptions/reports');
    await expect(page.getByText('nothing recorded yet')).toBeVisible();
  });
  test('a tenant administrator can approve changes but not record payments; French labels', async ({ page }) => {
    await stub(page, ['administration.subscriptions.read', 'administration.subscriptions.approve'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/administration/subscriptions/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Approve change' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record payment received' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Approuver la modification' })).toBeVisible();
  });
});

test.describe('tuberculosis programme pages (stubbed API; real-API evidence is the backend integration test)', () => {
  const rec = {
    recordId: ID, enrolmentRef: 'enrolment:tb-stub-1', episodeId: ID, patientLink: 'link:tb-stub-1', programmeRef: 'tuberculosis', packId: ID, policyVersion: 'v1', caseClassification: 'CONFIRMED', stillConfirmed: true,
    holdingFacility: 'facility:stub-a', outcome: null, enrolledBy: 'tbofficer.synthetic',
    pendingTransfer: { transferId: ID, transferRef: 'transfer:tb-stub', fromFacility: 'facility:stub-a', toFacility: 'facility:stub-b', actor: 'tbofficer.synthetic', occurredAt: '2026-12-01T10:00:00Z', decision: null, decidedBy: null },
    transfers: [{ transferId: ID, transferRef: 'transfer:tb-stub', fromFacility: 'facility:stub-a', toFacility: 'facility:stub-b', actor: 'tbofficer.synthetic', occurredAt: '2026-12-01T10:00:00Z', decision: null, decidedBy: null }],
    followUp: { assignmentId: ID, assignee: 'tbclinician.synthetic', dueOn: '2026-12-01', reasonCode: 'OVERDUE', actor: 'tbofficer.synthetic', done: false, overdue: true },
    milestones: [{ milestoneId: ID, kind: 'DIAGNOSTIC_TEST', sourceEvidence: 'evidence:tb-lab-stub', resultCode: 'POSITIVE', occurredOn: '2026-12-01T10:00:00Z', actor: 'tbofficer.synthetic', verification: null, verifiedBy: null }],
  };
  const handlers = {
    '/api/v1/programmes/tuberculosis/records$': (r: Route) => r.fulfill({ json: [rec] }),
    '/api/v1/programmes/tuberculosis/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rec }),
    '/api/v1/programmes/tuberculosis/eligible-episodes$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/programmes/tuberculosis/report$': (r: Route) => r.fulfill({ json: { programmeRef: 'tuberculosis', definitionVersion: 'v1', suppressionThreshold: 5, treatmentSuccessPercent: null, pendingTransfers: 1, unverifiedMilestones: 1, followUpOverdue: 1, sourceWatermark: '2026-12-01T10:00:00Z',
      indicators: [{ indicator: 'ENROLLED_CONFIRMED', value: 6, suppressed: false }, { indicator: 'OUTCOME_CURED', value: null, suppressed: true }, { indicator: 'OUTCOME_DIED', value: 0, suppressed: false }],
      byFacility: [{ facilityRef: 'facility:stub-a', enrolled: 5, suppressed: false }, { facilityRef: 'facility:stub-b', enrolled: null, suppressed: true }] } }),
  };
  test('an officer sees the waiting transfer and cannot verify; the report withholds small cells', async ({ page }) => {
    await stub(page, ['programmes.tuberculosis.read', 'programmes.tuberculosis.report.read', 'programmes.tuberculosis.enrol', 'programmes.tuberculosis.milestone', 'programmes.tuberculosis.transfer', 'programmes.tuberculosis.follow-up.assign'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/tuberculosis');
    await expect(page.getByRole('heading', { level: 1, name: 'Tuberculosis programme' })).toBeVisible();
    await expect(page.getByRole('row', { name: /enrolment:tb-stub-1/ }).getByText('Overdue')).toBeVisible();
    await page.goto(`/programmes/tuberculosis/records/${ID}`);
    await expect(page.getByText('evidence:tb-lab-stub')).toBeVisible();
    await expect(page.getByText('Awaiting verification')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Accept transfer' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Request transfer' })).toHaveCount(0);
    await page.goto('/programmes/tuberculosis/reports');
    await expect(page.getByText('Withheld (small number)').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a clinician can verify but not move records; French labels', async ({ page }) => {
    await stub(page, ['programmes.tuberculosis.read', 'programmes.tuberculosis.milestone', 'programmes.tuberculosis.verify'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/tuberculosis/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Accept transfer' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Assign follow-up' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Vérifier', exact: true })).toBeVisible();
  });
});

test.describe('system monitoring pages (stubbed API; real-API evidence is in the backend integration tests)', () => {
  const inc = {
    incidentId: ID, serviceRef: 'svc:stub-gateway', tenantScope: 'tenant', severity: 'SEV1', metricRef: 'metric:availability-5m', sloTarget: 0.999, observedValue: 0.95, burnRate: 50, status: 'MITIGATED',
    blastRadius: 'MULTI_TENANT', affectedServices: 3, incidentOwner: 'sre.synthetic', mitigation: 'ROLLBACK', changeRef: 'change:stub-1', mitigatedBy: 'sre.synthetic',
    recoveryRef: null, recoveredValue: null, recoveredBy: null, reviewRef: null, detectedBy: 'sre.synthetic', detectedAt: '2026-12-11T10:00:00Z', minutesToRecover: null,
    timeline: [{ kind: 'DETECTED', ref: 'metric:availability-5m', actor: 'sre.synthetic', at: '2026-12-11T10:00:00Z' }, { kind: 'MITIGATED', ref: 'ROLLBACK', actor: 'sre.synthetic', at: '2026-12-11T10:10:00Z' }],
  };
  const handlers = {
    '/api/v1/operations/monitoring/incidents(\\?.*)?$': (r: Route) => r.fulfill({ json: [inc] }),
    '/api/v1/operations/monitoring/incidents/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: inc }),
    '/api/v1/operations/monitoring/report(\\?.*)?$': (r: Route) => r.fulfill({ json: { incidents: 1, open: 1, bySeverity: { SEV1: 1, SEV2: 0, SEV3: 0, SEV4: 0 },
      services: [{ serviceRef: 'svc:stub-gateway', incidents: 1, open: 1, worstBurnRate: 50, lowestObservedValue: 0.95, meanMinutesToRecover: null }],
      resources: { heapUsedBytes: 104857600, heapMaxBytes: 1073741824, availableProcessors: 4, systemLoadAverage: null, uptimeSeconds: 600, measuredAt: '2026-12-11T10:20:00Z' }, sourceWatermark: null } }),
  };
  test('an SRE sees a mitigated incident with recovery verification; missing recovery time is not zero', async ({ page }) => {
    await stub(page, ['operations.monitoring.read', 'operations.monitoring.report.read', 'operations.monitoring.operate', 'operations.monitoring.mitigate'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/operations/monitoring');
    await expect(page.getByRole('heading', { level: 1, name: 'System monitoring' })).toBeVisible();
    await expect(page.getByRole('row', { name: /svc:stub-gateway/ }).getByText('Mitigation applied')).toBeVisible();
    await page.goto(`/operations/monitoring/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record recovery' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Publish review' })).toHaveCount(0);
    await page.goto('/operations/monitoring/reports');
    await expect(page.getByText('no recovery yet')).toBeVisible();
    await expect(page.getByText('nothing recorded yet')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a security administrator cannot operate; French labels', async ({ page }) => {
    await stub(page, ['operations.monitoring.read', 'operations.monitoring.review'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/operations/monitoring/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record recovery' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { level: 1, name: /Supervision du système/ })).toBeVisible();
  });
});

test.describe('backup and recovery pages (stubbed API; real-API evidence is in the backend integration run)', () => {
  const bk = {
    backupId: ID, backupRef: 'backup:stub-1', serviceRef: 'service:stub-ledger', storageRegion: 'cm-yaounde-1', encryptionKeyRef: 'key:stub', watermark: '2026-12-09T09:30:00Z', expectedChecksum: 'sha256:stub', inventoryCount: 12,
    status: 'VALIDATED', scheduledBy: 'sre.synthetic', validatedBy: 'admin.synthetic', restoredBy: null, restoreTarget: null, restoreTime: null, rpoMinutes: 30, rtoMinutes: null, evidenceRef: 'evidence:stub', reasonCode: null,
    timeline: [{ state: 'VALIDATED', evidenceRef: 'evidence:stub', detailRef: 'sha256:stub', reasonCode: null, n1: 12, n2: null, startedAt: null, completedAt: null, actor: 'admin.synthetic', at: '2026-12-09T10:00:00Z' }], createdAt: '2026-12-09T10:00:00Z',
  };
  const handlers = {
    '/api/v1/operations/backups/records(\\?.*)?$': (r: Route) => r.fulfill({ json: [bk] }),
    '/api/v1/operations/backups/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: bk }),
    '/api/v1/operations/backups/report$': (r: Route) => r.fulfill({ json: { backups: 1, scheduled: 0, validated: 1, quarantined: 0, restored: 0, passed: 0, failed: 0, restoreSuccessRate: null, meanRpoMinutes: 30, meanRtoMinutes: null, maxRtoMinutes: null, unresolvedExceptions: 0, sourceWatermark: '2026-12-09T10:00:00Z' } }),
  };
  test('an SRE sees a checked backup with restore controls; missing success rate is not zero', async ({ page }) => {
    await stub(page, ['operations.backups.read', 'operations.backups.report.read', 'operations.backups.schedule', 'operations.backups.restore'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/operations/backups');
    await expect(page.getByRole('heading', { level: 1, name: 'Backups and recovery' })).toBeVisible();
    await expect(page.getByRole('row', { name: /backup:stub-1/ }).getByText('Checked')).toBeVisible();
    await page.goto(`/operations/backups/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record restore', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record exercise' })).toHaveCount(0);
    await page.goto('/operations/backups/reports');
    await expect(page.getByRole('row', { name: /Exercise success rate/ }).getByText('Not available yet')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('an auditor cannot act; French labels', async ({ page }) => {
    await stub(page, ['operations.backups.read', 'operations.backups.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/operations/backups/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Record restore', exact: true })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/operations/backups');
    await expect(page.getByRole('heading', { level: 1, name: 'Sauvegardes et reprise' })).toBeVisible();
  });
});

test.describe('noncommunicable diseases pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rec = {
    recordId: ID, enrolmentRef: 'enrolment:ncd-stub-1', carePlanRef: 'care-plan:stub-1', episodeId: ID, patientLink: 'link:ncd-stub-1', programmeRef: 'ncd', packId: ID, policyVersion: 'v1', caseClassification: 'CONFIRMED', stillConfirmed: true,
    latestOutcome: null, active: true, enrolledBy: 'ncdclinician.synthetic', followUp: { assignmentId: ID, assignee: 'ncdclinician2.synthetic', dueOn: '2026-12-01', reasonCode: 'ROUTINE_REVIEW', actor: 'ncdofficer.synthetic', done: false, overdue: true },
    monitoring: [{ monitoringId: ID, kind: 'BLOOD_PRESSURE_CONTROL', sourceEvidence: 'evidence:bp-stub', resultCode: 'CONTROLLED', occurredOn: '2026-12-01T10:00:00Z', actor: 'ncdofficer.synthetic', verification: null, verifiedBy: null }],
  };
  const handlers = {
    '/api/v1/programmes/noncommunicable-diseases/records$': (r: Route) => r.fulfill({ json: [rec] }),
    '/api/v1/programmes/noncommunicable-diseases/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rec }),
    '/api/v1/programmes/noncommunicable-diseases/cohort$': (r: Route) => r.fulfill({ json: [{ episodeId: ID, patientLink: 'link:ncd-cohort-1', conditionCode: 'I10' }] }),
    '/api/v1/programmes/noncommunicable-diseases/report$': (r: Route) => r.fulfill({ json: { programmeRef: 'ncd', definitionVersion: 'v1', suppressionThreshold: 5, followUpAdherencePercent: null, unverifiedMonitoring: 1, sourceWatermark: '2026-12-01T10:00:00Z',
      cells: [{ indicator: 'ACTIVE_COHORT', value: 6, suppressed: false }, { indicator: 'LATEST_CONTROL_VERIFIED_CONTROLLED', value: null, suppressed: true }, { indicator: 'FOLLOW_UP_DUE', value: null, suppressed: true }, { indicator: 'FOLLOW_UP_ATTENDED', value: 0, suppressed: false }, { indicator: 'FOLLOW_UP_OVERDUE', value: null, suppressed: true }] } }),
  };
  test('an officer sees the cohort and overdue follow-up, cannot enrol or verify; the report withholds small cells', async ({ page }) => {
    await stub(page, ['programmes.noncommunicable-diseases.read', 'programmes.noncommunicable-diseases.report.read', 'programmes.noncommunicable-diseases.cohort', 'programmes.noncommunicable-diseases.monitoring', 'programmes.noncommunicable-diseases.follow-up.assign'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/noncommunicable-diseases');
    await expect(page.getByRole('heading', { level: 1, name: 'Noncommunicable diseases' })).toBeVisible();
    await expect(page.getByText('link:ncd-cohort-1')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Link care plan and enrol' })).toHaveCount(0);
    await expect(page.getByRole('row', { name: /enrolment:ncd-stub-1/ }).getByText('Overdue')).toBeVisible();
    await page.goto(`/programmes/noncommunicable-diseases/records/${ID}`);
    await expect(page.getByText('evidence:bp-stub')).toBeVisible();
    await expect(page.getByText('Awaiting verification')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Assign follow-up' })).toBeVisible();
    await page.goto('/programmes/noncommunicable-diseases/reports');
    await expect(page.getByText('Withheld (small number)')).toHaveCount(3);
    await expect(page.getByText('Follow-ups overdue')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a clinician can link a care plan and verify; French labels', async ({ page }) => {
    await stub(page, ['programmes.noncommunicable-diseases.read', 'programmes.noncommunicable-diseases.cohort', 'programmes.noncommunicable-diseases.enrol', 'programmes.noncommunicable-diseases.monitoring', 'programmes.noncommunicable-diseases.verify'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/noncommunicable-diseases');
    await expect(page.getByRole('button', { name: 'Link care plan and enrol' })).toBeVisible();
    await page.goto(`/programmes/noncommunicable-diseases/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Verify', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Assign follow-up' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Vérifier', exact: true })).toBeVisible();
  });
});

test.describe('mortality surveillance pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const rec = {
    recordId: ID, recordRef: 'MR-STUB-1', episodeId: ID, patientLink: 'link:stub-1', conditionCode: 'A41.9', status: 'AWAITING_CODING', outcome: 'DIED', eventTime: '2026-12-05T16:00:00Z', causeRestricted: true,
    outcomes: [{ outcomeId: ID, outcome: 'DIED', eventTime: '2026-12-05T16:00:00Z', evidenceKind: 'FACILITY_DEATH_RECORD', evidenceRef: 'evidence:stub', sourceVersion: 1, supersedes: null, reasonCode: null, actor: 'mortofficer.synthetic', at: '2026-12-05T17:00:00Z' }],
    certificates: [{ certificateId: ID, certifier: null, certifierRef: null, manner: null, pregnancy: null, autopsy: null, lines: [], supersedes: null, reasonCode: null, certifiedAt: '2026-12-05T18:00:00Z', current: true }],
    codings: [], discrepancies: ['CERTIFICATE_NOT_CODED'], latestReview: null, recordedBy: 'mortofficer.synthetic', createdAt: '2026-12-05T17:00:00Z',
  };
  const handlers = {
    '/api/v1/surveillance/mortality/records$': (r: Route) => r.fulfill({ json: [{ recordId: ID, recordRef: 'MR-STUB-1', outcome: 'DIED', eventTime: rec.eventTime, status: 'AWAITING_CODING', discrepancies: ['CERTIFICATE_NOT_CODED'], createdAt: rec.createdAt }] }),
    '/api/v1/surveillance/mortality/records/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: rec }),
    '/api/v1/surveillance/mortality/report$': (r: Route) => r.fulfill({ json: { definitionVersion: 'v1', sourceWatermark: null, freshness: 'NO_DATA', figures: [{ key: 'MORTALITY_EPISODES', value: null, status: 'NOT_CONFIGURED' }, { key: 'MORTALITY_DEATHS', value: null, status: 'SUPPRESSED' }], outcomeCompletenessPercent: null, openDiscrepancies: 0, byCause: [] } }),
  };
  test('the cause of death is hidden from a reader without cause access and the report never shows missing as zero', async ({ page }) => {
    await stub(page, ['surveillance.mortality.read', 'surveillance.mortality.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/mortality');
    await expect(page.getByRole('heading', { level: 1, name: 'Mortality surveillance' })).toBeVisible();
    await expect(page.getByRole('row', { name: /MR-STUB-1/ }).getByText('Awaiting coding')).toBeVisible();
    await page.goto(`/surveillance/mortality/records/${ID}`);
    await expect(page.getByText('The cause of death is hidden from your role.')).toBeVisible();
    await expect(page.getByText('The current certificate is not coded')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Certify cause of death' })).toHaveCount(0);
    await page.goto('/surveillance/mortality/reports');
    await expect(page.getByText('Hidden (small count)').first()).toBeVisible();
    await expect(page.getByText('Not known').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('mortality pages in French', async ({ page }) => {
    await stub(page, ['surveillance.mortality.read', 'surveillance.mortality.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/mortality');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { level: 1, name: 'Surveillance de la mortalité' })).toBeVisible();
  });
});

test.describe('forecasting pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const model = { modelId: ID, modelKey: 'seasonal-naive', modelVersion: '1.0.0', indicatorKey: 'MALARIA_TESTED', seasonLength: 4, maxHorizon: 4, purpose: 'Weekly outlook', inputs: 'weekly series', assumptions: 'next season repeats the last',
    knownLimits: 'cannot anticipate a change', holdoutStart: '2025-06-01', holdoutEnd: '2025-08-31', validationMae: 3.5, validationCoverage: 78, validationNote: 'held out', toleranceMae: 5, state: 'APPROVED', flagged: true, contentHash: 'd'.repeat(64),
    proposedBy: 'fcanalyst', proposedAt: '2026-12-01T10:00:00Z', decidedBy: 'reviewer', suspensionReason: null, runCount: 1, monitoring: [] };
  const run = { runId: ID, modelId: ID, modelKey: 'seasonal-naive', modelVersion: '1.0.0', modelState: 'APPROVED', seriesId: ID, indicatorKey: 'MALARIA_TESTED', unit: 'WEEK', horizon: 2, levelPercent: 80, visible: true, withheldReason: null,
    periods: ['2025-04-28', '2025-05-05'], point: [112, 113], lower: [112, 113], upper: [116, 117], inputPoints: 16, completenessPercent: 100, sourceWatermark: null, seriesHash: 'e'.repeat(64), disclaimerCode: 'NOT_GUIDANCE',
    disclaimer: 'x', createdBy: 'fcanalyst', createdAt: '2026-12-02T10:00:00Z', monitoring: null };
  const base = '/api/v1/analytics/forecasting';
  const handlers = (r: object) => ({
    [`${base}/models$`]: (x: Route) => x.fulfill({ json: [model] }),
    [`${base}/series$`]: (x: Route) => x.fulfill({ json: [] }),
    [`${base}/runs$`]: (x: Route) => x.fulfill({ json: [run] }),
    [`${base}/records/[0-9a-f-]{36}$`]: (x: Route) => x.fulfill({ json: r }),
    [`${base}/report$`]: (x: Route) => x.fulfill({ json: { models: 1, modelsByState: { APPROVED: 1 }, flaggedModels: 1, runs: 1, visibleRuns: 1, monitoredRuns: 0, unmonitoredRuns: 1,
      accuracy: [{ modelId: ID, modelKey: 'seasonal-naive', modelVersion: '1.0.0', state: 'APPROVED', flagged: true, toleranceMae: 5, runs: 1, monitoredRuns: 0, meanAbsoluteError: null, meanIntervalCoverage: null, knownLimits: 'cannot anticipate a change' }],
      sourceWatermarks: { MALARIA: null } } }),
  });
  const caps = ['analytics.forecasting.read', 'analytics.forecasting.report.read'];
  test('the disclaimer is always shown, a flagged model is labelled and a forecast shows its interval', async ({ page }) => {
    await stub(page, caps, handlers({ kind: 'RUN', model: null, run }));
    await signIn(page, '/sign-in');
    await page.goto('/analytics/forecasting');
    await expect(page.getByRole('heading', { level: 1, name: 'Forecasting' })).toBeVisible();
    await expect(page.getByText('It is not a confirmed outbreak and it is not clinical or public-health guidance.')).toBeVisible();
    await expect(page.getByText('Flagged: error above tolerance').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Propose model' })).toHaveCount(0);
    await page.goto(`/analytics/forecasting/records/${ID}`);
    await expect(page.getByText('It is not a confirmed outbreak and it is not clinical or public-health guidance.').first()).toBeVisible();
    await expect(page.getByRole('columnheader', { name: 'Upper bound' })).toBeVisible();
    await expect(page.getByRole('cell', { name: '116' })).toBeVisible();
    await expect(page.getByText('Not known: the source had no data')).toBeVisible();
    await page.goto('/analytics/forecasting/reports');
    await expect(page.getByText('Accuracy and limits by model').first()).toBeVisible();
    await expect(page.getByText('Not compared').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a suspended model shows no forecast values', async ({ page }) => {
    await stub(page, caps, handlers({ kind: 'RUN', model: null, run: { ...run, modelState: 'SUSPENDED', visible: false, withheldReason: 'MODEL_SUSPENDED', point: null, lower: null, upper: null } }));
    await signIn(page, '/sign-in');
    await page.goto(`/analytics/forecasting/records/${ID}`);
    await expect(page.getByText('The model was suspended, so its forecasts are withheld.')).toBeVisible();
    await expect(page.getByRole('columnheader', { name: 'Upper bound' })).toHaveCount(0);
  });
  test('French labels', async ({ page }) => {
    await stub(page, caps, handlers({ kind: 'RUN', model: null, run }));
    await signIn(page, '/sign-in');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/analytics/forecasting');
    await expect(page.getByRole('heading', { level: 1, name: 'Prévisions' })).toBeVisible();
  });
});

test.describe('civil registration pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const notice = {
    noticeId: ID, noticeRef: 'CN-STUB-1', eventType: 'DEATH', eventDate: '2026-12-05', personLink: 'link:stub-1', mortalityRecordId: ID, evidenceRef: 'evidence:stub', recipientRef: 'mock:registry', correctsNoticeId: null, supersededBy: null,
    preparedBy: 'civilofficer.synthetic', validatedBy: 'civilsteward.synthetic', issuerRef: 'issuer:stub', state: 'SENT', officialRegistration: false, registrationReference: null, rejectionReason: null, attempts: 1,
    events: [{ state: 'SENT', ref: 'status:202', actor: 'civilofficer.synthetic', at: '2026-12-05T19:00:00Z' }], receipts: [], createdAt: '2026-12-05T17:30:00Z',
  };
  const handlers = {
    '/api/v1/integrations/civil-registration/notices$': (r: Route) => r.fulfill({ json: [{ noticeId: ID, noticeRef: 'CN-STUB-1', eventType: 'DEATH', eventDate: '2026-12-05', state: 'SENT', superseded: false, createdAt: notice.createdAt }] }),
    '/api/v1/integrations/civil-registration/notices/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: notice }),
    '/api/v1/integrations/civil-registration/receipts$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/integrations/civil-registration/report$': (r: Route) => r.fulfill({ json: { freshness: 'FRESH', sourceWatermark: notice.createdAt, prepared: 0, validated: 0, sendFailed: 0, pendingRegistration: 1, registered: 0, rejected: 0, oldestPendingSeconds: null, rejectedByReason: [], unmatchedReceipts: 0, conflictingReceipts: 0,
      deathCompleteness: [{ key: 'CIVIL_DEATHS_REPORTED', value: null, status: 'SUPPRESSED' }], registeredCompletenessPercent: null } }),
  };
  test('a sent notice is shown as a notification, not a registration; French labels', async ({ page }) => {
    await stub(page, ['integrations.civil-registration.read', 'integrations.civil-registration.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/integrations/civil-registration/records/${ID}`);
    await expect(page.getByText('No, notification only')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Send notice' })).toHaveCount(0);
    await page.goto('/integrations/civil-registration/reports');
    await expect(page.getByText('Hidden (small count)').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/integrations/civil-registration');
    await expect(page.getByRole('heading', { level: 1, name: 'État civil' })).toBeVisible();
  });
});

test.describe('prevention campaign pages (stubbed API; real-API evidence is in the backend integration tests)', () => {
  const camp = {
    campaignId: ID, campaignRef: 'PC-STUB-1', name: 'Synthetic net distribution', interventionCode: 'ITN', roundRef: 'R1', areaCode: 'SYN-D1', ageBand: 'all', sex: 'all', populationYear: 2025,
    startsOn: '2026-12-01', endsOn: '2026-12-20', plannedBy: 'pcmanager.synthetic', status: 'PLANNED', approvedBy: null, approvalRef: null, denominatorVersionId: null, denominator: null,
    allocations: [], deliveries: [], allocated: 0, delivered: 0, personsAggregate: 0, personsIndividual: 0, coveragePercent: null, reachExceedsDenominator: false, reviewRef: null,
  };
  const handlers = {
    '/api/v1/programmes/prevention-campaigns/campaigns(\\?.*)?$': (r: Route) => r.fulfill({ json: [{ campaignId: ID, campaignRef: 'PC-STUB-1', name: camp.name, interventionCode: 'ITN', roundRef: 'R1', status: 'PLANNED', coveragePercent: null }] }),
    '/api/v1/programmes/prevention-campaigns/campaigns/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: camp }),
    '/api/v1/programmes/prevention-campaigns/report$': (r: Route) => r.fulfill({ json: { definitionVersion: 'prevention-coverage-1', sourceWatermark: null, freshness: 'NO_DATA', rounds: [{ roundRef: 'R1', campaigns: 1, closed: 0, allocated: 0, delivered: 0, unusedReturned: 0, writtenOff: 0, unaccounted: 0, personsAggregate: 0, personsIndividual: 0, denominator: null, campaignsWithoutDenominator: 1, coveragePercent: null, deliveryVariancePercent: null }], exceptions: [] } }),
  };
  test('coverage is never shown as zero without an approved population and readers get no actions', async ({ page }) => {
    await stub(page, ['programmes.prevention-campaigns.read', 'programmes.prevention-campaigns.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/prevention-campaigns');
    await expect(page.getByRole('heading', { level: 1, name: 'Prevention campaigns' })).toBeVisible();
    await expect(page.getByRole('row', { name: /PC-STUB-1/ }).getByText('Not available')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Plan campaign' })).toHaveCount(0);
    await page.goto(`/programmes/prevention-campaigns/records/${ID}`);
    await expect(page.getByText('No approved population estimate is linked yet, so coverage is not available.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve target and intervention' })).toHaveCount(0);
    await page.goto('/programmes/prevention-campaigns/reports');
    await expect(page.getByText('No data received')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('voided delivery lines stay visible and an approved coverage export can be downloaded', async ({ page }) => {
    const voided = { ...camp, status: 'APPROVED', allocations: [{ allocationId: ID, siteRef: 'facility:11111111-1111-4111-8111-111111111111', lotRef: 'LOT-1', supervisor: 'chwsupervisor.synthetic', quantity: 10, delivered: 0, unusedReturned: 0, writtenOff: 0, unaccounted: 10, reconciled: false, writeOffReason: null }],
      deliveries: [{ deliveryId: ID, allocationId: ID, deliveryRef: 'card:1', evidenceKind: 'INDIVIDUAL', cohortRef: 'member:syn-1', personsReached: 1, quantity: 1, day: '2026-12-05', recordedBy: 'chwsupervisor.synthetic', voided: true, voidReason: 'wrong_member' }] };
    await stub(page, ['programmes.prevention-campaigns.read', 'programmes.prevention-campaigns.report.read', 'programmes.prevention-campaigns.void', 'programmes.prevention-campaigns.export.request'], {
      ...handlers,
      '/api/v1/programmes/prevention-campaigns/campaigns/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: voided }),
      '/api/v1/programmes/prevention-campaigns/exports$': (r: Route) => r.fulfill({ json: [{ exportId: ID, recipientRef: 'recipient:moh', definitionVersion: 'prevention-coverage-1', contentHash: 'a'.repeat(64), sourceWatermark: null, requestedBy: 'pcmanager.synthetic', state: 'APPROVED', decidedBy: 'pcmanager2.synthetic', approvalRef: 'approval:1' }] }),
      '/api/v1/programmes/prevention-campaigns/exports/[0-9a-f-]{36}/download$': (r: Route) => r.fulfill({ status: 200, contentType: 'text/csv', body: 'definition_version,round_ref\nprevention-coverage-1,R1\n' }),
    });
    await signIn(page, '/sign-in');
    await page.goto(`/programmes/prevention-campaigns/records/${ID}`);
    await expect(page.getByText('Voided: wrong_member')).toBeVisible();
    await page.goto('/programmes/prevention-campaigns/reports');
    await expect(page.getByRole('heading', { name: 'Coverage exports' })).toBeVisible();
    const download = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download CSV' }).click();
    expect((await download).suggestedFilename()).toMatch(/^prevention-coverage-.*\.csv$/);
  });
  test('prevention campaign pages in French', async ({ page }) => {
    await stub(page, ['programmes.prevention-campaigns.read', 'programmes.prevention-campaigns.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/programmes/prevention-campaigns');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { level: 1, name: 'Campagnes de prévention' })).toBeVisible();
  });
});

test.describe('medical commodity pages (stubbed API; backend evidence is in CommodityIntegrationTest)', () => {
  const snap = { snapshotId: ID, productCode: 'ACT-20', lotRef: 'LOT-STUB', locationRef: 'store-1', quantity: 0, unit: 'BOX100', observedAt: '2026-12-08T10:00:00Z', sourceVersion: 2, expiryDate: null, avgDailyUse: null,
    normalization: 'NORMALIZED', baseQuantity: 0, baseUnit: 'TABLET', daysOfStock: null, status: 'STOCKOUT', health: 'UNKNOWN', receivedBy: 'logofficer.synthetic', receivedAt: '2026-12-08T10:01:00Z', current: true };
  const red = { requestId: ID, snapshotId: ID, productCode: 'ACT-20', lotRef: 'LOT-STUB', fromLocationRef: 'store-1', toLocationRef: 'store-2', baseQuantity: 100, baseUnit: 'TABLET', reasonCode: 'cover', requestedBy: 'logofficer.synthetic',
    requestedAt: '2026-12-08T11:00:00Z', state: 'REQUESTED', responseRef: null, respondedBy: null, receiptRef: null, receivedBaseQuantity: null, receivedBy: null };
  const handlers = {
    '/api/v1/logistics/commodities/positions': (r: Route) => r.fulfill({ json: { items: [snap], nextCursor: null, sourceWatermark: '2026-12-08T10:01:00Z' } }),
    '/api/v1/logistics/commodities/conversions$': (r: Route) => r.fulfill({ json: [{ conversionId: ID, productCode: 'ACT-20', fromUnit: 'BOX100', baseUnit: 'TABLET', factor: 100, proposedBy: 'logofficer.synthetic', state: 'PROPOSED', approvedBy: null, approvalRef: null }] }),
    '/api/v1/logistics/commodities/redistributions$': (r: Route) => r.fulfill({ json: [red] }),
    '/api/v1/logistics/commodities/snapshots/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { snapshot: snap, history: [snap], lotsAtLocation: [snap], redistributions: [red] } }),
    '/api/v1/logistics/commodities/report': (r: Route) => r.fulfill({ json: { definitionVersion: 'commodity-stock-v1', sourceWatermark: null, periodStart: null, periodEnd: null, positions: 2, counted: 1, unitNotApproved: 1, stale: 0, stockouts: 1, expired: 0,
      expiryRisk: 0, understock: 0, overstock: 0, daysOfStockUnknown: 1, medianDaysOfStock: null, activeFacilities: 3, activeFacilitiesNotReporting: 1, redistributionsOpen: 1, redistributionsReconciled: 0, redistributionsDiscrepancy: 0 } }),
    '/api/v1/logistics/commodities/report/export$': (r: Route) => r.fulfill({ status: 200, contentType: 'text/csv', headers: { 'Content-Disposition': 'attachment; filename="commodity-report.csv"' }, body: 'field,value\n"positions","2"\n' }),
  };
  test('an officer sees stockouts and unknown days of stock, but no approval or response controls', async ({ page }) => {
    await stub(page, ['logistics.commodities.read', 'logistics.commodities.report.read', 'logistics.commodities.ingest', 'logistics.commodities.redistribute'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/logistics/commodities');
    await expect(page.getByRole('heading', { level: 1, name: 'Medical commodities' })).toBeVisible();
    await expect(page.getByRole('row', { name: /LOT-STUB/ }).first().getByText('Stockout')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve conversion' })).toHaveCount(0);
    await page.goto(`/logistics/commodities/records/${ID}`);
    await expect(page.getByRole('heading', { name: 'Lots at this location, first expiry first' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Accept request' })).toHaveCount(0);
    await page.goto('/logistics/commodities/reports');
    await expect(page.getByRole('row', { name: /Median days of stock/ }).getByText('Unknown')).toBeVisible();
    const download = page.waitForEvent('download');
    await page.getByLabel('Who will receive this file').fill('Ministry of Health');
    await page.getByRole('button', { name: 'Export report (CSV)' }).click();
    expect((await download).suggestedFilename()).toBe('commodity-report.csv');
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a pharmacist sees approval and response controls; French labels', async ({ page }) => {
    await stub(page, ['logistics.commodities.read', 'logistics.commodities.respond', 'logistics.commodities.decide'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/logistics/commodities');
    await expect(page.getByRole('button', { name: 'Approve conversion' })).toBeDisabled();
    await page.goto(`/logistics/commodities/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Accept request' })).toBeDisabled();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('button', { name: 'Accepter la demande' })).toBeVisible();
    await page.goto('/logistics/commodities');
    await expect(page.getByRole('heading', { level: 1, name: 'Produits médicaux' })).toBeVisible();
  });
  test('a source pull goes through the contract connector and an unreachable source is shown as unavailable, never as zero', async ({ page }) => {
    const pulls = [{ runId: ID, sourceRef: 'mock:down', contractVersion: 'commodity-stock-source-v1', outcome: 'UNAVAILABLE', received: 0, unchanged: 0, stale: 0, refused: 0, actor: 'logofficer.synthetic', at: '2026-12-12T08:00:00Z' }];
    const posted: unknown[] = [];
    await stub(page, ['logistics.commodities.read', 'logistics.commodities.source.pull'], { ...handlers,
      '/api/v1/logistics/commodities/source-pulls$': (r: Route) => {
        if (r.request().method() !== 'POST') return r.fulfill({ json: pulls });
        posted.push(r.request().postDataJSON());
        return r.fulfill({ json: { ...pulls[0], sourceRef: 'mock:lmis', outcome: 'COMPLETED', received: 3 } });
      } });
    await signIn(page, '/sign-in');
    await page.goto('/logistics/commodities');
    await expect(page.getByRole('row', { name: /mock:down/ }).getByText('Source unavailable')).toBeVisible();
    await page.getByLabel('Source reference').fill('mock:lmis');
    await page.getByRole('button', { name: 'Pull from source' }).click();
    await expect.poll(() => posted.length).toBe(1);
    expect(posted[0]).toMatchObject({ sourceRef: 'mock:lmis' });
    expect((posted[0] as { runId: string }).runId).toMatch(/^[0-9a-f-]{36}$/);
  });
});

test.describe('antimicrobial resistance pages (stubbed API)', () => {
  const ob = {
    observationId: ID, labResultId: '33333333-3333-3333-3333-333333333333', isolateRef: 'iso:STUB-1', organismCode: '112283007', antimicrobialCode: 'J01DD04', method: null, breakpointVersion: 'EUCAST-2026', interpretation: 'R',
    collectedOn: '2026-12-01', period: '2026-12', state: 'QUARANTINED', quarantineReason: 'MISSING_METHOD', reasonCode: null, duplicate: false, counted: false, labResultEffective: true,
    organismCodeSet: 'NO_ACTIVE_RELEASE', antimicrobialCodeSet: 'NO_ACTIVE_RELEASE', receivedBy: 'labverifier.synthetic', validatedBy: null, receivedAt: '2026-12-02T10:00:00Z', validatedAt: null, note: 'SURVEILLANCE_ONLY_NOT_TREATMENT_GUIDANCE',
  };
  const handlers = {
    '/api/v1/surveillance/antimicrobial-resistance/observations(\\?.*)?$': (r: Route) => r.fulfill({ json: [ob] }),
    '/api/v1/surveillance/antimicrobial-resistance/observations/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: ob }),
    '/api/v1/surveillance/antimicrobial-resistance/aggregates$': (r: Route) => r.fulfill({ json: [] }),
    '/api/v1/surveillance/antimicrobial-resistance/report(\\?.*)?$': (r: Route) => r.fulfill({ json: { period: '2026-12', completeness: { received: 1, quarantined: 1, pendingValidation: 0, validated: 0, rejected: 0, duplicates: 0, counted: 0, completenessPercent: 0 }, approved: [], awaitingApproval: 0, note: 'SURVEILLANCE_ONLY_NOT_TREATMENT_GUIDANCE' } }),
  };
  test('a quarantined result is set aside, cannot be validated, and no rate is shown without approval', async ({ page }) => {
    await stub(page, ['surveillance.antimicrobial-resistance.read', 'surveillance.antimicrobial-resistance.report.read', 'surveillance.antimicrobial-resistance.validate'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/antimicrobial-resistance');
    await expect(page.getByRole('heading', { level: 1, name: 'Antimicrobial resistance' })).toBeVisible();
    await expect(page.getByText('This page never recommends a treatment').first()).toBeVisible();
    await expect(page.getByRole('row', { name: /iso:STUB-1/ }).getByText('Set aside')).toBeVisible();
    await page.goto(`/surveillance/antimicrobial-resistance/records/${ID}`);
    await expect(page.getByText('the test method is missing').first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Validate' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Reject' })).toBeVisible();
    await page.goto('/surveillance/antimicrobial-resistance/reports');
    await expect(page.getByText('No approved summary for this month, so no rate is shown.')).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a lab verifier cannot validate; French labels', async ({ page }) => {
    await stub(page, ['surveillance.antimicrobial-resistance.read', 'surveillance.antimicrobial-resistance.receive'], handlers);
    await signIn(page, '/sign-in');
    await page.goto(`/surveillance/antimicrobial-resistance/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Reject' })).toHaveCount(0);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/surveillance/antimicrobial-resistance');
    await expect(page.getByRole('heading', { level: 1, name: 'Résistance aux antimicrobiens' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Enregistrer le résultat' })).toBeVisible();
  });
});

test.describe('one health surveillance pages (stubbed API; real-API evidence is in the real-stack run)', () => {
  const sig = {
    signalId: ID, signalRef: 'OH-STUB-1', sector: 'ANIMAL', sourceRef: 'source:vet-post', signalType: 'LIVESTOCK_DIE_OFF', areaCode: 'SYN-POP-D1', areaName: 'Synthetic district one', areaLevel: 'DISTRICT',
    observedAt: '2026-12-05T08:00:00Z', claimedConfidence: 'MEDIUM', evidenceRef: 'evidence:photo', labResultId: null, status: 'CAPTURED', humanCaseAttribution: 'NONE', validation: null,
    referrals: [], incidents: [], feedback: [], capturedBy: 'ohofficer.synthetic', createdAt: '2026-12-05T09:00:00Z',
  };
  const handlers = {
    '/api/v1/surveillance/one-health/signals(\\?.*)?$': (r: Route) => r.fulfill({ json: [sig] }),
    '/api/v1/surveillance/one-health/signals/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: sig }),
    '/api/v1/surveillance/one-health/report(\\?.*)?$': (r: Route) => r.fulfill({ json: { definitionVersion: 'one-health-report-1', sourceWatermark: null, freshness: 'NO_DATA', figures: [{ key: 'ONE_HEALTH_SIGNALS', value: null, status: 'NOT_CONFIGURED' }, { key: 'ONE_HEALTH_REFERRALS', value: null, status: 'SUPPRESSED' }], bySectorAndStatus: [] } }),
  };
  test('a reader sees signals without human case attribution and the report never shows missing as zero', async ({ page }) => {
    await stub(page, ['surveillance.one-health.read', 'surveillance.one-health.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/one-health');
    await expect(page.getByRole('heading', { level: 1, name: 'One Health surveillance' })).toBeVisible();
    await expect(page.getByRole('row', { name: /OH-STUB-1/ }).getByText('Awaiting validation')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Capture signal' })).toHaveCount(0);
    await page.goto(`/surveillance/one-health/records/${ID}`);
    await expect(page.getByText('None: signals are never attributed to a human case automatically')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Record validation' })).toHaveCount(0);
    await page.goto('/surveillance/one-health/reports');
    await expect(page.getByText('Hidden (small count)').first()).toBeVisible();
    await expect(page.getByText('Not known').first()).toBeVisible();
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a plant signal is shown and can be captured, in English and French', async ({ page }) => {
    await stub(page, ['surveillance.one-health.read', 'surveillance.one-health.capture'], { ...handlers, '/api/v1/surveillance/one-health/signals/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { ...sig, sector: 'PLANT', signalType: 'CROP_DISEASE' } }) });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/one-health');
    await expect(page.locator('option[value="PLANT"]').first()).toHaveText('Plants and crops');
    await page.goto(`/surveillance/one-health/records/${ID}`);
    await expect(page.getByText('Plants and crops').first()).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByText('Végétaux et cultures').first()).toBeVisible();
  });
  const alertRow = { alertId: ID, kind: 'CASES', districtCode: 'D1', districtName: 'Synthetic district one', signalId: ID, signalRef: 'OH-STUB-1', sector: 'ANIMAL', signalType: 'LIVESTOCK_DIE_OFF', observedAt: '2026-12-05T08:00:00Z', humanSignalId: null, humanSignalRef: null,
    conditionCode: 'A22', humanCases: { value: null, status: 'SUPPRESSED' }, windowDays: 14, createdAt: '2026-12-06T09:00:00Z', state: 'OPEN', reasonCode: null };
  test('an automatic human and animal alert is shown, handled, and never claims a cause', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const sent: unknown[] = []; let state = 'OPEN';
    await stub(page, ['surveillance.one-health.read', 'surveillance.one-health.alerts.read', 'surveillance.one-health.alerts.decide'], { ...handlers,
      '/api/v1/surveillance/one-health/alerts$': (r: Route) => r.fulfill({ json: state === new URL(r.request().url()).searchParams.get('state') ? [{ ...alertRow, state }] : [] }),
      '/api/v1/surveillance/one-health/alerts/[0-9a-f-]{36}/decision$': (r: Route) => { sent.push(r.request().postDataJSON()); state = 'INVESTIGATING'; return r.fulfill({ json: { ...alertRow, state } }); } });
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/one-health');
    const table = page.getByRole('table', { name: 'Automatic alerts: people and animals' });
    await expect(table).toContainText('Synthetic district one'); await expect(table).toContainText('Reported cases of A22: a small number');
    await page.getByRole('button', { name: 'Handle alert' }).click();
    await expect(page.getByText('This is not proof that one caused the other.')).toBeVisible();
    await page.getByLabel('Reason for the alert decision').fill('JOINT_VISIT');
    await page.getByRole('button', { name: 'Save alert decision' }).click();
    await expect(page.getByText('No alert in this list.')).toBeVisible();
    expect(sent).toEqual([{ decision: 'INVESTIGATE', reasonCode: 'JOINT_VISIT' }]);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { name: 'Alertes automatiques : humains et animaux' })).toBeVisible();
  });
  test('one health pages in French', async ({ page }) => {
    await stub(page, ['surveillance.one-health.read', 'surveillance.one-health.report.read'], handlers);
    await signIn(page, '/sign-in');
    await page.goto('/surveillance/one-health');
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { level: 1, name: 'Surveillance Une seule santé' })).toBeVisible();
  });
});

test.describe('confirmation before actions that cannot be undone (stubbed API: wiring only)', () => {
  test('withdrawing access asks first; "Keep as is" sends nothing, "Confirm" sends the decision; French text', async ({ page }) => {
    const decided: unknown[] = [];
    const approved = { ...grant, state: 'APPROVED' };
    await stub(page, everything, {
      '/access/grants$': (r) => r.fulfill({ json: [approved] }),
      '/access/grants/[0-9a-f-]{36}$': (r) => r.fulfill({ json: { grant: approved, requestedAt: '2026-01-01T09:00:00Z', decisions: [] } }),
      '/access/grants/.*/decision$': (r) => { decided.push(r.request().postDataJSON()); return r.fulfill({ json: { ...approved, state: 'REVOKED' } }); },
    });
    await signIn(page, `/sign-in?returnTo=/team-access/records/${ID}`);
    await expect(page).toHaveURL(new RegExp(`/team-access/records/${ID}$`));
    await page.getByLabel('Approval reference').fill('approval:revoke-1');
    await page.getByRole('button', { name: 'Withdraw', exact: true }).click();
    await expect(page.getByRole('alert').filter({ hasText: 'Please confirm: Withdraw.' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Confirm', exact: true })).toBeFocused();
    await page.getByRole('button', { name: 'Keep as is' }).click();
    expect(decided).toHaveLength(0);
    await expect(page.getByRole('button', { name: 'Withdraw', exact: true })).toBeFocused();
    await page.getByRole('button', { name: 'Withdraw', exact: true }).click();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('button', { name: 'Withdraw', exact: true })).toBeFocused();
    await expect(page.getByRole('button', { name: 'Confirm', exact: true })).toHaveCount(0);
    expect(decided).toHaveLength(0);
    await page.getByRole('button', { name: 'Withdraw', exact: true }).click();
    await page.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect.poll(() => decided.length).toBe(1);
    expect(decided[0]).toMatchObject({ decision: 'REVOKE', approvalRef: 'approval:revoke-1' });
    await page.getByRole('button', { name: 'FR' }).click();
    await page.getByRole('button', { name: 'Retirer', exact: true }).click();
    await expect(page.getByRole('button', { name: 'Confirmer', exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Ne rien changer' })).toBeVisible();
    const sideways = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 1);
    expect(sideways).toBe(false);
  });
});

test.describe('import centre (stubbed API; backend evidence is in ImportIntegrationTest)', () => {
  const ds = [{ code: 'health-workers', titleEn: 'Health worker invitations', titleFr: 'Invitations de personnels de santé', descriptionEn: 'Links practitioners.', descriptionFr: 'Rattache des praticiens.', scope: 'FACILITY',
    columns: [{ key: 'practitioner_ref', labelEn: 'Practitioner reference', labelFr: 'Référence du praticien', type: 'REF', required: true, allowed: [], formatEn: '', formatFr: '', example: 'practitioner:SYN-EXAMPLE' },
      { key: 'facility_ref', labelEn: 'Facility identifier', labelFr: 'Identifiant de l’établissement', type: 'UUID', required: true, allowed: [], formatEn: '', formatFr: '', example: '' }] }];
  const batch = { batchId: ID, dataset: 'health-workers', fileName: 'synthetic.csv', fileHash: 'ab'.repeat(32), rowCount: 3, errorCount: 1, state: 'INVALID', reasonCode: null, uploadedBy: 'officer.synthetic', uploadedAt: '2026-12-11T10:00:00Z', decidedBy: null, decidedAt: null };
  const ready = { ...batch, state: 'VALIDATED', errorCount: 0 };
  const handlers = (b: typeof batch) => ({
    '/api/v1/imports/datasets$': (r: Route) => r.fulfill({ json: ds }),
    '/api/v1/imports/datasets/[a-z-]+/template$': (r: Route) => r.fulfill({ body: '﻿practitioner_ref,facility_ref\r\n', contentType: 'text/csv' }),
    '/api/v1/imports/batches$': (r: Route) => (r.request().method() === 'POST' ? r.fulfill({ json: b }) : r.fulfill({ json: { items: [b], nextCursor: null } })),
    '/api/v1/imports/batches/[0-9a-f-]{36}$': (r: Route) => r.fulfill({ json: { batch: b, columns: ['practitioner_ref', 'facility_ref'], problems: b.errorCount ? [{ rowNo: 2, problems: ['facility_ref:UNKNOWN_FACILITY'] }] : [], moreProblems: false } }),
    '/api/v1/imports/batches/[0-9a-f-]{36}/approval$': (r: Route) => r.fulfill({ json: { ...b, state: 'COMMITTED', decidedBy: 'reviewer.synthetic' } }),
  });
  test('an officer downloads a template, uploads a file and sees row problems; no review controls', async ({ page }) => {
    await stub(page, ['administration.imports.read', 'administration.imports.upload'], handlers(batch));
    await signIn(page, '/sign-in');
    await page.goto('/imports');
    await expect(page.getByRole('heading', { level: 1, name: 'Imports' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Administrative areas' }).first()).toBeVisible();
    const dl = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Download template' }).click();
    expect((await dl).suggestedFilename()).toBe('health-workers-template.csv');
    await page.getByLabel('CSV file').setInputFiles({ name: 'synthetic.csv', mimeType: 'text/csv', buffer: Buffer.from('practitioner_ref,facility_ref\npr:syn,x\n') });
    await page.getByRole('button', { name: 'Upload and check' }).click();
    await expect(page).toHaveURL(new RegExp(`/imports/records/${ID}$`));
    await page.getByRole('tab', { name: /Problems/ }).click();
    await expect(page.getByRole('row', { name: /Facility identifier: no registered facility/ })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Approve and save' })).toHaveCount(0);
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('a reviewer approves a checked file; French labels', async ({ page }) => {
    await stub(page, ['administration.imports.read', 'administration.imports.review'], handlers(ready));
    await signIn(page, '/sign-in');
    await page.goto(`/imports/records/${ID}`);
    await page.getByRole('button', { name: 'Approve and save' }).click();
    await expect(page.getByText('Saved').first()).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await page.goto('/imports');
    await expect(page.getByRole('heading', { level: 1, name: 'Imports' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Télécharger le modèle' })).toBeVisible();
  });
  for (const width of [360, 768, 1280]) {
    test(`imports page has no horizontal overflow at ${width}px`, async ({ page }) => {
      await page.setViewportSize({ width, height: 900 });
      await stub(page, ['administration.imports.read', 'administration.imports.upload', 'administration.imports.review'], handlers(batch));
      await signIn(page, '/sign-in');
      await page.goto('/imports');
      await expect(page.getByRole('heading', { level: 1, name: 'Imports' })).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBe(true);
    });
  }
});

test.describe('shared styling components (stubbed API)', () => {
  test('audit verification shows a status badge with a mark and text, not colour alone', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/audit-trail');
    await page.getByRole('button', { name: 'Verify the record' }).click();
    const badge = page.getByRole('status').locator('.badge.success');
    await expect(badge).toContainText('The record is intact.');
    await expect(badge).toContainText('5 entries checked');
    // The mark is a decorative icon (aria-hidden) next to the words, so meaning never rests on colour alone.
    await expect(badge.locator('svg[aria-hidden="true"]')).toHaveCount(1);
  });

  test('the overview groups areas under section headings; a tile without figures says what it is for in at most three lines', async ({ page }) => {
    await stub(page, everything);
    await signIn(page);
    await page.goto('/overview');
    await expect(page.getByRole('main').getByRole('heading', { level: 2, name: 'Administration' })).toBeVisible();
    const tile = page.getByRole('main').getByRole('link', { name: /Health facilities/ }).filter({ has: page.locator('h3') });
    await expect(tile).toBeVisible();
    const box = await tile.locator('.tile-text').evaluate((el) => ({ white: getComputedStyle(el).whiteSpace, h: el.getBoundingClientRect().height, lh: parseFloat(getComputedStyle(el).lineHeight) }));
    expect(box.h).toBeLessThanOrEqual(box.lh * 3 + 1);
  });

  test('the overview shows the figures of an area only with its report permission, and a missing figure as words', async ({ page }) => {
    const asked: string[] = [];
    page.on('request', (r) => { const u = new URL(r.url()); if (u.pathname.endsWith('/report')) asked.push(u.pathname); });
    await stub(page, ['programmes.immunisation.read', 'programmes.immunisation.report.read', 'logistics.commodities.read'], {
      '/api/v1/programmes/immunisation/report$': (r: Route) => r.fulfill({ json: { people: 1168, activeDoses: null, peopleWithOverdueDoses: 60 } }),
    });
    await signIn(page);
    await page.goto('/overview');
    const card = page.getByRole('main').getByRole('link', { name: /Immunisation/ }).first();
    await expect(card.getByText('1,168')).toBeVisible();
    await expect(card.getByText('60', { exact: true })).toBeVisible();
    await expect(card.getByText('No data')).toHaveCount(1);
    await expect(page.getByRole('main').getByRole('link', { name: /Medical commodities/ })).toBeVisible();
    expect(new Set(asked)).toEqual(new Set(['/api/v1/programmes/immunisation/report'])); // stock is open to read, but not its report
  });

  test('the dashboard says nothing is waiting when no queue applies to the user', async ({ page }) => {
    await stub(page, ['dashboard.read'], { '/api/v1/dashboard/figures$': (r: Route) => r.fulfill({ json: { figures: [], feeds: [], smallCellThreshold: 5, generatedAt: '2026-12-09T10:00:00Z' } }), '/api/v1/dashboard/explore$': (r: Route) => r.fulfill({ json: { path: [], regions: [], rows: [], measures: [], rowLevel: 'REGION', smallCellThreshold: 5 } }) });
    await signIn(page);
    await page.goto('/dashboard');
    await expect(page.getByRole('region', { name: 'Work waiting' }).getByText('Nothing waiting.')).toBeVisible();
  });
});

test.describe('governed export on foundation report pages (stubbed API)', () => {
  const row = (over: object) => ({ exportId: ID, kind: 'ADMINISTRATIVE_AREAS', selection: 'asOf=2026-06-01', recipientRef: 'Ministry-of-Health', rowCount: 3, contentHash: 'a'.repeat(64), requestedBy: 'tester', requestedAt: '2026-12-01T10:00:00Z', state: 'REQUESTED', decidedBy: null, mine: true, ...over });
  test('a register file is asked for by one person, released by another, then downloaded', async ({ page }) => {
    const rows: object[] = []; const posts: { path: string; body: unknown }[] = [];
    await stub(page, ['administrative-areas.read', 'administrative-areas.report.read', 'administrative-areas.publish'], {
      '/api/v1/foundation/data-exports$': (r: Route) => { if (r.request().method() === 'POST') { posts.push({ path: 'ask', body: r.request().postDataJSON() }); rows.push(row({})); return r.fulfill({ json: rows[0] }); } return r.fulfill({ json: rows }); },
      '/api/v1/foundation/data-exports/[0-9a-f-]{36}/decision$': (r: Route) => { posts.push({ path: 'decide', body: r.request().postDataJSON() }); rows[0] = row({ mine: false, requestedBy: 'colleague', state: 'APPROVED', decidedBy: 'tester' }); return r.fulfill({ json: rows[0] }); },
      '/api/v1/foundation/data-exports/[0-9a-f-]{36}/download$': (r: Route) => r.fulfill({ body: '# report: administrative-areas\n', contentType: 'text/csv' }),
    });
    await signIn(page, '/sign-in');
    await page.goto('/administrative-areas/reports');
    const part = page.getByRole('region', { name: 'Export of the register' }).first();
    await part.getByLabel('Show areas as of').fill('2026-06-01');
    await part.getByLabel('Who will receive this file').fill('Ministry of Health');
    await part.getByRole('button', { name: 'Ask for the file' }).click();
    await expect(part.getByText('Waiting for a second person')).toBeVisible();
    await expect(part.getByText('On: 2026-06-01')).toBeVisible();
    await expect(part.getByRole('button', { name: 'Download' })).toHaveCount(0);
    await expect(part.getByRole('button', { name: 'Approve' })).toHaveCount(0); // never one's own
    expect(posts[0].body).toMatchObject({ kind: 'ADMINISTRATIVE_AREAS', recipientRef: 'Ministry-of-Health', asOf: '2026-06-01' });
    rows[0] = row({ mine: false, requestedBy: 'colleague' });
    await page.reload();
    await expect(part.getByRole('button', { name: 'Approve' })).toBeDisabled();
    await part.getByLabel('Approval reference').fill('approval:1');
    await part.getByRole('button', { name: 'Approve' }).click();
    const download = page.waitForEvent('download');
    await part.getByRole('button', { name: 'Download' }).click();
    expect((await download).suggestedFilename()).toBe('administrative-areas.csv');
    expect(posts[1].body).toEqual({ decision: 'APPROVE', approvalRef: 'approval:1' });
  });
  test('code sets, team access and account security offer the same request, in French and on a phone', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 800 });
    await stub(page, ['code-sets.read', 'code-sets.report.read', 'code-sets.export', 'team-access.read', 'team-access.report.read', 'team-access.export', 'account-security.read', 'account-security.report.read', 'account-security.export'],
      { '/api/v1/foundation/data-exports$': (r: Route) => r.fulfill({ json: [row({ kind: 'CODE_SETS', selection: `releaseId=${ID}` })] }) });
    await signIn(page, '/sign-in');
    await page.goto('/code-sets/reports');
    await page.getByLabel('Release to export').selectOption({ label: 'LOINC 2.77' });
    await expect(page.getByText('Release: LOINC 2.77')).toBeVisible();
    await page.evaluate(() => localStorage.setItem('medisentria.lang', 'fr'));
    for (const path of ['/code-sets/reports', '/team-access/reports', '/account-security/reports']) {
      await page.goto(path);
      await expect(page.getByRole('button', { name: 'Demander le fichier' })).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(391);
    }
  });
  test('code set reports hide the export without the export right', async ({ page }) => {
    await stub(page, ['code-sets.read', 'code-sets.report.read']);
    await signIn(page, '/sign-in');
    await page.goto('/code-sets/reports');
    await expect(page.getByRole('table', { name: 'Releases' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Ask for the file' })).toHaveCount(0);
  });
});

test.describe('filter bars on registry workspaces (stubbed API)', () => {
  test('code sets filter on the server and keep system and status in the address; areas filter by status and text', async ({ page }) => {
    const seen: string[] = [];
    await stub(page, ['code-sets.read', 'administrative-areas.read'], {
      '/api/v1/foundation/terminology/releases$': (r: Route) => { seen.push(new URL(r.request().url()).search); return r.fulfill({ json: new URL(r.request().url()).searchParams.get('status') === 'ACTIVE' ? [] : [release] }); },
      '/api/v1/foundation/geography/versions$': (r: Route) => {
        const q = new URL(r.request().url()).searchParams;
        const all = [version, { ...version, versionId: '22222222-2222-4222-8222-222222222222', authorityRef: 'other-board', status: 'PUBLISHED' }];
        return r.fulfill({ json: all.filter((v) => (!q.get('status') || v.status === q.get('status')) && v.authorityRef.includes(q.get('search') ?? '')) });
      },
    });
    await signIn(page, '/sign-in');
    await page.goto('/code-sets');
    const releases = page.getByRole('table', { name: 'Releases' });
    await expect(releases).toContainText('2.77');
    await page.getByLabel('Status').selectOption('ACTIVE');
    await expect(page.getByText('Nothing matches these filters.')).toBeVisible();
    await expect.poll(() => seen.at(-1)).toBe('?status=ACTIVE');
    expect(new URL(page.url()).search).toBe('?status=ACTIVE');
    await page.reload();
    await expect(page.getByLabel('Status')).toHaveValue('ACTIVE');
    await page.goto('/administrative-areas');
    const versions = page.getByRole('table', { name: 'Versions' });
    await expect(versions.getByRole('row')).toHaveCount(3);
    await page.getByLabel('Status').selectOption('PUBLISHED');
    await expect(versions.getByRole('row')).toHaveCount(2);
    await expect(versions).toContainText('other-board');
    await page.getByLabel('Status').selectOption('');
    await page.getByLabel('Authority or country').fill('synthetic');
    await page.getByRole('button', { name: 'Search', exact: true }).click();
    await expect(versions.getByRole('row')).toHaveCount(2);
    await expect(versions).not.toContainText('other-board');
    expect(new URL(page.url()).search).not.toContain('synthetic'); // free text never enters the address
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });
  test('team access and accounts are filtered by the server; a name sought among registered people is never in an address', async ({ page }) => {
    const urls: string[] = []; const bodies: unknown[] = [];
    const person = { personId: ID, familyName: 'Mbarga', givenName: 'Amina', birthDate: '2025-05-01', gender: 'female', scheduleVersion: null, doses: [], unknownHistory: [], followUp: [] };
    await stub(page, ['team-access.read', 'account-security.read', 'programmes.immunisation.read', 'surveillance.overview.read'], {
      '/api/v1/programmes/immunisation/people$': (r: Route) => r.fulfill({ json: [person] }),
      '/api/v1/programmes/immunisation/people/search$': (r: Route) => { bodies.push(r.request().postDataJSON()); return r.fulfill({ json: [] }); },
      '/api/v1/programmes/immunisation/schedules$': (r: Route) => r.fulfill({ json: [] }),
    });
    page.on('request', (r) => { if (r.url().includes('/api/')) urls.push(r.url()); });
    await signIn(page, '/sign-in');
    await page.goto('/team-access');
    await page.getByLabel('Type of access').selectOption('auditor');
    await page.getByLabel('Status').selectOption('APPROVED');
    await expect.poll(() => urls.at(-1)).toContain('/access/grants?status=APPROVED&role=auditor');
    await page.goto('/account-security');
    await page.getByLabel('From date').fill('2026-01-01');
    await expect.poll(() => urls.at(-1)).toContain('/identity/accounts?from=2026-01-01&limit=50');
    await page.goto('/programmes/immunisation');
    await expect(page.getByRole('cell', { name: 'Mbarga' })).toBeVisible();
    await page.getByLabel('Find a registered person').fill('Mbarga');
    await page.getByRole('button', { name: 'Search', exact: true }).click();
    await expect(page.getByText('Nothing matches these filters.')).toBeVisible();
    expect(bodies.at(-1)).toEqual({ from: null, to: null, status: null, search: 'Mbarga' });
    expect([...urls, page.url()].join(' ')).not.toContain('Mbarga');
    await page.goto('/surveillance/overview');
    await page.getByLabel('Count from').fill('2026-11-01');
    await expect.poll(() => urls.some((u) => u.endsWith('/surveillance/report?from=2026-11-01'))).toBe(true);
  });
});

test.describe('lists that may be cut off (stubbed API)', () => {
  // The notice stays only for a table that is not paged (here the geography report's versions); paged lists show Show more instead.
  const many = (n: number) => Array.from({ length: n }, (_, i) => ({ ...version, versionId: `00000000-0000-4000-8000-${String(i).padStart(12, '0')}`, authorityRef: `board-${i}` }));
  const handlers = (n: number) => ({ '/api/v1/foundation/geography/report$': (r: Route) => r.fulfill({ json: { versions: many(n), unmappedFacilities: 0, unmappedFacilityRefs: [] } }) });
  for (const [n, shown] of [[200, true], [3, false]] as const) {
    test(`a list of ${n} entries ${shown ? 'says older entries may be missing' : 'shows no cut-off note'}`, async ({ page }) => {
      await stub(page, ['administrative-areas.read', 'administrative-areas.report.read'], handlers(n));
      await signIn(page, '/sign-in');
      await page.goto('/administrative-areas/reports');
      await expect(page.getByRole('table', { name: 'Versions' })).toBeVisible();
      await expect(page.getByRole('note').filter({ hasText: 'This list shows 200 entries' })).toHaveCount(shown ? 1 : 0);
    });
  }
  test('French wording exists', async ({ page }) => {
    await stub(page, ['administrative-areas.read', 'administrative-areas.report.read'], handlers(200));
    await signIn(page, '/sign-in');
    await page.evaluate(() => localStorage.setItem('medisentria.lang', 'fr'));
    await page.goto('/administrative-areas/reports');
    await expect(page.getByRole('note').filter({ hasText: 'Cette liste affiche 200 entrées' })).toHaveCount(1);
  });
  test('a paged list shows Show more and no cut-off note at exactly one full page', async ({ page }) => {
    await stub(page, ['code-sets.read'], { '/api/v1/foundation/terminology/releases$': (r: Route) => r.fulfill({ json: Array.from({ length: 200 }, (_, i) => ({ ...release, releaseId: `00000000-0000-4000-8000-${String(i).padStart(12, '0')}`, version: `v${i}` })), headers: { 'X-Next-Cursor': '1_00000000-0000-4000-8000-000000000001' } }) });
    await signIn(page, '/sign-in');
    await page.goto('/code-sets');
    await expect(page.getByRole('table', { name: 'Releases' })).toBeVisible();
    await expect(page.getByRole('note').filter({ hasText: 'This list shows 200 entries' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Show more' })).toBeVisible();
  });
});

test.describe('facility, district and regional dashboards (stubbed API; scope is proven by the Java integration tests and the real-stack run)', () => {
  const NOW = '2026-12-14T10:00:00Z';
  const fig = (key: string, source: string, value: number | null, status: string, freshness = 'FRESH') => ({ key, value, status, source, freshness });
  const reporting = (over: number | null, st = 'OK', fresh = 'FRESH') => [fig('REPORTS_DUE', 'REPORTING', 1, 'OK', fresh), fig('REPORTS_OVERDUE', 'REPORTING', over, st, fresh), fig('FOLLOW_UPS_MINE', 'REPORTING', 1, 'OK', fresh)];
  const facilityView = {
    level: 'FACILITY', areaCode: null, areaName: null, areas: [], total: null, smallCellThreshold: 5, rowsCapped: false, facilityCount: 1, generatedAt: NOW,
    feeds: [{ source: 'SURVEILLANCE', lastReceived: null, freshness: 'NO_DATA' }, { source: 'REPORTING', lastReceived: '2026-12-13T10:00:00Z', freshness: 'FRESH' }],
    rows: [{ code: 'SYN-DASH-F1', name: 'SYN-DASH-F1', level: 'FACILITY', facilityRef: ID, district: 'Dashboard demo district one', region: 'Dashboard demo region one', facilities: 1, figures: [
      fig('SIGNALS_AWAITING', 'SURVEILLANCE', null, 'NO_DATA', 'NO_DATA'), fig('NOTIFICATIONS_AWAITING', 'SURVEILLANCE', null, 'NO_DATA', 'NO_DATA'), fig('NOTIFICATIONS_OVERDUE', 'SURVEILLANCE', null, 'NO_DATA', 'NO_DATA'),
      ...reporting(3),
      fig('STOCKOUTS', 'STOCK', null, 'NOT_PERMITTED', 'NOT_PERMITTED'), fig('STOCK_EXPIRY_RISK', 'STOCK', null, 'NOT_PERMITTED', 'NOT_PERMITTED'),
      fig('QUALITY_ISSUES_OPEN', 'QUALITY', 0, 'OK', 'FRESH'),
      fig('COLD_EXCURSIONS_OPEN', 'COLD_CHAIN', 2, 'OK', 'FRESH'), fig('COLD_QUARANTINES_OPEN', 'COLD_CHAIN', null, 'NO_DATA', 'NO_DATA'),
      fig('IMM_FIRST_DOSE_COVERAGE', 'IMMUNISATION', null, 'NO_DENOMINATOR', 'FRESH'), fig('IMM_DROPOUT', 'IMMUNISATION', 125, 'OK', 'FRESH')] }],
    tracerVaccine: 'PENTA', coverageYear: null,
  };
  const areaRows = (level: string) => [
    { code: 'A', name: 'Alpha', level, facilityRef: level === 'FACILITY' ? ID : null, district: 'Dashboard demo district one', region: 'Dashboard demo region one', facilities: 2, figures: [...reporting(null, 'SUPPRESSED'), fig('STOCKOUTS', 'STOCK', null, 'NO_DATA', 'NO_DATA')] },
    { code: 'B', name: 'Bravo', level, facilityRef: level === 'FACILITY' ? '22222222-2222-2222-2222-222222222222' : null, district: 'Dashboard demo district one', region: 'Dashboard demo region one', facilities: 3, figures: [...reporting(9), fig('STOCKOUTS', 'STOCK', null, 'NO_DATA', 'NO_DATA')] },
  ];
  const areaView = (level: string, areas: { code: string; name: string }[]) => ({
    level, areaCode: areas[0].code, areaName: areas[0].name, areas, smallCellThreshold: 5, rowsCapped: false, facilityCount: 5, generatedAt: NOW,
    feeds: [{ source: 'REPORTING', lastReceived: '2026-12-13T10:00:00Z', freshness: 'FRESH' }, { source: 'STOCK', lastReceived: null, freshness: 'NO_DATA' }],
    total: { code: areas[0].code, name: areas[0].name, level, facilityRef: null, district: null, region: null, facilities: 5, figures: [...reporting(null, 'LINKED'), fig('STOCKOUTS', 'STOCK', null, 'NO_DATA', 'NO_DATA')] },
    rows: areaRows(level === 'REGION' ? 'DISTRICT' : 'FACILITY'), tracerVaccine: null, coverageYear: null,
  });

  test('facility dashboard: own figures, no data and no access are words, never zero; overview links to it; no codes in URLs', async ({ page }) => {
    await stub(page, ['dashboard.facility.read'], { '/api/v1/dashboard/facility$': (r: Route) => r.fulfill({ json: facilityView }) });
    await signIn(page, '/sign-in');
    await page.goto('/overview');
    await expect(page.getByRole('heading', { name: 'Your dashboard' })).toBeVisible();
    await page.getByRole('link', { name: 'Open the facility dashboard' }).click();
    await expect(page).toHaveURL(/\/dashboard\/facility$/);
    await expect(page.getByRole('heading', { level: 1, name: 'Facility dashboard' })).toBeVisible();
    await expect(page.getByRole('navigation', { name: /breadcrumb/i }).getByText('Facility dashboard')).toBeVisible();
    const card = page.getByRole('article', { name: 'SYN-DASH-F1' });
    await expect(card.getByText('Dashboard demo district one · Dashboard demo region one')).toBeVisible();
    await expect(card.getByText('Reports overdue')).toBeVisible();
    await expect(card.getByText('3', { exact: true })).toBeVisible();
    await expect(card.getByText('No data', { exact: true }).first()).toBeVisible();
    await expect(card.getByText('You have no access to this source')).toHaveCount(1);
    await expect(card.getByText('No data received').first()).toBeVisible();
    await expect(card.getByText('0', { exact: true })).toHaveCount(1); // only the one real zero (quality items checked, none open)
    await expect(page.getByText('At least one source is silent or stale.')).toBeVisible();
    await expect(page.locator('a[href="/dashboard/facility"]').first()).toBeAttached(); // the sidebar entry (a closed drawer on small screens)
    expect(new URL(page.url()).pathname).not.toMatch(CODE);
  });

  test('facility dashboard: cold chain, no denominator and percentages are words and numbers, never a guessed zero', async ({ page }) => {
    await stub(page, ['dashboard.facility.read'], { '/api/v1/dashboard/facility$': (r: Route) => r.fulfill({ json: facilityView }) });
    await signIn(page, '/sign-in');
    await page.goto('/dashboard/facility');
    const card = page.getByRole('article', { name: 'SYN-DASH-F1' });
    const value = (label: string) => card.locator('dt', { hasText: label }).locator('xpath=following-sibling::dd[1]');
    await expect(value('Cold chain excursions open')).toHaveText('2');
    await expect(value('Lots in quarantine or awaiting a decision')).toHaveText('No data');
    await expect(value('First-dose coverage')).toHaveText('No approved denominator');
    await expect(value('Dropout between first and last dose')).toHaveText('12.5 %');
    await expect(page.getByText(/coverage and dropout use PENTA/)).toBeVisible();
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(card.locator('dt', { hasText: 'Couverture de la première dose' }).locator('xpath=following-sibling::dd[1]')).toHaveText('Pas de dénominateur approuvé');
    await expect(page.getByText('Chaîne du froid').first()).toBeVisible();
  });

  test('district dashboard: withheld counts withhold the total; the other area dashboards stay hidden', async ({ page }) => {
    await stub(page, ['dashboard.district.read'], { '/api/v1/dashboard/district$': (r: Route) => r.fulfill({ json: areaView('DISTRICT', [{ code: 'D1', name: 'Dashboard demo district one' }]) }) });
    await signIn(page, '/sign-in');
    await page.goto('/dashboard/district');
    await expect(page.getByRole('heading', { level: 1, name: 'District dashboard' })).toBeVisible();
    await expect(page.getByText(/Counts above zero and below 5 are withheld/)).toBeVisible();
    await expect(page.getByRole('article', { name: 'Alpha' }).getByText('Withheld (small count)')).toBeVisible();
    await expect(page.getByRole('article', { name: 'Bravo' }).getByText('9', { exact: true })).toBeVisible();
    await expect(page.getByRole('article', { name: 'Dashboard demo district one' }).getByText('Withheld (protects a small count)')).toBeVisible();
    await expect(page.getByLabel('Area')).toHaveCount(0); // one granted area: nothing to choose
    await expect(page.getByRole('link', { name: 'Regional dashboard' })).toHaveCount(0);
    await page.goto('/dashboard/region');
    await expect(page.getByRole('heading', { level: 1, name: 'Regional dashboard' })).toHaveCount(0);
    await expect(page.getByRole('heading', { level: 1 })).toContainText(/not allowed|not permitted|access/i);
  });

  test('regional dashboard: choose among granted areas; French labels', async ({ page }) => {
    const seen: string[] = [];
    await stub(page, ['dashboard.region.read'], { '/api/v1/dashboard/region': (r: Route) => { seen.push(r.request().url()); return r.fulfill({ json: areaView('REGION', [{ code: 'R1', name: 'Region one' }, { code: 'R2', name: 'Region two' }]) }); } });
    await signIn(page, '/sign-in');
    await page.goto('/dashboard/region');
    await expect(page.getByRole('heading', { level: 1, name: 'Regional dashboard' })).toBeVisible();
    await page.getByLabel('Area').selectOption('R2');
    await expect.poll(() => seen.some((u) => u.includes('area=R2'))).toBe(true);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(page.getByRole('heading', { level: 1, name: 'Tableau de bord de la région' })).toBeVisible();
    await expect(page.getByText('Masqué (protège un petit effectif)').first()).toBeVisible();
    await expect(page.getByText('Aucune donnée', { exact: true }).first()).toBeVisible();
    await expect(page.getByText('Toute la région')).toBeVisible();
  });

  for (const [w, h] of [[360, 800], [390, 844], [768, 1024], [1024, 768], [1280, 800], [1440, 900]] as const) {
    test(`layout at ${w}px: no sideways scroll, nothing under 14px, no cards overlapping`, async ({ page }) => {
      await page.setViewportSize({ width: w, height: h });
      await stub(page, ['dashboard.district.read', 'dashboard.facility.read'], {
        '/api/v1/dashboard/district$': (r: Route) => r.fulfill({ json: areaView('DISTRICT', [{ code: 'D1', name: 'Dashboard demo district one' }, { code: 'D2', name: 'Dashboard demo district two' }]) }),
        '/api/v1/dashboard/facility$': (r: Route) => r.fulfill({ json: facilityView }),
      });
      await signIn(page, '/sign-in');
      for (const path of ['/dashboard/district', '/dashboard/facility']) {
        await page.goto(path);
        await expect(page.locator('.dash-card').first()).toBeVisible();
        const problems = await page.evaluate(() => {
          const out: string[] = [];
          if (document.documentElement.scrollWidth > window.innerWidth + 1) out.push(`page scrolls sideways ${document.documentElement.scrollWidth} > ${window.innerWidth}`);
          for (const e of Array.from(document.querySelectorAll('.main *'))) {
            const r = e.getBoundingClientRect(); const cs = getComputedStyle(e);
            if (r.width === 0 || r.height === 0 || cs.display === 'none' || cs.visibility === 'hidden') continue;
            const own = Array.from(e.childNodes).some((n) => n.nodeType === 3 && (n.textContent ?? '').trim());
            if (own && parseFloat(cs.fontSize) < 14) out.push(`small text ${cs.fontSize}: ${(e.textContent ?? '').trim().slice(0, 30)}`);
            if (e.closest('.dash-card') && r.right > window.innerWidth + 1) out.push(`card content wider than screen: ${(e.textContent ?? '').trim().slice(0, 30)}`);
          }
          const cards = Array.from(document.querySelectorAll('.dash-card')).map((c) => c.getBoundingClientRect());
          for (let i = 0; i < cards.length; i++) for (let j = i + 1; j < cards.length; j++) {
            const a = cards[i], b = cards[j];
            if (Math.min(a.right, b.right) - Math.max(a.left, b.left) > 1 && Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top) > 1) out.push(`cards overlap ${i}/${j}`);
          }
          return out;
        });
        expect(problems, path).toEqual([]);
      }
    });
  }
});
