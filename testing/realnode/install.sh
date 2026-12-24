#!/bin/bash
# install.sh <wheel or ciris-server==version> <label> [sha256] : a server under REALNODE_ROOT/venv<label>. A file whose checksum is not the one given is refused.
set -e; : "${REALNODE_ROOT:?name an empty scratch folder}"; W=${1:?wheel}; V=${2:?label}
if [ -n "$3" ]; then S=$(python3 -c 'import hashlib,sys;print(hashlib.sha256(open(sys.argv[1],"rb").read()).hexdigest())' "$W"); [ "$S" = "$3" ] || { echo "checksum differs, not installed"; exit 1; }; fi
[ -e "$REALNODE_ROOT/venv$V" ] && { echo "$REALNODE_ROOT/venv$V is there: remove it first"; exit 1; }
mkdir -p "$REALNODE_ROOT"; python3 -m venv "$REALNODE_ROOT/venv$V"; "$REALNODE_ROOT/venv$V/bin/pip" install -q "$W"; "$REALNODE_ROOT/venv$V/bin/ciris-server" --version
