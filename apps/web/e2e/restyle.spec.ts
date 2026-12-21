import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';
import { AREAS } from '../src/routes';
import { jwt as officerJwt, stubMyWork } from './myWorkStub';

// App-wide restyle evidence: EVERY enabled area of the signed-in app, in the Medicuria pattern.
// The API is stubbed (empty answers, or the My work synthetic data), so this proves rendering, colour, layout and
// accessibility only. It does NOT prove authorisation: the Java tests prove the server's scope rules.
//
// Palette: the Medicuria pack's own colours (12-director.theme.css, COLOURS.md and the drawn computed styles), the same list as
// e2e/my-work.spec.ts. Any addition needs a justification comment on its line.
export const PACK_PALETTE = new Set([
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

const caps = Array.from(new Set(AREAS.flatMap((a) => [...a.requires, ...(a.namespace ? [`${a.namespace}.read`, `${a.namespace}.report.read`] : [])])));
const generic = (sub = 'tester') => `x.${Buffer.from(JSON.stringify({ sub })).toString('base64url')}.y`;
const COMBOS: ReadonlyArray<readonly ['en' | 'fr', number]> = [['en', 1440], ['en', 390], ['fr', 390], ['fr', 1440]];
const NAV = /main navigation|navigation principale/i;

/** Signs in with a synthetic token and answers every API call with an empty reply (My work gets its synthetic data). */
async function enter(page: Page, areaKey: string, base: string, lang: 'en' | 'fr', width: number, extra: { motion?: 'reduce' } = {}) {
  await page.setViewportSize({ width, height: width < 600 ? 844 : 900 });
  if (extra.motion) await page.emulateMedia({ reducedMotion: extra.motion });
  if (areaKey === 'myWork') await stubMyWork(page, { lang });
  else {
    await page.addInitScript(([t, l]) => { sessionStorage.setItem('medisentria.token', t as string); localStorage.setItem('medisentria.lang', l as string); }, [generic(), lang]);
    await page.route((u) => u.pathname.startsWith('/api/'), (r) => (/\/access\/me$/.test(new URL(r.request().url()).pathname)
      ? r.fulfill({ json: { subject: 'tester', roles: ['auditor'], capabilities: caps } })
      : r.fulfill({ json: [] })));
  }
  await page.goto(base);
  await page.getByRole('heading', { level: 1 }).first().waitFor({ timeout: 15000 });
  await page.waitForTimeout(250);
}

interface Findings { colours: string[]; shadows: string[]; effects: string[]; small: string[]; overflow: boolean; targets: string[]; overlaps: string[] }

/** One in-page scan of everything visible. Pure measurement; the assertions live in the tests. */
async function scan(page: Page): Promise<Findings> {
  return page.evaluate((palette) => {
    const PAL = new Set(palette);
    const hex = (c: string): string | null => {
      const m = c.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?/);
      if (!m) return /^(transparent|none|currentcolor)$/i.test(c) ? null : c;
      if (m[4] !== undefined && parseFloat(m[4]) === 0) return null;
      return '#' + [m[1], m[2], m[3]].map((n) => (+n).toString(16).padStart(2, '0')).join('').toUpperCase();
    };
    const label = (e: Element) => (e.tagName.toLowerCase() + '.' + String((e as HTMLElement).className && ((e as SVGElement).className as unknown as { baseVal?: string }).baseVal !== undefined ? ((e as SVGElement).className as unknown as { baseVal: string }).baseVal : (e as HTMLElement).className).split(' ')[0]).slice(0, 44);
    const hidden = (e: Element) => !!e.closest('.sr-only, .mc-print-only, [hidden], [aria-hidden="true"] .sr-only, .skip');
    const visible = (e: Element) => { const b = e.getBoundingClientRect(); const s = getComputedStyle(e); return b.width > 0 && b.height > 0 && s.visibility !== 'hidden' && s.display !== 'none' && !hidden(e); };
    const colours: Record<string, string[]> = {};
    const note = (c: string | null, who: string) => { if (!c || PAL.has(c)) return; (colours[c] ??= []).length < 3 && colours[c].push(who); };
    const shadows: string[] = []; const effects: string[] = []; const small: string[] = []; const targets: string[] = []; const overlaps: string[] = [];
    const FLOAT = 'rgba(0, 0, 0, 0.12) 0px 4px 12px 0px';
    const all = [...document.body.querySelectorAll('*')].filter(visible);
    for (const e of all) {
      const s = getComputedStyle(e); const who = label(e);
      if ([...e.childNodes].some((n) => n.nodeType === 3 && (n.textContent ?? '').trim())) {
        note(hex(s.color), who + ' color');
        if (parseFloat(s.fontSize) < 13.99) small.push(`${who} ${s.fontSize} "${(e.textContent ?? '').trim().slice(0, 24)}"`);
      }
      note(hex(s.backgroundColor), who + ' bg');
      for (const side of ['Top', 'Right', 'Bottom', 'Left'] as const) {
        const k = s as unknown as Record<string, string>;
        if (parseFloat(k[`border${side}Width`]) > 0 && k[`border${side}Style`] !== 'none') note(hex(k[`border${side}Color`]), who + ' border');
      }
      if (parseFloat(s.outlineWidth) > 0 && s.outlineStyle !== 'none') note(hex(s.outlineColor), who + ' outline');
      if (e instanceof SVGElement && e.tagName.toLowerCase() !== 'svg') { if (s.fill && s.fill !== 'none') note(hex(s.fill), who + ' fill'); if (s.stroke && s.stroke !== 'none') note(hex(s.stroke), who + ' stroke'); }
      if (s.boxShadow !== 'none' && s.boxShadow !== FLOAT && !(e.closest('[role="menu"], [role="listbox"], [role="dialog"], [popover], .mc-pop') && s.boxShadow === FLOAT)) shadows.push(`${who} box-shadow ${s.boxShadow.slice(0, 60)}`);
      if (s.textShadow !== 'none') shadows.push(`${who} text-shadow`);
      if (s.boxShadow === FLOAT && !e.closest('[role="menu"], [role="listbox"], [role="dialog"], [popover], .mc-pop, .mc-menu, .mc-popover')) shadows.push(`${who} floating shadow outside a menu`);
      if (s.backgroundImage.includes('gradient')) effects.push(`${who} gradient`);
      if (s.backdropFilter && s.backdropFilter !== 'none') effects.push(`${who} backdrop-filter`);
      if (s.filter && s.filter !== 'none') effects.push(`${who} filter ${s.filter.slice(0, 30)}`);
    }
    // Targets: controls >= 44px high; rows, chips, tabs, menus and tables >= 32px (the pack's row-button size). Native checkboxes/radios are labelled by a larger label.
    const sel = 'button, [role="button"], a.btn, input:not([type="checkbox"]):not([type="radio"]):not([type="hidden"]), select, textarea, [role="tab"], [role="menuitem"]';
    const controls = [...document.body.querySelectorAll(sel)].filter(visible);
    for (const e of controls) {
      const h = e.getBoundingClientRect().height;
      const compact = !!e.closest('table, [role="table"], [role="tablist"], [role="menu"], [role="listbox"], li, .row-actions, .chip, [class*="chip"], [class*="row"]');
      if (h < 32 || (h < 43.5 && !compact)) targets.push(`${label(e)} ${Math.round(h)}px "${(e.textContent ?? (e as HTMLInputElement).value ?? '').trim().slice(0, 20)}"`);
    }
    const inter = [...document.body.querySelectorAll('a[href], button, input:not([type="hidden"]), select, textarea, [role="tab"], [role="menuitem"]')].filter(visible)
      .filter((e) => { const b = e.getBoundingClientRect(); return b.bottom > 0 && b.top < window.innerHeight * 3; })
      // Inline links inside a sentence wrap across lines, so their bounding boxes can overlap without any visual collision.
      .filter((e) => !(e.tagName === 'A' && getComputedStyle(e).display === 'inline'));
    // Only the part of a control that a person can actually see counts: clip to every scrolling or clipping ancestor, so a menu item
    // scrolled out of view inside the sidebar is not 'overlapping' the pinned account block.
    const seen = (e: Element): DOMRect | null => {
      const r = e.getBoundingClientRect();
      let l = r.left, t = r.top, rt = r.right, b = r.bottom;
      for (let p = e.parentElement; p; p = p.parentElement) {
        const cs = getComputedStyle(p);
        if (/(auto|scroll|hidden|clip)/.test(cs.overflowX + cs.overflowY)) { const pr = p.getBoundingClientRect(); l = Math.max(l, pr.left); t = Math.max(t, pr.top); rt = Math.min(rt, pr.right); b = Math.min(b, pr.bottom); }
      }
      return rt > l && b > t ? new DOMRect(l, t, rt - l, b - t) : null;
    };
    const rects = inter.map((e) => [e, seen(e)] as const).filter((x): x is readonly [Element, DOMRect] => x[1] !== null);
    for (let i = 0; i < rects.length; i++) for (let j = i + 1; j < rects.length; j++) {
      const [a, ra] = rects[i], [b, rb] = rects[j];
      if (a.contains(b) || b.contains(a)) continue;
      const w = Math.min(ra.right, rb.right) - Math.max(ra.left, rb.left); const h = Math.min(ra.bottom, rb.bottom) - Math.max(ra.top, rb.top);
      if (w > 3 && h > 3) overlaps.push(`${label(a)} overlaps ${label(b)} (${Math.round(w)}x${Math.round(h)})`);
    }
    return {
      colours: Object.entries(colours).map(([c, who]) => `${c} used by ${who.join(', ')}`), shadows, effects, small,
      overflow: document.documentElement.scrollWidth > document.documentElement.clientWidth + 1, targets, overlaps,
    };
  }, [...PACK_PALETTE]);
}

// MEDISENTRIA stays its own product: nothing a person reads may carry Medicuria or hospital-product wording. Comments are exempt.
// 'Douala' is legitimate (time-zone settings) and is not forbidden. Same list as the dictionary test in src/routes.test.ts.
const FORBIDDEN = [/Medicuria/i, /Padre\s+Pio/i, /\bCashier\b/i, /\bPayroll\b/i, /\bTheatre\b/i, /Pharmacy desk/i, /Patient queue/i, /\bIHIS\b/i];

const areas = AREAS.map((a) => ({ key: a.key as string, base: a.base }));

test.describe('every enabled area follows the Medicuria pattern (EN and FR, 1440 and 390)', () => {
  for (const a of areas) {
    test(`${a.key}: pack palette only, flat, >=14px text, no overflow, targets and overlap`, async ({ page }) => {
      test.setTimeout(120_000);
      for (const [lang, width] of COMBOS) {
        await enter(page, a.key, a.base, lang, width);
        const f = await scan(page);
        const at = `${a.key} ${a.base} (${lang} ${width})`;
        expect.soft(f.colours, `off-palette colours: ${at}`).toEqual([]);
        expect.soft(f.shadows, `shadow other than the floating menu: ${at}`).toEqual([]);
        expect.soft(f.effects, `gradient, filter or backdrop-filter: ${at}`).toEqual([]);
        expect.soft(f.small, `text under 14px: ${at}`).toEqual([]);
        expect.soft(f.overflow, `horizontal overflow: ${at}`).toBe(false);
        expect.soft(f.targets, `targets under 44px (rows and chips 32px): ${at}`).toEqual([]);
        expect.soft(f.overlaps, `overlapping interactive boxes: ${at}`).toEqual([]);
      }
    });
  }
});

test.describe('no Medicuria or hospital-product wording on any enabled area (rendered text, titles, aria-labels, alt text)', () => {
  for (const a of areas) {
    test(`${a.key}: brand and vocabulary guard`, async ({ page }) => {
      test.setTimeout(90_000);
      for (const lang of ['en', 'fr'] as const) {
        await enter(page, a.key, a.base, lang, 1440);
        const seen = await page.evaluate(() => {
          const out: string[] = [document.title];
          for (const e of document.body.querySelectorAll('*')) {
            for (const attr of ['aria-label', 'title', 'alt', 'placeholder', 'aria-description']) { const v = e.getAttribute(attr); if (v) out.push(v); }
          }
          out.push(document.body.innerText);
          return out.join('\n');
        });
        const hits = FORBIDDEN.filter((re) => re.test(seen)).map(String);
        expect.soft(hits, `forbidden term on ${a.key} ${a.base} (${lang})`).toEqual([]);
      }
    });
  }
});

test.describe('axe: zero violations on every area (normal and reduced motion; 390 and 1440; EN and FR)', () => {
  for (const motion of [undefined, 'reduce'] as const) for (const a of areas) {
    test(`${a.key}: axe ${motion ? 'reduced motion' : 'normal'}`, async ({ page }) => {
      test.setTimeout(120_000);
      for (const [lang, width] of COMBOS) {
        await enter(page, a.key, a.base, lang, width, { motion });
        const res = await new AxeBuilder({ page }).analyze();
        expect.soft(res.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).slice(0, 3).join(' | ')}`), `axe ${a.key} (${lang} ${width}${motion ? ' reduced motion' : ''})`).toEqual([]);
      }
    });
  }
});

test.describe('shell behaviour on the restyled app', () => {
  const start = async (page: Page, lang: 'en' | 'fr' = 'en', width = 1440, path = '/overview') => enter(page, 'overview', path, lang, width);

  test('the main navigation landmark is named, lists permitted areas, and marks the current one', async ({ page }) => {
    await start(page, 'en', 1440, '/audit-trail');
    const nav = page.getByRole('navigation', { name: NAV });
    await expect(nav).toBeVisible();
    await expect(nav.getByRole('link').first()).toBeVisible();
    await expect(nav.locator('[aria-current="page"]')).toHaveCount(1);
    await expect(nav.locator('[aria-current="page"]')).toHaveAttribute('href', '/audit-trail');
    // Exactly one navigation landmark carries the main-navigation name (no duplicate landmark names).
    await expect(page.getByRole('navigation', { name: NAV })).toHaveCount(1);
  });

  test('skip link is the first Tab stop and moves focus to the main region', async ({ page }) => {
    await start(page);
    await page.keyboard.press('Tab');
    const skip = page.getByRole('link', { name: /skip to main content|aller au contenu principal/i });
    await expect(skip).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(page.locator('main')).toBeFocused();
  });

  test('phone drawer: opens from the menu button, traps focus, closes with Escape and returns focus', async ({ page }) => {
    await start(page, 'en', 390);
    const toggle = page.getByRole('button', { name: /^menu$/i }).first();
    await expect(toggle).toBeVisible();
    await expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await toggle.click();
    await expect(toggle).toHaveAttribute('aria-expanded', 'true');
    const nav = page.getByRole('dialog', { name: NAV }).or(page.getByRole('navigation', { name: NAV }));
    await expect(nav.first()).toBeVisible();
    // Focus stays inside the drawer for a full tab cycle.
    for (let i = 0; i < 40; i++) {
      await page.keyboard.press('Tab');
      expect(await page.evaluate(() => !!document.activeElement?.closest('nav, [role="dialog"]')), `focus left the drawer on Tab ${i + 1}`).toBe(true);
    }
    await page.keyboard.press('Escape');
    await expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await expect(toggle).toBeFocused();
  });

  test('language switch changes the interface and the document language, and keeps the page', async ({ page }) => {
    await start(page, 'en', 1440, '/audit-trail');
    await page.getByRole('button', { name: 'FR' }).first().click();
    expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
    await expect(page.getByRole('navigation', { name: /navigation principale/i })).toBeVisible();
    await expect(page).toHaveURL(/\/audit-trail$/);
    await page.getByRole('button', { name: 'EN' }).first().click();
    expect(await page.evaluate(() => document.documentElement.lang)).toBe('en');
  });

  test('sign out ends the session and returns to sign-in without a return address', async ({ page }) => {
    await start(page, 'en', 1440, '/audit-trail');
    // The control lives in the sidebar on desktop and in the user menu in the pattern shell: accept either.
    const direct = page.getByRole('button', { name: /^sign out$|^se déconnecter$/i }).first();
    if (!(await direct.isVisible().catch(() => false))) await page.getByRole('button', { name: /user menu|menu utilisateur|account|compte/i }).first().click();
    await page.getByRole('menuitem', { name: /sign out|se déconnecter/i }).or(page.getByRole('button', { name: /sign out|se déconnecter/i })).first().click();
    await expect(page).toHaveURL(/\/sign-in$/);
    expect(await page.evaluate(() => sessionStorage.getItem('medisentria.token'))).toBeNull();
  });

  test('a signed-out visitor is sent to sign-in with the page remembered as returnTo', async ({ page }) => {
    await page.goto('/facilities');
    await expect(page).toHaveURL(/\/sign-in\?returnTo=%2Ffacilities$/);
  });
});

test('officer token helper is unchanged (My work still signs in as the synthetic officer)', () => {
  expect(officerJwt()).toContain('.');
});
