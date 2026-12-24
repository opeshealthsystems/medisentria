import { expect, test } from '@playwright/test';
import { RUN, approvedRule, asUser, closeAll, failures, field, openForms, path, press } from './journey';

// The role home pages and national overview on the real stack. They run last so the other journeys have given them something to show,
// and each also holds on its own: every page must load from the real server without a failed call.
test.describe.configure({ timeout: 150_000 });
test.afterEach(async ({ browser }, info) => { await closeAll(browser, info.status !== info.expectedStatus); });

for (const [home, user, heading] of [
  ['/my-work', 'officer.synthetic', null],
  ['/my-admin', 'admin.synthetic', 'Administrator'],
  ['/my-audit', 'auditor.synthetic', 'Auditor'],
  ['/my-clinic', 'midwife.synthetic', 'Clinician'],
  ['/my-records', 'registrar.synthetic', 'Records'],
  ['/national-overview', 'regiondash.synthetic', 'National overview'],
] as const) {
  test(`${home} shows real figures with no failed call`, async ({ browser }) => {
    const page = await asUser(browser, user, home);
    await expect(heading ? page.getByRole('heading', { level: 1, name: heading }) : page.locator('.mw-head')).toBeVisible();
    await page.waitForLoadState('networkidle');
    // A midwife holds maternal health only: the home says so for the other sections rather than showing zero.
    if (home === '/my-clinic') await expect(page.getByRole('link', { name: 'Open maternal health' })).toBeVisible();
    else await expect(page.getByText('Your grants do not include this section.')).toHaveCount(0);
    await expect(page.locator('.notice.error')).toHaveCount(0);
    expect(failures.get(page)).toEqual([]);
  });
}

test('my approvals: a pending request is listed as the requester’s own, and another person opens their queue', async ({ browser }) => {
  const person = `approval-${RUN}.synthetic`;
  const requester = await asUser(browser, 'admin.synthetic', '/team-access');
  await openForms(requester);
  await requester.getByLabel('Person (account ID)').fill(person);
  await requester.getByLabel('Starts').fill(new Date(Date.now() - 864e5).toISOString().slice(0, 16));
  await requester.getByLabel('Ends').fill(new Date(Date.now() + 864e5 * 20).toISOString().slice(0, 16));
  await press(requester, 'Request access');
  await expect(requester.getByText(person)).toBeVisible();
  await requester.goto('/my-approvals');
  await expect(requester.getByRole('region', { name: /your own/i }).getByText(person)).toBeVisible();
  const reviewer = await asUser(browser, 'reviewer.synthetic', '/my-approvals');
  await expect(reviewer.getByRole('heading', { level: 1, name: 'My approvals' })).toBeVisible();
  await reviewer.waitForLoadState('networkidle');
  expect(failures.get(reviewer)).toEqual([]);
});
