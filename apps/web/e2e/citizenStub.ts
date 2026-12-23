import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import type { Page } from '@playwright/test';

// An invented family for the citizen app. The certificate text is the one signed by the server's own test.
const fixture = JSON.parse(readFileSync(fileURLToPath(new URL('../src/certificates/fixture.json', import.meta.url)), 'utf8')) as { text: string; keyId: string; fingerprint: string };
export const ME = '11111111-aaaa-4aaa-8aaa-000000000001', JUNIOR = '11111111-aaaa-4aaa-8aaa-000000000002', GRACE = '11111111-aaaa-4aaa-8aaa-000000000003', CERT = '11111111-aaaa-4aaa-8aaa-000000000004', CENTRE = '11111111-aaaa-4aaa-8aaa-000000000005', TALK = '11111111-aaaa-4aaa-8aaa-000000000006', NOTICE = '11111111-aaaa-4aaa-8aaa-000000000007', CONCERN = '11111111-aaaa-4aaa-8aaa-000000000008';
const ago = (days: number) => new Date(Date.now() - days * 864e5).toISOString(), date = (days: number) => ago(days).slice(0, 10);
const dose = (vaccineCode: string, doseNumber: number, days: number) => ({ vaccineCode, doseNumber, givenAt: ago(days), batch: `DEMO-LOT-${doseNumber}`, centre: 'Demonstration Health Centre 1', source: 'ADMINISTERED' });
export const certificate = { certificateId: CERT, number: 'VC-7K4Q-92XD', personId: ME, doseId: ME, diseaseCode: 'YELLOW_FEVER', international: true, holderName: 'EXEMPLE Amina', birthDate: '1994-05-04', sex: 'female', nationality: 'CMR', documentType: 'PASSPORT', documentNumber: 'P-000123', guardianName: null, productName: 'Stabilized Yellow Fever Vaccine', manufacturer: 'Institut Pasteur de Dakar', batchRef: 'YF-1', doseNumber: 1, givenOn: date(120), clinicianName: 'Dr Exemple', institutionCode: 'DEMO-0001', institutionName: 'Demonstration Health Centre 1', validFrom: date(110), validTo: null, issuedOn: date(100), signatureEnds: '2028-12-22', keyId: fixture.keyId, fingerprint: fixture.fingerprint, signedText: fixture.text, state: 'VALID', cancelReason: null, test: true };
export const overview = {
  linked: true, linkedAt: ago(90), unread: 1, preferences: { regionCode: 'R1', due: true, notices: true, answers: true }, certificates: [certificate],
  vaccineNames: [{ code: 'OCV', en: 'Cholera (oral)', fr: 'Choléra (oral)' }],
  me: { personId: ME, givenName: 'Amina', familyName: 'Exemple', birthDate: '1994-05-04', gender: 'female', doses: [dose('YF', 1, 120), dose('OCV', 1, 400)], next: [], notKnown: [] },
  children: [{ personId: JUNIOR, givenName: 'Junior', familyName: 'Exemple', birthDate: date(430), gender: 'male', doses: [dose('PENTA', 1, 60)], next: [{ vaccineCode: 'PENTA', doseNumber: 1, status: 'GIVEN', dueOn: ago(60) }, { vaccineCode: 'PENTA', doseNumber: 2, status: 'DUE', dueOn: ago(3) }, { vaccineCode: 'MR', doseNumber: 1, status: 'NOT_YET_DUE', dueOn: ago(-40) }, { vaccineCode: 'YF', doseNumber: 1, status: 'NOT_YET_DUE', dueOn: ago(-36500) }], notKnown: ['BCG'] },
    { personId: GRACE, givenName: 'Grace', familyName: 'Exemple', birthDate: date(2380), gender: 'female', doses: [dose('PENTA', 1, 2300), dose('PENTA', 2, 2270)], next: [], notKnown: [] }] };
const talk = { threadId: TALK, about: 'CENTRE', centre: 'Demonstration Health Centre 1', topic: 'VACCINE_CHILD', lastBody: 'Yes.', lastAt: ago(0.1), unread: true, messages: [] as object[] };
const messages = [{ messageId: 'm1', fromStaff: false, body: 'Junior lost his vaccination card. Can he still have dose 2?', at: ago(0.2) }, { messageId: 'm2', fromStaff: true, body: 'Yes. His first dose is in the register. Bring him on Monday or Thursday.', at: ago(0.1) }];
const concern = { concernId: CONCERN, kind: 'PEOPLE_SICK', place: 'Near the well', since: date(3), howMany: '5_TO_10', details: 'Vomiting in three houses', sentAt: ago(3), steps: [{ state: 'READ', at: ago(2) }] };
const advice = [{ code: 'B50', nameEn: 'Malaria', nameFr: 'Paludisme', tipsEn: ['Sleep under a treated net', 'Empty standing water around the house', 'Fever? Get tested the same day'], tipsFr: ['Dormez sous une moustiquaire imprégnée', 'Videz les eaux stagnantes autour de la maison', 'De la fièvre ? Faites un test le jour même'], approvedOn: date(20), specimen: true }, { code: 'A39', nameEn: 'Meningitis', nameFr: 'Méningite', tipsEn: ['Ask your health centre about the vaccine'], tipsFr: ['Demandez le vaccin à votre centre de santé'], approvedOn: '2026-12-01', specimen: false }];
export const calls: { method: string; path: string; body: unknown }[] = [];
export const jwt = `x.${Buffer.from(JSON.stringify({ sub: 'amina.citizen' })).toString('base64url')}.y`;

export async function citizen(page: Page, { linked = true, texts = 'OFF' as 'OFF' | 'WAITING' | 'ON' | 'NONE', over = {} as object, signedIn = true, lang = 'en' } = {}) {
  calls.length = 0; let sent = [...messages], state = texts;
  const sms = () => ({ available: state !== 'NONE', state: state === 'NONE' ? 'OFF' : state, number: state === 'WAITING' || state === 'ON' ? '…123' : null, prefix: '+237' });
  await page.addInitScript(([t, l]) => { if (t) sessionStorage.setItem('medisentria.token', t); if (!localStorage.getItem('medisentria.lang')) localStorage.setItem('medisentria.lang', l); }, [signedIn ? jwt : '', lang]);
  await page.route('**/api/v1/**', (r) => {
    const u = new URL(r.request().url()), p = u.pathname.replace(/^.*\/my-health/, ''), post = r.request().method() === 'POST', body = post ? r.request().postDataJSON() : null, ok = (json: unknown) => r.fulfill({ json });
    calls.push({ method: r.request().method(), path: u.pathname, body });
    if (u.pathname.endsWith('/access/me')) return ok({ subject: 'amina.citizen', roles: [], capabilities: [] });
    if (!u.pathname.includes('/my-health')) return r.fulfill({ status: 403, json: { reason: 'NO_ACTIVE_GRANT' } });
    if (p === '') return ok(linked ? { ...overview, ...over } : { linked: false, me: null, linkedAt: null, children: [], certificates: [], unread: 0, preferences: null, vaccineNames: [] });
    if (p === '/link/preview') return body.code === 'K7M4Q2XD' ? ok({ givenName: 'Amina', familyName: 'Exemple', birthDate: '1994-05-04', children: overview.children }) : r.fulfill({ status: 422, json: { reason: 'CODE_NOT_ACCEPTED' } });
    if (p === '/link') return ok(overview);
    if (p.endsWith('/block')) return ok({ ...certificate, state: 'CANCELLED' });
    if (p === '/preferences') return ok(body);
    if (p === '/texts') { if (post) state = 'WAITING'; return ok(sms()); }
    if (p === '/texts/confirm') { if (body.code !== '123456') return r.fulfill({ status: 422, json: { reason: 'TEXT_CODE_WRONG' } }); state = 'ON'; return ok(sms()); }
    if (p === '/texts/stop') { state = 'OFF'; return ok(sms()); }
    if (p === '/access') return ok([{ at: ago(1), action: 'IMMUNISATION_PERSON_READ', role: 'vaccinator' }, { at: ago(100), action: 'CERTIFICATE_ISSUE', role: 'epi_officer' }]);
    if (p === '/centres') return ok([{ centreId: CENTRE, name: 'Demonstration Health Centre 1', place: 'Demonstration District', code: 'DEMO-0001', days: ['MON', 'THU'], opens: '08:00', closes: '13:00', vaccines: ['YF', 'PENTA', 'MR'] }, { centreId: ME, name: 'Demonstration Hospital 3', place: 'Démonstration-Ville', code: 'DEMO-0003', days: ['TUE'], opens: '09:00', closes: '15:00', vaccines: ['YF'] }]);
    if (p === '/area') return ok({ region: { code: 'R1', name: 'Demonstration region one' }, regions: [{ code: 'R1', name: 'Demonstration region one' }, { code: 'R2', name: 'Demonstration region two' }], trends: [{ conditionCode: 'B50', level: 'HIGHER' }, { conditionCode: 'A00', level: 'USUAL' }, { conditionCode: 'A39', level: 'TOO_FEW' }, { conditionCode: 'Z99', level: 'USUAL' }], notices: [{ noticeId: NOTICE, titleEn: 'Cholera: what to do', titleFr: 'Choléra : que faire', bodyEn: 'Drink boiled or treated water.\nWash your hands with soap.\nSevere diarrhoea: go to a hospital now.', bodyFr: 'Buvez de l’eau bouillie ou traitée.\nLavez-vous les mains au savon.\nDiarrhée grave : allez tout de suite à l’hôpital.', regionCode: null, publishedOn: date(2) }], advice });
    if (p === '/concerns') return ok(post ? [{ ...concern, steps: [] }] : [concern]);
    if (p === '/corrections') return ok(post ? [{ correctionId: CONCERN, field: body.field, wanted: body.wanted, sentAt: ago(0), state: 'SENT' }] : []);
    if (p === '/messages') return ok(post ? { ...talk, threadId: TALK, unread: false, messages: [{ messageId: 'n', fromStaff: false, body: body.body, at: ago(0) }] } : [talk, { ...talk, threadId: CONCERN, about: 'CONCERN', centre: null, topic: 'PEOPLE_SICK', unread: false }]);
    if (p.startsWith('/messages/')) { if (post) sent = [...sent, { messageId: body.messageId, fromStaff: false, body: body.body, at: ago(0) }]; return ok({ ...talk, unread: false, messages: sent }); }
    return r.fulfill({ status: 404, json: {} });
  });
}
/** Every page of the app after sign-in. */
export const PAGES = ['', '/vaccines', `/certificates/${CERT}`, `/certificates/${CERT}/details`, `/certificates/${CERT}/print`, `/record/${JUNIOR}`, '/family', `/family/${JUNIOR}`, '/centres', `/centres/${CENTRE}`, '/reports', '/reports/new', '/messages', '/messages/new', `/messages/${TALK}`, '/area', `/area/notices/${NOTICE}`, '/area/diseases/B50', '/area/diseases/A00', '/me', '/me/access', '/me/correction', '/me/block', '/me/reminders', '/me/texts'];
