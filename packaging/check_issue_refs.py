#!/usr/bin/env python3
"""NO ISSUE NUMBERS IN WHAT A PERSON READS: no string of the English bundle names a repository and an issue.

    python3 packaging/check_issue_refs.py              # the gate: nonzero on a new or a stale finding
    python3 packaging/check_issue_refs.py --self-test  # each plant red, each clean twin green
    python3 packaging/check_issue_refs.py --list       # every string that names one, and its standing

THE RULE (the client lead, 2026-12-19, from the group's page: "(CIRISPersist#907)" and "(CIRISServer#650)" under a
group's members). "CIRISServer#650" is where the work is tracked. It tells a person nothing they can act on, and it
reads as a fault code. A sentence a person reads says what is so ("who added whom isn't shown yet") and stops. The
reference stays in the card, the code comment and the commit.

So a string of the English bundle that names a repository and an issue fails, unless its key is on one of two lists
kept beside this file:
  packaging/issue_refs_technical.tsv  where a reference may stay: one key per row, with why (closed technical
                                      detail a person opens on purpose, where the reference is the point);
  packaging/issue_refs_baseline.tsv   the strings that named one when this check landed, each with a note.

WHAT COUNTS. `CIRIS<Name>#<digits>`: a repository of this organisation and an issue or pull request number
("CIRISServer#650", "CIRISPersist#907", "CIRISAgent#1211"), anywhere in the value, in or out of brackets.

WHAT DOES NOT. A bare "#12" (a count, an ordinal, a colour); a placeholder ("{issue}"); a key (keys are not read).

THE TWO LISTS, and how they are held (as packaging/check_person_words.py holds its own).
  - A string that names a reference and is on neither list fails: a new surface string with an issue number.
  - A row whose string no longer names one fails, and so does a row whose key has left the bundle: delete it. So the
    baseline only shrinks, and the technical list cannot outlive what it excuses.
  - A key on both lists, and a row with no why or note: each fails.
A baseline row is a string to reword through the translate lane; never add a row to make a new string pass.

WHAT THIS CHECK DOES NOT CATCH. Other languages (a translation that keeps the reference follows its English when
that is reworded; check_localization_sync.py holds the keys in step, not the words). A reference written another
way ("issue 650 on the server"). A string built in Kotlin and not in the bundle. Stdlib only (AGENTS.md).
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EN = ROOT / "client/shared/src/desktopMain/resources/localization/en.json"
TECHNICAL = ROOT / "packaging/issue_refs_technical.tsv"
BASELINE = ROOT / "packaging/issue_refs_baseline.tsv"

#: A repository of this organisation and a number: CIRISServer#650. Not a bare "#12".
REF = re.compile(r"\bCIRIS[A-Za-z0-9_]*#\d+")


def strings(doc, prefix: str = ""):
    """Every (dotted key, value) of the bundle that is a string."""
    for k, v in doc.items():
        if isinstance(v, dict):
            yield from strings(v, f"{prefix}{k}.")
        elif isinstance(v, str):
            yield f"{prefix}{k}", v


def refs(value: str) -> list[str]:
    return REF.findall(value)


def read_list(path: Path) -> tuple[dict[str, str], list[str]]:
    """({key: why}, problems). One row per key: `key<TAB>why`. `#` lines and blank lines are comments."""
    rows, problems = {}, []
    if not path.is_file():
        return rows, [f"{path.name}: the file is not there"]
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip() or line.startswith("#"):
            continue
        parts = line.split("\t")
        key = parts[0].strip()
        why = parts[1].strip() if len(parts) > 1 else ""
        if not key:
            problems.append(f"{path.name}:{n}: a row with no key")
            continue
        if not why:
            problems.append(f"{path.name}:{n}: `{key}` has no why: say what the reference is doing there")
        if key in rows:
            problems.append(f"{path.name}:{n}: `{key}` is listed twice")
        rows[key] = why
    return rows, problems


def check(en: Path, technical: Path, baseline: Path) -> tuple[list[str], dict[str, tuple[str, list[str]]]]:
    """(problems, {key: (standing, refs)}) for every string that names a reference."""
    try:
        doc = json.loads(en.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        return [f"{en}: cannot read the English bundle: {e}"], {}
    tech, problems = read_list(technical)
    base, more = read_list(baseline)
    problems += more
    for key in sorted(set(tech) & set(base)):
        problems.append(f"`{key}` is on both lists: it is technical detail or it is a string to reword, not both")
    found: dict[str, tuple[str, list[str]]] = {}
    values = dict(strings(doc))
    for key, value in values.items():
        got = refs(value)
        if not got:
            continue
        standing = "technical" if key in tech else "baseline" if key in base else "NEW"
        found[key] = (standing, got)
        if standing == "NEW":
            problems.append(f"`{key}` names {', '.join(got)}: a person reads this. Say what is so and leave the "
                            "issue number in the card or the code (or, for closed technical detail, list the key "
                            f"in {technical.name} with why)")
    for name, rows in ((technical.name, tech), (baseline.name, base)):
        for key in sorted(rows):
            if key not in values:
                problems.append(f"{name}: `{key}` is not in the bundle any more: delete the row")
            elif key not in found:
                problems.append(f"{name}: `{key}` no longer names an issue: delete the row")
    return problems, found


def self_test() -> int:
    """Each planted defect goes red and its clean twin stays green, on files of the test's own."""
    cases = []

    def run(name: str, bundle: dict, tech: str, base: str, want_red: bool, needle: str = "") -> None:
        with tempfile.TemporaryDirectory() as d:
            en, t, b = Path(d) / "en.json", Path(d) / "technical.tsv", Path(d) / "baseline.tsv"
            en.write_text(json.dumps(bundle), encoding="utf-8")
            t.write_text(tech, encoding="utf-8")
            b.write_text(base, encoding="utf-8")
            problems, _ = check(en, t, b)
        red = bool(problems) and (not needle or any(needle in p for p in problems))
        ok = red if want_red else not problems
        cases.append((ok, name, problems))

    plain = {"mobile": {"note": "Who added whom isn't shown yet."}}
    planted = {"mobile": {"note": "Who added whom isn't shown yet (CIRISServer#650)."}}
    run("a clean bundle is green", plain, "", "", False)
    run("a planted issue reference is red", planted, "", "", True, "mobile.note")
    run("the same string on the baseline is green", planted, "", "mobile.note\tthe group book is not served\n", False)
    run("the same string on the technical list is green", planted, "mobile.note\tclosed technical detail\n", "", False)
    run("a reference with no brackets is red", {"a": "See CIRISPersist#907 for why."}, "", "", True, "`a`")
    run("a bare number sign is not a reference", {"a": "Step #2 of 3, colour #fff, {issue}#4"}, "", "", False)
    run("a baseline row whose string was reworded is red", plain, "", "mobile.note\told\n", True, "no longer names")
    run("a baseline row whose key left the bundle is red", plain, "", "mobile.gone\told\n", True, "not in the bundle")
    run("a key on both lists is red", planted, "mobile.note\tx\n", "mobile.note\ty\n", True, "both lists")
    run("a row with no why is red", planted, "", "mobile.note\n", True, "no why")
    bad = [c for c in cases if not c[0]]
    for ok, name, problems in cases:
        print(f"  [{'ok' if ok else 'WRONG'}] {name}" + ("" if ok else f": {problems}"))
    if bad:
        print(f"[FAIL] self-test: {len(bad)} of {len(cases)} planted cases did not behave")
        return 1
    print(f"[OK] self-test: {len(cases)} planted cases")
    return 0


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--en", type=Path, default=EN, help="the English bundle (default: the canonical en.json)")
    ap.add_argument("--technical", type=Path, default=TECHNICAL, help="the technical-detail list")
    ap.add_argument("--baseline", type=Path, default=BASELINE, help="the ratchet baseline")
    ap.add_argument("--list", action="store_true", help="print every string that names a reference")
    ap.add_argument("--self-test", action="store_true")
    args = ap.parse_args(argv)
    if args.self_test:
        return self_test()
    problems, found = check(args.en, args.technical, args.baseline)
    if args.list:
        for key in sorted(found):
            standing, got = found[key]
            print(f"  {standing:<9} {key}  {', '.join(got)}")
    counts = {s: sum(1 for v in found.values() if v[0] == s) for s in ("technical", "baseline", "NEW")}
    if problems:
        for p in problems:
            print(f"[FAIL] {p}")
        print(f"issue-refs: {len(problems)} problem(s)")
        return 1
    print(f"[OK] no surface string names a repository and an issue unlisted ({counts['technical']} on the "
          f"technical-detail list, {counts['baseline']} in the baseline)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
