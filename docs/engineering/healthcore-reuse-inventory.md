# HealthCore reuse inventory (Increment 1)

Source: `exerateanalytical/resuseable-emr-ehr-hie-features`, pinned commit `3261fcca…` (see `third_party/healthcore/PROVENANCE.md` for the full hash, upstream HEAD and licence status).

| Source path (pinned commit) | Destination | Capability | Adaptation | Executed tests |
|---|---|---|---|---|
| `healthcore-security-audit/.../PhiRedactionConverter.java` | `third_party/healthcore` (isolated Gradle module, verbatim, sha256 in PROVENANCE) wired through `src/main/resources/logback-spring.xml` | Redacts tokens, emails, MRNs and phone numbers from application logs | None to source; MEDISENTRIA adds logging config | `PhiRedactionConverterTest` (CI: `gradle check`) |
| healthcore-security-audit hash-chain approach | `foundation/audit/AuditService` | Tamper-evident per-tenant audit chain | Re-implemented for JDBC, forced RLS and advisory locks (not copied) | `AuditServiceIntegrationTest` |
| healthcore-starter-terminology-cdss code-system patterns | `foundation/terminology/CodeSystems` | Code-format validation per code system | Adapted patterns, no JPA | `CodeSystemsTest` |
| JPA/Liquibase modules | Not reused | Incompatible with the JDBC/Flyway/RLS design | n/a | n/a |

Upstream component tests: `.github/workflows/healthcore-upstream-tests.yml` clones the pinned commit and runs `mvn -pl healthcore-security-audit,healthcore-starter-terminology-cdss -am test` on Java 25.

| Run | Head | Result |
|---|---|---|
| [48084710219](https://github.com/opeshealthsystems/medisentria/actions/runs/48084710219) | `1542143` | Failed: workflow used Java 21 and upstream enforces Java 25 (our workflow error, no upstream test ran) |
| [48084860843](https://github.com/opeshealthsystems/medisentria/actions/runs/48084860843) | `7582368` | **Success** on Java 25 |

The workflow runs Maven in quiet mode, so per-test counts are not recorded; the pass is the build's exit status. Upstream tests cover the upstream classes, not MEDISENTRIA's adaptations, which are covered by `AuditServiceIntegrationTest` and `CodeSystemsTest`.

Licence: upstream has no licence file. OPES Health Systems, owner of both HealthCore and MEDISENTRIA, has given permission to reuse it here (stated by the owner, 2026-12-08). A signed notice file is still recommended for the REL-01 release record.
