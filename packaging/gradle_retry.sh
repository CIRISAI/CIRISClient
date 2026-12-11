#!/usr/bin/env bash
# Run ./gradlew, and run it again ONLY when it failed to fetch something.
#
#   cd client && bash ../packaging/gradle_retry.sh :desktopApp:packageUberJarForCurrentOS --console=plain
#
# Five-platform run 48599190684 lost its Linux and Android leg in 25 seconds: the Chaquopy plugin "was not found in
# any of the following sources" (Google, the plugin portal, Maven Central), which is a repository not answering, not
# a missing plugin. A compile error is never retried: only output that names a fetch failure is, at most twice more,
# and every retry is said out loud so a flaky repository stays visible.
set -uo pipefail
PATTERN='was not found in any of the following sources|[Cc]ould not resolve|[Cc]ould not GET|[Cc]ould not HEAD|Read timed out|Connection (reset|refused|timed out)|Received status code 5[0-9][0-9]|Unable to load Maven meta-data|PKIX path|Remote host terminated the handshake'
LOG="$(mktemp)"
trap 'rm -f "$LOG"' EXIT
for attempt in 1 2 3; do
  ./gradlew "$@" 2>&1 | tee "$LOG"
  rc=${PIPESTATUS[0]}
  [ "$rc" -eq 0 ] && exit 0
  if [ "$attempt" -lt 3 ] && grep -Eq "$PATTERN" "$LOG"; then
    echo "::warning::gradle could not fetch a dependency (attempt $attempt of 3): $(grep -Em1 "$PATTERN" "$LOG" | cut -c1-200)"
    sleep $((attempt * 20))
    continue
  fi
  exit "$rc"
done
