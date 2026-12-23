#!/usr/bin/env bash
# Starts (or restarts) the application against an already-migrated disposable PostgreSQL, using the synthetic OIDC provider.
# Usage: dev/real-stack.sh start|restart|stop   Required env: APP_DB_URL APP_DB_USER APP_DB_PASSWORD. Synthetic data only.
set -euo pipefail
cd "$(dirname "$0")/.."
RUN="${RUNNER_TEMP:-/tmp}/medisentria-real-stack"; mkdir -p "$RUN"
IDP_PORT="${IDP_PORT:-9999}"; APP_PORT="${APP_PORT:-8080}"
start_idp() {
  [ -f "$RUN/idp.pid" ] && kill -0 "$(cat "$RUN/idp.pid")" 2>/dev/null && return
  IDP_PORT="$IDP_PORT" node dev/synthetic-idp.mjs > "$RUN/idp.log" 2>&1 & echo $! > "$RUN/idp.pid"
  for _ in $(seq 1 20); do curl -fsS "http://127.0.0.1:$IDP_PORT/synthetic/jwks" >/dev/null 2>&1 && return; sleep 0.5; done
  echo "synthetic identity provider did not start" >&2; exit 1
}
stop_app() { [ -f "$RUN/app.pid" ] && kill "$(cat "$RUN/app.pid")" 2>/dev/null || true; rm -f "$RUN/app.pid"; sleep 2; }
start_app() {
  # A throw-away key, so that test vaccination certificates can be issued; kept while the run lasts because a restart must not change it.
  [ -s "$RUN/cert-public.pem" ] || { openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$RUN/cert-signing.pem" 2>/dev/null; openssl pkey -in "$RUN/cert-signing.pem" -pubout -out "$RUN/cert-public.pem"; }
  export APP_CERTIFICATES_TENANT_ID=11111111-1111-4111-8111-111111111111 APP_CERTIFICATES_SIGNING_KEY_FILE="$RUN/cert-signing.pem" APP_CERTIFICATES_PUBLIC_KEY_FILE="$RUN/cert-public.pem"
  jar="$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' -print -quit)"; test -n "$jar"
  APP_AUTH_ISSUER="http://127.0.0.1:$IDP_PORT/synthetic" APP_AUTH_JWKS_URI="http://127.0.0.1:$IDP_PORT/synthetic/jwks" \
    java -jar "$jar" --server.port="$APP_PORT" >> "$RUN/app.log" 2>&1 & echo $! > "$RUN/app.pid"
  for _ in $(seq 1 60); do
    kill -0 "$(cat "$RUN/app.pid")" 2>/dev/null || { echo "application exited" >&2; tail -40 "$RUN/app.log" >&2; exit 1; }
    curl -fsS "http://127.0.0.1:$APP_PORT/actuator/health" 2>/dev/null | grep -q '"status":"UP"' && return; sleep 1
  done
  echo "application health timed out" >&2; exit 1
}
case "${1:-start}" in
  start) start_idp; start_app ;;
  restart) stop_app; start_app ;;
  stop) stop_app; [ -f "$RUN/idp.pid" ] && kill "$(cat "$RUN/idp.pid")" 2>/dev/null || true ;;
  *) echo "usage: $0 start|restart|stop" >&2; exit 2 ;;
esac
