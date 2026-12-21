import { test } from '@playwright/test';
import { stubMyWork } from './myWorkStub';

// Screenshot capture for design review only. Runs when SHOTS_DIR is set; otherwise skipped.
const dir = process.env.SHOTS_DIR;
test.skip(!dir, 'set SHOTS_DIR to capture screenshots');
test.use({ reducedMotion: 'reduce' });

for (const lang of ['en', 'fr'] as const) for (const w of [1440, 390]) {
  test(`shots ${lang} ${w}`, async ({ page }) => {
    await page.setViewportSize({ width: w, height: w > 600 ? 900 : 844 });
    await stubMyWork(page, { lang });
    await page.goto('/my-work');
    await page.getByRole('heading', { level: 1 }).waitFor();
    await page.waitForTimeout(700);
    await page.screenshot({ path: `${dir}/home-${lang}-${w}.png`, fullPage: true });
    if (w < 600) {
      await page.getByRole('button', { name: /menu/i }).first().click();
      await page.waitForTimeout(300);
      await page.screenshot({ path: `${dir}/drawer-${lang}-${w}.png` });
    }
  });
}
test('shots states en', async ({ browser }) => {
  for (const w of [1440, 390]) {
    for (const [name, opts] of [['empty', { signals: [], notifications: [], report: { signalsPendingClassification: 0, quarantined: 0, classified: 0, averageIngestionLatencyMinutes: null, notificationsAcknowledgedOnTime: 0, notificationsAwaitingReceipt: 0, notificationsOverdue: 0, notificationsEscalated: 0 } }], ['error', { fail: { '/surveillance/signals': 500, '/surveillance/report': 500 } }], ['loading', { hang: true }]] as const) {
      const ctx = await browser.newContext({ viewport: { width: w, height: 900 }, reducedMotion: 'reduce' });
      const page = await ctx.newPage();
      await stubMyWork(page, opts as never);
      if ('hang' in opts) await page.route((u) => u.pathname.endsWith('/surveillance/report') || u.pathname.endsWith('/surveillance/signals'), () => undefined);
      await page.goto('/my-work');
      await page.getByRole('heading', { level: 1 }).waitFor();
      await page.waitForTimeout(name === 'loading' ? 600 : 900);
      await page.screenshot({ path: `${dir}/${name}-en-${w}.png`, fullPage: true });
      await ctx.close();
    }
  }
});

test('shot viewport for comparison', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubMyWork(page, { lang: 'en' });
  await page.goto('/my-work');
  await page.getByRole('heading', { level: 1 }).waitFor();
  await page.getByRole('tab', { name: /Waiting/ }).filter({ hasText: /\d/ }).waitFor();
  await page.waitForTimeout(500);
  await page.screenshot({ path: `${dir}/ours-viewport-1440.png` });
});
