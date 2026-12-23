import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { calls, CENTRE, CERT, citizen, jwt, JUNIOR, overview, PAGES, TALK } from './citizenStub';

// The citizen app on phones (invented family, stubbed API). The same journey against the real server is in e2e-real.
test.use({ viewport: { width: 390, height: 844 } });
const sent = (path: string) => calls.filter((c) => c.method === 'POST' && c.path.endsWith(path)).map((c) => c.body as Record<string, unknown>);

/** What a phone user would call sloppy: sideways scrolling, tiny text, small or overlapping targets, cut-off words. */
const sloppy = (page: Page) => page.evaluate(() => {
  const out: string[] = [], root = document.querySelector('.ca')!, seen = (e: Element) => { const r = e.getBoundingClientRect(); return r.width > 0 && r.height > 0 && !e.closest('.sr-only, dialog:not([open])'); };
  for (const e of root.querySelectorAll<HTMLElement>('*')) {
    if (!seen(e) || e.closest('.cert-seal svg, .cert-phone__line')) continue;
    const text = [...e.childNodes].some((n) => n.nodeType === 3 && n.textContent!.trim()), r = e.getBoundingClientRect(), id = `${e.tagName} "${(e.textContent ?? '').trim().slice(0, 24)}"`;
    if (text && parseFloat(getComputedStyle(e).fontSize) < 14) out.push(`small text ${id}`);
    if (text && !(e instanceof SVGElement) && (r.left < 0 || r.right > innerWidth + 0.5) && !e.closest('.cert-phone')) out.push(`outside ${id}`);
    if (text && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).overflowX !== 'visible' && e.tagName !== 'TEXTAREA') out.push(`cut ${id}`);
  }
  const main = root.querySelector('.ca-main')!; if (main.scrollWidth > main.clientWidth) out.push(`sideways ${main.scrollWidth}`);
  const hit = [...root.querySelectorAll<HTMLElement>('a, button, input, select, textarea')].filter(seen).map((e) => ({ e, r: (e.matches('[type=radio]') ? e.closest('label')! : e).getBoundingClientRect() }));
  for (const { e, r } of hit) if (r.height < 44 && !e.matches('[role=switch]')) out.push(`target ${r.height.toFixed(0)} ${e.textContent?.slice(0, 20)}`);
  for (let i = 0; i < hit.length; i++) for (let j = i + 1; j < hit.length; j++) { const a = hit[i], b = hit[j]; if (a.e.closest('.ca-main') !== b.e.closest('.ca-main') || a.e.contains(b.e)) continue; const w = Math.min(a.r.right, b.r.right) - Math.max(a.r.left, b.r.left), h = Math.min(a.r.bottom, b.r.bottom) - Math.max(a.r.top, b.r.top); if (w > 1 && h > 1) out.push(`overlap ${a.e.textContent?.slice(0, 16)} x ${b.e.textContent?.slice(0, 16)}`); }
  return out;
});
for (const [width, lang] of [[360, 'fr'], [390, 'en'], [430, 'fr']] as const) for (const part of [0, 1]) test(`every page at ${width} in ${lang}, part ${part + 1}: precise, readable and accessible`, async ({ page }) => {
  test.setTimeout(90_000);
  await page.setViewportSize({ width, height: 780 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await citizen(page, { lang });
  const bad: string[] = [];
  for (const [i, p] of PAGES.entries()) {
    if (i % 2 !== part) continue;
    await page.goto(`/my-health${p}`); await expect(page.locator('.ca h1')).toBeVisible(); await expect(page.locator('.ca-wait')).toHaveCount(0);
    bad.push(...(await sloppy(page)).map((x) => `${p}: ${x}`), ...(await new AxeBuilder({ page }).analyze()).violations.map((v) => `${p}: ${v.id} ${v.nodes.slice(0, 2).map((n) => n.target)}`));
  }
  expect(bad).toEqual([]);
});

for (const texts of ['WAITING', 'ON', 'NONE'] as const) test(`text messages, ${texts}: precise, readable and accessible in both languages`, async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 780 }); await page.emulateMedia({ reducedMotion: 'reduce' }); await citizen(page, { texts, lang: 'fr' });
  const bad: string[] = [];
  for (const lang of ['fr', 'en']) for (const p of ['/me/texts', '/me/reminders']) {
    await page.goto('/my-health/me'); await page.evaluate((l) => localStorage.setItem('medisentria.lang', l), lang); await page.goto(`/my-health${p}`); await expect(page.locator('.ca h1')).toBeVisible(); await expect(page.locator('.ca-wait')).toHaveCount(0); await page.waitForLoadState('networkidle');
    bad.push(...(await sloppy(page)).map((x) => `${p}: ${x}`), ...(await new AxeBuilder({ page }).analyze()).violations.map((v) => `${p}: ${v.id} ${v.nodes.slice(0, 2).map((n) => n.target)}`));
  }
  expect(bad).toEqual([]);
});

test('a code links the phone after the person confirms who they are; a wrong code keeps what was typed', async ({ page }) => {
  await citizen(page, { linked: false }); await page.goto('/my-health');
  await page.getByLabel('Code from the health centre').fill('wrong222'); await page.getByLabel('Your date of birth').fill('1994-05-04');
  await page.getByRole('button', { name: 'Continue' }).click(); await expect(page.getByRole('alert')).toContainText('date of birth is not right');
  await page.getByLabel('Code from the health centre').fill('k7m4-q2xd'); await expect(page.getByLabel('Code from the health centre')).toHaveValue('K7M4-Q2XD');
  await page.getByRole('button', { name: 'Continue' }).click(); await expect(page.getByText('Junior Exemple')).toBeVisible();
  await page.getByRole('button', { name: 'Yes, this is me' }).click(); await expect(page.getByRole('heading', { level: 1, name: 'Hello, Amina' })).toBeVisible();
  expect(sent('/link')).toEqual([{ code: 'K7M4Q2XD', birthDate: '1994-05-04' }]);
});
test('home shows what matters and the tabs move between pages, back included', async ({ page }) => {
  await citizen(page); await page.goto('/my-health');
  await page.getByRole('link', { name: /Junior: Five-in-one vaccine, dose 2 is due/ }).click(); await expect(page).toHaveURL(new RegExp(`/family/${JUNIOR}$`));
  await expect(page.getByRole('heading', { level: 1 })).toBeFocused();
  await page.getByRole('button', { name: 'Back' }).click(); await expect(page).toHaveURL(/\/my-health$/);
  const tabs = page.getByRole('navigation', { name: 'App sections' }); await tabs.getByRole('link', { name: 'Vaccines' }).click();
  await expect(tabs.getByRole('link', { name: 'Vaccines' })).toHaveAttribute('aria-current', 'page'); await expect(tabs.getByRole('link', { name: /Messages/ })).toContainText('1');
  await page.getByRole('link', { name: /Yellow fever/ }).first().click(); await expect(page.locator('.cert-phone')).toBeVisible();
});
test('a concern takes three steps, and sending without a name says what that means', async ({ page }) => {
  await citizen(page); await page.goto('/my-health/reports/new');
  await expect(page.getByRole('button', { name: 'Continue' })).toBeDisabled();
  await page.getByText('Many dead birds').click(); await page.getByRole('button', { name: 'Continue' }).click();
  await page.getByLabel('Where exactly?').fill('The lake'); await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByText('Go to the nearest hospital.', { exact: false })).toBeVisible();
  await page.getByText('No, send without my name').click(); await expect(page.getByText('nobody can answer you', { exact: false })).toBeVisible();
  await page.getByRole('button', { name: 'Send report' }).click(); await expect(page.getByRole('status').filter({ hasText: 'Your report was sent' })).toBeVisible(); // the list below may still say that it is loading
  expect(sent('/concerns')[0]).toMatchObject({ kind: 'BIRDS', regionCode: 'R1', place: 'The lake', withMyName: false, details: null });
});
test('a message is written, sent once and shown at once', async ({ page }) => {
  await citizen(page); await page.goto(`/my-health/centres/${CENTRE}`); await page.getByRole('link', { name: 'Send a message' }).click();
  await expect(page.getByLabel('To', { exact: true })).toHaveValue(CENTRE); await page.getByLabel('Message', { exact: true }).fill('Is the centre open on Friday?');
  await page.getByRole('button', { name: 'Send' }).click(); await expect(page).toHaveURL(new RegExp(`/messages/${TALK}$`));
  await page.getByPlaceholder('Write a message').fill('Thank you'); await page.getByRole('button', { name: 'Send' }).click();
  await expect(page.locator('.ca-chat li').last()).toContainText('Thank you'); await expect(page.getByPlaceholder('Write a message')).toHaveValue('');
});
test('blocking a certificate needs a reason and a second yes', async ({ page }) => {
  await citizen(page); await page.goto('/my-health/me/block'); const block = page.locator('.ca-foot').getByRole('button', { name: 'Block this certificate' });
  await expect(block).toBeDisabled(); await page.getByText('I lost my phone or paper').click(); await block.click();
  const sheet = page.getByRole('dialog', { name: 'Block it now?' }); await expect(sheet).toBeVisible(); await page.keyboard.press('Escape'); await expect(sheet).toBeHidden(); expect(sent('/block')).toEqual([]);
  await block.click(); await sheet.getByRole('button', { name: 'Block this certificate' }).click(); await expect(page.getByText('The certificate is blocked')).toBeVisible(); expect(sent('/block')).toEqual([{ reasonCode: 'HOLDER_LOST_IT' }]);
});
test('a certificate is kept only when asked, opens without a connection or sign-in, and signing out removes it', async ({ page }) => {
  await citizen(page); await page.goto(`/my-health/certificates/${CERT}/print`); const kept = () => page.evaluate(() => localStorage.getItem('medisentria.keptCertificates'));
  expect(await kept()).toBeNull(); await page.getByRole('switch', { name: 'Keep on this phone' }).click(); expect(await kept()).toContain('VC-7K4Q-92XD');
  await page.unrouteAll(); await page.route('**/api/v1/**', (r) => r.abort()); await page.goto('/my-health');
  await expect(page.getByRole('alert')).toContainText('No connection'); await page.getByRole('link', { name: /Yellow fever/ }).click(); await expect(page.locator('.cert-phone')).toBeVisible();
  await page.unrouteAll(); await citizen(page); await page.goto('/my-health/me'); await page.getByRole('button', { name: 'Sign out' }).click(); await expect(page).toHaveURL(/sign-in|my-health/); expect(await kept()).toBeNull();
});
test('the page itself opens without any connection once it has been used', async ({ page, context }) => {
  await citizen(page, { signedIn: false }); await page.goto('/my-health'); await page.evaluate(() => navigator.serviceWorker.ready); await page.reload(); await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();
  await context.setOffline(true); await page.reload(); await expect(page.getByRole('heading', { level: 1, name: 'Your vaccines, on your phone' })).toBeVisible();
  expect(await page.evaluate(async () => (await Promise.all((await caches.keys()).map(async (k) => (await (await caches.open(k)).keys()).map((r) => r.url)))).flat().filter((u) => u.includes('/api/')))).toEqual([]);
});
test('a staff account is shown the right door', async ({ page }) => {
  await citizen(page); await page.route('**/api/v1/my-health', (r) => r.fulfill({ status: 403, json: {} })); await page.goto('/my-health');
  await expect(page.getByRole('heading', { level: 1, name: 'This account belongs to staff' })).toBeVisible();
});
test('someone without children, doses or certificates sees what to do, never an empty page', async ({ page }) => {
  await citizen(page, { over: { children: [], certificates: [], unread: 0, me: { ...overview.me, doses: [] } } }); await page.goto('/my-health/vaccines');
  await expect(page.getByText('No certificate yet', { exact: false })).toBeVisible(); await expect(page.getByText('Bring your paper card', { exact: false })).toBeVisible();
  await page.goto('/my-health/family'); await expect(page.getByText('No child linked')).toBeVisible(); await page.goto('/my-health/nothing-here'); await expect(page.getByRole('heading', { level: 1, name: 'This page does not exist' })).toBeVisible();
});

test('the warning that the demonstration server adds never covers the app, and the app says it itself', async ({ page }) => {
  const conf = readFileSync(fileURLToPath(new URL('../../../deploy/demo/server-demo.conf.in', import.meta.url)), 'utf8'), note = conf.match(/<div id="demo-note".*?<\/div>/)![0];
  await citizen(page); await page.route(/\/my-health(\/|$)/, async (r) => { if (r.request().resourceType() !== 'document') return r.fallback(); const a = await r.fetch(); await r.fulfill({ response: a, body: (await a.text()).replace('</body>', `${note}</body>`) }); });
  await page.goto('/about'); await page.goto('/my-health/me/access'); await expect(page.locator('#demo-note')).toBeAttached();
  await expect(page.getByText('Never enter details of a real person.', { exact: false }).first()).toBeVisible();
  await expect(page.getByRole('heading', { level: 1, name: 'Who looked at my record' })).toBeVisible();
  for (const target of [page.getByRole('heading', { level: 1 }), page.getByRole('button', { name: 'Back' })]) expect(await target.evaluate((e) => { const r = e.getBoundingClientRect(), hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2); return e.contains(hit) ? 'reachable' : `under ${hit?.tagName}.${hit?.className} #${hit?.id} at ${r.top}`; })).toBe('reachable');
  await page.getByRole('button', { name: 'Back' }).click();
});
test('no plan a century away and no raw disease code reaches a family', async ({ page }) => {
  await citizen(page); await page.goto(`/my-health/family/${JUNIOR}`); await expect(page.getByText('Measles and rubella, dose 1')).toBeVisible(); await expect(page.getByText(/\b21\d\d\b/)).toHaveCount(0);
  await page.goto('/my-health/area'); await expect(page.getByText('Other monitored disease')).toBeVisible(); await expect(page.getByText('Z99')).toHaveCount(0);
});
test('text messages: the number counts after its code, a wrong code keeps the page, and one tap turns them off', async ({ page }) => {
  await citizen(page); await page.goto('/my-health/me/reminders'); await page.getByRole('link', { name: /Text messages/ }).click();
  await expect(page.getByText('never says a name, an illness or a vaccine', { exact: false })).toBeVisible();
  const number = page.getByLabel('Your mobile number'); await expect(number).toHaveValue('+237 '); await expect(page.getByRole('button', { name: 'Send me a code' })).toBeDisabled();
  await number.fill('+237 670 00 01 23'); await page.getByRole('button', { name: 'Send me a code' }).click(); await expect(page.getByText('ending in 123', { exact: false })).toBeVisible();
  expect(sent('/texts')).toEqual([{ number: '+237 670 00 01 23', language: 'en' }]);
  await page.getByLabel('Code of 6 digits').fill('111111'); await page.getByRole('button', { name: 'Turn on' }).click(); await expect(page.getByRole('alert')).toContainText('the code is not right');
  await page.getByLabel('Code of 6 digits').fill('123456'); await page.getByRole('button', { name: 'Turn on' }).click(); await expect(page.getByRole('status')).toContainText('Text messages are on');
  await page.getByRole('button', { name: 'Turn off' }).click(); await expect(page.getByRole('status')).toContainText('Text messages are off'); expect(sent('/texts/stop')).toHaveLength(1);
});
test('without a provider the app says that text messages are not available', async ({ page }) => {
  await citizen(page, { texts: 'NONE' }); await page.goto('/my-health/me/reminders'); await expect(page.getByText('Text messages are not available yet.', { exact: false })).toBeVisible(); await expect(page.getByRole('link', { name: /Text messages/ })).toHaveCount(0);
  await page.goto('/my-health/me/texts'); await expect(page.getByText('Text messages are not available yet')).toBeVisible(); await expect(page.getByRole('button', { name: 'Send me a code' })).toHaveCount(0);
});
test('only approved advice is shown: with its date, as a specimen when it is one, and none otherwise', async ({ page }) => {
  await citizen(page); await page.goto('/my-health/area/diseases/A39'); await expect(page.getByText('Approved advice, 1 December 2026')).toBeVisible(); await expect(page.getByText('Ask your health centre about the vaccine')).toBeVisible();
  await page.goto('/my-health/area/diseases/B50'); await expect(page.getByText('Specimen advice', { exact: false })).toBeVisible();
  await page.goto('/my-health/area/diseases/A00'); await expect(page.getByRole('heading', { level: 1, name: 'Cholera' })).toBeVisible(); await expect(page.getByText('no approved advice yet', { exact: false })).toBeVisible(); await expect(page.getByText('Protect yourself')).toHaveCount(0);
  await page.goto('/my-health/vaccines'); await expect(page.getByText('Cholera (oral), dose 1')).toBeVisible(); await expect(page.getByText('Yellow fever, dose 1')).toBeVisible(); // an approved name, and the standing list for the rest
});
test.describe('two sign-ins', () => {
  test.use({ serviceWorkers: 'block' }); // a page under the app's own worker would reach past the stubs
test('citizens start their own sign-in and return to their app; staff start theirs', async ({ page }) => {
  const js = (o: object) => `window.__MEDISENTRIA_CONFIG__ = ${JSON.stringify(o)};`, seen: URL[] = [], tokens: string[] = [], open = { 'access-control-allow-origin': '*' };
  await page.route('**/config.js', (r) => r.fulfill({ contentType: 'application/javascript', body: js({ oidcIssuer: 'https://staff.example.test', oidcClientId: 'staff-web', citizenOidcIssuer: 'https://people.example.test', citizenOidcClientId: 'people-web', citizenOidcScope: 'openid people' }) }));
  for (const who of ['staff', 'people']) await page.route(`https://${who}.example.test/**`, (r) => {
    const u = new URL(r.request().url());
    if (u.pathname.endsWith('openid-configuration')) return r.fulfill({ headers: open, json: { authorization_endpoint: `https://${who}.example.test/authorize`, token_endpoint: `https://${who}.example.test/token`, end_session_endpoint: `https://${who}.example.test/logout` } });
    if (u.pathname === '/authorize') { seen.push(u); return r.fulfill({ status: 302, headers: { location: `${u.searchParams.get('redirect_uri')}?code=c1&state=${u.searchParams.get('state')}` } }); }
    if (u.pathname === '/token') { tokens.push(`${who} ${new URLSearchParams(r.request().postData() ?? '').get('client_id')}`); return r.fulfill({ headers: open, json: { access_token: jwt } }); }
    seen.push(u); return r.fulfill({ status: 302, headers: { location: u.searchParams.get('post_logout_redirect_uri')! } });
  });
  await citizen(page, { signedIn: false }); await page.goto('/my-health'); await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Hello, Amina' })).toBeVisible(); expect(tokens).toEqual(['people people-web']);
  expect([seen[0].host, seen[0].searchParams.get('client_id'), seen[0].searchParams.get('scope')]).toEqual(['people.example.test', 'people-web', 'openid people']);
  expect(calls.filter((c) => c.path.endsWith('/access/me'))).toEqual([]); // a citizen's sign-in is never shown to a staff address
  await page.goto('/overview'); await expect(page).toHaveURL(/\/my-health$/);
  await page.goto('/my-health/me'); await page.getByRole('button', { name: 'Sign out' }).click(); await expect.poll(() => seen.at(-1)?.pathname).toBe('/logout'); expect(seen.at(-1)!.host).toBe('people.example.test');
  await expect(page).toHaveURL(/\/my-health$/); await expect(page.getByRole('button', { name: 'Sign in' })).toBeVisible();
  await page.goto('/sign-in'); await page.getByRole('button', { name: /organisation/i }).first().click(); await expect.poll(() => tokens.at(-1)).toBe('staff staff-web'); expect(seen.at(-1)!.searchParams.get('scope')).toContain('surveillance:read');
});
});
test('the app has an icon and a name for the home screen, and explains how to put it there', async ({ page, request }) => {
  await citizen(page); await page.goto('/my-health/me');
  const manifest = await (await request.get(await page.locator('link[rel=manifest]').getAttribute('href') ?? '')).json() as { name: string; icons: { src: string; sizes: string; type: string; purpose: string }[] };
  expect(manifest.name).toContain('MEDISENTRIA'); expect(manifest.icons.map((i) => `${i.sizes} ${i.purpose}`)).toEqual(['192x192 any', '512x512 any', '512x512 maskable']);
  for (const icon of manifest.icons) { const b = await (await request.get(icon.src)).body(); expect(`${b.readUInt32BE(16)}x${b.readUInt32BE(20)}`).toBe(icon.sizes); }
  await page.getByRole('button', { name: 'Put the app on my home screen' }).click();
  await expect(page.getByRole('dialog')).toContainText('Add to Home Screen'); expect(await page.getByRole('dialog').locator('img').evaluate((i: HTMLImageElement) => i.naturalWidth)).toBe(192);
});
