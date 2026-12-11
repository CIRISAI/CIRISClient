"""H7 + H19 minimal: the native provider boots a topology on loopback (canonical first, a bootstrap per node, a claim
per person, ports from the provider's own range, every home under the work dir), the clock starts at the first
node and every node and identity CLI gets the TTL derived then, the watchdog's teardown stops the process groups
and deletes the homes, the schedule adds, kills and restarts nodes inside the window, and a dial's `platform: api`
devices run on the nodes. A stub stands in for ciris-server (tests/fixtures/stub_server.py); test_native_real.py
runs the same against a real binary when one is named."""

from __future__ import annotations

import json
import os
import signal
import stat
import sys
import time
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import mesh as mj
from ciris_harness import native
from ciris_harness import resolve as r
from ciris_harness import teardown as td

STUB = Path(__file__).resolve().parent / "fixtures" / "stub_server.py"
REPO = Path(__file__).resolve().parents[2]


@pytest.fixture()
def binary(tmp_path) -> str:
    """An executable `ciris-server` that is the stub."""
    p = tmp_path / "bin" / "ciris-server"
    p.parent.mkdir()
    p.write_text(f"#!/bin/sh\nexec {sys.executable} {STUB} \"$@\"\n", encoding="utf-8")
    p.chmod(p.stat().st_mode | stat.S_IXUSR)
    return str(p)


def boots(node: native.NativeNode) -> list:
    return [json.loads(x) for x in (node.home / "boots.jsonl").read_text(encoding="utf-8").splitlines()]


def mk(binary, work, minutes=20, **kw) -> native.NativeMesh:
    clock = capped.MeshClock(capped.clamp(minutes))
    return native.NativeMesh(binary, work, clock, env={"PATH": os.environ["PATH"],
                                                       capped.IDENTITY_TTL_ENV: "99999"}, health_timeout=30, **kw)


def test_a_pair_boots_canonical_first_claims_its_people_and_carries_the_ttl(binary, tmp_path):
    m = mk(binary, tmp_path / "w")
    assert m.clock.started is None
    try:
        m.boot(native.load_topology("pair"))
        assert m.clock.started is not None
        can, alice, bob = m.nodes["canonical"], m.nodes["alice"], m.nodes["bob"]
        assert [e["node"] for e in m.events if e["event"] == "boot"] == ["canonical", "alice", "bob"]
        assert boots(can)[0]["argv"][-2:] == ["--bootstrap", "none"]
        assert boots(alice)[0]["argv"][-1] == can.transport
        assert boots(bob)[0]["argv"][-1] == f"{can.transport},{alice.transport}"
        assert boots(bob)[0]["forwarders"] == f"node-{can.port}"
        for n in m.nodes.values():
            assert native.PROVIDER_PORTS[0] <= n.port <= native.PROVIDER_PORTS[1]
            assert str(n.home).startswith(str(tmp_path / "w"))
            ttl = int(boots(n)[0]["ttl"])
            assert ttl != 99999 and abs(ttl - capped.identity_ttl_s(20)) <= 2      # derived now, not the job's
            assert n.token and n.person == f"person-{n.port}"
            assert abs(int((n.home / "identity" / "ttl").read_text(encoding="utf-8")) - ttl) <= 2  # the CLI too
        state = json.dumps(m.state_doc())
        assert all(n.token not in state for n in m.nodes.values())                # never the token
    finally:
        out = td.teardown(tmp_path / "w", grace=5)
    assert {x["result"] for x in out["sessions"]} == {"HTTP 200"} and len(out["sessions"]) == 3
    assert all(not n.alive() for n in m.nodes.values())
    assert {h["result"] for h in out["homes"]} == {"deleted"} and not any(n.home.exists() for n in m.nodes.values())


def test_the_watchdog_ends_the_mesh_at_the_deadline_through_teardown(binary, tmp_path):
    m = mk(binary, tmp_path / "w", minutes=1)
    m.boot(native.load_topology("pair-direct"))
    m.clock.started -= 57                                            # three seconds of the minute left
    m.clock.watchdog(lambda: td.teardown(tmp_path / "w", grace=5))
    alice = m.nodes["alice"]
    end = time.monotonic() + 20
    while time.monotonic() < end and (alice.alive() or alice.home.exists()):
        time.sleep(0.2)
    assert not alice.alive() and not alice.home.exists()
    assert m.clock.ended_by == "deadline"


def test_a_late_node_waits_for_the_schedule_and_kill_restart_run_in_the_window(binary, tmp_path):
    m = mk(binary, tmp_path / "w")
    t = native.load_topology({"nodes": [{"id": "canonical", "canonical": True}, {"id": "alice"},
                                        {"id": "bob", "late": True}]})
    try:
        m.boot(t)
        assert set(m.nodes) == {"canonical", "alice"}
        sched = native.Scheduler(m, [{"at": "t+1s", "op": "add", "node": "bob"},
                                     {"at": "t+2s", "op": "kill", "node": "alice", "signal": "KILL",
                                      "restart_after_s": 0.5},
                                     {"at": "t+3s", "op": "restart", "node": "canonical"},
                                     {"at": "t+4s", "op": "add", "node": "dave"}])
        sched.start()
        sched.finish(60)
        assert [(x["op"], x["node"], x["ok"]) for x in sched.log] == [
            ("add", "bob", True), ("kill", "alice", True), ("restart", "canonical", True), ("add", "dave", True)]
        assert "SIGKILL" in sched.log[1]["result"] and "restarted" in sched.log[1]["result"]
        assert len(boots(m.nodes["alice"])) == 2 and len(boots(m.nodes["canonical"])) == 2
        assert m.nodes["bob"].token and m.nodes["dave"].dial == [m.nodes["canonical"].transport]
        late_ttl = int(boots(m.nodes["dave"])[0]["ttl"])
        assert late_ttl < int(boots(m.nodes["canonical"])[0]["ttl"])               # a later node lapses no later
        assert all(x["t_s"] >= secs for x, secs in zip(sched.log, (1, 2, 3, 4)))
    finally:
        td.teardown(tmp_path / "w", grace=5)


@pytest.mark.parametrize("op, want", [
    ({"at": "t+1m", "op": "kill", "node": "zed"}, "names 'zed', which is not a node"),
    ({"at": "t+1m", "op": "add", "node": "alice"}, "boots at the start"),
    ({"at": "soon", "op": "restart", "node": "alice"}, "is not t+<n>m"),
    ({"at": "t+1m", "op": "kill", "node": "alice", "signal": "HUP"}, "signal is KILL or TERM"),
    ({"at": "t+1m", "op": "explode", "node": "alice"}, "op is one of"),
    ({"at": "t+1m", "op": "kill", "node": "alice", "hold": 3}, "unknown member(s) ['hold']"),
])
def test_each_schedule_refusal_is_named(op, want):
    bad, _ = native.check_schedule([op], native.load_topology("pair"))
    assert any(want in b for b in bad), bad


def test_ops_this_engine_cannot_do_yet_are_unimplemented_by_name():
    bad, later = native.check_schedule([{"at": "t+1m", "op": "flap", "node": "bob"},
                                        {"at": "after:b.add_device", "op": "add", "node": "c"}],
                                       native.load_topology("pair"))
    assert bad == [] and "link proxy (H8)" in later[0] and "`after:` timing" in later[1]


@pytest.mark.parametrize("t, want", [
    ({"nodes": [{"id": "a", "dial": ["b"]}, {"id": "b"}]}, "boots after it"),
    ({"nodes": [{"id": "a", "canonical": True, "late": True}]}, "never late"),
    ({"nodes": [{"id": "a", "colour": "red"}]}, "unknown keys ['colour']"),
    ({"nodes": [{"id": "A"}]}, "lower-case ids"),
    ("no-such-topology", "no built-in topology"),
])
def test_each_topology_refusal_is_named(t, want):
    with pytest.raises(native.TopologyError, match=want.replace("[", r"\[").replace("]", r"\]")):
        native.load_topology(t)


def test_droppable_and_fold_are_unimplemented_by_name():
    assert native.unimplemented(native.load_topology("pair-hidden-droppable")) == [
        "node bob: droppable: a link the fault schedule can cut needs the link proxy (H8)"]
    assert "fold" in native.unimplemented(native.load_topology("fold-pair"))[0]


def test_the_port_plan_never_meets_a_suite_or_card_reach_and_skips_a_pair_in_use():
    assert native.port_problems({"native": (4600, 4799)}) == []
    assert native.port_problems({"x": (5200, 5400)}) == ["ports: the native provider 5100-5299 meets suite x 5200-5400"]
    with pytest.raises(native.TopologyError, match="meets card_reach"):
        native.PortPlan(4950, 5000)
    plan = native.PortPlan(free=lambda p: p != 5100)
    assert plan.take() == 5102 and plan.take() == 5104


def test_resolve_refuses_a_schedule_on_a_node_the_topology_lacks_and_after_the_deadline(tmp_path):
    (tmp_path / "ciris-harness.json").write_text('{"harness": 2, "host": "CIRISServer"}', encoding="utf-8")
    (tmp_path / "s.yaml").write_text("harness_run: 1\nrun: s\ntopology: pair\nduration_minutes: 10\n"
                                     "schedule: [{at: t+5m, op: kill, node: zed}]\n", encoding="utf-8")
    go = lambda **i: r.resolve(r.inputs_from(json.dumps({"spec": "s.yaml", "server": "none", **i})), tmp_path,
                               env={}, pins={})                                             # noqa: E731
    with pytest.raises(r.ResolveFailure, match="names 'zed', which is not a node"):
        go()
    (tmp_path / "s.yaml").write_text("harness_run: 1\nrun: s\ntopology: pair\nduration_minutes: 10\n"
                                     "schedule: [{at: t+10m, op: kill, node: bob}]\n", encoding="utf-8")
    with pytest.raises(r.ResolveFailure, match=r"falls at or after the mesh deadline \(10 min\)"):
        go()


def test_the_mesh_job_boots_a_topology_runs_its_schedule_and_a_suite_that_reads_the_nodes(binary, tmp_path,
                                                                                            monkeypatch):
    (tmp_path / "reads.py").write_text(
        "import json, sys\nd = json.load(open(sys.argv[1], encoding='utf-8'))\n"
        "json.dump({'tests': [{'name': n, 'status': 'pass' if v['claimed'] else 'fail'} for n, v in d['nodes'].items()]},"
        " open(sys.argv[2], 'w', encoding='utf-8'))\n", encoding="utf-8")
    (tmp_path / "spec.yaml").write_text(
        "harness_run: 1\nrun: smoke\ntopology: pair-direct\nduration_minutes: 5\n"
        "schedule: [{at: t+1s, op: restart, node: bob}]\n"
        "suites:\n  reads:\n"
        f"    cmd: \"{sys.executable} reads.py {{nodes}} {{work}}/r.json\"\n"
        "    report: \"{work}/r.json\"\n    format: json\n", encoding="utf-8")
    env = {"PATH": os.environ["PATH"], mj.LOCAL_SERVER_ENV: binary}
    clock = capped.MeshClock(capped.clamp(5))
    out = mj.native_provider({"mode": "run", "spec": "spec.yaml", "target": ""}, clock, tmp_path / "w",
                             root=tmp_path, env=env)
    assert out["verdict"] == "pass", out.get("failure")
    assert set(out["nodes"]["nodes"]) == {"alice", "bob"} and out["schedule"][0]["ok"]
    assert [t["name"] for t in out["suites"][0]["tests"]] == ["alice", "bob"]
    assert out["installed"]["server"]["status"] == "local"
    ev = tmp_path / "w" / "evidence"
    assert any("node.log" in p.name for p in ev.iterdir())
    assert all("eyJstub" not in p.read_text(encoding="utf-8") for p in ev.iterdir())
    assert "eyJstub" not in json.dumps(out)


def test_the_mesh_job_says_unimplemented_for_a_droppable_topology_and_boots_nothing(binary, tmp_path):
    (tmp_path / "spec.yaml").write_text("harness_run: 1\nrun: x\ntopology: pair-hidden-droppable\n", encoding="utf-8")
    out = mj.native_provider({"mode": "run", "spec": "spec.yaml"}, capped.MeshClock(capped.clamp(5)),
                             tmp_path / "w", root=tmp_path, env={"PATH": os.environ["PATH"],
                                                                 mj.LOCAL_SERVER_ENV: binary})
    assert out["verdict"] == "unimplemented" and "H8" in out["failure"] and "nodes" not in out


def test_a_boot_that_dies_is_an_error_naming_the_node(binary, tmp_path):
    (tmp_path / "spec.yaml").write_text("harness_run: 1\nrun: x\ntopology: pair-direct\n", encoding="utf-8")
    out = mj.native_provider({"mode": "run", "spec": "spec.yaml"}, capped.MeshClock(capped.clamp(5)),
                             tmp_path / "w", root=tmp_path,
                             env={"PATH": os.environ["PATH"], mj.LOCAL_SERVER_ENV: binary, "STUB_EXIT": "3"})
    assert out["verdict"] == "error" and "alice exited 3 during boot" in out["failure"]


def test_a_dial_of_api_devices_runs_on_the_nodes_with_each_owner_session(binary, tmp_path, monkeypatch):
    """The dial is planned from this repository's cards (a real plan); the coordinator is a fake that records the
    executors it was handed, since driving new_id's steps needs the server's route bindings (H9)."""
    if not (REPO / "ciris-harness.json").is_file():
        pytest.skip("needs CIRISClient's cards")
    from ciris_harness import harness_config as hc
    monkeypatch.chdir(REPO)
    hc.use(None)
    seen = {}

    class Coordinator:
        def __init__(self, ex):
            seen["ex"] = ex

        def run(self, steps):
            seen["steps"] = steps

            class Rep:
                ok, failure, steps = True, None, []
            return Rep()
    spec = {"run": "pair_api", "texts": {"username": "qaadmin", "password": "QaAdmin!2345"},
            "devices": {"alice": {"platform": "api", "destination": "new_id", "answers": {"visible": False}},
                        "b": {"platform": "api", "api": "bob", "destination": "new_id", "answers": {"visible": False}}}}
    m = mk(binary, tmp_path / "w")
    try:
        m.boot(native.load_topology("pair-direct"))
        out = mj.run_dial(spec, spec["devices"], m, REPO, "t1", coordinator=Coordinator)
    finally:
        td.teardown(tmp_path / "w", grace=5)
        hc.use(None)
    assert out["verdict"] == "pass" and out["devices"] == {"alice": "alice", "b": "bob"}
    assert seen["ex"]["b"].hosts["node"] == m.nodes["bob"].url and seen["ex"]["b"]._token == m.nodes["bob"].token
    assert len(seen["steps"]) > 0
    bad = mj.run_dial(spec, {"z": {"platform": "api", "api": "zed"}}, m, REPO, "t1", coordinator=Coordinator)
    assert bad["verdict"] == "error" and "name no node" in bad["failure"]
