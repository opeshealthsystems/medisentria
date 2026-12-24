import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Public landing page and sign-in family. The API is stubbed: browser behaviour only, not authorisation.
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const WIDTHS = [360, 390, 768, 1024, 1280, 1440];
const stub = async (page: Page, caps: string[]) => {
  await page.route(() => true, (r) => {
    const t = r.request().resourceType();
    if (t !== 'fetch' && t !== 'xhr') return r.fallback();
    return /\/access\/me$/.test(new URL(r.request().url()).pathname) ? r.fulfill({ json: { subject: 'tester', roles: [], capabilities: caps } }) : r.fulfill({ json: [] });
  });
};
const signIn = async (page: Page) => {
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await page.getByRole('button', { name: /continue/i }).click();
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
};
const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
const smallText = (page: Page) => page.evaluate(() => [...document.querySelectorAll('body *')].filter((e) => [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()) && parseFloat(getComputedStyle(e).fontSize) < 14).map((e) => e.tagName));

test('signed-out visitors see the public landing page at /, with a clear sign-in action', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/\/$/);
  await expect(page.getByRole('heading', { level: 1 })).toContainText('One national picture');
  // Pilot status is stated in the first screen (the hero label) and in full in the footer; neither claim may disappear.
  await expect(page.getByRole('main').getByText(/pilot/i).first()).toBeVisible();
  await expect(page.getByRole('contentinfo')).toContainText(/pilot.*synthetic test data.*not yet been approved for national release/i);
  await page.getByRole('link', { name: 'Sign in to your workspace' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
  await expect(page).toHaveTitle(/Sign in/);
});

test('landing page is fully available in French and shows no module codes', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'FR' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toContainText('Une vue nationale');
  expect(await page.evaluate(() => document.documentElement.lang)).toBe('fr');
  const text = await page.locator('body').innerText();
  expect(text).not.toMatch(/\b(CORE|MS|MF)[-_ ]?\d+/);
  await page.getByRole('link', { name: 'Accéder à votre espace' }).click();
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Connexion');
});

const layoutProblems = (page: Page) => page.evaluate(() => {
  const out: string[] = [];
  const vis = (e: Element) => { const r = e.getBoundingClientRect(); const c = getComputedStyle(e); return r.width > 0 && r.height > 0 && c.visibility !== 'hidden' && c.display !== 'none'; };
  const ctl = [...document.querySelectorAll('a[href], button, input, select, textarea')].filter((e) => vis(e) && !e.closest('.skip'));
  for (const e of ctl) { const r = e.getBoundingClientRect(); if (r.height < 43.5) out.push(`short target ${e.tagName} "${(e.textContent ?? '').trim().slice(0, 24)}" h=${Math.round(r.height)}`); }
  for (let i = 0; i < ctl.length; i++) for (let j = i + 1; j < ctl.length; j++) {
    if (ctl[i].contains(ctl[j]) || ctl[j].contains(ctl[i])) continue;
    const a = ctl[i].getBoundingClientRect(), b = ctl[j].getBoundingClientRect();
    if (a.left < b.right - 1 && b.left < a.right - 1 && a.top < b.bottom - 1 && b.top < a.bottom - 1) out.push(`overlap "${(ctl[i].textContent ?? '').trim().slice(0, 20)}" / "${(ctl[j].textContent ?? '').trim().slice(0, 20)}"`);
  }
  return out;
});

for (const lang of ['en', 'fr'] as const) {
  test(`landing and sign-in: no overflow, small text, overlap or small targets at every width (${lang})`, async ({ page }) => {
    await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
    for (const w of WIDTHS) {
      await page.setViewportSize({ width: w, height: 900 });
      for (const path of ['/', '/sign-in']) {
        await page.goto(path);
        expect(await noOverflow(page), `${path} overflows at ${w}`).toBe(true);
        expect(await smallText(page), `${path} has small text at ${w}`).toEqual([]);
        expect(await layoutProblems(page), `${path} layout at ${w}`).toEqual([]);
      }
    }
  });
}

for (const motion of ['no-preference', 'reduce'] as const) {
  test(`landing and sign-in have no accessibility violations (motion: ${motion})`, async ({ browser }) => {
    const ctx = await browser.newContext({ reducedMotion: motion });
    const page = await ctx.newPage();
    for (const path of ['/', '/sign-in']) {
      await page.goto(path);
      await page.waitForTimeout(motion === 'reduce' ? 200 : 2500); // let entrance animations settle
      const results = await new AxeBuilder({ page }).analyze();
      expect(results.violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(' ')}`), path).toEqual([]);
    }
    await ctx.close();
  });
}

test('an installation does not offer the demonstration app', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await expect(page.locator('a[href$=".apk"], a[href$="#mobile-app"], #mobile-app')).toHaveCount(0);
});

test('keyboard: skip link is first, Sign in is reachable by Tab, and focus is visible', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('link', { name: 'Skip to main content' }).waitFor();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused();
  let reached = false;
  for (let i = 0; i < 12 && !reached; i++) {
    await page.keyboard.press('Tab');
    const name = await page.evaluate(() => (document.activeElement as HTMLElement)?.textContent?.trim() ?? '');
    if (name === 'Sign in') {
      reached = true;
      const outline = await page.evaluate(() => { const c = getComputedStyle(document.activeElement!); return { w: parseFloat(c.outlineWidth), s: c.outlineStyle }; });
      expect(outline.s).not.toBe('none');
      expect(outline.w).toBeGreaterThanOrEqual(2);
    }
  }
  expect(reached).toBe(true);
});

test("'/' for a signed-in person still goes to the overview", async ({ page }) => {
  await stub(page, ['audit-trail.read']);
  await signIn(page);
  await page.goto('/');
  await expect(page).toHaveURL(/\/(overview|audit-trail)/);
});

// PARTIAL: the re-verify prompt (StepUpPrompt) renders only when an identity provider is configured (VITE_OIDC_ISSUER),
// which the stubbed build (token sign-in) does not set, so it is not covered here; covered by helper unit tests and OIDC dev-server screenshots.

test('an ended session returns to sign-in with a plain session-ended message', async ({ page }) => {
  await page.addInitScript(() => sessionStorage.setItem('medisentria.notice', 'sessionEnded'));
  await page.goto('/sign-in');
  await expect(page.getByText('Your session has ended or is no longer valid. Please sign in again.')).toBeVisible();
  await expect(page.getByRole('heading', { level: 1 })).toHaveCount(1);
});

test('the sign-in page links back to the public site and to request access', async ({ page }) => {
  await page.goto('/sign-in');
  await expect(page.locator('main').getByRole('link', { name: /home|accueil/i }).first()).toBeVisible();
  await expect(page.getByRole('link', { name: /request access|demander un acc[eè]s/i }).first()).toBeVisible();
});

test('test-only token box is labelled as test only', async ({ page }) => {
  await page.goto('/sign-in');
  await expect(page.getByText('Test only', { exact: true })).toBeVisible();
});

test('sign-out shows a confirmation on the sign-in page and no session-ended message', async ({ page }) => {
  await stub(page, ['audit-trail.read']);
  await signIn(page);
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
  await expect(page.getByText('You have signed out.')).toBeVisible();
  await expect(page.getByText('Your session has ended')).toHaveCount(0);
});

test('a person with no active role sees a clear no-access page with next steps', async ({ page }) => {
  await stub(page, []);
  await signIn(page);
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('No access has been granted yet');
  await expect(page.getByText('Ask your organisation administrator')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Manage my account' })).toBeVisible();
});
