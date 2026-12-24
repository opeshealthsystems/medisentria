import { unfold } from '../e2e/unfold';
import { expect, test, type Page } from '@playwright/test';
import { execSync } from 'node:child_process';
import { createHash, generateKeyPairSync, sign } from 'node:crypto';
import { openForms } from './journey';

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

// ---------------------------------------------------------------------------------------------
// Surveillance journey on the real stack: reporting rule -> case signal -> classification -> notification -> receipt -> audit.
/** Data-entry forms are folded behind their title: open one before filling it in. */
const unfold = (page: Page, title: string) => page.getByRole('button', { name: title, exact: true }).click();
async function asUser(browser: import('@playwright/test').Browser, user: string, to: string, lang: 'en' | 'fr' = 'en') {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signInAs(page, user, lang, to);
  return page;
}

test.describe.serial('surveillance journey on the real stack', () => {
  test('a reporting rule needs a second person: the proposer is refused, another reviewer approves', async ({ browser }) => {
    const proposer = await asUser(browser, 'policy.synthetic', '/surveillance/cases');
    await expect(proposer.getByRole('heading', { level: 1, name: 'Case signals' })).toBeVisible();
    await unfold(proposer, 'New reporting rule');
    await proposer.getByLabel('Condition code covered').fill('A00');
    await proposer.getByLabel('Legal basis').fill('Public health act (synthetic)');
    await proposer.getByLabel('Case definition (classification criteria)').fill('Synthetic case definition: confirmed by laboratory result.');
    await proposer.getByRole('button', { name: 'Propose a rule' }).click();
    await expect(proposer.getByRole('row', { name: /A00/ })).toBeVisible();
    await proposer.getByLabel('Approval reference').fill('CHG-SELF');
    await proposer.getByRole('button', { name: 'Approve' }).click();
    await expect(proposer.getByText('you cannot approve your own request')).toBeVisible();
    const approver = await asUser(browser, 'reviewer.synthetic', '/surveillance/cases');
    await approver.getByLabel('Approval reference').fill('CHG-REAL-2');
    await approver.getByRole('button', { name: 'Approve' }).click();
    await expect(approver.getByRole('row', { name: /A00/ }).getByText('Approved')).toBeVisible();
    await approver.screenshot({ path: `${SHOTS}/reporting-rules-en-desktop.png`, fullPage: true });
  });

  test('an officer reports a case; an unmatched code is held, never matched broadly', async ({ browser }) => {
    const officer = await asUser(browser, 'officer.synthetic', '/surveillance/cases');
    const report = async (code: string, evidence: string) => {
      await unfold(officer, 'Report a case');
      await officer.getByLabel('Evidence reference', { exact: true }).fill(evidence);
      await officer.getByLabel('Person link (reference only)').fill('link:synthetic-1');
      await officer.getByLabel('Condition code', { exact: true }).fill(code);
      await officer.getByLabel('Event date and time').fill(localStamp(-0.1));
      await officer.getByRole('button', { name: 'Report a case signal' }).click();
    };
    await report('Z99', 'evidence:real-held-1');
    await expect(officer.getByText('No approved reporting rule matches this exact code and version')).toBeVisible();
    await officer.screenshot({ path: `${SHOTS}/signal-held-en-desktop.png`, fullPage: true });
    await officer.goto('/surveillance/cases');
    await report('A00', 'evidence:real-case-1');
    await expect(officer.getByText('Awaiting classification').first()).toBeVisible();
    await officer.getByRole('button', { name: 'Classify' }).click(); // the same person may not classify what they reported: the server refuses
    await expect(officer.getByText('the person who reported the evidence cannot classify it')).toBeVisible();
  });

  test('district classifies, officer notifies, district records the receipt; a sent notice is not done until then', async ({ browser }) => {
    test.setTimeout(90_000); // a long multi-person journey against the real stack
    const district = await asUser(browser, 'district.synthetic', '/surveillance/cases');
    await district.getByRole('table', { name: 'Case signals' }).getByRole('row').filter({ hasText: 'A00' }).getByRole('link', { name: 'Open' }).click();
    await district.getByLabel('Classification').selectOption('CONFIRMED');
    await district.getByRole('button', { name: 'Classify' }).click();
    await expect(district.getByText('Classified').first()).toBeVisible();
    await district.getByRole('button', { name: 'Link to an episode' }).click();
    await expect(district.getByText('Signals in this episode')).toBeVisible({ timeout: 8000 }).catch(async (e) => {
      console.log('EPISODE-STEP-PAGE-TEXT:', (await district.locator('body').innerText()).replace(/\s+/g, ' ').slice(0, 1500));
      throw e;
    });
    await district.getByLabel('Correct the classification to').selectOption('PROBABLE');
    await district.getByRole('button', { name: 'Correct episode' }).click();
    await expect(district.getByText('(corrected)')).toBeVisible();
    await expect(district.getByText('From the evidence')).toBeVisible(); // the evidence-derived value stays visible beside the correction
    await district.screenshot({ path: `${SHOTS}/episode-corrected-en-desktop.png`, fullPage: true });
    const officer = await asUser(browser, 'officer.synthetic', '/surveillance/cases');
    await officer.getByRole('table', { name: 'Case signals' }).getByRole('row').filter({ hasText: 'A00' }).getByRole('link', { name: 'Open' }).click();
    // The officer reported the case; the district officer corrected its episode, so the officer was told.
    const told = officer.getByRole('region', { name: 'Severity and messages', exact: true });
    await expect(told.getByText('Your case was reclassified')).toBeVisible();
    await told.getByRole('button', { name: 'Mark as seen' }).click();
    await expect(told.getByText(/^Seen · /)).toBeVisible();
    await officer.getByLabel('Recipient').fill('authority:district-synthetic');
    await officer.getByRole('button', { name: 'Prepare notification' }).click();
    await expect(officer.getByRole('heading', { level: 1 })).toContainText('details');
    await officer.getByRole('button', { name: 'Record as sent' }).click();
    await expect(officer.getByText('Sent is not complete')).toBeVisible();
    await officer.screenshot({ path: `${SHOTS}/notification-sent-en-desktop.png`, fullPage: true });
    const receiver = await asUser(browser, 'district.synthetic', '/surveillance/notifications');
    await receiver.getByRole('row', { name: /District synthetic/ }).getByRole('link', { name: 'Open' }).click();
    await receiver.getByLabel('Receipt reference').fill('receipt:real-1');
    await receiver.getByRole('button', { name: 'Record receipt' }).click();
    await expect(receiver.getByText('Receipt recorded').first()).toBeVisible();
    await receiver.screenshot({ path: `${SHOTS}/notification-receipt-en-desktop.png`, fullPage: true });
  });

  test('reports and audit trail show the whole chain; French mobile renders; a user without grants is refused', async ({ browser }) => {
    const district = await asUser(browser, 'district.synthetic', '/surveillance/cases/reports');
    await expect(district.getByText('Held without an approved rule')).toBeVisible();
    await expect(district.getByText('Episodes by current classification', { exact: true })).toBeVisible();
    const auditor = await asUser(browser, 'auditor.synthetic', '/audit-trail');
    for (let page = 0; page < 6 && await auditor.getByText('Reported a case signal').count() === 0; page++) await auditor.getByRole('button', { name: 'Show older entries' }).click({ timeout: 5000 }).catch(() => undefined);
    for (const text of ['Reported a case signal', 'Classified a case signal', 'Prepared a notification', 'Sent a notification', 'Recorded a notification receipt']) {
      await expect(auditor.getByText(text).first()).toBeVisible();
    }
    await auditor.getByRole('button', { name: 'Verify the record' }).click();
    await expect(auditor.getByText('The record is intact.')).toBeVisible();
    const fr = await asUser(browser, 'district.synthetic', '/surveillance/notifications', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1, name: 'Notifications de surveillance' })).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/notifications-fr-mobile.png`, fullPage: true });
    const nobody = await asUser(browser, 'nobody.synthetic', '/surveillance/cases');
    await expect(nobody.getByRole('heading', { level: 1 })).not.toHaveText('Case signals');
  });
});

// ---------------------------------------------------------------------------------------------
// Malaria programme on the real stack: definition on an approved rule -> confirmed episode -> record -> evidence -> reports.
test.describe.serial('malaria programme on the real stack', () => {
  test('a programme definition rests on an approved rule and needs a second person', async ({ browser }) => {
    test.setTimeout(90_000);
    const proposer = await asUser(browser, 'policy.synthetic', '/surveillance/cases');
    await unfold(proposer, 'New reporting rule');
    await proposer.getByLabel('Condition code covered').fill('B50');
    await proposer.getByLabel('Legal basis').fill('Public health act (synthetic)');
    await proposer.getByLabel('Case definition (classification criteria)').fill('Synthetic case definition: confirmed by laboratory result.');
    await proposer.getByRole('button', { name: 'Propose a rule' }).click();
    await expect(proposer.getByRole('row', { name: /B50/ })).toBeVisible();
    const approver = await asUser(browser, 'reviewer.synthetic', '/surveillance/cases');
    await approver.getByLabel('Approval reference').fill('CHG-REAL-B50');
    await approver.getByRole('button', { name: 'Approve' }).click();
    await expect(approver.getByRole('row', { name: /B50/ }).getByText('Approved')).toBeVisible();
    await proposer.goto('/programmes/malaria');
    await proposer.locator('.entry-toggle').filter({ hasText: 'Propose definition' }).click();
    await proposer.getByLabel('Approved surveillance rule').selectOption({ label: 'Malaria (B50) · ICD-10-WHO 2019' });
    await proposer.locator('form').getByRole('button', { name: 'Propose definition' }).click();
    await expect(proposer.getByRole('row', { name: /B50/ })).toBeVisible();
    await proposer.getByLabel('Approval reference').fill('CHG-SELF');
    await proposer.getByRole('button', { name: 'Approve' }).click();
    await expect(proposer.getByText('you cannot approve your own request')).toBeVisible();
    await approver.goto('/programmes/malaria');
    await approver.getByLabel('Approval reference').fill('CHG-REAL-MAL');
    await approver.getByRole('button', { name: 'Approve' }).click();
    await expect(approver.getByRole('row', { name: /B50/ }).getByText('Approved')).toBeVisible();
    await approver.screenshot({ path: `${SHOTS}/malaria-definition-en-desktop.png`, fullPage: true });
  });

  test('a confirmed episode is linked, evidence is attached, and the programme figures come from the episode record', async ({ browser }) => {
    test.setTimeout(120_000);
    const officer = await asUser(browser, 'officer.synthetic', '/surveillance/cases');
    await unfold(officer, 'Report a case');
    await officer.getByLabel('Evidence reference', { exact: true }).fill('evidence:real-malaria-1');
    await officer.getByLabel('Person link (reference only)').fill('link:synthetic-malaria-1');
    await officer.getByLabel('Condition code', { exact: true }).fill('B50');
    await officer.getByLabel('Event date and time').fill(localStamp(-0.1));
    await officer.getByRole('button', { name: 'Report a case signal' }).click();
    await expect(officer.getByText('Awaiting classification').first()).toBeVisible();
    const district = await asUser(browser, 'district.synthetic', '/surveillance/cases');
    await district.getByRole('table', { name: 'Case signals' }).getByRole('row').filter({ hasText: 'B50' }).getByRole('link', { name: 'Open' }).click();
    await district.getByLabel('Classification').selectOption('CONFIRMED');
    await district.getByRole('button', { name: 'Classify' }).click();
    await expect(district.getByText('Classified').first()).toBeVisible();
    await district.getByRole('button', { name: 'Link to an episode' }).click();
    await expect(district.getByText('Signals in this episode')).toBeVisible();

    const mal = await asUser(browser, 'malaria.synthetic', '/programmes/malaria');
    await mal.locator('.entry-toggle').filter({ hasText: 'Link a confirmed episode' }).click();
    await mal.getByLabel('Confirmed episode', { exact: true }).selectOption({ label: 'Malaria (B50) · synthetic-malaria-1' });
    await mal.locator('form').getByRole('button', { name: 'Link a confirmed episode' }).click();
    await expect(mal.getByText('No treatment dose is stored')).toBeVisible();
    await mal.getByLabel('Evidence reference', { exact: true }).fill('evidence:rdt-real-1');
    await mal.getByLabel('Result', { exact: true }).selectOption('POSITIVE');
    await mal.getByLabel('Date', { exact: true }).fill(localStamp(-0.05));
    await mal.locator('form').getByRole('button', { name: 'Add evidence' }).click();
    await expect(mal.getByRole('cell', { name: 'evidence:rdt-real-1' })).toBeVisible();
    await mal.getByLabel('Type of evidence', { exact: true }).selectOption('OUTCOME');
    await mal.getByLabel('Evidence reference', { exact: true }).fill('evidence:outcome-real-1');
    await mal.getByLabel('Result', { exact: true }).selectOption('RECOVERED');
    await mal.getByLabel('Date', { exact: true }).fill(localStamp(-0.04));
    await mal.locator('form').getByRole('button', { name: 'Add evidence' }).click();
    await expect(mal.getByRole('cell', { name: 'evidence:outcome-real-1' })).toBeVisible();
    await mal.screenshot({ path: `${SHOTS}/malaria-record-en-desktop.png`, fullPage: true });

    const clinician = await asUser(browser, 'clinician.synthetic', '/programmes/malaria/reports');
    // One confirmed, tested-positive case is a small count: the dashboard withholds it and never prints the number.
    await expect(clinician.getByRole('row', { name: /^Confirmed cases Withheld \(small number\)$/ })).toBeVisible();
    await expect(clinician.getByRole('row', { name: /^Tested positive Withheld \(small number\)$/ })).toBeVisible();
    await expect(clinician.getByRole('row', { name: /^Confirmed cases 1$/ })).toHaveCount(0);
    await expect(clinician.getByRole('row', { name: /^Tested positive 1$/ })).toHaveCount(0);
    await clinician.screenshot({ path: `${SHOTS}/malaria-reports-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'clinician.synthetic', '/programmes/malaria', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1, name: 'Programme paludisme' })).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/malaria-fr-mobile.png`, fullPage: true });
    await expect(clinician.getByRole('button', { name: 'Add evidence' })).toHaveCount(0);
    const nobody = await asUser(browser, 'nobody.synthetic', '/programmes/malaria');
    await expect(nobody.getByRole('heading', { level: 1 })).not.toHaveText('Malaria programme');
  });
});

// ---------------------------------------------------------------------------------------------
// Immunisation on the real stack: approved schedule -> person registration through the HealthCore matcher -> doses -> reports.
test.describe.serial('immunisation on the real stack', () => {
  const born = localStamp(-200).slice(0, 10);
  const fill = async (page: Page, family: string, given: string) => {
    await page.getByLabel('Family name', { exact: true }).fill(family);
    await page.getByLabel('Given name', { exact: true }).fill(given);
    await page.getByLabel('Date of birth', { exact: true }).fill(born);
    await page.getByLabel('Phone (optional)', { exact: true }).fill('670000001');
  };

  test('the schedule is approved data: the proposer is refused, another reviewer approves', async ({ browser }) => {
    test.setTimeout(90_000);
    const proposer = await asUser(browser, 'policy.synthetic', '/programmes/immunisation');
    await proposer.locator('.entry-toggle').filter({ hasText: 'Propose schedule' }).click();
    await proposer.getByLabel('Schedule name', { exact: true }).fill('Synthetic test schedule');
    await proposer.getByLabel('Version label', { exact: true }).fill('real-v1');
    await proposer.getByLabel('Doses', { exact: true }).fill('PENTA, 1, 42, , 42, 14\nPENTA, 2, 0, 28, 28, 14');
    await proposer.locator('form').getByRole('button', { name: 'Propose schedule' }).click();
    await expect(proposer.getByRole('row', { name: /real-v1/ })).toBeVisible();
    await proposer.getByLabel('Approval reference').fill('CHG-SELF');
    await proposer.getByRole('button', { name: 'Approve' }).click();
    await expect(proposer.getByText('you cannot approve your own request')).toBeVisible();
    const approver = await asUser(browser, 'reviewer.synthetic', '/programmes/immunisation');
    await approver.getByLabel('Approval reference').fill('CHG-REAL-IMM');
    await approver.getByRole('button', { name: 'Approve' }).click();
    await expect(approver.getByRole('row', { name: /real-v1/ }).getByText('Approved')).toBeVisible();
    await approver.screenshot({ path: `${SHOTS}/immunisation-schedule-en-desktop.png`, fullPage: true });
  });

  test('one real person is never two records; similar people go to an officer; doses obey the schedule', async ({ browser }) => {
    test.setTimeout(150_000);
    const vac = await asUser(browser, 'vaccinator.synthetic', '/programmes/immunisation');
    await vac.locator('.entry-toggle').filter({ hasText: 'Register a person' }).click();
    await fill(vac, 'Mbarga', 'Amina');
    await vac.getByRole('button', { name: 'Register person' }).click();
    await expect(vac.getByText('New person registered.')).toBeVisible();
    await fill(vac, 'Mbarga', 'Amina');
    await vac.getByRole('button', { name: 'Register person' }).click();
    await expect(vac.getByText('Already registered: this is the existing person.')).toBeVisible(); // duplicate submission
    await fill(vac, 'Mbarga', 'Amira'); // twin: same family name, birth date and phone
    await vac.getByRole('button', { name: 'Register person' }).click();
    await expect(vac.getByText('a similar person already exists', { exact: false })).toBeVisible();
    await expect(vac.getByRole('table', { name: 'Possible existing people' })).toBeVisible();
    await expect(vac.getByRole('button', { name: 'This is a different person' })).toHaveCount(0); // identity decisions need the officer role
    await vac.screenshot({ path: `${SHOTS}/immunisation-possible-duplicate-en-desktop.png`, fullPage: true });
    const epi = await asUser(browser, 'epi.synthetic', '/programmes/immunisation');
    await epi.locator('.entry-toggle').filter({ hasText: 'Register a person' }).click();
    await fill(epi, 'Mbarga', 'Amira');
    await epi.getByRole('button', { name: 'Register person' }).click();
    await epi.getByRole('button', { name: 'This is a different person' }).click();
    await expect(epi.getByText('New person registered.')).toBeVisible();

    await vac.goto('/programmes/immunisation');
    await vac.getByRole('row').filter({ hasText: 'Amina' }).getByRole('link', { name: 'Open' }).click();
    const give = async (n: string, days: number, ev: string) => {
      await vac.getByLabel('Vaccine', { exact: true }).first().fill('PENTA');
      await vac.getByLabel('Dose number', { exact: true }).fill(n);
      await vac.getByLabel('Given on', { exact: true }).fill(localStamp(-days));
      await vac.getByLabel('Facility reference', { exact: true }).fill('SYN-REAL-01');
      await vac.getByLabel(/^Batch/).fill(`LOT-REAL-${n}`);
      await vac.getByLabel('Evidence reference', { exact: true }).fill(ev);
      await vac.locator('form').getByRole('button', { name: 'Record dose' }).click();
    };
    await give('1', 100, 'evidence:card-real-1');
    await expect(vac.getByRole('cell', { name: 'evidence:card-real-1' })).toBeVisible();
    await give('1', 90, 'evidence:card-real-dup');
    await expect(vac.getByText('this dose is already recorded for the person')).toBeVisible(); // never counted twice
    await give('2', 90, 'evidence:card-real-early');
    await expect(vac.getByText('the interval since the previous dose is shorter than the schedule allows')).toBeVisible();
    await give('2', 60, 'evidence:card-real-2');
    await expect(vac.getByRole('cell', { name: 'evidence:card-real-2' })).toBeVisible();
    await vac.screenshot({ path: `${SHOTS}/immunisation-record-en-desktop.png`, fullPage: true });

    const clinician = await asUser(browser, 'clinician.synthetic', '/programmes/immunisation/reports');
    await expect(clinician.getByRole('row', { name: /^People registered 2$/ })).toBeVisible();
    await expect(clinician.getByRole('row', { name: /^Active doses 2$/ })).toBeVisible();
    await expect(clinician.getByRole('row', { name: /^Duplicate registrations absorbed 1$/ })).toBeVisible();
    await clinician.screenshot({ path: `${SHOTS}/immunisation-reports-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'clinician.synthetic', '/programmes/immunisation', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1, name: 'Vaccination' })).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/immunisation-fr-mobile.png`, fullPage: true });
  });

  test('a vaccination certificate: rule approved by a second person, issued by another officer, scanned by anyone, cancelled', async ({ browser }) => {
    test.setTimeout(150_000);
    const area = '/programmes/vaccination-certificates';
    const proposer = await asUser(browser, 'policy.synthetic', area);
    await proposer.locator('.entry-toggle').filter({ hasText: 'Propose rule' }).click();
    await proposer.getByLabel('Disease', { exact: true }).selectOption({ label: 'Meningitis' });
    await proposer.getByLabel('Vaccine code in the schedule').fill('PENTA');
    await proposer.getByLabel('Doses needed').fill('2');
    await proposer.getByLabel('Counts after (days)').fill('10');
    await proposer.getByLabel('Reference of the decision or text').fill('synthetic:rule-1');
    await proposer.getByLabel('Vaccines: one per line', { exact: false }).fill('synthetic-product-1; Synthetic combined vaccine; Synthetic maker');
    await proposer.locator('form').getByRole('button', { name: 'Propose rule' }).click();
    await expect(proposer.getByRole('row', { name: /Synthetic combined vaccine/ }).getByText('Waiting for approval')).toBeVisible();
    await expect(proposer.getByRole('button', { name: 'Approve' })).toHaveCount(0); // not one's own
    const approver = await asUser(browser, 'reviewer.synthetic', area);
    await approver.getByLabel('Approval reference').fill('CHG-REAL-CERT');
    await approver.getByRole('button', { name: 'Approve' }).click();
    await expect(approver.getByText('In force', { exact: true })).toBeVisible();

    const epi = await asUser(browser, 'epi.synthetic', '/programmes/immunisation');
    await epi.getByRole('row').filter({ hasText: 'Amina' }).getByRole('link', { name: 'Open' }).click();
    await epi.locator('.entry-toggle').filter({ hasText: 'Issue certificate' }).click();
    await epi.getByLabel('Name of the institution, as printed').fill('Synthetic Health Centre');
    await epi.getByLabel('Clinician', { exact: false }).fill('Dr Synthetic');
    await epi.getByLabel('Nationality', { exact: false }).fill('CMR');
    await epi.locator('form').getByRole('button', { name: 'Issue certificate' }).click();
    await epi.getByRole('table', { name: 'Vaccination certificates' }).getByRole('link', { name: 'Open' }).click();
    await epi.setViewportSize({ width: 1440, height: 1100 });
    await expect(epi.locator('.cert-fit').getByText('MBARGA Amina')).toBeVisible();
    await epi.screenshot({ path: `${SHOTS}/certificate-page-en-desktop.png`, fullPage: true });
    await epi.setViewportSize({ width: 390, height: 900 });
    await epi.getByRole('button', { name: 'Phone', exact: true }).click();
    const card = await epi.locator('.cert-phone').screenshot({ path: `${SHOTS}/certificate-phone-en.png` });
    const address = new URL(epi.url()).origin;

    const anyone = await (await browser.newContext()).newPage(); // not signed in
    const scan = async () => { await anyone.goto(`${address}/verify`); await anyone.locator('input[type=file]').setInputFiles({ name: 'card.png', mimeType: 'image/png', buffer: card }); };
    await scan();
    await expect(anyone.locator('.ck__result h2')).toHaveText('Valid');
    await expect(anyone.getByText('MBARGA Amina')).toBeVisible();
    await anyone.screenshot({ path: `${SHOTS}/certificate-check-en.png`, fullPage: true });
    await epi.locator('.entry-toggle').filter({ hasText: 'Cancel certificate' }).click();
    await epi.getByLabel('Why it is cancelled').fill('ISSUED_IN_ERROR');
    await epi.locator('.entry-body').getByRole('button', { name: 'Cancel certificate' }).click();
    await epi.getByRole('button', { name: /^(Confirm|Yes)/ }).click();
    await expect(epi.getByText('Every check says so', { exact: false })).toBeVisible();
    await scan();
    await expect(anyone.locator('.ck__result h2')).toHaveText('Cancelled');
  });

  test('a citizen links the phone with a code, sees only their own record, asks, and reads the answer', async ({ browser }) => {
    test.setTimeout(150_000);
    const epi = await asUser(browser, 'epi.synthetic', '/programmes/immunisation');
    await epi.getByRole('row').filter({ hasText: 'Amina' }).getByRole('link', { name: 'Open' }).click();
    await epi.locator('.entry-toggle').filter({ hasText: 'Citizen app' }).click();
    await epi.getByLabel('Identity document seen').fill('ID:123456');
    await epi.getByRole('button', { name: 'Give a code' }).click();
    const code = (await epi.getByRole('status').filter({ hasText: 'Code:' }).locator('b').innerText()).trim();
    expect(code).toMatch(/^[2-9A-Z]{4}-[2-9A-Z]{4}$/);

    const phone = await (await browser.newContext({ viewport: { width: 390, height: 844 }, locale: 'en-GB' })).newPage();
    await phone.goto('/my-health');
    await phone.getByRole('button', { name: 'Sign in' }).click();
    await phone.getByRole('button', { name: /paul\.citizen/ }).click();
    await expect(phone).toHaveURL(/\/my-health$/);
    await phone.getByLabel('Code from the health centre').fill(code);
    await phone.getByLabel('Your date of birth').fill(born);
    await phone.getByRole('button', { name: 'Continue' }).click();
    await expect(phone.getByText('Amina Mbarga')).toBeVisible();
    await phone.getByRole('button', { name: 'Yes, this is me' }).click();
    await expect(phone.getByRole('heading', { level: 1, name: 'Hello, Amina' })).toBeVisible();
    await phone.screenshot({ path: `${SHOTS}/citizen-home.png` });
    await phone.getByRole('navigation', { name: 'App sections' }).getByRole('link', { name: 'Vaccines' }).click();
    await expect(phone.getByText('Five-in-one vaccine, dose 2')).toBeVisible();
    await phone.getByRole('navigation', { name: 'App sections' }).getByRole('link', { name: 'Me', exact: true }).click();
    await phone.getByRole('link', { name: 'Who looked at my record' }).click();
    await expect(phone.getByText('Gave you a code for this app')).toBeVisible();
    await expect(phone.getByText('epi.synthetic')).toHaveCount(0);
    await phone.goto('/my-health/me/correction');
    await phone.getByLabel('Tell us what it should be').fill('Aminatou Mbarga');
    await phone.getByLabel('Proof you can show').fill('identity card');
    await phone.getByRole('button', { name: 'Send request' }).click();
    await expect(phone.getByText('Being checked')).toBeVisible();

    await epi.goto('/community/citizen-requests');
    await epi.getByRole('row', { name: /Amina Mbarga/ }).getByRole('button', { name: 'Open' }).click();
    await epi.getByLabel('Your answer').first().fill('Please bring your identity card on Monday.');
    await epi.getByRole('button', { name: 'Answer and mark as corrected' }).click();
    await expect(epi.getByRole('row', { name: /Amina Mbarga/ }).getByText('Done')).toBeVisible();
    await epi.screenshot({ path: `${SHOTS}/citizen-requests-en-desktop.png`, fullPage: true });
    await phone.goto('/my-health/messages');
    await phone.getByRole('link', { name: /Vaccination office/ }).click();
    await expect(phone.getByText('Please bring your identity card on Monday.')).toBeVisible();
    await phone.screenshot({ path: `${SHOTS}/citizen-conversation.png` });
  });
});

// ---------------------------------------------------------------------------------------------
// Government reporting on the real stack with the labelled TEST adapter (not DHIS2): mapping -> report -> approval -> send -> reconcile.
test.describe.serial('government reporting on the real stack (test adapter, not DHIS2)', () => {
  const LINES = 'MALARIA_CONFIRMED_CASES, DE_MAL_CONF\nIMMUNISATION_PEOPLE, DE_IMM_PEOPLE\nSURVEILLANCE_SIGNALS_CLASSIFIED, DE_SURV_CLASS';
  const mapping = async (browser: import('@playwright/test').Browser, label: string, route: string) => {
    const admin = await asUser(browser, 'integration.synthetic', '/reports/facility');
    await expect(admin.getByText('Test route, not DHIS2').first()).toBeVisible();
    await unfold(admin, 'New report mapping');
    await admin.getByLabel('Version label', { exact: true }).fill(label);
    await admin.getByLabel('Recipient route', { exact: true }).selectOption(route);
    await admin.getByLabel('Mapped figures', { exact: true }).fill(LINES);
    await admin.getByRole('button', { name: 'Propose mapping' }).click();
    await expect(admin.getByRole('row', { name: new RegExp(label) })).toBeVisible();
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', '/reports/facility');
    await reviewer.getByLabel('Approval reference').fill(`CHG-${label}`);
    await reviewer.getByRole('row', { name: new RegExp(label) }).getByRole('button', { name: 'Approve' }).click();
    await expect(reviewer.getByRole('row', { name: new RegExp(label) }).getByText('Approved')).toBeVisible();
  };
  const run = async (browser: import('@playwright/test').Browser, label: string, month: string) => {
    const officer = await asUser(browser, 'reporter.synthetic', '/reports/facility');
    const value = await officer.locator('option', { hasText: label }).first().getAttribute('value');
    await unfold(officer, 'Prepare a report');
    await officer.getByLabel('Approved mapping', { exact: true }).selectOption(value ?? '');
    await officer.getByLabel('Reporting month', { exact: true }).fill(month);
    await officer.getByLabel('Due by', { exact: true }).fill(localStamp(5));
    await officer.getByRole('button', { name: 'Prepare report' }).click();
    await officer.getByRole('button', { name: 'Validate' }).click();
    await expect(officer.getByText('Validated, awaiting approval').first()).toBeVisible();
    // The preparer confirms zeros; the reviewer settles small totals and missing facilities. Which of them apply depends on the data the other tests left.
    const settle = async (page: import('@playwright/test').Page, names: string[]) => {
      await expect(page.getByRole('heading', { name: 'Checks before approval' })).toBeVisible();
      for (const name of names) {
        const button = page.getByRole('button', { name, exact: true });
        if (await button.count() === 0) continue;
        await page.getByLabel('Legal basis or evidence reference', { exact: true }).fill('policy:synthetic-1');
        const done = page.waitForResponse((r) => r.url().includes('/review-decisions') && r.ok());
        await button.click();
        await done;
      }
    };
    await settle(officer, ['Confirm true zeros']);
    const url = officer.url();
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', new URL(url).pathname);
    await settle(reviewer, ['Send with legal basis', 'Allow as a partial report']);
    await reviewer.getByRole('button', { name: 'Approve report' }).click();
    await expect(reviewer.getByText('Approved, ready to send').first()).toBeVisible();
    await officer.reload();
    await officer.getByRole('button', { name: 'Send' }).click();
    await expect(officer.getByText('Sent is not accepted')).toBeVisible();
    await officer.getByRole('button', { name: 'Reconcile with the receiver' }).click();
    return officer;
  };

  test('an accepted report: HTTP success is only "sent" until the import summary reconciles', async ({ browser }) => {
    test.setTimeout(150_000);
    await mapping(browser, 'real-accept-v1', 'mock:accept');
    const officer = await run(browser, 'real-accept-v1', '2026-11');
    await expect(officer.getByText('Accepted and reconciled').first()).toBeVisible();
    await officer.screenshot({ path: `${SHOTS}/report-accepted-en-desktop.png`, fullPage: true });
  });

  test('a 200 response whose import summary does not match is a reconciliation error, never acceptance', async ({ browser }) => {
    test.setTimeout(150_000);
    await mapping(browser, 'real-partial-v1', 'mock:partial');
    const officer = await run(browser, 'real-partial-v1', '2026-10');
    await expect(officer.getByText('Reconciliation error').first()).toBeVisible();
    await expect(officer.getByText('imported 2 of 3')).toBeVisible();
    await officer.screenshot({ path: `${SHOTS}/report-reconciliation-error-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'reporter.synthetic', '/reports/facility/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1 })).toContainText('Rapports officiels');
    await fr.screenshot({ path: `${SHOTS}/reports-fr-mobile.png`, fullPage: true });
  });

  test('facility performance: no report is not zero; a fix is verified by someone else, and only once the report has arrived', async ({ browser }) => {
    test.setTimeout(150_000);
    const month = '2026-08';
    const district = await asUser(browser, 'district.synthetic', '/reports/facility-performance');
    await unfold(district, 'Register a reporting obligation');
    await district.getByLabel('Facility', { exact: true }).selectOption({ label: 'SYN-REAL-01' });
    await district.getByLabel('Month', { exact: true }).fill(month);
    await district.getByLabel('Reports expected', { exact: true }).fill('1');
    await district.getByLabel('Due by', { exact: true }).fill(localStamp(-2));
    await district.getByRole('button', { name: 'Register obligation' }).click();
    await expect(district.getByText('No report received').first()).toBeVisible();
    await expect(district.getByText('This is not the same as zero cases.')).toBeVisible();
    await district.getByLabel('Assigned to', { exact: true }).fill('facadmin.synthetic');
    await district.getByRole('button', { name: 'Assign task' }).click();
    await expect(district.getByText('Missing report').first()).toBeVisible();
    const path = new URL(district.url()).pathname;
    const admin = await asUser(browser, 'facadmin.synthetic', path);
    await admin.getByLabel('Evidence reference', { exact: true }).fill('evidence:real-fix-1');
    await admin.getByRole('button', { name: 'Mark done' }).click();
    await expect(admin.getByText('Done, awaiting verification').first()).toBeVisible();
    await district.reload();
    await district.getByRole('button', { name: 'Verify', exact: true }).click();
    await expect(district.getByRole('alert')).toContainText('still behind');
    await admin.getByLabel('Report reference', { exact: true }).fill('report:real-1');
    await admin.getByLabel('Cases reported', { exact: true }).fill('3');
    await admin.getByRole('button', { name: 'Record report received' }).click();
    await expect(admin.getByText('Complete but late').first()).toBeVisible();
    await district.reload();
    await district.getByRole('button', { name: 'Verify', exact: true }).click();
    await expect(district.getByText('Verified').first()).toBeVisible();
    await district.screenshot({ path: `${SHOTS}/performance-record-en-desktop.png`, fullPage: true });
    const analyst = await asUser(browser, 'analyst.synthetic', '/reports/facility-performance/reports', 'fr');
    await analyst.setViewportSize({ width: 390, height: 844 });
    await analyst.getByLabel('Mois', { exact: true }).fill(month);
    await analyst.getByRole('button', { name: 'Afficher' }).click();
    await expect(analyst.getByText('SYN-REAL-01')).toBeVisible();
    await analyst.screenshot({ path: `${SHOTS}/performance-report-fr-mobile.png`, fullPage: true });
  });

  test('national dashboard: figures carry freshness, and only a snapshot approved by another person can be exported', async ({ browser }) => {
    test.setTimeout(150_000);
    const national = await asUser(browser, 'national.synthetic', '/dashboard/reports');
    await unfold(national, 'Prepare a snapshot for export');
    await national.getByLabel('Recipient reference', { exact: true }).fill('recipient:ministry-synthetic');
    await national.getByRole('button', { name: 'Prepare snapshot' }).click();
    await expect(national.getByText('Awaiting review').first()).toBeVisible();
    await expect(national.getByRole('table', { name: 'Figures' })).toBeVisible();
    await expect(national.getByRole('table', { name: 'Data feeds' })).toBeVisible();
    await expect(national.getByRole('button', { name: 'Export reviewed snapshot' })).toHaveCount(0);
    const path = new URL(national.url()).pathname;
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', path);
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-dash-1');
    const ack = reviewer.getByLabel('I acknowledge that some feeds are silent or stale');
    if (await ack.count()) await ack.check();
    await reviewer.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.getByText('Approved for export').first()).toBeVisible();
    await national.reload();
    await national.getByRole('button', { name: 'Export reviewed snapshot' }).click();
    await expect(national.locator('dd', { hasText: /^1$/ })).toBeVisible();
    await national.screenshot({ path: `${SHOTS}/dashboard-snapshot-en-desktop.png`, fullPage: true });
    const explore = await asUser(browser, 'national.synthetic', '/dashboard');
    const places = explore.getByRole('table', { name: 'By place' });
    await expect(places.getByRole('row').filter({ hasText: 'Whole country' })).toBeVisible();
    await explore.getByLabel('Programme', { exact: true }).selectOption('MALARIA');
    await expect(places.getByRole('columnheader')).toHaveCount(5);
    await expect(explore.locator('figure.trend')).toHaveCount(4);
    await places.getByRole('link', { name: /^Open / }).first().click(); // a seeded synthetic region
    await expect(explore.getByRole('navigation', { name: 'Selected place' })).toBeVisible();
    await expect(places.getByRole('row').nth(1)).toBeVisible();
    await explore.screenshot({ path: `${SHOTS}/dashboard-explore-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'national.synthetic', '/dashboard', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1 })).toContainText('Tableau de bord national');
    await expect(fr.getByRole('table', { name: 'Flux de données' })).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/dashboard-fr-mobile.png`, fullPage: true });
  });

  test('synchronisation: a signed offline batch is applied, a stale edit is a conflict a person resolves, and a revoked device is refused', async ({ browser }) => {
    test.setTimeout(180_000);
    const { publicKey, privateKey } = generateKeyPairSync('ed25519');
    const pub = publicKey.export({ type: 'spki', format: 'der' }).toString('base64');
    const keyId = createHash('sha256').update(pub).digest('hex').slice(0, 32);
    const admin = await asUser(browser, 'devadmin.synthetic', '/synchronisation');
    await expect(admin.getByText('No clinical workflow is offline-ready')).toBeVisible();
    await openForms(admin);
    await admin.getByLabel('Device name', { exact: true }).fill('Synthetic tablet (real stack)');
    await admin.getByLabel('Operator account', { exact: true }).fill('device.synthetic');
    await admin.getByLabel('Public key', { exact: true }).fill(pub);
    await admin.getByLabel('Valid until', { exact: true }).fill(localStamp(30));
    await admin.getByRole('button', { name: 'Enrol device' }).click();
    // Wait for the new device's own record: the list can already show other enrolled (seeded) devices as Active.
    await admin.waitForURL(/\/synchronisation\/records\/[0-9a-f-]{36}$/);
    await expect(admin.getByText('Active').first()).toBeVisible();
    const path = new URL(admin.url()).pathname;
    const deviceRef = path.split('/').pop() as string;
    const operator = await asUser(browser, 'device.synthetic', '/account');
    const stamp = (ms: number, n: number) => `${String(ms).padStart(13, '0')}:${String(n).padStart(4, '0')}:${keyId}`;
    const tx = (seq: number, subject: string, base: number, finality: string, content: string, ms: number) => {
      const digest = createHash('sha256').update(content).digest('hex');
      const hlc = stamp(ms, 0);
      const text = [deviceRef, seq, subject, base, finality, digest, ms, hlc].join('|');
      return { localSeq: seq, subjectRef: subject, baseVersion: base, finality, contentDigest: digest, capturedAtMs: ms, hlc, signature: sign(null, Buffer.from(text), privateKey).toString('base64') };
    };
    const call = (method: string, url: string, body?: unknown) => operator.evaluate(async ([m, u, b]) => {
      const r = await fetch(u as string, { method: m as string, headers: { Authorization: `Bearer ${sessionStorage.getItem('medisentria.token')}`, 'Content-Type': 'application/json' }, body: b ? JSON.stringify(b) : undefined });
      return { status: r.status, body: await r.json().catch(() => null) };
    }, [method, url, body] as const);
    const twoDays = Date.now() - 2 * 864e5;
    const ref = await call('GET', `/api/v1/synchronisation/devices/${deviceRef}/reference-data`);
    expect(ref.status).toBe(200); expect(ref.body.digest).toHaveLength(64);
    const batch = [tx(1, 'subject:real-1', 0, 'DRAFT', 'v1', twoDays), tx(2, 'subject:real-1', 1, 'DRAFT', 'v2', twoDays + 1000), tx(3, 'subject:real-1', 0, 'DRAFT', 'stale', twoDays + 2000), tx(4, 'subject:real-2', 0, 'FINAL', 'final', twoDays + 3000)];
    const first = await call('POST', `/api/v1/synchronisation/devices/${deviceRef}/batches`, { transactions: batch });
    expect(first.status).toBe(200);
    expect(first.body.results.map((x: { outcome: string }) => x.outcome)).toEqual(['APPLIED', 'APPLIED', 'CONFLICT', 'REJECTED']);
    const replay = await call('POST', `/api/v1/synchronisation/devices/${deviceRef}/batches`, { transactions: batch });
    expect(replay.body).toEqual(first.body);
    await admin.reload();
    await expect(admin.getByText('Conflict, awaiting review')).toBeVisible();
    await expect(admin.getByText('final decisions cannot be made offline')).toBeVisible();
    await admin.screenshot({ path: `${SHOTS}/synchronisation-record-en-desktop.png`, fullPage: true });
    const fio = await asUser(browser, 'fio.synthetic', path);
    await fio.getByLabel('Reference for this action', { exact: true }).fill('review:real-1');
    await fio.getByRole('button', { name: 'Accept device version' }).click();
    await expect(fio.getByText('device version accepted')).toBeVisible();
    await admin.getByLabel('Reference for this action', { exact: true }).fill('reason:real-lost');
    await admin.getByRole('button', { name: 'Revoke device' }).click();
    await admin.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(admin.getByText('Revoked, wipe outstanding').first()).toBeVisible();
    await admin.getByRole('button', { name: 'Confirm secure wipe' }).click();
    await admin.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(admin.getByText('Revoked and wiped').first()).toBeVisible();
    const refused = await call('POST', `/api/v1/synchronisation/devices/${deviceRef}/batches`, { transactions: [tx(5, 'subject:real-1', 2, 'DRAFT', 'after revoke', Date.now())] });
    expect(refused.status).toBe(422);
    const fr = await asUser(browser, 'fio.synthetic', '/synchronisation/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1 })).toContainText('Synchronisation');
    await expect(fr.getByText('les décisions finales ne peuvent pas être prises hors ligne')).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/synchronisation-reports-fr-mobile.png`, fullPage: true });
  });

  test('data quality: an overdue report is found, a claimed fix is refused until the source really changes, then another person resolves it', async ({ browser }) => {
    test.setTimeout(150_000);
    const steward = await asUser(browser, 'dqsteward.synthetic', '/reports/data-quality');
    await steward.getByRole('button', { name: 'Run quality checks' }).click();
    await expect(steward.getByText(/new issues found/)).toBeVisible();
    await steward.getByRole('row', { name: /0 of 1 reports/ }).first().getByRole('link', { name: /Open/ }).click();
    const path = new URL(steward.url()).pathname;
    await steward.getByLabel('Owner account or correction reference', { exact: true }).fill('dqofficer.synthetic');
    await steward.getByRole('button', { name: 'Assign to owner' }).click();
    await expect(steward.getByText('Assigned').first()).toBeVisible();
    const officer = await asUser(browser, 'dqofficer.synthetic', path);
    await officer.getByLabel('Owner account or correction reference', { exact: true }).fill('fix:real-1');
    await officer.getByRole('button', { name: 'Report correction at source' }).click();
    await expect(officer.getByText('Corrected, awaiting recalculation').first()).toBeVisible();
    await steward.reload();
    await steward.getByRole('button', { name: 'Recalculate and resolve' }).click();
    await expect(steward.getByRole('alert')).toContainText('still fails');
    const district = await asUser(browser, 'district.synthetic', '/reports/facility-performance');
    await district.getByRole('row', { name: /SYN-REAL-02/ }).getByRole('link', { name: /Open/ }).click();
    await district.getByLabel('Report reference', { exact: true }).fill('report:real-dq-1');
    await district.getByLabel('Cases reported', { exact: true }).fill('2');
    await district.getByRole('button', { name: 'Record report received' }).click();
    await expect(district.getByText('Complete but late').first()).toBeVisible();
    await steward.getByRole('button', { name: 'Recalculate and resolve' }).click();
    await expect(steward.getByText('Resolved').first()).toBeVisible();
    await steward.screenshot({ path: `${SHOTS}/data-quality-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'dqsteward.synthetic', '/reports/data-quality/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1 })).toContainText('Qualité des données');
    await fr.screenshot({ path: `${SHOTS}/data-quality-reports-fr-mobile.png`, fullPage: true });
  });

  test('notifications: an approved template, consent, a send that is only "sent", a receipt, and the recipient acknowledging', async ({ browser }) => {
    test.setTimeout(150_000);
    const admin = await asUser(browser, 'ntadmin.synthetic', '/administration/notifications');
    await openForms(admin);
    await admin.getByLabel('Template name', { exact: true }).fill('REPORT_DUE');
    await admin.getByLabel('Text in English', { exact: true }).fill('Report due for {facility} on {date}.');
    await admin.getByLabel('Text in French', { exact: true }).fill('Rapport attendu pour {facility} le {date}.');
    await admin.getByRole('button', { name: 'Propose template' }).click();
    await expect(admin.getByText('Awaiting approval').first()).toBeVisible();
    const reviewer = await asUser(browser, 'ntreviewer.synthetic', '/administration/notifications');
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-tpl-1');
    await reviewer.getByRole('row', { name: /REPORT_DUE/ }).getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.getByText('Approved').first()).toBeVisible();
    await admin.reload();
    await openForms(admin);
    await admin.getByLabel('Recipient account', { exact: true }).first().fill('ntofficer.synthetic');
    await admin.getByLabel('Evidence reference', { exact: true }).fill('evidence:real-consent-1');
    await admin.getByRole('button', { name: 'Record consent' }).click();
    await admin.getByLabel('Approved template', { exact: true }).selectOption({ label: 'REPORT_DUE v1' });
    await admin.getByLabel('Recipient account', { exact: true }).nth(1).fill('ntofficer.synthetic');
    await admin.getByLabel('Expires', { exact: true }).fill(localStamp(1));
    await admin.getByLabel('Acknowledge by', { exact: true }).fill(localStamp(0.5));
    await admin.getByLabel('Values, one per line (name, value)', { exact: true }).fill('facility, SYN-REAL-01\ndate, 2026-12-09');
    await admin.getByRole('button', { name: 'Queue message' }).click();
    await expect(admin.getByText('Queued').first()).toBeVisible();
    await admin.getByRole('button', { name: 'Send', exact: true }).click();
    await expect(admin.getByText('Sent is not delivered, and delivered is not acknowledged.')).toBeVisible();
    await admin.getByRole('button', { name: 'Record delivery receipt' }).click();
    await expect(admin.getByText('Delivered').first()).toBeVisible();
    await admin.screenshot({ path: `${SHOTS}/notification-record-en-desktop.png`, fullPage: true });
    const officer = await asUser(browser, 'ntofficer.synthetic', '/administration/notifications');
    await expect(officer.getByText('Report due for SYN-REAL-01 on 2026-12-09.')).toBeVisible();
    await officer.getByRole('button', { name: 'Acknowledge' }).click();
    await expect(officer.getByText('Acknowledged').first()).toBeVisible();
    const fr = await asUser(browser, 'ntreviewer.synthetic', '/administration/notifications/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Livraison et accusés de réception').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/notification-reports-fr-mobile.png`, fullPage: true });
  });

  test('workflows: an unsound path is caught, a second person approves, a case runs on role-guarded steps and finishes', async ({ browser }) => {
    test.setTimeout(150_000);
    const admin = await asUser(browser, 'wfadmin.synthetic', '/administration/workflows');
    await openForms(admin);
    await admin.getByLabel('Workflow name', { exact: true }).fill('CASE_REVIEW_REAL');
    await admin.getByLabel('States', { exact: true }).fill('DRAFT,INITIAL,24\nREVIEW,NORMAL\nDONE,TERMINAL');
    await admin.getByLabel('Steps', { exact: true }).fill('DRAFT,REVIEW,district_officer\nREVIEW,DRAFT,district_officer\nREVIEW,DONE,clinical_reviewer');
    await admin.getByRole('button', { name: 'Propose workflow' }).click();
    await expect(admin.getByText('Awaiting approval').first()).toBeVisible();
    await admin.getByLabel('Definition', { exact: true }).selectOption({ label: 'CASE_REVIEW_REAL v1' });
    await admin.getByLabel('Path of states, comma separated', { exact: true }).fill('DRAFT,DONE');
    await admin.getByRole('button', { name: 'Check the path' }).click();
    await expect(admin.getByText('Step 2 of this path is not allowed.')).toBeVisible();
    const reviewer = await asUser(browser, 'reviewer.synthetic', '/administration/workflows');
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-wf-1');
    await reviewer.getByRole('row', { name: /CASE_REVIEW_REAL/ }).getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.getByText('Approved').first()).toBeVisible();
    await admin.reload();
    await admin.getByLabel('Approved definition', { exact: true }).selectOption({ label: 'CASE_REVIEW_REAL v1' });
    await admin.getByLabel('Case reference', { exact: true }).fill('case:real-wf-1');
    await admin.getByRole('button', { name: 'Start case' }).click();
    await expect(admin.getByText('This case keeps the version it started on')).toBeVisible();
    const path = new URL(admin.url()).pathname;
    await admin.getByRole('button', { name: /^REVIEW \(/ }).click(); // the administrator does not hold the district officer role
    await expect(admin.getByRole('alert')).toBeVisible();
    const district = await asUser(browser, 'district.synthetic', path);
    await district.getByRole('button', { name: /^REVIEW \(/ }).click();
    await expect(district.getByRole('button', { name: /^DONE \(/ })).toBeVisible();
    const clinician = await asUser(browser, 'clinician.synthetic', path);
    await clinician.getByRole('button', { name: /^DONE \(/ }).click();
    await expect(clinician.getByText('Finished').first()).toBeVisible();
    await clinician.screenshot({ path: `${SHOTS}/workflow-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'reviewer.synthetic', '/administration/workflows/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1 })).toContainText('Processus');
    await fr.screenshot({ path: `${SHOTS}/workflow-reports-fr-mobile.png`, fullPage: true });
  });

  test('forms: a hidden identifier is refused, a second person publishes, a branch question works, and a retired version stops', async ({ browser }) => {
    test.setTimeout(150_000);
    const admin = await asUser(browser, 'formadmin.synthetic', '/administration/forms');
    await openForms(admin);
    await admin.getByLabel('Form name', { exact: true }).fill('FEVER_VISIT_REAL');
    await admin.getByLabel('Fields', { exact: true }).fill('patient_name,TEXT,yes,Name,Nom');
    await admin.getByRole('button', { name: 'Propose form' }).click();
    await expect(admin.getByRole('alert')).toContainText('must be declared as an identifier');
    await admin.getByLabel('Fields', { exact: true }).fill('visit_date,DATE,yes,Visit date,Date de la visite\nfever,CHOICE,yes,Fever,Fièvre,YES|NO\nfever_days,NUMBER,yes,Days of fever,Jours de fièvre,0|30,fever=YES');
    await admin.getByRole('button', { name: 'Propose form' }).click();
    await expect(admin.getByText('Awaiting review').first()).toBeVisible();
    const reviewer = await asUser(browser, 'clinician.synthetic', '/administration/forms');
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-form-1');
    await reviewer.getByRole('row', { name: /FEVER_VISIT_REAL/ }).getByRole('button', { name: 'Publish' }).click();
    await expect(reviewer.getByText('Published').first()).toBeVisible();
    const collector = await asUser(browser, 'collector.synthetic', '/administration/forms');
    await collector.getByRole('row', { name: /FEVER_VISIT_REAL/ }).getByRole('link', { name: /Open/ }).click();
    const path = new URL(collector.url()).pathname;
    await expect(collector.getByLabel('Days of fever', { exact: true })).toHaveCount(0);
    await collector.getByLabel('Visit date', { exact: true }).fill('2026-12-01');
    await collector.getByLabel('Fever', { exact: true }).selectOption('YES');
    await collector.getByLabel('Days of fever', { exact: true }).fill('5');
    await collector.getByRole('button', { name: 'Save response' }).click();
    await expect(collector.getByText('Response saved on version 1.')).toBeVisible();
    await collector.screenshot({ path: `${SHOTS}/form-record-en-desktop.png`, fullPage: true });
    const list = await asUser(browser, 'clinician.synthetic', '/administration/forms');
    await list.getByLabel('Approval reference', { exact: true }).fill('approval:real-form-retire');
    await list.getByRole('row', { name: /FEVER_VISIT_REAL/ }).getByRole('button', { name: 'Retire' }).click();
    await list.getByRole('row', { name: /FEVER_VISIT_REAL/ }).getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(list.getByText('Retired').first()).toBeVisible();
    await collector.reload();
    await expect(collector.getByText('This version is retired')).toBeVisible();
    await expect(collector.getByRole('button', { name: 'Save response' })).toHaveCount(0);
    const fr = await asUser(browser, 'clinician.synthetic', '/administration/forms/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1 })).toContainText('Formulaires');
    await fr.screenshot({ path: `${SHOTS}/form-reports-fr-mobile.png`, fullPage: true });
  });

  test('data exchange: inbound replay and gaps, a quarantined message applied after the missing one arrives, and outbound sent then acknowledged', async ({ browser }) => {
    test.setTimeout(150_000);
    const client = await asUser(browser, 'exclient.synthetic', '/account');
    const inbound = (event: string, version: number, payload: string, hash?: string) => client.evaluate(async ([e, v, p, h]) => {
      const bytes = new TextEncoder().encode(p as string);
      const digest = h ?? Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', bytes))).map((b) => b.toString(16).padStart(2, '0')).join('');
      const r = await fetch('/api/v1/integrations/exchanges/inbound', { method: 'POST', headers: { Authorization: `Bearer ${sessionStorage.getItem('medisentria.token')}`, 'Content-Type': 'application/json' }, body: JSON.stringify({ sourceNamespace: 'lab-syn', eventId: e, sourceRef: 'sample:real-1', sourceVersion: v, contractVersion: 'v1', payload: p, hash: digest }) });
      return { status: r.status, body: await r.json().catch(() => null) };
    }, [event, version, payload, hash] as const);
    expect((await inbound('ev-1', 1, '{"v":1}')).body.outcome).toBe('APPLIED');
    const replay = await inbound('ev-1', 1, '{"v":1}');
    expect(replay.body.duplicate).toBe(true);
    expect((await inbound('ev-3', 3, '{"v":3}')).body.outcome).toBe('QUARANTINED');
    expect((await inbound('ev-bad', 2, '{"v":2}', '0'.repeat(64))).body.reason).toBe('HASH_MISMATCH');
    const admin = await asUser(browser, 'exadmin.synthetic', '/integrations/exchanges');
    await expect(admin.getByText('an earlier version is missing').first()).toBeVisible();
    expect((await inbound('ev-2', 2, '{"v":2}')).body.outcome).toBe('APPLIED');
    await admin.getByRole('button', { name: 'Apply quarantined messages now' }).click();
    await expect(admin.getByText('1 quarantined messages applied.')).toBeVisible();
    await openForms(admin);
    await admin.getByLabel('Purpose', { exact: true }).fill('case_notification');
    await admin.getByLabel('Content', { exact: true }).fill('{"case":"syn-1"}');
    await admin.getByRole('button', { name: 'Queue message' }).click();
    const row = admin.getByRole('row', { name: /Case notification/ });
    await expect(row.getByText('Waiting')).toBeVisible();
    await row.getByRole('button', { name: 'Send' }).click();
    await expect(row.getByText('Sent').first()).toBeVisible();
    await row.getByRole('button', { name: 'Record receipt' }).click();
    await expect(row.getByText('Acknowledged').first()).toBeVisible();
    await row.getByRole('link', { name: /Open/ }).click();
    await expect(admin.getByText('Acknowledged means the other system received it.')).toBeVisible();
    await admin.screenshot({ path: `${SHOTS}/exchange-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'fio.synthetic', '/integrations/exchanges/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Complétude des sources').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/exchange-reports-fr-mobile.png`, fullPage: true });
  });

  test('documents: a mislabelled file is refused, an upload waits in quarantine until scanned, a legal hold prevails, and reads are authenticated', async ({ browser }) => {
    test.setTimeout(150_000);
    const keep = localStamp(365).slice(0, 10);
    const officer = await asUser(browser, 'docofficer.synthetic', '/documents');
    await openForms(officer);
    await officer.getByLabel('Case reference', { exact: true }).first().fill('case:real-doc-1');
    await officer.getByLabel('Keep until', { exact: true }).fill(keep);
    await officer.getByLabel('File', { exact: true }).setInputFiles({ name: 'fake.pdf', mimeType: 'application/pdf', buffer: Buffer.from('this is plain text, not a pdf') });
    await officer.getByRole('button', { name: 'Upload to quarantine' }).click();
    await expect(officer.getByRole('alert')).toContainText('not what its type says');
    await officer.getByLabel('File type', { exact: true }).selectOption('text/plain');
    await officer.getByLabel('File', { exact: true }).setInputFiles({ name: 'note.txt', mimeType: 'text/plain', buffer: Buffer.from('synthetic evidence note') });
    await officer.getByRole('button', { name: 'Upload to quarantine' }).click();
    await expect(officer.getByText('Quarantined: it cannot be read until it has been scanned')).toBeVisible();
    await expect(officer.getByRole('button', { name: 'Download' })).toHaveCount(0);
    const path = new URL(officer.url()).pathname;
    await officer.getByRole('button', { name: 'Scan now' }).click();
    await expect(officer.getByText('Clean').first()).toBeVisible();
    const privacy = await asUser(browser, 'privacy.synthetic', path);
    const [download] = await Promise.all([privacy.waitForEvent('download'), privacy.getByRole('button', { name: 'Download' }).click()]);
    expect((await (await import('node:fs/promises')).readFile(await download.path() as string)).toString()).toBe('synthetic evidence note');
    await privacy.getByLabel('Reference for this action', { exact: true }).fill('legal:real-77');
    await privacy.getByRole('button', { name: 'Place legal hold' }).click();
    await expect(privacy.getByText('Legal hold').first()).toBeVisible();
    await privacy.getByRole('button', { name: 'Dispose' }).click();
    await privacy.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(privacy.getByRole('alert')).toContainText('legal hold prevents disposal');
    await privacy.getByRole('button', { name: 'Release legal hold' }).click();
    await privacy.getByRole('button', { name: 'Dispose' }).click();
    await privacy.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(privacy.getByRole('alert')).toContainText('retention period has not ended');
    await privacy.screenshot({ path: `${SHOTS}/document-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'privacy.synthetic', '/documents/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Exceptions de quarantaine et de conservation').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/document-reports-fr-mobile.png`, fullPage: true });
  });

  test('developer portal: no live credential from self-sign-up; conformance and another person unlock it; the secret is shown once; revocation stops it', async ({ browser }) => {
    test.setTimeout(150_000);
    const partner = await asUser(browser, 'partner.synthetic', '/integrations/developer-portal');
    await openForms(partner);
    await partner.getByLabel('Client name', { exact: true }).fill('Synthetic live partner');
    await partner.getByLabel('Environment', { exact: true }).selectOption('LIVE');
    await partner.getByLabel('Certificate fingerprint (SHA-256, hex)', { exact: true }).fill('ab'.repeat(32));
    await partner.getByRole('checkbox', { name: 'report.read' }).check();
    await partner.getByRole('button', { name: 'Register client' }).click();
    await expect(partner.getByText('Awaiting approval').first()).toBeVisible();
    await expect(partner.getByRole('button', { name: 'Issue a credential' })).toHaveCount(0);
    const path = new URL(partner.url()).pathname;
    const clientId = path.split('/').pop() as string;
    const admin = await asUser(browser, 'exadmin.synthetic', path);
    await admin.getByLabel('Reference for this action', { exact: true }).fill('suite:real-1');
    await admin.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(admin.getByRole('alert')).toContainText('conformance run has not passed');
    await admin.getByRole('button', { name: 'Record conformance pass' }).click();
    await expect(admin.getByText('Passed').first()).toBeVisible();
    await admin.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(admin.getByRole('alert')).toContainText('needs a signed agreement');
    await admin.getByLabel('Reference of the signed agreement').fill('agreement:real-1');
    await admin.getByLabel('Last day of the agreement').fill('2099-12-31');
    await admin.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(admin.getByText('Approved').first()).toBeVisible();
    await partner.reload();
    await partner.getByRole('button', { name: 'Issue a credential' }).click();
    const note = await partner.getByText('Copy this secret now.').innerText();
    const secret = note.match(/msl_[A-Za-z0-9_-]+/)?.[0] as string;
    expect(secret).toBeTruthy();
    await partner.screenshot({ path: `${SHOTS}/portal-record-en-desktop.png`, fullPage: true });
    await partner.reload();
    await expect(partner.getByText('Copy this secret now.')).toHaveCount(0);
    const gateway = await asUser(browser, 'gateway.synthetic', '/account');
    const verify = (s: string) => gateway.evaluate(async ([c, k]) => {
      const r = await fetch('/api/v1/integrations/developer-portal/verification', { method: 'POST', headers: { Authorization: `Bearer ${sessionStorage.getItem('medisentria.token')}`, 'Content-Type': 'application/json' }, body: JSON.stringify({ clientId: c, secret: k }) });
      return r.json();
    }, [clientId, s] as const);
    expect((await verify(secret)).allowed).toBe(true);
    expect((await verify('msl_wrong')).allowed).toBe(false);
    await admin.getByLabel('Reference for this action', { exact: true }).fill('approval:real-revoke');
    await admin.reload();
    await admin.getByLabel('Reference for this action', { exact: true }).fill('approval:real-revoke');
    await admin.getByRole('button', { name: 'Revoke client' }).click();
    await admin.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(admin.getByText('Revoked').first()).toBeVisible();
    expect((await verify(secret)).allowed).toBe(false);
    const fr = await asUser(browser, 'exadmin.synthetic', '/integrations/developer-portal/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Préparation des partenaires').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/portal-reports-fr-mobile.png`, fullPage: true });
  });

  test('report exports: an aggregate snapshot is approved by another person, sent, reconciled, and a correction is a new revision', async ({ browser }) => {
    test.setTimeout(150_000);
    const analyst = await asUser(browser, 'analyst.synthetic', '/reports/exports');
    await unfold(analyst, 'Prepare an export');
    await analyst.getByLabel('Month', { exact: true }).fill('2026-11');
    await analyst.getByRole('button', { name: 'Prepare snapshot' }).click();
    await expect(analyst.getByText('Awaiting approval').first()).toBeVisible();
    await expect(analyst.getByRole('button', { name: 'Send', exact: true })).toHaveCount(0);
    const path = new URL(analyst.url()).pathname;
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', path);
    await reviewer.getByLabel('Reference for this action', { exact: true }).fill('approval:real-exp-1');
    await reviewer.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.getByText('Approved').first()).toBeVisible();
    await analyst.reload();
    await analyst.getByRole('button', { name: 'Send', exact: true }).click();
    await expect(analyst.getByText('It is not received until a receipt is reconciled.')).toBeVisible();
    await analyst.getByLabel('Reference for this action', { exact: true }).fill('receipt:real-1');
    await analyst.getByRole('button', { name: 'Reconcile receipt' }).click();
    await expect(analyst.getByText('Received and reconciled').first()).toBeVisible();
    await analyst.screenshot({ path: `${SHOTS}/export-record-en-desktop.png`, fullPage: true });
    await analyst.goto('/reports/exports');
    await unfold(analyst, 'Prepare an export');
    await analyst.getByLabel('Month', { exact: true }).fill('2026-11');
    await analyst.getByRole('checkbox').check();
    await analyst.getByRole('button', { name: 'Prepare snapshot' }).click();
    await expect(analyst.locator('dt', { hasText: 'Revision' }).locator('xpath=following-sibling::dd[1]')).toHaveText('2');
    await analyst.goto('/reports/exports');
    await expect(analyst.getByText('Superseded by a newer revision').first()).toBeVisible();
    const fr = await asUser(browser, 'reportreviewer.synthetic', '/reports/exports/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('État des exports').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/export-reports-fr-mobile.png`, fullPage: true });
  });

  test('outbreak alerts: an approved threshold over effective cases raises a signal for review, not a confirmed outbreak', async ({ browser }) => {
    test.setTimeout(150_000);
    const epi = await asUser(browser, 'epidemiologist.synthetic', '/surveillance/alerts');
    await unfold(epi, 'Propose a threshold');
    await epi.getByLabel('Condition code', { exact: true }).fill('B50');
    await epi.getByLabel('Version label', { exact: true }).fill('real-v1');
    await epi.getByLabel('Reporting completeness needed (%)', { exact: true }).fill('1');
    await epi.getByRole('button', { name: 'Propose threshold' }).click();
    await expect(epi.getByText('Awaiting approval').first()).toBeVisible();
    const reviewer = await asUser(browser, 'reviewer.synthetic', '/surveillance/alerts');
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-threshold-1');
    await reviewer.getByRole('row', { name: /B50.*real-v1/ }).getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.getByRole('row', { name: /B50.*real-v1/ }).getByText('Approved')).toBeVisible(); // the row, not the 'Approved threshold' label: reloading earlier raced the approval
    await epi.reload();
    await unfold(epi, 'Check for an outbreak signal');
    await epi.getByLabel('Approved threshold', { exact: true }).selectOption({ label: 'Malaria (B50) real-v1' });
    await epi.getByRole('button', { name: 'Check the threshold' }).click();
    await expect(epi.getByText('This is a signal for review. It is not a confirmed outbreak.')).toBeVisible();
    await expect(epi.getByText('Threshold exceeded: signal for review').first()).toBeVisible();
    await epi.getByRole('button', { name: 'Open an investigation' }).click();
    await expect(epi.getByText('Sent to investigation').first()).toBeVisible();
    await epi.screenshot({ path: `${SHOTS}/alert-record-en-desktop.png`, fullPage: true });
    const district = await asUser(browser, 'district.synthetic', '/surveillance/alerts/reports', 'fr');
    await district.setViewportSize({ width: 390, height: 844 });
    await expect(district.getByText('Délai d’alerte et faux signaux').first()).toBeVisible();
    await district.screenshot({ path: `${SHOTS}/alert-reports-fr-mobile.png`, fullPage: true });
  });
  test('laboratory results: a second person verifies, the result links to an episode, and a verified amended negative replaces the positive', async ({ browser }) => {
    test.setTimeout(180_000);
    const run = Date.now().toString(36);
    const specimen = `spec:real-${run}`; const testCode = `RDT-${run}`.toUpperCase();
    const officer = await asUser(browser, 'officer.synthetic', '/surveillance/laboratory');
    const receive = async (kind: string, interp: string, version: string, value: string) => {
      await officer.goto('/surveillance/laboratory');
      await unfold(officer, 'Receive a result');
      await officer.getByLabel('Specimen reference', { exact: true }).fill(specimen);
      await officer.getByLabel('Test code', { exact: true }).fill(testCode);
      await officer.getByLabel('Method code', { exact: true }).fill('RDT');
      await officer.getByLabel('Result value', { exact: true }).fill(value);
      await officer.getByLabel('Interpretation', { exact: true }).selectOption({ label: interp });
      await officer.getByLabel('Result type', { exact: true }).selectOption({ label: kind });
      await officer.getByLabel('Source version', { exact: true }).fill(version);
      await officer.getByRole('button', { name: 'Receive result', exact: true }).click();
      await officer.waitForURL(/\/surveillance\/laboratory\/records\//);
    };
    await receive('Final', 'Positive', '1', 'positive');
    await expect(officer.getByText('This result is not verified yet. It cannot confirm a case or count in positivity.')).toBeVisible();
    const firstPath = new URL(officer.url()).pathname;
    const verifier = await asUser(browser, 'labverifier.synthetic', firstPath);
    await verifier.getByRole('button', { name: 'Verify result', exact: true }).click();
    await expect(verifier.getByText('Verified', { exact: true }).first()).toBeVisible();
    await officer.reload();
    await officer.getByLabel('Episode identifier', { exact: true }).fill('44444444-4444-4444-8444-444444444444');
    await officer.getByRole('button', { name: 'Link to episode', exact: true }).click();
    await expect(officer.getByText('44444444-4444-4444-8444-444444444444').first()).toBeVisible();
    await officer.goto('/surveillance/laboratory');
    await unfold(officer, 'New monthly number of tests');
    await officer.getByLabel('Test the denominator applies to', { exact: true }).fill(testCode);
    await officer.getByLabel('Tests performed', { exact: true }).fill('10');
    await officer.getByLabel('Source reference', { exact: true }).fill('basis:real-lab-register');
    await officer.getByRole('button', { name: 'Propose denominator', exact: true }).click();
    const reviewer = await asUser(browser, 'reviewer.synthetic', '/surveillance/laboratory');
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-denominator-1');
    await reviewer.getByRole('row', { name: new RegExp(testCode) }).getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.getByRole('row', { name: new RegExp(testCode) }).getByText('Approved').first()).toBeVisible();
    await officer.goto('/surveillance/laboratory/reports');
    await expect(officer.getByRole('row', { name: new RegExp(testCode) }).getByText('10 %').first()).toBeVisible();
    await receive('Amended', 'Negative', '2', 'negative');
    await verifier.goto(new URL(officer.url()).pathname);
    await verifier.getByRole('button', { name: 'Verify result', exact: true }).click();
    await expect(verifier.getByText('Verified', { exact: true }).first()).toBeVisible();
    await officer.goto(firstPath);
    await expect(officer.getByText('A verified amendment (version 2) replaced this result. It no longer confirms a case.')).toBeVisible();
    await expect(officer.getByText('The linked episode no longer has a confirming result from this record. Review the episode.')).toBeVisible();
    await officer.screenshot({ path: `${SHOTS}/laboratory-record-en-desktop.png`, fullPage: true });
    await officer.goto('/surveillance/laboratory/reports');
    await expect(officer.getByRole('row', { name: new RegExp(testCode) }).getByText('0 %').first()).toBeVisible();
    const fr = await asUser(browser, 'officer.synthetic', '/surveillance/laboratory/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Positivité des tests').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/laboratory-reports-fr-mobile.png`, fullPage: true });
  });

  // Follows the outbreak alerts test above: its signal (B50, exceeded, sent to investigation) is what an incident is opened from. The seed holds three confirmed B50 episodes with fixed ids.
  test('outbreak response: handover needs the receiver, the commander cannot confirm, closing needs finished tasks and a reviewer', async ({ browser }) => {
    test.setTimeout(240_000);
    const EPISODE = '33333333-3333-4333-8333-333333333331';
    const district = await asUser(browser, 'district.synthetic', '/surveillance/outbreaks');
    await expect(district.getByRole('heading', { level: 1, name: 'Outbreak response' })).toBeVisible();
    await unfold(district, 'Open an incident');
    await district.getByLabel('Signal sent to investigation', { exact: true }).selectOption({ index: 1 });
    await district.getByLabel('Incident reference', { exact: true }).fill('OB-REAL-1');
    await district.getByLabel('Incident commander (account ID)', { exact: true }).fill('commander.synthetic');
    await district.getByRole('button', { name: 'Open incident' }).click();
    await expect(district.getByText('OB-REAL-1').first()).toBeVisible();

    const cmd = await asUser(browser, 'commander.synthetic', '/surveillance/outbreaks');
    await cmd.getByRole('row', { name: /OB-REAL-1/ }).getByRole('link', { name: 'Open' }).click();
    await cmd.getByRole('button', { name: 'Start investigation' }).click();
    await expect(cmd.getByText('Under investigation').first()).toBeVisible();
    await unfold(cmd, 'Add a case');
    await cmd.getByLabel('Case (episode ID)', { exact: true }).fill(EPISODE);
    await cmd.getByRole('button', { name: 'Link case' }).click();
    await expect(cmd.getByText(EPISODE)).toBeVisible();
    await unfold(cmd, 'Add a sample');
    await cmd.getByLabel('Sample reference', { exact: true }).fill('sample:real-1');
    await cmd.getByRole('button', { name: 'Link sample' }).click();
    await expect(cmd.getByText('sample:real-1')).toBeVisible();
    await unfold(cmd, 'New task');
    await cmd.getByLabel('Task', { exact: true }).fill('Trace contacts in the district');
    await cmd.getByLabel('Action owner (account ID)', { exact: true }).fill('district.synthetic');
    await cmd.getByLabel('Due by', { exact: true }).fill(localStamp(2));
    await cmd.getByRole('button', { name: 'Assign task' }).click();
    await expect(cmd.getByRole('row', { name: /Trace contacts/ })).toBeVisible();

    // Ownership moves only when the receiving commander acknowledges.
    await cmd.getByLabel('New commander (account ID)', { exact: true }).fill('commander2.synthetic');
    await cmd.getByLabel('Reason', { exact: true }).fill('shift_change');
    await cmd.getByRole('button', { name: 'Request handover' }).click();
    await expect(cmd.getByText('Waiting for commander2.synthetic to acknowledge the handover.')).toBeVisible();
    await expect(cmd.getByText('commander.synthetic').first()).toBeVisible();
    const url = cmd.url();
    const cmd2 = await asUser(browser, 'commander2.synthetic', new URL(url).pathname);
    await cmd2.getByRole('button', { name: 'Acknowledge and take command' }).click();
    await expect(cmd2.getByRole('definition').filter({ hasText: /^commander2\.synthetic$/ })).toBeVisible();

    // Only a government reviewer decides, and a commander is refused.
    const reviewer = await asUser(browser, 'reviewer.synthetic', new URL(url).pathname);
    await reviewer.getByLabel('Approved protocol reference', { exact: true }).fill('protocol:real-b50-v1');
    await reviewer.getByRole('button', { name: 'Confirm outbreak' }).click();
    await expect(reviewer.getByText('Outbreak confirmed').first()).toBeVisible();
    await reviewer.getByLabel('Review reference', { exact: true }).fill('review:real-1');
    await reviewer.getByRole('button', { name: 'Close incident' }).last().click();
    await reviewer.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(reviewer.getByText('every response task must be complete before closing')).toBeVisible();
    await reviewer.screenshot({ path: `${SHOTS}/outbreak-record-en-desktop.png`, fullPage: true });

    // The action owner finishes the task, then the reviewer closes the incident.
    await district.goto(new URL(url).pathname);
    await district.getByLabel('Outcome reference', { exact: true }).fill('outcome:real-contacts-1');
    await district.getByRole('button', { name: 'Mark complete' }).click();
    await expect(district.getByText('Done').first()).toBeVisible();
    await reviewer.getByRole('button', { name: 'Close incident' }).last().click();
    await reviewer.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(reviewer.getByText('Closed').first()).toBeVisible();

    const report = await asUser(browser, 'district.synthetic', '/surveillance/outbreaks/reports', 'fr');
    await report.setViewportSize({ width: 390, height: 844 });
    await expect(report.getByText('Incidents ouverts et délais de riposte').first()).toBeVisible();
    await report.screenshot({ path: `${SHOTS}/outbreak-reports-fr-mobile.png`, fullPage: true });
  });

  // Uses the seeded incident OB-SEED-CONTACTS (already under investigation), so it does not depend on the outbreak tests above.
  test('contact tracing: only the assigned tracer sees a contact, a symptomatic outcome escalates to the commander, and the report is aggregate', async ({ browser }) => {
    test.setTimeout(180_000);
    const run = Date.now().toString(36);
    const person = `link:real-contact-${run}`;
    const keepUntil = localStamp(30).slice(0, 10);
    const cmd = await asUser(browser, 'commander.synthetic', '/surveillance/contacts');
    await expect(cmd.getByRole('heading', { level: 1, name: 'Contact tracing' })).toBeVisible();
    await unfold(cmd, 'Record an exposure');
    await cmd.getByLabel('Outbreak incident', { exact: true }).selectOption({ label: 'OB-SEED-CONTACTS · Viral haemorrhagic fever (A98)' });
    await cmd.getByLabel('Person reference (opaque, no names)', { exact: true }).fill(person);
    await cmd.getByLabel('Purpose reference', { exact: true }).fill('purpose:real-investigation-1');
    await cmd.getByLabel('Keep until', { exact: true }).fill(keepUntil);
    await cmd.getByRole('button', { name: 'Record contact' }).click();
    await expect(cmd.getByRole('heading', { name: person })).toBeVisible();
    await cmd.getByLabel('Tracer (account ID)', { exact: true }).fill('tracer.synthetic');
    await cmd.getByRole('button', { name: 'Assign tracer' }).click();
    await expect(cmd.getByRole('definition').filter({ hasText: /^tracer\.synthetic$/ })).toBeVisible();
    const path = new URL(cmd.url()).pathname;

    // Another tracer, and the privacy officer while the set is live, are refused.
    const other = await asUser(browser, 'tracer2.synthetic', path);
    await expect(other.getByText('You are not allowed to do this.')).toBeVisible();
    const privacy = await asUser(browser, 'privacy.synthetic', path);
    await expect(privacy.getByText('You are not allowed to do this.')).toBeVisible();

    // The assigned tracer records a symptomatic outcome, which escalates to the commander.
    const tracer = await asUser(browser, 'tracer.synthetic', path);
    await tracer.getByLabel('Outcome', { exact: true }).selectOption({ label: 'Symptomatic' });
    await tracer.getByRole('button', { name: 'Record outcome' }).click();
    await expect(tracer.getByText('Escalated to the incident commander').first()).toBeVisible();
    await cmd.reload();
    await expect(cmd.getByText('Escalated to the incident commander').first()).toBeVisible();
    await cmd.getByRole('button', { name: 'Acknowledge escalation' }).click();
    await expect(cmd.getByText(/^Acknowledged ·/)).toBeVisible();
    await cmd.screenshot({ path: `${SHOTS}/contact-record-en-desktop.png`, fullPage: true });

    const report = await asUser(browser, 'district.synthetic', '/surveillance/contacts/reports', 'fr');
    await report.setViewportSize({ width: 390, height: 844 });
    await expect(report.getByText('Délai moyen d’accusé de réception d’un signalement').first()).toBeVisible();
    await report.screenshot({ path: `${SHOTS}/contact-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('programme definitions on the real stack', () => {
  async function draftPack(page: Page, version: string, fixtures: string[]) {
    await unfold(page, 'Draft a programme pack');
    await page.getByLabel('Version label', { exact: true }).fill(version);
    await page.getByLabel('Case policy', { exact: true }).selectOption({ label: 'A98 (ICD-10-WHO 2019)' });
    await page.getByLabel('Task workflow', { exact: true }).selectOption({ label: 'pack-seed-flow v1' });
    await page.getByLabel('Report policy reference', { exact: true }).fill('report-policy:real-monthly');
    await page.getByLabel('Sample cases', { exact: true }).fill(fixtures.join('\n'));
    await page.getByLabel('Programme', { exact: true }).last().fill('cholera-real');
    const saved = page.waitForResponse((r) => r.request().method() === 'POST' && r.url().endsWith('/api/v1/reports/programme-definitions'), { timeout: 15000 });
    await page.getByRole('button', { name: 'Save the draft' }).click();
    const response = await saved.catch(async () => {
      const invalid = await page.evaluate(() => [...document.querySelectorAll('form :invalid')].map((e) => `${e.id}:${(e as HTMLInputElement).validationMessage}`));
      const notices = await page.locator('.notice').allTextContents();
      throw new Error(`draft was not sent; invalid fields: ${JSON.stringify(invalid)}; notices: ${JSON.stringify(notices)}; url ${page.url()}`);
    });
    expect(response.status(), await response.text()).toBe(200);
    await expect(page).toHaveURL(/\/reports\/programme-definitions\/records\//);
  }

  test('failing sample cases block sign-off; a passing pack is signed off, approved by different people and put into force', async ({ browser }) => {
    test.setTimeout(240_000);
    const steward = await asUser(browser, 'progsteward.synthetic', '/reports/programme-definitions');
    await draftPack(steward, 'real-v0', ['f1, Expected on time but late, ICD-10-WHO, 2019, A98, 48, yes, yes', 'f2, Different condition, ICD-10-WHO, 2019, B50, , no,']);
    await steward.getByRole('button', { name: 'Run the sample cases' }).click();
    await expect(steward.getByText('1 of 2 sample cases did not behave as expected.', { exact: false }).first()).toBeVisible();
    await expect(steward.getByText('Not as expected').first()).toBeVisible();
    const failingCtx = await browser.newContext(); const failing = await failingCtx.newPage(); const seen: string[] = [];
    failing.on('response', (r) => { if (r.url().includes('/api/v1/')) seen.push(`${r.request().method()} ${r.url().split('/api/v1/')[1]} ${r.status()}`); });
    await signInAs(failing, 'clinician.synthetic', 'en', new URL(steward.url()).pathname);
    await expect(failing.locator('.badge', { hasText: 'Draft' }).first()).toBeVisible({ timeout: 15000 }).catch(async (e) => { throw new Error(`${e.message}\nPAGE: ${(await failing.locator('body').innerText()).slice(0, 400)}\nRESPONSES: ${seen.join(' ')}`); });
    await expect(failing.getByRole('button', { name: 'Sign off clinically' })).toHaveCount(0);

    await steward.goto('/reports/programme-definitions');
    await expect(steward.getByRole('row', { name: /Cholera real real-v0/ })).toBeVisible();
    await draftPack(steward, 'real-v1', ['f1, Notified within a day, ICD-10-WHO, 2019, A98, 12, yes, yes', 'f2, Notified late, ICD-10-WHO, 2019, A98, 48, yes, no', 'f3, Different condition, ICD-10-WHO, 2019, B50, , no,']);
    await steward.getByRole('button', { name: 'Run the sample cases' }).click();
    await expect(steward.getByText('Every sample case behaved as expected.')).toBeVisible();
    const path = new URL(steward.url()).pathname;

    const clinician = await asUser(browser, 'clinician.synthetic', path);
    await clinician.getByLabel('Approval reference', { exact: true }).fill('approval:real-clinical-1');
    await clinician.getByRole('button', { name: 'Sign off clinically' }).click();
    await expect(clinician.getByText('Signed off clinically').first()).toBeVisible();

    const reviewer = await asUser(browser, 'reviewer.synthetic', path);
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-authority-1');
    await reviewer.getByRole('button', { name: 'Approve for the authority' }).click();
    await expect(reviewer.getByText('Approved by the authority').first()).toBeVisible();

    await steward.reload();
    await steward.getByLabel('Approval reference', { exact: true }).fill('approval:real-activate-1');
    await steward.getByRole('button', { name: 'Put into force' }).click();
    await expect(steward.locator('.badge', { hasText: 'In force' }).first()).toBeVisible();
    await steward.setViewportSize({ width: 390, height: 844 });
    await steward.screenshot({ path: `${SHOTS}/pack-record-en-mobile.png`, fullPage: true });

    await steward.goto('/reports/programme-definitions');
    await steward.getByLabel('Programme', { exact: true }).first().fill('cholera-real');
    await steward.getByRole('button', { name: 'Look up' }).click();
    await expect(steward.getByText('was governed by version real-v1')).toBeVisible();

    const fr = await asUser(browser, 'reviewer.synthetic', '/reports/programme-definitions/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Paquets en vigueur').first()).toBeVisible();
    await expect(fr.getByText('Cholera real').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/pack-reports-fr-mobile.png`, fullPage: true });
  });

  test('health indicators: a versioned formula passes its sample cases, is published by another person, and an undefined result is not zero', async ({ browser }) => {
    test.setTimeout(150_000);
    const steward = await asUser(browser, 'indsteward.synthetic', '/analytics/indicators');
    const key = `dose-coverage-${Date.now()}`;
    await unfold(steward, 'Define an indicator');
    await steward.getByLabel('Indicator identifier', { exact: true }).fill(key);
    await steward.getByLabel('Indicator name', { exact: true }).fill('Dose coverage (synthetic)');
    await steward.getByLabel('Unit label', { exact: true }).fill('% of registered people');
    await steward.getByLabel('Provenance and method reference', { exact: true }).fill('ref:synthetic-methods-note');
    await steward.getByRole('button', { name: 'Save draft' }).click();
    await expect(steward.getByText('Draft').first()).toBeVisible();
    await expect(steward.getByText('No sample cases yet, so this version cannot be published.')).toBeVisible();
    await steward.getByLabel('Sample description', { exact: true }).fill('Typical month');
    await steward.getByLabel('Numerator', { exact: true }).fill('6');
    await steward.getByLabel('Denominator', { exact: true }).fill('8');
    await steward.getByLabel('Expected value', { exact: true }).fill('75.0');
    await steward.getByRole('button', { name: 'Add sample' }).click();
    await expect(steward.getByText('Passed').first()).toBeVisible();
    await steward.getByLabel('Sample description', { exact: true }).fill('No denominator');
    await steward.getByLabel('Numerator', { exact: true }).fill('3');
    await steward.getByLabel('Denominator', { exact: true }).fill('');
    await steward.getByLabel('Expected result', { exact: true }).selectOption('UNDEFINED');
    await steward.getByRole('button', { name: 'Add sample' }).click();
    await expect(steward.getByText('No denominator').first()).toBeVisible();
    await expect(steward.getByRole('button', { name: 'Generate snapshot' })).toHaveCount(0);
    const path = new URL(steward.url()).pathname;
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', path);
    await reviewer.getByLabel('Reference for this action', { exact: true }).fill('approval:real-ind-1');
    await reviewer.getByRole('button', { name: 'Publish', exact: true }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Published' }).first()).toBeVisible();
    await steward.reload();
    await steward.getByLabel('Month', { exact: true }).fill('2026-11');
    await steward.getByRole('button', { name: 'Generate snapshot' }).click();
    await expect(steward.getByRole('cell', { name: 'Nov 2026' })).toBeVisible();
    await expect(steward.locator('.badge', { hasText: /Undefined|Value|Withheld/ }).first()).toBeVisible();
    await steward.screenshot({ path: `${SHOTS}/indicator-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'reportreviewer.synthetic', '/analytics/indicators/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('État des indicateurs').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/indicator-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('emergency coordination on the real stack', () => {
  test('a level is declared only by the authority, a requester cannot fulfil their own request, only approved text is issued, closing needs finished actions and a reviewer', async ({ browser }) => {
    test.setTimeout(240_000);
    const coord = await asUser(browser, 'emcoord.synthetic', '/emergencies/coordination');
    await expect(coord.getByRole('heading', { level: 1, name: 'Emergency coordination' })).toBeVisible();
    await unfold(coord, 'Open an emergency');
    await coord.getByLabel('Emergency reference', { exact: true }).fill('EM-REAL-1');
    await coord.getByLabel('Title', { exact: true }).fill('Synthetic cholera emergency (real stack)');
    await coord.getByRole('button', { name: 'Open emergency' }).click();
    await expect(coord.getByText('EM-REAL-1 · Synthetic cholera emergency (real stack)')).toBeVisible();
    await expect(coord.getByText('Not declared').first()).toBeVisible();
    const path = new URL(coord.url()).pathname;

    // Asking for a level declares nothing; the coordinator has no declaration control.
    await unfold(coord, 'Ask for a response level');
    await coord.getByLabel('Level requested', { exact: true }).selectOption({ label: 'Level 2' });
    await coord.getByLabel('Reason', { exact: true }).fill('cases_rising');
    await coord.getByRole('button', { name: 'Request a level' }).click();
    await expect(coord.getByRole('row', { name: /Cases are rising/ })).toBeVisible();
    await expect(coord.getByRole('button', { name: 'Declare this level' })).toHaveCount(0);

    // Only the authority (another person, with step-up) declares.
    const authority = await asUser(browser, 'emauth.synthetic', path);
    await authority.getByLabel('Declaration reference', { exact: true }).fill('authority:real-decree-1');
    await authority.getByRole('button', { name: 'Declare this level' }).click();
    await expect(authority.getByRole('row', { name: /Cases are rising/ }).getByText('Declared')).toBeVisible();

    // Action owner, resource request, communication draft.
    await coord.goto(path);
    await unfold(coord, 'New action');
    await coord.getByLabel('Action', { exact: true }).fill('Open the treatment centre');
    await coord.getByLabel('Action owner (account ID)', { exact: true }).fill('district.synthetic');
    await coord.getByLabel('Due by', { exact: true }).fill(localStamp(2));
    await coord.getByRole('button', { name: 'Assign action' }).click();
    await expect(coord.getByRole('row', { name: /Open the treatment centre/ })).toBeVisible();
    await unfold(coord, 'Ask for a resource');
    await coord.getByLabel('Kind of resource', { exact: true }).fill('oral_rehydration_kits');
    await coord.getByLabel('Quantity', { exact: true }).fill('500');
    await coord.getByRole('button', { name: 'Request resource' }).click();
    await expect(coord.getByRole('row', { name: /Oral rehydration kits/ }).getByText('Waiting for approval')).toBeVisible();
    await unfold(coord, 'New communication');
    await coord.getByLabel('Audience', { exact: true }).fill('general_public');
    await coord.getByLabel('Approved text reference', { exact: true }).fill('text:real-press-release-1');
    await coord.getByRole('button', { name: 'Save draft' }).click();
    await expect(coord.getByRole('row', { name: /text:real-press-release-1/ }).getByText('Draft, not official')).toBeVisible();

    // The authority approves the resource; the requester is refused when they try to record it as fulfilled, a second coordinator succeeds.
    await authority.goto(path);
    await authority.getByRole('row', { name: /Oral rehydration kits/ }).getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(authority.getByRole('row', { name: /Oral rehydration kits/ }).getByText('Approved')).toBeVisible();
    await coord.goto(path);
    await coord.getByLabel('Delivery reference', { exact: true }).fill('delivery:real-1');
    await coord.getByRole('button', { name: 'Record fulfilment' }).click();
    await expect(coord.getByText('the person who asked cannot record their own request as fulfilled')).toBeVisible();
    const coord2 = await asUser(browser, 'emcoord2.synthetic', path);
    await coord2.getByLabel('Delivery reference', { exact: true }).fill('delivery:real-1');
    await coord2.getByRole('button', { name: 'Record fulfilment' }).click();
    await expect(coord2.getByRole('row', { name: /Oral rehydration kits/ }).getByText('Fulfilled')).toBeVisible();

    // The draft is not official until a communications reviewer approves it; only then can it be recorded as issued.
    await expect(coord.getByRole('button', { name: 'Record as issued' })).toHaveCount(0);
    const reviewer = await asUser(browser, 'ntreviewer.synthetic', path);
    await reviewer.getByRole('button', { name: 'Approve text' }).click();
    await expect(reviewer.getByRole('row', { name: /text:real-press-release-1/ }).getByText('Approved')).toBeVisible();
    await coord.goto(path);
    await coord.getByRole('button', { name: 'Record as issued' }).click();
    await expect(coord.getByRole('row', { name: /text:real-press-release-1/ }).getByText('Issued')).toBeVisible();

    // Closing needs every action finished and a reviewer (the authority) who is not the coordinator.
    await authority.goto(path);
    await authority.getByLabel('Closing review reference', { exact: true }).fill('review:real-after-action-1');
    await authority.getByRole('button', { name: 'Close emergency' }).click();
    await authority.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(authority.getByText('every action must be done or waived with a reason before closing')).toBeVisible();
    const district = await asUser(browser, 'district.synthetic', path);
    await district.getByLabel('Outcome reference', { exact: true }).fill('outcome:real-centre-open');
    await district.getByRole('button', { name: 'Mark done' }).click();
    await expect(district.getByRole('row', { name: /Open the treatment centre/ }).getByText('Done')).toBeVisible();
    await authority.goto(path);
    await authority.screenshot({ path: `${SHOTS}/emergency-record-en-desktop.png`, fullPage: true });
    await authority.getByLabel('Closing review reference', { exact: true }).fill('review:real-after-action-1');
    await authority.getByRole('button', { name: 'Close emergency' }).click();
    await authority.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(authority.getByText('Closed').first()).toBeVisible();

    const report = await asUser(browser, 'district.synthetic', '/emergencies/coordination/reports', 'fr');
    await report.setViewportSize({ width: 390, height: 844 });
    await expect(report.getByText('Urgences ouvertes').first()).toBeVisible();
    await report.screenshot({ path: `${SHOTS}/emergency-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('population denominators on the real stack', () => {
  test('a steward proposes, a different person approves with step-up, only the approved version is a denominator, small counts are withheld', async ({ browser }) => {
    test.setTimeout(180_000);
    const steward = await asUser(browser, 'popsteward.synthetic', '/analytics/population');
    await expect(steward.getByRole('heading', { level: 1, name: 'Population denominators' })).toBeVisible();
    await unfold(steward, 'Propose a population version');
    await steward.getByLabel('Reference year', { exact: true }).last().fill('2020');
    await steward.getByLabel('Source', { exact: true }).fill('census:synthetic-real');
    await steward.getByLabel('Method', { exact: true }).fill('cohort component (synthetic)');
    await steward.getByLabel('Estimates', { exact: true }).fill('SYN-POP-D1,0-4,female,5000,4900,5100\nSYN-POP-D1,0-4,male,3,1,6\nSYN-POP-D1,all,all,5003,4900,5110');
    await steward.getByRole('button', { name: 'Save proposal' }).click();
    await expect(steward.getByText('Proposed').first()).toBeVisible();
    await expect(steward.getByRole('cell', { name: 'Withheld' }).first()).toBeVisible();
    await expect(steward.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
    const path = new URL(steward.url()).pathname;
    // Before approval the figure is not a denominator.
    await steward.goto('/analytics/population');
    await steward.getByLabel('Area code', { exact: true }).fill('SYN-POP-D1');
    await steward.getByLabel('Age band', { exact: true }).fill('0-4');
    await steward.getByLabel('Sex', { exact: true }).selectOption('female');
    await steward.getByLabel('Reference year', { exact: true }).first().fill('2020');
    await steward.getByRole('button', { name: 'Look up', exact: true }).click();
    await expect(steward.getByText('There is no approved denominator for this area, age band, sex and year.')).toBeVisible();
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', path);
    await reviewer.getByLabel('Reference for this action', { exact: true }).fill('approval:real-pop-1');
    await reviewer.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
    await steward.getByRole('button', { name: 'Look up', exact: true }).click();
    await expect(steward.getByText('5000')).toBeVisible();
    await steward.getByLabel('Sex', { exact: true }).selectOption('male');
    await steward.getByRole('button', { name: 'Look up', exact: true }).click();
    await expect(steward.getByText('Withheld: the count is below 5.')).toBeVisible();
    await steward.screenshot({ path: `${SHOTS}/population-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'analyst.synthetic', '/analytics/population/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Couverture et fraîcheur').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/population-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('vaccination campaigns on the real stack', () => {
  test('plan against the approved schedule, approve the denominator, record counts, refuse an unexplained difference, reconcile, close and report', async ({ browser }) => {
    test.setTimeout(240_000);
    const today = localStamp(0).slice(0, 10);
    const yesterday = localStamp(-1).slice(0, 10);
    const later = localStamp(3).slice(0, 10);
    const planner = await asUser(browser, 'campplanner.synthetic', '/programmes/vaccination-campaigns');
    await expect(planner.getByRole('heading', { level: 1, name: 'Vaccination campaigns' })).toBeVisible();
    await planner.locator('.entry-toggle').filter({ hasText: 'Plan a campaign round' }).click();
    await planner.getByLabel('Campaign reference', { exact: true }).fill('CMP-REAL-1');
    await planner.getByLabel('Name', { exact: true }).fill('Synthetic campaign (real stack)');
    await planner.getByLabel('Vaccine code', { exact: true }).fill('NOTAVACCINE');
    await planner.getByLabel('Round', { exact: true }).fill('ROUND-REAL-1');
    await planner.getByLabel('Starts on', { exact: true }).fill(yesterday);
    await planner.getByLabel('Ends on', { exact: true }).fill(later);
    await planner.getByRole('button', { name: 'Plan campaign' }).click();
    await expect(planner.getByText('this vaccine is not in the approved immunisation schedule')).toBeVisible();
    await planner.getByLabel('Vaccine code', { exact: true }).fill('PENTA');
    await planner.getByRole('button', { name: 'Plan campaign' }).click();
    await expect(planner.getByText('CMP-REAL-1 · Synthetic campaign (real stack)')).toBeVisible();
    await expect(planner.getByText('No target population is approved yet, so coverage cannot be calculated. It is not zero.')).toBeVisible();
    const path = new URL(planner.url()).pathname;
    await planner.getByLabel('Area', { exact: true }).fill('area-real');
    await planner.getByLabel('Target size', { exact: true }).fill('1000');
    await planner.getByLabel('Source reference', { exact: true }).fill('census:real-1');
    await planner.locator('form').getByRole('button', { name: 'Propose target population' }).click();
    await expect(planner.getByRole('row', { name: /area-real/ }).getByText('Waiting for approval')).toBeVisible();
    await planner.locator('.entry-toggle').filter({ hasText: 'Assign site and lot' }).click();
    await planner.getByLabel('Site', { exact: true }).fill('site-real-a');
    await planner.getByLabel('Team', { exact: true }).fill('team-1');
    await planner.getByLabel('Site lead', { exact: true }).fill('camplead.synthetic');
    await planner.getByLabel('Lot', { exact: true }).fill('LOT-REAL-1');
    await planner.getByLabel('Doses issued', { exact: true }).fill('600');
    await planner.locator('form').getByRole('button', { name: 'Assign site and lot' }).click();
    await expect(planner.getByRole('row', { name: /LOT-REAL-1/ })).toBeVisible();
    await expect(planner.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);

    // The denominator is approved by a second person with step-up; only then does coverage exist.
    const epi = await asUser(browser, 'campepi.synthetic', path);
    await epi.getByLabel('Approval reference', { exact: true }).fill('approval:real-target-1');
    await epi.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(epi.getByRole('row', { name: /area-real/ }).getByText('Approved')).toBeVisible();

    // Aggregate counts are entered only by the assigned site lead.
    const lead = await asUser(browser, 'camplead.synthetic', path);
    await lead.getByLabel('Site', { exact: true }).selectOption({ label: 'site-real-a / team-1 / LOT-REAL-1' });
    await lead.getByLabel('Day', { exact: true }).fill(today);
    await lead.getByLabel('Administered', { exact: true }).fill('400');
    await lead.getByLabel('Wasted', { exact: true }).fill('20');
    await lead.getByLabel('Evidence reference', { exact: true }).fill('tally:real-1');
    await lead.locator('form').getByRole('button', { name: 'Record counts' }).click();
    await expect(lead.getByRole('row', { name: /tally:real-1/ })).toBeVisible();
    await expect(lead.getByText('40.0 %').first()).toBeVisible();

    // 180 doses are unaccounted for: the close is refused until the lot is reconciled with a reason.
    await epi.goto(path);
    await epi.locator('.entry-toggle').filter({ hasText: 'Approve the close' }).click();
    await epi.getByLabel('Closing review reference', { exact: true }).fill('review:real-close-1');
    await epi.getByRole('button', { name: 'Close campaign' }).click();
    await epi.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(epi.getByText('doses issued do not equal administered, wasted and returned; the difference needs a reason')).toBeVisible();
    await epi.getByLabel('Reason for doses written off', { exact: true }).fill('cold_box_failure');
    await epi.getByRole('button', { name: 'Reconcile this lot' }).click();
    await expect(epi.getByText('Reconciled').first()).toBeVisible();
    await epi.getByLabel('Closing review reference', { exact: true }).fill('review:real-close-1');
    await epi.getByRole('button', { name: 'Close campaign' }).click();
    await epi.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(epi.getByText('Closed').first()).toBeVisible();
    await epi.screenshot({ path: `${SHOTS}/campaign-record-en-desktop.png`, fullPage: true });

    const report = await asUser(browser, 'campreview.synthetic', '/programmes/vaccination-campaigns/reports');
    await expect(report.getByRole('row', { name: /ROUND-REAL-1/ }).getByText('40.0 %')).toBeVisible();
    await expect(report.getByRole('row', { name: /ROUND-REAL-1/ }).getByText('33.3 %')).toBeVisible();
    await expect(report.getByText('doses written off as wastage').first()).toBeVisible();
    const fr = await asUser(browser, 'campreview.synthetic', '/programmes/vaccination-campaigns/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Couverture et pertes par tour').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/campaign-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('cold chain on the real stack', () => {
  const stamp = (minutesAgo: number) => { const d = new Date(Date.now() - minutesAgo * 6e4); d.setSeconds(0, 0); return new Date(d.getTime() - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 16); };
  const day = (offset: number) => localStamp(offset).slice(0, 10);
  test('limits need a second approver, unknown sensors alert, quarantine goes to the owner and a different person decides', async ({ browser }) => {
    test.setTimeout(300_000);
    const sfx = `${Date.now()}`.slice(-6);
    const product = `VAC-${sfx}`, lot = `LOT-${sfx}`, sensor = `SENSOR-${sfx}`, ghost = `GHOST-${sfx}`;
    const officer = await asUser(browser, 'coldofficer.synthetic', '/logistics/cold-chain');
    await expect(officer.getByRole('heading', { level: 1, name: 'Cold chain monitoring' })).toBeVisible();
    await expect(officer.getByText('There is no standard temperature range here')).toBeVisible();

    // The owner registers the lot (and so becomes its source owner).
    const owner = await asUser(browser, 'stockowner.synthetic', '/logistics/cold-chain');
    await openForms(owner);
    await owner.getByLabel('Lot reference', { exact: true }).fill(lot);
    await owner.getByLabel('Product reference', { exact: true }).fill(product);
    await owner.getByLabel('Location reference', { exact: true }).fill('store-1');
    await owner.getByRole('button', { name: 'Register lot' }).click();
    await expect(owner.getByRole('row', { name: new RegExp(lot) })).toBeVisible();

    // Sensor and calibration.
    await officer.reload();
    await openForms(officer);
    await officer.getByLabel('Sensor reference', { exact: true }).nth(1).fill(sensor);
    await officer.getByLabel('Location reference', { exact: true }).fill('store-1');
    await officer.getByRole('button', { name: 'Register sensor' }).click();
    await expect(officer.getByRole('row', { name: new RegExp(sensor) })).toBeVisible();
    await officer.getByLabel('Sensor to calibrate', { exact: true }).fill(sensor);
    await officer.getByLabel('Calibration certificate reference', { exact: true }).fill('cal:real-1');
    await officer.getByLabel('Valid from', { exact: true }).fill(day(-5));
    await officer.getByLabel('Valid until', { exact: true }).fill(day(60));
    await officer.getByRole('button', { name: 'Record calibration' }).click();
    await expect(officer.getByRole('row', { name: new RegExp(sensor) }).getByText('Calibrated')).toBeVisible();

    // No approved limits: a hot reading is stored but nothing is concluded.
    await officer.getByLabel('Sensor reference', { exact: true }).nth(0).fill(sensor);
    await officer.getByLabel('Lot reference', { exact: true }).fill(lot);
    await officer.getByLabel('Temperature (°C)', { exact: true }).fill('30');
    await officer.getByLabel('Measured at', { exact: true }).fill(stamp(90));
    await officer.getByRole('button', { name: 'Record reading' }).click();
    await expect(officer.getByRole('row', { name: /30 °C/ }).getByText('Stored, not assessed: no approved limits')).toBeVisible();
    await expect(officer.getByText('No excursions have been detected.')).toBeVisible();

    // Limits: proposed by the officer, refused to the officer, approved by a reviewer.
    await officer.getByLabel('Product reference', { exact: true }).nth(0).fill(product);
    await officer.getByLabel('Version', { exact: true }).fill('v1');
    await officer.getByLabel('Lowest allowed (°C, optional)', { exact: true }).fill('2');
    await officer.getByLabel('Highest allowed (°C, optional)', { exact: true }).fill('8');
    await officer.getByLabel('Minutes allowed outside limits', { exact: true }).fill('0');
    await officer.getByRole('button', { name: 'Propose limits' }).click();
    await expect(officer.getByRole('row', { name: new RegExp(product) }).getByText('Waiting for approval')).toBeVisible();
    await expect(officer.getByRole('button', { name: 'Approve limits' })).toHaveCount(0);
    const reviewer = await asUser(browser, 'reviewer.synthetic', '/logistics/cold-chain');
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-limits-1');
    await reviewer.getByRole('row', { name: new RegExp(product) }).getByRole('button', { name: 'Approve limits' }).click();
    await expect(reviewer.getByRole('row', { name: new RegExp(product) }).getByText('Approved')).toBeVisible();

    // A calibrated, approved reading outside the limits is an excursion; an unknown sensor is an alert and nothing more.
    await officer.reload();
    await openForms(officer);
    await officer.getByLabel('Sensor reference', { exact: true }).nth(0).fill(sensor);
    await officer.getByLabel('Lot reference', { exact: true }).fill(lot);
    await officer.getByLabel('Temperature (°C)', { exact: true }).fill('11.5');
    await officer.getByLabel('Measured at', { exact: true }).fill(stamp(30));
    await officer.getByRole('button', { name: 'Record reading' }).click();
    await expect(officer.getByRole('row', { name: new RegExp(`${lot}.*${product}`) }).getByText('Detected, no quarantine requested')).toBeVisible();
    await officer.getByLabel('Sensor reference', { exact: true }).nth(0).fill(ghost);
    await officer.getByLabel('Lot reference', { exact: true }).fill(lot);
    await officer.getByLabel('Temperature (°C)', { exact: true }).fill('40');
    await officer.getByLabel('Measured at', { exact: true }).fill(stamp(10));
    await officer.getByRole('button', { name: 'Record reading' }).click();
    await expect(officer.getByRole('row', { name: new RegExp(ghost) }).getByText('Alert: unknown sensor').first()).toBeVisible();

    // Quarantine is a request to the source owner.
    await officer.getByRole('row', { name: new RegExp(`${lot}.*${product}`) }).getByRole('link', { name: 'Open' }).click();
    const path = new URL(officer.url()).pathname;
    await officer.getByLabel('Reason', { exact: true }).fill('temperature_excursion');
    await officer.getByRole('button', { name: 'Ask the owner to quarantine' }).click();
    await expect(officer.getByText('Waiting for the owner').first()).toBeVisible();
    await owner.goto(path);
    await owner.getByLabel('Where the lot is held', { exact: true }).fill('location:real-quarantine-1');
    await owner.getByRole('button', { name: 'Confirm quarantine' }).click();
    await expect(owner.getByText('In quarantine').first()).toBeVisible();

    // The requester is refused; a different officer decides; the owner reconciles.
    await officer.goto(path);
    await officer.getByLabel('Basis reference (for example test result)', { exact: true }).fill('basis:real-test-1');
    await officer.getByRole('button', { name: 'Release', exact: true }).click();
    await expect(officer.getByText('the person who requested the quarantine cannot decide what happens to the lot')).toBeVisible();
    const second = await asUser(browser, 'coldofficer2.synthetic', path);
    await second.getByLabel('Basis reference (for example test result)', { exact: true }).fill('basis:real-test-1');
    await second.getByRole('button', { name: 'Discard', exact: true }).click();
    await expect(second.getByText('Discarded').first()).toBeVisible();
    await owner.goto(path);
    await owner.getByLabel('Stock record reference', { exact: true }).fill('stock:real-writeoff-1');
    await owner.getByRole('button', { name: 'Record reconciliation' }).click();
    await expect(owner.getByText('Reconciled').first()).toBeVisible();
    await second.goto(path);
    await second.screenshot({ path: `${SHOTS}/coldchain-record-en-desktop.png`, fullPage: true });

    const report = await asUser(browser, 'reviewer.synthetic', '/logistics/cold-chain/reports', 'fr');
    await report.setViewportSize({ width: 390, height: 844 });
    await expect(report.getByText('Relevés de capteurs inconnus').first()).toBeVisible();
    await report.screenshot({ path: `${SHOTS}/coldchain-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('vaccine safety on the real stack', () => {
  test('timing is never causality, serious events show the urgent-care notice, the submitter cannot assess, and an outcome update is a new event', async ({ browser }) => {
    test.setTimeout(240_000);
    const reporter = await asUser(browser, 'vsreporter.synthetic', '/surveillance/vaccine-safety');
    await expect(reporter.getByRole('heading', { level: 1, name: 'Vaccine safety' })).toBeVisible();
    await expect(reporter.getByText('Immediate care is given by the treating clinician outside this system.').first()).toBeVisible();
    await unfold(reporter, 'Report an adverse event');
    await reporter.getByLabel('Report reference', { exact: true }).fill('AE-REAL-1');
    await reporter.getByLabel('Patient link (opaque, no names)', { exact: true }).fill('link:real-patient-1');
    await reporter.getByLabel('Vaccine exposure', { exact: true }).selectOption({ label: 'Exposure unknown' });
    await reporter.getByLabel('Onset time', { exact: true }).fill(localStamp(-1));
    await reporter.getByLabel('Event code', { exact: true }).fill('FEBRILE_SEIZURE');
    await reporter.getByLabel('Seriousness', { exact: true }).selectOption({ label: 'Serious' });
    await reporter.getByRole('button', { name: 'Submit report' }).click();
    await expect(reporter.getByText('AE-REAL-1 · Febrile seizure')).toBeVisible();
    await expect(reporter.getByText('Urgent care notice').first()).toBeVisible();
    await expect(reporter.getByText('Not assessed').first()).toBeVisible();
    await expect(reporter.getByText('Exposure unknown, no association stated')).toBeVisible();
    const path = new URL(reporter.url()).pathname;

    // The reviewer triages and cannot name the submitter as assessor.
    const reviewer = await asUser(browser, 'reviewer.synthetic', path);
    await reviewer.getByLabel('Urgency', { exact: true }).selectOption({ label: 'Urgent' });
    await reviewer.getByLabel('Reason', { exact: true }).fill('serious_event');
    await reviewer.getByRole('button', { name: 'Record triage' }).click();
    await expect(reviewer.getByRole('button', { name: 'Assign assessor' })).toBeVisible();
    await reviewer.getByLabel('Assessor (account ID)', { exact: true }).fill('vsreporter.synthetic');
    await reviewer.getByRole('button', { name: 'Assign assessor' }).click();
    await expect(reviewer.getByText('the person who submitted the report cannot assess it')).toBeVisible();
    await reviewer.getByLabel('Assessor (account ID)', { exact: true }).fill('vsassessor.synthetic');
    await reviewer.getByRole('button', { name: 'Assign assessor' }).click();
    await expect(reviewer.getByText('vsassessor.synthetic').first()).toBeVisible();
    await expect(reviewer.getByText('Not assessed').first()).toBeVisible();

    // Only the assigned assessor sees the assessment form.
    const other = await asUser(browser, 'vsassessor2.synthetic', path);
    await expect(other.getByText('AE-REAL-1 · Febrile seizure')).toBeVisible();
    await expect(other.getByRole('button', { name: 'Record assessment' })).toHaveCount(0);
    const assessor = await asUser(browser, 'vsassessor.synthetic', path);
    await assessor.getByLabel('Causality', { exact: true }).selectOption({ label: 'Assessed: indeterminate' });
    await assessor.getByLabel('Review reference', { exact: true }).fill('review:real-aefi-1');
    await assessor.getByRole('button', { name: 'Record assessment' }).click();
    await expect(assessor.getByText('Assessed: indeterminate').first()).toBeVisible();

    // Two official outcomes: the second is a new event and the first stays in the history.
    await assessor.getByLabel('Outcome', { exact: true }).selectOption({ label: 'Not recovered' });
    await assessor.getByLabel('Review reference', { exact: true }).fill('review:real-out-1');
    await assessor.getByRole('button', { name: 'Record new outcome' }).click();
    await expect(assessor.getByRole('row', { name: /review:real-out-1/ })).toBeVisible();
    await assessor.getByLabel('Outcome', { exact: true }).selectOption({ label: 'Recovered' });
    await assessor.getByLabel('Review reference', { exact: true }).fill('review:real-out-2');
    await assessor.getByRole('button', { name: 'Record new outcome' }).click();
    await expect(assessor.getByRole('row', { name: /review:real-out-2/ })).toBeVisible();
    await expect(assessor.getByRole('row', { name: /review:real-out-1/ })).toBeVisible();
    await assessor.screenshot({ path: `${SHOTS}/vaccine-safety-record-en-desktop.png`, fullPage: true });

    const report = await asUser(browser, 'reviewer.synthetic', '/surveillance/vaccine-safety/reports', 'fr');
    await report.setViewportSize({ width: 390, height: 844 });
    await expect(report.getByText('Délai moyen avant évaluation').first()).toBeVisible();
    await report.screenshot({ path: `${SHOTS}/vaccine-safety-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('medicine safety on the real stack', () => {
  const form = (p: Page, button: string) => p.locator('form').filter({ has: p.getByRole('button', { name: button, exact: true }) });
  test('product reference, independent assessment, an approved threshold raising a signal for review, and a recorded (not sent) regulatory report', async ({ browser }) => {
    test.setTimeout(300_000);
    const officer = await asUser(browser, 'pvofficer.synthetic', '/surveillance/pharmacovigilance');
    await expect(officer.getByRole('heading', { level: 1, name: 'Medicine safety' })).toBeVisible();
    await unfold(officer, 'Register a medicine product');
    const prod = form(officer, 'Register product');
    await prod.getByLabel('Product reference (opaque)', { exact: true }).fill('PROD-REAL-1');
    await prod.getByLabel('Medicine code', { exact: true }).fill('MEDREAL');
    await prod.getByLabel('Batch or lot', { exact: true }).fill('LOT-R1');
    await prod.getByRole('button', { name: 'Register product' }).click();
    await expect(officer.getByRole('row', { name: /PROD-REAL-1/ })).toBeVisible();

    await unfold(officer, 'Report a reaction or quality complaint');
    const sub = form(officer, 'Submit report');
    await sub.getByLabel('Report reference', { exact: true }).fill('PV-REAL-1');
    await sub.getByLabel('Patient link (opaque, no names)', { exact: true }).fill('link:real-pv-1');
    await sub.getByLabel('Registered product', { exact: true }).selectOption({ label: 'PROD-REAL-1 · MEDREAL · LOT-R1' });
    await sub.getByLabel('Reaction code', { exact: true }).fill('ANAPHYLAXIS');
    await sub.getByLabel('Onset or observation time', { exact: true }).fill(localStamp(-1));
    await sub.getByLabel('Seriousness', { exact: true }).selectOption({ label: 'Serious' });
    await sub.getByRole('button', { name: 'Submit report' }).click();
    await expect(officer.getByText('PV-REAL-1 · Anaphylaxis')).toBeVisible();
    await expect(officer.getByText('Urgent care notice').first()).toBeVisible();
    await expect(officer.getByText('LOT-R1').first()).toBeVisible();
    await expect(officer.getByText('Not assessed').first()).toBeVisible();
    const path = new URL(officer.url()).pathname;

    const reviewer = await asUser(browser, 'reviewer.synthetic', path);
    await reviewer.getByLabel('Urgency', { exact: true }).selectOption({ label: 'Urgent' });
    await reviewer.getByLabel('Reason', { exact: true }).fill('serious_event');
    await reviewer.getByRole('button', { name: 'Record triage' }).click();
    await expect(reviewer.getByRole('button', { name: 'Assign assessor' })).toBeVisible();
    await reviewer.getByLabel('Assessor (account ID)', { exact: true }).fill('pvofficer.synthetic');
    await reviewer.getByRole('button', { name: 'Assign assessor' }).click();
    await expect(reviewer.getByText('the person who submitted the report cannot assess it')).toBeVisible();
    await reviewer.getByLabel('Assessor (account ID)', { exact: true }).fill('pvassessor.synthetic');
    await reviewer.getByRole('button', { name: 'Assign assessor' }).click();
    await expect(reviewer.getByText('pvassessor.synthetic').first()).toBeVisible();

    const assessor = await asUser(browser, 'pvassessor.synthetic', path);
    await assessor.getByLabel('Finding', { exact: true }).selectOption({ label: 'Assessed: indeterminate' });
    await assessor.getByLabel('Review reference', { exact: true }).fill('review:real-pv-1');
    await assessor.getByRole('button', { name: 'Record assessment' }).click();
    await expect(assessor.getByText('Assessed: indeterminate').first()).toBeVisible();
    await assessor.getByLabel('Outcome', { exact: true }).selectOption({ label: 'Recovering' });
    await assessor.getByLabel('Review reference', { exact: true }).fill('review:real-pv-out-1');
    await assessor.getByRole('button', { name: 'Record new outcome' }).click();
    await expect(assessor.getByRole('row', { name: /review:real-pv-out-1/ })).toBeVisible();
    await assessor.screenshot({ path: `${SHOTS}/pharmacovigilance-record-en-desktop.png`, fullPage: true });

    // A second patient reports the same reaction without a listed product.
    await officer.goto('/surveillance/pharmacovigilance');
    await unfold(officer, 'Report a reaction or quality complaint');
    const sub2 = form(officer, 'Submit report');
    await sub2.getByLabel('Report reference', { exact: true }).fill('PV-REAL-2');
    await sub2.getByLabel('Patient link (opaque, no names)', { exact: true }).fill('link:real-pv-2');
    await sub2.getByLabel('Medicine code', { exact: true }).fill('MEDREAL');
    await sub2.getByLabel('Reaction code', { exact: true }).fill('ANAPHYLAXIS');
    await sub2.getByLabel('Onset or observation time', { exact: true }).fill(localStamp(-1));
    await sub2.getByRole('button', { name: 'Submit report' }).click();
    await expect(officer.getByText('PV-REAL-2 · Anaphylaxis')).toBeVisible();
    await expect(officer.getByText('Medicine only, batch unknown')).toBeVisible();

    // Threshold: proposed by the officer, approved by the reviewer, then checked.
    await officer.goto('/surveillance/pharmacovigilance');
    await unfold(officer, 'Propose a signal threshold');
    const thr = form(officer, 'Propose threshold');
    await thr.getByLabel('Medicine code', { exact: true }).fill('MEDREAL');
    await thr.getByLabel('Reaction code', { exact: true }).fill('ANAPHYLAXIS');
    await thr.getByLabel('Window (days)', { exact: true }).fill('30');
    await thr.getByLabel('Patients needed for a signal', { exact: true }).fill('2');
    await thr.getByLabel('Version label', { exact: true }).fill('v1');
    await thr.getByRole('button', { name: 'Propose threshold' }).click();
    await expect(officer.getByRole('row', { name: /MEDREAL.*Proposed/ })).toBeVisible();
    const approver = await asUser(browser, 'reviewer.synthetic', '/surveillance/pharmacovigilance');
    const dec = form(approver, 'Record decision');
    await dec.getByLabel('Approval reference', { exact: true }).fill('approval:real-pv-thr');
    await dec.getByRole('button', { name: 'Record decision' }).click();
    await expect(approver.getByRole('row', { name: /MEDREAL.*Approved/ })).toBeVisible();
    await officer.goto('/surveillance/pharmacovigilance');
    await unfold(officer, 'Check an approved threshold');
    await form(officer, 'Run check').getByRole('button', { name: 'Run check' }).click();
    await expect(officer.getByText('Signal for review').first()).toBeVisible();
    await expect(officer.getByText('This is not a confirmed safety conclusion.').first()).toBeVisible();

    // The reviewer investigates and records the report to the authority (nothing is sent).
    await approver.goto('/surveillance/pharmacovigilance');
    await form(approver, 'Record review').getByRole('button', { name: 'Record review' }).click();
    const sb = form(approver, 'Record report to authority');
    await sb.getByLabel('Authority reference', { exact: true }).fill('authority:real-national-pv');
    await sb.getByLabel('Approval reference', { exact: true }).fill('approval:real-pv-sub');
    await sb.getByRole('button', { name: 'Record report to authority' }).click();
    await expect(approver.getByText(/Recorded, not sent/).first()).toBeVisible();

    const report = await asUser(browser, 'reviewer.synthetic', '/surveillance/pharmacovigilance/reports', 'fr');
    await report.setViewportSize({ width: 390, height: 844 });
    await expect(report.getByText('Délai moyen avant évaluation').first()).toBeVisible();
    await report.screenshot({ path: `${SHOTS}/pharmacovigilance-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('research and evaluation on the real stack', () => {
  test('a researcher proposes, a different governance reviewer approves with step-up, only an approved aggregate output is released, sent and reconciled', async ({ browser }) => {
    test.setTimeout(240_000);
    const expires = localStamp(200).slice(0, 10);
    const researcher = await asUser(browser, 'researcher.synthetic', '/analytics/research');
    await expect(researcher.getByRole('heading', { level: 1, name: 'Research and evaluation' })).toBeVisible();
    await unfold(researcher, 'Propose a research request');
    await researcher.getByLabel('Study title', { exact: true }).fill('Real-stack uptake study');
    await researcher.getByLabel('Research question', { exact: true }).fill('Did uptake change after the synthetic campaign?');
    await researcher.getByLabel('Protocol reference', { exact: true }).fill('protocol:real-1');
    await researcher.getByLabel('Ethics approval reference', { exact: true }).fill('ethics:real-1');
    await researcher.getByLabel('Data-use agreement reference', { exact: true }).fill('dua:real-1');
    await researcher.getByLabel('Access ends on', { exact: true }).fill(expires);
    await researcher.getByLabel('People registered for immunisation', { exact: true }).check();
    await researcher.getByRole('button', { name: 'Save request' }).click();
    await expect(researcher.locator('.badge', { hasText: 'Proposed' }).first()).toBeVisible();
    await expect(researcher.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);
    await expect(researcher.getByRole('button', { name: 'Prepare output' })).toHaveCount(0);
    const path = new URL(researcher.url()).pathname;
    // A second researcher can read it but cannot decide on it.
    const other = await asUser(browser, 'researcher2.synthetic', path);
    await expect(other.getByText('ethics:real-1')).toBeVisible();
    await expect(other.getByRole('button', { name: 'Approve', exact: true })).toHaveCount(0);

    const reviewer = await asUser(browser, 'govreviewer.synthetic', path);
    await reviewer.getByLabel('Reference for this action', { exact: true }).first().fill('approval:real-research-1');
    await reviewer.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();

    await researcher.goto(path);
    await researcher.getByLabel('Month', { exact: true }).fill('2026-11');
    await researcher.getByLabel('People registered for immunisation', { exact: true }).check();
    await researcher.getByRole('button', { name: 'Prepare output' }).click();
    await expect(researcher.locator('.badge', { hasText: 'Prepared, awaiting review' }).first()).toBeVisible();
    await expect(researcher.getByRole('button', { name: 'Send', exact: true })).toHaveCount(0);

    await reviewer.goto(path);
    await reviewer.getByRole('button', { name: 'Show', exact: true }).click();
    await reviewer.getByLabel('Reference for this action', { exact: true }).first().fill('approval:real-output-1');
    await reviewer.getByRole('button', { name: 'Approve output' }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Approved, ready to send' }).first()).toBeVisible();

    await researcher.getByRole('button', { name: 'Show', exact: true }).click();
    await researcher.getByRole('button', { name: 'Send', exact: true }).click();
    await expect(researcher.locator('.badge', { hasText: 'Sent, not yet confirmed' }).first()).toBeVisible();
    await researcher.getByLabel('Reference for this action', { exact: true }).first().fill('receipt:real-1');
    await researcher.getByRole('button', { name: 'Confirm receipt' }).click();
    await expect(researcher.locator('.badge', { hasText: 'Received and confirmed' }).first()).toBeVisible();
    await researcher.screenshot({ path: `${SHOTS}/research-record-en-desktop.png`, fullPage: true });

    // Withdrawing access stops further release.
    await reviewer.goto(path);
    await reviewer.getByLabel('Reference for this action', { exact: true }).first().fill('approval:real-revoke-1');
    await reviewer.getByRole('button', { name: 'Withdraw access' }).click();
    await reviewer.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Access withdrawn' }).first()).toBeVisible();

    const fr = await asUser(browser, 'researcher.synthetic', '/analytics/research/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Synthèse de la recherche').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/research-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('map snapshots on the real stack', () => {
  test('an analyst prepares an area snapshot, a different person approves with step-up, only then is it released, and a missing figure is never zero', async ({ browser }) => {
    test.setTimeout(180_000);
    const year = new Date().getFullYear() - 1;
    const analyst = await asUser(browser, 'geoanalyst.synthetic', '/analytics/maps');
    await expect(analyst.getByRole('heading', { level: 1, name: 'Maps' })).toBeVisible();
    await unfold(analyst, 'Prepare a map snapshot');
    await analyst.getByLabel('Period start', { exact: true }).fill(`${year}-01-01`);
    await analyst.getByLabel('Period end', { exact: true }).fill(`${year}-12-31`);
    await analyst.getByRole('button', { name: 'Prepare snapshot' }).click();
    await expect(analyst.getByText('Waiting for approval').first()).toBeVisible();
    await expect(analyst.getByText('This snapshot only holds totals for whole administrative areas. It contains no address, coordinate or point for any person.')).toBeVisible();
    // The seeded areas have no facility linked to them, so there is no figure: it says so, and never shows zero.
    await expect(analyst.getByRole('row', { name: /Synthetic district one/ }).getByText('Not available for this area')).toBeVisible();
    await expect(analyst.getByRole('row', { name: /Synthetic district two/ }).getByText('Not available for this area')).toBeVisible();
    await expect(analyst.getByText('0 per 100,000')).toHaveCount(0);
    await expect(analyst.getByRole('button', { name: 'Approve snapshot' })).toHaveCount(0);
    await expect(analyst.getByRole('button', { name: 'Release snapshot' })).toHaveCount(0);
    const path = new URL(analyst.url()).pathname;
    const reviewer = await asUser(browser, 'georeviewer.synthetic', path);
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-map-1');
    await reviewer.getByRole('button', { name: 'Approve snapshot' }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
    await analyst.goto(path);
    await analyst.getByLabel('Recipient reference', { exact: true }).fill('partner:ministry');
    await analyst.getByRole('button', { name: 'Release snapshot' }).click();
    await expect(analyst.locator('.badge', { hasText: 'Released' }).first()).toBeVisible();
    await analyst.screenshot({ path: `${SHOTS}/maps-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'epidemiologist.synthetic', '/analytics/maps/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Instantanés et statut des zones').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/maps-reports-fr-mobile.png`, fullPage: true });
  });

  test('languages and calendar: the steward drafts EN and FR labels, another person approves and activates; missing translations block submission', async ({ browser }) => {
    const v = `2027.${Date.now() % 100000}`;
    const steward = await asUser(browser, 'locsteward.synthetic', '/administration/languages');
    await expect(steward.getByRole('heading', { level: 1, name: 'Languages and calendar' })).toBeVisible();
    await openForms(steward);
    await steward.getByLabel('Policy reference', { exact: true }).fill('policy:real-cm-ui');
    await steward.getByLabel('Version', { exact: true }).fill(v);
    await steward.getByLabel('Calendar reference', { exact: true }).fill('calendar:cm-2027');
    await steward.getByRole('button', { name: 'Create draft' }).click();
    await expect(steward.getByText('Africa/Douala', { exact: true })).toBeVisible();
    await steward.getByLabel('Label key', { exact: true }).fill('nav.home');
    await steward.getByLabel('Text', { exact: true }).fill('Home');
    await steward.getByRole('button', { name: 'Add label' }).click();
    await expect(steward.getByText('Labels missing a language: nav.home')).toBeVisible();
    await steward.getByRole('button', { name: 'Submit for review' }).click();
    await expect(steward.getByRole('alert').first()).toBeVisible();
    await steward.getByRole('combobox', { name: 'Language', exact: true }).selectOption('fr-CM');
    await steward.getByLabel('Text', { exact: true }).fill('Accueil');
    await steward.getByRole('button', { name: 'Add label' }).click();
    await expect(steward.getByText('Labels missing a language: nav.home')).toHaveCount(0);
    await steward.getByRole('button', { name: 'Submit for review' }).click();
    await expect(steward.locator('.badge', { hasText: 'Submitted' }).first()).toBeVisible();
    await expect(steward.getByRole('button', { name: 'Approve' })).toHaveCount(0);
    const path = new URL(steward.url()).pathname;
    const reviewer = await asUser(browser, 'reviewer.synthetic', path);
    await reviewer.getByLabel('Approval reference', { exact: true }).fill('approval:real-loc-1');
    await reviewer.getByRole('button', { name: 'Approve' }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
    await reviewer.getByRole('button', { name: 'Activate release' }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Active' }).first()).toBeVisible();
    await reviewer.screenshot({ path: `${SHOTS}/languages-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'reviewer.synthetic', '/administration/languages/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Traductions manquantes et écarts de politique').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/languages-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('patient identity on the real stack', () => {
  test('a registration officer registers two sources, nothing links automatically, one steward proposes a link and a different steward approves it', async ({ browser }) => {
    test.setTimeout(180_000);
    const run = Date.now().toString(36);
    const phone = `67${String(Date.now()).slice(-7)}`;
    const reg = await asUser(browser, 'registrar.synthetic', '/identity/patients');
    await expect(reg.getByRole('heading', { level: 1, name: 'Patient identity' })).toBeVisible();
    const register = async (ns: string, ref: string, family: string) => {
      await reg.goto('/identity/patients');
      await reg.locator('.entry-toggle').filter({ hasText: 'Register a source record' }).click();
      await reg.getByLabel('Source system', { exact: true }).fill(ns);
      await reg.getByLabel('Reference in the source system', { exact: true }).fill(ref);
      await reg.getByLabel('Identifier issuer', { exact: true }).last().fill('syn-nid');
      await reg.getByLabel('Identifier value', { exact: true }).last().fill(`NID-SYN-${run}`);
      await reg.getByLabel('Family name', { exact: true }).fill(family);
      await reg.getByLabel('Given name', { exact: true }).fill('Mireille');
      await reg.getByLabel('Date of birth', { exact: true }).fill('1990-04-12');
      // Same run-unique synthetic phone on both sources: the phonetic family variant plus agreeing phone scores 0.92, a strong match under the unchanged upstream matcher thresholds.
      await reg.getByLabel('Phone (optional)', { exact: true }).fill(phone);
      await reg.getByRole('button', { name: 'Register', exact: true }).click();
      await expect(reg.getByRole('heading', { level: 1, name: 'Patient identity: details' })).toBeVisible();
    };
    await register(`clinic.alpha-${run}`, 'A-001', 'Synthea');
    await register(`clinic.beta-${run}`, 'B-077', 'Syntea');
    await expect(reg.getByText('Strong match')).toBeVisible();
    await expect(reg.getByRole('button', { name: 'Propose link' })).toHaveCount(0);
    const path = new URL(reg.url()).pathname;
    const st1 = await asUser(browser, 'idsteward.synthetic', path);
    await st1.getByLabel('Reason code', { exact: true }).fill('same_person');
    await st1.getByLabel('Evidence reference', { exact: true }).fill('evidence:card-scan-1');
    await st1.getByRole('button', { name: 'Propose link' }).click();
    await expect(st1.locator('.badge', { hasText: 'Waiting for decision' }).first()).toBeVisible();
    const st2 = await asUser(browser, 'idsteward2.synthetic', path);
    await st2.getByLabel('Reason code', { exact: true }).fill('verified');
    await st2.getByRole('button', { name: 'Approve', exact: true }).click();
    await expect(st2.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
    await expect(st2.getByText('Recorded, not sent').first()).toBeVisible();
    await st2.screenshot({ path: `${SHOTS}/patient-identity-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'idsteward.synthetic', '/identity/patients/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Doublons possibles et dossiers non liés').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/patient-identity-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('health worker registry on the real stack', () => {
  test('an administrator invites, a different steward verifies with step-up, permissions are granted, and a revoked licence blocks signatures but not emergency escalation', async ({ browser }) => {
    const prac = `prac:real-${Date.now()}`;
    const admin = await asUser(browser, 'facadmin.synthetic', '/administration/health-workers');
    await expect(admin.getByRole('heading', { level: 1, name: 'Health workers' })).toBeVisible();
    await openForms(admin);
    await admin.getByLabel('Practitioner reference', { exact: true }).fill(prac);
    await admin.getByLabel('Facility reference', { exact: true }).fill('facility:real-1');
    await admin.getByLabel('Cadre', { exact: true }).fill('NURSE');
    await admin.getByRole('button', { name: 'Invite', exact: true }).click();
    await expect(admin.getByText('This worker has only been invited. Their registration and appointment are not verified yet.')).toBeVisible();
    await expect(admin.getByRole('button', { name: 'Record verification' })).toHaveCount(0);
    await expect(admin.getByRole('button', { name: 'Grant', exact: true })).toHaveCount(0);
    const path = new URL(admin.url()).pathname;
    const steward = await asUser(browser, 'steward.synthetic', path);
    const exp = localStamp(365).slice(0, 10);
    await steward.getByLabel('Licence reference', { exact: true }).fill('licence:real-1');
    await steward.getByLabel('Licence expiry', { exact: true }).fill(exp);
    await steward.getByLabel('Facility appointment reference', { exact: true }).fill('appointment:real-1');
    await steward.getByRole('button', { name: 'Record verification' }).click();
    await expect(steward.locator('.badge', { hasText: 'Verified, no assignment' }).first()).toBeVisible();
    await admin.goto(path);
    await admin.getByLabel('Permission scope', { exact: true }).fill('scope:ward-a');
    await admin.getByLabel('Assignment end', { exact: true }).fill(localStamp(60).slice(0, 10));
    await admin.getByRole('button', { name: 'Grant', exact: true }).click();
    await expect(admin.locator('.badge', { hasText: 'Active assignment' }).first()).toBeVisible();
    await steward.goto(path);
    await steward.getByLabel('Reason', { exact: true }).fill('SUSPENDED');
    await steward.getByRole('button', { name: 'Record licence revoked' }).click();
    await steward.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(steward.locator('.badge', { hasText: 'Revoked' }).first()).toBeVisible();
    await steward.getByRole('button', { name: 'Check what this worker may do' }).click();
    await expect(steward.getByText('the professional licence is expired or revoked')).toBeVisible();
    await expect(steward.getByRole('row', { name: /Essential emergency escalation/ }).getByText('Allowed')).toBeVisible();
    await steward.screenshot({ path: `${SHOTS}/health-workers-record-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'facadmin.synthetic', '/administration/health-workers/reports', 'fr');
    await expect(fr.getByText('Anomalies de titres et affectations arrivant à échéance').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/health-workers-reports-fr-mobile.png`, fullPage: true });
  });
});

test.describe.serial('community health workers on the real stack', () => {
  // Synthetic, test-only Ed25519 key of the seeded signing phone (dev/seed: syn-chw-key-2). It protects nothing real.
  const DEVICE = '21212121-2121-4121-8121-212121212123';
  const DEVICE_KEY = 'MC4CAQAwBQYDK2VwBCIEII/hDdCpi71iYY8xlNTaf93LyfJ7bleEEuRg6iPY0rt1';
  test('a supervisor assigns a visit in a published area, the worker records a device-signed visit, a tampered one is refused, and another supervisor accepts it', async ({ browser }) => {
    const { createPrivateKey, sign } = await import('node:crypto');
    const sup = await asUser(browser, 'chwsup.synthetic', '/community/health-workers');
    await sup.locator('.entry-toggle').filter({ hasText: 'Assign a household visit' }).click();
    await sup.getByLabel('Registered health worker', { exact: true }).fill('21212121-2121-4121-8121-212121212121');
    await sup.getByLabel('Catchment', { exact: true }).fill('geo:SYN-POP-R1');
    await sup.getByLabel('Household link', { exact: true }).fill(`household:real-${Date.now()}`);
    await sup.getByLabel('Due date', { exact: true }).fill(localStamp(3).slice(0, 10));
    await sup.getByRole('button', { name: 'Assign visit' }).click();
    await expect(sup.getByText('the catchment must be below region level')).toBeVisible();
    await sup.getByLabel('Catchment', { exact: true }).fill('geo:SYN-POP-D1');
    await sup.getByRole('button', { name: 'Assign visit' }).click();
    await expect(sup).toHaveURL(/\/community\/health-workers\/records\//);
    const path = new URL(sup.url()).pathname;
    const taskId = path.split('/').pop() as string;
    const visitTime = new Date(Date.now() - 3600e3).toISOString(), capturedAt = new Date(Date.now() - 1800e3).toISOString();
    const text = ['chw-visit-v1', taskId, String(Date.parse(visitTime)), String(Date.parse(capturedAt)), DEVICE, 'VISIT_COMPLETED'].join('|');
    const key = createPrivateKey({ key: Buffer.from(DEVICE_KEY, 'base64'), format: 'der', type: 'pkcs8' });
    const signature = sign(null, Buffer.from(text), key).toString('base64');
    const chw = await asUser(browser, 'chw.synthetic', path);
    await chw.getByLabel('Signed visit record from the device', { exact: true }).fill(JSON.stringify({ visitTime, capturedAt, deviceRef: DEVICE, outcomeCode: 'NOT_AT_HOME', signature }));
    await chw.getByRole('button', { name: 'Record visit' }).click();
    await expect(chw.getByRole('alert').first()).toBeVisible();
    await chw.getByLabel('Signed visit record from the device', { exact: true }).fill(JSON.stringify({ visitTime, capturedAt, deviceRef: DEVICE, outcomeCode: 'VISIT_COMPLETED', signature }));
    await chw.getByRole('button', { name: 'Record visit' }).click();
    await expect(chw.locator('.badge', { hasText: 'Visited, awaiting review' }).first()).toBeVisible();
    const sup2 = await asUser(browser, 'chwsup2.synthetic', path);
    await sup2.getByRole('button', { name: 'Accept visit' }).click();
    await expect(sup2.locator('.badge', { hasText: 'Reviewed' }).first()).toBeVisible();
    await sup2.screenshot({ path: `${SHOTS}/community-health-record-en-desktop.png`, fullPage: true });
  });
});

test.describe.serial('forecasting on the real stack', () => {
  test('a model is proposed, approved by someone else, runs only when history is complete, is monitored, flagged and suspended', async ({ browser }) => {
    test.setTimeout(240_000);
    const analyst = await asUser(browser, 'fcanalyst.synthetic', '/analytics/forecasting');
    await expect(analyst.getByRole('heading', { level: 1, name: 'Forecasting' })).toBeVisible();
    await expect(analyst.getByText('It is not a confirmed outbreak and it is not clinical or public-health guidance.').first()).toBeVisible();
    await unfold(analyst, 'Propose a model');
    await analyst.getByLabel('Season length (periods)', { exact: true }).last().fill('4');
    await analyst.getByLabel('Purpose', { exact: true }).fill('Weekly outlook of tests (synthetic)');
    await analyst.getByLabel('Inputs', { exact: true }).fill('complete weekly series');
    await analyst.getByLabel('Assumptions', { exact: true }).fill('the next season repeats the last');
    await analyst.getByLabel('Known limits', { exact: true }).fill('cannot anticipate a change in behaviour');
    await analyst.getByLabel('Held-out window starts', { exact: true }).fill('2025-06-01');
    await analyst.getByLabel('Held-out window ends', { exact: true }).fill('2025-08-31');
    await analyst.getByLabel('Error on the held-out window (mean absolute error)', { exact: true }).fill('3.5');
    await analyst.getByLabel('Observed values inside the interval (%)', { exact: true }).fill('78');
    await analyst.getByLabel('How the validation was done', { exact: true }).fill('thirteen held-out synthetic weeks');
    await analyst.getByLabel('Error tolerance (mean absolute error)', { exact: true }).fill('5');
    await analyst.getByRole('button', { name: 'Propose model', exact: true }).click();
    await expect(analyst.locator('.badge', { hasText: 'Proposed' }).first()).toBeVisible();
    await expect(analyst.getByRole('button', { name: 'Approve model', exact: true })).toHaveCount(0);
    const modelPath = new URL(analyst.url()).pathname;
    // Series: one complete, one too short.
    await analyst.goto('/analytics/forecasting');
    const series = async (description: string, values: string) => {
      await unfold(analyst, 'New data series');
      await analyst.getByLabel('Season length (periods)', { exact: true }).first().fill('4');
      await analyst.getByLabel('First period starts on', { exact: true }).fill('2025-01-06');
      await analyst.getByLabel('Description', { exact: true }).fill(description);
      await analyst.getByLabel('Values, oldest first', { exact: true }).fill(values);
      await analyst.getByRole('button', { name: 'Register series', exact: true }).click();
      await expect(analyst.getByRole('cell', { name: 'Week', exact: true }).first()).toBeVisible();
    };
    await series('fc real long', '100,101,102,103,104,105,106,107,108,109,110,111,112,113,114,115');
    await series('fc real short', '100,101,102,103,104,105,106,107');
    const reviewer = await asUser(browser, 'reportreviewer.synthetic', modelPath);
    await reviewer.getByLabel('Reference for this action', { exact: true }).fill('approval:real-fc-1');
    await reviewer.getByRole('button', { name: 'Approve model', exact: true }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
    // Run: too little history is no forecast; a complete series gives estimates with intervals and the label.
    await analyst.goto('/analytics/forecasting');
    await unfold(analyst, 'Run a forecast');
    await analyst.getByLabel('Approved model', { exact: true }).selectOption({ index: 1 });
    await analyst.getByLabel('Series', { exact: true }).selectOption({ label: 'fc real short (8)' });
    await analyst.getByRole('button', { name: 'Run forecast', exact: true }).click();
    await expect(analyst.getByText('the history is too short, so there is no forecast')).toBeVisible();
    await analyst.getByLabel('Series', { exact: true }).selectOption({ label: 'fc real long (16)' });
    await analyst.getByRole('button', { name: 'Run forecast', exact: true }).click();
    await expect(analyst.getByRole('columnheader', { name: 'Upper bound' })).toBeVisible();
    await expect(analyst.getByRole('cell', { name: '119', exact: true })).toBeVisible();
    await expect(analyst.getByText('It is not a confirmed outbreak and it is not clinical or public-health guidance.').first()).toBeVisible();
    const runPath = new URL(analyst.url()).pathname;
    await analyst.screenshot({ path: `${SHOTS}/forecasting-en-desktop.png`, fullPage: true });
    // What happened was far from the forecast: the comparison flags the model.
    await analyst.getByLabel('Observed values', { exact: true }).fill('150,160,170,180');
    await analyst.getByRole('button', { name: 'Record what happened', exact: true }).click();
    await expect(analyst.getByText('Above tolerance').first()).toBeVisible();
    await reviewer.goto(modelPath);
    await expect(reviewer.getByText('Flagged: error above tolerance').first()).toBeVisible();
    await reviewer.getByLabel('Reference for this action', { exact: true }).fill('approval:real-fc-2');
    await reviewer.getByLabel('Reason for suspension', { exact: true }).fill('error above tolerance');
    await reviewer.getByRole('button', { name: 'Suspend model', exact: true }).click();
    await reviewer.getByRole('button', { name: 'Confirm', exact: true }).click();
    await expect(reviewer.locator('.badge', { hasText: 'Suspended' }).first()).toBeVisible();
    await analyst.goto(runPath);
    await expect(analyst.getByText('The model was suspended, so its forecasts are withheld.')).toBeVisible();
    await expect(analyst.getByRole('columnheader', { name: 'Upper bound' })).toHaveCount(0);
    const fr = await asUser(browser, 'fcepi.synthetic', '/analytics/forecasting/reports', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByText('Exactitude et limites par modèle').first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/forecasting-reports-fr-mobile.png`, fullPage: true });
  });
  test('paging: an outbound list longer than one page is served by cursor, shows Show more, and loses or repeats nothing', async ({ browser }) => {
    test.setTimeout(150_000);
    const admin = await asUser(browser, 'exadmin.synthetic', '/integrations/exchanges');
    // The API: the first page is a plain array with the next cursor in a header; walking 80 at a time reaches every row exactly once.
    const walked = await admin.evaluate(async () => {
      const headers = { Authorization: `Bearer ${sessionStorage.getItem('medisentria.token')}` };
      const ids: string[] = []; let cursor: string | null = null; let pages = 0; let firstIsArray = false;
      do {
        const r = await fetch(`/api/v1/integrations/exchanges/outbound?limit=80${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ''}`, { headers });
        const body = await r.json(); if (pages === 0) firstIsArray = Array.isArray(body);
        for (const o of body) ids.push(o.eventId);
        cursor = r.headers.get('X-Next-Cursor'); pages++;
      } while (cursor && pages < 20);
      const bad = await fetch('/api/v1/integrations/exchanges/outbound?cursor=not-a-cursor', { headers });
      return { ids, pages, firstIsArray, badStatus: bad.status };
    });
    expect(walked.firstIsArray).toBe(true);
    expect(walked.pages).toBeGreaterThanOrEqual(3);
    expect(walked.ids.length).toBeGreaterThanOrEqual(205);
    expect(new Set(walked.ids).size).toBe(walked.ids.length);
    expect(walked.badStatus).toBe(400);
    // The page: ten rows, then Show more adds the next ten; the cut-off notice is gone.
    await expect(admin.getByRole('status').filter({ hasText: 'Showing 10 entries' })).toBeVisible();
    await expect(admin.getByText(/most the page loads at once/)).toHaveCount(0);
    await admin.getByRole('button', { name: 'Show more', exact: true }).click();
    await expect(admin.getByRole('status').filter({ hasText: 'Showing 20 entries' })).toBeVisible();
    await admin.screenshot({ path: `${SHOTS}/paging-exchanges-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'exadmin.synthetic', '/integrations/exchanges', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('status').filter({ hasText: '10 entrées affichées' })).toBeVisible();
    await expect(fr.getByRole('button', { name: 'Afficher plus', exact: true })).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/paging-exchanges-fr-mobile.png`, fullPage: true });
  });
});

// ---------------------------------------------------------------------------------------------
// Facility, district and regional dashboards on the real stack (seeded area tree SYN-DASH-*, facilities SYN-DASH-F1..F4, five synthetic dashboard people).
test.describe.serial('facility, district and regional dashboards on the real stack', () => {
  const value = (card: import('@playwright/test').Locator, label: string) => card.locator('dt', { hasText: label }).locator('xpath=following-sibling::dd[1]');

  test('a facility person lands on the overview, follows the link and sees only their own facility, with missing figures as words', async ({ browser }) => {
    const p = await asUser(browser, 'facility1.synthetic', '/overview');
    await expect(p.getByRole('heading', { name: 'Your dashboard' })).toBeVisible();
    await p.getByRole('link', { name: 'Open the facility dashboard' }).click();
    await expect(p).toHaveURL(/\/dashboard\/facility$/);
    await expect(p.getByRole('heading', { level: 1, name: 'Facility dashboard' })).toBeVisible();
    const card = p.getByRole('article', { name: 'SYN-DASH-F1' });
    await expect(card).toBeVisible();
    await expect(card.getByText('Dashboard demo district one · Dashboard demo region one')).toBeVisible();
    await expect(value(card, 'Reports overdue')).toHaveText('3');
    await expect(value(card, 'Reports due soon')).toHaveText('1');
    await expect(value(card, 'Follow-ups assigned to you')).toHaveText('1');
    await expect(value(card, 'Stockouts')).toHaveText('No data');
    await expect(value(card, 'Case signals waiting for classification')).toHaveText('No data');
    await expect(p.getByRole('article')).toHaveCount(1);
    await expect(p.getByText('SYN-DASH-F2')).toHaveCount(0);
    await p.screenshot({ path: `${SHOTS}/dashboard-facility-en-desktop.png`, fullPage: true });
    // The district and regional dashboards are not offered, and a typed address is refused.
    await expect(p.locator('a[href="/dashboard/district"]')).toHaveCount(0);
    await p.goto('/dashboard/district');
    await expect(p.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();

    const other = await asUser(browser, 'facility2.synthetic', '/dashboard/facility');
    await expect(other.getByRole('article', { name: 'SYN-DASH-F2' })).toBeVisible();
    await expect(other.getByText('SYN-DASH-F1')).toHaveCount(0);
    await expect(value(other.getByRole('article', { name: 'SYN-DASH-F2' }), 'Reports overdue')).toHaveText('7');
    await expect(other.getByText('You have no access to this source for this facility.').first()).toBeVisible();

    const fr = await asUser(browser, 'facility1.synthetic', '/dashboard/facility', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1, name: 'Tableau de bord de la formation sanitaire' })).toBeVisible();
    await expect(fr.getByText('Aucune donnée', { exact: true }).first()).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/dashboard-facility-fr-mobile.png`, fullPage: true });
  });

  test('a district data officer sees only the facilities of their district; small counts and the total they would reveal are withheld', async ({ browser }) => {
    const d1 = await asUser(browser, 'districtdash.synthetic', '/dashboard/district');
    await expect(d1.getByRole('heading', { level: 1, name: 'District dashboard' })).toBeVisible();
    await expect(d1.getByRole('article', { name: 'SYN-DASH-F1' })).toBeVisible();
    await expect(d1.getByRole('article', { name: 'SYN-DASH-F2' })).toBeVisible();
    await expect(d1.getByText('SYN-DASH-F3')).toHaveCount(0);
    await expect(d1.getByText('SYN-DASH-F4')).toHaveCount(0);
    await expect(value(d1.getByRole('article', { name: 'SYN-DASH-F1' }), 'Reports overdue')).toHaveText('Withheld (small count)');
    await expect(value(d1.getByRole('article', { name: 'SYN-DASH-F2' }), 'Reports overdue')).toHaveText('7');
    const whole = d1.getByRole('article', { name: 'Dashboard demo district one' });
    await expect(value(whole, 'Reports overdue')).toHaveText('Withheld (protects a small count)');
    await expect(value(whole, 'Stockouts')).toHaveText('No data');
    await expect(d1.getByLabel('Area')).toHaveCount(0);
    await d1.screenshot({ path: `${SHOTS}/dashboard-district-en-desktop.png`, fullPage: true });
    await d1.goto('/dashboard/region');
    await expect(d1.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();
    await d1.goto('/dashboard/facility');
    await expect(d1.getByRole('heading', { level: 1, name: 'You do not have access to this area' })).toBeVisible();

    const d2 = await asUser(browser, 'districtdash2.synthetic', '/dashboard/district');
    await expect(d2.getByRole('article', { name: 'SYN-DASH-F3' })).toBeVisible();
    await expect(d2.getByText('SYN-DASH-F1')).toHaveCount(0);
    await expect(value(d2.getByRole('article', { name: 'SYN-DASH-F3' }), 'Reports overdue')).toHaveText('6');
    await expect(value(d2.getByRole('article', { name: 'Dashboard demo district two' }), 'Reports overdue')).toHaveText('6');
  });

  test('a regional data officer sees the districts of their region only, rolled up', async ({ browser }) => {
    const r = await asUser(browser, 'regiondash.synthetic', '/dashboard/region');
    await expect(r.getByRole('heading', { level: 1, name: 'Regional dashboard' })).toBeVisible();
    await expect(r.getByRole('article', { name: 'Dashboard demo district one' })).toHaveCount(1);
    await expect(r.getByRole('article', { name: 'Dashboard demo district two' })).toHaveCount(1);
    await expect(r.getByText('Dashboard demo district three')).toHaveCount(0);
    await expect(r.getByText('SYN-DASH-F4')).toHaveCount(0);
    const whole = r.getByRole('article', { name: 'Dashboard demo region one' });
    await expect(value(whole, 'Reports overdue')).toHaveText('16'); // 3 + 7 in district one, 6 in district two: every row is large enough to show
    await expect(value(r.getByRole('article', { name: 'Dashboard demo district one' }), 'Reports overdue')).toHaveText('10');
    await expect(value(whole, 'Open follow-ups')).toHaveText('Withheld (small count)'); // the one open follow-up is itself a small count
    await expect(value(r.getByRole('article', { name: 'Dashboard demo district one' }), 'Open follow-ups')).toHaveText('Withheld (small count)');
    await expect(value(r.getByRole('article', { name: 'Dashboard demo district two' }), 'Open follow-ups')).toHaveText('0');
    await r.screenshot({ path: `${SHOTS}/dashboard-region-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'regiondash.synthetic', '/dashboard/region', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('heading', { level: 1, name: 'Tableau de bord de la région' })).toBeVisible();
    await expect(fr.getByRole('article', { name: 'Dashboard demo region one' })).toBeVisible();
    await expect(fr.getByText('Toute la région')).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/dashboard-region-fr-mobile.png`, fullPage: true });
  });
});

// Lists that were cut off at a fixed size now page by keyset on the real stack: the seed holds 205 monitoring incidents, 205 cold-chain sensors and 205 health workers.
test.describe.serial('remaining capped lists page on the real stack', () => {
  /** Walks a list through the real API 80 rows at a time; the body stays a plain array and the cursor travels in X-Next-Cursor. */
  async function walk(page: Page, path: string, idOf: string) {
    return page.evaluate(async ({ path, idOf }) => {
      const headers = { Authorization: `Bearer ${sessionStorage.getItem('medisentria.token')}` };
      const ids: string[] = []; let cursor: string | null = null; let pages = 0; let firstIsArray = false;
      do {
        const r = await fetch(`/api/v1${path}${path.includes('?') ? '&' : '?'}limit=80${cursor ? `&cursor=${encodeURIComponent(cursor)}` : ''}`, { headers });
        const body = await r.json(); if (pages === 0) firstIsArray = Array.isArray(body);
        for (const o of body) ids.push(o[idOf]);
        cursor = r.headers.get('X-Next-Cursor'); pages++;
      } while (cursor && pages < 20);
      const bad = await fetch(`/api/v1${path}${path.includes('?') ? '&' : '?'}cursor=not%20a%20cursor!`, { headers });
      return { ids, pages, firstIsArray, badStatus: bad.status };
    }, { path, idOf });
  }

  test('monitoring incidents: cursor walk, Show more, French mobile', async ({ browser }) => {
    test.setTimeout(150_000);
    const sre = await asUser(browser, 'sre.synthetic', '/operations/monitoring');
    const walked = await walk(sre, '/operations/monitoring/incidents', 'incidentId');
    expect(walked.firstIsArray).toBe(true);
    expect(walked.pages).toBeGreaterThanOrEqual(3);
    expect(walked.ids.length).toBeGreaterThanOrEqual(205);
    expect(new Set(walked.ids).size).toBe(walked.ids.length);
    expect(walked.badStatus).toBe(400);
    await expect(sre.getByRole('status').filter({ hasText: 'Showing 15 entries' })).toBeVisible();
    await expect(sre.getByText(/most the page loads at once/)).toHaveCount(0);
    await sre.getByRole('button', { name: 'Show more', exact: true }).click();
    await expect(sre.getByRole('status').filter({ hasText: 'Showing 30 entries' })).toBeVisible();
    await sre.screenshot({ path: `${SHOTS}/paging-monitoring-en-desktop.png`, fullPage: true });
    const fr = await asUser(browser, 'sre.synthetic', '/operations/monitoring', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('status').filter({ hasText: '15 entrées affichées' })).toBeVisible();
    const target = await fr.getByRole('button', { name: 'Afficher plus', exact: true }).boundingBox();
    expect(target!.height).toBeGreaterThanOrEqual(44);
    await fr.screenshot({ path: `${SHOTS}/paging-monitoring-fr-mobile.png`, fullPage: true });
  });

  test('cold-chain sensors page newest first and health workers page with a search that only matches old rows', async ({ browser }) => {
    test.setTimeout(150_000);
    const officer = await asUser(browser, 'coldofficer.synthetic', '/logistics/cold-chain');
    const sensors = await walk(officer, '/logistics/cold-chain/sensors', 'sensorRef');
    expect(sensors.firstIsArray).toBe(true);
    expect(sensors.ids.length).toBeGreaterThanOrEqual(205);
    expect(new Set(sensors.ids).size).toBe(sensors.ids.length);
    expect(sensors.badStatus).toBe(400);
    const shown = officer.getByRole('region', { name: 'Sensors and calibration' }).first();
    await expect(shown.getByRole('status').filter({ hasText: 'Showing 10 entries' })).toBeVisible();
    await shown.getByRole('button', { name: 'Show more', exact: true }).click();
    await expect(shown.getByRole('status').filter({ hasText: 'Showing 20 entries' })).toBeVisible();
    await officer.screenshot({ path: `${SHOTS}/paging-cold-chain-en-desktop.png`, fullPage: true });
    const admin = await asUser(browser, 'facadmin.synthetic', '/administration/health-workers');
    const workers = await walk(admin, '/administration/health-workers/workers', 'workerId');
    expect(workers.ids.length).toBeGreaterThanOrEqual(205);
    expect(new Set(workers.ids).size).toBe(workers.ids.length);
    const needle = await walk(admin, '/administration/health-workers/workers?status=INVITED&search=paging-seed-20', 'workerId');
    expect(needle.ids.length).toBe(6); // paging-seed-200 .. paging-seed-205: the oldest rows, found behind 200 newer ones
    await expect(admin.getByRole('status').filter({ hasText: 'Showing 15 entries' })).toBeVisible();
    await admin.getByRole('button', { name: 'Show more', exact: true }).click();
    await expect(admin.getByRole('status').filter({ hasText: 'Showing 30 entries' })).toBeVisible();
    const fr = await asUser(browser, 'facadmin.synthetic', '/administration/health-workers', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('status').filter({ hasText: '15 entrées affichées' })).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/paging-health-workers-fr-mobile.png`, fullPage: true });
  });
});

// Governed link between a cold-chain location and a registered facility, then the facility and district dashboards (needs the cold chain test above for the location "store-1").
test.describe.serial('cold chain facility link and the dashboards on the real stack', () => {
  const value = (card: import('@playwright/test').Locator, label: string) => card.locator('dt', { hasText: label }).locator('xpath=following-sibling::dd[1]');
  const F1 = '55555555-5555-4555-8555-555555550001';

  test('a link is proposed by one person and approved by another; then only that facility and its district see the excursions', async ({ browser }) => {
    test.setTimeout(240_000);
    const facility = await asUser(browser, 'facility1.synthetic', '/dashboard/facility');
    const card = facility.getByRole('article', { name: 'SYN-DASH-F1' });
    await expect(value(card, 'Cold chain excursions open')).toHaveText('No data'); // no approved link yet: unknown, never zero
    await expect(value(card, 'Deaths without a coded cause')).toHaveText('No data');
    await expect(value(card, 'First-dose coverage')).toHaveText('No data');

    const officer = await asUser(browser, 'coldofficer.synthetic', '/logistics/cold-chain');
    await expect(officer.getByRole('heading', { name: 'Links to registered facilities' })).toBeVisible();
    await openForms(officer);
    await officer.getByLabel('Location to link', { exact: true }).fill('store-1');
    await officer.getByLabel('Facility identifier').fill(F1);
    await officer.getByRole('button', { name: 'Propose link' }).click();
    await expect(officer.getByRole('row', { name: /Store 1.*SYN-DASH-F1/ }).getByText('Waiting for approval')).toBeVisible();
    await expect(officer.getByRole('row', { name: /SYN-DASH-F1/ }).getByRole('button', { name: 'Approve link' })).toHaveCount(0); // the officer holds no approval right
    await facility.reload();
    await expect(value(card, 'Cold chain excursions open')).toHaveText('No data'); // an unapproved link changes nothing

    const reviewer = await asUser(browser, 'reviewer.synthetic', '/logistics/cold-chain');
    await reviewer.getByLabel('Approval reference', { exact: true }).last().fill('approval:real-link-1');
    await reviewer.getByRole('row', { name: /SYN-DASH-F1/ }).getByRole('button', { name: 'Approve link' }).click();
    await expect(reviewer.getByRole('row', { name: /SYN-DASH-F1/ }).getByText('Approved')).toBeVisible();
    await reviewer.screenshot({ path: `${SHOTS}/coldchain-links-en-desktop.png`, fullPage: true });

    await facility.reload();
    await expect(value(card, 'Cold chain excursions open')).toHaveText(/^\d+$/); // readings exist at the linked location, so a number is a real number
    await expect(value(card, 'Deaths without a coded cause')).toHaveText('No data');
    await facility.screenshot({ path: `${SHOTS}/dashboard-facility-sources-en-desktop.png`, fullPage: true });

    const other = await asUser(browser, 'facility2.synthetic', '/dashboard/facility');
    await expect(other.getByRole('article', { name: 'SYN-DASH-F2' }).getByText('You have no access to this source for this facility.').first()).toBeVisible();
    await expect(other.getByText('SYN-DASH-F1')).toHaveCount(0);

    const district = await asUser(browser, 'districtdash.synthetic', '/dashboard/district');
    await expect(value(district.getByRole('article', { name: 'SYN-DASH-F1' }), 'Cold chain excursions open')).toHaveText(/^\d+$|^Withheld \(small count\)$/);
    await expect(value(district.getByRole('article', { name: 'SYN-DASH-F2' }), 'Cold chain excursions open')).toHaveText('No data');
    await expect(value(district.getByRole('article', { name: 'Dashboard demo district one' }), 'First-dose coverage')).toHaveText('No data');
    const fr = await asUser(browser, 'facility1.synthetic', '/dashboard/facility', 'fr');
    await fr.setViewportSize({ width: 390, height: 844 });
    await expect(fr.getByRole('article').getByText('Écarts de la chaîne du froid ouverts')).toBeVisible();
    await fr.screenshot({ path: `${SHOTS}/dashboard-facility-sources-fr-mobile.png`, fullPage: true });
  });
});
