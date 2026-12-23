#!/usr/bin/env bash
# Full backup of the health database and, when installed, the sign-in database; encrypted when BACKUP_PASSPHRASE_FILE is set.  ./backup.sh /path/to/backups
# Prints the health database's file; the sign-in file has the same time stamp. Each comes with the row counts at that same instant, which restore-drill.sh compares.
# The administrator account is used on purpose: row-level security would silently leave rows out of any other account's dump.
set -euo pipefail
out="${1:?usage: backup.sh <directory>}"; mkdir -p "$out"; umask 077
db="${DB_CONTAINER:-${COMPOSE_PROJECT_NAME:-medisentria}-db-1}"; stamp="$(date -u +%Y%m%dT%H%M%SZ)"
trap 'rm -f "$out"/*"$stamp"*.part' EXIT
[ -n "${BACKUP_PASSPHRASE_FILE:-}" ] || echo "WARNING: backup is not encrypted (set BACKUP_PASSPHRASE_FILE)" >&2
# Dump on standard output, counts on standard error, both from one database snapshot.
inside='set -euo pipefail
coproc Q { psql -U postgres -d "$1" -X -q -At -v ON_ERROR_STOP=1; }
echo "begin isolation level repeatable read read only; select pg_export_snapshot();" >&"${Q[1]}"
read -r snapshot <&"${Q[0]}"
pg_dump -U postgres -d "$1" -Fc --snapshot="$snapshot"
cat >&"${Q[1]}" <<"SQL"
select format($$select %L || $a$|$a$ || count(*) from %I$$, tablename, tablename) from pg_tables where schemaname=$$public$$ order by tablename \gexec
SQL
exec {Q[1]}>&-; cat <&"${Q[0]}" >&2'
finish() { # <file>: encrypt, or keep as it is
  if [ -n "${BACKUP_PASSPHRASE_FILE:-}" ]; then
    gpg --batch --yes --quiet --symmetric --cipher-algo AES256 --passphrase-file "$BACKUP_PASSPHRASE_FILE" -o "$1.gpg.part" "$1.part"; mv "$1.gpg.part" "$1.gpg"; rm "$1.part"
  else mv "$1.part" "$1"; fi
}
dump() { # <database> <name>
  local file="$out/$2-$stamp"
  docker exec "$db" bash -c "$inside" _ "$1" > "$file.dump.part" 2> "$file.counts.part" || { cat "$file.counts.part" >&2; echo "BACKUP FAILED: $2" >&2; exit 1; }
  [ -s "$file.dump.part" ] && [ -s "$file.counts.part" ] || { echo "BACKUP FAILED: $2 is empty" >&2; exit 1; }
  finish "$file.counts"; finish "$file.dump"
}
if [ "$(docker exec "$db" psql -U postgres -d postgres -X -At -c "select count(*) from pg_database where datname='signin'")" = 1 ]; then dump signin signin; fi
dump medisentria medisentria
ls "$out/medisentria-$stamp.dump"*
