"""The seat_peer_memory case (peer_churn.py, CIRISEdge#1117) on a stub node: a seat whose heap grows per session and
keeps it (fail, naming KiB per peer), one whose heap does not (pass), one with no mallinfo2 (unimplemented, never a
pass), the known-red mark (still red, fixed, a version it does not cover), the second half (returning peers), the
cap refused in `resolve` naming how many peers fit, every settings refusal with its planted red, the loopback guard,
and teardown after a failed run. The stub is tests/fixtures/stub_server.py (STUB_MEM, STUB_NO_ARRIVE)."""

from __future__ import annotations

import json
import os
import stat
import subprocess
import sys
import urllib.request
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import components as c
from ciris_harness import mesh as mj
from ciris_harness import native
from ciris_harness import peer_churn as pc
from ciris_harness import resolve as r
from ciris_harness import run_spec
from ciris_harness import suite as su
from ciris_harness import teardown as td

STUB = Path(__file__).resolve().parent / "fixtures" / "stub_server.py"
SMALL = {"churn": 6, "churn_wave": 3, "settle": 0, "sample_every": 2, "returning": 1, "quiet_s": 0.3,
         "arrive_timeout_s": 10}
MARK = {"case": pc.NAME, "issue": pc.ISSUE, "versions": ["0.6.7"]}


@pytest.fixture()
def binary(tmp_path) -> str:
    p = tmp_path / "bin" / "ciris-server"
    p.parent.mkdir()
    p.write_text(f"#!/bin/sh\nexec {sys.executable} {STUB} \"$@\"\n", encoding="utf-8")
    p.chmod(p.stat().st_mode | stat.S_IXUSR)
    return str(p)


def go(binary, work, mem="flat", known_red=None, include=False, strictness="strict", minutes=10, extra_env=None,
       **kw):
    env = {"PATH": os.environ["PATH"], "STUB_MEM": mem, **(extra_env or {})}
    m = native.NativeMesh(binary, work, capped.MeshClock(capped.clamp(minutes)), env=env, health_timeout=30)
    try:
        return pc.run(pc.settings({**SMALL, **kw}), m, version="0.6.7", known_red=known_red,
                      include_known_red=include, strictness=strictness, os_name="Linux")
    finally:
        m.stop_all()


def test_a_seat_that_keeps_nothing_passes_with_every_reading_in_the_record(binary, tmp_path):
    rec = go(binary, tmp_path / "w")
    assert rec["verdict"] == "pass", rec["why"]
    assert [(x["phase"], x["peers"]) for x in rec["readings"]] == [
        ("baseline", 0), ("progress", 3), ("last", 6), ("settled", 6), ("after_seat_restart", 6)]
    for x in rec["readings"]:
        assert x["at"] and "t_s" in x and x["sessions"]["started"] >= 0 and x["uordblks"] is not None
    assert rec["arrived"] == 6 and rec["memory"]["kept_bytes_per_peer"] == 64
    assert {x["leg"] for x in rec["returning"]} == {"after_settle", "after_seat_restart"}
    assert all(x["ok"] for x in rec["returning"]), rec["returning"]
    assert rec["foreign_addresses"] == [] and rec["version"] == "0.6.7"
    assert set(rec["durations_s"]) >= {"seat_boot", "churn", "settle", "returning", "total"}
    assert "after_seat_drop" in rec["not_covered"] and rec["unimplemented"] == []
    assert not any((tmp_path / "w" / "churn").glob("*/home"))            # every throwaway home is gone
    assert len(list((tmp_path / "w" / "churn").glob("*/node.log"))) == 6  # their logs stay for the record


def test_a_seat_that_keeps_each_session_fails_naming_kib_per_peer(binary, tmp_path):
    rec = go(binary, tmp_path / "w", mem="grow")
    assert rec["verdict"] == "fail"
    m = rec["memory"]
    assert m["kept_bytes"] == 6 * 2_000_000 and m["kept_kb_per_peer"] == round(2_000_000 / 1024, 1)
    assert "KiB of heap per peer that has gone" in rec["why"] and pc.ISSUE in rec["why"]
    assert "while peers came and went" not in rec["why"]                  # 12 MB is under the 48 MiB budget
    rec = go(binary, tmp_path / "w2", mem="grow", connected_heap_mb=5)
    assert "while peers came and went the seat's heap rose" in rec["why"]


def test_no_mallinfo2_is_unimplemented_naming_the_os_never_a_pass_even_when_marked(binary, tmp_path):
    rec = go(binary, tmp_path / "w", mem="none", known_red=[MARK])
    assert rec["verdict"] == "unimplemented"
    assert "no mallinfo2.uordblks on Linux" in rec["why"] and "not gnu" in rec["why"]
    assert rec["known_red"] == [] and rec["fixed"] == []
    assert rec["readings"][0]["ps_rss_kb"] is not None                    # a number for the record, not a verdict


def test_the_known_red_mark_lists_it_still_red_and_turns_fixed_when_it_passes(binary, tmp_path):
    rec = go(binary, tmp_path / "a", mem="grow", known_red=[MARK])
    assert rec["verdict"] == "pass" and rec["memory"]["verdict"] == "fail"
    assert rec["known_red"] == [{"step": pc.STEP, "issue": pc.ISSUE}] and "known red" in rec["why"]
    assert su.known_red([{"scenario": rec}])["still_red"] == [{"suite": pc.NAME, "step": pc.STEP,
                                                                "issue": pc.ISSUE}]
    rec = go(binary, tmp_path / "b", mem="grow", known_red=[MARK], include=True)
    assert rec["verdict"] == "fail" and rec["why"].startswith(f"still red: {pc.ISSUE}")
    rec = go(binary, tmp_path / "c", mem="flat", known_red=[MARK])
    assert rec["verdict"] == "fail" and rec["fixed"] == [{"step": pc.STEP, "issue": pc.ISSUE}]
    assert "take the known_red mark off" in rec["why"]
    assert su.known_red([{"scenario": rec}])["fixed"][0]["issue"] == pc.ISSUE
    rec = go(binary, tmp_path / "d", mem="flat", known_red=[MARK], strictness="report")
    assert rec["verdict"] == "pass" and rec["fixed"]
    # planted: a mark for another version does not apply
    rec = go(binary, tmp_path / "e", mem="grow", known_red=[{**MARK, "versions": ["0.6.8"]}])
    assert rec["verdict"] == "fail" and rec["known_red"] == []


def test_peers_that_never_arrive_are_an_error_and_teardown_still_clears_the_run(binary, tmp_path):
    work = tmp_path / "w"
    rec = go(binary, work, extra_env={"STUB_NO_ARRIVE": "1"}, arrive_timeout_s=1, returning=0)
    assert rec["verdict"] == "error" and "only 0 of 6 throwaway peers arrived" in rec["why"]
    assert all("known to the seat" in e for e in rec["errors"])
    out = td.teardown(work, grace=5)
    assert out["homes"] and {h["result"] for h in out["homes"]} == {"deleted"}
    assert not any(td._alive(p["pgid"]) for p in out["processes"])  # noqa: SLF001
    assert not (work / "nodes" / "seat" / "home").exists()


def test_a_returning_peer_that_does_not_sync_again_fails_the_case(binary, tmp_path, monkeypatch):
    calls = {"n": 0}
    real = pc.Churn.wait_quiet

    def never(self, n):
        calls["n"] += 1
        raise native.NativeError(f"timed out after 1s waiting for {n.name} in session with the seat and quiet")
    monkeypatch.setattr(pc.Churn, "wait_quiet", never)
    rec = go(binary, tmp_path / "w")
    assert rec["verdict"] == "fail" and "returning peer(s) not synced again" in rec["why"] and calls["n"] == 2
    monkeypatch.setattr(pc.Churn, "wait_quiet", real)


def test_a_seat_that_cannot_restart_fails_its_leg_and_keeps_every_reading(binary, tmp_path, monkeypatch):
    """Found on macOS 0.6.7 at 200 peers: the restarted seat could not unseal its signer (OSStatus -60008). The
    readings taken before must survive in the record."""
    real = native.NativeNode.start

    def start(self, env, state, health_timeout=native.HEALTH_TIMEOUT_S):
        if self.name == "seat" and self.starts:
            raise native.NativeError("seat exited 1 during boot; tail:\nINFO boot\nRuntimeError: ECIES decryption "
                                     "failed (OSStatus error -60008)")
        return real(self, env, state, health_timeout)
    monkeypatch.setattr(native.NativeNode, "start", start)
    rec = go(binary, tmp_path / "w", mem="grow")
    assert [x["phase"] for x in rec["readings"]][-1] == "settled" and rec["memory"]["verdict"] == "fail"
    bad = [x for x in rec["returning"] if not x["ok"]]
    assert bad[0]["peer"] == "seat" and "-60008" in bad[0]["error"]


def test_asking_for_the_forced_drop_is_unimplemented_by_name(binary, tmp_path):
    rec = go(binary, tmp_path / "w", return_after_drop=True)
    assert rec["verdict"] == "unimplemented" and "no node route forces the drop" in rec["why"]


# ── refusals, each with its planted red ──────────────────────────────────────

@pytest.mark.parametrize("doc,says", [
    ({"churn": 0}, "scenario.churn is 1 to"),
    ({"churn": 10, "returning": 11}, "scenario.returning is 0 to 10"),
    ({"churn_wave": 0}, "scenario.churn_wave is 1 to 32"),
    ({"settle": -1}, "scenario.settle is a number of 0 or more"),
    ({"churn": "200"}, "scenario.churn is a whole number"),
    ({"peers": 200}, "unknown member(s) ['peers']"),
    ({"name": "seat_churn"}, "one built-in scenario"),
    ({"return_after_drop": "yes"}, "return_after_drop is a boolean"),
])
def test_each_settings_refusal_names_the_member(doc, says):
    with pytest.raises(pc.ChurnError, match=None) as e:
        pc.settings(doc)
    assert says in str(e.value)
    assert pc.settings({})["churn"] == 200                               # the unplanted settings pass


def test_a_spec_with_a_bad_scenario_or_known_red_is_refused_by_name():
    base = {"harness_run": 1, "run": "x"}
    run_spec.validate({**base, "scenario": {"churn": 20}, "known_red": [MARK]})
    with pytest.raises(run_spec.SpecError, match="scenario: unknown member"):
        run_spec.validate({**base, "scenario": {"nope": 1}})
    with pytest.raises(run_spec.SpecError, match="names no issue"):
        run_spec.validate({**base, "known_red": [{"case": pc.NAME}]})
    with pytest.raises(run_spec.SpecError, match="takes no `topology`"):
        run_spec.validate({**base, "scenario": {}, "topology": "pair"})


def test_known_red_marks_come_from_the_spec_its_file_and_the_manifests_file(tmp_path):
    (tmp_path / "k.yaml").write_text(f"- {{case: {pc.NAME}, issue: 'A#1'}}\n- {{case: other, issue: 'B#2'}}\n",
                                     encoding="utf-8")
    (tmp_path / "m.yaml").write_text(f"known_red: [{{case: {pc.NAME}, issue: 'C#3', versions: ['0.6.7']}}]\n",
                                     encoding="utf-8")
    got = pc.known_red_entries({"known_red": "k.yaml"}, tmp_path / "m.yaml", tmp_path)
    assert [e["issue"] for e in got] == ["A#1", "C#3"]
    assert pc.mark_for(got[1:], "0.6.8") is None and pc.mark_for(got, "0.6.8")["issue"] == "A#1"
    with pytest.raises(pc.ChurnError, match="versions is a list"):
        pc.known_red_entries({"known_red": [{"case": pc.NAME, "issue": "x", "versions": "0.6.7"}]})


def test_the_loopback_guard_refuses_a_peer_that_would_dial_anything_but_the_seat(binary, tmp_path):
    m = native.NativeMesh(binary, tmp_path / "w", capped.MeshClock(capped.clamp(5)), env={"PATH": os.environ["PATH"]})
    seat = native.NativeNode("seat", binary, tmp_path / "h", 5100, tmp_path / "l", canonical=True, node_key_id="k")
    ch = pc.Churn(m, seat, pc.settings(SMALL))
    good = native.NativeNode("p", binary, tmp_path / "p", 5102, tmp_path / "pl", dial=[seat.transport])
    ch._guard(good)  # noqa: SLF001
    for dial in (["203.0.113.5:4242"], [seat.transport, "127.0.0.1:9"], []):
        bad = native.NativeNode("p", binary, tmp_path / "p", 5102, tmp_path / "pl", dial=dial)
        with pytest.raises(native.NativeError, match="bootstrapped only to the seat"):
            ch._guard(bad)  # noqa: SLF001
    hidden = native.NativeNode("p", binary, tmp_path / "p", 5102, tmp_path / "pl", dial=[seat.transport], hidden=True)
    with pytest.raises(native.NativeError):
        ch._guard(hidden)  # noqa: SLF001


def test_a_log_naming_a_non_loopback_address_is_found(tmp_path):
    a = tmp_path / "a" / "node.log"
    a.parent.mkdir()
    a.write_text("listen 127.0.0.1:5100\nconfig listen 0.0.0.0:4242\nAccepted tcp_server/127.0.0.1:61008\n"
                 "GET http://127.0.0.1:5101/health\n", encoding="utf-8")
    assert pc.foreign_addresses([a]) == []
    a.write_text(a.read_text(encoding="utf-8") + "dialing 203.0.113.5:4242\nfetch https://seat.example.org/x\n",
                 encoding="utf-8")
    got = {x["address"] for x in pc.foreign_addresses([a])}
    assert got == {"203.0.113.5:4242", "https://seat.example.org"}


# ── the cap, in resolve ──────────────────────────────────────────────────────

READS = c.Reads(tags=lambda repo: [("v0.6.7", "bbbb0067")], is_release=lambda repo, t: t == "v0.6.7",
                latest=lambda repo: "v0.6.7", commit=lambda repo, ref: "f" * 40, pypi=lambda n, v: None,
                fetch=lambda u: b"")


@pytest.fixture()
def consumer(tmp_path, monkeypatch):
    def refuse(*a, **k):
        raise AssertionError("a test reached the network")
    monkeypatch.setattr(urllib.request, "urlopen", refuse)
    monkeypatch.setattr(subprocess, "run", refuse)
    (tmp_path / "runs").mkdir()
    (tmp_path / "ciris-harness.json").write_text(json.dumps({"harness": 2, "host": "CIRISServer", "runs": "runs"}),
                                                 encoding="utf-8")
    return tmp_path


def resolve(consumer, churn=None, **inputs):
    if churn is not None:
        (consumer / "runs" / "spm.yaml").write_text(
            f"harness_run: 1\nrun: spm\ncomponents: {{server: v0.6.7}}\nscenario: {{churn: {churn}}}\n",
            encoding="utf-8")
        inputs.setdefault("spec", "spm")
    return r.resolve(r.inputs_from(json.dumps(inputs)), consumer, env={"GITHUB_SHA": "1" * 40}, reads=READS,
                     pins={"server": ("v0.6.7", "bbbb0067")})


def test_the_target_alone_asks_for_the_case_with_its_defaults_and_says_what_fits(consumer):
    out = resolve(consumer, target=pc.NAME, mode="run")
    assert out["case"] == {"name": pc.NAME, "churn": 200, "churn_wave": 8, "estimate_s": 560.0,
                           "max_churn_in_cap": 840}
    assert out["mesh"][0]["target"] == pc.NAME
    assert "at most 840 peers fit the cap" in r.summary(out)


def test_a_churn_that_cannot_fit_the_cap_is_refused_in_resolve_naming_what_fits(consumer):
    assert resolve(consumer, churn=840)["case"]["churn"] == 840            # the unplanted: it fits
    with pytest.raises(r.ResolveFailure, match="at most 840 peers fit"):
        resolve(consumer, churn=841)
    with pytest.raises(r.ResolveFailure, match="held at most 20 min"):
        resolve(consumer, churn=5000)
    assert resolve(consumer, churn=2000, duration_minutes=60)["case"]["max_churn_in_cap"] == 3240
    with pytest.raises(r.ResolveFailure, match="takes no topology"):
        resolve(consumer, target=pc.NAME, topology="pair")


def test_the_mesh_job_runs_the_case_from_a_spec_and_the_verdict_job_lists_it_known_red(binary, tmp_path):
    (tmp_path / "spec.yaml").write_text(
        "harness_run: 1\nrun: spm\nduration_minutes: 5\n"
        "scenario: {churn: 4, churn_wave: 2, settle: 0, returning: 0, sample_every: 2}\n"
        f"known_red: [{{case: {pc.NAME}, issue: '{pc.ISSUE}', versions: ['0.6.7']}}]\n", encoding="utf-8")
    env = {"PATH": os.environ["PATH"], mj.LOCAL_SERVER_ENV: binary, "STUB_MEM": "grow"}
    out = mj.native_provider({"mode": "run", "spec": "spec.yaml", "target": ""}, capped.MeshClock(capped.clamp(5)),
                             tmp_path / "w", root=tmp_path, env=env)
    assert out["verdict"] == "pass", out.get("failure")
    assert out["scenario"]["known_red"] == [{"step": pc.STEP, "issue": pc.ISSUE}]
    assert "eyJstub" not in json.dumps(out)
    assert su.known_red([out])["still_red"][0]["issue"] == pc.ISSUE
    td.teardown(tmp_path / "w", grace=5)
