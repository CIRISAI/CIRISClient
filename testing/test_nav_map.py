"""The shell hop is derived from the client, and must stay derived.

FSD/CSD_STANDARD.md §5: a flow never encodes the walk to its first screen. The
runner does it, so a sidebar reorder is one fix instead of one per flow. That
only holds while the runner can answer "where does Screen X live" from the
client's own tables — the moment anyone writes that map by hand it becomes a
second source, and it drifts the first time a surface changes group. Silently:
a wrong hop looks exactly like a screen that failed to compose.
"""

from __future__ import annotations

import pathlib
import re

import pytest

from testing.gate import nav_map

#: The four the CSD flows need (CIRISClient#45). Named explicitly because they
#: are the reason this module exists, and because two of them were MISSING from
#: the first version of the parser — it terminated on `\n\s*\)` and those
#: declarations close with `,)` on the same line as their last argument. The
#: symptom was "no sidebar route", which reads as a nav gap rather than a parser
#: bug, and that is exactly the kind of wrong answer a derived map must not give.
CSD_SCREENS = ["HealthReputation", "Constitutional", "LayerFamily", "LayerLocalCommunity"]


@pytest.fixture(scope="module")
def hops() -> dict[str, list[str]]:
    return nav_map.build()


def test_the_tag_rules_match_the_clients_own(hops):
    """`navTag`, `circleTag`, `Tab.tag` and `Instrument.tag` are one rule each; two copies is one too many."""
    src = nav_map.TREE.read_text(encoding="utf-8")
    assert 'fun navTag(surface: NavSurface): String = "nav_epistemic_" + slug(surface.id)' in src
    assert 'fun circleTag(scope: CohortScope): String = "circle_" + slug(scope.id)' in src
    assert 'val tag: String get() = "tab_$id"' in src
    assert 'val tag: String get() = "nav_instrument_" + id.replace(\'-\', \'_\')' in src
    assert 'const val MY_THINGS_TAG = "btn_my_things"' in src
    assert nav_map.nav_tag("health-reputation") == "nav_epistemic_health_reputation"
    assert nav_map.circle_tag("local-community") == "circle_local_community"
    assert nav_map.instrument_tag("this-node") == "nav_instrument_this_node"


@pytest.mark.parametrize("screen", CSD_SCREENS)
def test_every_csd_screen_has_a_route(hops, screen):
    chain = hops.get(screen)
    assert chain, f"no route to {screen!r} — a CSD flow starting there cannot be reached"
    assert chain[0].startswith("circle_") or chain[0] == nav_map.MY_THINGS, f"{screen}: a chain starts on a circle or on My things"
    assert chain[-1].startswith(("nav_epistemic_", "tab_")), f"{screen}: the hop must end on a row or on the tab that shows it directly"


def test_a_single_card_tab_shows_the_card_and_the_chain_ends_on_the_tab(hops):
    """People is Contacts: in every circle but one it is the tab's only card, so
    the shell shows it directly and there is no row to click. A chain that
    named `nav_epistemic_contacts` there would be a ghost."""
    assert hops["Contacts"] == ["circle_agent", "tab_people"], hops["Contacts"]
    assert nav_map.expected_tail("contacts") == "tab_people"
    # and a multi-card tab ends on the row
    assert hops["Constitutional"] == ["circle_global_commons", "tab_safety", "nav_epistemic_constitutional"], hops["Constitutional"]
    assert nav_map.expected_tail("constitutional") == "nav_epistemic_constitutional"


def test_an_instrument_surface_is_reached_through_my_things(hops):
    assert hops["ManageNodes"] == [nav_map.MY_THINGS, "nav_instrument_this_node", "nav_epistemic_nodes"], hops["ManageNodes"]


def test_the_node_build_is_a_subset(hops):
    node = nav_map.build(has_agent=False)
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
    assert "Account" not in nav_map.build_surfaces()
    assert "Account" not in nav_map.build_surfaces(has_agent=False)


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
    `UserChat`. Derived, it cannot do either."""
    from testing.gate import screen_atlas

    flow = screen_atlas.flow_only()
    screens = nav_map.screen_classes()
    assert flow <= screens, f"flow_only names screens that do not exist: {sorted(flow - screens)}"
    assert "Manage" not in flow
    assert "UserChat" in flow
    for pre in ("Startup", "Login", "Setup", "ServerConnection", "ClaimNode", "VerifyAgent", "AddFederationId"):
        assert pre in flow, pre
    assert not flow & set(nav_map.build(has_agent=True)), "a flow-only screen the tree reaches is not flow-only"
    assert not flow & screen_atlas.SHELL


# ── arm B: the destinations shell, derived from CSD-149 and nothing else ─────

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
    # Your devices holds several cards and opens on one card's page (§2.11): that card is the entry, the others a row
    assert hops["MyDevices"]["chain"] == ["destination_me", "nav_me_devices"]
    assert hops["OwnedAgents"]["chain"] == ["destination_me", "nav_me_devices", "nav_epistemic_owned_agents"]
    assert hops["OwnedAgents"]["proposed"] == [False, False, False]   # the frame draws Me and Your devices (#543)
    assert hops["CommunityRoster"]["chain"] == ["destination_people", "row_contacts_group.<group>"]
    assert hops["UserChat"]["chain"][0] == "destination_chats"


def test_more_s_agent_row_is_there_only_with_an_agent():
    assert "LLMSettings" in nav_map.build_destinations(has_agent=True)
    assert "LLMSettings" not in nav_map.build_destinations(has_agent=False)


def test_the_open_destination_is_not_pressed_again():
    place = nav_map.opening_destinations()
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
    # CSD-149 §2.11: CSD-094's card is drawn on the page Your devices opens on (CSD-133's), not on its own screen
    d = nav_map.shell_card()
    assert d["drawn_on"] == {"CSD-094": "MyDevices", "CSD-095": "MyDevices"}
    assert d["opens_on"] == {("me", "your devices"): "MyDevices"}
    place = nav_map.opening_destinations()
    for has_agent in (False, True):
        assert nav_map.card_screen("CSD-094", nav_map.DESTINATIONS, has_agent) == "MyDevices"
        assert nav_map.card_screen("CSD-094", nav_map.GRID, has_agent) == "IdentityManagement"
        assert nav_map.hops_destinations(place, "CSD-094", has_agent=has_agent) == (
            ["destination_me", "nav_me_devices"], [False, False])
        assert nav_map.card_screen("CSD-037", nav_map.DESTINATIONS, has_agent) == "IdentityManagement"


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
    stray = text.replace("| Me: Your devices | MyDevices |", "| Me: Your gadgets | MyDevices |")
    assert stray != text
    with pytest.raises(ValueError, match="Your gadgets"):
        nav_map.shell_card(stray)
