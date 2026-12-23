import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { jwt } from './myWorkStub';

// The staff side of the citizen app: health advice and text messages. Stubbed synthetic API; the Java tests prove the server's rules.
const NS = 'community.citizen-requests', SELF = 'reviewer.synthetic', A = '11111111-1111-4111-8111-111111111111', B = '22222222-2222-4222-8222-222222222222', C = '33333333-3333-4333-8333-333333333333', F = '44444444-4444-4444-8444-444444444444';
const text = (textId: string, state: string, version: number, proposedBy: string, specimen = false) => ({ textId, kind: 'DISEASE', code: 'A00', version, nameEn: 'Cholera', nameFr: 'Choléra', tipsEn: ['Drink treated water', 'Wash your hands'], tipsFr: ['Buvez de l’eau traitée', 'Lavez-vous les mains'], specimen, proposedBy, proposedAt: '2026-12-01T10:00:00Z', state });
async function open(page: Page, caps: string[], { lang = 'en', width = 1440, available = true } = {}) {
  const posts: { path: string; body: Record<string, unknown> }[] = [];
  await page.setViewportSize({ width, height: 900 });
  await page.addInitScript(([t, l]) => { sessionStorage.setItem('medisentria.token', t); localStorage.setItem('medisentria.lang', l); }, [jwt(SELF), lang]);
  await page.route((u) => u.pathname.startsWith('/api/'), (r) => {
    const path = new URL(r.request().url()).pathname, texts = { available, sent: 12, waiting: 3, failures: [{ textId: F, at: '2026-12-20T10:00:00Z', reason: 'REFUSED_BY_PROVIDER', httpStatus: 400 }] };
    if (r.request().method() === 'POST') posts.push({ path, body: r.request().postDataJSON() });
    if (path.endsWith('/access/me')) return r.fulfill({ json: { subject: SELF, roles: [], capabilities: caps.map((c) => `${NS}.${c}`) } });
    if (path.includes('/citizen-requests/advice')) return r.fulfill({ json: [text(A, 'PROPOSED', 3, 'epi.synthetic'), text(B, 'PROPOSED', 4, SELF), text(C, 'IN_FORCE', 2, 'epi.synthetic', true)] });
    if (path.includes('/citizen-requests/texts')) return r.fulfill({ json: texts });
    return r.fulfill({ json: [] });
  });
  await page.goto('/community/citizen-requests'); await page.getByRole('heading', { level: 1 }).waitFor();
  return posts;
}
const ALL = ['read', 'notices.propose', 'notices.decide'];

test('a second person approves advice, never their own, and a version in force can be withdrawn', async ({ page }) => {
  const posts = await open(page, ALL), table = page.getByRole('table', { name: 'Texts and their versions' });
  const approve = table.getByRole('button', { name: 'Approve' }); await expect(approve).toHaveCount(1); await expect(approve).toBeDisabled();
  await expect(table.getByText('Specimen, invented for the demonstration')).toBeVisible();
  await page.getByLabel('Approval reference for health advice').fill('approval:1'); await approve.click();
  await expect.poll(() => posts.length).toBe(1); expect(posts[0]).toMatchObject({ path: expect.stringContaining(`/advice/${A}/decision`), body: { state: 'APPROVED', approvalRef: 'approval:1' } });
  await table.getByRole('button', { name: 'Withdraw' }).click(); await expect.poll(() => posts.length).toBe(2); expect(posts[1].path).toContain(C);
});
test('a new version starts from the present text and both languages need the same number of lines', async ({ page }) => {
  const posts = await open(page, ['notices.propose']); await expect(page.getByRole('button', { name: 'Approve' })).toHaveCount(0);
  await page.getByRole('table', { name: 'Texts and their versions' }).getByRole('button', { name: 'Change' }).last().click();
  await expect(page.getByLabel('Name in French')).toHaveValue('Choléra'); await page.getByLabel('Advice in English').fill('Drink treated water\n\nWash your hands\nGo to a hospital');
  await expect(page.getByText('Write the same number of lines in both languages.')).toBeVisible(); await expect(page.getByRole('button', { name: 'Propose text' })).toBeDisabled();
  await page.getByLabel('Advice in French').fill('Un\nDeux\nTrois'); await page.getByRole('button', { name: 'Propose text' }).click();
  await expect.poll(() => posts.length).toBe(1); expect(posts[0].body).toMatchObject({ kind: 'DISEASE', code: 'A00', tipsEn: ['Drink treated water', 'Wash your hands', 'Go to a hospital'], tipsFr: ['Un', 'Deux', 'Trois'] });
  await page.getByLabel('Kind').selectOption('VACCINE'); await expect(page.getByLabel('Advice in English')).toHaveCount(0);
});
test('text messages: counts, a plain reason, and trying again; off says so', async ({ page }) => {
  const posts = await open(page, ALL); await expect(page.getByText('Sent in the last 30 days: 12. Waiting: 3.')).toBeVisible(); await expect(page.getByText('the provider refused the message (400)', { exact: false })).toBeVisible();
  await page.getByRole('button', { name: 'Try again' }).click(); await expect.poll(() => posts.length).toBe(1); expect(posts[0].path).toContain(`/texts/${F}/retry`);
  await page.unrouteAll(); await open(page, ALL, { available: false }); await expect(page.getByText('Text messages are switched off in this installation.')).toBeVisible(); await expect(page.getByRole('button', { name: 'Try again' })).toHaveCount(0);
});
for (const [lang, width] of [['fr', 390], ['en', 1440]] as const) test(`citizen requests with advice and text messages: accessible and no sideways scrolling, ${lang} at ${width}`, async ({ page }) => {
  await open(page, ALL, { lang, width }); await expect(page.getByText(lang === 'fr' ? 'Conseils de santé et noms montrés aux citoyens' : 'Health advice and names shown to citizens').first()).toBeVisible();
  expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => `${v.id} ${v.nodes.slice(0, 2).map((n) => n.target)}`)).toEqual([]);
  expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(0);
});
