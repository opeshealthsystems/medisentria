#!/usr/bin/env bash
# Retry only a non-mutating Gradle configuration preflight, never migrations or tests.
set -euo pipefail
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3; do
  if gradle --no-daemon help >"$log" 2>&1; then
    cat "$log"
    exit 0
  else
    status=$?
  fi
  cat "$log"
  if (( attempt == 3 )) || ! grep -Fq "Could not resolve all artifacts for configuration 'classpath'" "$log" || ! grep -Eq 'https://repo\.maven\.apache\.org/maven2/.*Received status code 429' "$log"; then
    exit "$status"
  fi
  echo "Maven Central rate-limited Gradle classpath preflight; retry $((attempt + 1))/3 after backoff" >&2
  # The prior 15/30-second window exhausted all attempts during a confirmed 429 event.
  sleep "$((attempt * 60))"
done
