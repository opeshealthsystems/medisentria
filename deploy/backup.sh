#!/usr/bin/env bash
# Full database backup, encrypted when BACKUP_PASSPHRASE_FILE is set. Run from deploy/:  ./backup.sh /path/to/backups
# The administrator account is used on purpose: row-level security would silently leave rows out of any other account's dump.
set -euo pipefail
out="${1:?usage: backup.sh <directory>}"; mkdir -p "$out"; umask 077
file="$out/medisentria-$(date -u +%Y%m%dT%H%M%SZ).dump"
docker compose exec -T db pg_dump -U postgres -d medisentria -Fc > "$file.part"
if [ -n "${BACKUP_PASSPHRASE_FILE:-}" ]; then
  gpg --batch --yes --symmetric --cipher-algo AES256 --passphrase-file "$BACKUP_PASSPHRASE_FILE" -o "$file.gpg" "$file.part"; rm "$file.part"; file="$file.gpg"
else
  echo "WARNING: backup is not encrypted (set BACKUP_PASSPHRASE_FILE)" >&2; mv "$file.part" "$file"
fi
echo "$file"
