"""The runner looks at the sign-in surface before it plans (overlay `observe:`).

Run 48584932652: the iOS simulator's node offers Apple, the plan assumed no provider, and the run stopped at step 3.
"""
from __future__ import annotations

import pytest

from testing.gate import card_plan as cp
from testing.gate import first_run as fr


class _El:
    def __init__(self, tag: str):
        self.test_tag = tag


class _App:
    def __init__(self, tags, fail: bool = False):
        self.tags, self.fail = tags, fail

    def tree(self):
        if self.fail:
            raise RuntimeError("mid-transition")
        return [_El(t) for t in self.tags]


@pytest.fixture(scope="module")
def journey():
    return cp.Journey()


def _labels(j, seen):
    texts = {"name": "gate", "username": "qaadmin", "password": "pw-for-a-plan", "confirm": "pw-for-a-plan"}
    t = cp.plan(j, "new_id", answers=dict(seen["answers"]) or None, texts=texts, context={"mode": "node"})
    return [s.label for s in t.steps]


def test_a_provider_on_screen_plans_the_local_link(journey):
    seen = fr.observe(journey, _App(["btn_setup_you_signin", "btn_setup_you_local"]), timeout=1)
    assert seen["drawn"] == "btn_setup_you_signin"
    labels = _labels(journey, seen)
    assert "press you_local" in labels and "press use_local" not in labels
    assert not any(label.startswith("press you_signin") for label in labels), "a CI run has no provider account"


def test_the_local_form_on_screen_keeps_the_default_plan(journey):
    seen = fr.observe(journey, _App(["input_setup_you_name"]), timeout=1)
    assert seen["drawn"] == "input_setup_you_name" and seen["answers"] == {}
    assert "press use_local" in _labels(journey, seen)


def test_nothing_drawn_says_so_and_assumes_nothing(journey):
    for app in (_App([]), _App([], fail=True)):
        seen = fr.observe(journey, app, timeout=0.2, poll=0.05)
        assert seen["drawn"] is None and seen["answers"] == {} and "was drawn" in seen["says"]


def test_a_malformed_row_is_refused(journey):
    ov = cp.Overlay(journey.ov.path, {"observe": [{"answers": {}}]}, None, {}, {})
    with pytest.raises(cp.PlanError, match="observe"):
        ov.observations()
