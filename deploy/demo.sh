#!/usr/bin/env bash
# Demonstration installation on one server: the real application with invented data, a test sign-in page and a secret access link.
#   deploy/demo.sh start https://demo.example.org      (needs only Docker; the first start builds everything)
#   deploy/demo.sh link | renew | stop | refresh | reset
#     start    also updates a running demonstration to the files in this folder and keeps what visitors entered
#     refresh  the same, but loads the invented data again from the beginning; the address, link and certificate stay
#     open     lets anyone in without the link; close asks for the link again (the owner's decision; the demonstration holds invented data only)
#     reset    deletes everything; renew runs by itself twice a day when CERT_EMAIL was given
# CERT_EMAIL=you@example.org  free certificate from Let's Encrypt, obtained and renewed automatically (giving the address accepts their terms of service).
# CERT_DIR=/path  or your own folder with fullchain.pem and privkey.pem. With neither, a self-signed certificate is made and browsers show a warning.
# Anyone with the link can sign in as any invented user. Never put real information in it. This is not a production installation.
set -euo pipefail
cd "$(dirname "$0")"
export COMPOSE_PROJECT_NAME=medisentria-demo
data="$PWD/demo-data"; settings="$data/demo.env"
dc() { docker compose --env-file "$settings" -f compose.yaml -f demo/compose.demo.yaml "$@"; }
need() { [ -f "$settings" ] || { echo "Not started yet: deploy/demo.sh start https://your-address" >&2; exit 1; }; }
. ./ports.sh
link() { sed -n 's/^DEMO_LINK=//p' "$settings"; }

of() { sed -n "s/^$1=//p" "$settings"; }

renew() {
  [ -n "$(of CERT_EMAIL)" ] || { echo "This demonstration does not use an automatic certificate" >&2; return 0; }
  local host; host="$(of DEMO_URL)"; host="${host#https://}"
  DOMAIN="${host%%:*}" CERT_EMAIL="$(of CERT_EMAIL)" CERT_STORE="$data/letsencrypt" CERT_DIR="$(of CERT_DIR)" ./certificate.sh
}
timer=/etc/systemd/system/medisentria-demo-certificate
schedule() { # needs root; otherwise the owner of the server runs "renew" from its own scheduler
  if [ "$(id -u)" != 0 ] || [ ! -d /run/systemd/system ]; then echo "Automatic renewal was not scheduled: run 'deploy/demo.sh renew' every day" >&2; return 0; fi
  printf '[Unit]\nDescription=MEDISENTRIA demonstration certificate\nAfter=docker.service\n[Service]\nType=oneshot\nExecStart=%s/demo.sh renew\n' "$PWD" > "$timer.service"
  printf '[Unit]\nDescription=MEDISENTRIA demonstration certificate\n[Timer]\nOnCalendar=*-*-* 04,16:29:00\nRandomizedDelaySec=600\nPersistent=true\n[Install]\nWantedBy=timers.target\n' > "$timer.timer"
  systemctl daemon-reload; systemctl enable -q --now medisentria-demo-certificate.timer
}

# The demonstration's own key for test certificates, made on this server and never replaced: a new key would make the certificates already issued fail the check.
certificate_key() {
  local dir="$data/certificates"; [ ! -s "$dir/public.pem" ] || return 0
  mkdir -p "$dir"; chmod 711 "$data" "$dir"
  openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$dir/signing.pem" 2>/dev/null
  if [ "$(id -u)" = 0 ]; then chown 10001 "$dir/signing.pem"; chmod 400 "$dir/signing.pem"; else chmod 444 "$dir/signing.pem"; fi # the application runs as user 10001
  openssl pkey -in "$dir/signing.pem" -pubout -out "$dir/public.pem"; chmod 444 "$dir/public.pem"
}

# The web server's rules for the demonstration, written again at every start so that an update reaches an existing one. The key and the address stay.
web_rules() {
  local key url part; url="$(of DEMO_URL)"; key="$(link)"; key="${key##*/}"
  [[ "$key" =~ ^[0-9a-f]{32}$ ]] || { echo "The access link in $settings is damaged" >&2; exit 1; }
  for part in http server; do sed -e "s#@KEY@#$key#g" -e "s#@URL@#$url#g" "demo/$part-demo.conf.in" > "$data/nginx/$part-demo.conf"; done
  # An open demonstration skips the link, never the banner, the limits on requests or the instruction to search engines to stay away.
  if [ "$(of DEMO_OPEN)" = yes ]; then sed -i 's#^if ($demo_closed) { return 403; }$#\# open to everyone#' "$data/nginx/server-demo.conf"; ! grep -q 'demo_closed' "$data/nginx/server-demo.conf"; fi
  chmod 644 "$data/nginx/"*.conf
}
access() { # yes or no; the web server alone starts again
  if grep -q '^DEMO_OPEN=' "$settings"; then sed -i "s/^DEMO_OPEN=.*/DEMO_OPEN=$1/" "$settings"; else echo "DEMO_OPEN=$1" >> "$settings"; fi
  web_rules; dc restart web >/dev/null
}

# The first data quality check, run by an invented data steward through the normal address, so its record and its result are real. Once only; the demonstration works without it.
signin() { # a token for one of the invented people
  local port url base key verifier challenge grant; port="$(of HTTPS_PORT)"; url="$(of DEMO_URL)"; base="https://localhost:$port"; key="$(link)"; key="${key##*/}"
  verifier="$(openssl rand -hex 32)"; challenge="$(printf %s "$verifier" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')"
  grant="$(curl -sk -H "Cookie: demo_access=$key" -o /dev/null -w '%{redirect_url}' --data-urlencode "user=$1" --data-urlencode "redirect_uri=$url/auth/callback" --data-urlencode "code_challenge=$challenge" "$base/synthetic/authorize" | sed -n 's/.*[?&]code=\([^&]*\).*/\1/p')"
  curl -sk -H "Cookie: demo_access=$key" -d grant_type=authorization_code -d client_id=medisentria-web --data-urlencode "code=$grant" --data-urlencode "redirect_uri=$url/auth/callback" -d "code_verifier=$verifier" "$base/synthetic/token" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p'
}
ask() { local token="$1" path="$2" key; shift 2; key="$(link)"; curl -sk -m 300 -H "Cookie: demo_access=${key##*/}" -H "Authorization: Bearer $token" -o /dev/null -w '%{http_code}' "$@" "https://localhost:$(of HTTPS_PORT)/api/v1/$path"; }
first_check() {
  [ ! -e "$data/checked" ] || return 0
  local code; code="$(ask "$(signin dqsteward.synthetic)" reports/data-quality/detections -X POST)"
  case "$code" in 2*) touch "$data/checked" ;; *) echo "WARNING: the first data quality check did not run ($code); those figures stay empty until somebody runs it" >&2 ;; esac
}
# The national totals are counted now, so that the first visitor does not wait for them.
count_ahead() {
  local who page token pages
  [ "${DEMO_FIGURES_KEEP_SECONDS:-1}" != 0 ] || return 0
  pages="dashboard/figures dashboard/explore dashboard/region dashboard/district surveillance/episode-report surveillance/sources $(grep -oE "path: '/[^']+'" ../apps/web/src/pages/homeCards.ts | sed "s/path: '.\(.*\)'/\1/" | tr '\n' ' ')"
  for who in grace.ekani samuel.ondoa esther.nkeng ruth.manga; do token="$(signin "$who")"; for page in $pages; do ask "$token" "$page" >/dev/null || true; sleep 0.1; done; done # gently: visitors share the limit on requests
}

start() {
  local url="${1:-}"
  if [ -z "$(docker ps -q -f "name=^$COMPOSE_PROJECT_NAME-web-1\$")" ]; then # before anything is built or written
    if [ -f "$settings" ]; then ports_free "$(of HTTP_PORT)" "$(of HTTPS_PORT)"; else ports_free "${HTTP_PORT:-80}" "${HTTPS_PORT:-443}"; fi
  fi
  if [ ! -f "$settings" ]; then
    [[ "$url" =~ ^https://[A-Za-z0-9.-]+(:[0-9]+)?$ ]] || { echo "Usage: deploy/demo.sh start https://your-address" >&2; exit 2; }
    umask 077; mkdir -p "$data/nginx" "$data/certs"
    local key; key="$(openssl rand -hex 16)"
    local certs="${CERT_DIR:-}"; [ -z "${CERT_EMAIL:-}" ] || certs=""
    if [ -z "$certs" ]; then
      certs="$data/certs"; local host="${url#https://}"; host="${host%%:*}"
      openssl req -x509 -newkey rsa:2048 -nodes -days 90 -subj "/CN=$host" -addext "subjectAltName=DNS:$host" -keyout "$certs/privkey.pem" -out "$certs/fullchain.pem" 2>/dev/null
    fi
    printf 'window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "%s/synthetic", oidcClientId: "", apiBase: "" };\n' "$url" > "$data/config.js"
    chmod 644 "$data/config.js"; chmod 711 "$data"; chmod 755 "$data/nginx" "$data/certs"
    cat > "$settings" <<EOF
RELEASE=demo
DB_ADMIN_PASSWORD=$(openssl rand -hex 24)
DB_MIGRATOR_PASSWORD=$(openssl rand -hex 24)
DB_RUNTIME_PASSWORD=$(openssl rand -hex 24)
AUTH_ISSUER=$url/synthetic
AUTH_JWKS_URI=http://idp:9999/synthetic/jwks
CERT_DIR=$certs
WEB_CONFIG=$data/config.js
COUNTRY_PROFILE=${COUNTRY_PROFILE:-$PWD/country-profile.env}
HTTP_PORT=${HTTP_PORT:-80}
HTTPS_PORT=${HTTPS_PORT:-443}
DEMO_URL=$url
DEMO_NGINX=$data/nginx
DEMO_LINK=$url/enter/$key
CERT_EMAIL=${CERT_EMAIL:-}
EOF
  elif [ -n "${CERT_EMAIL:-}" ] && [ -z "$(of CERT_EMAIL)" ] && [ "$(of CERT_DIR)" = "$data/certs" ]; then echo "CERT_EMAIL=$CERT_EMAIL" >> "$settings" # an earlier demonstration gets the automatic certificate
  fi
  web_rules
  certificate_key
  ./build.sh
  dc up -d --build
  dc restart idp web >/dev/null 2>&1 || true # both read their files only when they start, and an update may have changed them
  local port; port="$(sed -n 's/^HTTPS_PORT=//p' "$settings")"
  for _ in $(seq 1 90); do
    if curl -fsSk "https://localhost:$port/healthz" 2>/dev/null | grep -q '"status":"UP"'; then
      if [ -n "$(of CERT_EMAIL)" ]; then
        if renew; then schedule; else echo "WARNING: no certificate was obtained: does the address point to this server and is port 80 open? Run 'deploy/demo.sh renew' afterwards" >&2; fi
      fi
      first_check
      count_ahead
      echo "Demonstration is running. Access link (share only with people you invite):"; link; return
    fi
    sleep 2
  done
  echo "The application did not start. Last messages:" >&2; dc logs --no-color --tail 40 app migrate seed >&2; exit 1
}

case "${1:-}" in
  start) start "${2:-}" ;;
  link) need; link ;;
  renew) need; renew; schedule ;;
  stop) need; dc down ;;
  open) need; access yes; echo "Open to everyone at $(of DEMO_URL)" ;;
  close) need; access no; echo "Only people with the link get in: $(link)" ;;
  refresh) need; dc down -v; rm -f "$data/checked"; start ;;
  reset) need; dc down -v; if [ -f "$timer.timer" ]; then systemctl disable -q --now medisentria-demo-certificate.timer || true; rm -f "$timer.timer" "$timer.service"; fi; rm -rf "$data" ;;
  *) echo "Usage: deploy/demo.sh start https://your-address | link | renew | open | close | stop | refresh | reset" >&2; exit 2 ;;
esac
