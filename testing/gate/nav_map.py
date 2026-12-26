"""Where a flow's first screen lives in the shell, derived from the shell's card and the client.

    python3 -m testing.gate.nav_map                 # print the map
    python3 -m testing.gate.nav_map --screen HealthReputation
    python3 -m testing.gate.nav_map --screen CSD-094   # a card: the screen its acts are on

THE FLOW NEVER ENCODES THE HOP (FSD/CSD_STANDARD.md §5). Before a flow runs, the
runner walks to its first step's `requires: screen:` through the shell; the
flow asserts arrival and nothing else. That is why a re-home is one fix in the
runner instead of one per flow — and it only works if the runner can answer
"where does Screen X live" without anybody maintaining a table by hand.

DERIVED, NOT TRANSCRIBED. The one shell is CSD-149's destinations shell (CIRISClient#547): five destinations, Me's
entries and More's rows, every app's since 0.6.16. Where each card goes is that card's placement map (§2.7, the
"Moves to" column) and the presses that reach it are its §2.11 (the frame's tags and the rule); the rest comes out of
the client's own sources:

    FSD/CSD/CSD-149-shell.md   §2.7 placements, §2.11 tags, rule and tables
    EpistemicNav.kt            object <Name> : NavSurface(id = "<surface-id>", …)
    CIRISApp.kt                NavSurface.<Name> -> Screen.<Screen>; screenHostsComposer

The grid of circles and tabs (`CirclesNav.kt`, CIRISClient#385's arm A) was the shell until 0.6.15 and was deleted in
phase 2 of CIRISClient#547; its recorded runs are in docs/ux-baseline/.

A hand-written map would be a second source for a question the card already
answers, and it would drift the first time a surface moved — silently, because
a wrong hop looks exactly like a screen that failed to compose. Parsed with `re`
per AGENTS.md: a check that requires a build has already lost.
"""
from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

CLIENT = Path(__file__).resolve().parents[2] / "client" / "shared" / "src" / "commonMain" / "kotlin" / "ai" / "ciris" / "mobile" / "shared"
NAV = CLIENT / "ui" / "nav" / "EpistemicNav.kt"
APP = CLIENT / "CIRISApp.kt"


def slug(nav_id: str) -> str:
    """`NavTags.slug` — the one rule, mirrored: `-` becomes `_`."""
    return nav_id.replace("-", "_")


def nav_tag(surface_id: str) -> str:
    """`NavTags.navTag` — a surface's row, wherever it is listed."""
    return "nav_epistemic_" + slug(surface_id)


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


#: The shell's back arrow (the frame's CardHeader), the press that leaves a chat on a phone.
BACK_TAG = "btn_nav_back"


def composer_screens() -> set[str]:
    """The screens that host a composer, on which a phone draws no destination bar: read from CIRISApp.kt
    `screenHostsComposer` (`s == Screen.X || s is Screen.Y`). A parser that finds nothing fails, never a guess."""
    src = APP.read_text(encoding="utf-8")
    m = re.search(r"fun screenHostsComposer\(s: Screen\): Boolean =([^\n]+)", src)
    names = set(re.findall(r"Screen\.(\w+)", m.group(1))) if m else set()
    if not names:
        raise ValueError("fun screenHostsComposer not parsed from CIRISApp.kt — the parser is wrong, not the app")
    return names


def screen_of(surface: str) -> str | None:
    """The Screen a surface opens, from `surfaceToScreen`."""
    for s, screen in _routes(APP.read_text(encoding="utf-8")):
        if s == surface:
            return screen
    return None


# ─── the destinations shell (CSD-149), read from the card ────────────────────────
#
# The map is derived from CSD-149 alone: its placement map (§2.7, the "Moves to" column) and its table of the frame's
# tags and the rule that reaches a placed card (§2.11). The table's last column says whether the frame draws each tag
# or it is still proposed; a hop through a proposed tag is a PREDICTION, and a plan made from it says so. The card is
# the one source; nothing here restates a placement. A card row the parser cannot place is an error, never a guess.

CARDS = Path(__file__).resolve().parents[2] / "FSD" / "CSD"
SHELL_CARD = CARDS / "CSD-149-shell.md"
#: The five destinations, in the frame's order (CSD-149 §2.2); the model's `destination` local, first value first.
DESTINATION_NAMES = ("chats", "people", "files", "me", "more")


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
        # An agent-only card: §2.7 marks it "agent only" in its third column (Interact, ClientInterface,
        # WiseAuthority), and every card under More, the agent is one (§2.11, rule 3: not listed without an agent).
        agent_only = "agent only" in cells[2].lower() or rest.startswith("the agent")
        placed[surface] = {"destination": name, "entry": rest, "cards": cards, "agent_only": agent_only}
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
    own_page = set()
    for place, _, card in _table(rules, "An entry whose page is always opened"):
        where, what = (x.strip() for x in place.split(":", 1))
        entry = next((e for e in entries.get(where.lower(), []) if e["name"].startswith(what)), None)
        if entry is None or not re.fullmatch(r"CSD-\d+", card):
            raise ValueError(f"{SHELL_CARD.name} §2.11: {place!r} always opened for {card!r}: not an entry and a card")
        own_page.add((where.lower(), entry["named"]))
    # A conversation a person opens only from a row today, placed by the card as a row in Chats.
    np = re.search(r"\*\*Not placed today, and placed by this card\.\*\*(.*?)\n\n", text, re.S)
    rows_in_chats = re.findall(r"`Screen\.(\w+)`", np.group(1)) if np else []
    return {"destination_tag": dest_tag, "entries": entries, "group_row": group_row, "chat_row": chat_row,
            "chat_rows": chat_rows,
            "first_card": first_card, "first_screen": {d: _card_screen(c) for d, c in first_card.items()},
            "placed": placed, "rows_in_chats": rows_in_chats, "drawn_on": drawn_on, "opens_on": opens_on, "own_page": own_page,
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


def _surface_hops(has_agent: bool = True) -> dict[str, dict]:
    """NavSurface -> {"chain", "proposed", "destination", "screen"} for every card §2.7 places that opens a screen.

    Rule (CSD-149 §2.11): the destination; on Chats, People and Files nothing more (a conversation is a row of the
    Chats list, a group's page a group's row on People); on Me and More the entry or row that holds the card, then,
    where it holds several cards on this build, the card's own row (`nav_epistemic_<id>`, NavTags.navTag). The More
    row of the agent, and an agent-only card, exist only with an agent.
    """
    d = shell_card()
    ids = _surface_ids(NAV.read_text(encoding="utf-8"))
    screen_of_surface: dict[str, str] = {}
    for s, sc in _routes(APP.read_text(encoding="utf-8")):
        screen_of_surface.setdefault(s, sc)

    def is_proposed(tag: str) -> bool:
        return d["proposed"].get(tag, True)

    def held(dest: str, entry: dict) -> list[str]:
        return [s for s, p in d["placed"].items() if p and p["destination"] == dest
                and _entry_of(d, dest, p["entry"]) is entry and (has_agent or not p["agent_only"])]

    out: dict[str, dict] = {}
    for surface, p in d["placed"].items():
        if p is None or surface not in screen_of_surface or surface not in ids:
            continue
        if p["agent_only"] and not has_agent:
            continue
        dest = p["destination"]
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
            chain.append((entry["tag"], is_proposed(entry["tag"])))
            home = d["opens_on"].get((dest, entry["named"]))
            if home is not None:
                if surface != home:
                    chain.append((nav_tag(ids[surface]), False))  # a row on the page the entry opens on
            elif len(held(dest, entry)) > 1 or (dest, entry["named"]) in d["own_page"]:
                chain.append((nav_tag(ids[surface]), False))    # the card's row in the entry's list
        out[surface] = {"chain": [t for t, _ in chain], "proposed": [x for _, x in chain],
                        "destination": dest, "screen": screen_of_surface[surface]}
    return out


def build_destinations(has_agent: bool = True) -> dict[str, dict]:
    """Screen -> {"chain": [tags], "proposed": [bool per tag], "destination": name, "surface": NavSurface or None}.

    Keyed by screen: where two cards open one screen, the first §2.7 places is its hop. A conversation §2.7 places as
    a row in Chats ("Not placed today, and placed by this card") is the Chats list's conversation row.
    """
    d = shell_card()
    out: dict[str, dict] = {}
    for surface, v in _surface_hops(has_agent).items():
        out.setdefault(v["screen"], {"chain": v["chain"], "proposed": v["proposed"],
                                     "destination": v["destination"], "surface": surface})
    for screen in d["rows_in_chats"]:
        out.setdefault(screen, {"chain": [d["destination_tag"]["chats"], d["chat_row"]["tag"]],
                                "proposed": [d["proposed"].get(d["destination_tag"]["chats"], True),
                                             d["proposed"].get(d["chat_row"]["tag"], True)],
                                "destination": "chats", "surface": None})
    return out


def hops_for(has_agent: bool = True) -> dict[str, list[str]]:
    """Screen -> the tags a person presses from anywhere (build_destinations), a hop through a tag nothing draws yet
    left out. The one place the flows, the case plans, the atlas, the card checks and the host's navigator ask."""
    return {sc: list(v["chain"]) for sc, v in build_destinations(has_agent=has_agent).items() if not any(v["proposed"])}


def expected_tail(surface_id: str, has_agent: bool = True) -> str | None:
    """The tag a chain to this surface must END on: its own row, the entry or row that opens it, or the destination
    whose first page it is. None for a surface §2.7 gives no drawn hop on this build."""
    ids = _surface_ids(NAV.read_text(encoding="utf-8"))
    name = next((n for n, i in ids.items() if i == surface_id), None)
    hop = _surface_hops(has_agent).get(name) if name else None
    if hop is None or any(hop["proposed"]):
        return None
    return hop["chain"][-1]


def structure(has_agent: bool = True) -> dict:
    """The nav as a SHAPE: the five destinations, Me's entries and More's rows, and where every surface is placed
    (CSD-149 §2.7). `hops_for` answers "what do I press to get there"; this answers how the surfaces relate."""
    d = shell_card()
    ids = _surface_ids(NAV.read_text(encoding="utf-8"))
    routed = {surface for surface, _screen in _routes(APP.read_text(encoding="utf-8"))}
    surfaces: dict[str, dict] = {}
    for s, p in d["placed"].items():
        if p is None:
            continue
        entry = _entry_of(d, p["destination"], p["entry"]) if p["destination"] in ("me", "more") else None
        surfaces[s] = {"id": ids.get(s), "destination": p["destination"], "entry": entry["name"] if entry else None,
                       "agent_only": p["agent_only"], "has_screen": s in routed}
    return {
        "destinations": list(DESTINATION_NAMES),
        "entries": {k: [e["name"] for e in v] for k, v in d["entries"].items()},
        "surfaces": surfaces,
        "no_row": sorted(s for s, p in d["placed"].items() if p is None),
        "unplaced": sorted(n for n in ids if n not in d["placed"]),
    }


#: A tag that is drawn only once the signed-in shell is: the destinations shell's Chats. What a tool waits for after
#: signing in.
SIGNED_IN_TAGS = frozenset({"destination_chats"})


def opening(has_agent: bool = True) -> dict[str, str]:
    """Where the signed-in app opens: Chats (CSD-149 §2.2, the model's `destination` starts there), on the first page
    of Chats, the same with an AI assistant and without. `circle` and `tab` are empty, as the app's /state says them.
    A journey's navigation is counted from here (the host's `shell` part in host_adapters.py)."""
    d = shell_card()
    return {"screen": d["first_screen"][DESTINATION_NAMES[0]], "destination": DESTINATION_NAMES[0], "circle": "", "tab": ""}


CARD_ID = re.compile(r"CSD-\d{3}")


def card_screen(card: str, has_agent: bool = True) -> str | None:
    """The screen a person goes to for `card`'s acts: the page CSD-149 §2.11 draws it on, where it names one, else the
    card's own (`screen:` of its csd:surface). None for a card drawn on a page this build has no way to."""
    page = shell_card()["drawn_on"].get(card)
    if page is None:
        return _card_screen(card)
    return next((sc for sc, v in build_destinations(has_agent=has_agent).items() if v["surface"] == page), None)


def target_screen(target: str, has_agent: bool = True) -> str | None:
    """A screen, or a card (`CSD-094`) taken to the screen its acts are on (card_screen)."""
    return card_screen(target, has_agent) if CARD_ID.fullmatch(target) else target


def hops_destinations(place: dict, screen: str, has_agent: bool = True,
                      compact: bool = False) -> tuple[list[str], list[bool]] | None:
    """(tags, proposed per tag) a person presses to reach `screen` from `place` (`{screen, destination}`), or None.
    `screen` may name a card (`CSD-094`): it is reached where §2.11 draws it. The destination is not pressed when the
    app stands on its first page.

    `compact` (a phone's layout) changes one thing: ON A CHAT THE BAR IS PUT AWAY. On a phone, a screen that hosts a
    composer (`screenHostsComposer` in CIRISApp.kt: Interact and a person's chat) owns the bottom edge, and the frame
    draws no destination bar there (DestinationsShell: `if (!hostsComposer) BottomBar`, CIRISClient#186). So a chain
    that starts with a destination press from such a screen starts with the back arrow (`btn_nav_back`), as
    run_flows._surface_bar does."""
    screen = target_screen(screen, has_agent)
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
    if compact and chain and chain[0].startswith("destination_") and str(place.get("screen") or "") in composer_screens():
        chain, proposed = [BACK_TAG] + chain, [False] + proposed
    return chain, proposed


def hops_from(place: dict, screen: str, has_agent: bool = True, compact: bool = False) -> list[str] | None:
    """The tags alone of hops_destinations: what the host's `shell` part answers the engine."""
    got = hops_destinations(place, screen, has_agent=has_agent, compact=compact)
    return None if got is None else got[0]


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--screen", help="print the hop for one screen, or for a card (CSD-094): the screen its acts are on")
    ap.add_argument("--node", action="store_true", help="the node build (no agent-only surfaces)")
    args = ap.parse_args(argv)

    hops = {s: v["chain"] for s, v in build_destinations(has_agent=not args.node).items()}
    if args.screen:
        chain = hops.get(target_screen(args.screen, has_agent=not args.node) or "")
        if chain is None:
            print(f"no route to {args.screen!r}", file=sys.stderr)
            return 1
        print(" -> ".join(chain) or "(the screen the app opens on)")
        return 0
    for screen in sorted(hops):
        print(f"  {screen:<28} {' -> '.join(hops[screen])}")
    print(f"\n  {len(hops)} screens reachable from the shell"
          "\n  (the destinations shell, CSD-149 §2.11: a hop through a proposed tag is a prediction)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
