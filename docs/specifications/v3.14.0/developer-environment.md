# Local development and full synthetic test suite

## Prerequisites

Use Linux/macOS or Windows WSL2 with a trusted local Docker Engine, Docker Compose v2 supporting up --wait, Git, Bash, Python 3.10+ for integrity checking, and **JDK 25** (Temurin 25 matches CI). Set JAVA_HOME and PATH. No real patients, hospital/partner database or real credentials.

The committed Gradle wrapper is pinned to 9.2.1, matching existing CI. Source: [Gradle v9.2.1](https://github.com/gradle/gradle/tree/v9.2.1), unmodified Unix/Windows scripts and JAR; [official checksums](https://gradle.org/release-checksums/). Licence and provenance in ../../../third_party/gradle/.

| Artifact | SHA-256 |
|---|---|
| Gradle 9.2.1 binary ZIP | 72f44c9f8ebcb1af43838f45ee5c4aa9c5444898b3468ab3f4af7b6076c5bc3f |
| Wrapper JAR | 423cb469ccc0ecc31f0e4e1c309976198ccb734cdcbb7029d4bda0f18f57e8d9 |

The properties enforce distribution checksum; the checker verifies JAR and master. First build needs access to the pinned distribution and existing Maven Central dependencies. Dependency lockfiles, reviewed image digests, vulnerability assessment and approved mirror are still P0/P1 tasks; no dependency upgrades made.

## Full local test run

From repository root on this reviewed handoff branch (or a new isolated branch based on it):

```bash
git fetch origin
git switch --track origin/docs/medisentria-v3.14.0-phased-handoff
export JAVA_HOME=/path/to/jdk-25
export PATH="$JAVA_HOME/bin:$PATH"
python3 dev/check-handoff.py
./dev/test-local.sh
```

If already checked out, skip switch. Windows developers can use WSL2 for the script; gradlew.bat is committed for equivalent PowerShell invocations. Use only a local Docker engine. The script validates JDK 25 and checksums, starts PostgreSQL 18 on 127.0.0.1:55432, runs independent migration (clean migrateSchema), then executes the entire existing Gradle check task and bootJar without test exclusions. It checks the packaged runtime excludes Flyway and SchemaMigration. Reports: build/reports/tests/test/index.html and build/test-results/test/. The script uses a clean per-run environment; no production datasource or issuer is inherited.

## Database roles

[Compose](../../../dev/compose.yaml) and [bootstrap SQL](../../../dev/db/init/00-roles.sql) create the disposable synthetic database medisentria_dev. All fixed synthetic-local-* passwords are **public local test fixtures**, never operational credentials. Database data resides on tmpfs and is disposable.

| Role | Purpose |
|---|---|
| medisentria_dev_admin | Local bootstrap DBA and existing privileged negative/immutable-trigger test fixture only (TEST_MIGRATION_DB_*). Never application runtime. |
| medisentria_migrator | Dedicated non-superuser database/schema owner; no RLS bypass; separate migration invocation via APP_MIGRATION_DB_*. |
| medisentria_runtime | Dedicated non-owner; no membership, DDL or bypass privileges; existing V3 grants only required table/column privileges. Runtime datasource only. |

The existing immutable-trigger test uses the synthetic administrator, as existing CI does, to prove the trigger rather than obtain a forced-RLS no-op. This is test-only evidence, not a migration-role policy. Keep migrator and runtime NOBYPASSRLS/NOSUPERUSER. Existing signed HTTP tests use their own local JWKS server; the script's issuer placeholders are local only. Keycloak integration remains Increment 1 work.

Equivalent manual commands (same disposable Compose stack; use env -i as in the script): run ./gradlew --no-daemon clean migrateSchema with APP_DB_URL and APP_MIGRATION_DB_USER/PASSWORD only, then ./gradlew --no-daemon check bootJar with runtime APP_DB_* and local APP_AUTH_* plus test-only administrator TEST_MIGRATION_DB_*. See script for exact values. Never pass migration/test admin variables to the running app. A runtime smoke start requires its own runtime-only environment and an approved synthetic issuer for business requests; health status alone is not full acceptance.

Stop/discard this synthetic stack with docker compose -p medisentria-synthetic -f dev/compose.yaml down. Do not use this command against any other project or real database.

## Verification status

Previous product CI on dd13d0e3e228e831fd02ee57eb7ff081826d1c67 passed: [PR job](https://github.com/opeshealthsystems/medisentria/actions/runs/48069396896/job/147487888709), [push job](https://github.com/opeshealthsystems/medisentria/actions/runs/48069384328/job/147487846565). That does not verify this new local setup. Wrapper JAR hash was checked against the published checksum. The authoring environment has JDK 21 and no Docker, so execution of the new Compose/full-test path remains pending on JDK 25/Docker. Retain actual reports and evidence before sign-off. No CI or application source changes in this handoff.
