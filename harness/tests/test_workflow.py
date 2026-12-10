"""H3 + H18: the reusable workflow, checked statically. It parses; it takes at most 25 inputs, and the same inputs
as `resolve` reads; every job has `timeout-minutes`; every mesh-holding job's literal is capped.JOB_TIMEOUT_MIN
(bring-up + cap + teardown) and sets the TTL and the mesh minutes from `resolve`; teardown and the record uploads
run under `always()`, kept 14 days; one mesh per repository, queued; secrets named, never `secrets: inherit`; no
input spliced into a shell line. The examples are checked against it. Each check is planted red once."""

from __future__ import annotations

import copy
import json
import re
from pathlib import Path

import pytest
import yaml

import ciris_harness
from ciris_harness import capped
from ciris_harness import harness_config as hc
from ciris_harness import resolve as r
from ciris_harness import run_spec

ROOT = Path(__file__).resolve().parents[1]
WF = ROOT / ".github" / "workflows" / "harness.yml"
EXAMPLES = ROOT / "examples"
MESH_JOBS = ("mesh", "platform")
RETENTION_DAYS = 14


def load(p: Path) -> dict:
    doc = yaml.safe_load(p.read_text(encoding="utf-8"))
    doc["on"] = doc.pop(True, doc.get("on"))         # YAML 1.1 reads the key `on` as True
    return doc


@pytest.fixture(scope="module")
def wf() -> dict:
    return load(WF)


def problems(wf: dict, text: str) -> list[str]:
    """Every rule the workflow breaks, by name (the planted reds below go through this same function)."""
    out = []
    call, disp = wf["on"].get("workflow_call") or {}, wf["on"].get("workflow_dispatch") or {}
    for name, trig in (("workflow_call", call), ("workflow_dispatch", disp)):
        n = len(trig.get("inputs") or {})
        if n > r.MAX_INPUTS:
            out.append(f"{name} has {n} inputs (at most {r.MAX_INPUTS})")
    if re.search(r"^\s*secrets:\s*inherit", text, re.M):
        out.append("secrets: inherit")
    for jname, job in (wf.get("jobs") or {}).items():
        if "timeout-minutes" not in job:
            out.append(f"job {jname} has no timeout-minutes")
        for step in job.get("steps") or []:
            if "${{ inputs." in str(step.get("run", "")):
                out.append(f"job {jname} splices an input into a shell line: {step.get('name') or step['run'][:40]}")
            if "upload-artifact" in str(step.get("uses", "")):
                if "always()" not in str(step.get("if", "")):
                    out.append(f"job {jname} uploads its records only on success")
                if (step.get("with") or {}).get("retention-days") != RETENTION_DAYS:
                    out.append(f"job {jname} keeps its records other than {RETENTION_DAYS} days")
        if "concurrency" in job and "strategy" in job:
            out.append(f"job {jname} puts a concurrency group on a matrix (pending legs cancel each other)")
    for jname in MESH_JOBS:
        if jname not in (wf.get("jobs") or {}):
            continue                                     # a caller holds no mesh itself
        job = wf["jobs"][jname]
        if job.get("timeout-minutes") != capped.JOB_TIMEOUT_MIN:
            out.append(f"job {jname} timeout-minutes is {job.get('timeout-minutes')}, not capped.JOB_TIMEOUT_MIN")
        env = job.get("env") or {}
        if "needs.resolve.outputs.ttl_s" not in str(env.get(capped.IDENTITY_TTL_ENV)):
            out.append(f"job {jname} does not set {capped.IDENTITY_TTL_ENV} from resolve")
        if "needs.resolve.outputs.minutes" not in str(env.get(capped.DEADLINE_ENV)):
            out.append(f"job {jname} does not set {capped.DEADLINE_ENV} from resolve")
        tear = [s for s in job.get("steps") or [] if "ciris-harness teardown" in str(s.get("run", ""))]
        if not tear or any(s.get("if") != "always()" for s in tear):
            out.append(f"job {jname} has no teardown under if: always()")
    conc = wf.get("concurrency") or {}
    if "github.repository" not in str(conc.get("group")) or conc.get("cancel-in-progress") is not False:
        out.append("no per-repository, queued concurrency group")
    return out


def test_it_parses_and_breaks_no_rule(wf):
    assert problems(wf, WF.read_text(encoding="utf-8")) == []


def test_each_rule_is_shown_red_once(wf):
    text = WF.read_text(encoding="utf-8")
    plants = []
    w = copy.deepcopy(wf)
    w["on"]["workflow_dispatch"]["inputs"].update({f"extra{i}": {"type": "string"} for i in range(2)})
    plants.append((w, text, "workflow_dispatch has 26 inputs"))
    plants.append((wf, text + "\n    secrets: inherit\n", "secrets: inherit"))
    w = copy.deepcopy(wf)
    del w["jobs"]["verdict"]["timeout-minutes"]
    plants.append((w, text, "job verdict has no timeout-minutes"))
    w = copy.deepcopy(wf)
    w["jobs"]["mesh"]["timeout-minutes"] = 75
    plants.append((w, text, "job mesh timeout-minutes is 75"))
    w = copy.deepcopy(wf)
    next(s for s in w["jobs"]["platform"]["steps"] if "teardown" in str(s.get("run")))["if"] = "success()"
    plants.append((w, text, "job platform has no teardown under if: always()"))
    w = copy.deepcopy(wf)
    del w["jobs"]["mesh"]["env"][capped.IDENTITY_TTL_ENV]
    plants.append((w, text, f"job mesh does not set {capped.IDENTITY_TTL_ENV}"))
    w = copy.deepcopy(wf)
    w["jobs"]["gate"]["steps"][-2]["run"] = "ciris-harness mesh --kind gate --target ${{ inputs.target }}"
    plants.append((w, text, "job gate splices an input into a shell line"))
    w = copy.deepcopy(wf)
    w["jobs"]["platform"]["concurrency"] = {"group": "x"}
    plants.append((w, text, "puts a concurrency group on a matrix"))
    w = copy.deepcopy(wf)
    w["concurrency"]["cancel-in-progress"] = True
    plants.append((w, text, "no per-repository, queued concurrency group"))
    w = copy.deepcopy(wf)
    w["jobs"]["resolve"]["steps"][-1]["with"]["retention-days"] = 90
    plants.append((w, text, "keeps its records other than 14 days"))
    for w, t, want in plants:
        got = problems(w, t)
        assert any(want in p for p in got), (want, got)


def test_the_inputs_are_the_ones_resolve_reads_with_the_same_defaults(wf):
    call = wf["on"]["workflow_call"]["inputs"]
    disp = wf["on"]["workflow_dispatch"]["inputs"]
    assert set(disp) == set(call) | {"consumer"} and set(disp) == set(r.DEFAULTS)
    assert len(disp) == 24 and len(call) == 23
    for k, spec in call.items():
        assert spec["default"] == r.DEFAULTS[k], k
    assert disp["consumer"]["required"] is True
    assert disp["mode"]["options"] == list(r.MODES) and disp["capture"]["options"] == list(r.CAPTURE)
    assert call["duration_minutes"] == {"type": "number", "default": capped.DEFAULT_MINUTES}


def test_the_jobs_outputs_and_secrets(wf):
    assert set(wf["jobs"]) == {"resolve", "gate", "mesh", "platform", "verdict"}
    assert wf["jobs"]["verdict"]["if"] == "always()"
    assert set(wf["jobs"]["verdict"]["needs"]) == {"resolve", "gate", "mesh", "platform"}
    assert set(wf["on"]["workflow_call"]["outputs"]) == {"verdict", "record", "record_sha256", "known_red"}
    assert all(s == {"required": False} for s in wf["on"]["workflow_call"]["secrets"].values())
    assert wf["permissions"] == {"contents": "read"}


def test_the_job_literal_is_the_engines_and_bounds_bring_up_mesh_and_teardown(wf):
    assert capped.job_timeout_holds()
    assert all(wf["jobs"][j]["timeout-minutes"] == capped.JOB_TIMEOUT_MIN for j in MESH_JOBS)


def test_the_workflow_installs_the_engine_it_was_released_with(wf):
    assert wf["env"]["HARNESS_VERSION"] == ciris_harness.__version__


# ── the examples ─────────────────────────────────────────────────────────────

CALLERS = sorted(EXAMPLES.glob("*/harness-caller.yml"))


def test_there_is_a_caller_for_each_consumer():
    assert [p.parent.name for p in CALLERS] == ["agent", "client", "edge", "server"]


@pytest.mark.parametrize("path", CALLERS, ids=lambda p: p.parent.name)
def test_each_caller_uses_the_workflow_with_known_inputs_and_named_secrets(wf, path):
    text = path.read_text(encoding="utf-8")
    doc = load(path)
    assert problems({"on": {}, "jobs": {}, "concurrency": {"group": "github.repository", "cancel-in-progress": False}},
                    text) == []
    (job,) = doc["jobs"].values()
    assert job["uses"] == "CIRISAI/CIRISHarness/.github/workflows/harness.yml@v1"
    assert "permissions" in job and job["permissions"]["contents"] == "read"
    assert set(job["with"]) <= set(wf["on"]["workflow_call"]["inputs"]), set(job["with"])
    secrets = job.get("secrets")
    assert secrets is None or (isinstance(secrets, dict)
                               and set(secrets) <= set(wf["on"]["workflow_call"]["secrets"]))


@pytest.mark.parametrize("path", sorted(EXAMPLES.glob("*/ciris-harness.json")), ids=lambda p: p.parent.name)
def test_each_manifest_is_a_version_2_manifest_the_engine_reads(path):
    doc = hc.load_manifest(path)
    assert doc["harness"] == 2 and doc["host"].startswith("CIRIS")


@pytest.mark.parametrize("path", sorted(EXAMPLES.glob("*/*.yaml")), ids=lambda p: p.name)
def test_each_run_spec_validates(path):
    run_spec.validate(yaml.safe_load(path.read_text(encoding="utf-8")), str(path))


def test_the_client_example_is_this_repos_manifest():
    mine = ROOT.parent / "ciris-harness.json"
    if mine.is_file():
        assert json.loads(mine.read_text(encoding="utf-8")) == \
            json.loads((EXAMPLES / "client" / "ciris-harness.json").read_text(encoding="utf-8"))


# ── the mesh job does the work (H4, H5, H7, H19) ─────────────────────────────

def mesh_problems(wf: dict) -> list[str]:
    """The mesh job runs the engine's provider in the consumer's checkout, before teardown, on one work directory
    under the runner temp that teardown is then pointed at; it reads release assets and fixtures with the caller's
    token and no secret; the verdict job publishes the known reds the suites reported."""
    out = []
    job = wf["jobs"]["mesh"]
    steps = job.get("steps") or []
    hold = [s for s in steps if "ciris-harness mesh --kind mesh" in str(s.get("run", ""))]
    tear = [s for s in steps if "ciris-harness teardown" in str(s.get("run", ""))]
    if len(hold) != 1:
        return ["the mesh job has no single `ciris-harness mesh --kind mesh` step"]
    h = hold[0]
    if "matrix.chunk" not in str((h.get("env") or {}).get("CHUNK")):
        out.append("the mesh step is not given its matrix chunk")
    work = str((h.get("env") or {}).get("HARNESS_WORK"))
    if "runner.temp" not in work:
        out.append("the mesh step's homes are not under the runner temp")
    if tear and str((tear[0].get("env") or {}).get("HARNESS_WORK")) != work:
        out.append("teardown is pointed at another work directory than the mesh step")
    if tear and steps.index(tear[0]) < steps.index(h):
        out.append("teardown runs before the mesh step")
    if not any("actions/checkout" in str(s.get("uses", "")) for s in steps[:steps.index(h)]):
        out.append("the mesh step does not run in the consumer's checkout")
    if "github.token" not in str((job.get("env") or {}).get("GH_TOKEN")):
        out.append("the mesh job has no GH_TOKEN for release assets and fixtures")
    if any("secrets." in str(v) for v in (job.get("env") or {}).values()):
        out.append("the mesh job carries a secret")
    if "steps.v.outputs.known_red" not in str((wf["jobs"]["verdict"].get("outputs") or {}).get("known_red")):
        out.append("the verdict job does not publish known_red")
    return out


def install_problems(wf: dict) -> list[str]:
    """Every job installs the engine through the one shared snippet, and the snippet is the only place that names
    the release: four copies of an install drift (one used the consumer's harness/, three did not)."""
    out = []
    snippet = str((wf.get("env") or {}).get("HARNESS_INSTALL", ""))
    if "./harness" not in snippet or "CIRISHarness@v${HARNESS_VERSION}" not in snippet:
        out.append("HARNESS_INSTALL does not prefer the consumer's harness/ and fall back to the release")
    for jname, job in (wf.get("jobs") or {}).items():
        runs = [str(s.get("run", "")) for s in job.get("steps") or []]
        if not any(r.strip() == 'eval "$HARNESS_INSTALL"' for r in runs):
            out.append(f"job {jname} does not install through HARNESS_INSTALL")
        if any("pip install" in r and "ciris-harness" in r for r in runs):
            out.append(f"job {jname} installs the engine its own way")
    return out


def test_every_job_installs_the_engine_one_way(wf):
    assert install_problems(wf) == []
    w = copy.deepcopy(wf)
    w["jobs"]["verdict"]["steps"][1]["run"] = 'python3 -m pip install "ciris-harness @ git+https://x@v1"'
    got = install_problems(w)
    assert "job verdict does not install through HARNESS_INSTALL" in got and \
        "job verdict installs the engine its own way" in got
    w = copy.deepcopy(wf)
    w["env"]["HARNESS_INSTALL"] = 'python3 -m pip install "ciris-harness @ git+https://x@v${HARNESS_VERSION}"'
    assert any("prefer the consumer's harness/" in p for p in install_problems(w))


def test_the_mesh_job_runs_the_provider_and_hands_teardown_its_work(wf):
    assert mesh_problems(wf) == []


def test_each_mesh_job_rule_is_shown_red_once(wf):
    def plant(fn, want):
        w = copy.deepcopy(wf)
        fn(w)
        got = mesh_problems(w)
        assert any(want in p for p in got), (want, got)

    def step(w, text):
        return next(s for s in w["jobs"]["mesh"]["steps"] if text in str(s.get("run", "")))
    plant(lambda w: step(w, "--kind mesh")["env"].update(HARNESS_WORK="/home/runner/harness"),
          "homes are not under the runner temp")
    plant(lambda w: step(w, "teardown")["env"].update(HARNESS_WORK="${{ runner.temp }}/other"),
          "teardown is pointed at another work directory")
    plant(lambda w: w["jobs"]["mesh"]["steps"].reverse(), "teardown runs before the mesh step")
    plant(lambda w: w["jobs"]["mesh"]["env"].pop("GH_TOKEN"), "no GH_TOKEN")
    plant(lambda w: w["jobs"]["mesh"]["env"].update(K="${{ secrets.OPENROUTER_API_KEY }}"), "carries a secret")
    plant(lambda w: step(w, "--kind mesh")["env"].update(CHUNK="{}"), "not given its matrix chunk")
    plant(lambda w: w["jobs"]["verdict"]["outputs"].update(known_red="[]"), "does not publish known_red")
    plant(lambda w: w["jobs"]["mesh"]["steps"].pop(0), "does not run in the consumer's checkout")


def test_the_server_and_agent_examples_are_suite_and_roll_callers_whose_specs_the_engine_reads():
    server = load(EXAMPLES / "server" / "harness-caller.yml")["jobs"]
    assert {j["with"]["mode"] for j in server.values()} == {"suite"}
    for p in (EXAMPLES / "server" / "native.yaml", EXAMPLES / "server" / "longjump.yaml",
              EXAMPLES / "agent" / "longjump.yaml"):
        spec = run_spec.load(p)
        assert spec.get("suites") or spec.get("roll"), p
    native_case = run_spec.load(EXAMPLES / "server" / "seat-peer-memory.yaml")
    assert native_case["scenario"]["name"] == "seat_peer_memory"
    assert native_case["known_red"][0]["versions"] == ["0.6.7"]
    via_suite = run_spec.load(EXAMPLES / "server" / "seat-peer-memory-suite.yaml")
    assert "harness.native seat_peer_memory" in via_suite["suites"]["seat_peer_memory"]["cmd"]
    for p in (EXAMPLES / "server" / "longjump-caller.yml", EXAMPLES / "agent" / "harness-caller.yml"):
        (job,) = load(p)["jobs"].values()
        assert job["with"]["mode"] == "roll" and job["permissions"]["actions"] == "read"
