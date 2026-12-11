"""The case proxy and the case generator, with no app and no node: loopback only, ephemeral ports.

The planted defects are at the bottom (`PlantedDefects`): each one makes a wrong
thing true and asserts the harness goes RED, because a check whose red path has
never run is half a check.
"""

from __future__ import annotations

import http.client
import json
import socket
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from testing.gate import case_flows as cf
from ciris_harness.case_proxy import Answer, ArmError, Armed, CaseProxy, Control, path_regex

ROOT = Path(__file__).resolve().parents[1]


class _Node(BaseHTTPRequestHandler):
    """A stand-in upstream: answers every route with what it was asked, and echoes a WebSocket upgrade."""
    protocol_version = "HTTP/1.1"

    def log_message(self, *a) -> None:
        pass

    def _answer(self) -> None:
        if (self.headers.get("Upgrade") or "").lower() == "websocket":
            self.send_response(101, "Switching Protocols")
            self.send_header("Upgrade", "websocket")
            self.send_header("Connection", "Upgrade")
            self.end_headers()
            self.close_connection = True
            self.wfile.write(b"node-says:" + self.connection.recv(64))
            return
        n = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(n) if n else b""
        doc = json.dumps({"from": "node", "verb": self.command, "path": self.path, "got": body.decode(),
                          "auth": self.headers.get("Authorization")}).encode()
        self.send_response(201 if self.command == "POST" else 200)
        self.send_header("Content-Type", "application/json")
        if self.path.startswith("/v1/stream"):
            self.send_header("Transfer-Encoding", "chunked")
            self.end_headers()
            for part in (b"one", b"two"):
                self.wfile.write(b"%x\r\n%s\r\n" % (len(part), part))
            self.wfile.write(b"0\r\n\r\n")
            return
        self.send_header("Content-Length", str(len(doc)))
        self.end_headers()
        self.wfile.write(doc)

    do_GET = do_POST = do_DELETE = _answer


class ProxyCase(unittest.TestCase):
    def setUp(self) -> None:
        self.node = ThreadingHTTPServer(("127.0.0.1", 0), _Node)
        threading.Thread(target=self.node.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
        self.proxy = CaseProxy(f"http://127.0.0.1:{self.node.server_address[1]}").start()
        self.ctl = Control(self.proxy.control_url)

    def tearDown(self) -> None:
        self.proxy.stop()
        self.node.shutdown()
        self.node.server_close()

    def call(self, verb: str, path: str, body: bytes | None = None, headers: dict | None = None):
        port = self.proxy.proxy.server_address[1]
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
        try:
            conn.request(verb, path, body=body, headers=headers or {})
            r = conn.getresponse()
            return r.status, r.read()
        finally:
            conn.close()


class PassThrough(ProxyCase):
    def test_everything_reaches_the_node_when_nothing_is_armed(self) -> None:
        status, raw = self.call("POST", "/v1/notes?x=1", b'{"body":"hi"}', {"Authorization": "Bearer t", "Content-Type": "application/json"})
        doc = json.loads(raw)
        self.assertEqual((status, doc["from"], doc["path"], doc["got"], doc["auth"]), (201, "node", "/v1/notes?x=1", '{"body":"hi"}', "Bearer t"))

    def test_a_streamed_answer_is_passed_as_it_arrives(self) -> None:
        self.assertEqual(self.call("GET", "/v1/stream"), (200, b"onetwo"))

    def test_only_the_armed_route_is_answered_by_the_proxy(self) -> None:
        self.ctl.arm("CSD-008 list=empty", "GET", "/v1/notes", {"kind": "status", "status": 200, "body": {"notes": []}})
        self.assertEqual(self.call("GET", "/v1/notes?limit=5"), (200, b'{"notes": []}'))
        self.assertEqual(json.loads(self.call("GET", "/v1/contacts")[1])["from"], "node")
        self.assertEqual(json.loads(self.call("POST", "/v1/notes", b"{}")[1])["from"], "node")   # the verb is part of the case
        seen = self.ctl.seen()
        self.assertEqual((seen["armed"], seen["hits"]), ("CSD-008 list=empty", 1))
        self.assertEqual([(s["verb"], s["path"], s["did"]) for s in seen["seen"]],
                         [("GET", "/v1/notes", "own"), ("GET", "/v1/contacts", "pass"), ("POST", "/v1/notes", "pass")])

    def test_disarm_returns_the_node(self) -> None:
        self.ctl.arm("x", "GET", "/v1/notes", {"kind": "status", "status": 404})
        self.assertEqual(self.call("GET", "/v1/notes")[0], 404)
        self.assertEqual(self.ctl.disarm()["hits"], 1)
        self.assertEqual(self.call("GET", "/v1/notes")[0], 200)

    def test_seen_never_carries_a_query_or_a_header(self) -> None:
        self.call("GET", "/v1/notes?token=SECRET", headers={"Authorization": "Bearer SECRET"})
        self.assertNotIn("SECRET", json.dumps(self.ctl.seen()))


class Outcomes(ProxyCase):
    def test_failed_is_no_answer_at_all(self) -> None:
        self.ctl.arm("CSD-008 notes=failed", "GET", "/v1/notes", {"kind": "drop"})
        with self.assertRaises((ConnectionError, http.client.HTTPException)):
            self.call("GET", "/v1/notes")
        self.assertEqual(self.ctl.seen()["seen"][0]["did"], "drop")

    def test_a_dead_node_is_no_answer_too_never_a_status_the_proxy_made_up(self) -> None:
        self.node.shutdown()
        self.node.server_close()
        with self.assertRaises((ConnectionError, http.client.HTTPException)):
            self.call("GET", "/v1/notes")

    def test_refused_carries_its_reason_id(self) -> None:
        self.ctl.arm("CSD-005 add=refused", "POST", "/v1/contacts",
                     {"kind": "status", "status": 403, "body": {"reason_id": "contacts.case", "detail": "no"}})
        status, raw = self.call("POST", "/v1/contacts", b'{"code":"x"}')
        self.assertEqual((status, json.loads(raw)["reason_id"]), (403, "contacts.case"))

    def test_not_served_is_a_bare_404(self) -> None:
        self.ctl.arm("x", "GET", "/v1/notes", {"kind": "status", "status": 404})
        self.assertEqual(self.call("GET", "/v1/notes"), (404, b""))

    def test_a_path_parameter_is_one_segment(self) -> None:
        rx = path_regex("/v1/contacts/{key_id}")
        self.assertTrue(rx.fullmatch("/v1/contacts/abc"))
        self.assertFalse(rx.fullmatch("/v1/contacts"))
        self.assertFalse(rx.fullmatch("/v1/contacts/abc/grants"))

    def test_times_bounds_how_often_the_proxy_answers(self) -> None:
        self.ctl.arm("x", "GET", "/v1/notes", {"kind": "status", "status": 404}, times=1)
        self.assertEqual([self.call("GET", "/v1/notes")[0] for _ in range(2)], [404, 200])


class ControlRefusals(ProxyCase):
    def test_a_bad_arm_is_refused_with_the_member(self) -> None:
        for doc, word in (({"kind": "sometimes"}, "answer.kind"), ({"kind": "status"}, "status"), ({"kind": "drop", "status": 500}, "no status")):
            with self.assertRaises(ArmError) as e:
                self.ctl.arm("x", "GET", "/v1/notes", doc)
            self.assertIn(word, str(e.exception))
        with self.assertRaises(ArmError):
            Armed.of({"id": "x", "verb": "FETCH", "path": "/v1/notes", "answer": {"kind": "drop"}})
        with self.assertRaises(ArmError):
            Answer.of({"kind": "pass", "body": {}})

    def test_the_control_endpoint_is_loopback_only_and_not_on_the_proxy_port(self) -> None:
        other = CaseProxy(self.proxy.state.upstream, bind="0.0.0.0")
        try:
            self.assertEqual(other.control.server_address[0], "127.0.0.1")
        finally:
            other.proxy.server_close()
            other.control.server_close()
        self.assertEqual(json.loads(self.call("POST", "/arm", b"{}")[1])["from"], "node")   # /arm on the app's port is just a route


class WebSocket(ProxyCase):
    def test_an_upgrade_is_tunnelled_to_the_node_even_when_its_route_is_armed(self) -> None:
        self.ctl.arm("x", "GET", "/v1/call", {"kind": "drop"})
        s = socket.create_connection(("127.0.0.1", self.proxy.proxy.server_address[1]), timeout=5)
        try:
            s.sendall(b"GET /v1/call HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n")
            buf = b""
            while b"\r\n\r\n" not in buf:
                buf += s.recv(4096)
            self.assertIn(b"101", buf.split(b"\r\n")[0])
            s.sendall(b"ping")
            tail = buf.split(b"\r\n\r\n", 1)[1]
            while b"node-says:ping" not in tail:
                more = s.recv(4096)
                if not more:
                    break
                tail += more
            self.assertEqual(tail, b"node-says:ping")
        finally:
            s.close()
        self.assertEqual(self.ctl.seen()["seen"][0]["did"], "tunnel")


# ─── the generator ───────────────────────────────────────────────────────────

HOPS = {"Contacts": ["circle_agent", "tab_people"], "Notes": ["circle_agent", "tab_chats"], "Files": ["circle_agent", "tab_files"]}


class Guards(unittest.TestCase):
    def test_three_values(self) -> None:
        g = cf.csd5.parse_guard("a = ok and (b = x or not c = y)")
        self.assertIs(cf.ev(g, {"a": "failed"}), False)            # decided by one side
        self.assertIsNone(cf.ev(g, {"a": "ok"}))                    # the rest is not known
        self.assertIs(cf.ev(g, {"a": "ok", "b": "x"}), True)
        self.assertIs(cf.ev(g, {"a": "ok", "b": "z", "c": "y"}), False)


class Derivation(unittest.TestCase):
    """CSD-005 as it is in the tree. If the card changes, these say what the generator now reads from it."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.card, rows = cf.survey("CSD-005", HOPS)
        cls.rows = {c.id: r for c, r in rows}
        cls.ocard, orows = cf.survey("CSD-005", HOPS, cf.overlay_of("CSD-005"))
        cls.orows = {c.id: r for c, r in orows}

    def test_a_failed_read_is_no_answer_and_the_error_state(self) -> None:
        p = self.rows["CSD-005 contacts=failed"]
        self.assertIsInstance(p, cf.Plan)
        self.assertEqual((p.verb, p.path, p.answer), ("GET", "/v1/contacts", {"kind": "drop"}))
        self.assertEqual([c.value for c in p.expect if c.value], ["error"])
        self.assertTrue(any("btn_contacts_list_retry" in c.tags() for c in p.expect))   # a failed read offers its retry
        self.assertIn("empty", [c.value for c in p.forbid])         # the classic breach: failed drawn as empty
        self.assertIn("populated", [c.value for c in p.forbid])
        self.assertTrue(any("contacts_row_" in c.tags() for c in p.forbid))   # the last answer left under an error (L3)
        self.assertEqual(p.trigger["act"], "refresh")
        self.assertRegex(p.expect[0].where, r"^CSD-005-people\.md:\d+$")

    def test_what_the_card_does_not_say_is_named_not_guessed(self) -> None:
        for cid, reason, word in (("CSD-005 list=empty", cf.R_ANSWER, "reads.contacts.answers"),
                                  # the card keys the refusal (`keyed_on`); what it still owes is the status
                                  ("CSD-005 add=refused", cf.R_ANSWER, "writes.add.refused.status"),
                                  # the card draws the add per answer now (`answers: [user, node]`): one case each, both owed the same example
                                  ("CSD-005 add=done:user", cf.R_EXAMPLE, "local.add_key.example"),
                                  ("CSD-005 add=done:node", cf.R_EXAMPLE, "local.add_key.example"),
                                  ("CSD-005 remove=failed", cf.R_GIVEN, "{key_id}"),
                                  ("CSD-005 invites=failed", cf.R_VIEW, "drawn nowhere")):
            r = self.rows[cid]
            self.assertIsInstance(r, cf.Underivable, cid)
            self.assertEqual(r.reason, reason, cid)
            self.assertIn(word, r.missing, cid)

    def test_a_refusal_is_answered_with_the_member_the_card_keys_it_on(self) -> None:
        p = self.orows["CSD-005 add=refused"]
        self.assertEqual(p.answer["status"], 403)
        self.assertEqual(p.answer["body"]["reason_id"], "csd.case.refused")
        self.assertEqual(p.reason["words"], cf.REFUSAL_WORDS)
        self.assertEqual(p.keeps, {"add_key": True})                 # no effect blanks it: the code stays in the field

    def test_a_failed_write_reads_again(self) -> None:
        p = self.rows["CSD-005 add=failed"]
        self.assertEqual(p.asks, [("contacts", "GET", "/v1/contacts")])

    def test_an_answer_decides_every_guard(self) -> None:
        p = self.orows["CSD-005 list=empty"]
        self.assertEqual([c.value for c in p.expect if c.value], ["empty"])
        self.assertEqual(p.one_of, [])
        self.assertEqual(p.answer, {"kind": "status", "status": 200, "body": {"contacts": [], "total": 0}})

    def test_the_proposed_members_never_reach_the_cards_model(self) -> None:
        self.assertNotIn("answers", self.ocard.model.reads["contacts"])
        self.assertEqual(self.ocard.model.problems, self.card.model.problems)

    def test_a_card_that_is_not_csd5_is_one_debt_not_zero_cases(self) -> None:
        _, rows = cf.survey("CSD-006", HOPS)                # the receipt card: csd:states, no csd:inputs
        self.assertEqual([(r.reason) for _, r in rows], [cf.R_CSD5])

    def test_a_screen_nav_cannot_reach_is_underivable(self) -> None:
        _, rows = cf.survey("CSD-005", {"Notes": ["circle_agent", "tab_chats"]})
        self.assertTrue(all(isinstance(r, cf.Underivable) and r.reason == cf.R_NAV for _, r in rows))


# ─── a fake app, so the judge runs with no display ───────────────────────────

class _El:
    def __init__(self, tag, text=""):
        self.test_tag, self.text, self.input_value = tag, text, None


class FakeApp:
    """A Notes screen as a function of what the proxy answered, with one switch per planted defect."""

    def __init__(self, proxy_url: str, failed_as_empty: bool = False, swallow_reason: bool = False):
        self.url, self.failed_as_empty, self.swallow_reason = proxy_url, failed_as_empty, swallow_reason
        self.state, self.text, self.retry = "notes_empty", "", False

    def click(self, tag: str) -> None:
        if tag != "btn_notes_refresh":
            return
        u = http.client.HTTPConnection(self.url.split("//")[1], timeout=5)
        try:
            u.request("GET", "/v1/notes")
            r = u.getresponse()
            raw = r.read()
            self.retry = False
            if r.status == 200:
                self.state, self.text = ("notes_list" if json.loads(raw).get("notes") else "notes_empty"), ""
            elif not raw:
                # A status with no reason id (a bare 404 included) is a read that failed: the error and its retry.
                self.state, self.text, self.retry = "notes_error", "", True
            else:
                self.state, self.text = "notes_error", ("" if self.swallow_reason else json.loads(raw).get("detail", ""))
        except (ConnectionError, http.client.HTTPException):
            self.state, self.text = ("notes_empty" if self.failed_as_empty else "notes_error"), "Connection reset"
            self.retry = not self.failed_as_empty
        finally:
            u.close()

    def screen(self) -> str:
        return "Notes"

    def tree(self):
        retry = [_El("btn_notes_list_retry")] if self.retry else []
        return [_El(self.state, self.text), *retry, _El("btn_notes_refresh"), _El("input_note"), _El("btn_note_save")]


class _Live(cf.Live):
    def __init__(self, app, control):
        self.drv, self.control, self.timeout, self.settle = app, control, 1.0, 0.0

    def go(self, screen, chain):
        return None


class Frozen(unittest.TestCase):
    """The case file: deterministic, complete, and cut from a named version of the card."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.cases = cf.freeze(["CSD-005", "CSD-008"], HOPS, "node")
        cls.by_id = {c["case_id"]: c for c in cls.cases}

    def test_it_is_the_same_bytes_twice(self) -> None:
        again = cf.freeze(["CSD-005", "CSD-008"], HOPS, "node")
        self.assertEqual([cf.dumps(c) for c in self.cases], [cf.dumps(c) for c in again])

    def test_no_case_is_dropped(self) -> None:
        doc = json.loads(cf.CASES_FILE.read_text(encoding="utf-8"))
        listed = {c["id"] for c in doc["cases"] if c["card"] == "CSD-005"}
        self.assertTrue(listed)
        self.assertLessEqual(listed, set(self.by_id))
        und = [c for c in self.cases if not c["derivable"]]
        self.assertTrue(und)
        self.assertTrue(all(c["underivable"]["reason"] and c["underivable"]["missing"] for c in und))

    def test_a_case_names_the_cut_it_was_derived_from(self) -> None:
        c = self.by_id["CSD-005 contacts=failed"]
        self.assertEqual(c["card"], {"file": "FSD/CSD/CSD-005-people.md", "sha256": cf._sha(cf.card_path("CSD-005"))})
        self.assertIsNone(c["overlay"])                    # the card alone derives it
        self.assertEqual((c["actor"], c["channel"], c["unit_id"]), ("person", "ui", "CSD-005"))
        o = self.by_id["CSD-005 list=empty"]
        self.assertEqual(o["overlay"]["file"], "testing/gate/case_overlays/CSD-005.yaml")
        self.assertIn("reads.contacts.answers", o["overlay"]["supplies"])   # what the card owes stays on the case

    def test_the_acts_are_by_tag_and_the_expectation_is_per_act(self) -> None:
        c = self.by_id["CSD-005 add=failed"]
        ids = [p["id"] for p in c["check"]["probes"]]
        self.assertEqual(ids[-1], "act")
        self.assertIn("fill-add_key", ids)
        self.assertEqual(c["armed"], {"verb": "POST", "path": "/v1/contacts", "answer": {"kind": "drop"}, "before": "act"})
        kinds = {f["kind"] for f in c["check"]["probes"][-1]["facts"]}
        self.assertLessEqual({"drawn", "request", "field", "screen"}, kinds)
        self.assertEqual(c["same_run_as"], "CSD-005 add_result=failed")

    def test_a_file_changed_after_it_was_frozen_is_refused(self) -> None:
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "cases.jsonl"
            digest = cf.write_frozen(self.cases, f)
            self.assertEqual(cf.read_frozen(f)[1], digest)
            f.write_text(f.read_text(encoding="utf-8").replace('"expect":"absent"', '"expect":"present"', 1), encoding="utf-8")
            with self.assertRaises(SystemExit) as e:
                cf.read_frozen(f)
            self.assertIn("changed after it was frozen", str(e.exception))


class Judge(ProxyCase):
    """The three roles with no display: frozen case (CSD-008, with its overlay's answers) -> driver (records) -> scorer (judges)."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.frozen = {c["case_id"]: c for c in cf.freeze(["CSD-008"], HOPS, "node")}

    def observe(self, case_id: str, app=None, **defect) -> dict:
        case = self.frozen[case_id]
        self.assertTrue(case["derivable"], case.get("underivable"))
        return cf.drive_case(case, _Live(app or FakeApp(self.proxy.url, **defect), self.ctl))

    def run_case(self, case_id: str, **defect):
        return cf.score_case(self.frozen[case_id], self.observe(case_id, **defect))

    def test_an_app_that_keeps_the_card_passes(self) -> None:
        for cid in ("CSD-008 notes=failed", "CSD-008 list=empty", "CSD-008 list=refused"):
            res = self.run_case(cid)
            self.assertEqual(res.verdict, "pass", res.lines)
            self.assertIsNone(self.ctl.health()["armed"])     # every case disarms, pass or fail

    def test_the_driver_records_and_does_not_judge(self) -> None:
        good, bad = self.observe("CSD-008 notes=failed"), self.observe("CSD-008 notes=failed", failed_as_empty=True)
        for o in (good, bad):
            self.assertEqual(set(o), {"case_id", "events", "armed_hits", "requests", "blocked"})   # no verdict, no expectation
            self.assertEqual([e["probe"] for e in o["events"]], ["reach", "act"])
            self.assertEqual(o["requests"][0], {"verb": "GET", "path": "/v1/notes", "did": "drop", "status": None})
        self.assertIn("notes_error", good["events"][-1]["tree"])
        self.assertIn("notes_empty", bad["events"][-1]["tree"])

    def test_observations_against_another_case_file_are_refused(self) -> None:
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            f, obs = Path(d) / "cases.jsonl", Path(d) / "obs.jsonl"
            cases = list(self.frozen.values())
            digest = cf.write_frozen(cases, f)
            cf.drive(cases, digest, _Live(FakeApp(self.proxy.url), self.ctl), obs, {"platform": "fake"}, only=["notes=failed"], log=lambda *_: None)
            man, seen = cf.read_observations(obs, digest)
            self.assertEqual((man["cases_sha256"], list(seen)), (digest, ["CSD-008 notes=failed"]))
            self.assertEqual({r.case_id: r.verdict for r in cf.score(cases, seen)}["CSD-008 notes=failed"], "pass")
            # the expectation is weakened AFTER the run and re-frozen: the same observations are not scored against it
            cases[0] = {**cases[0], "notes": ["edited"]}
            other = cf.write_frozen(cases, f)
            self.assertNotEqual(other, digest)
            with self.assertRaises(cf.FrozenMismatch) as e:
                cf.read_observations(obs, other)
            self.assertIn("frozen before the run", str(e.exception))

    def test_a_case_with_no_observation_is_not_run_never_pass(self) -> None:
        res = {r.case_id: r for r in cf.score(list(self.frozen.values()), {})}
        self.assertEqual(res["CSD-008 notes=failed"].verdict, "not_run")
        self.assertEqual(res["CSD-008 list=populated"].verdict, "underivable")


class PlantedDefects(Judge):
    def test_failed_drawn_as_empty_goes_red_and_names_the_card_line(self) -> None:
        res = self.run_case("CSD-008 notes=failed", failed_as_empty=True)
        self.assertEqual(res.verdict, "FAIL")
        text = "\n".join(res.lines)
        self.assertIn("CSD-008 notes=failed: card says list in state `error` is drawn [notes_error]", text)
        self.assertIn("screen drew ['notes_empty']", text)
        self.assertIn("card says list in state `empty` is NOT drawn", text)
        self.assertRegex(text, r"\(CSD-008[\w.-]*:\d+\)")

    def test_a_refusal_drawn_without_its_reason_goes_red(self) -> None:
        # the tag is right and the words are gone: only the reason check can see it
        res = self.run_case("CSD-008 list=refused", swallow_reason=True)
        self.assertEqual(res.verdict, "FAIL")
        self.assertIn("a refusal drawn without its reason", "\n".join(res.lines))

    def test_a_proxy_that_answers_200_for_a_refused_case_goes_red(self) -> None:
        real = self.ctl.arm
        self.ctl.arm = lambda cid, verb, path, answer, times=None: real(cid, verb, path, {"kind": "status", "status": 200, "body": {"notes": []}}, times)
        res = self.run_case("CSD-008 list=refused")
        self.assertEqual(res.verdict, "FAIL")
        self.assertIn("card says list in state `refused` is drawn [notes_error]", "\n".join(res.lines))

    def test_a_trigger_that_asks_nothing_is_blocked_not_passed(self) -> None:
        app = FakeApp(self.proxy.url)
        app.click = lambda tag: None        # the refresh button does nothing
        res = cf.score_case(self.frozen["CSD-008 notes=failed"], self.observe("CSD-008 notes=failed", app=app))
        self.assertEqual(res.verdict, "blocked")
        self.assertIn("did not make the app request GET /v1/notes", res.lines[0])

    def test_an_app_that_leaves_the_screen_goes_red(self) -> None:
        app = FakeApp(self.proxy.url)
        obs = self.observe("CSD-008 notes=failed", app=app)
        obs["events"][-1]["screen"] = "ManageNodes"      # what the live app once did on a read that failed
        res = cf.score_case(self.frozen["CSD-008 notes=failed"], obs)
        self.assertEqual(res.verdict, "FAIL")
        self.assertIn("the app left to 'ManageNodes'", res.lines[0])


if __name__ == "__main__":
    unittest.main()
