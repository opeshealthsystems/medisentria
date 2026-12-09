import type { Lang } from './i18n';

export const ROLE_LABELS: Record<string, { en: string; fr: string }> = {
  registry_steward: { en: 'Registry steward', fr: 'Gestionnaire du registre' },
  government_reviewer: { en: 'Government reviewer', fr: 'Réviseur gouvernemental' },
  facility_registrar: { en: 'Facility registrar', fr: 'Agent d’enregistrement des formations sanitaires' },
  security_admin: { en: 'Security administrator', fr: 'Administrateur de sécurité' },
  tenant_admin: { en: 'Organisation administrator', fr: 'Administrateur de l’organisation' },
  privacy_officer: { en: 'Privacy officer', fr: 'Responsable de la confidentialité' },
  auditor: { en: 'Auditor', fr: 'Auditeur' },
  terminology_steward: { en: 'Code set steward', fr: 'Gestionnaire des jeux de codes' },
  clinical_reviewer: { en: 'Clinical reviewer', fr: 'Réviseur clinique' },
  surveillance_officer: { en: 'Surveillance officer', fr: 'Agent de surveillance' },
  district_officer: { en: 'District officer', fr: 'Agent de district' },
  facility_admin: { en: 'Facility administrator', fr: 'Administrateur de la formation sanitaire' },
  analyst: { en: 'Analyst', fr: 'Analyste' },
  national_programme_officer: { en: 'National programme officer', fr: 'Responsable national de programme' },
  device_admin: { en: 'Device administrator', fr: 'Administrateur des appareils' },
  device_operator: { en: 'Device operator', fr: 'Utilisateur de l’appareil' },
  facility_integration_officer: { en: 'Facility integration officer', fr: 'Responsable de l’intégration de la formation sanitaire' },
  data_steward: { en: 'Data steward', fr: 'Responsable de la qualité des données' },
  facility_data_officer: { en: 'Facility data officer', fr: 'Agent des données de la formation sanitaire' },
  notification_admin: { en: 'Notification administrator', fr: 'Administrateur des notifications' },
  communications_reviewer: { en: 'Communications reviewer', fr: 'Réviseur des communications' },
  assigned_officer: { en: 'Assigned officer', fr: 'Agent désigné' },
  workflow_admin: { en: 'Workflow administrator', fr: 'Administrateur des processus' },
  form_admin: { en: 'Form administrator', fr: 'Administrateur des formulaires' },
  data_collector: { en: 'Data collector', fr: 'Collecteur de données' },
  exchange_client: { en: 'Sending system', fr: 'Système émetteur' },
  document_officer: { en: 'Document officer', fr: 'Agent des documents' },
  partner_developer: { en: 'Partner developer', fr: 'Développeur partenaire' },
  api_gateway: { en: 'API gateway', fr: 'Passerelle API' },
  epidemiologist: { en: 'Epidemiologist', fr: 'Épidémiologiste' },
  programme_steward: { en: 'Programme steward', fr: 'Gestionnaire de programme' },
  indicator_steward: { en: 'Indicator steward', fr: 'Gestionnaire d’indicateurs' },
  lab_verifier: { en: 'Laboratory verifier', fr: 'Vérificateur de laboratoire' },
  incident_commander: { en: 'Incident commander', fr: 'Commandant d’incident' },
  contact_tracer: { en: 'Contact tracer', fr: 'Agent de traçage des contacts' },
  campaign_planner: { en: 'Campaign planner', fr: 'Planificateur de campagne' },
  campaign_site_lead: { en: 'Campaign site lead', fr: 'Responsable de site de campagne' },
  emergency_coordinator: { en: 'Emergency coordinator', fr: 'Coordonnateur d’urgence' },
  emergency_authority: { en: 'Emergency authority', fr: 'Autorité d’urgence' },
  reporting_officer: { en: 'Reporting officer', fr: 'Agent de rapportage' },
  report_reviewer: { en: 'Report reviewer', fr: 'Réviseur de rapports' },
  integration_admin: { en: 'Integration administrator', fr: 'Administrateur d’intégration' },
  vaccinator: { en: 'Vaccinator', fr: 'Vaccinateur' },
  epi_officer: { en: 'Immunisation programme officer', fr: 'Agent du programme de vaccination' },
  malaria_officer: { en: 'Malaria officer', fr: 'Agent du programme paludisme' },
  facility_surveillance_officer: { en: 'Facility surveillance officer', fr: 'Agent de surveillance de la formation sanitaire' },
};

export const PURPOSE_LABELS: Record<string, { en: string; fr: string }> = {
  foundation_administration: { en: 'Administration', fr: 'Administration' },
  registry_management: { en: 'Registry management', fr: 'Gestion du registre' },
  terminology_management: { en: 'Code set management', fr: 'Gestion des jeux de codes' },
  audit_review: { en: 'Audit review', fr: 'Revue d’audit' },
  disease_surveillance: { en: 'Disease surveillance', fr: 'Surveillance des maladies' },
  government_reporting: { en: 'Government reporting', fr: 'Rapports officiels' },
  national_dashboard: { en: 'National dashboard', fr: 'Tableau de bord national' },
  offline_operations: { en: 'Offline operations', fr: 'Opérations hors ligne' },
  data_quality: { en: 'Data quality', fr: 'Qualité des données' },
  communication: { en: 'Communication', fr: 'Communication' },
  workflow_operations: { en: 'Workflow operations', fr: 'Opérations de processus' },
  form_collection: { en: 'Form collection', fr: 'Collecte par formulaire' },
  data_exchange: { en: 'Data exchange', fr: 'Échange de données' },
  document_management: { en: 'Document management', fr: 'Gestion des documents' },
  api_access: { en: 'API access', fr: 'Accès API' },
  report_export: { en: 'Report export', fr: 'Export de rapports' },
  outbreak_detection: { en: 'Outbreak detection', fr: 'Détection des épidémies' },
  programme_definitions: { en: 'Programme definitions', fr: 'Définitions de programme' },
  national_indicators: { en: 'National indicators', fr: 'Indicateurs nationaux' },
  laboratory_surveillance: { en: 'Laboratory surveillance', fr: 'Surveillance de laboratoire' },
  outbreak_response: { en: 'Outbreak response', fr: 'Réponse aux épidémies' },
  contact_tracing: { en: 'Contact tracing', fr: 'Traçage des contacts' },
  emergency_coordination: { en: 'Emergency coordination', fr: 'Coordination des urgences' },
  vaccination_campaigns: { en: 'Vaccination campaigns', fr: 'Campagnes de vaccination' },
  facility_performance: { en: 'Facility performance', fr: 'Performance des formations sanitaires' },
  immunisation_programme: { en: 'Immunisation programme', fr: 'Programme de vaccination' },
  malaria_programme: { en: 'Malaria programme', fr: 'Programme paludisme' },
};

export const STATE_LABELS: Record<string, { en: string; fr: string }> = {
  REQUESTED: { en: 'Requested', fr: 'Demandé' }, APPROVED: { en: 'Approved', fr: 'Approuvé' }, REJECTED: { en: 'Rejected', fr: 'Rejeté' },
  REVOKED: { en: 'Withdrawn', fr: 'Retiré' }, EXPIRED: { en: 'Expired', fr: 'Expiré' }, SUBMITTED: { en: 'Submitted', fr: 'Envoyée' },
  VERIFIED: { en: 'Verified', fr: 'Vérifiée' }, ACTIVE: { en: 'Active', fr: 'Active' }, DRAFT: { en: 'Draft', fr: 'Brouillon' },
  PUBLISHED: { en: 'Published', fr: 'Publiée' }, IMPORTED: { en: 'Imported', fr: 'Importée' },
  PROPOSED: { en: 'Proposed', fr: 'Proposée' }, CANDIDATE: { en: 'Awaiting classification', fr: 'En attente de classification' },
  QUARANTINED: { en: 'Held: no approved rule', fr: 'En attente : aucune règle approuvée' }, CLASSIFIED: { en: 'Classified', fr: 'Classé' },
  RETRACTED: { en: 'Retracted', fr: 'Retiré' }, SENT: { en: 'Sent, awaiting receipt', fr: 'Envoyée, accusé en attente' },
  ACKNOWLEDGED: { en: 'Receipt recorded', fr: 'Accusé enregistré' }, ESCALATED: { en: 'Escalated', fr: 'Escaladée' }, WITHDRAWN: { en: 'Withdrawn', fr: 'Retirée' },
  SUSPECTED: { en: 'Suspected', fr: 'Suspect' }, PROBABLE: { en: 'Probable', fr: 'Probable' }, CONFIRMED: { en: 'Confirmed', fr: 'Confirmé' },
  TEST: { en: 'Test', fr: 'Test' }, TREATMENT: { en: 'Treatment', fr: 'Traitement' }, PREVENTION: { en: 'Prevention', fr: 'Prévention' }, OUTCOME: { en: 'Outcome', fr: 'Issue' },
  FOLLOW_UP: { en: 'Follow-up', fr: 'Suivi' }, POSITIVE: { en: 'Positive', fr: 'Positif' }, NEGATIVE: { en: 'Negative', fr: 'Négatif' }, INCONCLUSIVE: { en: 'Inconclusive', fr: 'Non concluant' },
  RECOVERED: { en: 'Recovered', fr: 'Guéri' }, DIED: { en: 'Died', fr: 'Décédé' }, REFERRED: { en: 'Referred', fr: 'Référé' }, LOST_TO_FOLLOW_UP: { en: 'Lost to follow-up', fr: 'Perdu de vue' }, UNKNOWN: { en: 'Unknown', fr: 'Inconnu' },
  RECURRENCE: { en: 'Recurrence of the earlier illness', fr: 'Récidive de la maladie antérieure' }, NEW_ILLNESS: { en: 'New illness', fr: 'Nouvelle maladie' }, FOLLOW_UP_DONE: { en: 'Follow-up complete', fr: 'Suivi terminé' },
  ADMINISTERED: { en: 'Given by a vaccinator', fr: 'Administrée par un vaccinateur' }, SOURCE_EVIDENCE: { en: 'From a source record (card)', fr: 'D’après un document source (carnet)' },
  GIVEN: { en: 'Given', fr: 'Administrée' }, NOT_YET_DUE: { en: 'Not yet due', fr: 'Pas encore due' }, DUE: { en: 'Due now', fr: 'À faire maintenant' }, OVERDUE: { en: 'Overdue', fr: 'En retard' },
  UNKNOWN_HISTORY: { en: 'History unknown', fr: 'Historique inconnu' }, WAITING_PREVIOUS_DOSE: { en: 'Waiting for the earlier dose', fr: 'En attente de la dose précédente' },
  FACILITY: { en: 'Through the facility', fr: 'Par la formation sanitaire' }, OHN: { en: 'Through the health network (OHN)', fr: 'Par le réseau de santé (OHN)' },
};

export function label(map: Record<string, { en: string; fr: string }>, value: string, lang: Lang): string {
  return map[value]?.[lang] ?? value.replaceAll('_', ' ').toLowerCase();
}

/** Parse pasted lines "a, b, c" into rows; blank lines ignored. */
export function parseLines(text: string): string[][] {
  return text.split('\n').map((l) => l.trim()).filter(Boolean).map((l) => l.split(',').map((c) => c.trim()));
}

export const KNOWN_ROLES = [
  'registry_steward', 'government_reviewer', 'facility_registrar', 'security_admin', 'tenant_admin', 'privacy_officer',
  'auditor', 'terminology_steward', 'clinical_reviewer', 'surveillance_officer', 'district_officer', 'malaria_officer', 'facility_surveillance_officer', 'vaccinator', 'epi_officer', 'emergency_authority', 'emergency_coordinator', 'indicator_steward', 'incident_commander', 'contact_tracer', 'reporting_officer', 'epidemiologist', 'lab_verifier', 'partner_developer', 'api_gateway', 'document_officer', 'exchange_client', 'form_admin', 'data_collector', 'workflow_admin', 'notification_admin', 'communications_reviewer', 'assigned_officer', 'data_steward', 'facility_data_officer', 'device_admin', 'device_operator', 'facility_integration_officer', 'national_programme_officer', 'facility_admin', 'analyst', 'report_reviewer', 'integration_admin', 'programme_steward', 'campaign_planner', 'campaign_site_lead',
] as const;
