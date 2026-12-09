# First product slice

Requirements baseline OPES-CMR-NATIONAL-SAAS-001 v3.14.0, product module MS-05. This is an intentionally limited product implementation, not a replacement specification.

- Java 25 and Spring Boot 4.0.0 match the pinned HealthCore BOM; Gradle 9.2.1 is a bootstrap choice (wrapper checksum, dependency locking, patch/security review remain outstanding).
- PostgreSQL 18 and Flyway own this new schema. No HealthCore Liquibase migrations run against these tables.
- Explicit tenant and facility predicates; actor from signed JWT. Real issuer, membership revocation, RLS, separate restricted DB runtime role, audit integration, security testing and onboarding remain required.
- No private OHN source, credentials, live records, live integration or government approval. Use authenticated API/contract adapters only after verification. No automatic source fetch at runtime.
- Upstream HealthCore PR 44 pinned 3261fcca05fa1f0053f595788e1d7caf7a70b1e4: selected rules adapted as documented in docs/reuse.md. The upstream 22-module workflow passed, full build failed; database proof is not a product release gate.
- Full product specification and historical master/register are preserved in the existing local handoff, not replaced by this slice.
- All eight production release gates OPEN. CI execution pending; no claims of passed tests until observed.
