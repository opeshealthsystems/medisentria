#!/usr/bin/env bash
# Demonstration installation on one server: the real application with invented data, a test sign-in page and a secret access link.
#   deploy/demo.sh start https://demo.example.org      (needs only Docker; the first start builds everything)
#   deploy/demo.sh link | stop | reset                 (reset deletes the demonstration data)
# CERT_DIR=/path  folder with fullchain.pem and privkey.pem; without it a self-signed certificate is made and browsers show a warning.
# Anyone with the link can sign in as any invented user. Never put real information in it. This is not a production installation.
set -euo pipefail
cd "$(dirname "$0")"
export COMPOSE_PROJECT_NAME=medisentria-demo
data="$PWD/demo-data"; settings="$data/demo.env"
dc() { docker compose --env-file "$settings" -f compose.yaml -f demo/compose.demo.yaml "$@"; }
need() { [ -f "$settings" ] || { echo "Not started yet: deploy/demo.sh start https://your-address" >&2; exit 1; }; }
link() { sed -n 's/^DEMO_LINK=//p' "$settings"; }

build() {
  local me; me="$(id -u):$(id -g)"
  [ -f ../build/deploy/app.jar ] || docker run --rm -u "$me" -e GRADLE_USER_HOME=/src/.gradle/demo-home -v "$PWD/..:/src" -w /src gradle:9.2.1-jdk25 gradle --no-daemon deployBundle
  [ -f ../apps/web/dist/index.html ] || docker run --rm -u "$me" -e HOME=/tmp -v "$PWD/..:/src" -w /src/apps/web node:22 sh -c 'npm ci && npm run build'
}

start() {
  local url="${1:-}"
  if [ ! -f "$settings" ]; then
    [[ "$url" =~ ^https://[A-Za-z0-9.-]+(:[0-9]+)?$ ]] || { echo "Usage: deploy/demo.sh start https://your-address" >&2; exit 2; }
    umask 077; mkdir -p "$data/nginx" "$data/certs"
    local key; key="$(openssl rand -hex 16)"
    local certs="${CERT_DIR:-}"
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
EOF
  fi
  build
  dc up -d --build
  local port; port="$(sed -n 's/^HTTPS_PORT=//p' "$settings")"
  for _ in $(seq 1 90); do
    if curl -fsSk "https://localhost:$port/healthz" 2>/dev/null | grep -q '"status":"UP"'; then echo "Demonstration is running. Access link (share only with people you invite):"; link; return; fi
    sleep 2
  done
  echo "The application did not start. Last messages:" >&2; dc logs --no-color --tail 40 app migrate seed >&2; exit 1
}

case "${1:-}" in
  start) start "${2:-}" ;;
  link) need; link ;;
  stop) need; dc down ;;
  reset) need; dc down -v; rm -rf "$data" ;;
  *) echo "Usage: deploy/demo.sh start https://your-address | link | stop | reset" >&2; exit 2 ;;
esac
