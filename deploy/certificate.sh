#!/usr/bin/env bash
# Obtains a free certificate from Let's Encrypt, or renews it when it is close to expiry, and loads it into the running web server. Safe to repeat.
# Called by install.sh and demo.sh, which set: DOMAIN, CERT_EMAIL, CERT_STORE (certbot's own folder), CERT_DIR (what the web server reads), COMPOSE_PROJECT_NAME.
set -euo pipefail
: "${DOMAIN:?}" "${CERT_EMAIL:?}" "${CERT_STORE:?}" "${CERT_DIR:?}" "${COMPOSE_PROJECT_NAME:?}"
image="${CERTBOT_IMAGE:-certbot/certbot:v5.12.1}"
umask 077; mkdir -p "$CERT_STORE" "$CERT_DIR"
# CERTBOT_DOCKER_ARGS and CERTBOT_ARGS exist for the automatic check against a test authority.
# shellcheck disable=SC2086
docker run --rm -v "$CERT_STORE:/etc/letsencrypt" -v "${COMPOSE_PROJECT_NAME}_acme:/var/www/acme" ${CERTBOT_DOCKER_ARGS:-} "$image" \
  certonly --webroot -w /var/www/acme -d "$DOMAIN" --cert-name "$DOMAIN" --email "$CERT_EMAIL" --agree-tos --no-eff-email --non-interactive --keep-until-expiring ${CERTBOT_ARGS:-} >&2
live="$CERT_STORE/live/$DOMAIN"
# The web server may read the folder at any moment, so each file is replaced in one step.
for f in privkey fullchain; do cp -L "$live/$f.pem" "$CERT_DIR/$f.pem.new"; mv "$CERT_DIR/$f.pem.new" "$CERT_DIR/$f.pem"; done
docker exec "$COMPOSE_PROJECT_NAME-web-1" nginx -t -q
docker exec "$COMPOSE_PROJECT_NAME-web-1" nginx -s reload
echo "Certificate loaded, valid until $(openssl x509 -in "$CERT_DIR/fullchain.pem" -noout -enddate | cut -d= -f2)"
