// Content of the public "For countries" page. No customer, duration, price or approval is claimed: none exists yet.
import type { Bi } from './bi';

const b = (en: string, fr: string): Bi => ({ en, fr });
export interface Item { name: Bi; body: Bi }

export const COUNTRIES = {
  title: b('Launch your own national health surveillance platform', 'Lancez votre propre plateforme nationale de surveillance sanitaire'),
  lead: b(
    'You do not have to start from an empty page. MEDISENTRIA is built and demonstrable, ready to be configured and deployed with you, in your country and under your authority. It is for governments, public health institutes, regional bodies and health organisations.',
    'Vous n’avez pas à partir d’une page blanche. MEDISENTRIA est déjà construite et peut être présentée en démonstration ; elle est prête à être configurée et déployée avec vous, dans votre pays et sous votre autorité. Elle s’adresse aux gouvernements, aux instituts de santé publique, aux organismes régionaux et aux organisations de santé.',
  ),
  figure: b('Fig. 1  One sweep across every level of a health system. Illustration only.', 'Fig. 1  Un balayage de tous les niveaux d’un système de santé. Illustration uniquement.'),
  talk: b('Start a conversation', 'Engager la discussion'),
  seeLicences: b('Compare licences', 'Comparer les licences'),
  seePlatform: b('See every feature', 'Voir toutes les fonctions'),
  seeDiseases: b('See diseases and outbreaks', 'Voir les maladies et les épidémies'),
  signIn: b('Sign in', 'Se connecter'),
  problemTitle: b('Why do countries need a national surveillance platform?', 'Pourquoi un pays a-t-il besoin d’une plateforme nationale de surveillance ?'),
  problemLead: b('Because an outbreak grows while reports are still scattered. Four weaknesses commonly break the chain between a health worker’s report and a response.', 'Parce qu’une épidémie progresse pendant que les rapports restent dispersés. Quatre faiblesses rompent souvent la chaîne entre le signalement d’un soignant et la riposte.'),
  getTitle: b('What does your country get?', 'Que reçoit votre pays ?'),
  getLead: b('A working platform and the help to make it yours.', 'Une plateforme qui fonctionne et l’accompagnement pour vous l’approprier.'),
  stepsTitle: b('How does a national deployment work?', 'Comment se déroule un déploiement national ?'),
  stepsLead: b('Six steps, in this order. Dates are agreed with you, because the later steps depend on your own decisions.', 'Six étapes, dans cet ordre. Les dates sont convenues avec vous, car les étapes ultérieures dépendent de vos propres décisions.'),
  gateTitle: b('Your approval comes before live use', 'Votre approbation précède toute mise en service'),
  gate: b('No real patient information is entered until your country has completed its own acceptance tests, security review and legal approval. MEDISENTRIA runs today as a pilot with invented data, and no national approval has been recorded.', 'Aucune information réelle sur des patients n’est saisie avant que votre pays ait achevé ses propres tests de recette, son examen de sécurité et sa validation juridique. MEDISENTRIA fonctionne aujourd’hui comme plateforme pilote avec des données fictives, et aucune approbation nationale n’a été enregistrée.'),
  controlTitle: b('What does your country keep control of?', 'Sur quoi votre pays garde-t-il la maîtrise ?'),
  controlLead: b('Everything that makes it a national system.', 'Tout ce qui en fait un système national.'),
  licenceTitle: b('Which licence options are open to you?', 'Quelles options de licence s’offrent à vous ?'),
  licenceLead: b('You can take the right to run the platform, access to its source code, or rights in the intellectual property. Final terms are agreed in writing.', 'Vous pouvez obtenir le droit d’utiliser la plateforme, l’accès à son code source, ou des droits sur la propriété intellectuelle. Les conditions définitives sont convenues par écrit.'),
};

export const PROBLEMS: Item[] = [
  { name: b('Information is scattered', 'L’information est dispersée'), body: b('Facilities, laboratories and programmes report in different formats, so nobody holds the whole picture.', 'Les formations sanitaires, les laboratoires et les programmes transmettent leurs données dans des formats différents ; personne n’a de vue d’ensemble.') },
  { name: b('Silence looks like good news', 'Le silence passe pour une bonne nouvelle'), body: b('A missing report can look like zero cases. The weakest reporting areas then seem the healthiest.', 'Un rapport manquant peut ressembler à zéro cas. Les zones qui transmettent le moins semblent alors les plus saines.') },
  { name: b('Rules differ from place to place', 'Les règles varient d’un lieu à l’autre'), body: b('Totals mean little when a case is counted differently in each district or month.', 'Les totaux n’ont guère de sens quand un cas est compté différemment selon le district ou le mois.') },
  { name: b('Response is hard to follow', 'La riposte est difficile à suivre'), body: b('When tasks live in calls and messages, it is hard to know who is doing what.', 'Quand les tâches passent par des appels et des messages, il est difficile de savoir qui fait quoi.') },
];

export const RECEIVES: Item[] = [
  { name: b('A built application', 'Une application déjà construite'), body: b('Surveillance, outbreak response, disease programmes, vaccination, supplies, reports and dashboards, in English and French.', 'Surveillance, riposte aux épidémies, programmes de lutte contre les maladies, vaccination, produits de santé, rapports et tableaux de bord, en anglais et en français.') },
  { name: b('Your country’s configuration', 'La configuration de votre pays'), body: b('Your areas, facilities, currency, time zone, legal references and health rules, without changing the software.', 'Vos zones, formations sanitaires, monnaie, fuseau horaire, références juridiques et règles sanitaires, sans modifier le logiciel.') },
  { name: b('Installation where you decide', 'Une installation là où vous le décidez'), body: b('A guided installer, a sign-in service, encrypted backups and restore tests, on the servers you approve.', 'Un installateur guidé, un service de connexion, des sauvegardes chiffrées et des tests de restauration, sur les serveurs que vous approuvez.') },
  { name: b('People who can run it', 'Des équipes capables de l’exploiter'), body: b('Training and written guides for your administrators and operators, within the scope agreed.', 'Une formation et des guides écrits pour vos administrateurs et exploitants, dans le périmètre convenu.') },
];

export const STEPS: Item[] = [
  { name: b('Discovery', 'Cadrage'), body: b('We show the platform with invented data. Together we agree the first diseases, districts and features, and who will own each decision.', 'Nous présentons la plateforme avec des données fictives. Nous convenons ensemble des premières maladies, des premiers districts et fonctions, et du responsable de chaque décision.') },
  { name: b('Country configuration', 'Configuration du pays'), body: b('Your health authority supplies official case definitions, thresholds, vaccine schedule and reporting calendar. They are entered and approved by your own people.', 'Votre autorité sanitaire fournit, dans leur version officielle, les définitions de cas, les seuils, le calendrier vaccinal et le calendrier de transmission des rapports. Vos propres équipes les saisissent et les approuvent.') },
  { name: b('Hosting in your country', 'Hébergement dans votre pays'), body: b('The platform is installed on servers you approve. National scale adds a second recovery site, with load and recovery tests.', 'La plateforme est installée sur les serveurs que vous approuvez. Le passage à l’échelle nationale ajoute un second site de secours, avec tests de charge et de reprise.') },
  { name: b('Data and connections', 'Données et connexions'), body: b('Facilities, health workers, population and stock lists are loaded from templates and checked row by row. Past case records and links to your systems are studied case by case.', 'Les listes de formations sanitaires, de personnels, de population et de stock sont chargées à partir de modèles et contrôlées ligne par ligne. Les anciens dossiers de cas et les liaisons avec vos systèmes sont étudiés au cas par cas.') },
  { name: b('Training and approval', 'Formation et approbation'), body: b('Administrators, approvers and first users are trained. Your country carries out its acceptance, security and legal reviews and records each decision.', 'Les administrateurs, les approbateurs et les premiers utilisateurs sont formés. Votre pays mène sa recette et ses examens de sécurité et juridique, et consigne chaque décision.') },
  { name: b('First use and handover', 'Première utilisation et transfert'), body: b('Live use begins with a small, supervised group and widens after review. Operation passes to your team, with support as agreed.', 'L’usage réel commence avec un petit groupe encadré et s’élargit après bilan. L’exploitation passe à votre équipe, avec l’assistance convenue.') },
];

export const CONTROLS: Item[] = [
  { name: b('Health data', 'Les données de santé'), body: b('The organisation you name is legally responsible for the data and decides who may use it.', 'L’organisme que vous désignez est légalement responsable des données et décide qui peut les utiliser.') },
  { name: b('Health rules', 'Les règles sanitaires'), body: b('Your authority sets what counts as a case, when to notify and when to raise an alert.', 'Votre autorité fixe ce qu’est un cas, quand notifier et quand donner l’alerte.') },
  { name: b('Hosting and backups', 'L’hébergement et les sauvegardes'), body: b('You choose the servers and the permitted backup locations.', 'Vous choisissez les serveurs et les lieux de sauvegarde autorisés.') },
  { name: b('Access', 'Les accès'), body: b('Your administrators grant and withdraw access. Support access has a named scope and ends.', 'Vos administrateurs accordent et retirent les accès. L’accès d’assistance a un périmètre défini et prend fin.') },
  { name: b('Official statements', 'Les déclarations officielles'), body: b('Only your authorised reviewer can confirm an outbreak or release an official report.', 'Seul votre réviseur habilité peut confirmer une épidémie ou publier un rapport officiel.') },
];
