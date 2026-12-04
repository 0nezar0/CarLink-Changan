#!/usr/bin/env bash
# Helpers for Robolectric on GitHub Actions.
#
# Robolectric downloads one Android jar per SDK level from Maven Central the first time a test
# needs it (MavenArtifactFetcher) and keeps it in ~/.m2/repository/org/robolectric. On a fresh
# runner that is several large downloads, and Maven Central sometimes refuses one (HTTP 429) or
# the connection drops; the tests then fail with "AssertionError at MavenArtifactFetcher" even
# though nothing in CarLink is wrong. The workflows cache that folder and run the tests through
# this script.
#
#   robolectric.sh key         prints the cache key: the Robolectric version and the SDK levels the
#                              tests ask for, so the cache is rebuilt only when either changes.
#   robolectric.sh run CMD...  runs CMD; if it failed only because a jar could not be downloaded,
#                              waits and runs it again (at most 3 runs). Jars already downloaded
#                              stay, and Gradle skips test tasks that passed, so a rerun repeats
#                              only the failed modules. Any other failure ends at once.
set -uo pipefail

case "${1:-}" in
  key)
    digest=$({
      grep -rhoE 'org\.robolectric:robolectric:[0-9.]+' --include='*.gradle' --include='*.kts' . | sort -u
      grep -rhoE 'sdk *= *(\[[^]]*\]|[A-Za-z0-9_.]+)' --include='*.kt' --include='*.java' \
        --include='robolectric.properties' $(find . -type d -path '*/src/test' -not -path '*/build/*') | sort -u
    } | sha256sum | cut -c1-16)
    echo "robolectric-$digest"
    ;;
  run)
    shift
    log=$(mktemp)
    status=1
    for attempt in 1 2 3; do
      "$@" 2>&1 | tee "$log"
      status=${PIPESTATUS[0]}
      [ "$status" -eq 0 ] && exit 0
      grep -q 'MavenArtifactFetcher' "$log" || exit "$status"
      if [ "$attempt" -lt 3 ]; then
        echo "::warning::Robolectric could not download an Android jar (run $attempt); running the failed tests again in $((attempt * 30)) s"
        sleep $((attempt * 30))
      fi
    done
    exit "$status"
    ;;
  *)
    echo "usage: $0 key | run CMD..." >&2
    exit 2
    ;;
esac
