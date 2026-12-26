#!/usr/bin/env python3
"""The card -> test join: every test that claims a card case names a case the card declares.

    python3 packaging/check_csd_cases.py              # gate
    python3 packaging/check_csd_cases.py --list       # coverage per card, uncovered cases
    python3 packaging/check_csd_cases.py --baseline   # re-record packaging/csd5/uncovered_cases_baseline.json
    python3 packaging/check_csd_cases.py --self-test

WHY. "Tests are supposed to be generated FROM the CSD, so test failures are CSD failures." Today none
of the *Test.kt files is generated from a card: check_csd5.py generates TLA+ and the tag export, and the
hand-written tests have no link to a card. Run 26 failed seven setup tests whose expectations nobody could
trace to a card member. This is the first step: a JOIN. check_csd5.py --cases writes
packaging/csd5/cases.json (one case per (member, outcome) a CSD/5 card declares); a test marks the case it
covers with ONE line, in the comment syntax of its language:

    // csd-case: CSD-082 claim_result=refused          (Kotlin)
    # csd-case: CSD-082 claim_result=refused:claim.pin_wrong     (Python, YAML)

Id form: `<card> <member>=<outcome>` (a case of a chain that several wizards hand off to is once per citing card, with its context: `CSD-147 anchor=done @CSD-082(mode=agent)`); member is a local (`claim_result`), a read (`rkey`), a carried enum
(`rkey.kind`) or a write (`halt`, and `write.halt` when a read or local has the same name); outcome is a value,
or `refused:<id>` for a reason id the member lists under `reasons:`. The ids are in cases.json.

THE RULES
- A marker naming a case the cards do not declare FAILS: a test for something no card says is a card failure,
  or a test about to rot. That is the direction that makes a test failure a CSD failure.
- A marker that is not exactly that form FAILS (malformed), and a file where `csd-case:` plainly occurs but no
  marker parses FAILS loudly: a parser that finds nothing where the construct exists never passes.
- A declared case with no marker is DEBT, held by packaging/csd5/uncovered_cases_baseline.json, a ratchet in
  both directions: a new uncovered case fails, and a baseline entry that is now covered (or no longer a case)
  fails as stale until re-recorded. Uncovered counts for the day-one cards are printed first.

A case is covered by a marker, or by the run of the real app against the cards: testing/gate/case_results.json
lists the cases that were right when testing/realnode/card_cases.py last recorded (.github/workflows/card-cases.yml
runs it every night and goes red when one of them no longer is). Cases that run performs beyond cases.json (one per
state of a block) are its own; testing/test_case_proxy.py checks their names.

Scans client/shared/src/**/*Test.kt, testing/**/*.py and testing/flows/**/*.yaml. Stdlib only.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "packaging"))
CASES = Path("packaging/csd5/cases.json")
BASELINE = Path("packaging/csd5/uncovered_cases_baseline.json")
RECORD = Path("testing/gate/case_results.json")
GLOBS = ("client/shared/src/**/*Test.kt", "testing/**/*.py", "testing/flows/**/*.yaml")

MARKER = re.compile(
    r"^\s*(?:.*?\s)?(?://|#)\s*csd-case:\s+(CSD-\d{3})\s+([A-Za-z_][\w.]*)=([A-Za-z_]\w*(?::[\w.\-]+)?)(\s+@CSD-\d{3}\([\w=,.\-]*\))?\s*$")
MENTION = "csd-case:"


class JoinError(Exception):
    pass


def day_one() -> tuple[str, ...]:
    from check_csd_code_gaps import marked_day_one  # noqa: PLC0415
    return marked_day_one(ROOT)


def load_cases(root: Path) -> dict[str, dict]:
    p = root / CASES
    if not p.exists():
        raise JoinError(f"{CASES} does not exist: run python3 packaging/check_csd5.py --cases {CASES}")
    cases = json.loads(p.read_text()).get("cases") or []
    if not cases:
        raise JoinError(f"{CASES} holds ZERO cases: the generator found nothing, which is a broken path, not a pass")
    return {c["id"]: c for c in cases}


def scan(root: Path) -> tuple[dict[str, list[str]], list[str], int]:
    """({case id: [file:line]}, problems, files scanned). A mention that does not parse is a problem."""
    found: dict[str, list[str]] = defaultdict(list)
    problems: list[str] = []
    files = 0
    seen: set[Path] = set()
    for g in GLOBS:
        for f in sorted(root.glob(g)):
            if f in seen or not f.is_file():
                continue
            seen.add(f)
            files += 1
            text = f.read_text(encoding="utf-8", errors="replace")
            if MENTION not in text:
                continue
            parsed = 0
            for n, line in enumerate(text.splitlines(), 1):
                if MENTION not in line:
                    continue
                m = MARKER.match(line)
                where = f"{f.relative_to(root)}:{n}"
                if not m:
                    problems.append(f"{where}: malformed marker {line.strip()[:100]!r}; the form is "
                                    f"`// csd-case: CSD-NNN member=outcome` (one per line, `#` in Python/YAML)")
                    continue
                parsed += 1
                found[f"{m.group(1)} {m.group(2)}={m.group(3)}{m.group(4) or ''}"].append(where)
            if not parsed:
                problems.append(f"{f.relative_to(root)}: `{MENTION}` occurs but NO marker parsed; the scan refuses to "
                                f"read that as 'no markers'")
    return dict(found), problems, files


def ran(root: Path) -> dict[str, str]:
    """{case id: round} of the cases the last recorded run of the real app found right."""
    if not (root / RECORD).exists():
        return {}
    doc = json.loads((root / RECORD).read_text(encoding="utf-8"))
    out = {c: k for k, v in doc.items() if isinstance(v, dict) for c in v.get("pass") or []}
    if not out:
        raise JoinError(f"{RECORD} is there and lists no case that was right: a broken record, not a pass")
    return out


def evaluate(root: Path) -> dict:
    cases = load_cases(root)
    found, problems, files = scan(root)
    marked = len(found)
    for case, kind in ran(root).items():
        if case in cases:
            found.setdefault(case, []).append(f"{RECORD} ({kind})")
    if not files:
        problems.append("the scan found ZERO test files: the globs are wrong, not the tree")
    unknown = {k: v for k, v in found.items() if k not in cases}
    for k, where in sorted(unknown.items()):
        problems.append(f"{', '.join(where[:3])}: cites case `{k}`, which no card declares. A test for something the "
                        f"card does not say is a card failure: add it to the card, or fix/remove the marker")
    uncovered: dict[str, list[str]] = defaultdict(list)
    for cid, c in cases.items():
        if cid not in found:
            uncovered[c.get("for_card", c["card"])].append(cid)
    b = json.loads((root / BASELINE).read_text()) if (root / BASELINE).exists() else {}
    for card, ids in uncovered.items():
        new = sorted(set(ids) - set(b.get(card, [])))
        if new:
            problems.append(f"{card}: {len(new)} case(s) declared by the card have no test marker and are not "
                            f"baselined, first: {new[0]}. Add `csd-case:` to the test that covers it (or record "
                            f"the debt with --baseline)")
    for card, ids in b.items():
        if card.startswith("_"):
            continue
        stale = sorted(i for i in ids if i in found or i not in cases)
        if stale:
            problems.append(f"{BASELINE}: {card} lists {len(stale)} case(s) now covered or no longer declared "
                            f"(first: {stale[0]}); re-record with --baseline")
    return {"cases": cases, "found": found, "uncovered": {k: sorted(v) for k, v in uncovered.items()},
            "problems": problems, "files": files, "marked": marked}


def report(r: dict, root: Path, verbose: bool = False) -> None:
    per_card: dict[str, int] = defaultdict(int)
    for c in r["cases"].values():
        per_card[c.get("for_card", c["card"])] += 1
    d1 = day_one()
    print("day-one cards, uncovered / declared cases:")
    for card in d1:
        tot = per_card.get(card, 0)
        unc = len(r["uncovered"].get(card, []))
        print(f"  {card}: {unc} / {tot}" + ("   (the card declares no cases)" if tot == 0 else ""))
    tot_unc = sum(len(v) for v in r["uncovered"].values())
    run = {c for c, where in r["found"].items() if any(w.startswith(str(RECORD)) for w in where)}
    print(f"all gated cards: {tot_unc} uncovered of {len(r['cases'])} cases; {r['marked']} case(s) named by "
          f"a marker in {r['files']} file(s), {len(run)} found right by the last recorded run of the real app")
    if verbose:
        for card, ids in sorted(r["uncovered"].items()):
            for i in ids:
                print(f"    uncovered {i}")


def gate(root: Path, verbose: bool = False) -> int:
    try:
        r = evaluate(root)
    except JoinError as e:
        print(f"[FAIL] csd-cases: {e}")
        return 1
    report(r, root, verbose)
    for p in r["problems"]:
        print(f"[FAIL] {p}")
    if r["problems"]:
        print(f"[FAIL] csd-cases: {len(r['problems'])} problem(s)")
        return 1
    print("[OK] csd-cases: every marker names a declared case; the uncovered cases are exactly the baseline")
    return 0


def baseline(root: Path) -> int:
    try:
        r = evaluate(root)
    except JoinError as e:
        print(f"[FAIL] csd-cases: {e}")
        return 1
    hard = [p for p in r["problems"] if "no card declares" in p or "malformed" in p or "NO marker parsed" in p or "ZERO" in p]
    if hard:
        for p in hard:
            print(f"[FAIL] {p}")
        print("[FAIL] csd-cases: refusing to record a baseline over a bad marker")
        return 1
    out = {"_note": "Ratchet for packaging/check_csd_cases.py: card cases (packaging/csd5/cases.json) no test marker "
                    "covers yet. A new uncovered case fails; a case that gets a `csd-case:` marker must be removed "
                    "(re-record with --baseline). This is debt, not a pass."}
    out.update({k: v for k, v in sorted(r["uncovered"].items())})
    (root / BASELINE).write_text(json.dumps(out, indent=1) + "\n")
    print(f"baseline re-recorded: {sum(len(v) for v in r['uncovered'].values())} uncovered case(s) on {len(r['uncovered'])} card(s)")
    return 0


# ─── self-test ────────────────────────────────────────────────────────────────


def _tree(cases: list[str], markers: dict[str, str], base: dict | None = None) -> Path:
    d = Path(tempfile.mkdtemp())
    (d / "packaging/csd5").mkdir(parents=True)
    doc = {"cases": [{"id": c, "card": c.split()[0], "member": "m", "kind": "write", "outcome": "x",
                      "confirm_before": False, "view_tags": []} for c in cases]}
    (d / CASES).write_text(json.dumps(doc))
    for rel, text in markers.items():
        (d / rel).parent.mkdir(parents=True, exist_ok=True)
        (d / rel).write_text(text)
    if base is not None:
        (d / BASELINE).write_text(json.dumps(base))
    return d


def self_test() -> int:
    ok = True
    K = "client/shared/src/commonTest/kotlin/AT_Test.kt".replace("AT_Test", "ATest")
    A, B = "CSD-082 claim_result=refused", "CSD-082 claim_result=done"
    good = f"class T {{\n    // csd-case: {A}\n    fun a() {{}}\n}}\n"

    def run(what: str, d: Path, want_red: bool) -> None:
        nonlocal ok
        import contextlib
        import io
        with contextlib.redirect_stdout(io.StringIO()) as buf:
            rc = gate(d)
        good_ = (rc != 0) == want_red
        ok &= good_
        print(f"[self-test] {what}: {'red' if rc else 'green'}" + ("" if good_ else "  <-- WRONG"))
        if want_red and rc:
            line = next((ln for ln in buf.getvalue().splitlines() if ln.startswith("[FAIL] ") and "csd-cases:" not in ln), "")
            print(f"            {line[:150]}")

    run("a clean tree: B baselined, A covered", _tree([A, B], {K: good}, {"CSD-082": [B]}), False)
    run("a marker naming an UNKNOWN case", _tree([A, B], {K: good.replace("refused", "exploded")}, {"CSD-082": [B]}), True)
    run("a MALFORMED marker (no `=`)", _tree([A, B], {K: "// csd-case: CSD-082 claim_result refused\n"}, {"CSD-082": [A, B]}), True)
    run("`csd-case:` occurs but nothing parses", _tree([A], {K: "// csd-case: nonsense\n"}, {"CSD-082": [A]}), True)
    run("a case removed from the card while a test still cites it", _tree([B], {K: good}, {"CSD-082": []}), True)
    run("a NEW uncovered case (not in the baseline)", _tree([A, B], {K: good}, {"CSD-082": []}), True)
    run("a STALE baseline (the case is now covered)", _tree([A, B], {K: good}, {"CSD-082": [A, B]}), True)
    run("a baseline entry for a case the card no longer declares", _tree([A], {K: good}, {"CSD-082": [B]}), True)
    run("a Python marker covers a case (green)", _tree([A, B], {"testing/test_x.py": f"# csd-case: {A}\n"}, {"CSD-082": [B]}), False)
    run("a YAML marker covers a case (green)", _tree([A, B], {"testing/flows/x.yaml": f"# csd-case: {B}\nsteps: []\n"}, {"CSD-082": [A]}), False)
    run("a reason-id marker covers its own case only", _tree([A + ":claim.pin_wrong", A], {K: f"// csd-case: {A}:claim.pin_wrong\n"}, {"CSD-082": [A]}), False)
    CH = "CSD-147 anchor=done @CSD-082(mode=agent)"
    run("a chain case cited with its citing card and context (green)", _tree([CH], {K: f"// csd-case: {CH}\n"}, {}), False)
    run("a chain case cited WITHOUT its context is an unknown case (red)", _tree([CH], {K: "// csd-case: CSD-147 anchor=done\n"}, {"CSD-147": [CH]}), True)
    run("a chain case cited with the wrong context (red)", _tree([CH], {K: "// csd-case: CSD-147 anchor=done @CSD-082(mode=node)\n"}, {"CSD-147": [CH]}), True)
    rec = lambda good: {"testing/gate/case_results.json": json.dumps({"_note": "n", "node": {"pass": good, "blocked": {}}}), K: f"// csd-case: {A}\n"}
    run("a case the recorded run found right is covered (green)", _tree([A, B], rec([B, "CSD-082 list=loading"]), {}), False)
    run("a recorded case still in the baseline is stale", _tree([A, B], rec([B]), {"CSD-082": [B]}), True)
    run("a case the recorded run did not find right is not covered", _tree([A, B], rec([A]), {}), True)
    run("a record that lists nothing", _tree([A, B], rec([]), {"CSD-082": [B]}), True)
    run("no test files at all", _tree([A], {}, {"CSD-082": [A]}), True)
    try:
        _ = load_cases(_tree([], {}))
        ok = False
        print("[self-test] a cases.json with zero cases: GREEN <-- WRONG")
    except JoinError:
        print("[self-test] a cases.json with zero cases: red")
    print("[OK] self-test: every planted defect went red, the clean cases green" if ok else "[FAIL] self-test")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--root", type=Path, default=ROOT)
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--baseline", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    if a.baseline:
        return baseline(a.root)
    return gate(a.root, a.list)


if __name__ == "__main__":
    sys.exit(main())
