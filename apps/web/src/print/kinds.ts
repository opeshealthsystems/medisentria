import { CATALOGUE } from './catalogue';

const GENERAL: Record<string, readonly [string, string]> = { LIST: ['List', 'Liste'], SUMMARY: ['Report', 'Rapport'], RECORD: ['Record', 'Fiche'], FORM: ['Form', 'Formulaire'] };
/** The name of a kind of document in plain words. */
export function kindName(kind: string | null | undefined, lang: string): string {
  const n = GENERAL[kind ?? ''] ?? CATALOGUE.find((e) => e.kind === kind)?.name ?? ['Document', 'Document'];
  return n[lang === 'fr' ? 1 : 0];
}
