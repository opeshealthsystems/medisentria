# HealthCore reuse review for the 30 remaining modules (2026-12-09)

Method: for each remaining module I read the master reuse candidates, listed the upstream starter classes and read their public methods and key algorithms (not every line). Upstream starters are small (2 to 5 Java classes each), bound to JPA entities and Liquibase, and several hard-code clinical or storage rules that the MEDISENTRIA master forbids. Decisions below are binding for the helpers: do NOT copy upstream code into the product; adapt only what is stated.

| Module | Upstream candidate | Decision | Reason |
|---|---|---|---|
| MS-14 Cold chain | biomedical-coldchain | EXCLUDE code, keep as reference | Hard-codes a universal 2 to 8 C rule, freeze limit and automatic quarantine; master says no universal temperature rule and no automatic release. Thresholds must be approved per product. |
| MS-12 Vaccination campaigns | programs-immunization | EXCLUDE | Hard-codes the WHO EPI schedule; MS-11 already holds an approved, governed schedule. Reuse MS-11, not upstream. |
| MS-13, MS-23 Vaccine safety, pharmacovigilance | none (OHN-56) | NATIVE | No upstream class. |
| MS-15 to MS-18, MS-28 Programmes | programs-immunization (UNAIDS cascade maths) | NATIVE, concept reference | Cascade maths is a reference for governed indicators (MS-33); do not hard-code clinical rules. Build one shared governed programme engine. |
| MS-19, MS-20, MS-21 Maternal, child, CHW | chw-homecare (iCCM triage) | EXCLUDE | Hard-coded paediatric triage algorithm is clinical decision content; must be governed configuration (MS-35), not code. |
| MS-24, MS-25 Mortality, civil registration | crvs-mortuary | ADAPT definitions only | WHO MCCD field list and cause-of-death structure as reference data; custody and registration workflows are native. |
| MS-27 Medical commodities | pharmacy-inventory | ADAPT concept | First-expiry-first-out ordering and stock-health horizon as pure rules; ledger is native and append-only. |
| MS-32 Research | deidentification-research | ADAPT rules only | The Safe Harbor identifier list becomes a pure disclosure rule; cohort export approval follows the existing export engine. |
| MS-29 Geospatial | none | NATIVE | Use approved administrative geography; no precise residential pins. |
| MS-30 Forecasting | analytics (KPIs only) | NATIVE | Approved models only; interface stays stack-neutral. |
| MS-22 AMR | lis-diagnostics | NATIVE | Two small classes bound to upstream entities. |
| MS-02 Population | none | NATIVE | New denominator registry. |
| CORE-02, CORE-13 Tenant lifecycle, entitlements | tenant-governance | ADAPT concepts only | Facility lifecycle states, feature flags and kill switch are good concepts; 546 lines bound to JPA, so re-implement on JDBC with forced RLS. |
| CORE-04 Health worker registry | workforce-roster | ADAPT concept | Credential compliance audit idea; implement natively with verified credentials and no personal identifiers beyond need. |
| CORE-05 Patient identity | mpi | ALREADY USED | FellegiSunterMatcher integrated (MS-11). Patient master stays an adapter to the national MPI (OHN owns it). |
| CORE-08 Consent | consent | EXCLUDE | OHN owns consent authority; build an adapter and local cache only. |
| CORE-21, CORE-22, CORE-23, CORE-24 | none useful | NATIVE | Operations modules; use platform patterns. |

## Retrospective on modules already built
Native implementations were chosen for workflows (CORE-10), forms (CORE-11), notifications (CORE-12), documents (CORE-14), developer portal (CORE-15), exchanges (CORE-16), laboratory (MS-09) and indicators (MS-33). HealthCore integration-ops, api-product, lis-diagnostics and analytics offer similar concepts but are JPA-bound and smaller than what the master requires; no rework is recommended. The Dhis2PushClient stays excluded until the real DHIS2 contract exists.
