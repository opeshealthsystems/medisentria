#!/usr/bin/env bash
# Builds the application and the web pages with Docker only (no Java or Node on the server). Existing results are kept; --fresh builds again.
set -euo pipefail
cd "$(dirname "$0")"
me="$(id -u):$(id -g)"
[ "${1:-}" != --fresh ] || rm -rf ../build/deploy ../apps/web/dist
again() { # the public download services sometimes refuse for a moment ("too many requests"): wait and try again, three times in all
  local n; for n in 1 2 3; do ! "$@" || return 0; [ "$n" = 3 ] || { echo "The build stopped; trying again in $((n * 60)) seconds" >&2; sleep $((n * 60)); }; done; return 1
}
[ -f ../build/deploy/app.jar ] || again docker run --rm -u "$me" -e GRADLE_USER_HOME=/src/.gradle/demo-home -v "$PWD/..:/src" -w /src gradle:9.2.1-jdk25 gradle --no-daemon deployBundle
[ -f ../apps/web/dist/index.html ] || again docker run --rm -u "$me" -e HOME=/tmp -v "$PWD/..:/src" -w /src/apps/web node:22 sh -c 'npm ci && npm run build'
