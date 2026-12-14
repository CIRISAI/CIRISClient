"""The two UX tasks as engine journeys (ciris_harness.journey): find a chat with a person, add someone to a group.

What is held here is this repository's side of a journey: the journey files, the run specs, and the two host parts
(testing/gate/host_adapters.py: `shell` reads where the app opens and the presses to a screen from nav_map; `seed`
makes the other person and the group through task_seed). The engine's own rules are held by its tests. Nothing here
runs an app: the driven runs are the platform legs' (harness_runs/ux_before_chat.yaml, ux_before_group.yaml).

The counts are the baseline's (docs/ux-baseline/chat_with_person.md, group_member_invited.md): planned here from the
same cards, they must not move unless a card or the shell does.
"""
from __future__ import annotations

from pathlib import Path

import pytest

from ciris_harness import card_plan as cp
from ciris_harness import journey as jr
from ciris_harness import run_spec
from ciris_harness import stills

from testing.gate import host_adapters, nav_map, task_seed

ROOT = Path(__file__).resolve().parents[1]
RUNS = ROOT / "testing" / "gate" / "harness_runs"
SHELL = host_adapters._Shell()


@pytest.fixture(scope="module")
def j():
    return cp.Journey()


def _plan(j, name, has_agent=False, window="wide"):
    jd = jr.load(j, name)
    return jr.plan(j, jd, SHELL.opening(has_agent), has_agent, window, "agent" if has_agent else "node", {}, SHELL)


def test_the_manifest_reads_every_journey_file_and_first_run_s(j):
    assert {"new_id", "chat_with_person", "group_member_invited"} <= set(j.ov.destinations)
    assert j.ov.destinations["chat_with_person"].journey and not j.ov.destinations["new_id"].journey


def test_the_shell_opens_where_nav_map_says():
    assert SHELL.opening(False) == nav_map.opening(has_agent=False)
    assert SHELL.hops(nav_map.opening(has_agent=False), "Contacts", False, "wide") == []


@pytest.mark.parametrize("name, has_agent, window, counts", [
    ("chat_with_person", False, "wide", {"steps": 8, "person": 3, "navigation": 0, "app": 2, "node": 3}),
    ("chat_with_person", False, "compact", {"steps": 8, "person": 3, "navigation": 0, "app": 2, "node": 3}),
    ("chat_with_person", True, "wide", {"steps": 9, "person": 4, "navigation": 1, "app": 2, "node": 3}),
    ("chat_with_person", True, "compact", {"steps": 10, "person": 5, "navigation": 2, "app": 2, "node": 3}),
    ("group_member_invited", False, "wide", {"steps": 10, "person": 6, "navigation": 2, "app": 1, "node": 3}),
    ("group_member_invited", True, "compact", {"steps": 11, "person": 7, "navigation": 3, "app": 1, "node": 3}),
])
def test_each_journey_s_counts_from_where_the_app_opens(j, name, has_agent, window, counts):
    p = _plan(j, name, has_agent, window)
    assert p.counts() == counts
    assert _plan(j, name, has_agent, window).as_dict() == p.as_dict()


def test_the_chat_is_three_steps_of_the_person_s_and_never_a_refresh(j):
    p = _plan(j, "chat_with_person")
    assert [s.label for s in p.steps if s.by == "person"] == ["press chat", "type body", "press send (send done)"]
    assert not any("refresh" in s.label for s in p.steps)


def test_the_picked_contact_is_pressed_by_the_row_the_screen_draws(j):
    pick = next(s for s in _plan(j, "group_member_invited").steps if s.kind == "pick")
    assert "row_community_add_contact_$key" in pick.tags


def test_what_is_not_asked_of_the_app_names_a_declared_gap(j):
    assert _plan(j, "chat_with_person").not_asked() == {"CSD-091": {"length_counter": "counter-past-half-ceiling"}}
    assert _plan(j, "group_member_invited").not_asked() == {"CSD-103": {
        "add_contact": "add-control-closes-at-the-sheet", "add_key": "add-control-closes-at-the-sheet"}}


def test_each_journey_s_seed_is_one_the_host_makes(j):
    for name in ("chat_with_person", "group_member_invited"):
        assert task_seed.check(jr.load(j, name).seeds) == []
        assert jr.load(j, name).owned_by_for("node") == "new_id"
        assert jr.load(j, name).owned_by_for("agent") == "new_id_with_agent"


@pytest.mark.parametrize("spec, name, want", [
    ("ux_before_chat", "chat_with_person", {"people": "CSD-005 contacts answered", "chat_open": "CSD-091 room answered",
                                            "sent": "end"}),
    ("ux_before_group", "group_member_invited", {"members": "CSD-103 rooms answered",
                                                 "picker": "CSD-103 contacts answered",
                                                 "confirm": "CSD-103 press add_submit_invite", "invited": "end"}),
])
def test_each_run_spec_names_the_journey_and_its_stills_land_on_the_moment_their_caption_names(j, spec, name, want):
    doc = run_spec.load(RUNS / f"{spec}.yaml")
    assert doc["devices"] == {"app": {"destination": name}} and "suites" not in doc
    p = _plan(j, name)
    got = {}
    for s in doc["stills"]:
        after = s.get("after", "end")
        hit = next((st for st in p.steps if stills.after_matches(after, st)), None)
        got[s["name"]] = "end" if after == "end" else f"{hit.card} {hit.label.split(' (')[0]}"
    assert got == want
