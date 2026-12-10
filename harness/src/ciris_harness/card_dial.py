"""A DIAL: the mesh a peer wants, written by hand, resolved into one ordered plan over several devices.

    python3 -m ciris_harness.first_run dial plan testing/gate/dials/five_devices.yaml
    python3 -m ciris_harness.first_run dial run  testing/gate/dials/five_devices.yaml --devices devices.json

A dial names devices, the DESTINATION each is taken to (the CSD/6 word, CIRISAI/CIRISConstitution#274; the
destinations are in `case_overlays/destinations/first_run.yaml`), and assertions across them:

    dial: five_devices
    devices:
      a: {platform: linux,   destination: new_id, answers: {name: QA Owner, age: adult, visible: true}}
      b: {platform: android, destination: add_device, of: a}
    assert:
      - {file_replicates: {from: a, to: [b]}}

RESOLVING. A device going to `add_device` is a conversation between two running apps (CSD-094 on the device that
approves; on the new device, its run to the destination: the wizard, CSD-083, whose step 1 draws the add-device
section, CSD-093, then Review and apply, CSD-147), in the phases the overlay's `conversations.add_device` gives:
the approver opens the window and draws the code; the new device goes to step 1's section, and the code is READ
from the approver's screen (by the card's tags) and TYPED into it; it sends, and both draw the same number and
words, which are read on each and must agree; the approver confirms; the new device goes on through the wizard,
and Apply's join item finds the seat. An assertion is the same kind of thing over its card (CSD-007 for a
file). Devices are planned in dependency order (a device is approved by one that already got there), ties broken
by name, so the same dial gives the same plan, step for step.

The plan is data (a list of `card_plan.Step`, each naming its device); `card_coordinator.py` executes it against one
automation server per device, locally or through a rendezvous.
"""

from __future__ import annotations

import copy
from dataclasses import asdict, dataclass, field
from pathlib import Path

from ciris_harness import card_plan as cp

#: The app platforms a device runs on.
APP_PLATFORMS = ("linux", "windows", "macos", "android", "ios")
#: ... and `api`: a bare node with no app, driven over its routes (api_device), one per node the native provider
#: starts (native.py). Its test name is `qa-<run>-api-<device>` like any other.
PLATFORMS = APP_PLATFORMS + ("api",)
#: The friendly words a dial may use for a card's own answers, and the card names they stand for.
ALIASES = {
    "age": ("age", {"adult": "adult", "minor": "minor", "under_18": "minor", "declined": "declined"}),
    "visible": ("visibility", {True: "visible", False: "only_added", "true": "visible", "false": "only_added",
                               "visible": "visible", "only_added": "only_added"}),
    "steward": ("steward", None),
}
#: Words that are texts the model does not hold. A device's own name (the label typed on YOU, the name typed when
#: it is added) is ALWAYS the test name `qa-<run>-<platform>-<device>` (card_reach.test_name): a test device is
#: marked as one wherever it is named. The dial's `name` is the person's name, kept for a card that asks it.
TEXT_WORDS = {"name": ("person_name",), "username": ("username",), "password": ("password",)}
DIAL_KEYS = {"dial", "devices", "assert", "texts", "says", "reach"}
DEVICE_KEYS = {"platform", "destination", "answers", "of", "mode", "texts"}


class DialError(cp.PlanError):
    """The dial is malformed or asks for what the cards cannot give; the message names the member."""


@dataclass
class Dial:
    name: str
    devices: dict[str, dict]
    asserts: list[dict]
    texts: dict
    path: Path | None = None
    reach: str = "canonical"


def load_dial(path: Path) -> Dial:
    import yaml  # noqa: PLC0415
    return parse_dial(yaml.safe_load(Path(path).read_text(encoding="utf-8")) or {}, path)


def parse_dial(doc: dict, path: Path | None = None, ov: cp.Overlay | None = None) -> Dial:
    """Validate a dial document; every problem is a DialError naming the member."""
    if not isinstance(doc, dict):
        raise DialError("a dial is a mapping")
    extra = set(doc) - DIAL_KEYS
    if extra:
        raise DialError(f"dial: unknown member(s) {sorted(extra)}; a dial has {sorted(DIAL_KEYS)}")
    name = str(doc.get("dial") or "")
    if not cp.csd5.IDENT.match(name):
        raise DialError(f"dial: `dial:` is a lower-case id, not {name!r}")
    devs = doc.get("devices") or {}
    if not isinstance(devs, dict) or not devs:
        raise DialError("dial: `devices:` names at least one device")
    ov = ov or cp.load_overlay()
    for d, body in devs.items():
        if not cp.csd5.IDENT.match(str(d)):
            raise DialError(f"device `{d}`: a device name is a lower-case id")
        if not isinstance(body, dict):
            raise DialError(f"device `{d}`: a mapping")
        bad = set(body) - DEVICE_KEYS
        if bad:
            raise DialError(f"device `{d}`: unknown member(s) {sorted(bad)}; a device has {sorted(DEVICE_KEYS)}")
        if body.get("platform") not in PLATFORMS:
            raise DialError(f"device `{d}`: platform is one of {PLATFORMS}, not {body.get('platform')!r}")
        dest = body.get("destination")
        if dest not in ov.destinations:
            raise DialError(f"device `{d}`: destination is one of {sorted(ov.destinations)}, not {dest!r}")
        if dest == "add_device":
            of = body.get("of")
            if of not in devs or of == d:
                raise DialError(f"device `{d}`: add_device needs `of:` naming another device of the dial, not {of!r}")
        elif body.get("of") is not None:
            raise DialError(f"device `{d}`: `of:` is for add_device only")
        if body.get("mode") not in (None, "node", "agent"):
            raise DialError(f"device `{d}`: mode is node or agent")
        if "visible" not in (body.get("answers") or {}):
            raise DialError(f"device `{d}`: `answers.visible` is required (a test device joins the real network; "
                            "say whether it is visible, and false is the test default, card_reach.py)")
    asserts = []
    for i, a in enumerate(doc.get("assert") or []):
        if not isinstance(a, dict) or len(a) != 1:
            raise DialError(f"assert[{i}]: one assertion per entry, `{{name: {{...}}}}`")
        (aname, body), = a.items()
        if aname not in (ov.doc.get("assertions") or {}):
            raise DialError(f"assert[{i}]: `{aname}` is none of {sorted(ov.doc.get('assertions') or {})}")
        src, to = (body or {}).get("from"), (body or {}).get("to")
        if src not in devs or not isinstance(to, list) or not to or any(t not in devs or t == src for t in to):
            raise DialError(f"assert[{i}] {aname}: `from:` is a device and `to:` a list of the others")
        asserts.append({"name": aname, "from": src, "to": list(to)})
    _order(devs)          # a cycle is a dial error
    from ciris_harness.card_reach import provider_names  # noqa: PLC0415
    reach = doc.get("reach", "canonical")
    if reach not in provider_names():
        raise DialError(f"dial: `reach:` is one of {provider_names()}, not {reach!r}")
    return Dial(name, {k: dict(v) for k, v in devs.items()}, asserts, dict(doc.get("texts") or {}), path, reach)


def _order(devs: dict) -> list[str]:
    """Devices in dependency order: one approved by another comes after it; otherwise by name."""
    out, left = [], sorted(devs)
    while left:
        ready = [d for d in left if devs[d].get("destination") != "add_device" or devs[d]["of"] in out]
        if not ready:
            raise DialError(f"dial: the devices {left} wait on each other (`of:` makes a cycle)")
        out.append(ready[0])
        left.remove(ready[0])
    return out


def _answers_and_texts(dev: str, body: dict, dial_texts: dict) -> tuple[dict, dict]:
    answers, texts = {}, {}
    for k, v in (body.get("answers") or {}).items():
        if k in TEXT_WORDS:
            for t in TEXT_WORDS[k]:
                texts[t] = str(v)
        elif k in ALIASES:
            name, table = ALIASES[k]
            if table is not None and v not in table:
                raise DialError(f"device `{dev}`: `{k}` is one of {sorted(map(str, table))}, not {v!r}")
            answers[name] = table[v] if table is not None else v
        else:
            answers[k] = v
    texts = {**{k: str(v) for k, v in dial_texts.items()}, **texts, **{k: str(v) for k, v in (body.get("texts") or {}).items()}}
    from ciris_harness.card_reach import test_name  # noqa: PLC0415
    texts["label"] = texts["name"] = test_name("{run}", body["platform"], dev)   # `{run}` is filled at run time
    return answers, texts


def _origin_ctx(ov: cp.Overlay, dest: str, mode: str | None) -> tuple[str, dict]:
    d = ov.destinations[dest]
    for origin, ctxs in d.origins.items():
        for c in ctxs:
            if mode is None or c.get("mode", mode) == mode:
                return origin, dict(c)
    raise DialError(f"destination `{dest}` has no start in mode {mode}")


# ─── resolving ───────────────────────────────────────────────────────────────

@dataclass
class DialPlan:
    dial: str
    order: list[str]
    devices: dict[str, dict]          # device -> {platform, destination, card, context, texts (keys only)}
    steps: list[cp.Step]
    reach: str = "canonical"
    finals: dict[str, dict] = field(default_factory=dict)   # device -> {card: values at its destination}
    texts: dict[str, dict] = field(default_factory=dict, repr=False)

    def lines(self) -> list[str]:
        return [s.line(self.texts.get(s.device or "", {})) for s in self.steps]

    def as_dict(self) -> dict:
        return {"dial": self.dial, "order": self.order, "devices": self.devices, "reach": self.reach,
                "steps": [asdict(s) for s in self.steps], "finals": self.finals}


def resolve(dial: Dial, j: cp.Journey | None = None) -> DialPlan:
    j = j or cp.Journey()
    ov = j.ov
    order = _order(dial.devices)
    steps: list[cp.Step] = []
    devices, finals, texts_by = {}, {}, {}
    for dev in order:
        body = dial.devices[dev]
        dest = body["destination"]
        answers, texts = _answers_and_texts(dev, body, dial.texts)
        texts_by[dev] = texts
        if dest == "add_device":
            new = conversation(j, "add_device", {"approver": body["of"], "joiner": dev}, texts, answers,
                               mode=body.get("mode"))
            origin, ctx = _origin_ctx(ov, dest, body.get("mode"))
            devices[dev] = {"platform": body["platform"], "destination": dest, "of": body["of"], "card": origin,
                            "context": ctx, "section": (ov.destinations[dest].section or {}).get("card")}
            finals[dev] = new["finals"]
            steps += new["steps"]
            steps.append(cp.Step(0, "CSD-093", "observe",
                                 f"which path {body['of']} and {dev} ended on (relayed or direct): an observation",
                                 device=dev, other={"what": "direct_links", "peer": body["of"]}))
            continue
        origin, ctx = _origin_ctx(ov, dest, body.get("mode"))
        t = cp.plan(j, dest, answers=answers, texts=texts, origin=origin, context=ctx)
        for s in t.steps:
            s.device = dev
        steps += t.steps
        devices[dev] = {"platform": body["platform"], "destination": dest, "card": origin, "context": ctx}
        finals[dev] = t.finals
    for a in dial.asserts:
        steps += assertion(j, a["name"], a["from"], a["to"])
    for dev in order:
        steps.append(cp.Step(0, "-", "signout", f"sign {dev} out (POST /v1/auth/logout); what stays on the network is "
                                                "listed in card_reach.py", device=dev))
    for i, s in enumerate(steps, 1):
        s.n = i
    cp.mark_settle(steps)
    return DialPlan(dial.name, order, devices, steps, dial.reach, finals, texts_by)


def _screen(j: cp.Journey, card: str) -> str:
    return str((j.graph(card).m.blocks.get("surface") or {}).get("screen") or "")


def _journey_role(j: cp.Journey, b: dict, mode: str | None) -> tuple[str, dict, list[str]]:
    """A role taken to a destination: (origin, context, the cards it walks, section first)."""
    dest = b["destination"]
    if dest not in j.ov.destinations:
        raise DialError(f"overlay: a role's destination `{dest}` is no destination")
    origin, ctx = _origin_ctx(j.ov, dest, mode)
    sec = j.ov.destinations[dest].section
    ho = j.handoff(origin)
    cards = ([sec["card"]] if sec else []) + [origin] + ([ho[0]] if ho else [])
    return origin, ctx, cards


def conversation(j: cp.Journey, name: str, devices: dict[str, str], texts: dict, answers: dict | None = None,
                 mode: str | None = None) -> dict:
    """The steps of a two-device conversation (`conversations.<name>` in the overlay), each on its device.

    A role is on one card (`card:`), or is taken to a destination (`destination:`): its whole run is planned once,
    from its phases' answers, and a phase drives it `until: section` (to the end of the section its wizard draws)
    or `until: end` (the rest)."""
    conv = (j.ov.doc.get("conversations") or {}).get(name)
    if not conv:
        raise DialError(f"overlay: no conversation `{name}`")
    roles = conv["roles"]
    graphs = {r: j.graph(b["card"]) for r, b in roles.items() if b.get("card")}
    journeys = {r: _journey_role(j, b, mode) for r, b in roles.items() if b.get("destination")}
    state = {r: graphs[r].start({}) for r in graphs}
    runs: dict[str, cp.Trace] = {}
    at: dict[str, int] = {r: 0 for r in journeys}
    steps: list[cp.Step] = []
    finals: dict = {}

    def inst_graph(r: str, inst: str) -> cp.CardGraph:
        if r in graphs:
            return graphs[r]
        for c in journeys[r][2]:
            g = j.graph(c)
            if inst in g.by_id:
                return g
        raise DialError(f"conversation {name}: no card the {r} walks has an instance `{inst}`")

    for r, b in roles.items():
        if b.get("needs"):
            g = graphs[r]
            steps.append(cp.Step(0, g.id, "navigate", f"open {_screen(j, g.id)} (the {r}, a device of the ID, signed in)",
                                 device=devices[r], other={"screen": _screen(j, g.id)}))
    for i, ph in enumerate(conv["phases"]):
        if "agree" in ph:
            for pair in ph["agree"]:
                (ra, ia), (rb, ib) = list(pair.items())
                ga, gb = inst_graph(ra, ia), inst_graph(rb, ib)
                steps.append(cp.Step(0, ga.id, "agree",
                                     f"{ia} on {devices[ra]} and {ib} on {devices[rb]} draw the same text ({ph.get('says', '')})",
                                     inst=ia, tags=ga.tags_of(ia), device=devices[ra],
                                     other={"device": devices[rb], "card": gb.id, "inst": ib, "tags": gb.tags_of(ib)}))
            continue
        r = ph["role"]
        refs = {}
        for field_var, src in (ph.get("take") or {}).items():
            sg = inst_graph(src["from"], src["instance"])
            var = f"{name}.{devices[src['from']]}.{src['instance']}"
            steps.append(cp.Step(0, sg.id, "read", f"{src['instance']} on {devices[src['from']]} -> {var}",
                                 inst=src["instance"], tags=sg.tags_of(src["instance"]), device=devices[src["from"]], var=var))
            refs[field_var] = var
        if r in journeys:
            seg = _journey_phase(j, name, i, ph, r, journeys[r], runs, at, answers, texts)
            for s in seg:
                s.device = devices[r]
                if s.text_key in refs:
                    s.text_ref = refs[s.text_key]
            steps += seg
            if ph["until"] == "end":
                finals.update(runs[r].finals)
            continue
        g = graphs[r]
        want = dict(ph.get("answers") or {})
        if r == "joiner" and answers:
            want.update({k: v for k, v in answers.items() if k in g.m.locals or k in g.m.reads or k in g.m.writes})
        wants, rest = cp.split_wants(g, want, j.ov.node_default(g.id))
        if rest:
            raise DialError(f"conversation {name} phase {i}: {g.id} declares none of {sorted(rest)}")
        until = g.guard(ph["until"], f"conversation {name} phase {i}")
        hops = cp.search(g, [state[r]], wants, goal_state=until)
        if hops is None:
            raise DialError(f"conversation {name} phase {i}: {g.id} reaches no state where {ph['until']} "
                            f"with {want or 'no answers'} from where the {r} stands")
        seg, _ = cp.steps_of(j, hops, {g.id: wants}, real=True)
        for s in seg:
            s.device = devices[r]
            if s.text_key in refs:
                s.text_ref = refs[s.text_key]
            elif s.text_key is not None and s.text_key not in texts:
                raise DialError(f"conversation {name}: the {r} types into `{s.text_key}`; give the device that text")
        steps += seg
        if hops:
            state[r] = hops[-1].after
        finals[g.id] = g.values(state[r])
    cp.mark_settle(steps)
    return {"steps": steps, "finals": finals}


def _journey_phase(j: cp.Journey, name: str, i: int, ph: dict, r: str, role: tuple, runs: dict, at: dict,
                   answers: dict | None, texts: dict) -> list[cp.Step]:
    """One phase of a role taken to a destination: plan its whole run the first time (the phase's answers are its
    section's, the device's own answers are the wizard's), then hand out the part up to `until`."""
    origin, ctx, _ = role
    until = ph.get("until")
    if until not in ("section", "end"):
        raise DialError(f"conversation {name} phase {i}: a role taken to a destination runs `until: section` or "
                        f"`until: end`, not {until!r}")
    if r not in runs:
        conv = j.ov.doc["conversations"][name]
        dest = conv["roles"][r]["destination"]
        # a Field typed with a value read on the other device: the planner asks for a text, and the read gives it
        taken = {k: f"<{k}>" for p in conv["phases"] if p.get("role") == r for k in (p.get("take") or {})}
        try:
            t = cp.plan(j, dest, answers=dict(answers or {}), texts={**taken, **texts}, origin=origin, context=ctx,
                        section_answers=dict(ph.get("answers") or {}), real=True)
        except cp.PlanError as e:
            raise DialError(f"conversation {name} phase {i}: the {r} cannot be planned to {dest}: {e}") from None
        runs[r] = t
    elif ph.get("answers"):
        raise DialError(f"conversation {name} phase {i}: the {r}'s answers are given on its first phase")
    t = runs[r]
    if until == "section":
        if "section" not in t.marks:
            raise DialError(f"conversation {name} phase {i}: the {r}'s destination drives no section")
        end = t.marks["section"]
    else:
        end = len(t.steps)
    if end < at[r]:
        raise DialError(f"conversation {name} phase {i}: the {r} is already past its section")
    seg = t.steps[at[r]:end]
    at[r] = end
    for s in seg:
        if s.text_key is not None and s.text_key not in texts and s.text_key not in (ph.get("take") or {}):
            raise DialError(f"conversation {name}: the {r} types into `{s.text_key}`; give the device that text")
    return seg


def assertion(j: cp.Journey, name: str, src: str, targets: list[str]) -> list[cp.Step]:
    """The steps of a cross-device assertion over its card: act on `src`, then wait on each target."""
    a = (j.ov.doc.get("assertions") or {}).get(name)
    if not a:
        raise DialError(f"overlay: no assertion `{name}`")
    g = j.graph(a["card"])
    ctx = dict(a.get("context") or {})
    screen = _screen(j, g.id)
    steps: list[cp.Step] = []

    def phase(dev: str, spec: dict, label: str) -> list[cp.Step]:
        out = [cp.Step(0, g.id, "navigate", f"open {screen} in {ctx} on {dev}", device=dev,
                       other={"screen": screen, **ctx})]
        wants, rest = cp.split_wants(g, dict(spec.get("answers") or {}), j.ov.node_default(g.id))
        if rest:
            raise DialError(f"assertion {name}: {g.id} declares none of {sorted(rest)}")
        until = g.guard(spec["until"], f"assertion {name} {label}")
        hops = cp.search(g, [g.start(ctx)], wants, goal_state=until)
        if hops is None:
            raise DialError(f"assertion {name}: {g.id} reaches no state where {spec['until']} ({label})")
        seg, _ = cp.steps_of(j, hops, {g.id: wants}, real=True)
        for s in seg:
            s.device = dev
        return out + seg

    src_steps = phase(src, a["on_source"], "source")
    for s in src_steps:
        if s.kind == "press" and s.inst in file_acts(g):
            s.other = {**s.other, "attach": attach_for(name, src)}
    steps += src_steps
    key = a.get("agree_key")
    var = f"{name}.{src}.{key}"
    if key:
        steps.append(cp.Step(0, g.id, "read", f"the key of {key} on {src} -> {var}", inst=key, tags=g.tags_of(key),
                             device=src, var=var, other={"key": True}))
    for t in targets:
        seg = phase(t, a["on_each"], f"on {t}")
        wait_s = float(a["on_each"].get("wait_seconds") or 0)
        refresh = [tag for act in g.wait_by for tag in g.tags_of(act)]
        last = seg[-1]
        last.wait_by, last.wait_seconds = refresh, wait_s
        steps += seg
        if key:
            steps.append(cp.Step(0, g.id, "wait", f"{key} keyed {var} is drawn on {t} (within {wait_s:.0f}s)",
                                 inst=key, tags=g.tags_of(key), device=t, text_ref=var, wait_by=refresh,
                                 wait_seconds=wait_s))
    return steps


def file_acts(g) -> set[str]:
    """The acts of a card whose press opens the platform picker: each issues a write of a `file:` row and is not
    drawn per row (`pick_room` issues it too, but with the file the add's press already picked).

    Read from the card's own `csd:acts` and `writes`, so a card that renames its add keeps its file."""
    files = {w for w, body in (g.m.writes or {}).items()
             if str(((body or {}).get("row") or {}).get("family", "")).startswith("file:")}
    return {a["id"] for w in files for a in g.m.issued_by.get(w, []) if not a.get("per")}


def attach_for(assertion_name: str, device: str) -> dict:
    """The file a press of a file act takes, in place of the picker (CIRISClient#395).

    The runner hands it to the app through `/inject-file` with `target: files`, which ARMS the Files screen's add,
    then presses the add as a person would: the press takes the armed file and the upload is the screen's own
    (`card_drive.DeviceDriver.do`). `{run}` is filled at run time, so every run adds a file no earlier run added."""
    return {"target": "files", "name": f"qa-{{run}}-{device}.txt", "media_type": "text/plain",
            "text": f"CIRIS QA {assertion_name}: added on device {device} in run {{run}}.\n"}


def copy_plan(p: DialPlan) -> DialPlan:
    return copy.deepcopy(p)
