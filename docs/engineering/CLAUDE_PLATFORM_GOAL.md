# Claude execution goal: HealthCore first, then a functional MEDISENTRIA
Date: 2026-12-08
Owner instruction: integrate and make proper use of reusable HealthCore code before proceeding, to avoid duplicate work. Then consolidate available modules into one functional platform.

## Authority and scope
This is an implementation goal, not another architecture exercise. It amends the earlier "Increment 1 only" task limit for staged MEDISENTRIA implementation after the hard reuse gate below. Preserve the immutable master and all acceptance criteria. master.json is authoritative; product-index.json indexes the 60 MEDISENTRIA/shared modules and 203 scenarios. The other 40 master modules belong to MEDIFINIA and are not this assignment.
Read CLAUDE.md, docs/ui-ux/, v3.14.0 scope.json and mapped legacy requirements. Do not silently delete conflicting obligations. Record necessary scoped deviations with evidence.
Baseline inspected: build/claude-increment-1 at 67673e5213f730f5fd28f8a415664722b8a5682e, draft PR #2. Fetch current heads before working; preserve newer work. That baseline is not proof of release acceptance.

## Goal and non-negotiable sequence
1. Inventory and integrate useful HealthCore implementation.
2. Prove it is used and compatible in MEDISENTRIA. Close the hard gate below.
3. Finish foundation integration, then deliver the first working surveillance/programme/reporting slice.
4. Expand the remaining MEDISENTRIA catalogue by tested dependency groups.
Do not start new disease/programme modules while step 2 is incomplete. Existing code may be inspected and regression-tested during the gate. Fix blockers directly where authorized; do not spend time rebuilding reusable capabilities.

## Hard gate HC-READY: all conditions required before new module work
- Inspect the actual HealthCore checkout (exerateanalytical/resuseable-emr-ehr-hie-features), record exact commit and source paths, compare its current changes with the pinned revision already reused, and check existing upstream fixes. Do not assume a cloned SDK is integrated.
- Map every candidate needed by the first vertical slice to REUSE, ADAPT, or EXCLUDE, with source path, destination, reason, runtime caller, licence/provenance and test. Evaluate identity/context helpers, audit/redaction, terminology/ValueSet, FHIR/HL7 mapping, consent, validation, interoperability, and workflow/CDSS helpers only where they actually exist. No invented capabilities or blanket dependency import.
- Inspect and extend docs/engineering/healthcore-reuse-inventory.md and healthcore-integration-notes.md. Existing reuse is limited: redaction converter copied; audit-chain and code-system approaches adapted. Do not report the entire SDK as integrated.
- Every selected REUSE/ADAPT item needed for this slice is wired into an actual service/API workflow; no unused dependency, demonstration-only call or parallel duplicate implementation. An exclusion must state how the needed function is supplied or why it is not required. Do not exclude a necessary capability merely to declare the gate passed.
- Keep Flyway as sole migration owner; preserve JDBC, forced RLS, transaction-bound tenant context, existing migrations and tests. A facility identifier is not authorization. Never import conflicting JPA/Liquibase auto-configuration.
- Preserve explicit code-system identity, version and edition; WHO ICD-10 and ICD-10-CM are distinct. No default-to-LOINC import, invented mappings, dropped expansion metadata, or claiming a hash is an electronic signature. Fix and test any selected importer before use, including nested/paginated expansions, designations and inactive concepts when required by its contract.
- Run selected upstream component tests AND MEDISENTRIA adapter/unit/integration tests. Exercise actual HTTP requests against the application and PostgreSQL using synthetic fixtures; prove runtime use, tenant isolation, denial, redaction, validation and failure handling. Mock only genuine external systems. A mocked browser API does not establish integration.
- Provide a reproducible start/test command, seeded synthetic tenant and a browser-to-real-API-to-database smoke flow, including restart/readback where data is persisted. Do not add a security bypass for testing.
- Commit the integration and attach exact CI run/job links for that SHA. Failed, skipped and pending checks remain distinct. Produce docs/engineering/healthcore-readiness.md with each condition, evidence and PASS/BLOCKED.
- HC-READY may be PASS only when all selected capabilities are integrated, used and verified. If a required upstream dependency or contract cannot be obtained, mark BLOCKED and give the smallest actionable blocker. Do not advance to new module implementation or pretend mocks establish a real partner integration.
Once the evidence satisfies HC-READY, proceed without another routine confirmation. This is an engineering progression gate, not national release authorization.

## Consolidation and ownership
Fetch and inventory branches/PRs before pulling modules. Compare their code, provenance, dependencies, tests and migrations against the latest working baseline. Classify usable, duplicate, obsolete or conflicting implementations. Pull only selected, relevant work; do not blindly merge branches or replace the application.
Use build/claude-platform-integration or another build/** branch so CI runs. Integrate selected commits into that working branch with forward-only commits and recorded source SHAs. Preserve PR #2 and existing passing tests. Reconcile migrations before running them; never rewrite already applied migrations. Recheck upstream heads before every push.
This assignment permits consolidation inside the working branch. Do not merge PRs into main or build/first-product-slice, force-push, deploy, or alter protected checks. Present the consolidated tested PR for integration review. Coordinate overlapping boundary, security, build and migration files through the ownership record.

## Delivery order after HC-READY
Implement complete vertical workflows, not disconnected pages. Before each group, map its exact master scenarios and legacy page tests to endpoints, UI, permissions and fixtures. Implement required prerequisites first; dependency evidence outranks the illustrative order.

### A. Finish the foundation
CORE-01, CORE-03, CORE-06, CORE-07, CORE-09, CORE-17.
Close the current gaps: real development/test OIDC flow instead of token-paste-only access; scoped server capabilities; real-API browser tests; facility review and activation; terminology release usage; audit/denial verification.
Add the minimum required CORE-02 tenant lifecycle and CORE-24 bilingual configuration before multi-tenant onboarding. Implement CORE-04/05/08/16 prerequisites where health-worker, patient linkage, consent and exchange require them; use explicit adapters for external authorities rather than inventing an MPI or consent authority.
Identity credentials and secrets stay outside source control. Keep the existing React/Vite frontend, Java/PostgreSQL backend and migration architecture. No wholesale Next.js rewrite or Kafka/ClickHouse/Kong rollout merely to match a target-stack list.

### B. First usable surveillance slice
MS-03 -> MS-04 -> MS-05 -> MS-10 -> MS-11 -> MS-34 -> MS-36 -> MS-01.
Preserve and integrate existing MS-05 code. Build cases/episodes, notification and review, malaria workflows, vaccination records/deduplication, facility reports/corrections, completeness/timeliness and a national dashboard fed by those same records.
MS-34 starts with a documented mock government reporting adapter and receipt reconciliation; real DHIS2 acceptance remains blocked until the real contract and conformance evidence exist.
Deliver this executable synthetic journey: facility records a case -> validates a case definition -> submits a notification -> district reviews/responds -> result or case correction is applied -> programme totals/report revision update -> district/national dashboard updates within the documented freshness window -> reporting adapter returns a receipt -> audit shows the whole chain.
Also demonstrate vaccination duplicate handling, a zero report versus a missing report, a rejected submission, a timeout/retry without duplicates, and cross-tenant denial. Offline replay must be tested through CORE-19 when claimed; do not label an online-only flow offline-ready.
Build MS-01 after its source flows work. Show scope/date/disease filters, actionable queues, provenance, freshness, completeness and drilldowns. Missing information must not render as zero; no decorative invented totals.

### C. Reusable platform and response capabilities
Complete CORE-10, CORE-11, CORE-12, CORE-14, CORE-15, CORE-16, CORE-18, CORE-19, CORE-20; reuse HealthCore where validated.
Then MS-35 case definitions/configuration, MS-09 laboratory surveillance, MS-06 detection, MS-07 response, MS-08 contact tracing, MS-29 geospatial epidemiology, MS-33 indicators, MS-31 emergency coordination. Move a prerequisite earlier if group B needs it; do not substitute hardcoded clinical rules for governed configuration.
Test corrections/retractions, deduplication, outbox/inbox retries, recipient permissions, audit and reporting consequences.

### D. Remaining governed programme groups
- Vaccination operations: MS-12, MS-13, MS-14.
- Communicable disease programmes: MS-15, MS-16, MS-17.
- Population/longitudinal programmes: MS-02, MS-18, MS-19, MS-20, MS-21, MS-24, MS-25.
- Safety, environment and supply: MS-22, MS-23, MS-26, MS-27, MS-28.
- Research and forecasting: MS-32, MS-30.
For each, implement the master's actual forms, fields, reports, state transitions and permissions. Reuse shared engines instead of cloning modules. Forecasting must document its model/version, inputs, uncertainty, validation and monitoring. Keep its interface stack-neutral until an ADR resolves whether Java is sufficient or a Python service is justified; do not claim an unvalidated forecast as clinical/public-health guidance.

### E. Operational completion
Complete CORE-13 entitlements, CORE-21 monitoring, CORE-22 support, CORE-23 backup/restore, and any remaining foundation obligations. Pull necessary observability and recovery prerequisites into earlier groups rather than leaving all operational work to the end.
Prove restoration, upgrade/migration behaviour, tenant separation, accessibility, performance and failure recovery at declared test scale. Do not equate small fixtures with national capacity.

## UI and integration quality bar, every group
Use docs/ui-ux/ routes and colour tokens, grouped capability-filtered sidebar, shared components, Lucide icons, EN/FR, responsive layouts and keyboard-accessible navigation. No internal module/screen codes in visible URLs or labels. Add routes only when working.
Include complete forms with validation, loading/error/empty/forbidden states, retry-safe writes, record details, search/filter/pagination, status transitions, scoped exports and print layouts where specified. Enforce permissions and resource scopes on the server; hiding controls is not authorization.
OHN is secured API integration only: no OHN private source import. Reuse HealthCore locally; do not duplicate OHN-owned identity/consent/exchange authorities. Exercise synthetic contracts and label unverified real partners honestly.
No real patient data, live financial operations, deployment or weakened checks. All eight release gates remain OPEN unless their actual owners accept the required evidence.

## Completion and reporting
Maintain docs/engineering/platform-integration-status.md: group, module, scenario IDs, source commit, implemented paths, tests, exact CI job, known gaps and next action. State UNSTARTED, IN_PROGRESS, BLOCKED, VERIFIED explicitly. A module is VERIFIED only against all applicable original and mapped legacy requirements; partial implementation is PARTIAL, never complete.
Every delivery must include actual UI screenshots (desktop/mobile, EN/FR), reproducible synthetic demo, real-API browser evidence, migrations tested against PostgreSQL, passing regressions, and the exact pushed SHA. Mock-only evidence must say so.
Do not stop at planning, scaffolding, green unit tests or a static dashboard. Finish each runnable slice and continue to the next authorized group once its dependencies and checks pass. A genuine external blocker may stop its dependent work; after HC-READY, continue independent authorized work.
Final goal: one installable, coherent MEDISENTRIA platform with all applicable capabilities traced to implementation and tests. National production readiness is a separate claim requiring the eight release gates.

## Exact scenario inventory from product-index.json
Use original scenario texts from master.json and mapped legacy tests from scope.json. The rows below are identifiers, not substitute acceptance criteria. Cross-product/external criteria remain PARTIAL/BLOCKED until fully evidenced.

| Module | Capability | Exact scenario IDs |
|---|---|---|
| CORE-01 | National administrative geography | CORE-01-T01, CORE-01-T02, CORE-01-T03 |
| CORE-02 | Organisation and tenant lifecycle | CORE-02-T01, CORE-02-T02, CORE-02-T03 |
| CORE-03 | Facility registration and verification | CORE-03-T01, CORE-03-T02, CORE-03-T03 |
| CORE-04 | Health worker registry | CORE-04-T01, CORE-04-T02, CORE-04-T03 |
| CORE-05 | Patient identity and MPI | CORE-05-T01, CORE-05-T02, CORE-05-T03 |
| CORE-06 | Authentication and identity | CORE-06-T01, CORE-06-T02, CORE-06-T03 |
| CORE-07 | RBAC ABAC and delegation | CORE-07-T01, CORE-07-T02, CORE-07-T03 |
| CORE-08 | Consent and information governance | CORE-08-T01, CORE-08-T02, CORE-08-T03 |
| CORE-09 | Terminology and institutional data | CORE-09-T01, CORE-09-T02, CORE-09-T03 |
| CORE-10 | Workflow engine | CORE-10-T01, CORE-10-T02, CORE-10-T03 |
| CORE-11 | Forms and questionnaire engine | CORE-11-T01, CORE-11-T02, CORE-11-T03 |
| CORE-12 | Notifications and communication | CORE-12-T01, CORE-12-T02, CORE-12-T03 |
| CORE-13 | Subscription licensing and entitlements | CORE-13-T01, CORE-13-T02, CORE-13-T03 |
| CORE-14 | Document management | CORE-14-T01, CORE-14-T02, CORE-14-T03 |
| CORE-15 | API and developer portal | CORE-15-T01, CORE-15-T02, CORE-15-T03 |
| CORE-16 | Integration and synchronisation | CORE-16-T01, CORE-16-T02, CORE-16-T03 |
| CORE-17 | Audit and provenance | CORE-17-T01, CORE-17-T02, CORE-17-T03 |
| CORE-18 | Reporting and export engine | CORE-18-T01, CORE-18-T02, CORE-18-T03 |
| CORE-19 | Offline operations | CORE-19-T01, CORE-19-T02, CORE-19-T03 |
| CORE-20 | Data quality management | CORE-20-T01, CORE-20-T02, CORE-20-T03 |
| CORE-21 | System monitoring and administration | CORE-21-T01, CORE-21-T02, CORE-21-T03 |
| CORE-22 | Support and incident management | CORE-22-T01, CORE-22-T02, CORE-22-T03 |
| CORE-23 | Backup and disaster recovery | CORE-23-T01, CORE-23-T02, CORE-23-T03 |
| CORE-24 | Bilingual Cameroon configuration | CORE-24-T01, CORE-24-T02, CORE-24-T03 |
| MS-01 | National public health dashboard | MS-01-T01, MS-01-T02, MS-01-T03 |
| MS-02 | Population and demographic intelligence | MS-02-T01, MS-02-T02, MS-02-T03 |
| MS-03 | Disease surveillance engine | MS-03-T01, MS-03-T02, MS-03-T03 |
| MS-04 | Notifiable disease management | MS-04-T01, MS-04-T02, MS-04-T03 |
| MS-05 | Disease case and episode registry | MS-05-T01, MS-05-T02, MS-05-T03 |
| MS-06 | Outbreak detection | MS-06-T01, MS-06-T02, MS-06-T03 |
| MS-07 | Outbreak investigation and response | MS-07-T01, MS-07-T02, MS-07-T03 |
| MS-08 | Contact tracing | MS-08-T01, MS-08-T02, MS-08-T03 |
| MS-09 | Laboratory surveillance | MS-09-T01, MS-09-T02, MS-09-T03 |
| MS-10 | Malaria programme | MS-10-T01, MS-10-T02, MS-10-T03 |
| MS-11 | Immunisation and vaccination | MS-11-T01, MS-11-T02, MS-11-T03 |
| MS-12 | Vaccination campaigns | MS-12-T01, MS-12-T02, MS-12-T03 |
| MS-13 | Vaccine safety and adverse events | MS-13-T01, MS-13-T02, MS-13-T03 |
| MS-14 | Cold chain monitoring | MS-14-T01, MS-14-T02, MS-14-T03 |
| MS-15 | HIV/AIDS programme | MS-15-T01, MS-15-T02, MS-15-T03 |
| MS-16 | Tuberculosis programme | MS-16-T01, MS-16-T02, MS-16-T03 |
| MS-17 | Neglected tropical diseases | MS-17-T01, MS-17-T02, MS-17-T03 |
| MS-18 | Noncommunicable diseases | MS-18-T01, MS-18-T02, MS-18-T03 |
| MS-19 | Maternal and neonatal health | MS-19-T01, MS-19-T02, MS-19-T03 |
| MS-20 | Child health and nutrition | MS-20-T01, MS-20-T02, MS-20-T03 |
| MS-21 | Community health workers | MS-21-T01, MS-21-T02, MS-21-T03 |
| MS-22 | Antimicrobial resistance | MS-22-T01, MS-22-T02, MS-22-T03 |
| MS-23 | Pharmacovigilance | MS-23-T01, MS-23-T02, MS-23-T03 |
| MS-24 | Mortality and morbidity surveillance | MS-24-T01, MS-24-T02, MS-24-T03 |
| MS-25 | Civil registration integration | MS-25-T01, MS-25-T02, MS-25-T03 |
| MS-26 | Environmental and One Health surveillance | MS-26-T01, MS-26-T02, MS-26-T03 |
| MS-27 | Medical commodity monitoring | MS-27-T01, MS-27-T02, MS-27-T03 |
| MS-28 | Disease prevention campaigns | MS-28-T01, MS-28-T02, MS-28-T03 |
| MS-29 | Geospatial epidemiology | MS-29-T01, MS-29-T02, MS-29-T03 |
| MS-30 | Epidemiological modelling and forecasting | MS-30-T01, MS-30-T02, MS-30-T03 |
| MS-31 | Public health emergency coordination | MS-31-T01, MS-31-T02, MS-31-T03 |
| MS-32 | Research and programme evaluation | MS-32-T01, MS-32-T02, MS-32-T03 |
| MS-33 | National health indicators | MS-33-T01, MS-33-T02, MS-33-T03 |
| MS-34 | DHIS2 and government reporting | MS-34-T01, MS-34-T02, MS-34-T03 |
| MS-35 | Programme configuration and case definitions | MS-35-T01, MS-35-T02, MS-35-T03 |
| MS-36 | Facility surveillance performance | MS-36-T01, MS-36-T02, MS-36-T03 |

## Amendment 2026-12-08 (owner decision): foundation readiness vs reuse required by later modules
HC-READY is split in two. Recorded in `healthcore-readiness.md`.
1. **HC-READY-FOUNDATION** covers every HealthCore capability the foundation exercises. It is PASS only where the recorded integration evidence supports it. It permits starting group B.
2. **HC-REUSE-LATER** lists capabilities that are approved for reuse but whose only real consumer is a later module. They are **approved, integration pending**; none may be marked integrated until it passes in the consumer's tested change.
   - HealthCore person matching (`FellegiSunterMatcher` phonetic key and scoring) -> consumer: vaccination record deduplication (MS-11).
   - HealthCore offline ordering clock (`HybridLogicalClock`) -> consumer: offline synchronisation (CORE-19).
3. Integration is mandatory in the **same tested change** as the first real consumer. The consuming capability is not complete until its HealthCore integration passes. Do not rebuild these from scratch; do not add demonstration-only calls.
4. Required tests. Vaccination matching: false matches, ambiguous candidates (routed to review, never auto-merged), duplicate submissions, tenant isolation. Offline ordering: clock skew, concurrent records, retries, replay, conflict handling. Ordering alone is not conflict resolution: concurrent edits to the same record must be detected and routed to an explicit resolution rule or review.
5. The synthetic identity provider is test infrastructure only. Production identity configuration, real DHIS2 conformance and all eight national release gates remain open.
