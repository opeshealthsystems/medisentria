-- Disposable synthetic database only. No credentials from real environments.
\set ON_ERROR_STOP on
CREATE ROLE medisentria_migrator LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION NOINHERIT PASSWORD 'synthetic-local-migrator-only';
CREATE ROLE medisentria_runtime LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION NOINHERIT PASSWORD 'synthetic-local-runtime-only';
ALTER DATABASE medisentria_dev OWNER TO medisentria_migrator;
ALTER SCHEMA public OWNER TO medisentria_migrator;
REVOKE ALL ON DATABASE medisentria_dev FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT CONNECT ON DATABASE medisentria_dev TO medisentria_runtime;
-- Runtime schema/table rights come only from existing forward-only migrations.
