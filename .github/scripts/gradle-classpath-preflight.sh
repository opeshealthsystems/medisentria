#!/usr/bin/env bash
# Retry only a non-mutating Gradle configuration preflight, never migrations or tests.
set -euo pipefail
log=$(mktemp)
trap 'rm -f "$log"' EXIT
: "${GITHUB_ENV:?CI environment file required}"
for attempt in 1 2 3; do
  if gradle --no-daemon help >"$log" 2>&1; then
    cat "$log"
    printf 'CI_GRADLE_OFFLINE=\n' >> "$GITHUB_ENV"
    exit 0
  else
    status=$?
  fi
  cat "$log"
  if ! grep -Fq "Could not resolve all artifacts for configuration 'classpath'" "$log" || ! grep -Eq 'https://repo\.maven\.apache\.org/maven2/.*Received status code 429' "$log"; then
    exit "$status"
  fi
  # A restored cache is not proof of dependency availability. Resolve all declared
  # build/test/migration classpaths offline before choosing cache-only execution.
  if gradle --no-daemon --offline --no-configuration-cache ciResolveDependencies; then
    printf 'CI_GRADLE_OFFLINE=--offline\n' >> "$GITHUB_ENV"
    echo 'Maven Central rate limited; offline dependency preflight passed'
    exit 0
  fi
  if (( attempt == 3 )); then
    exit "$status"
  fi
  echo "Maven Central rate-limited Gradle classpath preflight; retry $((attempt + 1))/3 after backoff" >&2
  sleep "$((attempt * 60))"
done
