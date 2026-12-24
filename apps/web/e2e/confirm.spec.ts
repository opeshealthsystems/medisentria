import { openForms } from './forms';
import { expect, test, type Page, type Route } from '@playwright/test';

// Every destructive action asks first. Cancelling ("Keep as is" or Escape) sends nothing, leaves the record as it was and
// returns focus to the button that opened the prompt; only "Confirm" sends the request. Stubbed API: wiring evidence only.
const ID = '11111111-1111-1111-1111-111111111111';
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;

async function boot(page: Page, caps: string[], handlers: Record<string, (r: Route) => unknown>, posts: { url: string; body: unknown }[]) {
  await page.route(() => true, (r) => {
    const req = r.request();
    if (req.resourceType() !== 'fetch' && req.resourceType() !== 'xhr') return r.fallback();
    const path = new URL(req.url()).pathname + new URL(req.url()).search;
    if (/\/access\/me$/.test(path)) return r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } });
    if (req.method() === 'POST') posts.push({ url: path, body: req.postDataJSON() });
    for (const [re, h] of Object.entries(handlers)) if (new RegExp(re).test(path)) return h(r);
    return r.fulfill({ json: [] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}

/** Proves cancel (button and Escape) changes nothing and refocuses the opener, then that Confirm sends exactly one request. */
async function confirmFlow(page: Page, action: string, posts: { url: string; body: unknown }[], unchanged: () => Promise<void>) {
  const opener = page.getByRole('button', { name: action, exact: true });
  await opener.click();
  await expect(page.getByRole('alert').filter({ hasText: `Please confirm: ${action}.` })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Confirm', exact: true })).toBeFocused();
  await page.getByRole('button', { name: 'Keep as is' }).click();
  await expect(opener).toBeFocused();
  expect(posts).toHaveLength(0);
  await unchanged();
  await opener.click();
  await page.keyboard.press('Escape');
  await expect(opener).toBeFocused();
  await expect(page.getByRole('button', { name: 'Confirm', exact: true })).toHaveCount(0);
  expect(posts).toHaveLength(0);
  await unchanged();
  await opener.click();
  await page.getByRole('button', { name: 'Confirm', exact: true }).click();
  await expect.poll(() => posts.length).toBe(1);
}

const ten = {
  requestId: ID, organisationRef: 'org:stub-district', registrationRef: 'reg:stub-1', tenantId: '44444444-4444-4444-8444-444444444441', controllerRef: 'controller:stub', requestedEntitlements: ['reporting'],
  productEntitlements: ['reporting'], status: 'ACTIVE', requestedBy: 'registrar.synthetic', verifiedBy: 'reviewer.synthetic', approvedBy: 'admin.synthetic', continuityRef: null,
  timeline: [{ state: 'ACTIVE', evidenceRef: 'approval:stub', secondaryRef: null, reasonCode: null, approvedEntitlements: ['reporting'], actor: 'admin.synthetic', at: '2026-12-09T10:00:00Z' }], createdAt: '2026-12-08T10:00:00Z',
};
const orgCaps = ['administration.organisations.read', 'administration.organisations.administer'];

test.describe('confirmation before destructive actions', () => {
  test('organisation suspend asks first and cancelling keeps it active', async ({ page }) => {
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, orgCaps, { '/administration/organisations/tenancies/[0-9a-f-]{36}$': (r) => r.fulfill({ json: ten }), '/suspend$': (r) => r.fulfill({ json: { ...ten, status: 'SUSPENDED' } }) }, posts);
    await page.goto(`/administration/organisations/records/${ID}`);
    await page.getByLabel('Reason code').fill('billing_dispute');
    await confirmFlow(page, 'Suspend', posts, async () => { await expect(page.getByLabel('Reason code')).toHaveValue('billing_dispute'); await expect(page.getByRole('heading', { name: /Suspend/ }).first()).toBeVisible(); });
    expect(posts[0]).toMatchObject({ url: expect.stringMatching(/\/suspend$/), body: { reasonCode: 'billing_dispute' } });
  });

  test('organisation offboard asks first; the browser still validates required fields before asking', async ({ page }) => {
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, orgCaps, { '/administration/organisations/tenancies/[0-9a-f-]{36}$': (r) => r.fulfill({ json: ten }), '/offboard$': (r) => r.fulfill({ json: { ...ten, status: 'OFFBOARDED' } }) }, posts);
    await page.goto(`/administration/organisations/records/${ID}`);
    await page.getByRole('button', { name: 'Offboard', exact: true }).click();
    await expect(page.getByRole('button', { name: 'Confirm', exact: true })).toHaveCount(0);
    await page.getByLabel('Export reference').fill('export:stub-1');
    await page.getByLabel('Revocation reference').fill('revocation:stub-1');
    await confirmFlow(page, 'Offboard', posts, async () => { await expect(page.getByLabel('Export reference')).toHaveValue('export:stub-1'); });
    expect(posts[0]).toMatchObject({ url: expect.stringMatching(/\/offboard$/) });
  });

  test('a field cleared while the prompt is open is still validated: Confirm sends nothing', async ({ page }) => {
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, orgCaps, { '/administration/organisations/tenancies/[0-9a-f-]{36}$': (r) => r.fulfill({ json: ten }) }, posts);
    await page.goto(`/administration/organisations/records/${ID}`);
    await page.getByLabel('Export reference').fill('export:stub-1');
    await page.getByLabel('Revocation reference').fill('revocation:stub-1');
    await page.getByRole('button', { name: 'Offboard', exact: true }).click();
    await page.getByLabel('Export reference').fill('');
    await page.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(page.getByLabel('Export reference')).toBeFocused();
    expect(await page.getByLabel('Export reference').evaluate((e) => (e as HTMLInputElement).validity.valueMissing)).toBe(true);
    await page.waitForTimeout(300);
    expect(posts).toHaveLength(0);
  });

  test('support access revoke asks first', async ({ page }) => {
    const sc = {
      caseId: ID, ticketRef: 'ticket:stub-1', summary: 'Synthetic case', attachmentRef: null, redactionRef: null, openedCategory: 'PERFORMANCE', openedSeverity: 'HIGH',
      category: 'PERFORMANCE', severity: 'HIGH', routeRef: 'queue:stub', responsePlanRef: null, status: 'CLASSIFIED', accessStatus: 'REQUESTED', accessScopeRef: 'facility:stub/dashboard',
      accessExpiresAt: null, accessRequestedBy: 'agent.synthetic', accessApprovedBy: null, closureRef: null, openedBy: 'admin.synthetic', createdAt: '2026-12-08T10:00:00Z', timeline: [],
    };
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, ['support.incidents.read', 'support.incidents.access.revoke'], { '/support/incidents/cases/[0-9a-f-]{36}$': (r) => r.fulfill({ json: sc }), '/access/revoke$': (r) => r.fulfill({ json: { ...sc, accessStatus: 'REVOKED' } }) }, posts);
    await page.goto(`/support/incidents/records/${ID}`);
    await page.getByRole('textbox', { name: 'Reason code' }).last().fill('no_longer_needed');
    await confirmFlow(page, 'Revoke access', posts, async () => { await expect(page.getByText('Revoke access').first()).toBeVisible(); });
    expect(posts[0]).toMatchObject({ url: expect.stringMatching(/\/access\/revoke$/), body: { reasonCode: 'no_longer_needed' } });
  });

  test('team access reject asks first', async ({ page }) => {
    const grant = { grantId: ID, subject: 'new.user', role: 'auditor', resourceScope: 'tenant', purpose: 'audit_review', validFrom: '2026-01-01T00:00:00Z', validTo: '2026-02-01T00:00:00Z', requestedBy: 'requester', state: 'REQUESTED' };
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, ['team-access.read', 'team-access.decide'], { '/access/grants$': (r) => r.fulfill({ json: [grant] }), '/access/grants/[0-9a-f-]{36}$': (r) => r.fulfill({ json: { grant, requestedAt: '2026-01-01T09:00:00Z', decisions: [] } }), '/decision$': (r) => r.fulfill({ json: { ...grant, state: 'REJECTED' } }) }, posts);
    await page.goto(`/team-access/records/${ID}`);
    await page.getByLabel('Approval reference').fill('approval:reject-1');
    await confirmFlow(page, 'Reject', posts, async () => { await expect(page.getByRole('button', { name: 'Approve' })).toBeVisible(); });
    expect(posts[0].body).toMatchObject({ decision: 'REJECT', approvalRef: 'approval:reject-1' });
  });

  test('account security: ending a session, device or account asks first', async ({ page }) => {
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, ['account-security.read', 'account-security.contain'], { '/identity/report': (r) => r.fulfill({ json: { revocationsAndSuspensions: [], deniedByReason: {}, registeredSessions: 0 } }), '/identity/revocations$': (r) => r.fulfill({ json: {} }) }, posts);
    await page.goto('/account-security');
    await openForms(page);
    for (const kind of ['SESSION', 'DEVICE', 'SUBJECT']) {
      posts.length = 0;
      await page.getByLabel('What to end').selectOption(kind);
      await page.getByRole('textbox', { name: 'Identifier', exact: true }).fill(`target-${kind.toLowerCase()}`);
      await confirmFlow(page, 'End a session or device', posts, async () => { await expect(page.getByRole('textbox', { name: 'Identifier', exact: true })).toHaveValue(`target-${kind.toLowerCase()}`); });
      expect(posts[0]).toMatchObject({ url: '/api/v1/foundation/identity/revocations', body: { kind, target: `target-${kind.toLowerCase()}` } });
    }
    posts.length = 0;
    await page.getByLabel('Person (account ID)').fill('user-7');
    await confirmFlow(page, 'Suspend account', posts, async () => { await expect(page.getByLabel('Person (account ID)')).toHaveValue('user-7'); });
    expect(posts[0]).toMatchObject({ url: '/api/v1/foundation/identity/suspensions', body: { subject: 'user-7', suspended: true } });
  });

  test('code-set rollback asks first', async ({ page }) => {
    const release = { releaseId: ID, systemUri: 'http://loinc.org', version: '2.77', edition: 'STANDARD', status: 'ACTIVE', conceptCount: 2, mappingCount: 0, sourceLicence: 'synthetic', contentSha256: 'a'.repeat(64) };
    const posts: { url: string; body: unknown }[] = [];
    await boot(page, ['code-sets.read', 'code-sets.publish'], { '/terminology/releases$': (r) => r.fulfill({ json: [release] }), '/terminology/releases/[0-9a-f-]{36}$': (r) => r.fulfill({ json: release }), '/impact$': (r) => r.fulfill({ json: { added: [], removed: [], displayChanged: [], unmappedCodes: [] } }), '/terminology/rollbacks$': (r) => r.fulfill({ json: release }) }, posts);
    await page.goto(`/code-sets/records/${ID}`);
    await page.getByLabel('Approval reference').fill('approval:rollback-1');
    await confirmFlow(page, 'Roll back', posts, async () => { await expect(page.getByLabel('Approval reference')).toHaveValue('approval:rollback-1'); });
    expect(posts[0]).toMatchObject({ url: expect.stringMatching(/\/terminology\/rollbacks$/), body: { systemUri: 'http://loinc.org', approvalRef: 'approval:rollback-1' } });
  });
});
