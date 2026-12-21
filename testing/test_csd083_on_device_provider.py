"""CSD-083: "On this device" and a server the person runs are two answers, and a device draws one of them.

CIRISAgent run 49133751356 (harness v0.7.2, client 0.6.9, `new_id_with_agent`, Android and iOS): the plan picked
`agent_provider.local`, the phone's on-device chip carried that tag (CIRISClient#440), and the card then said an
address field and a model field are drawn, which the model on a phone has not. The card now names the on-device
model as its own answer (`provider: on_device`), and which of the two is drawn is the device's fact
(`device.on_device`, a local read the app reports on `GET /state` as `onDeviceModel`).

The owner's ruling of 2026-12-13 closes the on-device answer: a phone draws it disabled with its reason
(`txt_setup_agent_on_device_not_yet`) and it is never picked. So the with-AI destination reaches a desktop's keyless
answer (a server the person runs, no key typed) and, on a phone, a provider with a key, typing the run's `api_key` text
(`api_key=mock` on a mock leg; the host's `--mock-llm` agent answers whatever the wizard wrote).
"""
from __future__ import annotations

import pytest

pytest.importorskip("ciris_harness")

from ciris_harness import card_plan as cp  # noqa: E402

TEXTS = {"name": "gate", "username": "qaadmin", "password": "pw-for-a-plan", "confirm": "pw-for-a-plan",
         "model": "mock-model"}
ADDRESS, MODEL = "input_setup_agent_base_url", "input_setup_agent_model"


@pytest.fixture(scope="module")
def journey():
    return cp.Journey()


def _plan(j, answers: str | None = None, key: str | None = None, model: bool = True):
    texts = dict(TEXTS, **({"api_key": key} if key else {}))
    if not model:
        texts.pop("model")
    return cp.plan(j, "new_id_with_agent", answers=cp.parse_answers(answers), texts=texts)


def _pick(t):
    picks = [s for s in t.steps if s.kind == "pick" and s.inst == "agent_provider"]
    assert len(picks) == 1, [s.label for s in t.steps]
    return picks[0]


def _drawn_tags(step) -> set[str]:
    return {tag for aliases in step.drawn.values() for tag in aliases}


def test_a_desktop_picks_the_server_and_the_card_draws_its_address_and_model(journey):
    """The overlay's default is a desktop's (`node: CSD-083: device: {on_device: false}`)."""
    t = _plan(journey)
    assert "device answered (on_device=false)" in [s.label for s in t.steps]
    pick = _pick(t)
    assert pick.tags[0] == "opt_setup_agent_provider.local"
    assert {ADDRESS, MODEL} <= _drawn_tags(pick), sorted(_drawn_tags(pick))


def test_a_phone_never_picks_on_this_device_and_types_a_key(journey):
    """"On this device" is closed: the plan picks a provider with a key and types the run's key, and nothing more."""
    t = _plan(journey, "device.on_device=true", key="mock")
    assert not any(s.kind == "pick" and s.value == "on_device" for s in t.steps), [s.label for s in t.steps]
    pick = _pick(t)
    assert pick.tags[0] == "opt_setup_agent_provider.openai"
    assert "api_key" in t.text_keys
    assert not {ADDRESS} & _drawn_tags(pick), sorted(_drawn_tags(pick))


def test_a_phone_with_no_key_has_no_plan(journey):
    """With the on-device answer closed, a phone has no keyless answer the model follows: the plan asks for the key."""
    with pytest.raises(cp.PlanError, match=r"\['api_key'\]"):
        _plan(journey, "device.on_device=true")


def test_a_desktop_types_no_key(journey):
    """A desktop's keyless answer is unchanged: a server the person runs, and no key typed."""
    t = _plan(journey)
    assert t.text_keys == ["confirm", "model", "name", "password", "username"]
    assert not any(s.kind == "pick" and s.value in ("openai", "other_provider", "on_device") for s in t.steps)


# ── the device says which: the host's `facts` part (testing/gate/host_adapters.py) ────────────────────────────────

class _App:
    """An app's test server as the engine hands it to the part: GET /state, nothing else."""

    def __init__(self, state: dict):
        self._state = state

    def state(self) -> dict:
        return dict(self._state)


def _plan_on(j, app: _App, key: str | None = None):
    """Plan `new_id_with_agent` the way the engine's first run does on a live app: the host's facts read once
    (ciris_harness.facts.read), layered under every explicit answer, then the plan."""
    from ciris_harness import facts as fx
    from testing.gate import host_adapters
    said = fx.read("app", app, host_adapters.facts)
    assert said["status"] == fx.READ, said
    answers, sources = fx.layer(fact=said["said"])
    texts = dict(TEXTS, **({"api_key": key} if key else {}))
    return cp.plan(j, "new_id_with_agent", answers=answers or None, texts=texts), sources


def test_a_phone_says_so_and_plans_the_keyed_provider(journey):
    """A phone's app reports `onDeviceModel: true`: the plan picks a provider with a key and types the run's key."""
    t, sources = _plan_on(journey, _App({"screen": "Setup", "onDeviceModel": True}), key="mock")
    assert sources == {"device.on_device": "fact"}
    assert _pick(t).tags[0] == "opt_setup_agent_provider.openai"
    assert "api_key" in t.text_keys


def test_a_desktop_says_so_and_plans_the_server_it_runs(journey):
    t, sources = _plan_on(journey, _App({"screen": "Setup", "onDeviceModel": False}))
    assert sources == {"device.on_device": "fact"}
    assert _pick(t).tags[0] == "opt_setup_agent_provider.local"
    assert t.text_keys == ["confirm", "model", "name", "password", "username"]


def test_an_app_that_does_not_report_it_leaves_the_default():
    """A /state without the member (an app older than v0.6.10) says nothing; the overlay's default stands."""
    from testing.gate import host_adapters
    assert host_adapters.facts("app", _App({"screen": "Setup"})) == {}


def test_a_value_that_is_not_a_boolean_is_refused_by_name():
    from ciris_harness import facts as fx
    from testing.gate import host_adapters
    said = fx.read("app", _App({"onDeviceModel": "yes"}), host_adapters.facts)
    assert said["status"] == fx.ERROR and "onDeviceModel" in said["why"]


def test_the_host_registers_the_part():
    from testing.gate import host_adapters
    assert host_adapters.register_host().facts is host_adapters.facts


# ─── A model is in the field before Next (harness run 50896525601) ─────────────
# Next sent `model: None`, which the agent refuses without a call and will not guess. The card's `model` is a missing
# answer of Your agent, so no plan reaches Next without typing the leg's model (`mock-model` under the mock).

@pytest.mark.parametrize("answers,key", [(None, None), ("device.on_device=true", "mock")])
def test_no_plan_reaches_next_without_a_model(journey, answers, key):
    with pytest.raises(cp.PlanError, match=r"model"):
        _plan(journey, answers, key=key, model=False)


@pytest.mark.parametrize("answers,key", [(None, None), ("device.on_device=true", "mock")])
def test_the_plan_types_the_model_before_next(journey, answers, key):
    t = _plan(journey, answers, key=key)
    labels = [s.label for s in t.steps]
    typed = [i for i, s in enumerate(t.steps) if MODEL in (s.tags or [])]
    nexts = [i for i, s in enumerate(t.steps) if "step_setup_agent__next.agent" in (s.tags or [])]
    assert typed and nexts and typed[0] < nexts[0], labels
