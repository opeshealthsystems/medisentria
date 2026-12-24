import { unfold } from '../e2e/unfold';
import { expect, type Browser, type Page } from '@playwright/test';

// Shared helpers for the journey files. Real browser -> real API -> real PostgreSQL; synthetic users only.
export const SHOTS = process.env.SHOT_DIR ?? 'test-results/real';
export const RUN = Date.now().toString(36);
export const localStamp = (days: number) => { const d = new Date(Date.now() + days * 864e5); d.setSeconds(0, 0); return new Date(d.getTime() - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 16); };
export const day = (days: number) => localStamp(days).slice(0, 10);

/** Server replies of 400 and above, so a journey can prove a page opened without a failing call. */
export const failures = new WeakMap<Page, string[]>();

export async function asUser(browser: Browser, user: string, to: string): Promise<Page> {
  const context = await browser.newContext();
  const page = await context.newPage();
  const bad: string[] = [];
  failures.set(page, bad);
  page.on('response', (r) => { if (r.url().includes('/api/v1/') && r.status() >= 400) bad.push(`${r.request().method()} ${r.url().split('/api/v1')[1]} ${r.status()}`); });
  await page.addInitScript(() => localStorage.setItem('medisentria.lang', 'en'));
  await page.goto(to);
  await expect(page).toHaveURL(/\/sign-in/);
  await page.getByRole('button', { name: /Sign in with your organisation account/ }).click();
  await page.getByRole('button', { name: new RegExp(`\\(${user.replace('.', '\\.')}\\)`) }).click();
  await expect(page).toHaveURL(new RegExp(`${to.replace(/\//g, '\\/')}$`));
  return page;
}

export const field = (page: Page, label: string) => page.getByLabel(label, { exact: true });
/** Data-entry forms wait folded below the lists: opens every one on the page. */
export async function openForms(page: Page) {
  await page.locator('.entry-toggle').first().waitFor();
  await page.locator('.entry-toggle[aria-expanded="false"]').evaluateAll((all) => all.forEach((b) => (b as HTMLElement).click()));
}
export const fill = async (page: Page, values: Record<string, string>) => {
  const first = field(page, Object.keys(values)[0]).first();
  await first.waitFor({ state: 'attached' });
  if (!(await first.isVisible())) await openForms(page);
  for (const [label, value] of Object.entries(values)) await field(page, label).fill(value);
};
/** Presses an action button. The heading of a folded form may carry the same words, so only real action buttons count. */
export const press = (page: Page, name: string) => page.locator('button.btn').and(page.getByRole('button', { name, exact: true })).click();
/** Data-entry forms are folded behind their heading, below the list: opens one. */
export const unfold = (page: Page, title: string) => page.locator('.entry-toggle[aria-expanded=false]').filter({ hasText: title }).first().click();
export const RECORD = /\/records\/[^/]+$/;
export const path = (page: Page) => new URL(page.url()).pathname;

/** Opens a page and proves it rendered with its figures: a level-one heading, no error box, no failed call. */
export async function opensCleanly(page: Page, to: string) {
  const bad = failures.get(page)!;
  bad.length = 0;
  await page.goto(to);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
  await page.waitForLoadState('networkidle');
  await expect(page.locator('.notice.error')).toHaveCount(0);
  expect(bad, `failed calls on ${to}`).toEqual([]);
}

/** A surveillance reporting rule: proposed by one person, approved by another. */
export async function approvedRule(browser: Browser, code: string) {
  const proposer = await asUser(browser, 'policy.synthetic', '/surveillance/cases');
  await unfold(proposer, 'New reporting rule');
  await field(proposer, 'Condition code covered').fill(code);
  await field(proposer, 'Legal basis').fill('Public health act (synthetic)');
  await proposer.getByLabel('Case definition (classification criteria)').fill('Synthetic case definition: confirmed by laboratory result.');
  await press(proposer, 'Propose a rule');
  await expect(proposer.getByRole('row', { name: new RegExp(code) })).toBeVisible();
  const approver = await asUser(browser, 'reviewer.synthetic', '/surveillance/cases');
  await approver.getByLabel('Approval reference').fill(`CHG-${code}-${RUN}`);
  await approver.getByRole('row', { name: new RegExp(code) }).getByRole('button', { name: 'Approve' }).click();
  await expect(approver.getByRole('row', { name: new RegExp(code) }).getByText('Approved')).toBeVisible();
}

/** Reported by the officer, classified confirmed by the district, linked to an episode. */
export async function confirmedEpisode(browser: Browser, code: string, link: string) {
  const officer = await asUser(browser, 'officer.synthetic', '/surveillance/cases');
  await unfold(officer, 'Report a case');
  await field(officer, 'Evidence reference').fill(`evidence:${link}`);
  await field(officer, 'Person link (reference only)').fill(link);
  await field(officer, 'Condition code').fill(code);
  await field(officer, 'Event date and time').fill(localStamp(-0.1));
  await press(officer, 'Report a case signal');
  await expect(officer.getByText('Awaiting classification').first()).toBeVisible();
  const district = await asUser(browser, 'district.synthetic', '/surveillance/cases');
  await district.getByRole('table', { name: 'Case signals' }).getByRole('row').filter({ hasText: code }).filter({ has: district.getByRole('link', { name: 'Open' }) }).first().getByRole('link', { name: 'Open' }).click();
  await field(district, 'Classification').selectOption('CONFIRMED');
  await press(district, 'Classify');
  await expect(district.getByText('Classified').first()).toBeVisible();
  await press(district, 'Link to an episode');
  await expect(district.getByText('Signals in this episode')).toBeVisible();
}

/** A programme definition pack in force: drafted, signed off clinically, approved by the authority and activated by different people. */
export async function packInForce(browser: Browser, programme: string, code: string) {
  await approvedRule(browser, code);
  const steward = await asUser(browser, 'progsteward.synthetic', '/reports/programme-definitions');
  await unfold(steward, 'Draft a programme pack');
  await field(steward, 'Version label').fill(`${programme}-${RUN}`);
  await field(steward, 'Case policy').selectOption({ label: `${code} (ICD-10-WHO 2019)` });
  await field(steward, 'Task workflow').selectOption({ label: 'pack-seed-flow v1' });
  await field(steward, 'Report policy reference').fill(`report-policy:${programme}`);
  await field(steward, 'Sample cases').fill(`f1, Same condition, ICD-10-WHO, 2019, ${code}, 1, yes, yes\nf2, Other condition, ICD-10-WHO, 2019, ZZ9, , no,`);
  await steward.getByLabel('Programme', { exact: true }).last().fill(programme);
  await press(steward, 'Save the draft');
  await expect(steward).toHaveURL(RECORD);
  await press(steward, 'Run the sample cases');
  await expect(steward.getByText('Every sample case behaved as expected.')).toBeVisible();
  const at = path(steward);
  const clinician = await asUser(browser, 'clinician.synthetic', at);
  await field(clinician, 'Approval reference').fill(`clinical:${programme}`);
  await press(clinician, 'Sign off clinically');
  await expect(clinician.getByText('Signed off clinically').first()).toBeVisible();
  const reviewer = await asUser(browser, 'reviewer.synthetic', at);
  await field(reviewer, 'Approval reference').fill(`authority:${programme}`);
  await press(reviewer, 'Approve for the authority');
  await expect(reviewer.getByText('Approved by the authority').first()).toBeVisible();
  await steward.reload();
  await field(steward, 'Approval reference').fill(`activate:${programme}`);
  await press(steward, 'Put into force');
  await expect(steward.locator('.badge', { hasText: 'In force' }).first()).toBeVisible();
}

/** After each journey: on failure print what each open page showed, then close them all so sessions do not pile up. */
export async function closeAll(browser: Browser, failed: boolean) {
  for (const context of browser.contexts()) {
    if (failed) for (const page of context.pages()) console.log('PAGE', page.url(), (await page.locator('main').innerText().catch(() => '')).replace(/\s+/g, ' ').slice(0, 900), '| FAILED CALLS:', (failures.get(page) ?? []).join('; '));
    await context.close();
  }
}
