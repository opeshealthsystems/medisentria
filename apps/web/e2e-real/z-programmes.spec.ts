import { unfold } from '../e2e/unfold';
import { expect, test, type Page } from '@playwright/test';
import { RECORD, RUN, asUser, closeAll, confirmedEpisode, day, field, fill, localStamp, opensCleanly, openForms, packInForce, path, press, unfold } from './journey';

// Programme and logistics screens the earlier journeys never opened. Definitions, cases and records are all created through the UI.
const upper = RUN.toUpperCase();
test.describe.configure({ timeout: 150_000 });
test.afterEach(async ({ browser }, info) => { await closeAll(browser, info.status !== info.expectedStatus); });
const verifyFirst = async (page: Page, button: string) => { await page.getByRole('button', { name: button, exact: true }).first().click(); };

test('child health: an officer registers a child and records a measurement, a clinician verifies it', async ({ browser }) => {
  const officer = await asUser(browser, 'chofficer.synthetic', '/programmes/child-health');
  await unfold(officer, 'Register a child');
  const register = officer.getByRole('region', { name: 'Register a child' });
  await register.getByLabel('Family name', { exact: true }).fill(`Journey${upper}`);
  await register.getByLabel('Given name', { exact: true }).fill('Ada');
  await register.getByLabel('Date of birth', { exact: true }).fill(day(-500));
  await register.getByLabel('Area code', { exact: true }).fill('SYN-POP-D1');
  await register.locator('form').getByRole('button', { name: 'Register a child' }).click();
  await expect(officer).toHaveURL(RECORD);
  await fill(officer, { Value: '130', 'Measurement method': 'TAPE', 'Source evidence reference': `card:${RUN}`, 'Measured on': day(-1) });
  await press(officer, 'Record measurement');
  await expect(officer.getByRole('cell', { name: `card:${RUN}` })).toBeVisible();
  const clinician = await asUser(browser, 'chclinician.synthetic', path(officer));
  await verifyFirst(clinician, 'Verify');
  await expect(clinician.locator('.badge', { hasText: 'Verified' }).first()).toBeVisible();
  await opensCleanly(officer, '/programmes/child-health/reports');
});

test('maternal health: a midwife registers a mother and proposes an episode, an officer approves it, a service is verified', async ({ browser }) => {
  test.setTimeout(240_000);
  await packInForce(browser, 'maternal', 'O80');
  const midwife = await asUser(browser, 'midwife.synthetic', '/programmes/maternal-health');
  await unfold(midwife, 'Register a mother');
  const register = midwife.getByRole('region', { name: 'Register a mother' });
  await register.getByLabel('Family name', { exact: true }).fill(`Mother${upper}`);
  await register.getByLabel('Given name', { exact: true }).fill('Bea');
  await register.getByLabel('Date of birth', { exact: true }).fill('1998-03-04');
  await register.locator('form').getByRole('button', { name: 'Register a mother' }).click();
  await expect(midwife.getByText(/Person reference:/)).toBeVisible();
  await unfold(midwife, 'Propose a care episode');
  await field(midwife, 'Episode reference').fill(`mat:${RUN}`);
  await press(midwife, 'Propose a care episode');
  await expect(midwife).toHaveURL(RECORD);
  const officer = await asUser(browser, 'maternal.synthetic', path(midwife));
  await press(officer, 'Approve episode');
  await expect(officer.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
  await midwife.reload();
  await fill(midwife, { 'Visit reference': `visit:${RUN}`, 'Date and time': localStamp(-0.1) });
  await press(midwife, 'Record service');
  await expect(midwife.getByRole('cell', { name: `visit:${RUN}` })).toBeVisible();
  await officer.reload();
  await verifyFirst(officer, 'Verify');
  await expect(officer.locator('.badge', { hasText: 'Verified' }).first()).toBeVisible();
  await opensCleanly(officer, '/programmes/maternal-health/reports');
});

test('noncommunicable diseases: a confirmed case gets a care plan and a verified visit', async ({ browser }) => {
  test.setTimeout(240_000);
  await packInForce(browser, 'ncd', 'E11');
  await confirmedEpisode(browser, 'E11', `link:ncd-${RUN}`);
  const clinician = await asUser(browser, 'ncdclinician.synthetic', '/programmes/noncommunicable-diseases');
  await unfold(clinician, 'Link care plan and enrol');
  const pick = field(clinician, 'Confirmed episode identifier');
  await pick.selectOption((await pick.locator('option', { hasText: `ncd-${RUN}` }).getAttribute('value'))!);
  await fill(clinician, { 'Enrolment reference': `ncd:${RUN}`, 'Care plan reference': 'careplan:journey' });
  await press(clinician, 'Link care plan and enrol');
  await expect(clinician).toHaveURL(RECORD);
  const nurse = await asUser(browser, 'ncdofficer.synthetic', path(clinician));
  await fill(nurse, { 'Source evidence reference': `bp:${RUN}`, Date: localStamp(-0.01) });
  await press(nurse, 'Record entry');
  await expect(nurse.getByRole('cell', { name: `bp:${RUN}` })).toBeVisible();
  await clinician.reload();
  await verifyFirst(clinician, 'Verify');
  await expect(clinician.locator('.badge', { hasText: 'Verified' }).first()).toBeVisible();
  await opensCleanly(clinician, '/programmes/noncommunicable-diseases/reports');
});

for (const p of [
  { name: 'tuberculosis', code: 'A15', officer: 'tbofficer.synthetic', clinician: 'tbclinician.synthetic', url: '/programmes/tuberculosis', enrol: 'Link a confirmed episode', facility: true },
  { name: 'hiv', code: 'B20', officer: 'hivofficer.synthetic', clinician: 'hivclinician.synthetic', url: '/programmes/hiv', enrol: 'Enrol a confirmed episode', facility: false },
]) {
  test(`${p.name}: a confirmed case is enrolled and a milestone is verified by a clinician`, async ({ browser }) => {
    test.setTimeout(240_000);
    await packInForce(browser, p.name, p.code);
    await confirmedEpisode(browser, p.code, `link:${p.name}-${RUN}`);
    const officer = await asUser(browser, p.officer, p.url);
    await unfold(officer, p.enrol);
    const pick = field(officer, 'Confirmed episode');
    await pick.selectOption((await pick.locator('option', { hasText: `${p.name}-${RUN}` }).getAttribute('value'))!);
    await field(officer, 'Enrolment reference').fill(`${p.name}:${RUN}`);
    if (p.facility) await field(officer, 'Facility holding the record').fill('facility:journey');
    await press(officer, p.enrol);
    await expect(officer).toHaveURL(RECORD);
    await fill(officer, { 'Source evidence reference': `ev:${p.name}-${RUN}`, Date: localStamp(-0.01) });
    await press(officer, 'Record milestone');
    await expect(officer.getByRole('cell', { name: `ev:${p.name}-${RUN}` })).toBeVisible();
    const clinician = await asUser(browser, p.clinician, path(officer));
    await verifyFirst(clinician, 'Verify');
    await expect(clinician.locator('.badge', { hasText: 'Verified' }).first()).toBeVisible();
    await opensCleanly(officer, `${p.url}/reports`);
  });
}

test('neglected tropical diseases: a package is activated, a cohort registered and an event verified by another officer', async ({ browser }) => {
  test.setTimeout(240_000);
  await packInForce(browser, 'ntd-schisto', 'B65');
  const officer = await asUser(browser, 'ntdofficer.synthetic', '/programmes/neglected-tropical-diseases');
  await unfold(officer, 'Activate condition package');
  const pick = field(officer, 'Active condition package');
  await pick.selectOption((await pick.locator('option', { hasText: 'ntd-schisto' }).first().getAttribute('value'))!);
  await field(officer, 'Indicator version').fill('journey-v1');
  await press(officer, 'Activate condition package');
  await expect(officer).toHaveURL(RECORD);
  await fill(officer, { 'Cohort reference': `cohort:${RUN}`, 'Area code': 'SYN-POP-D1', 'Age band': 'all', 'Population reference year': '2025' });
  await press(officer, 'Register cohort');
  const cohort = field(officer, 'Cohort').last();
  await cohort.selectOption((await cohort.locator('option', { hasText: `cohort:${RUN}` }).getAttribute('value'))!);
  await fill(officer, { 'Number of people': '40', 'Evidence reference': `mda:${RUN}`, Date: day(-1) });
  await press(officer, 'Record event');
  await expect(officer.getByRole('cell', { name: `mda:${RUN}` })).toBeVisible();
  const verifier = await asUser(browser, 'ntdofficer2.synthetic', path(officer));
  await field(verifier, 'Review reason').fill('SOURCE_CHECKED');
  await verifyFirst(verifier, 'Verify');
  await expect(verifier.locator('.badge', { hasText: 'Verified' }).first()).toBeVisible();
  await opensCleanly(officer, '/programmes/neglected-tropical-diseases/reports');
});

test('prevention campaigns: planned, approved by a second manager against an approved population, then allocated to a facility', async ({ browser }) => {
  test.setTimeout(180_000);
  const year = '2024';
  const steward = await asUser(browser, 'popsteward.synthetic', '/analytics/population');
  await unfold(steward, 'Propose a population version');
  await steward.getByLabel('Reference year', { exact: true }).last().fill(year);
  await fill(steward, { Source: `census:journey-${RUN}`, Method: 'cohort component (synthetic)', Estimates: 'SYN-POP-D2,all,all,8000,7900,8100' });
  await press(steward, 'Save proposal');
  await expect(steward).toHaveURL(RECORD);
  const approvePop = await asUser(browser, 'reportreviewer.synthetic', path(steward));
  await field(approvePop, 'Reference for this action').fill(`approval:pop-${RUN}`);
  await press(approvePop, 'Approve');
  await expect(approvePop.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();

  const planner = await asUser(browser, 'pcmanager.synthetic', '/programmes/prevention-campaigns');
  await unfold(planner, 'Plan a prevention campaign');
  await fill(planner, { 'Campaign reference': `PC-${upper}`, Name: 'Journey campaign', Intervention: 'MDA', Round: 'R1', 'Area code': 'SYN-POP-D2', 'Population year': year, 'Starts on': day(0), 'Ends on': day(10) });
  await press(planner, 'Plan campaign');
  await expect(planner).toHaveURL(RECORD);
  const approver = await asUser(browser, 'pcmanager2.synthetic', path(planner));
  await field(approver, 'Approval reference').fill(`approval:pc-${RUN}`);
  await press(approver, 'Approve target and intervention');
  await expect(approver.locator('.badge', { hasText: 'Approved' }).first()).toBeVisible();
  // The facility's own reference, read from the register.
  const registry = await asUser(browser, 'steward.synthetic', '/facilities');
  await registry.getByRole('row', { name: /SYN-REAL-01/ }).first().getByRole('link').click();
  await expect(registry).toHaveURL(RECORD);
  const facility = path(registry).split('/').pop();
  await planner.reload();
  await fill(planner, { Site: `facility:${facility}`, Lot: `LOT-${upper}`, Supervisor: 'chwsupervisor.synthetic', Quantity: '100' });
  await press(planner, 'Allocate');
  await expect(planner.getByRole('cell', { name: `LOT-${upper}` }).first()).toBeVisible();
  await opensCleanly(planner, '/programmes/prevention-campaigns/reports');
});

test('commodities: a stock snapshot is recorded and a unit conversion is approved by a different person', async ({ browser }) => {
  const officer = await asUser(browser, 'logofficer.synthetic', '/logistics/commodities');
  await openForms(officer);
  const receive = officer.getByRole('region', { name: 'Receive a stock snapshot' }).first();
  for (const [label, value] of Object.entries({ 'Product code': `ACT-${upper}`, Lot: `LOT-${upper}`, 'Location': 'facility:journey', 'Quantity as reported': '12', 'Unit as reported': 'BOX', 'Observed at': localStamp(-0.1), 'Source version': '1' })) await receive.getByLabel(label, { exact: true }).fill(value);
  await receive.getByRole('button', { name: 'Record snapshot' }).click();
  await expect(officer.getByRole('row', { name: new RegExp(`ACT-${upper}`) }).first()).toBeVisible();
  const conversions = officer.getByRole('region', { name: 'Approved unit conversions' });
  const proposal = officer.getByRole('region', { name: 'New unit conversion' });
  for (const [label, value] of Object.entries({ 'Product code': `ACT-${upper}`, 'Reported unit': 'BOX', 'Base unit': 'TABLET', 'Base units per reported unit': '30' })) await proposal.getByLabel(label, { exact: true }).fill(value);
  await proposal.getByRole('button', { name: 'Propose conversion' }).click();
  await expect(conversions.getByRole('row', { name: new RegExp(`ACT-${upper}`) })).toBeVisible();
  const pharmacist = await asUser(browser, 'pharmacist.synthetic', '/logistics/commodities');
  await field(pharmacist, 'Approval reference').fill(`approval:conv-${RUN}`);
  await pharmacist.getByRole('row', { name: new RegExp(`ACT-${upper}.*BOX`) }).getByRole('button', { name: 'Approve' }).click();
  await expect(pharmacist.getByRole('region', { name: 'Approved unit conversions' }).getByRole('row', { name: new RegExp(`ACT-${upper}`) }).getByText('Approved')).toBeVisible();
  await pharmacist.getByRole('row', { name: new RegExp(`ACT-${upper}`) }).first().getByRole('link').first().click();
  await expect(pharmacist).toHaveURL(RECORD);
  await opensCleanly(officer, '/logistics/commodities/reports');
});
