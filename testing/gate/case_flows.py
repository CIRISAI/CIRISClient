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

    reads.<r>.answers.<name>   {status, body, keyed_on, carries: {<carried value>: v}}: said by the case proxy; or
                               {real: <thing>, carries: …}: the node's own answer, on a home that holds the thing
                               (`given.yaml`); or {absent: <thing>, carries: …}: its own answer on a home without one; or
                               {silent: <n>, carries: …}: no answer to the first n requests, then the node's own; or {never: "why"}
    reads.<r>.asked            [open | start | <act id>]; an act named here may also DROP the read, which the page then asks again.
                               `start`: the app asks it as it starts, so the run arms the answer, closes the app and starts it
    reads.<r>.own              {<carried value>: v}: what the node's own answer carries on every home of a run, for `<r>=ok`
    reads.<r>.quiet            true: an outcome the card says only by what is NOT drawn is run too, and judged with the rest of the page:
                               what was drawn before is there still. Without it such a case is the card's debt (`view`)
    reads.<r>.takes, writes.<w>.takes  seconds: how long the app itself goes on asking before it says that no answer came; and
                               `answers.<name>.takes`, where it goes on asking over an answer
    reads.<r>.here, writes.<w>.here  "how": the device's own doing (`via: local`), which a run can do for real: nothing is armed, and
                               what the page draws after it is judged. Only `ok` and `done`: no run can make a device fail
    reads.<r>.also             ["GET /route"]: other requests the card folds into this read, in its own words; one of them
                               is the read asked again too
    reads.<r>.answers.<name>.route  "GET /route": this answer is given to that one of the `also:` requests, not to the read's own
    reads.<r>.route, writes.<w>.route  "POST /v1/system/runtime/pause": the request as it is sent, where several members of the card
                               share one `via:` with a name in it (`/v1/system/runtime/{action}`)
    reads.<r>.failed           all: the app falls back to the `also:` requests, so "no answer" is no answer to any of them; or {status, body}:
                               an answer the app cannot use, given as often as it asks
    reads.<r>.not_here         {why: [outcomes]}: outcomes of a read two cards share, which this page says in the other card's block
    reads.<r>.with             {<other read>: <one of its `answers:`> | pending | failed}, on a page the app walks through by itself as it
                               starts: what the node says to the other questions of that start. What is not named answers as `own:` says.
                               An answer, a `pending:` and a `failed:` may name their own; "GET /route": {status, body} is a request that
                               is no read of the card
    reads.<r>.pending          {silent: true} or {status, body}: how the wait of such a page is made where the app asks again and again:
                               no answer each time, or one that settles nothing. Else the node's own answer is held back
    reads.<r>.unseen           "why": the page is never on the screen over an answer a case could give (it opens only over one the app had before)
    reads.<r>.needs, writes.<w>.needs  <thing>: it is asked, or its control drawn, only on a home that holds the thing
    reads.<r>.only_with, writes.<w>.only_with  agent: only a device with the AI assistant serves this route, so all its cases
                               (no answer and a long wait too) are run there and nowhere else
    writes.<w>.refused         {status, keyed_on, reasons: [ids], body}: `keyed_on` may lie deeper (`detail.reason_id`), and the rest
                               of the answer stands in `body`; `none` is a server that says no in a sentence and sends no id:
                               then the refusal must be drawn, and its words only where `words:` gives them
    writes.<w>.done            {status, body}: said by the case proxy, where a run cannot have the node's own yes. For a write
                               whose card names kinds of answers, one of these per kind, or {<kind>: {real: <thing>}}: the
                               node's own answer is of that kind on a home that holds the thing
    writes.<w>.first           [act ids]: pressed for real before anything is armed when the control is not there yet: it is
                               drawn only in a state the home is not in (closing a window needs an open one)
    writes.<w>.then_press      [tags]: a step the app still asks for that the card does not have (a confirm), while the gap
                               that says so is open
    writes.<w>.after           <other write>: the app sends this one by itself once the other was answered `done:`. The case presses what
                               sends the first of such a chain, and the proxy answers the others `done:` beside it
    writes.<w>.once            <other write>: its control can be pressed only once the other was answered `done:`. The case does that one
                               first, by its own press, and the proxy answers it
    writes.<w>.sent_by         opener: the card asks first and the app does not: the press that opens the card's sheet sends it
    writes.<w>.never           "why": no run lets it through to the node, whatever is armed
    reads.<r>.comes_by, writes.<w>.comes_by  "GET /route": the request the outcome comes back by on a computer, in the card's own words
                               (a sign-in in the browser): the answer is given to it, and `via:` is another device's way
    local.<x>.example          a value the real node accepts (for a `done` case); {<kind>: value} where the answer's kind hangs on it
    local.<x>.untyped          "why": the write goes without it, and no run types it
    local.<x>.filled_by        <thing>: on a home that holds it, the way in has filled this local already
    given.<name>               the thing (`given.yaml`) that makes this true of a home: a `per:` name of the card
                               ("there is a row"), or a route with an object's name in it ("there is such an object")
    tags.<id>                  [tags] the app draws for this instance today, where the card's `was:` cannot say it (a shared
                               primitive builds the tag, so no Kotlin file the card names holds it); of a Choice also {<value>: [tags]},
                               what is pressed for that value (a switch), or {<value>: {from: tag, press: [tags]}}, in the menu `from` opens
    opened_by                  {press: [tags], close: [tags]}: the card is a part of its page that another card's control
                               opens; `close` puts away what an earlier case left open
    about.<name>               what a name of the card's `context:` is in a run (`circle: community`)
    words.<id>.<state>         [texts]: what the one old tag of this StateBlock reads in that state, where the card's `was:` is one tag
                               whose text is the state (`txt_server_status`)
    never."GET /route"         "why": a request that is no write of the card and that no run lets through either
    leads_to.<act>             [Screens]: where the app goes when it leaves a page by this act of its own
    by_itself                  [act ids]: what the app does by itself, where the card's words do not show it: no control is looked for
    shares_tag.<id>            {<StateBlock>: [states]}: in these states the page draws this instance's tag for something else (the
                               progress of a start, on the counts that stay after it), so that it is there says nothing then

In an `example:` and in a `body:`, `<user>`, `<password>`, `<session>` and `<here>` are the run's own: the account it made on its home,
a session of it, and the address its app is set to. They are typed or sent, and never written into the evidence.

Two files beside the overlays belong to no card: `given.yaml`, the things a filled home holds, and `reach.yaml`, the
pages that open from another page, one press deeper than the shell's own walk (nav_map), the pages before sign-in, whose
cases come after all others and begin with a real sign-in and a sign-out through the app each, and the page a start passes
through: its cases come last, and each closes the app, arms the answers and starts it. A page may need an answer the node of
a run does not give (`answered:`): then the app is started with it, and the proxy gives it for as long as the cases of such
pages run, to every request that the case itself does not answer.

The card parser is `packaging/check_csd5.py`'s (`Model`, `parse_guard`); nothing
here reads a card another way.
"""

from __future__ import annotations

import argparse
import asyncio
import copy
import functools
import json
import re
import time
from collections import Counter
from collections.abc import Iterable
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
PROPOSED_READ = ("answers", "asked", "also", "comes_by", "failed", "here", "needs", "not_here", "only_with", "own", "pending", "quiet", "route", "takes",
                 "unseen", "with")
PROPOSED_WRITE = ("after", "comes_by", "done", "first", "here", "refused", "then_press", "sent_by", "needs", "never", "once", "only_with", "route", "takes")
PROPOSED_LOCAL = ("example", "filled_by", "untyped")
#: Typed into a text Field when the proxy answers the write itself (the node never reads it).
PLACEHOLDER = "csd-case"
#: Sent as the refusal's words, so "drawn with its reason" can be looked for on screen.
REFUSAL_WORDS = "case-proxy refusal 7f3a"
PENDING_HOLD = 5.0
#: How long an answer is held back that must not come before a start is judged (it is let go when the case ends), and how long a
#: start may take to show what its case is about.
START_HOLD, START_MOST = 600.0, 45.0
SLOW = 300.0      # a case that may take longer than this runs only by its name
ANSWER_MOST = 60.0      # how long the node's own answer is waited for before the page is read
#: What a `state_…` tag says. Such a text is no secret, though the tag may be called `state_duty_token`.
STATE_WORDS = frozenset({"idle", "loading", "error", "failed", "refused", "empty", "populated"})
#: Armed where a case is the device's own doing: no app asks it, and what is asked is recorded from then on.
NOTHING = ("GET", "/nothing-is-armed")
#: The run's own words an overlay may name in an `example:` or a `body:`.
RUN_WORDS = re.compile(r"<(user|password|session|here)>")

# reasons a case is underivable, by the member that is missing (the grouping key)
R_CSD5 = "csd:inputs"            # the card is not a CSD/5 card
R_NAV = "reach"                  # no nav path to the card's screen
R_BUILD = "build"                # the card has this only where the run is not: with an AI assistant, in a compact window
R_VIA = "via"                    # the member names no route
R_ANSWER = "answers"             # no wire answer is given for this outcome
R_KEYED = "keyed_on"             # a refusal with no id member named
R_TRIGGER = "trigger"            # nothing asks the read / issues the write from a reachable control
R_GIVEN = "given"                # the control is drawn per row; the card names nothing that makes a row
R_EXAMPLE = "example"            # a `done` case needs a value the real node accepts
R_VIEW = "view"                  # nothing drawn is tied to the outcome
R_MEMBER = "member"              # the case names a member this module cannot tie to a route
R_NEVER = "never"                # the node's own answer to it is never asked for in a run: it would undo the home, or reach a service outside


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
    given: dict = field(default_factory=dict)        # a `per:` name or a route of this card -> the thing that makes it exist
    have: frozenset = frozenset()                    # the things the run's home holds
    build: str = ""                                  # node | agent: the device of the run, when it is known
    opened_by: dict = field(default_factory=dict)    # {"press": [tags], "close": [tags]}: another card's control opens this part
    never: dict = field(default_factory=dict)        # {"GET /route": why}: no write of the card, and let through by no run either
    leads_to: dict = field(default_factory=dict)     # {act: [Screens]}: where the app goes when it leaves this page by itself
    ways: dict = field(default_factory=dict)         # the ways found so far (`_way`), one search for many cases

    @property
    def screen(self) -> str | None:
        return (self.blocks.get("surface") or {}).get("screen")

    def there(self, name: str | None) -> str | None:
        """The thing of this run's home that makes `name` (a `per:` name, or a route with `{…}` in it) exist, if it holds one."""
        thing = self.given.get(name or "")
        return thing if thing in self.have else None

    def elsewhere(self, group: str, name: str) -> str | None:
        """The words for it, when only a device with the AI assistant serves this route and the run's has none."""
        if (self.extras[group].get(name) or {}).get("only_with") == "agent" and self.build == "node":
            return f"{group}.{name}: only a device with the AI assistant serves it, and this run has none"
        return None

    def needs(self, group: str, name: str) -> str | None:
        """The words for it, when this read or write is there only on a home that holds a thing this one does not."""
        thing = (self.extras[group].get(name) or {}).get("needs")
        if thing and thing not in things():
            raise SystemExit(f"{self.overlay and self.overlay.name}: {group}.{name}.needs `{thing}`, which given.yaml does not describe")
        return f"{group}.{name}: it is there only where the home holds a `{thing}`, and this one holds none" if thing and thing not in self.have else None

    def owes(self, name: str) -> str:
        """What is missing for `name`, in words: a home that holds the thing, or an overlay that says which thing it is."""
        if name in self.given:
            return f"this home holds no `{self.given[name]}`"
        return "the card names nothing that makes one exist. Proposed: a `given:` fixture"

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


def things() -> dict:
    """`given.yaml`: what a home can hold, by name: {made: how, rows: [tags of the shell's walk it makes appear],
    only_with: agent (a device with the assistant has it from the start), todo: true (no home has it yet)}."""
    import yaml
    p = OVERLAYS / "given.yaml"
    return _no_bare_on(yaml.safe_load(p.read_text(encoding="utf-8")) or {}, p.name) if p.exists() else {}


def _no_bare_on(doc, name: str):
    """YAML reads the bare words on, off, yes and no as true and false: as a key that is a member nobody ever finds."""
    if isinstance(doc, dict):
        if any(isinstance(k, bool) for k in doc):
            raise SystemExit(f"{name}: a key is one of YAML's words for true and false (on, off, yes, no); quote it, or it is lost")
        for v in doc.values():
            _no_bare_on(v, name)
    elif isinstance(doc, list):
        for v in doc:
            _no_bare_on(v, name)
    return doc


def _reach() -> dict:
    """`reach.yaml`: {Screen: {from, press, back, signed_out, start, answered}}. Read once: every case asks it about many pages."""
    p = OVERLAYS / "reach.yaml"
    return _read_yaml(p, p.stat().st_mtime_ns) if p.exists() else {}


@functools.lru_cache(maxsize=8)
def _read_yaml(path: Path, _changed: int) -> dict:
    import yaml
    return yaml.safe_load(path.read_text(encoding="utf-8")) or {}


def signed_out() -> dict:
    """The pages before sign-in: those whose walk signs out (`signed_out: true`), and those that open from one of them."""
    more, out = _reach(), {}
    for _ in more:
        out.update({s: how for s, how in more.items() if how.get("signed_out") or how.get("from") in out})
    return out


def started() -> set[str]:
    """The pages the app walks through by itself as it starts (`start: true`)."""
    return {s for s, how in _reach().items() if how.get("start")}


def answered(screen: str) -> dict:
    """{"GET /route": answer}: what the node has to say for this page to be there, and for the pages it opens from."""
    more = _reach()
    how = more.get(screen) or {}
    return {**(answered(how["from"]) if how.get("from") in more else {}), **(how.get("answered") or {})}


def deeper(hops: dict) -> dict:
    """`hops` with the pages of `reach.yaml` added: each opens from a page that has a walk already, by the presses named there."""
    more, out = _reach(), dict(hops)
    for _ in more:                                            # a page may open from another page of this file
        for screen, how in more.items():
            start = [] if "from" not in how else out.get(how["from"])
            if screen not in out and start is not None:
                out[screen] = [*start, *(how.get("press") or [])]
    return out


def load_card(card_id: str, overlay: Path | None = None, reg: dict | None = None, about: dict | None = None) -> Card:
    import yaml  # check_csd5's own dependency
    path = card_path(card_id)
    text = path.read_text(encoding="utf-8")
    reg = reg or csd5.load_registry(_CFG.registry)
    try:
        blocks = csd5.read_blocks(path)
    except csd5.CardError as e:
        return Card(card_id, path, text, None, {}, {}, why=str(e))
    whole, given, tags, opened_by, never, words, leads_to, shares, itself = False, {}, {}, {}, {}, {}, {}, {}, []
    have = frozenset((about or {}).get("have") or ())
    if overlay is not None:
        ov = _no_bare_on(yaml.safe_load(overlay.read_text(encoding="utf-8")) or {}, overlay.name)
        given, tags, opened_by, about = dict(ov.get("given") or {}), dict(ov.get("tags") or {}), dict(ov.get("opened_by") or {}), {**(ov.get("about") or {}), **(about or {})}
        never, words, leads_to, shares = (dict(ov.get(k) or {}) for k in ("never", "words", "leads_to", "shares_tag"))
        itself = list(ov.get("by_itself") or [])
        unknown = sorted(set(given.values()) - set(things()))
        if unknown:
            raise SystemExit(f"{overlay.name}: given names {unknown}, which given.yaml does not describe")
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
    model.about = {k: v for k, v in (about or {}).items() if k in model.context}
    model.filled = {n for n, got in extras["local"].items() if got.get("filled_by") in have}
    for name, drawn in tags.items():                          # a view and an act may share an id: a `btn_` is the act's
        named = [i for i in model.instances if i["id"] == name]
        if not named:
            raise SystemExit(f"{overlay.name}: tags names `{name}`, which {card_id} does not draw")
        for inst in [i for i in named if i["primitive"] == "Action"] or named:
            if isinstance(drawn, dict):
                inst["_picked_by"] = {_val(k): list(v["press"] if isinstance(v, dict) else v) for k, v in drawn.items()}
                inst["_menu"] = {_val(k): v["from"] for k, v in drawn.items() if isinstance(v, dict)}
            else:
                inst["_drawn_as"] = list(drawn)
    for name, said in words.items():
        sb = next((i for i in model.instances if i["id"] == name and i["primitive"] == "StateBlock"), None)
        if sb is None or not isinstance(sb.get("was"), str) or set(said) - set(sb["_states"]):
            raise SystemExit(f"{overlay.name}: words names `{name}`, which is no StateBlock of {card_id} with one old tag, or a state it does not have")
        sb["_said_as"] = {st: [texts] if isinstance(texts, str) else list(texts) for st, texts in said.items()}
    states = {i["id"]: set(i.get("_states") or ()) for i in model.instances if i["primitive"] == "StateBlock"}
    for name, where in shares.items():
        inst = next((i for i in model.instances if i["id"] == name), None)
        if inst is None or any(set(sts) - states.get(sb, set()) for sb, sts in where.items()):
            raise SystemExit(f"{overlay.name}: shares_tag names `{name}: {where}`, and {card_id} has no such instance or state")
        inst["_shares"] = where
    for group in ("reads", "writes"):
        for name, got in extras[group].items():
            if got.get("only_with", "agent") != "agent":
                raise SystemExit(f"{overlay and overlay.name}: {group}.{name}.only_with is `{got['only_with']}`; it can only be `agent`")
            read = model.reads.get(name) if group == "reads" and model is not None else None
            outcomes = {"ok", "failed", "loading"} | {str(v) for c in ((read or {}).get("carries") or {}).values() for v in c.get("values") or []} | {
                st for i in (model.instances if read else []) if i["primitive"] == "StateBlock" and i.get("of") == name for st in i.get("_states", {})}
            if odd := sorted({o for os in (got.get("not_here") or {}).values() for o in os} - outcomes):
                raise SystemExit(f"{overlay and overlay.name}: {group}.{name}.not_here names {odd}, which are no outcomes of it")
            if got.get("failed", "all") != "all" and not isinstance(got["failed"], dict):
                raise SystemExit(f"{overlay and overlay.name}: {group}.{name}.failed is `{got['failed']}`; it can only be `all`, or an answer")
            if (came := got.get("comes_by")) and came.split(" ", 1)[1] not in text:
                raise SystemExit(f"{overlay and overlay.name}: {group}.{name}.comes_by `{came}` is no request the card names")
            unknown = [a for a in got.get("first") or [] if not any(i["id"] == a and i["primitive"] == "Action" for i in model.instances)]
            if unknown:
                raise SystemExit(f"{overlay and overlay.name}: {group}.{name}.first names {unknown}, which are no acts of {card_id}")
    card = Card(card_id, path, text, model, blocks, extras, overlay, whole, given=given, have=have, build=(about or {}).get("mode") or "", opened_by=opened_by, never=never, leads_to=leads_to)
    ways_out = [i for i in model.instances if i["primitive"] == "Action" and i.get("effect") and all(isinstance(e, dict) and set(e) == {"leave"} for e in i["effect"])]
    if set(leads_to) - {i["id"] for i in ways_out}:
        raise SystemExit(f"{overlay and overlay.name}: leads_to names {sorted(leads_to)}, and only {[i['id'] for i in ways_out]} leave {card_id}")
    if card.screen in started():                              # nobody presses the way through a page that the app walks through by itself
        for act in [i for i in model.instances if i["primitive"] == "Action"]:
            act["_leaves"] = act in ways_out
            act["_itself"] = act["_leaves"] or _opens(model, act) or _by_itself(card, act)
    sent_on = {w for w in extras["writes"] if _sent_before(card, w)}      # and nobody presses what the app sends or does after another answer
    if set(itself) - {i["id"] for i in model.instances if i["primitive"] == "Action" and not i.get("was")}:
        raise SystemExit(f"{overlay and overlay.name}: by_itself names {itself}, and not all of them are acts of {card_id} without a tag of their own")
    for act in [i for i in model.instances if i["primitive"] == "Action"]:
        if act["id"] in [*leads_to, *itself] or any(isinstance(e, dict) and e.get("issue") in sent_on for _, effs in model._effects(act) for e in effs or []):
            act["_itself"] = True
    return card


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
    said: tuple[str, list[str]] | None = None   # the one old tag of the block, and what it reads in this state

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
    picks: list[tuple[str, list[str], str]] = field(default_factory=list)   # (local, the option's tag patterns, the option)
    way: list[tuple] = field(default_factory=list)      # what is pressed, picked and typed first, so that the trigger's control is there
    words: dict = field(default_factory=dict)      # local -> the text typed into it on the way
    beside: list[tuple] = field(default_factory=list)   # (verb, path): gets no answer either while the case is armed; (verb, path, answer): this one
    given: set = field(default_factory=set)        # the things the home must hold for this run
    rest: dict = field(default_factory=dict)       # every local as it stands when the trigger comes
    reason: dict | None = None                     # {"id":..., "words":...} that must be on screen
    hold: bool = False                             # the pending case: checked while the answer is held back
    then: list[dict] = field(default_factory=list)  # the closed parts of the page the outcome is drawn in, opened once it was asked
    stands: list[Check] = field(default_factory=list)   # the rest of the page, where an outcome is said only by what is not drawn
    notes: list[str] = field(default_factory=list)
    indistinct: list[str] = field(default_factory=list)
    takes: dict = field(default_factory=dict)      # {"most": seconds, "while": [tag patterns]}: the app goes on asking while one of these is drawn
    times: int | None = None                       # the answer is given to the first so many requests, then the node's own
    left_by: list[str] = field(default_factory=list)    # the acts by which the app itself leaves the page over this outcome
    sends: list[tuple] = field(default_factory=list)    # (write, verb, path): what the app sends by itself after this outcome
    lead: object = None                            # the Plan of the write that is done first, by its own press (`once:`)
    end: dict = field(default_factory=dict)        # every local as the outcome of a write leaves it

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
    if slot == "":
        out += inst.get("_drawn_as") or []
    return [csd5.tag_pattern(t) for t in out]


def _state_check(card: Card, sb: dict, st: str) -> Check:
    m = card.model
    derived = dict(m.tags(sb))
    root = derived[""]
    was = sb.get("was") if isinstance(sb.get("was"), dict) else {}
    olds = was.get(st) or []                                     # one old tag, or a list of them (CSD-011, CSD-020, CSD-031)
    # the state's own tag (`state_contacts_list__error`), beside the root whose value names it
    pats = [csd5.tag_pattern(t) for t in ([derived[st]] if derived.get(st) else []) + ([olds] if isinstance(olds, str) else olds)]
    said = (csd5.tag_pattern(sb["was"]), sb["_said_as"][st]) if st in (sb.get("_said_as") or {}) else None
    return Check(f"{sb['id']} in state `{st}`", pats, value=st, root=root, said=said,
                 where=card.line(rf"^\s*{re.escape(st)}:\s.*{re.escape(sb.get('of') or '')}", rf"\bid:\s*{re.escape(sb['id'])}\b"))


def _inst_check(card: Card, inst: dict) -> Check:
    return Check(f"{inst['primitive']} {inst['id']}", _patterns(card.model, inst),
                 where=card.line(rf"\bid:\s*{re.escape(inst['id'])}\b"))


def _base_env(m) -> dict:
    """The screen at rest: every local as it starts, and what is known of the run (`about`: the build's mode, the window)."""
    return {**getattr(m, "about", {}), **{n: m.init[n] for n in m.slots if m.kind[n] == "local"}, **{n: "filled" for n in getattr(m, "filled", ())}}


def _only_elsewhere(m, insts: list[dict], also: dict) -> str | None:
    """The words for it, when what is known of the run rules out every one of these that `also` leaves possible. The locals are
    left undecided: an act that waits for typed text is on this build, or it is not, whatever is typed."""
    about = getattr(m, "about", {})
    if any(i.get("_present") is None for i in insts):
        return None                                           # one of them is always there
    can = [i for i in insts if ev(i["_present"], also) is not False]
    if about and can and all(ev(i["_present"], {**also, **about}) is False for i in can):
        return f"`present: {can[0].get('present')}`, and this run has " + ", ".join(f"{k} = {v}" for k, v in sorted(about.items()))
    return None


def _old_option(choice: dict, option: str) -> list[str]:
    """The tag the client gave this option before the card's: `was: opt_x.$value`, or one per option."""
    was = choice.get("was")
    olds = was.get(option) if isinstance(was, dict) else was
    out = []
    for o in [olds] if isinstance(olds, str) else olds or []:
        new = re.sub(r"\$\{[^}]*\}|\$\w+", option, o, count=1)
        if new != o or isinstance(was, dict):
            out.append(csd5.tag_pattern(new))
    return out


def _option(m, choice: dict, option: str) -> list[str]:
    """The tags this option of a Choice has: the card's own, and what the client drew before."""
    own = [csd5.tag_pattern(t) for _, t in m.tags(choice) if t.endswith(f".{option}")]
    return own + _old_option(choice, option) + [csd5.tag_pattern(t) for t in (choice.get("_picked_by") or {}).get(option) or []] if own else []


def _view_for(card: Card, env: dict, touched: set[str], before: dict | None = None, new: frozenset | set = frozenset()):
    """(expect, one_of, forbid, indistinct) for the instances whose guards name something in `touched`. `new`: reads the outcome
    asks for the first time. What waits for one of their answers is not awaited: the device answers as it likes."""
    m = card.model
    expect, one_of, forbid, indistinct = [], [], [], []
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            states, here = inst.get("_states", {}), ev(inst["_present"], env)
            if not any(csd5.guard_names(g) & touched for g in (inst["_present"], *states.values())):
                continue
            vals = {st: here if here is not True and v is not False else v for st, v in ((st, ev(g, env)) for st, g in states.items())}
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
        if g is None or not (csd5.guard_names(g) & touched) or _by_itself(card, inst):
            continue
        after = ev(g, env)
        prior = ev(g, before) if before is not None else None
        chk = _inst_check(card, inst)
        if not chk.patterns:
            continue
        if after is True or (after is None and prior is False and not csd5.guard_names(g) & new):
            expect.append(chk)
        elif after is False:
            forbid.append(chk)
    # two parts may have had one old tag (`memory_row_*`, the recent rows and the found ones): of the one that must not be there it
    # says nothing while the other is there, or may be
    there = {}
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            for st, g in inst.get("_states", {}).items():
                if ev(g, env) is not False and ev(inst["_present"], env) is not False:
                    also = [p for i in m.instances if st in (i.get("_shares") or {}).get(inst["id"], ()) for p in _patterns(m, i)]
                    there.update({p: f"{inst['id']} in state `{st}`" for p in [*_state_check(card, inst, st).patterns, *also]})
        elif ev(inst["_present"], env) is not False and not _by_itself(card, inst):
            there.update({p: f"{inst['primitive']} {inst['id']}" for p in _patterns(m, inst)})
    for chk in forbid:
        both = [p for p in chk.patterns if there.get(p, chk.what) != chk.what]
        if both:
            indistinct.append(f"{chk.what} shares its tag ({Check('', both).tags()}) with {there[both[0]]}, which may be drawn: this run cannot tell them apart")
            chk.patterns = [p for p in chk.patterns if p not in both]
    return expect, one_of, forbid, indistinct


def _view_of_a_quiet_page(card: Card, plan: Plan, env: dict, touched: set[str]) -> None:
    """For a read whose outcome no instance is tied to while a write may be on its way: nobody pressed anything, so none is. Then
    the line that says why a control is off counts too (`enabled:` with a `reason:`), and an outcome the card says only by what is
    NOT drawn (a line that goes when its read got no answer) is judged with the rest of the page standing beside it."""
    m = card.model
    quiet = {**{n: m.init[n] for n in m.slots if m.kind[n] == "write"}, **env}
    plan.expect, plan.one_of, plan.forbid, plan.indistinct = _view_for(card, quiet, touched)
    for act in m.instances:
        if act["primitive"] == "Action" and act.get("reason") and not act.get("per") and csd5.guard_names(act["_enabled"]) & touched and ev(act["_present"], quiet) is True:
            why, on = Check(f"the line that says why {act['id']} is off", _patterns(m, act, "reason"), where=_inst_check(card, act).where), ev(act["_enabled"], quiet)
            if on is not None and why.patterns:
                (plan.forbid if on else plan.expect).append(why)
    if not plan.expect and not plan.one_of and any(c.patterns for c in plan.forbid):
        plan.stands = [_inst_check(card, i) for i in m.instances if i["primitive"] != "StateBlock" and not i.get("per") and not _by_itself(card, i)
                       and not csd5.guard_names(i["_present"]) & touched and ev(i["_present"], quiet) is True and _patterns(m, i)]


def _route(card: Card, group: str, name: str):
    """(verb, path) of a member: the card's `via:`, or the overlay's `route:` where the card's path has a name for what is sent."""
    said = (card.extras[group].get(name) or {}).get("route")
    via = _via(getattr(card.model, group)[name])
    if said and via and not re.fullmatch(_rx(via[1]), said.split(" ", 1)[1]):
        raise SystemExit(f"{card.overlay and card.overlay.name}: {group}.{name}.route `{said}` is not a request of its `via:` `{via[1]}`")
    return tuple(said.split(" ", 1)) if said else via


def _via(body: dict):
    via = (body or {}).get("via")
    if isinstance(via, dict) and via.get("verb") and via.get("path"):
        return str(via["verb"]).upper(), str(via["path"])
    return None


def _direct_effects(m, inst) -> list[dict]:
    return [e for _, effs in m._effects(inst) for e in (effs or []) if isinstance(e, dict)]


#: How a card names an act no control is drawn for: the app asks as the screen opens, or on a timer (CSD5_GUIDE.md).
_ITSELF = re.compile(r"(?:^|_)(?:entry|load(?!_more)|probe|reprobe|poll)(?:_|$)")
#: How it says so in the comment above the act, whatever the act is called.
_SAID_ITSELF = re.compile(r"\bnot an? (?:press|control|button)\b|\bnot controls\b|\bno (?:control|tag) (?:draws|is drawn)", re.I)


def _by_itself(card: Card, act: dict) -> bool:
    """No control is drawn for this act, so no screen can be judged for lacking one and no case presses it."""
    if act["primitive"] != "Action" or act.get("was"):
        return False
    if "_itself" not in act:                                  # asked of every act again and again; the card's text is read once
        act["_itself"] = _says_itself(card, act)
    return act["_itself"]


def _says_itself(card: Card, act: dict) -> bool:
    if _ITSELF.search(act["id"]) and not act["id"].startswith("retry"):
        return True
    lines = card.text.split("\n")
    at = next((n for n, l in enumerate(lines) if re.search(rf"\bid:\s*{re.escape(act['id'])}\s*(?:[,}}]|$)", l)), 0)
    above = []
    while at and lines[at - 1].lstrip().startswith("#"):
        at -= 1
        above.append(lines[at].strip(" #"))
    return bool(_SAID_ITSELF.search(" ".join(reversed(above))))


def _on_opening(m, act: dict, read: str) -> bool:
    """Is this act the app asking by itself as the screen opens? A card has no other word for it: `{id: entry, present:
    "x = idle", effect: [{ask: x}]}` (CSD5_GUIDE.md), and as often `load`, `probe` or `read_x`. No control is drawn for it, so
    it has no old tag, it only asks (and may note that it asked), and it holds while the read it asks was not asked yet.
    Another read it waits for is left undecided: the node's own answer opens that way or not, and a run whose read is never
    asked says so (`blocked`), it does not judge."""
    if act.get("was") or any(not isinstance(e, dict) or set(e) - {"ask", "set"} for e in act.get("effect") or []):
        return False
    if act["id"] == "entry":
        return True
    return read in csd5.guard_names(act["_present"]) and ev(act["_present"], {**_base_env(m), read: "idle"}) is not False


def _opens(m, act: dict) -> bool:
    """Does the app take this act by itself as the screen opens? Then it asks all it asks that way, not only the read it waits for."""
    return any(isinstance(e, dict) and e.get("ask") in m.reads and _on_opening(m, act, e["ask"]) for e in act.get("effect") or [])


def _opened_env(m) -> dict:
    """The screen at rest as its own opening leaves it: what an act the app takes by itself sets is set before anybody presses
    anything (`{id: list, …, effect: [{set: {keyed: true}}, {ask: roster}]}`)."""
    env = _base_env(m)
    for act in m.instances:
        effects = [e for e in act.get("effect") or [] if isinstance(e, dict)] if act["primitive"] == "Action" else []
        if effects and _opens(m, act):
            env.update({k: _val(v) for e in effects for k, v in (e.get("set") or {}).items()})
    return env


def _asked_before(m, way: list) -> set[str]:
    """The reads a page can have asked when the control is pressed: some act asks them on the page as it opens (its opening, its
    Refresh, its poll), or a press that led there did. A read only an outcome asks (whether anything happened after all) is not one."""
    acts, rest = [a for a in m.instances if a["primitive"] == "Action"], _base_env(m)
    led = {id(s[1]) for s in way if s[0] == "press"}
    return {e["ask"] for a in acts for e in a.get("effect") or [] if isinstance(e, dict) and e.get("ask") in m.reads
            and (id(a) in led or ev(a["_present"], rest) is not False)}


def _still_out(card: Card, name: str, most: int, env: dict) -> dict:
    """How a run knows that the app is still asking: what the card draws while this read or write is out, and not once it failed."""
    m, tags = card.model, []
    out, over = {**env, name: "pending"}, {**env, name: "failed"}
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            tags += [p for st, g in inst.get("_states", {}).items() if ev(g, out) is True and ev(g, over) is False for p in _state_check(card, inst, st).patterns]
        elif inst["primitive"] != "Action" and name in csd5.guard_names(inst["_present"]) and ev(inst["_present"], out) is True and ev(inst["_present"], over) is False:
            tags += _patterns(m, inst)
    return {"most": most, "while": tags}


def _silence(card: Card, read: str, state: str, case: Case) -> dict:
    """What the proxy says so that a read of a start waits (`pending`), or ends with no usable answer (`failed`)."""
    said = (card.extras["reads"].get(read) or {}).get(state)
    if isinstance(said, dict) and not said.get("silent"):
        return _wire(said, case)[0]
    return {"kind": "drop"} if said or state == "failed" else {"kind": "pass", "delay": START_HOLD}


def _with(said) -> dict:
    """The `with:` of an answer, of a `pending:` or of a `failed:` that has one."""
    return dict(said.get("with") or {}) if isinstance(said, dict) else {}


def _beside(card: Card, wants: dict, case: Case) -> tuple[list[tuple], dict]:
    """(what the proxy says to the other questions of this start, what each of those reads is then), for a `with:`."""
    out, said = [], {}
    for read, name in wants.items():
        if " " in read:
            out.append((*read.split(" ", 1), _wire(name, case)[0]))
            continue
        more = card.extras["reads"].get(read) or {}
        answer = (more.get("answers") or {}).get(name)
        if read not in card.model.reads or answer is None and name not in ("pending", "failed"):
            raise SystemExit(f"{card.overlay and card.overlay.name}: `with: {{{read}: {name}}}` names no answer of a read of {card.id}")
        if answer is None:
            armed, is_then = _silence(card, read, name, case), {read: name}
        else:
            armed, is_then = _wire(answer, case)[0], {read: "ok", **{f"{read}.{k}": _val(v) for k, v in (answer.get("carries") or {}).items()}}
        more_out, more_said = _beside(card, _with(answer or more.get(name)), case)
        out, said = out + more_out, {**more_said, **said}
        out, said[read] = [*out, (*_route(card, "reads", read), armed)], is_then
    return out, said


def _walks_through(card: Card, said: dict) -> dict:
    """Where the app's own acts have come to, one after the other from the start on: each read it asks is what `said` has for it,
    or what the node of a run answers by itself (`own:`)."""
    m, env = card.model, {**_base_env(card.model), **{r: "idle" for r in card.model.reads}}
    acts = [a for a in m.instances if a["primitive"] == "Action" and _by_itself(card, a)]
    while asked := {e["ask"] for a in acts if ev(a["_present"], env) is True for e in a.get("effect") or [] if isinstance(e, dict) and env.get(e.get("ask")) == "idle"}:
        for r in asked:
            own = (card.extras["reads"].get(r) or {}).get("own") or {}
            env.update(said.get(r) or {r: "ok", **{f"{r}.{k}": _val(v) for k, v in own.items()}})
    return env


def _sent_before(card: Card, write: str) -> list[str]:
    """The writes that come before this one where the app sends it by itself (`after:`), from the one a press sends on."""
    out: list[str] = []
    while first := (card.extras["writes"].get(out[0] if out else write) or {}).get("after"):
        if first not in card.model.writes or first in (*out, write):
            raise SystemExit(f"{card.overlay and card.overlay.name}: writes.{out[0] if out else write}.after names `{first}`, which is no other write of {card.id}")
        out.insert(0, first)
    return out


def _issued_by(m, write: str) -> tuple[dict, dict, list]:
    """(the act or sheet that sends this write, the `issue:`, what it does before)."""
    return next((i, e, [x for x in effs[:n] if isinstance(x, dict)]) for i in m.instances for _, effs in m._effects(i)
                for n, e in enumerate(effs or []) if isinstance(e, dict) and e.get("issue") == write)


def _does(m, env: dict, effects: list) -> dict:
    """`env` after these effects set what they set."""
    env = {**env}
    for e in [e for e in effects if isinstance(e, dict)]:
        env.update({k: _val(v) for k, v in (e.get("set") or {}).items()})
        if e.get("toggle"):
            env[e["toggle"]] = "false" if env.get(e["toggle"]) == "true" else "true"
    return _alive(m, env)


def _offered(m, act: dict, env: dict) -> bool:
    """Would the app do this act of its own now, with no write under way?"""
    return ev(act["_present"], {**{w: "idle" for w in m.writes}, **env}) is True


def _in_turn(card: Card, writes: list[str], env: dict) -> dict | None:
    """The page as the last of `writes` is sent, each before it answered `done`; None where the app would not go on to it."""
    m = card.model
    for n, write in enumerate(writes):
        act, issue, pre = _issued_by(m, write)
        if n and not _offered(m, act, env):
            return None
        env = _does(m, env, pre + (list(issue.get("on_ok") or []) if write != writes[-1] else []))
    return env


def _goes_on(card: Card, write: str, env: dict) -> tuple[list[str], str]:
    """(writes, act): what the app sends by itself after this one was answered `done`, and the act by which it leaves the page then."""
    m, sent = card.model, []
    while nxt := next((w for w, more in card.extras["writes"].items() if more.get("after") == (sent or [write])[-1] and _offered(m, _issued_by(m, w)[0], env)), None):
        _, issue, pre = _issued_by(m, nxt)
        env, sent = _does(m, env, pre + list(issue.get("on_ok") or [])), [*sent, nxt]
        if any(isinstance(e, dict) and e.get("leave") for e in issue.get("on_ok") or []):
            return sent, ""
    leaves = [a for a in m.instances if a["primitive"] == "Action" and _by_itself(card, a) and any(isinstance(e, dict) and e.get("leave") for e in a.get("effect") or [])]
    return sent, next((a["id"] for a in leaves if _offered(m, a, env)), "")


def _pressed(m, act_id: str | None, rest: dict) -> dict:
    """`rest` after this act was pressed: what it sets besides asking (`new_chat` opens the picker and asks the contacts)."""
    env = {**rest}
    act = next((i for i in m.instances if i["primitive"] == "Action" and i["id"] == act_id), {})
    for e in [e for e in act.get("effect") or [] if isinstance(e, dict)]:
        env.update({k: _val(v) for k, v in (e.get("set") or {}).items()})
        if e.get("toggle"):
            env[e["toggle"]] = "false" if env.get(e["toggle"]) == "true" else "true"
    return env


#: How many presses, picks and typed words may lie between a page as it opens and the control a case presses.
WAY_MOST = 4


def _alive(m, env: dict) -> dict:
    """`env` with every local whose `lives_while` no longer holds back at the value it starts with."""
    gone = {n for n, b in m.locals.items() if n in env and ev(b["_lives"], env) is False}
    return {**env, **{n: m.init[n] for n in gone}} if gone else env


def _moves(card: Card, env: dict, sure: bool):
    """(step, the page after it) for everything a person can do on the page as `env` has it that sends nothing and leaves nothing.
    `sure`: only what the card says is there; else also what a read may have brought."""
    m = card.model
    for inst in m.instances:
        if inst.get("per") and not card.there(inst["per"]):
            continue
        prim, on = inst["primitive"], ev(inst["_present"], env)
        if on is False or (on is None and sure and not inst.get("per")) or ev(inst["_enabled"], env) is False:
            continue
        if prim == "Action":
            effects = inst.get("effect") or []
            if any(not isinstance(e, dict) or set(e) - {"set", "toggle", "drop", "ask"} for e in effects) or _by_itself(card, inst):
                continue
            after = _alive(m, _pressed(m, inst["id"], env))
            if after != env:
                yield ("press", inst), after
        elif prim == "Field" and not inst.get("per") and env.get(inst.get("var")) == "blank":
            yield ("type", inst), _alive(m, {**env, inst["var"]: "filled"})
        elif prim == "Choice" and not inst.get("per") and inst.get("var") in m.locals:
            for v in m.domain.get(inst["var"], []):
                if v != env.get(inst["var"]) and _option(m, inst, v):
                    yield ("pick", inst, v), _alive(m, {**env, inst["var"]: v})


def _way(card: Card, goal: dict, env: dict) -> tuple[list[tuple], dict] | None:
    """What a person does before `goal` is on the page and can be pressed, from the page as `env` has it, the shortest the card
    shows; and the page as it stands then. None: the card shows no way."""
    key = (goal["id"], goal["primitive"], tuple(sorted(env.items())))
    if key not in card.ways:
        card.ways[key] = _find_way(card, goal, env)
    found = card.ways[key]
    return found and ([*found[0]], {**found[1]})


def _find_way(card: Card, goal: dict, env: dict) -> tuple[list[tuple], dict] | None:
    ready = lambda e: ev(goal["_present"], e) is not False and ev(goal["_enabled"], e) is not False  # noqa: E731
    if ready(env):
        return [], env
    for sure in (True, False):
        seen, edge = {tuple(sorted(env.items()))}, [([], env)]
        for _ in range(WAY_MOST):
            further = []
            for steps, e in edge:
                for step, after in _moves(card, e, sure):
                    key = tuple(sorted(after.items()))
                    if step[1] is goal or key in seen:
                        continue
                    seen.add(key)
                    if ready(after):
                        return [*steps, step], after
                    further.append(([*steps, step], after))
            edge = further
    return None


def _opens_to(card: Card, env: dict, touched: set[str]):
    """(acts, page): the headers a person presses, at most two, before a page that asked by itself shows what came of it."""
    opens = lambda step: step[0] == "press" and not step[1].get("per") and _patterns(card.model, step[1]) and all(set(e) <= {"set", "toggle"} for e in step[1].get("effect") or [])  # noqa: E731
    edge = [([], env)]
    for _ in range(2):
        edge = [([*acts, step[1]], after) for acts, e in edge for step, after in _moves(card, e, True) if opens(step) and step[1] not in acts]
        for acts, after in edge:
            expect, one_of, _, _ = _view_for(card, after, touched)
            if expect or one_of:
                return acts, after
    return None


def _to_rest(m) -> list[list[str]]:
    """What puts a screen back as it opens, by the card: the cancel of each ConfirmSheet, and each act that is not there at
    rest and only sets locals to the value they start with. A case that opened something leaves it open for the next one."""
    rest, out = _base_env(m), []
    for inst in m.instances:
        if inst["primitive"] == "ConfirmSheet":
            out.append(_patterns(m, inst, "cancel"))
        elif inst["primitive"] == "Action" and not inst.get("per") and ev(inst["_present"], {**rest, **{d: "idle" for d in _drops(inst)}}) is False:
            sets = {}
            for e in inst.get("effect") or []:
                if not isinstance(e, dict) or set(e) - {"set", "drop"}:
                    break                                     # it asks, sends, opens or toggles something: not only a way back
                sets.update(e.get("set") or {})
            else:                                             # (one that only drops a read closes what that read had opened)
                if inst.get("effect") and all(rest.get(k) == _val(v) for k, v in sets.items()):
                    out.append(_patterns(m, inst))
    return [p for p in out if p]


def _drops(act: dict) -> list[str]:
    """The reads this act lets go of."""
    return [d for e in act.get("effect") or [] if isinstance(e, dict) for d in ([e["drop"]] if isinstance(e.get("drop"), str) else e.get("drop") or [])]


def _asks(act: dict, read: str, asked: list | None = None) -> bool:
    """Does this act make the page ask the read? One the overlay names (`asked:`) may also drop it: the page then asks by itself."""
    return any(isinstance(e, dict) and e.get("ask") == read for e in act.get("effect") or []) or (act["id"] in (asked or []) and read in _drops(act))


def _read_trigger(card: Card, read: str):
    """An act that asks the read from a control always on screen, else opening the screen."""
    m = card.model
    if card.screen in started():
        return {"start": True}
    asked = (card.extras["reads"].get(read) or {}).get("asked")
    acts = [i for i in m.instances if i["primitive"] == "Action" and (not i.get("per") or card.there(i["per"])) and _asks(i, read, asked)]
    if asked:
        acts = [a for a in acts if a["id"] in asked]
        if "open" in asked and not acts:
            return {"open": True}
        if "start" in asked:
            return {"start": True}
    # an act whose own `present:` is undecided at rest is not a trigger this module can count on
    by_itself = [a for a in acts if _opens(m, a) or (_by_itself(card, a) and ev(a["_present"], _base_env(m)) is not False)]
    # a row's own guard names facts of the row, which this module does not know: the driver says so when no row offers it
    rest = _opened_env(m)
    sure = [a for a in acts if a not in by_itself and (ev(a["_present"], rest) is True or (a.get("per") and ev(a["_present"], rest) is not False))]
    if sure:
        return {"click": _patterns(m, sure[0]), "act": sure[0]["id"], **({"per": sure[0]["per"]} if sure[0].get("per") else {})}
    if by_itself:
        return {"open": True}
    if acts and all(ev(a["_present"], {**_base_env(m), read: "idle"}) is False for a in acts):
        return None                                           # it is asked once something is typed or picked, not on opening
    blocks = [sb for sb in state_blocks(m) if sb.get("of") == read]
    if blocks and all("idle" not in sb.get("_states", {}) for sb in blocks):
        return {"open": True}
    return None


def _press_behind(card: Card, act: dict) -> dict | None:
    """The act a person presses for this one to happen: itself, or, where the app acts by itself once a read has answered
    (`look_asks` opens the sheet when no chat was found), the act that asks that read."""
    if not _by_itself(card, act):
        return act
    waits = {n.split(".")[0] for n in csd5.guard_names(act["_present"])} & set(card.model.reads)
    asks = [a for a in card.model.instances if a["primitive"] == "Action" and a is not act and not _by_itself(card, a)
            and any(isinstance(e, dict) and e.get("ask") in waits for e in a.get("effect") or [])]
    return next((a for a in asks if not a.get("per") or card.there(a["per"])), asks[0] if asks else None)


def _read_way(card: Card, read: str, start: dict):
    """(trigger, steps, page): the act that asks this read once something was opened, picked or typed, by the shortest way there is."""
    m, found = card.model, []
    asked = (card.extras["reads"].get(read) or {}).get("asked")
    for a in m.instances:
        if (a["primitive"] == "Action" and _asks(a, read, asked)
                and (not asked or a["id"] in asked) and (not a.get("per") or card.there(a["per"])) and not _by_itself(card, a)):
            if way := _way(card, a, start):
                found.append((a, *way))
    if not found:
        return None
    a, steps, page = min(found, key=lambda f: len(f[1]))
    return {"click": _patterns(m, a), "act": a["id"], **({"per": a["per"]} if a.get("per") else {})}, steps, page


def _typed_text(card: Card, name: str, real: bool, kind: str = "") -> str | None:
    """What is typed for this local: the overlay's example (the one for this kind of answer, where it has one per kind), or
    filler words where the node never gets to judge them."""
    ex = (card.extras["local"].get(name) or {}).get("example")
    if isinstance(ex, dict):
        ex = ex.get(kind) if real else ex.get(kind, next(iter(ex.values()), None))
    if ex is None or (not real and RUN_WORDS.search(str(ex))):  # the run's own words are for its own node, and for nobody else
        return None if real else PLACEHOLDER
    return str(ex)


def _answer_for(card: Card, read: str, fits, rest: dict):
    """The proposed `answers:` entry for which `fits(entry, env)`, with its env: the one this run's home can give, if there is one."""
    found = []
    for name, a in ((card.extras["reads"].get(read) or {}).get("answers") or {}).items():
        env = {**rest, read: "ok", **{f"{read}.{k}": _val(v) for k, v in (a.get("carries") or {}).items()}}
        if fits(a, env):
            found.append((name, a, env))
    can = [f for f in found if (f[1].get("real") in card.have if "real" in f[1] else f[1].get("absent") not in card.have)]
    return (can or found or [None])[0]


def _wire(answer: dict, case: Case):
    """A proposed answer as the proxy's arm document, and the reason it must show (if it is a refusal)."""
    status = int(answer.get("status") or 200)
    body = answer.get("body")
    reason = None
    if answer.get("keyed_on") == "none":                      # a sentence and no id: the words are looked for only where they are given
        body = {"detail": answer.get("words") or REFUSAL_WORDS} if body is None else body
        reason = {"id": str(answer["words"]), "words": str(answer["words"])} if answer.get("words") else None
    elif answer.get("keyed_on"):
        rid = (answer.get("reasons") or ["csd.case.refused"])[0]
        if ":" in case.outcome:
            rid = case.outcome.split(":", 1)[1]
        own = (answer.get("by_id") or {}).get(rid) or {}       # where the server says this one id otherwise than the rest
        answer = {**answer, **own}
        status, body = int(answer.get("status") or 200), answer.get("body")
        *into, last = str(answer["keyed_on"]).split(".")
        said = {last: rid, **({} if isinstance(body, dict) else {k: REFUSAL_WORDS for k in ("detail", "error") if k not in (last, *into)})}
        for k in reversed(into):
            said = {k: said}
        body = _merge(said, body) if isinstance(body, dict) else said
        reason = {"id": rid, "words": str(answer.get("words") or REFUSAL_WORDS)}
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
    for name in re.findall(r"<(\w+)>", " ".join(card.opened_by.get("press") or [])):
        if not card.there(name):
            return Underivable(case, R_GIVEN, f"this part of `{screen}` is opened from the row of a `{name}`: {card.owes(name)}")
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
        came = (card.extras["reads"].get(read) or {}).get("comes_by")
        via = tuple(came.split(" ", 1)) if came else _route(card, "reads", read)
        here = (card.extras["reads"].get(read) or {}).get("here") if via is None and case.outcome == "ok" else None
        if here:
            via = NOTHING
        if via is None:
            v = m.reads[read].get("via")
            return Underivable(case, R_VIA, f"reads.{read}.via" + (" is `local`: no route to answer for" if v == "local" else " is missing"))
        if card.elsewhere("reads", read):
            return Underivable(case, R_BUILD, card.elsewhere("reads", read))
        for why, outcomes in ((card.extras["reads"].get(read) or {}).get("not_here") or {}).items():
            if case.outcome in outcomes:
                return Underivable(case, R_BUILD, f"reads.{read}: {case.outcome} is not drawn by this card on `{screen}`: {why}")
        if unseen := (card.extras["reads"].get(read) or {}).get("unseen"):
            return Underivable(case, R_TRIGGER, f"read `{read}`: {unseen}")
        if card.needs("reads", read):
            return Underivable(case, R_GIVEN, card.needs("reads", read))
        if "{" in via[1] and not card.there(via[1]):
            return Underivable(case, R_GIVEN, f"reads.{read}.via `{via[1]}` names an object: {card.owes(via[1])}")
        trig = _read_trigger(card, read)
        more = card.extras["reads"].get(read) or {}
        asking = [i for i in m.instances if i["primitive"] == "Action" and _asks(i, read, more.get("asked"))]
        gone = _only_elsewhere(m, [sb] if sb else [], {}) or _only_elsewhere(m, asking, {read: "idle"})
        if gone:
            return Underivable(case, R_BUILD, f"reads.{read}: {gone}")
        # an act that waits for typed words, or for something to be opened: what a person does first is part of the run
        page, way = {**_opened_env(m), read: "idle"}, []
        act = next((a for a in asking if trig and a["id"] == trig.get("act")), None)
        over = [n for n in m.reads[read].get("of") or [] if n in m.locals and m.locals[n]["type"] == "text" and page.get(n) == "blank"]
        guessed = trig == {"open": True} and over and not any(_by_itself(card, a) or _on_opening(m, a, read) for a in asking)
        if trig is None or guessed or (act is not None and ev(act["_enabled"], page) is False):
            trig, way, page = _read_way(card, read, page) or (trig, [], page)
        if trig is None:
            return Underivable(case, R_TRIGGER, f"reads.{read}: no act asks it from a control that is always present or that the card shows a way to, and its StateBlock has an `idle` state (or it has none), so opening the screen does not ask it. Proposed: reads.{read}.asked")
        rest = {k: v for k, v in page.items() if k != read} if "click" in trig else _base_env(m)
        env = pressed = _pressed(m, trig.get("act"), rest)
        plan = Plan(case, screen or "", via[0], via[1], {}, trig, rest=rest, way=way)
        plan.given |= ({card.there(via[1]), card.there(trig.get("per")), more.get("needs")} | {card.there(s[1].get("per")) for s in way}) - {None}
        touched = {read} | {s for s in m.slots if s.startswith(read + ".")}
        by_start, wants, takes = screen in started(), dict(more.get("with") or {}), more.get("takes") if case.outcome == "failed" else None
        if case.kind == "read" and "." not in case.member and case.outcome == "failed":
            env[read] = "failed"
            plan.answer = _silence(card, read, "failed", case)
            wants.update(_with(more.get("failed")))
            if more.get("failed") == "all":
                plan.beside = [(v, p) for v, p in (a.split(" ", 1) for a in more.get("also") or [])]
        elif case.kind == "read" and "." not in case.member and case.outcome == "ok":
            env[read] = "ok"
            env.update({f"{read}.{k}": _val(v) for k, v in (more.get("own") or {}).items()})
            plan.answer = {"kind": "none"} if here else {"kind": "pass"}
        elif case.kind == "state" and csd5.load_registry(_CFG.registry)["states"].get(case.outcome, {}).get("outcome") == "pending":
            env[read] = "pending"
            plan.answer = _silence(card, read, "pending", case) if by_start else {"kind": "pass", "delay": PENDING_HOLD}
            plan.hold = not by_start                          # a start is judged while it waits, and the answer let go when the case ends
            wants.update(_with(more.get("pending")))
        else:
            if case.kind == "state":
                got = _answer_for(card, read, lambda _, env: ev(sb["_states"][case.outcome], env) is True, pressed)
                want = f"state `{case.outcome}` of {sb['id']}"
            else:
                carry, val = case.member.split(".", 1)[1], case.outcome.split(":")[0]
                got = _answer_for(card, read, lambda a, _: _val((a.get("carries") or {}).get(carry)) == val, pressed)
                want = f"`{case.member}` = `{val}`"
            if got is None:
                return Underivable(case, R_ANSWER, f"reads.{read}.answers: the card does not say what the node sends for {want} (a status, a body, and the carried values it means)")
            name, a, env = got
            wants.update(_with(a))
            takes = a.get("takes")
            if a.get("never"):
                return Underivable(case, R_NEVER, f"reads.{read}.answers.{name}: {a['never']}")
            if a.get("fixture"):
                return Underivable(case, R_GIVEN, f"reads.{read}.answers.{name} names fixture `{a['fixture']}`, which this prototype does not run")
            if "real" in a or "absent" in a:                  # the node's own answer, on a home that holds the thing, or holds none
                if a.get("real", a.get("absent")) not in things():
                    raise SystemExit(f"{card.overlay and card.overlay.name}: reads.{read}.answers.{name} names no thing of given.yaml")
                if "real" in a and a["real"] not in card.have:
                    return Underivable(case, R_GIVEN, f"reads.{read}.answers.{name}: this home holds no `{a['real']}`")
                if "absent" in a and a["absent"] in card.have:
                    return Underivable(case, R_GIVEN, f"reads.{read}.answers.{name}: this home holds a `{a['absent']}`")
                plan.answer = {"kind": "pass"}
                plan.given |= {a["real"]} if "real" in a else set()
            elif a.get("silent"):
                plan.answer, plan.times = {"kind": "drop"}, int(a["silent"])
            elif "refused" in name and not a.get("keyed_on"):
                return Underivable(case, R_KEYED, f"reads.{read}.answers.{name}.keyed_on")
            else:
                plan.answer, plan.reason = _wire(a, case)
            if a.get("route"):                                # one of the other requests the card folds into this read
                if a["route"] not in (more.get("also") or []):
                    raise SystemExit(f"{card.overlay and card.overlay.name}: reads.{read}.answers.{name}.route `{a['route']}` is none of the read's `also:`")
                plan.verb, plan.path = a["route"].split(" ", 1)
                if "{" in plan.path and not card.there(plan.path):
                    return Underivable(case, R_GIVEN, f"reads.{read}.answers.{name}.route `{a['route']}` names an object: {card.owes(plan.path)}")
                plan.given |= {card.there(plan.path)} - {None}
            plan.notes.append(f"answer `{name}`")
        for name in [s[1]["var"] for s in way if s[0] == "type"]:
            text = _typed_text(card, name, plan.answer == {"kind": "pass"})
            if text is None:
                return Underivable(case, R_EXAMPLE, f"local.{name}.example: `{read}` is asked over typed words, this case is the REAL node's answer, and the card gives no words the node knows")
            plan.words[name] = text
        if by_start:
            beside, said = _beside(card, wants, case)
            plan.beside += beside
            said[read] = {k: v for k, v in env.items() if k == read or k.startswith(read + ".")}
            env, waiting = _walks_through(card, said), _walks_through(card, {**said, read: {read: "pending"}})
            if env[read] == "idle":
                return Underivable(case, R_TRIGGER, f"reads.{read}: on this start the app's own acts never come to ask it")
            out = [a for a in m.instances if a.get("_leaves") and ev(a["_present"], env) is True]
            if out and any(ev(a["_present"], waiting) is True for a in out):
                return Underivable(case, R_VIEW, f"`{out[0]['id']}` leaves {screen} on this start whatever `{read}` comes to: nothing of it can be read there. Proposed: reads.{read}.with")
            plan.left_by = [a["id"] for a in out]
        plan.expect, plan.one_of, plan.forbid, plan.indistinct = _view_for(card, env, touched) if not plan.left_by else ([], [], [], [])
        if not plan.expect and not plan.one_of and not by_start and (opened := _opens_to(card, env, touched)):
            presses, env = opened
            plan.expect, plan.one_of, plan.forbid, plan.indistinct = _view_for(card, env, touched)
            seen_as = [t for c in plan.expect + plan.one_of for t in [*c.patterns, *([c.root] if c.root else [])]]
            plan.then = [{"tags": _patterns(m, a), "shows": _patterns(m, presses[n + 1]) if n + 1 < len(presses) else seen_as, "card_act": a["id"]}
                         for n, a in enumerate(presses)]
        if not plan.expect and not plan.one_of and more.get("quiet"):
            _view_of_a_quiet_page(card, plan, env, touched)
        if takes:
            plan.takes = _still_out(card, read, int(takes), env)
        shown = [i for i in m.instances if i["primitive"] != "Action"]
        if plan.answer == {"kind": "pass"} and shown and all(i.get("per") for i in shown):
            if not card.there(shown[0]["per"]):
                return Underivable(case, R_GIVEN, f"the whole card is drawn over a `{shown[0]['per']}`: {card.owes(shown[0]['per'])}")
            plan.given.add(card.there(shown[0]["per"]))
        if not plan.expect and not plan.one_of and not plan.stands and not plan.left_by:
            return Underivable(case, R_VIEW, f"csd:view: no instance's guard is decided by `{read}` = `{env.get(read)}` (the outcome is drawn nowhere the card says)")
        return plan

    # ── a write, or the local a write's branch sets ─────────────────────────
    branch_of = {"done": "on_ok", "refused": "on_refused", "failed": "on_fail"}
    outcome, _, kind = case.outcome.partition(":")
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
        # `<x>_result = v`: the branch that sets it names the write and the outcome, and one that has a branch per kind the kind too
        sets = lambda effs: any(isinstance(e, dict) and _val((e.get("set") or {}).get(case.member)) == outcome for e in effs or [])  # noqa: E731
        pairs = [(i, b, k) for i in issuers for b in csd5.BRANCHES
                 for k, effs in ((i[2].get("_ok_kinds") or {"": i[2].get(b)}) if b == "on_ok" else {"": i[2].get(b)}).items() if sets(effs)]
        named = sorted({(i[2]["issue"], b, k) for i, b, k in pairs})
        if not named:
            return Underivable(case, R_MEMBER, f"local `{case.member}` = `{outcome}`: no `issue:` branch sets it, so the card does not say which answer of which write this is")
        word = {v: k for k, v in branch_of.items()}
        if len(named) > 1:                                    # each is a run of its write's own; the first that can be run shows the value
            first = None
            for w, b, k in named:
                k = k or (case.outcome.partition(":")[2] if b == "on_refused" else "")     # the reason the case is about
                got = derive(card, Case(case.id, case.card, w, "write", word[b] + (f":{k}" if k else ""), case.source), hops)
                if isinstance(got, Plan):
                    got.case = case
                    got.notes.append(f"`{case.member}` = `{outcome}` is set by {len(named)} branches; run as `{w}` = {word[b]}")
                    return got
                first = first or got
            return Underivable(case, first.reason, first.missing)
        write, branch, kind = named[0]
        cands = [i for i, b, k in pairs if (b, k) == (branch, kind)]
        outcome = word[branch]
    if branch is None:
        return Underivable(case, R_MEMBER, f"`{case.member}` = `{outcome}` is not done, refused or failed")
    w = m.writes[write]
    via = _route(card, "writes", write)
    more = card.extras["writes"].get(write) or {}
    here = more.get("here") if via is None and outcome == "done" else None
    if here:
        via = NOTHING
    if via is None:
        if more.get("never"):
            return Underivable(case, R_NEVER, f"`{write}` is never run: {more['never']}")
        return Underivable(case, R_VIA, f"writes.{write}.via" + (" is `local`" if w.get("via") == "local" else " is missing"))
    if more.get("comes_by"):
        via = tuple(more["comes_by"].split(" ", 1))
    if not cands:
        return Underivable(case, R_TRIGGER, f"csd:acts: nothing issues write `{write}`")
    if card.elsewhere("writes", write):
        return Underivable(case, R_BUILD, card.elsewhere("writes", write))
    kinds = list(cands[0][2].get("_ok_kinds") or {})
    says = (more.get("done") or {}).get(kind) if kinds else more.get("done")       # what comes back for this `done`, if the overlay says it
    if outcome == "done" and more.get("never") and not (says and "real" not in says):
        return Underivable(case, R_NEVER, f"`{write}` = done is never run: {more['never']}")
    if card.needs("writes", write):
        return Underivable(case, R_GIVEN, card.needs("writes", write))
    if outcome == "done" and kinds:
        if kind not in kinds:
            return Underivable(case, R_MEMBER, f"`{write}` = done has the kinds {kinds}, and the case names none of them")
    if outcome == "done" and says and "real" in says:
        if says["real"] not in things():
            raise SystemExit(f"{card.overlay and card.overlay.name}: writes.{write}.done names `{says['real']}`, which given.yaml does not describe")
        if says["real"] not in card.have:
            return Underivable(case, R_GIVEN, f"writes.{write}.done{'.' + kind if kind else ''}: this home holds no `{says['real']}`")
    real = outcome == "done" and not (says and "real" not in says)                 # the node itself answers, so it must like what is sent
    if "{" in via[1] and not card.there(via[1]):
        return Underivable(case, R_GIVEN, f"writes.{write}.via `{via[1]}` names an object: {card.owes(via[1])}")
    earlier, own = _sent_before(card, write), cands[0]
    if earlier:                                               # a person presses what sends the first; the app goes on from its answer
        unsaid = next((n for n in [*earlier, *([write] if real else [])] if "real" in (d := (card.extras["writes"].get(n) or {}).get("done") or {"real": ""})), None)
        if unsaid:
            return Underivable(case, R_ANSWER, f"writes.{unsaid}.done: `{write}` comes after it or is it, and nothing says what the proxy answers")
        cands = [i for i in issuers if i[2]["issue"] == earlier[0]]
    gone = _only_elsewhere(m, [i[0] for i in cands], {})
    if gone:
        return Underivable(case, R_BUILD, f"writes.{write}: {gone}")
    free = [i for i in cands if not i[0].get("per")] or [i for i in cands if card.there(i[0].get("per"))]
    if not free:
        return Underivable(case, R_GIVEN, f"write `{write}` is issued only from `{cands[0][0]['id']}`, drawn per `{cands[0][0].get('per')}`: {card.owes(cands[0][0].get('per'))}")
    inst, key, issue, pre = free[0]
    needs = {card.there(via[1]), card.there(inst.get("per")), more.get("needs"), (says or {}).get("real") if outcome == "done" else None} - {None}
    trigger: dict = {"issue": write}
    if inst["primitive"] == "ConfirmSheet":
        opening = [_press_behind(card, a) for a in m.instances if a["primitive"] == "Action"
                   and any(isinstance(e, dict) and e.get("open") == inst["id"] for e in a.get("effect") or [])]
        openers = [a for a in opening if a is not None and (not a.get("per") or card.there(a["per"]))]
        if not openers:
            per = [a for a in opening if a is not None and a.get("per")]
            if per:
                return Underivable(case, R_GIVEN, f"write `{write}` is sent from sheet `{inst['id']}`, opened only from `{per[0]['id']}`, drawn per `{per[0].get('per')}`: {card.owes(per[0].get('per'))}")
            return Underivable(case, R_TRIGGER, f"write `{write}` is sent from sheet `{inst['id']}`, which no act opens")
        if more.get("sent_by") == "opener":                   # the card asks first, the app does not: a gap says so
            trigger.update(press=_patterns(m, openers[0]), act=openers[0]["id"], per=openers[0].get("per"))
        else:
            trigger.update(open=_patterns(m, openers[0]), press=_patterns(m, inst, "confirm"), act=f"{openers[0]['id']} -> {inst['id']}.confirm", per=openers[0].get("per"))
        guard_inst = openers[0]
        needs |= {card.there(guard_inst.get("per"))} - {None}
    else:
        trigger.update(press=_patterns(m, inst), act=inst["id"], per=inst.get("per"))
        guard_inst = inst
        if then := more.get("then_press"):
            trigger.update(open=trigger["press"], press=[csd5.tag_pattern(t) for t in then], act=f"{inst['id']} -> {then[0]}")
    rest = _opened_env(m)
    env = {**rest}
    plan = Plan(case, screen or "", via[0], via[1], {}, trigger, given=set(needs), rest=rest)
    if once := more.get("once"):
        got = derive(card, Case(case.id, case.card, once, "write", "done", case.source), hops) if once in m.writes and once != write else None
        if got is None:
            raise SystemExit(f"{card.overlay and card.overlay.name}: writes.{write}.once names `{once}`, which is no other write of {card.id}")
        if isinstance(got, Underivable) or got.answer.get("kind") != "status":
            return Underivable(case, *((got.reason, f"`{write}` comes after `{once}` = done, and that one is not derivable: {got.missing}") if isinstance(got, Underivable)
                                       else (R_ANSWER, f"writes.{once}.done: `{write}` comes after it, and nothing says what the proxy answers")))
        plan.lead, env = got, {**got.end}
        plan.beside.append((got.verb, got.path, got.answer))
    if earlier and _in_turn(card, [*earlier, write], env) is None:      # the app goes on to it only over an answer given on the page
        pick = next(((i, v) for i in m.instances if i["primitive"] == "Choice" and not i.get("per") and ev(i["_present"], env) is not False
                     for v in m.domain.get(i.get("var"), []) if _in_turn(card, [*earlier, write], {**env, i["var"]: v}) is not None), None)
        if pick is None:
            return Underivable(case, R_TRIGGER, f"write `{write}`: the app sends it by itself where `{own[0].get('present')}`, and no one choice of the page makes that true after `{earlier[-1]}`")
        plan.picks.append((pick[0]["var"], _option(m, *pick), pick[1]))
        env[pick[0]["var"]] = pick[1]
    for name in m.writes[(earlier or [write])[0]].get("sends") or []:
        loc = m.locals.get(name)
        if loc is None or name in m.filled or (card.extras["local"].get(name) or {}).get("untyped") or (plan.lead and env.get(name) == "filled"):
            continue   # a context value, a read's value, or what the way in has filled: nothing to type
        fld = next((i for i in m.instances if i["primitive"] in ("Field", "Choice") and i.get("var") == name and not i.get("per")), None)
        if loc["type"] != "text" or fld is None or fld["primitive"] != "Field":
            ex = (card.extras["local"].get(name) or {}).get("example")
            if fld is not None and fld["primitive"] == "Choice":
                drawn = {t: s for s, t in m.tags(fld)}
                options = [v for v in m.domain.get(name, []) if v != env.get(name) and any(t.endswith(f".{v}") for t in drawn)]
                ex = ex.get(kind) if isinstance(ex, dict) else ex
                pick = _val(ex) if ex is not None else next((v for v in options if v not in ("none", "blank", "unset")), None) if not real else None
                if pick is not None and pick != env.get(name):
                    plan.picks.append((name, _option(m, fld, pick), pick))
                    env[name] = pick
                if pick is not None or env.get(name) not in ("none", "blank", "unset"):
                    continue                                  # picked, or it starts on a value that can be sent
            if loc["type"] == "text" or ex is None:
                return Underivable(case, R_EXAMPLE, f"write `{write}` sends `{name}` ({loc['type']}), which this module cannot put a value in: no Field edits it" + ("" if loc["type"] == "text" else f", or no local.{name}.example says which value"))
            continue
        text = _typed_text(card, name, real, kind)
        if text is None:
            return Underivable(case, R_EXAMPLE, f"local.{name}.example: `{write}` = {case.outcome if case.member == write else outcome} is the REAL node's answer, and the card gives no value the node accepts for `{name}`")
        plan.fills.append((name, _patterns(m, fld), text))
        env[name] = "filled"
    if outcome == "done" and kinds and says is None and not any(kind in ex for n in w.get("sends") or [] if isinstance(ex := (card.extras["local"].get(n) or {}).get("example"), dict)):
        return Underivable(case, R_ANSWER, f"writes.{write}.done.{kind}: the node gives one of {kinds}, and nothing says when it gives this one (an answer said by the proxy, `real: <thing>`, or an example for the kind)")
    # locals the trigger's own guard needs: a control that is not on screen is opened by the act that sets them
    need = csd5.guard_names(guard_inst["_present"]) & set(m.locals)
    plan.trigger["openers"] = [_patterns(m, a) for a in m.instances if a["primitive"] == "Action" and (not a.get("per") or card.there(a["per"])) and a is not guard_inst
                               and (ev(a["_present"], rest) is True or (a.get("per") and ev(a["_present"], rest) is not False))
                               and any(isinstance(e, dict) and (set((e.get("set") or {})) | {e.get("toggle")}) & need for e in a.get("effect") or [])
                               and ev(guard_inst["_present"], _alive(m, _pressed(m, a["id"], env))) is not False]
    plan.trigger["openers"] += [_patterns(m, a) for f in more.get("first") or [] for a in m.instances if a["id"] == f and a["primitive"] == "Action"]
    plan.trigger["opener_per"] = {_patterns(m, a)[0]: a["per"] for a in m.instances if a["primitive"] == "Action" and a.get("per") and _patterns(m, a)}
    # more than one press away, or behind something typed or picked: the way there, step by step
    way = _way(card, guard_inst, env)
    if way is None and not plan.trigger["openers"] and ev(guard_inst["_present"], env) is False:
        rows = [a["per"] for a in m.instances if a["primitive"] == "Action" and a.get("per") and not card.there(a["per"])
                and any(isinstance(e, dict) and (set(e.get("set") or {}) | {e.get("toggle")}) & need for e in a.get("effect") or [])]
        if rows:
            return Underivable(case, R_GIVEN, f"write `{write}`: `{guard_inst['id']}` is there once the row of a `{rows[0]}` was pressed: {card.owes(rows[0])}")
        return Underivable(case, R_TRIGGER, f"write `{write}`: `{guard_inst['id']}` is not on the page as it opens (`present: {guard_inst.get('present')}`), and the card shows no way to it")
    if way and way[0]:
        env = way[1]
        if len(way[0]) > 1 or way[0][0][0] != "press" or not plan.trigger["openers"]:
            plan.way, plan.trigger["openers"] = way[0], []
            plan.given |= {card.there(s[1].get("per")) for s in way[0]} - {None}
            plan.words = {s[1]["var"]: _typed_text(card, s[1]["var"], False, kind) for s in way[0] if s[0] == "type"}
    if outcome == "failed":
        plan.answer = {"kind": "drop"}
        if more.get("takes"):
            plan.takes = _still_out(card, write, int(more["takes"]), env)
    elif here:
        plan.answer = {"kind": "none"}
    elif outcome == "done":
        plan.answer = {"kind": "pass"} if real else _wire(says, case)[0]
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
        plan.answer, plan.reason = _wire({**ref, "keyed_on": keyed}, case)
    before = dict(env)
    if earlier:
        env = _in_turn(card, [*earlier, write], env)
        issue, pre = own[2], own[3]
    then = (issue.get("_ok_kinds") or {}).get(kind) if outcome == "done" and kinds else issue.get(branch)
    for e in pre + list(then or []):
        for k, v in (e.get("set") or {}).items():
            env[k] = _val(v)
        if e.get("toggle"):
            env[e["toggle"]] = "false" if env.get(e["toggle"]) == "true" else "true"
        if e.get("ask") in m.reads and _route(card, "reads", e["ask"]):
            plan.asks.append((e["ask"], *_route(card, "reads", e["ask"])))
        if e.get("leave"):
            plan.notes.append("the branch leaves the screen")
    env = plan.end = _alive(m, env)                            # a text goes with the part of the page it lives in
    if outcome == "done" and (earlier or any(x.get("after") == write for x in card.extras["writes"].values())):
        later, by = _goes_on(card, write, env)
        if mute := next((n for n in later if "status" not in (card.extras["writes"][n].get("done") or {})), None):
            return Underivable(case, R_ANSWER, f"writes.{mute}.done: the app sends it by itself after `{write}` = done, and nothing says what the proxy answers")
        plan.sends, plan.left_by = [(n, *_route(card, "writes", n)) for n in later], [by] * bool(by)
        if later and not by:
            plan.notes.append("the branch leaves the screen")
    else:
        later = []
    for n in [*earlier, *later]:
        plan.beside.append((*_route(card, "writes", n), _wire(card.extras["writes"][n]["done"], case)[0]))
    touched = {k for k in env if env[k] != before.get(k)}
    again = {read for read, _, _ in plan.asks}
    for name, _, _ in plan.fills:
        if not {n.split(".")[0] for n in csd5.guard_names(m.locals[name]["_lives"])} & again:
            plan.keeps[name] = env.get(name) != "blank"       # else its part of the page goes while the read is asked again: not said
    # the write's own values are in play too: what was typed is `filled` before and after unless the branch blanks it
    new = {e["ask"] for e in pre + list(then or []) if e.get("ask") in m.reads} - _asked_before(m, plan.way or [])
    plan.expect, plan.one_of, plan.forbid, plan.indistinct = _view_for(card, env, touched, rest, new) if touched else ([], [], [], [])
    leaves = bool(plan.left_by) or any("leaves the screen" in n for n in plan.notes)
    if leaves:
        plan.keeps = {}                                       # the fields stay behind on the page that was left
    drew = bool(plan.expect or plan.forbid)
    if leaves and (earlier or later or not card.opened_by):   # and what the page drew is not there to be read (a part of a page closes, and the page stays)
        plan.expect, plan.one_of, plan.forbid, plan.indistinct = [], [], [], []
    # that a page is left is enough where it would have drawn the yes, where the next case starts from a sign-in of its own, or the page
    # stands on answers of the run's; elsewhere a yes that shows nothing else would only use up what the cases after it need (the one chat of the home)
    if not plan.expect and not plan.forbid and not plan.asks and not plan.keeps and not (leaves and (drew or screen in signed_out() or answered(screen))):
        return Underivable(case, R_VIEW, f"csd:acts: `{write}` {branch} changes nothing the card draws (effects: {then or []}): the outcome is drawn nowhere")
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


def _sentence(reason_id: str) -> str | None:
    """The English the app has for a node's reason id: by its whole name, else as a path (`notes.empty_body`)."""
    doc = json.loads((ROOT / "client/shared/src/desktopMain/resources/localization/en.json").read_text(encoding="utf-8"))
    if isinstance(doc.get(reason_id), str):
        return doc[reason_id]
    for part in reason_id.split("."):
        doc = doc.get(part) if isinstance(doc, dict) else None
    return doc if isinstance(doc, str) else None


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


def survey(card_id: str, hops: dict | None, overlay: Path | None = None, about: dict | None = None):
    """[(case, Plan | Underivable)] for one card. `about` is what is known of the run: {"mode": "node", "window": "wide"}."""
    card = load_card(card_id, overlay, about=about)
    if card.model is None:
        whole = Case(f"{card_id} *", card_id, "*", "card", "*", "card")
        return card, [(whole, Underivable(whole, R_CSD5, card.why))]
    return card, [(c, _walk_owes(card, derive(card, c, hops), hops or {})) for c in cases_of(card)]


def _narrower(card: Card, c: Check) -> list[str]:
    """The tags of the card's other parts that this one's wide old tag would take in too (`card_$id` and `card_skills_editor`)."""
    m, wide = card.model, [p for p in c.patterns if ".+" in p]
    if not wide:
        return []
    out = set()
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            pats = [p for st in inst.get("_states", {}) for p in _state_check(card, inst, st).patterns]
        else:
            pats = _patterns(m, inst)
        if f"{inst['primitive']} {inst['id']}" != c.what and not c.what.startswith(f"{inst['id']} in state "):
            out |= {q for q in pats for p in wide if len(q.replace(".+", "")) > len(p.replace(".+", ""))
                    and re.fullmatch(p, re.sub(r"\\(.)", r"\1", q.replace(".+", "x")))}
    return sorted(out)


def _drawn_fact(c: Check, expect: str, at_rest_false: bool = False, but: Iterable[str] = ()) -> dict:
    f = {"kind": "drawn", "what": c.what, "tags": c.patterns, "expect": expect, "card_line": c.where, **({"but": list(but)} if but else {})}
    if c.value is not None:
        f["state"] = {"root": c.root, "value": c.value}
    if c.said:
        f["said"] = {"tag": c.said[0], "any_of": c.said[1]}
    if at_rest_false:
        f["ruled_out_at_rest"] = True
    return f


def _card_tags(card: Card) -> list[str]:
    """Patterns of every tag the card ties to an outcome (StateBlock states, instances with a `present:`)."""
    m, pats = card.model, set()
    for inst in m.instances:
        if inst["primitive"] == "StateBlock":
            was = inst.get("was") if isinstance(inst.get("was"), dict) else {}
            olds = [o for v in was.values() for o in ([v] if isinstance(v, str) else v or [])]
            pats |= {csd5.tag_pattern(o) for o in [*olds, *([inst["was"]] if inst.get("_said_as") else [])]} | {csd5.tag_pattern(t) for _, t in m.tags(inst)}
        elif inst.get("present") is not None and inst["primitive"] != "Action":
            pats |= set(_patterns(m, inst))
    return sorted(pats)


def _elsewhere(screen: str, hops: dict) -> str | None:
    """A screen to leave to, so that the case's own screen is composed anew: under the same destination, else under any. Never
    one that needs a row (`row_contacts_group.<group>`: an empty home has none, and every case of the card would be blocked),
    and never one of two that the same presses open (AffiliationsChats and CommunityChats): the walk lands on the other. Nor a page
    before sign-in (the session would be gone), nor one that is there only over an answer of the run's."""
    walks = Counter(tuple(c) for c in hops.values())
    chain, out = list(hops[screen]), {s for s in hops if s in signed_out() or answered(s)}
    plain = [s for s, c in sorted(hops.items()) if s != screen and s not in out and c and list(c) != chain and walks[tuple(c)] == 1
             and c[0].startswith("destination_") and not any("<" in hop for hop in c)]
    return next((s for s in plain if hops[s][0] == chain[0]), None) or next(iter(plain), None)


def _before_sign_in(screen: str) -> dict:
    """The setup of a case on a page before sign-in: the walk starts from a real session and signs out, so that nothing an earlier
    case left (its sentence, its open form) is on the page. For a page to be composed anew: the one it opens from, or one it opens."""
    out = signed_out()
    how, inner = out[screen], next((s for s, h in sorted(out.items()) if h.get("from") == screen and h.get("back")), None)
    if how.get("from") in out:
        away, back = {"screen": how["from"], "reach": list(how["back"])}, list(how["press"])
    else:
        away, back = ({"screen": inner, "reach": list(out[inner]["press"])}, list(out[inner]["back"])) if inner else (None, None)
    return {"node": "a real node with an owner; signed in for real and out again through the app, nothing armed", "signed_out": True, "leave_first": away, "come_back": back}


def _step_back(screen: str) -> dict:
    """How a page that opens from another one is composed anew with an answer armed: back to that one and in again by the last press, so
    that the way there asks nothing of what the case arms."""
    how = _reach().get(screen) or {}
    return {"step_back": {"screen": how["from"], "reach": list(how["back"])}, "come_back": list(how["press"])} if how.get("from") and how.get("back") else {}


def _walk_owes(card: Card, r, hops: dict):
    """The walk to the screen passes a row (`row_contacts_group.<group>`): the thing that draws it must be in the home."""
    if not isinstance(r, Plan) or not hops:
        return r
    rows = {tag: name for name, t in things().items() for tag in t.get("rows") or []}
    for tag in hops.get(r.screen) or []:
        if "<" in tag and tag in rows:
            if rows[tag] not in card.have:
                return Underivable(r.case, R_GIVEN, f"the walk to `{r.screen}` presses `{tag}`: this home holds no `{rows[tag]}`")
            r.given.add(rows[tag])
    return r


def _whose(card: Card, tags: list[str], per: str | None, thing: str | None = None) -> dict:
    """The thing of the home whose row this control stands in: the driver takes that row, not the first one on the page. `thing`:
    what the overlay says the control needs (`needs: request_sent`), which is closer than the row's own name (`contact`)."""
    thing = thing or card.there(per)
    return {"thing": thing} if thing and any(".+" in t for t in tags) else {}


def _never(card: Card) -> list[list[str]] | None:
    """The requests of this card no run may let through to the node (`writes.<w>.never`, `never:`), on every line of the card."""
    if card.model is None:
        return None
    return sorted([[*_route(card, "writes", name)] for name, w in card.model.writes.items() if (card.extras["writes"].get(name) or {}).get("never") and _via(w)]
                  + [n.split(" ", 1) for n in card.never]) or None


def _picking(m, name: str, tags: list[str], option: str, more: dict | None = None) -> list[dict]:
    """The presses that give this local this value: its option, in a menu that is opened first where the overlay says so."""
    menu = next((t for i in m.instances if i["primitive"] == "Choice" and i.get("var") == name for t in [(i.get("_menu") or {}).get(option)] if t), None)
    opened = [{"id": f"menu-{name}", "act": {"do": "ensure", "present": tags, "by_clicking": [[csd5.tag_pattern(menu)]]}}] if menu else []
    return [*opened, {"id": f"pick-{name}", "act": {"do": "click", "tags": tags, "card_act": f"{name} = {option}", **(more or {})}}]


def _steps(card: Card, p: Plan) -> tuple[list[dict], dict]:
    """(what is done first, the act) of a plan, by test tag."""
    m, trig, probes = card.model, p.trigger, []
    first = trig.get("click") or trig.get("press") if "issue" not in trig else trig.get("open") or trig["press"]
    part = [{"do": "click", "tags": [csd5.tag_pattern(t)], "card_act": f"the part is opened: {t}", **_whose(card, [csd5.tag_pattern(t)], next(iter(re.findall(r"<(\w+)>", t)), None))}
            for t in card.opened_by.get("press") or []]
    of = (card.extras["writes"].get(trig.get("issue")) or {}).get("needs")
    if part and "issue" not in trig and trig.get("open"):     # asked as the part opens: the press that opens it is the act
        *part, trig = *part[:-1], {**part[-1], "opens": True}
    probes += [{"id": f"part-{n + 1}", "act": a} for n, a in enumerate(part)]
    for n, (do, inst, *option) in enumerate(p.way):
        tags = _option(m, inst, option[0]) if option else _patterns(m, inst)
        if do == "press":                                     # what the next step works on is there already: nothing to open
            after = p.way[n + 1] if n + 1 < len(p.way) else None
            shown = first if after is None else _option(m, after[1], after[2]) if after[2:] else _patterns(m, after[1])
            probes.append({"id": f"open-{inst['id']}", "act": {"do": "ensure", "present": shown, "by_clicking": [tags], **_whose(card, tags, inst.get("per"), of)}})
        elif do == "type":
            probes.append({"id": f"fill-{inst['var']}", "act": {"do": "input", "tags": tags, "text": p.words[inst["var"]], "unless": first}})
        else:
            probes += _picking(m, inst["var"], tags, option[0], {"unless": first})
    if "issue" in trig:
        if trig.get("openers"):
            whose = next((t for o in trig["openers"] for t in [_whose(card, o, trig["opener_per"].get(o[0]), of)] if t), {})
            probes.append({"id": "reveal", "act": {"do": "ensure", "present": first, "by_clicking": trig["openers"], **whose}})
        for name, pats, option in p.picks:
            probes += _picking(m, name, pats, option)
        for name, pats, text in p.fills:
            probes.append({"id": f"fill-{name}", "act": {"do": "input", "tags": pats, "text": text}})
        if trig.get("open"):
            probes.append({"id": "open", "act": {"do": "click", "tags": trig["open"], **_whose(card, trig["open"], trig.get("per"), of)}})
        act = {"do": "click", "tags": trig["press"], "card_act": trig["act"], **_whose(card, trig["press"], trig.get("per"), of)}
    elif trig.get("opens"):
        act = {k: v for k, v in trig.items() if k != "opens"}
    elif trig.get("open"):
        act = {"do": "reopen", "card_act": "open"}
    elif trig.get("start"):
        act = {"do": "restart", "card_act": "the app starts"}
    else:
        act = {"do": "click", "tags": trig["click"], "card_act": trig.get("act"), **_whose(card, trig["click"], trig.get("per"))}
    return probes, act


def freeze_case(card: Card, case: Case, r, hops: dict, debt: Underivable | None, build: str) -> dict:
    """One case as it is frozen: who acts, from what pre-state, the acts in order by test tag, what the node is
    armed to answer, and what the card says is observed. Nothing in it is written by hand."""
    doc: dict = {
        "case_id": case.id, "unit_id": card.id, "kind": "card-case", "channel": "ui", "actor": "person",
        "member": case.member, "member_kind": case.kind, "outcome": case.outcome,
        "card": {"file": _rel(card.path), "sha256": _sha(card.path)},
        "overlay": None,
        "never": _never(card),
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
    from testing.driver import _looks_secret  # noqa: PLC0415
    p: Plan = r
    m = card.model
    chain, before = list(hops[p.screen]), _before_sign_in(p.screen) if p.screen in signed_out() else {}
    if p.screen in started():
        before = {"node": "a real node with an owner; the app is closed, and started once the answers are armed", "starts": True}
    other = None if before else _elsewhere(p.screen, hops)
    if said := answered(p.screen):
        before = {"node": "a real node with its owner signed in; what stands under `answered` is said for it from the app's start on", **_step_back(p.screen), **before, "answered": said}
    trig = p.trigger
    probes, act = _steps(card, p)
    if p.lead:                                                # done first, by its own press; the case's answer stands armed from there on
        steps, press = _steps(card, p.lead)
        probes = [{**x, "id": f"first-{x['id']}"} for x in [*steps, {"id": p.lead.case.member, "act": press}]] + probes
    if p.then:
        act["then"] = p.then
    if p.takes:
        act["takes"] = p.takes
    at_rest = p.rest or _base_env(m)
    by_what = {f"{i['primitive']} {i['id']}": i for i in m.instances}

    def rest_false(c: Check) -> bool:
        inst = by_what.get(c.what)
        return inst is not None and ev(inst["_present"], at_rest) is False

    facts = [_drawn_fact(c, "present", but=_narrower(card, c)) for c in p.expect]
    if p.one_of:
        facts.append({"kind": "one_of", "options": [_drawn_fact(c, "present", but=_narrower(card, c)) for c in p.one_of], "expect": "present",
                      "card_line": p.one_of[0].where})
    facts += [_drawn_fact(c, "absent", rest_false(c), _narrower(card, c)) for c in p.forbid if c.patterns or c.root]
    if p.stands:
        facts.append({"kind": "stands", "what": "the rest of the page", "options": [_drawn_fact(c, "present", but=_narrower(card, c)) for c in p.stands], "expect": "present"})
    facts += [{"kind": "request", "what": f"`{read}` is asked again", "verb": verb, "path": path, "expect": "present", "after": "armed",
               **({"also": also} if (also := (card.extras["reads"].get(read) or {}).get("also")) else {})}
              for read, verb, path in p.asks]
    facts += [{"kind": "request", "what": f"`{write}` is sent", "verb": verb, "path": path, "expect": "present", "after": "armed"} for write, verb, path in p.sends]
    for name, pats, text in p.fills:
        if name not in p.keeps:
            continue
        if any(_looks_secret(t) for t in pats):
            p.indistinct.append(f"what `{name}` holds: a run does not read a secret field")
            continue
        facts.append({"kind": "field", "local": name, "tags": pats, "typed": text, "expect": "kept" if p.keeps[name] else "blank",
                      "card_line": card.line(rf"^\s*{re.escape(name)}:")})
    if p.reason:
        facts.append({"kind": "text", "what": "the refusal's reason", "any_of": [w for w in (p.reason["id"], p.reason["words"], _sentence(p.reason["id"])) if w], "expect": "present",
                      "drawn_by": [t for c in p.expect for t in c.patterns]})
    leaves = any("leaves the screen" in n for n in p.notes)
    if p.left_by:
        facts.append({"kind": "left", "screen": p.screen, "by": p.left_by, "to": sorted({s for a in p.left_by for s in card.leads_to.get(a) or []}),
                      "card_line": card.line(rf"\bid:\s*{re.escape(p.left_by[0])}\b")})
    elif not leaves:
        facts.append({"kind": "screen", "expect": p.screen})
    elif not card.opened_by:                                  # (a part of a page is closed, and the page stays)
        facts.append({"kind": "left", "screen": p.screen, "card_line": card.line(rf"\bissue:\s*{re.escape(str(trig.get('issue')))}\b")})
    if p.answer.get("kind") == "pass" and not p.hold and "issue" in trig:
        facts.append({"kind": "node_answered", "verb": p.verb, "path": p.path, "expect": "2xx"})
    probes.append({"id": "act", "act": act, "facts": facts})
    doc.update(
        derivable=True,
        setup={"node": "a real node with its owner signed in; nothing armed", "screen": p.screen, "reach": chain,
               "leave_first": {"screen": other, "reach": list(hops[other])} if other else None, **before,
               "to_rest": [[csd5.tag_pattern(t) for t in card.opened_by.get("close") or []]] * bool(card.opened_by.get("close")) + _to_rest(m), "locals": {k: v for k, v in sorted(at_rest.items())}, "given": sorted(p.given)},
        armed={"verb": p.verb, "path": p.path, "answer": p.answer, "before": f"first-{p.lead.case.member}" if p.lead else "act", **({"times": p.times} if p.times else {}),
               **({"beside": [list(b) for b in p.beside]} if p.beside else {})},
        observe="while_held" if p.hold else "settled",
        # last: the node's own answer to a write on a thing of the home, which may use the thing up; what the device does to itself
        order="read" if "issue" not in trig else "last" if p.answer.get("kind") == "none" or p.answer.get("kind") == "pass" and p.given else "write",
        check={"probes": probes},
        card_tags=_card_tags(card),
        unverified=list(p.indistinct), notes=list(p.notes), same_run_as=None,
    )
    return doc


def _run_key(doc: dict) -> str:
    return json.dumps([doc["setup"], doc["armed"], doc["observe"], doc["check"]], sort_keys=True)


def freeze(card_ids: list[str], hops: dict, build: str, overlays: Path | None = OVERLAYS, window: str = "wide",
           have: Iterable[str] = ()) -> list[dict]:
    """Every case of every card, derivable or not, in a fixed order: cards as given, cases as the case list has
    them. A case whose run is the same as an earlier one's names it (`same_run_as`) and is not run twice."""
    out: list[dict] = []
    about, hops = {"mode": build, "window": window, "have": frozenset(have)}, deeper(hops)
    for cid in card_ids:
        alone_card, alone = survey(cid, hops, about=about)
        ov = overlay_of(cid, overlays) if overlays else None
        card, rows = survey(cid, hops, ov, about) if ov else (alone_card, alone)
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


def dry(card_ids: list[str], hops: dict | None, about: dict | None = None, overlays: Path | None = None) -> dict:
    out, hops = {}, deeper(hops) if hops is not None else None
    for cid in card_ids:
        card, rows = survey(cid, hops, overlay_of(cid, overlays) if overlays else None, about)
        reasons: dict[str, list[str]] = {}
        for case, r in rows:
            if isinstance(r, Underivable):
                reasons.setdefault(r.reason, []).append(f"{case.id}: {r.missing}")
        out[cid] = {"screen": card.screen, "cases": len([1 for c, _ in rows if c.kind != "card"]),
                    "derivable": [c.id for c, r in rows if isinstance(r, Plan)], "underivable": reasons}
    return out


# ─── 2. the driver: performs a case, records, never judges ───────────────────

def hold_passes(proxy, never: list | None = None, beside: dict | None = None, standing: dict | None = None):
    """The node's own answer, held back as long as its `delay` says. The engine's proxy delays what it answers itself and
    forwards a `pass` at once (ciris-harness 0.14.4, `_any`), so every `while_held` case read the screen after the answer.
    Goes when the engine does it.
    `never`: [verb, path] of what no run lets through, whatever is armed, a retry after the armed answer too.
    `beside`: {case id: [[verb, path]]} of what gets no answer either while that case is armed, or, with an answer as third, that
    one. `standing`: {"GET /route": {status, body}}, given in the place of the node's own answer, whatever is armed. The caller may
    fill all three later."""
    from ciris_harness.case_proxy import Answer  # noqa: PLC0415
    take, never, beside, standing = proxy.state.take, [] if never is None else never, {} if beside is None else beside, {} if standing is None else standing

    def held(verb: str, path: str):
        armed = proxy.state.armed
        ans = take(verb, path)                                # the hit is counted here: the driver reads the screen while this waits
        if ans is None and armed is not None:
            ans = next((Answer.of(own[0]) if own else Answer(kind="drop") for v, p, *own in beside.get(armed.id, ()) if v == verb and re.fullmatch(_rx(p), path)), None)
        if (ans is None or ans.kind == "pass") and (said := next((a for r, a in list(standing.items()) if r.split(" ")[0] == verb and re.fullmatch(_rx(r.split(" ")[1]), path)), None)):
            ans = Answer.of({"kind": "status", **said, "delay": ans.delay if ans else 0})
        if (ans is None or ans.kind == "pass") and any(v == verb and re.fullmatch(_rx(p), path) for v, p in never):
            return Answer(kind="drop")
        if ans is not None and ans.kind == "pass" and ans.delay:
            end = time.monotonic() + ans.delay
            while time.monotonic() < end and proxy.state.armed is armed:   # a case that is over holds nothing back
                time.sleep(0.05)
        return ans
    proxy.state.take = held
    return proxy


#: One step down a page: less than the smallest window shows of it, so that nothing between two readings is passed over.
#: Then the step that surely ends at the top, and how many steps a page may take.
PAGE_STEP, PAGE_TOP, PAGE_MOST = 600, 20000, 16


class Live:
    """A running app (its automation server) and the case proxy's control endpoint."""

    def __init__(self, drv, control, timeout: float = 15.0, settle: float = 1.5, ids: dict | None = None,
                 sign_in=None, close=None, start=None, words: dict | None = None, standing: dict | None = None):
        """`ids`: {thing of the home: the ids its rows carry in their tags}. `sign_in()`: from a page before sign-in to the shell, for
        real; None, or why not. `close()` ends the app and `start()` starts it. `words`: {user | password | session | here: () -> the run's own}.
        `standing`: the proxy's (`hold_passes`), empty as long as no page needs one."""
        from testing.gate.flow_helper import SyncFlowHelper  # noqa: PLC0415
        self.drv, self.control, self.timeout, self.settle, self.ids = drv, control, timeout, settle, ids or {}
        self.sign_in, self.close, self.start, self.words, self.standing = sign_in, close, start, words or {}, {} if standing is None else standing
        self.helper = SyncFlowHelper(drv)

    def own(self, what):
        """`what` with the run's own words in the place of `<user>`, `<session>` and the like: to be typed or sent, never written down."""
        if isinstance(what, dict):
            return {k: self.own(v) for k, v in what.items()}
        if isinstance(what, list):
            return [self.own(v) for v in what]
        return RUN_WORDS.sub(lambda w: str(self.words[w[1]]()), what) if isinstance(what, str) else what

    def lacks(self, what) -> str | None:
        """The words for it, when a case needs one of the run's own words and this run has none."""
        missing = sorted({w for w in RUN_WORDS.findall(json.dumps(what)) if w not in self.words})
        return f"this run has no words of its own for {missing}" if missing else None

    def stand(self, answers: dict, start: bool = True) -> str | None:
        """The answers a page needs, or none again. An app asks some of them only as it starts, so it is started with them."""
        if answers == self.standing:
            return None
        if not (self.close and self.start):
            return "this page needs answers from the app's start on, and this run cannot start the app again"
        self.close()
        self.standing.clear()
        self.standing.update(answers)
        if not start:
            return None
        self.start()
        end = time.monotonic() + 90.0
        while self.drv.screen() in started() | {"", "unknown", None} and time.monotonic() < end:
            time.sleep(0.5)
        time.sleep(self.settle)
        return self.sign_in() if self.sign_in and "destination_me" not in self.tree() else None

    def before_sign_in(self, screen: str, chain: list[str]) -> str | None:
        """To a page before sign-in: signed in for real first, where the app stands signed out, and out again through the app."""
        if "destination_me" not in self.tree() and (err := self.sign_in() if self.sign_in else "the app is signed out, and this run cannot sign in"):
            return err
        return self.go(screen, chain)

    def arrive(self, screen: str, timeout: float = 90.0) -> None:
        """Waits until the app that was just started stands on this page, or has had its time."""
        end = time.monotonic() + timeout
        while time.monotonic() < end:
            try:
                if self.drv.screen() == screen:
                    return
            except Exception:  # noqa: BLE001 — it is still starting
                pass
            time.sleep(0.5)

    def comes_to(self, case: dict, most: float) -> None:
        """Waits, on a page that a start walks through, until the page draws all the case looks for or the app has left it."""
        facts, end = case["check"]["probes"][-1]["facts"], time.monotonic() + most
        wants = [f for f in facts if f["kind"] == "drawn" and f["expect"] == "present"]
        leaves = any(f["kind"] == "left" for f in facts)
        while time.monotonic() < end and self.drv.screen() in (case["setup"]["screen"], "", "unknown", None):
            tree = self.tree()
            if not leaves and wants and all(_fact_drawn(f, tree) for f in wants):
                return
            time.sleep(0.5)

    def tree(self) -> dict[str, str]:
        """What is drawn, tag by tag, with no secret in it. `state_duty_token` is none: its text is the word for the state of a USB token."""
        from testing.driver import _looks_secret  # noqa: PLC0415
        out = {}
        for e in self.drv.tree():
            text = e.input_value if e.input_value is not None else (e.text or "")
            out[e.test_tag] = "" if _looks_secret(e.test_tag) and not (e.test_tag.startswith("state_") and text in STATE_WORDS) else text
        return out

    def go(self, screen: str, chain: list[str]) -> str | None:
        from testing.gate import run_flows  # noqa: PLC0415
        rows = {tag: self.ids[name][0] for name, t in things().items() for tag in t.get("rows") or [] if self.ids.get(name)}
        return asyncio.run(run_flows.navigate(self.helper, screen, [re.sub(r"<\w+>", lambda _, i=rows[h]: i, h) if h in rows else h for h in chain], any_row=True))

    def find(self, patterns: list[str], tree: dict | None = None, thing: str | None = None) -> str | None:
        """A drawn tag one of these matches: that of the row of `thing`, where the home's ids say which one that is."""
        tree = self.tree() if tree is None else tree
        own = {t: "" for t in tree if any(i in t for i in self.ids.get(thing or "", ()))}
        return _match(patterns, own) or _match(patterns, tree)

    def scroll(self, direction: str, amount: int = PAGE_STEP) -> bool:
        """True when the page moved; at its end, or with nothing that scrolls, the app says so."""
        try:
            got = self.drv.scroll_to("", direction=direction, amount=amount)
        except Exception:  # noqa: BLE001 — an app that will not scroll is read as it stands
            return False
        return not (isinstance(got, dict) and got.get("error"))

    def page(self, until: float | None = None) -> tuple[dict[str, str], bool]:
        """Everything the page draws, from its top to its end, and whether the end was reached. A lazy list composes only what is
        in view: in one reading an expected part below reads as missing, and one that must not be there is never seen.
        The first reading of a tag wins. `until`: read in this time, because an answer is held back meanwhile."""
        over = lambda: until is not None and time.monotonic() > until  # noqa: E731
        out = self.tree()
        if self.scroll("up", PAGE_TOP):                       # a press may have scrolled down to its control
            out = {**self.tree(), **out}
        for _ in range(PAGE_MOST):
            if over():
                return out, False
            if not self.scroll("down"):
                return out, True
            out = {**self.tree(), **out}
        return out, False

    def look_for(self, patterns: list[str], timeout: float, thing: str | None = None, no_other: bool = False) -> str | None:
        """A control a person would find by scrolling: waited for where the page stands, then looked for from its top down.
        `no_other`: the press reaches the node, so where the thing's own row is not on the page there is nothing to press."""
        ids = self.ids.get(thing or "", ())
        right = lambda t: t and (not ids or any(i in t for i in ids))  # noqa: E731
        t = self.wait_tag(patterns, timeout, thing)
        if right(t):
            return t
        self.scroll("up", PAGE_TOP)
        for _ in range(PAGE_MOST):
            if right(got := self.find(patterns, thing=thing)):
                return got
            t = t or got
            if not self.scroll("down"):
                break
        if right(got := self.find(patterns, thing=thing)) or t is None:
            return got
        if no_other:
            return None
        self.scroll("up", PAGE_TOP)                           # no row of the thing is on the page: any row that offers it, as a person would
        return self.look_for(patterns, 0.0)

    def press(self, tag: str, wait: float = 8.0) -> str | None:
        """Press it, scrolled into view first when it is below or above it; None, or why it could not be pressed."""
        end = time.monotonic() + wait
        while not self.helper._reach(tag, lambda: self.drv.click(tag)):
            # greyed for the read before this one, or still sliding into place: a person waits too
            if time.monotonic() > end:
                return self.helper.last_error or "no reason given"
            time.sleep(0.4)
        return None

    def to_rest(self, closers: list[list[str]], most: int = 4) -> list[str]:
        """Close what an earlier case left open; what was pressed is part of the observation."""
        pressed: list[str] = []
        while len(pressed) < most:
            tree = self.tree()
            t = next((t for p in closers if (t := self.find(p, tree))), None)
            if t is None or self.press(t, 2.0):
                break
            pressed.append(t)
            time.sleep(0.6)
        return pressed

    def wait_tag(self, patterns: list[str], timeout: float = 8.0, thing: str | None = None) -> str | None:
        end = time.monotonic() + timeout
        while True:
            t = self.find(patterns, thing=thing)
            if t or time.monotonic() > end:
                return t
            time.sleep(0.3)

    def stable_tree(self, budget: float) -> dict[str, str]:
        """The reading taken once STABLE_READS consecutive readings agree, or the last one when the budget ends.
        This waits on the SCREEN, never on the expectation: the driver does not know what is right. A clock or a counter on
        the page never stands still: there the same parts drawn, with other words, is what stable means, over a longer while."""
        end, last, same, parts = time.monotonic() + budget, None, 0, 0
        while True:
            t = self.tree()
            same = same + 1 if t == last else 1
            parts = parts + 1 if last is not None and t.keys() == last.keys() else 1
            last = t
            if same >= STABLE_READS or parts >= 3 * STABLE_READS or time.monotonic() > end:
                return t
            time.sleep(0.4)


def _match(patterns: list[str], tree: dict, but: Iterable[str] = ()) -> str | None:
    return next((t for t in sorted(tree) for p in patterns if re.fullmatch(p, t) and not any(re.fullmatch(b, t) for b in but)), None)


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
    real = case["order"] != "read" and armed["answer"].get("kind") == "pass"
    nothing = armed["answer"].get("kind") == "none"           # the device's own doing: what is asked is recorded, and nothing is answered for
    away, starts = setup.get("leave_first"), setup.get("starts")
    if (starts or any(p["act"]["do"] == "restart" for p in case["check"]["probes"])) and not (live.close and live.start):
        return stop("this run cannot start the app again")
    err = live.stand(setup.get("answered") or {}, start=not starts)
    # a fresh composition of the screen: leave it and come back, with nothing armed
    if err or starts:
        pass
    elif setup.get("signed_out"):
        err = live.before_sign_in(setup["screen"], setup["reach"])
    else:
        err = (live.go(away["screen"], away["reach"]) if away else None) or live.go(setup["screen"], setup["reach"])
    if err := err or live.lacks([armed["answer"], *(p["act"].get("text") for p in case["check"]["probes"])]):
        return stop(err)
    if starts:                                                # nothing is on a page before its app runs
        obs["events"].append({"probe": "reach", "did": "the app is closed", "screen": "", "tree": {}})
    else:
        time.sleep(min(1.0, live.settle))
        closed = live.to_rest(setup.get("to_rest") or [])
        end = time.monotonic() + 10.0                         # a page still waiting for the node's own answer is not at rest yet
        while _waits_shown(case, live.tree()) and time.monotonic() < end:
            time.sleep(0.5)
        whole = None
        if any(f.get("ruled_out_at_rest") or f["kind"] == "stands" for p in case["check"]["probes"] for f in p.get("facts", [])):
            whole, _ = live.page()                            # what is drawn at rest is compared with the reading after the act
            live.scroll("up", PAGE_TOP)
        note("reach", "walked " + " -> ".join(setup["reach"]) + (f"; closed {', '.join(closed)}" if closed else ""), whole)
    is_armed = False

    def back() -> bool:
        """The armed request has been answered (`seen` is written when an answer goes out, `hits` when a request comes in)."""
        return any(s["verb"] == armed["verb"] and re.fullmatch(_rx(armed["path"]), s["path"]) for s in live.control.seen()["seen"])
    try:
        for probe in case["check"]["probes"]:
            act = probe["act"]
            if act["do"] == "restart":                        # closed before anything is armed: what the old app still asks is not the case's
                live.close()
            # The control is found before anything is armed: what the app asks over the same route until there is something to press (is
            # there a chat with this person?) has the node's own answer, and is not the case's.
            pressed = live.look_for(act["tags"], 6.0, act.get("thing"), real) if act["do"] == "click" else None
            if armed["before"] == probe["id"]:
                live.control.arm(case["case_id"], armed["verb"], armed["path"], {"kind": "pass"} if nothing else live.own(armed["answer"]), armed.get("times"))
                is_armed = True
            if act["do"] == "ensure":
                if live.find(act["present"]):
                    note(probe["id"], "already present")
                    continue
                did = "nothing to click"
                for opener in act["by_clicking"]:
                    t = live.look_for(opener, 0.0, act.get("thing"), real)
                    if t and not live.press(t):
                        did = f"clicked {t}"
                        if live.wait_tag(act["present"], 4.0):
                            break
                note(probe["id"], did)
            elif act["do"] == "input":
                t = live.look_for(act["tags"], 5.0)
                if not t and act.get("unless") and live.find(act["unless"]):
                    note(probe["id"], "no such field, and what it leads to is there")
                    continue
                if not t:
                    return stop(f"probe `{probe['id']}`: no tag matching {act['tags']} is on the page to type into")
                if not live.helper._reach(t, lambda t=t, words=live.own(act["text"]): live.drv.input(t, words)):
                    return stop(f"probe `{probe['id']}`: `{t}` could not be typed into: {live.helper.last_error[-160:]}")
                end = time.monotonic() + 1.0                  # whether the page shows this field's text at all is read here
                while not live.tree().get(t) and time.monotonic() < end:
                    time.sleep(0.2)
                note(probe["id"], f"typed into {t}")
            elif act["do"] == "click":
                t = pressed
                if not t and act.get("unless") and live.find(act["unless"]):
                    note(probe["id"], "no such choice, and what it leads to is there")
                    continue
                if not t:
                    whose = f", in the row of the `{act['thing']}` this home holds" if real and act.get("thing") and live.ids.get(act["thing"]) else ""
                    return stop(f"probe `{probe['id']}`: no tag matching {act['tags']} is on the page to press{whose} ({act.get('card_act')})")
                if why := live.press(t):                      # recorded, not judged
                    return stop(f"probe `{probe['id']}`: `{t}` could not be pressed: {why[-160:]}")
                if probe["id"] != "act":
                    note(probe["id"], f"clicked {t}")
            elif act["do"] == "reopen":
                out_by = setup.get("step_back") or away
                err = (live.go(out_by["screen"], out_by["reach"]) if out_by else "no other screen to leave to") or live.go(setup["screen"], setup.get("come_back") or setup["reach"])
                if err:
                    return stop(err)
            elif act["do"] == "restart":
                live.start()
                if not starts:
                    live.arrive(setup["screen"])
            if probe["id"] != "act":
                continue
            end = time.monotonic() + (0.0 if nothing else START_MOST if starts else live.timeout)
            while live.control.seen()["hits"] < 1 and time.monotonic() < end:
                time.sleep(0.2)
            obs["armed_hits"] = live.control.seen()["hits"]
            held = time.monotonic()
            if obs["armed_hits"] and armed["answer"] == {"kind": "pass"} and case["observe"] == "settled" and not starts:
                while not back() and time.monotonic() < held + ANSWER_MOST:      # the node's own answer: on a busy computer a write takes it seconds
                    time.sleep(0.2)
            if starts:
                live.comes_to(case, max(START_MOST, (act.get("takes") or {}).get("most", 0)))
            elif takes := act.get("takes") if obs["armed_hits"] else None:
                live.wait_tag(takes["while"], 5.0)            # the app says that it is still asking, then that nothing came
                while live.find(takes["while"]) and time.monotonic() < held + takes["most"]:
                    time.sleep(1.0)
            for part in act.get("then") or []:               # what came of it stands in a part of the page that is still closed
                if live.wait_tag(part["shows"], 0.0 if case["observe"] == "while_held" else 1.0):
                    continue
                t = live.look_for(part["tags"], 3.0)
                if not t or live.press(t):
                    return stop(f"probe `{probe['id']}`: no tag matching {part['tags']} is on the page to open the part it is drawn in ({part['card_act']})")
                live.wait_tag(part["shows"], 3.0)
            if case["observe"] == "while_held":
                time.sleep(min(1.0, live.settle))            # the answer is still held back: this reading is the pending one
                tree, obs["whole_page"] = live.page(until=held + PENDING_HOLD - 1.5)
                early = back()
                end = time.monotonic() + PENDING_HOLD + 3.0  # the next case starts on a screen that waits for nothing
                while obs["armed_hits"] and not back() and time.monotonic() < end:
                    time.sleep(0.2)
                if early:
                    return stop("the answer was back before the screen was read, so this is no reading of the wait")
            else:
                live.stable_tree(live.timeout)
                time.sleep(live.settle)                      # a breach often lands AFTER the right thing (a late re-read, a retry)
                waits = [f for f in probe.get("facts", []) if f["kind"] == "request"]
                end = time.monotonic() + (6.0 if waits else 0.0)
                while waits and time.monotonic() < end and not all(_asked_after(live.control.seen()["seen"], armed, f) for f in waits):
                    time.sleep(0.3)
                tree, obs["whole_page"] = live.page() if not starts else (live.tree(), True)   # (a start that went on stands on another page)
            note("act", f"{act['do']} {act.get('card_act') or ''}".strip(), tree)
        return obs
    finally:
        if is_armed:
            obs["requests"] = _requests(live.control.seen()["seen"])
        live.control.disarm()


def _waits_shown(case: dict, tree: dict) -> str | None:
    """The state a case with a held answer looks for, where the page draws it: before anything is held back it must not be there,
    or the reading under the hold says nothing about the wait."""
    facts = [f for p in case["check"]["probes"] for f in p.get("facts", []) if f["kind"] == "drawn" and f["expect"] == "present" and f.get("state")]
    return next((t for f in facts if (t := _fact_drawn(f, tree))), None) if case["observe"] == "while_held" else None


def _asked_after(seen: list[dict], armed: dict, fact: dict) -> bool:
    hit = next((n for n, s in enumerate(seen) if s["verb"] == armed["verb"] and s["did"] in ("drop", "own", "pass")
                and re.fullmatch(_rx(armed["path"]), s["path"])), None)
    asked = [(fact["verb"], fact["path"]), *(tuple(a.split(" ", 1)) for a in fact.get("also") or [])]
    if armed["answer"].get("kind") == "none":                 # recorded from just before the press on
        hit = -1
    return hit is not None and any(s["verb"] == v and re.fullmatch(_rx(p), s["path"]) for s in seen[hit + 1:] for v, p in asked)


def drive(cases: list[dict], digest: str, live: Live, out: Path, manifest: dict, only: list[str] | None = None, log=print) -> None:
    """Observations as jsonl: a manifest line that names the case file's sha256, then one line per case run.
    Reads before writes: a write's result can outlive the screen (it is the view model's), a read's cannot. Then the writes
    that may use up a thing of the home. After all of them the pages that need an answer of their own (there a yes comes last: what it
    leaves behind goes only with the app), those before sign-in, in the same order, and the starts."""
    todo = [c for c in cases if c["derivable"] and not c["same_run_as"] and (not only or any(o in c["case_id"] for o in only))]
    todo.sort(key=lambda c: (bool(c["setup"].get("starts")), bool(c["setup"].get("signed_out")), said := json.dumps(c["setup"].get("answered") or "", sort_keys=True),
                             ("read", "write", "last").index(c["order"]), len(said) > 2 and c["outcome"].startswith("done")))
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
    st, said = f.get("state"), f.get("said")
    if st and st["root"] in tree and tree[st["root"]] == st["value"]:
        return st["root"]
    if said and (t := _match([said["tag"]], tree)) and tree[t] in said["any_of"]:
        return t
    return _match(f["tags"], tree, f.get("but") or ())


def _show(f: dict) -> str:
    tags = " | ".join(p.replace("\\", "").replace(".+", "*") for p in [*f["tags"], *([f"{f['said']['tag']}={'/'.join(f['said']['any_of'])}"] if f.get("said") else [])])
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
    if obs["armed_hits"] < 1 and armed["answer"].get("kind") != "none":
        return Result(cid, "blocked", [f"BLOCKED {cid}: the act ({trig['act'].get('card_act')}) did not make the app request {armed['verb']} {armed['path']}"], ov)
    tree, lines, verdict, notes = final["tree"], [], "pass", []
    if before := _waits_shown(case, rest["tree"]):
        return Result(cid, "blocked", [f"BLOCKED {cid}: {before}{'=' + repr(rest['tree'][before]) if rest['tree'][before] else ''} was drawn before any answer was held back: this run can't tell the wait from what was there"], ov)
    words = [f["said"]["tag"] for f in trig["facts"] if f.get("said")]
    drew = [f"{t}={tree[t]!r}" if (t.startswith("state_") or any(re.fullmatch(w, t) for w in words)) and tree[t] else t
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
        if k == "left" and final["screen"] == f["screen"]:
            fail(f"card says this outcome leaves {f['screen']} ({f['card_line']}), the app is still on it" + (f" and draws {drew}" if f.get("by") and drew else ""))
        elif k == "left" and f.get("to") and final["screen"] not in f["to"]:
            fail(f"card says this outcome leaves {f['screen']} for {' or '.join(f['to'])} ({f['card_line']}), the app went to {final['screen']}")
        if k == "node_answered":
            st = [r["status"] for r in obs["requests"] if r["verb"] == f["verb"] and r["did"] == "pass" and re.fullmatch(_rx(f["path"]), r["path"])]
            if st and not 200 <= (st[0] or 0) < 300:
                return Result(cid, "blocked", [f"BLOCKED {cid}: the real node answered {f['verb']} {f['path']} with {st[0]}, so this run is not the `done` outcome"], ov)
    ok_bits, not_bits, unseen, stands = [], [], [], any(f["kind"] == "stands" for f in facts)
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
                not_bits.append(_show(f) + (" (there before)" if stands and _fact_drawn(f, rest["tree"]) else ""))
        elif k == "stands":
            was = [o for o in f["options"] if _fact_drawn(o, rest["tree"])]
            lost = [_show(o) for o in was if not _fact_drawn(o, tree)]
            if not was:
                return Result(cid, "blocked", [f"BLOCKED {cid}: the card says this outcome only by what is not drawn, and nothing else of the page was drawn either: an empty page proves nothing"], ov)
            if lost:
                fail(f"card says {f['what']} stays as it is, screen lost {lost}")
            else:
                ok_bits.append(f"{f['what']}: {len(was)} parts, as before")
        elif k == "left":
            ok_bits.append(f"{f['screen']} was left for {final['screen']}")
        elif k == "request":
            if _asked_after([dict(r) for r in obs["requests"]], armed, f):
                ok_bits.append(f"{'re-read' if f['verb'] == 'GET' else 'sent'}: {f['verb']} {f['path']}")
            else:
                fail(f"card says {f['what']} ({f['verb']} {f['path']}); the app did not request it after the write")
        elif k == "field":
            t = _match(f["tags"], tree)
            held = tree.get(t, "") if t else ""
            typed = next((e["tree"] for e in obs["events"] if e["probe"] == f"fill-{f['local']}"), None)
            if typed is not None and not held and not any(typed.get(x) for x in typed if _match(f["tags"], {x: ""})):
                unseen.append(f"what `{f['local']}` holds: the app shows this field's text to no reader, not right after it was typed either")
            elif f["expect"] == "kept" and held != f["typed"]:
                fail(f"card leaves `{f['local']}` as typed after this outcome (no effect blanks it; {f['card_line']}), the Field {t or f['tags']} holds {held!r}, typed {f['typed']!r}")
            elif f["expect"] == "blank" and held:
                fail(f"card blanks `{f['local']}` on this outcome, the Field {t} still holds text")
            else:
                ok_bits.append(f"`{f['local']}` {f['expect']}")
        elif k == "text":
            texts = " \n ".join(v for v in tree.values() if v)
            # a sentence with `{names}` in it is found by the words between them
            if not any(all(w in texts for w in re.split(r"\{\w+\}", a) if len(w.strip()) > 2) for a in f["any_of"]):
                silent = [t for t in [_match(f["drawn_by"], tree)] if t and not tree.get(t)]
                said = {t: tree[t] for t in [_match(f["drawn_by"], tree)] if t and tree.get(t)}
                fail(f"the node refused with `{f['any_of'][0]}` ({f['any_of'][1]!r}); neither the id nor the words are in any element's text: a refusal drawn without its reason"
                     + (f" (or {silent} draws it and exposes no text to automation: then nothing can check it)" if silent else "") + (f", the page says {said}" if said else ""))
            else:
                ok_bits.append("the reason's words")
    if verdict == "pass":
        bits = (["drawn: " + ", ".join(ok_bits)] if ok_bits else []) + (["not drawn: " + ", ".join(not_bits)] if not_bits else [])
        bits += ["UNVERIFIED " + u for u in [*case.get("unverified", []), *unseen]]
        lines.append(f"PASS {cid}: " + "; ".join(bits))
    if notes:
        lines.append(f"NOTE {cid}: on screen before the case was armed, left by an earlier case and not judged here: {sorted(set(notes))}")
    return Result(cid, verdict, lines, ov)


# ─── a run against what is known ─────────────────────────────────────────────

#: Which home and which device a case is run on. A case belongs to the first of these that can run it, so it has one verdict.
ROUNDS = ("node", "filled", "agent")
#: What each case came to when it was last recorded: {round: {pass: [...], blocked: {case: why}}}. No wrong case is recorded here:
#: a wrong case is a gap's (`cases:` in the card's csd:code_gaps), and a gap is followed by an issue.
RECORD = ROOT / "testing/gate/case_results.json"


def round_setup(kind: str) -> tuple[str, frozenset]:
    """(build, what the home holds) of a round."""
    made = {name: t.get("only_with", "filled") for name, t in things().items() if not t.get("todo")}
    return ("agent" if kind == "agent" else "node"), frozenset({"device"} | {name for name, where in made.items() if where == kind})


def round_cases(kind: str, card_ids: list[str], hops_of, overlays: Path | None = OVERLAYS) -> tuple[list[dict], set[str]]:
    """The frozen cases of a round, and the ids of those that are its own: runnable here and in no earlier round."""
    taken: set[str] = set()
    for k in ROUNDS[:ROUNDS.index(kind)]:
        build, have = round_setup(k)
        taken |= {c["case_id"] for c in freeze(card_ids, hops_of(build), build, overlays, have=have) if c["derivable"]}
    build, have = round_setup(kind)
    cases = freeze(card_ids, hops_of(build), build, overlays, have=have)
    return cases, {c["case_id"] for c in cases if c["derivable"]} - taken


def slow(case: dict) -> bool:
    """A case that takes minutes by itself (a start that gives up after ten): a round runs it only when somebody names it."""
    return case["derivable"] and (case["check"]["probes"][-1]["act"].get("takes") or {}).get("most", 0) > SLOW


def gap_cases() -> dict[str, list[tuple[str, str]]]:
    """{case id: [(gap id, the issue that follows it)]}, from every card."""
    import check_csd_code_gaps as gaps  # noqa: PLC0415 — packaging/ is on the path (csd5)
    out: dict[str, list[tuple[str, str]]] = {}
    for e in gaps.read_all(ROOT):
        for c in e.get("cases", "").split():
            repo, n = gaps.home(e) or ("", 0)
            out.setdefault(f"{e['_card'][:7]} {c}", []).append((e["id"], f"{repo}#{n}"))
    return out


def read_record() -> dict:
    return json.loads(RECORD.read_text(encoding="utf-8")) if RECORD.exists() else {}


def judge(kind: str, results: list[Result], known: dict, record: dict) -> tuple[list[str], list[str]]:
    """(problems, notes) of a run. A problem: a wrong case no gap names; a right case a gap names; a case that was right, or
    could be performed, and is not any more. A note: a case that can be performed or is right for the first time."""
    was = record.get(kind) or {}
    right, stuck = set(was.get("pass") or []), dict(was.get("blocked") or {})
    problems, notes = [], []
    for r in results:
        named = known.get(r.case_id) or []
        gap = ", ".join(f"`{g}` ({i})" for g, i in named)
        if r.verdict == "FAIL" and not named:
            problems.append(f"NEW {r.case_id}: wrong, and no gap of the card names it. {r.lines[0]}")
        elif r.verdict == "pass" and named:
            problems.append(f"CLOSED? {r.case_id} is right, and {gap} still names it: delete the gap, or take the case out of its `cases:`")
        elif r.verdict in ("blocked", "not_run") and r.case_id in right:
            problems.append(f"LOST {r.case_id} was right and can't be performed any more: {r.lines[0]}")
        elif r.verdict in ("blocked", "not_run") and not named and r.case_id not in stuck:
            problems.append(f"STUCK {r.case_id} can't be performed, which is not recorded: {r.lines[0]}")
        elif r.verdict == "pass" and r.case_id not in right:
            notes.append(f"FIRST {r.case_id} is right" + (" and could not be performed before" if r.case_id in stuck else ""))
    return problems, notes


def recorded(kind: str, results: list[Result], known: dict, record: dict) -> dict:
    """The record with this run in it: cards that ran are replaced, the others stay. A wrong case is left out: it is a gap's."""
    ran = {r.case_id for r in results}
    was = record.get(kind) or {}
    good = {c for c in was.get("pass") or [] if c not in ran} | {r.case_id for r in results if r.verdict == "pass"}
    bad = {**{c: w for c, w in (was.get("blocked") or {}).items() if c not in ran},
           **{r.case_id: re.sub(r"^\w+ \S+ [^:]*(?::[\w.\-]+)?: ", "", r.lines[0]) for r in results if r.verdict in ("blocked", "not_run") and r.case_id not in known}}
    out = {"_note": "What each card case came to in the last recorded run of the real app (testing/realnode/card_cases.py … record). "
                    "`pass`: the app drew what the card says. `blocked`: the case could not be performed, and why; this is debt. "
                    "A wrong case is not here: a gap in the card names it (`cases:`) and an issue follows the gap."}
    out.update({k: record[k] for k in ROUNDS if k in record})
    out[kind] = {"pass": sorted(good), "blocked": dict(sorted(bad.items()))}
    return {"_note": out["_note"], **{k: out[k] for k in ROUNDS if k in out}}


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
    ap.add_argument("--owed", action="store_true", help="with the overlays: every case that still cannot run, and the member it lacks")
    ap.add_argument("--have", default="", metavar="THINGS", help="what the home holds, by given.yaml: contact,group,... or `all`")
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
    build = "agent" if args.with_agent else "node"
    have = round_setup("agent" if args.with_agent else "filled")[1] if args.have == "all" else frozenset(filter(None, args.have.split(",")))
    if args.freeze:
        if hops is None:
            ap.error("--freeze needs the nav map")
        cases = freeze(args.cards, hops, build, None if args.no_overlays else OVERLAYS, have=have)
        digest = write_frozen(cases, args.freeze)
        n = sum(c["derivable"] for c in cases)
        print(f"froze {len(cases)} case(s) on {len(args.cards)} card(s): {n} derivable ({sum(1 for c in cases if c['derivable'] and not c['same_run_as'])} distinct runs), "
              f"{len(cases) - n} underivable -> {args.freeze}\nsha256 {digest}")
        return 0
    doc = dry(args.cards, hops, {"mode": build, "window": "wide", "have": have}, None if args.no_overlays else OVERLAYS) if args.owed else dry(args.cards, hops)
    tot_d = tot_u = 0
    for cid, d in doc.items():
        und = sum(len(v) for v in d["underivable"].values())
        tot_d, tot_u = tot_d + len(d["derivable"]), tot_u + und
        print(f"{cid} ({d['screen']}): {len(d['derivable'])} derivable, {und} underivable"
              + "".join(f"\n    {k}: {len(v)}" + ("".join(f"\n        {line}" for line in v) if args.owed else "") for k, v in sorted(d["underivable"].items())))
    print(f"total: {tot_d} derivable, {tot_u} underivable")
    if args.json:
        args.json.write_text(json.dumps(doc, indent=1) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
