import type { Lang } from '../i18n';
import { refText } from '../format';

/** Everyday names of the products and vaccines the logistics pages list; a code without a known name stays as it is. */
const PRODUCTS: Record<string, [string, string]> = {
  'ACT-ADULT': ['Malaria treatment, adult', 'Traitement du paludisme, adulte'], 'RDT-MALARIA': ['Malaria rapid test', 'Test rapide du paludisme'], 'ORS-SACHET': ['Oral rehydration salts', 'Sels de réhydratation orale'],
  'PARACETAMOL-500': ['Paracetamol 500 mg', 'Paracétamol 500 mg'], 'AMOXICILLIN-250': ['Amoxicillin 250 mg', 'Amoxicilline 250 mg'], 'ZINC-20': ['Zinc 20 mg', 'Zinc 20 mg'],
  'OXYTOCIN-10': ['Oxytocin 10 IU', 'Ocytocine 10 UI'], 'IV-FLUID-500': ['Intravenous fluid 500 ml', 'Soluté intraveineux 500 ml'],
  'vaccine:penta': ['Pentavalent vaccine', 'Vaccin pentavalent'], 'vaccine:measles': ['Measles vaccine', 'Vaccin contre la rougeole'], 'vaccine:bcg': ['BCG vaccine', 'Vaccin BCG'],
};
export const productText = (code: string, lang: Lang): string => PRODUCTS[code]?.[lang === 'fr' ? 1 : 0] ?? readable(code);

/** "store:demo-fridge-1" → "Demo fridge 1", "district_hospital" → "District hospital". Codes in capitals, addresses and long identifiers are left alone. */
export function readable(ref: string | null | undefined): string {
  if (!ref) return '—';
  const person = /^(?:practitioner|person):([a-z]+(?:-[a-z]+)+)$/.exec(ref);
  if (person) return person[1].split('-').map((w) => w[0].toUpperCase() + w.slice(1)).join(' ');
  const plain = refText(ref);
  if (plain !== ref) return plain;
  const m = /^(?:[a-z][a-z-]*:)?([a-z][a-z0-9]*(?:[-_ ][a-z0-9]+)*)$/.exec(ref);
  if (!m) return ref;
  const s = m[1].replace(/[-_]/g, ' ');
  return s[0].toUpperCase() + s.slice(1);
}

/** The person behind an account name: "claire.abena" → "Claire Abena". Any other form of account name stays as it is. */
export function personText(subject: string | null | undefined): string {
  if (!subject) return '—';
  return /^[a-z]{2,}\.[a-z]{3,}$/.test(subject) && !subject.endsWith('.synthetic') ? subject.split('.').map((w) => w[0].toUpperCase() + w.slice(1)).join(' ') : subject;
}

/** A calendar day in the country's order. */
export const dayText = (d: string | null | undefined, lang: string): string => {
  if (!d) return '—';
  const at = new Date(`${d.slice(0, 10)}T00:00:00Z`);
  return Number.isNaN(at.getTime()) ? d : at.toLocaleDateString(lang === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
};
