import test from 'node:test';
import assert from 'node:assert/strict';
import { base64url, caseBody, checkCase, codeFrom, disease, formEncode, hex, moment, readDate, readTrouble, showDate, tidy, typeDate, typeTime, type CaseFields } from './logic.ts';

const now = new Date(2026, 11, 23, 12, 0);
const good: CaseFields = { evidenceRef: 'clinic:register-12', patientLink: 'link:demo-1', conditionCode: 'A00', codeSystem: 'ICD-10-WHO', codeVersion: '2019', date: '2026-12-23', time: '09:30', onsetDate: '' };

test('a complete report passes', () => assert.deepEqual(checkCase(good, now), {}));
test('a name instead of a reference is refused', () => assert.equal(checkCase({ ...good, patientLink: 'Jean Dupont' }, now).patientLink, 'reference'));
test('an impossible date is refused', () => { assert.equal(moment('2026-02-31', '10:00'), null); assert.equal(checkCase({ ...good, date: '2026-13-01' }, now).date, 'date'); assert.equal(checkCase({ ...good, time: '24:10' }, now).time, 'time'); });
test('a time in the future is refused', () => { assert.equal(checkCase({ ...good, time: '12:01' }, now).time, 'future'); assert.equal(checkCase({ ...good, date: '2026-12-24' }, now).date, 'future'); });
test('symptoms cannot start after the event', () => { assert.equal(checkCase({ ...good, onsetDate: '2026-12-24' }, now).onsetDate, 'onset'); assert.equal(checkCase({ ...good, date: '2026-12-20', onsetDate: '2026-12-21' }, now).onsetDate, 'onset'); assert.deepEqual(checkCase({ ...good, onsetDate: '2026-12-23' }, now), {}); });
test('sending again sends exactly the same report', () => { assert.deepEqual(caseBody('id-1', good), caseBody('id-1', good)); assert.equal(caseBody('id-1', good).onsetDate, null); });

test('an empty reference is asked for', () => assert.equal(checkCase({ ...good, evidenceRef: '' }, now).evidenceRef, 'required'));
test('spaces around a reference go, a space inside stays and is refused', () => {
  assert.equal(tidy({ ...good, patientLink: ' link:demo-1 ' }).patientLink, 'link:demo-1');
  assert.equal(checkCase(tidy({ ...good, patientLink: 'Jean Dupont ' }), now).patientLink, 'reference');
});

const type = (f: (before: string, typed: string) => string, keys: string) => [...keys].reduce((x, k) => f(x, x + k), '');
test('separators are put in while typing', () => {
  assert.equal(type(typeDate, '23122026'), '23/12/2026'); assert.equal(type(typeDate, '23/12/2026'), '23/12/2026'); assert.equal(type(typeDate, '3/7/2026'), '03/07/2026'); assert.equal(type(typeDate, '972026'), '09/07/2026');
  assert.equal(type(typeTime, '1430'), '14:30'); assert.equal(type(typeTime, '930'), '09:30'); assert.equal(type(typeTime, '9:30'), '09:30');
  assert.equal(typeDate('', '2026-12-23'), '23/12/2026'); assert.equal(typeDate('', '23/12/2026'), '23/12/2026');
});
test('everything typed can be deleted again', () => { let x = '03/07/2026'; for (let i = 0; x && i < 20; i += 1) x = typeDate(x, x.slice(0, -1)); assert.equal(x, ''); let y = '09:30'; for (let i = 0; y && i < 20; i += 1) y = typeTime(y, y.slice(0, -1)); assert.equal(y, ''); });
test('dates are shown day first and stored year first', () => {
  assert.equal(showDate('2026-12-23'), '23/12/2026'); assert.equal(readDate('23/12/2026'), '2026-12-23'); assert.equal(readDate(''), ''); assert.equal(showDate(''), '');
  assert.equal(checkCase({ ...good, onsetDate: readDate('23/1') }, now).onsetDate, 'onset'); assert.equal(checkCase({ ...good, date: readDate('31/02/2026') }, now).date, 'date');
});
test('a kept refusal is read back; an older sentence does no harm', () => {
  assert.deepEqual(readTrouble('{"status":409,"code":"DUPLICATE_EVIDENCE"}'), { status: 409, code: 'DUPLICATE_EVIDENCE' });
  assert.equal(readTrouble(null), null);
  for (const old of ['This could not be done (409).', '12', 'null', '{}', '"x"']) assert.deepEqual(readTrouble(old), { status: -1, code: '' });
});

const back = 'https://demo.example/sign-in';
test('the sign-in code is taken only from the expected address and state', () => {
  assert.equal(codeFrom(`${back}?code=ab-c&state=s1`, back, 's1'), 'ab-c');
  assert.equal(codeFrom(`${back}?code=abc&state=other`, back, 's1'), null);
  assert.equal(codeFrom('https://evil.example/sign-in?code=abc&state=s1', back, 's1'), null);
  assert.equal(codeFrom(`${back}.evil?code=abc&state=s1`, back, 's1'), null);
  assert.equal(codeFrom(back, back, 's1'), null);
});
test('encodings', () => { assert.equal(base64url('a+/b=='), 'a-_b'); assert.equal(hex(new Uint8Array([0, 15, 255])), '000fff'); assert.equal(formEncode({ a: 'x y', b: '&' }), 'a=x%20y&b=%26'); });
test('an unknown disease shows its code', () => { assert.equal(disease('Z99', 'en'), 'Z99'); assert.equal(disease('A00', 'fr'), 'Choléra'); });
