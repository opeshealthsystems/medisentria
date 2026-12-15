#!/usr/bin/env bash
set -euo pipefail
script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
export PATH="$tmp:$PATH" COUNT_FILE="$tmp/count" SLEEP_FILE="$tmp/sleep.log"
cat > "$tmp/gradle" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
[[ "$*" == '--no-daemon help' ]] || exit 99
n=$(cat "$COUNT_FILE")
n=$((n + 1))
printf '%s\n' "$n" > "$COUNT_FILE"
case "$MODE" in
  success) exit 0 ;;
  recover_second) if (( n == 2 )); then exit 0; fi ;;
  recover) if (( n == 3 )); then exit 0; fi ;;
  exhausted) ;;
  unrelated) echo 'Compilation failed'; exit 23 ;;
  wrong_host) echo "Could not resolve all artifacts for configuration 'classpath'."; echo 'https://example.invalid/file Received status code 429'; exit 24 ;;
  wrong_stage) echo 'https://repo.maven.apache.org/maven2/file Received status code 429'; exit 25 ;;
  *) exit 98 ;;
esac
echo "Could not resolve all artifacts for configuration 'classpath'."
echo "Could not GET 'https://repo.maven.apache.org/maven2/example.pom'. Received status code 429 from server: Too Many Requests"
exit 17
FAKE
cat > "$tmp/sleep" <<'FAKE'
#!/usr/bin/env bash
printf '%s\n' "$1" >> "$SLEEP_FILE"
FAKE
chmod +x "$tmp/gradle" "$tmp/sleep"
check() {
  export MODE=$1
  printf '0\n' > "$COUNT_FILE"
  : > "$SLEEP_FILE"
  rc=0
  bash "$script_dir/gradle-classpath-preflight.sh" > "$tmp/output" 2>&1 || rc=$?
  [[ "$rc" == "$2" && $(cat "$COUNT_FILE") == "$3" && $(paste -sd, "$SLEEP_FILE") == "$4" ]] || { cat "$tmp/output"; echo "Failed: $MODE (status $rc)" >&2; exit 1; }
  echo "PASS: $MODE"
}
check success 0 1 ''
check recover_second 0 2 '60'
check recover 0 3 '60,120'
check exhausted 17 3 '60,120'
check unrelated 23 1 ''
check wrong_host 24 1 ''
check wrong_stage 25 1 ''
