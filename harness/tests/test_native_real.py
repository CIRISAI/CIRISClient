"""The native provider against a REAL ciris-server, when one is named: `HARNESS_REAL_SERVER_BIN=/path/ciris-server`.
Skipped otherwise (CI has no binary; the stub tests in test_native.py hold the logic). Everything runs under
pytest's temp directory: the homes, the logs, the identities. Nothing outside it is started or written."""

from __future__ import annotations

import json
import os
import signal
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import install as inst
from ciris_harness import native
from ciris_harness import teardown as td

BIN = os.environ.get("HARNESS_REAL_SERVER_BIN", "")
pytestmark = pytest.mark.skipif(not BIN, reason="HARNESS_REAL_SERVER_BIN names no ciris-server")


def test_a_real_pair_boots_claims_restarts_on_its_home_and_tears_down(tmp_path):
    work = tmp_path / "w"
    clock = capped.MeshClock(capped.clamp(10))
    env = {k: v for k, v in os.environ.items() if k != capped.IDENTITY_TTL_ENV}
    m = native.NativeMesh(BIN, work, clock, env=env)
    try:
        m.boot(native.load_topology("pair"))
        can, alice, bob = (m.nodes[n] for n in ("canonical", "alice", "bob"))
        for n in (can, alice, bob):
            st, me = native.http("GET", f"{n.url}/v1/auth/me", n.token)
            assert st == 200 and n.person, (n.name, st, me)
            assert str(n.home).startswith(str(work))
        st, body = native.http("GET", f"{alice.url}/v1/federation/metrics")
        assert st == 200 and (body.get("data") or {}).get("mesh_started") is True
        before = alice.node_code()["key_id"]
        sched = native.Scheduler(m, [{"at": "t+1s", "op": "restart", "node": "alice"},
                                     {"at": "t+2s", "op": "kill", "node": "bob", "signal": "KILL",
                                      "restart_after_s": 1}])
        sched.start()
        sched.finish(300)
        assert all(x["ok"] for x in sched.log), sched.log
        assert alice.node_code()["key_id"] == before                    # the same home, the same node key
        print(json.dumps({"version": inst.version_of(BIN), "nodes": m.state_doc(), "schedule": sched.log,
                          "held_s": clock.held_s()}, indent=1, default=str))
    finally:
        out = td.teardown(work, grace=10)
    assert all(not n.alive() for n in m.nodes.values())
    assert {h["result"] for h in out["homes"]} == {"deleted"}
    assert {s["result"] for s in out["sessions"]} <= {"HTTP 200", "HTTP 204"}, out["sessions"]
