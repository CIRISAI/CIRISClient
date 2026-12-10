"""H11: the platform port with a fake host. The engine owns the order (boot, install, node, launch, health, entry,
then the mode), a failed step stops the leg and still tears down, a step that does not return is a TIMEOUT by name,
the mesh clock starts at the node (bring-up does not count) and the node gets the identity TTL, the record is on
disk while a step runs, and the declaration and suites refuse what is malformed, by name."""

from __future__ import annotations

import json
import os
import sys
import threading
import time
from pathlib import Path

import pytest

from ciris_harness import capped
from ciris_harness import harness_config as hc
from ciris_harness import harness_ports as ports
from ciris_harness import platform_leg as pl


class FakeHost:
    """Says what it was asked, in order. `fail`/`hang`/`unimpl` name a step that raises, sleeps, or is not done."""

    def __init__(self, fail: str = "", hang: str = "", unimpl: str = "", teardown_raises: bool = False,
                 seen: list | None = None):
        self.calls: list[str] = [] if seen is None else seen
        self.fail, self.hang, self.unimpl, self.teardown_raises = fail, hang, unimpl, teardown_raises
        self.clock_at: dict = {}
        self.clock: capped.MeshClock | None = None
        self.node_env: dict = {}
        self.record_during: dict = {}

    def _do(self, name, leg, timeout_s):
        self.calls.append(name)
        if self.clock is not None:
            self.clock_at[name] = self.clock.started
        if name == self.fail:
            raise RuntimeError(f"{name} broke")
        if name == self.unimpl:
            raise pl.StepUnimplemented(f"{name} is not done on {leg.platform}")
        if name == self.hang:
            time.sleep(5)
        return f"{name} ok"

    def boot(self, leg, t): return self._do("boot", leg, t)

    def install(self, leg, t):
        rec = leg.work.parent.parent / "records" / f"platform-{leg.platform}.json"
        if rec.is_file():
            self.record_during = json.loads(rec.read_text(encoding="utf-8"))
        return self._do("install", leg, t)

    def node(self, leg, t):
        self.node_env = dict(leg.node_env)
        leg.node_url = "http://127.0.0.1:4243"
        return self._do("node", leg, t)

    def launch(self, leg, t):
        leg.test_url = "http://127.0.0.1:9091"
        leg.vars["node_binary"] = "/n/ciris-server"
        return self._do("launch", leg, t)

    def health(self, leg, t): return self._do("health", leg, t)
    def entry(self, leg, t): return self._do("entry", leg, t)

    def teardown(self, leg, t):
        self.calls.append("teardown")
        if self.teardown_raises:
            raise OSError("adb is gone")
        return "torn down"


class FakeCommand:
    """The engine's subprocess runner, faked: records each argv; `rcs` maps a substring of the argv to an exit."""

    def __init__(self, rcs: dict | None = None):
        self.argvs: list[list] = []
        self.rcs = rcs or {}

    def __call__(self, argv, cwd, limit, log, env=None):
        self.argvs.append(argv)
        log.parent.mkdir(parents=True, exist_ok=True)
        log.write_text("ran\n", encoding="utf-8")
        for k, rc in self.rcs.items():
            if any(k in str(a) for a in argv):
                return rc, f"{k} said no"
        return 0, ""


def _run(tmp_path, host, req=None, limits=None, command=None, minutes=20):
    clock = capped.MeshClock(capped.clamp(minutes))
    if isinstance(host, FakeHost):
        host.clock = clock
    leg = pl.Leg("android", tmp_path / "work" / "android", tmp_path / "evidence" / "android")
    run = pl.LegRun(host, leg, req or pl.Request(mode="run", target="new_id"), tmp_path / "records", clock,
                    limits=limits, root=tmp_path, command=command or FakeCommand())
    return run, run.run()


FLOWS = {"flows": {"legs": "all", "cmd": "{python} -m testing.gate.run_flows --url {test_url} --platform {kind} "
                                         "--node-binary {node_binary} --report {evidence}/flows.json"}}


def test_the_engine_owns_the_order_and_a_clean_leg_passes(tmp_path):
    host, cmd = FakeHost(), FakeCommand()
    run, doc = _run(tmp_path, host, pl.Request(mode="run", target="new_id", suites=FLOWS), command=cmd)
    assert host.calls == list(pl.STEPS) + ["teardown"]
    assert doc["verdict"] == "pass" and doc["failure"] is None
    first, suite = cmd.argvs
    assert first[1:5] == ["-m", "ciris_harness", "run", "new_id"] and "--test-url" in first
    assert first[first.index("--test-url") + 1] == "http://127.0.0.1:9091" and "--lenient" not in first
    assert first[first.index("--node-url") + 1] == "http://127.0.0.1:4243"
    assert suite[0] == sys.executable and "android" in suite and "/n/ciris-server" in suite
    assert [m["name"] for m in doc["mode"]] == ["first run new_id", "suite flows"]
    assert doc["board"].startswith("android: PASS · boot ") and "suite flows PASS" in doc["board"]
    assert json.loads((tmp_path / "records" / "platform-android.json").read_text(encoding="utf-8")) == doc


def test_a_failing_step_stops_the_leg_and_still_tears_down(tmp_path):
    host, cmd = FakeHost(fail="launch"), FakeCommand()
    _, doc = _run(tmp_path, host, command=cmd)
    assert host.calls == ["boot", "install", "node", "launch", "teardown"]
    assert doc["verdict"] == "fail" and "launch: RuntimeError: launch broke" in doc["failure"]
    assert cmd.argvs == [] and doc["mode"] == []
    assert "launch FAIL" in doc["board"] and doc["teardown"]["outcome"] == "pass"


def test_a_step_that_does_not_return_is_a_timeout_by_name_and_still_tears_down(tmp_path):
    host = FakeHost(hang="health")
    t0 = time.monotonic()
    _, doc = _run(tmp_path, host, limits={"health": 0.3})
    assert time.monotonic() - t0 < 4, "the engine waited for the hung step instead of its limit"
    (health,) = [s for s in doc["steps"] if s["name"] == "health"]
    assert health["outcome"] == "timeout" and health["status"] == "error" and health["limit_s"] == 0.3
    assert "no answer within its limit" in health["detail"]
    assert doc["verdict"] == "error" and host.calls[-1] == "teardown" and "entry" not in host.calls
    assert "health TIMEOUT at 0s" in doc["board"]


def test_an_unimplemented_step_is_unimplemented_never_a_pass(tmp_path):
    _, doc = _run(tmp_path, FakeHost(unimpl="boot"))
    assert doc["verdict"] == "unimplemented" and "boot is not done on android" in doc["failure"]


def test_a_teardown_that_fails_is_said_and_does_not_hide_the_leg(tmp_path):
    _, doc = _run(tmp_path, FakeHost(teardown_raises=True))
    assert doc["verdict"] == "pass" and doc["teardown"]["outcome"] == "fail"
    assert "teardown FAIL" in doc["board"]


def test_the_clock_starts_at_the_node_and_the_node_gets_the_ttl(tmp_path, monkeypatch):
    monkeypatch.delenv(capped.IDENTITY_TTL_ENV, raising=False)
    host = FakeHost()
    _, doc = _run(tmp_path, host, minutes=30)
    assert host.clock_at["boot"] is None and host.clock_at["install"] is None
    assert host.clock_at["node"] is not None
    assert int(host.node_env[capped.IDENTITY_TTL_ENV]) == capped.identity_ttl_s(30) or \
        int(host.node_env[capped.IDENTITY_TTL_ENV]) == capped.identity_ttl_s(30) - 1
    assert doc["mesh"]["started"] and doc["mesh"]["ended_by"] == "done" and doc["mesh"]["cap_s"] == 1800


def test_an_end_already_in_the_job_environment_is_kept(tmp_path, monkeypatch):
    monkeypatch.setenv(capped.IDENTITY_TTL_ENV, "4321")
    host = FakeHost()
    _run(tmp_path, host)
    assert host.node_env == {capped.IDENTITY_TTL_ENV: "4321"}


def test_the_record_names_the_step_it_is_in_while_it_runs(tmp_path):
    host = FakeHost()
    _run(tmp_path, host)
    assert host.record_during["in_step"] == "install" and host.record_during["verdict"] == "error"
    assert "stopped during `install`" in host.record_during["failure"]


def test_the_deadline_tears_the_leg_down(tmp_path):
    host = FakeHost(hang="entry")
    clock = capped.MeshClock(capped.clamp(1))
    host.clock = clock
    leg = pl.Leg("ios", tmp_path / "w", tmp_path / "e")
    run = pl.LegRun(host, leg, pl.Request(), tmp_path / "r", clock, root=tmp_path, command=FakeCommand())
    # a one-minute cap is too long to wait for in a test; the watchdog's callback is what is checked
    run._deadline()
    assert host.calls == ["teardown"] and run.mode[0]["name"] == "deadline"
    run._deadline()
    assert host.calls == ["teardown"], "teardown ran twice"


@pytest.mark.parametrize("req, want", [
    (pl.Request(mode="cover", target="new_id"), "mode `cover` on a platform leg is not wired"),
    (pl.Request(mode="run", target="new_id", model="openrouter:qwen/x"), "a with-AI first run needs the agent"),
    (pl.Request(mode="run", target=""), "needs `target`"),
    (pl.Request(mode="suite"), "declares no suite for this leg"),
])
def test_what_a_leg_cannot_do_is_named(tmp_path, req, want):
    _, doc = _run(tmp_path, FakeHost(), req)
    assert doc["verdict"] in ("unimplemented", "error") and want in doc["failure"]


def test_a_first_run_that_fails_runs_no_suite_and_a_suite_timeout_is_a_timeout(tmp_path):
    _, doc = _run(tmp_path, FakeHost(), pl.Request(mode="run", target="new_id", suites=FLOWS),
                  command=FakeCommand({"ciris_harness": 1}))
    assert doc["verdict"] == "fail" and doc["mode"][1]["detail"].startswith("not run: the first run")
    _, doc = _run(tmp_path, FakeHost(), pl.Request(mode="suite", suites=FLOWS), command=lambda *a, **k: (None, ""))
    assert doc["mode"][0]["outcome"] == "timeout" and doc["verdict"] == "error"
    assert doc["mode"][0]["detail"].startswith("TIMEOUT")


def test_lenient_strictness_is_passed_to_the_first_run(tmp_path):
    cmd = FakeCommand()
    _run(tmp_path, FakeHost(), pl.Request(mode="run", target="new_id", strictness="lenient"), command=cmd)
    assert "--lenient" in cmd.argvs[0]


def test_a_suite_naming_what_the_leg_lacks_is_an_error_by_name(tmp_path):
    bad = {"x": {"legs": ["android"], "cmd": "{python} run.py --peer {peer_binary}"}}
    _, doc = _run(tmp_path, FakeHost(), pl.Request(mode="suite", suites=bad))
    assert doc["verdict"] == "error" and "names {peer_binary}, which this leg does not provide" in doc["failure"]


# ── the declaration and the suites ───────────────────────────────────────────

GOOD = {"harness_legs": 1, "java": "17", "legs": {
    "linux": {"build": "./gradlew x", "cwd": "client"},
    "ios": {"build": None, "why": "the hook builds it"},
    "android": {"build": "./gradlew y", "limits": {"boot": 1500}}}}


def test_a_good_declaration_and_its_limits():
    assert pl.validate_declaration(GOOD) is GOOD
    assert pl.limits_for("android", GOOD)["boot"] == 1500 and pl.limits_for("linux", GOOD)["boot"] == 120
    for kind, lim in pl.LIMITS_S.items():
        assert sum(lim[s] for s in pl.BEFORE_CLOCK) <= capped.BRINGUP_MINUTES * 60, kind
        assert lim[pl.TEARDOWN] <= capped.TEARDOWN_MINUTES * 60, kind
        assert set(lim) == set(pl.STEPS) | {pl.TEARDOWN}, kind


@pytest.mark.parametrize("change, want", [
    ({"harness_legs": 2}, "`harness_legs` is 1"),
    ({"extra": 1}, "unknown key(s) ['extra']"),
    ({"legs": {"plan9": {"build": "x"}}}, "legs.plan9: not a platform"),
    ({"legs": {"ios": {"build": None}}}, "no build, so `why`"),
    ({"legs": {"linux": {"build": "x", "cmd": "y"}}}, "legs.linux: unknown key(s) ['cmd']"),
    ({"legs": {"android": {"build": "x", "limits": {"boot": 99999}}}}, "limits.boot is whole seconds"),
    ({"legs": {"android": {"build": "x", "limits": {"warmup": 5}}}}, "limits.warmup: not a step"),
    ({"legs": {"android": {"build": "x", "limits": {"boot": 2700, "install": 2700}}}}, "bring-up budget"),
])
def test_a_malformed_declaration_is_refused_by_name(change, want):
    with pytest.raises(pl.DeclarationError) as e:
        pl.validate_declaration({**GOOD, **change})
    assert want in str(e.value)


def test_suites_are_chosen_by_leg_and_checked():
    spec = {"suites": {"flows": {"legs": "all", "cmd": "a"}, "phone": {"legs": ["android"], "cmd": "b"},
                       "native": {"cmd": "mesh only"}}}
    assert set(pl.platform_suites(spec, "android")) == {"flows", "phone"}
    assert set(pl.platform_suites(spec, "linux")) == {"flows"}
    with pytest.raises(pl.DeclarationError, match="legs is `all` or a list"):
        pl.platform_suites({"suites": {"x": {"legs": ["plan9"], "cmd": "a"}}}, "linux")
    with pytest.raises(pl.DeclarationError, match=r"unknown key\(s\) \['shell'\]"):
        pl.platform_suites({"suites": {"x": {"legs": "all", "cmd": "a", "shell": True}}}, "linux")


def test_a_command_is_split_before_it_is_filled_and_never_a_shell_line():
    assert pl.expand("{python} -m x --at {work}", {"python": "py", "work": "/a b/c"}) == ["py", "-m", "x", "--at",
                                                                                        "/a b/c"]
    assert pl.expand("echo $(rm -rf /); x", {}) == ["echo", "$(rm", "-rf", "/);", "x"]
    assert pl.expand_env("./gradlew -Pv=${V}", {"V": "0.6.7"}) == ["./gradlew", "-Pv=0.6.7"]
    with pytest.raises(pl.DeclarationError, match=r"names \$\{NOPE\}"):
        pl.expand_env("x ${NOPE}", {})


def test_the_run_s_server_for_the_hook_and_the_build(monkeypatch):
    monkeypatch.setenv("HARNESS_COMPONENTS", json.dumps({"server": {"version": "test-0.6.8-0ea5c5a7"}}))
    assert pl._server_vars() == {"HARNESS_SERVER_VERSION": "test-0.6.8-0ea5c5a7", "HARNESS_SERVER_PYPI": "0.6.8",
                                 "HARNESS_SERVER_CANDIDATE": "true"}
    monkeypatch.setenv("HARNESS_COMPONENTS", json.dumps({"server": {"version": "v0.6.7"}}))
    assert pl._server_vars()["HARNESS_SERVER_PYPI"] == "0.6.7"


# ── the command line, through a registered host ──────────────────────────────

@pytest.fixture()
def consumer(tmp_path, monkeypatch):
    (tmp_path / "legs.yaml").write_text(
        "harness_legs: 1\nlegs:\n  linux: {build: \"" + sys.executable.replace("\\", "/")
        + " -c 'print(1)'\"}\n  ios: {build: null, why: hook}\n", encoding="utf-8")
    (tmp_path / hc.MANIFEST_NAME).write_text(json.dumps({"harness": 2, "host": "T", "platform_legs": "legs.yaml"}),
                                             encoding="utf-8")
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv(capped.DEADLINE_ENV, "20")
    hc.use(None)
    ports.reset()
    yield tmp_path
    hc.use(None)
    ports.reset()


def test_the_cli_runs_a_leg_through_the_registered_host(consumer, monkeypatch):
    seen: list = []
    ports.register("T", platform=lambda p: FakeHost(seen=seen))
    monkeypatch.setattr(pl, "run_command", FakeCommand())
    rc = pl.main(["run", "--leg", json.dumps({"platform": "linux", "mode": "run", "target": "new_id"}),
                  "--records", "records", "--evidence", "ev", "--work", "w"])
    doc = json.loads((consumer / "records" / "platform-linux.json").read_text(encoding="utf-8"))
    assert rc == 0 and seen == list(pl.STEPS) + ["teardown"], (doc["failure"], seen)
    assert doc["verdict"] == "pass"


def test_the_cli_says_unimplemented_for_a_leg_the_consumer_does_not_declare(consumer):
    ports.register("T", platform=lambda p: FakeHost())
    assert pl.main(["run", "--leg", '{"platform": "windows"}', "--records", "r"]) == 0
    doc = json.loads((consumer / "r" / "platform-windows.json").read_text(encoding="utf-8"))
    assert doc["verdict"] == "unimplemented" and "declares no such leg" in doc["failure"]


def test_a_host_without_a_platform_adapter_is_an_error_by_name(consumer):
    ports.register("T")
    assert pl.main(["run", "--leg", '{"platform": "linux"}', "--records", "r"]) == 1
    doc = json.loads((consumer / "r" / "platform-linux.json").read_text(encoding="utf-8"))
    assert doc["verdict"] == "error" and "needs a `platform` adapter" in doc["failure"]


def test_declare_writes_outputs_and_env_and_build_runs_the_declared_command(consumer, monkeypatch):
    monkeypatch.setenv("HARNESS_COMPONENTS", json.dumps({"server": {"version": "v0.6.7"}}))
    out, env = consumer / "out", consumer / "env"
    assert pl.main(["declare", "--platform", "linux", "--github-output", str(out), "--github-env", str(env)]) == 0
    assert "declared=true\n" in out.read_text(encoding="utf-8") and "build=true\n" in out.read_text(encoding="utf-8")
    assert "HARNESS_SERVER_PYPI=0.6.7\n" in env.read_text(encoding="utf-8")
    assert pl.main(["declare", "--platform", "windows", "--github-output", str(out), "--records", "r"]) == 0
    assert json.loads((consumer / "r" / "platform-windows.json").read_text(encoding="utf-8"))["verdict"] == \
        "unimplemented"
    assert pl.main(["build", "--platform", "linux"]) == 0
    assert pl.main(["build", "--platform", "ios"]) == 0


def test_a_failed_build_leaves_a_record_and_teardown_leaves_one_when_nothing_did(consumer):
    (consumer / "legs.yaml").write_text("harness_legs: 1\nlegs:\n  linux: {build: \"" +
                                        sys.executable.replace("\\", "/") + " -c 'raise SystemExit(3)'\"}\n",
                                        encoding="utf-8")
    hc.use(None)
    assert pl.main(["build", "--platform", "linux", "--records", "r"]) == 3
    doc = json.loads((consumer / "r" / "platform-linux.json").read_text(encoding="utf-8"))
    assert doc["verdict"] == "fail" and "the build failed (exit 3)" in doc["failure"]
    ports.register("T", platform=lambda p: FakeHost())
    assert pl.main(["teardown", "--leg", '{"platform": "ios"}', "--records", "r"]) == 0
    doc = json.loads((consumer / "r" / "platform-ios.json").read_text(encoding="utf-8"))
    assert doc["verdict"] == "error" and "the leg never started" in doc["failure"]
    before = (consumer / "r" / "platform-linux.json").read_text(encoding="utf-8")
    pl.main(["teardown", "--leg", '{"platform": "linux"}', "--records", "r"])
    assert (consumer / "r" / "platform-linux.json").read_text(encoding="utf-8") == before


@pytest.mark.skipif(os.name != "posix", reason="process groups are POSIX")
def test_run_command_kills_a_suite_at_its_limit_with_its_children(tmp_path):
    code = "import subprocess, sys, time; subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(60)']); " \
           "print('started', flush=True); time.sleep(60)"
    t0 = time.monotonic()
    rc, tail = pl.run_command([sys.executable, "-c", code], tmp_path, 1.0, tmp_path / "s.log")
    assert rc is None and time.monotonic() - t0 < 30 and "started" in tail


def test_the_engine_never_waits_on_an_abandoned_thread(tmp_path):
    before = threading.active_count()
    outcome, _ = pl.bounded(lambda: time.sleep(2), 0.1)
    assert outcome == "timeout" and threading.active_count() >= before


def test_a_suite_runs_only_when_what_it_needs_passed_and_a_word_list_is_one_argument_each(tmp_path):
    spec = {"suites": {"setup": {"legs": "all", "cmd": "{python} -m tools.qa_runner.modules.web_ui desktop-setup "
                                                      "--model {model}"},
                       "modular": {"legs": "all", "needs": ["setup"],
                                   "cmd": "{python} -m tools.qa_runner {target*} --no-auto-start"}}}
    suites = pl.platform_suites(spec, "linux")
    cmd = FakeCommand()
    _, doc = _run(tmp_path, FakeHost(), pl.Request(mode="suite", target="auth agent system", model="openrouter:q/x",
                                                   suites=suites), command=cmd)
    assert doc["verdict"] == "pass", doc["failure"]
    setup, modular = cmd.argvs
    assert setup[-2:] == ["--model", "openrouter:q/x"]
    assert modular[3:6] == ["auth", "agent", "system"] and modular[-1] == "--no-auto-start"
    cmd = FakeCommand({"desktop-setup": 1})
    _, doc = _run(tmp_path, FakeHost(), pl.Request(mode="suite", target="auth", suites=suites), command=cmd)
    assert len(cmd.argvs) == 1 and doc["mode"][1]["detail"] == "not run: it needs ['setup'], which did not pass"
    with pytest.raises(pl.DeclarationError, match="needs lists suites declared before it"):
        pl.platform_suites({"suites": {"a": {"legs": "all", "cmd": "x", "needs": ["b"]},
                                       "b": {"legs": "all", "cmd": "y"}}}, "linux")
    with pytest.raises(pl.DeclarationError, match=r"names \{modules\*\}"):
        pl.expand("x {modules*}", {})
