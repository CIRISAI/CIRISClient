"""The seams that make the card runner liftable into CIRISHarness (testing/gate/EXTRACTION.md), each proven here:

  * one configuration, no implicit root: `harness_config` resolves arguments, then the manifest, then the
    environment, and refuses an unknown member or a path that is not there;
  * the engine reaches the gate only through `csd_engine`, which is the gate's own module object;
  * the host plugs in through `harness_ports`, and a device that is NOT an app (`api_device.ApiDevice`, a bare node
    over HTTP) runs the same dial steps an app is driven by, through the same coordinator;
  * a reachability provider can be registered (CIRISEdge's seeded link layer is the worked example);
  * every run writes a record with digests, and `replay` refuses a plan that moved before driving anything.

The layering test is testing/test_harness_layering.py.
"""

from __future__ import annotations

import copy
import json
import os
import shutil
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest import mock

from ciris_harness import api_device as ad
from ciris_harness import card_coordinator as cc
from ciris_harness import card_dial as cd
from ciris_harness import card_drive as dr
from ciris_harness import card_plan as cp
from ciris_harness import card_reach as rc
from ciris_harness import csd_engine
from ciris_harness import first_run as fr
from ciris_harness import harness_config as hc
from ciris_harness import harness_ports as ports
from ciris_harness import run_record as rr

REPO = Path(__file__).resolve().parents[1]
MANIFEST = REPO / hc.MANIFEST_NAME
TEXTS = {"username": "qaadmin", "password": "QaAdmin!2345", "label": "gate", "name": "gate"}


class _Tmp(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp())

    def tearDown(self) -> None:
        shutil.rmtree(self.tmp, ignore_errors=True)

    def manifest(self, **doc) -> Path:
        base = {"harness": 1, "host": "t", "cards": str(REPO / "FSD/CSD"),
                "registry": str(REPO / "packaging/csd5/ui_primitives.json"),
                "card_model": str(REPO / "packaging/check_csd5.py")}
        base.update(doc)
        p = self.tmp / hc.MANIFEST_NAME
        p.write_text(json.dumps({k: v for k, v in base.items() if v is not None}), encoding="utf-8")
        return p


# ─── one configuration ───────────────────────────────────────────────────────

class Config(_Tmp):
    def test_this_repo_commits_its_manifest_and_it_resolves_strictly(self) -> None:
        cfg = hc.HarnessConfig.resolve(manifest=MANIFEST, env={})
        self.assertEqual(cfg.host, "CIRISClient")
        self.assertEqual(cfg.cards, REPO / "FSD/CSD")
        self.assertTrue(all(v == "manifest" for v in cfg.origin.values()), cfg.origin)

    def test_the_gate_and_the_manifest_name_the_same_inputs(self) -> None:
        # check_csd5 is the gate and keeps its own paths (it stays in this repo); they must be the manifest's.
        cfg = hc.HarnessConfig.resolve(manifest=MANIFEST, env={})
        g = csd_engine.gate_module(cfg)
        self.assertEqual(Path(g.CARDS).resolve(), cfg.cards.resolve())
        self.assertEqual(Path(g.REGISTRY).resolve(), cfg.registry.resolve())
        self.assertEqual(Path(g.CASES_FILE).resolve(), cfg.cases.resolve())
        for root in g.KOTLIN_ROOTS:
            self.assertTrue(Path(root).resolve().is_relative_to(cfg.source_root.resolve()), root)

    def test_found_from_the_working_directory_up_never_from_the_code(self) -> None:
        sub = REPO / "testing" / "gate"
        cfg = hc.HarnessConfig.resolve(env={}, cwd=sub)
        self.assertEqual(cfg.manifest, MANIFEST)
        with self.assertRaisesRegex(hc.HarnessError, r"member `host` is not given: no argument, not in any manifest \(no ciris-harness"):
            hc.HarnessConfig.resolve(env={}, cwd=self.tmp)

    def test_an_argument_beats_the_manifest_and_the_manifest_beats_the_environment(self) -> None:
        m = self.manifest(dials=str(REPO / "testing/gate/dials"))
        env = {"CIRIS_HARNESS_DIALS": str(REPO / "testing"), "CIRIS_HARNESS_CASES": str(REPO / "packaging/csd5/cases.json")}
        cfg = hc.HarnessConfig.resolve(manifest=m, env=env, cards=str(REPO / "FSD"))
        self.assertEqual((cfg.cards, cfg.origin["cards"]), (REPO / "FSD", "argument"))
        self.assertEqual((cfg.dials, cfg.origin["dials"]), (REPO / "testing/gate/dials", "manifest"))
        self.assertEqual((cfg.cases, cfg.origin["cases"]), (REPO / "packaging/csd5/cases.json", "environment"))

    def test_the_environment_alone_is_enough(self) -> None:
        env = {"CIRIS_HARNESS_HOST": "e", "CIRIS_HARNESS_CARDS": str(REPO / "FSD/CSD"),
               "CIRIS_HARNESS_REGISTRY": str(REPO / "packaging/csd5/ui_primitives.json"),
               "CIRIS_HARNESS_CARD_MODEL": str(REPO / "packaging/check_csd5.py")}
        cfg = hc.HarnessConfig.resolve(env=env, cwd=self.tmp)
        self.assertEqual((cfg.host, cfg.manifest), ("e", None))

    def test_an_unknown_member_fails_by_name(self) -> None:
        with self.assertRaisesRegex(hc.HarnessError, r"unknown member\(s\) \['card'\]"):
            hc.HarnessConfig.resolve(manifest=self.manifest(card="FSD/CSD"), env={})

    def test_a_path_that_does_not_exist_fails_by_name(self) -> None:
        with self.assertRaisesRegex(hc.HarnessError, "member `overlays`.*not a directory"):
            hc.HarnessConfig.resolve(manifest=self.manifest(overlays="no/such/dir"), env={})
        with self.assertRaisesRegex(hc.HarnessError, "member `registry`.*not a file"):
            hc.HarnessConfig.resolve(manifest=self.manifest(registry="nope.json"), env={})

    def test_a_manifest_of_another_version_or_shape_fails(self) -> None:
        with self.assertRaisesRegex(hc.HarnessError, r"`harness` is 1 or 2 \(the manifest versions this engine reads\), not 3"):
            hc.HarnessConfig.resolve(manifest=self.manifest(harness=3), env={})
        (self.tmp / "x.json").write_text("[1]", encoding="utf-8")
        with self.assertRaisesRegex(hc.HarnessError, "is a JSON object"):
            hc.HarnessConfig.resolve(manifest=self.tmp / "x.json", env={})
        with self.assertRaisesRegex(hc.HarnessError, "is a non-empty string"):
            hc.HarnessConfig.resolve(manifest=self.manifest(host=3), env={})
        with self.assertRaisesRegex(hc.HarnessError, "dotted module name"):
            hc.HarnessConfig.resolve(manifest=self.manifest(adapters="a b"), env={})

    def test_an_optional_member_a_run_needs_is_named(self) -> None:
        cfg = hc.HarnessConfig.resolve(manifest=self.manifest(), env={})
        with self.assertRaisesRegex(hc.HarnessError, "needs the harness member `destinations`"):
            cp.Journey(cfg=cfg)

    def test_the_runner_plans_from_whatever_cards_the_configuration_names(self) -> None:
        # A consumer's tree: its own copy of the two cards and the overlay, nowhere near this repo's paths.
        cards = self.tmp / "cards"
        cards.mkdir()
        for c in ("CSD-083", "CSD-147", "CSD-093"):
            src = next((REPO / "FSD/CSD").glob(f"{c}-*.md"))
            shutil.copy(src, cards / src.name)
        ov = self.tmp / "dest.yaml"
        shutil.copy(REPO / "testing/gate/case_overlays/destinations/first_run.yaml", ov)
        cfg = hc.HarnessConfig.resolve(manifest=self.manifest(cards="cards", destinations="dest.yaml"), env={})
        j = cp.Journey(cfg=cfg)
        t = cp.plan(j, "new_id", texts=TEXTS, context={"mode": "node"})
        here = cp.plan(cp.Journey(), "new_id", texts=TEXTS, context={"mode": "node"})
        self.assertEqual(t.as_dict(), here.as_dict())
        self.assertTrue(j._graphs and all(g.path.parent.resolve() == cards.resolve() for g in j._graphs.values()))
        self.assertEqual(j.ov.path.resolve(), ov.resolve())
        (next(cards.glob("CSD-147-*.md"))).unlink()
        import re
        with self.assertRaisesRegex(cp.PlanError, "CSD-147: expected one card file under .*cards, found 0"):
            cp.plan(cp.Journey(cfg=cfg), "new_id", texts=TEXTS, context={"mode": "node"})


# ─── the facade ──────────────────────────────────────────────────────────────

class Facade(unittest.TestCase):
    def test_the_runner_and_the_gate_share_one_module(self) -> None:
        g = csd_engine.gate_module()
        self.assertIs(sys.modules.get("check_csd5"), g)
        for name in csd_engine.EXPORTS:
            self.assertIs(getattr(csd_engine, name), getattr(g, name), name)
        self.assertIs(csd_engine.has_leave, g._has_leave)

    def test_what_is_not_exported_is_the_gates(self) -> None:
        for name in ("CARDS", "write_tla", "check_kotlin", "gate", "self_test", "BASELINE"):
            with self.assertRaisesRegex(AttributeError, "is the gate's"):
                getattr(csd_engine, name)


# ─── the ports ───────────────────────────────────────────────────────────────

class _FakeScreen:
    def tree(self):
        return []

    def click(self, tag):
        pass

    def input(self, tag, text):
        pass

    def scroll_to(self, tag, direction="down"):
        pass

    def inject_file(self, name, media_type, data, target="files"):
        pass

    def screen(self):
        return "Setup"

    def state(self):
        return {}


class Ports(unittest.TestCase):
    def tearDown(self) -> None:
        ports.reset()

    def test_this_repos_adapters_register_through_the_manifest(self) -> None:
        ports.reset()
        h = ports.host()
        from testing.driver import TestAutomationServer
        from testing.gate.session_fixture import SessionUnavailable
        self.assertEqual(h.name, "CIRISClient")
        self.assertIs(h.failure, SessionUnavailable)
        self.assertIsInstance(h.screen("http://127.0.0.1:1"), TestAutomationServer)
        self.assertIsInstance(h.screen("http://127.0.0.1:1"), ports.Screen)
        self.assertIsInstance(h.navigator(False), ports.Navigator)

    def test_the_engines_parts_satisfy_the_protocols(self) -> None:
        drv = dr.DeviceDriver(_FakeScreen())
        self.assertIsInstance(cc.LocalExecutor(drv), ports.Executor)
        self.assertIsInstance(cc.RemoteExecutor(cc.MemoryRendezvous(), "r", "a"), ports.Executor)
        self.assertIsInstance(ad.ApiDevice("a", {"node": "http://x"}), ports.Executor)
        for r in (cc.MemoryRendezvous(), cc.DirRendezvous(Path(tempfile.mkdtemp())), cc.HttpRendezvous("http://x")):
            self.assertIsInstance(r, ports.Rendezvous)
        self.assertIsInstance(dr.HttpNodeReader(), ports.NodeReader)
        self.assertIsInstance(_FakeScreen(), ports.Screen)

    def test_another_host_registers_its_own_failure_and_establish_raises_it(self) -> None:
        class Down(RuntimeError):
            pass
        ports.register("other", failure=Down, screen=lambda url: _FakeScreen())
        with mock.patch.object(cp, "Journey", side_effect=KeyError("csd:view")):
            with self.assertRaisesRegex(Down, "the cards could not be planned to new_id"):
                fr.establish(_FakeScreen(), "u", "p", log=lambda *a: None)

    def test_a_part_no_host_registers_fails_by_name(self) -> None:
        ports.register("bare")
        with self.assertRaisesRegex(hc.HarnessError, "needs a `screen` adapter, and the host `bare` registers none"):
            fr._screen("http://127.0.0.1:1")
        with self.assertRaisesRegex(hc.HarnessError, "unknown part"):
            ports.register("x", screens=None)


# ─── a device that is not an app ─────────────────────────────────────────────

class _World:
    """Two bare nodes over HTTP routes, in memory: an approver with a window, and a joiner. Nothing of a UI."""

    def __init__(self, code: str = "CODE-7"):
        self.code, self.match, self.link = code, "42 owl river", "L1"
        self.opened = self.sent = self.approved = self.joined = False
        self.calls: list[str] = []
        self.files: list[str] = []

    def answer(self, host: str, method: str, path: str, body) -> tuple:
        self.calls.append(f"{host} {method} {path}")
        if host == "a":
            if (method, path) == ("GET", "/v1/self/add-device"):
                return 200, {"data": {"requests": [], "code": self.code if self.opened else None,
                                      "match": self.match if self.sent else None}}
            if (method, path) == ("POST", "/v1/self/add-device"):
                self.opened = True
                return 200, {"data": {"code": self.code, "link": self.link}}
            if (method, path) == ("POST", f"/v1/self/add-device/{self.link}/confirm"):
                if not self.sent:
                    return 409, None
                self.approved = True
                return 200, {"data": {"approved": True}}
        if host == "b":
            if (method, path) == ("GET", "/v1/setup/add-device"):
                return 200, {"data": {"match": self.match if self.sent else None}}
            if (method, path) == ("POST", "/v1/setup/add-device"):
                if (body or {}).get("code") != self.code:
                    return 409, None
                if self.approved:
                    self.joined = True
                else:
                    self.sent = True
                return 200, {"data": {}}
            if method == "POST" and path in ("/v1/auth/login", "/v1/setup/options"):
                return 200, {"data": {"access_token": "t"}}
        if method == "POST" and path == "/v1/files":
            self.files.append(body["name"])
            return 200, {"data": {"id": f"att-{len(self.files)}"}}
        if method == "GET" and path == "/v1/files":
            ids = [f"att-{i + 1}" for i in range(len(self.files))]
            return 200, {"data": {"ids": ids, "last": ids[-1] if ids else None}}
        if method == "GET" and path == "/v1/drive":
            return 200, {"files": [{"id": f"att-{i + 1}", "name": name} for i, name in enumerate(self.files)]}
        return 404, None


class _Reader:
    """A NodeReader over the in-memory world: `http://<host>` is the node named host."""

    def __init__(self, world: _World):
        self.w = world

    def call(self, method, url, token=None, body=None):
        host, _, path = url[len("http://"):].partition("/")
        return self.w.answer(host, method, "/" + path, body)

    def get(self, url, token=None):
        return self.call("GET", url, token)

    def login(self, node_url, username, password):
        return "t"

    def direct_links(self, node_url, token=None):
        return 0

    def sign_out(self, node_url, token):
        return {"signed_out": True, "status": 200}


APPROVER = {"instances": {"device_contact_code": {"path": "/v1/self/add-device", "pick": "data.code"},
                          "device_match": {"path": "/v1/self/add-device", "pick": "data.match"}},
            "members": {"open_window": {"keep": {"link": "data.link"}}}}
JOINER = {"instances": {"match": {"path": "/v1/setup/add-device", "pick": "data.match"}},
          "members": {"send": {"body": {"code": "{contact}", "name": "{name}"}},
                      "CSD-147.join": {"body": {"code": "{contact}"}},
                      "session": {"body": {"username": "{username}", "password": "{password}"}}}}


def _conversation() -> list[cp.Step]:
    j = cp.Journey()
    texts = {**TEXTS, "person_name": "QA"}
    steps = cd.conversation(j, "add_device", {"approver": "a", "joiner": "b"}, texts, {"visibility": "only_added"})["steps"]
    for i, s in enumerate(steps, 1):
        s.n = i
    return steps


class ApiDevices(unittest.TestCase):
    """The add-device conversation the five-device dial is made of, between two BARE NODES (no app on either),
    through the same coordinator the apps go through. This is the server's rig shape (harness/native)."""

    def run_pair(self, world: _World, a: dict = APPROVER, b: dict = JOINER):
        reader = _Reader(world)
        ex = {"a": ad.ApiDevice("a", {"node": "http://a"}, a, TEXTS, reader=reader, timeout=1, poll=0.01),
              "b": ad.ApiDevice("b", {"node": "http://b"}, b, TEXTS, reader=reader, timeout=1, poll=0.01)}
        return cc.Coordinator(ex, log=lambda *x: None, hello_timeout=1).run(_conversation()), ex

    def test_two_bare_nodes_add_a_device_by_the_cards_steps(self) -> None:
        w = _World()
        rep, ex = self.run_pair(w)
        self.assertTrue(rep.ok, rep.failure)
        self.assertTrue(w.opened and w.sent and w.approved and w.joined, w.calls)
        self.assertEqual(rep.values["add_device.a.device_contact_code"], "CODE-7")
        agree = [s for s in rep.steps if "agree" in s]
        self.assertEqual(agree[0]["agree"], "42 owl river")
        hows = {s["how"] for d in ex.values() for s in d.report.steps}
        self.assertEqual(hows, {"route", "ui-only"})        # what it could not press is said, not passed off
        self.assertIn("a POST /v1/self/add-device/L1/confirm", w.calls)

    def test_a_wrong_code_goes_red_at_the_send_by_name(self) -> None:
        bad = copy.deepcopy(JOINER)
        bad["members"]["send"]["body"]["code"] = "WRONG"
        rep, _ = self.run_pair(_World(), b=bad)
        self.assertFalse(rep.ok)
        self.assertIn("the card says `send` is done here; POST /v1/setup/add-device answered 409", rep.failure)

    def test_a_claim_with_no_route_bound_is_a_failure_not_a_pass(self) -> None:
        bare = copy.deepcopy(APPROVER)
        del bare["instances"]["device_match"]
        rep, _ = self.run_pair(_World(), a=bare)
        self.assertFalse(rep.ok)
        self.assertIn("`device_match` is drawn here to agree, and no route is bound to it", rep.failure)

    def test_a_template_with_no_value_fails_by_name(self) -> None:
        bad = copy.deepcopy(JOINER)
        bad["members"]["send"]["body"]["code"] = "{nothing}"
        rep, _ = self.run_pair(_World(), b=bad)
        self.assertIn("`{nothing}` is in a binding and this run holds no such value", rep.failure)

    def test_a_dials_file_assertion_runs_on_bare_nodes(self) -> None:
        w = _World()
        steps = cd.assertion(cp.Journey(), "file_replicates", "a", ["b"])
        for i, s in enumerate(steps, 1):
            s.n = i
        src = {"instances": {"add": {"verb": "POST", "path": "/v1/files", "body": {"name": "qa-{run}-a.txt"}},
                             "file_row": {"path": "/v1/files", "pick": "data.last"}}}
        dst = {"instances": {"file_row": {"path": "/v1/files", "pick": "data.ids"}}}
        reader = _Reader(w)
        ex = {"a": ad.ApiDevice("a", {"node": "http://a"}, src, TEXTS, reader=reader, run="r9"),
              "b": ad.ApiDevice("b", {"node": "http://b"}, dst, TEXTS, reader=reader, poll=0.01)}
        rep = cc.Coordinator(ex, log=lambda *x: None, hello_timeout=1).run(steps)
        self.assertTrue(rep.ok, rep.failure)
        self.assertEqual(w.files, ["qa-r9-a.txt"])
        self.assertEqual(rep.values["file_replicates.a.file_row"], "att-1")

    def test_the_default_reader_drives_a_real_http_node(self) -> None:
        class N(BaseHTTPRequestHandler):
            def log_message(self, *a):
                pass

            def do_GET(self):
                doc = {"/v1/health": {"ok": True}, "/v1/self/add-device": {"data": {"code": "C-1"}}}.get(self.path)
                body = json.dumps(doc).encode()
                self.send_response(200 if doc else 404)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)
        srv = ThreadingHTTPServer(("127.0.0.1", 0), N)
        threading.Thread(target=srv.serve_forever, kwargs={"poll_interval": 0.05}, daemon=True).start()
        try:
            url = f"http://127.0.0.1:{srv.server_address[1]}"
            dev = ad.ApiDevice("a", {"node": url}, {"hello": {"path": "/v1/health"}, **APPROVER})
            self.assertEqual(dev.hello(1)["where"], "api")
            st = cp.Step(1, "CSD-094", "read", "code", inst="device_contact_code", var="code")
            self.assertEqual(dev.execute(st, {}), {"ok": True, "read": {"code": "C-1"}})
            bad = ad.ApiDevice("a", {"node": url}, {"hello": {"path": "/v1/nope"}})
            with self.assertRaisesRegex(dr.DriveFailure, "did not answer its hello"):
                bad.hello(1)
        finally:
            srv.shutdown()
            srv.server_close()

    def test_devices_json_names_an_api_device(self) -> None:
        dev = ad.from_spec("c", {"api": "http://c", "bindings": APPROVER}, TEXTS)
        self.assertEqual((dev.hosts, dev.inst_b["device_match"]["pick"]), ({"node": "http://c"}, "data.match"))
        with self.assertRaisesRegex(ad.ApiError, "unknown member"):
            ad.ApiDevice("x", {"node": "http://x"}, {"instance": {}})


# ─── reachability providers ──────────────────────────────────────────────────

class _MemLinks:
    """CIRISEdge's shape: a seeded in-process link layer, no node process at all, said as node starts."""
    name = "edge-mem"

    def __init__(self, seed: int = 0, loss: float = 0.0):
        self.seed, self.loss = seed, loss

    def starts(self, devices, home, base_port):
        return [rc.NodeStart(d, ["--in-process"], {"EDGE_LINK": "mem", "EDGE_SEED": str(self.seed),
                                                   "EDGE_LOSS": str(self.loss)}, note="seeded mem link")
                for d in sorted(devices)]


class ReachProviders(unittest.TestCase):
    def tearDown(self) -> None:
        rc.unregister_provider("edge-mem")

    def test_a_registered_provider_is_a_dials_reach(self) -> None:
        rc.register_provider(_MemLinks(seed=7, loss=0.1))
        self.assertIn("edge-mem", rc.provider_names())
        doc = {"dial": "two", "reach": "edge-mem", "devices": {
            "a": {"platform": "linux", "destination": "new_id", "answers": {"visible": False}},
            "b": {"platform": "linux", "destination": "add_device", "of": "a", "answers": {"visible": False}}}}
        dial = cd.parse_dial(doc)
        out = rc.starts(dial.reach, dial.devices)
        self.assertEqual([(n.device, n.env["EDGE_SEED"]) for n in out], [("a", "7"), ("b", "7")])

    def test_a_built_in_name_cannot_be_taken_and_an_unknown_reach_is_refused(self) -> None:
        bad = _MemLinks()
        bad.name = "local"
        with self.assertRaisesRegex(rc.ReachError, "its own name"):
            rc.register_provider(bad)
        with self.assertRaisesRegex(cd.DialError, "`reach:` is one of"):
            cd.parse_dial({"dial": "x", "reach": "edge-mem", "devices": {
                "a": {"platform": "linux", "destination": "new_id", "answers": {"visible": False}}}})


# ─── records and replay ──────────────────────────────────────────────────────

class Redaction(unittest.TestCase):
    def test_secrets_by_value_never_by_key(self) -> None:
        doc = {"password": "QaAdmin!2345", "label": "typed QaAdmin!2345 here", "plan": "plan", "k": ["p"]}
        out = rr.redact(doc, ("QaAdmin!2345", "p"))
        self.assertEqual(out, {"password": "[redacted]", "label": "typed [redacted] here", "plan": "plan",
                               "k": ["[redacted]"]})


class Records(_Tmp):
    """A `run` on a fake app writes its record; `replay` re-plans it, and refuses before driving when it moved."""

    def setUp(self) -> None:
        super().setUp()
        from testing.card_fake_app import FakeApp, serve
        from testing.test_card_runner import _node
        self.servers = [serve(FakeApp(cp.Journey(), "CSD-083", {"mode": "node"})), _node(owned=True)]
        self.app = f"http://127.0.0.1:{self.servers[0].server_address[1]}"
        self.node = f"http://127.0.0.1:{self.servers[1].server_address[1]}"

    def tearDown(self) -> None:
        for s in self.servers:
            s.shutdown()
            s.server_close()
        hc.use(None)
        super().tearDown()

    def _quiet(self, argv: list[str]) -> int:
        import contextlib
        import io
        out = io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(io.StringIO()):
            code = fr.main(argv)
        self.out = out.getvalue()
        return code

    def test_a_run_records_digests_steps_holds_and_its_verdict(self) -> None:
        rec_path = self.tmp / "run.json"
        code = self._quiet(["run", "new_id", "--mode", "node", "--test-url", self.app, "--node-url", self.node,
                            "--timeout", "5", "--record", str(rec_path)])
        self.assertEqual(code, 0, self.out)
        raw = rec_path.read_text(encoding="utf-8")
        self.assertNotIn("QaAdmin!2345", raw)
        rec = json.loads(raw)
        self.assertEqual((rec["command"], rec["ok"], rec["seed"]), ("run", True, None))
        h = rec["harness"]
        self.assertEqual(set(h["digests"]["cards"]), {"FSD/CSD/CSD-083-setup.md", "FSD/CSD/CSD-147-setup-completion.md"})
        self.assertEqual(h["digests"]["registry"]["packaging/csd5/ui_primitives.json"],
                         rr.sha256(REPO / "packaging/csd5/ui_primitives.json"))
        self.assertIn("testing/gate/case_overlays/destinations/first_run.yaml", h["digests"]["overlay"])
        self.assertEqual(h["config"]["host"], "CIRISClient")
        self.assertTrue(h["version"])
        self.assertTrue(rec["steps"] and all("seconds" in s for s in rec["steps"]))
        self.assertEqual(rec["armed"], [])
        self.assertTrue(any(x["result"] == "pass" for x in rec["holds"]))
        # and the same request plans the same today
        self.assertEqual(self._quiet(["replay", str(rec_path)]), 0, self.out)
        self.assertIn("the plan is the one recorded", self.out)

    def test_a_red_run_still_records_what_was_driven(self) -> None:
        from testing.card_fake_app import FakeApp, serve
        srv = serve(FakeApp(cp.Journey(), "CSD-083", {"mode": "node"}, hide={"opt_setup_you_age.adult"}))
        self.servers.append(srv)
        rec_path = self.tmp / "red.json"
        code = self._quiet(["run", "new_id", "--mode", "node", "--test-url", f"http://127.0.0.1:{srv.server_address[1]}",
                            "--node-url", self.node, "--timeout", "1", "--record", str(rec_path)])
        self.assertEqual(code, 1)
        rec = json.loads(rec_path.read_text(encoding="utf-8"))
        self.assertFalse(rec["ok"])
        self.assertIn("opt_setup_you_age.adult", rec["failure"])
        self.assertTrue(rec["steps"], "the steps driven before the red one are in the record")

    def test_a_changed_plan_in_the_record_is_refused_with_the_first_difference(self) -> None:
        rec_path = self.tmp / "c.json"
        self._quiet(["chaos", "--seed", "3", "--record", str(rec_path)])
        rec = json.loads(rec_path.read_text(encoding="utf-8"))
        rec["plan"]["steps"][2]["label"] = "planted"
        rec_path.write_text(json.dumps(rec), encoding="utf-8")
        self.assertEqual(self._quiet(["replay", str(rec_path)]), 1)
        self.assertIn("first difference: plan.steps[2].label", self.out)
        self.assertIn("nothing was driven", self.out)

    def test_an_overlay_that_moved_the_plan_is_named_and_nothing_is_driven(self) -> None:
        ov = self.tmp / "dest.yaml"
        text = (REPO / "testing/gate/case_overlays/destinations/first_run.yaml").read_text(encoding="utf-8")
        ov.write_text(text, encoding="utf-8")
        hc.use(hc.HarnessConfig.resolve(manifest=MANIFEST, destinations=str(ov), env={}))
        rec_path = self.tmp / "o.json"
        self.assertEqual(self._quiet(["run", "new_id", "--mode", "node", "--test-url", self.app, "--node-url",
                                      self.node, "--timeout", "5", "--record", str(rec_path)]), 0, self.out)
        self.assertEqual(self._quiet(["replay", str(rec_path)]), 0, self.out)
        self.assertEqual(text.index("answers: {age: adult}"), text.index("new_id:") + text[text.index("new_id:"):].index("answers: {age: adult}"))
        ov.write_text(text.replace("answers: {age: adult}", "answers: {age: adult, visibility: visible}", 1),
                      encoding="utf-8")
        with mock.patch.object(fr, "drive_trace", side_effect=AssertionError("driven")):
            code = self._quiet(["replay", str(rec_path), "--test-url", self.app])
        self.assertEqual(code, 1, self.out)
        self.assertIn(f"overlay {ov.as_posix()} changed since the record", self.out)

    def test_a_card_that_moved_is_named(self) -> None:
        rec = {"harness": {"record": 1, "digests": {"cards": {"FSD/CSD/CSD-083-setup.md": "0" * 64}}}}
        now = {"digests": {"cards": {"FSD/CSD/CSD-083-setup.md": "1" * 64, "FSD/CSD/CSD-147-x.md": "2" * 64}}}
        self.assertEqual(rr.drift(rec, now), ["cards FSD/CSD/CSD-083-setup.md changed since the record",
                                              "cards FSD/CSD/CSD-147-x.md is new since the record"])


if __name__ == "__main__":
    unittest.main()
