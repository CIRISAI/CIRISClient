#!/usr/bin/env python3
"""The CSD roster: every card number, whether it is a card, reserved, or retired.

    python3 packaging/gen_csd_roster.py            # write FSD/CSD/README.md
    python3 packaging/gen_csd_roster.py --check    # gate: README current, no number reused
    python3 packaging/gen_csd_roster.py --self-test

WHY. Card numbers were being reserved in issue text (CIRISClient#179 holds
111-119 and 127-128) and in another repo (CIRISRegistry drafted 120-126 for the
CIRISPortal fold, CIRISClient#206), and retired inside the card that absorbed
them (CSD-034 lives on only as a sentence in CSD-046). Nothing in the tree said
which numbers were taken, so the next card could take one.

So the roster is GENERATED: the cards on disk say what is adopted (number,
title, stage, flow), and `FSD/CSD/numbers.tsv` — hand-maintained, one row per
number — says what is reserved, retired, or kept for test fixtures. `--check`
fails when the README is stale, when two files share a number, when a file's
heading disagrees with its filename, and when a card lands on a reserved or
retired number (adopting a reserved card means deleting its row in the same
commit; a retired number is never reused).

WHICH CARDS ARE MODELLED (CIRISClient#391). A card is gated under CSD/5 when it
carries the three blocks `csd:inputs`, `csd:view` and `csd:acts`; `csd:model` is
something else (the binding to CIRISConstitution's model). The roster says so
per card, with the model's distinct states (`formal/csd5/<card>.join.json`) and
its generated cases and how many a test covers (`packaging/csd5/cases.json`,
`uncovered_cases_baseline.json`). It READS those committed files and never runs
check_csd5.py, so regenerate the roster after `--write-tla` or `--cases`. The
states are the whole model's, the count TLC agrees with (and the 3,000,000 bound,
TLC's). The explorer may store fewer (FSD/CSD5.md §7.4); that count is the search's,
not the card's, so no generated file carries it and the roster does not show it.
`--check` also fails when a card's `**Standard**:` line and its blocks disagree
about CSD/5, in either direction: six gated cards did not say so, and a reader
who trusted the headers got the count wrong.

WHOLE-CARD DRAFTS. A card whose screen is not built cannot be gated (the gate's
tie to the code is the tags the Kotlin draws), so its three blocks sit under
`yaml csd5-draft:inputs`, `:view` and `:acts` fences, and
`packaging/check_csd5_drafts.py` walks them. The roster lists such a card as
`draft`, never `yes`, and counts it apart: it has no model, no TLA+ module and
no cases. `--check` fails when the card's `**Standard**:` line does not say
`CSD5 draft`, when a header says it on a card with no draft, when a card has
some of the three fences, and when a card is both gated and a draft.

Stdlib only, like every check in packaging/ (AGENTS.md).
"""
from __future__ import annotations

import argparse
import json
import re
import shutil
import sys

sys.path.insert(0, str(__import__("pathlib").Path(__file__).resolve().parent))
import check_csd_code_gaps as code_gaps  # noqa: E402  (stdlib-only sibling)
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CSD_DIR = Path("FSD/CSD")
NUMBERS = "numbers.tsv"
README = "README.md"

FILE_RE = re.compile(r"^CSD-(\d{3})-[a-z0-9-]+\.md$")
HEAD_RE = re.compile(r"^# CSD-(\d{3}) — (.+)$")
STAGE_RE = re.compile(r"^```yaml csd:stage\s*\n(?:.*\n)*?stage:\s*([a-z]+)\s*$", re.M)
FLOW_RE = re.compile(r"^\*\*Flow\*\*:\s*(.*)$", re.M)
STANDARD_RE = re.compile(r"\*\*Standard\*\*:\s*([^\n·]*)")
CSD5_BLOCKS = ("inputs", "view", "acts")
#: A WHOLE-CARD DRAFT (FSD/CSD5_GUIDE.md, "the draft fence"): the same three blocks under `yaml csd5-draft:<name>`
#: fences, for a card whose screen is not built, which the gate cannot read (its tie to the code is the tags the
#: Kotlin draws). `packaging/check_csd5_drafts.py` walks it against the same laws. It is not modelled: no TLA+
#: module, no cases, and the roster says `draft`, never `yes`. Its **Standard**: line says DRAFT_WORDS.
DRAFT_WORDS = "CSD5 draft"
JOIN_DIR = Path("formal/csd5")
CASES = Path("packaging/csd5/cases.json")
UNCOVERED = Path("packaging/csd5/uncovered_cases_baseline.json")
STATUSES = ("reserved", "retired", "test")
# Must match check_csd_v3.STAGES; cross-checked below rather than imported,
# because check_csd_v3 needs PyYAML and this check must run before installs.
STAGES = ("envisioned", "sketched", "building", "testable", "verified", "shipped")


class RosterError(Exception):
    pass


def _v3_stages(root: Path) -> tuple[str, ...]:
    text = (root / "packaging/check_csd_v3.py").read_text()
    m = re.search(r"^STAGES\s*=\s*\(([^)]*)\)", text, re.M) or re.search(
        r"^STAGES\s*=\s*\[([^\]]*)\]", text, re.M)
    if not m:
        raise RosterError("packaging/check_csd_v3.py: no STAGES tuple found — the stage list this "
                          "roster mirrors has moved; update _v3_stages")
    return tuple(re.findall(r"[\"']([a-z]+)[\"']", m.group(1)))


def read_cards(csd: Path) -> dict[int, dict]:
    cards: dict[int, dict] = {}
    problems = []
    for f in sorted(csd.glob("CSD-*.md")):
        m = FILE_RE.match(f.name)
        if not m:
            problems.append(f"{f.name}: not CSD-NNN-slug.md")
            continue
        n = int(m.group(1))
        text = f.read_text()
        h = HEAD_RE.match(text.splitlines()[0] if text else "")
        if not h:
            problems.append(f"{f.name}: first line is not '# CSD-NNN — Title'")
            continue
        if int(h.group(1)) != n:
            problems.append(f"{f.name}: heading says CSD-{h.group(1)}, filename says CSD-{n:03d}")
        s = STAGE_RE.search(text)
        if not s:
            problems.append(f"{f.name}: no `yaml csd:stage` block with a stage")
            continue
        if s.group(1) not in STAGES:
            problems.append(f"{f.name}: stage {s.group(1)!r} is not one of {STAGES}")
        flow = "—"
        fm = FLOW_RE.search(text)
        if fm:
            p = re.search(r"`(testing/flows/[^`]+)`", fm.group(1))
            flow = f"`{p.group(1)}`" if p else "none yet"
        if n in cards:
            problems.append(f"{f.name}: CSD-{n:03d} is also {cards[n]['file']}")
            continue
        blocks = [b for b in CSD5_BLOCKS if re.search(rf"^```yaml csd:{b}\s*$", text, re.M)]
        gated = len(blocks) == len(CSD5_BLOCKS)
        if blocks and not gated:
            problems.append(f"{f.name}: carries csd:{', csd:'.join(blocks)} and not all of "
                            f"csd:{', csd:'.join(CSD5_BLOCKS)} — a CSD/5 card has the three")
        std = STANDARD_RE.search(text)
        says5 = bool(std and "CSD/5" in std.group(1))
        if gated and not says5:
            problems.append(f"{f.name}: carries the CSD/5 blocks, and its **Standard**: line does not say CSD/5")
        if says5 and not gated:
            problems.append(f"{f.name}: its **Standard**: line says CSD/5, and it does not carry "
                            f"csd:{', csd:'.join(CSD5_BLOCKS)}")
        drafted = [b for b in CSD5_BLOCKS if re.search(rf"^```yaml csd5-draft:{b}\s*$", text, re.M)]
        draft = len(drafted) == len(CSD5_BLOCKS)
        if drafted and not draft:
            problems.append(f"{f.name}: carries csd5-draft:{', csd5-draft:'.join(drafted)} and not all of "
                            f"csd5-draft:{', csd5-draft:'.join(CSD5_BLOCKS)} — a whole-card draft has the three")
        if drafted and blocks:
            problems.append(f"{f.name}: carries a gated CSD/5 block and a whole-card draft — a card is one or the other")
        says_draft = bool(std and DRAFT_WORDS in std.group(1))
        if draft and not says_draft:
            problems.append(f"{f.name}: carries a whole-card CSD/5 draft, and its **Standard**: line does not say "
                            f"`{DRAFT_WORDS}`")
        if says_draft and not draft:
            problems.append(f"{f.name}: its **Standard**: line says `{DRAFT_WORDS}`, and it does not carry "
                            f"csd5-draft:{', csd5-draft:'.join(CSD5_BLOCKS)}")
        cards[n] = {"file": f.name, "title": h.group(2).strip(), "stage": s.group(1), "flow": flow,
                    "gated": gated, "draft": draft and not blocks}
    gaps = code_gaps.count_by_card(csd)
    for c in cards.values():
        c["gaps"] = gaps.get(c["file"], 0)
    if not cards and not problems:
        raise RosterError(f"{csd}: no CSD-*.md parsed — a roster of nothing is a broken parser, not an empty set")
    if problems:
        raise RosterError("\n".join(problems))
    return cards


def read_models(root: Path, cards: dict[int, dict]) -> None:
    """Per gated card: the model's distinct states, its cases, and the cases a test covers.

    Read from the files check_csd5.py commits. A gated card with no join file, or a
    cases file that names no gated card, is a broken reader or a missing generation
    step, and fails here instead of printing a dash."""
    gated = {n for n, c in cards.items() if c["gated"]}
    for c in cards.values():
        c["states"], c["parts"], c["cases"], c["covered"] = None, 0, None, None
    if not gated:
        return
    problems = []
    try:
        doc = json.loads((root / CASES).read_text())
        uncovered_doc = json.loads((root / UNCOVERED).read_text())
    except (OSError, ValueError) as e:
        raise RosterError(f"cannot read the case files ({e}) — run `python3 packaging/check_csd5.py --cases {CASES}`")
    uncovered = {i for k, v in uncovered_doc.items() if isinstance(v, list) for i in v}
    total: dict[str, int] = {}
    cov: dict[str, int] = {}
    for case in doc.get("cases", []):
        card = case["card"]
        total[card] = total.get(card, 0) + 1
        cov[card] = cov.get(card, 0) + (case["id"] not in uncovered)
    if not total:
        raise RosterError(f"{CASES}: no cases parsed — a roster of nothing is a broken parser")
    for n in sorted(gated):
        c, key = cards[n], f"CSD-{n:03d}"
        join = root / JOIN_DIR / f"CSD{n:03d}.join.json"
        if not join.exists():
            problems.append(f"{c['file']}: gated under CSD/5 and {JOIN_DIR}/CSD{n:03d}.join.json is missing — "
                            f"run `python3 packaging/check_csd5.py --write-tla`")
            continue
        j = json.loads(join.read_text())
        parts = j.get("parts") or []
        c["states"] = j.get("distinct_states") or j.get("sum_of_part_states")
        c["parts"] = len(parts)
        if not isinstance(c["states"], int):
            problems.append(f"{join.name}: no distinct_states and no sum_of_part_states")
        c["cases"], c["covered"] = total.get(key, 0), cov.get(key, 0)
    if problems:
        raise RosterError("\n".join(problems))


def read_numbers(csd: Path) -> list[dict]:
    path = csd / NUMBERS
    lines = path.read_text().splitlines()
    if not lines or lines[0].split("\t") != ["number", "status", "title", "source", "note"]:
        raise RosterError(f"{path}: header must be number/status/title/source/note")
    rows, seen, problems = [], set(), []
    for i, line in enumerate(lines[1:], 2):
        if not line.strip():
            continue
        cols = line.split("\t")
        if len(cols) != 5:
            problems.append(f"{NUMBERS}:{i}: {len(cols)} columns, expected 5")
            continue
        num, status, title, source, note = cols
        m = re.fullmatch(r"(\d{3})(?:-(\d{3}))?", num)
        if not m:
            problems.append(f"{NUMBERS}:{i}: number {num!r} is not NNN or NNN-NNN")
            continue
        lo, hi = int(m.group(1)), int(m.group(2) or m.group(1))
        if status not in STATUSES:
            problems.append(f"{NUMBERS}:{i}: status {status!r} is not one of {STATUSES}")
        if status == "test" and lo < 900:
            problems.append(f"{NUMBERS}:{i}: test numbers live at 900 and above")
        span = set(range(lo, hi + 1))
        if span & seen:
            problems.append(f"{NUMBERS}:{i}: {num} overlaps an earlier row")
        seen |= span
        rows.append({"lo": lo, "hi": hi, "num": num, "status": status, "title": title,
                     "source": source, "note": note})
    if problems:
        raise RosterError("\n".join(problems))
    return rows


def cross_check(cards: dict[int, dict], rows: list[dict]) -> None:
    problems = []
    for r in rows:
        for n in range(r["lo"], r["hi"] + 1):
            if n not in cards:
                continue
            if r["status"] == "reserved":
                problems.append(f"{cards[n]['file']}: CSD-{n:03d} is reserved in {NUMBERS} ({r['source']}) — "
                                f"if this IS that card, delete its row in the same commit; if not, pick a free number")
            else:
                problems.append(f"{cards[n]['file']}: CSD-{n:03d} is {r['status']} in {NUMBERS} — "
                                f"a retired number is never reused; pick a free number")
    if problems:
        raise RosterError("\n".join(problems))


def _ranges(nums: list[int]) -> str:
    out, start = [], None
    for i, n in enumerate(nums):
        if start is None:
            start = n
        if i + 1 == len(nums) or nums[i + 1] != n + 1:
            out.append(f"{start:03d}" if start == n else f"{start:03d}–{n:03d}")
            start = None
    return ", ".join(out) or "none"


ISSUES = "https://github.com/CIRISAI/CIRISClient/issues/"


def _link(source: str) -> str:
    """`#179` -> a link; a file in this directory -> a relative link; else as written."""
    return re.sub(r"(?<![\w/])#(\d+)\b", lambda m: f"[#{m.group(1)}]({ISSUES}{m.group(1)})", source)


def render(cards: dict[int, dict], rows: list[dict]) -> str:
    by_stage = {s: sum(1 for c in cards.values() if c["stage"] == s) for s in STAGES}
    reserved = [r for r in rows if r["status"] == "reserved"]
    retired = [r for r in rows if r["status"] == "retired"]
    test = [r for r in rows if r["status"] == "test"]
    taken = set(cards) | {n for r in rows for n in range(r["lo"], r["hi"] + 1)}
    top = max([n for n in taken if n < 900] or [0])
    unassigned = [n for n in range(1, top + 1) if n not in taken]

    L = [
        "# CSD roster",
        "",
        "<!-- GENERATED by packaging/gen_csd_roster.py from the cards in this directory and",
        "     numbers.tsv. Do not edit by hand: edit numbers.tsv or the card, then run",
        "     `python3 packaging/gen_csd_roster.py`. CI runs it with --check. -->",
        "",
        "Every card number: the cards in this directory, the numbers reserved for cards not",
        "written here yet, and the numbers retired into other cards. The standard every card",
        "follows is [`CSD.md`](../../CSD.md).",
        "",
        "**To reserve a number**, add a `reserved` row to [`numbers.tsv`](numbers.tsv) naming",
        "where the card is drafted or asked for. **To adopt a reserved card**, add its file and",
        "delete its row in the same commit; `--check` refuses a card on a number that is still",
        "reserved. **A retired number is never reused.**",
        "",
        f"**{len(cards)} cards** — " + " · ".join(f"{by_stage[s]} {s}" for s in STAGES if by_stage[s]) +
        f". **{sum(r['hi'] - r['lo'] + 1 for r in reserved)} reserved**, "
        f"**{sum(r['hi'] - r['lo'] + 1 for r in retired)} retired**.",
        "",
        "## Cards",
        "",
        "**Code gaps** counts the places a card and the code are known to disagree, each",
        "declared in the card's `csd:code_gaps` block and proven against the tree by",
        "`packaging/check_csd_code_gaps.py` (`--list` prints them). A card with gaps is",
        f"ahead of, or behind, its code: **{sum(1 for c in cards.values() if c['gaps'])} cards, "
        f"{sum(max(c['gaps'], 0) for c in cards.values())} gaps** today.",
        "",
        "**CSD/5** says whether the card is modelled: it carries `csd:inputs`, `csd:view` and",
        "`csd:acts`, `packaging/check_csd5.py` walks every state they allow, and a TLA+ module",
        "is generated in `formal/csd5/`. (`csd:model` is a different block: the binding to",
        "CIRISConstitution's model.) **States** is the model's distinct states, the number TLC",
        "must agree with; a card checked in independent parts shows their sum. The checker bounds it",
        "at 3,000,000, and also the states it stores, which can be fewer: a value only a drawn line",
        "reads is not stored (`FSD/CSD5.md` §7.4), and `check_csd5.py` prints both counts.",
        "**Cases** is one per member and outcome the card",
        "declares, and **Covered** is how many a test claims with a `csd-case:` marker. A card",
        "that is not modelled has no cases, whatever its Flow column says.",
        f"**{sum(1 for c in cards.values() if c['gated'])} of {len(cards)} cards are modelled**, with "
        f"**{sum(c['cases'] or 0 for c in cards.values())} cases, "
        f"{sum(c['covered'] or 0 for c in cards.values())} covered**.",
        "",
        "`draft` in the CSD/5 column is a whole-card draft: the card's screen is not built, so the gate",
        "cannot read it (the gate's tie to the code is the tags the Kotlin draws), and its three blocks",
        "sit under `yaml csd5-draft:` fences. `packaging/check_csd5_drafts.py` walks them against the",
        "same laws with no baseline. A draft is not modelled: it has no TLA+ module and no cases.",
        f"**{sum(1 for c in cards.values() if c['draft'])} cards are whole-card drafts**; "
        f"{sum(1 for c in cards.values() if not c['gated'] and not c['draft'])} are neither.",
        "",
        "| CSD | Card | Stage | CSD/5 | States | Cases | Covered | Code gaps | Flow |",
        "|---|---|---|---|---|---|---|---|---|",
    ]
    for n in sorted(cards):
        c = cards[n]
        title = c["title"].replace("|", "\\|")
        g = {0: "—", -1: "unreadable"}.get(c["gaps"], f"**{c['gaps']}**")
        if c["gated"]:
            states = f"{c['states']:,}" + (f" ({c['parts']} parts)" if c["parts"] else "")
            m = f"yes | {states} | {c['cases']} | {c['covered']}"
        elif c["draft"]:
            m = "draft | — | — | —"
        else:
            m = "— | — | — | —"
        L.append(f"| [CSD-{n:03d}]({c['file']}) | {title} | `{c['stage']}` | {m} | {g} | {c['flow']} |")
    L += ["", "## Reserved", "",
          "Numbers held for cards that are drafted elsewhere or asked for in an issue, and not in",
          "this directory yet.", "",
          "| CSD | Card | Reserved by | Note |", "|---|---|---|---|"]
    for r in reserved:
        L.append(f"| CSD-{r['num']} | {r['title']} | {_link(r['source'])} | {r['note']} |")
    L += ["", "## Retired", "", "| CSD | Was | Folded into | Note |", "|---|---|---|---|"]
    for r in retired:
        L.append(f"| CSD-{r['num']} | {r['title']} | {r['source']} | {r['note']} |")
    L += ["", "## Kept for tests", ""]
    for r in test:
        L.append(f"- CSD-{r['num'].replace('-', '–')}: {r['title']} — {r['note']}")
    L += ["", "## Unassigned", "",
          f"Below CSD-{top:03d}, these numbers are free: {_ranges(unassigned)}. Numbers above "
          f"CSD-{top:03d} are free too, up to the test range.", ""]
    return "\n".join(L)


def build(root: Path) -> str:
    v3 = _v3_stages(root)
    if v3 != STAGES:
        raise RosterError(f"stage list drifted from check_csd_v3.py: {v3} != {STAGES}")
    csd = root / CSD_DIR
    cards, rows = read_cards(csd), read_numbers(csd)
    read_models(root, cards)
    cross_check(cards, rows)
    return render(cards, rows)


def check(root: Path) -> int:
    try:
        want = build(root)
    except RosterError as e:
        print(f"[FAIL] CSD roster:\n{e}")
        return 1
    have_path = root / CSD_DIR / README
    have = have_path.read_text() if have_path.exists() else ""
    if have != want:
        print(f"[FAIL] {CSD_DIR / README} is stale — run `python3 packaging/gen_csd_roster.py`")
        return 1
    print(f"[OK] CSD roster current: every card listed, no reserved or retired number reused")
    return 0


def self_test() -> int:
    """Plant each defect in a temp copy; each must go red, and the clean copy green."""
    # Every card of the tree is modelled or a whole-card draft now, so each copy gets one card that is neither: the
    # plants below that need such a card go on it.
    UNGATED = "CSD-196-planted.md"

    def copy() -> Path:
        d = Path(tempfile.mkdtemp())
        (d / "packaging").mkdir()
        shutil.copy(ROOT / "packaging/check_csd_v3.py", d / "packaging/check_csd_v3.py")
        shutil.copytree(ROOT / CSD_DIR, d / CSD_DIR)
        card(d, UNGATED, "196", head="**Standard**: CSD/3 (`CSD.md`)\n\n")
        (d / JOIN_DIR).mkdir(parents=True)
        for j in (ROOT / JOIN_DIR).glob("*.join.json"):
            shutil.copy(j, d / JOIN_DIR / j.name)
        (d / CASES.parent).mkdir(parents=True)
        shutil.copy(ROOT / CASES, d / CASES)
        shutil.copy(ROOT / UNCOVERED, d / UNCOVERED)
        (d / CSD_DIR / README).write_text(build(d))
        return d

    def card(d: Path, name: str, num: str, stage: str = "envisioned", head: str = "") -> None:
        (d / CSD_DIR / name).write_text(
            f"# CSD-{num} — Planted\n\n{head}```yaml csd:stage\nstage: {stage}\nowner: test\n```\n")

    def edit(d: Path, name: str, f) -> None:
        path = d / CSD_DIR / name
        before = path.read_text()
        after = f(before)
        if after == before:
            raise RosterError(f"self-test: the plant on {name} changed nothing")
        path.write_text(after)

    GATED = next(c["file"] for c in read_cards(ROOT / CSD_DIR).values() if c["gated"])

    plants = {
        "a card on a reserved number": lambda d: card(d, "CSD-120-planted.md", "120"),
        "a card on a retired number": lambda d: card(d, "CSD-034-planted.md", "034"),
        "two files, one number": lambda d: card(d, "CSD-005-planted.md", "005"),
        "a heading that disagrees with its filename": lambda d: card(d, "CSD-197-planted.md", "198"),
        "a card with no stage": lambda d: (d / CSD_DIR / "CSD-197-planted.md").write_text("# CSD-197 — Planted\n"),
        "a stale README": lambda d: card(d, "CSD-197-planted.md", "197"),
        "an overlapping numbers row": lambda d: (d / CSD_DIR / NUMBERS).write_text(
            (d / CSD_DIR / NUMBERS).read_text() + "111\treserved\tdup\t#0\tdup\n"),
        "a modelled card whose header does not say CSD/5": lambda d: edit(d, GATED, lambda t: STANDARD_RE.sub(
            "**Standard**: CSD/3 (`CSD.md`) ", t, count=1)),
        "a header that says CSD/5 on a card with no model": lambda d: edit(d, UNGATED, lambda t: STANDARD_RE.sub(
            "**Standard**: CSD/3 (`CSD.md`), CSD/5 (`CSD5.md`) ", t, count=1)),
        "a card with two of the three CSD/5 blocks": lambda d: edit(d, GATED, lambda t: t.replace(
            "```yaml csd:acts", "```yaml csd:acts_", 1)),
        "a modelled card with no generated model": lambda d: next(
            (d / JOIN_DIR).glob(GATED[:3] + GATED[4:7] + ".join.json")).unlink(),
        "a case file with no cases": lambda d: (d / CASES).write_text('{"cases": []}'),
    }
    # WHOLE-CARD DRAFTS. Each of these must be refused BY NAME: any red would do above, and a stale README is red.
    fences = "".join(f"\n```yaml csd5-draft:{b}\n{{}}\n```\n" for b in CSD5_BLOCKS)
    says_draft = lambda t: STANDARD_RE.sub(f"**Standard**: CSD/3 (`CSD.md`); a {DRAFT_WORDS} ", t, count=1)  # noqa: E731
    named = {
        "a whole-card draft whose header does not say so": (
            lambda d: edit(d, UNGATED, lambda t: t + fences), f"does not say `{DRAFT_WORDS}`"),
        "a header that says draft on a card with no draft": (
            lambda d: edit(d, UNGATED, says_draft), "and it does not carry csd5-draft:"),
        "a card with two of the three draft fences": (
            lambda d: edit(d, UNGATED, lambda t: says_draft(t) + fences.replace("csd5-draft:acts", "csd5-draft")),
            "a whole-card draft has the three"),
        "a card that is gated and a whole-card draft": (
            lambda d: edit(d, GATED, lambda t: t + fences), "one or the other"),
    }
    ok = True
    d = copy()
    if check(d) != 0:
        print("[self-test FAIL] the clean copy did not pass")
        ok = False
    for what, plant in plants.items():
        d = copy()
        plant(d)
        rc = check(d)
        print(f"[self-test] {what}: {'red, as it must be' if rc else 'GREEN — the check missed it'}")
        ok &= rc != 0
    for what, (plant, needle) in named.items():
        d = copy()
        plant(d)
        try:
            build(d)
            said = ""
        except RosterError as e:
            said = str(e)
        print(f"[self-test] {what}: {'refused by name' if needle in said else 'NOT refused by name: ' + said[:200]}")
        ok &= needle in said
    # And the clean form: a card with the three fences and the header builds, and its row says `draft`.
    d = copy()
    edit(d, UNGATED, lambda t: says_draft(t) + fences)
    try:
        row = next((l for l in build(d).splitlines() if f"]({UNGATED})" in l), "")
    except RosterError as e:
        row = f"refused: {e}"
    good = "| draft | — | — | — |" in row
    print(f"[self-test] a whole-card draft that says so is listed as `draft`: {'yes' if good else 'NO: ' + row[:200]}")
    ok &= good
    print("[OK] self-test: every planted defect went red" if ok else "[FAIL] self-test")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    if a.check:
        return check(ROOT)
    try:
        text = build(ROOT)
    except RosterError as e:
        print(f"[FAIL] CSD roster:\n{e}")
        return 1
    (ROOT / CSD_DIR / README).write_text(text)
    print(f"wrote {CSD_DIR / README}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
