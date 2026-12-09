# ADR-001 — MS-30 epidemiological forecasting

Status: PROPOSED, deferred to P4. Owner: analytics lead and architecture integrator; independent clinical/public-health review.

| Option | Benefits | Trade-offs |
|---|---|---|
| Java within product | One runtime and simpler auth, deployment, monitoring and transactions | Model ecosystem may not suit advanced statistical training |
| Separate Python service behind versioned API | Mature statistical/ML ecosystem and independent model scaling | Additional runtime, dependency/SBOM, network, availability, auth and data residency risk |

Proposed: keep authoritative surveillance, case classification, policies, reporting and audit in Java. No MS-30 implementation in Increments 1/2. At P4 prefer an isolated Python worker only if approved model and benchmark evidence justify it; simpler models may remain Java. Use authenticated versioned API with approved purpose-limited aggregate snapshots, no direct clinical DB access, no PHI by default. Store model/data versions, uncertainty, horizon, lineage, reviewer and labelled forecast output; never treat forecast as confirmed outbreak. Reporting continues if model unavailable. Require independent validation, reproducibility, bias/drift checks and approved Cameroon hosting. MS-30-T01–T03 remain open.
