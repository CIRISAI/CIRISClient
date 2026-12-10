"""H5, `mode: roll`: a from-version lays a home down, the to-version boots the same home, a deny line in its log or
a state check that fails is red, and a side that cannot be installed is unimplemented by name. The stub stands in
for both versions (STUB_VERSION tells them apart); fixtures come from a fake `gh` and a fake fetch."""

from __future__ import annotations

import hashlib
import io
import json
import os
import stat
import subprocess
import sys
import zipfile
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import install as inst
from ciris_harness import mesh as mj
from ciris_harness import resolve as r
from ciris_harness import roll as rl
from ciris_harness import run_spec

STUB = Path(__file__).resolve().parent / "fixtures" / "stub_server.py"
CHECK = """import json, sys
from pathlib import Path
home = Path(sys.argv[1])
if sys.argv[2] == "--emit-baseline":
    print("BASELINE=" + (home / "data.db").read_text(encoding="utf-8"))
    raise SystemExit(0)
boots = [json.loads(x) for x in (home / "boots.jsonl").read_text(encoding="utf-8").splitlines()]
ok = sys.argv[2] == "rows" and [b["version"] for b in boots] == ["0.5.240", "0.6.7"]
print("owner survived" if ok else f"lost: baseline {sys.argv[2]!r}, boots {[b['version'] for b in boots]}")
raise SystemExit(0 if ok else 1)
"""


def stub(tmp_path, name, version) -> str:
    p = tmp_path / "bin" / name
    p.parent.mkdir(exist_ok=True)
    p.write_text(f"#!/bin/sh\nSTUB_VERSION={version} exec {sys.executable} {STUB} \"$@\"\n", encoding="utf-8")
    p.chmod(p.stat().st_mode | stat.S_IXUSR)
    return str(p)


def spec_text(**over) -> str:
    doc = {"harness_run": 1, "run": "longjump", "roll": {
        "component": "server", "from": "pypi:0.5.240",
        "boot": {"cmd": "{bin} --home {home} --listen 127.0.0.1:{port} --bootstrap none",
                 "ready": "compose phase.*serve|listening", "timeout_s": 20},
        "baseline": f"{sys.executable} check.py {{home}} --emit-baseline",
        "check": f"{sys.executable} check.py {{home}} {{baseline}}",
        "deny": ["checksum mismatch", "divergent", "RuntimeError", "Traceback"], **over}}
    return json.dumps(doc)


@pytest.fixture()
def consumer(tmp_path):
    (tmp_path / "check.py").write_text(CHECK, encoding="utf-8")
    return tmp_path


def go(consumer, spec: str, env_extra=None, installer=None, chunk_extra=None):
    (consumer / "roll.yaml").write_text(spec, encoding="utf-8")
    env = {"PATH": os.environ["PATH"], mj.LOCAL_SERVER_ENV: stub(consumer, "to", "0.6.7"),
           mj.LOCAL_FROM_ENV: stub(consumer, "from", "0.5.240"), **(env_extra or {})}
    kw = {"installer": installer} if installer else {}
    clock = capped.MeshClock(capped.clamp(10))
    out = mj.native_provider({"mode": "roll", "spec": "roll.yaml", **(chunk_extra or {})}, clock,
                             consumer / "w", root=consumer, env=env, **kw)
    return out, clock


def test_the_long_jump_passes_when_the_home_survives_and_the_clock_starts_at_the_first_boot(consumer):
    out, clock = go(consumer, spec_text())
    assert out["verdict"] == "pass", out.get("failure")
    sides = [p["side"] for p in out["roll"]["phases"]]
    assert sides == ["from", "baseline", "to", "check"] and out["roll"]["baseline"] == "rows"
    assert clock.started is not None and out["installed"]["from"]["status"] == "local"
    boots = [json.loads(x) for x in (consumer / "w" / "roll" / "home" / "boots.jsonl").read_text(encoding="utf-8").splitlines()]
    assert all(int(b["ttl"]) > 0 for b in boots)                 # both boots carried the identity TTL
    assert "owner survived" in out["roll"]["phases"][-1]["out"]


def test_a_deny_line_in_the_new_versions_log_is_a_fail_naming_it(consumer):
    s = json.loads(spec_text())
    s["roll"]["to_boot"] = {"env": {"STUB_LOG_LINE": "refinery: checksum mismatch for V070"}}
    out, _ = go(consumer, json.dumps(s))
    assert out["verdict"] == "fail" and "deny line: refinery: checksum mismatch for V070" in out["failure"]


def test_a_to_version_that_never_comes_up_is_a_fail(consumer):
    s = json.loads(spec_text())
    s["roll"]["to_boot"] = {"env": {"STUB_NO_READY": "1"}, "ready": "never-printed", "timeout_s": 2}
    out, _ = go(consumer, json.dumps(s))
    assert out["verdict"] == "fail" and "was not ready in 2 s" in out["failure"]


def test_a_state_check_that_fails_is_the_oracle(consumer):
    (consumer / "check.py").write_text(CHECK.replace('["0.5.240", "0.6.7"]', '["0.5.240", "9.9.9"]'),
                                       encoding="utf-8")
    out, _ = go(consumer, spec_text())
    assert out["verdict"] == "fail" and "the state check failed (exit 1)" in out["failure"]


def test_a_from_version_that_cannot_boot_is_an_error_not_a_pass(consumer):
    s = json.loads(spec_text())
    s["roll"]["from_boot"] = {"env": {"STUB_EXIT": "1"}}
    out, _ = go(consumer, json.dumps(s))
    assert out["verdict"] == "error" and "could not lay down a home" in out["failure"]


def test_a_to_version_that_is_a_build_is_unimplemented_by_name(consumer):
    def installer(idents, work, local=None):
        return {"server": inst.Installed("server", inst.UNIMPLEMENTED, note="server build:main needs a build from "
                                         "source"), "agent": inst.Installed("agent", inst.UNUSED)}
    out, _ = go(consumer, spec_text(), installer=installer)
    assert out["verdict"] == "unimplemented" and "needs a build from source" in out["failure"]


def test_without_a_decided_from_version_the_roll_is_an_error(consumer):
    (consumer / "roll.yaml").write_text(spec_text(), encoding="utf-8")
    out = mj.native_provider({"mode": "roll", "spec": "roll.yaml"}, capped.MeshClock(capped.clamp(10)),
                             consumer / "w", root=consumer, env={"PATH": os.environ["PATH"]},
                             installer=lambda i, w, local=None: {})
    assert out["verdict"] == "error" and "did not decide the roll's from-version" in out["failure"]


def _zip(files: dict) -> bytes:
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as z:
        for k, v in files.items():
            z.writestr(k, v)
    return buf.getvalue()


def test_a_fixture_by_url_is_checked_by_sha256(tmp_path):
    data = _zip({"data/agent.db": "x"})
    fx = {"url": "https://h/f.zip", "sha256": hashlib.sha256(data).hexdigest()}
    got = rl.fetch_fixture(fx, tmp_path / "home", tmp_path, fetch=lambda u: data)
    assert got["kind"] == "url" and (tmp_path / "home" / "data" / "agent.db").is_file()
    with pytest.raises(rl.RollError, match="has sha256"):
        rl.fetch_fixture(fx, tmp_path / "h2", tmp_path, fetch=lambda u: b"PK moved")


def test_a_fixture_is_picked_by_the_consumers_script_from_the_artifact_listing(tmp_path):
    calls = []

    def gh(*args, **kw):
        calls.append(args)
        if args[0] == "api":
            page = int(args[1].rsplit("=", 1)[1])
            rows = [{"name": f"upgrade-fixture-2.{page}.0-a-linux", "id": page}]
            return subprocess.CompletedProcess(args, 0, json.dumps(rows), "")
        return subprocess.CompletedProcess(args, 0, "", "")
    pick = tmp_path / "pick.py"
    pick.write_text("import json, sys\nrows = json.load(open(sys.argv[1], encoding='utf-8'))\nprint(sorted(r['name'] for r in rows)[0])\n",
                    encoding="utf-8")
    got = rl.fetch_fixture({"pick": f"{sys.executable} {pick} {{artifacts}}"}, tmp_path / "home", tmp_path,
                           repo="CIRISAI/CIRISAgent", gh=gh, root=tmp_path)
    assert got == {"kind": "artifact", "artifact": "upgrade-fixture-2.1.0-a-linux", "run_id": None}
    assert calls[-1][:2] == ("run", "download") and "upgrade-fixture-2.1.0-a-linux" in calls[-1]
    got = rl.fetch_fixture({"pick": "x"}, tmp_path / "h3", tmp_path, target="777/upgrade-fixture-2.0.0-b", gh=gh)
    assert got == {"kind": "artifact", "artifact": "upgrade-fixture-2.0.0-b", "run_id": "777"}


def test_an_artifact_listing_that_keeps_failing_is_an_error_never_a_shorter_list(tmp_path, monkeypatch):
    monkeypatch.setattr(rl.time, "sleep", lambda s: None)
    gh = lambda *a, **k: subprocess.CompletedProcess(a, 0, '{"truncated', "")                      # noqa: E731
    with pytest.raises(rl.RollError, match=r"page 1\) after 5 attempts"):
        rl.list_artifacts("CIRISAI/CIRISAgent", gh)


@pytest.mark.parametrize("over, want", [
    ({"from": None}, "exactly one of `from`"),
    ({"fixture": {"artifact": "x"}}, "exactly one of `from`"),
    ({"from": "preview-x"}, "is not a form server takes"),
    ({"from": "0.5.240"}, "is not a form server takes"),
    ({"check": None}, "`check` is the oracle"),
    ({"boot": {"cmd": "{bin}"}}, "needs `ready`"),
    ({"deny": ["("]}, "is not a pattern"),
    ({"rollback": True}, "unknown member(s) ['rollback']"),
])
def test_each_roll_refusal_is_named(over, want):
    s = json.loads(spec_text())
    for k, v in over.items():
        if v is None:
            s["roll"].pop(k)
        else:
            s["roll"][k] = v
    with pytest.raises(run_spec.SpecError, match=want.replace("[", r"\[").replace("]", r"\]").replace("(", r"\(")
                       .replace(")", r"\)")):
        run_spec.validate(s)


def test_resolve_decides_the_from_version_once_and_the_target_overrides_it(tmp_path):
    (tmp_path / "ciris-harness.json").write_text('{"harness": 2, "host": "CIRISServer"}', encoding="utf-8")
    (tmp_path / "roll.yaml").write_text(spec_text(), encoding="utf-8")
    from ciris_harness import components as c
    seen = []

    def pypi(name, v):
        seen.append(v)
        return {"info": {"version": v}, "urls": [{"filename": f"ciris_server-{v}-x.whl", "digests": {"sha256": "a" * 64}}]}
    reads = c.Reads(pypi=pypi, is_release=lambda repo, t: True, commit=lambda repo, ref: "f" * 40)
    go = lambda **i: r.resolve(r.inputs_from(json.dumps({"spec": "roll.yaml", "mode": "roll",          # noqa: E731
                                                         "server": "pypi:0.6.7", **i})), tmp_path, env={},
                               reads=reads, pins={})
    out = go()
    assert out["mesh"][0]["roll_from"]["version"] == "0.5.240" and out["mesh"][0]["chunk"] == "all"
    assert go(target="pypi:0.5.234")["mesh"][0]["roll_from"]["version"] == "0.5.234"
    with pytest.raises(r.ResolveFailure, match="the `target` input in roll mode is the from-version"):
        go(target="yesterday")
    (tmp_path / "roll.yaml").write_text('{"harness_run": 1, "run": "x"}', encoding="utf-8")
    with pytest.raises(r.ResolveFailure, match="mode roll needs `roll:`"):
        go()


def test_the_agent_example_resolves_with_no_server_and_its_fixture_named_by_the_target(tmp_path):
    examples = Path(__file__).resolve().parents[1] / "examples"
    (tmp_path / "ciris-harness.json").write_text('{"harness": 2, "host": "CIRISAgent"}', encoding="utf-8")
    (tmp_path / "longjump.yaml").write_text((examples / "agent" / "longjump.yaml").read_text(encoding="utf-8"),
                                            encoding="utf-8")
    out = r.resolve(r.inputs_from(json.dumps({"spec": "longjump.yaml", "mode": "roll", "agent": "none",
                                              "target": "123/upgrade-fixture-2.9.0-x"})), tmp_path, env={}, pins={})
    (chunk,) = out["mesh"]
    assert chunk["target"] == "123/upgrade-fixture-2.9.0-x" and "roll_from" not in chunk
    assert {c["status"] for c in out["components"].values()} == {"unused"} and out["unimplemented"] == []
