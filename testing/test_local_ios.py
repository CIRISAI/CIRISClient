"""The local iOS leg (testing/gate/local_ios.py), with no simulator: its arguments, what it exports to the engine,
and that it still finds the CI action's steps by name (a renamed step must stop it, not be skipped)."""

from __future__ import annotations

import json
import subprocess
import sys
import time
from pathlib import Path

import pytest

from testing.gate import local_ios as L


def test_defaults():
    a = L.parse_args(["capture_all"], env={"TMPDIR": "/tmp/x"})
    assert a.spec == "capture_all" and a.server == "pin" and a.capture == "none"
    assert a.simulator == "CIRIS-gate-iPhone" and not a.keep_simulator and a.variant == []
    assert a.cache == Path("/tmp/x/ciris-local-ios").resolve()
    assert a.duration_minutes is None and a.strictness == "strict"


def test_all_arguments():
    a = L.parse_args(["ux_after_chat", "--server", "v0.6.13", "--capture", "clips", "--simulator", "iPhone 17",
                      "--variant", "CIRIS_VARIANT_DEMO=on", "--keep-simulator", "--cache", "/tmp/c"])
    assert (a.server, a.capture, a.simulator, a.keep_simulator) == ("v0.6.13", "clips", "iPhone 17", True)
    assert L.variants(a) == {"CIRIS_VARIANT_DEMO": "on"}


@pytest.mark.parametrize("argv", [
    [],                                                                 # no spec and not --build-only
    ["capture_all", "--capture", "video"],                              # not a capture mode
    ["capture_all", "--variant", "DEMO=on"],                 # not CIRIS_VARIANT_*
    ["capture_all", "--variant", "CIRIS_VARIANT_DEMO=a b"],            # a value the harness never emits
    ["capture_all", "--variant", "CIRIS_VARIANT_X=1", "--variant", "CIRIS_VARIANT_X=2"],   # one name twice
    ["capture_all", "--cache", str(L.ROOT / "build-cache")],            # the cache inside the repository
    ["ux_after_chat", "--model", "anthropic:claude"],                  # no real provider's key on a local leg
])
def test_refused(argv):
    with pytest.raises(SystemExit):
        L.parse_args(argv)


def test_build_only_needs_no_spec():
    assert L.parse_args(["--build-only"]).build_only


def test_resolve_inputs_are_the_callers():
    """The inputs harness-five-platform.yml passes the reusable workflow, for one iOS leg."""
    a = L.parse_args(["capture_all", "--server", "v0.6.13", "--capture", "clips",
                      "--variant", "CIRIS_VARIANT_DEMO=on"])
    i = L.resolve_inputs(a)
    assert i == {"spec": "capture_all", "mode": "run", "target": "new_id", "platforms": "ios", "server": "v0.6.13",
                 "client": "pin", "agent": "none", "model": "mock", "strictness": "strict", "capture": "clips"}
    assert "duration_minutes" not in i             # the spec's own, as the CI dispatches of these specs ran
    assert L.resolve_inputs(L.parse_args(["capture_all", "--duration-minutes", "30"]))["duration_minutes"] == 30
    assert "ab_variant" not in i                   # a local leg is one arm; it carries its variant itself


def test_exported_variables():
    """What the platform job's environment holds when `platform run` starts: the job's own, `declare`'s and the
    setup hook's, with the names platform_host.py and capture_parts.py read."""
    a = L.parse_args(["capture_all", "--capture", "clips", "--variant", "CIRIS_VARIANT_DEMO=on"])
    resolved_leg = {"capture": "clips", "mode": "run", "name": "ios", "platform": "ios", "runs_on": "macos-15",
                    "target": "new_id"}
    leg = L.leg_chunk(resolved_leg, a)
    assert leg["variant"] == {"CIRIS_VARIANT_DEMO": "on"} and "variant" not in resolved_leg
    assert leg["runs_on"] == "local" and resolved_leg["runs_on"] == "macos-15"   # never a runner it did not run on
    comps = json.dumps({"server": {"version": "v0.6.13"}})
    env = L.leg_env(outputs={"minutes": "20", "ttl_s": "2700", "components": comps}, leg=leg,
                    declared={"HARNESS_SERVER_VERSION": "v0.6.13", "HARNESS_SERVER_PYPI": "0.6.13",
                              "HARNESS_SERVER_CANDIDATE": "false"},
                    app={"app": Path("/c/stage/dd/iosApp.app"), "udid": "UDID-1", "embedded": "0.6.12"},
                    args=a, ffmpeg="/f/ffmpeg", capture_dir=Path("/o/capture"), gh_token="t")
    from testing.gate import platform_host as ph
    assert env[ph.IOS_APP_ENV] == "/c/stage/dd/iosApp.app"
    assert env[ph.IOS_UDID_ENV] == "UDID-1" and env[ph.IOS_EMBEDDED_ENV] == "0.6.12"
    assert env["CIRIS_FFMPEG"] == env["HARNESS_FFMPEG"] == "/f/ffmpeg"
    assert env["HARNESS_COMPONENTS"] == comps and json.loads(env["HARNESS_LEG"]) == leg
    assert (env["HARNESS_MESH_MINUTES"], env["CIRIS_NODE_IDENTITY_TTL_S"]) == ("20", "2700")
    assert env["HARNESS_PLATFORM"] == "ios" and env["HARNESS_SPEC"] == "capture_all"
    assert env["HARNESS_MODEL"] == "mock" and env["CIRIS_TRACE_RUN_KIND"] == "qa"
    assert env["HARNESS_SERVER_VERSION"] == "v0.6.13" and env["HARNESS_CAPTURE_DIR"] == "/o/capture"
    assert env["CIRIS_VARIANT_DEMO"] == "on" and env["PYTHONPATH"] == str(L.ROOT)
    from testing.gate import bringup
    assert bringup.ux_variants(env) == {"CIRIS_VARIANT_DEMO": "on"}


def test_no_ffmpeg_on_a_leg_that_does_not_film():
    a = L.parse_args(["capture_all"])
    assert L.ffmpeg_for(a.capture) == ""
    env = L.leg_env(outputs={"minutes": "20", "ttl_s": "2700", "components": "{}"}, leg={}, declared={},
                    app={"app": "/a", "udid": "u", "embedded": "0.6.12"}, args=a, ffmpeg="",
                    capture_dir=Path("/c"), gh_token="t")
    assert "CIRIS_FFMPEG" not in env and "HARNESS_FFMPEG" not in env


def test_the_action_still_has_the_steps_this_runs():
    steps = L.action_steps(L.ACTION.read_text(encoding="utf-8"))
    L.needed_steps(steps)
    for name in (L.STEP_SUBSTRATE, L.STEP_NATIVES, L.STEP_PREBUILT, L.STEP_BUILD):
        assert steps[name]["run"].strip(), name
        known = L.expressions(gh_token="t", server="v0.6.13", simfw_hit=True)
        L.expand(steps[name]["run"], known)                      # every expression it uses is answered here
        for v in steps[name]["env"].values():
            L.expand(v, known)
    assert "xcodebuild" in steps[L.STEP_BUILD]["run"] and "linkDebugFrameworkIosSimulatorArm64" in steps[L.STEP_BUILD]["run"]


def test_a_renamed_step_stops_the_build():
    text = L.ACTION.read_text(encoding="utf-8").replace(f"name: {L.STEP_BUILD}", "name: Build it")
    with pytest.raises(L.LocalIosError, match="no step named"):
        L.needed_steps(L.action_steps(text))


def test_an_unknown_expression_stops_the_build():
    with pytest.raises(L.LocalIosError, match="does not know"):
        L.expand("echo ${{ secrets.X }}", L.expressions(gh_token="t", server="s", simfw_hit=False))


def test_find_simulator():
    listing = {"devices": {"com.apple.CoreSimulator.SimRuntime.iOS-26-4": [
        {"name": "CIRIS-gate-iPhone", "udid": "A", "isAvailable": True},
        {"name": "iPhone 17", "udid": "B", "isAvailable": True}]}}
    assert L.find_simulator("CIRIS-gate-iPhone", listing)["udid"] == "A"
    assert L.find_simulator("B", listing)["name"] == "iPhone 17"
    with pytest.raises(L.LocalIosError, match="no available simulator"):
        L.find_simulator("iPhone 99", listing)


LOCKF = Path("/usr/bin/lockf")


def _free(lock: Path) -> bool:
    """Whether another process could take [lock] now, as `flock` sees it."""
    return subprocess.run([sys.executable, "-c", "import fcntl,os,sys\nfd=os.open(sys.argv[1],os.O_RDWR|os.O_CREAT)\n"
                           "try: fcntl.flock(fd,fcntl.LOCK_EX|fcntl.LOCK_NB)\nexcept OSError: sys.exit(1)", str(lock)]).returncode == 0


def test_the_build_lock_waits_for_a_holder_and_goes_on_after_it(tmp_path):
    """The holder is a process of its own, as a build started by hand is; it is waited for and never broken."""
    lock = tmp_path / "ciris-gradle.lock"
    holder = subprocess.Popen([sys.executable, "-c", "import fcntl,os,sys\nfd=os.open(sys.argv[1],os.O_RDWR|os.O_CREAT)\n"
                               "fcntl.flock(fd,fcntl.LOCK_EX)\nprint('held',flush=True)\nsys.stdin.read()", str(lock)],
                              stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    try:
        assert holder.stdout.readline().strip() == "held"
        slept = []

        def sleep(s):
            slept.append(s)
            assert not _free(lock), "it is waited for, not broken"
            if len(slept) == 2:
                holder.communicate("")                                # ... and gives it back
        with L.BuildLock(lock, poll_s=30, sleep=sleep) as held:
            assert held.held and slept == [30, 30]
            assert not _free(lock), "nobody else gets in while this build runs"
        assert _free(lock) and lock.is_file()
    finally:
        if holder.poll() is None:
            holder.kill()


@pytest.mark.skipif(not LOCKF.exists(), reason="lockf(1) is macOS's and the BSDs'")
def test_a_build_started_with_lockf_and_this_one_wait_for_each_other(tmp_path):
    lock = tmp_path / "ciris-gradle.lock"
    there = tmp_path / "running"
    by_hand = subprocess.Popen([str(LOCKF), "-t", "5", str(lock), "/bin/sh", "-c", f"touch {there}; sleep 1.5"])
    while not there.exists():
        time.sleep(.02)
    slept = []
    with L.BuildLock(lock, poll_s=.1, sleep=lambda s: (slept.append(s), time.sleep(s))):
        assert by_hand.poll() is not None or by_hand.wait(1) == 0, "the build by hand had ended"
        assert len(slept) > 3
        # lockf removes its file at its end; the one held here is the one the next lockf sees.
        assert subprocess.run([str(LOCKF), "-s", "-t", "0", str(lock), "/usr/bin/true"]).returncode != 0
    assert subprocess.run([str(LOCKF), "-s", "-t", "0", str(lock), "/usr/bin/true"]).returncode == 0


def test_a_lock_taken_the_old_way_is_waited_for(tmp_path):
    lock = tmp_path / "ciris-gradle.lock"
    lock.mkdir()
    with L.BuildLock(lock, poll_s=1, sleep=lambda s: lock.rmdir()) as held:
        assert held.held and lock.is_file()


def test_materialize_extracts_only_what_is_not_on_disk(tmp_path):
    import zipfile
    ios = tmp_path / "apps" / "ios"
    (ios / "Resources" / "app").mkdir(parents=True)
    (ios / "Resources" / "app" / "tracked.py").write_text("current")
    with zipfile.ZipFile(ios / "Resources.zip", "w") as z:
        z.writestr("app/tracked.py", "stale")
        z.writestr("python/lib/python3.10/os.py", "x")
    assert L.materialize_resources(ios) == 1
    assert (ios / "Resources" / "app" / "tracked.py").read_text() == "current"
    assert (ios / "Resources" / "python" / "lib" / "python3.10" / "os.py").is_file()


def test_a_phone_journey_runs_with_the_mock_model():
    a = L.parse_args(["ux_after_chat", "--model", "mock:llm"])
    assert L.resolve_inputs(a)["model"] == "mock:llm"
    env = L.leg_env(outputs={"minutes": "25", "ttl_s": "3000", "components": "{}"}, leg={}, declared={},
                    app={"app": "/a", "udid": "u", "embedded": "0.6.13"}, args=a, ffmpeg="",
                    capture_dir=Path("/c"), gh_token="t")
    assert env["HARNESS_MODEL"] == "mock:llm"
    assert L.resolve_inputs(L.parse_args(["capture_all"]))["model"] == "mock"      # a node run unless asked
