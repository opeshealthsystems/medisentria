#!/bin/bash
# Loads the invented data into an empty demonstration. A restart keeps what visitors entered: nothing is loaded when there is data.
# DEMO_DATA=large (about 5 GB: every module busy, three years, ten regions) or small (a few records of everything; loads in seconds).
set -euo pipefail
p=(psql -h db -U postgres -d medisentria)
[ "$("${p[@]}" -Atc 'select count(*) from access_grant')" = 0 ] || exit 0
data="${DEMO_DATA:-large}"
case "$data" in large|small) ;; *) echo "DEMO_DATA must be large or small" >&2; exit 1 ;; esac
free="$(df -Pm / | awk 'NR==2 {print $4}')"
if [ "$data" = large ] && [ "$free" -lt 15000 ]; then echo "WARNING: only $free MB free, the large data needs 15000: loading the small data" >&2; data=small; fi
sed -f /demo/names.sed /seed.sql > /tmp/seed.sql
files=(-f /tmp/seed.sql -f /demo/demo-data.sql -f /demo/demo-boards.sql)
for f in /demo/demo-boards-*.sql; do [ ! -f "$f" ] || files+=(-f "$f"); done
if [ "$data" = large ]; then echo "Loading the large invented data; this takes 5 to 20 minutes"; files+=(-v scale="${DEMO_SCALE:-150}" -f /demo/demo-volume.sql); fi
# All or nothing: a load that fails leaves the system empty, and the next start tries again.
"${p[@]}" -q -v ON_ERROR_STOP=1 --single-transaction "${files[@]}" > /dev/null
"${p[@]}" -q -c 'vacuum analyze'
echo "Invented data loaded ($data)"
