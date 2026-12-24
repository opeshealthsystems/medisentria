import type { Lang } from './i18n';
import { loc } from './format';

// Everyday names for the codes surveillance records carry. The code stays in the record; people read the name.
const ORGANISMS: Record<string, string> = { '112283007': 'Escherichia coli', '3092008': 'Staphylococcus aureus', '56415008': 'Klebsiella pneumoniae', '9861002': 'Streptococcus pneumoniae' };
const ANTIMICROBIALS: Record<string, [string, string]> = {
  J01CA04: ['Amoxicillin', 'Amoxicilline'], J01MA02: ['Ciprofloxacin', 'Ciprofloxacine'], J01DD04: ['Ceftriaxone', 'Ceftriaxone'], J01DH02: ['Meropenem', 'Méropénème'], J01GB03: ['Gentamicin', 'Gentamicine'],
  J01EE01: ['Sulfamethoxazole and trimethoprim', 'Sulfaméthoxazole et triméthoprime'], J01CF04: ['Oxacillin', 'Oxacilline'],
};
const WORDS: Record<string, [string, string]> = {
  FEVER: ['Fever', 'Fièvre'], RASH: ['Rash', 'Éruption cutanée'], SWELLING: ['Swelling', 'Gonflement'], FEBRILE_SEIZURE: ['Febrile seizure', 'Convulsion fébrile'], ANAPHYLAXIS: ['Anaphylaxis', 'Anaphylaxie'], NAUSEA: ['Nausea', 'Nausées'],
  DIZZINESS: ['Dizziness', 'Vertiges'], LIVER_INJURY: ['Liver injury', 'Atteinte du foie'], DISCOLOURED_TABLETS: ['Discoloured tablets', 'Comprimés décolorés'], BROKEN_SEAL: ['Broken seal', 'Scellé rompu'],
  LIVESTOCK_DIE_OFF: ['Livestock deaths', 'Mortalité du bétail'], ANIMAL_DIEOFF: ['Animal deaths', 'Mortalité animale'], POULTRY_DEATHS: ['Poultry deaths', 'Mortalité des volailles'], DOG_BITES: ['Dog bites', 'Morsures de chien'], WATER_CONTAMINATION: ['Water contamination', 'Contamination de l’eau'],
  CROP_DISEASE: ['Crop disease', 'Maladie des cultures'], UNUSUAL_ILLNESS: ['Unusual illness', 'Maladie inhabituelle'], 'MALARIA-RDT': ['Malaria rapid test', 'Test rapide du paludisme'], 'CHOLERA-CULTURE': ['Cholera culture', 'Culture du choléra'],
  'MEASLES-IGM': ['Measles antibody test', 'Sérologie de la rougeole'], 'BLOOD-CULTURE': ['Blood culture', 'Hémoculture'], CULTURE: ['Culture', 'Culture'], CASES_RISING: ['Cases are rising', 'Les cas augmentent'], SPREAD_TO_SECOND_REGION: ['Spread to a second region', 'Extension à une deuxième région'],
  ORAL_REHYDRATION_KITS: ['Oral rehydration kits', 'Kits de réhydratation orale'], TREATMENT_TENTS: ['Treatment tents', 'Tentes de soins'], NURSES: ['Nurses', 'Infirmiers'], GENERAL_PUBLIC: ['General public', 'Grand public'], HEALTH_WORKERS: ['Health workers', 'Personnel de santé'],
  AMOXICILLIN: ['Amoxicillin', 'Amoxicilline'], PARACETAMOL: ['Paracetamol', 'Paracétamol'], ARTESUNATE: ['Artesunate', 'Artésunate'], IBUPROFEN: ['Ibuprofen', 'Ibuprofène'], MEASLES: ['Measles vaccine', 'Vaccin contre la rougeole'], PENTA: ['Pentavalent vaccine', 'Vaccin pentavalent'],
};
const at = (lang: Lang) => (lang === 'fr' ? 1 : 0);

export const organismText = (code: string): string => ORGANISMS[code] ?? code;
export const antimicrobialText = (code: string, lang: Lang): string => ANTIMICROBIALS[code]?.[at(lang)] ?? code;
/** A code as words: a known name, otherwise words joined by "_" or "-" are written out; anything that is not plain words stays as it is. */
export function codeText(code: string | null | undefined, lang: Lang): string {
  if (!code) return '—';
  const known = WORDS[code.toUpperCase()]?.[at(lang)];
  if (known) return known;
  if (!/^([A-Za-z]{2,}(_[A-Za-z]{2,})+|[a-z]{2,}(-[a-z]{2,})+)$/.test(code)) return code; // "RDT-ABC" is a reference, not words
  const s = code.replace(/[_-]/g, ' ').toLowerCase();
  return s[0].toUpperCase() + s.slice(1);
}
/** A calendar day, day before month in both languages. A plain date is that day everywhere, never the day before in another time zone. */
export function dayOf(iso: string | null | undefined, lang: Lang): string {
  if (!iso) return '—';
  const plain = /^\d{4}-\d{2}-\d{2}$/.test(iso);
  const d = new Date(plain ? `${iso}T00:00:00Z` : iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(loc(lang), { day: 'numeric', month: 'short', year: 'numeric', ...(plain ? { timeZone: 'UTC' } : {}) });
}
/** An account named after a person ("marie.tchoua") for reading: "Marie Tchoua". Any other account name stays exactly as it is. */
export function who(subject: string | null | undefined): string {
  if (!subject) return '—';
  const m = /^([a-z]{2,})\.([a-z]{2,})$/.exec(subject);
  return m && m[2] !== 'synthetic' ? [m[1], m[2]].map((x) => x[0].toUpperCase() + x.slice(1)).join(' ') : subject;
}
