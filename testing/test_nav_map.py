"""The shell hop is derived from the shell's card and the client, and must stay derived.

FSD/CSD_STANDARD.md §5: a flow never encodes the walk to its first screen. The
runner does it, so a re-home is one fix instead of one per flow. That only
holds while the runner can answer "where does Screen X live" from the card's
placement map (CSD-149 §2.7, §2.11) and the client's own routes — the moment
anyone writes that map by hand it becomes a second source, and it drifts the
first time a surface moves. Silently: a wrong hop looks exactly like a screen
that failed to compose.
"""

from __future__ import annotations

import pathlib
import re

import pytest

from testing.gate import nav_map

#: Screens CSD flows start on (CIRISClient#45), one per kind of hop: a More row's list, a Me entry of one card, the
#: group's row on People, and a destination's first page.
CSD_SCREENS = ["HealthReputation", "IdentityManagement", "CommunityRoster", "Contacts"]

KT = pathlib.Path(nav_map.CLIENT)


@pytest.fixture(scope="module")
def hops() -> dict[str, list[str]]:
    return nav_map.hops_for(has_agent=True)


def test_the_tag_rule_matches_the_clients_own():
    """`navTag` is one rule (NavTags.kt); two copies is one too many."""
    src = (KT / "ui" / "nav" / "NavTags.kt").read_text(encoding="utf-8")
    assert '"nav_epistemic_" + slug(surface.id)' in src
    assert nav_map.nav_tag("health-reputation") == "nav_epistemic_health_reputation"


@pytest.mark.parametrize("screen", CSD_SCREENS)
def test_every_csd_screen_has_a_route(hops, screen):
    chain = hops.get(screen)
    assert chain, f"no route to {screen!r} — a CSD flow starting there cannot be reached"
    assert chain[0].startswith("destination_"), f"{screen}: a chain starts on a destination"


def test_a_destination_s_first_page_is_one_press_and_ends_on_the_destination(hops):
    assert hops["Contacts"] == ["destination_people"]
    assert nav_map.expected_tail("contacts") == "destination_people"
    assert hops["Constitutional"] == ["destination_more", "nav_more_rules", "nav_epistemic_constitutional"]
    assert hops["EnvironmentInfo"] == ["destination_more", "nav_more_around"]          # one press (CIRISClient#757)
    assert nav_map.expected_tail("constitutional") == "nav_epistemic_constitutional"
    assert nav_map.expected_tail("identity-management") == "nav_me_id"


def test_the_grid_s_tags_are_in_no_hop(hops):
    """The grid of circles and tabs was deleted (CIRISClient#547, phase 2)."""
    for screen, chain in hops.items():
        assert not any(t.startswith(("circle_", "tab_", "nav_instrument_")) or t == "btn_my_things" for t in chain), screen


def test_the_node_build_is_a_subset(hops):
    node = nav_map.hops_for(has_agent=False)
    assert "Interact" not in node and "Interact" in hops
    for screen, chain in node.items():
        assert screen in hops, screen


def test_the_map_is_not_trivially_small(hops):
    """A parser that silently matches nothing returns {} and every lookup then
    fails as "no route", which reads as a nav problem. `nav-gate-registry` in
    this repo's readiness gates exists for the same reason: a parser that finds
    nothing where the construct plainly exists must fail loudly."""
    assert len(hops) > 40, (
        f"only {len(hops)} screens resolved; the client declares far more, so the "
        f"parser is matching a subset of the declaration forms"
    )


def test_no_hop_repeats_a_tag(hops):
    """`Sessions -> nav_epistemic_interact -> nav_epistemic_interact` was the
    first parser's output: a child whose own id had not been resolved fell back
    to its parent's tag twice. A repeated tag means a lookup returned nothing
    and something else filled the gap."""
    for screen, chain in hops.items():
        assert len(chain) == len(set(chain)), f"{screen}: repeated tag in {chain}"


def test_two_surfaces_one_screen_keeps_both_hops():
    """Two surfaces that open one Screen each keep their own route. The first
    case was Account and AgentSettings, both opening Screen.Settings: the
    Screen-keyed `setdefault` dropped Account without a word. Account is gone
    (#93: there is no account, only identities), so the property is pinned
    on a synthetic source rather than on a surface that no longer exists."""
    src = (
        "private fun surfaceToScreen(s: NavSurface): Screen = when (s) {\n"
        "    ai.ciris.NavSurface.A -> Screen.Shared\n"
        "    ai.ciris.NavSurface.B -> Screen.Shared\n"
        "}\n"
        "internal fun screenToSurface(s: Screen): NavSurface? = when (s) {\n"
        "    Screen.Shared -> ai.ciris.NavSurface.B\n"
        "}\n"
    )
    routes = nav_map._routes(src)
    assert ("A", "Shared") in routes and ("B", "Shared") in routes, routes
    # Screen.Shared is keyed by the surface the shell lights on it.
    assert nav_map._screen_routes(src) == {"Shared": "B"}


def test_there_is_no_account_surface():
    """#93 deleted the Account row: sign-out lives on My Identity."""
    assert "Account" not in nav_map._surface_hops()
    assert "Account" not in nav_map._surface_hops(has_agent=False)


def test_an_undisambiguated_shared_screen_fails_loudly():
    """Two surfaces, one screen, and screenToSurface naming neither: the map must
    refuse rather than pick one."""
    src = (
        "private fun surfaceToScreen(s: NavSurface): Screen = when (s) {\n"
        "    NavSurface.A -> Screen.Shared\n"
        "    NavSurface.B -> Screen.Shared\n"
        "}\n"
        "internal fun screenToSurface(s: Screen): NavSurface? = when (s) {\n"
        "    Screen.Shared -> null\n"
        "}\n"
    )
    with pytest.raises(ValueError, match="will not guess"):
        nav_map._screen_routes(src)
    # ...and the same source, disambiguated, resolves.
    ok = src.replace("Screen.Shared -> null", "Screen.Shared -> ai.ciris.NavSurface.B")
    assert nav_map._screen_routes(ok) == {"Shared": "B"}


def test_a_route_table_that_parses_to_nothing_fails_loudly():
    with pytest.raises(ValueError):
        nav_map._routes("fun nothing() = Unit")


def test_flow_only_is_derived_and_disjoint_from_the_tree():
    """screen_atlas.FLOW_ONLY was hand-written and dead: no member was ever a hop,
    so its branch never ran, and it listed a nonexistent `Manage` and missed
    `UserChat`. Derived, it cannot do either. A chat with a person is a row of
    Chats in the destinations shell (CSD-149 §2.7), so it is no longer flow-only."""
    from testing.gate import screen_atlas

    flow = screen_atlas.flow_only()
    screens = nav_map.screen_classes()
    assert flow <= screens, f"flow_only names screens that do not exist: {sorted(flow - screens)}"
    assert "Manage" not in flow
    assert "UserChat" not in flow
    for pre in ("Startup", "Login", "Setup", "ServerConnection", "ClaimNode", "VerifyAgent", "AddFederationId"):
        assert pre in flow, pre
    assert not flow & set(nav_map.hops_for(has_agent=True)), "a flow-only screen the shell reaches is not flow-only"
    assert not flow & screen_atlas.SHELL


# ── the destinations shell, derived from CSD-149 and nothing else ─────────

@pytest.fixture(scope="module")
def card149() -> dict:
    return nav_map.shell_card()


def test_every_placement_of_csd149_has_a_way_or_says_it_has_none(card149):
    hops = nav_map.build_destinations(has_agent=True)
    routed = {s for s, _ in nav_map._routes(nav_map.APP.read_text(encoding="utf-8"))}
    reached = {v["surface"] for v in hops.values()}
    for surface, p in card149["placed"].items():
        if p is None:
            assert surface not in reached, f"{surface} has no row in CSD-149 and a way in the map"
        elif surface in routed:
            assert surface in reached, f"{surface} is placed on {p['destination']} and the map has no way there"
    assert all(v["chain"][0].startswith("destination_") for v in hops.values())


def test_the_destinations_follow_the_cards_rule():
    hops = nav_map.build_destinations(has_agent=True)
    assert hops["Contacts"]["chain"] == ["destination_people"]
    assert hops["Files"]["chain"] == ["destination_files"]
    assert hops["CommunityChats"]["chain"] == hops["AffiliationsChats"]["chain"] == ["destination_chats"]
    assert hops["Help"]["chain"] == ["destination_more", "nav_more_help"]              # a row of one card opens it
    assert hops["IdentityManagement"]["chain"] == ["destination_me", "nav_me_id"]   # an entry of one card opens it
    # My devices holds several cards and opens on one card's page (§2.11): that card is the entry, the others a row
    assert hops["MyDevices"]["chain"] == ["destination_me", "nav_me_devices"]
    assert hops["OwnedAgents"]["chain"] == ["destination_me", "nav_me_devices", "nav_epistemic_owned_agents"]
    assert hops["OwnedAgents"]["proposed"] == [False, False, False]   # the frame draws Me and My devices (#543)
    assert hops["CommunityRoster"]["chain"] == ["destination_people", "row_contacts_group.<group>"]
    assert hops["UserChat"]["chain"][0] == "destination_chats"


def test_more_s_agent_row_is_there_only_with_an_agent():
    assert "LLMSettings" in nav_map.build_destinations(has_agent=True)
    assert "LLMSettings" not in nav_map.build_destinations(has_agent=False)


def test_the_open_destination_is_not_pressed_again():
    place = nav_map.opening()
    assert nav_map.hops_destinations(place, "CommunityChats", has_agent=False) == ([], [])
    assert nav_map.hops_destinations(place, "Contacts", has_agent=False) == (["destination_people"], [False])


def test_a_placement_the_frame_cannot_reach_fails_loudly(monkeypatch):
    text = nav_map.SHELL_CARD.read_text(encoding="utf-8")
    broken = text.replace("| Help | CSD-042 | Help | **More**, help | |", "| Help | CSD-042 | Help | **Elsewhere**, help | |")
    assert broken != text
    with pytest.raises(ValueError, match="Elsewhere"):
        nav_map.shell_card(broken)
    # More's help row taken out of §2.11: Help is still placed there, and the map will not guess a way
    gone = re.sub(r"^\| More: help \|.*$", "", text, flags=re.M)
    assert gone != text
    parsed = nav_map.shell_card(gone)
    monkeypatch.setattr(nav_map, "shell_card", lambda text=None: parsed)
    with pytest.raises(ValueError, match="Help is placed under more, 'help'"):
        nav_map.build_destinations(has_agent=True)


def test_a_card_drawn_on_another_card_s_page_is_reached_there():
    # CSD-149 §2.11: CSD-094's card is drawn on the page My devices opens on (CSD-133's), not on its own screen
    d = nav_map.shell_card()
    assert d["drawn_on"] == {"CSD-094": "MyDevices", "CSD-095": "MyDevices"}
    assert d["opens_on"] == {("me", "my devices"): "MyDevices"}
    place = nav_map.opening()
    for has_agent in (False, True):
        assert nav_map.card_screen("CSD-094", has_agent) == "MyDevices"
        assert nav_map.hops_destinations(place, "CSD-094", has_agent=has_agent) == (
            ["destination_me", "nav_me_devices"], [False, False])
        assert nav_map.card_screen("CSD-037", has_agent) == "IdentityManagement"


def test_the_card_on_page_tables_fail_loudly_when_broken():
    text = nav_map.SHELL_CARD.read_text(encoding="utf-8")
    # the lead line gone: the map will not fall back to listing the entry's cards
    gone = text.replace("**One card drawn on another card's page.**", "**Cards elsewhere.**")
    assert gone != text
    with pytest.raises(ValueError, match="One card drawn on another card's page"):
        nav_map.shell_card(gone)
    # a page that is no surface of §2.7
    wrong = text.replace("| CSD-094 | IdentityManagement | MyDevices |", "| CSD-094 | IdentityManagement | Nowhere |")
    assert wrong != text
    with pytest.raises(ValueError, match="Nowhere"):
        nav_map.shell_card(wrong)
    # an entry that is none of §2.11's
    stray = text.replace("| Me: My devices | MyDevices |", "| Me: Your gadgets | MyDevices |")
    assert stray != text
    with pytest.raises(ValueError, match="Your gadgets"):
        nav_map.shell_card(stray)


def test_agent_only_cards_are_read_from_the_card():
    """§2.7 marks the agent-only cards ("agent only"), and every card under More, the agent is one (§2.11, rule 3)."""
    placed = nav_map.shell_card()["placed"]
    agent_only = {s for s, p in placed.items() if p and p["agent_only"]}
    assert {"Interact", "ClientInterface", "WiseAuthority", "LLMSettings", "Skills"} <= agent_only
    assert not agent_only & {"Contacts", "Notes", "Files", "IdentityManagement", "Help"}
    node = nav_map.build_destinations(has_agent=False)
    assert "WiseAuthority" not in node and "Notes" in node


def test_a_phone_in_a_chat_presses_back_before_a_destination():
    in_chat = {"screen": "UserChat", "destination": "chats"}
    assert nav_map.hops_destinations(in_chat, "Contacts", has_agent=False, compact=True) == (
        [nav_map.BACK_TAG, "destination_people"], [False, False])
    assert nav_map.hops_destinations(in_chat, "Contacts", has_agent=False) == (["destination_people"], [False])
