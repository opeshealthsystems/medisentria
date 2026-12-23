import type { AreaKey } from '../routes';
import type { Key } from '../i18n';

/** How a figure reads: act = somebody must act when it is above zero, wait = work is waiting, plain = information. */
export type Weight = 'act' | 'wait' | 'plain';
export interface CardFigure { at: string; label: Key; weight?: Weight; percent?: boolean }
export interface CardSource { path: string; figures: CardFigure[] }

const f = (at: string, label: Key, weight: Weight = 'plain', percent = false): CardFigure => ({ at, label, weight, percent });
const CASES = '/surveillance/report';

/**
 * The figures each area already publishes in its own report, shown on the home page. A card asks only when the person holds that area's report permission
 * (`<area>.report.read`), which is the permission the server checks for the same address.
 */
export const HOME_CARDS: Partial<Record<AreaKey, CardSource>> = {
  surveillanceOverview: { path: CASES, figures: [f('classified', 'repClassified'), f('signalsPendingClassification', 'repPending', 'wait'), f('notificationsOverdue', 'repOverdue', 'act')] },
  surveillanceCases: { path: CASES, figures: [f('signalsPendingClassification', 'repPending', 'wait'), f('quarantined', 'repQuarantined', 'wait'), f('classified', 'repClassified')] },
  surveillanceNotifications: { path: CASES, figures: [f('notificationsOverdue', 'repOverdue', 'act'), f('notificationsAwaitingReceipt', 'repAwaiting', 'wait'), f('notificationsEscalated', 'repEscalated', 'act')] },
  surveillanceAlerts: { path: '/surveillance/alerts/report', figures: [f('signals', 'alSignals', 'wait'), f('reviewed', 'alReviewed'), f('inconclusive', 'alInconclusive', 'wait')] },
  surveillanceOutbreaks: { path: '/surveillance/outbreaks/report', figures: [f('openIncidents', 'obRepOpen', 'wait'), f('confirmed', 'obRepConf', 'act'), f('tasksOverdue', 'obRepOverdue', 'act')] },
  surveillanceContacts: { path: '/surveillance/contacts/report', figures: [f('contacts', 'ctRepContacts'), f('followedUp', 'ctRepFollowed'), f('unreachable', 'ctRepUnreachable', 'wait')] },
  surveillanceVaccineSafety: { path: '/surveillance/vaccine-safety/report', figures: [f('reports', 'vsRepTotal'), f('serious', 'vsRepSerious', 'act'), f('awaitingAssessment', 'vsRepAwaiting', 'wait')] },
  surveillancePharmacovigilance: { path: '/surveillance/pharmacovigilance/report', figures: [f('reports', 'pvRepTotal'), f('serious', 'pvRepSerious', 'act'), f('awaitingAssessment', 'pvRepAwaiting', 'wait')] },
  surveillanceMortality: { path: '/surveillance/mortality/report', figures: [f('outcomeCompletenessPercent', 'moRepCompleteness', 'plain', true), f('openDiscrepancies', 'moRepOpen', 'wait')] },
  integrationsCivilRegistration: { path: '/integrations/civil-registration/report', figures: [f('registered', 'cvs.REGISTERED'), f('pendingRegistration', 'cvRepPendingReg', 'wait'), f('rejected', 'cvRepRejected', 'act')] },
  emergenciesCoordination: { path: '/emergencies/coordination/report', figures: [f('open', 'ecRepOpen', 'act'), f('escalationsPending', 'ecRepEscalations', 'wait'), f('communicationsPendingApproval', 'ecRepPending', 'wait')] },
  logisticsCommodities: { path: '/logistics/commodities/report', figures: [f('stockouts', 'areafig.STOCKOUTS', 'act'), f('expiryRisk', 'areafig.STOCK_EXPIRY_RISK', 'wait'), f('activeFacilitiesNotReporting', 'areafig.STOCK_NOT_REPORTING', 'wait')] },
  logisticsColdChain: { path: '/logistics/cold-chain/report', figures: [f('openExcursions', 'ccRepOpenExcursions', 'act'), f('openQuarantines', 'ccRepOpenQuarantines', 'wait'), f('readings', 'homeReadings')] },
  programmesChildHealth: { path: '/programmes/child-health/report', figures: [f('screeningCoveragePercent', 'chRepCoverage', 'plain', true), f('unverifiedMeasurements', 'chRepUnverified', 'wait')] },
  programmesMalaria: { path: '/programmes/malaria/report', figures: [f('cells:CONFIRMED_CASES', 'malRepConfirmed'), f('cells:TESTED_POSITIVE', 'malRepPositive'), f('cells:DEATHS', 'malRepDeaths', 'act')] },
  programmesNcd: { path: '/programmes/noncommunicable-diseases/report', figures: [f('followUpAdherencePercent', 'ncdRepAdherence', 'plain', true), f('unverifiedMonitoring', 'ncdRepUnverified', 'wait')] },
  programmesMaternal: { path: '/programmes/maternal-health/report', figures: [f('referrals', 'mnRepReferrals'), f('unverifiedEvents', 'mnRepUnverified', 'wait'), f('unverifiedNewbornLinks', 'mnRepLinks', 'wait')] },
  programmesTuberculosis: { path: '/programmes/tuberculosis/report', figures: [f('followUpOverdue', 'tbRepOverdue', 'act'), f('pendingTransfers', 'tbRepPendingTransfers', 'wait'), f('unverifiedMilestones', 'tbRepUnverified', 'wait')] },
  programmesHiv: { path: '/programmes/hiv/report', figures: [f('suppressedPercentOfTested', 'hivRepPercent', 'plain', true), f('followUpOverdue', 'hivRepOverdue', 'act'), f('unverifiedMilestones', 'hivRepUnverified', 'wait')] },
  programmesImmunisation: { path: '/programmes/immunisation/report', figures: [f('people', 'imRepPeople'), f('activeDoses', 'imRepDoses'), f('peopleWithOverdueDoses', 'imRepOverdue', 'act')] },
  reportsFacility: { path: '/reports/government/summary', figures: [f('validated', 'grValidated', 'wait'), f('sendFailed', 'grSendFailed', 'act'), f('accepted', 'grAccepted')] },
  reportsFacilityPerformance: { path: '/reports/performance/overview', figures: [f('completenessPercent', 'perfOverall', 'plain', true), f('noReport', 'perfs.NO_REPORT_RECEIVED', 'act'), f('openTasks', 'perfOpenTasks', 'wait')] },
  reportsProgrammeDefinitions: { path: '/reports/programme-definitions/report', figures: [f('count:byState.ACTIVE', 'pks.ACTIVE'), f('packs', 'pkTotal'), f('failedFixtureRuns', 'pkFailedRuns', 'act')] },
  reportsDataQuality: { path: '/reports/data-quality/report', figures: [f('sum:unresolvedBySeverity', 'dqUnresolved', 'wait'), f('resolved', 'dqResolved')] },
  reportsExports: { path: '/reports/exports/report', figures: [f('drafts', 'exps.DRAFT', 'wait'), f('approved', 'exps.APPROVED'), f('sent', 'exps.SENT')] },
  communityHealthWorkers: { path: '/community/health-workers/report', figures: [f('visitsCompleted', 'chwrVisits'), f('overdue', 'chwrOverdue', 'act'), f('referralsUnacknowledged', 'chwAwaiting', 'wait')] },
  identityPatients: { path: '/identity/patients/report', figures: [f('sourceRecords', 'piRepRecords'), f('openCandidates', 'piRepOpen', 'wait'), f('pendingChanges', 'piRepPending', 'wait')] },
  notificationsAdmin: { path: '/administration/notifications/report', figures: [f('acknowledgedOnTime', 'ntOnTime'), f('deliveryFailures', 'ntFailures', 'act'), f('overdueUnacknowledged', 'ntOverdue', 'act')] },
  healthWorkers: { path: '/administration/health-workers/report', figures: [f('active', 'hws.ACTIVE'), f('invited', 'hws.INVITED', 'wait'), f('licenceExpired', 'hwrExpired', 'act')] },
  workflows: { path: '/administration/workflows/report', figures: [f('running', 'wfRunning'), f('finished', 'wfFinished')] },
  documents: { path: '/documents/report', figures: [f('quarantined', 'docQuarantined', 'wait'), f('infected', 'docInfected', 'act'), f('heldPastRetention', 'docHeldPast', 'wait')] },
  integrationsExchanges: { path: '/integrations/exchanges/report', figures: [f('outboxPending', 'exPending', 'wait'), f('quarantined', 'exQuarantined', 'wait'), f('outboxDeadLettered', 'exDead', 'act')] },
  synchronisation: { path: '/synchronisation/report', figures: [f('transactions', 'syncTotal'), f('applied', 'syncApplied'), f('conflictsOpen', 'syncConflictsOpen', 'act')] },
  analyticsPopulation: { path: '/analytics/population/report', figures: [f('coveragePercent', 'popCoverage', 'plain', true), f('approvedVersions', 'popApprovedCurrent'), f('pendingVersions', 'popPending', 'wait')] },
  analyticsForecasting: { path: '/analytics/forecasting/report', figures: [f('models', 'fcModelsTotal'), f('runs', 'fcRunsTotal'), f('flaggedModels', 'fcFlaggedCount', 'act')] },
  analyticsIndicators: { path: '/analytics/indicators/report', figures: [f('published', 'indistate.PUBLISHED'), f('drafts', 'indistate.DRAFT', 'wait'), f('snapshots', 'indiSnapshots')] },
  analyticsMaps: { path: '/analytics/maps/report', figures: [f('count:snapshotsByState.APPROVED', 'mapstate.APPROVED'), f('count:snapshotsByState.EXPORTED', 'mapstate.EXPORTED'), f('count:snapshotsByState.DRAFT', 'mapstate.DRAFT', 'wait')] },
  analyticsResearch: { path: '/analytics/research/report', figures: [f('count:requestsByState.APPROVED', 'resstate.APPROVED'), f('count:requestsByState.PROPOSED', 'resstate.PROPOSED', 'wait'), f('count:outputsByState.DRAFT', 'vizOutputsWaiting', 'wait')] },
  organisations: { path: '/administration/organisations/report', figures: [f('active', 'tls.ACTIVE'), f('awaitingDecision', 'tlRepAwaiting', 'wait'), f('suspended', 'tls.SUSPENDED', 'wait')] },
  supportIncidents: { path: '/support/incidents/report', figures: [f('open', 'supRepOpen', 'wait'), f('breached', 'supRepBreached', 'act'), f('responded', 'supRepResponded')] },
  operationsBackups: { path: '/operations/backups/report', figures: [f('passed', 'brs.PASSED'), f('scheduled', 'brs.SCHEDULED'), f('unresolvedExceptions', 'brRepExceptions', 'act')] },
  operationsMonitoring: { path: '/operations/monitoring/report', figures: [f('open', 'monrOpen', 'act'), f('incidents', 'monrIncidents')] },
  governanceConsent: { path: '/governance/consent/report', figures: [f('active', 'igstate.ACTIVE'), f('rightsOpen', 'igRepRightsOpen', 'wait'), f('noticesPending', 'igRepNoticesPending', 'wait')] },
};

/** The figure at its place in the report: a number, or null when the report has none or withholds it (then it is said in words, never as zero). */
export function readFigure(report: unknown, at: string): number | null {
  const r = report as Record<string, unknown> | null;
  if (!r || typeof r !== 'object') return null;
  if (at.startsWith('sum:')) {
    const parts = r[at.slice(4)];
    return parts && typeof parts === 'object' ? Object.values(parts as Record<string, number>).reduce((a, b) => a + (Number(b) || 0), 0) : null;
  }
  if (at.startsWith('count:')) { // one state of a count by state: the server lists only the states that occur, so a state left out of a report that was read is a true zero
    const [map, state] = at.slice(6).split('.');
    const counts = r[map];
    return counts && typeof counts === 'object' ? Number((counts as Record<string, number>)[state] ?? 0) : null;
  }
  if (at.startsWith('cells:')) {
    const cell = (Array.isArray(r.cells) ? (r.cells as { indicator: string; value: number | null; suppressed: boolean }[]) : []).find((c) => c.indicator === at.slice(6));
    return cell && !cell.suppressed ? cell.value : null;
  }
  const v = r[at];
  const n = typeof v === 'string' && v.trim() !== '' ? Number(v) : v;
  return typeof n === 'number' && Number.isFinite(n) ? n : null;
}
