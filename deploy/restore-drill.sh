#!/usr/bin/env bash
# Proves a backup can be restored: loads it into a scratch database, compares every table's row count with the live one, then drops the scratch copy.
# Never touches the live database. Run from deploy/ with the application stopped or idle:  ./restore-drill.sh <backup file>
set -euo pipefail
file="${1:?usage: restore-drill.sh <backup file>}"
sql() { docker compose exec -T db psql -U postgres -v ON_ERROR_STOP=1 -At "$@"; }
plain() { case "$file" in *.gpg) gpg --batch --quiet --decrypt --passphrase-file "${BACKUP_PASSPHRASE_FILE:?needed for an encrypted backup}" "$file";; *) cat "$file";; esac; }
sql -d postgres -c 'drop database if exists restore_drill' -c 'create database restore_drill owner medisentria_migrator' >/dev/null
trap 'sql -d postgres -c "drop database if exists restore_drill" >/dev/null' EXIT
start=$(date +%s)
plain | docker compose exec -T db pg_restore -U postgres -d restore_drill --exit-on-error
counts="select format('select %L, count(*) from %I', tablename, tablename) from pg_tables where schemaname='public' order by tablename"
count_all() { sql -d "$1" -c "$counts" | sed 's/$/;/' | sql -d "$1"; } # one connection for every table
live="$(count_all medisentria)"; restored="$(count_all restore_drill)"
[ "$(echo "$live" | wc -l)" -gt 100 ] || { echo "RESTORE DRILL FAILED: too few tables were compared" >&2; exit 1; }
if [ "$live" != "$restored" ]; then echo "RESTORE DRILL FAILED: row counts differ" >&2; diff <(echo "$live") <(echo "$restored") >&2 || true; exit 1; fi
echo "Restore drill passed: $(echo "$live" | wc -l) tables match, $(( $(date +%s) - start )) seconds"
