# Shared by install.sh and demo.sh; not run on its own.
# port_user <port>: prints which program listens on the port, on any network address of this server; nothing when it is free.
port_user() {
  local hex name=""; hex="$(printf '%04X' "$1")"
  # The kernel's own list (0A = listening): every address, IPv4 and IPv6, and there on every Linux server.
  cat /proc/net/tcp /proc/net/tcp6 2>/dev/null | awk -v p=":$hex" '$4=="0A" && substr($2,length($2)-4)==p {f=1} END {exit !f}' || return 0
  ! command -v ss >/dev/null || name="$(ss -Hltnp "sport = :$1" 2>/dev/null | sed -n 's/.*users:(("\([^"]*\)".*/\1/p' | head -1)"
  echo "${name:-another program}"
}
# ports_free <port>...: stops with the name of the program in the way.
ports_free() {
  local port user
  for port in "$@"; do user="$(port_user "$port")"; [ -z "$user" ] || { echo "STOPPED: port $port on this server is already used by: $user. Stop that program first, then run this again" >&2; exit 1; }; done
}
