# Hosting and version vocabulary

## Cameroon hosting — decision OPEN

| Environment | Intended boundary | Owner / proposed decision date |
|---|---|---|
| Development | Local synthetic-only workstation in Cameroon where practical; disposable PostgreSQL and mocks. Existing GitHub hosted CI only for synthetic tests, no real records. | DevEx/integrator; 2026-12-15 |
| Staging | Isolated Cameroon-hosted synthetic staging, separate network/database/identities; no live pilot before approval. Provider undecided. | Infrastructure + privacy/security lead; 2026-12-15 or before provisioning |
| Production | Approved physically in-country primary and independent in-country DR; approved backup/object store, keys, telemetry, support, HA and capacity. Provider, sites, control plane and contracts undecided. | Infrastructure/SRE, privacy/legal and institutional owners; proposed architecture decision 2026-12-15, actual release only after all gates |

Dates are proposed decision targets, not scheduled milestones or approvals. If undecided then, record blocker and revised decision date. Verify physical residency of data, replicas/backups, logs, keys, identity/control plane, processor and support access; no unapproved cross-border transfer or external endpoint. REL-04, REL-05, REL-07 remain open.

## Version glossary

| Label | Meaning |
|---|---|
| Spec v3.2.x–v3.14.0 | Historical specification revisions; preserved v3.14.0 is the authoritative requirements baseline. |
| Register v3.15 | Engineering increment 15, first product backend work. |
| Register v3.19 | Increment 19, entitlement-release engineering (MEDIFINIA). |
| Register v3.22 | Increment 22, MEDISENTRIA restricted database runtime. |
| Register v3.24 | Increment 24, independent migration milestone. |
| Register v3.52 | Cumulative engineering history through run 52; not a revised master or app release. |
| P0–P5 / Increment 1–2 | Master phases and scoped delivery increments, independent of register versions. |
| App 0.1.0-SNAPSHOT | Current Gradle artifact version, not production readiness. |

Use explicit spec/register/increment/app/API prefixes. No master or app version changed.
