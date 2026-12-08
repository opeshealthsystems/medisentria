# National SaaS Engineering — cumulative register v3.37

Previous complete register preserved below; run 037 appended.

---

# National SaaS Engineering — cumulative register v3.36

Previous complete register preserved below; run 036 appended.

---

# National SaaS Engineering — cumulative register v3.35

The complete previous Markdown register is preserved below; run 035 is appended.

---

# Cumulative engineering register v3.32 — 32 runs

# Cumulative engineering register v3.31 — 31 runs

# Cumulative engineering register v3.29 — 29 runs

# Cumulative engineering register v3.12 — Run 12

## CMR-NHP-RUN-012 — 2026-12-04

Cameroon only; bounded legacy CRVS and mortuary write-path containment on HealthCore draft PR 44.

Commit: [62e6b75389988af304d7023a09a8bcda73b9cc4b](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/62e6b75389988af304d7023a09a8bcda73b9cc4b).
Fail closed on legacy raw CRVS write and unauthenticated mortuary release; retain endpoint signatures, existing permission annotations and audit annotation; no repository access. Raw birth/death registration and legacy release intentionally unavailable until verified replacement workflows. No CRVS starter compile correction in this increment.

Checked PR head and draft state before constructing and reviewing two-file commit; used non-force expected-head ref update. First subsequent PR read returned old head; second read confirmed new head, source patch and newly triggered CI. No repeated write.

### New tests — pending
- legacyMortuaryReleaseFailsClosedWithoutLookingUpOrMutatingRecords
- legacyRawCrvsWriteCannotAssertCustodyReleaseOrCertificate

### Actual CI evidence

PR [44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — head `62e6b75389988af304d7023a09a8bcda73b9cc4b`, draft.
- previous_ci: [47381655528](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655528) — failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655528/job/145211420807): failure
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655528/job/145212138272): success
  - [isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655528/job/145212139817): skipped
- previous_ci: [47381655517](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517) — failure
  - [Java build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145211390413): failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145211390875): failure
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145211390932): success
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145211391328): success
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145212162183): success
  - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145212652292): skipped
  - [container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145212653908): skipped
- ci: [47391811090](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090) — in_progress
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875258): success
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875555): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875679): in_progress
  - [Java build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875736): in_progress
- ci: [47391811106](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811106) — in_progress
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811106/job/145246875842): in_progress

PR [217](https://github.com/Opesware-Technologies/ohn/pull/217) — head `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`, draft.
- ci: [47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [Java enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
- ci: [47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
  - [postgres proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

PR [218](https://github.com/Opesware-Technologies/ohn/pull/218) — head `20cfbeff78d8a9857641acaa3ea63af374f80d16`, draft.
- ci: [47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [Java enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### Verified preceding-head tests
[145211390413](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517/job/145211390413) on `d655a52a010b0fe1a9c0b1015c83beb72e97b8ac`: 23/23 selected component tests, zero failures/errors/skips for listed classes. Overall job failed later at CRVS compilation.
- HospitalOpsServiceTest: 4/4
- SurgicalPerioperativeTest: 8/8
- TelemedicinePersistenceMappingTest: 5/5
- TelemedicineStarterTest: 2/2
- BiomedicalColdChainStarterTest: 4/4

Unchanged PR 217 head and successful PostgreSQL job rechecked; no new proof execution. Six synthetic component groups only.

### Open findings and limitations
- RUN12-LEGACY-CRVS (patched_pending_execution): Fail closed on legacy raw CRVS write and unauthenticated mortuary release; retain endpoint signatures, existing permission annotations and audit annotation; no repository access. Raw birth/death registration and legacy release intentionally unavailable until verified replacement workflows. No CRVS starter compile correction in this increment.
- RUN12-LEGACY-SURGERY (component_unit_tests_passed): HospitalOpsServiceTest 4/4 passed on preceding head including three legacy surgical scope regressions; no full application or database proof.
- RUN12-CRVS-COMPILE (open): Prior Java build reports five missing method invocations: setMccdUnderlyingCauseIcd10, setMortuaryBayTag, registerCrvsEvent, getMortuaryBayTag, setMortuaryBayTag. Starter test also references nonexistent registerVitalEvent. Evidence-safe registration, authenticated independent custody approvals, scoped lookup, clinical certification authority and replacement birth workflow still missing. Legacy containment does not fix the starter.
- RUN11-TELEMED-STORAGE (component_unit_tests_passed_integration_skipped): TelemedicineStarterTest 2/2 passed; persistence mapping 5/5. Actual multi-DB migration/round-trip job skipped; no DB migration proof.
- RUN11-OTHER-OPS (open): Legacy raw surgical scheduling and PACU endpoints, required clinical fields, participant authorization, biomedical evidence remain open. Completion scope correction does not prove checklist authenticity.
- RUN11-OHN (open): Historical secret scan, npm audit and typecheck failed on both unchanged heads; owner-led potential live credential classification/rotation required. No secret values accessed. Unit/container skipped.
- RUN11-RELEASE (open): Full product applications, national-scale load, disaster recovery and institutional/clinical/financial/legal authorization still unverified.

All eight release gates open.
No merge, production deployment, history rewrite, archive deletion/modification, credential rotation, terminology modification, scanning bypass, real transactions or approval assumptions. Synthetic unit mocks only. No local Java or database test execution.

Next: Verify two new denial tests; design and implement evidence-preserving facility-scoped CRVS draft registration and independently authenticated custody approvals; resolve five compiler errors without inventing clinical evidence; continue actual database and other security verification.

---

## Preserved historical register v3.11

# Cumulative engineering register v3.11 — Run 11

## Run 11 — CMR-NHP-RUN-011
Date: 2026-12-04. Parent: CMR-NHP-RUN-010. Cameroon only.

Legacy completeSurgeryWithWhoGate now requires active facility, uses findByIdAndFacilityId and rejects mismatched repository result before mutation; original checklist gate preserved.

- Commit: [01e40f868789e8330cc75728bcff251eabc76bff](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/01e40f868789e8330cc75728bcff251eabc76bff)
- Commit: [d655a52a010b0fe1a9c0b1015c83beb72e97b8ac](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/d655a52a010b0fe1a9c0b1015c83beb72e97b8ac)
Existing blood verification and surgical checklist assertions retained; fixture now supplies active facility and scoped mock.
PR head read immediately after first commit was inconsistent; stopped, re-read head and both file blobs, confirmed expected source commit and unchanged test blob, then committed tests. Final head confirmed.
New tests (pending):
- legacySurgicalCompletionRejectsMissingFacilityBeforeLookup
- legacySurgicalCompletionRejectsForeignScheduleWithoutUnscopedLookup
- legacySurgicalCompletionRejectsUnexpectedRepositoryScopeMismatch

### Actual CI snapshots

PR [44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — head `d655a52a010b0fe1a9c0b1015c83beb72e97b8ac`
- [Run 47369417069](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417069): failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417069/job/145167954340): failure
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417069/job/145168769839): success
  - [isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417069/job/145168772158): skipped
- [Run 47369417103](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103): failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167955898): failure
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956432): success
  - [Java build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956524): failure
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956690): success
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145168757408): success
  - [container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145169455401): skipped
  - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145169456133): skipped
- [Run 47381655528](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655528): pending
- [Run 47381655517](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47381655517): pending
PR [217](https://github.com/Opesware-Technologies/ohn/pull/217) — head `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [Java enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): success
  - [postgres proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
PR [218](https://github.com/Opesware-Technologies/ohn/pull/218) — head `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [Java enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

Prior-head test evidence: [Java build logs](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956524) — 20/20 selected tests (8 surgery, 5 telemedicine mapping, 2 telemedicine starter, 4 biomedical, 1 HospitalOps). Full build failed at CRVS.

### Findings
- RUN11-LEGACY-SURGERY (patched_pending_execution): Legacy completeSurgeryWithWhoGate now requires active facility, uses findByIdAndFacilityId and rejects mismatched repository result before mutation; original checklist gate preserved.
- RUN11-TELEMED-STORAGE (component_unit_tests_passed_integration_skipped): TelemedicineStarterTest 2/2 passed; persistence mapping 5/5. Actual multi-DB migration/round-trip job skipped; no DB migration proof.
- RUN11-CRVS (open): Five compiler errors: setMccdUnderlyingCauseIcd10, setMortuaryBayTag, registerCrvsEvent, getMortuaryBayTag, setMortuaryBayTag. Existing test uses nonexistent registerVitalEvent and expects unauthenticated release. Source lacks authenticated dual approvals, complete evidence storage; legacy release and raw record endpoint unsafe. Do not fabricate certificate or release.
- RUN11-OTHER-OPS (open): Legacy raw surgical scheduling and PACU endpoints, required clinical fields, participant authorization, biomedical evidence remain open. Completion scope correction does not prove checklist authenticity.
- RUN11-OHN (open): Historical secret scan, npm audit and typecheck failed on both unchanged heads; owner-led potential live credential classification/rotation required. No secret values accessed. Unit/container skipped.
- RUN11-RELEASE (open): Full product applications, national-scale load, disaster recovery and institutional/clinical/financial/legal authorization still unverified.

Unchanged PR 217 proof head and successful job rechecked; no new execution. Six synthetic component groups only.
All eight production release gates remain open.
No merge, production deployment, history rewrite, archive change/deletion, credentials rotation, terminology edits, scanning bypass, real transactions or approval assumptions. Synthetic mocks only; no local Java or DB execution.
Next: Check new CI tests; prioritize CRVS evidence-safe registration and legacy release bypass remediation without enabling unsupported custody release. Verify database migration and remaining tenant and PACU evidence controls.

---

## Preserved previous cumulative register

# Cumulative engineering register v3.10 — Run 10
4 December 2026 · Cameroon only · Draft engineering evidence, not release authorization.

## Run 10 — CMR-NHP-RUN-010
[204c9f1b8cb2b7466d38293d0d23157368d6ff86](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/204c9f1b8cb2b7466d38293d0d23157368d6ff86) — Confirmed 26-character ASYNC_STORE_AND_FORWARD_2G exceeds old 24-character entity and schema. Forward-only Liquibase widening to VARCHAR(32) and JPA length=32; previous changesets preserved; both known master changelogs include migration. Existing API vocabulary unchanged. Unit regression covers four adaptations; PostgreSQL test adds synthetic INSERT/SELECT with rollback. No database execution yet.

Prioritized verified storage incompatibility over unsafe mechanical CRVS compilation fix. Chose 32-character widening to keep current API mode strings; no narrowing rollback. Actual prior-version upgrade and non-PostgreSQL dialect verification remain open.

### CI evidence (prior and new revisions)
#### [PR 44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `204c9f1b8cb2b7466d38293d0d23157368d6ff86`
- previous_ci: [Run 47358624232](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624232): **failure**
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624232/job/145129785218): failure
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624232/job/145130412465): success
  - [isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624232/job/145130412890): skipped
- previous_ci: [Run 47358624275](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275): **failure**
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785446): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785725): failure
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785795): success
  - [Java build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785985): failure
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145130449362): success
  - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145130830354): skipped
  - [container image build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145130830880): skipped
- ci: [Run 47369417103](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103): **in_progress**
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167955898): in_progress
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956432): success
  - [Java build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956524): in_progress
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417103/job/145167956690): success
- ci: [Run 47369417069](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417069): **in_progress**
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47369417069/job/145167954340): in_progress
#### [PR 217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- ci: [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): **failure**
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
- ci: [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): **success**
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
#### [PR 218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- ci: [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): **failure**
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### Prior revision test results
On `48a63ca7efa9170e5faa79e05f3ad7166fd4cf61`, [Java 25 job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785985) logged 8 surgical, 5 Telemedicine mapping, 1 Telemedicine starter and 4 Biomedical tests passing (18 total; zero failures, errors or skips within these four classes). Whole build failed at CRVS.

### Findings
- RUN10-TELEMED-STORAGE (patched_pending_execution): Confirmed 26-character ASYNC_STORE_AND_FORWARD_2G exceeds old 24-character entity and schema. Forward-only Liquibase widening to VARCHAR(32) and JPA length=32; previous changesets preserved; both known master changelogs include migration. Existing API vocabulary unchanged. Unit regression covers four adaptations; PostgreSQL test adds synthetic INSERT/SELECT with rollback. No database execution yet.
- RUN10-CRVS-COMPILE (open): Five production compilation errors remain: setMccdUnderlyingCauseIcd10, setMortuaryBayTag twice, registerCrvsEvent and getMortuaryBayTag. Existing test references missing registerVitalEvent. Source confirms unsafe unscoped lookup, fictitious default bay/facility, insufficient MCCD evidence, unverified dual custody, national ID in compartment, legacy release and raw entity bypass. No change to these unsafe flows.
- RUN10-SURGICAL (component_unit_tests_passed): Eight surgical unit tests passed on prior head. Legacy endpoint scope and PACU required induction agent/anesthetist evidence and unsupported ASA default remain unresolved; no actual DB proof.
- RUN10-OHN (open): General CI still fails secret scan, npm audit and typecheck; unit/container skipped. Owner-led classification and rotation of possible live credentials needed; no secret contents read.
- RUN10-CARRY (open): Participant-level media authorization, biomedical evidence, CRVS authenticated independent approvals, full products, national-scale load/DR and institutional approvals remain open.

Unchanged OHN proof head and successful job rechecked. No new execution. Six synthetic groups remain component proofs only.

All eight production gates remain open. Fast-forward only, expected head lease; no merge, production deployment, history rewrite, archive change/deletion, credentials rotation, terminology edits, scanning bypass, real transactions or approval assumptions. Synthetic test fixtures only. No local Java or database test execution.

Next: Inspect new CI logs and validate migration/transport tests. Resolve CRVS compilation through evidence-safe draft registration and independently authenticated custody workflow, including legacy endpoint bypasses; do not enable unsafe release. Continue scoped tenant and PACU evidence work.

## Preserved historical register v3.9

# Cumulative engineering register v3.7 — Run 07
4 December 2026 · Cameroon only · Draft engineering evidence, not release authorization.

## Preserved historical register (v3.6)

# MEDISENTRIA & MEDIFINIA — cumulative engineering register v3.5
Cameroon only · 4 December 2026 · Draft engineering evidence, not release authorization.
## Run 05 — CMR-NHP-RUN-005
The previous surgical gate correction is now verified: 5 tests, 0 failures, 0 errors, 0 skipped in each of three CI jobs on `86785757f36026fb20b9a5286bb92e0abff3c7a5`. Overall builds still failed at biomedical and telemedicine compilation.
### Bounded increment
Two commits on existing draft PR #44; API records preserved. Five invalid accessors replaced with actual entity methods. Two synthetic mock-repository regression tests added, not yet executed.
- [7e6fa4a7101ad923f336965d3c21228aa633379b](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/7e6fa4a7101ad923f336965d3c21228aa633379b): Map practitioner to clinicianId, low bandwidth to lowBandwidthAudioMode and room token to signalingRoomToken; five invalid accessor invocations corrected, API records unchanged.
- [899231e8a46386a9803f7e8f539cb0080463f60b](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/899231e8a46386a9803f7e8f539cb0080463f60b): Two synthetic mock-repository regression tests: provisioning mapping and audio fallback/restoration with existing signaling reference.
### CI snapshot
#### [PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `899231e8a46386a9803f7e8f539cb0080463f60b`
- [Run 47311249322](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322): **failure**
  - [Security, migration, secret and assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144967123218): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144967123638): failure
  - [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144967123865): success
  - [Build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144967123972): failure
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144967687100): success
  - [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144968178214): skipped
  - [Hardened container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249322/job/144968178493): skipped
- [Run 47311249314](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249314): **failure**
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249314/job/144967123319): failure
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249314/job/144967621427): success
  - [8-pack fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47311249314/job/144967624209): skipped
- [Run 47320892739](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739): **pending**
- [Run 47320892715](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892715): **pending**
#### [PR #217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): **success**
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): **failure**
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
#### [PR #218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): **failure**
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped
### PostgreSQL component proof
All six synthetic DB-01–DB-06 groups reverified from the unchanged proof job. No full application release claim.
### Remaining blockers
- **HC-BIOMED-COMPILE** (open): Seven missing accessor calls in BiomedicalColdChainStarter confirmed by both coverage jobs; equipmentTag/tempCelsius exist; no persisted calibrationPassed flag or nextPmDue. Do not equate operational status to documented calibration pass.
- **HC-TELEMED-COMPILE** (patched_pending_ci): Five missing accessor calls confirmed by build job 144967123972; source and regression commits submitted.
- **HC-TELEMED-SAFETY** (open): Unscoped session lookup, default facility sentinel, and transport mode longer than persisted 24-character status field remain. Token is a reference; secure media authorization not proven. Do not treat mocked persistence as DB or WebRTC proof.
- **HC-SURGERY-SAFETY** (open): Facility authorization, required PACU fields, and full checklist/phase model still unverified.
- **OHN-CI** (open): Secret scan, dependency audit and TypeScript check fail on both unchanged PRs; unit and container checks skipped. Potential live credentials require owner-led review/rotation; no secret logs retrieved this run.
- **PRODUCT-RELEASE** (open): Full applications, tenant/security integration, national scale, DR and institutional/clinical approvals not proven.
### Release gates
All eight remain OPEN. No merge, deploy, archive modification, credential rotation, secret disclosure, real financial transactions, test/security weakening, or terminology changes. No clinical approval assumed.
Next: Inspect actual new-head CI; prioritize biomedical compile defect with fail-closed evidence semantics; separately address scoped telemedicine and surgery persistence/authorization. Keep all gates open.


## Run 04 — CMR-NHP-RUN-004
Commit [e4bb8602c22d00af35335922c6b73d4cb6e17498](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/e4bb8602c22d00af35335922c6b73d4cb6e17498) on existing draft PR #44. Source review: actual entity exposes `setSurgeryId(UUID)` and `getSurgeryId()` for `surgery_id`. Replaced the invalid setter and added the synthetic `mapsAssessmentScheduleIdToPersistedSurgeryId` regression. No clinical decision logic changed; no local test execution. Both new-head suite jobs reached and executed SurgicalPerioperativeTest: 3 tests, 2 passed, 1 failed, 0 skipped each; only the pre-existing checklist-denial test failed. The added identifier regression passed by elimination of the only named failure. Overall CI remains failed/in progress.
### CI evidence (latest observed)

#### [PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `e4bb8602c22d00af35335922c6b73d4cb6e17498`
Previous head `acb44e03f8730b0814f555604fa55b88c77f9009`:
- [Run 47301356355](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355): **failure**
  - [Kotlin module structure/build check — 144933415647](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144933415647): success
  - [22 module suites — 144933416049](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144933416049): failure
  - [static guardrails — 144933416147](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144933416147): success
  - [build and unit tests — 144933416221](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144933416221): failure
  - [coverage summary generation — 144933918899](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144933918899): success
  - [multi-DB integration — 144934207121](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144934207121): skipped
  - [hardened container build — 144934207870](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355/job/144934207870): skipped
- [Run 47301356360](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360): **failure**
  - [22 module suites — 144933415518](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360/job/144933415518): failure
  - [coverage summary generation — 144933882452](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360/job/144933882452): success
  - [8-pack fixture — 144933883376](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360/job/144933883376): skipped
- [Run 47310884262](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884262): **in_progress**
  - [static guardrails — 144965623658](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884262/job/144965623658): success
  - [22 module suites — 144965623969](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884262/job/144965623969): failure
  - [build and unit tests — 144965624028](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884262/job/144965624028): in_progress
  - [Kotlin module structure/build check — 144965624062](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884262/job/144965624062): success
  - [coverage summary generation — 144966104595](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884262/job/144966104595): success
- [Run 47310884029](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884029): **failure**
  - [22 module suites — 144965622810](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884029/job/144965622810): failure
  - [coverage summary generation — 144966098904](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884029/job/144966098904): success
  - [8-pack fixture — 144966100760](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47310884029/job/144966100760): skipped

#### [PR #217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): **success**
  - [postgres-proof — 144921619901](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): **failure**
  - [secret-scan — 144921683199](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [npm-audit — 144921683820](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [enforce-java-backend — 144921683652](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [install-typecheck — 144921776797](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan — 144922662927](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests — 144922663267](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

#### [PR #218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): **failure**
  - [secret-scan — 144932806660](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit — 144932807113](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend — 144932807164](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck — 144932895336](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests — 144933535395](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan — 144933536157](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### PostgreSQL 18 component proof
Six groups passed, zero failed; log rechecked. Not a product release test.
- DB-01: idempotency, state transitions, missing rules, RLS scope, direct write denial
- DB-02: rollback, independent reconciler, mismatch rejection, exact replay
- DB-03: 16 concurrent sessions; shared member/family/parent caps; exactly one winner
- DB-04: simultaneous settlement uniqueness across tenant/fund, atomic paired posting
- DB-05: durable evidence replay, collisions, missing revisions, code/method selection, issuer/facility scope
- DB-06: cross-facility episode deduplication, incomplete-window blocking, correction/retraction, immutable history, authority isolation

### Prior-head targeted JUnit evidence (not newly executed or additive to historical counts)
| Suite | Passed |
|---|---:|
| TerminologyAndCdssTest | 2 |
| FhirNameTextTest | 3 |
| MpiCommandServiceTest | 4 |
| EmrClinicalSafetyTest | 6 |
| PharmacyLisSafetyTest | 7 |
| HIE four suites combined | 26 |
| UhcBillingReconciliationTest | 2 |
| PublicHealthSurveillanceTest | 6 |
| HospitalOpsServiceTest | 1 |
| OfflineSyncAndRevocationTest | 2 |
| TemplatesAndOperationsServiceTest | 1 |
| ApiProductServiceTest | 1 |
| PharmacyInventoryStarterTest | 1 |
| LisDiagnosticsStarterTest | 2 |
| BloodBankCompatibilityTest | 3 |

### Open findings and next steps
- **R04-01 (P1, compile_remediation_verified_component_only):** SurgeryOtStarter.java:161 referenced nonexistent setSurgicalScheduleId(UUID); actual field mapped to surgery_id uses setSurgeryId(UUID). Both prior workflows failed compilation; new-head two suites compiled and ran 3 tests, 2 passed, 1 failed, no skips. The single named failure was the unchanged checklist denial test, so the additive identifier regression passed in both jobs.
- **R04-02 (P0, open_confirmed_checklist_test_failure_and_source_review):** Surgery starter uses unscoped schedule findById and PACU save does not set facilityId, inductionAgent or anesthetistId despite non-null mapping. Do not fabricate clinical data; need trusted facility and actor, facility-scoped query, valid source fields, persistence and negative tenant tests. Existing checklist test expects denial for incorrect count, implementation instead records IN_SURGERY; confirmed failure in both new-head jobs 144965622810 and 144965623969. Preserve test and reconcile clinically approved phase-specific policy. Existing ASA_II default and negative blood-loss clamping also require safety review.
- **R04-03 (P0, open_owner_triage):** 283 scanner findings across 1180 commits; findings are not confirmed live credentials. Preserve redacted metadata only; owner must classify, rotate confirmed/potential live credentials and review incident; no blanket allowlist or history rewrite.
- **R04-04 (P0, open):** npm audit 5 vulnerabilities (3 high, 2 moderate); compatible lockfile and passing tests required.
- **R04-05 (P1, open_owner_policy):** 8 TS2345 errors in archived backend/modules/ohn-22/tests/api.test.ts lines 176, 186 twice, 190, 193, 209, 211, 222. Frozen archive unchanged; no test bypass.
- **R04-06 (P0, open):** Product-owned persistence, source authority lifecycle, tenant-safe full applications, national-scale load and DR, external institutional approvals remain unverified.

### Production release gates
- REL-01 — Architecture and source evidence: **OPEN**
- REL-02 — Clinical and public health governance: **OPEN**
- REL-03 — Finance and coverage governance: **OPEN**
- REL-04 — Privacy and legal: **OPEN**
- REL-05 — Security: **OPEN**
- REL-06 — Interoperability: **OPEN**
- REL-07 — Reliability: **OPEN**
- REL-08 — Implementation completeness: **OPEN**

No merge, production deployment, archive modification, secret disclosure, credential rotation, history rewrite, live transactions, or terminology change. Next: Inspect latest PR #44 jobs before further changes; prioritize confirmed failures, source-reviewed surgical tenant/persistence safety, then product-owned durable implementation; maintain prior register and owner blockers.

---
# Historical register — preserved unchanged

---

# Engineering run 03 — Cameroon national SaaS remediation

**Run:** CMR-NHP-RUN-003 · **Date:** 2026-12-04

Cameroon-only national multi-tenant SaaS; synthetic data; draft branches only; no production release.

## GitHub evidence

### [exerateanalytical/resuseable-emr-ehr-hie-features PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)
- Head: `acb44e03f8730b0814f555604fa55b88c77f9009`; draft; 23 commits, 20 changed files.
- [Workflow 47301356355](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356355): **in_progress**. 
- [Workflow 47301356360](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360): **failure**. SurgeryOtStarter.java:161 calls missing AnesthesiaPacuLogEntity.setSurgicalScheduleId(UUID)

### [Opesware-Technologies/ohn PR #217](https://github.com/Opesware-Technologies/ohn/pull/217)
- Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; draft; 9 commits, 5 changed files.
- [Workflow 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): **success**. Isolated PostgreSQL 18 synthetic proof; not production APIs
- [Workflow 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): **failure**. General CI

### [Opesware-Technologies/ohn PR #218](https://github.com/Opesware-Technologies/ohn/pull/218)
- Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`; draft; 2 commits, 1 changed files.
- [Workflow 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): **failure**. 

## Verified additional Java 25 suites

| Suite | Passed | Failed | Evidence |
|---|---:|---:|---|
| UhcBillingReconciliationTest | 2 | 0 | [Run 47298569353, job 144924286323](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47298569353/job/144924286323) |
| HospitalOpsServiceTest | 1 | 0 | [Run 47301013083, job 144932530865](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301013083/job/144932530865) |
| OfflineSyncAndRevocationTest | 2 | 0 | [Run 47301013083, job 144932530865](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301013083/job/144932530865) |
| PharmacyInventoryStarterTest | 1 | 0 | [Run 47301013083, job 144932530865](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301013083/job/144932530865) |
| LisDiagnosticsStarterTest | 2 | 0 | [Run 47301013083, job 144932530865](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301013083/job/144932530865) |
| BloodBankCompatibilityTest | 3 | 0 | [Run 47301356360, job 144933415518](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360/job/144933415518) |

11 additional targeted JUnit tests passed across identified revisions; prior 15 tests and 6 DB groups remain historical evidence, not a complete reactor, application or production test result.

## Changes made

- `be1d770c5a68` — Inherited managed test-scope JUnit/Mockito toolchain via Spring Boot starter-test.
- `c00b61f765bf` — Corrected hospital operations test fixture; retained distinct verifier and surgical checklist denial and added expired unit/no-write checks.
- `5e5cbfcdfa10` — Corrected pharmacy fixture to persisted lot and quantity fields; explicit near-expiry and unavailable-stock assertions.
- `9b378964d077` — Offline device audit uses actual recordEvent method and authenticated actor; direct internal calls retain SYSTEM fallback.
- `46dbc8be6a32` — LIS uses existing panicAcknowledgedBy rather than invented status; derived QC acceptance and scoped verifier check.
- `fc8de6b1af7b` — Scoped diagnostic report pessimistic-write repository query.
- `a22614e96489` — Authorize verifier before lookup; enforce facility-scoped report query and serialized same-report acknowledgement.
- `250411054a1b` — LIS regression tests for noncritical result refusal, forged confirmer denial, replay, conflicting acknowledgement and cross-tenant access.
- `acb44e03f873` — Blood-bank unit identifier and ABO/RhD accessors aligned with persisted model; no clinical compatibility rule change.
- `c8b5daaa768f` — OHN CI separate draft: use official digest-pinned Gitleaks CLI with isolated network, full history, redaction and read-only source; 5120 MiB bounded Node typecheck heap.
- `20cfbeff78d8` — Emit rule/file/commit/line metadata only; raw scanner report remains temporary, no allowlist and nonzero exit retained.

## Remaining blockers

- **R03-01 (P0)** — OHN full history scan reports 283 generic-api-key findings across 1180 commits. Not all necessarily secrets; each unique finding must be classified; actual exposed live credentials require owner-led rotation and incident review. [Evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660)
- **R03-02 (P0)** — OHN dependency audit identifies three high and two moderate vulnerabilities (Drizzle ORM, PostCSS via Next, UUID, Zod). Require reproducible compatible dependency/lockfile updates and tests; no forced upgrade or skip. [Evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820)
- **R03-03 (P1)** — Typecheck heap exhaustion resolved sufficiently to reveal eight TypeScript TS2345 errors in archived backend OHN-22 test fixtures. Archive is frozen by owner order. Do not edit/delete archive or skip checks without authorization; reconcile archive verification policy. [Evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47300622485/job/144931038752)
- **R03-04 (P1)** — Next HealthCore compile blocker: SurgeryOtStarter.java:161 references non-existent setter setSurgicalScheduleId(UUID); inspect actual anesthesia entity and callers before repair. [Evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47301356360/job/144933415518)
- **R03-05 (P0)** — LIS ack patch is not a complete clinical read-back receipt. Require verified clinician identity, immutable revision-bound event with timestamps, concurrency/persistence integration tests, local policy approval.
- **R03-06 (P0)** — Offline device registration and revocation lifecycle still needs approved enrollment/re-enrollment rules, device-bound authentication and signed wipe attestation; audit API repair is not proof of device security.
- **R03-07 (P0)** — Blood bank safety rules, storage/expiry and tenant binding require independent clinical verification; getter patch and compatibility unit tests are not certification.

## Release gates and continuation

All eight production gates remain open. The active hourly continuation task resumes evidence-based repair from the latest draft heads, without merging, deploying, bypassing tests or disclosing secrets.

The 283 scanner findings are not confirmed live credentials. Review only metadata; owner-led remediation of verified exposures is required.


---

# MEDISENTRIA & MEDIFINIA — Engineering run 02
**4 December 2026 · Cameroon only · v3.2.0**

## Decision
Continue implementation through executable evidence, not status declarations. Both PRs are drafts; all eight release gates remain open. No production data or money was used.

## Source changes
### [exerateanalytical/resuseable-emr-ehr-hie-features](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)
Branch `fix/national-saas-20261204-mpi-ci` · latest submitted head `c0411be20cf321f46c9985e3ab5400cb3f51c03f` · open draft, not merged
- Use supported FHIR R4 HumanName accessors with structured name tests.
- Require trusted facility context; reject header-only selection and mismatching facility headers, remove fallback in FHIR patient creation.
- Correct required DDI rule type in fixture; preserve alert assertions.
- Align HIE test constructor, CDA input, and tenant boundary calls to current API.
- Align hospital operations fixture constructor, outbox dependency and checklist setter; preserve negative gate assertions.
- Correct ASTM record separator handling for CR, LF, CRLF, with exact code/value/unit assertions.
- Correct pharmacy lot and controlled-witness accessor names.
- Strengthen UHC negative journal assertions to check actual exceptions, rejection reasons and zero ledger writes.
**Boundary:** Does not establish complete tenant isolation, delegated facility authorisation, other MPI endpoints, clinical policy validation, or full SDK certification.

### [Opesware-Technologies/ohn](https://github.com/Opesware-Technologies/ohn/pull/217)
Branch `test/national-saas-postgres-gates-20261204` · pinned head `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` · open draft, not merged
- Disposable PostgreSQL 18 proof schema and separate CI workflow.
- Policy-derived member/family/parent benefit reservation, transitions and movement history.
- Independent settlement, global external transaction uniqueness and paired posting within one transaction.
- Public health source binding, revision lineage, candidate classification, correction/retraction, completeness gate and cross-facility episode deduplication.
**Boundary:** Isolated test harness; not an OHN production migration, product API, actual authentication, general ledger or government interface. GUC scope is preverified trusted-adapter context, not a security boundary against arbitrary SQL access. Public health programme authority is a proof partition; national programme access grants and privacy remain unimplemented.

## Actual execution

- Java 25 [job evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47296557014/job/144917436535): 7 facility tests + 3 name mapping tests + 2 terminology/CDSS tests passed at the earlier revision. At `6471befe898a`, [new Java 25 job evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47297940440/job/144922026871) confirms those 12 and 3 HIE fixture tests passed (15 total). Later UHC assertion failure kept full build red.
- PostgreSQL [job evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): six proof groups passed; zero group failures. The older four-group proof is superseded, not additive.
- Local reference rerun: 52/52 Java 21 checks, 21/21 schema fixture checks, 3 metaschema checks.

| Proof | Result | Module evidence |
|---|---|---|
| DB-01 | PASS — idempotency, multi-state transitions, missing rules, RLS provider/fund/tenant scope and direct write denial | CORE-02, CORE-07, MF-05, MF-08, MF-09 |
| DB-02 | PASS — rollback, independent reconciler, mismatch rejection and exact settlement replay | MF-21, MF-30, MF-31, MF-33 |
| DB-03 | PASS — 16 concurrent database sessions, one successful allocation and 15 correctly refused; member/family/parent caps | MF-03, MF-08, MF-09, MF-17 |
| DB-04 | PASS — two simultaneous cross-tenant/fund settlements with identical provider/merchant/transaction; one settlement and paired posting | MF-21, MF-30, MF-31, MF-33 |
| DB-05 | PASS — durable evidence replay, collisions, missing revisions, code/method selection, issuer and facility scope | CORE-16, CORE-17, CORE-20, MS-03, MS-05, MS-09, MS-10, MS-35 |
| DB-06 | PASS — cross-facility episode deduplication, incomplete-window blocking, correction and retraction, source history and authority isolation | MS-03, MS-05, MS-10, MS-33, MS-34, MS-35 |

## CI iteration history
| Head | Run(s) | Observed conclusion | Blocker or result |
|---|---|---|---|
| `834cd63b91f7` | 47296557014, 47296557037 | failure | HIE fixture compile API drift after initial security/MPI/terminology modules passed |
| `2bae92b5acf3` | 47297291761, 47297291784 | at least one failed | 22-suite job reached hospital ops test constructor and checklist accessor compile mismatch; HIE and public health reactor steps succeeded in that compile-oriented job |
| `f9772ffae2a1` | 47297504323, 47297504347 | failure | Full unit test job exposed ASTM CR-separated lab frame parsed as zero records; HIE 25 tests, 1 failure. Reactor preparation phase had reported successful module compilation. |
| `6471befe898a` | 47297940400, 47297940440 | both failed | 15 targeted tests passed; later UHC assertion and obsolete pharmacy accessors caused failures |
| `9b0d59bdeaf4` | 47297158401 | failure | SQL dollar-quote replacement error in proof schema; corrected |
| `c2759af6c72e` | 47297359111 | success | 4 PostgreSQL proof groups passed |
| `c3c01d495179` | 47297819123 | success | 6 PostgreSQL proof groups passed, including the two added surveillance groups; full OHN CI 47297819091 failed secret scan, npm audit and backend typecheck |

| `c0411be20cf3` | 47298569353, 47298569374 | pending at last check | Latest pharmacy accessor and UHC fixture corrections; no new-head pass asserted |

## Additional OHN CI blockers
The separate [full OHN CI](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) failed gitleaks (root cause not established), npm audit (2 moderate, 3 high), and backend typecheck (exit 134); container scan and unit tests were skipped. Review before merge; do not bypass gates. Pharmacy and billing service authorization also remain open.

## Remaining engineering sequence
- **RUN02-NEXT-01 OPEN:** Finish HealthCore PR #44 full Java 25 CI, inspect fresh failures, preserve negative safety tests; reconcile with existing repair PR #2 and terminology project; do not merge automatically.
- **RUN02-NEXT-02 OPEN:** Convert proof into product-owned Spring Boot services with Flyway, JDBC transactional ports, OIDC+membership and per-operation permission tests, durable command receipts, transactional outbox and audit. Keep proof separate from production.
- **RUN02-NEXT-03 OPEN:** Complete MEDISENTRIA source policy lifecycle, revision/retraction, correction acknowledgements, national indicators and disclosure; connect approved MEDICURIA, MEDICABRIA, OHN and government interfaces.
- **RUN02-NEXT-04 OPEN:** Complete MEDIFINIA provider/payer authority, capitation, budgets, expiry/reversal/refund, real payment verification, approved posting matrix and external settlement integration.
- **RUN02-NEXT-05 OPEN:** Build all 100 logical capabilities, UI, APIs and integration tests; verify against actual product repositories, full tenant tests, load at national scale and DR, legal and institutional approvals.

## Release status
All eight production release gates remain open. The 100-module baseline, 119 mapped detailed pages, 32 earlier gaps, 25 national architecture requirements, and 18 additional reuse findings are retained. Proof passes do not establish full implementation or coverage. No merge, deployment, or external authorisation. The standalone product source trees and executable API, UI, real data-source adapters, and nationwide scale remain mandatory deliverables.


---

# MEDISENTRIA & MEDIFINIA — Engineering run 01
**Cameroon only · 4 December 2026 · v3.1.0**

## Scope and evidence level
Read-only GitHub inspection of pinned source paths and recorded push workflows. No repository write, CI rerun or licensed extraction approval. All existing production gates remain OPEN. Local domain reference checks are intentionally not represented as application tests.

## Repositories and CI
| Repository | Pinned revision | Reported push workflows |
|---|---|---|
| [exerateanalytical/resuseable-emr-ehr-hie-features](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/399ab037a13deb11d11707111b8b98a3578bbcdb) | `399ab037a13d` | HealthCore 22 Test Suites & 8-Pack Isolated Fixture Verification: failure; HealthCore JDK 25 Multi-DB & Assurance CI: failure |
| [Opesware-Technologies/ohn](https://github.com/Opesware-Technologies/ohn/commit/db73e020c1aad1c5e95807567615cfe336bdd6bc) | `db73e020c1aa` | Java build: success; CI: failure |
| [exerateanalytical/opescorebanking](https://github.com/exerateanalytical/opescorebanking/commit/547923ad7343e3259c4bfdf69fe1f41aeec03de0) | `547923ad7343` | OPES Core Banking — unified source provenance: success |
| [exerateanalytical/OpesInsure](https://github.com/exerateanalytical/OpesInsure/commit/ef84ce22570977867190f1160377370bf40a7786) | `ef84ce225709` | no_matching_runs_returned |
| [exerateanalytical/merita360](https://github.com/exerateanalytical/merita360/commit/88738a341dc367f7d921884f776cad66a5272a18) | `88738a341dc3` | no_matching_runs_returned |
| [Opesware-Technologies/drugtrace](https://github.com/Opesware-Technologies/drugtrace/commit/023f3b46c1341eed602b42f75080cc1919965d59) | `023f3b46c134` | CI: success |
| [Opesware-Technologies/mobileclinic](https://github.com/Opesware-Technologies/mobileclinic/commit/cb0641ee54771ca025578b1ea855781bb4425f34) | `cb0641ee5477` | CI — Build, ArchUnit, Testcontainers & Parity Verification: success; CI Full (backend, frontend, browser e2e, generated-file freshness): failure |
| [exerateanalytical/ijimpay](https://github.com/exerateanalytical/ijimpay/commit/0f6ec98e9137894b1cca2f9359390e7a7045cdd6) | `0f6ec98e9137` | not_checked |

## Source-level reuse decisions
### R01 — repair extract
[Pinned source](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/blob/399ab037a13deb11d11707111b8b98a3578bbcdb/healthcore-starter-disease-surveillance/src/main/java/com/opeshealth/healthcore/starters/DiseaseSurveillanceStarter.java) · source_read
**Modules:** MS-03, MS-04, MS-06, MS-08, MS-29, MS-33
**Evidence:** District bulletin and contact network read from persistence; hard-coded A00/A98 and generic threshold, no reporting interval in bulletin, unbounded contact findAll; SAR zero when no contacts.
**Required before reuse:** Approved disease-specific period and thresholds; qualified codes; scope-aware query and paging; distinguish symptomatic contacts from case-definition confirmed secondary cases; denominator and exposure-window governance.

### R02 — repair extract
[Pinned source](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/blob/399ab037a13deb11d11707111b8b98a3578bbcdb/healthcore-starter-programs-immunization/src/main/java/com/opeshealth/healthcore/starters/ProgramsImmunizationStarter.java) · source_read
**Modules:** MS-10, MS-11, MS-12, MS-15, MS-16, MS-17, MS-18, MS-19, MS-20, MS-33, MS-35
**Evidence:** Reads vaccination and cascade records; hard-coded 14-day grace; findAll in both methods; suppression denominator active, numerator not restricted to active; 100% when no active patients.
**Required before reuse:** Replace schedule with signed Cameroon policy and historical dose/amendment lineage; query by tenant/patient/program/time; approved numerator and denominator, unknown zero denominator; review privacy and sensitive programme access.

### R03 — repair extract
[Pinned source](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/blob/399ab037a13deb11d11707111b8b98a3578bbcdb/healthcore-starter-uhc-billing/src/main/java/com/opeshealth/healthcore/uhc/service/UhcBillingService.java) · source_read
**Modules:** MF-04, MF-05, MF-07, MF-08, MF-09, MF-12, MF-18, MF-24, MF-30, MF-32, MF-33
**Evidence:** Integer minor-unit balanced journal, voucher, offline QR and mobile webhook logic. postCharge only rejects mismatched facility when activeFacility non-null; some lookups lack facility in method name.
**Required before reuse:** Mandatory trusted scope for every path; prove query/RLS enforcement; atomic cumulative limits; exact webhook payload binding and independent provider status; duplicate race, reversal and cross-fund tests; no live money.

### R04 — repair extract
[Pinned source](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/blob/399ab037a13deb11d11707111b8b98a3578bbcdb/healthcore-starter-integration-ops/src/main/java/com/opeshealth/healthcore/integrationops/service/IntegrationOpsService.java) · source_read
**Modules:** CORE-12, CORE-15, CORE-16, CORE-17, CORE-19, CORE-20, CORE-21
**Evidence:** Scoped partner/message lookup, idempotency ledger, retries and DLQ replay. Existing idempotency lookup scoped by facility+direction+key.
**Required before reuse:** Bind sender, partner, operation, payload hash and authority epoch; verify uniqueness and concurrency, retry ordering, actual delivery acknowledgement, pagination and audit; add DHIS2 protocols and conformance only after approval.

### R05 — inspect then repair extract
[Pinned source](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/blob/399ab037a13deb11d11707111b8b98a3578bbcdb/healthcore-starter-revenue-coding-claims/README.md) · documentation_only
**Modules:** MF-15, MF-16, MF-17, MF-18, MF-19, MF-20, MF-21, MF-33
**Evidence:** Documents claim, tariff, prior authorisation and remittance services with API, JPA and migrations.
**Required before reuse:** Review actual Java service and persistence tests; use Cameroon approved coding/tariffs and settlement semantics; do not assume X12 or US codes apply.

### R06 — repair integrate
[Pinned source](https://github.com/Opesware-Technologies/ohn/blob/db73e020c1aad1c5e95807567615cfe336bdd6bc/server/modules/ohn-56/src/main/java/org/opes/ohn/m56/application/SurveillanceService.java) · source_read
**Modules:** CORE-20, MS-01, MS-03, MS-04, MS-05, MS-06, MS-07, MS-09, MS-10, MS-13, MS-15, MS-16, MS-23, MS-24, MS-25, MS-29, MS-31, MS-33, MS-35, MS-36
**Evidence:** Sync matches generic report type and interpretation; append-only conflict-ignore inserts; incomplete page scan recorded as completed; distinct patients per week/area.
**Required before reuse:** Match approved code/version/method; correction-aware projections; separate episode rules and review; completeness and revisioned report receipts; no competing official case authority.

### R07 — repair integrate
[Pinned source](https://github.com/Opesware-Technologies/ohn/blob/db73e020c1aad1c5e95807567615cfe336bdd6bc/server/modules/ohn-55/src/main/java/org/opes/ohn/m55/domain/Model.java) · source_read
**Modules:** MS-10, MS-15, MS-16, MS-17, MS-18, MS-19, MS-20, MS-28, MS-35, MF-03
**Evidence:** Programme codes hard-coded hypertension, diabetes, HIV and TB. Prior module specification has enrolment, follow-up and sensitive programme checks.
**Required before reuse:** Versioned approved disease/program definitions; retain sensitive RBAC/consent, episode semantics; do not reuse family links as financial dependency proof.

### R08 — repair integrate
[Pinned source](https://github.com/Opesware-Technologies/ohn/blob/db73e020c1aad1c5e95807567615cfe336bdd6bc/server/modules/ohn-29/src/main/java/org/opes/ohn/m29/application/port/Gateways.java) · source_read
**Modules:** CORE-18, CORE-20, MS-01, MS-02, MS-33, MS-34, MS-36, MF-40
**Evidence:** Versioned jurisdiction, governance, terminology, counts, submission and conformance ports; synthetic doubles distinguished from live.
**Required before reuse:** Real authorised DHIS2 recipient adapter and durable acknowledgement, mapping, complete/partial/missing distinction; disclosure review; conformance and late report revision tests.

### R09 — repair integrate
[Pinned source](https://github.com/Opesware-Technologies/ohn/blob/db73e020c1aad1c5e95807567615cfe336bdd6bc/modules/OHN-51/module.md) · documentation_and_controller_search
**Modules:** MF-06, MF-08, MF-14, MF-15, MF-17, MF-18, MF-19, MF-20, MF-21, MF-29, MF-31, MF-34
**Evidence:** Claims, preauthorisation, adjudication, appeal and release batches documented. Release with payment reference marks paid.
**Required before reuse:** Independent confirmed settlement and reversal; no duplicate authority with MEDIFINIA; verify payment/claim status contracts and reserve/consume semantics.

### R10 — integrate after verification
[Pinned source](https://github.com/Opesware-Technologies/ohn/blob/db73e020c1aad1c5e95807567615cfe336bdd6bc/server/modules/ohn-58/ops/runbook.md) · documentation_only
**Modules:** MS-14, MS-27, MF-04, MF-07, MF-24, MF-32, MF-33
**Evidence:** Java MTN MoMo and Orange Money adapters off until configured, reconciliation worker off by default, stock and mutuelle features.
**Required before reuse:** Verify actual adapters and operator agreements; bind receipt amount/currency/reference; complete event relay and mutuelle eligibility links. Separate stock and traceability authority.

### R11 — extract after review
[Pinned source](https://github.com/exerateanalytical/opescorebanking/blob/547923ad7343e3259c4bfdf69fe1f41aeec03de0/services/opes-core-api/src/main/java/com/opesware/banking/ledger/FinancialDigest.java) · source_read
**Modules:** MF-25, MF-30, MF-31, MF-33, MF-34
**Evidence:** Length-delimited canonical SHA-256 digest, BigInteger net by currency, positive amount bound and distinct account checks. LedgerService calls database post_journal.
**Required before reuse:** Keep digest version compatibility; use approved health-fund chart/period and exact XAF; check source licence; inspect SQL function and transaction tests before production extraction.

### R12 — port rules to java
[Pinned source](https://github.com/exerateanalytical/OpesInsure/blob/ef84ce22570977867190f1160377370bf40a7786/app/Application/Health/Benefits/BenefitAccumulator.php) · source_read
**Modules:** MF-03, MF-05, MF-06, MF-08, MF-09, MF-12, MF-17, MF-18, MF-19, MF-20
**Evidence:** Reserve/release/consume/reverse; locks sorted accumulator rows; family pool and parent limits; event/visit caps; idempotency conflict; exceptional overrun option.
**Required before reuse:** Preserve multi-bucket deterministic locking and movement history; explicit authorised unlimited versus unconfigured; overrun restricted to independently confirmed historical payments with exception workflow; verify reversal/expiry and tenant scopes.

### R13 — port rules to java
[Pinned source](https://github.com/exerateanalytical/OpesInsure/blob/ef84ce22570977867190f1160377370bf40a7786/app/Application/Health/ProviderClaims/ProviderClaimService.php) · source_read
**Modules:** MF-06, MF-13, MF-14, MF-15, MF-17, MF-18, MF-19, MF-20, MF-21, MF-29
**Evidence:** Provider claims, contract tariffs, preauth, line decisions, EOB, obligations and benefit consumption. Optional BenefitAccumulator path can return SKIPPED.
**Required before reuse:** Benefit dependency fail-closed when mandatory; review atomic adjudication and reserve consumption; complete payer/provider authority and permissions. Do not carry PHP runtime into Java platform.

### R14 — port after correction
[Pinned source](https://github.com/exerateanalytical/OpesInsure/blob/ef84ce22570977867190f1160377370bf40a7786/app/Application/Health/ProviderClaims/ProviderSettlementService.php) · source_read
**Modules:** MF-21, MF-30, MF-31, MF-33
**Evidence:** Locks payable claims and batches; payBatch takes paymentReference and marks obligations and claims paid.
**Required before reuse:** A user-supplied reference cannot prove bank settlement; require authenticated operator evidence, matching amount/currency/payee, maker/checker and reconciliation before paid, reversal trail.

### R15 — repair extract
[Pinned source](https://github.com/exerateanalytical/merita360/blob/88738a341dc367f7d921884f776cad66a5272a18/meritra360-backend/src/main/java/com/oopesware/meritra360/ledger/BudgetEncumbranceService.java) · source_read
**Modules:** MF-25, MF-27, MF-28, MF-29, MF-30, MF-38
**Evidence:** Tenant-scoped budget and lines, encumbrance, available check. createBudget defaults to APPROVED; encumberAmount reads then updates and returns overrun flag; deleteBudget hard deletes.
**Required before reuse:** No default approval; explicit approved fiscal envelope, atomic conditional capacity check/lock, no destructive financial deletion, append amendments and auditable override rules; exact XAF precision and public budget controls.

### R16 — integrate via api
[Pinned source](https://github.com/Opesware-Technologies/drugtrace/blob/023f3b46c1341eed602b42f75080cc1919965d59/drugtrace-rg01/src/main/java/com/opes/drugtrace/safety/domain/ColdChainAssessment.java) · source_read
**Modules:** MS-11, MS-12, MS-13, MS-14, MS-23, MS-27
**Evidence:** Cold-chain domain record validates time window and evidence hash, excursion comparison; no explicit finite/range validation in record. Recall source and API found.
**Required before reuse:** Use MEDICATRA lot/recall authority, approved product-specific ranges; reject null/NaN/infinite/reversed limits; quarantine uncertain sensors and never mark safety from a missing measurement.

### R17 — repair extract
[Pinned source](https://github.com/Opesware-Technologies/mobileclinic/blob/cb0641ee54771ca025578b1ea855781bb4425f34/src/main/java/com/opeshealth/platform/application/SyncService.java) · source_read
**Modules:** CORE-16, CORE-19, MS-21
**Evidence:** Versioned per-record sync, review queue for medication/invoice/payment/stock conflicts, online-only HIV record; tenant transaction abstraction.
**Required before reuse:** Approve offline device auth; bind op ID to canonical payload/device, RLS negative tests, revocation, policy-driven sensitive entities, no offline definitive benefits/payment settlement, bounded sync.

### R18 — design reference only
[Pinned source](https://github.com/exerateanalytical/ijimpay/blob/0f6ec98e9137894b1cca2f9359390e7a7045cdd6/ARCHITECTURE.md) · documentation_only
**Modules:** MF-32, MF-33
**Evidence:** Payment gateway ledger, polling and webhook architecture described.
**Required before reuse:** No runtime provider integration verified; use certified provider APIs and verified OHN adapters; no payment custody assumptions.

### R19 — inventory only until source review
[Pinned source](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/blob/399ab037a13deb11d11707111b8b98a3578bbcdb/README.md) · documentation_only
**Modules:** CORE-02, CORE-04, CORE-05, CORE-06, CORE-07, CORE-08, CORE-09, CORE-10, CORE-11, CORE-13, CORE-14, CORE-15, CORE-17, CORE-18, CORE-19, CORE-20, CORE-23, CORE-24, MS-21, MS-22, MS-24, MS-32
**Evidence:** Starter catalogue describes persistence, tenant governance, workflow, MPI, LIS, terminology, offline, templates and analytics; pre-production CI caveat; PostgreSQL RLS disabled by default; root LICENSE fetch returned 404.
**Required before reuse:** Inspect each source, licence/ownership and dependencies. Repair terminology canonical identities, security, and workflow tests before publishing. Do not infer absence of licence from missing root file.

## Open findings
| ID | Source | Priority | Finding |
|---|---|---|---|
| A01 | R01 | P0 | Hard-coded generic outbreak thresholds and absent reporting period. |
| A02 | R01 | P1 | Contact tracing unbounded findAll; undefined or misclassified attack-rate denominator. |
| A03 | R02 | P1 | Hard-coded grace period and stale vaccine records may create false overdue results. |
| A04 | R02 | P0 | Zero active denominator returns 100%; numerator may include non-active rows. |
| A05 | R03 | P0 | Mandatory facility presence, exact webhook binding and concurrency protections require verification. |
| A06 | R04 | P0 | Idempotency scope and payload collision protections must include partner and authority. |
| A07 | R06 | P0 | Broad test matching and conflict-ignore source records do not resolve corrections. |
| A08 | R06 | P0 | Truncated scan reports completed; weekly distinct-person counts are not episode counts. |
| A09 | R07 | P0 | Programme types hard-coded; preserve sensitivity protections when generalising. |
| A10 | R08 | P0 | Live government reporting conformance and complete receipt pathway not demonstrated. |
| A11 | R09 | P0 | Payment release and independent settlement must be separate. |
| A12 | R12 | P0 | Missing schedule, unrestricted overrun, multi-bucket concurrency and reversals need governed semantics. |
| A13 | R13 | P0 | Mandatory benefit consumption can be skipped when component absent. |
| A14 | R14 | P0 | Payment reference alone is not independent settlement evidence. |
| A15 | R15 | P0 | Default APPROVED status, non-atomic-looking budget check and deletion need public-finance controls. |
| A16 | R16 | P1 | Finite and ordered sensor/threshold bounds not enforced by the inspected record. |
| A17 | R17 | P0 | Offline authentication approval and broader sensitive-entity policy not established. |
| A18 | R19 | P0 | HealthCore CI failure and licence/reuse clearance; RLS must be enforced, not optional in pooled SaaS. |

## 100-module reuse map
Every row remains open. A linked candidate does not imply feature completeness.
| Module | Name | Reuse evidence | Local reference checks |
|---|---|---|---|
| CORE-01 | National administrative geography | Discovery / new work | 0 |
| CORE-02 | Organisation and tenant lifecycle | R19 | 0 |
| CORE-03 | Facility registration and verification | Discovery / new work | 0 |
| CORE-04 | Health worker registry | R19 | 0 |
| CORE-05 | Patient identity and MPI | R19 | 0 |
| CORE-06 | Authentication and identity | R19 | 0 |
| CORE-07 | RBAC ABAC and delegation | R19 | 3 |
| CORE-08 | Consent and information governance | R19 | 0 |
| CORE-09 | Terminology and institutional data | R19 | 0 |
| CORE-10 | Workflow engine | R19 | 0 |
| CORE-11 | Forms and questionnaire engine | R19 | 0 |
| CORE-12 | Notifications and communication | R04 | 0 |
| CORE-13 | Subscription licensing and entitlements | R19 | 0 |
| CORE-14 | Document management | R19 | 0 |
| CORE-15 | API and developer portal | R04, R19 | 0 |
| CORE-16 | Integration and synchronisation | R04, R17 | 3 |
| CORE-17 | Audit and provenance | R04, R19 | 0 |
| CORE-18 | Reporting and export engine | R08, R19 | 3 |
| CORE-19 | Offline operations | R04, R17, R19 | 0 |
| CORE-20 | Data quality management | R04, R06, R08, R19 | 0 |
| CORE-21 | System monitoring and administration | R04 | 0 |
| CORE-22 | Support and incident management | Discovery / new work | 0 |
| CORE-23 | Backup and disaster recovery | R19 | 0 |
| CORE-24 | Bilingual Cameroon configuration | R19 | 0 |
| MS-01 | National public health dashboard | R06, R08 | 0 |
| MS-02 | Population and demographic intelligence | R08 | 0 |
| MS-03 | Disease surveillance engine | R01, R06 | 18 |
| MS-04 | Notifiable disease management | R01, R06 | 0 |
| MS-05 | Disease case and episode registry | R06 | 15 |
| MS-06 | Outbreak detection | R01, R06 | 0 |
| MS-07 | Outbreak investigation and response | R06 | 0 |
| MS-08 | Contact tracing | R01 | 0 |
| MS-09 | Laboratory surveillance | R06 | 15 |
| MS-10 | Malaria programme | R02, R06, R07 | 15 |
| MS-11 | Immunisation and vaccination | R02, R16 | 1 |
| MS-12 | Vaccination campaigns | R02, R16 | 0 |
| MS-13 | Vaccine safety and adverse events | R06, R16 | 0 |
| MS-14 | Cold chain monitoring | R10, R16 | 0 |
| MS-15 | HIV/AIDS programme | R02, R06, R07 | 0 |
| MS-16 | Tuberculosis programme | R02, R06, R07 | 0 |
| MS-17 | Neglected tropical diseases | R02, R07 | 0 |
| MS-18 | Noncommunicable diseases | R02, R07 | 0 |
| MS-19 | Maternal and neonatal health | R02, R07 | 0 |
| MS-20 | Child health and nutrition | R02, R07 | 0 |
| MS-21 | Community health workers | R17, R19 | 0 |
| MS-22 | Antimicrobial resistance | R19 | 0 |
| MS-23 | Pharmacovigilance | R06, R16 | 0 |
| MS-24 | Mortality and morbidity surveillance | R06, R19 | 0 |
| MS-25 | Civil registration integration | R06 | 0 |
| MS-26 | Environmental and One Health surveillance | Discovery / new work | 0 |
| MS-27 | Medical commodity monitoring | R10, R16 | 0 |
| MS-28 | Disease prevention campaigns | R07 | 0 |
| MS-29 | Geospatial epidemiology | R01, R06 | 0 |
| MS-30 | Epidemiological modelling and forecasting | Discovery / new work | 0 |
| MS-31 | Public health emergency coordination | R06 | 0 |
| MS-32 | Research and programme evaluation | R19 | 0 |
| MS-33 | National health indicators | R01, R02, R06, R08 | 3 |
| MS-34 | DHIS2 and government reporting | R08 | 0 |
| MS-35 | Programme configuration and case definitions | R02, R06, R07 | 0 |
| MS-36 | Facility surveillance performance | R06, R08 | 0 |
| MF-01 | National health financing dashboard | Discovery / new work | 0 |
| MF-02 | Beneficiary registry and external identity linkage | Discovery / new work | 0 |
| MF-03 | Household and dependent management | R07, R12 | 0 |
| MF-04 | Universal health coverage enrolment | R03, R10 | 0 |
| MF-05 | Eligibility verification | R03, R12 | 12 |
| MF-06 | Insurance scheme administration | R09, R12, R13 | 0 |
| MF-07 | Community health insurance and mutual schemes | R03, R10 | 0 |
| MF-08 | Benefit packages | R03, R09, R12 | 12 |
| MF-09 | Entitlement and benefit consumption | R03, R12 | 12 |
| MF-10 | Vulnerability assessment | Discovery / new work | 0 |
| MF-11 | Government subsidies | Discovery / new work | 0 |
| MF-12 | Healthcare vouchers | R03, R12 | 0 |
| MF-13 | Provider accreditation | R13 | 0 |
| MF-14 | Provider contracting | R09, R13 | 0 |
| MF-15 | Tariffs and pricing | R05, R09, R13 | 0 |
| MF-16 | Medical coding | R05 | 0 |
| MF-17 | Pre-authorisation | R05, R09, R12, R13 | 12 |
| MF-18 | Claims submission | R03, R05, R09, R12, R13 | 0 |
| MF-19 | Claims adjudication | R05, R09, R12, R13 | 0 |
| MF-20 | Claims appeals and disputes | R05, R09, R12, R13 | 0 |
| MF-21 | Reimbursements and remittances | R05, R09, R13, R14 | 18 |
| MF-22 | Capitation management | Discovery / new work | 0 |
| MF-23 | Performance-based financing | Discovery / new work | 0 |
| MF-24 | Contributions and revenue collection | R03, R10 | 0 |
| MF-25 | Health fund management | R11, R15 | 0 |
| MF-26 | Risk pooling | Discovery / new work | 0 |
| MF-27 | Government budget allocation | R15 | 0 |
| MF-28 | Donor and grant management | R15 | 0 |
| MF-29 | Strategic purchasing | R09, R13, R15 | 0 |
| MF-30 | Financial accounting and general ledger | R03, R11, R14, R15 | 18 |
| MF-31 | Treasury and disbursement instructions | R09, R11, R14 | 18 |
| MF-32 | Payment gateway integration | R03, R10, R18 | 0 |
| MF-33 | Bank and payment reconciliation | R03, R05, R10, R11, R14, R18 | 18 |
| MF-34 | Fraud waste and abuse management | R09, R11 | 0 |
| MF-35 | Actuarial analysis | Discovery / new work | 0 |
| MF-36 | National health expenditure accounting | Discovery / new work | 0 |
| MF-37 | Financial protection and equity | Discovery / new work | 0 |
| MF-38 | Financial forecasting | R15 | 0 |
| MF-39 | Beneficiary complaints and grievances | Discovery / new work | 0 |
| MF-40 | Government and regulatory reporting | R08 | 0 |

## Executed reference checks
JDK 21 compiler with `--release 21 -Xlint:all -Werror`; 52 passed, 0 failed. Production target remains Java 25. In-memory checks; no persistent/distributed/authenticated application test.
| Test | Outcome | Modules |
|---|---|---|
| MS-E01 exact approved code and method match | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E02 unrelated positive test excluded | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E03 coding-system version mismatch excluded | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E04 wrong method excluded | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E05 corrected positive becomes negative | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E06 replay returns same receipt | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E07 reused event ID with changed payload rejected | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E08 gap refused without applying | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E09 stale event refused | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E10 stale authority epoch refused | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E11 unsigned/unverified evidence refused | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E12 incomplete window cannot produce final count | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E13 two tests same episode count once | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E14 separate episodes count independently | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E15 identity change requires review | PASS reference only | MS-03, MS-05, MS-09, MS-10 |
| MS-E16 cross tenant write rejected | PASS reference only | CORE-07, CORE-16, MS-03 |
| MS-E17 cross facility write rejected | PASS reference only | CORE-07, CORE-16, MS-03 |
| MS-E18 unauthorised read rejected | PASS reference only | CORE-07, CORE-16, MS-03 |
| MS-E19 vaccine evidence correction and replay | PASS reference only | MS-11 |
| MS-E20 zero denominator undefined | PASS reference only | MS-33, CORE-18 |
| MS-E21 invalid indicator numerator rejected | PASS reference only | MS-33, CORE-18 |
| MS-E22 correct nonzero denominator | PASS reference only | MS-33, CORE-18 |
| MF-B01 reserve and consume once | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B02 idempotency stable identity | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B03 changed payload conflict | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B04 expiry releases capacity | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B05 cancellation releases once | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B06 no offline allocation | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B07 zero/negative units rejected | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B08 cap enforced | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B09 cross tenant allocation rejected | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B10 another provider cannot consume reservation | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B11 consumed benefit cannot be cancelled | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-B12 concurrent last benefit across providers | PASS reference only | MF-09, MF-05, MF-08, MF-17 |
| MF-P01 maker cannot approve own payment | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P02 release is not settlement | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P03 timeout stays unknown and creates no journal | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P04 settle exact confirmed receipt once | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P05 reject amount mismatch | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P06 reject currency mismatch | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P07 no settlement before release | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P08 independent reconciliation | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P09 external transaction not reused | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P10 conflict on changed receipt | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P11 cross tenant ledger read denied | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P12 offline approval denied | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P13 mismatched payee rejected | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P14 journal must balance | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P15 negative posting refused | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P16 journal overflow fails | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P17 stable instruction conflicts on new amount | PASS reference only | MF-21, MF-30, MF-31, MF-33 |
| MF-P18 invalid amount refused | PASS reference only | MF-21, MF-30, MF-31, MF-33 |

## Schema validation
Three proposed Draft 2020-12 JSON Schemas pass metaschema validation; 21 positive/negative fixture cases pass. These do not verify signatures, authorisation, actual API behavior or cross-field source revision history. See `contracts/` and `evidence/contract-tests.log`.

## Mandatory next gates
1. Repair and verify HealthCore isolated starters, pin licensed releases and actual Java 25 green CI.
2. Confirm OHN authoritative owners and additive remediation; verify current Java/API contract tests and full CI.
3. Port OpesInsure benefit accumulator parent/family/event limits into MEDIFINIA; use SQL row locks and immutable movement log; no optional skip.
4. Extract validated Core Banking exact-money/canonical digest rules; repair MERITRA budget lifecycle.
5. Compose Spring Boot services with real PostgreSQL, RLS non-superuser, trusted Keycloak identities and durable inbox/outbox.
6. Implement full end-to-end slices with approved synthetic source/payer/recipient adapters; persistence restart, concurrent multi-replica and receipt reconciliation.
7. Complete 100-module implementation, every retained page and acceptance scenario; clinical/finance/government/legal/security and DR gates.

## Limitations
- MEDICURIA not listed in current accessible inventory; prior repository read 404.
- MEDICABRIA and Institutional Data Engine source destinations not independently identified.
- Legacy opeshealthsystems/ohn and opes-emr have zero reported size; use current OHN repository.
- No full clone, Maven/Gradle, Java 25, Docker or PostgreSQL available in local environment; no CI rerun or deployment.
- Source extraction rights and licence compatibility not verified; missing root LICENSE alone is not proof of absence.
- Reported CI conclusions are not test reruns; matching push workflow searches may omit other triggers.



---

# Run 06 — 2026-12-04 (v3.6.0)
Parent: CMR-NHP-RUN-005. All eight production gates remain open.
## Increment
- [Commit `643cd6433bb21d54170877d79aee8f6e7633a39a`](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/643cd6433bb21d54170877d79aee8f6e7633a39a) — `healthcore-starter-telemedicine/src/test/java/com/opeshealth/healthcore/starters/TelemedicineStarterTest.java`. Corrected obsolete test accessor calls; strengthened exact mode, identifier and state assertions; retained both prior mapping tests.
- Prioritised confirmed test compilation over biomedical evidence-model changes. No production code changed. New-head unit tests are not yet verified.
## CI evidence

### [PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `643cd6433bb21d54170877d79aee8f6e7633a39a` (draft)
Historical immediately preceding head:
- [Run 47320892739](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739): **failure**
  - [22 module suites (145000057248)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000057248): failure
  - [Kotlin mobile build (145000057637)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000057637): success
  - [Security, migration, secret and assurance guardrails (145000057672)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000057672): success
  - [Build and unit tests (145000057814)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000057814): failure
  - [Coverage summary (145000566703)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000566703): success
  - [Multi-DB integration (145000860934)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000860934): skipped
  - [Hardened container build (145000862499)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892739/job/145000862499): skipped
- [Run 47320892715](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892715): **failure**
  - [22 module suites (145000096818)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892715/job/145000096818): failure
  - [Coverage summary (145000636635)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892715/job/145000636635): success
  - [8-pack fixture (145000638858)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47320892715/job/145000638858): skipped
Current head:
- [Run 47329927696](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696): **queued**
  - [22 module suites (145030680685)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696/job/145030680685): failure
  - [Coverage summary (145031233979)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696/job/145031233979): queued
  - [8-pack fixture (145031235414)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696/job/145031235414): skipped
- [Run 47329927704](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704): **in_progress**
  - [Security, migration, secret and assurance guardrails (145030680970)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030680970): success
  - [22 module suites (145030681258)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681258): failure
  - [Build and unit tests (145030681432)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681432): in_progress
  - [Kotlin mobile build (145030681526)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681526): success
  - [Coverage summary (145031159086)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145031159086): success

### [PR #217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` (draft)
Current head:
- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): **success**
  - [postgres-proof (144921619901)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): **failure**
  - [secret-scan (144921683199)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend (144921683652)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit (144921683820)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck (144921776797)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan (144922662927)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests (144922663267)](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

### [PR #218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16` (draft)
Current head:
- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): **failure**
  - [secret-scan (144932806660)](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit (144932807113)](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend (144932807164)](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck (144932895336)](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests (144933535395)](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan (144933536157)](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

## Verified prior tests
Five surgical tests passed (0 failures/errors/skips) in each of jobs 145000057248, 145000057814, 145000096818 at the prior head and jobs 145030680685, 145030681258 at the new head; both new coverage jobs subsequently failed at biomedical compilation. The six historical PostgreSQL component groups remain unchanged; job conclusion rechecked, not rerun.

## Open findings
- **HC-TELEMED-TEST-COMPILE** (patched_pending_ci): Existing test used nonexistent getRoomTokenHash and recommendedMode; corrected against actual entity and response record; no tests removed.
- **HC-BIOMED-COMPILE** (open): Seven invalid calls confirmed in both 22-suite jobs: getSensorId, getTemperatureCelsius twice, isCalibrationPassed, getNextPmDue twice, getAssetTag. Actual entity exposes equipmentTag, tempCelsius and calibrationDueOn; no calibration pass evidence field. Never use operational status or due date as proof of calibration.
- **HC-BIOMED-SAFETY** (open): Source additionally estimates VVM stages from generic telemetry, returns optimal for no readings, uses unscoped findAll and optional facilityId; 2–8°C claim ignores 0.5–2°C excursion. Requires evidence-backed rules, product-specific review and authorized facility scope; not fixed in this increment.
- **HC-TELEMED-SAFETY** (open): Unscoped lookup, default facility sentinel, 26-character ASYNC_STORE_AND_FORWARD_2G mode exceeds 24-character persisted status. Mock tests cannot establish actual persistence, authorized media access or hash-at-rest.
- **HC-SURGERY-SAFETY** (open): Facility authorization, required PACU fields and full checklist/phase model still unverified.
- **OHN-CI** (open): Unchanged PRs: secret scan, dependency audit and TypeScript check failed; unit and container jobs skipped. Owner-led classification and rotation of potentially live credentials required; no secret logs read this run.
- **PRODUCT-RELEASE** (open): Full applications, national scale, DR, institutional authorizations, clinical and finance governance, end-to-end tenant and security integration unproven.

## Release gates
- REL-01 Architecture and source evidence: **OPEN**
- REL-02 Clinical and public health governance: **OPEN**
- REL-03 Finance and coverage governance: **OPEN**
- REL-04 Privacy and legal: **OPEN**
- REL-05 Security: **OPEN**
- REL-06 Interoperability: **OPEN**
- REL-07 Reliability: **OPEN**
- REL-08 Implementation completeness: **OPEN**

## Constraints and next increment
No merge, deploy, credential rotation, secret disclosure, archive modification, real transaction, test/security weakening, terminology changes or history rewrite. No clinical approval assumed.
Inspect new-head Java CI; resolve biomedical accessor and evidence defects in bounded increments without fabricated calibration/VVM results; subsequently enforce trusted facility authorization and database status storage compatibility.


## Run 07 — CMR-NHP-RUN-007

Committed [6ba1b75553d13d0c6104660da1ca597158cb7891](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/6ba1b75553d13d0c6104660da1ca597158cb7891) to draft PR #44, parent `643cd6433bb21d54170877d79aee8f6e7633a39a`. The branch was checked before a non-force fast-forward update.

### Bounded increment
Replace seven invalid production accessor calls with actual equipment-tag, temperature and calibration-due data; remove unsupported calibration pass inference; require trusted facility context and scoped repository queries; use configured range 2–8 C to flag excursions and missing/incomplete readings for review, not infer VVM stage or product suitability; correct existing test accessors and strengthen assertions; add three regression methods.

### Decisions and limitations
- Use persisted equipment tag as exact, trimmed lookup key while preserving legacy sensorId API field name.
- Use Africa/Douala calendar date for due dates; due date and operational status are not calibration evidence. Report zero verified compliant, overdue count only for past due, and zero verified compliance percentage (not a measurement of true compliance).
- Return null temperature statistics for no valid readings, VVM_NOT_ASSESSED for all reports, and hold/review for missing or incomplete telemetry or excursions. The legacy quarantine flag denotes a conservative review hold, not a validated product disposition or a persisted quarantine action.
- Existing API record shape and method-level authorization annotations retained; missing or mismatched tenant denied before repository access. The legacy HospitalOps endpoints and end-to-end authorization are not certified by this change.

Four biomedical test methods (one repaired, three added) pending new-head execution. No local test execution. Scoped repository calls are mocked, not live DB isolation proof. New-head security and Kotlin jobs passed; main builds still running.

### Exact CI snapshot
#### [PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `6ba1b75553d13d0c6104660da1ca597158cb7891`
**Previous Ci**
- [Run 47329927696](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696): **failure**
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696/job/145030680685): failure
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696/job/145031233979): success
  - [8-pack fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927696/job/145031235414): skipped
- [Run 47329927704](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704): **failure**
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030680970): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681258): failure
  - [Build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681432): failure
  - [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681526): success
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145031159086): success
  - [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145031668024): skipped
  - [Container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145031668569): skipped
**Current Ci**
- [Run 47338901995](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901995): **in_progress**
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901995/job/145061307816): in_progress
- [Run 47338901983](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983): **in_progress**
  - [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307403): success
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307811): success
  - [Build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307856): in_progress
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307868): in_progress
#### [PR #217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
**Current Ci**
- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): **failure**
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): **success**
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
#### [PR #218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
**Current Ci**
- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): **failure**
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### Executed test evidence on previous HealthCore head
- [SurgicalPerioperativeTest](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681432): 5 tests, 0 failures, 0 errors, 0 skipped.
- [TelemedicinePersistenceMappingTest](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681432): 2 tests, 0 failures, 0 errors, 0 skipped.
- [TelemedicineStarterTest](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47329927704/job/145030681432): 1 tests, 0 failures, 0 errors, 0 skipped.

### PostgreSQL proof scope
PR 217 unchanged head and successful postgres-proof job verified in this run; six prior component proof assertions carried forward, not rerun or reread.
- DB-01: idempotency, state transitions, missing rules, RLS provider/fund/tenant scope, direct write denial — [historical proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901).
- DB-02: rollback, independent reconciliation, mismatch rejection, exact replay — [historical proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901).
- DB-03: 16 concurrent sessions shared member/family/parent caps; exactly one wins — [historical proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901).
- DB-04: cross-tenant/fund simultaneous settlement uniqueness and atomic paired posting — [historical proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901).
- DB-05: durable evidence replay, collisions, missing revisions, code/method selection, issuer/facility scope — [historical proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901).
- DB-06: episode deduplication, incomplete-window blocking, correction/retraction, immutable history and authority isolation — [historical proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901).

### Outstanding findings
- **HC-BIOMED-COMPILE** (patched_pending_ci): Seven confirmed invalid production calls addressed; four obsolete test accessor uses corrected. Actual compile and test results pending.
- **HC-BIOMED-SAFETY** (partially_remediated_pending_ci): Scoped query and conservative telemetry/calibration semantics implemented. Remaining: actual calibrated sensor coverage/time windows, observed product-specific VVM, verified signed calibration records, product disposition workflow, real repository/API authorization tests, legacy endpoints and clinical approval. Case-sensitive query behaviour depends on DB collation; not verified.
- **HC-TELEMED-TEST-COMPILE** (verified_on_prior_head): Three telemedicine tests passed in job 145030681432; no live persistence/media authorization evidence.
- **HC-TELEMED-SAFETY** (open): Unscoped lookup, facility sentinel and 26-character mode in 24-character column; real authorization and persistence still unproven.
- **HC-SURGERY-SAFETY** (open): Facility scope, required PACU fields, full phase model and clinical review outstanding.
- **OHN-CI** (open): Both unchanged CI runs still failed secret scan, npm audit and typecheck; unit and container jobs skipped. Owner-led classification and rotation of potentially live credentials required; no secret logs read this run.
- **PRODUCT-RELEASE** (open): Full applications, real integration, national scale, DR, legal/clinical/finance and institutional authorizations outstanding.

### Release gates
- REL-01 Architecture and source evidence: **OPEN** — Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02 Clinical and public health governance: **OPEN** — Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03 Finance and coverage governance: **OPEN** — Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04 Privacy and legal: **OPEN** — Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05 Security: **OPEN** — Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06 Interoperability: **OPEN** — Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07 Reliability: **OPEN** — Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08 Implementation completeness: **OPEN** — All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

### Constraints and next increment
No merge, deployment, forced ref update, history rewrite, credential rotation, archive deletion, secret disclosure, real transactions, terminology change or weakening of security/tests. No clinical or government approval assumed.
Inspect new-head biomedical test/compile evidence. Address subsequent confirmed blocker; otherwise prioritize telemedicine storage length and trusted facility scope, surgical PACU persistence and tenant scope, and OHN CI remediation with no security bypass.


## Run 08 — CMR-NHP-RUN-008
4 December 2026 · Cameroon only · No release authorization.

Atomic draft PR #44 commit: [e41917a7d3f4f0083806882eccd8ba4bdbb8c046](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/e41917a7d3f4f0083806882eccd8ba4bdbb8c046).
Atomic four-file fast-forward commit. Explicit facility query, active scope required for provisioning and adaptation, reject cross-facility requested ID or repository result; omitted facility resolves to active scope. All prior positive assertions preserved; mocks now use scoped query.
Prioritized a distinct, verified tenant isolation defect rather than enabling unsafe CRVS release by mechanical accessor substitutions. CRVS remains a compilation blocker; needs a bounded evidence-safe design.

### Regression tests added (pending execution)
- `missingScopeAndMismatchedProvisionAreDeniedWithoutRepositoryAccess`
- `crossFacilitySessionIsNotFoundAndCannotBeMutated`
- `absentRequestedFacilityUsesActiveFacilityRatherThanSyntheticDefault`

### Exact CI evidence

PR [44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `e41917a7d3f4f0083806882eccd8ba4bdbb8c046`
- previous_ci: [47338901983](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983) — failure
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307403) — success
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307811) — success
  - [Java 25 build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307856) — failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061307868) — failure
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145061730437) — success
  - [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145062467309) — skipped
  - [Container image build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901983/job/145062468239) — skipped
- previous_ci: [47338901995](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901995) — failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901995/job/145061307816) — failure
  - [8-pack isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901995/job/145061896066) — skipped
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47338901995/job/145061905209) — success
- current_ci: [47348690862](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862) — in_progress
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862/job/145095071834) — in_progress
- current_ci: [47348690808](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808) — in_progress
  - [Java 25 build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072330) — in_progress
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072737) — success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072784) — in_progress
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072932) — success

PR [217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- current_ci: [47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped
- current_ci: [47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success

PR [218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- current_ci: [47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

### Verified prior-head tests
Biomedical 4/4, surgical 5/5, telemedicine 3/3 in previous Java build job; Biomedical 4/4 independently in second suite. All had zero failures, errors or skips. Overall CI failed at CRVS compilation.
Unchanged OHN PR 217 head and successful postgres-proof job rechecked; six historical component assertions retained, not rerun or reread.

### Open findings
- RUN08-CRVS-COMPILE (open): Five missing production method calls in CrvsMortuaryStarter.java: setMccdUnderlyingCauseIcd10, setMortuaryBayTag (twice), registerCrvsEvent, getMortuaryBayTag. Existing test also references absent registerVitalEvent. Actual fields whoIcd10CauseOfDeath, mortuaryCompartment, certificateNumber, mccdPart1Immediate, mccdPart1Underlying, mortuaryCustodyStatus, releasedToNextOfKin. Source additionally invents a facility and bay default, does not persist full causal chain or authenticated certification, uses unrestricted record lookup, concatenates national ID into compartment field, treats caller-supplied distinct identifiers as authorization; legacy HospitalOps release endpoint is a separate bypass risk. Do not simply make unsafe release code compilable; design evidence-backed draft registration, trusted distinct approvals and audited scoped custody transition.
- RUN08-TELEMED-SCOPE (patched_pending_tests): Active facility required; explicit mismatch denied; scoped repository lookup and returned-entity facility check. No tenant proof yet: FacilityContext upstream binding, participant-level authorization and other endpoints require validation.
- RUN08-TELEMED-STATUS (open): ASYNC_STORE_AND_FORWARD_2G length 26 exceeds 24-character entity column; preserve API contract with a tested storage mapping or reviewed migration. Signaling room reference is not signed authorization; actual media security and session participant access unresolved.
- RUN08-CARRY (open): Prior surgical scope/PACU persistence, Biomedical calibration and lot-specific evidence, OHN historical secret classification/owner-led rotation, dependency compatibility/lockfile, frozen TS archive typecheck, integration and all production gates remain outstanding.

### Release gates: 0/8 passed
- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

No merge, deployment, forced ref update, history rewrite, credential rotation, archive deletion, secret disclosure, real transactions, terminology change or weakening of security/tests. No clinical or government approval assumed.
Inspect current-head six Telemedicine regression tests. Resolve CRVS compilation safely with explicit persisted draft/authorization semantics; no unsupported certificate or custody release. Address status length and participant access, surgical scope/PACU and OHN CI blockers. No merge or deployment.


## CMR-NHP-RUN-009 — 2026-12-04 — v3.9.0

Atomic three-file fast-forward with expected head lease; scoped surgical schedule repository query, missing scope/foreign schedule/mismatched result denial, PACU facility ID derived from authorized schedule; prior positive and negative assertions preserved and fixtures scoped.

Commit: [48a63ca7efa9170e5faa79e05f3ad7166fd4cf61](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/48a63ca7efa9170e5faa79e05f3ad7166fd4cf61). pending actual execution; Kotlin and security jobs passed on new head; Java suites running.

### CI evidence

PR [44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44), head `48a63ca7efa9170e5faa79e05f3ad7166fd4cf61`.

- previous_ci: [47348690862](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862) — failure
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862/job/145095071834): failure
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862/job/145095652405): success
  - [isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862/job/145095655154): skipped

- previous_ci: [47348690808](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808) — failure
  - [Java 25 build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072330): failure
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072737): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072784): failure
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072932): success
  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095760324): success
  - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145096125236): skipped
  - [container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145096125502): skipped

- current_ci: [47358624275](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275) — in_progress
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785446): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785725): in_progress
  - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785795): success
  - [Java 25 build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624275/job/145129785985): in_progress

- current_ci: [47358624232](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624232) — in_progress
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47358624232/job/145129785218): in_progress

PR [217](https://github.com/Opesware-Technologies/ohn/pull/217), head `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`.

- current_ci: [47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

- current_ci: [47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

PR [218](https://github.com/Opesware-Technologies/ohn/pull/218), head `20cfbeff78d8a9857641acaa3ea63af374f80d16`.

- current_ci: [47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### Verified prior-head component tests

[145095072330](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690808/job/145095072330) on `e41917a7d3f4f0083806882eccd8ba4bdbb8c046`: SurgicalPerioperativeTest 5/5, TelemedicineStarterTest 1/1, TelemedicinePersistenceMappingTest 5/5, BiomedicalColdChainStarterTest 4/4; zero failures/errors/skips for listed tests.

[145095071834](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47348690862/job/145095071834) on `e41917a7d3f4f0083806882eccd8ba4bdbb8c046`: SurgicalPerioperativeTest 5/5, BiomedicalColdChainStarterTest 4/4; zero failures/errors/skips for listed tests.

### New tests (pending)
- bothOperationsDenyMissingFacilityBeforeRepositoryAccess
- bothOperationsDenyForeignScheduleWithoutUnscopedLookupOrWrites
- mismatchedRepositoryResultIsRejectedBeforeMutationOrPacuWrite

### Open findings and limitations
- RUN09-SURGERY-SCOPE (patched_pending_tests): Both starter operations require scoped lookup and verify returned facility before any write; PACU facility mapped. Actual DB isolation and upstream authenticated FacilityContext binding remain unproven.
- RUN09-CRVS-COMPILE (open): Five missing production accessors/method invocations confirmed in both completed failed CI jobs; test references nonexistent registerVitalEvent. Unsafe caller-supplied custody signoffs, fabricated facility/bay, incomplete MCCD persistence, national ID in compartment and legacy release bypass remain. No mechanical fix applied.
- RUN09-PACU-EVIDENCE (open): Required inductionAgent and anesthetistId unset; default ASA_II is unsupported clinical evidence; full scoring/disposition governance and DB integration remain open.
- RUN09-LEGACY-OPS (open): Legacy HospitalOps surgical completion uses unscoped findById; raw entity scheduling and anesthesia logging endpoints require separately scoped authorization and state validation. Legacy CRVS endpoints also remain unsafe.
- RUN09-TELEMED-SCOPE (component_unit_tests_passed): Six Telemedicine tests passed on prior head (five mapping and one starter); actual DB isolation, participant-level authorization, legacy endpoint, media security and 26-character mode vs 24-character column remain open.
- RUN09-OHN (open): Both OHN general CI runs failed secret scan, npm audit and typecheck; unit/container skipped; Java enforcement passed. Owner-led classification/rotation for possible live credentials. No secret contents accessed or disclosed.
- RUN09-CARRY (open): Biomedical calibration evidence, cold-chain product disposition, full product integration, load/DR, legal/clinical/financial/institutional approvals remain open.

PR 217 head and successful PostgreSQL job rechecked, no new proof execution. Six synthetic component groups do not establish application release readiness.

All eight production gates remain open. No merge, deployment, history rewrite, archive deletion/change, credential rotation, real financial transaction, terminology change, scanning bypass or unsupported approvals. Synthetic mocks only; no local test execution.

Next: Resolve CRVS compilation through evidence-safe draft registration and authenticated independent custody approvals; verify eight surgical tests; address legacy endpoints and PACU evidence, then Telemedicine storage compatibility.


## Run 13 — 2026-12-04 | v3.13.0

**Scope:** Cameroon only; contain raw legacy surgical scheduling bypass on HealthCore draft PR 44.

### Change

Legacy POST /api/v1/ops/ot/surgeries now denies raw entity writes before repository access. Previously callers could submit facility, patient, completed checklist, status and implant fields directly, bypassing the completion guard. Permission annotation and method signature retained. This is containment: ordinary legacy scheduling is also unavailable until a trusted command verifies patient/surgeon membership and server-owned workflow state.

Commits: [e0f8bea](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/e0f8bea63b343f38e1a35e946986f2053d76a777), [4dfea08](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/4dfea084f7c2da2952fc757a3d3737570a5c36f0).

Regression: `legacyRawSurgicalSchedulingCannotForgeChecklistOrCrossFacility (four denial assertions: forged same-facility, foreign facility, ordinary request, missing context; no repository interactions)`. Pending execution. All six existing tests retained.

Reconciliation: First post-write PR head response was stale; stopped, reread exact branch head and production blob, verified original test blob, then committed regression. Final head confirmed. No force or overwrite.

### Actual PR heads and CI

- [PR 44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `4dfea084f7c2da2952fc757a3d3737570a5c36f0` (open draft).
  - previous_ci: [run 47391811090](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090) — failure.
    - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875258) — success.
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875555) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875679) — failure.
    - [Java build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875736) — failure.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145247781810) — success.
    - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145248275036) — skipped.
    - [container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145248275367) — skipped.
  - previous_ci: [run 47391811106](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811106) — failure.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811106/job/145246875842) — failure.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811106/job/145247669183) — success.
    - [isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811106/job/145247670406) — skipped.
  - ci: [run 47403386458](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386458) — pending.
  - ci: [run 47403386477](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477) — pending.

- [PR 217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` (open draft).
  - ci: [run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure.
    - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure.
    - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success.
    - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure.
    - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure.
    - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped.
    - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped.
  - ci: [run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success.
    - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success.

- [PR 218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16` (open draft).
  - ci: [run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure.
    - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure.
    - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure.
    - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success.
    - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure.
    - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped.
    - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped.

### Evidence and limitations

Selected preceding-head tests: 25/25, zero failures/errors/skips; https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47391811090/job/145246875736

Unchanged PR 217 head and successful PostgreSQL job rechecked; no new proof execution. Six synthetic component groups only.

- RUN13-LEGACY-SCHEDULE — patched_pending_execution: Raw surgical scheduling blocked; trusted scheduling replacement still absent.
- RUN12-LEGACY-CRVS — component_unit_tests_passed: HospitalOps 6/6 passed, including two denial regressions. Starter CRVS not repaired.
- RUN12-CRVS-COMPILE — open: Five production missing method invocations still confirmed in current preceding Java logs: setMccdUnderlyingCauseIcd10, setMortuaryBayTag (twice), registerCrvsEvent, getMortuaryBayTag. Test references nonexistent registerVitalEvent and assumes unsupported issuance/release. Actual entity lacks distinct certifier and intermediate evidence fields. Safe replacement requires durable evidence, scope, independent authenticated approvals; no fake legal certificate.
- RUN11-TELEMED-STORAGE — component_unit_tests_passed_integration_skipped: Multi-DB integration skipped; no migration execution proof.
- RUN11-OTHER-OPS — open: Legacy PACU raw write, missing required clinical fields, participant authorization, calibration evidence and trusted surgical scheduling remain open.
- RUN11-OHN — open: Historical secret scan, npm audit and typecheck failed on both unchanged heads. Potential live credentials require owner-led classification and rotation; no secret values accessed. Unit/container skipped.
- RUN11-RELEASE — open: Full applications, national load, DR, clinical/legal/financial/institutional approvals not established.

All eight release gates remain OPEN. No merge, production deployment, history rewrite, archive deletion/modification, credential rotation, terminology modification, scanning bypass, real transactions or approval assumptions. Synthetic unit mocks only. No local Java or database test execution.

Next: Verify new raw scheduling denial regression; implement trusted facility-scoped scheduling and evidence-preserving CRVS registration/custody approvals; resolve compiler errors without fabricating evidence; continue database and security verification.


## Run 14 — 2026-12-04

Cameroon only; scope legacy PACU writes to the active facility and surgical schedule, with server-owned record identity and explicit required evidence.

Commit: [63e35417d1c5e388fa7eebe1048dc0070b4c27af](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/63e35417d1c5e388fa7eebe1048dc0070b4c27af). Read exact source and previous failure logs; created two-file tree and reviewed commit file list; rechecked open draft head before non-force ref update with expected SHA. New PR head confirmed.

Legacy recordAnesthesiaAndPacu requires active facility, matching caller facility, scoped surgical schedule lookup and defensive result scope/ID check. Retains score range validation; rejects missing or oversized ASA, induction agent and anesthetist fields. Creates a new server-owned entity rather than persisting raw caller identity. Caller-supplied clinical values are recorded assertions, not verified clinical facts; authenticated anesthetist identity, participant authorization, replay protection, full field validation and actual database verification remain open.

Four added tests (pending):
- `legacyPacuRejectsMissingAndForeignFacilityBeforeLookup`
- `legacyPacuCannotReferenceForeignOrUnexpectedSchedule`
- `legacyPacuRejectsMissingEvidenceAndInvalidScoreWithoutWrite`
- `legacyPacuPersistsNewRecordWithinAuthorizedScheduleWithoutInventingEvidence`

All seven existing HospitalOps tests retained unchanged; four added.

### Actual PR and CI evidence

- [PR 44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `63e35417d1c5e388fa7eebe1048dc0070b4c27af` (open draft).
  - previous_ci: [run 47403386458](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386458) — failure.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386458/job/145287747825) — failure.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386458/job/145288397466) — success.
    - [isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386458/job/145288399877) — skipped.
  - previous_ci: [run 47403386477](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477) — failure.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145287759699) — failure.
    - [Java build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145287760058) — failure.
    - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145287760195) — success.
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145287760293) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145288468021) — success.
    - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145289069346) — skipped.
    - [container build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145289070646) — skipped.
  - ci: [run 47413231253](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231253) — in_progress.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231253/job/145322040773) — in_progress.
    - [security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231253/job/145322041147) — success.
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231253/job/145322041148) — success.
    - [Java build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231253/job/145322041166) — in_progress.
  - ci: [run 47413231378](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231378) — in_progress.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47413231378/job/145322041804) — in_progress.
- [PR 217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` (open draft).
  - ci: [run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure.
    - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure.
    - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success.
    - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure.
    - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure.
    - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped.
    - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped.
  - ci: [run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success.
    - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success.
- [PR 218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16` (open draft).
  - ci: [run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure.
    - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure.
    - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure.
    - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success.
    - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure.
    - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped.
    - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped.

Selected prior-head tests: 26/26, zero failures/errors/skips. https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47403386477/job/145287760058

Unchanged PR 217 head and successful PostgreSQL job rechecked; no new proof execution. Six synthetic component groups only.

- RUN14-LEGACY-PACU — patched_pending_execution: Legacy recordAnesthesiaAndPacu requires active facility, matching caller facility, scoped surgical schedule lookup and defensive result scope/ID check. Retains score range validation; rejects missing or oversized ASA, induction agent and anesthetist fields. Creates a new server-owned entity rather than persisting raw caller identity. Caller-supplied clinical values are recorded assertions, not verified clinical facts; authenticated anesthetist identity, participant authorization, replay protection, full field validation and actual database verification remain open.
- RUN13-LEGACY-SCHEDULE — component_unit_tests_passed: HospitalOps 7/7 passed including raw scheduling denial. Trusted scheduling replacement remains absent.
- RUN12-LEGACY-CRVS — component_unit_tests_passed: HospitalOps 6/6 passed, including two denial regressions. Starter CRVS not repaired.
- RUN12-CRVS-COMPILE — open: Five production missing method invocations still confirmed in current preceding Java logs: setMccdUnderlyingCauseIcd10, setMortuaryBayTag (twice), registerCrvsEvent, getMortuaryBayTag. Test references nonexistent registerVitalEvent and assumes unsupported issuance/release. Actual entity lacks distinct certifier and intermediate evidence fields. Safe replacement requires durable evidence, scope, independent authenticated approvals; no fake legal certificate.
- RUN11-TELEMED-STORAGE — component_unit_tests_passed_integration_skipped: Multi-DB integration skipped; no migration execution proof.
- RUN11-OTHER-OPS — open: PACU starter missing required evidence, authenticated anesthetist identity and participant authorization, full field validation and replay protection, calibration evidence and trusted surgical scheduling remain open.
- RUN11-OHN — open: Historical secret scan, npm audit and typecheck failed on both unchanged heads. Potential live credentials require owner-led classification and rotation; no secret values accessed. Unit/container skipped.
- RUN11-RELEASE — open: Full applications, national load, DR, clinical/legal/financial/institutional approvals not established.

All eight gates OPEN. No merge, production deployment, history rewrite, archive deletion/modification, credential rotation, terminology modification, scanning bypass, real transactions or approval assumptions. Synthetic unit mocks only. No local Java or database test execution. No OHN changes; no historical secret log values retrieved. No test execution on new revision verified beyond guardrails and Kotlin build; no local Java build.

Next: Verify four new PACU regression tests. Resolve CRVS compilation using evidence-preserving registration and independently authenticated custody approvals; do not enable unsupported issuance/release. Close remaining trusted workflow gaps and verify database and security controls.


---

## CMR-NHP-RUN-015 — 2026-12-07: independent product backend implementation

Existing master v3.14 remains authoritative. Both destinations verified private. No OHN private source copied.

### GitHub commits and execution evidence

**MEDISENTRIA**: [initial commit](https://github.com/opeshealthsystems/medisentria/commit/dd4171d2947424400b7a5180bad5ec855a092210), [application commit](https://github.com/opeshealthsystems/medisentria/commit/d615ec242f35b3e5f24a5efaa2715ad79ac6ce7f), [draft PR](https://github.com/opeshealthsystems/medisentria/pull/1). Requirement MS-05. New build/test job passed.
- [CI job](https://github.com/opeshealthsystems/medisentria/actions/runs/47723117163/job/146315112489) — completed successfully; Gradle compileJava, bootJar, compileTestJava, test and check executed. Exact test counts not printed.

Adapted recorded-case counting and unverified lab/alert distinction from HealthCore DiseaseSurveillanceStarter.generateDistrictBulletin; provenance documented. Full starter not activated.
- Spring Boot application entrypoint
- JWT authentication with audience and issuer validation; tenant/facility scope from authenticated claims
- Flyway episode and append-only evidence migration
- Scoped evidence append/history and recorded-classification snapshot APIs
- Transactional sequential revisions, retraction and scoped idempotency
- Synthetic PostgreSQL integration tests for correction, retraction, replay, tenant/facility read isolation, immutable records and competing writes
**MEDIFINIA**: [initial commit](https://github.com/opeshealthsystems/medifinia/commit/0e37fad8572acd7bcbb4928d6ee63ef904b7f45f), [application commit](https://github.com/opeshealthsystems/medifinia/commit/53c5541c16479db20e713bc5f25f5b986dc2deda), [draft PR](https://github.com/opeshealthsystems/medifinia/pull/1). Requirement MF-30. New build/test job passed.
- [CI job](https://github.com/opeshealthsystems/medifinia/actions/runs/47723113946/job/146315101539) — completed successfully; Gradle compileJava, bootJar, compileTestJava, test and check executed. Exact test counts not printed.
- [CI job](https://github.com/opeshealthsystems/medifinia/actions/runs/47723154239/job/146315232358) — completed successfully; Gradle compileJava, bootJar, compileTestJava, test and check executed. Exact test counts not printed.

Adapted HealthCore UhcBillingService.postBalancedJournal validation. Draft proposals only, no real posting, account balances, payment gateway or transfer.
- Spring Boot application entrypoint
- JWT authentication with audience and issuer validation; tenant/facility scope from authenticated claims
- Flyway draft journal and line migrations
- Scoped create/read journal proposal APIs
- XAF-only positive integer balanced debit/credit totals with overflow protection
- Transactional idempotent creation; synthetic tests for invalid journal, replay, isolation, append-only and concurrent identical commands

### Upstream baseline heads and preceding CI checks

- [PR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) pinned at `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`: [passed: 22-module suites and isolated fixtures](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295); [failed: full build; multi-DB and container jobs skipped](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320)
- [PR](https://github.com/Opesware-Technologies/ohn/pull/217) pinned at `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`: [passed component proof only](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123); [failed general CI](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
- [PR](https://github.com/Opesware-Technologies/ohn/pull/218) pinned at `20cfbeff78d8a9857641acaa3ea63af374f80d16`: [failed secret scan, npm audit and typecheck; unit/container tests skipped](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)

### Limitations and next actions

- Full specifications remain in the preserved local split handoff; product branches contain traceability/reuse documentation, not the entire specification files.
- No complete upstream library dependency integration yet.
- No live membership revocation, RLS/restricted runtime DB role, product-wide security/audit, UI, external OHN API, deployment, national load/DR or institutional authorization.
- Gradle 9.2.1 bootstrap and Spring Boot 4.0.0 match chosen baseline; wrapper checksum, transitive dependency locks and security/patch verification remain open.
- Earlier task-management request failed at unavailable endpoint; no automation routing change verified.
- Preserve successful first-slice evidence; add actual HTTP authorization and failure-path tests, verified RLS and restricted DB role; continue distinct confirmed upstream blockers.
- Integrate HealthCore modules as verified versioned dependencies; keep OHN behind secured API adapters.
- Build beneficiary entitlement concurrency and case evidence ingestion with approved terminology and source policy.
- Add frontends, verified tenant onboarding/membership and durable audit.
- Keep all 8 release gates open until separately evidenced.

All eight production release gates remain OPEN. No merge, deployment, history rewrite, or real financial transaction.


---

## CMR-NHP-RUN-016 — 2026-12-07: MEDISENTRIA signed HTTP boundary hardening

Preserved master v3.14 and register v3.15. One bounded product implementation increment; MS-05 / REL-05. Both product repositories private.

### Implementation and regression evidence

[MEDISENTRIA draft PR #1](https://github.com/opeshealthsystems/medisentria/pull/1), [new commit b392e92](https://github.com/opeshealthsystems/medisentria/commit/b392e92667fa60936fb7da9a366ddd97111c4b4b). Previous head `d615ec242f35b3e5f24a5efaa2715ad79ac6ce7f`; fast-forward only. Four changed files.

- Scope accepted UUID.fromString shorthand and coerced claim types; nil scope was also accepted. Reject non-string, shorthand and nil tenant/facility identifiers; case-insensitive canonical UUID accepted.
- Evidence command used Set.of(...).contains(null), which throws NullPointerException; added explicit null rejection.
- Existing service tests bypassed the actual HTTP security chain. New signed HTTP integration tests exercise real Spring Security, local ephemeral RSA/JWKS, actual random-port HTTP and CI PostgreSQL service.
- HealthCore full build fails in quickstart-host, including stale MPI merge accessors, private DEFAULT_FACILITY_ID accesses, NEWS2/specimen/analytics accessor mismatch and facility accessor mismatch. Read failure log from job 146301767136. Fix through trusted scoped APIs; do not expose default facility or fake clinical evidence.
- OHN unchanged heads: historical secret scan, npm audit and typecheck failures. Potentially live credentials require owner-led review and rotation; no secret log values fetched. Unit/container tests skipped. Six PostgreSQL proof groups remain component evidence only.

**New tests: written, not yet verified.** Two integration test methods exercise:

- Unauthenticated 401; signed read-only POST 403; write-only GET 403
- Allowed write and same-scope read; forged tenant and facility headers ignored; cross-tenant and cross-facility GET 404
- Malformed classification 400 and no persisted episode
- Invalid signature, issuer, audience, expired or absent expiry, absent facility, list-valued tenant, shorthand UUID and nil UUID denied 401
- Valid signed scoped snapshot 200

### Actual heads and CI jobs

- [medisentria PR #1](https://github.com/opeshealthsystems/medisentria/pull/1) — `b392e92667fa60936fb7da9a366ddd97111c4b4b` (open draft).
  - [run 47725467409](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409) — in_progress.
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409/job/146322627318) — in_progress.
  - [run 47725470990](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990) — in_progress.
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990/job/146322637970) — in_progress.

- [medifinia PR #1](https://github.com/opeshealthsystems/medifinia/pull/1) — `53c5541c16479db20e713bc5f25f5b986dc2deda` (open draft).
  - [run 47723113946](https://github.com/opeshealthsystems/medifinia/actions/runs/47723113946) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47723113946/job/146315101539) — success.
  - [run 47723154239](https://github.com/opeshealthsystems/medifinia/actions/runs/47723154239) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47723154239/job/146315232358) — success.

- [resuseable-emr-ehr-hie-features PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4` (open draft).
  - [run 47718943295](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563) — success.
    - [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679) — success.
    - [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686) — success.
    - [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700) — success.
    - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701) — success.
    - [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726) — success.
    - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736) — success.
    - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755) — success.
    - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700) — success.
  - [run 47718943320](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320) — failure.
    - [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136) — failure.
    - [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381) — success.
    - [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079) — success.
    - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325) — skipped.
    - [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337) — skipped.

- [ohn PR #217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` (open draft).
  - [run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success.
    - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success.
  - [run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure.
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure.
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success.
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure.
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure.
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped.
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped.

- [ohn PR #218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16` (open draft).
  - [run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure.
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure.
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure.
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success.
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure.
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped.
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped.

### Limitations and next actions

- New MEDISENTRIA CI still running at final observed snapshot; Gradle step in progress.
- No live issuer membership/revocation, RLS/restricted database runtime role, durable actor audit, full dependencies, frontends, national load/DR or approvals.
- MEDIFINIA not modified in this increment.
- Read new MEDISENTRIA CI job results and any actual failure logs; fix failures without weakening signed HTTP assertions.
- Apply verified strict scope boundary pattern to MEDIFINIA, then build entitlement concurrency and scoped DB RLS/restricted runtime role.
- Resolve remaining confirmed HealthCore quickstart-host compile errors using trusted scope and actual evidence; coordinate terminology work with existing programme.
- Keep all 8 release gates open pending independent evidence.

All eight production release gates remain OPEN. No merge, deployment, history rewrite, private OHN source disclosure, credential access/rotation, real financial transactions, real patient data, archive changes, terminology edits or weakened tests/scans.


---

## CMR-NHP-RUN-017 — 2026-12-07 — v3.17.0

One bounded MEDIFINIA product HTTP boundary security increment, MF-30 / REL-05. Reuse verified MEDISENTRIA pattern and preserve master v3.14 and v3.16 historical register. No upstream edits.

### Findings

- All three upstream PR heads unchanged; rechecked actual pull-request CI jobs. HealthCore full build remains failed; 22 module suites, eight fixtures, guardrails and Kotlin pass; multi-DB and container skipped. OHN persistence proof passes at component level, but both OHN PRs have failed secret scan, dependency audit and typecheck; unit and container jobs skipped. No secret logs fetched.
- Both previously pending MEDISENTRIA signed HTTP integration jobs now completed successfully; actual logs show compileJava, compileTestJava, test, check and bootJar, BUILD SUCCESSFUL.
- MEDIFINIA accepted coerced, nil and noncanonical UUID claims. Reused strict parser from verified private MEDISENTRIA commit. Existing audience and scope checks retained.
- Added signed HTTP tests with synthetic ephemeral RSA/JWKS, real HTTP and PostgreSQL. Existing tests and scanning unchanged. No money moved.

### Exact GitHub evidence

- [Draft PR](https://github.com/opeshealthsystems/medisentria/pull/1) — `b392e92667fa60936fb7da9a366ddd97111c4b4b`.
  - [CI run](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409/job/146322627318) — success.
  - [CI run](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990/job/146322637970) — success.

- [Draft PR](https://github.com/opeshealthsystems/medifinia/pull/1) — `e16afcaacb5bd9a3237f8ff0df62cccc03b67bf5`.
  - [CI run](https://github.com/opeshealthsystems/medifinia/actions/runs/47732340919) — in_progress.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47732340919/job/146344371262) — in_progress.
  - [CI run](https://github.com/opeshealthsystems/medifinia/actions/runs/47732345584) — in_progress.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47732345584/job/146344385301) — in_progress.

- [Draft PR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`.
  - [CI run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563) — success.
    - [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679) — success.
    - [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686) — success.
    - [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700) — success.
    - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701) — success.
    - [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726) — success.
    - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736) — success.
    - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755) — success.
    - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700) — success.
  - [CI run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320) — failure.
    - [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136) — failure.
    - [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381) — success.
    - [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079) — success.
    - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325) — skipped.
    - [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337) — skipped.

- [Draft PR](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`.
  - [CI run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success.
    - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success.
  - [CI run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure.
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure.
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success.
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure.
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure.
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped.
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped.

- [Draft PR](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`.
  - [CI run](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure.
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure.
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure.
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success.
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure.
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped.
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped.

### Change and tests

- [Commit](https://github.com/opeshealthsystems/medifinia/commit/e16afcaacb5bd9a3237f8ff0df62cccc03b67bf5) — parent `53c5541c16479db20e713bc5f25f5b986dc2deda`.
- src/main/java/com/opeshealth/medifinia/Scope.java
- src/test/java/com/opeshealth/medifinia/JournalHttpSecurityTest.java
- docs/http-scope-verification.md

Read actual source, successful prior CI logs and verified sibling signed HTTP tests; checked private visibility, draft status and branch head; non-force expected-head update. No source from OHN.

- 401 unauthenticated and invalid signed claims (wrong signature/issuer/audience, expired/missing expiry, missing tenant/facility, list-valued and shorthand UUID, nil scope)
- 403 read-only write and write-only read; forged tenant/facility headers cannot change scope; cross-tenant and cross-facility GET 404
- Same scope persisted draft read/write; identical replay 200 and conflicting replay 409; unbalanced and foreign-currency proposals 400 with no persistence
- Valid drafts remain DRAFT_NOT_POSTED; invalid write tokens cannot persist proposal

MEDISENTRIA b392e926 both CI jobs successful with actual Gradle logs. MEDIFINIA 53c5541c prior build passed. New MEDIFINIA head CI jobs in progress, Gradle step pending at last check.

### Limitations and next actions

- Master v3.14 retained by recorded reference and SHA-256 from previous register; original master file not independently available in current attachment set. No specification regeneration.
- New MEDIFINIA CI jobs in progress, not passed. No live issuer membership/revocation, database RLS/restricted runtime role, durable audit, full dependencies, entitlement engine, actual settlement, frontends, national load/DR or approvals.
- No upstream changes; full HealthCore build and OHN failures remain. Potentially live historical credentials require owner-led classification/rotation.
- Inspect new MEDIFINIA CI jobs and logs, fix actual failures without weakening signed HTTP tests.
- Implement scoped entitlement concurrency and PostgreSQL RLS/restricted runtime role in bounded increments; continue HealthCore compile blocker remediation in coordination with Institutional Data Engine.
- Keep all eight release gates open.

All eight release gates OPEN. No merge, deploy, history rewrite, private OHN source disclosure, credential retrieval/rotation, live data, actual transactions, archive/terminology edits or weakened tests/scanning.

---

## CMR-NHP-RUN-018 — 2026-12-07

One bounded internal MEDIFINIA entitlement reservation persistence increment; no HTTP exposure or policy activation. Reuse prior master reference and cumulative register, no upstream edits.

[Commit](https://github.com/opeshealthsystems/medifinia/commit/69829555905ef64ddcdc280af9c33350d58987c9) — parent `e16afcaacb5bd9a3237f8ff0df62cccc03b67bf5`. All eight gates OPEN.

### Findings

- All three upstream heads and actual CI jobs unchanged. HealthCore full build failed; 22 module suites, eight fixtures, guardrails and mobile passed; multi-DB and image build skipped. OHN PostgreSQL proof passed at component level only; both OHN PRs secret scan, audit and typecheck failed, unit/container skipped, Java backend guard passed. No secret logs fetched.
- MEDIFINIA e16afcaa both previously pending jobs now completed successfully; logs confirm compileJava, bootJar, compileTestJava, test, check, BUILD SUCCESSFUL. MEDISENTRIA b392e926 both CI jobs remain successful.
- New internal entitlement reservation primitive serializes per scoped grant with PostgreSQL row lock and transaction; rejects conflicting replay, over-capacity and cross-scope access; uses positive integer XAF units and append-only evidence. No live grants or money movement.

### Actual CI evidence

- [Draft PR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`.
  - [CI run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563) — success.
    - [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679) — success.
    - [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686) — success.
    - [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700) — success.
    - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701) — success.
    - [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726) — success.
    - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736) — success.
    - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755) — success.
    - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700) — success.
  - [CI run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320) — failure.
    - [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136) — failure.
    - [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334) — success.
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381) — success.
    - [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413) — success.
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079) — success.
    - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325) — skipped.
    - [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337) — skipped.
- [Draft PR](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`.
  - [CI run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success.
    - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success.
  - [CI run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure.
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure.
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success.
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure.
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure.
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped.
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped.
- [Draft PR](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`.
  - [CI run](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure.
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure.
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure.
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success.
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure.
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped.
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped.
- [Draft PR](https://github.com/opeshealthsystems/medisentria/pull/1) — `b392e92667fa60936fb7da9a366ddd97111c4b4b`.
  - [CI run](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409/job/146322627318) — success.
  - [CI run](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990/job/146322637970) — success.
- [Draft PR](https://github.com/opeshealthsystems/medifinia/pull/1) — `e16afcaacb5bd9a3237f8ff0df62cccc03b67bf5`.
  - [CI run](https://github.com/opeshealthsystems/medifinia/actions/runs/47732340919) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47732340919/job/146344371262) — success.
  - [CI run](https://github.com/opeshealthsystems/medifinia/actions/runs/47732345584) — success.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47732345584/job/146344385301) — success.
- [Draft PR](https://github.com/opeshealthsystems/medifinia/pull/1) — `69829555905ef64ddcdc280af9c33350d58987c9`.
  - [CI run](https://github.com/opeshealthsystems/medifinia/actions/runs/47738889793) — in_progress.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47738889793/job/146365248720) — in_progress.
  - [CI run](https://github.com/opeshealthsystems/medifinia/actions/runs/47738895847) — in_progress.
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47738895847/job/146365267239) — in_progress.

### Changed files

- `src/main/resources/db/migration/V2__entitlement_reservation.sql`
- `src/main/java/com/opeshealth/medifinia/EntitlementReservationService.java`
- `src/test/java/com/opeshealth/medifinia/EntitlementReservationIntegrationTest.java`
- `docs/entitlement-reservation.md`

Read pinned product scope, journal service, migration, errors, integration tests and existing slice documentation; verified previous signed HTTP CI logs; reviewed new scoped lock/transaction, bound predicates, replay and cap checks; checked private visibility/draft/head before non-force update and verified actual PR head afterward. No OHN source retrieved/copied.

### Regression tests — pending new CI

- Concurrent competing requests cannot exceed cap; exact exhaustion accepted; subsequent request rejected.
- Identical concurrent replay consumes only once; amount/actor conflict does not consume more.
- Wrong tenant/facility denied for reads/writes; history deletion and over-limit direct DML rejected.
- Nonpositive amounts rejected; Long.MAX_VALUE exact reservation without overflow.

### Limitations and next actions

- Original master v3.14 not retrieved; retained recorded reference and checksum, prior register priorities, and existing product implementation documentation. No regenerated specification or assertion of full conformance.
- Internal facility-scoped grant model and idempotency key per grant are conservative implementation decisions, not approved scheme policy; no national cross-facility sharing, grant lifecycle, beneficiary authorization, release/consumption, actual settlement, HTTP exposure or live records. No claim direct privileged DML is fully controlled.
- New CI pending. RLS/restricted runtime role, membership/revocation, audit/outbox, full workflows/dependencies, frontend, national load and DR, institutional/legal approval remain outstanding.
- No upstream changes; HealthCore compilation and OHN scan/audit/typecheck failures persist. Owner-led classification and rotation for potentially live historical secrets; no values retrieved.
- Inspect actual new entitlement CI jobs and logs; correct verified failures without weakening tests.
- Implement scoped PostgreSQL RLS/restricted runtime role and verify connection scope leakage; add approved entitlement lifecycle and beneficiary authorization before any HTTP exposure.
- Continue HealthCore compilation remediation in coordination with Institutional Data Engine; no private OHN source copying.
- All eight release gates remain open.

No merge, deploy, history rewrite, private OHN source disclosure, credential retrieval/rotation, live patient data, real financial transaction, frozen archive or terminology edit, or weakened tests/scanning.


---

# Engineering register v3.19 — Run 19

## CMR-NHP-RUN-019 — 2026-12-07

One bounded MEDIFINIA internal full entitlement reservation release increment; no HTTP exposure, refund or settlement. No upstream changes.

Commit [ca20f35961d2cb80c226000524eec2cb43d4537b](https://github.com/opeshealthsystems/medifinia/commit/ca20f35961d2cb80c226000524eec2cb43d4537b), [draft PR #1](https://github.com/opeshealthsystems/medifinia/pull/1).

### Baseline

Original master absent from mounted files; exact-title Library/conversation search returned no matching master. Retained prior version/checksum and product documentation; no fresh master conformance claim.

Prior register SHA-256: `4623b13b52db4a6bbe39c9ab88cf4bde67545d5678b553e5d17f71674bcaf28f`

### Findings

- All three upstream heads and actual CI jobs unchanged. HealthCore full build failed; 22 module suites, eight fixtures, guardrails and mobile passed; multi-DB and image build skipped. OHN PostgreSQL proof passed at component level only; both OHN PRs secret scan, audit and typecheck failed, unit/container skipped, Java backend guard passed. No secret logs fetched.

- Both MEDIFINIA reservation jobs at 69829555 completed successfully; both logs confirm compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL. MEDISENTRIA security jobs remain successful. HealthCore failed quickstart-host compilation logs re-read: MPI, bulk export, clinical observation and analytics API mismatches remain. No edits to shared terminology or upstream.

- New immutable full entitlement release transaction acquires same scoped grant lock as reserve, restores exactly original amount once, constrains scope/amount by composite FK, rejects altered/competing replays and retains historical reservation receipt without re-debiting. No real financial activity.

### Changed files

- `src/main/java/com/opeshealth/medifinia/EntitlementReservationService.java`

- `src/main/resources/db/migration/V3__entitlement_release.sql`

- `src/test/java/com/opeshealth/medifinia/EntitlementReleaseIntegrationTest.java`

- `docs/entitlement-release.md`

### Regression tests — pending

- `fullReleaseRestoresCapacityAndReplaysDoNotReDebit`

- `distinctConcurrentReleasesCannotRestoreCapacityTwice`

- `concurrentExactReplayRestoresCapacityOnce`

- `reserveAndReleaseShareOneGrantLock`

- `releaseScopeReplayConflictAndDatabaseEvidenceConstraints`

- Full release restores capacity; old reserve replay never debits again.

- Competing releases cannot both succeed; identical concurrent release restores capacity once.

- Reserve/release serialize on grant row; final held balance equals remaining active reservation.

- Wrong tenant/facility/grant, missing original, changed replay actor/target rejected.

- Wrong amount composite FK and append-only deletion rejected.

### Actual CI evidence

#### Upstream Verified Heads

[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4` (open draft)

- [Run 47718943295](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295) — success

  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563): success

  - [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679): success

  - [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686): success

  - [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700): success

  - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701): success

  - [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726): success

  - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736): success

  - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755): success

  - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762): success

  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700): success

- [Run 47718943320](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320) — failure

  - [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136): failure

  - [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334): success

  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381): success

  - [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413): success

  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079): success

  - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325): skipped

  - [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337): skipped

[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` (open draft)

- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success

  - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure

  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure

  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success

  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure

  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure

  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped

  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16` (open draft)

- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure

  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure

  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure

  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success

  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure

  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped

  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

#### Product Previous Passed

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `b392e92667fa60936fb7da9a366ddd97111c4b4b` (open draft)

- [Run 47725467409](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409/job/146322627318): success

- [Run 47725470990](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990/job/146322637970): success

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `69829555905ef64ddcdc280af9c33350d58987c9` (open draft)

- [Run 47738889793](https://github.com/opeshealthsystems/medifinia/actions/runs/47738889793) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47738889793/job/146365248720): success

- [Run 47738895847](https://github.com/opeshealthsystems/medifinia/actions/runs/47738895847) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47738895847/job/146365267239): success

#### Products

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `b392e92667fa60936fb7da9a366ddd97111c4b4b` (open draft)

- [Run 47725467409](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725467409/job/146322627318): success

- [Run 47725470990](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47725470990/job/146322637970): success

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `ca20f35961d2cb80c226000524eec2cb43d4537b` (open draft)

- [Run 47745566308](https://github.com/opeshealthsystems/medifinia/actions/runs/47745566308) — in_progress

  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47745566308/job/146386451107): in_progress

- [Run 47745571279](https://github.com/opeshealthsystems/medifinia/actions/runs/47745571279) — in_progress

  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47745571279/job/146386466660): in_progress

### Limitations

- Original master absent from mounted files; exact-title Library/conversation search returned no matching master. Retained prior version/checksum and product documentation; no fresh master conformance claim.

- Full release only, internal trusted caller, per scoped grant key. Original reserve replay remains historical receipt (not current status); no partial release, expiry/revocation, national grant sharing, beneficiary authorization or settlement. Direct privileged table writes and aggregate consistency not fully constrained; no RLS/restricted runtime roles yet.

- New release CI pending. Product workflows, audit/outbox, frontend, national scale and DR, policy/legal approvals remain open.

- HealthCore full compilation errors and OHN secret scan, audit and typecheck failures remain. Owner-led review and rotation of potentially live historical credentials; no values retrieved.

### Release gates

- REL-01 Architecture and source evidence — open

- REL-02 Clinical and public health governance — open

- REL-03 Finance and coverage governance — open

- REL-04 Privacy and legal — open

- REL-05 Security — open

- REL-06 Interoperability — open

- REL-07 Reliability — open

- REL-08 Implementation completeness — open

### Next

- Verify new release CI jobs/logs; remediate failures without weakening tests.

- Implement scoped database RLS and restricted runtime roles with pooling leakage tests; no entitlement HTTP exposure until membership, beneficiary and scheme authorization.

- Continue HealthCore quickstart-host compilation remediation in coordination with Institutional Data Engine; OHN protected.

- All eight production gates remain open.

### Constraints

No merge, deployment, history rewrite, OHN source copying, secret value retrieval, live payment or patient data, archive changes, terminology changes, or weakening tests/scans.


---


# Cumulative engineering register v3.20 — Run 20

## CMR-NHP-RUN-020 — 2026-12-07

One bounded MEDISENTRIA MS-05 PostgreSQL row-level isolation increment, with non-bypass-role regression tests. No upstream changes.

### Baseline

Exact v3.14 master remains unavailable; recovered original v3.2 JSON from Library (MEDISENTRIA_MEDIFINIA_National_SaaS_Master_v3.2.json, lines 285–289 tenant policy and 4224–4231 MS-05). Used that verified baseline and prior v3.19 register; preserved v3.14 version/checksum; no full v3.14 conformance claim.

### Implementation

Commit [2ecbecf7e5b748e150a18c20d172f29f1e557680](https://github.com/opeshealthsystems/medisentria/commit/2ecbecf7e5b748e150a18c20d172f29f1e557680); [draft PR #1](https://github.com/opeshealthsystems/medisentria/pull/1). Parent `b392e92667fa60936fb7da9a366ddd97111c4b4b`. Both repositories private.

- src/main/java/com/opeshealth/medisentria/EvidenceService.java

- src/main/java/com/opeshealth/medisentria/DatabaseScope.java

- src/main/resources/db/migration/V2__episode_row_security.sql

- src/test/java/com/opeshealth/medisentria/DatabaseScopeIntegrationTest.java

- docs/database-scope.md

### Findings

- Actual heads of all three upstream PRs and all listed CI jobs rechecked; unchanged. Full Maven failure logs reread: quickstart-host incompatible patient service accessors, clinical observations, bulk export, MPI and analytics remain. No changes to terminology or OHN; no historical secret logs fetched.

- Both MEDIFINIA full-release builds on ca20f359 succeeded. Both logs confirm compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL; release regression suite passed on that revision.

- MEDISENTRIA forward-only V2 enforces RLS on episode and episode_evidence, with scoped SELECT/INSERT policies and parent lock policy plus append-only trigger. DatabaseScope binds validated tenant/facility transaction-locally for all three service entry points; rejects scope switching and no transaction. Existing explicit query predicates and tests retained.

- Recovered v3.2 master from Library, which explicitly requires tenant_id and database-role RLS, verified memberships and no implicit cross-tenant access (lines 285–289). MS-05 registry requirement located lines 4224–4231. Exact v3.14 master not retrieved.

### Tests — new CI in progress

- directSqlCannotCrossScopeAndLocalSettingsClearOnCommitAndRollback

- bindingWithoutTransactionFailsClosed

- Actual service runs under temporary NOLOGIN/NOBYPASSRLS non-owner role with least privileges for existing service.

- Unfiltered SQL sees only current tenant/facility; no scope sees zero rows; wrong-scope insert fails SQLSTATE 42501.

- Same physical connection loses transaction-local scope after commit and rollback; scope rebinding within an active transaction is denied.

- Binding without a transaction is denied. Existing HTTP and evidence correction tests retained.

### Actual CI evidence


[44 — resuseable-emr-ehr-hie-features](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4` (open draft)

- [Run 47718943295](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295) — success

  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563) — success

  - [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679) — success

  - [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686) — success

  - [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700) — success

  - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701) — success

  - [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726) — success

  - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736) — success

  - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755) — success

  - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762) — success

  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700) — success

- [Run 47718943320](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320) — failure

  - [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136) — failure

  - [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334) — success

  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381) — success

  - [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413) — success

  - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079) — success

  - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325) — skipped

  - [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337) — skipped


[217 — ohn](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` (open draft)

- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success

  - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success

- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure

  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure

  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success

  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure

  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure

  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped

  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped


[218 — ohn](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16` (open draft)

- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure

  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure

  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure

  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success

  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure

  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped

  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped


[1 — medisentria](https://github.com/opeshealthsystems/medisentria/pull/1) — `2ecbecf7e5b748e150a18c20d172f29f1e557680` (open draft)

- [Run 47752358532](https://github.com/opeshealthsystems/medisentria/actions/runs/47752358532) — in_progress

  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47752358532/job/146407890259) — in_progress

- [Run 47752365120](https://github.com/opeshealthsystems/medisentria/actions/runs/47752365120) — in_progress

  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47752365120/job/146407910826) — in_progress


[1 — medifinia](https://github.com/opeshealthsystems/medifinia/pull/1) — `ca20f35961d2cb80c226000524eec2cb43d4537b` (open draft)

- [Run 47745566308](https://github.com/opeshealthsystems/medifinia/actions/runs/47745566308) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47745566308/job/146386451107) — success

- [Run 47745571279](https://github.com/opeshealthsystems/medifinia/actions/runs/47745571279) — success

  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47745571279/job/146386466660) — success

### Limitations

- Exact v3.14 master unavailable; original v3.2 master recovered and targeted sections inspected. No claim of full v3.14 conformance.

- New RLS implementation and regression tests unverified until current CI completes. RLS policies do not protect superuser/BYPASSRLS access. Current application datasource is not yet required to use a restricted non-owner role; separate runtime and migration credentials, startup role checks and actual PgBouncer pooling verification remain required. Transaction-local GUC context is trusted application state, not protection against arbitrary SQL execution.

- MEDIFINIA release passed component/product-slice tests but lacks national beneficiary authorization, membership verification, grant expiry/revocation, partial releases, cross-facility sharing and settlement. No actual payment/refund.

- Full applications, UI, audit/outbox, authorized OHN integration, legal and institutional approval, national-scale load and DR remain outstanding.

- HealthCore full compilation failure and OHN secret/audit/typecheck failures remain. Potentially live historical credentials require owner-led review/rotation; no values retrieved.

### Release gates

- REL-01 Architecture and source evidence — open

- REL-02 Clinical and public health governance — open

- REL-03 Finance and coverage governance — open

- REL-04 Privacy and legal — open

- REL-05 Security — open

- REL-06 Interoperability — open

- REL-07 Reliability — open

- REL-08 Implementation completeness — open

### Next

- Check new MEDISENTRIA RLS CI jobs and failure logs if any; preserve all existing tests.

- Provision and test separated restricted runtime and Flyway migration roles; enforce startup non-bypass checks and verify actual connection-pool reuse. Extend verified pattern to MEDIFINIA.

- Continue bounded settlement integrity and HealthCore quickstart-host compilation remediation; coordinate terminology with Institutional Data Engine.

- All eight production release gates remain open.

### Constraints

No merge, deployment, history rewrite, OHN source copying, secret values, real patient/payment data, archive changes, terminology changes, or weakening tests/scans.


---

# Engineering register v3.21 — Run 21

## CMR-NHP-RUN-021 — 2026-12-07

One bounded MEDIFINIA finance-table RLS increment; no upstream changes.

Baseline: Recovered v3.2 master from Library and inspected tenant_isolation requirement; exact v3.14 remains unavailable, version/checksum retained. Prior v3.20 register preserved.

Prior JSON SHA-256: `567bcd812d0e6978cdec1b6d36d057e7bc4bfdb472ac887565a274b7370c4357`

Commit: [139b00d5874152c90784d86cdd46d3c9bb7545f0](https://github.com/opeshealthsystems/medifinia/commit/139b00d5874152c90784d86cdd46d3c9bb7545f0); [draft PR](https://github.com/opeshealthsystems/medifinia/pull/1).

### Changed files

- `src/main/java/com/opeshealth/medifinia/DatabaseScope.java`

- `src/main/java/com/opeshealth/medifinia/JournalService.java`

- `src/main/java/com/opeshealth/medifinia/EntitlementReservationService.java`

- `src/main/resources/db/migration/V4__finance_row_security.sql`

- `src/test/java/com/opeshealth/medifinia/DatabaseScopeIntegrationTest.java`

- `docs/database-scope.md`

### Findings

- All three upstream PR heads and all jobs rechecked; unchanged. HealthCore full Maven build still fails in quickstart-host (MPI, patient lookup, FHIR export, clinical observations and analytics accessors); logs reviewed. No secret logs retrieved.

- Both MEDISENTRIA RLS jobs succeeded; both logs show compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL. MEDIFINIA prior entitlement release jobs rechecked successful.

- MEDIFINIA adds forward-only V4 forced RLS to journal_proposal, journal_proposal_line, entitlement_limit, entitlement_reservation, entitlement_release. Transaction-local scope binding in all five service methods retains explicit predicates. No grant insert/delete policy; balance updates restricted by tested column grants. Adapted verified MEDISENTRIA pattern.

- New tests exercise restricted-role journal replay and reserve/release, unfiltered SQL visibility for three scopes, cross-scope update and insert, transaction-local cleanup after commit/rollback, and scope rebinding denial. Existing tests unchanged.

### Current CI evidence


**[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)** — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`

- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563) — success

- [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679) — success

- [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686) — success

- [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700) — success

- [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701) — success

- [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726) — success

- [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736) — success

- [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755) — success

- [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762) — success

- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700) — success

- [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136) — failure

- [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334) — success

- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381) — success

- [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413) — success

- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079) — success

- [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325) — skipped

- [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337) — skipped


**[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217)** — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success

- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure

- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success

- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure

- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure

- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped

- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped


**[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218)** — `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure

- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure

- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success

- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure

- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped

- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped


**[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1)** — `2ecbecf7e5b748e150a18c20d172f29f1e557680`

- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47752358532/job/146407890259) — success

- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47752365120/job/146407910826) — success


**[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1)** — `139b00d5874152c90784d86cdd46d3c9bb7545f0`

- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47760221490/job/146432731850) — in_progress

- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47760225950/job/146432744746) — in_progress

### Regression tests — pending

- allFiveTablesAreScopedUnderRestrictedRole

- bindOutsideTransactionDenied

- No scope returns zero rows across all five tables; tenant and facility scopes see only own rows.

- Actual service methods operate under a temporary NOLOGIN NOBYPASSRLS non-owner role with scoped column grants.

- Cross-scope update affects zero rows; cross-scope insert fails SQLSTATE 42501.

- Scope cannot change within a joined transaction; connection state clears on commit/rollback.

- No transaction binding denied.

### Limitations

- Exact v3.14 master not retrieved; recovered v3.2 tenant isolation requirements used; no full v3.14 conformance claim.

- MEDIFINIA RLS tests pending. Both applications still need separately restricted runtime login and migration account, startup checks, real pooling tests; privileged roles bypass RLS; trusted application GUC is not protection against arbitrary SQL execution.

- No grant provisioning policy in new migration; synthetic admin seeds grants only. Live membership, beneficiary/payer/fund authorization, expiry/revocation, partial releases, cross-facility entitlement, settlement remain outstanding.

- Full applications, UI, audit/outbox, authorized OHN API integration, legal/institutional approval, national load/DR remain outstanding.

- HealthCore full build and OHN historical secret scan, dependency audit, typecheck failures remain; owner-led credential review/rotation required. No terminology modifications.

### Release gates

- REL-01 Architecture and source evidence — open

- REL-02 Clinical and public health governance — open

- REL-03 Finance and coverage governance — open

- REL-04 Privacy and legal — open

- REL-05 Security — open

- REL-06 Interoperability — open

- REL-07 Reliability — open

- REL-08 Implementation completeness — open

### Next

- Verify MEDIFINIA new RLS CI jobs and logs; fix failures if present.

- Implement separate runtime/migration database roles and fail-closed startup privilege checks in a bounded increment.

- Continue settlement integrity and HealthCore quickstart-host compilation remediation; coordinate terminology with Institutional Data Engine.

- All eight release gates remain open.

### Constraints

No merge, deployment, history rewrite, OHN source copying, secret values, real patient/payment data, archive changes, terminology changes, or weakening tests/scans.


---

# Cumulative engineering register v3.22 — Run 22

## CMR-NHP-RUN-022 — 2026-12-07

MEDISENTRIA actual restricted runtime login and separate Flyway migration connection; preserve independent trigger regression proof.

### Baseline

MEDISENTRIA_MEDIFINIA_National_SaaS_Master_v3.14.json; SHA-256 28077a0156bbcd30738975c31fff6b5e410495337d7614fd40ca87b4d952fd30
Recovered v3.2 tenant_isolation requirement in Library during this run; exact v3.14 not located. Prior register retained.
Prior JSON SHA-256: 34ca251659e4e51e52726cedd595288408559adcfd7651e2f252c416a5a3c9e5

### Implementation

[3ef20036cc544663a37eca4f961858b7484337cb](https://github.com/opeshealthsystems/medisentria/commit/3ef20036cc544663a37eca4f961858b7484337cb) and [e488bdade53be0765751430676cdc16700aae009](https://github.com/opeshealthsystems/medisentria/commit/e488bdade53be0765751430676cdc16700aae009) — existing [draft PR #1](https://github.com/opeshealthsystems/medisentria/pull/1); no merge.
- `src/main/resources/application.properties`
- `src/main/resources/db/migration/V3__restricted_runtime_grants.sql`
- `src/main/java/com/opeshealth/medisentria/RuntimeDatabaseGuard.java`
- `src/main/java/com/opeshealth/medisentria/EvidenceService.java`
- `.github/workflows/product-ci.yml`
- `src/test/java/com/opeshealth/medisentria/DatabaseScopeIntegrationTest.java`
- `README.md`
- `docs/database-scope.md`

### Findings

- All upstream heads and actual CI jobs rechecked unchanged; HealthCore full Maven failure logs inspected again (quickstart-host MPI, bulk export, clinical observations, analytics and facility accessors). OHN secret logs not fetched.
- MEDIFINIA finance RLS both CI jobs succeeded; both logs show compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL.
- MEDISENTRIA adds forward-only V3 runtime grants, dedicated runtime login, separate Flyway credentials, startup guard requiring safe actual role, no role memberships, forced RLS and restricted table/DDL permissions. All business service tests now run using restricted login rather than superuser.
- Second bounded commit preserves previous immutable trigger proof using synthetic migration connection and asserts SQLSTATE P0001; no production data. Both intermediate CI runs completed successfully; logs show compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL. Final CI runs are still running; both synthetic role provisioning steps passed.

### CI evidence


[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563): success
- [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679): success
- [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686): success
- [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700): success
- [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701): success
- [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726): success
- [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736): success
- [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755): success
- [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700): success
- [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136): failure
- [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381): success
- [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079): success
- [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325): skipped
- [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337): skipped

[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `e488bdade53be0765751430676cdc16700aae009`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47768376571/job/146458706874): in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47768384877/job/146458732366): in_progress

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `139b00d5874152c90784d86cdd46d3c9bb7545f0`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47760221490/job/146432731850): success
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47760225950/job/146432744746): success

Intermediate MEDISENTRIA commit CI:
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47768208580/job/146458211190): success
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47768214542/job/146458229446): success

### Regression evidence

- Restricted actual runtime session role; no SET ROLE fixture needed.
- Runtime cannot disable RLS, modify Flyway history, truncate evidence or create public tables.
- Guard rejects synthetic privileged migration-owner connection.
- Immutable trigger still rejects migration-owner mutation with SQLSTATE P0001 and record remains.
in_progress_not_verified

### Limitations

- Exact v3.14 unavailable; recovered v3.2 and recorded checksum retained.
- MEDISENTRIA new restricted-role tests pending; startup guard is not proof of all privileges, policy expression integrity or ongoing drift. Migration credentials remain in application process environment; separate deployment-time migration job and secret delivery needed.
- MEDIFINIA still needs equivalent runtime/migration role separation and guard; RLS tests use a restricted test role, not restricted runtime by default.
- Live membership, beneficiary/payer/fund authorization, expiry/revocation, partial releases, cross-facility entitlement, settlement, complete workflows/UI, approved interoperability, national load/DR and institutional approvals remain outstanding.
- HealthCore full Maven build and OHN secret scan/dependency audit/typecheck failures remain; owner-led review and rotation of potentially live historical credentials required. No terminology edits.

### Release gates

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Verify final MEDISENTRIA CI and remediate any confirmed failure; do not repeat successful jobs.
- Implement equivalent restricted runtime role for MEDIFINIA while preserving grant provisioning separation.
- Continue settlement integrity and HealthCore quickstart-host compilation remediation; coordinate terminology with Institutional Data Engine.
- All eight production gates remain open.

### Constraints

No merge, deployment, history rewrite, OHN source copying, live secret retrieval, real patient data/transactions, archive or terminology changes, or test/scan weakening.


---

## CMR-NHP-RUN-023 — 2026-12-07

MEDIFINIA restricted runtime login, separate Flyway credentials, and preservation of independently verified finance constraints and immutability tests.

New commit: [0f8f8a2d648de235661e2d32c1533c568adea0fc](https://github.com/opeshealthsystems/medifinia/commit/0f8f8a2d648de235661e2d32c1533c568adea0fc) — private draft PR #1.

### Findings
- All three upstream heads and CI jobs rechecked unchanged. HealthCore full Maven failure logs inspected: quickstart-host MPI, patient access, clinical observation and export API incompatibilities. No OHN secret logs fetched.
- MEDISENTRIA final runtime-role CI jobs passed; both logs show compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL. MEDIFINIA prior RLS jobs also verified from logs.
- MEDIFINIA V5 forward-only migration grants restricted runtime login select, insert on immutable tables and reserved_minor column update only. Startup guard checks role attributes, ownership, memberships, forced RLS and excess privileges. Separate migration credentials.
- Synthetic CI fixtures provision grants only using an isolated migration connection; actual runtime login performs business operations. Counts now use transaction-scoped queries. Existing independent trigger, FK and CHECK assertions retained with explicit SQLSTATE checks. New CI pending.

### CI evidence

[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563): success
- [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679): success
- [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686): success
- [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700): success
- [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701): success
- [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726): success
- [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736): success
- [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755): success
- [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700): success
- [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136): failure
- [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381): success
- [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079): success
- [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325): skipped
- [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337): skipped

[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `e488bdade53be0765751430676cdc16700aae009`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47768376571/job/146458706874): success
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47768384877/job/146458732366): success

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `0f8f8a2d648de235661e2d32c1533c568adea0fc`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47775708515/job/146482363682): in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47775714429/job/146482382620): in_progress

### Regression tests — pending
- Actual restricted runtime login; direct cross-scope SQL denial and connection cleanup.
- No grant provisioning, limit amount modification, schema DDL, RLS disable, migration-history delete or truncate.
- Privileged migration owner rejected.
- Existing immutability P0001, amount FK 23503 and balance CHECK 23514 independently checked, not replaced with permission-denial assertions.

### Limitations
- Exact v3.14 unavailable; v3.2 recovered and historical register preserved.
- MEDIFINIA new restricted-runtime CI pending. Both guards check startup state only, not continuous drift or full policy definitions. Migration credentials still enter application process. Dedicated production migration job and secret isolation needed.
- Runtime grant provisioning intentionally denied; real membership, beneficiary/payer/fund authorization, expiry, revocation, partial releases, cross-facility entitlements and settlement remain outstanding.
- Full workflows/UI, HealthCore integration, approved interoperability, national-scale load, DR and institutional approval outstanding.
- HealthCore full build and OHN secret scan, dependency audit and typecheck remain failed; potentially live historical credentials require owner-led review. No terminology changes.

### Release gates
- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next
- Verify MEDIFINIA latest CI and repair confirmed failures only.
- Separate migration execution from runtime processes; continue settlement integrity and scoped authorization.
- Address HealthCore quickstart-host build incompatibilities; coordinate terminology work with Institutional Data Engine.
- Keep all eight production gates open.

No merge, deployment, history rewrite, OHN source exposure, real patient data, real financial transactions, archive or terminology changes, or test/scan weakening.


## Run 24 — 7 December 2026

MEDISENTRIA independent migration tooling and credential isolation from the packaged application runtime; verify MEDIFINIA restricted-role CI.

### Baseline

Recovered v3.2 master in Library (turn97file0), matching Java 25, Spring Boot 4.x, PostgreSQL 18 and Flyway baseline; exact v3.14 not independently recovered; retained checksum.
Prior JSON SHA-256: `ecab78015ea1ce3f6b8a013eab03948a7dcc9bc897e36ef01c2e448fde46d61c`

### Findings

- All three upstream heads and CI jobs rechecked unchanged. HealthCore full Maven failure logs reviewed: quickstart-host MPI, patient access, clinical observation, bulk export and analytics API incompatibilities. No OHN secret logs fetched.
- MEDIFINIA restricted runtime CI passed both jobs; logs show compileJava, bootJar, compileTestJava, test, check and BUILD SUCCESSFUL. MEDISENTRIA prior restricted runtime CI passed both jobs.
- MEDISENTRIA previously injected Flyway migration credentials into runtime application properties and depended on flywayInitializer. New Gradle migration source set and separate non-web main remove Flyway tooling from the runtime dependency graph and require dedicated migration credentials only during migration. Existing V1–V3 SQL history unchanged.
- CI migration step scoped to synthetic migration credentials; negative admin tests retain separate TEST_MIGRATION_DB_* variables scoped to test step. New classpath assertions and packaged JAR inspection/health smoke test exercise runtime without migration credentials. Existing security tests preserved.

### Exact evidence


[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563): success
- [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679): success
- [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686): success
- [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700): success
- [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701): success
- [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726): success
- [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736): success
- [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755): success
- [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700): success
- [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136): failure
- [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381): success
- [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079): success
- [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325): skipped
- [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337): skipped

[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785418417/job/146514348229): in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): in_progress

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `0f8f8a2d648de235661e2d32c1533c568adea0fc`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47775708515/job/146482363682): success
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47775714429/job/146482382620): success

Change: [ca9cf51ab7ffc49126160662c17772d728341b39](https://github.com/opeshealthsystems/medisentria/commit/ca9cf51ab7ffc49126160662c17772d728341b39) (8 files, private existing draft branch).

### Regression evidence and pending tests

- MEDIFINIA jobs 146482363682 and 146482382620: successful compile/test/check/bootJar, log evidence
- MEDISENTRIA prior jobs 146458706874 and 146458732366: success, latter log confirms tasks
- Apply migrations in a dedicated process
- Run all existing regression tests and assemble runtime JAR
- Verify packaged runtime starts without migration credentials (environment absence, JAR contents, health)
- applicationClasspathHasNoMigrationTooling

New CI jobs in progress; no passing classification for this head.

### Limitations

- New MEDISENTRIA migration separation CI pending; no claim that new tests pass yet. MEDIFINIA migration tooling remains in runtime until equivalent change.
- This is separate process/classpath, not production migration approval or schema attestation. Dedicated deployment identity, migration version compatibility, secret delivery, continuous privilege/policy drift monitoring, rollback/restore drills remain open. Synthetic privileged tests intentionally retain admin access only in test step.
- Exact v3.14 unavailable; v3.2 recovered and historical register preserved.
- Live membership, beneficiary/payer/fund authorization, expiry, revocation, partial releases, cross-facility entitlements, settlement, full workflows/UI, national load, DR, interoperability and institutional approvals outstanding.
- HealthCore full build and OHN secret scan, dependency audit and typecheck remain failed; potentially live historical credentials require owner-led review. No terminology changes.

### Release gates

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Verify MEDISENTRIA migration separation CI and repair confirmed failures only.
- Apply verified separation to MEDIFINIA; continue settlement integrity and scoped authorization.
- Address HealthCore quickstart-host build incompatibilities; coordinate terminology work with Institutional Data Engine.
- Keep all eight production gates open.

No merge, deployment, history rewrite, private OHN source exposure, real transactions, real patient data, archive/terminology changes or test/scan weakening.


---

## CMR-NHP-RUN-025 — 2026-12-07 (v3.25)

MEDIFINIA independent migration tooling and credential isolation, adapting verified MEDISENTRIA implementation.

### Findings

- All upstream PR heads and actual jobs rechecked unchanged; HealthCore quickstart-host Maven errors re-read: MPI private default facility, FHIR bulk/chart portability, clinical observation and analytics API mismatches. No OHN secret logs fetched.
- MEDISENTRIA commit ca9cf51ab7ffc49126160662c17772d728341b39: both jobs 146514348229 and 146514373118 succeeded; logs show three applied migrations, test and bootJar tasks, BUILD SUCCESSFUL and packaged runtime healthy without migration credentials.
- MEDIFINIA prior restricted role tests remain successful on 0f8f8a2d648de235661e2d32c1533c568adea0fc. Its actual build/config still included Flyway and migration credentials in runtime; adapted verified MEDISENTRIA migration source set, independent migration entry point, workflow and runtime properties. Removed only obsolete flywayInitializer dependency annotation from existing mandatory runtime role guard. Existing V1–V5 SQL and business logic unchanged.
- Privileged synthetic fixture credentials now read from TEST_MIGRATION_DB_* only in the test step, preserving localhost product_ci guard and all existing financial integrity, tenant scope, HTTP and concurrency assertions. New workflow checks runtime JAR for migration tooling and starts the packaged runtime without migration or test credentials.

### Current actual heads and CI evidence


[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563): success
- [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679): success
- [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686): success
- [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700): success
- [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701): success
- [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726): success
- [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736): success
- [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755): success
- [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700): success
- [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136): failure
- [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381): success
- [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413): success
- [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079): success
- [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325): skipped
- [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337): skipped

[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785418417/job/146514348229): success
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `bf0b4824d7dadb7bea364337d58013648c2eef2c`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47794888415/job/146546046992): in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47794894836/job/146546064957): in_progress

Change: [bf0b4824d7dadb7bea364337d58013648c2eef2c](https://github.com/opeshealthsystems/medifinia/commit/bf0b4824d7dadb7bea364337d58013648c2eef2c) (8 files; private draft branch).

### Regression checks

- Independent migration process with checksum validation and clean disabled
- Run all existing regression tests and assemble runtime JAR
- Verify no Flyway or migration entry point in runtime JAR; no migration/test credentials in smoke-test environment; packaged runtime health check
- MEDISENTRIA jobs 146514348229 and 146514373118: actual migration, regression and runtime smoke-test success logs
- MEDIFINIA restricted-role jobs 146482363682 and 146482382620: completed success

New test status: in_progress_not_verified

### Limitations

- New MEDIFINIA CI in progress; no new passing classification.
- Process/classpath separation is not production deployment approval, migration schema attestation or evidence of upgraded production schema compatibility; dedicated deployment identity, secret delivery, drift monitoring and restore drills remain open. Existing synthetic CI uses privileged fixture and migration role; production least-privilege provisioning not established.
- Exact v3.14 unavailable for independent retrieval; original v3.2 recovered and historical checksum preserved.
- Live membership and fund/beneficiary authorization, partial releases, expiry/revocation, settlement, cross-facility entitlements, national load/DR, complete workflows/UI, interoperability and institutional approvals remain outstanding.
- HealthCore full Maven failure and OHN secret scan, dependency audit, typecheck failures remain; owner-led credential classification/rotation required. No terminology changes.

### Release gates

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Verify MEDIFINIA migration separation jobs; repair confirmed failures only.
- Advance settlement integrity or live scoped membership authorization after inspecting source and applicable master policy; no real transactions.
- Address HealthCore quickstart-host compilation safely and coordinate terminology with Institutional Data Engine.
- Keep all eight production gates open.

No merge, deployment, history rewrite, private OHN source exposure, credential rotation, real transactions, identifiable patient data, archive/terminology changes or test/scan weakening.

---

## CMR-NHP-RUN-026 — 2026-12-07

Version v3.26. MEDIFINIA scoped entitlement evidence reconciliation and fail-closed service mutation guard; no settlement execution.

Commit: [c214d96c7623dbac6afe715fb86c246e6999ea2f](https://github.com/opeshealthsystems/medifinia/commit/c214d96c7623dbac6afe715fb86c246e6999ea2f); [draft PR #1](https://github.com/opeshealthsystems/medifinia/pull/1). Parent `bf0b4824d7dadb7bea364337d58013648c2eef2c`.

### Findings

- All five actual draft PR heads read, upstream unchanged; actual CI jobs inspected. HealthCore 22 module suites/eight fixtures/security/Kotlin passed, full Maven failed, multi-DB/container skipped. Re-read full Maven log; quickstart-host FHIR bulk/chart portability, identity matching and extended hospital workstation missing symbols remain. OHN persistence proof passed; both OHN general CI runs still fail secret-scan, npm-audit and install-typecheck; Java backend enforcement passes, unit/container skipped. No OHN secret logs fetched.
- MEDIFINIA independent migration jobs both completed successfully. Job logs verify tests and build, five SQL migrations, bootJar and healthy restricted packaged runtime without migration credentials (job 146546046992).
- Source inspection: V5 grants scoped runtime UPDATE(reserved_minor) and insert of reservation/release rows; V2 checks bounds, V3 binds releases to original amount, but aggregate mismatch is not constrained. Added read-only single SQL snapshot reconciliation of unreleased evidence using numeric sum and BigDecimal; new reserve/release requests check evidence while holding existing scoped grant lock. No silent repairs. Exact replays retain historical receipt semantics.
- Reviewed actual three-file commit diff, rechecked expected draft head and used non-force expected-SHA branch update. Confirmed PR head and two newly triggered CI jobs. No migrations, dependencies, or existing tests changed.

### Product CI

- [medisentria](https://github.com/opeshealthsystems/medisentria/pull/1) head `ca9cf51ab7ffc49126160662c17772d728341b39` — private draft
  - [47785426643](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643) — success
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success
- [medifinia](https://github.com/opeshealthsystems/medifinia/pull/1) head `c214d96c7623dbac6afe715fb86c246e6999ea2f` — private draft
  - [47794888415](https://github.com/opeshealthsystems/medifinia/actions/runs/47794888415) — success
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47794888415/job/146546046992): success
  - [47794894836](https://github.com/opeshealthsystems/medifinia/actions/runs/47794894836) — success
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47794894836/job/146546064957): success
  - [47804980606](https://github.com/opeshealthsystems/medifinia/actions/runs/47804980606) — in_progress
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804980606/job/146580451345): in_progress
  - [47804991219](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219) — in_progress
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219/job/146580487505): in_progress

### Upstream verification

- [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) head `3261fcca05fa1f0053f595788e1d7caf7a70b1e4`
  - [47718943295](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295) — success
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146301766563): success
    - [life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479679): success
    - [pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479686): success
    - [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479700): success
    - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479701): success
    - [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479726): success
    - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479736): success
    - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479755): success
    - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302479762): success
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943295/job/146302774700): success
  - [47718943320](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320) — failure
    - [full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767136): failure
    - [security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767334): success
    - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767381): success
    - [mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146301767413): success
    - [coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302315079): success
    - [multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972325): skipped
    - [container image](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47718943320/job/146302972337): skipped
- [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) head `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
  - [47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
    - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
  - [47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
- [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) head `20cfbeff78d8a9857641acaa3ea63af374f80d16`
  - [47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
    - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
    - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
    - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
    - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
    - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### Tests — in progress, not verified

- reconciliationFollowsReservationsAndReleasesWithoutCountingLifetimeTurnover
- mismatchedBalanceBlocksNewOperationsWithoutRepair
- reconciliationNeverReadsAnotherTenantOrFacility

### Limitations

- New tests not yet passed; no local Gradle/PostgreSQL execution available.
- Guard detects existing discrepancy at ordinary service boundary, not arbitrary or concurrent out-of-band scoped SQL writes; database-level aggregate invariant, authorization and controlled recovery still needed. Historical receipts do not attest current balance.
- Per-grant historical scan adds cost under lock; national performance, index/retention strategy and transaction isolation behavior under load unverified.
- Exact v3.14 master not independently retrieved; v3.2 used and prior checksum retained.
- Full HealthCore build, OHN historical credentials owner review/rotation, audit and type checking failures remain. No terminology edits.
- Full product workflows, UI, live memberships, beneficiary authorization, partial releases, expiry/revocation, national cross-facility entitlements, settlement/reconciliation against authorised operator, national load, disaster recovery, institutional approvals outstanding.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Verify new MEDIFINIA PostgreSQL jobs; inspect failure logs before any fix.
- Implement database-level aggregate protection or authorised recovery workflow after concurrency and privilege review; no real payments.
- Resolve HealthCore quickstart-host compile errors safely; coordinate terminology with Institutional Data Engine.
- Keep all eight gates open until evidence independently supports closure.

No merge, production deployment, history rewrite, private OHN source disclosure, credential rotation, real financial transactions, identifiable patient information, archive/terminology changes or test/scan weakening.


---

## CMR-NHP-RUN-027 — 2026-12-07 (v3.27)

**Scope:** HealthCore workstation compile remediation; MEDIFINIA entitlement reconciliation verification. The existing master and prior 26 runs are retained.

**New HealthCore draft commit:** [d6af18b785b86439bb75823983b74dee105a0b24](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/d6af18b785b86439bb75823983b74dee105a0b24) on [PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44), non-force expected-head update.

### Findings

- All five actual PR heads checked at start. HealthCore previous head full Maven failure reproduced from actual job log; 22 suites, eight isolated fixtures, guardrails and Kotlin mobile passed; multi-DB and container skipped. OHN PRs unchanged; persistence proof passed, general CI failed secret scan, npm audit and typecheck; Java enforcement passed, downstream tests/scans skipped. No secret scan logs retrieved.
- MEDIFINIA reconciliation jobs 146580451345 and 146580487505 completed successfully; both logs show bootJar, testClasses, test and BUILD SUCCESSFUL. No individual test XML independently retrieved. MEDISENTRIA prior migration jobs also rechecked as success.
- HealthCore workstation had five missing-accessor errors across NEWS2, quality measure and cohort request/approval notices. Read actual controller, entity definitions, analytics service, contributor rules and W15 issue #17; replaced references with existing domain values, without changing calculations or policy. Approval notice explicitly distinguishes approval from execution. Lab specimen panel code has no existing field; left unresolved rather than discard the requested code.
- Three files changed on existing public HealthCore draft PR #44. No private source copied. Reviewed actual commit diff; expected-SHA non-force update succeeded and PR head confirmed. New CI observed; security guardrails and Kotlin passed, other observed jobs running.
- OHN typecheck failure involves legacy OHN-22 synthetic test helper inferring UUID-only external message ID; existing AGENTS.md prohibits edits to frozen backend TypeScript, so no archive modification or test exclusion attempted.

### New tests — not verified

- `rendersRecordedNews2WithoutRecomputingClinicalScore`
- `rendersPersistedComplianceRateWithoutRecalculatingIt`
- `distinguishesRequestApprovalFromActualExportExecution`

### Exact CI evidence

**[resuseable-emr-ehr-hie-features](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)** — `d6af18b785b86439bb75823983b74dee105a0b24`

- [Run 47815730007](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007) — in_progress
  - [Full Maven build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291006) — in_progress
  - [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291548) — success
  - [Security/migration/secret/assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291600) — success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291630) — in_progress

- [Run 47815730122](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122) — in_progress
  - [22 module suites and JaCoCo](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146617291281) — in_progress

**[ohn](https://github.com/Opesware-Technologies/ohn/pull/217)** — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
  - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success

- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

**[ohn](https://github.com/Opesware-Technologies/ohn/pull/218)** — `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

**[medisentria](https://github.com/opeshealthsystems/medisentria/pull/1)** — `ca9cf51ab7ffc49126160662c17772d728341b39`

- [Run 47785426643](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

**[medifinia](https://github.com/opeshealthsystems/medifinia/pull/1)** — `c214d96c7623dbac6afe715fb86c246e6999ea2f`

- [Run 47804980606](https://github.com/opeshealthsystems/medifinia/actions/runs/47804980606) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804980606/job/146580451345) — success

- [Run 47804991219](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219/job/146580487505) — success

### Limitations

- New HealthCore full build and regression tests not yet verified. Other quickstart compile failures remain, including lab accession, MPI, consent, chart portability and FHIR bulk export.
- Reference UI contains pre-existing fallback facility selection and hardcoded actor attribution; chart portability also contains unverified consent/export safeguards. Do not activate in production. No policy, authorization or terminology edits this run.
- MEDIFINIA service-level reconciliation passed integration jobs; database aggregate enforcement and recovery workflow, national-scale load and cross-facility authorization remain unverified.
- Exact v3.14 master unavailable; v3.2 used and historical reference preserved.
- OHN historical credential findings require owner-led review/rotation; audit and typecheck remain failed. Frozen archive unchanged.
- Full product workflows, frontends, institutional membership and beneficiary authorization, settlement, national-scale load, disaster recovery, institutional and clinical approvals outstanding.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Inspect new HealthCore CI jobs and remaining compilation diagnostics. Do not mark skipped or pending tests passed.
- Address lab accession order/panel contract without dropping clinical evidence; reconcile with Institutional Data Engine before any terminology changes.
- Implement database-level entitlement aggregate protection or authorised recovery workflow in MEDIFINIA, preserve corruption-detection coverage.
- Keep all eight gates open until independently verified.

No merge, deployment, history rewrite, archive change, private source transfer, secret-scan log retrieval, credential rotation, real payment, real patient data, terminology modification or test/scan weakening.


---

## CMR-NHP-RUN-028 — 2026-12-07

HealthCore quickstart FHIR bulk export kickoff facility-scope fail-closed remediation; one confirmed compilation error, four synthetic filter/controller regression tests; no production release.

### Baseline

Recovered v3.2 master (file_00000000480081f4a03a44183a0efe66) inspected this run; fixed CM jurisdiction, verified membership, no implicit cross-tenant scope, role RLS and scoped authorisation requirements. Exact v3.14 master still unavailable; historical checksum retained.

Prior register SHA-256: `92234df1ee9f60dbee0604a9b6ba2a8d467b76c05eacf8de7b86c7452e72dd6f`.

### Findings

- At run start all five PRs were checked against actual heads and their pull_request CI jobs. HealthCore previous head d6af18b7: 22 module suites, eight fixtures, Kotlin, guardrails passed; full Maven failed; multi-DB/container skipped. Actual failure log read, confirming previous five missing workstation accessor diagnostics absent from reported compilation errors (not a passing test). Other errors remain.
- OHN #217/#218 heads unchanged. PostgreSQL component proof and Java guard passed, general CI secret scan, npm audit and typecheck failed; unit/container skipped. No secret logs retrieved or frozen archive changed.
- Both product heads unchanged; actual latest PR integration jobs success (MEDISENTRIA 146514373118; MEDIFINIA 146580487505). No new product changes; earlier push-job results retained as historical.
- Read contributor rules, workstreams, acceptance matrix, W02 issue #4, FhirBulkDataExportController, service, FacilityContext, FacilityTenantInterceptor, host README and POM. The removed currentFacility() accessor was called only after trusting query/header scope and falling back to a default facility. All three kickoff handlers share this resolver. Replaced with filter-bound FacilityContext; optional request facility assertions must match, missing/mismatch throws HTTP 403. No default facility, no new authorisation policy or terminology changes.
- Four regression tests exercise the real facility filter plus controller resolver with synthetic JWT principal, not cryptographic JWT validation or actual export workflows. Reviewed three-file commit diff before non-force expected-head update; actual draft head confirmed at 3c2a305e. HealthCore repo is public; only its own existing source and synthetic tests edited, no private source transferred. New PR CI visible; mobile and guardrails passed, reactor and 22-module suites in progress.

### CI evidence

**[resuseable-emr-ehr-hie-features](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)** — `3c2a305ec735db3cae378c7040d66c57733ef884`

- [Run 47824773446](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446) — in_progress
  - [Kotlin Multiplatform Mobile Build Check](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648121548) — success
  - [Run 22 Module Test Suites & JaCoCo Coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648121920) — in_progress
  - [Build & Unit Tests (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648121993) — in_progress
  - [Security, Migration, Secret & Assurance Doc Guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648122042) — success

- [Run 47824773436](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436) — in_progress
  - [Run All 22 Module Test Suites & JaCoCo Coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146648123098) — in_progress

**[ohn](https://github.com/Opesware-Technologies/ohn/pull/217)** — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
  - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success

- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

**[ohn](https://github.com/Opesware-Technologies/ohn/pull/218)** — `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

**[medisentria](https://github.com/opeshealthsystems/medisentria/pull/1)** — `ca9cf51ab7ffc49126160662c17772d728341b39`

- [Run 47785426643](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

**[medifinia](https://github.com/opeshealthsystems/medifinia/pull/1)** — `c214d96c7623dbac6afe715fb86c246e6999ea2f`

- [Run 47804980606](https://github.com/opeshealthsystems/medifinia/actions/runs/47804980606) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804980606/job/146580451345) — success

- [Run 47804991219](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219/job/146580487505) — success

### HealthCore prior head CI (d6af18b7)

- [Run 47815730007](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007) — failure
  - [Build & Unit Tests (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291006) — failure
  - [Kotlin Multiplatform Mobile Build Check](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291548) — success
  - [Security, Migration, Secret & Assurance Doc Guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291600) — success
  - [Run 22 Module Test Suites & JaCoCo Coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146617291630) — success
  - [JaCoCo coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146618253052) — success
  - [Hardened Java 25 Container Image Build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146618949494) — skipped
  - [Multi-DB Liquibase & Testcontainers IT](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730007/job/146618949632) — skipped

- [Run 47815730122](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122) — success
  - [All 22 Module Test Suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146617291281) — success
  - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667663) — success
  - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667685) — success
  - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667710) — success
  - [Pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667743) — success
  - [Life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667749) — success
  - [Diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667778) — success
  - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667818) — success
  - [Pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146618667859) — success
  - [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47815730122/job/146619233093) — success

### New regression tests — pending verification

- `missingContextCannotBeReplacedByParameterOrHeader`
- `verifiedFacilityAllowsMatchingAssertionsOnly`
- `forgedHeaderRejectedBeforeController`
- `filterClearsScopeAfterRejectedParameter`

### Limitations

- New full build and four regression tests not verified. Existing compilation errors include private default facility usage, MPI merge accessors, FHIR chart and bulk data service, lab panel contract. Prior workstation regression tests not verified by full build.
- Scope change covers kickoff only. Existing export service uses in-memory job store and default facility on direct service call; status/download/cancellation lack verified facility and requester authorization. Existing broad permission and chart export consent issues need separate work. Do not enable export endpoints in production.
- No local Java 25 reactor execution performed. Synthetic JWT principal tests are not signature-verification, end-to-end or database integration tests.
- MEDIFINIA aggregate database consistency, controlled recovery, settlement, beneficiary authorization and live institutional memberships remain outstanding. Both applications need complete workflows/UI, national-scale load and DR tests.
- Exact v3.14 master unavailable; recovered v3.2 inspected; checksum retained. OHN historical potential credential findings require owner-led review and rotation; npm audit and type checking still fail. Institutional and clinical authorizations pending.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Check new HealthCore reactor/guardrails and module jobs; verify remaining compile diagnostics; no blind reruns.
- Secure bulk job lifecycle and direct service scope with requester/facility tests; do not enable export routes.
- Advance MEDIFINIA database aggregate integrity and authorized settlement/recovery; preserve corruption-detection coverage.
- Coordinate terminology work before modifying shared terminology contracts. Maintain all eight release gates open.

No merge, deployment, history rewrite, frozen archive change, private source transfer, OHN secret log retrieval, credential rotation, real payment, real patient data, terminology modification or test/scan weakening.

---

## CMR-NHP-RUN-029 — 2026-12-07

Bounded HealthCore quickstart MPI candidate eligibility remediation for three confirmed compilation diagnostics; five synthetic unit tests. Cameroon national programme; no product release.

Parent register SHA-256: `7cda3e3be8a6690815551f9b429b093f24f5c8cd15ae03c780f467d7113e5e89`. Recovered v3.2 authority registry inspected; v3.14 reference/checksum retained.

Commit: [6d0d0da654d8259446cc3e7c9c7159ff3d6fc2b8](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/6d0d0da654d8259446cc3e7c9c7159ff3d6fc2b8); [draft PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44).

### Findings

- All five actual open draft PR heads and their pull_request jobs were re-read before edits. HealthCore starting head 3c2a305e: full Maven failed, 22 module suites, eight independent fixtures, Kotlin, security and coverage jobs passed; multi-DB/container skipped. Actual compiler failure log job 146648121993 read; previous bulk kickoff missing-interceptor-accessor diagnostic absent, but its tests did not execute in the failed reactor.
- OHN #217/#218 unchanged; persistence proof and Java guard succeeded; historical secret scan, npm audit, type checking failed; unit and container jobs skipped. No raw OHN secret logs retrieved, no frozen archive edits.
- Product PR heads unchanged and latest PR PostgreSQL jobs successful. Push-event results from earlier runs remain historical, not newly inspected this run.
- Inspected AGENTS.md, workstream board, acceptance matrix, issue #5, quickstart IdentityMatchingService, canonical MPI PatientAggregateEntity, README, POM and preceding controller regression example. PR #2 head bc9b2da58b80c003361f25c00d7ec253ee69a591 has identical IdentityMatchingService blob dc4a35470855fe27528bf9986a018829a3359fd6; no edit to PR #2 or terminology modules.
- Actual compiler failures at three call sites referenced nonexistent getMergedIntoPatientId(). Canonical MPI uses survivingPatientId persisted in surviving_patient_id. Shared package-private eligibility predicate requires a non-null record and ID, active flag, and absent survivor link. Interactive matching, duplicate-scan indexing and candidate blocking use it consistently, retaining self-match exclusion. No scoring changes or new identity authority.
- Created a three-file commit with five new synthetic JUnit tests and documentation. Reviewed actual commit patch before non-force update with expected parent. First PR read lagged; subsequent reads confirmed commit 6d0d0da654d8259446cc3e7c9c7159ff3d6fc2b8 as head. New CI jobs observed; guardrails passed, reactor and modules running. No local Maven run or persisted integration test.

### Changed files

- `healthcore-quickstart-host/src/main/java/com/opeshealth/healthcore/quickstart/service/IdentityMatchingService.java`
- `healthcore-quickstart-host/src/test/java/com/opeshealth/healthcore/quickstart/service/IdentityMatchingCandidateRegressionTest.java`
- `healthcore-quickstart-host/README.md`

### Exact-head CI evidence

#### [exerateanalytical/resuseable-emr-ehr-hie-features PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `6d0d0da654d8259446cc3e7c9c7159ff3d6fc2b8`

- [Run 47836631577](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577) — in_progress
  - [Build & Unit Tests (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689202312) — in_progress
  - [Kotlin Multiplatform Mobile Build Check](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689202857) — in_progress
  - [Security, Migration, Secret & Assurance Doc Guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689202876) — success
  - [Run 22 Module Test Suites & JaCoCo Coverage (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689203006) — in_progress
- [Run 47836631742](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742) — in_progress
  - [Run All 22 Module Test Suites & JaCoCo Coverage (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146689201255) — in_progress

Previous head `3c2a305ec735db3cae378c7040d66c57733ef884` (completed jobs):

- [Run 47824773446](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446) — failure
  - [Kotlin Multiplatform Mobile Build Check](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648121548) — success
  - [Run 22 Module Test Suites & JaCoCo Coverage (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648121920) — success
  - [Build & Unit Tests (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648121993) — failure
  - [Security, Migration, Secret & Assurance Doc Guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146648122042) — success
  - [JaCoCo 22-Module Coverage Summary & PR Comment](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146649242195) — success
  - [Hardened Java 25 Container Image Build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146649947731) — skipped
  - [Multi-DB Liquibase & Testcontainers IT](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773446/job/146649948030) — skipped
- [Run 47824773436](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436) — success
  - [Run All 22 Module Test Suites & JaCoCo Coverage (JDK 25)](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146648123098) — success
  - [Diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076348) — success
  - [Life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076480) — success
  - [Pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076511) — success
  - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076589) — success
  - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076606) — success
  - [Pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076610) — success
  - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649076680) — success
  - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649078090) — success
  - [JaCoCo coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47824773436/job/146649593647) — success

#### [Opesware-Technologies/ohn PR #217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123) — success
  - [PostgreSQL component proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success
- [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

#### [Opesware-Technologies/ohn PR #218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930) — failure
  - [secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
  - [Java guard](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
  - [typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
  - [unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
  - [container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

#### [opeshealthsystems/medisentria PR #1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`

- [Run 47785426643](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

#### [opeshealthsystems/medifinia PR #1](https://github.com/opeshealthsystems/medifinia/pull/1) — `c214d96c7623dbac6afe715fb86c246e6999ea2f`

- [Run 47804991219](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219) — success
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219/job/146580487505) — success

### New unit tests — pending verification

- `activeUnmergedRecordRemainsEligible`
- `inactiveRecordWithoutMergeLinkIsExcluded`
- `retiredMergeSourceIsExcludedEvenWithInconsistentActiveFlag`
- `reversedLinkIsEligibleOnlyWhenRecordIsActive`
- `nullAndIdlessRecordsAreExcluded`

### Limitations and decisions

- Three missing-accessor diagnostics targeted, not verified removed by a completed new reactor. Five new predicate tests and previous host regression tests are not yet verified; no claim of complete MPI or clinical workflow.
- IdentityMatchingService still has private default-facility references and cross-facility authorization problems. Persisted merge/reversal, live identity authority, scoped steward flags, actor attribution and full HTTP authorization remain outstanding. The new tests exercise a shared predicate, not actual merge transactions.
- Other confirmed compilation blockers: ConsentService and FederatedHieExchangeService default-facility use; FHIR bulk export patient APIs and encounter practitioner accessor; chart portability chief complaint/observation API and package; lab specimen panel-code contract. Do not drop clinical evidence merely to compile.
- Bulk export status/download/cancel and service-level scope, persisted export and consent still need remediation. No local Java 25 execution. New CI evidence is exact-head job-level, not individual XML test reports.
- MEDIFINIA database aggregate integrity, beneficiary authorization, settlement and controlled recovery remain incomplete. Both products still require complete workflows/UI, institutional memberships, national-scale load, disaster recovery and external approvals.
- Recovered master v3.2 inspected: identity authority remains with designated registry or formally designated OHN MPI, ambiguous matches reviewed, no new official ID without authority. Exact v3.14 not retrieved; prior reference/checksum preserved. OHN historical credential findings require owner-led review and rotation; dependency audit and type checking remain unresolved.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

### Next

- Check new HealthCore exact-head CI and remaining diagnostics; preserve failed/skipped/pending distinctions.
- Address remaining scope/identity facility authorization with fail-closed service and controller checks; avoid making default facility public.
- Secure bulk export lifecycle and consent before enabling production use.
- Advance MEDIFINIA database-enforced aggregate consistency and authorized settlement, preserving corruption regression coverage.
- Coordinate terminology changes with Institutional Data Engine; no overlapping edits. Maintain eight open gates.

No merge, deployment, force push, archive edits, private source transfer, OHN secret-value retrieval, credential rotation, real payment, real patient data, terminology changes or weakened tests/scans.



---

# CMR-NHP-RUN-030 — 2026-12-07

HealthCore quickstart MPI match initiation facility assertion guard; one confirmed compiler diagnostic; four synthetic scope/interceptor regressions. No release.

## Findings
- Prior Maven job 146689202312 confirms missing private DEFAULT_FACILITY_ID access in IdentityMatchingController; previous getMergedIntoPatientId errors absent, but quickstart tests not executed due to other compile errors.
- Both POST match handlers now require active FacilityContext; body/header facility IDs are assertions only, mismatch or absent context throws 403. No default facility assigned.
- Reviewed source, failure log, contributor instructions and actual three-file commit diff before updating draft PR. No changes to terminology, data model, matching thresholds or frozen TypeScript.

## Exact evidence

### https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44 — `0606895ce4fc3474010f654df997ab5f4b4ccb49`
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689202312) — failure
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689202857) — success
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689202876) — success
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146689203006) — success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146690728378) — success
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146691791152) — skipped
- [Multi-DB IT](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631577/job/146691792816) — skipped
- [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146689201255) — success
- [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296041) — success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296089) — success
- [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296125) — success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296139) — success
- [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296158) — success
- [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296212) — success
- [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296263) — success
- [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690296323) — success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47836631742/job/146690929043) — success
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47847524489/job/146727171971) — in_progress
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47847524489/job/146727172638) — in_progress
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47847524489/job/146727172665) — in_progress
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47847524489/job/146727172699) — in_progress
- [Independent module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47847524548/job/146727171821) — in_progress

### https://github.com/Opesware-Technologies/ohn/pull/217 — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

### https://github.com/Opesware-Technologies/ohn/pull/218 — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

### https://github.com/opeshealthsystems/medisentria/pull/1 — `ca9cf51ab7ffc49126160662c17772d728341b39`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

### https://github.com/opeshealthsystems/medifinia/pull/1 — `c214d96c7623dbac6afe715fb86c246e6999ea2f`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47804991219/job/146580487505) — success

## Tests
- missingScopeFailsClosedEvenWithSuppliedFacility — pending
- matchingAssertionsUseOnlyVerifiedFacility — pending
- forgedFacilityHeaderNeverReachesMatchScope — pending
- rejectedBodyScopeClearsThreadContext — pending

## Limitations
- Scope guard/interceptor tests are not cryptographic JWT, full HTTP, persistent MPI or institutional authorization evidence.
- Direct matching service, scan, compare, flag reads, merge/reversal, audit attribution, consent, chart portability, federated HIE, bulk export and lab specimen contracts remain unresolved.
- OHN secret scan failures require owner review and rotation if live; dependency/typecheck failures and skipped tests remain. No secret values fetched or reproduced.
- MEDIFINIA database aggregate enforcement and settlement; full products, national load/DR and institutional approvals remain outstanding.

All eight production gates remain open.

## Next
- Verify exact candidate CI; resolve remaining identity matching service and consent facility errors with explicit authorization.
- Advance MEDIFINIA database-level consistency and settlement.
- Continue full product acceptance and external governance evidence.


## CMR-NHP-RUN-031 — 2026-12-07

MEDIFINIA fail-closed operational balance reads using existing scoped evidence reconciliation; no new payment or eligibility workflow. Reconcile independently observed HealthCore head.

### Findings
- Read all five current draft PR heads and actual PR CI jobs. HealthCore head advanced from 0606895c to ed5a0255 since available register; inspected intervening commit diff: five synthetic service scope tests and facility checks in direct MPI matching. Preserved branch without editing. Latest full Maven job failed; read actual error log: remaining consent, FHIR chart and bulk export, federated HIE, MPI scan/steward and laboratory specimen errors. New quickstart regression execution not established. OHN heads unchanged; component proof and Java guard passed; secret scan, audit and typecheck failed; unit/container skipped. No OHN secret logs fetched.
- MEDIFINIA previous PR integration job 146580487505 succeeded; log confirms compile, test, check and bootJar. MEDISENTRIA unchanged with successful PR integration job 146514373118.
- Source and migration inspection: ordinary balance() previously returned stored balance without verifying evidence, despite write-side reconciliation. Reuse single-statement readReconciliation; conflict for drift, missing semantics retained across tenant/facility. Diagnostic reconciliation and immutable historical receipts unchanged. No database migration or dependency changes.
- Reviewed exact three-file diff; verified private destination and expected draft head before non-force ref update. Initial PR read was stale; subsequent PR read confirmed new SHA. Both new integration jobs observed in progress.

### Current repository and CI evidence

#### [exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `ed5a025582862d4423d9a43749f1deae1ce3ea8e`
- [Security migration secret assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815) — success
- [Full Maven build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204) — failure
- [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373) — success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402) — success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206) — skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250) — skipped
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187) — success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008) — success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519) — success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532) — success
- [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545) — success
- [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559) — success
- [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607) — success
- [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658) — success
- [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674) — success
- [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675) — success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095) — success

#### [Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

#### [Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

#### [opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

#### [opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `10c7edcd0f7a7c152c284d2cc444cbaeb37558d6`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47861863955/job/146777788968) — in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47861878600/job/146777839974) — in_progress

### New MEDIFINIA regression tests (pending)
- operationalBalanceRejectsBothUnderstatementAndOverstatement
- operationalBalanceRejectsUnpairedEvidenceWithoutRepair

### Limitations
- No local Gradle or PostgreSQL execution; new regression tests not yet verified.
- Raw SQL can still create divergence; new read guard does not impose an aggregate invariant or prevent compromised runtime writes. Read-side scan costs unmeasured at national scale. No financial recovery, settlement, authorization or new HTTP endpoint.
- HealthCore full reactor fails; quickstart regression tests not proven. OHN historical credential findings require owner review and rotation if live; dependency audit and typecheck failures and skipped checks remain. No frozen TypeScript or terminology changes.
- Exact v3.14 master unavailable; v3.2 reused. Complete applications, institutional authorization, national load and DR remain outstanding.

### Next
- Verify both new MEDIFINIA CI jobs; inspect actual logs.
- Implement database-level aggregate protection with serialized scoped grant locking and preserve historical drift regression coverage; no settlement until authorised.
- Resolve remaining HealthCore quickstart compilation blockers without overriding intervening branch changes; coordinate terminology separately.
- Keep all eight production release gates open.

### Release gates
- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

No merge, deployment, force push, archive modification, private source transfer, credential rotation, real transaction, weakened tests or security scans. No shared terminology edits.


## CMR-NHP-RUN-032 — 2026-12-07

MEDIFINIA scoped database evidence-insert serialization, a bounded prerequisite to aggregate commit-time consistency. Verify prior operational balance CI and all required upstream heads.

Commit: [bf67b772c28506db7f0cbdc344ed63d6db3efc69](https://github.com/opeshealthsystems/medifinia/commit/bf67b772c28506db7f0cbdc344ed63d6db3efc69)

### Baseline
Located v3.2 master JSON in Library (file_00000000480081f4a03a44183a0efe66); used its existing cumulative register mapping of hf-coverage and corroborating earlier master excerpts on atomic locks and authoritative financial consistency. Exact v3.14 not recovered; historical checksum retained.
Prior register SHA-256: `2dd6ba7d7f6896bf3126717700e1e6d4b6a5c5d24495a0b6f3b51d949ce87b6f`

### Findings
- Rechecked all five actual open draft PR heads and current pull-request CI jobs. HealthCore unchanged at ed5a0255; full Maven job 146772322204 failed with consent, chart portability, bulk export, federated HIE, identity steward and lab specimen compilation errors; 22-module and eight isolated fixture workflows passed, multi-DB and hardened image skipped. OHN heads unchanged; persistence proof and Java enforcement passed; secret scan, dependency audit and typecheck failed; unit and container skipped. No OHN secret logs fetched.
- MEDIFINIA commit 10c7edcd now has two successful integration jobs. Both actual logs show Gradle test and bootJar execution and BUILD SUCCESSFUL; individual XML reports not retrieved. MEDISENTRIA head unchanged and integration job success confirmed.
- Inspected MEDIFINIA entitlement service, V2-V5 migrations, runtime guard, scoped transaction helper, regression tests, and actual workflow. Direct evidence insert can otherwise avoid the grant non-key writer lock. V6 security-invoker before-insert triggers acquire FOR NO KEY UPDATE on the exact tenant/facility/entitlement row for reservation and release. Missing/invisible grant fails with SQLSTATE 42501. No privilege change or old migration edits.
- Added a synthetic PostgreSQL regression checking lock timeouts on both raw evidence insert paths (55P03), independent grant progress, absence of inserted rows and normal release after unlock. Preserved all existing drift and integrity tests.
- Private repository and current draft head verified. Reviewed three-file commit diff, rechecked branch ref, applied non-force expected-head update. Subsequent PR and branch reads confirm exact new head; two current CI jobs observed running at container initialization.

### Actual CI evidence

#### [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `ed5a025582862d4423d9a43749f1deae1ce3ea8e`
- [Security migration secret assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815) — success
- [Full Maven build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204) — failure
- [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373) — success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402) — success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206) — skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250) — skipped
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187) — success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008) — success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519) — success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532) — success
- [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545) — success
- [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559) — success
- [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607) — success
- [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658) — success
- [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674) — success
- [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675) — success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095) — success

#### [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

#### [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

#### [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

#### [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `bf67b772c28506db7f0cbdc344ed63d6db3efc69`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47872917206/job/146816914527) — in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47872930497/job/146816959771) — in_progress

### Prior MEDIFINIA read-side evidence — successful
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47861863955/job/146777788968) — success
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47861878600/job/146777839974) — success

### New regression — pending
- rawEvidenceInsertsSerializeWithGrantWriterWithoutBlockingUnrelatedGrant

### Limitations
- New V6 and regression not executed locally; CI pending. New trigger serializes evidence writers but does not reject every inconsistent committed transaction; raw scoped SQL can still create drift. Missing/invisible grant now returns 42501 before FK check. Multi-grant lock ordering, deadlock behavior, lock overhead and national load remain unverified.
- HealthCore quickstart-host still fails; regression execution not proven. Federated HIE service source inspected; synthetic in-memory trust anchors, fabricated matching and hardcoded audit context are not national interoperability evidence. No edits there.
- OHN potential historical credentials require owner review and rotation if live; audit and typecheck failures remain. Exact v3.14 master unavailable. Complete applications, beneficiary and institutional authorization, settlement, recovery, national load and DR outstanding.

### Next
- Verify both new MEDIFINIA migration and regression CI jobs.
- Advance aggregate commit-time consistency while preserving existing drift diagnosis and historical immutability tests; assess multi-grant lock ordering.
- Resolve confirmed HealthCore quickstart compilation and authorization blockers; coordinate terminology separately.
- Keep all eight national production gates open.

### Release gates
- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

No merge, deployment, force push, archive modification, private source transfer, credential rotation, real transaction, weakened tests or security scans. No shared terminology edits.


## CMR-NHP-RUN-033 — 2026-12-07

MEDIFINIA bounded atomic multi-grant reservation in canonical lock order, plus prior V6 verification and upstream CI recheck.

### Baseline
Recovered v3.2 JSON in library, findings A12 and hf-coverage: deterministic multi-bucket locks and atomic coverage consistency. Exact v3.14 not retrieved; preserved historical checksum.
Prior SHA-256: `b00188965abd955397f841c756403f0bc87fbe9f1e5a9e68d494518b0a1429d3`.

### Verified upstream heads and jobs

[https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `ed5a025582862d4423d9a43749f1deae1ce3ea8e`
- [Security migration secret assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815) — success
- [Full Maven build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204) — failure
- [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373) — success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402) — success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206) — skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250) — skipped
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187) — success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008) — success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519) — success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532) — success
- [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545) — success
- [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559) — success
- [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607) — success
- [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658) — success
- [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674) — success
- [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675) — success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095) — success

[https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

[https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

### Product evidence

[https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

[https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `49620dbed03a5c00889ac9fee6a4cceedcbd6ae2`
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47884095697/job/146856363228) — in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47884107517/job/146856401853) — in_progress
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47872917206/job/146816914527) — success
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47872930497/job/146816959771) — success

### Findings
- V6 evidence serialization: both prior CI jobs completed successfully. Actual logs confirm migration 6, :test and BUILD SUCCESSFUL; individual test XML not independently inspected.
- Existing reservation service locks one grant per call; multi-grant callers otherwise risk inconsistent lock order and separate commits. New internal reserveBatch validates distinct scoped grants and bounds batch to 1–32, sorts canonical UUID text, requires fresh transaction, invokes existing reserve logic under a single transaction, returns canonical-order receipts.
- Actual commit diff reviewed: only EntitlementReservationService.java, EntitlementBatchReservationIntegrationTest.java, docs/entitlement-reconciliation.md. No changes to migrations, previous tests or permissions. Expected-head non-force update succeeded; Git ref and draft PR head independently confirmed.
- HealthCore full Maven still fails on consent, MPI, FHIR chart/bulk export, federated HIE, laboratory specimen APIs. No terminology edits or duplicated Institutional Data Engine work. OHN jobs unchanged.

### Limitations
- Fresh transaction required; no joining prelocked caller transactions. 32-grant cap is provisional and not benchmarked. Per-item exact historical receipts are not persisted whole-batch idempotency; mixed replay/new commands are not a batch identity contract.
- No aggregate commit-time enforcement against arbitrary SQL. Existing intentional drift-injection tests preserved; future invariant must retain equivalent diagnostic regression coverage. No mixed reserve/release ordering or settlement.
- No national workload, DR, institutional authorization, complete applications or official approval. OHN historical secret findings require owner-led review/rotation where applicable; no values exposed. Exact v3.14 unavailable.

### Next
- Verify both new batch CI jobs and tests.
- Design database aggregate commit-time integrity without weakening existing diagnostic tests; evaluate full-batch idempotency and multi-grant release.
- Resolve confirmed HealthCore compilation and authorization issues; coordinate shared terminology separately.
- Keep all 8 release gates open.

### New regression tests — pending
- reverseInputUsesCanonicalOrderAndExactReceiptReplay
- laterInsufficientGrantRollsBackEarlierEvidenceAndBalance
- laterForeignGrantRollsBackEarlierScopedWrite
- opposingConcurrentBatchesCannotPartiallyReserveOrOverrun
- duplicateOversizedAndJoinedTransactionsFailClosed

### Release gates
- REL-01 Architecture and source evidence — open
- REL-02 Clinical and public health governance — open
- REL-03 Finance and coverage governance — open
- REL-04 Privacy and legal — open
- REL-05 Security — open
- REL-06 Interoperability — open
- REL-07 Reliability — open
- REL-08 Implementation completeness — open

No merge, deployment, history rewrite, credential rotation, archive modification, private source transfer, real financial transaction, terminology modification, or weakening of tests or security scans.


---

# Engineering run 034 — 2026-12-07

MEDIFINIA atomic bounded full-release batch, prior reservation batch CI verification and upstream recheck; Cameroon only.

## Baseline
Recovered v3.2 and v3.3 library excerpts: hf-coverage atomic locks by beneficiary/benefit/period and authoritative coverage; exact v3.14 not retrieved. Prior register and prior reservation implementation reused.

## Implementation
New releaseBatch internal trusted caller, fresh transaction, 1–32 distinct scoped grants, canonical UUID ordering consistent with reserveBatch, full releases, rollback on later failure, preserves exact individual receipt replay. Three-file addition-only diff inspected before expected-head non-force update; PR head independently verified.

Commit: https://github.com/opeshealthsystems/medifinia/commit/3f8296b814c352a7f55fc4dc9b75204f68c0e3a5

## Evidence
Both push and PR integration jobs completed success. Actual logs show applied six migrations, :test and BUILD SUCCESSFUL. No per-test XML retrieved.

HealthCore full Maven failed on quickstart-host API and private default facility references; 22 suites, eight fixtures and guardrails passed; multi-DB and container skipped. OHN persistence proof and Java backend enforcement passed; secret scan, npm audit and typecheck failed; unit/container skipped.

- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204 — failure
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206 — skipped
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250 — skipped
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675 — success
- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095 — success
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901 — success
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199 — failure
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652 — success
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820 — failure
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797 — failure
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927 — skipped
- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267 — skipped
- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660 — failure
- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113 — failure
- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164 — success
- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336 — failure
- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395 — skipped
- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157 — skipped
- https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118 — success
- https://github.com/opeshealthsystems/medifinia/actions/runs/47896288101/job/146899628062 — in_progress
- https://github.com/opeshealthsystems/medifinia/actions/runs/47896300839/job/146899676532 — in_progress

Prior batch verification:
- https://github.com/opeshealthsystems/medifinia/actions/runs/47884095697/job/146856363228 — success
- https://github.com/opeshealthsystems/medifinia/actions/runs/47884107517/job/146856401853 — success

## New regression cases (pending)
- reverse order and exact replay
- later missing reservation rollback
- foreign facility rollback
- competing distinct release IDs
- concurrent reserve and release batches
- invalid and joined transactions fail closed

## Limitations
- Not whole-batch idempotency or a mixed-operation single batch; no HTTP endpoint or actual settlement.
- Aggregate database commit-time enforcement and arbitrary SQL consistency remain open.
- 32-item limit inherited, not benchmarked.
- No independent institutional authority, complete workflows/frontend, national load, DR or financial settlement evidence.
- Owner-led review and possible rotation of historical OHN credentials remains required.
- Exact v3.14 master unavailable; recovered v3.2 and v3.3 excerpts reused.

## Release gates
- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

No merge, deployment, force push, private source transfer, real financial transaction, credential rotation, terminology change, or weakening of tests/security scans. Both product repositories verified private.

## Next
- Verify new CI jobs and test reports if available
- Aggregate commit-time consistency and safe synthetic diagnostic fixture strategy
- Whole-batch idempotency and controlled settlement
- HealthCore compilation and authorization remediation
- Complete product workflows and release gate evidence


---

## CMR-NHP-RUN-035 — 2026-12-07

MEDIFINIA scoped persistent reservation batch idempotency; prior release batch integration verification and upstream head/job recheck; Cameroon only.

### Baseline

Recovered v3.2 library excerpts on hf-coverage atomic locks and hf-ledger strong consistency; exact v3.14 not recovered. Existing v3.34 register and source used.

### Implementation

Added a keyed reservation batch overload, immutable PostgreSQL V7 batch receipt, forced tenant/facility RLS, scoped insert/select privileges, versioned canonical command and actor comparison, and read-only historical evidence replay. Receipt insertion and reservation writes share a transaction. Existing overloads preserved; exact historical item adoption permitted on first call. Reviewed four-file addition-only diff; non-force expected-head update succeeded; actual PR head confirmed after initial stale read.

Commit: https://github.com/opeshealthsystems/medifinia/commit/402004f2818b42a47558e0ed9e39656f803ff343

### Changed files

- src/main/java/com/opeshealth/medifinia/EntitlementReservationService.java
- src/main/resources/db/migration/V7__entitlement_reservation_batch.sql
- src/test/java/com/opeshealth/medifinia/EntitlementBatchReceiptIntegrationTest.java
- docs/entitlement-reconciliation.md

### CI and heads

**https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44** — `ed5a025582862d4423d9a43749f1deae1ce3ea8e` — open draft

- [Security migration secret assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815): success
- [Full Maven build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204): failure
- [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402): success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206): skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250): skipped
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187): success

- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008): success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519): success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532): success
- [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545): success
- [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559): success
- [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607): success
- [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658): success
- [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674): success
- [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675): success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095): success

**https://github.com/Opesware-Technologies/ohn/pull/217** — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e` — open draft

- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

**https://github.com/Opesware-Technologies/ohn/pull/218** — `20cfbeff78d8a9857641acaa3ea63af374f80d16` — open draft

- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

**https://github.com/opeshealthsystems/medisentria/pull/1** — `ca9cf51ab7ffc49126160662c17772d728341b39` — open draft

- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

**https://github.com/opeshealthsystems/medifinia/pull/1** — `402004f2818b42a47558e0ed9e39656f803ff343` — open draft

- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47904956129/job/146927007704): in_progress

### Prior MEDIFINIA release batch

Both push and PR jobs at 3f8296b8 completed success. Logs show six migrations, :test and BUILD SUCCESSFUL; no individual XML retrieved.

- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47896288101/job/146899628062): success
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47896300839/job/146899676532): success

### New tests (pending)

- canonical reordered replay, changed command and actor rejection
- failed batch rolls back receipt and all items; retry
- concurrent identical batch IDs
- facility scope and historical replay after release
- forged batch receipt cannot create missing evidence

### Limitations

- Keyed reservation overload only; release batch has item-level replay only. Existing unkeyed overload unchanged. Exact prior item receipts may be adopted by more than one batch; no exclusive ownership.
- Aggregate database consistency and arbitrary SQL writes remain open; scoped runtime can insert forged receipts but replay rejects missing/mismatched item evidence.
- 32 item bound and canonical encoding provisional; no national benchmark.
- PR integration running; push workflow not returned; no local Gradle or PostgreSQL execution.
- Institutional authorization, full product workflows, settlement, controlled recovery, national load and DR remain open.
- Historical OHN credential findings require owner-led review and rotation where applicable; no secret log retrieved.
- Exact v3.14 master unavailable; v3.2 excerpts and existing register reused.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

### Next

- Verify V7 migration and new regression CI for 402004f2 without blindly rerunning.
- Add keyed release idempotency and design exclusive batch ownership if required.
- Advance aggregate commit-time consistency without weakening diagnostic tests; settlement and controlled recovery.
- Resolve remaining HealthCore compile and authorization failures.

No merge, production deployment, force update, credential rotation, private-source transfer, real financial transaction, terminology change or weakening of existing tests/scans.


---

## CMR-NHP-RUN-036 — 2026-12-07

MEDIFINIA persistent full-release batch idempotency, previous reservation receipt CI verification, upstream head and job recheck; Cameroon only.

Keyed releaseBatch overload, immutable operation-specific PostgreSQL V8 receipt, forced tenant/facility RLS, select/insert only, versioned canonical request and actor comparison. Receipt and full releases commit atomically; exact replay verifies immutable release and matching original reservation amount and actor, does not write. Existing overloads preserved. Reviewed four-file diff (177 additions, zero deletions), one commit ahead; non-force expected-head update succeeded; PR head confirmed after initial stale read.

Commit: [4e61502df356b1444564cff072d8a19f5d1a0aae](https://github.com/opeshealthsystems/medifinia/commit/4e61502df356b1444564cff072d8a19f5d1a0aae).

### Actual PR heads and jobs

- [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `ed5a025582862d4423d9a43749f1deae1ce3ea8e`; open draft
  - [Security migration secret assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815): success
  - [Full Maven build and unit tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204): failure
  - [Kotlin mobile build](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402): success
  - [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206): skipped
  - [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250): skipped
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187): success
  - [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008): success
  - [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519): success
  - [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532): success
  - [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545): success
  - [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559): success
  - [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607): success
  - [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658): success
  - [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674): success
  - [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675): success
  - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095): success

- [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; open draft
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

- [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`; open draft
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

- [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`; open draft
  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

- [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `4e61502df356b1444564cff072d8a19f5d1a0aae`; open draft
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47916036472/job/146966052038): in_progress
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47916048809/job/146966097200): in_progress

### Previous MEDIFINIA V7 CI

Both push and PR jobs at 402004f2 completed success; PR job log confirms seven migrations and successful Gradle check. Individual test XML not retrieved; push log not independently inspected.
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47904956129/job/146927007704): success
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47905411662/job/146928511453): success

### Changed files

- src/main/java/com/opeshealth/medifinia/EntitlementReservationService.java
- src/main/resources/db/migration/V8__entitlement_release_batch.sql
- src/test/java/com/opeshealth/medifinia/EntitlementReleaseBatchReceiptIntegrationTest.java
- docs/entitlement-reconciliation.md

### New regression cases (pending)

- reordered replay and actor/payload conflict
- failed batch rolls back receipt and all releases
- concurrent exact replays
- facility scope and separate operation namespaces
- forged receipt cannot create missing release evidence

### Limitations

- Keyed internal primitive only; unkeyed interface preserved and no exclusive batch ownership.
- Arbitrary scoped SQL writes may still create inconsistent evidence; aggregate commit-time consistency outstanding.
- 32 distinct grants and canonical UUID ordering reused; national performance not measured.
- No local Gradle/PostgreSQL execution; new tests pending.
- MEDISENTRIA repository visibility not rechecked; MEDIFINIA verified private.
- Institutional authority, full interfaces and workflows, settlement, controlled recovery, national load and DR remain outstanding.
- OHN historical credentials require owner-led review and rotation where applicable; no secret values retrieved.
- Exact v3.14 master not retrieved; recovered v3.2 and existing register reused.

### Next

- Verify V8 and release batch receipt CI without blind reruns.
- Advance aggregate commit-time financial enforcement with diagnostic regressions preserved.
- Design exclusive batch ownership if required; controlled recovery and authorized settlement.
- Resolve HealthCore compilation and authorization failures.
- Complete national product workflows and institutional approvals, national-scale testing and disaster recovery.

### HealthCore failure log

Consent default facility access; chart portability missing symbols and private facility fallback; federated HIE facility fallback; bulk export method and constructor mismatches; MPI default facility access; extended hospital workstation missing symbol. No changes made.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.


---

## CMR-NHP-RUN-037 — 2026-12-07

MEDIFINIA restricted runtime startup coverage for both persistent batch receipt tables; prior V8 CI verification and upstream heads/jobs recheck; Cameroon only.

### Implementation

Actual RuntimeDatabaseGuard listed five finance tables only, omitting V7 and V8 batch receipts. Guard now requires seven tables, applying existing forced RLS, ownership, SELECT/INSERT and forbidden privilege checks to both receipt tables. Reviewed actual three-file commit diff before non-force expected-head update; new PR head verified. No migrations or existing tests changed.

**Commit:** https://github.com/opeshealthsystems/medifinia/commit/2c09ac7451f1702fe801463802a68967e0df6990

**PR:** https://github.com/opeshealthsystems/medifinia/pull/1

### Changed files

- `src/main/java/com/opeshealth/medifinia/RuntimeDatabaseGuard.java`

- `src/test/java/com/opeshealth/medifinia/BatchReceiptRuntimeGuardIntegrationTest.java`

- `docs/database-scope.md`

### CI evidence

Both V8 push and PR jobs succeeded; actual PR log confirms eight migrations, :test and successful Gradle build. Push job metadata verified, push log and individual XML not retrieved.

#### https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44

Head: `ed5a025582862d4423d9a43749f1deae1ce3ea8e`

- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207

  - Security migration secret assurance guardrails: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815

  - Full Maven build and unit tests: failure — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204

  - Kotlin mobile build: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373

  - 22 module suites: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402

  - Multi-DB integration: skipped — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206

  - Hardened container: skipped — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250

  - Coverage summary: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187

- https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206

  - 22 module suites: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008

  - Isolated diagnostics: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519

  - Isolated pharmacy: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532

  - Isolated EMR: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545

  - Isolated HIE: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559

  - Isolated HIS: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607

  - Isolated pharma manufacturing: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658

  - Isolated life sciences: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674

  - Isolated EHR: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675

  - Coverage summary: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095

#### https://github.com/Opesware-Technologies/ohn/pull/217

Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123

  - postgres-proof: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901

- https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091

  - secret-scan: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199

  - enforce-java-backend: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652

  - npm-audit: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820

  - install-typecheck: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797

  - container-scan: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927

  - unit-tests: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267

#### https://github.com/Opesware-Technologies/ohn/pull/218

Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930

  - secret-scan: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660

  - npm-audit: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113

  - enforce-java-backend: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164

  - install-typecheck: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336

  - unit-tests: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395

  - container-scan: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157

#### https://github.com/opeshealthsystems/medisentria/pull/1

Head: `ca9cf51ab7ffc49126160662c17772d728341b39`

- https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643

  - postgres-integration: success — https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118

#### https://github.com/opeshealthsystems/medifinia/pull/1

Head: `2c09ac7451f1702fe801463802a68967e0df6990`

- https://github.com/opeshealthsystems/medifinia/actions/runs/47916036472

  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47916036472/job/146966052038

- https://github.com/opeshealthsystems/medifinia/actions/runs/47916048809

  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47916048809/job/146966097200

- https://github.com/opeshealthsystems/medifinia/actions/runs/47927714036

  - postgres-integration: in_progress — https://github.com/opeshealthsystems/medifinia/actions/runs/47927714036/job/147007430567

- https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637

  - postgres-integration: in_progress — https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792

### New regression tests

- Both receipt tables reject missing forced RLS (two scenarios)

- Both receipt tables reject missing INSERT privilege (two scenarios)

- Both receipt tables reject unexpected actor column UPDATE (two scenarios)

Both integration jobs in_progress; new guard tests not verified.

### Limitations

- Startup catalogue check only; no verification of RLS policy expressions, trigger definitions, or continuous drift monitoring.

- Negative tests temporarily change privileges or forced-RLS flags solely in isolated synthetic product_ci fixture and restore in finally; no production role changes.

- Aggregate commit-time consistency, exclusive batch ownership, controlled recovery and authorized settlement remain outstanding. Existing deliberate corruption regression tests must be preserved when designing database enforcement.

- No local Gradle/PostgreSQL execution; new tests pending.

- MEDISENTRIA visibility not independently rechecked; MEDIFINIA verified private.

- Institutional authority, full applications, national load and disaster recovery remain outstanding.

- OHN historical credentials require owner-led review and rotation where applicable; no secret values retrieved.

- Exact v3.14 master not retrieved; recovered v3.2 excerpts and existing register reused.

### HealthCore failure log

Consent default facility access; chart portability missing symbols and private facility fallback; federated HIE facility fallback; bulk export method and constructor mismatches; MPI default facility access; extended hospital workstation missing symbol. No changes made.

### Next

- Verify new seven-table runtime guard CI and six negative scenarios.

- Implement aggregate commit-time consistency while preserving diagnostic regression coverage.

- Advance controlled recovery, exclusive batch ownership if required, and authorized settlement.

- Resolve HealthCore compilation and authorization failures without altering shared terminology.

- Complete national workflows, approvals, scale testing and disaster recovery.

### Release gates — 0/8 passed

- REL-01 Architecture and source evidence: open

- REL-02 Clinical and public health governance: open

- REL-03 Finance and coverage governance: open

- REL-04 Privacy and legal: open

- REL-05 Security: open

- REL-06 Interoperability: open

- REL-07 Reliability: open

- REL-08 Implementation completeness: open

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.

## CMR-NHP-RUN-038 — 2026-12-07

HealthCore MPI duplicate scan and flag facility scope remediation; verification of MEDIFINIA seven-table runtime guard CI; Cameroon-only national SaaS.

### Findings

- implementation: Confirmed two private DEFAULT_FACILITY_ID references in IdentityMatchingService and unscoped duplicate scan, flag listing and retrieval. Reused existing active facility guard; explicitly reject cross-facility scans, validate complete returned pool before scoring, scope pending count and list, reject unscoped/foreign flag retrieval, thereby guard resolution before mutation. Remove both private default-facility references from audit calls. Reviewed two-file commit diff before expected-head non-force update. No terminology, workflow or existing test deletions.

- changed_files: healthcore-quickstart-host/src/main/java/com/opeshealth/healthcore/quickstart/service/IdentityMatchingService.java; healthcore-quickstart-host/src/test/java/com/opeshealth/healthcore/quickstart/service/IdentityMatchingServiceScopeRegressionTest.java

- previous_medifinia_ci: Push and PR integration success at 2c09ac7451f1702fe801463802a68967e0df6990; PR job log confirms eight migrations and Gradle test/build completion. XML not independently retrieved.

- upstream: OHN heads unchanged, PostgreSQL proof and Java enforcement pass, secret scan/npm audit/typecheck fail, unit/container skipped. Prior HealthCore Maven failed, 22-module suites and fixtures passed, multi-DB/container skipped. New head only security guardrail success observed so far.

- healthcore_failure_log: Two MPI private default facility references addressed in source; remaining consent, FHIR chart portability, bulk export, federated HIE, workstation specimen mismatches not addressed.

### Actual head and CI evidence

#### https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44
Head: `853d4f8d60ab5ca819095e85198b0772fe7dd11f`

- prior_ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207
  - Security migration secret assurance guardrails: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772321815
  - Full Maven build and unit tests: failure — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322204
  - Kotlin mobile build: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322373
  - 22 module suites: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146772322402
  - Multi-DB integration: skipped — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774047206
  - Hardened container: skipped — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774048250
  - Coverage summary: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313207/job/146774080187

- prior_ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206
  - 22 module suites: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146772322008
  - Isolated diagnostics: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695519
  - Isolated pharmacy: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695532
  - Isolated EMR: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695545
  - Isolated HIE: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695559
  - Isolated HIS: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695607
  - Isolated pharma manufacturing: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695658
  - Isolated life sciences: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695674
  - Isolated EHR: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146773695675
  - Coverage summary: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47860313206/job/146774396095

- ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605
  - 22-module suites: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046374718
  - Kotlin mobile build: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046375081
  - Full Maven build and unit tests: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046375136
  - Security migration secret assurance guardrails: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046375186

- ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612
  - Independent 22-module suites: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147046375897

#### https://github.com/Opesware-Technologies/ohn/pull/217
Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123
  - postgres-proof: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901

- ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091
  - secret-scan: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199
  - enforce-java-backend: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652
  - npm-audit: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820
  - install-typecheck: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797
  - container-scan: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927
  - unit-tests: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267

#### https://github.com/Opesware-Technologies/ohn/pull/218
Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930
  - secret-scan: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660
  - npm-audit: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113
  - enforce-java-backend: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164
  - install-typecheck: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336
  - unit-tests: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395
  - container-scan: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157

#### https://github.com/opeshealthsystems/medisentria/pull/1
Head: `ca9cf51ab7ffc49126160662c17772d728341b39`

- ci: https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643
  - postgres-integration: success — https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118

#### https://github.com/opeshealthsystems/medifinia/pull/1
Head: `2c09ac7451f1702fe801463802a68967e0df6990`

- prior_ci: https://github.com/opeshealthsystems/medifinia/actions/runs/47916036472
  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47916036472/job/146966052038

- prior_ci: https://github.com/opeshealthsystems/medifinia/actions/runs/47916048809
  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47916048809/job/146966097200

- ci: https://github.com/opeshealthsystems/medifinia/actions/runs/47927714036
  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47927714036/job/147007430567

- ci: https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637
  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792

### Regression tests
Four new JUnit methods added, execution not verified. Full reactor and other jobs running; guardrail succeeded.
- Reject absent/missing/foreign scope and cross-facility scan before repository call
- Reject mixed-facility pool before flagging
- Require matching facility for listing; verify scoped scan search and empty count
- Generate synthetic duplicate in A; deny foreign retrieval/resolution and ensure pending count in B excludes A; original status unchanged and no patient mutation

### Limitations
- Cross-facility scan explicitly disabled until separately authorised federation exists. Existing same-facility merge/deactivation semantics, caller-supplied steward attribution, in-memory flag storage, pair keys, scan page cap, HTTP/RBAC and cryptographic facility binding require further verification/remediation.
- No local Maven execution; new regression tests not yet verified, and unrelated compile failures may block them.
- HealthCore is public; no private source was copied into it. Both product repositories confirmed private.
- MEDIFINIA aggregate commit-time enforcement, exclusive batch ownership, controlled recovery and settlement remain outstanding; no production financial changes.
- Exact v3.14 master unavailable; v3.2 excerpts and prior register reused.
- Historical OHN potential live credentials require owner-led review/rotation; no secret values fetched.
- Institutional authorization, full applications, national load and disaster recovery remain outstanding.

### Next
- Verify new MPI CI and regression execution; preserve failure and skip classifications.
- Implement aggregate database consistency while preserving diagnostic corruption test coverage.
- Remediate remaining HealthCore compilation and authorization failures without touching terminology.
- Advance authorized settlement, controlled recovery and complete national workflows, scale, DR, approvals.

### Release gates — 0/8 passed
- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.


---

# Run 039 — 2026-12-08

HealthCore chart portability observation evidence correction; recheck required upstream and product PR CI; Cameroon-only national SaaS.

## Baseline
Recovered actual v3.2 master excerpts (OPES-CMR-NATIONAL-SAAS-001): verified authority, source/version contracts, no fabricated eligibility or identity, synthetic testing, scoped access. Exact v3.14 not independently retrieved.

## Findings
- **implementation**: Actual prior Maven log identified four invalid getCodeValue() references in chart portability. Canonical ObservationEntity exposes getCode(). Chart mapper now preserves stored code, optional system/display/text, and recorded status; absent system remains absent, missing code/status rejected. Removed fabricated LOINC/heart-rate and FINAL fallbacks. Package-private mapper permits focused tests. Existing shared terminology module untouched.
- **prior_healthcore**: Prior MPI head completed both workflows; full reactor failed at quickstart-host compile; MPI private-default-facility errors no longer listed. Independent module suites, eight fixtures, mobile, coverage and guardrails succeeded; multi-DB and container skipped. MPI regression execution not verified.
- **other_verified**: OHN 217 persistence proof and Java enforcement succeeded; both OHN branches secret scan, npm audit, install-typecheck failed, downstream unit/container skipped. Product PR integration jobs successful on unchanged heads.
- **remaining_compilation**: Consent private facility references, chart encounter getter/type and audit default facility errors, federated HIE default facility, bulk export PatientService and encounter APIs, workstation specimen setter. New patch addresses only chart observation getter failures, not remaining errors.
- **other_safety**: Existing chart service still has synthetic patient fallback, missing-consent fail-open, unscoped repository reads, encounter status synthesis and encounter export consent bypass; other ObservationService mapper also defaults code system/status; federated HIE has simulated trust/matches/documents and existing smoke test asserts synthetic success. These findings are unresolved and not release evidence.

## Exact GitHub evidence

### https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44
Head: `188fa1bf43fb7ba5016a121e386baa2bbe75bd7b`
Previous head: `853d4f8d60ab5ca819095e85198b0772fe7dd11f`
Reviewed actual two-file commit diff (88 insertions, 7 deletions); compared ahead by one, behind by zero. Non-force expected-head update succeeded. Both ref and PR head subsequently verified; public repository, no private source copied.
- ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989
  - Kotlin mobile: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081887794
  - Full Maven build and unit tests: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081888122
  - 22-module suites: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081888219
  - Security migration secret assurance guardrails: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081888351
- ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860
  - Independent 22-module suites: in_progress — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147081887797
- prior_ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605
  - 22-module suites: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046374718
  - Kotlin mobile: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046375081
  - Full Maven build and unit tests: failure — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046375136
  - Security migration secret assurance guardrails: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147046375186
  - Coverage summary: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147047616933
  - Multi-DB integration: skipped — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147048049132
  - Hardened container: skipped — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767605/job/147048049186
- prior_ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612
  - Independent 22-module suites: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147046375897
  - Isolated HIE: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558727
  - Isolated life sciences: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558730
  - Isolated diagnostics: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558749
  - Isolated EMR: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558752
  - Isolated pharma manufacturing: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558795
  - Isolated pharmacy: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558803
  - Isolated EHR: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558824
  - Isolated HIS: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147047558869
  - Coverage summary: success — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47938767612/job/147048115457

### https://github.com/Opesware-Technologies/ohn/pull/217
Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
Actual initial PR heads and returned PR job metadata rechecked in run 038; HealthCore Maven compilation error lines inspected, no OHN secret scan logs retrieved.
- ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123
  - postgres-proof: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901
- ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091
  - secret-scan: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199
  - enforce-java-backend: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652
  - npm-audit: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820
  - install-typecheck: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797
  - container-scan: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927
  - unit-tests: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267

### https://github.com/Opesware-Technologies/ohn/pull/218
Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`
Actual initial PR heads and returned PR job metadata rechecked in run 038; HealthCore Maven compilation error lines inspected, no OHN secret scan logs retrieved.
- ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930
  - secret-scan: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660
  - npm-audit: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113
  - enforce-java-backend: success — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164
  - install-typecheck: failure — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336
  - unit-tests: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395
  - container-scan: skipped — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157

### https://github.com/opeshealthsystems/medisentria/pull/1
Head: `ca9cf51ab7ffc49126160662c17772d728341b39`
- ci: https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643
  - postgres-integration: success — https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118

### https://github.com/opeshealthsystems/medifinia/pull/1
Head: `2c09ac7451f1702fe801463802a68967e0df6990`
- ci: https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637
  - postgres-integration: success — https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792

## Tests
Four new JUnit regression methods authored, no execution verified; full Maven job running; guardrail passed. No local Maven execution.
- Preserve source system, code, display, text and corrected status
- Do not invent LOINC system or display when absent
- Reject null and blank code
- Reject null status

## Limitations
- Only the chart observation projection is modified; no complete FHIR conformance, facility authorization, consent enforcement or result value fidelity demonstrated. Missing system remains unspecified, not a validated clinical terminology mapping. Invalid nonblank status case not separately tested.
- Prior MPI regression methods could not be verified because full host compilation failed. New tests may also be blocked by remaining host errors.
- HealthCore verified public; only existing public HealthCore source and synthetic tests used. Product visibility not rechecked this run.
- Existing synthetic federation behavior and its smoke-test expectations need explicit separate remediation; no tests weakened.
- MEDIFINIA aggregate commit-time consistency, exclusive batch ownership, recovery and authorized settlement pending.
- Exact v3.14 master not independently retrieved; v3.2 and previous register reused.
- Historical OHN potential live credentials require owner-led review and rotation; no secret values retrieved.
- Complete national applications, institutional authorization, national-scale testing and disaster recovery pending.

## Next
- Verify new CI and distinguish independent module results from quickstart-host regression execution.
- Repair remaining chart facility scope, consent fail-closed and encounter mapping; separately eliminate synthetic federation from live paths.
- Implement MEDIFINIA aggregate commit-time consistency preserving diagnostic tests.
- Advance authorized settlement and product-wide workflows; keep all gates open.

## Release gates — 0/8 passed
- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.


---

# CMR-NHP-RUN-040 — 8 December 2026

## Scope and baseline
HealthCore chart portability facility-scoped reads and fail-closed patient identity and consent dependency; verify upstream and product PR CI. Cameroon-only national SaaS.

Retrieved v3.2 master excerpts: source clinical authority, no implicit federation, scoped disclosure and evidence lineage. Reused v3.39 cumulative register. Exact v3.14 not independently retrieved.

## Implementation and findings

**Implementation:** Both chart export entry points require active FacilityContext. Root patient uses existing facility-qualified PatientSearchCriteria and exact returned FHIR patient ID; unavailable dependency, empty or ambiguous results and unexpected identity no longer synthesize active patient. Patient chart rejects absent consent service and removes unconditional staged resource export. Patient encounter and observation queries use existing facility+patient repository methods and defensive row filtering. Encounter lookup rejects foreign facility; observation selection requires matching facility, encounter AND patient. Patient audit uses active facility instead of inaccessible default constant. Removed invalid encounter generic type. No shared terminology changes.

**Prior Healthcore:** Full Maven reactor failed at quickstart-host compilation on 188fa1bf; earlier observation accessor errors absent from new failure log; 22-module suites, eight isolated fixtures, mobile, guardrails and coverage succeeded. Prior chart observation regressions not independently executed; multi-DB and hardened container skipped.

**Other Verified:** OHN 217 PostgreSQL proof and Java backend enforcement passed; historical secret scan, npm audit and install-typecheck failed on both OHN PRs; unit and container jobs skipped. Both product PR integration jobs passed on unchanged heads.

**Remaining Compilation:** Consent private facility references, chart chief complaint getter, federated HIE default facility, bulk export stale patient/practitioner APIs, hospital workstation specimen setter. Two chart errors addressed in new source but compilation not yet verified.

Commit: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/5f91edefecede88ef8d251b06d4c85f7a3455a32

## Actual PR heads and CI evidence

### https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44
Head: `5f91edefecede88ef8d251b06d4c85f7a3455a32`; Read actual Maven failure log and relevant source at expected head; inspected actual two-file diff before non-force expected-head update. Update succeeded; PR head subsequently verified. No private source copied.


prior_ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989

- Kotlin mobile: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081887794
- Full Maven build and unit tests: **failure** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081888122
- 22-module suites: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081888219
- Security migration secret assurance guardrails: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147081888351
- Coverage summary: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147083106613
- Hardened container: **skipped** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147083984459
- Multi-DB integration: **skipped** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022989/job/147083985599

prior_ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860

- Independent module suites: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147081887797
- Isolated pharma manufacturing: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082899915
- Isolated pharmacy: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082899961
- Isolated diagnostics: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082899966
- Isolated EMR: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082899970
- Isolated HIE: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082899988
- Isolated HIS: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082899998
- Isolated EHR: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082900008
- Isolated life sciences: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147082900048
- Coverage summary: **success** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47949022860/job/147083501719

ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285

- Security guardrails: **in_progress** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114996573
- Full Maven build and unit tests: **in_progress** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114996943
- Kotlin mobile: **in_progress** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114996959
- 22-module suites: **in_progress** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114997028

ci: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673

- Independent module suites: **in_progress** — https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147114997320
### https://github.com/Opesware-Technologies/ohn/pull/217
Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; Actual PR head and returned workflow job metadata rechecked on this run; no secret scan logs retrieved.


ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123

- postgres-proof: **success** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901

ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091

- secret-scan: **failure** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199
- enforce-java-backend: **success** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652
- npm-audit: **failure** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820
- install-typecheck: **failure** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797
- container-scan: **skipped** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927
- unit-tests: **skipped** — https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267
### https://github.com/Opesware-Technologies/ohn/pull/218
Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`; Actual PR head and returned workflow job metadata rechecked on this run; no secret scan logs retrieved.


ci: https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930

- secret-scan: **failure** — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660
- npm-audit: **failure** — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113
- enforce-java-backend: **success** — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164
- install-typecheck: **failure** — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336
- unit-tests: **skipped** — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395
- container-scan: **skipped** — https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157
### https://github.com/opeshealthsystems/medisentria/pull/1
Head: `ca9cf51ab7ffc49126160662c17772d728341b39`; Current draft PR head and PR integration job rechecked; repository visibility not independently rechecked.


ci: https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643

- postgres-integration: **success** — https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118
### https://github.com/opeshealthsystems/medifinia/pull/1
Head: `2c09ac7451f1702fe801463802a68967e0df6990`; Current draft PR head and PR integration job rechecked; repository visibility not independently rechecked.


ci: https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637

- postgres-integration: **success** — https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792

## Regression tests
Six new synthetic JUnit negative/scoping tests authored; actual execution pending. New CI jobs observed in progress; no local Maven execution.
- Missing facility rejects both exports before data access
- Missing consent dependency rejects patient export
- Absent patient not fabricated; facility and patient search criteria captured
- Unexpected returned patient identity rejected
- Patient store failure propagated, no synthetic fallback
- Foreign encounter denied before patient or observation access

## Limitations
- Encounter export still lacks consent segmentation and verified break-the-glass handling; not safe for institutional deployment. Patient consent semantics, actor binding, facility context cryptographic provenance and consent listing scope remain to be verified.
- Patient resolver trusts the existing scoped search implementation; database-level scope, merged identity behavior and positive end-to-end export cases need integration verification. Encounter lookup is by ID with defensive facility filter rather than scoped SQL.
- No local Maven execution; new regressions pending, old chart evidence regressions blocked by host compilation. Existing chief complaint getter and encounter status fidelity remain unresolved.
- Product repository visibility not rechecked this run. No private source copied into HealthCore.
- MEDIFINIA aggregate commit-time consistency, exclusive batch ownership, controlled recovery and settlement pending.
- Exact v3.14 master not independently retrieved; v3.2 excerpts and cumulative register reused.
- Potential live historical OHN credentials require owner-led review and rotation; no secret values retrieved.
- Full applications, national-scale load, DR and institutional authorization pending.

## Release gates — 0/8 closed
- REL-01: Architecture and source evidence — open. Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02: Clinical and public health governance — open. Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03: Finance and coverage governance — open. Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04: Privacy and legal — open. Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05: Security — open. Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06: Interoperability — open. Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07: Reliability — open. Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08: Implementation completeness — open. All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

## Next
- Verify new CI and actual quickstart-host regression execution.
- Repair remaining chart chief complaint/encounter evidence mapping and consent segmentation, including break-the-glass validation.
- Implement MEDIFINIA aggregate commit-time consistency preserving diagnostic tests.
- Advance controlled recovery, settlement and full application workflows; keep all gates open.

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.


---

## CMR-NHP-RUN-041 — 2026-12-08

**Scope:** HealthCore consent wrapper facility isolation and compilation remediation; verify upstream and product CI. Cameroon-only national SaaS.

**Baseline:** Retrieved existing v3.2 master excerpts for minimum approved clinical fields, source evidence and no PHI outside authorised scope; reused v3.40 register. Exact v3.14 not independently retrieved. Prior register SHA-256: `2e3c81cec9889c91bab45c2963e72ce50d6ae6f247064862d95ff4c80c479a01`.

**Implementation:** Removed seven inaccessible default facility references in ConsentService. Requires active facility scope, rejects explicit mismatches, keys AI consent cache by facility and patient, scopes wrapper directive list/get and emergency audit flag list/get; uses active facility for audit attribution. No shared terminology modifications.

Commit: [f72530ef15edc8c38a499e3600ef86628ee3117b](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/f72530ef15edc8c38a499e3600ef86628ee3117b). Draft [PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44). Read current Maven compile failure and exact source, including enforcement and wrapper. Created two-file tree, reviewed actual commit diff, rechecked draft PR expected head, non-force update succeeded; branch and PR head subsequently verified. HealthCore visibility public; no private source copied.

### Verification

Actual JDK 25 Maven failure log on 5f91edef reported 21 compile errors in quickstart host including seven ConsentService references to inaccessible constant; all 22-module suites, eight isolated fixtures, mobile, guardrails and coverage passed; multi-DB and container skipped. Prior chart tests not executed in failed host build. OHN #217 persistence proof and backend enforcement passed; #217 and #218 secret scan, audit and typecheck failed; unit/container skipped. Both product draft PR integration jobs passed on unchanged heads.


**https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44** — `f72530ef15edc8c38a499e3600ef86628ee3117b`

- prior_ci https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114996573): success
  - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114996943): failure
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114996959): success
  - [22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147114997028): success
  - [Coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147116187012): success
  - [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147116902529): skipped
  - [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648285/job/147116902832): skipped
- prior_ci https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673
  - [Independent suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147114997320): success
  - [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000621): success
  - [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000637): success
  - [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000645): success
  - [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000671): success
  - [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000691): success
  - [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000693): success
  - [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000721): success
  - [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116000806): success
  - [Coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47958648673/job/147116444265): success
- ci https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142366227): success
  - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142366128): in_progress
  - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142366160): success
  - [22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142365884): in_progress
- ci https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430
  - [Independent suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147142365504): in_progress

**https://github.com/Opesware-Technologies/ohn/pull/217** — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

- ci https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123
  - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- ci https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

**https://github.com/Opesware-Technologies/ohn/pull/218** — `20cfbeff78d8a9857641acaa3ea63af374f80d16`

- ci https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930
  - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
  - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
  - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
  - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
  - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
  - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

**https://github.com/opeshealthsystems/medisentria/pull/1** — `ca9cf51ab7ffc49126160662c17772d728341b39`

- ci https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643
  - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

**https://github.com/opeshealthsystems/medifinia/pull/1** — `2c09ac7451f1702fe801463802a68967e0df6990`

- ci https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637
  - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success

### New regression tests

Four synthetic JUnit tests added; actual new test execution pending, no local Maven execution. Security guardrails and Kotlin passed; full Maven and module suites running.

- Missing/mismatched facility cannot be supplied by caller for AI consent write, revoke or toggle
- Same patient in two facilities has distinct consent and revocation states
- Wrapper cache does not disclose or revoke foreign consent
- Unscoped AI reads and emergency audit flag reads/listings fail closed

### Remaining blockers and limitations

FHIR chart chief complaint accessor, FHIR bulk export PatientRecord/search/practitioner contract, federated HIE default facility reference, lab specimen setter remain based on previous log; new full reactor result pending.

- Facility context provenance, patient/actor authorization and endpoint-level enforcement remain unverified. In-memory caches are not durable or concurrency-safe for compound operations; no national cross-facility consent semantics established.
- Existing unscoped caller fixtures may need legitimate facility context; no existing tests changed. New tests not yet executed. Cross-facility emergency flag behavior not directly exercised in new tests.
- Encounter export consent segmentation and mapping, AI policy semantics and token handling remain open. Potential emergency token logging in existing source requires separate review; no token values exposed.
- No local Maven execution. Product repository visibility not rechecked. HealthCore public; no private source copied.
- Exact v3.14 master not independently retrieved.
- OHN historical credential findings require owner-led review/rotation if live.
- MEDIFINIA aggregate consistency, exclusive batch ownership, controlled recovery, settlement, complete applications, scale, DR and institutional authorization pending.

### Release gates

All eight remain open. Component-level verification is not national product acceptance.

- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

### Next

- Verify new reactor and actual host test results.
- Remediate remaining chart and bulk export compilation, encounter consent and federation gaps.
- Implement MEDIFINIA aggregate commit-time consistency preserving diagnostic tests, then recovery and settlement.
- Complete applications and independently validate all eight gates.

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.


---

# CMR-NHP-RUN-042 — 2026-12-08

HealthCore chart encounter evidence mapping and consent segmentation; verify upstream and product CI. Cameroon-only national SaaS.

## Baseline

Recovered existing v3.2 master excerpts via file search; exact v3.14 not independently retrieved. Reused v3.41 register.
Prior JSON SHA-256: `713a9b47578d6ba88139fa8d7481bbccadca23f4e590e54ddddd3f301345a299`

## Findings and persistent increment

- Prior full Maven reactor failed at quickstart-host compilation with 14 distinct diagnostics; the seven prior ConsentService default-facility errors are no longer present. New consent regression tests not executed as host failed compilation.
- Three of the 14 diagnostics were nonexistent EncounterEntity.getChiefComplaint() references; actual EmrEntities shows chief complaint belongs to TriageAssessmentEntity. Encounter carries primaryIcd10, recorded status, class, start and end.
- Both export paths now use shared source-backed encounter mapper; missing class/status and unknown status rejected. Source period preserved; no default FINISHED or AMB.
- Encounter-specific exports now require consent provider and nonblank actor, verify facility and returned encounter identity, stage scoped patient/encounter/observations, evaluate consent, reject if root patient or encounter not permitted, include only permitted resources and use evaluated break-the-glass result and labels.
- Actual commit diff reviewed, 220 additions/27 deletions, two files only; compare one commit ahead/zero behind; expected-head non-force ref update succeeded; PR head subsequently verified.

## GitHub evidence

### [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)

Head: `4d3b031267d027087b13dfcf500b9c40cfc15e41`; open draft.

Previous head: `f72530ef15edc8c38a499e3600ef86628ee3117b`; [commit](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/4d3b031267d027087b13dfcf500b9c40cfc15e41).

prior_ci: [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592)

| Job | Status |
|---|---|
| [22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142365884) | success |
| [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142366128) | failure |
| [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142366160) | success |
| [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147142366227) | success |
| [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147143081220) | success |
| [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147143533954) | skipped |
| [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745592/job/147143533967) | skipped |

prior_ci: [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430)

| Job | Status |
|---|---|
| [Independent 22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147142365504) | success |
| [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348184) | success |
| [Isolated life-sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348210) | success |
| [Isolated hie](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348230) | success |
| [Isolated ehr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348254) | success |
| [Isolated his](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348258) | success |
| [Isolated emr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348293) | success |
| [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348354) | success |
| [Isolated pharma-manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143348408) | success |
| [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47966745430/job/147143737853) | success |

ci: [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142)

| Job | Status |
|---|---|
| [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849503) | in_progress |
| [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849817) | queued |
| [22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849865) | in_progress |
| [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849904) | in_progress |

ci: [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233)

| Job | Status |
|---|---|
| [Independent 22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147167849734) | in_progress |

### [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217)

Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; open draft.

ci: [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)

| Job | Status |
|---|---|
| [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) | success |

ci: [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)

| Job | Status |
|---|---|
| [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) | failure |
| [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) | success |
| [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) | failure |
| [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) | failure |
| [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) | skipped |
| [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) | skipped |

### [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218)

Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`; open draft.

ci: [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)

| Job | Status |
|---|---|
| [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) | failure |
| [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) | failure |
| [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) | success |
| [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) | failure |
| [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) | skipped |
| [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) | skipped |

### [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1)

Head: `ca9cf51ab7ffc49126160662c17772d728341b39`; open draft.

ci: [Run](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643)

| Job | Status |
|---|---|
| [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) | success |

### [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1)

Head: `2c09ac7451f1702fe801463802a68967e0df6990`; open draft.

ci: [Run](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637)

| Job | Status |
|---|---|
| [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792) | success |

## New regression tests (pending)

- Preserves in-progress and entered-in-error status, EMER class and start period; no invented end
- Rejects absent class and unrecognized status
- Missing consent provider denies encounter export before repository access
- Synthetic sensitive B20 encounter denied when consent result excludes it
- Presented synthetic invalid token not reported as applied when evaluator says false

## Limitations and decisions

- No local Maven execution; five new regression tests pending. Three targeted errors not yet verified resolved in fresh compiler run. Remaining previous errors: FHIR bulk export API (9), federated HIE private facility constant (1), lab specimen setter (1).
- Sensitivity classification is existing limited text/code heuristic; primary diagnosis alone is incomplete and triage evidence not mapped. No new terminology definitions or shared terminology engine changes. Full DS4P conformance, observation-redaction regression, actual actor authorization and cryptographic facility binding not established.
- Encounter class system mapping follows existing contract; unknown class codes are not independently validated. Status alias mapping follows current EncounterService plus explicit common aliases; not national clinical approval. Root denial instead of partial chart without root is a chosen conservative behavior.
- Consent still uses in-memory storage; potential token logging and durable concurrent consent handling remain open. No OHN secret values retrieved or disclosed; owner review/rotation where applicable.
- Recovered v3.2 master excerpt reused (minimum approved encounter evidence/source revisions); exact v3.14 not independently retrieved.
- Both products remain private; HealthCore public. No private source transferred. Product tests are component-level only. MEDIFINIA aggregate enforcement, exclusive batch ownership, controlled recovery, settlement, full apps, national load, DR, and institutional approvals outstanding.

## Release gates

- REL-01 Architecture and source evidence: **OPEN** — Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02 Clinical and public health governance: **OPEN** — Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03 Finance and coverage governance: **OPEN** — Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04 Privacy and legal: **OPEN** — Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05 Security: **OPEN** — Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06 Interoperability: **OPEN** — Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07 Reliability: **OPEN** — Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08 Implementation completeness: **OPEN** — All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

## Next

- Verify current HealthCore run and actual new tests; preserve skipped/failure classifications.
- Resolve FHIR bulk data export contract and tenant safety, federation and lab specimen blockers, without weakening tests.
- Advance authoritative clinical consent classification and scope binding; coordinate terminology with IDE programme.
- Implement MEDIFINIA aggregate commit-time consistency and controlled recovery/settlement; complete application, load and DR acceptance.

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, or weakening tests/security scans.


# CMR-NHP-RUN-043 — 2026-12-08

HealthCore bulk export compatibility and facility/actor isolation; Cameroon-only MEDISENTRIA/MEDIFINIA upstream and product CI verification.

Parent register SHA-256: `11c87608d7d0a9781893e22086dbd9bff59414cafd5203edd7a6bf6be4395da3`
Recovered existing v3.2 master excerpts (minimum approved payloads and no PHI outside authorised scope); exact v3.14 not independently retrieved. v3.42 register reused.

## Actual repository heads and CI evidence

### [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)
Head: `3f470daffb9f29d3db83be89617eb482f6b5a715`

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142

| Job | Status | Evidence |
|---|---|---|
| Kotlin mobile | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849503) |
| Full Maven reactor | failure | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849817) |
| 22 module suites | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849865) |
| Security guardrails | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147167849904) |
| Coverage summary | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147168850464) |
| Hardened container | skipped | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147169171778) |
| Multi-DB integration | skipped | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319142/job/147169172436) |

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233

| Job | Status | Evidence |
|---|---|---|
| 22 module suites | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147167849734) |
| life-sciences fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873710) |
| pharma-manufacturing fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873718) |
| diagnostics fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873748) |
| hie fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873752) |
| ehr fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873792) |
| his fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873793) |
| emr fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873809) |
| pharmacy fixture | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147168873821) |
| Coverage summary | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47974319233/job/147169292523) |

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910

| Job | Status | Evidence |
|---|---|---|
| Security guardrails | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140496) |
| Kotlin mobile | success | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140831) |
| 22 module suites | in_progress | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140877) |
| Full Maven reactor | in_progress | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140940) |

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958

| Job | Status | Evidence |
|---|---|---|
| Independent 22 module suites | in_progress | [Job](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147197141134) |

### [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217)
Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

Run: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123

| Job | Status | Evidence |
|---|---|---|
| postgres-proof | success | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) |

Run: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091

| Job | Status | Evidence |
|---|---|---|
| secret-scan | failure | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) |
| enforce-java-backend | success | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) |
| npm-audit | failure | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) |
| install-typecheck | failure | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) |
| container-scan | skipped | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) |
| unit-tests | skipped | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) |

### [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218)
Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`

Run: https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930

| Job | Status | Evidence |
|---|---|---|
| secret-scan | failure | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) |
| npm-audit | failure | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) |
| enforce-java-backend | success | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) |
| install-typecheck | failure | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) |
| unit-tests | skipped | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) |
| container-scan | skipped | [Job](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) |

### [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1)
Head: `ca9cf51ab7ffc49126160662c17772d728341b39`

Run: https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643

| Job | Status | Evidence |
|---|---|---|
| postgres-integration | success | [Job](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) |

### [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1)
Head: `2c09ac7451f1702fe801463802a68967e0df6990`

Run: https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637

| Job | Status | Evidence |
|---|---|---|
| postgres-integration | success | [Job](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792) |

## Reviewed implementation
Commit: [3f470daffb9f29d3db83be89617eb482f6b5a715](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/3f470daffb9f29d3db83be89617eb482f6b5a715)
ahead 1, behind 0; actual diff reviewed; expected-head non-force update successful; PR head re-read and confirmed

- `healthcore-quickstart-host/src/main/java/com/opeshealth/healthcore/quickstart/service/FhirBulkDataExportService.java` (+107/-36)
- `healthcore-quickstart-host/src/test/java/com/opeshealth/healthcore/quickstart/service/BulkExportScopeRegressionTest.java` (+129/-0)

## Findings

- Prior Maven quickstart-host compilation failure contains 11 distinct diagnostics (9 bulk export, 1 federated HIE private constant, 1 laboratory specimen setter); previous three encounter chart errors absent. Prior chart/consent/MPI tests still not verified because compilation blocked.
- Bulk export used nonexistent PatientRecord/findRecordById/toFhirPatient and EncounterEntity.getPractitionerId; corrected against actual PatientService.searchFhirBundle, 13-argument criteria and string attendingId contract. Nine diagnostics targeted, not yet verified removed.
- Service now requires active FacilityContext and authenticated non-anonymous principal; request actor and facility are assertions, not grants. Manifest, downloads, bundle and deletion check cached job owner and facility; expiry enforced on access.
- Rejects foreign encounter/observation pages and unexpected patient/practitioner identity; canonical UUID/Practitioner UUID attribution; no unreferenced practitioner sweep. Fails closed rather than silently truncating first-page results.
- Products verified private, both current draft heads and PostgreSQL integration jobs successful. OHN heads unchanged; persistence and backend enforcement success do not override failed CI.

## Limitations and decisions

- Consent evaluation/revocation on bulk export initiation and cached reads is not implemented; existing role/permission policy, cryptographic facility binding and stable issuer-qualified actor identifiers require verification. Do not enable for national operational exchange.
- The retained first-page limit of 100 for encounters, observations and implicit facility patient listing now rejects incomplete results; bounded safety choice, not national-scale pagination. Job cache is in-memory with lazy expiry; no background purge, durable encrypted storage or load proof. Request explicit cohort bounds, stable snapshot and _since fidelity remain unverified.
- Existing quickstart host test source contains legacy EncounterEntity setters (setPractitionerId, setEncounterType, setChiefComplaint), and existing bulk smoke test does not explicitly establish FacilityContext within its own method. These are source findings, not executed test failures; do not weaken test expectations.
- Practitioner-attributed export still includes observations across selected patient cohort under pre-existing behavior; patient/practitioner scope is not a consent or minimum-necessary proof. Expiry not covered by the five new tests.
- Exact v3.14 master not retrieved; existing v3.2 evidence reused. No local Maven execution. Historical OHN credential findings require owner-led review and rotation if applicable; no secret values retrieved or disclosed.
- No shared terminology code modified. MEDIFINIA aggregate consistency, exclusive batch ownership, controlled recovery and settlement, complete products, national load, DR and institutional approvals remain outstanding.

## Next steps

- Verify new Maven log and five regression tests; distinguish host test-compile blockers from runtime failures.
- Address federated HIE unsafe default audit and simulated exchange, lab specimen contract and legacy host test fixture incompatibilities without weakening assertions.
- Add explicit bulk consent authorization/revocation, durable bounded export and pagination evidence; coordinate shared terminology with IDE.
- Advance MEDIFINIA aggregate commit-time consistency and controlled recovery/settlement; complete product, load, DR and institutional acceptance.

## Regression tests
Five new synthetic JUnit tests pending. No local Maven execution. Security guardrails and mobile job passed at new head, not evidence of host test execution.

- Missing facility/authentication and mismatched actor/facility rejected before repository access
- Owner and facility scoped manifest, download, bundle and deletion; legitimate owner retains access
- Reject mismatched returned patient identity
- Reject incomplete encounter page
- Canonical UUID and Practitioner/UUID attending references; reject other resource reference

## Release gates

- REL-01 Architecture and source evidence: open
- REL-02 Clinical and public health governance: open
- REL-03 Finance and coverage governance: open
- REL-04 Privacy and legal: open
- REL-05 Security: open
- REL-06 Interoperability: open
- REL-07 Reliability: open
- REL-08 Implementation completeness: open

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, test/scan weakening or deletion of frozen archive.


---

# Engineering increment CMR-NHP-RUN-044 — v3.44 (2026-12-08)
Commit: [a51e06dab01a67017dedd1a8e6863106fb48f376](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/a51e06dab01a67017dedd1a8e6863106fb48f376); [draft PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44). Parent: `3f470daffb9f29d3db83be89617eb482f6b5a715`. Reviewed compare: ahead 1, behind 0; expected-head non-force update and resulting PR head verified. Prior JSON SHA-256: `e93f299111b04fb7aa4b7f678f611cd4483cf05d948b08a3940d3b49c2fbf2ee`.
## Findings
- v3.43 actual Maven failure log confirms two production-source diagnostics remain (down from eleven): FederatedHieExchangeService.java:[401,35] private DEFAULT_FACILITY_ID; ExtendedHospitalWorkstationController.java:[321,21] missing setLoincPanelCode. All nine bulk export diagnostics are absent; new host tests were not reached. Independent suites and eight fixtures passed; multi-DB/container skipped.
- LabSpecimenEntity has labOrderId but no LOINC panel property; the template also referenced the nonexistent property. Controller now requires an existing eligible laboratory order linked to the same facility and patient, verifies order identity, domain, status, recorded code and coding system, and persists the actual labOrderId through existing accession service. No new terminology mappings or schema changes.
- Lab page and POST no longer fall back to the demo or first facility. Form selects recorded order instead of free-text panel; old unlinked specimens remain explicitly unlinked. Generated barcode now uses full UUID; input length bounded to existing schema limits.
- Reviewed actual three-file diff and GitHub compare: one ahead, zero behind. Expected-head non-force update succeeded; initially stale PR metadata subsequently returned the exact new SHA. New security and mobile jobs passed; host test execution remains pending.
- Both product PR heads and PostgreSQL integration jobs rechecked; unchanged and successful. OHN #217/#218 head and all returned PR jobs rechecked, unchanged. No secret values fetched.

## New CI and prior CI

### New revision
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219340841): success
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219341071): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219341108): in_progress
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219341150): in_progress
- [Independent 22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147219340694): in_progress

### Prior revision
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140496): success
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140831): success
- [22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140877): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147197140940): failure
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147198246294): success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147198512625): skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173910/job/147198513049): skipped
- [Independent 22 module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147197141134): success
- [pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138552): success
- [ehr fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138564): success
- [diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138577): success
- [hie fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138586): success
- [pharma-manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138610): success
- [life-sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138612): success
- [his fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138640): success
- [emr fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198138664): success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47983173958/job/147198561354): success

### OHN #217
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

### OHN #218
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### MEDISENTRIA
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

### MEDIFINIA
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success

## Regression tests — pending
- Retains existing order link, facility, patient, specimen type and barcode
- Rejects foreign facility, patient and order identity
- Rejects cancelled, non-laboratory and uncoded orders
- Missing facility cannot fall back to demo facility or write

## Limitations and decisions
- This is a quickstart UI/controller guard, not full LIS service or database enforcement. The existing accession service saves the entity directly; concurrent order cancellation, duplicate accession/barcode uniqueness, foreign-key enforcement, active-patient status, authenticated actor/role and cryptographic facility binding remain unverified. No national release proof.
- UI API intentionally changes the submitted parameter from loincPanelCode to required labOrderId; legacy clients must be updated. Allowed statuses limited to ORDERED and ACKNOWLEDGED; repeat or multi-specimen workflows require policy and integration validation. The order dropdown and patient-order lookup are not paginated; facility-level specimen listing still uses findAll followed by filter. No browser/template or PostgreSQL test performed for new change.
- Federated HIE still contains simulated trust anchors, patient matches and documents and a private default facility compilation error. No operational federation approval. Previous MPI, chart, consent and bulk export host regressions remain unverified; further test-compile diagnostics may surface.
- No local Maven (not installed; runtime JDK 21 rather than CI JDK 25). New four JUnit tests pending. Product and HealthCore visibility not independently rechecked this increment; previous visibility evidence retained as historical. Exact v3.14 master not recovered; v3.2 deployment profiles/authority registry reused and prior register preserved.
- OHN historical credential findings require owner-led review and rotation if applicable. MEDIFINIA aggregate commit-time consistency, exclusive batch ownership, controlled recovery and settlement, full applications, scale testing, DR and institutional approvals remain outstanding.

## Release gates
- REL-01 Architecture and source evidence: OPEN
- REL-02 Clinical and public health governance: OPEN
- REL-03 Finance and coverage governance: OPEN
- REL-04 Privacy and legal: OPEN
- REL-05 Security: OPEN
- REL-06 Interoperability: OPEN
- REL-07 Reliability: OPEN
- REL-08 Implementation completeness: OPEN

## Next
- Verify latest Maven log and four new regression tests; do not count compile repair until confirmed.
- Remediate federated HIE simulated exchange/default facility without weakening tests; address remaining host fixture failures.
- Enforce transactional specimen/order consistency, authenticated actor and scoped DB queries; complete bulk consent/persistence and pagination.
- Implement MEDIFINIA aggregate commit-time financial consistency and controlled recovery/settlement; complete product acceptance, national load, DR and institutional approvals.

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, test/scan weakening or deletion of frozen archive.


---

# Run 045 — 2026-12-08 — National SaaS Engineering v3.45

HealthCore quickstart fail-closed unconfigured federated HIE; verified upstream/product CI evidence for Cameroon-only MEDISENTRIA and MEDIFINIA.

## Baseline
Existing v3.2 JSON deployment profiles retrieved from file search (external unavailable: do not fabricate identity; authoritative OHN/approved adapters). Exact v3.14 not retrieved; previously recorded filename and hash retained as historical metadata only. v3.44 register reused.
Previous JSON SHA-256: `b99bf97cf9ed712ac7617f38816653f3c960d6c6672177cc44d464569f80cd81`

## Implementation and findings
- Actual v3.44 Maven job log confirms only one production-source compile diagnostic remains: FederatedHieExchangeService.java:[401,35] inaccessible PatientService.DEFAULT_FACILITY_ID. Prior laboratory diagnostic absent; host tests not reached. All 22-module suites, eight independent fixture jobs, mobile and guardrails passed; multi-DB and container skipped.
- Source contained fabricated trust anchors, unsigned syntactic JWT acceptance, generated remote identities, clinical documents and success audit attribution. No verified remote transport/trust/consent implementation exists. Removed simulated operational behavior and default-facility success audit; all six service operations fail closed with HTTP 503 exception; public signatures and record DTOs retained. ClinicalAudit annotations retained.
- Existing domain smoke test previously expected simulated federation success. Only its federation block changed to assert explicit 503 failure rather than treating manufactured evidence as actual success; other test assertions unchanged. Five new synthetic negative tests check all six operations, no fabricated direct audit interaction, and alternate constructor cannot enable simulation.
- Reviewed commit diff; non-force expected-head update succeeded and exact branch and PR head confirmed. New mobile and security jobs passed; Maven and other tests running.
- All three required upstream PR heads and actual jobs inspected first; OHN remains unchanged. Both product PRs private and their PostgreSQL integration jobs passed at unchanged heads. No OHN secret log contents fetched.

## Reviewed commit
[0c21b3b7253a134adc87caced3ae7b002efddc45](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/0c21b3b7253a134adc87caced3ae7b002efddc45)
Parent: `a51e06dab01a67017dedd1a8e6863106fb48f376`. 1 ahead, 0 behind; reviewed diff; non-force expected-head ref update; branch and draft PR subsequently confirmed exact new SHA
- `healthcore-quickstart-host/src/main/java/com/opeshealth/healthcore/quickstart/service/FederatedHieExchangeService.java` (+18/-266)
- `healthcore-quickstart-host/src/test/java/com/opeshealth/healthcore/quickstart/HealthCoreDomainSafetyTest.java` (+18/-21)
- `healthcore-quickstart-host/src/test/java/com/opeshealth/healthcore/quickstart/service/FederatedHieUnavailableRegressionTest.java` (+64/-0)

## Actual upstream and product CI evidence

### [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `0c21b3b7253a134adc87caced3ae7b002efddc45`

[ci: workflow](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966)
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234495): in_progress
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234831): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234843): in_progress
- [Security, migration, secret and assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234926): success

[ci: workflow](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892)
- [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246234447): in_progress

[prior_ci: workflow](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544)
- [Security, migration, secret and assurance guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219340841): success
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219341071): success
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219341108): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147219341150): failure
- [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147220036382): success
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147220937994): skipped
- [Multi-DB IT](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896544/job/147220938939): skipped

[prior_ci: workflow](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518)
- [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147219340694): success
- [Isolate and initialize pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324455): success
- [Isolate and initialize ehr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324469): success
- [Isolate and initialize hie](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324481): success
- [Isolate and initialize his](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324501): success
- [Isolate and initialize diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324506): success
- [Isolate and initialize emr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324515): success
- [Isolate and initialize pharma-manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324524): success
- [Isolate and initialize life-sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220324795): success
- [Independent JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47989896518/job/147220742128): success

### [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`

[ci: workflow](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

[ci: workflow](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

### [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`

[ci: workflow](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`

[ci: workflow](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643)
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

### [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `2c09ac7451f1702fe801463802a68967e0df6990`

[ci: workflow](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637)
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success

## Tests
Five new JUnit tests and revised smoke assertions pending execution; no local Maven or HTTP test. Security and mobile jobs succeeded at new head.
Federation portion of HealthCoreDomainSafetyTest now asserts 503 on list, registration, discovery, query and retrieval. No other assertions changed. No claim of operational positive federation test coverage.
- No seeded or caller-supplied trust anchor accepted
- Syntactic JWT cannot create trusted client
- Discovery cannot generate remote patient evidence
- Query and retrieval cannot generate clinical documents
- Alternate constructor cannot enable simulation

## Limitations and decisions
- This is a safety containment and compilation remediation, not a working federation implementation. All six quickstart operations unavailable until verified remote transport, approved trust registry, certificate/JWT validation, scoped authorization, consent, audit and conformance tests are implemented. No bypass flag added. Existing clients must handle unavailable status; actual HTTP exception mapping and failure audit behavior through Spring AOP remain unverified.
- Prior host test suites have not executed; removal of final observed source error is not yet confirmed and test compilation errors may emerge. No local Maven, database or HTTP execution for new code.
- Existing smoke test changed specifically to reject fabricated success; a genuine positive federation end-to-end test is still needed using authorized synthetic external peer. No scanner configuration or unrelated tests changed.
- Existing v3.2 specification excerpt reused; exact v3.14 remains unavailable. Product and HealthCore visibility rechecked. OHN historical secret findings still need owner review and rotation if applicable; no secret values fetched.
- MEDIFINIA aggregate consistency, exclusive batch ownership, controlled recovery and settlement remain pending; both full applications, national scale, DR and institutional authorization not established.

## Release gates
- REL-01 Architecture and source evidence: OPEN — Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02 Clinical and public health governance: OPEN — Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03 Finance and coverage governance: OPEN — Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04 Privacy and legal: OPEN — Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05 Security: OPEN — Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06 Interoperability: OPEN — Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07 Reliability: OPEN — Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08 Implementation completeness: OPEN — All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

## Next
- Verify latest Maven compile and actual host regression execution; preserve failures/skips; repair confirmed test compilation and fixture failures without weakening controls.
- Implement verified scoped remote exchange only with authorized trust registry and transport; add genuine synthetic peer positive and negative conformance tests.
- Advance MEDIFINIA aggregate commit-time financial enforcement and settlement integrity; complete national product workflows and release evidence.

No merge, deploy, force update, history rewrite, credential rotation, private-source transfer, real financial transaction, terminology change, test/scan weakening or deletion of frozen archive.


---

# Run 046 — v3.46 — 2026-12-08

HealthCore confirmed test compilation blocker and controller-level fail-closed federation regression; reverify national product and OHN component CI.

## Baseline
Retrieved existing v3.2.0 master excerpts with RUN02-NEXT-01 (full Java 25 CI, preserve negative tests) and release gate requirements. Exact v3.14 not retrieved; filename and hash retained as historical metadata only.

Previous register SHA-256: `0926d5a939f2697d8e15896e3850a3e428294139aa768c756f318c7699cb5005`

## Findings
- Previous Maven job 147246234843 compiled 105 quickstart production Java source files with release 25, then failed compiling 52 test source files. No production-source diagnostic appeared. Two syntax errors in HealthCoreDomainSafetyTest.java at 4432:129 and 4434:126 (semicolon expected) were caused by surplus closing parentheses in v3.45 negative federation assertions.
- Removed exactly those two extra parentheses, preserving 503 assertions. Added one direct-controller regression covering six federation methods, requiring ResponseStatusException 503 with exact safe reason and no direct audit service interactions using the existing helper. No production source changed.
- Reviewed actual commit patch and comparison; expected-head non-force branch update succeeded. Initial immediate PR read still showed parent, subsequent PR read and branch commit read both confirmed new head.
- All three required upstream PRs and jobs read before editing. Both product heads private and PostgreSQL integration passed at existing revisions. OHN historical secret scan remains failed; no secret logs retrieved.

## GitHub evidence
New commit: [ac5b2bc3cde61cc87b4e3cdde917e08e087dd271](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/ac5b2bc3cde61cc87b4e3cdde917e08e087dd271); expected parent `0c21b3b7253a134adc87caced3ae7b002efddc45`; two reviewed test files (24 additions, 2 deletions); non-force expected-head update verified.

### [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)
Head: `ac5b2bc3cde61cc87b4e3cdde917e08e087dd271`; open draft; visibility: public.

prior_ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966)
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234495): success
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234831): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234843): failure
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147246234926): success
- [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147247082885): success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147247808405): skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077966/job/147247808748): skipped

prior_ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892)
- [Independent module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246234447): success
- [Isolated emr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930762): success
- [Isolated ehr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930800): success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930821): success
- [Isolated life-sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930844): success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930853): success
- [Isolated his](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930877): success
- [Isolated hie](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930908): success
- [Isolated pharma-manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147246930910): success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/47998077892/job/147247287158): success

ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130)
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272017854): in_progress
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272018208): queued
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272018439): success
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272018442): in_progress

ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159)
- [Independent module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272018130): in_progress

### [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217)
Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; open draft; visibility: not rechecked.

ci: [https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

ci: [https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

### [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218)
Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`; open draft; visibility: not rechecked.

ci: [https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1)
Head: `ca9cf51ab7ffc49126160662c17772d728341b39`; open draft; visibility: private.

ci: [https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643)
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

### [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1)
Head: `2c09ac7451f1702fe801463802a68967e0df6990`; open draft; visibility: private.

ci: [https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637)
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success

## Tests
One added JUnit test with six controller calls, all pending. Existing corrected test assertions pending. New security guardrails job passed; Maven queued, module/mobile jobs running. No local Maven execution.
Only two extra parentheses removed; no assertion weakened or removed.
- List trust anchors returns no successful response
- Register trust anchor denied
- Register UDAP client denied
- Discover patient denied
- Query documents denied
- Retrieve document denied

## Limitations
- Production-source compilation verified at prior commit, not full reactor success; new test compilation and execution pending. Additional type/fixture/runtime failures may emerge.
- Direct controller calls are not HTTP integration tests, cannot establish exception mapping, filters, AOP audit or real federation. Federation remains intentionally unavailable; positive authorized transport evidence missing.
- Earlier smoke chart portability fixture uses null repositories and requires independent review; no additional edits made without fresh test evidence.
- Exact v3.14 master not retrieved; v3.2 excerpts and existing cumulative register reused. OHN owner-led credential review/rotation where applicable still required.
- MEDIFINIA aggregate financial enforcement, recovery, settlement, full product workflows, national-scale load, DR, clinical and institutional authorization remain open.

## Release gates
- REL-01: Architecture and source evidence — open
- REL-02: Clinical and public health governance — open
- REL-03: Finance and coverage governance — open
- REL-04: Privacy and legal — open
- REL-05: Security — open
- REL-06: Interoperability — open
- REL-07: Reliability — open
- REL-08: Implementation completeness — open

## Constraints
No merge, deployment, force update, history rewrite, credential rotation, private source transfer, real transaction, terminology change, frozen archive deletion, or test/security scan weakening.

## Next
- Read new Maven job; repair confirmed test-compilation/fixture errors without weakening safety assertions.
- Complete authorized clinical export and federation implementation with genuine synthetic peer tests.
- Advance MEDIFINIA aggregate commit-time consistency, recovery and authorized settlement; complete national application and release evidence.


# CMR-NHP-RUN-047 — 2026-12-08 (v3.47)
Repair confirmed scheduling test compilation and strengthen facility-scoped capacity regression; reverify upstream and product CI.

## Findings
- Full Maven job 147272018208 failed at quickstart testCompile. Previous two syntax errors no longer appear. Counted 38 distinct diagnostic locations across six Java test files: HealthCoreDomainSafetyTest 16, AuditRemediationRegressionTest 12, ClinicalAiSuiteSafetyTest 2, ClinicalConcurrencySafetyTest 1, ReferenceHospitalWorkflowsTest 5, CoreModulesDataDrivenTestFixture 2. Count is locations, not necessarily independent root causes.
- Inspected scheduling production service and test at exact previous head. Replaced removed findOverlappingActive stub with actual findOverlappingBookings contract, including exact active statuses and facility/calendar/window parameters. Assert HTTP 409 rather than generic obsolete exception; retain one success and three conflicts, add exact query and one-save verification.
- Added negative regression for foreign calendar returned by scoped repository: AccessDeniedException before any appointment repository interaction. Synthetic data only.
- Existing appointment test uses external synchronized lock, so it proves serialized capacity behavior only, not database concurrency. Other idempotency examples are sequential and not race evidence. Production scheduling code unchanged.
- Actual commit diff reviewed; one file changed, 36 additions, 4 deletions. Expected-head non-force update succeeded and subsequent PR head confirmed. Both product repositories independently private; HealthCore public. No private source transferred. OHN jobs rechecked without retrieving secret logs.

## GitHub evidence

### [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44)
Head: `d03c149c560e102a4bdd0a9d5731618db47b234b`; open draft; visibility: public.

prior_ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130)
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272017854): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272018208): failure
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272018439): success
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272018442): success
- [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147272832922): success
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147273647165): skipped
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932130/job/147273648026): skipped

prior_ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159)
- [Independent module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272018130): success
- [Isolated pharma-manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818551): success
- [Isolated emr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818558): success
- [Isolated ehr](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818564): success
- [Isolated his](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818591): success
- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818599): success
- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818619): success
- [Isolated life-sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818629): success
- [Isolated hie](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147272818637): success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48005932159/job/147273269068): success

ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545)
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090414): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090692): in_progress
- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090802): success
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090876): in_progress

ci: [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556)
- [Independent module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147303089681): in_progress

### [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217)
Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; open draft; visibility: not rechecked.

ci: [https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

ci: [https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)
- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

### [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218)
Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`; open draft; visibility: not rechecked.

ci: [https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)
- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1)
Head: `ca9cf51ab7ffc49126160662c17772d728341b39`; open draft; visibility: private.

ci: [https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643)
- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

### [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1)
Head: `2c09ac7451f1702fe801463802a68967e0df6990`; open draft; visibility: private.

ci: [https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637)
- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success

## Tests
New security and Kotlin jobs passed. Maven and both module jobs in progress. Corrected capacity test and new foreign-calendar test pending; no local Maven execution (environment Java 21, Maven absent).
Retain one successful booking and three rejected requests; assert exact HTTP 409, four exact scoped active-status overlap queries, one save, one stored appointment. Correct test name to reflect external serialization; no removed assertions.
- Reject foreign facility calendar before appointment query or save.

## Limitations
- 38 distinct prior diagnostic locations are not 38 independent defects; one targeted by this change, outcome pending. Other test-compilation errors and runtime failures remain.
- No genuine database scheduling concurrency proof: service reads capacity before save; fixture serializes externally. No production source or financial behavior changed.
- Earlier federation and other quickstart regression tests remain unverified; no institutional authorization inferred.
- Exact v3.14 master not retrieved; v3.2 excerpts and existing cumulative register reused. Historical OHN secret findings require owner-led review and rotation where applicable.
- Aggregate financial enforcement, controlled recovery, settlement, complete national applications, national-scale load, DR and approvals remain open.

## Release gates
- REL-01: Architecture and source evidence — open
- REL-02: Clinical and public health governance — open
- REL-03: Finance and coverage governance — open
- REL-04: Privacy and legal — open
- REL-05: Security — open
- REL-06: Interoperability — open
- REL-07: Reliability — open
- REL-08: Implementation completeness — open

## Constraints
No merge, deployment, force update, history rewrite, credential rotation, private source transfer, real transaction, terminology change, frozen archive deletion, or test/security scan weakening.

## Next
- Read latest full Maven job and target remaining test-compilation errors; prioritize scoped finance and clinical safety fixtures; preserve negative assertions.
- Add genuine transactional scheduling concurrency proof separately; do not claim existing externally serialized mock test establishes race safety.
- Advance MEDIFINIA aggregate commit-time consistency, recovery and authorized settlement; complete national applications and release evidence.


---

# CMR-NHP-RUN-048 — 8 December 2026

Repair AI consent encounter test compilation and extend same-patient foreign-facility denial regression; reverify upstream and product jobs.

## Findings

- Verified prior Maven job 147303090692 failed in quickstart test compilation. 37 distinct diagnostic locations across five test files: HealthCoreDomainSafetyTest 16; AuditRemediationRegressionTest 12; ClinicalAiSuiteSafetyTest 2; ReferenceHospitalWorkflowsTest 5; CoreModulesDataDrivenTestFixture 2. ClinicalConcurrencySafetyTest diagnostic no longer appears. Counts are locations, not independent defects.
- Inspected exact-head ClinicalAiSuiteSafetyTest, EncounterService and ConsentService. Two stale repository package references prevented compilation; use actual quickstart.domain.EncounterRepository. Set synthetic facility context before consent fixture and clear in finally.
- Added same-patient cross-facility AI consent integration assertions: permit scoped encounter at consenting facility; reject same encounter at another facility with AI_CONSENT_NOT_GRANTED and IllegalStateException; restore original facility and verify permitted again. Preserved all 276 existing assertion lines; 281 after change.
- Reviewed actual diff and compare: 30 additions, 3 deletions, one test file, one commit ahead and zero behind. Non-force expected-head update successful; subsequent draft PR head verified.
- HealthCore public, both national product repos private; no private source copied. No secret-scan logs retrieved. Both OHN heads and workflow jobs rechecked.

## Evidence

### https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44

Head: `68fd462860df7b88d353d057b9122c62625d6e15`


Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545

- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090414): success
- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090692): failure
- [Kotlin](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090802): success
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147303090876): success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147304090511): success
- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147305037410): skipped
- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385545/job/147305037671): skipped

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556

- [Independent 22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147303089681): success
- [EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253452): success
- [Pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253453): success
- [Life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253460): success
- [HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253476): success
- [EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253479): success
- [Pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253484): success
- [Diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253485): success
- [HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304253547): success
- [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48015385556/job/147304706145): success

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160

- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248144): in_progress
- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248264): in_progress
- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248274): success
- [Kotlin](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248388): success

Run: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189

- [Independent 22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147331247672): in_progress

### https://github.com/Opesware-Technologies/ohn/pull/217

Head: `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`


Run: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123

- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success

Run: https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091

- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped

### https://github.com/Opesware-Technologies/ohn/pull/218

Head: `20cfbeff78d8a9857641acaa3ea63af374f80d16`


Run: https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930

- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped

### https://github.com/opeshealthsystems/medisentria/pull/1

Head: `ca9cf51ab7ffc49126160662c17772d728341b39`


Run: https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643

- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success

### https://github.com/opeshealthsystems/medifinia/pull/1

Head: `2c09ac7451f1702fe801463802a68967e0df6990`


Run: https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637

- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success

## Tests and limitations

Security guardrails and Kotlin passed; full Maven, 22-module and independent module jobs running; test assertions not executed locally or confirmed by CI.

- New assertions not executed: JDK 21 and Maven unavailable locally; new full Maven job running. Other test compilation diagnostics remain; 2 targeted, not yet verified absent.
- Direct service fixture with proxy repository and manually set FacilityContext is not proof of authenticated HTTP tenant binding, persistence, concurrent consent changes or national federation.
- Master v3.2 excerpts recovered; historical exact v3.14 not retrieved. Prior register and all eight open gates retained.
- OHN secret scan, npm audit and typecheck failures remain; unit and container jobs skipped. Potential live historical credentials require owner-led assessment and rotation where applicable.
- MEDIFINIA aggregate financial enforcement, recovery and settlement; both full applications, national-scale load, DR and authorization remain open.

## Next priorities

- Verify new HealthCore Maven test compilation and execution; repair remaining confirmed test fixtures (prioritize clinical and financial safety).
- Implement aggregate MEDIFINIA commit-time consistency, recovery and authorized settlement with actual PostgreSQL concurrency tests.
- Complete national application workflows, authorized federation, national load, disaster recovery, security and institutional approvals.

## Release gates

All eight remain open; no product release claim.

No merge, deployment, force update, history rewrite, credential rotation, private source transfer, real transaction, terminology change, frozen archive deletion, or test/security scan weakening.


## CMR-NHP-RUN-049 — v3.49 (2026-12-08)

**Implementation:** scoped FHIR Coverage read and UHC audit fixture compatibility. Master v3.2 excerpts on authorized facility/scheme scope reused; v3.14 exact artifact unavailable. Prior register SHA-256: `d8789002d93eb84dd89e5648fa5d1aaf34ec0e2ccedd321ffdeaafa1615daf67`.

- HealthCore [draft PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44), verified head [`6fce4f8bf465ed9c31773ccc5983ee54d96c9855`](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/6fce4f8bf465ed9c31773ccc5983ee54d96c9855), parent `68fd462860df7b88d353d057b9122c62625d6e15`, tree `38f71c2c372233757ae7f445c757d4584a7f3ef6`. Reviewed actual diff, 119 additions and 5 deletions; compare ahead 1/behind 0; expected-head non-force update verified.
- Prior Maven [failure log](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248144): 35 distinct test-compilation diagnostic locations (16 domain safety, 12 audit, 5 reference hospital, 2 fixture). The two AI suite diagnostics are absent. Production compilation succeeded; full reactor failed.

### Findings

- Actual latest prior Maven log: 35 distinct quickstart test-compile locations (16 domain safety, 12 audit remediation, 5 reference hospital workflows, 2 fixture). Two ClinicalAiSuiteSafetyTest diagnostics absent. Counts are locations rather than independent defects.
- Confirmed obsolete CbhiPolicyRepository.findByPolicyNumber fixture at audit test line 683; changed to findByPolicyNumberAndActiveTrue and added verifyNoInteractions after missing-signing-secret rejection. Existing assertion preserved.
- Confirmed FHIR Coverage endpoint previously queried global beneficiary coverage when no FacilityContext was present. Removed fallback; require facility, query by facility and beneficiary and active flag; reject entire response if any returned policy is foreign facility, foreign beneficiary or inactive.
- Five new starter-module tests cover no-context denial without repository access, positive scoped response, empty scoped response, mixed-facility denial, foreign beneficiary and inactive denial.
- Reviewed actual commit diff and compare: 119 insertions, 5 deletions across three files. Expected-head non-force update succeeded. PR initially returned prior SHA, subsequently verified new head and matching workflow runs.
- Both private product repositories and their PostgreSQL component jobs rechecked. Both OHN heads and workflow jobs rechecked; no raw secret logs retrieved.

### Exact CI evidence


**[exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `6fce4f8bf465ed9c31773ccc5983ee54d96c9855`**

- [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160): [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248144) — failure; [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248264) — success; [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248274) — success; [Kotlin](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147331248388) — success; [Multi-DB](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147332641170) — skipped; [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147332641674) — skipped; [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800160/job/147332645061) — success
- [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189): [Independent 22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147331247672) — success; [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532214) — success; [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532251) — success; [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532260) — success; [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532274) — success; [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532280) — success; [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532296) — success; [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532312) — success; [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147332532344) — success; [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48023800189/job/147333080572) — success
- [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965): [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368058611) — in_progress; [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368058955) — in_progress; [Kotlin](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368059071) — success; [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368059196) — success
- [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979): [Independent 22-module suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147368058992) — in_progress

**[Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`**

- [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123): [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) — success
- [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091): [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) — failure; [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652) — success; [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) — failure; [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) — failure; [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) — skipped; [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) — skipped

**[Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`**

- [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930): [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) — failure; [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) — failure; [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164) — success; [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) — failure; [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) — skipped; [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) — skipped

**[opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`**

- [Run](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643): [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118) — success

**[opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `2c09ac7451f1702fe801463802a68967e0df6990`**

- [Run](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637): [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792) — success

### Test scope and limitations

- Component controller tests with mocked repository and manually established facility are not HTTP security, patient relationship, scheme authorization, or database RLS proof. Coverage read is not an entitlement determination; policy effective-date and delegated authority validation remain open.
- Offline QR issuance/verification, claim adjudication, voucher redemption, enrollment, webhook and ledger authorization need separate review. No changes to financial writes or settlement.
- The quickstart test compilation diagnostic is targeted, not yet verified resolved; all prior host regressions remain unverified until actual execution. No local Maven execution.
- Master v3.2 excerpts reused; exact v3.14 not retrieved.
- OHN secret scanning, dependency audit and type checking failed, unit and container jobs skipped. Potential live credentials require owner-led review/rotation.
- MEDIFINIA aggregate financial enforcement, controlled recovery, authorized settlement, both full applications, national load/DR and institutional approvals remain open.

### Release gates

- REL-01 — Architecture and source evidence: **open**. Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02 — Clinical and public health governance: **open**. Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03 — Finance and coverage governance: **open**. Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04 — Privacy and legal: **open**. Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05 — Security: **open**. Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06 — Interoperability: **open**. Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07 — Reliability: **open**. Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08 — Implementation completeness: **open**. All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

### Next

- Verify latest HealthCore Maven and starter module tests.
- Repair remaining confirmed test-compilation defects without weakening assertions; review other UHC facility-scoping gaps separately.
- Implement MEDIFINIA commit-time aggregate consistency, recovery and authorized settlement with real PostgreSQL synthetic concurrency tests.
- Complete both products, authorized federation, national-scale load, DR, clinical/financial/legal/institutional approvals.

**Constraints:** No merge, deployment, force update, history rewrite, credential rotation, private source transfer, real transaction, terminology change, frozen archive deletion, or test/security scan weakening.


---

## CMR-NHP-RUN-050 — 2026-12-08

**Scope:** Repair confirmed pharmacy FEFO host test contract; strengthen simulated atomic stock deduction and cross-facility regression; reverify upstream and product CI.

**Baseline:** Recovered v3.2 excerpts: medication.dispensed.v1 permitted programme evidence, transactional/atomic consistency, no offline definitive entitlement or settlement. Exact v3.14 not recovered; prior records retained.

**Commit:** [0a839f27c607a6863679b2a878104e2df85e823b](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/0a839f27c607a6863679b2a878104e2df85e823b) · [Draft PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44). Expected parent `6fce4f8bf465ed9c31773ccc5983ee54d96c9855`. One file, +48/-6. Non-force expected-head update succeeded and new PR head verified.

### Findings

- Actual latest prior Maven log: 34 distinct test compiler locations: domain safety 16, audit remediation 11, reference hospital workflows 5, core module fixture 2. Prior obsolete UHC policy reference absent. Five locations targeted here (one obsolete FEFO query, two calls missing allowPartial each with two compiler locations).

- UhcCoverageScopeTest: 5 run, 0 failures, 0 errors, 0 skipped in full reactor before quickstart test compilation failed. The 22-module jobs do not show this suite; use full reactor log as evidence.

- Life-sciences isolated fixture failed due to Maven Central HTTP 429 resolving maven-install-plugin 3.1.4; other seven fixtures passed. Failure retained; no blind rerun or dependency change.

- Reviewed source: current FEFO repository method filters facility, drug, quarantine, expiry; dispenseFefo requires explicit allowPartial boolean. Repaired old fixture references and used independent in-memory snapshots with shared synthetic stock CAS; retained both previous safety assertions. Added exact remaining stock, scoped atomic update count and saved dispense attributes; bounded thread waits and cleanup. Added foreign facility denial test verifying no repository/outbox interactions.

- Actual commit diff reviewed; only one test file changed. No production source changed. PR initially returned prior head after update, then verified new head.

### CI evidence


**[44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `0a839f27c607a6863679b2a878104e2df85e823b`**


[Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404)

- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401152356): success

- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401153092): success

- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401152817): in_progress

- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401152810): in_progress


[Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679)

- [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147401152691): in_progress


[Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965)

- [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368058611): failure

- [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368058955): success

- [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368059071): success

- [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147368059196): success

- [JaCoCo coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147369464666): success

- [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147370330591): skipped

- [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606965/job/147370330692): skipped


[Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979)

- [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147368058992): success

- [Isolated life sciences](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010674): failure

- [Isolated HIS](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010727): success

- [Isolated pharmacy](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010763): success

- [Isolated EMR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010793): success

- [Isolated pharma manufacturing](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010799): success

- [Isolated EHR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010838): success

- [Isolated HIE](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010844): success

- [Isolated diagnostics](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369010962): success

- [JaCoCo summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48034606979/job/147369545766): success


**[217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`**


[Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)

- [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success


[Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)

- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure

- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success

- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure

- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure

- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped

- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped


**[218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`**


[Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)

- [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure

- [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure

- [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success

- [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure

- [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped

- [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped


**[medisentria](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`**

- [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): success (component proof)


**[medifinia](https://github.com/opeshealthsystems/medifinia/pull/1) — `2c09ac7451f1702fe801463802a68967e0df6990`**

- [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): success (component proof)

### Tests

Security and Kotlin passed; full reactor and both 22-module jobs in progress at inspection. Host FEFO tests pending; no local Maven execution.

- Two synthetic full-fill requests of four units against five available: exactly one succeeds and one unit remains; two scoped atomic decrement attempts; exactly one non-partial dispense persisted with correct facility/patient/batch/quantity.

- Foreign facility request denied before stock, dispense, outbox access.

### Limitations

- Mocked CAS and direct service invocation do not prove PostgreSQL locking, transaction rollback, JPA managed-entity behavior, authenticated tenant binding or actual stock persistence. Source shows missing facility context is not rejected by dispenseFefo, and selected entity is mutated after bulk update; possible managed-entity version conflict needs integration evidence, not claimed as proven.

- No local Maven execution; both new/updated FEFO regressions await CI. Repository visibility not rechecked.

- OHN secret scanning, npm audit, typecheck failures remain; unit/container jobs skipped. Potential live credential review and rotation owner-led only. No OHN secret logs read.

- Product integration proofs do not constitute national application readiness. Aggregate MEDIFINIA commit-time enforcement, recovery, settlement, full applications, load, disaster recovery, authorized federation and institutional approvals remain open.

### Release gates — 0/8 closed

- REL-01 — Architecture and source evidence: **open**. Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.

- REL-02 — Clinical and public health governance: **open**. Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.

- REL-03 — Finance and coverage governance: **open**. Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.

- REL-04 — Privacy and legal: **open**. Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.

- REL-05 — Security: **open**. Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.

- REL-06 — Interoperability: **open**. Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.

- REL-07 — Reliability: **open**. Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.

- REL-08 — Implementation completeness: **open**. All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

### Next

- Verify new Maven and FEFO regression results; address remaining confirmed host fixture diagnostics without weakening tests.

- Verify real PostgreSQL inventory decrement/rollback and mandatory authenticated facility binding; keep mock proof separate.

- Implement MEDIFINIA aggregate commit-time consistency, controlled recovery and authorized settlement using synthetic PostgreSQL tests.

- Complete national applications and independently verify national-scale load, DR, interoperability and approvals.

**Constraints:** No merge, deployment, force update, history rewrite, credential rotation, private source transfer, real transaction, terminology change, frozen archive deletion, or test/security scan weakening.


## CMR-NHP-RUN-051 — 2026-12-08 — v3.51

Fail closed for out-of-scope IPS evidence and repair two confirmed test-compilation locations; add five isolated HIE module regressions.

### Baseline

Recovered v3.2 excerpts: fixed CM jurisdiction, institutional tenant distinct from geography/programme/patient/fund, verified membership, RBAC+ABAC+purpose+legal basis and resource scope, no implicit cross-tenant access. Exact v3.14 not recovered.

### Findings

- **prior_compilation_locations**: 34
- **current_compilation_locations**: 29
- **counts**: {'HealthCoreDomainSafetyTest.java': 16, 'AuditRemediationRegressionTest.java': 6, 'ReferenceHospitalWorkflowsTest.java': 5, 'CoreModulesDataDrivenTestFixture.java': 2}
- **newly_targeted_locations**: 2
- **prior_pharmacy_diagnostics**: Five absent from latest failure log; pharmacy tests did not execute because host test compilation failed.
- **prior_life_sciences_fixture**: Latest completed independent workflow passed all eight, including previous HTTP 429 blocked life-sciences fixture.
- **ips**: Existing scoped repository calls did not verify returned evidence identities, permitting incorrect attribution if repositories returned mixed records. Reject wrong root facility/patient and invalid document/imaging lists before serialization. Keep preliminary and notasked labels.
- **files**: ['HieInteropService.java', 'AuditRemediationRegressionTest.java', 'IpsEvidenceScopeRegressionTest.java']

### Repository and CI evidence

- [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `ecd699fcb2c87103efb832c730ea28025eab35ac`; open draft.
  - [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404)
    - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401152356): **success**
    - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401152817): **failure**
    - [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401152810): **success**
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147401153092): **success**
    - [JaCoCo coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147402152008): **success**
    - [Multi-DB integration](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147402968919): **skipped**
    - [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244404/job/147402968949): **skipped**
  - [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679)
    - [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147401152691): **success**
    - [Diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506173): **success**
    - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506187): **success**
    - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506201): **success**
    - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506221): **success**
    - [Life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506263): **success**
    - [Pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506290): **success**
    - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506324): **success**
    - [Pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147402506513): **success**
    - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48044244679/job/147404229471): **success**
  - [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651)
    - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438381503): **success**
    - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438381909): **in_progress**
    - [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438382076): **in_progress**
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438382133): **in_progress**
  - [Run](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706)
    - [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147438380927): **in_progress**

- [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`; draft.
  - [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
    - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): **failure**
    - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): **success**
    - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): **failure**
    - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): **failure**
    - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): **skipped**
    - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): **skipped**
  - [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)
    - [postgres-proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): **success**

- [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`; draft.
  - [Run](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)
    - [secret-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): **failure**
    - [npm-audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): **failure**
    - [enforce-java-backend](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): **success**
    - [install-typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): **failure**
    - [unit-tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): **skipped**
    - [container-scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): **skipped**

- [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — `ca9cf51ab7ffc49126160662c17772d728341b39`; draft.
  - [Run](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643)
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/47785426643/job/146514373118): **success**

- [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — `2c09ac7451f1702fe801463802a68967e0df6990`; draft.
  - [Run](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637)
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/47927728637/job/147007486792): **success**

HealthCore commit: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/ecd699fcb2c87103efb832c730ea28025eab35ac; compare 1 ahead / 0 behind, 3 files, +129/-2. Non-force expected-head branch update and PR head verified.

### Tests

UHC Coverage: 5 executed, 0 failures, 0 errors, 0 skipped in previous reactor. New IPS tests pending:
- Valid scoped document and imaging evidence stays preliminary — pending
- Mixed facility document rejected — pending
- Foreign patient imaging rejected — pending
- Mismatched patient rejected before evidence query — pending
- Missing facility rejected before query — pending

### Limitations

- Repository visibility not independently rechecked this increment. Only existing HealthCore source and synthetic tests used.
- Scoped evidence validation is not authenticated HTTP tenant binding, database RLS, consent enforcement, operational IPS conformance or national interoperability.
- Existing null repository behavior still represents unavailable data; status mapping, attachment provenance, approved access purpose, and complete clinical feeds need separate review.
- No terminology code changes. No credential retrieval, rotation or private-source transfers. Historical OHN credential findings require owner-led review.
- All eight release gates remain open.

### Release gates

- REL-01 — Architecture and source evidence: **open**. Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02 — Clinical and public health governance: **open**. Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03 — Finance and coverage governance: **open**. Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04 — Privacy and legal: **open**. Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05 — Security: **open**. Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06 — Interoperability: **open**. Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07 — Reliability: **open**. Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08 — Implementation completeness: **open**. All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

### Next

- Inspect new CI and verify the five new IPS regressions; resolve remaining confirmed host compilation diagnostics without weakening tests.
- Review financial authorization/clinical test contracts and real PostgreSQL concurrency proofs.
- Implement MEDIFINIA aggregate commit-time financial enforcement, controlled recovery and settlement; complete both applications and national-scale load, DR, institutional authorization.

No merge, deployment, history rewrite, archive deletion, real financial transaction, or weakening of tests/security scanning.


## CMR-NHP-RUN-052 — 2026-12-08 (v3.52)

Repair four confirmed clinical safety host compilation locations; strengthen CPOE/eMAR rejection and persistence assertions; add independent EMR nurse facility credential regression.

### Baseline

Exact master v3.14.0 recovered and verified: SHA-256 `28077a0156bbcd30738975c31fff6b5e410495337d7614fd40ca87b4d952fd30`. 100 modules, 325 acceptance scenarios; all 8 gates open. Previous register retained without rewriting history. The user-authorized specification publication on both private product branches has been reconciled.

### GitHub evidence

- [https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — head `7f30ab5677d0361878ae5276660cbccd74e1610d`, open draft.
  - [Run 48055069651](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651)
    - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438381503): success
    - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438381909): failure
    - [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438382076): success
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147438382133): success
    - [JaCoCo coverage](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147439753843): success
    - [Hardened container](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147440168960): skipped
    - [Multi-DB IT](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069651/job/147440169366): skipped
  - [Run 48055069706](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706)
    - [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147438380927): success
    - [Diagnostics fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763049): success
    - [HIE fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763074): success
    - [Pharmacy fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763116): success
    - [Life sciences fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763151): success
    - [EHR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763393): success
    - [Pharma manufacturing fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763446): success
    - [EMR fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763464): success
    - [HIS fixture](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147439763484): success
    - [Coverage summary](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48055069706/job/147440282731): success
  - [Run 48065254759](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254759)
    - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254759/job/147473513835): success
    - [Kotlin mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254759/job/147473513679): success
    - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254759/job/147473513956): in_progress
    - [22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254759/job/147473513339): in_progress
  - [Run 48065254765](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254765)
    - [Independent 22-module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254765/job/147473513564): in_progress
- [https://github.com/Opesware-Technologies/ohn/pull/217](https://github.com/Opesware-Technologies/ohn/pull/217) — head `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`, open draft.
  - [Run 47297819123](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123)
    - [PostgreSQL proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): success
  - [Run 47297819091](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
    - [Secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): failure
    - [Java backend enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): success
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): failure
    - [Typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): failure
    - [Container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): skipped
    - [Unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): skipped
- [https://github.com/Opesware-Technologies/ohn/pull/218](https://github.com/Opesware-Technologies/ohn/pull/218) — head `20cfbeff78d8a9857641acaa3ea63af374f80d16`, open draft.
  - [Run 47301174930](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)
    - [Secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): failure
    - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): failure
    - [Java backend enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): success
    - [Typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): failure
    - [Unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): skipped
    - [Container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): skipped
- [https://github.com/opeshealthsystems/medisentria/pull/1](https://github.com/opeshealthsystems/medisentria/pull/1) — head `c2ec7582402e1da73834e1dc214544b3a4c7e0ab`, open draft.
  - [Run 48064168399](https://github.com/opeshealthsystems/medisentria/actions/runs/48064168399)
    - [postgres-integration](https://github.com/opeshealthsystems/medisentria/actions/runs/48064168399/job/147469708115): success
- [https://github.com/opeshealthsystems/medifinia/pull/1](https://github.com/opeshealthsystems/medifinia/pull/1) — head `d8c30b73ebaa1d361b819956e1a7388f46e09408`, open draft.
  - [Run 48064270125](https://github.com/opeshealthsystems/medifinia/actions/runs/48064270125)
    - [postgres-integration](https://github.com/opeshealthsystems/medifinia/actions/runs/48064270125/job/147470053622): success

### Remediation and test evidence

- [Commit 7f30ab5](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/7f30ab5677d0361878ae5276660cbccd74e1610d); 42 additions, 14 deletions; two test files only. Expected-head non-force update verified.
- IPS regressions: 5/5 passed, no failures, errors or skips in prior Maven job.
- 27 distinct remaining test compilation diagnostic locations at the previous head (16 domain, 4 audit, 5 hospital workflows, 2 core fixtures); four targeted, awaiting execution.
- Use actual isPractitionerActive SPI. Remove unreachable stubbing for rejected request and assert exact safety rejection and zero repository/CDSS interactions. Wrong drug and expired nurse assertions now check specific rejection reason and no writes. Valid eMAR exact object and one save asserted. Add independent module regression for nurse licensed elsewhere but not in active facility. No production code change.
- Local Maven not executed (JDK 21/no Maven). New clinical regressions pending.

### Limitations

- Prior full reactor failed at host test compilation; pharmacy and other host regressions still not executed. 4 targeted locations not yet proven resolved.
- Source inspection found eMAR missing active facility context can fall through; admission lookup is optional and does not validate facility. CPOE weight fallback uses patient-only lookup. These need separate production remediation and integration tests. No production behavior changed in this increment.
- New independent regression uses mocked repositories and credential provider, not real HTTP authentication, database RLS or clinical validation.
- OHN secret scan findings remain owner-led review/rotation; no secret values retrieved or exposed.
- Product CI is component-level only; complete apps, financial aggregate enforcement, controlled recovery, settlement, national load and DR and institutional approval remain pending.

### Release gates

- REL-01: Architecture and source evidence — OPEN. Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs.
- REL-02: Clinical and public health governance — OPEN. Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred.
- REL-03: Finance and coverage governance — OPEN. Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements.
- REL-04: Privacy and legal — OPEN. Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements.
- REL-05: Security — OPEN. Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence.
- REL-06: Interoperability — OPEN. Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling.
- REL-07: Reliability — OPEN. Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence.
- REL-08: Implementation completeness — OPEN. All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented.

### Next

- Confirm four targeted compilation locations and new regression test results.
- Repair remaining domain, hospital workflow and core module fixture compilation diagnostics.
- Review eMAR mandatory tenant/admission scope and CPOE scoped vital evidence separately.
- Coordinate with Claude Code on isolated product work; preserve master v3.14.0 and verified product heads.
- Advance aggregate database financial integrity, controlled recovery, authorized settlement, full applications, national load and disaster recovery; retain all external approval gates.

No merge, deploy, force update, history rewrite, private source transfer, shared terminology change, real transaction, credential rotation, archive deletion or weakening of tests/scans.


## CMR-NHP-RUN-053 — 2026-12-08

**Scope:** Repair five confirmed reference hospital host test compilation locations; strengthen scoped scheduling, journal and critical result acknowledgment assertions.

HealthCore PR #44: [commit](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/dae21dd38846a4bc39c8f544c35793c94adbea8f) (45 additions, 7 deletions, one test file). Prior reactor logs: 23 compilation locations (16 domain, five reference workflow, two fixture); previous run's four compilation locations no longer reported. Five targeted reference workflow locations repaired in source; verification pending. Added assertions for scoped overlap and queue token, journal amount/currency/batch/account integrity, facility denial and immutable critical acknowledgement on replay. No production source change.

### Actual heads and CI snapshot

- [PR](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) — `dae21dd38846a4bc39c8f544c35793c94adbea8f`
  - [Full Maven reactor](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507799456): **in_progress**
  - [Security guardrails](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507800032): **success**
  - [Mobile](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507800068): **in_progress**
  - [22 module tests](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507800094): **in_progress**
  - [Independent suites](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147507799799): **in_progress**
- [PR](https://github.com/Opesware-Technologies/ohn/pull/217) — `c3c01d4951797b05936184c1d09ad4c6dcfbd92e`
  - [PostgreSQL proof](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901): **success**
  - [Secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199): **failure**
  - [Java enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683652): **success**
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820): **failure**
  - [Typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797): **failure**
  - [Container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927): **skipped**
  - [Unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267): **skipped**
- [PR](https://github.com/Opesware-Technologies/ohn/pull/218) — `20cfbeff78d8a9857641acaa3ea63af374f80d16`
  - [Secret scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660): **failure**
  - [npm audit](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113): **failure**
  - [Java enforcement](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807164): **success**
  - [Typecheck](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336): **failure**
  - [Unit tests](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395): **skipped**
  - [Container scan](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157): **skipped**
- [PR](https://github.com/opeshealthsystems/medisentria/pull/1) — `dd13d0e3e228e831fd02ee57eb7ff081826d1c67`
  - [Postgres integration component proof](https://github.com/opeshealthsystems/medisentria/actions/runs/48069396896/job/147487888709): **success**
- [PR](https://github.com/opeshealthsystems/medifinia/pull/1) — `2b16c6e62dd8bdb7e0f611eae73d07b242965689`
  - [Postgres integration component proof](https://github.com/opeshealthsystems/medifinia/actions/runs/48069489846/job/147488211824): **success**

Prior full reactor [failure](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48065254759/job/147473513956); independent 22-module tests passed, container and multi-DB skipped. New security guardrails passed; new full reactor and module tests pending. No local JDK25/Maven execution. 18 other known host compile locations remain; new CI may reveal additional failures. Product PostgreSQL tests are component proofs, not releases. OHN historical secret findings require owner review; no rotation, scan weakening or archive deletion. All eight release gates remain OPEN. Master unchanged. No merge/deployment or application branch writes.
