#!/usr/bin/env bash
# Guard carlink.versionCode against published releases in 0nezar0/carlink-releases.
# See scripts/check-version-code.py and docs/RELEASING.md.
set -euo pipefail
exec python3 "$(cd "$(dirname "$0")" && pwd)/check-version-code.py" "$@"
