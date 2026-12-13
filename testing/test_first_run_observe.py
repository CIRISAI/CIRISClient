"""The runner looks at the sign-in surface before it plans (overlay `observe:`).

Run 48584932652: the iOS simulator's node offers Apple, the plan assumed no provider, and the run stopped at step 3.
"""
from __future__ import annotations

import pytest

from ciris_harness import card_plan as cp
from ciris_harness import first_run as fr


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


def test_a_held_sign_in_offered_plans_the_local_link(journey):
    """A desktop on a 0.6.8 node draws "Continue with Google" (web_hold, CIRISServer#980): a CI run has no Google
    account, so it takes the local form and never presses the browser button."""
    seen = fr.observe(journey, _App(["btn_setup_you_signin_web", "btn_setup_you_local"]), timeout=1)
    assert seen["drawn"] == "btn_setup_you_signin_web"
    labels = _labels(journey, seen)
    assert "press you_local" in labels and "press use_local" not in labels
    assert not any(label.startswith("press you_signin") for label in labels), "a CI run has no provider account"


def test_a_run_told_a_person_signs_in_plans_the_held_sign_in_and_no_form(journey):
    """With a person at the browser (a live proof on a real node), the run is told the held sign-in completes: the
    plan presses "Continue with Google" and asks for no account form."""
    seen = {"answers": {"signin_read.web_hold": True, "hold_flow": ["done"]}}
    labels = _labels(journey, seen)
    assert "press you_signin_web (hold_flow done)" in labels, labels
    assert "press you_local" not in labels and "press use_local" not in labels
    # Only what the run TYPES: the hand-off line names the password member too, as blank (CSD-083 passes it, CIRISClient#444).
    typed = [label for label in labels if label.startswith("type ")]
    assert typed == ["type you_name"], labels
    assert any("signin=provider, password=blank" in label for label in labels), labels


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


def test_a_caller_naming_its_app_mode_wins_over_the_legs_variable(journey, monkeypatch):
    """The iOS leg sets CIRIS_CARD_MODE=agent for ITS app; the call check's desktop peer is a node-only client and
    says `node`. Local iOS leg, 2026-12-10: the peer was planned with "Your agent" and failed at step 13."""
    from ciris_harness import harness_ports  # noqa: F401 — the failure type is the host's
    seen_ctx = []

    def plan(j, dest, answers=None, texts=None, context=None):
        seen_ctx.append(context)
        raise cp.PlanError("stop here")

    monkeypatch.setenv("CIRIS_CARD_MODE", "agent")
    monkeypatch.setattr(fr.cp, "plan", plan)
    monkeypatch.setattr(fr, "observe", lambda j, drv: {"drawn": None, "says": "", "answers": {}})
    for given, want in (("node", "node"), (None, "agent")):
        with pytest.raises(Exception, match="no plan to new_id"):
            fr.establish(_App([]), "qaadmin", "pw", log=lambda *_: None, mode=given)
        assert seen_ctx[-1] == {"mode": want}
