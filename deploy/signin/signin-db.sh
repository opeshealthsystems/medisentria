#!/usr/bin/env bash
# The sign-in service's own database and login. Repeatable. Neither it nor the application can open the other's database.
set -euo pipefail
psql -h db -U postgres -d postgres -X -q -v ON_ERROR_STOP=1 -v pw="$SIGNIN_DB_PASSWORD" <<'SQL'
SELECT 'CREATE ROLE signin LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION NOINHERIT' WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='signin') \gexec
ALTER ROLE signin PASSWORD :'pw';
SELECT 'CREATE DATABASE signin OWNER signin' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname='signin') \gexec
REVOKE ALL ON DATABASE signin FROM PUBLIC;
SQL
