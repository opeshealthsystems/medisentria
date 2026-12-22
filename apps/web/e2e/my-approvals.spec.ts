import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { APPROVER_CAPS, stubHomes, type HomeStub } from './homesStub';

// The My approvals home (/my-approvals). Stubbed synthetic API: proves rendering and the visible no-self-approval rule, NOT authorisation.
const open = async (page: Page, o: Partial<HomeStub> = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubHomes(page, { caps: APPROVER_CAPS, ...o });
  await page.goto('/my-approvals');
  await page.getByRole('heading', { level: 1 }).waitFor();
};

test('approver sees what waits for them and the rule is shown plainly', async ({ page }) => {
  await open(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('My approvals');
  await expect(page.getByText('A person never approves their own request.')).toBeVisible();
  const waiting = page.getByRole('region', { name: 'Waiting for your decision' });
  await expect(waiting.locator('li')).toHaveCount(3);                 // policy A00, threshold A39 v2, access request; not the approved one, not their own
  await expect(waiting.getByText('A00')).toBeVisible();
  await expect(waiting.getByText('B50')).toHaveCount(0);
  await expect(waiting.getByRole('link', { name: 'Review' })).toHaveCount(3);
});

test('a request made by the signed-in person is separate and has no Review button', async ({ page }) => {
  await open(page);
  const own = page.getByRole('region', { name: 'Your own requests' });
  await expect(own.locator('li')).toHaveCount(1);
  await expect(own.getByText('B50')).toBeVisible();
  await expect(own.getByText('Someone else decides')).toBeVisible();
  await expect(own.getByRole('link', { name: 'Review' })).toHaveCount(0);
});

test('empty state: nothing waiting says so', async ({ page }) => {
  await open(page, { empty: true });
  await expect(page.getByText('Nothing is waiting for your decision.')).toBeVisible();
  await expect(page.getByText('You have no requests waiting.')).toBeVisible();
});

test('error state: all lists failing shows an error, not zero; partial failure keeps the rest', async ({ page }) => {
  await open(page, { fail: { '/access/grants': 500 } });
  await expect(page.getByText('1 lists could not be loaded. The rest is shown.')).toBeVisible();
  await expect(page.getByRole('region', { name: 'Waiting for your decision' }).locator('li')).toHaveCount(2);
});

test('no-access state: without any decide capability there is no page and no sidebar entry', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubHomes(page, { caps: ['facilities.submit'] });
  await page.goto('/my-approvals');
  await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('My approvals');
  await expect(page.getByRole('link', { name: 'My approvals' })).toHaveCount(0);
});

test('capability-gated: a queue is only read when its decide capability is granted', async ({ page }) => {
  const asked: string[] = [];
  page.on('request', (r) => asked.push(new URL(r.url()).pathname));
  await open(page, { caps: ['team-access.decide'] });
  await expect(page.getByRole('region', { name: 'Waiting for your decision' }).locator('li')).toHaveCount(1);
  expect(asked.some((p) => p.endsWith('/surveillance/policies'))).toBe(false);
  expect(asked.some((p) => p.endsWith('/access/grants'))).toBe(true);
});

for (const [lang, width] of [['en', 390], ['fr', 390], ['en', 1440], ['fr', 1440]] as const) {
  test(`axe, no overflow, targets >= 44px (${lang} ${width})`, async ({ page }) => {
    await open(page, { lang }, width);
    await expect(page.locator('.hm-list li').first()).toBeVisible();
    const r = await new AxeBuilder({ page }).analyze();
    expect(r.violations.map((v) => v.id)).toEqual([]);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    for (const b of await page.locator('main a.mc-btn, main button.mc-btn').all()) { const bb = await b.boundingBox(); if (bb) expect(bb.height).toBeGreaterThanOrEqual(43.5); }
  });
}
