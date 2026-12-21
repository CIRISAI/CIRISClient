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

import re
import pytest

from ciris_harness import card_plan as cp
from ciris_harness import journey as jr
from ciris_harness import run_spec
from ciris_harness import stills

from testing.gate import host_adapters, nav_map, task_seed

ROOT = Path(__file__).resolve().parents[1]
RUNS = ROOT / "testing" / "gate" / "harness_runs"
#: The old grid (arm A, the recorded "before" of CIRISClient#385): drawn only under the test-mode
#: CIRIS_VARIANT_SHELL=circles since CIRISClient#547, and planned here under that variant.
SHELL = host_adapters._Shell(nav_map.GRID)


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
    # A phone is as a desktop here: People opens Contacts at once on every layout (nav_map.ONE_CARD_OPENS; measured on
    # the local iOS leg, 2026-12-14, where the planned Contacts row press found Contacts already open).
    ("chat_with_person", True, "compact", {"steps": 9, "person": 4, "navigation": 1, "app": 2, "node": 3}),
    ("group_member_invited", False, "wide", {"steps": 10, "person": 6, "navigation": 2, "app": 1, "node": 3}),
    # On a phone the agent's chat puts the circles away (#186): the back arrow first (nav_map.composer_screens;
    # measured on the local iOS leg, 2026-12-14).
    ("group_member_invited", True, "compact", {"steps": 12, "person": 8, "navigation": 4, "app": 1, "node": 3}),
])
def test_each_journey_s_counts_from_where_the_app_opens(j, name, has_agent, window, counts):
    p = _plan(j, name, has_agent, window)
    assert p.counts() == counts
    assert _plan(j, name, has_agent, window).as_dict() == p.as_dict()


def test_a_tab_of_one_card_opens_it_on_every_layout():
    """nav_map plans no row press after a tab of one card, on a phone as on a desktop, because the app's `openTab`
    opens that card whatever the layout. If the client grows a layout branch there, this fails first."""
    src = nav_map.APP.read_text(encoding="utf-8")
    body = src[src.index("fun openTab("):][:2000]
    assert nav_map.ONE_CARD_OPENS in body
    assert "compact" not in body.lower() and "windowsize" not in body.lower()
    opening = nav_map.opening(has_agent=True)
    assert nav_map.hops_from(opening, "Contacts", True, compact=True) == nav_map.hops_from(opening, "Contacts", True)


def test_a_phone_leaves_a_chat_by_the_back_arrow_before_a_circle():
    """On a phone, Interact and a person's chat compose no circle bar (CirclesShell `if (!hostsComposer)`), so a
    circle press from there is preceded by the back arrow; on a desktop the rail is always there."""
    assert nav_map.composer_screens() == {"Interact", "UserChat"}
    opening = nav_map.opening(has_agent=True)
    phone = nav_map.hops_from(opening, "CommunityRoster", True, compact=True)
    assert phone[0] == nav_map.BACK_TAG and phone[1:] == nav_map.hops_from(opening, "CommunityRoster", True)
    assert nav_map.hops_from(opening, "Contacts", True, compact=True) == ["tab_people"]   # no circle press, no back


def test_the_chat_is_three_steps_of_the_person_s_and_never_a_refresh(j):
    p = _plan(j, "chat_with_person")
    assert [s.label for s in p.steps if s.by == "person"] == ["press chat", "type body", "press send (send done)"]
    assert not any("refresh" in s.label for s in p.steps)


def test_the_picked_contact_is_pressed_by_the_row_the_screen_draws(j):
    pick = next(s for s in _plan(j, "group_member_invited").steps if s.kind == "pick")
    assert "row_community_add_contact_$key" in pick.tags


def test_what_is_not_asked_of_the_app_names_a_declared_gap(j):
    # CSD-005's Groups section (#537) is the card's and not yet the code's (`people-group-rows`, until #383).
    assert _plan(j, "chat_with_person").not_asked() == {"CSD-005": {"groups": "people-group-rows"},
                                                        "CSD-091": {"length_counter": "counter-past-half-ceiling"}}
    assert _plan(j, "group_member_invited").not_asked() == {"CSD-103": {
        "add_contact": "add-control-closes-at-the-sheet", "add_key": "add-control-closes-at-the-sheet"}}


def test_each_journey_s_seed_is_one_the_host_makes(j):
    for name in ("chat_with_person", "group_member_invited"):
        assert task_seed.check(jr.load(j, name).seeds) == []
        assert jr.load(j, name).owned_by_for("node") == "new_id"
        assert jr.load(j, name).owned_by_for("agent") == "new_id_with_agent"


CHAT_STILLS = {"people": "CSD-005 contacts answered", "chat_open": "CSD-091 room answered", "sent": "end"}
GROUP_STILLS = {"members": "CSD-103 group answered", "picker": "CSD-103 contacts answered",
                "confirm": "CSD-103 press add_submit_invite", "invited": "end"}


# The `_agent` specs are the with-AI runs of the same tasks (CIRISClient#542): the plan starts on the assistant's chat
# and takes the shell's presses first, and each still still lands on the same act, on both windows.
@pytest.mark.parametrize("spec, name, has_agent, window, want", [
    ("ux_before_chat", "chat_with_person", False, "wide", CHAT_STILLS),
    ("ux_before_group", "group_member_invited", False, "wide", GROUP_STILLS),
    ("ux_before_chat_agent", "chat_with_person", True, "wide", CHAT_STILLS),
    ("ux_before_chat_agent", "chat_with_person", True, "compact", CHAT_STILLS),
    ("ux_before_group_agent", "group_member_invited", True, "wide", GROUP_STILLS),
    ("ux_before_group_agent", "group_member_invited", True, "compact", GROUP_STILLS),
])
def test_each_run_spec_names_the_journey_and_its_stills_land_on_the_moment_their_caption_names(
        j, spec, name, has_agent, window, want):
    doc = run_spec.load(RUNS / f"{spec}.yaml")
    assert doc["devices"] == {"app": {"destination": name}} and "suites" not in doc
    p = _plan(j, name, has_agent, window)
    got = {}
    for s in doc["stills"]:
        after = s.get("after", "end")
        hit = next((st for st in p.steps if stills.after_matches(after, st)), None)
        got[s["name"]] = "end" if after == "end" else f"{hit.card} {hit.label.split(' (')[0]}"
    assert got == want


# ── arm B: the destinations shell (CSD-149), planned through the host's `shell` part ──────────────────────────────
#
# The engine passes the shell part no variant; the part reads CIRIS_VARIANT_SHELL (the harness's `ab_variant`,
# exported on a B leg), or the variant it was made with. A journey has one `path:`, so the chat as a person does it
# under that shell is its own journey, chat_with_person_destinations.

B = host_adapters._Shell(nav_map.DESTINATIONS)


def _plan_b(j, name, has_agent=False, window="wide", shell=B):
    jd = jr.load(j, name)
    return jr.plan(j, jd, shell.opening(has_agent), has_agent, window, "agent" if has_agent else "node", {}, shell)


@pytest.mark.parametrize("has_agent", [False, True])
def test_under_the_destinations_shell_the_app_opens_on_chats(has_agent):
    assert B.opening(has_agent) == nav_map.opening_destinations() == {
        "screen": "CommunityChats", "destination": "chats", "circle": "", "tab": ""}


@pytest.mark.parametrize("has_agent", [False, True])
@pytest.mark.parametrize("window", ["wide", "compact"])
def test_arm_b_finds_the_chat_on_the_chats_list_with_no_navigation(j, has_agent, window):
    p = _plan_b(j, "chat_with_person_destinations", has_agent, window)
    # The person's three steps do not move with the mode. The list's own reads do: the rooms and the notes, and with
    # an AI assistant attached its conversation's read too, each answered before the person looks (CSD-110's one
    # block per read; the journey's `until:`).
    assert p.counts() == ({"steps": 11, "person": 3, "navigation": 0, "app": 3, "node": 5} if has_agent
                          else {"steps": 9, "person": 3, "navigation": 0, "app": 2, "node": 4})
    assert p.trace.contexts["CSD-110"] == {"mode": "agent" if has_agent else "node"}
    assert [s.label for s in p.steps if s.by == "person"] == ["press open_pair", "type body", "press send (send done)"]


@pytest.mark.parametrize("has_agent", [False, True])
def test_the_chat_s_own_path_under_arm_b_is_one_press_to_people(j, has_agent):
    # chat_with_person walked under CSD-149's shell: People is one press from Chats, then the row's Open chat
    p = _plan_b(j, "chat_with_person", has_agent)
    assert p.counts() == {"steps": 9, "person": 4, "navigation": 1, "app": 2, "node": 3}
    assert [s.inst for s in p.steps if s.other.get("navigation")] == ["destination_people"]


@pytest.mark.parametrize("has_agent", [False, True])
@pytest.mark.parametrize("window", ["wide", "compact"])
def test_arm_b_reaches_the_group_through_people_s_tag_and_the_group_s_row_both_drawn(j, has_agent, window):
    p = _plan_b(j, "group_member_invited", has_agent, window)
    assert p.counts() == {"steps": 10, "person": 6, "navigation": 2, "app": 1, "node": 3}
    nav = [s.inst for s in p.steps if s.other.get("navigation")]
    assert nav == ["destination_people", "row_contacts_group.<group>"]
    # the engine's step carries no `proposed`; the map says the frame draws People's tag (CIRISClient#543) and the
    # group's row, CSD-005's, is drawn under the variant too (CIRISClient#383; CSD-149 §2.11's last column)
    tags, proposed = nav_map.hops_destinations(B.opening(has_agent), "CommunityRoster", has_agent=has_agent)
    assert tags == nav and proposed == [False, False]


@pytest.mark.parametrize("has_agent", [False, True])
@pytest.mark.parametrize("window", ["wide", "compact"])
def test_arm_b_s_own_group_journey_walks_people_s_card_to_the_group_s_row(j, has_agent, window):
    """`group_member_invited_destinations` (CIRISClient#383): the group's row is CSD-005's own act, so the journey
    walks that card (its reads included) and does not take the row as a bare shell press. The person's steps are the
    same six as the shell-only plan above: People, the row, and the page's four."""
    p = _plan_b(j, "group_member_invited_destinations", has_agent, window)
    assert p.counts() == {"steps": 15, "person": 6, "navigation": 1, "app": 3, "node": 6}
    assert [s.inst for s in p.steps if s.other.get("navigation")] == ["destination_people"]
    person = [s.label.split(" (")[0] for s in p.steps if s.by == "person"]
    assert person == ["press destination_people", "press open_group", "press add_open", "pick add_contact.contact",
                      "press add_submit_invite", "confirm invite"]
    row = next(s for s in p.steps if s.label.startswith("press open_group"))
    assert "btn_contacts_open_group.$id" in row.tags       # the tag the screen draws (PeopleTags.groupOpen)
    # nothing of People's is left unasked on this path: the Groups section is drawn under the variant
    assert "CSD-005" not in p.not_asked()


# Arm B's specs (CIRISClient#546): each still lands on the moment its caption names under the shell, with or without
# an AI assistant, and a moment both arms of a task take carries the same masks, so `ab compare` reads it by one rule.
CHAT_STILLS_B = {"chats": "CSD-110 rooms answered", "chat_open": "CSD-091 room answered", "sent": "end"}
GROUP_STILLS_B = {"people": "CSD-005 groups answered", **GROUP_STILLS}


@pytest.mark.parametrize("spec, before, name, has_agent, want", [
    ("ux_after_chat", "ux_before_chat", "chat_with_person_destinations", False, CHAT_STILLS_B),
    ("ux_after_chat_agent", "ux_before_chat", "chat_with_person_destinations", True, CHAT_STILLS_B),
    ("ux_after_group", "ux_before_group", "group_member_invited_destinations", False, GROUP_STILLS_B),
    ("ux_after_group_agent", "ux_before_group", "group_member_invited_destinations", True, GROUP_STILLS_B),
])
@pytest.mark.parametrize("window", ["wide", "compact"])
def test_arm_b_s_specs_take_their_stills_on_the_moments_and_masks_arm_a_takes(j, spec, before, name, has_agent,
                                                                              want, window):
    doc, a = run_spec.load(RUNS / f"{spec}.yaml"), run_spec.load(RUNS / f"{before}.yaml")
    assert doc["devices"] == {"app": {"destination": name}} and doc["stills_floor"] == a["stills_floor"]
    p = _plan_b(j, name, has_agent, window)
    got = {}
    for s in doc["stills"]:
        after = s.get("after", "end")
        hit = next((st for st in p.steps if stills.after_matches(after, st)), None)
        got[s["name"]] = "end" if after == "end" else f"{hit.card} {hit.label.split(' (')[0]}"
    assert got == want
    masks_a = {s["name"]: s.get("mask") for s in a["stills"]}
    for s in doc["stills"]:
        if s["name"] in masks_a:
            assert s.get("mask") == masks_a[s["name"]], s["name"]


#: Task 2's own steps on the approving device, after the navigation: Add a device (CSD-094 `device_open`), the
#: request's Approve (`device_approve_open`), and Approve on the sheet (docs/ux-baseline/predicted.md, Task 2).
TASK_2_OWN_STEPS = 3


def test_the_approving_device_reaches_the_approve_card_in_three_presses_today_and_two_under_arm_b():
    # CSD-149 §6.3, 12 (decided 2026-12-18): My devices opens on CSD-133's page, and CSD-094's card is drawn on it
    # (§2.11, "One card drawn on another card's page"). Read the old way, through the keys row, arm B is 3 presses.
    a, b = host_adapters._Shell(nav_map.GRID), B
    for has_agent in (False, True):
        assert a.hops(a.opening(has_agent), "CSD-094", has_agent, "wide") == [
            "btn_my_things", "nav_instrument_devices_keys", "nav_epistemic_identity_management"]
        nav = b.hops(b.opening(has_agent), "CSD-094", has_agent, "wide")
        assert nav == ["destination_me", "nav_me_devices"]
        assert len(nav) + TASK_2_OWN_STEPS == 5                                 # Task 2, arm B: five steps
        assert len(a.hops(a.opening(has_agent), "CSD-094", has_agent, "wide")) + TASK_2_OWN_STEPS == 6
        # the key roster is the ID entry's; the card itself is reached by its own screen on today's shell
        assert b.hops(b.opening(has_agent), "IdentityManagement", has_agent, "wide") == ["destination_me", "nav_me_id"]


#: Task 2 as a dial: a desktop makes the ID, then a phone is added to it; the desktop approves, on CSD-094.
TASK_2_DIAL = {"dial": "task_2", "texts": {"username": "qaadmin", "password": "QaAdmin!2345", "confirm": "QaAdmin!2345"},
               "devices": {"a": {"platform": "linux", "destination": "new_id",
                                 "answers": {"name": "QA Owner", "age": "adult", "visible": False}},
                           "b": {"platform": "android", "destination": "add_device", "of": "a",
                                 "answers": {"visible": False}}}}


@pytest.mark.parametrize("variant, nav", [
    (nav_map.GRID, ["btn_my_things", "nav_instrument_devices_keys", "nav_epistemic_identity_management"]),
    (nav_map.DESTINATIONS, ["destination_me", "nav_me_devices"]),
])
def test_task_2_through_the_dial_is_the_shell_s_presses_to_the_approve_card_and_its_three_steps(j, variant, nav):
    # CIRISHarness#74: the dial asks the shell for CSD-094, the card, and plans the presses to the page it is drawn on
    from ciris_harness import card_dial as cd  # noqa: PLC0415
    shell = host_adapters._Shell(variant)
    p = cd.resolve(cd.parse_dial(TASK_2_DIAL, ov=j.ov), j, shell=shell)
    approver = [s for s in p.steps if s.device == "a" and s.card in (jr.SHELL, "CSD-094") and s.kind in cp.PERSON]
    assert [s.inst for s in approver if s.other.get("navigation")] == nav
    assert nav == shell.hops(shell.opening(False), "CSD-094", False, "wide")      # the same presses as nav_map's
    assert [s.inst for s in approver[len(nav):]] == ["device_open", "device_approve_open", "device_approve"]
    assert len(approver) == len(nav) + TASK_2_OWN_STEPS == (5 if variant == nav_map.DESTINATIONS else 6)


def test_arm_b_s_chat_is_the_same_task_as_arm_a_s(j):
    a, b = j.ov.destinations["chat_with_person"].body, j.ov.destinations["chat_with_person_destinations"].body
    for k in ("ends", "ends_on", "holds", "then", "unreadable"):
        assert a[k] == b[k], k
    assert a["path"][-1] == b["path"][-1]                     # the chat itself, walked the same way
    assert jr.load(j, "chat_with_person_destinations").seeds == jr.load(j, "chat_with_person").seeds


def test_the_variant_comes_from_the_environment_and_a_misspelt_one_is_an_error(monkeypatch):
    """The destinations shell is the default (CIRISClient#547): no variant, `control` and `destinations` plan it, and
    `circles` plans the old grid."""
    shell = host_adapters._Shell()
    monkeypatch.delenv(nav_map.VARIANT_ENV, raising=False)
    assert shell.variant() == "destinations" and shell.opening(False) == nav_map.opening_destinations()
    monkeypatch.setenv(nav_map.VARIANT_ENV, "control")
    assert shell.variant() == "destinations" and shell.opening(False)["screen"] == "CommunityChats"
    monkeypatch.setenv(nav_map.VARIANT_ENV, "destinations")
    assert shell.variant() == "destinations" and shell.opening(False)["screen"] == "CommunityChats"
    monkeypatch.setenv(nav_map.VARIANT_ENV, "circles")
    assert shell.variant() == "circles" and shell.opening(False) == nav_map.opening(has_agent=False)
    monkeypatch.setenv(nav_map.VARIANT_ENV, "destinatons")
    with pytest.raises(ValueError, match="destinatons"):
        shell.opening(False)
    with pytest.raises(jr.JourneyError, match="destinatons"):
        jr.opening(shell, False)


class _TodaysApp:
    """What today's app says on /state after its first run: no destination, a circle and a tab."""

    def state(self):
        return {"screen": "Contacts", "circle": "global-communities", "tab": "people"}


def test_a_leg_of_arm_b_stops_before_its_first_step_on_today_s_app():
    # The engine refuses a journey that does not start where the app opens; under arm B the shell's opening is
    # Chats with `destination: chats`, which today's app never reports, so nothing is driven on a shell not built.
    here = B.place("app", _TodaysApp())
    assert not jr.at_place(here, B.opening(False))
    assert jr.at_place(here, host_adapters._Shell(nav_map.GRID).opening(False))


# ── Arm B's plans are what the destinations shell draws (CIRISClient#543) ───────────────────────────────────────────
#
# The host's shell part plans arm B from CSD-149 (nav_map.build_destinations); the app draws it from
# ShellDestination.kt (`destinationOf`, the `ShellEntry` table, `firstPage`) under CIRIS_VARIANT_SHELL=destinations.
# These read the Kotlin as text, as nav_map reads CirclesNav.kt, and hold the two to the same placements and presses.

SHELL_KT = ROOT / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ShellDestination.kt"


def _kotlin_shell(text: str | None = None) -> dict:
    """destinationOf (screen -> destination or 'none'), the ShellEntry rows, and firstPage, read from the Kotlin."""
    import re
    src = SHELL_KT.read_text(encoding="utf-8") if text is None else text
    body = src[src.index("= when (screen) {"):src.index("\n}\n", src.index("= when (screen) {"))]
    dest = {}
    for m in re.finditer(r"((?:(?:is\s+)?Screen\.\w+\s*,?\s*(?://[^\n]*\n\s*)*)+)->\s*(?:ShellDestination\.(\w+)|null)", body):
        for s in re.findall(r"Screen\.(\w+)", m.group(1)):
            dest[s] = (m.group(2) or "none").lower()
    entries = []
    for m in re.finditer(r'^\s+(?:ME|MORE)_\w+\(\s*ShellDestination\.(\w+),\s*"(\w+)",\s*"[\w.]+",\s*listOf\(([^)]*)\)'
                         r'(?:,\s*opensOn = NavSurface\.(\w+))?', src, re.M):
        entries.append({"destination": m.group(1).lower(), "tag": m.group(2),
                        "surfaces": re.findall(r"NavSurface\.(\w+)", m.group(3)), "opens_on": m.group(4)})
    first = dict(re.findall(r"ShellDestination\.(\w+) -> Screen\.(\w+)", src[src.index("fun firstPage"):]))
    if len(dest) < 80 or len(entries) < 10 or len(first) != 5:
        raise AssertionError(f"ShellDestination.kt parsed to {len(dest)} screens, {len(entries)} entries, {len(first)} "
                             "first pages: the parser is wrong, not the app")
    return {"dest": dest, "entries": entries, "first": {k.lower(): v for k, v in first.items()}}


def _kotlin_chain(k: dict, screen: str, surface: str | None, has_agent: bool) -> list[str]:
    """The presses the Kotlin draws to reach `screen` from another destination (ShellEntry, openEntry)."""
    d = k["dest"][screen]
    chain = [f"destination_{d}"]
    if d not in ("me", "more"):
        return chain
    shape = nav_map.structure()["surfaces"]
    ids = nav_map._surface_ids(nav_map.NAV.read_text(encoding="utf-8"))
    entry = next(e for e in k["entries"] if surface in e["surfaces"])
    cards = [s for s in entry["surfaces"] if has_agent or not shape[s]["agent_only"]]
    chain.append(entry["tag"])
    if (entry["opens_on"] and surface != entry["opens_on"]) or (not entry["opens_on"] and len(cards) > 1):
        chain.append(nav_map.nav_tag(ids[surface]))
    return chain


@pytest.mark.parametrize("has_agent", [True, False])
def test_the_destinations_shell_draws_what_arm_b_plans(has_agent):
    k = _kotlin_shell()
    plans = nav_map.build_destinations(has_agent=has_agent)
    assert len(plans) > 40
    wrong = []
    for screen, plan in plans.items():
        if k["dest"].get(screen) != plan["destination"]:
            wrong.append(f"{screen}: the app places it on {k['dest'].get(screen)}, the plan on {plan['destination']}")
            continue
        drawn = _kotlin_chain(k, screen, plan["surface"], has_agent)
        planned = plan["chain"][:len(drawn)] if plan["destination"] not in ("me", "more") else plan["chain"]
        if drawn != planned:
            wrong.append(f"{screen}: the app's presses {drawn}, the plan's {plan['chain']}")
    assert not wrong, "\n".join(wrong)


def test_the_app_opens_where_arm_b_plans_and_draws_every_tag_the_card_says_is_drawn():
    k = _kotlin_shell()
    opening = nav_map.opening_destinations()
    assert k["first"][opening["destination"]] == opening["screen"]
    assert {d: k["first"][d] for d in ("chats", "people", "files")} == nav_map.shell_card()["first_screen"]
    card = nav_map.shell_card()
    drawn_by_card = {t for t, p in card["proposed"].items() if not p}
    drawn_by_app = ({f"destination_{d}" for d in nav_map.DESTINATION_NAMES} | {e["tag"] for e in k["entries"]}
                    | _chats_rows_drawn())
    # A row inside a destination's list is its card's screen's, not the frame's: People's group row (CIRISClient#383)
    # is drawn where the screen's tag builder makes it and the app hands the screen its destination under the variant.
    people = (SHELL_KT.parent / "ui" / "screens" / "PeopleSupport.kt").read_text(encoding="utf-8")
    app = (SHELL_KT.parent / "CIRISApp.kt").read_text(encoding="utf-8")
    if 'fun group(id: String) = "row_contacts_group.$id"' in people and "destination = peopleDestination" in app:
        drawn_by_app.add("row_contacts_group.<group>")
    drawn_by_app |= _assistant_item_drawn()
    assert drawn_by_app == drawn_by_card, (sorted(drawn_by_app ^ drawn_by_card))


#: The frame (CSD-149 section 2.1): the bar and the rail.
FRAME_KT = SHELL_KT.parent / "ui" / "shell" / "DestinationsShell.kt"


def _assistant_item_drawn(shell: str | None = None, frame: str | None = None) -> set:
    """The AI assistant's item (CSD-149 section 2.2): its tag, where the frame draws it on the bar AND the rail. One of
    the two alone is not drawn: compact and wide differ in nothing else (section 2.1, 3)."""
    import re
    shell = SHELL_KT.read_text(encoding="utf-8") if shell is None else shell
    frame = FRAME_KT.read_text(encoding="utf-8") if frame is None else frame
    m = re.search(r'internal const val ASSISTANT_TAG = "(\w+)"', shell)
    if not m:
        return set()
    bar = frame[frame.index("private fun BottomBar("):frame.index("private fun RowScope.BarItem(")]
    rail = frame[frame.index("private fun Rail("):frame.index("private fun RailItem(")]
    drawn = all(re.search(r"Item\(GlyphName\.\w+, [^\n]*ASSISTANT_TAG", part) for part in (bar, rail))
    return {m.group(1)} if drawn else set()


def test_the_assistant_item_check_goes_red_when_the_rail_stops_drawing_it():
    frame = FRAME_KT.read_text(encoding="utf-8")
    assert _assistant_item_drawn(frame=frame) == {"destination_assistant"}
    rail_at = frame.index("private fun Rail(")
    planted = frame[:rail_at] + frame[rail_at:].replace("ASSISTANT_TAG, on = assistant.on", "\"x\", on = assistant.on", 1)
    assert planted != frame and _assistant_item_drawn(frame=planted) == set()
    assert nav_map.shell_card()["proposed"]["destination_assistant"] is False   # the card says the frame draws it


#: The Chats list under the variant (CSD-110, CIRISClient#382): where a conversation's row is drawn.
CHATS_KT = SHELL_KT.parent / "ui" / "screens" / "ChatsScreen.kt"


def _chats_rows_drawn(src: str | None = None) -> set:
    """The row tags of CSD-149 section 2.11 that the Chats list draws: a conversation's row, keyed by its room; notes
    to self's open act, keyed by its room (`self` without one); and the AI assistant's open act."""
    src = CHATS_KT.read_text(encoding="utf-8") if src is None else src
    keyed = set(re.findall(r'testable\("(row_community_chats_room)\.\$\w+"', src))
    keyed |= set(re.findall(r'tag = "(btn_community_chats_open_note)\.\$key"', src))
    plain = set(re.findall(r'tag = "(btn_community_chats_open_agent)"', src))
    return {f"{t}.<room>" for t in keyed} | plain


def test_the_chats_row_check_goes_red_when_the_list_stops_drawing_the_row():
    src = CHATS_KT.read_text(encoding="utf-8")
    assert _chats_rows_drawn(src) == {"row_community_chats_room.<room>", "btn_community_chats_open_note.<room>",
                                      "btn_community_chats_open_agent"}
    planted = src.replace('testable("row_community_chats_room.$key"', 'testable("row_chats_room.$key"', 1)
    assert planted != src
    card = nav_map.shell_card()
    assert card["proposed"]["row_community_chats_room.<room>"] is False        # the card says the list draws it
    assert "row_community_chats_room.<room>" not in _chats_rows_drawn(planted)  # and the planted list does not


def test_the_shell_check_goes_red_on_a_misplaced_card():
    src = SHELL_KT.read_text(encoding="utf-8")
    planted = src.replace('"nav_more_record", "nav.tab.record", listOf(NavSurface.Audit)',
                          '"nav_more_record", "nav.tab.record", listOf(NavSurface.Audit, NavSurface.Help)', 1)
    planted = planted.replace('"nav_more_help", "nav.instrument.help", listOf(NavSurface.Help)',
                              '"nav_more_help", "nav.instrument.help", listOf()', 1)
    assert planted != src
    k = _kotlin_shell(planted)
    plan = nav_map.build_destinations(has_agent=True)["Help"]
    assert _kotlin_chain(k, "Help", plan["surface"], True) != plan["chain"]
