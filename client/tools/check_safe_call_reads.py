#!/usr/bin/env python3
"""No read of a flow is called through `?.`: a value that may be missing is read with `readOr` (ui/primitives/ReadOr.kt).

    python3 client/tools/check_safe_call_reads.py              # the gate
    python3 client/tools/check_safe_call_reads.py --self-test  # each plant red, each clean twin green

THE DEFECT
----------
    val stands = pics?.stands?.collectAsState()?.value.orEmpty()

The read runs only once `pics` is there, and the Compose compiler (Kotlin 2.0.21) puts no group around some of these.
The page's next reads then each get the value of the one before. On an iPhone the app ended when a chat was opened;
ReadOr.kt has the facts of the crash.

WHICH CALLS. Compose finds a call's place by the function's own key, so a place is taken only by another call of the SAME
function. One that always holds the same kind of value (a sentence, a name) then draws the right one a moment later. A
GENERIC one (`collectAsState<T>`) is handed a value of another type, and that ends the app. So the names are
`collectAsState…` and every `@Composable fun <T> X.name(` of the tree.

HEURISTIC: it reads source, not types. A generic composable MEMBER of a class is not seen, nor a read in the lambda of
`?.let { }` (a block of its own, around which the compiler does put a group).
"""
from __future__ import annotations

import argparse
import pathlib
import re
import sys

SRC = pathlib.Path(__file__).resolve().parents[1]
KNOWN = {"collectAsState", "collectAsStateWithLifecycle"}
COMMENT = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|/\*[\s\S]*?\*/|//[^\n]*')
EXTENSION = re.compile(r"@Composable\b(?:\s|@\w+(?:\([^)]*\))?|\b(?:internal|private|public|inline|actual|expect)\b)*fun\s+<[^(]*?>\s*[\w.<>?, *]*?[>?\w]\.(\w+)\s*\(")


def code(text: str) -> str:
    """The text without comments and the words in quotes, line for line."""
    return COMMENT.sub(lambda m: "\n" * m.group().count("\n") if m.group()[0] == "/" else '""' + "\n" * m.group().count("\n"), text)


def composables(texts) -> set[str]:
    return KNOWN | {n for t in texts for n in EXTENSION.findall(t)}


def faults(text: str, names: set[str]) -> list[tuple[int, str]]:
    return [(text.count("\n", 0, m.start(1)) + 1, m.group(1)) for m in re.finditer(r"\?\.\s*(\w+)\s*[({]", text) if m.group(1) in names and not re.search(r"\bfun\b[^\n]*$", text[:m.start()])]


def self_test() -> list[str]:
    ext = "@Composable\ninternal fun <T> Room?.drawn(a: Int) {}\n"
    names = composables([ext])
    red = ("val a = pics?.stands?.collectAsState()?.value.orEmpty()", "val a by x?.flow\n    ?.collectAsState()", "room?.drawn(1)")
    green = ("val a = pics?.stands.readOr(emptyMap())", "val a by x.flow.collectAsState()", "room.drawn(1)", "// x?.flow?.collectAsState()", ext, "words?.sentence()",
             'val s = "x?.collectAsState()"', "x?.let { it.collectAsState() }", "/** x?.collectAsState() */")
    return [f"not red: {r}" for r in red if not faults(code(r), names)] + [f"not green: {g}" for g in green if faults(code(g), names)]


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--self-test", action="store_true")
    if ap.parse_args().self_test:
        bad = self_test()
        print("\n".join(bad) or "check_safe_call_reads: 3 plants red, 9 clean twins green")
        return bool(bad)
    files = {p: code(p.read_text(encoding="utf-8")) for p in sorted(SRC.rglob("*.kt")) if "build" not in p.relative_to(SRC).parts}
    names = composables(files.values())
    reads = sum(len(re.findall(r"\bcollectAsState\s*\(", t)) for t in files.values())
    if len(files) < 500 or reads < 300 or len(names) < 2:
        print(f"::error::{len(files)} files, {reads} reads, {len(names)} names: the reading is wrong, not the app")
        return 1
    found = [(p, line, n) for p, t in files.items() for line, n in faults(t, names)]
    for p, line, n in found:
        print(f"::error file={p.relative_to(SRC.parent)},line={line}::`?.{n}` runs only sometimes and may take the next read's place: use `readOr` (ui/primitives/ReadOr.kt)")
    print(f"check_safe_call_reads: {len(files)} files, {reads} reads, {len(names)} names, {len(found)} called through `?.`")
    return bool(found)


if __name__ == "__main__":
    sys.exit(main())
