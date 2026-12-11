"""CIRISClient as the harness's first caller (H3, H11): the caller workflow, its run spec and declaration, the setup
hook, and the generated copy of the reusable workflow that the caller has to use until CIRISHarness is a repository.

The copy is held byte for byte to harness/.github/workflows/harness.yml by packaging/check_harness_copy.py; the check
is run here, and shown red on a planted drift (an extra line, a changed line, a missing copy). The caller passes only
inputs the workflow takes, no secrets, read-only permissions, and a spec and a destination that exist. The hook's
apt goes through .github/actions/apt, and nothing it runs splices an expression into a shell line. The legs it
declares build only with what the hook and the harness export. The old gate stays where it is.
"""

from __future__ import annotations

import importlib.util
import re
import shutil
from pathlib import Path

import pytest
import yaml

import testing  # noqa: F401  (puts harness/src on the path)
from ciris_harness import harness_config as hc
from ciris_harness import platform_leg as pl
from ciris_harness import run_spec

ROOT = Path(__file__).resolve().parents[1]
WF = ROOT / ".github" / "workflows"
CALLER = WF / "harness-five-platform.yml"
HOOK = ROOT / ".github" / "actions" / "harness-platform" / "action.yml"


def _load(p: Path) -> dict:
    doc = yaml.safe_load(p.read_text(encoding="utf-8"))
    doc["on"] = doc.pop(True, doc.get("on"))
    return doc


def _check():
    spec = importlib.util.spec_from_file_location("check_harness_copy", ROOT / "packaging" / "check_harness_copy.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


# ── the generated copy ───────────────────────────────────────────────────────

def test_the_copy_is_the_source_byte_for_byte():
    chk = _check()
    assert chk.drift() == "", chk.drift()
    assert chk.main([]) == 0


def test_a_planted_drift_is_named_by_line(tmp_path):
    chk = _check()
    src = tmp_path / "harness.yml"
    shutil.copy(chk.SOURCE, src)
    copy = tmp_path / "copy.yml"
    text = src.read_text(encoding="utf-8")
    copy.write_text(text.replace("timeout-minutes: 120", "timeout-minutes: 360", 1), encoding="utf-8")
    why = chk.drift(src, copy)
    line = text.splitlines().index(next(x for x in text.splitlines() if "timeout-minutes: 120" in x)) + 1
    assert f"at line {line}" in why and "360" in why and "--write" in why
    copy.write_text(text + "# a hand edit\n", encoding="utf-8")
    assert "<end of file>" in chk.drift(src, copy)
    copy.write_bytes(src.read_bytes().replace(b"\n", b"\r\n"))
    assert "line endings" in chk.drift(src, copy)
    copy.unlink()
    assert "does not exist" in chk.drift(src, copy)


# ── the caller ───────────────────────────────────────────────────────────────

@pytest.fixture(scope="module")
def caller() -> dict:
    return _load(CALLER)


@pytest.fixture(scope="module")
def harness() -> dict:
    return _load(WF / "harness.yml")


def test_the_caller_uses_the_local_copy_with_inputs_it_takes(caller, harness):
    (job,) = caller["jobs"].values()
    assert job["uses"] == "./.github/workflows/harness.yml"
    assert set(job["with"]) <= set(harness["on"]["workflow_call"]["inputs"]), set(job["with"])
    assert job["permissions"] == {"contents": "read"} and caller["permissions"] == {"contents": "read"}
    assert "secrets" not in job and "secrets: inherit" not in CALLER.read_text(encoding="utf-8")
    assert (job["with"]["mode"], job["with"]["target"], job["with"]["model"]) == ("run", "new_id", "mock")
    assert "schedule" not in caller["on"], "an unproven caller must not run nightly"


def test_the_caller_says_why_the_copy_exists_and_when_it_goes():
    text = CALLER.read_text(encoding="utf-8")
    assert "GENERATED COPY" in text and "packaging/check_harness_copy.py" in text
    assert "WHEN CIRISHarness IS PUBLIC" in text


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


def test_the_old_gate_is_still_the_gate():
    old = _load(WF / "five-platform-live-qa.yml")
    assert {"linux-android", "macos-ios", "windows"} <= set(old["jobs"])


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
