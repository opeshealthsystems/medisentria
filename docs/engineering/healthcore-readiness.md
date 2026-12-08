# HC-READY: HealthCore readiness gate

Gate defined in `CLAUDE_PLATFORM_GOAL.md`. Branch `build/claude-platform-integration`, evidence SHA `3fc5138` (code and tests; later commits only change documents).
**Overall status: NOT PASSED (BLOCKED on one owner decision, listed at the end).** Nothing below claims more than the evidence shows.

## Evidence links (SHA 3fc5138)
| Check | Result | Run |
|---|---|---|
| Backend: Flyway migrations, 100+ integration tests against PostgreSQL 18 (`First product slice`) | success | [48161476500](https://github.com/opeshealthsystems/medisentria/actions/runs/48161476500) |
| Web: typecheck, 20 unit tests, 45 stubbed browser tests, accessibility scan (`web-ci`) | success | [48161476670](https://github.com/opeshealthsystems/medisentria/actions/runs/48161476670) |
| **Real stack**: browser, built web app, real Spring application, real PostgreSQL 18, synthetic OIDC provider, 5 browser tests, application restart and read-back (`real-stack-smoke`) | success | [48161476870](https://github.com/opeshealthsystems/medisentria/actions/runs/48161476870) |
| Upstream HealthCore component tests (`healthcore-upstream-tests`, last run on the pinned modules) | success, not re-run on this SHA | [48090642134](https://github.com/opeshealthsystems/medisentria/actions/runs/48090642134) |

## Conditions
| # | Condition | Status | Evidence |
|---|---|---|---|
| 1 | Inspect the actual checkout; record commit; compare with the pinned revision; check upstream fixes | **PASS** | Checkout `exerateanalytical/resuseable-emr-ehr-hie-features` at `399ab037…` (2026-11-21). Pinned reuse commit `3261fcca…`. Exactly one upstream commit lies between them (CI/agent workflow). The copied `PhiRedactionConverter` blob is identical at both. The one commit also touches 11 files in `public-health`, `offline-sync`, `mpi` and `terminology-cdss`; none are in the reused set. |
| 2 | Map every candidate for the first slice to REUSE / ADAPT / EXCLUDE with path, destination, reason, caller, provenance, test | **PASS** | Table below and `healthcore-reuse-inventory.md`. |
| 3 | Extend the inventory and integration notes | **PASS** | This commit. |
| 4 | Every selected REUSE/ADAPT item is wired into a real service/API workflow; no unused dependency or demo call | **BLOCKED** | Foundation items are wired (rows 1–3 below). Items whose only caller is a not-yet-built module (rows 4–6) are not wired. See the decision needed. |
| 5 | Flyway sole migration owner; JDBC, forced RLS, existing tests preserved; facility id is not authorisation | **PASS** | No Liquibase or JPA is imported. The real-stack run applies V1–V10 with the dedicated migrator; the runtime login cannot migrate (packaging check in `First product slice`). |
| 6 | Code-system identity, version and edition preserved; ICD-10 vs ICD-10-CM distinct; no default-to-LOINC; no hash called a signature | **PASS** for what exists | `CodeSystems` and `TerminologyServiceIntegrationTest`. The upstream ValueSet importer is **not** used (EXCLUDE, row 7), so its LOINC default and dropped metadata cannot enter. |
| 7 | Upstream component tests AND MEDISENTRIA tests; real HTTP against the application and PostgreSQL; runtime use, isolation, denial, redaction, validation, failure handling | **PASS (partial scope)** | Upstream tests: run 48090642134. Real HTTP: real-stack run (sign-in through OIDC, write, self-approval refused by the server, no-grant user denied, audit chain verified by the server). Tenant isolation, redaction and failure handling are covered by the Java integration tests in the backend run, not by the browser run. |
| 8 | Reproducible start/test command, seeded synthetic tenant, browser-to-API-to-DB smoke including restart/readback, no security bypass | **PASS** | `dev/real-stack.sh`, `dev/synthetic-idp.mjs`, `dev/seed/synthetic-tenant.sql`, `.github/workflows/real-stack-smoke.yml`, `apps/web/e2e-real/real-stack.spec.ts`. Tokens are verified by the application exactly as for any issuer (signature, issuer, audience, expiry, scope). The first grants come from a privileged seed because tenant provisioning (CORE-02) is not built; the test run states this. |
| 9 | Commit and attach exact CI job links; failed, skipped, pending distinct | **PASS** | Links above. Earlier failures this session (wrong preview server wiring, return-to-page bug, a flaky heading-count test) were fixed in later commits and are visible in the run history. |
| 10 | This document with PASS/BLOCKED per condition | **PASS** | This file. |

Real-stack database evidence (from the run): `ACCESS_REQUEST / ALLOW / REQUESTED = 1`, `ACCESS_APPROVE / DENY / SELF_APPROVAL = 1`. Screenshots (desktop EN, mobile FR, denial, audit) are in the run's `real-stack-evidence` artifact.

## Candidate map
| # | Upstream path | Decision | Destination / caller | Reason |
|---|---|---|---|---|
| 1 | `healthcore-security-audit/.../PhiRedactionConverter` | REUSE (verbatim) | `third_party/healthcore`, `logback-spring.xml`; every log line | Wired; `PhiRedactionConverterTest`. |
| 2 | `healthcore-security-audit` audit-chain approach | ADAPT | `foundation/audit/AuditService`; every audited action | JDBC, forced RLS, advisory locks. Verified live by the audit page. |
| 3 | `healthcore-starter-terminology-cdss` code-pattern checks | ADAPT | `foundation/terminology/CodeSystems`; code-set import | `CodeSystemsTest`. |
| 4 | `healthcore-starter-mpi` `FellegiSunterMatcher.phoneticKey` / score (pure Java apart from the entity argument) | ADAPT, **not yet wired** | Future caller: vaccination record deduplication (MS-11) | Needs a MEDISENTRIA record type in place of `PatientAggregateEntity`; no foundation workflow compares people. |
| 5 | `healthcore-starter-offline-sync` `HybridLogicalClock` | ADAPT, **not yet wired** | Future caller: CORE-19 offline replay | No offline workflow exists yet. Online-only flows must not be labelled offline-ready. |
| 6 | `healthcore-starter-public-health` `Dhis2PushClient` / `PublicHealthService` | EXCLUDE for now | MS-34 uses a documented mock government reporting adapter first | Bound to JPA entities, Liquibase and Resilience4j; the real DHIS2 contract is unavailable. Function supplied by the MS-34 port plus mock, then a real adapter once the contract exists. |
| 7 | Terminology ValueSet importer | EXCLUDE | MEDISENTRIA importer in `TerminologyService` | Upstream defaults a missing system to LOINC and drops version/expansion metadata. |
| 8 | `FacilityContext`, `FacilityTenantInterceptor` | EXCLUDE | Tenant and facility come from the verified token; PostgreSQL RLS enforces isolation | A facility id is not tenant membership. |
| 9 | Hash-only e-signature helper | EXCLUDE | Terminology releases carry a SHA-256 digest only, never called a signature | Signing needs key custody (REL-05). |
| 10 | `healthcore-starter-disease-surveillance` (IDSR workflow JSON, outbreak maths over JPA repositories) | ADAPT definitions only, later | MS-03/04/06 use governed configuration, not copied code | JPA-bound; the workflow JSON is a reference for states and roles, not executable. |
| 11 | `healthcore-starter-workflow-engine`, `tenant-governance`, `consent` (`ConsentAndAbacService`), FHIR/HL7 mapping | EXCLUDE for the slice | CORE-10/02/08 and MS-34 decide later | JPA/Liquibase-bound; consent authority must not be duplicated (OHN owns it). |

## Decision needed from the owner (the single blocker)
Rows 4 and 5 are genuine reuse candidates (patient/vaccination deduplication and offline ordering), but their only callers are modules the goal says must not start until this gate passes. Wiring them now would be a demonstration-only call, which the gate forbids.

**Proposed reading (not applied without your confirmation):** HC-READY covers every capability the *foundation* exercises (rows 1–3, 5 and 7–9 of the conditions), and rows 4–5 are pre-approved ADAPT items that must be wired, with tests, in the same commit that introduces their first real caller (MS-11 and CORE-19). Under that reading HC-READY passes and delivery moves to group B.

**Alternative:** exclude rows 4–5 and build vaccination deduplication from scratch. This costs more and duplicates reusable work, against the goal's intent.

## Not claimed
No module beyond Increment 1 is started. Sign-in uses a synthetic provider for test and local use; the real organisation identity provider (for example Keycloak) is still to be configured. All eight release gates remain OPEN.
