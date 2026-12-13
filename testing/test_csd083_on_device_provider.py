"""CSD-083: "On this device" and a server the person runs are two answers, and a device draws one of them.

CIRISAgent run 49133751356 (harness v0.7.2, client 0.6.9, `new_id_with_agent`, Android and iOS): the plan picked
`agent_provider.local`, the phone's on-device chip carried that tag (CIRISClient#440), and the card then said an
address field and a model field are drawn, which the model on a phone has not. The card now names the on-device
model as its own answer (`provider: on_device`), and which of the two is drawn is the device's fact
(`device.on_device`, a local read the app reports on `GET /state` as `onDeviceModel`).

The with-AI destination types no key, so it reaches the device's own keyless answer on either kind of device.
"""
from __future__ import annotations

import pytest

pytest.importorskip("ciris_harness")

from ciris_harness import card_plan as cp  # noqa: E402

TEXTS = {"name": "gate", "username": "qaadmin", "password": "pw-for-a-plan", "confirm": "pw-for-a-plan"}
ADDRESS, MODEL = "input_setup_agent_base_url", "input_setup_agent_model"


@pytest.fixture(scope="module")
def journey():
    return cp.Journey()


def _plan(j, answers: str | None = None):
    return cp.plan(j, "new_id_with_agent", answers=cp.parse_answers(answers), texts=dict(TEXTS))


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


def test_a_phone_picks_on_this_device_and_the_card_draws_neither_field(journey):
    t = _plan(journey, "device.on_device=true")
    assert "device answered (on_device=true)" in [s.label for s in t.steps]
    pick = _pick(t)
    assert pick.tags[0] == "opt_setup_agent_provider.on_device"
    assert not {ADDRESS, MODEL} & _drawn_tags(pick), sorted(_drawn_tags(pick))


@pytest.mark.parametrize("answers", [None, "device.on_device=true"])
def test_the_destination_never_types_a_key(journey, answers):
    """`api_key: blank` on the destination: the run reaches a keyless provider and is never asked for a key."""
    t = _plan(journey, answers)
    assert t.text_keys == ["confirm", "name", "password", "username"]
    assert not any(s.kind == "pick" and s.value in ("openai", "other_provider") for s in t.steps)

