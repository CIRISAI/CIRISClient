#!/bin/bash
# keychain_names.sh before|after : macOS. The NAMES of the CIRIS wrapper keys in the login keychain; no key is read, changed or removed. "after" says what is new or gone.
# The two lists stay under REALNODE_ROOT. They belong to whoever owns this computer: never commit or send them.
: "${REALNODE_ROOT:?name an empty scratch folder}"; [ "$(uname)" = Darwin ] || { echo "$1: 0 names (not a Mac)"; echo "new:"; echo "gone:"; exit 0; }
mkdir -p "$REALNODE_ROOT"; E=$REALNODE_ROOT/keychain-names
security dump-keychain 2>/dev/null | python3 -c '
import re, sys
o = []
for i in sys.stdin.read().split("keychain: ")[1:]:
    s = i
    for x in re.findall(r"0x([0-9A-F]{8,})", i):
        try: s += "\n" + bytes.fromhex(x).decode("ascii", "ignore")
        except ValueError: pass
    o += sorted(set(re.findall(r"[\w.:-]{4,}wrap[\w.]*", s)))
print("\n".join(sorted(o)))' > "$E-$1.txt"
echo "$1: $(wc -l < "$E-$1.txt") names"
if [ "$1" = after ]; then echo "new:"; LC_ALL=C comm -13 "$E-before.txt" "$E-after.txt"; echo "gone:"; LC_ALL=C comm -23 "$E-before.txt" "$E-after.txt"; fi
