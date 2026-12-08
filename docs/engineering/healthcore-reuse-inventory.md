# HealthCore reuse inventory (Increment 1)

Source: `exerateanalytical/resuseable-emr-ehr-hie-features`, pinned commit `3261fcca…` (see `third_party/healthcore/PROVENANCE.md` for the full hash, upstream HEAD and licence status).

| Source path (pinned commit) | Destination | Capability | Adaptation | Executed tests |
|---|---|---|---|---|
| `healthcore-security-audit/.../PhiRedactionConverter.java` | `third_party/healthcore` (isolated Gradle module, verbatim, sha256 in PROVENANCE) wired through `src/main/resources/logback-spring.xml` | Redacts tokens, emails, MRNs and phone numbers from application logs | None to source; MEDISENTRIA adds logging config | `PhiRedactionConverterTest` (CI: `gradle check`) |
| healthcore-security-audit hash-chain approach | `foundation/audit/AuditService` | Tamper-evident per-tenant audit chain | Re-implemented for JDBC, forced RLS and advisory locks (not copied) | `AuditServiceIntegrationTest` |
| healthcore-starter-terminology-cdss code-system patterns | `foundation/terminology/CodeSystems` | Code-format validation per code system | Adapted patterns, no JPA | `CodeSystemsTest` |
| JPA/Liquibase modules | Not reused | Incompatible with the JDBC/Flyway/RLS design | n/a | n/a |

Upstream component tests: run by `.github/workflows/healthcore-upstream-tests.yml` (separate workflow; result recorded in the PR, not assumed).

Licence: upstream has no licence file. OPES Health Systems, owner of both HealthCore and MEDISENTRIA, has given permission to reuse it here (stated by the owner, 2026-12-08). A signed notice file is still recommended for the REL-01 release record.
