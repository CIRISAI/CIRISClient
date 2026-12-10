"""H11, statically: the reusable workflow's `platform` job. Every step that can hang has its own limit (a hang must end
in a step, not in a lost runner, so the always() steps still upload); teardown runs under always() and calls both
the host's teardown and the engine's; the records and the evidence upload under always(), kept 14 days; nothing is
spliced into a shell line (not an input, not the matrix, not a step output: all of it through `env:`); no
`secrets: inherit`; the leg step's limit covers the slowest bring-up, the cap and teardown, so the engine's own
limits end it first; KVM only on the Android leg; the consumer's hook only when it has one. Each rule is shown red
once on a planted defect."""

from __future__ import annotations

import copy
import math
import re
from pathlib import Path

import pytest
import yaml

from ciris_harness import capped
from ciris_harness import platform_leg as pl

ROOT = Path(__file__).resolve().parents[1]
WF = ROOT / ".github" / "workflows" / "harness.yml"
RETENTION_DAYS = 14
HOOK = ".github/actions/harness-platform"


def load(text: str) -> dict:
    doc = yaml.safe_load(text)
    doc["on"] = doc.pop(True, doc.get("on"))
    return doc


@pytest.fixture(scope="module")
def text() -> str:
    return WF.read_text(encoding="utf-8")


@pytest.fixture(scope="module")
def job(text) -> dict:
    return load(text)["jobs"]["platform"]


def leg_step_minutes() -> int:
    """What the leg step must allow: the slowest kind's bring-up, the cap, and that kind's teardown."""
    return max(math.ceil((lim["boot"] + lim["install"] + lim[pl.TEARDOWN]) / 60) + capped.CAP_MINUTES
               for lim in pl.LIMITS_S.values())


def problems(job: dict, text: str) -> list[str]:
    out = []
    if re.search(r"^\s*secrets:\s*inherit", text, re.M):
        out.append("secrets: inherit")
    steps = job.get("steps") or []
    for i, s in enumerate(steps):
        name = s.get("name") or s.get("uses") or s.get("run", "")[:40]
        if "timeout-minutes" not in s:
            out.append(f"step {i} ({name}) has no timeout-minutes")
        elif s["timeout-minutes"] >= job.get("timeout-minutes", 0):
            out.append(f"step {i} ({name}) has a limit no shorter than the job's")
        if "${{" in str(s.get("run", "")):
            out.append(f"step {i} ({name}) splices an expression into a shell line")
        if "upload-artifact" in str(s.get("uses", "")):
            if s.get("if") != "always()":
                out.append(f"step {i} ({name}) uploads only on success")
            if (s.get("with") or {}).get("retention-days") != RETENTION_DAYS:
                out.append(f"step {i} ({name}) keeps its artifact other than {RETENTION_DAYS} days")
    tear = [s for s in steps if "ciris-harness platform teardown" in str(s.get("run", ""))]
    if not tear or any(s.get("if") != "always()" for s in tear):
        out.append("the host's teardown is not under if: always()")
    if not any("ciris-harness teardown" in str(s.get("run", "")) and s.get("if") == "always()" for s in steps):
        out.append("the engine's teardown is not under if: always()")
    uploads = [str((s.get("with") or {}).get("path")) for s in steps if "upload-artifact" in str(s.get("uses", ""))]
    for want in ("records/", "evidence/"):
        if want not in uploads:
            out.append(f"nothing uploads {want}")
    leg = [s for s in steps if "ciris-harness platform run" in str(s.get("run", ""))]
    if len(leg) != 1:
        out.append("there is not exactly one leg step")
    elif leg[0].get("timeout-minutes", 0) < leg_step_minutes():
        out.append(f"the leg step's limit is under the slowest bring-up + cap + teardown ({leg_step_minutes()} min)")
    kvm = [s for s in steps if "kvm" in str(s.get("run", ""))]
    if not kvm or any("matrix.leg.platform == 'android'" not in str(s.get("if")) for s in kvm):
        out.append("KVM is not enabled for, and only for, the Android leg")
    hook = [s for s in steps if s.get("uses") == f"./{HOOK}"]
    if not hook or any(f"hashFiles('{HOOK}/action.yml')" not in str(s.get("if")) for s in hook):
        out.append("the consumer's hook does not run only when the consumer has one")
    build = [s for s in steps if "ciris-harness platform build" in str(s.get("run", ""))]
    if not build:
        out.append("no build step (the consumer's declared command, through retry-on-fetch)")
    if (job.get("strategy") or {}).get("fail-fast") is not False:
        out.append("fail-fast is on: one red leg would cancel the other four")
    return out


def test_the_platform_job_breaks_no_rule(job, text):
    assert problems(job, text) == []


def test_each_rule_is_shown_red_once(job, text):
    def plant(mut, want, t=text):
        j = copy.deepcopy(job)
        mut(j)
        got = problems(j, t)
        assert any(want in p for p in got), (want, got)

    def step(j, needle):
        return next(s for s in j["steps"] if needle in str(s.get("run", "")) + str(s.get("uses", "")))

    plant(lambda j: step(j, "platform run").pop("timeout-minutes"), "has no timeout-minutes")
    plant(lambda j: step(j, "platform run").update({"timeout-minutes": 120}), "no shorter than the job's")
    plant(lambda j: step(j, "platform run").update({"timeout-minutes": 60}), "under the slowest bring-up")
    plant(lambda j: step(j, "platform teardown").update({"if": "success()"}), "host's teardown is not under")
    plant(lambda j: step(j, "platform teardown").update({"run": "ciris-harness platform teardown --leg x"}),
          "engine's teardown is not under")
    plant(lambda j: step(j, "platform run").update({"run": "ciris-harness platform run --leg '${{ toJSON(matrix.leg) }}'"}),
          "splices an expression into a shell line")
    plant(lambda j: step(j, "platform build").update({"run": "ciris-harness platform build --platform ${{ inputs.platforms }}"}),
          "splices an expression")
    plant(lambda j: step(j, "upload-artifact").update({"if": "failure()"}), "uploads only on success")
    plant(lambda j: [s for s in j["steps"] if "upload-artifact" in str(s.get("uses"))][1]["with"].update(
        {"retention-days": 90}), "other than 14 days")
    plant(lambda j: [s for s in j["steps"] if "upload-artifact" in str(s.get("uses"))][1]["with"].update(
        {"path": "shots/"}), "nothing uploads evidence/")
    plant(lambda j: step(j, "kvm").update({"if": "steps.decl.outputs.declared == 'true'"}), "KVM is not enabled")
    plant(lambda j: step(j, HOOK).update({"if": "steps.decl.outputs.declared == 'true'"}), "consumer's hook does not")
    plant(lambda j: j["strategy"].update({"fail-fast": True}), "fail-fast is on")
    plant(lambda j: None, "secrets: inherit", text + "\n    secrets: inherit\n")


def test_the_leg_reads_its_inputs_and_the_cap_from_the_environment(job):
    env = job["env"]
    for k, want in (("HARNESS_LEG", "toJSON(matrix.leg)"), ("HARNESS_SPEC", "inputs.spec"),
                    ("HARNESS_STRICTNESS", "inputs.strictness"), ("HARNESS_MODEL", "inputs.model"),
                    (capped.IDENTITY_TTL_ENV, "needs.resolve.outputs.ttl_s"),
                    (capped.DEADLINE_ENV, "needs.resolve.outputs.minutes")):
        assert want in str(env.get(k)), k
    assert job["defaults"]["run"]["shell"] == "bash"          # the Windows leg runs the same lines
    assert job["timeout-minutes"] == capped.JOB_TIMEOUT_MIN


def test_the_engine_s_limits_fit_inside_the_leg_step(job):
    (leg,) = [s for s in job["steps"] if "ciris-harness platform run" in str(s.get("run", ""))]
    for kind, lim in pl.LIMITS_S.items():
        assert (lim["boot"] + lim["install"]) / 60 + capped.CAP_MINUTES + lim[pl.TEARDOWN] / 60 \
            <= leg["timeout-minutes"], kind


# ── the agent's five-platform modular QA, as a caller ────────────────────────

AGENT = ROOT / "examples" / "agent"


def test_the_agent_s_modular_caller_uses_the_platform_job_with_known_inputs(text):
    wf = load(text)
    doc = load((AGENT / "five-platform-modular-caller.yml").read_text(encoding="utf-8"))
    (job,) = doc["jobs"].values()
    assert job["uses"] == "CIRISAI/CIRISHarness/.github/workflows/harness.yml@v1"
    assert set(job["with"]) <= set(wf["on"]["workflow_call"]["inputs"])
    assert set(job["secrets"]) <= set(wf["on"]["workflow_call"]["secrets"]) and job["permissions"] == {"contents": "read"}
    assert (job["with"]["mode"], job["with"]["target"]) == ("suite", "${{ inputs.modules }}")
    raw = (AGENT / "five-platform-modular-caller.yml").read_text(encoding="utf-8")
    for method in (*pl.STEPS, pl.TEARDOWN):
        assert re.search(rf"^#\s+{method}\(leg, t\)", raw, re.M), f"the caller does not say what {method} must do"


def test_the_agent_s_spec_and_declaration_are_ones_the_engine_takes():
    from ciris_harness import run_spec
    spec = run_spec.load(AGENT / "five_platform_modular.yaml")
    for p in pl.PLATFORMS:
        suites = pl.platform_suites(spec, p)
        assert list(suites) == ["setup", "modular"] and suites["modular"]["needs"] == ["setup"]
    argv = pl.expand(spec["suites"]["modular"]["cmd"], {"python": "py", "target": "auth agent", "evidence": "e",
                                                         "incidents_log": "i.log"})
    assert argv[3:5] == ["auth", "agent"]
    decl = pl.load_declaration(AGENT / "legs" / "harness_legs.yaml")
    assert set(decl["legs"]) == set(pl.PLATFORMS)
