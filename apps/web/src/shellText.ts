// Wording of the public header menu and footer. Both languages sit side by side so a missing translation fails the build.
import type { Bi } from './content/bi';

const b = (en: string, fr: string): Bi => ({ en, fr });

export const SHELL = {
  // Header
  groupPlatform: b('Platform', 'Plateforme'),
  features: b('What the platform does', 'Ce que fait la plateforme'),
  featuresNote: b('Every feature, and what is not available yet', 'Toutes les fonctions, et ce qui n’est pas encore disponible'),
  monitor: b('What we monitor', 'Ce que nous surveillons'),
  monitorNote: b('Diseases, health programmes and outbreaks', 'Maladies, programmes de santé et épidémies'),
  audience: b('Who it is for', 'Publics concernés'),
  audienceNote: b('From the clinic to the national level', 'De la formation sanitaire au niveau national'),
  certificates: b('Vaccination certificates', 'Certificats de vaccination'),
  certificatesNote: b('How a certificate is issued and checked', 'Comment un certificat est délivré et vérifié'),
  countries: b('For countries', 'Pour les pays'),
  licensing: b('Licensing', 'Licences'),
  about: b('About', 'À propos'),
  access: b('Request access', 'Demander un accès'),
  demoShort: b('Try the demo', 'Voir la démo'),
  // Footer
  footerIntro: b('A national health intelligence and surveillance platform for ministries of health and their partners.', 'Une plateforme nationale de veille et de surveillance sanitaires pour les ministères de la santé et leurs partenaires.'),
  colPlatform: b('Platform', 'La plateforme'),
  colCountries: b('For countries', 'Pour les pays'),
  colDemo: b('Demo and app', 'Démonstration et application'),
  colAccess: b('Access', 'Accès'),
  colTrust: b('Trust and verification', 'Confiance et vérification'),
  launch: b('Launch a national platform', 'Lancer une plateforme nationale'),
  licences: b('Compare licences', 'Comparer les licences'),
  contact: b('Contact Opes Health Systems', 'Contacter Opes Health Systems'),
  app: b('Android demo app', 'Application Android de démonstration'),
  verify: b('Check a certificate', 'Vérifier un certificat'),
  dataOwner: b('Who owns the data', 'À qui appartiennent les données'),
  aboutLong: b('About MEDISENTRIA', 'À propos de MEDISENTRIA'),
  noticeLabel: b('Pilot status', 'Statut de la plateforme pilote'),
} satisfies Record<string, Bi>;

export type ShellKey = keyof typeof SHELL;
