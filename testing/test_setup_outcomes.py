"""The COMPLETE screen's per-step notes are graded, red and green, on fake trees."""
import pytest

from testing.driver import Element
from testing.gate import setup_outcomes as so


def _tree(**notes):
    return [Element(test_tag=f"txt_setup_note_{k}", x=0, y=0, width=1, height=1, text=v) for k, v in notes.items()]


def test_clean_run_green_on_both_editions():
    for ed in (1, 2, None):
        assert so.check_step_outcomes(_tree(capture="done", anchor="done", analysis="done"), ed)


def test_no_notes_is_green():
    assert so.check_step_outcomes([], 2) == {}


def test_bare_404_on_age_is_red_on_edition_2():
    # The 0.6 day-one defect: POST /v1/self/age answered a bare 404, drawn `not_served`.
    with pytest.raises(so.SetupOutcomeError, match="age: 'not_served'"):
        so.check_step_outcomes(_tree(age="not_served"), 2)


def test_declared_outcome_is_green_only_on_its_edition():
    # The mechanism, on a table of its own: the shipped table declares nothing today.
    table = {1: {}, 2: {"age": frozenset({"self.age_awaits_persist"})}}
    t = _tree(age="self.age_awaits_persist")
    assert so.check_step_outcomes(t, 2, expected=table)
    with pytest.raises(so.SetupOutcomeError):
        so.check_step_outcomes(t, 1, expected=table)
    with pytest.raises(so.SetupOutcomeError):  # unknown edition expects nothing
        so.check_step_outcomes(t, None, expected=table)


def test_the_age_step_has_no_allowance_on_edition_2():
    # ciris-server e06b8e71 (persist 62.0.5): POST /v1/self/age answers 200 {stated,row,scope:"self"}.
    # "Not recorded yet" is a failure again, on every edition.
    with pytest.raises(so.SetupOutcomeError, match="age: 'self.age_awaits_persist'"):
        so.check_step_outcomes(_tree(age="self.age_awaits_persist"), 2)
    assert so.check_step_outcomes(_tree(age="recorded"), 2)


def test_wrong_route_on_trace_is_red():
    with pytest.raises(so.SetupOutcomeError, match="trace: 'refused'"):
        so.check_step_outcomes(_tree(trace="refused", capture="done"), 2)


def test_unknown_step_note_is_red():
    with pytest.raises(so.SetupOutcomeError, match="unknown setup note"):
        so.check_step_outcomes(_tree(bogus="done"), 2)


def test_other_tags_are_ignored_and_empty_text_is_red():
    assert so.check_step_outcomes([Element(test_tag="btn_x", x=0, y=0, width=1, height=1, text="x")], 2) == {}
    with pytest.raises(so.SetupOutcomeError):
        so.check_step_outcomes(_tree(mint=""), 2)


def test_edition_env(monkeypatch):
    monkeypatch.delenv("CIRIS_NODE_EDITION", raising=False)
    assert so.node_edition() is None
    monkeypatch.setenv("CIRIS_NODE_EDITION", "2")
    assert so.node_edition() == 2
    monkeypatch.setenv("CIRIS_NODE_EDITION", "three")
    with pytest.raises(so.SetupOutcomeError):
        so.node_edition()
