#!/usr/bin/env python3
"""A test draws a page on the thread the app draws it on.

    python3 client/tools/check_test_page_thread.py             # fail on any offender
    python3 client/tools/check_test_page_thread.py --list      # show every file it judged
    python3 client/tools/check_test_page_thread.py --self-test # prove it goes red

THE DEFECT (2026-12-24)
-----------------------
Compose announces every change on Swing's thread, whoever made it, and its
recomposer throws away what is announced while it is still handing out earlier
changes. The app draws there, so nothing can come in between. A test that drew
a page on its own thread missed a change now and then, for good: a typed word
that never arrived, a page that said "loading" for ever. Of 5,000 tests in a
whole run one or two failed with nothing wrong in the app, each time others,
and three people had written a repair of their own for the one page they were
looking at.

THE RULE
--------
A test under `shared/src/*Test` draws with the `ImageComposeScene` of
`ui/primitives/PageThread.kt`, never with Compose's own. A kit that needs
Compose's lower-level scene (to read what a screen reader is told) makes, draws
and closes it in `PageThread.run { … }` and hands it `coroutineContext =
PageThread`.

The reading is by name, on code without its comments. A tree in which no test
draws a page is refused: many plainly do, so finding none means the parser
broke.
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
HOME = "PageThread.kt"
#: Compose's own ways to draw without a window, by the import they need.
OWN = re.compile(r"^import androidx\.compose\.ui\.(?:(?:ImageComposeScene|renderComposeScene|use)\b|\*)", re.M)
WHOLE_NAME = re.compile(r"\bandroidx\.compose\.ui\.(?:ImageComposeScene|renderComposeScene)\b")
LOWER = re.compile(r"\b(?:CanvasLayers|PlatformLayers)ComposeScene\s*\(")
SHARED = re.compile(r"\bimport ai\.ciris\.mobile\.shared\.ui\.primitives\.ImageComposeScene\b")


def _code(text: str) -> str:
    """The text without its comments (good enough: test sources rarely put `//` in a string other than an address)."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"(?<!:)//.*", "", text)


def scan(src: pathlib.Path) -> tuple[list[pathlib.Path], dict[pathlib.Path, str]]:
    """(judged, offender -> what is wrong)."""
    code = {p: _code(p.read_text(encoding="utf-8")) for d in sorted(src.glob("*Test")) for p in sorted(d.rglob("*.kt"))}
    if not code:
        raise SystemExit(f"[FAIL] no Kotlin test sources under {src}/*Test -- a denominator of zero is not a pass")
    judged, bad = [], {}
    for p, c in code.items():
        if p.name == HOME:
            continue
        lower = LOWER.search(c)
        if OWN.search(c) or WHOLE_NAME.search(c):
            bad[p] = "draws with Compose's own scene, on the test's thread"
        elif lower and not ("PageThread.run" in c and re.search(r"\bcoroutineContext = PageThread\b", c)):
            bad[p] = "makes a scene of its own and doesn't keep it on PageThread"
        elif not (lower or SHARED.search(c) or re.search(r"\bImageComposeScene\s*\(", c)):
            continue
        judged.append(p)
    if not judged:
        raise SystemExit(f"[FAIL] {len(code)} test source(s) read and NONE draws a page "
                         "-- the tree plainly does, so the parser is broken, not the tree clean")
    return judged, bad


def run(src: pathlib.Path, show: bool = False) -> int:
    judged, bad = scan(src)
    print(f"  test files that draw a page themselves: {len(judged)}")
    if show:
        for p in judged:
            print(f"    [{'FAIL' if p in bad else 'ok':4}] {p.relative_to(src)}")
    if bad:
        print("\n::error::a page drawn on another thread than Swing's misses a change now and then, and a test fails for nothing")
        for p, why in bad.items():
            print(f"  {p.relative_to(src)}: {why}")
        print("\n  Import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene instead; for a scene of your own see")
        print("  ui/primitives/WordScene.kt.")
        return 1
    print("\n[OK] every test draws its page on the thread the app draws on")
    return 0


GOOD = """\
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
class PageTest { @Test fun t() { ImageComposeScene(width = 1, height = 1) { Page() }.use { it.render() } } }
"""
KIT = """\
import androidx.compose.ui.scene.CanvasLayersComposeScene
class Kit { val scene = PageThread.run { CanvasLayersComposeScene(density = d, coroutineContext = PageThread) } }
"""
PLAIN = "class PlainTest {\n    @Test fun t() { assertEquals(1, one()) }\n}\n"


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
    with tempfile.TemporaryDirectory() as tmp:
        src = pathlib.Path(tmp) / "src"
        t = src / "desktopTest" / "kotlin"
        t.mkdir(parents=True)
        if not _refused(src):
            print("[FAIL] self-test: an empty tree did not fail loudly"); return 1
        (t / "PlainTest.kt").write_text(PLAIN)
        if not _refused(src):
            print("[FAIL] self-test: a tree where nothing draws did not fail loudly"); return 1

        def lay(**changed):
            for name, body in {"PageTest.kt": GOOD, "Kit.kt": KIT, **{k + ".kt": v for k, v in changed.items()}}.items():
                (t / name).write_text(body)
            return _silent(run, src)
        if lay() != 0:
            print("[FAIL] self-test: a clean tree did not pass"); return 1
        if lay(PageTest=GOOD + "// import androidx.compose.ui.ImageComposeScene\n") != 0:
            print("[FAIL] self-test: a comment was taken for an import"); return 1
        ours = "ai.ciris.mobile.shared.ui.primitives.ImageComposeScene"
        plants = {
            "Compose's own scene": dict(PageTest=GOOD.replace(ours, "androidx.compose.ui.ImageComposeScene")),
            "Compose's own scene under another name": dict(PageTest=GOOD.replace(ours, "androidx.compose.ui.ImageComposeScene as Scene")),
            "Compose's own scene by its whole name": dict(PageTest=GOOD.replace("{ ImageComposeScene(", "{ androidx.compose.ui.ImageComposeScene(")),
            "a whole package": dict(PageTest=GOOD.replace(ours, "androidx.compose.ui.*")),
            "a kit that is made on the test's thread": dict(Kit=KIT.replace("PageThread.run { ", "").replace(" } }", " }")),
            "a kit whose effects run elsewhere": dict(Kit=KIT.replace(", coroutineContext = PageThread", "")),
        }
        for name, change in plants.items():
            if lay(**change) == 0:
                print(f"[FAIL] self-test: planted '{name}' did not go red"); return 1

    # The real tree, copied: give one file Compose's own scene back.
    with tempfile.TemporaryDirectory() as tmp:
        dst = pathlib.Path(tmp) / "src"
        for d in SRC.glob("*Test"):
            shutil.copytree(d, dst / d.name)
        judged, _ = _silent(scan, dst)
        victims = [p for p in judged if SHARED.search(p.read_text(encoding="utf-8"))]
        if not victims:
            print("[FAIL] self-test: no real test file takes the shared scene"); return 1
        v = victims[0]
        v.write_text(v.read_text(encoding="utf-8").replace("import " + ours, "import androidx.compose.ui.ImageComposeScene"))
        if v not in _silent(scan, dst)[1]:
            print("[FAIL] self-test: a real test file with Compose's own scene did not go red"); return 1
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
