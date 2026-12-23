import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import jsQR from 'jsqr';

// Vaccination certificates in the browser. The certificate below was signed by the real server code (its integration test writes the fixture).
const fixture = JSON.parse(readFileSync(fileURLToPath(new URL('../src/certificates/fixture.json', import.meta.url)), 'utf8')) as { text: string; publicKey: string; keyId: string; fingerprint: string };
const liveFixture = JSON.parse(readFileSync(fileURLToPath(new URL('../src/certificates/fixture.live.json', import.meta.url)), 'utf8')) as typeof fixture;
const ID = '3f0c8a52-7c4e-4f0a-9d53-0b6f3a1c2d11', DOSE = '7a1c8a52-7c4e-4f0a-9d53-0b6f3a1c2d22', PERSON = '9b2c8a52-7c4e-4f0a-9d53-0b6f3a1c2d33';
const certificate = {
  certificateId: ID, number: 'VC-7K4Q-92XD', personId: PERSON, doseId: DOSE, diseaseCode: 'YELLOW_FEVER', international: true, holderName: 'EXEMPLE Amina', birthDate: '1994-05-04', sex: 'female', nationality: 'CMR', documentType: 'PASSPORT', documentNumber: 'P-000123', guardianName: null,
  productName: 'Stabilized Yellow Fever Vaccine', manufacturer: 'Institut Pasteur de Dakar', batchRef: 'YF-1', doseNumber: 1, givenOn: '2026-11-20', clinicianName: 'Dr Exemple Nkembe', institutionCode: 'DEMO-0001', institutionName: 'Demonstration Health Centre 1',
  validFrom: '2026-11-30', validTo: null, issuedOn: '2026-12-22', signatureEnds: '2028-12-22', keyId: fixture.keyId, fingerprint: fixture.fingerprint, signedText: fixture.text, state: 'VALID', cancelReason: null, test: true };
const trust = (over: object = {}) => ({ configured: true, test: true, asOf: new Date().toISOString(), keys: [{ keyId: fixture.keyId, publicKey: fixture.publicKey }], cancelled: [], institutions: [{ code: 'DEMO-0001', name: 'Demonstration Health Centre 1' }], products: [], ...over });
const serve = async (page: Page, over: object = {}, state = 'VALID') => {
  await page.route('**/api/v1/public/certificate-trust', (r) => r.fulfill({ json: trust(over) }));
  await page.route('**/api/v1/public/certificate-status/*', (r) => r.fulfill({ json: { state } }));
};
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const N = 'programmes.vaccination-certificates';
const calls: { url: string; body: unknown }[] = [];
const rule = { ruleId: ID, diseaseCode: 'YELLOW_FEVER', vaccineCode: 'YF', dosesRequired: 1, validAfterDays: 10, validDays: null, international: true, basisRef: 'who:ihr-annex-7', products: [{ productId: 'YellowFeverProductX', name: 'Stabilized Yellow Fever Vaccine', manufacturer: 'Institut Pasteur de Dakar' }], proposedBy: 'someone-else', state: 'PROPOSED', inForce: false };
async function staff(page: Page, caps: string[], path: string) {
  calls.length = 0;
  await page.route('**/api/v1/**', (r) => {
    const u = new URL(r.request().url()), p = u.pathname, post = r.request().method() === 'POST';
    if (post) calls.push({ url: p, body: r.request().postDataJSON() });
    if (p.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['epi_officer'], capabilities: caps } });
    if (p.endsWith('/access/view-scope')) return r.fulfill({ json: { organisation: 'org', wholeOrganisation: true, facilities: [], areas: [] } });
    if (p.endsWith('/vaccination-certificates/rules')) return r.fulfill({ json: [rule] });
    if (p.endsWith('/decision')) return r.fulfill({ json: { ...rule, state: 'APPROVED', inForce: true } });
    if (p.endsWith('/cancellation')) return r.fulfill({ json: { ...certificate, state: 'CANCELLED', cancelReason: 'ISSUED_IN_ERROR' } });
    if (p.endsWith(`/vaccination-certificates/${ID}`)) return r.fulfill({ json: certificate });
    if (p.endsWith('/vaccination-certificates')) return r.fulfill({ json: [certificate] });
    return r.fulfill({ json: [] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await Promise.all([page.waitForResponse((r) => r.url().includes('/access/me')), page.getByRole('button', { name: /continue/i }).click()]);
  await page.goto(path);
}
/** Reads a code out of a picture of the page, exactly as a phone would. */
async function scan(page: Page, picture: Buffer): Promise<string | null> {
  const px = await page.evaluate(async (b64) => {
    const im = await createImageBitmap(await (await fetch(`data:image/png;base64,${b64}`)).blob()), c = document.createElement('canvas'); c.width = im.width; c.height = im.height;
    const g = c.getContext('2d')!; g.drawImage(im, 0, 0); return { w: im.width, h: im.height, d: Array.from(g.getImageData(0, 0, im.width, im.height).data) };
  }, picture.toString('base64'));
  return jsQR(new Uint8ClampedArray(px.d), px.w, px.h)?.data ?? null;
}
const sideways = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

test.describe('the certificate as it is drawn', () => {
  test.use({ viewport: { width: 1440, height: 1100 }, deviceScaleFactor: 3 });
  test('both codes can be read from the full page with the logo inside, and the large one passes the check', async ({ page }) => {
    await staff(page, [`${N}.read`], `/programmes/vaccination-certificates/records/${ID}`);
    const paper = page.locator('.cert-fit');
    const codes = paper.getByRole('img').and(page.locator('.cert-qr'));
    expect(await scan(page, await codes.nth(0).screenshot())).toBe(fixture.text);
    expect(await scan(page, await codes.nth(1).screenshot())).toBe(`${new URL(page.url()).origin}/verify#n=VC-7K4Q-92XD`);
  });
  test('nothing on the full page overlaps, spills out or is missing, in both languages', async ({ page }) => {
    await staff(page, [`${N}.read`], `/programmes/vaccination-certificates/records/${ID}`);
    const paper = page.locator('.cert-fit .cert-page');
    for (const text of ['EXEMPLE Amina', '1994-05-04', 'CMR', 'P-000123', 'Stabilized Yellow Fever Vaccine', 'Institut Pasteur de Dakar', 'YF-1', '2026-11-20', '2026-11-30', 'Dr Exemple Nkembe', 'Demonstration Health Centre 1', 'DEMO-0001', 'VC-7K4Q-92XD']) await expect(paper.getByText(text, { exact: false }).first()).toBeVisible();
    for (const lang of ['EN', 'FR']) {
      await page.getByRole('button', { name: lang, exact: true }).first().click();
      const bad = await paper.evaluate((el) => {
        const out: string[] = [], box = el.getBoundingClientRect(), leaf = [...el.querySelectorAll('dt, dd, h3, .cert-qr, .cert-page__title, .cert-page__no, .cert-disease, .cert-scope, .cert-page__bar b, .cert-germ, .cert-page > * .cert-seal')].filter((e) => e.getBoundingClientRect().width > 0);
        const r = leaf.map((e) => e.getBoundingClientRect());
        leaf.forEach((e, i) => {
          if (r[i].right > box.right || r[i].bottom > box.bottom || r[i].left < box.left) out.push(`outside: ${e.textContent!.slice(0, 30)}`);
          if (e.scrollWidth > e.clientWidth + 1 && e instanceof HTMLElement) out.push(`too wide: ${e.textContent!.slice(0, 30)}`);
          for (let j = i + 1; j < leaf.length; j++) { if (leaf[j].contains(e) || e.contains(leaf[j])) continue; const w = Math.min(r[i].right, r[j].right) - Math.max(r[i].left, r[j].left), h = Math.min(r[i].bottom, r[j].bottom) - Math.max(r[i].top, r[j].top); if (w > 2 && h > 2) out.push(`${e.textContent!.slice(0, 20)} x ${leaf[j].textContent!.slice(0, 20)}`); }
        });
        return out;
      });
      expect(bad, lang).toEqual([]);
    }
  });
  test('prints as one page of A4, landscape', async ({ page }) => {
    await staff(page, [`${N}.read`], `/programmes/vaccination-certificates/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Print or save as PDF' })).toBeVisible();
    const pdf = (await page.pdf({ preferCSSPageSize: true, printBackground: true })).toString('latin1');
    expect(pdf.match(/\/Type\s*\/Page\b/g)).toHaveLength(1);
    const [, w, h] = pdf.match(/MediaBox\s*\[\s*0 0 ([\d.]+) ([\d.]+)/)!; expect(Math.round(Number(w))).toBe(842); expect(Math.abs(Number(h) - 595)).toBeLessThan(2);
  });
  test('only a person who may issue can cancel', async ({ page }) => {
    await staff(page, [`${N}.read`], `/programmes/vaccination-certificates/records/${ID}`);
    await expect(page.getByRole('button', { name: 'Print or save as PDF' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Cancel certificate' })).toHaveCount(0);
  });
  test('cancelling removes printing', async ({ page }) => {
    await staff(page, [`${N}.read`, `${N}.issue`], `/programmes/vaccination-certificates/records/${ID}`);
    await page.getByLabel('Why it is cancelled').fill('ISSUED_IN_ERROR');
    await page.getByRole('button', { name: 'Cancel certificate' }).click();
    await page.getByRole('button', { name: /^(Confirm|Yes)/ }).click();
    await expect(page.getByText('This certificate is cancelled. Every check says so.', { exact: false })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Print or save as PDF' })).toHaveCount(0);
  });
  test('a rule is approved by a second person, with a reference', async ({ page }) => {
    await staff(page, [`${N}.read`, `${N}.rules.decide`], '/programmes/vaccination-certificates');
    const row = page.getByRole('row', { name: /Waiting for approval/ });
    await expect(row.getByRole('button', { name: 'Approve' })).toBeDisabled();
    await page.getByLabel('Approval reference').fill('approval:cert-1'); await row.getByRole('button', { name: 'Approve' }).click();
    await expect.poll(() => calls.find((c) => c.url.endsWith('/decision'))?.body).toEqual({ decision: 'APPROVE', approvalRef: 'approval:cert-1' });
  });
});

test.describe('checking a certificate, signed out', () => {
  test.use({ deviceScaleFactor: 2 });
  test('a picture of the drawn certificate is recognised, on a phone', async ({ page }) => {
    await staff(page, [`${N}.read`], `/programmes/vaccination-certificates/records/${ID}`);
    await page.setViewportSize({ width: 390, height: 900 }); await page.getByRole('button', { name: 'Phone', exact: true }).click();
    const picture = await page.locator('.cert-phone').screenshot();
    await page.unrouteAll(); await serve(page);
    const sent: string[] = []; page.on('request', (r) => { if (r.url().includes('/api/')) sent.push(`${r.method()} ${r.url()} ${r.postData() ?? ''}`); });
    await page.goto('/verify');
    await page.locator('input[type=file]').setInputFiles({ name: 'c.png', mimeType: 'image/png', buffer: picture });
    await expect(page.getByRole('heading', { level: 2 }).first()).toBeFocused();
    await expect(page.locator('.ck__result')).toHaveAttribute('data-tone', 'good');
    await expect(page.getByText('EXEMPLE Amina')).toBeVisible();
    await expect(page.getByText('TEST CERTIFICATE', { exact: false }).first()).toBeVisible();
    expect(sent.some((s) => s.includes('/certificate-trust'))).toBe(true); expect(sent.filter((s) => !s.startsWith('GET ') || s.includes('HC1') || s.includes('certificate-status'))).toEqual([]); // the certificate itself is never sent
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  });
  test('cancelled, not genuine, too old a list and no list are each said plainly', async ({ page }) => {
    const large = await (async () => {  await staff(page, [`${N}.read`], `/programmes/vaccination-certificates/records/${ID}`); await page.setViewportSize({ width: 390, height: 900 }); await page.getByRole('button', { name: 'Phone', exact: true }).click(); return page.locator('.cert-phone .cert-qr').screenshot(); })();
    const upload = () => page.locator('input[type=file]').setInputFiles({ name: 'c.png', mimeType: 'image/png', buffer: large });
    await page.unrouteAll(); await serve(page, { cancelled: [fixture.fingerprint.slice(0, 32)] });
    await page.goto('/verify'); await upload(); await expect(page.locator('.ck__result h2')).toHaveText('Cancelled');
    await page.unrouteAll(); await serve(page, { keys: [], asOf: '2026-01-01T00:00:00Z' });
    await page.goto('/verify'); await upload(); await expect(page.locator('.ck__result')).toHaveAttribute('data-tone', 'bad'); await expect(page.getByRole('status')).toBeVisible();
    await page.unrouteAll(); await page.route('**/api/v1/public/**', (r) => r.abort()); await page.evaluate(() => localStorage.clear());
    await page.goto('/verify'); await upload(); await expect(page.getByRole('alert')).toBeVisible(); await expect(page.locator('.ck__result')).toHaveCount(0);
  });
  test('the small code and a typed number give the state and never the holder', async ({ page }) => {
    await serve(page);
    await page.goto('/verify#n=VC-7K4Q-92XD');
    await expect(page.locator('.ck__result')).toHaveAttribute('data-tone', 'good');
    await expect(page.getByText('VC-7K4Q-92XD')).toBeVisible(); await expect(page.getByText('EXEMPLE Amina')).toHaveCount(0);
    await page.getByRole('button', { name: /another/i }).click(); expect(new URL(page.url()).hash).toBe('');
    await page.locator('#ck-number').fill('hello'); await page.getByRole('button', { name: 'Check the number' }).click(); await expect(page.getByRole('alert')).toBeVisible();
  });
});

for (const [w, h] of [[390, 844], [1440, 900]]) for (const lang of ['EN', 'FR']) test(`public pages ${w} ${lang}: accessible, nothing sideways, small text or clipped`, async ({ page }) => {
  await page.setViewportSize({ width: w, height: h }); await serve(page);
  for (const path of ['/certificates', '/verify']) {
    await page.goto(path);
    const menu = page.getByRole('banner').locator('button[aria-controls]'); await page.locator('.p-lang__btn', { hasText: lang }).first().evaluate((b) => (b as HTMLElement).click()); if (await menu.isVisible() && await menu.getAttribute('aria-expanded') === 'true') await menu.click();
    await expect(page.locator('html')).toHaveAttribute('lang', lang.toLowerCase());
    expect(await sideways(page), path).toBeLessThanOrEqual(0);
    expect((await new AxeBuilder({ page }).analyze()).violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).slice(0, 3)}`), path).toEqual([]);
  }
});
test('all eight designs are shown, each one marked as a specimen', async ({ page }) => {
  await page.goto('/certificates');
  await expect(page.locator('.vc-grid .cert-phone')).toHaveCount(8);
  await expect(page.locator('.vc-grid .cert-phone__bar b', { hasText: /specimen/i })).toHaveCount(8);
});

test.describe('a live certificate', () => {
  test.use({ viewport: { width: 1440, height: 1100 }, deviceScaleFactor: 2 });
  const EN = 'Invented Ministry of Public Health and Prevention, Department of Immunisation Prog', FR = 'Ministère inventé de la Santé publique et de la Prévention, Direction des vaccins'; // the longest names allowed: 80 letters
  const live = { ...certificate, keyId: liveFixture.keyId, fingerprint: liveFixture.fingerprint, signedText: liveFixture.text, test: false, issuerNameEn: EN.slice(0, 80), issuerNameFr: FR.slice(0, 80), issuerCountry: 'CM' };
  const keys = [{ keyId: liveFixture.keyId, publicKey: liveFixture.publicKey, test: false, issuerNameEn: live.issuerNameEn, issuerNameFr: live.issuerNameFr }, { keyId: fixture.keyId, publicKey: fixture.publicKey, test: true }];
  const openLive = async (page: Page, over: object = {}) => { await page.route(`**/vaccination-certificates/${ID}`, (r) => r.fulfill({ json: { ...live, ...over } })); await page.goto(`/programmes/vaccination-certificates/records/${ID}`); };
  test('live: names its issuer on the page, the phone and paper, and says test nowhere', async ({ page }) => {
    await staff(page, [`${N}.read`], '/overview'); await openLive(page);
    for (const [lang, issuer] of [['FR', live.issuerNameFr], ['EN', live.issuerNameEn]]) {
      await page.getByRole('button', { name: lang, exact: true }).first().click();
      await page.getByRole('group', { name: /View|Affichage/ }).getByRole('button').first().click();
      for (const where of ['.cert-fit .cert-page', '.cert-print .cert-page']) { await expect(page.locator(`${where} .cert-page__bar`)).toContainText(issuer); expect(await page.locator(where).textContent()).not.toMatch(/test|essai|specimen|travel|voyager/i); }
      const inside = await page.locator('.cert-fit .cert-page').evaluate((el) => { const p = el.getBoundingClientRect(), b = el.querySelector('.cert-page__bar')!.getBoundingClientRect(), hit = [...el.querySelectorAll('.cert-page__foot dt, .cert-page__foot dd, .cert-page__foot .cert-qr, .cert-page__seal')].filter((x) => { const q = x.getBoundingClientRect(); return q.width > 0 && q.bottom > b.top + 2 && q.top < b.bottom && q.right > b.left && q.left < b.right; }); return { in: b.right <= p.right && b.bottom <= p.bottom, hit: hit.map((x) => x.textContent) }; });
      expect(inside).toEqual({ in: true, hit: [] });
      await page.getByRole('group', { name: /View|Affichage/ }).getByRole('button', { name: /Phone|Téléphone/ }).click();
      await expect(page.locator('.cert-phone__bar')).toContainText(issuer); expect(await page.locator('.cert-phone').textContent()).not.toMatch(/test|essai|specimen|travel|voyager/i);
    }
  });
  test('live: an unclear or missing stage is shown as a test', async ({ page }) => {
    await staff(page, [`${N}.read`], '/overview'); await openLive(page, { test: undefined });
    await expect(page.locator('.cert-fit .cert-page__bar')).toContainText('Test certificate: not valid for travel'); await expect(page.locator('.cert-fit .cert-issuer')).toHaveCount(0);
    expect(await page.locator('.cert-fit .cert-seal__tiny').textContent()).toContain('TEST NOT VALID FOR TRAVEL');
  });
  test('live: the check names the issuer, and refuses the same code when its key is for tests', async ({ page }) => {
    await staff(page, [`${N}.read`], '/overview'); await openLive(page); await page.getByRole('button', { name: 'Phone', exact: true }).click();
    const picture = await page.locator('.cert-phone .cert-qr').screenshot(), upload = () => page.locator('input[type=file]').setInputFiles({ name: 'c.png', mimeType: 'image/png', buffer: picture });
    await page.unrouteAll(); await serve(page, { test: false, keys }); await page.goto('/verify'); await upload();
    await expect(page.locator('.ck__result')).toHaveAttribute('data-tone', 'good'); await expect(page.locator('.ck__facts')).toContainText(live.issuerNameEn); await expect(page.locator('.ck__facts')).toContainText('CM'); await expect(page.locator('.ck__test')).toHaveCount(0);
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
    await page.unrouteAll(); await serve(page, { test: false, keys: [{ ...keys[0], test: true }] }); await page.goto('/verify'); await upload(); await expect(page.locator('.ck__result h2')).toHaveText('Not genuine');
  });
  test('live: a number says when it belongs to a test', async ({ page }) => {
    await serve(page, { test: false, keys });
    for (const [state, test, marks] of [['VALID', true, 1], ['VALID', false, 0], ['UNKNOWN', undefined, 0]] as const) {
      await page.unroute('**/api/v1/public/certificate-status/*'); await page.route('**/api/v1/public/certificate-status/*', (r) => r.fulfill({ json: { state, test } }));
      await page.goto('/verify'); await page.locator('#ck-number').fill('VC-7K4Q-92XD'); await page.getByRole('button', { name: 'Check the number' }).click();
      await expect(page.locator('.ck__result')).toBeVisible(); await expect(page.locator('.ck__test')).toHaveCount(marks);
    }
  });
  test('live: while everything is a test, a number says so too', async ({ page }) => {
    await serve(page); await page.goto('/verify'); await page.locator('#ck-number').fill('VC-7K4Q-92XD'); await page.getByRole('button', { name: 'Check the number' }).click();
    await expect(page.locator('.ck__test')).toHaveText('Test certificate: not valid for travel');
  });
});
