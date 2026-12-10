"""The bodies of the `mesh`, `platform`, teardown and `verdict` jobs. A job the engine cannot do yet writes an
`unimplemented` record by name and never passes; the merged verdict is the worst of four; teardown signs out,
stops process groups (SIGKILL after the grace) and deletes only homes inside the run's own space."""

from __future__ import annotations

import json
import os
import subprocess
import sys
import time

import pytest

from ciris_harness import capped
from ciris_harness import mesh
from ciris_harness import teardown as td
from ciris_harness import verdict as vd


def test_a_mesh_job_with_nothing_to_do_is_unimplemented_by_name_and_platform_is_not_a_mesh_kind(tmp_path,
                                                                                                 monkeypatch):
    monkeypatch.setenv(capped.DEADLINE_ENV, "20")
    assert mesh.main(["--kind", "mesh", "--chunk", '{"chunk": "all"}', "--records", str(tmp_path),
                      "--work", str(tmp_path / "w")]) == 0
    doc = json.loads((tmp_path / "mesh-all.json").read_text(encoding="utf-8"))
    assert doc["verdict"] == "unimplemented" and doc["failure"] == mesh.NOTHING_TO_DO
    assert (doc["mesh"]["started"], doc["mesh"]["held_s"], doc["mesh"]["cap_s"]) == (None, 0.0, 1200)
    with pytest.raises(SystemExit):                       # the platform job is platform_leg's, not this module's
        mesh.main(["--kind", "platform", "--chunk", '{"platform": "ios"}', "--records", str(tmp_path)])
    doc = mesh.hold("nothing", {}, capped.MeshClock(capped.clamp(20)), tmp_path)
    assert doc["verdict"] == "unimplemented" and doc["failure"] == "no provider is registered for a nothing job"


def test_a_provider_starts_the_clock_at_its_first_node_and_the_record_says_so(tmp_path):
    def provider(chunk, clock, work):
        time.sleep(0.05)                                   # bring-up: before the clock
        clock.start()
        env = clock.node_env({})
        return {"verdict": "pass", "node_ttl": env[capped.IDENTITY_TTL_ENV]}
    mesh.register("mesh", provider)
    try:
        doc = mesh.hold("mesh", {"chunk": "x"}, capped.MeshClock(capped.clamp(20)), tmp_path)
    finally:
        mesh.PROVIDERS.clear()
    assert doc["verdict"] == "pass" and doc["mesh"]["started"] and doc["mesh"]["ended_by"] == "done"
    assert doc["mesh"]["held_s"] < 1 and int(doc["node_ttl"]) <= 2700


def test_a_provider_that_raises_is_an_error_not_a_pass(tmp_path):
    mesh.register("mesh", lambda chunk, clock, work: 1 / 0)
    try:
        doc = mesh.hold("mesh", {}, capped.MeshClock(capped.clamp(20)), tmp_path)
    finally:
        mesh.PROVIDERS.clear()
    assert doc["verdict"] == "error" and "ZeroDivisionError" in doc["failure"]


def test_a_gate_with_no_cards_writes_nothing(tmp_path, monkeypatch):
    from ciris_harness import harness_config as hc
    (tmp_path / "ciris-harness.json").write_text('{"harness": 2, "host": "e"}', encoding="utf-8")
    monkeypatch.chdir(tmp_path)
    hc.use(None)
    try:
        assert mesh.main(["--kind", "gate", "--records", str(tmp_path / "r")]) == 0
    finally:
        hc.use(None)
    assert not list((tmp_path / "r").glob("*.json"))


# ── verdict ──────────────────────────────────────────────────────────────────

def _w(d, name, doc):
    d.mkdir(parents=True, exist_ok=True)
    (d / name).write_text(json.dumps(doc), encoding="utf-8")


@pytest.mark.parametrize("verdicts, want", [
    (["pass", "pass"], "pass"), (["pass", "unimplemented"], "unimplemented"), (["unimplemented", "fail"], "fail"),
    (["fail", "error", "pass"], "error"), ([], "error"),
])
def test_the_worst_of_four_wins_and_nothing_is_an_error(tmp_path, verdicts, want):
    for i, v in enumerate(verdicts):
        _w(tmp_path / f"job{i}", "r.json", {"verdict": v})
    assert vd.merge(tmp_path)["verdict"] == want


def test_a_card_runner_record_and_a_bad_record_are_read(tmp_path):
    _w(tmp_path, "run.json", {"ok": False, "failure": "step 3"})
    assert vd.merge(tmp_path)["verdict"] == "fail"
    _w(tmp_path, "odd.json", {"verdict": "partial"})
    got = vd.merge(tmp_path)
    assert got["verdict"] == "error" and "'partial' is not one of" in got["why"]
    (tmp_path / "broken.json").write_text("{", encoding="utf-8")
    assert any(j["why"].startswith("unreadable") for j in vd.merge(tmp_path)["jobs"])


def test_secrets_are_redacted_by_key_in_the_merged_record(tmp_path):
    _w(tmp_path, "suite.json", {"verdict": "pass", "nodes": [{"name": "a", "token": "eyJsecret", "Bearer": "x"}]})
    out = json.dumps(vd.merge(tmp_path))
    assert "eyJsecret" not in out and '"token": "[redacted]"' in out


def test_the_command_writes_outputs_and_states_mesh_seconds_against_the_cap(tmp_path):
    _w(tmp_path / "r", "mesh-all.json", {"verdict": "pass", "mesh": {"held_s": 61.5, "cap_s": 1200}})
    gho, summ = tmp_path / "o", tmp_path / "s"
    assert vd.main(["--merge", str(tmp_path / "r"), "--out", str(tmp_path / "m.json"), "--github-output", str(gho),
                    "--summary", str(summ)]) == 0
    out = dict(line.split("=", 1) for line in gho.read_text(encoding="utf-8").splitlines())
    assert out["verdict"] == "pass" and out["record"] == "harness-record" and len(out["sha"]) == 64
    assert "mesh held 61.5 s of a 1200 s cap" in summ.read_text(encoding="utf-8")
    _w(tmp_path / "r", "platform-ios.json", {"verdict": "unimplemented", "failure": "H11"})
    assert vd.main(["--merge", str(tmp_path / "r"), "--out", str(tmp_path / "m.json")]) == 1


# ── teardown ─────────────────────────────────────────────────────────────────

@pytest.mark.skipif(not hasattr(os, "killpg"), reason="process groups are POSIX")
def test_teardown_signs_out_stops_groups_and_deletes_only_its_own_homes(tmp_path):
    work = tmp_path / "work"
    stubborn = "import signal, time\nsignal.signal(signal.SIGTERM, signal.SIG_IGN)\ntime.sleep(60)\n"
    p1 = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(60)"], start_new_session=True)
    p2 = subprocess.Popen([sys.executable, "-c", stubborn], start_new_session=True)
    time.sleep(0.3)
    td.register_process(work, os.getpgid(p1.pid))
    td.register_process(work, os.getpgid(p2.pid))
    home, outside = work / "homes" / "a", tmp_path / "elsewhere"
    home.mkdir(parents=True)
    outside.mkdir()
    td.register_home(work, home)
    td.register_home(work, outside)
    td.register_session(work, "http://127.0.0.1:1", "tok")
    seen = []
    out = td.teardown(work, grace=1.0, logout=lambda u, t: seen.append((u, t)) or "HTTP 200", roots=[work])
    assert seen == [("http://127.0.0.1:1", "tok")]
    assert p1.wait(5) is not None and p2.wait(5) is not None
    results = [x["result"] for x in out["processes"]]
    assert results[0] == "SIGTERM" and results[1] == "SIGTERM, SIGKILL after 1 s"
    assert not home.exists() and outside.exists()
    assert out["homes"][1]["result"].startswith("left alone")
    assert json.loads((work / "teardown.json").read_text(encoding="utf-8")) == out


def test_teardown_with_nothing_registered_is_quiet(tmp_path):
    assert td.teardown(tmp_path, roots=[tmp_path]) == {"sessions": [], "processes": [], "homes": []}
