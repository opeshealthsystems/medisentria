import { expect, test } from '@playwright/test';
import { RECORD, RUN, asUser, closeAll, day, failures, field, fill, localStamp, opensCleanly, path, press, unfold } from './journey';

// Surveillance registers the earlier journeys never opened. Code set releases for SNOMED and ATC are published by z-administration.
const upper = RUN.toUpperCase();
test.describe.configure({ timeout: 150_000 });
test.afterEach(async ({ browser }, info) => { await closeAll(browser, info.status !== info.expectedStatus); });

test('surveillance overview: an episode with no evidence history opens without any failed call', async ({ browser }) => {
  const district = await asUser(browser, 'district.synthetic', '/surveillance/overview');
  await expect(district.getByRole('heading', { level: 1, name: 'Surveillance overview' })).toBeVisible();
  await district.getByRole('row', { name: /link:seed-outbreak-1/ }).getByRole('link', { name: 'Open' }).click();
  await expect(district).toHaveURL(RECORD);
  await expect(district.getByText('No recorded evidence is held for this episode at your facility.')).toBeVisible();
  await district.waitForLoadState('networkidle');
  expect(failures.get(district)).toEqual([]);
  await opensCleanly(district, '/surveillance/overview/reports');
});

test('mortality and civil registration: a death is recorded and certified, then notified to the civil registry', async ({ browser }) => {
  test.setTimeout(180_000);
  const officer = await asUser(browser, 'mortofficer.synthetic', '/surveillance/mortality');
  await unfold(officer, 'Record verified outcome evidence');
  await fill(officer, { 'Record reference': `M-${upper}`, 'Disease episode ID': '44444444-4444-4444-8444-444444444444', 'Time of event': localStamp(-1), 'Evidence reference': `death:${RUN}`, 'Source version': '1' });
  await field(officer, 'Outcome').selectOption('DIED');
  await press(officer, 'Record outcome');
  await expect(officer).toHaveURL(RECORD);
  const recordId = path(officer).split('/').pop()!;
  const certifier = await asUser(browser, 'certifier.synthetic', path(officer));
  await field(certifier, 'Certifier credential reference').fill('credential:synthetic');
  await field(certifier, 'Part I line 1').fill('Cholera (synthetic)');
  await press(certifier, 'Certify cause of death');
  await expect(certifier.getByText('Awaiting coding').first()).toBeVisible();
  await opensCleanly(officer, '/surveillance/mortality/reports');

  const civil = await asUser(browser, 'civilofficer.synthetic', '/integrations/civil-registration');
  await fill(civil, { 'Notice reference': `CV-${upper}`, 'Date of event': day(-1), 'Person link': 'link:seed-laboratory', 'Evidence reference': `death:${RUN}`, 'Designated civil registry': 'mock:registry' });
  await field(civil, 'Kind of event').selectOption('DEATH');
  await field(civil, 'Death record ID').fill(recordId);
  await press(civil, 'Prepare notice');
  await expect(civil).toHaveURL(RECORD);
  const steward = await asUser(browser, 'civilsteward.synthetic', path(civil));
  await field(steward, 'Issuer reference').fill('issuer:synthetic');
  await press(steward, 'Validate notice');
  await expect(steward.getByText('Validated').first()).toBeVisible();
  await civil.reload();
  await press(civil, 'Send notice');
  await expect(civil.getByRole('button', { name: 'Record receipt' })).toBeVisible();
  await field(civil, 'Registration reference').fill(`reg:${RUN}`);
  await press(civil, 'Record receipt');
  await expect(civil.getByText('Registered').first()).toBeVisible();
  await opensCleanly(civil, '/integrations/civil-registration/reports');
});

test('One Health: a signal is captured, validated by another officer and referred', async ({ browser }) => {
  const officer = await asUser(browser, 'ohofficer.synthetic', '/surveillance/one-health');
  await unfold(officer, 'Capture a signal');
  const capture = officer.getByRole('region', { name: 'Capture a signal' });
  for (const [label, value] of Object.entries({ 'Signal reference': `OH-${upper}`, 'Source reference': 'source:vet-post', 'Signal type': 'ANIMAL_DIEOFF', 'Area code': 'SYN-POP-D1', 'Observed at': localStamp(-0.2), 'Evidence reference': `oh:${RUN}` })) await capture.getByLabel(label, { exact: true }).fill(value);
  await capture.getByRole('button', { name: 'Capture signal' }).click();
  await expect(officer).toHaveURL(RECORD);
  const validator = await asUser(browser, 'ohofficer2.synthetic', path(officer));
  await field(validator, 'Reason code').fill('SOURCE_CHECKED');
  await press(validator, 'Record validation');
  await expect(validator.getByText('Validated').first()).toBeVisible();
  await field(validator, 'Authority reference').fill(`auth:${RUN}`);
  await press(validator, 'Refer to authority');
  await expect(validator.getByRole('cell', { name: `auth:${RUN}` })).toBeVisible();
  await opensCleanly(officer, '/surveillance/one-health/reports');
});

test('antimicrobial resistance: a verified laboratory result becomes a susceptibility record validated by someone else', async ({ browser }) => {
  test.setTimeout(180_000);
  const specimen = `spec:amr-${RUN}`;
  const lab = await asUser(browser, 'officer.synthetic', '/surveillance/laboratory');
  await unfold(lab, 'Receive a result');
  await fill(lab, { 'Specimen reference': specimen, 'Test code': `CULT-${upper}`, 'Method code': 'CULTURE', 'Result value': 'growth', 'Source version': '1' });
  await field(lab, 'Interpretation').selectOption({ label: 'Positive' });
  await field(lab, 'Result type').selectOption({ label: 'Final' });
  await press(lab, 'Receive result');
  await lab.waitForURL(/\/surveillance\/laboratory\/records\//);
  const resultId = path(lab).split('/').pop()!;
  const verifier = await asUser(browser, 'labverifier.synthetic', path(lab));
  await press(verifier, 'Verify result');
  await expect(verifier.getByText('Verified', { exact: true }).first()).toBeVisible();
  await verifier.goto('/surveillance/antimicrobial-resistance');
  await unfold(verifier, 'Record a susceptibility result');
  await fill(verifier, { 'Verified laboratory result': resultId, 'Isolate reference': `iso:${RUN}`, Organism: '3092008', Antimicrobial: 'J01CA04', 'Collected on': day(-2) });
  await field(verifier, 'Test method').selectOption('DISK_DIFFUSION');
  await field(verifier, 'Breakpoint version').fill('breakpoints:synthetic-1');
  await press(verifier, 'Record result');
  await expect(verifier).toHaveURL(RECORD);
  const officer = await asUser(browser, 'amrofficer.synthetic', path(verifier));
  await press(officer, 'Validate');
  await press(officer, 'Confirm');
  await expect(officer.getByText('Validated').first()).toBeVisible();
  await opensCleanly(officer, '/surveillance/antimicrobial-resistance/reports');
});
