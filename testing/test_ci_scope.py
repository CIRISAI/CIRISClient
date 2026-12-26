"""packaging/ci_scope.py: which jobs of build.yml a change starts (CIRISClient#429).

Three things are held here, and each has been seen red on a planted break (the pull request lists them):

  * the table: what a docs change, a card, common Kotlin, a test, a workflow file and an unknown path each start;
  * the readers: the walk's imports and data, the e2e runner's imports, the files Gradle reads from outside
    client/ and the scripts each heavy job runs are re-derived from the readers themselves, so an input one of them
    gains is caught here;
  * the workflow: every heavy job of build.yml is in the table under its own name and is gated on its own output,
    the CSD/5 walk is in one job of build.yml and still in packaging/gates.sh, and the gradle job compiles :shared
    for desktop and Android and holds both outputs to the method-size budget (CIRISClient#535).

Skipping is what has to be earned, so most assertions are of the form "this still starts".
"""

from __future__ import annotations

import argparse
import ast
import importlib.util
import re
import subprocess
from pathlib import Path

import pytest
import yaml

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = ROOT / ".github/workflows/build.yml"


def _load(name: str, rel: str):
    # By path: `packaging/` is shadowed by the PyPI `packaging` distribution on any interpreter that has pip.
    spec = importlib.util.spec_from_file_location(name, ROOT / rel)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


scope = _load("ci_scope", "packaging/ci_scope.py")
ALL = set(scope.JOBS)
DESKTOP = {"gradle", "wheels", "e2e"}


def started(*paths: str) -> set:
    plan = scope.plan(list(paths))
    return {j for j, on in plan.jobs.items() if on}


def tracked() -> list:
    r = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, text=True)
    if r.returncode != 0:
        pytest.skip("not a git checkout: the tracked files cannot be listed")
    files = [p for p in r.stdout.split("\0") if p]
    assert len(files) > 1000, f"git ls-files listed {len(files)} files; the tree plainly has more"
    return files


# ── the table ───────────────────────────────────────────────────────────────────────────────────────────────────

def test_a_docs_only_change_starts_no_heavy_job():
    assert started("docs/ux-refactor-brief.md", "AGENTS.md", "MISSION.md", "FSD/CSD5_GUIDE.md",
                   "evidence/blocked_upstream.tsv") == set()


def test_a_cards_only_change_starts_the_walk_and_nothing_else():
    assert started("FSD/CSD/CSD-147-sign-in.md", "FSD/CSD/README.md", "formal/csd5/CSD147.tla",
                   "packaging/csd5/cases.json", "packaging/check_csd5.py",
                   "packaging/check_csd5_drafts.py") == {"cards"}


def test_common_kotlin_starts_everything():
    assert started("client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/App.kt") == ALL


def test_a_change_under_testing_starts_no_heavy_job_unless_it_is_the_e2e_runner():
    assert started("testing/test_flows.py", "testing/flows/csd-005-people.yaml", "testing/gate/first_run.py",
                   "testing/gate/case_overlays/destinations/first_run.yaml") == set()
    assert started("testing/run_e2e.py") == DESKTOP
    assert started("testing/requirements.txt") == DESKTOP


def test_the_method_size_check_starts_the_job_that_runs_it_and_no_other():
    # Under the rule for packaging/check_*.py it would start nothing: changed, and never run before it merged.
    assert started("packaging/check_method_size.py") == {"gradle", "wheels"}


def test_this_workflow_and_this_script_start_everything():
    assert started(".github/workflows/build.yml") == ALL
    assert started("packaging/ci_scope.py") == ALL
    # The other workflows are not run by build.yml; tests in the checks job hold their shape.
    assert started(".github/workflows/publish.yml", ".github/actions/ios-sim-app/action.yml") == set()
    assert started(".github/actions/apt/action.yml") == DESKTOP


@pytest.mark.parametrize("path", [
    "tools/new_thing.py",                                  # a new top-level directory
    "client/shared/src/appleMain/kotlin/Foo.kt",           # a new source set: it may well feed iOS
    "client/newmodule/build.txt",
    ".github/dependabot.yml",
    "packaging/new_tool.rb",
])
def test_a_path_no_rule_knows_starts_everything_and_is_named(path):
    plan = scope.plan(["docs/a.md", path])
    assert all(plan.jobs.values()), plan.jobs
    assert plan.unknown == [path]
    assert path in plan.why["ios"]


def test_no_changed_path_starts_everything():
    plan = scope.plan([])
    assert all(plan.jobs.values())


@pytest.mark.parametrize("path,on", [
    ("client/shared/src/commonMain/kotlin/A.kt", True),
    ("client/shared/src/commonTest/kotlin/ATest.kt", True),
    ("client/shared/src/iosMain/kotlin/A.ios.kt", True),
    ("client/shared/src/iosTest/kotlin/AIosTest.kt", True),
    ("client/shared/src/nativeInterop/cinterop/aom.def", True),
    ("client/generated-api/src/commonMain/kotlin/ai/ciris/api/apis/AgentApi.kt", True),
    ("client/iosApp/iosApp/ContentView.swift", True),
    ("client/iosApp/project.yml", True),
    ("client/shared/build.gradle.kts", True),
    ("client/desktopApp/build.gradle.kts", True),          # Gradle configures every project for any task
    ("client/androidApp/build.gradle", True),
    ("client/gradle/wrapper/gradle-wrapper.properties", True),
    ("client/gradle/libs.versions.toml", True),
    ("client/gradle.properties", True),
    ("VERSION", True),                                     # compiled into commonMain as CLIENT_VERSION
    ("packaging/aom/build_libaom.sh", True),               # the cinterop's libaom
    (".github/workflows/build.yml", True),
    ("packaging/ci_scope.py", True),
    ("client/shared/src/desktopMain/kotlin/A.desktop.kt", False),
    ("client/shared/src/androidMain/kotlin/A.android.kt", False),
    ("client/shared/src/wasmJsMain/kotlin/A.wasm.kt", False),
    ("client/desktopApp/src/main/kotlin/Main.kt", False),
    ("client/androidApp/src/main/AndroidManifest.xml", False),
    ("client/iosApp/iosApp/localization/fr.json", False),  # no step of the leg reads a bundle
    ("client/tools/check_ui_drivable.py", False),
    ("client/VENDORING.md", False),
    ("testing/gate/first_run.py", False),
    ("testing/run_e2e.py", False),
    ("packaging/check_csd5.py", False),
    ("packaging/check_method_size.py", False),
    ("packaging/gates.sh", False),
    ("packaging/release_tools.py", False),
    (".github/workflows/publish.yml", False),
    (".github/actions/apt/action.yml", False),
    ("docs/a.md", False),
    ("FSD/CSD/CSD-005-people.md", False),
    ("compat/matrix.json", False),
])
def test_the_macos_leg_is_an_allow_list(path, on):
    assert ("ios" in started(path)) is on


def test_a_locale_bundle_builds_the_jar_and_only_english_starts_the_walk():
    for d in ("client/androidApp/src/main/assets", "client/desktopApp/src/main/resources", "client/iosApp/iosApp",
              "client/shared/src/desktopMain/resources"):
        assert started(f"{d}/localization/yo.json") == DESKTOP
        assert started(f"{d}/localization/en.json") == DESKTOP | {"cards"}


def test_e2e_never_starts_without_gradle_nor_gradle_without_wheels():
    for rule in scope.RULES:
        for pattern in rule.patterns:
            got = started(pattern.replace("**", "x").replace("*", "x"))
            assert "e2e" not in got or "gradle" in got, (rule.label, got)
            assert "gradle" not in got or "wheels" in got, (rule.label, got)


def test_a_narrow_rule_is_not_swallowed_by_the_wide_one_under_it():
    assert scope.classify("client/desktopApp/build.gradle.kts").build_files
    assert scope.classify("client/androidApp/build.gradle").build_files
    assert scope.classify("client/generated-api/settings.gradle.kts").build_files
    assert scope.classify("FSD/CSD/numbers.tsv").jobs == {"cards"}
    assert scope.classify("FSD/TEXT_REFERENCES.md").jobs == set()
    assert scope.classify("testing/gate/server_version.py").jobs == DESKTOP
    assert scope.classify("packaging/check_vendoring.py").jobs == DESKTOP
    assert scope.classify("packaging/check_pins.py").jobs == set()
    assert scope.classify("README.md").jobs == {"wheels"}


def test_every_tracked_file_is_known_to_a_rule():
    """A new path is built in full until a rule says what reads it; this is where that is noticed. The two below
    are stray files nothing reads, left unknown on purpose: a change to either builds everything."""
    unknown = sorted(p for p in tracked() if scope.classify(p) is None)
    assert unknown == ["run/ciris-agent.json", "spawn-app.log"], (
        "no rule of packaging/ci_scope.py knows these paths, so any change to them builds everything. "
        f"Say which jobs read them: {unknown[:20]}")


def test_every_gradle_file_of_the_client_is_a_build_file():
    gradle = [p for p in tracked() if p.startswith("client/") and re.search(
        r"(\.gradle(\.kts)?|/gradle\.properties|/gradlew(\.bat)?|/gradle-wrapper\.(jar|properties)|\.versions\.toml)$", p)]
    assert len(gradle) >= 8, gradle
    for p in gradle:
        rule = scope.classify(p)
        assert rule.build_files and {"gradle", "ios"} <= rule.jobs, (p, rule.label)


# ── the readers, re-derived ─────────────────────────────────────────────────────────────────────────────────────

def test_what_the_walk_imports_starts_the_walk():
    bundle = _load("cards_bundle", "packaging/cards_bundle.py")
    mods = bundle.local_imports(ROOT, "packaging/check_csd5.py")
    assert "packaging/check_csd5.py" in mods and len(mods) >= 2, mods
    for m in mods:
        assert "cards" in started(m), f"check_csd5.py imports {m}, and a change to it would not start the walk"


def test_what_the_walk_reads_starts_the_walk():
    src = (ROOT / "packaging/check_csd5.py").read_text(encoding="utf-8")
    named = sorted(set(re.findall(r'ROOT / "([^"]+)"', src)) - {"VERSION"})      # VERSION: --export's stamp only
    routes = (ROOT / "packaging/check_csd_routes.py").read_text(encoding="utf-8")
    named += re.findall(r'^(?:SHARED|GEN_DIR|CSD_DIR) = Path\("([^"]+)"\)', routes, re.M)
    assert len(named) >= 12, f"only {len(named)} data paths were found in the walk's source: {named}"
    files = tracked()
    seen = 0
    for n in named:
        if (ROOT / n).is_dir():
            # Of the client it reads Kotlin; of its own directories, everything.
            under = [p for p in files if p.startswith(n + "/") and (not n.startswith("client/") or p.endswith(".kt"))]
            assert under, f"the walk names {n} and no tracked file is under it"
        else:
            under = [n]
        for p in under:
            seen += 1
            assert "cards" in started(p), f"the walk reads {p} (from `{n}`), and a change to it would not start it"
    assert seen > 500, seen


def _testing_imports(start: list) -> set:
    """The files under testing/ that `start` import, transitively, with each package's __init__.py."""
    seen: set = set()
    todo = list(start)
    while todo:
        rel = todo.pop()
        if rel in seen or not (ROOT / rel).is_file():
            continue
        seen.add(rel)
        pkg = Path(rel).parent
        while str(pkg) not in (".", ""):                         # importing a.b.c runs a/__init__ and a/b/__init__
            todo.append(str(pkg / "__init__.py"))
            pkg = pkg.parent
        for node in ast.walk(ast.parse((ROOT / rel).read_text(encoding="utf-8"))):
            names = []
            if isinstance(node, ast.Import):
                names = [a.name for a in node.names]
            elif isinstance(node, ast.ImportFrom):
                base = node.module or ""
                if node.level:
                    here = Path(rel).parent.parts[: len(Path(rel).parent.parts) - (node.level - 1)]
                    base = ".".join([*here, base]) if base else ".".join(here)
                names = [base] + [f"{base}.{a.name}" for a in node.names]
            for name in names:
                if name.split(".")[0] != "testing":
                    continue
                stem = Path(*name.split("."))
                todo += [str(stem) + ".py", str(stem / "__init__.py")]
    return seen


def test_what_the_e2e_walk_imports_starts_it():
    files = _testing_imports(["testing/run_e2e.py", "testing/gate/server_version.py"])
    assert {"testing/driver.py", "testing/node_fixture.py", "testing/gate/node_env.py"} <= files, files
    for f in sorted(files):
        assert DESKTOP <= started(f), f"the e2e job imports {f}, and a change to it would not start gradle and e2e"
    # server_version loads this by path, and reads the CIRISServer pin from VENDORING.md with it.
    assert "check_vendoring.py" in (ROOT / "testing/gate/server_version.py").read_text(encoding="utf-8")
    for f in ("packaging/check_vendoring.py", "client/VENDORING.md", "testing/requirements.txt"):
        assert DESKTOP <= started(f), f


def test_what_gradle_reads_from_outside_the_client_starts_it():
    found = []
    for build in sorted((ROOT / "client").glob("**/*.gradle.kts")):
        text = build.read_text(encoding="utf-8")
        outside = re.findall(r'rootProject\.file\("\.\./([^"]+)"\)', text)
        outside += re.findall(r'parentFile\.resolve\("([^"]+)"\)', text)
        for rel in sorted(set(outside)):
            if not (ROOT / rel).exists():
                continue                                          # ../Cargo.toml is CIRISServer's layout
            found.append(rel)
            want = {"gradle", "ios"} if build.parent.name == "shared" else {"gradle"}
            assert want <= started(rel), f"{build.relative_to(ROOT)} reads {rel}; it starts {started(rel)}"
    assert {"VERSION", "packaging/aom/build_libaom.sh", "THIRD_PARTY_NOTICES.txt"} <= set(found), found


def test_everything_the_android_compile_reads_starts_the_gradle_job():
    """The gradle job compiles :shared for Android (CIRISClient#535): common and Android sources, and the generated API
    it depends on. A change to any of them must start that job, or an Android-only break merges unseen again."""
    files = [p for p in tracked() if p.startswith(("client/shared/src/commonMain/", "client/shared/src/androidMain/",
                                                   "client/generated-api/"))]
    assert len(files) > 600, len(files)
    missing = [p for p in files if "gradle" not in started(p)]
    assert not missing, f"the gradle job compiles these for Android and a change to them would not start it: {missing[:10]}"


#: A script in a step's `run:`, after the `../` or `$GITHUB_WORKSPACE/` a step's working directory puts before it.
_SCRIPT = re.compile(r"(?<![\w/.$])(?:\.\./|\$GITHUB_WORKSPACE/)?((?:packaging|client/tools|testing)/[\w./-]+\.(?:py|sh))")
_MODULE = re.compile(r"\bpython3? -m ((?:packaging|testing)(?:\.\w+)+)")


def test_every_script_a_heavy_job_runs_starts_that_job():
    """A script a job runs is an input of that job. Under a rule that does not start the job, a change to it merges
    with the job never having run it: packaging/check_*.py start nothing, because the checks job runs most of them."""
    found: dict = {}
    for key, name in scope.JOB_NAMES.items():
        for step in _job(name)["steps"]:
            run = str(step.get("run", ""))
            for rel in _SCRIPT.findall(run) + [m.replace(".", "/") + ".py" for m in _MODULE.findall(run)]:
                found.setdefault(rel, set()).add(key)
    assert {"packaging/check_method_size.py", "packaging/virtual_audio.sh", "packaging/check_csd5.py",
            "packaging/stage_artifacts.py", "testing/run_e2e.py"} <= set(found), sorted(found)
    for rel, keys in sorted(found.items()):
        assert (ROOT / rel).is_file(), f"build.yml runs {rel}, which is not in the tree"
        for key in sorted(keys):
            assert key in started(rel), f"`{scope.JOB_NAMES[key]}` runs {rel}, and a change to it would not start it"


# ── the workflow ────────────────────────────────────────────────────────────────────────────────────────────────

def workflow() -> dict:
    return yaml.safe_load(WORKFLOW.read_text(encoding="utf-8"))


def _job(name: str) -> dict:
    return next(j for j in workflow()["jobs"].values() if j["name"] == name)


def test_every_heavy_job_is_in_the_table_under_its_name_and_gated_on_its_output():
    jobs = workflow()["jobs"]
    by_name = {j["name"]: (jid, j) for jid, j in jobs.items()}
    assert len(by_name) == len(jobs) >= 7, list(jobs)
    outputs = jobs["scope"]["outputs"]
    for key, name in scope.JOB_NAMES.items():
        assert name in by_name, f"build.yml has no job named {name!r}; ci_scope.JOB_NAMES would never find it in a run"
        jid, job = by_name[name]
        assert f"needs.scope.outputs.{key} == 'true'" in str(job.get("if")), (jid, job.get("if"))
        assert "scope" in job["needs"], (jid, job["needs"])
        assert outputs[key] == "${{ steps.decide.outputs.%s }}" % key
    # A job nobody decided is a job that always runs or never does, by accident.
    assert set(by_name) == set(scope.JOB_NAMES.values()) | {"scope", scope.ALWAYS}
    assert "gradle" in by_name["e2e (desktop)"][1]["needs"]
    assert str(by_name["wheels"][1]["if"]).startswith("always()")


def test_the_gradle_job_compiles_shared_for_android_and_holds_both_outputs_to_the_budget():
    """CIRISClient#535: from 2026-12-16 to 2026-12-18 main did not compile for Android and no pull request run said
    so, because this job compiled desktop alone. The Android compile is a step of the gradle job, so it starts for
    exactly the paths `gradle` starts for, and the budget reads what both compiles wrote."""
    job = _job(scope.JOB_NAMES["gradle"])
    steps = job["steps"]
    runs = [str(s.get("run", "")) for s in steps]

    def first(needle: str) -> int:
        hits = [i for i, r in enumerate(runs) if needle in r]
        assert hits, f"no step of the gradle job runs {needle!r}"
        return hits[0]

    android = first("./gradlew --no-daemon :shared:compileDebugKotlinAndroid")
    budget = first("packaging/check_method_size.py")
    assert first(":shared:compileKotlinDesktop") < android < budget < first(":shared:desktopTest"), \
        "the order is: compile desktop, compile Android, the budget over both, then the tests"
    for i in (android, budget):
        # No condition and no excuse: a step that may fail or may not run is not the check #535 asked for.
        assert "if" not in steps[i] and not steps[i].get("continue-on-error"), steps[i]["name"]
    lines = [line.strip() for line in runs[budget].splitlines() if line.strip()]
    assert lines[0] == "python3 packaging/check_method_size.py --self-test", lines
    assert len(lines) == 2 and lines[1].startswith("python3 packaging/check_method_size.py"), lines
    for flag in ("--target", "--classes", "--budget", "--self-test"):
        assert flag not in lines[1], f"the check passes {flag}; it must read both outputs at the committed budget"
    # What the budget reads is what the steps before it compiled.
    checker = _load("check_method_size", "packaging/check_method_size.py")
    assert set(checker.TARGETS) == {"desktop", "android"}, checker.TARGETS
    for target, (_, task) in checker.TARGETS.items():
        assert first(task) < budget, f"the budget reads the {target} classes, and no step before it runs {task}"
    assert checker.BUDGET < 0.9 * checker.JVM_LIMIT, "the budget exists to fail well before the compiler does"


def test_the_cheap_checks_run_on_every_event():
    checks = next(j for j in workflow()["jobs"].values() if j["name"] == scope.ALWAYS)
    assert "if" not in checks and "needs" not in checks
    runs = "\n".join(s.get("run", "") for s in checks["steps"])
    assert "testing/test_ci_scope.py" in runs, "the checks job no longer runs this file"


#: Test files no job of build.yml runs, each with the reason. Nothing else may be missing there.
NOT_IN_CI = {
    "test_csd083_on_device_provider.py": "two minutes of state exploration: run it by hand when CSD-083 changes",
}


def test_every_python_test_file_is_run_by_the_checks_job():
    """24 of the 52 files ran nowhere on 2026-12-24, and one of them was red: its example card had become another kind of card."""
    text = WORKFLOW.read_text(encoding="utf-8")
    files = {p.name for p in (ROOT / "testing").glob("test_*.py")}
    missing = {f for f in files if f"testing/{f}" not in text}
    assert missing == set(NOT_IN_CI), f"in no job: {sorted(missing - set(NOT_IN_CI))}; listed but run: {sorted(set(NOT_IN_CI) - missing)}"


def test_the_scope_job_calls_the_script_and_records_the_tree():
    job = workflow()["jobs"]["scope"]
    decide = next(s for s in job["steps"] if s.get("id") == "decide")
    assert "python3 packaging/ci_scope.py" in decide["run"] and "--github-output" in decide["run"]
    upload = next(s for s in job["steps"] if "upload-artifact" in str(s.get("uses")))
    assert upload["with"]["name"] == "scope-${{ steps.decide.outputs.tree }}"
    assert job["permissions"] == {"contents": "read", "pull-requests": "read", "actions": "read"}


def test_triggers_and_concurrency_are_as_they_were():
    wf = workflow()
    on = wf.get("on", wf.get(True))                               # YAML 1.1 reads a bare `on` as true
    assert set(on) == {"pull_request", "push", "workflow_dispatch"} and on["push"] == {"branches": ["main"]}
    assert wf["concurrency"] == {"group": "build-${{ github.ref }}", "cancel-in-progress": True}


def test_the_walk_is_in_one_job_of_the_build_and_still_in_the_release_gates():
    walks = {}
    for jid, job in workflow()["jobs"].items():
        cmds = [l.strip() for s in job["steps"] for l in str(s.get("run", "")).splitlines() if "check_csd5.py" in l]
        if cmds:
            walks[jid] = cmds
    # --cases-check compares cases.json with what the cards generate, in seconds; it explores nothing.
    assert walks.pop("checks", None) == ["python3 packaging/check_csd5.py --cases-check"]
    assert list(walks) == ["csd5-tlc"], f"the CSD/5 walk is in {list(walks)}; it runs once per build, in csd5-tlc"
    assert walks["csd5-tlc"] == ['python3 packaging/check_csd5.py --self-test --tlc "$RUNNER_TEMP/tla/tla2tools.jar"',
                                 'python3 packaging/check_csd5.py --tlc "$RUNNER_TEMP/tla/tla2tools.jar"']
    # `--tlc` only adds: the tag's gates run the same walk without it, and publish.yml runs the gates.
    gates = (ROOT / "packaging/gates.sh").read_text(encoding="utf-8").splitlines()
    for line in ("python3 packaging/check_csd5.py --self-test", "python3 packaging/check_csd5.py",
                 "python3 packaging/check_csd5.py --cases-check"):
        assert line in gates, f"packaging/gates.sh lost `{line}`"
    assert "bash packaging/gates.sh" in (ROOT / ".github/workflows/publish.yml").read_text(encoding="utf-8")


# ── a push to main that a pull request's run already built ──────────────────────────────────────────────────────

BASE, HEAD, MERGE, TREE = "b" * 40, "c" * 40, "d" * 40, "e" * 40
REPO = "CIRISAI/CIRISClient"


def github(*, pulls=None, runs=None, jobs=None, artifacts=None, fail=None):
    """A stand-in for `gh api`, answering the four routes push_skip asks, as GitHub shapes them."""
    pulls = [{"number": 453, "merged_at": "2026-12-13T22:01:13Z", "merge_commit_sha": MERGE,
              "base": {"ref": "main", "sha": BASE}, "head": {"sha": HEAD}}] if pulls is None else pulls
    runs = [{"id": 7, "run_number": 70, "run_attempt": 1, "status": "completed", "conclusion": "success"}] \
        if runs is None else runs
    jobs = {n: "success" for n in [*scope.JOB_NAMES.values(), "scope", scope.ALWAYS]} if jobs is None else jobs
    artifacts = [{"name": f"scope-{TREE}", "expired": False}] if artifacts is None else artifacts
    asked = []

    def api(path: str):
        asked.append(path)
        if fail and fail in path:
            raise scope.ScopeError(f"gh api {path}: HTTP 502")
        if path == f"repos/{REPO}/commits/{MERGE}/pulls":
            return pulls
        if path.startswith(f"repos/{REPO}/actions/workflows/build.yml/runs?head_sha={HEAD}&event=pull_request"):
            return {"workflow_runs": runs}
        if "/jobs?" in path:
            return {"jobs": [{"name": n, "conclusion": c} for n, c in jobs.items()]}
        if "/artifacts" in path:
            return {"artifacts": artifacts}
        raise AssertionError(f"push_skip asked GitHub something this test does not know: {path}")

    api.asked = asked
    return api


def skip(api, **over):
    args = dict(sha=MERGE, before=BASE, parents=[BASE, HEAD], tree=TREE, branch="main", repo=REPO,
                needed=list(scope.JOBS), build_files=False, api=api)
    args.update(over)
    return scope.push_skip(**args)


def test_a_merge_of_a_current_green_pull_request_is_not_rebuilt():
    ok, why = skip(github())
    assert ok, why
    assert "#453" in why and TREE[:9] in why and "ios-kotlin" in why


def test_a_stale_base_is_built():
    api = github(pulls=[{"number": 446, "merged_at": "x", "merge_commit_sha": MERGE,
                         "base": {"ref": "main", "sha": "a" * 40}, "head": {"sha": HEAD}}])
    ok, why = skip(api)
    assert not ok and "stale base" in why
    assert not any("/actions/" in p for p in api.asked), "a stale base needs no further question"


def test_a_direct_push_is_built():
    ok, why = skip(github(pulls=[]))
    assert not ok and "direct push" in why
    # A commit that is in an open pull request, or was merged by another commit, is not that pull request's merge.
    ok, why = skip(github(pulls=[{"number": 9, "merged_at": None, "merge_commit_sha": None,
                                  "base": {"ref": "main", "sha": BASE}, "head": {"sha": HEAD}}]))
    assert not ok and "direct push" in why
    ok, why = skip(github(pulls=[{"number": 9, "merged_at": "x", "merge_commit_sha": "f" * 40,
                                  "base": {"ref": "main", "sha": BASE}, "head": {"sha": HEAD}}]))
    assert not ok and "direct push" in why


def test_a_red_job_in_the_pull_requests_run_is_built():
    red = {**{n: "success" for n in scope.JOB_NAMES.values()}, "gradle": "failure"}
    ok, why = skip(github(runs=[{"id": 7, "run_number": 70, "status": "completed", "conclusion": "failure"}], jobs=red))
    assert not ok and "failure" in why
    # Even if the run is somehow reported green, each job this push would start is asked for by name.
    ok, why = skip(github(jobs=red))
    assert not ok and "`gradle` concluded failure" in why


def test_a_job_the_pull_requests_run_skipped_has_not_been_run():
    jobs = {**{n: "success" for n in scope.JOB_NAMES.values()}, "ios-kotlin": "skipped"}
    ok, why = skip(github(jobs=jobs))
    assert not ok and "`ios-kotlin` concluded skipped" in why
    ok, why = skip(github(jobs=jobs), needed=["cards", "gradle", "wheels", "e2e"])
    assert ok, "a job this push would not start need not have run"
    del jobs["csd5 (TLC)"]
    ok, why = skip(github(jobs=jobs), needed=["cards"])
    assert not ok and "no such job" in why


def test_the_last_run_on_the_head_is_the_one_that_counts():
    runs = [{"id": 7, "run_number": 70, "status": "completed", "conclusion": "success"},
            {"id": 8, "run_number": 71, "status": "completed", "conclusion": "cancelled"}]
    ok, why = skip(github(runs=runs))
    assert not ok and "run 8" in why
    ok, why = skip(github(runs=[{"id": 9, "run_number": 72, "status": "in_progress", "conclusion": None}]))
    assert not ok and "in_progress" in why
    ok, why = skip(github(runs=[]))
    assert not ok and "no build run" in why


def test_a_run_that_did_not_record_this_tree_is_not_proof():
    ok, why = skip(github(artifacts=[]))
    assert not ok and "did not record building this tree" in why
    ok, why = skip(github(artifacts=[{"name": "scope-" + "9" * 40, "expired": False}]))
    assert not ok
    ok, why = skip(github(artifacts=[{"name": f"scope-{TREE}", "expired": True}]))
    assert not ok


def test_a_push_of_more_than_the_merge_is_built():
    ok, why = skip(github(), before="a" * 40)
    assert not ok and "more than this commit" in why
    ok, why = skip(github(), before=scope.ZERO)
    assert not ok
    ok, why = skip(github(), parents=[BASE, "f" * 40])
    assert not ok and "second parent" in why


def test_a_change_to_the_gradle_build_files_is_built_on_main():
    ok, why = skip(github(), build_files=True)
    assert not ok and "Gradle cache" in why


def test_github_not_answering_is_built_not_guessed():
    for route in ("/pulls", "/runs?", "/jobs?", "/artifacts"):
        ok, why = skip(github(fail=route))
        assert not ok and "nothing is assumed" in why, route
    ok, why = skip(github(pulls=[{"number": 1, "merged_at": "x", "merge_commit_sha": MERGE, "base": {"ref": "main"}}]))
    assert not ok and "nothing is assumed" in why


def test_nothing_to_repeat_asks_github_nothing():
    api = github()
    ok, _ = skip(api, needed=[])
    assert not ok and api.asked == []


# ── the whole decision, on a real repository ────────────────────────────────────────────────────────────────────

def git(repo: Path, *args: str) -> str:
    env = {"GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@example.invalid", "GIT_COMMITTER_NAME": "t",
           "GIT_COMMITTER_EMAIL": "t@example.invalid", "GIT_CONFIG_GLOBAL": "/dev/null", "GIT_CONFIG_SYSTEM": "/dev/null",
           "PATH": "/usr/bin:/bin:/usr/local/bin:/opt/homebrew/bin", "HOME": str(repo)}
    r = subprocess.run(["git", *args], cwd=repo, capture_output=True, text=True, env=env)
    assert r.returncode == 0, (args, r.stderr)
    return r.stdout.strip()


def put(repo: Path, rel: str, text: str) -> None:
    f = repo / rel
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text(text, encoding="utf-8")


@pytest.fixture()
def repo(tmp_path):
    git(tmp_path, "init", "-q", "-b", "main")
    put(tmp_path, "docs/a.md", "a\n")
    put(tmp_path, "client/shared/src/commonMain/kotlin/A.kt", "class A\n" * 40)
    put(tmp_path, "FSD/CSD/CSD-005-people.md", "card\n")
    git(tmp_path, "add", "-A")
    git(tmp_path, "commit", "-q", "-m", "base")
    return tmp_path


def ask(repo: Path, api=None, **kw) -> dict:
    ns = dict(event="pull_request", base=None, head=None, before=None, sha=None, ref="refs/heads/main",
              repo=REPO, paths=None)
    ns.update(kw)
    return scope.decide(argparse.Namespace(**ns), api=api or github(), cwd=repo)


def test_a_pull_request_is_decided_by_what_it_changed_since_it_left_its_base(repo):
    git(repo, "checkout", "-q", "-b", "work")
    put(repo, "FSD/CSD/CSD-005-people.md", "card, changed\n")
    git(repo, "commit", "-q", "-am", "a card")
    head = git(repo, "rev-parse", "HEAD")
    git(repo, "checkout", "-q", "main")
    put(repo, "client/shared/src/commonMain/kotlin/A.kt", "class A2\n")       # main moves on, in Kotlin
    git(repo, "commit", "-q", "-am", "main moves")
    rec = ask(repo, base=git(repo, "rev-parse", "HEAD"), head=head)
    assert {j for j, on in rec["jobs"].items() if on} == {"cards"}, rec
    assert rec["paths"] == 1 and rec["tree"] == git(repo, "rev-parse", "HEAD^{tree}")


def test_a_rename_out_of_the_client_is_still_a_client_change(repo):
    base = git(repo, "rev-parse", "HEAD")
    git(repo, "checkout", "-q", "-b", "work")
    git(repo, "mv", "client/shared/src/commonMain/kotlin/A.kt", "docs/moved.md")
    git(repo, "commit", "-q", "-m", "moved into docs")
    head = git(repo, "rev-parse", "HEAD")
    # git itself would call this one rename and list docs/moved.md alone.
    assert git(repo, "diff", "--name-only", "-M", base, head) == "docs/moved.md"
    assert sorted(scope.changed_paths(base, head, repo)) == ["client/shared/src/commonMain/kotlin/A.kt", "docs/moved.md"]
    rec = ask(repo, base=base, head=head)
    assert all(rec["jobs"].values()), rec["jobs"]


def test_a_difference_that_parses_to_no_path_is_an_error_not_a_skip(repo, monkeypatch):
    base = git(repo, "rev-parse", "HEAD")
    put(repo, "docs/a.md", "b\n")
    git(repo, "commit", "-q", "-am", "docs")
    monkeypatch.setattr(scope, "parse_name_list", lambda raw: [])
    with pytest.raises(scope.ScopeError, match="no path was parsed"):
        scope.changed_paths(base, git(repo, "rev-parse", "HEAD"), repo)


def merged(repo: Path) -> tuple:
    """main <- merge of a branch that changes Kotlin. (before, merge sha, branch head, tree of the merge)"""
    before = git(repo, "rev-parse", "HEAD")
    git(repo, "checkout", "-q", "-b", "work")
    put(repo, "client/shared/src/commonMain/kotlin/A.kt", "class B\n")
    git(repo, "commit", "-q", "-am", "kotlin")
    head = git(repo, "rev-parse", "HEAD")
    git(repo, "checkout", "-q", "main")
    git(repo, "merge", "-q", "--no-ff", "-m", "Merge pull request #453", "work")
    sha = git(repo, "rev-parse", "HEAD")
    return before, sha, head, git(repo, "rev-parse", "HEAD^{tree}")


def answers(before: str, sha: str, head: str, tree: str, **over):
    """`github()` re-keyed to a real repository's shas."""
    pulls = over.pop("pulls", [{"number": 453, "merged_at": "x", "merge_commit_sha": sha,
                                "base": {"ref": "main", "sha": before}, "head": {"sha": head}}])
    inner = github(pulls=pulls, artifacts=over.pop("artifacts", [{"name": f"scope-{tree}", "expired": False}]), **over)

    def api(path: str):
        return inner(path.replace(sha, MERGE).replace(head, HEAD))
    return api


def test_a_push_that_merges_a_green_current_pull_request_starts_no_heavy_job(repo):
    before, sha, head, tree = merged(repo)
    rec = ask(repo, api=answers(before, sha, head, tree), event="push", before=before, sha=sha)
    assert rec["push"]["skip"] and not any(rec["jobs"].values()), rec
    assert "#453" in scope.summary(rec) and "is not repeated" in scope.summary(rec)


def test_a_push_whose_pull_request_ran_on_a_stale_base_is_built(repo):
    before, sha, head, tree = merged(repo)
    stale = [{"number": 453, "merged_at": "x", "merge_commit_sha": sha, "base": {"ref": "main", "sha": "a" * 40},
              "head": {"sha": head}}]
    rec = ask(repo, api=answers(before, sha, head, tree, pulls=stale), event="push", before=before, sha=sha)
    assert not rec["push"]["skip"] and all(rec["jobs"].values()), rec
    assert "stale base" in rec["push"]["reason"]


def test_a_direct_push_is_decided_by_its_paths_and_never_skipped(repo):
    before = git(repo, "rev-parse", "HEAD")
    put(repo, "client/shared/src/commonMain/kotlin/A.kt", "class C\n")
    git(repo, "commit", "-q", "-am", "straight to main")
    sha = git(repo, "rev-parse", "HEAD")
    rec = ask(repo, api=answers(before, sha, "0" * 39 + "1", "x", pulls=[]), event="push", before=before, sha=sha)
    assert not rec["push"]["skip"] and all(rec["jobs"].values()), rec
    assert "direct push" in rec["push"]["reason"]


def test_a_push_with_no_previous_head_and_a_manual_run_start_everything(repo):
    sha = git(repo, "rev-parse", "HEAD")
    rec = ask(repo, event="push", before=scope.ZERO, sha=sha)
    assert all(rec["jobs"].values()) and not rec["push"]["skip"]
    rec = ask(repo, event="push", before="1" * 40, sha=sha)                    # a force push: the old head is gone
    assert all(rec["jobs"].values()) and not rec["push"]["skip"] and rec["notes"]
    rec = ask(repo, event="workflow_dispatch")
    assert all(rec["jobs"].values()) and rec["push"] is None


def test_the_script_fails_when_it_cannot_decide_and_writes_what_the_workflow_reads(tmp_path, capsys):
    assert scope.main(["--event", "pull_request"]) == 2                        # no base, no head: not a guess
    assert "::error::scope:" in capsys.readouterr().out
    out, rec = tmp_path / "out.txt", tmp_path / "scope.json"
    paths = tmp_path / "paths.txt"
    paths.write_text("docs/a.md\nFSD/CSD/CSD-005-people.md\n", encoding="utf-8")
    assert scope.main(["--paths", str(paths), "--github-output", str(out), "--record", str(rec)]) == 0
    lines = out.read_text(encoding="utf-8").splitlines()
    assert lines == ["cards=true", "gradle=false", "ios=false", "wheels=false", "e2e=false", "tree="]
