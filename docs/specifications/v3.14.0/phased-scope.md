# Phased scope and exact scenario IDs

Authoritative source: master v3.14.0. Current: **P0 closeout (open)**; P1/Increment 1 next; P2/Increment 2 gated on reviewed foundation evidence. Existing MS-05 backend work is preserved but does not establish phase acceptance.

## Master phases P0–P5

### P0 — Architecture and reuse discovery
- Pin actual repositories and commits for OHN, MEDICURIA, MEDICABRIA, MEDICATRA, HealthCore, Institutional Data Engine, OPES Insure, Core Banking, MERITRA where available.
- Map owner and source contract per module; compare licenses and code, build/test independent starters; identify actual schema migration ownership.
- Confirm 100 module IDs, existing OHN integration paths, Cameroon-only deployment, roles and approval boundaries; create ADRs and backlog.

Original exit: Integrator-approved ownership map, baseline CI/test evidence, compatibility and no-duplicate-authority check; unavailable code stays open.

MEDISENTRIA status: OPEN: owner/integrator review of this handoff, rights, ADRs and evidence.

### P1 — Shared foundation and regression remediation
- CORE identity, tenant, auth, audit, policies, terminology, integration and synthetic tenant fixture.
- Fix OHN-56 broad lab matching, effective revisions, episode definition, truncation/completeness; extend OHN-55 governed programme packs; repair OHN-29 reporting gateways and OHN-30/51/58 authority/settlement distinctions.
- Provision isolated dev stacks; build synthetic cross-tenant and offline replay tests.

Original exit: P0 accepted; tenant isolation, policy approval, outbox/inbox, source corrections and settlement regression tests green.

MEDISENTRIA status: NEXT: Increment 1 only; full phase exit remains open.

### P2 — MEDISENTRIA first vertical slice
- Malaria, IDSR, immunisation, facility report, district response, national dashboard.
- Direct facility portal and MEDICURIA/MEDICABRIA synthetic exchange, lab correction, offline queue, single government reporting route in mock.

Original exit: Approved test fixtures and end-to-end revision-aware notifications, vaccination dedupe, completeness and receipt tests.

MEDISENTRIA status: DEFERRED UNTIL P1 REVIEW: Increment 2 is a bounded slice, not all P2 obligations.

### P3 — MEDIFINIA first vertical slice
- Beneficiary linkage, eligibility, benefit reservation, provider contracts/tariffs, claim submission/adjudication, payables, ledger and settlement reconciliation.
- Approved synthetic payer/operator/treasury mocks; denial appeal and emergency care exceptions.

Original exit: Atomic last-benefit test, balanced postings, duplicate payment timeout/reversal and scope tests pass.

MEDISENTRIA status: OTHER PRODUCT: MEDIFINIA owns this phase.

### P4 — Expand full module catalogue
- Add remaining governed public health programme packs, campaigns, One Health and analytics.
- Add funds, risk pooling, grants, capitation, SHA, financial protection, forecasting and regulatory reporting.
- Implement module-specific page forms, schemas, operation permissions and tests; retain v2 mapped details.

Original exit: All 100 capabilities and detailed page requirements traced to implemented endpoints and executed tests; exceptions documented.

MEDISENTRIA status: DEFERRED: full catalogue expansion, including MS-30.

### P5 — National infrastructure and acceptance
- Cameroon hosting/DR design, reproducible IaC, signed CI/CD, migration, load and chaos tests, support and operational runbooks.
- Partner conformance and authority approval gates; synthetic-to-authorised pilot cutover only when signed.

Original exit: No unresolved release blocker; independent clinical/finance/privacy/security signoff, approved hosting, actual integration certification, tested disaster recovery and production readiness report.

MEDISENTRIA status: OPEN/DEFERRED: national infrastructure, scale, DR and institutional approval.

## Increment 1 — P1, 6 modules / 21 top-level scenarios

| ID | Capability | Exact top-level acceptance scenario IDs | Mapped legacy page tests | Status |
|---|---|---|---:|---|
| CORE-01 | National administrative geography | CORE-01-T01, CORE-01-T02, CORE-01-T03 | 0 | OPEN |
| CORE-03 | Facility registration and verification | CORE-03-T01, CORE-03-T02, CORE-03-T03, G20-T01 | 3 | OPEN |
| CORE-06 | Authentication and identity | CORE-06-T01, CORE-06-T02, CORE-06-T03, G22-T01 | 0 | OPEN |
| CORE-07 | RBAC ABAC and delegation | CORE-07-T01, CORE-07-T02, CORE-07-T03 | 0 | OPEN |
| CORE-09 | Terminology and institutional data | CORE-09-T01, CORE-09-T02, CORE-09-T03, G14-T01 | 3 | OPEN |
| CORE-17 | Audit and provenance | CORE-17-T01, CORE-17-T02, CORE-17-T03 | 3 | OPEN |

## Increment 2 — P2, 8 modules / 25 top-level scenarios

| ID | Capability | Exact top-level acceptance scenario IDs | Mapped legacy page tests | Status |
|---|---|---|---:|---|
| MS-03 | Disease surveillance engine | MS-03-T01, MS-03-T02, MS-03-T03, G15-T01 | 3 | OPEN |
| MS-04 | Notifiable disease management | MS-04-T01, MS-04-T02, MS-04-T03 | 6 | OPEN |
| MS-05 | Disease case and episode registry | MS-05-T01, MS-05-T02, MS-05-T03 | 15 | OPEN |
| MS-10 | Malaria programme | MS-10-T01, MS-10-T02, MS-10-T03 | 24 | OPEN |
| MS-11 | Immunisation and vaccination | MS-11-T01, MS-11-T02, MS-11-T03 | 3 | OPEN |
| MS-01 | National public health dashboard | MS-01-T01, MS-01-T02, MS-01-T03 | 6 | OPEN |
| MS-34 | DHIS2 and government reporting | MS-34-T01, MS-34-T02, MS-34-T03 | 12 | OPEN |
| MS-36 | Facility surveillance performance | MS-36-T01, MS-36-T02, MS-36-T03 | 12 | OPEN |

Facility reporting is interpreted from the actual legacy mapping: MAL-F-P14 (facility malaria report/correction) and SUR-F-P10 (routine IDSR, zero and missing reporting) map to MS-34. MS-36 covers facility performance, completeness and timeliness. Include both only for synthetic local/facility reporting and mock adapter/receipt reconciliation. Real DHIS2/government endpoints and national MS-34 acceptance are excluded. Generic CORE-18 reporting engine remains deferred; narrowly scoped report ports may be used. This interpretation is subject to integrator review.

G14-T01, G15-T01, G20-T01 and G22-T01 involve additional modules or external/cross-product criteria. Execute the scoped portions and approved mock contracts but mark the full original scenario PARTIAL/BLOCKED until every original criterion is independently evidenced. Never delete or weaken the scenario.

## Exact exclusions and reconciliation

| Category | Exact module IDs | Count | Scenario count | Treatment |
|---|---|---:|---:|---|
| Increment 1 | CORE-01, CORE-03, CORE-06, CORE-07, CORE-09, CORE-17 | 6 | 21 | Next |
| Increment 2 | MS-03, MS-04, MS-05, MS-10, MS-11, MS-01, MS-34, MS-36 | 8 | 25 | Later, gated |
| Deferred shared | CORE-02, CORE-04, CORE-05, CORE-08, CORE-10, CORE-11, CORE-12, CORE-13, CORE-14, CORE-15, CORE-16, CORE-18, CORE-19, CORE-20, CORE-21, CORE-22, CORE-23, CORE-24 | 18 | 73 | Included in index; not in increments |
| Deferred MEDISENTRIA | MS-02, MS-06, MS-07, MS-08, MS-09, MS-12, MS-13, MS-14, MS-15, MS-16, MS-17, MS-18, MS-19, MS-20, MS-21, MS-22, MS-23, MS-24, MS-25, MS-26, MS-27, MS-28, MS-29, MS-30, MS-31, MS-32, MS-33, MS-35 | 28 | 84 | Included in index; not in increments |
| MEDIFINIA-only | MF-01–MF-40, all consecutive IDs | 40 | 122 | Excluded from index; other-product ownership |
| Total | 100 master modules | 100 | 325 | 60 applicable/203 scenarios; 14 staged/46 scenarios; 46 applicable deferred/157 scenarios |

Everything else is out of scope for new implementation. Retain all existing functionality, tests and security constraints. If a prerequisite cannot be met through a narrow approved fixture or port, record a blocker and request scoped amendment. No silent expansion.

## Legacy requirements

[scope.json](scope.json) includes exact legacy page IDs and mapped page-test IDs for each selected module, and relevant cross-module workflow IDs with deferred pages. These are additional obligations outside the top-level 325 count. Retain the master's forms, role rules, page states, workflows and BASE-* or cross-cutting constraints; preserve the original scenario and mark dependencies open when deferred. Partial workflow evidence is not a full pass.
