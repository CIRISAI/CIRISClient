#!/bin/bash
# verify_keychain_test.sh <full CIRISVerify commit> : macOS. Verify's own tests on the real login keychain. They make and remove keys named ciris-verify-test-*.
# A test takes about a second. One that runs 20 s waits for an answer of macOS: it is sampled and ended, and nothing is answered.
set -e; : "${REALNODE_ROOT:?name an empty scratch folder}"; C=${1:?full commit}; HERE=$(cd "$(dirname "$0")" && pwd); mkdir -p "$REALNODE_ROOT/evidence"; R=$(cd "$REALNODE_ROOT" && pwd -P); V=$R/verify-src; O=$R/evidence/verify-keychain-test.out
[ "$(uname)" = Darwin ] || { echo "macOS only"; exit 1; }
[ "$ALLOW_OPEN_DIALOG" = 1 ] || ! pgrep -x SecurityAgent || { echo "a question of macOS is open: ask the owner first"; exit 1; }
[ -d "$V/.git" ] || { mkdir -p "$V"; git -C "$V" init -q; git -C "$V" remote add origin https://github.com/CIRISAI/CIRISVerify; }
git -C "$V" fetch -q --depth 1 origin "$C"; git -C "$V" checkout -q FETCH_HEAD; [ "$(git -C "$V" rev-parse HEAD)" = "$C" ] || { echo "another commit"; exit 1; }
"$HERE/keychain_names.sh" before; cd "$V"
CARGO_TARGET_DIR=$R/verify-target CARGO_INCREMENTAL=0 nice -n 15 lockf -t 7200 "${REALNODE_LOCK:-${TMPDIR:-/tmp}/realnode.lock}" cargo test -p ciris-keyring --lib mac_keychain -- --ignored > "$O" 2>&1 & P=$!; N=0
while kill -0 $P 2>/dev/null; do sleep 5; X=$(ps -axo pid=,comm= | awk '$2 ~ /debug\/deps\/ciris_keyring-/ {print $1}' | head -1); if [ -n "$X" ]; then N=$((N+1)); else N=0; fi
  if [ $N -ge 4 ]; then echo "a test waits: sampling and ending it"; sample "$X" 1 -mayDie -file "$R/evidence/verify-hang.txt" >/dev/null 2>&1; kill -9 "$X"; break; fi; done
wait $P && echo "rc=0" || echo "rc=$?"; "$HERE/keychain_names.sh" after; tail -25 "$O"
