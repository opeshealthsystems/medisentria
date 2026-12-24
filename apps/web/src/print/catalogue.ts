import type { AreaKey, PageKind } from '../routes';
import type { Lang } from '../i18n';
import type { CountryProfile } from '../profile';
import type { Doc } from './model';

/** Something the person can choose before printing. The first option, or `value`, is taken when nothing is chosen. */
export interface Choice { id: string; label: string; kind: 'select' | 'date' | 'month'; value?: string; options?: { value: string; label: string }[] }
export interface Ctx {
  lang: Lang; profile: CountryProfile; person: string; can: (k: string) => boolean;
  /** The record that is open, and the filters in the address of the page. */
  recordId?: string; search: URLSearchParams; areaKey: AreaKey; pageKind: PageKind;
}
export interface Definition { kind: string; capability: string; choices?: (c: Ctx) => Promise<Choice[]> | Choice[]; build: (c: Ctx, v: Record<string, string>) => Promise<Doc> }

export type Entry = { id: string; /** English, French. */ name: readonly [string, string]; kind: string; capability: string; on: readonly (readonly [AreaKey, ...PageKind[]])[] };
const e = (id: string, kind: string, capability: string, en: string, fr: string, ...on: (readonly [AreaKey, ...PageKind[]])[]): Entry => ({ id, kind, capability, name: [en, fr], on });

/**
 * Which documents a page offers, in this order. Only this small list is loaded with the pages; the definitions themselves load when the preview opens.
 * The capability is the one the document's content needs, the same one the server checks when the document is registered (PrintedDocumentService.KINDS; a test compares the two).
 */
export const CATALOGUE: readonly Entry[] = [
  e('national-dashboard', 'NATIONAL_DASHBOARD', 'dashboard.read', 'National dashboard', 'Tableau de bord national', ['dashboard', 'workspace', 'reports']),
  e('region-dashboard', 'REGION_DASHBOARD', 'dashboard.region.read', 'Region dashboard', 'Tableau de bord régional', ['dashboardRegion', 'workspace'], ['nationalOverview', 'workspace']),
  e('district-dashboard', 'DISTRICT_DASHBOARD', 'dashboard.district.read', 'District dashboard', 'Tableau de bord du district', ['dashboardDistrict', 'workspace']),
  e('facility-dashboard', 'FACILITY_DASHBOARD', 'dashboard.facility.read', 'Facility dashboard', 'Tableau de bord de l’établissement', ['dashboardFacility', 'workspace']),
  e('case-notification', 'CASE_NOTIFICATION', 'surveillance.cases.read', 'Case notification', 'Fiche de notification d’un cas', ['surveillanceCases', 'record']),
  e('case-list', 'CASE_LIST', 'surveillance.cases.read', 'Case list', 'Liste des cas', ['surveillanceCases', 'workspace'], ['myWork', 'workspace']),
  e('weekly-bulletin', 'WEEKLY_BULLETIN', 'surveillance.overview.report.read', 'Weekly bulletin', 'Bulletin hebdomadaire', ['surveillanceOverview', 'workspace', 'reports'], ['surveillanceCases', 'workspace', 'reports'], ['myWork', 'workspace']),
  e('surveillance-overview', 'SURVEILLANCE_OVERVIEW', 'surveillance.overview.report.read', 'Surveillance overview', 'Aperçu de la surveillance', ['surveillanceOverview', 'workspace', 'reports'], ['surveillanceNotifications', 'reports']),
  e('outbreak-situation', 'OUTBREAK_SITUATION', 'surveillance.outbreaks.read', 'Outbreak situation report', 'Rapport de situation de la flambée', ['surveillanceOutbreaks', 'record']),
  e('outbreak-list', 'OUTBREAK_LIST', 'surveillance.outbreaks.read', 'Outbreak list', 'Liste des flambées', ['surveillanceOutbreaks', 'workspace', 'reports']),
  e('laboratory-result', 'LABORATORY_RESULT', 'surveillance.laboratory.read', 'Laboratory result', 'Résultat de laboratoire', ['surveillanceLaboratory', 'record']),
  e('laboratory-summary', 'LABORATORY_SUMMARY', 'surveillance.laboratory.report.read', 'Laboratory summary', 'Synthèse du laboratoire', ['surveillanceLaboratory', 'workspace', 'reports']),
  e('malaria-report', 'MALARIA_REPORT', 'programmes.malaria.report.read', 'Malaria report', 'Rapport sur le paludisme', ['programmesMalaria', 'workspace', 'reports']),
  e('immunisation-report', 'IMMUNISATION_REPORT', 'programmes.immunisation.report.read', 'Immunisation coverage', 'Couverture vaccinale', ['programmesImmunisation', 'workspace', 'reports']),
  e('vaccination-overdue', 'VACCINATION_OVERDUE', 'programmes.immunisation.read', 'People with overdue vaccines', 'Personnes en retard de vaccination', ['programmesImmunisation', 'workspace', 'reports']),
  e('vaccination-record', 'VACCINATION_RECORD', 'programmes.immunisation.read', 'Vaccination record', 'Carnet de vaccination', ['programmesImmunisation', 'record']),
  e('mortality-summary', 'MORTALITY_SUMMARY', 'surveillance.mortality.report.read', 'Mortality summary', 'Synthèse de la mortalité', ['surveillanceMortality', 'workspace', 'reports']),
  e('civil-notice', 'CIVIL_NOTICE', 'integrations.civil-registration.read', 'Notice to the civil registry', 'Avis à l’état civil', ['integrationsCivilRegistration', 'record']),
  e('maternal-summary', 'MATERNAL_SUMMARY', 'programmes.maternal-health.report.read', 'Maternal health summary', 'Synthèse de la santé maternelle', ['programmesMaternal', 'workspace', 'reports']),
  e('child-summary', 'CHILD_SUMMARY', 'programmes.child-health.report.read', 'Child health summary', 'Synthèse de la santé de l’enfant', ['programmesChildHealth', 'workspace', 'reports']),
  e('hiv-summary', 'HIV_SUMMARY', 'programmes.hiv.report.read', 'HIV programme summary', 'Synthèse du programme VIH', ['programmesHiv', 'workspace', 'reports']),
  e('tuberculosis-summary', 'TUBERCULOSIS_SUMMARY', 'programmes.tuberculosis.report.read', 'Tuberculosis programme summary', 'Synthèse du programme tuberculose', ['programmesTuberculosis', 'workspace', 'reports']),
  e('ncd-summary', 'NCD_SUMMARY', 'programmes.noncommunicable-diseases.report.read', 'Noncommunicable diseases summary', 'Synthèse des maladies non transmissibles', ['programmesNcd', 'workspace', 'reports']),
  e('ntd-summary', 'NTD_SUMMARY', 'programmes.neglected-tropical-diseases.report.read', 'Neglected tropical diseases summary', 'Synthèse des maladies tropicales négligées', ['programmesNtd', 'workspace', 'reports']),
  e('stock-report', 'STOCK_REPORT', 'logistics.commodities.report.read', 'Stock and expiry report', 'Rapport sur les stocks et les péremptions', ['logisticsCommodities', 'workspace', 'reports']),
  e('cold-chain-report', 'COLD_CHAIN_REPORT', 'logistics.cold-chain.report.read', 'Cold chain temperature report', 'Rapport de température de la chaîne du froid', ['logisticsColdChain', 'workspace', 'reports']),
  e('emergency-situation', 'EMERGENCY_SITUATION', 'emergencies.coordination.read', 'Emergency situation report', 'Rapport de situation d’urgence', ['emergenciesCoordination', 'record', 'workspace', 'reports']),
  e('medicine-safety', 'MEDICINE_SAFETY_REPORT', 'surveillance.pharmacovigilance.report.read', 'Medicine safety report', 'Rapport sur la sécurité des médicaments', ['surveillancePharmacovigilance', 'workspace', 'reports']),
  e('vaccine-safety', 'VACCINE_SAFETY_REPORT', 'surveillance.vaccine-safety.report.read', 'Vaccine safety report', 'Rapport sur la sécurité des vaccins', ['surveillanceVaccineSafety', 'workspace', 'reports']),
  e('performance-report', 'PERFORMANCE_REPORT', 'reports.facility-performance.report.read', 'Facility performance', 'Performance des établissements', ['reportsFacilityPerformance', 'workspace', 'reports']),
  e('data-quality', 'DATA_QUALITY_REPORT', 'reports.data-quality.report.read', 'Data quality report', 'Rapport sur la qualité des données', ['reportsDataQuality', 'workspace', 'reports']),
  e('government-report', 'GOVERNMENT_REPORT', 'reports.facility.read', 'Government report', 'Rapport officiel', ['reportsFacility', 'record', 'workspace', 'reports']),
  e('contact-list', 'CONTACT_LIST', 'surveillance.contacts.read', 'Contact list', 'Liste des contacts', ['surveillanceContacts', 'workspace']),
  e('audit-extract', 'AUDIT_EXTRACT', 'audit-trail.read', 'Audit extract', 'Extrait du journal d’audit', ['auditTrail', 'workspace'], ['myAudit', 'workspace']),
  // forms to fill in by hand
  e('form-case', 'FORM', 'surveillance.cases.read', 'Empty form: case notification', 'Formulaire vierge : notification d’un cas', ['surveillanceCases', 'workspace'], ['surveillanceNotifications', 'workspace'], ['myClinic', 'workspace'], ['myWork', 'workspace']),
  e('form-laboratory', 'FORM', 'surveillance.laboratory.read', 'Empty form: laboratory request', 'Formulaire vierge : demande d’analyse', ['surveillanceLaboratory', 'workspace']),
  e('form-vaccination', 'FORM', 'programmes.immunisation.read', 'Empty form: vaccination session tally', 'Formulaire vierge : pointage d’une séance de vaccination', ['programmesImmunisation', 'workspace']),
  e('form-stock', 'FORM', 'logistics.commodities.read', 'Empty form: stock count', 'Formulaire vierge : inventaire du stock', ['logisticsCommodities', 'workspace']),
  e('form-contact', 'FORM', 'surveillance.contacts.read', 'Empty form: contact follow-up', 'Formulaire vierge : suivi d’un contact', ['surveillanceContacts', 'workspace']),
];

/** Pages that are only a menu, a personal account or a set of settings: nothing on them is a document. */
const NO_DOCUMENT = new Set<AreaKey>(['overview', 'account', 'administrationSettings', 'programmesCertificates']);
/** Areas whose lists and records name people or carry their references. */
export const PEOPLE = new Set<AreaKey>(['identityPatients', 'surveillanceContacts', 'programmesHiv', 'programmesTuberculosis', 'programmesNcd', 'programmesMaternal', 'programmesChildHealth', 'programmesNtd', 'programmesImmunisation', 'surveillanceOverview', 'surveillanceCases', 'surveillanceNotifications',
  'surveillanceLaboratory', 'surveillanceMortality', 'integrationsCivilRegistration', 'surveillanceVaccineSafety', 'surveillancePharmacovigilance', 'communityHealthWorkers', 'communityCitizenRequests', 'healthWorkers', 'teamAccess', 'accountSecurity', 'auditTrail', 'supportIncidents', 'governanceConsent',
  'myClinic', 'myRecords', 'myAudit', 'myWork', 'myAdmin']);

/** What this person can print on this page: the documents made for it, then the page itself as a plain document. */
export function offered(areaKey: AreaKey, pageKind: PageKind, namespace: string | null, capabilities: readonly string[]): Entry[] {
  if (NO_DOCUMENT.has(areaKey)) return [];
  const made = CATALOGUE.filter((x) => capabilities.includes(x.capability) && x.on.some(([a, ...k]) => a === areaKey && k.includes(pageKind)));
  const reads = namespace ? (pageKind === 'reports' ? [`${namespace}.report.read`, `${namespace}.read`] : [`${namespace}.read`, `${namespace}.report.read`]) : [];
  const capability = reads.find((k) => capabilities.includes(k));
  if (capability) made.push({ id: 'page', kind: pageKind === 'record' ? 'RECORD' : pageKind === 'reports' ? 'SUMMARY' : 'LIST', capability, name: ['This page, as it is shown', 'Cette page, telle qu’affichée'], on: [] });
  return made;
}
