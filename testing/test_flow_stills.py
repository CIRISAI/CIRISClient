"""The flows' screenshots filed where the harness's capture reads stills (testing/gate/flow_stills.py): the capture
directory's stills/manifest.json, which the contact sheet and `ab compare` read. Checked against the engine's own
readers, not a copy of their format."""

from __future__ import annotations

import json
from pathlib import Path

import testing  # noqa: F401
from ciris_harness import ab
from ciris_harness import capture as cap
from ciris_harness import stills
from testing.gate import flow_stills

PNG = b"\x89PNG\r\n\x1a\nflow"


def _first_run_capture(root: Path) -> Path:
    """A capture dir as the first run leaves it: one moment, its manifest, a contact sheet with the leg's title."""
    cam = stills.Camera(root / "stills", [stills.Moment("you_step", "app", 3)], {"app": None}, default="app",
                        still=lambda d, s, p: Path(p).write_bytes(PNG) > 0)
    cam.screens["app"] = object()
    cam.after_step(type("S", (), {"n": 3, "device": None})())
    cam.write_manifest()
    cap.contact_sheet(root, "linux: new_id")
    return root


def _shots(root: Path) -> Path:
    d = root / "shots"
    d.mkdir(parents=True)
    (d / "flow-csd_010_interact-open.png").write_bytes(PNG + b"1")
    (d / "flow-csd_010_interact-sent.png").write_bytes(PNG + b"2")
    (d / "not-a-flow.png").write_bytes(PNG)
    return root


def test_flow_shots_become_moments_the_engine_reads(tmp_path):
    c = _first_run_capture(tmp_path / "capture")
    n, why = flow_stills.file_flow_stills(c, _shots(tmp_path / "ev") / "shots")
    assert n == 2, why
    doc = json.loads((c / "stills" / "manifest.json").read_text(encoding="utf-8"))
    by = {s["name"]: s for s in doc["stills"]}
    assert set(by) == {"you_step", "flow-csd_010_interact-open", "flow-csd_010_interact-sent"}
    flow = by["flow-csd_010_interact-open"]
    assert flow["device"] == "app" and flow["after"] == "flow" and flow["path"] == "flow-csd_010_interact-open/app.png"
    assert (c / "stills" / flow["path"]).read_bytes() == PNG + b"1" and doc["status"] == "pass"
    # the engine's own readers: the leg's stills row, the contact sheet, and ab compare's per-moment table
    assert cap.stills_row(c / "stills" / "manifest.json", "pass")["verdict"] == "pass"
    sheet = (c / "contact.html").read_text(encoding="utf-8")
    assert "flow-csd_010_interact-sent" in sheet and "<title>linux: new_id</title>" in sheet
    arm = {"leg": {"verdict": "pass", "leg": "linux-a"}, "first_run": None, "capture": c, "dir": c}
    moments = ab.compare_platform("linux", {"a": arm, "b": {**arm, "leg": {"verdict": "pass", "leg": "linux-b"}}},
                                  True)["moments"]
    assert {m["name"] for m in moments} >= {"flow-csd_010_interact-open", "you_step"}


def test_filing_twice_adds_nothing(tmp_path):
    c = _first_run_capture(tmp_path / "capture")
    shots = _shots(tmp_path / "ev") / "shots"
    flow_stills.file_flow_stills(c, shots)
    assert flow_stills.file_flow_stills(c, shots)[0] == 0


def test_the_flows_suite_is_handed_the_leg_s_capture_dir(tmp_path, monkeypatch):
    from ciris_harness import harness_config as hc
    from ciris_harness import run_spec
    from testing.gate import platform_host as ph
    monkeypatch.chdir(tmp_path)
    assert ph.capture_dir({}) == str(tmp_path / "capture"), "the workflow's `--capture-dir capture`, from the workspace"
    assert ph.capture_dir({"HARNESS_CAPTURE_DIR": "/elsewhere"}) == "/elsewhere"
    root = Path(__file__).resolve().parents[1]
    cfg = hc.HarnessConfig.resolve(cwd=root, env={})
    cmd = run_spec.load(cfg.runs / "five_platform.yaml")["suites"]["flows"]["cmd"]
    assert "--artifacts {evidence}/shots/flows --capture-dir {capture_dir}" in cmd


def test_a_leg_that_is_not_capturing_files_nothing(tmp_path):
    shots = _shots(tmp_path / "ev") / "shots"
    n, why = flow_stills.file_flow_stills(tmp_path / "capture", shots)
    assert n == 0 and "not capturing" in why and not (tmp_path / "capture").exists()
    assert flow_stills.file_flow_stills(None, shots)[0] == 0
