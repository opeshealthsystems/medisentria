# Product source of truth, ownership and coordination

Private opeshealthsystems/medisentria is the canonical product code repository. The reviewed integration baseline is build/first-product-slice (draft PR #1), not the incomplete main branch. HealthCore, OHN and the Institutional Data Engine retain their own source authorities. Product code ownership is not official patient, disease, government-report or payer authority.

## Proposed ownership policy (owner ratification required)

| Programme / role | Owned paths |
|---|---|
| Claude Code / product engineering | New domain packages under src/main/java/com/opeshealth/medisentria/foundation/, surveillance/, programmes/, reporting/; corresponding new tests under src/test/java/com/opeshealth/medisentria/; planned apps/web/ and in-scope module docs. Existing flat boundary files require joint review. |
| Hourly National SaaS Engineering / assurance | Upstream HealthCore PR #44, OHN PRs #217/#218; existing MEDISENTRIA boundary code Scope.java, SecurityConfiguration.java, DatabaseScope.java, RuntimeDatabaseGuard.java, EvidenceService.java, EvidenceController.java, ApiErrors.java and existing ScopeTest.java, EvidenceIntegrationTest.java, EvidenceHttpSecurityTest.java, DatabaseScopeIntegrationTest.java in current package. Safety remediation and regression review on isolated branches only. |
| Institutional Data Engine programme | Canonical terminology releases and HealthCore terminology-cdss; review planned foundation/terminology/ adapter. No parallel official catalogue. |
| Repository integrator / architecture lead | CLAUDE.md, docs/specifications/**, docs/engineering/**, docs/reuse.md, docs/database-scope.md, docs/first-slice.md; master.json immutable; scope, ADRs and evidence. |
| DevEx + database/security reviewers | build.gradle, settings.gradle, gradle/**, gradlew*, third_party/**, dev/**, .github/workflows/**, src/migration/**, application.properties, src/main/resources/db/migration/**. Allocate migration versions jointly. Existing V1–V3 immutable. |
| OHN integration owner | OHN APIs/authority contracts; review docs/specifications/v3.14.0/contracts/** and product adapter boundaries. No private source import. |

New directories are planned, not evidence of implementation. Owner assigns named people/accounts; procedural policy only, not proof of configured CODEOWNERS or branch protection.

## Branch rules

- Feature branches: build/<module-or-increment> (e.g. build/core-01-geography); assurance: build/assurance-<issue>; docs: docs/<topic>. Branch from latest reviewed integration SHA, record ownership, scope and migration allocation.
- **Only the owner-designated repository integrator may update build/first-product-slice.** Other agents push isolated branches. Draft PRs target the integration branch; no direct main push, merge or deployment under this assignment.
- Re-read expected branch heads before writing; inspect overlap, stop conflicting edits, coordinate owners, reconcile via forward-only commit or new isolated branch and rerun tests. No force push, history rewrite, duplicate migration versions, silently dropped assertions or auto-merge. Requirements conflicts: master wins; document exact requirement, evidence and decision in reviewed ADR.
- Report exact commits, tests/jobs and pass/fail/skipped/pending separately. Synthetic-only work; no private source, credential values, real patient data or real transactions. Separate authorization required for integration/merge/deployment.

This handoff is based on dd13d0e3e228e831fd02ee57eb7ff081826d1c67, isolated from the existing application branch.
