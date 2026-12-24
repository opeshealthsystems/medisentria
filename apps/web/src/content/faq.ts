// Questions and answers shown on the public pages, and the single source for their structured data. Each answer starts with a
// direct reply in its first sentence. Plain text only (no markup). Facts come from the repository and the white paper of
// 23 December 2026; licence wording describes options for discussion, never terms.
import type { Bi } from './bi';

export interface FaqEntry { q: Bi; a: Bi }
export type FaqPath = '/for-countries' | '/licensing' | '/platform' | '/what-we-monitor';

export const FAQ: Record<FaqPath, FaqEntry[]> = {
  '/for-countries': [
    {
      q: { en: 'Is the platform already built?', fr: 'La plateforme est-elle déjà construite ?' },
      a: {
        en: 'Yes, the platform is built and you can try it today in a demonstration with invented data. It is then configured with your areas, facilities, health rules and connections. It must pass your own acceptance, security and legal approval before any real patient information is entered.',
        fr: 'Oui, la plateforme est construite et vous pouvez l’essayer dès aujourd’hui dans une démonstration aux données fictives. Elle est ensuite configurée avec vos zones, vos formations sanitaires, vos règles sanitaires et vos connexions. Elle doit satisfaire à vos propres tests de recette, à votre examen de sécurité et à votre validation juridique avant toute saisie d’informations réelles sur des patients.',
      },
    },
    {
      q: { en: 'Can the platform be hosted inside our country?', fr: 'La plateforme peut-elle être hébergée dans notre pays ?' },
      a: {
        en: 'Yes, it is designed to run on servers you choose, including servers inside your country. The installation package covers a single server. A second recovery site, alarms and load tests are planned with you and tested on your hosting before national use.',
        fr: 'Oui, elle est conçue pour fonctionner sur les serveurs que vous choisissez, y compris dans votre pays. Le paquet d’installation couvre un serveur unique. Un second site de secours, les alarmes et les tests de charge sont prévus avec vous et vérifiés sur votre hébergement avant un usage national.',
      },
    },
    {
      q: { en: 'Who owns and controls the health data?', fr: 'À qui appartiennent les données de santé et qui les contrôle ?' },
      a: {
        en: 'The health data stays under the control of your country and the organisation you name as legally responsible for it. A software licence does not give Opes Health Systems any right to that data. Who may see what, and for how long support staff may have access, is approved by your own people.',
        fr: 'Les données de santé restent sous le contrôle de votre pays et de l’organisme que vous désignez comme légalement responsable de ces données. Une licence logicielle ne donne à Opes Health Systems aucun droit sur ces données. Qui peut voir quoi, et pendant combien de temps l’assistance peut avoir accès, est approuvé par vos propres équipes.',
      },
    },
    {
      q: { en: 'How long does a national deployment take?', fr: 'Combien de temps prend un déploiement national ?' },
      a: {
        en: 'It depends on your country, so we do not publish a standard duration. The main factors are how soon official health rules and lists are available, how many systems must be connected, and how your approvals are organised. A timetable is agreed after the discovery step.',
        fr: 'Cela dépend de votre pays, c’est pourquoi nous ne publions pas de durée standard. Les principaux facteurs sont la disponibilité des règles et listes sanitaires officielles, le nombre de systèmes à connecter et l’organisation de vos approbations. Un calendrier est convenu après l’étape de cadrage.',
      },
    },
    {
      q: { en: 'Does it replace DHIS2 or our hospital systems?', fr: 'Remplace-t-elle DHIS2 ou nos systèmes hospitaliers ?' },
      a: {
        en: 'No, it works beside them. Hospital and clinic systems stay the record of patient care, and DHIS2 stays the home of routine statistics. The platform can send approved monthly totals to DHIS2. That connection is built and tested against a stand-in server, and must be tried with your own DHIS2 before use.',
        fr: 'Non, elle fonctionne à côté d’eux. Les systèmes des hôpitaux et des centres de santé restent le dossier de soins, et DHIS2 reste la base des statistiques de routine. La plateforme peut envoyer à DHIS2 des totaux mensuels approuvés. Cette connexion est construite et testée avec un serveur de substitution ; elle doit être essayée avec votre propre DHIS2 avant usage.',
      },
    },
    {
      q: { en: 'Is the platform already in national use?', fr: 'La plateforme est-elle déjà utilisée à l’échelle nationale ?' },
      a: {
        en: 'No, it runs today as a pilot with invented data and has not yet been approved for national release. We say this plainly so that you can plan your own testing and approvals from the start.',
        fr: 'Non, elle fonctionne aujourd’hui comme plateforme pilote avec des données fictives et n’a pas encore été approuvée pour un déploiement national. Nous le disons clairement afin que vous puissiez prévoir vos propres tests et approbations dès le départ.',
      },
    },
    {
      q: { en: 'Can our country obtain the intellectual property?', fr: 'Notre pays peut-il obtenir la propriété intellectuelle ?' },
      a: {
        en: 'An intellectual property licence or transfer can be discussed for the parts that belong to Opes Health Systems. The parts concerned are identified and confirmed by legal review before any contract. Open-source and other third-party parts keep their own licences and cannot be transferred.',
        fr: 'Une licence ou une cession de propriété intellectuelle peut être discutée pour les parties qui appartiennent à Opes Health Systems. Les parties concernées sont identifiées et confirmées par un examen juridique avant tout contrat. Les composants libres et les autres composants de tiers conservent leurs propres licences et ne peuvent pas être cédés.',
      },
    },
  ],
  '/licensing': [
    {
      q: { en: 'Which licence suits a ministry of health?', fr: 'Quelle licence convient à un ministère de la santé ?' },
      a: {
        en: 'A national deployment licence is the usual starting point for a ministry of health. It covers one country. If your own engineers must be able to change the software, discuss a source-code licence. If the State must hold wider rights, discuss an intellectual property licence or transfer.',
        fr: 'Une licence de déploiement national est le point de départ habituel pour un ministère de la santé. Elle couvre un pays. Si vos propres ingénieurs doivent pouvoir modifier le logiciel, il convient d’envisager une licence de code source. Si l’État doit détenir des droits plus larges, une licence ou une cession de propriété intellectuelle peut être discutée.',
      },
    },
    {
      q: { en: 'What is the difference between an IP licence and an IP transfer?', fr: 'Quelle est la différence entre une licence et une cession de propriété intellectuelle ?' },
      a: {
        en: 'An IP licence gives you agreed rights without transferring ownership, while an IP transfer passes ownership of agreed parts to you. Either can apply only to the parts that belong to Opes Health Systems. Those parts are identified and confirmed by legal review before any contract.',
        fr: 'Une licence de propriété intellectuelle vous donne des droits convenus sans transférer la propriété, tandis qu’une cession vous transmet la propriété des parties convenues. Les deux ne peuvent porter que sur les parties qui appartiennent à Opes Health Systems. Ces parties sont identifiées et confirmées par un examen juridique avant tout contrat.',
      },
    },
    {
      q: { en: 'Are open-source components included in the licence?', fr: 'Les composants libres sont-ils inclus dans la licence ?' },
      a: {
        en: 'They are supplied with the platform, but each keeps its own licence. Examples are the PostgreSQL database, the Spring Boot framework, the React library, the nginx web server and the optional Keycloak sign-in service. No agreement with us changes those licences or makes you the owner of those parts.',
        fr: 'Ils sont fournis avec la plateforme, mais chacun conserve sa propre licence. Exemples : la base de données PostgreSQL, le cadre Spring Boot, la bibliothèque React, le serveur web nginx et le service de connexion facultatif Keycloak. Aucun accord avec nous ne modifie ces licences ni ne vous rend propriétaire de ces composants.',
      },
    },
    {
      q: { en: 'Are medical code lists such as SNOMED CT included?', fr: 'Les listes de codes médicaux comme SNOMED CT sont-elles incluses ?' },
      a: {
        en: 'No, the code lists themselves are not supplied. The platform can import and check lists such as ICD-10, ICD-11, LOINC and SNOMED CT. Some of them need a licence from their publisher, which your country obtains.',
        fr: 'Non, les listes de codes elles-mêmes ne sont pas fournies. La plateforme peut importer et contrôler des listes comme la CIM-10, la CIM-11, LOINC et SNOMED CT. Certaines exigent une licence de leur éditeur, qu’il appartient à votre pays d’obtenir.',
      },
    },
    {
      q: { en: 'How much does a licence cost?', fr: 'Combien coûte une licence ?' },
      a: {
        en: 'There is no public price list, because the cost depends on the scope you choose. Scope means the rights, the number of countries or organisations, the hosting, the connections, the training and the support. It is set out in a written proposal.',
        fr: 'Il n’existe pas de tarif public, car le coût dépend du périmètre choisi : les droits, le nombre de pays ou d’organisations, l’hébergement, les connexions, la formation et l’assistance. Il est présenté dans une proposition écrite.',
      },
    },
    {
      q: { en: 'What happens to disease reporting if a subscription ends?', fr: 'Que deviennent les notifications de maladies si un abonnement prend fin ?' },
      a: {
        en: 'Statutory reporting, disease notification and urgent alerts are never blocked by the subscription settings in the software. They are built as protected functions that no plan can switch off. Your contract sets out what else applies when an agreement ends.',
        fr: 'Les rapports obligatoires, la notification des maladies et les alertes urgentes ne sont jamais bloqués par les réglages d’abonnement du logiciel. Ce sont des fonctions protégées qu’aucune formule ne peut désactiver. Votre contrat précise les autres dispositions applicables en cas de fin d’accord.',
      },
    },
  ],
  '/platform': [
    {
      q: { en: 'What does the platform do?', fr: 'Que fait la plateforme ?' },
      a: {
        en: 'It follows a health report through five steps: report, check, count, alert and respond. Around that core it supports disease and vaccination programmes, laboratory results, supplies, emergency coordination, official reporting and analysis.',
        fr: 'Elle suit un rapport sanitaire en cinq étapes : déclarer, vérifier, compter, alerter et riposter. Autour de ce noyau, elle soutient les programmes de lutte contre les maladies et de vaccination, les résultats de laboratoire, les produits de santé, la coordination des urgences, les rapports officiels et l’analyse.',
      },
    },
    {
      q: { en: 'Which languages does it support?', fr: 'Quelles langues sont prises en charge ?' },
      a: {
        en: 'It is supplied in English and French. National terms are reviewed with each country. Other languages are part of the development plan and are not available today.',
        fr: 'Elle est fournie en anglais et en français. Les termes nationaux sont revus avec chaque pays. D’autres langues figurent dans le plan de développement et ne sont pas disponibles aujourd’hui.',
      },
    },
    {
      q: { en: 'Can we start with only some of the features?', fr: 'Peut-on commencer avec une partie des fonctions seulement ?' },
      a: {
        en: 'Yes, and we recommend it. Most countries would begin with case reporting, notifications, malaria, immunisation, government reporting and the national dashboard, then open other areas when their teams and rules are ready.',
        fr: 'Oui, et nous le recommandons. La plupart des pays commenceraient par la déclaration des cas, les notifications, le paludisme, la vaccination, les rapports officiels et le tableau de bord national, puis ouvriraient les autres domaines lorsque leurs équipes et leurs règles seraient prêtes.',
      },
    },
    {
      q: { en: 'How does the platform protect personal information?', fr: 'Comment la plateforme protège-t-elle les informations personnelles ?' },
      a: {
        en: 'Nobody has access until a named grant is approved by a second person. The server checks that grant on every request, small numbers are withheld in grouped figures, and important actions are written to a history that shows if it has been altered. Your country still carries out its own security test and legal review.',
        fr: 'Personne n’a accès tant qu’une autorisation nominative n’a pas été approuvée par une seconde personne. Le serveur vérifie cette autorisation à chaque requête, les petits effectifs sont masqués dans les chiffres regroupés, et les actions importantes sont inscrites dans un historique qui permet de voir s’il a été modifié. Votre pays effectue néanmoins son propre test de sécurité et son examen juridique.',
      },
    },
    {
      q: { en: 'Does it work without an internet connection?', fr: 'Fonctionne-t-elle sans connexion internet ?' },
      a: {
        en: 'Partly today. A demonstration Android app keeps a case report on the phone until the health worker is connected again and chooses to send it. The platform can also receive queued records from approved devices and resolve conflicts. A complete field application for work without a connection is still in the development plan.',
        fr: 'En partie aujourd’hui. Une application Android de démonstration garde une déclaration de cas sur le téléphone jusqu’à ce que l’agent de santé retrouve une connexion et choisisse de l’envoyer. La plateforme peut aussi recevoir les données mises en attente par des appareils approuvés et résoudre les conflits. Une application de terrain complète pour le travail sans connexion reste prévue dans le plan de développement.',
      },
    },
  ],
  '/what-we-monitor': [
    {
      q: { en: 'Which diseases can the platform monitor?', fr: 'Quelles maladies la plateforme peut-elle surveiller ?' },
      a: {
        en: 'It can monitor any human condition that has an official code, once your health authority has approved its reporting rule. Malaria, HIV, tuberculosis, neglected tropical diseases and noncommunicable diseases also have their own programme area. There is no fixed list built into the software.',
        fr: 'Elle peut surveiller toute affection humaine dotée d’un code officiel, dès que votre autorité sanitaire a approuvé sa règle de déclaration. Le paludisme, le VIH, la tuberculose, les maladies tropicales négligées et les maladies non transmissibles ont en outre leur propre espace de programme. Aucune liste figée n’est intégrée au logiciel.',
      },
    },
    {
      q: { en: 'Can it detect an outbreak automatically?', fr: 'Peut-elle détecter une épidémie automatiquement ?' },
      a: {
        en: 'It can signal that cases have passed an approved threshold, but only an authorised person can confirm an outbreak. An epidemiologist runs the check. If too few facilities have reported, the result is “inconclusive”, never “no outbreak”.',
        fr: 'Elle peut signaler que les cas dépassent un seuil approuvé, mais seule une personne autorisée peut confirmer une épidémie. Un épidémiologiste lance le contrôle. Si trop peu de formations sanitaires ont transmis leurs données, le résultat est « non concluant », jamais « pas d’épidémie ».',
      },
    },
    {
      q: { en: 'Does it cover animal, plant and environmental health?', fr: 'Couvre-t-elle la santé animale, végétale et environnementale ?' },
      a: {
        en: 'Yes, as warning signals. Staff can record signs such as unusual animal deaths, crop disease or unsafe water, and refer them to the responsible service. It is not a full veterinary, plant health or environmental management system.',
        fr: 'Oui, sous forme de signaux d’alerte. Le personnel peut enregistrer des signes comme une mortalité animale inhabituelle, une maladie des cultures ou une eau insalubre, et les transmettre au service compétent. Ce n’est pas un système complet de gestion vétérinaire, phytosanitaire ou environnementale.',
      },
    },
    {
      q: { en: 'Can we add a new disease ourselves?', fr: 'Pouvons-nous ajouter nous-mêmes une nouvelle maladie ?' },
      a: {
        en: 'Yes, your authorised staff can add one without changing the software. One person proposes the rule that says what counts as a case and how soon it must be notified, and another person approves it.',
        fr: 'Oui, votre personnel autorisé peut en ajouter une sans modifier le logiciel. Une personne propose la règle qui définit un cas et le délai de notification, et une autre personne l’approuve.',
      },
    },
  ],
};
