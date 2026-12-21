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
    # mode: the gate's `run` unless a dispatch asks for a scene; a schedule has no inputs and so runs the gate
    mode = caller["on"]["workflow_dispatch"]["inputs"]["mode"]
    assert (mode["default"], mode["options"]) == ("run", ["run", "scene"])
    assert job["with"]["mode"] == "${{ inputs.mode || 'run' }}"
    # target: the first run's destination, the with-AI one on a with-AI leg; a schedule has no inputs and runs new_id
    assert job["with"]["target"] == "${{ inputs.model == 'mock:llm' && 'new_id_with_agent' || 'new_id' }}"
    assert _default(job["with"]["target"]) == "new_id"
    # model: node-only (`mock`) unless a dispatch asks for the with-AI legs on the mock model (CIRISClient#542). A
    # provider's model is not offered: no secret is passed, so it could only be refused. A schedule runs `mock`.
    model = caller["on"]["workflow_dispatch"]["inputs"]["model"]
    assert (model["type"], model["default"], model["options"]) == ("choice", "mock", ["mock", "mock:llm"])
    assert job["with"]["model"] == "${{ inputs.model || 'mock' }}" and _default(job["with"]["model"]) == "mock"
    # the spec names the agent: the caller leaves `agent` at the reusable workflow's default, so the spec wins
    assert job["with"]["agent"] == "none" == harness["on"]["workflow_call"]["inputs"]["agent"]["default"]
    assert harness["on"]["workflow_call"]["inputs"]["model"]["default"] == "mock"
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


def _default(expr: str) -> str:
    """`${{ inputs.x || 'five_platform' }}` -> five_platform: what a schedule (no inputs) runs."""
    (d,) = re.findall(r"\|\| '([^']*)' \}\}$", expr)
    return d


def test_the_spec_and_destination_the_caller_names_exist(caller):
    (job,) = caller["jobs"].values()
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    name = _default(job["with"]["spec"])
    assert name == caller["on"]["workflow_dispatch"]["inputs"]["spec"]["default"] == "five_platform"
    spec = run_spec.load(run_spec.find(name, cfg.runs, ROOT))
    from ciris_harness import card_plan as cp
    names = set(cp.Journey(cfg=cfg).ov.destinations)
    targets = re.findall(r"'([a-z_]+)'", job["with"]["target"])
    assert targets == ["new_id_with_agent", "new_id"] and set(targets) <= names, (targets, sorted(names))
    for p in pl.PLATFORMS:
        assert "flows" in pl.platform_suites(spec, p), p


def test_capture_and_a_b_are_forwarded_and_off_on_a_schedule(caller):
    """The caller forwards capture, ab and ab_variant; a schedule (no inputs) runs none of them."""
    (job,) = caller["jobs"].values()
    inputs = caller["on"]["workflow_dispatch"]["inputs"]
    assert inputs["capture"]["options"] == ["none", "stills", "clips", "marketing"]
    assert _default(job["with"]["capture"]) == inputs["capture"]["default"] == "none"
    for k in ("ab", "ab_variant"):
        assert job["with"][k] == f"${{{{ inputs.{k} || '' }}}}" and inputs[k]["default"] == ""
    assert len(inputs) <= 25, "workflow_dispatch takes at most 25 inputs"


def test_the_demo_variant_a_b_spec_resolves_on_every_leg():
    """testing/gate/harness_runs/demo_variant_ab.yaml: one device that names no platform, so it is the app on every
    leg (CIRISClient#541 ran it on Linux and Android); two stills, the first on the You step; arm B is
    CIRIS_VARIANT_DEMO=on, the variant the app knows (UxVariants.DEMO)."""
    from ciris_harness import ab, capture
    from ciris_harness import card_plan as cp
    from ciris_harness import first_run as fr
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    spec = run_spec.load(run_spec.find("demo_variant_ab", cfg.runs, ROOT))
    legs = ["linux", "macos", "windows", "android", "ios"]
    assert capture.stills_problems(spec, legs) == []
    assert {p: capture.leg_device(spec, p) for p in legs} == {p: ("app", "") for p in legs}
    assert [s["name"] for s in spec["stills"]] == ["you_step", "done"]
    # `after: 3` is the You step: a first run's plan has no window, so it is the same step on a desktop and a phone
    plan = cp.plan(cp.Journey(cfg=cfg), "new_id", texts={**fr.DEFAULT_TEXTS, "confirm": fr.DEFAULT_TEXTS["password"]},
                   context={"mode": "node"})
    third = plan.steps[spec["stills"][0]["after"] - 1]
    assert (third.card, third.inst) == ("CSD-083", "use_local"), third.label
    assert ab.from_spec(spec["ab"]) == ("", {"CIRIS_VARIANT_DEMO": "on"})
    assert ab.parse_variant("CIRIS_VARIANT_DEMO=on") == {"CIRIS_VARIANT_DEMO": "on"}
    assert spec["devices"]["app"]["destination"] in set(cp.Journey(cfg=cfg).ov.destinations)
    kt = ROOT / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/testing/UxVariants.kt"
    assert 'const val DEMO = "DEMO"' in kt.read_text(encoding="utf-8")


def _still_steps(spec: dict, sp) -> dict:
    """{still: the step its camera takes it after}, as stills.Camera does on each device's own leg: an act at the
    first step on it on that device, the node's answer to an act (`{act, answered: true}`, CIRISHarness#82) at the
    first settled answer after it, a number at that step (None: that step is another device's), `end` at the
    device's last step."""
    from ciris_harness import stills  # noqa: PLC0415
    out = {}
    for s in spec["stills"]:
        mine = [st for st in sp.steps if st.device == s["device"]]
        after = s.get("after", "end")
        if stills.answered_form(after):
            n, why = stills.answered_step(after, mine)
            out[s["name"]] = next((st for st in mine if st.n == n), None) if n is not None else None
            assert n is not None, (s["name"], why)
        else:
            out[s["name"]] = mine[-1] if after == "end" else next(
                (st for st in mine if stills.after_matches(after, st)), None)
    return out


#: What each still of the add-a-device scene is taken after, on its own device: (card, kind, instance or member).
ADD_DEVICE_STILLS = {
    "owner_code": ("CSD-094", "read", "device_contact_code"),
    "phone_first_step": ("CSD-083", "press", "you_add_device"),
    "phone_match": ("CSD-093", "answer", "join"),            # kind=joined: the node's second answer to `join`
    "owner_match": ("CSD-094", "press", "device_approve_open"),
    "owner_approved": ("CSD-094", "answer", "requests"),     # phase=confirmed: the answer to the approval
    "phone_done": ("-", "signout", None),
    "owner_end": ("-", "signout", None),
}


def _assert_add_device_stills(spec: dict, sp) -> None:
    """Every still lands on the step it means, under whichever shell planned the run: none is a step number, so
    none moves with the plan's length (CIRISHarness#74 for acts, #82 for the node's answer to an act)."""
    from ciris_harness import stills  # noqa: PLC0415
    assert stills.plan_problems(spec, sp.steps) == []
    got = _still_steps(spec, sp)
    for name, (card, kind, what) in ADD_DEVICE_STILLS.items():
        st = got[name]
        assert st is not None and st.device == next(s["device"] for s in spec["stills"] if s["name"] == name), name
        assert (st.card, st.kind, st.inst if kind != "answer" else st.member) == (card, kind, what), (name, st.label)
    assert "kind=joined" in got["phone_match"].label and "phase=confirmed" in got["owner_approved"].label
    # the two named by the node's answer are after the press a person takes, and after that act's own answer
    by_n = {st.n: st for st in sp.steps}
    assert by_n[got["phone_match"].n - 2].inst == "send" and by_n[got["phone_match"].n - 1].member == "send"
    assert by_n[got["owner_approved"].n - 1].inst == "device_approve"
    assert not [s["name"] for s in spec["stills"] if isinstance(s.get("after"), int)], "no still is a step number"


@pytest.mark.parametrize("variant", ["circles", "control", "destinations"])   # GRID; DESTINATIONS, the default twice
def test_the_add_a_device_scene_is_planned_by_the_cards_across_a_desktop_and_a_phone(variant, monkeypatch):
    """testing/gate/harness_runs/ux_before_add_device.yaml, the "before" of the UX refactor's acceptance task "add
    a second device" (CIRISClient#385): a desktop to `new_id`, a phone to `add_device` of it, cut into beats. The
    steps are the cards'; a beat that names an act the cards do not plan is refused by the planner here, as it is
    by resolve. Laid over its two legs, the device of the first beat coordinates and the other is its worker.

    Under each shell (`variant`, CIRIS_VARIANT_SHELL as a B leg exports it): the approver reaches CSD-094 by that
    shell's presses (CIRISHarness#74), so the steps move and the stills named by act do not."""
    from ciris_harness import capture, crossrun
    from ciris_harness import scene as sc
    from testing.gate import host_adapters, nav_map
    monkeypatch.setenv("CIRIS_VARIANT_SHELL", variant)
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    spec = run_spec.load(run_spec.find("ux_before_add_device", cfg.runs, ROOT))
    assert "ab" not in spec, "the same spec is both arms of an A/B: it names no arm B of its own"
    devices = spec["devices"]
    assert (devices["a"]["platform"], devices["a"]["destination"]) == ("linux", "new_id")
    assert (devices["b"]["platform"], devices["b"]["destination"], devices["b"]["of"]) == ("android", "add_device", "a")
    assert all(d["answers"]["visible"] is False for d in devices.values()), "a test device is not announced"
    sp = sc.plan(spec, sc.card_planner(cfg))
    cut = {b.name: (b.device, b.first, b.last) for b in sp.beats}
    by_n = {s.n: s for s in sp.steps}
    # each beat ends on the step it names, on the device it names, and the beats cover the plan in order
    assert [b.name for b in sp.beats] == ["owner_makes_id", "owner_shows_code", "phone_first_step",
                                          "phone_sends_code", "same_number_and_words", "owner_approves",
                                          "phone_finishes", "both_landed", "end"]
    driven = [b for b in sp.beats if b.kind != "wait"]
    assert [b.first for b in driven][1:] == [b.last + 1 for b in driven][:-1] and driven[-1].last == len(sp.steps)
    # the end is on film: a wait after the phone's last step and before the sign-outs, and a still of each
    # device where the person lands (a clip stops after the last step)
    landed = next(b for b in sp.beats if b.name == "both_landed")
    assert landed.kind == "wait" and sp.beats.index(landed) == len(sp.beats) - 2
    ends = {s["name"]: s["after"] for s in spec["stills"] if s["name"] in ("phone_done", "owner_end")}
    assert ends == {"phone_done": "end", "owner_end": "end"}
    assert [s.kind for s in sp.steps[-3:]] == ["observe", "signout", "signout"]    # the sign-outs leave the screens
    for name, inst in (("owner_makes_id", "auto_open"), ("owner_shows_code", "device_contact_code"),
                       ("phone_first_step", "you_add_device"), ("phone_sends_code", "send"),
                       ("same_number_and_words", "device_match"), ("owner_approves", "device_approve")):
        device, _, last = cut[name]
        assert (by_n[last].device, by_n[last].inst) == (device, inst), (name, by_n[last].label)
    assert by_n[cut["same_number_and_words"][2]].kind == "agree"
    assert by_n[cut["phone_finishes"][2]].device == "b"
    # the task itself starts after the owner's own first run: every later step is on CSD-094, CSD-083/093 or CSD-147,
    # or the shell's presses that bring the owner to CSD-094, the person's own and counted as navigation
    task = [s for s in sp.steps if cut["owner_makes_id"][2] < s.n <= cut["phone_finishes"][2]]
    assert {s.card for s in task} == {"shell", "CSD-094", "CSD-083", "CSD-093", "CSD-147"}
    shell = host_adapters._Shell(variant)
    presses = [s for s in task if s.card == "shell"]
    assert [s.inst for s in presses] == shell.hops(shell.opening(False), "CSD-094", False, "wide")
    assert all(s.device == "a" and s.other.get("navigation") for s in presses)
    assert len(presses) == (3 if variant == nav_map.GRID else 2)
    assert presses[0].n == cut["owner_shows_code"][1], "the owner's task starts with the presses to the approver"
    # each still is after the step it names, on its own device (a leg's camera sees only its own device's steps),
    # under either shell
    _assert_add_device_stills(spec, sp)
    # across runners: one leg per device, the first beat's device the coordinator
    assert capture.leg_device(spec, "linux") == ("a", "") and capture.leg_device(spec, "android") == ("b", "")
    cross = crossrun.plan(spec, ["linux", "android"], sc.app_devices(spec), "1-1")
    assert cross == {"run": "1-1", "coordinator": "a", "devices": {"a": "linux", "b": "android"}}
    assert crossrun.leg_cross(cross, "android")["role"] == "worker"
    with pytest.raises(crossrun.CrossError, match="no leg runs them"):
        crossrun.plan(spec, ["linux"], sc.app_devices(spec), "1-1")
    with pytest.raises(sc.SceneError, match="not a step of"):
        sc.plan({**spec, "beats": [{"name": "x", "device": "b", "through": "no_such_act"}]}, sc.card_planner(cfg))


def test_the_apple_scene_is_the_same_task_cut_on_the_same_acts_with_the_phone_in_agent_mode():
    """ux_before_add_device_apple.yaml: a Mac and an iPhone. The iOS app embeds the agent's runtime, so the phone
    is planned in mode agent (the wizard's agent step, two more Apply items); the beats are cut on the same acts."""
    from ciris_harness import crossrun
    from ciris_harness import scene as sc
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    linux = run_spec.load(run_spec.find("ux_before_add_device", cfg.runs, ROOT))
    apple = run_spec.load(run_spec.find("ux_before_add_device_apple", cfg.runs, ROOT))
    assert [(b["name"], b.get("through"), b.get("to")) for b in apple["beats"]] == [
        (b["name"], b.get("through"), b.get("to")) for b in linux["beats"]]
    assert (apple["devices"]["a"]["platform"], apple["devices"]["b"]["platform"]) == ("macos", "ios")
    assert apple["devices"]["b"]["mode"] == "agent" and "ab" not in apple
    sp = sc.plan(apple, sc.card_planner(cfg))
    by_n = {s.n: s for s in sp.steps}
    assert sp.devices["b"]["context"] == {"mode": "agent"} and sp.devices["a"]["context"] == {"mode": "node"}
    assert {"run_agent", "run_anchor"} <= {s.inst for s in sp.steps if s.device == "b"}, "the agent's Apply items"
    _assert_add_device_stills(apple, sp)
    assert [(s["name"], s["after"]) for s in apple["stills"]] == [
        (s["name"], s["after"]) for s in linux["stills"]], "the same acts"
    cross = crossrun.plan(apple, ["macos", "ios"], sc.app_devices(apple), "1-1")
    assert (cross["coordinator"], cross["devices"]) == ("a", {"a": "macos", "b": "ios"})


@pytest.mark.parametrize("spec", ["ux_before_chat", "ux_before_group", "ux_before_add_device",
                                  "ux_before_add_device_apple"])
def test_the_a_b_specs_mask_their_run_data_by_tag_and_read_against_a_minimum_floor(spec):
    """CIRISHarness#83. Each still of the A/B's specs masks the data that differs every run by design by test tag,
    and the floor is noise.md's 0.25%. Each tag is one the app draws: a literal, or the prefix of a tag built in
    Kotlin (`txt_provenance_<kind>_<id>`, Attestation)."""
    from ciris_harness import stills
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    doc = run_spec.load(run_spec.find(spec, cfg.runs, ROOT))
    assert stills.floor_minimum(doc) == (0.0025, "spec")
    kotlin = "\n".join(f.read_text(encoding="utf-8") for f in (ROOT / "client").rglob("*.kt")
                       if "/build/" not in str(f) and "Test" not in f.name)
    tags = [x for m in stills.moments(doc) for x in m.mask if "tag" in x]
    assert tags and all(x["why"] for x in tags)
    for x in tags:
        tag = x["tag"]
        if tag.startswith("confirm_device_request_fact_"):           # ConfirmSheet's facts, CSD-094's first
            assert '"confirm_device_request"' in kotlin and '"${tagPrefix}_fact_${i + 1}"' in kotlin, tag
            continue
        if tag.startswith("txt_provenance_"):
            assert '"txt_provenance_${att.kind.name.lowercase()}_${att.id}"' in kotlin, tag
            continue
        stem = tag.rstrip("*")
        assert stem in kotlin or stem.rstrip("._") in kotlin, f"{spec}: no tag {x['tag']} in the app"


def test_the_desktop_locate_part_puts_a_tag_in_the_still_and_only_a_desktop_registers_it(monkeypatch):
    """The desktop's /tree is in screen coordinates and its still is the content area; `locate` subtracts the
    content's origin the tree reports and divides by its size. A client that predates `content` finds nothing.
    On Android and iOS the engine reads the tree itself (the window is the screen), so the part is absent."""
    from ciris_harness import harness_ports as ports
    from testing.gate import host_adapters

    class Drv:
        def __init__(self, doc):
            self.doc = doc

        def _call(self, method, route, body=None):
            assert (method, route) == ("GET", "/tree")
            return self.doc

    els = [{"testTag": "contacts_row_ab", "x": 150, "y": 330, "width": 200, "height": 20},
           {"testTag": "contacts_row_cd", "x": 150, "y": 380, "width": 0, "height": 0},
           {"testTag": "btn_contacts_chat_ab", "x": 100, "y": 300, "width": 1000, "height": 60}]
    doc = {"elements": els, "content": {"x": 100, "y": 130, "width": 1200, "height": 800}}
    got = host_adapters.locate("a", Drv(doc), "contacts_row_*")
    assert got == [{"x": 50 / 1200, "y": 200 / 800, "w": 200 / 1200, "h": 20 / 800}]
    assert host_adapters.locate("a", Drv({"elements": els}), "contacts_row_*") == []
    assert host_adapters.locate("a", None, "x") == []
    try:
        for platform, has in (("linux", True), ("macos", True), ("android", False), ("ios", False)):
            monkeypatch.setenv("HARNESS_PLATFORM", platform)
            assert (host_adapters.register_host().locate is not None) == has, platform
    finally:
        ports.reset()


@pytest.mark.parametrize("spec, destination", [("ux_before_chat_agent", "chat_with_person"),
                                               ("ux_before_group_agent", "group_member_invited"),
                                               ("ux_after_chat_agent", "chat_with_person_destinations"),
                                               ("ux_after_group_agent", "group_member_invited_destinations")])
def test_the_with_ai_task_specs_name_the_agent_a_leg_runs_and_the_same_journey(spec, destination):
    """CIRISClient#542. A with-AI run (`model: mock:llm`) off iOS runs the spec's ciris-agent on the runner
    (platform_host.agent_component), so the spec names one, `pin`, and wins over the caller's `agent: none` (the
    reusable workflow's default, resolve.pick); the node spec of the same task names none. The device's destination is
    the same journey, whose owner on an agent is `new_id_with_agent`, and the stills land on Linux and Android."""
    from ciris_harness import capture, resolve
    from ciris_harness import card_plan as cp
    from ciris_harness import journey as jr
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    doc = run_spec.load(run_spec.find(spec, cfg.runs, ROOT))
    node = run_spec.load(run_spec.find(spec.removesuffix("_agent"), cfg.runs, ROOT))
    assert doc["components"]["agent"] == "pin" and node["components"]["agent"] == "none"
    assert resolve.pick({"agent": "none"}, doc, "agent", doc["components"]["agent"]) == "pin"
    assert doc["devices"] == node["devices"] == {"app": {"destination": destination}}
    assert jr.load(cp.Journey(cfg=cfg), destination).owned_by_for("agent") == "new_id_with_agent"
    assert capture.stills_problems(doc, ["linux", "android"]) == []
    assert "model" not in doc, "the model is the run's `model` input; the spec's `model:` is only its rules"
    # what a person reads says "AI assistant", never "agent" (the spec's words reach the record and the stills)
    for words in [doc["says"]] + [s["caption"] for s in doc["stills"]]:
        assert "agent" not in words.lower(), words


def test_every_placeholder_a_suite_uses_is_one_the_leg_provides():
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    spec = run_spec.load(cfg.runs / "five_platform.yaml")
    engine = {"python", "platform", "kind", "test_url", "node_url", "work", "evidence", "records", "target"}
    host = {"node_binary", "client_platform", "capture_dir"}   # platform_host.ClientPlatform.install sets these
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


# ── the flows' report, as the engine reads it ────────────────────────────────

def test_the_flows_suite_names_a_report_the_engine_reads_and_run_flows_writes_it():
    cfg = hc.HarnessConfig.resolve(cwd=ROOT, env={})
    s = run_spec.load(cfg.runs / "five_platform.yaml")["suites"]["flows"]
    assert s["format"] == "json" and s["report"] == "{evidence}/flows.harness.json"
    assert f"--harness-report {s['report']}" in s["cmd"] and "--report {evidence}/flows.json" in s["cmd"]


def test_each_flow_verdict_reaches_the_record_and_only_a_pass_is_a_pass(tmp_path):
    from ciris_harness import suite as su
    from testing.gate import run_flows as rf

    def read(outcomes, rc):
        p = tmp_path / "flows.harness.json"
        rf.write_harness_report(p, rf.harness_report(outcomes))
        return su.read_report("json", str(p), "", rc)

    def one(status, steps=()):
        return rf.FlowOutcome("f-" + status, "CSD-001", status, "why it is so", list(steps))

    assert set(rf.HARNESS_STATUS) == {rf.PASS, rf.FAIL, rf.REFUSED, rf.CANNOT_START}
    for status, verdict, rc in ((rf.PASS, "pass", 0), (rf.FAIL, "fail", 1), (rf.CANNOT_START, "error", 1),
                                (rf.REFUSED, "unimplemented", 0), ("a verdict nobody mapped", "error", 1)):
        got = read([one(status)], rc)
        assert got["verdict"] == verdict, (status, got)
        (t,) = got["tests"]
        assert t["name"] == "f-" + status and "why it is so" in t["why"]
    # the worst wins, and a refused flow beside passes is not a pass of the suite
    assert read([one(rf.PASS), one(rf.REFUSED)], 0)["verdict"] == "unimplemented"
    assert read([one(rf.PASS), one(rf.REFUSED), one(rf.CANNOT_START), one(rf.FAIL)], 1)["verdict"] == "error"
    got = read([one(rf.PASS, [{"status": "skipped"}, {"status": "pass"}])], 0)
    assert got["verdict"] == "pass" and "1 optional step(s) skipped" in got["tests"][0]["why"]


def test_a_run_that_drove_nothing_leaves_an_error_report_not_none(tmp_path):
    from ciris_harness import suite as su
    from testing.gate import run_flows as rf
    p = tmp_path / "flows.harness.json"
    rc = rf.main(["--flows", str(tmp_path / "no-such-flows"), "--harness-report", str(p)])
    got = su.read_report("json", str(p), "", rc)
    assert rc == 1 and got["verdict"] == "error" and got["why"].startswith("no flow ran"), got
