import { expect, test, type Page } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { AREAS, allowed, paths, type AreaDef } from '../src/routes';
import { PERSONAS, capabilitiesOf, type Persona } from '../src/demo/personas';

// Demo-data build (VITE_DEMO_DATA=true): every enabled area opens populated for a persona that may see it. Run with `npm run e2e:demo`.
// Set SHOTS_DIR to also write full-page screenshots (English and French, 390 and 1440 wide).
test.skip(process.env.VITE_DEMO_DATA !== 'true', 'demo build only: run npm run e2e:demo');

const SHOTS = process.env.SHOTS_DIR;
const personaFor = (a: AreaDef): Persona | undefined => PERSONAS.find((p) => {
  const caps = capabilitiesOf(p);
  return allowed(a, 'workspace', caps) && (!a.hasReports || allowed(a, 'reports', caps)) && (!a.hasRecords || allowed(a, 'record', caps));
});
const groups = new Map<string, AreaDef[]>();
for (const a of AREAS) { const p = personaFor(a); if (p) groups.set(p.id, [...(groups.get(p.id) ?? []), a]); }

test('every enabled area has a demo persona that may open all of its pages', () => {
  const missing = AREAS.filter((a) => !personaFor(a)).map((a) => a.key);
  expect(missing).toEqual([]);
});

async function signInAs(page: Page, p: Persona, lang: 'en' | 'fr', width: number) {
  await page.setViewportSize({ width, height: 900 });
  await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
  await page.goto('/sign-in');
  await page.evaluate(() => sessionStorage.clear());
  await page.goto('/sign-in');
  await expect(page.locator('.demo-banner')).toBeVisible();
  await page.getByRole('button', { name: new RegExp(`${lang === 'fr' ? p.fr : p.en}$`) }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}

async function check(page: Page, url: string, shot: string, opts: { rows: boolean; assert: boolean }) {
  await page.goto(url);
  await expect(page.getByRole('heading', { level: 1 }), url).toBeVisible();
  await page.waitForLoadState('networkidle');
  if (opts.assert) {
    await expect.soft(page.locator('h1'), `${url} one h1`).toHaveCount(1);
    await expect.soft(page.locator('.page-error, main .notice.error'), `${url} no error banner`).toHaveCount(0);
    await expect.soft(page.locator('.demo-banner'), `${url} banner`).toBeVisible();
    if (opts.rows) await expect.soft(page.locator('main tbody tr, main [role="row"]:not(:has(th)), main ul.rows > li, main .row-card'), `${url} has data rows`).not.toHaveCount(0);
    const missing = await page.evaluate(() => [...((window as unknown as { __demoUnmatched?: Set<string> }).__demoUnmatched ?? [])]);
    expect.soft(missing, `${url} calls the demo data does not answer`).toEqual([]);
  }
  if (SHOTS) { mkdirSync(SHOTS, { recursive: true }); await page.screenshot({ path: `${SHOTS}/${shot}.png`, fullPage: true }); }
}

async function recordUrl(page: Page, a: AreaDef): Promise<string | null> {
  // The list is on the main page, or on the reports page for areas whose records are generated reports.
  for (const u of [a.base, paths.reports(a.key)]) {
    if (u !== a.base && !a.hasReports) break;
    await page.goto(u);
    await page.waitForLoadState('networkidle');
    const link = page.locator(`main a[href^="${a.base}/records/"]`).first();
    if (await link.count()) return await link.getAttribute('href');
  }
  return null;
}

for (const [pid, areas] of groups) {
  const persona = PERSONAS.find((p) => p.id === pid)!;
  test(`${persona.en}: every page loads with demo data`, async ({ page }) => {
    test.setTimeout(600_000);
    const variants: ['en' | 'fr', number][] = SHOTS ? [['en', 1440], ['en', 390], ['fr', 1440], ['fr', 390]] : [['en', 1440]];
    for (const [lang, width] of variants) {
      await signInAs(page, persona, lang, width);
      const assert = lang === 'en' && width === 1440;
      for (const a of areas) {
        const tag = `${a.key}-${lang}-${width}`;
        await check(page, a.base, tag, { rows: a.hasRecords, assert });
        if (a.hasReports) await check(page, paths.reports(a.key), `${tag}-reports`, { rows: false, assert });
        if (a.hasRecords) {
          const rec = await recordUrl(page, a);
          expect.soft(rec, `${a.key}: the list links to a record page`).not.toBeNull();
          if (rec) await check(page, rec, `${tag}-record`, { rows: false, assert });
        }
      }
    }
  });
}

test('empty and error views are reachable from the address bar', async ({ page }) => {
  const p = PERSONAS.find((x) => x.id === 'national-programme')!;
  await signInAs(page, p, 'en', 1280);
  await page.goto('/programmes/child-health?demo=empty');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(page.locator('main tbody tr')).toHaveCount(0);
  await page.goto('/programmes/child-health?demo=error');
  await expect(page.locator('main [role="alert"]').first()).toBeVisible();
  await page.goto('/programmes/child-health?demo=on');
  await expect(page.locator('main tbody tr').first()).toBeVisible();
});
