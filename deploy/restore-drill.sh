#!/usr/bin/env bash
# Proves a backup can be restored: loads it into a scratch database, compares every table's row count with the counts taken at the moment of the backup, then drops the scratch copy.
# Never touches the live database, and can run while people work.  ./restore-drill.sh <backup file>   (medisentria-… or signin-…)
set -euo pipefail
file="${1:?usage: restore-drill.sh <backup file>}"; name="$(basename "$file")"
db="${DB_CONTAINER:-${COMPOSE_PROJECT_NAME:-medisentria}-db-1}"
case "$name" in signin-*) owner=signin; least=50;; *) owner=medisentria_migrator; least=100;; esac
sql() { docker exec -i -e PGOPTIONS=--client-min-messages=warning "$db" psql -U postgres -v ON_ERROR_STOP=1 -X -At "$@"; }
plain() { case "$1" in *.gpg) gpg --batch --quiet --decrypt --passphrase-file "${BACKUP_PASSPHRASE_FILE:?needed for an encrypted backup}" "$1";; *) cat "$1";; esac; }
counts="$(dirname "$file")/${name/.dump/.counts}"
[ -f "$counts" ] || { echo "RESTORE DRILL FAILED: $counts is missing (it is written with every backup)" >&2; exit 1; }
sql -d postgres -c 'drop database if exists restore_drill' -c "create database restore_drill owner $owner" >/dev/null
trap 'sql -d postgres -c "drop database if exists restore_drill" >/dev/null' EXIT
start=$(date +%s)
plain "$file" | docker exec -i "$db" pg_restore -U postgres -d restore_drill --exit-on-error
expected="$(plain "$counts")"
restored="$(sql -q -d restore_drill <<'SQL'
select format('select %L || ''|'' || count(*) from %I', tablename, tablename) from pg_tables where schemaname='public' order by tablename \gexec
SQL
)"
[ "$(echo "$restored" | wc -l)" -gt "$least" ] || { echo "RESTORE DRILL FAILED: too few tables were compared" >&2; exit 1; }
if [ "$expected" != "$restored" ]; then echo "RESTORE DRILL FAILED: row counts differ" >&2; diff <(echo "$expected") <(echo "$restored") >&2 || true; exit 1; fi
echo "Restore drill passed: $(echo "$restored" | wc -l) tables match, $(( $(date +%s) - start )) seconds"
