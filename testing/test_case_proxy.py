"""The case proxy and the case generator, with no app and no node: loopback only, ephemeral ports.

The planted defects are at the bottom (`PlantedDefects`): each one makes a wrong
thing true and asserts the harness goes RED, because a check whose red path has
never run is half a check.
"""

from __future__ import annotations

import http.client
import json
import re
import socket
import tempfile
import threading
import time
import unittest
from unittest import mock
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from testing.driver import DriverError
from testing.gate import case_flows as cf, nav_map
from testing.gate.flow_helper import SyncFlowHelper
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


def card_screen(cid: str) -> str:
    return cf.load_card(cid).screen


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

    def test_an_opening_act_is_the_screen_opening_not_a_button(self) -> None:
        # CSD-133: `{id: entry, effect: [{ask: owned}, ...]}`. No control is drawn for it, so a press waits for a tag that never comes.
        _, rows = cf.survey("CSD-133", {"MyDevices": ["destination_me", "nav_row_devices"], "Settings": ["destination_me", "nav_row_settings"]})
        plans = {c.id: r for c, r in rows if isinstance(r, cf.Plan)}
        opened = [i for i, p in plans.items() if p.trigger == {"open": True}]
        self.assertTrue(opened, sorted(plans))
        self.assertFalse([i for i, p in plans.items() if p.trigger.get("act") == "entry"])

    def test_a_read_that_waits_for_another_answer_opens_with_the_screen(self) -> None:
        # CSD-100: `load` asks for the households once the edition is known. It is the app's, not a person's: no tag, it only asks.
        card = cf.load_card("CSD-100")
        load = next(i for i in card.model.instances if i["id"] == "load")
        self.assertTrue(cf._on_opening(card.model, load, "families"))
        # the same card's Refresh is a control: it has the tag it had before
        fresh = next(i for i in card.model.instances if i["id"] == "refresh")
        self.assertFalse(cf._on_opening(card.model, fresh, "families"))

    def test_an_act_no_control_is_drawn_for_is_neither_pressed_nor_looked_for(self) -> None:
        """By its name (`entry`, `poll`), or because the comment above it says it is not a press."""
        for cid, act, itself in (("CSD-109", "requests_poll", True), ("CSD-094", "device_poll", True), ("CSD-067", "refresh_one", True),
                                 ("CSD-071", "load_more", False), ("CSD-087", "retry_probe", False), ("CSD-005", "refresh", False)):
            card = cf.load_card(cid)
            self.assertIs(cf._by_itself(card, next(i for i in card.model.instances if i["id"] == act)), itself, f"{cid} {act}")
        rows = {c.id: r for c, r in cf.survey("CSD-109", HOPS)[1]}
        self.assertNotIn("Action requests_poll", [c.what for c in rows["CSD-109 requests=failed"].expect])
        rows = {c.id: r for c, r in cf.survey("CSD-094", {"IdentityManagement": ["destination_me"]})[1]}
        self.assertEqual(rows["CSD-094 requests=failed"].trigger, {"open": True})

    def test_a_card_drawn_over_a_row_needs_the_row(self) -> None:
        r = {c.id: r for c, r in cf.survey("CSD-006", HOPS)[1]}["CSD-006 row=ok"]
        self.assertEqual(r.reason, cf.R_GIVEN)

    def test_a_home_that_holds_the_thing_makes_the_case_runnable(self) -> None:
        """People's Cancel is drawn on a request nobody has answered: on an empty home there is none, on a filled one there is."""
        over = cf.OVERLAYS / "CSD-005.yaml"
        case = "CSD-005 cancel_request=failed"
        empty = {c.id: r for c, r in cf.survey("CSD-005", HOPS, over)[1]}[case]
        self.assertEqual(empty.reason, cf.R_GIVEN)
        self.assertIn("`request_waiting`", empty.missing)
        plan = {c.id: r for c, r in cf.survey("CSD-005", HOPS, over, {"have": {"request_waiting", "contact"}})[1]}[case]
        self.assertEqual((plan.verb, plan.given), ("DELETE", {"request_waiting", "contact"}))
        self.assertIn("btn_contacts_request_cancel", " ".join(plan.trigger["press"]))

    def test_a_step_the_card_does_not_have_is_pressed_too(self) -> None:
        """The card has one press; an overlay that says the app still asks first (a gap) names that one too, and the case presses both."""
        def remove(over: Path) -> cf.Plan:
            return {c.id: r for c, r in cf.survey("CSD-005", HOPS, over, {"have": {"contact"}})[1]}["CSD-005 remove=failed"]
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "CSD-005.yaml"
            f.write_text((cf.OVERLAYS / "CSD-005.yaml").read_text(encoding="utf-8")
                         .replace("      remove:\n", "      remove:\n        then_press: [btn_asks_first]\n"), encoding="utf-8")
            plan = remove(f)
        self.assertIn("btn_receipt_act_remove_", " ".join(plan.trigger["open"]))
        self.assertEqual(plan.trigger["press"], ["btn_asks_first"])
        self.assertIn("btn_receipt_", " ".join(p for o in plan.trigger["openers"] for p in o))
        self.assertIn("btn_receipt_act_remove_", " ".join(remove(cf.OVERLAYS / "CSD-005.yaml").trigger["press"]))       # a contact goes in one press

    def test_the_nodes_own_answer_runs_where_the_home_has_it(self) -> None:
        """`real:` runs on a home that holds the thing, `absent:` on one that does not; what both homes can't say is written out."""
        import tempfile
        carries = "refused: false, keys_missing: false, held: false, flagged: false"
        over = f"""merge: {{inputs: {{reads: {{contacts: {{answers: {{
            populated: {{real: contact, carries: {{rows: true, {carries}}}}},
            empty: {{absent: contact, carries: {{rows: false, {carries}}}}}}}}}}}}}}}"""
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "CSD-005.yaml"
            f.write_text(over, encoding="utf-8")
            for have, runs, owes in (({"contact"}, "populated", "empty"), (set(), "empty", "populated")):
                rows = {c.id: r for c, r in cf.survey("CSD-005", HOPS, f, {"have": have})[1]}
                plan, debt = rows[f"CSD-005 list={runs}"], rows[f"CSD-005 list={owes}"]
                self.assertEqual((plan.answer, plan.given), ({"kind": "pass"}, have), runs)
                self.assertEqual(debt.reason, cf.R_GIVEN, owes)
            f.write_text(over.replace("real: contact", "real: unicorn"), encoding="utf-8")
            with self.assertRaises(SystemExit):
                cf.survey("CSD-005", HOPS, f, {"have": {"contact"}})

    def test_a_walk_over_a_row_needs_the_row(self) -> None:
        hops = {"GroupDetail": ["destination_people", "row_contacts_group.<group>"]}
        rows = {"empty": cf.survey("CSD-110", {"CommunityChats": hops["GroupDetail"]})[1],
                "filled": cf.survey("CSD-110", {"CommunityChats": hops["GroupDetail"]}, about={"have": {"group"}})[1]}
        self.assertTrue(any(isinstance(r, cf.Underivable) and "holds no `group`" in r.missing for _, r in rows["empty"]))
        self.assertFalse([r for _, r in rows["filled"] if isinstance(r, cf.Underivable) and "holds no `group`" in r.missing])
        self.assertIn({"group"}, [r.given for _, r in rows["filled"] if isinstance(r, cf.Plan)])

    def test_the_things_and_the_deeper_pages_are_real(self) -> None:
        """Every thing is one `filled_home.py` makes, every name an overlay ties to one is the card's own, and every deeper page
        starts at a page with a walk and presses tags the app has."""
        import ast
        import yaml
        made = next(ast.literal_eval(n.value) for n in ast.parse((ROOT / "testing/realnode/filled_home.py").read_text(encoding="utf-8")).body
                    if isinstance(n, ast.Assign) and n.targets[0].id == "HOLDS")
        self.assertEqual(sorted(n for n, t in cf.things().items() if not t.get("only_with") and not t.get("todo")), sorted(made))
        self.assertEqual(cf.round_setup("filled")[1], frozenset(made))
        for over in sorted(cf.OVERLAYS.glob("CSD-*.yaml")):
            given = (yaml.safe_load(over.read_text(encoding="utf-8")) or {}).get("given") or {}
            card = cf.load_card(over.stem, over)
            own = {i.get("per") for i in card.model.instances} | {str(x.get("via")).split(" ", 1)[-1] for x in [*card.model.reads.values(), *card.model.writes.values()]} if card.model else set()
            for name in given:
                self.assertTrue(name in own or any(name in str(v) for v in own), f"{over.name}: `{name}` is no `per:` and no route of the card")
        hops, src = nav_map.hops_for(has_agent=True), "\n".join(p.read_text(encoding="utf-8") for p in (ROOT / "client/shared/src/commonMain/kotlin").rglob("*.kt"))
        more = yaml.safe_load((cf.OVERLAYS / "reach.yaml").read_text(encoding="utf-8"))
        full = cf.deeper(hops)
        for screen, how in more.items():
            self.assertIn(screen, full, f"{screen}: `from: {how.get('from')}` has no walk")
            self.assertNotIn(screen, hops, f"{screen} has a walk of its own now: take it out of reach.yaml")
            self.assertRegex(src, rf"\b(?:object|class) {screen}\b", screen)
            self.assertTrue(how.get("press") or how.get("start"), f"{screen}: nothing opens it")
            for tag in [*(how.get("press") or []), *(how.get("back") or [])]:
                head = tag.split("<")[0]
                row = head.startswith("mi_new_") and "mi_new_$" in src and f'"{head.removeprefix("mi_new_")}"' in src      # a row of [+ New]: `mi_new_${action.id}`
                self.assertTrue(row or head in src or re.search(rf"tile_federation_\$|destination_\$", src) and head.startswith(("tile_federation_", "destination_")), f"{screen}: {tag}")

    def test_a_state_may_have_had_several_old_tags(self) -> None:
        # CSD-031: `was: {<state>: [a, b]}`. The first card with a list crashed the generator, and with it every card of the run.
        found = 0
        for cid in ("CSD-011", "CSD-020", "CSD-031"):
            card = cf.load_card(cid)
            for sb in cf.state_blocks(card.model):
                for st, old in (sb.get("was") or {}).items():
                    if isinstance(old, list):
                        found += 1
                        tags = cf._state_check(card, sb, st).tags()
                        for o in old:
                            self.assertIn(o.split("$")[0], tags, (cid, sb["id"], st))
        self.assertTrue(found)

    def test_a_screen_is_put_back_by_what_only_undoes(self) -> None:
        # CSD-110's Close goes back to the list and asks nothing; Refresh and New chat are not ways back.
        card = cf.load_card("CSD-110")
        closers = [tag for p in cf._to_rest(card.model) for tag in p]
        self.assertTrue(any("new_chat_close" in c for c in closers), closers)
        self.assertFalse([c for c in closers if c.endswith("_refresh") or c.endswith("new_chat")])
        # CSD-027's Close lets go of the open memory and sets nothing: left open, it hid the lists from every case after it
        self.assertTrue(any("close_details" in c for p in cf._to_rest(cf.load_card("CSD-027").model) for c in p))

    def test_a_press_comes_after_the_screen_opened(self) -> None:
        # My keys has the key its first answer named (`list`, an act the app takes by itself) when Refresh is pressed. The press lets it
        # go and asks who owns the device first: with no answer there is no key, and the line that says so is looked for.
        m = cf.load_card("CSD-037").model
        self.assertEqual((cf._base_env(m)["keyed"], cf._opened_env(m)["keyed"]), ("false", "true"))
        _, rows = cf.survey("CSD-037", {**HOPS, "IdentityManagement": ["destination_me"]})
        failed = next(r for c, r in rows if c.id == "CSD-037 owned=failed")
        self.assertEqual((failed.rest["keyed"], [c.what for c in failed.expect]), ("true", ["FieldRow load_error"]))

    def test_what_the_press_itself_changes_is_expected_too(self) -> None:
        # `new_chat` opens the picker and asks the contacts: when they don't come, the picker's own Try again is there.
        _, rows = cf.survey("CSD-110", {**HOPS, "CommunityChats": ["destination_chats"]})
        plan = next(r for c, r in rows if c.id == "CSD-110 contacts=failed")
        self.assertIn("Action people_retry", [c.what for c in plan.expect])
        self.assertEqual(plan.rest["picking"], "false")

    def test_a_tag_only_a_shared_primitive_builds_is_the_overlays(self) -> None:
        card = cf.load_card("CSD-005", cf.overlay_of("CSD-005"))
        receipt = next(i for i in card.model.instances if i["id"] == "receipt" and i["primitive"] == "Action")
        self.assertTrue(any(re.fullmatch(p, "btn_receipt_urn:x") for p in cf._patterns(card.model, receipt)))
        with tempfile.TemporaryDirectory() as d:
            wrong = Path(d) / "CSD-005.yaml"
            wrong.write_text("tags:\n  no_such_act: [btn_x]\n", encoding="utf-8")
            with self.assertRaises(SystemExit):
                cf.load_card("CSD-005", wrong)

    def test_a_route_of_the_assistant_is_run_where_the_assistant_is(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            ov = Path(d) / "CSD-043.yaml"
            ov.write_text("merge:\n  inputs:\n    reads:\n      roster: {only_with: agent}\n", encoding="utf-8")
            hops = {**HOPS, "Users": ["destination_more", "nav_more_people", "nav_epistemic_users"]}
            for mode, there in (("node", False), ("agent", True)):
                _, rows = cf.survey("CSD-043", hops, ov, {"mode": mode})
                got = {c.id: r for c, r in rows if c.id in ("CSD-043 roster=failed", "CSD-043 list=loading")}
                self.assertEqual(len(got), 2)
                for cid, r in got.items():
                    self.assertEqual(isinstance(r, cf.Plan), there, (mode, cid, r))
            ov.write_text("merge:\n  inputs:\n    reads:\n      roster: {only_with: node}\n", encoding="utf-8")
            with self.assertRaises(SystemExit):
                cf.load_card("CSD-043", ov)
            ov.write_text("merge:\n  inputs:\n    reads:\n      roster: {on: agent}\n", encoding="utf-8")       # a key YAML reads as true
            with self.assertRaises(SystemExit):
                cf.load_card("CSD-043", ov)

    def test_a_card_that_is_not_csd5_is_one_debt_not_zero_cases(self) -> None:
        # Not a card of the tree: the last one named here (CSD-006) became a CSD/5 card, and this was red with nobody running it.
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "CSD-050-layer-hub.md"
            f.write_text("# CSD-050\n\n```yaml csd:states\n- populated\n```\n", encoding="utf-8")
            with mock.patch.object(cf, "card_path", lambda _cid: f):
                _, rows = cf.survey("CSD-050", HOPS)
        self.assertEqual([(r.reason) for _, r in rows], [cf.R_CSD5])

    def test_a_screen_nav_cannot_reach_is_underivable(self) -> None:
        _, rows = cf.survey("CSD-005", {"Notes": ["circle_agent", "tab_chats"]})
        self.assertTrue(all(isinstance(r, cf.Underivable) and r.reason == cf.R_NAV for _, r in rows))


def with_overlay(cid: str, text: str, hops: dict | None = None, **about) -> dict:
    """Every case of a card under an overlay written here: {case id: Plan | Underivable}."""
    with tempfile.TemporaryDirectory() as d:
        f = Path(d) / f"{cid}.yaml"
        f.write_text(text, encoding="utf-8")
        return {c.id: r for c, r in cf.survey(cid, hops or {**HOPS, card_screen(cid): ["destination_more"], "Elsewhere": ["destination_me"]}, f, about)[1]}


def frozen_with(cid: str, text: str, case: str, **about) -> dict:
    """One case as it is frozen under an overlay written here."""
    with tempfile.TemporaryDirectory() as d:
        f = Path(d) / f"{cid}.yaml"
        f.write_text(text, encoding="utf-8")
        hops = {**HOPS, card_screen(cid): ["destination_more"], "Elsewhere": ["destination_me"]}
        card, rows = cf.survey(cid, hops, f, about)
        c, r = next((c, r) for c, r in rows if c.id == case)
        return cf.freeze_case(card, c, r, hops, None, about.get("mode", "node"))


def steps(doc: dict) -> list[str]:
    return [p["id"] for p in doc["check"]["probes"]]


class WhatAnOverlayMaySay(unittest.TestCase):
    """Each member an overlay may add, on a card of the tree that needs it."""

    def test_the_way_to_a_control_is_walked(self) -> None:
        """CSD-035's look-up by code: open the list, open the form, type a code, press Connect. The card shows every step."""
        doc = frozen_with("CSD-035", "{}", "CSD-035 pin=failed", mode="node", window="wide")
        self.assertEqual(steps(doc), ["open-view_list", "open-add_by_code", "fill-code", "act"])
        self.assertEqual(doc["check"]["probes"][2]["act"]["text"], cf.PLACEHOLDER)     # nobody answers: filler words will do
        self.assertEqual(doc["armed"]["answer"], {"kind": "drop"})

    def test_a_read_over_typed_words_needs_words_the_node_knows(self) -> None:
        rows = with_overlay("CSD-087", "{}", mode="node")
        self.assertIsInstance(rows["CSD-087 lookup=failed"], cf.Plan)
        self.assertEqual((rows["CSD-087 lookup=ok"].reason, "local.hash.example" in rows["CSD-087 lookup=ok"].missing), (cf.R_EXAMPLE, True))
        rows = with_overlay("CSD-087", "merge: {inputs: {local: {hash: {example: abc123}}}}", mode="node")
        self.assertEqual(rows["CSD-087 lookup=ok"].words, {"hash": "abc123"})

    def test_a_control_nothing_leads_to_is_a_debt_and_no_run(self) -> None:
        """CSD-037's name editor opens from a device's row. Without that row the run would wait for a Save that never comes."""
        r = with_overlay("CSD-037", "{}", mode="node")["CSD-037 label=failed"]
        self.assertEqual((r.reason, "row of a `occurrence`" in r.missing), (cf.R_GIVEN, True))
        plan = with_overlay("CSD-037", "given: {occurrence: device}", mode="node", have={"device"})["CSD-037 label=failed"]
        self.assertEqual(plan.keeps, {"label_draft": True})          # the editor stays open: the name stays in it

    def test_a_text_goes_with_the_part_it_lives_in(self) -> None:
        """CSD-092 closes the rename when the answer comes, whatever it is: the name is not looked for in a field that is gone."""
        plan = with_overlay("CSD-092", "{}", mode="node", window="wide")["CSD-092 rename=failed"]
        self.assertEqual(plan.keeps, {"draft": False})

    def test_an_answer_of_a_kind_takes_that_kinds_branch(self) -> None:
        rows = with_overlay("CSD-005", "merge: {inputs: {local: {add_key: {example: {user: CIRIS-A, node: CIRIS-B}}}}}")
        for kind, words, shown in (("user", "CIRIS-A", "added"), ("node", "CIRIS-B", "device_code")):
            plan = rows[f"CSD-005 add=done:{kind}"]
            self.assertEqual((plan.fills[0][2], plan.answer), (words, {"kind": "pass"}))
            self.assertEqual({v for c in [rows[f"CSD-005 result={shown}"]] for v in [c.fills[0][2]]}, {words})      # the line it sets is the same run
        only = with_overlay("CSD-005", "merge: {inputs: {local: {add_key: {example: {user: CIRIS-A}}}}}")
        self.assertEqual(only["CSD-005 add=done:node"].reason, cf.R_EXAMPLE)
        self.assertEqual(with_overlay("CSD-005", "merge: {inputs: {local: {add_key: {example: CIRIS-A}}}}")["CSD-005 add=done:user"].reason, cf.R_ANSWER)

    def test_a_yes_may_be_said_by_the_proxy(self) -> None:
        """A write no run lets through is `done` all the same when the overlay says what the server answers; the node never sees it."""
        never = "merge: {inputs: {writes: {renew: {never: it opens a sign-in page%s}}}}"
        self.assertEqual(with_overlay("CSD-056", never % "", mode="node")["CSD-056 renew=done"].reason, cf.R_NEVER)
        doc = frozen_with("CSD-056", never % ", done: {status: 200, body: {ok: true}}", "CSD-056 renew=done", mode="node")
        self.assertEqual(doc["armed"]["answer"], {"kind": "status", "status": 200, "body": {"ok": True}})
        self.assertEqual(doc["never"], [[doc["armed"]["verb"], doc["armed"]["path"]]])
        self.assertNotIn("node_answered", [f["kind"] for f in doc["check"]["probes"][-1]["facts"]])

    def test_a_read_or_a_write_may_need_a_thing(self) -> None:
        over = "merge: {inputs: {reads: {contacts: {needs: request_in}}, writes: {add: {needs: request_sent}}}}"
        rows = with_overlay("CSD-005", over)
        for case, thing in (("contacts=failed", "request_in"), ("list=loading", "request_in"), ("add=failed", "request_sent")):
            self.assertEqual((rows[f"CSD-005 {case}"].reason, f"holds a `{thing}`" in rows[f"CSD-005 {case}"].missing), (cf.R_GIVEN, True), case)
        self.assertEqual(with_overlay("CSD-005", over, have={"request_in"})["CSD-005 contacts=failed"].given, {"request_in"})
        with self.assertRaises(SystemExit):
            with_overlay("CSD-005", "merge: {inputs: {reads: {contacts: {needs: unicorn}}}}")

    def test_an_outcome_this_page_says_in_another_cards_block(self) -> None:
        over = "merge: {inputs: {reads: {contacts: {not_here: {CSD-110 says it: [failed, loading]}}}}}"
        rows = with_overlay("CSD-005", over)
        for case in ("contacts=failed", "list=loading"):
            self.assertEqual((rows[f"CSD-005 {case}"].reason, "CSD-110 says it" in rows[f"CSD-005 {case}"].missing), (cf.R_BUILD, True), case)
        self.assertIsInstance(rows["CSD-005 contacts=ok"], cf.Plan)          # the outcomes it does not name still run
        with self.assertRaises(SystemExit):
            with_overlay("CSD-005", over.replace("loading", "asleep"))

    def test_no_answer_may_mean_none_to_a_whole_group_of_requests(self) -> None:
        over = "merge: {inputs: {reads: {contacts: {also: [GET /v1/contacts/requests], failed: all}}}}"
        doc = frozen_with("CSD-005", over, "CSD-005 contacts=failed")
        self.assertEqual(doc["armed"]["beside"], [["GET", "/v1/contacts/requests"]])
        self.assertNotIn("beside", frozen_with("CSD-005", over.replace(", failed: all", ""), "CSD-005 contacts=failed")["armed"])
        with self.assertRaises(SystemExit):
            with_overlay("CSD-005", over.replace("failed: all", "failed: some"))

    def test_an_answer_may_go_to_a_folded_request(self) -> None:
        over = """merge: {inputs: {reads: {contacts: {also: [GET /v1/contacts/requests], answers: {empty:
            {route: GET /v1/contacts/requests, status: 200, body: {}, carries: {refused: false, keys_missing: false, held: false, flagged: false, rows: false}}}}}}}"""
        plan = with_overlay("CSD-005", over)["CSD-005 list=empty"]
        self.assertEqual((plan.verb, plan.path), ("GET", "/v1/contacts/requests"))
        with self.assertRaises(SystemExit):
            with_overlay("CSD-005", over.replace("route: GET /v1/contacts/requests", "route: GET /v1/other"))

    def test_an_act_that_drops_a_read_asks_it_when_the_overlay_says_so(self) -> None:
        """My keys' Refresh drops the roster, and the page asks for it again: the app sends both."""
        self.assertEqual(with_overlay("CSD-037", "merge: {inputs: {reads: {roster: {asked: [refresh]}}}}", mode="node")["CSD-037 roster=failed"].trigger["act"], "refresh")

    def test_what_brings_the_home_into_the_right_state_is_pressed_first(self) -> None:
        """Closing the window for a new device needs an open one: its opener is pressed for real, and only when Close is not there."""
        over = "merge: {inputs: {writes: {close_window: {first: [device_open]}}}}"
        doc = frozen_with("CSD-094", over, "CSD-094 close_window=failed", mode="node")
        reveal = next(p["act"] for p in doc["check"]["probes"] if p["id"] == "reveal")
        self.assertIn("btn_approve_device_open", [t for o in reveal["by_clicking"] for t in o])
        self.assertEqual(doc["armed"]["before"], "act")
        with self.assertRaises(SystemExit):
            with_overlay("CSD-094", over.replace("device_open", "no_such_act"), mode="node")

    def test_a_field_the_way_in_has_filled_is_not_typed_into(self) -> None:
        over = "merge: {inputs: {local: {group_key: {filled_by: group}}}}"
        plan = next(r for r in with_overlay("CSD-065", over, mode="node", have={"group"}).values() if isinstance(r, cf.Plan) and r.rest.get("group_key"))
        self.assertEqual(plan.rest["group_key"], "filled")
        self.assertNotIn("group_key", [n for n, _, _ in plan.fills])

    def test_a_part_another_cards_control_opens(self) -> None:
        """CSD-092 is the code sheet on People. What it asks as it opens is armed before the press that opens it."""
        over = "opened_by: {press: [btn_contact_code_open], close: [btn_contact_code_close]}"
        opening = frozen_with("CSD-092", over, "CSD-092 name=failed", mode="node", window="wide")
        self.assertEqual((steps(opening), opening["check"]["probes"][-1]["act"]["tags"]), (["act"], ["btn_contact_code_open"]))
        self.assertEqual(opening["setup"]["to_rest"][0], ["btn_contact_code_close"])
        press = frozen_with("CSD-092", over, "CSD-092 rename=failed", mode="node", window="wide")
        self.assertEqual(steps(press)[:2], ["part-1", "open-own_rename"])
        r = with_overlay("CSD-107", 'opened_by: {press: ["btn_receipt_<file>"], close: []}\ngiven: {file: file}', mode="node")
        self.assertTrue(all(x.reason == cf.R_GIVEN for x in r.values()))      # opened from a file's row: this home has none

    def test_a_context_of_the_cards_own_may_be_said(self) -> None:
        card = cf.load_card("CSD-007")
        self.assertNotIn("circle", cf._base_env(card.model))
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "CSD-007.yaml"
            f.write_text("about: {circle: community}", encoding="utf-8")
            self.assertEqual(cf._base_env(cf.load_card("CSD-007", f, about={"mode": "node"}).model)["circle"], "community")

    def test_a_request_is_the_one_that_is_sent(self) -> None:
        """Reading the state, Pause and Resume share `/v1/system/runtime/{action}`: armed on that, a read of the state would count as the press."""
        doc = frozen_with("CSD-024", "merge: {inputs: {writes: {pause: {route: POST /v1/system/runtime/pause}}}}\ngiven: {'/v1/system/runtime/{action}': device}",
                          "CSD-024 pause=failed", mode="agent", have={"device"})
        self.assertEqual(doc["armed"]["path"], "/v1/system/runtime/pause")
        with self.assertRaises(SystemExit):
            with_overlay("CSD-024", "merge: {inputs: {writes: {pause: {route: POST /v1/other}}}}", mode="agent")

    def test_a_refusal_keeps_the_shape_the_server_gives_it(self) -> None:
        case = cf.Case("X a=refused", "X", "a", "write", "refused", "state")
        doc, reason = cf._wire({"status": 403, "keyed_on": "detail.reason_id", "reasons": ["a.b"], "body": {"detail": {"message": "No."}}}, case)
        self.assertEqual((doc["body"]["detail"], reason["id"]), ({"reason_id": "a.b", "message": "No."}, "a.b"))
        doc, reason = cf._wire({"status": 400, "keyed_on": "none", "body": {"detail": "Not now."}}, case)
        self.assertEqual((doc["body"], reason), ({"detail": "Not now."}, None))
        self.assertEqual(cf._wire({"status": 400, "keyed_on": "none", "words": "Not now."}, case)[1]["words"], "Not now.")

    def test_one_run_shows_a_value_several_branches_set(self) -> None:
        plan = with_overlay("CSD-054", "{}", mode="node")["CSD-054 write_result=failed"]
        self.assertIsInstance(plan, cf.Plan)
        self.assertEqual((plan.case.id, plan.answer), ("CSD-054 write_result=failed", {"kind": "drop"}))
        self.assertIn("branches; run as", " ".join(plan.notes))

    def test_two_parts_with_one_old_tag_are_told_apart_or_left(self) -> None:
        """Recent memories and found ones were drawn as `memory_row_*`: a run that may draw one says nothing about the other."""
        rows = with_overlay("CSD-027", "{}", mode="node")
        gone = next(c for c in rows["CSD-027 recent=loading"].forbid if c.what == "ItemRow recent_memory")
        self.assertNotIn("memory_row_.+", gone.patterns)
        self.assertTrue(any("shares its tag" in u for u in rows["CSD-027 recent=loading"].indistinct))
        doc = frozen_with("CSD-015", "{}", "CSD-015 scan=failed", mode="agent")           # `card_$id` also fits the editor's own cards
        card = next(f for f in doc["check"]["probes"][-1]["facts"] if f.get("what") == "CardShell review_card")
        self.assertIsNone(cf._fact_drawn(card, {"card_metadata": ""}))
        self.assertEqual(cf._fact_drawn(card, {"card_x1": ""}), "card_x1")


def written(cid: str, text: str, **about) -> dict:
    """Every case of a card as it is frozen under an overlay written here, on the walks this build really has."""
    with tempfile.TemporaryDirectory() as d:
        (Path(d) / f"{cid}.yaml").write_text(text, encoding="utf-8")
        (Path(d) / "reach.yaml").write_text((cf.OVERLAYS / "reach.yaml").read_text(encoding="utf-8"), encoding="utf-8")
        return {c["case_id"]: c for c in cf.freeze([cid], nav_map.hops_for(has_agent=False), "node", Path(d), have=frozenset({"device"}), **about)}


def act_of(case: dict) -> dict:
    return next(p for p in case["check"]["probes"] if p["id"] == "act")


def fact(case: dict, kind: str, what: str = "") -> dict:
    return next(f for f in act_of(case)["facts"] if f["kind"] == kind and what in f.get("what", ""))


class BeforeSignIn(unittest.TestCase):
    """The pages a person sees signed out (Login, Server connection): their cases run after all others, each from a sign-in and a
    sign-out of its own."""

    @classmethod
    def setUpClass(cls) -> None:
        cls.login, cls.server = (written(c, (cf.OVERLAYS / f"{c}.yaml").read_text(encoding="utf-8")) for c in ("CSD-081", "CSD-084"))

    def test_the_walk_signs_out_and_the_page_is_composed_anew_through_the_other_one(self) -> None:
        self.assertEqual(set(cf.signed_out()), {"Login", "ServerConnection"})
        login, server = self.login["CSD-081 hint=ok"]["setup"], self.server["CSD-084 health=ok"]["setup"]
        self.assertEqual((login["signed_out"], login["reach"][-1]), (True, "btn_sign_out_confirm"))
        self.assertEqual((login["leave_first"], login["come_back"]), ({"screen": "ServerConnection", "reach": ["btn_server_status"]}, ["btn_server_back"]))
        self.assertEqual((server["reach"], server["leave_first"], server["come_back"]),
                         ([*login["reach"], "btn_server_status"], {"screen": "Login", "reach": ["btn_server_back"]}, ["btn_server_status"]))

    def test_no_other_case_leaves_its_page_by_signing_out(self) -> None:
        every = cf.deeper({"Notes": ["destination_chats"]})
        hops = {screen: every[screen] for screen in ("Notes", *cf.signed_out())}
        self.assertIsNone(cf._elsewhere("Notes", hops))
        self.assertEqual(cf._elsewhere("Files", {**hops, "Files": ["destination_files"]}), "Notes")

    def test_a_read_the_app_makes_as_it_starts(self) -> None:
        # the owner's key is asked for once, by the app's start: the case arms the answer and starts the app again
        case = self.login["CSD-081 federation=failed"]
        self.assertEqual(act_of(case)["act"]["do"], "restart")
        self.assertEqual(case["armed"]["before"], "act")

    def test_an_opening_act_is_the_opening_for_all_it_asks(self) -> None:
        # Server connection: {id: open, present: "health = idle and not stopped", effect: [{ask: setting}, {ask: health}]}
        self.assertEqual({act_of(self.server[f"CSD-084 {r}=ok"])["act"]["do"] for r in ("health", "setting")}, {"reopen"})

    def test_what_is_said_only_by_what_is_missing_is_run_where_the_overlay_says_so(self) -> None:
        text = (cf.OVERLAYS / "CSD-081.yaml").read_text(encoding="utf-8")
        self.assertEqual(fact(self.login["CSD-081 hint=failed"], "stands")["expect"], "present")
        self.assertEqual(written("CSD-081", text.replace("hint: {quiet: true}", "hint: {}"))["CSD-081 hint=failed"]["underivable"]["reason"], cf.R_VIEW)

    def test_what_the_node_of_a_run_says_by_itself(self) -> None:
        # `own:` is for the node's own answer: with it Google is offered, and the line that says it is not must not be drawn
        self.assertIn(["btn_login_with_provider__reason", "txt_google_unavailable"], [f["tags"] for f in act_of(self.login["CSD-081 providers=ok"])["facts"] if f["kind"] == "drawn"])
        self.assertIn("txt_server_url", [t for f in act_of(self.server["CSD-084 setting=ok"])["facts"] for t in f.get("tags", [])])

    def test_the_runs_own_words_are_typed_only_where_the_node_answers(self) -> None:
        typed = {k: [p["act"]["text"] for p in self.login[k]["check"]["probes"] if p["act"]["do"] == "input"] for k in ("CSD-081 login=done", "CSD-081 login=failed")}
        self.assertEqual(typed, {"CSD-081 login=done": ["<user>", "<password>"], "CSD-081 login=failed": [cf.PLACEHOLDER] * 2})

    def test_a_secret_field_is_not_judged(self) -> None:
        case = self.login["CSD-081 login=failed"]
        self.assertEqual([f["local"] for f in act_of(case)["facts"] if f["kind"] == "field"], ["username"])
        self.assertTrue(any("`password`" in u for u in case["unverified"]))

    def test_a_write_whose_answer_comes_over_another_request(self) -> None:
        # the provider's sign-in runs in the browser; its outcome is asked for every two seconds, and no answer is one after 90 of them
        case = self.login["CSD-081 provider=failed"]
        self.assertEqual((case["armed"]["verb"], case["armed"]["path"], case["armed"]["answer"]), ("GET", "/v1/auth/oauth/handoff", {"kind": "drop"}))
        self.assertEqual(act_of(case)["act"]["takes"]["while"], ["txt_login_waiting"])
        self.assertNotIn("takes", act_of(self.login["CSD-081 provider=refused"])["act"])

    def test_a_route_no_run_lets_through(self) -> None:
        self.assertTrue(all(["GET", "/v1/auth/oauth/google/login"] in c["never"] for c in self.login.values()))
        self.assertEqual({c["underivable"]["reason"] for k, c in self.login.items() if k.startswith("CSD-081 reset=")}, {cf.R_NEVER})

    def test_the_devices_own_doing_is_run_and_nothing_is_answered_for(self) -> None:
        done = self.server["CSD-084 connect=done"]
        self.assertEqual((done["armed"]["answer"], done["order"], done["check"]["probes"][0]["act"]["text"]), ({"kind": "none"}, "last", "<here>"))
        # only its `done`: nothing can make this device refuse, and one that the overlay says nothing about stays a debt
        self.assertEqual({k: self.server[f"CSD-084 {k}"]["underivable"]["reason"] for k in ("connect=failed", "forget=done", "stop=done")},
                         {"connect=failed": cf.R_VIA, "forget=done": cf.R_VIA, "stop=done": cf.R_NEVER})

    def test_an_old_tag_whose_text_is_the_state(self) -> None:
        f = fact(self.server["CSD-084 health=failed"], "drawn", "in state `error`")
        self.assertEqual((f["tags"], f["said"]), (["state_server_status__error"], {"tag": "txt_server_status", "any_of": ["ERROR"]}))

    def test_words_and_routes_the_card_does_not_have_are_refused(self) -> None:
        for cid, text in (("CSD-084", "words: {no_such_block: {idle: X}}\n"), ("CSD-084", "words: {status: {no_such_state: X}}\n"),
                          ("CSD-081", 'merge:\n  inputs:\n    writes:\n      provider: {comes_by: "GET /v1/no/such/route"}\n')):
            with self.assertRaises(SystemExit, msg=text):
                written(cid, text)


class WhatIsLeftOfAPage(unittest.TestCase):
    """Three ways an outcome is said without a state of its own: the page is left, the rest of it stands, a text names the state."""

    @staticmethod
    def seen(case: dict, before: dict, after: dict, screen: str, hits: int = 1, requests: tuple = ()) -> dict:
        return {"case_id": case["case_id"], "blocked": None, "armed_hits": hits, "requests": list(requests), "whole_page": True,
                "events": [{"probe": "reach", "did": "", "screen": case["setup"]["screen"], "tree": before}, {"probe": "act", "did": "", "screen": screen, "tree": after}]}

    def judged(self, case: dict, *seen, **more) -> cf.Result:
        return cf.score_case(case, self.seen(case, *seen, **more))

    @classmethod
    def setUpClass(cls) -> None:
        BeforeSignIn.setUpClass()
        cls.login, cls.server = BeforeSignIn.login, BeforeSignIn.server

    def test_a_page_an_outcome_leaves(self) -> None:
        case = self.login["CSD-081 provider=done:session"]
        self.assertEqual(fact(case, "left")["screen"], "Login")
        rest = {"btn_google_signin": "", "btn_local_login": ""}
        self.assertEqual(self.judged(case, rest, {"destination_me": ""}, "CommunityChats").verdict, "pass")
        still = self.judged(case, rest, rest, "Login")
        self.assertEqual(still.verdict, "FAIL")
        self.assertIn("the app is still on it", still.lines[0])

    def test_nothing_of_a_page_is_looked_for_once_it_is_left(self) -> None:
        # the yes to a new chat opens that chat: what the list of chats would show then is not there to be read
        build, have = cf.round_setup("filled")
        case = {c["case_id"]: c for c in cf.freeze(["CSD-110"], nav_map.hops_for(has_agent=False), build, have=have)}["CSD-110 start=done"]
        self.assertEqual({f["kind"] for f in act_of(case)["facts"]}, {"left", "node_answered"})
        begun = ({"verb": "POST", "path": "/v1/chat", "did": "pass", "status": 200},)
        self.assertEqual([self.judged(case, {}, {}, s, requests=begun).verdict for s in ("CommunityChat", "CommunityChats")], ["pass", "FAIL"])

    def test_no_answer_that_shows_only_in_what_is_missing(self) -> None:
        # the owner's name did not come: no line of it, and the page is otherwise the page it was
        case = self.login["CSD-081 hint=failed"]
        rest = {"btn_google_signin": "", "btn_local_login": "", "btn_server_status": "", "txt_login_owner": "A"}
        self.assertEqual(self.judged(case, rest, {t: v for t, v in rest.items() if t != "txt_login_owner"}, "Login").verdict, "pass")
        self.assertEqual(self.judged(case, rest, rest, "Login").verdict, "FAIL")                        # the name still stands
        gone = self.judged(case, rest, {}, "Login")                                                     # an empty page is no right one
        self.assertEqual((gone.verdict, "screen lost" in gone.lines[0]), ("FAIL", True))
        self.assertEqual(self.judged(case, {}, {}, "Login").verdict, "blocked")                         # and where nothing was, nothing is proven

    def test_a_state_said_by_the_text_of_one_tag(self) -> None:
        case = self.server["CSD-084 health=failed"]
        page = {"txt_server_error": "x", "btn_server_error_close": ""}
        self.assertEqual(self.judged(case, {}, {**page, "txt_server_status": "ERROR"}, "ServerConnection").verdict, "pass")
        wrong = self.judged(case, {}, {**page, "txt_server_status": "DISCONNECTED"}, "ServerConnection")
        self.assertEqual(wrong.verdict, "FAIL")
        self.assertIn("DISCONNECTED", wrong.lines[0])         # what it said instead is in the line

    def test_a_wait_that_was_drawn_before_anything_was_held_is_no_reading(self) -> None:
        # a node under load answers `degraded`, which the app draws as "Connecting": the word for a read that has no answer yet
        case = self.server["CSD-084 status=loading"]
        said = lambda word: {"txt_server_status": word}  # noqa: E731
        held = {"requests": [{"verb": "GET", "path": "/v1/system/health", "did": "pass", "status": 200}]}
        self.assertEqual(self.judged(case, said("CONNECTED_LOCAL"), said("CONNECTING"), "ServerConnection", **held).verdict, "pass")
        self.assertEqual(self.judged(case, said("CONNECTED_LOCAL"), said("CONNECTED_LOCAL"), "ServerConnection", **held).verdict, "FAIL")
        was = self.judged(case, said("CONNECTING"), said("CONNECTING"), "ServerConnection", **held)
        self.assertEqual((was.verdict, "before any answer was held back" in was.lines[0]), ("blocked", True))

    def test_a_field_whose_text_the_app_shows_to_no_reader(self) -> None:
        # "as typed" can't be judged there, and "blank" would be right for nothing
        case = self.login["CSD-081 login=failed"]
        asked = [{"verb": v, "path": p, "did": d, "status": None} for v, p, d in (("POST", "/v1/auth/login", "drop"), ("GET", "/v1/auth/owner-hint", "pass"))]
        for shown, end, verdict in (("", "", "pass"), (cf.PLACEHOLDER, cf.PLACEHOLDER, "pass"), (cf.PLACEHOLDER, "", "FAIL")):
            obs = self.seen(case, {}, {"txt_login_no_answer": "", "input_username": end}, "Login", requests=asked)
            obs["events"].insert(1, {"probe": "fill-username", "did": "", "screen": "Login", "tree": {"input_username": shown}})
            res = cf.score_case(case, obs)
            self.assertEqual((res.verdict, "shows this field's text to no reader" in res.lines[0]), (verdict, not shown), res.lines)

    def test_the_devices_own_doing_needs_no_request_of_the_case(self) -> None:
        case = self.server["CSD-084 setting=ok"]
        page = {"txt_server_url": "x", "chip_server_place": "Local", "btn_restart_server": ""}
        self.assertEqual(self.judged(case, {}, page, "ServerConnection", hits=0).verdict, "pass")
        self.assertEqual(self.judged(self.server["CSD-084 health=ok"], {}, page, "ServerConnection", hits=0).verdict, "blocked")


class _Starting:
    """An app that asks one thing as it starts and stands on its first page until it has an answer it can use."""

    def __init__(self, proxy_url: str, ctl, draws: dict, goes_to: str = ""):
        self.url, self.ctl, self.draws, self.goes_to, self.did, self.at = proxy_url, ctl, draws, goes_to, [], "Notes"

    def close(self) -> None:
        self.did.append(("closed", self.ctl.seen()["armed"]))

    def start(self) -> None:
        self.did.append(("started", self.ctl.seen()["armed"]))
        self.at, u = "Startup", http.client.HTTPConnection(self.url.split("//")[1], timeout=15)
        try:
            u.request("GET", "/v1/setup/status")
            u.getresponse().read()
        except (ConnectionError, http.client.HTTPException):
            pass
        self.at = self.goes_to or self.at

    def screen(self) -> str:
        return self.at

    def tree(self) -> list:
        return [_El(t, w) for t, w in self.draws.items()] if self.at == "Startup" else [_El("destination_me")]


class WhileTheAppStarts(ProxyCase):
    """The page a start passes through (Startup): nobody presses anything there. The app is closed, the answers are armed, and it is
    started; the card's own acts say what it asks one after the other, and where it goes."""

    @classmethod
    def setUpClass(cls) -> None:
        super().setUpClass()
        cls.text = (cf.OVERLAYS / "CSD-080.yaml").read_text(encoding="utf-8")
        cls.cases = written("CSD-080", cls.text)

    def test_nothing_is_walked_to(self) -> None:
        case = self.cases["CSD-080 setup=failed"]
        self.assertEqual((case["setup"]["starts"], case["setup"]["reach"], case["setup"]["leave_first"], act_of(case)["act"]["do"]), (True, [], None, "restart"))
        self.assertEqual(case["armed"]["beside"], [["GET", "/v1/setup/owned-nodes"]])              # `failed: all`

    def test_the_other_questions_of_a_start(self) -> None:
        # a device with no owner waits on this page for the kind of node it is: only there can that answer be seen
        beside = {b[1]: b[2]["body"] for b in self.cases["CSD-080 gate=failed"]["armed"]["beside"]}
        self.assertEqual((beside["/v1/setup/owned-nodes"]["owner"], beside["/v1/setup/status"]["data"]["is_first_run"]), (None, True))
        lone = written("CSD-080", self.text.replace("with: {setup: first_run}", "with: {}"))["CSD-080 gate=failed"]["underivable"]
        self.assertEqual((lone["reason"], "`to_session` leaves Startup" in lone["missing"]), (cf.R_VIEW, True))
        self.assertRaises(SystemExit, written, "CSD-080", self.text.replace("with: {setup: first_run}", "with: {setup: nonsense}"))

    def test_a_plain_answer_beside_the_cases_own(self) -> None:
        # a request the card has no read for, by its route: what else a node with an AI assistant says of itself
        beside = {b[1]: b[2]["body"] for b in self.cases["CSD-080 brain=loading"]["armed"]["beside"]}
        self.assertEqual(beside["/v1/federation/conformance"]["features"], ["node:forwards-agent-routes"])

    def test_a_tag_that_stands_for_something_else_too(self) -> None:
        # the counts that stay after a start carry the tag of its progress: while it goes on, that one is drawn says nothing
        still = self.cases["CSD-080 runtime=loading_known"]
        self.assertEqual(sum("which may be drawn" in u for u in still["unverified"]), 3)
        said = lambda c: {f["what"] for f in act_of(c)["facts"] if f["kind"] == "drawn" and f["expect"] == "absent"}  # noqa: E731
        self.assertNotIn("Metric prep", said(still))
        self.assertLessEqual({"Metric prep", "Metric verify", "Metric services"}, said(self.cases["CSD-080 runtime=ok"]))
        self.assertRaises(SystemExit, written, "CSD-080", self.text.replace("shares_tag: {prep: {runtime: [loading_known, ", "shares_tag: {prep: {runtime: [nonsense, "))

    def test_a_case_of_minutes_runs_by_its_name_only(self) -> None:
        self.assertEqual({c["case_id"] for c in self.cases.values() if cf.slow(c)}, {"CSD-080 runtime=failed"})

    def test_how_a_start_is_kept_waiting(self) -> None:
        armed = {k: self.cases[f"CSD-080 {k}"]["armed"] for k in ("node=loading", "brain=loading", "setup=loading", "runtime.kind=started")}
        self.assertEqual(armed["node=loading"]["answer"], {"kind": "drop"})                        # asked again and again
        self.assertEqual(armed["brain=loading"]["answer"]["body"]["data"]["agent"], {"folded": True, "reachable": False})
        self.assertEqual(armed["setup=loading"]["answer"], {"kind": "pass", "delay": cf.START_HOLD})
        self.assertEqual((armed["runtime.kind=started"]["answer"], armed["runtime.kind=started"]["times"]), ({"kind": "drop"}, 4))
        self.assertEqual({c["observe"] for c in self.cases.values() if c["derivable"]}, {"settled"})

    def test_no_start_is_left_with_no_answer_at_all(self) -> None:
        # the app takes a node that answers neither for gone, and starts one of its own beside the round's
        for cid, c in self.cases.items():
            if c["derivable"]:
                silent = {b[1] for b in [[*c["armed"].values()][:3], *c["armed"].get("beside", [])] if len(b) == 2 or b[2]["kind"] == "drop" or b[2].get("delay")}
                self.assertFalse({"/v1/identity", "/v1/system/health"} <= silent, cid)

    def test_where_the_app_goes_by_itself(self) -> None:
        first, owned = self.cases["CSD-080 setup.kind=first_run"], self.cases["CSD-080 setup.kind=owned"]
        self.assertEqual((fact(first, "left")["to"], fact(owned, "left")["to"]), (["Setup"], ["CommunityChats", "Login"]))
        judged = lambda screen: cf.score_case(first, WhatIsLeftOfAPage.seen(first, {}, {}, screen))  # noqa: E731
        self.assertEqual([judged(s).verdict for s in ("Setup", "CommunityChats", "Startup")], ["pass", "FAIL", "FAIL"])
        self.assertIn("the app went to CommunityChats", judged("CommunityChats").lines[0])

    def test_an_answer_no_run_can_have(self) -> None:
        self.assertEqual({self.cases[f"CSD-080 {k}"]["underivable"]["reason"] for k in ("runtime=refused", "runtime.kind=refused:disk_space")}, {cf.R_NEVER})

    def run_case(self, cid: str, app: _Starting) -> cf.Result:
        with mock.patch.object(cf, "START_MOST", 1.0):
            obs = cf.drive_case(self.cases[cid], _Live(app, self.ctl, close=app.close, start=app.start))
        return cf.score_case(self.cases[cid], obs)

    def test_closed_then_armed_then_started(self) -> None:
        cid = "CSD-080 setup=failed"
        good = {"state_startup_setup": "error", "txt_startup_error_reason": "no answer", "btn_startup_retry": ""}
        app = _Starting(self.proxy.url, self.ctl, good)
        self.assertEqual(self.run_case(cid, app).verdict, "pass")
        self.assertEqual(app.did, [("closed", None), ("started", cid)])
        waits = self.run_case(cid, _Starting(self.proxy.url, self.ctl, {"txt_startup_status": "Checking"}))
        self.assertEqual(waits.verdict, "FAIL")
        gone = self.run_case(cid, _Starting(self.proxy.url, self.ctl, good, goes_to="Setup"))      # a failed read taken for a new device
        self.assertEqual((gone.verdict, "the app left to 'Setup'" in gone.lines[0]), ("FAIL", True))
        self.assertEqual(self.run_case("CSD-080 setup=ok", _Starting(self.proxy.url, self.ctl, good, goes_to="Login")).verdict, "pass")
        self.assertIn("cannot start the app", cf.drive_case(self.cases[cid], _Live(app, self.ctl))["blocked"])


class BehindAnAnswer(ProxyCase):
    """The pages that are there only when the node says what the node of a run does not say (Add a CIRIS ID, the accord's two older pages),
    and the writes that come one after the other from one press."""

    @classmethod
    def setUpClass(cls) -> None:
        super().setUpClass()
        cls.text = {c: (cf.OVERLAYS / f"{c}.yaml").read_text(encoding="utf-8") for c in ("CSD-086", "CSD-090", "CSD-069")}
        cls.cases = {k: v for c, text in cls.text.items() for k, v in written(c, text).items()}

    def without(self, cid: str, change) -> dict:
        """The cases of this card under its overlay, its writes changed."""
        import yaml
        doc = yaml.safe_load(self.text[cid])
        change(doc["merge"]["inputs"]["writes"])
        return written(cid, yaml.safe_dump(doc))

    def test_the_app_is_started_with_what_a_page_needs(self) -> None:
        standing, did, said = {}, [], {"GET /v1/notes": {"status": 200, "body": {"notes": ["x"]}}}
        cf.hold_passes(self.proxy, standing=standing)
        app = _Starting(self.proxy.url, self.ctl, {})
        live = _Live(app, self.ctl, close=lambda: did.append(("closed", dict(standing))), start=lambda: did.append(("started", dict(standing))), standing=standing)
        self.assertEqual((live.stand(said), did), (None, [("closed", {}), ("started", said)]))
        self.assertEqual(self.call("GET", "/v1/notes"), (200, b'{"notes": ["x"]}'))
        self.assertEqual(json.loads(self.call("GET", "/v1/contacts")[1])["from"], "node")               # the rest of the node is the real one
        self.ctl.arm("x", "GET", "/v1/notes", {"kind": "pass"})                                         # an `ok` case: the node's word is what stands
        self.assertEqual(self.call("GET", "/v1/notes"), (200, b'{"notes": ["x"]}'))
        self.ctl.arm("x", "GET", "/v1/notes", {"kind": "drop"})                                         # what the case itself answers comes first
        self.assertRaises((ConnectionError, http.client.HTTPException), self.call, "GET", "/v1/notes")
        self.ctl.disarm()
        self.assertEqual((live.stand(said), len(did)), (None, 2))                                       # the next case of such a page starts nothing
        self.assertEqual((live.stand({}), len(did), json.loads(self.call("GET", "/v1/notes")[1])["from"]), (None, 4, "node"))
        self.assertIn("cannot start the app", _Live(app, self.ctl).stand(said))

    def test_no_other_page_is_left_for_one_of_these(self) -> None:
        # Accord is where two of them open from, and the first of all by name: its own cases would wait for a page this node never has
        hops = cf.deeper(nav_map.hops_for(has_agent=False))
        away = {s: cf._elsewhere(s, hops) for s in hops if s not in cf.started() and s not in cf.signed_out()}
        self.assertIsNotNone(away["Accord"])
        self.assertEqual({s: a for s, a in away.items() if a and (cf.answered(a) or a in cf.signed_out() or a in cf.started())}, {})

    def test_where_it_stands_and_how_it_is_opened_again(self) -> None:
        duty, fedid = self.cases["CSD-090 source=empty"], self.cases["CSD-086 mint=failed"]
        self.assertEqual(duty["setup"]["reach"][-2:], ["btn_accord_new", "mi_new_confer_duty"])
        self.assertNotIn("edition", duty["setup"]["answered"]["GET /v1/federation/conformance"]["body"])
        self.assertIsNone(fedid["setup"]["answered"]["GET /v1/setup/owned-nodes"]["body"]["owner"])
        # with the case's answer armed only the last press is taken: the way there asks for the family too
        self.assertEqual((duty["setup"]["step_back"], duty["setup"]["come_back"]), ({"screen": "Accord", "reach": ["btn_duty_back"]}, ["btn_accord_new", "mi_new_confer_duty"]))
        app = FakeApp(self.proxy.url)
        live = _Live(app, self.ctl, close=lambda: None, start=lambda: None)
        cf.drive_case(duty, live)
        self.assertEqual([w[1] for w in live.walked[-2:]], [["btn_duty_back"], ["btn_accord_new", "mi_new_confer_duty"]])

    def test_a_write_the_app_sends_after_another(self) -> None:
        refused, done, first = (self.cases[f"CSD-086 {k}"] for k in ("root=refused", "root=done", "mint=done"))
        self.assertEqual((refused["armed"]["path"], refused["armed"]["answer"]["status"], act_of(refused)["act"]["card_act"]), ("/v1/self/upgrade-owner", 400, "add -> review.confirm"))
        self.assertEqual([(b[1], b[2]["status"]) for b in refused["armed"]["beside"]], [("/v1/self/identity", 200)])
        self.assertEqual(fact(refused, "drawn", "FieldRow error")["expect"], "present")
        self.assertEqual(fact(done, "left")["to"], ["ManageNodes"])                                     # the app's own last step
        self.assertEqual((fact(first, "request")["what"], fact(first, "left")["to"], [b[1] for b in first["armed"]["beside"]]),
                         ("`root` is sent", ["ManageNodes"], ["/v1/self/upgrade-owner"]))
        self.assertFalse([f for f in act_of(first)["facts"] if f["kind"] == "drawn"])                   # nothing is read off a page that was left

    def test_what_the_page_must_say_for_the_app_to_go_on(self) -> None:
        self.assertEqual([p["act"]["tags"] for p in self.cases["CSD-086 promote=done"]["check"]["probes"] if p["id"] == "pick-announce"],
                         [["opt_fedid_join\\.true", "toggle_announce_ownership"]])
        self.assertFalse([p for p in self.cases["CSD-086 root=done"]["check"]["probes"] if p["id"] == "pick-announce"])
        self.assertEqual([b[1] for b in self.cases["CSD-086 promote=done"]["armed"]["beside"]], ["/v1/self/identity", "/v1/self/upgrade-owner"])
        never = {tuple(n) for n in self.cases["CSD-086 promote=done"]["never"]}
        self.assertEqual(never, {("POST", "/v1/self/identity"), ("POST", "/v1/self/upgrade-owner"), ("POST", "/v1/federation/announce")})
        unsaid = self.without("CSD-086", lambda writes: writes["root"].pop("done"))
        self.assertEqual({k: unsaid[f"CSD-086 {k}"]["underivable"]["reason"] for k in ("root=done", "mint=done", "promote=done", "promote=failed")},
                         {"root=done": cf.R_NEVER, "mint=done": cf.R_ANSWER, "promote=done": cf.R_ANSWER, "promote=failed": cf.R_ANSWER})
        self.assertTrue(unsaid["CSD-086 root=failed"]["derivable"])                                    # what comes before it is said
        self.assertRaises(SystemExit, self.without, "CSD-086", lambda writes: writes["root"].update(after="nothing"))

    def test_a_page_that_opens_over_one_answer_only(self) -> None:
        self.assertEqual({self.cases[f"CSD-086 owned{k}"]["underivable"]["reason"] for k in ("=ok", "=failed", ".answer=listed")}, {cf.R_TRIGGER})

    def test_a_write_that_can_be_pressed_only_after_another(self) -> None:
        case = self.cases["CSD-090 cosign=refused"]
        self.assertEqual([p["id"] for p in case["check"]["probes"]], ["first-menu-holder", "first-pick-holder", "first-fill-usb", "first-propose", "act"])
        self.assertEqual((case["armed"]["before"], case["armed"]["path"], [b[1] for b in case["armed"]["beside"]]),
                         ("first-propose", "/v1/accord/duty/cosign", ["/v1/accord/duty/propose"]))
        self.assertEqual((act_of(case)["act"]["tags"], fact(case, "drawn", "FieldRow error")["expect"]), (["btn_duty_cosign"], "present"))
        self.assertEqual(fact(self.cases["CSD-090 cosign=done:adopted"], "drawn", "FieldRow adopted")["expect"], "present")
        self.assertRaises(SystemExit, self.without, "CSD-090", lambda writes: writes["cosign"].update(once="cosign"))
        lone = self.without("CSD-090", lambda writes: writes["propose"].pop("done"))["CSD-090 cosign=refused"]["underivable"]
        self.assertIn("comes after `propose` = done", lone["missing"])

    def test_a_row_of_a_menu_and_a_field_no_run_types(self) -> None:
        probes = {p["id"]: p["act"] for p in self.cases["CSD-090 propose=done"]["check"]["probes"]}
        self.assertEqual((probes["menu-holder"]["by_clicking"], probes["pick-holder"]["tags"][-1]), ([["dd_scrub_holder_duty"]], "mi_scrub_holder_duty_.+"))
        self.assertEqual(sorted(probes), ["act", "fill-usb", "menu-holder", "pick-holder"])             # no PIN, and the owner's key stands there already
        self.assertNotIn("Action roster_full", [f.get("what") for f in act_of(self.cases["CSD-069 provision=done"])["facts"]])
        self.assertRaises(SystemExit, written, "CSD-069", self.text["CSD-069"].replace("by_itself: [edition_probed_other,", "by_itself: [nobody,"))

    def test_a_state_is_no_secret_and_a_secret_is(self) -> None:
        app = _Starting(self.proxy.url, self.ctl, {"state_duty_token": "populated", "input_share_token": "s3cret", "state_x_password": "hunter"})
        app.at = "Startup"
        self.assertEqual(_Live(app, self.ctl).tree(), {"state_duty_token": "populated", "input_share_token": "", "state_x_password": ""})

    def test_the_order_of_a_run(self) -> None:
        plain = {**self.cases["CSD-086 root=done"], "case_id": "plain", "setup": {}}
        cases = [{**plain, "case_id": "start", "setup": {"starts": True}}, {**plain, "case_id": "out", "setup": {"signed_out": True}},
                 self.cases["CSD-086 root=done"], self.cases["CSD-086 root=refused"], plain]
        ran = []
        with tempfile.TemporaryDirectory() as d, mock.patch.object(cf, "drive_case", lambda c, live: ran.append(c["case_id"]) or {"case_id": c["case_id"], "blocked": None}):
            cf.drive(cases, "x", _Live(None, self.ctl), Path(d) / "obs.jsonl", {}, log=lambda s: None)
        self.assertEqual(ran, ["plain", "CSD-086 root=refused", "CSD-086 root=done", "out", "start"])


class WhoseRow(unittest.TestCase):
    """A control that stands in a row is pressed in the row of the thing the case is about, not in the first one on the page."""

    def live(self, tags: list[str], ids: dict) -> cf.Live:
        app = mock.Mock(spec=["tree", "screen", "click", "scroll_to"])
        app.tree.side_effect = lambda: [_El(t) for t in tags]
        app.scroll_to.side_effect = DriverError("already at the bottom")
        live = _Live(app, None)
        live.ids = ids
        return live

    def test_the_things_own_row_comes_first(self) -> None:
        rows = ["btn_chat_aaa", "btn_chat_mmm", "btn_chat_zzz"]
        self.assertEqual(self.live(rows, {"contact": ["mmm"]}).look_for([r"btn_chat_.+"], 0.0, "contact"), "btn_chat_mmm")
        self.assertEqual(self.live(rows, {"contact": ["mmm"]}).look_for([r"btn_chat_.+"], 0.0), "btn_chat_aaa")          # no thing named
        self.assertEqual(self.live(rows, {}).look_for([r"btn_chat_.+"], 0.0, "contact"), "btn_chat_aaa")                 # a home that says no ids
        self.assertEqual(self.live(rows, {"contact": ["qqq"]}).look_for([r"btn_chat_.+"], 0.0, "contact"), "btn_chat_aaa")   # its row does not offer it
        self.assertIsNone(self.live(rows, {"contact": ["qqq"]}).look_for([r"btn_chat_.+"], 0.0, "contact", True))            # and what the node would really do, it does to no other row

    def test_only_a_row_has_a_thing(self) -> None:
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "CSD-005.yaml"
            f.write_text("given: {contact: contact, '/v1/contacts/{key_id}': contact, '/v1/contacts/connect-requests/{request_id}': request_waiting}\n"
                         "merge: {inputs: {writes: {remove: {then_press: [btn_asks_first]}, cancel_request: {needs: request_waiting}}}}", encoding="utf-8")
            hops = {**HOPS, card_screen("CSD-005"): ["destination_people"], "Elsewhere": ["destination_me"]}
            card, rows = cf.survey("CSD-005", hops, f, {"have": {"contact", "request_waiting"}})
            docs = {c.id: cf.freeze_case(card, c, r, hops, None, "node") for c, r in rows}
        acts = {p["id"]: p["act"] for p in docs["CSD-005 remove=failed"]["check"]["probes"]}
        self.assertEqual((acts["open"].get("thing"), acts["act"].get("thing")), ("contact", None))      # the confirm is no row's
        self.assertEqual(acts["reveal"]["thing"], "contact")            # nor may the way to it lead over another row
        self.assertEqual(docs["CSD-005 cancel_request=failed"]["check"]["probes"][-1]["act"]["thing"], "request_waiting")   # not just any contact's row


class WhatIsThere(unittest.TestCase):
    """Two things a card says about the page that a run has to follow: a part that is not there, and one that is closed."""

    def test_a_part_that_is_not_there_is_expected_in_no_state(self) -> None:
        hops = {**HOPS, "CommunityRoster": ["destination_people", "row_contacts_group.<group>"]}
        plan = {c.id: r for c, r in cf.survey("CSD-102", hops, cf.OVERLAYS / "CSD-102.yaml", {"have": {"group", "contact"}})[1]}["CSD-102 leave=done"]
        self.assertFalse([c.what for c in plan.expect + plan.one_of if c.what.startswith("detail ")])       # the group is left: nothing of its page is

    def test_a_closed_part_is_opened_once_its_answer_was_asked(self) -> None:
        hops = {**HOPS, "LLMSettings": ["destination_me"], "Elsewhere": ["destination_people"]}
        card, rows = cf.survey("CSD-021", hops, cf.OVERLAYS / "CSD-021.yaml", {"mode": "agent", "have": {"assistant", "llm_provider", "adapter"}})
        docs = {c.id: cf.freeze_case(card, c, r, hops, None, "agent") for c, r in rows}
        act = docs["CSD-021 providers=failed"]["check"]["probes"][-1]["act"]
        self.assertEqual([t["card_act"] for t in act["then"]], ["toggle_providers"])
        self.assertTrue(any("state_llm_settings_providers" in t for t in act["then"][-1]["shows"]), act["then"])
        self.assertNotIn("then", docs["CSD-021 config=failed"]["check"]["probes"][-1]["act"])


class OnlyWhileItIsSo(unittest.TestCase):
    """What an overlay says of the app is run by, so it has to be true of the app as it is."""

    def test_a_peer_is_sent_from_the_sheet_that_asks(self) -> None:
        """Add on Network peers opens a sheet and sends nothing: pressed alone, its cases waited for a request that nobody made."""
        rows = cf.survey("CSD-033", {**HOPS, card_screen("CSD-033"): ["destination_more"]}, cf.OVERLAYS / "CSD-033.yaml", {"mode": "agent"})[1]
        plans = {c.id: r.trigger for c, r in rows if c.member == "add_peer"}
        self.assertEqual(len(plans), 3, sorted(plans))
        for case, trigger in plans.items():
            self.assertIn("btn_add_peer_submit", trigger.get("open", []), case)
            self.assertIn("btn_network_peers_add_confirm_confirm", trigger["press"], case)

    def test_sent_by_goes_when_its_gap_goes(self) -> None:
        """`sent_by: opener` has a run press the opener and no more. It names the gap that makes it so, on its line or in the comment right
        above, and the card still has that gap."""
        import check_csd_code_gaps as gaps  # noqa: PLC0415 — packaging/ is on the path (csd5)
        left = []
        for f in sorted(cf.OVERLAYS.glob("CSD-*.yaml")):
            above, known = "", None
            for n, line in enumerate(f.read_text(encoding="utf-8").splitlines(), 1):
                code, _, said = line.partition("#")
                if not code.strip():
                    above += " " + said
                    continue
                if re.search(r"\bsent_by:", code):
                    known = known or {g["id"] for g in gaps.parse_card(cf.card_path(f.stem).read_text(encoding="utf-8"), f.stem)}
                    if not known & set(re.findall(r"[a-z0-9]+(?:-[a-z0-9]+)+", f"{above} {said}")):
                        left.append(f"{f.name}:{n}: {line.strip()}")
                above = ""
        self.assertEqual(left, [])

    def test_a_page_that_asks_nothing_is_not_run_as_if_it_asked(self) -> None:
        """Manage nodes draws what the app was told as it started or came to its home screen. Opened with an answer armed it asks nothing: the
        page the run had left to took that answer, and the list from before was judged. So each case says what a run has to do first."""
        have = {n for n, t in cf.things().items() if not t.get("todo")}
        rows = cf.survey("CSD-035", {**HOPS, card_screen("CSD-035"): ["destination_more"]}, cf.OVERLAYS / "CSD-035.yaml", {"have": have})[1]
        owned = {c.id: r for c, r in rows if c.member.split(".")[0] == "owned"}
        self.assertEqual(len(owned), 8, sorted(owned))
        for case, r in owned.items():
            self.assertIsInstance(r, cf.Underivable, case)
            self.assertIn("`answer_from_the_start`", r.missing, case)


class WhatNeverPasses(ProxyCase):
    """`hold_passes`: what no run lets through, and what goes without an answer beside the armed request."""
    GONE = (ConnectionError, http.client.HTTPException)

    def setUp(self) -> None:
        super().setUp()
        self.never, self.beside = [], {}
        cf.hold_passes(self.proxy, self.never, self.beside)

    def test_nothing_armed_and_still_not_through(self) -> None:
        self.assertEqual(self.call("GET", "/v1/renew")[0], 200)
        self.never.append(("GET", "/v1/renew"))                       # filled later, from the frozen cases
        self.assertRaises(self.GONE, self.call, "GET", "/v1/renew")
        self.ctl.arm("x", "GET", "/v1/renew", {"kind": "status", "status": 200, "body": {"said": True}})
        self.assertEqual(self.call("GET", "/v1/renew")[1], b'{"said": true}')      # the proxy's own words are no request to the node
        self.ctl.arm("x", "GET", "/v1/renew", {"kind": "pass"})
        self.assertRaises(self.GONE, self.call, "GET", "/v1/renew")
        self.ctl.disarm()
        self.assertRaises(self.GONE, self.call, "GET", "/v1/renew")    # a retry after the case is over
        self.assertEqual(self.call("GET", "/v1/other")[0], 200)

    def test_beside_the_armed_one(self) -> None:
        self.beside["x"] = [["GET", "/v1/self/age"]]
        self.assertEqual(self.call("GET", "/v1/self/age")[0], 200)
        self.ctl.arm("x", "GET", "/v1/safety/status", {"kind": "drop"})
        self.assertRaises(self.GONE, self.call, "GET", "/v1/self/age")
        self.assertEqual(self.ctl.seen()["hits"], 0)                   # it is no hit of the armed request
        self.ctl.arm("y", "GET", "/v1/safety/status", {"kind": "drop"})
        self.assertEqual(self.call("GET", "/v1/self/age")[0], 200)

    def test_an_answer_of_its_own_beside_the_armed_one(self) -> None:
        self.beside["x"] = [["GET", "/v1/setup/owned-nodes", {"kind": "status", "status": 200, "body": {"owner": None}}]]
        self.ctl.arm("x", "GET", "/v1/setup/status", {"kind": "drop"})
        self.assertEqual(self.call("GET", "/v1/setup/owned-nodes")[:2], (200, b'{"owner": null}'))
        self.assertEqual([(r["path"], r["did"]) for r in self.ctl.seen()["seen"]], [("/v1/setup/owned-nodes", "own")])

    def test_what_is_held_back_is_let_go_when_the_case_is_over(self) -> None:
        self.beside["x"], back = [["GET", "/v1/setup/status", {"kind": "pass", "delay": 600}]], []
        self.ctl.arm("x", "GET", "/v1/identity", {"kind": "pass"})
        asked = threading.Thread(target=lambda: back.append(self.call("GET", "/v1/setup/status")[0]), daemon=True)
        asked.start()
        asked.join(0.4)
        self.assertEqual(back, [])
        self.ctl.disarm()
        asked.join(3)
        self.assertEqual(back, [200])


class OneReason(unittest.TestCase):
    """A refusal is said the way the server says that one reason, and a case about a reason keeps it."""

    def test_an_id_with_an_answer_of_its_own(self) -> None:
        said = {"status": 403, "keyed_on": "reason_id", "reasons": ["a.b", "c.d"], "by_id": {"c.d": {"status": 404, "words": "Gone."}}}
        of = lambda kind: cf._wire(said, cf.Case("CSD-001 x", "CSD-001", "x", "write", "refused" + kind, "card"))  # noqa: E731
        self.assertEqual(of("")[0]["status"], 403)
        doc, reason = of(":c.d")
        self.assertEqual((doc["status"], doc["body"]["reason_id"], reason["words"]), (404, "c.d", "Gone."))


class AgainstWhatIsKnown(unittest.TestCase):
    """A run of the real app says what is new, and nothing else: a wrong case is a gap's, a right one stays right."""

    KNOWN = {"CSD-001 list=failed": [("failed-drawn-as-empty", "CIRISClient#7")]}
    RECORD = {"node": {"pass": ["CSD-001 list=ok"], "blocked": {"CSD-001 remove=done": "nothing to press"}}}

    def _judge(self, *results):
        return cf.judge("node", [cf.Result(c, v, [f"{v.upper()} {c}: why"]) for c, v in results], self.KNOWN, self.RECORD)

    def test_what_is_known_is_quiet(self) -> None:
        self.assertEqual(self._judge(("CSD-001 list=ok", "pass"), ("CSD-001 list=failed", "FAIL"), ("CSD-001 remove=done", "blocked")), ([], []))

    def test_each_change_for_the_worse_is_a_problem(self) -> None:
        for case, verdict, word in (("CSD-001 list=ok", "FAIL", "NEW"), ("CSD-001 list=ok", "blocked", "LOST"),
                                    ("CSD-001 add=done", "blocked", "STUCK"), ("CSD-001 list=failed", "pass", "CLOSED?")):
            problems, _ = self._judge((case, verdict))
            self.assertEqual(len(problems), 1, (case, verdict))
            self.assertTrue(problems[0].startswith(word + " "), problems)
        self.assertIn("CIRISClient#7", self._judge(("CSD-001 list=failed", "pass"))[0][0])

    def test_a_case_that_runs_for_the_first_time_is_only_said(self) -> None:
        problems, notes = self._judge(("CSD-001 remove=done", "pass"))
        self.assertEqual((problems, len(notes)), ([], 1))

    def test_what_is_recorded_is_what_ran(self) -> None:
        rec = cf.recorded("node", [cf.Result("CSD-001 remove=done", "pass", ["PASS"]), cf.Result("CSD-001 add=refused:a.b", "blocked", ["BLOCKED CSD-001 add=refused:a.b: no such button"]),
                                   cf.Result("CSD-001 list=failed", "FAIL", ["FAIL CSD-001 list=failed: x"])], self.KNOWN, self.RECORD)
        self.assertEqual(rec["node"], {"pass": ["CSD-001 list=ok", "CSD-001 remove=done"], "blocked": {"CSD-001 add=refused:a.b": "no such button"}})
        self.assertEqual(cf.judge("node", [cf.Result("CSD-001 add=refused:a.b", "blocked", ["x"])], self.KNOWN, rec), ([], []))

    def test_every_case_a_gap_or_the_record_names_is_a_case_of_its_card(self) -> None:
        named = set(cf.gap_cases()) | {c for k in cf.ROUNDS for part in ("pass", "blocked") for c in (cf.read_record().get(k) or {}).get(part) or []}
        real = {c.id for cid in {n[:7] for n in named} for c in cf.cases_of(cf.load_card(cid))}
        self.assertEqual(sorted(named - real), [])

    def test_a_case_belongs_to_one_round(self) -> None:
        own = {k: cf.round_cases(k, ["CSD-005"], lambda build: HOPS)[1] for k in cf.ROUNDS}
        self.assertIn("CSD-005 cancel_request=failed", own["filled"])
        self.assertIn("CSD-005 list=loading", own["node"])
        self.assertFalse(own["node"] & own["filled"] or own["agent"])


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
        u = http.client.HTTPConnection(self.url.split("//")[1], timeout=15)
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


class LongPage:
    """The same screen in a window that shows two rows of it: a lazy list, so what is out of view is not in the tree at all,
    and a control half out of view is refused as the app refuses it."""

    def __init__(self, app: FakeApp, fillers: int = 6):
        self.app, self.at, self.fillers = app, 0, fillers

    def rows(self) -> list:
        els = sorted(self.app.tree(), key=lambda e: e.test_tag != "btn_notes_refresh")
        return [els[0], *[_El(f"txt_filler_{n}") for n in range(self.fillers)], *els[1:]]          # Refresh on top, the state far below

    def tree(self) -> list:
        return self.rows()[self.at:self.at + 3]

    def scroll_to(self, tag: str, direction: str = "down", amount: int = 300) -> dict:
        was, last = self.at, len(self.rows()) - 2
        self.at = max(0, min(last, self.at + (1 if direction == "down" else -1) * max(1, amount // 300)))
        if self.at == was:
            raise DriverError(f"already at the {'bottom' if direction == 'down' else 'top'}")
        return {"success": True}

    def click(self, tag: str) -> None:
        shown = [e.test_tag for e in self.tree()]
        if tag not in shown:
            raise DriverError(f"no element {tag}")
        if shown.index(tag) == 2:
            raise DriverError(f"'{tag}' is composed but off screen")
        self.app.click(tag)

    def screen(self) -> str:
        return self.app.screen()


class _Live(cf.Live):
    def __init__(self, app, control, **runs_own):
        super().__init__(app, control, timeout=1.0, settle=0.0, **runs_own)
        self.walked: list = []

    def go(self, screen, chain):
        self.walked.append((screen, list(chain)))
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

    def test_the_screen_to_leave_to_needs_no_row(self) -> None:
        # an empty home has no group: a hop to `row_contacts_group.<group>` blocked every case of CSD-005
        hops = {"People": ["destination_people"], "AffiliationsRoster": ["destination_people", "row_contacts_group.<group>"],
                "Contacts": ["destination_people", "row_contacts"], "Chats": ["destination_chats"]}
        self.assertEqual(cf._elsewhere("People", hops), "Contacts")
        del hops["Contacts"]
        self.assertEqual(cf._elsewhere("People", hops), "Chats")
        # two screens behind the same press: the walk lands on one of them, and asking for the other blocked all of CSD-008
        hops |= {"AlsoChats": ["destination_chats"], "Files": ["destination_files"]}
        self.assertEqual(cf._elsewhere("People", hops), "Files")

    def test_a_case_of_another_build_is_not_run(self) -> None:
        # CSD-002 reads its enrichment with an AI assistant only. On a node the driver waited 26 s for each of its cases.
        node, agent = ({c["case_id"]: c for c in cf.freeze(["CSD-002"], {**HOPS, "EnvironmentInfo": ["destination_me", "nav_row_environment"],
                        "Settings": ["destination_me", "nav_row_settings"], card_screen("CSD-002"): ["destination_me", "nav_row_two"]}, b, None)}
                       for b in ("node", "agent"))
        self.assertEqual(node["CSD-002 enrichment=ok"]["underivable"]["reason"], cf.R_BUILD)
        self.assertIn("mode = node", node["CSD-002 enrichment=ok"]["underivable"]["missing"])
        self.assertTrue(agent["CSD-002 enrichment=ok"]["derivable"])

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
        self.assertEqual(c["same_run_as"], "CSD-005 result=add_failed")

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
            self.assertEqual(set(o), {"case_id", "events", "armed_hits", "requests", "blocked", "whole_page"})   # no verdict, no expectation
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


    def test_a_state_is_known_by_the_tag_the_card_derives_for_it(self) -> None:
        app = FakeApp(self.proxy.url)
        ask = app.click

        def click(tag: str) -> None:
            ask(tag)
            app.state = {"notes_error": "state_notes_list__error"}.get(app.state, app.state)
        app.click = click
        res = cf.score_case(self.frozen["CSD-008 notes=failed"], self.observe("CSD-008 notes=failed", app=app))
        self.assertEqual(res.verdict, "pass", res.lines)

    def test_a_wait_is_judged_only_while_the_answer_is_out(self) -> None:
        cid = "CSD-008 list=loading"

        def read() -> tuple[cf.Result, dict]:
            app = FakeApp(self.proxy.url)
            ask = app.click

            def click(tag: str) -> None:
                app.state = "notes_loading"
                threading.Thread(target=ask, args=(tag,), daemon=True).start()
            app.click = click
            live = _Live(app, self.ctl)
            live.settle = 0.3
            obs = cf.drive_case(self.frozen[cid], live)
            return cf.score_case(self.frozen[cid], obs), obs

        # the engine's proxy forwards a `pass` whatever its `delay` says: the screen was read after the answer (every `loading` case, 2026-12-24)
        early, _ = read()
        self.assertEqual(early.verdict, "blocked", early.lines)
        self.assertIn("the answer was back before the screen was read", early.lines[0])
        cf.hold_passes(self.proxy)
        held, obs = read()
        self.assertEqual(held.verdict, "pass", held.lines)
        # and the answer is back before the case ends, so the next one starts on a screen that waits for nothing
        self.assertEqual([r["did"] for r in obs["requests"] if r["path"] == "/v1/notes"], ["pass"])

    def test_the_nodes_own_answer_is_waited_for(self) -> None:
        # a busy node took four seconds to begin a chat, and the page was read after two: the app was still where it had been pressed
        cid, app = "CSD-008 notes=failed", FakeApp(self.proxy.url)
        case = {**self.frozen[cid], "armed": {**self.frozen[cid]["armed"], "answer": {"kind": "pass"}}}
        ask, answer = app.click, _Node.do_GET

        def slow(node) -> None:
            time.sleep(1.0)
            answer(node)
        app.click = lambda tag: threading.Thread(target=ask, args=(tag,), daemon=True).start()
        app.state = "notes_waiting"
        with mock.patch.object(_Node, "do_GET", slow):
            obs = cf.drive_case(case, _Live(app, self.ctl))
        self.assertEqual([(r["did"], r["status"]) for r in obs["requests"]], [("pass", 200)])
        self.assertNotIn("notes_waiting", obs["events"][-1]["tree"])

    def test_nothing_is_armed_before_there_is_something_to_press(self) -> None:
        # the app looks first whether there is a chat with this person, over the route that begins one, and only then offers the button
        cid, app = "CSD-008 notes=failed", FakeApp(self.proxy.url)
        there, tree, looked = threading.Event(), app.tree, []
        app.tree = lambda: [e for e in tree() if there.is_set() or e.test_tag != "btn_notes_refresh"]
        live = _Live(app, self.ctl)

        def look() -> None:
            time.sleep(0.5)
            looked.append(self.call("GET", "/v1/notes")[0])
            there.set()

        def go(screen: str, chain: list) -> None:
            if screen == "Notes":
                threading.Thread(target=look, daemon=True).start()
        live.go = go
        obs = cf.drive_case(self.frozen[cid], live)
        self.assertEqual((looked, [r["did"] for r in obs["requests"]]), ([200], ["drop"]))              # the look has the node's own answer
        self.assertEqual(cf.score_case(self.frozen[cid], obs).verdict, "pass")

    def test_a_button_greyed_by_the_read_before_is_waited_for(self) -> None:
        app = FakeApp(self.proxy.url)
        ask, tries = app.click, []

        def click(tag: str) -> None:
            tries.append(tag)
            if len(tries) < 3:
                raise DriverError(f"{tag} is disabled: it refuses /click, as it refuses a touch")
            ask(tag)
        app.click = click
        res = cf.score_case(self.frozen["CSD-008 notes=failed"], self.observe("CSD-008 notes=failed", app=app))
        self.assertEqual((res.verdict, len(tries)), ("pass", 3), res.lines)

    def test_a_page_longer_than_the_window_is_read_to_its_end(self) -> None:
        cid = "CSD-008 notes=failed"
        page = LongPage(FakeApp(self.proxy.url))
        obs = self.observe(cid, app=page)
        self.assertEqual(cf.score_case(self.frozen[cid], obs).verdict, "pass", obs)
        self.assertTrue(obs["whole_page"])
        self.assertNotIn("notes_error", [e.test_tag for e in LongPage(page.app).tree()])                # it stands below the fold
        # and what must not be there is found there too
        bad = self.observe(cid, app=LongPage(FakeApp(self.proxy.url, failed_as_empty=True)))
        self.assertIn("card says list in state `empty` is NOT drawn", "\n".join(cf.score_case(self.frozen[cid], bad).lines))
        # a page with no end in reach says so
        endless = self.observe(cid, app=LongPage(FakeApp(self.proxy.url), fillers=80))
        self.assertFalse(endless["whole_page"])

    def test_a_control_out_of_view_is_scrolled_to(self) -> None:
        cid = "CSD-008 notes=failed"
        page = LongPage(FakeApp(self.proxy.url))
        rows = page.rows
        page.rows = lambda: rows()[1:] + rows()[:1]                                                     # Refresh is the last thing on it
        obs = self.observe(cid, app=page)
        self.assertIsNone(obs["blocked"])
        self.assertEqual(cf.score_case(self.frozen[cid], obs).verdict, "pass", obs)

    def test_a_reason_may_be_said_in_the_readers_language(self) -> None:
        cid = "CSD-008 save_result=refused:notes.empty_body"

        def drawn(words: str) -> str:
            typed = next(p["act"]["text"] for p in self.frozen[cid]["check"]["probes"] if p["id"] == "fill-draft")
            tree = {"notes_write_error": words, "btn_notes_save_dismiss": "", "input_note": typed, "notes_empty": ""}
            return cf.score_case(self.frozen[cid], {"case_id": cid, "armed_hits": 1, "blocked": None, "requests": [], "events": [
                {"probe": "reach", "did": "", "screen": "Notes", "tree": {}}, {"probe": "act", "did": "", "screen": "Notes", "tree": tree}]}).verdict
        self.assertEqual(drawn("A note needs some words in it."), "pass")
        self.assertEqual(drawn("Something went wrong."), "FAIL")


class PlantedDefects(Judge):
    def test_failed_drawn_as_empty_goes_red_and_names_the_card_line(self) -> None:
        res = self.run_case("CSD-008 notes=failed", failed_as_empty=True)
        self.assertEqual(res.verdict, "FAIL")
        text = "\n".join(res.lines)
        self.assertIn("CSD-008 notes=failed: card says list in state `error` is drawn [state_notes_list__error | notes_error]", text)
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
        self.assertIn("card says list in state `refused` is drawn [state_notes_list__refused | notes_error]", "\n".join(res.lines))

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
