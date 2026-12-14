"""A task, planned from the cards and driven on a signed-in app: a journey across cards, navigation included.

    python3 -m testing.gate.task_run plan chat_with_person                 # the plan and its counts
    python3 -m testing.gate.task_run plan group_member_invited --window compact --json
    python3 -m testing.gate.task_run run chat_with_person --test-url http://127.0.0.1:9091 \\
        --node-url http://127.0.0.1:4243 --node-binary node/ciris-server --peer-work "$RUNNER_TEMP/two-node" \\
        --spec testing/gate/harness_runs/ux_before_chat.yaml --capture clips --capture-dir capture/task

WHY THIS IS HERE AND NOT THE ENGINE'S `run`. ciris-harness 0.9.0 plans a destination from ONE card (or a wizard and
the chain it hands off to), on a first-run app, in the context `{mode: node|agent}`, and reads the node afterwards
from fixed routes. The UX refactor's tasks (CIRISClient#385: find a chat with a person, add someone to a group)
start on an OWNED app, cross the shell and two or three cards, and are judged on a room the seed made. Until the
engine takes a journey (the request, with its tests, is testing/gate/EXTRACTION.md "Journeys"), this module is the
smallest thing that plans and drives one, and it is built from the engine's own parts and nothing of its own:

    planning   `ciris_harness.card_plan`: one `CardGraph` per card, `search` to each mark of the journey's
               `path:`, `steps_of` for the steps and what each draws. The cards are read through the engine, never
               here.
    driving    `ciris_harness.card_drive.DeviceDriver`: the same waits and the same card-says / app-drew failure.
    capture    `ciris_harness.capture` and `stills`: the clip, the cut list, the stills, the pace.
    record     `ciris_harness.run_record.Recorder`, with the engine's provenance of the cards and the overlay.

What is this repository's: the journey file's four members (`needs`, `seed`, `path`, `then`; the overlay says
which), the seeds (task_seed.py), and NAVIGATION. A `reach: <Screen>` in a path is the presses the shell needs
from where the app stands (nav_map.opening, nav_map.hops_from, derived from the client's own source). Each press
is a step the person takes: counted, paced and filmed like a card's. The engine's `navigate` step is one step of
the host's that presses several tags; a task is measured in presses, so the presses are the steps.

ARM B, THE DESTINATIONS SHELL (CSD-149). `plan --variant destinations` (or CIRIS_VARIANT_SHELL=destinations, the
harness's `ab_variant` form) plans the same task under the shell CSD-149 describes: the app opens on Chats, a
`reach:` is the presses CSD-149 §2.11 gives (nav_map.hops_destinations), and a journey that crosses the shell another
way says so in its destination's `variants: {destinations: {path: [...]}}`. That shell is not built and its tags are
`proposed:`, so such a plan is a PREDICTION from the cards; every press on a proposed tag says so, and `run` refuses
the variant.

THE COUNTS. `steps`: every step of the plan. `person`: the steps the person takes (a press, a pick, a type, a
confirm). `navigation`: of those, the shell's presses. The app's own acts and the node's answers are the rest.

ON A PLATFORM LEG. A run spec's suite runs this after the leg's own first run to `new_id`, which is what
`needs: owned` asks for: the app is signed in and stands where it opens. The run starts from there and says so; an
app that stands anywhere else is a failure before the first step, unless `--from-here` (a developer's run).
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any, Callable, Optional

from ciris_harness import card_plan as cp
from ciris_harness import harness_config as hc

NEEDS = ("owned",)
PATH_KEYS = {"reach", "card", "context", "to", "answers", "says"}
SHOWING_KEYS = {"tag", "text", "says"}
MARK_KEYS = {"through", "until", "answers"}
HOLD_KEYS = {"read", "host", "auth", "pick", "is", "is_not", "in", "says"}
#: The card a navigation press is filed under: the shell is not a modelled card (CSD-149 is the refactor's, and
#: `envisioned`); its presses come from the client's placement table through nav_map.
SHELL = "shell"
DEFAULT_LOGIN = {"username": "qaadmin", "password": "QaAdmin!2345"}
OUT_RECORD = "task_record.json"
#: Seconds the opening screen is given to draw what the seed made. People reads itself every 10 s; a name is a
#: row in a room, so it can arrive one read after the contact does.
SEED_SHOWN_S = 60.0
#: Seconds the last screen is left before an unpaced run's `end` stills: the screen draws the node's last answer
#: a moment after the engine has seen the card's state.
END_STILL_SETTLE_S = 1.0


class TaskError(cp.PlanError):
    """The journey file, the cards or the request cannot give a plan; the message names the member."""


# ─── the journey file ────────────────────────────────────────────────────────

@dataclass
class Task:
    name: str
    path: Path
    doc: dict
    overlay: cp.Overlay
    body: dict                    # the destination's own mapping
    texts: dict

    @property
    def legs(self) -> list:
        return list(self.body.get("path") or [])

    def legs_for(self, variant: str) -> list:
        """The journey under a shell variant: the destination's `variants: {<variant>: {path: [...]}}` where it gives
        one, else its own `path:` (the same cards, reached by that shell's presses)."""
        own = ((self.body.get("variants") or {}).get(variant) or {}).get("path")
        return list(own) if own else self.legs


def find(name: str, cfg: Optional[hc.HarnessConfig] = None) -> Path:
    """A journey file: a path, else `<overlays>/destinations/<name>.yaml` of the harness configuration."""
    p = Path(name)
    if p.is_file():
        return p
    cfg = cfg or hc.current()
    if cfg.overlays is not None:
        cand = cfg.overlays / "destinations" / f"{name}.yaml"
        if cand.is_file():
            return cand
    raise TaskError(f"no journey {name!r}: no file at {p}"
                    + (f" and none at {cfg.overlays / 'destinations' / (name + '.yaml')}" if cfg.overlays else ""))


def load(path: Path, destination: Optional[str] = None) -> Task:
    """The journey at `path`, checked: every problem is a TaskError naming the member. The engine's own members
    are loaded by the engine (`card_plan.load_overlay`); this checks the four that are not its."""
    import yaml  # noqa: PLC0415
    from testing.gate import task_seed  # noqa: PLC0415
    ov = cp.load_overlay(Path(path))
    doc = ov.doc
    if doc.get("needs") not in NEEDS:
        raise TaskError(f"{path}: `needs:` is one of {list(NEEDS)}, not {doc.get('needs')!r}")
    bad = task_seed.check(doc.get("seed"))
    if bad:
        raise TaskError(f"{path}: " + "; ".join(bad))
    name = destination or (next(iter(ov.destinations)) if len(ov.destinations) == 1 else None)
    if name not in ov.destinations:
        raise TaskError(f"{path}: names the destinations {sorted(ov.destinations)}; say which"
                        if name is None else f"{path}: no destination {name!r}; it names {sorted(ov.destinations)}")
    body = doc["destinations"][name]
    legs = body.get("path")
    if not isinstance(legs, list) or not legs:
        raise TaskError(f"{path}: destination `{name}` has no `path:` (the journey, in order)")
    from testing.gate import nav_map  # noqa: PLC0415
    variants = body.get("variants") or {}
    if not isinstance(variants, dict) or set(variants) - set(nav_map.VARIANTS[1:]) or any(
            not isinstance(v, dict) or set(v) - {"path", "says"} or not isinstance(v.get("path"), list) or not v["path"]
            for v in variants.values()):
        raise TaskError(f"{path}: {name}: `variants:` is {{<{' | '.join(nav_map.VARIANTS[1:])}>: {{path: [...], says?}}}}, "
                        f"not {variants!r}")
    every = [(f"path[{i}]", leg) for i, leg in enumerate(legs)] + [
        (f"variants.{v}.path[{i}]", leg) for v, body_v in variants.items() for i, leg in enumerate(body_v["path"])]
    for at, leg in every:
        where = f"{path}: {name} {at}"
        if not isinstance(leg, dict) or set(leg) - PATH_KEYS or ("reach" in leg) == ("card" in leg):
            raise TaskError(f"{where}: one of `reach: <Screen>` or `card: CSD-NNN` with `to:`, not {leg!r}")
        if "card" in leg:
            marks = leg.get("to")
            if not isinstance(marks, list) or not marks:
                raise TaskError(f"{where}: a card is walked to its `to:` marks, in order")
            for m in marks:
                if not isinstance(m, dict) or set(m) - MARK_KEYS or ("through" in m) == ("until" in m):
                    raise TaskError(f"{where}: a mark is `through: <act>` or `until: <guard>`, not {m!r}")
    for at, last in [("path", legs[-1])] + [(f"variants.{v}.path", b["path"][-1]) for v, b in variants.items()]:
        if "card" not in last:
            raise TaskError(f"{path}: destination `{name}` {at} ends on a `reach:`; the last of a path is a card, "
                            "whose state `ends:` is read in")
    showing = body.get("ends_showing")
    if showing is not None and (not isinstance(showing, dict) or set(showing) - SHOWING_KEYS or not showing.get("tag")):
        raise TaskError(f"{path}: {name}: `ends_showing:` is {{tag, text?, says?}}, not {showing!r}")
    for h in _all_holds(body):
        if not isinstance(h, dict) or set(h) - HOLD_KEYS or not h.get("read") or not h.get("pick"):
            raise TaskError(f"{path}: {name}: a hold is {{read, pick, is | is_not | in, host?, auth?, says?}}, "
                            f"not {h!r}")
        if h.get("host", "node") not in ("node", "peer"):
            raise TaskError(f"{path}: {name}: a hold's `host:` is node or peer, not {h.get('host')!r}")
    del yaml
    return Task(name, Path(path), doc, ov, body, {str(k): str(v) for k, v in (doc.get("texts") or {}).items()})


def _all_holds(body: dict) -> list:
    return list(body.get("holds") or []) + [h for t in body.get("then") or [] for h in (t.get("holds") or [])]


# ─── the plan ────────────────────────────────────────────────────────────────

@dataclass
class Plan:
    task: str
    place: dict                   # where the plan starts: {screen, circle, tab}
    has_agent: bool
    window: str
    cards: list
    contexts: dict
    steps: list                   # card_plan.Step
    finals: dict                  # card -> its values where its part of the journey ends
    texts: dict = field(default_factory=dict, repr=False)
    variant: str = "control"

    def not_asked(self) -> dict:
        """card -> {instance: gap id}: what the cards' models draw on this path and the run does not ask of the
        app, each by the code gap that declares it."""
        out: dict = {}
        for s in self.steps:
            for inst, gap in (s.other.get("not_asked") or {}).items():
                out.setdefault(s.card, {})[inst] = gap
        return out

    def counts(self) -> dict:
        person = [s for s in self.steps if s.kind in cp.PERSON]
        return {"steps": len(self.steps), "person": len(person),
                "navigation": sum(1 for s in person if s.other.get("navigation")),
                "app": sum(1 for s in self.steps if s.kind in cp.APP_ACTS),
                "node": sum(1 for s in self.steps if s.kind == "answer")}

    def lines(self) -> list[str]:
        return [s.line(self.texts) for s in self.steps]

    def as_dict(self) -> dict:
        return {"task": self.task, "variant": self.variant, "predicted": self.variant != "control",
                "place": self.place, "has_agent": self.has_agent, "window": self.window,
                "cards": self.cards, "contexts": self.contexts, "counts": self.counts(), "finals": self.finals,
                "not_asked": self.not_asked(),
                "steps": [asdict(s) for s in self.steps]}


def _reach(place: dict, screen: str, has_agent: bool, window: str, variant: str = "control") -> list:
    """The shell's presses from `place` to `screen`, each a step the person takes. Under the destinations shell
    (CSD-149) a press on a `proposed:` tag says so: that shell is not built."""
    from testing.gate import nav_map  # noqa: PLC0415
    if variant == nav_map.DESTINATIONS:
        got = nav_map.hops_destinations(place, screen, has_agent=has_agent)
        tags, proposed = got if got is not None else (None, None)
    else:
        tags = nav_map.hops_from(place, screen, has_agent=has_agent, compact=window == "compact")
        proposed = [False] * len(tags or [])
    if tags is None:
        raise TaskError(f"reach {screen}: the nav map has no way there on this build "
                        f"({'with' if has_agent else 'without'} an assistant)"
                        + (" under the destinations shell (CSD-149 §2.7, §2.11)" if variant == nav_map.DESTINATIONS else ""))
    out = []
    for i, (tag, new) in enumerate(zip(tags, proposed)):
        kind = ("the circle" if tag.startswith("circle_") else "the tab" if tag.startswith("tab_")
                else "the destination" if tag.startswith("destination_") else "the row")
        other = {"navigation": True, "reach": screen}
        if new:
            other["proposed"] = True
        if i == len(tags) - 1:
            other["arrive"] = screen
        out.append(cp.Step(0, SHELL, "press", f"press {tag} ({kind}, on the way to {screen}"
                           + ("; a proposed tag, CSD-149" if new else "") + ")",
                           inst=tag, primitive="Action", tags=[tag], other=other))
    return out


def _gap_ids(card_file: Path) -> set:
    """The ids of the card's `csd:code_gaps` entries (the block's own grammar: `- id: <id>` at the margin)."""
    text = Path(card_file).read_text(encoding="utf-8")
    block = re.search(r"^```yaml csd:code_gaps[ \t]*\n(.*?)^```", text, re.S | re.M)
    return set(re.findall(r"^- id:\s*(\S+)\s*$", block.group(1), re.M)) if block else set()


def _graph(j: cp.Journey, card: str) -> cp.CardGraph:
    """The card's graph, with the two members of the journey's `cards:` that are this repository's applied:

    blank_ok   {instance: [text, ...]}: a write this instance sends with that text blank. The engine never plans a
               write with one of its texts blank (the node would refuse an empty name); a write that carries a
               text OR a pick (CSD-103's invitation: a typed key, or the contact picked) is sent with the text
               blank when the person picks.
    (and a destination's `ends_showing: {tag, text?}`: what the screen draws where the person's task ends, waited
    for after the last step so a clip ends on it)

    not_drawn  {instance: <gap id>} or {instance: {gap: <gap id>, under: <sheet>}}: an instance the card's model
               draws on this path and the code does not, by the `csd:code_gaps` entry of that card that declares
               it; with `under:`, only while that ConfirmSheet is open. A gap the card does not declare is an
               error, so the line goes when the gap closes.
    """
    g = j.graph(card)
    if getattr(g, "_task_extras", None) is not None:
        return g
    extra = j.ov.card_extra(card)
    for inst, texts in (extra.get("blank_ok") or {}).items():
        if inst not in g.by_id:
            raise TaskError(f"overlay: {card} `blank_ok` names `{inst}`, which is no instance of the card")
        g.sends_text[inst] = [t for t in g.sends_text.get(inst, []) if t not in set(texts or [])]
    declared = _gap_ids(g.path)
    not_drawn = {}
    for inst, v in (extra.get("not_drawn") or {}).items():
        gap, under = (str(v.get("gap")), v.get("under")) if isinstance(v, dict) else (str(v), None)
        if under is not None and (under not in g.by_id or g.by_id[under]["primitive"] != "ConfirmSheet"):
            raise TaskError(f"overlay: {card} `not_drawn` {inst}: `under: {under}` is no ConfirmSheet of the card")
        not_drawn[str(inst)] = (gap, under)
    for inst, (gap, _) in not_drawn.items():
        if inst not in g.by_id:
            raise TaskError(f"overlay: {card} `not_drawn` names `{inst}`, which is no instance of the card")
        if gap not in declared:
            raise TaskError(f"overlay: {card} `not_drawn` says `{inst}` is the code gap `{gap}`, and the card "
                            f"declares no such gap (it declares {sorted(declared) or 'none'}): the gap closed, "
                            "so the line goes too")
    g._task_extras = not_drawn  # type: ignore[attr-defined]
    return g


def _card_leg(j: cp.Journey, leg: dict, window: str, where: str, has_agent: Optional[bool] = None) -> tuple:
    """(steps, context, the card's values where the leg ends): the card from its start to each mark in turn. A card
    that reads `window` or `mode` and whose leg does not name it is planned in the build's own."""
    card = str(leg["card"])
    g = _graph(j, card)
    ctx = {str(k): str(v) for k, v in (leg.get("context") or {}).items()}
    if "window" in g.m.context and "window" not in ctx:
        ctx["window"] = window
    if "mode" in g.m.context and "mode" not in ctx and has_agent is not None:
        ctx["mode"] = "agent" if has_agent else "node"
    state = g.start(ctx)
    steps: list = []
    defaults = j.ov.node_default(card)
    for i, mark in enumerate(leg["to"]):
        asked = {**(leg.get("answers") or {}), **(mark.get("answers") or {})}
        # An answer a mark names says what differs from the node's default answer, and keeps the rest of it: the
        # engine leaves every value such an answer does not name free, and the search then takes the first.
        asked = {k: ([{**(defaults.get(k) or {}), **a} if isinstance(a, dict) else a for a in v]
                     if isinstance(v, list) else v) for k, v in asked.items()}
        wants, rest = cp.split_wants(g, asked, defaults)
        if rest:
            raise TaskError(f"{where} to[{i}]: {card} declares none of {sorted(rest)}")
        if "through" in mark:
            act = str(mark["through"])
            if act not in g.by_id:
                raise TaskError(f"{where} to[{i}]: `through: {act}` is no instance of {card}")
            hops = cp.search(g, [state], wants, goal_edge=lambda s, e, act=act: e.inst == act and e.kind in cp.PERSON)
            said = f"the person takes `{act}`"
        else:
            until = g.guard(str(mark["until"]), f"{where} to[{i}] until")
            hops = cp.search(g, [state], wants, goal_state=until)
            said = f"`{mark['until']}`"
        if hops is None:
            raise TaskError(f"{where} to[{i}]: {card} has no path to where {said}, from where the mark before "
                            f"left it, with {mark.get('answers') or leg.get('answers') or 'the node defaults'}")
        seg, _ = cp.steps_of(j, hops, {card: wants}, real=True)
        for st, h in zip(seg, hops):
            sheet = h.after[g.ex.sheet_i]
            for inst, (gap, under) in g._task_extras.items():  # type: ignore[attr-defined]
                if under is not None and sheet != under:
                    continue
                if any(inst in part for part in (st.drawn, st.appear, st.states)):
                    st.other.setdefault("not_asked", {})[inst] = gap
                for part in (st.drawn, st.appear, st.vanish, st.states):
                    part.pop(inst, None)
        steps += seg
        if hops:
            state = hops[-1].after
    for st in steps:
        if st.kind == "pick" and st.inst in g.by_id:
            # A Choice whose options are drawn per row of data (CSD-103's picker: one row per contact) is claimed in
            # the card by a keyed `was:` family (`row_community_add_contact_$key`), which names no one option. The
            # engine gives a pick only the tags an option owns, so it would look for the derived tag alone; the
            # family is the option's tag here, and the driver takes the row that is drawn.
            was = g.by_id[st.inst].get("was")
            family = [o for o in ([was] if isinstance(was, str) else list(was or []) if not isinstance(was, dict) else [])
                      if "$" in o]
            st.tags += [o for o in family if o not in st.tags]
    return steps, ctx, g.values(state)


def plan(task: Task, place: dict, has_agent: bool, window: str, texts: Optional[dict] = None,
         j: Optional[cp.Journey] = None, variant: str = "control") -> Plan:
    """The task's steps from `place`: each `reach:` as the shell's presses, each card to its marks. The same
    arguments give the same plan. `variant` is the shell (nav_map.VARIANTS): today's, or CSD-149's destinations."""
    from testing.gate import nav_map  # noqa: PLC0415
    if window not in ("wide", "compact"):
        raise TaskError(f"window is wide or compact, not {window!r}")
    if variant not in nav_map.VARIANTS:
        raise TaskError(f"variant is one of {list(nav_map.VARIANTS)}, not {variant!r}")
    j = j or cp.Journey(overlay=task.overlay)
    texts = {**task.texts, **(texts or {})}
    steps, cards, contexts, finals = [], [], {}, {}
    at = dict(place)
    for i, leg in enumerate(task.legs_for(variant)):
        where = f"{task.name} path[{i}]"
        if "reach" in leg:
            screen = str(leg["reach"])
            steps += _reach(at, screen, has_agent, window, variant)
            at = {**at, "screen": screen}
            continue
        seg, ctx, vals = _card_leg(j, leg, window, where, has_agent)
        card = str(leg["card"])
        steps += seg
        cards.append(card)
        contexts[card], finals[card] = ctx, vals
        at = {**at, "screen": str((j.graph(card).m.blocks.get("surface") or {}).get("screen") or "")}
    for n, s in enumerate(steps, 1):
        s.n = n
    cp.mark_settle(steps)
    for s in steps:
        if s.other.get("navigation"):
            s.settle = False          # the shell draws no card state; the press's arrival is checked by screen
    missing = sorted({s.text_key for s in steps if s.text_key and s.text_key not in texts})
    if missing:
        raise TaskError(f"{task.name}: the plan types into {missing}, texts the model does not hold; the journey's "
                        "`texts:` gives them")
    last = cards[-1]
    ends = j.graph(last).guard(str(task.body["ends"]), f"{task.name} ends")
    g = j.graph(last)
    if not ends(tuple(finals[last].get(n, "-") if g.m.kind[n] != "snapshot" else "-" for n in g.m.slots)):
        raise TaskError(f"{task.name}: the path ends in a state of {last} where `ends:` ({task.body['ends']}) does "
                        "not hold")
    return Plan(task.name, dict(place), has_agent, window, cards, contexts, steps, finals, texts, variant)


def print_plan(p: Plan, out: Callable = print) -> None:
    c = p.counts()
    if p.variant != "control":
        out(f"arm B, the destinations shell (CIRIS_VARIANT_SHELL={p.variant}): a PREDICTION from the cards (CSD-149 is "
            "envisioned; its tags are proposed and no code draws them), not a run")
        where = f"destination {p.place.get('destination')}"
    else:
        where = f"circle {p.place.get('circle')}, tab {p.place.get('tab')}"
    out(f"task: {p.task}   starts on: {p.place.get('screen')} ({where})   window: {p.window}   "
        f"cards: {' -> '.join(p.cards)}")
    for line in p.lines():
        out(line)
    for card, insts in p.not_asked().items():
        for inst, gap in insts.items():
            out(f"not asked of the app: {card} `{inst}` (code gap `{gap}`)")
    out(f"counts: {c['steps']} steps; {c['person']} the person takes, {c['navigation']} of them navigation; "
        f"{c['app']} the app's own; {c['node']} answers of the node")


# ─── the node, afterwards ────────────────────────────────────────────────────

_SEL = re.compile(r"^(\w+)\[(\w+)(?:=(.*))?\]$")


def pick(doc: Any, path: str) -> Any:
    """A dotted path. `name[k]` is the first item of the list `name` whose `k` is true (the engine's own,
    card_drive.pick); `name[k=v]` the first whose `k` is `v` as text."""
    cur = doc
    for part in re.findall(r"(?:[^.\[\]]|\[[^\]]*\])+", path):      # a dot inside `[k=v]` is the value's own
        m = _SEL.match(part)
        if m:
            items = cur.get(m.group(1)) if isinstance(cur, dict) else None
            key, want = m.group(2), m.group(3)
            cur = next((x for x in items or [] if isinstance(x, dict)
                        and (x.get(key) is True if want is None else str(x.get(key)) == want)), None)
        else:
            cur = cur.get(part) if isinstance(cur, dict) else None
    return cur


def _fill(text: Any, values: dict) -> Any:
    if not isinstance(text, str):
        return text
    try:
        return text.format_map(values)
    except (KeyError, IndexError, ValueError):
        return text


def check_holds(holds: list, values: dict, sessions: dict, get: Callable) -> list[dict]:
    """Every hold against the node it names: pass, fail or unreadable, each with what was read. `values` fill a
    `{name}` in a route, a pick or a wanted value; `sessions` is host -> (url, owner session)."""
    out, cache = [], {}
    for h in holds:
        read, path_pick = _fill(str(h["read"]), values), _fill(str(h["pick"]), values)
        row = {"read": read, "host": h.get("host", "node"), "pick": path_pick, "says": h.get("says", "")}
        if "{" in read or "{" in path_pick:
            out.append({**row, "result": "unreadable", "why": "a `{name}` in it names no value of this run"})
            continue
        url, token = sessions.get(row["host"]) or (None, None)
        if not url:
            out.append({**row, "result": "unreadable", "why": f"this run has no {row['host']} to read"})
            continue
        if h.get("auth") == "owner" and not token:
            out.append({**row, "result": "unreadable", "why": "the route needs the owner's session and none was taken"})
            continue
        verb, route = read.split(" ", 1)
        key = (url, route)
        if key not in cache:
            cache[key] = get(f"{url.rstrip('/')}{route}", token if h.get("auth") == "owner" else None)
        status, doc = cache[key]
        if status is None or not 200 <= int(status) < 300:
            out.append({**row, "result": "fail", "why": f"{verb} {route} answered {status}: {str(doc)[:200]}"})
            continue
        got = pick(doc, path_pick)
        if "is" in h:
            want = _fill(h["is"], values)
            ok, exp = got == want, f"is {want!r}"
        elif "is_not" in h:
            ok, exp = got != h["is_not"], f"is not {h['is_not']!r}"
        elif "in" in h:
            ok, exp = got in h["in"], f"is one of {h['in']}"
        else:
            ok, exp = got is not None, "is present"
        out.append({**row, "result": "pass" if ok else "fail", "got": got, "why": f"{path_pick} {exp}, got {got!r}"})
    return out


def settle_holds(holds: list, values: dict, sessions: dict, get: Callable, seconds: float,
                 sleep: Callable = time.sleep, now: Callable = time.monotonic) -> list[dict]:
    """The holds, read until none fails or `seconds` have passed: a write the screen has shown can reach a second
    node a moment later."""
    end = now() + seconds
    while True:
        rows = check_holds(holds, values, sessions, get)
        if not any(r["result"] == "fail" for r in rows) or now() >= end:
            return rows
        sleep(2.0)


# ─── driving ─────────────────────────────────────────────────────────────────

def place_of(state: dict) -> dict:
    return {"screen": str(state.get("screen") or ""), "circle": str(state.get("circle") or ""),
            "tab": str(state.get("tab") or "")}


def settled_state(drv, opening: Callable, seconds: float, sleep: Callable = time.sleep,
                  now: Callable = time.monotonic) -> dict:
    """The app's `/state` once it stands where it opens, or the last one read when `seconds` have passed. A leg's
    first run ends as the app opens itself (Setup, then Startup, then its landing), and the suite after it can
    start inside that second: the place is read until it is the opening one, never taken from one read."""
    end, state = now() + seconds, {}
    while True:
        try:
            state = drv.state() or {}
        except Exception:  # noqa: BLE001 — a read mid-transition is not an answer
            state = {}
        has_agent = str(state.get("clientMode") or "").upper() == "AGENT"
        if state and place_of(state) == opening(has_agent):
            return state
        if now() >= end:
            return state
        sleep(0.5)


def window_of(platform: Optional[str] = None) -> str:
    """The layout a leg's app draws: a phone's is compact, a desktop window's is wide (HARNESS_PLATFORM)."""
    p = (platform or os.environ.get("HARNESS_PLATFORM") or "desktop").strip().lower()
    return "compact" if p in ("android", "ios") else "wide"


def leg_capture(env: Optional[dict] = None) -> str:
    """What the platform leg this runs on captures (the dispatch's `capture`, in HARNESS_LEG), else `none`. A leg's
    suite is not told it on its command line, and a task films exactly when its leg does."""
    try:
        said = json.loads((os.environ if env is None else env).get("HARNESS_LEG") or "{}").get("capture")
    except ValueError:
        said = None
    return said if said in ("none", "stills", "clips", "marketing") else "none"


def _wait_screen(drv, screen: str, seconds: float) -> Optional[str]:
    end, got = time.monotonic() + seconds, ""
    while True:
        try:
            got = str(drv.screen())
        except Exception:  # noqa: BLE001 — a read mid-transition is not an answer
            got = ""
        if got == screen:
            return None
        if time.monotonic() >= end:
            return got
        time.sleep(0.25)


def _wait_tag(drv, tag: str, text: str, seconds: float, sleep: Callable = time.sleep,
              now: Callable = time.monotonic) -> Optional[str]:
    """None once `tag` is drawn saying `text` (any text when it is empty); else what was drawn last. A `tag`
    ending in `*` is every tag with that head (one row of a list, whose key the journey cannot know)."""
    end, last = now() + seconds, "not drawn"
    head = tag[:-1] if tag.endswith("*") else None
    while True:
        try:
            hits = [e for e in drv.tree() if (e.test_tag.startswith(head) if head is not None else e.test_tag == tag)]
        except Exception:  # noqa: BLE001 — a tree read mid-transition is not an answer
            hits = []
        if hits:
            if not text or any(text in str(e.text or "") for e in hits):
                return None
            last = "drawn saying " + " | ".join(repr(str(e.text or "")) for e in hits[:4])
        if now() >= end:
            return last
        sleep(0.5)


def _report(path: Optional[Path], name: str, status: str, why: str) -> None:
    """The suite's report, as the leg reads it (`format: json`): one test, the task."""
    if path:
        Path(path).parent.mkdir(parents=True, exist_ok=True)
        Path(path).write_text(json.dumps({"tests": [{"name": name, "status": status, "why": why}]}, indent=1),
                              encoding="utf-8")


def cmd_plan(args) -> int:
    from testing.gate import nav_map  # noqa: PLC0415
    try:
        task = load(find(args.task), args.destination)
        has_agent = args.mode == "agent"
        variant = nav_map.variant(args.variant)
        place = nav_map.opening_destinations() if variant == nav_map.DESTINATIONS else nav_map.opening(has_agent)
        p = plan(task, place, has_agent, args.window, variant=variant)
    except ValueError as e:
        print(f"FAIL {e}")
        return 1
    except cp.PlanError as e:
        print(f"FAIL {e}")
        return 1
    if args.json:
        print(json.dumps(p.as_dict(), indent=1, sort_keys=True, default=str))
    else:
        print_plan(p)
    return 0


def cmd_run(args) -> int:  # noqa: PLR0915 — one run, top to bottom, as first_run.cmd_run is
    from testing.gate import nav_map as _nm  # noqa: PLC0415
    if _nm.variant() != _nm.GRID:
        print(f"FAIL {_nm.VARIANT_ENV}={_nm.variant()}: the destinations shell (CSD-149) is not built, so arm B is "
              "planned (`plan --variant destinations`) and not run")
        return 1
    from ciris_harness import capture as cap  # noqa: PLC0415
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    from ciris_harness import harness_ports as ports  # noqa: PLC0415
    from ciris_harness import run_record as rr  # noqa: PLC0415
    from ciris_harness import run_spec  # noqa: PLC0415
    from ciris_harness import stills  # noqa: PLC0415
    from testing.gate import nav_map, task_seed  # noqa: PLC0415

    args.capture = args.capture or leg_capture()
    capture_dir = Path(args.capture_dir) if args.capture_dir else None
    record_path = Path(args.record) if args.record else (capture_dir or Path("harness-records")) / OUT_RECORD
    rec = rr.Recorder("task run", {"task": args.task, "destination": args.destination, "spec": args.spec,
                                   "capture": args.capture, "from_here": bool(args.from_here)})
    seeded = clips = camera = timeline = pace = None
    sink: dict = {}
    verdict, why = "error", ""
    try:
        task = load(find(args.task), args.destination)
        spec = run_spec.load(args.spec) if args.spec else None
        device = args.device or next(iter((spec or {}).get("devices") or {}), "app")
        drv = ports.need("screen")(args.test_url)
        state = settled_state(drv, nav_map.opening, args.timeout)
        has_agent = str(state.get("clientMode") or "").upper() == "AGENT"
        place, opens = place_of(state), nav_map.opening(has_agent)
        window = args.window or window_of()
        rec.doc["start"] = {"place": place, "opening": opens, "at_opening": place == opens, "has_agent": has_agent,
                            "window": window, "needs": task.doc["needs"]}
        if place != opens and not args.from_here:
            raise TaskError(f"`needs: owned`: the app stands on {place}, and a signed-in app opens on {opens}; "
                            "the task is measured from where the app opens (--from-here starts where it stands)")
        j = cp.Journey(overlay=task.overlay)
        rec.doc["request"]["texts"] = dict(task.texts)
        if not args.no_seed:
            seeded = task_seed.run(task.doc.get("seed"), node_url=args.node_url, node_binary=args.node_binary,
                                   peer_work=args.peer_work, username=args.username, password=args.password)
        else:
            from testing.gate import two_node as tn  # noqa: PLC0415
            seeded = task_seed.Seeded(values=dict(kv.partition("=")[::2] for kv in args.value or []),
                                      sessions={"node": (args.node_url.rstrip("/"),
                                                         tn.login(args.node_url.rstrip("/"), args.username, args.password))})
        rec.doc["seed"] = {"seeds": task.doc.get("seed") or [], "values": dict(seeded.values), "notes": list(seeded.notes)}
        p = plan(task, place, has_agent, window, j=j)
        rec.provenance(j)                         # after the plan: the digests are of the cards it loaded
        rec.doc["plan"] = p.as_dict()
        print_plan(p)
        # The app reads its lists by itself (People every 10 s): the run starts once it draws what the seed made,
        # so the clip opens on the screen a person opening the app would see.
        for screen, tag, text in seeded.shown_by:
            if place["screen"] != screen:
                continue
            last = _wait_tag(drv, tag, text, SEED_SHOWN_S)
            if last is not None:
                raise TaskError(f"the seed made {tag}" + (f" saying {text!r}" if text else "") + f", and {screen} "
                                f"had it {last} {SEED_SHOWN_S:.0f} s after the seed (the list reads itself "
                                "every 10 s)")

        def arrive(st) -> None:
            want = st.other.get("arrive")
            if want:
                got = _wait_screen(drv, want, args.timeout)
                if got is not None:
                    raise dr.DriveFailure(f"step {st.n} ({st.label}): the press reaches {want}; the app is on "
                                          f"{got or 'no screen'}")

        timeline = cap.Timeline()
        hooks = [arrive]
        if spec is not None and args.capture in ("stills", "clips", "marketing") and capture_dir is not None:
            wanted = [m for m in stills.moments(spec) if m.device == device]
            if wanted:
                camera = stills.Camera(capture_dir / cap.STILLS_DIR, wanted, {device: drv}, default=device,
                                       **stills.floor_settings(spec))
                hooks.append(camera.after_step)
        if args.capture in ("clips", "marketing") and capture_dir is not None:
            clips = cap.Clips(Path(args.clips_dir) if args.clips_dir else capture_dir / cap.CLIPS_DIR,
                              {device: drv}, spec, limit_s=args.clip_limit_s)
            clips.start(timeline)
            hooks.append(clips.after_step)
        said = cap.run_pace(spec, args.capture)
        if said is not None and said["held"]:
            pace = cap.Pace(said["step_s"])
            hooks.append(pace.after_step)
        elif said is not None:
            rec.doc["pace"] = said
        d = dr.DeviceDriver(drv, name=device, timeout=args.timeout, strict=not args.lenient, texts=p.texts)
        sink["report"] = d.report
        # A FILM HAS A FIRST AND A LAST SCREEN. The engine's pace is held after a step the person takes; a task's
        # plan opens on the app's own read and ends on the node's answer, so unheld the clip would show the opening
        # screen for an instant and stop as the result appears. One hold before the first step (the person looks),
        # two after the last (the result is read). They are the film's, and no step's seconds count them.
        step_s = pace.step_s if pace is not None else 0.0
        opening_hold, closing_hold = step_s, (2 * step_s if pace is not None else END_STILL_SETTLE_S)
        if opening_hold:
            time.sleep(opening_hold)
        t0 = time.monotonic()
        d.run(p.steps, after_step=lambda st: [h(st) for h in hooks])
        wall = time.monotonic() - t0
        # THE TASK'S END IS ON FILM. A clip stops at the last step, and a plan's last step is the node's answer:
        # the first-run clips ended on the screen before the one the person ends on. So the run waits for what the
        # journey says the person ends on (`ends_showing:`), and only then holds and stops the clip.
        showing = task.body.get("ends_showing")
        if showing:
            tag, text = str(showing["tag"]), str(_fill(showing.get("text") or "", {**p.texts, **seeded.values}))
            last = _wait_tag(drv, tag, text, args.timeout)
            rec.doc["ends_showing"] = {"tag": tag, "text": text, "drawn": last is None, "last": last}
            if last is not None:
                raise dr.DriveFailure(f"the task ends on `{tag}`" + (f" saying {text!r}" if text else "")
                                      + f"; after the last step the screen had it {last}")
        time.sleep(closing_hold)
        if camera is not None:
            camera.finish()                       # the `end` stills, on the screen the last step left
        if clips is not None:                     # the clip is the person's task: it ends before the node is read
            clips_doc = clips.stop()
            rec.doc["clips"] = {"dir": str(clips.out), "status": clips_doc["status"],
                                "clips": clips_doc["clips"]}
            clips = None
        held = pace.held_s if pace is not None else 0.0
        rec.doc["timing"] = {
            "says": "steps_s is each step's own seconds, summed: what the app and the node took, with no hold in "
                    "it. wall_s is the first step to the last as driven, holds included.",
            "steps_s": round(sum(float(s.get("seconds") or 0) for s in d.report.steps), 2),
            "wall_s": round(wall, 2), "pace_held_s": held, "opening_hold_s": opening_hold,
            "closing_hold_s": closing_hold}
        values = {**p.texts, **seeded.values}
        get = dr.HttpNodeReader().get
        holds = settle_holds(list(task.body.get("holds") or []), values, seeded.sessions, get, args.settle)
        further = []
        for t in task.body.get("then") or []:
            row = {"says": t.get("says", ""), "did": None, "holds": []}
            if t.get("do"):
                from testing.gate import two_node as tn  # noqa: PLC0415
                call = t["do"]
                verb, route = _fill(str(call["call"]), values).split(" ", 1)
                url, token = seeded.sessions.get(call.get("host", "node")) or (None, None)
                status, body = tn.http(verb, f"{url}{route}", token, call.get("body")) if url else (None, "no such host")
                row["did"] = {"call": f"{verb} {route}", "host": call.get("host", "node"), "status": status,
                              "answer": str(body)[:300]}
                if status is None or not 200 <= int(status) < 300:
                    # what was to happen did not: its holds say nothing about the app, and are not read as failures
                    row["holds"] = [{"read": h.get("read"), "host": h.get("host", "node"), "result": "unreadable",
                                     "says": h.get("says", ""), "why": f"{verb} {route} answered {status}"}
                                    for h in t.get("holds") or []]
                    row["did"]["result"] = "fail" if url else "unreadable"
                    further.append(row)
                    continue
            row["holds"] = settle_holds(list(t.get("holds") or []), values, seeded.sessions, get, args.settle)
            further.append(row)
        d.report.holds = holds
        rec.doc["then"] = further
        for u in task.body.get("unreadable") or []:
            holds.append({"read": None, "result": "unreadable", "why": str(u)})
        bad = [h for h in holds if h["result"] == "fail"]
        bad_then = [h for t in further for h in t["holds"] if h["result"] == "fail"]
        if bad:
            verdict, why = "fail", ("the node does not hold what the destination says: "
                                    + "; ".join(f"{h['read']} {h['why']}" for h in bad))
        elif bad_then:
            verdict, why = "fail", ("the person's task held, and what follows it did not: "
                                    + "; ".join(f"{h['read']} on the {h['host']} {h['why']}" for h in bad_then))
        else:
            verdict = "pass"
        filmed = (rec.doc.get("clips") or {}).get("status")
        if verdict == "pass" and filmed not in (None, "pass"):
            # asked to film and did not: the task held, and the run is not the recording it was dispatched to be
            verdict, why = "error", ("the task held and its clip did not: clips " + filmed + ": " + "; ".join(
                str(c.get("why") or "") for c in rec.doc["clips"]["clips"] if c.get("status") != "pass"))
    except dr.DriveFailure as e:
        verdict, why = "fail", str(e)
    except (cp.PlanError, task_seed.SeedFailed, run_spec.SpecError, hc.HarnessError) as e:
        verdict, why = "error", f"{type(e).__name__}: {e}"
    except Exception as e:  # noqa: BLE001 — recorded with its type, never a traceback the record does not hold
        verdict, why = "error", f"{type(e).__name__}: {e}"
    finally:
        rep = sink.get("report")
        if rep is not None:
            rec.doc["steps"], rec.doc["holds"], rec.doc["warnings"] = list(rep.steps), list(rep.holds), list(rep.warnings)
        if pace is not None:
            rec.doc["pace"] = pace.as_dict()
        if clips is not None:                     # the run stopped before its end: what was filmed is kept
            m = clips.stop()
            rec.doc["clips"] = {"dir": str(clips.out), "status": m["status"], "clips": m["clips"]}
        if camera is not None:
            for s_ in camera.finish():
                timeline.mark(s_["name"], "still", s_["device"], status=s_["status"], step=s_["step"])
        if timeline is not None and capture_dir is not None:
            timeline.write(capture_dir)
        rec.doc["verdict"] = verdict
        rec.verdict(verdict == "pass", why or None)
        out = rec.write(record_path)
        if camera is not None:
            camera.write_manifest(record_sha256=rr.sha256(out), run="task run")
        if seeded is not None and not args.keep_peer:
            seeded.down()
    steps = rec.doc.get("steps") or []
    counts = (rec.doc.get("plan") or {}).get("counts") or {}
    line = (f"{len(steps)} of {counts.get('steps', '?')} steps driven; {counts.get('person', '?')} the person takes, "
            f"{counts.get('navigation', '?')} of them navigation; "
            f"{(rec.doc.get('timing') or {}).get('steps_s', '?')} s in the steps")
    print(f"record: {record_path}", file=sys.stderr)
    print(f"{verdict.upper()} {args.task}: {line}" + (f"; {why}" if why else ""))
    _report(args.report, args.task, verdict, f"{line}; {why}" if why else line)
    return 0 if verdict == "pass" else 1


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("plan", help="the plan from where a signed-in app opens, and its counts")
    p.add_argument("task", help="a journey's name (case_overlays/destinations/<name>.yaml) or its file")
    p.add_argument("--destination", help="which destination, when the file names several")
    p.add_argument("--mode", choices=("node", "agent"), default="node", help="the build: without or with an assistant")
    p.add_argument("--window", choices=("wide", "compact"), default="wide")
    p.add_argument("--variant", choices=("control", "destinations"),
                   help="the shell: today's (control) or CSD-149's (destinations); default: CIRIS_VARIANT_SHELL, "
                        "else control")
    p.add_argument("--json", action="store_true")
    r = sub.add_parser("run", help="seed, plan from where the app stands, drive, read the node")
    r.add_argument("task")
    r.add_argument("--destination")
    r.add_argument("--test-url", default="http://127.0.0.1:9091")
    r.add_argument("--node-url", default="http://127.0.0.1:4243")
    r.add_argument("--node-binary", type=Path, help="the ciris-server binary a seeded peer runs (the leg's own)")
    r.add_argument("--peer-work", type=Path, help="the seeded peer's work directory (its home is under it)")
    r.add_argument("--username", default=DEFAULT_LOGIN["username"])
    r.add_argument("--password", default=DEFAULT_LOGIN["password"])
    r.add_argument("--window", choices=("wide", "compact"), help="default: by HARNESS_PLATFORM (a phone is compact)")
    r.add_argument("--spec", help="a run spec: its `pace` is held when the run films, its `stills` are taken")
    r.add_argument("--device", help="the run spec's device this app is (default: its first)")
    r.add_argument("--capture", choices=("none", "stills", "clips", "marketing"),
                   help="default: the leg's own (HARNESS_LEG's `capture`), else none")
    r.add_argument("--capture-dir", help="stills/, clips/, the cut list and the record go here")
    r.add_argument("--clips-dir", help="where the clip and its manifest go (default: <capture-dir>/clips). On a leg "
                   "this is under the leg's own clips/, so the task's clip ships in `harness-clips-<leg>`")
    r.add_argument("--clip-limit-s", type=float, default=900.0)
    r.add_argument("--record", help=f"where the record goes (default: <capture-dir>/{OUT_RECORD})")
    r.add_argument("--report", type=Path, help="the suite report the leg reads (`format: json`)")
    r.add_argument("--timeout", type=float, default=60.0)
    r.add_argument("--settle", type=float, default=90.0, help="seconds a hold is read for before it fails")
    r.add_argument("--lenient", action="store_true", help="an instance the app does not draw is a warning")
    r.add_argument("--from-here", action="store_true", help="start where the app stands, not only where it opens")
    r.add_argument("--no-seed", action="store_true", help="the node already holds the seed; give --value name=value")
    r.add_argument("--value", action="append", help="with --no-seed: a seed's value, name=value (repeatable)")
    r.add_argument("--keep-peer", action="store_true", help="leave the seeded peer running (a developer's run)")
    args = ap.parse_args(argv)
    try:
        return {"plan": cmd_plan, "run": cmd_run}[args.cmd](args)
    except hc.HarnessError as e:
        print(f"FAIL harness configuration: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
