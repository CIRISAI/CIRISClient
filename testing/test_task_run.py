"""The two tasks planned from the cards (testing/gate/task_run.py): find a chat with a person, add someone to a group.

What is held here: the plans and their counts, from where the app opens on each build; that every still of the two
run specs lands on the step its caption names; the journey file's own rules (a `not_drawn` names a declared code
gap, a seed is a known one); the holds' grammar; and the navigation counted from a place. Nothing here runs an app:
the driven runs are the platform legs' (`harness_runs/ux_before_chat.yaml`, `ux_before_group.yaml`).
"""
from __future__ import annotations

import copy
from pathlib import Path

import pytest
import yaml

from ciris_harness import card_plan as cp
from ciris_harness import run_spec

from testing.gate import nav_map, task_run as tr, task_seed

ROOT = Path(__file__).resolve().parents[1]
RUNS = ROOT / "testing" / "gate" / "harness_runs"
NODE = {"screen": "Contacts", "circle": "global-communities", "tab": "people"}


@pytest.fixture(scope="module")
def chat():
    return tr.load(tr.find("chat_with_person"))


@pytest.fixture(scope="module")
def group():
    return tr.load(tr.find("group_member_invited"))


def _plan(task, has_agent=False, window="wide"):
    return tr.plan(task, nav_map.opening(has_agent), has_agent, window)


def _labels(p):
    return [f"{s.card} {s.label}" for s in p.steps]


# ── where the app opens, and the presses from there ──────────────────────────

def test_a_node_client_opens_on_people_in_communities():
    assert nav_map.opening(has_agent=False) == NODE


def test_a_client_with_an_assistant_opens_on_its_chat_in_just_me():
    assert nav_map.opening(has_agent=True) == {"screen": "Interact", "circle": "agent", "tab": "chats"}


def test_no_press_reaches_the_screen_the_app_is_on():
    assert nav_map.hops_from(NODE, "Contacts", has_agent=False) == []


def test_the_circle_the_shell_stands_in_is_not_pressed():
    assert nav_map.hops_from(NODE, "CommunityRoster", has_agent=False) == [
        "tab_people", "nav_epistemic_community_roster"]
    assert nav_map.hops_from({**NODE, "circle": "agent"}, "CommunityRoster", has_agent=False) == [
        "circle_global_communities", "tab_people", "nav_epistemic_community_roster"]


def test_a_phone_lists_a_tabs_one_card_where_a_wide_window_opens_it():
    place = nav_map.opening(has_agent=True)
    assert nav_map.hops_from(place, "Contacts", has_agent=True) == ["tab_people"]
    assert nav_map.hops_from(place, "Contacts", has_agent=True, compact=True) == [
        "tab_people", "nav_epistemic_contacts"]


def test_a_screen_with_no_row_has_no_way():
    assert nav_map.hops_from(NODE, "UserChat", has_agent=False) is None


# ── the plans ────────────────────────────────────────────────────────────────

def test_the_chat_task_on_a_node_client(chat):
    p = _plan(chat)
    assert p.cards == ["CSD-005", "CSD-091"]
    assert p.counts() == {"steps": 8, "person": 3, "navigation": 0, "app": 2, "node": 3}
    person = [s.label for s in p.steps if s.kind in cp.PERSON]
    assert person == ["press chat", "type body", "press send (send done)"]
    # the person is never planned to press Refresh to see their list or their chat: each screen reads by itself
    assert not any("refresh" in s.label for s in p.steps)
    assert p.steps[0].kind == "auto" and p.steps[3].kind == "auto"


def test_the_group_task_on_a_node_client(group):
    p = _plan(group)
    assert p.cards == ["CSD-103"]
    assert p.counts() == {"steps": 10, "person": 6, "navigation": 2, "app": 1, "node": 3}
    person = [s.label.split(" (")[0] for s in p.steps if s.kind in cp.PERSON]
    assert person == ["press tab_people", "press nav_epistemic_community_roster", "press add_open",
                      "pick add_contact.contact", "press add_submit_invite", "confirm invite"]


def test_the_same_request_gives_the_same_plan(chat, group):
    for task in (chat, group):
        assert _plan(task).as_dict() == _plan(task).as_dict()


def test_a_client_with_an_assistant_presses_its_way_to_people(chat, group):
    assert _plan(chat, has_agent=True).counts()["navigation"] == 1
    assert _plan(chat, has_agent=True, window="compact").counts()["navigation"] == 2
    assert _plan(group, has_agent=True).counts()["navigation"] == 3


def test_a_navigation_press_is_a_step_the_person_takes(group):
    from ciris_harness import capture
    nav = [s for s in _plan(group).steps if s.other.get("navigation")]
    assert [s.tags for s in nav] == [["tab_people"], ["nav_epistemic_community_roster"]]
    assert all(s.kind == "press" and capture.held_after(s) and not s.settle for s in nav)
    assert [s.other.get("arrive") for s in nav] == [None, "CommunityRoster"]


def test_the_picked_contact_is_pressed_by_the_row_the_screen_draws(group):
    pick = next(s for s in _plan(group).steps if s.kind == "pick")
    assert "row_community_add_contact_$key" in pick.tags


def test_a_plan_ends_where_the_destination_says(chat):
    broken = copy.deepcopy(chat)
    broken.body["path"][-1]["to"] = broken.body["path"][-1]["to"][:1]     # the words typed, never sent
    with pytest.raises(tr.TaskError, match="`ends:`"):
        _plan(broken)


def test_a_text_the_journey_does_not_give_is_asked_for(chat):
    silent = copy.deepcopy(chat)
    silent.texts.clear()
    with pytest.raises(tr.TaskError, match="draft"):
        _plan(silent)


# ── what the model draws and the code does not ───────────────────────────────

def test_what_is_not_asked_of_the_app_names_a_declared_gap(chat, group):
    assert _plan(chat).not_asked() == {"CSD-091": {"length_counter": "counter-past-half-ceiling"}}
    assert _plan(group).not_asked() == {"CSD-103": {"add_contact": "add-control-closes-at-the-sheet",
                                                    "add_key": "add-control-closes-at-the-sheet"}}


def test_under_a_sheet_means_only_under_it(group):
    p = _plan(group)
    by = {s.label.split(" (")[0]: s for s in p.steps}
    assert "add_contact" in by["contacts answered"].drawn and "add_key" in by["contacts answered"].drawn
    assert "add_contact" not in by["press add_submit_invite"].drawn
    assert by["press add_submit_invite"].other["not_asked"] == {
        "add_contact": "add-control-closes-at-the-sheet", "add_key": "add-control-closes-at-the-sheet"}


def test_a_gap_the_card_does_not_declare_fails_the_plan(chat):
    stale = copy.deepcopy(chat)
    stale.doc["cards"]["CSD-091"]["not_drawn"] = {"length_counter": "a-gap-that-closed"}
    stale.overlay = cp.Overlay(stale.path, stale.doc, None, stale.overlay.destinations, {})
    with pytest.raises(tr.TaskError, match="declares no such gap"):
        _plan(stale)


# ── the journey file ─────────────────────────────────────────────────────────

def _write(tmp_path, doc):
    p = tmp_path / "journey.yaml"
    p.write_text(yaml.safe_dump(doc), encoding="utf-8")
    return p


def test_a_journey_says_what_it_needs(chat, tmp_path):
    doc = copy.deepcopy(chat.doc)
    doc.pop("needs")
    with pytest.raises(tr.TaskError, match="`needs:`"):
        tr.load(_write(tmp_path, doc))


def test_an_unknown_seed_is_refused_by_name(chat, tmp_path):
    doc = copy.deepcopy(chat.doc)
    doc["seed"] = [{"a_household": {}}]
    with pytest.raises(tr.TaskError, match="a_household"):
        tr.load(_write(tmp_path, doc))
    assert task_seed.check(chat.doc["seed"]) == []


def test_a_path_ends_on_a_card(chat, tmp_path):
    doc = copy.deepcopy(chat.doc)
    doc["destinations"]["chat_with_person"]["path"].append({"reach": "Contacts"})
    with pytest.raises(tr.TaskError, match="ends on a `reach:`"):
        tr.load(_write(tmp_path, doc))


def test_the_engine_loads_both_files(chat, group):
    # the members that are the engine's stay in its grammar: `card_plan.load_overlay` reads the file as it is
    for task in (chat, group):
        assert set(task.overlay.destinations) == {task.name}
        assert task.overlay.destinations[task.name].holds


# ── the stills of the two run specs ──────────────────────────────────────────

@pytest.mark.parametrize("spec, task, want", [
    ("ux_before_chat", "chat_with_person", {"people": "CSD-005 contacts answered", "chat_open": "CSD-091 room answered",
                                            "sent": "end"}),
    ("ux_before_group", "group_member_invited", {"members": "CSD-103 rooms answered",
                                                 "picker": "CSD-103 contacts answered",
                                                 "confirm": "CSD-103 press add_submit_invite", "invited": "end"}),
])
def test_each_still_follows_the_step_its_caption_names(spec, task, want):
    doc = run_spec.load(RUNS / f"{spec}.yaml")
    p = _plan(tr.load(tr.find(task)))
    got = {}
    for s in doc["stills"]:
        after = s.get("after", "end")
        got[s["name"]] = "end" if after == "end" else _labels(p)[after - 1].split(" (")[0]
    assert got == want
    assert doc["pace"] == {"step_s": 1.0}
    # the suite runs the task the spec is named for, against the leg's own app and node
    cmd = doc["suites"]["task"]["cmd"]
    assert f"task_run run {task} " in cmd and f"harness_runs/{spec}.yaml" in cmd
    # the clip goes under the leg's own clips/, so it ships in `harness-clips-<leg>` with the first run's
    assert "--clips-dir {capture_dir}/clips/task " in cmd
    assert doc["devices"] == {"app": {"destination": "new_id"}}       # what `needs: owned` is made by


# ── the node, afterwards ─────────────────────────────────────────────────────

def test_pick_takes_a_value_with_dots_in_it():
    doc = {"messages": [{"body": "hello", "mine": False, "status": "live"},
                        {"body": "Yes. See you at ten.", "mine": True, "status": "live"}]}
    assert tr.pick(doc, "messages[mine].body") == "Yes. See you at ten."
    assert tr.pick(doc, "messages[body=Yes. See you at ten.].status") == "live"
    assert tr.pick(doc, "messages[body=never said].status") is None
    assert tr.pick({"a": {"b": 2}}, "a.b") == 2


def _get(answers):
    def get(url, token=None):
        return answers.get((url, token), (404, "no such route"))
    return get


def test_a_hold_reads_the_host_it_names_with_the_runs_values():
    holds = [{"read": "GET /v1/chat/{room_id}/messages", "auth": "owner", "pick": "messages[mine].body", "is": "{draft}"},
             {"read": "GET /v1/self/invites", "host": "peer", "auth": "owner",
              "pick": "invites[group_id={community_id}].group_name", "is": "Book club"}]
    values = {"room_id": "r1", "draft": "hi", "community_id": "c1"}
    sessions = {"node": ("http://n", "tn"), "peer": ("http://p", "tp")}
    get = _get({("http://n/v1/chat/r1/messages", "tn"): (200, {"messages": [{"mine": True, "body": "hi"}]}),
                ("http://p/v1/self/invites", "tp"): (200, {"invites": [{"group_id": "c1", "group_name": "Book club"}]})})
    assert [r["result"] for r in tr.check_holds(holds, values, sessions, get)] == ["pass", "pass"]
    # the peer holds nothing yet: a failure that says what was read
    late = _get({("http://n/v1/chat/r1/messages", "tn"): (200, {"messages": []}),
                 ("http://p/v1/self/invites", "tp"): (200, {"invites": []})})
    rows = tr.check_holds(holds, values, sessions, late)
    assert [r["result"] for r in rows] == ["fail", "fail"] and "got None" in rows[1]["why"]


def test_a_hold_that_cannot_be_read_is_not_a_failure_and_not_a_pass():
    hold = [{"read": "GET /v1/chat/{room_id}/messages", "host": "peer", "auth": "owner", "pick": "total"}]
    assert tr.check_holds(hold, {}, {"peer": ("http://p", "t")}, _get({}))[0]["result"] == "unreadable"
    assert tr.check_holds(hold, {"room_id": "r"}, {}, _get({}))[0]["result"] == "unreadable"
    assert tr.check_holds(hold, {"room_id": "r"}, {"peer": ("http://p", None)}, _get({}))[0]["result"] == "unreadable"


def test_holds_are_read_until_they_hold_or_time_runs_out():
    calls, clock = [], [0.0]
    hold = [{"read": "GET /x", "pick": "n", "is": 2}]

    def get(url, token=None):
        calls.append(url)
        return 200, {"n": len(calls)}

    def sleep(s):
        clock[0] += s
    rows = tr.settle_holds(hold, {}, {"node": ("http://n", None)}, get, 30.0, sleep=sleep, now=lambda: clock[0])
    assert rows[0]["result"] == "pass" and len(calls) == 2
    rows = tr.settle_holds([{"read": "GET /x", "pick": "n", "is": -1}], {}, {"node": ("http://n", None)}, get, 4.0,
                           sleep=sleep, now=lambda: clock[0])
    assert rows[0]["result"] == "fail"


class _Opening:
    """An app that is still opening for its first reads, then stands where `then` says."""

    def __init__(self, then, after=2):
        self.then, self.left = then, after

    def state(self):
        self.left -= 1
        if self.left >= 0:
            return {"screen": "Startup", "clientMode": "NODE", "circle": "global-communities"}
        return {**self.then, "clientMode": "NODE"}


def test_the_place_is_read_once_the_app_has_opened():
    clock = [0.0]

    def sleep(s):
        clock[0] += s
    got = tr.settled_state(_Opening(NODE), nav_map.opening, 30.0, sleep=sleep, now=lambda: clock[0])
    assert tr.place_of(got) == NODE and clock[0] == 1.0
    # an app that stands somewhere else is read for the whole wait, and then said as it is
    lost = {"screen": "Files", "circle": "agent", "tab": "files"}
    got = tr.settled_state(_Opening(lost, after=0), nav_map.opening, 3.0, sleep=sleep, now=lambda: clock[0])
    assert tr.place_of(got) == lost


class _El:
    def __init__(self, tag, text=""):
        self.test_tag, self.text = tag, text


class _Screen:
    def __init__(self, *frames):
        self.frames = list(frames)

    def tree(self):
        return self.frames.pop(0) if len(self.frames) > 1 else self.frames[0]


def test_the_task_ends_on_what_the_journey_says_is_drawn(chat, group):
    assert chat.body["ends_showing"]["tag"] == "chat_msg_*" and chat.body["ends_showing"]["text"] == "{draft}"
    assert group.body["ends_showing"]["tag"] == "txt_community_roster_invited"
    clock = [0.0]

    def sleep(s):
        clock[0] += s
    theirs, mine = _El("chat_msg_a1", "Are we still on for Saturday?"), _El("chat_msg_b2", "Yes. See you at ten.")
    # the other person's message is not the end; the run waits for the person's own
    late = _Screen([theirs], [theirs], [theirs, mine])
    assert tr._wait_tag(late, "chat_msg_*", "Yes. See you at ten.", 10.0, sleep=sleep, now=lambda: clock[0]) is None
    never = _Screen([theirs])
    last = tr._wait_tag(never, "chat_msg_*", "Yes. See you at ten.", 2.0, sleep=sleep, now=lambda: clock[0])
    assert "Are we still on for Saturday?" in last
    assert tr._wait_tag(_Screen([]), "txt_community_roster_invited", "", 1.0, sleep=sleep,
                        now=lambda: clock[0]) == "not drawn"


def test_a_task_films_when_its_leg_does():
    assert tr.leg_capture({"HARNESS_LEG": '{"platform": "linux", "capture": "clips"}'}) == "clips"
    assert tr.leg_capture({"HARNESS_LEG": "{}"}) == "none"
    assert tr.leg_capture({}) == "none"
    assert tr.window_of("android") == "compact" and tr.window_of("linux") == "wide"


# ── arm B: the destinations shell (CSD-149), planned from the cards ──────────

def _plan_b(task, has_agent=False, window="wide"):
    return tr.plan(task, nav_map.opening_destinations(), has_agent, window, variant=nav_map.DESTINATIONS)


def test_under_the_destinations_shell_the_app_opens_on_chats_with_and_without_an_agent():
    assert nav_map.opening_destinations() == {"screen": "CommunityChats", "destination": "chats", "circle": "", "tab": ""}


@pytest.mark.parametrize("has_agent", [False, True])
@pytest.mark.parametrize("window", ["wide", "compact"])
def test_arm_b_finds_the_chat_on_the_chats_list_with_no_navigation(chat, has_agent, window):
    p = _plan_b(chat, has_agent, window)
    assert p.variant == "destinations" and p.as_dict()["predicted"] is True
    assert p.cards == ["CSD-110", "CSD-091"]
    assert p.contexts["CSD-110"] == {"mode": "agent" if has_agent else "node"}
    assert p.counts() == {"steps": 8, "person": 3, "navigation": 0, "app": 2, "node": 3}
    assert [s.label for s in p.steps if s.kind in cp.PERSON] == ["press open_pair", "type body", "press send (send done)"]


@pytest.mark.parametrize("has_agent", [False, True])
def test_arm_b_reaches_the_group_through_people_and_says_its_tags_are_proposed(group, has_agent):
    p = _plan_b(group, has_agent)
    assert p.counts() == {"steps": 10, "person": 6, "navigation": 2, "app": 1, "node": 3}
    nav = [s for s in p.steps if s.other.get("navigation")]
    assert [s.inst for s in nav] == ["destination_people", "row_contacts_group.<group>"]
    assert all(s.other.get("proposed") and "proposed tag" in s.label for s in nav)


def test_arm_a_is_unchanged_by_the_variant(chat, group):
    # the journeys' own `path:` under today's shell: the numbers docs/ux-baseline records
    assert _plan(chat).counts()["person"] == 3 and _plan(group).counts()["person"] == 6
    assert _plan(chat, has_agent=True).counts()["navigation"] == 1
    assert _plan(group, has_agent=True).counts()["navigation"] == 3


def test_a_variants_member_is_checked(chat, tmp_path):
    doc = copy.deepcopy(chat.doc)
    doc["destinations"]["chat_with_person"]["variants"] = {"grid2": {"path": [{"reach": "Contacts"}]}}
    with pytest.raises(tr.TaskError, match="`variants:`"):
        tr.load(_write(tmp_path, doc))
    doc["destinations"]["chat_with_person"]["variants"] = {"destinations": {"path": [{"reach": "Contacts"}]}}
    with pytest.raises(tr.TaskError, match="ends on a `reach:`"):
        tr.load(_write(tmp_path, doc))


def test_the_variant_comes_from_the_environment_and_run_refuses_arm_b(monkeypatch, capsys):
    monkeypatch.setenv(nav_map.VARIANT_ENV, "destinations")
    assert nav_map.variant() == "destinations"
    assert tr.cmd_run(object()) == 1
    assert "not built" in capsys.readouterr().out
    monkeypatch.setenv(nav_map.VARIANT_ENV, "destinatons")
    with pytest.raises(ValueError, match="destinatons"):
        nav_map.variant()
    monkeypatch.delenv(nav_map.VARIANT_ENV)
    assert nav_map.variant() == "control"
