# Definition of done and release evidence

For **each of the 14 scoped modules**: map real source, schema, API, UI and authorization to its module ID; execute every original applicable scenario and mapped legacy test (including failure, replay, denial and transaction cases as required); record test class/method, exact implementation commit and actual CI run/job in [traceability.csv](traceability.csv). Record status OPEN, PENDING, SKIPPED, FAILED, PARTIAL, BLOCKED or PASSED separately. A passing build, mock, fixture or component proof does not prove full module acceptance. Review provenance, security, migration ownership, bilingual accessibility and operational behavior. Obtain accountable domain review. No disabled tests or fake evidence.

| Increment | Module | Specific completion focus from master | Reviewer role (proposed) |
|---|---|---|---|
| 1 | CORE-01 | Reject orphaned parents and overlapping effective versions; no country switching; retain previous boundaries for historical reporting | Foundation/registry lead |
| 1 | CORE-03 | No invented national ID or parallel official registry; unverified facility cannot send official reports | Foundation/registry lead |
| 1 | CORE-06 | Verify issuer audience signature and expiry; no trusted client-supplied scope; step-up for high risk | Security/assurance lead |
| 1 | CORE-07 | Deny by default; hierarchy is not access grant; no self-approval or implicit national PHI access | Security/assurance lead |
| 1 | CORE-09 | Reject missing code system or WHO ICD-10 conflation with ICD-10-CM; no inferred LOINC; historic version retained | Institutional Data Engine lead |
| 1 | CORE-17 | Append-only and independently retained; no raw PHI in general logs; audit unavailability fails restricted operations safely | Security/assurance lead |
| 2 | MS-03 | No broad positive lab match; no autonomous diagnosis; retractions recalculate projections | Public-health product and clinical governance lead |
| 2 | MS-04 | Urgent fallback when offline; no double submission through facility and OHN; missing receipt is not success | Public-health product and clinical governance lead |
| 2 | MS-05 | Episode not simply patient-week; uncertain matches reviewed; correction never overwrites evidence | Public-health product and clinical governance lead |
| 2 | MS-10 | No treatment dose defaults or invented case definitions; confirmed counts sourced from shared episode engine | Public-health product and clinical governance lead |
| 2 | MS-11 | Never invent schedule or count duplicate dose; unknown history explicit | Public-health product and clinical governance lead |
| 2 | MS-01 | Aggregate by default; small-cell and differencing controls; stale incomplete feeds visible | Public-health product and clinical governance lead |
| 2 | MS-34 | HTTP 2xx alone not acceptance; single reporting route; reject incomplete official totals | Reporting/integration owner |
| 2 | MS-36 | Do not confuse no report with zero cases; compare eligible reporters only | Public-health product and clinical governance lead |

The CSV has 46 top-level scenario rows and 90 legacy page test rows, all OPEN with unverified evidence fields empty. Existing MS-05 persistence, RLS, restricted runtime and HTTP tests plus prior product CI are candidate component evidence; map exact assertions without promoting incomplete scenarios. Preserve prior verified behavior.

## Release gates — all OPEN, 0/8 passed

Roles below are proposed assignments, not approvals or claims that individuals accepted responsibility. Repository owner must nominate accountable people. External approval is not supplied by an agent.

| Gate | Status | Evidence supplier / accountable role | Required evidence from master |
|---|---|---|---|
| REL-01 — Architecture and source evidence | OPEN | Architecture integrator; repository owners and IP/legal reviewer | Actual repository revisions, permission and data-owner map, compatibility checks and reviewed ADRs. |
| REL-02 — Clinical and public health governance | OPEN | Public-health programme owner and independent clinical governance; designated health authority | Approved case definitions, programme rules, vaccine schedule, reporting calendar and clinical validation; synthetic packs barred. |
| REL-03 — Finance and coverage governance | OPEN | MEDIFINIA finance lead, payer/CSU/treasury owners and independent finance reviewer | Authorised CSU/payer scheme rules, contracts/tariffs, ledger posting matrix, audited controls and operator/treasury agreements. |
| REL-04 — Privacy and legal | OPEN | Cameroon-qualified legal counsel and privacy/DPO lead; participating data controllers/processors | Cameroon-specific legal review, controller/processor roles, lawful purpose, disclosure, data retention and signed agreements. |
| REL-05 — Security | OPEN | Security lead and independent assurance reviewer; credential owners | Tenant isolation, threat model, penetration test, supply chain, incident response, key custody and signed release evidence. |
| REL-06 — Interoperability | OPEN | Integration lead, OHN owner and authorized DHIS2/government recipient | Authorised endpoint details, mapping, credentials, conformance and verified government receipt/correction handling. |
| REL-07 — Reliability | OPEN | Infrastructure/SRE lead, approved Cameroon hosting/DR provider and independent DR reviewer | Measured national load, cost and headroom, DR failover, restore, network interruption and source continuity evidence. |
| REL-08 — Implementation completeness | OPEN | MEDISENTRIA product lead, QA lead and integrator; independent domain reviewers | All module/page/API/form/RBAC/schema/event requirements mapped to actual code and executed tests; all P0 closed, P1 risk acceptance documented. |

REL-03 remains open even though the other product is excluded; cross-product financial boundaries require the relevant owners' evidence. P0–P5 exits and national release gates are different. No live data, clinical/government approval, complete applications, national load or DR evidence is assumed.
