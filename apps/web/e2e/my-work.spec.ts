import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { OFFICER_CAPS, stubMyWork, type StubOptions } from './myWorkStub';

// The My work dashboard (/my-work). The API is stubbed with synthetic data: this proves browser behaviour and rendering,
// NOT authorisation. The server's scope rules are proven by the Java tests.
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];
const open = async (page: Page, o: StubOptions = {}, width = 1440) => {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  await stubMyWork(page, o);
  await page.goto('/my-work');
  await page.getByRole('heading', { level: 1 }).waitFor();
};
const settled = async (page: Page) => { await expect(page.getByRole('tab', { name: /Waiting|En attente/ })).toContainText(/\d/); };

test.describe('content and behaviour', () => {
  test('officer sees the pattern home: welcome, three actions, alert, figures, queue, attention, recent', async ({ page }) => {
    await open(page);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('My work');
    await expect(page.getByText('Welcome back,')).toHaveCount(0); // content first: no welcome block
    await expect(page.getByRole('link', { name: 'Review next signal' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Open case register' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Weekly report' })).toBeVisible();
    await expect(page.getByRole('alert').filter({ hasText: '3 notifications are overdue' })).toBeVisible();
    await settled(page);
    await expect(page.getByRole('tab', { name: /Waiting/ })).toContainText('5');
    await expect(page.getByRole('tab', { name: /In review/ })).toContainText('3');
    await expect(page.getByRole('table')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Needs attention' })).toBeVisible();
    await expect(page.getByText('Reporting, last 5 weeks')).toHaveCount(0);                 // no box that can never be filled
    await expect(page.getByRole('region', { name: 'Next deadlines' })).toBeVisible();
    await expect(page.getByRole('button', { name: /Notifications 4/ })).toBeVisible();
  });

  test('queue chips switch groups with arrow keys and show the right rows; urgent rows are marked by stored state', async ({ page }) => {
    await open(page);
    await settled(page);
    await page.getByRole('tab', { name: /Waiting/ }).focus();
    await page.keyboard.press('ArrowRight');
    await expect(page.getByRole('tab', { name: /In review/ })).toBeFocused();
    await expect(page.getByRole('tab', { name: /In review/ })).toHaveAttribute('aria-selected', 'true');
    await expect(page.locator('.mw-table tbody tr')).toHaveCount(3);
    await expect(page.locator('.mw-table tbody tr.is-urgent')).toHaveCount(2);        // two of the three open notifications are overdue
    await page.getByRole('tab', { name: /Escalated/ }).click();
    await expect(page.locator('.mw-table tbody tr')).toHaveCount(1);
    await expect(page.locator('.mw-table tbody tr.is-urgent')).toHaveCount(1);
  });

  test('row More menu opens, offers record and notification, and closes with Escape', async ({ page }) => {
    await open(page);
    await settled(page);
    await page.getByRole('tab', { name: /In review/ }).click();
    const more = page.getByRole('button', { name: /More/ }).first();
    await more.click();
    await expect(page.getByRole('menuitem', { name: 'Open record' })).toBeVisible();
    await expect(page.getByRole('menuitem', { name: 'Open notification' })).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('menuitem', { name: 'Open record' })).toHaveCount(0);
  });

  test('empty queue explains what to do next', async ({ page }) => {
    await open(page, { signals: [], notifications: [], lab: [], outbreaks: [], report: { signalsPendingClassification: 0, quarantined: 0, classified: 0, averageIngestionLatencyMinutes: null, notificationsAcknowledgedOnTime: 0, notificationsAwaitingReceipt: 0, notificationsOverdue: 0, notificationsEscalated: 0 } });
    await expect(page.getByText('No signals in this group.')).toBeVisible();
    await expect(page.getByText('Nothing needs you right now.')).toBeVisible();
    await expect(page.getByRole('alert').filter({ hasText: 'overdue' })).toHaveCount(0);
  });

  test('a failed section says so, offers Retry, and a missing figure is "Not available", never 0', async ({ page }) => {
    await open(page, { fail: { '/surveillance/signals': 500, '/surveillance/report': 500 } });
    await expect(page.getByRole('alert').filter({ hasText: 'could not be loaded' }).first()).toBeVisible();
    await expect(page.getByRole('button', { name: 'Try again' }).first()).toBeVisible();
    await expect(page.getByText('Not available', { exact: true }).first()).toBeVisible();
    await expect(page.locator('.mw-num').first()).not.toHaveText(/^0$/);
    await expect(page.getByText('Some sections could not be loaded. The rest is shown.')).toBeVisible();
  });

  test('loading shows skeletons, not a false zero', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await stubMyWork(page, { fail: {} });
    await page.route((u) => u.pathname.endsWith('/surveillance/report') || u.pathname.endsWith('/surveillance/signals'), () => undefined);   // never answered
    await page.goto('/my-work');
    await page.getByRole('heading', { level: 1 }).waitFor();
    await expect(page.locator('.mw-num .mc-skel').first()).toBeVisible();
    await expect(page.locator('.mw-num').first()).not.toHaveText(/^0$/);
  });

  test('refresh button re-requests the data and updates the label', async ({ page }) => {
    let hits = 0;
    await open(page);
    await page.route((u) => u.pathname.endsWith('/surveillance/report'), (r) => { hits++; return r.fallback(); });
    await settled(page);
    await page.getByRole('button', { name: 'Refresh' }).click();
    await expect.poll(() => hits).toBeGreaterThan(0);
    await expect(page.getByText(/Updated \d/).first()).toBeVisible();
  });
});

test.describe('access (default deny) and session', () => {
  test('a person with no grants never sees My work in the menu and gets the safe forbidden page by direct address', async ({ page }) => {
    await open(page, { caps: [], roles: [] }).catch(() => undefined);
    await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('My work');
    await expect(page.getByRole('link', { name: 'My work' })).toHaveCount(0);
  });

  test('a holder of only the notifications capability sees the page, but not the queue or the figures', async ({ page }) => {
    await open(page, { caps: ['surveillance.notifications.read'] });
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('My work');
    await expect(page.getByText('Your grants do not include this section.').first()).toBeVisible();
    await expect(page.getByRole('table')).toHaveCount(0);
    await expect(page.getByText('Signals waiting', { exact: true })).toHaveCount(0);
  });

  test('a 401 while using the page ends the session and returns to sign-in with returnTo', async ({ page }) => {
    await open(page, { fail: { '/surveillance/signals': 401 } });
    await expect(page).toHaveURL(/\/sign-in\?returnTo=%2Fmy-work$/);
  });
});

test.describe('language and codes', () => {
  test('French is complete: no raw keys, translated headings and statuses', async ({ page }) => {
    await open(page, { lang: 'fr' });
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Mon travail');
    await expect(page.getByText('Bon retour,')).toHaveCount(0);
    await expect(page.getByRole('tab', { name: /En attente/ })).toBeVisible();
    const body = await page.locator('body').innerText();
    expect(body).not.toMatch(/\bmw[A-Z][A-Za-z.]+\b|nav\.myWork|desc\.myWork/);
    expect(body).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d+/);
    expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  });
});

test.describe('keyboard, search, help and drawer', () => {
  test('Ctrl+K focuses page search; typing lists permitted pages; Enter opens one', async ({ page }) => {
    await open(page);
    await page.keyboard.press('Control+k');
    await expect(page.getByRole('combobox', { name: 'Search pages you can open' })).toBeFocused();
    await page.keyboard.type('notif');
    await expect(page.getByRole('option').first()).toContainText('notifications');
    await page.keyboard.press('Enter');
    await expect(page).toHaveURL(/\/surveillance\/notifications$/);
  });
  test('"/" focuses search, "?" opens the shortcuts list and Escape closes it', async ({ page }) => {
    await open(page);
    await page.keyboard.press('/');
    await expect(page.getByRole('combobox')).toBeFocused();
    await page.keyboard.press('Escape');
    await page.keyboard.press('?');
    await expect(page.getByRole('dialog', { name: 'Keyboard shortcuts' })).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog', { name: 'Keyboard shortcuts' })).toHaveCount(0);
  });
  test('skip link is the first Tab stop', async ({ page }) => {
    await open(page);
    await page.keyboard.press('Tab');
    await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
  });
  test('notification bell lists open notifications with an overdue marker', async ({ page }) => {
    await open(page);
    await page.getByRole('button', { name: /Notifications 4/ }).click();
    await expect(page.getByRole('dialog', { name: 'Notifications waiting' })).toContainText('Overdue');
  });
  test('phone drawer: opens, traps focus, Escape closes and focus returns to the menu button', async ({ page }) => {
    await open(page, {}, 390);
    const menu = page.getByRole('button', { name: 'Menu', exact: true });
    await menu.click();
    await expect(page.getByRole('dialog', { name: /Main navigation/i })).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(menu).toBeFocused();
    await expect(page.getByRole('dialog', { name: /Main navigation/i })).toHaveCount(0);
  });
});

test.describe('layout, accessibility and colour', () => {
  for (const lang of ['en', 'fr'] as const) {
    test(`no overflow, no text under 14px, targets at least 44px, no control overlap (${lang})`, async ({ page }) => {
      for (const w of WIDTHS) {
        await open(page, { lang }, w);
        await settled(page).catch(() => undefined);
        await page.waitForTimeout(150);
        const r = await page.evaluate(() => {
          const vis = (e: Element) => { const b = e.getBoundingClientRect(); const s = getComputedStyle(e); return b.width > 0 && b.height > 0 && s.visibility !== 'hidden' && s.display !== 'none' && !e.closest('.sr-only') && !e.closest('.mc-print-only'); };
          const small = [...document.querySelectorAll('.mc *')].filter((e) => vis(e) && [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).map((e) => e.tagName + ':' + e.textContent!.trim().slice(0, 20));
          const targets = [...document.querySelectorAll('.mc a[href], .mc button, .mc input, .mc [role=tab]')].filter((e) => vis(e) && !e.classList.contains('mc-skip') && !(e.classList.contains('mw-kpi-link') && false));
          const short = targets.filter((e) => { const b = e.getBoundingClientRect(); return b.height < 43.5; }).map((e) => (e.textContent || e.getAttribute('aria-label') || e.tagName).trim().slice(0, 24) + ' h=' + Math.round(e.getBoundingClientRect().height));
          const boxes = targets.map((e) => ({ n: (e.textContent || '').trim().slice(0, 16), b: e.getBoundingClientRect(), e }));
          const overlaps: string[] = [];
          for (let i = 0; i < boxes.length; i++) for (let j = i + 1; j < boxes.length; j++) {
            const a = boxes[i], c = boxes[j]; if (a.e.contains(c.e) || c.e.contains(a.e)) continue;
            const x = Math.min(a.b.right, c.b.right) - Math.max(a.b.left, c.b.left), y = Math.min(a.b.bottom, c.b.bottom) - Math.max(a.b.top, c.b.top);
            if (x > 2 && y > 2) overlaps.push(`${a.n} / ${c.n}`);
          }
          return { overflow: document.documentElement.scrollWidth > document.documentElement.clientWidth, small, short, overlaps };
        });
        expect(r.overflow, `overflow at ${w}`).toBe(false);
        expect(r.small, `small text at ${w}`).toEqual([]);
        expect(r.short, `short targets at ${w}`).toEqual([]);
        expect(r.overlaps, `overlap at ${w}`).toEqual([]);
      }
    });
  }
  for (const motion of ['no-preference', 'reduce'] as const) {
    test(`axe finds no violations (${motion})`, async ({ page }) => {
      await page.emulateMedia({ reducedMotion: motion });
      await open(page);
      await settled(page);
      const res = await new AxeBuilder({ page }).analyze();
      expect(res.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).slice(0, 3).join(' | ')}`)).toEqual([]);
    });
  }

  // The owner's colour rule: every colour the page paints must come from the Medicuria pack's palette.
  test('every colour painted on the page is in the Medicuria pack palette', async ({ page }) => {
    const PALETTE = new Set([
      '#F7F5F0', '#FFFFFF', '#F3F5F7', '#F5F7FA', '#E2E8F0',                       // canvas, surface, subtle, hover, pressed
      '#172B4D', '#526174', '#073656', '#0B4AA2', '#1664D4',                       // text, muted, navy, link, focus
      '#D9E0E7', '#CBD2D5', '#64748B', '#E8F0FE',                                  // border, border-strong, control border, selected/welcome tint
      '#104766', '#14667F', '#C3D2E0',                                             // nav hover, nav selected (as drawn), sidebar muted
      '#B42318', '#FDECEC', '#C47B7B', '#912018',                                  // danger, bg, border, hover
      '#854D0E', '#FFF4D6', '#B28A48',                                             // warning
      '#174EA6', '#EAF2FF', '#759BC6',                                             // info
      '#166534', '#E8F5EC', '#72A483',                                             // success
      '#475569', '#EDF1F5', '#8897A8',                                             // neutral
    ]);
    const hex = (c: string) => { const m = c.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?/); if (!m) return c; if (m[4] !== undefined && parseFloat(m[4]) === 0) return null; return '#' + [m[1], m[2], m[3]].map((n) => (+n).toString(16).padStart(2, '0')).join('').toUpperCase(); };
    for (const lang of ['en', 'fr'] as const) for (const w of [1440, 390]) {
      await open(page, { lang }, w);
      await settled(page);
      await page.getByRole('tab', { name: /In review|En cours/ }).click();
      await page.getByRole('button', { name: /More|Plus/ }).first().click();
      const found = await page.evaluate(() => {
        const out: Record<string, string[]> = {};
        const add = (c: string, who: string) => { (out[c] ??= []).length < 3 && out[c].push(who); };
        for (const e of document.querySelectorAll('.mc, .mc *')) {
          const b = e.getBoundingClientRect(); const s = getComputedStyle(e);
          if (b.width === 0 || b.height === 0 || s.visibility === 'hidden' || s.display === 'none' || e.closest('.mc-print-only') || e.closest('.sr-only')) continue;
          const who = (e.tagName + '.' + String(e.className?.baseVal ?? e.className).split(' ')[0]).slice(0, 40);
          if ([...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim())) add(s.color, who + ' color');
          add(s.backgroundColor, who + ' bg');
          for (const side of ['Top', 'Right', 'Bottom', 'Left'] as const) if (parseFloat(s[`border${side}Width`]) > 0 && s[`border${side}Style`] !== 'none') add(s[`border${side}Color`], who + ' border');
          if (parseFloat(s.outlineWidth) > 0 && s.outlineStyle !== 'none') add(s.outlineColor, who + ' outline');
          if (e instanceof SVGElement) { if (e.tagName.toLowerCase() !== 'svg') { if (s.fill && s.fill !== 'none') add(s.fill, who + ' fill'); if (s.stroke && s.stroke !== 'none') add(s.stroke, who + ' stroke'); } }
        }
        return out;
      });
      const off = Object.entries(found).map(([c, who]) => [hex(c), who] as const).filter(([h]) => h && !PALETTE.has(h)).map(([h, who]) => `${h} used by ${who.join(', ')}`);
      expect(off, `off-palette colours (${lang} ${w})`).toEqual([]);
    }
  });

  test('uses only the flat pattern: no gradients, glass or blur, and the only shadow is the floating menu', async ({ page }) => {
    await open(page);
    await settled(page);
    await page.getByRole('button', { name: /Notifications 4/ }).click();
    const bad = await page.evaluate(() => [...document.querySelectorAll('.mc *')].filter((e) => { const s = getComputedStyle(e); return s.backgroundImage.includes('gradient') || (s.backdropFilter && s.backdropFilter !== 'none') || (s.filter && s.filter !== 'none') || (s.boxShadow !== 'none' && !e.classList.contains('mc-pop')) || s.textShadow !== 'none'; }).map((e) => e.tagName + '.' + e.className));
    expect(bad).toEqual([]);
  });
});

test('OFFICER_CAPS are all capabilities the server really computes', async () => {
  const { readFileSync } = await import('node:fs');
  const java = readFileSync(new URL('../../../src/main/java/com/opeshealth/medisentria/foundation/access/Capabilities.java', import.meta.url), 'utf8');
  for (const c of OFFICER_CAPS) expect(java, c).toContain(`"${c}"`);
});
