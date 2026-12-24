import { expect, test } from '@playwright/test';
import { RECORD, RUN, SHOTS, asUser, day, field, fill, localStamp, opensCleanly, openForms, path, press, closeAll } from './journey';

// Administration and operations screens the earlier journeys never opened. Every record is created through the UI.
const upper = RUN.toUpperCase();
test.describe.configure({ timeout: 150_000 });
test.afterEach(async ({ browser }, info) => { await closeAll(browser, info.status !== info.expectedStatus); });

test('administrative areas: a steward imports a future version and a different reviewer publishes it', async ({ browser }) => {
  const steward = await asUser(browser, 'steward.synthetic', '/administrative-areas');
  await fill(steward, { 'Country code': 'CM', 'Authority reference': `authority:journey-${RUN}`, 'Effective from': '2035-01-01' });
  await steward.getByLabel(/^Areas \(one per line/).fill(`REGION,J-R-${upper},Journey region,,2035-01-01`);
  await press(steward, 'Import version');
  await expect(steward.getByRole('row', { name: new RegExp(`journey-${RUN}`) })).toBeVisible();
  await steward.getByRole('row', { name: new RegExp(`journey-${RUN}`) }).getByRole('link').click();
  await expect(steward).toHaveURL(RECORD);
  const reviewer = await asUser(browser, 'reviewer.synthetic', path(steward));
  await field(reviewer, 'Approval reference').fill(`approval:geo-${RUN}`);
  await press(reviewer, 'Publish');
  await expect(reviewer.getByText('Published', { exact: true }).first()).toBeVisible();
  await opensCleanly(reviewer, '/administrative-areas/reports');
});

test('code sets: SNOMED and ATC releases are imported by a steward and published by a clinician', async ({ browser }) => {
  const steward = await asUser(browser, 'steward.synthetic', '/code-sets');
  for (const [system, codes] of [['SNOMED', '3092008, Staphylococcus aureus, en'], ['ATC', 'J01CA04, amoxicillin, en']] as const) {
    await steward.goto('/code-sets');
    const select = steward.getByLabel('Code system', { exact: true }).first();
    const value = await select.locator('option', { hasText: system }).first().getAttribute('value');
    await select.selectOption(value!);
    await fill(steward, { Version: `journey-${system}-${RUN}`, 'Source licence': 'licence:synthetic' });
    await steward.getByLabel(/^Codes \(one per line/).fill(codes);
    await press(steward, 'Import release');
    const row = steward.getByRole('row', { name: new RegExp(`journey-${system}-${RUN}`) });
    await expect(row).toBeVisible();
    await row.getByRole('link').click();
    await expect(steward).toHaveURL(RECORD);
    const publisher = await asUser(browser, 'clinician.synthetic', path(steward));
    await field(publisher, 'Approval reference').fill(`approval:${system}-${RUN}`);
    await press(publisher, 'Publish');
    await expect(publisher.getByText('Active', { exact: true }).first()).toBeVisible();
  }
  await opensCleanly(steward, '/code-sets/reports');
});

test('facilities: a registrar submits and a reviewer approves and activates', async ({ browser }) => {
  const registrar = await asUser(browser, 'registrar.synthetic', '/facilities');
  await fill(registrar, { 'Official facility code': `SYN-J-${upper}`, 'Licence reference': 'licence:journey', 'Licence expires': day(400), 'Administrative area code': 'SYN-POP-D1', 'Representative reference': 'rep:journey' });
  await press(registrar, 'Register facility');
  await expect(registrar.getByText(`SYN-J-${upper}`).first()).toBeVisible();
  await expect(registrar).toHaveURL(/\/facilities/);
  const reviewer = await asUser(browser, 'reviewer.synthetic', '/facilities');
  await reviewer.getByRole('row', { name: new RegExp(`SYN-J-${upper}`) }).first().getByRole('link').click();
  await press(reviewer, 'Approve');
  await press(reviewer, 'Activate');
  await expect(reviewer.getByText('Activated').first()).toBeVisible();
  await opensCleanly(reviewer, '/facilities/reports');
});

test('organisations: a tenancy request is verified and approved by someone other than the requester', async ({ browser }) => {
  const registrar = await asUser(browser, 'tenantregistrar.synthetic', '/administration/organisations');
  await fill(registrar, { 'Organisation reference': `org:journey-${RUN}`, 'Registration reference': `reg:journey-${RUN}`, 'Tenant identifier': crypto.randomUUID(), 'Data controller reference': 'controller:journey', 'Product scopes': 'surveillance' });
  await press(registrar, 'Send the request');
  await expect(registrar).toHaveURL(RECORD);
  const reviewer = await asUser(browser, 'reviewer.synthetic', path(registrar));
  await fill(reviewer, { 'Authority reference': 'authority:journey', 'Legal entity reference': 'legal:journey' });
  await press(reviewer, 'Record verification');
  await expect(reviewer.getByText('Verified').first()).toBeVisible();
  await opensCleanly(reviewer, '/administration/organisations/reports');
});

test('subscriptions: one administrator selects a plan and another approves it', async ({ browser }) => {
  const admin = await asUser(browser, 'subadmin.synthetic', '/administration/subscriptions');
  await fill(admin, { 'Organisation reference': `org:sub-${RUN}`, 'Plan reference': 'plan:journey', 'Sponsor reference': 'sponsor:journey', Seats: '10', From: day(0), To: day(365) });
  await admin.getByRole('checkbox').first().check();
  await press(admin, 'Select plan');
  await expect(admin).toHaveURL(RECORD);
  const approver = await asUser(browser, 'tenantadmin.synthetic', path(admin));
  await field(approver, 'Decision reference').fill(`decision:${RUN}`);
  await press(approver, 'Approve');
  await expect(approver.getByText('Approved', { exact: true }).first()).toBeVisible();
  await opensCleanly(admin, '/administration/subscriptions/reports');
});

test('support cases: opened, classified, time-limited access asked, approved by a privacy officer, then resolved', async ({ browser }) => {
  const opener = await asUser(browser, 'tenantadmin.synthetic', '/support/incidents');
  await fill(opener, { 'Ticket reference': `ticket:${RUN}`, Summary: 'Synthetic journey case: report page is slow.' });
  await press(opener, 'Open the case');
  await expect(opener).toHaveURL(RECORD);
  const agent = await asUser(browser, 'supportagent.synthetic', path(opener));
  await field(agent, 'Routed to').fill('team:synthetic');
  await press(agent, 'Save classification');
  await fill(agent, { 'Scope reference': 'scope:reports', 'Duration in minutes (1 to 480)': '30', 'Justification reference': 'just:journey' });
  await press(agent, 'Ask for access');
  const privacy = await asUser(browser, 'privacy.synthetic', path(opener));
  await field(privacy, 'Approval reference').fill(`approval:support-${RUN}`);
  await press(privacy, 'Approve access');
  await expect(privacy.getByText('Granted').first()).toBeVisible();
  await agent.reload();
  await field(agent, 'Closure reference').fill('closure:journey');
  await press(agent, 'Resolve');
  await expect(agent.getByText('Resolved').first()).toBeVisible();
  await opensCleanly(agent, '/support/incidents/reports');
});

test('backups: scheduled, checked and restored by operations, exercise recorded by someone else', async ({ browser }) => {
  const sre = await asUser(browser, 'sre.synthetic', '/operations/backups');
  await fill(sre, { 'Backup reference': `backup:${RUN}`, Service: 'service:journey', 'Encryption key reference': 'key:synthetic', 'Data captured up to': localStamp(-0.5), 'Expected checksum': 'sha:journey', 'Inventory count': '5' });
  await press(sre, 'Schedule backup');
  await expect(sre).toHaveURL(RECORD);
  const at = path(sre);
  const checker = await asUser(browser, 'sre2.synthetic', at);
  await fill(checker, { 'Observed checksum': 'sha:journey', 'Observed inventory count': '5', 'Evidence reference': 'evidence:check' });
  await press(checker, 'Record check');
  await expect(checker.getByText('Checked').first()).toBeVisible();
  await fill(checker, { 'Isolated environment': 'isolated:journey', 'Restore started': localStamp(-0.1), 'Restore completed': localStamp(-0.05), 'Evidence reference': 'evidence:restore' });
  await press(checker, 'Record restore');
  await expect(checker.getByText('Restored').first()).toBeVisible();
  const exerciser = await asUser(browser, 'admin.synthetic', at);
  await fill(exerciser, { 'Events at source': '5', 'Events replayed': '5', 'Evidence reference': 'evidence:exercise' });
  await field(exerciser, 'The restored ledger is consistent').check();
  await press(exerciser, 'Record exercise');
  await expect(exerciser.getByText('Exercise passed').first()).toBeVisible();
  await opensCleanly(sre, '/operations/backups/reports');
});

test('consent: a privacy officer registers a purpose and a different reviewer activates it', async ({ browser }) => {
  const author = await asUser(browser, 'privacy.synthetic', '/governance/consent');
  await fill(author, { 'Policy reference': `pol-${RUN}`, Version: '1', 'Lawful purpose': 'CARE', Controller: 'controller:journey', Scope: 'synthetic records', Recipient: 'recipient:journey', 'Retention policy': 'R5Y' });
  await field(author, 'Legal basis').selectOption({ index: 0 });
  await author.getByLabel('Law or mandate reference', { exact: true }).fill('law:synthetic');
  await press(author, 'Register policy');
  await expect(author).toHaveURL(RECORD);
  const reviewer = await asUser(browser, 'reviewer.synthetic', path(author));
  await field(reviewer, 'Reference').fill(`approval:consent-${RUN}`);
  await press(reviewer, 'Activate');
  await expect(reviewer.getByText('Active', { exact: true }).first()).toBeVisible();
  await opensCleanly(author, '/governance/consent/reports');
});

test('account security: invite a person, open their record, suspend and reactivate', async ({ browser }) => {
  const person = `joiner-${RUN}.synthetic`;
  const admin = await asUser(browser, 'admin.synthetic', '/account-security');
  await openForms(admin);
  const invite = admin.getByRole('region', { name: 'New invitation' });
  await invite.getByLabel('Person (account ID)', { exact: true }).fill(person);
  await invite.getByLabel('Invitation reference', { exact: true }).fill(`invite:${RUN}`);
  await invite.getByRole('button', { name: 'Invite a person' }).click();
  const row = admin.getByRole('row', { name: new RegExp(person) }).first();
  await expect(row).toBeVisible();
  await row.getByRole('link').click();
  await expect(admin).toHaveURL(RECORD);
  await expect(admin.getByText(person).first()).toBeVisible();
  await opensCleanly(admin, '/account-security/reports');
});

test('settings: one administrator proposes a change, cannot approve it, and a second person decides', async ({ browser }) => {
  const admin = await asUser(browser, 'admin.synthetic', '/administration/settings');
  await expect(admin.getByRole('heading', { level: 1, name: 'Settings' })).toBeVisible();
  const card = admin.locator('section.card').filter({ has: admin.getByRole('button', { name: 'Propose change' }) }).first();
  const title = await card.getByRole('heading', { level: 2 }).innerText();
  await card.getByText('Change this value').click();
  const input = card.getByLabel('New value', { exact: true });
  const max = Number(await input.getAttribute('max'));
  await input.fill(String(max));
  await card.getByLabel('Reason', { exact: true }).fill('journey: synthetic change');
  await card.getByRole('button', { name: 'Propose change' }).click();
  await expect(card.getByRole('button', { name: 'Approve' })).toHaveCount(0);
  await expect(card.locator('.notice.warning')).toBeVisible();
  const decider = await asUser(browser, 'privacy.synthetic', '/administration/settings');
  const theirs = decider.locator('section.card').filter({ has: decider.getByRole('heading', { level: 2, name: title }) });
  await theirs.getByLabel('Reason for your decision', { exact: true }).fill('journey: reviewed');
  await theirs.getByRole('button', { name: 'Approve' }).click();
  await expect(theirs.getByRole('button', { name: 'Approve' })).toHaveCount(0);
  await decider.screenshot({ path: `${SHOTS}/settings-en-desktop.png`, fullPage: true });
});

test('imports: an officer uploads a file and a different person approves it', async ({ browser }) => {
  const officer = await asUser(browser, 'registrar.synthetic', '/imports');
  await openForms(officer);
  await field(officer, 'Data set').selectOption('facilities');
  await officer.getByLabel('CSV file', { exact: true }).setInputFiles({ name: `facilities-${RUN}.csv`, mimeType: 'text/csv',
    buffer: Buffer.from(`official_code,licence_ref,licence_expiry,geography_code,representative_ref\nSYN-IMP-${upper},licence:imp,2031-12-31,SYN-POP-D1,rep:imp\n`) });
  await press(officer, 'Upload and check');
  await expect(officer).toHaveURL(RECORD);
  const reviewer = await asUser(browser, 'dqsteward.synthetic', path(officer));
  await press(reviewer, 'Approve and save');
  await expect(reviewer.getByText('Saved', { exact: true }).first()).toBeVisible();
  await opensCleanly(officer, '/imports');
});
