"""H3: the `resolve` job. Choices checked by name (workflow_call has no `choice`), the input count capped at 25,
the spec read, components resolved (faked reads), the cap clamped and said so, a late schedule refused, the
matrices emitted, and every requested feature the engine cannot do yet named `unimplemented`."""

from __future__ import annotations

import json
import subprocess
import urllib.request
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import components as c
from ciris_harness import resolve as r

READS = c.Reads(tags=lambda repo: [("v0.6.7", "bbbb0067")], is_release=lambda repo, t: t == "v0.6.7",
                latest=lambda repo: "v0.6.7", commit=lambda repo, ref: "f" * 40, pypi=lambda n, v: None,
                fetch=lambda u: b"")
PINS = {"server": ("v0.6.7", "bbbb0067")}


@pytest.fixture(autouse=True)
def no_network(monkeypatch):
    def refuse(*a, **k):
        raise AssertionError("a test reached the network")
    monkeypatch.setattr(urllib.request, "urlopen", refuse)
    monkeypatch.setattr(subprocess, "run", refuse)


@pytest.fixture()
def consumer(tmp_path):
    (tmp_path / "runs").mkdir()
    (tmp_path / "ciris-harness.json").write_text(json.dumps({"harness": 2, "host": "CIRISEdge", "runs": "runs"}),
                                                 encoding="utf-8")
    (tmp_path / "runs" / "mesh.yaml").write_text(
        "harness_run: 1\nrun: mesh\nduration_minutes: 30\ncomponents: {server: v0.6.7}\n"
        "devices: {m: {platform: api, display_name: Maya}}\n"
        "suites: {native: {cmd: x, report: r.json, format: native}}\n", encoding="utf-8")
    return tmp_path


def go(consumer, **inputs):
    return r.resolve(r.inputs_from(json.dumps(inputs)), consumer, env={"GITHUB_SHA": "1" * 40}, reads=READS,
                     pins=PINS)


def test_a_nodes_only_run_resolves_and_emits_one_mesh_chunk(consumer):
    out = go(consumer, spec="mesh", target="all")
    assert (out["host"], out["minutes"], out["ttl_s"]) == ("CIRISEdge", 30, (30 + 25) * 60)   # the spec's 30
    assert out["mesh"] == [{"chunk": "all", "mode": "run", "spec": "runs/mesh.yaml", "target": "all",
                            "topology": "", "strictness": "strict", "include_known_red": False, "seed": ""}]
    assert out["platform"] == []
    assert out["components"]["server"]["version"] == "v0.6.7"
    assert out["components"]["client"]["status"] == c.UNUSED                    # no platform: no client read
    assert out["display_names"]["m"]["status"] == "unimplemented"
    assert out["reach"] == "local" and out["unused_spec_keys"] == []


def test_an_input_beats_the_spec_and_above_the_cap_is_clamped_not_refused(consumer):
    out = go(consumer, spec="mesh", duration_minutes=240)
    assert (out["minutes"], out["cap"]["clamped"]) == (60, True)
    assert "clamped to 60" in r.summary(out)


def test_platform_legs_and_the_reach_across_runners(consumer):
    out = go(consumer, platforms="linux ios", client="none")
    assert [leg["runs_on"] for leg in out["platform"]] == ["ubuntu-latest", "macos-15"]
    assert out["mesh"] == [] and out["reach"] == "canonical"
    assert go(consumer, platforms="all", client="none")["platform"][-1]["platform"] == "ios"


def test_plan_and_gate_hold_no_mesh_and_read_no_component(consumer):
    out = go(consumer, mode="plan", server="pin")
    assert out["mesh"] == out["platform"] == [] and {x["status"] for x in out["components"].values()} == {c.UNUSED}


def test_a_requested_feature_the_engine_cannot_do_is_unimplemented_by_name(consumer):
    out = go(consumer, attest=True, faults="flap:b@10", edge="1af9a23")
    joined = "\n".join(out["unimplemented"])
    assert "attest=True: unimplemented (Sigstore provenance over the record is H12)" in joined
    assert "faults='flap:b@10': unimplemented (fault schedules are H8)" in joined
    assert "component edge: edge at a rev needs ciris-server built" in joined
    rec = r.record(out, None, {})
    assert (rec["verdict"], rec["ok"]) == ("unimplemented", False)
    assert r.record(go(consumer), None, {})["verdict"] == "pass"


@pytest.mark.parametrize("inputs, want", [
    ({"mode": "walk"}, "input `mode` is one of"),
    ({"platforms": "linux beos"}, "input `platforms` is none, all, or"),
    ({"platforms": ""}, "input `platforms` is none, all, or"),
    ({"strictness": "loose"}, "input `strictness`"),
    ({"evidence": "everything"}, "input `evidence`"),
    ({"capture": "video"}, "input `capture`"),
    ({"lanes": "0"}, "input `lanes` is <n> or pool:<n>"),
    ({"model": "gpt"}, "input `model` is mock or <provider>:<model id>"),
    ({"reach": "Canonical!"}, "input `reach`"),
    ({"attest": "yes"}, "input `attest` is a boolean"),
    ({"mode": "suite"}, "mode suite needs a run spec"),
])
def test_every_bad_choice_is_named(consumer, inputs, want):
    with pytest.raises(r.ResolveFailure, match=want):
        go(consumer, **inputs)


def test_the_input_count_and_unknown_inputs_are_refused():
    with pytest.raises(r.ResolveFailure, match="26 inputs; workflow_dispatch takes at most 25"):
        r.inputs_from(json.dumps({f"x{i}": 1 for i in range(26)}))
    with pytest.raises(r.ResolveFailure, match=r"unknown input\(s\) \['repeat'\]"):
        r.inputs_from(json.dumps({"repeat": 2}))
    assert len(r.DEFAULTS) <= r.MAX_INPUTS


def test_a_schedule_operation_after_the_deadline_is_refused_in_resolve(consumer):
    (consumer / "runs" / "late.yaml").write_text(
        "harness_run: 1\nrun: late\nduration_minutes: 20\nschedule: [{at: t+25m, op: upgrade}]\n", encoding="utf-8")
    with pytest.raises(r.ResolveFailure, match=r"schedule\[0\] \(upgrade\) at t\+25m falls at or after"):
        go(consumer, spec="late")
    assert go(consumer, spec="late", duration_minutes=30)["minutes"] == 30


def test_the_consumer_is_the_caller_or_the_dispatch_input():
    env = {"GITHUB_REPOSITORY": "CIRISAI/CIRISServer", "GITHUB_SHA": "abc"}
    assert r.consumer(r.inputs_from("{}"), env) == ("CIRISAI/CIRISServer", "abc")
    assert r.consumer(r.inputs_from('{"consumer": "CIRISAI/CIRISEdge@main"}'), env) == ("CIRISAI/CIRISEdge", "main")
    with pytest.raises(r.ResolveFailure, match="is <owner>/<repo>"):
        r.consumer(r.inputs_from('{"consumer": "edge; rm -rf /"}'), env)


def test_the_command_writes_outputs_a_summary_and_a_record(consumer, tmp_path, monkeypatch):
    monkeypatch.setattr(c, "Reads", lambda: READS)
    monkeypatch.setenv("GITHUB_SHA", "1" * 40)
    gho, summ, recs = tmp_path / "o.txt", tmp_path / "s.md", tmp_path / "recs"
    rc = r.main(["--inputs", json.dumps({"spec": "mesh", "duration_minutes": 90}), "--root", str(consumer),
                 "--records", str(recs), "--github-output", str(gho), "--summary", str(summ)])
    assert rc == 0
    out = dict(line.split("=", 1) for line in gho.read_text(encoding="utf-8").splitlines())
    assert (out["minutes"], out["ttl_s"]) == ("60", str(capped.identity_ttl_s(60)))
    assert [(m["chunk"], m["mode"], m["spec"]) for m in json.loads(out["mesh"])] == [("all", "run", "runs/mesh.yaml")]
    assert json.loads(out["components"])["server"]["version"] == "v0.6.7"
    assert "clamped to 60" in summ.read_text(encoding="utf-8")
    assert json.loads((recs / "resolve.json").read_text(encoding="utf-8"))["verdict"] == "pass"


def test_a_refusal_writes_an_error_record_and_fails(consumer, tmp_path):
    recs = tmp_path / "recs"
    assert r.main(["--inputs", json.dumps({"mode": "walk"}), "--root", str(consumer), "--records", str(recs)]) == 1
    doc = json.loads((recs / "resolve.json").read_text(encoding="utf-8"))
    assert doc["verdict"] == "error" and "input `mode`" in doc["failure"]


def test_this_repos_adapters_say_what_pin_means(tmp_path):
    # CIRISClient's own manifest names adapters with pins(); the resolver calls it.
    repo = Path(__file__).resolve().parents[2]
    if not (repo / "testing" / "gate" / "host_adapters.py").is_file():
        pytest.skip("not inside CIRISClient")
    import sys
    sys.path.insert(0, str(repo))
    try:
        from ciris_harness import harness_config as hc
        pins = r.host_pins(hc.HarnessConfig.resolve(manifest=repo / "ciris-harness.json", env={}))
    finally:
        sys.path.remove(str(repo))
    assert set(pins) >= {"server"} and len(pins["server"][1]) == 40
