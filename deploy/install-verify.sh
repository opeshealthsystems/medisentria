#!/usr/bin/env bash
# Installs the production package from nothing with invented decisions, and checks it: refusals, certificate, two-step sign-in, closed pages, repeat, update, automatic return, rollback, restore.
# Needs root, Docker, python3 and free ports 80 and 443. Removes what it made. Never run it on a server with a real installation.
set -euo pipefail
cd "$(dirname "$0")"
[ "$(id -u)" = 0 ] || { echo "run as root" >&2; exit 1; }
[ ! -e /etc/medisentria ] || { echo "/etc/medisentria exists: stop, a real installation is here" >&2; exit 1; }
work="$(mktemp -d)"; chmod 711 "$work"; domain=medisentria.test; url="https://$domain"
export MEDISENTRIA_HOME="$work/home" COMPOSE_PROJECT_NAME=medisentria-verify MEDISENTRIA_KEEP_BUILD=yes MEDISENTRIA_WAIT=60 MEDISENTRIA_SCHEDULE=no
[ "${CI:-}" != true ] || MEDISENTRIA_SCHEDULE=yes
h="$MEDISENTRIA_HOME"; db=medisentria-verify-db-1
cleanup() {
  [ "$1" = 0 ] || { for c in app migrate signin signin-db web; do docker logs --tail 40 "medisentria-verify-$c-1" 2>&1 | sed "s/^/[$c] /"; done; cat "$h"/status/*.log 2>/dev/null; docker logs --tail 20 verify-acme 2>&1; } || true
  if [ "$MEDISENTRIA_SCHEDULE" = yes ]; then systemctl disable -q --now medisentria-{daily,weekly,certificate}.timer || true; rm -f /etc/systemd/system/medisentria-{daily,weekly,certificate}.*; fi
  [ ! -f "$work/app.jar" ] || cp "$work/app.jar" ../build/deploy/app.jar
  docker rm -f verify-acme >/dev/null 2>&1 || true; docker ps -aq -f label=com.docker.compose.project=medisentria-verify | xargs -r docker rm -f >/dev/null 2>&1 || true
  docker volume rm medisentria-verify_acme medisentria-verify_dbdata >/dev/null 2>&1 || true; docker network rm medisentria-verify_default >/dev/null 2>&1 || true
  docker network rm verify-acme >/dev/null 2>&1 || true
  docker images --format '{{.Repository}}:{{.Tag}}' | grep -E '^medisentria-(app|web|signin):r[0-9]' | xargs -r docker rmi >/dev/null 2>&1 || true; rm -rf "$work"
}
trap 'cleanup $?' EXIT
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected $3, got $2"; exit 1; fi; }
code() { curl -sk --noproxy '*' -o /dev/null -w '%{http_code}' --path-as-is --resolve "$domain:443:127.0.0.1" --resolve "$domain:80:127.0.0.1" "$@"; }
sql() { docker exec "$db" psql -U postgres -d "$1" -X -At -c "$2"; }
serial() { openssl s_client -connect 127.0.0.1:443 -servername "$domain" </dev/null 2>/dev/null | openssl x509 -noout "$1"; }
signin() { python3 signin/verify-signin.py "$1" "$work/users.json" "$url" "${@:2}"; }

# A test certificate authority (Pebble, made by Let's Encrypt for this purpose) checks the address and issues exactly as the real one does.
mkdir "$work/acme"
if [ -n "${PEBBLE_BIN:-}" ]; then cp "$PEBBLE_BIN" "$work/acme/pebble"; else docker run --rm -e CGO_ENABLED=0 -e GOBIN=/out -v "$work/acme:/out" golang:1.25-alpine go install github.com/letsencrypt/pebble/v2/cmd/pebble@v2.8.0; fi
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=verify-acme -keyout "$work/acme/key.pem" -out "$work/acme/cert.pem" 2>/dev/null
echo '{"pebble":{"listenAddress":"0.0.0.0:14000","managementListenAddress":"0.0.0.0:15000","certificate":"/acme/cert.pem","privateKey":"/acme/key.pem","httpPort":80,"tlsPort":443,"profiles":{"default":{"description":"test","validityPeriod":7776000}}}}' > "$work/acme/config.json"
chmod -R a+rX "$work/acme"; docker network create verify-acme >/dev/null
docker run -d --name verify-acme --network verify-acme --add-host "$domain:host-gateway" -e PEBBLE_VA_NOSLEEP=1 -e PEBBLE_WFE_NONCEREJECT=0 -v "$work/acme:/acme:ro" nginx:1.29-alpine /acme/pebble -config /acme/config.json >/dev/null
export CERTBOT_DOCKER_ARGS="--network verify-acme" CERTBOT_ARGS="--server https://verify-acme:14000/dir --no-verify-ssl"

./build.sh
./install.sh prepare >/dev/null
refusal="$(./install.sh install 2>&1 || true)"
for missing in DOMAIN "DATA_CONTROLLER_NAME" BACKUP_DIR AUDIT_COPY_DIR ADMIN1_USERNAME OPERATOR WITNESS; do check "refuses to install without: $missing" "$(grep -c -m1 "^  - .*$missing" <<< "$refusal" || true)" 1; done
python3 -m http.server 18099 --bind "$(hostname -I | cut -d" " -f1)" >/dev/null 2>&1 & busy=$!; sleep 1
check "a port used on one network address only is noticed" "$(. ./ports.sh; [ -n "$(port_user 18099)" ] && [ -z "$(port_user 18098)" ] && echo yes)" yes; kill "$busy"; wait "$busy" 2>/dev/null || true
check "nothing was started" "$(docker ps -aq -f name=medisentria-verify- | wc -l)" 0
set_to() { sed -i "s|^$2=.*|$2=$3|" "$h/$1"; }
set_to country-profile.env MEDISENTRIA_COUNTRY_CODE ""
check "refuses to install without a country" "$(./install.sh install 2>&1 | grep -c 'MEDISENTRIA_COUNTRY_CODE$' || true)" 1
set_to country-profile.env MEDISENTRIA_COUNTRY_CODE CM; set_to country-profile.env MEDISENTRIA_DATA_CONTROLLER_NAME "Invented Controller"; set_to country-profile.env MEDISENTRIA_DATA_CONTROLLER_CONTACT controller@example.org
for d in DOMAIN=$domain CERTIFICATE_EMAIL=technician@example.org "BACKUP_DIR=$work/backups" "AUDIT_COPY_DIR=$work/audit" ADMIN1_USERNAME=first.admin "ADMIN1_NAME=Ada Invented" ADMIN1_EMAIL=ada@example.org \
  ADMIN2_USERNAME=second.admin "ADMIN2_NAME=Bea O'Invented" ADMIN2_EMAIL=bea@example.org OPERATOR=an.operator WITNESS=first.admin APPROVAL_REFERENCE=verify-1; do set_to decisions.env "${d%%=*}" "${d#*=}"; done
check "the witness cannot be an administrator" "$(./install.sh install 2>&1 | grep -c 'WITNESS must be someone other' || true)" 1
set_to decisions.env WITNESS a.witness
if [ "$(stat -c %d "$work")" = "$(stat -c %d /)" ]; then said="$(./install.sh install 2>&1 || true)"; check "backups on the system disk need an explicit yes (it said: $(tail -1 <<< "$said"))" "$(grep -c "is on the system disk" <<< "$said" || true)" 1; fi
set_to decisions.env SAME_DISK_ACCEPTED yes

./install.sh install
check "the certificate comes from the authority" "$(serial -issuer | grep -c Pebble)" 1
check "secrets are readable by root only" "$(stat -c %a "$h" "$h/medisentria.env" "$h/backup.passphrase" "$h/first-accounts.txt" | tr '\n' ' ')" "700 600 600 600 "
check "status is good after installing" "$(./install.sh status | grep -vc '^ok' || true)" 0
check "backups are encrypted, both databases" "$(find "$work/backups" -type f ! -name '*.gpg' | wc -l) $(ls "$work/backups" | grep -Ec '^(medisentria|signin)-.*\.dump\.gpg$')" "0 2"
check "the health login cannot open the sign-in database, nor the reverse" "$(sql postgres "select has_database_privilege('medisentria_runtime','signin','connect') or has_database_privilege('signin','medisentria','connect')")" f
mapfile -t temporary < <(sed -n 's/^Temporary password: //p' "$h/first-accounts.txt")
signin enrol first.admin "${temporary[0]}" second.admin "${temporary[1]}"

for path in /auth/ /auth/admin/ /auth/admin/master/console/ /auth/admin/realms /auth/realms/master /auth/realms/master/protocol/openid-connect/token /auth/realms/medisentria /auth/realms/medisentria/account/ /auth/realms/medisentria/protocol/openid-connect/registrations \
  /auth/realms/medisentria/protocol/openid-connect/userinfo /auth/realms/medisentria/protocol/openid-connect/token/introspect /auth/realms/medisentria/clients-registrations/default /auth/metrics /auth/health \
  '/auth/realms/medisentria/login-actions/..;/..;/..;/admin/' '/auth/realms/medisentria/login-actions/../../../admin/' '/auth/realms/medisentria/login-actions/%2e%2e/%2e%2e/%2e%2e/admin/' '/auth/resources/../admin/' '/auth/resources/%252e%252e/admin/'; do check "closed: $path" "$(code "$url$path")" 404; done
check "the sign-in service offers no administration pages even inside" "$(docker exec medisentria-verify-web-1 wget -q -O /dev/null http://signin:8080/auth/admin/master/console/ 2>&1 | grep -c 404)" 1
check "only the web server is reachable from outside" "$(docker ps -f name=medisentria-verify- --format '{{.Names}} {{.Ports}}' | grep -c -- '->' )" 1
check "the API refuses an unsigned caller" "$(code "$url/api/v1/foundation/access/me")" 401
check "plain http is redirected" "$(code "http://$domain/")" 301

# Accounts for citizens: refused while undecided, then switched on in the running installation, tried like a person would, and closed again.
set_to decisions.env CITIZEN_SIGN_IN package
check "citizens' accounts need two decisions" "$(./install.sh install 2>&1 | grep -Ec '^  - CITIZEN_(SELF_REGISTRATION|SECOND_FACTOR)' || true)" 2
set_to decisions.env CITIZEN_SELF_REGISTRATION yes; set_to decisions.env CITIZEN_SECOND_FACTOR required; ./install.sh install >/dev/null
python3 signin/verify-signin.py citizen "$work/citizen.json" "$url"
check "the web app knows the citizens' own sign-in" "$(curl -sk --noproxy '*' --resolve "$domain:443:127.0.0.1" "$url/config.js" | grep -c 'citizenOidcIssuer: "https://medisentria.test/auth/realms/medisentria-citizens"')" 1
check "a citizen is not among the staff accounts" "$(./accounts.sh list | grep -c invented.citizen || true) $(./accounts.sh --citizens list | grep -c '^invented.citizen,.*,true,true')" "0 1"
set_to decisions.env CITIZEN_SELF_REGISTRATION no; ./install.sh install >/dev/null
python3 signin/verify-signin.py citizen-closed "$work/citizen.json" "$url"
for path in admin account registrations; do check "closed for citizens too: $path" "$(code "$url/auth/realms/medisentria-citizens/$path")" 404; done

settings_before="$(sha256sum < "$h/medisentria.env")"; grants_before="$(sql medisentria 'select count(*) from access_grant')"
./install.sh install >/dev/null
check "installing again changes no secret" "$(sha256sum < "$h/medisentria.env")" "$settings_before"
check "installing again creates no access" "$(sql medisentria 'select count(*) from access_grant')" "$grants_before"
number="$(serial -serial)"; CERTBOT_ARGS="$CERTBOT_ARGS --force-renewal" ./install.sh job certificate >/dev/null
for _ in 1 2 3 4 5; do [ "$(serial -serial)" = "$number" ] || break; sleep 1; done # the web server changes over within a moment
check "a renewed certificate is loaded without a restart" "$([ "$(serial -serial)" != "$number" ] && echo new)" new
if [ "$MEDISENTRIA_SCHEDULE" = yes ]; then check "the scheduled jobs exist and run" "$(systemctl start medisentria-daily.service && systemctl list-timers 'medisentria-*' --no-legend | wc -l)" 3; fi

./accounts.sh add --username left.person --name "Left Person" --email left@example.org | grep -q '^Account ID: ' ; ./accounts.sh disable left.person >/dev/null
check "a person who left is shown as closed" "$(./accounts.sh list | grep -c '^left.person,.*,false,false')" 1
check "a second account with the same name is refused" "$(./accounts.sh add --username left.person --name "Left Person" --email left@example.org 2>&1 | grep -c 'already exists')" 1

release="$(sed -n 's/^RELEASE=//p' "$h/medisentria.env")"
./install.sh update
check "an update runs a new version" "$([ "$(sed -n 's/^RELEASE=//p' "$h/medisentria.env")" != "$release" ] && echo new)" new
signin again
sql medisentria "create table entered_after_update(x int)" >/dev/null
check "going back needs a yes" "$(./install.sh rollback </dev/null 2>&1 | grep -c 'nothing was changed')" 1
CONFIRM=yes ./install.sh rollback
check "going back returns the version and the data" "$(sed -n 's/^RELEASE=//p' "$h/medisentria.env") $(sql medisentria "select count(*) from pg_tables where tablename='entered_after_update'") $(sql medisentria_replaced "select count(*) from pg_tables where tablename='entered_after_update'")" "$release 0 1"
signin again

cp ../build/deploy/app.jar "$work/app.jar"; echo broken > ../build/deploy/app.jar
check "an update that does not start goes back by itself" "$(./install.sh update 2>&1 | tee "$work/broken.log" | grep -c 'The previous version is running again')" 1
cp "$work/app.jar" ../build/deploy/app.jar
check "the earlier version is in use" "$(sed -n 's/^RELEASE=//p' "$h/medisentria.env")" "$release"
signin again

sql medisentria "create table entered_after_backup(x int)" >/dev/null
CONFIRM=yes ./install.sh restore "$(ls "$work"/backups/medisentria-*.dump.gpg | tail -1)"
check "a restore brings back the moment of the backup" "$(sql medisentria "select count(*) from pg_tables where tablename='entered_after_backup'")" 0
signin again
sql medisentria "alter table audit_event disable trigger user; update audit_event set hash=repeat('0',64) where seq=$(cut -d' ' -f2 "$work/audit/last-copied.txt"); alter table audit_event enable trigger user" >/dev/null
check "a rewritten history raises the alarm in the daily job" "$(./install.sh job daily 2>&1 | grep -c ALARM)" 1
check "status then reports the problem" "$(./install.sh status | grep -c 'PROBLEM.*audit copy')" 1
echo "INSTALLATION VERIFIED"
