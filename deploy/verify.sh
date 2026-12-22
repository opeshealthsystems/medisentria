#!/usr/bin/env bash
# Boots the whole package with throwaway secrets and a self-signed certificate, checks it, rehearses backup and restore, and removes it.
# Needs: `gradle deployBundle` and `npm run build` already done. Never point this at a real installation.
set -euo pipefail
cd "$(dirname "$0")"
work="$(mktemp -d)"; export COMPOSE_PROJECT_NAME=medisentria-verify
rand() { openssl rand -hex 24; }
export DB_ADMIN_PASSWORD="$(rand)" DB_MIGRATOR_PASSWORD="$(rand)" DB_RUNTIME_PASSWORD="$(rand)"
export AUTH_ISSUER=https://issuer.invalid AUTH_JWKS_URI=https://issuer.invalid/jwks CERT_DIR="$work/certs" WEB_CONFIG="$work/config.js" HTTP_PORT=18081 HTTPS_PORT=18443
export COUNTRY_PROFILE="$work/profile.env"
printf '%s\n' MEDISENTRIA_COUNTRY_CODE=KE MEDISENTRIA_COUNTRY_NAME_EN=Kenya MEDISENTRIA_COUNTRY_NAME_FR=Kenya MEDISENTRIA_TIMEZONE=Africa/Nairobi MEDISENTRIA_CURRENCY=KES MEDISENTRIA_BACKUP_REGIONS=ke-nairobi-1 "MEDISENTRIA_DATA_CONTROLLER_NAME=Example Controller Ltd" > "$COUNTRY_PROFILE"
mkdir -p "$CERT_DIR"; cp ../apps/web/public/config.js "$WEB_CONFIG"
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost -keyout "$CERT_DIR/privkey.pem" -out "$CERT_DIR/fullchain.pem" 2>/dev/null
chmod -R a+rX "$work"
cleanup() { docker compose logs --no-color app migrate | tail -40 > "$work/last.log" 2>/dev/null || true; [ "${1:-0}" = 0 ] || cat "$work/last.log"; docker compose down -v >/dev/null 2>&1; rm -rf "$work"; }
trap 'cleanup $?' EXIT
docker compose up -d --build
for _ in $(seq 1 60); do curl -fsSk https://localhost:18443/healthz 2>/dev/null | grep -q '"status":"UP"' && break; sleep 2; done
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected $3, got $2"; exit 1; fi; }
code() { curl -sk -o /dev/null -w '%{http_code}' "$@"; }
check "health through the proxy" "$(code https://localhost:18443/healthz)" 200
check "web app is served" "$(code https://localhost:18443/sign-in)" 200
check "plain http is redirected" "$(code http://localhost:18081/)" 301
check "API refuses an unsigned caller" "$(code https://localhost:18443/api/v1/foundation/access/me)" 401
check "another country profile is applied" "$(curl -sk https://localhost:18443/api/v1/public/profile | grep -c '"countryCode":"KE".*Example Controller Ltd')" 1
check "other management pages are not exposed" "$(curl -sk https://localhost:18443/actuator/env | grep -c DB_PASSWORD || true)" 0
check "runtime login cannot bypass tenant separation" "$(docker compose exec -T db psql -U postgres -d medisentria -At -c "select rolsuper or rolbypassrls from pg_roles where rolname='medisentria_runtime'")" f
echo "synthetic-verify-passphrase" > "$work/pass"
file="$(BACKUP_PASSPHRASE_FILE="$work/pass" ./backup.sh "$work/backups")"
BACKUP_PASSPHRASE_FILE="$work/pass" ./restore-drill.sh "$file"
echo "PACKAGE VERIFIED"
