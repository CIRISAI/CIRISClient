"""A device that is not an app: a bare node (or an agent) driven over its HTTP API, as one executor of a dial.

    ex = ApiDevice("a", {"node": "http://127.0.0.1:4243"}, bindings, texts)
    Coordinator({"a": ex, "b": other}).run(plan.steps)

CIRISServer's native rig has no client UI: a "device" there is a node driven over its routes. This executor lets a
dial's plan (`card_dial.resolve`, the same steps an app is driven by) run against such a device, so a dial is not
a UI-only thing. It satisfies the plan's CLAIMS by calling routes; it cannot press anything, so it says so:

  a node answer (a step with `member` and `route`)  the device makes the call itself (the route the card names,
                                    `via:`) and the answer's class must be the one the plan assumes: a read `ok` is
                                    2xx, `failed` is no answer; a write `done` is 2xx, `refused` 4xx, `failed` no
                                    answer or 5xx. A refused or failed step that answered otherwise is a failure.
  `read` / `wait` / `agree`         the instance's binding says which route draws it and where (`pick`, a dotted
                                    path as card_drive.pick reads it). With no binding the step FAILS by name: a
                                    claim this device cannot check is not a pass.
  a person's act (press, pick, edit, confirm, cancel) and the app's own (auto, poll, navigate, handoff)
                                    performed by the route call it leads to; an edit keeps its text for the bodies
                                    that follow. Each is reported `ui-only`, never as pressed. An instance binding
                                    makes the act a call of its own.
  `observe` / `signout`             through the NodeReader, as the app driver does.

BINDINGS (JSON, owned by the host: the server's topology would write them, not this repo):

    {"hello":     {"verb": "GET", "path": "/v1/health"},
     "instances": {"device_contact_code": {"verb": "GET", "path": "/v1/self/add-device", "pick": "data.code",
                                           "auth": "owner"}},
     "members":   {"send": {"body": {"code": "{code}"}},
                   "open_window": {"keep": {"link": "data.link"}}}}

`{name}` in a path or a body string is filled from the run's texts, the values read so far, and what was typed
(by the Field's text key); a name that is not there fails the step by name. `keep` stores a value of an answer
for later templates.
"""

from __future__ import annotations

import json
import re
import time
from dataclasses import dataclass, field
from pathlib import Path

from ciris_harness import card_drive as dr

_SLOT = re.compile(r"\{([^{}]+)\}")
UI_ONLY = ("press", "pick", "edit", "confirm", "cancel", "auto", "poll", "navigate", "handoff")


class ApiError(Exception):
    """A step this device cannot satisfy; the message names the step and why."""


@dataclass
class ApiReport:
    steps: list = field(default_factory=list)


def _contains(got, key: str) -> bool:
    if isinstance(got, (list, tuple)):
        return any(_contains(x, key) for x in got)
    if isinstance(got, dict):
        return any(_contains(x, key) for x in got.values())
    return got is not None and (str(got) == key or key in str(got))


class ApiDevice:
    """A `harness_ports.Executor` over a node's HTTP API. `hosts` is {"node": url, "agent": url?}."""

    def __init__(self, name: str, hosts: dict, bindings: dict | None = None, texts: dict | None = None,
                 reader=None, run: str = "local", timeout: float = 30.0, poll: float = 0.5):
        self.name, self.hosts, self.run_id = name, dict(hosts), run
        b = bindings or {}
        unknown = set(b) - {"hello", "instances", "members"}
        if unknown:
            raise ApiError(f"device {name}: bindings have unknown member(s) {sorted(unknown)}")
        self.hello_b, self.inst_b, self.member_b = b.get("hello"), dict(b.get("instances") or {}), dict(b.get("members") or {})
        self.texts = {k: str(v).replace("{run}", run) for k, v in (texts or {}).items()}
        self.node = reader or dr.HttpNodeReader()
        self.timeout, self.poll = timeout, poll
        self.values: dict = {}
        self.typed: dict = {}
        self.report = ApiReport()
        self._token: str | None = None

    # ── the coordinator's executor ───────────────────────────────────────────

    def hello(self, timeout: float) -> dict:
        if self.hello_b:
            status, doc = self._call(self.hello_b, None)
            if status is None or status >= 400:
                raise dr.DriveFailure(f"device {self.name}: the API did not answer its hello "
                                      f"({self.hello_b.get('verb', 'GET')} {self.hello_b['path']}: {status})")
        return {"device": self.name, "where": "api", "hosts": self.hosts}

    def execute(self, step, values: dict, op: str = "do") -> dict:
        self.values.update(values or {})
        t0 = time.monotonic()
        try:
            if op == "text":
                return {"ok": True, "text": str(self._read(step, "agree"))}
            got, how = self._do(step)
        except (ApiError, dr.DriveFailure) as e:
            return {"ok": False, "failure": f"step {step.n} on {self.name} ({step.card} {step.label}): {e}"}
        self.report.steps.append({"n": step.n, "device": self.name, "label": step.label, "how": how,
                                  "seconds": round(time.monotonic() - t0, 2)})
        return {"ok": True, "read": got}

    def stop(self) -> None:
        pass

    # ── one step ─────────────────────────────────────────────────────────────

    def _do(self, step) -> tuple[dict, str]:
        k = step.kind
        got: dict = {}
        if k == "edit":
            text = self.values.get(step.text_ref) if step.text_ref else self.texts.get(step.text_key or "")
            if text is None:
                raise ApiError(f"the Field `{step.inst}` is typed with `{step.text_ref or step.text_key}`, which "
                               "this run does not hold")
            self.typed[step.text_key or step.inst] = text
        if step.member and step.route:
            return got, self._answer(step)
        if k == "read":
            value = self._read(step, "read")
            got[step.var] = value
            self.values[step.var] = value
            return got, "route"
        if k == "wait":
            key = self.values.get(step.text_ref or "")
            if key is None:
                raise ApiError(f"the key `{step.text_ref}` was read earlier; this run does not hold it")
            self._wait(step, str(key))
            return got, "route"
        if k == "observe":
            url = self.hosts.get("node")
            got[f"observe.{self.name}.{step.other.get('what')}"] = (
                self.node.direct_links(url) if url else "no node URL: not observed")
            return got, "route"
        if k == "signout":
            url = self.hosts.get("node")
            got[f"signout.{self.name}"] = self.node.sign_out(url, self._owner()) if url else "no node URL"
            return got, "route"
        if k in UI_ONLY or k == "answer":
            b = self._bound(self.inst_b, step, step.inst)
            if b is not None:
                status, doc = self._call(b, step)
                if status is None or status >= 400:
                    raise ApiError(f"`{step.inst}` is bound to {b.get('verb', 'GET')} {b['path']}, which answered {status}")
                return got, "route"
            return got, "ui-only"
        raise ApiError(f"a step of kind `{k}`, which an API device does not perform")

    def _answer(self, step) -> str:
        """Make the call a node answer is the answer to, and hold its class to the one the plan assumes."""
        route = step.route
        b = {"verb": route["verb"], "path": route["path"], "host": route.get("host", "node"),
             **(self._bound(self.member_b, step, step.member) or {})}
        status, doc = self._call(b, step)
        cls = ("none" if status is None else "ok" if status < 300 else "refused" if status < 500 else "error")
        want = step.outcome
        good = {"ok": ("ok",), "done": ("ok",), "failed": ("none", "error"), "refused": ("refused",)}.get(want)
        if good is None:
            raise ApiError(f"`{step.member}` is answered `{want}`, which this device does not know")
        if cls not in good:
            raise ApiError(f"the card says `{step.member}` is {want} here; {b['verb']} {self._fill(b['path'], step)} "
                           f"answered {status}: {json.dumps(doc, default=str)[:200]}")
        for name, path in (b.get("keep") or {}).items():
            v = dr.pick(doc, path)
            if v is None:
                raise ApiError(f"`{step.member}` keeps `{name}` from {path}, and the answer has none")
            self.values[name] = v
        return "route"

    def _read(self, step, what: str):
        b = self._bound(self.inst_b, step, step.inst)
        if b is None:
            raise ApiError(f"`{step.inst}` is drawn here to {what}, and no route is bound to it (bindings "
                           f"`instances.{step.inst}`): an API device cannot check a claim it has no route for")
        status, doc = self._call(b, step)
        v = dr.pick(doc, b["pick"]) if b.get("pick") else doc
        if status is None or status >= 400 or v in (None, ""):
            raise ApiError(f"`{step.inst}` carries a value to {what} here; {b.get('verb', 'GET')} "
                           f"{self._fill(b['path'], step)} answered {status} with none at `{b.get('pick')}`")
        return v

    def _wait(self, step, key: str) -> None:
        b = self._bound(self.inst_b, step, step.inst)
        if b is None:
            raise ApiError(f"`{step.inst}` keyed {key} is waited for here, and no route is bound to it")
        end = time.monotonic() + (step.wait_seconds or self.timeout)
        last = None
        while True:
            status, doc = self._call(b, step)
            got = dr.pick(doc, b["pick"]) if b.get("pick") else doc
            if status is not None and status < 300 and _contains(got, key):
                return
            last = (status, got)
            if time.monotonic() >= end:
                raise ApiError(f"`{step.inst}` keyed {key} is drawn here; {b.get('verb', 'GET')} {b['path']} "
                               f"last answered {last[0]} with {json.dumps(last[1], default=str)[:200]}")
            time.sleep(self.poll)

    # ── calls ────────────────────────────────────────────────────────────────

    def _owner(self) -> str | None:
        if self._token is None and self.hosts.get("node"):
            self._token = self.node.login(self.hosts["node"], self.texts.get("username", ""),
                                          self.texts.get("password", ""))
        return self._token

    @staticmethod
    def _bound(table: dict, step, name: str | None) -> dict | None:
        """A binding by `<card>.<name>` (when two cards share a name), else by `<name>`."""
        if not name:
            return None
        return table.get(f"{step.card}.{name}") or table.get(name)

    def _fill(self, raw: str, step) -> str:
        ns = {"run": self.run_id, **self.texts, **{k: str(v) for k, v in self.values.items()}, **self.typed}

        def one(m):
            if m.group(1) not in ns:
                raise ApiError(f"`{{{m.group(1)}}}` is in a binding and this run holds no such value "
                               f"(it has {sorted(ns)})")
            return ns[m.group(1)]
        return _SLOT.sub(one, raw)

    def _body(self, body, step):
        if isinstance(body, str):
            return self._fill(body, step)
        if isinstance(body, dict):
            return {k: self._body(v, step) for k, v in body.items()}
        if isinstance(body, list):
            return [self._body(v, step) for v in body]
        return body

    def _call(self, b: dict, step) -> tuple:
        host = self.hosts.get(b.get("host", "node"))
        if not host:
            raise ApiError(f"the route is on the {b.get('host', 'node')}, and this device has no URL for it")
        verb = str(b.get("verb", "GET")).upper()
        url = host.rstrip("/") + self._fill(str(b["path"]), step)
        token = self._owner() if b.get("auth") == "owner" else None
        body = self._body(b.get("body"), step) if verb != "GET" else None
        return self.node.call(verb, url, token, body if body is not None else ({} if verb != "GET" else None))


def from_spec(name: str, spec: dict, texts: dict, run: str = "local", base: Path | None = None, reader=None) -> ApiDevice:
    """An ApiDevice from a devices.json entry: {"api": node URL, "agent": URL?, "bindings": file or object}."""
    b = spec.get("bindings") or {}
    if isinstance(b, str):
        p = Path(b)
        p = p if p.is_absolute() or base is None else base / p
        b = json.loads(p.read_text(encoding="utf-8"))
    hosts = {"node": spec["api"], **({"agent": spec["agent"]} if spec.get("agent") else {})}
    return ApiDevice(name, hosts, b, texts, reader=reader, run=run)
