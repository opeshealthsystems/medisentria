#!/usr/bin/env bash
# First start of an empty database only: the two least-privilege logins (same rules as dev/db/init/00-roles.sql).
set -euo pipefail
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v migrator="$MIGRATOR_PASSWORD" -v runtime="$RUNTIME_PASSWORD" -v db="$POSTGRES_DB" <<'SQL'
CREATE ROLE medisentria_migrator LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION NOINHERIT PASSWORD :'migrator';
CREATE ROLE medisentria_runtime LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION NOINHERIT PASSWORD :'runtime';
ALTER DATABASE :"db" OWNER TO medisentria_migrator;
ALTER SCHEMA public OWNER TO medisentria_migrator;
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO medisentria_runtime;
SQL
