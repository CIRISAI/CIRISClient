#!/bin/bash
# assistant.sh fresh <label> <agent wheel> <client wheel> <server wheel> <server sha256> : macOS. A fresh home with the AI assistant, started twice.
# assistant.sh again <label> <home label> [owner] : a home an earlier "fresh" made (kept as it was then), opened once with the installation <label>.
# Neither ever answers a question of macOS. Without "owner" the run ends at the first one and says which call asked.
# "owner" ONLY when the owner of this computer has agreed and sits at it: each question is reported and waited for, and the owner answers it.
# Uses the ports 8080, 4242 and 4243, because the desktop start has them fixed. Homes with a CIRIS id in the keychain of ANOTHER build of the library may not open.
set -e; : "${REALNODE_ROOT:?name an empty scratch folder}"; HERE=$(cd "$(dirname "$0")" && pwd); mkdir -p "$REALNODE_ROOT"; R=$(cd "$REALNODE_ROOT" && pwd -P); export REALNODE_ROOT=$R
[ "$(uname)" = Darwin ] || { echo "macOS only: it uses the login keychain and sandbox-exec"; exit 1; }
[ "$ALLOW_OPEN_DIALOG" = 1 ] || ! pgrep -x SecurityAgent || { echo "a question of macOS is open: ask the owner first (ALLOW_OPEN_DIALOG=1 goes on beside it)"; exit 1; }
MODE=$1; VA=assistant-$2; LEG=home-$2; KEPT=; OWNER=
case $MODE in
fresh) [ $# -ge 6 ] || { sed -n 2,3p "$0"; exit 1; }; [ -e "$R/$VA" ] || [ -e "$R/run/$LEG" ] && { echo "$VA or $LEG is there: take another label"; exit 1; }
  [ "$(shasum -a 256 "$5" | cut -d' ' -f1)" = "$6" ] || { echo "the server wheel has another checksum"; exit 1; }
  "${PYTHON:-python3.12}" -m venv "$R/$VA"; "$R/$VA/bin/pip" install -q "$3" "$4" "$5"; "$R/$VA/bin/pip" list 2>/dev/null | grep -i '^ciris';;
again) [ -d "$R/$VA" ] || { echo "no installation $VA: run fresh first"; exit 1; }; LEG=home-${3:?home label}; KEPT=1; [ "$4" = owner ] && OWNER=yes
  [ -s "$R/$LEG.tar.gz" ] || { echo "no kept home $LEG"; exit 1; }; rm -rf "${R:?}/run/$LEG"; mkdir -p "$R/run"; tar -xzf "$R/$LEG.tar.gz" -C "$R/run";;
*) sed -n 2,6p "$0"; exit 1;; esac
[ -e "$R/quit.jar" ] || { T=$(mktemp -d); javac -d "$T" "$HERE/java/Quit.java"; printf 'Premain-Class: Quit\n' > "$T/m"; jar cfm "$R/quit.jar" "$T/m" -C "$T" .; rm -rf "$T"; }
"$HERE/keychain_names.sh" before; mkdir -p "$R/evidence"; O=$R/evidence/$LEG-$MODE-$2.out
env LEG="$LEG" VA="$VA" KEPT="$KEPT" OWNER_AT_THE_MAC="$OWNER" lockf -t 7200 "${REALNODE_LOCK:-${TMPDIR:-/tmp}/realnode.lock}" python3 "$HERE/assistant.py" > "$O" 2>&1 || true
"$HERE/keychain_names.sh" after; cut -c1-1500 "$O"
if [ "$MODE" = fresh ]; then tar -czf "$R/$LEG.tar.gz" -C "$R/run" "$LEG"; echo "kept as $R/$LEG.tar.gz"; fi
