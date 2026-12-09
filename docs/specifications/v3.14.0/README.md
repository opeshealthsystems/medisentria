# MEDISENTRIA — v3.14.0 phased implementation handoff

## Authority and phase

[master.json](master.json) is the immutable authoritative two-product baseline, OPES-CMR-NATIONAL-SAAS-001 v3.14.0 (2026-12-04), SHA-256 `28077a0156bbcd30738975c31fff6b5e410495337d7614fd40ca87b4d952fd30`. Do not edit, replace or reformat it. [product-index.json](product-index.json) is a navigation subset, not a conflicting specification. If they disagree, the master wins; record an ADR and review correction of the derived index. This handoff controls sequencing, not the requirements themselves.

**Current: P0 closeout, with P1 Increment 1 the next implementation increment.** P0 acceptance and P1/P2 exits remain open. Preserve existing MS-05 component work; it is not a complete P2 pass. Review [phased scope](phased-scope.md) before building.

## Specification reconciliation

| Category | IDs | Modules | Top-level scenarios | Disposition |
|---|---|---:|---:|---|
| Shared foundation | CORE-01–CORE-24 | 24 | 94 | All included in product index; 6 next, 18 deferred |
| MEDISENTRIA | MS-01–MS-36 | 36 | 109 | All included; 8 in Increment 2, 28 deferred |
| Other product | MF-01–MF-40 | 40 | 122 | Excluded from MEDISENTRIA index; MEDIFINIA owns implementation |
| Applicable product index | CORE-01–CORE-24 and MS-01–MS-36 | 60 | 203 | Derived navigation |
| Master | All 100 modules | 100 | 325 | Authoritative |

No shared-only module is excluded. The 468 nested legacy v2 acceptance tests are additional requirements, not part of the 325 count. See exact IDs and mapped legacy pages/tests in [scope.json](scope.json). All modules outside the two increments are out of scope for new feature work now; no existing working component or security control is removed.

## Handoff files

| Topic | Document |
|---|---|
| P0–P5, exact scenario IDs, exclusions | [phased-scope.md](phased-scope.md), [scope.json](scope.json) |
| File ownership and source of truth | [coordination.md](coordination.md) |
| Java 25, verified Gradle wrapper, PostgreSQL 18, local tests | [developer-environment.md](developer-environment.md) |
| Open architecture choices | [adr/README.md](adr/README.md) |
| OHN and DHIS2 draft contracts/samples | [contracts/README.md](contracts/README.md) |
| Reuse access/licence/provenance | [reuse-access.md](reuse-access.md) |
| Module DoD, test traceability and gate roles | [acceptance-and-release.md](acceptance-and-release.md), [traceability.csv](traceability.csv) |
| Hosting/data residency and version glossary | [hosting-and-versions.md](hosting-and-versions.md) |

Preserve existing Java 25/Spring Boot 4/PostgreSQL 18 product code, independent migrations, tenant controls and tests. Read [database scope](../../database-scope.md), [reuse evidence](../../reuse.md) and [engineering register v3.52](../../engineering/v3.52/README.md). Registers are historical evidence; this handoff supersedes sequencing only. Use synthetic data only and isolated branches; no merge, deployment or live external endpoint. OHN stays a private API service. All eight release gates remain open.
