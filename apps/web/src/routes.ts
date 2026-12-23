// Single source of truth for navigation, route patterns, permissions and breadcrumbs.
// Paths are human-readable. Internal module and screen codes never appear here: they live only in
// docs/ui-ux/routes.json and docs/specifications/v3.14.0/traceability.csv. No URL is generated from a code.
// A route being listed here means it is implemented and enabled; deferred areas are deliberately absent.

export type AreaKey = 'overview' | 'myWork' | 'myAdmin' | 'myAudit' | 'nationalOverview' | 'myApprovals' | 'account' | 'regions' | 'facilities' | 'codeSets' | 'administrationSettings' | 'teamAccess' | 'accountSecurity' | 'auditTrail' | 'surveillanceOverview' | 'surveillanceCases' | 'surveillanceNotifications' | 'programmesMalaria' | 'programmesMalariaFacility' | 'programmesImmunisation' | 'programmesCertificates' | 'communityCitizenRequests' | 'reportsFacility' | 'reportsFacilityPerformance' | 'dashboard' | 'dashboardFacility' | 'dashboardDistrict' | 'dashboardRegion' | 'synchronisation' | 'reportsDataQuality' | 'notificationsAdmin' | 'workflows' | 'forms' | 'integrationsExchanges' | 'documents' | 'integrationsPortal' | 'reportsExports' | 'surveillanceAlerts' | 'surveillanceLaboratory' | 'surveillanceOutbreaks' | 'reportsProgrammeDefinitions' | 'surveillanceContacts' | 'analyticsIndicators' | 'analyticsPopulation' | 'emergenciesCoordination' | 'programmesVaccinationCampaigns' | 'logisticsColdChain' | 'surveillanceVaccineSafety' | 'surveillancePharmacovigilance' | 'analyticsResearch' | 'analyticsMaps' | 'identityPatients' | 'healthWorkers' | 'organisations' | 'governanceConsent' | 'programmesNtd' | 'operationsBackups' | 'administrationLanguages' | 'surveillanceMortality' | 'programmesTuberculosis' | 'programmesHiv' | 'operationsMonitoring' | 'supportIncidents' | 'subscriptions' | 'analyticsForecasting' | 'communityHealthWorkers' | 'programmesMaternal' | 'programmesNcd' | 'surveillanceOneHealth' | 'programmesChildHealth' | 'surveillanceAntimicrobialResistance' | 'integrationsCivilRegistration' | 'logisticsCommodities' | 'programmesPreventionCampaigns' | 'administrationImports' | 'myClinic' | 'myRecords';






export type GroupKey = 'overview' | 'surveillance' | 'emergencies' | 'programmes' | 'reports' | 'analytics' | 'integrations' | 'logistics' | 'community' | 'administration' | 'operations' | 'governance';




export type IconKey = 'home' | 'user' | 'map' | 'hospital' | 'book' | 'users' | 'shield' | 'scroll' | 'activity' | 'bell' | 'bug' | 'syringe' | 'send' | 'refresh' | 'ambulance' | 'archive' | 'baby' | 'badgeCheck' | 'chartColumn' | 'chartLine' | 'clipboardCheck' | 'clipboardList' | 'database' | 'dna' | 'fileSpreadsheet' | 'fileText' | 'flask' | 'gauge' | 'globe' | 'handHeart' | 'heartPulse' | 'idCard' | 'keyRound' | 'languages' | 'lifeBuoy' | 'lock' | 'mail' | 'microscope' | 'network' | 'package' | 'pill' | 'plug' | 'scale' | 'server' | 'siren' | 'smartphone' | 'stethoscope' | 'thermometer' | 'trendingUp' | 'upload' | 'workflow';
export type PageKind = 'workspace' | 'record' | 'reports';

export interface AreaDef {
  key: AreaKey;
  base: string;
  group: GroupKey;
  icon: IconKey;
  /** Capability prefix used by the server (for example "facilities"). */
  namespace: string | null;
  /** The area is visible when the user holds any of these server-provided capabilities. Empty means every signed-in person. */
  requires: readonly string[];
  /** Whether it appears in the sidebar (personal account is reached from the account block instead). */
  inSidebar: boolean;
  hasRecords: boolean;
  hasReports: boolean;
}

export const SIGN_IN_PATH = '/sign-in';
/** Public pages anyone can open without signing in. They show no health data and are never part of the signed-in shell. */
/** The citizen app: its own frame, sign-in permission and pages (docs/design/citizen-app.md). */
export const CITIZEN_PATH = '/my-health';
export const inCitizenApp = (path: string): boolean => path === CITIZEN_PATH || path.startsWith(`${CITIZEN_PATH}/`);
export const PUBLIC_PATHS = { about: '/about', monitor: '/what-we-monitor', audience: '/who-it-is-for', access: '/request-access', certificates: '/certificates', verify: '/verify' } as const;
export const GROUP_ORDER: readonly GroupKey[] = ['overview', 'surveillance', 'programmes', 'reports', 'analytics', 'community', 'logistics', 'emergencies', 'governance', 'integrations', 'administration', 'operations'];


const cap = (ns: string, ...ops: string[]) => ops.map((o) => `${ns}.${o}`);

const REGISTERED: readonly AreaDef[] = [
  { key: 'overview', base: '/overview', group: 'overview', icon: 'home', namespace: null, requires: [], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'myWork', base: '/my-work', group: 'overview', icon: 'clipboardCheck', namespace: null, requires: [...cap('surveillance.cases', 'read'), ...cap('surveillance.notifications', 'read'), ...cap('surveillance.overview', 'read')], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'myAdmin', base: '/my-admin', group: 'overview', icon: 'server', namespace: null, requires: [...cap('team-access', 'read'), ...cap('operations.backups', 'read'), ...cap('operations.monitoring', 'read'), ...cap('support.incidents', 'read'), ...cap('integrations.exchanges', 'read')], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'myAudit', base: '/my-audit', group: 'overview', icon: 'scroll', namespace: null, requires: [...cap('audit-trail', 'read'), ...cap('reports.exports', 'read'), ...cap('team-access', 'report.read')], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'myClinic', base: '/my-clinic', group: 'overview', icon: 'stethoscope', namespace: null, requires: [...cap('programmes.child-health', 'read'), ...cap('programmes.maternal-health', 'read'), ...cap('surveillance.cases', 'read')], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'myRecords', base: '/my-records', group: 'overview', icon: 'idCard', namespace: null, requires: [...cap('identity.patients', 'read'), ...cap('programmes.child-health', 'read'), ...cap('programmes.maternal-health', 'read')], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'nationalOverview', base: '/national-overview', group: 'overview', icon: 'globe', namespace: null, requires: [...cap('dashboard.region', 'read'), ...cap('emergencies.coordination', 'read')], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'myApprovals', base: '/my-approvals', group: 'overview', icon: 'badgeCheck', namespace: null, requires: ['surveillance.cases.policies.decide', 'surveillance.alerts.decide', 'surveillance.outbreaks.protocols.decide', 'administration.notifications.decide', 'administration.workflows.decide', 'administration.forms.decide', 'team-access.decide', 'audit-trail.export.decide'], inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'dashboard', base: '/dashboard', group: 'overview', icon: 'gauge', namespace: 'dashboard', requires: cap('dashboard', 'read', 'report.read', 'snapshot.generate', 'snapshot.review', 'snapshot.export'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'dashboardFacility', base: '/dashboard/facility', group: 'overview', icon: 'hospital', namespace: 'dashboard.facility', requires: cap('dashboard.facility', 'read'), inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'dashboardDistrict', base: '/dashboard/district', group: 'overview', icon: 'map', namespace: 'dashboard.district', requires: cap('dashboard.district', 'read'), inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'dashboardRegion', base: '/dashboard/region', group: 'overview', icon: 'globe', namespace: 'dashboard.region', requires: cap('dashboard.region', 'read'), inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'surveillanceOverview', base: '/surveillance/overview', group: 'surveillance', icon: 'gauge', namespace: 'surveillance.overview', requires: cap('surveillance.overview', 'read'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceCases', base: '/surveillance/cases', group: 'surveillance', icon: 'activity', namespace: 'surveillance.cases', requires: cap('surveillance.cases', 'read', 'ingest', 'review', 'policies.propose', 'policies.decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceNotifications', base: '/surveillance/notifications', group: 'surveillance', icon: 'bell', namespace: 'surveillance.notifications', requires: cap('surveillance.notifications', 'read', 'send', 'receipt'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceAlerts', base: '/surveillance/alerts', group: 'surveillance', icon: 'bell', namespace: 'surveillance.alerts', requires: cap('surveillance.alerts', 'read', 'report.read', 'propose', 'decide', 'evaluate'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'reportsProgrammeDefinitions', base: '/reports/programme-definitions', group: 'reports', icon: 'clipboardList', namespace: 'reports.programme-definitions', requires: cap('reports.programme-definitions', 'read', 'report.read', 'draft', 'fixtures', 'sign', 'approve', 'activate', 'retire'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceLaboratory', base: '/surveillance/laboratory', group: 'surveillance', icon: 'microscope', namespace: 'surveillance.laboratory', requires: cap('surveillance.laboratory', 'read', 'report.read', 'receive', 'verify', 'link', 'denominators.propose', 'denominators.decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceOutbreaks', base: '/surveillance/outbreaks', group: 'surveillance', icon: 'siren', namespace: 'surveillance.outbreaks', requires: cap('surveillance.outbreaks', 'read', 'report.read', 'open', 'manage', 'task', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceVaccineSafety', base: '/surveillance/vaccine-safety', group: 'surveillance', icon: 'badgeCheck', namespace: 'surveillance.vaccine-safety', requires: cap('surveillance.vaccine-safety', 'read', 'report.read', 'submit', 'triage', 'assign', 'assess', 'outcome'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillancePharmacovigilance', base: '/surveillance/pharmacovigilance', group: 'surveillance', icon: 'pill', namespace: 'surveillance.pharmacovigilance', requires: cap('surveillance.pharmacovigilance', 'read', 'report.read', 'product', 'submit', 'triage', 'assign', 'assess', 'outcome', 'threshold.propose', 'threshold.decide', 'evaluate', 'signal.review', 'submission'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceAntimicrobialResistance', base: '/surveillance/antimicrobial-resistance', group: 'surveillance', icon: 'flask', namespace: 'surveillance.antimicrobial-resistance', requires: cap('surveillance.antimicrobial-resistance', 'read', 'report.read', 'receive', 'validate', 'aggregate.submit', 'aggregate.decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceMortality', base: '/surveillance/mortality', group: 'surveillance', icon: 'scroll', namespace: 'surveillance.mortality', requires: cap('surveillance.mortality', 'read', 'report.read', 'receive', 'certify', 'code', 'review'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'integrationsCivilRegistration', base: '/integrations/civil-registration', group: 'integrations', icon: 'idCard', namespace: 'integrations.civil-registration', requires: cap('integrations.civil-registration', 'read', 'report.read', 'prepare', 'validate', 'send', 'receipt'), inSidebar: true, hasRecords: true, hasReports: true },

  { key: 'surveillanceOneHealth', base: '/surveillance/one-health', group: 'surveillance', icon: 'map', namespace: 'surveillance.one-health', requires: cap('surveillance.one-health', 'read', 'report.read', 'capture', 'validate', 'refer', 'link'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'surveillanceContacts', base: '/surveillance/contacts', group: 'surveillance', icon: 'users', namespace: 'surveillance.contacts', requires: cap('surveillance.contacts', 'read', 'report.read', 'create', 'assign', 'outcome', 'acknowledge', 'close'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'emergenciesCoordination', base: '/emergencies/coordination', group: 'emergencies', icon: 'ambulance', namespace: 'emergencies.coordination', requires: cap('emergencies.coordination', 'read', 'report.read', 'open', 'manage', 'task', 'decide', 'approve'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'logisticsCommodities', base: '/logistics/commodities', group: 'logistics', icon: 'package', namespace: 'logistics.commodities', requires: cap('logistics.commodities', 'read', 'report.read', 'ingest', 'redistribute', 'respond', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'logisticsColdChain', base: '/logistics/cold-chain', group: 'logistics', icon: 'thermometer', namespace: 'logistics.cold-chain', requires: cap('logistics.cold-chain', 'read', 'report.read', 'register', 'ingest', 'quarantine', 'dispose', 'stock', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesChildHealth', base: '/programmes/child-health', group: 'programmes', icon: 'baby', namespace: 'programmes.child-health', requires: cap('programmes.child-health', 'read', 'report.read', 'register', 'measure', 'verify', 'criteria.propose', 'criteria.decide', 'evaluate', 'referral.assign', 'referral.outcome'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesMalaria', base: '/programmes/malaria', group: 'programmes', icon: 'bug', namespace: 'programmes.malaria', requires: cap('programmes.malaria', 'read', 'link', 'reconcile', 'definitions.propose', 'definitions.decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesNcd', base: '/programmes/noncommunicable-diseases', group: 'programmes', icon: 'heartPulse', namespace: 'programmes.noncommunicable-diseases', requires: cap('programmes.noncommunicable-diseases', 'read', 'report.read', 'cohort', 'enrol', 'monitoring', 'verify', 'follow-up.assign'), inSidebar: true, hasRecords: true, hasReports: true },

  { key: 'programmesMaternal', base: '/programmes/maternal-health', group: 'programmes', icon: 'handHeart', namespace: 'programmes.maternal-health', requires: cap('programmes.maternal-health', 'read', 'report.read', 'register', 'record', 'review'), inSidebar: true, hasRecords: true, hasReports: true },

  { key: 'programmesTuberculosis', base: '/programmes/tuberculosis', group: 'programmes', icon: 'stethoscope', namespace: 'programmes.tuberculosis', requires: cap('programmes.tuberculosis', 'read', 'report.read', 'enrol', 'milestone', 'verify', 'transfer', 'follow-up.assign'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesHiv', base: '/programmes/hiv', group: 'programmes', icon: 'dna', namespace: 'programmes.hiv', requires: cap('programmes.hiv', 'read', 'report.read', 'enrol', 'milestone', 'verify', 'follow-up.assign'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesMalariaFacility', base: '/programmes/malaria-facility-reports', group: 'programmes', icon: 'bug', namespace: 'programmes.malaria-facility-reports', requires: cap('programmes.malaria-facility-reports', 'read', 'prepare', 'review', 'indicators.propose', 'indicators.decide'), inSidebar: true, hasRecords: true, hasReports: false },
  { key: 'programmesImmunisation', base: '/programmes/immunisation', group: 'programmes', icon: 'syringe', namespace: 'programmes.immunisation', requires: cap('programmes.immunisation', 'read', 'register', 'record', 'review', 'schedules.propose', 'schedules.decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesCertificates', base: '/programmes/vaccination-certificates', group: 'programmes', icon: 'idCard', namespace: 'programmes.vaccination-certificates', requires: cap('programmes.vaccination-certificates', 'read', 'issue', 'rules.propose', 'rules.decide'), inSidebar: true, hasRecords: true, hasReports: false },
  { key: 'programmesVaccinationCampaigns', base: '/programmes/vaccination-campaigns', group: 'programmes', icon: 'syringe', namespace: 'programmes.vaccination-campaigns', requires: cap('programmes.vaccination-campaigns', 'read', 'report.read', 'plan', 'evidence', 'approve', 'reconcile', 'close'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'programmesPreventionCampaigns', base: '/programmes/prevention-campaigns', group: 'programmes', icon: 'pill', namespace: 'programmes.prevention-campaigns', requires: cap('programmes.prevention-campaigns', 'read', 'report.read', 'plan', 'approve', 'allocate', 'deliver', 'reconcile', 'close'), inSidebar: true, hasRecords: true, hasReports: true },

  { key: 'programmesNtd', base: '/programmes/neglected-tropical-diseases', group: 'programmes', icon: 'globe', namespace: 'programmes.neglected-tropical-diseases', requires: cap('programmes.neglected-tropical-diseases', 'read', 'report.read', 'activate', 'register', 'record', 'verify'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'reportsFacility', base: '/reports/facility', group: 'reports', icon: 'send', namespace: 'reports.facility', requires: cap('reports.facility', 'read', 'prepare', 'review', 'send', 'mappings.propose', 'mappings.decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'reportsFacilityPerformance', base: '/reports/facility-performance', group: 'reports', icon: 'chartColumn', namespace: 'reports.facility-performance', requires: cap('reports.facility-performance', 'read', 'report.read', 'register', 'receive', 'assign', 'complete', 'verify'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'synchronisation', base: '/synchronisation', group: 'integrations', icon: 'refresh', namespace: 'synchronisation', requires: cap('synchronisation', 'read', 'report.read', 'enroll', 'revoke', 'resolve'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'identityPatients', base: '/identity/patients', group: 'administration', icon: 'users', namespace: 'identity.patients', requires: cap('identity.patients', 'read', 'report.read', 'register', 'review', 'decide', 'permit'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'reportsDataQuality', base: '/reports/data-quality', group: 'administration', icon: 'clipboardCheck', namespace: 'reports.data-quality', requires: cap('reports.data-quality', 'read', 'report.read', 'detect', 'correct'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'notificationsAdmin', base: '/administration/notifications', group: 'administration', icon: 'bell', namespace: 'administration.notifications', requires: cap('administration.notifications', 'read', 'report.read', 'propose', 'decide', 'operate', 'acknowledge'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'administrationLanguages', base: '/administration/languages', group: 'administration', icon: 'languages', namespace: 'administration.languages', requires: cap('administration.languages', 'read', 'report.read', 'draft', 'decide', 'activate'), inSidebar: true, hasRecords: true, hasReports: true },

  { key: 'communityHealthWorkers', base: '/community/health-workers', group: 'community', icon: 'smartphone', namespace: 'community.health-workers', requires: cap('community.health-workers', 'read', 'report.read', 'assign', 'capture', 'refer', 'review'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'communityCitizenRequests', base: '/community/citizen-requests', group: 'community', icon: 'users', namespace: 'community.citizen-requests', requires: cap('community.citizen-requests', 'read', 'concerns', 'notices.propose', 'notices.decide'), inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'healthWorkers', base: '/administration/health-workers', group: 'administration', icon: 'users', namespace: 'administration.health-workers', requires: cap('administration.health-workers', 'read', 'report.read', 'invite', 'verify'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'subscriptions', base: '/administration/subscriptions', group: 'administration', icon: 'mail', namespace: 'administration.subscriptions', requires: cap('administration.subscriptions', 'read', 'report.read', 'select', 'approve'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'workflows', base: '/administration/workflows', group: 'administration', icon: 'workflow', namespace: 'administration.workflows', requires: cap('administration.workflows', 'read', 'report.read', 'design', 'decide', 'start'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'forms', base: '/administration/forms', group: 'administration', icon: 'fileSpreadsheet', namespace: 'administration.forms', requires: cap('administration.forms', 'read', 'report.read', 'design', 'decide', 'submit'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'integrationsExchanges', base: '/integrations/exchanges', group: 'integrations', icon: 'network', namespace: 'integrations.exchanges', requires: cap('integrations.exchanges', 'read', 'report.read', 'operate'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'documents', base: '/documents', group: 'administration', icon: 'fileText', namespace: 'documents', requires: cap('documents', 'read', 'report.read', 'upload', 'privacy', 'dispose'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'integrationsPortal', base: '/integrations/developer-portal', group: 'integrations', icon: 'plug', namespace: 'integrations.developer-portal', requires: cap('integrations.developer-portal', 'read', 'report.read', 'register', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'reportsExports', base: '/reports/exports', group: 'reports', icon: 'send', namespace: 'reports.exports', requires: cap('reports.exports', 'read', 'report.read', 'create', 'decide', 'send'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'analyticsPopulation', base: '/analytics/population', group: 'analytics', icon: 'users', namespace: 'analytics.population', requires: cap('analytics.population', 'read', 'report.read', 'propose', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'analyticsResearch', base: '/analytics/research', group: 'analytics', icon: 'database', namespace: 'analytics.research', requires: cap('analytics.research', 'read', 'report.read', 'propose', 'decide', 'release'), inSidebar: true, hasRecords: true, hasReports: true },

  { key: 'analyticsMaps', base: '/analytics/maps', group: 'analytics', icon: 'map', namespace: 'analytics.maps', requires: cap('analytics.maps', 'read', 'report.read', 'create', 'decide', 'export'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'analyticsForecasting', base: '/analytics/forecasting', group: 'analytics', icon: 'trendingUp', namespace: 'analytics.forecasting', requires: cap('analytics.forecasting', 'read', 'report.read', 'propose', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'analyticsIndicators', base: '/analytics/indicators', group: 'analytics', icon: 'chartLine', namespace: 'analytics.indicators', requires: cap('analytics.indicators', 'read', 'report.read', 'define', 'generate', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'regions', base: '/administrative-areas', group: 'administration', icon: 'map', namespace: 'administrative-areas', requires: cap('administrative-areas', 'read', 'import', 'publish'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'facilities', base: '/facilities', group: 'administration', icon: 'hospital', namespace: 'facilities', requires: cap('facilities', 'read', 'submit', 'review'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'administrationSettings', base: '/administration/settings', group: 'administration', icon: 'gauge', namespace: 'administration.settings', requires: cap('administration.settings', 'read'), inSidebar: true, hasRecords: false, hasReports: false },
  { key: 'administrationImports', base: '/imports', group: 'administration', icon: 'upload', namespace: 'administration.imports', requires: cap('administration.imports', 'read', 'upload', 'review'), inSidebar: true, hasRecords: true, hasReports: false },
  { key: 'codeSets', base: '/code-sets', group: 'administration', icon: 'book', namespace: 'code-sets', requires: cap('code-sets', 'read', 'import', 'publish'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'operationsBackups', base: '/operations/backups', group: 'operations', icon: 'archive', namespace: 'operations.backups', requires: cap('operations.backups', 'read', 'report.read', 'schedule', 'validate', 'restore', 'exercise'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'organisations', base: '/administration/organisations', group: 'administration', icon: 'hospital', namespace: 'administration.organisations', requires: cap('administration.organisations', 'read', 'report.read', 'request', 'verify', 'reject', 'administer'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'supportIncidents', base: '/support/incidents', group: 'operations', icon: 'lifeBuoy', namespace: 'support.incidents', requires: cap('support.incidents', 'read', 'report.read', 'open', 'handle', 'access.approve', 'access.revoke'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'teamAccess', base: '/team-access', group: 'administration', icon: 'keyRound', namespace: 'team-access', requires: cap('team-access', 'read', 'request', 'decide'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'accountSecurity', base: '/account-security', group: 'administration', icon: 'lock', namespace: 'account-security', requires: cap('account-security', 'read', 'invite', 'contain'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'operationsMonitoring', base: '/operations/monitoring', group: 'operations', icon: 'server', namespace: 'operations.monitoring', requires: cap('operations.monitoring', 'read', 'report.read', 'operate', 'mitigate', 'review'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'governanceConsent', base: '/governance/consent', group: 'governance', icon: 'scale', namespace: 'governance.consent', requires: cap('governance.consent', 'read', 'report.read', 'register', 'review'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'auditTrail', base: '/audit-trail', group: 'governance', icon: 'scroll', namespace: 'audit-trail', requires: cap('audit-trail', 'read'), inSidebar: true, hasRecords: true, hasReports: true },
  { key: 'account', base: '/account', group: 'overview', icon: 'user', namespace: null, requires: [], inSidebar: false, hasRecords: false, hasReports: false },
];

export type AreaStage = 'shell' | 'increment-1' | 'increment-2' | 'deferred' | 'cross-cutting';
export interface AreaAvailability {
  /** Delivery stage from docs/ui-ux/routes.json (shell and cross-cutting areas are not contract modules). */
  stage: AreaStage;
  /**
   * Whether the area is routable and shown. Interim owner decision (pending confirmation): a deferred area stays enabled only
   * when its backend and UI were delivered and merged (traceability rows with CI evidence); otherwise it is hidden and 404s.
   */
  enabled: boolean;
}

/** Explicit stage and enabled flag for every registered area. Typed by AreaKey, so a new area cannot be added without one. */
export const AVAILABILITY: Readonly<Record<AreaKey, AreaAvailability>> = {
  overview: { stage: 'shell', enabled: true },
  myWork: { stage: 'cross-cutting', enabled: true },
  myAdmin: { stage: 'cross-cutting', enabled: true },
  myAudit: { stage: 'cross-cutting', enabled: true },
  myClinic: { stage: 'cross-cutting', enabled: true },
  myRecords: { stage: 'cross-cutting', enabled: true },
  nationalOverview: { stage: 'cross-cutting', enabled: true },
  myApprovals: { stage: 'cross-cutting', enabled: true },
  dashboard: { stage: 'increment-2', enabled: true },
  dashboardFacility: { stage: 'cross-cutting', enabled: true },
  dashboardDistrict: { stage: 'cross-cutting', enabled: true },
  dashboardRegion: { stage: 'cross-cutting', enabled: true },
  surveillanceOverview: { stage: 'increment-2', enabled: true },
  surveillanceCases: { stage: 'increment-2', enabled: true },
  surveillanceNotifications: { stage: 'increment-2', enabled: true },
  surveillanceAlerts: { stage: 'deferred', enabled: true },
  reportsProgrammeDefinitions: { stage: 'deferred', enabled: true },
  surveillanceLaboratory: { stage: 'deferred', enabled: true },
  surveillanceOutbreaks: { stage: 'deferred', enabled: true },
  surveillanceVaccineSafety: { stage: 'deferred', enabled: true },
  surveillancePharmacovigilance: { stage: 'deferred', enabled: true },
  surveillanceAntimicrobialResistance: { stage: 'deferred', enabled: true },
  surveillanceMortality: { stage: 'deferred', enabled: true },
  integrationsCivilRegistration: { stage: 'deferred', enabled: true },
  surveillanceOneHealth: { stage: 'deferred', enabled: true },
  surveillanceContacts: { stage: 'deferred', enabled: true },
  emergenciesCoordination: { stage: 'deferred', enabled: true },
  logisticsCommodities: { stage: 'deferred', enabled: true },
  logisticsColdChain: { stage: 'deferred', enabled: true },
  programmesChildHealth: { stage: 'deferred', enabled: true },
  programmesMalaria: { stage: 'increment-2', enabled: true },
  programmesMalariaFacility: { stage: 'cross-cutting', enabled: true },
  programmesNcd: { stage: 'deferred', enabled: true },
  programmesMaternal: { stage: 'deferred', enabled: true },
  programmesTuberculosis: { stage: 'deferred', enabled: true },
  programmesHiv: { stage: 'deferred', enabled: true },
  programmesImmunisation: { stage: 'increment-2', enabled: true },
  communityCitizenRequests: { stage: 'cross-cutting', enabled: true },
  programmesCertificates: { stage: 'cross-cutting', enabled: true },
  programmesVaccinationCampaigns: { stage: 'deferred', enabled: true },
  programmesPreventionCampaigns: { stage: 'deferred', enabled: true },
  programmesNtd: { stage: 'deferred', enabled: true },
  reportsFacility: { stage: 'increment-2', enabled: true },
  reportsFacilityPerformance: { stage: 'increment-2', enabled: true },
  synchronisation: { stage: 'deferred', enabled: true },
  identityPatients: { stage: 'deferred', enabled: true },
  reportsDataQuality: { stage: 'deferred', enabled: true },
  notificationsAdmin: { stage: 'deferred', enabled: true },
  administrationLanguages: { stage: 'deferred', enabled: true },
  communityHealthWorkers: { stage: 'deferred', enabled: true },
  healthWorkers: { stage: 'deferred', enabled: true },
  subscriptions: { stage: 'deferred', enabled: true },
  workflows: { stage: 'deferred', enabled: true },
  forms: { stage: 'deferred', enabled: true },
  integrationsExchanges: { stage: 'deferred', enabled: true },
  documents: { stage: 'deferred', enabled: true },
  integrationsPortal: { stage: 'deferred', enabled: true },
  reportsExports: { stage: 'deferred', enabled: true },
  analyticsPopulation: { stage: 'deferred', enabled: true },
  analyticsResearch: { stage: 'deferred', enabled: true },
  analyticsMaps: { stage: 'deferred', enabled: true },
  analyticsForecasting: { stage: 'deferred', enabled: true },
  analyticsIndicators: { stage: 'deferred', enabled: true },
  regions: { stage: 'increment-1', enabled: true },
  facilities: { stage: 'increment-1', enabled: true },
  administrationImports: { stage: 'cross-cutting', enabled: true },
  administrationSettings: { stage: 'cross-cutting', enabled: true },
  codeSets: { stage: 'increment-1', enabled: true },
  operationsBackups: { stage: 'deferred', enabled: true },
  organisations: { stage: 'deferred', enabled: true },
  supportIncidents: { stage: 'deferred', enabled: true },
  teamAccess: { stage: 'increment-1', enabled: true },
  accountSecurity: { stage: 'increment-1', enabled: true },
  operationsMonitoring: { stage: 'deferred', enabled: true },
  governanceConsent: { stage: 'deferred', enabled: true },
  auditTrail: { stage: 'increment-1', enabled: true },
  account: { stage: 'shell', enabled: true },
};

/** Every registered area with its availability, including hidden ones (used only by tests and docs). */
export const ALL_AREAS: readonly (AreaDef & AreaAvailability)[] = REGISTERED.map((a) => ({ ...a, ...AVAILABILITY[a.key] }));

/** Only enabled areas: the sidebar, route matching and the router are built from this list, so hidden areas are unreachable. */
export const AREAS: readonly AreaDef[] = enabledAreas(ALL_AREAS);

export function enabledAreas<T extends AreaDef & AreaAvailability>(list: readonly T[]): T[] {
  return list.filter((a) => a.enabled);
}

export function area(key: AreaKey): AreaDef {
  const found = AREAS.find((a) => a.key === key) ?? ALL_AREAS.find((a) => a.key === key);
  if (!found) throw new Error(`Unknown area ${key}`);
  return found;
}

/** Record identifiers are opaque; they are never an access control. */
export const RECORD_ID = /^[A-Za-z0-9_-]{1,64}$/;
/** Account records are named by the sign-in subject, which the identity provider chooses: it may hold dots, colons or an @ (an email address). */
export const ACCOUNT_RECORD_ID = /^account-[A-Za-z0-9_.:@|+-]{1,255}$/;

/** Typed path builders. Every parameter is encoded. */
export const paths = {
  home: (): string => area('overview').base,
  area: (key: AreaKey): string => area(key).base,
  record: (key: AreaKey, id: string | number): string => `${area(key).base}/records/${encodeURIComponent(String(id))}`,
  reports: (key: AreaKey): string => `${area(key).base}/reports`,
};

/** Capability needed to open each kind of page. */
export function requiredFor(a: AreaDef, kind: PageKind): readonly string[] {
  // Areas without a server namespace (overview, account) list no capabilities and are open to everyone signed in;
  // the facility home lists the facility-scoped read capabilities and opens for any one of them.
  if (!a.namespace) return a.requires;
  if (kind === 'reports') return [`${a.namespace}.report.read`];
  if (kind === 'record') return [`${a.namespace}.read`];
  return a.requires;
}

export function allowed(a: AreaDef, kind: PageKind, caps: readonly string[]): boolean {
  const need = requiredFor(a, kind);
  return need.length === 0 || need.some((c) => caps.includes(c));
}

export interface Match { area: AreaDef; kind: PageKind; id?: string }

/** Match a pathname to a registered route (whole segments only). Returns null for anything unregistered or malformed. */
export function matchPath(pathname: string): Match | null {
  const parts = pathname.replace(/\/+$/, '').split('/').slice(1);
  for (const a of AREAS) {
    const base = a.base.split('/').slice(1);
    if (parts.length < base.length || !base.every((seg, i) => parts[i] === seg)) continue;
    const rest = parts.slice(base.length);
    if (rest.length === 0) return { area: a, kind: 'workspace' };
    if (a.hasReports && rest.length === 1 && rest[0] === 'reports') return { area: a, kind: 'reports' };
    if (a.hasRecords && rest.length === 2 && rest[0] === 'records') {
      let id: string;
      try { id = decodeURIComponent(rest[1]); } catch { return null; }
      return RECORD_ID.test(id) || (a.key === 'accountSecurity' && ACCOUNT_RECORD_ID.test(id)) ? { area: a, kind: 'record', id } : null;
    }
    // Not one of this area's pages: a longer registered base (for example /dashboard/facility under /dashboard) may still match.
    if (AREAS.some((b) => b !== a && b.base.startsWith(`${a.base}/`))) continue;
    return null;
  }
  return null;
}

/** Only same-origin, registered, local destinations are accepted after sign-in. */
export function safeReturnTo(raw: string | null | undefined): string | null {
  if (!raw || !raw.startsWith('/') || raw.startsWith('//') || raw.includes('\\') || /[\u0000-\u001f]/.test(raw)) return null;
  const [path] = raw.split(/[?#]/);
  return matchPath(path) || inCitizenApp(path) ? path : null;
}

export interface SidebarGroup { group: GroupKey; items: AreaDef[] }

/** Groups with at least one permitted, implemented destination. */
export function sidebar(caps: readonly string[]): SidebarGroup[] {
  return GROUP_ORDER.map((group) => ({
    group, items: AREAS.filter((a) => a.group === group && a.inSidebar && allowed(a, 'workspace', caps)),
  })).filter((g) => g.items.length > 0);
}

/** The sidebar item that is active for a path: whole-segment match, details and reports keep their parent. */
export function activeArea(pathname: string): AreaKey | null {
  return matchPath(pathname)?.area.key ?? null;
}

export const LAST_ROUTE_KEY = 'medisentria.lastRoute';
