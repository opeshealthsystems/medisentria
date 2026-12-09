# HealthCore integration: issues, decisions and status

Pinned source: see `third_party/healthcore/PROVENANCE.md`. We reuse selected implementation only. No HealthCore starter or auto-configuration is imported.

| Issue | Decision | Where enforced | Test |
|---|---|---|---|
| Liquibase vs Flyway | Flyway is the sole migration owner. No HealthCore module that brings Liquibase is a dependency. | `build.gradle`, `third_party/healthcore/build.gradle` | `HealthCoreIntegrationGuardTest.liquibaseIsNotOnTheRuntimeClasspath` |
| ICD-10 vs ICD-10-CM conflated | Normaliser not imported. `CodeSystems` keeps them as distinct systems, requires a declared edition, and rejects ICD-10-CM-length codes under WHO ICD-10. The length rule is a heuristic that needs terminology-steward review. | `foundation/terminology/CodeSystems` | `CodeSystemsTest`, `TerminologyServiceIntegrationTest.missingSystemWhoIcd10ConflationAndInferredMappingsAreRejected` |
| ValueSet importer defaults to LOINC, drops version/expansion | Importer not imported. Our import requires an explicit known system, a version, edition, licence and keeps mappings with evidence; releases are append-only. A missing system is rejected, never defaulted. Expansion metadata is not yet modelled: candidate for a later increment. | `TerminologyService.importRelease` | same integration test |
| `FacilityContext` is only an identifier | Not used. Tenant membership comes from the verified token plus an approved, in-date grant; row-level security binds every transaction to the tenant. A facility id never grants access. | `Principal`, `Gate`, `DatabaseScope`, V4–V10 policies | `FoundationHttpSecurityTest`, `AccessServiceIntegrationTest.crossTenantReplayAndConflict` |
| Signature helper only hashes | Not used as a signature. Terminology releases carry a SHA-256 content digest, named and documented as an integrity check. Real signing needs key custody (REL-05) and stays open. | `TerminologyService` | `TerminologyServiceIntegrationTest` |

## Wired into working flows
- `PhiRedactionConverter` (verbatim, isolated module): application logs, via `logback-spring.xml`. Test: `PhiRedactionConverterTest`.
- Audit hash-chain design: re-implemented in `AuditService` (per-tenant chain, tenant-bound).
- Code-system patterns: adapted into `CodeSystems`, used by the terminology import and lookup endpoints.

## Candidates, not wired
FHIR/HL7 mapping, consent, clinical decision support, e-signature, FacilityContext, ValueSet importer, JPA entities and Liquibase changelogs. Each needs adaptation and its own tests before use.
