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
  A41: ['Sepsis', 'Sepsis'], 'A41.9': ['Sepsis', 'Sepsis'], A80: ['Poliomyelitis', 'Poliomyélite'], A82: ['Rabies', 'Rage'], A90: ['Dengue', 'Dengue'], A92: ['Mosquito-borne viral fever', 'Fièvre virale transmise par les moustiques'], A95: ['Yellow fever', 'Fièvre jaune'],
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
