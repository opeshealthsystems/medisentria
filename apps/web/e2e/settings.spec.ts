import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { jwt } from './myWorkStub';

// The settings screen (/administration/settings). Stubbed synthetic API: proves rendering and wiring, NOT authorisation (the Java tests prove the server's rules).
const SELF = 'approver.synthetic';
const change = (proposedBy: string) => ({ proposalId: '11111111-1111-1111-1111-111111111111', key: 'disclosure.small-count-threshold', value: '8', previousValue: 5, reason: 'Synthetic reason', proposedBy, proposedAt: '2026-01-02T10:00:00Z', state: 'PENDING', decidedBy: null, decisionReason: null, decidedAt: null });
const catalogue = (proposedBy: string) => ({
  deployment: { stepUpSeconds: 900, supportAccessMinutes: 480 },
  settings: [{ key: 'disclosure.small-count-threshold', group: 'DISCLOSURE', unit: 'COUNT', value: 5, source: 'DEFAULT', defaultValue: 5, floor: 5, ceiling: 20, raiseOnly: true,
    nameEn: 'Small-count hiding threshold', nameFr: 'Seuil de masquage des petits effectifs', descriptionEn: 'Small counts are hidden.', descriptionFr: 'Les petits effectifs sont masqués.', pending: [change(proposedBy)] }],
});

async function open(page: Page, caps: string[], o: { lang?: string; width?: number; proposedBy?: string } = {}) {
  const posts: { path: string; body: unknown }[] = [];
  await page.setViewportSize({ width: o.width ?? 1440, height: 900 });
  await page.addInitScript(([token, lang]) => { sessionStorage.setItem('medisentria.token', token as string); localStorage.setItem('medisentria.lang', lang as string); }, [jwt(SELF), o.lang ?? 'en']);
  await page.route((u) => u.pathname.startsWith('/api/'), (route) => {
    const path = new URL(route.request().url()).pathname;
    if (route.request().method() === 'POST') { posts.push({ path, body: route.request().postDataJSON() }); return route.fulfill({ json: change('maker.one') }); }
    if (path.endsWith('/access/me')) return route.fulfill({ json: { subject: SELF, roles: [], capabilities: caps } });
    if (path.endsWith('/settings')) return route.fulfill({ json: catalogue(o.proposedBy ?? 'maker.one') });
    return route.fulfill({ json: [] });
  });
  await page.goto('/administration/settings');
  await page.getByRole('heading', { level: 1 }).waitFor();
  return posts;
}
const ALL = ['administration.settings.read', 'administration.settings.propose', 'administration.settings.decide'];

test('a second person proposes and approves through the server', async ({ page }) => {
  const posts = await open(page, ALL);
  const card = page.getByRole('region', { name: 'Small-count hiding threshold' });
  await expect(card.getByText('Waiting for approval: change from 5 to 8, proposed by Maker One.')).toBeVisible();
  await expect(card.getByRole('button', { name: 'Approve', exact: true })).toBeDisabled();
  await card.getByLabel('Reason for your decision').fill('Agreed');
  await card.getByRole('button', { name: 'Approve', exact: true }).click();
  await expect.poll(() => posts.length).toBe(1);
  expect(posts[0].path).toContain('/proposals/11111111-1111-1111-1111-111111111111/decision');
  expect(posts[0].body).toEqual({ decision: 'APPROVE', reason: 'Agreed' });
  await expect(card.getByLabel('New value')).toBeHidden(); // the change form opens on request
  await card.getByText('Change this value').click();
  await card.getByLabel('New value').fill('9');
  await card.getByLabel('Reason', { exact: true }).fill('Synthetic');
  await card.getByRole('button', { name: 'Propose change' }).click();
  await expect.poll(() => posts.length).toBe(2);
  expect(posts[1].body).toMatchObject({ key: 'disclosure.small-count-threshold', value: 9, reason: 'Synthetic' });
});

test('your own proposal has no decision buttons', async ({ page }) => {
  await open(page, ALL, { proposedBy: SELF });
  await expect(page.getByText('You proposed this change, so someone else must decide it.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
});

test('capability-gated: read only shows no form, and no capability means no page or menu entry', async ({ page }) => {
  await open(page, ['administration.settings.read']);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Settings');
  await expect(page.getByRole('button', { name: 'Propose change' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
});

test('no capability: the page is not offered', async ({ page }) => {
  await open(page, ['facilities.read']);
  await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('Settings');
  await expect(page.getByRole('link', { name: 'Settings' })).toHaveCount(0);
});

for (const [lang, width] of [['en', 360], ['fr', 390], ['en', 1440], ['fr', 1440]] as const) {
  test(`axe, no overflow, targets >= 44px, text >= 14px (${lang} ${width})`, async ({ page }) => {
    await open(page, ALL, { lang, width });
    await page.locator('main summary').first().click();
    await expect(page.locator('main input[type=number]')).toBeVisible();
    const r = await new AxeBuilder({ page }).analyze();
    expect(r.violations.map((v) => v.id)).toEqual([]);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    for (const b of await page.locator('main button, main input').all()) { const bb = await b.boundingBox(); if (bb) expect(bb.height).toBeGreaterThanOrEqual(43.5); }
    expect(await page.evaluate(() => [...document.querySelectorAll('main *')].filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).length)).toBe(0);
  });
}
