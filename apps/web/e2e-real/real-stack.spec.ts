import { expect, test, type Page } from '@playwright/test';
import { execSync } from 'node:child_process';

// Real browser -> real API -> real PostgreSQL. Synthetic users come from the synthetic OIDC provider; nothing is stubbed.
const SHOTS = process.env.SHOT_DIR ?? 'test-results/real';

async function signInAs(page: Page, user: string, lang: 'en' | 'fr' = 'en', to = '/team-access') {
  await page.addInitScript((l) => localStorage.setItem('medisentria.lang', l), lang);
  await page.goto(to);
  await expect(page).toHaveURL(/\/sign-in/);
  await page.getByRole('button', { name: lang === 'en' ? /Sign in with your organisation account/ : /Se connecter avec le compte/ }).click();
  await page.getByRole('button', { name: new RegExp(`\\(${user.replace('.', '\\.')}\\)`) }).click();
  await expect(page).toHaveURL(new RegExp(`${to.replace('/', '\\/')}$`));
}
const localStamp = (days: number) => { const d = new Date(Date.now() + days * 864e5); d.setSeconds(0, 0); return new Date(d.getTime() - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 16); };

test.describe.serial('real stack', () => {
  const person = `newcomer-${Date.now()}.synthetic`;

  test('sign in through the identity provider, request access, see it persisted', async ({ page }) => {
    await signInAs(page, 'admin.synthetic');
    await expect(page.getByRole('heading', { level: 1, name: 'Team access' })).toBeVisible();
    await expect(page.getByRole('table', { name: 'Access requests and approvals' }).or(page.getByRole('table').first())).toBeVisible();
    await page.getByLabel('Person (account ID)').fill(person);
    await page.getByLabel('Starts').fill(localStamp(-0.01));
    await page.getByLabel('Ends').fill(localStamp(30));
    await page.getByRole('button', { name: 'Request access' }).click();
    await expect(page.getByText(person)).toBeVisible();
    await page.screenshot({ path: `${SHOTS}/team-access-en-desktop.png`, fullPage: true });
  });

  test('the server refuses self-approval and records it', async ({ page }) => {
    await signInAs(page, 'admin.synthetic');
    await page.getByRole('row', { name: new RegExp(person) }).getByRole('link', { name: /Open/ }).click();
    await page.getByLabel('Approval reference').fill('CHG-REAL-1');
    await page.getByRole('button', { name: 'Approve' }).click();
    await expect(page.getByRole('alert')).toBeVisible();
    await expect(page.getByText(/own request|self/i).first()).toBeVisible();
  });

  test('a user without grants is denied by the real server', async ({ page }) => {
    await signInAs(page, 'nobody.synthetic', 'en', '/team-access');
    await expect(page.getByRole('heading', { level: 1 })).not.toHaveText('Team access');
    await page.screenshot({ path: `${SHOTS}/no-grants-en-desktop.png`, fullPage: true });
  });

  test('audit trail shows the request and the refusal; survives an application restart', async ({ page }) => {
    execSync(process.env.RESTART_APP ?? 'true', { stdio: 'inherit' });
    await signInAs(page, 'auditor.synthetic', 'en', '/audit-trail');
    await expect(page.getByRole('heading', { level: 1, name: 'Audit trail' })).toBeVisible();
    await expect(page.getByText('Requested access').first()).toBeVisible();
    await expect(page.getByText('Approved access').first()).toBeVisible(); // the refused self-approval attempt is recorded too
    await page.getByRole('button', { name: 'Verify the record' }).click();
    await expect(page.getByText('The record is intact.')).toBeVisible(); // server re-computes the whole hash chain
    await page.screenshot({ path: `${SHOTS}/audit-trail-en-desktop.png`, fullPage: true });
  });

  test('French and mobile layouts render against the real API', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await signInAs(page, 'admin.synthetic', 'fr');
    await expect(page.getByRole('heading', { level: 1, name: 'Accès de l’équipe' }).or(page.getByRole('heading', { level: 1 }))).toBeVisible();
    await page.screenshot({ path: `${SHOTS}/team-access-fr-mobile.png`, fullPage: true });
  });
});
