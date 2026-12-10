"""Drive a card trace on a running app, and read the node afterwards.

    python3 -m ciris_harness.first_run run new_id --test-url http://127.0.0.1:9091 --node-url http://127.0.0.1:4243
    python3 -m ciris_harness.first_run run new_id --dry          # the plan, and what each step waits for

Each step of a `card_plan.Trace` (or a dial's plan) becomes one thing done to the app's automation server
(`testing/driver.py`): a press or a pick is a click on the instance's tag, an edit is an input. Which tag: the one
the card derives, or a `was:` tag the card records for it (today's Kotlin may still draw the old name). A node
answer and an act the app performs by itself are not done: they are WAITED for. After every step where the person
acts next (and at the end) the screen must show what the card draws in that state: every instance the card says is
present, each StateBlock in the state the card says, and nothing the card says has gone. A failure reads

    step 9 (CSD-147 node claim is done): the card says FieldRow `claimed` is drawn here (txt_setup_completion_claimed
    | setup_ownership_claimed); the app drew: btn_setup_continue, setup_ownership_error, ...

At the end the destination's post-condition is read from the node (`holds:` in the overlay): routes the node
really serves, with the owner's session where the route needs one. A check the card's path makes moot (its `when:`
is false in the state the trace ended in) is skipped and said; what cannot be read back is listed as unreadable.

A node answer the path assumes and the real node would not give by itself is ARMED on the case proxy, in order,
as one queue (`case_proxy.py` POST /queue), before the run starts.
"""

from __future__ import annotations

import json
import re
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from typing import Any

from ciris_harness import card_plan as cp


class DriveFailure(AssertionError):
    """The app did not draw what the card says, or would not take a step. The message is card-says versus app-drew."""


def _rx(tag: str) -> re.Pattern:
    return re.compile(cp.csd5.tag_pattern(tag))


def match_tag(aliases: list[str], tags: dict[str, str], key: str | None = None) -> str | None:
    """The first tag on screen that is one of `aliases` (templates and `<per>` keys match any key, or `key`)."""
    for a in aliases:
        if a in tags:
            return a
    for a in aliases:
        if "$" in a or "<" in a:
            rx = _rx(a)
            for t in sorted(tags):
                if rx.fullmatch(t) and (key is None or t.endswith(key) or key in t):
                    return t
    return None


def tag_key(tag: str, aliases: list[str]) -> str | None:
    """The key a keyed tag carries: what its template's `$x` / `<per>` part matched."""
    for a in aliases:
        if "$" in a or "<" in a:
            head = re.split(r"\$|<", a, maxsplit=1)[0]
            if tag.startswith(head) and _rx(a).fullmatch(tag):
                return tag[len(head):]
    return None


@dataclass
class Report:
    steps: list[dict] = field(default_factory=list)
    warnings: list[str] = field(default_factory=list)
    holds: list[dict] = field(default_factory=list)
    ok: bool = True
    failure: str | None = None

    def as_dict(self) -> dict:
        return {"ok": self.ok, "failure": self.failure, "steps": self.steps, "warnings": self.warnings,
                "holds": self.holds}


class DeviceDriver:
    """One running app. `drv` is a `harness_ports.Screen` (this repo's: `testing.driver.TestAutomationServer`).
    `navigate` is a `harness_ports.Navigator`; `node` a `harness_ports.NodeReader` (default: HttpNodeReader)."""

    def __init__(self, drv, name: str = "app", timeout: float = 30.0, poll: float = 0.3, strict: bool = True,
                 texts: dict | None = None, navigate=None, log=print, run: str = "local", node_url: str | None = None,
                 node=None):
        self.drv, self.name, self.timeout, self.poll, self.strict = drv, name, timeout, poll, strict
        self.run_id, self.node_url = run, node_url
        self.node = node or HttpNodeReader()
        self.texts = {k: str(v).replace("{run}", run) for k, v in (texts or {}).items()}
        self.values: dict[str, str] = {}
        self.navigate_fn = navigate
        self.log = log
        self.report = Report()
        self._last_drawn: dict = {}

    # ── the screen ───────────────────────────────────────────────────────────

    def screen_tags(self) -> dict[str, str]:
        out = {}
        for e in self.drv.tree():
            value = e.input_value if getattr(e, "input_value", None) is not None else (e.text or "")
            out[e.test_tag] = value
        return out

    def _fail(self, step: cp.Step, what: str, tags: dict | None = None) -> None:
        tags = self.screen_tags() if tags is None else tags
        drew = ", ".join(sorted(tags)[:40]) or "<nothing>"
        msg = f"step {step.n} on {self.name} ({step.card} {step.label}): the card says {what}; the app drew: {drew}"
        self.report.ok, self.report.failure = False, msg
        raise DriveFailure(msg)

    def wait_for(self, step: cp.Step, aliases: list[str], timeout: float | None = None, key: str | None = None,
                 what: str | None = None) -> tuple[str, str]:
        end = time.monotonic() + (self.timeout if timeout is None else timeout)
        tags: dict = {}
        next_refresh = time.monotonic() + 5.0
        while True:
            try:
                tags = self.screen_tags()
            except Exception:  # noqa: BLE001 — a tree read mid-transition is not an answer
                tags = {}
            hit = match_tag(aliases, tags, key)
            if hit:
                return hit, tags[hit]
            if time.monotonic() > end:
                self._fail(step, what or f"`{step.inst}` is drawn here ({' | '.join(aliases)})", tags)
            if step.wait_by and time.monotonic() > next_refresh:
                r = match_tag(step.wait_by, tags)
                if r:
                    try:
                        self.drv.click(r)
                    except Exception:  # noqa: BLE001
                        pass
                next_refresh = time.monotonic() + 5.0
            time.sleep(self.poll)

    def settle(self, step: cp.Step) -> None:
        """Wait until the screen shows what the card draws after `step`, or fail saying what is missing."""
        end = time.monotonic() + (step.wait_seconds or self.timeout)
        while True:
            tags = self.screen_tags()
            missing = self._missing(step, tags)
            if not missing:
                self._last_drawn = step.drawn
                return
            if time.monotonic() > end:
                # Not strict: an instance the app does not draw (yet) is a warning; a StateBlock in the wrong state
                # is still a failure, since that is the card's claim about the node's answer.
                if not self.strict and all(k != "state" for k, _ in missing):
                    for _, m in missing:
                        self.report.warnings.append(f"step {step.n} on {self.name}: the card says {m} (not strict)")
                    self._last_drawn = step.drawn
                    return
                self._fail(step, "; ".join(m for _, m in missing), tags)
            if step.wait_by:
                r = match_tag(step.wait_by, tags)
                if r:
                    try:
                        self.drv.click(r)
                    except Exception:  # noqa: BLE001
                        pass
            time.sleep(self.poll)

    def _missing(self, step: cp.Step, tags: dict) -> list[tuple[str, str]]:
        out = []
        for inst, aliases in step.drawn.items():
            if inst in step.states:
                continue
            if aliases and not match_tag(aliases, tags):
                out.append(("drawn", f"`{inst}` is drawn here ({' | '.join(aliases)})"))
        for inst, st in step.states.items():
            want, aliases = st["state"], st["tags"]
            root = next((t for t in step.drawn.get(inst, []) if "__" not in t), None)
            if root and root in tags and tags[root] == want:
                continue
            if aliases and match_tag(aliases, tags):
                others = [t for t in tags if root and t.startswith(root + "__") and t not in aliases]
                if not others:
                    continue
            out.append(("state", f"StateBlock `{inst}` is `{want}` here ({' | '.join(aliases or [str(root)])})"))
        for inst, aliases in self._last_drawn.items():
            if inst not in step.drawn and aliases and match_tag(aliases, tags) and not any(
                    "$" in a or "<" in a for a in aliases):
                out.append(("absent", f"`{inst}` is no longer drawn here, and {match_tag(aliases, tags)} is"))
        return out

    def _input_into_view(self, tag: str, text: str) -> None:
        """Type into a Field; iOS refuses input on a Field below the fold, so scroll to it as for a click."""
        self._into_view(tag, lambda: self.drv.input(tag, text))

    def _click_into_view(self, tag: str) -> None:
        self._into_view(tag, lambda: self.drv.click(tag))

    def _into_view(self, tag: str, act) -> None:
        """Click; when the app refuses because the control is composed but off screen (below the fold, which is
        where a step's secondary links and long forms put things), scroll toward it and try again. A person
        scrolls too; the card says the control is there, not that it is above the fold. Bounded: after the
        scrolls the last refusal is raised unchanged."""
        last: Exception | None = None
        for direction in (None, "down", "down", "down", "down", "up", "up", "up", "up", "up", "up", "up", "up"):
            if direction is not None:
                try:
                    self.drv.scroll_to(tag, direction=direction)
                except Exception:  # noqa: BLE001 — an app with no /scroll: the next click says why
                    pass
            try:
                act()
                return
            except Exception as e:  # noqa: BLE001
                last = e
                if "off screen" not in str(e):
                    raise
        assert last is not None
        raise last

    # ── one step ─────────────────────────────────────────────────────────────

    def do(self, step: cp.Step, values: dict | None = None) -> dict:
        """Perform one step; returns the values it read (a `read`), raises DriveFailure."""
        if values:
            self.values.update(values)
        got: dict = {}
        t0 = time.monotonic()
        k = step.kind
        if k in ("press", "pick", "confirm", "cancel"):
            what = f"{step.primitive or ''} `{step.inst}` can be {'picked' if k == 'pick' else 'pressed'} here".strip()
            tag, _ = self.wait_for(step, step.tags, what=what + f" ({' | '.join(step.tags)})")
            attach = step.other.get("attach")
            if attach:
                got.update(self.arm(step, attach))
            try:
                self._click_into_view(tag)
            except Exception as e:  # noqa: BLE001 — DriverError: the app refused the click
                self._fail(step, f"{what}; the click on {tag} was refused: {e}")
        elif k == "edit":
            text = self.values.get(step.text_ref) if step.text_ref else self.texts.get(step.text_key or "")
            if text is None:
                self._fail(step, f"the Field `{step.inst}` is typed with `{step.text_ref or step.text_key}`, which "
                                 "this run does not hold")
            tag, _ = self.wait_for(step, step.tags, what=f"the Field `{step.inst}` is drawn here ({' | '.join(step.tags)})")
            try:
                self._input_into_view(tag, text)
            except Exception as e:  # noqa: BLE001
                self._fail(step, f"the Field `{step.inst}` takes text; input on {tag} failed: {e}")
        elif k == "navigate":
            if self.navigate_fn is None:
                self._fail(step, f"the run reaches {step.other.get('screen')} here, and this driver has no navigation")
            why = self.navigate_fn(self.drv, step.other)
            if why:
                self._fail(step, f"the run reaches {step.other.get('screen')}: {why}")
        elif k == "read":
            tag, text = self.wait_for(step, step.tags, timeout=step.wait_seconds or None,
                                      what=f"`{step.inst}` is drawn here to read ({' | '.join(step.tags)})")
            value = tag_key(tag, step.tags) if step.other.get("key") else text
            if not value:
                self._fail(step, f"`{step.inst}` carries a value to read here; {tag} carries none")
            got[step.var] = value
            self.values[step.var] = value
        elif k == "wait":
            key = self.values.get(step.text_ref or "")
            if key is None:
                self._fail(step, f"the key `{step.text_ref}` was read earlier; this run does not hold it")
            self.wait_for(step, step.tags, timeout=step.wait_seconds or None, key=key,
                          what=f"`{step.inst}` keyed {key} is drawn here")
        elif k == "observe":
            # an observation, never a verdict: the node's count of direct links (card_reach.direct_links)
            got[f"observe.{self.name}.{step.other.get('what')}"] = (
                self.node.direct_links(self.node_url) if self.node_url else "no node URL: not observed")
        elif k == "signout":
            if self.node_url:
                token = self.node.login(self.node_url, self.texts.get("username", ""), self.texts.get("password", ""))
                got[f"signout.{self.name}"] = self.node.sign_out(self.node_url, token)
            else:
                got[f"signout.{self.name}"] = "no node URL: not signed out"
        elif k in ("auto", "poll", "answer", "handoff"):
            pass
        else:
            self._fail(step, f"a step of kind `{k}`, which this driver does not perform")
        if step.settle and step.drawn is not None and k not in ("read", "navigate", "wait", "observe", "signout"):
            self.settle(step)
        self.report.steps.append({"n": step.n, "device": self.name, "label": step.label, "ok": True,
                                  "seconds": round(time.monotonic() - t0, 2), **({"read": got} if got else {})})
        return got

    def arm(self, step: cp.Step, attach: dict) -> dict:
        """Hand the press its file before it is pressed (CIRISClient#395): the press opens the platform picker,
        which no runner can drive, so `/inject-file` with the attach's `target` arms the add and the press takes it.
        Returns what was added, by name, for the report."""
        name = str(attach["name"]).replace("{run}", self.run_id)
        data = str(attach.get("text", "")).replace("{run}", self.run_id).encode("utf-8")
        try:
            self.drv.inject_file(name, attach.get("media_type", "application/octet-stream"), data,
                                 target=attach.get("target", "files"))
        except Exception as e:  # noqa: BLE001 — DriverError: the app refused the file
            self._fail(step, f"`{step.inst}` takes a file in place of the picker; /inject-file refused {name}: {e}")
        return {f"attached.{self.name}.{step.inst}": name}

    def run(self, steps: list[cp.Step], after_step=None) -> Report:
        """Drive every step; `after_step(step)`, when given, is called once each step has run (stills.Camera)."""
        for st in steps:
            self.do(st)
            if after_step is not None:
                after_step(st)
        return self.report


def read_text(drv, step: cp.Step, timeout: float) -> str:
    """For `agree`: the text an instance draws (used by the coordinator on each device)."""
    d = DeviceDriver(drv, timeout=timeout)
    _, text = d.wait_for(step, step.tags)
    return text


# ─── the node, afterwards ────────────────────────────────────────────────────

def _get(url: str, token: str | None = None, timeout: float = 10.0) -> tuple[int | None, Any]:
    req = urllib.request.Request(url, headers={"Authorization": f"Bearer {token}"} if token else {})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            raw = r.read().decode("utf-8", "replace")
            return r.status, (json.loads(raw) if raw.strip() else None)
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(raw)
        except json.JSONDecodeError:
            return e.code, raw
    except (urllib.error.URLError, TimeoutError, OSError) as e:
        return None, str(e)


def login(node_url: str, username: str, password: str) -> str | None:
    """POST /v1/auth/login (src/auth/session.rs SessionGrant): the owner's session, or None."""
    req = urllib.request.Request(f"{node_url.rstrip('/')}/v1/auth/login", method="POST",
                                 data=json.dumps({"username": username, "password": password}).encode(),
                                 headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            doc = json.loads(r.read() or b"{}")
    except (urllib.error.URLError, TimeoutError, OSError, json.JSONDecodeError):
        return None
    doc = doc.get("data", doc) if isinstance(doc, dict) else {}
    return doc.get("access_token") if isinstance(doc, dict) else None


class HttpNodeReader:
    """The engine's `harness_ports.NodeReader`: the CIRIS node's routes over HTTP, standard library only."""

    def login(self, node_url: str, username: str, password: str) -> str | None:
        return login(node_url, username, password)

    def get(self, url: str, token: str | None = None) -> tuple:
        return _get(url, token)

    def call(self, method: str, url: str, token: str | None = None, body: dict | None = None) -> tuple:
        from ciris_harness import card_reach  # noqa: PLC0415
        return card_reach.call(method, url, token, body)

    def direct_links(self, node_url: str, token: str | None = None) -> int | None:
        from ciris_harness import card_reach  # noqa: PLC0415
        return card_reach.direct_links(node_url, token)

    def sign_out(self, node_url: str, token: str | None) -> dict:
        from ciris_harness import card_reach  # noqa: PLC0415
        return card_reach.sign_out(node_url, token)


def pick(doc: Any, path: str) -> Any:
    """`data.setup_required`, `nodes[is_self].announced`: a dotted path; `[k]` selects the list item whose k is true."""
    cur = doc
    for part in path.split("."):
        m = re.fullmatch(r"(\w+)\[(\w+)\]", part)
        if m:
            cur = (cur or {}).get(m.group(1)) if isinstance(cur, dict) else None
            cur = next((x for x in (cur or []) if isinstance(x, dict) and x.get(m.group(2)) is True), None)
        else:
            cur = cur.get(part) if isinstance(cur, dict) else None
    return cur


def check_holds(j: cp.Journey, destination: str, finals: dict[str, dict], node_url: str, agent_url: str | None = None,
                token: str | None = None, get=_get) -> list[dict]:
    """Every `holds:` read of the destination, against the node: pass, fail, skip (its `when:` is false on the
    card's path) or unreadable. `finals` is each card's values where the trace ended."""
    d = j.ov.destinations[destination]
    card = list(finals)[-1]
    g = j.graph(card)
    vals = finals[card]
    s = tuple(vals.get(n, "-") for n in g.m.slots)
    out = []
    cache: dict = {}
    for h in d.holds:
        verb, path = str(h["read"]).split(" ", 1)
        row = {"read": h["read"], "pick": h["pick"], "says": h.get("says", "")}
        if h.get("when") and not g.guard(h["when"], f"holds {h['read']}")(s):
            out.append({**row, "result": "skip", "why": f"the card's path makes it moot ({h['when']} is false)"})
            continue
        host = agent_url if h.get("host") == "agent" else node_url
        if not host:
            out.append({**row, "result": "unreadable", "why": f"no {h.get('host', 'node')} URL was given"})
            continue
        if h.get("auth") == "owner" and not token:
            out.append({**row, "result": "unreadable", "why": "the route needs the owner's session and none was taken"})
            continue
        key = (host, path, h.get("auth"))
        if key not in cache:
            cache[key] = get(f"{host.rstrip('/')}{path}", token if h.get("auth") == "owner" else None)
        status, doc = cache[key]
        if status is None or status >= 400:
            out.append({**row, "result": "fail", "why": f"{verb} {path} answered {status}: {str(doc)[:200]}"})
            continue
        got = pick(doc, h["pick"])
        if "is" in h:
            want = h["is"]
            if isinstance(want, dict) and "local" in want:
                want = want["map"].get(vals.get(want["local"]))
            ok = got == want
            exp = f"is {want!r}"
        elif "is_not" in h:
            ok, exp = got != h["is_not"], f"is not {h['is_not']!r}"
        elif "in" in h:
            ok, exp = got in h["in"], f"is one of {h['in']}"
        else:
            ok, exp = got is not None, "is present"
        known = h.get("known") or {}
        if not ok and "value" in known and got == known["value"]:
            # A known red: the node answers a value an open issue names. Recorded, not passed and not failed, so a
            # run stays honest about it and goes red again the day the node answers something else wrong.
            out.append({**row, "result": "known", "got": got,
                        "why": f"{h['pick']} {exp}, got {got!r}: known, {known.get('issue', 'no issue named')}"})
            continue
        out.append({**row, "result": "pass" if ok else "fail", "got": got, "why": f"{h['pick']} {exp}, got {got!r}"})
    for u in d.unreadable:
        out.append({"read": None, "result": "unreadable", "why": u})
    return out


def proxy_queue(steps: list[cp.Step]) -> list[dict]:
    """The case proxy's queue for a trace: every armed answer, in the order the trace meets them."""
    return [{"verb": s.arm["verb"], "path": s.arm["path"], "answer": s.arm["answer"]} for s in steps if s.arm]
