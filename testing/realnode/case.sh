#!/bin/bash
# case.sh <script.py> args... : one round at a time, under one lock, with enough memory; every app and node of it is closed at the end.
: "${REALNODE_ROOT:?name an empty scratch folder}"; HERE=$(cd "$(dirname "$0")" && pwd); mkdir -p "$REALNODE_ROOT"; ROOT=$(cd "$REALNODE_ROOT" && pwd -P)
LOCK=${REALNODE_LOCK:-${TMPDIR:-/tmp}/realnode.lock}
if [ -z "$CASE_LOCKED" ]; then export CASE_LOCKED=1
  if command -v lockf >/dev/null; then exec lockf -t 7200 "$LOCK" "$0" "$@"; else exec flock -w 7200 "$LOCK" "$0" "$@"; fi; fi
# RUNROOT (default run) keeps two rounds apart that run at once, each under a REALNODE_LOCK of its own: this one closes only what is under its own.
# The AI assistant's command does not name its home, so it is known by the pid its round wrote down.
RUN=$ROOT/${RUNROOT:-run}
mine() { { ps -axo pid=,command= | grep -F "$RUN/" | grep -vE 'grep|(zsh|bash) -c' | awk '{print $1}'; for f in "$RUN"/*/*/node.pid; do [ -f "$f" ] && ps -p "$(cat "$f")" -o pid=,command= | grep -F ciris_engine | awk '{print $1}'; done; } | sort -u; }
free() { if command -v memory_pressure >/dev/null; then memory_pressure | tail -1 | grep -oE '[0-9]+'; else awk '/MemTotal/{t=$2} /MemAvailable/{a=$2} END{print int(100*a/t)}' /proc/meminfo; fi; }
finish() { [ -n "$CPID" ] && kill "$CPID" 2>/dev/null; for p in $(mine); do kill "$p"; done; sleep 6; for p in $(mine); do kill -9 "$p"; done; echo "closed; left: $(mine | wc -l)"; }
trap finish EXIT; trap 'exit 1' TERM INT
echo "free memory $(free)%"; [ "$(free)" -lt "${REALNODE_MIN_MEMORY:-35}" ] && { echo "too little memory; not started"; exit 3; }
cd "$HERE" || exit 1; python3 "$@" & CPID=$!
while kill -0 $CPID 2>/dev/null; do sleep 5; [ "$(free)" -lt "${REALNODE_MIN_MEMORY:-35}" ] && { echo "memory under the limit: stopping"; exit 3; }; done
wait $CPID; RC=$?; CPID=; echo "rc=$RC"; exit $RC
