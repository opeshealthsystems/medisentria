// Content of the public "Platform" page: features by area in plain language. Every line describes something that exists in the
// application (see docs/whitepaper and the pages under src/pages); what is not built is listed separately in NOT_YET.
import type { Bi } from './bi';

const b = (en: string, fr: string): Bi => ({ en, fr });

export interface FeatureGroup { id: string; name: Bi; lead: Bi; features: Bi[] }

export const PLATFORM = {
  title: b('A national health surveillance platform, already built', 'Une plateforme nationale de surveillance sanitaire, déjà construite'),
  lead: b(
    'MEDISENTRIA covers the public health side of a health system: case reporting, outbreak response, disease programmes, laboratories, supplies, official reports and the controls that keep them trustworthy. This page lists what it does, area by area.',
    'MEDISENTRIA couvre le volet santé publique d’un système de santé : déclaration des cas, riposte aux épidémies, programmes de lutte contre les maladies, laboratoires, produits de santé, rapports officiels et contrôles qui en garantissent la fiabilité. Cette page présente ses fonctions, domaine par domaine.',
  ),
  figure: b('Fig. 1  Each ring stands for a level of the health system. Illustration only.', 'Fig. 1  Chaque anneau représente un niveau du système de santé. Illustration uniquement.'),
  listTitle: b('What are the features of the platform?', 'Quelles sont les fonctions de la plateforme ?'),
  listLead: b('Everything in this list is built. Rules, lists and connections are added for each country.', 'Tout ce qui figure dans cette liste est construit. Les règles, les listes et les connexions sont ajoutées pour chaque pays.'),
  jump: b('Feature areas', 'Domaines de fonctions'),
  splitTitle: b('What is built, and what does each country set up?', 'Qu’est-ce qui est construit, et que configure chaque pays ?'),
  splitLead: b('The software holds no medical rules of its own. Your health authority decides them, and the platform applies them and keeps every version.', 'Le logiciel ne contient aucune règle médicale qui lui soit propre. Votre autorité sanitaire fixe ces règles, et la plateforme les applique et conserve chaque version.'),
  builtTitle: b('Built and supplied', 'Construit et fourni'),
  setTitle: b('Set up for each country', 'À configurer pour chaque pays'),
  notTitle: b('What is not available today?', 'Qu’est-ce qui n’est pas disponible aujourd’hui ?'),
  notLead: b('It is better to know this before a procurement than after it.', 'Mieux vaut le savoir avant la passation d’un marché qu’après.'),
};

export const FEATURE_GROUPS: FeatureGroup[] = [
  { id: 'surveillance', name: b('Disease surveillance', 'Surveillance épidémiologique'), lead: b('From a first report to an official notification.', 'Du premier signalement à la notification officielle.'), features: [
    b('Report a suspected case and classify it as suspected, probable or confirmed', 'Signaler un cas présumé et le classer comme suspect, probable ou confirmé'),
    b('Group several reports about one illness so that a person is not counted twice', 'Regrouper plusieurs signalements d’un même épisode de maladie pour ne pas compter une personne deux fois'),
    b('Prepare official disease notifications, with deadlines, receipts and escalation when overdue', 'Préparer les notifications officielles de maladies, avec échéances, accusés de réception et remontée au niveau supérieur en cas de retard'),
    b('Receive laboratory results, have a second person verify them and link them to cases', 'Recevoir les résultats de laboratoire, les faire vérifier par une seconde personne et les relier aux cas'),
    b('Follow resistance to antimicrobial medicines, using verified laboratory results', 'Suivre la résistance aux antimicrobiens à partir de résultats de laboratoire vérifiés'),
    b('Certify and code causes of death with separate people', 'Certifier et coder les causes de décès par des personnes distinctes'),
  ] },
  { id: 'outbreaks', name: b('Outbreaks and emergencies', 'Épidémies et urgences'), lead: b('See a rise in cases, then organise the response in the same place.', 'Repérer une hausse des cas, puis organiser la riposte au même endroit.'), features: [
    b('Compare cases with approved thresholds and draw the epidemic curve', 'Comparer les cas aux seuils approuvés et tracer la courbe épidémique'),
    b('Open an incident, link cases and samples, assign tasks and close with a review', 'Ouvrir un incident, relier cas et échantillons, attribuer des tâches et clore par un bilan'),
    b('Trace contacts, with each tracer seeing only the contacts assigned to them', 'Rechercher les contacts, chaque agent ne voyant que ceux qui lui sont attribués'),
    b('Declare response levels, request resources and record official communications', 'Déclarer les niveaux de riposte, demander des ressources et consigner les communications officielles'),
    b('Join warning signals from people, animals, plants and the environment', 'Réunir les signaux d’alerte venant des personnes, des animaux, des plantes et de l’environnement'),
  ] },
  { id: 'programmes', name: b('Health programmes', 'Programmes de santé'), lead: b('Follow care and coverage for the programmes a ministry runs.', 'Suivre les soins et la couverture des programmes d’un ministère.'), features: [
    b('Malaria, HIV and tuberculosis programmes', 'Programmes de lutte contre le paludisme, le VIH et la tuberculose'),
    b('Neglected tropical diseases and noncommunicable diseases', 'Maladies tropicales négligées et maladies non transmissibles'),
    b('Maternal and newborn health, child health and nutrition', 'Santé de la mère et du nouveau-né, santé et nutrition de l’enfant'),
    b('Household visits and urgent referrals by community health workers', 'Visites à domicile et références urgentes par les agents de santé communautaires'),
    b('Prevention campaigns, from the target population to unused stock', 'Campagnes de prévention, de la population cible au stock non utilisé'),
  ] },
  { id: 'vaccination', name: b('Vaccination', 'Vaccination'), lead: b('From the schedule to the certificate.', 'Du calendrier vaccinal au certificat.'), features: [
    b('Record doses against the approved schedule and see who is due or overdue', 'Enregistrer les doses selon le calendrier approuvé et voir qui doit recevoir une dose ou est en retard'),
    b('Read coverage and dropout', 'Consulter la couverture vaccinale et les taux d’abandon'),
    b('Plan vaccination campaigns with rounds, sites, teams and stock', 'Planifier les campagnes de vaccination avec passages, sites, équipes et stock'),
    b('Report illness after vaccination, with an independent assessment', 'Signaler les manifestations postvaccinales indésirables (MAPI), avec une évaluation indépendante'),
    b('Issue and check signed vaccination certificates (test stage: not valid for travel)', 'Délivrer et vérifier des certificats de vaccination signés (phase d’essai : non valables pour voyager)'),
  ] },
  { id: 'supplies', name: b('Medicines, supplies and cold chain', 'Médicaments, produits de santé et chaîne du froid'), lead: b('Know what is running out, expiring or too warm.', 'Savoir ce qui s’épuise, expire ou se réchauffe.'), features: [
    b('See stock, shortages, days of stock and expiry risk', 'Voir les stocks, les ruptures, les jours de stock et le risque de péremption'),
    b('Request redistribution and reconcile what was received', 'Demander une redistribution et vérifier la concordance des quantités reçues'),
    b('Compare storage temperatures with approved limits and follow each excursion', 'Comparer les températures de stockage aux limites approuvées et suivre chaque écart'),
    b('Report suspected medicine reactions and product quality complaints', 'Signaler les réactions suspectées aux médicaments et les réclamations sur la qualité des produits'),
  ] },
  { id: 'reports', name: b('Dashboards, reports and analysis', 'Tableaux de bord, rapports et analyses'), lead: b('One picture for each level, with its limits shown.', 'Une vue pour chaque niveau, avec ses limites affichées.'), features: [
    b('Dashboards for the country, the region, the district and the facility', 'Tableaux de bord pour le pays, la région, le district et la formation sanitaire'),
    b('Monthly government reports, approved by a second person before they are sent', 'Rapports mensuels officiels, approuvés par une seconde personne avant envoi'),
    b('Facility performance: which reports are due, late or incomplete', 'Performance des formations sanitaires : rapports attendus, en retard ou incomplets'),
    b('Maps of case rates by whole area, never by person or home', 'Cartes des taux de cas par zone entière, jamais par personne ni par domicile'),
    b('Health indicators, population figures and simple forecasts with stated uncertainty', 'Indicateurs de santé, chiffres de population et prévisions simples avec incertitude indiquée'),
    b('Approved grouped figures for named research studies', 'Chiffres regroupés et approuvés pour des études de recherche désignées'),
  ] },
  { id: 'citizens', name: b('Services for citizens', 'Services aux citoyens'), lead: b('A simple web app for families, shown today with invented people.', 'Une application web simple pour les familles, présentée aujourd’hui avec des personnes fictives.'), features: [
    b('See vaccines and certificates for yourself and your children', 'Voir ses vaccins et certificats et ceux de ses enfants'),
    b('Find a health centre and read official health notices', 'Trouver un centre de santé et lire les avis sanitaires officiels'),
    b('Report a health concern and ask for a correction to a record', 'Signaler une préoccupation de santé et demander la correction d’un dossier'),
  ] },
  { id: 'trust', name: b('Privacy, approvals and audit', 'Confidentialité, approbations et audit'), lead: b('Controls that are part of the software, not a policy on paper.', 'Des contrôles intégrés au logiciel, et non une simple politique sur papier.'), features: [
    b('Access by named person, role, place, purpose and dates', 'Accès par personne désignée, rôle, lieu, finalité et dates'),
    b('A second person approves sensitive decisions', 'Une seconde personne approuve les décisions sensibles'),
    b('A linked audit trail that shows if an old entry was altered', 'Un journal d’audit chaîné qui permet de voir si une ancienne entrée a été modifiée'),
    b('Small numbers withheld, and missing data shown as missing, never as zero', 'Petits effectifs masqués, et données manquantes affichées comme telles, jamais comme zéro'),
    b('Records of lawful purposes, consent references, retention and rights requests', 'Registre des finalités licites, des références de consentement, de la conservation et des demandes d’exercice des droits'),
  ] },
  { id: 'connections', name: b('Connections and standards', 'Connexions et normes'), lead: b('Works beside the systems you already have.', 'Fonctionne à côté de vos systèmes existants.'), features: [
    b('Monthly reporting to DHIS2, tested against a stand-in server', 'Rapports mensuels vers DHIS2, testés avec un serveur de substitution'),
    b('Direct disease notification to an authority, switched on only by agreement', 'Notification directe des maladies à une autorité, activée uniquement sur accord'),
    b('Import and format checks for ICD-10, ICD-11, LOINC, SNOMED CT, ATC, CVX and RxNorm code lists', 'Import et contrôle de format des listes CIM-10, CIM-11, LOINC, SNOMED CT, ATC, CVX et RxNorm'),
    b('Sign-in through the OpenID Connect standard', 'Connexion par la norme OpenID Connect'),
    b('Birth and death notices prepared for the civil registry', 'Notifications de naissance et de décès préparées pour l’état civil'),
    b('A developer portal with a test area and approved live access', 'Un portail développeur avec espace de test et accès réel approuvé'),
  ] },
  { id: 'administration', name: b('Administration and operations', 'Administration et exploitation'), lead: b('Tools for the team that runs the platform.', 'Des outils pour l’équipe qui exploite la plateforme.'), features: [
    b('Registers of areas, facilities, organisations and health workers', 'Registres des zones, des formations sanitaires, des organisations et des personnels de santé'),
    b('Lists loaded from templates, checked row by row and reviewed', 'Listes chargées à partir de modèles, contrôlées ligne par ligne et relues'),
    b('Forms, approval steps, documents and message templates', 'Formulaires, étapes d’approbation, documents et modèles de messages'),
    b('Guided installation, encrypted daily backups and a weekly restore test', 'Installation guidée, sauvegardes chiffrées quotidiennes et test de restauration hebdomadaire'),
    b('Service incidents and support cases, with time-limited support access', 'Incidents de service et demandes d’assistance, avec accès d’assistance limité dans le temps'),
  ] },
];

export const BUILT: Bi[] = [
  b('The application, its screens and its four levels of dashboards', 'L’application, ses écrans et ses quatre niveaux de tableaux de bord'),
  b('Roles, time-limited access and second-person approval', 'Les rôles, l’accès limité dans le temps et l’approbation par une seconde personne'),
  b('Tools to enter, approve and keep versions of every rule and form', 'Les outils pour saisir et approuver chaque règle et formulaire et en conserver les versions'),
  b('The installer, backups, restore tests and update procedure', 'L’installateur, les sauvegardes, les tests de restauration et la procédure de mise à jour'),
];
export const COUNTRY_SETS: Bi[] = [
  b('Case definitions, alert thresholds and the vaccine schedule', 'Les définitions de cas, les seuils d’alerte et le calendrier vaccinal'),
  b('Areas, facilities, staff and population figures', 'Les zones, les formations sanitaires, le personnel et les chiffres de population'),
  b('Named administrators, approvers and support contacts', 'Les administrateurs, les approbateurs et les contacts d’assistance désignés'),
  b('Addresses, keys and agreements for each connected system', 'Les adresses, les clés et les accords de chaque système connecté'),
];
export const NOT_YET: Bi[] = [
  b('A live connection to a real national system. Connections are proven only against stand-ins so far.', 'Une connexion active à un vrai système national. Les connexions ne sont éprouvées à ce jour qu’avec des systèmes de substitution.'),
  b('An HL7 FHIR interface for exchanging health records. It is in the development plan.', 'Une interface HL7 FHIR pour l’échange de dossiers de santé. Elle figure dans le plan de développement.'),
  b('A complete field application for work without a connection, and direct links to temperature sensors.', 'Une application de terrain complète pour le travail sans connexion, et des liaisons directes avec les capteurs de température.'),
  b('Text message and e-mail delivery. No provider is connected.', 'L’envoi de SMS et de courriels. Aucun fournisseur n’est connecté.'),
  b('Drug efficacy and mosquito surveillance data for malaria, which need a research authority.', 'Les données sur l’efficacité des médicaments et la surveillance des moustiques pour le paludisme, qui exigent une autorité de recherche.'),
  b('Patient care records, billing and insurance. These belong to other systems.', 'Les dossiers de soins, la facturation et l’assurance. Ils relèvent d’autres systèmes.'),
];
