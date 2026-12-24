/** Rules with no screen and no phone in them, so they can be tested on any computer. */

export interface CaseFields { evidenceRef: string; patientLink: string; conditionCode: string; codeSystem: string; codeVersion: string; date: string; time: string; onsetDate: string }
export type FieldError = 'required' | 'reference' | 'condition' | 'date' | 'time' | 'future' | 'onset';

/** The same rule as the platform's own form: a reference, never a name with spaces. */
const REFERENCE = /^[A-Za-z0-9_.:/#-]{1,200}$/;
const DATE = /^(\d{4})-(\d{2})-(\d{2})$/;
const TIME = /^([01]\d|2[0-3]):([0-5]\d)$/;
const pad = (n: number): string => String(n).padStart(2, '0');

export const localDate = (d: Date): string => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const localTime = (d: Date): string => `${pad(d.getHours())}:${pad(d.getMinutes())}`;

/** The moment written in the two boxes, in the phone's own time zone, or null when it is not a real date and time. */
export function moment(date: string, time: string): Date | null {
  const d = DATE.exec(date), t = TIME.exec(time);
  if (!d || !t) return null;
  const at = new Date(Number(d[1]), Number(d[2]) - 1, Number(d[3]), Number(t[1]), Number(t[2]));
  return localDate(at) === date ? at : null; // 31 February rolls over to March: refuse it
}

/** Spaces before and after a reference are a slip and are removed; a space inside is kept, so that a name is refused. Never call this while the person types. */
export const tidy = (f: CaseFields): CaseFields => ({ ...f, evidenceRef: f.evidenceRef.trim(), patientLink: f.patientLink.trim() });

/** Puts the separators in while digits are typed. A digit that cannot start its group gets its zero: 9 becomes 09. */
function grouped(before: string, typed: string, sizes: number[], highest: number[], mark: string): string {
  const adding = typed.length > before.length;
  // A person who types the separator after one digit means that digit alone: 3/ is 03.
  let digits = (adding ? typed.replace(/(^|\D)(\d)(?=\D)/g, (_m, a: string, b: string) => `${a}0${b}`) : typed).replace(/\D/g, '');
  const parts: string[] = [];
  sizes.forEach((size, i) => {
    if (adding && digits && Number(digits[0]) > highest[i]) digits = `0${digits}`;
    if (digits) parts.push(digits.slice(0, size));
    digits = digits.slice(size);
  });
  return parts.join(mark);
}
export const typeDate = (before: string, typed: string): string => (DATE.test(typed) ? showDate(typed) : grouped(before, typed, [2, 2, 4], [3, 1, 9], '/'));
export const typeTime = (before: string, typed: string): string => grouped(before, typed, [2, 2], [2, 5], ':');
/** Stored as 2026-12-23, shown as 23/12/2026. Anything unfinished passes through unchanged, so the check refuses it. */
export const showDate = (iso: string): string => iso.replace(DATE, '$3/$2/$1');
export const readDate = (shown: string): string => shown.replace(/^(\d{2})\/(\d{2})\/(\d{4})$/, '$3-$2-$1');

/** Why something did not work, kept as status and code so that it is always said in the language now chosen. */
export interface Trouble { status: number; code: string }
/** The phone's own storage failed; or an older version of the app kept only a sentence. */
export const PHONE = -2, UNKNOWN = -1;
export function readTrouble(kept: string | null): Trouble | null {
  if (!kept) return null;
  try { const x = JSON.parse(kept) as Partial<Trouble> | null; if (typeof x?.status === 'number' && typeof x.code === 'string') return { status: x.status, code: x.code }; } catch { /* a sentence from an older version */ }
  return { status: UNKNOWN, code: '' };
}

export function checkCase(f: CaseFields, now: Date): Partial<Record<keyof CaseFields, FieldError>> {
  const wrong: Partial<Record<keyof CaseFields, FieldError>> = {};
  if (!REFERENCE.test(f.evidenceRef)) wrong.evidenceRef = f.evidenceRef ? 'reference' : 'required';
  if (!REFERENCE.test(f.patientLink)) wrong.patientLink = f.patientLink ? 'reference' : 'required';
  if (!/^[A-Za-z0-9.]{1,20}$/.test(f.conditionCode)) wrong.conditionCode = 'condition';
  const at = moment(f.date, f.time);
  if (!moment(f.date, '12:00')) wrong.date = 'date';
  if (!TIME.test(f.time)) wrong.time = 'time';
  if (at && at.getTime() > now.getTime()) wrong[f.date > localDate(now) ? 'date' : 'time'] = 'future';
  if (f.onsetDate) {
    const onset = moment(f.onsetDate, '00:00');
    if (!onset || onset.getTime() > now.getTime() || (at && onset.getTime() > at.getTime())) wrong.onsetDate = 'onset';
  }
  return wrong;
}

/** What is sent. signalId is made once, when the report is first saved, so sending again after a lost reply never makes a second case. */
export const caseBody = (signalId: string, f: CaseFields) => ({
  signalId, evidenceRef: f.evidenceRef, sourceVersion: 'v1', patientLink: f.patientLink, codeSystem: f.codeSystem, codeVersion: f.codeVersion, conditionCode: f.conditionCode,
  eventTime: (moment(f.date, f.time) as Date).toISOString(), onsetDate: f.onsetDate || null,
});

/** The one-time code from the address that sign-in returns to; null unless it is for this very sign-in. */
export function codeFrom(address: string, returnTo: string, state: string): string | null {
  if (address !== returnTo && !address.startsWith(`${returnTo}?`)) return null;
  const q = new Map((address.split('?')[1] ?? '').split('#')[0].split('&').map((p) => p.split('=').map(decodeURIComponent) as [string, string]));
  return q.get('state') === state ? q.get('code') || null : null;
}

export const base64url = (b64: string): string => b64.replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
export const hex = (bytes: Uint8Array): string => Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
export const formEncode = (o: Record<string, string>): string => Object.entries(o).map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(v)}`).join('&');

/** Diseases named for the person; the code is what is sent. A code without a name here is shown as the code. */
const DISEASES: Record<string, [string, string]> = {
  A00: ['Cholera', 'Choléra'], A01: ['Typhoid fever', 'Fièvre typhoïde'], A39: ['Meningococcal disease', 'Infection à méningocoque'], A80: ['Polio', 'Poliomyélite'],
  A95: ['Yellow fever', 'Fièvre jaune'], A98: ['Viral haemorrhagic fever', 'Fièvre hémorragique virale'], B05: ['Measles', 'Rougeole'], B50: ['Malaria (P. falciparum)', 'Paludisme (P. falciparum)'],
};
export const disease = (code: string, lang: 'en' | 'fr'): string => DISEASES[code]?.[lang === 'fr' ? 1 : 0] ?? code;
