"""CIRISClient as the harness's first caller (H3, H11): the caller workflow, its run spec and declaration, and the
setup hook.

The reusable workflow is CIRISAI/CIRISHarness's, at the tag testing/requirements.txt pins (the caller's `uses:`
names the same tag; testing/test_harness_layering.py holds the two together). The caller passes only inputs that
workflow takes, read from a checkout of CIRISHarness at that tag named by CIRIS_HARNESS_CHECKOUT (build.yml clones
it; locally: git clone --branch v<pin> https://github.com/CIRISAI/CIRISHarness), no secrets, read-only permissions,
and a spec and a destination that exist. The hook's apt goes through .github/actions/apt, and nothing it runs splices
an expression into a shell line. The legs it declares build only with what the hook and the harness export. It is
the gate now: five-platform-live-qa.yml and its runner are retired, and the caller runs nightly.
"""

from __future__ import annotations

import os
import re
from pathlib import Path

import pytest
import yaml

import testing  # noqa: F401  (a missing engine fails naming its install command)
from ciris_harness import harness_config as hc
from ciris_harness import platform_leg as pl
from ciris_harness import run_spec

ROOT = Path(__file__).resolve().parents[1]
WF = ROOT / ".github" / "workflows"
CALLER = WF / "harness-five-platform.yml"
HOOK = ROOT / ".github" / "actions" / "harness-platform" / "action.yml"
UPSTREAM = "CIRISAI/CIRISHarness/.github/workflows/harness.yml@v"


def _load(p: Path) -> dict:
    doc = yaml.safe_load(p.read_text(encoding="utf-8"))
    doc["on"] = doc.pop(True, doc.get("on"))
    return doc


def _pin() -> str:
    (pin,) = re.findall(r"CIRISHarness@v(\d+\.\d+\.\d+)", (ROOT / "testing" / "requirements.txt").read_text("utf-8"))
    return pin


# ── the caller ───────────────────────────────────────────────────────────────

@pytest.fixture(scope="module")
def caller() -> dict:
    return _load(CALLER)


@pytest.fixture(scope="module")
def harness() -> dict:
    """The reusable workflow at the pinned tag, from a CIRISHarness checkout. In CI the checkout is required."""
    co = os.environ.get("CIRIS_HARNESS_CHECKOUT", "")
    if not co:
        if os.environ.get("GITHUB_ACTIONS") == "true":
            pytest.fail("CIRIS_HARNESS_CHECKOUT is not set: build.yml clones CIRISHarness at the pinned tag for this test")
        pytest.skip("set CIRIS_HARNESS_CHECKOUT to a checkout of CIRISHarness at the pinned tag")
    doc = _load(Path(co) / ".github" / "workflows" / "harness.yml")
    assert doc["env"]["HARNESS_VERSION"] == _pin(), (co, doc["env"]["HARNESS_VERSION"], "is not the pinned tag")
    return doc


def test_the_caller_uses_the_pinned_upstream_workflow_with_inputs_it_takes(caller, harness):
    (job,) = caller["jobs"].values()
    assert job["uses"] == UPSTREAM + _pin()
    assert set(job["with"]) <= set(harness["on"]["workflow_call"]["inputs"]), set(job["with"])
    assert job["permissions"] == {"contents": "read"} and caller["permissions"] == {"contents": "read"}
    assert "secrets" not in job and "secrets: inherit" not in CALLER.read_text(encoding="utf-8")
    assert (job["with"]["mode"], job["with"]["target"], job["with"]["model"]) == ("run", "new_id", "mock")
    # The gate now: nightly, as five-platform-live-qa.yml was. `schedule` has no inputs, so every input the caller
    # forwards falls back to a literal (an empty `platforms` would run no leg at all).
    assert [s["cron"] for s in caller["on"]["schedule"]] == ["0 6 * * *"]
    assert job["with"]["platforms"].endswith("|| 'all' }}") and job["with"]["duration_minutes"].endswith("|| '50') }}")
    assert job["with"]["server"].endswith("|| 'pin' }}")


def test_the_copy_is_gone_and_the_caller_says_where_the_workflow_comes_from():
    assert not (WF / "harness.yml").exists(), "the generated copy came back; the caller uses CIRISHarness's"
    assert not (ROOT / "packaging" / "check_harness_copy.py").exists()
    text = CALLER.read_text(encoding="utf-8")
    assert "testing/requirements.txt" in text and "GENERATED COPY" not in text


def test_the_spec_and_destination_the_caller_names_exist(caller):
    (job,) = caller["jobs"].values()
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    spec = run_spec.load(run_spec.find(job["with"]["spec"], cfg.runs, ROOT))
    from ciris_harness import card_plan as cp
    names = set(cp.Journey(cfg=cfg).ov.destinations)
    assert job["with"]["target"] in names, sorted(names)
    for p in pl.PLATFORMS:
        assert "flows" in pl.platform_suites(spec, p), p


def test_every_placeholder_a_suite_uses_is_one_the_leg_provides():
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    spec = run_spec.load(cfg.runs / "five_platform.yaml")
    engine = {"python", "platform", "kind", "test_url", "node_url", "work", "evidence", "records", "target"}
    host = {"node_binary", "client_platform"}           # platform_host.ClientPlatform.install sets these
    for name, s in spec["suites"].items():
        used = set(re.findall(r"\{([a-z_]+)\}", s["cmd"] + s.get("report", "")))
        assert used <= engine | host, (name, used - engine - host)


def test_the_old_gate_is_retired_and_its_runner_with_it():
    assert not (WF / "five-platform-live-qa.yml").exists(), "the caller is the gate; the old workflow came back"
    gone = ("call_video", "optional_skips", "build_qa_gallery", "agent_version", "secret_scan", "setup_outcomes")
    assert [m for m in gone if (ROOT / "testing" / "gate" / f"{m}.py").exists()] == []
    assert not (ROOT / ".github" / "actions" / "ciris-node").exists()
    assert not (ROOT / ".github" / "actions" / "ciris-agent").exists()


# ── the declaration and the hook ─────────────────────────────────────────────

def test_the_declaration_covers_five_platforms_and_builds_with_what_is_exported():
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    decl = pl.load_declaration(cfg.platform_legs)
    assert set(decl["legs"]) == set(pl.PLATFORMS)
    hook = HOOK.read_text(encoding="utf-8")
    exported = set(re.findall(r'echo "([A-Z_]+)=', hook)) | set(re.findall(r"^\s+echo \"([A-Z_]+)=", hook, re.M))
    harness = set(pl._server_vars({}).keys()) | {"HARNESS_PLATFORM", "HARNESS_LEG_KIND"}
    for p, body in decl["legs"].items():
        if body.get("build"):
            needed = set(re.findall(r"\$\{([A-Z_]+)\}", body["build"]))
            assert needed <= exported | harness, (p, needed - exported - harness)
            assert pl.expand_env(body["build"], {k: "x" for k in exported | harness})
    assert {"CIRIS_IOS_APP", "CIRIS_IOS_UDID", "CIRIS_IOS_EMBEDDED"} <= exported


def test_the_hook_uses_the_hardened_apt_and_splices_nothing_into_a_shell_line():
    doc = yaml.safe_load(HOOK.read_text(encoding="utf-8"))
    steps = doc["runs"]["steps"]
    assert doc["runs"]["using"] == "composite"
    for s in steps:
        assert "inputs.platform ==" in str(s.get("if")), s
        assert "${{" not in str(s.get("run", "")), s.get("run", "")[:80]
        assert "apt-get" not in str(s.get("run", "")), "apt goes through ./.github/actions/apt"
    assert any(s.get("uses") == "./.github/actions/apt" for s in steps)
    assert any(s.get("uses") == "./.github/actions/ios-sim-app" for s in steps)
    assert doc["inputs"]["platform"]["required"] is True


def test_the_manifest_names_the_declaration_and_the_runs_and_the_adapter_registers_a_platform():
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    assert cfg.platform_legs.name == "harness_legs.yaml" and cfg.runs.name == "harness_runs"
    from testing.gate import host_adapters
    from ciris_harness import harness_ports as ports
    ports.reset()
    try:
        h = host_adapters.register_host()
        for p in pl.PLATFORMS:
            assert isinstance(h.platform(p), pl.PlatformHost), p
    finally:
        ports.reset()
