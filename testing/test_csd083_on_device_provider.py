"""CSD-083: "On this device" and a server the person runs are two answers, and a device draws one of them.

CIRISAgent run 49133751356 (harness v0.7.2, client 0.6.9, `new_id_with_agent`, Android and iOS): the plan picked
`agent_provider.local`, the phone's on-device chip carried that tag (CIRISClient#440), and the card then said an
address field and a model field are drawn, which the model on a phone has not. The card now names the on-device
model as its own answer (`provider: on_device`), and which of the two is drawn is the device's fact
(`device.on_device`, a local read the app reports on `GET /state` as `onDeviceModel`).

The owner's ruling of 2026-12-13 closes the on-device answer: a phone draws it disabled with its reason
(`txt_setup_agent_on_device_not_yet`) and it is never picked. So the with-AI destination reaches a desktop's keyless
answer (a server the person runs, no key typed) and, on a phone, the provider with a key, "Another provider"
(`other_provider`, the agent's `other`), typing the run's `api_key`, `base_url` and `model` texts (`api_key=mock` and an
address no request reaches on a mock leg; the host's `--mock-llm` agent answers whatever the wizard wrote).

A run whose model names a real provider (`openrouter:<id>`) takes "Another provider" on every device: the host's `facts`
part answers it from HARNESS_MODEL (CIRISAgent's 0.7.0 runs stopped at the AI step, picking OpenAI on phones and a local
server on desktops). A provider that form cannot reach fails before any step, by name.
"""
from __future__ import annotations

import pytest

pytest.importorskip("ciris_harness")

from ciris_harness import card_plan as cp  # noqa: E402

TEXTS = {"name": "gate", "username": "qaadmin", "password": "pw-for-a-plan", "confirm": "pw-for-a-plan",
         "model": "mock-model"}
ADDRESS, MODEL, KEY = "input_setup_agent_base_url", "input_setup_agent_model", "input_setup_agent_key"
MOCK_ADDRESS = "http://127.0.0.1:9/v1"
OPENROUTER = "https://openrouter.ai/api/v1"


@pytest.fixture(scope="module")
def journey():
    return cp.Journey()


def _plan(j, answers: str | None = None, key: str | None = None, model: bool = True, base_url: str | None = None,
          context: dict | None = None):
    texts = dict(TEXTS, **({"api_key": key} if key else {}), **({"base_url": base_url} if base_url else {}))
    if not model:
        texts.pop("model")
    return cp.plan(j, "new_id_with_agent", answers=cp.parse_answers(answers), texts=texts, context=context)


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


def test_a_phone_never_picks_on_this_device_and_types_a_key_an_address_and_a_model(journey):
    """"On this device" is closed: the plan picks "Another provider" and types the key, then the address, then the
    model, each field drawn once the one before it is typed."""
    t = _plan(journey, "device.on_device=true", key="mock", base_url=MOCK_ADDRESS)
    assert not any(s.kind == "pick" and s.value == "on_device" for s in t.steps), [s.label for s in t.steps]
    pick = _pick(t)
    assert pick.tags[0] == "opt_setup_agent_provider.other_provider"
    assert {"api_key", "base_url", "model"} <= set(t.text_keys)
    assert KEY in _drawn_tags(pick) and not {ADDRESS, MODEL} & _drawn_tags(pick), sorted(_drawn_tags(pick))
    typed = [k for s in t.steps for k in [s.text_key] if k in ("api_key", "base_url", "model")]
    assert typed == ["api_key", "base_url", "model"], [s.label for s in t.steps]


@pytest.mark.parametrize("key,base_url,missing", [(None, MOCK_ADDRESS, "api_key"), ("mock", None, "base_url")])
def test_a_phone_with_no_key_or_no_address_has_no_plan(journey, key, base_url, missing):
    """With the on-device answer closed, a phone has no keyless answer the model follows: the plan asks for the key and
    the address ("Another provider" is not keyless, and without an address the key would go to OpenAI)."""
    with pytest.raises(cp.PlanError, match=missing):
        _plan(journey, "device.on_device=true", key=key, base_url=base_url)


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


def _plan_on(j, app: _App, key: str | None = None, base_url: str | None = None, dest: str = "new_id_with_agent",
             context: dict | None = None):
    """Plan `new_id_with_agent` the way the engine's first run does on a live app: the host's facts read once
    (ciris_harness.facts.read), layered under every explicit answer, then the plan."""
    from ciris_harness import facts as fx
    from testing.gate import host_adapters
    said = fx.read("app", app, host_adapters.facts)
    assert said["status"] == fx.READ, said
    answers, sources = fx.layer(fact=said["said"])
    texts = dict(TEXTS, **({"api_key": key} if key else {}), **({"base_url": base_url} if base_url else {}))
    return cp.plan(j, dest, answers=answers or None, texts=texts, context=context), sources


@pytest.fixture(autouse=True)
def _no_model(monkeypatch):
    """A test names the run's model itself; none leaks in from the shell that runs the suite."""
    monkeypatch.delenv("HARNESS_MODEL", raising=False)
    monkeypatch.delenv("HARNESS_CARD_MODE", raising=False)


def test_a_phone_says_so_and_plans_the_keyed_provider(journey):
    """A phone's app reports `onDeviceModel: true`: the plan picks "Another provider" and types the run's key."""
    t, sources = _plan_on(journey, _App({"screen": "Setup", "onDeviceModel": True}), key="mock", base_url=MOCK_ADDRESS)
    assert sources == {"device.on_device": "fact"}
    assert _pick(t).tags[0] == "opt_setup_agent_provider.other_provider"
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
        _plan(journey, answers, key=key, model=False, base_url=MOCK_ADDRESS if key else None)


@pytest.mark.parametrize("answers,key", [(None, None), ("device.on_device=true", "mock")])
def test_the_plan_types_the_model_before_next(journey, answers, key):
    t = _plan(journey, answers, key=key, base_url=MOCK_ADDRESS if key else None)
    labels = [s.label for s in t.steps]
    typed = [i for i, s in enumerate(t.steps) if MODEL in (s.tags or [])]
    nexts = [i for i, s in enumerate(t.steps) if "step_setup_agent__next.agent" in (s.tags or [])]
    assert typed and nexts and typed[0] < nexts[0], labels


# ─── A run's model names its provider (CIRISAgent's 0.7.0 runs: every leg stopped at the AI step) ─────────────────

@pytest.mark.parametrize("on_device", [False, True])
def test_an_openrouter_run_takes_another_provider_on_every_device(journey, monkeypatch, on_device):
    """`model: openrouter:<id>`: the host's facts answer `provider = other_provider`, and the plan types the key, the
    OpenRouter address and the model id, desktop and phone alike."""
    monkeypatch.setenv("HARNESS_MODEL", "openrouter:qwen/qwen3.6-35b-a3b")
    app = _App({"screen": "Setup", "onDeviceModel": on_device})
    t, sources = _plan_on(journey, app, key="sk-or-planted", base_url=OPENROUTER)
    assert sources == {"device.on_device": "fact", "provider": "fact"}
    assert _pick(t).tags[0] == "opt_setup_agent_provider.other_provider"
    typed = [s.text_key for s in t.steps if s.text_key in ("api_key", "base_url", "model")]
    assert typed == ["api_key", "base_url", "model"]
    texts = dict(TEXTS, api_key="sk-or-planted", base_url=OPENROUTER, model="qwen/qwen3.6-35b-a3b")
    lines = "\n".join(t.lines(texts))
    assert OPENROUTER in lines and "qwen/qwen3.6-35b-a3b" in lines and "sk-or-planted" not in lines


def test_an_openrouter_run_with_no_address_text_has_no_plan_and_says_which_text(journey, monkeypatch):
    """ciris-harness older than CIRISHarness#98 gives no `base_url`: the plan says so, by the text's name."""
    monkeypatch.setenv("HARNESS_MODEL", "openrouter:qwen/qwen3.6-35b-a3b")
    with pytest.raises(cp.PlanError, match="base_url"):
        _plan_on(journey, _App({"screen": "Setup", "onDeviceModel": False}), key="sk-or-planted")


def test_a_node_run_is_unchanged_by_the_model(journey, monkeypatch):
    """The answer is the agent step's; a node client's first run never draws it and plans as before."""
    monkeypatch.setenv("HARNESS_MODEL", "openrouter:qwen/qwen3.6-35b-a3b")
    monkeypatch.delenv("HARNESS_CARD_MODE", raising=False)
    app = _App({"screen": "Setup", "onDeviceModel": False, "clientMode": "NODE"})
    t, sources = _plan_on(journey, app, dest="new_id", context={"mode": "node"})
    assert "provider" not in sources and not any(s.inst == "agent_provider" for s in t.steps)
    monkeypatch.setenv("HARNESS_CARD_MODE", "node")
    from testing.gate import host_adapters
    assert host_adapters.facts("app", _App({"onDeviceModel": False, "clientMode": "unset"})) == {"device.on_device": False}


def test_an_app_that_still_says_node_does_not_lose_the_providers_answer(monkeypatch):
    """An app that has only just started can say NODE beside an assistant. The leg knows better: without its word the
    plan lost the provider and chose a server of the person's own (the film of the assistant, 2026-12-28)."""
    from testing.gate import host_adapters
    monkeypatch.setenv("HARNESS_MODEL", "openrouter:qwen/qwen3.6-35b-a3b")
    monkeypatch.setenv("HARNESS_CARD_MODE", "agent")
    assert host_adapters.facts("app", _App({"clientMode": "NODE"})) == {"provider": "other_provider"}


@pytest.mark.parametrize("model,want", [
    ("mock", {}), ("mock:llm", {}), ("", {}),
    ("openrouter:qwen/qwen3.6-35b-a3b", {"provider": "other_provider"}),
    ("openai:gpt-4o-mini", {"provider": "other_provider"}),
    ("deepinfra:meta-llama/Llama-3.3-70B-Instruct", {"provider": "other_provider"}),
])
def test_the_run_s_model_maps_to_the_provider_answer(model, want):
    from testing.gate import host_adapters
    assert host_adapters.ai_answers(model) == want


@pytest.mark.parametrize("model,named", [("anthropic:claude-x", "anthropic"), ("google:gemini-x", "google"),
                                         ("groq:llama", "groq"), ("openrouter:", "openrouter")])
def test_a_provider_the_form_cannot_reach_fails_before_any_step_by_name(model, named, monkeypatch):
    """Never another provider in its place: the host's part raises, the engine records an `error` naming it."""
    from ciris_harness import facts as fx
    from testing.gate import host_adapters
    with pytest.raises(ValueError, match=named):
        host_adapters.ai_answers(model)
    monkeypatch.setenv("HARNESS_MODEL", model)
    said = fx.read("app", _App({"screen": "Setup", "onDeviceModel": False}), host_adapters.facts)
    assert said["status"] == fx.ERROR and named in said["why"]


def test_every_reachable_provider_has_the_address_ciris_harness_gives():
    """The table here and the engine's agree where both name a provider (the engine gives the text the plan types)."""
    from ciris_harness import with_ai
    from testing.gate import host_adapters
    engine = with_ai.BASE_URLS          # ciris-harness v0.14.3 (CIRISHarness#100) gives the leg's base_url from it
    assert engine, "the pinned ciris-harness names no provider address"
    for provider, url in engine.items():
        assert host_adapters.OTHER_PROVIDER_ENDPOINTS[provider] == url


# ─── Next runs the check by itself (CIRISAgent run 50953197024: the plan pressed Test, so no platform ran Next's) ────

@pytest.mark.parametrize("answers,key", [(None, None), ("device.on_device=true", "mock"),
                                         ("provider=other_provider", "sk-or-planted")])
def test_the_with_ai_plan_presses_next_never_test_and_goes_on_by_itself(journey, answers, key):
    """The path a person takes: the fields, then Next, which asks the check; on `valid` the step goes on by itself
    (`agent_go_on`). Test stays covered by SetupLlmCheckTest, which presses it."""
    t = _plan(journey, answers, key=key, base_url=MOCK_ADDRESS if key else None)
    insts = [s.inst for s in t.steps if s.card == "CSD-083"]
    assert "agent_test" not in insts, [s.label for s in t.steps]
    at = insts.index("agent_next_check")
    agent = [s for s in t.steps if s.card == "CSD-083"][at:]
    assert [s.inst for s in agent[:1]] == ["agent_next_check"] and agent[1].member == "test"
    assert agent[2].inst == "agent_go_on" and agent[2].kind == "auto", [s.label for s in agent]
