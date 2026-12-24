#!/usr/bin/env python3
"""A value the code fills into a sentence has a place in it, and no place of a sentence is shown empty.

    python3 client/tools/check_string_values.py              # the gate
    python3 client/tools/check_string_values.py --self-test  # each plant red, each clean twin green

THE DEFECT
----------
    Text(localizedString("graph_nodes", "count", nodes.size.toString()))        "graph_nodes": "Nodes"

The sentence has no {count}, so the number is dropped without a word, in every language. 3.1.2 had seventeen such
calls: "Nodes" without a number, "Updated" without a date, "Status" without the status. The reverse shows a person the
place itself: "{count} traces".

WHAT IT ASKS of every sentence the code names, in every main source set, against the English bundle:

1. A value given to it has its place there: a name and a value, `mapOf("name" to …)`, or `.replace("{name}", …)` right
   behind the call. Where the call picks one of several sentences, one of them has it.
2. A place in it is given a value at the call, or the file fills that name in elsewhere.

There is no baseline: the mend is a place in the sentence (in 29 languages) or one argument less. That the other
languages have the places of the English sentence is check_localization_sync.py's to say.

HEURISTIC: it reads source, not types. It knows `localizedString`, `getString`, and a file's own short form of them
that puts a prefix before the key. It does not see a key that is put together at run time, or values kept in a variable.
"""
from __future__ import annotations

import argparse
import json
import re
import sys

from check_poll_overlap import ROOT, sources  # a stdlib-only sibling: one list of the Kotlin that ships

ENGLISH = ROOT / "shared/src/desktopMain/resources/localization/en.json"
COMMENT = re.compile(r'("""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*")|/\*(?:.|\n)*?\*/|//[^\n]*')
SHORT = re.compile(r'fun (\w+)\((\w+): String[^)]*\)[^=\n]*=\s*(?:localizedString|(?:\w+\.)?getString)\("([\w.]*)\$\{?\2\b')
FILLS = re.compile(r"\s*\.replace\(")
PLACE = re.compile(r"\{(\w+)\}")


def flat(d: dict, before: str = "") -> dict[str, str]:
    out: dict[str, str] = {}
    for k, v in d.items():
        out.update(flat(v, f"{before}{k}.") if isinstance(v, dict) else {before + k: str(v)})
    return out


def past_string(text: str, at: int) -> int:
    """The offset past the string that opens at `at`, its `${…}` parts included."""
    if text.startswith('"""', at):
        return text.index('"""', at + 3) + 3
    at += 1
    while text[at] != '"':
        if text[at] == "\\":
            at += 2
        elif text.startswith("${", at):
            at = past_brackets(text, at + 1)[1]
        else:
            at += 1
    return at + 1


def past_brackets(text: str, at: int) -> tuple[list[str], int]:
    """What stands between the commas of the bracket that opens at `at`, and the offset past the one that closes it."""
    depth, parts, start = 0, [], at + 1
    while True:
        c = text[at]
        if c == '"':
            at = past_string(text, at)
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
            if depth == 0:
                parts.append(text[start:at])
                return [p for p in (re.sub(r"^\s*\w+\s*=(?!=)", "", p).strip() for p in parts) if p], at + 1
        elif c == "," and depth == 1:
            parts.append(text[start:at])
            start = at + 1
        at += 1


def scan(source: str, english: dict[str, str]) -> tuple[int, list[tuple[int, str]]]:
    """How many calls were read, and what is wrong with them: (line, what)."""
    text = COMMENT.sub(lambda m: m.group(1) or re.sub(r"[^\n]", " ", m.group()), source)
    before = {"localizedString": "", "getString": ""} | {m.group(1): m.group(3) for m in SHORT.finditer(text)}
    read, wrong = 0, []
    for m in re.finditer(r"\b(" + "|".join(before) + r")\(", text):
        if re.search(r"\bfun\s+$", text[max(0, m.start() - 20) : m.start()]):
            continue
        parts, end = past_brackets(text, m.end() - 1)
        keys = [k for k in (before[m.group(1)] + k for k in re.findall(r'"([\w.]+)"', parts[0])) if k in english] if parts else []
        if not keys:
            continue
        rest, given = parts[1:], set()
        if len(rest) == 2 and re.fullmatch(r'"\w+"', rest[0]):
            given = {rest[0][1:-1]}
        elif len(rest) == 1 and rest[0].startswith("mapOf("):
            given = set(re.findall(r'"(\w+)"\s+to\b', rest[0]))
        elif rest:
            continue
        while more := FILLS.match(text, end):
            args, end = past_brackets(text, more.end() - 1)
            if args and (name := re.fullmatch(r'"\{(\w+)\}"', args[0])):
                given.add(name.group(1))
        read += 1
        line = text.count("\n", 0, m.start()) + 1
        places = [set(PLACE.findall(english[k])) for k in keys]
        for name in sorted(given - set().union(*places)):
            wrong.append((line, f'{" / ".join(keys)} has no place for {{{name}}}: "{english[keys[0]]}"'))
        for key, has in zip(keys, places):
            for name in sorted(has - given):
                if f'"{{{name}}}"' not in text and not re.search(rf'"{name}"\s+to\b', text):
                    wrong.append((line, f'{key} is shown with an empty place {{{name}}}: "{english[key]}"'))
    return read, wrong


SENTENCES = {"nodes": "Nodes", "nodes_n": "Nodes: {n}", "one": "One person", "many": "{n} people", "mobile.by": "Updated {when} by {who}"}
PLANTS = {
    "a value with no place": 'Text(localizedString("nodes", "n", "12"))',
    "no place in a map": 'val x = localizedString("nodes_n", mapOf("n" to "1", "who" to me))',
    "no place behind the call": 'localizedString("nodes")\n    // the number\n    .replace("{n}", count.toString())',
    "none of the sentences has it": 'localizedString(if (a) "nodes" else "one", "n", "2")',
    "an empty place": 'Text(localizedString("nodes_n"))',
    "through the file's short form": 'private fun s(key: String): String = localizedString("mobile.$key")\nval y = s("by").replace("{who}", me)',
}
CLEAN = {
    "a value with its place": 'Text(localizedString("nodes_n", "n", "${rows.size}"))',
    "both in a map": 'localizedString("mobile.by", mapOf("when" to date(row, "short"), "who" to me))',
    "both behind the call": 'localizedString("mobile.by")\n    .replace("{when}", at)\n    // who it was\n    .replace("{who}", me)',
    "one of the sentences has it": 'localizedString(if (n == 1) "one" else "many", "n", "$n")',
    "filled in later": 'val line = localizedString("nodes_n")\nText(line.replace("{n}", "3"))',
    "only in a comment": '// localizedString("nodes", "n", "12")',
}


def self_test() -> int:
    wrong = 0
    for kind, cases, want in (("plant", PLANTS, 1), ("clean twin", CLEAN, 0)):
        for name, src in cases.items():
            found = scan(src, SENTENCES)[1]
            if len(found) != want:
                wrong += 1
                print(f"::error::check_string_values --self-test: {kind} '{name}': wanted {want} finding(s), got {found}")
    print(f"check_string_values --self-test: {len(PLANTS)} plants, {len(CLEAN)} clean twins, {wrong} wrong")
    return 1 if wrong else 0


def run() -> int:
    english, read, bad = flat(json.loads(ENGLISH.read_text(encoding="utf-8"))), 0, []
    for p in sources():
        n, wrong = scan(p.read_text(encoding="utf-8"), english)
        read += n
        bad += [f"{p.relative_to(ROOT)}:{line}: {what}" for line, what in wrong]
    if not read:
        print("::error::check_string_values: no sentence found under shared/src: a check that reads nothing is not a pass")
        return 1
    for b in bad:
        print(f"::error::{b}")
    print(f"check_string_values (heuristic: true): {read} sentences named by the code, {len(bad)} finding(s)")
    return 1 if bad else 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--self-test", action="store_true")
    return self_test() if ap.parse_args().self_test else run()


if __name__ == "__main__":
    sys.exit(main())
