#!/usr/bin/env bash
# Demonstration installation on one server: the real application with invented data, a test sign-in page and a secret access link.
#   deploy/demo.sh start https://demo.example.org      (needs only Docker; the first start builds everything)
#   deploy/demo.sh link | renew | stop | reset          (reset deletes the demonstration data; renew runs by itself twice a day when CERT_EMAIL was given)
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
    sed -e "s#@KEY@#$key#g" -e "s#@URL@#$url#g" demo/http-demo.conf.in > "$data/nginx/http-demo.conf"
    sed -e "s#@KEY@#$key#g" -e "s#@URL@#$url#g" demo/server-demo.conf.in > "$data/nginx/server-demo.conf"
    printf 'window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "%s/synthetic", oidcClientId: "", apiBase: "" };\n' "$url" > "$data/config.js"
    chmod 644 "$data/nginx/"* "$data/config.js"; chmod 711 "$data"; chmod 755 "$data/nginx" "$data/certs"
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
  certificate_key
  ./build.sh
  dc up -d --build
  local port; port="$(sed -n 's/^HTTPS_PORT=//p' "$settings")"
  for _ in $(seq 1 90); do
    if curl -fsSk "https://localhost:$port/healthz" 2>/dev/null | grep -q '"status":"UP"'; then
      if [ -n "$(of CERT_EMAIL)" ]; then
        if renew; then schedule; else echo "WARNING: no certificate was obtained: does the address point to this server and is port 80 open? Run 'deploy/demo.sh renew' afterwards" >&2; fi
      fi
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
  reset) need; dc down -v; if [ -f "$timer.timer" ]; then systemctl disable -q --now medisentria-demo-certificate.timer || true; rm -f "$timer.timer" "$timer.service"; fi; rm -rf "$data" ;;
  *) echo "Usage: deploy/demo.sh start https://your-address | link | renew | stop | reset" >&2; exit 2 ;;
esac
