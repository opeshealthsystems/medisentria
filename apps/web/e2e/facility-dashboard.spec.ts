import { expect, test, type Page, type Route } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { AREAS } from '../src/routes';

// Facility dashboard ("My facility"). The API is stubbed at the network layer with synthetic JSON shaped like the real endpoints:
// these tests prove BROWSER behaviour only (rendering, states, layout, accessibility, which endpoints are called). They are NOT
// proof of server authorisation or facility isolation; that needs the Java tests and the real-stack suite (docs/ui-ux/facility-dashboard.md).
// Selectors use roles and visible text, not class names, so the page can be redrawn without breaking them.
const area = AREAS.find((a) => a.key === 'facilityDashboard');
const BASE = area?.base ?? '/my-facility';
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];

const SURV = 'surveillance.overview.read', MATERNAL = 'programmes.maternal-health.report.read', STOCK = 'logistics.commodities.read';
const ALL = [SURV, MATERNAL, STOCK];
const REPORT = { signalsPendingClassification: 3, quarantined: 1, classified: 9, notificationsAcknowledgedOnTime: 6, notificationsAwaitingReceipt: 2, notificationsOverdue: 4, notificationsEscalated: 1 };
const ZERO = { ...REPORT, signalsPendingClassification: 0, quarantined: 0, notificationsAwaitingReceipt: 0, notificationsOverdue: 0, notificationsEscalated: 0 };
const MATERNAL_REPORT = { definitionVersion: 'v2', unverifiedEvents: 5, indicators: [
  { indicator: 'EPISODES_APPROVED', value: 40, suppressed: false }, { indicator: 'LIVE_BIRTHS', value: null, suppressed: true }, { indicator: 'STILLBIRTHS', value: null, suppressed: false },
] };
const iso = (days: number) => new Date(Date.now() + days * 86_400_000).toISOString();
const POSITIONS = { sourceWatermark: '2026-03-02T09:00:00Z', items: [
  { snapshotId: 's1', productCode: 'AMOX-500', lotRef: 'L-77', quantity: 120, unit: 'tablet', expiryDate: iso(30), observedAt: '2026-03-02T09:00:00Z' },
  { snapshotId: 's2', productCode: 'ORS-20', lotRef: 'L-12', quantity: 40, unit: 'sachet', expiryDate: iso(-5), observedAt: '2026-03-02T09:00:00Z' },
  { snapshotId: 's3', productCode: 'PARA-500', lotRef: 'L-90', quantity: 800, unit: 'tablet', expiryDate: iso(900), observedAt: '2026-03-02T09:00:00Z' },
] };

type Handler = (r: Route) => Promise<void> | void;
interface Opts { caps?: string[]; handlers?: Record<string, Handler>; delay?: Record<string, number>; seen?: string[] }

/** Stubs every API call. `handlers` keys are regexes on the pathname and win over the defaults; `seen` collects requested paths. */
async function stub(page: Page, o: Opts = {}) {
  const caps = o.caps ?? ALL;
  const defaults: [RegExp, unknown][] = [
    [/\/access\/me$/, { subject: 'tester', roles: ['facility_admin'], capabilities: caps }],
    [/\/surveillance\/report$/, REPORT],
    [/\/programmes\/maternal-health\/report$/, MATERNAL_REPORT],
    [/\/logistics\/commodities\/positions$/, POSITIONS],
  ];
  await page.route((u) => u.pathname.startsWith('/api/'), async (r) => {
    const path = new URL(r.request().url()).pathname;
    o.seen?.push(path);
    for (const [re, h] of Object.entries(o.handlers ?? {})) if (new RegExp(re).test(path)) return h(r);
    for (const [re, wait] of Object.entries(o.delay ?? {})) if (new RegExp(re).test(path)) await new Promise((x) => setTimeout(x, wait));
    const hit = defaults.find(([re]) => re.test(path));
    return hit ? r.fulfill({ json: hit[1] }) : r.fulfill({ json: [] });
  });
}
const fail = (status: number, reason = 'FORBIDDEN'): Handler => (r) => r.fulfill({ status, json: { error: reason, reason } });

async function signIn(page: Page) {
  await page.goto('/sign-in');
  await page.getByLabel(/access token|jeton d.acc/i).fill(jwt);
  await Promise.all([page.waitForResponse((r) => r.url().includes('/access/me')), page.getByRole('button', { name: /continue|continuer/i }).click()]);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
}
async function open(page: Page, o: Opts = {}, width = 1280) {
  await page.setViewportSize({ width, height: 900 });
  await stub(page, o);
  await signIn(page);
  await page.goto(BASE);
  await expect(page.getByRole('heading', { level: 1, name: 'My facility' })).toBeVisible();
}
const nav = (page: Page) => page.getByRole('navigation', { name: /main navigation|navigation principale/i });
const main = (page: Page) => page.locator('#main');
const section = (page: Page, heading: string | RegExp) => main(page).getByRole('region', { name: heading });
/** Visible text lines around a label, so a figure can be checked whatever markup carries it. */
async function around(page: Page, label: string, span = 1): Promise<string[]> {
  const norm = (x: string) => x.toLowerCase();
  const read = async () => (await main(page).innerText()).split('\n').map((l) => l.trim()).filter(Boolean);
  // innerText follows CSS text-transform, so labels are compared case-insensitively; wait for the section to finish loading.
  await expect.poll(async () => (await read()).findIndex((l) => norm(l) === norm(label) || norm(l).startsWith(norm(label))), { message: `"${label}" is not on the page`, timeout: 8000 }).toBeGreaterThanOrEqual(0);
  const lines = await read();
  const i = lines.findIndex((l) => norm(l) === norm(label) || norm(l).startsWith(norm(label)));
  return lines.slice(Math.max(0, i - span), i + span + 1);
}

test.describe('registration, gating and URL', () => {
  test('is registered under a friendly lower-case path with no module codes', () => {
    expect(area, 'facilityDashboard must be registered in src/routes.ts').toBeTruthy();
    expect(BASE).toMatch(/^\/[a-z]+(-[a-z]+)*$/);
    expect(BASE).not.toMatch(/\b(CORE|MS|MF|M\d\d|S\d\d)\b/i);
  });

  // Default-deny matrix as the BROWSER sees it (capabilities come from the stubbed /access/me). The server decides for real.
  const matrix: { name: string; caps: string[]; visible: boolean }[] = [
    { name: 'person with surveillance, maternal and stock capabilities', caps: ALL, visible: true },
    { name: 'person with stock capability only', caps: [STOCK], visible: true },
    { name: 'surveillance officer', caps: [SURV, 'surveillance.cases.read', 'surveillance.notifications.read'], visible: true },
    { name: 'national reader without any facility capability', caps: ['dashboard.read'], visible: false },
    { name: 'person with only a report permission elsewhere', caps: ['audit-trail.read', 'dashboard.report.read'], visible: false },
    { name: 'person with no capabilities', caps: [], visible: false },
  ];
  for (const m of matrix) {
    test(`menu and direct URL for ${m.name}`, async ({ page }) => {
      await stub(page, { caps: m.caps });
      await signIn(page);
      const link = nav(page).getByRole('link', { name: 'My facility' });
      if (m.visible) await expect(link).toBeVisible(); else await expect(link).toHaveCount(0);
      await page.goto(BASE);
      if (m.visible) await expect(page.getByRole('heading', { level: 1, name: 'My facility' })).toBeVisible();
      else await expect(main(page).getByRole('heading', { level: 1 })).toHaveText('You do not have access to this area');
    });
  }

  test('every capability that opens the page unlocks at least one data section, never only the static reporting note', async ({ page }) => {
    // Defect probe: the menu gate (the area's `requires`) must list only capabilities that some section really uses.
    // Open the page once per gate capability, holding only that capability, and require more than the static sections.
    for (const cap of area?.requires ?? []) {
      await page.goto('/sign-in'); await page.evaluate(() => sessionStorage.clear()); // a fresh sign-in for each capability
      await open(page, { caps: [cap] });
      const regions = await main(page).getByRole('region').count();
      expect(regions, `only static sections are shown for ${cap}`).toBeGreaterThan(2);
    }
  });
});

test.describe('data and honesty rules', () => {
  test('ready: every section shows its figures, scope, freshness and the synthetic-data marking', async ({ page }) => {
    await open(page);
    await expect(main(page)).toContainText('Scope: Your assigned facility');
    await expect(main(page)).toContainText('Page loaded');
    await expect(main(page)).toContainText('Synthetic test data');
    expect(await around(page, 'Signals waiting for classification')).toContain('3');
    expect(await around(page, 'Notifications awaiting receipt')).toContain('2');
    expect(await around(page, 'Approved episodes')).toContain('40');
    await expect(main(page)).toContainText('Latest data received');
    await expect(main(page)).toContainText('AMOX-500');
    await expect(main(page)).toContainText('Definition version: v2');
  });

  test('only facility-limited endpoints are called; no country-wide list is fetched and filtered in the browser', async ({ page }) => {
    const seen: string[] = [];
    await open(page, { seen });
    await expect(main(page)).toContainText('AMOX-500');
    const api = seen.filter((p) => !p.endsWith('/access/me'));
    expect([...new Set(api)].sort()).toEqual(['/api/v1/logistics/commodities/positions', '/api/v1/programmes/maternal-health/report', '/api/v1/surveillance/report']);
  });

  test('a section the person has no capability for is not requested and not drawn', async ({ page }) => {
    const seen: string[] = [];
    await open(page, { caps: [STOCK], seen });
    await expect(main(page)).toContainText('AMOX-500');
    expect(seen.some((p) => p.includes('/surveillance/report') || p.includes('/maternal-health/'))).toBe(false);
    await expect(main(page).getByRole('heading', { name: 'Needs attention' })).toHaveCount(0);
  });

  test('"Reporting status" says plainly that it is not available for one facility yet, instead of showing national figures', async ({ page }) => {
    await open(page);
    await expect(main(page)).toContainText('Not available for your facility yet.');
  });

  test('an overdue notification is flagged with text, not colour alone', async ({ page }) => {
    await open(page);
    await expect(main(page)).toContainText('Overdue: needs action');
  });

  test('stock expiring soon or already expired is labelled with text; a long-dated lot is not listed as at risk', async ({ page }) => {
    await open(page);
    await expect(main(page)).toContainText('Expires soon');
    await expect(main(page)).toContainText('Expired');
    await expect(main(page)).not.toContainText('PARA-500');
  });

  test('a withheld small number and a missing value are never shown as 0', async ({ page }) => {
    await open(page);
    const live = await around(page, 'Live births');
    expect(live.join(' | ')).toContain('Withheld');
    expect(live).not.toContain('0');
    const still = await around(page, 'Stillbirths');
    expect(still.join(' | ')).toContain('Not available');
    expect(still).not.toContain('0');
  });
});

test.describe('states', () => {
  test('loading is announced and is not shown as an empty result or a zero', async ({ page }) => {
    await open(page, { delay: { '/surveillance/report$': 1500 } });
    await page.reload();
    await expect(main(page).getByRole('status').filter({ hasText: 'Loading' }).first()).toBeVisible();
    await expect(main(page)).not.toContainText('Nothing is waiting right now.');
  });

  test('empty: nothing waiting, no stock and no indicators each give a plain message, not a blank', async ({ page }) => {
    await open(page, { handlers: {
      '/surveillance/report$': (r) => r.fulfill({ json: ZERO }),
      '/maternal-health/report$': (r) => r.fulfill({ json: { definitionVersion: null, unverifiedEvents: 0, indicators: [] } }),
      '/commodities/positions$': (r) => r.fulfill({ json: { items: [], sourceWatermark: null } }),
    } });
    await expect(main(page)).toContainText('Nothing is waiting right now.');
    await expect(main(page)).toContainText('No indicators reported yet.');
    await expect(main(page)).toContainText('No stock position received yet.');
  });

  test('partial: one failed section shows an error with Reload, the page says so, and the other sections still render', async ({ page }) => {
    await open(page, { handlers: { '/surveillance/report$': fail(500, 'INTERNAL') } });
    await expect(main(page).getByText('Some figures could not be loaded')).toBeVisible();
    await expect(section(page, 'Needs attention').getByRole('alert')).toBeVisible();
    await expect(section(page, 'Needs attention').getByRole('button', { name: 'Reload' })).toBeVisible();
    await expect(main(page)).toContainText('AMOX-500');
    // The failed section must not show any figure, in particular no zero.
    expect(await section(page, 'Needs attention').innerText()).not.toMatch(/(^|\s)0(\s|$)/);
  });

  test('forbidden: a refused section (403) is an error with a retry, never an empty or zero result', async ({ page }) => {
    await open(page, { handlers: { '/commodities/positions$': fail(403) } });
    await expect(section(page, 'Stock and expiry').getByRole('alert')).toBeVisible();
    await expect(section(page, 'Stock and expiry')).not.toContainText('No stock position received yet.');
  });

  test('error with retry: Reload fetches again and the section recovers', async ({ page }) => {
    let calls = 0;
    await open(page, { handlers: { '/surveillance/report$': (r) => (++calls === 1 ? fail(500, 'INTERNAL')(r) : r.fulfill({ json: REPORT })) } });
    await section(page, 'Needs attention').getByRole('button', { name: 'Reload' }).click();
    await expect.poll(() => calls).toBeGreaterThan(1);
    expect(await around(page, 'Signals waiting for classification')).toContain('3');
  });

  test('a 401 during use ends the session and returns to sign-in with the page as returnTo', async ({ page }) => {
    await open(page);
    await page.route((u) => u.pathname.endsWith('/surveillance/report'), (r) => r.fulfill({ status: 401, json: {} }));
    await page.reload();
    await expect(page).toHaveURL(new RegExp(`/sign-in\\?returnTo=${encodeURIComponent(BASE)}$`));
  });

  test('quick actions link only to areas the person may open', async ({ page }) => {
    await open(page, { caps: [STOCK] });
    const links = await main(page).getByRole('link').evaluateAll((els) => els.map((e) => e.getAttribute('href')));
    expect(links).toContain('/logistics/commodities');
    expect(links.filter((h) => h?.startsWith('/surveillance') || h?.startsWith('/programmes'))).toEqual([]);
  });
});

test.describe('language, navigation and focus', () => {
  test('French is complete: no raw keys and none of the English labels remain', async ({ page }) => {
    await open(page);
    await page.getByRole('button', { name: 'FR' }).first().click();
    await expect(main(page).getByRole('heading', { level: 1 })).not.toHaveText('My facility');
    const text = await main(page).innerText();
    expect(text).not.toMatch(/\bfd[A-Z][A-Za-z]+\b/);
    expect(text).not.toMatch(/\b(nav|desc|mni|cmd|mn)\.[A-Za-z_]+/);
    for (const english of ['Needs attention', 'Stock and expiry', 'Reporting status', 'Page loaded', 'Synthetic test data', 'Overdue: needs action']) expect(text).not.toContain(english);
  });

  test('keyboard: skip link first, quick actions reachable, and the page title takes focus after navigation', async ({ page }) => {
    await open(page);
    await page.keyboard.press('Tab');
    await expect(page.getByRole('link', { name: /skip to main content/i })).toBeFocused();
    const first = main(page).getByRole('link').first();
    await first.focus();
    await expect(first).toBeFocused();
    await nav(page).getByRole('link', { name: 'Overview', exact: true }).click();
    await nav(page).getByRole('link', { name: 'My facility' }).click();
    await expect(page.locator('#page-title')).toBeFocused();
  });

  test('deep link and refresh keep the page', async ({ page }) => {
    await open(page);
    await page.reload();
    await expect(page).toHaveURL(new RegExp(`${BASE}$`));
    await expect(page.getByRole('heading', { level: 1, name: 'My facility' })).toBeVisible();
    await expect(main(page)).toContainText('AMOX-500');
  });

  test('no console errors or page errors on the happy path', async ({ page }) => {
    const errors: string[] = [];
    page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
    page.on('pageerror', (e) => errors.push(String(e)));
    await open(page);
    await expect(main(page)).toContainText('AMOX-500');
    expect(errors).toEqual([]);
  });
});

test.describe('layout and accessibility', () => {
  for (const lang of ['en', 'fr'] as const) {
    test(`no overflow, no text under 14px, no overlap and 44px targets at every width (${lang})`, async ({ page }) => {
      await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
      await stub(page);
      await signIn(page);
      for (const w of WIDTHS) {
        await page.setViewportSize({ width: w, height: 900 });
        await page.goto(BASE);
        await expect(main(page)).toContainText('AMOX-500');
        const problems = await page.evaluate(() => {
          const out: string[] = [];
          const vw = document.documentElement.clientWidth;
          if (document.documentElement.scrollWidth > vw + 1) out.push('page scrolls sideways');
          const vis = (e: Element) => { const r = e.getBoundingClientRect(); const s = getComputedStyle(e); return r.width > 0 && r.height > 0 && s.visibility !== 'hidden' && s.display !== 'none'; };
          const name = (e: Element) => `${e.tagName.toLowerCase()}.${(e.className || '').toString().slice(0, 30)} "${(e.textContent || '').trim().slice(0, 24)}"`;
          for (const e of Array.from(document.querySelectorAll('#main *'))) {
            if (!vis(e) || e.closest('svg')) continue;
            const own = Array.from(e.childNodes).some((n) => n.nodeType === 3 && (n.textContent || '').trim());
            if (own && parseFloat(getComputedStyle(e).fontSize) < 14) out.push(`text under 14px: ${name(e)}`);
            if (e.getBoundingClientRect().right > vw + 1 && !e.closest('.table-wrap, details')) out.push(`wider than screen: ${name(e)}`);
          }
          // Targets: buttons, fields and any link that is not running text (display other than inline).
          const ctl = Array.from(document.querySelectorAll('#main button, #main select, #main input:not([type=checkbox]), #main a')).filter((e) => vis(e) && !(e.tagName === 'A' && getComputedStyle(e).display === 'inline'));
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
      await open(page);
      await expect(main(page)).toContainText('AMOX-500');
      await page.waitForTimeout(1500);
      const results = await new AxeBuilder({ page }).analyze();
      expect(results.violations.map((v) => `${v.id}: ${v.nodes.slice(0, 2).map((n) => n.target.join(' ')).join(' | ')}`)).toEqual([]);
    });
  }
});
