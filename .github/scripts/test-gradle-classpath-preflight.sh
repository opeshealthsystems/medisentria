#!/usr/bin/env bash
set -euo pipefail
script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
export PATH="$tmp:$PATH" COUNT_FILE="$tmp/count" SLEEP_FILE="$tmp/sleep.log" OFFLINE_FILE="$tmp/offline.log" GITHUB_ENV="$tmp/env"
cat > "$tmp/gradle" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
if [[ "$*" == '--no-daemon --offline --no-configuration-cache ciResolveDependencies' ]]; then
  echo probe >> "$OFFLINE_FILE"
  case "$MODE" in
    cache_hit) exit 0 ;;
    cache_hit_later) [[ $(cat "$COUNT_FILE") == 2 ]] && exit 0 ;;
  esac
  exit 27
fi
[[ "$*" == '--no-daemon help' ]] || exit 99
n=$(cat "$COUNT_FILE")
n=$((n + 1))
printf '%s\n' "$n" > "$COUNT_FILE"
case "$MODE" in
  success) exit 0 ;;
  recover_second) if (( n == 2 )); then exit 0; fi ;;
  recover) if (( n == 3 )); then exit 0; fi ;;
  exhausted|cache_hit|cache_hit_later) ;;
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
  : > "$SLEEP_FILE"; : > "$OFFLINE_FILE"; : > "$GITHUB_ENV"
  rc=0
  bash "$script_dir/gradle-classpath-preflight.sh" > "$tmp/output" 2>&1 || rc=$?
  [[ "$rc" == "$2" && $(cat "$COUNT_FILE") == "$3" && $(paste -sd, "$SLEEP_FILE") == "$4" && $(wc -l < "$OFFLINE_FILE") == "$5" && $(cat "$GITHUB_ENV") == "$6" ]] || { cat "$tmp/output"; echo "Failed: $MODE (status $rc)" >&2; exit 1; }
  echo "PASS: $MODE"
}
check success 0 1 '' 0 'CI_GRADLE_OFFLINE='
check recover_second 0 2 '60' 1 'CI_GRADLE_OFFLINE='
check recover 0 3 '60,120' 2 'CI_GRADLE_OFFLINE='
check exhausted 17 3 '60,120' 3 ''
check unrelated 23 1 '' 0 ''
check wrong_host 24 1 '' 0 ''
check wrong_stage 25 1 '' 0 ''
check cache_hit 0 1 '' 1 'CI_GRADLE_OFFLINE=--offline'
check cache_hit_later 0 2 '60' 2 'CI_GRADLE_OFFLINE=--offline'
