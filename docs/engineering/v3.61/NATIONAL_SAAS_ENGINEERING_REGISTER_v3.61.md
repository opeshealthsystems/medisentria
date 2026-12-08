# National SaaS engineering register v3.61 — 2026-12-08

Linked cumulative history: [v3.60 JSON](https://github.com/opeshealthsystems/medisentria/blob/468268a5dea8b61b2acbb200baf0e75007736cea/docs/engineering/v3.60/NATIONAL_SAAS_ENGINEERING_REGISTER_v3.60.json) and [v3.60 MD](https://github.com/opeshealthsystems/medisentria/blob/468268a5dea8b61b2acbb200baf0e75007736cea/docs/engineering/v3.60/NATIONAL_SAAS_ENGINEERING_REGISTER_v3.60.md). Preserve master v3.14.0.

## Increment 61

[HealthCore PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) commit [99cdbcd3a5fef0db2651bca3d0b09d6eec63cbb9](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/99cdbcd3a5fef0db2651bca3d0b09d6eec63cbb9). Three files changed, 951 preserved. Scoped discharge requires an authenticated signing clinician and facility; checks admission identity and bed ownership/active linkage before mutation; denies sequential duplicate discharge. Four synthetic regression methods added and existing workflow fixture adapted. Static review only; no new test execution claimed. Clinical readiness policy unchanged.

## Actual observed CI

- exerateanalytical/resuseable-emr-ehr-hie-features PR #44: failed; 260 tests: 231 passed, 16 failures, 13 errors, 0 skipped — [evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48158691583/job/147805000421)
- exerateanalytical/resuseable-emr-ehr-hie-features PR #44: passed; 22 module suites; eight fixture packs also passed in run — [evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48158691718/job/147804998681)
- exerateanalytical/resuseable-emr-ehr-hie-features PR #44: passed; security guardrails — [evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48158691583/job/147805000656)
- exerateanalytical/resuseable-emr-ehr-hie-features PR #44: skipped; multi-DB integration — [evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48158691583/job/147807340844)
- exerateanalytical/resuseable-emr-ehr-hie-features PR #44: skipped; container — [evidence](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48158691583/job/147807339871)
- Opesware-Technologies/ohn PR #217: passed; postgres component proof — [evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901)
- Opesware-Technologies/ohn PR #217: failed; full CI — [evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091)
- Opesware-Technologies/ohn PR #218: failed; secret scan, dependency audit, typecheck; unit/container skipped — [evidence](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930)
- opeshealthsystems/medisentria PR #1: passed; PostgreSQL component proof — [evidence](https://github.com/opeshealthsystems/medisentria/actions/runs/48069396896/job/147487888709)
- opeshealthsystems/medifinia PR #1: passed; PostgreSQL component proof — [evidence](https://github.com/opeshealthsystems/medifinia/actions/runs/48069489846/job/147488211824)
New revision runs: [48169882122](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48169882122) in_progress/pending; [48169882049](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48169882049) in_progress/pending.

## Open blockers

- Clinical discharge readiness authority/policy integration still absent; do not impose unapproved billing-clearance as a clinical discharge condition.
- DB-level concurrency/locking and HTTP/transaction/audit integration evidence remain outstanding; repeated sequential discharge rejected only.
- FHIR R4 schema resource missing; tenant context regressions; blood bank compatibility; Java 25 ArchUnit compatibility; settlement signed-payload binding/concurrency remain open.
- OHN historical credential findings owner-led review/rotation; dependency audit and typecheck failures; no secret values retrieved in this run.
- Complete applications, national load, disaster recovery, institutional approvals remain unverified.

All eight release gates OPEN. No application branch changes, merge, deployment or credential rotation. Component proofs do not establish production acceptance.
