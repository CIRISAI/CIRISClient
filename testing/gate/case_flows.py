"""Card cases as runnable tests: the expectation comes from the card and nowhere else.

    python3 -m testing.gate.case_flows --dry CSD-005 CSD-091                 # what derives, and what does not
    python3 -m testing.gate.case_flows --freeze cases.jsonl CSD-005 CSD-008  # the frozen case file + .sha256
    python3 -m testing.gate.case_flows --drive cases.jsonl --obs obs.jsonl \\
        --test-url http://127.0.0.1:9091 --control http://127.0.0.1:4482     # perform and record; no verdict
    python3 -m testing.gate.case_flows --score cases.jsonl --obs obs.jsonl   # verdict per case, with the card line

A case is one member of a card at one outcome (`CSD-005 contacts=failed`). The
list of cases is `packaging/csd5/cases.json` (`check_csd5.py --cases`); this
module does not make a second list, it adds the STATE cases that list does not
carry yet (one per state of a StateBlock: `CSD-005 list=empty`), because "failed
drawn as empty" needs both rows to exist.

For each case this module derives a PLAN or says exactly what the card lacks:

    reach     the card's `csd:surface.screen`, walked with nav_map
    route     the member's `via:` (verb and path), armed on the case proxy
    answer    what the proxy says: `failed` is no answer; `pending` is the node's own
              answer held back; an answered state needs the card to say what the
              node sends for it (`answers:`, proposed; see PROPOSED below)
    trigger   the act that `ask:`s the read, else opening the screen (a StateBlock
              with no `idle` state is asked on open); the act that `issue:`s a write
    expect    every instance whose guard is TRUE in that outcome is drawn;
    forbid    every instance whose guard is FALSE in it is not (the breach: a failed
              read drawn as the empty state)

A case the card does not say enough to run is `underivable`, with the member that
is missing. That list is the card's debt.

PROPOSED members (not in CSD/5 today; read here only from an OVERLAY file under
`testing/gate/case_overlays/`, never from a card, and every case that needed one
says so in its result line):

    reads.<r>.answers.<name>   {status, body, keyed_on, carries: {<carried value>: v}}
    reads.<r>.asked            [open | <act id>]
    writes.<w>.refused         {status, keyed_on, reasons: [ids]}
    local.<x>.example          a value the real node accepts (for a `done` case)

The card parser is `packaging/check_csd5.py`'s (`Model`, `parse_guard`); nothing
here reads a card another way.
"""

from __future__ import annotations

import argparse
import asyncio
import copy
import json
import re
import time
from dataclasses import dataclass, field
from pathlib import Path

from ciris_harness import csd_engine as csd5
from ciris_harness import harness_config as hc

#: Paths from the harness configuration (ciris-harness.json), never from where this file sits. ROOT is the
#: directory the manifest is in: frozen case files name cards and overlays relative to it.
_CFG = hc.current()
ROOT = _CFG.manifest.parent if _CFG.manifest is not None else Path.cwd()
OVERLAYS = _CFG.need("overlays")
CASES_FILE = _CFG.need("cases")
#: Members this prototype proposes. Stripped before the card's Model is built, so the gate's own
#: reading of the card is unchanged by them.
PROPOSED_READ = ("answers", "asked")
PROPOSED_WRITE = ("refused",)
PROPOSED_LOCAL = ("example",)
#: Typed into a text Field when the proxy answers the write itself (the node never reads it).
PLACEHOLDER = "csd-case"
#: Sent as the refusal's words, so "drawn with its reason" can be looked for on screen.
REFUSAL_WORDS = "case-proxy refusal 7f3a"
PENDING_HOLD = 5.0

# reasons a case is underivable, by the member that is missing (the grouping key)
R_CSD5 = "csd:inputs"            # the card is not a CSD/5 card
R_NAV = "reach"                  # no nav path to the card's screen
R_VIA = "via"                    # the member names no route
R_ANSWER = "answers"             # no wire answer is given for this outcome
R_KEYED = "keyed_on"             # a refusal with no id member named
R_TRIGGER = "trigger"            # nothing asks the read / issues the write from a reachable control
R_GIVEN = "given"                # the control is drawn per row; the card names nothing that makes a row
R_EXAMPLE = "example"            # a `done` case needs a value the real node accepts
R_VIEW = "view"                  # nothing drawn is tied to the outcome
R_MEMBER = "member"              # the case names a member this module cannot tie to a route


# ─── guards, three-valued ────────────────────────────────────────────────────

def ev(tree, env: dict):
    """True, False, or None (the card's inputs in `env` do not decide it)."""
    k = tree[0]
    if k == "const":
        return bool(tree[1])
    if k == "not":
        v = ev(tree[1], env)
        return None if v is None else not v
    if k in ("and", "or"):
        a, b = ev(tree[1], env), ev(tree[2], env)
        stop = k == "or"
        if a is stop or b is stop:
            return stop
        return None if a is None or b is None else (not stop)
    if tree[1] not in env:
        return None
    v = env[tree[1]]
    if k == "eq":
        return v == tree[2]
    if k == "ne":
        return v != tree[2]
    return v in tree[2]


def _val(v) -> str:
    return str(v).lower() if isinstance(v, bool) else str(v)


# ─── a card, with what an overlay proposes ───────────────────────────────────

@dataclass
class Card:
    id: str
    path: Path
    text: str
    model: object | None            # check_csd5.Model, or None for a card with no csd:inputs
    blocks: dict
    extras: dict                    # {"reads": {r: {answers, asked}}, "writes": {w: {refused}}, "local": {x: {example}}}
    overlay: Path | None = None
    whole_blocks: bool = False      # the overlay supplied the blocks themselves (a card that is not CSD/5)
    why: str = ""

    @property
    def screen(self) -> str | None:
        return (self.blocks.get("surface") or {}).get("screen")

    def line(self, *needles: str) -> str:
        """`file:line` of the first needle found in the card (else in the overlay), for a failure line."""
        for src, name in ((self.text, self.path.name), (self.overlay.read_text(encoding="utf-8") if self.overlay else "", self.overlay.name if self.overlay else "")):
            for n in needles:
                m = re.search(n, src, re.M)
                if m:
                    return f"{name}:{src.count(chr(10), 0, m.start()) + 1}"
        return self.path.name


def card_path(card_id: str) -> Path:
    hits = _CFG.card_files(card_id)
    if len(hits) != 1:
        raise SystemExit(f"{card_id}: expected one card file, found {len(hits)}")
    return hits[0]


def _merge(a: dict, b: dict) -> dict:
    out = dict(a)
    for k, v in b.items():
        out[k] = _merge(out[k], v) if isinstance(v, dict) and isinstance(out.get(k), dict) else v
    return out


def load_card(card_id: str, overlay: Path | None = None, reg: dict | None = None) -> Card:
    import yaml  # check_csd5's own dependency
    path = card_path(card_id)
    text = path.read_text(encoding="utf-8")
    reg = reg or csd5.load_registry(_CFG.registry)
    try:
        blocks = csd5.read_blocks(path)
    except csd5.CardError as e:
        return Card(card_id, path, text, None, {}, {}, why=str(e))
    whole = False
    if overlay is not None:
        ov = yaml.safe_load(overlay.read_text(encoding="utf-8")) or {}
        if ov.get("blocks"):
            whole = True
            blocks = {**blocks, **ov["blocks"]}
        if ov.get("merge"):
            blocks = _merge(blocks, ov["merge"])
    blocks = copy.deepcopy(blocks)
    extras: dict = {"reads": {}, "writes": {}, "local": {}}
    inputs = blocks.get("inputs") or {}
    for group, keys in (("reads", PROPOSED_READ), ("writes", PROPOSED_WRITE), ("local", PROPOSED_LOCAL)):
        for name, body in (inputs.get(group) or {}).items():
            if isinstance(body, dict):
                got = {k: body.pop(k) for k in keys if k in body}
                if got:
                    extras[group][name] = got
    if "inputs" not in blocks:
        return Card(card_id, path, text, None, blocks, extras, overlay, whole, why="no csd:inputs block: not a CSD/5 card")
    try:
        model = csd5.Model(card_id, blocks, reg)
    except Exception as e:  # noqa: BLE001 — a card that does not load is that card's finding
        return Card(card_id, path, text, None, blocks, extras, overlay, whole, why=f"the card does not load: {str(e).splitlines()[0]}")
    return Card(card_id, path, text, model, blocks, extras, overlay, whole)


# ─── cases ───────────────────────────────────────────────────────────────────

@dataclass(frozen=True)
class Case:
    id: str
    card: str
    member: str
    kind: str        # read | write | state
    outcome: str
    source: str      # cases.json | derive_cases | state


def state_blocks(m) -> list[dict]:
    return [i for i in m.instances if i["primitive"] == "StateBlock" and i.get("of") in m.reads]


def cases_of(card: Card) -> list[Case]:
    if card.model is None:
        return []
    m = card.model
    listed = None
    if CASES_FILE.exists() and not card.whole_blocks:
        doc = json.loads(CASES_FILE.read_text(encoding="utf-8"))
        if card.id in doc.get("counts", {}):
            listed = [c for c in doc["cases"] if c["card"] == card.id]
    src = "cases.json" if listed is not None else "derive_cases"
    if listed is None:
        listed = csd5.derive_cases(m)
    out = [Case(c["id"], card.id, c["member"], c["kind"], c["outcome"], src) for c in listed]
    have = {c.id for c in out}
    for sb in state_blocks(m):
        for st in sb.get("_states", {}):
            # `error` is the read's `failed` case and `idle` is "nothing was asked": neither is a second case
            if st in ("error", "idle"):
                continue
            cid = f"{card.id} {sb['id']}={st}"
            if cid not in have:
                out.append(Case(cid, card.id, sb["id"], "state", st, "state"))
                have.add(cid)
    return out


# ─── plans ───────────────────────────────────────────────────────────────────

@dataclass
class Check:
    """One thing the card says is, or is not, drawn."""
    what: str                 # the instance (and state) as the card names it
    patterns: list[str]       # regexes over test tags; any match is "drawn"
    value: str | None = None  # for a derived StateBlock root: the tag's text must be this state
    where: str = ""           # file:line in the card
    root: str | None = None   # the derived root tag whose text carries `value`

    def tags(self) -> str:
        return " | ".join(p.replace("\\", "").replace(".+", "*") for p in self.patterns)


@dataclass
class Plan:
    case: Case
    screen: str
    verb: str
    path: str
    answer: dict
    trigger: dict                                  # {"click": [tag patterns]} | {"open": True} | {"issue": {...}}
    expect: list[Check] = field(default_factory=list)
    one_of: list[Check] = field(default_factory=list)   # an `ok` read with no carried values: one of these states
    forbid: list[Check] = field(default_factory=list)
    asks: list[tuple[str, str, str]] = field(default_factory=list)   # (read, verb, path) the outcome re-reads
    fills: list[tuple[str, list[str], str]] = field(default_factory=list)   # (local, field tag patterns, text)
    keeps: dict = field(default_factory=dict)      # local -> True (the Field still holds the text) | False (blanked)
    reason: dict | None = None                     # {"id":..., "words":...} that must be on screen
    hold: bool = False                             # the pending case: checked while the answer is held back
    notes: list[str] = field(default_factory=list)
    indistinct: list[str] = field(default_factory=list)

    def key(self) -> str:
        return json.dumps([self.screen, self.verb, self.path, self.answer, self.trigger, [c.what for c in self.expect],
                           [c.what for c in self.forbid]], sort_keys=True, default=str)


@dataclass
class Underivable:
    case: Case
    reason: str      # one of the R_* keys
    missing: str     # the exact member


def _patterns(m, inst, slot: str = "") -> list[str]:
    derived = {s: t for s, t in m.tags(inst)}
    out = []
    if derived.get(slot):
        out.append(derived[slot])
    was = inst.get("was")
    olds = was.get(slot or "root") if isinstance(was, dict) else (was if slot == "" else None)
    if olds:
        out += [olds] if isinstance(olds, str) else list(olds)
    return [csd5.tag_pattern(t) for t in out]


def _state_check(card: Card, sb: dict, st: str) -> Check:
    m = card.model
    root = dict(m.tags(sb))[""]
    was = sb.get("was") if isinstance(sb.get("was"), dict) else {}
    pats = [csd5.tag_pattern(was[st])] if was.get(st) else []
    return Check(f"{sb['id']} in state `{st}`", pats, value=st, root=root,
                 where=card.line(rf"^\s*{re.escape(st)}:\s.*{re.escape(sb.get('of') or '')}", rf"\bid:\s*{re.escape(sb['id'])}\b"))


def _inst_check(card: Card, inst: dict) -> Check:
    return Check(f"{inst['primitive']} {inst['id']}", _patterns(card.model, inst),
                 where=card.line(rf"\bid:\s*{re.escape(inst['id'])}\b"))


def _base_env(m) -> dict:
    return {n: m.init[n] for n in m.slots if m.kind[n] == "local"}


def _view_for(card: Card, env: dict, touched: set[str], before: dict | None = None):
    """(expect, one_of, forbid, indistinct) for the instances whose guards name something in `touched`."""
    m = card.model
    expect, one_of, forbid, indistinct = [], [], [], []
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            states = inst.get("_states", {})
            if not any(csd5.guard_names(g) & touched for g in states.values()):
                continue
            vals = {st: ev(g, env) for st, g in states.items()}
            yes = [st for st, v in vals.items() if v is True]
            maybe = [st for st, v in vals.items() if v is None]
            target = None
            if len(yes) == 1 and not maybe:
                target = _state_check(card, inst, yes[0])
                expect.append(target)
            elif maybe and not yes:
                one_of += [_state_check(card, inst, st) for st in maybe]
            for st, v in vals.items():
                if v is False:
                    chk = _state_check(card, inst, st)
                    same = [t for t in ([target] if target else one_of) if t and set(t.patterns) & set(chk.patterns)]
                    if same and chk.patterns:
                        indistinct.append(f"`{st}` shares its tag ({chk.tags()}) with `{same[0].value}`: this run cannot tell them apart")
                        chk = Check(chk.what, [], value=st, root=chk.root, where=chk.where)
                    forbid.append(chk)
            continue
        g = inst.get("_present")
        if g is None or not (csd5.guard_names(g) & touched):
            continue
        after = ev(g, env)
        prior = ev(g, before) if before is not None else None
        chk = _inst_check(card, inst)
        if not chk.patterns:
            continue
        if after is True or (after is None and prior is False):
            expect.append(chk)
        elif after is False:
            forbid.append(chk)
    return expect, one_of, forbid, indistinct


def _via(body: dict):
    via = (body or {}).get("via")
    if isinstance(via, dict) and via.get("verb") and via.get("path"):
        return str(via["verb"]).upper(), str(via["path"])
    return None


def _direct_effects(m, inst) -> list[dict]:
    return [e for _, effs in m._effects(inst) for e in (effs or []) if isinstance(e, dict)]


def _read_trigger(card: Card, read: str):
    """An act that asks the read from a control always on screen, else opening the screen."""
    m = card.model
    asked = (card.extras["reads"].get(read) or {}).get("asked")
    acts = [i for i in m.instances if i["primitive"] == "Action" and not i.get("per")
            and any(e.get("ask") == read for e in i.get("effect") or [] if isinstance(e, dict))]
    if asked:
        acts = [a for a in acts if a["id"] in asked]
        if "open" in asked and not acts:
            return {"open": True}
    # an act whose own `present:` is undecided at rest is not a trigger this module can count on
    sure = [a for a in acts if ev(a["_present"], _base_env(m)) is True]
    if sure:
        return {"click": _patterns(m, sure[0]), "act": sure[0]["id"]}
    blocks = [sb for sb in state_blocks(m) if sb.get("of") == read]
    if blocks and all("idle" not in sb.get("_states", {}) for sb in blocks):
        return {"open": True}
    return None


def _answer_for_state(card: Card, read: str, sb: dict, st: str):
    """The proposed `answers:` entry whose carried values put the StateBlock in `st`, with its env."""
    m = card.model
    for name, a in ((card.extras["reads"].get(read) or {}).get("answers") or {}).items():
        env = {**_base_env(m), read: "ok", **{f"{read}.{k}": _val(v) for k, v in (a.get("carries") or {}).items()}}
        vals = {s: ev(g, env) for s, g in sb.get("_states", {}).items()}
        if vals.get(st) is True:
            return name, a, env
    return None


def _wire(answer: dict, case: Case):
    """A proposed answer as the proxy's arm document, and the reason it must show (if it is a refusal)."""
    status = int(answer.get("status") or 200)
    body = answer.get("body")
    reason = None
    if answer.get("keyed_on"):
        rid = (answer.get("reasons") or ["csd.case.refused"])[0]
        if ":" in case.outcome:
            rid = case.outcome.split(":", 1)[1]
        body = {answer["keyed_on"]: rid, "detail": REFUSAL_WORDS}
        if answer["keyed_on"] != "error":
            body["error"] = REFUSAL_WORDS
        reason = {"id": rid, "words": REFUSAL_WORDS}
    doc = {"kind": "status", "status": status}
    if body is not None:
        doc["body"] = body
    return doc, reason


def derive(card: Card, case: Case, hops: dict | None = None) -> Plan | Underivable:
    """The plan for one case, or the one member the card lacks. `hops` is nav_map's Screen -> chain."""
    m = card.model
    if m is None:
        return Underivable(case, R_CSD5, card.why)
    screen = card.screen
    if hops is not None and (not screen or screen not in hops):
        return Underivable(case, R_NAV, f"csd:surface.screen `{screen}` has no nav path on this build (a wizard, a leaf, or a screen that needs an argument): the card names no fixture that opens it")

    # ── a read, a state of its StateBlock, or a value it carries ────────────
    read = sb = None
    if case.kind == "state":
        sb = next(i for i in state_blocks(m) if i["id"] == case.member)
        read = sb["of"]
    elif case.kind == "read":
        read = case.member.split(".")[0]
        if read not in m.reads:
            return Underivable(case, R_MEMBER, f"`{case.member}` is not a read of the card")
    if read is not None:
        via = _via(m.reads[read])
        if via is None:
            v = m.reads[read].get("via")
            return Underivable(case, R_VIA, f"reads.{read}.via" + (" is `local`: no route to answer for" if v == "local" else " is missing"))
        if "{" in via[1]:
            return Underivable(case, R_GIVEN, f"reads.{read}.via `{via[1]}` names an object: the card names nothing that makes one exist and opens it. Proposed: a `given:` fixture")
        if via[0] != "GET":
            return Underivable(case, R_TRIGGER, f"reads.{read}.via is a {via[0]}: a read that is a write on the wire has no trigger this module can derive")
        trig = _read_trigger(card, read)
        if trig is None:
            return Underivable(case, R_TRIGGER, f"reads.{read}: no act asks it from a control that is always present, and its StateBlock has an `idle` state (or it has none), so opening the screen does not ask it. Proposed: reads.{read}.asked")
        env = {**_base_env(m)}
        plan = Plan(case, screen or "", via[0], via[1], {}, trig)
        touched = {read} | {s for s in m.slots if s.startswith(read + ".")}
        if case.kind == "read" and "." not in case.member and case.outcome == "failed":
            env[read] = "failed"
            plan.answer = {"kind": "drop"}
        elif case.kind == "read" and "." not in case.member and case.outcome == "ok":
            env[read] = "ok"
            plan.answer = {"kind": "pass"}
        elif case.kind == "state" and csd5.load_registry(_CFG.registry)["states"].get(case.outcome, {}).get("outcome") == "pending":
            env[read] = "pending"
            plan.answer = {"kind": "pass", "delay": PENDING_HOLD}
            plan.hold = True
        else:
            if case.kind == "state":
                got = _answer_for_state(card, read, sb, case.outcome)
                want = f"state `{case.outcome}` of {sb['id']}"
            else:
                carry, val = case.member.split(".", 1)[1], case.outcome.split(":")[0]
                got = next(((n, a, {**_base_env(m), read: "ok", **{f"{read}.{k}": _val(v) for k, v in (a.get("carries") or {}).items()}})
                            for n, a in ((card.extras["reads"].get(read) or {}).get("answers") or {}).items()
                            if _val((a.get("carries") or {}).get(carry)) == val), None)
                want = f"`{case.member}` = `{val}`"
            if got is None:
                return Underivable(case, R_ANSWER, f"reads.{read}.answers: the card does not say what the node sends for {want} (a status, a body, and the carried values it means)")
            name, a, env = got
            if a.get("fixture"):
                return Underivable(case, R_GIVEN, f"reads.{read}.answers.{name} names fixture `{a['fixture']}`, which this prototype does not run")
            if "refused" in name and not a.get("keyed_on"):
                return Underivable(case, R_KEYED, f"reads.{read}.answers.{name}.keyed_on")
            plan.answer, plan.reason = _wire(a, case)
            plan.notes.append(f"answer `{name}`")
        plan.expect, plan.one_of, plan.forbid, plan.indistinct = _view_for(card, env, touched)
        if not plan.expect and not plan.one_of:
            return Underivable(case, R_VIEW, f"csd:view: no instance's guard is decided by `{read}` = `{env.get(read)}` (the outcome is drawn nowhere the card says)")
        return plan

    # ── a write, or the local a write's branch sets ─────────────────────────
    branch_of = {"done": "on_ok", "refused": "on_refused", "failed": "on_fail"}
    outcome = case.outcome.split(":")[0]
    issuers = []   # (instance, where the issue sits: effect | confirm, the issue effect, effects before it)
    for inst in m.instances:
        for key, effs in m._effects(inst):
            for n, e in enumerate(effs or []):
                if isinstance(e, dict) and "issue" in e:
                    issuers.append((inst, key, e, [x for x in effs[:n] if isinstance(x, dict)]))
    if case.member in m.writes or case.member.startswith("write."):
        write = case.member.removeprefix("write.")
        branch = branch_of.get(outcome)
        cands = [i for i in issuers if i[2]["issue"] == write]
    else:
        # `<x>_result = v`: the branch that sets it names the write and the outcome
        pairs = [(i, b) for i in issuers for b in csd5.BRANCHES
                 if any(isinstance(e, dict) and _val((e.get("set") or {}).get(case.member)) == outcome for e in i[2].get(b) or [])]
        named = sorted({(i[2]["issue"], b) for i, b in pairs})
        if not named:
            return Underivable(case, R_MEMBER, f"local `{case.member}` = `{outcome}`: no `issue:` branch sets it, so the card does not say which answer of which write this is")
        if len(named) > 1:
            return Underivable(case, R_MEMBER, f"local `{case.member}` = `{outcome}` is set by {len(named)} branches ({', '.join(f'{w}.{b}' for w, b in named)}): one case id stands for several runs; each is run as its write's own case")
        write, branch = named[0]
        cands = [i for i, _ in pairs]
        outcome = {v: k for k, v in branch_of.items()}[branch]
    if branch is None:
        return Underivable(case, R_MEMBER, f"`{case.member}` = `{outcome}` is not done, refused or failed")
    w = m.writes[write]
    via = _via(w)
    if via is None:
        return Underivable(case, R_VIA, f"writes.{write}.via" + (" is `local`" if w.get("via") == "local" else " is missing"))
    if not cands:
        return Underivable(case, R_TRIGGER, f"csd:acts: nothing issues write `{write}`")
    if "{" in via[1]:
        return Underivable(case, R_GIVEN, f"writes.{write}.via `{via[1]}` names an object: the card names nothing that makes one exist. Proposed: a `given:` fixture")
    free = [i for i in cands if not i[0].get("per")]
    if not free:
        return Underivable(case, R_GIVEN, f"write `{write}` is issued only from `{cands[0][0]['id']}`, drawn per `{cands[0][0].get('per')}`: the card names nothing that makes a `{cands[0][0].get('per')}` exist on a fresh node. Proposed: a `given:` fixture")
    inst, key, issue, pre = free[0]
    trigger: dict = {"issue": write}
    if inst["primitive"] == "ConfirmSheet":
        openers = [a for a in m.instances if a["primitive"] == "Action" and not a.get("per")
                   and any(isinstance(e, dict) and e.get("open") == inst["id"] for e in a.get("effect") or [])]
        if not openers:
            per = [a for a in m.instances if a["primitive"] == "Action" and a.get("per")
                   and any(isinstance(e, dict) and e.get("open") == inst["id"] for e in a.get("effect") or [])]
            if per:
                return Underivable(case, R_GIVEN, f"write `{write}` is sent from sheet `{inst['id']}`, opened only from `{per[0]['id']}`, drawn per `{per[0].get('per')}`: the card names nothing that makes a `{per[0].get('per')}` exist. Proposed: a `given:` fixture")
            return Underivable(case, R_TRIGGER, f"write `{write}` is sent from sheet `{inst['id']}`, which no act opens")
        trigger.update(open=_patterns(m, openers[0]), press=_patterns(m, inst, "confirm"), act=f"{openers[0]['id']} -> {inst['id']}.confirm")
        guard_inst = openers[0]
    else:
        trigger.update(press=_patterns(m, inst), act=inst["id"])
        guard_inst = inst
    env = _base_env(m)
    plan = Plan(case, screen or "", via[0], via[1], {}, trigger)
    for name in w.get("sends") or []:
        loc = m.locals.get(name)
        if loc is None:
            continue   # a context value or a read's value: nothing to type
        fld = next((i for i in m.instances if i["primitive"] in ("Field", "Choice") and i.get("var") == name and not i.get("per")), None)
        if loc["type"] != "text" or fld is None or fld["primitive"] != "Field":
            ex = (card.extras["local"].get(name) or {}).get("example")
            if loc["type"] == "text" or ex is None:
                return Underivable(case, R_EXAMPLE, f"write `{write}` sends `{name}` ({loc['type']}), which this module cannot put a value in: no Field edits it" + ("" if loc["type"] == "text" else f", or no local.{name}.example says which value"))
            continue
        text = PLACEHOLDER
        if outcome == "done":
            ex = (card.extras["local"].get(name) or {}).get("example")
            if ex is None:
                return Underivable(case, R_EXAMPLE, f"local.{name}.example: `{write}` = done is the REAL node's answer, and the card gives no value the node accepts for `{name}`")
            text = str(ex)
        plan.fills.append((name, _patterns(m, fld), text))
        env[name] = "filled"
    # locals the trigger's own guard needs: a control that is not on screen is opened by the act that sets them
    need = csd5.guard_names(guard_inst["_present"]) & set(m.locals)
    plan.trigger["openers"] = [_patterns(m, a) for a in m.instances if a["primitive"] == "Action" and not a.get("per") and a is not guard_inst
                               and ev(a["_present"], _base_env(m)) is True
                               and any(isinstance(e, dict) and (set((e.get("set") or {})) | {e.get("toggle")}) & need for e in a.get("effect") or [])]
    if outcome == "failed":
        plan.answer = {"kind": "drop"}
    elif outcome == "done":
        plan.answer = {"kind": "pass"}
    else:
        ref = (card.extras["writes"].get(write) or {}).get("refused") or {}
        keyed = ref.get("keyed_on")
        if not keyed:
            # the local that holds the refusal: `<write>_result` by name, or whichever local the write's `on_refused`
            # sets (CSD-005 keeps one `result` for three writes, CIRISConstitution#282)
            holds = {case.member, f"{write}_result"} | {k for e in issue.get("on_refused") or [] if isinstance(e, dict)
                                                         for k in (e.get("set") or {})}
            flow = next((f for _, n, p, f, _ in csd5.enum_members(card.text) if n in holds), "")
            k = re.search(r"keyed_on:\s*['\"]?([A-Za-z_]\w*)", flow)
            keyed = k.group(1) if k else None
        if not keyed:
            return Underivable(case, R_KEYED, f"`{write}` = refused: no `keyed_on:` names the member of the node's answer that carries the reason id (on the write, or on the local its `on_refused` sets), so the proxy cannot say no the way the node does")
        if not ref.get("status"):
            return Underivable(case, R_ANSWER, f"writes.{write}.refused.status: the card does not say which status the node refuses `{write}` with")
        plan.answer, plan.reason = _wire({"status": ref["status"], "keyed_on": keyed, "reasons": ref.get("reasons")}, case)
    before = dict(env)
    for e in pre + list(issue.get(branch) or []):
        for k, v in (e.get("set") or {}).items():
            env[k] = _val(v)
        if e.get("toggle"):
            env[e["toggle"]] = "false" if env.get(e["toggle"]) == "true" else "true"
        if e.get("ask") in m.reads and _via(m.reads[e["ask"]]):
            plan.asks.append((e["ask"], *_via(m.reads[e["ask"]])))
        if e.get("leave"):
            plan.notes.append("the branch leaves the screen")
    touched = {k for k in env if env[k] != before.get(k)}
    for name, _, _ in plan.fills:
        plan.keeps[name] = env.get(name) != "blank"
    # the write's own values are in play too: what was typed is `filled` before and after unless the branch blanks it
    plan.expect, plan.one_of, plan.forbid, plan.indistinct = _view_for(card, env, touched, _base_env(m)) if touched else ([], [], [], [])
    if not plan.expect and not plan.forbid and not plan.asks and not plan.keeps:
        return Underivable(case, R_VIEW, f"csd:acts: `{write}` {branch} changes nothing the card draws (effects: {issue.get(branch) or []}): the outcome is drawn nowhere")
    if outcome == "refused" and not plan.expect:
        plan.notes.append("the card ties no instance to the refusal; only the reason's words are looked for")
    return plan


# ─── 1. the frozen case file ─────────────────────────────────────────────────
#
# Three roles, as a Market 4 run has them (RATCHET experiments/claims_registry/m4_battery): a FROZEN case
# file (jsonl, one case per line, its sha256 beside it), a DRIVER that performs a case and records what it
# observed without judging, and a SCORER that reads cases and observations and gives a verdict per case.
# The expectation is frozen before the run: the scorer refuses observations taken against another file.

FORMAT = 1
STABLE_READS = 3          # the driver's reading is taken when this many consecutive /tree readings agree


def _sha(path: Path) -> str:
    import hashlib  # noqa: PLC0415
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _rel(path: Path) -> str:
    try:
        return str(path.resolve().relative_to(ROOT))
    except ValueError:
        return str(path)


def overlay_of(card_id: str, root: Path = OVERLAYS) -> Path | None:
    p = root / f"{card_id}.yaml"
    return p if p.exists() else None


def survey(card_id: str, hops: dict | None, overlay: Path | None = None):
    """[(case, Plan | Underivable)] for one card."""
    card = load_card(card_id, overlay)
    if card.model is None:
        whole = Case(f"{card_id} *", card_id, "*", "card", "*", "card")
        return card, [(whole, Underivable(whole, R_CSD5, card.why))]
    return card, [(c, derive(card, c, hops)) for c in cases_of(card)]


def _drawn_fact(c: Check, expect: str, at_rest_false: bool = False) -> dict:
    f = {"kind": "drawn", "what": c.what, "tags": c.patterns, "expect": expect, "card_line": c.where}
    if c.value is not None:
        f["state"] = {"root": c.root, "value": c.value}
    if at_rest_false:
        f["ruled_out_at_rest"] = True
    return f


def _card_tags(card: Card) -> list[str]:
    """Patterns of every tag the card ties to an outcome (StateBlock states, instances with a `present:`)."""
    m, pats = card.model, set()
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            was = inst.get("was") if isinstance(inst.get("was"), dict) else {}
            pats |= {csd5.tag_pattern(v) for v in was.values() if isinstance(v, str)} | {re.escape(dict(m.tags(inst))[""])}
        elif inst.get("present") is not None and inst["primitive"] != "Action":
            pats |= set(_patterns(m, inst))
    return sorted(pats)


def freeze_case(card: Card, case: Case, r, hops: dict, debt: Underivable | None, build: str) -> dict:
    """One case as it is frozen: who acts, from what pre-state, the acts in order by test tag, what the node is
    armed to answer, and what the card says is observed. Nothing in it is written by hand."""
    doc: dict = {
        "case_id": case.id, "unit_id": card.id, "kind": "card-case", "channel": "ui", "actor": "person",
        "member": case.member, "member_kind": case.kind, "outcome": case.outcome,
        "card": {"file": _rel(card.path), "sha256": _sha(card.path)},
        "overlay": None,
        "source": {"generator": "testing/gate/case_flows.py", "format": FORMAT, "case_list": case.source,
                   "registry_commit": csd5.registry_pin_commit(), "build": build},
    }
    if isinstance(r, Underivable):
        doc.update(derivable=False, underivable={"reason": r.reason, "missing": r.missing})
        return doc
    # an overlay is named only on a case it made runnable: `supplies` is what the card alone still owes
    if card.overlay is not None and (debt is not None or card.whole_blocks):
        doc["overlay"] = {"file": _rel(card.overlay), "sha256": _sha(card.overlay),
                          "supplies": f"[{debt.reason}] {debt.missing}" if debt else "the card's blocks"}
    p: Plan = r
    m = card.model
    chain = list(hops[p.screen])
    other = next((s for s, c in sorted(hops.items()) if s != p.screen and c and c[0].startswith("destination_")
                  and c[0] == chain[0] and c != chain), None)
    probes: list[dict] = []
    trig = p.trigger
    if "issue" in trig:
        first = trig.get("open") or trig["press"]
        if trig.get("openers"):
            probes.append({"id": "reveal", "act": {"do": "ensure", "present": first, "by_clicking": trig["openers"]}})
        for name, pats, text in p.fills:
            probes.append({"id": f"fill-{name}", "act": {"do": "input", "tags": pats, "text": text}})
        if trig.get("open"):
            probes.append({"id": "open", "act": {"do": "click", "tags": trig["open"]}})
        act = {"do": "click", "tags": trig["press"], "card_act": trig["act"]}
    elif trig.get("open"):
        act = {"do": "reopen", "card_act": "open"}
    else:
        act = {"do": "click", "tags": trig["click"], "card_act": trig.get("act")}
    at_rest = _base_env(m)
    by_what = {f"{i['primitive']} {i['id']}": i for i in m.instances}

    def rest_false(c: Check) -> bool:
        inst = by_what.get(c.what)
        return inst is not None and ev(inst["_present"], at_rest) is False

    facts = [_drawn_fact(c, "present") for c in p.expect]
    if p.one_of:
        facts.append({"kind": "one_of", "options": [_drawn_fact(c, "present") for c in p.one_of], "expect": "present",
                      "card_line": p.one_of[0].where})
    facts += [_drawn_fact(c, "absent", rest_false(c)) for c in p.forbid if c.patterns or c.root]
    facts += [{"kind": "request", "what": f"`{read}` is asked again", "verb": verb, "path": path, "expect": "present", "after": "armed"}
              for read, verb, path in p.asks]
    for name, pats, text in p.fills:
        facts.append({"kind": "field", "local": name, "tags": pats, "typed": text, "expect": "kept" if p.keeps.get(name) else "blank",
                      "card_line": card.line(rf"^\s*{re.escape(name)}:")})
    if p.reason:
        facts.append({"kind": "text", "what": "the refusal's reason", "any_of": [p.reason["id"], p.reason["words"]], "expect": "present",
                      "drawn_by": [t for c in p.expect for t in c.patterns]})
    leaves = any("leaves the screen" in n for n in p.notes)
    if not leaves:
        facts.append({"kind": "screen", "expect": p.screen})
    if p.answer.get("kind") == "pass" and not p.hold and "issue" in trig:
        facts.append({"kind": "node_answered", "verb": p.verb, "path": p.path, "expect": "2xx"})
    probes.append({"id": "act", "act": act, "facts": facts})
    doc.update(
        derivable=True,
        setup={"node": "a real node with its owner signed in; nothing armed", "screen": p.screen, "reach": chain,
               "leave_first": {"screen": other, "reach": list(hops[other])} if other else None,
               "locals": {k: v for k, v in sorted(at_rest.items())}},
        armed={"verb": p.verb, "path": p.path, "answer": p.answer, "before": "act"},
        observe="while_held" if p.hold else "settled",
        order="write" if "issue" in trig else "read",
        check={"probes": probes},
        card_tags=_card_tags(card),
        unverified=list(p.indistinct), notes=list(p.notes), same_run_as=None,
    )
    return doc


def _run_key(doc: dict) -> str:
    return json.dumps([doc["setup"], doc["armed"], doc["observe"], doc["check"]], sort_keys=True)


def freeze(card_ids: list[str], hops: dict, build: str, overlays: Path | None = OVERLAYS) -> list[dict]:
    """Every case of every card, derivable or not, in a fixed order: cards as given, cases as the case list has
    them. A case whose run is the same as an earlier one's names it (`same_run_as`) and is not run twice."""
    out: list[dict] = []
    for cid in card_ids:
        alone_card, alone = survey(cid, hops)
        ov = overlay_of(cid, overlays) if overlays else None
        card, rows = survey(cid, hops, ov) if ov else (alone_card, alone)
        owed = {c.id: r for c, r in alone if isinstance(r, Underivable)}
        known = {c.id for c, _ in alone}
        seen: dict[str, str] = {}
        for case, r in rows:
            debt = owed.get(f"{cid} *") or owed.get(case.id)
            if debt is None and case.id not in known:
                debt = Underivable(case, R_ANSWER, "the case exists only with the overlay's members")
            doc = freeze_case(card, case, r, hops, debt, build)
            if doc["derivable"]:
                key = _run_key(doc)
                doc["same_run_as"] = seen.get(key)
                seen.setdefault(key, doc["case_id"])
            out.append(doc)
    ids = [d["case_id"] for d in out]
    if len(set(ids)) != len(ids):
        raise SystemExit("freeze: a case id occurs twice")
    return out


def dumps(doc: dict) -> str:
    return json.dumps(doc, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


def write_frozen(cases: list[dict], out: Path) -> str:
    out.write_text("".join(dumps(c) + "\n" for c in cases), encoding="utf-8")
    digest = _sha(out)
    Path(str(out) + ".sha256").write_text(f"{digest}  {out.name}\n", encoding="utf-8")
    return digest


def read_frozen(path: Path) -> tuple[list[dict], str]:
    """The cases and the file's sha256. The `.sha256` beside it must agree: a case file edited after it was
    frozen is not the file that was frozen."""
    digest = _sha(path)
    side = Path(str(path) + ".sha256")
    if not side.exists():
        raise SystemExit(f"{path}: no {side.name} beside it; a case file is frozen with its digest")
    if side.read_text(encoding="utf-8").split()[0] != digest:
        said = side.read_text(encoding="utf-8").split()[0]
        raise SystemExit(f"{path}: sha256 is {digest[:16]}…, {side.name} says {said[:16]}…: the file changed after it was frozen")
    return [json.loads(l) for l in path.read_text(encoding="utf-8").splitlines() if l.strip()], digest


def stale_cards(cases: list[dict]) -> list[str]:
    """Cards (and overlays) whose file no longer has the digest the cases were cut from."""
    out = []
    for ref in {(c[k]["file"], c[k]["sha256"]) for c in cases for k in ("card", "overlay") if c.get(k)}:
        p = ROOT / ref[0]
        if not p.exists() or _sha(p) != ref[1]:
            out.append(ref[0])
    return sorted(out)


def dry(card_ids: list[str], hops: dict | None) -> dict:
    out = {}
    for cid in card_ids:
        card, rows = survey(cid, hops)
        reasons: dict[str, list[str]] = {}
        for case, r in rows:
            if isinstance(r, Underivable):
                reasons.setdefault(r.reason, []).append(f"{case.id}: {r.missing}")
        out[cid] = {"screen": card.screen, "cases": len([1 for c, _ in rows if c.kind != "card"]),
                    "derivable": [c.id for c, r in rows if isinstance(r, Plan)], "underivable": reasons}
    return out


# ─── 2. the driver: performs a case, records, never judges ───────────────────

class Live:
    """A running app (its automation server) and the case proxy's control endpoint."""

    def __init__(self, drv, control, timeout: float = 15.0, settle: float = 1.5):
        from testing.gate.flow_helper import SyncFlowHelper  # noqa: PLC0415
        self.drv, self.control, self.timeout, self.settle = drv, control, timeout, settle
        self.helper = SyncFlowHelper(drv)

    def tree(self) -> dict[str, str]:
        from testing.driver import _looks_secret  # noqa: PLC0415
        out = {}
        for e in self.drv.tree():
            text = e.input_value if e.input_value is not None else (e.text or "")
            out[e.test_tag] = "" if _looks_secret(e.test_tag) else text
        return out

    def go(self, screen: str, chain: list[str]) -> str | None:
        from testing.gate import run_flows  # noqa: PLC0415
        return asyncio.run(run_flows.navigate(self.helper, screen, chain))

    def find(self, patterns: list[str], tree: dict | None = None) -> str | None:
        tree = self.tree() if tree is None else tree
        return _match(patterns, tree)

    def wait_tag(self, patterns: list[str], timeout: float = 8.0) -> str | None:
        end = time.monotonic() + timeout
        while True:
            t = self.find(patterns)
            if t or time.monotonic() > end:
                return t
            time.sleep(0.3)

    def stable_tree(self, budget: float) -> dict[str, str]:
        """The reading taken once STABLE_READS consecutive readings agree, or the last one when the budget ends.
        This waits on the SCREEN, never on the expectation: the driver does not know what is right."""
        end, last, same = time.monotonic() + budget, None, 0
        while True:
            t = self.tree()
            same = same + 1 if t == last else 1
            last = t
            if same >= STABLE_READS or time.monotonic() > end:
                return t
            time.sleep(0.4)


def _match(patterns: list[str], tree: dict) -> str | None:
    return next((t for t in sorted(tree) for p in patterns if re.fullmatch(p, t)), None)


def _rx(path: str) -> str:
    from ciris_harness.case_proxy import path_regex  # noqa: PLC0415
    return path_regex(path).pattern


def _requests(seen: list[dict]) -> list[dict]:
    return [{"verb": s["verb"], "path": s["path"], "did": s["did"], "status": s["status"]} for s in seen]


def drive_case(case: dict, live: Live) -> dict:
    """Perform one frozen case and record exactly what was observed: the tags (and their text) and the screen
    after each act, and every request the proxy saw from the moment it was armed. No verdict."""
    obs: dict = {"case_id": case["case_id"], "events": [], "armed_hits": 0, "requests": [], "blocked": None}

    def note(probe: str, did: str, tree: dict | None = None) -> None:
        obs["events"].append({"probe": probe, "did": did, "screen": live.drv.screen(), "tree": live.tree() if tree is None else tree})

    def stop(why: str) -> dict:
        obs["blocked"] = why
        return obs

    setup, armed = case["setup"], case["armed"]
    away = setup.get("leave_first")
    # a fresh composition of the screen: leave it and come back, with nothing armed
    err = (live.go(away["screen"], away["reach"]) if away else None) or live.go(setup["screen"], setup["reach"])
    if err:
        return stop(err)
    time.sleep(min(1.0, live.settle))
    note("reach", "walked " + " -> ".join(setup["reach"]))
    is_armed = False
    try:
        for probe in case["check"]["probes"]:
            act = probe["act"]
            if armed["before"] == probe["id"]:
                live.control.arm(case["case_id"], armed["verb"], armed["path"], armed["answer"])
                is_armed = True
            if act["do"] == "ensure":
                if live.find(act["present"]):
                    note(probe["id"], "already present")
                    continue
                did = "nothing to click"
                for opener in act["by_clicking"]:
                    t = live.find(opener)
                    if t:
                        live.drv.click(t)
                        did = f"clicked {t}"
                        if live.wait_tag(act["present"], 4.0):
                            break
                note(probe["id"], did)
            elif act["do"] == "input":
                t = live.wait_tag(act["tags"], 5.0)
                if not t:
                    return stop(f"probe `{probe['id']}`: no tag matching {act['tags']} is on screen to type into")
                live.drv.input(t, act["text"])
                note(probe["id"], f"typed into {t}")
            elif act["do"] == "click":
                t = live.wait_tag(act["tags"], 6.0)
                if not t:
                    return stop(f"probe `{probe['id']}`: no tag matching {act['tags']} is on screen to press ({act.get('card_act')})")
                try:
                    live.drv.click(t)
                except Exception as e:  # noqa: BLE001 — a control that cannot be pressed is recorded, not judged
                    return stop(f"probe `{probe['id']}`: `{t}` could not be pressed: {str(e)[-120:]}")
                if probe["id"] != "act":
                    note(probe["id"], f"clicked {t}")
            elif act["do"] == "reopen":
                err = (live.go(away["screen"], away["reach"]) if away else "no other screen to leave to") or live.go(setup["screen"], setup["reach"])
                if err:
                    return stop(err)
            if probe["id"] != "act":
                continue
            end = time.monotonic() + live.timeout
            while live.control.seen()["hits"] < 1 and time.monotonic() < end:
                time.sleep(0.2)
            obs["armed_hits"] = live.control.seen()["hits"]
            if case["observe"] == "while_held":
                time.sleep(min(1.5, live.settle))            # the answer is still held back: this reading is the pending one
                tree = live.tree()
            else:
                live.stable_tree(live.timeout)
                time.sleep(live.settle)                      # a breach often lands AFTER the right thing (a late re-read, a retry)
                waits = [f for f in probe.get("facts", []) if f["kind"] == "request"]
                end = time.monotonic() + (6.0 if waits else 0.0)
                while waits and time.monotonic() < end and not all(_asked_after(live.control.seen()["seen"], armed, f) for f in waits):
                    time.sleep(0.3)
                tree = live.tree()
            note("act", f"{act['do']} {act.get('card_act') or ''}".strip(), tree)
        return obs
    finally:
        if is_armed:
            obs["requests"] = _requests(live.control.seen()["seen"])
        live.control.disarm()


def _asked_after(seen: list[dict], armed: dict, fact: dict) -> bool:
    hit = next((n for n, s in enumerate(seen) if s["verb"] == armed["verb"] and s["did"] in ("drop", "own", "pass")
                and re.fullmatch(_rx(armed["path"]), s["path"])), None)
    return hit is not None and any(s["verb"] == fact["verb"] and re.fullmatch(_rx(fact["path"]), s["path"]) for s in seen[hit + 1:])


def drive(cases: list[dict], digest: str, live: Live, out: Path, manifest: dict, only: list[str] | None = None, log=print) -> None:
    """Observations as jsonl: a manifest line that names the case file's sha256, then one line per case run.
    Reads before writes: a write's result can outlive the screen (it is the view model's), a read's cannot."""
    todo = [c for c in cases if c["derivable"] and not c["same_run_as"] and (not only or any(o in c["case_id"] for o in only))]
    todo.sort(key=lambda c: c["order"] == "write")
    with out.open("w", encoding="utf-8") as fh:
        fh.write(dumps({"event": "manifest", "format": FORMAT, "cases_sha256": digest, "cases": len(cases), "driven": [c["case_id"] for c in todo],
                        "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), **manifest}) + "\n")
        for c in todo:
            t0 = time.monotonic()
            o = drive_case(c, live)
            o["seconds"] = round(time.monotonic() - t0, 1)
            fh.write(dumps(o) + "\n")
            fh.flush()
            log(f"drove {c['case_id']} ({o['seconds']}s)" + (f": could not be performed: {o['blocked']}" if o["blocked"] else ""))


# ─── 3. the scorer: cases + observations -> a verdict per case, with the card line ──

@dataclass
class Result:
    case_id: str
    verdict: str            # pass | FAIL | blocked | underivable | not_run
    lines: list[str]
    overlay: str = ""       # what the overlay had to supply (the card-only reason), or ""


def _fact_drawn(f: dict, tree: dict) -> str | None:
    st = f.get("state")
    if st and st["root"] in tree and tree[st["root"]] == st["value"]:
        return st["root"]
    return _match(f["tags"], tree)


def _show(f: dict) -> str:
    tags = " | ".join(p.replace("\\", "").replace(".+", "*") for p in f["tags"])
    return tags or (f"{f['state']['root']}={f['state']['value']}" if f.get("state") else f["what"])


def score_case(case: dict, obs: dict | None) -> Result:
    cid = case["case_id"]
    ov = (case.get("overlay") or {}).get("supplies", "")
    if not case["derivable"]:
        u = case["underivable"]
        return Result(cid, "underivable", [f"UNDERIVABLE {cid}: [{u['reason']}] {u['missing']}"], ov)
    if obs is None:
        return Result(cid, "not_run", [f"NOT RUN {cid}: the observations have no line for this case"], ov)
    if obs.get("blocked"):
        return Result(cid, "blocked", [f"BLOCKED {cid}: {obs['blocked']}"], ov)
    final = next((e for e in obs["events"] if e["probe"] == "act"), None)
    rest = next((e for e in obs["events"] if e["probe"] == "reach"), None)
    armed = case["armed"]
    if final is None or rest is None:
        return Result(cid, "blocked", [f"BLOCKED {cid}: the observation has no reading after the act"], ov)
    trig = case["check"]["probes"][-1]
    if obs["armed_hits"] < 1:
        return Result(cid, "blocked", [f"BLOCKED {cid}: the act ({trig['act'].get('card_act')}) did not make the app request {armed['verb']} {armed['path']}"], ov)
    tree, lines, verdict, notes = final["tree"], [], "pass", []
    drew = [f"{t}={tree[t]!r}" if (t.startswith("state_") and tree[t]) else t
            for t in sorted(tree) if any(re.fullmatch(p, t) for p in case["card_tags"])]
    facts = trig["facts"]
    want = [f for f in facts if f["kind"] == "drawn" and f["expect"] == "present"]
    oneof = [f for f in facts if f["kind"] == "one_of"]

    def fail(msg: str) -> None:
        nonlocal verdict
        verdict = "FAIL"
        lines.append(f"FAIL {cid}: {msg}")

    for f in facts:
        k = f["kind"]
        if k == "screen" and final["screen"] != f["expect"]:
            head = ", ".join(w["what"] for w in want) or (f"one of {[o['state']['value'] for o in oneof[0]['options']]}" if oneof else "its outcome")
            where = (want[0] if want else oneof[0] if oneof else {"card_line": case["card"]["file"]})["card_line"]
            return Result(cid, "FAIL", [f"FAIL {cid}: card says {head} is drawn on {f['expect']} ({where}) and no effect of this outcome leaves the screen; the app left to {final['screen']!r}"], ov)
        if k == "node_answered":
            st = [r["status"] for r in obs["requests"] if r["verb"] == f["verb"] and r["did"] == "pass" and re.fullmatch(_rx(f["path"]), r["path"])]
            if st and not 200 <= (st[0] or 0) < 300:
                return Result(cid, "blocked", [f"BLOCKED {cid}: the real node answered {f['verb']} {f['path']} with {st[0]}, so this run is not the `done` outcome"], ov)
    ok_bits, not_bits = [], []
    for f in facts:
        k = f["kind"]
        if k == "drawn" and f["expect"] == "present":
            if _fact_drawn(f, tree):
                ok_bits.append(_show(f))
            else:
                fail(f"card says {f['what']} is drawn [{_show(f)}] ({f['card_line']}), screen drew {drew or 'none of the card`s outcome tags'}")
        elif k == "one_of":
            vals = [o["state"]["value"] for o in f["options"]]
            if any(_fact_drawn(o, tree) for o in f["options"]):
                ok_bits.append(f"one of {vals}")
            else:
                fail(f"card says one of {vals} is drawn ({f['card_line']}), screen drew {drew or 'none of them'}")
        elif k == "drawn":
            if not f["tags"] and not (f.get("state") and f["state"]["root"] in tree):
                continue      # shares its tag with the expected state: not decidable from tags (listed under `unverified`)
            t = _fact_drawn(f, tree)
            if t and f.get("ruled_out_at_rest") and _fact_drawn(f, rest["tree"]):
                notes.append(_fact_drawn(f, rest["tree"]))
            elif t:
                fail(f"card says {f['what']} is NOT drawn ({f['card_line']}), screen drew {t}")
            elif f["tags"]:
                not_bits.append(_show(f))
        elif k == "request":
            if _asked_after([dict(r) for r in obs["requests"]], armed, f):
                ok_bits.append(f"re-read: {f['verb']} {f['path']}")
            else:
                fail(f"card says {f['what']} ({f['verb']} {f['path']}); the app did not request it after the write")
        elif k == "field":
            t = _match(f["tags"], tree)
            held = tree.get(t, "") if t else ""
            if f["expect"] == "kept" and held != f["typed"]:
                fail(f"card leaves `{f['local']}` as typed after this outcome (no effect blanks it; {f['card_line']}), the Field {t or f['tags']} holds {held!r}, typed {f['typed']!r}")
            elif f["expect"] == "blank" and held:
                fail(f"card blanks `{f['local']}` on this outcome, the Field {t} still holds text")
            else:
                ok_bits.append(f"`{f['local']}` {f['expect']}")
        elif k == "text":
            texts = " \n ".join(v for v in tree.values() if v)
            if not any(a in texts for a in f["any_of"]):
                silent = [t for t in [_match(f["drawn_by"], tree)] if t and not tree.get(t)]
                fail(f"the node refused with `{f['any_of'][0]}` ({f['any_of'][1]!r}); neither the id nor the words are in any element's text: a refusal drawn without its reason"
                     + (f" (or {silent} draws it and exposes no text to automation: then nothing can check it)" if silent else ""))
            else:
                ok_bits.append("the reason's words")
    if verdict == "pass":
        bits = (["drawn: " + ", ".join(ok_bits)] if ok_bits else []) + (["not drawn: " + ", ".join(not_bits)] if not_bits else [])
        bits += ["UNVERIFIED " + u for u in case.get("unverified", [])]
        lines.append(f"PASS {cid}: " + "; ".join(bits))
    if notes:
        lines.append(f"NOTE {cid}: on screen before the case was armed, left by an earlier case and not judged here: {sorted(set(notes))}")
    return Result(cid, verdict, lines, ov)


class FrozenMismatch(SystemExit):
    pass


def read_observations(path: Path, digest: str) -> tuple[dict, dict[str, dict]]:
    rows = [json.loads(l) for l in path.read_text(encoding="utf-8").splitlines() if l.strip()]
    if not rows or rows[0].get("event") != "manifest":
        raise FrozenMismatch(f"{path}: the first line is not a run manifest")
    if rows[0].get("cases_sha256") != digest:
        raise FrozenMismatch(f"{path}: observed against case file {str(rows[0].get('cases_sha256'))[:16]}…, this case file is {digest[:16]}…. "
                             f"An expectation is frozen before the run; these observations are not scored against another one.")
    return rows[0], {r["case_id"]: r for r in rows[1:]}


def score(cases: list[dict], observations: dict[str, dict], only_driven: bool = False) -> list[Result]:
    by_id, out = {}, []
    for c in cases:
        if c["derivable"] and c["same_run_as"]:
            first = by_id[c["same_run_as"]]
            word = "PASS" if first.verdict == "pass" else first.verdict.upper()
            r = Result(c["case_id"], first.verdict, [f"{word} {c['case_id']}: same run as `{first.case_id}` (same pre-state, armed answer, acts and expectation)"],
                       (c.get("overlay") or {}).get("supplies", ""))
        else:
            r = score_case(c, observations.get(c["case_id"]))
        by_id[c["case_id"]] = r
        if not (only_driven and r.verdict == "not_run"):
            out.append(r)
    return out


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("cards", nargs="*", help="card ids: CSD-005 ... (for --dry and --freeze)")
    ap.add_argument("--dry", action="store_true", help="derive only: counts and the missing members, card alone (no overlay)")
    ap.add_argument("--freeze", type=Path, metavar="CASES.jsonl", help="write the frozen case file and its .sha256")
    ap.add_argument("--no-overlays", action="store_true", help="freeze from the cards alone")
    ap.add_argument("--drive", type=Path, metavar="CASES.jsonl", help="perform the frozen cases against a running app; writes --obs")
    ap.add_argument("--obs", type=Path, metavar="OBS.jsonl", help="the observations file (written by --drive, read by --score)")
    ap.add_argument("--score", type=Path, metavar="CASES.jsonl", help="score --obs against the frozen cases")
    ap.add_argument("--verdicts", type=Path, metavar="OUT.jsonl", help="score: also write one verdict per case as jsonl")
    ap.add_argument("--with-agent", action="store_true", help="the build has an agent attached (changes the nav map)")
    ap.add_argument("--no-nav", action="store_true", help="dry: do not hold a card to having a nav path")
    ap.add_argument("--test-url", default="http://127.0.0.1:9091")
    ap.add_argument("--control", default="http://127.0.0.1:4482", help="the case proxy's control endpoint")
    ap.add_argument("--platform", default="desktop", help="drive: recorded in the run manifest")
    ap.add_argument("--artifact", default="", help="drive: the app artifact under test; its sha256 goes in the run manifest")
    ap.add_argument("--node-version", default="", help="drive: recorded in the run manifest")
    ap.add_argument("--json", type=Path, help="dry: write the result as JSON")
    ap.add_argument("--only", action="append", help="drive, score: only the cases whose id contains this (repeatable)")
    args = ap.parse_args(argv)
    from testing.gate import nav_map  # noqa: PLC0415
    if args.score:
        if not args.obs:
            ap.error("--score needs --obs")
        cases, digest = read_frozen(args.score)
        man, observations = read_observations(args.obs, digest)
        res = [r for r in score(cases, observations, only_driven=bool(args.only))
               if not args.only or any(o in r.case_id for o in args.only)]
        for r in res:
            for line in r.lines:
                print(line + (f"   (overlay supplied: {r.overlay})" if r.overlay else ""))
        for cid in sorted({c["unit_id"] for c in cases}):
            mine = [r for r in res if r.case_id.startswith(cid + " ")]
            print(f"{cid}: " + ", ".join(f"{sum(r.verdict == v for r in mine)} {v}" for v in ("pass", "FAIL", "blocked", "underivable", "not_run")))
        if args.verdicts:
            args.verdicts.write_text(dumps({"event": "manifest", "cases_sha256": digest, "observations_sha256": _sha(args.obs),
                                            "run": {k: man.get(k) for k in ("platform", "artifact", "artifact_sha256", "node_version", "started")}}) + "\n"
                                     + "".join(dumps({"event": "verdict", "case_id": r.case_id, "verdict": r.verdict, "lines": r.lines, "overlay": r.overlay}) + "\n" for r in res), encoding="utf-8")
        return 1 if any(r.verdict in ("FAIL", "blocked", "not_run") for r in res) else 0
    if args.drive:
        if not args.obs:
            ap.error("--drive needs --obs")
        cases, digest = read_frozen(args.drive)
        from testing.driver import TestAutomationServer  # noqa: PLC0415
        from ciris_harness.case_proxy import Control  # noqa: PLC0415
        art = Path(args.artifact) if args.artifact else None
        manifest = {"platform": args.platform, "artifact": art.name if art else "", "artifact_sha256": _sha(art) if art and art.is_file() else "",
                    "node_version": args.node_version, "stale_cards": stale_cards(cases)}
        drive(cases, digest, Live(TestAutomationServer(base_url=args.test_url), Control(args.control)), args.obs, manifest, args.only)
        return 0
    if not args.cards:
        ap.error("name at least one card")
    hops = None if args.no_nav else nav_map.hops_for(has_agent=args.with_agent)
    if args.freeze:
        if hops is None:
            ap.error("--freeze needs the nav map")
        cases = freeze(args.cards, hops, "agent" if args.with_agent else "node", None if args.no_overlays else OVERLAYS)
        digest = write_frozen(cases, args.freeze)
        n = sum(c["derivable"] for c in cases)
        print(f"froze {len(cases)} case(s) on {len(args.cards)} card(s): {n} derivable ({sum(1 for c in cases if c['derivable'] and not c['same_run_as'])} distinct runs), "
              f"{len(cases) - n} underivable -> {args.freeze}\nsha256 {digest}")
        return 0
    doc = dry(args.cards, hops)
    tot_d = tot_u = 0
    for cid, d in doc.items():
        und = sum(len(v) for v in d["underivable"].values())
        tot_d, tot_u = tot_d + len(d["derivable"]), tot_u + und
        print(f"{cid} ({d['screen']}): {len(d['derivable'])} derivable, {und} underivable"
              + "".join(f"\n    {k}: {len(v)}" for k, v in sorted(d["underivable"].items())))
    print(f"total: {tot_d} derivable, {tot_u} underivable")
    if args.json:
        args.json.write_text(json.dumps(doc, indent=1) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
