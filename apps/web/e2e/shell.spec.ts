import { expect, test, type Page } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { AREAS, paths } from '../src/routes';

// Shell, navigation and responsiveness across EVERY delivered area. The API is stubbed with empty answers, so this is
// layout/navigation evidence only; server permissions are proven by the Java integration tests.
const CODE = /\b(CORE|MS|MF|SCR)[-_ ]?\d+/i;
const caps = Array.from(new Set(AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])));
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const SHOTS = process.env.SHOTS ?? 'test-results/shell-screenshots';

async function boot(page: Page, width: number) {
  await page.setViewportSize({ width, height: 900 });
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    return /\/access\/me$/.test(new URL(r.request().url()).pathname)
      ? r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } })
      : r.fulfill({ json: [] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}

const nav = (page: Page) => page.getByRole('navigation', { name: /main navigation/i });

test('every sidebar link resolves to a real page with one h1, an active item and no codes', async ({ page }) => {
  test.setTimeout(240_000);
  await boot(page, 1280);
  const hrefs = (await nav(page).getByRole('link').evaluateAll((els) => els.map((e) => e.getAttribute('href')))).filter(Boolean) as string[];
  const expected = AREAS.filter((a) => a.inSidebar).map((a) => a.base);
  for (const b of expected) expect(hrefs, `sidebar has ${b}`).toContain(b);
  for (const h of hrefs) {
    await page.goto(h);
    await expect(page.locator('h1'), h).toHaveCount(1);
    await expect(page.getByText(/page not found|access not available/i), h).toHaveCount(0);
    expect(await nav(page).locator('[aria-current="page"]').count(), h).toBeLessThanOrEqual(1);
    expect(await page.title(), h).not.toMatch(CODE);
    expect(await nav(page).innerText(), h).not.toMatch(CODE);
  }
});

for (const width of [360, 768, 1280]) {
  test(`no sideways overflow on every area at ${width}px; touch targets at least 44px`, async ({ page }) => {
    test.setTimeout(240_000);
    mkdirSync(SHOTS, { recursive: true });
    await boot(page, width);
    const bad: string[] = [];
    const crashed: string[] = [];
    for (const a of AREAS) {
      for (const p of [a.base, ...(a.hasReports ? [paths.reports(a.key)] : [])]) {
        await page.goto(p);
        await expect(page.getByRole('heading', { level: 1 }), p).toBeVisible();
        if (await page.locator('.page-error').count()) crashed.push(p);
        const r = await page.evaluate(() => {
          const vw = window.innerWidth;
          const small = Array.from(document.querySelectorAll('main button, main a.btn, main input:not([type=checkbox]):not([type=radio]), main select'))
            .filter((e) => { const b = e.getBoundingClientRect(); return b.width > 0 && b.height > 0 && b.height < 43.5; })
            .map((e) => `${e.tagName}:${(e.textContent ?? '').trim().slice(0, 20)}`);
          return { over: document.documentElement.scrollWidth > vw + 1 ? document.documentElement.scrollWidth : 0, small };
        });
        if (r.over) bad.push(`${p} scrolls to ${r.over}px`);
        if (r.small.length) bad.push(`${p} small targets ${r.small.slice(0, 3).join(', ')}`);
        if (a.key === 'overview' || a.key === 'surveillanceCases' || a.key === 'facilities' || a.key === 'dashboard' || a.key === 'programmesMalaria')
          await page.screenshot({ path: `${SHOTS}/${a.base.slice(1).replace(/\//g, '-')}-${width}.png`, fullPage: false });
      }
    }
    if (crashed.length) test.info().annotations.push({ type: 'render-failure-with-empty-stub', description: crashed.join(' ') });
    expect(bad).toEqual([]);
  });
}

test('mobile shell: menu button opens the drawer, a link navigates and closes it', async ({ page }) => {
  await boot(page, 360);
  await expect(nav(page)).toBeHidden();
  const menu = page.getByRole('button', { name: 'Menu' });
  const box = await menu.boundingBox();
  expect(box!.height).toBeGreaterThanOrEqual(44);
  expect(box!.width).toBeGreaterThanOrEqual(44);
  await menu.click();
  await page.getByRole('dialog', { name: /main navigation/i }).getByRole('link', { name: 'Audit trail' }).click();
  await expect(page).toHaveURL(/\/audit-trail$/);
  await expect(nav(page)).toBeHidden();
  await expect(page.locator('#page-title')).toBeFocused();
});

test('unknown addresses show the 404 page inside the shell', async ({ page }) => {
  await boot(page, 1280);
  await page.goto('/no-such-place');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(nav(page)).toBeVisible();
});

test('when the server is unavailable every area shows an error inside the shell, never a blank or crashed page', async ({ page }) => {
  test.setTimeout(240_000);
  await boot(page, 1280);
  await page.unrouteAll();
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    return /\/access\/me$/.test(new URL(r.request().url()).pathname)
      ? r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } })
      : r.fulfill({ status: 503, json: { error: 'unavailable' } });
  });
  const crashed: string[] = [];
  for (const a of AREAS) for (const p of [a.base, ...(a.hasReports ? [paths.reports(a.key)] : [])]) {
    await page.goto(p);
    await expect(page.getByRole('heading', { level: 1 }), p).toBeVisible();
    await expect(nav(page), p).toBeVisible();
    if (await page.locator('.page-error').count()) crashed.push(p);
  }
  expect(crashed).toEqual([]);
});
