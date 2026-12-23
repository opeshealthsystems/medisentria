#!/usr/bin/env bash
# Accounts of the packaged sign-in service. Run on the server as root; there is no web page for this, on purpose.
#   deploy/accounts.sh add --username jean.dupont --name "Jean Dupont" --email jean@example.org [--facility <number>] [--organisation <number>]
#   deploy/accounts.sh list | show <username> | disable <username> | enable <username>
#   deploy/accounts.sh new-password <username>     a new temporary password (forgotten or leaked)
#   deploy/accounts.sh new-code <username>         a new second factor (lost or replaced telephone); also gives a new temporary password
#   deploy/accounts.sh move <username> --facility <number>
#   deploy/accounts.sh --citizens add --username paul | list | show | disable | enable | new-password | new-code      accounts of the citizen app, kept apart from staff
# An account only lets a person sign in. What they may do is requested and approved by two people inside the application, using the account ID shown here.
set -euo pipefail
cd "$(dirname "$0")"; . ./common.sh
citizens=no; if [ "${1:-}" = --citizens ]; then citizens=yes; shift; fi
root "$@"; installed; packaged || stop "this installation uses an external sign-in provider: manage accounts there"
box="$COMPOSE_PROJECT_NAME-signin-1"; session="/tmp/k-$$-$RANDOM"; realm=medisentria
if [ $citizens = yes ]; then realm=medisentria-citizens; [ -f "$home/realm/$realm-realm.json" ] || stop "citizens have no accounts here: see CITIZEN_SIGN_IN in $decisions"; fi
second_factor() { [ $citizens = no ] || [ "$(decision CITIZEN_SECOND_FACTOR)" = required ]; }
kc() { docker exec -i -e KC_CLI_CLIENT_SECRET="$secret" "$box" /opt/keycloak/bin/kcadm.sh "$@" --config "$session"; }
secret="$(setting SIGNIN_ADMIN_SECRET)"
trap 'docker exec "$box" rm -f "$session" >/dev/null 2>&1 || true' EXIT
kc config credentials --server http://localhost:8080/auth --realm master --client medisentria-installer >/dev/null 2>&1 || stop "the sign-in service does not answer: deploy/install.sh status"
password() { echo "$(openssl rand -base64 18 | tr '+/' 'xy')-7a"; }
username() { [[ "${1:-}" =~ ^[a-z0-9][a-z0-9.-]{2,59}$ ]] || stop "user name: small letters, digits, dot and hyphen, at least 3 characters"; }
id_of() { kc get users -r $realm -q "username=$1" -q exact=true --fields id --format csv --noquotes | tr -d '\r'; }
known() { username "${1:-}"; id="$(id_of "$1")"; [ -n "$id" ] || stop "no account called $1"; }
end_sessions() { kc create "users/$id/logout" -r $realm >/dev/null 2>&1 || true; }
set_password() { temporary="$(password)"; printf '{"type":"password","temporary":true,"value":"%s"}' "$temporary" | kc update "users/$id/reset-password" -r $realm -f -; }
announce() { printf 'User name:          %s\nAccount ID:         %s\nTemporary password: %s\n' "$1" "$id" "$temporary"; }
command="${1:-}"; [ $# = 0 ] || shift
case "$command" in
  add)
    user=""; name=""; email=""; facility="$(setting HEAD_OFFICE_ID)"; organisation="$(setting ORGANISATION_ID)"
    while [ $# -gt 0 ]; do
      [ $# -gt 1 ] || stop "no value given for $1"
      case "$1" in --username) user="$2";; --name) name="$2";; --email) email="$2";; --facility) facility="$2";; --organisation) organisation="$2";; *) stop "unknown option $1";; esac; shift 2
    done
    username "$user"
    if [ $citizens = yes ]; then
      [ -z "$name$email" ] || stop "a citizen's account holds only a user name; the person is checked at a health centre"
      [ -z "$(id_of "$user")" ] || stop "an account called $user already exists"
      temporary="$(password)"; code='"CONFIGURE_TOTP"'; second_factor || code=""
      id="$(printf '{"username":"%s","enabled":true,"requiredActions":[%s],"credentials":[{"type":"password","temporary":true,"value":"%s"}]}' "$user" "$code" "$temporary" | kc create users -r $realm -f - -i | tr -d '\r')"
      is_uuid "$id" || stop "the account was not created"
      announce "$user"; echo "Give the password to this person directly. The account shows nothing until a health centre links it to a record."; exit 0
    fi
    [[ "$name" =~ ^[^\"\\[:cntrl:]]+\ [^\"\\[:cntrl:]]+$ ]] || stop "--name needs a first and a last name, without quotation marks"
    [[ "$email" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+$ ]] || stop "--email is not a valid address"
    is_uuid "$facility" || stop "--facility is not a valid number"; is_uuid "$organisation" || stop "--organisation is not a valid number"
    [ -z "$(id_of "$user")" ] || stop "an account called $user already exists"
    temporary="$(password)"
    id="$(printf '{"username":"%s","enabled":true,"email":"%s","emailVerified":true,"firstName":"%s","lastName":"%s","attributes":{"tenant_id":["%s"],"facility_id":["%s"]},"requiredActions":["CONFIGURE_TOTP"],"credentials":[{"type":"password","temporary":true,"value":"%s"}]}' \
      "$user" "$email" "${name%% *}" "${name#* }" "$organisation" "$facility" "$temporary" | kc create users -r $realm -f - -i | tr -d '\r')"
    is_uuid "$id" || stop "the account was not created"
    announce "$user"; echo "Give the password to this person directly. At first sign-in they choose their own and set up the code on their telephone." ;;
  list) kc get users -r $realm -q max=10000 --fields username,id,enabled,totp --format csv --noquotes | sed '1i user name,account ID,enabled,second factor set up' ;;
  show) known "${1:-}"; kc get "users/$id" -r $realm --fields 'username,id,enabled,totp,firstName,lastName,email,attributes(*),requiredActions' ;;
  disable) known "${1:-}"; kc update "users/$id" -r $realm -s enabled=false; end_sessions; echo "$1 can no longer sign in. A page already open keeps working until its access expires, at most $(( $(setting TOKEN_SECONDS) / 60 )) minutes; to cut it at once, also revoke the person's access in the application." ;;
  enable) known "${1:-}"; kc update "users/$id" -r $realm -s enabled=true; echo "$1 can sign in again" ;;
  new-password) known "${1:-}"; set_password; end_sessions; announce "$1" ;;
  new-code) known "${1:-}"; second_factor || stop "citizens sign in without a code here: use new-password"
    kc get "users/$id/credentials" -r $realm --fields id,type --format csv --noquotes | tr -d '\r' | sed -n 's/,otp$//p' | while read -r credential; do kc delete "users/$id/credentials/$credential" -r $realm </dev/null; done
    set_password; kc update "users/$id" -r $realm -s 'requiredActions=["UPDATE_PASSWORD","CONFIGURE_TOTP"]'; end_sessions; announce "$1" ;;
  choices) [ $citizens = yes ] || stop "only for citizens" # used by install.sh: <yes|no: self-registration> <required|none: second factor>, or off
    if [ "${1:-}" = off ]; then kc update "realms/$realm" -s enabled=false; echo "Citizens can no longer sign in"; exit 0; fi
    flow="password only"; first=false; ! second_factor || { flow="password and code"; first=true; }; open=false; [ "$1" != yes ] || open=true
    kc update "realms/$realm" -s enabled=true -s "registrationAllowed=$open" -s "browserFlow=$flow"; kc update authentication/required-actions/CONFIGURE_TOTP -r $realm -s "defaultAction=$first"
    echo "Citizens: self-registration ${1}, second factor ${2}" ;;
  move) [ $citizens = no ] || stop "citizens belong to no facility"; known "${1:-}"; [ "${2:-}" = --facility ] && is_uuid "${3:-}" || stop "usage: accounts.sh move <username> --facility <number>"
    kc update "users/$id" -r $realm -s "attributes.facility_id=[\"$3\"]"; end_sessions; echo "$1 now belongs to $3 (from the next sign-in)" ;;
  *) sed -n '2,11p' "$0" | sed 's/^# \{0,1\}//'; exit 2 ;;
esac
