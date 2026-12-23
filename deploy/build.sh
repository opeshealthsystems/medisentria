#!/usr/bin/env bash
# Builds the application and the web pages with Docker only (no Java or Node on the server). Existing results are kept; --fresh builds again.
set -euo pipefail
cd "$(dirname "$0")"
me="$(id -u):$(id -g)"
[ "${1:-}" != --fresh ] || rm -rf ../build/deploy ../apps/web/dist
[ -f ../build/deploy/app.jar ] || docker run --rm -u "$me" -e GRADLE_USER_HOME=/src/.gradle/demo-home -v "$PWD/..:/src" -w /src gradle:9.2.1-jdk25 gradle --no-daemon deployBundle
[ -f ../apps/web/dist/index.html ] || docker run --rm -u "$me" -e HOME=/tmp -v "$PWD/..:/src" -w /src/apps/web node:22 sh -c 'npm ci && npm run build'
