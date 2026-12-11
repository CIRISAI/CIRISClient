#!/usr/bin/env python3
"""Where a card says one thing and the code does another: every known gap, checked.

    python3 packaging/check_csd_code_gaps.py             # gate: every declared gap is still real
    python3 packaging/check_csd_code_gaps.py --list      # the gaps, card by card
    python3 packaging/check_csd_code_gaps.py --self-test

WHY. A card is written ahead of the code on purpose: the v62 trust-root audit
(2026-11-21) rewrote sixteen cards to say what v62 does, while the client still
offers the 0.5.x menu, reads `charter_quorum` and calls routes v62 retires.
Prose in the card ("the built menu still offers…") is read by nobody who is not
already reading that paragraph, and it goes stale silently the day the code
changes. So each card that is ahead of (or behind) its code says so in a typed
block, and this check proves every entry against the tree:

    ```yaml csd:code_gaps
    - id: halt-kinds
      card: 'five kinds; lifecycle:confirmed is the confirmation of a halt in force'
      code: 'InvocationKind has four kinds and no LIFECYCLE_CONFIRMED'
      where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/models/federation/Accord.kt
      open_until: 'LIFECYCLE_CONFIRMED'
      blocked_on: 'O1 (0.6 route shapes)'
    ```

- `where` is a path or glob from the repo root (`**` crosses directories) and
  must match at least one file. A pointer at nothing is a broken entry, not an
  open gap.
- Exactly one of `open_while` (a regex found in `where` while the gap is open:
  the old behaviour) or `open_until` (a regex NOT found while it is open: the
  new behaviour's marker).
- The gate FAILS when a gap has closed and the entry is still there. Closing a
  gap means deleting its entry in the same commit, so the list is always the
  list of real mismatches and never a history of old ones.
- `blocked_on` and `owner` are optional and only rendered, EXCEPT on a day-one card (DAY_ONE below):
  a `blocked_on` that is not a pointer to a tracked item
  (an issue ref `Repo#123`, or `blocked_upstream:<issue>` naming a row of evidence/blocked_upstream.tsv) is an open
  question and needs `decides:` (who answers it) and `asked:` (YYYY-MM-DD, when it was put to them), else the gap fails. `model` names the
  modelled states (`<var>.<state>`, space-separated; check_csd_model.py) the code cannot represent yet.

What this does NOT do: find a mismatch nobody declared. It makes a declared
mismatch visible (the roster's Code gaps column, `--list`) and keeps it honest.

The value grammar is a strict subset of YAML (one `key: value` per line, values
plain or single-quoted) so this stays stdlib-only, like every check in
packaging/ (AGENTS.md), and check_csd_v3's PyYAML reads the same block.
"""
from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CSD_DIR = Path("FSD/CSD")
BLOCK_RE = re.compile(r"^```yaml csd:code_gaps[ \t]*\n(.*?)^```", re.S | re.M)
ENTRY_START = re.compile(r"^- id:\s*(.+?)\s*$")
FIELD = re.compile(r"^  ([a-z_]+):\s*(.*?)\s*$")
REQUIRED = ("id", "card", "code", "where")
OPTIONAL = ("open_while", "open_until", "blocked_on", "owner", "model", "decides", "asked")
#: The cards a person meets on day one of a new install are the ones that say `day_one: true` in their csd:stage block (marked_day_one). A gap here that waits on an open question
#: must say WHO decides it and WHEN it was asked, or it is a place to leave a defect: on a 0.6 node the
#: trace-consent step shipped with `blocked_on: '§6 Q3'`, nobody chased Q3, and this check accepted it.
#: A `blocked_on` that points at a TRACKED item: an issue ref (`CIRISServer#921`) or a row of
#: evidence/blocked_upstream.tsv (`blocked_upstream:470`, its `issue` column). Anything else on a day-one
#: card is prose, and prose is an open question nobody owns ("the question in section 6, number 3"
#: slipped past a `§6 Qn` pattern): it needs `decides:` and `asked:`.
ISSUE_REF = re.compile(r"\b[A-Za-z][\w-]*#\d+\b")
ROW_REF = re.compile(r"\bblocked_upstream:(\d+)\b")
BLOCKED_UPSTREAM = Path("evidence/blocked_upstream.tsv")
DATE = re.compile(r"^\d{4}-\d{2}-\d{2}$")


class GapError(Exception):
    pass


def _unquote(v: str) -> str:
    if len(v) >= 2 and v[0] == v[-1] == "'":
        return v[1:-1].replace("''", "'")
    if len(v) >= 2 and v[0] == v[-1] == '"':
        raise GapError(f"double-quoted value {v!r}: use single quotes (no escapes to misread)")
    return v


def parse_card(text: str, name: str) -> list[dict]:
    """The entries of a card's `csd:code_gaps` blocks. Malformed is an error, never 'no gaps'."""
    entries: list[dict] = []
    blocks = BLOCK_RE.findall(text)
    if "csd:code_gaps" in text and not blocks:
        raise GapError(f"{name}: mentions a csd:code_gaps fence but none parses (```yaml csd:code_gaps … ```)")
    for body in blocks:
        if body.strip() == "[]":          # YAML for "this card declares none": an empty list, not a malformed entry
            continue
        cur: dict | None = None
        found = 0
        for ln, line in enumerate(body.splitlines(), 1):
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            m = ENTRY_START.match(line)
            if m:
                cur = {"id": _unquote(m.group(1)), "_card": name}
                entries.append(cur)
                found += 1
                continue
            f = FIELD.match(line)
            if not f or cur is None:
                raise GapError(f"{name}: csd:code_gaps line {ln} is not `- id: …` or `  key: value`: {line!r}")
            k, v = f.group(1), _unquote(f.group(2))
            if k not in REQUIRED + OPTIONAL:
                raise GapError(f"{name}: gap {cur['id']!r}: unknown key {k!r} (known: {REQUIRED + OPTIONAL})")
            if k in cur:
                raise GapError(f"{name}: gap {cur['id']!r}: {k} given twice")
            cur[k] = v
        if not found:
            raise GapError(f"{name}: an empty csd:code_gaps block — delete it, or declare a gap")
    seen = set()
    for e in entries:
        for k in REQUIRED:
            if not e.get(k):
                raise GapError(f"{name}: gap {e.get('id')!r}: missing {k}")
        if ("open_while" in e) == ("open_until" in e):
            raise GapError(f"{name}: gap {e['id']!r}: give exactly one of open_while / open_until")
        if e["id"] in seen:
            raise GapError(f"{name}: gap id {e['id']!r} twice")
        seen.add(e["id"])
    return entries


def read_all(root: Path) -> list[dict]:
    files = sorted((root / CSD_DIR).glob("CSD-*.md"))
    if not files:
        raise GapError(f"{root / CSD_DIR}: no CSD-*.md — a check of nothing is a broken path, not a pass")
    out: list[dict] = []
    for f in files:
        out += parse_card(f.read_text(encoding="utf-8"), f.name)
    return out


def count_by_card(csd: Path) -> dict[str, int]:
    """For the roster: entries per card file. Parse errors surface in this gate, not there."""
    out: dict[str, int] = {}
    for f in sorted(csd.glob("CSD-*.md")):
        try:
            out[f.name] = len(parse_card(f.read_text(encoding="utf-8"), f.name))
        except GapError:
            out[f.name] = -1
    return out


def status(root: Path, e: dict) -> tuple[str, str]:
    """('open' | 'closed' | 'broken', why)."""
    files = [p for p in sorted(root.glob(e["where"])) if p.is_file()]
    if not files:
        return "broken", f"where {e['where']!r} matches no file"
    pat = e.get("open_while") or e.get("open_until")
    try:
        rx = re.compile(pat, re.M)
    except re.error as err:
        return "broken", f"regex {pat!r}: {err}"
    hits = [str(p.relative_to(root)) for p in files if rx.search(p.read_text(encoding="utf-8", errors="replace"))]
    if "open_while" in e:
        return ("open", f"{len(hits)} file(s) still match") if hits else (
            "closed", f"open_while {pat!r} no longer matches {e['where']}")
    return ("closed", f"open_until {pat!r} now matches {', '.join(hits[:3])}") if hits else (
        "open", "the new behaviour's marker is absent")


def tracked(root: Path, blocked_on: str) -> bool:
    """True when `blocked_on` points at a tracked item rather than describing a question."""
    if ISSUE_REF.search(blocked_on):
        return True
    rows = set()
    tsv = root / BLOCKED_UPSTREAM
    if tsv.exists():
        rows = {ln.split("\t", 1)[0] for ln in tsv.read_text().splitlines() if ln and not ln.startswith("#")}
    return any(m in rows for m in ROW_REF.findall(blocked_on))


def day_one_problems(root: Path, gaps: list[dict], day_one: tuple[str, ...], need_files: bool) -> list[str]:
    out = []
    if need_files:
        for c in day_one:
            if not list((root / CSD_DIR).glob(f"{c}-*.md")):
                out.append(f"day-one card {c} has no file in {CSD_DIR}: the DAY_ONE list is stale")
    for e in gaps:
        if e["_card"][:7] not in day_one or not e.get("blocked_on") or tracked(root, e["blocked_on"]):
            continue
        miss = [k for k in ("decides", "asked") if not e.get(k)]
        if miss:
            out.append(f"{e['_card']}: gap {e['id']!r} is blocked_on something that is not a tracked item ({e['blocked_on']!r}) on a "
                       f"day-one card and has no {' / '.join(miss)}. Name who decides and the date it was asked "
                       f"(`decides: 'CIRISServer'`, `asked: 2026-12-05`), point blocked_on at an issue (`CIRISServer#921`) or a "
                       f"`blocked_upstream:<issue>` row, or close the gap.")
        elif not DATE.match(e["asked"]):
            out.append(f"{e['_card']}: gap {e['id']!r}: asked {e['asked']!r} is not a date (YYYY-MM-DD)")
    return out


STAGE_RE = re.compile(r"^```yaml csd:stage[ \t]*\n(.*?)^```", re.S | re.M)
DAY_ONE_KEY = re.compile(r"^day_one:\s*(true|false)\s*$", re.M)


def marked_day_one(root: Path) -> tuple[str, ...]:
    """The cards that say `day_one: true` in their csd:stage block. `day_one:` must be true or false; anything else is an
    error, never a silent no."""
    out = []
    for f in sorted((root / CSD_DIR).glob("CSD-*.md")):
        for body in STAGE_RE.findall(f.read_text(encoding="utf-8")):
            for line in body.splitlines():
                if line.startswith("day_one:") and not DAY_ONE_KEY.match(line):
                    raise GapError(f"{f.name}: csd:stage `{line.strip()}`: day_one is `true` or `false`")
            m = DAY_ONE_KEY.search(body)
            if m and m.group(1) == "true":
                out.append(f.name[:7])
    return tuple(out)


def check(root: Path, listing: bool = False, day_one: tuple[str, ...] | None = None, need_files: bool = True) -> int:
    if day_one is None:
        # the cards own the marker; none marked is a failure, never an empty set
        try:
            day_one = marked_day_one(root)
            if not day_one:
                raise GapError("no card says `day_one: true` in its csd:stage block")
        except GapError as err:
            print(f"[FAIL] csd:code_gaps: {err}")
            return 1
    try:
        gaps = read_all(root)
    except GapError as err:
        print(f"[FAIL] csd:code_gaps: {err}")
        return 1
    bad = 0
    for msg in day_one_problems(root, gaps, day_one, need_files):
        print(f"[FAIL] {msg}")
        bad += 1
    for e in gaps:
        st, why = status(root, e)
        if listing:
            print(f"{e['_card']}  [{st}] {e['id']}\n    card: {e['card']}\n    code: {e['code']}"
                  + (f"\n    blocked on: {e['blocked_on']}" if e.get("blocked_on") else ""))
        if st == "closed":
            print(f"[FAIL] {e['_card']}: gap {e['id']!r} has CLOSED ({why}). Delete the entry "
                  f"(and the card's prose that says the code lags) in the same commit.")
            bad += 1
        elif st == "broken":
            print(f"[FAIL] {e['_card']}: gap {e['id']!r} is broken: {why}")
            bad += 1
    cards = len({e["_card"] for e in gaps})
    # a declared gap on a day-one card is green by design; it is counted here so it is visible on the board
    d1_open = [e for e in gaps if e["_card"][:7] in day_one]
    d1_cards = sorted({e["_card"][:7] for e in d1_open})
    print(f"day-one open gaps: {len(d1_open)} on {len(d1_cards)} of {len(day_one)} day-one card(s)"
          + (" (" + ", ".join(f"{c} {sum(1 for e in d1_open if e['_card'][:7] == c)}" for c in d1_cards) + ")"
             if d1_cards else ""))
    if bad:
        print(f"[FAIL] csd:code_gaps: {bad} of {len(gaps)} entries need attention")
        return 1
    print(f"[OK] csd:code_gaps: {len(gaps)} open gap(s) on {cards} card(s), each still true of the tree")
    return 0


def self_test() -> int:
    """Each planted defect goes red; a clean tree goes green."""
    d1 = ("CSD-001",)

    def tree(gaps: str, code: str = "enum class K { A, B }\n", upstream: str = "") -> Path:
        d = Path(tempfile.mkdtemp())
        (d / "evidence").mkdir()
        (d / BLOCKED_UPSTREAM).write_text("# t\nissue\trepo\n" + (f"{upstream}\tCIRISServer\n" if upstream else ""))
        (d / CSD_DIR).mkdir(parents=True)
        (d / "src").mkdir()
        (d / "src/K.kt").write_text(code)
        (d / CSD_DIR / "CSD-001-x.md").write_text(
            "# CSD-001 — X\n\n```yaml csd:stage\nstage: sketched\nowner: t\n```\n\n"
            + (f"```yaml csd:code_gaps\n{gaps}```\n" if gaps is not None else ""))
        return d

    # `day_one: true` in a card's csd:stage marks it day-one; it needs a tracked blocked_on on its gaps like the tuple does
    def marked(flag: str) -> Path:
        d = tree("- id: g\n  card: 'c'\n  code: 'k'\n  where: src/*.kt\n  open_while: 'A'\n  blocked_on: '§6 Q3'\n")
        f = d / CSD_DIR / "CSD-001-x.md"
        f.write_text(f.read_text().replace("owner: t\n", f"owner: t\n{flag}\n"))
        return d
    import io, contextlib
    def rc_of(root: Path) -> int:
        with contextlib.redirect_stdout(io.StringIO()):
            return check(root, need_files=False)
    ok_marked = (rc_of(marked("day_one: true")) != 0 and rc_of(marked("day_one: maybe")) != 0
                 and marked_day_one(marked("day_one: true")) == ("CSD-001",) and marked_day_one(marked("day_one: false")) == ())
    print(f"[self-test] day_one marker: a marked card's untracked blocked_on is red, a bad value is red, true/false read: "
          f"{'red/ok, as it must be' if ok_marked else 'WRONG'}")
    if not ok_marked:
        return 1
    good = "- id: g\n  card: 'C has three'\n  code: 'K has two'\n  where: src/*.kt\n  open_until: '\\bC\\b'\n"
    plants = {
        "a gap whose new marker appeared (open_until matches)": tree(good, "enum class K { A, B, C }\n"),
        "a gap whose old behaviour is gone (open_while no match)":
            tree("- id: g\n  card: 'c'\n  code: 'k'\n  where: src/*.kt\n  open_while: 'GONE'\n"),
        "where matches no file": tree(good.replace("src/*.kt", "nope/*.kt")),
        "both open_while and open_until": tree(good + "  open_while: 'A'\n"),
        "neither open_while nor open_until": tree("- id: g\n  card: 'c'\n  code: 'k'\n  where: src/*.kt\n"),
        "a missing required key": tree("- id: g\n  card: 'c'\n  where: src/*.kt\n  open_while: 'A'\n"),
        "an unknown key": tree(good + "  note: 'x'\n"),
        "a duplicate id": tree(good + good),
        "an empty block": tree(""),
        "a line that is not key: value": tree(good + "  just words\n"),
        "a bad regex": tree(good.replace("'\\bC\\b'", "'(['")),
        "day-one gap blocked on §6 Q3 with no decides/asked": tree(good + "  blocked_on: '§6 Q3'\n"),
        "day-one gap blocked on Q2, decides but no asked": tree(good + "  blocked_on: 'Q2'\n  decides: 'CIRISServer'\n"),
        "day-one gap blocked on PROSE naming a question (the evasion)": tree(good + "  blocked_on: 'CIRISConstitution: the question in section 6, number 3'\n"),
        "day-one gap blocked on a blocked_upstream row that does not exist": tree(good + "  blocked_on: 'blocked_upstream:999'\n", upstream="470"),
        "day-one gap with a malformed asked date": tree(good + "  blocked_on: '§6 Q3'\n  decides: 'x'\n  asked: 'last week'\n"),
    }
    ok = check(tree(good), day_one=d1) == 0 and check(tree(None), day_one=d1) == 0
    if not ok:
        print("[self-test FAIL] a clean tree did not pass")
    for what, d in {"day-one gap blocked on an open question with decides + asked":
                    tree(good + "  blocked_on: '§6 Q3'\n  decides: 'CIRISServer'\n  asked: 2026-12-05\n"),
                    "a day-one gap blocked on an issue ref": tree(good + "  blocked_on: 'CIRISServer#921 (falls away later)'\n"),
                    "a day-one gap blocked on a blocked_upstream row id": tree(good + "  blocked_on: 'blocked_upstream:470'\n", upstream="470"),
                    }.items():
        rc = check(d, day_one=d1)
        print(f"[self-test] {what}: {'GREEN, as it must be' if rc == 0 else 'RED — wrongly refused'}")
        ok &= rc == 0
    stale = tree(good)
    rc = check(stale, day_one=("CSD-001", "CSD-777"))
    print(f"[self-test] a DAY_ONE card with no file: {'red, as it must be' if rc else 'GREEN — the check missed it'}")
    ok &= rc != 0
    for what, d in plants.items():
        rc = check(d, day_one=("CSD-001",))
        print(f"[self-test] {what}: {'red, as it must be' if rc else 'GREEN — the check missed it'}")
        ok &= rc != 0
    print("[OK] self-test: every planted defect went red" if ok else "[FAIL] self-test")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    return check(ROOT, listing=a.list)


if __name__ == "__main__":
    sys.exit(main())
