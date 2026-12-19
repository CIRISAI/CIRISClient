"""CIRISClient's platform adapter (testing/gate/platform_host.py) behind the harness's port, with no device.

Each step's PLAN is checked (which bringup.py steps it runs, in what order, with what environment), with the plan
runner and the shell faked; then the adapter is driven through the engine itself (ciris_harness.platform_leg), so
the order, the teardown and the record are the engine's and the steps are this repo's. What needs a device (an
emulator that boots, a simulator app that launches, a node binary that serves) is what only a CI run shows.
"""

from __future__ import annotations

import json
import subprocess
from pathlib import Path
from types import SimpleNamespace

import pytest

import testing  # noqa: F401
from ciris_harness import capped
from ciris_harness import platform_leg as pl
from testing.gate import bringup
from testing.gate import platform_host as ph

COMPONENTS = json.dumps({"server": {"version": "v0.6.7"}})


class Plans:
    def __init__(self):
        self.ran: list[tuple[list, dict]] = []

    def __call__(self, plan, timeout=300.0, check=True):
        self.ran.append(([s.name for s in plan.steps], {s.name: s for s in plan.steps}))
        return [(s, 0) for s in plan.steps]


def fake_sh(calls):
    def sh(cmd, **kw):
        calls.append(cmd)
        if cmd[:3] == ["gh", "release", "download"]:
            Path(cmd[cmd.index("-D") + 1], cmd[cmd.index("-p") + 1]).write_bytes(b"tgz")
        if cmd[0] == "tar":
            into = Path(cmd[cmd.index("-C") + 1])
            (into / "ciris-server").write_bytes(b"#!/bin/sh\n")
            (into / "ciris-server.exe").write_bytes(b"MZ")
        return subprocess.CompletedProcess(cmd, 0, stdout="", stderr="")
    return sh


@pytest.fixture()
def env(monkeypatch, tmp_path):
    monkeypatch.setenv("HARNESS_COMPONENTS", COMPONENTS)
    monkeypatch.chdir(tmp_path)
    return tmp_path


def _leg(tmp_path, platform):
    return pl.Leg(platform, tmp_path / "work" / platform, tmp_path / "ev" / platform)


def test_the_emulator_boot_is_a_plan_with_a_pinned_avd_home_and_a_real_boot_check(env):
    plans = Plans()
    host = ph.ClientPlatform("android", run_plan=plans)
    host.boot(_leg(env, "android"), 600)
    (names, steps), = plans.ran
    assert names == ["accept-licenses", "install-image", "create-avd", "start-emulator", "wait-for-device",
                     "await-boot", "no-animations"]
    assert steps["start-emulator"].background and "-no-window" in steps["start-emulator"].cmd
    assert steps["create-avd"].env["ANDROID_AVD_HOME"] == steps["start-emulator"].env["ANDROID_AVD_HOME"]
    assert "sys.boot_completed" in " ".join(steps["await-boot"].cmd)
    assert bringup.ANDROID_IMAGE in steps["install-image"].cmd


def test_android_install_arms_test_mode_and_installs_and_launch_does_the_rest_in_order(env, monkeypatch):
    plans, calls = Plans(), []
    host = ph.ClientPlatform("android", run_plan=plans, sh=fake_sh(calls))
    monkeypatch.setattr(host, "_artifact", lambda: Path("/b/app-debug.apk"))
    monkeypatch.setattr(bringup, "node_claim_pin", lambda url: "FCZX-WTDT")
    leg = _leg(env, "android")
    leg.node_url = "http://127.0.0.1:4243"
    host.install(leg, 300)
    host.launch(leg, 300)
    (install, _), (launch, steps) = plans.ran
    assert install[-1] == "install" and install.index("arm-test-mode") < install.index("install")
    assert launch[0] == "hand-over-claim-pin" and launch.index("reverse-node") < launch.index("launch")
    assert launch[-1] == "await-process" and "FCZX-WTDT" in " ".join(steps["hand-over-claim-pin"].cmd)
    assert leg.test_url == "http://127.0.0.1:19091"
    assert leg.vars["node_binary"].endswith("ciris-server") and leg.vars["client_platform"] == "android"
    gh = next(c for c in calls if c[:3] == ["gh", "release", "download"])
    assert gh[3] == "v0.6.7" and "ciris-server-v0.6.7-x86_64-unknown-linux-gnu.tar.gz" in gh


def test_ios_launch_carries_test_mode_and_the_identity_ttl_into_the_app(env, monkeypatch):
    plans = Plans()
    host = ph.ClientPlatform("ios", run_plan=plans, sh=fake_sh([]))
    app = env / "iosApp.app"
    app.mkdir()
    monkeypatch.setenv(ph.IOS_APP_ENV, str(app))
    monkeypatch.setenv(ph.IOS_UDID_ENV, "UDID-1")
    leg = _leg(env, "ios")
    host.install(leg, 300)
    leg.node_env = {capped.IDENTITY_TTL_ENV: "3900"}
    assert "embeds its own node" in host.node(leg, 60)
    host.launch(leg, 300)
    (install, _), (launch, steps) = plans.ran
    assert install == ["uninstall", "install"]
    assert launch.index("grant-camera") < launch.index("launch")
    env_ = steps["launch"].env
    assert env_["SIMCTL_CHILD_CIRIS_TEST_MODE"] == "true"
    assert env_[f"SIMCTL_CHILD_{capped.IDENTITY_TTL_ENV}"] == "3900"
    assert "UDID-1" in steps["launch"].cmd


def _ios_launched(env, monkeypatch, model: dict) -> tuple:
    plans = Plans()
    host = ph.ClientPlatform("ios", run_plan=plans, sh=fake_sh([]))
    app = env / "iosApp.app"
    app.mkdir(exist_ok=True)
    monkeypatch.setenv(ph.IOS_APP_ENV, str(app))
    leg = _leg(env, "ios")
    leg.model = model
    host.install(leg, 300)
    host.launch(leg, 300)
    return host, leg, plans.ran[-1][1]["launch"].env


def test_a_with_ai_mock_ios_leg_launches_the_agent_on_its_mock_model(env, monkeypatch):
    """`model: mock:llm`: the engine sets leg.model before bring-up, and the app's embedded agent is launched with
    CIRIS_MOCK_LLM=true, which its runtime reads at bootstrap (CIRISAgent bootstrap_helpers.check_mock_llm)."""
    _, _, launch_env = _ios_launched(env, monkeypatch, {"asked": "mock:llm", "provider": "mock", "id": "llm"})
    assert launch_env["SIMCTL_CHILD_CIRIS_MOCK_LLM"] == "true"


def test_a_node_ios_leg_launches_no_mock_model(env, monkeypatch):
    _, _, launch_env = _ios_launched(env, monkeypatch, {})
    assert "SIMCTL_CHILD_CIRIS_MOCK_LLM" not in launch_env


def test_every_leg_has_an_ai_part_and_only_ios_s_is_the_app_s_own_agent():
    """The engine asks `callable(getattr(host, "ai", None))` before bring-up on a with-AI run (a leg without one is
    `unimplemented` by name, ciris_harness.platform_leg.decide_model). iOS hands over the app's embedded agent; every
    other leg the run's agent, which the host starts on the runner (CIRISClient#542)."""
    ios = ph.ClientPlatform("ios")
    assert ios.ai == ios._ai_ios
    for name in ("linux", "macos", "windows", "android"):
        host = ph.ClientPlatform(name)
        assert callable(getattr(host, "ai", None)) and host.ai == host._ai_runner, name


# ── a with-AI leg off iOS: the run's ciris-agent, installed and started on the runner (CIRISClient#542) ────────────

AGENT = {"server": {"version": "v0.7.1"},
         "agent": {"name": "agent", "spec": "pin", "form": "pin", "status": "resolved", "version": "v3.0.11-stable",
                   "source": "latest-release", "detail": {"pypi": "3.0.11", "server": "0.7.1"}}}
MOCK_MODEL = {"asked": "mock:llm", "provider": "mock", "id": "llm", "secret": "", "required": False}


@pytest.fixture()
def ai_env(monkeypatch, tmp_path):
    monkeypatch.setenv("HARNESS_COMPONENTS", json.dumps(AGENT))
    monkeypatch.chdir(tmp_path)
    return tmp_path


def _ai_leg(tmp_path, platform="linux"):
    leg = _leg(tmp_path, platform)
    leg.model = dict(MOCK_MODEL)
    return leg


def test_the_run_s_agent_is_the_one_resolve_recorded_and_none_is_a_failure_by_name():
    assert ph.agent_component({"HARNESS_COMPONENTS": json.dumps(AGENT)}) == {
        "version": "v3.0.11-stable", "pypi": "3.0.11", "server": "0.7.1"}
    unused = {**AGENT, "agent": {"name": "agent", "spec": "none", "form": "none", "status": "unused",
                                 "note": "agent: none (not part of this run)", "detail": {}}}
    for env in ({"HARNESS_COMPONENTS": json.dumps(unused)}, {"HARNESS_COMPONENTS": json.dumps({"server": {}})},
                {"HARNESS_COMPONENTS": "not json"}, {}):
        with pytest.raises(ph.LegFailed, match=r"components: \{agent: pin\}"):
            ph.agent_component(env)


def agent_sh(calls, have=("3.0.11", "0.7.1")):
    """The node download of fake_sh, a venv, a pip install, and the venv's own account of what it holds."""
    base = fake_sh(calls)
    installed = []

    def sh(cmd, **kw):
        if cmd[1:3] == ["-m", "venv"]:
            calls.append(cmd)
            (Path(cmd[3]) / "bin").mkdir(parents=True, exist_ok=True)
            return subprocess.CompletedProcess(cmd, 0, "", "")
        if cmd[1:4] == ["-m", "pip", "install"]:
            calls.append(cmd)
            Path(cmd[0]).write_text("#!/bin/sh\n")
            installed.append(cmd[-1])
            return subprocess.CompletedProcess(cmd, 0, "", "")
        if cmd[1] == "-c" and "importlib.metadata" in cmd[2]:
            calls.append(cmd)
            return subprocess.CompletedProcess(cmd, 0 if installed else 1, " ".join(have) + "\n" if installed else "",
                                               "" if installed else "No module named ciris_agent")
        return base(cmd, **kw)
    return sh


def test_a_with_ai_desktop_leg_installs_the_run_s_agent_into_a_venv_and_a_node_leg_does_not(ai_env):
    calls = []
    host = ph.ClientPlatform("linux", run_plan=Plans(), sh=agent_sh(calls))
    host._artifact = lambda: Path("/b/CIRIS.jar")
    leg = _ai_leg(ai_env)
    said = host.install(leg, 600)
    pip = next(c for c in calls if c[1:4] == ["-m", "pip", "install"])
    assert pip[-1] == "ciris-agent==3.0.11" and pip[0] == str(Path(leg.work) / "agent" / "venv" / "bin" / "python")
    assert leg.info["agent"] == {"version": "v3.0.11-stable", "pypi": "3.0.11", "ciris_server": "0.7.1",
                                 "pinned_server": "0.7.1", "python": pip[0]}
    assert "ciris-agent 3.0.11 with its ciris-server 0.7.1" in said and "two-node peer" not in said
    # the run's server is still downloaded: it is the two-node peer's binary
    assert leg.vars["node_binary"].endswith("ciris-server")
    calls.clear()
    node = ph.ClientPlatform("linux", run_plan=Plans(), sh=agent_sh(calls))
    node._artifact = lambda: Path("/b/CIRIS.jar")
    plain = _leg(ai_env, "linux")
    node.install(plain, 600)
    assert not any("pip" in c for c in calls) and "agent" not in plain.info


def test_an_agent_that_did_not_install_fails_install_by_name(ai_env):
    calls = []
    host = ph.ClientPlatform("linux", run_plan=Plans(), sh=agent_sh(calls, have=("3.0.10", "0.7.1")))
    host._artifact = lambda: Path("/b/CIRIS.jar")
    with pytest.raises(ph.LegFailed, match=r"ciris-agent==3.0.11 and the venv reports \('3.0.10'"):
        host.install(_ai_leg(ai_env), 600)


class FakeAgent:
    """The agent's process, as Popen gives it: alive until told otherwise."""
    pid = 4242

    def __init__(self, argv, stdout=None, stderr=None, env=None, **kw):
        FakeAgent.started = (argv, env, kw)
        self.returncode = None

    def poll(self):
        return self.returncode


def _started_agent(ai_env, monkeypatch, platform="linux", healths=None):
    from testing.gate import node_guard
    healths = list(healths or [{"data": {"initialization_complete": False}},
                               {"data": {"initialization_complete": True, "status": "critical",
                                         "cognitive_state": "SETUP", "version": "3.0.11"}}])
    asked = []

    def read_health(url, timeout=5.0):
        asked.append(url)
        if url.endswith(":8080/v1/system/health"):
            return healths.pop(0) if len(healths) > 1 else healths[0]
        return {"status": "ok", "mesh": "up"}
    monkeypatch.setattr(node_guard, "read_health", read_health)
    monkeypatch.setattr(node_guard, "wait_ports_free", lambda host, ports, timeout: [])
    monkeypatch.setattr(ph.subprocess, "Popen", FakeAgent)
    monkeypatch.setattr(ph.os, "getpgid", lambda pid: pid)
    monkeypatch.setattr(ph.time, "sleep", lambda s: None)
    from ciris_harness import teardown as engine_teardown
    monkeypatch.setattr(engine_teardown, "register_process", lambda *a: None)
    host = ph.ClientPlatform(platform, run_plan=Plans())
    leg = _ai_leg(ai_env, platform)
    leg.node_env = {capped.IDENTITY_TTL_ENV: "3900"}
    python = Path(leg.work) / "agent" / "venv" / "bin" / "python"
    python.parent.mkdir(parents=True)
    python.write_text("#!/bin/sh\n")
    leg.info["agent"] = {"pypi": "3.0.11", "ciris_server": "0.7.1"}
    return host, leg, asked


def test_a_with_ai_leg_s_node_is_the_agent_started_as_the_retired_action_started_it(ai_env, monkeypatch):
    host, leg, asked = _started_agent(ai_env, monkeypatch)
    said = host.node(leg, 420)
    argv, env, kw = FakeAgent.started
    assert argv[1:] == ["-m", "ciris_engine.cli", "--adapter", "api", "--port", "8080", "--mock-llm"]
    assert "--bootstrap" not in argv and not any("ciris-server" in a for a in argv), "no bare node beside it"
    home = Path(leg.work) / "agent-home"
    assert env["CIRIS_HOME"] == str(home) and home.is_dir()
    assert (env["CIRIS_DEVICE_CLASS"], env["CIRIS_TRACE_RUN_KIND"], env["CIRIS_MOCK_LLM"]) == ("laptop", "qa", "true")
    assert env[capped.IDENTITY_TTL_ENV] == "3900" and kw.get("start_new_session") is True
    # ready is initialization_complete (asked until it said so), then its node's /health
    assert asked[:2] == ["http://127.0.0.1:8080/v1/system/health"] * 2 and asked[-1] == "http://127.0.0.1:4243/health"
    assert leg.node_url == "http://127.0.0.1:4243" and (Path(leg.work) / "node.pid").read_text() == "4242"
    assert leg.info["agent"]["health"]["cognitive_state"] == "SETUP" and leg.info["node_reach"] == "canonical"
    assert "ciris-agent 3.0.11 serving" in said and "ciris-server 0.7.1" in said and "--mock-llm" in said


def test_a_with_ai_leg_on_a_provider_s_model_starts_the_agent_without_the_mock(ai_env, monkeypatch):
    host, leg, _ = _started_agent(ai_env, monkeypatch)
    leg.model = {"asked": "openrouter:x/y", "provider": "openrouter", "id": "x/y", "secret": "OPENROUTER_API_KEY"}
    host.node(leg, 420)
    argv, env, _ = FakeAgent.started
    assert "--mock-llm" not in argv and "CIRIS_MOCK_LLM" not in env


def test_a_with_ai_leg_starts_from_a_first_run_or_not_at_all(ai_env, monkeypatch):
    host, leg, _ = _started_agent(ai_env, monkeypatch)
    home = Path(leg.work) / "agent-home"
    home.mkdir(parents=True)
    (home / ".env").write_text("CIRIS_RUN_WITHOUT_AI=true\n")
    FakeAgent.started = None
    with pytest.raises(ph.LegFailed, match="starts the agent on a first run"):
        host.node(leg, 420)
    assert FakeAgent.started is None


def test_an_agent_that_exits_before_it_serves_fails_node_with_its_log(ai_env, monkeypatch):
    host, leg, _ = _started_agent(ai_env, monkeypatch, healths=[None])

    class Dies(FakeAgent):
        def __init__(self, argv, stdout=None, **kw):
            super().__init__(argv, stdout=stdout, **kw)
            stdout.write(b"Edge transport ports are held by another process\n")
            stdout.flush()
            self.returncode = 1
    monkeypatch.setattr(ph.subprocess, "Popen", Dies)
    with pytest.raises(ph.LegFailed, match=r"ciris-agent exited \(1\).*Edge transport ports are held"):
        host.node(leg, 420)


def test_the_agent_s_node_without_a_mesh_fails_node(ai_env, monkeypatch):
    from testing.gate import node_guard
    host, leg, _ = _started_agent(ai_env, monkeypatch)
    ready = {"data": {"initialization_complete": True}}
    monkeypatch.setattr(node_guard, "read_health",
                        lambda url, timeout=5.0: ready if ":8080" in url else {"status": "ok", "mesh": "down"})
    with pytest.raises(ph.LegFailed, match="the agent's node serves without a mesh"):
        host.node(leg, 420)


def test_a_with_ai_desktop_launch_shares_the_agent_s_home_and_a_node_launch_does_not(ai_env):
    for leg, home in ((_ai_leg(ai_env), True), (_leg(ai_env, "linux"), False)):
        plans = Plans()
        host = ph.ClientPlatform("linux", run_plan=plans)
        host.artifact = Path("/b/CIRIS.jar")
        host.launch(leg, 60)
        (_, steps), = plans.ran
        env = steps["launch"].env
        assert env["CIRIS_TEST_MODE"] == "true" and ("CIRIS_HOME" in env) is home
        assert env.get("CIRIS_HOME", str(Path(leg.work) / "agent-home")) == str(Path(leg.work) / "agent-home")


def test_a_with_ai_android_launch_reverses_the_agent_too_and_a_node_launch_does_not(ai_env, monkeypatch):
    monkeypatch.setattr(bringup, "node_claim_pin", lambda url: "FCZX-WTDT")
    for leg, agent in ((_ai_leg(ai_env, "android"), True), (_leg(ai_env, "android"), False)):
        plans = Plans()
        host = ph.ClientPlatform("android", run_plan=plans)
        leg.node_url = "http://127.0.0.1:4243"
        host.launch(leg, 300)
        (names, steps), = plans.ran
        assert ("reverse-agent" in names) is agent
        if agent:
            assert names.index("reverse-node") < names.index("reverse-agent") < names.index("launch")
            assert steps["reverse-agent"].cmd[-3:] == ["reverse", "tcp:8080", "tcp:8080"]


def _answers(monkeypatch, asked):
    class Answer:
        status = 200

        def __enter__(self):
            return self

        def __exit__(self, *a):
            return False

    def urlopen(url, timeout=0):
        asked.append(url)
        return Answer()
    monkeypatch.setattr(ph.urllib.request, "urlopen", urlopen)


@pytest.mark.parametrize("platform", ["linux", "android"])
def test_the_runner_s_ai_part_hands_over_the_agent_the_node_step_started(ai_env, monkeypatch, platform):
    asked = []
    _answers(monkeypatch, asked)
    host, leg = ph.ClientPlatform(platform), _ai_leg(ai_env, platform)
    leg.info["agent"] = {"pypi": "3.0.11"}
    said = host.ai(leg, 30)
    assert leg.agent_url == "http://127.0.0.1:8080" and asked == ["http://127.0.0.1:8080/v1/setup/status"]
    assert leg.info["agent"]["embedded"] is False and leg.info["agent"]["mock_llm"] is True
    assert "ciris-agent 3.0.11 answers" in said and ("adb reverse" in said) is (platform == "android")


def test_entry_tells_the_walk_whether_the_leg_has_an_agent(ai_env, monkeypatch):
    from testing.gate import run_platform
    seen = []

    def walk(drv, rep, shots, platform, args_timeout=120.0, with_ai=False):
        seen.append(with_ai)
        rep.add("entry-screen", True, "'Setup' after 2s")
    monkeypatch.setattr(run_platform, "walk", walk)
    monkeypatch.setattr("testing.gate.platforms.build_platform", lambda args: SimpleNamespace())
    monkeypatch.setattr(ph.ClientPlatform, "_variants", lambda self, drv, leg: "")
    for leg in (_ai_leg(ai_env), _leg(ai_env, "linux")):
        leg.test_url = "http://127.0.0.1:9"
        ph.ClientPlatform("linux").entry(leg, 10)
    assert seen == [True, False]


def test_a_with_ai_linux_leg_runs_through_the_engine_to_the_first_run_with_an_agent(ai_env, monkeypatch):
    """The whole with-AI leg through the engine, the steps faked but `ai`: the model row passes (the host has an `ai`
    part), the `ai` step hands the agent over, and the first run goes in card mode `agent` with the mock's texts and
    the agent's URL. Before CIRISClient#542 this leg stopped at the model row, `unimplemented`."""
    asked, cmds = [], []
    _answers(monkeypatch, asked)
    monkeypatch.delenv("HARNESS_CARD_MODE", raising=False)
    host = ph.ClientPlatform("linux", run_plan=Plans(), sh=agent_sh([]))
    for step in ("boot", "install", "node", "launch", "health", "entry"):
        monkeypatch.setattr(host, step, lambda leg, t, _s=step: f"{_s} faked")

    def command(argv, cwd, limit, log, env_=None):
        cmds.append(argv)
        return 0, ""
    leg = _leg(ai_env, "linux")
    leg.test_url, leg.node_url = "http://127.0.0.1:9091", "http://127.0.0.1:4243"
    run = pl.LegRun(host, leg, pl.Request(mode="run", target="new_id_with_agent", model="mock:llm"),
                    ai_env / "records", capped.MeshClock(capped.clamp(20)), root=ai_env, command=command)
    doc = run.run()
    assert next(m for m in doc["mode"] if m["name"] == "model")["verdict"] == "pass"
    assert [s["name"] for s in doc["steps"]] == list(pl.STEPS) + ["ai"] and doc["steps"][-1]["outcome"] == "pass"
    first = cmds[0]
    assert first[first.index("run") + 1] == "new_id_with_agent" and first[first.index("--mode") + 1] == "agent"
    assert "api_key=mock" in first and first[first.index("--agent-url") + 1] == "http://127.0.0.1:8080"


def test_the_ios_ai_part_hands_over_the_embedded_agent(env, monkeypatch):
    asked = []

    class Answer:
        status = 200

        def __enter__(self):
            return self

        def __exit__(self, *a):
            return False

    def urlopen(url, timeout=0):
        asked.append(url)
        return Answer()
    monkeypatch.setattr(ph.urllib.request, "urlopen", urlopen)
    host, leg = ph.ClientPlatform("ios"), _leg(env, "ios")
    leg.model = {"provider": "mock", "id": "llm"}
    said = host.ai(leg, 30)
    assert leg.agent_url == "http://127.0.0.1:8080" and asked == ["http://127.0.0.1:8080/v1/setup/status"]
    assert "CIRIS_MOCK_LLM=true" in said and leg.info["agent"]["mock_llm"] is True


def test_ios_without_the_hook_s_app_fails_by_name(env, monkeypatch):
    monkeypatch.delenv(ph.IOS_APP_ENV, raising=False)
    with pytest.raises(ph.LegFailed, match="CIRIS_IOS_APP"):
        ph.ClientPlatform("ios", run_plan=Plans(), sh=fake_sh([])).install(_leg(env, "ios"), 60)


@pytest.mark.parametrize("platform, xvfb", [("linux", True), ("macos", False), ("windows", False)])
def test_a_desktop_launch_is_the_jar_in_test_mode_in_the_background(env, platform, xvfb):
    plans = Plans()
    host = ph.ClientPlatform(platform, run_plan=plans)
    host.artifact = Path("/b/CIRIS-1.6.5.jar")
    leg = _leg(env, platform)
    leg.node_env = {capped.IDENTITY_TTL_ENV: "3900"}
    host.launch(leg, 60)
    (names, steps), = plans.ran
    step = steps["launch"]
    assert step.background and step.env["CIRIS_TEST_MODE"] == "true"
    assert (step.cmd[0] == "xvfb-run") is xvfb and "/b/CIRIS-1.6.5.jar" in step.cmd
    assert leg.test_url == f"http://127.0.0.1:{bringup.CLIENT_TEST_PORT}"


def test_no_server_version_is_a_failure_by_name(env, monkeypatch):
    monkeypatch.delenv("HARNESS_COMPONENTS")
    host = ph.ClientPlatform("linux", run_plan=Plans(), sh=fake_sh([]))
    host._artifact = lambda: Path("/b/x.jar")
    with pytest.raises(ph.LegFailed, match="no server version"):
        host.install(_leg(env, "linux"), 60)


def test_a_leg_alone_dials_no_one_and_a_leg_of_a_run_across_runners_starts_as_shipped():
    """`--bootstrap none` keeps a leg that needs no other device off the real network. A leg that is one place of
    a scene or dial across runners has to meet the other runners' nodes, and the canonical is the only place it
    can: it starts as a shipped install does. The leg's place is `cross` in HARNESS_LEG, as resolve writes it."""
    alone = {"HARNESS_LEG": json.dumps({"platform": "linux", "mode": "run", "capture": "clips"})}
    assert ph.node_args("/n/ciris-server", "/w/home", alone) == ["/n/ciris-server", "--home", "/w/home",
                                                                  "--bootstrap", "none"]
    assert ph.node_args("/n/ciris-server", "/w/home", {})[-2:] == ["--bootstrap", "none"]
    cross = {"run": "49-1", "coordinator": "a", "devices": {"a": "linux", "b": "android"}, "device": "b",
             "role": "worker", "mailbox": "artifacts"}
    placed = {"HARNESS_LEG": json.dumps({"platform": "android", "mode": "scene", "cross": cross})}
    assert ph.across_runners(placed) == cross
    assert ph.node_args("/n/ciris-server", "/w/home", placed) == ["/n/ciris-server", "--home", "/w/home"]
    # what is not a place is not read as one: no JSON, a list, an empty `cross`
    for raw in ("not json", "[]", json.dumps({"cross": {}}), json.dumps({"cross": "yes"})):
        assert ph.across_runners({"HARNESS_LEG": raw}) == {}, raw
        assert "--bootstrap" in ph.node_args("/n/ciris-server", "/w/home", {"HARNESS_LEG": raw}), raw


def test_teardown_with_nothing_started_is_quiet_and_can_run_twice(env):
    calls = []
    for p in pl.PLATFORMS:
        host = ph.ClientPlatform(p, run_plan=Plans(), sh=fake_sh(calls))
        out = host.teardown(_leg(env, p), 30)
        assert "node: none started" in out and "two-node peer" in out, out
        assert host.teardown(_leg(env, p), 30)


def test_the_adapter_runs_through_the_engine_in_the_engine_s_order(env, monkeypatch):
    """The whole leg, ios (no host node to start), with the device and the app faked at the plan runner and the
    driver: the engine's order, the mode's first run and suite argv, the record and the teardown."""
    plans, cmds = Plans(), []
    host = ph.ClientPlatform("ios", run_plan=plans, sh=fake_sh([]))
    app = env / "iosApp.app"
    app.mkdir()
    monkeypatch.setenv(ph.IOS_APP_ENV, str(app))
    monkeypatch.setattr(host, "health", lambda leg, t: "answers")
    monkeypatch.setattr(host, "entry", lambda leg, t: "entry 'Setup' after 3s")

    def command(argv, cwd, limit, log, env_=None):
        cmds.append(argv)
        return 0, ""
    leg = _leg(env, "ios")
    spec = {"suites": {"flows": {"legs": "all", "cmd": "{python} -m testing.gate.run_flows --platform "
                                                       "{client_platform} --url {test_url} --node-binary {node_binary}"}}}
    run = pl.LegRun(host, leg, pl.Request(mode="run", target="new_id", suites=pl.platform_suites(spec, "ios")),
                    env / "records", capped.MeshClock(capped.clamp(20)), root=env, command=command)
    doc = run.run()
    assert [s["name"] for s in doc["steps"]] == list(pl.STEPS) and doc["verdict"] == "pass", doc["failure"]
    assert plans.ran[0][0] == ["boot", "wait-for-boot"] and plans.ran[-1][0] == ["terminate"]
    first, suite = cmds
    assert "new_id" in first and suite[suite.index("--platform") + 1] == "ios"
    assert suite[suite.index("--node-binary") + 1].endswith("ciris-server")
    assert doc["info"]["artifact"] == str(app) and doc["board"].startswith("ios: PASS")


def test_a_red_walk_fails_entry_with_each_red_line(env, monkeypatch):
    from testing.gate import run_platform

    def walk(drv, rep, shots, platform, args_timeout=120.0, with_ai=False):
        rep.add("ui-composed", True, "12 element(s)")
        rep.add("entry-screen", False, "still on 'Startup' after 120s")
        rep.add("no-ghosts", False, "stale registry entries: ['x']")
    monkeypatch.setattr(run_platform, "walk", walk)
    monkeypatch.setattr("testing.gate.platforms.build_platform", lambda args: SimpleNamespace())
    leg = _leg(env, "linux")
    leg.test_url = "http://127.0.0.1:9"
    with pytest.raises(ph.LegFailed) as e:
        ph.ClientPlatform("linux").entry(leg, 10)
    assert "FAIL entry-screen: still on 'Startup'" in str(e.value) and "FAIL no-ghosts" in str(e.value)
    assert "OK ui-composed" not in str(e.value) and len(leg.info["walk"]) == 3


def test_the_entry_screens_are_one_set():
    from testing.gate import run_platform
    assert {"Login", "Setup"} <= run_platform.ENTRY_SCREENS


def test_a_release_with_wheels_only_installs_the_wheel(tmp_path, monkeypatch):
    """candidate-0.6.9-c1 shipped one manylinux wheel and no tarball: the leg installs the wheel into a venv."""
    import subprocess
    from types import SimpleNamespace
    from testing.gate import platform_host as ph

    calls = []

    def sh(cmd, **kw):
        calls.append(cmd)
        if cmd[:3] == ["gh", "release", "download"] and cmd[-1] == "--clobber" and cmd[7].endswith(".tar.gz"):
            return subprocess.CompletedProcess(cmd, 1, "", "no assets match the file pattern")
        if cmd[:3] == ["gh", "release", "download"]:
            (tmp_path / "node" / "ciris_server-0.6.9-cp310-abi3-manylinux_2_39_x86_64.whl").write_text("w")
            return subprocess.CompletedProcess(cmd, 0, "", "")
        if "venv" in cmd and cmd[1:3] == ["-m", "venv"]:
            (Path(cmd[3]) / "bin").mkdir(parents=True)
            return subprocess.CompletedProcess(cmd, 0, "", "")
        if "pip" in cmd:
            (Path(cmd[0]).parent / "ciris-server").write_text("#!/bin/sh\n")
            return subprocess.CompletedProcess(cmd, 0, "", "")
        return subprocess.CompletedProcess(cmd, 1, "", "unexpected")

    from pathlib import Path
    monkeypatch.delenv("HARNESS_SERVER_BIN", raising=False)
    monkeypatch.setattr(ph, "_server_tag", lambda env=None: "candidate-0.6.9-c1")
    host = ph.ClientPlatform("linux", sh=sh)
    got = host._download_node(SimpleNamespace(work=str(tmp_path)), 60)
    assert got.name == "ciris-server" and "venv" in str(got)
    assert any("manylinux" in " ".join(c) for c in calls)


# ── the A/B arm's UX variants (CIRIS_VARIANT_*), carried into each app and checked on /state ─────────────────────

def _no_variants(monkeypatch):
    import os
    for k in [k for k in os.environ if k.startswith("CIRIS_VARIANT_")]:
        monkeypatch.delenv(k)


def test_an_arm_b_variant_rides_into_every_platform_s_launch(env, monkeypatch):
    _no_variants(monkeypatch)
    monkeypatch.setenv("CIRIS_VARIANT_DEMO", "on")
    a = bringup.android_plan(Path("/b/app.apk"), ph.ANDROID_PACKAGE, variants=bringup.ux_variants())
    steps = {s.name: s for s in a.steps}
    assert steps["launch"].cmd[-3:] == ["--es", "CIRIS_VARIANT_DEMO", "on"]
    assert "--es CIRIS_VARIANT_DEMO on 2>&1" in steps["await-process"].cmd[-1], "a re-issued start carries it too"
    i = bringup.ios_simulator_plan(Path("/b/iosApp.app"), ph.IOS_BUNDLE, variants=bringup.ux_variants())
    assert {s.name: s for s in i.steps}["launch"].env["SIMCTL_CHILD_CIRIS_VARIANT_DEMO"] == "on"
    plans = Plans()
    host = ph.ClientPlatform("linux", run_plan=plans)
    host.artifact = Path("/b/CIRIS.jar")
    host.launch(_leg(env, "linux"), 60)
    (_, desk), = plans.ran
    assert desk["launch"].env["CIRIS_VARIANT_DEMO"] == "on"


def test_arm_a_carries_no_variant(env, monkeypatch):
    _no_variants(monkeypatch)
    a = bringup.android_plan(Path("/b/app.apk"), ph.ANDROID_PACKAGE, variants=bringup.ux_variants())
    assert "--es" not in {s.name: s for s in a.steps}["launch"].cmd


@pytest.mark.parametrize("pair", [("CIRIS_VARIANT_DEMO", "on; reboot"), ("CIRIS_VARIANT_demo", "on")])
def test_a_variant_the_harness_would_not_emit_never_reaches_a_device_shell(pair):
    with pytest.raises(bringup.CannotRun, match="refusing the variant"):
        bringup.android_plan(Path("/b/app.apk"), ph.ANDROID_PACKAGE, variants=dict([pair]))


class _StateDrv:
    def __init__(self, state):
        self._state = state

    def state(self):
        return self._state


def test_entry_fails_when_the_app_did_not_take_the_variant_it_was_given(env, monkeypatch):
    _no_variants(monkeypatch)
    monkeypatch.setenv("CIRIS_VARIANT_DEMO", "on")
    host, leg = ph.ClientPlatform("linux"), _leg(env, "linux")
    got = host._variants(_StateDrv({"variants": {"CIRIS_VARIANT_DEMO": "on"}}), leg)
    assert got == "; variants CIRIS_VARIANT_DEMO=on"
    assert leg.info["variants"] == {"given": {"CIRIS_VARIANT_DEMO": "on"}, "reported": {"CIRIS_VARIANT_DEMO": "on"}}
    with pytest.raises(ph.LegFailed, match="did not take"):
        host._variants(_StateDrv({"variants": {"CIRIS_VARIANT_DEMO": "control"}}), leg)
    with pytest.raises(ph.LegFailed, match="reports no variants"):
        host._variants(_StateDrv({"screen": "Setup"}), leg)


def test_entry_records_the_control_arm_s_variants_and_asks_nothing_of_it(env, monkeypatch):
    _no_variants(monkeypatch)
    host, leg = ph.ClientPlatform("linux"), _leg(env, "linux")
    assert host._variants(_StateDrv({"variants": {"CIRIS_VARIANT_DEMO": "control"}}), leg) == ""
    assert leg.info["variants"]["reported"] == {"CIRIS_VARIANT_DEMO": "control"}
    assert host._variants(_StateDrv({}), leg) == "", "a build before UxVariants still runs arm A"
