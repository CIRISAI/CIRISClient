"""The card runner: destinations, the planner, the driver, two devices, the coordinator, dials, covering and chaos.

No app and no node: the apps are `testing/card_fake_app.py` (a fake automation server whose screen IS the card's
state, through the gate's own explorer), the node is a stand-in HTTP server, and the rendezvous is in memory with
injected delay and loss. Each piece has a planted defect that must go RED (`Planted...` classes), because a check
whose red path has never run is half a check.
"""

from __future__ import annotations

import copy
import json
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from testing.card_fake_app import FakeApp, default_oracle, nav, serve
from testing.driver import TestAutomationServer
from ciris_harness import card_coordinator as cc
from ciris_harness import card_dial as cd
from ciris_harness import card_drive as dr
from ciris_harness import card_plan as cp

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / "testing/fixtures"
J = cp.Journey()
TEXTS = {"username": "qaadmin", "password": "QaAdmin!2345", "label": "gate", "name": "gate", "import_dir": "/media/usb"}

#: The new-ID destination on the node client, as the cards in this tree give it. When CSD-083 or CSD-147 changes,
#: this changes: re-read it with `python3 -m testing.gate.first_run plan new_id --mode node` and update it here.
GOLDEN_NEW_ID = [
    "CSD-083 press open_signin",
    "CSD-083 signin_read answered (offered=false, web_hold=false)",
    "CSD-083 press use_local",
    "CSD-083 pick you_age.adult",
    "CSD-083 type you_name",
    "CSD-083 type you_username",
    "CSD-083 type you_password",
    "CSD-083 type you_confirm",
    "CSD-083 press you_next",
    "CSD-083 press secure_next",
    "CSD-083 press open_options",
    "CSD-083 press open_disclosure",
    "CSD-083 press private_next_review",
    "CSD-147 handoff",
    "CSD-147 press review_apply",
    "CSD-147 press run_identity",
    "CSD-147 identity is done",
    "CSD-147 press run_claim",
    "CSD-147 claim is done",
    "CSD-147 press run_session",
    "CSD-147 session is done",
    "CSD-147 press run_age",
    "CSD-147 record_age is done",
    "CSD-147 press run_visibility",
    "CSD-147 announce is done",
    "CSD-147 press run_privacy",
    "CSD-147 options is done",
    "CSD-147 press auto_open",
]


def _short(t: cp.Trace) -> list[str]:
    return [f"{s.card} {'handoff' if s.kind == 'handoff' else s.label}" for s in t.steps]


def _overlay(**changes) -> cp.Journey:
    """The merged overlay with `changes`, checked as one file. Its `parts` are dropped: with files that give a member
    differently, `check_exits` checks each part and never reads the merged overlay, so a change planted here was not
    seen and every planted defect came back green (CIRISClient#641)."""
    ov = copy.deepcopy(J.ov)
    ov.parts = []
    for k, v in changes.items():
        setattr(ov, k, v)
    return cp.Journey(ov, J.reg)


# ─── destinations ────────────────────────────────────────────────────────────

class Destinations(unittest.TestCase):
    def test_every_destination_is_reachable_none_overlap_every_end_is_named(self) -> None:
        r = cp.check_exits(J)
        self.assertEqual(r.problems, [])
        self.assertTrue(all(n > 0 for n in r.reached.values()), r.reached)
        self.assertEqual(set(r.reached), {"new_id", "new_id_with_agent", "add_device", "not_claimed"})


class PlantedDestinations(unittest.TestCase):
    """Each planted overlay goes red. Only CSD-083 (node)'s destinations, so each runs in seconds."""

    def _small(self) -> dict:
        d = copy.deepcopy(J.ov.destinations)
        keep = {k: v for k, v in d.items() if k in ("add_device", "not_claimed", "new_id")}
        for v in keep.values():
            v.origins = {c: [x for x in xs if x.get("mode") in (None, "node")] for c, xs in v.origins.items()
                         if c == "CSD-083"}
        return keep

    def _others(self) -> dict:
        """The other ends that occur without the agent build's runs."""
        agent_only = {"owned_agent_not_set_up"}
        return {k: v for k, v in J.ov.other_ends.items() if k not in agent_only}

    def test_the_small_overlay_is_green(self) -> None:
        self.assertEqual(cp.check_exits(_overlay(destinations=self._small(), other_ends=self._others())).problems, [])

    def test_two_destinations_that_hold_together_go_red(self) -> None:
        d = self._small()
        d["not_claimed"].ends_src = "age = adult"
        probs = cp.check_exits(_overlay(destinations=d, other_ends=self._others())).problems
        self.assertTrue(any("both hold" in p for p in probs), probs)

    def test_an_unreachable_destination_goes_red(self) -> None:
        d = self._small()
        d["add_device"].ends_src = "path = existing and claim_result = done and session_result = done and not started"
        probs = cp.check_exits(_overlay(destinations=d, other_ends=self._others())).problems
        self.assertTrue(any("`add_device` is reached by no run" in p for p in probs), probs)

    def test_an_end_nobody_names_goes_red(self) -> None:
        others = {k: v for k, v in self._others().items() if k != "joined_not_finished"}
        probs = cp.check_exits(_overlay(destinations=self._small(), other_ends=others)).problems
        self.assertTrue(any("no exit and no `other_ends` entry names" in p and "path=existing" in p for p in probs), probs)

    def test_a_section_that_cannot_be_reached_goes_red(self) -> None:
        d = self._small()
        d["add_device"].section = {**d["add_device"].section, "until": "sent and join = ok and join.kind = refused and join.code"}
        probs = cp.check_exits(_overlay(destinations=d, other_ends=self._others())).problems
        self.assertTrue(any("its section is not reached" in p for p in probs), probs)

    def test_a_stale_other_end_goes_red(self) -> None:
        others = self._others()
        others["never"] = {"card": "CSD-147", "ends": "path = existing and not started and started", "why": "planted"}
        probs = cp.check_exits(_overlay(destinations=self._small(), other_ends=others)).problems
        self.assertTrue(any("`never` matches no reachable end" in p for p in probs), probs)


# ─── the planner ─────────────────────────────────────────────────────────────

class Planner(unittest.TestCase):
    def test_the_golden_trace_for_the_no_ai_destination(self) -> None:
        t = cp.plan(J, "new_id", texts=TEXTS, context={"mode": "node"})
        self.assertEqual(_short(t), GOLDEN_NEW_ID)
        self.assertEqual(t.handed["age"], "adult")
        self.assertEqual(cp.classify_end(J, "CSD-083", {"mode": "node"}, t), "new_id")

    def test_the_same_request_gives_the_same_trace(self) -> None:
        a = cp.plan(cp.Journey(), "not_claimed", texts=TEXTS, context={"mode": "agent"})
        b = cp.plan(cp.Journey(), "not_claimed", texts=TEXTS, context={"mode": "agent"})
        self.assertEqual(json.dumps(a.as_dict(), sort_keys=True), json.dumps(b.as_dict(), sort_keys=True))

    def test_answers_in_order_become_one_proxy_queue(self) -> None:
        t = cp.plan(J, "new_id", answers=cp.parse_answers("claim=failed+done"), texts=TEXTS, context={"mode": "node"})
        self.assertEqual(dr.proxy_queue(t.steps), [{"verb": "POST", "path": "/v1/setup/claim-remote", "answer": {"kind": "drop"}}])
        self.assertIn("press retry_claim", [s.label for s in t.steps])

    def test_the_texts_a_trace_types_are_asked_for_never_invented(self) -> None:
        with self.assertRaisesRegex(cp.PlanError, "texts the model does not hold"):
            cp.plan(J, "new_id_with_agent", texts={})
        # Next waits for a model (harness run 50896525601): a with-AI plan types the leg's `model`, and has no plan without it.
        with self.assertRaisesRegex(cp.PlanError, "model"):
            cp.plan(J, "new_id_with_agent", texts=TEXTS)
        t = cp.plan(J, "new_id_with_agent", texts={**TEXTS, "model": "mock-model"})
        self.assertEqual(t.text_keys, ["confirm", "model", "name", "password", "username"])

    def test_add_device_drives_the_section_on_step_1_then_the_wizard_then_the_join_at_apply(self) -> None:
        t = cp.plan(J, "add_device", texts={**TEXTS, "contact": "CODE-7"}, context={"mode": "node"})
        self.assertEqual(t.cards, ["CSD-083", "CSD-093", "CSD-147"])
        short = _short(t)
        self.assertLess(short.index("CSD-083 press you_add_device"), short.index("CSD-093 press send"))
        self.assertLess(short.index("CSD-093 press send"), short.index("CSD-083 press you_next"))
        self.assertLess(short.index("CSD-083 press you_next"), short.index("CSD-147 press run_join"))
        self.assertEqual(t.steps[t.marks["section"] - 1].card, "CSD-093")
        self.assertEqual(t.steps[t.marks["section"]].label, "press you_next")
        # every person act is a tag the rebuilt screens draw (SetupTags, AddDeviceTags, the parts' Next)
        drawn = {"btn_setup_you_add_device", "input_add_device_name", "input_add_device_contact", "btn_add_device_send",
                 "step_setup_you__next.you", "step_setup_secure__next.secure", "step_setup_private__next.private",
                 "step_setup_review__next.review"}
        acts = [s.tags[0] for s in t.steps if s.kind in cp.PERSON]
        self.assertTrue(acts and set(acts) <= drawn, acts)
        self.assertEqual(t.handed["path"], "existing")
        self.assertEqual(cp.classify_end(J, "CSD-083", {"mode": "node"}, t), "add_device")

    def test_the_link_is_planned_only_when_there_is_a_sign_in_to_link(self) -> None:
        """CIRISClient#444. A new CIRIS ID with a local account has nothing to link (its claim carries the password),
        and neither has a device that joins holding no sign-in: no `run_link` step, as the app lists no such item
        (`signInToLink`). A held provider sign-in is linked on either path, and a password typed before the join is
        set on the owner. Where it is planned the app does it by itself: never a press a person is asked for."""
        def link(dest: str, answers: str | None):
            t = cp.plan(J, dest, answers=cp.parse_answers(answers) if answers else None,
                        texts={**TEXTS, "contact": "CODE-7"}, context={"mode": "node"})
            return t.handed, [s for s in t.steps if "link" in s.label]

        for dest, handed in (("new_id", {"signin": "local", "password": "filled"}),
                             ("add_device", {"signin": "none", "password": "blank"})):
            got, steps = link(dest, None)
            self.assertEqual({k: got[k] for k in handed}, handed, dest)
            self.assertEqual([s.label for s in steps], [], f"{dest}: nothing to link, and the plan has a link step")
        held = "signin_read.web_hold=true,hold_flow=done"
        for dest, answers, handed in (("new_id", held, {"path": "new", "signin": "provider"}),
                                      ("add_device", held, {"path": "existing", "signin": "provider"}),
                                      ("add_device", "signin=local,password=filled",
                                       {"path": "existing", "signin": "local", "password": "filled"})):
            got, steps = link(dest, answers)
            self.assertEqual({k: got[k] for k in handed}, handed, (dest, answers))
            self.assertEqual([(s.kind, s.label) for s in steps], [("auto", "press run_link"), ("answer", "link is done")],
                             (dest, answers))

    def test_a_section_answer_the_card_cannot_give_is_refused_by_name(self) -> None:
        with self.assertRaisesRegex(cp.PlanError, "CSD-093"):
            cp.plan(J, "add_device", texts={**TEXTS, "contact": "x"}, context={"mode": "node"},
                    section_answers={"collect_session": ["done"]})

    def test_an_answer_the_card_cannot_give_is_refused_by_name(self) -> None:
        with self.assertRaisesRegex(cp.PlanError, "visibility"):
            cp.plan(J, "new_id", answers={"visibility": "nowhere"}, texts=TEXTS, context={"mode": "node"})
        with self.assertRaisesRegex(cp.PlanError, "no path"):
            cp.plan(J, "not_claimed", answers={"claim": ["failed", "done"]}, texts=TEXTS, context={"mode": "node"})


# ─── the driver, against a fake app ──────────────────────────────────────────

class _Node(BaseHTTPRequestHandler):
    """A stand-in node for the post-condition reads."""
    protocol_version = "HTTP/1.1"
    docs: dict = {}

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
        doc = self.docs.get(self.path)
        self._send(200, doc) if doc is not None else self._send(404, {"reason_id": "none"})

    def do_POST(self):
        self.rfile.read(int(self.headers.get("Content-Length") or 0))
        self._send(200, {"access_token": "tok"}) if self.path == "/v1/auth/login" else self._send(404, {})


def _node(owned: bool = True) -> ThreadingHTTPServer:
    class N(_Node):
        docs = {"/v1/setup/status": {"data": {"setup_required": not owned}},
                "/v1/self/age": {"band": "adult"},
                "/v1/setup/owned-nodes": {"owner": "k1" if owned else None, "nodes": [{"key_id": "n", "is_self": True, "announced": True}]}}
    srv = ThreadingHTTPServer(("127.0.0.1", 0), N)
    threading.Thread(target=srv.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
    return srv


class _DriverBase(unittest.TestCase):
    def setUp(self) -> None:
        self.servers = []

    def tearDown(self) -> None:
        for s in self.servers:
            s.shutdown()
            s.server_close()

    def app(self, **kw) -> TestAutomationServer:
        srv = serve(FakeApp(J, "CSD-083", {"mode": "node"}, **kw))
        self.servers.append(srv)
        return TestAutomationServer(base_url=f"http://127.0.0.1:{srv.server_address[1]}", timeout=5)

    def run_new_id(self, **kw) -> dr.DeviceDriver:
        t = cp.plan(J, "new_id", texts=TEXTS, context={"mode": "node"})
        d = dr.DeviceDriver(self.app(**kw), timeout=2.0, texts=TEXTS)
        d.run(t.steps)
        return d


class Driver(_DriverBase):
    def test_an_app_that_draws_what_the_card_says_passes(self) -> None:
        d = self.run_new_id()
        self.assertTrue(d.report.ok)
        self.assertEqual(len(d.report.steps), len(GOLDEN_NEW_ID))

    def test_the_node_holds_the_destination(self) -> None:
        t = cp.plan(J, "new_id", texts=TEXTS, context={"mode": "node"})
        node = _node(owned=True)
        self.servers.append(node)
        url = f"http://127.0.0.1:{node.server_address[1]}"
        holds = dr.check_holds(J, "new_id", t.finals, url, token=dr.login(url, "qaadmin", "x"))
        results = {h["read"] + " " + str(h.get("pick")): h["result"] for h in holds if h["read"]}
        self.assertEqual(results["GET /v1/setup/status data.setup_required"], "pass")
        self.assertEqual(results["GET /v1/setup/owned-nodes owner"], "pass")
        self.assertEqual(results["GET /v1/self/age band"], "pass")     # the card's path recorded the age at Apply
        self.assertEqual(results["GET /v1/self/consent/capacity-analysis stance"], "skip")   # nobody asked to be scored
        self.assertTrue(any(h["result"] == "unreadable" for h in holds))


class RouterQuestionAfterSetup(_DriverBase):
    """A 0.7.7 desktop's node says to ask about the router after Apply (CSD-150), over the shell a plain first run ends on
    (`ends_on: btn_stop_everything`). The plain `new_id` run failed there on a real node, 3 of 3."""

    def end_of_new_id(self, asks: bool, driver=None) -> tuple:
        from types import SimpleNamespace  # noqa: PLC0415
        from ciris_harness import first_run as fr  # noqa: PLC0415
        from testing.gate import host_adapters  # noqa: PLC0415
        app = FakeApp(J, "CSD-083", {"mode": "node"}, asks_router=asks)
        srv = serve(app)
        self.servers.append(srv)
        url = f"http://127.0.0.1:{srv.server_address[1]}"
        drv = (driver or host_adapters.screen)(url)      # the host's own `screen` part: what every engine command drives
        t = cp.plan(J, "new_id", texts=TEXTS, context={"mode": "node"})
        dr.DeviceDriver(drv, timeout=2.0, texts=TEXTS).run(t.steps)
        rec = SimpleNamespace(doc={})
        fr._land(J, "new_id", drv, SimpleNamespace(timeout=3.0), rec, None)
        return app, rec.doc["ends_on"]

    def test_the_plain_first_run_answers_not_now_and_lands_on_the_shell(self) -> None:
        app, ended = self.end_of_new_id(asks=True)
        self.assertTrue(ended["drawn"])
        self.assertEqual([c for c in app.clicked if "direct_connect" in c], ["btn_direct_connect_not_now"])

    def test_with_no_question_nothing_of_it_is_pressed(self) -> None:
        app, ended = self.end_of_new_id(asks=False)
        self.assertTrue(ended["drawn"])
        self.assertEqual([c for c in app.clicked if "direct_connect" in c], [])

    def test_a_driver_that_does_not_answer_it_is_the_failure_that_was_seen(self) -> None:
        def silent(url):
            return TestAutomationServer(base_url=url, answers_router_question=False)
        with self.assertRaisesRegex(dr.DriveFailure, "btn_stop_everything"):
            self.end_of_new_id(asks=True, driver=silent)


class PlantedDriver(_DriverBase):
    def test_a_claim_that_landed_where_the_card_says_refused_goes_red(self) -> None:
        # The run plans a refused claim (finish without it); the app's node says yes instead, so Apply keeps running
        # (its note stays) where the card says it stopped and offers "Finish without the claim".
        def accept_claim(app, g, s, edges):
            for e in edges:
                if e.member == "claim" and e.outcome == "done":
                    return e
            return default_oracle(app, g, s, edges)
        t = cp.plan(J, "not_claimed", texts=TEXTS, context={"mode": "node"})
        d = dr.DeviceDriver(self.app(oracle=accept_claim), timeout=2.0, texts=TEXTS)
        with self.assertRaises(dr.DriveFailure) as cm:
            d.run(t.steps)
        msg = str(cm.exception)
        self.assertIn("the card says", msg)
        self.assertIn("the app drew:", msg)

    def test_a_control_the_app_does_not_draw_goes_red(self) -> None:
        with self.assertRaisesRegex(dr.DriveFailure, "opt_setup_you_age.adult"):
            self.run_new_id(hide={"opt_setup_you_age.adult"})

    def test_a_node_without_the_owner_goes_red(self) -> None:
        t = cp.plan(J, "new_id", texts=TEXTS, context={"mode": "node"})
        node = _node(owned=False)
        self.servers.append(node)
        holds = dr.check_holds(J, "new_id", t.finals, f"http://127.0.0.1:{node.server_address[1]}")
        self.assertEqual([h["read"] for h in holds if h["result"] == "fail"],
                         ["GET /v1/setup/status", "GET /v1/setup/owned-nodes"])


# ─── two devices ─────────────────────────────────────────────────────────────

class World:
    """What the two fake nodes share: the window, the code, the request, the approval."""

    def __init__(self, drawn_code: str = "CODE-7", match_a: str = "42 river", match_b: str = "42 river",
                 show_code: bool = True):
        self.code, self.drawn_code, self.match_a, self.match_b = "CODE-7", drawn_code, match_a, match_b
        self.show_code = show_code
        self.open = self.sent = self.approved = False

    def oracle(self, app, g, s, edges):
        def want(e):
            if e.member == "open_window" or any(w == "open_window" for w, _ in e.instant):
                return all(o == cp.W_DONE for _, o in e.instant)
            if e.member == "approve" or any(w == "approve" for w, _ in e.instant):
                return all(o == cp.W_DONE for _, o in e.instant)
            if e.member == "requests":
                if e.outcome != cp.READ_OK:
                    return False
                c = dict(e.carries)
                return (e.outcome == cp.READ_OK and c["kind"] == "listed" and c["open"] == str(self.open).lower()
                        and c["any"] == str(self.sent).lower()
                        and c["phase"] == ("confirmed" if self.approved else "held"))
            if g.id == "CSD-093" and e.member == "send":
                return e.outcome == (cp.W_DONE if app.values.get("contact") == self.code else cp.W_REFUSED)
            if g.id == "CSD-147" and e.member == "join":
                # Apply's join item finds the seat only once the other device confirmed
                return e.outcome == (cp.W_DONE if self.approved else cp.W_FAILED)
            if g.id == "CSD-093" and e.member == "join":
                if e.outcome != cp.READ_OK:
                    return False
                c = dict(e.carries)
                if not self.sent:
                    return c["kind"] == "resting" and c["phase"] == "dialling"
                if not self.approved:
                    return (c["kind"], c["phase"], c["code"], c["person"], c["node"]) == (
                        "joined", "waiting", "true", "true", "none")
                return (c["kind"], c["phase"], c["node"], c["code"], c["person"]) == (
                    "joined", "joined", "bound", "true", "true")
            return default_oracle(app, g, s, [e]) is e
        for e in edges:
            if want(e):
                if g.id == "CSD-093" and e.member == "send" and e.outcome == cp.W_DONE:
                    self.sent = True
                if e.member == "open_window" or any(w == "open_window" for w, _ in e.instant):
                    self.open = True
                if any(w == "approve" and o == cp.W_DONE for w, o in e.instant):
                    self.approved = True
                return e
        return None


class _PairBase(unittest.TestCase):
    def setUp(self) -> None:
        self.servers = []

    def tearDown(self) -> None:
        for s in self.servers:
            s.shutdown()
            s.server_close()

    def run_pair(self, world: World) -> cc.RunReport:
        conv = cd.conversation(J, "add_device", {"approver": "a", "joiner": "b"}, {"name": "b"}, mode="node")
        texts_a = {"device_contact_code": world.drawn_code, "device_match": world.match_a}
        hide = set() if world.show_code else {"txt_identity_management_device_contact_code"}
        a = FakeApp(J, "CSD-094", oracle=world.oracle, texts=texts_a, hide=hide,
                    screens={"IdentityManagement": ("CSD-094", {})})
        # the new device on its first run: the wizard, its step-1 section (CSD-093, embedded), then Apply
        b = FakeApp(J, "CSD-083", {"mode": "node"}, oracle=world.oracle, texts={"match": world.match_b})
        ex = {}
        for name, app in (("a", a), ("b", b)):
            srv = serve(app)
            self.servers.append(srv)
            drv = TestAutomationServer(base_url=f"http://127.0.0.1:{srv.server_address[1]}", timeout=5)
            ex[name] = cc.LocalExecutor(dr.DeviceDriver(drv, name=name, timeout=2.0, texts={"name": name}, navigate=nav))
        for i, st in enumerate(conv["steps"], 1):
            st.n = i
        return cc.Coordinator(ex, hello_timeout=1).run(conv["steps"])


class TwoDevices(_PairBase):
    def test_the_code_read_on_one_device_is_typed_on_the_other_and_both_finish(self) -> None:
        w = World()
        rep = self.run_pair(w)
        self.assertTrue(rep.ok, rep.failure)
        self.assertTrue(w.approved)
        self.assertEqual(rep.values, {"add_device.a.device_contact_code": "CODE-7"})
        self.assertTrue(any(s.get("agree") == "42 river" for s in rep.steps))

    def test_the_new_device_sends_from_step_1_and_finishes_at_apply(self) -> None:
        conv = cd.conversation(J, "add_device", {"approver": "a", "joiner": "b"}, {"name": "b"}, mode="node")
        mine = [s for s in conv["steps"] if s.device == "b"]
        send = next(i for i, s in enumerate(conv["steps"]) if s.device == "b" and s.label == "press send")
        confirm = next(i for i, s in enumerate(conv["steps"]) if s.device == "a" and s.kind == "confirm")
        apply_join = next(i for i, s in enumerate(conv["steps"]) if s.device == "b" and s.label == "press run_join")
        self.assertLess(send, confirm)
        self.assertLess(confirm, apply_join)
        typed = next(s for s in mine if s.text_key == "contact")
        self.assertEqual((typed.card, typed.tags[0], typed.text_ref), ("CSD-093", "input_add_device_contact",
                                                                       "add_device.a.device_contact_code"))
        self.assertEqual(mine[-1].label, "press auto_open")


class PlantedTwoDevices(_PairBase):
    def test_a_wrong_code_goes_red(self) -> None:
        rep = self.run_pair(World(drawn_code="CODE-8"))
        self.assertFalse(rep.ok)
        self.assertIn("the card says", rep.failure)
        self.assertIn("on b", rep.failure)

    def test_a_mismatched_match_number_goes_red(self) -> None:
        rep = self.run_pair(World(match_b="43 river"))
        self.assertFalse(rep.ok)
        self.assertIn("draw the same match", rep.failure)
        self.assertIn("'42 river' and '43 river'", rep.failure)

    def test_a_device_that_never_shows_the_code_goes_red(self) -> None:
        rep = self.run_pair(World(show_code=False))
        self.assertFalse(rep.ok)
        self.assertIn("device_contact_code", rep.failure)
        self.assertIn("on a", rep.failure)


# ─── the coordinator over a rendezvous ───────────────────────────────────────

class _Echo:
    """A driver stand-in for the rendezvous tests: performs nothing, records every step it was asked."""

    def __init__(self, name):
        self.name, self.seen = name, []
        self.drv, self.timeout = None, 1.0

    def do(self, step, values=None):
        self.seen.append(step.n)
        return {f"read.{step.n}": self.name} if step.kind == "read" else {}


def _steps(n: int, devices=("a", "b")) -> list[cp.Step]:
    return [cp.Step(i, "CSD-000", "read" if i % 3 == 0 else "press", f"step {i}", device=devices[i % len(devices)],
                    var=f"read.{i}") for i in range(1, n + 1)]


class _RvBase(unittest.TestCase):
    def run_remote(self, rv, loss=0.0, delay=0.0, n=12, hello=True, resend=0.3, timeout=5.0):
        flaky = cc.FlakyRendezvous(rv, loss=loss, delay=delay, seed=3)
        drivers = {d: _Echo(d) for d in ("a", "b")}
        threads = []
        for d in ("a", "b") if hello else ():
            w = cc.Worker(flaky, "run1", d, drivers[d], poll=0.05)
            t = threading.Thread(target=w.serve, kwargs={"idle_timeout": 20}, daemon=True)
            t.start()
            threads.append(t)
        ex = {d: cc.RemoteExecutor(flaky, "run1", d, timeout=timeout, resend=resend) for d in ("a", "b")}
        rep = cc.Coordinator(ex, hello_timeout=2).run(_steps(n))
        for t in threads:
            t.join(5)
        return rep, drivers, ex


class Rendezvous(_RvBase):
    def test_every_step_reaches_its_device_once_in_order(self) -> None:
        rep, drivers, _ = self.run_remote(cc.MemoryRendezvous())
        self.assertTrue(rep.ok, rep.failure)
        self.assertEqual(drivers["a"].seen, [2, 4, 6, 8, 10, 12])
        self.assertEqual(drivers["b"].seen, [1, 3, 5, 7, 9, 11])
        self.assertEqual(rep.values["read.3"], "b")

    def test_loss_and_delay_cost_resends_never_a_second_press(self) -> None:
        rep, drivers, ex = self.run_remote(cc.MemoryRendezvous(), loss=0.3, delay=0.05)
        self.assertTrue(rep.ok, rep.failure)
        self.assertEqual(sorted(drivers["a"].seen + drivers["b"].seen), list(range(1, 13)))
        self.assertGreater(sum(e.resends for e in ex.values()), 0)

    def test_a_github_issue_carries_it_and_is_emptied_and_closed(self) -> None:
        comments, issues = [], {}

        class Api(BaseHTTPRequestHandler):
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

            def _body(self):
                return json.loads(self.rfile.read(int(self.headers.get("Content-Length") or 0)) or b"{}")

            def do_POST(self):
                doc = self._body()
                if self.path.endswith("/issues"):
                    issues[7] = {"number": 7, "state": "open", **doc}
                    self._send(201, issues[7])
                else:
                    comments.append({"id": len(comments) + 1, "body": doc["body"]})
                    self._send(201, comments[-1])

            def do_GET(self):
                from urllib.parse import parse_qs, urlsplit
                page = int((parse_qs(urlsplit(self.path).query).get("page") or ["1"])[0])
                self._send(200, comments[(page - 1) * 100: page * 100])

            def do_DELETE(self):
                cid = int(self.path.rsplit("/", 1)[1])
                comments[:] = [c for c in comments if c["id"] != cid]
                self._send(204, {})

            def do_PATCH(self):
                issues[7].update(self._body())
                self._send(200, issues[7])

        ThreadingHTTPServer.daemon_threads = True
        srv = ThreadingHTTPServer(("127.0.0.1", 0), Api)
        threading.Thread(target=srv.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
        try:
            rv = cc.GitHubIssueRendezvous.open("o/r", "tok", "qa dial run1", api=f"http://127.0.0.1:{srv.server_address[1]}")
            rv.poll = 0.05
            rep, _, _ = self.run_remote(rv, n=6)
            self.assertTrue(rep.ok, rep.failure)
            self.assertTrue(comments)
            rv.close()
            self.assertEqual((comments, issues[7]["state"]), ([], "closed"))
        finally:
            srv.shutdown()
            srv.server_close()

    def test_the_http_relay_carries_it(self) -> None:
        relay = cc.RelayServer(token="t0k").start()
        try:
            rep, _, _ = self.run_remote(cc.HttpRendezvous(relay.url, "t0k"))
            self.assertTrue(rep.ok, rep.failure)
            with self.assertRaises(Exception):
                cc.HttpRendezvous(relay.url, "wrong")._req("PUT", "x", {"a": 1})
        finally:
            relay.stop()


class PlantedRendezvous(_RvBase):
    def test_a_device_with_no_worker_goes_red(self) -> None:
        rep, _, _ = self.run_remote(cc.MemoryRendezvous(), hello=False)
        self.assertFalse(rep.ok)
        self.assertIn("no worker said hello", rep.failure)

    def test_a_rendezvous_that_loses_everything_goes_red_and_says_which_step(self) -> None:
        rv = cc.MemoryRendezvous()
        rv.put("run1/a/hello", {})
        rv.put("run1/b/hello", {})
        ex = {d: cc.RemoteExecutor(cc.FlakyRendezvous(rv, loss=1.0), "run1", d, timeout=0.6, resend=0.2) for d in "ab"}
        rep = cc.Coordinator(ex, hello_timeout=1).run(_steps(2))
        self.assertFalse(rep.ok)
        self.assertIn("no result for step 1", rep.failure)


# ─── dials ───────────────────────────────────────────────────────────────────

FIVE = ROOT / "testing/gate/dials/five_devices.yaml"


class Dials(unittest.TestCase):
    def test_the_five_device_dial_resolves_to_the_golden_plan(self) -> None:
        plan = cd.resolve(cd.load_dial(FIVE), J)
        golden = (FIXTURES / "five_devices.plan.txt").read_text(encoding="utf-8").splitlines()
        self.assertEqual(plan.lines(), golden,
                         "re-record with: python3 -m testing.gate.first_run dial plan testing/gate/dials/five_devices.yaml "
                         "| tail -n +2 > testing/fixtures/five_devices.plan.txt (after reading the difference)")
        self.assertEqual(plan.order, ["a", "b", "c", "d", "e"])

    def test_the_same_dial_gives_the_same_plan(self) -> None:
        a = cd.resolve(cd.load_dial(FIVE), cp.Journey()).as_dict()
        b = cd.resolve(cd.load_dial(FIVE), cp.Journey()).as_dict()
        self.assertEqual(json.dumps(a, sort_keys=True), json.dumps(b, sort_keys=True))

    def test_a_malformed_dial_is_refused_by_member(self) -> None:
        v = {"answers": {"visible": False}}
        base = {"dial": "x", "devices": {"a": {"platform": "linux", "destination": "new_id", **v}}}
        cases = [
            ({**base, "extra": 1}, "unknown member"),
            ({"dial": "x", "devices": {"a": {"platform": "beos", "destination": "new_id", **v}}}, "platform"),
            ({"dial": "x", "devices": {"a": {"platform": "linux", "destination": "nowhere", **v}}}, "destination"),
            ({"dial": "x", "devices": {"a": {"platform": "linux", "destination": "add_device", **v}}}, "of:"),
            ({"dial": "x", "devices": {"a": {"platform": "linux", "destination": "add_device", "of": "b", **v},
                                       "b": {"platform": "ios", "destination": "add_device", "of": "a", **v}}}, "cycle"),
            ({**base, "assert": [{"file_replicates": {"from": "a", "to": ["z"]}}]}, "from:"),
            ({"dial": "x", "devices": {"a": {"platform": "linux", "destination": "new_id"}}}, "visible"),
            ({**base, "reach": "production-by-accident"}, "reach"),
        ]
        for doc, why in cases:
            with self.subTest(why=why), self.assertRaisesRegex(cd.DialError, why):
                cd.parse_dial(doc, ov=J.ov)

    def test_every_test_device_is_named_as_a_test_and_signed_out(self) -> None:
        plan = cd.resolve(cd.load_dial(FIVE), J)
        names = {s.device: s for s in plan.steps if s.text_key in ("label", "name")}
        for dev, st in names.items():
            self.assertRegex(plan.texts[dev][st.text_key], r"^qa-\{run\}-[a-z]+-" + dev + "$")
        self.assertEqual(sorted(s.device for s in plan.steps if s.kind == "signout"), plan.order)
        self.assertEqual(len([s for s in plan.steps if s.kind == "observe"]), 4)


class Reach(unittest.TestCase):
    def test_local_names_its_relay_on_every_node_and_canonical_starts_as_shipped(self) -> None:
        from ciris_harness import card_reach as rc
        devs = cd.load_dial(FIVE).devices
        local = rc.starts("local", devs)
        self.assertEqual(local[0].device, "relay")
        self.assertIn("none", local[0].args)
        for n in local[1:]:
            self.assertIn("--bootstrap", n.args)
            self.assertIn("CIRIS_DIRECT_LINK_FACILITATOR", n.env)
        self.assertTrue(all("--bootstrap" not in n.args for n in rc.starts("canonical", devs)))

    def test_a_local_node_without_its_bootstrap_is_refused(self) -> None:
        from ciris_harness import card_reach as rc
        with self.assertRaisesRegex(rc.ReachError, "dials the canonical"):
            rc.guard("local", [rc.NodeStart("a", ["--home", "/tmp/a"])])
        with self.assertRaisesRegex(rc.ReachError, "as shipped"):
            rc.guard("canonical", [rc.NodeStart("a", ["--bootstrap", "127.0.0.1:1"])])

    def test_how_long_each_device_took_is_recorded_not_judged(self) -> None:
        steps = [cp.Step(1, "CSD-007", "wait", "file on b", inst="file_row", device="b"),
                 cp.Step(2, "CSD-093", "observe", "path", device="b", other={"what": "direct_links"})]

        class Ex:
            def hello(self, t):
                return {}

            def execute(self, st, values, op="do"):
                return {"ok": True, "read": {"observe.b.direct_links": 1} if st.kind == "observe" else {}}

            def stop(self):
                pass
        rep = cc.Coordinator({"b": Ex()}).run(steps)
        self.assertTrue(rep.ok)
        self.assertIn("took.b.file_row", rep.observations)
        self.assertEqual(rep.observations["observe.b.direct_links"], 1)


# ─── a file added through the Files screen (CIRISClient#395) ────────────────

class FileThroughTheFilesScreen(unittest.TestCase):
    """`file_replicates`: the add's press opens the platform picker, so the runner arms it with `/inject-file`
    target `files` and presses; the fake's add refuses a press with nothing armed, as a native picker would hang."""

    def setUp(self) -> None:
        self.servers, self.apps = [], {}

    def tearDown(self) -> None:
        for s in self.servers:
            s.shutdown()
            s.server_close()

    @staticmethod
    def rows_once_added(holds: bool):
        """The node's drive answer: rows once a file was added here, or from the start on a device that holds one."""
        def oracle(app, g, s, edges):
            want = "true" if holds or app.added else "false"
            for e in edges:
                if e.member == "drive" and dict(e.carries).get("rows") == want and \
                        all(v == "false" for k, v in e.carries if k != "rows"):
                    return e
            return default_oracle(app, g, s, edges)
        return oracle

    def device(self, name: str, **kw) -> dr.DeviceDriver:
        kw.setdefault("oracle", self.rows_once_added(holds=name != "a"))
        app = FakeApp(J, "CSD-007", {"circle": "self"}, screens={"Files": ("CSD-007", {})}, picker=True, **kw)
        srv = serve(app)
        self.servers.append(srv)
        self.apps[name] = app
        drv = TestAutomationServer(base_url=f"http://127.0.0.1:{srv.server_address[1]}", timeout=5)
        return dr.DeviceDriver(drv, name=name, timeout=2.0, navigate=nav, run="run7")

    def run_assertion(self, steps: list[cp.Step]) -> dict[str, dr.DeviceDriver]:
        drivers = {d: self.device(d) for d in ("a", "b")}
        values: dict = {}
        for s in steps:
            s.wait_seconds = min(s.wait_seconds, 2.0)
            if s.kind == "read" and s.other.get("key"):
                # FilesViewModel reads the listing again after its write; the fake's node answers only when asked
                drivers[s.device].drv.click("btn_files_refresh")
            values.update(drivers[s.device].do(s, values))
        return drivers

    def test_the_add_is_the_only_press_that_takes_a_file(self) -> None:
        steps = cd.assertion(J, "file_replicates", "a", ["b"])
        armed = [s for s in steps if s.other.get("attach")]
        self.assertEqual([(s.device, s.inst, s.tags[0]) for s in armed], [("a", "add", "btn_files_add")])
        self.assertEqual(armed[0].other["attach"]["target"], "files")
        self.assertEqual(cd.file_acts(J.graph("CSD-007")), {"add", "add_household", "add_room"})

    def test_the_file_is_armed_then_the_add_pressed_and_the_row_is_waited_for_on_the_other(self) -> None:
        drivers = self.run_assertion(cd.assertion(J, "file_replicates", "a", ["b"]))
        a, b = self.apps["a"], self.apps["b"]
        self.assertEqual(a.added, ["qa-run7-a.txt"])
        self.assertEqual(len(a.injections), 1)
        inj = a.injections[0]
        self.assertEqual((inj["target"], inj["mediaType"], inj["sizeBytes"]), ("files", "text/plain", len(
            "CIRIS QA file_replicates: added on device a in run run7.\n")))
        self.assertEqual(b.injections, [], "the other device is only read")
        self.assertTrue(any(st.get("read", {}).get("attached.a.add") == "qa-run7-a.txt"
                            for st in drivers["a"].report.steps))

    def test_without_the_arm_the_press_goes_red_naming_the_picker(self) -> None:
        steps = cd.assertion(J, "file_replicates", "a", ["b"])
        for s in steps:
            s.other.pop("attach", None)
        with self.assertRaisesRegex(dr.DriveFailure, "platform picker"):
            self.run_assertion(steps)

    def test_an_app_that_refuses_the_file_goes_red_by_name(self) -> None:
        steps = cd.assertion(J, "file_replicates", "a", ["b"])
        drivers = {d: self.device(d, hide={"btn_files_add"}) for d in ("a",)}
        with self.assertRaisesRegex(dr.DriveFailure, "btn_files_add"):
            for s in steps:
                if s.device == "a":
                    drivers["a"].do(s)


# ─── covering and chaos ──────────────────────────────────────────────────────

class CoverAndChaos(unittest.TestCase):
    def test_cover_reaches_every_case_it_does_not_explain(self) -> None:
        c = cp.cover(J, "CSD-083", {"mode": "node"}, TEXTS)
        self.assertEqual(set(c.covered) | set(c.uncovered), set(c.cases))
        explained = ("observes", "no effect of the card sets", "not reachable in this context")
        self.assertTrue(all(any(x in why for x in explained) for why in c.uncovered.values()), c.uncovered)
        self.assertIn("claim=failed", c.covered)

    def test_a_seed_reproduces_its_walk(self) -> None:
        a = cp.chaos(cp.Journey(), "CSD-083", {"mode": "node"}, 11, TEXTS)
        b = cp.chaos(cp.Journey(), "CSD-083", {"mode": "node"}, 11, TEXTS)
        self.assertEqual(_short(a), _short(b))
        walks = {tuple(_short(cp.chaos(J, "CSD-083", {"mode": "node"}, s, TEXTS))) for s in range(8)}
        self.assertGreater(len(walks), 1)


class FivePlatformSignIn(unittest.TestCase):
    """run_flows.sign_in makes the session with first_run.establish, whatever CIRIS_FIRST_RUN says (nothing reads it
    now: the scripted wizard is gone)."""

    def _sign_in(self, env: str | None) -> list[str]:
        import os
        from unittest import mock
        from testing.gate import run_flows, session_fixture
        from ciris_harness import first_run
        drv = mock.Mock()
        drv.screen.side_effect = ["Setup", "Contacts", "Contacts"]
        calls: list[str] = []
        patched = {k: v for k, v in os.environ.items() if k != "CIRIS_FIRST_RUN"}
        if env:
            patched["CIRIS_FIRST_RUN"] = env
        with mock.patch.dict(os.environ, patched, clear=True), \
                mock.patch.object(first_run, "establish", lambda *a, **k: calls.append("card")), \
                mock.patch.object(session_fixture, "log_in", lambda *a, **k: "Contacts"):
            run_flows.sign_in(drv, "u", "p")
        return calls

    def test_unset_is_the_card_runner(self) -> None:
        self.assertEqual(self._sign_in(None), ["card"])

    def test_the_old_script_switch_is_ignored(self) -> None:
        self.assertEqual(self._sign_in("script"), ["card"])
        from testing.gate import session_fixture
        self.assertFalse(hasattr(session_fixture, "run_setup"), "the scripted wizard came back")


class FivePlatformCardRecord(unittest.TestCase):
    """CIRISClient#395: a card first run on a leg leaves its own record next to the flow reports, red or green, and a
    destination that cannot be planned (cards mid-rebuild) is a SessionUnavailable naming it, never a traceback."""

    def setUp(self) -> None:
        import tempfile
        self.tmp = Path(tempfile.mkdtemp())
        self.servers = []

    def tearDown(self) -> None:
        import shutil
        for s in self.servers:
            s.shutdown()
            s.server_close()
        shutil.rmtree(self.tmp, ignore_errors=True)

    def _env(self, **kw):
        import os
        from unittest import mock
        base = {k: v for k, v in os.environ.items() if not k.startswith(("CIRIS_FIRST_RUN", "CIRIS_CARD_", "CIRIS_CASE_"))}
        return mock.patch.dict(os.environ, {**base, **kw}, clear=True)

    def _record(self) -> dict:
        from ciris_harness import first_run
        rec = json.loads((self.tmp / first_run.OUT_JSON).read_text(encoding="utf-8"))
        self.assertTrue((self.tmp / first_run.OUT_TEXT).read_text(encoding="utf-8").startswith("first run: card"))
        return rec

    def test_a_card_run_that_reaches_the_destination_records_its_plan_steps_and_timings(self) -> None:
        from ciris_harness import first_run
        srv = serve(FakeApp(J, "CSD-083", {"mode": "node"}))
        self.servers.append(srv)
        drv = TestAutomationServer(base_url=f"http://127.0.0.1:{srv.server_address[1]}", timeout=5)
        with self._env(CIRIS_FIRST_RUN="card"):
            first_run.establish(drv, "qaadmin", "QaAdmin!2345", log=lambda *a: None, out_dir=self.tmp)
        rec = self._record()
        self.assertEqual((rec["ok"], rec["destination"], rec["stage"]), (True, "new_id", "done"))
        self.assertEqual(len(rec["plan_lines"]), len(GOLDEN_NEW_ID))
        self.assertEqual(len(rec["report"]["steps"]), len(GOLDEN_NEW_ID))
        self.assertTrue(all("seconds" in s for s in rec["report"]["steps"]))
        self.assertNotIn("QaAdmin!2345", (self.tmp / first_run.OUT_JSON).read_text(encoding="utf-8"))

    def test_a_red_drive_still_leaves_what_was_driven(self) -> None:
        from ciris_harness import first_run
        from testing.gate.session_fixture import SessionUnavailable
        srv = serve(FakeApp(J, "CSD-083", {"mode": "node"}, hide={"opt_setup_you_age.adult"}))
        self.servers.append(srv)
        drv = TestAutomationServer(base_url=f"http://127.0.0.1:{srv.server_address[1]}", timeout=5)
        with self._env(CIRIS_FIRST_RUN="card"), mock_drive_timeout(1.0):
            with self.assertRaisesRegex(SessionUnavailable, "first run \\(card\\) to new_id"):
                first_run.establish(drv, "qaadmin", "x", log=lambda *a: None, out_dir=self.tmp)
        rec = self._record()
        self.assertEqual((rec["ok"], rec["stage"]), (False, "drive"))
        self.assertIn("opt_setup_you_age.adult", rec["failure"])
        self.assertIsNotNone(rec["report"])

    def test_cards_that_cannot_be_planned_are_a_session_failure_by_name_through_sign_in(self) -> None:
        from unittest import mock
        from testing.gate import run_flows
        from testing.gate.session_fixture import SessionUnavailable
        drv = mock.Mock()
        drv.screen.return_value = "Setup"
        with self._env(CIRIS_FIRST_RUN="card"), \
                mock.patch.object(cp, "Journey", side_effect=KeyError("csd:view")):
            with self.assertRaisesRegex(SessionUnavailable, "the cards could not be planned to new_id \\(KeyError"):
                run_flows.sign_in(drv, "u", "p", artifacts=self.tmp)
        rec = self._record()
        self.assertEqual((rec["ok"], rec["stage"], rec["plan"]), (False, "plan", None))

    def test_a_runner_that_cannot_be_imported_is_a_session_failure(self) -> None:
        import sys
        from unittest import mock
        import ciris_harness as pkg
        from testing.gate import run_flows
        from testing.gate.session_fixture import SessionUnavailable
        drv = mock.Mock()
        drv.screen.return_value = "Setup"
        saved = pkg.__dict__.pop("first_run", None)
        try:
            with self._env(CIRIS_FIRST_RUN="card"), mock.patch.dict(sys.modules, {"ciris_harness.first_run": None}):
                with self.assertRaisesRegex(SessionUnavailable, "the card runner could not be loaded"):
                    run_flows.sign_in(drv, "u", "p")
        finally:
            if saved is not None:
                pkg.first_run = saved


def mock_drive_timeout(seconds: float):
    """establish drives with a 60 s patience per control; a planted missing control need not wait that long."""
    from unittest import mock
    from ciris_harness import first_run
    real = first_run.drive_trace
    return mock.patch.object(first_run, "drive_trace", lambda *a, **k: real(*a, **{**k, "timeout": seconds}))


if __name__ == "__main__":
    unittest.main()
