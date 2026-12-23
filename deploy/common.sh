# Shared by install.sh and accounts.sh; not run on its own.
home="${MEDISENTRIA_HOME:-/etc/medisentria}"
decisions="$home/decisions.env"; profile="$home/country-profile.env"; settings="$home/medisentria.env"
export COMPOSE_PROJECT_NAME="${COMPOSE_PROJECT_NAME:-medisentria}"
stop() { echo "STOPPED: $*" >&2; exit 1; }
say() { echo "== $*"; }
# Values are read as text, never run as commands.
value() { [ -f "$1" ] || return 0; sed -n "s/^$2=//p" "$1" | tail -1 | tr -d '\r' | sed 's/[[:space:]]*$//'; }
decision() { value "$decisions" "$1"; }
setting() { value "$settings" "$1"; }
put() { # <name> <value>: change one line of the settings file in one step
  local next; next="$(mktemp "$home/.settings.XXXXXX")"; { grep -v "^$1=" "$settings" || true; echo "$1=$2"; } > "$next"; chmod 600 "$next"; mv "$next" "$settings"; }
root() { [ "$(id -u)" = 0 ] || stop "run this as root: sudo $0 $*"; }
installed() { [ -f "$settings" ] || stop "nothing is installed yet: deploy/install.sh prepare"; }
packaged() { [ "$(setting SIGN_IN)" = package ]; }
dc() { local files=(-f compose.yaml); ! packaged || files+=(-f signin/compose.signin.yaml); docker compose --env-file "$settings" "${files[@]}" "$@"; }
uuid() { cat /proc/sys/kernel/random/uuid; }
is_uuid() { [[ "$1" =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]] && [ "$1" != 00000000-0000-0000-0000-000000000000 ]; }
