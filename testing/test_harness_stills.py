"""H20 on this repo's cards and the fake app: a `run --spec` takes the spec's named stills through the Screen seam
(the automation server's `/screenshot`), stores them beside the run record with a manifest (name, device, step,
sha256, display name), and names every still it could not take. The engine's own tests are in CIRISAI/CIRISHarness (tests/)."""

from __future__ import annotations

import contextlib
import hashlib
import io
import json
import shutil
import tempfile
import unittest
from pathlib import Path

from ciris_harness import card_plan as cp
from ciris_harness import first_run as fr
from ciris_harness import harness_config as hc
from ciris_harness import run_record as rr


class Stills(unittest.TestCase):
    def setUp(self) -> None:
        from testing.card_fake_app import FakeApp, serve
        from testing.test_card_runner import _node
        self.tmp = Path(tempfile.mkdtemp())
        self.fake = FakeApp(cp.Journey(), "CSD-083", {"mode": "node"})
        self.servers = [serve(self.fake), _node(owned=True)]
        self.app = f"http://127.0.0.1:{self.servers[0].server_address[1]}"
        self.node = f"http://127.0.0.1:{self.servers[1].server_address[1]}"

    def tearDown(self) -> None:
        for s in self.servers:
            s.shutdown()
            s.server_close()
        hc.use(None)
        shutil.rmtree(self.tmp, ignore_errors=True)

    def spec(self, stills: list, display_name: str | None = "Maya Okafor") -> Path:
        dev = {"platform": "linux", "destination": "new_id"}
        if display_name:
            dev["display_name"] = display_name
        p = self.tmp / "spec.yaml"
        p.write_text(json.dumps({"harness_run": 1, "run": "stills", "devices": {"m": dev}, "stills": stills}),
                     encoding="utf-8")
        return p

    def run_(self, spec: Path) -> tuple[int, Path]:
        rec = self.tmp / "out" / "run.json"
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            code = fr.main(["run", "new_id", "--mode", "node", "--test-url", self.app, "--node-url", self.node,
                            "--timeout", "5", "--record", str(rec), "--spec", str(spec)])
        return code, rec

    def manifest(self, rec: Path) -> dict:
        return json.loads((rec.parent / "run.stills" / "manifest.json").read_text(encoding="utf-8"))

    def test_named_moments_are_photographed_and_listed_beside_the_record(self) -> None:
        code, rec = self.run_(self.spec([{"name": "first", "device": "m", "after": 1, "caption": "the start"},
                                         {"name": "done", "device": "m"}]))
        self.assertEqual(code, 0)
        m = self.manifest(rec)
        self.assertEqual(m["status"], "pass")
        self.assertEqual(m["record_sha256"], rr.sha256(rec))
        by = {s["name"]: s for s in m["stills"]}
        self.assertEqual((by["first"]["step"], by["first"]["device"], by["first"]["caption"]), (1, "m", "the start"))
        record = json.loads(rec.read_text(encoding="utf-8"))
        self.assertEqual(by["done"]["step"], len(record["steps"]))          # `end`: the device's last step
        for s in m["stills"]:
            png = rec.parent / "run.stills" / s["path"]
            self.assertEqual(s["path"], f"{s['name']}/m.png")
            self.assertEqual(s["sha256"], hashlib.sha256(png.read_bytes()).hexdigest())
            self.assertEqual(s["display_name"], "Maya Okafor")
        # Two moments, two frames each: since ciris-harness 0.8.0 a still takes a second frame 0.4 s later, for the
        # noise floor (`stills_floor`, default {frames: 2}); the manifest lists it under the still's `frames`. Since
        # 0.14.0 (CIRISHarness#81) the camera first reads the screen until two reads are the same (`stills_settle`),
        # so a settled screen costs two reads more a still: four shots a moment.
        self.assertEqual(len(self.fake.shots), 8)
        for s in m["stills"]:
            self.assertTrue(s["settle"]["settled"], s)
        for s in m["stills"]:
            self.assertEqual(len(s["frames"]), 1, s)
        # The record names the stills and the display name, which the host's display_name part applied in the app
        # (POST /display-name, test mode only).
        # `dir` is the directory's path since ciris-harness 0.3.0 (through 0.2.1 it was the bare name `run.stills`).
        self.assertEqual(record["stills"]["status"], "pass")
        self.assertEqual(Path(record["stills"]["dir"]).resolve(), (rec.parent / "run.stills").resolve())
        self.assertEqual(record["display_names"]["m"]["status"], "pass")
        self.assertEqual(self.fake.shown_name, "Maya Okafor")
        self.assertEqual(record["spec"]["sha256"], rr.sha256(self.tmp / "spec.yaml"))

    def test_a_declined_capture_and_a_step_that_never_ran_are_named(self) -> None:
        self.fake.camera = False
        code, rec = self.run_(self.spec([{"name": "first", "device": "m", "after": 1},
                                         {"name": "never", "device": "m", "after": 999}], display_name=None))
        self.assertEqual(code, 0, "a still is evidence, not the verdict: the run itself passed")
        by = {s["name"]: s for s in self.manifest(rec)["stills"]}
        self.assertEqual((by["first"]["status"], by["first"]["sha256"]), ("error", None))
        self.assertIn("declined", by["first"]["why"])
        self.assertEqual(by["never"]["why"], "step 999 never ran on device m")
        self.assertEqual(json.loads(rec.read_text(encoding="utf-8"))["stills"]["status"], "error")

    def test_an_app_outside_test_mode_refuses_the_display_name_and_the_record_says_error(self) -> None:
        self.fake.test_mode = False
        code, rec = self.run_(self.spec([{"name": "done", "device": "m"}]))
        self.assertEqual(code, 0)
        row = json.loads(rec.read_text(encoding="utf-8"))["display_names"]["m"]
        self.assertEqual(row["status"], "error")
        self.assertIn("not_test_mode", row["why"])
        self.assertIsNone(self.fake.shown_name)

    def test_a_run_without_a_spec_takes_no_stills(self) -> None:
        rec = self.tmp / "plain.json"
        with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            fr.main(["run", "new_id", "--mode", "node", "--test-url", self.app, "--node-url", self.node,
                     "--timeout", "5", "--record", str(rec)])
        self.assertNotIn("stills", json.loads(rec.read_text(encoding="utf-8")))
        self.assertFalse((self.tmp / "plain.stills").exists())
        self.assertEqual(self.fake.shots, [])


if __name__ == "__main__":
    unittest.main()
