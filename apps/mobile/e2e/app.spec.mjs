// Walks through the browser preview of the app against the mock in mock.mjs. Invented data only; nothing leaves this computer.
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { AxeBuilder, base, expect } from './tools.mjs';
import { startMock } from './mock.mjs';
import { label, say, text } from '../src/text.ts';

const root = path.resolve(process.env.E2E_DIST ?? fileURLToPath(new URL('../dist', import.meta.url)));
const port = Number(process.env.E2E_PORT ?? 4661);

const test = base.extend({
  mock: async ({}, use) => { const m = await startMock({ root, port }); await use(m); await m.stop(); },
  page: async ({ page, context, mock }, use) => {
    const crashes = [], outside = [];
    page.on('pageerror', (e) => crashes.push(String(e)));
    await context.route((url) => url.hostname !== '127.0.0.1', (r) => { outside.push(r.request().url()); return r.abort(); });
    await page.goto('/');
    await use(page);
    expect(crashes, 'errors thrown by the app').toEqual([]);
    expect(outside, 'addresses outside this computer').toEqual([]);
  },
});

// Words come from the app's own list by key, so a change of wording does not break the walk-through.
const t = (key, fill) => text('en', key, fill), fr = (key) => text('fr', key);
const starts = (words) => new RegExp(`^${words.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`);
const button = (page, name) => page.getByRole('button', { name });
const tabNamed = (page, key, lang = 'en') => page.getByRole('tab', { name: starts(text(lang, key)) });
const tab = (page, key, lang) => tabNamed(page, key, lang).click();
const title = (page, name) => page.getByRole('heading', { name, exact: true });
const words = (page, key, fill) => page.getByText(t(key, fill));
const field = (page, key) => page.getByRole('textbox', { name: starts(t(key)) });
const figure = (page, key, n) => page.getByLabel(new RegExp(`${starts(t(key)).source}.*\\b${n}\\b`));
const cases = (page) => button(page, /Cholera|Malaria|Measles/);
/** Answers the question the app has just asked. */
const answer = (page, key) => page.getByRole('dialog').getByRole('button', { name: t(key), exact: true }).click();
/** The number of unsent reports, as the tab shows it. */
const unsent = (page, n) => expect.poll(async () => Number(/\d+/.exec(`${await tabNamed(page, 'savedTab').getAttribute('aria-label') ?? ''} ${await tabNamed(page, 'savedTab').innerText()}`)?.[0] ?? 0)).toBe(n);
/** Writes a date (given as year-month-day) the way the field's own hint shows dates. */
async function writeDate(page, key, iso) {
  const [y, m, d] = iso.split('-');
  await field(page, key).fill(t('dateHint').includes('/') ? `${d}/${m}/${y}` : iso);
}
const OFFICER = starts(label('surveillance_officer', 'en')), FACILITY = starts(label('facility', 'en')), DISTRICT = starts(label('district_officer', 'en'));

async function enter(page, who = OFFICER) {
  await button(page, t('signIn')).click();
  await button(page, who).click();
  await expect(title(page, t('welcome'))).toBeVisible();
}
async function openForm(page) {
  await tab(page, 'home');
  await button(page, starts(t('reportTitle'))).click();
  await expect(page.getByRole('radio', { name: 'Cholera' })).toBeVisible();
}
async function fillForm(page, evidence = 'demo:walk-1', person = 'link:demo-walk-1') {
  await openForm(page);
  await page.getByRole('radio', { name: 'Cholera' }).click();
  await button(page, t('yesterday')).click();
  await field(page, 'evidence').fill(evidence);
  await field(page, 'person').fill(person);
}

test.describe('sign-in', () => {
  test('in English', async ({ page, mock }) => {
    await expect(title(page, t('signInTitle'))).toBeVisible();
    await expect(words(page, 'demo')).toBeVisible();
    await enter(page);
    await expect(page.getByText('officer.synthetic', { exact: true })).toBeVisible();
    // The mock refuses a code whose proof (PKCE) does not match, so arriving here means the proof was right.
    expect(mock.asked.slice(0, 3).map((r) => r.path)).toEqual(['/synthetic/authorize', '/synthetic/token', '/api/v1/foundation/access/me']);
  });

  test.describe('on a phone set to French', () => {
    test.use({ locale: 'fr-FR' });
    test('starts in French and stays in French', async ({ page }) => {
      await expect(title(page, fr('signInTitle'))).toBeVisible();
      await button(page, fr('signIn')).click();
      await expect(title(page, fr('chooseTitle'))).toBeVisible();
      await button(page, starts(label('surveillance_officer', 'fr'))).click();
      await expect(title(page, fr('welcome'))).toBeVisible();
      await tab(page, 'casesTab', 'fr');
      await expect(button(page, /Choléra/).first()).toBeVisible();
    });
  });

  test('the language can be changed at any time', async ({ page }) => {
    await button(page, 'Français').click();
    await expect(title(page, fr('signInTitle'))).toBeVisible();
    await button(page, 'English').click();
    await enter(page);
    await button(page, 'Français').click();
    await expect(title(page, fr('welcome'))).toBeVisible();
  });

  test('a reply meant for another sign-in is refused', async ({ page, mock }) => {
    mock.ways.wrongState = true;
    await button(page, t('signIn')).click();
    await button(page, OFFICER).click();
    await expect(words(page, 'signInFailed')).toBeVisible();
    await expect(title(page, t('chooseTitle'))).toBeVisible();
    expect(mock.asked.map((r) => r.path), 'the code is never exchanged').toEqual(['/synthetic/authorize']);
  });
});

test.describe('reading', () => {
  test('home shows the figures', async ({ page }) => {
    await enter(page);
    for (const [key, n] of [['overdue', 3], ['waiting', 12], ['classified', 22], ['onTime', 7]]) await expect(figure(page, key, n)).toBeVisible();
  });

  test('a person who may not report cases is not offered it', async ({ page }) => {
    await enter(page, DISTRICT);
    await expect(button(page, starts(t('cases')))).toBeVisible();
    await expect(button(page, starts(t('reportTitle')))).toHaveCount(0);
    await expect(tabNamed(page, 'savedTab')).toHaveCount(0);
  });

  test('case list, next page and detail', async ({ page, mock }) => {
    await enter(page);
    await tab(page, 'casesTab');
    await expect(cases(page)).toHaveCount(30);
    await button(page, t('loadMore')).click();
    await expect(cases(page)).toHaveCount(45);
    await expect(button(page, t('loadMore'))).toHaveCount(0);
    expect(mock.asked.filter((r) => r.path.endsWith('/signals')).map((r) => r.query.get('cursor'))).toEqual([null, '30']);
    await cases(page).nth(1).click();
    await expect(title(page, 'Malaria (P. falciparum)')).toBeVisible();
    for (const x of ['demo:register-2', 'link:demo-2', 'B50 (ICD-10-WHO 2019)', label('CONFIRMED', 'en'), label('SENT', 'en')]) await expect(page.getByText(x, { exact: true })).toBeVisible();
    await button(page, t('back')).click();
    await expect(title(page, t('cases'))).toBeVisible();
  });

  test('notifications, and the case behind one', async ({ page }) => {
    await enter(page);
    await tab(page, 'notices');
    await expect(page.getByText(t('isOverdue'), { exact: true })).toHaveCount(1);
    await expect(page.getByText('receipt:demo-2')).toBeVisible();
    await button(page, /authority:demo-1/).click();
    await expect(page.getByText('demo:register-2', { exact: true })).toBeVisible();
  });
});

test.describe('reporting a case', () => {
  test('mistakes are explained and nothing is sent', async ({ page, mock }) => {
    await enter(page);
    await openForm(page);
    await expect(page.getByRole('radio', { name: 'Polio' }), 'a rule not in force is not offered').toHaveCount(0);
    await button(page, t('send')).click();
    await expect(words(page, 'e.condition')).toBeVisible();
    await expect(words(page, 'e.required')).toHaveCount(2);
    await page.getByRole('radio', { name: 'Cholera' }).click();
    await expect(words(page, 'e.condition')).toHaveCount(0);
    await field(page, 'evidence').fill('demo:walk-1');
    await field(page, 'person').fill('Jean Dupont');
    await expect(words(page, 'e.reference')).toHaveCount(1);
    await writeDate(page, 'dateLabel', '2026-02-31');
    await expect(words(page, 'e.date')).toBeVisible();
    await field(page, 'timeLabel').fill('24:10');
    await expect(words(page, 'e.time')).toBeVisible();
    await field(page, 'timeLabel').fill('08:30');
    await expect(words(page, 'e.time')).toHaveCount(0);
    await writeDate(page, 'dateLabel', '2099-01-01');
    await expect(words(page, 'e.future')).toBeVisible();
    await writeDate(page, 'dateLabel', '2026-01-10');
    await writeDate(page, 'onset', '2026-01-11');
    await expect(words(page, 'e.onset')).toBeVisible();
    await button(page, t('send')).click();
    await button(page, t('save')).click();
    await expect(title(page, t('reportTitle'))).toBeVisible();
    expect(mock.reportsSent()).toEqual([]);
  });

  test('a correct report is sent and shown', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page);
    await button(page, t('send')).click();
    await expect(title(page, 'Cholera')).toBeVisible();
    await expect(page.getByText('link:demo-walk-1', { exact: true })).toBeVisible();
    await expect(words(page, 'sent')).toBeVisible();
    expect(mock.reportsSent()).toHaveLength(1);
    expect(mock.reportsSent()[0]).toMatchObject({ evidenceRef: 'demo:walk-1', patientLink: 'link:demo-walk-1', conditionCode: 'A00', codeSystem: 'ICD-10-WHO', codeVersion: '2019', sourceVersion: 'v1', onsetDate: null });
    await tab(page, 'savedTab');
    await expect(words(page, 'nothing')).toBeVisible();
  });

  test('a refusal is shown and the report is kept', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page, 'demo:register-1'); // already used by another report
    await button(page, t('send')).click();
    await expect(page.getByText(say({ status: 409, code: 'DUPLICATE_EVIDENCE' }, 'en'))).toBeVisible();
    await unsent(page, 1);
    await tab(page, 'savedTab');
    await expect(page.getByText(say({ status: 409, code: 'DUPLICATE_EVIDENCE' }, 'en'))).toBeVisible();
    await button(page, /Cholera/).click();
    await expect(field(page, 'evidence')).toHaveValue('demo:register-1');
    mock.ways.refuseReports = { status: 403, reason: 'FACILITY_OUT_OF_SCOPE' };
    await button(page, t('send')).click();
    await expect(page.getByText(say({ status: 403, code: 'FACILITY_OUT_OF_SCOPE' }, 'en'))).toBeVisible();
    mock.ways.refuseReports = null;
    await field(page, 'evidence').fill('demo:walk-corrected');
    await button(page, t('send')).click();
    await expect(page.getByText('demo:walk-corrected', { exact: true })).toBeVisible();
    await unsent(page, 0);
  });

  test('leaving a form with something unsaved in it asks first', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page);
    await tab(page, 'home');
    await answer(page, 'cancel');
    await expect(field(page, 'evidence')).toHaveValue('demo:walk-1');
    await tab(page, 'home');
    await answer(page, 'leave');
    await expect(title(page, t('welcome'))).toBeVisible();
    await unsent(page, 0);
    await fillForm(page);
    await tab(page, 'home');
    await answer(page, 'save');
    await expect(title(page, t('welcome'))).toBeVisible();
    await unsent(page, 1);
    expect(mock.reportsSent()).toEqual([]);
  });

  test('a saved report can be deleted', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page);
    await button(page, t('save')).click();
    await button(page, /Cholera/).click();
    await button(page, t('delete')).click();
    await answer(page, 'delete');
    await expect(words(page, 'nothing')).toBeVisible();
    expect(mock.reportsSent()).toEqual([]);
  });
});

test.describe('without a connection', () => {
  test('a report is kept, never sent by itself, and sent later on request', async ({ page, context, mock }) => {
    await enter(page);
    await fillForm(page);
    await context.setOffline(true);
    await button(page, t('send')).click();
    await expect(words(page, 'noConnection')).toBeVisible();
    await unsent(page, 1);
    await tab(page, 'savedTab');
    await expect(page.getByText(t('notSent'), { exact: true })).toBeVisible();
    await context.setOffline(false);
    await tab(page, 'home');
    await expect(figure(page, 'overdue', 3)).toBeVisible();
    await page.waitForTimeout(1500);
    expect(mock.reportsSent(), 'nothing is sent until the person says so').toEqual([]);
    await unsent(page, 1);
    await tab(page, 'savedTab');
    await button(page, /Cholera/).click();
    await button(page, t('send')).click();
    await expect(page.getByText('link:demo-walk-1', { exact: true })).toBeVisible();
    expect(mock.reportsSent()).toHaveLength(1);
    await unsent(page, 0);
  });

  test('the form can be filled in and saved after the diseases were read once', async ({ page, context, mock }) => {
    await enter(page);
    await openForm(page);
    await context.setOffline(true);
    await fillForm(page);
    await expect(page.getByText(starts(t('stale').split('{')[0]))).toBeVisible();
    await button(page, t('save')).click();
    await expect(page.getByText(t('notSent'), { exact: true })).toBeVisible();
    expect(mock.reportsSent()).toEqual([]);
  });

  test('sending again after a lost reply keeps the same id and makes one case', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page);
    const before = mock.data.signals.length;
    mock.ways.loseReply = true;
    await button(page, t('send')).click();
    await expect(words(page, 'noConnection')).toBeVisible();
    mock.ways.loseReply = false;
    await unsent(page, 1);
    await tab(page, 'savedTab');
    await button(page, /Cholera/).click();
    await button(page, t('send')).click();
    await expect(page.getByText('link:demo-walk-1', { exact: true })).toBeVisible();
    const sent = mock.reportsSent();
    expect(sent.length).toBeGreaterThanOrEqual(2);
    expect(sent.every((r) => JSON.stringify(r) === JSON.stringify(sent[0])), 'every copy is identical, id included').toBe(true);
    expect(mock.data.signals.length).toBe(before + 1);
  });

  test('a report changed after its reply was lost says that the first version arrived, and opens it', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page);
    const before = mock.data.signals.length;
    mock.ways.loseReply = true;
    await button(page, t('send')).click();
    await expect(words(page, 'noConnection')).toBeVisible();
    mock.ways.loseReply = false;
    await field(page, 'person').fill('link:demo-changed');
    await button(page, t('send')).click();
    await expect(words(page, 'arrived')).toBeVisible();
    expect(mock.data.signals.length).toBe(before + 1);
    await button(page, t('openArrived')).click();
    await expect(page.getByText('link:demo-walk-1', { exact: true })).toBeVisible();
    await unsent(page, 1); // nothing is deleted without the person asking
  });

  test('an old list says how old it is; a list never read says the server is out of reach', async ({ page, context }) => {
    await enter(page);
    await tab(page, 'casesTab');
    await expect(button(page, t('loadMore'))).toBeVisible();
    await tab(page, 'home');
    await context.setOffline(true);
    await tab(page, 'casesTab');
    await expect(page.getByText(new RegExp(`${starts(t('stale').split('{')[0]).source}.*\\d{4}.*\\d\\d:\\d\\d`))).toBeVisible();
    await expect(cases(page)).toHaveCount(30);
    await tab(page, 'notices');
    await expect(words(page, 'unreachable')).toBeVisible();
    await context.setOffline(false);
    await button(page, t('retry')).click();
    await expect(page.getByText('receipt:demo-2')).toBeVisible();
  });
});

test.describe('end of a session', () => {
  test('when the server ends it, the person signs in again and the report is still there', async ({ page, mock }) => {
    await enter(page);
    await fillForm(page);
    mock.ways.endSessions = true;
    await button(page, t('send')).click();
    await expect(words(page, 'endedBody')).toBeVisible();
    mock.ways.endSessions = false;
    await enter(page);
    await unsent(page, 1);
    await tab(page, 'savedTab');
    await expect(page.getByText('demo:walk-1')).toBeVisible();
  });

  test('when its time is up, nothing more is asked with it', async ({ page, mock }) => {
    await enter(page);
    await expect(figure(page, 'overdue', 3)).toBeVisible();
    const before = mock.asked.length;
    await page.clock.setSystemTime(new Date(Date.now() + 31 * 60_000));
    await tab(page, 'casesTab');
    await expect(words(page, 'endedBody')).toBeVisible();
    expect(mock.asked.length).toBe(before);
  });

  test('signing out removes what was read, keeps unsent reports, and only for the same person', async ({ page, context }) => {
    await enter(page);
    await tab(page, 'casesTab');
    await expect(button(page, t('loadMore'))).toBeVisible();
    await fillForm(page);
    await button(page, t('save')).click();
    await tab(page, 'account');
    await button(page, t('signOut')).click();
    await answer(page, 'signOut');
    await expect(words(page, 'signedOut')).toBeVisible();

    await enter(page, FACILITY);
    await tab(page, 'savedTab');
    await expect(words(page, 'nothing')).toBeVisible();
    await tab(page, 'account');
    await button(page, t('signOut')).click();
    await answer(page, 'signOut');

    await enter(page);
    await unsent(page, 1);
    await context.setOffline(true);
    await tab(page, 'casesTab'); // read before signing out: it must be gone
    await expect(words(page, 'unreachable')).toBeVisible();
    await expect(cases(page)).toHaveCount(0);
  });
});

test.describe('accessibility', () => {
  const screens = {
    'sign-in': async () => {},
    'sign-in in French': async (p) => { await button(p, 'Français').click(); await expect(title(p, fr('signInTitle'))).toBeVisible(); },
    'choosing a person': async (p) => { await button(p, t('signIn')).click(); await expect(title(p, t('chooseTitle'))).toBeVisible(); },
    home: async (p) => { await enter(p); await expect(figure(p, 'overdue', 3)).toBeVisible(); },
    'case list': async (p) => { await enter(p); await tab(p, 'casesTab'); await expect(button(p, t('loadMore'))).toBeVisible(); },
    'case detail': async (p) => { await enter(p); await tab(p, 'casesTab'); await button(p, /Malaria/).first().click(); await expect(p.getByText(t('evidence'))).toBeVisible(); },
    notifications: async (p) => { await enter(p); await tab(p, 'notices'); await expect(p.getByText('receipt:demo-2')).toBeVisible(); },
    'report form with mistakes': async (p) => { await enter(p); await openForm(p); await button(p, t('send')).click(); await expect(words(p, 'e.condition')).toBeVisible(); },
    'saved reports': async (p) => { await enter(p); await fillForm(p); await button(p, t('save')).click(); await expect(p.getByText(t('notSent'), { exact: true })).toBeVisible(); },
    'a question': async (p) => { await enter(p); await fillForm(p); await tab(p, 'home'); await expect(p.getByRole('dialog').getByRole('button', { name: t('leave'), exact: true })).toBeVisible(); await p.waitForTimeout(400); },
    account: async (p) => { await enter(p); await tab(p, 'account'); await expect(button(p, t('signOut'))).toBeVisible(); },
  };
  for (const [name, open] of Object.entries(screens)) {
    test(name, async ({ page }) => {
      await expect(title(page, t('signInTitle'))).toBeVisible();
      await open(page);
      const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze();
      expect.soft(violations.map((v) => `${v.id} (${v.impact}): ${v.nodes.map((n) => n.html.slice(0, 160)).join(' | ')}`)).toEqual([]);
      await page.setViewportSize({ width: 320, height: 640 });
      expect(await page.evaluate(() => document.documentElement.scrollWidth), 'no sideways scrolling on a narrow phone').toBeLessThanOrEqual(320);
    });
  }
});
