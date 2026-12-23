import { expect, test, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

// Signatures on the code-set release page, with a stubbed server. Synthetic data.
const ID = '3f0c8a52-7c4e-4f0a-9d53-0b6f3a1c2d11', KEY = 'a1b2c3d4e5f60718', OLD = '0011223344556677';
const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'tester' })).toString('base64url')}.y`;
const release = { releaseId: ID, systemUri: 'http://loinc.org', version: '2.77', edition: 'STANDARD', status: 'IMPORTED', conceptCount: 1, mappingCount: 0, sourceLicence: 'synthetic', contentSha256: 'a'.repeat(64) };
const none = { releaseId: ID, mode: 'OFF', trustedKeyId: null, keyId: null, custody: null, signature: null, publicKey: null, signedBy: null, signedAt: null, result: null };
const signed = { ...none, mode: 'EXTERNAL', trustedKeyId: KEY, keyId: KEY, custody: 'EXTERNAL', signature: 'MEUCIQDsynthetic', publicKey: 'x', signedBy: 'reviewer-1', signedAt: '2026-12-23T10:00:00Z' };
type Sig = Record<string, unknown>;
async function open(page: Page, sig: Sig, opts: { status?: string; caps?: string[]; result?: string; refuse?: string } = {}) {
  const posts: { path: string; body: unknown }[] = []; let now = sig;
  await page.route('**/api/v1/**', (r) => {
    const p = new URL(r.request().url()).pathname, post = r.request().method() === 'POST';
    if (post) posts.push({ path: p.split('/terminology')[1], body: r.request().postDataJSON() });
    if (p.endsWith('/access/me')) return r.fulfill({ json: { subject: 'tester', roles: ['clinical_reviewer'], capabilities: opts.caps ?? ['code-sets.read', 'code-sets.publish'] } });
    if (p.endsWith('/access/view-scope')) return r.fulfill({ json: { organisation: 'org', wholeOrganisation: true, facilities: [], areas: [] } });
    if (p.endsWith('/signature/verification')) return r.fulfill({ json: { ...now, result: opts.result ?? 'VALID' } });
    if (p.endsWith('/signature') && post) { if (opts.refuse) return r.fulfill({ status: 422, json: { error: 'REJECTED', reason: opts.refuse } }); now = signed; return r.fulfill({ json: { ...signed, result: 'VALID' } }); }
    if (p.endsWith('/signature')) return r.fulfill({ json: now });
    if (p.endsWith('/statement')) return r.fulfill({ body: 'MEDISENTRIA code set release, format 1\nlicence: Santé\n', contentType: 'application/octet-stream' });
    if (p.endsWith('/impact')) return r.fulfill({ json: { added: [], removed: [], displayChanged: [], unmappedCodes: [] } });
    if (p.endsWith(`/releases/${ID}`)) return r.fulfill({ json: { ...release, status: opts.status ?? 'IMPORTED' } });
    return r.fulfill({ json: [] });
  });
  await page.goto('/sign-in'); await page.getByLabel(/access token/i).fill(jwt);
  await Promise.all([page.waitForResponse((r) => r.url().includes('/access/me')), page.getByRole('button', { name: /continue/i }).click()]);
  await page.goto(`/code-sets/records/${ID}`);
  await expect(page.getByRole('heading', { name: 'Digital signature' })).toBeVisible();
  return posts;
}

test.describe('code set signing', () => {
  test('off: says not signed, in both languages, and publishing works as before', async ({ page }) => {
    const posts = await open(page, none);
    await expect(page.getByText('Not signed')).toBeVisible(); await expect(page.getByText('This installation does not sign releases.')).toBeVisible();
    for (const name of ['Check the signature', 'Download the file to sign', 'Add signature', 'Sign this release']) await expect(page.getByRole('button', { name })).toHaveCount(0);
    await page.getByLabel('Approval reference').fill('approval:1'); await page.getByRole('button', { name: 'Publish', exact: true }).click();
    await expect.poll(() => posts).toEqual([{ path: `/releases/${ID}/publication`, body: { approvalRef: 'approval:1' } }]);
    await page.getByRole('button', { name: 'FR', exact: true }).first().click(); await expect(page.getByText('Non signée')).toBeVisible();
  });
  test('external: no publishing until the signature file was added', async ({ page }) => {
    const posts = await open(page, { ...none, mode: 'EXTERNAL', trustedKeyId: KEY }), publish = page.getByRole('button', { name: 'Publish', exact: true });
    await page.getByLabel('Approval reference').fill('approval:1'); await expect(publish).toBeDisabled(); await expect(page.getByText('Add the signature before publishing.')).toBeVisible();
    const file = page.waitForEvent('download'); await page.getByRole('button', { name: 'Download the file to sign' }).click(); const d = await file; expect(d.suggestedFilename()).toBe(`code-set-${ID}.txt`);
    const { readFileSync } = await import('node:fs'); expect(readFileSync((await d.path())!, 'utf8')).toBe('MEDISENTRIA code set release, format 1\nlicence: Santé\n');
    expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
    const der = Buffer.from([0x30, 0x06, 0x02, 0x01, 0x81, 0x02, 0x01, 0xff]);
    await page.getByLabel('Signature file').setInputFiles({ name: 'release.sig', mimeType: 'application/octet-stream', buffer: der }); await page.getByRole('button', { name: 'Add signature' }).click();
    await expect(publish).toBeEnabled(); expect(posts[0]).toEqual({ path: `/releases/${ID}/signature`, body: { signature: der.toString('base64') } }); await expect(page.locator('dd', { hasText: KEY })).toBeVisible();
  });
  test('external: a wrong signature is refused in plain words', async ({ page }) => {
    await open(page, { ...none, mode: 'EXTERNAL', trustedKeyId: KEY }, { refuse: 'SIGNATURE_INVALID' });
    await page.getByLabel('Signature file').setInputFiles({ name: 'x.sig', mimeType: 'application/octet-stream', buffer: Buffer.from([1, 200]) }); await page.getByRole('button', { name: 'Add signature' }).click();
    await expect(page.getByRole('alert')).toContainText('the signature does not match this release'); await expect(page.getByRole('button', { name: 'Publish', exact: true })).toBeDisabled();
  });
  for (const [result, words, role] of [['VALID', 'The signature is valid', 'status'], ['INVALID', 'does not match this release', 'alert'], ['CONTENT_CHANGED', 'no longer those that were imported', 'alert']] as const) test(`checking says ${result}`, async ({ page }) => {
    await open(page, signed, { status: 'ACTIVE', caps: ['code-sets.read'], result });
    await expect(page.getByRole('button', { name: 'Add signature' })).toHaveCount(0);
    await page.getByRole('button', { name: 'Check the signature' }).click(); await expect(page.getByRole(role).filter({ hasText: words })).toBeVisible();
  });
  test('platform: a release signed with an earlier key can be signed again, only by a publisher', async ({ page }) => {
    const posts = await open(page, { ...signed, mode: 'PLATFORM', keyId: OLD }, { status: 'ACTIVE' });
    await expect(page.getByText('Signed with an earlier key.', { exact: false })).toBeVisible(); await page.getByRole('button', { name: 'Sign this release' }).click();
    await expect.poll(() => posts[0]).toEqual({ path: `/releases/${ID}/signature`, body: { signature: null } }); await expect(page.getByRole('button', { name: 'Sign this release' })).toHaveCount(0);
  });
});
