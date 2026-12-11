"""H4, the suite port: a consumer's command run against the pinned components inside the capped window, its report
ingested and mapped (requirements §2.6), redacted by key AND by value (CIRISServer#977). A fake suite stands in
for the server's harness/native and the agent's qa_runner; a planted bearer must not reach the record."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import mesh
from ciris_harness import run_record as rr
from ciris_harness import run_spec
from ciris_harness import suite as su
from ciris_harness import verdict as vd

FAKE = Path(__file__).resolve().parent / "fixtures" / "fake_suite.py"
TOKEN = "eyJplanted0123456789"


def suite(fmt="native", extra="", report="{work}/report.json", **kw) -> su.Suite:
    cmd = f"{sys.executable} {FAKE} {{target}} --format {fmt} --report {{work}}/{ {'junit': 'report.xml', 'agent': 'qa_report_1.json'}.get(fmt, 'report.json') } " \
          f"--server {{server_bin}} {{known_red_flag}} {extra}"
    return su.validate("fake", {"cmd": cmd, "report": report if fmt != "junit" else "{work}/report.xml",
                                "format": fmt, **kw})


def values(**kw) -> dict:
    return {"target": "all", "server_bin": "/opt/ciris-server", "known_red_flag": "", **kw}


def go(s, tmp_path, strictness="strict", minutes=20, **kw):
    clock = capped.MeshClock(capped.clamp(minutes))
    r = su.run(s, values(**kw), clock, tmp_path / "w", tmp_path, env={"PATH": "/usr/bin:/bin",
                                                                      "OPENROUTER_API_KEY": "sk-or-secret-123456"},
               strictness=strictness)
    return r, clock


def flat(doc) -> str:
    return json.dumps(doc, default=str)


def test_a_native_pass_is_pass_with_the_ttl_set_and_the_planted_token_redacted(tmp_path):
    r, clock = go(suite(), tmp_path)
    assert r["verdict"] == "pass" and r["native_verdict"] == "PASS" and r["exit"] == 0
    assert clock.started is not None                                   # the clock started with the command
    env = json.loads((tmp_path / "w" / "suites" / "fake" / "env.json").read_text(encoding="utf-8"))
    assert env["ttl"] == str(capped.identity_ttl_s(20)) and env["lo"] == "4600" and env["server"] == "/opt/ciris-server"
    text = flat(r)
    assert TOKEN not in text and "hunter2-long" not in text           # by key, by value, and in the log tail
    assert r["report"]["nodes"]["alice"]["token"] == rr.REDACTED
    assert r["report"]["values"]["note"] == f"the owner session was {rr.REDACTED}"
    assert any("Bearer [redacted]" in line for line in r["log_tail"])


def test_the_planted_token_is_not_in_the_merged_record_either(tmp_path):
    clock = capped.MeshClock(capped.clamp(20))
    rec = {"command": "mesh", "verdict": "pass", "suites": [su.run(suite(), values(), clock, tmp_path / "w", tmp_path)]}
    (tmp_path / "records").mkdir()
    (tmp_path / "records" / "mesh-all.json").write_text(json.dumps(rec), encoding="utf-8")
    assert TOKEN not in flat(vd.merge(tmp_path / "records"))
    # planted red: the same record WITHOUT the suite's redaction leaks, so the check above can fail
    raw = json.loads((tmp_path / "w" / "suites" / "fake" / "report.json").read_text(encoding="utf-8"))
    assert TOKEN in flat(raw)


@pytest.mark.parametrize("verdict, extra, want", [
    ("FAIL", "", "fail"), ("BROKEN", "", "error"), ("CRASH", "--exit 3", "error"),
    ("SKIPPED", "", "unimplemented"), ("WEIRD", "", "error"),
])
def test_native_verdicts_map_as_section_2_6_says(tmp_path, verdict, extra, want):
    r, _ = go(suite(extra=f"--verdict {verdict} {extra}"), tmp_path)
    assert r["verdict"] == want, r["why"]


def test_a_skipped_suite_that_wrote_only_its_verdict_line_is_unimplemented_with_the_reason(tmp_path):
    r, _ = go(suite(extra="--verdict SKIPPED --stdout-verdict"), tmp_path)
    assert (r["verdict"], r["source"]) == ("unimplemented", "stdout") and "no 0.6 wheel" in r["why"]


def test_unrealizable_exit_2_with_no_report_is_an_error(tmp_path):
    r, _ = go(suite(extra="--no-report --exit 2"), tmp_path)
    assert r["verdict"] == "error" and "no report" in r["why"]


def test_a_fixed_known_red_is_a_fail_under_strict_and_listed(tmp_path):
    r, _ = go(suite(extra="--fixed --known-red"), tmp_path)
    assert r["verdict"] == "fail" and "take the known_red mark off" in r["why"]
    assert r["fixed"] == [{"step": "roll:call@after-bob", "issue": "CIRISServer#925"}]
    assert r["known_red"] == [{"step": "contact:fed_id", "issue": "CIRISServer#920"}]
    lenient, _ = go(suite(extra="--fixed"), tmp_path, strictness="lenient")
    assert lenient["verdict"] == "pass"
    assert vd.su.known_red([{"suites": [r]}])["fixed"][0]["issue"] == "CIRISServer#925"


def test_the_known_red_flag_reaches_the_command(tmp_path):
    r, _ = go(suite(), tmp_path, known_red_flag="--include-known-red")
    env = json.loads((tmp_path / "w" / "suites" / "fake" / "env.json").read_text(encoding="utf-8"))
    assert env["include_known_red"] is True and r["verdict"] == "pass"


def test_a_pass_report_with_a_nonzero_exit_is_an_error(tmp_path):
    r, _ = go(suite(extra="--exit 1"), tmp_path)
    assert r["verdict"] == "error" and "exited 1" in r["why"]


@pytest.mark.parametrize("verdict, want, why", [
    ("PASS", "unimplemented", "memory::recall"),          # one SKIP: unimplemented, never a pass
    ("FAIL", "fail", "auth::me"),
    ("CANNOT", "error", "CANNOT CERTIFY"),
])
def test_the_agents_qa_runner_report(tmp_path, verdict, want, why):
    r, _ = go(suite("agent", extra=f"--verdict {verdict}", report="{work}/qa_report_*.json"), tmp_path)
    assert r["verdict"] == want and why in r["why"]
    assert TOKEN not in flat(r) and r["report"]["config"]["api_key"] == rr.REDACTED


def test_junit_and_generic_json(tmp_path):
    r, _ = go(suite("junit"), tmp_path)
    assert r["verdict"] == "unimplemented" and [t["verdict"] for t in r["tests"]] == ["pass", "unimplemented"]
    r, _ = go(suite("junit", extra="--verdict FAIL"), tmp_path)
    assert r["verdict"] == "fail"
    r, _ = go(suite("json"), tmp_path)
    assert r["verdict"] == "pass" and TOKEN not in flat(r)
    r, _ = go(suite("json", extra="--verdict maybe"), tmp_path)
    assert r["verdict"] == "error" and "not known" in flat(r["tests"])


def test_a_report_with_nothing_in_it_fails_loudly():
    assert su.ingest_json({}, 0)["verdict"] == "error"
    assert su.ingest_agent({"results": {}}, 0)["verdict"] == "error"
    assert su.ingest_native(None, "nothing printed", 0, "strict")["verdict"] == "error"


def test_a_suite_still_running_at_the_deadline_is_stopped_and_an_error(tmp_path):
    clock = capped.MeshClock(capped.clamp(1))
    clock.start()
    clock.started -= 58                                                  # two seconds of the minute left
    r = su.run(suite(extra="--sleep 30"), values(), clock, tmp_path / "w", tmp_path)
    assert r["verdict"] == "error" and "still running at the mesh deadline" in r["why"]
    assert r["seconds"] < 20


def test_a_slot_the_run_does_not_have_is_named_and_an_uninstalled_one_is_unimplemented(tmp_path):
    s = su.validate("x", {"cmd": "run {nope}", "report": "r", "format": "json"})
    r, _ = go(s, tmp_path)
    assert r["verdict"] == "error" and "`{nope}` is not a value this run has" in r["why"]
    r, _ = go(suite(), tmp_path, server_bin=su.Unavailable("the server is unimplemented (build:main)"))
    assert r["verdict"] == "unimplemented" and "build:main" in r["why"]


def test_setup_runs_before_the_clock_and_a_failing_setup_is_an_error(tmp_path):
    s = suite(setup=[f"{sys.executable} -c pass"])
    r, clock = go(s, tmp_path)
    assert r["verdict"] == "pass"
    r, clock = go(suite(setup=[f"{sys.executable} -c 'raise SystemExit(4)'"]), tmp_path)
    assert r["verdict"] == "error" and "exited 4" in r["why"] and clock.started is None


@pytest.mark.parametrize("body, want", [
    ({"cmd": "x", "report": "r"}, "`format` is a non-empty string"),
    ({"cmd": "x", "report": "r", "format": "tap"}, "format is one of"),
    ({"cmd": "x", "report": "r", "format": "json", "shell": True}, "unknown member(s) ['shell']"),
    ({"cmd": "x", "report": "r", "format": "json", "ports": [5150, 5160]}, None),
    ({"cmd": "x", "report": "r", "format": "json", "ports": [80, 90]}, "`ports` is [lo, hi]"),
    ({"cmd": "x", "report": "r", "format": "json", "redact": "token"}, "`redact` is a list"),
])
def test_each_refusal_of_a_suite_declaration_is_named(body, want):
    doc = {"harness_run": 1, "run": "x", "suites": {"s": body}}
    if want is None:                                         # valid as a suite, refused by the port plan
        with pytest.raises(run_spec.SpecError, match="the native provider 5100-5299 meets suite s 5150-5160"):
            run_spec.validate(doc)
        return
    with pytest.raises(run_spec.SpecError, match=want.replace("[", r"\[").replace("]", r"\]").replace("(", r"\(")
                       .replace(")", r"\)")):
        run_spec.validate(doc)


def test_the_mesh_job_runs_a_suite_spec_end_to_end(tmp_path, monkeypatch):
    (tmp_path / "runs").mkdir()
    (tmp_path / "runs" / "s.yaml").write_text(
        "harness_run: 1\nrun: s\nsuites:\n  fake:\n"
        f"    cmd: \"{sys.executable} {FAKE} {{target}} --report {{work}}/report.json --server {{server_bin}}\"\n"
        "    report: \"{work}/report.json\"\n    format: native\n", encoding="utf-8")
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv(mesh.LOCAL_SERVER_ENV, sys.executable)          # a local "server": recorded as local
    monkeypatch.setenv(capped.DEADLINE_ENV, "20")
    chunk = {"chunk": "claim", "mode": "suite", "spec": "runs/s.yaml", "target": "claim"}
    rc = mesh.main(["--kind", "mesh", "--chunk", json.dumps(chunk), "--records", str(tmp_path / "rec"),
                    "--work", str(tmp_path / "w")])
    doc = json.loads((tmp_path / "rec" / "mesh-claim.json").read_text(encoding="utf-8"))
    assert rc == 0 and doc["verdict"] == "pass", doc.get("failure")
    assert doc["installed"]["server"]["status"] == "local" and doc["mesh"]["started"]
    assert doc["suites"][0]["suite"] == "fake" and TOKEN not in flat(doc)
    assert any(p.name.endswith("fake.log") for p in (tmp_path / "rec" / "mesh-claim-logs").iterdir())
    assert TOKEN not in "".join(p.read_text(encoding="utf-8") for p in (tmp_path / "rec" / "mesh-claim-logs").iterdir())


def test_a_suites_own_timeout_is_a_timeout_by_name(tmp_path):
    r, _ = go(suite(extra="--sleep 30", timeout_minutes=0.03), tmp_path)
    assert r["verdict"] == "error" and "TIMEOUT, still running after its 0.03 min" in r["why"]


def test_platform_suites_are_the_platform_legs_and_needs_name_earlier_mesh_suites():
    spec = {"suites": {"setup": {"legs": "all", "cmd": "x"},
                       "a": {"cmd": "x", "report": "r", "format": "json"},
                       "b": {"cmd": "x", "report": "r", "format": "json", "needs": ["a"]}}}
    assert [s.name for s in su.from_spec(spec)] == ["a", "b"]
    spec["suites"]["b"]["needs"] = ["setup"]
    with pytest.raises(su.SuiteError, match=r"needs names \['setup'\], not mesh suites declared before it"):
        su.from_spec(spec)
