#!/usr/bin/env python3
"""A control that is off is off for the keyboard, the mouse and a test too (CIRISClient#629, point 8).

    python3 client/tools/check_disabled_press.py              # the gate
    python3 client/tools/check_disabled_press.py --list       # every press modifier, its control, and both `enabled`
    python3 client/tools/check_disabled_press.py --self-test  # each plant red, each clean twin green

THE DEFECT
----------
    Button(onClick = send, enabled = !sending, modifier = Modifier.testableClickable("btn_send") { send() })

`testableClickable` adds a press of its own, and here nobody told it `enabled`. The button is grey and that press is
on: Tab and Enter, a mouse on the button's rim and the test server's `/click` run `send()` again, and a finger does
not. A decision can go out twice that way, and a test that "pressed" the grey button proves nothing.

WHAT IT ASKS of every `testableClickable`, `testableWithHandler` and `testableCombinedClickable`, in every main source
set:

1. The control it sits on has an `enabled =` other than `true`: the modifier has the same one.
2. Its handler does something. An empty one lets `/click` answer that it pressed while nothing happens. Two kinds may
   be empty: a control that is off for good (`enabled = false`), and one whose own `onClick` is empty as well.

There is no baseline: the mend is one argument at the call.

HEURISTIC: it reads source, not types. The control is the call that takes the modifier as an argument, also through
`.then(…)`, `let { … }`, `if` and `when`. It does not see a modifier kept in a variable, a pressable row around a
control that is off, a control drawn by hand (a Box that only dims itself), or an `enabled` the control is given by
position.
"""
from __future__ import annotations

import argparse
import re
import sys

from check_poll_overlap import ROOT, blank, close, sources  # a stdlib-only sibling: one way to read the Kotlin

PRESS = re.compile(r"\.(testableClickable|testableWithHandler|testableCombinedClickable)\s*\(")
DEFINED = re.compile(r"\bfun\s+Modifier$")
NAMED = re.compile(r"\s*(\w+)\s*=(?!=)")
#: Where `enabled` stands when it is given by position.
AT = {"testableClickable": 2, "testableWithHandler": 1}
CALL = re.compile(r"([\w.]+)\s*(?:<[^<>()]*>)?$")
#: What a brace may follow and still be part of one expression.
INSIDE = re.compile(r"(?:\belse|\bwhen|->|\.(?:let|run|also|apply))$")
BRANCH = re.compile(r"\b(?:if|when)\s*$")
COMMENT = re.compile(r"/\*.*?\*/|//[^\n]*", re.S)
EMPTY = re.compile(r"\s*\{\s*\}\s*")
PAIRS = {"(": "()", "{": "{}", "[": "[]"}

Span = tuple[int, int]


def opener(text: str, at: int) -> int | None:
    """The offset of the bracket that is open around [at], or None."""
    depth = 0
    for i in range(at - 1, -1, -1):
        if text[i] in ")}]":
            depth += 1
        elif text[i] in "({[":
            if depth == 0:
                return i
            depth -= 1
    return None


def ahead(text: str, at: int) -> str:
    """The code that ends right before [at]: enough of it to know what a bracket there belongs to."""
    return text[max(0, at - 200):at].rstrip()


def control(text: str, at: int) -> tuple[str, int] | None:
    """(name, offset of its `(`) of the call that takes the modifier at [at] as an argument, or None."""
    while (at := opener(text, at)) is not None:
        before = ahead(text, at)
        if text[at] == "(":
            m = CALL.search(before)
            name = m.group(1) if m else ""
            last = name.split(".")[-1]
            # `.then(` and `modifier.then(` are part of the chain, and so is a bare `(`.
            if last and last not in ("if", "when", "return") and ("." not in name or last[0].isupper()):
                return name, at
        elif text[at] == "{" and not INSIDE.search(before):
            head = opener(text, text.rindex(")", 0, at)) if before.endswith(")") else None
            if head is None or not BRANCH.search(ahead(text, head)):
                return None
    return None


def arguments(text: str, raw: str, paren: int) -> tuple[dict[str, Span], list[Span], int]:
    """(by name, by position, the offset past the `)`) of the call that opens at [paren]."""
    end = close(text, paren, "()")
    spans, start, i = [], paren + 1, paren + 1
    while i < end - 1:
        if text[i] in PAIRS:
            i = close(text, i, PAIRS[text[i]])
            continue
        if text[i] == ",":
            spans.append((start, i))
            start = i + 1
        i += 1
    spans.append((start, end - 1))
    named, placed = {}, []
    for a, z in spans:
        m = NAMED.match(text, a, z)
        if m:
            named[m.group(1)] = (m.end(), z)
        elif words(raw, (a, z)):  # not the nothing after a last comma
            placed.append((a, z))
    return named, placed, end


def words(raw: str, span: Span | None) -> str | None:
    """What stands in [span], on one line and without its comments."""
    return None if span is None else re.sub(r"\s+", " ", COMMENT.sub("", raw[slice(*span)])).strip()


def scan(raw: str) -> list[tuple[int, str, str, str | None, str | None, list[str]]]:
    """(line, tag, control, the control's `enabled`, the modifier's, what is wrong) of every press modifier in a file."""
    if not PRESS.search(raw):
        return []
    text, out = blank(raw), []
    for m in PRESS.finditer(text):
        if DEFINED.search(ahead(text, m.start())):
            continue
        named, placed, end = arguments(text, raw, m.end() - 1)
        own = named.get("enabled")
        at = AT.get(m.group(1))
        if own is None and at is not None and len(placed) > at and not text[slice(*placed[at])].lstrip().startswith("{"):
            own = placed[at]
        mine = words(raw, own)
        tag = words(raw, named.get("tag") or (placed[0] if placed else None)) or "?"
        block = re.compile(r"\s*\{").match(text, end)
        handler = (block.end() - 1, close(text, block.end() - 1)) if block else named.get("onClick") or placed[-1]
        around = control(text, m.start())
        name, its, act = "", None, None
        if around:
            name = around[0].split(".")[-1]
            theirs, _, _ = arguments(text, raw, around[1])
            its, act = words(raw, theirs.get("enabled")), theirs.get("onClick")
        wrong = []
        if its not in (None, "true") and mine != its:
            wrong.append(f"{tag}: its {name} is on only while `{its}`, and its own press "
                         + (f"while `{mine}`" if mine else "is always on") + f": pass `enabled = {its}` to {m.group(1)}")
        idle = act is not None and EMPTY.fullmatch(text, *act) is not None
        if EMPTY.fullmatch(text, *handler) and mine != "false" and its != "false" and not idle:
            wrong.append(f"{tag}: its handler is empty, so /click says it pressed and nothing happens: "
                         "give it what the control does")
        out.append((text.count("\n", 0, m.start()) + 1, tag, name, its, mine, wrong))
    return out


def run(show: bool) -> int:
    files, total, off, bad = sources(), 0, 0, []
    for p in files:
        for line, tag, name, its, mine, wrong in scan(p.read_text(encoding="utf-8")):
            total += 1
            off += its not in (None, "true")
            bad += [f"{p.relative_to(ROOT)}:{line}: {w}" for w in wrong]
            if show:
                print(f"{p.relative_to(ROOT)}:{line}: {tag} on {name or 'a chain of its own'}: {its or 'always'} / {mine or 'always'}")
    if not total or not off:
        bad.append(f"{total} press modifiers found, {off} on a control that can be off: the parser is broken, not the tree clean")
    for b in bad:
        print(f"::error::check_disabled_press: {b}")
    print(f"check_disabled_press (heuristic: true): {len(files)} files, {total} press modifiers, "
          f"{off} on a control that can be off, {len(bad)} finding(s)")
    return 1 if bad else 0


PLANTS = {  # each has exactly one finding
    "the shape of the defect":
        'Button(onClick = send, enabled = !sending, modifier = Modifier.testableClickable("btn_send") { send() })',
    "a chain over several lines": """
        androidx.compose.material3.Button(
            onClick = { send(text) },
            enabled = text.isNotBlank() && !sending, // off while it is out
            colors = ButtonDefaults.buttonColors(containerColor = red),
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable("btn_send_${id.replace("/", "_")}") {
                    send(text)
                }
                .padding(4.dp),
        ) { Text("Send") }""",
    "a handler beside the control's own press":
        'Switch(checked = on, onCheckedChange = set, enabled = ready, modifier = Modifier.testableWithHandler("switch_x") { set(!on) })',
    "a long press": 'Card(enabled = ready, modifier = Modifier.testableCombinedClickable("row_x") { open() })',
    "through then and if":
        'Button(onClick = go, enabled = ready, modifier = m.then(if (tag != null) Modifier.testableClickable(tag) { go() } else Modifier))',
    "through let": 'Button(onClick = go, enabled = ready, modifier = tag?.let { Modifier.testableWithHandler(it) { go() } } ?: Modifier)',
    "in a branch": 'Button(onClick = go, enabled = ready, modifier = when { a -> { Modifier.testableClickable("btn_x") { go() } } else -> Modifier })',
    "another condition": 'Button(onClick = go, enabled = ready && !busy, modifier = Modifier.testableClickable("btn_x", enabled = ready) { go() })',
    "always on beside a control that can be off":
        'Button(onClick = go, enabled = ready, modifier = Modifier.testableWithHandler("btn_x", true) { go() })',
    "an empty handler": 'TextButton(onClick = { go() }, modifier = Modifier.testableClickable("btn_x") {})',
    "an empty handler, told when": 'TextButton(onClick = { go() }, enabled = ready, modifier = Modifier.testableClickable("btn_x", enabled = ready) { })',
    "a handler that is a comment": 'Box(Modifier.testableClickable("btn_x") { /* the Box does it */ })',
    "an empty handler by name": 'Row(Modifier.testableWithHandler("btn_x", onClick = {})) { }',
}
CLEAN = {
    "the same enabled": 'Button(onClick = go, enabled = a && b(c, d), modifier = Modifier.testableClickable("btn_x", enabled = a && b(c, d)) { go() })',
    "the same, laid out otherwise": 'Button(onClick = go, enabled = a &&\n    b, // why\n modifier = Modifier.testableClickable("btn_x", enabled = a && b) { go() },)',
    "by position": 'Button(onClick = go, enabled = ready, modifier = Modifier.testableWithHandler("btn_x", ready) { go() })',
    "by position, with a text": 'Button(onClick = go, enabled = ready, modifier = Modifier.testableClickable("btn_x", "Go", ready) { go() })',
    "always on": 'Button(onClick = go, enabled = true, modifier = Modifier.testableClickable("btn_x") { go() })',
    "never said": 'Button(onClick = go, modifier = Modifier.testableClickable("btn_x") { go() })',
    "a handler by name": 'Row(Modifier.testableWithHandler("btn_x", onClick = go)) { }',
    "a pressable part of a control that can be off": 'Card(onClick = go, enabled = ready) { if (a) { Box(Modifier.testableClickable("btn_x") { more() }) } }',
    "in a comment": '// Button(enabled = ready, modifier = Modifier.testableClickable("btn_x") { go() })\n/* Box(Modifier.testableClickable("btn_x") {}) */',
    "in a string": 'val s = "Button(enabled = ready, modifier = Modifier.testableClickable(tag) { })"',
    "off for good": 'Text("x", Modifier.testableClickable(tag, enabled = false) {})',
    "a control that does nothing either": 'IconButton(onClick = { /* later */ }, modifier = Modifier.testableClickable("btn_x") { })',
    "the definition": 'fun Modifier.testableClickable(tag: String, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed { }',
}


def self_test() -> int:
    wrong = 0
    for kind, cases, want in (("plant", PLANTS, 1), ("clean twin", CLEAN, 0)):
        for name, src in cases.items():
            found = [w for *_, faults in scan(src) for w in faults]
            if len(found) != want:
                wrong += 1
                print(f"::error::check_disabled_press --self-test: {kind} '{name}': wanted {want} finding(s), got {found}")
    print(f"check_disabled_press --self-test: {len(PLANTS)} plants, {len(CLEAN)} clean twins, {wrong} wrong")
    return 1 if wrong else 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    return self_test() if a.self_test else run(a.list)


if __name__ == "__main__":
    sys.exit(main())
