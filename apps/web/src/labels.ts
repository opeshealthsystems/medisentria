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
};

export const PURPOSE_LABELS: Record<string, { en: string; fr: string }> = {
  foundation_administration: { en: 'Administration', fr: 'Administration' },
  registry_management: { en: 'Registry management', fr: 'Gestion du registre' },
  terminology_management: { en: 'Code set management', fr: 'Gestion des jeux de codes' },
  audit_review: { en: 'Audit review', fr: 'Revue d’audit' },
  disease_surveillance: { en: 'Disease surveillance', fr: 'Surveillance des maladies' },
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
  'auditor', 'terminology_steward', 'clinical_reviewer', 'surveillance_officer', 'district_officer',
] as const;
