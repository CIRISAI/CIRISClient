"""A FAKE app for the card runner's tests: an automation server whose screen is the card's own state.

It holds one card's model state (through `card_plan.CardGraph`, i.e. the gate's own explorer) and serves the
automation routes the driver uses (`/health`, `/screen`, `/state`, `/tree`, `/element/<tag>`, `/click`, `/input`,
`/inject-file`,
and `/navigate` for the tests' navigation). `/tree` draws the derived tag of every instance the card says is
present (a StateBlock's root carries its state as text, and its state's slot tag is drawn too), after letting the
app do what it does by itself (the card's `auto` acts, a poll) and the node answer (an `oracle` picks the branch).
A card's hand-off (`hands_off_when`) switches the fake to the chain with the handed values, as the app does. A card
the open card EMBEDS (`embeds:`, CSD-083's step 1 drawing CSD-093's add-device section) is drawn beside it while the
open card's guard holds, with its own state, kept across leaving and coming back; a tag both draw is the open card's.

Planted defects are arguments: `hide` (tags never drawn), `texts` (what a FieldRow says), and the oracle (what the
node answers). Nothing here is used outside `testing/`.
"""

from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from ciris_harness import card_drive as dr
from ciris_harness import card_plan as cp

KEY = "r1"   # the key a `per:` instance is drawn with
#: What the app draws once a card's chain has LEFT for the signed-in shell (an act that leaves, pressed or done by the
#: app itself, such as Apply's Open): the shell's stop, which its top bar draws in every destination
#: (`NavTags.STOP_TAG`). It is what the first-run destinations' `ends_on:` waits for (client 0.7.0).
SHELL_TAG = "btn_stop_everything"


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
                 picker: bool = False, asks_router: bool = False):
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
        # /screenshot, as the desktop automation server answers it: the app writes a PNG at the path it is given.
        # `shots` is what it photographed (the screen it was on); `camera` False makes it decline.
        self.camera = True
        self.shots: list[tuple[str, str]] = []
        # POST /display-name, as the real servers answer it (TestAutomationHandler.handleDisplayName): the name the
        # app shows for its owner, set only in test mode. `test_mode` False makes it refuse, as outside test mode.
        self.test_mode = True
        self.shown_name: str | None = None
        # The chain left the card for the shell (SHELL_TAG): the screen is the shell from then on.
        self.left = False
        # The node says to ask (CSD-150): after the chain has left, setup's last question covers the shell until it is
        # answered. `clicked` is every tag pressed, by name.
        self.asks_router = asks_router
        self.clicked: list[str] = []
        self._open(card, context or {})

    def _open(self, card: str, ctx: dict) -> None:
        self.left = False                       # a card opened (a hand-off, a navigation) is the screen again
        self.g = self.j.graph(card)
        self.s = self.g.start(ctx)
        self.ctx = ctx
        self.inner: dict[str, tuple] = {}       # embedded card -> its state, from the first time it is drawn

    def _embedded(self) -> list[tuple[cp.CardGraph, tuple]]:
        """The cards drawn inside the open one in its state, each with its state (started the first time)."""
        out = []
        for card, (_, holds) in self.g.embeds.items():
            if holds(self.s):
                ig = self.j.graph(card)
                if card not in self.inner:
                    self.inner[card] = ig.start({})
                out.append((ig, self.inner[card]))
        return out

    def _set(self, g: cp.CardGraph, s: tuple) -> None:
        if g is self.g:
            self.s = s
        else:
            self.inner[g.id] = s

    def _cards(self) -> list[tuple[cp.CardGraph, tuple]]:
        return [(self.g, self.s)] + self._embedded()

    # ── the app acting by itself ─────────────────────────────────────────────

    def tick(self, rounds: int = 30) -> None:
        with self.lock:
            for _ in range(rounds):
                if self._step_one():
                    continue
                break
            self.polled = 0

    def _step_one(self) -> bool:
        """One thing the app does by itself (an auto act, a node answer, a hand-off, a poll), on the open card or a
        card it embeds. False when there is nothing left to do."""
        for g, s in self._cards():
            es = g.edges(s)
            auto = [e for e in es if e.kind == "auto" and not e.leaves and e.target != s]
            if auto:
                pick = [e for e in auto if not e.instant] or [self.oracle(self, g, s, auto) or auto[0]]
                self._set(g, pick[0].target)
                return True
            answers = [e for e in es if e.kind == "answer"]
            if answers:
                e = self.oracle(self, g, s, answers)
                if e is not None:
                    self._set(g, e.target)
                    return True
        if self._handoff():
            return True
        es = self.g.edges(self.s)
        # The app leaves by itself (Apply's Open, `auto_open`): what is drawn next is the shell.
        if not self.left and any(e.kind == "auto" and e.leaves for e in es):
            self.left = True
            return True
        polls = [e for e in es if e.kind == "poll" and not e.instant]
        # the app keeps a sheet open across its poll (CSD-094 gap poll-keeps-answer); the model would close it
        if polls and self.polled < 1 and self.s[self.g.ex.sheet_i] == "none":
            self.polled += 1
            self.s = polls[0].target
            return True
        return False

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
            if self.left:
                shown = ("btn_direct_connect_not_now", "btn_direct_connect_allow") if self.asks_router else (SHELL_TAG,)
                return [{"testTag": tag, "x": 0, "y": 0, "width": 10, "height": 10, "text": "",
                         "canClick": True, "canInput": False, "inputValue": None} for tag in shown]
            out: list[dict] = []
            for g, s in self._cards():
                seen = {e["testTag"] for e in out}
                out += [e for e in self._elements_of(g, s) if e["testTag"] not in seen]
            return out

    def _elements_of(self, g: cp.CardGraph, s: tuple) -> list[dict]:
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
        """(card, state, instance, option) of the instance drawn by `tag`: the open card first, then what it embeds."""
        for g, s in self._cards():
            iid, v = self._find_in(g, s, tag)
            if iid is not None:
                return g, s, iid, v
        return None, None, None, None

    def _find_in(self, g: cp.CardGraph, s: tuple, tag: str):
        for iid in g.present(s):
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
            self.clicked.append(tag)
            if self.left and self.asks_router and tag.startswith("btn_direct_connect_"):
                self.asks_router = False       # either answer opens the app
                return 200, {"success": True, "action": "click"}
            g, s, iid, val = self._find(tag)
            if iid is None:
                return 404, {"success": False, "error": f"no element {tag}"}
            prim = g.by_id[iid]["primitive"]
            es = g.edges(s)
            if prim == "Choice":
                cand = [e for e in es if e.kind == "pick" and e.inst == iid and e.value == val]
            elif prim == "ConfirmSheet":
                cand = [e for e in es if e.kind == val and e.inst == iid]
            else:
                # One control can be several acts of the card (CSD-083's Next: it moves on, or it marks what is
                # missing). Take every act the tag draws, in the card's order, as the planner does; which instance
                # `_find` met first is a set's order and must not decide.
                same = {i for i in g.present(s) if g.by_id[i]["primitive"] == "Action"
                        and dr.match_tag(g.tags_of(i), {tag: ""})}
                cand = [e for e in es if e.kind == "press" and e.inst in same]
            if not cand and prim == "Choice":
                return 200, {"success": True, "action": "click"}     # picking what is picked changes nothing
            if not cand:
                return 409, {"success": False, "error": f"{tag} is disabled"}
            if self.picker and iid in self._file_acts():
                if self.armed is None:
                    return 409, {"success": False, "error": f"{tag} opened the platform picker and nothing was picked"}
                self.added.append(self.armed["filename"])
                self.armed = None
            e = cand[0] if len(cand) == 1 else (self.oracle(self, g, s, cand) or cand[0])
            self._set(g, e.target)
            if e.leaves and g is self.g:
                self.left = True
            return 200, {"success": True, "action": "click"}

    def _file_acts(self) -> set[str]:
        from ciris_harness.card_dial import file_acts  # noqa: PLC0415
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
            g, s, iid, _ = self._find(tag)
            if iid is None:
                return 404, {"success": False, "error": f"no element {tag}"}
            es = [e for e in g.edges(s) if e.kind == "edit" and e.inst == iid
                  and e.value == ("filled" if text else "blank")]
            if es:
                self._set(g, es[0].target)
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

    def screenshot(self, doc: dict) -> tuple[int, dict]:
        """`/screenshot` as the desktop automation server answers it: a PNG written at the path it is given."""
        if not self.camera:
            return 503, {"success": False, "error": "window not available"}
        with self.lock:
            screen = self.g.id
        from pathlib import Path  # noqa: PLC0415
        Path(doc["path"]).write_bytes(png_of(screen))
        self.shots.append((doc["path"], screen))
        return 200, {"success": True, "path": doc["path"], "source": "fake"}


    def display_name(self, doc: dict) -> tuple[int, dict]:
        if not self.test_mode:
            return 400, {"success": False, "action": "display-name",
                         "error": "not_test_mode: a display name is shown in test mode only"}
        name = str(doc.get("name") or "").strip()
        self.shown_name = name or None
        return 200, {"success": True, "action": "display-name", "text": name}


def png_of(screen: str) -> bytes:
    """A tiny deterministic stand-in for a PNG: the signature, then the card the app shows."""
    return b"\x89PNG\r\n\x1a\n" + f"fake-app:{screen}".encode("utf-8")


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
                self._send(200, {"screen": app.g.id, "clientMode": "NODE", "nodeUrl": "",
                                 "displayName": app.shown_name or ""})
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
            elif self.path == "/screenshot":
                self._send(*app.screenshot(doc))
            elif self.path == "/display-name":
                self._send(*app.display_name(doc))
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
