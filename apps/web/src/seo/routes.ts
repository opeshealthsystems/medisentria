// One table for everything search engines and AI assistants are told about each public page. The head of the page, the prerendered
// files, sitemap.xml and llms.txt are all made from it. Wording rules: built and demonstrable, ready to be configured; never
// certified, approved or in national use. No module codes.
import type { Bi } from '../content/bi';
import { CITIZEN_PATH, PUBLIC_PATHS, SIGN_IN_PATH } from '../routes';

export interface SeoRoute {
  path: string;
  /** False: never indexed, never in the sitemap, not prerendered. */
  index: boolean;
  title: Bi;
  description: Bi;
  /** Short name for breadcrumbs and link lists. */
  name: Bi;
}

export const SEO_ROUTES: readonly SeoRoute[] = [
  {
    path: '/', index: true,
    name: { en: 'Home', fr: 'Accueil' },
    title: { en: 'National Health Surveillance Platform | MEDISENTRIA', fr: 'Plateforme nationale de surveillance sanitaire | MEDISENTRIA' },
    description: {
      en: 'A national health surveillance platform, already built and ready to be configured for your country: case reports, alerts, outbreaks, programmes and dashboards.',
      fr: 'Une plateforme nationale de surveillance sanitaire déjà construite, à configurer pour votre pays : cas, alertes, épidémies, programmes et tableaux de bord.',
    },
  },
  {
    path: PUBLIC_PATHS.countries, index: true,
    name: { en: 'For countries', fr: 'Pour les pays' },
    title: { en: 'Launch Your National Health Surveillance Platform | MEDISENTRIA', fr: 'Lancer votre plateforme nationale de surveillance | MEDISENTRIA' },
    description: {
      en: 'For governments, health ministries and public health institutes: how a built surveillance platform is configured, hosted and tested in your own country.',
      fr: 'Pour les États, ministères de la santé et instituts de santé publique : comment configurer, héberger et tester la plateforme dans votre propre pays.',
    },
  },
  {
    path: PUBLIC_PATHS.platform, index: true,
    name: { en: 'Platform features', fr: 'Fonctions de la plateforme' },
    title: { en: 'Disease Surveillance Software Features | MEDISENTRIA', fr: 'Fonctions du logiciel de surveillance des maladies | MEDISENTRIA' },
    description: {
      en: 'What the platform includes: case reporting, laboratory results, outbreak alerts, contact tracing, immunisation, DHIS2 reporting, dashboards and audit trail.',
      fr: 'Ce que comprend la plateforme : cas, laboratoire, alertes, recherche des contacts, vaccination, rapports DHIS2, tableaux de bord et journal d’audit.',
    },
  },
  {
    path: PUBLIC_PATHS.licensing, index: true,
    name: { en: 'Licensing', fr: 'Licences' },
    title: { en: 'Licensing and IP Transfer for Governments | MEDISENTRIA', fr: 'Licences et cession de propriété intellectuelle | MEDISENTRIA' },
    description: {
      en: 'Ways to license a national health surveillance platform: national deployment, source code, and an intellectual property licence or transfer by contract.',
      fr: 'Les façons d’obtenir la plateforme sous licence : déploiement national, code source, et licence ou cession de propriété intellectuelle par contrat.',
    },
  },
  {
    path: PUBLIC_PATHS.monitor, index: true,
    name: { en: 'What we monitor', fr: 'Ce que nous surveillons' },
    title: { en: 'Diseases and Outbreaks We Monitor | MEDISENTRIA', fr: 'Maladies et épidémies surveillées | MEDISENTRIA' },
    description: {
      en: 'Malaria, HIV, tuberculosis, neglected tropical and noncommunicable diseases, any notifiable disease with an approved rule, and One Health warning signals.',
      fr: 'Paludisme, VIH, tuberculose, maladies tropicales négligées et non transmissibles, maladies à notification dont la règle est approuvée, signaux Une seule santé.',
    },
  },
  {
    path: PUBLIC_PATHS.audience, index: true,
    name: { en: 'Who it is for', fr: 'Publics concernés' },
    title: { en: 'Who Uses a National Surveillance Platform | MEDISENTRIA', fr: 'À qui s’adresse la plateforme de surveillance | MEDISENTRIA' },
    description: {
      en: 'The teams the platform is built for, from health facilities and laboratories to districts, regions and the ministry, and what each role can see and do.',
      fr: 'Les équipes pour lesquelles la plateforme est conçue, des formations sanitaires et laboratoires au ministère, et ce que chaque rôle peut voir et faire.',
    },
  },
  {
    path: PUBLIC_PATHS.about, index: true,
    name: { en: 'About', fr: 'À propos' },
    title: { en: 'About the Health Intelligence Platform | MEDISENTRIA', fr: 'À propos de la plateforme de veille sanitaire | MEDISENTRIA' },
    description: {
      en: 'What MEDISENTRIA is, the problem it solves, the principles behind it and where it stands today: a pilot on synthetic data, not yet approved for national release.',
      fr: 'Ce qu’est MEDISENTRIA, le problème traité, ses principes et son état actuel : un pilote sur données synthétiques, pas encore approuvé pour un déploiement national.',
    },
  },
  {
    path: PUBLIC_PATHS.certificates, index: true,
    name: { en: 'Vaccination certificates', fr: 'Certificats de vaccination' },
    title: { en: 'Digital Vaccination Certificate Designs | MEDISENTRIA', fr: 'Modèles de certificats de vaccination | MEDISENTRIA' },
    description: {
      en: 'Vaccination certificate designs, the ways to check one and the features that protect it. Specimens only, with an invented person; not valid for travel.',
      fr: 'Modèles de certificats de vaccination, façons de les vérifier et protections. Spécimens uniquement, avec une personne fictive ; non valables pour voyager.',
    },
  },
  {
    path: PUBLIC_PATHS.access, index: true,
    name: { en: 'Request access', fr: 'Demander un accès' },
    title: { en: 'How Staff Request Access | MEDISENTRIA', fr: 'Comment demander un accès | MEDISENTRIA' },
    description: {
      en: 'How health staff get an account: the organisation issues it, an administrator requests the access and a second person approves it. There is no public sign-up.',
      fr: 'Obtenir un compte : l’organisation le crée, un administrateur demande l’accès, une seconde personne l’approuve. Aucune inscription publique.',
    },
  },
  // Working pages. On the public website they lead to the demonstration, so there is nothing here to index.
  {
    path: PUBLIC_PATHS.verify, index: false,
    name: { en: 'Check a certificate', fr: 'Vérifier un certificat' },
    title: { en: 'Check a Vaccination Certificate | MEDISENTRIA', fr: 'Vérifier un certificat de vaccination | MEDISENTRIA' },
    description: { en: 'Check whether a vaccination certificate was issued by this installation and is still valid.', fr: 'Vérifiez si un certificat de vaccination a été délivré par cette installation et reste valable.' },
  },
  {
    path: SIGN_IN_PATH, index: false,
    name: { en: 'Sign in', fr: 'Connexion' },
    title: { en: 'Staff Sign In | MEDISENTRIA', fr: 'Connexion du personnel | MEDISENTRIA' },
    description: { en: 'Secure sign-in for authorised health staff, with the account issued by their organisation.', fr: 'Connexion sécurisée du personnel de santé autorisé, avec le compte créé par son organisation.' },
  },
  {
    path: CITIZEN_PATH, index: false,
    name: { en: 'My health', fr: 'Ma santé' },
    title: { en: 'Citizen App: My Health | MEDISENTRIA', fr: 'Application citoyenne : Ma santé | MEDISENTRIA' },
    description: { en: 'The citizen app, for people to follow their own vaccinations and certificates after signing in.', fr: 'L’application citoyenne, pour suivre ses propres vaccinations et certificats après connexion.' },
  },
];

export const INDEXED: readonly SeoRoute[] = SEO_ROUTES.filter((r) => r.index);

/** The entry for a browser path; a trailing slash is ignored. Undefined for every page that is not in the table. */
export const seoRoute = (pathname: string): SeoRoute | undefined => {
  const path = pathname.replace(/\/+$/, '') || '/';
  return SEO_ROUTES.find((r) => r.path === path);
};
