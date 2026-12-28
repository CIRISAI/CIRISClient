"""Guards for publish.yml's iOS leg and the watchdog it runs under.

Two failures from the v0.5.225 publish run, both on `macos-14` (3-core M1,
7 GB), both invisible to a PR check until now:

  * `linkReleaseFrameworkIosArm64` died with `GC overhead limit exceeded`.
    `client/gradle.properties` gives Gradle `-Xmx8g` — more than the runner —
    and KGP 2.0.21 runs the Kotlin/Native link INSIDE that JVM by default. The
    leg now bounds both JVMs on its own matrix entry; these tests keep the
    bound present, keep it inside the machine, and keep it off the desktop
    property everyone else uses.
  * `packaging/run_with_watchdog.sh` printed `syntax error: invalid arithmetic
    operator` on its first heartbeat and then no heartbeat at all: BSD `ps`
    prints CPU time with hundredths, bash arithmetic does not take "438.74",
    and an expansion error ends the subshell. The script carries a
    `--self-test` that feeds that exact output through the same expression;
    this file runs it, and proves it goes RED with the fraction left in.

And one from v0.7.2's, on the 14 GB `macos-15-intel`: the client had outgrown
the link's 8 GB heap, and the release had no framework. A larger heap alone had
stalled 0.5.227, because a JVM keeps what it once took and LLVM's memory lies
outside it. So the two links now run on two runners at once, each in a 10 GB heap
that is given back, and `ios-xcframework` puts them together. Run 51650645732
linked v0.7.2's sources this way.

None of these tests needs a Mac. What they hold is the arithmetic, the pieces that
make the heap shrink, and that a link that failed can't be shipped as a framework.
"""

from __future__ import annotations

import pathlib
import re
import shutil
import subprocess

import pytest
import yaml

ROOT = pathlib.Path(__file__).resolve().parents[1]
PUBLISH = ROOT / ".github" / "workflows" / "publish.yml"
WATCHDOG = ROOT / "packaging" / "run_with_watchdog.sh"
LOCAL_BUILD = ROOT / "packaging" / "build_xcframework_local.sh"

#: What the runner has, and what the two JVM caps together may claim of it.
#: A cap is not a commitment, but two caps that sum past physical RAM are the
#: defect this guards against.
#: GitHub's standard runners for a public repo, by label: memory in GB.
#: macos-14 (arm64, 3 cores) ran the link out of heap on 0.5.225 and 0.5.226;
#: macos-15-intel (x86_64, 4 cores) is the leg's runner since.
RUNNER_MEMORY_GB = {"macos-14": 7, "macos-15": 7, "macos-15-intel": 14}
#: Leave 2 GB of the runner to the OS, Xcode's tools and the link's native memory.
HEADROOM_GB = 2
#: KGP 2.0.21's own default for the out-of-process compiler JVM. Going below
#: it would be a regression dressed as a bound.
KGP_DEFAULT_NATIVE_HEAP_GB = 3


def _xmx_gb(token: str) -> float:
    m = re.search(r"-Xmx(\d+)([gGmM])", token)
    assert m, f"no -Xmx in {token!r}"
    n, unit = int(m.group(1)), m.group(2).lower()
    return n if unit == "g" else n / 1024


TARGETS = {"IosArm64": "iosArm64", "IosSimulatorArm64": "iosSimulatorArm64"}


@pytest.fixture(scope="module")
def ios() -> dict:
    """The three jobs of the iOS framework: is it built already, the links, the framework itself."""
    jobs = yaml.safe_load(PUBLISH.read_text(encoding="utf-8"))["jobs"]
    return {n: jobs[n] for n in ("ios-have", "ios-link", "ios-xcframework")}


def _named(job: dict, name: str) -> dict:
    found = [s for s in job["steps"] if s.get("name") == name]
    assert len(found) == 1, f"{len(found)} steps named {name!r}"
    return found[0]


def test_each_link_has_a_runner_and_a_heap_that_fits_it(ios):
    link = ios["ios-link"]
    legs = link["strategy"]["matrix"]["include"]
    assert {e["target"]: e["dir"] for e in legs} == TARGETS, "one link per target, and the folder Gradle writes it to"
    assert link["strategy"]["fail-fast"] is False, "one link failing must not throw the other's hours away"
    runner = link["runs-on"]
    assert runner in RUNNER_MEMORY_GB, f"unknown runner {runner!r}: add its memory to RUNNER_MEMORY_GB"
    g, n = _xmx_gb(f"-Xmx{link['env']['GRADLE_HEAP']}"), _xmx_gb(f"-Xmx{link['env']['LINK_HEAP']}")
    assert g + n <= RUNNER_MEMORY_GB[runner] - HEADROOM_GB, (
        f"Gradle {g:.1f} GB + link {n} GB does not fit a {RUNNER_MEMORY_GB[runner]} GB {runner} with {HEADROOM_GB} GB headroom"
    )
    assert n >= KGP_DEFAULT_NATIVE_HEAP_GB, f"link heap {n} GB is below KGP's own default of {KGP_DEFAULT_NATIVE_HEAP_GB} GB"
    assert n > 8, "8 GB ran out on 0.7.2's sources"
    assert n > g, "the link is the memory consumer; Gradle only waits on it"


def test_the_link_runs_in_its_own_jvm_and_gives_its_heap_back(ios):
    run = _named(ios["ios-link"], "Link")["run"]
    assert "--max-workers=1" in run
    assert "-Pkotlin.native.disableCompilerDaemon=true" in run, (
        "without disableCompilerDaemon the link runs inside the Gradle JVM and kotlin.native.jvmArgs is never read"
    )
    assert '"-Pkotlin.native.jvmArgs=-Xmx$LINK_HEAP $back"' in run, "one quoted argument: Gradle splits the value itself"
    assert '"-Dorg.gradle.jvmargs=-Xmx$GRADLE_HEAP $back"' in run
    back = re.search(r'^\s*back="([^"]+)"$', run, re.M).group(1).split()
    # A periodic collection of G1 is concurrent by default, and a concurrent one does not shrink the heap.
    assert {"-XX:+UseG1GC", "-XX:-G1PeriodicGCInvokesConcurrent"} <= set(back)
    assert any(re.fullmatch(r"-XX:G1PeriodicGCInterval=\d+", f) for f in back)
    assert any(re.fullmatch(r"-XX:MaxHeapFreeRatio=[12]?\d", f) for f in back), "a free ratio near the default keeps the heap"
    assert '":shared:linkReleaseFramework$TARGET"' in run
    assert "run_with_watchdog.sh" in run


def test_a_framework_is_made_of_two_links_or_of_a_prebuilt_and_is_looked_into(ios):
    job = ios["ios-xcframework"]
    assert set(job["needs"]) == {"ios-have", "ios-link"}
    cond = job["if"]
    assert "!cancelled()" in cond and "needs.ios-link.result == 'success'" in cond, (
        "with a prebuilt the links are skipped; with a failed link there is no framework to make")
    assert "prebuilt == 'true'" in cond
    assert "prebuilt != 'true'" in ios["ios-link"]["if"], "a prebuilt asks for no Mac"
    together = _named(job, "Put the two links together")["run"]
    for t in TARGETS:
        assert f"-x :shared:linkReleaseFramework{t}" in together, f"{t} would be linked a second time"
    collect = _named(job, "Collect")["run"]
    assert "packaging/check_xcframework.py" in collect
    assert collect.index("check_xcframework.py") < collect.index("zip -qr"), "looked into before it is packed"


def test_what_is_attached_is_named_so_and_the_links_are_not(ios):
    """release-assets attaches every artifact named `mobile-*`."""
    def uploads(job: dict) -> list[str]:
        return [s["with"]["name"] for s in job["steps"] if str(s.get("uses", "")).startswith("actions/upload-artifact")]
    assert uploads(ios["ios-link"]) == ["ios-link-${{ matrix.dir }}"]
    assert uploads(ios["ios-xcframework"]) == ["mobile-ios-xcframework"]
    jobs = yaml.safe_load(PUBLISH.read_text(encoding="utf-8"))["jobs"]
    assert uploads(jobs["android"]) == ["mobile-android-aar"]
    assert set(jobs["release-assets"]["needs"]) == {"android", "ios-xcframework"}
    assert "always()" in jobs["release-assets"]["if"], "the Android library is not withheld because iOS failed"


def test_the_android_library_goes_out_with_the_list_of_its_libraries():
    """An app takes the .aar as a bare file; what it needs stands beside it, and is the list the repository has."""
    job = yaml.safe_load(PUBLISH.read_text(encoding="utf-8"))["jobs"]["android"]
    collect = _named(job, "Collect")["run"]
    assert 'cp "$src.deps.txt" "mobile/ciris-client-$version.aar.deps.txt"' in collect
    assert _named(job, "Build")["run"].split()[-1] == ":shared:fatReleaseAar"
    gradle = (ROOT / "client" / "shared" / "build.gradle.kts").read_text(encoding="utf-8")
    assert "fatReleaseAar { dependsOn(aarDeps) }" in gradle and '"fataar/shared-release-fat.aar.deps.txt"' in gradle
    assert ":shared:checkAarDeps" in (ROOT / ".github" / "workflows" / "build.yml").read_text(encoding="utf-8")
    lines = (ROOT / "client" / "shared" / "aar.deps.txt").read_text(encoding="utf-8").splitlines()
    assert lines == sorted(set(lines)) and all(line.count(":") == 2 for line in lines), "one group:name:version per line, sorted"
    assert any(line.startswith("org.jetbrains.compose.components:components-resources") for line in lines), "what draws a chat's pictures"
    assert not any("concentus" in line for line in lines), "the .aar carries it itself"


def test_the_cache_and_the_prebuilt_ask_for_the_same_sources(ios):
    """packaging/xcframework_key.py names a framework a person's Mac built; the cache's key names one of ours."""
    import importlib.util
    spec = importlib.util.spec_from_file_location("xcframework_key", ROOT / "packaging" / "xcframework_key.py")
    keys = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(keys)
    key = _named(ios["ios-link"], "XCFramework cache")["with"]["key"]
    assert "${{ matrix.target }}" in key, "the two links are two different things"
    assert re.findall(r"'([^']+)'", key) == [f"{t}/**" for t in keys.TREES] + list(keys.FILES)
    assert "packaging/xcframework_key.py" in _named(ios["ios-have"], "Look for this tree's key")["run"]


def test_the_check_of_the_framework_holds_itself():
    out = subprocess.run(["python3", str(ROOT / "packaging" / "check_xcframework.py"), "--self-test"], capture_output=True, text=True)
    assert out.returncode == 0, out.stdout + out.stderr


@pytest.mark.parametrize("on_the_index,uploaded,rc", [
    ("all", "all", 0),
    ("early", "all", 2),        # 0.7.2: the edge knew three wheels of an earlier upload, and a complete release was called broken
    ("none", "all", 2),
    ("early", "early", 1),      # what was uploaded holds no universal wheel: waiting can't mend that
    ("all", "nothing", 1),
    ("unreachable", "all", 3),
])
def test_the_index_is_asked_for_what_was_uploaded(tmp_path, monkeypatch, capsys, on_the_index, uploaded, rc):
    import importlib.util
    import json
    import sys
    import urllib.error
    spec = importlib.util.spec_from_file_location("check_universal_wheel", ROOT / "packaging" / "check_universal_wheel.py")
    check = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(check)
    early = [WHEELS[w] for w in ("linux", "windows", "intel")]
    sets = {"all": early + [WHEELS["arm"], WHEELS["universal"]], "early": early, "none": [], "nothing": []}

    class Answer:
        def __enter__(self): return self
        def __exit__(self, *_): return False
        def read(self):
            return json.dumps({"files": [{"filename": n, "size": (5 if "none-any" in n else 80) << 20} for n in sets[on_the_index]]}).encode()

    def ask(*_, **__):
        if on_the_index == "unreachable":
            raise urllib.error.URLError("no route")
        return Answer()

    monkeypatch.setattr(check.urllib.request, "urlopen", ask)
    for n in sets[uploaded]:
        (tmp_path / n).touch()
    monkeypatch.setattr(sys, "argv", ["check", "9.8.7", "--uploaded", str(tmp_path)])
    try:
        got = check.main()
    except SystemExit as e:
        got = e.code
    assert got == rc, capsys.readouterr().out


def test_the_desktop_property_is_not_where_the_bound_lives():
    """The bound is per leg. gradle.properties is every developer's desktop
    setting and an input to the XCFramework cache key; moving the cap there
    would invalidate the cache and slow every laptop for one runner."""
    props = (ROOT / "client" / "gradle.properties").read_text(encoding="utf-8")
    assert "kotlin.native.disableCompilerDaemon" not in props
    assert "kotlin.native.jvmArgs" not in props
    assert re.search(r"^org\.gradle\.jvmargs=-Xmx8g", props, re.M), (
        "gradle.properties' desktop heap changed; the leg's comment quotes it"
    )


def test_the_local_build_gives_the_link_its_own_heap():
    """packaging/build_xcframework_local.sh used to keep gradle.properties' heap on the theory that a desktop has
    3-4x the runner's memory. On a 16 GB M4 the release link then ran out inside the Gradle JVM ("GC overhead
    limit exceeded" in linkReleaseFrameworkIosArm64, 0.6.7), so it now uses the same split as publish.yml: the
    link in its own JVM, Gradle in 2 GB. The link's heap is 11 GB locally: on 2026-12-21 two of three local release
    links on a 17 GB Mac died at -Xmx8g (Java heap space) and 11 GB passed. The leg's own numbers are held above."""
    text = LOCAL_BUILD.read_text(encoding="utf-8")
    assert "-Pkotlin.native.disableCompilerDaemon=true" in text
    assert '"-Pkotlin.native.jvmArgs=-Xmx${LINK_HEAP}"' in text
    assert 'LINK_HEAP="${LOCAL_LINK_HEAP:-11g}"' in text
    assert "-Dorg.gradle.jvmargs=-Xmx2g" in text


def test_the_scripts_parse():
    for script in (WATCHDOG, LOCAL_BUILD):
        subprocess.run(["bash", "-n", str(script)], check=True)


def test_the_watchdog_self_test_passes():
    out = subprocess.run(["bash", str(WATCHDOG), "--self-test"], capture_output=True, text=True)
    assert out.returncode == 0, out.stdout + out.stderr
    assert "[OK]" in out.stdout


def test_the_watchdog_self_test_goes_red_with_the_fraction_left_in(tmp_path):
    """The check's other half. Put the script back the way it was — no
    fraction stripped, `print total + 0` — and the self-test must fail,
    otherwise it is proving nothing about the defect it was written for."""
    broken = tmp_path / "run_with_watchdog.sh"
    text = WATCHDOG.read_text(encoding="utf-8")
    assert 'sub(/\\.[0-9]+$/, "", t)' in text
    assert 'printf "%d\\n", total' in text
    text = text.replace('sub(/\\.[0-9]+$/, "", t)', "")
    text = text.replace('printf "%d\\n", total', "print total + 0")
    broken.write_text(text, encoding="utf-8")
    shutil.copymode(WATCHDOG, broken)
    out = subprocess.run(["bash", str(broken), "--self-test"], capture_output=True, text=True)
    assert out.returncode != 0, "the self-test passed on the broken arithmetic"
    assert "[FAIL]" in out.stdout


def test_the_watchdog_still_reports_the_command_exit_code(tmp_path):
    ok = subprocess.run(["bash", str(WATCHDOG), "5", "1", "t", "--", "true"], capture_output=True, text=True)
    assert ok.returncode == 0, ok.stdout + ok.stderr
    bad = subprocess.run(["bash", str(WATCHDOG), "5", "1", "t", "--", "sh", "-c", "exit 3"],
                         capture_output=True, text=True)
    assert bad.returncode == 3, "a watchdog that swallows the exit code is a new way to report green"


def _run_watchdog(windows: str, sleep_s: int) -> "subprocess.CompletedProcess[str]":
    import os, subprocess
    env = dict(os.environ, WATCHDOG_STILL_WINDOWS=windows)
    return subprocess.run(["bash", str(WATCHDOG), "1", "1", "probe", "--", "sleep", str(sleep_s)],
                          capture_output=True, text=True, env=env, timeout=60)


def test_a_process_still_for_fewer_windows_than_the_limit_is_not_killed():
    """A paging link advances no CPU for a while and then moves again: one or
    two still heartbeats must not kill it (0.5.227, LLVMContextDispose)."""
    r = _run_watchdog("10", 4)
    # What the watchdog says, on stdout: an older bash (macOS) writes the text of the loop it ends to stderr, this sentence in it.
    assert "Treating as hung" not in r.stdout, r.stdout
    assert "probe finished" in r.stdout, r.stdout


def test_a_process_still_for_the_full_count_is_treated_as_hung():
    r = _run_watchdog("3", 30)
    assert "Treating as hung" in r.stdout + r.stderr, r.stdout
    assert "3 heartbeats in a row" in r.stdout + r.stderr, r.stdout


# ── publish.yml's `publish-finished`: a tag's finished wheels, before the last Mac leg ──────────
#
# It uploads to PyPI, where nothing can be taken back, and it can be dispatched by hand with any run id. So what it
# refuses is held here by RUNNING its two steps, with a `gh` and a `dist/` of our own. In this file and not in one of
# its own: build.yml names the test files it runs, and a change to build.yml starts a hosted Mac.

TAG_RUN = ".github/workflows/publish.yml push v9.8.7 abc"


@pytest.fixture(scope="module")
def jobs() -> dict:
    return yaml.safe_load(PUBLISH.read_text(encoding="utf-8"))["jobs"]


def _step(jobs: dict, starts: str) -> str:
    found = [s["run"] for s in jobs["publish-finished"]["steps"] if s.get("name", "").startswith(starts)]
    assert len(found) == 1, f"publish-finished has {len(found)} steps named {starts!r}"
    return found[0]


def _bash(script: str, cwd: pathlib.Path, **env: str) -> subprocess.CompletedProcess:
    tools = cwd / "tools"
    tools.mkdir(exist_ok=True)
    # `gh api <what> ...`: the run's facts, or the commit the tag names now. `sha256sum` is not on every Mac.
    (tools / "gh").write_text('#!/bin/sh\ncase "$2" in */actions/runs/*) echo "$FAKE_RUN";; *) echo "$FAKE_TAG";; esac\n')
    (tools / "sha256sum").write_text("#!/bin/sh\ntrue\n")
    for t in tools.iterdir():
        t.chmod(0o755)
    import os  # noqa: PLC0415
    return subprocess.run(["bash", "-c", script], cwd=cwd, capture_output=True, text=True,
                          env={**os.environ, "PATH": f"{tools}:{os.environ['PATH']}", "GITHUB_REPOSITORY": "o/r",
                               "GITHUB_ENV": str(cwd / "env"), **env})


def test_only_a_tags_own_publish_run_is_taken(jobs, tmp_path):
    check = _step(jobs, "The run is this repository's publish run")
    good = _bash(check, tmp_path, FROM_RUN="1", FAKE_RUN=TAG_RUN, FAKE_TAG="abc")
    assert good.returncode == 0, good.stdout + good.stderr
    assert (tmp_path / "env").read_text() == "VERSION=9.8.7\n"
    for why, run_id, facts, tag_at in (
        ("not a run id", "1; true", TAG_RUN, "abc"),
        ("another workflow", "1", TAG_RUN.replace("publish.yml", "preview.yml"), "abc"),
        ("dispatched by hand", "1", TAG_RUN.replace(" push ", " workflow_dispatch "), "abc"),
        ("a branch", "1", TAG_RUN.replace("v9.8.7", "main"), "abc"),
        ("a preview's tag", "1", TAG_RUN.replace("v9.8.7", "preview-9.8.7"), "abc"),
        ("a tag that has moved since", "1", TAG_RUN, "def"),
    ):
        r = _bash(check, tmp_path, FROM_RUN=run_id, FAKE_RUN=facts, FAKE_TAG=tag_at)
        assert r.returncode != 0, f"{why} was taken"


def test_with_from_run_nothing_is_built_and_nothing_else_uploads(jobs):
    """Every other job is off: by `!inputs.from_run`, or because it runs on a tag's push alone."""
    for name, job in jobs.items():
        cond = str(job.get("if", ""))
        if name == "publish-finished":
            assert "inputs.from_run != ''" in cond and "inputs.target == 'pypi'" in cond, cond
            continue
        on_push_only = "&& github.event_name == 'push' &&" in cond
        assert "!inputs.from_run" in cond or on_push_only, f"{name} would run beside a from_run upload: if: {cond!r}"
    assert "needs" not in jobs["publish-finished"], "it waits for no leg of its own run: they are all skipped"
    assert jobs["publish-finished"]["concurrency"] == {"group": "publish-upload-pypi", "cancel-in-progress": False}


WHEELS = {
    "linux": "ciris_client-9.8.7-py3-none-manylinux_2_17_x86_64.whl",
    "windows": "ciris_client-9.8.7-py3-none-win_amd64.whl",
    "intel": "ciris_client-9.8.7-py3-none-macosx_10_9_x86_64.whl",
    "arm": "ciris_client-9.8.7-py3-none-macosx_11_0_arm64.whl",
    "universal": "ciris_client-9.8.7-py3-none-any.whl",
    "wasm": "ciris_client_wasm-9.8.7-py3-none-any.whl",
}


@pytest.mark.parametrize("finished,held", [
    (("linux", "windows", "intel", "universal", "wasm"), True),    # 0.7.1: Apple silicon had no Mac
    (("linux", "arm", "universal", "wasm"), True),
    (("linux", "universal"), True),
    (("linux", "windows", "intel", "arm", "universal", "wasm"), False),
])
def test_the_universal_wheel_waits_for_both_mac_wheels(jobs, tmp_path, finished, held):
    """Before both are up, pip on a Mac takes the py3-none-any wheel and installs a client without the app. The web
    client's wheel has the same ending and is not held back."""
    dist = tmp_path / "dist"
    dist.mkdir()
    for w in finished:
        (dist / WHEELS[w]).touch()
    r = _bash(_step(jobs, "Only this version's wheels"), tmp_path, VERSION="9.8.7")
    assert r.returncode == 0, r.stdout + r.stderr
    left = {p.name for p in dist.iterdir()}
    assert left == {WHEELS[w] for w in finished} - ({WHEELS["universal"]} if held else set())


def test_another_versions_wheel_or_an_empty_upload_is_refused(jobs, tmp_path):
    step = _step(jobs, "Only this version's wheels")
    dist = tmp_path / "dist"
    dist.mkdir()
    (dist / WHEELS["universal"]).touch()                     # held back, so nothing is left
    assert _bash(step, tmp_path, VERSION="9.8.7").returncode != 0
    (dist / WHEELS["linux"].replace("9.8.7", "9.8.6")).touch()
    assert _bash(step, tmp_path, VERSION="9.8.7").returncode != 0
