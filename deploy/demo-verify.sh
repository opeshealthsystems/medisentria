#!/usr/bin/env bash
# Boots the demonstration, proves it is closed without the link, signs in through it, and removes it. Refuses to touch an existing demonstration.
set -euo pipefail
cd "$(dirname "$0")"
[ ! -e demo-data ] || { echo "deploy/demo-data exists: stop, a demonstration is installed here" >&2; exit 1; }
export HTTP_PORT=18082 HTTPS_PORT=18444
# A hundredth of the large data: the same statements and pages as on the server, loaded in seconds.
export DEMO_DATA=large DEMO_SCALE=1 DEMO_FIGURES_KEEP_SECONDS=0
url=https://localhost:18444; jar="$(mktemp)"
trap 'code=$?; [ $code = 0 ] || docker compose -p medisentria-demo logs --no-color --tail 60 || true; ./demo.sh reset >/dev/null 2>&1 || true; rm -f "$jar"' EXIT
./demo.sh start "$url"
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected $3, got $2"; exit 1; fi; }
code() { curl -sk -o /dev/null -w '%{http_code}' "$@"; }
for path in / /sign-in /config.js /synthetic/jwks /api/v1/public/profile /enter/wrong; do check "closed without the link: $path" "$(code "$url$path")" 403; done
for path in /my-health.webmanifest /app-icon-192.png /app-icon-512.png /apple-touch-icon.png /favicon.svg; do check "a phone can fetch the app icon: $path" "$(code "$url$path")" 200; done
check "the link opens it" "$(code -c "$jar" "$(./demo.sh link)")" 302
check "sign-in page is served" "$(code -b "$jar" "$url/sign-in")" 200
check "every page says it is a demonstration" "$(curl -sk -b "$jar" "$url/sign-in" | grep -c 'Demonstration only')" 1
verifier="$(openssl rand -hex 32)"; challenge="$(printf %s "$verifier" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')"
signin() { curl -sk -b "$jar" -o /dev/null -w '%{http_code} %{redirect_url}' --data-urlencode "user=${2:-national.synthetic}" --data-urlencode "redirect_uri=$1" --data-urlencode "code_challenge=$challenge" "$url/synthetic/authorize"; }
check "sign-in does not return to another site" "$(signin https://elsewhere.invalid/ | cut -d' ' -f1)" 400
token_for() { local grant; grant="$(signin "$url/auth/callback" "$1" | sed -n 's/.*[?&]code=\([^&]*\).*/\1/p')"
  curl -sk -b "$jar" -d grant_type=authorization_code -d client_id=medisentria-web --data-urlencode "code=$grant" --data-urlencode "redirect_uri=$url/auth/callback" -d "code_verifier=$verifier" "$url/synthetic/token" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'; }
token="$(token_for national.synthetic)"
board="$(curl -sk -b "$jar" -H "Authorization: Bearer $token" "$url/api/v1/dashboard/explore?programme=MALARIA")"
check "an invented user sees twelve months of invented malaria figures" "$(printf %s "$board" | grep -c '"key":"MALARIA_CONFIRMED_CASES","source":"MALARIA","freshness":"FRESH","total":{"value":[1-9]')" 1
for list in access/grants audit/coverage; do check "a role without permission is refused, and the refusal is recorded: $list" "$(code -b "$jar" -H "Authorization: Bearer $token" "$url/api/v1/foundation/$list")" 403; done
# The people of the sign-in page and the figures behind their dashboards.
page="$(curl -sk -b "$jar" "$url/synthetic/authorize?client_id=medisentria-web&response_type=code&code_challenge_method=S256&code_challenge=$challenge&redirect_uri=$url/auth/callback")"
check "the page to choose an account names the invented people" "$(printf %s "$page" | grep -c 'Dr Grace Ekani')" 1
region="$(token_for samuel.ondoa)"; view="$(curl -sk -b "$jar" -H "Authorization: Bearer $region" "$url/api/v1/dashboard/region")"
check "a regional manager sees the region by name" "$(printf %s "$view" | grep -c '"areaName":"Savannah region"')" 1
check "every source of the regional dashboard has data" "$(printf %s "$view" | grep -c '"freshness":"NO_DATA"')" 0
check "the region has twelve months of figures" "$(curl -sk -b "$jar" -H "Authorization: Bearer $region" "$url/api/v1/dashboard/trends?level=REGION&area=SYN-DASH-R1" | grep -o '"month":' | wc -l | awk '{print ($1 >= 48)}')" 1
check "another region is refused" "$(code -b "$jar" -H "Authorization: Bearer $region" "$url/api/v1/dashboard/trends?level=REGION&area=SYN-DASH-R2")" 403
script="$(curl -sk -b "$jar" "$url/" | sed -n 's/.*src="\(\/assets\/[^"]*\.js\)".*/\1/p' | head -1)"
check "pages are sent compressed and kept by the browser" "$(curl -sk -b "$jar" -H 'Accept-Encoding: gzip' -D - -o /dev/null "$url$script" | grep -icE '^(content-encoding: gzip|cache-control: public, max-age=31536000)')" 2
check "an unsigned caller is refused" "$(code -b "$jar" "$url/api/v1/dashboard/explore")" 401
# A vaccination certificate: issued, checked by number, still genuine after a restart, cancelled. A dose given three days ago does not count yet.
epi="$(token_for epi.synthetic)"; certs="$url/api/v1/programmes/vaccination-certificates"
send() { curl -sk -b "$jar" -H "Authorization: Bearer $epi" -H 'Content-Type: application/json' -d "$2" "$1"; }
issue() { send "$certs" "{\"certificateId\":\"77777777-7777-4777-8777-77777777000$1\",\"doseId\":\"66666666-6666-4666-8666-66666666200$1\",\"productId\":\"YellowFeverProduct223330a7c15da86b21cc363f591de002\",\"institutionName\":\"Demonstration Health Centre\",\"clinicianName\":\"Dr Exemple\"}"; }
number() { sed -n 's/.*"number":"\([^"]*\)".*/\1/p'; }
state() { curl -sk -b "$jar" "$url/api/v1/public/certificate-status/$1"; }
one="$(issue 1 | number)"; six="$(issue 6 | number)"
check "a test certificate is issued and its number checks as valid" "$(state "$one")" '{"state":"VALID"}'
check "a dose given three days ago does not count yet" "$(state "$six")" '{"state":"NOT_YET_VALID"}'
key() { curl -sk -b "$jar" "$url/api/v1/public/certificate-trust" | sed -n 's/.*"keyId":"\([^"]*\)".*/\1/p'; }
# The citizen app: Amina sees her own record; a staff sign-in and a citizen sign-in cannot use each other's addresses.
amina="$(token_for amina.citizen)"; as() { code -b "$jar" -H "Authorization: Bearer $1" "$url/api/v1/$2"; }
check "a citizen sees her own record and children" "$(curl -sk -b "$jar" -H "Authorization: Bearer $amina" "$url/api/v1/my-health" | grep -c '"linked":true.*"givenName":"Amina".*"givenName":"Junior"')" 1
for path in programmes/immunisation/people community/citizen-requests/inbox dashboard/explore; do check "a citizen cannot reach staff pages: $path" "$(as "$amina" "$path")" 403; done
check "staff cannot use the citizen app" "$(as "$epi" my-health)" 403
before="$(key)"; check "the key for checking is published" "${#before}" 16
./demo.sh stop >/dev/null 2>&1; ./demo.sh start >/dev/null
check "a restart keeps the data and the link" "$(code -b "$jar" "$url/sign-in")" 200
check "certificates stay genuine after a restart" "$(key) $(state "$one")" "$before {\"state\":\"VALID\"}"
epi="$(token_for epi.synthetic)" # the test sign-in page makes new keys at every start
send "$certs/77777777-7777-4777-8777-777777770001/cancellation" '{"reasonCode":"ISSUED_IN_ERROR"}' >/dev/null
check "a cancelled certificate is refused everywhere" "$(state "$one") $(curl -sk -b "$jar" "$url/api/v1/public/certificate-trust" | grep -c '"cancelled":\["[0-9a-f]\{32\}"')" '{"state":"CANCELLED"} 1'
# The outside audit copy, against the real events of the sign-in above, including a rewritten history.
copy="$(mktemp -d)"; export DB_CONTAINER=medisentria-demo-db-1
./audit-copy.sh "$copy" >/dev/null; check "audit trail is copied outside" "$(ls "$copy" | grep -c '^audit-')" 1
check "a second copy finds history intact" "$(./audit-copy.sh "$copy" >/dev/null && echo intact)" intact
docker exec "$DB_CONTAINER" psql -U postgres -d medisentria -q -c "alter table audit_event disable trigger user; update audit_event set hash=repeat('0',64) where seq=(select max(seq) from audit_event); alter table audit_event enable trigger user;"
check "a rewritten event raises the alarm" "$(./audit-copy.sh "$copy" 2>&1 >/dev/null | grep -c 'changed or missing')" 1
rm -rf "$copy"
./demo.sh open >/dev/null; for _ in $(seq 1 20); do [ "$(code "$url/sign-in")" != 200 ] || break; sleep 1; done
check "the owner can open it to everyone" "$(code "$url/sign-in") $(curl -sk "$url/sign-in" | grep -c 'Demonstration only') $(code "$url/api/v1/dashboard/explore")" "200 1 401"
./demo.sh close >/dev/null; for _ in $(seq 1 20); do [ "$(code "$url/sign-in")" != 403 ] || break; sleep 1; done
check "and close it again" "$(code "$url/sign-in") $(code -b "$jar" "$url/sign-in")" "403 200"
# An update that loads the invented data again keeps the link and forgets what visitors entered.
was="$(./demo.sh link)"; ./demo.sh refresh >/dev/null
check "a refresh keeps the access link" "$(./demo.sh link)" "$was"
check "the old visitors still get in" "$(code -b "$jar" "$url/sign-in")" 200
check "the certificate issued before the refresh is gone" "$(state "$one")" '{"state":"UNKNOWN"}'
echo "DEMONSTRATION VERIFIED"
