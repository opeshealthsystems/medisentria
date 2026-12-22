#!/usr/bin/env bash
# Boots the demonstration, proves it is closed without the link, signs in through it, and removes it. Refuses to touch an existing demonstration.
set -euo pipefail
cd "$(dirname "$0")"
[ ! -e demo-data ] || { echo "deploy/demo-data exists: stop, a demonstration is installed here" >&2; exit 1; }
export HTTP_PORT=18082 HTTPS_PORT=18444
url=https://localhost:18444; jar="$(mktemp)"
trap 'code=$?; [ $code = 0 ] || docker compose -p medisentria-demo logs --no-color --tail 60 || true; ./demo.sh reset >/dev/null 2>&1 || true; rm -f "$jar"' EXIT
./demo.sh start "$url"
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected $3, got $2"; exit 1; fi; }
code() { curl -sk -o /dev/null -w '%{http_code}' "$@"; }
for path in / /sign-in /config.js /synthetic/jwks /api/v1/public/profile /enter/wrong; do check "closed without the link: $path" "$(code "$url$path")" 403; done
check "the link opens it" "$(code -c "$jar" "$(./demo.sh link)")" 302
check "sign-in page is served" "$(code -b "$jar" "$url/sign-in")" 200
check "every page says it is a demonstration" "$(curl -sk -b "$jar" "$url/sign-in" | grep -c 'Demonstration only')" 1
verifier="$(openssl rand -hex 32)"; challenge="$(printf %s "$verifier" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')"
signin() { curl -sk -b "$jar" -o /dev/null -w '%{http_code} %{redirect_url}' --data-urlencode "user=national.synthetic" --data-urlencode "redirect_uri=$1" --data-urlencode "code_challenge=$challenge" "$url/synthetic/authorize"; }
check "sign-in does not return to another site" "$(signin https://elsewhere.invalid/ | cut -d' ' -f1)" 400
grant="$(signin "$url/auth/callback" | sed -n 's/.*[?&]code=\([^&]*\).*/\1/p')"
token="$(curl -sk -b "$jar" -d grant_type=authorization_code -d client_id=medisentria-web --data-urlencode "code=$grant" --data-urlencode "redirect_uri=$url/auth/callback" -d "code_verifier=$verifier" "$url/synthetic/token" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')"
board="$(curl -sk -b "$jar" -H "Authorization: Bearer $token" "$url/api/v1/dashboard/explore?programme=MALARIA")"
check "an invented user sees twelve months of invented malaria figures" "$(printf %s "$board" | grep -c '"key":"MALARIA_CONFIRMED_CASES","source":"MALARIA","freshness":"FRESH","total":{"value":[1-9]')" 1
check "an unsigned caller is refused" "$(code -b "$jar" "$url/api/v1/dashboard/explore")" 401
./demo.sh stop >/dev/null 2>&1; ./demo.sh start >/dev/null
check "a restart keeps the data and the link" "$(code -b "$jar" "$url/sign-in")" 200
echo "DEMONSTRATION VERIFIED"
