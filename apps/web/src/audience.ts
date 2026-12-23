// Audience groups for the public "Who it is for" page. Data only (no React), so tests can check it.
// Every key of ROLE_LABELS is placed in exactly one group, or listed as non-interactive (a system, not a person).
// Role names shown to visitors come from ROLE_LABELS in the page language. Role names are labels for orientation: access
// always comes from active grants that the server checks on every action, never from the name of a role.
import { ROLE_LABELS } from './labels';

export const AUDIENCE_GROUP_IDS = [
  'national', 'districts', 'facilities', 'clinical', 'response', 'community', 'labs', 'supplies', 'civil', 'analytics', 'registry', 'governance', 'operations',
] as const;
export type AudienceGroupId = (typeof AUDIENCE_GROUP_IDS)[number];

export const AUDIENCE_ROLES: Record<AudienceGroupId, readonly string[]> = {
  national: ['national_programme_officer', 'government_reviewer', 'programme_steward', 'indicator_steward', 'population_steward'],
  districts: ['district_officer', 'district_data_officer', 'regional_data_officer', 'surveillance_officer', 'assigned_officer'],
  facilities: ['facility_admin', 'facility_registrar', 'facility_data_officer', 'facility_surveillance_officer', 'registration_officer', 'facility_integration_officer'],
  clinical: ['assigned_clinician', 'clinical_reviewer', 'midwife', 'vaccinator', 'epi_officer', 'malaria_officer', 'ncd_officer', 'maternal_officer', 'ntd_officer', 'child_health_officer', 'hiv_programme_officer', 'tb_programme_officer'],
  response: ['incident_commander', 'emergency_coordinator', 'emergency_authority', 'contact_tracer', 'one_health_officer', 'campaign_manager', 'campaign_planner', 'campaign_site_lead'],
  community: ['chw', 'chw_supervisor', 'data_collector', 'device_operator', 'device_admin'],
  labs: ['lab_verifier', 'amr_officer', 'pharmacovigilance_officer', 'safety_reporter', 'safety_assessor'],
  supplies: ['logistics_officer', 'pharmacist', 'cold_chain_officer', 'stock_owner'],
  civil: ['civil_registry_officer', 'civil_liaison', 'death_certifier', 'mortality_coder', 'mortality_officer'],
  analytics: ['analyst', 'epidemiologist', 'geospatial_analyst', 'forecasting_analyst', 'researcher', 'reporting_officer', 'report_reviewer'],
  registry: ['registry_steward', 'identity_steward', 'terminology_steward', 'localisation_steward', 'data_steward', 'form_admin', 'workflow_admin', 'document_officer', 'integration_admin', 'partner_developer'],
  governance: ['privacy_officer', 'data_governance_reviewer', 'auditor', 'security_admin', 'tenant_admin', 'tenant_registrar', 'subscription_admin', 'notification_admin', 'communications_reviewer'],
  operations: ['sre', 'support_agent', 'support_operations'],
};

/** Systems that send or receive data on their own. They are not people, so they are not shown as an audience. */
export const NON_INTERACTIVE_ROLES: readonly string[] = ['exchange_client', 'api_gateway', 'notification_dispatcher'];

export const audienceRoleCount = (): number => AUDIENCE_GROUP_IDS.reduce((n, g) => n + AUDIENCE_ROLES[g].length, 0);

/** Role keys that are in ROLE_LABELS but not placed anywhere (must be empty; checked by a test). */
export const unplacedRoles = (): string[] => {
  const placed = new Set<string>([...NON_INTERACTIVE_ROLES, ...AUDIENCE_GROUP_IDS.flatMap((g) => AUDIENCE_ROLES[g])]);
  return Object.keys(ROLE_LABELS).filter((k) => !placed.has(k));
};
