"""A FAKE app for the card runner's tests: an automation server whose screen is the card's own state.

It holds one card's model state (through `card_plan.CardGraph`, i.e. the gate's own explorer) and serves the
automation routes the driver uses (`/health`, `/screen`, `/state`, `/tree`, `/element/<tag>`, `/click`, `/input`,
`/inject-file`,
and `/navigate` for the tests' navigation). `/tree` draws the derived tag of every instance the card says is
present (a StateBlock's root carries its state as text, and its state's slot tag is drawn too), after letting the
app do what it does by itself (the card's `auto` acts, a poll) and the node answer (an `oracle` picks the branch).
A card's hand-off (`hands_off_when`) switches the fake to the chain with the handed values, as the app does.

Planted defects are arguments: `hide` (tags never drawn), `texts` (what a FieldRow says), and the oracle (what the
node answers). Nothing here is used outside `testing/`.
"""

from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from testing.gate import card_drive as dr
from testing.gate import card_plan as cp

KEY = "r1"   # the key a `per:` instance is drawn with


def default_oracle(app: "FakeApp", g: cp.CardGraph, s: tuple, edges: list[cp.Edge]) -> cp.Edge | None:
    """The happy answer: read answered / write done, carrying the overlay's node defaults where it names them."""
    defaults = app.j.ov.node_default(g.id)
    best = None
    for e in edges:
        outs = list(e.instant) or [(e.member, e.outcome)]
        if any(o not in (cp.READ_OK, cp.W_DONE) for _, o in outs):
            continue
        want = defaults.get(e.member) or {}
        if all(str(want.get(k, v)).lower() == v for k, v in e.carries):
            return e
        best = best or e
    return best


class FakeApp:
    def __init__(self, j: cp.Journey, card: str, context: dict | None = None, oracle=default_oracle,
                 hide: set | None = None, texts: dict | None = None, screens: dict | None = None, on_input=None,
                 picker: bool = False):
        self.j, self.oracle, self.hide = j, oracle, set(hide or ())
        self.texts = dict(texts or {})          # instance -> the text it draws
        self.screens = dict(screens or {})      # screen name -> (card, context)
        self.on_input = on_input
        self.lock = threading.RLock()
        self.values: dict[str, str] = {}        # Field instance -> what was typed
        self.polled = 0
        # The platform picker (CIRISClient#395). With `picker`, a press of an act that opens it (card_dial.file_acts)
        # takes the file armed by `/inject-file` target `files`, and with none armed is refused: the real app would
        # sit in a native picker no runner can drive. `added` is what was taken, by name.
        self.picker = picker
        self.armed: dict | None = None
        self.added: list[str] = []
        self.injections: list[dict] = []
        self._open(card, context or {})

    def _open(self, card: str, ctx: dict) -> None:
        self.g = self.j.graph(card)
        self.s = self.g.start(ctx)
        self.ctx = ctx

    # ── the app acting by itself ─────────────────────────────────────────────

    def tick(self, rounds: int = 30) -> None:
        with self.lock:
            for _ in range(rounds):
                es = self.g.edges(self.s)
                auto = [e for e in es if e.kind == "auto" and not e.leaves and e.target != self.s]
                if auto:
                    pick = [e for e in auto if not e.instant] or [self.oracle(self, self.g, self.s, auto) or auto[0]]
                    self.s = pick[0].target
                    continue
                answers = [e for e in es if e.kind == "answer"]
                if answers:
                    e = self.oracle(self, self.g, self.s, answers)
                    if e is not None:
                        self.s = e.target
                        continue
                if self._handoff():
                    continue
                polls = [e for e in es if e.kind == "poll" and not e.instant]
                # the app keeps a sheet open across its poll (CSD-094 gap poll-keeps-answer); the model would close it
                if polls and self.polled < 1 and self.s[self.g.ex.sheet_i] == "none":
                    self.polled += 1
                    self.s = polls[0].target
                    continue
                break
            self.polled = 0

    def _handoff(self) -> bool:
        g = self.g
        if g.handoff is None or not g.handoff(self.s):
            return False
        card, _, passes = self.j.handoff(g.id)
        ctx = self.j.chain_context(g.id, {k: self.s[g.ex.ix[k]] for k in g.m.context})
        handed = {p: self.s[g.ex.ix[p]] for p in passes}
        self._open(card, ctx)
        self.s = self.g.start({**ctx, **handed})
        return True

    # ── the screen ───────────────────────────────────────────────────────────

    def elements(self) -> list[dict]:
        self.tick()
        with self.lock:
            g, s = self.g, self.s
            out = []
            states = g.states(s)
            for iid in sorted(g.present(s)):
                inst = g.by_id[iid]
                prim = inst["primitive"]
                if prim == "Action" and (iid in g.auto or iid in g.poll):
                    continue
                if prim == "Action" and not g.m.fn(inst["_enabled"])(s):
                    continue
                key = f".{KEY}" if inst.get("per") else ""
                if prim == "Choice":
                    tags = [(t, "") for t in g.tags_of(iid)]
                elif prim == "StateBlock":
                    root = g.tags_of(iid)[0]
                    st = states.get(iid, "")
                    tags = [(root, st), (g.tags_of(iid, state=st)[0], st)]
                elif prim == "ConfirmSheet":
                    tags = [(t, "") for t in dict(g.m.tags(inst)).values()]
                else:
                    tags = [(g.tags_of(iid)[0].split(".<")[0] + key, self.texts.get(iid, self.values.get(iid, iid)))]
                for t, text in tags:
                    if t not in self.hide:
                        out.append({"testTag": t, "x": 0, "y": 0, "width": 10, "height": 10, "text": text,
                                    "canClick": prim in ("Action", "Choice", "ConfirmSheet"), "canInput": prim == "Field",
                                    "inputValue": self.values.get(iid) if prim == "Field" else None})
            return out

    def _find(self, tag: str):
        g = self.g
        for iid in g.present(self.s):
            inst = g.by_id[iid]
            if inst["primitive"] == "Choice":
                for v in g.m.domain[inst["var"]]:
                    if tag in g.tags_of(iid, option=v):
                        return iid, v
            elif inst["primitive"] == "ConfirmSheet":
                if tag in dict(g.m.tags(inst)).values():
                    return iid, "confirm" if tag.endswith("__confirm") else "cancel"
            elif dr.match_tag(g.tags_of(iid), {tag: ""}):
                return iid, None
        return None, None

    def click(self, tag: str) -> tuple[int, dict]:
        self.tick()
        with self.lock:
            iid, val = self._find(tag)
            if iid is None:
                return 404, {"success": False, "error": f"no element {tag}"}
            prim = self.g.by_id[iid]["primitive"]
            es = self.g.edges(self.s)
            if prim == "Choice":
                cand = [e for e in es if e.kind == "pick" and e.inst == iid and e.value == val]
            elif prim == "ConfirmSheet":
                cand = [e for e in es if e.kind == val and e.inst == iid]
            else:
                cand = [e for e in es if e.kind == "press" and e.inst == iid]
            if not cand and prim == "Choice":
                return 200, {"success": True, "action": "click"}     # picking what is picked changes nothing
            if not cand:
                return 409, {"success": False, "error": f"{tag} is disabled"}
            if self.picker and iid in self._file_acts():
                if self.armed is None:
                    return 409, {"success": False, "error": f"{tag} opened the platform picker and nothing was picked"}
                self.added.append(self.armed["filename"])
                self.armed = None
            e = cand[0] if len(cand) == 1 else (self.oracle(self, self.g, self.s, cand) or cand[0])
            self.s = e.target
            return 200, {"success": True, "action": "click"}

    def _file_acts(self) -> set[str]:
        from testing.gate.card_dial import file_acts  # noqa: PLC0415
        return file_acts(self.g)

    def inject_file(self, doc: dict) -> tuple[int, dict]:
        """`/inject-file`: `target: files` arms the add when one is drawn, as TestAutomationHandler does."""
        self.tick()
        with self.lock:
            self.injections.append(dict(doc))
            if doc.get("target", "chat") != "files":
                return 409, {"success": False, "error": "nothing took it: is the chat screen open?"}
            drawn = {e["testTag"] for e in self.elements()}
            if not any(t in drawn for a in self._file_acts() for t in self.g.tags_of(a)):
                return 409, {"success": False, "error": "the Files screen's add (btn_files_add) is not drawn"}
            self.armed = dict(doc)
            return 200, {"success": True, "action": "inject-file", "element": "btn_files_add"}

    def input(self, tag: str, text: str) -> tuple[int, dict]:
        self.tick()
        with self.lock:
            iid, _ = self._find(tag)
            if iid is None:
                return 404, {"success": False, "error": f"no element {tag}"}
            es = [e for e in self.g.edges(self.s) if e.kind == "edit" and e.inst == iid
                  and e.value == ("filled" if text else "blank")]
            if es:
                self.s = es[0].target
            self.values[iid] = text
            if self.on_input:
                self.on_input(self, iid, text)
            return 200, {"success": True}

    def navigate(self, other: dict) -> tuple[int, dict]:
        with self.lock:
            screen = other.get("screen")
            if screen not in self.screens:
                return 404, {"success": False, "error": f"no screen {screen}"}
            card, ctx = self.screens[screen]
            self._open(card, {**ctx, **{k: v for k, v in other.items() if k != "screen"}})
            return 200, {"success": True}


def serve(app: FakeApp) -> ThreadingHTTPServer:
    class H(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *a):
            pass

        def _send(self, code, doc):
            body = json.dumps(doc).encode()
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self):
            if self.path == "/health":
                self._send(200, {"ok": True})
            elif self.path == "/screen":
                self._send(200, {"screen": app.g.id})
            elif self.path == "/state":
                self._send(200, {"screen": app.g.id, "clientMode": "NODE", "nodeUrl": ""})
            elif self.path == "/tree":
                self._send(200, {"elements": app.elements()})
            elif self.path.startswith("/element/"):
                tag = self.path[len("/element/"):]
                el = next((e for e in app.elements() if e["testTag"] == tag), None)
                self._send(200, el) if el else self._send(404, {"error": "none"})
            else:
                self._send(404, {"error": "no route"})

        def do_POST(self):
            n = int(self.headers.get("Content-Length") or 0)
            doc = json.loads(self.rfile.read(n) or b"{}")
            if self.path == "/click":
                self._send(*app.click(doc["testTag"]))
            elif self.path == "/input":
                self._send(*app.input(doc["testTag"], doc.get("text", "")))
            elif self.path == "/navigate":
                self._send(*app.navigate(doc))
            elif self.path == "/inject-file":
                self._send(*app.inject_file(doc))
            else:
                self._send(404, {"error": "no route"})

    ThreadingHTTPServer.daemon_threads = True
    srv = ThreadingHTTPServer(("127.0.0.1", 0), H)
    threading.Thread(target=srv.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
    return srv


def nav(drv, other: dict) -> str | None:
    """The tests' navigation: the fake's /navigate route."""
    try:
        drv._call("POST", "/navigate", other)
    except Exception as e:  # noqa: BLE001
        return str(e)
    return None
