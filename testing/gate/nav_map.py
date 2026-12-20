"""Where a flow's first screen lives in the shell, derived from the client.

    python3 -m testing.gate.nav_map                 # print the map
    python3 -m testing.gate.nav_map --screen HealthReputation

THE FLOW NEVER ENCODES THE HOP (FSD/CSD_STANDARD.md §5). Before a flow runs, the
runner walks to its first step's `requires: screen:` through the shell; the
flow asserts arrival and nothing else. That is why a re-home is one fix in the
runner instead of one per flow — and it only works if the runner can answer
"where does Screen X live" without anybody maintaining a table by hand.

DERIVED, NOT TRANSCRIBED. Everything here comes out of the client's own sources:

    CirclesNav.kt        Placement(NavSurface.X, Tab.Y, <circles>, agentOnly)
                         Instrument("<id>", …, listOf(NavSurface.A, …))
                         circleTag / Tab.tag / Instrument.tag / navTag — the tag rules
    EpistemicNav.kt      object <Name> : NavSurface(id = "<surface-id>", …)
    CIRISApp.kt          NavSurface.<Name> -> Screen.<Screen>

THE SHELL (locked spec, wave 1). Five circles, seven tabs, six instruments —
ONE tree. A surface in a tab is reached by its circle, then its tab, then its
row; a surface under an instrument by My things, the instrument, then its row.
A tab holding exactly ONE card shows that card directly, so its chain ends on
the tab — there is no row to click, and inventing one would be a ghost.

A hand-written map would be a second source for a question the client already
answers, and it would drift the first time a surface moved — silently, because
a wrong hop looks exactly like a screen that failed to compose. Parsed with `re`
per AGENTS.md: a check that requires a build has already lost.
"""
from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

CLIENT = Path(__file__).resolve().parents[2] / "client" / "shared" / "src" / "commonMain" / "kotlin" / "ai" / "ciris" / "mobile" / "shared"
NAV = CLIENT / "ui" / "nav" / "EpistemicNav.kt"
TREE = CLIENT / "ui" / "nav" / "CirclesNav.kt"
APP = CLIENT / "CIRISApp.kt"

#: The five circles, in rail order, by CohortScope id (ui/nav/CohortScope.kt).
CIRCLES = ["agent", "family", "local-community", "global-communities", "global-commons"]
#: The named circle sets CirclesNav.kt uses, mirrored so a placement resolves.
CIRCLE_SETS = {
    "ALL": CIRCLES,
    "FAMILY_OUT": CIRCLES[1:],
    "NEIGHBOURS_OUT": CIRCLES[2:],
}
SCOPE_NAMES = {
    "AGENT": "agent", "FAMILY": "family", "LOCAL_COMMUNITY": "local-community",
    "GLOBAL_COMMUNITIES": "global-communities", "GLOBAL_COMMONS": "global-commons",
}
MY_THINGS = "btn_my_things"


def slug(nav_id: str) -> str:
    """`CirclesNav.slug` — the one rule, mirrored: `-` becomes `_`."""
    return nav_id.replace("-", "_")


def nav_tag(surface_id: str) -> str:
    """`CirclesNav.navTag` — a surface's row, wherever it is listed."""
    return "nav_epistemic_" + slug(surface_id)


def circle_tag(scope_id: str) -> str:
    return "circle_" + slug(scope_id)


def tab_tag(tab_id: str) -> str:
    return "tab_" + tab_id


def instrument_tag(instrument_id: str) -> str:
    return "nav_instrument_" + slug(instrument_id)


def _declarations(nav_src: str):
    r"""Yield (surface name, argument text) for every `object X : NavSurface(...)`, paren-balanced."""
    for m in re.finditer(r"object\s+(\w+)\s*:\s*NavSurface\(", nav_src):
        name = m.group(1)
        i, depth = m.end(), 1
        while i < len(nav_src) and depth:
            if nav_src[i] == "(":
                depth += 1
            elif nav_src[i] == ")":
                depth -= 1
            i += 1
        yield name, nav_src[m.end():i - 1]


def _surface_ids(nav_src: str) -> dict[str, str]:
    """`object Delegations : NavSurface(...)` -> its surface id, both call forms."""
    out: dict[str, str] = {}
    for name, body in _declarations(nav_src):
        named = re.search(r'id\s*=\s*"([a-z0-9-]+)"', body)
        if named:
            out[name] = named.group(1)
            continue
        positional = re.match(r'\s*"([a-z0-9-]+)"', body)
        if positional:
            out[name] = positional.group(1)
    return out


def _placements(tree_src: str) -> list[dict]:
    """Every `Placement(NavSurface.X, Tab.Y, <circles>, agentOnly = …)` in CirclesNav.kt."""
    out: list[dict] = []
    for m in re.finditer(r"Placement\(\s*NavSurface\.(\w+)\s*,\s*Tab\.(\w+)\s*,\s*(.*?)\)\s*,?\s*\n", tree_src):
        surface, tab, rest = m.group(1), m.group(2).lower(), m.group(3)
        agent_only = "agentOnly = true" in rest
        circles_txt = rest.split(", agentOnly")[0].strip()
        if circles_txt in CIRCLE_SETS:
            circles = list(CIRCLE_SETS[circles_txt])
        else:
            names = re.findall(r"\b([A-Z_]+)\b", circles_txt)
            circles = [SCOPE_NAMES[n] for n in names if n in SCOPE_NAMES]
        if not circles:
            raise ValueError(f"placement of {surface}: could not read its circles from {circles_txt!r}")
        out.append({"surface": surface, "tab": tab, "circles": circles, "agent_only": agent_only})
    if not out:
        raise ValueError("no Placement(...) parsed from CirclesNav.kt — the parser is wrong, not the tree")
    return out


def _instruments(tree_src: str) -> list[dict]:
    """Every `Instrument("id", …, listOf(NavSurface.A, …), agentOnly = setOf(…))`."""
    out: list[dict] = []
    for m in re.finditer(r'Instrument\(\s*"([a-z-]+)"', tree_src):
        i, depth = m.end(), 1
        while i < len(tree_src) and depth:
            depth += (tree_src[i] == "(") - (tree_src[i] == ")")
            i += 1
        body = tree_src[m.end():i - 1]
        lists = re.findall(r"listOf\((.*?)\)", body, re.S)
        surfaces = re.findall(r"NavSurface\.(\w+)", lists[0]) if lists else []
        agent_only = re.findall(r"NavSurface\.(\w+)", (re.search(r"agentOnly\s*=\s*setOf\((.*?)\)", body, re.S) or [None, ""])[1]) \
            if "agentOnly" in body else []
        # `requiresAgent = true` — the whole instrument goes with the agent (This agent).
        if re.search(r"requiresAgent\s*=\s*true", body):
            agent_only = list(surfaces)
        out.append({"id": m.group(1), "surfaces": surfaces, "agent_only": agent_only})
    if not out:
        raise ValueError("no Instrument(...) parsed from CirclesNav.kt — the parser is wrong, not the tree")
    # A comment between `Instrument(` and its id hid a whole instrument once,
    # and its surfaces simply vanished from the map. Every construction must parse.
    declared = len(re.findall(r"\n\s*Instrument\(", tree_src))
    if declared != len(out):
        raise ValueError(f"{declared} Instrument(...) in CirclesNav.kt but {len(out)} parsed — the parser is wrong, not the tree")
    return out


def _routes(app_src: str) -> list[tuple[str, str]]:
    """Every (NavSurface, Screen) pair in `surfaceToScreen` — ALL of them.

    Two surfaces may open one screen: `Account` and `AgentSettings` both route
    to `Screen.Settings` (CIRISClient#51). A Screen-keyed dict can hold one, and
    the `setdefault` this replaces kept AgentSettings and dropped Account without
    a word — 49 hops where there are 50, and a CSD for the Account card refused
    for a hop the map had thrown away.
    """
    pairs = [(m.group(1), m.group(2))
             for m in re.finditer(r"NavSurface\.(\w+)\s*->\s*Screen\.(\w+)", app_src)]
    if not pairs:
        raise ValueError("no NavSurface.X -> Screen.Y parsed from CIRISApp.kt — the parser is wrong, not the app")
    return pairs


def _lit_surfaces(app_src: str) -> dict[str, str | None]:
    """Screen -> the NavSurface `screenToSurface` lights for it (None for `-> null`).

    The app's own answer to "which card is this screen", read from the function
    rather than guessed, so a screen that two surfaces open is keyed by the one
    the shell highlights on it.
    """
    start = app_src.find("fun screenToSurface(")
    if start < 0:
        raise ValueError("fun screenToSurface not found in CIRISApp.kt — the parser is wrong, not the app")
    open_at = app_src.find("{", start)
    depth, i = 0, open_at
    while i < len(app_src):
        depth += {"{": 1, "}": -1}.get(app_src[i], 0)
        if depth == 0:
            break
        i += 1
    body = app_src[open_at + 1:i]
    out: dict[str, str | None] = {}
    branch = re.compile(
        r"((?:(?:is\s+)?Screen\.\w+\s*,\s*)*(?:is\s+)?Screen\.\w+)\s*->\s*"
        r"(?:[\w.]*NavSurface\.(\w+)|null)"
    )
    for m in branch.finditer(body):
        for screen in re.findall(r"Screen\.(\w+)", m.group(1)):
            out[screen] = m.group(2)
    if not out:
        raise ValueError("screenToSurface found but no branch parsed — the parser is wrong, not the app")
    return out


def _screen_routes(app_src: str) -> dict[str, str]:
    """Screen name -> THE NavSurface its hop is keyed by.

    One surface per screen: the only one, or — when several open it — the one
    `screenToSurface` lights. A screen several surfaces open and the app does
    not disambiguate is an ERROR, not a coin toss: a parser that silently keeps
    one answer is how Account went missing. Every surface's own hop, including
    the ones this cannot key by screen, is in [build_surfaces].
    """
    by_screen: dict[str, list[str]] = {}
    for surface, screen in _routes(app_src):
        by_screen.setdefault(screen, [])
        if surface not in by_screen[screen]:
            by_screen[screen].append(surface)
    lit: dict[str, str | None] | None = None
    out: dict[str, str] = {}
    for screen, surfaces in by_screen.items():
        if len(surfaces) == 1:
            out[screen] = surfaces[0]
            continue
        if lit is None:
            lit = _lit_surfaces(app_src)
        pick = lit.get(screen)
        if pick not in surfaces:
            raise ValueError(
                f"Screen.{screen} is opened by {surfaces} and screenToSurface lights "
                f"{pick!r}, which is none of them — the map cannot say which hop "
                f"Screen.{screen} is, and will not guess"
            )
        out[screen] = pick
    return out


def _hop(surface: str, ids: dict[str, str], placements: list[dict], by_surface: dict[str, dict],
         inst_of: dict[str, dict], has_agent: bool) -> list[str] | None:
    """The chain to one surface on this build, or None when it has no row here."""
    if surface not in ids:
        return None
    p = by_surface.get(surface)
    if p is not None:
        if p["agent_only"] and not has_agent:
            return None
        circle = p["circles"][0]
        chain = [circle_tag(circle), tab_tag(p["tab"])]
        if len(_cards(placements, circle, p["tab"], has_agent)) > 1:
            chain.append(nav_tag(ids[surface]))
        return chain
    inst = inst_of.get(surface)
    if inst is not None:
        if surface in inst["agent_only"] and not has_agent:
            return None
        return [MY_THINGS, instrument_tag(inst["id"]), nav_tag(ids[surface])]
    return None


def screen_classes() -> set[str]:
    """Every member of `sealed class Screen` in CIRISApp.kt, brace-matched.

    The same read `packaging/check_csd_v3.py:_screen_classes` does: a one-line
    regex misses multi-line declarations (`UserChat`). Empty is an error — the
    class plainly exists, so finding nothing means the parser is wrong.
    """
    src = APP.read_text(encoding="utf-8")
    start = src.find("sealed class Screen")
    open_at = src.find("{", start)
    if start < 0 or open_at < 0:
        raise ValueError("sealed class Screen not found in CIRISApp.kt — the parser is wrong, not the app")
    depth, i = 0, open_at
    while i < len(src):
        depth += {"{": 1, "}": -1}.get(src[i], 0)
        if depth == 0:
            break
        i += 1
    members = set(re.findall(r"^\s+(?:data\s+)?(?:object|class)\s+(\w+)", src[open_at + 1:i], re.M))
    if not members:
        raise ValueError("sealed class Screen has no parsed members — the parser is wrong, not the app")
    return members


def _cards(placements: list[dict], circle: str, tab: str, has_agent: bool) -> list[str]:
    return [p["surface"] for p in placements
            if p["tab"] == tab and circle in p["circles"] and (has_agent or not p["agent_only"])]


def build(has_agent: bool = True) -> dict[str, list[str]]:
    """screen -> the tags to click, in order, to get there.

    `has_agent` picks the build: the node build is a subset (a placement
    marked agentOnly is absent), and a tab that has ONE card on this build
    shows it directly, so the chain ends on the tab.
    """
    nav_src = NAV.read_text(encoding="utf-8")
    tree_src = TREE.read_text(encoding="utf-8")
    app_src = APP.read_text(encoding="utf-8")
    ids = _surface_ids(nav_src)
    placements = _placements(tree_src)
    instruments = _instruments(tree_src)
    by_surface = {p["surface"]: p for p in placements}
    inst_of = {s: inst for inst in instruments for s in inst["surfaces"]}

    hops: dict[str, list[str]] = {}
    for screen, surface in _screen_routes(app_src).items():
        chain = _hop(surface, ids, placements, by_surface, inst_of, has_agent)
        if chain is not None:
            hops[screen] = chain
    return hops


def opening(has_agent: bool = True) -> dict[str, str]:
    """Where the signed-in app opens: `{screen, circle, tab}`, read from CIRISApp.kt.

    `homeScreen(hasAgent)` names the screen and `defaultCircle` the circle the shell stands in before the person
    has chosen one; the tab is the one the screen's card is placed in. A node client opens on Contacts in
    Communities and affiliations, a client with an assistant on Interact in Just me. A journey's navigation is
    counted from here (the host's `shell` part in host_adapters.py, which ciris_harness.journey asks), so a parser that finds neither construct is an error, never a default.
    """
    app_src = APP.read_text(encoding="utf-8")
    tree_src = TREE.read_text(encoding="utf-8")
    home = re.search(r"fun homeScreen\(hasAgent: Boolean\): Screen =\s*if \(hasAgent\) Screen\.(\w+) else Screen\.(\w+)",
                     app_src)
    if not home:
        raise ValueError("fun homeScreen(hasAgent) not parsed from CIRISApp.kt — the parser is wrong, not the app")
    circle = re.search(r"val defaultCircle = if \(hasAgentNow\) [\w.]*CohortScope\.(\w+)\s*else [\w.]*CohortScope\.(\w+)",
                       app_src)
    if not circle:
        raise ValueError("val defaultCircle not parsed from CIRISApp.kt — the parser is wrong, not the app")
    screen = home.group(1 if has_agent else 2)
    scope = circle.group(1 if has_agent else 2)
    if scope not in SCOPE_NAMES:
        raise ValueError(f"defaultCircle names CohortScope.{scope}, which is none of {sorted(SCOPE_NAMES)}")
    surface = _screen_routes(app_src).get(screen)
    placed = next((p for p in _placements(tree_src) if p["surface"] == surface), None)
    return {"screen": screen, "circle": SCOPE_NAMES[scope], "tab": placed["tab"] if placed else ""}


#: What `openTab` in CIRISApp.kt does with a tab of one card, on every layout: it opens the card.
ONE_CARD_OPENS = "cards.size == 1 -> surfaceToScreen(cards[0])"


def hops_from(place: dict, screen: str, has_agent: bool = True, compact: bool = False) -> list[str] | None:
    """The tags a person presses to reach `screen` from `place` (`{screen, circle, tab}`), or None with no way.

    [build] gives the chain from anywhere: circle, tab, row. From a place, the presses the shell already answers
    are not taken: none when the app is on the screen, and no circle press when the shell stands in that circle
    (`onTab` opens the tab in the circle the shell is in). The tab is pressed even when it is the one selected:
    on a card, the tab's press shows the tab's own list, which is where the row is (measured on a 0.6.11 desktop).

    `compact` (a phone's layout) changes one thing: ON A CHAT THE CIRCLES ARE PUT AWAY. On a phone, a screen that
    hosts a composer (`screenHostsComposer` in CIRISApp.kt: Interact and a person's chat) owns the bottom edge, and
    CirclesShell composes no circle bar there ("the circles are back the moment you leave it, by the back arrow",
    #186). So a chain that starts with a circle press from such a screen starts with the back arrow
    (`btn_nav_back`), as run_flows._surface_circles does. This was found by the local iOS leg of 2026-12-14
    (`ux_before_group`, with the agent): from Interact in Just me, `circle_global_communities` was not drawn.

    Otherwise `compact` changes nothing. A tab with one card opens that card on every layout:
    CIRISApp.kt `openTab` has `cards.size == 1 -> surfaceToScreen(cards[0])` and no layout branch
    (`ONE_CARD_OPENS`, held by testing/test_journeys.py). This used to add the card's row on a phone, from
    run_flows.navigate's comment that "the compact layout lists the one card first". The first phone that drove it
    showed otherwise: the local iOS leg of 2026-12-14 (`ux_before_chat`, with the agent) pressed People in Just me,
    the app drew Contacts at once (`contacts_list`, no `nav_epistemic_contacts`), and the planned row press failed.
    """
    if place.get("screen") == screen:
        return []
    chain = build(has_agent=has_agent).get(screen)
    if chain is None:
        return None
    chain = list(chain)
    if chain and chain[0] == circle_tag(str(place.get("circle") or "")):
        chain = chain[1:]
    if compact and chain and chain[0].startswith("circle_") and str(place.get("screen") or "") in composer_screens():
        chain = [BACK_TAG] + chain
    return chain


#: The shell's back arrow (CirclesShell CardHeader), the press that leaves a chat on a phone.
BACK_TAG = "btn_nav_back"


def composer_screens() -> set[str]:
    """The screens that host a composer, on which a phone draws no circle bar: read from CIRISApp.kt
    `screenHostsComposer` (`s == Screen.X || s is Screen.Y`). A parser that finds nothing fails, never a guess."""
    src = APP.read_text(encoding="utf-8")
    m = re.search(r"fun screenHostsComposer\(s: Screen\): Boolean =([^\n]+)", src)
    names = set(re.findall(r"Screen\.(\w+)", m.group(1))) if m else set()
    if not names:
        raise ValueError("fun screenHostsComposer not parsed from CIRISApp.kt — the parser is wrong, not the app")
    return names


def build_surfaces(has_agent: bool = True) -> dict[str, list[str]]:
    """NavSurface -> its chain, for EVERY routed surface.

    [build] is keyed by Screen, and a Screen two surfaces open can have one key.
    This is keyed by surface, so two rows that open one Screen keep two hops.
    (The first case was Account and AgentSettings on `Screen.Settings`; Account
    was deleted in #93.)
    """
    nav_src = NAV.read_text(encoding="utf-8")
    tree_src = TREE.read_text(encoding="utf-8")
    app_src = APP.read_text(encoding="utf-8")
    ids = _surface_ids(nav_src)
    placements = _placements(tree_src)
    instruments = _instruments(tree_src)
    by_surface = {p["surface"]: p for p in placements}
    inst_of = {s: inst for inst in instruments for s in inst["surfaces"]}
    out: dict[str, list[str]] = {}
    for surface, _screen in _routes(app_src):
        chain = _hop(surface, ids, placements, by_surface, inst_of, has_agent)
        if chain is not None:
            out[surface] = chain
    return out


def screen_of(surface: str) -> str | None:
    """The Screen a surface opens, from `surfaceToScreen`."""
    for s, screen in _routes(APP.read_text(encoding="utf-8")):
        if s == surface:
            return screen
    return None


def expected_tail(surface_id: str, has_agent: bool = True) -> str | None:
    """The tag a chain to this surface must END on — its row, or its tab when it is the tab's only card."""
    nav_src = NAV.read_text(encoding="utf-8")
    tree_src = TREE.read_text(encoding="utf-8")
    ids = _surface_ids(nav_src)
    name = next((n for n, i in ids.items() if i == surface_id), None)
    if name is None:
        return None
    placements = _placements(tree_src)
    p = next((p for p in placements if p["surface"] == name), None)
    if p is None:
        return nav_tag(surface_id)
    circle = p["circles"][0]
    return nav_tag(surface_id) if len(_cards(placements, circle, p["tab"], has_agent)) > 1 else tab_tag(p["tab"])


def structure() -> dict:
    """The nav as a SHAPE: one tree. Circles × tabs holding cards, and instruments.

    `build()` answers "what do I click to get there". A person redesigning the
    IA needs the other question — how the surfaces relate — and since wave 1 the
    answer is a single tree: every surface is placed once, in a tab for some
    circles or under an instrument; nothing is cross-framed and nothing is
    reached only through a chevron.
    """
    nav_src = NAV.read_text(encoding="utf-8")
    tree_src = TREE.read_text(encoding="utf-8")
    app_src = APP.read_text(encoding="utf-8")
    ids = _surface_ids(nav_src)
    placements = _placements(tree_src)
    instruments = _instruments(tree_src)
    # Surfaces that open a screen. This was the set of SCREEN names, tested
    # against surface names, so `has_screen` was true only where the two
    # happened to be spelled alike.
    routed = {surface for surface, _screen in _routes(app_src)}
    surfaces: dict[str, dict] = {}
    for p in placements:
        surfaces[p["surface"]] = {
            "id": ids.get(p["surface"]), "tab": p["tab"], "circles": p["circles"],
            "agent_only": p["agent_only"], "instrument": None, "has_screen": p["surface"] in routed,
        }
    for inst in instruments:
        for s in inst["surfaces"]:
            surfaces[s] = {
                "id": ids.get(s), "tab": None, "circles": [], "agent_only": s in inst["agent_only"],
                "instrument": inst["id"], "has_screen": s in routed,
            }
    placed = set(surfaces)
    return {
        "circles": CIRCLES,
        "tabs": ["files", "chats", "people", "safety", "rules", "decisions", "record"],
        "instruments": [i["id"] for i in instruments],
        "surfaces": surfaces,
        "unplaced": sorted(n for n in ids if n not in placed),
        "cross_framed": [],
    }


# ─── arm B: the destinations shell (CSD-149), a prediction from the card ─────────
#
# TODAY'S GRID is derived from CirclesNav.kt above. THE DESTINATIONS SHELL is not built: it exists as CSD-149, an
# card, and this map is derived from that card alone, from its placement map (§2.7, the "Moves to" column) and its
# table of the frame's tags and the rule that reaches a placed card (§2.11). The table's last column says whether the
# frame draws each tag (under the variant, CIRISClient#543) or it is still proposed; a hop through a proposed tag is a
# PREDICTION, and a plan made from it says so. The card is the one source; nothing here restates a placement. A card
# row the parser cannot place is an error, never a guess.
#
# THE DESTINATIONS SHELL IS THE DEFAULT (CIRISClient#547): the app draws it on every platform, in and out of test mode,
# and a variant absent, `control` or `destinations` plans it. The old grid is drawn only when a test-mode run asks for
# it with CIRIS_VARIANT_SHELL=circles (the harness's `ab_variant` form, or the environment), which is how the recorded
# arm-A runs of CIRISClient#385 (`ux_before_*`) still run as recordings. The grid goes in phase 2 of #547.

CARDS = Path(__file__).resolve().parents[2] / "FSD" / "CSD"
SHELL_CARD = CARDS / "CSD-149-shell.md"
VARIANT_ENV = "CIRIS_VARIANT_SHELL"
GRID, DESTINATIONS = "circles", "destinations"
#: The harness's word for a variant not given (UxVariants.CONTROL): the app's default, the destinations shell.
CONTROL = "control"
VARIANTS = (GRID, DESTINATIONS)
#: The five destinations, in the frame's order (CSD-149 §2.2); the model's `destination` local, first value first.
DESTINATION_NAMES = ("chats", "people", "files", "me", "more")


def variant(name: str | None = None, env: dict | None = None) -> str:
    """`destinations` or `circles`: the argument when one is given, else CIRIS_VARIANT_SHELL. Absent or `control` is
    the app's default, `destinations` (CIRISClient#547). Anything else is an error: a misspelt variant read as the
    default would plan one shell and call it the other."""
    said = name if name is not None else (os.environ if env is None else env).get(VARIANT_ENV, "")
    said = (said or "").strip().lower() or DESTINATIONS
    if said == CONTROL:
        said = DESTINATIONS
    if said not in VARIANTS:
        raise ValueError(f"{VARIANT_ENV}={said!r}: the shell variants are {list(VARIANTS)}")
    return said


def _section(text: str, head: str) -> str:
    """The text of `### <head>` up to the next heading of the same or a higher level."""
    m = re.search(r"^### " + re.escape(head) + r".*?$(.*?)(?=^#{2,3} )", text, re.M | re.S)
    if not m:
        raise ValueError(f"{SHELL_CARD.name}: no section `### {head}` — the parser is wrong, not the card")
    return m.group(1)


def _cells(line: str) -> list[str]:
    return [c.strip() for c in line.strip().strip("|").split("|")]


def _card_screen(card: str) -> str:
    """The `screen:` of a card's `csd:surface` block."""
    hits = sorted(CARDS.glob(f"{card}-*.md"))
    if len(hits) != 1:
        raise ValueError(f"{card}: {len(hits)} card files match — the parser is wrong, not the cards")
    m = re.search(r"^```yaml csd:surface\s*\n.*?^screen:\s*(\w+)\s*$", hits[0].read_text(encoding="utf-8"), re.M | re.S)
    if not m:
        raise ValueError(f"{hits[0].name}: no `screen:` in its csd:surface block")
    return m.group(1)


def shell_card(text: str | None = None) -> dict:
    """CSD-149's navigation data: the frame's tags (§2.11), the first page of each list destination (§2.11, rule 2),
    and every placement of §2.7 as (destination, entry). Raises on anything it cannot read."""
    text = SHELL_CARD.read_text(encoding="utf-8") if text is None else text
    rules = _section(text, "2.11")
    # Rule 2 names the cards the three list destinations open on, in the order chats, people, files.
    m = re.search(r"card's list \((CSD-\d+), (CSD-\d+), (CSD-\d+)\)", rules)
    if not m:
        raise ValueError(f"{SHELL_CARD.name} §2.11: rule 2 names no three cards — the parser is wrong, not the card")
    first_card = dict(zip(("chats", "people", "files"), m.groups()))
    dest_tag, entries, group_row, chat_row, proposed = {}, {}, None, None, {}
    chat_rows: dict[str, str] = {}
    for line in rules.splitlines():
        if not line.startswith("| ") or "`" not in line:
            continue
        cells = _cells(line)
        place, tag, named = cells[:3]
        tag = tag.strip("`")
        # The last column: `drawn` (the frame draws it, under the variant), else proposed. No column is proposed.
        proposed[tag] = (cells[3] if len(cells) > 3 else "proposed") != "drawn"
        if ":" not in place:
            dest_tag[place.lower()] = tag
            continue
        where, what = (x.strip() for x in place.split(":", 1))
        if where in ("More", "Me"):
            entries.setdefault(where.lower(), []).append({"name": what, "tag": tag, "named": what.lower()})
        elif where == "People":
            group_row = {"tag": tag, "named": [n.strip().lower() for n in named.split(";")]}
        elif where == "Chats" and what.lower() == "a conversation":
            chat_row = {"tag": tag}
        elif where == "Chats":
            # A row of its own on the Chats list (notes to self, the AI assistant): named by its §2.7 surface.
            m_s = re.match(r"(\w+) \(CSD-\d+\)", named)
            if not m_s:
                raise ValueError(f"{SHELL_CARD.name} §2.11: `Chats: {what}` names no surface — the parser is wrong, not the card")
            chat_rows[m_s.group(1)] = tag
    if tuple(dest_tag) != DESTINATION_NAMES:
        raise ValueError(f"{SHELL_CARD.name} §2.11: the destinations read are {list(dest_tag)}, not {list(DESTINATION_NAMES)}")
    if not entries.get("more") or not entries.get("me") or group_row is None or chat_row is None:
        raise ValueError(f"{SHELL_CARD.name} §2.11: More's rows, Me's entries, the group's row and the conversation's "
                         "row must all be in the table — the parser is wrong, not the card")
    placed = {}
    for line in _section(text, "2.7").splitlines():
        cells = _cells(line) if line.startswith("| ") else []
        if len(cells) != 5 or not re.fullmatch(r"[A-Z]\w+", cells[0]) or cells[0] == "Surface":
            continue                                    # not a row, or a table's header
        surface, cards, moves = cells[0], re.findall(r"CSD-\d+", cells[1]), cells[3]
        dest = re.search(r"\*\*(\w+)\*\*", moves)
        if not dest:
            if not re.match(r"(no row|removed)\b", moves):
                raise ValueError(f"{SHELL_CARD.name} §2.7: {surface} moves to {moves!r}, which names no destination")
            placed[surface] = None
            continue
        name = dest.group(1).lower()
        if name not in DESTINATION_NAMES:
            raise ValueError(f"{SHELL_CARD.name} §2.7: {surface} moves to **{dest.group(1)}**, no destination of the frame")
        rest = moves[dest.end():].split(";")[0].lstrip(", ").strip().lower()
        placed[surface] = {"destination": name, "entry": rest, "cards": cards}
    if len(placed) < 50:
        raise ValueError(f"{SHELL_CARD.name} §2.7: {len(placed)} placements parsed — the parser is wrong, not the card")
    # §2.11's two tables of where a card is drawn: a card on another card's page, and an entry that opens on one
    # card's page and does not list the cards it holds. Each is a surface of §2.7; a name that is none is an error.
    drawn_on = {}
    for card, own, page in _table(rules, "One card drawn on another card's page"):
        if not re.fullmatch(r"CSD-\d+", card) or page not in placed or own not in placed:
            raise ValueError(f"{SHELL_CARD.name} §2.11: {card} drawn on {page!r} (own screen {own!r}): "
                             "not a card and two surfaces of §2.7")
        drawn_on[card] = page
    opens_on = {}
    for place, page, _ in _table(rules, "An entry that opens on one card's page"):
        where, what = (x.strip() for x in place.split(":", 1))
        entry = next((e for e in entries.get(where.lower(), []) if e["name"] == what), None)
        if entry is None or page not in placed:
            raise ValueError(f"{SHELL_CARD.name} §2.11: {place!r} opens on {page!r}: not an entry and a surface of §2.7")
        opens_on[(where.lower(), entry["named"])] = page
    # A conversation a person opens only from a row today, placed by the card as a row in Chats.
    np = re.search(r"\*\*Not placed today, and placed by this card\.\*\*(.*?)\n\n", text, re.S)
    rows_in_chats = re.findall(r"`Screen\.(\w+)`", np.group(1)) if np else []
    return {"destination_tag": dest_tag, "entries": entries, "group_row": group_row, "chat_row": chat_row,
            "chat_rows": chat_rows,
            "first_card": first_card, "first_screen": {d: _card_screen(c) for d, c in first_card.items()},
            "placed": placed, "rows_in_chats": rows_in_chats, "drawn_on": drawn_on, "opens_on": opens_on,
            "proposed": proposed}


def _table(section: str, lead: str) -> list[list[str]]:
    """The rows of the table under the bold `**<lead>.**` line of a section, header and rule left out. A lead that is
    there with no row under it is an error: a parser that finds nothing where the table plainly is must fail."""
    m = re.search(r"^\*\*" + re.escape(lead) + r"\.\*\*\s*\n\s*\n((?:\|.*\n?)+)", section, re.M)
    if not m:
        raise ValueError(f"{SHELL_CARD.name} §2.11: no table under **{lead}.** — the parser is wrong, not the card")
    rows = [_cells(line) for line in m.group(1).strip().splitlines()][2:]
    if not rows or any(len(r) != 3 for r in rows):
        raise ValueError(f"{SHELL_CARD.name} §2.11: the table under **{lead}.** has no rows of three cells")
    return rows


def _entry_of(d: dict, dest: str, text: str) -> dict | None:
    """The Me entry or More row a §2.7 "Moves to" names: the longest entry name the text starts with."""
    best = None
    for e in d["entries"].get(dest, []):
        if text.startswith(e["named"]) and (best is None or len(e["named"]) > len(best["named"])):
            best = e
    return best


def build_destinations(has_agent: bool = True) -> dict[str, dict]:
    """Screen -> {"chain": [tags], "proposed": [bool per tag], "destination": name}, under the destinations shell.

    Rule (CSD-149 §2.11): the destination; on Chats, People and Files nothing more (a conversation is a row of the
    Chats list, a group's page a group's row on People); on Me and More the entry or row that holds the card, then,
    where it holds several cards on this build, the card's own row (today's `nav_epistemic_<id>`). The More row of
    the agent, and an agent-only card, exist only with an agent.
    """
    d = shell_card()
    nav_src = NAV.read_text(encoding="utf-8")
    ids = _surface_ids(nav_src)
    shape = structure()["surfaces"]
    app_src = APP.read_text(encoding="utf-8")
    routes = _routes(app_src)
    screen_of_surface = {}
    for s, sc in routes:
        screen_of_surface.setdefault(s, sc)
    agent_only = {s for s, v in shape.items() if v["agent_only"]}

    def held(dest: str, entry: dict) -> list[str]:
        return [s for s, p in d["placed"].items() if p and p["destination"] == dest
                and _entry_of(d, dest, p["entry"]) is entry and (has_agent or s not in agent_only)]

    out: dict[str, dict] = {}
    for surface, p in d["placed"].items():
        if p is None or surface not in screen_of_surface or surface not in ids:
            continue
        if surface in agent_only and not has_agent:
            continue
        screen, dest = screen_of_surface[surface], p["destination"]
        is_proposed = lambda tag: d["proposed"].get(tag, True)  # noqa: E731
        chain = [(d["destination_tag"][dest], is_proposed(d["destination_tag"][dest]))]
        if dest in ("chats", "people", "files"):
            if d["first_card"][dest] in p["cards"][:1]:
                pass                                            # the destination's first page: its card's list
            elif dest == "chats":
                row = d["chat_rows"].get(surface, d["chat_row"]["tag"])   # its own row (notes, the assistant), else a
                chain.append((row, is_proposed(row)))                     # conversation's row of the Chats list
            elif dest == "people" and p["entry"] in d["group_row"]["named"]:
                chain.append((d["group_row"]["tag"], is_proposed(d["group_row"]["tag"])))  # the group's row on People
            elif dest == "people" and p["entry"] == "contacts":
                pass
            else:
                raise ValueError(f"CSD-149 §2.7: {surface} is placed on {dest}, {p['entry']!r}, which §2.11 does not reach")
        else:
            entry = _entry_of(d, dest, p["entry"])
            if entry is None:
                raise ValueError(f"CSD-149 §2.7: {surface} is placed under {dest}, {p['entry']!r}, which is none of "
                                 f"§2.11's {[e['name'] for e in d['entries'][dest]]}")
            if entry["named"] == "the agent" and not has_agent:
                continue                                        # More's agent row is drawn only with an agent
            chain.append((entry["tag"], is_proposed(entry["tag"])))
            home = d["opens_on"].get((dest, entry["named"]))
            if home is not None:
                if surface != home:
                    chain.append((nav_tag(ids[surface]), False))  # a row on the page the entry opens on: today's tag
            elif len(held(dest, entry)) > 1:
                chain.append((nav_tag(ids[surface]), False))    # the card's row in the entry's list: today's tag
        out.setdefault(screen, {"chain": [t for t, _ in chain], "proposed": [x for _, x in chain],
                                "destination": dest, "surface": surface})
    for screen in d["rows_in_chats"]:
        out.setdefault(screen, {"chain": [d["destination_tag"]["chats"], d["chat_row"]["tag"]],
                                "proposed": [d["proposed"].get(d["destination_tag"]["chats"], True),
                                             d["proposed"].get(d["chat_row"]["tag"], True)],
                                "destination": "chats", "surface": None})
    return out


def hops_for(has_agent: bool = True, shell: str | None = None) -> dict[str, list[str]]:
    """Screen -> the tags a person presses from anywhere, under the shell the app draws: the destinations shell by
    default (CSD-149 §2.11, build_destinations; a hop through a tag nothing draws yet is left out), the old grid under
    `circles` (build). `shell` as nav_map.variant takes it; None reads CIRIS_VARIANT_SHELL. The one place the flows,
    the case plans, the atlas and the host's navigator ask (CIRISClient#547)."""
    if variant(shell) == DESTINATIONS:
        return {sc: list(v["chain"]) for sc, v in build_destinations(has_agent=has_agent).items() if not any(v["proposed"])}
    return build(has_agent=has_agent)


#: A tag that is drawn only once the signed-in shell is: the destinations shell's Chats, or the grid's My things and a
#: circle. What a tool waits for after signing in.
SIGNED_IN_TAGS = frozenset({"destination_chats", MY_THINGS, "circle_local_community"})


def opening_destinations() -> dict[str, str]:
    """Where the app opens under the destinations shell: Chats (CSD-149 §2.2, the model's `destination` starts there),
    on the first page of Chats, the same with an agent and without."""
    d = shell_card()
    return {"screen": d["first_screen"][DESTINATION_NAMES[0]], "destination": DESTINATION_NAMES[0], "circle": "", "tab": ""}


CARD_ID = re.compile(r"CSD-\d{3}")


def card_screen(card: str, shell: str = GRID, has_agent: bool = True) -> str | None:
    """The screen a person goes to for `card`'s acts: the card's own (`screen:` of its csd:surface) on today's shell;
    under the destinations shell, the screen of the page CSD-149 §2.11 draws it on, where it names one. None for a card
    drawn on a page this build has no way to."""
    if shell != DESTINATIONS:
        return _card_screen(card)
    page = shell_card()["drawn_on"].get(card)
    if page is None:
        return _card_screen(card)
    return next((sc for sc, v in build_destinations(has_agent=has_agent).items() if v["surface"] == page), None)


def target_screen(target: str, shell: str = GRID, has_agent: bool = True) -> str | None:
    """A screen, or a card (`CSD-094`) taken to the screen its acts are on (card_screen)."""
    return card_screen(target, shell, has_agent) if CARD_ID.fullmatch(target) else target


def hops_destinations(place: dict, screen: str, has_agent: bool = True) -> tuple[list[str], list[bool]] | None:
    """(tags, proposed per tag) a person presses to reach `screen` from `place` under the destinations shell, or None.
    `screen` may name a card (`CSD-094`): it is reached where §2.11 draws it. The destination is not pressed when the
    app stands on its first page; the same on a phone and a desktop."""
    screen = target_screen(screen, DESTINATIONS, has_agent)
    if screen is None:
        return None
    if place.get("screen") == screen:
        return [], []
    hop = build_destinations(has_agent=has_agent).get(screen)
    if hop is None:
        return None
    chain, proposed = list(hop["chain"]), list(hop["proposed"])
    d = shell_card()
    here = place.get("destination")
    if here and chain[0] == d["destination_tag"].get(here) and place.get("screen") == d["first_screen"].get(here):
        chain, proposed = chain[1:], proposed[1:]
    return chain, proposed


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--screen", help="print the hop for one screen, or for a card (CSD-094): the screen its acts are on")
    ap.add_argument("--node", action="store_true", help="the node build (no agent-only surfaces)")
    ap.add_argument("--variant", choices=VARIANTS, help=f"the shell: CSD-149's ({DESTINATIONS}, the default) or the old "
                    f"grid ({GRID}, test mode only); default: {VARIANT_ENV}, else {DESTINATIONS}")
    args = ap.parse_args(argv)

    if variant(args.variant) == DESTINATIONS:
        b = build_destinations(has_agent=not args.node)
        hops = {s: v["chain"] for s, v in b.items()}
        note = "  (the destinations shell, CSD-149 §2.11: a hop through a proposed tag is a prediction)"
    else:
        hops, note = build(has_agent=not args.node), ""
    if args.screen:
        chain = hops.get(target_screen(args.screen, variant(args.variant), has_agent=not args.node) or "")
        if chain is None:
            print(f"no route to {args.screen!r}", file=sys.stderr)
            return 1
        print(" -> ".join(chain) or "(the screen the app opens on)")
        return 0
    for screen in sorted(hops):
        print(f"  {screen:<28} {' -> '.join(hops[screen])}")
    print(f"\n  {len(hops)} screens reachable from the shell" + (f"\n{note}" if note else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
