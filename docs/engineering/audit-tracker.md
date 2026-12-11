# Audit tracker

One row per merged PR/commit. HealthCore reuse column says what was reused from `third_party/healthcore` (or "none, reason").

| Date | PR | Module | Commit | CI run | HealthCore reused | New code | Gaps / state |
|---|---|---|---|---|---|---|---|
| 2026-12-11 | (this PR) | process | - | - | n/a | Owner rules in CLAUDE.md, this tracker | - |

## Module queue

| Module | State | Branch |
|---|---|---|
| CORE-02 | IN_PROGRESS | build/claude-core02-tenant-lifecycle |
| CORE-04 | IN_PROGRESS | build/claude-core04-health-workers |
| CORE-05 | IN_PROGRESS | build/claude-core05-patient-identity |
| CORE-08 | IN_PROGRESS | build/claude-core08-consent-governance |
| CORE-24 | IN_PROGRESS | build/claude-core24-bilingual-config |
| MS-15 | IN_PROGRESS | build/claude-ms15-hiv |
| CORE-13, 21, 22; MS-16..22, 24..28, 30 | UNSTARTED | - |
| PR #17 evidence collision fix | to port onto main (old base, V11 clash) | build/evidence-event-collision-v3.82 |
| 2026-12-11 | #25 | CORE-08 consent and information governance | see PR | local CI-equivalent (JDK 25, PostgreSQL 16, `gradle migrateSchema check bootJar`): pass; GitHub Actions blocked by billing | none (binding: EXCLUDE, OHN owns consent) | policies, consent refs, withdrawals, rights cases; review fixes: policy activation lock, reviewer reference on retired policies | PARTIAL: OHN adapter unwired, no Playwright |
| 2026-12-11 | see PR | CORE-02 organisation and tenant lifecycle | see PR | local CI-equivalent: pass | concepts only (lifecycle states, suspension continuity); no code | request/verify/approve/suspend/offboard with separation of duties | PARTIAL: no provisioning, no real-stack test |
| 2026-12-11 | see PR | CORE-04 health worker registry | see PR | local CI-equivalent: pass | concept only (credential-compliance audit); no code | invite/verify/grant/revoke/end with licence-bounded grants | PARTIAL: no national register lookup |
| 2026-12-11 | see PR | CORE-05 patient identity and MPI | see PR | local CI-equivalent: pass | HealthCore FellegiSunterMatcher (called directly) | link/merge/split review, national link permits, correction notices; fix: audited reads writable | PARTIAL: OHN national MPI not called |
| 2026-12-11 | see branch | CORE-21 system monitoring and administration | see branch | local CI-equivalent: see report | none (binding: NATIVE) | detect/triage/mitigate/verify/review with separation of duties and telemetry personal-data guard | PARTIAL: no telemetry ingestion, no real-stack test |
| 2026-12-11 | see branch | CORE-23 backup and disaster recovery | build/claude-core23-backup-recovery | local CI-equivalent: pass | none (binding: NATIVE) | schedule/validate/restore/exercise with separation of duties, step-up, isolated restore, replay consistency; also repaired merge-damaged seed SQL and stubbed e2e blocks | PARTIAL: operator-reported evidence, fixed storage list, no real-stack test |
| 2026-12-11 | see PR | CORE-24 bilingual Cameroon configuration | see PR | local CI-equivalent: pass | none (binding: NATIVE) | EN/FR label and calendar releases, Douala time, XAF rules, independent approval | PARTIAL: releases not yet consumed by app |
| 2026-12-11 | see PR | CORE-23 backup and disaster recovery | see PR | local CI-equivalent: pass | none (binding: NATIVE) | encrypted Cameroon-region backups, independent validation, isolated restore, exercises; repaired seed and e2e spec on main | PARTIAL: operator-reported evidence, regions hard-coded |
| 2026-12-11 | see PR | CORE-21 system monitoring | see PR | local CI-equivalent: pass | none (binding: NATIVE) | SLO incidents, triage, authorised mitigation, independent recovery, reviews | PARTIAL: no telemetry ingestion |
| 2026-12-11 | see PR | MS-15 HIV/AIDS programme | see PR | local CI-equivalent: pass | none in HealthCore; reuses EpisodeService, PackService | enrolment, verified milestones, follow-up, suppressed cascade | PARTIAL: no export, no facility scope |
| 2026-12-11 | see PR | MS-16 tuberculosis programme | see PR | local CI-equivalent: pass | none in HealthCore; reuses EpisodeService, PackService | confirmed-episode linking, verified milestones, acknowledged transfers | PARTIAL: no scoping, no export |
| 2026-12-11 | see PR | MS-24 mortality and morbidity surveillance | see PR | local CI-equivalent: pass | HealthCore crvs-mortuary definitions only (MCCD fields) | ported from unmerged platform-integration branch; certificates, coding, review, disclosure-safe report | PARTIAL: no MS-33 feed, no scoping |
| 2026-12-11 | see PR | CORE-13 subscription licensing and entitlements | see PR | local CI-equivalent: pass | concepts only (lifecycle, kill-switch) | plans, independent approval, statutory functions never licensed | PARTIAL: no consumers, no billing |
| 2026-12-11 | see PR | CORE-22 support and incident management | see PR | local CI-equivalent: pass | none (binding: NATIVE) | cases, routing, bounded support access with privacy approval, auto-revoke | PARTIAL: access not wired to identity sessions |
| 2026-12-11 | see PR | MS-17 neglected tropical diseases | see PR | local CI-equivalent: pass | none in HealthCore; reuses PackService, EpisodeService, PopulationService | cases, cohorts, verified events, coverage | PARTIAL: no export, no scoping |
| 2026-12-11 | see PR | MS-28 disease prevention campaigns | see PR | local CI-equivalent: pass | none (HealthCore programs-immunization EXCLUDED per binding review); reuses MEDISENTRIA MS-12 campaign pattern and MS-02 PopulationService.approvedDenominator, Disclosure.freshness | new: pc_* tables, PreventionCampaignService/Controller, prevention page | PARTIAL: opaque site/lot refs, no void, no pack link |
| 2026-12-11 | see PR | MS-19 maternal and neonatal health | see PR | local CI-equivalent: pass | HealthCore FellegiSunterMatcher; PackService; CHW iCCM excluded per binding decision | episodes, verified mother-newborn links, services, referrals, suppressed report | PARTIAL: no export, no scoping |
| 2026-12-11 | see PR | MS-20 child health and nutrition | see PR | local CI-equivalent: pass | HealthCore FellegiSunterMatcher; ImmunisationService, PackService, PopulationService; chw-homecare triage excluded | governed criteria, verified measurements, computed classification, referrals | PARTIAL: criteria UI absent, no export |
| 2026-12-11 | see PR | MS-26 One Health surveillance | see PR | local CI-equivalent: pass | CORE-01 geography, MS-09 lab_result, MS-07 incidents, Gate/audit/Disclosure; nothing in HealthCore | signals, independent validation, referrals, incident links, feedback | PARTIAL: tenant-level scope, no external authority API, no export |
| 2026-12-11 | see PR | MS-21 community health workers | see PR | local CI-equivalent: pass | HealthWorkerService registry, offline device registry, Gate/audit; chw-homecare triage excluded | CHW tasks, visits, referrals, supervisor review | PARTIAL: no signed offline sync, opaque catchment, real-stack spec broken on main |
| 2026-12-11 | see PR | MS-18 noncommunicable diseases | see PR | local CI-equivalent: pass | none in HealthCore (binding: NATIVE); reuses EpisodeService, PackService, HIV pattern | cohort enrolment by clinician, verified coded monitoring, follow-up, restricted detail | PARTIAL: single condition, no export |
2026-12-11 | see PR | MS-30 forecasting | see PR | local CI-equivalent: pass | binding NATIVE (nothing reused); ported from build/claude-platform-integration | seasonal-naive baseline, documented forecasts, holdout validation, drift check | PARTIAL: baseline model only
2026-12-11 | see PR | MS-25 civil registration integration | see PR | local CI-equivalent: pass | ported from build/claude-platform-integration; crvs-mortuary definitions via MS-24 | death notices, attempts, receipts, completeness report (mock transport) | PARTIAL: role name differs from master (civil_liaison), mock transport, no export
2026-12-11 | see PR | MS-28 disease prevention campaigns | see PR | local CI-equivalent: pass | nothing in HealthCore (programs-immunization excluded); MS-12 campaign pattern, PopulationService, Disclosure | plan/approve, allocations, deliveries, reconciliation, coverage report | PARTIAL: free-text sites/lots, no void, tenant-wide scope, no export
| 2026-12-11 | see PR | MS-27 medical commodity monitoring | see PR | local CI-equivalent: pass | HealthCore pharmacy-inventory concepts (FEFO, horizon) re-expressed; facility registry; MS-14 pattern | snapshots, approved conversions, status rules, redistribution, report | PARTIAL: tenant-wide scope, no source connector, no export |
| 2026-12-11 | see PR | MS-22 antimicrobial resistance | see PR | local CI-equivalent: pass | binding NATIVE; reuses LaboratoryService results, HealthCore-adapted CodeSystems (SNOMED/ATC), Gate/audit/step-up | observations, independent validation, dedup, approved aggregates | PARTIAL: codes flagged not enforced, free-text scope, no export |
| 2026-12-11 | see PR | PR #17 port (evidence collision) | see PR | local CI-equivalent: pass | ported from build/first-product-slice commits 97f2c62..28d7690 | revision trigger as new migration V2026121150, runtime guard, malformed-chain checks | none known |
| 2026-12-11 | see PR | MS-07/MS-08 gap closure (handover withdrawal, contact report suppression) | build/claude-gaps-ms-a | local CI-equivalent: pass | reused MEDISENTRIA Disclosure rules; nothing in HealthCore | V2026121230 ob_transfer_cancel, cancelTransfer, publishedReport | PARTIAL: MS-01..09 remaining gaps (geographic scoping, governed exports, protocol/purpose registers, retention scheduler) OPEN |
