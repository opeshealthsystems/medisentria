import { readFileSync } from 'node:fs';
import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import jsQR from 'jsqr';

// Printed documents in the browser: preview, paper, PDF, data, register and the public check. Invented data.
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester', name: 'Grace Exemple' })).toString('base64url')}.y`;
const CAPS = ['programmes.malaria.read', 'programmes.malaria.report.read'];
const ok = (value: number) => ({ value, status: 'OK' }), held = { value: null, status: 'SUPPRESSED' };
const slice = {
  from: '2026-01', to: '2026-12', area: null, path: [], regions: [{ code: 'R1', name: 'Littoral', level: 'REGION' }], rowLevel: 'REGION', measures: ['CONFIRMED_CASES', 'DEATHS'], total: [ok(260), held], incidence: { per1000: 1.24, status: 'OK', population: 210000, year: 2026, versionId: 'v', source: 's', kind: 'ESTIMATE' },
  trend: Array.from({ length: 12 }, (_, i) => ({ month: `2026-${String(i + 1).padStart(2, '0')}`, cells: [i === 3 ? held : ok(10 * i), ok(0)] })), rows: Array.from({ length: 70 }, (_, i) => ({ kind: 'AREA', code: `R${i}`, name: `Region ${i}`, cells: [i % 9 === 0 ? held : ok(i * 5), ok(i % 4 ? 0 : 5)], incidence: { per1000: null, status: 'NO_DENOMINATOR', population: null, year: null, versionId: null, source: null, kind: null } })),
  undated: ok(0), ageSexAllowed: false, ages: [], sexes: [], followUpDays: 28, completeness: { expected: 12, received: 9, percent: '75.0', facilities: 6, reportingFacilities: 4 }, definitions: [], sourceWatermark: '2026-12-20T09:00:00Z', freshness: 'FRESH', smallCellThreshold: 5,
};
const issued = { documentId: '3f0c8a52-7c4e-4f0a-9d53-0b6f3a1c2d11', number: 'DOC-7K3M-9QXA', kind: 'MALARIA_REPORT', period: null, place: 'Cameroon', language: 'en', checkCode: '7F3A-91C2', issuedAt: '2026-12-23T10:00:00Z', withdrawnAt: null as string | null, outputs: ['PRINT'] };
type Body = { documentId: string; kind: string; capability: string; place: string | null; contentHash: string; output: string };
const posts: { url: string; body: Body }[] = [];

async function open(page: Page, caps: string[], path: string, refuse = false) {
  posts.length = 0;
  await page.addInitScript(() => { const w = window as unknown as { printed: number }; w.printed = 0; window.print = () => { w.printed++; }; });
  await page.route('**/api/v1/**', (r) => {
    const p = new URL(r.request().url()).pathname, post = r.request().method() === 'POST'; if (post) posts.push({ url: p, body: r.request().postDataJSON() as Body });
    if (p.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['analyst'], capabilities: caps } });
    if (p.endsWith('/access/view-scope')) return r.fulfill({ json: { organisation: 'org', wholeOrganisation: true, facilities: [], areas: [] } });
    if (p.endsWith('/public/profile')) return r.fulfill({ json: { countryCode: 'CM', countryNameEn: 'Cameroon', countryNameFr: 'Cameroun', healthAuthorityName: 'Invented Ministry of Health', dataControllerContact: 'contact@example.test' } });
    if (p.endsWith('/malaria/report/explore')) return r.fulfill({ json: slice });
    if (p.endsWith('/malaria/report')) return r.fulfill({ json: { suppressionThreshold: 5, cells: [{ indicator: 'CONFIRMED_CASES', value: 260, suppressed: false }], interventionCoveragePercent: null } });
    if (p.endsWith('/withdrawal')) { issued.withdrawnAt = '2026-12-23T11:00:00Z'; return r.fulfill({ json: issued }); }
    if (p.endsWith('/printed-documents')) return post && refuse ? r.fulfill({ status: 403, json: { error: 'FORBIDDEN', reason: 'NO_ACTIVE_GRANT' } }) : r.fulfill({ json: post ? issued : [issued] });
    return r.fulfill({ json: [] });
  });
  await page.goto('/sign-in');
  await page.getByLabel(/access token/i).fill(jwt);
  await Promise.all([page.waitForResponse((r) => r.url().includes('/access/me')), page.getByRole('button', { name: /continue/i }).click()]);
  await page.goto(path);
}
const REPORTS = '/programmes/malaria/reports';
const preview = async (page: Page) => { await page.getByRole('button', { name: 'Print / PDF' }).click(); const d = page.getByRole('dialog', { name: 'Print, PDF and data' }); await expect(d.getByRole('img', { name: /^Page 1 of \d+: Malaria report/ })).toBeVisible(); return d; };

test.describe('printed documents', () => {
  test.use({ viewport: { width: 1440, height: 1000 } });

  test('the preview shows the letterhead, the whole report and its withheld figures, and passes the accessibility check', async ({ page }) => {
    await open(page, CAPS, REPORTS); const d = await preview(page);
    const first = d.locator('.prn-pages li').first();
    for (const x of ['Cameroon', 'Invented Ministry of Health', 'contact@example.test', 'Prepared by', 'Grace Exemple', 'Withheld']) await expect(first.getByText(x, { exact: false }).first()).toBeAttached();
    expect(posts).toEqual([]); // looking at a preview registers nothing
    expect((await new AxeBuilder({ page }).include('.prn').analyze()).violations).toEqual([]);
    await d.getByText('The same document as text').click(); await expect(d.getByRole('cell', { name: 'Region 69' })).toBeAttached();
    await d.getByLabel('Language').selectOption('fr'); await expect(d.getByRole('img', { name: /Rapport sur le paludisme/ }).first()).toBeVisible();
    await page.keyboard.press('Escape'); await expect(d).toHaveCount(0); await expect(page.getByRole('button', { name: 'Print / PDF' })).toBeVisible();
  });

  test('printing registers the document first, prints only whole A4 pages, and the code on the paper opens the public check', async ({ page }) => {
    await open(page, CAPS, REPORTS); const d = await preview(page), pages = await d.locator('.prn-pages li').count();
    await d.getByRole('button', { name: 'Print', exact: true }).click(); await expect.poll(() => page.evaluate(() => (window as unknown as { printed: number }).printed)).toBe(1);
    expect(posts).toHaveLength(1); expect(posts[0].body).toMatchObject({ kind: 'MALARIA_REPORT', capability: 'programmes.malaria.report.read', output: 'PRINT', place: 'Cameroon' }); expect(posts[0].body.contentHash).toMatch(/^[0-9a-f]{64}$/); expect(Object.keys(posts[0].body).sort()).toEqual(['capability', 'contentHash', 'documentId', 'kind', 'language', 'output', 'period', 'place']);
    const pdf = (await page.pdf({ preferCSSPageSize: true, printBackground: true })).toString('latin1');
    expect((pdf.match(/\/Type \/Page\b/g) ?? []).length).toBe(pages); const box = /\/MediaBox \[0 0 ([\d.]+) ([\d.]+)\]/.exec(pdf)!; expect(Math.round(Number(box[1]))).toBe(595); expect(Math.round(Number(box[2]))).toBe(842);
    await page.emulateMedia({ media: 'print' }); await page.setViewportSize({ width: 794, height: 1123 });
    const shot = await page.locator('.prn-paper svg').first().screenshot({ scale: 'css' });
    const px = await page.evaluate(async (b64) => { const im = await createImageBitmap(await (await fetch(`data:image/png;base64,${b64}`)).blob()), c = document.createElement('canvas'), z = 3; c.width = im.width * z; c.height = im.height * z; const g = c.getContext('2d')!; g.drawImage(im, 0, 0, c.width, c.height); return { w: c.width, h: c.height, d: Array.from(g.getImageData(0, 0, c.width, Math.round(c.height / 3)).data) }; }, shot.toString('base64'));
    expect(jsQR(new Uint8ClampedArray(px.d), px.w, px.d.length / 4 / px.w)?.data).toBe(`${new URL(page.url()).origin}/verify-document#n=DOC-7K3M-9QXA`);
  });

  test('the PDF is a real file, and the figures keep "withheld" in the CSV and the exchange file', async ({ page }) => {
    await open(page, CAPS, REPORTS); const d = await preview(page);
    const take = async (name: RegExp) => { const [f] = await Promise.all([page.waitForEvent('download'), d.getByRole('button', { name }).click()]); return { name: f.suggestedFilename(), data: readFileSync(await f.path()) }; };
    const pdf = await take(/Download PDF/); expect(pdf.name).toBe('malaria-report-DOC-7K3M-9QXA-en.pdf'); expect(pdf.data.subarray(0, 5).toString()).toBe('%PDF-'); expect(pdf.data.toString('latin1')).toContain('/ToUnicode'); expect(pdf.data.toString('latin1')).not.toContain('/DCTDecode');
    const csv = (await take(/CSV/)).data.toString('utf8'); expect(csv).toMatch(/In this period,,Deaths recorded,,,withheld,/); expect(csv).toMatch(/DOC-7K3M-9QXA,2026-01-01\/2026-12-31,Cameroon/); expect(csv).toMatch(/Region 0,Confirmed cases,,,withheld,/);
    const fhir = JSON.parse((await take(/FHIR/)).data.toString('utf8')); expect(fhir.resourceType).toBe('MeasureReport'); expect(JSON.stringify(fhir)).toContain('"masked"');
    expect(posts.map((x) => x.body.output)).toEqual(['PDF', 'CSV', 'FHIR']); expect(new Set(posts.map((x) => x.body.contentHash)).size).toBe(1); expect(new Set(posts.slice(1).map((x) => x.body.documentId))).toEqual(new Set([issued.documentId]));
  });

  test('when the server refuses, nothing is printed or saved', async ({ page }) => {
    await open(page, CAPS, REPORTS, true); const d = await preview(page);
    let files = 0; page.on('download', () => { files++; });
    await d.getByRole('button', { name: 'Print', exact: true }).click(); await expect(d.getByRole('alert')).toBeVisible(); await d.getByRole('button', { name: /Download PDF/ }).click(); await expect(d.getByRole('alert')).toBeVisible();
    expect(await page.evaluate(() => (window as unknown as { printed: number }).printed)).toBe(0); expect(files).toBe(0);
  });

  test('without the report permission the report is not offered', async ({ page }) => {
    await open(page, ['programmes.malaria.read'], '/programmes/malaria'); await page.getByRole('button', { name: 'Print / PDF' }).click();
    const d = page.getByRole('dialog', { name: 'Print, PDF and data' }); await expect(d.getByLabel('Document', { exact: true })).toBeVisible(); expect(await d.getByLabel('Document', { exact: true }).locator('option').allInnerTexts()).toEqual(['This page, as it is shown']);
  });

  test('works on a phone without sideways scrolling', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 }); await open(page, CAPS, REPORTS); await preview(page);
    expect(await page.evaluate(() => { const b = document.querySelector('.prn-body')!; return b.scrollWidth - b.clientWidth; })).toBeLessThanOrEqual(0);
    expect((await new AxeBuilder({ page }).include('.prn').analyze()).violations).toEqual([]);
  });

  test('a person withdraws a document they issued', async ({ page }) => {
    issued.withdrawnAt = null; await open(page, CAPS, '/account');
    await page.getByRole('button', { name: 'Withdraw DOC-7K3M-9QXA' }).click(); await page.getByRole('group', { name: /Withdraw this document/ }).getByRole('button', { name: 'Withdraw' }).click();
    await expect(page.getByRole('cell', { name: 'Withdrawn' })).toBeVisible(); expect(posts.some((x) => x.url.endsWith(`${issued.documentId}/withdrawal`))).toBe(true); issued.withdrawnAt = null;
  });
});

test.describe('checking a printed document, signed out', () => {
  const answer = async (page: Page, json: object) => { await page.route('**/api/v1/public/document-status/*', (r) => r.fulfill({ json })); };
  test('a scanned number is answered with its kind, date and organisation only', async ({ page }) => {
    await answer(page, { state: 'GENUINE', kind: 'MALARIA_REPORT', issuedAt: '2026-12-23T10:00:00Z', organisation: 'Invented Ministry of Health', checkCode: '7F3A-91C2' });
    await page.goto('/verify-document#n=DOC-7K3M-9QXA');
    await expect(page.getByRole('heading', { name: 'Genuine document' })).toBeFocused();
    for (const x of ['DOC-7K3M-9QXA', '7F3A-91C2', 'Malaria report', '23 December 2026', 'Invented Ministry of Health']) await expect(page.getByText(x, { exact: true })).toBeVisible();
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  });
  test('an unknown and a withdrawn number are said in words, and a mistyped one asks nothing of the server', async ({ page }) => {
    let asked = 0; page.on('request', (r) => { if (r.url().includes('document-status')) asked++; });
    await answer(page, { state: 'UNKNOWN', kind: null, issuedAt: null, organisation: null, checkCode: null });
    await page.goto('/verify-document'); await page.getByLabel('Document number').fill('DOC-1'); await page.getByRole('button', { name: 'Check' }).click(); await expect(page.getByRole('alert')).toContainText('DOC-7K3M-9QXA'); expect(asked).toBe(0);
    await page.getByLabel('Document number').fill('doc-7k3m-9qxb'); await page.getByRole('button', { name: 'Check' }).click(); await expect(page.getByRole('heading', { name: 'Unknown number' })).toBeVisible();
    await page.unrouteAll(); await answer(page, { state: 'WITHDRAWN', kind: 'CASE_LIST', issuedAt: '2026-12-23T10:00:00Z', organisation: 'X', checkCode: '7F3A-91C2' });
    await page.getByRole('button', { name: 'Check another document' }).click(); await page.getByLabel('Document number').fill('DOC-7K3M-9QXA'); await page.getByRole('button', { name: 'Check' }).click(); await expect(page.getByRole('heading', { name: 'Withdrawn document' })).toBeVisible();
  });
});
