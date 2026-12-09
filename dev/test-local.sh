#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?Set JAVA_HOME to the installed Java 25 JDK}"
command -v docker >/dev/null
command -v python3 >/dev/null
test -x "$JAVA_HOME/bin/java"
env -i PATH="$PATH" JAVA_HOME="$JAVA_HOME" "$JAVA_HOME/bin/java" -XshowSettings:properties -version 2>&1 | grep -E "java\.specification\.version = 25([[:space:]]|$)" >/dev/null || { echo "Java 25 required" >&2; exit 1; }
python3 dev/check-handoff.py
engine="${DOCKER_HOST:-$(docker context inspect "$(docker context show)" --format '{{.Endpoints.docker.Host}}')}"
case "$engine" in unix://*|npipe://*) ;; *) echo "Use a trusted local Docker context only" >&2; exit 1 ;; esac
# Fixed local database URL; do not accept environment-provided external endpoints.
docker compose -p medisentria-synthetic -f dev/compose.yaml config --quiet
docker compose -p medisentria-synthetic -f dev/compose.yaml up -d --wait --wait-timeout 120
docker compose -p medisentria-synthetic -f dev/compose.yaml exec -T postgres psql -U medisentria_dev_admin -d medisentria_dev -v ON_ERROR_STOP=1 -Atc "select count(*) from pg_roles where rolname in ('medisentria_runtime','medisentria_migrator') and rolcanlogin and not (rolsuper or rolbypassrls or rolcreaterole or rolcreatedb or rolreplication)" | grep -qx 2
# Isolate Gradle from inherited datasource, issuer, JVM and user init-script overrides.
common=("PATH=$PATH" "HOME=$HOME" "JAVA_HOME=$JAVA_HOME" "GRADLE_USER_HOME=$PWD/.gradle/local-synthetic-home" "APP_DB_URL=jdbc:postgresql://127.0.0.1:55432/medisentria_dev")
env -i "${common[@]}" APP_MIGRATION_DB_USER=medisentria_migrator APP_MIGRATION_DB_PASSWORD=synthetic-local-migrator-only ./gradlew --no-daemon clean migrateSchema
env -i "${common[@]}" APP_DB_USER=medisentria_runtime APP_DB_PASSWORD=synthetic-local-runtime-only APP_AUTH_ISSUER=http://127.0.0.1:9999/synthetic APP_AUTH_JWKS_URI=http://127.0.0.1:9999/synthetic/jwks TEST_MIGRATION_DB_USER=medisentria_dev_admin TEST_MIGRATION_DB_PASSWORD=synthetic-local-admin-only ./gradlew --no-daemon check bootJar
jar="$(find build/libs -maxdepth 1 -type f -name '*.jar' ! -name '*-plain.jar' -print -quit)"
test -n "$jar"
entries="$(mktemp)"
trap 'rm -f "$entries"' EXIT
"$JAVA_HOME/bin/jar" tf "$jar" > "$entries"
if grep -E 'BOOT-INF/lib/.*flyway|BOOT-INF/classes/.*SchemaMigration.class' "$entries"; then
  echo "Migration tooling leaked into runtime artifact" >&2; exit 1
fi
echo "Synthetic full-suite and packaging checks completed. Review build/test-results/test and build/reports/tests/test/index.html."
echo "Stop/discard only this synthetic stack with: docker compose -p medisentria-synthetic -f dev/compose.yaml down"
