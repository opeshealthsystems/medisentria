# National SaaS engineering register v3.54

Date: 2026-12-08. Linked cumulative history: 54 runs, baseline [v3.52](../v3.52/NATIONAL_SAAS_ENGINEERING_REGISTER_v3.52.md) retains runs 1–52 unchanged. This append-only register adds 53–54; v3.53 was not separately published. Master v3.14.0 remains immutable. No national gate closed.

## CMR-NHP-RUN-053

Repair five confirmed reference workflow test compilation errors; strengthen accounting, reflex orders, scheduling and critical result assertions.

[Draft PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) · [Commit](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/dae21dd38846a4bc39c8f544c35793c94adbea8f)



| Evidence | Status | Job |
|---|---|---|
| Full Maven reactor: 18 quickstart test compilation errors (previous 23) | failed | [147507799456](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507799456) |
| Security guardrails | passed | [147507800032](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507800032) |
| Independent 22-module suites | passed | [147507799799](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147507799799) |
| Life sciences isolated fixture pack | passed | [147509411632](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411632) |
| EHR isolated fixture pack | passed | [147509411665](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411665) |
| Pharmacy isolated fixture pack | passed | [147509411668](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411668) |
| HIE isolated fixture pack | passed | [147509411696](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411696) |
| Diagnostics isolated fixture pack | passed | [147509411719](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411719) |
| EMR isolated fixture pack | passed | [147509411754](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411754) |
| Pharma manufacturing isolated fixture pack | passed | [147509411789](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411789) |
| HIS isolated fixture pack | passed | [147509411832](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078755/job/147509411832) |
| Multi-DB integration | skipped | [147510351621](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147510351621) |
| Hardened image | skipped | [147510351738](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147510351738) |

Limitations:
- Test-only commit. Full reactor failed; no full runtime proof. Previous run could not publish its register; this record is reconstructed from its commit and now-completed CI.



## CMR-NHP-RUN-054

Restore quickstart safety-test compilation against actual Spring GraphQL API and persisted cold-chain telemetry model; strengthen missing/cross-facility scope, quarantine review and no inferred VVM assertions.

[Draft PR #44](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/pull/44) · [Commit](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/commit/8241a66c90bcf5b7f284579a0151a330d25f6e74)

- Compiler log at https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48075078665/job/147507799456 confirms 18 unique error locations; nine targeted by this increment (two incorrect GraphQL imports, four resulting unresolved references, one missing charset import, two stale telemetry setter calls). Remaining nine are not repaired in this run and are not assumed to be the final count.
- The actual telemetry model persists equipmentTag and tempCelsius with facilityId. Biomedical service queries facility+equipment tag and returns VVM_NOT_ASSESSED rather than inferring a stage from temperatures.
- Fixture includes same tag in two facilities, missing scope denial before query, freeze-risk review, in-range reading isolation, missing reading hold and previous context restoration. Mock repository is scoped and unexpected query fails.
- Spring GraphQL standalone setup documents correct imports: https://docs.spring.io/spring-graphql/reference/2.0/standalone-setup.html

| Evidence | Status | Job |
|---|---|---|
| New full Maven build and tests | in_progress | [147547775243](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48086350394/job/147547775243) |
| New 22-module suite | in_progress | [147547775273](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48086350394/job/147547775273) |
| New security guardrails | passed | [147547775410](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48086350394/job/147547775410) |
| New Kotlin mobile check | passed | [147547774407](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features/actions/runs/48086350394/job/147547774407) |
| OHN persistence proof PR #217 | passed | [144921619901](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819123/job/144921619901) |
| OHN #217 secret scan | failed | [144921683199](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683199) |
| OHN #217 npm audit | failed | [144921683820](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921683820) |
| OHN #217 typecheck | failed | [144921776797](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144921776797) |
| OHN #217 container scan | skipped | [144922662927](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922662927) |
| OHN #217 unit tests | skipped | [144922663267](https://github.com/Opesware-Technologies/ohn/actions/runs/47297819091/job/144922663267) |
| OHN #218 secret scan | failed | [144932806660](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932806660) |
| OHN #218 npm audit | failed | [144932807113](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932807113) |
| OHN #218 typecheck | failed | [144932895336](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144932895336) |
| OHN #218 unit tests | skipped | [144933535395](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933535395) |
| OHN #218 container scan | skipped | [144933536157](https://github.com/Opesware-Technologies/ohn/actions/runs/47301174930/job/144933536157) |
| MEDISENTRIA PostgreSQL component | passed | [147487888709](https://github.com/opeshealthsystems/medisentria/actions/runs/48069396896/job/147487888709) |
| MEDIFINIA PostgreSQL component | passed | [147488211824](https://github.com/opeshealthsystems/medifinia/actions/runs/48069489846/job/147488211824) |

Limitations:
- New clinical fixture execution and full compile not yet confirmed; no production behavior modified. Prior full build failed and downstream jobs skipped.
- No private OHN logs or source exported; potential live credentials require owner-led rotation. No dependency changes. Institutional approvals, full application implementation, national load and DR remain open.
- Both product integration branch heads unchanged. Do not interfere with Claude-owned product implementation or IDE terminology programme.

Review new CI result; address remaining independently confirmed quickstart fixture/helper API mismatches or a distinct reviewed safety issue while CI is running. No blind rerun.

## Release gates

- REL-01 — Architecture and source evidence: OPEN
- REL-02 — Clinical and public health governance: OPEN
- REL-03 — Finance and coverage governance: OPEN
- REL-04 — Privacy and legal: OPEN
- REL-05 — Security: OPEN
- REL-06 — Interoperability: OPEN
- REL-07 — Reliability: OPEN
- REL-08 — Implementation completeness: OPEN
