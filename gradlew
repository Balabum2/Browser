#!/usr/bin/env sh
set -eu
command -v gradle >/dev/null 2>&1 || { echo 'Gradle 8.7+ is required' >&2; exit 127; }
exec gradle "$@"
