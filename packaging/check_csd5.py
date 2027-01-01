#!/usr/bin/env python3
"""CSD/5: a card's screen as a function of its inputs, checked by exploring it.

    python3 packaging/check_csd5.py                    # gate: registry, every CSD/5 card, Kotlin tags, baseline, TLA+
    python3 packaging/check_csd5.py FSD/CSD/CSD-070-commons.md   # one card, with its state count
    python3 packaging/check_csd5.py --tags CSD-070     # old tag -> derived tag, for that card
    python3 packaging/check_csd5.py --unclaimed CSD-070  # the tags in its Kotlin files no card accounts for, file:line
    python3 packaging/check_csd5.py --parts CSD-065    # the independent parts of a card, and the `csd:parts` block to declare
    python3 packaging/check_csd5.py --where CSD-005    # where a card's states go: what each group of inputs multiplies them by
    python3 packaging/check_csd5.py --write-tla        # regenerate formal/csd5/<card>.tla and .cfg
    python3 packaging/check_csd5.py --write-baseline   # re-record packaging/csd5/baseline.json (refuses if a card is in error)
    python3 packaging/check_csd5.py --self-test        # plant one defect per law; prove each goes red
    python3 packaging/check_csd5.py --tlc tla2tools.jar              # also run TLC on each committed module
    python3 packaging/check_csd5.py --self-test --tlc tla2tools.jar  # and prove TLC goes red on planted twins
    python3 packaging/check_csd5.py --vendor <sha>     # re-pin the registry from a pushed CIRISConstitution commit

WHAT IT IS. CSD/3 says what a card shows and CSD/4 says what the node holds at one
instant. CSD/5 (FSD/CSD5.md) adds the part between: which primitives are drawn, in
which state, with which controls enabled, as a function of three declared inputs
(context, local values, read outcomes) and nothing else. A card writes that down in
three typed blocks, `csd:inputs`, `csd:view` and `csd:acts`. This tool derives every
tag from them, walks every state the card can reach, and checks the thirteen laws of
packaging/csd5/ui_primitives.json that hold in a state in each one. The registry's L15 is an order
on the drawn screen: this tool holds that a declared order can be run (`before:`), and a runner
holds the order itself.

WHAT IT IS NOT. It reads the card, not the Kotlin. The only tie to the code is the
tags: every tag literal in the files a card names must be accounted for by the
model, and every old tag the model names must exist there. A screen whose Kotlin
disagrees with its card in some other way passes this check. The five-platform
flows are what catch that, and they drive the same tags.

The model is explicit-state and small on purpose: a text value is blank or filled,
a collection is one element, a write is answered or it fails (one declared `in_flight` is pending first). FSD/CSD5.md section 6
lists what that leaves out.
"""

from __future__ import annotations

import argparse
import bisect
import copy
import itertools
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
from collections import deque
from pathlib import Path
from typing import NamedTuple

try:
    import yaml
except ImportError:  # pragma: no cover
    sys.exit("check_csd5 needs PyYAML")

ROOT = Path(__file__).resolve().parents[1]
REGISTRY = ROOT / "packaging/csd5/ui_primitives.json"
BASELINE = ROOT / "packaging/csd5/baseline.json"
CARDS = ROOT / "FSD/CSD"
FORMAL = ROOT / "formal/csd5"
KOTLIN_ROOTS = [ROOT / "client/shared/src", ROOT / "client/desktopApp/src", ROOT / "client/androidApp/src"]
EN_JSON = ROOT / "client/shared/src/desktopMain/resources/localization/en.json"

BLOCK = re.compile(r"```yaml csd:([a-z_]+)\n(.*?)```", re.S)
IDENT = re.compile(r"^[a-z][a-z0-9]*(?:_[a-z0-9]+)*$")
WORD = re.compile(r"^[a-z]+$")
#: A tag literal handed to one of the functions that register a tag.
TAG_CALL = re.compile(
    r"(?:testable|testableResting|testableClickable|testableWithHandler|testableCombinedClickable|testTag|rememberTextInputDriver)\(\s*\"([A-Za-z0-9_$.{}]+)\"")
TAG_ARG = re.compile(r"\btag\s*=\s*\"([A-Za-z0-9_$.{}]+)\"")
TAG_PREFIX_ARG = re.compile(r"\btagPrefix\s*=\s*\"([a-z0-9_]+)\"")
OUTCOMES = ("idle", "pending", "failed", "ok")
LAWS = tuple(f"L{i}" for i in range(1, 14))
#: Laws the registry lists that no exploration of a card holds (registry draft 8): L15, a declared order, is held by a
#: runner on the drawn screen. This tool holds only that the declaration is well formed (`Model._order`, L15).
RUNNER_LAWS = ("L15",)
#: The seven values of `cohort_scope` (CC 2.1), which a row's scope is one of (registry draft 8). The registry's
#: `context.circle` is five of them: a circle is a place of the shell, and the `federation` circle is where the three
#: scopes of the Commons are read (CC 5.2). Each of the three is a scope of its own.
SCOPES = ("self", "family", "community", "affiliations", "species", "biosphere", "federation")
COMMONS = ("species", "biosphere", "federation")
#: Every effect this tool explores. The registry's `model.effects` must name exactly these (`check_registry`).
EFFECTS = ("set", "toggle", "ask", "reask", "call", "drop", "open", "issue", "leave")
#: Breaks of the registry's `model.breaks` switched on, to plant a defect (as CC `formal/screen` switches its `MUT`):
#: the self-test turns each on and must see it caught. Empty in every other run.
#:   reread_as_loading      draw `loading` while a read that holds an answer or a failure is asked again
#:   stale_unmarked         draw a held answer whose last re-read got no answer without `freshness`
#:   freshness_kept         keep `freshness` drawn once a re-read is answered
#:   refusal_remedy_crossed take the entry of one listed reason id for a refusal that carries another id or none
#:   pill_folds_commons     draw the pill of `federation` on a row placed at `species` or `biosphere`
BREAKS: set[str] = set()
#: The breaks of registry draft 8 this tool refuses by name; the registry must still list each (`check_registry`).
BREAKS_REFUSED = frozenset({"commons_one_scope", "addressed_as_self", "pill_folds_commons", "reread_as_loading",
                            "stale_unmarked", "freshness_kept", "refusal_remedy_crossed"})
#: A reason id a write lists under `refusals:` (registry draft 8), and the entry every other refusal takes.
REASON_ID = re.compile(r"^[a-z][a-z0-9_]*(?:\.[a-z0-9_]+)*$")
OTHER = "other"
#: What a write in flight can be, from the registry's `write_outcomes`; `idle` is none in flight.
WRITE_OUTCOMES = ("pending", "failed", "done")
#: Primitives that show something and are not a control, so a `btn_` tag is not theirs. (A sheet, a code, a step flow
#: and a choice each hold buttons of their own, so they are left out.)
NOT_BUTTONS = frozenset({"FieldRow", "ItemRow", "Chip", "Metric", "StateBlock", "CardShell", "ScopePill", "Document",
                         "Transcript", "ReceiptSheet", "Media", "LineageChain", "GraphView", "PolicyLens"})
#: What a Stop may leave (L13): no row, rows that remain, or rows a named withdraw takes back.
STOP_LEAVES = ("nothing", "remain")
#: The families a write's `row:` may name. This is the pin CSD/3 reads, not a copy of it.
NAMESPACES = ROOT / "client/ceg/namespace_registry.json"
#: CC's transition table, pinned by check_csd_model.py --vendor. A write's `confirm:` is held to its cell (L6).
TRANSITIONS = ROOT / "packaging/model/transitions.json"
#: The registry is CC's `manifests/ui_primitives.json`, pinned here by commit and sha256.
REGISTRY_PIN = ROOT / "packaging/csd5/PIN.tsv"
REGISTRY_REPO = "CIRISAI/CIRISConstitution"
REGISTRY_PATH = "manifests/ui_primitives.json"
#: The most states one card or part may have, twice over: the states the explorer STORES (a display-only facet is not
#: stored, FSD/CSD5.md §7.4) and the whole count, which TLC stores and must agree with. The second is TLC's bound.
MAX_STATES = 3_000_000


class CardError(Exception):
    """The card or the registry is malformed: nothing can be explored."""


#: The branches an effect that reaches the node may carry: the node did it, the
#: node answered and declined, or no answer arrived. A card that declares no
#: `on_refused` says a refusal leaves the screen as an answer does not: that
#: branch is then not explored, and it is the card's claim that it cannot differ.
BRANCHES = ("on_ok", "on_refused", "on_fail")
#: keys of an effect that are not what it does (`_ok_kinds`: the per-kind branches of an `on_ok` mapping)
NOT_THE_THING = BRANCHES + ("_ok_kinds", "_refused_kinds")
#: Everything a write may declare. `row.scope` is the scope the row is placed at; `entered_at`
#: the scope of the surface it is entered on; `stage` the stage of a family that has them.
WRITE_KEYS = frozenset({"answers", "sends", "adds", "previewed_by", "row", "confirm", "entered_at", "stage",
                        "in_flight", "stop", "observed_by", "via", "confirmed_at", "way_back", "reach",
                        "delay_harms", "refusals"})
#: Where a stop's control is drawn (registry draft 7, `model.writes`): `landing`, on a surface the person reaches without
#: choosing to go to it (the opening surface, or anything that persists across surfaces: a bar, a widget, a notification
#: action, a lock-screen control); `navigated`, otherwise. A write is a stop exactly when it declares `reach:`.
REACHES = ("landing", "navigated")


def stop_confirm(reach: str, delay_harms: bool, undoable: bool) -> tuple[bool, str]:
    """What L6 asks of a stop (registry draft 7): (confirmed?, the break a card that does otherwise commits).

    A stop that declares `delay_harms: true` takes one step wherever it is drawn. Otherwise a stop that can be undone is
    confirmed when it is `landing` and takes one step when it is `navigated`, and a stop that cannot be undone is
    confirmed. The table's cell does not change for a stop; this reads the cell (`undoable`) and the placement."""
    if delay_harms:
        return False, "harmful_delay_stop_confirmed: a stop whose delay can harm a person takes one step wherever it is drawn"
    if not undoable:
        return True, ("rowless_irreversible_unconfirmed: a stop that cannot be undone and does not declare "
                      "`delay_harms` is confirmed")
    if reach == "landing":
        return True, ("landing_stop_unconfirmed: a stop that can be undone, drawn on a surface the person reaches "
                      "without choosing to go to it (`reach: landing`), is confirmed")
    return False, ("navigated_stop_confirmed: a stop that can be undone, reached by navigating (`reach: navigated`), "
                   "takes one step")
#: A write's `confirm:` is a bool (a sheet confirms, or nothing does) or one of these: confirmed by a STEP the person
#: takes (the Action that issues it is the signing act) or by an answer HELD from an earlier step and signed later.
CONFIRM_MODES = ("step", "held")
#: The scope of the item of the ItemRow a write is drawn on (registry draft 6, L6): `entered_at: item`, and `row.scope`
#: may be `item` too. A checker reads `item` as equal to `item` alone.
ITEM = "item"
#: Where a row addressed to one recipient is read for widening (registry draft 8): at that recipient, which is
#: neither `self` nor the scope of any surface an `entered_at` can name.
ADDRESSED = "one recipient (addressed)"
UNANSWERED = ("unanswered", "none", "unset", "blank")
HTTP_VERBS = ("GET", "POST", "PUT", "PATCH", "DELETE")
_ROUTE_KEYS: set[str] | None = None


def route_keys() -> set[str]:
    """`VERB /v1/route/{}` for every route the client calls: the map packaging/check_csd_routes.py builds, not a second one."""
    global _ROUTE_KEYS
    if _ROUTE_KEYS is None:
        sys.path.insert(0, str(Path(__file__).resolve().parent))
        import check_csd_routes as routes
        built = routes.build(routes.REPO)
        fatal = [e for e in built["errors"] if e.startswith("parsed ZERO API") or e.startswith("parsed ZERO arms")]
        if fatal or not built["routes"]:
            raise CardError("via: the route map could not be built from the client: " + "; ".join(built["errors"][:3]))
        _ROUTE_KEYS = set(built["routes"])
    return _ROUTE_KEYS


VIA_PATH = re.compile(r"/v1(?:/(?:[A-Za-z0-9_.-]+|\{[a-z_][a-z0-9_]*\}))+")


def via_problem(card: str, what: str, via) -> str | None:
    """`via: {verb, path}` names the server's route a read or a write calls; `via: local` says it is no route (a
    keystore or a setting read on this device). The path is the server's template, written as `/v1/a/{name}/b`:
    no trailing slash, no query, no `$name`. Both must be there, and the pair must be one the client's route map
    has (any `{name}` matches)."""
    if via == "local":
        return None
    if not isinstance(via, dict) or set(via) != {"verb", "path"}:
        return f"L1 {card}: {what} `via:` is `{{verb, path}}` (or `local`) and nothing else"
    verb, path = str(via["verb"]).upper(), str(via["path"])
    if verb not in HTTP_VERBS:
        return f"L1 {card}: {what} `via.verb` is `{via['verb']}`; it is one of {', '.join(HTTP_VERBS)}"
    if not VIA_PATH.fullmatch(path):
        return (f"L1 {card}: {what} `via.path` is `{path}`; write the route template `/v1/a/{{name}}/b`, with no "
                "trailing slash, no query and no `$name`")
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import check_csd_routes as routes
    if f"{verb} {routes.norm(path)}" not in route_keys():
        return (f"L1 {card}: {what} `via` is {verb} {path}, which no call in the client's route map "
                "(packaging/check_csd_routes.py) makes")
    return None


def via_export(via) -> dict | str:
    """The `via` as the join export carries it: the route template normalised as the route map writes it."""
    if via == "local":
        return "local"
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    import check_csd_routes as routes
    return {"verb": str(via["verb"]).upper(), "path": routes.norm(str(via["path"]))}


def _has_leave(effs) -> bool:
    for e in effs or []:
        if isinstance(e, dict):
            if "leave" in e or any(_has_leave(lst) for lst in _effect_lists(e)):
                return True
    return False


def _kind(e: dict) -> str:
    """The one thing an effect does: its only key that is not a branch."""
    return next(k for k in e if k not in NOT_THE_THING)


def pill(scope: str) -> str:
    """What a ScopePill draws for a row placed at `scope` (L6, registry draft 8): the scope's own name, one of the
    seven values of `cohort_scope`. The three scopes of the Commons have one audience (CC 5.2) and are three scopes
    still, so a row at `species` is never drawn under the pill of `federation`. A card does not say which scope a pill
    draws (a read serves it), so no exploration holds this: a runner reads the drawn pill against this function."""
    if scope not in SCOPES:
        raise CardError(f"L6: `{scope}` is no scope a ScopePill names; a scope is one of {', '.join(SCOPES)}")
    if "pill_folds_commons" in BREAKS and scope in COMMONS:
        return "federation"
    return scope


def refusal_entry(listed, reason) -> str:
    """The entry of `on_refused` a refusal takes (L3, registry draft 8): the entry of the reason id it carries where
    the write lists that id, and `other` for every other refusal, one that carries no id included. A write that lists
    none has one entry."""
    if not listed:
        return "refused"
    if "refusal_remedy_crossed" in BREAKS:
        return listed[0]
    return reason if reason in listed else OTHER


def _effect_lists(e: dict):
    """The effect lists an effect carries under its branches. An `on_ok` or `on_refused` still written as a mapping
    (before `Model._kinds_of_ok` flattens it) gives one list per entry."""
    for b in BRANCHES:
        v = e.get(b)
        if isinstance(v, dict):
            yield from (x for x in v.values() if isinstance(x, list))
        elif isinstance(v, list):
            yield v


def reasked_reads(blocks: dict) -> set[str]:
    """Every read some effect of the card asks again (`reask:`), read from the raw blocks before a Model exists: such
    a read keeps two more facts in the state (registry draft 8, `model.state`)."""
    out: set[str] = set()

    def walk(effs):
        for e in effs or []:
            if not isinstance(e, dict):
                continue
            if isinstance(e.get("reask"), str):
                out.add(e["reask"])
            for lst in _effect_lists(e):
                walk(lst)
    for group, key in (("view", "instances"), ("acts", "acts")):
        for inst in (blocks.get(group) or {}).get(key) or []:
            if isinstance(inst, dict):
                for k in ("effect", "on_change", "confirm", "cancel"):
                    if isinstance(inst.get(k), list):
                        walk(inst[k])
    return out


# ─── guards ──────────────────────────────────────────────────────────────────
# A guard is a boolean over declared names:  a = v   a != v   a in [v, w]   a
# joined by `and`, `or`, `not` and parentheses. It is parsed here into a tree and
# never handed to an interpreter as written.

TOKEN = re.compile(r"\s*(!=|=|\(|\)|\[|\]|,|[A-Za-z_][A-Za-z0-9_.]*)")


def _tokens(src: str) -> list[str]:
    out, pos = [], 0
    src = src.strip()
    while pos < len(src):
        m = TOKEN.match(src, pos)
        if not m:
            raise CardError(f"guard `{src}`: cannot read at `{src[pos:pos + 12]}`")
        out.append(m.group(1))
        pos = m.end()
    return out


def parse_guard(src) -> tuple:
    if src is True or src is None:
        return ("const", True)
    if src is False:
        return ("const", False)
    if not isinstance(src, str):
        raise CardError(f"guard must be text, got {src!r}")
    toks = _tokens(src)
    pos = 0

    def peek():
        return toks[pos] if pos < len(toks) else None

    def take(want=None):
        nonlocal pos
        t = peek()
        if t is None or (want is not None and t != want):
            raise CardError(f"guard `{src}`: expected `{want or 'a term'}`, found `{t}`")
        pos += 1
        return t

    def p_or():
        left = p_and()
        while peek() == "or":
            take()
            left = ("or", left, p_and())
        return left

    def p_and():
        left = p_not()
        while peek() == "and":
            take()
            left = ("and", left, p_not())
        return left

    def p_not():
        if peek() == "not":
            take()
            return ("not", p_not())
        return p_atom()

    def p_atom():
        t = take()
        if t == "(":
            inner = p_or()
            take(")")
            return inner
        if t in ("true", "false"):
            return ("const", t == "true")
        if t in ("and", "or", "in", ")", "[", "]", ",", "=", "!="):
            raise CardError(f"guard `{src}`: `{t}` where a name was expected")
        if peek() == "=":
            take()
            return ("eq", t, take())
        if peek() == "!=":
            take()
            return ("ne", t, take())
        if peek() == "in":
            take()
            take("[")
            vals = [take()]
            while peek() == ",":
                take()
                vals.append(take())
            take("]")
            return ("in", t, vals)
        return ("name", t)

    tree = p_or()
    if pos != len(toks):
        raise CardError(f"guard `{src}`: unexpected `{toks[pos]}`")
    return tree


def guard_names(tree) -> set[str]:
    kind = tree[0]
    if kind == "const":
        return set()
    if kind in ("and", "or"):
        return guard_names(tree[1]) | guard_names(tree[2])
    if kind == "not":
        return guard_names(tree[1])
    return {tree[1]}


# ─── the registry ────────────────────────────────────────────────────────────

def load_registry(path: Path = REGISTRY) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def check_registry_pin(path: Path = REGISTRY, pin: Path = REGISTRY_PIN) -> list[str]:
    """The registry is CC's file at a pinned commit, byte for byte. A local edit is drift."""
    if not pin.exists():
        return [f"registry: {pin.name} is missing; the registry is CC's and must be pinned"]
    rows = [l.split("\t") for l in pin.read_text(encoding="utf-8").splitlines() if l and not l.startswith("#")]
    files = [r for r in rows if r[0] == "file" and len(r) >= 4 and r[1] == path.name]
    if len(files) != 1:
        return [f"registry: {pin.name} pins no `{path.name}`"]
    want = files[0][2]
    got = hashlib.sha256(path.read_bytes()).hexdigest()
    if got != want:
        return [f"registry: {path.name} is not the pinned copy of CC's {files[0][3]} "
                f"(sha256 {got[:12]}, pinned {want[:12]}); re-vendor it, never edit it here"]
    return []


def vendor(commit: str, path: Path = REGISTRY, pin: Path = REGISTRY_PIN) -> int:
    """Re-pin the registry from a pushed CIRISConstitution commit, as check_csd_model.py --vendor
    re-pins the model. Then run the gate and fix every card it names in the same commit."""
    import urllib.request
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        print("[FAIL] --vendor takes a full 40-hex commit of a PUSHED CIRISConstitution branch")
        return 1
    with urllib.request.urlopen(
            f"https://raw.githubusercontent.com/{REGISTRY_REPO}/{commit}/{REGISTRY_PATH}", timeout=60) as r:
        body = r.read()
    try:
        draft = json.loads(body)["_meta"]["draft"]
    except (ValueError, KeyError, TypeError):
        print(f"[FAIL] {REGISTRY_PATH} at {commit[:9]} is not a registry: no `_meta.draft`")
        return 1
    path.write_bytes(body)
    pin.write_text(
        "# The CSD/5 registry is CIRISConstitution's manifests/ui_primitives.json at this commit, byte for byte.\n"
        "# Re-vendor it from CC (check_csd5.py --vendor <commit>); never edit it here. check_csd5.py fails on any difference.\n"
        f"repo\t{REGISTRY_REPO}\ncommit\t{commit}\n"
        f"file\t{path.name}\t{hashlib.sha256(body).hexdigest()}\t{REGISTRY_PATH}\n")
    print(f"vendored {REGISTRY_REPO}@{commit[:9]}: registry draft {draft}; now run the gate and fix every card it names")
    return 0


_TRANSITIONS: dict | None = None


def _cells(family: str, verb: str) -> list[dict]:
    global _TRANSITIONS
    if _TRANSITIONS is None:
        doc = json.loads(TRANSITIONS.read_text(encoding="utf-8"))
        _TRANSITIONS = {r["family"]: r.get("transitions", []) for r in doc.get("rows", []) if r.get("family")}
    return [t for t in _TRANSITIONS.get(family, []) if t.get("verb") == verb]


def cc_stages(family: str, verb: str) -> set[str]:
    """The stages CC's table names for this family and verb: every key of a `stages` member of a cell."""
    return {st for t in _cells(family, verb) for cell in t.values()
            if isinstance(cell, dict) and isinstance(cell.get("stages"), dict) for st in cell["stages"]}


def cc_confirm(family: str, verb: str, places: list[tuple[str, str | None]] | None,
               stage: str | None = None) -> tuple[bool | None, str]:
    """What CC's table says about confirming a row of `family` written with `verb` (L6).

    `places` is every (scope the row is placed at, scope of the surface it is entered on) the
    write can have; the surface is None for a write that does not say where it is entered, and
    `places` itself is None for a write that declares no scope. `stage` reads a cell at its
    stage where the cell answers one. Returns (value, why); value None means the table's `when`
    cannot be decided from the card as it is written.

    One rule reads every cell (the table's `_meta.widens_when`): the boolean never
    under-states, and `when` narrows it. Under `by_scope` a row placed at `self`, or at the
    scope of the surface it is entered on, does not widen, and a row placed at any other scope
    does. A write that names no surface is read as draft 3 read it, by the scope alone, and a
    write that names no scope by the boolean: both over-confirm and neither under-states. A
    supersede (`by_scope_change`) is read by the boolean too, until a card can say the scope of
    the row it replaces."""
    cells = _cells(family, verb)
    if not cells:
        return None, f"{TRANSITIONS.name} has no `{verb}` transition for `{family}`"

    def at_stage(cell: dict) -> bool:
        return bool((cell.get("stages") or {}).get(stage, cell.get("value")))

    answers = set()
    for t in cells:
        c, w = t.get("confirm", {}), t.get("widens", {})
        cwhen = c.get("when")
        if cwhen not in (None, "always", "if_widens"):
            return None, f"confirm.when `{cwhen}` for `{family}` {verb} is not one this gate reads"
        if not at_stage(c):
            answers.add(False)
            continue
        if cwhen in (None, "always"):
            answers.add(True)
            continue
        wwhen = w.get("when")
        if not at_stage(w):
            answers.add(False)
        elif wwhen in (None, "always"):
            answers.add(True)
        elif wwhen == "by_scope":
            if places is None:
                answers.add(True)
                continue
            # commons_one_scope (registry draft 8): the Commons' three scopes are three, so a row placed at `species`
            # from a surface at `federation` widens. Under the break they are read as one, which the self-test shows
            # this reading refuses.
            one = (lambda x: "federation" if x in COMMONS else x) if "commons_one_scope" in BREAKS else (lambda x: x)
            widen = {sc != "self" and (su is None or one(sc) != one(su)) for sc, su in places}
            if len(widen) != 1:
                return None, (f"`{family}` {verb} is confirmed only when it widens, and this write can be "
                              "placed where it widens and where it does not: one boolean `confirm:` cannot "
                              "say both, so the card declares two writes (L6, registry draft 6)")
            answers |= widen
        else:
            # by_scope_change: a card cannot yet say the scope of the row it replaces. Until it can,
            # the boolean stands, which never under-states (CIRISConstitution, 2026-12-02).
            answers.add(True)
    if len(answers) != 1:
        return None, f"`{family}` {verb} has transitions that disagree on confirm"
    return answers.pop(), f"{TRANSITIONS.name}: `{family}` {verb}"


def check_registry(reg: dict) -> list[str]:
    """L1, on the registry itself: one word per prefix, one owner per prefix."""
    problems = []
    owner: dict[str, str] = {}
    for p in reg.get("shell_prefixes", {}):
        owner[p] = "shell"
    prims = reg.get("primitives", {})
    if not prims:
        return ["registry: no primitives parsed"]
    for name, prim in prims.items():
        for p in list(prim.get("prefixes", [])) + list(prim.get("legacy_prefixes", [])):
            if not WORD.match(p):
                problems.append(f"L1 registry: prefix `{p}` of {name} is not one lower-case word")
            if p in owner and owner[p] != name:
                problems.append(f"L1 registry: prefix `{p}` has two owners, {owner[p]} and {name}")
            owner[p] = name
        if not prim.get("prefixes"):
            problems.append(f"registry: {name} owns no prefix")
    for st, body in reg.get("states", {}).items():
        if body.get("outcome") not in OUTCOMES:
            problems.append(f"registry: state `{st}` names outcome `{body.get('outcome')}`")
    for law in LAWS + RUNNER_LAWS:
        if law not in reg.get("laws", {}):
            problems.append(f"registry: law {law} is missing")
    for law in reg.get("laws", {}):
        if law not in LAWS + RUNNER_LAWS:
            problems.append(f"registry: law {law} is in the registry and this tool does not check it")
    effects = set((reg.get("model") or {}).get("effects") or {})
    for e in sorted(effects - set(EFFECTS)):
        problems.append(f"registry: effect `{e}` is in the registry and this tool does not explore it")
    for e in sorted(set(EFFECTS) - effects):
        problems.append(f"registry: effect `{e}` is missing from `model.effects`")
    for b in sorted(BREAKS_REFUSED - set((reg.get("model") or {}).get("breaks") or {})):
        problems.append(f"registry: break `{b}` is missing from `model.breaks`")
    circles = (reg.get("context") or {}).get("circle") or []
    for c in circles:
        if c not in SCOPES:
            problems.append(f"registry: circle `{c}` is none of the seven values of `cohort_scope` this tool reads "
                            f"({', '.join(SCOPES)})")
    if "freshness" not in (prims.get("StateBlock") or {}).get("slots", []):
        problems.append("registry: StateBlock has no `freshness` slot (L3, a read asked again)")
    if not reg.get("write_verbs"):
        problems.append("registry: no `write_verbs`")
    if set(reg.get("write_outcomes", {})) != set(WRITE_OUTCOMES):
        problems.append(f"registry: `write_outcomes` is not {', '.join(WRITE_OUTCOMES)}")
    return problems


_FAMILIES: set[str] | None = None


def families() -> set[str]:
    """Every family prefix in the pinned namespace registry."""
    global _FAMILIES
    if _FAMILIES is None:
        doc = json.loads(NAMESPACES.read_text(encoding="utf-8"))
        _FAMILIES = {f["prefix"] for f in doc.get("families", []) if isinstance(f, dict) and f.get("prefix")}
        if not _FAMILIES:
            raise CardError(f"{NAMESPACES.name}: no family parsed; a write's `row:` cannot be checked")
    return _FAMILIES


# ─── a card, as a model ──────────────────────────────────────────────────────

def read_blocks(path: Path) -> dict:
    out = {}
    for name, body in BLOCK.findall(path.read_text(encoding="utf-8")):
        try:
            out[name] = yaml.safe_load(body)
        except yaml.YAMLError as e:
            raise CardError(f"{path.name}: csd:{name} does not parse: {e}") from e
    return out


#: A designed outcome whose description treats a route the node does not mount as a normal state.
#: On a 0.6 node two day-one setup steps (trace consent, age) failed that way and nothing caught
#: them: CSD-082 modelled `age_result: refused` as "includes a node that does not mount the route",
#: so a bare 404 was a designed outcome, not a defect. A route the server lacks is a CODE GAP
#: (csd:code_gaps, with an owner and a date), never a state of the model.
#: Structural, from the block's own parse, not a word list (CSD5.md §5.1, "A bare 404"):
#:  1. `refused` is an answer with a reason id. Its description (the comment lines above the member) may not
#:     say it INCLUDES a bare 404 / an unmounted route / no reason: that is a hole in the model, not an outcome.
#:  2. A bare 404 is its own value, `not_served` / `not_here` / `NOT_SERVED`. That value must be backed by a
#:     csd:code_gaps entry naming the member (the route is expected and missing), or say who does serve the
#:     route: `served_by: <host>[@<edition>]` on the member (the route belongs to another host).
BARE_404_VALUE = re.compile(r"^(?:not_served|not_here|NOT_SERVED)$")
REFUSED_ADMITS_404 = re.compile(
    r"\brefused\b[^.\n]*?\b(?:includes?|covers?|also (?:means|is))\b[^.\n]*?(?:404|not mount|does not mount|no reason|no such route)", re.I)
ENUM_MEMBER = re.compile(r"^(\s*)([A-Za-z_]\w*):\s*\{[^}\n]*type:\s*enum[^}\n]*values:\s*\[([^\]\n]*)\]([^}\n]*)\}")
SERVED_BY = re.compile(r"served_by:\s*['\"]?([a-z]+(?:@[12])?)['\"]?")
UNMOUNTED_BASELINE = ROOT / "packaging/csd5/unmounted_outcomes_baseline.json"
DEAD_ENDS_BASELINE = ROOT / "packaging/csd5/dead_ends_baseline.json"
ROWLESS_BASELINE = ROOT / "packaging/csd5/rowless_confirm_baseline.json"


def rowless_baseline() -> dict[str, dict[str, str]]:
    """{card: {write: reason}}: a confirmed write with no row that is recorded, not allowed. May only shrink."""
    return json.loads(ROWLESS_BASELINE.read_text(encoding="utf-8")) if ROWLESS_BASELINE.exists() else {}


def rowless_stale(models: list) -> list[str]:
    """A recorded entry whose card no longer has that write rowless-and-confirmed must be deleted from the baseline."""
    by = {m.card: m for m in models}
    out = []
    for card, ws in sorted(rowless_baseline().items()):
        if card not in by:
            continue
        for name in sorted(ws):
            if name not in by[card].rowless_hits:
                out.append(f"L6 ratchet: {ROWLESS_BASELINE.name} records {card} `{name}` as a confirmed write with no row, "
                           "and it no longer is; delete the entry")
    return out


def dead_end_problems(counts: dict[str, int], examples: dict[str, str], write: bool, only: str | None = None) -> list[str]:
    """Dead ends (a reachable state with no act that changes anything, no present Action that leaves, and no match for
    the card's `terminal:` guard) may only fall, per card, in both directions. CHECK_DEADLOCK is FALSE in every
    generated cfg, so TLC cannot see them; this is the explorer's own count."""
    rec = json.loads(DEAD_ENDS_BASELINE.read_text(encoding="utf-8")) if DEAD_ENDS_BASELINE.exists() else None
    if write:
        new = dict(rec or {})
        new.update({c: n for c, n in counts.items() if n})
        for c, n in counts.items():
            if not n:
                new.pop(c, None)
        DEAD_ENDS_BASELINE.write_text(json.dumps(dict(sorted(new.items())), indent=1) + "\n", encoding="utf-8")
        return []
    if rec is None:
        return [f"L14 ratchet: {DEAD_ENDS_BASELINE.relative_to(ROOT)} is missing; record it with --write-baseline"]
    out = []
    for card, n in sorted(counts.items()):
        was = rec.get(card, 0)
        if n > was:
            out.append(f"L14 {card}: {n} dead end(s) (a reachable state with no act that changes anything, no leaving Action, "
                       f"and no `terminal:` match), baseline {was}; e.g. {examples.get(card, '')}")
        elif n < was:
            out.append(f"L14 ratchet: {card} has {n} dead end(s), the baseline records {was}; re-record with --write-baseline")
    return out


def _gap_text(text: str) -> str:
    return "\n".join(body for name, body in BLOCK.findall(text) if name == "code_gaps")


KEYED_ON = re.compile(r"keyed_on:\s*['\"]?[A-Za-z_]\w*['\"]?\s*[,}]")
REFUSED_BASELINE = ROOT / "packaging/csd5/refused_reason_baseline.json"


def enum_members(text: str):
    """Every enum member of every csd:* block but code_gaps: (line, name, parent, flow_text, comment_lines).
    A flow mapping may span lines: joined until its braces balance. A `type: enum` this cannot read
    (a block-style mapping, an unclosed brace) is yielded as name None so the caller FAILS LOUDLY."""
    for m in BLOCK.finditer(text):
        if m.group(1) == "code_gaps":
            continue
        first = text.count("\n", 0, m.start(2)) + 1
        lines = m.group(2).splitlines()
        i = 0
        while i < len(lines):
            line = lines[i]
            if re.match(r"^\s*type:\s*enum\b", line):
                yield first + i, None, "", line.strip(), []
            head = re.match(r"^(\s*)([A-Za-z_]\w*):\s*\{", line)
            if not head:
                i += 1
                continue
            j, flow = i, line
            while flow.count("{") > flow.count("}") and j + 1 < len(lines) and j - i < 25:
                j += 1
                flow += " " + re.sub(r"\s+#.*$", "", lines[j].strip())
            if flow.count("{") != flow.count("}"):
                if "enum" in flow:
                    yield first + i, None, "", line.strip(), []
                i = j + 1
                continue
            if re.search(r"type:\s*enum", flow):
                indent = head.group(1)
                comment, k = [], i - 1
                while k >= 0 and lines[k].lstrip().startswith("#"):
                    comment.insert(0, lines[k].strip())
                    k -= 1
                parent = next((re.match(r"\s*(\w+):", lines[k]).group(1) for k in range(i - 1, -1, -1)
                               if re.match(r"\s*\w+:", lines[k]) and len(lines[k]) - len(lines[k].lstrip()) < len(indent)), "")
                yield first + i, head.group(2), parent, re.sub(r"\s+", " ", flow), comment
            i = j + 1


def outcome_hits(text: str) -> list[tuple[int, str, str]]:
    """(line, kind, text). kinds: `admits` (a refused described as including a bare 404), `unbacked` (a bare-404
    value with neither a code gap naming its member nor `served_by:`), `unkeyed` (a refused member that does not say
    it is keyed on a reason id; text is `parent.name`), `unparsed` (an enum mapping this parse cannot read)."""
    hits = []
    gaps = _gap_text(text)
    for ln, name, parent, flow, comment in enum_members(text):
        if name is None:
            hits.append((ln, "unparsed", flow))
            continue
        vm = re.search(r"values:\s*\[([^\]]*)\]", flow)
        vals = [v.strip().strip("'\"") for v in (vm.group(1).split(",") if vm else []) if v.strip()]
        key = f"{parent}.{name}" if parent else name
        if "refused" in vals:
            for c in comment:
                if REFUSED_ADMITS_404.search(c):
                    hits.append((ln, "admits", c))
                    break
            if not KEYED_ON.search(flow):
                hits.append((ln, "unkeyed", key))
        if any(BARE_404_VALUE.match(v) for v in vals):
            backed = any(w and re.search(rf"\b{re.escape(w)}\b", gaps) for w in (name, parent) if w not in ("kind", ""))
            backed = backed or (name == "kind" and parent and re.search(rf"\b{re.escape(parent)}\b", gaps))
            if not backed and not SERVED_BY.search(flow):
                hits.append((ln, "unbacked", f"{key}: {vm.group(0) if vm else ''}"))
    return hits


def _strings(obj):
    if isinstance(obj, str):
        yield obj
    elif isinstance(obj, dict):
        for v in obj.values():
            yield from _strings(v)
    elif isinstance(obj, list):
        for v in obj:
            yield from _strings(v)


def bool_gate_hits(path: Path) -> list[tuple[int, str, str]]:
    """A carried BOOL of a read that gates what is drawn under `R = ok` is a second answer hiding in the first
    (CSD-005's `contacts.mounted`: "a bare 404 is a node without the route", drawn as the screen's "needs ciris-server
    0.5.185"). The read's outcome enum cannot see it, so the bare-404 rule cannot either. SOUND, not clever: the
    checker cannot tell `any` (a property of the list) from `mounted` (a statement about the route), so every such
    bool must be CLASSIFIED once, in its own mapping, by the author:
      `facet: data`        a property of what the node sent; and it may not gate the read's `refused` (a refusal is
                           the node's answer to a route that exists, so `R = ok and R.b and R.refused` is a mask);
      `absent_route: true` the answer means the route is absent: it owes `served_by:` or a csd:code_gaps entry
                           naming the member, exactly as a `not_served` value does.
    Unclassified is `unclassified`; a `facet: data` that masks refused is `masks_refused`; an `absent_route` with no
    backing is `unbacked`. `refused` itself (the read's own carried refusal bool) is exempt."""
    text = path.read_text(encoding="utf-8")
    try:
        blocks = read_blocks(path)
    except CardError:
        return []          # a card that does not parse is that card's load failure, reported by the gate itself
    inputs = blocks.get("inputs")
    reads = (inputs.get("reads") if isinstance(inputs, dict) else None) or {}
    guards = [g for name in ("inputs", "view", "acts", "parts") for g in _strings(blocks.get(name))]
    gaps = _gap_text(text)
    hits = []
    for r, body in reads.items():
        for carry, cb in ((body or {}).get("carries") or {}).items():
            if not isinstance(cb, dict) or cb.get("type") != "bool" or carry == "refused":
                continue
            full = f"{r}.{carry}"
            uses = [g for g in guards if re.search(rf"\b{re.escape(r)}\s*=\s*ok\b", g)
                    and re.search(rf"\b{re.escape(full)}\b", g)]
            if not uses:
                continue
            m = re.search(rf"^\s*{re.escape(carry)}:.*type:\s*bool", text, re.M)
            ln = text.count("\n", 0, m.start()) + 1 if m else 0
            if cb.get("absent_route") is True:
                backed = cb.get("served_by") or re.search(rf"\b{re.escape(carry)}\b|\b{re.escape(r)}\b", gaps)
                if not backed:
                    hits.append((ln, "unbacked", f"bool:{full}: absent_route"))
            elif cb.get("facet") == "data":
                # a guard that SAYS `not r.refused` states the refusal is told apart; only a bare mention can be masked by it
                def bare_refused(g, r=r):
                    return re.search(rf"\b{re.escape(r)}\.refused\b", re.sub(rf"\bnot\s+{re.escape(r)}\.refused\b", "", g))
                masked = any(re.search(rf"(?<!not ){re.escape(full)}\b", g) and bare_refused(g)
                             and not re.search(rf"not\s+{re.escape(full)}\b", g) for g in uses)
                if masked:
                    hits.append((ln, "masks_refused", f"bool:{full}"))
            else:
                hits.append((ln, "unclassified", f"bool:{full}"))
    return hits


def unmounted_outcome_problems(path: Path, strict: bool = False) -> list[str]:
    card = path.name[:7]
    rd = lambda f: {} if strict or not f.exists() else json.loads(f.read_text(encoding="utf-8"))
    base = rd(UNMOUNTED_BASELINE).get(card, [])
    kbase = rd(REFUSED_BASELINE).get(card, [])
    hits = outcome_hits(path.read_text(encoding="utf-8")) + bool_gate_hits(path)
    out = []
    for ln, kind, txt in hits:
        if kind == "unkeyed":
            if txt not in kbase:
                out.append(f"{card}:{ln}: `refused` on `{txt}` does not say it is keyed on a reason id. Add `keyed_on: <the member that carries the id>` (`reason_id`, `error`) "
                           f"to the member (a comment saying so does not count): a refusal is the node's answer WITH its id.")
        elif txt in base:
            continue
        elif kind == "unclassified":
            if True:
                out.append(f"{card}:{ln}: the carried bool `{txt[5:]}` gates what is drawn under its read's `ok`, and is not classified. "
                           f"If it says the ROUTE IS ABSENT (a bare 404, `mounted`, `served`), declare `absent_route: true` and "
                           f"back it with `served_by:` or a csd:code_gaps entry: it is the `not_served` outcome in a bool. "
                           f"If it is a property of what the node sent (`any`, `empty`), declare `facet: data`.")
        elif kind == "masks_refused":
            if True:
                out.append(f"{card}:{ln}: `{txt[5:]}` is declared `facet: data` but is a precondition of the read's `refused` "
                           f"(`R = ok and {txt[5:]} and R.refused`): a refusal is the answer of a route that exists, so a bool that "
                           f"switches it off is a route-absent flag. Declare `absent_route: true` instead.")
        elif kind == "unparsed":
            out.append(f"{card}:{ln}: an enum mapping the outcome rules cannot read ({txt[:90]!r}): write it as one flow "
                       f"mapping `name: {{type: enum, values: [...]}}` (it may span lines); never skipped silently.")
        elif txt in base:
            continue
        elif kind == "admits":
            out.append(f"{card}:{ln}: `refused` is described as including a bare 404 / an unmounted route ({txt[:110]!r}). "
                       f"`refused` is an answer keyed on a reason id; a route the server does not serve is a defect: "
                       f"declare a csd:code_gaps entry (with `decides:` and `asked:`), and give a bare 404 its own value.")
        else:
            out.append(f"{card}:{ln}: a bare-404 outcome ({txt[:90]!r}) is neither backed by a csd:code_gaps entry naming "
                       f"its member nor says who serves the route (`served_by: agent@2` on the member).")
    out += [f"{card}: baselined outcome defect is gone from the card ({b[:80]!r}); remove it from "
            f"{UNMOUNTED_BASELINE.relative_to(ROOT)}" for b in base if b not in {t for _, _, t in hits}]
    out += [f"{card}: `{b}` is now keyed on a reason id (or gone); remove it from {REFUSED_BASELINE.relative_to(ROOT)}"
            for b in kbase if not any(k == "unkeyed" and t == b for _, k, t in hits)]
    return out


def is_csd5(path: Path) -> bool:
    return "```yaml csd:inputs" in path.read_text(encoding="utf-8")


#: Reads nothing observes are not given a status (see `Model.collapsed`). Switched off only to compare.
COLLAPSE = True
#: A read forced into the collapsed set, to plant a defect: the soundness check below must refuse it.
FORCE_COLLAPSE: set[str] = set()
_EFFECT_KEYS = ("effect", "on_change", "confirm", "cancel", "on_ok", "on_refused", "on_fail")


def read_mentioned(blocks: dict, r: str) -> bool:
    """Anything in the card but its `ask:` and `drop:` of `r` and its own declaration says the word `r`: a guard, a
    def, a `when`, an `of:`, a `where`, an `observed_by`, a preview, prose. Over-reads on purpose."""
    def strip(o, key=None):
        if isinstance(o, dict):
            # `observed_by:` is exported for the join and checks nothing (§5.1), so it is no observation
            return {k: strip(v, k) for k, v in o.items() if k != "observed_by"}
        if isinstance(o, list):
            out = []
            for x in o:
                if key in _EFFECT_KEYS and isinstance(x, dict) and x.get("ask") == r:
                    continue
                if key in _EFFECT_KEYS and isinstance(x, dict) and "drop" in x:
                    d = [n for n in (x["drop"] if isinstance(x["drop"], list) else [x["drop"]]) if n != r]
                    if not d:
                        continue
                    x = {**x, "drop": d}
                out.append(strip(x, key))
            return out
        return o
    b = copy.deepcopy({k: v for k, v in blocks.items() if k != "parts"})
    reads = (b.get("inputs") or {}).get("reads") or {}
    reads.pop(r, None)
    text = json.dumps(strip(b), sort_keys=True, default=str)
    return re.search(r"(?<![A-Za-z0-9_])" + re.escape(r) + r"(?![A-Za-z0-9_])", text) is not None


#: Carried values only a drawn line reads are explored apart from the flow (see `Model.display_facets`). Switched off
#: only to compare.
FACETS = True
#: A carried value forced into the display-only set, to plant a defect: the soundness check below must refuse it.
FORCE_FACETS: set[str] = set()
#: Primitives whose guards decide what the person can do, not only what is drawn: a Field, a Choice and an Action are
#: pressed or edited when present (and enabled), and a ConfirmSheet's `while` closes it.
CONTROLS = frozenset({"Action", "Field", "Choice", "ConfirmSheet"})


def _named(name: str, text: str) -> bool:
    return re.search(r"(?<![A-Za-z0-9_])" + re.escape(name) + r"(?![A-Za-z0-9_])", text) is not None


def facet_mentioned(blocks: dict, read: str, carry: str, lines: set[str]) -> bool:
    """Anything in the blocks the explorer reads (`csd:inputs`, `csd:view`, `csd:acts`) says `read.carry` but these:
    the `present:` of a drawn line (`lines`, view instances that are no control and have no effect), the `where:` of
    `read`, the carry's own declaration, and a def that only those use (directly or through another such def). So an
    act's or a field's guard, an `enabled`, a `while`, a `states:`, a `shown:`, a `lives_while`, `terminal`, another
    read's `where`, an `observed_by`, a `sent:` and prose in those blocks all count, and so does a def any of them
    uses. Over-reads on purpose: a def's name is found as a word anywhere. (CSD/3's prose blocks are not the model.)"""
    b = copy.deepcopy({k: blocks[k] for k in ("inputs", "view", "acts") if k in blocks})
    inp = b.get("inputs") or {}
    for raw in (b.get("view") or {}).get("instances") or []:
        if isinstance(raw, dict) and raw.get("id") in lines:
            raw.pop("present", None)
    body = (inp.get("reads") or {}).get(read) or {}
    body.pop("where", None)
    (body.get("carries") or {}).pop(carry, None)
    defs = {str(k): str(v) for k, v in (inp.pop("defs", None) or {}).items()}
    text = json.dumps(b, sort_keys=True, default=str)
    used = {d for d in defs if _named(d, text)}
    todo = list(used)
    while todo:                                   # a def the flow uses brings every def it uses
        d = todo.pop()
        for e in defs:
            if e not in used and _named(e, defs[d]):
                used.add(e)
                todo.append(e)
    return _named(f"{read}.{carry}", text + "\n" + "\n".join(defs[d] for d in sorted(used)))


class Model:
    """One card's inputs, instances and acts, with every guard resolved."""

    def __init__(self, card: str, blocks: dict, reg: dict):
        self.card = card
        self.reg = reg
        self.blocks = blocks
        self.parts_decl = blocks.get("parts")  # `csd:parts`: independent parts, checked by `check_parts`
        self.parts_run: list | None = None     # (name, part Model, its Explorer, states) once explored
        self.tla_name: str | None = None
        self.problems: list[str] = []          # static law failures
        inputs = blocks.get("inputs") or {}
        view = blocks.get("view") or {}
        acts = blocks.get("acts") or {}
        surface = (blocks.get("surface") or {}).get("surface") or view.get("flow")
        if not surface:
            raise CardError(f"{card}: no `surface:` in csd:surface and no `flow:` in csd:view")
        self.surface = str(surface).replace("-", "_")
        if not IDENT.match(self.surface):
            raise CardError(f"{card}: surface `{self.surface}` is not a lower-case id")
        self.kotlin = list(view.get("kotlin") or [])

        # ── slots ────────────────────────────────────────────────────────────
        self.slots: list[str] = []
        self.domain: dict[str, list[str]] = {}   # guard name -> values a guard may compare with
        self.kind: dict[str, str] = {}           # guard name -> context|local|read|carry|preview|sheet
        self.init: dict[str, str] = {}
        self.tla: dict[str, str] = {}

        def slot(name, kind, values, init, tla):
            if name in self.kind:
                raise CardError(f"{card}: `{name}` is declared twice")
            self.slots.append(name)
            self.kind[name] = kind
            self.domain[name] = list(values)
            self.init[name] = init
            self.tla[name] = tla

        self.context = list(inputs.get("context") or [])
        for key in self.context:
            vals = reg["context"].get(key)
            if not vals:
                raise CardError(f"{card}: context `{key}` is not in the registry")
            slot(key, "context", vals, vals[0], f"x_{key}")

        self.locals: dict[str, dict] = {}
        for name, body in (inputs.get("local") or {}).items():
            body = dict(body or {})
            typ = body.get("type")
            if typ == "bool":
                vals, init = ["false", "true"], str(body.get("init", False)).lower()
            elif typ == "text":
                vals, init = ["blank", "filled"], "blank"
            elif typ == "enum":
                vals = [str(v) for v in body.get("values") or []]
                init = str(body.get("init", vals[0] if vals else ""))
            else:
                raise CardError(f"{card}: local `{name}` has type `{typ}`; the registry has bool, text, enum")
            if init not in vals:
                raise CardError(f"{card}: local `{name}` starts at `{init}`, which is not one of its values")
            body["type"] = typ
            self.locals[name] = body
            slot(name, "local", vals, init, f"l_{name}")

        #: locals a wizard hands over (`takes:`): final when the card opens, so the card is explored for every valuation
        self.takes: list[str] = list(inputs.get("takes") or [])
        for t in self.takes:
            if t not in self.locals:
                raise CardError(f"{card}: `takes` names `{t}`, which is not one of its locals")

        self.reads: dict[str, dict] = {}
        self.answers: dict[str, list[str]] = {}   # read or preview -> the locals it was taken over
        #: reads some effect asks again (`reask:`, registry draft 8). Each keeps two more facts, which no guard can
        #: name: `<read>?again`, an ask again is pending while the read is answered or failed, and `<read>?stale`, the
        #: last ask again of the held answer got no answer (L3: `freshness` is drawn exactly while it is `yes`).
        self.reasked: set[str] = reasked_reads(blocks) & set(inputs.get("reads") or {})
        for name, body in (inputs.get("reads") or {}).items():
            body = dict(body or {})
            self.reads[name] = body
            slot(name, "read", OUTCOMES, "idle", f"r_{name}")
            if name in self.reasked:
                slot(f"{name}?again", "again", ["no", "yes"], "no", f"a_{name}")
                slot(f"{name}?stale", "stale", ["no", "yes"], "no", f"f_{name}")
            for carry, cb in (body.get("carries") or {}).items():
                typ = (cb or {}).get("type")
                if typ == "bool":
                    vals = ["false", "true"]
                elif typ == "enum":
                    vals = [str(v) for v in cb.get("values") or []]
                else:
                    raise CardError(f"{card}: `{name}.{carry}` has type `{typ}`; a carried value is bool or enum")
                slot(f"{name}.{carry}", "carry", vals, "-", f"c_{name}_{carry}")
            self.answers[name] = list(body.get("of") or [])
        self.previews: dict[str, dict] = {}
        for name, body in (inputs.get("previews") or {}).items():
            body = dict(body or {})
            self.previews[name] = body
            slot(name, "preview", ["none", "taken"], "none", f"p_{name}")
            self.answers[name] = list(body.get("covers") or [])
        for ans, over in self.answers.items():
            for v in over:
                if v not in self.locals:
                    raise CardError(f"{card}: `{ans}` is taken over `{v}`, which is not a local value")
                slot(f"{ans}@{v}", "snapshot", [], "-", f"q_{ans}_{v}")
        self.writes: dict[str, dict] = {n: dict(b or {}) for n, b in (inputs.get("writes") or {}).items()}
        #: reads and writes that name no `via:` (counted by a ratchet that may only fall)
        self.via_missing: list[str] = []
        for kind, group in (("read", self.reads), ("write", self.writes)):
            for name, body in group.items():
                gap_ids = {g.get("id") for g in (blocks.get("code_gaps") or []) if isinstance(g, dict)}
                if "via" not in body:
                    self.via_missing.append(f"{kind} {name}")
                    if "gap" in body:
                        self.problems.append(f"L1 {card}: {kind} `{name}` names `gap:` and no `via:`; a `gap:` goes with `via: none`")
                elif body["via"] == "none":
                    # a read the client never makes: tied to the open gap that says it should (the gap closing forces the edit)
                    if kind != "read":
                        self.problems.append(f"L1 {card}: write `{name}` says `via: none`; a write is a call, give its route")
                    elif not body.get("gap"):
                        self.problems.append(f"L1 {card}: read `{name}` says `via: none` and names no `gap:` (the csd:code_gaps id that says the client should call it)")
                    elif body["gap"] not in gap_ids:
                        self.problems.append(f"L1 {card}: read `{name}` says `via: none` for gap `{body['gap']}`, which is not in this card's csd:code_gaps: "
                                             "the gap closed, so the read has a route now and `via:` must name it")
                else:
                    if "gap" in body:
                        self.problems.append(f"L1 {card}: {kind} `{name}` has a `via:` route and still names `gap: {body['gap']}`; the route is called, so the gap is closed (delete it)")
                    bad = via_problem(card, f"{kind} `{name}`", body["via"])
                    if bad:
                        self.problems.append(bad)
        # L6 (registry draft 7): a write that signs no row is confirmed when it cannot be undone (`way_back: none`); a
        # stop (a write that declares `reach:`) is confirmed or one step as CC 4.5.13 places it (`stop_confirm`); no
        # other write without a row is confirmed, in any mode. The steward's one allowance (CSD-145 `stop`) is no longer
        # a named exception: that write is a stop and says `reach: landing` (CC 85eadc1df removed the allowance).
        self.rowless_hits: set[str] = set()
        for name, w in self.writes.items():
            wb = w.get("way_back")
            if wb is not None and wb != "none":
                raise CardError(f"L6 {card}: write `{name}` says `way_back: {wb}`; the only value is `none` (the write cannot be undone)")
            if wb is not None and w.get("row") is not None:
                self.problems.append(
                    f"L6 {card}: write `{name}` signs a row and says `way_back: {wb}`; rowless_way_back_on_row: the transition "
                    "table's cell decides whether a row has a way back, not the card")
            reach, harms = w.get("reach"), w.get("delay_harms")
            if reach is not None and reach not in REACHES:
                raise CardError(f"L6 {card}: write `{name}` says `reach: {reach}`; a stop's reach is one of {', '.join(REACHES)}")
            if harms is not None and not isinstance(harms, bool):
                raise CardError(f"L6 {card}: write `{name}` `delay_harms:` must be true or false")
            if harms is not None and reach is None:
                raise CardError(f"L6 {card}: write `{name}` says `delay_harms:` and no `reach:`; only a stop declares it")
            confirmed = w.get("confirm") not in (False, None)
            if w.get("row") is None and reach is not None:
                want, why = stop_confirm(reach, bool(harms), undoable=wb != "none")
                if want and w.get("confirm") is not True:
                    self.problems.append(
                        f"L6 {card}: write `{name}` is a stop that signs no row (`reach: {reach}`) and says "
                        f"`confirm: {str(w.get('confirm')).lower()}`; its confirm is a ConfirmSheet (`confirm: true`). {why}")
                elif not want and confirmed:
                    self.problems.append(
                        f"L6 {card}: write `{name}` is a stop that signs no row (`reach: {reach}`) and is confirmed "
                        f"(`confirm: {w.get('confirm')}`). {why}")
                continue
            if w.get("row") is None and wb == "none":
                # CC's ruling, the other side: a write that signs no row and cannot be undone takes a confirm.
                if w.get("confirm") is not True:
                    self.problems.append(
                        f"L6 {card}: write `{name}` signs no row, says `way_back: none` and says "
                        f"`confirm: {str(w.get('confirm')).lower()}`; "
                        "rowless_irreversible_unconfirmed: take a write that signs no row and cannot be undone in one step")
                continue
            if w.get("row") is None and confirmed:
                self.rowless_hits.add(name)
                if name in rowless_baseline().get(card, {}):
                    continue                  # recorded: a ratchet that may only fall, with the reason on the entry
                self.problems.append(
                    f"L6 {card}: write `{name}` signs no row (`row: null`), can be undone, is not a stop and is confirmed "
                    f"(`confirm: {w.get('confirm')}`); rowless_undoable_confirmed: put a ConfirmSheet in front of a write "
                    "that signs no row, can be undone and is not a stop. A write that cannot be undone says `way_back: none`; "
                    "a stop says `reach:`")
        #: writes that run past their press (registry draft 4): each holds one outcome
        self.flights: list[str] = []
        for name, w in self.writes.items():
            if "in_flight" in w and not isinstance(w["in_flight"], bool):
                raise CardError(f"{card}: write `{name}` `in_flight:` must be true or false")
            if w.get("in_flight"):
                self.flights.append(name)
                slot(name, "write", ("idle",) + WRITE_OUTCOMES, "idle", f"w_{name}")

        # ── instances and acts ───────────────────────────────────────────────
        self.instances: list[dict] = []
        for raw in view.get("instances") or []:
            self.instances.append(dict(raw))
        for raw in acts.get("acts") or []:
            a = dict(raw)
            a.setdefault("primitive", "Action")
            self.instances.append(a)
        self.sheets = [i["id"] for i in self.instances if i.get("primitive") == "ConfirmSheet"]
        slot("sheet", "sheet", ["none"] + self.sheets, "none", "sheet")
        self.index = {n: i for i, n in enumerate(self.slots)}

        # ── defs, then every guard ───────────────────────────────────────────
        self.defs: dict[str, tuple] = {}
        self.defs_src: dict[str, str] = {k: str(v) for k, v in (inputs.get("defs") or {}).items()}
        for name, src in (inputs.get("defs") or {}).items():
            if name in self.kind:
                raise CardError(f"{card}: def `{name}` shadows a declared input")
            self.defs[name] = self._resolve(parse_guard(src), f"def {name}")
        self._cache: dict[int, object] = {}

        for name, body in self.locals.items():
            body["_lives"] = self.guard(body.get("lives_while"), f"local {name} lives_while")
        for name, body in self.previews.items():
            body["_lives"] = self.guard(body.get("lives_while"), f"preview {name} lives_while")
        for name, body in self.reads.items():
            body["_where"] = [self.guard(w, f"read {name} where") for w in (body.get("where") or [])]
        #: dead ends (the ratchet): a card may say which states END the card with no act left (`terminal:` guard)
        self.terminal = self.guard(inputs["terminal"], "terminal") if inputs.get("terminal") else None
        if self.terminal is not None and not str(inputs.get("terminal_why") or "").strip():
            self.problems.append(f"L14 {card}: `terminal:` ends the card in a state with nothing to press and says not why; "
                                 "`terminal_why:` names the card line that says it is meant (a bare `terminal:` is refused)")
        if inputs.get("terminal_why") and not inputs.get("terminal"):
            self.problems.append(f"L14 {card}: `terminal_why:` without a `terminal:` guard")

        seen_ids = set()
        for inst in self.instances:
            iid = inst.get("id")
            prim = inst.get("primitive")
            if not iid or not IDENT.match(str(iid)):
                raise CardError(f"{card}: instance id `{iid}` is not a lower-case id")
            if prim not in reg["primitives"]:
                raise CardError(f"{card}: `{iid}` names primitive `{prim}`, which is not in the registry")
            where = f"{prim} {iid}"
            if (prim, iid) in seen_ids:
                self.problems.append(f"L1 {card}: {where} is declared twice")
            seen_ids.add((prim, iid))
            inst["_present"] = self.guard(inst.get("present"), f"{where} present")
            inst["_enabled"] = self.guard(inst.get("enabled"), f"{where} enabled")
            if prim == "ConfirmSheet":
                inst["_while"] = self.guard(inst.get("while"), f"{where} while")
            if prim == "StateBlock":
                inst["_states"] = {st: self.guard(g, f"{where} state {st}")
                                   for st, g in (inst.get("states") or {}).items()}
            if prim == "Metric":
                inst["_shown"] = self.guard(inst.get("shown"), f"{where} shown")
        self._static()

    # ── guards ───────────────────────────────────────────────────────────────

    def _resolve(self, tree, where):
        """Inline defs and check every name and value against what is declared (L8)."""
        kind = tree[0]
        if kind == "const":
            return tree
        if kind in ("and", "or"):
            return (kind, self._resolve(tree[1], where), self._resolve(tree[2], where))
        if kind == "not":
            return ("not", self._resolve(tree[1], where))
        name = tree[1]
        if kind == "name" and name in self.defs:
            return self.defs[name]
        if name not in self.kind or self.kind[name] == "snapshot":
            self.problems.append(f"L8 {self.card}: {where} names `{name}`, which the card does not declare")
            return ("const", False)
        vals = [tree[2]] if kind in ("eq", "ne") else (tree[2] if kind == "in" else ["true"])
        is_text = self.kind[name] == "local" and self.locals[name]["type"] == "text"
        for v in vals:
            if is_text and v != "blank":
                self.problems.append(
                    f"L8 {self.card}: {where} compares text `{name}` with `{v}`; a guard may only ask whether it is blank")
            elif not is_text and v not in self.domain[name]:
                self.problems.append(f"L8 {self.card}: {where} compares `{name}` with `{v}`, not one of its values")
        if kind == "name":
            return ("eq", name, "true")
        return tree

    def _confirm_mode_static(self, name: str, w: dict) -> None:
        """`confirm: step` / `confirm: held` (L6, CC 4.5.13 held-answer rule): what the card must say, read from its
        own blocks. The reachable-state half runs in Explorer.check (`_confirm_mode_state`)."""
        mode, card = w.get("confirm"), self.card
        if mode not in CONFIRM_MODES:
            if "confirmed_at" in w:
                raise CardError(f"L6 {card}: write `{name}` has `confirmed_at:` but `confirm: {mode}`; it is for `step` and `held`")
            return
        ca = w.get("confirmed_at")
        need = {"instance", "cost", "ruling"} | ({"local", "after"} if mode == "held" else set())
        if not isinstance(ca, dict) or need - set(ca):
            raise CardError(f"L6 {card}: write `{name}` is `confirm: {mode}` and needs `confirmed_at: "
                            f"{{{', '.join(sorted(need))}}}` (missing {sorted(need - set(ca or {}))}); the ruling is the "
                            "citation of the ruling or CC section that lets this step be the confirmation")
        if not str(ca["ruling"]).strip():
            raise CardError(f"L6 {card}: write `{name}`: `confirmed_at.ruling` is blank; cite the ruling or CC section")
        by_id = {i["id"]: i for i in self.instances}
        external = bool(ca.get("card")) and mode == "held"      # the question is asked on another card (checked in composition_problems)
        for key in ("instance", "cost") + (("off_text",) if (ca.get("preselected") or {}).get("off_text") else ()):
            ref = ca[key] if key != "off_text" else ca["preselected"]["off_text"]
            if ref not in by_id and not external:
                self.problems.append(f"L6 {card}: write `{name}`: `confirmed_at.{key}` names `{ref}`, which is no instance of the card")
        asker = by_id.get(ca["instance"])
        issuers = [i for i in self.instances if name in {e.get("issue") for e in self._walk(i.get("effect") or i.get("confirm") or [])}]
        if mode == "step":
            if not issuers or any(i["id"] != ca["instance"] or i["primitive"] != "Action" for i in issuers):
                self.problems.append(f"L6 {card}: write `{name}` is `confirm: step`: the Action `{ca['instance']}` must be "
                                     "the only instance that issues it (that Action IS the signing act)")
        else:
            loc = ca["local"]
            if loc not in self.locals:
                raise CardError(f"L6 {card}: write `{name}`: `confirmed_at.local` `{loc}` is not a local value")
            if asker is not None and not external and asker.get("var") != loc:
                self.problems.append(f"L6 {card}: write `{name}`: the asking instance `{ca['instance']}` binds "
                                     f"`{asker.get('var')}`, not the held local `{loc}`")
            aft = ca["after"]
            if not isinstance(aft, dict) or aft.get("local") not in self.locals or str(aft.get("value")) not in self.domain.get(aft.get("local"), []):
                raise CardError(f"L6 {card}: write `{name}`: `confirmed_at.after` must be {{local: <a local>, value: <one of its values>}} "
                                "(the outcome that must stand before the held answer is signed, e.g. the claim's done)")
            if any(i["primitive"] != "Action" for i in issuers) or not issuers:
                self.problems.append(f"L6 {card}: write `{name}` is `confirm: held`: it is signed by an Action's effect, and nothing issues it")
            b = self.locals[loc]
            start = self.init[loc]
            preselected = start == "true" if b["type"] == "bool" else (b["type"] != "text" and start not in UNANSWERED)
            pre = ca.get("preselected")
            if preselected and not external and not (isinstance(pre, dict) and str(pre.get("ruling", "")).strip() and pre.get("off_text")):
                self.problems.append(f"L6 {card}: write `{name}`: the held local `{loc}` starts answered (`{start}`) and "
                                     "`confirmed_at.preselected` gives no `{ruling, off_text}`: a preselected answer needs a ruling "
                                     "citation and the instance that draws what the other answer costs; otherwise the control "
                                     "must start unanswered")

    def guard(self, src, where):
        return self._resolve(parse_guard(src), where)

    def _py(self, tree) -> str:
        kind = tree[0]
        if kind == "const":
            return "True" if tree[1] else "False"
        if kind in ("and", "or"):
            return f"({self._py(tree[1])} {kind} {self._py(tree[2])})"
        if kind == "not":
            return f"(not {self._py(tree[1])})"
        i = self.index[tree[1]]
        if kind == "eq":
            return f"(s[{i}] == {tree[2]!r})"
        if kind == "ne":
            return f"(s[{i}] != {tree[2]!r})"
        return f"(s[{i}] in {tuple(tree[2])!r})"

    def fn(self, tree):
        """A guard as a Python function of the state tuple. The source handed to
        eval() is built here from slot numbers and values that already matched
        the id pattern; no text from a card reaches it as written."""
        key = id(tree)
        if key not in self._cache:
            self._cache[key] = eval("lambda s: " + self._py(tree))  # noqa: S307
        return self._cache[key]

    # ── tags ─────────────────────────────────────────────────────────────────

    def prefix_of(self, inst) -> str:
        prim = self.reg["primitives"][inst["primitive"]]
        p = inst.get("prefix") or prim["prefixes"][0]
        if p not in prim["prefixes"]:
            self.problems.append(
                f"L1 {self.card}: {inst['primitive']} {inst['id']} uses prefix `{p}`, which {inst['primitive']} does not own")
        return p

    def tags(self, inst) -> list[tuple[str, str]]:
        """Every tag this instance derives, as (slot, tag). Slot `` is the root."""
        base = f"{self.prefix_of(inst)}_{self.surface}_{inst['id']}"
        prim = inst["primitive"]
        if prim == "Choice":
            var = inst.get("var")
            keys = [f".{v}" for v in self.domain.get(var, [])] or [".<option>"]
        elif inst.get("per"):
            keys = [f".<{inst['per']}>"]
        else:
            keys = [""]
        slots = [""]
        if prim == "StateBlock":
            slots += list(inst.get("_states", {}))
            if inst.get("of") in self.reasked:
                # L3, registry draft 8: the slot is drawn while the read's held answer is stale, and only a read the
                # card asks again can hold one. The card gives it no guard.
                slots.append("freshness")
        elif prim == "ConfirmSheet":
            slots += [s for s in self.reg["primitives"][prim]["slots"]]
        else:
            allowed = set(self.reg["primitives"][prim].get("slots", []))
            for s in inst.get("slots") or []:
                if s not in allowed:
                    self.problems.append(f"L1 {self.card}: {prim} {inst['id']} has no slot `{s}` in the registry")
                slots.append(s)
        return [(s, base + (f"__{s}" if s else "") + k) for s in slots for k in keys]

    def all_tags(self) -> dict[str, str]:
        out: dict[str, str] = {}
        for inst in self.instances:
            for slot, tag in self.tags(inst):
                if tag in out:
                    self.problems.append(
                        f"L1 {self.card}: tag `{tag}` is derived twice ({out[tag]} and {inst['primitive']} {inst['id']})")
                out[tag] = f"{inst['primitive']} {inst['id']}"
        return out

    def was_map(self) -> list[tuple[str, str]]:
        """(old tag, derived tag) for every `was:` the card records."""
        out = []
        for inst in self.instances:
            was = inst.get("was")
            if was is None:
                continue
            derived = dict(self.tags(inst)) if inst["primitive"] != "Choice" else {}
            root = f"{self.prefix_of(inst)}_{self.surface}_{inst['id']}"
            if inst["primitive"] == "Choice":
                root += ".<option>"
            elif inst.get("per"):
                root += f".<{inst['per']}>"
            entries = was.items() if isinstance(was, dict) else [("", was)]
            for slot, olds in entries:
                slot = "" if slot in ("", "root") else str(slot)
                new = derived.get(slot, root if not slot else None) if inst["primitive"] != "Choice" else root
                if new is None:
                    self.problems.append(f"L1 {self.card}: `was:` of {inst['id']} names slot `{slot}`, which it does not have")
                    continue
                olist = [olds] if isinstance(olds, str) else list(olds)
                if len(olist) > 1 and inst["primitive"] != "Choice" and not inst.get("per") \
                        and not (isinstance(inst.get("was_why"), str) and inst["was_why"].strip()):
                    msg = (f"L1 {self.card}: `was:` of {inst['id']} names {len(olist)} old tags for one derived tag "
                           f"(`{new}`); say why they became one in a `was_why:` sentence, or the list is a way to "
                           "claim tags the instance does not model")
                    if msg not in self.problems:
                        self.problems.append(msg)
                for old in olist:
                    out.append((old, new))
                    why = self._old_tag_problem(inst, slot, old)
                    if why and why not in self.problems:
                        self.problems.append(why)
        return out

    def _old_tag_problem(self, inst, slot: str, old: str) -> str | None:
        """An old tag the card claims must be one a prefix of the instance's primitive owns, and `__` is only ever
        the separator before a slot: three writers invented `btn_x__reason` for a control that has no such slot."""
        prim = self.reg["primitives"][inst["primitive"]]
        if not slot and old.startswith("btn_") and inst["primitive"] in NOT_BUTTONS:
            return (f"L1 {self.card}: {inst['primitive']} {inst['id']} claims `{old}` as its own tag; `btn_` is the "
                    "prefix of an Action, and a row or a field is not drawn with it (a button inside a sheet or a "
                    "code is a slot of it: `was: {slot: ...}`)")
        if "__" in old and (not slot or old.split("__")[-1].split(".")[0].split("$")[0] != slot):
            return (f"L1 {self.card}: {inst['primitive']} {inst['id']} claims `{old}`; `__` only separates a root "
                    "from a slot of the same instance, and this instance's "
                    + (f"slot is `{slot}`" if slot else "root is not a slot"))
        return None

    def _says_not_known(self, issue: dict) -> bool:
        """The unknown branch sets a local that a line of the view draws from (a present or shown guard names it)."""
        sets = {str(k) for x in self._walk(issue.get("on_fail")) if _kind(x) == "set" for k in x["set"]}
        shown: set[str] = set()
        for inst in self.instances:
            if inst["primitive"] == "Action":
                continue
            trees = [inst.get("_present"), inst.get("_shown"), inst.get("_while")] + list((inst.get("_states") or {}).values())
            for t in trees:
                if t is not None:
                    shown |= {n.split(".")[0] for n in guard_names(t)}
        return bool(sets & shown & set(self.locals))

    def outcome_check(self) -> dict[str, str]:
        """Every write that is not a GET (or local) says what happens when it is applied, refused and unknown: three
        branches of every `issue:`, and the unknown one (`on_fail`, no answer, 5xx, timeout) asks the read again.
        {write: what is missing}. A write with no `via:` is held to it too: it is a write."""
        sent: dict[str, list] = {}
        for inst in self.instances:
            for _, effs in self._effects(inst):
                for e in self._walk(effs):
                    if _kind(e) == "issue":
                        sent.setdefault(str(e["issue"]), []).append((inst["id"], e))
        out: dict[str, str] = {}
        for name, w in self.writes.items():
            via = w.get("via")
            if via == "local" or (isinstance(via, dict) and str(via.get("verb", "")).upper() == "GET"):
                continue
            if name not in sent:
                out[name] = "no act issues it, so its outcomes are not drawn anywhere"
                continue
            seen = str(w.get("observed_by") or "").split(".")[0]
            for iid, e in sent[name]:
                gone = [b for b in BRANCHES if b not in e]
                if gone:
                    out[name] = (f"{iid} issues it without {', '.join(gone)}: `on_ok` is applied, `on_refused` is the "
                                 "node saying no, `on_fail` is no answer, 5xx or a timeout")
                    break
                asked = {str(x[_kind(x)]) for x in self._walk(e.get("on_fail")) if _kind(x) in ("ask", "reask")}
                dead = self.collapsed_reads()
                if not asked & set(self.reads):
                    out[name] = (f"{iid}: its `on_fail` (unknown) does not `ask:` a read again; an answer that never "
                                 "came is not a refusal, and the screen must re-read what it wrote")
                    break
                if not asked & (set(self.reads) - dead) and not self._says_not_known(e):
                    out[name] = (f"{iid}: its `on_fail` re-reads only {', '.join('`' + r + '`' for r in sorted(asked))}, "
                                 "which nothing on the screen draws, so the person is told nothing; the same `on_fail` "
                                 "must also `set:` a local a drawn line shows as \"not known\" or \"not confirmed\"")
                    break
                if seen in self.reads and seen not in asked:
                    out[name] = f"{iid}: its `on_fail` does not `ask: {seen}`, the read that shows what it wrote (`observed_by`)"
                    break
        return out

    # ── static laws ──────────────────────────────────────────────────────────

    def _effects(self, inst) -> list[tuple[str, list]]:
        out = []
        for key in ("effect", "on_change", "confirm", "cancel"):
            if inst.get(key):
                out.append((key, inst[key]))
        return out

    def _walk(self, effs):
        for e in effs or []:
            if not isinstance(e, dict) or len([k for k in e if k not in NOT_THE_THING]) != 1:
                raise CardError(f"{self.card}: effect {e!r} must name exactly one thing to do")
            if any(k in e for k in BRANCHES) and _kind(e) not in ("issue", "call"):
                raise CardError(f"{self.card}: effect {e!r} has a branch; only `issue` and `call` reach the node")
            yield e
            for branch in BRANCHES:
                yield from self._walk(e.get(branch))

    def _kinds_of_ok(self, effs):
        """`on_ok: {kind: [effects]}` for a write that declares `answers:`. The flat list (every kind's effects) is what
        the static checks read; the explorer and the TLA take each kind as its own branch (`_ok_kinds`)."""
        for e in effs or []:
            if not isinstance(e, dict):
                continue
            if "issue" in e and e["issue"] in self.writes and "_ok_kinds" not in e:
                w = self.writes[e["issue"]]
                declared = w.get("answers")
                ok = e.get("on_ok")
                if declared is not None:
                    if not isinstance(declared, list) or not declared or not all(isinstance(k, str) and IDENT.match(k) for k in declared):
                        raise CardError(f"{self.card}: write `{e['issue']}` `answers:` must be a list of ids")
                    if not isinstance(ok, dict) or set(ok) != set(declared):
                        raise CardError(f"{self.card}: write `{e['issue']}` declares answers {declared}, so its `on_ok` is a "
                                        f"mapping with exactly one entry per kind (found {sorted(ok) if isinstance(ok, dict) else 'a list'})")
                    e["_ok_kinds"] = {k: list(v or []) for k, v in ok.items()}
                    e["on_ok"] = [x for k in declared for x in (ok[k] or [])]
                elif isinstance(ok, dict):
                    raise CardError(f"{self.card}: `on_ok` of `{e['issue']}` is a mapping and the write declares no `answers:`")
            for verb, group in (("issue", self.writes), ("call", self.previews)):
                if verb in e and e[verb] in group and "_refused_kinds" not in e:
                    self._refusal_entries(e, verb, group[e[verb]])
            for b in BRANCHES:
                if isinstance(e.get(b), list):
                    self._kinds_of_ok(e[b])

    def _refusal_entries(self, e: dict, verb: str, decl: dict) -> None:
        """`refusals: [id, ...]` on a write or a preview (L3, registry draft 8): the `on_refused` of each `issue` or
        `call` of it is then a mapping with exactly one entry per listed id and one `other`. The flat list (every
        entry's effects) is what the static checks read; the explorer and the TLA take each entry as its own branch
        (`_refused_kinds`). That a listed id is one the node sends is the author's claim, as `keyed_on:` is."""
        what = f"{'write' if verb == 'issue' else 'preview'} `{e[verb]}`"
        listed = decl.get("refusals")
        ref = e.get("on_refused")
        if listed is None:
            if isinstance(ref, dict):
                raise CardError(f"L3 {self.card}: `on_refused` of {what} is a mapping and it lists no `refusals:`")
            return
        if (not isinstance(listed, list) or not listed or len(set(listed)) != len(listed)
                or not all(isinstance(k, str) and REASON_ID.match(k) and k != OTHER for k in listed)):
            raise CardError(f"L3 {self.card}: {what} `refusals:` must be a list of reason ids, each once and none "
                            f"`{OTHER}` (that is the entry of every refusal the card does not list)")
        want = set(listed) | {OTHER}
        if not isinstance(ref, dict) or set(map(str, ref)) != want:
            found = sorted(map(str, ref)) if isinstance(ref, dict) else ("a list" if ref is not None else "none")
            raise CardError(f"L3 {self.card}: {what} lists refusals {listed}, so its `on_refused` is a mapping with "
                            f"exactly one entry per listed id and one `{OTHER}` (found {found})")
        ref = {str(k): list(v or []) for k, v in ref.items()}
        e["_refused_kinds"] = {k: ref[k] for k in list(listed) + [OTHER]}
        e["on_refused"] = [x for k in list(listed) + [OTHER] for x in ref[k]]
        fail = list(e.get("on_fail") or [])
        for k, effs in e["_refused_kinds"].items():
            if "on_fail" in e and effs == fail:
                self.problems.append(
                    f"L3 {self.card}: {what} draws no answer (`on_fail`) exactly as it draws the refusal `{k}` "
                    "(failed_as_refused); `failed` is never drawn as a refusal, nor as any entry of one")

    def _order(self) -> None:
        """L15 (registry draft 8), the half a checker holds: a `before:` names one other instance of the card, and no
        order runs in a circle. That some reachable state draws the two together is the explorer's (`unreachable`).
        The order on the drawn screen is a runner's: the card model has no layout."""
        card = self.card
        #: (the instance drawn first, the instance drawn second), by position in `self.instances`
        self.order: list[tuple[int, int]] = []
        for i, inst in enumerate(self.instances):
            if "before" not in inst:
                continue
            ref = inst["before"]
            where = f"{inst['primitive']} {inst['id']}"
            others = [j for j, o in enumerate(self.instances) if o["id"] == ref and j != i]
            if not isinstance(ref, str) or not others:
                self.problems.append(
                    f"L15 {card}: {where} is `before: {ref}`, which "
                    + ("is itself" if ref == inst["id"] else "names no instance of the card"))
                continue
            if len(others) > 1:
                self.problems.append(f"L15 {card}: {where} is `before: {ref}`, and {len(others)} instances have that "
                                     "id; an order is between two instances")
                continue
            self.order.append((i, others[0]))
        after: dict[int, set[int]] = {}
        for a, b in self.order:
            after.setdefault(a, set()).add(b)
        for a, _ in self.order:
            seen, todo = set(), list(after.get(a, ()))
            while todo:
                n = todo.pop()
                if n == a:
                    msg = (f"L15 {card}: the order declared from {self.instances[a]['primitive']} "
                           f"{self.instances[a]['id']} runs in a circle")
                    if not any(p.startswith(f"L15 {card}: the order declared from") for p in self.problems):
                        self.problems.append(msg)
                    break
                if n not in seen:
                    seen.add(n)
                    todo.extend(after.get(n, ()))

    def _static(self):
        card = self.card
        for inst in self.instances:
            for _, effs in self._effects(inst):
                self._kinds_of_ok(effs)
        self.all_tags()
        self.was_map()
        for inst in self.instances:
            prim, iid = inst["primitive"], inst["id"]
            where = f"{prim} {iid}"
            if inst.get("per") is not None and not IDENT.match(str(inst["per"])):
                raise CardError(f"{card}: {where} `per:` must be an id")
            if self.reg["primitives"][prim].get("keyed") and prim != "Choice" and not inst.get("per"):
                self.problems.append(f"L1 {card}: {where} is one of several and declares no `per:`")
            if prim in ("Field", "Choice"):
                var = inst.get("var")
                if var is None and not (prim == "Field" and inst.get("untracked")):
                    raise CardError(f"{card}: {where} binds no `var:` (a Field the model does not follow says `untracked: true`)")
                if var is not None and var not in self.locals:
                    raise CardError(f"{card}: {where} binds `{var}`, which is not a local value")
                if prim == "Choice" and self.locals[var]["type"] == "text":
                    raise CardError(f"{card}: {where} is a Choice over text")
                if prim == "Field" and var is not None and self.locals[var]["type"] != "text":
                    raise CardError(f"{card}: {where} is a Field over `{var}`, which is not text")
            if prim == "Metric" and inst.get("of") in self.flights:
                # L3 (CIRISConstitution, 2026-12-02): a number drawn while a write is pending is what the
                # node answered, or this device's own count of what it has sent, drawn as that. A write's
                # answer carries no number in this model, so only the second can be bound to a write.
                if inst.get("count") != "sent" or inst.get("sent") is not None:
                    raise CardError(
                        f"L4 {card}: {where} is bound to the write in flight `{inst['of']}` and is not "
                        "`count: sent`. A number in a write's progress is this device's own count of what it "
                        "has sent, drawn as sent (never received, stored or delivered); what the node holds "
                        "is drawn from a read, once the node answers")
            elif inst.get("count") is not None:
                raise CardError(f"{card}: {where} has `count:`; only a Metric bound to a write in flight counts what was sent")
            if prim == "StateBlock" or (prim == "Metric" and inst.get("of") not in self.flights):
                if inst.get("of") not in self.reads:
                    raise CardError(f"{card}: {where} is bound to `{inst.get('of')}`, which is not a read")
            if prim == "StateBlock":
                if not inst.get("_states"):
                    raise CardError(f"{card}: {where} declares no states")
                for st in inst["_states"]:
                    if st not in self.reg["states"]:
                        raise CardError(f"{card}: {where} declares state `{st}`, which is not in the registry")
            if (inst.get("of") is not None and inst["of"] not in self.reads and inst["of"] not in self.previews
                    and inst["of"] not in self.flights):
                raise CardError(f"{card}: {where} is drawn from `{inst['of']}`, which is neither a read, "
                                "a preview nor a write in flight")
            if prim == "Metric" and inst.get("sent") is not None and self.kind.get(inst["sent"]) != "carry":
                raise CardError(f"{card}: {where} `sent:` must name a carried value")
            if prim == "Media":
                for need in ("alt", "ai_disclosure"):
                    if not inst.get(need):
                        self.problems.append(f"L10 {card}: {where} declares no `{need}:`")
            if prim == "Action":
                if "enabled" in inst and inst["_enabled"] != ("const", True) and "reason" not in inst:
                    self.problems.append(
                        f"L5 {card}: {where} can be disabled and names no `reason:` "
                        "(a text id, or `null` for one that draws none today)")
                if inst.get("reason") and not _text_exists(str(inst["reason"])):
                    self.problems.append(f"L5 {card}: {where} gives reason `{inst['reason']}`, which is not in en.json")
            for key, effs in self._effects(inst):
                for e in self._walk(effs):
                    kind = _kind(e)
                    arg = e[kind]
                    if kind == "issue":
                        if arg not in self.writes:
                            raise CardError(f"{card}: {where} issues `{arg}`, which is not a write")
                        confirmed = prim == "ConfirmSheet" and key == "confirm"
                        if not confirmed and not (prim == "Action" and key == "effect"):
                            self.problems.append(
                                f"L12 {card}: {where} sends the write `{arg}` from its `{key}:`; a write is sent "
                                "only from a ConfirmSheet's confirm or an Action")
                        elif confirmed and self.writes[arg].get("confirm") in CONFIRM_MODES:
                            self.problems.append(
                                f"L6 {card}: {where} puts a confirm sheet in front of the write `{arg}`, which is "
                                f"confirmed by `{self.writes[arg]['confirm']}` (one confirmation, the one it names)")
                        elif not confirmed and self.writes[arg].get("confirm") is not False and self.writes[arg].get("confirm") not in CONFIRM_MODES:
                            self.problems.append(
                                f"L6 {card}: {where} sends the write `{arg}`, which is confirmed (it widens or has "
                                "no way back), outside a ConfirmSheet's confirm")
                        elif confirmed and self.writes[arg].get("confirm") is False:
                            self.problems.append(
                                f"L6 {card}: {where} puts a confirm in front of the write `{arg}`, which takes one "
                                "step (it narrows and has a way back)")
                    elif kind in ("ask", "reask"):
                        if arg not in self.reads:
                            raise CardError(f"{card}: {where} asks `{arg}`, which is not a read")
                    elif kind == "call":
                        if arg not in self.previews:
                            raise CardError(f"{card}: {where} calls `{arg}`, which is not a preview")
                    elif kind == "open":
                        if arg not in self.sheets:
                            raise CardError(f"{card}: {where} opens `{arg}`, which is not a ConfirmSheet")
                    elif kind == "drop":
                        for n in arg:
                            if (n not in self.reads and n not in self.previews and n not in self.locals
                                    and n not in self.flights):
                                raise CardError(f"{card}: {where} drops `{n}`, which is not declared")
                    elif kind == "set":
                        for var, val in arg.items():
                            if var not in self.locals or str(val).lower() not in self.domain[var]:
                                raise CardError(f"{card}: {where} sets `{var}` to `{val}`")
                            if self.locals[var]["type"] == "text" and str(val) != "blank":
                                raise CardError(f"{card}: {where} sets text `{var}`; an effect may only blank it")
                    elif kind == "toggle":
                        if arg not in self.locals or self.locals[arg]["type"] != "bool":
                            raise CardError(f"{card}: {where} toggles `{arg}`, which is not a bool")
                    elif kind != "leave":
                        raise CardError(f"{card}: {where} has effect `{kind}`; the standard has "
                                        + ", ".join(EFFECTS))
        #: write -> every instance that sends it (a sheet from its confirm, an Action from its effect)
        self.issued_by: dict[str, list[dict]] = {}
        #: write -> the one circle it says it is entered on, on a card that reads the circle it is opened in
        self.entered: dict[str, str] = {}
        #: write -> the `per:` of the row it is entered on, for a write that says `entered_at: item` (registry draft 6)
        self.row_entry: dict[str, str] = {}
        #: write in flight -> the branches its outcome takes; -> its Stop; -> whatever else lets go of it
        self.branches: dict[str, dict] = {}
        self.stops: dict[str, dict] = {}
        self.droppers: dict[str, list[dict]] = {}
        #: local value -> the Fields and Choices that draw it
        self.binders: dict[str, list[dict]] = {}
        for inst in self.instances:
            prim = inst["primitive"]
            if prim in ("Field", "Choice") and inst.get("var") and not inst.get("_free"):
                self.binders.setdefault(inst["var"], []).append(inst)
            shows = inst.get("shows")
            if shows is not None:
                if prim not in ("ConfirmSheet", "Action"):
                    raise CardError(f"{card}: {prim} {inst['id']} has `shows:`; only a ConfirmSheet or an Action sends a write")
                for v in shows:
                    if v not in self.locals:
                        raise CardError(f"{card}: {prim} {inst['id']} shows `{v}`, which is not a local value")
            key = "confirm" if prim == "ConfirmSheet" else "effect" if prim == "Action" else None
            for e in self._walk(inst.get(key)) if key else []:
                if "issue" in e and inst not in self.issued_by.setdefault(e["issue"], []):
                    self.issued_by[e["issue"]].append(inst)
        self._order()
        for name, b in self.previews.items():
            if b.get("refusals") is not None and not any(
                    e.get("call") == name for i in self.instances for _, effs in self._effects(i) for e in self._walk(effs)):
                self.problems.append(f"L9 {card}: preview `{name}` lists `refusals:` and nothing calls it")
        for name, w in self.writes.items():
            for v in list(w.get("sends") or []) + list(w.get("adds") or []):
                if v not in self.locals:
                    raise CardError(f"{card}: write `{name}` sends `{v}`, which is not a local value")
            if not isinstance(w.get("confirm"), bool) and w.get("confirm") not in CONFIRM_MODES:
                raise CardError(f"L6 {card}: write `{name}` does not say `confirm: true`, `confirm: false`, "
                                "`confirm: step` or `confirm: held`")
            self._confirm_mode_static(name, w)
            if "row" not in w:
                raise CardError(f"L6 {card}: write `{name}` names no `row:` (the family and verb of the row it "
                                "lands, or `null` for a write that lands none)")
            extra = set(w) - WRITE_KEYS
            if extra:
                raise CardError(f"{card}: write `{name}` has {sorted(extra)}; a write declares "
                                f"{', '.join(sorted(WRITE_KEYS))} (its scope is the row's: `row: {{family, verb, scope}}`)")
            row = w["row"]
            circles = self.reg["context"]["circle"]

            def scope_values(sc, what, among=tuple(circles)):
                """The scopes a scope can be: one of `among`, the circle the card is opened in, a local the person
                picks, or `item`, the scope of the item of the ItemRow the write is drawn on (registry draft 6), which
                a checker reads as equal to `item` alone. A row is placed at one of the seven values of `cohort_scope`
                (registry draft 8); a surface is a circle, one of the registry's five."""
                if sc == "circle" and "circle" in self.context:
                    return list(circles)
                if sc == ITEM:
                    return [ITEM]
                if sc in self.locals:
                    body = self.locals[sc]
                    vals = [str(v) for v in body.get("values") or []]
                    if body["type"] != "enum" or not vals or any(v not in among for v in vals):
                        raise CardError(f"L6 {card}: write `{name}` takes its {what} from `{sc}`, "
                                        f"whose values are not all among {list(among)}")
                    return vals
                if sc not in among:
                    raise CardError(f"L6 {card}: write `{name}` has {what} `{sc}`, which is neither one of "
                                    f"{list(among)}, the card's context `circle`, nor a local value")
                return [sc]

            if row is None and ("entered_at" in w or "stage" in w):
                raise CardError(f"L6 {card}: write `{name}` puts down no row and names a stage or a surface for one")
            if row is not None:
                if not isinstance(row, dict) or not {"family", "verb"} <= set(row) <= {"family", "verb", "scope", "addressed"}:
                    raise CardError(f"L6 {card}: write `{name}` `row:` must be {{family, verb, scope}} or null "
                                    "(and `addressed: true` where the row is addressed to one recipient)")
                addressed = row.get("addressed", False)
                if not isinstance(addressed, bool):
                    raise CardError(f"L6 {card}: write `{name}` `row.addressed:` must be true or false")
                if addressed and row.get("scope") != "self":
                    raise CardError(f"L6 {card}: write `{name}` signs a row addressed to one recipient and places it at "
                                    f"`{row.get('scope')}`; such a row states `scope: self` (CC 2.1)")
                # The door judges a row at one scope. A row says the scope it is placed at: one circle,
                # the circle the card is opened in, or the local value the person picks it with. A write
                # says the scope of the surface it is entered on with `entered_at:` (L6, registry draft 4).
                places = None
                if "scope" in row:
                    sc = row["scope"]
                    scopes = scope_values(sc, "scope", SCOPES)
                    if addressed and "addressed_as_self" not in BREAKS:
                        # addressed_as_self (registry draft 8): a row addressed to one recipient states `self` and is
                        # placed at that recipient too, so it widens unless it is entered on a surface of that
                        # recipient alone, and no `entered_at` names one. It is read at the recipient, which equals
                        # no surface.
                        scopes = [ADDRESSED]
                    if sc in self.locals and sc not in (w.get("sends") or []):
                        raise CardError(f"L6 {card}: write `{name}` takes its scope from `{sc}` and does not send it")
                    if sc == ITEM and w.get("entered_at") != ITEM:
                        raise CardError(f"L6 {card}: write `{name}` places its row at `item` and is not "
                                        "`entered_at: item`; only a write drawn on a row may place its row there")
                    if "entered_at" in w:
                        su = w["entered_at"]
                        if su in self.locals:
                            # pick_as_entry (registry draft 6): a pick chooses `row.scope`, never `entered_at`.
                            raise CardError(f"L6 {card}: write `{name}` takes the surface it is entered on from `{su}`, "
                                            "a value the person picks (pick_as_entry). A pick chooses the scope a row "
                                            "is placed at and never where a write is entered: `entered_at` is one "
                                            "circle, the context `circle`, or `item`")
                        surfaces = scope_values(su, "surface (`entered_at:`)")
                        if su == ITEM:
                            self._row_entry(name, w)
                        # A scope that follows the surface is the surface's, whatever circle that is.
                        places = ([(v, v) for v in scopes] if su == sc and len(scopes) > 1
                                  else [(a, b) for a in scopes for b in surfaces])
                        if sc in self.locals:
                            # group_ignored (registry draft 6): a pick chooses a scope with its group, so a pick of
                            # the surface's own circle may be another group of it, which widens. Only `self` is one place.
                            places += [(a, f"another group of {b}") for a, b in places if a == b and a != "self"]
                        if len(surfaces) == 1 and "circle" in self.context and su != ITEM:
                            self.entered[name] = surfaces[0]
                    else:
                        places = [(v, None) for v in scopes]
                elif "entered_at" in w:
                    raise CardError(f"L6 {card}: write `{name}` says where it is entered and not the scope its row is placed at")
                if row["family"] not in families():
                    raise CardError(f"L6 {card}: write `{name}` lands a row in `{row['family']}`, "
                                    f"which is not a family in {NAMESPACES.name}")
                if row["verb"] not in self.reg.get("write_verbs", []):
                    raise CardError(f"L6 {card}: write `{name}` has verb `{row['verb']}`, which is not in the registry")
                stage = w.get("stage")
                if stage is not None:
                    known = cc_stages(row["family"], row["verb"])
                    if not known:
                        raise CardError(f"L6 {card}: write `{name}` names stage `{stage}`, and no cell of "
                                        f"`{row['family']}` {row['verb']} in {TRANSITIONS.name} answers by stage")
                    if stage not in known:
                        raise CardError(f"L6 {card}: write `{name}` names stage `{stage}`; {TRANSITIONS.name} has "
                                        f"{sorted(known)} for `{row['family']}` {row['verb']}")
                want, why = cc_confirm(row["family"], row["verb"], places, stage)
                if want is not None and w.get("reach") is not None:
                    # A stop that signs a row (registry draft 7): the cell does not change for a stop, and the law reads
                    # the cell and the placement. A cell that takes one step is a stop that can be undone.
                    want, swhy = stop_confirm(w["reach"], bool(w.get("delay_harms")), undoable=not want)
                    why = f"{why}, a stop: {swhy}"
                at = ("no scope declared" if places is None else
                      f"at scope {sorted({a for a, _ in places})}"
                      + (f", entered on {sorted({b for _, b in places})}" if "entered_at" in w else ""))
                at += f", stage {stage}" if stage is not None else ""
                if want is None:
                    self.problems.append(f"L6 {card}: write `{name}`: {why}")
                elif want != (w["confirm"] is True or w["confirm"] in CONFIRM_MODES):
                    self.problems.append(
                        f"L6 {card}: write `{name}` says `confirm: {str(w['confirm']).lower()}` and CC's table says "
                        f"{str(want).lower()} ({why}, {at})")
            seen = w.get("observed_by")
            if seen is not None and self.kind.get(str(seen)) not in ("read", "carry"):
                raise CardError(f"{card}: write `{name}` is `observed_by: {seen}`, which is neither a read nor a value one carries")
            self._flight(name, w)
            if name not in self.issued_by:
                self.problems.append(f"L9 {card}: write `{name}` is issued by nothing")
            prev = w.get("previewed_by")
            if prev is not None:
                if prev not in self.previews:
                    raise CardError(f"{card}: write `{name}` is previewed by `{prev}`, which is not a preview")
                extra = [v for v in w.get("sends") or [] if v not in self.answers[prev]]
                if extra:
                    self.problems.append(
                        f"L7 {card}: write `{name}` sends {extra}, which its preview `{prev}` does not cover")

    def _row_entry(self, name: str, w: dict) -> None:
        """`entered_at: item` (L6, registry draft 6): a write is entered at the scope of an ItemRow's item only where
        every act that issues it declares one `per:`, an ItemRow and a ScopePill with that `per:` are present wherever
        such an act is (the explorer holds that), and it sends nothing chosen or entered off the row. What the pill
        draws, and that nothing off the row rides along, stay the card's claim (CSD.md §11, item 8)."""
        card = self.card
        carried = list(w.get("sends") or []) + list(w.get("adds") or [])
        if carried:
            self.problems.append(
                f"L6 {card}: write `{name}` says `entered_at: item` and sends {carried} (carried_as_row_entry). A local "
                "belongs to the card and not to a row, so a write entered at its row's scope sends nothing; a value "
                "typed or chosen off the row makes it a write entered on the card's own surface")
        pers = {str(i.get("per")) if i.get("per") else None for i in self.issued_by.get(name, [])}
        if None in pers or len(pers) != 1:
            self.problems.append(
                f"L6 {card}: write `{name}` says `entered_at: item` and the acts that issue it do not all declare one "
                f"`per:` (row_entry_undrawn; they declare {sorted(str(p) for p in pers)})")
            return
        per = pers.pop()
        for prim in ("ItemRow", "ScopePill"):
            if not any(i["primitive"] == prim and str(i.get("per")) == per for i in self.instances):
                self.problems.append(
                    f"L6 {card}: write `{name}` says `entered_at: item` and no {prim} declares `per: {per}` "
                    "(row_entry_undrawn). A row that does not draw its scope is no surface at that scope")
        self.row_entry[name] = per

    def collapsed_reads(self) -> set[str]:
        """Reads whose status nothing observes: they carry no values, are taken over no input (L11), have no `where`,
        and no view, guard, def, preview, write or prose names them. Their status (idle, pending, failed, ok) cannot
        change what any guard, law or other read does, so the explorer and the TLA keep none: `ask:` and `drop:`
        stay in the card (L3 asks for the `ask:`) and change nothing. A bisimulation: forgetting a variable no
        transition guard, no effect and no law reads maps every run onto a run of the reduced model and back."""
        if not COLLAPSE:
            return set()
        key = (frozenset(FORCE_COLLAPSE), COLLAPSE)
        if getattr(self, "_collapsed_key", None) != key:
            out = {r for r, b in self.reads.items()
                   if not (b.get("carries") or b.get("of") or b.get("where")) and not read_mentioned(self.blocks, r)}
            self._collapsed, self._collapsed_key = out | (FORCE_COLLAPSE & set(self.reads)), key
        return self._collapsed

    def collapse_problems(self) -> list[str]:
        """The reduction's own check: a collapsed read must really be unobserved, or the explorer sees less."""
        seen = self._observed_names()
        return [f"L9 {self.card}: the read `{r}` is not tracked (nothing may observe it) and something does: "
                f"{'it carries or is taken over values' if (self.reads[r].get('carries') or self.reads[r].get('of') or self.reads[r].get('where')) else 'a parsed guard, a view instance or a write names it'}"
                for r in sorted(self.collapsed_reads())
                if (self.reads[r].get("carries") or self.reads[r].get("of") or self.reads[r].get("where")
                    or r in seen or read_mentioned(self.blocks, r))]

    @staticmethod
    def drawn_line(inst: dict) -> bool:
        """An instance whose `present:` only decides what is drawn: no control (`CONTROLS`), and no effect of its own."""
        return inst.get("primitive") not in CONTROLS and not any(inst.get(k) for k in _EFFECT_KEYS)

    def display_facets(self) -> set[str]:
        """Carried values (`read.carry`) that only decide what a line draws: nothing but the `present:` of a drawn line
        (a view instance that is no control and has no effect) and the `where:` of their own read names them, directly
        or through a def (`facet_mentioned`). No act, field, sheet, effect, `enabled`, `while`, `states`, `shown`,
        `lives_while`, `terminal` or write reads one, and only an answer of its read sets it (a `drop` or an `ask`
        forgets it). So the reachable states are exactly the flow's states, each with every value of these the read's
        `where:` allows beside its other carries: the explorer stores the flow, and checks every law in every one of
        those combinations (FSD/CSD5.md §7.4). The TLA module and the count are the whole model's."""
        if not FACETS:
            return set()
        key = (frozenset(FORCE_FACETS), FACETS)
        if getattr(self, "_facets_key", None) != key:
            lines = {str(i.get("id")) for i in (self.blocks.get("view") or {}).get("instances") or []
                     if isinstance(i, dict) and self.drawn_line(i)}
            carried = {f"{r}.{c}" for r, b in self.reads.items() for c in (b.get("carries") or {})}
            out = {f"{r}.{c}" for r, b in self.reads.items() for c in (b.get("carries") or {})
                   if not facet_mentioned(self.blocks, r, c, lines)}
            self._facets, self._facets_key = out | (FORCE_FACETS & carried), key
        return self._facets

    def facet_problems(self) -> list[str]:
        """The reduction's own check, walked from the PARSED model (defs inlined) and not from the text
        `facet_mentioned` scanned: a display-only facet must be named by no compiled guard but a drawn line's
        `present:` and its own read's `where:`, and be no Metric's `sent:` nor a write's `observed_by:`."""
        facets = self.display_facets()
        if not facets:
            return []
        seen: dict[str, str] = {}

        def look(tree, where, own=None):
            for n in sorted(guard_names(tree)) if tree is not None else ():
                if n in facets and n.split(".")[0] != own:
                    seen.setdefault(n, where)
        for name, body in self.locals.items():
            look(body.get("_lives"), f"the `lives_while:` of local `{name}`")
        for name, body in self.previews.items():
            look(body.get("_lives"), f"the `lives_while:` of preview `{name}`")
        for r, body in self.reads.items():
            for w in body.get("_where") or []:
                look(w, f"the `where:` of read `{r}`", own=r)
        look(self.terminal, "`terminal:`")
        for inst in self.instances:
            where = f"{inst['primitive']} {inst['id']}"
            if not self.drawn_line(inst):
                look(inst.get("_present"), f"the `present:` of {where}")
            for key in ("_enabled", "_while", "_shown"):
                look(inst.get(key), f"the `{key[1:]}:` of {where}")
            for st, g in (inst.get("_states") or {}).items():
                look(g, f"state `{st}` of {where}")
            if str(inst.get("sent")) in facets:
                seen.setdefault(str(inst["sent"]), f"the `sent:` of {where}")
        for name, w in self.writes.items():
            if str(w.get("observed_by")) in facets:
                seen.setdefault(str(w["observed_by"]), f"the `observed_by:` of write `{name}`")
        return [f"Facets {self.card}: the carried value `{n}` is explored apart from the flow (only a drawn line's "
                f"`present:` and its read's `where:` may name it), and {where} names it" for n, where in sorted(seen.items())]

    def _observed_names(self) -> set[str]:
        """Every name the PARSED model reads: the names of each compiled guard (defs inlined), what an instance is
        `of`, `var` or `shows`, and what a write sends or is previewed by. Walked from the model, not from the text,
        so it does not share a blind spot with `read_mentioned`."""
        trees = [b.get("_lives") for b in list(self.locals.values()) + list(self.previews.values())]
        trees += [w for b in self.reads.values() for w in b.get("_where") or []]
        for inst in self.instances:
            trees += [inst.get("_present"), inst.get("_enabled"), inst.get("_while"), inst.get("_shown")]
            trees += list((inst.get("_states") or {}).values())
        names = {n.split(".")[0] for t in trees if t is not None for n in guard_names(t)}
        for inst in self.instances:
            for key in ("of", "var"):
                if inst.get(key):
                    names.add(str(inst[key]))
            names |= {str(x) for x in inst.get("shows") or []}
        for w in self.writes.values():
            names |= {str(x) for x in list(w.get("sends") or []) + list(w.get("adds") or [])}
            if w.get("previewed_by"):
                names.add(str(w["previewed_by"]))
        for b in self.previews.values():
            names |= {str(x) for x in b.get("covers") or []}
        return names

    def _flight(self, name: str, w: dict) -> None:
        """A write in flight (registry draft 4: `write_outcomes`, L3, L6, L12, L13), on the card's structure."""
        card = self.card
        if name not in self.flights:
            if "stop" in w:
                raise CardError(f"L13 {card}: write `{name}` has a Stop and is not `in_flight: true`")
            return
        # One outcome is kept per write, not who started it: every sender gives it the same branches.
        found = []
        for inst in self.instances:
            for _, effs in self._effects(inst):
                for e in self._walk(effs):
                    if e.get("issue") == name:
                        found.append({**{b: e[b] for b in BRANCHES if b in e},
                                      **{k: e[k] for k in ("_ok_kinds", "_refused_kinds") if k in e}})
                        for b in BRANCHES:
                            for inner in self._walk(e.get(b)):
                                if "issue" in inner:
                                    self.problems.append(
                                        f"L12 {card}: `{inner['issue']}` is sent when the write in flight `{name}` "
                                        "is answered. A write is sent at a press, with what was drawn then")
        if any(f != found[0] for f in found[1:]):
            raise CardError(f"{card}: the write in flight `{name}` is started from more than one place with "
                            "different branches; the model keeps one outcome for it, so they must be the same")
        br = found[0] if found else {}
        self.branches[name] = br
        if "on_refused" in br and (br["on_refused"] or []) == (br.get("on_fail") or []):
            self.problems.append(
                f"L3 {card}: the write in flight `{name}` draws no answer (`on_fail`) exactly as it draws a "
                "refusal (`on_refused`); `failed` is never drawn as a refusal")
        stop = w.get("stop")
        stopper = None
        if stop is not None:
            if not isinstance(stop, dict) or "by" not in stop or set(stop) - {"by", "leaves"}:
                raise CardError(f"L13 {card}: write `{name}` `stop:` must be {{by, leaves}}")
            stopper = next((i for i in self.instances if i["id"] == stop["by"] and i["primitive"] == "Action"), None)
            if stopper is None:
                raise CardError(f"L13 {card}: the Stop of `{name}` is `{stop['by']}`, which is not an Action")
            self.stops[name] = stopper
            if not any(_kind(e) == "drop" and name in e["drop"] for e in stopper.get("effect") or []):
                self.problems.append(
                    f"L13 {card}: Action {stopper['id']} is the Stop of `{name}` and does not end it in its own "
                    f"step (`drop: [{name}]` in its effect). Stop takes one step, with no confirm in front")
            leaves = stop.get("leaves")
            if leaves is None:
                self.problems.append(
                    f"L13 {card}: write `{name}` does not say what its Stop leaves (`leaves:` nothing, remain, "
                    "or the withdraw that follows)")
            elif isinstance(leaves, dict):
                back = self.writes.get(leaves.get("withdraw")) if set(leaves) == {"withdraw"} else None
                if (not back or not back.get("row") or not w.get("row")
                        or back["row"].get("family") != w["row"]["family"]
                        or back["row"].get("verb") not in ("withdraw", "recant")):
                    raise CardError(f"L13 {card}: the Stop of `{name}` leaves {leaves!r}; the withdraw that follows "
                                    "is a write of this card that withdraws or recants a row of the same family")
            elif leaves not in STOP_LEAVES:
                raise CardError(f"L13 {card}: the Stop of `{name}` leaves `{leaves}`; it is one of "
                                f"{', '.join(STOP_LEAVES)} or {{withdraw: <write>}}")
            elif leaves == "remain" and not w.get("row"):
                raise CardError(f"L13 {card}: write `{name}` puts down no row, so its Stop leaves none to remain")
        self.droppers[name] = [
            inst for inst in self.instances if inst is not stopper
            and any(_kind(e) == "drop" and name in e["drop"] for _, effs in self._effects(inst) for e in self._walk(effs))]

    def debts(self) -> list[str]:
        """Actions that can be disabled and draw no reason today (L5, counted)."""
        return sorted(i["id"] for i in self.instances
                      if i["primitive"] == "Action" and "reason" in i and i["reason"] is None
                      and i["_enabled"] != ("const", True))


_EN: dict | None = None


def _text_exists(key: str) -> bool:
    global _EN
    if _EN is None:
        _EN = json.loads(EN_JSON.read_text(encoding="utf-8")) if EN_JSON.exists() else {}
    node = _EN
    for part in key.split("."):
        if not isinstance(node, dict) or part not in node:
            return False
        node = node[part]
    return isinstance(node, str)


# ─── independent parts ───────────────────────────────────────────────────────

#: Budget for the states of ONE part (a card with no `csd:parts` is only reported when it is over).
PART_BUDGET = 300_000
#: Keys whose text is a name or a sentence, not a reference to an input, instance or act.
PARTS_SKIP = frozenset({"id", "primitive", "was", "was_why", "prefix", "alt", "ai_disclosure", "via", "reason",
                        "per", "stage", "slots"})
_WORD = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")


GUARD_KEYS = frozenset({"present", "enabled", "while", "shown", "lives_while", "where"})


def _guard_words(src) -> set[str]:
    """The names a guard text asks about (not the values it compares them with)."""
    if src is None or isinstance(src, bool):
        return set()
    try:
        return {n.split(".")[0] for n in guard_names(parse_guard(src))}
    except (CardError, ValueError, KeyError, IndexError, TypeError):
        return set(_WORD.findall(str(src)))


def _sheet_values(src) -> set[str]:
    """The sheets a guard compares the one `sheet` slot with."""
    def walk(t):
        if t[0] in ("and", "or"):
            return walk(t[1]) | walk(t[2])
        if t[0] == "not":
            return walk(t[1])
        if t[0] in ("eq", "ne") and t[1] == "sheet":
            return {t[2]}
        if t[0] == "in" and t[1] == "sheet":
            return set(t[2])
        return set()
    try:
        return walk(parse_guard(src)) - {"none"}
    except (CardError, ValueError, KeyError, IndexError, TypeError):
        return set()


def _words(obj, under=None):
    """References in a block fragment, as (namespace, name): `i` an input, `v` a view instance or act. A guard's
    names and the words of an effect or a list are inputs; `open:` and a stop's `by:` name an instance and `of:`
    either. Not the values a guard compares with, the values a `set:` gives, the keys of `states:`, or prose."""
    if isinstance(obj, str):
        yield from (("i", w) for w in _WORD.findall(obj))
    elif isinstance(obj, dict):
        for k, v in obj.items():
            if k in PARTS_SKIP:
                continue
            if k in GUARD_KEYS:
                for g in (v if isinstance(v, (list, tuple)) else [v]):
                    yield from (("i", w) for w in _guard_words(g))
                    yield from (("v", w) for w in _sheet_values(g))
            elif k == "states" and isinstance(v, dict):
                for g in v.values():
                    yield from (("i", w) for w in _guard_words(g))
            elif k == "set" and isinstance(v, dict):
                yield from (("i", str(x)) for x in v)
            elif k == "open" or (k == "by" and under == "stop"):
                yield from (("v", w) for w in _WORD.findall(str(v)))
                if k == "open":
                    yield ("i", "sheet")
            elif k == "of":
                for w in _WORD.findall(" ".join(str(x) for x in (v if isinstance(v, (list, tuple)) else [v]))):
                    yield ("i", w)
                    yield ("v", w)
            else:
                yield from _words(v, k)
    elif isinstance(obj, (list, tuple)):
        for v in obj:
            yield from _words(v, under)


def _changes(obj) -> set[str]:
    """The inputs a block fragment sets, toggles, asks, calls or drops: what it changes when it runs."""
    out: set[str] = set()
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k == "set" and isinstance(v, dict):
                out |= {str(x) for x in v}
            elif k in ("toggle", "ask", "reask", "call") and isinstance(v, str):
                out.add(v)
            elif k == "drop":
                out |= {str(x) for x in (v if isinstance(v, (list, tuple)) else [v])}
            if k not in PARTS_SKIP:
                out |= _changes(v)
    elif isinstance(obj, (list, tuple)):
        for v in obj:
            out |= _changes(v)
    return out


def _asks(obj) -> set[str]:
    """The reads a block fragment asks."""
    out: set[str] = set()
    if isinstance(obj, dict):
        for k, v in obj.items():
            if k in ("ask", "reask") and isinstance(v, str):
                out.add(v)
            if k not in PARTS_SKIP:
                out |= _asks(v)
    elif isinstance(obj, (list, tuple)):
        for v in obj:
            out |= _asks(v)
    return out


def part_elements(m: "Model") -> dict:
    """Every declared thing of the card as an element `(ns, name)` with the elements it refers to. `ns` is `i`
    for an input (context, local, read, preview, write) and `v` for a view instance or act: a name may be both.
    A reference is any word of the element's guards and effects that names an element; a def is expanded.
    Over-reads on purpose: a word that only looks like a name makes two parts share, which fails loudly."""
    b = m.blocks
    inp = b.get("inputs") or {}
    defs = {str(k): str(v) for k, v in (inp.get("defs") or {}).items()}
    els: dict[tuple, dict] = {}

    def add(ns, name, kind, *frags):
        e = els.setdefault((ns, str(name)), {"kind": set(), "words": set()})
        e["kind"].add(kind)
        for f in frags:
            e["words"].update(_words(f))

    for c in inp.get("context") or []:
        add("i", c, "context")
    for n, body in (inp.get("local") or {}).items():
        add("i", n, "local", {"lives_while": (body or {}).get("lives_while")})
    for n, body in (inp.get("reads") or {}).items():
        add("i", n, "read", {"where": (body or {}).get("where"), "covers": (body or {}).get("of")})
    for n, body in (inp.get("previews") or {}).items():
        add("i", n, "preview", {"covers": (body or {}).get("covers"), "lives_while": (body or {}).get("lives_while")})
    for n, body in (inp.get("writes") or {}).items():
        add("i", n, "write", body or {})
    for raw in (b.get("view") or {}).get("instances") or []:
        add("v", raw.get("id"), raw.get("primitive", "?"), raw)
    for raw in (b.get("acts") or {}).get("acts") or []:
        add("v", raw.get("id"), "Action", raw)
    def expand(words, seen=()):
        out = set()
        for ns, w in words:
            if ns == "i" and w in defs and w not in seen:
                out |= expand({("i", x) for x in _guard_words(defs[w])}, seen + (w,))
            out.add((ns, w))
        return out
    for n, body in (inp.get("writes") or {}).items():             # a write is sent with what its binders draw (L12)
        sent = {str(x) for x in ((body or {}).get("sends") or []) + ((body or {}).get("adds") or [])}
        for raw in (b.get("view") or {}).get("instances") or []:
            if raw.get("primitive") in ("Field", "Choice") and str(raw.get("var")) in sent:
                els[("i", n)]["words"].add(("v", str(raw["id"])))
        if (body or {}).get("entered_at") and "circle" in (inp.get("context") or []):
            els[("i", n)]["words"].add(("i", "circle"))               # L6 reads the circle by its name
    if any(("i", "sheet") in e["words"] for e in els.values()):
        els[("i", "sheet")] = {"kind": {"sheet"}, "words": set()}   # the one open-sheet slot is a variable too
    for k, e in els.items():
        e["refs"] = {t for t in expand(e["words"]) if t in els} - {k}
    raws = {("v", str(r.get("id"))): r for r in list((b.get("view") or {}).get("instances") or [])
            + list((b.get("acts") or {}).get("acts") or [])}
    for k, e in els.items():
        r = raws.get(k)
        e["changes"] = (_changes(r) | ({str(r["var"])} if r.get("primitive") in ("Field", "Choice") and r.get("var")
                                       else set())) if r else set()
        e["asks"] = _asks(r) if r else set()
    return els


def parse_parts(m: "Model") -> tuple[dict, set, list[str]]:
    """(parts {name: {(ns, name)}}, crossings {input name}, problems of shape) from the card's `csd:parts`."""
    d, probs, card = m.parts_decl, [], m.card
    if not isinstance(d, dict) or not isinstance(d.get("parts"), dict) or not d["parts"]:
        return {}, set(), [f"Parts {card}: `csd:parts` needs `parts:`, a map of part id to `inputs:` and `instances:` lists"]
    crossings = set()
    for c in d.get("crossings") or []:
        crossings.add(str(c))
    parts: dict[str, set] = {}
    for pid, body in d["parts"].items():
        if not IDENT.match(str(pid)):
            probs.append(f"Parts {card}: part id `{pid}` is not a lower-case id")
            continue
        if not isinstance(body, dict):
            probs.append(f"Parts {card}: part `{pid}` must be a map with `inputs:` and `instances:`")
            continue
        bad = sorted(set(body) - {"inputs", "instances"})
        if bad:
            probs.append(f"Parts {card}: part `{pid}` has `{bad[0]}`; a part has `inputs:` and `instances:` only")
        parts[str(pid)] = ({("i", str(x)) for x in body.get("inputs") or []} |
                           {("v", str(x)) for x in body.get("instances") or []})
    return parts, crossings, probs


def check_parts(m: "Model") -> list[str]:
    """The soundness check. Parts are explored on their own, which is only the whole card if nothing a part
    holds is read or changed by another except through a declared crossing. Fails when: an element is in no
    part, or in two and is not a crossing; an element refers to one that is in another part; a crossing is
    not listed in a part that reads it; a crossing is not a local, a context key or a read. A crossing's own
    guards (`lives_while`, `where`) are references like any other, so every name they use must be in each part
    that lists it, which makes the rule that resets it the same in each. The one open-sheet slot is an input too:
    `sheet` is in exactly one part, with everything that opens a sheet or guards on it. A write refers to the Fields
    and Choices that draw what it sends, and to `circle` when it says where it is entered. An answer taken over a
    local crossing is held in the part of every element that changes that local. Every part sees a crossing take every value in every order: a local is edited freely, a
    read is asked, answered and dropped freely (two Actions added to the part)."""
    card = m.card
    parts, crossings, probs = parse_parts(m)
    els = part_elements(m)
    for pid, mem in parts.items():
        for k in sorted(mem):
            if k not in els:
                probs.append(f"Parts {card}: part `{pid}` lists {'input' if k[0] == 'i' else 'instance'} `{k[1]}`, "
                             "which the card does not declare")
    owner: dict[tuple, list[str]] = {}
    for pid, mem in parts.items():
        for k in mem:
            owner.setdefault(k, []).append(pid)
    for c in sorted(crossings):
        k = ("i", c)
        if k not in els or not els[k]["kind"] <= {"local", "context", "read"}:
            probs.append(f"Parts {card}: crossing `{c}` is not a local, a context key or a read of the card")
            continue
    for k in sorted(els):
        label = f"{'input' if k[0] == 'i' else 'instance'} `{k[1]}`"
        got = owner.get(k, [])
        is_cross = k[0] == "i" and k[1] in crossings
        if not got:
            probs.append(f"Parts {card}: {label} is in no part")
        elif len(got) > 1 and not is_cross:
            probs.append(f"Parts {card}: {label} is listed in parts `{got[0]}` and `{got[1]}` and is not a declared "
                         "crossing; keep it in one part")
    inp = m.blocks.get("inputs") or {}
    over = {a: set((body or {}).get("of") or []) for a, body in (inp.get("reads") or {}).items()}
    over.update({a: set((body or {}).get("covers") or []) for a, body in (inp.get("previews") or {}).items()})
    for c in sorted(crossings & set(inp.get("local") or {})):
        for a in sorted(a for a, cov in over.items() if c in cov):
            for k in sorted(els):
                if c in els[k].get("changes", ()) and k != ("i", a):
                    for pid in owner.get(k, []):
                        if ("i", a) not in parts[pid]:
                            probs.append(f"Parts {card}: crossing `{c}` is changed by {'input' if k[0] == 'i' else 'instance'} "
                                         f"`{k[1]}` in part `{pid}`, which does not hold `{a}`, the answer taken over it: "
                                         "the answer would be held after the input changed (L11); list it there")
    seen_pair: set = set()
    for pid, mem in parts.items():
        for k in sorted(mem):
            for r in sorted(els.get(k, {}).get("refs", ())):
                if r in mem or (pid, r) in seen_pair:
                    continue
                seen_pair.add((pid, r))
                rl = f"{'input' if r[0] == 'i' else 'instance'} `{r[1]}`"
                kl = f"{'input' if k[0] == 'i' else 'instance'} `{k[1]}`"
                if r[0] == "i" and r[1] in crossings:
                    probs.append(f"Parts {card}: crossing `{r[1]}` is omitted from part `{pid}`, whose {kl} reads it")
                elif owner.get(r):
                    probs.append(f"Parts {card}: part `{pid}`'s {kl} refers to {rl}, which is in part `{owner[r][0]}`: "
                                 "the parts share it; declare it a crossing or move one of them")
                else:
                    probs.append(f"Parts {card}: part `{pid}`'s {kl} refers to {rl}, which is in no part")
    return probs


def slice_blocks(m: "Model", pid: str, mem: set, crossings: set, free: bool = True) -> dict:
    """The card's blocks cut down to one part. A crossing something outside the part changes gets a free step (a
    free editor for a local, a free ask and drop for a read), so the part sees it change at any time. The free
    steps are marked `_free`: they are no binder of the value (L12), and L9 never counts a state only they reach."""
    b = copy.deepcopy(m.blocks)
    inp = b.get("inputs") or {}
    names = {k[1] for k in mem if k[0] == "i"}
    insts = {k[1] for k in mem if k[0] == "v"}
    inp["context"] = [c for c in inp.get("context") or [] if c in names]
    for key in ("local", "reads", "previews", "writes"):
        if key in inp:
            inp[key] = {n: v for n, v in (inp[key] or {}).items() if n in names}
    if inp.get("defs"):
        every = {k[1] for k in part_elements(m) if k[0] == "i"}
        dsrc = {str(k): str(v) for k, v in inp["defs"].items()}

        def reach(word, seen=()):
            out = set()
            for w in _guard_words(dsrc[word]):
                out |= reach(w, seen + (word,)) if w in dsrc and w not in seen else ({w} & every)
            return out
        inp["defs"] = {dn: src for dn, src in inp["defs"].items() if reach(str(dn)) <= names}
    if "view" in b:
        b["view"]["instances"] = [i for i in b["view"].get("instances") or [] if i.get("id") in insts]
    if "acts" in b:
        b["acts"]["acts"] = [i for i in b["acts"].get("acts") or [] if i.get("id") in insts]
    for group, key in (("view", "instances"), ("acts", "acts")):
        for i in (b.get(group) or {}).get(key) or []:
            # L15: an order between two instances of different parts is not a part's to explore. The whole card holds
            # that it is well formed (`Model._order`); the parts are independent, so each instance's own L9 says that
            # a state draws it, and the two are drawn together wherever both are.
            if i.get("before") is not None and i["before"] not in insts:
                i.pop("before")
    els = part_elements(m)
    for c in sorted(crossings & names):
        outside = any(c in e.get("changes", ()) and k not in mem for k, e in els.items())
        if not outside:
            continue
        if c in (inp.get("reads") or {}):
            acts = b.setdefault("acts", {}).setdefault("acts", [])
            # Another part really asks it: the node's answer is not another part's input, so the ask is no free
            # step for L9 and stays when the free steps are taken away.
            really = any(c in e.get("asks", ()) and k not in mem for k, e in els.items())
            if really or free:
                acts.append({"id": f"free_ask_{c}", "effect": [{"ask": c}], **({} if really and not free else {"_free": True})})
                if c in m.reasked:
                    # another part asks it again (registry draft 8): the part sees it asked again at any time too
                    acts.append({"id": f"free_reask_{c}", "effect": [{"reask": c}],
                                 **({} if really and not free else {"_free": True})})
            if free:
                acts.append({"id": f"free_drop_{c}", "effect": [{"drop": [c]}], "_free": True})
        if free and c in (inp.get("local") or {}):
            typ = inp["local"][c].get("type")
            b.setdefault("view", {}).setdefault("instances", []).append(
                {"id": f"free_{c}", "primitive": "Field" if typ == "text" else "Choice", "var": c, "_free": True})
    return b


def explore_parts(m: "Model") -> tuple[list[str], list]:
    """(problems, runs): every part explored alone, every law checked in it. `m.parts_run` keeps the runs."""
    parts, crossings, _ = parse_parts(m)
    problems, runs = [], []
    for pid in sorted(parts):
        pm = Model(m.card, slice_blocks(m, pid, parts[pid], crossings), m.reg)
        pm.tla_name = f"{m.card.replace('-', '')}_{pid}"
        ex = Explorer(pm)
        n = ex.explore()
        runs.append((pid, pm, ex, n))
        problems += [p for p in pm.problems if p not in m.problems]
        for msg, st in ex.violations.items():
            steps = ex.trace(st)
            first, _, rest = msg.partition("\n")
            problems.append(f"{first} (part `{pid}`)" + (("\n" + rest) if rest else "") +
                            "\n      reached by: " + (" -> ".join(steps) if steps else "(the first state)"))
        problems += [f"{x} (part `{pid}`)" for x in pm.collapse_problems() + pm.facet_problems()]
        dead = ex.unreachable()
        problems += [f"{p} (part `{pid}`)" for p in dead]
        if any(i.get("_free") for i in pm.instances):
            try:                                  # L9 is "somewhere reached": a free step may not be the only way there
                bare = Model(m.card, slice_blocks(m, pid, parts[pid], crossings, free=False), m.reg)
                bex = Explorer(bare)
                bex.explore()
                for u in bex.unreachable():
                    if u not in dead:
                        problems.append(f"{u} without a free step, in part `{pid}`: it is reached there only through the "
                                        "free change standing for another part's; list the elements that change that "
                                        "crossing in this part, or drop the split")
            except CardError:
                pass
        if n > PART_BUDGET:
            problems.append(f"Parts {m.card}: part `{pid}` has {n} states, over the budget of {PART_BUDGET} for one "
                            "part; split it further")
    m.parts_run = runs
    return problems, runs


def parts_summary(runs: list) -> tuple[int, int, int]:
    """(sum of the parts' states, their product, the largest)."""
    ns = [n for *_, n in runs]
    prod = 1
    for n in ns:
        prod *= n
    return sum(ns), prod, max(ns)


def derive_parts(m: "Model") -> tuple[dict, list[str], list[str]]:
    """The finest partition that is sound: cut every local, context key and read, take the components of what is left, and
    name as crossings the cut inputs that more than one component reads. ({part: members}, crossings)."""
    els = part_elements(m)
    # Only an input nothing changes is cut (a context key, a local no editor or effect sets): a part that sees it
    # change through a free step could reach states the whole cannot (L9), and a read asked elsewhere is the same.
    cut = {k for k, e in els.items()
           if k[0] == "i" and e["kind"] <= {"local", "context"}
           and not any(k[1] in o.get("changes", ()) for o in els.values())}
    inp = m.blocks.get("inputs") or {}
    for body in list((inp.get("reads") or {}).values()):      # what an answer is taken over is changed where it is held
        cut -= {("i", str(x)) for x in (body or {}).get("of") or []}
    for body in list((inp.get("previews") or {}).values()):
        cut -= {("i", str(x)) for x in (body or {}).get("covers") or []}
    while True:                                   # a cut input listed in two parts takes what it refers to along
        bad = {k for k in cut if any(r not in cut for r in els[k]["refs"])}
        if not bad:
            break
        cut -= bad
    parent = {k: k for k in els if k not in cut}

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x
    for k, e in els.items():
        if k in cut:
            continue
        for r in e["refs"]:
            if r not in cut:
                parent[find(k)] = find(r)
    comps: dict[tuple, set] = {}
    for k in parent:
        comps.setdefault(find(k), set()).add(k)
    notes: list[str] = []
    # components that hold no input of their own (lines of text) go together when they read the same crossings:
    # that adds no state to the part
    bare: dict[frozenset, tuple] = {}
    for r, mem in sorted(comps.items()):
        if not any(k[0] == "i" for k in mem):
            key = frozenset(x for k in mem for x in els[k]["refs"] if x in cut)
            if key in bare:
                comps[bare[key]] |= comps.pop(r)
            else:
                bare[key] = r
    static = bare.get(frozenset())
    readers: dict[tuple, set] = {}
    for ci, (root, mem) in enumerate(sorted(comps.items(), key=lambda kv: -len(kv[1]))):
        for k in mem:
            for r in els[k]["refs"]:
                if r in cut:
                    readers.setdefault(r, set()).add(root)
    out: dict[str, set] = {}
    for i, (root, mem) in enumerate(sorted(comps.items(), key=lambda kv: (-len(kv[1]), sorted(kv[1])))):
        mem = set(mem)
        todo = [r for k in mem for r in els[k]["refs"] if r in cut]
        while todo:                               # a cut input brings the cut inputs it is taken over
            r = todo.pop()
            if r not in mem:
                mem.add(r)
                todo.extend(x for x in els[r]["refs"] if x in cut)
        pick = [k[1] for k in sorted(mem) if k[0] == "i" and els[k]["kind"] & {"write", "read"}] or \
               [k[1] for k in sorted(mem) if k[0] == "v"]
        name = ("static" if root == static else (pick[0] if pick else None)) or f"part_{i + 1}"
        name = name if IDENT.match(name) else f"part_{i + 1}"
        out[name if name not in out else f"{name}_{i + 1}"] = mem
    # a cut input nobody reads goes with the largest part
    stray = {k for k in cut if not readers.get(k) and not any(k in mm for mm in out.values())}
    if stray and out:
        out[next(iter(out))] |= stray
    crossings = sorted(k[1] for k in cut if sum(k in mm for mm in out.values()) > 1)
    return out, crossings, notes


def _count(m: "Model", pid: str, mem: set, crossings: set, cap: int = 400_000):
    """States of one part explored alone, or None when it is over `cap` or does not explore."""
    kept = globals()["MAX_STATES"]
    globals()["MAX_STATES"] = cap
    try:
        pm = Model(m.card, slice_blocks(m, pid, mem, crossings), m.reg)
        return Explorer(pm).explore()
    except CardError:
        return None
    finally:
        globals()["MAX_STATES"] = kept


MERGE_LIMIT = 20_000


def show_parts(card_id: str) -> int:
    """Derive the independent parts of one card, merge the small ones back (two parts whose states multiply to no
    more than MERGE_LIMIT cost nothing together), and print the `csd:parts` block."""
    reg = load_registry()
    path = Path(card_id) if card_id.endswith(".md") else next((p for p in csd5_cards() if p.name.startswith(card_id)), None)
    if path is None or not path.exists():
        print(f"no CSD/5 card matches {card_id}")
        return 1
    m, why = load_model(path, reg)
    if m is None:
        print(f"FAIL {why}")
        return 1
    parts, crossings, notes = derive_parts(m)
    for note in notes:
        print(f"note: {note}")
    if len(parts) < 2:
        print(f"{m.card}: the card has no independent parts (one component after cutting locals, context keys and reads)")
        return 0
    els = part_elements(m)
    cut = {("i", c) for c in crossings} | {k for mem in parts.values() for k in mem if k[0] == "i" and k not in
                                            {kk for kk, e in els.items() if e["kind"] - {"local", "context", "read"}}}
    counts = {pid: _count(m, pid, mem, {k[1] for k in cut}) for pid, mem in parts.items()}
    while True:                                   # merge the cheapest pair while it stays small
        best = None
        for a, b in itertools.combinations(sorted(parts), 2):
            if counts[a] and counts[b] and counts[a] * counts[b] <= MERGE_LIMIT and (best is None or counts[a] * counts[b] < best[0]):
                best = (counts[a] * counts[b], a, b)
        if best is None:
            break
        _, a, b = best
        parts[a] = parts[a] | parts.pop(b)
        counts[a] = _count(m, a, parts[a], {k[1] for k in cut})
        counts.pop(b)
        if counts[a] is None or counts[a] > best[0]:
            counts[a] = counts[a] or 10 ** 9
    readers = {}
    for pid, mem in parts.items():
        for k in mem:
            if k in cut:
                readers.setdefault(k, set()).add(pid)
    crossings = sorted(k[1] for k, rs in readers.items() if len(rs) > 1)
    print(f"{m.card}: {len(parts)} independent parts, crossings: {crossings or 'none'}")
    decl = {"crossings": crossings, "parts": {}}
    for pid, mem in sorted(parts.items(), key=lambda kv: -(counts[kv[0]] or 10 ** 9)):
        decl["parts"][pid] = {"inputs": sorted(k[1] for k in mem if k[0] == "i"),
                              "instances": sorted(k[1] for k in mem if k[0] == "v")}
        n = counts[pid]
        print(f"  part `{pid}`: {len(decl['parts'][pid]['inputs'])} inputs, {len(decl['parts'][pid]['instances'])} "
              f"instances, {n if n is not None and n < 10 ** 9 else 'over 400000 or does not explore alone'} states")
    ns = [n for n in counts.values() if n and n < 10 ** 9]
    if ns and len(ns) == len(counts):
        prod = 1
        for n in ns:
            prod *= n
        print(f"  sum {sum(ns)}, product {prod}, largest {max(ns)} (budget {PART_BUDGET})")
    print("\n```yaml csd:parts")
    print(yaml.safe_dump(decl, sort_keys=False, default_flow_style=None, width=120).rstrip())
    print("```")
    return 0


def where_groups(m: "Model") -> list[tuple[str, list[str]]]:
    """The card's inputs as groups of slots, every slot in exactly one: each context key, each local, each read with
    its carries (and the values it was taken over), each preview (likewise), each write in flight, and the open sheet."""
    out = [(f"context `{c}`", [c]) for c in m.context] + [(f"local `{n}`", [n]) for n in m.locals]
    for r, b in m.reads.items():
        out.append((f"read `{r}`", [r] + [f"{r}.{c}" for c in (b.get("carries") or {})]
                    + [f"{r}@{v}" for v in m.answers.get(r, [])]))
    out += [(f"preview `{p}`", [p] + [f"{p}@{v}" for v in m.answers.get(p, [])]) for p in m.previews]
    out += [(f"write in flight `{w}`", [w]) for w in m.flights] + [("the open sheet", ["sheet"])]
    if sorted(s for _, g in out for s in g) != sorted(m.slots):
        raise CardError(f"{m.card}: the groups of `--where` do not cover each slot once; a new kind of input needs one")
    return out


def where_table(m: "Model", ex: "Explorer") -> tuple[int, int, list[dict]]:
    """Where an explored card's states go: (states, stored, one row per group of `where_groups`, then one per read's
    display-only facets). A row says how many distinct values the group takes (`own`), how many states are left when
    it is projected out (`left`; `left_stored` of those the explorer would store) and the ratio (`times`). Computed
    from the stored states, each weighted by the facet values it stands for (`Explorer.variants`), so it is exact.
    It empties `ex.parent`: each stored state is kept as bytes, in group order, so a group is one slice."""
    groups = where_groups(m)
    order = [ex.ix[x] for _, g in groups for x in g]
    spans, at = [], 0
    for label, g in groups:
        spans.append((label, at, at + len(g), [ex.ix[x] for x in g]))
        at += len(g)
    values = sorted({v for vals in m.domain.values() for v in vals} | {"-", "same", "diff", "blank"})
    if len(values) > 255:
        raise CardError(f"{m.card}: more than 255 distinct values; `--where` packs one value in a byte")
    code = {v: i for i, v in enumerate(values)}
    fr = ex.facet_reads
    shared: dict[tuple, tuple] = {}
    enc, fac = [], []
    answered = [set() for _ in fr]              # per facet read: the values of its other carries it is answered with
    unanswered = [False for _ in fr]
    for s in ex.parent:
        enc.append(bytes([code[s[i]] for i in order]))
        f = []
        for j, (_, ri, kidx, _, t) in enumerate(fr):
            if s[ri] == "ok":
                k = tuple(s[i] for i in kidx)
                answered[j].add(k)
                f.append(len(t[k]))
            else:
                unanswered[j] = True
                f.append(1)
        f = tuple(f)
        fac.append(shared.setdefault(f, f))
    ex.parent.clear()

    def prod(xs):
        p = 1
        for x in xs:
            p *= x
        return p
    weight = {f: prod(f) for f in shared}
    states, stored = sum(weight[f] for f in fac), len(enc)
    rows = []
    for label, a, b, gi in spans:
        inside = {j for j, (_, ri, _, _, _) in enumerate(fr) if ri in gi}
        without = {f: prod(x for j, x in enumerate(f) if j not in inside) for f in shared}
        within = {f: prod(f[j] for j in inside) for f in shared}
        seen: set = set()
        left = 0
        for e, f in zip(enc, fac):
            k = e[:a] + e[b:]
            if k not in seen:
                seen.add(k)
                left += without[f]
        left_stored = len(seen)
        seen = set()
        own = 0
        for e, f in zip(enc, fac):
            q = e[a:b]
            if q not in seen:
                seen.add(q)
                own += within[f]
        rows.append({"group": label, "slots": [m.slots[i] for i in gi], "own": own, "left": left,
                     "left_stored": left_stored, "times": states / left})
    for j, (r, ri, kidx, fidx, t) in enumerate(fr):
        names = [m.slots[i].split(".", 1)[1] for i in fidx]
        apart = sum(weight[f] // f[j] for f in fac)
        own = len({v for k in answered[j] for v in t[k]}) + (1 if unanswered[j] else 0)
        rows.append({"group": f"display-only facets of `{r}`: {', '.join(names)}", "slots": [m.slots[i] for i in fidx],
                     "own": own, "left": apart, "left_stored": stored, "times": states / apart, "apart": True})
    return states, stored, rows


def show_where(card_id: str) -> int:
    """Explore one card once and print, per group of inputs, how much it multiplies the states, its own values and the
    states left without it: where the count goes (CIRISClient#545)."""
    reg = load_registry()
    path = Path(card_id) if card_id.endswith(".md") else next((p for p in csd5_cards() if p.name.startswith(card_id)), None)
    if path is None or not path.exists():
        print(f"no CSD/5 card matches {card_id}")
        return 1
    m, why = load_model(path, reg)
    if m is None:
        print(f"FAIL {why}")
        return 1
    ex = Explorer(m)
    try:
        ex.explore()
    except CardError as e:
        print(f"FAIL {e}")
        return 1
    facets = m.display_facets()
    states, stored, rows = where_table(m, ex)
    print(f"{m.card} {m.surface}: {states:,} states ({stored:,} stored), explored once"
          + (" (whole: `--where` ignores `csd:parts`)" if m.parts_decl is not None else "")
          + ". Each group of inputs projected out:\n")
    head = f"{'multiplies':>10}  {'own values':>10}  {'states left':>12}  {'stored left':>12}  group"
    print(head)
    for r in sorted((r for r in rows if not r.get("apart")), key=lambda r: (-r["times"], r["group"])):
        carried = [x.split(".", 1)[1] + ("*" if x in facets else "") for x in r["slots"] if "." in x]
        print(f"{r['times']:>10.2f}  {r['own']:>10,}  {r['left']:>12,}  {r['left_stored']:>12,}  {r['group']}"
              + (f" ({', '.join(carried)})" if carried else ""))
    apart = [r for r in rows if r.get("apart")]
    if apart:
        print("\n* display-only: explored apart from the flow and not stored (FSD/CSD5.md §7.4). Projected out alone:")
        for r in apart:
            print(f"{r['times']:>10.2f}  {r['own']:>10,}  {r['left']:>12,}  {r['left_stored']:>12,}  {r['group']}")
    print("\n`multiplies` is the states over the states left once the group is projected out; `own values` the "
          "distinct values the group takes; a group nothing else depends on multiplies by its own values.")
    return 0


# ─── exploring ───────────────────────────────────────────────────────────────

class Explorer:
    """Breadth-first over every state the card can reach, checking the laws in each."""

    def __init__(self, m: Model):
        self.m = m
        ix = m.index
        self.ix = ix
        self.sheet_i = ix["sheet"]
        self.violations: dict[str, tuple] = {}     # message -> state it was first seen in
        self.seen_flags: set[tuple] = set()
        self.norm_passes = 1
        self.collapsed = m.collapsed_reads()
        self.parent: dict[tuple, tuple] = {}
        # combinations of carried values a read may be answered with
        self.combos: dict[str, list[dict]] = {}
        for r, body in m.reads.items():
            names = [f"{r}.{c}" for c in (body.get("carries") or {})]
            combos = []
            base = [m.init[n] for n in m.slots]
            for vals in itertools.product(*[m.domain[n] for n in names]):
                s = list(base)
                for n, v in zip(names, vals):
                    s[ix[n]] = v
                s[ix[r]] = "ok"
                if all(m.fn(w)(s) for w in body["_where"]):
                    combos.append(dict(zip(names, vals)))
            if not combos:
                raise CardError(f"{m.card}: read `{r}` has no answer its `where:` allows")
            self.combos[r] = combos
        # Display-only facets (`Model.display_facets`) are not stored. A read that carries one is answered once per
        # value of its other carries, with the facets of the first answer that has those values (its canonical
        # answer); every stored state stands for itself with each value the facets may take there (`variants`).
        self.facets = m.display_facets()
        self.flow_combos: dict[str, list[dict]] = {}
        #: (read, its slot, its other carries' slots, its facets' slots, {other carries' values: [facet values]})
        self.facet_reads: list[tuple] = []
        for r, combos in self.combos.items():
            names = [f"{r}.{c}" for c in (m.reads[r].get("carries") or {})]
            fac = [n for n in names if n in self.facets]
            if not fac:
                self.flow_combos[r] = combos
                continue
            flow = [n for n in names if n not in self.facets]
            table: dict[tuple, list[tuple]] = {}
            for combo in combos:
                k = tuple(combo[n] for n in flow)
                if k not in table:
                    table[k] = []
                    self.flow_combos.setdefault(r, []).append(combo)
                table[k].append(tuple(combo[n] for n in fac))
            self.facet_reads.append((r, ix[r], [ix[n] for n in flow], [ix[n] for n in fac], table))
        self.stored = 0
        # normalisation rules, applied in this order in one pass
        self.rules = []
        for name, body in m.locals.items():
            if body["_lives"] != ("const", True):
                self.rules.append(("local", name, m.fn(body["_lives"])))
        for name, body in m.previews.items():
            if body["_lives"] != ("const", True):
                self.rules.append(("preview", name, m.fn(body["_lives"])))
        for inst in m.instances:
            if inst["primitive"] == "ConfirmSheet" and inst["_while"] != ("const", True):
                self.rules.append(("sheet", inst["id"], m.fn(inst["_while"])))

    # ── state edits (on a list) ──────────────────────────────────────────────

    def _is_text(self, v):
        return self.m.locals[v]["type"] == "text"

    def _held(self, s, ans):
        return s[self.ix[ans]] != ("idle" if ans in self.m.reads else "none")

    def _snap(self, s, ans):
        for v in self.m.answers[ans]:
            cur = s[self.ix[v]]
            s[self.ix[f"{ans}@{v}"]] = ("blank" if cur == "blank" else "same") if self._is_text(v) else cur

    def _unsnap(self, s, ans):
        for v in self.m.answers[ans]:
            s[self.ix[f"{ans}@{v}"]] = "-"

    def _reset_local(self, s, v):
        s[self.ix[v]] = self.m.init[v]
        if self._is_text(v):
            for ans, over in self.m.answers.items():
                if v in over:
                    q = self.ix[f"{ans}@{v}"]
                    if s[q] in ("same", "diff"):
                        s[q] = "diff"

    def _drop(self, s, name):
        m = self.m
        if name in m.reads:
            s[self.ix[name]] = "idle"
            for c in m.reads[name].get("carries") or {}:
                s[self.ix[f"{name}.{c}"]] = "-"
            if name in m.reasked:
                s[self.ix[f"{name}?again"]] = s[self.ix[f"{name}?stale"]] = "no"
            self._unsnap(s, name)
        elif name in m.previews:
            s[self.ix[name]] = "none"
            self._unsnap(s, name)
        elif name in m.flights:
            s[self.ix[name]] = "idle"
        else:
            self._reset_local(s, name)

    # ── a read asked again (registry draft 8, L3) ────────────────────────────

    def again(self, s, r) -> bool:
        """An ask again of `r` is pending, while `r` is answered or failed."""
        return r in self.m.reasked and s[self.ix[f"{r}?again"]] == "yes"

    def stale(self, s, r) -> bool:
        """The answer `r` holds is one whose last ask again got no answer."""
        return r in self.m.reasked and s[self.ix[f"{r}?stale"]] == "yes"

    def draw(self, s, inst) -> tuple[list[str], bool]:
        """A StateBlock as it is drawn in `s`: (the states whose guards hold, whether `freshness` is drawn). A read
        asked again keeps its outcome, so the guards see `ok` or `failed` while an ask again is pending; `freshness`
        has no guard and is drawn exactly while the held answer is stale."""
        r = inst.get("of")
        v = s
        if "reread_as_loading" in BREAKS and self.again(s, r):
            v = list(s)
            v[self.ix[r]] = "pending"
        on = [st for st, g in inst["_states"].items() if self.m.fn(g)(v)]
        return on, self.stale(s, r) and "stale_unmarked" not in BREAKS

    def refused(self, e, s, label: str = "") -> list[tuple]:
        """The states a refusal leads to, as (label suffix, state): one branch per entry of `on_refused` where the
        write or preview lists `refusals:`, each listed reason id and `other`, and one branch otherwise."""
        kinds = e.get("_refused_kinds")
        if not kinds:
            return [("", t) for t in self.run(e.get("on_refused") or [], s)]
        listed = [k for k in kinds if k != OTHER]
        out = []
        for reason in listed + [None]:
            entry = refusal_entry(listed, reason)
            out += [(f" ({reason or 'another reason, or none'})", t) for t in self.run(kinds[entry], s)]
        return out

    def matches(self, s, ans) -> bool:
        for v in self.m.answers[ans]:
            q, cur = s[self.ix[f"{ans}@{v}"]], s[self.ix[v]]
            if self._is_text(v):
                if not ((q == "blank" and cur == "blank") or q == "same"):
                    return False
            elif q != cur:
                return False
        return True

    def apply(self, e, s) -> list[tuple]:
        kind = _kind(e)
        arg = e[kind]
        t = list(s)
        if kind == "set":
            for var, val in arg.items():
                val = str(val).lower()
                if self._is_text(var):
                    self._reset_local(t, var)
                else:
                    t[self.ix[var]] = val
        elif kind == "toggle":
            t[self.ix[arg]] = "false" if t[self.ix[arg]] == "true" else "true"
        elif kind == "ask":
            if arg in self.collapsed:
                return [tuple(t)]
            self._drop(t, arg)
            t[self.ix[arg]] = "pending"
            self._snap(t, arg)
        elif kind == "reask":
            # Ask again over the same inputs: the read keeps its outcome, `ok` with its answer or `failed`, until a new
            # answer lands. From `idle` or `pending` it is `ask`.
            if arg in self.collapsed:
                return [tuple(t)]
            if t[self.ix[arg]] in ("ok", "failed"):
                t[self.ix[f"{arg}?again"]] = "yes"
            else:
                self._drop(t, arg)
                t[self.ix[arg]] = "pending"
                self._snap(t, arg)
        elif kind == "call":
            # A preview is asked of the node: whatever was held is let go first,
            # then it is taken, or it fails or is refused and none is held.
            self._drop(t, arg)
            none = tuple(t)
            t[self.ix[arg]] = "taken"
            self._snap(t, arg)
            out = self.run(e.get("on_fail") or [], none) + self.run(e.get("on_ok") or [], tuple(t))
            if "on_refused" in e:
                out += [u for _, u in self.refused(e, none)]
            return out
        elif kind == "drop":
            for n in arg:
                self._drop(t, n)
        elif kind == "open":
            t[self.sheet_i] = arg
        elif kind == "issue":
            # A write is answered or it fails; the card says what each leaves.
            self.seen_flags.add(("issue", arg))
            if arg in self.m.flights:
                # A write in flight is pending from the press; its branches are taken when it ends.
                t[self.ix[arg]] = "pending"
                return [tuple(t)]
            out = self.run(e.get("on_fail") or [], tuple(t)) + self.run_ok(e, tuple(t))
            if "on_refused" in e:
                out += [u for _, u in self.refused(e, tuple(t))]
            return out
        return [tuple(t)]

    def run_ok(self, e, s) -> list[tuple]:
        """The states `on_ok` leads to: one branch per answer kind when the write declares them."""
        kinds = e.get("_ok_kinds")
        if kinds:
            return [r for lst in kinds.values() for r in self.run(lst, s)]
        return self.run(e.get("on_ok") or [], s)

    def run(self, effs, s) -> list[tuple]:
        out = [s]
        for e in effs:
            nxt = []
            for t in out:
                nxt.extend(self.apply(e, t))
            out = nxt
        return out

    def norm(self, s) -> tuple:
        t = list(s)
        passes = 0
        while True:
            changed = False
            for kind, name, alive in self.rules:
                if alive(t):
                    continue
                if kind == "local" and t[self.ix[name]] != self.m.init[name]:
                    self._reset_local(t, name)
                    changed = True
                elif kind == "preview" and t[self.ix[name]] != "none":
                    self._drop(t, name)
                    changed = True
                elif kind == "sheet" and t[self.sheet_i] == name:
                    t[self.sheet_i] = "none"
                    changed = True
            if not changed:
                break
            passes += 1
        self.norm_passes = max(self.norm_passes, passes)
        return tuple(t)

    # ── successors ───────────────────────────────────────────────────────────

    def successors(self, s, combos: dict | None = None):
        """Every (label, state) one step from `s`. `combos` is the answers each read may give: all of them (the
        default, what a caller outside the explorer gets), or `flow_combos`, one per value of the carries that flow."""
        m, ix = self.m, self.ix
        combos = self.combos if combos is None else combos
        out = []
        for r, body in m.reads.items():
            if s[ix[r]] == "pending":
                t = list(s)
                t[ix[r]] = "failed"
                out.append((f"{r} fails", tuple(t)))
                for combo in combos[r]:
                    t = list(s)
                    t[ix[r]] = "ok"
                    for n, v in combo.items():
                        t[ix[n]] = v
                    label = ", ".join(f"{n.split('.')[1]}={v}" for n, v in combo.items())
                    out.append((f"{r} answered ({label})", tuple(t)))
            elif self.again(s, r):
                # A read asked again while it is answered or failed (registry draft 8): no answer leaves a failure as
                # it was and a held answer stale; an answer replaces what was held, and nothing is stale after it.
                t = list(s)
                t[ix[f"{r}?again"]] = "no"
                if s[ix[r]] == "ok":
                    t[ix[f"{r}?stale"]] = "yes"
                out.append((f"{r}, asked again, gets no answer", tuple(t)))
                for combo in combos[r]:
                    t = list(s)
                    t[ix[r]] = "ok"
                    t[ix[f"{r}?again"]] = "no"
                    if "freshness_kept" not in BREAKS:
                        t[ix[f"{r}?stale"]] = "no"
                    for n, v in combo.items():
                        t[ix[n]] = v
                    label = ", ".join(f"{n.split('.')[1]}={v}" for n, v in combo.items())
                    out.append((f"{r}, asked again, answered ({label})", tuple(t)))
        for w in m.flights:
            if s[ix[w]] == "pending":
                br = m.branches[w]
                t = list(s)
                t[ix[w]] = "failed"
                out += [(f"{w} gets no answer", u) for u in self.run(br.get("on_fail") or [], tuple(t))]
                t[ix[w]] = "done"
                out += [(f"{w} is done", u) for u in self.run_ok(br, tuple(t))]
                if "on_refused" in br:
                    out += [(f"{w} is refused{why}", u) for why, u in self.refused(br, tuple(t))]
        open_sheet = s[self.sheet_i]
        if open_sheet != "none":
            inst = next(i for i in m.instances if i["primitive"] == "ConfirmSheet" and i["id"] == open_sheet)
            closed = list(s)
            closed[self.sheet_i] = "none"
            closed = tuple(closed)
            for t in self.run(inst.get("confirm") or [], closed):
                out.append((f"confirm {open_sheet}", t))
            for t in self.run(inst.get("cancel") or [], closed):
                out.append((f"cancel {open_sheet}", t))
            return [(lab, self.norm(t)) for lab, t in out]
        for inst in m.instances:
            prim = inst["primitive"]
            if prim not in ("Field", "Choice", "Action"):
                continue
            if not m.fn(inst["_present"])(s) or not m.fn(inst["_enabled"])(s):
                continue
            iid = inst["id"]
            if prim == "Action":
                self.seen_flags.add(("enabled", iid))
                for t in self.run(inst.get("effect") or [], s):
                    out.append((f"press {iid}", t))
                continue
            var = inst.get("var")
            if var is None:
                continue
            self.seen_flags.add(("enabled", iid))
            if prim == "Choice":
                for val in m.domain[var]:
                    if val == s[ix[var]]:
                        continue            # picking what is already picked changes nothing
                    t = list(s)
                    t[ix[var]] = val
                    for u in self.run(inst.get("on_change") or [], tuple(t)):
                        out.append((f"pick {iid}.{val}", u))
                continue
            over = [a for a, vs in m.answers.items() if var in vs]
            before = tuple(s[ix[f"{a}@{var}"]] for a in over)
            for cur in ("blank", "filled"):
                options = []
                for a in over:
                    q = s[ix[f"{a}@{var}"]]
                    if q in ("-", "blank"):
                        options.append([q])
                    elif cur == "blank":
                        options.append(["diff"])
                    else:
                        options.append(["same", "diff"])
                for rels in itertools.product(*options):
                    # An edit changes the text. Blank to blank does not, and neither
                    # does a filled value still equal to one an answer was asked with.
                    if cur == s[ix[var]] and (cur == "blank" or (rels == before and "same" in rels)):
                        continue
                    t = list(s)
                    t[ix[var]] = cur
                    for a, rel in zip(over, rels):
                        t[ix[f"{a}@{var}"]] = rel
                    what = "clear" if cur == "blank" else ("retype" if "diff" in rels else "type")
                    for u in self.run(inst.get("on_change") or [], tuple(t)):
                        out.append((f"{what} {iid}", u))
        return [(lab, self.norm(t)) for lab, t in out]

    # ── the laws, in one state ───────────────────────────────────────────────

    def flag(self, msg, s):
        if msg not in self.violations:
            self.violations[msg] = s

    def _here(self, s, inst) -> bool:
        """This instance is drawn in `s`: present, or for a ConfirmSheet open."""
        if inst["primitive"] == "ConfirmSheet":
            return s[self.sheet_i] == inst["id"]
        return self.m.fn(inst["_present"])(s)

    def can_send(self, s, inst) -> bool:
        """This instance could send its write from state `s`: its sheet is open,
        or it is an Action that is present and enabled with no sheet over it."""
        if inst["primitive"] == "ConfirmSheet":
            return s[self.sheet_i] == inst["id"]
        return (s[self.sheet_i] == "none" and self.m.fn(inst["_present"])(s)
                and self.m.fn(inst["_enabled"])(s))

    def _confirm_mode_state(self, s, w: str, by: dict) -> None:
        """L6 for `confirm: step|held`, on a state where `by` can send `w`: the cost is drawn; a held write is sent only
        after the outcome it waits for, and its answer was given."""
        m, ix, card = self.m, self.ix, self.m.card
        ca = m.writes[w]["confirmed_at"]
        by_id = {i["id"]: i for i in m.instances}
        cost = by_id.get(ca.get("cost"))
        if m.writes[w]["confirm"] == "step" and cost is not None and not m.fn(cost["_present"])(s):
            self.flag(f"L6 {card}: `{w}` ({m.writes[w]['confirm']}) can be sent from {by['id']} while its cost "
                      f"`{ca['cost']}` is not drawn", s)
        if m.writes[w]["confirm"] == "held":
            aft = ca.get("after") or {}
            if aft.get("local") in ix and s[ix[aft["local"]]] != str(aft["value"]):
                self.flag(f"L6 {card}: the held `{w}` can be sent while `{aft['local']}` is `{s[ix[aft['local']]]}`, not "
                          f"`{aft['value']}`: a held answer is signed only with the outcome it waits for", s)
            loc = ca.get("local")
            if loc in ix and m.locals[loc]["type"] == "enum" and s[ix[loc]] in UNANSWERED:
                self.flag(f"L6 {card}: the held `{w}` can be sent while its question `{loc}` is still `{s[ix[loc]]}`", s)

    def _held_question(self, s, w: str) -> None:
        """Wherever the question of a held write is drawn, its cost (and, if preselected, what the other answer costs) is too."""
        m, card = self.m, self.m.card
        ca = m.writes[w]["confirmed_at"]
        by_id = {i["id"]: i for i in m.instances}
        pre = ca.get("preselected")
        for key, ref in (("cost", ca.get("cost")), ("off_text", (pre or {}).get("off_text"))):
            inst = by_id.get(ref)
            if inst is not None and not m.fn(inst["_present"])(s):
                self.flag(f"L6 {card}: the question `{ca['instance']}` of the held `{w}` is drawn without its "
                          f"{key.replace('_', ' ')} `{ref}`", s)

    def check(self, s):
        m, ix, card = self.m, self.ix, self.m.card
        for ans in m.answers:
            if self._held(s, ans) and not self.matches(s, ans):
                what = "read" if ans in m.reads else "preview"
                self.flag(f"L11 {card}: the {what} `{ans}` is held after an input it was taken over changed", s)
        if s[self.sheet_i] != "none":
            self.seen_flags.add(("open", s[self.sheet_i]))
        for r in m.reasked:
            if self.again(s, r):
                self.seen_flags.add(("again", r))
            if (self.again(s, r) and s[ix[r]] not in ("ok", "failed")) or (self.stale(s, r) and s[ix[r]] != "ok"):
                self.flag(f"L3 {card}: the read `{r}` is {s[ix[r]]} and is "
                          + ("asked again" if self.again(s, r) else "stale")
                          + ": only a read that holds an answer or a failure is asked again, and only an answer is stale", s)
        for a, b in m.order:
            if all(self._here(s, m.instances[i]) for i in (a, b)):
                self.seen_flags.add(("together", a, b))
        for owner_, w_, ca_ in EXT_HELD.get(card, []):
            ask_ = {i["id"]: i for i in m.instances}.get(ca_.get("instance"))
            if ask_ is not None and m.fn(ask_["_present"])(s):
                for key_, ref_ in (("cost", ca_.get("cost")), ("off text", (ca_.get("preselected") or {}).get("off_text"))):
                    inst_ = {i["id"]: i for i in m.instances}.get(ref_)
                    if inst_ is not None and not m.fn(inst_["_present"])(s):
                        self.flag(f"L6 {card}: the question `{ca_['instance']}` of {owner_}'s held `{w_}` is drawn without "
                                  f"its {key_} `{ref_}`", s)
        for w, wd in m.writes.items():
            if wd.get("confirm") == "held" and not (wd.get("confirmed_at") or {}).get("card"):          # the question is checked wherever it is drawn, not only where the write can be sent
                ca = wd["confirmed_at"]
                ask = {i["id"]: i for i in m.instances}.get(ca.get("instance"))
                if ask is not None and m.fn(ask["_present"])(s):
                    self._held_question(s, w)
        for w, issuers in m.issued_by.items():
            prev = m.writes[w].get("previewed_by")
            sent = list(m.writes[w].get("sends") or []) + list(m.writes[w].get("adds") or [])
            for by in issuers:
                if not self.can_send(s, by):
                    continue
                if prev is not None and (s[ix[prev]] != "taken" or not self.matches(s, prev)):
                    self.flag(f"L7 {card}: `{w}` can be sent without a held preview `{prev}` of what it sends", s)
                for v in sent:
                    if v in (by.get("shows") or []) or v in m.takes:
                        continue
                    if not any(m.fn(f["_present"])(s) for f in m.binders.get(v, [])):
                        self.flag(f"L12 {card}: `{w}` can be sent from {by['primitive']} {by['id']} "
                                  f"while `{v}`, which it sends, is not drawn", s)
                if m.writes[w].get("confirm") in CONFIRM_MODES:
                    self._confirm_mode_state(s, w, by)
                if w in m.entered and s[ix["circle"]] != m.entered[w]:
                    self.flag(f"L6 {card}: `{w}` says it is entered on `{m.entered[w]}` and can be sent from "
                              f"{by['primitive']} {by['id']} while the card is opened in `{s[ix['circle']]}`", s)
        for w, per in m.row_entry.items():
            # L6, registry draft 6: wherever an act that issues a write entered at its row's scope is, that row and
            # the ScopePill that draws its scope are present too (row_entry_undrawn).
            for by in m.issued_by.get(w, []):
                here = (s[self.sheet_i] == by["id"] if by["primitive"] == "ConfirmSheet"
                        else m.fn(by["_present"])(s))
                if not here:
                    continue
                for prim in ("ItemRow", "ScopePill"):
                    if not any(i["primitive"] == prim and str(i.get("per")) == per and m.fn(i["_present"])(s)
                               for i in m.instances):
                        self.flag(f"L6 {card}: `{w}` is `entered_at: item` and {by['primitive']} {by['id']} is "
                                  f"present while no {prim} with `per: {per}` is (row_entry_undrawn)", s)
        for w in m.flights:
            pending = s[ix[w]] == "pending"
            stop = m.stops.get(w)
            if stop is not None and not pending and m.fn(stop["_present"])(s):
                self.flag(f"L13 {card}: Action {stop['id']}, the Stop of `{w}`, is present while that write "
                          f"is {s[ix[w]]}", s)
            if pending:
                for inst in m.droppers[w]:
                    if inst["primitive"] == "ConfirmSheet":
                        if s[self.sheet_i] == inst["id"]:
                            self.flag(f"L13 {card}: ConfirmSheet {inst['id']} stands in front of ending the write "
                                      f"in flight `{w}`. Stop takes one step", s)
                    elif (s[self.sheet_i] == "none" and m.fn(inst["_present"])(s) and m.fn(inst["_enabled"])(s)):
                        self.flag(f"L13 {card}: {inst['primitive']} {inst['id']} ends the write in flight `{w}` "
                                  "while it is pending and is not its Stop", s)
        for inst in m.instances:
            prim, iid = inst["primitive"], inst["id"]
            present = m.fn(inst["_present"])(s) if prim != "ConfirmSheet" else s[self.sheet_i] == iid
            if not present:
                continue
            self.seen_flags.add(("present", iid))
            of = inst.get("of")
            if prim == "StateBlock":
                on, fresh = self.draw(s, inst)
                if len(on) != 1:
                    self.flag(f"L2 {card}: StateBlock {iid} is in {len(on)} states at once "
                              f"({', '.join(on) or 'none'})", s)
                for st in on:
                    self.seen_flags.add(("state", iid, st))
                    want = m.reg["states"][st]["outcome"]
                    if s[ix[of]] != want:
                        self.flag(f"L3 {card}: StateBlock {iid} shows `{st}` while the read `{of}` is {s[ix[of]]}"
                                  + (" and is asked again (reread_as_loading: a read asked again keeps what it holds)"
                                     if self.again(s, of) else ""), s)
                if fresh:
                    self.seen_flags.add(("fresh", iid))
                if of in m.reasked and fresh != (s[ix[of]] == "ok" and s[ix[f"{of}?stale"]] == "yes"):
                    self.flag(f"L3 {card}: StateBlock {iid} holds an answer of `{of}` whose last ask again got no answer "
                              "and draws no `freshness` (stale_unmarked)", s)
            elif prim == "Metric":
                if m.fn(inst["_shown"])(s):
                    self.seen_flags.add(("shown", iid))
                    sent = inst.get("sent")
                    if of in m.flights:
                        if s[ix[of]] != "pending":
                            self.flag(f"L3 {card}: Metric {iid} shows this device's count of what the write "
                                      f"`{of}` has sent while that write is {s[ix[of]]}", s)
                    elif s[ix[of]] != "ok" or (sent and s[ix[sent]] != "true"):
                        self.flag(f"L4 {card}: Metric {iid} shows a value the read `{of}` did not send", s)
                    elif self.stale(s, of) and not any(
                            b["primitive"] == "StateBlock" and b.get("of") == of and m.fn(b["_present"])(s) and self.draw(s, b)[1]
                            for b in m.instances):
                        self.flag(f"L3 {card}: Metric {iid} shows a value of `{of}` whose last ask again got no answer, "
                                  f"and no StateBlock of `{of}` is present to draw `freshness` (stale_unmarked)", s)
            elif of is not None:
                if self.stale(s, of) and not any(
                        b["primitive"] == "StateBlock" and b.get("of") == of and m.fn(b["_present"])(s) and self.draw(s, b)[1]
                        for b in m.instances):
                    self.flag(f"L3 {card}: {prim} {iid} is drawn from an answer of `{of}` whose last ask again got no "
                              f"answer, and no StateBlock of `{of}` is present to draw `freshness` (stale_unmarked)", s)
                if of in m.flights and s[ix[of]] != "pending":
                    self.flag(f"L3 {card}: {prim} {iid} is drawn from the progress of the write `{of}` "
                              f"while that write is {s[ix[of]]}", s)
                if of in m.reads and s[ix[of]] != "ok":
                    self.flag(f"L3 {card}: {prim} {iid} is drawn from `{of}` while that read is {s[ix[of]]}", s)
                if of in m.previews and s[ix[of]] != "taken":
                    self.flag(f"L3 {card}: {prim} {iid} is drawn from the preview `{of}` while none is held", s)

    # ── display-only facets: one stored state, every value they may take ─────

    def _facet_values(self, s):
        """[(facet slots, the facet values its read's `where:` allows beside its other carries)], per answered read."""
        return [(fidx, table[tuple(s[i] for i in kidx)])
                for _, ri, kidx, fidx, table in self.facet_reads if s[ri] == "ok"]

    def weight(self, s) -> int:
        """How many states the stored state `s` stands for."""
        n = 1
        for _, vals in self._facet_values(s):
            n *= len(vals)
        return n

    def variants(self, s) -> list[tuple]:
        """Every state the stored state `s` stands for: `s` itself first (its facets are the canonical ones), then
        each other combination of the values its display-only facets may take."""
        opts = [(fidx, vals) for fidx, vals in self._facet_values(s) if len(vals) > 1]
        if not opts:
            return [s]
        out = []
        for pick in itertools.product(*[vals for _, vals in opts]):
            t = list(s)
            for (fidx, _), vals in zip(opts, pick):
                for i, v in zip(fidx, vals):
                    t[i] = v
            out.append(tuple(t))
        return out

    def canonical(self, s) -> tuple:
        """The stored state that stands for `s`: its display-only facets set to the canonical answer's."""
        t = list(s)
        for fidx, vals in self._facet_values(s):
            for i, v in zip(fidx, vals[0]):
                t[i] = v
        return tuple(t)

    def initial(self, values: dict | None = None) -> tuple:
        """The start state with `values` (context keys and taken locals) set, normalised as `explore` starts.
        `explore` starts from one of these per valuation; the QA runner (`ciris_harness.card_plan`, CIRISHarness) starts from
        the one valuation a run is given. A name or value the card does not declare is a CardError."""
        m = self.m
        s = [m.init[n] for n in m.slots]
        for name, v in (values or {}).items():
            v = str(v).lower() if isinstance(v, bool) else str(v)
            if name not in self.ix or v not in m.domain.get(name, ()):
                raise CardError(f"{m.card}: no start with `{name} = {v}`; the card declares "
                                f"{m.domain.get(name, 'no such input')}")
            s[self.ix[name]] = v
        return self.norm(tuple(s))

    def explore(self, until: str | None = None):
        """Every reachable state; returns how many. `until` stops at the first violation whose message
        starts with it; the self-test uses that, the gate never does.

        A display-only facet (`Model.display_facets`) is not stored: each stored state stands for itself with every
        value its facets may take (`variants`), each of those is checked against the laws and counted. `MAX_STATES`
        bounds both what is stored (`self.stored`, the explorer's memory) and the whole count (TLC's, which stores
        every state). No transition, effect, normalisation, act, `terminal` or
        leaving Action reads a facet, so every one of those states has the same successors (facets carried along),
        the same normalisation and the same dead-end verdict as the stored one."""
        m = self.m
        ctx_names = m.context
        free = ctx_names + [t for t in m.takes if t not in ctx_names]
        inits = [self.initial(dict(zip(free, vals))) for vals in itertools.product(*[m.domain[c] for c in free])]
        queue = deque(inits)
        for s in inits:
            self.parent[s] = (None, "start")
        leavers = [i for i in m.instances if i.get("_present") is not None
                   and any(_has_leave(effs) for _, effs in m._effects(i))]
        self.dead_count, self.dead_example = 0, None
        full = sum(map(self.weight, self.parent)) if self.facet_reads else len(self.parent)
        while queue:
            s = queue.popleft()
            many = self.variants(s) if self.facet_reads else [s]
            for v in many:
                self.check(v)
            if until and any(v.startswith(until) for v in self.violations):
                break
            moved = False
            for label, t in self.successors(s, self.flow_combos):
                moved = moved or t != s
                if t not in self.parent:
                    self.parent[t] = (s, label)
                    queue.append(t)
                    full += self.weight(t) if self.facet_reads else 1
                    if full > MAX_STATES:         # TLC's bound: TLC stores every state, facets included
                        raise CardError(f"{m.card}: more than {MAX_STATES} states; the model is too large to check")
                    if len(self.parent) > MAX_STATES:
                        raise CardError(f"{m.card}: more than {MAX_STATES} states stored; the model is too large to check")
            if not moved and not any(m.fn(i["_present"])(s) for i in leavers) and not (m.terminal is not None and m.fn(m.terminal)(s)):
                self.dead_count += len(many)
                if self.dead_example is None:
                    self.dead_example = s
        self.stored = len(self.parent)
        return full

    def unreachable(self) -> list[str]:
        """L9: everything declared is seen somewhere."""
        m, out = self.m, []
        for inst in m.instances:
            prim, iid = inst["primitive"], inst["id"]
            if ("present", iid) not in self.seen_flags:
                out.append(f"L9 {m.card}: {prim} {iid} is never present")
                continue
            if prim == "StateBlock":
                for st in inst["_states"]:
                    if ("state", iid, st) not in self.seen_flags:
                        out.append(f"L9 {m.card}: StateBlock {iid} never reaches `{st}`")
                if inst.get("of") in m.reasked and inst["of"] not in self.collapsed and ("fresh", iid) not in self.seen_flags:
                    out.append(f"L9 {m.card}: StateBlock {iid} never draws `freshness`, and its read `{inst['of']}` is "
                               "asked again")
            if prim == "Metric" and ("shown", iid) not in self.seen_flags:
                out.append(f"L9 {m.card}: Metric {iid} never shows its value")
            if prim in ("Action", "Choice") or (prim == "Field" and inst.get("var")):
                if ("enabled", iid) not in self.seen_flags:
                    out.append(f"L9 {m.card}: {prim} {iid} is never enabled")
            if prim == "ConfirmSheet" and ("open", iid) not in self.seen_flags:
                out.append(f"L9 {m.card}: ConfirmSheet {iid} is never opened")
        for w in m.writes:
            if w in m.issued_by and ("issue", w) not in self.seen_flags:
                out.append(f"L9 {m.card}: write `{w}` is never issued")
        for r in sorted(m.reasked - self.collapsed):
            if ("again", r) not in self.seen_flags:
                out.append(f"L9 {m.card}: the read `{r}` is never asked again while it holds an answer or a failure: "
                           "every `reask:` of it is an `ask:`")
        for a, b in m.order:
            if ("together", a, b) not in self.seen_flags:
                ia, ib = m.instances[a], m.instances[b]
                out.append(f"L15 {m.card}: {ia['primitive']} {ia['id']} is `before: {ib['id']}`, and no reachable "
                           "state draws the two together")
        return out

    def trace(self, s) -> list[str]:
        """The steps from a start to `s`. A state with display-only facets other than its stored state's is reached
        by the stored state's steps with the last answer of each such read giving the values `s` holds: nothing after
        that answer reads or sets them."""
        stored = self.canonical(s) if self.facet_reads else s
        steps = []
        at = stored
        while at is not None:
            prev, label = self.parent[at]
            steps.append(label)
            at = prev
        steps = list(reversed(steps))[1:]
        if stored != s:
            for r, ri, _, _, _ in self.facet_reads:
                head = f"{r} answered ("
                last = max((i for i, step in enumerate(steps) if step.startswith(head)), default=None)
                if s[ri] == "ok" and last is not None:
                    steps[last] = head + ", ".join(f"{c}={s[self.ix[f'{r}.{c}']]}"
                                                   for c in self.m.reads[r].get("carries") or {}) + ")"
        return steps


# ─── the tie to the Kotlin: tags ─────────────────────────────────────────────

#: An object header. `companion object { }` takes the name of the class it sits in.
OBJECT_HEAD = re.compile(r"\b(companion\s+)?object(?:\s+([A-Za-z_]\w*))?\s*\{")
CLASS_HEAD = re.compile(r"\b(?:class|interface)\s+([A-Za-z_]\w*)")
CONST_HEAD = re.compile(r"\bconst\s+val\s+([A-Za-z_]\w*)\s*(?::\s*String\s*)?=\s*")
#: What a `const val` right-hand side must be, to the end of the line: one string and nothing after it.
CONST_RHS = re.compile(r"\"([^\"\\\n]*)\"[ \t]*(?://[^\n]*)?(?:\n|$)")
#: A one-line builder: `fun f(a: T, b: U) = "prefix_$a"` (private or not, optional `: String`). Nothing longer is read.
BUILDER = re.compile(
    r"^[ \t]*(?:(?:private|internal|public)\s+)?fun\s+([A-Za-z_]\w*)\s*\(([^()]*)\)\s*(?::\s*String\s*)?=\s*"
    r"\"([^\"\\\n]*)\"[ \t]*(?://[^\n]*)?$", re.M)
#: The same builder with a block body that is one `return`: `fun f(a: T): String { return "prefix_$a" }`.
BUILDER_BLOCK = re.compile(
    r"^[ \t]*(?:(?:private|internal|public)\s+)?fun\s+([A-Za-z_]\w*)\s*\(([^()]*)\)\s*(?::\s*String\s*)?\{\s*"
    r"return\s+\"([^\"\\\n]*)\"[ \t]*(?://[^\n]*)?\s*\}", re.M)
TAGCHARS = re.compile(r"^[A-Za-z0-9_$.{}]+$")
#: The positions TAG_CALL / TAG_ARG / TAG_PREFIX_ARG read, whatever stands in them.
TAG_OPEN = re.compile(r"\b(?:testable|testableResting|testableClickable|testableWithHandler|testableCombinedClickable|testTag|rememberTextInputDriver)\(\s*|\btag\s*=(?!=)\s*")
PREFIX_OPEN = re.compile(r"\btagPrefix\s*=(?!=)\s*")
REF_EXPR = re.compile(r"^(?:(\w+(?:\.\w+)*)\.)?(\w+)(?:\((.*)\))?$", re.S)
STRICT_LIT = re.compile(r"^\"[A-Za-z0-9_$.{}]+\"$")
PLAIN_PREFIX = re.compile(r"^[a-z0-9_]+$")

#: What a callee draws from a `tagPrefix`, read from its Kotlin (`{p}` is the prefix). A prefix handed to a
#: callee this table does not know is a problem, because nobody has said which tags it makes.
_CONFIRM = ["sheet_{p}", "{p}_note", "btn_{p}_confirm", "btn_{p}_cancel",
            "{p}_fact_1", "{p}_fact_2", "{p}_fact_3"]
_HOLDER = ["dd_scrub_holder_{p}", "mi_scrub_holder_{p}_$h", "btn_scrub_browse_{p}", "input_scrub_usb_{p}",
           "btn_scrub_pin_toggle_{p}", "input_scrub_pin_{p}", "input_scrub_key_label_{p}"]
PREFIX_CALLEES: dict[str, list[str]] = {
    "ConfirmSheet": _CONFIRM,                       # components/ConfirmSheet.kt
    "CommonsConfirm": _CONFIRM,                     # CommonsScreen.kt: forwards its prefix to ConfirmSheet
    "ReadFailureBlock": ["{p}_not_on_this_node", "{p}_error"],                       # ReadFailure.kt
    "RenameSheet": ["sheet_{p}", "input_{p}", "btn_{p}_save", "btn_{p}_cancel", "txt_{p}_refusal"],  # primitives/RenameSheet.kt
    "TrustRootFailureBlock": ["{p}_bundle_unlabelled", "{p}_error", "{p}_loopback_only",
                              "{p}_not_on_this_node"],                                 # TrustRootScreen.kt
    "ErasureFailureBlock": ["{p}_error", "{p}_not_on_this_host", "{p}_refused"],     # DataErasureSections.kt
    "AttachmentRefusalNotice": ["{p}_too_large", "{p}_unsupported_type", "{p}_too_many"],  # PickTooLargeNotice.kt
    "OwnerDelegationPicker": ["row_{p}_owner_delegation", "opt_{p}_owner_delegation_$i",
                              "text_{p}_no_owner_delegation", "input_{p}_delegation_id",
                              "text_{p}_delegation_fallback"],                         # SelfReaderOpsSection.kt
    "ConfirmDestructive": ["destructive_sheet_{p}", "input_destructive_digest_{p}",
                           "btn_destructive_confirm_{p}", "btn_destructive_cancel_{p}"],  # AttestationSheets.kt
    "HolderSignInputs": _HOLDER,                                                       # AttestationSheets.kt
    "HardwareScrubSheet": ["scrub_sheet_{p}", "input_scrub_module_{p}", "btn_scrub_submit_{p}",
                           "btn_scrub_submit_{p}__reason", "btn_scrub_cancel_{p}"] + _HOLDER,  # AttestationSheets.kt
    "TargetPicker": ["dd_target_{p}", "mi_target_{p}_$n", "accord_target_resolved_{p}"],  # AccordScreen.kt
    "CeremonyBlock": ["ceremony_{p}", "{p}_signed_of", "{p}_signer_$signer", "btn_{p}_sign",
                      "btn_{p}_refuse"],                                               # primitives/CeremonyBlock.kt
    "EvictionIncompleteBlock": ["{p}_incomplete", "{p}_part_$index", "btn_{p}_retry", "btn_{p}_dismiss",
                                "{p}_history_note"],                                   # EvictionReportView.kt
}


class Scan(NamedTuple):
    tags: set          # every tag the file draws, as far as this scan can read
    unresolved: list   # a reference the scan cannot resolve: the construct is there, the tag is not found
    via: set           # the part of `tags` only a constant, a builder or a prefix callee gave
    uses: list         # one entry per tag-position use of a constant or builder (the ratchet counts these)
    unreadable: list   # "line N: expr" in a tag position that is none of: a literal, a resolved reference, a local
    lits: list         # the tag literals written in the file, one per use site, a helper's own filled template left out


def _blank_children(src: str, spans: list[tuple[str, int, int]], s: int, e: int) -> str:
    text = list(src[s:e])
    for _, s2, e2 in spans:
        if (s2, e2) != (s, e) and s <= s2 and e2 <= e:
            for k in range(s2 - s, e2 - s):
                if text[k] != "\n":
                    text[k] = " "
    return "".join(text)


def _normalise(tmpl: str, names: set | None) -> str:
    """One interpolation shape for a builder and a literal: `${f(p)}`, `${p.f(...)}` become `$p`. The slot is
    what the model checks, not the transform. `names` is the parameters (None: any identifier)."""
    def sub(m):
        inner = m.group(1).strip()
        mm = re.fullmatch(r"(\w+)(?:\?*\.\w+(?:\([^()]*\))?)+", inner) or re.fullmatch(r"\w+\(\s*(\w+)\s*\)", inner)
        if mm and (names is None or mm.group(1) in names):
            # `$id` before a word character would read as the slot `id_`: keep the braces there
            return ("${" + mm.group(1) + "}") if re.match(r"\w", tmpl[m.end():m.end() + 1]) else "$" + mm.group(1)
        return m.group(0)
    return re.sub(r"\$\{([^{}]*)\}", sub, tmpl)


def _slots(tmpl: str) -> set:
    return set(re.findall(r"\$\{?([A-Za-z_]\w*)", tmpl))


def _parse_objects(src: str) -> dict[str, list[dict]]:
    """{object name: [declaration, ...]}; a declaration is
    {"const": {NAME: value}, "badc": {NAME}, "fun": {name: (params, template)}, "bad": {name}}.
    A nested object is its own entry and is cut out of its parent; a `companion object` is named for its
    class. `badc` / `bad` are constants and builders that exist and cannot be read as a tag (a `+`, a call,
    a block body, an interpolation of anything but a parameter): `kotlin_tag_refs` reports a use of one."""
    spans = []
    for m in OBJECT_HEAD.finditer(src):
        name = m.group(2)
        if not name:
            if not m.group(1):
                continue
            cls = [c for c in CLASS_HEAD.finditer(src, 0, m.start())]
            if not cls:
                continue
            name = cls[-1].group(1)
        depth, i = 1, m.end()
        while i < len(src) and depth:
            depth += {"{": 1, "}": -1}.get(src[i], 0)
            i += 1
        spans.append((name, m.end(), i - 1))
    out: dict[str, list[dict]] = {}
    top = _blank_children(src, spans, 0, len(src))
    top_consts: dict[str, str] = {}
    for cm in CONST_HEAD.finditer(top):
        rm = CONST_RHS.match(top, cm.end())
        if rm:
            top_consts[cm.group(1)] = rm.group(1)
    if top_consts:
        out[""] = [{"const": {k: v for k, v in top_consts.items() if "$" not in v}, "badc": set(), "fun": {}, "bad": set()}]
    for name, s, e in spans:
        text = _blank_children(src, spans, s, e)
        consts: dict[str, str] = {}
        badc: set = set()
        for cm in CONST_HEAD.finditer(text):
            rm = CONST_RHS.match(text, cm.end())
            if rm:
                consts[cm.group(1)] = rm.group(1)
            else:
                badc.add(cm.group(1))
        for _ in range(len(consts) + 1):          # `"${A}_x"` names a constant of the same object
            for k, v in list(consts.items()):
                if "$" not in v:
                    continue
                v2 = re.sub(r"\$\{(\w+)\}|\$(\w+)", lambda x: consts.get(x.group(1) or x.group(2), x.group(0))
                            if "$" not in consts.get(x.group(1) or x.group(2), "$") else x.group(0), v)
                consts[k] = v2
        for k, v in list(consts.items()):
            if "$" in v:
                del consts[k]
                badc.add(k)
        funs, bad = {}, set()
        for fn, params, tmpl in BUILDER.findall(text) + BUILDER_BLOCK.findall(text):
            names = {x.split(":")[0].strip() for x in params.split(",") if x.strip()}
            tmpl = re.sub(r"\$\{(\w+)\}|\$(\w+)", lambda x: consts[x.group(1) or x.group(2)]
                          if (x.group(1) or x.group(2)) in consts and (x.group(1) or x.group(2)) not in names
                          else x.group(0), tmpl)
            tmpl = _normalise(tmpl, names)
            if TAGCHARS.match(tmpl) and _slots(tmpl) <= names:
                funs[fn] = (frozenset(names), tmpl)
            else:
                bad.add(fn)
        for fm in re.finditer(r"\bfun\s+([A-Za-z_]\w*)\s*\(", text):
            if fm.group(1) not in funs and fm.group(1) not in bad and not text[:fm.start()].rstrip().endswith("."):
                bad.add(fm.group(1))             # a block body or a longer expression: not a one-line builder
        out.setdefault(name, []).append({"const": consts, "badc": badc, "fun": funs, "bad": bad})
    return out


_FILE_OBJECTS: dict[Path, dict[str, list[dict]]] = {}


_TREE_FILES: dict = {}


def _tree_files(roots=None) -> list[Path]:
    key = tuple(str(r) for r in (roots or KOTLIN_ROOTS))
    if key in _TREE_FILES:
        return _TREE_FILES[key]
    out = []
    for root in (roots or KOTLIN_ROOTS):
        for f in sorted(root.rglob("*.kt")) if root.exists() else []:
            if "/build/" in str(f) or "Test/" in str(f):
                continue
            out.append(f)
    if roots is None:                     # only the client's own roots are cached; a test's roots change under it
        _TREE_FILES[key] = out
    return out


def _all_objects(roots=None) -> dict[str, list[dict]]:
    """Every object of every Kotlin file under the roots, as a list of declarations per name: two objects of
    one name are two entries, never merged."""
    key = ("objects",) + tuple(str(r) for r in (roots or KOTLIN_ROOTS))
    if roots is not None:
        _FILE_OBJECTS.pop(key, None)
    if key not in _FILE_OBJECTS:
        merged: dict[str, list[dict]] = {}
        for f in _tree_files(roots):
            for n, decls in _parse_objects(f.read_text(encoding="utf-8")).items():
                merged.setdefault(n, []).extend(decls)
        _FILE_OBJECTS[key] = merged
    return _FILE_OBJECTS[key]


def _lookup(decls: list[dict], kind: str, name: str):
    """("ok", value) | ("ambiguous", None) | ("bad", None) | ("missing", None) over the declarations of one name."""
    vals = {v for d in decls for k, v in d[kind].items() if k == name}
    if len(vals) > 1:
        return "ambiguous", None
    if vals:
        return "ok", next(iter(vals))
    if any(name in d["badc" if kind == "const" else "bad"] for d in decls):
        return "bad", None
    return "missing", None


def _skip_string(src: str, i: int) -> int:
    """`src[i]` is an opening quote; the index after its closing quote (templates may hold quotes in `${}`)."""
    i += 1
    while i < len(src):
        c = src[i]
        if c == "\\":
            i += 2
            continue
        if c == '"':
            return i + 1
        if c == "$" and src[i + 1:i + 2] == "{":
            depth, i = 1, i + 2
            while i < len(src) and depth:
                if src[i] == '"':
                    i = _skip_string(src, i)
                    continue
                depth += {"{": 1, "}": -1}.get(src[i], 0)
                i += 1
            continue
        i += 1
    return i


def _arg_expr(src: str, pos: int, to_eol: bool) -> str:
    """The expression that starts at `pos`: to the first `,` or unmatched `)` at depth 0, or (for `name = expr`)
    the end of its line."""
    i, depth = pos, 0
    while i < len(src):
        c = src[i]
        if c == '"':
            i = _skip_string(src, i)
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            if depth == 0:
                break
            depth -= 1
        elif depth == 0 and (c == "," or (to_eol and c == "\n")):
            break
        i += 1
    return src[pos:i].strip()


def _enclosing_call(src: str, pos: int) -> str | None:
    depth, i = 0, pos
    while i > 0:
        i -= 1
        c = src[i]
        if c == ")":
            depth += 1
        elif c == "(":
            if depth == 0:
                j = i
                while j > 0 and (src[j - 1].isalnum() or src[j - 1] == "_"):
                    j -= 1
                return src[j:i] or None
            depth -= 1
    return None


_TESTABLE_FAMILY = {"testable", "testableResting", "testableClickable", "testableWithHandler",
                    "testableCombinedClickable", "testTag", "rememberTextInputDriver"}
FUN_HEAD = re.compile(r"\bfun\s+(?:<[^<>]*>\s*)?((?:[\w<>?,. ]*?\.)?)([A-Za-z_]\w*)\s*\(")
_CALL_RE = re.compile(r"\b([A-Za-z_]\w*)\s*\(")
_TMPL_SLOT = re.compile(r"\$\{(\w+)\}|\$(\w+)")


def _arg_end(src: str, pos: int, to_eol: bool) -> int:
    i, depth = pos, 0
    while i < len(src):
        c = src[i]
        if c == '"':
            i = _skip_string(src, i)
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            if depth == 0:
                break
            depth -= 1
        elif depth == 0 and (c == "," or (to_eol and c == "\n")):
            break
        i += 1
    return i


class _Args(list):
    """The arguments of a call: (name or None, expression, offset). `trailing` is True when a lambda follows the `)`."""
    trailing = False


def _call_args(src: str, open_idx: int) -> "_Args":
    """The arguments of the call whose `(` is at `open_idx`: (name or None, expression, offset of expression)."""
    out, pos = _Args(), open_idx + 1
    while pos < len(src):
        end = _arg_end(src, pos, False)
        raw = src[pos:end]
        lead = len(raw) - len(raw.lstrip())
        expr = raw.strip()
        nm = re.match(r"(\w+)\s*=(?!=)\s*", expr)
        if nm:
            out.append((nm.group(1), expr[nm.end():], pos + lead + nm.end()))
        elif expr:
            out.append((None, expr, pos + lead))
        if end >= len(src) or src[end] == ")" or src[end] in "]}":
            out.trailing = end < len(src) and src[end] == ")" and src[end + 1:end + 40].lstrip(" \t").startswith("{")
            break
        pos = end + 1
    return out


def _split_params(text: str) -> list[str]:
    parts, depth, cur, prev = [], 0, "", ""
    for c in text:
        if c in "(<[{":
            depth += 1
        elif c in ")>]}" and not (c == ">" and prev == "-"):    # `->` closes nothing
            depth -= 1
        prev = c
        if c == "," and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += c
    if cur.strip():
        parts.append(cur)
    return parts


def _fun_body(src: str, close: int, fun_start: int) -> tuple[str, int]:
    """(the text of a function after its parameter list, where it ends): a `{}` body or an `=` expression."""
    m = re.compile(r"\s*(?::\s*[^={]+?)?\s*([{=])").match(src, close + 1)
    if not m:
        return "", close + 1
    if m.group(1) == "{":
        depth, i = 1, m.end()
        while i < len(src) and depth:
            if src[i] == '"':
                i = _skip_string(src, i)
                continue
            depth += {"{": 1, "}": -1}.get(src[i], 0)
            i += 1
        return src[m.end():i - 1], i
    ls = src.rfind("\n", 0, fun_start) + 1
    indent = len(src[ls:fun_start]) - len(src[ls:fun_start].lstrip())
    i, depth = m.end(), 0
    while i < len(src):
        c = src[i]
        if c == '"':
            i = _skip_string(src, i)
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "\n" and depth <= 0:
            e = src.find("\n", i + 1)
            line = src[i + 1:len(src) if e == -1 else e]
            if not line.strip() or len(line) - len(line.lstrip()) <= indent and not line.lstrip().startswith((".", "?:", "+", ")")):
                break
        i += 1
    return src[m.end():i], i


def _split_if(expr: str) -> tuple[str, str] | None:
    """`if (c) A else B` -> (A, B); None when `expr` is no such expression."""
    im = re.match(r"if\s*\(", expr)
    if not im:
        return None
    d, i = 1, im.end()
    while i < len(expr) and d:
        if expr[i] == '"':
            i = _skip_string(expr, i)
            continue
        d += {"(": 1, ")": -1}.get(expr[i], 0)
        i += 1
    rest, k, d = expr[i:].strip(), 0, 0
    while k < len(rest):
        if rest[k] == '"':
            k = _skip_string(rest, k)
            continue
        d += {"(": 1, ")": -1, "{": 1, "}": -1}.get(rest[k], 0)
        if d == 0 and re.match(r"\belse\b", rest[k:]) and (k == 0 or rest[k - 1].isspace()):
            a, b = rest[:k].strip(), rest[k + 4:].strip()
            return (a, b) if a and b else None
        k += 1
    return None


_COMMENT_OR_STRING = re.compile(r'"(?:[^"\\\n]|\\.)*"|//[^\n]*|/\*.*?\*/', re.S)


def _blank_comments(src: str) -> str:
    """`src` with comments turned to spaces (offsets and newlines kept); strings are left alone."""
    if "//" not in src and "/*" not in src:
        return src
    return _COMMENT_OR_STRING.sub(
        lambda m: m.group(0) if m.group(0)[0] == '"' else re.sub(r"[^\n]", " ", m.group(0)), src)


_BLANKED: dict[Path, str] = {}


def _blanked(path: Path) -> tuple[str, str]:
    """(raw text, text with comments blanked), read and blanked once per file."""
    if path in _BLANKED:
        return _BLANKED[path]
    raw = path.read_text(encoding="utf-8")
    out = (raw, _blank_comments(raw))
    if path in _TREE_SET():
        _BLANKED[path] = out
    return out


def _parse_helpers(src: str, file: Path | None = None) -> list[dict]:
    """Every function of a file: its parameters (String ones, and their defaults), receiver, object, body, span,
    and the calls its body makes. Flow is worked out by `_flow`."""
    decls = []
    objs = [(m.group(2) or "", m.end(), 0) for m in OBJECT_HEAD.finditer(src) if m.group(2)]
    spans = []
    for name, s, _ in objs:
        depth, i = 1, s
        while i < len(src) and depth:
            depth += {"{": 1, "}": -1}.get(src[i], 0)
            i += 1
        spans.append((name, s, i))
    for m in FUN_HEAD.finditer(src):
        name = m.group(2)
        if name in _TESTABLE_FAMILY:
            continue
        depth, i = 1, m.end()
        while i < len(src) and depth:
            if src[i] == '"':
                i = _skip_string(src, i)
                continue
            depth += {"(": 1, ")": -1}.get(src[i], 0)
            i += 1
        params, strs, defaults, req, fn_last = [], set(), {}, [], False
        for part in _split_params(src[m.end():i - 1]):
            pm = re.match(r"\s*(?:@\w+(?:\([^)]*\))?\s+)*(?:vararg\s+|noinline\s+|crossinline\s+)?(\w+)\s*:\s*(\S[^=]*?)\s*(?:=\s*(.*))?$",
                          part, re.S)
            if pm:
                params.append(pm.group(1))
                if pm.group(3) is None and not re.match(r"\s*(?:@\w+(?:\([^)]*\))?\s+)*vararg\b", part):
                    req.append(pm.group(1))           # no default: a call must give it
                fn_last = "->" in pm.group(2)
                if re.match(r"String\??$", pm.group(2).strip()):
                    strs.add(pm.group(1))
                    if pm.group(3) is not None:
                        defaults[pm.group(1)] = pm.group(3).strip()
        body, end = _fun_body(src, i - 1, m.start())
        enc = [n for n, s, e in spans if s <= m.start() < e]
        decls.append({"name": name, "file": file, "params": params, "strs": strs, "defaults": defaults,
                      "req": req, "fn_last": fn_last, "ext": bool(m.group(1).strip()), "obj": enc[-1] if enc else None,
                      "span": (m.start(), end), "body": body, "tag": set(), "slot": set(), "tmpl": [], "handed": set(),
                      "calls": None, "unfilled": set(), "filled": set()})
    return decls


def _index(decls: list[dict]) -> dict[str, list[dict]]:
    out: dict[str, list[dict]] = {}
    for d in decls:
        out.setdefault(d["name"], []).append(d)
    return out


def _bind(d: dict, args: list) -> dict | None:
    """param -> (expression, offset) for the call's arguments against one declaration; None when they do not fit.
    A positional argument is bound by its ordinal in the list (Kotlin's rule), a named one by its name. A parameter
    with no default must be given, except a trailing function-type parameter when a lambda follows the call."""
    params, out = d["params"], {}
    for i, (name, expr, at) in enumerate(args):
        if name is None:
            if i >= len(params):
                return None
            out[params[i]] = (expr, at)
        else:
            if name not in params:
                return None
            out[name] = (expr, at)
    for q in d["req"]:
        if q not in out and not (q == params[-1] and d["fn_last"] and getattr(args, "trailing", False)):
            return None
    return out


_SLOT_ANY = re.compile(r"\$\{([^{}]*)\}|\$([A-Za-z_]\w*)")


def _fill(raw: str, values: dict[str, str]) -> tuple[str, set]:
    """A tag template (as written) with the slots `values` names filled: (the tag, the slots filled). A slot is
    filled only when it is bare (`$p`, `${p}`) or `${p.lowercase()}` / `${p.uppercase()}`, which apply the
    transform; any other transformed slot (`${f(p)}`, `${p.take(3)}`) is not a fill and stays a slot. A value that
    carries a `$x` of its own goes in as `${x}` when a word character follows, so `community_$which` into
    `${tagPrefix}_note` is `community_${which}_note`, not the slot `$which_note`."""
    done: set = set()

    def sub(m):
        inner, tf = m.group(1), ""
        if inner is None:
            name = m.group(2)
        else:
            mm = re.fullmatch(r"(\w+)(?:\.(lowercase|uppercase)\(\))?", inner.strip())
            if not mm:
                return m.group(0)
            name, tf = mm.group(1), mm.group(2) or ""
        if name not in values or (tf and "$" in values[name]):
            return m.group(0)
        v = values[name]
        v = v.lower() if tf == "lowercase" else v.upper() if tf == "uppercase" else v
        if "$" in v and re.match(r"\w", raw[m.end():m.end() + 1]):
            v = re.sub(r"\$([A-Za-z_]\w*)", r"${\1}", v)
        done.add(name)
        return v
    return _normalise(_SLOT_ANY.sub(sub, raw), None), done


def _fill_value(e: str):
    """The literal an argument expression gives a slot, or None when it is not a plain string."""
    return e[1:-1] if STRICT_LIT.match(e) or re.fullmatch(r'"[A-Za-z0-9_]*"', e) else None


def _fillstate(index: dict[str, list[dict]], only: list[dict] | None = None) -> None:
    """For each tag template of a declaration: is it filled by every call (a literal for each slot that the
    declaration's parameters name, or a default for an omitted one) and by at least one thing? `filled` holds the
    templates that are; `unfilled` the ones some call cannot fill (a local, an expression, an overload the call
    does not pick alone). A template in `filled` and not in `unfilled` is the function's construction: its fills
    are the tags, so the template itself is not counted as one."""
    mine = None if only is None else {id(d) for d in only}
    every = only if only is not None else [d for decls in index.values() for d in decls]
    for d in every:
        d["filled"], d["unfilled"] = set(), set()
        for t, slots, raw in d["tmpl"]:
            if all(_fill_value(d["defaults"].get(q, "")) is not None for q in slots):
                d["filled"].add(t)                    # the defaults fill it by themselves
    for c in every:
        for callee, args in c["calls"] or []:
            if not callee:
                continue
            cand = index.get(callee, [])
            if mine is not None:
                cand = [x for x in cand if id(x) in mine] or cand       # a file's own function over the tree's
            fit = [(x, b) for x in cand if x is not c and (b := _bind(x, args)) is not None]
            for x, b in fit:
                if not x["tmpl"] or (mine is not None and id(x) not in mine):
                    continue
                for t, slots, raw in x["tmpl"]:
                    ok = len(fit) == 1
                    for q in slots:
                        if q in b:
                            v = _fill_value(b[q][0])
                            ok = ok and v is not None and q in _fill(raw, {q: v})[1]
                        else:
                            ok = ok and _fill_value(x["defaults"].get(q, "")) is not None
                    (x["filled"] if ok else x["unfilled"]).add(t)


def _flow(index: dict[str, list[dict]], only: list[dict] | None = None) -> None:
    """Mark, in each declaration, the String parameters that are tags (handed whole to a `testable(...)` call, to a
    tag parameter of another helper, or as either branch of an `if`) and the ones that are slots of a tag
    template in the body (`"btn_${op}_x"`). Worked to a fixed point; a `tag =` named argument of a call that is
    neither of the testable family nor a helper (a log tag) is nothing."""
    names = set(index)
    mine = None if only is None else {id(d) for d in only}
    for decls in index.values():
        for d in decls:
            if d["calls"] is not None or (mine is not None and id(d) not in mine):
                continue
            body, d["calls"] = d["body"], []
            for m in TAG_OPEN.finditer(body):
                if m.group(0).lstrip().startswith("tag") and _enclosing_call(body, m.start()) not in _TESTABLE_FAMILY:
                    continue
                d["calls"].append(("", _arg_expr(body, m.end(), m.group(0).lstrip().startswith("tag"))))
            for m in _CALL_RE.finditer(body):
                if m.group(1) in names and not _DECL_TAIL.search(body[max(0, m.start() - 48):m.start()]):
                    d["calls"].append((m.group(1), _call_args(body, m.end() - 1)))

    def take(d, expr, as_tag):
        """One expression in a tag position of declaration `d`; True when it taught us something."""
        changed = False
        if expr in d["strs"]:
            if expr not in d["tag"]:
                d["tag"].add(expr)
                changed = True
            return changed
        br = _split_if(expr)
        if br:
            return take(d, br[0], as_tag) | take(d, br[1], as_tag)
        if expr.startswith('"') and _skip_string(expr, 0) == len(expr):
            t = _normalise(expr[1:-1], None)
            slots = _slots(t) & d["strs"]
            if slots and TAGCHARS.match(t) and (t, tuple(sorted(slots))) not in [x[:2] for x in d["tmpl"]]:
                d["tmpl"].append((t, tuple(sorted(slots)), expr[1:-1]))
                d["slot"] |= slots
                changed = True
        return changed

    def hand_on(d, c, b):
        """A parameter of `d` handed on whole for a slot of `c`: what `c` builds from it, a call of `d` builds too
        (`RefreshAction(tagPrefix)` hands it to `OffReason`, which draws `${tagPrefix}__reason`)."""
        changed = False
        for _, slots, raw in list(c["tmpl"]):
            to = {q: "${" + b[q][0] + "}" if b[q][0] in d["strs"] else _fill_value(b[q][0]) for q in slots if q in b}
            if len(to) < len(slots) or not all(v and _slots(v) <= d["strs"] for v in to.values()):
                continue
            new = re.sub(r"\$\{(\w+)\}|\$(\w+)", lambda m: to.get(m.group(1) or m.group(2), m.group(0)), raw)
            t, got = _normalise(new, None), tuple(sorted(set().union(*(_slots(v) for v in to.values()))))
            if got and TAGCHARS.match(t) and (t, got) not in [x[:2] for x in d["tmpl"]]:
                d["tmpl"].append((t, got, new))
                d["slot"] |= set(got)
                if "tagPrefix" in slots or raw in c["handed"]:
                    d["handed"].add(new)          # still the shared part's own tag, so not counted as this page's prefix
                changed = True
        return changed

    for _ in range(10):
        changed = False
        for decls in index.values():
            for d in decls:
                if mine is not None and id(d) not in mine:
                    continue
                for callee, args in d["calls"]:
                    if callee == "":
                        changed |= take(d, args, True)
                        continue
                    cands = [c for c in index[callee] if c is not d]
                    fit = [(c, b) for c in cands if (b := _bind(c, args)) is not None]
                    if not fit:
                        continue
                    for i, (name, expr, at) in enumerate(args):
                        if all((name if name is not None else c["params"][i]) in c["tag"] for c, _ in fit):
                            changed |= take(d, expr, True)
                    if len(fit) == 1 and fit[0][0]["tmpl"]:
                        changed |= hand_on(d, *fit[0])
        if not changed:
            break
    _fillstate(index, only)


_FULL: dict = {}


def _all_helpers(roots=None) -> dict[str, list[dict]]:
    """Every function of the roots by name (all overloads, tag or not), flow worked once over the whole tree."""
    key = tuple(str(r) for r in (roots or KOTLIN_ROOTS))
    if roots is not None:
        _FULL.pop(key, None)
    if key not in _FULL:
        decls = []
        for f in _tree_files(roots):
            decls += _parse_helpers(_blanked(f)[1], f)
        index = _index(decls)
        _flow(index)
        _FULL[key] = index
    return _FULL[key]


class _Lookup:
    """Declarations a call resolves against: the file's own of that name if it has any, else the tree's."""

    def __init__(self, own: dict[str, list[dict]], glob: dict[str, list[dict]]):
        self.own, self.glob = own, glob

    def get(self, name: str):
        return self.own.get(name) or self.glob.get(name)


def _own_helpers(path: Path, src: str, glob: dict, indexed: bool) -> tuple[_Lookup, list[dict]]:
    """(lookup, the file's own declarations). A file outside the roots is flowed alone against the tree's, which
    is at its fixed point and is not touched."""
    if indexed:
        by_file = _FULL.get(("byfile", id(glob)))
        if by_file is None:
            by_file = {}
            for ds in glob.values():
                for d in ds:
                    by_file.setdefault(d["file"], []).append(d)
            _FULL[("byfile", id(glob))] = by_file
        own = by_file.get(path, [])
        return _Lookup(_index(own), glob), own
    own = _parse_helpers(src, path)
    merged = dict(glob)
    for d in own:
        merged[d["name"]] = merged.get(d["name"], []) + [d]
    _flow(merged, only=own)
    return _Lookup(_index(own), glob), own


def _enclosing(decls: list[dict], pos: int) -> dict | None:
    best = None
    for d in decls:
        if d["span"][0] <= pos < d["span"][1] and (best is None or d["span"][0] > best["span"][0]):
            best = d
    return best


_SCANS: dict[Path, "Scan"] = {}
_DECL_TAIL = re.compile(r"\b(?:fun|val|var|class|interface)\s+(?:[\w.<>]+\.)?$")


def kotlin_tag_refs(path: Path, objects: dict[str, list[dict]] | None = None, helpers: dict | None = None) -> Scan:
    """What one Kotlin file draws, as far as a scan with `re` can say.

    The literals the scan has always read (`TAG_CALL`, `TAG_ARG`) are read exactly as before. On top of them,
    at the same positions: `Obj.NAME` of a `const val`, `Obj.fn(x)` of a one-line builder (a `$` template keeps
    its `$`, as a written literal does), a `tagPrefix` expanded by what its callee draws, and any other
    `Obj.NAME` of a known object anywhere in the file whose value is tag-shaped (a named argument such as
    `loadingTag = Obj.X`). A literal, constant, builder or `if` of them passed for a parameter of a helper that
    is a tag (by name or by position) is a tag at the call; one passed for a parameter that a tag template
    names (`"btn_${op}_x"`) fills that template; a String default of such a parameter is a tag of the declaring
    file. A file's own objects and functions take precedence over the tree's; two objects of one name that
    disagree on a member are reported, not picked between.

    Failing loudly: a reference no object defines, a constant or builder that is not a plain string, a
    prefix handed to a callee `PREFIX_CALLEES` does not know, and (`unreadable`) an expression in a tag
    position that is none of a literal, a resolved reference or a local."""
    cache = objects is None and helpers is None and path in _TREE_SET()
    if cache and path in _SCANS:
        return _SCANS[path]
    raw, src = _blanked(path)
    glob = _all_objects() if objects is None else objects
    hglob = _all_helpers() if helpers is None else helpers
    indexed = path in _TREE_SET() if helpers is None else any(d["file"] == path for ds in hglob.values() for d in ds)
    hidx, own_decls = _own_helpers(path, src, hglob, indexed)
    own = _parse_objects(src)
    unresolved: list[str] = []
    unreadable: list[str] = []
    uses: list[str] = []
    via: set = set()
    tags: set = set()
    seen: set = set()          # start offsets of references already read at a tag position
    lines = [m.start() for m in re.finditer("\n", src)]

    def line_of(p):
        return bisect.bisect_left(lines, p) + 1

    def not_code(p):
        """The opener is in a string or a declaration, not a call."""
        pre = src[src.rfind("\n", 0, p) + 1:p]
        if pre.count('"') % 2 == 1:
            return True
        w = src[max(0, p - 48):p]
        return ("fun" in w or "val" in w or "var" in w or "class" in w or "interface" in w) and bool(_DECL_TAIL.search(w))

    def cands(objname):
        return own.get(objname) or glob.get(objname) or []

    def own_all():
        return [d for ds in own.values() for d in ds]

    def resolve(expr: str, at: int, what: str):
        """(value | None, kind) for a reference expression; None with a report when it is unreadable."""
        m = REF_EXPR.match(expr)
        if not m:
            return None, "other"
        qual, name, args = m.group(1), m.group(2), m.group(3)
        call = "(" in expr[m.start(2):] and expr.rstrip().endswith(")") and args is not None
        if qual is None and not call and name[:1].islower():
            return None, "local"
        if qual is not None and qual.split(".")[0][:1].islower():
            return None, "local"                  # `it.tag`, `req.id`: a property of a value
        if qual is None:
            ds = own_all() or glob.get("", [])
            ds = ds if _lookup(ds, "fun" if call else "const", name)[0] != "missing" else ds + glob.get("", [])
            where = f"`{name}`"
        else:
            obj = qual.split(".")[-1]
            ds = cands(obj)
            where = f"{qual}.{name}"
            if not ds:
                unresolved.append(f"line {line_of(at)}: {where}{'(…)' if call else ''} in a {what} position, and no object "
                                  f"`{obj}` is declared in the Kotlin roots")
                return None, "reported"
        st, val = _lookup(ds, "fun" if call else "const", name)
        if st == "ok":
            return (val[1] if call else val), "ok"
        why = {"ambiguous": "is declared twice with different values",
               "bad": ("is a function that is not a one-line builder whose template interpolates only its own "
                       "parameters as `$x`, `${x}` or `${f(x)}`") if call else
                      "is a `const val` that is not one plain string (a `+`, a call, an unknown `$`)",
               "missing": "is not declared by any such object"}[st]
        unresolved.append(f"line {line_of(at)}: {where}{'(…)' if call else ''} in a {what} position {why}")
        return None, "reported"

    def add(t: str, counted: bool = True) -> None:
        tags.add(t)
        via.add(t)
        if counted:
            uses.append(t)

    def helper_template(t: str, at: int) -> bool:
        """A template whose every slot is a String parameter of the enclosing function, and that every call of the
        function fills (`_fillstate`), is that function's construction: its fills are the tags, not the template."""
        enc, tn = _enclosing(own_decls, at), _normalise(t, None)
        return bool(enc and tn in enc["filled"] and tn not in enc["unfilled"] and _slots(tn) <= enc["strs"])

    lit_list = [(mm.group(1), mm.start()) for rx in (TAG_CALL, TAG_ARG) for mm in rx.finditer(raw)]
    own_tmpl, kept_tmpl = set(), set()
    for t, at in lit_list:
        (own_tmpl if "$" in t and helper_template(t, at) else kept_tmpl).add(t)
    own_tmpl -= kept_tmpl
    lits = {t for t, _ in lit_list} - own_tmpl
    lit_uses = [t for t, _ in lit_list if t not in own_tmpl]
    tags |= lits

    def read_expr(expr: str, at: int, add_strict: bool) -> None:
        """One expression in a tag position: a literal, a resolved reference, a local, or unreadable."""
        if STRICT_LIT.match(expr):
            if add_strict and not ("$" in expr and helper_template(expr[1:-1], at)):
                add(expr[1:-1])                   # at a tag position TAG_CALL / TAG_ARG have read it already
            return
        if expr == "null":
            return
        br = _split_if(expr)
        if br:                                    # `if (c) A else B`: both branches are tags, each read as one
            read_expr(br[0], at, True)
            read_expr(br[1], at, True)
            return
        if expr.startswith('"') and _skip_string(expr, 0) == len(expr):
            t = _normalise(expr[1:-1], None)
            if TAGCHARS.match(t) and "$" in t:
                if helper_template(t, at):
                    return
                add(t, counted=False)
            else:
                unreadable.append(f"line {line_of(at)}: {expr.split(chr(10))[0][:60]}")
            return
        val, kind = resolve(expr, at, "tag")
        if kind == "ok":
            seen.add(at)
            if TAGCHARS.match(val):
                add(val)
            else:
                unresolved.append(f"line {line_of(at)}: `{expr}` resolves to `{val}`, which is not a tag")
        elif kind == "other":
            unreadable.append(f"line {line_of(at)}: {expr.split(chr(10))[0][:60]}")

    for m in TAG_OPEN.finditer(src):
        if not_code(m.start()):
            continue
        expr = _arg_expr(src, m.end(), to_eol=m.group(0).lstrip().startswith("tag"))
        if not expr or re.match(r"\w+\s*=(?!=)", expr):
            continue                              # a named first argument: the `tag =` opener reads it
        read_expr(expr, m.end(), False)

    # A helper whose string parameter is a tag, or that names a parameter in a tag template: what a call passes
    # for it is a tag here.
    for m in _CALL_RE.finditer(src):
        decls = hidx.get(m.group(1))
        if not decls or not_code(m.start()):
            continue
        pre = src[max(0, m.start() - 80):m.start()].rstrip()
        if pre.endswith("."):
            recv = re.search(r"(\w+)\s*$", pre[:-1])
            r = recv.group(1) if recv else ""
            if r != "this":
                decls = [d for d in decls if d["ext"] or d["obj"] == r]   # `x.f(`: an extension, or a member of object `x`
        args = _call_args(src, m.end() - 1)
        fit = [(d, b) for d in decls if (b := _bind(d, args)) is not None]
        if not fit:
            continue
        for i, (name, expr, at) in enumerate(args):
            if name in ("tag", "tagPrefix") or not expr:
                continue
            if all((name if name is not None else d["params"][i]) in d["tag"] for d, _ in fit):
                read_expr(expr, at, True)
        if len(fit) == 1 and fit[0][0]["tmpl"]:
            d, b = fit[0]
            lit = {p: v for p, (e, _) in b.items() if (v := _fill_value(e)) is not None}
            for _, _, rawt in d["tmpl"]:
                tag, done = _fill(rawt, lit)
                if done and "$" in tag and helper_template(tag, m.start()):
                    continue                          # this function hands its own parameter on: its calls fill it
                if done:                              # a `tagPrefix` fill is owned by construction: not counted
                    add(tag, counted="tagPrefix" not in done and rawt not in d["handed"])
    # A String default of a tag parameter is a tag of the file that declares it; of a slot parameter, it fills the template.
    for d in own_decls:
        for p in d["tag"]:
            dv = d["defaults"].get(p)
            if dv and STRICT_LIT.match(dv):
                add(dv[1:-1])
        dl = {p: v[1:-1] for p, v in d["defaults"].items() if p in d["slot"] and STRICT_LIT.match(v)}
        for _, _, rawt in d["tmpl"]:
            tag, done = _fill(rawt, dl) if dl else ("", set())
            if done:
                add(tag, counted="tagPrefix" not in done)

    for m in PREFIX_OPEN.finditer(src):
        if not_code(m.start()):
            continue
        expr = _arg_expr(src, m.end(), to_eol=True)
        callee = _enclosing_call(src, m.start())

        def prefixes(e: str, at: int) -> list[str]:
            """The prefixes an expression gives: a literal, a resolved constant, or each branch of an `if`."""
            br = _split_if(e)
            if br:
                a = max(src.find(br[0], at), at)
                return prefixes(br[0], a) + prefixes(br[1], max(src.find(br[1], a), a))
            if STRICT_LIT.match(e):
                return [e[1:-1]]
            if REF_EXPR.match(e) and not e.startswith('"'):
                seen.add(at)
                v, kind = resolve(e, at, "tagPrefix")
                return [v] if v else []
            return []                             # a template or an expression: a dynamic prefix, nothing to expand
        for p in prefixes(expr, m.end()):
            if not PLAIN_PREFIX.match(p):
                continue
            if callee not in PREFIX_CALLEES:
                unresolved.append(f"line {line_of(m.start())}: tagPrefix `{p}` is handed to `{callee}`, whose tags this "
                                  "gate does not know; add it to PREFIX_CALLEES from its Kotlin")
                continue
            for t in PREFIX_CALLEES[callee]:
                add(t.replace("{p}", p), counted=False)

    # Second sweep: a known object's tag-shaped member referenced anywhere in this file.
    for m in re.finditer(r"\b((?:[A-Z]\w*\.)+)([A-Za-z_]\w*)\b(\()?", src):
        if m.start() in seen or src[:m.start()].rstrip().endswith(("import", "package")):
            continue
        objname = m.group(1).rstrip(".").split(".")[-1]
        if not objname.endswith("Tags"):          # a tag object; a reason id, a setting key or an env name is not a tag
            continue
        ds = cands(objname)
        if not ds:
            continue
        st, val = _lookup(ds, "fun" if m.group(3) else "const", m.group(2))
        if m.group(3) and st == "ok":
            val = val[1]
        if st == "ok" and TAGCHARS.match(val) and "_" in val and val[:1].isalpha():
            # counted by the ratchet only where the argument says it is a tag (`loadingTag = Obj.X`)
            add(val, counted=bool(re.search(r"\b\w*[Tt]ag\w*\s*=\s*$", src[max(0, m.start() - 60):m.start()])))
    out = Scan(tags, sorted(set(unresolved)), via - lits, uses, unreadable, lit_uses)
    if cache:
        _SCANS[path] = out
    return out


def _TREE_SET() -> set:
    if "set" not in _FULL:
        _FULL["set"] = set(_tree_files())
    return _FULL["set"]


def check_prefix_callees(table: dict[str, list[str]] | None = None) -> list[str]:
    """Each row of PREFIX_CALLEES against the Kotlin of its callee: the tags the callee builds from `tagPrefix`
    (string literals in its body that name it, calls of an object's builder with it, and what the callees it hands
    the prefix on to build). A row with a tag the Kotlin does not draw, or the Kotlin with a tag the row lacks, is
    a problem. A `${...}` that is not a bare name matches any slot."""
    table = PREFIX_CALLEES if table is None else table
    index = _all_helpers()
    objects = _all_objects()

    def built(name: str, seen: frozenset = frozenset()) -> set[str] | None:
        decls = [d for d in index.get(name, []) if "tagPrefix" in d["params"] or "prefix" in d["params"]]
        if not decls or name in seen:
            return None
        out: set[str] = set()
        for d in decls[:1]:
            p = "tagPrefix" if "tagPrefix" in d["params"] else "prefix"
            body = d["body"]
            i = 0
            while i < len(body):                  # string literals, quotes inside `${}` allowed
                if body[i] != '"':
                    i += 1
                    continue
                j = _skip_string(body, i)
                lit = body[i + 1:j - 1]
                i = j
                if "${" + p + "}" in lit or "$" + p in lit:
                    t = lit.replace("${" + p + "}", "{p}").replace("$" + p, "{p}")
                    t = re.sub(r"\$\{(?:[^{}]|\{[^{}]*\})*\}", "$*", t)    # a slot that is no bare name
                    out.add(t)
            for m in re.finditer(r"\b([A-Z]\w*)\.(\w+)\(\s*" + p + r"\b[^()]*\)", body):
                st, val = _lookup(objects.get(m.group(1), []), "fun", m.group(2))
                if st == "ok":
                    tmpl = val[1]
                    first = re.findall(r"\$\{?(\w+)", tmpl)[:1]      # the builder's first parameter is the prefix
                    out.add(re.sub(r"\$\{?" + first[0] + r"\}?", "{p}", tmpl, count=1) if first else tmpl)
            for m in _CALL_RE.finditer(body):
                if m.group(1)[:1].isupper() and any(n == "tagPrefix" and e == p for n, e, _ in _call_args(body, m.end() - 1)):
                    sub = built(m.group(1), seen | {name})
                    if sub:
                        out |= sub
        return out

    problems = []
    for name, row in table.items():
        want = built(name)
        if want is None:
            problems.append(f"PREFIX_CALLEES row `{name}`: no function of that name takes a `tagPrefix` in the Kotlin roots")
            continue
        norm = lambda t: re.sub(r"_fact_[123]$", "_fact_$*", t)
        have = {norm(t) for t in row}
        want = {norm(t) for t in want}

        def matches(t: str, pats: set[str]) -> bool:
            return any(re.fullmatch(re.escape(q).replace(re.escape("$*"), r"\$\w+"), t) or t == q for q in pats) or \
                any(re.fullmatch(re.escape(t).replace(re.escape("$*"), r"\$\w+"), q) for q in pats)
        extra = sorted(t for t in have if not matches(t, want))
        lack = sorted(t for t in want if not matches(t, have))
        if extra or lack:
            problems.append(f"PREFIX_CALLEES row `{name}` has drifted from its Kotlin: row-only {extra}, Kotlin-only {lack}")
    return problems


def kotlin_literals(path: Path) -> set[str]:
    return kotlin_tag_refs(path).tags


DRAFT_FENCE = re.compile(r"^```yaml csd5-draft(?::[a-z_]+)?[ \t]*\n(.*?)^```", re.S | re.M)
DRAFT_ID = re.compile(r"\bid:\s*([a-z0-9_]+)")


def draft_ids(path: Path) -> set[str]:
    """Instance and act ids a card holds under a `yaml csd5-draft` fence.

    A draft fence is not gated: it holds blocks that cannot pass yet for a reason
    the card states (a cell CC changes at its next pin, a registry draft not yet
    pinned). The one thing read from it is which ids it names, so a Kotlin tag
    whose instance is drafted is reported as drafted and not as unaccounted. A tag
    is excused only by an id that is really written in such a fence."""
    return {i for body in DRAFT_FENCE.findall(path.read_text(encoding="utf-8")) for i in DRAFT_ID.findall(body)}


def mine_tags(m: "Model", tags) -> set[str]:
    """The tags that carry the card's surface word: the ones the card is asked to account for."""
    return {t for t in tags if f"_{m.surface}_" in f"_{t}_" or t.split("_", 1)[-1].startswith(m.surface + "_")}


def unclaimed_by_file(models: list) -> dict[str, list[str]]:
    """Per Kotlin file some card names, the tags it draws that no card accounts for (not in any card's derived
    tags or `was:`) and that carry no card's surface word, which the card would be asked for. A card is not
    demanded these; their count per file may only fall."""
    claimed: set[str] = set()
    named: dict[str, list] = {}
    for m in models:
        claimed |= set(m.all_tags()) | {o for o, _ in m.was_map()}
        for rel in m.kotlin:
            named.setdefault(rel, []).append(m)
    out = {}
    for rel, ms in sorted(named.items()):
        f = ROOT / rel
        if not f.exists():
            continue
        tags = kotlin_tag_refs(f).tags
        left = sorted(tags - claimed - set().union(*(mine_tags(m, tags) for m in ms)))
        if left:
            out[rel] = left
    return out


def check_kotlin(m: Model, drafted: set[str] | None = None) -> list[str]:
    problems = []
    if not m.kotlin:
        return [f"{m.card}: csd:view names no `kotlin:` file, so no tag is tied to the code"]
    literals: set[str] = set()
    for rel in m.kotlin:
        f = ROOT / rel
        if not f.exists():
            problems.append(f"{m.card}: csd:view names `{rel}`, which does not exist")
            continue
        scan = kotlin_tag_refs(f)
        found = scan.tags
        for u in scan.unresolved:
            problems.append(f"{m.card}: `{rel}` {u}")
        if not found:
            problems.append(f"{m.card}: no tag literal parsed from `{rel}`; the scan is broken or the file has none")
        literals |= found
    mine = mine_tags(m, literals)
    olds = {old for old, _ in m.was_map()}
    derived = set(m.all_tags())
    for t in sorted(mine - olds - derived):
        # prefix_surface_instance: the instance is what a draft fence names.
        instance = t.split(f"_{m.surface}_", 1)[-1].split("__", 1)[0].split(".", 1)[0]
        if drafted and instance in drafted:
            continue
        problems.append(f"{m.card}: Kotlin has tag `{t}` and the model accounts for it nowhere")
    for t in sorted(olds - literals):
        problems.append(f"{m.card}: the model says the old tag is `{t}` and no named Kotlin file has it")
    return problems


def _tree_scans(roots=None) -> dict[Path, "Scan"]:
    """One scan per Kotlin file of the roots, each computed once (the default roots share the module cache)."""
    if roots is None:
        return {f: kotlin_tag_refs(f) for f in _tree_files()}
    objects, helpers = _all_objects(roots), _all_helpers(roots)
    return {f: kotlin_tag_refs(f, objects, helpers) for f in _tree_files(roots)}


def scan_prefixes(reg: dict, roots=None) -> dict[str, int]:
    """Tags in the client's Kotlin whose first word no primitive owns, one per use site: a written literal, or a
    constant or one-line builder at a tag position (the constants were invisible to this count until a card
    needed them; a tag moved into a `const val` must not fall out of the ratchet). A `tagPrefix` expansion is
    owned by construction and is not counted."""
    owned = set(reg["shell_prefixes"])
    for prim in reg["primitives"].values():
        owned |= set(prim["prefixes"])
    counts: dict[str, int] = {}
    files = 0
    scans = _tree_scans(roots)
    for f, scan in scans.items():
        files += 1
        for tag in scan.lits + scan.uses:
            first = re.split(r"[_$.{]", tag, maxsplit=1)[0]
            if first and first not in owned:
                counts[first] = counts.get(first, 0) + 1
    if files and not counts:
        raise CardError("prefix scan: Kotlin files were read and no unowned tag was found; the scan is broken")
    return dict(sorted(counts.items()))


def scan_unreadable(roots=None) -> dict[str, list[str]]:
    """Per Kotlin file, the expressions in a tag position that are none of a literal, a resolved reference or a
    local (`T.A + "_x"`, an `if`, a literal with `${a ?: "b"}`). The gate cannot say what tag they draw; the
    count of them may only fall."""
    out = {}
    for f, scan in _tree_scans(roots).items():
        bad = scan.unreadable
        if bad:
            out[str(f.relative_to(ROOT)) if f.is_relative_to(ROOT) else str(f)] = bad
    return dict(sorted(out.items()))


# ─── TLA+ ────────────────────────────────────────────────────────────────────

def _q(v: str) -> str:
    return '"' + v + '"'


def _set(vals) -> str:
    return "{" + ", ".join(_q(v) for v in vals) + "}"


class Tla:
    """The same model as one self-contained TLA+ module. Every value is a string
    and the whole state is one record, so each transition is a function."""

    def __init__(self, m: Model, ex: Explorer):
        self.m, self.ex = m, ex
        self.name = m.tla_name or m.card.replace("-", "")

    def g(self, tree, s="s", carry_as=None) -> str:
        kind = tree[0]
        if kind == "const":
            return "TRUE" if tree[1] else "FALSE"
        if kind == "and":
            return f"({self.g(tree[1], s, carry_as)} /\\ {self.g(tree[2], s, carry_as)})"
        if kind == "or":
            return f"({self.g(tree[1], s, carry_as)} \\/ {self.g(tree[2], s, carry_as)})"
        if kind == "not":
            return f"(~{self.g(tree[1], s, carry_as)})"
        name = tree[1]
        # `carry_as` names the answer record of ONE read (`own`). A member of another read in the
        # same `where:` (CSD-102 `detail.mods != not_sent or not edition.two`) is that read's
        # state, not a field of this answer: the record has no `two`, and TLC stops on it.
        own = getattr(self, "_own_read", None)
        mine = own is None or name.split(".")[0] == own
        if carry_as and self.m.kind[name] == "carry" and mine:
            term = f"{carry_as}.{name.split('.')[1]}"
        elif carry_as and self.m.kind[name] == "read" and mine:
            term = '"ok"'
        else:
            term = f"{s}.{self.m.tla[name]}"
        if kind == "eq":
            return f"({term} = {_q(tree[2])})"
        if kind == "ne":
            return f"({term} # {_q(tree[2])})"
        return f"({term} \\in {_set(tree[2])})"

    def f(self, name):
        return self.m.tla[name]

    def _snap_pairs(self, ans, s="s"):
        m = self.m
        out = []
        for v in m.answers[ans]:
            if m.locals[v]["type"] == "text":
                out.append(f'!.{self.f(f"{ans}@{v}")} = IF {s}.{self.f(v)} = "blank" THEN "blank" ELSE "same"')
            else:
                out.append(f'!.{self.f(f"{ans}@{v}")} = {s}.{self.f(v)}')
        return out

    def _unsnap_pairs(self, ans):
        return [f'!.{self.f(f"{ans}@{v}")} = "-"' for v in self.m.answers[ans]]

    def _reset_pairs(self, v):
        m = self.m
        out = [f"!.{self.f(v)} = {_q(m.init[v])}"]
        if m.locals[v]["type"] == "text":
            for ans, over in m.answers.items():
                if v in over:
                    out.append(f'!.{self.f(f"{ans}@{v}")} = IF @ \\in {{"same", "diff"}} THEN "diff" ELSE @')
        return out

    def _drop_pairs(self, name):
        m = self.m
        if name in m.reads:
            return ([f'!.{self.f(name)} = "idle"']
                    + [f'!.{self.f(f"{name}.{c}")} = "-"' for c in m.reads[name].get("carries") or {}]
                    + ([f'!.{self.f(f"{name}?again")} = "no"', f'!.{self.f(f"{name}?stale")} = "no"']
                       if name in m.reasked else [])
                    + self._unsnap_pairs(name))
        if name in m.previews:
            return [f'!.{self.f(name)} = "none"'] + self._unsnap_pairs(name)
        if name in m.flights:
            return [f'!.{self.f(name)} = "idle"']
        return self._reset_pairs(name)

    @staticmethod
    def _ex(s, pairs):
        return f"[{s} EXCEPT " + ", ".join(pairs) + "]" if pairs else s

    def eff(self, e, s) -> str:
        """One deterministic effect applied to the state expression `s`."""
        kind = _kind(e)
        arg = e[kind]
        if kind == "set":
            for var, val in arg.items():
                val = str(val).lower()
                s = f"Drop_{var}({s})" if self.m.locals[var]["type"] == "text" else f"Set_{var}_{val}({s})"
                self.used.add(("drop", var) if self.m.locals[var]["type"] == "text" else ("set", var, val))
            return s
        if kind == "toggle":
            self.used.add(("toggle", arg))
            return f"Toggle_{arg}({s})"
        if kind == "ask" and arg in self.m.collapsed_reads():
            return s                      # a read nothing observes keeps no status
        if kind == "ask":
            self.used.add(("ask", arg))
            return f"Ask_{arg}({s})"
        if kind == "reask" and arg in self.m.collapsed_reads():
            return s
        if kind == "reask":
            self.used.add(("ask", arg))
            self.used.add(("reask", arg))
            return f"Reask_{arg}({s})"
        if kind == "drop":
            for n in arg:
                self.used.add(("drop", n))
                s = f"Drop_{n}({s})"
            return s
        if kind == "open":
            self.used.add(("open", arg))
            return f"Open_{arg}({s})"
        return s    # leave

    def seq(self, effs, s) -> str:
        """The set of states a list of effects can end in, starting from `s`."""
        effs = list(effs or [])
        for i, e in enumerate(effs):
            if e.get("issue") in self.m.flights:
                self.used.add(("start", e["issue"]))
                s = f"Start_{e['issue']}({s})"
                continue
            if "issue" in e or "call" in e:
                rest = effs[i + 1:]
                bad, good = s, s
                if "call" in e:
                    self.used.add(("drop", e["call"]))
                    self.used.add(("call", e["call"]))
                    bad, good = f"Drop_{e['call']}({s})", f"Call_{e['call']}({s})"
                oks = list((e.get("_ok_kinds") or {"": e.get("on_ok") or []}).values())
                parts = [self.seq(list(e.get("on_fail") or []) + rest, bad)] + [self.seq(list(o) + rest, good) for o in oks]
                if "on_refused" in e:
                    # one branch per entry where the write lists `refusals:` (registry draft 8), one otherwise
                    for r in (e.get("_refused_kinds") or {"": e["on_refused"] or []}).values():
                        parts.append(self.seq(list(r) + rest, bad))
                return "(" + " \\cup ".join(parts) + ")"
            s = self.eff(e, s)
        return "{" + s + "}"

    def module(self, states: int) -> str:
        m, ex = self.m, self.ex
        self.used: set[tuple] = set()
        L: list[str] = []
        add = L.append
        actions: list[str] = []
        norm = "st"
        k = max(1, ex.norm_passes)

        def nk(expr):
            for _ in range(k):
                expr = f"Norm({expr})"
            return expr

        def into(setexpr):
            return "st' \\in {" + nk("t") + " : t \\in " + setexpr + "}"

        body: list[str] = []
        # reads answered by the node
        for r, rb in m.reads.items():
            if r in m.collapsed_reads():
                continue
            carries = list(rb.get("carries") or {})
            fields = ", ".join(f"{c} : {_set(m.domain[f'{r}.{c}'])}" for c in carries)
            self._own_read = r
            where = " /\\ ".join(self.g(w, "st", carry_as="a") for w in rb["_where"]) or "TRUE"
            self._own_read = None
            # a read that carries nothing is answered one way: `[]` is no record type in TLA+
            body.append(f"Answers_{r} == {{a \\in [{fields}] : {where}}}" if carries else f"Answers_{r} == {{0}}")
            sets = ", ".join([f'!.{self.f(r)} = "ok"'] + [f"!.{self.f(f'{r}.{c}')} = a.{c}" for c in carries])
            # Built outside the f-strings: a backslash inside an f-string's expression is a SyntaxError before
            # Python 3.12, and the five-platform runners (3.10) import this module through the card runner.
            failed_st = nk('[st EXCEPT !.' + self.f(r) + ' = "failed"]')
            answered_st = nk('[st EXCEPT ' + sets + ']')
            body.append(
                f"Answer_{r} ==\n"
                f"    /\\ st.{self.f(r)} = \"pending\"\n"
                f"    /\\ \\/ st' = {failed_st}\n"
                f"       \\/ \\E a \\in Answers_{r} : st' = {answered_st}")
            actions.append(f"Answer_{r}")
            if r in m.reasked:
                # A read asked again (registry draft 8): its pending ask again gets no answer, which leaves a failure
                # as it was and a held answer stale, or is answered, which replaces what was held.
                ag, fr = self.f(f"{r}?again"), self.f(f"{r}?stale")
                unanswered_st = nk('[st EXCEPT !.' + ag + ' = "no", !.' + fr
                                   + ' = IF st.' + self.f(r) + ' = "ok" THEN "yes" ELSE "no"]')
                reanswered_st = nk('[st EXCEPT ' + sets + ', !.' + ag + ' = "no", !.' + fr + ' = "no"]')
                body.append(
                    f"Reanswer_{r} ==\n"
                    f"    /\\ st.{ag} = \"yes\"\n"
                    f"    /\\ \\/ st' = {unanswered_st}\n"
                    f"       \\/ \\E a \\in Answers_{r} : st' = {reanswered_st}")
                actions.append(f"Reanswer_{r}")
        # writes in flight ended by the node
        for w in m.flights:
            br = m.branches[w]
            ends = [self.seq(br.get("on_fail"), f'[st EXCEPT !.{self.f(w)} = "failed"]')]
            ends += [self.seq(o, f'[st EXCEPT !.{self.f(w)} = "done"]')
                     for o in (br.get("_ok_kinds") or {"": br.get("on_ok")}).values()]
            if "on_refused" in br:
                for r in (br.get("_refused_kinds") or {"": br["on_refused"]}).values():
                    ends.append(self.seq(r, f'[st EXCEPT !.{self.f(w)} = "done"]'))
            body.append(f"Outcome_{w} ==\n    /\\ st.{self.f(w)} = \"pending\"\n    /\\ "
                        + into("(" + " \\cup ".join(ends) + ")"))
            actions.append(f"Outcome_{w}")
        # sheets
        for inst in m.instances:
            if inst["primitive"] != "ConfirmSheet":
                continue
            iid = inst["id"]
            body.append(f"Confirm_{iid} ==\n    /\\ st.sheet = {_q(iid)}\n    /\\ "
                        + into(self.seq(inst.get("confirm"), "Close(st)")))
            body.append(f"Cancel_{iid} ==\n    /\\ st.sheet = {_q(iid)}\n    /\\ "
                        + into(self.seq(inst.get("cancel"), "Close(st)")))
            actions += [f"Confirm_{iid}", f"Cancel_{iid}"]
        # the person
        for inst in m.instances:
            prim, iid = inst["primitive"], inst["id"]
            if prim not in ("Field", "Choice", "Action") or (prim == "Field" and not inst.get("var")):
                continue
            pre = (f"    /\\ st.sheet = \"none\"\n    /\\ {self.g(inst['_present'], 'st')}\n"
                   f"    /\\ {self.g(inst['_enabled'], 'st')}\n")
            if prim == "Action":
                body.append(f"Press_{iid} ==\n{pre}    /\\ " + into(self.seq(inst.get("effect"), "st")))
                actions.append(f"Press_{iid}")
            elif prim == "Choice":
                var = inst["var"]
                start = f"[st EXCEPT !.{self.f(var)} = v]"
                body.append(f"Pick_{iid} ==\n{pre}    /\\ \\E v \\in {_set(m.domain[var])} \\ {{st.{self.f(var)}}} :\n         "
                            + into(self.seq(inst.get("on_change"), start)))
                actions.append(f"Pick_{iid}")
            else:
                var = inst["var"]
                over = [a for a, vs in m.answers.items() if var in vs]
                binds = "".join(f" \\E r{i} \\in Rel(st.{self.f(f'{a}@{var}')}, c) :" for i, a in enumerate(over))
                pairs = [f"!.{self.f(var)} = c"] + [f"!.{self.f(f'{a}@{var}')} = r{i}" for i, a in enumerate(over)]
                start = self._ex("st", pairs)
                kept = [f"r{i} = st.{self.f(f'{a}@{var}')}" for i, a in enumerate(over)]
                pinned = (" \\/ (" + " /\\ ".join(kept) + " /\\ \"same\" \\in {"
                          + ", ".join(f"r{i}" for i in range(len(over))) + "})") if over else ""
                changed = f"~(c = st.{self.f(var)} /\\ (c = \"blank\"{pinned}))"
                body.append(f"Edit_{iid} ==\n{pre}    /\\ \\E c \\in {{\"blank\", \"filled\"}} :{binds}\n"
                            f"         /\\ {changed}\n         /\\ "
                            + into(self.seq(inst.get("on_change"), start)))
                actions.append(f"Edit_{iid}")

        # helper operators, only the ones something uses
        helpers: list[str] = []
        for u in sorted(self.used):
            if u[0] == "set":
                helpers.append(f"Set_{u[1]}_{u[2]}(s) == [s EXCEPT !.{self.f(u[1])} = {_q(u[2])}]")
            elif u[0] == "toggle":
                helpers.append(f'Toggle_{u[1]}(s) == [s EXCEPT !.{self.f(u[1])} = IF @ = "true" THEN "false" ELSE "true"]')
            elif u[0] == "ask":
                pairs = self._drop_pairs(u[1])
                pairs[0] = f'!.{self.f(u[1])} = "pending"'
                pairs = [p for p in pairs if not p.startswith("!.q_")] + self._snap_pairs(u[1])
                helpers.append(f"Ask_{u[1]}(s) == " + self._ex("s", pairs))
            elif u[0] == "reask":
                helpers.append(f'Reask_{u[1]}(s) == IF s.{self.f(u[1])} \\in {{"ok", "failed"}} THEN '
                               f'[s EXCEPT !.{self.f(u[1] + "?again")} = "yes"] ELSE Ask_{u[1]}(s)')
            elif u[0] == "call":
                helpers.append(f"Call_{u[1]}(s) == "
                               + self._ex("s", [f'!.{self.f(u[1])} = "taken"'] + self._snap_pairs(u[1])))
            elif u[0] == "open":
                helpers.append(f"Open_{u[1]}(s) == [s EXCEPT !.sheet = {_q(u[1])}]")
            elif u[0] == "start":
                helpers.append(f'Start_{u[1]}(s) == [s EXCEPT !.{self.f(u[1])} = "pending"]')
        dropped = {u[1] for u in self.used if u[0] == "drop"}
        for kind, name, _ in ex.rules:
            if kind in ("local", "preview"):
                dropped.add(name)
        for n in sorted(dropped):
            helpers.append(f"Drop_{n}(s) == " + self._ex("s", self._drop_pairs(n)))

        # normalisation
        steps = []
        prev = "s"
        for i, (kind, name, _) in enumerate(ex.rules):
            cur = f"n{i + 1}"
            if kind == "local":
                alive = self.g(m.locals[name]["_lives"], prev)
                steps.append(f"{cur} == IF {alive} THEN {prev} ELSE Drop_{name}({prev})")
            elif kind == "preview":
                alive = self.g(m.previews[name]["_lives"], prev)
                steps.append(f"{cur} == IF {alive} THEN {prev} ELSE Drop_{name}({prev})")
            else:
                inst = next(x for x in m.instances if x["primitive"] == "ConfirmSheet" and x["id"] == name)
                alive = self.g(inst["_while"], prev)
                steps.append(f"{cur} == IF {alive} \\/ {prev}.sheet # {_q(name)} THEN {prev} ELSE Close({prev})")
            prev = cur
        if steps:
            norm_def = "Norm(s) ==\n    LET " + "\n        ".join(steps) + f"\n    IN  {prev}"
        else:
            norm_def = "Norm(s) == s"

        # matching
        match_defs = []
        for ans, over in m.answers.items():
            terms = []
            for v in over:
                q, cur = f"s.{self.f(f'{ans}@{v}')}", f"s.{self.f(v)}"
                if m.locals[v]["type"] == "text":
                    terms.append(f'(({q} = "blank" /\\ {cur} = "blank") \\/ {q} = "same")')
                else:
                    terms.append(f"({q} = {cur})")
            match_defs.append(f"Match_{ans}(s) == " + (" /\\ ".join(terms) or "TRUE"))

        # invariants
        invs: list[tuple[str, str]] = []
        l11 = []
        for ans in m.answers:
            held = f'st.{self.f(ans)} # "idle"' if ans in m.reads else f'st.{self.f(ans)} = "taken"'
            l11.append(f"({held} => Match_{ans}(st))")
        if l11:
            invs.append(("Inv_L11_answer_is_about_its_question", "\n    /\\ ".join(l11)))
        def can_send(by):
            if by["primitive"] == "ConfirmSheet":
                return f"st.sheet = {_q(by['id'])}"
            return (f'(st.sheet = "none" /\\ {self.g(by["_present"], "st")} /\\ {self.g(by["_enabled"], "st")})')

        for w, issuers in m.issued_by.items():
            prev_name = m.writes[w].get("previewed_by")
            if prev_name:
                pre = " \\/ ".join(can_send(by) for by in issuers)
                pre = f"({pre})" if len(issuers) > 1 else pre
                invs.append((f"Inv_L7_{w}_preview_is_execution",
                             f'{pre} => (st.{self.f(prev_name)} = "taken" /\\ Match_{prev_name}(st))'))
            sent = list(m.writes[w].get("sends") or []) + list(m.writes[w].get("adds") or [])
            for by in issuers:
                drawn_now = []
                for v in sent:
                    # As the explorer's L12 (`m.takes`): a value a wizard hands over was drawn and
                    # answered on its own card, and is final here (CSD-147 `capture` sends `traces`).
                    if v in (by.get("shows") or []) or v in m.takes:
                        continue
                    fields = [self.g(f["_present"], "st") for f in m.binders.get(v, [])]
                    drawn_now.append("(" + " \\/ ".join(fields) + ")" if fields else "FALSE")
                if drawn_now:
                    invs.append((f"Inv_L12_{w}_from_{by['id']}_shown_is_sent",
                                 f"{can_send(by)} =>\n    /\\ " + "\n    /\\ ".join(drawn_now)))
        drawn = []
        for inst in m.instances:
            prim, iid, of = inst["primitive"], inst["id"], inst.get("of")
            present = self.g(inst["_present"], "st")
            if prim == "StateBlock":
                gs = {st: self.g(g, "st") for st, g in inst["_states"].items()}
                names = list(gs)
                some = " \\/ ".join(gs[n] for n in names)
                pairs = [f"~({gs[a]} /\\ {gs[b]})" for a, b in itertools.combinations(names, 2)]
                # One state has no pair to exclude: the conjunct list is then just "some state
                # holds". An empty trailing `/\` (CSD-091 invite_not_sent) is a module TLC cannot parse.
                invs.append((f"Inv_L2_{iid}_exactly_one_state",
                             f"{present} =>\n    /\\ " + "\n    /\\ ".join([f"({some})"] + pairs)))
                honest = [f"({gs[n]} => st.{self.f(of)} = {_q(m.reg['states'][n]['outcome'])})" for n in names]
                invs.append((f"Inv_L3_{iid}_honest_zero", f"{present} =>\n    /\\ " + "\n    /\\ ".join(honest)))
            elif prim == "Metric":
                sent = inst.get("sent")
                need = f'st.{self.f(of)} = "ok"' + (f' /\\ st.{self.f(sent)} = "true"' if sent else "")
                if of in m.flights:
                    invs.append((f"Inv_L3_{iid}_sent_count_only_while_pending",
                                 f"({present} /\\ {self.g(inst['_shown'], 'st')}) => (st.{self.f(of)} = \"pending\")"))
                    continue
                invs.append((f"Inv_L4_{iid}_honest_number",
                             f"({present} /\\ {self.g(inst['_shown'], 'st')}) => ({need})"))
            elif of is not None and prim != "ConfirmSheet":
                want = '"ok"' if of in m.reads else '"pending"' if of in m.flights else '"taken"'
                drawn.append(f"({present} => st.{self.f(of)} = {want})")
        if drawn:
            invs.append(("Inv_L3_drawn_only_when_answered", "\n    /\\ ".join(drawn)))
        for r in sorted(m.reasked - m.collapsed_reads()):
            ag, fr = self.f(f"{r}?again"), self.f(f"{r}?stale")
            invs.append((f"Inv_L3_{r}_asked_again_keeps_what_it_holds",
                         f'(st.{ag} = "yes" => st.{self.f(r)} \\in {{"ok", "failed"}})\n'
                         f'    /\\ (st.{fr} = "yes" => st.{self.f(r)} = "ok")'))
            blocks = [self.g(b["_present"], "st") for b in m.instances
                      if b["primitive"] == "StateBlock" and b.get("of") == r]
            lines = [self.g(i["_present"], "st") + ((" /\\ " + self.g(i["_shown"], "st")) if i["primitive"] == "Metric" else "")
                     for i in m.instances
                     if i.get("of") == r and i["primitive"] not in ("StateBlock", "ConfirmSheet")]
            if lines:
                invs.append((f"Inv_L3_{r}_stale_answer_draws_freshness",
                             f'(st.{fr} = "yes" /\\ (' + " \\/ ".join(f"({x})" for x in lines) + ")) =>\n    "
                             + ("(" + " \\/ ".join(blocks) + ")" if blocks else "FALSE")))
        for w, stop in m.stops.items():
            invs.append((f"Inv_L13_{w}_stop_only_while_pending",
                         f'{self.g(stop["_present"], "st")} => st.{self.f(w)} = "pending"'))

        # init
        fields = []
        binders = []
        for n in m.slots:
            if m.kind[n] == "context" or n in m.takes:
                fields.append(f"{self.f(n)} |-> {n}0")
                binders.append(f"{n}0 \\in {_set(m.domain[n])}")
            else:
                fields.append(f"{self.f(n)} |-> {_q(m.init[n])}")
        rec = "[" + ",\n         ".join(fields) + "]"
        if m.takes:                         # a handed-over local that lives only in part of the screen starts normalized
            rec = f"Norm({rec})"
        init = (f"Init == st \\in {{\n        {rec} :\n        " + ", ".join(binders) + "}"
                if binders else f"Init == st =\n        {rec}")

        bar = "-" * 28
        add(f"{bar} MODULE {self.name} {bar}")
        add(f"(* {m.card}, the screen as a function of its inputs. GENERATED by")
        add("   packaging/check_csd5.py --write-tla from the card's csd:inputs, csd:view and")
        add("   csd:acts blocks; edit the card, not this file. The state is one record of")
        add("   strings: x_ context, l_ local values, r_ read outcomes, c_ what an answer")
        add("   carries, p_ previews, q_ the inputs an answer was taken over, and `sheet`.")
        if m.flights:
            add("   w_ is a write in flight: idle, pending, failed or done.")
        if m.reasked:
            add("   a_ is an ask again pending on a read that holds an answer or a failure,")
            add("   f_ a held answer whose last ask again got no answer (its freshness is drawn).")
        add(f"   The Python explorer reaches {states} distinct states with this model; TLC")
        add("   should report the same number. See formal/csd5/README.md. *)")
        add("VARIABLE st")
        add("")
        add("\\* What a text input's relation to an answer taken over it can become when the")
        add("\\* person edits it to blank or filled: `-` no answer is held, `blank` the asked")
        add("\\* value was blank, `same` and `diff` the asked value was filled.")
        add('Rel(q, c) == IF q = "-" THEN {"-"} ELSE IF q = "blank" THEN {"blank"}')
        add('             ELSE IF c = "blank" THEN {"diff"} ELSE {"same", "diff"}')
        add('Close(s) == [s EXCEPT !.sheet = "none"]')
        L.extend(helpers)
        L.extend(match_defs)
        add("")
        add("\\* A value that lives only while its part of the screen is drawn returns to its")
        add(f"\\* start when it is not. Applied {k} time(s): the explorer never needed more.")
        add(norm_def)
        add("")
        add(init)
        add("")
        for b in body:
            add(b)
            add("")
        add("Next ==\n    \\/ " + "\n    \\/ ".join(actions))
        add("Spec == Init /\\ [][Next]_st")
        add("")
        for name, expr in invs:
            add(f"{name} ==\n    {expr}")
        add("=" * (58 + len(self.name)))
        cfg = "SPECIFICATION Spec\nCHECK_DEADLOCK FALSE\nINVARIANTS\n" + "".join(f"    {n}\n" for n, _ in invs)
        return "\n".join(L) + "\n", cfg


# ─── running ─────────────────────────────────────────────────────────────────

def check_card(path: Path, reg: dict, verbose=False):
    """(problems, model, explorer, state count)."""
    card = path.name[:7]
    m = Model(card, read_blocks(path), reg)
    if m.parts_decl is not None:
        m.outcome_missing = m.outcome_check()
        problems = list(m.problems) + check_parts(m)
        if any(p.startswith("Parts") for p in problems):
            return problems, m, None, 0               # the split is not sound, so nothing explored in parts counts
        more, runs = explore_parts(m)
        total, _, _ = parts_summary(runs)
        return problems + more, m, runs[0][2], total
    m.outcome_missing = m.outcome_check()
    ex = Explorer(m)
    n = ex.explore()
    problems = list(m.problems) + m.collapse_problems() + m.facet_problems()
    for msg, s in ex.violations.items():
        steps = ex.trace(s)
        problems.append(msg + "\n      reached by: " + (" -> ".join(steps) if steps else "(the first state)"))
    problems += ex.unreachable()
    return problems, m, ex, n


def join_export(m: "Model", n: int) -> str:
    """The card as data for a model that joins it to CIRISConstitution's kernel.

    CC `formal/event_lifecycle` proves the queue, the preview and the door are one
    function over held rows. A join maps a card onto it: an Action that is present
    and enabled is a transition in the queue, a card's `issue` is the door's step,
    a ConfirmSheet is the item's confirm. That model is CC's to build and is not
    built. This is the data it asked for: each write as (family, verb, scope,
    confirm, sends, shows) with the guards that let it be sent, and what each
    drawn instance is bound to. Guards are the card's own text, unexpanded; `defs`
    gives the names they use.
    """
    def tags(inst):
        return {slot or "root": tag for slot, tag in m.tags(inst)}

    def issues(effs):
        return sorted({str(next(v for k, v in e.items() if k not in NOT_THE_THING))
                       for e in m._walk(effs) if _kind(e) == "issue"})

    def opens(effs):
        return {str(e["open"]) for e in m._walk(effs) if _kind(e) == "open"}

    by_id = {i["id"]: i for i in m.instances if i["primitive"] in ("ConfirmSheet", "Action")}
    writes = {}
    for name, w in m.writes.items():
        row = w.get("row")
        senders = []
        for inst in m.instances:
            prim = inst["primitive"]
            if prim not in ("ConfirmSheet", "Action"):
                continue
            key = "confirm" if prim == "ConfirmSheet" else "effect"
            if name not in issues(inst.get(key)):
                continue
            sender = {"id": inst["id"], "primitive": prim, "tags": tags(inst),
                      "shows": list(inst.get("shows") or [])}
            if prim == "ConfirmSheet":
                sender["sent_from"] = "confirm"
                sender["while"] = inst.get("while")
                sender["opened_by"] = [
                    {"id": a["id"], "present": a.get("present"), "enabled": a.get("enabled"),
                     "per": a.get("per"), "tags": tags(a)}
                    for a in m.instances
                    if a["primitive"] == "Action" and inst["id"] in opens(a.get("effect"))]
            else:
                sender["sent_from"] = "action"
                sender["present"] = inst.get("present")
                sender["enabled"] = inst.get("enabled")
                sender["per"] = inst.get("per")
            senders.append(sender)
        prev = w.get("previewed_by")

        def scope(sc):
            """One circle; the local the person picks it with; or the circle the card is opened in."""
            if sc in m.locals:
                return {"local": sc, "values": [str(v) for v in m.locals[sc]["values"]]}
            if sc == "circle" and "circle" in m.context:
                return {"context": "circle", "values": list(m.reg["context"]["circle"])}
            return sc

        writes[name] = {
            "family": (row or {}).get("family"),
            "verb": (row or {}).get("verb"),
            "scope": scope(row["scope"]) if row and "scope" in row else None,
            "confirm": w.get("confirm") is True or w.get("confirm") in CONFIRM_MODES,
            "confirm_mode": w.get("confirm") if w.get("confirm") in CONFIRM_MODES else ("sheet" if w.get("confirm") else "none"),
            "sends": list(w.get("sends") or []),
            "adds": list(w.get("adds") or []),
            "previewed_by": prev,
            "preview_covers": list(m.answers.get(prev) or []) if prev else [],
            "senders": senders,
        }
        # Optional members, present only where the card declares them (format 1, added at registry draft 4).
        if "entered_at" in w:
            writes[name]["entered_at"] = scope(w["entered_at"])
        if w.get("stage") is not None:
            writes[name]["stage"] = w["stage"]
        if w.get("observed_by") is not None:
            writes[name]["observed_by"] = str(w["observed_by"])
        if w.get("via") is not None:
            writes[name]["via"] = via_export(w["via"])
        if (row or {}).get("addressed"):
            writes[name]["addressed"] = True
        if w.get("refusals"):
            writes[name]["refusals"] = list(w["refusals"])
        if name in m.flights:
            writes[name]["in_flight"] = True
            stop = m.stops.get(name)
            if stop is not None:
                writes[name]["stop"] = {"id": stop["id"], "present": stop.get("present"), "tags": tags(stop),
                                        "leaves": w["stop"].get("leaves")}
    drawn = []
    for inst in m.instances:
        prim = inst["primitive"]
        bound = None
        if inst.get("var"):
            bound = {"local": inst["var"]}
        elif inst.get("of"):
            bound = {"preview" if inst["of"] in m.previews else "read": inst["of"]}
        if bound is None and prim in ("ConfirmSheet", "Action"):
            continue
        entry = {"id": inst["id"], "primitive": prim, "bound_to": bound, "per": inst.get("per"),
                 "present": inst.get("present"), "tags": tags(inst)}
        if prim == "Metric":
            entry["shown"] = inst.get("shown")
            entry["sent"] = inst.get("sent")
            if inst.get("count") is not None:
                entry["count"] = inst["count"]
        if prim == "StateBlock":
            entry["states"] = dict(inst.get("states") or {})
        drawn.append(entry)
    out = {
        "_meta": {
            "generated_by": "packaging/check_csd5.py --write-tla",
            "what": "One CSD/5 card as data for a model joining it to CIRISConstitution formal/event_lifecycle. "
                    "The join is not built. Guards are the card's text; `defs` names what they use. "
                    "A write may also carry `entered_at` (the scope of the surface it is entered on), `stage`, "
                    "`observed_by` (the read, or the value one carries, in which the written row's state shows "
                    "afterwards), `in_flight` and `stop`: each is present only where the card declares it. "
                    "Registry draft 8 adds, each only where the card declares it: a write's `addressed` and "
                    "`refusals`, a read's `asked_again` (some effect asks it again, so its StateBlock has a "
                    "`freshness` tag), and `order`, the pairs a runner holds in reading order (L15).",
            "format": 1,
        },
        "card": m.card,
        "surface": m.surface,
        "registry_draft": m.reg.get("_meta", {}).get("draft"),
        **({"sum_of_part_states": n,
            "distinct_states": None,           # a split card's reachable states are not computed; only each part's
            "parts": {pid: pn for pid, _, _, pn in m.parts_run},
            "crossings": sorted(parse_parts(m)[1])} if m.parts_run else {"distinct_states": n}),
        "context": list(m.context),
        "locals": {k: {"type": v["type"], **({"values": [str(x) for x in v["values"]]} if v.get("values") else {}),
                       "lives_while": v.get("lives_while")} for k, v in m.locals.items()},
        "reads": {k: {"of": list(v.get("of") or []),
                      "carries": {c: dict(cb) for c, cb in (v.get("carries") or {}).items()},
                      "where": list(v.get("where") or []),
                      **({"tracked": False} if k in m.collapsed_reads() else {}),
                      **({"asked_again": True} if k in m.reasked else {}),
                      **({"via": via_export(v["via"])} if v.get("via") not in (None, "none") else {})} for k, v in m.reads.items()},
        "previews": {k: {"covers": list(v.get("covers") or []), "lives_while": v.get("lives_while"),
                         **({"refusals": list(v["refusals"])} if v.get("refusals") else {})}
                     for k, v in m.previews.items()},
        "defs": dict(m.defs_src),
        "writes": writes,
        "drawn": drawn,
        **({"order": [{"first": {"id": m.instances[a]["id"], "primitive": m.instances[a]["primitive"],
                                 "per": m.instances[a].get("per"), "tags": tags(m.instances[a])},
                       "second": {"id": m.instances[b]["id"], "primitive": m.instances[b]["primitive"],
                                  "per": m.instances[b].get("per"), "tags": tags(m.instances[b])}}
                      for a, b in m.order]} if m.order else {}),
    }
    return json.dumps(out, indent=1, ensure_ascii=False) + "\n"


def generated(m: "Model", ex: "Explorer", n: int) -> list[tuple[str, str]]:
    """(file name, contents) of everything a card generates under formal/csd5/."""
    if m.parts_run:
        files = []
        for pid, pm, pex, pn in m.parts_run:
            t = Tla(pm, pex)
            tla, cfg = t.module(pn)
            files += [(f"{t.name}.tla", tla), (f"{t.name}.cfg", cfg)]
        return files + [(f"{m.card.replace('-', '')}.join.json", join_export(m, n))]
    t = Tla(m, ex)
    tla, cfg = t.module(n)
    return [(f"{t.name}.tla", tla), (f"{t.name}.cfg", cfg), (f"{t.name}.join.json", join_export(m, n))]


def write_tla(m: "Model", ex: "Explorer", n: int, formal: Path) -> None:
    formal.mkdir(parents=True, exist_ok=True)
    for name, text in generated(m, ex, n):
        (formal / name).write_text(text, encoding="utf-8")


def tla_drift(m: "Model", ex: "Explorer", n: int, formal: Path) -> list[str]:
    """The committed files are the generated ones, byte for byte, or the gate fails."""
    for name, want in generated(m, ex, n):
        path = formal / name
        if not path.exists() or path.read_text(encoding="utf-8") != want:
            kind = "Join" if name.endswith(".json") else "TLA+"
            return [f"{kind} {m.card}: {name} under {formal.name}/ is not what the card generates; "
                    "run packaging/check_csd5.py --write-tla"]
    return []


TLC_DISTINCT = re.compile(r"(\d+) distinct states found, 0 states left on queue")
TLC_VIOLATED = re.compile(r"Invariant (\w+) is violated")


def run_tlc(jar: Path, formal: Path, name: str) -> tuple[int | None, list[str], str]:
    """TLC on `<name>.tla` under `formal`, run in a copy so nothing is written
    beside the module. Returns (distinct states when the search closed,
    invariants violated, the tail of the output)."""
    if shutil.which("java") is None:
        raise CardError("TLC: no `java` on the path")
    if not jar.is_file():
        raise CardError(f"TLC: {jar} is not a file")
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp) / "m"
        work.mkdir()
        for ext in ("tla", "cfg"):
            shutil.copy(formal / f"{name}.{ext}", work / f"{name}.{ext}")
        r = subprocess.run(
            ["java", "-XX:+UseParallelGC", "-cp", str(jar.resolve()), "tlc2.TLC", "-workers", "auto",
             "-metadir", str(Path(tmp) / "meta"), "-config", f"{name}.cfg", f"{name}.tla"],
            cwd=work, capture_output=True, text=True, timeout=1800)
    out = r.stdout + r.stderr
    found = TLC_DISTINCT.search(out)
    closed = found and "No error has been found" in out
    return (int(found.group(1)) if closed else None), TLC_VIOLATED.findall(out), "\n".join(out.splitlines()[-12:])


def tlc_agrees(jar: Path, m: "Model", n: int, formal: Path) -> list[str]:
    """TLC closes the committed module with no violation and the explorer's state count."""
    if m.parts_run:
        out = []
        for pid, pm, _, pn in m.parts_run:
            out += tlc_agrees(jar, pm, pn, formal)
        return out
    name = m.tla_name or m.card.replace("-", "")
    distinct, violated, tail = run_tlc(jar, formal, name)
    if violated:
        return [f"TLC {m.card}: {name}.tla violates {', '.join(violated)}"]
    if distinct is None:
        return [f"TLC {m.card}: the search of {name}.tla did not close:\n{tail}"]
    if distinct != n:
        return [f"TLC {m.card}: TLC finds {distinct} distinct states and the explorer {n}; "
                "the generator and the explorer disagree about the card"]
    print(f"[OK] TLC {m.card}: {distinct} distinct states, no invariant violated")
    return []


BASELINE_META = (
    "Recorded by packaging/check_csd5.py --write-baseline from a clean checkout of the commit that is measured. "
    "Nothing in it may grow. `unowned_prefixes` is tags in the client's Kotlin, one per use site, whose first word no "
    "primitive owns (a `tagPrefix` expansion and a helper's own filled template are not counted). `undrawn_reasons` is "
    "Actions that can be disabled and draw no reason (L5); --write-baseline keeps it as recorded unless --debts. "
    "`unreadable_tags` is, per file, the expressions in a tag position the gate cannot read (a count). "
    "`inputs_without_via` is, per card, the NAMES of the reads and writes with no `via:`. `unclaimed_tags` is, per "
    "Kotlin file some card names, the NAMES of the tags it draws that no card accounts for and that carry no card's "
    "surface word. `writes_without_outcomes` is, per card, the NAMES of the writes that do not declare applied, refused "
    "and unknown outcomes (L3). Names, not counts, so one cannot be swapped for another.")


def build_baseline(old: dict, unowned, debts, unreadable, via_missing, unclaimed, with_debts: bool,
                   outcomes: dict | None = None) -> tuple[dict, list[str]]:
    """(the new record, one line per entry that rises against the old one). Debts are kept as recorded unless asked."""
    new = {"_meta": BASELINE_META, "unowned_prefixes": dict(unowned),
           "undrawn_reasons": dict(debts) if with_debts else dict(old.get("undrawn_reasons", {})),
           "unreadable_tags": {f: len(v) for f, v in unreadable.items()},
           "inputs_without_via": {c: sorted(v) for c, v in via_missing.items()},
           "unclaimed_tags": {f: sorted(v) for f, v in unclaimed.items()},
           "writes_without_outcomes": {c: sorted(v) for c, v in (outcomes or {}).items() if v}}
    rises = []
    for key in ("unowned_prefixes", "unreadable_tags", "inputs_without_via", "unclaimed_tags", "undrawn_reasons",
                "writes_without_outcomes"):
        o, n = old.get(key, {}), new[key]
        for k in sorted(set(o) | set(n)):
            a, b = o.get(k, []), n.get(k, [])
            if isinstance(a, list) and isinstance(b, list):
                added = sorted(set(b) - set(a))
                if added:
                    rises.append(f"RISE {key} {k}: {len(a)} -> {len(b)}, new: {', '.join(added[:4])}"
                                 + (f" (+{len(added) - 4} more)" if len(added) > 4 else ""))
            else:
                x, y = (len(a) if isinstance(a, list) else a or 0), (len(b) if isinstance(b, list) else b or 0)
                if y > x:
                    rises.append(f"RISE {key} {k}: {x} -> {y}")
    return new, rises


def ratchet(unowned: dict[str, int], debts: dict[str, list[str]], baseline: dict,
            unreadable: dict[str, list[str]] | None = None,
            via_missing: dict[str, list[str]] | None = None,
            unclaimed: dict[str, list[str]] | None = None) -> list[str]:
    """Nothing recorded may grow. `unclaimed_tags` and `inputs_without_via` record the NAMES, so a swap of one for
    another is a failure; the others are counts. Something the baseline does not hold at all is a failure, not a pass."""
    out = []
    for key, got, what, kind in (("inputs_without_via", via_missing, "reads and writes with no `via:`", "has no `via:`"),
                                 ("unclaimed_tags", unclaimed, "tags no card accounts for", "is unclaimed")):
        if got is None:
            continue
        recorded = baseline.get(key)
        if recorded is None:
            out.append(f"L1 ratchet: baseline.json records no `{key}` ({what}); record it from a clean checkout "
                       "with --write-baseline")
            continue
        counts = sorted(k for k, v in recorded.items() if not isinstance(v, list))
        if counts:
            out.append(f"L1 ratchet: baseline.json records a count for `{key}` of {counts[0]}; a count lets one name "
                       "be swapped for another, so record the names with --write-baseline")
            continue
        for k, names in got.items():
            new = sorted(set(names) - set(recorded.get(k, [])))
            if new:
                out.append(f"L1 ratchet: {k}: `{new[0]}` {kind} and the baseline does not list it"
                           + (f" (and {len(new) - 1} more)" if len(new) > 1 else ""))
    for f, bad in (unreadable or {}).items():
        was = baseline.get("unreadable_tags", {}).get(f, 0)
        if len(bad) > was:
            out.append(f"L1 ratchet: {f} has {len(bad)} expression(s) in a tag position the gate cannot read "
                       f"(baseline {was}); first: {bad[0]}")
    base = baseline.get("unowned_prefixes", {})
    for p, n in unowned.items():
        if p not in base:
            out.append(f"L1 ratchet: {n} tag(s) start with `{p}`, a prefix no primitive owns and the baseline does not list")
        elif n > base[p]:
            out.append(f"L1 ratchet: `{p}` tags rose from {base[p]} to {n}; an unowned prefix may only shrink")
    for card, ids in debts.items():
        new = sorted(set(ids) - set(baseline.get("undrawn_reasons", {}).get(card, [])))
        if new:
            out.append(f"L5 ratchet: {card} adds disabled Actions that draw no reason: {new}")
    return out


def outcome_ratchet(missing: dict[str, dict[str, str]], baseline: dict) -> list[str]:
    """Writes that do not declare applied, refused and unknown outcomes, by card and NAME. A card the baseline does
    not list may carry none; a name the baseline does not list fails, so one cannot be swapped for another."""
    key = "writes_without_outcomes"
    recorded = baseline.get(key)
    if recorded is None:
        return [f"L3 ratchet: baseline.json records no `{key}` (writes that do not declare applied, refused and "
                "unknown outcomes); record it from a clean checkout with --write-baseline"]
    out = []
    for card, bad in missing.items():
        for name, why in sorted(bad.items()):
            if name not in recorded.get(card, []):
                out.append(f"L3 {card}: write `{name}` {why}")
    return out


def csd5_cards() -> list[Path]:
    return [p for p in sorted(CARDS.glob("CSD-*.md")) if is_csd5(p)]


CASES_FILE = ROOT / "packaging/csd5/cases.json"
#: A local counts as an outcome of a step when it is named `result` or `*_result`; a carried enum counts when
#: it holds one of these. Every case is (member, outcome value); `none` is "not asked", never a case.
CASE_VOCAB = frozenset({"refused", "failed", "not_served", "not_here", "done", "recorded", "applied", "offered"})
CASE_ORDER = "locals, then reads (ok, failed), then carried enums, then writes (done, refused, failed)"


def _drawn_when(m: "Model", member: str, value: str) -> list[str]:
    """Tags of every instance whose `present:` / `shown:` names `member` equal to (or `in` a list holding) `value`.
    SYNTACTIC: a guard's text is searched, not evaluated, so it over-approximates a case's drawn set."""
    rx = re.compile(rf"\b{re.escape(member)}\s*(?:=|in\s*\[[^\]]*?)\s*\b{re.escape(value)}\b|"
                    rf"\b{re.escape(member)}\s+in\s*\[[^\]]*\b{re.escape(value)}\b")
    tags = []
    for inst in m.instances:
        if any(isinstance(inst.get(k), str) and rx.search(inst[k]) for k in ("present", "shown")):
            tags += [t for _, t in m.tags(inst)]
    return sorted(set(tags))


def derive_cases(m: "Model") -> list[dict]:
    """One case per (read or write member, outcome value) the card declares. Deterministic: members in
    declaration order, in the order CASE_ORDER names. `reasons: [ids]` on a member adds one case per id under its
    `refused` value (`member=refused:id`); no card lists any today, and the case id says so by its absence."""
    out: list[dict] = []
    seen: set[str] = set()

    def add(member, kind, outcome, confirm, reasons=None):
        for oc in [outcome] + [f"{outcome}:{r}" for r in (reasons or []) if outcome == "refused"]:
            cid = f"{m.card} {member}={oc}"
            if cid in seen:
                raise CardError(f"{m.card}: case id `{cid}` is declared twice")
            seen.add(cid)
            out.append({"id": cid, "card": m.card, "member": member, "kind": kind, "outcome": oc,
                        "confirm_before": confirm, "view_tags": _drawn_when(m, member, outcome)})

    for name, body in m.locals.items():
        if body.get("type") == "enum" and (name == "result" or name.endswith("_result")):
            stem = name[: -len("_result")] if name.endswith("_result") else ""
            w = m.writes.get(stem)
            for v in [str(x) for x in body.get("values") or []]:
                if v != "none":
                    add(name, "write", v, (w or {}).get("confirm") if w else None, body.get("reasons"))
    for name in m.reads:
        for v in ("ok", "failed"):
            add(name, "read", v, False)
    for name, body in m.reads.items():
        for carry, cb in (body.get("carries") or {}).items():
            vals = [str(x) for x in (cb or {}).get("values") or []]
            if (cb or {}).get("type") == "enum" and CASE_VOCAB & set(vals):
                for v in vals:
                    if v != "none":
                        add(f"{name}.{carry}", "read", v, False, (cb or {}).get("reasons"))
    taken = set(m.reads) | set(m.locals)
    for name, w in m.writes.items():
        # a write that shares its name with a read or a local is `write.<name>`: the member part of an id is unique
        member = f"write.{name}" if name in taken else name
        # a write that declares the kinds of its answer has one `done:<kind>` case per kind, in place of `done`
        for v in [f"done:{k}" for k in w["answers"]] if w.get("answers") else ["done"]:
            add(member, "write", v, w.get("confirm"), w.get("reasons"))
        # a write that lists `refusals:` has one case per listed id and one `other`, in place of its `refused`
        # (registry draft 8); an id that `reasons:` lists too is one case
        if w.get("refusals"):
            ids = list(w["refusals"]) + [r for r in (w.get("reasons") or []) if r not in w["refusals"]] + [OTHER]
            for r in ids:
                add(member, "write", f"refused:{r}", w.get("confirm"))
        else:
            add(member, "write", "refused", w.get("confirm"), w.get("reasons"))
        add(member, "write", "failed", w.get("confirm"), w.get("reasons"))
    cb = (m.blocks.get("inputs") or {}).get("cited_by") or {}
    if cb:
        # A completion chain several wizards hand off to: every case exists once per citing card, with the context
        # that card cites it with in the id, so each wizard's day-one coverage counts its own.
        expanded = []
        for c in out:
            for wiz, ctxs in sorted(cb.items()):
                for ctx in cited_valuations(ctxs):
                    tag = ",".join(f"{k}={str(v).lower()}" for k, v in sorted(ctx.items()))
                    expanded.append({**c, "id": f"{c['id']} @{wiz}({tag})", "for_card": wiz, "context": dict(ctx)})
        out = expanded
    return out


def cases_document() -> dict:
    reg = load_registry()
    cards, problems = {}, []
    for path in csd5_cards():
        m, why = load_model(path, reg)
        if m is None:
            problems.append(why)
            continue
        cards[m.card] = derive_cases(m)
    if problems:
        raise CardError("cases: a gated card does not load: " + "; ".join(problems))
    flat = [c for card in sorted(cards) for c in cards[card]]
    return {"_note": "Generated by `check_csd5.py --cases packaging/csd5/cases.json`; check with --cases-check. One case per "
                     "(member, outcome) a CSD/5 card declares (see FSD/CSD5.md). `view_tags` is syntactic (a `present:`/`shown:` "
                     "guard naming member=value), so it may over-approximate and is empty where no guard names the outcome. "
                     "`confirm_before` is the write's `confirm:` (null where the member is not tied to one write).",
            "order": CASE_ORDER, "counts": {c: len(v) for c, v in sorted(cards.items())}, "cases": flat}


def write_cases(out: Path) -> int:
    try:
        doc = cases_document()
    except CardError as e:
        print(f"FAIL cases: {e}")
        return 1
    doc = doc
    out.write_text(json.dumps(doc, indent=1) + "\n", encoding="utf-8")
    print(f"cases: {len(doc['cases'])} case(s) on {len(doc['counts'])} card(s) -> {out}")
    return 0


def check_cases() -> int:
    try:
        doc = cases_document()
    except CardError as e:
        print(f"FAIL cases: {e}")
        return 1
    want = json.dumps(doc, indent=1) + "\n"
    if not CASES_FILE.exists() or CASES_FILE.read_text(encoding="utf-8") != want:
        have = json.loads(CASES_FILE.read_text(encoding="utf-8")) if CASES_FILE.exists() else {"cases": []}
        a, b = {c["id"] for c in have.get("cases", [])}, {c["id"] for c in doc["cases"]}
        print(f"FAIL cases: {CASES_FILE.relative_to(ROOT)} is not what the cards generate "
              f"(+{len(b - a)} new, -{len(a - b)} gone, rest of the drift in tags/confirm). "
              f"Run: python3 packaging/check_csd5.py --cases packaging/csd5/cases.json")
        return 1
    print(f"cases: ok ({len(doc['cases'])} cases on {len(doc['counts'])} cards)")
    return 0

#: card id -> held writes that live in ANOTHER card but are asked on this one: (owner card, write, confirmed_at).
EXT_HELD: dict[str, list] = {}


def _domain_of(inp: dict, name: str):
    b = (inp.get("local") or {}).get(name)
    if b is None:
        return None
    return (b.get("type"), tuple(str(v) for v in b.get("values") or []))


def cited_valuations(ctx) -> list[dict]:
    """`cited_by` names a card with one valuation of its context, or a list of them."""
    if ctx is None:
        return []
    return [dict(c or {}) for c in (ctx if isinstance(ctx, list) else [ctx])]


def handoff_valuations(ho: dict, own_context: list[str], reg_ctx: dict) -> tuple[list[dict], list[str]]:
    """The valuations a wizard hands off at: a literal `{mode: agent}`, a list of them, or `{mode: mode}` (its own
    `mode` passed through, one valuation per value the registry gives it). Returns (valuations, problems)."""
    ctx = ho.get("context") or {}
    probs: list[str] = []
    if isinstance(ctx, dict) and ctx and all(isinstance(v, str) and v == k for k, v in ctx.items()):
        out = [{}]
        for k in ctx:
            if k not in own_context:
                probs.append(f"`hands_off.context` passes `{k}` through, and the wizard has no context key `{k}`")
                continue
            out = [{**o, k: v} for o in out for v in reg_ctx.get(k, [])]
        return out, probs
    return cited_valuations(ctx), probs


def composition_problems(blocks_by_card: dict[str, dict], reg: dict) -> list[str]:
    """The hand-off between a wizard card and the shared completion card (CSD-147): the interface is declared on both
    sides and must agree. A wizard says `hands_off: {card, context, passes: [locals]}`; the chain card says
    `takes: [locals]` and `cited_by: {<wizard>: {<context key>: value}}`. The chain is explored for every valuation of
    what it takes, and a hand-off is one such valuation, so what holds in the chain holds for each citing wizard.
    Fails when: a hand-off names a card that is not gated or does not cite it back with the same context; a context key
    or value is not the registry's; `passes` and `takes` differ, or a passed local is not a local of the wizard or has
    another type or values than the chain's; the chain cites a wizard that does not hand off to it; a held write's
    `confirmed_at.card` is not a card that passes its local, or lacks the asking instance, its cost or its off text.
    Not checked: that a passed local is final at hand-off (nothing changes it after the hand-off act)."""
    out: list[str] = []
    ctxdom = reg.get("context", {})

    def inp(c):
        return (blocks_by_card.get(c) or {}).get("inputs") or {}

    for card, blocks in sorted(blocks_by_card.items()):
        i = blocks.get("inputs") or {}
        ho = i.get("hands_off")
        if ho is not None:
            tgt = ho.get("card") if isinstance(ho, dict) else None
            if tgt not in blocks_by_card:
                out.append(f"Compose {card}: `hands_off.card` `{tgt}` is not a gated card")
                continue
            ti = inp(tgt)
            cited = (ti.get("cited_by") or {}).get(card)
            handed, hprobs = handoff_valuations(ho, list(i.get("context") or []), ctxdom)
            out += [f"Compose {card}: {x}" for x in hprobs]
            key = lambda ds: sorted(sorted((k, str(v).lower()) for k, v in d.items()) for d in ds)
            if cited is None:
                out.append(f"Compose {card}: hands off to {tgt}, whose `cited_by` does not name {card}")
            elif key(handed) != key(cited_valuations(cited)):
                out.append(f"Compose {card}: its hand-off context {ho.get('context')} is not the {cited} that {tgt} cites it with")
            for d in handed:
                for k, v in d.items():
                    if k not in ctxdom or str(v).lower() not in [str(x).lower() for x in ctxdom[k]]:
                        out.append(f"Compose {card}: hand-off context `{k}: {v}` is not a registry context key and value")
            passes, takes = set(ho.get("passes") or []), set(ti.get("takes") or [])
            if not passes:
                out.append(f"Compose {card}: `hands_off.passes` is empty; a hand-off that passes nothing is not a hand-off")
            if passes != takes:
                out.append(f"Compose {card} -> {tgt}: passes {sorted(passes - takes)} that {tgt} does not take, and does not pass "
                           f"{sorted(takes - passes)} that it takes")
            for n in sorted(passes & takes):
                a, b = _domain_of(i, n), _domain_of(ti, n)
                if a is None:
                    out.append(f"Compose {card}: passes `{n}`, which is not one of its locals")
                elif b is None:
                    out.append(f"Compose {tgt}: takes `{n}`, which is not one of its locals")
                elif a != b:
                    out.append(f"Compose {card} -> {tgt}: `{n}` is {a} here and {b} there; the domains must be equal")
        for w, wd in ((i.get("writes") or {}).items()):
            ca = (wd or {}).get("confirmed_at") or {}
            if (wd or {}).get("confirm") == "held" and ca.get("card"):
                oc = ca["card"]
                oi = inp(oc)
                ho2 = oi.get("hands_off") or {}
                if oc not in blocks_by_card or ho2.get("card") != card or ca.get("local") not in (ho2.get("passes") or []):
                    out.append(f"Compose {card}: held write `{w}` is asked on {oc}, which does not hand off `{ca.get('local')}` to {card}")
                    continue
                insts = {x.get("id"): x for x in ((blocks_by_card[oc].get("view") or {}).get("instances") or [])
                         + ((blocks_by_card[oc].get("acts") or {}).get("acts") or [])}
                for key, ref in (("instance", ca.get("instance")), ("cost", ca.get("cost")),
                                 ("off_text", (ca.get("preselected") or {}).get("off_text"))):
                    if key == "off_text" and ref is None:
                        continue
                    if ref not in insts:
                        out.append(f"Compose {card}: held write `{w}`: `confirmed_at.{key}` `{ref}` is no instance of {oc}")
                wl = ((blocks_by_card[oc].get("inputs") or {}).get("local") or {}).get(ca.get("local")) or {}
                wstart = wl.get("init", (wl.get("values") or [None])[0] if wl.get("type") == "enum" else False)
                answered = (wstart is True) if wl.get("type") == "bool" else (wl.get("type") == "enum" and str(wstart) not in UNANSWERED)
                pre = ca.get("preselected") or {}
                if answered and not (str(pre.get("ruling", "")).strip() and pre.get("off_text")):
                    out.append(f"Compose {card}: held write `{w}`: {oc} starts `{ca.get('local')}` answered (`{wstart}`) and "
                               "`confirmed_at.preselected` gives no `{ruling, off_text}`")
                if ca.get("instance") in insts and insts[ca["instance"]].get("var") != ca.get("local"):
                    out.append(f"Compose {card}: held write `{w}`: {oc}'s `{ca['instance']}` binds `{insts[ca['instance']].get('var')}`, not `{ca.get('local')}`")
        cb = i.get("cited_by")
        for wiz, ctx in (cb or {}).items():
            ho3 = inp(wiz).get("hands_off") or {}
            if wiz not in blocks_by_card or ho3.get("card") != card:
                out.append(f"Compose {card}: `cited_by` names {wiz}, which does not hand off to it")
    return out


def external_held(blocks_by_card: dict[str, dict]) -> dict[str, list]:
    """card (where the question is asked) -> [(card owning the write, write, confirmed_at)]"""
    out: dict[str, list] = {}
    for card, blocks in blocks_by_card.items():
        for w, wd in (((blocks.get("inputs") or {}).get("writes")) or {}).items():
            ca = (wd or {}).get("confirmed_at") or {}
            if (wd or {}).get("confirm") == "held" and ca.get("card"):
                out.setdefault(ca["card"], []).append((card, w, ca))
    return out


def gate(args) -> int:
    if args.write_baseline and args.card:
        print("FAIL --write-baseline refused: it records every card, and it was given one")
        return 1
    reg = load_registry()
    problems = check_registry_pin() + check_registry(reg) + check_prefix_callees()
    cards = [Path(args.card)] if args.card else csd5_cards()
    if not cards:
        problems.append("no card carries a csd:inputs block; CSD/5 checks nothing")
    baseline = json.loads(BASELINE.read_text(encoding="utf-8")) if BASELINE.exists() else {"unowned_prefixes": {}, "undrawn_reasons": {}}
    debts: dict[str, list[str]] = {}
    via_missing: dict[str, list[str]] = {}
    outcomes: dict[str, dict[str, str]] = {}
    models: list = []
    refusals: list[str] = []          # why --write-baseline must not run: a card that did not load, or has a law problem
    tag_owner: dict[str, str] = {}
    dead_counts: dict[str, int] = {}
    dead_examples: dict[str, str] = {}
    blocks_all: dict[str, dict] = {}
    for p_ in csd5_cards():
        try:
            blocks_all[p_.name[:7]] = read_blocks(p_)
        except Exception:
            pass                                  # an unreadable card is reported by its own load below
    EXT_HELD.clear()
    EXT_HELD.update(external_held(blocks_all))
    if not args.card:
        problems += composition_problems(blocks_all, reg)
        problems += misspelled_fences()           # what the export would refuse on, said on a pull request
    for path in cards:
        if not is_csd5(path):
            # Asked for by name: saying nothing would read as a pass.
            problems.append(f"{path.name}: no csd:inputs block. This card has not adopted CSD/5, so nothing was checked")
            continue
        try:
            probs, m, ex, n = check_card(path, reg)
        except Exception as e:                    # a half-written card is that card's problem, never a crash
            msg = str(e) if isinstance(e, CardError) else f"{path.name}: the card is malformed ({type(e).__name__}: {e})"
            problems.append(msg)
            refusals.append(f"{path.name} did not load: {msg.splitlines()[0]}")
            continue
        problems += probs
        if probs:
            refusals.append(f"{m.card} has {len(probs)} law problem(s), first: {probs[0].splitlines()[0]}")
        problems += check_kotlin(m, draft_ids(path))
        problems += unmounted_outcome_problems(path, getattr(args, "strict_outcomes", False))
        # Cards that draw on one surface each declare only what they draw: a tag
        # two cards derive is one instance declared twice (CSD5_GUIDE, shared surfaces).
        for t in m.all_tags():
            if t in tag_owner and tag_owner[t] != m.card:
                problems.append(f"{m.card}: tag `{t}` is also derived by {tag_owner[t]}; an instance is declared by one card")
            tag_owner.setdefault(t, m.card)
        debts[m.card] = m.debts()
        via_missing[m.card] = m.via_missing
        outcomes[m.card] = getattr(m, "outcome_missing", {})
        models.append(m)
        if ex is not None and m.parts_decl is None and hasattr(ex, "dead_count"):
            dead_counts[m.card] = ex.dead_count
            if ex.dead_example is not None:
                dead_examples[m.card] = ", ".join(
                    f"{k}={ex.dead_example[ex.ix[k]]}" for k in m.slots
                    if m.kind[k] in ("context", "local", "write") and ex.dead_example[ex.ix[k]] not in ("idle", "-"))[:300]
        if m.parts_decl is not None and ex is None:
            pass                                      # the split failed its soundness check; nothing was explored
        elif args.write_tla:
            write_tla(m, ex, n, FORMAL)
        else:
            drift = tla_drift(m, ex, n, FORMAL)
            problems += drift
            if args.tlc and not drift and not probs:
                try:
                    problems += tlc_agrees(Path(args.tlc), m, n, FORMAL)
                except (CardError, subprocess.TimeoutExpired) as e:
                    problems.append(str(e))
        tags = m.all_tags()
        stored = sum(r[2].stored for r in m.parts_run) if m.parts_run else getattr(ex, "stored", n)
        shape = f"{n:,} states" + (f" ({stored:,} stored)" if stored != n else "")
        if m.parts_run:
            total, prod, big = parts_summary(m.parts_run)
            shape = (f"{total:,} states" + (f" ({stored:,} stored)" if stored != total else "")
                     + f" in {len(m.parts_run)} parts (product {prod:,}, largest {big:,})")
        elif n > PART_BUDGET:
            shape += f" (over the {PART_BUDGET} one part may have; `--parts {m.card}` shows a split)"
        print(f"[{'OK' if not probs else 'FAIL'}] {m.card} {m.surface}: {shape}, "
              f"{len(m.instances)} instances, {len(tags)} tags, {len(m.debts())} undrawn reasons")
    if args.write_baseline:
        if refusals:
            for r in refusals:
                print("FAIL --write-baseline refused:", r)
            print("csd5: baseline not written; a card that is in error would put its tags in the record as unclaimed")
            return 1
    try:
        unowned = scan_prefixes(reg)
    except CardError as e:
        problems.append(str(e))
        unowned = {}
    unreadable = scan_unreadable()
    unclaimed = None if args.card else unclaimed_by_file(models)
    if args.write_baseline:
        new, rises = build_baseline(baseline, unowned, debts, unreadable, via_missing, unclaimed or {}, args.debts, outcomes)
        for r in rises:
            print(r)
        BASELINE.write_text(json.dumps(new, indent=1) + "\n", encoding="utf-8")
        print(f"baseline written: {sum(unowned.values())} tags under {len(unowned)} unowned prefixes; "
              f"{sum(len(v) for v in unreadable.values())} unreadable tag expressions in {len(unreadable)} files; "
              f"{sum(len(v) for v in (unclaimed or {}).values())} unclaimed tags in {len(unclaimed or {})} files; "
              f"{sum(len(v) for v in via_missing.values())} inputs without via"
              + ("" if args.debts else "; `undrawn_reasons` kept as recorded (--debts re-records it)"))
    else:
        base = baseline.get("unowned_prefixes", {})
        problems += ratchet(unowned, debts, baseline, unreadable, via_missing, unclaimed)
        problems += outcome_ratchet(outcomes, baseline)
        def gone(key, got):
            rec = baseline.get(key, {})
            return sum(len(set(v) - set(got.get(k, []))) for k, v in rec.items() if isinstance(v, list)) if got is not None else 0
        print(f"inputs without via: {sum(len(v) for v in via_missing.values())} in {sum(1 for v in via_missing.values() if v)} card(s)"
              + f" ({gone('inputs_without_via', via_missing)} recorded name(s) can be removed)"
              + f"; unclaimed tags: {sum(len(v) for v in (unclaimed or {}).values())} in {len(unclaimed or {})} file(s)"
              + f" ({gone('unclaimed_tags', unclaimed)} recorded name(s) can be removed)")
        lower = sum(1 for p, n in base.items() if unowned.get(p, 0) < n)
        print(f"unowned prefixes: {len(unowned)} prefixes, {sum(unowned.values())} tags "
              f"(baseline {sum(base.values())}{'; ' + str(lower) + ' can be lowered' if lower else ''})")
    problems += dead_end_problems(dead_counts, dead_examples, bool(args.write_baseline))
    problems += rowless_stale(models)
    print(f"dead ends: {sum(dead_counts.values())} state(s) in {sum(1 for v in dead_counts.values() if v)} of {len(dead_counts)} explored card(s)")
    for p in problems:
        print("FAIL", p)
    print("csd5:", "FAIL" if problems else "ok", f"({len(cards)} card(s))")
    return 1 if problems else 0


def tag_line(src: str, tag: str) -> int | None:
    """The first line of `src` that spells `tag` (as a literal, or as the part before its first `$`), else None
    (a tag a constant, a template or a prefix callee makes has no line of its own)."""
    for needle in (f'"{tag}"', tag, re.split(r"\$", tag, maxsplit=1)[0]):
        if needle and needle in src:
            return src[:src.index(needle)].count("\n") + 1
    return None


def load_model(path: Path, reg: dict):
    """(Model, None), or (None, the problem line) for a card that does not load: malformed YAML, a block of the
    wrong shape, a missing key. Whatever the cause, it is that card's problem and not a crash."""
    try:
        return Model(path.name[:7], read_blocks(path), reg), None
    except Exception as e:
        msg = str(e) if isinstance(e, CardError) else f"{path.name}: the card is malformed ({type(e).__name__}: {e})"
        return None, msg.splitlines()[0]


def show_unclaimed(card_id: str) -> int:
    """For one card: per Kotlin file it names, each tag no card accounts for, with file:line."""
    reg = load_registry()
    models, broken = [], {}
    for path in sorted(CARDS.glob("CSD-*.md")):
        try:
            adopted = is_csd5(path)
        except Exception as e:
            adopted, broken[path.name[:7]] = False, f"{path.name}: unreadable ({e})"
        if not adopted:
            continue
        m, why = load_model(path, reg)
        if m is None:
            broken[path.name[:7]] = why
        else:
            models.append(m)
    for card, why in sorted(broken.items()):
        print(f"FAIL {why}   (this card is left out of the claims below)")
    mine = next((m for m in models if m.card == card_id), None)
    if mine is None:
        if card_id in broken:
            return 1
        unadopted = next((p for p in CARDS.glob(f"{card_id}*.md")), None)
        print(f"{card_id}: " + ("has not adopted CSD/5 (no csd:inputs block), so nothing is claimed" if unadopted
                                else "no card of that id"))
        return 1
    out = unclaimed_by_file(models)
    n = 0
    for rel in mine.kotlin:
        tags = out.get(rel, [])
        src = (ROOT / rel).read_text(encoding="utf-8") if (ROOT / rel).exists() else ""
        print(f"{rel}: {len(tags)} unclaimed")
        for t in tags:
            ln = tag_line(src, t)
            print(f"  {rel}:{ln if ln else '?'}  {t}" + ("" if ln else "   (made by a constant, a template or a prefix callee)"))
        n += len(tags)
    print(f"{card_id}: {n} unclaimed tag(s) in the files it names; claim one with a `was:` row or an instance")
    return 0


def show_tags(card_id: str) -> int:
    reg = load_registry()
    path = next((p for p in csd5_cards() if p.name.startswith(card_id)), None)
    if path is None:
        print(f"no CSD/5 card matches {card_id}")
        return 1
    m, why = load_model(path, reg)
    if m is None:
        print(f"FAIL {why}")
        return 1
    was = m.was_map()
    width = max(len(o) for o, _ in was) if was else 10
    for old, new in sorted(was):
        print(f"{old:{width}}  {'=' if old == new else '->'}  {new}")
    merges: dict[str, list[str]] = {}
    for o, n in was:
        merges.setdefault(n, []).append(o)
    for n, os_ in sorted(merges.items()):
        if len(os_) > 1 and "<option>" not in n:
            print(f"merge: {len(os_)} old tags -> {n}: {', '.join(sorted(os_))}")
    renamed = {n for o, n in was if o != n}
    print(f"\n{len(was)} old tags; {sum(1 for o, n in was if o == n)} unchanged, {len(renamed)} derived tags replace the rest.")
    new_only = sorted(set(m.all_tags()) - {n for _, n in was})
    print(f"{len(new_only)} derived tags have no old tag: " + ", ".join(new_only))
    return 0


EXPORT_SCHEMA_DOC = """\
CSD/5 tag export, schema 2. Read this before trusting a value.
cards.<id>.tags.<tag>: every tag the CARD derives. The BUILD may not draw it yet. `drawn` says whether the tag is
  in the card's Kotlin files today; `drawn_as` is the tag the build actually draws (the tag itself, else the `was:`
  entry found in the Kotlin, else null). Drive the app by `drawn_as`; fail a step whose `drawn_as` is null.
  `keyed`/`key`: a per-key tag (`.<member>`); `option`: a Choice option (the value is the tag's key); `template`
  and `pattern`: a tag with `$` or `<key>` is matched by `pattern` (a regex, fullmatch), never by equality.
  `was`: old tags that are plain strings; `was_templates`: old tags with `$`, with a regex each; `was_family`: old
  tags of a Choice that name the whole family, not one option. `cards`: the cards that claim the tag (more than
  one only when they list each other under Pairs with; the tag is then exported once, under the first card).
cards.<id>.state_roots.<root>: `states` are the states the card gives the StateBlock; `value` says how the build
  carries it. `token`: the code sets the state token as the element's value, so compare the value. `text`: the code
  sets localized text (or the source was not found), so check PRESENCE only; never compare the value.
failing: with --allow-failing, each card whose gate has problems, with its lines. `advisory`: formal-module (TLA)
  drift per card, which does not change a tag. summary: counts.
Fatal always (even with --allow-failing): a gated card that does not load, a misspelled csd:inputs fence, a registry
that is not the pinned copy. Fatal unless --allow-failing: a law problem, a Kotlin accounting problem, a tag two
cards claim without listing each other. Not run: the global ratchets and the TLA drift lines (they change no tag).
"""

_KEY = re.compile(r"<[a-z_0-9]+>")
_TPLPART = re.compile(r"(\$\{[^}]*\}|\$[A-Za-z_]\w*|<[a-z_0-9]+>)")


def tag_pattern(tag: str) -> str:
    """A regex (for fullmatch) for a tag with `$` templates and `<key>` slots."""
    return "".join(".+" if i % 2 else re.escape(p) for i, p in enumerate(_TPLPART.split(tag)))


def registry_pin_commit(pin: Path = REGISTRY_PIN) -> str:
    """The CC commit the registry is pinned to, from the same file `check_registry_pin` reads."""
    rows = [l.split("\t") for l in pin.read_text(encoding="utf-8").splitlines() if l and not l.startswith("#")]
    commits = [r[1] for r in rows if r[0] == "commit" and len(r) >= 2]
    if len(commits) != 1:
        raise CardError(f"{pin.name}: expected exactly one `commit` row, found {len(commits)}")
    return commits[0]


def _drawn_in(tag: str, literals: set[str], pats: list) -> bool:
    if tag in literals:
        return True
    probe = _KEY.sub("K", tag)
    if probe != tag:
        base = tag.split(".<")[0]
        if base in literals or any(l.startswith(base + ".") for l in literals):
            return True
    return any(p.fullmatch(probe) for p in pats)


def _option_owns(old: str, opt: str) -> bool:
    """An old tag that names one Choice option: its last word is the option or the option's first words."""
    if "$" in old:
        return False
    tail = old.rsplit("_", 1)[-1]
    return opt == tail or opt.startswith(tail + "_") or old.endswith("_" + opt)


def _state_value(names: list[str], srcs: dict[str, str], states: tuple[str, ...] = ()) -> tuple[str, str | None]:
    """('token'|'text', file:line). `token` where the call that tags the root passes a `.token`, or passes a local
    `val x = when (...) { ... -> "literal" }` every literal of which is one of the card's states for that root.
    Anything else is `text`: the runner then checks presence only."""
    for name in names:
        for rel, src in srcs.items():
            for mt in re.finditer(re.escape(name) + r'"\s*,\s*([^\n]*)', src):
                where = f"{rel}:{src[:mt.start()].count(chr(10)) + 1}"
                if re.match(r"\s*[\w.?]*\btoken\b", mt.group(1)):
                    return "token", where
                arg = re.match(r"\s*([A-Za-z_]\w*)\s*\)", mt.group(1))
                if arg and states:
                    decl = None
                    for d in re.finditer(r"\bval\s+" + re.escape(arg.group(1)) + r"\s*=\s*when\s*\([^)]*\)\s*\{([^}]*)\}",
                                         src[:mt.start()]):
                        decl = d
                    if decl:
                        arms = [a.split("->", 1)[1].strip() for a in decl.group(1).splitlines() if "->" in a]
                        lits = [re.fullmatch(r'"([^"$]*)"', a) for a in arms]
                        if arms and all(lits) and {l.group(1) for l in lits} <= set(states):
                            return "token", where
                return "text", where
    return "text", None


def export_card(m: "Model", literals: set[str] | None = None, srcs: dict[str, str] | None = None) -> dict:
    """One gated card as the QA runner resolves it (see EXPORT_SCHEMA_DOC). `literals` are the tags the card's
    Kotlin draws, read the way check_kotlin reads them; given only by a test that plants a change."""
    if literals is None:
        literals = set()
        for rel in m.kotlin:
            if (ROOT / rel).exists():
                literals |= kotlin_tag_refs(ROOT / rel).tags
    if srcs is None:
        srcs = {rel: (ROOT / rel).read_text(encoding="utf-8") for rel in m.kotlin if (ROOT / rel).exists()}
    pats = [re.compile(tag_pattern(l)) for l in literals if "$" in l]
    before = len(m.problems)
    tagmap = m.all_tags()
    was = m.was_map()
    if m.problems[before:]:
        raise CardError(f"{m.card}: tag derivation is ambiguous: {m.problems[before].splitlines()[0]}")
    tags: dict[str, dict] = {}
    for inst in m.instances:
        per = inst.get("per")
        for slot, tag in m.tags(inst):
            keyed = tag.endswith(">") and per is not None
            option = None
            if inst["primitive"] == "Choice":
                tail = tag.rsplit(".", 1)[-1]
                option = None if tail == "<option>" else tail
            tags[tag] = {"primitive": inst["primitive"], "instance": inst["id"], "slot": slot or None,
                         "keyed": keyed or (inst["primitive"] == "Choice" and option is None),
                         "key": per if keyed else ("option" if inst["primitive"] == "Choice" else None),
                         "option": option, "was": [], "was_family": []}
    if set(tags) != set(tagmap):
        raise CardError(f"{m.card}: export and all_tags() disagree on {sorted(set(tags) ^ set(tagmap))[:3]}")
    for old, new in was:
        if new in tags:
            targets, family = [new], False
        elif new.endswith(".<option>"):
            base = new[:-len("<option>")]
            targets = [t for t, v in tags.items() if v["primitive"] == "Choice" and t.startswith(base)]
            family = True
        else:
            targets, family = [], False
        if not targets:
            raise CardError(f"{m.card}: `was:` old tag `{old}` maps to `{new}`, which the export has no tag for")
        owners = [t for t in targets if family and tags[t]["option"] and _option_owns(old, tags[t]["option"])]
        for t in targets:
            if not family or t in owners:
                tags[t]["was"].append(old)
            elif not owners:
                tags[t]["was_family"].append(old)
    out = {}
    for tag, v in tags.items():
        plain = sorted({o for o in v["was"] if "$" not in o})
        tpls = sorted({o for o in v["was"] if "$" in o})
        drawn = _drawn_in(tag, literals, pats)
        as_ = tag if drawn else next((o for o in plain + tpls if o in literals
                                      or ("$" not in o and any(p.fullmatch(o) for p in pats))), None)
        templ = "$" in tag or bool(_KEY.search(tag))
        out[tag] = {**v, "was": plain, "was_family": sorted(set(v["was_family"])),
                    "was_templates": [{"tag": o, "pattern": tag_pattern(o)} for o in tpls],
                    "template": templ, "pattern": tag_pattern(tag) if templ else None,
                    "drawn": drawn, "drawn_as": as_, "cards": [m.card]}
    roots = {}
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            root = m.tags(inst)[0][1]
            val, where = _state_value([root] + out[root]["was"], srcs, tuple(inst.get("_states", {})))
            roots[root] = {"states": list(inst.get("_states", {})), "value": val, "value_source": where}
    if not out:
        raise CardError(f"{m.card}: the card is gated and derives no tag; the export would be an empty card")
    return {"surface": m.surface, "gated": True, "tags": dict(sorted(out.items())), "state_roots": dict(sorted(roots.items()))}


PAIRS_WITH = re.compile(r"^\*\*Pairs with\*\*:([^\n]*)", re.M)


def pairs_of(path: Path) -> set[str]:
    return set(re.findall(r"CSD-\d{3}", " ".join(PAIRS_WITH.findall(path.read_text(encoding="utf-8")))))


def cross_card(cards: dict, pairs: dict[str, set[str]]) -> dict[str, list[str]]:
    """A tag two cards claim is refused unless both list each other under Pairs with; then it is kept once, under
    the first card, with `cards: [..]`. Returns {card: [problem lines]} and edits `cards` in place."""
    owners: dict[str, list[str]] = {}
    for cid in sorted(cards):
        for t in cards[cid]["tags"]:
            owners.setdefault(t, []).append(cid)
    lines: dict[str, list[str]] = {}
    for t, cs in sorted(owners.items()):
        if len(cs) < 2:
            continue
        if all(b in pairs.get(a, set()) and a in pairs.get(b, set()) for a in cs for b in cs if a != b):
            cards[cs[0]]["tags"][t]["cards"] = list(cs)
            for c in cs[1:]:
                del cards[c]["tags"][t]
        else:
            for c in cs:
                lines.setdefault(c, []).append(
                    f"{c}: tag `{t}` is also derived by {', '.join(x for x in cs if x != c)}, and they do not list each other under Pairs with")
    return lines


def misspelled_fences(cards_dir: Path | None = None) -> list[str]:
    """Cards with no CSD/5 block whose text still names `csd:inputs`: a misspelled fence would drop the card from the
    export without a word. The export refuses on these, and so does the gate, because the export runs only on a
    release: CSD-149 said in prose that it "carries no `csd:inputs`", passed every pull-request check, and stopped
    the v0.6.10 release job after the tag was pushed. Prose names the blocks in words ("the three CSD/5 blocks")."""
    out = []
    for path in sorted((cards_dir or CARDS).glob("CSD-*.md")):
        if not is_csd5(path) and "csd:input" in path.read_text(encoding="utf-8").lower():
            out.append(f"{path.name[:7]}: the text names `csd:inputs` but no ```yaml csd:inputs fence parses; "
                       "a misspelled fence would drop the card from the export")
    return out


def export(out: Path, cards_dir: Path | None = None, reg: dict | None = None, allow_failing: bool = False) -> int:
    """Write every gated card's derived tags to `out` (JSON). Refused, with `out` removed, when a gated card does not
    load, a csd:inputs fence is misspelled, the registry is not the pinned copy, or (unless `allow_failing`) a card
    has gate problems or two cards claim a tag."""
    import os
    out.unlink(missing_ok=True)
    reg = reg or load_registry()
    cards_dir = cards_dir or CARDS
    cards, drafts, not_gated, fatal = {}, [], [], list(check_registry_pin())
    failing: dict[str, list[str]] = {}
    advisory: dict[str, list[str]] = {}
    pairs: dict[str, set[str]] = {}
    for path in sorted(cards_dir.glob("CSD-*.md")):
        cid = path.name[:7]
        text = path.read_text(encoding="utf-8")
        if is_csd5(path):
            pairs[cid] = pairs_of(path)
            try:
                probs, m, ex, n = check_card(path, reg)
            except Exception as e:
                msg = str(e) if isinstance(e, CardError) else f"{path.name}: the card is malformed ({type(e).__name__}: {e})"
                fatal.append(f"{cid}: {msg.splitlines()[0]}")
                continue
            lines = list(probs) + check_kotlin(m, draft_ids(path))
            if ex is not None:
                try:
                    advisory[cid] = tla_drift(m, ex, n, FORMAL)
                except Exception as e:
                    advisory[cid] = [f"{cid}: TLA drift not checked ({e})"]
            try:
                cards[cid] = export_card(m)
            except CardError as e:
                fatal.append(str(e).splitlines()[0])
                continue
            if lines:
                failing[cid] = lines
        else:
            (drafts if DRAFT_FENCE.search(text) else not_gated).append(cid)
    fatal += misspelled_fences(cards_dir)
    if not cards and not fatal:
        fatal.append("no CSD/5 card was found; the card parser finds nothing where cards exist")
    for c, ls in cross_card(cards, pairs).items():
        failing.setdefault(c, []).extend(ls)
    if fatal or (failing and not allow_failing):
        for f in fatal:
            print(f"FAIL export: {f}")
        for c, ls in sorted(failing.items()):
            for l in ls[:3]:
                print(f"FAIL export: {c}: {l.splitlines()[0]}")
            if len(ls) > 3:
                print(f"FAIL export: {c}: ... and {len(ls) - 3} more")
        print(f"export refused: {len(fatal)} fatal, {len(failing)} card(s) failing the gate; nothing written"
              + ("" if fatal else " (--allow-failing records them under `failing`)"))
        return 1
    allt = [(c, t, v) for c, d in cards.items() for t, v in d["tags"].items()]
    summary = {"cards": len(cards), "tags": len(allt), "drawn": sum(v["drawn"] for _, _, v in allt),
               "drawn_as_differs": sum(1 for _, t, v in allt if v["drawn_as"] not in (None, t)),
               "drawn_as_null": sum(1 for _, _, v in allt if v["drawn_as"] is None),
               "keyed": sum(v["keyed"] for _, _, v in allt), "templates": sum(v["template"] for _, _, v in allt),
               "failing_cards": len(failing)}
    doc = {"schema": 2, "schema_doc": EXPORT_SCHEMA_DOC, "client_version": (ROOT / "VERSION").read_text(encoding="utf-8").strip(),
           "registry_pin": registry_pin_commit(), "cards": cards, "drafts": sorted(drafts),
           "not_gated": sorted(not_gated), "failing": failing,
           "advisory": {c: l for c, l in advisory.items() if l}, "summary": summary,
           "shell": sorted(f"{p}_" for p in reg["shell_prefixes"])}
    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = out.with_name(out.name + ".tmp")
    tmp.write_text(json.dumps(doc, sort_keys=True, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    os.replace(tmp, out)
    print(f"export: {summary} -> {out}")
    return 0


# ─── self-test ───────────────────────────────────────────────────────────────

def draft8_card() -> dict:
    """Registry draft 8 on a small card written here, tied to no Kotlin: a read the screen asks again, a write whose
    refusals it draws apart, an order between two lines, a line drawn on a computer only, a row placed at a scope of
    the Commons from the federation's surface, and a row addressed to one recipient."""
    said = lambda v: [{"set": {"said": v}}]                                           # noqa: E731
    sheet = lambda w: {"id": f"{w}_sheet", "primitive": "ConfirmSheet", "confirm": [{   # noqa: E731
        "issue": w, "on_ok": said("done"), "on_refused": said("other"), "on_fail": said("failed")}]}
    return {
        "inputs": {
            "context": ["platform"],
            "local": {"body": {"type": "text"},
                      "said": {"type": "enum", "values": ["none", "done", "full", "taken", "other", "failed"]}},
            "reads": {"feed": {"carries": {"kind": {"type": "enum", "values": ["some", "nothing"]}}}},
            "writes": {
                "join": {"sends": [], "confirm": False, "row": None, "refusals": ["room.full", "room.taken"]},
                "tell": {"sends": ["body"], "confirm": True, "entered_at": "self",
                         "row": {"family": "chat:*", "verb": "attest", "scope": "self", "addressed": True}},
                "publish": {"sends": ["body"], "confirm": True, "entered_at": "federation",
                            "row": {"family": "chat:*", "verb": "attest", "scope": "species"}},
            }},
        "view": {"flow": "selftest", "instances": [
            {"id": "feed", "primitive": "StateBlock", "of": "feed", "states": {
                "idle": "feed = idle", "loading": "feed = pending", "error": "feed = failed",
                "populated": "feed = ok and feed.kind = some", "empty": "feed = ok and feed.kind = nothing"}},
            {"id": "newest", "primitive": "FieldRow", "of": "feed", "present": "feed = ok and feed.kind = some",
             "before": "older"},
            {"id": "older", "primitive": "FieldRow", "of": "feed", "present": "feed = ok and feed.kind = some"},
            {"id": "body", "primitive": "Field", "var": "body"},
            {"id": "said_full", "primitive": "FieldRow", "present": "said = full"},
            {"id": "said_taken", "primitive": "FieldRow", "present": "said = taken"},
            {"id": "said_other", "primitive": "FieldRow", "present": "said = other"},
            {"id": "said_failed", "primitive": "FieldRow", "present": "said = failed"},
            {"id": "on_a_computer", "primitive": "FieldRow", "present": "platform = desktop"},
            sheet("tell"), sheet("publish"),
        ]},
        "acts": {"acts": [
            {"id": "load", "present": "feed = idle", "effect": [{"ask": "feed"}]},
            {"id": "refresh", "present": "feed != idle", "effect": [{"reask": "feed"}]},
            {"id": "forget", "present": "feed != idle", "effect": [{"drop": ["feed"]}]},
            {"id": "join", "effect": [{
                "issue": "join", "on_ok": said("done"),
                "on_refused": {"room.full": said("full"), "room.taken": said("taken"), "other": said("other")},
                "on_fail": said("failed")}]},
            {"id": "tell", "effect": [{"open": "tell_sheet"}]},
            {"id": "publish", "effect": [{"open": "publish_sheet"}]},
        ]}}


def read_truth(events) -> tuple[str, bool]:
    """What a StateBlock draws after these events on its read, written apart from the explorer (as CC
    `formal/screen/check_screen.py` states it): (the state, whether `freshness` is drawn). An ask drops what the read
    holds, and an ask again keeps it: an answer in its own state, a failure as `error`. An answer or a failure ends a
    pending ask and is nothing otherwise. A re-read with no answer leaves the held answer stale until a re-read is
    answered, or until the answer is let go."""
    kind, pending, failed, stale = None, False, False, False
    for e, k in events:
        if e == "ask" or (e == "reask" and kind is None and not failed):
            kind, pending, failed, stale = None, True, False, False
        elif e == "reask":
            pending = True
        elif e == "answer" and pending:
            kind, pending, failed, stale = k, False, False, False
        elif e == "fail" and pending:
            pending = False
            if kind is None:
                failed = True
            else:
                stale = True
        elif e == "drop":
            kind, pending, failed, stale = None, False, False, False
    if kind is not None:
        return ({"some": "populated", "nothing": "empty"}[kind], stale)
    return ("error" if failed else "loading" if pending else "idle", False)


def reread_disagreements(reg: dict, depth: int = 6) -> list[str]:
    """Every sequence of up to `depth` events on the read of `draft8_card` (ask, ask again, an answer of each kind, no
    answer, let go), run through the Explorer's own steps, with what its StateBlock draws after each compared with
    `read_truth`. Returns the sequences that disagree (CC formal/screen, the property of a read asked again)."""
    m = Model("CSD-000", draft8_card(), reg)
    ex = Explorer(m)
    block = next(i for i in m.instances if i["primitive"] == "StateBlock")
    events = [("ask", None), ("reask", None), ("answer", "some"), ("answer", "nothing"), ("fail", None), ("drop", None)]
    step_memo: dict[tuple, tuple] = {}

    def step(s, ev):
        key = (s, ev)
        if key not in step_memo:
            e, k = ev
            if e == "ask":
                t = ex.apply({"ask": "feed"}, s)[0]
            elif e == "reask":
                t = ex.apply({"reask": "feed"}, s)[0]
            elif e == "drop":
                t = ex.apply({"drop": ["feed"]}, s)[0]
            else:
                want = (f"answered (kind={k})" if e == "answer" else ("fails", "gets no answer"))
                t = s
                for label, u in ex.successors(s):
                    if label.startswith("feed") and (label.endswith(want) if isinstance(want, str)
                                                    else label.endswith(want)):
                        t = u
                        break
            step_memo[key] = t
        return step_memo[key]

    start = ex.initial({"platform": "desktop"})
    out: list[str] = []
    frontier = [((), start)]
    for _ in range(depth):
        nxt = []
        for seq, s in frontier:
            for ev in events:
                t = step(s, ev)
                seq2 = seq + (ev,)
                on, fresh = ex.draw(t, block)
                got = (on[0] if len(on) == 1 else f"{len(on)} states", fresh)
                if got != read_truth(seq2):
                    out.append(f"L3 after {' '.join(e + (':' + k if k else '') for e, k in seq2)}: the explorer draws "
                               f"{got} and the reading of CC formal/screen is {read_truth(seq2)}")
                    if len(out) >= 3:
                        return out
                nxt.append((seq2, t))
        frontier = nxt
    return out


def draft8_self_test(run, reg: dict, inst, tlc: str | None = None) -> tuple[list, int, int]:
    """Registry draft 8, planted: (planted defects as `(law, what, problems)`, how many permitted cards were refused,
    how many permitted cards there are)."""
    mod = sys.modules[__name__]
    d8 = draft8_card()
    refused, accepted = 0, 0

    def permitted(what: str, problems: list[str]) -> None:
        nonlocal refused, accepted
        accepted += 1
        refused += 1 if problems else 0
        print(f"[{'REFUSED' if problems else 'accepted'}] {what}")
        for line in problems[:3]:
            print(f"        {line.splitlines()[0]}")

    clean = run(lambda b: None, base=d8)
    permitted("L3, L6, L15: a read asked again, a write whose refusals are drawn apart, an order between two lines, "
              "a line on a computer only, a row at `species` and a row addressed to one recipient behind their sheets",
              clean)
    out: list[tuple[str, str, list[str]]] = []

    def plant(law, what, mutate, regm=None):
        out.append((law, what, [] if clean else run(mutate, regm, law, base=d8)))

    def one_step(b, w):
        b["inputs"]["writes"][w]["confirm"] = False
        e = inst(b, f"{w}_sheet")["confirm"]
        b["view"]["instances"] = [i for i in b["view"]["instances"] if i["id"] != f"{w}_sheet"]
        next(a for a in b["acts"]["acts"] if a["id"] == w)["effect"] = e

    def refusal(b):
        return next(a for a in b["acts"]["acts"] if a["id"] == "join")["effect"][0]

    def block(b):
        return b["view"]["instances"][0]

    def busy_draws_loading(b):
        b["inputs"]["local"]["busy"] = {"type": "bool"}
        next(a for a in b["acts"]["acts"] if a["id"] == "refresh")["effect"] = [{"set": {"busy": True}}, {"reask": "feed"}]
        block(b)["states"]["loading"] = "feed = pending or busy"

    plant("L6", "a row placed at `species` from the federation's surface is sent in one step (commons_one_scope)",
          lambda b: one_step(b, "publish"))
    plant("L6", "a row addressed to one recipient, entered on the person's own surface, is sent in one step (addressed_as_self)",
          lambda b: one_step(b, "tell"))
    plant("L6", "a row addressed to one recipient that does not state `self`",
          lambda b: b["inputs"]["writes"]["tell"]["row"].update({"scope": "community"}))
    plant("L6", "a write entered on a surface that is no circle: `species` is a scope a row is placed at",
          lambda b: b["inputs"]["writes"]["publish"].update({"entered_at": "species"}))
    plant("L3", "`loading` is drawn while a read that holds an answer is asked again (reread_as_loading)", busy_draws_loading)
    plant("L3", "a line is drawn from a stale answer where no StateBlock of its read is present (stale_unmarked)",
          lambda b: block(b).update({"present": "feed != ok or feed.kind = nothing"}))
    plant("L3", "a write lists `refusals:` and its `on_refused` is one list",
          lambda b: refusal(b).update({"on_refused": [{"set": {"said": "other"}}]}))
    plant("L3", "a write lists a refusal its `on_refused` has no entry for",
          lambda b: refusal(b)["on_refused"].pop("room.taken"))
    plant("L3", "an `on_refused` has an entry for a refusal the write does not list",
          lambda b: refusal(b)["on_refused"].update({"room.closed": []}))
    plant("L3", "an `on_refused` mapping with no entry `other`", lambda b: refusal(b)["on_refused"].pop("other"))
    plant("L3", "an `on_refused` mapping on a write that lists no `refusals:`",
          lambda b: b["inputs"]["writes"]["join"].pop("refusals"))
    plant("L3", "no answer is drawn exactly as one listed refusal is (failed_as_refused)",
          lambda b: refusal(b).update({"on_fail": [{"set": {"said": "full"}}]}))
    plant("L15", "a `before:` that names no instance of the card", lambda b: inst(b, "newest").update({"before": "oldest"}))
    plant("L15", "a `before:` that names its own instance", lambda b: inst(b, "newest").update({"before": "newest"}))
    plant("L15", "an order that runs in a circle", lambda b: inst(b, "older").update({"before": "newest"}))
    plant("L15", "an order between two instances no reachable state draws together",
          lambda b: inst(b, "older").update({"present": "feed = ok and feed.kind = nothing"}))
    plant("L9", "a `reask:` that is only ever an `ask:`, so the read is never asked again",
          lambda b: next(a for a in b["acts"]["acts"] if a["id"] == "refresh").update({"present": "feed = pending"}))
    plant("L8", "a context value the registry does not have for `platform`",
          lambda b: inst(b, "on_a_computer").update({"present": "platform = watch"}))
    plant("registry", "the registry has lost L15", lambda b: None, lambda r: r["laws"].pop("L15"))
    plant("registry", "the registry has no effect `reask`", lambda b: None, lambda r: r["model"]["effects"].pop("reask"))
    plant("registry", "the registry names an effect this tool does not explore", lambda b: None,
          lambda r: r["model"]["effects"].update({"poll": "ask a read on a timer"}))
    plant("registry", "the registry's StateBlock has no `freshness` slot", lambda b: None,
          lambda r: r["primitives"]["StateBlock"]["slots"].remove("freshness"))
    plant("registry", "the registry has lost the break `stale_unmarked`", lambda b: None,
          lambda r: r["model"]["breaks"].pop("stale_unmarked"))

    # The breaks that are readings, not cards: each is switched on, as CC formal/screen switches its MUT, and the same
    # clean card must then fail.
    def under(brk: str, fn):
        mod.BREAKS.add(brk)
        try:
            return fn()
        finally:
            mod.BREAKS.discard(brk)

    out.append(("L6", "with the Commons read as one scope, the clean card's confirmed row at `species` fails (commons_one_scope)",
                [] if clean else under("commons_one_scope", lambda: run(lambda b: None, None, "L6", base=d8))))
    out.append(("L6", "with an addressed row read as `self`, the clean card's confirmed addressed row fails (addressed_as_self)",
                [] if clean else under("addressed_as_self", lambda: run(lambda b: None, None, "L6", base=d8))))
    out.append(("L3", "with `loading` drawn during a re-read, the clean card fails (reread_as_loading)",
                [] if clean else under("reread_as_loading", lambda: run(lambda b: None, None, "L3", base=d8))))
    out.append(("L3", "with a stale answer drawn without `freshness`, the clean card fails (stale_unmarked)",
                [] if clean else under("stale_unmarked", lambda: run(lambda b: None, None, "L3", base=d8))))
    out.append(("L9", "with one refusal's entry taken for every refusal, the other entries are never drawn (refusal_remedy_crossed)",
                [] if clean else under("refusal_remedy_crossed", lambda: run(lambda b: None, None, "L9", base=d8))))
    agree = reread_disagreements(reg)
    permitted("L3: over every sequence of up to six events on a read, the explorer draws what CC formal/screen reads", agree)
    for brk in ("reread_as_loading", "stale_unmarked", "freshness_kept"):
        out.append(("L3", f"over those sequences, the reading `{brk}` disagrees with CC formal/screen",
                    [] if agree else under(brk, lambda: reread_disagreements(reg))))
    names = [p for p in (f"L6 the pill of `{sc}` names `{pill(sc)}`" for sc in SCOPES) if not p.endswith(f"names `{p.split('`')[1]}`")]
    permitted("L6: a ScopePill names each of the seven scopes by its own name", names)
    out.append(("L6", "with the Commons folded, the pill of `species` names `federation` (pill_folds_commons)",
                under("pill_folds_commons", lambda: [f"L6 the pill of `{sc}` names `{pill(sc)}`"
                                                    for sc in SCOPES if pill(sc) != sc])))
    entries = [(listed, reason) for listed in ([], ["a"], ["a", "b"]) for reason in (None, "a", "b", "c")]
    truth = lambda listed, reason: "refused" if not listed else (reason if reason in listed else "other")   # noqa: E731
    wrong = [f"L3 a refusal `{reason}` of a write that lists {listed} takes `{refusal_entry(listed, reason)}`"
             for listed, reason in entries if refusal_entry(listed, reason) != truth(listed, reason)]
    permitted("L3: a refusal takes the entry of its own reason id where the write lists it, and `other` otherwise", wrong)
    out.append(("L3", "with one entry taken for every refusal, a refusal that carries another id takes it (refusal_remedy_crossed)",
                under("refusal_remedy_crossed", lambda: [
                    f"L3 a refusal `{reason}` of a write that lists {listed} takes `{refusal_entry(listed, reason)}`"
                    for listed, reason in entries if refusal_entry(listed, reason) != truth(listed, reason)])))
    # What the card generates: one case per listed refusal and one `other`, in place of `refused`; a `freshness` tag on
    # the StateBlock of the read asked again; the order in the join.
    m8 = Model("CSD-000", draft8_card(), reg)
    ids = {c["id"] for c in derive_cases(m8)}
    gen = []
    for want in ("CSD-000 join=refused:room.full", "CSD-000 join=refused:room.taken", "CSD-000 join=refused:other"):
        if want not in ids:
            gen.append(f"cases: `{want}` is missing")
    if "CSD-000 join=refused" in ids:
        gen.append("cases: `join=refused` stands beside its listed refusals")
    if "state_selftest_feed__freshness" not in m8.all_tags():
        gen.append("tags: the StateBlock of a read asked again derives no `__freshness`")
    ex8 = Explorer(m8)
    n8 = ex8.explore()
    j8 = json.loads(join_export(m8, n8))
    if (j8.get("order") or [{}])[0].get("first", {}).get("id") != "newest" or not j8["reads"]["feed"].get("asked_again") \
            or j8["writes"]["join"].get("refusals") != ["room.full", "room.taken"] or not j8["writes"]["tell"].get("addressed"):
        gen.append("join: the order, the read asked again, the listed refusals or the addressed row is not exported")
    permitted("cases, tags and the join carry the listed refusals, `freshness`, the order and the addressed row", gen)
    if tlc:
        with tempfile.TemporaryDirectory() as tmp:
            write_tla(m8, ex8, n8, Path(tmp))
            try:
                dist, violated, tail = run_tlc(Path(tlc), Path(tmp), "CSD000")
            except (CardError, subprocess.TimeoutExpired) as e:
                dist, violated = None, [str(e)]
        permitted(f"TLC: a read asked again and refusals drawn apart: TLC {dist} states, explorer {n8}",
                  [] if dist == n8 and not violated else [f"TLC finds {dist} states, violates {violated}; the explorer {n8}"])
        tb = draft8_card()
        tb["view"]["instances"][0]["present"] = "feed != ok or feed.kind = nothing"
        tb["view"]["instances"][0]["states"].pop("populated")
        tm = Model("CSD-000", tb, reg)
        tex = Explorer(tm)
        tn = tex.explore()
        with tempfile.TemporaryDirectory() as tmp:
            write_tla(tm, tex, tn, Path(tmp))
            try:
                _, violated, tail = run_tlc(Path(tlc), Path(tmp), "CSD000")
            except (CardError, subprocess.TimeoutExpired) as e:
                violated = []
        out.append(("TLC", "TLC on a module generated from a card that draws a stale answer with no StateBlock present",
                    [f"TLC violates {v}" for v in violated if "stale_answer_draws_freshness" in v]))
    return out, refused, accepted


def self_test(tlc: str | None = None) -> int:
    reg = load_registry()
    path = next((p for p in csd5_cards() if p.name.startswith("CSD-070")), None)
    if path is None:
        print("self-test needs CSD-070, the worked card")
        return 1
    clean = read_blocks(path)

    def inst(blocks, iid):
        pool = (blocks["view"]["instances"]) + (blocks["acts"]["acts"])
        return next(i for i in pool if i["id"] == iid)

    def strip_drop(effs, name):
        return [dict(e, drop=[n for n in e["drop"] if n != name]) if "drop" in e else e for e in effs]

    def run(mutate, regm=None, law=None, base=None):
        """Problems of the mutated card. With `law`, stop as soon as one under it is found.
        `base` is a card written here and tied to no Kotlin; the default is CSD-070."""
        blocks = copy.deepcopy(base or clean)
        r = copy.deepcopy(reg)
        if regm:
            regm(r)
        problems = check_registry(r)
        try:
            mutate(blocks)
            m = Model("CSD-070" if base is None else "CSD-000", blocks, r)
            problems += m.problems + (check_kotlin(m) if base is None else [])
            if law and any(p.startswith(law) or (law == "Kotlin" and "Kotlin" in p) for p in problems):
                return problems
            ex = Explorer(m)
            ex.explore(until=law)
            problems += list(ex.violations)
            if not (law and ex.violations):
                problems += ex.unreachable()
        except CardError as e:
            problems.append(str(e))
        return problems

    def edits_keep_preview(b):
        f = inst(b, "dismiss_grounds")
        f["on_change"] = strip_drop(f["on_change"], "dry_run")

    def edits_keep_read(b):
        f = inst(b, "cohort_key")
        f["on_change"] = strip_drop(f["on_change"], "standing")

    def submit_without_preview(b):
        inst(b, "dismiss_submit")["enabled"] = "dismiss_grounds != blank"

    def two_states(b):
        inst(b, "standing")["states"]["empty"] = "answered and standing.arm = quiet"

    def error_as_idle(b):
        st = inst(b, "standing")["states"]
        st["error"], st["idle"] = st["idle"], st["error"]

    def number_never_sent(b):
        inst(b, "lift_price")["shown"] = "true"

    def stale_chip(b):
        inst(b, "arm")["present"] = "true"

    def write_without_sheet(b):
        inst(b, "object")["effect"] = [{"issue": "raise"}]

    def undeclared_name(b):
        inst(b, "back")["present"] = "window = wide and moon = full"

    def unreachable(b):
        inst(b, "escalation")["present"] = "standing = failed and standing.escalation"

    def duplicate_tag(b):
        b["acts"]["acts"].append({"id": "read", "effect": [{"leave": True}]})

    def silent_refusal(b):
        inst(b, "read").pop("reason")

    def bare_media(b):
        b["view"]["instances"].append({"id": "poster", "primitive": "Media", "per": "item"})

    def via_unknown(b):
        b["inputs"]["reads"]["standing"]["via"] = {"verb": "GET", "path": "/v1/zzz/not/a/route"}

    def via_malformed(b):
        b["inputs"]["writes"]["raise"]["via"] = {"verb": "POST"}

    def via_verb(b):
        b["inputs"]["writes"]["raise"]["via"] = {"verb": "FETCH", "path": "/v1/agent/interact"}

    def via_wrong_verb(b):
        b["inputs"]["reads"]["standing"]["via"] = {"verb": "GET", "path": "/v1/agent/interact"}

    def via_query(b):
        b["inputs"]["reads"]["standing"]["via"] = {"verb": "POST", "path": "/v1/agent/interact?x=1"}

    def via_slash(b):
        b["inputs"]["reads"]["standing"]["via"] = {"verb": "POST", "path": "/v1/agent/interact/"}

    def via_dollar(b):
        b["inputs"]["reads"]["standing"]["via"] = {"verb": "POST", "path": "/v1/agent/$id"}

    def via_known(b):
        b["inputs"]["writes"]["ballot"]["via"] = "local"
        b["inputs"]["reads"]["standing"]["via"] = {"verb": "POST", "path": "/v1/agent/interact"}
        b["inputs"]["writes"]["raise"]["via"] = {"verb": "post", "path": "/v1/agent/interact"}

    def phantom_old_tag(b):
        inst(b, "read")["was"] = "btn_commons_reed"

    def was_two_olds(b):
        inst(b, "arm")["was"] = ["txt_commons_standing", "txt_commons_quiet"]

    def was_blank_why(b):
        was_two_olds(b)
        inst(b, "arm")["was_why"] = "  "

    def was_with_why(b):
        was_two_olds(b)
        inst(b, "arm")["was_why"] = "the standing chip and the quiet note became one chip"

    def unsent_write_value(b):
        b["inputs"]["writes"]["dismiss"]["sends"].append("ballot_grounds")

    def two_owners(r):
        r["primitives"]["Chip"]["prefixes"].append("btn")

    def confirm_unsaid(b):
        b["inputs"]["writes"]["raise"].pop("confirm")

    def row_in_no_family(b):
        b["inputs"]["writes"]["raise"]["row"]["family"] = "objection:{mood}"

    def scope_is_no_circle(b):
        b["inputs"]["writes"]["raise"]["row"]["scope"] = "planet"

    def ballot_way_not_shown(b):
        inst(b, "ballot")["shows"].remove("ballot")

    def cosigners_not_shown(b):
        inst(b, "dismiss")["shows"].remove("cosigners")

    def grounds_hidden_at_confirm(b):
        # The field goes away once the dry run is held, and the sheet does not show the grounds either.
        f = inst(b, "dismiss_grounds")
        f["present"] = "lifting and has_objections and dry_run != taken"

    def write_on_a_keystroke(b):
        inst(b, "objection_grounds")["on_change"] = [{"issue": "raise"}]

    def exit_without_a_confirm(b):
        # A withdrawal: it narrows and has a way back, so the Action sends it in one
        # step (L6), and everything it sends is in a field that is on screen (L12).
        b["inputs"]["writes"]["withdraw"] = {
            "sends": ["cohort", "cohort_key", "action"],
            "row": {"family": "objection:{state}", "verb": "withdraw", "scope": "cohort"}, "confirm": False}
        b["acts"]["acts"].append({"id": "withdraw", "present": "has_objections", "effect": [
            {"issue": "withdraw", "on_ok": [{"ask": "standing"}]}]})

    def exit_behind_a_confirm(b):
        exit_without_a_confirm(b)
        inst(b, "withdraw")["effect"] = [{"open": "withdraw"}]
        b["view"]["instances"].append({"id": "withdraw", "primitive": "ConfirmSheet", "while": "has_objections",
                                       "confirm": [{"issue": "withdraw"}]})

    def exit_called_confirmed(b):
        # Structurally consistent (a sheet in front, `confirm: true`), and wrong: CC's table
        # gives a withdrawal of this family no confirm. Only the comparison with the table sees it.
        exit_behind_a_confirm(b)
        b["inputs"]["writes"]["withdraw"]["confirm"] = True

    def exit_sends_what_is_not_drawn(b):
        exit_without_a_confirm(b)
        b["inputs"]["writes"]["withdraw"]["sends"].append("ballot")

    # Registry draft 4, on a small card written here: a room's composer, an invitation's
    # decline, and an upload that runs past its press. It reads the circle it is opened in.
    mini = {
        "inputs": {
            "context": ["circle"],
            "local": {"body": {"type": "text"},
                      "said": {"type": "enum", "values": ["none", "refused", "failed"]}},
            "writes": {
                "post": {"sends": ["body"], "confirm": False, "entered_at": "circle",
                         "row": {"family": "chat:*", "verb": "attest", "scope": "circle"}},
                "decline": {"sends": [], "confirm": False, "stage": "decline",
                            "row": {"family": "membership:{stage}", "verb": "attest", "scope": "community"}},
                "upload": {"sends": [], "confirm": False, "entered_at": "circle", "in_flight": True,
                           "row": {"family": "file:{version}", "verb": "attest", "scope": "circle"},
                           "stop": {"by": "upload_stop", "leaves": "nothing"}},
            }},
        "view": {"flow": "selftest", "instances": [
            {"id": "body", "primitive": "Field", "var": "body"},
            {"id": "uploading", "primitive": "FieldRow", "of": "upload", "present": "upload = pending"},
            {"id": "sent_bytes", "primitive": "Metric", "of": "upload", "count": "sent", "shown": "upload = pending"},
            {"id": "said", "primitive": "FieldRow", "present": "said != none"},
        ]},
        "acts": {"acts": [
            {"id": "post", "effect": [{"issue": "post", "on_ok": [{"set": {"body": "blank"}}]}]},
            {"id": "decline", "effect": [{"issue": "decline"}]},
            {"id": "upload", "effect": [{"set": {"said": "none"}}, {
                "issue": "upload", "on_ok": [],
                "on_refused": [{"set": {"said": "refused"}}], "on_fail": [{"set": {"said": "failed"}}]}]},
            {"id": "upload_stop", "present": "upload = pending", "effect": [{"drop": ["upload"]}]},
            {"id": "upload_close", "present": "upload in [done, failed]",
             "effect": [{"drop": ["upload"]}, {"set": {"said": "none"}}]},
        ]}}

    def behind_a_sheet(b, write):
        inst(b, write)["effect"] = [{"open": f"{write}_sheet"}]
        b["view"]["instances"].append({"id": f"{write}_sheet", "primitive": "ConfirmSheet",
                                       "confirm": [{"issue": write}]})

    def forwarded_in_one_step(b):
        # Placed in a community room from a household's surface: another scope, so it widens.
        w = b["inputs"]["writes"]["post"]
        w["row"]["scope"], w["entered_at"] = "community", "family"

    def own_room_behind_a_confirm(b):
        b["inputs"]["writes"]["post"]["confirm"] = True
        behind_a_sheet(b, "post")

    def entered_elsewhere(b):
        # Says the household's surface, and the button is there in every circle.
        w = b["inputs"]["writes"]["post"]
        w["row"]["scope"], w["entered_at"] = "family", "family"

    def surface_is_no_circle(b):
        b["inputs"]["writes"]["post"]["entered_at"] = "planet"

    def decline_behind_a_confirm(b):
        b["inputs"]["writes"]["decline"]["confirm"] = True
        behind_a_sheet(b, "decline")

    def acceptance_in_one_step(b):
        b["inputs"]["writes"]["decline"]["stage"] = "acceptance"

    def stage_unknown(b):
        b["inputs"]["writes"]["decline"]["stage"] = "moon"

    def stage_on_a_family_without(b):
        b["inputs"]["writes"]["post"]["stage"] = "decline"

    def progress_after_end(b):
        inst(b, "uploading")["present"] = "upload != idle"

    def progress_unanswered(b):
        b["view"]["instances"].append({"id": "percent", "primitive": "Metric", "of": "upload", "shown": "upload = pending"})

    def count_of_what_is_stored(b):
        inst(b, "sent_bytes")["count"] = "stored"

    def sent_count_after_end(b):
        inst(b, "sent_bytes")["shown"] = "upload != idle"

    def edit_in_one_step(b):
        # A supersede widens `by_scope_change`; until a card can say the replaced row's scope, the boolean stands.
        b["inputs"]["writes"]["edit"] = {"sends": ["body"], "confirm": False, "entered_at": "circle",
                                         "row": {"family": "chat:*", "verb": "supersede", "scope": "circle"}}
        b["acts"]["acts"].append({"id": "edit", "effect": [{"issue": "edit"}]})

    def failed_as_refused(b):
        e = inst(b, "upload")["effect"][1]
        e["on_fail"] = copy.deepcopy(e["on_refused"])

    def stop_after_end(b):
        inst(b, "upload_stop")["present"] = "upload != idle"

    def stop_unnamed(b):
        b["inputs"]["writes"]["upload"]["stop"].pop("leaves")

    def stop_confirmed(b):
        inst(b, "upload_stop")["effect"] = [{"open": "stop_sheet"}]
        b["view"]["instances"].append({"id": "stop_sheet", "primitive": "ConfirmSheet", "while": "upload = pending",
                                       "confirm": [{"drop": ["upload"]}]})

    def second_stop(b):
        inst(b, "upload_close")["present"] = "upload != idle"

    def resend_at_answer(b):
        inst(b, "upload")["effect"][1]["on_ok"] = [{"issue": "post"}]

    def stop_of_an_instant_write(b):
        b["inputs"]["writes"]["post"]["stop"] = {"by": "upload_stop", "leaves": "nothing"}

    def no_write_outcomes(r):
        r.pop("write_outcomes")

    def no_l13(r):
        r["laws"].pop("L13")

    draft4 = [
        ("L6", "a row placed in another room than the surface it is entered on is sent in one step", forwarded_in_one_step, None),
        ("L6", "a message at the scope of its own surface is put behind a confirm", own_room_behind_a_confirm, None),
        ("L6", "a write says it is entered on one circle and can be sent while the card is opened in another", entered_elsewhere, None),
        ("L6", "a write is entered on a surface whose scope is no circle", surface_is_no_circle, None),
        ("L6", "a decline (membership attest, stage decline) is put behind a confirm", decline_behind_a_confirm, None),
        ("L6", "an acceptance (membership attest, stage acceptance) is sent in one step", acceptance_in_one_step, None),
        ("L6", "a write names a stage CC's table does not have", stage_unknown, None),
        ("L6", "a write names a stage on a family whose cells answer none", stage_on_a_family_without, None),
        ("L3", "progress is still drawn after the write in flight ended (progress_after_end)", progress_after_end, None),
        ("L4", "a number of progress the node did not answer (progress_unanswered)", progress_unanswered, None),
        ("L4", "a number in a write's progress that is not this device's count of what it sent", count_of_what_is_stored, None),
        ("L3", "this device's count of what it sent is still drawn after the write ended", sent_count_after_end, None),
        ("L6", "a replacement (supersede, by_scope_change) is sent in one step while the boolean stands", edit_in_one_step, None),
        ("L3", "a write in flight that got no answer is drawn as a refusal (failed_as_refused)", failed_as_refused, None),
        ("L13", "Stop is offered after the write ended (stop_after_end)", stop_after_end, None),
        ("L13", "a Stop that does not say what it leaves (stop_unnamed)", stop_unnamed, None),
        ("L13", "a confirm stands in front of Stop (stop_confirmed)", stop_confirmed, None),
        ("L13", "a second control ends the write while it runs", second_stop, None),
        ("L13", "a Stop on a write that is not in flight", stop_of_an_instant_write, None),
        ("L12", "a write is sent when another is answered, not at a press (resend_at_answer)", resend_at_answer, None),
        ("registry", "the registry has no `write_outcomes`", lambda b: None, no_write_outcomes),
        ("registry", "the registry has lost L13", lambda b: None, no_l13),
    ]

    planted = [
        ("L11", "editing the dismissal grounds keeps the dry run (what shipped before this card)", edits_keep_preview, None),
        ("L11", "editing the cohort key keeps the standing that was read for the old one", edits_keep_read, None),
        ("L7", "the dismissal can be submitted with no dry run", submit_without_preview, None),
        ("L7", "the dismissal sends a value its dry run did not cover", unsent_write_value, None),
        ("L2", "`empty` and `populated` both hold when `quiet` arrives without counts", two_states, None),
        ("L3", "`error` is drawn before anything was asked", error_as_idle, None),
        ("L3", "the standing chip stays drawn while the read is loading or failed", stale_chip, None),
        ("L4", "the lift price shows a number the node did not send", number_never_sent, None),
        ("L5", "a button that can be disabled says nothing about why", silent_refusal, None),
        ("L6", "the raise button sends a write that must be confirmed without a ConfirmSheet", write_without_sheet, None),
        ("L6", "an exit is put behind a confirm", exit_behind_a_confirm, None),
        ("L6", "a write that does not say whether it is confirmed", confirm_unsaid, None),
        ("L6", "a write's `confirm:` disagrees with CC's transition table", exit_called_confirmed, None),
        ("L6", "a write whose row is in no family of the pinned registry", row_in_no_family, None),
        ("L6", "a write whose row is at a scope that is no circle", scope_is_no_circle, None),
        ("L12", "the ballot confirm no longer says which way the ballot goes", ballot_way_not_shown, None),
        ("L12", "the dismissal confirm no longer says how many co-signed", cosigners_not_shown, None),
        ("L12", "the dismissal grounds are off screen when the dismissal is confirmed", grounds_hidden_at_confirm, None),
        ("L12", "a write is sent on a keystroke", write_on_a_keystroke, None),
        ("L12", "an exit sends a value nothing draws", exit_sends_what_is_not_drawn, None),
        ("L8", "a guard reads something the card does not declare", undeclared_name, None),
        ("L9", "an instance that can never be present", unreachable, None),
        ("L10", "a Media instance with no alt text or AI disclosure", bare_media, None),
        ("L1", "two instances derive one tag", duplicate_tag, None),
        ("L1", "a prefix with two owners", lambda b: None, two_owners),
        ("Kotlin", "the model names an old tag the Kotlin does not have", phantom_old_tag, None),
        ("L1", "one instance's `was:` clears two old tags and says nothing about why", was_two_olds, None),
        ("L1", "a `was_why:` that is blank", was_blank_why, None),
        ("L1", "a read whose `via` is a route the client does not call", via_unknown, None),
        ("L1", "a write whose `via` has no path", via_malformed, None),
        ("L1", "a `via` with a real path and the wrong verb", via_wrong_verb, None),
        ("L1", "a `via` path with a query string", via_query, None),
        ("L1", "a `via` path with a trailing slash", via_slash, None),
        ("L1", "a `via` path with a `$name` slot", via_dollar, None),
        ("L1", "a write whose `via` verb is not an HTTP verb", via_verb, None),
    ]
    bad = 0
    base = run(lambda b: None)
    if base:
        print("self-test: the unplanted card is not clean, so nothing below can be believed:")
        for p in base:
            print("   ", p)
        return 1
    for law, what, mutate, regm in planted:
        got = [p for p in run(mutate, regm, law) if p.startswith(law) or (law == "Kotlin" and "Kotlin" in p)]
        mark = "red" if got else "STAYED GREEN"
        bad += 0 if got else 1
        print(f"[{mark}] {law}: {what}")
        if got:
            print(f"        {got[0].splitlines()[0]}")
    # The other half of L6: an exit must NOT be made to pass through a confirm.
    got_exit = run(exit_without_a_confirm)
    bad += 1 if got_exit else 0
    print(f"[{'REFUSED' if got_exit else 'accepted'}] L6: a write that takes one step is sent by an Action with no confirm")
    for line in got_exit:
        print(f"        {line.splitlines()[0]}")
    got_via = run(via_known)
    if not got_via:
        vb = copy.deepcopy(clean)
        via_known(vb)
        jv = json.loads(join_export(Model("CSD-070", vb, reg), 0))
        if jv["reads"]["standing"].get("via") != {"verb": "POST", "path": "/v1/agent/interact"} \
                or jv["writes"]["raise"].get("via", {}).get("verb") != "POST":
            got_via = ["L1: the join export lost a declared `via`"]
    if not got_via:
        # a read declared `via: none` (with its gap) must export, carrying no route, not crash the join export
        vn = copy.deepcopy(clean)
        via_known(vn)
        vn["inputs"]["reads"]["standing"]["via"] = "none"
        try:
            jn0 = json.loads(join_export(Model("CSD-070", vn, reg), 0))
            if "via" in jn0["reads"]["standing"]:
                got_via = ["L1: the join export carried a route for a read that says `via: none`"]
        except Exception as e:  # noqa: BLE001
            got_via = [f"L1: the join export crashed on a read that says `via: none` ({type(e).__name__})"]
    bad += 1 if got_via else 0
    print(f"[{'REFUSED' if got_via else 'accepted'}] L1: a read and a write whose `via` is a route the client calls")
    for line in got_via:
        print(f"        {line.splitlines()[0]}")
    wb = copy.deepcopy(clean)
    was_with_why(wb)
    got_why = [p for p in Model("CSD-070", wb, reg).problems if "old tags for one derived tag" in p]
    bad += 1 if got_why else 0
    print(f"[{'REFUSED' if got_why else 'accepted'}] L1: two old tags for one derived tag, with a `was_why:` that says why")
    for line in got_why:
        print(f"        {line.splitlines()[0]}")
    accepted = 4
    # Registry draft 4. The small card must be clean as written: a message at the scope of its
    # surface, a decline at stage decline and a write in flight with its Stop each take one step.
    # `confirm: step` and `confirm: held` (CC 4.5.13): the mint is signed by the Action that IS the YOU step, the announce
    # is asked on JOIN, held, and signed at the claim. Written here, tied to no Kotlin.
    held_card = {
        "inputs": {
            "local": {"step": {"type": "enum", "values": ["you", "join", "complete"]},
                      "claim_result": {"type": "enum", "values": ["none", "done", "failed"]},
                      "announce": {"type": "enum", "values": ["unanswered", "on", "off"]}},
            "writes": {
                "mint": {"sends": [], "confirm": "step", "row": {"family": "accord:*", "verb": "attest", "scope": "community"},
                         "confirmed_at": {"instance": "next_you", "cost": "facts", "ruling": "CC 4.5.13: the YOU step is the confirm"}},
                "announce_w": {"sends": [], "confirm": "held", "row": {"family": "accord:*", "verb": "attest", "scope": "community"},
                               "confirmed_at": {"instance": "announce_choice", "local": "announce", "cost": "announce_cost",
                                                "after": {"local": "claim_result", "value": "done"},
                                                "ruling": "CC 4.5.13 held-answer rule"}},
            }},
        "view": {"flow": "selftest", "instances": [
            {"id": "facts", "primitive": "FieldRow", "present": "step = you"},
            {"id": "announce_choice", "primitive": "Choice", "var": "announce", "present": "step = join"},
            {"id": "announce_cost", "primitive": "FieldRow", "present": "step = join"},
        ]},
        "acts": {"acts": [
            {"id": "next_you", "present": "step = you", "effect": [{"issue": "mint", "on_ok": [{"set": {"step": "join"}}]}, {"set": {"step": "join"}}]},
            {"id": "claim", "present": "step = join and announce != unanswered",
             "effect": [{"set": {"claim_result": "done", "step": "complete"}}]},
            {"id": "claim_fails", "present": "step = join and announce != unanswered",
             "effect": [{"set": {"claim_result": "failed", "step": "complete"}}]},
            {"id": "sign_announce", "present": "step = complete and claim_result = done",
             "effect": [{"issue": "announce_w", "on_ok": []}]},
        ]}}

    def hmut(f):
        def go(b):
            f(b)
        return go

    def _w(b, n):
        return b["inputs"]["writes"][n]

    held_plants = [
        ("L6", "a step write whose named step does not exist", lambda b: _w(b, "mint")["confirmed_at"].update({"instance": "no_such"}) or None),
        ("L6", "a step write whose cost is not drawn where it is signed",
         lambda b: b["view"]["instances"][0].update({"present": "step = join"})),
        ("L6", "a step write signed by an Action that is not the named step",
         lambda b: b["acts"]["acts"].append({"id": "other", "present": "step = you", "effect": [{"issue": "mint"}]})),
        ("L6", "a held write sent before the claim's outcome stands",
         lambda b: b["acts"]["acts"][3].update({"present": "step = complete"})),
        ("L6", "a held write sent while its question is unanswered",
         lambda b: (b["acts"]["acts"][1].update({"present": "step = join"}),
                    b["acts"]["acts"].append({"id": "early", "present": "claim_result = done", "effect": [{"issue": "announce_w"}]}))),
        ("L6", "a held question drawn without its cost", lambda b: b["view"]["instances"][2].update({"present": "step = you"})),
        ("L6", "a preselected answer with no ruling citation", lambda b: b["inputs"]["local"]["announce"].update({"init": "on"})),
        ("L6", "a confirm that is neither a bool nor step/held", lambda b: _w(b, "mint").update({"confirm": "later"})),
        ("L6", "`confirmed_at` without a ruling citation", lambda b: _w(b, "mint")["confirmed_at"].pop("ruling")),
        ("L6", "a ConfirmSheet in front of a step-confirmed write",
         lambda b: (inst(b, "next_you").update({"effect": [{"open": "mint_sheet"}]}),
                    b["view"]["instances"].append({"id": "mint_sheet", "primitive": "ConfirmSheet", "confirm": [{"issue": "mint"}]}))),
        ("L6", "`confirm: false` where CC's table says confirm", lambda b: _w(b, "mint").update({"confirm": False, "confirmed_at": None}) or _w(b, "mint").pop("confirmed_at")),
    ]
    got_held = run(lambda b: None, base=held_card)
    bad += 1 if got_held else 0
    print(f"[{'REFUSED' if got_held else 'accepted'}] L6: a mint signed by its own step and an announce held from JOIN, each in one step")
    for line in got_held:
        print(f"        {line.splitlines()[0]}")
    for law, what, mutate in held_plants:
        got = [] if got_held else [p for p in run(mutate, None, law, base=held_card) if p.startswith(law)]
        bad += 0 if got else 1
        print(f"[{'red' if got else 'STAYED GREEN'}] {law}: {what}")
        if got:
            print(f"        {got[0].splitlines()[0]}")
    # a preselected answer WITH a ruling and its off text is allowed
    def preselected_ok(b):
        b["inputs"]["local"]["announce"]["init"] = "on"
        b["inputs"]["writes"]["announce_w"]["confirmed_at"]["preselected"] = {"ruling": "Eric 2026-12-05", "off_text": "announce_cost"}
    got = [p for p in run(preselected_ok, None, None, base=held_card) if p.startswith("L6")]
    bad += 1 if got else 0
    print(f"[{'REFUSED' if got else 'accepted'}] L6: a preselected held answer with a ruling and its off text is allowed")
    got_mini = run(lambda b: None, base=mini)
    bad += 1 if got_mini else 0
    print(f"[{'REFUSED' if got_mini else 'accepted'}] L6, L13: a message in its own room, a decline, and a write "
          "in flight with its Stop, each in one step")
    for line in got_mini:
        print(f"        {line.splitlines()[0]}")
    for law, what, mutate, regm in draft4:
        got = [] if got_mini else [p for p in run(mutate, regm, law, base=mini) if p.startswith(law)]
        bad += 0 if got else 1
        print(f"[{'red' if got else 'STAYED GREEN'}] {law}: {what}")
        if got:
            print(f"        {got[0].splitlines()[0]}")
    # Registry draft 6 (CIRISConstitution#278, ruled 2026-12-13): where a write is entered. A list of items of
    # several circles, opened in no one circle: it reads no `circle`, a write entered on it says `entered_at: self`,
    # and a write drawn on a row whose ScopePill draws its item's scope is `entered_at: item`. Written here, tied to
    # no Kotlin. `formal/screen` property 9 names six breaks (CC csd/CSD.md 6.2); five are planted below.
    # `opened_as_entry` is not: whether a write is a share or a forward is the card's claim (CSD.md §11, item 8).
    listing = {
        "inputs": {
            "local": {"body": {"type": "text"},
                      "dest": {"type": "enum", "values": ["self", "community"]}},
            "writes": {
                "note": {"sends": ["body"], "confirm": False, "entered_at": "self",
                         "row": {"family": "chat:*", "verb": "attest", "scope": "self"}},
                "share": {"sends": ["body"], "confirm": True, "entered_at": "self",
                          "row": {"family": "chat:*", "verb": "attest", "scope": "community"}},
                "react": {"sends": [], "confirm": False, "entered_at": "item",
                          "row": {"family": "chat:*", "verb": "attest", "scope": "item"}},
            }},
        "view": {"flow": "selftest", "instances": [
            {"id": "body", "primitive": "Field", "var": "body"},
            {"id": "item", "primitive": "ItemRow", "per": "item"},
            {"id": "item_scope", "primitive": "ScopePill", "per": "item"},
            {"id": "share_sheet", "primitive": "ConfirmSheet", "confirm": [{"issue": "share"}]},
        ]},
        "acts": {"acts": [
            {"id": "note", "effect": [{"issue": "note", "on_ok": [{"set": {"body": "blank"}}]}]},
            {"id": "share", "effect": [{"open": "share_sheet"}]},
            {"id": "react", "per": "item", "effect": [{"issue": "react"}]},
        ]}}

    def picker(b, var="dest"):
        b["view"]["instances"].append({"id": f"pick_{var}", "primitive": "Choice", "var": var})

    def row_without_pill(b):
        b["view"]["instances"] = [i for i in b["view"]["instances"] if i["primitive"] != "ScopePill"]

    def row_act_without_per(b):
        inst(b, "react").pop("per")

    def pill_not_where_the_act_is(b):
        inst(b, "item_scope")["present"] = "body = blank"

    def row_write_carries_typed(b):
        b["inputs"]["writes"]["react"]["sends"] = ["body"]

    def row_write_placed_by_a_pick(b):
        picker(b)
        b["inputs"]["writes"]["react"].update({"sends": ["dest"]})
        b["inputs"]["writes"]["react"]["row"]["scope"] = "dest"

    def pick_is_the_entry(b):
        picker(b)
        w = b["inputs"]["writes"]["share"]
        w["entered_at"], w["sends"] = "dest", ["body", "dest"]

    def same_circle_another_group(b):
        # Picked into the community it is entered on, read by its circle alone: one step, so another group of
        # that community would take one step too.
        picker(b)
        b["inputs"]["writes"]["place"] = {"sends": ["dest"], "confirm": False, "entered_at": "community",
                                          "row": {"family": "chat:*", "verb": "attest", "scope": "dest"}}
        b["acts"]["acts"].append({"id": "place", "effect": [{"issue": "place"}]})

    def note_to_self_confirmed(b):
        b["inputs"]["writes"]["note"]["confirm"] = True
        inst(b, "note")["effect"] = [{"open": "note_sheet"}]
        b["view"]["instances"].append({"id": "note_sheet", "primitive": "ConfirmSheet",
                                       "confirm": [{"issue": "note", "on_ok": [{"set": {"body": "blank"}}]}]})

    def item_read_as_a_circle(b):
        b["inputs"]["writes"]["react"]["row"]["scope"] = "community"

    def item_row_off_a_row(b):
        b["inputs"]["writes"]["react"]["entered_at"] = "self"

    draft6 = [
        ("L6", "an act on a row whose ScopePill is not declared is read as entered at the row's scope (row_entry_undrawn)", row_without_pill),
        ("L6", "an act that declares no `per:` is read as entered at a row's scope (row_entry_undrawn)", row_act_without_per),
        ("L6", "an act on a row can be pressed while the row's ScopePill is not drawn (row_entry_undrawn)", pill_not_where_the_act_is),
        ("L6", "a write that sends a value typed off its row is read as entered at the row's scope (carried_as_row_entry)", row_write_carries_typed),
        ("L6", "a write a pick places is read as entered at the row's scope (carried_as_row_entry)", row_write_placed_by_a_pick),
        ("L6", "a write is read as entered at the scope a pick chose (pick_as_entry)", pick_is_the_entry),
        ("L6", "a pick of the surface's own circle is read by its circle alone, so another group of it takes one step (group_ignored)", same_circle_another_group),
        ("L6", "a note to self from a list opened in no one circle is put behind a confirm (list_as_undeclared)", note_to_self_confirmed),
        ("L6", "a row placed in a community from a row is sent in one step: `item` equals `item` alone", item_read_as_a_circle),
        ("L6", "a row placed at `item` by a write not entered at `item`", item_row_off_a_row),
    ]
    got_list = run(lambda b: None, base=listing)
    bad += 2 if got_list else 0
    accepted += 2
    print(f"[{'REFUSED' if got_list else 'accepted'}] L6: on a list opened in no one circle, a note to self and an act "
          "on a row whose ScopePill draws its scope, each in one step, and a share into a room behind its sheet")
    for line in got_list:
        print(f"        {line.splitlines()[0]}")
    for law, what, mutate in draft6:
        got = [] if got_list else [p for p in run(mutate, None, law, base=listing) if p.startswith(law)]
        bad += 0 if got else 1
        print(f"[{'red' if got else 'STAYED GREEN'}] {law}: {what}")
        if got:
            print(f"        {got[0].splitlines()[0]}")
    # Registry draft 8: a read asked again, refusals drawn apart, a declared order, the seven scopes, an addressed row.
    d8_extra, d8_refused, d8_accepted = draft8_self_test(run, reg, inst, tlc)
    bad += d8_refused
    accepted += d8_accepted
    # The three checks that compare against something on disk, each run on a tampered copy.
    probs, m, ex, n = check_card(path, reg)
    extra = list(d8_extra)
    # Constant tags: the same laws as a written literal, shown red on a planted defect each.
    derived = [t for t in m.all_tags() if TAGCHARS.match(t)]
    olds = [o for o, _ in m.was_map() if TAGCHARS.match(o)]

    def kt_problems(tags, extra_src="", drop=()):
        body, uses = [], []
        for i, t in enumerate(sorted(set(tags) - set(drop))):
            if "$" in t:
                arg = t[t.index("$"):].lstrip("${").rstrip("}").split("_")[0].split(".")[0].split("}")[0] or "id"
                body.append(f'    fun f{i}({arg}: String) = "{t}"')
                uses.append(f'Modifier.testable(T.f{i}("x"))')
            else:
                body.append(f'    const val C{i} = "{t}"')
                uses.append(f'Modifier.testable(T.C{i})')
        src = "object T {\n" + "\n".join(body) + "\n}\nfun draw() {\n" + "\n".join("    " + u for u in uses) + "\n}\n" + extra_src
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / "Fixture.kt"
            f.write_text(src, encoding="utf-8")
            m2 = copy.copy(m)
            m2.kotlin = [str(f)]
            return [f"Kotlin {x}" for x in check_kotlin(m2)]

    clean_kt = kt_problems(derived + olds)
    if clean_kt:
        print("self-test: the constant-tag fixture is not clean, so the constant cases below cannot be believed:")
        for p in clean_kt:
            print("   ", p)
        bad += 1
    else:
        extra.append(("Kotlin", "a constant tag of this surface the model does not account for",
                      kt_problems(derived + olds, 'object U { const val X = "btn_%s_zzz" }\nfun more() { Modifier.testable(U.X) }\n' % m.surface)))
        if olds:
            extra.append(("Kotlin", "the model names an old tag whose constant no longer exists",
                          kt_problems(derived + olds, drop=[olds[0]])))
        extra.append(("Kotlin", "a reference to a constant that no object defines",
                      kt_problems(derived + olds, "fun more() { Modifier.testable(T.GONE) }\n")))
        sf = m.surface

        def case(what, src, needle, absent=None):
            got = [x for x in kt_problems(derived + olds, src.replace("SURF", sf)) if needle.replace("SURF", sf) in x]
            if absent and any(absent.replace("SURF", sf) in x for x in kt_problems(derived + olds, src.replace("SURF", sf))):
                got = []
            extra.append(("Kotlin", what, got))

        case("a one-line builder that interpolates a call it cannot read",
             'object V { fun g(id: String) = "x_${other(id, 2)}" }\nfun more() { Modifier.testable(V.g("a")) }\n',
             "one-line builder")
        case("a nested object's constant (`Outer.Inner.D`)",
             'object Outer { object Inner { const val D = "btn_SURF_nested" } }\nfun more() { Modifier.testable(Outer.Inner.D) }\n',
             "`btn_SURF_nested`")
        case("a companion object's constant",
             'class Scr { companion object { const val C = "btn_SURF_comp" } }\nfun more() { Modifier.testable(Scr.C) }\n',
             "`btn_SURF_comp`")
        case("a private builder called bare",
             'object P { private fun pr(id: String) = "row_SURF_priv_$id" }\nfun more() { Modifier.testable(pr("a")) }\n',
             "`row_SURF_priv_$id`")
        case("a constant named in a `loadingTag =` argument",
             'object QTags { const val L = "btn_SURF_loading" }\nfun more() { StateBlock(loadingTag = QTags.L) }\n',
             "`btn_SURF_loading`")
        case("a builder that interpolates `${slug(id)}`",
             'object B { fun r(id: String) = "row_SURF_${slug(id)}" }\nfun more() { Modifier.testable(B.r("a")) }\n',
             "`row_SURF_$id`")
        case("a builder `${slug(id)}_$key` is two slots, `id` and `key`, not `id_`",
             'object W { fun mm(id: String, key: String) = "row_SURF_m_${slug(id)}_$key" }\nfun more() { Modifier.testable(W.mm("a", "b")) }\n',
             "`row_SURF_m_${id}_$key`", absent="not a one-line builder")
        case("a literal that interpolates `${id.take(16)}`",
             'fun more(id: String) { Modifier.testable("row_SURF_lit_${id.take(16)}") }\n',
             "`row_SURF_lit_$id`")
        case("a constant that is `\"a\" + \"b\"`",
             'object K { const val CC = "btn_SURF_" + "cat" }\nfun more() { Modifier.testable(K.CC) }\n',
             "not one plain string")
        case("a constant that interpolates another constant",
             'object K2 { const val A = "btn_SURF_a"\n const val B = "${A}_suffix" }\nfun more() { Modifier.testable(K2.B) }\n',
             "`btn_SURF_a_suffix`")
        case("two objects of one name that disagree",
             'object Dup { const val X = "btn_SURF_dup_a" }\nobject Dup { const val X = "btn_SURF_dup_b" }\nfun more() { Modifier.testable(Dup.X) }\n',
             "declared twice with different values")
        case("this file's own object over a same-named object elsewhere in the tree",
             'object AddDeviceTags { const val PATH_NEW = "btn_SURF_own" }\nfun more() { Modifier.testable(AddDeviceTags.PATH_NEW) }\n',
             "`btn_SURF_own`")
        case("a tag position read through `testableWithHandler`",
             'fun more() { Modifier.testableWithHandler("btn_SURF_handler") { } }\n',
             "`btn_SURF_handler`")
        case("a tag position read through `testableResting`",
             'fun more() { Modifier.testableResting("chip_SURF_shown", "ok") }\n',
             "`chip_SURF_shown`")
        case("a top-level `const val` in a tag position",
             'const val TOPT = "btn_SURF_top"\nfun more() { Modifier.testable(TOPT) }\n',
             "`btn_SURF_top`")
        case("a tagPrefix handed to a callee the gate does not know",
             'fun more() { Mystery(tagPrefix = "x_SURF") }\n', "whose tags this gate does not know")
        case("a tagPrefix to ReadFailureBlock draws `_error`, and no ConfirmSheet tags",
             'fun more() { ReadFailureBlock(f, tagPrefix = "x_SURF") }\n', "`x_SURF_error`", absent="`sheet_x_SURF`")
        case("a tagPrefix to ConfirmSheet draws the sheet",
             'fun more() { ConfirmSheet(tagPrefix = "x_SURF") }\n', "`sheet_x_SURF`")
        case("a tagPrefix given as a constant",
             'object PF { const val P = "y_SURF" }\nfun more() { ConfirmSheet(tagPrefix = PF.P) }\n', "`sheet_y_SURF`")
        note = 'fun Note(id: String, tag: String) { Box(Modifier.testable(tag)) }\n'
        case("a literal passed by position to a helper whose parameter becomes a tag",
             note + 'fun more() { Note("a", "btn_SURF_note") }\n', "`btn_SURF_note`")
        case("a literal passed by a name other than `tag` to a helper",
             'fun Note2(label: String, testId: String) { Box(Modifier.testable(testId)) }\n'
             'fun more() { Note2("l", testId = "btn_SURF_named") }\n', "`btn_SURF_named`")
        case("a literal passed through a wrapper of a helper",
             note + 'fun Outer(x: String, t2: String) { Note(x, t2) }\nfun more() { Outer("a", "btn_SURF_fwd") }\n',
             "`btn_SURF_fwd`")
        case("a constant passed by position to a helper",
             note + 'object QQ { const val C = "btn_SURF_hc" }\nfun more() { Note("a", QQ.C) }\n', "`btn_SURF_hc`")
        case("both branches of an `if` passed to a helper",
             note + 'fun more(b: Boolean) { Note("a", if (b) "btn_SURF_yes" else "btn_SURF_no") }\n', "`btn_SURF_no`")
        case("a tag mentioned in a comment inside a helper call is not a tag",
             note + 'fun more() { Note("a", "btn_SURF_real" /* , "btn_SURF_ghost" */) }\n', "`btn_SURF_real`",
             absent="`btn_SURF_ghost`")
        pill = ('fun Pill(text: String) { Text(text) }\n'
                'fun Pill(tag: String, n: Int) { Box(Modifier.testable(tag)) }\n')
        case("an overload that is no tag helper is not read as one (display text is not a tag)",
             pill + 'fun more() { Pill("btn_SURF_hello"); Pill("btn_SURF_pilled", 1) }\n', "`btn_SURF_pilled`",
             absent="`btn_SURF_hello`")
        case("overloads that disagree about which parameter is the tag read nothing by position",
             'fun Ov(text: String, n: Int) { Text(text) }\nfun Ov(tag: String, k: Int) { Box(Modifier.testable(tag)) }\n'
             'fun more() { Ov("btn_SURF_amb", 1); Modifier.testable("btn_SURF_kept") }\n', "`btn_SURF_kept`",
             absent="`btn_SURF_amb`")
        case("a `tag =` argument of a call that is no tag helper (a log tag) is not a tag parameter",
             'fun log(level: Int, tag: String, msg: String) { Entry(level, tag = tag, msg) }\n' + note +
             'fun more() { log(1, "btn_SURF_net", "m"); Note("a", "btn_SURF_ok2") }\n', "`btn_SURF_ok2`",
             absent="`btn_SURF_net`")
        case("a positional argument after a named one is bound by its ordinal",
             'fun Mixed(tag: String, label: String) { Box(Modifier.testable(tag)) }\n'
             'fun more() { Mixed(tag = "btn_SURF_mixa", "btn_SURF_mixedlabel") }\n', "`btn_SURF_mixa`",
             absent="`btn_SURF_mixedlabel`")
        case("an extension helper called on its receiver",
             'fun Modifier.myTag(tag: String) = this.testable(tag)\nfun more() { Modifier.myTag("btn_SURF_ext") }\n',
             "`btn_SURF_ext`")
        case("a method of some value that shares a helper's name is not that helper",
             'fun add(tag: String, n: Int) { Box(Modifier.testable(tag)) }\n'
             'fun more() { add("btn_SURF_bare", 1); cal.add("btn_SURF_cal", 1) }\n', "`btn_SURF_bare`",
             absent="`btn_SURF_cal`")
        case("a literal passed for a parameter that a tag template names fills the template",
             'fun Conf(op: String) { Sheet(Modifier.testable("btn_SURF_${op}_x")) }\nfun more() { Conf("edit") }\n',
             "`btn_SURF_edit_x`")
        case("the String default of a tag parameter is a tag of the file that declares it",
             'fun Def(title: String, tag: String = "btn_SURF_default") { Box(Modifier.testable(tag)) }\n',
             "`btn_SURF_default`")
        case("an `if` of two parameters inside a helper body",
             'fun IfF(a: String, b: String, c: Boolean) { Box(Modifier.testable(if (c) a else b)) }\n'
             'fun more() { IfF("btn_SURF_ia", "btn_SURF_ib", true) }\n', "`btn_SURF_ib`")
        case("an `if` directly in a testable call",
             'fun more(c: Boolean) { Modifier.testable(if (c) "btn_SURF_da" else "btn_SURF_db") }\n', "`btn_SURF_db`")
        case("a template over the enclosing helper's own tag parameter is its template, not a tag",
             note + 'fun Row(tag: String) { Note("a", "btn_SURF_${tag}_standing"); Note("a", "btn_SURF_rowok") }\n'
             'fun more() { Row("btn_SURF_rowcall") }\n',
             "`btn_SURF_rowok`", absent="`btn_SURF_${tag}_standing`")
        with tempfile.TemporaryDirectory() as tmp3:
            f3 = Path(tmp3) / "U.kt"
            f3.write_text('fun x() { Modifier.testable("btn_zzother_x") }\n', encoding="utf-8")
            m3 = copy.copy(m)
            m3.kotlin = [str(f3)]
            extra.append(("L1 ratchet", "a tag in a file a card names that no card accounts for",
                          ratchet({}, {}, {"unclaimed_tags": {}}, None, None,
                                  {str(f3): unclaimed_by_file([m3]).get(str(f3), [])})))
            extra.append(("L1 ratchet", "an unclaimed tag swapped for another in the same file (the count is the same)",
                          ratchet({}, {}, {"unclaimed_tags": {"a.kt": ["btn_zzother_x", "btn_zzkept_1"]}}, None, None,
                                  {"a.kt": ["btn_zzkept_1", "btn_zznew_q"]})))
        extra.append(("L1 ratchet", "a baseline that records no `unclaimed_tags` at all",
                      ratchet({}, {}, {}, None, None, {"a.kt": []})))
        extra.append(("L1 ratchet", "a baseline that records no `inputs_without_via` at all",
                      ratchet({}, {}, {}, None, {m.card: []})))
        extra.append(("L1 ratchet", "a baseline that records `unclaimed_tags` as counts, which a swap would pass",
                      ratchet({}, {}, {"unclaimed_tags": {"a.kt": 1}}, None, None, {"a.kt": ["btn_zz_a"]})))
        extra.append(("L1 ratchet", "a `via`-less input swapped for another on the same card (the count is the same)",
                      ratchet({}, {}, {"inputs_without_via": {m.card: ["read a"]}}, None, {m.card: ["read b"]})))
        extra.append(("L1 ratchet", "a card absent from the recorded `inputs_without_via` carries one",
                      ratchet({}, {}, {"inputs_without_via": {}}, None, {"CSD-999": ["read a"]})))
        extra.append(("PREFIX_CALLEES", "a row that no longer matches the Kotlin of its callee",
                      [f"PREFIX_CALLEES {x}" for x in check_prefix_callees(
                          {**PREFIX_CALLEES, "ReadFailureBlock": PREFIX_CALLEES["ReadFailureBlock"] + ["{p}_zzz"]})]))
        with tempfile.TemporaryDirectory() as tmp2:
            root = Path(tmp2)
            (root / "A.kt").write_text('object Z { const val A = "zzzprefix_x" }\nfun f() { Modifier.testable(Z.A) }\n'
                                       'fun g(a: String) { Modifier.testable(a + "_roster") }\n')
            held0 = {"unowned_prefixes": {}, "undrawn_reasons": {}, "unreadable_tags": {}}
            extra.append(("L1 ratchet", "an unowned prefix that is introduced as a `const val` at a tag position",
                          ratchet(scan_prefixes(reg, [root]), {}, held0)))
            extra.append(("L1 ratchet", "an expression in a tag position the gate cannot read",
                          ratchet({}, {}, held0, scan_unreadable([root]))))
            (root / "B.kt").write_text('fun Note(id: String, tag: String) { Box(Modifier.testable(tag)) }\n'
                                       'fun more(x: String) { Note("a", x.trim() + "_y") }\n')
            (root / "C.kt").write_text('fun Note(id: String, tag: String) { Box(Modifier.testable(tag)) }\n'
                                       'fun more(c: Int) { Note("a", when (c) { 1 -> "x_a" else -> "x_b" }) }\n'
                                       'fun another() { Note("a", "Some display text") }\n')
            extra.append(("L1 ratchet", "a `when`, and display text, passed to a helper's tag parameter",
                          ratchet({}, {}, held0, {k: v for k, v in scan_unreadable([root]).items() if k.endswith("C.kt")})))
            (root / "D.kt").write_text('object SwTags { const val X = "zzsweep_x" }\nfun f() { Box(loadingTag = SwTags.X) }\n', encoding="utf-8")
            extra.append(("L1 ratchet", "an unowned prefix reached only by a `loadingTag = Obj.X` argument",
                          ratchet(scan_prefixes(reg, [root]), {}, {"unowned_prefixes": {"zzzprefix": 1}})))
            extra.append(("L1 ratchet", "an expression the gate cannot read, passed to a helper's tag parameter",
                          ratchet({}, {}, held0, {k: v for k, v in scan_unreadable([root]).items() if k.endswith("B.kt")})))
    # Round 5: what a helper fills, what is counted, what the sweep reads. Each is a planted source file; the case
    # is red when the scan answers as the rule says.
    def reads(src: str, name: str = "F.kt") -> "Scan":
        with tempfile.TemporaryDirectory() as td:
            f = Path(td) / name
            f.write_text(src, encoding="utf-8")
            return kotlin_tag_refs(f)

    def says(what: str, ok: bool, law: str = "Kotlin") -> None:
        extra.append((law, what, [f"{law}: the scan answers as the rule says"] if ok else []))

    lo = reads('fun Lower(sym: String) { Box(Modifier.testable("row_lw_${sym.lowercase()}")) }\nfun m() { Lower("ABC") }\n')
    says("a `${p.lowercase()}` slot is filled with the lowercase value, not the raw one",
         "row_lw_abc" in lo.tags and "row_lw_ABC" not in lo.tags)
    ho = reads('fun Why(tagPrefix: String) { Text("", Modifier.testable("${tagPrefix}__reason")) }\n'
               'fun Again(tagPrefix: String) { Why(tagPrefix)\n Box(Modifier.testable(tagPrefix)) }\nfun m() { Again("btn_ho") }\n')
    says("a prefix that one shared part hands on to another gives the tags of both (`btn_ho`, `btn_ho__reason`)",
         {"btn_ho", "btn_ho__reason"} <= ho.tags)
    hb = reads('fun Why(tagPrefix: String) { Text("", Modifier.testable("${tagPrefix}__reason")) }\n'
               'fun Step(tag: String) { Why(tagPrefix = "${tag}_minus") }\nfun m() { Step("viz_hb") }\n')
    says("a prefix built from the part's own parameter is followed to the call (`viz_hb_minus__reason`)",
         "viz_hb_minus__reason" in hb.tags and not any("$" in x for x in hb.tags))
    tf = reads('fun Take(sym: String) { Box(Modifier.testable("row_tk_${sym.take(2)}")) }\nfun m() { Take("ABCD") }\n')
    says("any other transformed slot (`${p.take(2)}`) is not filled, the template is kept",
         "row_tk_ABCD" not in tf.tags and "row_tk_AB" not in tf.tags and "row_tk_$sym" in tf.tags)
    wh = reads('fun CW(tagPrefix: String) { Box(Modifier.testable("${tagPrefix}_note")) }\n'
               'fun m(which: String) { CW(tagPrefix = "community_$which") }\n')
    says("a value that carries `$which` fills a template as `community_${which}_note`, not `$which_note`",
         "community_${which}_note" in wh.tags and not any("which_note" in t and "{" not in t for t in wh.tags))
    ov = reads('fun Overloaded(tag: String) { Box(Modifier.testable(tag)) }\n'
               'fun Overloaded(text: String, n: Int) { Text(text) }\nfun m() { Overloaded("ovl_tag") }\n')
    says("an overload whose required parameter the call does not give is not the one called (`Overloaded(\"x\")`)",
         "ovl_tag" in ov.tags)
    wr = reads('fun Wrap(tag: String, content: @Composable () -> Unit) { Box(Modifier.testable(tag)) }\n'
               'fun m() { Wrap("w_tag") { } }\n')
    bb = reads('object BB { fun why(id: String): String { return "custody_why_$id" } }\n'
               'fun m() { Modifier.testable(BB.why("r")) }\n')
    says("a builder whose block body is one `return \"...$x\"` is read like a one-line builder",
         "custody_why_$id" in bb.tags and not bb.unresolved)
    b2 = reads('object B2 { fun why(id: String): String { val x = id\n return "a_$x" } }\n'
               'fun m() { Modifier.testable(B2.why("r")) }\n')
    says("a block body with more than the `return` stays loud", bool(b2.unresolved))
    b3 = reads('object B3 { fun why(r: String?, i: Int) = "custody_why_" + (r?.replace(\'.\', \'_\') ?: "$i") }\n'
               'fun m() { Modifier.testable(B3.why("r", 1)) }\n')
    says("a builder that is a concatenation with an elvis (CustodyTags.why) stays loud", bool(b3.unresolved))
    says("a trailing lambda gives the last function-type parameter (`Wrap(\"w\") { }`)", "w_tag" in wr.tags)
    nw = reads('fun Wrap(tag: String, content: @Composable () -> Unit) { Box(Modifier.testable(tag)) }\n'
               'fun m() { Wrap("w_nolambda") }\n')
    says("without the lambda the call does not fit, and its literal is not read as a tag",
         "w_nolambda" not in nw.tags)
    ip = reads('fun m(c: Boolean) { ConfirmSheet(tagPrefix = if (c) "wl_enable" else "wl_disable") }\n')
    says("`tagPrefix = if (c) \"a\" else \"b\"` expands both prefixes",
         {"sheet_wl_enable", "sheet_wl_disable"} <= ip.tags)
    od = reads('fun Row(rowTag: String = "msg_u") { Box(Modifier.testable("${rowTag}_x")) }\n')
    says("a helper's own template that its default fills is not a tag, only the fill is",
         od.tags == {"msg_u_x"} and "${rowTag}_x" not in od.lits)
    ol = reads('fun Row(rowTag: String = "msg_u") { Box(Modifier.testable("${rowTag}_x")) }\n'
               'fun m(someLocal: String) { Row(rowTag = someLocal) }\n')
    says("a call that passes a local keeps the helper's template as a tag next to its fill",
         "${rowTag}_x" in ol.tags and "msg_u_x" in ol.tags)
    ids = reads('object Ids { const val NO_NODE = "no_node" }\nfun m(r: String) { if (r == Ids.NO_NODE) { Log(1) } }\n')
    says("a reason id compared against an `Ids.X` constant is not read as a tag (the sweep reads `...Tags` objects)",
         "no_node" not in ids.tags)
    kt = reads('object KillTags { const val X = "txt_kill_x" }\nfun m() { Triple(1, KillTags.X, 2) }\n')
    says("a member of a `...Tags` object in a `Triple` is still read by the sweep", "txt_kill_x" in kt.tags)
    with tempfile.TemporaryDirectory() as tmp4:
        root4 = Path(tmp4)
        (root4 / "A.kt").write_text('object Z { const val A = "zzzprefix_x" }\nfun f() { Modifier.testable(Z.A) }\n'
                                    'fun g() { ConfirmSheet(tagPrefix = "zzp") }\n'
                                    'fun Cnt(opTag: String = "zzcnt_a") { Box(Modifier.testable("zzcnt_${opTag}_x")) }\n')
        cnt = scan_prefixes(reg, [root4])
        says("a `tagPrefix` fill (`zzp_note`) is not counted in the unowned prefixes, as the gate's own rule says",
             "zzp" not in cnt and cnt.get("zzzprefix") == 1, "L1 ratchet")
        says("a helper's own template that its default fills is counted once, by its fill",
             cnt.get("zzcnt") == 1, "L1 ratchet")
    nb, rises = build_baseline({"undrawn_reasons": {"CSD-1": []}, "unclaimed_tags": {"a.kt": ["x"]}},
                               {}, {"CSD-1": ["zzz"]}, {}, {}, {"a.kt": ["x", "y"]}, False)
    says("--write-baseline does not bless an L5 debt unless --debts is given, and names what rises",
         nb["undrawn_reasons"] == {"CSD-1": []} and any("RISE unclaimed_tags a.kt" in r and "y" in r for r in rises),
         "L5 ratchet")
    nb2, _ = build_baseline({"undrawn_reasons": {"CSD-1": []}}, {}, {"CSD-1": ["zzz"]}, {}, {}, {}, True)
    says("--write-baseline --debts records the debts", nb2["undrawn_reasons"] == {"CSD-1": ["zzz"]}, "L5 ratchet")
    mod = sys.modules[__name__]
    kept = (mod.CARDS, mod.BASELINE)
    try:
        with tempfile.TemporaryDirectory() as tmp5:
            cards5 = Path(tmp5) / "cards"
            cards5.mkdir()
            txt = path.read_text(encoding="utf-8")
            (cards5 / path.name).write_text(txt.replace("```yaml csd:acts\n", "```yaml csd:acts\nx: [\n", 1), encoding="utf-8")
            mod.CARDS, mod.BASELINE = cards5, Path(tmp5) / "baseline.json"
            import contextlib
            import io
            import types
            with contextlib.redirect_stdout(io.StringIO()):
                rc5 = gate(types.SimpleNamespace(card=None, write_tla=False, write_baseline=True, debts=False, tlc=None))
            says("--write-baseline refuses to write when a card does not load, and writes nothing",
                 rc5 == 1 and not mod.BASELINE.exists(), "L1 ratchet")
            (cards5 / path.name).write_text(txt, encoding="utf-8")
            with contextlib.redirect_stdout(io.StringIO()):
                rc6 = gate(types.SimpleNamespace(card=str(cards5 / path.name), write_tla=False, write_baseline=True,
                                                 debts=False, tlc=None))
            says("--write-baseline refuses when it is given one card, and writes nothing",
                 rc6 == 1 and not mod.BASELINE.exists(), "L1 ratchet")
            (cards5 / path.name).unlink()
            (cards5 / "CSD-103-half.md").write_text("```yaml csd:inputs\nreads: [\n```\n", encoding="utf-8")
            (cards5 / "CSD-104-shape.md").write_text("```yaml csd:inputs\nx: 1\n```\n```yaml csd:view\n42\n```\n"
                                                    "```yaml csd:acts\n7\n```\n")
            buf = io.StringIO()
            try:
                with contextlib.redirect_stdout(buf):
                    rc7 = gate(types.SimpleNamespace(card=None, write_tla=False, write_baseline=False, debts=False, tlc=None))
                crashed = False
            except Exception:
                rc7, crashed = 0, True
            out7 = buf.getvalue()
            says("a half-written or wrongly shaped card is a problem line for that card, and the gate goes on",
                 not crashed and rc7 == 1 and "CSD-103" in out7 and "CSD-104" in out7, "L1")
            (cards5 / path.name).write_text(txt, encoding="utf-8")
            buf = io.StringIO()
            try:
                with contextlib.redirect_stdout(buf):
                    rc8 = show_unclaimed("CSD-070")
                crashed = False
            except Exception:
                rc8, crashed = 1, True
            says("`--unclaimed` skips a half-written card with a problem line and still answers for the others",
                 not crashed and rc8 == 0 and "FAIL" in buf.getvalue() and "CSD-103" in buf.getvalue(), "L1")
    finally:
        mod.CARDS, mod.BASELINE = kept

    # Independent parts, on the small card: a split into `post`, `decline` and `up`, crossing the circle.
    mini_parts = {"crossings": ["circle"], "parts": {
        "post": {"inputs": ["body", "post", "circle"], "instances": ["body", "post"]},
        "decline": {"inputs": ["decline"], "instances": ["decline"]},
        "up": {"inputs": ["upload", "said", "circle"],
               "instances": ["uploading", "sent_bytes", "said", "upload", "upload_stop", "upload_close"]}}}

    def split_card(mutate=None, decl=None):
        blocks = copy.deepcopy(mini)
        blocks["parts"] = copy.deepcopy(decl or mini_parts)
        if mutate:
            mutate(blocks)
        try:
            pm = Model("CSD-000", blocks, reg)
            probs = list(pm.problems) + check_parts(pm)
            if not any(x.startswith("Parts") for x in probs):
                more, _ = explore_parts(pm)
                probs += more
            return probs, pm
        except CardError as e:
            return [str(e)], None

    def parts_case(what, mutate=None, decl=None, want="Parts"):
        probs, _ = split_card(mutate, decl)
        extra.append((want, what, [x for x in probs if x.startswith(want)][:1]))

    sound, sm = split_card()
    full_states = Explorer(Model("CSD-000", copy.deepcopy(mini), reg)).explore()
    sum_n, prod_n, big_n = parts_summary(sm.parts_run) if sm and sm.parts_run else (0, 0, 0)
    extra.append(("Parts", "a sound split passes, explores each part alone and reports sum and product",
                  ["Parts: ok"] if not sound and sm.parts_run and len(sm.parts_run) == 3 and sum_n < full_states
                  and big_n <= sum_n and prod_n >= full_states // 2 else []))

    def hidden_share(b):
        inst(b, "post")["effect"] = [{"issue": "post", "on_ok": [{"set": {"body": "blank"}}]}, {"set": {"said": "none"}}]

    def drop_circle_from_up(b):
        b["parts"]["parts"]["up"]["inputs"].remove("circle")

    def forget_decline(b):
        b["parts"]["parts"]["decline"]["instances"].remove("decline")

    def body_twice(b):
        b["parts"]["parts"]["up"]["inputs"].append("body")

    def crossing_with_lives_while(b):
        b["inputs"]["local"]["said"]["lives_while"] = "upload != idle"
        b["parts"]["crossings"] = ["circle", "said"]
        b["parts"]["parts"]["post"]["inputs"].append("said")

    def two_sheets(b):
        behind_a_sheet(b, "post")
        behind_a_sheet(b, "decline")
        b["parts"]["parts"]["post"]["instances"].append("post_sheet")
        b["parts"]["parts"]["decline"]["instances"].append("decline_sheet")

    def not_a_crossing(b):
        b["parts"]["crossings"] = ["circle", "post"]

    parts_case("a hidden shared variable: one part's act sets an input another part holds", hidden_share)
    parts_case("a crossing omitted from a part that reads it", drop_circle_from_up)
    parts_case("an instance declared in no part", forget_decline)
    parts_case("an input in two parts that is not a declared crossing", body_twice)
    parts_case("a crossing whose `lives_while` names an input that is not in every part listing it", crossing_with_lives_while)
    parts_case("a crossing that is not a local or a context input", not_a_crossing)
    parts_case("two parts that each open a sheet: the one open-sheet slot is a variable they share", two_sheets)
    # The review of the first version found four ways a split hid a violation; each is planted here.
    rp = {"inputs": {"context": ["circle"], "local": {"body": {"type": "text"},
                                                      "said": {"type": "enum", "values": ["none", "refused", "failed"]}},
                     "writes": {"post": {"sends": ["body"], "confirm": False, "entered_at": "circle",
                                         "row": {"family": "chat:*", "verb": "attest", "scope": "circle"}}}},
          "view": {"flow": "selftest_rp", "instances": [
              {"id": "body", "primitive": "Field", "var": "body"},
              {"id": "said", "primitive": "FieldRow", "present": "said != none"}]},
          "acts": {"acts": [{"id": "post", "effect": [{"issue": "post", "on_ok": [{"set": {"body": "blank"}}]}]}]}}
    rx = {"inputs": {"reads": {"info": {"of": ["x"]}}, "local": {"x": {"type": "text"}}, "writes": {}},
          "view": {"flow": "selftest_rx", "instances": [
              {"id": "info", "primitive": "StateBlock", "of": "info",
               "states": {"idle": "info = idle", "loading": "info = pending", "error": "info = failed",
                          "populated": "info = ok"}},
              {"id": "x", "primitive": "Field", "var": "x"}]},
          "acts": {"acts": [{"id": "load", "effect": [{"ask": "info"}]}]}}

    def raw_parts_case(what, blocks, want="Parts"):
        try:
            pm = Model("CSD-000", blocks, reg)
            probs = list(pm.problems) + check_parts(pm)
            if not any(x.startswith("Parts") for x in probs):
                probs += explore_parts(pm)[0]
        except CardError as e:
            probs = [str(e)]
        extra.append((want if want != "L9" else "L9", what, [x for x in probs if ("free step" in x if want == "L9" else x.startswith(want))][:1]))

    b1 = copy.deepcopy(rx)
    b1["parts"] = {"crossings": ["x"], "parts": {"a": {"inputs": ["x", "info"], "instances": ["info", "load"]},
                                                 "b": {"inputs": ["x"], "instances": ["x"]}}}
    raw_parts_case("L11: the editor of a local crossing is in another part than the answer taken over it", b1)
    b1b = copy.deepcopy(rx)
    b1b["view"]["instances"][1]["on_change"] = [{"drop": ["info"]}]
    b1b["acts"]["acts"].append({"id": "clear_x", "effect": [{"set": {"x": "blank"}}]})
    b1b["parts"] = {"crossings": ["x"], "parts": {"a": {"inputs": ["x", "info"], "instances": ["info", "load", "x"]},
                                                  "b": {"inputs": ["x"], "instances": ["clear_x"]}}}
    raw_parts_case("L11: an act in another part blanks a local crossing under a held answer", b1b)
    b2 = copy.deepcopy(rp)
    b2["inputs"]["local"]["show"] = {"type": "bool"}
    b2["view"]["instances"][0]["present"] = "show = true"
    b2["acts"]["acts"].append({"id": "toggle_show", "effect": [{"toggle": "show"}]})
    b2["parts"] = {"crossings": ["circle", "body"], "parts": {
        "post": {"inputs": ["body", "circle", "post"], "instances": ["post"]},
        "ed": {"inputs": ["body", "show", "said"], "instances": ["body", "toggle_show", "said"]}}}
    raw_parts_case("L12: a write sends a local crossing whose Field is in another part and can be hidden", b2)
    b3 = copy.deepcopy(rp)
    b3["inputs"]["local"]["mode"] = {"type": "enum", "values": ["a", "b"]}
    b3["acts"]["acts"] += [{"id": "go_a", "effect": [{"set": {"mode": "a"}}]},
                           {"id": "only_b", "present": "mode = b", "effect": [{"set": {"said": "none"}}]}]
    b3["parts"] = {"crossings": ["circle", "mode"], "parts": {
        "post": {"inputs": ["body", "post", "circle"], "instances": ["body", "post"]},
        "m1": {"inputs": ["mode"], "instances": ["go_a"]},
        "m2": {"inputs": ["mode", "said"], "instances": ["only_b", "said"]}}}
    raw_parts_case("L9: an Action present in a part only through the free change of a crossing", b3, "L9")
    b5 = copy.deepcopy(rp)
    b5["inputs"]["writes"]["post"]["row"]["scope"] = "family"
    b5["inputs"]["writes"]["post"]["entered_at"] = "family"
    b5["view"]["instances"].append({"id": "where", "primitive": "FieldRow", "present": "circle = family"})
    b5["parts"] = {"parts": {"post": {"inputs": ["body", "post"], "instances": ["body", "post"]},
                             "ctx": {"inputs": ["circle", "said"], "instances": ["where", "said"]}}}
    raw_parts_case("L6: the write is entered on a circle and the part that holds it does not hold the circle", b5)
    read_card = {
        "inputs": {"reads": {"info": {}}, "local": {"x": {"type": "text"}}, "writes": {}},
        "view": {"flow": "selftest_r", "instances": [
            {"id": "info", "primitive": "StateBlock", "of": "info",
             "states": {"idle": "info = idle", "loading": "info = pending", "error": "info = failed", "populated": "info = ok"}},
            {"id": "x", "primitive": "Field", "var": "x"},
            {"id": "xline", "primitive": "FieldRow", "present": "x != blank and info = ok"},
            {"id": "infoline", "primitive": "FieldRow", "present": "info = ok"}]},
        "acts": {"acts": [{"id": "load", "effect": [{"ask": "info"}]}]},
        "parts": {"crossings": ["info"], "parts": {
            "a": {"inputs": ["x", "info"], "instances": ["x", "xline"]},
            "b": {"inputs": ["info"], "instances": ["info", "infoline", "load"]}}}}
    rp, rm = None, None
    try:
        rm = Model("CSD-000", copy.deepcopy(read_card), reg)
        rp = list(rm.problems) + check_parts(rm)
        if not rp:
            rp += explore_parts(rm)[0]
    except CardError as e:
        rp = [str(e)]
    rc = copy.deepcopy(read_card)
    rc["parts"]["parts"]["a"]["inputs"] = ["x"]
    rmc = Model("CSD-000", rc, reg)
    extra.append(("Parts", "a read crossing omitted from the part that reads it", [x for x in check_parts(rmc) if x.startswith("Parts")][:1]))
    parts_case("`csd:parts` with no parts", None, {"parts": {}})

    def stop_late(b):
        stop_after_end(b)
    got_l13, _ = split_card(stop_late)
    extra.append(("L13", "a law broken inside one part is found in that part", [x for x in got_l13 if x.startswith("L13")][:1]))
    mod_ = sys.modules[__name__]
    kept_budget = mod_.PART_BUDGET
    try:
        mod_.PART_BUDGET = 3
        over, _ = split_card()
    finally:
        mod_.PART_BUDGET = kept_budget
    extra.append(("Parts", "a part over the budget is refused", [x for x in over if "over the budget" in x][:1]))
    if sm and sm.parts_run:
        with tempfile.TemporaryDirectory() as tmpp:
            fp = Path(tmpp) / "csd5"
            write_tla(sm, sm.parts_run[0][2], sum_n, fp)
            files = sorted(x.name for x in fp.iterdir())
            fresh_drift = tla_drift(sm, sm.parts_run[0][2], sum_n, fp)
            (fp / next(f for f in files if f.endswith(".tla"))).write_text("tampered", encoding="utf-8")
            tampered = tla_drift(sm, sm.parts_run[0][2], sum_n, fp)
            jn = json.loads(join_export(sm, sum_n))
            extra.append(("TLA+", "one module per part, each regenerated byte for byte, and the join export names the parts",
                          ["TLA+: ok"] if not fresh_drift and len([f for f in files if f.endswith(".tla")]) == 3
                          and set(jn.get("parts", {})) == {"post", "decline", "up"} and jn.get("crossings") == ["circle"] else []))
            extra.append(("TLA+", "a part's committed module that differs from what the card generates", tampered))

    with tempfile.TemporaryDirectory() as tmp:
        formal = Path(tmp) / "csd5"
        write_tla(m, ex, n, formal)
        fresh = tla_drift(m, ex, n, formal)
        mod = formal / f"{Tla(m, ex).name}.tla"
        text = mod.read_text(encoding="utf-8")
        cut = "\n".join(l for l in text.splitlines() if not l.startswith("Inv_L7")) + "\n"
        mod.write_text(cut, encoding="utf-8")
        extra.append(("TLA+", "the committed module has lost its L7 invariant",
                      [] if fresh or cut == text else tla_drift(m, ex, n, formal)))
        mod.write_text(text, encoding="utf-8")
        jf = formal / f"{Tla(m, ex).name}.join.json"
        jtext = jf.read_text(encoding="utf-8")
        flipped = jtext.replace('"confirm": true', '"confirm": false', 1)
        jf.write_text(flipped, encoding="utf-8")
        extra.append(("Join", "the committed join export says a confirmed write is not confirmed",
                      [] if fresh or flipped == jtext else tla_drift(m, ex, n, formal)))
    with tempfile.TemporaryDirectory() as tmp:
        edited = Path(tmp) / REGISTRY.name
        draft = b'"draft": %d' % reg["_meta"]["draft"]
        edited.write_bytes(REGISTRY.read_bytes().replace(draft, b'"draft": %d' % (reg["_meta"]["draft"] + 1), 1))
        extra.append(("registry", "the registry is edited here instead of re-vendored from CC",
                      [] if check_registry_pin() else check_registry_pin(edited)))
    unowned = scan_prefixes(reg)
    held = {"unowned_prefixes": dict(unowned), "undrawn_reasons": {m.card: m.debts()}}
    if ratchet(unowned, {m.card: m.debts()}, held):
        extra.append(("L1 ratchet", "the ratchet is not quiet against its own baseline", []))
    else:
        some = next(iter(unowned), None)
        extra.append(("L1 ratchet", "one more tag under a prefix no primitive owns",
                      ratchet({**unowned, some: unowned[some] + 1}, {}, held) if some else []))
        extra.append(("L1 ratchet", "a new prefix no primitive owns",
                      ratchet({**unowned, "zzz": 1}, {}, held)))
        extra.append(("L5 ratchet", "one more disabled Action that draws no reason",
                      ratchet(unowned, {m.card: m.debts() + ["zzz"]}, held)))
    extra.append(("L1 ratchet", "one more read or write with no `via:` than the recorded count",
                  ratchet({}, {}, {"inputs_without_via": {m.card: ["read a"]}}, None, {m.card: ["read a", "write b"]})))
    # Item 8: every write that is not a GET says what happens when it is applied, refused and unknown.
    def outcome_card(mutate=None):
        blocks = {"inputs": {"context": ["circle"], "reads": {"info": {}}, "local": {"body": {"type": "text"}},
                             "writes": {"post": {"sends": ["body"], "confirm": False, "entered_at": "circle",
                                                 "observed_by": "info",
                                                 "row": {"family": "chat:*", "verb": "attest", "scope": "circle"}}}},
                  "view": {"flow": "selftest_o", "instances": [
                      {"id": "body", "primitive": "Field", "var": "body"},
                      {"id": "info", "primitive": "FieldRow", "present": "info = ok"}]},
                  "acts": {"acts": [{"id": "post", "effect": [{"issue": "post", "on_ok": [],
                                                              "on_refused": [{"ask": "info"}],
                                                              "on_fail": [{"ask": "info"}]}]},
                                    {"id": "refresh", "effect": [{"ask": "info"}]}]}}
        if mutate:
            mutate(blocks)
        om = Model("CSD-000", blocks, reg)
        found = om.outcome_check()
        return om, found, outcome_ratchet({"CSD-000": found}, {"writes_without_outcomes": {}})

    def post_effect(b):
        return b["acts"]["acts"][0]["effect"][0]

    def no_unknown(b):
        del post_effect(b)["on_fail"]

    def no_refused(b):
        del post_effect(b)["on_refused"]

    def unknown_asks_nothing(b):
        post_effect(b)["on_fail"] = [{"set": {"body": "blank"}}]

    def unknown_asks_wrong_read(b):
        b["inputs"]["reads"]["other"] = {}
        b["inputs"]["writes"]["post"]["observed_by"] = "info"
        post_effect(b)["on_fail"] = [{"ask": "other"}]

    def never_issued(b):
        b["acts"]["acts"].pop(0)

    def a_get_is_no_write(b):
        no_unknown(b)
        b["inputs"]["writes"]["post"]["via"] = {"verb": "GET", "path": "/v1/commons/standing"}

    ok_om, ok_found, ok_probs = outcome_card()
    outcome_green = not ok_probs and not ok_om.problems
    get_om, get_found, get_probs = outcome_card(a_get_is_no_write)
    outcome_green = outcome_green and not get_probs
    accepted += 1
    print(f"[{'accepted' if outcome_green else 'REFUSED'}] L3: a write with applied, refused and unknown outcomes, the unknown re-reading, and a GET")
    for law, what, mutate in (("L3", "a write whose answer that never came (`on_fail`) is not declared", no_unknown),
                              ("L3", "a write that does not say what a refusal is (`on_refused`)", no_refused),
                              ("L3", "an unknown outcome that does not ask any read again", unknown_asks_nothing),
                              ("L3", "an unknown outcome that does not ask the read the write is observed by", unknown_asks_wrong_read),
                              ("L3", "a write no act issues", never_issued)):
        extra.append((law, what, outcome_card(mutate)[2]))

    def btn_on_a_field_row(b):
        b["view"]["instances"].append({"id": "note", "primitive": "FieldRow", "was": "btn_selftest_o_note"})

    def double_underscore_on_a_root(b):
        b["view"]["instances"].append({"id": "note", "primitive": "FieldRow", "was": "txt_selftest_o__note"})

    def double_underscore_wrong_slot(b):
        b["view"]["instances"].append({"id": "note", "primitive": "FieldRow", "slots": ["gloss"],
                                       "was": {"gloss": "txt_selftest_o_note__reason"}})

    def tag_probs(mutate):
        tm = outcome_card(mutate)[0]
        tm.was_map()
        return [x for x in tm.problems if "claims" in x]
    for what, mutate in (("a `btn_` tag claimed by a FieldRow", btn_on_a_field_row),
                         ("a `__` in the root tag of an instance", double_underscore_on_a_root),
                         ("a `__` that names a slot the instance does not have", double_underscore_wrong_slot)):
        extra.append(("L1", what, tag_probs(mutate)))
    # L1: a `via` on a route the client builds through a helper in a template is a route the map has.
    helper_ok = all(via_problem("CSD-000", "write `x`", {"verb": v, "path": pth}) is None
                    for v, pth in (("GET", "/v1/chat/{room}/call"), ("POST", "/v1/chat/{room}/call/stats"),
                                   ("DELETE", "/v1/chat/{room}/call/share")))
    helper_bad = via_problem("CSD-000", "write `x`", {"verb": "POST", "path": "/v1/chat/{room}/call/nope"})
    accepted += 1
    print(f"[{'accepted' if helper_ok else 'REFUSED'}] L1: a `via` on a route built by a helper inside a template")
    helper_refused = 0 if helper_ok else 1
    bad += helper_refused
    extra.append(("L1", "a `via` on a helper-built route that does not exist", [helper_bad] if helper_bad else []))
    # A read nothing observes keeps no status. Planted: one a line depends on, forced into the collapsed set.
    def ping_card(extra_view=None, extra_acts=None):
        blocks = {"inputs": {"context": ["circle"], "reads": {"ping": {}}, "local": {"body": {"type": "text"}},
                             "writes": {"post": {"sends": ["body"], "confirm": False, "entered_at": "circle",
                                                 "observed_by": "ping",
                                                 "row": {"family": "chat:*", "verb": "attest", "scope": "circle"}}}},
                  "view": {"flow": "selftest_p", "instances": [{"id": "body", "primitive": "Field", "var": "body"}]
                           + list(extra_view or [])},
                  "acts": {"acts": [{"id": "post", "effect": [{"issue": "post", "on_ok": [],
                                                              "on_refused": [{"ask": "ping"}],
                                                              "on_fail": [{"ask": "ping"}]}]},
                                    {"id": "refresh", "effect": [{"ask": "ping"}]}] + list(extra_acts or [])}}
        return blocks

    def explored(blocks, collapse=True, force=()):
        mod_ = sys.modules[__name__]
        kept = mod_.COLLAPSE, set(mod_.FORCE_COLLAPSE)
        mod_.COLLAPSE, mod_.FORCE_COLLAPSE = collapse, set(force)
        try:
            cm = Model("CSD-000", copy.deepcopy(blocks), reg)
            cex = Explorer(cm)
            cn = cex.explore()
            return cm, cex, cn, cm.collapse_problems() + cex.unreachable()
        finally:
            mod_.COLLAPSE, mod_.FORCE_COLLAPSE = kept

    cm_on, cex_on, n_on, p_on = explored(ping_card())
    cm_off, cex_off, n_off, _ = explored(ping_card(), collapse=False)
    pi = cm_off.index["ping"]
    projected = {st[:pi] + st[pi + 1:] for st in cex_off.parent}
    collapse_ok = (cex_on.collapsed == {"ping"} and not cex_off.collapsed and n_on < n_off
                   and len(projected) == n_on and not [x for x in p_on if "not tracked" in x])
    watched = ping_card([{"id": "pingline", "primitive": "FieldRow", "present": "ping = ok"}])
    _, cex_w, _, _ = explored(watched)
    collapse_ok = collapse_ok and not cex_w.collapsed
    accepted += 1
    print(f"[{'accepted' if collapse_ok else 'REFUSED'}] L9: a read nothing observes is not tracked and the states match "
          f"the full model with that variable forgotten ({n_on} against {n_off}); one a line depends on is kept")
    collapse_refused = 0 if collapse_ok else 1
    bad += collapse_refused
    extra.append(("L9", "a read a line depends on is forced into the collapsed set",
                  explored(watched, force=("ping",))[3][:1]))
    needed = ping_card(extra_acts=[{"id": "go", "present": "ping = ok", "effect": [{"set": {"body": "blank"}}]}])
    got_needed = [x for x in explored(needed, force=("ping",))[3] if "never present" in x]
    extra.append(("L9", "a collapsed read that an Action needs for its L9 witness", got_needed[:1]))
    # L3: a re-read of a read nothing draws is no re-read, unless the same branch tells the person it is not known.
    def ping_outcome(blocks):
        om = Model("CSD-000", copy.deepcopy(blocks), reg)
        return outcome_ratchet({"CSD-000": om.outcome_check()}, {"writes_without_outcomes": {}})
    ghost = ping_card()
    told = ping_card([{"id": "said", "primitive": "FieldRow", "present": "said != none"}])
    told["inputs"]["local"]["said"] = {"type": "enum", "values": ["none", "failed"]}
    told["acts"]["acts"][0]["effect"][0]["on_fail"] = [{"set": {"said": "failed"}}, {"ask": "ping"}]
    quiet = copy.deepcopy(told)
    quiet["view"]["instances"] = [i for i in quiet["view"]["instances"] if i["id"] != "said"]
    quiet["view"]["instances"].append({"id": "said_unseen", "primitive": "FieldRow", "present": "true"})
    told_ok = not ping_outcome(told)
    accepted += 1
    print(f"[{'accepted' if told_ok else 'REFUSED'}] L3: an unknown outcome that re-reads a read nothing draws and sets a "
          "local a line shows")
    collapse_refused += 0 if told_ok else 1
    bad += 0 if told_ok else 1
    extra.append(("L3", "an unknown outcome whose only re-read is a read nothing draws", ping_outcome(ghost)[:1]))
    extra.append(("L3", "the same, and the local it sets is shown by no line", ping_outcome(quiet)[:1]))
    # The re-check walks the parsed model: with the text scan blinded, a guard that names the read still stops it.
    mod_ = sys.modules[__name__]
    kept_rm = mod_.read_mentioned
    mod_.read_mentioned = lambda blocks, r: False
    try:
        blind_m = Model("CSD-000", copy.deepcopy(watched), reg)
        blind = blind_m.collapse_problems() if "ping" in blind_m.collapsed_reads() else ["not collapsed"]
        blind_ex = [x for x in blind if "parsed guard" in x]
    finally:
        mod_.read_mentioned = kept_rm
    extra.append(("L9", "a read named by a guard that the text scan missed is still caught by the parsed model", blind_ex[:1]))
    # A split card: the re-check runs in each part.
    pc = ping_card([{"id": "pingline", "primitive": "FieldRow", "present": "ping = ok"}])
    pc["parts"] = {"crossings": ["ping"], "parts": {
        "a": {"inputs": ["ping", "body", "post", "circle"], "instances": ["body", "post", "refresh"]},
        "b": {"inputs": ["ping"], "instances": ["pingline"]}}}
    kept_f = set(mod_.FORCE_COLLAPSE)
    mod_.FORCE_COLLAPSE = {"ping"}
    try:
        pm_ = Model("CSD-000", copy.deepcopy(pc), reg)
        got_parts = [x for x in check_parts(pm_) + explore_parts(pm_)[0] if "not tracked" in x]
    finally:
        mod_.FORCE_COLLAPSE = kept_f
    extra.append(("L9", "a split card: a read forced untracked while a line of one part names it", got_parts[:1]))
    # A read asked in one part and drawn in another is fine: the node answers it.
    cross = {"inputs": {"reads": {"ping": {}}, "local": {}, "writes": {}},
             "view": {"flow": "selftest_x", "instances": [{"id": "pingline", "primitive": "FieldRow", "present": "ping = ok"}]},
             "acts": {"acts": [{"id": "refresh", "effect": [{"ask": "ping"}]}]},
             "parts": {"crossings": ["ping"], "parts": {"a": {"inputs": ["ping"], "instances": ["refresh"]},
                                                        "b": {"inputs": ["ping"], "instances": ["pingline"]}}}}
    try:
        xm = Model("CSD-000", cross, reg)
        xprobs = check_parts(xm)
        xprobs += explore_parts(xm)[0] if not xprobs else []
    except CardError as e:
        xprobs = [str(e)]
    cross_ok = not xprobs
    accepted += 1
    print(f"[{'accepted' if cross_ok else 'REFUSED'}] L9: a read crossing asked in one part and drawn in another")
    for x in xprobs[:2]:
        print(f"        {x.splitlines()[0]}")
    collapse_refused += 0 if cross_ok else 1
    bad += 0 if cross_ok else 1
    # Display-only facets (FSD/CSD5.md §7.4): `list.flag` and `list.mark` are named only by drawn lines' `present:`
    # and by their read's `where:`, so the flow is stored once per value of `list.rows` and every state is checked.
    def facet_card(extra_view=(), extra_acts=()):
        return {"inputs": {"local": {"open": {"type": "bool"}},
                           "reads": {"list": {"via": "local", "of": [], "carries": {
                                         "rows": {"type": "bool"}, "flag": {"type": "bool"},
                                         "mark": {"type": "enum", "values": ["a", "b", "c"]}},
                                         "where": ["list.rows or not list.flag", "list.rows or list.mark = a"]},
                                     "other": {"via": "local", "of": []}},
                           "writes": {}, "defs": {"listed": "list = ok and list.rows"}},
                "view": {"flow": "selftest_f", "instances": [
                    {"id": "list", "primitive": "StateBlock", "of": "list", "states": {
                        "idle": "list = idle", "loading": "list = pending", "error": "list = failed",
                        "empty": "list = ok and not list.rows", "populated": "listed"}},
                    {"id": "flagline", "primitive": "FieldRow", "of": "list", "present": "listed and list.flag"},
                    {"id": "markline", "primitive": "FieldRow", "of": "list", "present": "list = ok and list.mark != a"},
                    {"id": "otherline", "primitive": "FieldRow", "of": "other", "present": "other = ok"},
                    {"id": "openline", "primitive": "FieldRow", "present": "open"}] + list(extra_view)},
                "acts": {"acts": [{"id": "load", "effect": [{"ask": "list"}]},
                                  {"id": "load_other", "effect": [{"ask": "other"}]},
                                  {"id": "flip", "present": "listed", "effect": [{"toggle": "open"}]}] + list(extra_acts)}}

    def faceted(blocks, facets=True, force=(), blind=False):
        mod_ = sys.modules[__name__]
        kept = mod_.FACETS, set(mod_.FORCE_FACETS), mod_.facet_mentioned
        mod_.FACETS, mod_.FORCE_FACETS = facets, set(force)
        if blind:
            mod_.facet_mentioned = lambda *a: False
        try:
            fm = Model("CSD-000", copy.deepcopy(blocks), reg)
            fx = Explorer(fm)
            fn_ = fx.explore()
            return fm, fx, fn_, fm.facet_problems()
        finally:
            mod_.FACETS, mod_.FORCE_FACETS, mod_.facet_mentioned = kept

    def replays(fx_full, steps, target) -> bool:
        """The steps lead, on the explorer that stores every state, from a start to `target`."""
        for start in [s for s, (prev, _) in fx_full.parent.items() if prev is None]:
            at = [start]
            for step in steps:
                at = [t for s in at for lab, t in fx_full.successors(s) if lab == step]
            if target in at:
                return True
        return False

    fm_on, fx_on, fn_on, fp_on = faceted(facet_card())
    fm_off, fx_off, fn_off, _ = faceted(facet_card(), facets=False)
    expanded = {v for s in fx_on.parent for v in fx_on.variants(s)}
    facet_ok = (fm_on.display_facets() == {"list.flag", "list.mark"} and not fp_on and fn_on == fn_off
                and fx_on.stored < fn_on and expanded == set(fx_off.parent) and fx_on.dead_count == fx_off.dead_count
                and fx_on.norm_passes == fx_off.norm_passes and fx_on.unreachable() == fx_off.unreachable() == [])
    accepted += 1
    print(f"[{'accepted' if facet_ok else 'REFUSED'}] Facets: a carried value only drawn lines and its read's `where:` "
          f"name is not stored, and the states are exactly the full model's ({fn_on} states, {fx_on.stored} stored, "
          f"against {fn_off} with every value stored)")
    facet_refused = 0 if facet_ok else 1
    # Planted: a line drawn from `other` while that read is idle (L3), present only where `list.flag` is true, which
    # is never the value a stored state holds. The flow alone never reaches it; a facet value does.
    hidden = facet_card([{"id": "otherflag", "primitive": "FieldRow", "of": "other", "present": "list = ok and list.flag"}])
    _, hx_on, _, _ = faceted(hidden)
    _, hx_off, _, _ = faceted(hidden, facets=False)
    hit = next(((msg, st) for msg, st in hx_on.violations.items() if msg.startswith("L3") and "otherflag" in msg), None)
    if hit:
        hsteps = hx_on.trace(hit[1])
        got_hidden = [hit[0] + "\n      reached by: " + " -> ".join(hsteps)]
        if hit[1] == hx_on.canonical(hit[1]) or not replays(hx_off, hsteps, hit[1]) \
                or sorted(hx_on.violations) != sorted(hx_off.violations):
            got_hidden = []                       # found, but on a stored state, or its trace does not lead there
    else:
        got_hidden = []
    extra.append(("L3", "a line drawn while its read is idle, present only for a facet value no stored state holds; "
                  "its trace replays on the full explorer", got_hidden))
    for line in got_hidden[:1]:
        print("        planted facet violation, with the trace the gate prints:")
        for part in line.splitlines():
            print(f"          {part.strip()}")
    # Planted: an act that reads `list.flag` makes it flow again; the count is the one before the plant.
    gated = facet_card(extra_acts=[{"id": "flag_flip", "present": "listed and list.flag", "effect": [{"toggle": "open"}]}])
    gm_on, gx_on, gn_on, gp_on = faceted(gated)
    _, _, gn_off, _ = faceted(gated, facets=False)
    gate_ok = (gm_on.display_facets() == {"list.mark"} and not gp_on and gn_on == gn_off == fn_on
               and gx_on.stored > fx_on.stored)
    accepted += 1
    print(f"[{'accepted' if gate_ok else 'REFUSED'}] Facets: an act guard that reads `list.flag` makes it flow again, "
          f"with the same states ({gn_on}, {gx_on.stored} stored)")
    facet_refused += 0 if gate_ok else 1
    # Planted: a bound between the stored count and the whole count. The whole count is TLC's, and TLC stores every
    # state, so the card must still be refused there.
    mod_ = sys.modules[__name__]
    kept_max = mod_.MAX_STATES
    mod_.MAX_STATES = (fx_on.stored + fn_on) // 2
    try:
        faceted(facet_card())
        over = []
    except CardError as e:
        over = [f"Bound {e}"] if "states stored" not in str(e) else []
    finally:
        mod_.MAX_STATES = kept_max
    extra.append(("Bound", "a card whose whole count is over the bound while what it stores is under it", over))
    # `--where` on the same card, explored with the reduction: each row is a projection of every state the full model
    # reaches.
    wm, wx, wn, _ = faceted(facet_card())
    w_states, w_stored, w_rows = where_table(wm, wx)
    every = list(fx_off.parent)
    w_ok = (w_states, w_stored) == (wn, fx_on.stored) and len(w_rows) == len(where_groups(wm)) + 1
    for row in w_rows:
        gi = sorted(fx_off.ix[x] for x in row["slots"])
        keep = [i for i in range(len(every[0])) if i not in gi]
        w_ok = w_ok and (row["left"], row["own"]) == (len({tuple(s[i] for i in keep) for s in every}),
                                                       len({tuple(s[i] for i in gi) for s in every}))
    accepted += 1
    print(f"[{'accepted' if w_ok else 'REFUSED'}] --where: each group's values and the states left without it are a "
          f"projection of every state the full model reaches ({len(w_rows)} groups)")
    facet_refused += 0 if w_ok else 1
    extra.append(("Facets", "a carried value an act reads, forced into the display-only set",
                  faceted(facet_card(), force=("list.rows",))[3][:1]))
    extra.append(("Facets", "the same carried value, with the text scan blinded, is still caught by the parsed model",
                  faceted(facet_card(), blind=True)[3][:1]))
    bad += facet_refused
    if tlc:
        for on in (True, False):                  # TLC counts the whole model's states, whichever way it was explored
            fm_t, fx_t, fn_t, _ = faceted(facet_card(), facets=on)
            with tempfile.TemporaryDirectory() as tmp:
                write_tla(fm_t, fx_t, fn_t, Path(tmp))
                try:
                    dist, violated, tail = run_tlc(Path(tlc), Path(tmp), "CSD000")
                except (CardError, subprocess.TimeoutExpired) as e:
                    dist, violated = None, [str(e)]
            ok = dist == fn_t and not violated
            bad += 0 if ok else 1
            print(f"[{'accepted' if ok else 'REFUSED'}] TLC: display-only facets "
                  f"{'not stored' if on else 'stored'}: TLC {dist} states, explorer {fn_t} ({fx_t.stored} stored)")
    if tlc:
        for on in (True, False):                  # TLC agrees with the explorer with and without the reduction
            mod_ = sys.modules[__name__]
            mod_.COLLAPSE = on
            try:
                tm = Model("CSD-000", ping_card(), reg)
                tex = Explorer(tm)
                tn = tex.explore()
                with tempfile.TemporaryDirectory() as tmp:
                    write_tla(tm, tex, tn, Path(tmp))
                    try:
                        dist, violated, tail = run_tlc(Path(tlc), Path(tmp), "CSD000")
                    except (CardError, subprocess.TimeoutExpired) as e:
                        dist, violated = None, [str(e)]
            finally:
                mod_.COLLAPSE = True
            ok = dist == tn and not violated
            bad += 0 if ok else 1
            print(f"[{'accepted' if ok else 'REFUSED'}] TLC: a read nothing observes, "
                  f"{'not tracked' if on else 'tracked'}: TLC {dist} states, explorer {tn}")
    if tlc:
        # TLC must go red on a twin of the module, by the invariant of the law that was broken.
        twins = [("L11", "Inv_L11_", edits_keep_preview), ("L7", "Inv_L7_", submit_without_preview),
                 ("L12", "Inv_L12_", grounds_hidden_at_confirm), ("L2", "Inv_L2_", two_states)]
        for law, inv, mutate in twins:
            blocks = copy.deepcopy(clean)
            mutate(blocks)
            tm = Model("CSD-070", blocks, reg)
            tex = Explorer(tm)
            tn = tex.explore()
            with tempfile.TemporaryDirectory() as tmp:
                write_tla(tm, tex, tn, Path(tmp))
                try:
                    _, violated, tail = run_tlc(Path(tlc), Path(tmp), "CSD070")
                except (CardError, subprocess.TimeoutExpired) as e:
                    violated, tail = [], str(e)
            hit = [v for v in violated if v.startswith(inv)]
            extra.append(("TLC", f"TLC on a module generated from a card that breaks {law}",
                          [f"TLC: {hit[0]} is violated"] if hit else []))
            if not hit:
                print(f"        TLC said: {tail}")
        # And on the clean module it must disagree with a state count that is not the explorer's.
        try:
            off = tlc_agrees(Path(tlc), m, n + 1, FORMAL)
        except (CardError, subprocess.TimeoutExpired) as e:
            off = [f"error: {e}"]
        extra.append(("TLC", "the explorer's state count is off by one from TLC's", off))
    # --export: tags with primitive and instance, a planted break, a planted rename in Kotlin, Choice options,
    # templates, a tag two cards claim, an empty card, a misspelled fence, and agreement with --tags
    import contextlib, io
    exp_res: list[tuple[bool, str]] = []
    with tempfile.TemporaryDirectory() as tmp:
        tmpd = Path(tmp)
        ex_m = Model("CSD-070", copy.deepcopy(clean), reg)
        ec = export_card(ex_m)
        tg = ec["tags"]
        exp_res.append((bool(tg) and all(tg[t]["instance"] == i["id"] and tg[t]["primitive"] == i["primitive"]
                                         for i in ex_m.instances for _, t in ex_m.tags(i)),
                        "an export of CSD-070 names each tag's primitive and instance"))
        brk = tmpd / path.name
        brk.write_text(path.read_text(encoding="utf-8").replace("```yaml csd:view", "```yaml csd:view\n  : [broken", 1))
        (tmpd / "o.json").write_text("stale", encoding="utf-8")
        with contextlib.redirect_stdout(io.StringIO()) as buf:
            rc = export(tmpd / "o.json", cards_dir=tmpd, reg=reg)
        exp_res.append((rc == 1 and not (tmpd / "o.json").exists() and path.name[:7] in buf.getvalue(),
                        "an export of a broken card fails, names the card and removes a stale output"))
        with contextlib.redirect_stdout(io.StringIO()) as tb:
            show_tags("CSD-070")
        pairs_out = [re.match(r"(\S+)\s+(=|->)\s+(\S+)$", l) for l in tb.getvalue().splitlines()]
        pairs_out = [(mt.group(1), mt.group(3)) for mt in pairs_out if mt]
        newonly = [t for t in re.findall(r"no old tag: (.*)", tb.getvalue())[0].split(", ") if t]
        in_exp = lambda old, new: new in tg and (old in tg[new]["was"] or old in [w["tag"] for w in tg[new]["was_templates"]]
                                                 or old in tg[new]["was_family"])
        exp_res.append((bool(pairs_out or newonly) and all(n in tg for n in newonly)
                        and all(in_exp(o, n) for o, n in pairs_out if n in tg and "<" not in n),
                        "every tag and old tag `--tags` prints is in the export"))
        withold = next(((t, v["was"][0]) for t, v in tg.items() if v["was"] and "<" not in t and not v["template"]), None)
        if withold:
            t0, o0 = withold
            e1 = export_card(ex_m, literals={o0}, srcs={})["tags"][t0]
            e2 = export_card(ex_m, literals={t0}, srcs={})["tags"][t0]
            e3 = export_card(ex_m, literals=set(), srcs={})["tags"][t0]
            exp_res.append((not e1["drawn"] and e1["drawn_as"] == o0 and e2["drawn"] and e2["drawn_as"] == t0
                            and not e3["drawn"] and e3["drawn_as"] is None,
                            "a tag renamed in the Kotlin is `drawn: false` with `drawn_as` the old tag, or null"))
        else:
            exp_res.append((False, "CSD-070 has a tag with an old tag to plant a rename on"))
        cm = Model("CSD-000", copy.deepcopy(clean), reg)
        cm.instances = [{"id": "cls", "primitive": "Choice", "var": "mode", "was": ["mode_alert", "mode_enforce", "mode_fam_$x"]}]
        cm.domain["mode"] = ["alert_only", "enforce"]
        ct = export_card(cm, literals=set(), srcs={})["tags"]
        a = next(v for t, v in ct.items() if t.endswith(".alert_only"))
        exp_res.append((a["option"] == "alert_only" and a["was"] == ["mode_alert"] and a["was_family"] == ["mode_fam_$x"]
                        and all(v["key"] == "option" for v in ct.values()),
                        "a Choice option carries its option and only its own old tag"))
        exp_res.append((tag_pattern("row_a.<k>") == r"row_a\..+" and tag_pattern("btn_${a.b}_x") == r"btn_.+_x",
                        "a tag with `$` or `<key>` gets a regex pattern"))
        em = Model("CSD-000", copy.deepcopy(clean), reg)
        em.instances = []
        try:
            export_card(em, literals=set(), srcs={})
            empty_ok = False
        except CardError as e:
            empty_ok = "empty card" in str(e)
        exp_res.append((empty_ok, "a gated card that derives no tag is refused, not exported empty"))
        mk = lambda: {"tags": {"btn_x": {"cards": ["?"]}}}
        bad_pair = cross_card({"CSD-001": mk(), "CSD-002": mk()}, {})
        two = {"CSD-001": mk(), "CSD-002": mk()}
        ok_pair = cross_card(two, {"CSD-001": {"CSD-002"}, "CSD-002": {"CSD-001"}})
        one_way = cross_card({"CSD-001": mk(), "CSD-002": mk()}, {"CSD-001": {"CSD-002"}})
        exp_res.append((len(bad_pair) == 2 and not ok_pair and two["CSD-001"]["tags"]["btn_x"]["cards"] == ["CSD-001", "CSD-002"]
                        and "btn_x" not in two["CSD-002"]["tags"] and len(one_way) == 2,
                        "a tag two cards claim is refused unless both list each other under Pairs with"))
        sp = tmpd / "sp"
        sp.mkdir()
        (sp / "CSD-999-x.md").write_text("# x\n```yaml csd:inputz\ncontext: []\n```\n```yaml csd:input\n```\n", encoding="utf-8")
        with contextlib.redirect_stdout(io.StringIO()) as sb:
            rc = export(sp / "o.json", cards_dir=sp, reg=reg)
        exp_res.append((rc == 1 and "CSD-999" in sb.getvalue(), "a misspelled csd:inputs fence fails the export"))
        pin = tmpd / "PIN.tsv"
        pin.write_text("repo\tx\ncommit\t" + "0" * 40 + "\nfile\tui_primitives.json\t" + "0" * 64 + "\tp\n", encoding="utf-8")
        exp_res.append((bool(check_registry_pin(REGISTRY, pin)), "a registry that is not the pinned copy is refused"))
    um_dir = Path(tempfile.mkdtemp())
    um = um_dir / "CSD-999-x.md"

    def um_card(member: str, comment: str = "", gaps: str = "") -> None:
        um.write_text("```yaml csd:inputs\nreads:\n  res:\n    carries:\n" + (f"      # {comment}\n" if comment else "")
                      + f"      {member}\n```\n" + (f"```yaml csd:code_gaps\n{gaps}```\n" if gaps else ""))

    def um_red(**kw) -> bool:
        um_card(**kw)
        return bool(unmounted_outcome_problems(um, strict=True))

    refused = "kind: {type: enum, values: [none, refused]}"
    keyed = "kind: {type: enum, values: [none, refused], keyed_on: reason_id}"
    exp_res.append((um_red(member=refused, comment="`refused` includes a node that does not mount the route."), "a refused that includes an unmounted route is refused"))
    exp_res.append((um_red(member=refused, comment="`refused` also covers a 404 with no reason id."), "a refused that covers a bare 404 is refused"))
    exp_res.append((not um_red(member=keyed, comment="`refused` is a non-2xx keyed on a reason id; a bare 404 is `not_here`."), "a refused keyed on a reason id stays green (404 named, not admitted)"))
    exp_res.append((not um_red(member=keyed, comment="refused: a non-2xx with a reason id, or a status other than a bare 404."), "prose that mentions 404 without admitting it is judged by structure, green"))
    nh = "kind: {type: enum, values: [loaded, refused, not_here]}"
    exp_res.append((um_red(member=nh, comment="the host has no such route."), "not_here with neither a gap nor served_by is refused"))
    exp_res.append((um_red(member="kind: {type: enum, values: [loaded, refused, NOT_SERVED]}", comment="404s here."), "NOT_SERVED with neither is refused, whatever the prose says"))
    exp_res.append((not um_red(member=nh[:-1] + ", served_by: agent@2, keyed_on: reason_id}"), "not_here with served_by is green"))
    exp_res.append((not um_red(member="age_result: {type: enum, values: [none, not_served]}",
                               gaps="- id: age\n  card: 'x'\n  code: 'age_result is not_served'\n  where: a\n  open_while: b\n"),
                    "not_served backed by a code gap naming the member is green"))
    exp_res.append((um_red(member=refused, comment="`refused` is keyed on a reason id (the node's reason_id)."), "a comment saying reason id, with no keyed_on, is red (prose is not the form)"))
    exp_res.append((not um_red(member="kind: {type: enum, values: [none, refused], keyed_on: error}"), "keyed_on: error (the member that carries the id) is green"))
    exp_res.append((um_red(member="kind: {type: enum, values: [none, refused], keyed_on: }"), "keyed_on with no value is red"))
    exp_res.append((um_red(member="kind: {type: enum, values: [none, refused], keyed_on: the exception text}"), "keyed_on naming prose, not a member, is red"))
    exp_res.append((um_red(member=refused, comment="How it ended."), "a refused with no word of a reason id is refused (unkeyed)"))
    exp_res.append((not um_red(member="kind: {type: enum, values: [none, refused], keyed_on: reason_id}"), "keyed_on: reason_id on the member is green"))
    exp_res.append((um_red(member="kind: {type: enum,\n        values: [none, refused]}", comment="How it ended."), "a refused in a MULTI-LINE flow mapping is read, and refused (unkeyed)"))
    exp_res.append((not um_red(member="kind: {type: enum,\n        values: [none, refused],\n        keyed_on: reason_id}"), "a multi-line flow mapping that is keyed is green"))
    exp_res.append((um_red(member="kind:\n        type: enum\n        values: [none, refused]"), "a block-style enum is refused loudly, never skipped"))
    exp_res.append((um_red(member="kind: {type: enum,\n        values: [none, refused]", comment="reason id"), "an unclosed flow mapping is refused loudly"))
    def bool_card(carry: str, guard: str, gaps: str = "") -> None:
        um.write_text("```yaml csd:inputs\nreads:\n  contacts:\n    carries:\n      refused: {type: bool}\n      "
                      f"{carry}\n```\n```yaml csd:view\ninstances:\n  - {{id: x, primitive: FieldRow, present: \"{guard}\"}}\n```\n"
                      + (f"```yaml csd:code_gaps\n{gaps}```\n" if gaps else ""))

    def bool_red(*a, **k) -> bool:
        bool_card(*a, **k)
        return bool(unmounted_outcome_problems(um, strict=True))

    G = "contacts = ok and not contacts.mounted"
    exp_res.append((bool_red("mounted: {type: bool}", G), "an unclassified carried bool that gates a state under `R = ok` is refused (the `mounted` hole)"))
    exp_res.append((not bool_red("any: {type: bool}", "contacts = ok and not contacts.other"[:0] + "contacts = ok"), "a carried bool no guard uses is not flagged"))
    exp_res.append((not bool_red("any: {type: bool, facet: data}", "contacts = ok and not contacts.any"), "`facet: data` on a property of the list is green"))
    exp_res.append((bool_red("mounted: {type: bool, absent_route: true}", G), "absent_route with no served_by and no gap is refused"))
    exp_res.append((not bool_red("mounted: {type: bool, absent_route: true, served_by: agent}", G), "absent_route + served_by is green"))
    exp_res.append((not bool_red("mounted: {type: bool, absent_route: true}", G,
                                 gaps="- id: contacts-mounted\n  card: 'x'\n  code: 'the route is expected'\n  where: a\n  open_while: b\n"),
                    "absent_route backed by a code gap naming the member is green"))
    exp_res.append((not bool_red("mounted: {type: bool, facet: data}", "contacts = ok and not contacts.refused and contacts.mounted"),
                    "a `facet: data` bool beside a NEGATED `not contacts.refused` is green (the populated state)"))
    exp_res.append((bool_red("mounted: {type: bool, facet: data}", "contacts = ok and contacts.mounted and contacts.refused"),
                    "a `facet: data` bool that gates the read's `refused` is refused (it is a route-absent flag)"))
    exp_res.append((not bool_red("mounted: {type: bool, absent_route: true, served_by: agent}", "contacts = ok and contacts.mounted and contacts.refused"),
                    "the same guard with the bool declared absent_route and backed is green"))
    um.write_text("```yaml csd:code_gaps\n- id: age\n  card: 'x'\n  code: 'the route is not mounted; refused includes a bare 404'\n```\n", encoding="utf-8")
    exp_res.append((not unmounted_outcome_problems(um, strict=True), "the same words inside csd:code_gaps are the declared gap, green"))
    # Composition: a wizard hands off to the shared completion card; both sides declare the interface.
    def comp(mut=None):
        band = {"type": "enum", "values": ["adult", "other"]}
        ann = {"type": "enum", "values": ["unanswered", "on", "off"]}
        blocks = {
            "CSD-901": {"inputs": {"local": {"band": dict(band), "announce": dict(ann)},
                                   "hands_off": {"card": "CSD-903", "context": {"mode": "agent"}, "passes": ["band", "announce"]}},
                        "view": {"instances": [{"id": "ask", "primitive": "Choice", "var": "announce"}, {"id": "cost", "primitive": "FieldRow"}]}},
            "CSD-902": {"inputs": {"local": {"band": dict(band), "announce": dict(ann)},
                                   "hands_off": {"card": "CSD-903", "context": {"mode": "node"}, "passes": ["band", "announce"]}},
                        "view": {"instances": []}},
            "CSD-903": {"inputs": {"local": {"band": dict(band), "announce": dict(ann)}, "takes": ["band", "announce"],
                                   "cited_by": {"CSD-901": {"mode": "agent"}, "CSD-902": {"mode": "node"}},
                                   "writes": {"announce_w": {"confirm": "held", "confirmed_at": {
                                       "card": "CSD-901", "instance": "ask", "local": "announce", "cost": "cost",
                                       "after": {"local": "band", "value": "adult"}, "ruling": "r"}}}}},
        }
        if mut:
            mut(blocks)
        return composition_problems(blocks, reg)

    exp_res.append((not comp(), "a wizard pair handing off to one completion card, interface agreed, is clean"))
    exp_res.append((bool(comp(lambda b: b["CSD-901"]["inputs"]["hands_off"].update({"passes": ["band"]}))), "a hand-off that passes less than the chain takes is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-901"]["inputs"]["hands_off"].update({"context": {"mode": "node"}}))), "a hand-off context the chain does not cite is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-903"]["inputs"]["cited_by"].pop("CSD-902"))), "a hand-off to a chain that does not cite the card back is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-903"]["inputs"]["cited_by"].update({"CSD-999": {"mode": "node"}}))), "a chain citing a card that does not hand off is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-902"]["inputs"]["local"]["band"].update({"values": ["adult"]}))), "a passed local with other values than the chain's is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-901"]["inputs"]["hands_off"].update({"context": {"mode": "mars"}}))), "a context value that is not the registry's is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-901"]["inputs"]["hands_off"].update({"card": "CSD-777"}))), "a hand-off to a card that is not gated is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-903"]["inputs"]["writes"]["announce_w"]["confirmed_at"].update({"cost": "no_such"}))), "a held write whose cost is not on the asking card is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-903"]["inputs"]["writes"]["announce_w"]["confirmed_at"].update({"local": "band"}))), "a held write whose local the asking card does not pass-and-bind is refused"))
    exp_res.append((bool(comp(lambda b: b["CSD-901"]["inputs"]["local"]["announce"].update({"init": "on"}))), "a preselected question on the asking card with no ruling is refused"))
    exp_res.append((not comp(lambda b: (b["CSD-901"]["inputs"]["local"]["announce"].update({"init": "on"}),
                                         b["CSD-903"]["inputs"]["writes"]["announce_w"]["confirmed_at"].update(
                                             {"preselected": {"ruling": "Eric", "off_text": "cost"}}))), "...and with a ruling and its off text it is clean"))
    # takes: a handed-over local starts free, so a row shown only for one of its values is reachable; it is no binder gap (L12).
    def takes_card(takes):
        inp = {"local": {"flag": {"type": "bool"}}}
        if takes:
            inp["takes"] = list(takes)
        return {"inputs": inp,
                "view": {"flow": "selftest_t", "instances": [{"id": "on_row", "primitive": "FieldRow", "present": "flag"}]},
                "acts": {"acts": []}}

    def takes_never(takes):
        tm = Model("CSD-000", takes_card(takes), reg)
        tex = Explorer(tm)
        tex.explore()
        return [x for x in tex.unreachable() if "never present" in x]

    exp_res.append((bool(takes_never([])), "a local nothing sets starts at its default, so a row shown only for another value is never present"))
    exp_res.append((not takes_never(["flag"]), "the same local listed in `takes` starts free and the row is reached"))
    try:
        Model("CSD-000", takes_card(["no_such"]), reg)
        takes_bad = False
    except CardError:
        takes_bad = True
    exp_res.append((takes_bad, "`takes` naming something that is not a local is refused"))
    def takes_send(takes):
        bl = ping_card()
        bl["view"]["instances"] = [i for i in bl["view"]["instances"] if i["id"] != "body"]
        if takes:
            bl["inputs"]["takes"] = ["body"]
        sm = Model("CSD-000", bl, reg)
        sx = Explorer(sm)
        sx.explore()
        return [v for v in sx.violations if v.startswith("L12")]

    exp_res.append((bool(takes_send(False)), "a write sending a local no instance draws is an L12 gap"))
    exp_res.append((not takes_send(True), "the same local listed in `takes` is drawn on the wizard, so it is no gap here"))
    def both(b):                      # CSD-902 runs on both builds: the chain cites it twice, it hands off its own mode through
        b["CSD-902"]["inputs"]["context"] = ["mode"]
        b["CSD-902"]["inputs"]["hands_off"]["context"] = {"mode": "mode"}
        b["CSD-903"]["inputs"]["cited_by"]["CSD-902"] = [{"mode": "node"}, {"mode": "agent"}]
    exp_res.append((not comp(both), "a wizard cited at a LIST of valuations, handing its own mode through, is clean"))
    def both_short(b):
        both(b)
        b["CSD-903"]["inputs"]["cited_by"]["CSD-902"] = [{"mode": "node"}]
    exp_res.append((bool(comp(both_short)), "a pass-through hand-off the chain cites for fewer values than the wizard has is refused"))
    def both_list(b):
        both(b)
        b["CSD-902"]["inputs"]["hands_off"]["context"] = [{"mode": "node"}]
    exp_res.append((bool(comp(both_list)), "a hand-off list that is not the chain's list is refused"))
    def both_nokey(b):
        both(b)
        b["CSD-902"]["inputs"]["context"] = []
    exp_res.append((bool(comp(both_nokey)), "a pass-through of a context key the wizard does not have is refused"))
    # answer kinds: a write that declares `answers:` takes one on_ok branch per kind; each kind is a state and a case.
    def kinds_card(mut=None):
        kb = copy.deepcopy(mini)
        kb["inputs"]["local"]["got"] = {"type": "enum", "values": ["none", "user", "node"]}
        kb["inputs"]["writes"]["post"]["answers"] = ["user", "node"]
        kb["view"]["instances"] += [{"id": "got_user", "primitive": "FieldRow", "present": "got = user"},
                                    {"id": "got_node", "primitive": "FieldRow", "present": "got = node"}]
        for a_ in kb["acts"]["acts"]:
            if a_["id"] == "post":
                a_["effect"] = [{"issue": "post", "on_ok": {"user": [{"set": {"got": "user"}}], "node": [{"set": {"got": "node"}}]}}]
        if mut:
            mut(kb)
        return kb

    def kinds_run(mut=None):
        try:
            km = Model("CSD-000", kinds_card(mut), reg)
        except CardError as err:
            return None, None, str(err)
        kx = Explorer(km)
        kx.explore()
        return km, kx, ""

    km_, kx_, _ = kinds_run()
    kcases = [c["id"] for c in derive_cases(km_)] if km_ else []
    exp_res.append((bool(kx_) and not [x for x in kx_.unreachable() if "never present" in x],
                    "a write with answer kinds: each kind's branch is reachable (a row drawn for each kind is seen)"))
    exp_res.append(("CSD-000 post=done:user" in kcases and "CSD-000 post=done:node" in kcases and "CSD-000 post=done" not in kcases,
                    "a write with answer kinds has one `done:<kind>` case per kind in place of `done`"))
    def drop_kind(kb):
        kb["acts"]["acts"][0]["effect"][0]["on_ok"].pop("node")
    exp_res.append((kinds_run(drop_kind)[0] is None, "an `on_ok` mapping that leaves a declared kind out is refused"))
    def list_ok(kb):
        kb["acts"]["acts"][0]["effect"][0]["on_ok"] = [{"set": {"got": "user"}}]
    exp_res.append((kinds_run(list_ok)[0] is None, "a write that declares kinds and an `on_ok` that is a plain list is refused"))
    def no_answers(kb):
        kb["inputs"]["writes"]["post"].pop("answers")
    exp_res.append((kinds_run(no_answers)[0] is None, "an `on_ok` mapping on a write that declares no `answers:` is refused"))
    def extra_kind(kb):
        kb["acts"]["acts"][0]["effect"][0]["on_ok"]["ghost"] = []
    exp_res.append((kinds_run(extra_kind)[0] is None, "an `on_ok` entry for a kind the write does not declare is refused"))
    # dead ends: a reachable state with nothing left to do, no leaving Action, and no `terminal:` match is counted.
    def dead_card(mut=None):
        db = {"inputs": {"local": {"step": {"type": "enum", "values": ["a", "b"]}}},
              "view": {"flow": "selftest_d", "instances": [{"id": "row_b", "primitive": "FieldRow", "present": "step = b"}]},
              "acts": {"acts": [{"id": "go", "present": "step = a", "effect": [{"set": {"step": "b"}}]}]}}
        if mut:
            mut(db)
        dm = Model("CSD-000", db, reg)
        dx = Explorer(dm)
        dx.explore()
        return dx.dead_count

    def terminal_b(db):
        db["inputs"]["terminal"] = "step = b"
        db["inputs"]["terminal_why"] = "CSD-000 section 2: the card ends at b"
    def bare_terminal(db):
        db["inputs"]["terminal"] = "step = b"
        dm_ = Model("CSD-000", db, reg)
        raise _Bare(any("terminal_why" in x for x in dm_.problems))

    class _Bare(Exception):
        pass

    def leave_b(db):
        db["acts"]["acts"].append({"id": "done", "present": "step = b", "effect": [{"leave": True}]})
    exp_res.append((dead_card() == 1, "a state with no act that changes anything, no leaving Action and no `terminal:` is a dead end"))
    exp_res.append((dead_card(terminal_b) == 0, "...a `terminal:` guard that matches it makes it a declared end"))
    exp_res.append((dead_card(leave_b) == 0, "...and a present Action that leaves does too"))
    try:
        dead_card(bare_terminal)
        bare_refused_ = False
    except _Bare as b_:
        bare_refused_ = bool(b_.args[0])
    exp_res.append((bare_refused_, "a `terminal:` with no `terminal_why:` naming the card line is refused"))
    import tempfile as _tf
    mod_ = sys.modules[__name__]
    kept_db = mod_.DEAD_ENDS_BASELINE
    with _tf.TemporaryDirectory() as td_:
        mod_.DEAD_ENDS_BASELINE = Path(td_) / "d.json"
        mod_.DEAD_ENDS_BASELINE.write_text('{"CSD-000": 1}', encoding="utf-8")
        try:
            exp_res.append((not dead_end_problems({"CSD-000": 1}, {}, False), "a dead-end count equal to the baseline is green"))
            exp_res.append((bool(dead_end_problems({"CSD-000": 2}, {"CSD-000": "x=y"}, False)), "a card with MORE dead ends than the baseline records is refused"))
            exp_res.append((bool(dead_end_problems({"CSD-000": 0}, {}, False)), "a card with FEWER than recorded is refused until the baseline is re-recorded"))
            exp_res.append((bool(dead_end_problems({"CSD-999": 1}, {}, False)), "a card the baseline does not list may have none"))
        finally:
            mod_.DEAD_ENDS_BASELINE = kept_db
    # `via: none` + `gap:`: a read the client never makes, tied to the open gap that says it should.
    def via_none(read_extra=None, gaps=({"id": "g"},), write_via=None):
        vb = {"inputs": {"local": {"x": {"type": "bool"}},
                         "reads": {"seen": {"via": "none", "gap": "g", "of": [], **(read_extra or {})}}},
              "view": {"flow": "selftest_v", "instances": [{"id": "row", "primitive": "FieldRow", "present": "seen = ok"}]},
              "acts": {"acts": []}, "code_gaps": list(gaps)}
        if write_via:
            vb["inputs"]["writes"] = {"w": {"via": write_via, "sends": [], "confirm": False, "row": None}}
        try:
            vm = Model("CSD-000", vb, reg)
        except CardError as err:
            return [str(err)]
        return [x for x in vm.problems if "via" in x or "gap" in x]

    exp_res.append((not via_none(), "a read with `via: none` and the open gap it names is clean"))
    exp_res.append((bool(via_none({"gap": None})), "`via: none` with no `gap:` is refused"))
    exp_res.append((bool(via_none(gaps=({"id": "other"},))), "`via: none` whose gap is no longer in csd:code_gaps is refused (the gap closed)"))
    exp_res.append((bool(via_none({"via": "local"})), "a read that has a `via:` and still names a `gap:` is refused"))
    exp_res.append((bool(via_none(write_via="none")), "a WRITE with `via: none` is refused"))
    # L6, registry draft 7: no write without a row is confirmed unless it cannot be undone or is a stop placed so.
    def rowless(card_id, wname, confirm=True, row=None, way_back=None, tag="rowless_undoable_confirmed", **extra):
        wr = {"sends": [], "row": row, "confirm": confirm, **extra}
        if way_back is not None:
            wr["way_back"] = way_back
        rb = {"inputs": {"local": {"x": {"type": "bool"}},
                         "writes": {wname: wr}},
              "view": {"flow": "selftest_r", "instances": []}, "acts": {"acts": []}}
        try:
            rm = Model(card_id, rb, reg)
        except CardError as err:
            return [str(err)]
        return [x for x in rm.problems if tag in x]

    exp_res.append((bool(rowless("CSD-000", "act")), "a confirmed write with `row: null` that is not a stop is refused"))
    exp_res.append((bool(rowless("CSD-145", "stop")),
                    "CSD-145's `stop` named alone is no exception any more (CC 85eadc1df): without `reach:` it is refused"))
    exp_res.append((not rowless("CSD-000", "act", confirm=False), "a rowless write that takes one step is green"))
    for mode in ("step", "held"):
        exp_res.append((bool(rowless("CSD-000", "act", confirm=mode)),
                        f"a rowless undoable write confirmed by `{mode}` is refused too (no mode)"))
    # Stops (`reach:`): an undoable stop is confirmed on a landing surface and one step when navigated to.
    nav, land, harm = "navigated_stop_confirmed", "landing_stop_unconfirmed", "harmful_delay_stop_confirmed"
    exp_res.append((not rowless("CSD-145", "stop", reach="landing", tag="L6"),
                    "a landing stop that can be undone, confirmed (CSD-145's `stop`), is green"))
    exp_res.append((bool(rowless("CSD-000", "act", reach="navigated", tag=nav)),
                    "a navigated stop that can be undone and is confirmed is refused (navigated_stop_confirmed)"))
    exp_res.append((not rowless("CSD-000", "act", confirm=False, reach="navigated", tag="L6"),
                    "a navigated stop that can be undone, in one step, is green"))
    exp_res.append((bool(rowless("CSD-000", "act", confirm=False, reach="landing", tag=land)),
                    "a landing stop that can be undone, in one step, is refused (landing_stop_unconfirmed)"))
    exp_res.append((bool(rowless("CSD-000", "act", reach="landing", delay_harms=True, tag=harm)),
                    "a stop whose delay can harm, confirmed, is refused (harmful_delay_stop_confirmed)"))
    exp_res.append((not rowless("CSD-000", "act", confirm=False, reach="landing", delay_harms=True, tag="L6"),
                    "a stop whose delay can harm, in one step, is green wherever it is drawn"))
    exp_res.append((bool(rowless("CSD-000", "act", confirm=False, reach="navigated", way_back="none",
                                 tag="rowless_irreversible_unconfirmed")),
                    "a stop that cannot be undone, in one step, is refused"))
    exp_res.append((bool(rowless("CSD-000", "act", reach="nearby", tag="reach")), "a `reach:` that is not landing or navigated is refused"))
    exp_res.append((bool(rowless("CSD-000", "act", delay_harms=True, tag="only a stop")), "`delay_harms:` on a write that is not a stop is refused"))
    # CC's two-sided ruling: a rowless write that cannot be undone is confirmed; one that can be undone is not.
    irr, way = "rowless_irreversible_unconfirmed", "rowless_way_back_on_row"
    exp_res.append((not rowless("CSD-000", "act", way_back="none", tag="rowless_"),
                    "`row: null` + `way_back: none` + `confirm: true` is green (an erasure of the person's own data)"))
    exp_res.append((bool(rowless("CSD-000", "act", confirm=False, way_back="none", tag=irr)),
                    "`row: null` + `way_back: none` taking one step is refused (rowless_irreversible_unconfirmed)"))
    exp_res.append((bool(rowless("CSD-000", "act", way_back=None)),
                    "`row: null` + `confirm: true` with no `way_back` is still refused (rowless_undoable_confirmed)"))
    exp_res.append((bool(rowless("CSD-000", "act", confirm=False,
                                 row={"family": "consent:replication:{version}", "verb": "withdraw", "scope": "federation"},
                                 way_back="none", tag=way)),
                    "`way_back` on a write that signs a row is refused (the cell decides there)"))
    exp_res.append((bool(rowless("CSD-000", "act", way_back="maybe", tag="only value is `none`")),
                    "a `way_back` that is not `none` is refused"))
    import tempfile as _tf
    mod_ = sys.modules[__name__]
    kept_rb = mod_.ROWLESS_BASELINE
    with _tf.TemporaryDirectory() as td2_:
        mod_.ROWLESS_BASELINE = Path(td2_) / "r.json"
        mod_.ROWLESS_BASELINE.write_text('{"CSD-000": {"act": "local row, no family; with CC"}}', encoding="utf-8")
        try:
            exp_res.append((not rowless("CSD-000", "act"), "a recorded rowless confirm (baseline entry with its reason) is green"))
            exp_res.append((bool(rowless("CSD-000", "other")), "...another write on the same card is not covered by it"))
            rb = {"inputs": {"local": {"x": {"type": "bool"}}, "writes": {"act": {"sends": [], "row": None, "confirm": True}}},
                  "view": {"flow": "selftest_r", "instances": []}, "acts": {"acts": []}}
            rb2 = {"inputs": {"local": {"x": {"type": "bool"}}, "writes": {"act": {"sends": [], "row": None, "confirm": False}}},
                   "view": {"flow": "selftest_r", "instances": []}, "acts": {"acts": []}}
            exp_res.append((not rowless_stale([Model("CSD-000", rb, reg)]), "a recorded entry that is still true is not stale"))
            exp_res.append((bool(rowless_stale([Model("CSD-000", rb2, reg)])), "a recorded entry whose write no longer is a rowless confirm is stale"))
        finally:
            mod_.ROWLESS_BASELINE = kept_rb

    cm = copy.deepcopy(mini)
    base_n = len(derive_cases(Model("CSD-000", copy.deepcopy(mini), reg)))
    cm["inputs"]["cited_by"] = {"CSD-901": {"mode": "agent"}, "CSD-902": {"mode": "node"}}
    cc_ = derive_cases(Model("CSD-000", cm, reg))
    exp_res.append((len(cc_) == 2 * base_n and any(c["id"].endswith("@CSD-901(mode=agent)") and c["for_card"] == "CSD-901" for c in cc_)
                    and any(c["id"].endswith("@CSD-902(mode=node)") for c in cc_), "a chain card's cases are emitted once per citing card, the context in the id"))
    cm2 = copy.deepcopy(mini)
    cm2["inputs"]["cited_by"] = {"CSD-902": [{"mode": "node"}, {"mode": "agent"}]}
    ids2 = [c["id"] for c in derive_cases(Model("CSD-000", cm2, reg))]
    exp_res.append((len(ids2) == 2 * base_n and any(i.endswith("@CSD-902(mode=node)") for i in ids2)
                    and any(i.endswith("@CSD-902(mode=agent)") for i in ids2), "a chain citing one wizard at two valuations emits its cases once per valuation"))
    exp_bad = sum(1 for ok, _ in exp_res if not ok)
    for ok, what in exp_res:
        print(f"[{'ok' if ok else 'FAILED'}] export: {what}")
    bad += exp_bad
    for law, what, got in extra:
        got = [p for p in got if p.startswith(law)]
        bad += 0 if got else 1
        print(f"[{'red' if got else 'STAYED GREEN'}] {law}: {what}")
        if got:
            print(f"        {got[0].splitlines()[0]}")
    refused = (1 if got_exit else 0) + (1 if got_mini else 0) + (2 if got_list else 0) + (1 if got_via else 0) + (1 if got_why else 0) + (0 if outcome_green else 1) + collapse_refused + facet_refused + helper_refused + exp_bad + d8_refused
    total = len(planted) + len(draft4) + len(draft6) + len(extra)
    red = total - (bad - refused)
    print(f"export self-test: {len(exp_res) - exp_bad}/{len(exp_res)} cases held")
    print(f"self-test: {red}/{total} planted defects went red; "
          f"{accepted - refused}/{accepted} permitted one-step writes were accepted")
    return 1 if bad else 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("card", nargs="?", help="one card file; default is every CSD/5 card")
    ap.add_argument("--tags", metavar="CSD-NNN", help="print old tag -> derived tag for one card")
    ap.add_argument("--unclaimed", metavar="CSD-NNN", help="print, per Kotlin file the card names, each tag no card accounts for, with file:line")
    ap.add_argument("--parts", metavar="CSD-NNN", help="derive the independent parts of one card and print the `csd:parts` block")
    ap.add_argument("--where", metavar="CSD-NNN", help="explore one card once and print how much each group of inputs multiplies its states")
    ap.add_argument("--write-tla", action="store_true")
    ap.add_argument("--write-baseline", action="store_true")
    ap.add_argument("--debts", action="store_true", help="with --write-baseline: also re-record `undrawn_reasons` (L5)")
    ap.add_argument("--cases", metavar="OUT.json", help="write one case per (member, outcome) every gated card declares")
    ap.add_argument("--cases-check", action="store_true", help="fail when packaging/csd5/cases.json is not what the cards generate")
    ap.add_argument("--export", metavar="OUT.json", help="write every gated card's derived tags, for the QA runner")
    ap.add_argument("--allow-failing", action="store_true", help="with --export: write even when a card fails the gate, recording it under `failing`")
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--strict-outcomes", action="store_true", help="ignore packaging/csd5/unmounted_outcomes_baseline.json")
    ap.add_argument("--tlc", metavar="JAR", help="tla2tools.jar: also run TLC on each committed module")
    ap.add_argument("--vendor", metavar="COMMIT", help="re-pin the registry from a pushed CIRISConstitution commit")
    args = ap.parse_args()
    if args.vendor:
        return vendor(args.vendor)
    if args.self_test:
        return self_test(args.tlc)
    if args.cases:
        return write_cases(Path(args.cases))
    if args.cases_check:
        return check_cases()
    if args.export:
        return export(Path(args.export), allow_failing=args.allow_failing)
    if args.tags:
        return show_tags(args.tags)
    if args.unclaimed:
        return show_unclaimed(args.unclaimed)
    if args.parts:
        return show_parts(args.parts)
    if args.where:
        return show_where(args.where)
    return gate(args)


if __name__ == "__main__":
    sys.exit(main())
