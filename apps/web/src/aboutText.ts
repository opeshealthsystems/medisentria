// Text for the public About page. English is the reference; French is typed against it. No module codes, no invented facts:
// everything here is grounded in the project handoff (pilot, synthetic data, release approvals open).
import type { Lang } from './i18n';

const en = {
  'about.title': 'About MEDISENTRIA',
  'about.lead': 'MEDISENTRIA is a national platform for health intelligence and surveillance. It helps health authorities see threats to public health early and act on them together.',

  'about.figCaption': 'Fig. 1  A paired strand: two sources checked against each other. Illustration only.',
  'about.problemTitle': 'The problem it solves',
  'about.problemBody1': 'Health information is often scattered: reports sit in different systems, arrive late, or are counted in different ways. That makes it hard to see an outbreak forming or to know whether the picture is complete.',
  'about.problemBody2': 'MEDISENTRIA brings those reports together, checks them against clear rules, and shows each team the part of the picture it is responsible for.',

  'about.roleTitle': 'What it does for each level',
  'about.fieldTitle': 'In the field',
  'about.field1': 'Facilities and community health workers send their reports in one place and see what has been received.',
  'about.field2': 'Clear checks tell them straight away if something needs correcting.',
  'about.field3': 'Requests and follow-up tasks reach the right person.',
  'about.ministryTitle': 'At district, region and national level',
  'about.ministry1': 'Reviewers see reports by area and period, with how complete the data is.',
  'about.ministry2': 'Alerts point to where unusual patterns need attention.',
  'about.ministry3': 'Teams coordinate the response and record the outcome.',

  'about.principlesTitle': 'Principles',
  'about.principlesIntro': 'These rules shape how the platform is built and used.',
  'about.p1Title': 'Protected by default',
  'about.p1Body': 'Each person sees only the areas and actions their role allows. The system checks this on every request.',
  'about.p2Title': 'One national picture',
  'about.p2Body': 'Facility, district, region and country views come from the same reports, so everyone works from the same figures.',
  'about.p3Title': 'Every action recorded',
  'about.p3Body': 'Important actions are written to an audit trail, and sensitive decisions need approval from a second person.',
  'about.p4Title': 'English and French, equally',
  'about.p4Body': 'Every page is available in both languages with the same care.',
  'about.p5Title': 'Works with existing systems',
  'about.p5Body': 'Other health systems connect through secured, documented connections. The platform does not replace them.',

  'about.flowTitle': 'How a report moves',
  'about.flow1Title': 'Report',
  'about.flow1Body': 'A facility, laboratory or community health worker sends a report.',
  'about.flow2Title': 'Check',
  'about.flow2Body': 'The report is validated and reviewed before it counts.',
  'about.flow3Title': 'Alert',
  'about.flow3Body': 'Dashboards and alerts show where attention is needed.',
  'about.flow4Title': 'Respond',
  'about.flow4Body': 'Teams assign tasks, track progress and record the outcome.',

  'about.statusTitle': 'Where things stand',
  'about.statusBody': 'MEDISENTRIA is a pilot. It runs on synthetic test data only, with no real patient information. It has not yet been approved for national release, and the release approvals are still open.',
  'about.statusNote': 'This page will be updated as that changes.',

  'about.moreTitle': 'Keep reading',
  'about.moreMonitor': 'What we monitor',
  'about.moreMonitorBody': 'The diseases, programmes and services the platform covers.',
  'about.moreWho': 'Who it is for',
  'about.moreWhoBody': 'The people and teams who use it, and what each can do.',
  'about.ctaTitle': 'Already have an account?',
  'about.ctaBody': 'Sign in with the account issued by your organisation.',
} as const;

export type AboutKey = keyof typeof en;

const fr: Record<AboutKey, string> = {
  'about.title': 'À propos de MEDISENTRIA',
  'about.lead': 'MEDISENTRIA est une plateforme nationale de veille et de surveillance sanitaires. Elle aide les autorités de santé à repérer tôt les menaces pour la santé publique et à agir ensemble.',

  'about.figCaption': 'Fig. 1  Un brin apparié : deux sources qui se vérifient l’une l’autre. Illustration uniquement.',
  'about.problemTitle': 'Le problème qu’elle résout',
  'about.problemBody1': 'L’information sanitaire est souvent dispersée : les rapports se trouvent dans des systèmes différents, arrivent en retard ou sont comptés de manières différentes. Il est alors difficile de voir une épidémie se former ou de savoir si la vue d’ensemble est complète.',
  'about.problemBody2': 'MEDISENTRIA rassemble ces rapports, les vérifie selon des règles claires et montre à chaque équipe la partie de cette vue d’ensemble dont elle est responsable.',

  'about.roleTitle': 'Ce qu’elle apporte à chaque niveau',
  'about.fieldTitle': 'Sur le terrain',
  'about.field1': 'Les formations sanitaires et les agents de santé communautaires envoient leurs rapports au même endroit et voient ce qui a été reçu.',
  'about.field2': 'Des contrôles clairs leur signalent aussitôt si une correction est nécessaire.',
  'about.field3': 'Les demandes et les tâches de suivi parviennent à la bonne personne.',
  'about.ministryTitle': 'Au niveau du district, de la région et du pays',
  'about.ministry1': 'Les réviseurs voient les rapports par zone et par période, avec le niveau de complétude des données.',
  'about.ministry2': 'Les alertes signalent où des évolutions inhabituelles appellent une attention particulière.',
  'about.ministry3': 'Les équipes coordonnent la riposte et consignent le résultat.',

  'about.principlesTitle': 'Principes',
  'about.principlesIntro': 'Ces règles guident la conception et l’usage de la plateforme.',
  'about.p1Title': 'Protection par défaut',
  'about.p1Body': 'Chaque personne ne voit que les zones et les actions que son rôle autorise. Le système le vérifie à chaque requête.',
  'about.p2Title': 'Une vue nationale unique',
  'about.p2Body': 'Les vues par formation sanitaire, district, région et pays reposent sur les mêmes rapports : tout le monde travaille avec les mêmes chiffres.',
  'about.p3Title': 'Chaque action consignée',
  'about.p3Body': 'Les actions importantes sont inscrites dans un journal d’audit, et les décisions sensibles exigent l’approbation d’une seconde personne.',
  'about.p4Title': 'Français et anglais, à égalité',
  'about.p4Body': 'Chaque page existe dans les deux langues, avec le même soin.',
  'about.p5Title': 'Compatible avec l’existant',
  'about.p5Body': 'Les autres systèmes de santé se connectent par des liaisons sécurisées et documentées. La plateforme ne les remplace pas.',

  'about.flowTitle': 'Le trajet d’un rapport',
  'about.flow1Title': 'Déclarer',
  'about.flow1Body': 'Une formation sanitaire, un laboratoire ou un agent de santé communautaire envoie un rapport.',
  'about.flow2Title': 'Vérifier',
  'about.flow2Body': 'Le rapport est validé et examiné avant d’être pris en compte.',
  'about.flow3Title': 'Alerter',
  'about.flow3Body': 'Les tableaux de bord et les alertes montrent où porter l’attention.',
  'about.flow4Title': 'Riposter',
  'about.flow4Body': 'Les équipes attribuent des tâches, suivent l’avancement et consignent le résultat.',

  'about.statusTitle': 'Où en sont les choses',
  'about.statusBody': 'MEDISENTRIA est une plateforme pilote. Elle fonctionne uniquement avec des données de test synthétiques, sans aucune information réelle sur des patients. Elle n’a pas encore été approuvée pour un déploiement national, et les approbations nécessaires restent à obtenir.',
  'about.statusNote': 'Cette page sera mise à jour à mesure que la situation évolue.',

  'about.moreTitle': 'Pour aller plus loin',
  'about.moreMonitor': 'Ce que nous surveillons',
  'about.moreMonitorBody': 'Les maladies, programmes et services couverts par la plateforme.',
  'about.moreWho': 'À qui s’adresse la plateforme',
  'about.moreWhoBody': 'Les personnes et les équipes qui l’utilisent, et ce que chacune peut faire.',
  'about.ctaTitle': 'Vous avez déjà un compte ?',
  'about.ctaBody': 'Connectez-vous avec le compte fourni par votre organisation.',
};

export const aboutDictionaries: Record<Lang, Record<AboutKey, string>> = { en, fr };
export const aboutText = (lang: Lang, key: AboutKey): string => aboutDictionaries[lang][key];
