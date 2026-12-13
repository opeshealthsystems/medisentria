import { expect, test, type Page, type Route } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { AREAS } from '../src/routes';

// Facility dashboard. The API is stubbed at the network layer with synthetic JSON shaped like the real endpoints:
// these tests prove BROWSER behaviour only (rendering, states, layout, accessibility). They are NOT proof of server
// authorisation or facility isolation; that needs the Java tests and the real-stack suite (see docs/ui-ux/facility-dashboard.md).
const area = AREAS.find((a) => a.key === 'facilityDashboard');
const BASE = area?.base ?? '/facility-dashboard';
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];

const ADMIN = ['reports.facility-performance.read', 'facilities.read', 'surveillance.notifications.read'];
const F1 = { facilityRef: 'fac-1', officialCode: 'FAC-001' };
const F2 = { facilityRef: 'fac-2', officialCode: 'FAC-002' };
const receipt = (id: string, onTime = true) => ({ receiptId: id, receivedAt: '2026-03-02T09:00:00Z', onTime, quality: 'VERIFIED' });
const ob = (id: string, facilityRef: string, period: string, over: Record<string, unknown> = {}) => ({
  obligationId: id, facilityRef, period, expected: 4, dueAt: '2026-03-05T00:00:00Z', eligible: true, status: 'ON_TRACK', receipts: [receipt(`${id}-r1`), receipt(`${id}-r2`, false)], tasks: [], ...over,
});
const OBLIGATIONS = [
  ob('o1', 'fac-1', '2026-W08'), ob('o2', 'fac-1', '2026-W09', { status: 'NO_REPORT_RECEIVED', receipts: [], tasks: [{ taskId: 't1', reasonCode: 'MISSING_REPORT', state: 'OPEN' }] }),
  ob('o3', 'fac-2', '2026-W07'), ob('o4', 'fac-2', '2026-W06', { receipts: [receipt('o4-r1')] }),
];
const RECORD = { facilityRef: 'fac-1', officialCode: 'FAC-001', state: 'VERIFIED', licenceExpiry: '2027-01-01T00:00:00Z', eligibleForOfficialReports: true };
const NOTICES = [{ notificationId: 'n1', deadline: '2026-03-01T00:00:00Z', state: 'SENT', overdue: true }, { notificationId: 'n2', deadline: '2026-04-01T00:00:00Z', state: 'SENT', overdue: false }];

type Handler = (r: Route) => Promise<void> | void;
interface Opts { caps?: string[]; facilities?: unknown[]; handlers?: Record<string, Handler>; delay?: Record<string, number> }

/** Stubs every API call. `handlers` keys are regexes tested against the pathname and win over the defaults. */
async function stub(page: Page, o: Opts = {}) {
  const caps = o.caps ?? ADMIN;
  const facilities = o.facilities ?? [F1];
  const defaults: [RegExp, unknown][] = [
    [/\/access\/me$/, { subject: 'tester', roles: ['facility_admin'], capabilities: caps }],
    [/\/reports\/performance\/eligible-facilities$/, facilities],
    [/\/foundation\/facilities$/, facilities],
    [/\/foundation\/facilities\/fac-1$/, RECORD],
    [/\/foundation\/facilities\/fac-2$/, { ...RECORD, facilityRef: 'fac-2', officialCode: 'FAC-002' }],
    [/\/reports\/performance\/obligations$/, OBLIGATIONS],
    [/\/surveillance\/notifications$/, NOTICES],
  ];
  await page.route((u) => u.pathname.startsWith('/api/'), async (r) => {
    const path = new URL(r.request().url()).pathname;
    for (const [re, h] of Object.entries(o.handlers ?? {})) if (new RegExp(re).test(path)) return h(r);
    for (const [re, wait] of Object.entries(o.delay ?? {})) if (new RegExp(re).test(path)) await new Promise((x) => setTimeout(x, wait));
    const hit = defaults.find(([re]) => re.test(path));
    return hit ? r.fulfill({ json: hit[1] }) : r.fulfill({ json: [] });
  });
}
const fail = (status: number, reason = 'FORBIDDEN'): Handler => (r) => r.fulfill({ status, json: { error: reason, reason } });

async function signIn(page: Page) {
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await Promise.all([page.waitForResponse((r) => r.url().includes('/access/me')), page.getByRole('button', { name: /continue|continuer/i }).click()]);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}
async function open(page: Page, o: Opts = {}, width = 1280) {
  await page.setViewportSize({ width, height: 900 });
  await stub(page, o);
  await signIn(page);
  await page.goto(BASE);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}
const nav = (page: Page) => page.getByRole('navigation', { name: /main navigation|navigation principale/i });
const main = (page: Page) => page.locator('#main');

test.describe('registration, gating and URL', () => {
  test('is registered under a friendly lower-case path with no module codes', () => {
    expect(area, 'facilityDashboard must be registered in src/routes.ts').toBeTruthy();
    expect(BASE).toMatch(/^\/[a-z]+(-[a-z]+)*$/);
    expect(BASE).not.toMatch(/\b(CORE|MS|MF|M\d\d|S\d\d)\b/i);
  });

  // Default-deny matrix as the BROWSER sees it (capabilities come from the stubbed /access/me). The server decides for real.
  const matrix: { name: string; caps: string[]; visible: boolean }[] = [
    { name: 'facility administrator (performance, register and notices)', caps: ADMIN, visible: true },
    { name: 'surveillance officer (notices only)', caps: ['surveillance.notifications.read'], visible: true },
    { name: 'national reader without any facility capability', caps: ['dashboard.read'], visible: false },
    { name: 'person with no capabilities', caps: [], visible: false },
  ];
  for (const m of matrix) {
    test(`menu and direct URL for ${m.name}`, async ({ page }) => {
      await stub(page, { caps: m.caps });
      await signIn(page);
      const link = nav(page).getByRole('link', { name: 'Facility dashboard' });
      if (m.visible) await expect(link).toBeVisible(); else await expect(link).toHaveCount(0);
      await page.goto(BASE);
      if (m.visible) await expect(main(page).getByRole('heading', { level: 1, name: 'Facility dashboard' })).toBeVisible();
      else await expect(main(page).getByRole('heading', { level: 1 })).toHaveText('You do not have access to this area');
    });
  }
});

test.describe('facility scope', () => {
  test('a single facility is preselected and no picker is shown', async ({ page }) => {
    await open(page);
    await expect(main(page).getByRole('heading', { level: 2, name: 'FAC-001' })).toBeVisible();
    await expect(page.getByLabel('Choose a facility')).toHaveCount(0);
  });

  test('several facilities show a picker; switching clears the previous facility figures', async ({ page }) => {
    await open(page, { facilities: [F1, F2] });
    const pick = page.getByLabel('Choose a facility');
    await expect(pick).toBeVisible();
    await expect(main(page)).toContainText('2026-W09');
    await pick.selectOption('fac-2');
    await expect(main(page).getByRole('heading', { level: 2, name: 'FAC-002' })).toBeVisible();
    await expect(main(page)).toContainText('2026-W07');
    for (const stale of ['2026-W09', '2026-W08', 'FAC-001']) await expect(main(page)).not.toContainText(stale);
  });

  test('switching facility does not leak the first facility through a late response', async ({ page }) => {
    // The first facility record answers slowly; after switching, its late answer must not overwrite the second facility.
    await open(page, { facilities: [F1, F2], delay: { '/foundation/facilities/fac-1$': 1500 } });
    await page.getByLabel('Choose a facility').selectOption('fac-2');
    await page.waitForTimeout(1800);
    await expect(main(page).getByRole('heading', { level: 2, name: 'FAC-002' })).toBeVisible();
    await expect(main(page)).not.toContainText('FAC-001');
  });
});

test.describe('states', () => {
  test('ready: scope, period, freshness and completeness are shown with the aggregates', async ({ page }) => {
    await open(page);
    const ctx = main(page).locator('.fd-context');
    for (const label of ['Scope:', 'Latest period:', 'Data as of:', 'Completeness:']) await expect(ctx).toContainText(label);
    await expect(main(page).getByRole('heading', { level: 2, name: 'Key figures' })).toBeVisible();
  });

  test('loading is announced and is not shown as an empty result', async ({ page }) => {
    await open(page, { delay: { '/eligible-facilities$': 1200 } }).catch(() => undefined);
    await page.reload();
    await expect(main(page).getByRole('status').filter({ hasText: 'Loading' })).toBeVisible();
    await expect(main(page)).not.toContainText('No facility is available in your scope.');
  });

  test('empty: no facility in scope gives a plain explanation and a next step', async ({ page }) => {
    await open(page, { facilities: [] });
    await expect(main(page)).toContainText('No facility is available in your scope.');
    await expect(main(page)).toContainText('Ask your organisation administrator');
  });

  test('partial: a failed section is "Not available", never 0, and the page says so', async ({ page }) => {
    await open(page, { handlers: { '/surveillance/notifications$': fail(500, 'INTERNAL') } });
    await expect(main(page).getByText('Some figures could not be loaded')).toBeVisible();
    const kpi = main(page).locator('.fd-kpi').filter({ hasText: 'Overdue notices' });
    await expect(kpi).toContainText('Not available');
    await expect(kpi.locator('dd').first()).not.toHaveText(/^\s*0\s*$/);
  });

  test('forbidden section: missing capability shows "Not available" and no zero', async ({ page }) => {
    await open(page, { caps: ['surveillance.notifications.read'], facilities: [F1], handlers: { '/reports/performance/eligible-facilities$': fail(403) } });
    for (const label of ['Reports received', 'Received on time', 'Open follow-up tasks']) {
      const kpi = main(page).locator('.fd-kpi').filter({ hasText: label });
      await expect(kpi).toContainText(/Not available|—/);
      await expect(kpi.locator('dd').first()).not.toHaveText(/^\s*0\s*$/);
    }
  });

  test('error with retry: the retry button reloads and recovers', async ({ page }) => {
    let calls = 0;
    await open(page, { handlers: { '/reports/performance/eligible-facilities$': (r) => (++calls === 1 ? fail(500, 'INTERNAL')(r) : r.fulfill({ json: [F1] })) } }).catch(() => undefined);
    await page.reload();
    const alert = main(page).getByRole('alert');
    await expect(alert).toBeVisible();
    await alert.getByRole('button', { name: 'Reload' }).click();
    await expect(main(page).getByRole('heading', { level: 2, name: 'FAC-001' })).toBeVisible();
  });

  test('a missing report and an overdue notice are listed under "Needs attention" with text, not colour alone', async ({ page }) => {
    await open(page);
    const attention = main(page).locator('section[aria-labelledby="fd-alerts"]');
    await expect(attention).toContainText('No report received for 2026-W09');
    await expect(attention).toContainText('Notice overdue since');
  });

  test('a 401 during use ends the session and returns to sign-in with the page as returnTo', async ({ page }) => {
    await open(page);
    await page.route((u) => u.pathname.endsWith('/reports/performance/obligations'), (r) => r.fulfill({ status: 401, json: {} }));
    await page.reload();
    await expect(page).toHaveURL(new RegExp(`/sign-in\\?returnTo=${encodeURIComponent(BASE).replace(/%/g, '%')}$`));
  });
});

test.describe('language, navigation and focus', () => {
  test('French is complete: no raw keys and no English leftovers in the figures', async ({ page }) => {
    await open(page);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(main(page).getByRole('heading', { level: 1 })).toBeVisible();
    const text = await main(page).innerText();
    expect(text).not.toMatch(/\bfd[A-Z][A-Za-z]+\b/);
    expect(text).not.toMatch(/\b(nav|desc|perfs?|perfr)\.[A-Za-z_]+/);
    for (const english of ['Key figures', 'Needs attention', 'Pending work', 'Recent activity', 'Data as of']) expect(text).not.toContain(english);
  });

  test('keyboard: skip link first, quick actions reachable, route change moves focus to the page title', async ({ page }) => {
    await open(page);
    await page.goto(BASE);
    await page.keyboard.press('Tab');
    await expect(page.getByRole('link', { name: /skip to main content/i })).toBeFocused();
    const first = main(page).locator('.fd-actions a').first();
    if (await first.count()) { await first.focus(); await expect(first).toBeFocused(); }
    await nav(page).getByRole('link', { name: 'Overview' }).click();
    await nav(page).getByRole('link', { name: 'Facility dashboard' }).click();
    await expect(page.locator('#page-title')).toBeFocused();
  });

  test('deep link and refresh keep the page and the chosen facility list', async ({ page }) => {
    await open(page);
    await page.reload();
    await expect(page).toHaveURL(new RegExp(`${BASE}$`));
    await expect(main(page).getByRole('heading', { level: 2, name: 'FAC-001' })).toBeVisible();
  });

  test('no console errors on the happy path', async ({ page }) => {
    const errors: string[] = [];
    page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
    page.on('pageerror', (e) => errors.push(String(e)));
    await open(page);
    await expect(main(page).getByRole('heading', { level: 2, name: 'Key figures' })).toBeVisible();
    expect(errors).toEqual([]);
  });
});

test.describe('layout and accessibility', () => {
  for (const lang of ['en', 'fr'] as const) {
    test(`no overflow, no text under 14px, no overlap and 44px targets at every width (${lang})`, async ({ page }) => {
      await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
      await stub(page, { facilities: [F1, F2] });
      await signIn(page);
      for (const w of WIDTHS) {
        await page.setViewportSize({ width: w, height: 900 });
        await page.goto(BASE);
        await expect(main(page).getByRole('heading', { level: 2 }).first()).toBeVisible();
        const problems = await page.evaluate(() => {
          const out: string[] = [];
          const vw = document.documentElement.clientWidth;
          if (document.documentElement.scrollWidth > vw + 1) out.push('page scrolls sideways');
          const vis = (e: Element) => { const r = e.getBoundingClientRect(); const s = getComputedStyle(e); return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && s.display !== 'none'; };
          const name = (e: Element) => `${e.tagName.toLowerCase()}.${(e.className || '').toString().slice(0, 30)} "${(e.textContent || '').trim().slice(0, 24)}"`;
          for (const e of Array.from(document.querySelectorAll('#main *'))) {
            if (!vis(e)) continue;
            const own = Array.from(e.childNodes).some((n) => n.nodeType === 3 && (n.textContent || '').trim());
            if (own && parseFloat(getComputedStyle(e).fontSize) < 14) out.push(`text under 14px: ${name(e)}`);
            const r = e.getBoundingClientRect();
            if (r.right > vw + 1 && !e.closest('.table-wrap, details')) out.push(`wider than screen: ${name(e)}`);
          }
          const ctl = Array.from(document.querySelectorAll('#main button, #main a.btn, #main a.fd-action, #main select, #main input:not([type=checkbox])')).filter(vis);
          for (const c of ctl) { const r = c.getBoundingClientRect(); if (r.height < 43.5) out.push(`target under 44px: ${name(c)} (${Math.round(r.height)})`); }
          for (let i = 0; i < ctl.length; i++) for (let j = i + 1; j < ctl.length; j++) {
            if (ctl[i].contains(ctl[j]) || ctl[j].contains(ctl[i])) continue;
            const a = ctl[i].getBoundingClientRect(), b = ctl[j].getBoundingClientRect();
            if (Math.min(a.right, b.right) - Math.max(a.left, b.left) > 4 && Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top) > 4) out.push(`overlap: ${name(ctl[i])} with ${name(ctl[j])}`);
          }
          return Array.from(new Set(out)).slice(0, 10);
        });
        expect(problems, `${lang} ${w}px`).toEqual([]);
      }
    });
  }

  for (const motion of ['no-preference', 'reduce'] as const) {
    test(`axe finds no violations (${motion} motion)`, async ({ page }) => {
      await page.emulateMedia({ reducedMotion: motion });
      await open(page, { facilities: [F1, F2] });
      await expect(main(page).getByRole('heading', { level: 2, name: 'Key figures' })).toBeVisible();
      await page.waitForTimeout(800);
      const results = await new AxeBuilder({ page }).analyze();
      expect(results.violations.map((v) => `${v.id}: ${v.nodes.slice(0, 2).map((n) => n.target.join(' ')).join(' | ')}`)).toEqual([]);
    });
  }
});
