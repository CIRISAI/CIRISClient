#!/usr/bin/env python3
"""Every page reads the way of the language chosen in the app, and no page draws around that (ui/primitives/ReadingDirection.kt).

    python3 client/tools/check_reading_direction.py              # the gate
    python3 client/tools/check_reading_direction.py --self-test  # each plant red, each clean twin green

THE DEFECT
----------
Up to 0.8.0 the direction was read in four places and set in none. In Arabic, Persian and Urdu every page stayed laid
out from the left on a computer set to another language, with each full stop at the start of its sentence.

WHAT IT ASKS
------------
- The app's root is `InTheLanguage`, and the words are provided nowhere else.
- `Text` and `OutlinedTextField` are the ones of ReadingText.kt, not Material's. On a page read from the right, those
  put a key, an address or "482 915" the wrong way round. A bare `BasicTextField` has its `typedStyle`.
- Nothing is put to a fixed left or right, and no arrow is a letter in the code: `arrowOn`, `closedSign` and `fromTo` turn.
- The icons that point along the line turn (`autoMirror`).
- `readsFromTheRight` names exactly the languages whose words are in a script of the right, and their sentences have no
  arrow to the right except between two values ("{old} -> {new}": keys, which keep their own order).

HEURISTIC: it reads source, not pixels. What it can't see (a drawing that means a direction) is looked at
in pictures of the app in Arabic, page by page. What the rule itself does is `ReadingDirectionTest`.
"""
from __future__ import annotations

import argparse
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = ROOT / "shared/src"
HOME = ("ReadingDirection.kt", "ReadingText.kt")
WORDS = MAIN / "desktopMain/resources/localization"
LEXED = re.compile(r'"""[\s\S]*?"""|"(?:\\.|\$\{(?:[^{}"]|"[^"\n]*")*\}|[^"\\\n])*"|/\*[\s\S]*?\*/|//[^\n]*')
STAR = re.compile(r"^import androidx\.compose\.material3\.\*$", re.M)
RIGHT = re.compile(r"[֐-׿ؠ-ٟٱ-ۓיִ-﷿ﹰ-ﻼ]")
ARROWS = re.compile("[←→▶◀➔➜]")
ALONG = ("ArrowBack", "ArrowForward", "ArrowRight", "ArrowLeft", "Send", "List", "Exit")
# (file, what): why it is right there.
ALLOWED = {
    ("NodeGraphView.kt", "absolute"): "the graph's own coordinates: a node lies where it lies in every language",
    ("NodeGraphView.kt", "arrow"): "linkArrow, which turns by itself",
    ("DestinationsShell.kt", "BasicText"): "the bar's one or two words, in the style the bar measured",
    ("AuditScreen.kt", "arrow"): "a tool's name and its result, a line the program wrote",
}


def code(text: str) -> str:
    """The text without comments and the words in quotes, line for line."""
    return LEXED.sub(lambda m: "\n" * m.group().count("\n") if m.group()[0] == "/" else '""' + "\n" * m.group().count("\n"), text)


def faults(name: str, text: str) -> list[tuple[int, str, str]]:
    if name.rsplit("/", 1)[-1] in HOME:
        return []
    bare, out = code(text), []

    def each(pattern: str, body: str, what: str, says: str) -> None:
        out.extend((body.count("\n", 0, m.start()) + 1, what, says) for m in re.finditer(pattern, body, re.M))

    for w in ("Text", "OutlinedTextField"):
        each(rf"androidx\.compose\.material3?\.{w}\b(?!\w)", bare, "material", f"Material's {w}: take ai.ciris.mobile.shared.ui.primitives.{w}")
        drawn = re.search(rf"(?<![\w.]){w}\(", re.sub(r"^import .*$", "", bare, flags=re.M))
        if STAR.search(bare) and drawn and f"import ai.ciris.mobile.shared.ui.primitives.{w}\n" not in text and "package ai.ciris.mobile.shared.ui.primitives\n" not in text:
            out.append((bare.count("\n", 0, drawn.start()) + 1, "material", f"{w} is Material's here (import *): import ai.ciris.mobile.shared.ui.primitives.{w}"))
    each(r"(?<![\w.])TextField\(|material3?\.TextField\b", bare, "material", "Material's TextField: take OutlinedTextField or CirisTextField")
    each(r"\bBasicText\(", bare, "BasicText", "BasicText has no direction of its own words: take Text")
    for m in re.finditer(r"\bBasicTextField\(", bare):
        depth, i = 1, m.end()
        while depth and i < len(bare):
            depth += {"(": 1, ")": -1}.get(bare[i], 0)
            i += 1
        if "typedStyle(" not in bare[m.end():i]:
            out.append((bare.count("\n", 0, m.start()) + 1, "BasicTextField", "BasicTextField without typedStyle(value, style)"))
    each(r"\bLocalLocalization\s+provides\b|\bLocalLayoutDirection\s+provides\b", bare, "provides", "provided in InTheLanguage only (LeftToRight for a program's output)")
    each(r"\bTextAlign\.(?:Left|Right)\b|\babsolute(?:Padding|Offset)\b|\bAbsoluteAlignment\.|\bArrangement\.Absolute\b", bare, "absolute", "a fixed side: take Start, End, padding, offset")
    if "/ui/" in f"/{name}" or "/" not in name:
        for m in LEXED.finditer(text):
            if m.group()[0] == '"' and ARROWS.search(m.group()) and not re.search(r"(?:Logger\.\w+|[lL]og(?:Info|Warn|Error|Debug)?)\([^\n]*$", text[:m.start()]):
                out.append((text.count("\n", 0, m.start()) + 1, "arrow", "an arrow as a letter doesn't turn: arrowOn(), closedSign() or fromTo(a, b)"))
    short = name.rsplit("/", 1)[-1]
    return [f for f in out if (short, f[1]) not in ALLOWED]


def leaves(o, at=""):
    for k, v in o.items():
        if isinstance(v, dict):
            yield from leaves(v, f"{at}{k}.")
        elif isinstance(v, str):
            yield f"{at}{k}", v


def of_the_right(bundle: dict) -> bool:
    values = [v for _, v in leaves(bundle)]
    return sum(bool(RIGHT.search(v)) for v in values) * 2 > len(values)


def turned(value: str) -> bool:
    """No arrow to the right in a sentence read from the right, but between two values."""
    return "→" not in re.sub(r"\}\s*→\s*\{", "", value)


def self_test() -> list[str]:
    star = "import androidx.compose.material3.*\n"
    red = ('import androidx.compose.material3.Text\n', star + 'fun a() { Text("x") }', 'androidx.compose.material3.OutlinedTextField(value = v)', star + 'x { OutlinedTextField(v, {}) }',
           'BasicTextField(value = v, textStyle = style)', 'BasicText("a")', 'CompositionLocalProvider(LocalLocalization provides w) {}', 'Text(a, textAlign = TextAlign.Left)',
           'Modifier.absolutePadding(left = 1.dp)', 'Text("→")', 'Text(if (open) "▼" else "▶")', 'Text("$a → $b")', "TextField(v, {})")
    green = ('import ai.ciris.mobile.shared.ui.primitives.Text\n' + star + 'fun a() { Text("x") }', 'BasicTextField(value = v, textStyle = typedStyle(v, style(1)), f = { g() })',
             'import androidx.compose.material3.TextButton\n', '// Text("→")', 'logInfo(method, "a → b")', 'PlatformLogger.i(TAG, "a → $b")', 'Text(a, textAlign = TextAlign.Start)',
             'CirisTextField(tag, v, {})', star + "fun a() { TextButton({}) {} }", 'Text(fromTo(a, b))')
    bad = [f"not red: {r!r}" for r in red if not faults("ui/A.kt", r)] + [f"not green: {g!r}: {faults('ui/A.kt', g)}" for g in green if faults("ui/A.kt", g)]
    bad += [f"arrow {v!r}" for v, ok in (("فتح →", False), ("تدوير {old} → {new}؟", True), ("ا ← ب", True)) if turned(v) != ok]
    if of_the_right({"a": "word"}) or not of_the_right({"a": "فتح", "b": {"c": "ف"}, "d": "CIRIS"}):
        bad.append("the script of a bundle is read wrong")
    return bad


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--self-test", action="store_true")
    if ap.parse_args().self_test:
        bad = self_test()
        print("\n".join(bad) or "check_reading_direction: 13 plants red, 10 clean twins green, and the bundles' rules")
        return bool(bad)
    files = {p.relative_to(MAIN).as_posix(): p.read_text(encoding="utf-8") for p in sorted(MAIN.glob("*Main/**/*.kt"))}
    drawn = sum(len(re.findall(r"(?<![\w.])Text\(", t)) for t in files.values())
    if len(files) < 500 or drawn < 1500:
        print(f"::error::{len(files)} files, {drawn} texts: the reading is wrong, not the app")
        return 1
    said = [(n, *f) for n, t in files.items() for f in faults(n, t)]
    app = next(t for n, t in files.items() if n.endswith("shared/CIRISApp.kt"))
    if len(re.findall(r"\bInTheLanguage\(", code(app))) != 1:
        said.append(("CIRISApp.kt", 1, "root", "the root isn't InTheLanguage"))
    icons = next(t for n, t in files.items() if n.endswith("CIRISMaterialIcons.kt"))
    for i in ALONG:
        at = icons.find(f'name = "Filled.CIRIS{i}"')
        if at < 0 or "autoMirror = true" not in icons[at:at + 300]:
            said.append(("CIRISMaterialIcons.kt", icons.count("\n", 0, max(at, 0)) + 1, "icon", f"CIRIS{i} points along the line and doesn't turn"))
    named = re.search(r"FROM_THE_RIGHT = setOf\(([^)]*)\)", next(t for n, t in files.items() if n.endswith("ListWords.kt")))
    named = set(re.findall(r'"(\w+)"', named[1])) if named else set()
    bundles = {p.stem: json.loads(p.read_text(encoding="utf-8")) for p in sorted(WORDS.glob("??.json"))}
    script = {k for k, b in bundles.items() if of_the_right(b)}
    if named != script or len(bundles) < 29:
        said.append(("ListWords.kt", 1, "languages", f"readsFromTheRight names {sorted(named)}, the bundles in a script of the right are {sorted(script)} of {len(bundles)}"))
    said += [(f"localization/{k}.json", 1, "words", f"{key}: an arrow to the right points back here") for k in script for key, v in leaves(bundles[k]) if not turned(v)]
    for n, line, _, says in said:
        print(f"::error file=client/shared/src/{n},line={line}::{says}")
    print(f"check_reading_direction: {len(files)} files, {drawn} texts, {len(bundles)} languages, {len(said)} fault(s)")
    return bool(said)


if __name__ == "__main__":
    sys.exit(main())
