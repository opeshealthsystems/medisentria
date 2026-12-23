#!/usr/bin/env bash
# Keeps a copy of the audit trail OUTSIDE the system and proves the live one still agrees with it. Run daily, after ./backup.sh:  deploy/audit-copy.sh /path/on/another/disk
# Each run adds the new events of every organisation to a dated file. It stops with an error if an event already copied has changed or gone, or if the chain is broken:
# that means someone with database access altered history. Store the folder where the database administrator cannot write.
set -euo pipefail
out="${1:?usage: audit-copy.sh <directory>}"; mkdir -p "$out"; umask 077
db="${DB_CONTAINER:-${COMPOSE_PROJECT_NAME:-medisentria}-db-1}"
sql() { docker exec -i "$db" psql -U postgres -d medisentria -X -q -At -v ON_ERROR_STOP=1 "$@"; }
stamp="$(date -u +%Y%m%dT%H%M%SZ)"; bad=0
state="$out/last-copied.txt"; touch "$state"
# Organisations copied before are checked even when the live database no longer shows any event for them.
for tenant in $( { sql -c "select distinct tenant_id from audit_event"; cut -d' ' -f1 "$state"; } | sort -u); do
  [[ "$tenant" =~ ^[0-9a-f-]{36}$ ]] || { echo "Unreadable organisation in $state" >&2; exit 1; }
  read -r seq hash < <(awk -v t="$tenant" '$1==t {print $2, $3}' "$state"; echo "0 $(printf '0%.0s' {1..64})") || true
  if [ "$seq" != 0 ]; then
    live="$(sql -c "select hash from audit_event where tenant_id='$tenant' and seq=$seq")"
    if [ "$live" != "$hash" ]; then echo "ALARM $tenant: event $seq was copied earlier but is now changed or missing" >&2; bad=1; continue; fi
  fi
  # Everything after the copied point must follow on from it without a gap.
  broken="$(sql -c "select min(seq) from (select seq, prev_hash, lag(hash,1,'$hash') over (order by seq) as expected, lag(seq,1,$seq) over (order by seq) as before from audit_event where tenant_id='$tenant' and seq>$seq) x where prev_hash<>expected or seq<>before+1")"
  if [ -n "$broken" ]; then echo "ALARM $tenant: the chain is broken at event $broken" >&2; bad=1; continue; fi
  head="$(sql -c "select seq||' '||hash from audit_event where tenant_id='$tenant' order by seq desc limit 1")"
  if [ "${head%% *}" = "$seq" ]; then echo "$tenant: nothing new since event $seq"; continue; fi
  file="$out/audit-$tenant-$stamp.csv.gz"
  sql -c "copy (select seq,event_id,actor,action,resource_type,resource_ref,purpose,decision,reason_code,correlation_id,occurred_at,prev_hash,hash,resource_version from audit_event where tenant_id='$tenant' and seq>$seq and seq<=${head%% *} order by seq) to stdout with csv header" | gzip > "$file.part"
  rows=$(( $(gzip -dc "$file.part" | wc -l) - 1 ))
  if [ "$rows" != $(( ${head%% *} - seq )) ]; then echo "ALARM $tenant: copied $rows events, expected $(( ${head%% *} - seq ))" >&2; rm -f "$file.part"; bad=1; continue; fi
  mv "$file.part" "$file"; (cd "$out" && sha256sum "$(basename "$file")" >> SHA256SUMS)
  { grep -v "^$tenant " "$state" || true; echo "$tenant $head"; } > "$state.new"; mv "$state.new" "$state"
  echo "$tenant: copied $rows events up to $seq → ${head%% *}"
done
(cd "$out" && [ ! -f SHA256SUMS ] || sha256sum --quiet -c SHA256SUMS) || { echo "ALARM: a copied file was altered" >&2; bad=1; }
exit $bad
