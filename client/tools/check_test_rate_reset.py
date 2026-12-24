#!/usr/bin/env python3
"""A test whose server answers 429 lets the app forget it before the next test runs.

    python3 client/tools/check_test_rate_reset.py             # fail on any offender
    python3 client/tools/check_test_rate_reset.py --list      # show every file it judged
    python3 client/tools/check_test_rate_reset.py --self-test # prove it goes red

THE DEFECT (2026-12-24)
-----------------------
`AgentRateGovernor` keeps one budget per HOST for the whole process, and every
test server is on 127.0.0.1. One 429 tells it that this host counts requests;
from then on each later test in the same process shares one bucket of 60,
refilled at one a second. `InteractSendOutcomeTest` then timed out though
nothing was wrong with it, and `AccordReadsWireTest` took 466 seconds. The
test that caused it was green every time.

THE RULE
--------
A test file under `shared/src/*Test` that names the status 429 and has a server
to answer it with must call `AgentRateGovernor.resetForTests()`: in the file, or
in the shared helper that holds the server. A helper is a test source without a
`@Test`; one that names 429 itself makes every test that uses it answer 429.

The reading is by name, on code without its comments. A tree in which no file
matches is refused: the construct plainly exists, so finding none means the
parser broke.
"""
from __future__ import annotations

import argparse
import contextlib
import io
import pathlib
import re
import shutil
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / "shared" / "src"
RESET = "AgentRateGovernor.resetForTests()"
TOO_MANY = re.compile(r"\b429\b")
SERVER = re.compile(r"\b(?:HttpServer|ServerSocket|HttpClientEngineBase)\b")
#: What a file declares at its outermost level: a nested name (`Node`, `Answer`) says nothing about who uses the file.
DECLARED = re.compile(r"^(?:\w+ )*(?:class|object|interface)\s+([A-Z]\w*)", re.M)


def _code(text: str) -> str:
    """The text without its comments (good enough: test sources rarely put `//` in a string other than an address)."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"(?<!:)//.*", "", text)


def scan(src: pathlib.Path) -> tuple[list[pathlib.Path], list[pathlib.Path]]:
    """(judged, offenders)."""
    code = {p: _code(p.read_text(encoding="utf-8")) for d in sorted(src.glob("*Test")) for p in sorted(d.rglob("*.kt"))}
    if not code:
        raise SystemExit(f"[FAIL] no Kotlin test sources under {src}/*Test -- a denominator of zero is not a pass")
    helpers = {p: set(DECLARED.findall(c)) for p, c in code.items() if "@Test" not in c and SERVER.search(c)}
    judged, bad = [], []
    for p, c in code.items():
        if p in helpers or "@Test" not in c:
            continue
        words = set(re.findall(r"\b[A-Z]\w*", c))
        used = [h for h, names in helpers.items() if names & words]
        answers = TOO_MANY.search(c) or any(TOO_MANY.search(code[h]) for h in used)
        if not answers or not (SERVER.search(c) or used):
            continue
        judged.append(p)
        if RESET not in c and not any(RESET in code[h] for h in used):
            bad.append(p)
    if not judged:
        raise SystemExit(f"[FAIL] {len(code)} test source(s) read and NONE answers 429 from a server "
                         "-- the tree plainly does, so the parser is broken, not the tree clean")
    return judged, bad


def run(src: pathlib.Path, show: bool = False) -> int:
    judged, bad = scan(src)
    print(f"  test files that answer 429 from a server: {len(judged)}")
    if show:
        for p in judged:
            print(f"    [{'FAIL' if p in bad else 'ok':4}] {p.relative_to(src)}")
    if bad:
        print("\n::error::a 429 outlives its test: every later test in the process is held to one request a second")
        for p in bad:
            print(f"  {p.relative_to(src)}")
        print(f"\n  Call `runBlocking {{ {RESET} }}` in the @AfterTest, or in the close() of the")
        print("  shared helper that holds the server.")
        return 1
    print("\n[OK] every test that answers 429 lets the app forget it")
    return 0


HELPER = """\
class FakeDevice {
    val server = HttpServer.create(at, 0)
    fun close() { server.stop(0) }
}
"""
OWN = """\
class OwnTest {
    private val server = HttpServer.create(at, 0)
    @AfterTest fun stop() { server.stop(0); RESET }
    @Test fun t() { answer(429, "") }
}
"""
SHARED = """\
class SharedTest {
    private val device = FakeDevice()
    @AfterTest fun stop() { device.close(); RESET }
    @Test fun t() { device.says = { 429 to "" } }
}
"""
UNSERVED = "class PlainTest {\n    @Test fun t() { assertEquals(sentence, wordsFor(429)) }\n}\n"


def _silent(fn, *a):
    with contextlib.redirect_stdout(io.StringIO()):
        return fn(*a)


def _refused(src: pathlib.Path) -> bool:
    try:
        _silent(scan, src)
    except SystemExit:
        return True
    return False


def self_test() -> int:
    reset = f"runBlocking {{ {RESET} }}"
    with tempfile.TemporaryDirectory() as tmp:
        src = pathlib.Path(tmp) / "src"
        t = src / "desktopTest" / "kotlin"
        t.mkdir(parents=True)
        if not _refused(src):
            print("[FAIL] self-test: an empty tree did not fail loudly"); return 1
        (t / "PlainTest.kt").write_text(UNSERVED)
        if not _refused(src):
            print("[FAIL] self-test: a tree where nothing matches did not fail loudly"); return 1
        clean = {"FakeDevice.kt": HELPER, "OwnTest.kt": OWN.replace("RESET", reset), "SharedTest.kt": SHARED.replace("RESET", reset)}
        def lay(**changed):
            for name, body in {**clean, **{k + ".kt": v for k, v in changed.items()}}.items():
                (t / name).write_text(body)
            return _silent(run, src)
        if lay() != 0:
            print("[FAIL] self-test: a clean tree did not pass"); return 1
        if lay(SharedTest=SHARED.replace("; RESET", ""), FakeDevice=HELPER.replace("server.stop(0)", "server.stop(0); " + reset)) != 0:
            print("[FAIL] self-test: a reset in the shared helper was not accepted"); return 1
        plants = {
            "own server, no reset": dict(OwnTest=OWN.replace("; RESET", "")),
            "the helper's server, no reset": dict(SharedTest=SHARED.replace("; RESET", "")),
            "reset only in a comment": dict(OwnTest=OWN.replace("; RESET }", " } // " + reset)),
            "the helper names 429, the test doesn't": dict(
                FakeDevice=HELPER.replace("    fun close", "    val crowded = 429 to \"\"\n    fun close"),
                SharedTest=SHARED.replace("; RESET", "").replace("429 to \"\"", "device.crowded")),
        }
        for name, change in plants.items():
            if lay(**change) == 0:
                print(f"[FAIL] self-test: planted '{name}' did not go red"); return 1

    # The real tree, copied: take the reset out of one file that has it.
    with tempfile.TemporaryDirectory() as tmp:
        dst = pathlib.Path(tmp) / "src"
        for d in SRC.glob("*Test"):
            shutil.copytree(d, dst / d.name)
        judged, _ = _silent(scan, dst)
        victims = [p for p in judged if RESET in _code(p.read_text(encoding="utf-8"))]
        for v in victims:
            v.write_text(v.read_text(encoding="utf-8").replace(RESET, "Unit"))
            if v in _silent(scan, dst)[1]:
                break
        else:
            print("[FAIL] self-test: taking the reset out of a real test file did not go red"); return 1
    print("[OK] self-test: the check goes red on a deliberate break")
    return 0


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--list", action="store_true", help="show every file judged and how")
    ap.add_argument("--self-test", action="store_true", help="prove the check goes red on a break")
    args = ap.parse_args(argv)
    return self_test() if args.self_test else run(SRC, show=args.list)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
