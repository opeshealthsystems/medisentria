import type { Lang } from './i18n';

/** Dates and numbers follow the country's usage: day before month in both languages (never the United States order). */
export const loc = (lang: string): string => (lang === 'fr' ? 'fr-FR' : 'en-GB');

/** The date on the user's own calendar (or that many days from it), as yyyy-mm-dd. The international date would still be yesterday during the first hour of a day in Cameroon. */
export function today(days = 0): string {
  const d = new Date(); d.setDate(d.getDate() + days);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const CONDITIONS: Record<string, [string, string]> = {
  A00: ['Cholera', 'Choléra'], A01: ['Typhoid fever', 'Fièvre typhoïde'], A15: ['Tuberculosis', 'Tuberculose'], A16: ['Tuberculosis', 'Tuberculose'], A20: ['Plague', 'Peste'], A22: ['Anthrax', 'Charbon'],
  A33: ['Neonatal tetanus', 'Tétanos néonatal'], A35: ['Tetanus', 'Tétanos'], A36: ['Diphtheria', 'Diphtérie'], A37: ['Whooping cough', 'Coqueluche'], A39: ['Meningococcal disease', 'Infection à méningocoque'],
  'A41.9': ['Sepsis', 'Sepsis'], A80: ['Poliomyelitis', 'Poliomyélite'], A82: ['Rabies', 'Rage'], A90: ['Dengue', 'Dengue'], A92: ['Mosquito-borne viral fever', 'Fièvre virale transmise par les moustiques'], A95: ['Yellow fever', 'Fièvre jaune'],
  'A96.2': ['Lassa fever', 'Fièvre de Lassa'], A97: ['Dengue', 'Dengue'], A98: ['Viral haemorrhagic fever', 'Fièvre hémorragique virale'], 'A98.4': ['Ebola disease', 'Maladie à virus Ebola'], B04: ['Mpox', 'Mpox'], B05: ['Measles', 'Rougeole'],
  B50: ['Malaria', 'Paludisme'], B51: ['Malaria (vivax)', 'Paludisme (vivax)'], B54: ['Malaria, unspecified', 'Paludisme, sans précision'], J10: ['Influenza', 'Grippe'], J11: ['Influenza', 'Grippe'], 'U07.1': ['COVID-19', 'COVID-19'],
};
/** The everyday name of a disease with its international code after it; a code without a known name stays as it is. */
export function conditionText(code: string | null | undefined, lang: Lang): string {
  if (!code) return '—';
  const n = CONDITIONS[code]?.[lang === 'fr' ? 1 : 0];
  return n ? `${n} (${code})` : code;
}

/** A reference such as "demo:health-authority" for reading: "Health authority". Anything that is not such a plain name is left alone. */
export function refText(ref: string | null | undefined): string {
  if (!ref) return '';
  const m = /^[a-z][a-z-]*:([a-z][a-z-]*[a-z])$/.exec(ref);
  if (!m) return ref;
  const s = m[1].replaceAll('-', ' ');
  return s[0].toUpperCase() + s.slice(1);
}

/** A calendar day for reading: "4 Nov 2026" or "4 nov. 2026". A date without a time never moves to another day. */
export function dayText(iso: string | null | undefined, lang: string): string {
  if (!iso) return '—';
  const plain = /^\d{4}-\d{2}-\d{2}$/.test(iso);
  const d = new Date(plain ? `${iso}T00:00:00Z` : iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(loc(lang), { day: 'numeric', month: 'short', year: 'numeric', ...(plain ? { timeZone: 'UTC' } : {}) });
}

/** An account name such as "esther.nkeng" for reading: "Esther Nkeng". Anything else stays as it is. */
export function personText(subject: string): string {
  return /^[a-z]+[0-9]?([.-][a-z]+)+$/.test(subject) ? subject.split(/[.-]/).filter((p) => p !== 'synthetic').map((p) => p[0].toUpperCase() + p.slice(1)).join(' ') : subject;
}

/** A place reference for reading: a plain name when it holds one, otherwise the word for a facility and the end of its identifier. */
export function placeText(ref: string, facility: string): string {
  const id = /^(?:facility:)?[0-9a-f]{8}-[0-9a-f-]{23}([0-9a-f]{4})$/.exec(ref);
  return id ? `${facility} ${id[1].toUpperCase()}` : refText(ref);
}

/** A link to a person kept without a name ("link:..."): the prefix goes, and a generated identifier is cut to its first eight characters. */
export function linkText(ref: string | null | undefined): string {
  if (!ref) return '—';
  return ref.replace(/^link:/, '').replace(/([0-9a-f]{8})-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/, '$1');
}

/** A code in sentence form when it is plain words: "BED_NET" reads "Bed net", "district-hospital" reads "District hospital". Anything else stays as it is. */
export function codeText(code: string): string {
  if (!/^([A-Z]{2,}[A-Z]*(_[A-Z]+)+|[A-Z]{4,}|[a-z]{2,}(-[a-z]+)+)$/.test(code)) return code;
  const s = code.toLowerCase().replaceAll(/[_-]/g, ' ');
  return s[0].toUpperCase() + s.slice(1);
}

/** A long technical reference for reading: an identifier inside it is cut to its first eight characters. The whole reference stays in the title of the cell. */
export function shortRef(ref: string | null | undefined): string {
  if (!ref) return '—';
  const s = ref.replace(/([0-9a-f]{8})-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/gi, '$1');
  return s.length > 32 ? `${s.slice(0, 30)}…` : s;
}
/** A receiving route for reading: the built-in test routes are said to be tests, any other reference is shown by its name. */
const ROUTES: Record<string, [string, string]> = {
  'mock:ok': ['Test receiver', 'Destinataire de test'], 'mock:accept': ['Test receiver', 'Destinataire de test'], 'mock:fail': ['Test receiver that refuses', 'Destinataire de test qui refuse'], 'mock:down': ['Test receiver that is down', 'Destinataire de test en panne'],
  'mock:partial': ['Test receiver that keeps part', 'Destinataire de test partiel'], 'mock:conflict': ['Test receiver with a conflict', 'Destinataire de test en conflit'],
};
export const recipientText = (ref: string | null | undefined, lang: Lang): string => (ref && ROUTES[ref] ? ROUTES[ref][lang === 'fr' ? 1 : 0] : refText(ref) || '—');

/** "2026-03" as "Mar 2026". */
export const monthText = (month: string | null | undefined, lang: string): string => (month && /^\d{4}-\d{2}$/.test(month) ? new Date(`${month}-01T00:00:00Z`).toLocaleDateString(loc(lang), { month: 'short', year: 'numeric', timeZone: 'UTC' }) : month || '—');
export const dayRange = (from: string, to: string, lang: string): string => `${dayText(from, lang)} – ${dayText(to, lang)}`;
/** The day of a moment, in the reader's own time zone: for lists, where the hour matters less than a line that stays whole. */
export const dateText = (iso: string | null | undefined, lang: string): string => (iso ? new Date(iso).toLocaleDateString(loc(lang), { day: 'numeric', month: 'short', year: 'numeric' }) : '—');
