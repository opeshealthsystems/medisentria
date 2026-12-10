#!/usr/bin/env bash
# Local stand-in for the postgres-integration CI job (Java 21 + PostgreSQL 16 when 25/18 are unavailable).
# Patches the toolchain pin temporarily and restores it. Synthetic credentials only.
set -euo pipefail
cd "$(dirname "$0")/.."
pg_ctlcluster 16 main start 2>/dev/null || true; sleep 2
su postgres -c "psql -q" <<'S' 2>/dev/null || true
drop database if exists product_ci; drop role if exists medisentria_runtime; drop role if exists product_ci;
create role product_ci login superuser password 'synthetic-ci-only';
create role medisentria_runtime login nosuperuser nobypassrls password 'synthetic-runtime-ci-only';
create database product_ci owner product_ci;
S
files="build.gradle third_party/healthcore/build.gradle"
for f in $files; do cp $f /tmp/$(basename $(dirname $f)).$(basename $f).bak; sed -i 's/of(25)/of(21)/g' $f; done
restore(){ for f in $files; do cp /tmp/$(basename $(dirname $f)).$(basename $f).bak $f; done; }
trap restore EXIT
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 APP_AUTH_ISSUER=http://localhost:9999/synthetic APP_AUTH_JWKS_URI=http://localhost:9999/synthetic/jwks \
 APP_DB_URL=jdbc:postgresql://localhost:5432/product_ci APP_DB_USER=medisentria_runtime APP_DB_PASSWORD=synthetic-runtime-ci-only \
 APP_MIGRATION_DB_USER=product_ci APP_MIGRATION_DB_PASSWORD=synthetic-ci-only TEST_MIGRATION_DB_USER=product_ci TEST_MIGRATION_DB_PASSWORD=synthetic-ci-only
/opt/gradle/bin/gradle --no-daemon clean migrateSchema check bootJar
PGPASSWORD=synthetic-ci-only psql -h localhost -U product_ci -d product_ci -v ON_ERROR_STOP=1 -q -f dev/seed/synthetic-tenant.sql
echo "LOCAL BACKEND CHECK OK"
