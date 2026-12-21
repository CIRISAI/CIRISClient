#!/usr/bin/env python3
"""Walk every WHOLE-CARD CSD/5 draft: a card whose three blocks are written under
`yaml csd5-draft:inputs`, `yaml csd5-draft:view` and `yaml csd5-draft:acts` fences
(and, for a large one, `yaml csd5-draft:parts`).

    python3 packaging/check_csd5_drafts.py                      every such card
    python3 packaging/check_csd5_drafts.py FSD/CSD/CSD-121-*.md  the cards named
    python3 packaging/check_csd5_drafts.py --self-test           plant the breaks and see each one caught

WHY. `check_csd5.py` gates a card through the tags its Kotlin draws, and refuses
a card that names no Kotlin file: the tags are CSD/5's only tie to the code. A
card whose screen is not built therefore cannot be gated, and `CSD5_GUIDE.md`
("the draft fence") lets a whole card be a draft, which the gate does not read.
Unread, a draft is prose: nothing says its writes are confirmed as CC's table
rules, that every write draws its three outcomes, or that no state is a dead end.

This walks the draft with the gate's own Model and Explorer, imported and never
re-implemented: the three fences are promoted to the gated names in a temporary
copy and `check_csd5.check_card` runs on it. Every law holds as it does for a
gated card that no baseline excuses:

  * the registry's laws and the `row:` / `confirm:` comparison with CC's table;
  * every write issued with its applied, refused and unknown branches (L3);
  * no disabled Action without a `reason:` (L5), no dead end without `terminal:`;
  * the outcome rules of CSD5.md section 5.1 (`keyed_on`, the bare 404, the carried bool);
  * a read names `via:`, or `via: none` with the `gap:` that says the client
    should make the call.

WHAT IT DOES NOT CHECK, and says so on every card: the Kotlin tie (there is no
Kotlin, or the card says why it cannot be gated yet), the TLA+ module (none is
written for a draft) and the cases (`cases.json` holds gated cards only). A
write may leave `via:` out, because `via:` names a call the client makes and a
screen that is not built makes none; the count is printed, never hidden.

A draft is not an adoption. The roster counts a card as CSD/5 when it is gated;
a walked draft is listed as a draft.

Stdlib and PyYAML through `check_csd5`. Exit 0 when every draft walks clean.
"""
from __future__ import annotations

import argparse
import re
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import check_csd5 as c  # noqa: E402

#: The fences of a whole-card draft. A plain `yaml csd5-draft` fence (no suffix) is the partial draft of a gated
#: card (CSD5_GUIDE, "A block that cannot pass yet") and is not read here.
PART_NAMES = ("inputs", "view", "acts", "parts")
FENCE = re.compile(r"^```yaml csd5-draft:(" + "|".join(PART_NAMES) + r")[ \t]*$", re.M)
ANY_SUFFIX = re.compile(r"^```yaml csd5-draft:([a-z_]+)[ \t]*$", re.M)
GATED = re.compile(r"^```yaml csd:(inputs|view|acts|parts)\b", re.M)


def is_whole_draft(path: Path) -> bool:
    return bool(FENCE.search(path.read_text(encoding="utf-8")))


def draft_cards() -> list[Path]:
    return [p for p in sorted(c.CARDS.glob("CSD-*.md")) if is_whole_draft(p)]


def walk(card: Path, reg: dict) -> tuple[list[str], str, dict]:
    """(problems, the one-line shape, facts) for one whole-card draft."""
    text = card.read_text(encoding="utf-8")
    cid = card.name[:7]
    names = FENCE.findall(text)
    odd = sorted(set(ANY_SUFFIX.findall(text)) - set(PART_NAMES))
    if odd:
        return [f"{cid}: `yaml csd5-draft:{odd[0]}` is not a draft fence; the names are {', '.join(PART_NAMES)}"], "", {}
    missing = [n for n in ("inputs", "view", "acts") if n not in names]
    if missing:
        return [f"{cid}: a whole-card draft carries `yaml csd5-draft:inputs`, `:view` and `:acts`; "
                f"`:{missing[0]}` is missing"], "", {}
    twice = sorted({n for n in names if names.count(n) > 1})
    if twice:
        return [f"{cid}: more than one `yaml csd5-draft:{twice[0]}` fence; a card has one of each"], "", {}
    if GATED.search(text):
        return [f"{cid}: carries a gated CSD/5 block and a whole-card draft; a card is one or the other "
                "(a gated card drafts a part of itself under a plain `yaml csd5-draft` fence)"], "", {}
    promoted = FENCE.sub(lambda m: f"```yaml csd:{m.group(1)}", text)
    with tempfile.TemporaryDirectory() as td:
        tmp = Path(td) / card.name
        tmp.write_text(promoted, encoding="utf-8")
        try:
            probs, m, ex, n = c.check_card(tmp, reg)
        except Exception as e:                    # a half-written draft is that draft's problem, never a crash
            msg = str(e) if isinstance(e, c.CardError) else f"{card.name}: the draft is malformed ({type(e).__name__}: {e})"
            return [msg], "", {}
        probs = list(probs) + c.unmounted_outcome_problems(tmp, strict=True)
    for name, why in sorted((getattr(m, "outcome_missing", {}) or {}).items()):
        probs.append(f"L3 {m.card}: write `{name}` {why}")
    if m.debts():
        probs.append(f"L5 {m.card}: disabled Actions that draw no reason: {', '.join(m.debts())}")
    reads_bare = sorted(v.split(" ", 1)[1] for v in m.via_missing if v.startswith("read "))
    writes_bare = sorted(v.split(" ", 1)[1] for v in m.via_missing if v.startswith("write "))
    if reads_bare:
        probs.append(f"L1 {m.card}: read(s) with no `via:`: {', '.join(reads_bare)}. A read names its route, `via: local`, "
                     "or `via: none` with the `gap:` (a csd:code_gaps id) that says the client should make the call")
    dead = ex.dead_count if (ex is not None and m.parts_decl is None and hasattr(ex, "dead_count")) else 0
    if dead:
        example = ""
        if ex.dead_example is not None:
            example = ", ".join(f"{k}={ex.dead_example[ex.ix[k]]}" for k in m.slots
                                if m.kind[k] in ("context", "local", "write")
                                and ex.dead_example[ex.ix[k]] not in ("idle", "-"))[:300]
        probs.append(f"L14 {m.card}: {dead} dead end(s), e.g. {example or '(the first state)'}; give the state a way out, "
                     "or declare `terminal:` with `terminal_why:` where the end is meant")
    if m.parts_decl is None and n > c.PART_BUDGET:
        probs.append(f"{m.card}: {n:,} states, over the {c.PART_BUDGET:,} one part may have; declare `csd5-draft:parts` "
                     "or narrow the inputs")
    stored = sum(r[2].stored for r in m.parts_run) if m.parts_run else getattr(ex, "stored", n)
    shape = (f"{m.card} draft ({m.surface}): {n:,} states" + (f" ({stored:,} stored)" if stored != n else "")
             + f", {len(m.instances)} instances, {len(m.all_tags())} tags"
             + (f", {len(writes_bare)} write(s) with no client route ({', '.join(writes_bare)})" if writes_bare else ""))
    return probs, shape, {"states": n, "writes_without_via": writes_bare, "kotlin": list(m.kotlin)}


def run(paths: list[Path]) -> int:
    reg = c.load_registry()
    problems: list[str] = []
    for path in paths:
        if not is_whole_draft(path):
            # Asked for by name: saying nothing would read as a pass.
            problems.append(f"{path.name}: no `yaml csd5-draft:inputs` fence; this card is not a whole-card draft, so nothing was walked")
            continue
        probs, shape, _ = walk(path, reg)
        print(f"[{'OK' if not probs else 'FAIL'}] {shape or path.name[:7]}")
        problems += probs
    for p in problems:
        print("FAIL", p)
    print(f"csd5 drafts: {'FAIL' if problems else 'ok'} ({len(paths)} draft card(s) walked; "
          "not checked here: the Kotlin tie, the TLA+ module, the cases)")
    return 1 if problems else 0


# ─── self-test ───────────────────────────────────────────────────────────────

_GOOD = """# CSD-000 a planted draft

```yaml csd:surface
surface: zz-planted
screen: ZzPlanted
```

```yaml csd:code_gaps
- id: roster-not-read
  card: "the screen reads the standing roster"
  code: "no screen is built, so nothing reads it"
  where: client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens
  open_while: "there is no screen"
```

```yaml csd5-draft:inputs
local:
  said: {type: enum, values: [none, declined, failed]}
reads:
  roster:
    of: []
    carries:
      rows: {type: bool, facet: data}
    via: none
    gap: roster-not-read
writes:
  nudge: {sends: [], row: null, confirm: false}
```

```yaml csd5-draft:view
kotlin: []
instances:
  - {id: page, primitive: CardShell}
  - id: list
    primitive: StateBlock
    of: roster
    states:
      idle:      "roster = idle"
      loading:   "roster = pending"
      error:     "roster = failed"
      empty:     "roster = ok and not roster.rows"
      populated: "roster = ok and roster.rows"
```

```yaml csd5-draft:acts
acts:
  - {id: entry, effect: [{ask: roster}]}
  - {id: retry, present: "roster = failed", effect: [{ask: roster}]}
  - id: nudge
    present: "roster = ok"
    effect:
      - issue: nudge
        on_ok: [{set: {said: none}}, {ask: roster}]
        on_refused: [{set: {said: declined}}]
        on_fail: [{set: {said: failed}}, {ask: roster}]
```
"""


def self_test() -> int:
    """Each rule shown red on a planted break of a draft that walks clean. A check whose red path never ran is half
    a check (AGENTS.md, Testing Guidelines)."""
    reg = c.load_registry()
    ok = True

    def says(what: str, text: str, needle: str | None) -> None:
        nonlocal ok
        with tempfile.TemporaryDirectory() as td:
            p = Path(td) / "CSD-000-planted.md"
            p.write_text(text, encoding="utf-8")
            probs, _, _ = walk(p, reg)
        hit = (not probs) if needle is None else any(needle in x for x in probs)
        ok &= hit
        print(f"  [{'ok' if hit else 'MISSED'}] {what}" + ("" if hit else f"   got: {[x[:160] for x in probs][:3]}"))

    says("the planted draft walks clean", _GOOD, None)
    says("a missing `:acts` fence is named",
         _GOOD.replace("```yaml csd5-draft:acts", "```yaml csd5-draft"), "`:acts` is missing")
    says("a fence of an unknown name is named",
         _GOOD.replace("```yaml csd5-draft:acts", "```yaml csd5-draft:act"), "is not a draft fence")
    says("a card that is both gated and a draft is refused",
         _GOOD + "\n```yaml csd:inputs\ncontext: []\n```\n", "one or the other")
    says("a write issued without `on_fail` breaks L3",
         _GOOD.replace("        on_fail: [{set: {said: failed}}, {ask: roster}]\n", ""), "without on_fail")
    says("an `on_fail` that does not ask a read again breaks L3",
         _GOOD.replace("on_fail: [{set: {said: failed}}, {ask: roster}]", "on_fail: [{set: {said: failed}}]"), "does not `ask:`")
    says("a write nothing issues breaks L3",
         _GOOD.replace("  nudge: {sends: [], row: null, confirm: false}",
                       "  nudge: {sends: [], row: null, confirm: false}\n  shove: {sends: [], row: null, confirm: false}"),
         "no act issues it")
    says("a confirm on a write that signs no row breaks L6",
         _GOOD.replace("nudge: {sends: [], row: null, confirm: false}", "nudge: {sends: [], row: null, confirm: true}"), "L6")
    says("a read with no `via:` is refused",
         _GOOD.replace("    via: none\n    gap: roster-not-read\n", ""), "read(s) with no `via:`")
    says("a `via: none` whose gap is not in csd:code_gaps is refused",
         _GOOD.replace("gap: roster-not-read", "gap: no-such-gap"), "not in this card's csd:code_gaps")
    says("a disabled Action with `reason: null` breaks L5",
         _GOOD.replace('  - {id: retry, present: "roster = failed", effect: [{ask: roster}]}',
                       '  - {id: retry, present: "roster = failed", enabled: "said = none", reason: null, effect: [{ask: roster}]}'),
         "L5")
    says("an enum with a `refused` value and no `keyed_on` breaks the outcome rule",
         _GOOD.replace("values: [none, declined, failed]", "values: [none, refused, failed]")
              .replace("{set: {said: declined}}", "{set: {said: refused}}"), "keyed_on")
    print("csd5 drafts self-test:", "ok" if ok else "FAIL")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("cards", nargs="*", help="card files; default every card that carries a whole-card draft")
    ap.add_argument("--self-test", action="store_true", help="plant the breaks and see each one caught")
    ap.add_argument("--list", action="store_true", help="print the whole-card drafts and exit")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    paths = [Path(p) for p in args.cards] or draft_cards()
    if args.list:
        for p in paths:
            print(p.name)
        return 0
    if not paths:
        print("csd5 drafts: ok (0 draft card(s); no card carries a `yaml csd5-draft:inputs` fence)")
        return 0
    return run(paths)


if __name__ == "__main__":
    sys.exit(main())
