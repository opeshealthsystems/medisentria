// Text for the public "What we monitor" page. English is the reference; French is typed against it, so a missing or extra key
// fails the build. Area names, descriptions and group names come from the shared dictionary (nav.*, desc.*, group.*), not from here.
import type { Lang } from './i18n';

const en = {
  'mon.title': 'What we monitor',
  'mon.intro': 'MEDISENTRIA follows the whole chain of public health work: reports from facilities and laboratories, disease and vaccination programmes, medical supplies, outbreak and emergency response, the quality of the data itself, and the rules and approvals that keep it trustworthy. Everything below is part of the platform.',
  'mon.summary': '{areas} areas of work in {groups} groups',
  'mon.statAreas': 'Areas of work',
  'mon.statGroups': 'Topic groups',
  'mon.figCaption': 'Fig. 1  Rings stand for levels of the health system. Illustration only.',
  'mon.indexNote': 'Sections',
  'mon.jumpTo': 'Jump to a group',
  'mon.filterLabel': 'Filter by name or topic',
  'mon.filterHint': 'For example: malaria, vaccines, stock, audit',
  'mon.filterClear': 'Clear filter',
  'mon.results': '{shown} of {total} areas shown',
  'mon.empty': 'Nothing matches that filter. Try a shorter word or clear the filter.',
  'mon.groupCount': '{n} in this group',
  'mon.noteTitle': 'Good to know',
  'mon.note1': 'What each person can open depends on their role and the area they are responsible for.',
  'mon.note2': 'This page shows no health data. It only describes what the platform covers.',
  'mon.note3': 'MEDISENTRIA is a pilot running on synthetic test data.',
  'mon.ctaTitle': 'Ready to get started?',
  'mon.ctaBody': 'Sign in with your organisation account to open the areas you are responsible for.',
  'mon.ctaButton': 'Sign in',
  'mon.g.surveillance': 'Spot disease threats early: cases, alerts, outbreaks, laboratory results and notifications.',
  'mon.g.programmes': 'Follow health programmes and campaigns, from vaccination and malaria to maternal and child health.',
  'mon.g.reports': 'Prepare, review and send the reports that facilities and authorities depend on.',
  'mon.g.analytics': 'Turn reports into indicators, maps, forecasts and research, with the limits of the data made clear.',
  'mon.g.community': 'Support community health workers and the households they serve.',
  'mon.g.logistics': 'Keep medicines, vaccines and cold chain equipment available where they are needed.',
  'mon.g.emergencies': 'Coordinate people, tasks and decisions during an emergency.',
  'mon.g.governance': 'Protect people’s rights with consent, privacy and a full audit trail.',
  'mon.g.integrations': 'Exchange information securely with partner systems and registries.',
  'mon.g.administration': 'Manage facilities, areas, code sets, people and their access.',
  'mon.g.operations': 'Keep the platform healthy: backups, monitoring and support.',
} as const;

export type MonitorKey = keyof typeof en;

const fr: Record<MonitorKey, string> = {
  'mon.title': 'Ce que nous surveillons',
  'mon.intro': 'MEDISENTRIA suit toute la chaîne du travail de santé publique : rapports des formations sanitaires et des laboratoires, programmes de lutte contre les maladies et de vaccination, produits de santé, riposte aux épidémies et aux urgences, qualité des données elles-mêmes, ainsi que les règles et approbations qui garantissent leur fiabilité. Tout ce qui suit fait partie de la plateforme.',
  'mon.summary': '{areas} domaines de travail dans {groups} groupes',
  'mon.statAreas': 'Domaines de travail',
  'mon.statGroups': 'Groupes thématiques',
  'mon.figCaption': 'Fig. 1  Les anneaux représentent les niveaux du système de santé. Illustration uniquement.',
  'mon.indexNote': 'Rubriques',
  'mon.jumpTo': 'Aller à un groupe',
  'mon.filterLabel': 'Filtrer par nom ou par sujet',
  'mon.filterHint': 'Par exemple : paludisme, vaccins, stock, audit',
  'mon.filterClear': 'Effacer le filtre',
  'mon.results': 'Domaines affichés : {shown} sur {total}',
  'mon.empty': 'Rien ne correspond à ce filtre. Essayez un mot plus court ou effacez le filtre.',
  'mon.groupCount': '{n} dans ce groupe',
  'mon.noteTitle': 'À savoir',
  'mon.note1': 'Ce que chaque personne peut ouvrir dépend de son rôle et de la zone dont elle est responsable.',
  'mon.note2': 'Cette page n’affiche aucune donnée de santé. Elle décrit seulement ce que couvre la plateforme.',
  'mon.note3': 'MEDISENTRIA est une plateforme pilote qui fonctionne avec des données de test synthétiques.',
  'mon.ctaTitle': 'Prêt à commencer ?',
  'mon.ctaBody': 'Connectez-vous avec le compte de votre organisation pour ouvrir les domaines dont vous êtes responsable.',
  'mon.ctaButton': 'Se connecter',
  'mon.g.surveillance': 'Repérer tôt les menaces sanitaires : cas, alertes, épidémies, résultats de laboratoire et notifications.',
  'mon.g.programmes': 'Suivre les programmes et campagnes de santé, de la vaccination et du paludisme à la santé de la mère et de l’enfant.',
  'mon.g.reports': 'Préparer, examiner et envoyer les rapports dont dépendent les formations sanitaires et les autorités.',
  'mon.g.analytics': 'Transformer les rapports en indicateurs, cartes, prévisions et recherches, en indiquant les limites des données.',
  'mon.g.community': 'Soutenir les agents de santé communautaires et les ménages qu’ils accompagnent.',
  'mon.g.logistics': 'Maintenir la disponibilité des médicaments, des vaccins et des équipements de la chaîne du froid là où ils sont nécessaires.',
  'mon.g.emergencies': 'Coordonner les personnes, les tâches et les décisions pendant une urgence.',
  'mon.g.governance': 'Protéger les droits des personnes grâce au consentement, à la confidentialité et à un journal d’audit complet.',
  'mon.g.integrations': 'Échanger des informations en toute sécurité avec les systèmes et registres partenaires.',
  'mon.g.administration': 'Gérer les formations sanitaires, les zones, les jeux de codes, les personnes et leurs accès.',
  'mon.g.operations': 'Maintenir la plateforme en bon état de fonctionnement : sauvegardes, supervision et assistance.',
};

export const monitorDictionaries: Record<Lang, Record<MonitorKey, string>> = { en, fr };

export function monitorText(lang: Lang, key: MonitorKey, vars?: Record<string, string | number>): string {
  let text = monitorDictionaries[lang][key];
  for (const [k, v] of Object.entries(vars ?? {})) text = text.replace(`{${k}}`, String(v));
  return text;
}
