#!/usr/bin/env bash
# Production installation on one Ubuntu server. Run as root from the downloaded code. The full guide is docs/release/DEPLOYMENT-GUIDE.md.
#   deploy/install.sh prepare      installs what is missing on the server and writes the two files of decisions to fill in
#   deploy/install.sh install      installs and starts everything; safe to run again, it keeps data and passwords
#   deploy/install.sh status       is everything well: service, sign-in, certificate, backups, drills
#   deploy/install.sh update       after downloading a newer version: backs up, updates, and goes back by itself if the new version does not start
#   deploy/install.sh rollback     goes back to the version and data of just before the last update
#   deploy/install.sh backup       backup and audit copy now        deploy/install.sh drill    restore drill now
#   deploy/install.sh restore <medisentria-….dump.gpg>    replaces the data with a backup
#   deploy/install.sh stop | start
# Everything it generates is in /etc/medisentria, readable by root only. Keep a sealed copy of that folder away from the server: without it no backup can be opened.
set -euo pipefail
cd "$(dirname "$0")"; . ./common.sh; . ./ports.sh
usage() { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
certs="$home/certs"; status_dir="$home/status"; previous="$home/previous.env"

prepare() {
  if ! command -v docker >/dev/null || ! docker compose version >/dev/null 2>&1; then
    command -v apt-get >/dev/null || stop "install Docker with Compose first, then run this again"
    say "Installing Docker"; apt-get update -q; DEBIAN_FRONTEND=noninteractive apt-get install -y -q docker.io docker-compose-v2 docker-buildx
  fi
  local missing=() tool
  for tool in openssl gpg curl flock; do command -v "$tool" >/dev/null || missing+=("$tool"); done
  if [ ${#missing[@]} -gt 0 ]; then
    command -v apt-get >/dev/null || stop "these programs are missing: ${missing[*]}"
    say "Installing ${missing[*]}"; apt-get update -q; DEBIAN_FRONTEND=noninteractive apt-get install -y -q openssl gnupg curl util-linux ca-certificates
  fi
  mkdir -p "$home"; chmod 700 "$home"
  [ -f "$decisions" ] || install -m 600 decisions.env.example "$decisions"
  [ -f "$profile" ] || install -m 600 country-profile.env.example "$profile"
  echo "Now fill in these two files, then run: deploy/install.sh install"; echo "  $decisions"; echo "  $profile"
}

problems=()
need() { [ -n "$1" ] || problems+=("$2"); }
check_decisions() {
  [ -f "$decisions" ] && [ -f "$profile" ] || stop "the decision files are missing: deploy/install.sh prepare"
  local v p
  v="$(decision DOMAIN)"; need "$v" "DOMAIN: the web address"
  [ -z "$v" ] || [[ "$v" =~ ^[a-z0-9-]+(\.[a-z0-9-]+)+$ ]] || problems+=("DOMAIN: write only the name, small letters, for example medisentria.com")
  [[ "$(decision DEFAULT_LANGUAGE)" =~ ^(en|fr)?$ ]] || problems+=("DEFAULT_LANGUAGE: en or fr")
  v="$(decision ACCESS_MINUTES)"; [ -z "$v" ] || { [[ "$v" =~ ^[1-9][0-9]?$ ]] && [ "$v" -ge 5 ] && [ "$v" -le 60 ]; } || problems+=("ACCESS_MINUTES: between 5 and 60")
  need "$(value "$profile" MEDISENTRIA_COUNTRY_CODE)" "country profile: MEDISENTRIA_COUNTRY_CODE"
  if [ "$(value "$profile" MEDISENTRIA_COUNTRY_CODE)" != CM ]; then
    for p in COUNTRY_NAME_EN COUNTRY_NAME_FR TIMEZONE CURRENCY BACKUP_REGIONS; do need "$(value "$profile" "MEDISENTRIA_$p")" "country profile: MEDISENTRIA_$p (needed outside Cameroon)"; done
  fi
  need "$(value "$profile" MEDISENTRIA_DATA_CONTROLLER_NAME)" "country profile: MEDISENTRIA_DATA_CONTROLLER_NAME, the organisation legally responsible for the data"
  need "$(value "$profile" MEDISENTRIA_DATA_CONTROLLER_CONTACT)" "country profile: MEDISENTRIA_DATA_CONTROLLER_CONTACT"
  case "$(decision CERTIFICATE)" in
    letsencrypt) need "$(decision CERTIFICATE_EMAIL)" "CERTIFICATE_EMAIL" ;;
    supplied) v="$(decision SUPPLIED_CERT_DIR)"; need "$v" "SUPPLIED_CERT_DIR"; [ -z "$v" ] || { [ -f "$v/fullchain.pem" ] && [ -f "$v/privkey.pem" ]; } || problems+=("SUPPLIED_CERT_DIR: fullchain.pem and privkey.pem are not in $v") ;;
    *) problems+=("CERTIFICATE: letsencrypt or supplied") ;;
  esac
  case "$(decision SIGN_IN)" in
    package) for p in ADMIN1 ADMIN2; do for v in USERNAME NAME EMAIL; do need "$(decision "${p}_$v")" "${p}_$v"; done; done
      [ "$(decision ADMIN1_USERNAME)" != "$(decision ADMIN2_USERNAME)" ] || [ -z "$(decision ADMIN1_USERNAME)" ] || problems+=("the two administrators must be two different people") ;;
    external) for p in EXTERNAL_ISSUER EXTERNAL_JWKS_URI EXTERNAL_CLIENT_ID ORGANISATION_ID ADMIN1_ACCOUNT_ID ADMIN2_ACCOUNT_ID; do need "$(decision "$p")" "$p"; done ;;
    *) problems+=("SIGN_IN: package or external") ;;
  esac
  case "$(decision CITIZEN_SIGN_IN)" in
    ''|off) ;;
    package) [ "$(decision SIGN_IN)" = package ] || problems+=("CITIZEN_SIGN_IN: package needs SIGN_IN=package")
      [[ "$(decision CITIZEN_SELF_REGISTRATION)" =~ ^(yes|no)$ ]] || problems+=("CITIZEN_SELF_REGISTRATION: yes or no")
      [[ "$(decision CITIZEN_SECOND_FACTOR)" =~ ^(required|none)$ ]] || problems+=("CITIZEN_SECOND_FACTOR: required or none") ;;
    external) need "$(decision CITIZEN_EXTERNAL_CLIENT_ID)" "CITIZEN_EXTERNAL_CLIENT_ID"
      for p in ISSUER:JWKS_URI CLAIM:VALUE; do
        [ -z "$(decision "CITIZEN_EXTERNAL_${p%:*}")" ] && [ -z "$(decision "CITIZEN_EXTERNAL_${p#*:}")" ] || { [ -n "$(decision "CITIZEN_EXTERNAL_${p%:*}")" ] && [ -n "$(decision "CITIZEN_EXTERNAL_${p#*:}")" ]; } || problems+=("CITIZEN_EXTERNAL_${p%:*} and CITIZEN_EXTERNAL_${p#*:}: both or neither")
      done
      for p in ISSUER JWKS_URI CLIENT_ID CLAIM VALUE SCOPE; do [[ "$(decision "CITIZEN_EXTERNAL_$p")" != *[\"\\\$\`]* ]] || problems+=("CITIZEN_EXTERNAL_$p: no quotation marks, backslashes or dollar signs"); done ;;
    *) problems+=("CITIZEN_SIGN_IN: off, package or external") ;;
  esac
  v="$(decision ORGANISATION_ID)"; [ -z "$v" ] || is_uuid "$v" || problems+=("ORGANISATION_ID: not a valid number (small letters)")
  for p in BACKUP_DIR AUDIT_COPY_DIR; do v="$(decision "$p")"; need "$v" "$p: where it is kept"; [ -z "$v" ] || [[ "$v" = /* ]] || problems+=("$p: write the full path, starting with /"); done
  [[ "$(decision BACKUP_KEEP_DAYS)" =~ ^[1-9][0-9]*$ ]] || problems+=("BACKUP_KEEP_DAYS: a number of days")
  for p in OPERATOR WITNESS APPROVAL_REFERENCE; do v="$(decision "$p")"; need "$v" "$p"; [[ "$v" =~ ^[A-Za-z0-9_.:-]*$ ]] || problems+=("$p: letters, digits, dot, hyphen and underscore only"); done
  v="$(decision WITNESS)"
  if [ -n "$v" ]; then for p in OPERATOR ADMIN1_USERNAME ADMIN2_USERNAME ADMIN1_ACCOUNT_ID ADMIN2_ACCOUNT_ID; do [ "$v" != "$(decision "$p")" ] || problems+=("WITNESS must be someone other than $p"); done; fi
  if [ ${#problems[@]} -gt 0 ]; then echo "Nothing was installed. These decisions are missing or wrong ($decisions, $profile):" >&2; printf '  - %s\n' "${problems[@]}" >&2; exit 1; fi
}

check_server() {
  local tool v gb
  for tool in docker openssl gpg curl flock; do command -v "$tool" >/dev/null || stop "$tool is missing: deploy/install.sh prepare"; done
  docker info >/dev/null 2>&1 || stop "Docker is not running"
  v="$(docker compose version --short 2>/dev/null | sed 's/^v//')"
  [ "$(printf '%s\n' 2.24.0 "$v" | sort -V | head -1)" = 2.24.0 ] || stop "Docker Compose 2.24 or newer is needed, found '$v'"
  gb=$(( $(sed -n 's/^MemTotal: *\([0-9]*\).*/\1/p' /proc/meminfo) / 1000000 )); [ "$gb" -ge 7 ] || echo "WARNING: $gb GB of memory; 8 GB is the suggested start" >&2
  gb=$(( $(df -Pk . | awk 'NR==2 {print $4}') / 1000000 )); [ "$gb" -ge 10 ] || stop "only $gb GB of disk is free here; at least 10 are needed"
  if [ -z "$(docker ps -q -f "name=^$COMPOSE_PROJECT_NAME-web-1\$")" ]; then
    ports_free 80 443
  fi
  for v in BACKUP_DIR AUDIT_COPY_DIR; do
    mkdir -p "$(decision $v)" && [ -w "$(decision $v)" ] || stop "$v cannot be written to"; chmod 700 "$(decision $v)"
    if [ "$(stat -c %d "$(decision $v)")" = "$(stat -c %d /)" ] && [ "$(decision SAME_DISK_ACCEPTED)" != yes ]; then stop "$v is on the system disk. Mount another disk or a remote folder there, or write SAME_DISK_ACCEPTED=yes and copy the files elsewhere yourself every day"; fi
  done
}

generate() { # once; a second run keeps everything
  local domain sign_in; domain="$(decision DOMAIN)"; sign_in="$(decision SIGN_IN)"
  if [ -f "$settings" ]; then
    [ "$(setting PUBLIC_URL)" = "https://$domain" ] || stop "this server is installed for $(setting PUBLIC_URL); the address cannot be changed in place"
    [ "$(setting SIGN_IN)" = "$sign_in" ] || stop "SIGN_IN cannot be changed on an installed system: account IDs would no longer match the people"
    return 0
  fi
  local organisation issuer jwks client; organisation="$(decision ORGANISATION_ID)"; organisation="${organisation:-$(uuid)}"
  if [ "$sign_in" = package ]; then issuer="https://$domain/auth/realms/medisentria"; jwks=http://signin:8080/auth/realms/medisentria/protocol/openid-connect/certs; client=medisentria-web
  else issuer="$(decision EXTERNAL_ISSUER)"; jwks="$(decision EXTERNAL_JWKS_URI)"; client="$(decision EXTERNAL_CLIENT_ID)"; fi
  umask 077; mkdir -p "$home/realm"
  # A lost settings file must never lead to new passwords for an existing database: it could not be opened any more.
  ! docker volume inspect "${COMPOSE_PROJECT_NAME}_dbdata" >/dev/null 2>&1 || stop "a database already exists but $settings is gone: put back your sealed copy of $home"
  [ -f "$home/backup.passphrase" ] || openssl rand -base64 48 | tr -d '\n' > "$home/backup.passphrase"
  sed -e "s#@URL@#https://$domain#g" -e "s#@TOKEN_SECONDS@#$(token_seconds)#" -e "s#@LOCALE@#$(l="$(decision DEFAULT_LANGUAGE)"; echo "${l:-en}")#" signin/realm.json.in > "$home/realm/medisentria-realm.json"
  chmod 755 "$home/realm"; chmod 644 "$home/realm/medisentria-realm.json" # read by the unprivileged sign-in container; holds no secret
  printf 'window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "%s", oidcClientId: "%s", apiBase: "" };\n' "$issuer" "$client" > "$home/config.js"; chmod 644 "$home/config.js"
  cat > "$settings.new" <<EOF
# Written by deploy/install.sh. Secret: root only. Do not edit; losing it means losing access to the database.
SIGN_IN=$sign_in
PUBLIC_URL=https://$domain
RELEASE=$(release_name)
DB_ADMIN_PASSWORD=$(openssl rand -hex 24)
DB_MIGRATOR_PASSWORD=$(openssl rand -hex 24)
DB_RUNTIME_PASSWORD=$(openssl rand -hex 24)
SIGNIN_DB_PASSWORD=$(openssl rand -hex 24)
SIGNIN_ADMIN_SECRET=$(openssl rand -hex 32)
SIGNIN_REALM_DIR=$home/realm
TOKEN_SECONDS=$(token_seconds)
AUTH_ISSUER=$issuer
AUTH_JWKS_URI=$jwks
ORGANISATION_ID=$organisation
HEAD_OFFICE_ID=$(uuid)
PLATFORM_REGISTER_TENANT_ID=$organisation
CERT_DIR=$certs
WEB_CONFIG=$home/config.js
COUNTRY_PROFILE=$profile
EOF
  mv "$settings.new" "$settings"
}
citizen_realm=medisentria-citizens
citizens() { # every time: the decisions about citizens may change, and an installation made before they existed gets them too
  local mode issuer="" jwks="" client="" claim="" mark="" scope="" staff_client file="$home/realm/$citizen_realm-realm.json" registration=false flow="password only" code_first=false entry
  mode="$(decision CITIZEN_SIGN_IN)"; new_realm=no
  case "$mode" in
    package) issuer="$(setting PUBLIC_URL)/auth/realms/$citizen_realm"; jwks="http://signin:8080/auth/realms/$citizen_realm/protocol/openid-connect/certs"; client=medisentria-citizen
      if [ ! -f "$file" ]; then
        [ "$(decision CITIZEN_SELF_REGISTRATION)" != yes ] || registration=true
        [ "$(decision CITIZEN_SECOND_FACTOR)" != required ] || { flow="password and code"; code_first=true; }
        sed -e "s#@URL@#$(setting PUBLIC_URL)#g" -e "s#@TOKEN_SECONDS@#$(setting TOKEN_SECONDS)#" -e "s#@LOCALE@#$(l="$(decision DEFAULT_LANGUAGE)"; echo "${l:-en}")#" -e "s#@ORGANISATION@#$(setting ORGANISATION_ID)#" -e "s#@FACILITY@#$(setting HEAD_OFFICE_ID)#" \
          -e "s#@REGISTRATION@#$registration#" -e "s#@FLOW@#$flow#" -e "s#@CODE_FIRST@#$code_first#" signin/realm-citizens.json.in > "$file"
        chmod 644 "$file" # holds no secret
        [ -z "$(docker ps -q -f "name=^$COMPOSE_PROJECT_NAME-signin-1\$")" ] || new_realm=yes
      fi ;;
    external) issuer="$(decision CITIZEN_EXTERNAL_ISSUER)"; jwks="$(decision CITIZEN_EXTERNAL_JWKS_URI)"; client="$(decision CITIZEN_EXTERNAL_CLIENT_ID)"; claim="$(decision CITIZEN_EXTERNAL_CLAIM)"; mark="$(decision CITIZEN_EXTERNAL_VALUE)"; scope="$(decision CITIZEN_EXTERNAL_SCOPE)" ;;
  esac
  for entry in "CITIZEN_ISSUER=$issuer" "CITIZEN_JWKS_URI=$jwks" "CITIZEN_CLAIM=$claim" "CITIZEN_VALUE=$mark"; do [ "$(setting "${entry%%=*}")" = "${entry#*=}" ] || put "${entry%%=*}" "${entry#*=}"; done
  staff_client=medisentria-web; packaged || staff_client="$(decision EXTERNAL_CLIENT_ID)"
  # Written into the same file, not replaced: the web server has this very file open.
  printf 'window.__MEDISENTRIA_CONFIG__ = { oidcIssuer: "%s", oidcClientId: "%s", citizenOidcIssuer: "%s", citizenOidcClientId: "%s", citizenOidcScope: "%s", apiBase: "" };\n' "$(setting AUTH_ISSUER)" "$staff_client" "$issuer" "$client" "$scope" > "$home/config.js"; chmod 644 "$home/config.js"
}
citizen_choices() { # once the sign-in service runs: the decisions in force, also for accounts that exist already
  [ -f "$home/realm/$citizen_realm-realm.json" ] || return 0
  if [ "$(decision CITIZEN_SIGN_IN)" = package ]; then ./accounts.sh --citizens choices "$(decision CITIZEN_SELF_REGISTRATION)" "$(decision CITIZEN_SECOND_FACTOR)" </dev/null; else ./accounts.sh --citizens choices off </dev/null; fi
}
token_seconds() { local m; m="$(decision ACCESS_MINUTES)"; echo $(( ${m:-30} * 60 )); }
release_name() { date -u +r%Y%m%dt%H%M%S; }

supplied_certificate() { # checks before it replaces the one in use
  local from; from="$(decision SUPPLIED_CERT_DIR)"
  openssl x509 -in "$from/fullchain.pem" -noout -checkend 0 >/dev/null || stop "the supplied certificate has expired"
  openssl x509 -in "$from/fullchain.pem" -noout -checkhost "$(decision DOMAIN)" | grep -q 'does match' || stop "the supplied certificate is not for $(decision DOMAIN)"
  [ "$(openssl x509 -in "$from/fullchain.pem" -noout -pubkey)" = "$(openssl pkey -in "$from/privkey.pem" -pubout 2>/dev/null)" ] || stop "the supplied key does not belong to the supplied certificate"
  umask 077; mkdir -p "$certs"; for f in privkey fullchain; do cp -L "$from/$f.pem" "$certs/$f.pem.new"; mv "$certs/$f.pem.new" "$certs/$f.pem"; done
}
first_certificate() { # the web server needs one to start; Let's Encrypt then checks the address through that web server
  if [ "$(decision CERTIFICATE)" = supplied ]; then supplied_certificate; return; fi
  [ ! -f "$certs/fullchain.pem" ] || return 0
  umask 077; mkdir -p "$certs"
  openssl req -x509 -newkey rsa:2048 -nodes -days 7 -subj "/CN=$(decision DOMAIN)" -keyout "$certs/privkey.pem" -out "$certs/fullchain.pem" 2>/dev/null
}
certificate() {
  if [ "$(decision CERTIFICATE)" = supplied ]; then supplied_certificate; docker exec "$COMPOSE_PROJECT_NAME-web-1" nginx -s reload; echo "Certificate loaded"; return; fi
  DOMAIN="$(decision DOMAIN)" CERT_EMAIL="$(decision CERTIFICATE_EMAIL)" CERT_STORE="$home/letsencrypt" CERT_DIR="$certs" ./certificate.sh
}

local_curl() { curl -sk --noproxy '*' --max-time 10 --resolve "$(decision DOMAIN):443:127.0.0.1" "$@"; }
healthy() {
  local_curl "$(setting PUBLIC_URL)/healthz" | grep -q '"status":"UP"' || return 1
  ! packaged || local_curl "$(setting AUTH_ISSUER)/.well-known/openid-configuration" | grep -q "\"issuer\":\"$(setting AUTH_ISSUER)\"" || return 1
  [ "$(setting CITIZEN_ISSUER)" != "$(setting PUBLIC_URL)/auth/realms/$citizen_realm" ] || local_curl "$(setting CITIZEN_ISSUER)/.well-known/openid-configuration" | grep -q "\"issuer\":\"$(setting CITIZEN_ISSUER)\""
}
wait_healthy() { local _; for _ in $(seq 1 "${MEDISENTRIA_WAIT:-120}"); do ! healthy || return 0; sleep 2; done; return 1; }

first_administrators() {
  [ ! -f "$home/first-administrators.done" ] || return 0
  say "Creating the first two administrators"
  local one two handover="$home/first-accounts.txt" n
  if packaged; then
    for n in 1 2; do
      if ! ./accounts.sh show "$(decision ADMIN${n}_USERNAME)" >/dev/null 2>&1 </dev/null; then
        (umask 077; ./accounts.sh add --username "$(decision ADMIN${n}_USERNAME)" --name "$(decision ADMIN${n}_NAME)" --email "$(decision ADMIN${n}_EMAIL)" >> "$handover" </dev/null) || stop "administrator $n could not be created"
      fi
    done
    one="$(account_id 1)"; two="$(account_id 2)"
  else one="$(decision ADMIN1_ACCOUNT_ID)"; two="$(decision ADMIN2_ACCOUNT_ID)"; fi
  if dc run --rm --no-deps -T -e BOOTSTRAP_TENANT_ID="$(setting ORGANISATION_ID)" -e BOOTSTRAP_ADMIN="$one" -e BOOTSTRAP_SECOND_ADMIN="$two" -e BOOTSTRAP_OPERATOR="$(decision OPERATOR)" -e BOOTSTRAP_WITNESS="$(decision WITNESS)" -e BOOTSTRAP_APPROVAL_REF="$(decision APPROVAL_REFERENCE)" \
      migrate java -cp '/srv/bootstrap/classes:/srv/bootstrap/lib/*' com.opeshealth.medisentria.bootstrap.FirstAdminBootstrap </dev/null; then
    date -u +%FT%TZ > "$home/first-administrators.done"
  else stop "the first administrators were not given access: see the message above"; fi
  ! packaged || echo "Their account IDs and temporary passwords are in $handover. Hand them over in person, then delete that file."
}
account_id() { ./accounts.sh list </dev/null | awk -F, -v u="$(decision "ADMIN$1_USERNAME")" '$1==u {print $2}'; }

schedule() {
  [ "${MEDISENTRIA_SCHEDULE:-yes}" = yes ] || return 0 # the automatic check runs the jobs itself
  [ -d /run/systemd/system ] || stop "this server has no systemd, so nothing would run the daily backup"
  local job when
  for job in daily weekly certificate; do
    case $job in daily) when='*-*-* 02:17:00';; weekly) when='Sun *-*-* 03:41:00';; certificate) when='*-*-* 05,17:23:00';; esac
    cat > "/etc/systemd/system/medisentria-$job.service" <<EOF
[Unit]
Description=MEDISENTRIA $job job
After=docker.service
[Service]
Type=oneshot
Environment="MEDISENTRIA_HOME=$home" "COMPOSE_PROJECT_NAME=$COMPOSE_PROJECT_NAME"
ExecStart=$PWD/install.sh job $job
EOF
    cat > "/etc/systemd/system/medisentria-$job.timer" <<EOF
[Unit]
Description=MEDISENTRIA $job job
[Timer]
OnCalendar=$when
RandomizedDelaySec=600
Persistent=true
[Install]
WantedBy=timers.target
EOF
  done
  systemctl daemon-reload; systemctl enable -q --now medisentria-daily.timer medisentria-weekly.timer medisentria-certificate.timer
}

exclusive() { mkdir -p "$status_dir"; exec 9>"$home/.lock"; flock -w 3600 9 || stop "another task is still running"; }
backup_now() { BACKUP_PASSPHRASE_FILE="$home/backup.passphrase" ./backup.sh "$(decision BACKUP_DIR)"; }
run_daily() {
  local file days; file="$(backup_now)" || return 1; echo "Backup: $file"
  ./audit-copy.sh "$(decision AUDIT_COPY_DIR)" || return 1
  days="$(decision BACKUP_KEEP_DAYS)" # old copies go only after a new one succeeded
  find "$(decision BACKUP_DIR)" -maxdepth 1 -type f \( -name 'medisentria-*.gpg' -o -name 'signin-*.gpg' \) -mtime "+$days" -delete
}
partner() { local name; name="$(basename "$1")"; echo "$(dirname "$1")/signin-${name#medisentria-}"; } # the sign-in backup of the same moment
run_weekly() {
  local file; file="$(ls "$(decision BACKUP_DIR)"/medisentria-*.dump.gpg 2>/dev/null | tail -1 || true)"; [ -n "$file" ] || { echo "no backup found" >&2; return 1; }
  BACKUP_PASSPHRASE_FILE="$home/backup.passphrase" ./restore-drill.sh "$file" </dev/null || return 1
  ! packaged || BACKUP_PASSPHRASE_FILE="$home/backup.passphrase" ./restore-drill.sh "$(partner "$file")" </dev/null
}
job() { # result kept for "status"
  local result; [[ "$1" =~ ^(daily|weekly|certificate)$ ]] || usage
  exclusive
  # A child process, so that a failing step stops the job (inside "if" bash would carry on).
  if ./install.sh run "$1" 2>&1 | tee "$status_dir/$1.log"; then result=OK; else result=FAILED; fi
  echo "$result $(date -u +%s) $(date -u +%FT%TZ)" > "$status_dir/$1"; [ $result = OK ]
}

start_release() { dc up -d --no-build --remove-orphans; wait_healthy; }
stop_people() { dc stop web app $(! packaged || echo signin) >/dev/null 2>&1; }
restore_database() { # <database> <owner> <file>: loads beside the live one, then swaps; the replaced data is kept under another name until the next restore
  local sql=(docker exec -i -e PGOPTIONS=--client-min-messages=warning "$COMPOSE_PROJECT_NAME-db-1" psql -U postgres -d postgres -X -q -v ON_ERROR_STOP=1)
  "${sql[@]}" -c "drop database if exists $1_incoming" -c "create database $1_incoming owner $2" -c "revoke all on database $1_incoming from public"
  gpg --batch --quiet --decrypt --passphrase-file "$home/backup.passphrase" "$3" | docker exec -i "$COMPOSE_PROJECT_NAME-db-1" pg_restore -U postgres -d "$1_incoming" --exit-on-error
  [ "$1" != medisentria ] || "${sql[@]}" -c "grant connect on database medisentria_incoming to medisentria_runtime"
  "${sql[@]}" -c "drop database if exists $1_replaced with (force)" -c "select pg_terminate_backend(pid) from pg_stat_activity where datname in ('$1','$1_incoming')" >/dev/null 2>&1
  "${sql[@]}" -c "begin; alter database $1 rename to $1_replaced; alter database $1_incoming rename to $1; commit"
}
restore_files() { # <health backup>
  local signin; signin="$(partner "$1")"
  [ -f "$1" ] || stop "no such file: $1"; ! packaged || [ -f "$signin" ] || stop "the sign-in backup that belongs to it is missing: $signin"
  stop_people; restore_database medisentria medisentria_migrator "$1"; ! packaged || restore_database signin signin "$signin"
}
confirm() { [ "${CONFIRM:-}" = yes ] || { read -r -p "$1 Type yes to go on: " answer && [ "$answer" = yes ]; } || stop "nothing was changed"; }

go_back() {
  [ -f "$previous" ] || stop "there is no earlier version to go back to"
  say "Going back to the previous version and its data"
  restore_files "$(value "$previous" BACKUP)"
  put RELEASE "$(value "$previous" RELEASE)"
  start_release || stop "the previous version did not start either: deploy/install.sh logs, and keep $home and the backups untouched"
  rm -f "$previous"; echo "The previous version is running again. The data of the failed version is kept as database medisentria_replaced."
}

case "${1:-}" in
  prepare) root "$@"; prepare ;;
  install)
    root "$@"; check_decisions; check_server; exclusive; generate; citizens; first_certificate
    say "Building (the first time takes several minutes)"; ./build.sh
    say "Starting"; dc build; [ -n "$(docker ps -q -f "name=^$COMPOSE_PROJECT_NAME-web-1\$")" ] || ports_free 80 443 # building takes minutes: look again
    dc up -d --no-build --remove-orphans
    [ "$new_realm" = no ] || dc restart signin # it reads new account types only when it starts
    wait_healthy || { dc logs --no-color --tail 40 app migrate >&2; ! packaged || dc logs --no-color --tail 40 signin signin-db >&2; stop "the system did not start; the last messages are above"; }
    citizen_choices || stop "the system runs, but the decisions about citizens' accounts were not applied: run install again"
    say "Certificate"; certificate || stop "the system runs, but the certificate was not obtained: does $(decision DOMAIN) point to this server and is port 80 open? Then run install again"
    first_administrators
    say "First backup, audit copy and restore drill"; exec 9>&-
    ./install.sh job daily; ./install.sh job weekly; ./install.sh job certificate >/dev/null; schedule
    echo; echo "Installed: $(setting PUBLIC_URL)"; echo "Organisation number: $(setting ORGANISATION_ID)"
    echo "Do now: 1) keep a sealed copy of $home away from this server; 2) hand over the first accounts; 3) follow 'Checks after installing' in docs/release/DEPLOYMENT-GUIDE.md" ;;
  update)
    root "$@"; installed; check_decisions; check_server; exclusive
    old="$(setting RELEASE)"; docker image inspect "medisentria-app:$old" "medisentria-web:$old" >/dev/null 2>&1 || stop "the running version is not on this server any more, so there would be no way back: run install"
    say "Building the new version (people can keep working)"; [ "${MEDISENTRIA_KEEP_BUILD:-}" = yes ] || ./build.sh --fresh
    new="$(release_name)"; RELEASE="$new" dc build
    # People are stopped before the backup, so that going back loses nothing they entered.
    say "Stopping and backing up"; stop_people; trap 'dc up -d --no-build >/dev/null 2>&1 || true' EXIT; file="$(backup_now)"; trap - EXIT
    printf 'RELEASE=%s\nBACKUP=%s\n' "$old" "$file" > "$previous"
    put RELEASE "$new"; citizens
    say "Starting the new version"
    if ! start_release; then dc logs --no-color --tail 40 app migrate >&2 || true; echo "The new version did not start." >&2; go_back; exit 1; fi
    citizen_choices || echo "WARNING: the decisions about citizens' accounts were not applied: run install again" >&2
    docker images --format '{{.Repository}}:{{.Tag}}' | grep -E '^medisentria-(app|web|signin):r[0-9]' | grep -vE ":($old|$new)\$" | xargs -r docker rmi >/dev/null 2>&1 || true
    schedule; echo "Updated. To go back: deploy/install.sh rollback" ;;
  rollback) root "$@"; installed; [ -f "$previous" ] || stop "there is no earlier version to go back to"
    confirm "Everything entered since the last update will be lost."; exclusive; go_back; echo "Also put the downloaded code back to that version before the next install or update." ;;
  restore) root "$@"; installed; [ -n "${2:-}" ] || usage; [ -f "$2" ] || stop "no such file: $2"
    confirm "All data now in the system will be replaced by $(basename "$2")."; exclusive; file="$(realpath "$2")"; restore_files "$file"
    start_release || stop "the restored system did not start: deploy/install.sh logs"
    echo "Restored. The data that was replaced is kept as database medisentria_replaced. The next audit copy raises an alarm if events were lost: see the guide." ;;
  backup) root "$@"; installed; ./install.sh job daily ;;
  drill) root "$@"; installed; ./install.sh job weekly ;;
  job) root "$@"; installed; job "${2:-}" ;;
  run) root "$@"; installed; case "${2:-}" in daily) run_daily;; weekly) run_weekly;; certificate) certificate;; *) usage;; esac ;;
  status)
    root "$@"; installed; bad=0; note() { echo "$1  $2"; [ "$1" = "ok     " ] || bad=1; }
    if healthy; then note "ok     " "the system answers, sign-in included"; else note "PROBLEM" "the system or its sign-in does not answer: deploy/install.sh logs"; fi
    if openssl x509 -in "$certs/fullchain.pem" -noout -checkend 1209600 >/dev/null; then note "ok     " "certificate valid until $(openssl x509 -in "$certs/fullchain.pem" -noout -enddate | cut -d= -f2)"; else note "PROBLEM" "the certificate ends within 14 days"; fi
    for entry in daily:2:"backup and audit copy" weekly:8:"restore drill" certificate:2:"certificate renewal check"; do
      IFS=: read -r name days text <<< "$entry"; { read -r result at when < "$status_dir/$name"; } 2>/dev/null || { result=NEVER; at=0; when=-; }
      if [ "$result" = OK ] && [ $(( $(date +%s) - at )) -lt $(( days * 86400 )) ]; then note "ok     " "$text: $when"; else note "PROBLEM" "$text: $result $when (details: $status_dir/$name.log)"; fi
    done
    used="$(df -P "$(docker info -f '{{.DockerRootDir}}')" | awk 'NR==2 {print $5+0}')"; if [ "$used" -lt 80 ]; then note "ok     " "disk $used% full"; else note "PROBLEM" "disk $used% full"; fi
    exit $bad ;;
  logs) root "$@"; installed; dc logs --no-color --tail 200 ;;
  stop) root "$@"; installed; dc stop ;;
  start) root "$@"; installed; start_release || stop "the system did not start: deploy/install.sh logs"; echo "Running" ;;
  *) usage ;;
esac
