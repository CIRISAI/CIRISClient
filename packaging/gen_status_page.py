#!/usr/bin/env python3
"""The feature status page: one row per card, three separate facts, and nothing a record does not back.

    python3 packaging/gen_status_page.py                    # write docs/status/status.json and docs/index.html
    python3 packaging/gen_status_page.py --check            # gate: both are what the sources produce today
    python3 packaging/gen_status_page.py --self-test        # every planted defect goes red
    python3 packaging/gen_status_page.py --ingest-run <id>  # add a harness run's per-platform results to runs.json

WHY. The site (https://cirisai.github.io/CIRISClient/, served from docs/ on main) is where someone outside the repo
asks "what works?". A hand-kept answer was there before this, dated 2 December, and it went stale the way every
hand-kept count in this repo has (CIRISClient#391). So the page is GENERATED from the sources the gates already read,
and `--check` fails when the committed page is not what they produce today.

THREE FACTS, NEVER ONE TICK. For each card the page shows, side by side and never merged:
  1. Model-checked: the card carries the three CSD/5 blocks and check_csd5.py walks every state they allow
     (the roster's reading: `gen_csd_roster.read_cards` and `read_models`, the join files in formal/csd5/).
  2. Cases with a test: the cases the card declares (packaging/csd5/cases.json) and how many a test claims with a
     `csd-case:` marker, counted the way check_csd_cases.py counts them, and checked against the uncovered baseline:
     the two readings must agree, card by card, or the build fails.
  3. Passed in a run against a real server, per platform: the latest harness result that exercised one of the card's
     flows (or     drove the card in the card runner's first run), from docs/status/runs.json, with the run it came from. No record
     is "not run". A flow under testing/flows/drafts does not run, so it never has a result here.

WHERE A CARD SITS is CSD-149's placement map (§2.7), read by `testing.gate.nav_map.shell_card`, the same reader the
harness plans with. A card §2.7 does not place is placed by the rule CSD-149 states for it ("Not in the map": a card
that opens from a placed card follows it, and one that comes before the shell is setup), from the card's own
`csd:surface` `entry:`; a card whose `**Placed**:` line says the shell draws it is "across every place"; anything
left has no place a person can reach yet, and says so.

HOW RESULTS GET IN. docs/status/runs.json is the only source of the per-platform columns, and `--ingest-run` is its
only writer: it downloads a finished harness run's per-leg records (`harness-records-platform-*`: platform-<p>.json,
first_run-<p>.json) with `gh`, keeps per leg the run's verdict for each flow and the cards the first run drove, and a
sha256 of the record it read. A run's result for a flow replaces an older one; a run that is no longer the latest
for anything is dropped. Nothing else writes that file, and the build refuses one whose runs name a flow, a card or
a platform that does not exist, or a verdict outside pass / fail / error / unimplemented.

THE STAMP. The page says which commit and date it was generated at, and the client version then. That block cannot
be part of what `--check` compares (a file cannot name the commit that contains it), so `--check` compares everything
else, byte for byte, and the writer rewrites the files only when something else changed.

Stdlib only, like every check in packaging/ (AGENTS.md). It reuses the roster's, the case join's and the gap
checker's parsing by importing them, and the shell's placement by importing nav_map.
"""
from __future__ import annotations

import argparse
import contextlib
import hashlib
import io
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "packaging"))
sys.path.insert(0, str(ROOT))
import check_csd_cases as case_join  # noqa: E402  (stdlib-only sibling)
import check_csd_code_gaps as code_gaps  # noqa: E402
import gen_csd_roster as roster  # noqa: E402
from testing.gate import nav_map  # noqa: E402  (stdlib only: re, argparse, pathlib)

REPO = "CIRISAI/CIRISClient"
BLOB = f"https://github.com/{REPO}/blob/main/"
RUN_URL = re.compile(rf"^https://github\.com/{re.escape(REPO)}/actions/runs/(\d+)$")
STATUS_JSON = Path("docs/status/status.json")
RUNS_JSON = Path("docs/status/runs.json")
PAGE = Path("docs/index.html")
FLOWS = Path("testing/flows")
LOCALES = Path("client/shared/src/desktopMain/resources/localization")   # check_localization_sync.py's CANONICAL

PLATFORMS = (("linux", "Linux"), ("windows", "Windows"), ("macos", "macOS"), ("android", "Android"), ("ios", "iOS"))
PLATFORM_IDS = tuple(p for p, _ in PLATFORMS)
#: The verdicts a harness record can give a row (ciris_harness.suite.GENERIC): `unimplemented` is a skip, not a pass.
VERDICTS = ("pass", "fail", "error", "unimplemented")
WORST = {"fail": 3, "error": 2, "unimplemented": 1, "pass": 0}

#: Where a leg ran, as its record shows it (`leg_host`). The five-platform legs are CI machines: desktop runners, an
#: Android emulator, an iOS simulator. "physical device" is only ever a record's own word for it (a `device_kind` of
#: `physical`, which no harness record carries today); it is never inferred.
LEG_HOSTS = ("CI runner", "Android emulator", "iOS simulator", "physical device", "not stated")
#: A sentence on the page that says a pass happened on a real or physical device or phone. It is refused unless a
#: recorded leg says a physical device ran it: these runs are not that, and the page must not read as if they were.
DEVICE_WORDS = re.compile(r"\b(?:real|physical)\s+(?:devices?|phones?|hardware)\b", re.I)
RAN_WORDS = re.compile(r"\b(?:pass(?:ed|es)?|ran|run|runs|tested|verified|works?)\b", re.I)
NEGATION = re.compile(r"\b(?:not|no|nothing|never|none|neither)\b", re.I)

#: In plain words, after CSD.md §1's table of stages.
STAGE_WORDS = {
    "envisioned": "the purpose is written; there is no screen yet",
    "sketched": "the screen is specified: what it shows, its states, and a flow to test it",
    "building": "the screen is being built against named contracts with the device's server",
    "testable": "its flow runs on the five platforms",
    "verified": "its acceptance is signed and its flow is green on its platforms",
    "shipped": "a published release carries it",
}

#: CSD-149 §2.7, "Not in the map": a card with no row "comes before the shell (startup, sign-in, first run)". These
#: are the screens of those three cards; each must be some card's `screen:`, or the build fails.
BEFORE_THE_SHELL = ("Startup", "Login", "Setup")

GROUPS = (
    ("chats", "Chats", "The conversations: with people, in groups, notes to yourself, and the AI assistant."),
    ("people", "People", "Contacts, and each group's own page."),
    ("files", "Files", "What you keep and share."),
    ("me", "Me", "Your ID, your devices, privacy, consent and preferences."),
    ("more", "More", "This device, its rules, decisions, the record, the AI assistant's settings, and help."),
    ("frame", "Across every place", "Drawn by the shell itself, on every screen: the five places, the stop, and the "
                                    "notice of what holds now."),
    ("setup", "Setup and first run", "Before the five places: starting up, signing in, and setting up a new device."),
    ("unplaced", "Not reachable yet", "No place in the shell yet: most of these have no screen of their own."),
)
GROUP_IDS = tuple(g for g, _, _ in GROUPS)

#: CSD-149 §2.7 names More's rows in the system's words; the page says what a person reads (check_person_words.py).
PERSON_WORDS = {"the agent": "the AI assistant", "id": "ID"}
#: The cards name who ruled ("Eric, 2026-12-13"). A public page names the role, not the person.
NAMES = (("Eric", "the project owner"),)
#: Text a public page must never carry: an email address, or a long hex string (a key id) outside the commit fields.
EMAIL = re.compile(r"[\w.+-]+@[\w-]+\.[\w.]+")
LONG_HEX = re.compile(r"\b[0-9a-f]{32,}\b")

SURFACE_RE = re.compile(r"^```yaml csd:surface[ \t]*\n(.*?)^```", re.S | re.M)
PLACED_RE = re.compile(r"^\*\*Placed\*\*:\s*(.*)$", re.M)
FLOW_ID = re.compile(r"^flow:\s*([\w-]+)\s*$", re.M)
FLOW_CSD = re.compile(r"^csd:\s*(CSD-\d{3})\s*$", re.M)


class StatusError(Exception):
    pass


# ─── reading ─────────────────────────────────────────────────────────────────


def _field(body: str, key: str) -> str | None:
    m = re.search(rf"^{key}:\s*(.*?)\s*$", body, re.M)
    if not m:
        return None
    v = re.sub(r"\s+#.*$", "", m.group(1)).strip()
    return v.strip('"').strip() or None


def read_surfaces(root: Path, cards: dict[int, dict]) -> dict[str, dict]:
    """CSD-NNN -> {screen, entry, flow_only, placed}: the card's own `csd:surface` and `**Placed**:` line."""
    out = {}
    for n, c in cards.items():
        text = (root / roster.CSD_DIR / c["file"]).read_text(encoding="utf-8")
        m = SURFACE_RE.search(text)
        body = m.group(1) if m else ""
        screen = _field(body, "screen")
        if screen is not None and not re.fullmatch(r"[A-Z]\w*", screen):
            screen = None                          # "screen: it is drawn in place of …" is prose, not a screen
        p = PLACED_RE.search(text)
        out[f"CSD-{n:03d}"] = {"screen": screen, "entry": _field(body, "entry") or "",
                               "flow_only": _field(body, "flow_only") == "true", "placed": p.group(1) if p else ""}
    return out


def place_cards(cards: dict[int, dict], surfaces: dict[str, dict]) -> dict[str, dict]:
    """CSD-NNN -> {group, where}. CSD-149 §2.7 first (nav_map's reading); then its "Not in the map" rule."""
    shell = nav_map.shell_card()
    out: dict[str, dict] = {}
    names: list[tuple[str, str, str]] = []           # (a name an entry may cite, its group, how to say it)
    for surface, p in shell["placed"].items():
        if p is None:
            continue
        entry = PERSON_WORDS.get(p["entry"], p["entry"])
        where = GROUPS[GROUP_IDS.index(p["destination"])][1] + (f" › {entry}" if entry else "")
        for card in p["cards"]:
            out.setdefault(card, {"group": p["destination"], "where": where})
        names.append((surface, p["destination"], where))
    by_screen: dict[str, list[str]] = {}
    for card, s in surfaces.items():
        if s["screen"]:
            by_screen.setdefault(s["screen"], []).append(card)
    for screen in shell["rows_in_chats"]:
        for card in by_screen.get(screen, []):
            out.setdefault(card, {"group": "chats", "where": "Chats › a row of the list"})
    for screen in BEFORE_THE_SHELL:
        if screen not in by_screen:
            raise StatusError(f"no card has `screen: {screen}` — BEFORE_THE_SHELL names a screen no card draws")
        for card in by_screen[screen]:
            out.setdefault(card, {"group": "setup", "where": "before the shell"})
    for card, s in surfaces.items():
        if card not in out and not s["screen"] and re.search(r"\b(shell|frame)\b", s["placed"]):
            out[card] = {"group": "frame", "where": "drawn by the shell on every screen"}
    # A flow-only card follows the placed card its `entry:` names first: a card id if it names one (the shell's own
    # card is cited for its map, not as a place one opens from), else a §2.7 surface or a placed card's screen.
    shell_id = nav_map.SHELL_CARD.name[:7]
    changed = True
    while changed:
        changed = False
        ids, words = [], list(names)
        for card, p in out.items():
            if card != shell_id and p["group"] in GROUP_IDS[:5]:
                ids.append((card, p["group"], p["where"]))
            scr = surfaces.get(card, {}).get("screen")
            if scr:
                words.append((scr, p["group"], p["where"]))
        for card, s in surfaces.items():
            if card in out or not s["screen"] or not s["entry"]:
                continue
            for cites in (ids, words):
                best = None
                for name, group, where in cites:
                    m = re.search(rf"(?<![\w-]){re.escape(name)}(?:Screen)?(?![\w-])", s["entry"])
                    if m and (best is None or m.start() < best[0]):
                        best = (m.start(), group, name, where)
                if best:
                    how = best[2] if best[2] == best[3] else f"{best[2]}, {best[3]}"
                    out[card] = {"group": best[1], "where": f"opens from {how}"}
                    changed = True
                    break
    for card in surfaces:
        out.setdefault(card, {"group": "unplaced", "where": "no screen of its own yet" if not surfaces[card]["screen"]
                              else "its entry names no placed screen"})
    return out


def read_flows(root: Path, card_ids: set[str]) -> dict[str, dict]:
    """flow id -> {card, path, runs}: every flow file, with where it runs. A file that names no flow or card fails."""
    kinds = ((root / FLOWS, "every leg"), (root / FLOWS / "agent", "with-AI legs"), (root / FLOWS / "drafts", "draft"))
    out: dict[str, dict] = {}
    problems = []
    for d, runs in kinds:
        for f in sorted(d.glob("*.yaml")) + sorted(d.glob("*.yml")):
            text = f.read_text(encoding="utf-8")
            fid, csd = FLOW_ID.search(text), FLOW_CSD.search(text)
            rel = f.relative_to(root).as_posix()
            if not fid or not csd:
                problems.append(f"{rel}: no top-level `flow:` and `csd:` parsed — the reader is wrong, not the flow")
                continue
            if csd.group(1) not in card_ids:
                if runs == "draft":
                    continue                   # a draft for a card folded away: it does not run, and has no row
                problems.append(f"{rel}: csd {csd.group(1)} is no card in {roster.CSD_DIR}")
            if fid.group(1) in out:
                problems.append(f"{rel}: flow {fid.group(1)!r} is also {out[fid.group(1)]['path']}")
            out[fid.group(1)] = {"card": csd.group(1), "path": rel, "runs": runs}
    if not any(v["runs"] == "every leg" for v in out.values()):
        problems.append(f"{FLOWS}: no flow parsed — a status page of nothing is a broken reader, not an empty set")
    if problems:
        raise StatusError("\n".join(problems))
    return out


def read_case_counts(root: Path, cards: dict[int, dict]) -> None:
    """The roster says covered = not in the uncovered baseline; check_csd_cases says covered = a marker names it.
    Both are read; a card where they disagree fails the build (and check_csd_cases fails on the same tree)."""
    try:
        r = case_join.evaluate(root)
    except case_join.JoinError as e:
        raise StatusError(f"csd-cases: {e}")
    marked: dict[str, int] = {}
    for cid, c in r["cases"].items():
        if cid in r["found"]:
            marked[c["card"]] = marked.get(c["card"], 0) + 1
    problems = []
    for n, c in cards.items():
        key = f"CSD-{n:03d}"
        if c["cases"] is None:
            if marked.get(key):
                problems.append(f"{key}: not modelled, and {marked[key]} marker(s) claim its cases")
            continue
        if marked.get(key, 0) != c["covered"]:
            problems.append(f"{key}: {marked.get(key, 0)} case(s) have a `csd-case:` marker and the uncovered "
                            f"baseline says {c['covered']} are covered — the two readings disagree. Run "
                            f"`python3 packaging/check_csd_cases.py` and re-record its baseline")
    if problems:
        raise StatusError("\n".join(problems))


def read_languages(root: Path) -> dict:
    d = root / LOCALES
    try:
        man = json.loads((d / "manifest.json").read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise StatusError(f"{LOCALES}/manifest.json: {e}")
    langs = man.get("languages") or {}
    files = {f.stem for f in d.glob("*.json") if f.name != "manifest.json"}
    if not langs or not files:
        raise StatusError(f"{LOCALES}: no languages parsed — the reader is wrong, not the bundle")
    if set(langs) != files:
        raise StatusError(f"{LOCALES}: the manifest lists {sorted(set(langs) - files)} with no bundle and the bundles "
                          f"{sorted(files - set(langs))} are not in the manifest")
    base = man.get("base_language", "en")
    out = []
    for code in sorted(langs, key=lambda c: (c != base, langs[c].get("name", c))):
        v = langs[code]
        if code != base and (v.get("status"), v.get("review_status")) != ("draft", "machine_reviewed"):
            raise StatusError(f"{LOCALES}/manifest.json: {code} is {v.get('status')!r} / {v.get('review_status')!r}; "
                              "the page's sentence says every translation is a machine-reviewed draft. Change the "
                              "sentence in this generator in the same commit, if that is now untrue")
        out.append({"code": code, "name": v.get("name", code), "native": v.get("native_name", ""),
                    "base": code == base})
    return {"count": len(out), "list": out}


# ─── runs.json ───────────────────────────────────────────────────────────────


def load_runs(root: Path, flows: dict[str, dict], card_ids: set[str]) -> list[dict]:
    """The ingested runs, validated. A run that cannot be traced to a record is refused, never shown."""
    p = root / RUNS_JSON
    if not p.exists():
        return []
    try:
        doc = json.loads(p.read_text(encoding="utf-8"))
    except ValueError as e:
        raise StatusError(f"{RUNS_JSON}: {e}")
    runs = doc.get("runs")
    if not isinstance(runs, list):
        raise StatusError(f"{RUNS_JSON}: no `runs` list")
    problems = []
    for r in runs:
        rid = r.get("run")
        where = f"{RUNS_JSON}: run {rid}"
        m = RUN_URL.match(str(r.get("url", "")))
        if not isinstance(rid, int) or not m or int(m.group(1)) != rid:
            problems.append(f"{where}: `run` and `url` must name one run of {REPO}")
        if not re.fullmatch(r"[0-9a-f]{40}", str(r.get("commit", ""))):
            problems.append(f"{where}: `commit` is not a full sha")
        if not re.fullmatch(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z", str(r.get("date", ""))):
            problems.append(f"{where}: `date` is not a UTC time")
        legs = r.get("legs")
        if not isinstance(legs, dict) or not legs:
            problems.append(f"{where}: no legs")
            continue
        for plat, leg in legs.items():
            lw = f"{where} {plat}"
            if plat not in PLATFORM_IDS:
                problems.append(f"{lw}: {plat!r} is not one of {PLATFORM_IDS}")
            if not re.fullmatch(r"[0-9a-f]{64}", str(leg.get("record_sha256", ""))):
                problems.append(f"{lw}: no sha256 of the record it was read from")
            if leg.get("verdict") not in VERDICTS:
                problems.append(f"{lw}: verdict {leg.get('verdict')!r} is not one of {VERDICTS}")
            if leg.get("host") not in LEG_HOSTS:
                problems.append(f"{lw}: host {leg.get('host')!r} is not one of {LEG_HOSTS} (where the leg ran)")
            fr = leg.get("first_run")
            if fr is not None:
                if fr.get("verdict") not in VERDICTS:
                    problems.append(f"{lw}: first run verdict {fr.get('verdict')!r} is not one of {VERDICTS}")
                for c in fr.get("cards") or []:
                    if c not in card_ids:
                        problems.append(f"{lw}: the first run names {c}, which is no card")
            for name, v in (leg.get("flows") or {}).items():
                if name not in flows:
                    problems.append(f"{lw}: names flow {name!r}, which is no flow in {FLOWS} — re-ingest a newer run "
                                    f"(`--ingest-run <id>`) or delete this run's entry")
                if v not in VERDICTS:
                    problems.append(f"{lw}: flow {name!r} verdict {v!r} is not one of {VERDICTS}")
    if problems:
        raise StatusError("\n".join(problems))
    return sorted(runs, key=lambda r: r["date"], reverse=True)


def proof(runs: list[dict], flows: dict[str, dict]) -> dict:
    """(card, platform) -> the latest result of each check that exercised the card there. Draft flows never count."""
    latest: dict[tuple[str, str, str], dict] = {}     # (card, platform, check) -> {verdict, run, date, client}
    for r in runs:                                  # newest first: the first seen is the latest
        for plat, leg in r["legs"].items():
            seen = {"run": r["run"], "url": r["url"], "date": r["date"], "client": leg.get("client", ""),
                    "host": leg.get("host", "not stated")}
            for name, v in (leg.get("flows") or {}).items():
                f = flows[name]
                if f["runs"] == "draft":
                    continue
                latest.setdefault((f["card"], plat, name), {"check": name, "kind": "flow", "verdict": v, **seen})
            fr = leg.get("first_run")
            for card in (fr or {}).get("cards") or []:
                latest.setdefault((card, plat, "first run"), {"check": "first run", "kind": "first run",
                                                             "verdict": fr["verdict"], **seen})
    out: dict[str, dict] = {}
    for (card, plat, _), res in sorted(latest.items()):
        out.setdefault(card, {}).setdefault(plat, []).append(res)
    return out


# ─── the document ────────────────────────────────────────────────────────────


def _public(text: str) -> str:
    for name, role in NAMES:
        text = re.sub(rf"\b{name}\b", role, text)
    return text


def _guard(doc, path: str = "") -> list[str]:
    """Nothing on a public page that is not already public and plain: no email, no key id, no person's name."""
    bad = []
    if isinstance(doc, dict):
        for k, v in doc.items():
            if k in ("commit", "record_sha256", "url"):
                continue
            bad += _guard(v, f"{path}.{k}")
    elif isinstance(doc, list):
        for i, v in enumerate(doc):
            bad += _guard(v, f"{path}[{i}]")
    elif isinstance(doc, str):
        if EMAIL.search(doc) or LONG_HEX.search(doc) or any(re.search(rf"\b{n}\b", doc) for n, _ in NAMES):
            bad.append(f"{path}: {doc[:120]!r}")
    return bad


def build(root: Path) -> dict:
    """The status document, without its stamp. Raises StatusError (or RosterError) on anything it cannot read."""
    v3 = roster._v3_stages(root)
    if v3 != roster.STAGES:
        raise StatusError(f"stage list drifted from check_csd_v3.py: {v3} != {roster.STAGES}")
    csd = root / roster.CSD_DIR
    cards = roster.read_cards(csd)
    roster.read_models(root, cards)
    read_case_counts(root, cards)
    card_ids = {f"CSD-{n:03d}" for n in cards}
    surfaces = read_surfaces(root, cards)
    places = place_cards(cards, surfaces)
    flows = read_flows(root, card_ids)
    runs = load_runs(root, flows, card_ids)
    seen = proof(runs, flows)
    gaps: dict[str, list[dict]] = {}
    for f in sorted(csd.glob("CSD-*.md")):
        try:
            entries = code_gaps.parse_card(f.read_text(encoding="utf-8"), f.name)
        except code_gaps.GapError as e:
            raise StatusError(f"csd:code_gaps: {e}")
        gaps[f.name[:7]] = [{"id": e["id"], "card": _public(e["card"]), "code": _public(e["code"]),
                             "issue": "#".join(map(str, h)) if (h := code_gaps.home(e)) else None} for e in entries]

    rows = []
    for n in sorted(cards):
        c, key = cards[n], f"CSD-{n:03d}"
        if c["gated"]:
            model = {"kind": "checked", "states": c["states"], "parts": c["parts"]}
        elif c["draft"]:
            model = {"kind": "draft"}
        else:
            model = {"kind": "none"}
        mine = [{"name": k, "path": v["path"], "runs": v["runs"]} for k, v in sorted(flows.items()) if v["card"] == key]
        plat = {}
        for p in PLATFORM_IDS:
            res = seen.get(key, {}).get(p, [])
            runnable = [f["name"] for f in mine if f["runs"] != "draft"]
            missing = [f for f in runnable if not any(r["check"] == f for r in res)]
            if not res:
                plat[p] = None
                continue
            newest = max(res, key=lambda r: r["date"])
            plat[p] = {"verdict": max((r["verdict"] for r in res), key=WORST.__getitem__), "run": newest["run"],
                       "url": newest["url"], "date": newest["date"], "host": newest["host"], "checks": res,
                       "not_run": missing}
        title = c["title"]
        rows.append({"id": key, "title": _public(title), "file": (roster.CSD_DIR / c["file"]).as_posix(),
                     "group": places[key]["group"], "where": places[key]["where"], "stage": c["stage"],
                     "model": model,
                     "cases": None if c["cases"] is None else {"total": c["cases"], "tested": c["covered"]},
                     "gaps": gaps.get(key, []), "flows": mine, "proof": plat})

    tot_cases = sum(r["cases"]["total"] for r in rows if r["cases"])
    totals = {
        "cards": len(rows),
        "stages": {s: sum(1 for r in rows if r["stage"] == s) for s in roster.STAGES},
        "model_checked": sum(1 for r in rows if r["model"]["kind"] == "checked"),
        "model_draft": sum(1 for r in rows if r["model"]["kind"] == "draft"),
        "cases": tot_cases,
        "cases_tested": sum(r["cases"]["tested"] for r in rows if r["cases"]),
        "gaps": sum(len(r["gaps"]) for r in rows),
        "cards_with_gaps": sum(1 for r in rows if r["gaps"]),
        "flows_running": sum(1 for f in flows.values() if f["runs"] == "every leg"),
        "flows_agent": sum(1 for f in flows.values() if f["runs"] == "with-AI legs"),
        "flows_draft": sum(1 for f in flows.values() if f["runs"] == "draft"),
        "passed_somewhere": sum(1 for r in rows if any(v and v["verdict"] == "pass" for v in r["proof"].values())),
        "passed_everywhere": sum(1 for r in rows if all(v and v["verdict"] == "pass" and not v["not_run"]
                                                        for v in r["proof"].values())),
        "per_platform": {p: sum(1 for r in rows if r["proof"][p] and r["proof"][p]["verdict"] == "pass")
                         for p in PLATFORM_IDS},
    }
    doc = {
        "schema": "ciris-client-status/1",
        "_note": "GENERATED by packaging/gen_status_page.py; do not edit. CI runs it with --check.",
        "repo": REPO, "blob": BLOB,
        "platforms": [{"id": p, "name": name} for p, name in PLATFORMS],
        "stages": [{"id": s, "says": STAGE_WORDS.get(s, "")} for s in roster.STAGES],
        "groups": [{"id": g, "name": name, "says": says} for g, name, says in GROUPS],
        "totals": totals,
        "runs": [{"run": r["run"], "url": r["url"], "date": r["date"], "event": r.get("event", ""),
                  "spec": r.get("spec", ""),
                  "legs": {p: {"verdict": leg["verdict"], "client": leg.get("client", ""),
                               "server": leg.get("server", ""), "host": leg.get("host", "not stated")}
                           for p, leg in sorted(r["legs"].items())}}
                 for r in runs],
        "languages": read_languages(root),
        "cards": rows,
    }
    bad = _guard(doc)
    if bad:
        raise StatusError("text a public page must not carry:\n" + "\n".join(bad[:20]))
    return doc


def stamp(root: Path) -> dict:
    def git(*a: str) -> str:
        try:
            r = subprocess.run(["git", *a], cwd=root, capture_output=True, text=True, timeout=20)
            return r.stdout.strip() if r.returncode == 0 else ""
        except (OSError, subprocess.SubprocessError):
            return ""
    try:
        version = (root / "VERSION").read_text(encoding="utf-8").strip()
    except OSError:
        version = ""
    return {"commit": git("rev-parse", "HEAD"), "date": git("log", "-1", "--format=%cs"), "client_version": version}


def render_json(doc: dict) -> str:
    return json.dumps(doc, indent=1, ensure_ascii=False) + "\n"


def render_page(doc: dict) -> str:
    data = json.dumps(doc, indent=1, ensure_ascii=False).replace("</", "<\\/").replace("<!--", "<\\!--")
    return PAGE_HTML.replace("/*DATA*/null", data)


def device_claims(page: str) -> list[str]:
    """Sentences of the page (its HTML and its script's strings) that say a pass happened on a real or physical
    device. A sentence that negates it ("nothing ran on a physical phone") is not a claim, and neither is anything in
    the section that lists what the page does not show (every line there is a disclaimer)."""
    page = re.sub(r'<section id="not-shown">.*?</section>', " ", page, flags=re.S)
    text = re.sub(r"<[^>]+>", " ", page.split('<script id="status-data"')[0] + page.split("</script>", 1)[-1])
    out = []
    for s in re.split(r"[.!?;:`\n]|\$\{", text):
        if DEVICE_WORDS.search(s) and RAN_WORDS.search(s) and not NEGATION.search(s):
            out.append(" ".join(s.split())[:160])
    return out


def outputs(root: Path, built: dict) -> dict[Path, str]:
    doc = build(root)
    doc = {"built": built, **doc}
    page = render_page(doc)
    physical = any(leg.get("host") == "physical device" for r in doc["runs"] for leg in r["legs"].values())
    claims = device_claims(page)
    if claims and not physical:
        raise StatusError("the page says a run happened on a real or physical device, and no recorded leg ran on one "
                          "(the legs are CI runners, an Android emulator and an iOS simulator):\n  "
                          + "\n  ".join(claims))
    return {STATUS_JSON: render_json(doc), PAGE: page}


def committed_stamp(root: Path) -> dict | None:
    try:
        return json.loads((root / STATUS_JSON).read_text(encoding="utf-8")).get("built")
    except (OSError, ValueError):
        return None


def check(root: Path) -> int:
    old = committed_stamp(root)
    if not old:
        print(f"[FAIL] {STATUS_JSON} is missing or has no `built` stamp — run `python3 packaging/gen_status_page.py`")
        return 1
    try:
        want = outputs(root, old)
    except (StatusError, roster.RosterError) as e:
        print(f"[FAIL] status page:\n{e}")
        return 1
    stale = [p for p, text in want.items() if not (root / p).exists() or (root / p).read_text(encoding="utf-8") != text]
    if stale:
        print(f"[FAIL] {', '.join(map(str, stale))} stale — run `python3 packaging/gen_status_page.py`")
        return 1
    doc = json.loads(want[STATUS_JSON])
    t = doc["totals"]
    print(f"[OK] status page current: {t['cards']} cards, {t['model_checked']} model-checked, "
          f"{t['cases_tested']}/{t['cases']} cases with a test, {t['gaps']} gaps, {len(doc['runs'])} run(s) on record")
    return 0


def write(root: Path) -> int:
    old = committed_stamp(root)
    try:
        if old and all((root / p).exists() and (root / p).read_text(encoding="utf-8") == text
                       for p, text in outputs(root, old).items()):
            print("status page already current; nothing written")
            return 0
        out = outputs(root, stamp(root))
    except (StatusError, roster.RosterError) as e:
        print(f"[FAIL] status page:\n{e}")
        return 1
    for p, text in out.items():
        (root / p).parent.mkdir(parents=True, exist_ok=True)
        (root / p).write_text(text, encoding="utf-8")
        print(f"wrote {p}")
    return 0


# ─── ingest ──────────────────────────────────────────────────────────────────


def leg_host(d: dict) -> str:
    """Where a platform record's leg ran, from what the record itself says; "not stated" when it says nothing."""
    if str(d.get("device_kind", "")).lower() == "physical":
        return "physical device"
    blob = json.dumps(d).lower()
    kind = d.get("kind")
    if kind == "desktop":
        return "CI runner"
    if kind == "android" and ("start-emulator" in blob or "emulator:" in blob):
        return "Android emulator"
    if kind == "ios" and ("iphonesimulator" in blob or "simulator:" in blob):
        return "iOS simulator"
    return "not stated"


def read_records(rec_dir: Path, flows: dict[str, dict], card_ids: set[str]) -> tuple[dict[str, dict], str]:
    """(platform -> leg entry, the run spec's name), from a run's platform-<p>.json and first_run-<p>.json."""
    legs: dict[str, dict] = {}
    spec = ""
    files = sorted(rec_dir.rglob("platform-*.json"))
    if not files:
        raise StatusError(f"{rec_dir}: no platform-*.json — not a harness run's records")
    for f in files:
        raw = f.read_bytes()
        d = json.loads(raw)
        plat = d.get("platform")
        if d.get("command") != "platform" or plat not in PLATFORM_IDS:
            raise StatusError(f"{f.name}: not a platform record of one of {PLATFORM_IDS}")
        if d.get("arm"):
            print(f"skip {f.name}: an A/B arm ({d['arm']}), not the candidate")
            continue
        spec = spec or Path(str((d.get("request") or {}).get("spec", "")).replace("\\", "/")).stem
        comps = d.get("components") or {}
        leg = {"record": f.name, "record_sha256": hashlib.sha256(raw).hexdigest(), "verdict": d.get("verdict"),
               "host": leg_host(d),
               "started": d.get("started", ""), "client": (comps.get("client") or {}).get("version", ""),
               "server": (comps.get("server") or {}).get("version", ""), "flows": {}}
        for row in d.get("mode") or []:
            name = str(row.get("name", ""))
            if name.startswith("first run"):
                fr_path = f.with_name(f"first_run-{plat}.json")
                cards = []
                if fr_path.exists():
                    cards = list((json.loads(fr_path.read_text(encoding="utf-8")).get("plan") or {}).get("cards") or [])
                unknown = [c for c in cards if c not in card_ids]
                if unknown:
                    raise StatusError(f"{fr_path.name}: the first run's plan names {unknown}, which are no cards")
                leg["first_run"] = {"verdict": row.get("verdict"), "cards": sorted(cards)}
            for t in row.get("tests") or []:
                if not name.startswith("suite "):
                    continue
                tn = t.get("name")
                if tn not in flows:
                    raise StatusError(f"{f.name}: `{name}` names {tn!r}, which is no flow in {FLOWS}")
                leg["flows"][tn] = t.get("verdict")
        legs[plat] = leg
    return legs, spec


def merge_runs(old: list[dict], new: dict, flows: dict[str, dict]) -> list[dict]:
    """Add a run; then keep only the runs that are still the latest result for some (platform, check)."""
    runs = [r for r in old if r["run"] != new["run"]] + [new]
    runs.sort(key=lambda r: r["date"], reverse=True)
    taken: set[tuple[str, str]] = set()
    keep = []
    for r in runs:
        useful = False
        for plat, leg in r["legs"].items():
            checks = [f"flow:{n}" for n in leg.get("flows") or {} if flows.get(n, {}).get("runs") != "draft"]
            checks += [f"first:{c}" for c in (leg.get("first_run") or {}).get("cards") or []]
            for ch in checks:
                if (plat, ch) not in taken:
                    taken.add((plat, ch))
                    useful = True
        if useful:
            keep.append(r)
    return keep


def ingest(root: Path, run_id: int, rec_dir: Path | None = None, meta: dict | None = None) -> int:
    try:
        cards = roster.read_cards(root / roster.CSD_DIR)
        card_ids = {f"CSD-{n:03d}" for n in cards}
        flows = read_flows(root, card_ids)
        if meta is None:
            r = subprocess.run(["gh", "run", "view", str(run_id), "-R", REPO, "--json",
                                "databaseId,headSha,createdAt,url,event,status,workflowName"],
                               capture_output=True, text=True, timeout=120)
            if r.returncode != 0:
                raise StatusError(f"gh run view {run_id}: {r.stderr.strip()[:300]}")
            meta = json.loads(r.stdout)
        if meta.get("status") != "completed":
            raise StatusError(f"run {run_id} is {meta.get('status')!r}, not completed")
        tmp = None
        if rec_dir is None:
            tmp = Path(tempfile.mkdtemp(prefix="status-ingest-"))
            r = subprocess.run(["gh", "run", "download", str(run_id), "-R", REPO, "-p", "harness-records-platform-*",
                                "-D", str(tmp)], capture_output=True, text=True, timeout=600)
            if r.returncode != 0:
                raise StatusError(f"gh run download {run_id}: {r.stderr.strip()[:300]} (artifacts expire after 14 days)")
            rec_dir = tmp
        try:
            legs, spec = read_records(rec_dir, flows, card_ids)
        finally:
            if tmp is not None:
                shutil.rmtree(tmp, ignore_errors=True)
        if not legs:
            raise StatusError(f"run {run_id}: no leg to record")
        new = {"run": int(meta.get("databaseId", run_id)), "url": meta["url"], "workflow": meta.get("workflowName", ""),
               "event": meta.get("event", ""), "commit": meta["headSha"], "date": meta["createdAt"],
               "spec": spec, "legs": legs}
        p = root / RUNS_JSON
        old = json.loads(p.read_text(encoding="utf-8")).get("runs", []) if p.exists() else []
        runs = merge_runs(old, new, flows)
        doc = {"_note": "Written ONLY by `python3 packaging/gen_status_page.py --ingest-run <id>`, from that harness "
                        "run's per-leg records (harness-records-platform-*). Each leg carries the sha256 of the record "
                        "it was read from. A run that is no longer the latest result for any (platform, check) is "
                        "dropped. Do not edit by hand: a pass here that no record backs is the one thing the status "
                        "page must never show.",
               "runs": runs}
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(doc, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
        load_runs(root, flows, card_ids)
    except (StatusError, roster.RosterError, OSError, ValueError, KeyError) as e:
        print(f"[FAIL] ingest run {run_id}: {e}")
        return 1
    said = ", ".join(f"{p} {leg['verdict']} ({len(leg['flows'])} flows)" for p, leg in sorted(legs.items()))
    print(f"ingested run {run_id}: {said}; {len(runs)} run(s) kept in {RUNS_JSON}. "
          f"Now run `python3 packaging/gen_status_page.py`.")
    return 0


# ─── self-test ───────────────────────────────────────────────────────────────


def self_test() -> int:
    """Plant each defect in a temp copy of the sources; each must go red, and the clean copy green."""
    made: list[Path] = []

    def copy() -> Path:
        d = Path(tempfile.mkdtemp(prefix="status-selftest-"))
        made.append(d)
        for rel in ("packaging/check_csd_v3.py", "VERSION", str(roster.CASES), str(roster.UNCOVERED)):
            (d / rel).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(ROOT / rel, d / rel)
        shutil.copytree(ROOT / roster.CSD_DIR, d / roster.CSD_DIR)
        shutil.copytree(ROOT / roster.JOIN_DIR, d / roster.JOIN_DIR)
        shutil.copytree(ROOT / FLOWS, d / FLOWS)
        # the languages are read from the manifest and the bundles' names: the bundles' contents are not read
        (d / LOCALES).mkdir(parents=True)
        shutil.copy(ROOT / LOCALES / "manifest.json", d / LOCALES / "manifest.json")
        for f in (ROOT / LOCALES).glob("*.json"):
            if f.name != "manifest.json":
                (d / LOCALES / f.name).write_text("{}", encoding="utf-8")
        # the case join scans test files: copy only those that carry a marker (the rest add nothing)
        for g in case_join.GLOBS:
            for f in ROOT.glob(g):
                if f.is_file() and case_join.MENTION in f.read_text(encoding="utf-8", errors="replace"):
                    (d / f.relative_to(ROOT)).parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy(f, d / f.relative_to(ROOT))
        (d / RUNS_JSON).parent.mkdir(parents=True, exist_ok=True)
        (d / RUNS_JSON).write_text(json.dumps(fixture_runs(d)), encoding="utf-8")
        out = outputs(d, {"commit": "0" * 40, "date": "2026-01-01", "client_version": "0.0.0"})
        for p, text in out.items():
            (d / p).write_text(text, encoding="utf-8")
        return d

    def fixture_runs(d: Path) -> dict:
        flows = read_flows(d, {f"CSD-{n:03d}" for n in roster.read_cards(d / roster.CSD_DIR)})
        live = sorted(k for k, v in flows.items() if v["runs"] == "every leg")
        draft = sorted(k for k, v in flows.items() if v["runs"] == "draft")
        return {"runs": [{"run": 1, "url": f"https://github.com/{REPO}/actions/runs/1", "commit": "a" * 40,
                          "date": "2026-01-01T00:00:00Z", "event": "schedule", "spec": "five_platform",
                          "legs": {"linux": {"record_sha256": "b" * 64, "verdict": "pass", "client": "0.0.0",
                                             "host": "CI runner",
                                             "first_run": {"verdict": "pass", "cards": ["CSD-083"]},
                                             "flows": {live[0]: "pass", live[1]: "fail", draft[0]: "pass"}}}}]}

    def runs_edit(d: Path, f) -> None:
        p = d / RUNS_JSON
        doc = json.loads(p.read_text())
        f(doc["runs"][0]["legs"]["linux"], doc["runs"][0])
        p.write_text(json.dumps(doc))

    def card_edit(d: Path, prefix: str, f) -> None:
        path = next((d / roster.CSD_DIR).glob(f"{prefix}-*.md"))
        before = path.read_text()
        after = f(before)
        if after == before:
            raise StatusError(f"self-test: the plant on {path.name} changed nothing")
        path.write_text(after)

    def drop_from_baseline(d: Path) -> None:
        p = d / roster.UNCOVERED
        doc = json.loads(p.read_text())
        card = next(k for k, v in doc.items() if isinstance(v, list) and v)
        doc[card] = doc[card][1:]                 # the baseline now says one more case is covered; no marker says so
        p.write_text(json.dumps(doc))

    def quiet(fn, *a):
        with contextlib.redirect_stdout(io.StringIO()) as buf:
            try:
                rc = fn(*a)
            except Exception as e:  # noqa: BLE001 — a crash is red, and says what it was, never a pass
                print(f"[CRASH] {type(e).__name__}: {e}")
                rc = 2
        return rc, buf.getvalue()

    plants = {
        "a card with a stage it cannot parse": (
            lambda d: card_edit(d, "CSD-005", lambda t: re.sub(r"^stage: \w+", "stage: finished", t, count=1, flags=re.M)),
            "is not one of"),
        "a card with no readable stage": (
            lambda d: card_edit(d, "CSD-005", lambda t: re.sub(r"^stage: \w+", "stage: Done!", t, count=1, flags=re.M)),
            "no `yaml csd:stage` block"),
        "a case count that disagrees (baseline says covered, no marker does)": (drop_from_baseline, "disagree"),
        "a run record naming a flow that does not exist": (
            lambda d: runs_edit(d, lambda leg, _: leg["flows"].update({"csd_999_no_such_flow": "pass"})),
            "which is no flow"),
        "a run record naming a card that does not exist": (
            lambda d: runs_edit(d, lambda leg, _: leg["first_run"].update(cards=["CSD-999"])), "which is no card"),
        "a pass with no record behind it (no sha256)": (
            lambda d: runs_edit(d, lambda leg, _: leg.pop("record_sha256")), "no sha256"),
        "a verdict the harness does not give": (
            lambda d: runs_edit(d, lambda leg, _: leg["flows"].update({next(iter(leg["flows"])): "green"})),
            "is not one of"),
        "a run on a platform that is not one of the five": (
            lambda d: runs_edit(d, lambda leg, run: run["legs"].update({"beos": dict(leg)})), "is not one of"),
        "a leg that does not say where it ran": (
            lambda d: runs_edit(d, lambda leg, _: leg.pop("host")), "where the leg ran"),
        "a run with no url to the run": (lambda d: runs_edit(d, lambda _, run: run.update(url="x")), "must name one run"),
        "a flow file whose flow and card do not parse": (
            lambda d: (d / FLOWS / "broken.yaml").write_text("steps: []\n"), "no top-level `flow:`"),
        "no flows at all": (lambda d: [p.unlink() for p in (d / FLOWS).glob("*.yaml")], "no flow parsed"),
        "a translation the manifest calls native-reviewed": (
            lambda d: (d / LOCALES / "manifest.json").write_text(
                (d / LOCALES / "manifest.json").read_text().replace('"review_status": "machine_reviewed"',
                                                                     '"review_status": "native_reviewed"', 1)),
            "machine-reviewed draft"),
        "a gap that carries an email address": (
            lambda d: card_edit(d, "CSD-005", lambda t: t.replace(
                "```yaml csd:stage", "```yaml csd:code_gaps\n- id: planted\n  card: 'mail someone@example.org'\n"
                "  code: 'k'\n  where: VERSION\n  open_while: '.'\n```\n\n```yaml csd:stage", 1)),
            "must not carry"),
        "a card title that carries a key id": (
            lambda d: card_edit(d, "CSD-005", lambda t: re.sub(r"^# (CSD-005) — ", r"# \1 — " + "ab12" * 10 + " ", t,
                                                               count=1)),
            "must not carry"),
    }
    ok = True
    d = copy()
    rc, said = quiet(check, d)
    print(f"[self-test] the clean copy: {'green' if rc == 0 else 'RED — ' + said.strip()[:300]}")
    ok &= rc == 0
    # the clean copy's page: the draft flow's pass is not shown, the failing flow is a fail, nothing else ran
    doc = json.loads((d / STATUS_JSON).read_text())
    fx = fixture_runs(d)["runs"][0]["legs"]["linux"]["flows"]
    flows = read_flows(d, {r["id"] for r in doc["cards"]})
    by = {r["id"]: r for r in doc["cards"]}
    draft_card = flows[[k for k in fx if flows[k]["runs"] == "draft"][0]]["card"]
    fail_card = flows[[k for k, v in fx.items() if v == "fail"][0]]["card"]
    draft_ok = all(c["check"] not in fx or flows[c["check"]]["runs"] != "draft"
                   for p in by[draft_card]["proof"].values() if p for c in p["checks"])
    fail_ok = by[fail_card]["proof"]["linux"]["verdict"] == "fail"
    others_ok = all(by[k]["proof"][p] is None for k in by for p in PLATFORM_IDS if p != "linux")
    print(f"[self-test] a draft flow's result is never shown: {'held' if draft_ok else 'SHOWN'}; a failing flow is a "
          f"fail: {'held' if fail_ok else 'NOT'}; a platform with no record is not run: {'held' if others_ok else 'NOT'}")
    ok &= draft_ok and fail_ok and others_ok
    # a gap that names who ruled is published with the role, not the name
    d = copy()
    card_edit(d, "CSD-005", lambda t: t.replace("```yaml csd:stage", "```yaml csd:code_gaps\n- id: planted\n  card: "
                                                "'an account may have several, Eric 2026-12-13'\n  code: 'k'\n  where: "
                                                "VERSION\n  open_while: '.'\n```\n\n```yaml csd:stage", 1))
    try:
        said = json.dumps(build(d))
        scrub = "the project owner 2026-12-13" in said and "Eric" not in said
    except (StatusError, roster.RosterError) as e:
        scrub, said = False, str(e)
    print(f"[self-test] a gap that names who ruled says the role: {'held' if scrub else 'NOT: ' + said[:200]}")
    ok &= scrub
    # "passed on a real device" on the page, next to a pass, with no leg that a physical device ran: red, by name;
    # the same words negated ("not physical phones") are not a claim; with a recorded physical leg, it is allowed
    global PAGE_HTML
    clean = PAGE_HTML
    for what, words, legs_physical, want_red in (
            ("the page saying a pass was on a real device", "<p>Passed on a real device.</p>", False, True),
            ("the page saying it ran on physical phones", "<p>Every flow ran on physical phones.</p>", False, True),
            ("the page saying the runs were not on physical phones", "<p>These are not physical phones.</p>", False,
             False),
            ("a real-device claim with a recorded physical leg", "<p>Passed on a real device.</p>", True, False)):
        d = copy()
        if legs_physical:
            runs_edit(d, lambda leg, _: leg.update(host="physical device"))
        PAGE_HTML = clean.replace("</main>", words + "</main>", 1)
        try:
            outputs(d, {"commit": "0" * 40, "date": "2026-01-01", "client_version": "0.0.0"})
            red, said = False, ""
        except StatusError as e:
            red, said = True, str(e)
        finally:
            PAGE_HTML = clean
        good = red == want_red and (not want_red or "real or physical device" in said)
        print(f"[self-test] {what}: {('red, by name' if red else 'green')}{'' if good else '  <-- WRONG'}")
        ok &= good
    # a stale page
    d = copy()
    (d / PAGE).write_text((d / PAGE).read_text().replace("</main>", "<p>edited by hand</p></main>", 1))
    rc, said = quiet(check, d)
    print(f"[self-test] a page edited by hand: {'red, as it must be' if rc else 'GREEN — the check missed it'}")
    ok &= rc != 0
    for what, (plant, needle) in plants.items():
        d = copy()
        plant(d)
        rc, said = quiet(check, d)
        named = needle in said
        print(f"[self-test] {what}: " + ("red, by name" if rc and named else
                                         "red, but not by name: " + said.strip()[:200] if rc else "GREEN — the check missed it"))
        ok &= rc != 0 and named
    # ingest: a record naming a flow that does not exist is refused at the door, and a good one merges
    d = copy()
    rec = Path(tempfile.mkdtemp(prefix="status-records-"))
    flows = read_flows(d, {r["id"] for r in doc["cards"]})
    live = sorted(k for k, v in flows.items() if v["runs"] == "every leg")
    leg = {"command": "platform", "platform": "ios", "kind": "ios", "verdict": "pass", "started": "2026-01-02T00:00:00Z",
           "info": {"artifact": "Build/Products/Debug-iphonesimulator/iosApp.app"},
           "components": {"client": {"version": "0.0.1"}, "server": {"version": "v0.0.1"}},
           "request": {"spec": "testing/gate/harness_runs/five_platform.yaml"},
           "mode": [{"name": "first run new_id", "verdict": "pass"},
                    {"name": "suite flows", "verdict": "pass", "tests": [{"name": live[0], "verdict": "pass"}]}]}
    (rec / "platform-ios.json").write_text(json.dumps(leg))
    (rec / "first_run-ios.json").write_text(json.dumps({"plan": {"cards": ["CSD-083", "CSD-147"]}}))
    meta = {"databaseId": 2, "url": f"https://github.com/{REPO}/actions/runs/2", "headSha": "c" * 40,
            "createdAt": "2026-01-02T00:00:00Z", "event": "schedule", "status": "completed"}
    rc, said = quiet(ingest, d, 2, rec, meta)
    rc2, _ = quiet(write, d)
    doc2 = json.loads((d / STATUS_JSON).read_text())
    ios = {r["id"]: r["proof"]["ios"] for r in doc2["cards"]}
    good = (rc == 0 and rc2 == 0 and ios[flows[live[0]]["card"]]["verdict"] == "pass"
            and ios[flows[live[0]]["card"]]["host"] == "iOS simulator"
            and ios["CSD-147"]["verdict"] == "pass" and len(doc2["runs"]) == 2)
    print(f"[self-test] ingesting a good record: {'merged, and its passes shown' if good else 'WRONG: ' + said[:200]}")
    ok &= good
    leg["mode"][1]["tests"].append({"name": "csd_999_no_such_flow", "verdict": "pass"})
    (rec / "platform-ios.json").write_text(json.dumps(leg))
    rc, said = quiet(ingest, d, 3, rec, {**meta, "databaseId": 3, "url": f"https://github.com/{REPO}/actions/runs/3"})
    print(f"[self-test] ingesting a record that names a flow that does not exist: "
          f"{'refused, by name' if rc and 'no flow in' in said else 'ACCEPTED'}")
    ok &= rc != 0 and "no flow in" in said
    rc, said = quiet(ingest, d, 4, rec, {**meta, "status": "in_progress"})
    print(f"[self-test] ingesting a run that has not finished: {'refused' if rc else 'ACCEPTED'}")
    ok &= rc != 0
    for x in made + [rec]:
        shutil.rmtree(x, ignore_errors=True)
    print("[OK] self-test: every planted defect went red, the clean copy green" if ok else "[FAIL] self-test")
    return 0 if ok else 1


# ─── the page ────────────────────────────────────────────────────────────────
# Static HTML and plain JS reading the JSON embedded below (the same document as docs/status/status.json), so it
# works offline and from a file. No build step, no external request. Text from the data is set with textContent or
# escaped; nothing in it is markup.

PAGE_HTML = r"""<!doctype html>
<html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<title>CIRIS client feature status</title>
<meta name="description" content="What works in the CIRIS app, card by card: whether each screen's model is checked, how many of its cases have a test, and and whether it passed in a recorded run against a real server on each of five platforms.">
<!-- GENERATED by packaging/gen_status_page.py from the cards, the case join, the flows and docs/status/runs.json.
     Do not edit by hand: CI runs the generator with --check. The CSD/5 page that used to be here is csd5.html. -->
<style>
:root{
  --bg:#f7f6f8; --panel:#ffffff; --ink:#17141b; --muted:#5f5968; --line:#e4e0e8;
  --accent:#a8206f; --accent-soft:#f6e6ef; --ok:#1d6b4f; --ok-soft:#e5f2ec;
  --bad:#a3261b; --bad-soft:#fbe7e4; --warn:#7a4a00; --warn-soft:#fbf0dc; --none:#6b6573; --none-soft:#efedf2;
  color-scheme:light;
}
@media (prefers-color-scheme: dark){ :root:not([data-theme="light"]){
  --bg:#131117; --panel:#1a171f; --ink:#ece9f0; --muted:#a8a1b2; --line:#2c2733;
  --accent:#f08cc4; --accent-soft:#33192a; --ok:#7fd1ae; --ok-soft:#14261f;
  --bad:#ff9d90; --bad-soft:#341714; --warn:#f0c074; --warn-soft:#2b2110; --none:#a8a1b2; --none-soft:#221e28;
  color-scheme:dark;
}}
:root[data-theme="dark"]{
  --bg:#131117; --panel:#1a171f; --ink:#ece9f0; --muted:#a8a1b2; --line:#2c2733;
  --accent:#f08cc4; --accent-soft:#33192a; --ok:#7fd1ae; --ok-soft:#14261f;
  --bad:#ff9d90; --bad-soft:#341714; --warn:#f0c074; --warn-soft:#2b2110; --none:#a8a1b2; --none-soft:#221e28;
  color-scheme:dark;
}
*{box-sizing:border-box;min-width:0}
html{-webkit-text-size-adjust:100%;scroll-padding-top:16px}
body{margin:0;background:var(--bg);color:var(--ink);overflow-x:clip;
  font:16px/1.55 system-ui,-apple-system,"Segoe UI",Roboto,"Noto Sans",sans-serif}
code,.mono{font-family:ui-monospace,"SF Mono","Cascadia Mono","Roboto Mono",Menlo,Consolas,monospace}
a{color:var(--accent)}
a:focus-visible,summary:focus-visible{outline:2px solid var(--accent);outline-offset:2px;border-radius:3px}
.wrap{max-width:1240px;margin:0 auto;padding-inline:max(16px,4vw)}
.top{border-bottom:1px solid var(--line);background:var(--panel)}
.top .wrap{display:flex;flex-wrap:wrap;gap:6px 22px;align-items:center;padding-block:12px}
.top .name{font-weight:650;margin-right:auto}
.top nav{display:flex;flex-wrap:wrap;gap:4px 18px;font-size:14px}
.top nav a{color:var(--ink);text-decoration:none}
.top nav a:hover{color:var(--accent);text-decoration:underline}
header.hero{padding-block:40px 28px}
h1{font-size:clamp(30px,5vw,46px);line-height:1.08;letter-spacing:-.02em;margin:0 0 14px;max-width:22ch;font-weight:680}
.lede{font-size:clamp(17px,2vw,19px);max-width:68ch;margin:0 0 10px}
.stamp{color:var(--muted);font-size:14px;margin:0}
.figs{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:14px;margin:26px 0 0}
.fig{background:var(--panel);border:1px solid var(--line);border-radius:8px;padding:14px 16px}
.fig b{display:block;font-size:30px;line-height:1.1;font-variant-numeric:tabular-nums}
.fig span{display:block;font-size:14px;color:var(--muted)}
section{padding-block:30px;border-top:1px solid var(--line)}
h2{font-size:clamp(22px,3vw,28px);line-height:1.2;margin:0 0 6px}
h3{font-size:17px;margin:18px 0 6px}
p{margin:0 0 10px}
.intro{max-width:72ch;color:var(--muted);margin:0 0 16px}
.facts{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:14px;margin:0;padding:0;list-style:none}
.facts li{background:var(--panel);border:1px solid var(--line);border-radius:8px;padding:14px 16px}
.facts b{display:block;margin-bottom:4px}
.jump{display:flex;flex-wrap:wrap;gap:8px 16px;font-size:14.5px;margin:0 0 6px;padding:0;list-style:none}
.scroll{overflow-x:auto}
table{border-collapse:collapse;width:100%;font-size:14.5px;background:var(--panel);border:1px solid var(--line);border-radius:8px}
caption{text-align:left;padding:0 0 8px;color:var(--muted);font-size:14px}
th,td{text-align:left;vertical-align:top;padding:9px 10px;border-bottom:1px solid var(--line)}
thead th{font-size:12.5px;color:var(--muted);font-weight:600;white-space:nowrap}
tbody th{font-weight:400;min-width:13em}
.id{font-weight:650;white-space:nowrap}
.sub{display:block;color:var(--muted);font-size:13.5px}
.pill{display:inline-block;font-size:13px;font-weight:600;padding:1px 8px;border-radius:4px;white-space:nowrap}
.pass{background:var(--ok-soft);color:var(--ok)}
.fail{background:var(--bad-soft);color:var(--bad)}
.error,.unimplemented{background:var(--warn-soft);color:var(--warn)}
.notrun{background:var(--none-soft);color:var(--none);font-weight:500}
td.p a{font-size:12.5px;display:block;margin-top:2px}
td.n{font-variant-numeric:tabular-nums;white-space:nowrap}
details summary{cursor:pointer;color:var(--accent);min-height:24px}
details ul{margin:6px 0 0;padding-left:18px;font-size:13.5px}
details li{margin-bottom:8px}
details li b{font-weight:600}
.langs{display:flex;flex-wrap:wrap;gap:6px 14px;margin:0;padding:0;list-style:none;font-size:14.5px}
.langs span{color:var(--muted)}
.runs td,.runs th{white-space:nowrap}
ul.not{max-width:80ch;padding-left:20px}
ul.not li{margin-bottom:8px}
footer{border-top:1px solid var(--line);padding-block:24px;font-size:14px;color:var(--muted)}
@media (max-width:760px){
  table{font-size:14px}
  .stack thead{display:none}
  .stack tr{display:grid;padding-block:10px;border-bottom:1px solid var(--line)}
  .stack th,.stack td{display:flow-root;border:0;padding:3px 10px;padding-inline-start:8.5em;text-align:start}
  .stack td::before,.stack th::before{content:attr(data-l);float:inline-start;width:8em;margin-inline-start:-8.5em;color:var(--muted);font-size:13px}
  .stack tbody th{padding-inline-start:10px;min-width:0}
  .stack tbody th::before{content:none}
}
@media (prefers-reduced-motion: reduce){*{scroll-behavior:auto}}
</style></head><body>
<div class="top"><div class="wrap">
  <div class="name">CIRIS client</div>
  <nav aria-label="Site">
    <a href="#features">Features</a>
    <a href="#runs">Runs</a>
    <a href="#languages">Languages</a>
    <a href="#not-shown">What this page does not show</a>
    <a href="clips.html">Clips</a>
    <a href="csd5.html">The screen standard (CSD/5)</a>
    <a href="atlas.html">Screen atlas</a>
    <a href="circles.html">Circles</a>
    <a href="https://github.com/CIRISAI/CIRISClient">GitHub</a>
  </nav>
</div></div>
<main>
<header class="hero wrap">
  <h1>What works in the CIRIS app, feature by feature</h1>
  <p class="lede">Every screen of the app has a card that says what it must do. This page shows, for each card, three separate facts: whether its model is checked, how many of its cases a test claims, and whether it passed in a recorded run against a real server on each platform. They are never added into one tick.</p>
  <p class="stamp" id="stamp"></p>
  <div class="figs" id="figs"></div>
</header>
<section><div class="wrap">
  <h2>The three facts</h2>
  <ul class="facts">
    <li><b>Model-checked</b>The card declares what the screen reads, draws and lets you do, and a checker walks every state those declarations allow against the standard's laws. It says the card is sound, not that the code matches it.</li>
    <li><b>Cases with a test</b>The card's model names one case per outcome. A case counts here when a test names it with a marker. It does not say the test ran or passed.</li>
    <li><b>Passed in a run against a real server</b>The latest recorded run of the card's flow, or of the card runner's first run when it drove this card, on each platform, with a link to that run. The app talks to a real CIRIS server, on CI machines: desktop runners for Linux, Windows and macOS, an Android emulator, and an iOS simulator. These are not physical phones. No record means "Not run".</li>
  </ul>
</div></section>
<section id="features"><div class="wrap">
  <h2>Features, by where you find them</h2>
  <p class="intro">Grouped by the five places of the app (Chats, People, Files, Me, More), then what the shell draws everywhere, setup, and what cannot be reached yet. Each card links to its text on GitHub. Expand "gaps" to read where the card and the code are known to differ. Card titles and gap text are quoted from the cards, which use the system's words: a "node" is the server on a device, and an "agent" is an AI assistant.</p>
  <p class="intro" id="stagesay"></p>
  <ul class="jump" id="jump"></ul>
  <div id="groups"></div>
  <noscript><p>This page draws its tables with JavaScript. The same data is in <a href="status/status.json">status/status.json</a>, and the card list is in the <a href="https://github.com/CIRISAI/CIRISClient/blob/main/FSD/CSD/README.md">CSD roster</a>.</p></noscript>
</div></section>
<section id="runs"><div class="wrap">
  <h2>The runs behind the platform columns</h2>
  <p class="intro">Only runs recorded in <a href="status/runs.json">status/runs.json</a> count. Each was read from the run's own records, and each leg keeps a checksum of the record it came from. A run's records expire on GitHub after 14 days; the verdicts kept here do not change when they do.</p>
  <div class="scroll"><table class="runs"><caption>Recorded runs, newest first</caption>
    <thead><tr><th scope="col">Run</th><th scope="col">Date</th><th scope="col">Trigger</th><th scope="col">Client</th><th scope="col">Linux</th><th scope="col">Windows</th><th scope="col">macOS</th><th scope="col">Android</th><th scope="col">iOS</th></tr></thead>
    <tbody id="runrows"></tbody></table></div>
</div></section>
<section id="languages"><div class="wrap">
  <h2 id="langhead">Languages</h2>
  <p class="intro" id="langsay">Every translation is a machine-translated draft, reviewed by a machine judge from a different model family than the one that wrote it. None has been reviewed by a native speaker, and no such review is planned. They do not promise native fluency, coverage of dialects, cultural adaptation of metaphor, or legal review.</p>
  <ul class="langs" id="langs"></ul>
</div></section>
<section id="not-shown"><div class="wrap">
  <h2>What this page does not show</h2>
  <ul class="not">
    <li>Whether a feature is pleasant or easy to use. Nothing here is a usability review.</li>
    <li>Whether the app's code matches its card. A checked model says the card is sound; where card and code are known to differ, the card lists the gap. A difference nobody has written down is not shown.</li>
    <li>Whether a test that claims a case ran or passed. "Cases with a test" counts the claims.</li>
    <li>Every path through a screen. A pass is one scripted flow, on a new test device talking to its own server, in one recorded run. The flow says what it does not drive.</li>
    <li>Runs that were not recorded here, runs by hand, and flows kept as drafts (a draft flow does not run, so its card shows "Not run"). Flows for the AI assistant run only where a leg has one.</li>
    <li>Runs on physical phones. The Android and iOS columns are an emulator and a simulator on CI machines, and the desktop columns are CI runners.</li>
    <li>Translations checked by native speakers: there are none.</li>
  </ul>
</div></section>
</main>
<footer><div class="wrap">
  <p>Generated by <code>packaging/gen_status_page.py</code> from the cards in <code>FSD/CSD</code>, the CSD/5 models in <code>formal/csd5</code>, the cases in <code>packaging/csd5/cases.json</code>, the tests that claim them, the flows in <code>testing/flows</code>, the shell's placement map (CSD-149 §2.7) and <code>docs/status/runs.json</code>. CI fails when this page is not what those sources produce. Data: <a href="status/status.json">status/status.json</a>.</p>
</div></footer>
<script id="status-data" type="application/json">/*DATA*/null</script>
<script>
{
const D = JSON.parse(document.getElementById("status-data").textContent);
const esc = s => String(s ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const num = n => Number(n).toLocaleString("en");
const day = iso => { const d = new Date(iso); return isNaN(d) ? "" : d.toLocaleDateString("en-GB", {day:"numeric", month:"short", year:"numeric", timeZone:"UTC"}); };
const WORD = {pass:"Passed", fail:"Failed", error:"Did not finish", unimplemented:"Skipped (not a pass)"};
const MARK = {pass:"✓", fail:"✗", error:"!", unimplemented:"–"};
const T = D.totals, B = D.built || {};

document.getElementById("stamp").textContent =
  `Generated ${B.date ? day(B.date + "T00:00:00Z") : "(date unknown)"}, on top of commit ${(B.commit || "unknown").slice(0, 7)}` +
  (B.client_version ? `, when the client version was ${B.client_version}` : "") +
  ". CI checks on every change that it is still what the sources produce.";

const stages = D.stages.filter(s => T.stages[s.id]).map(s => `${T.stages[s.id]} ${s.id}`).join(", ");
const figs = [
  [num(T.cards), `cards: ${stages}`],
  [num(T.model_checked), `model-checked` + (T.model_draft ? `, and ${T.model_draft} with a draft model not yet checked` : "")],
  [`${num(T.cases_tested)} of ${num(T.cases)}`, "cases have a test that claims them"],
  [num(T.gaps), `known gaps between card and code, on ${T.cards_with_gaps} cards`],
  [num(T.passed_somewhere), `cards passed in a run against a real server on at least one platform; ${T.passed_everywhere} on all five`],
];
document.getElementById("figs").innerHTML = figs.map(([b, s]) => `<div class="fig"><b>${esc(b)}</b><span>${esc(s)}</span></div>`).join("");

const pill = v => v ? `<span class="pill ${esc(v)}">${MARK[v] || ""} ${esc(WORD[v] || v)}</span>` : `<span class="pill notrun">Not run</span>`;

function modelCell(m) {
  if (m.kind === "checked") return `<span class="pill pass">✓ Yes</span><span class="sub">${num(m.states)} states${m.parts ? `, in ${m.parts} parts` : ""}</span>`;
  if (m.kind === "draft") return `<span class="pill notrun">Draft</span><span class="sub">written, not checked: the screen is not built</span>`;
  return `<span class="pill notrun">No</span>`;
}
function casesCell(c) {
  if (!c) return `<span class="sub">no model, so no cases</span>`;
  const cls = c.tested === c.total ? "pass" : c.tested ? "unimplemented" : "notrun";
  return `<span class="pill ${cls}">${num(c.tested)} of ${num(c.total)}</span>`;
}
function issueLink(ref) {
  if (!ref) return "";
  const [repo, n] = ref.split("#");
  return `<br><b>Followed in:</b> <a href="https://github.com/CIRISAI/${esc(repo)}/issues/${esc(n)}">${esc(ref)}</a>`;
}
function gapsCell(g) {
  if (!g.length) return `<span class="sub">none declared</span>`;
  return `<details><summary>${g.length} gap${g.length > 1 ? "s" : ""}</summary><ul>` +
    g.map(x => `<li><b>The card says:</b> ${esc(x.card)}<br><b>The code does:</b> ${esc(x.code)}${issueLink(x.issue)}</li>`).join("") + `</ul></details>`;
}
function flowLine(r) {
  const run = r.flows.filter(f => f.runs === "every leg").map(f => f.name);
  const ai = r.flows.filter(f => f.runs === "with-AI legs").map(f => f.name);
  const dr = r.flows.filter(f => f.runs === "draft").map(f => f.name);
  const parts = [];
  if (run.length) parts.push(`flow: ${run.join(", ")}`);
  if (ai.length) parts.push(`with an AI assistant only: ${ai.join(", ")}`);
  if (dr.length) parts.push(`draft flow, does not run: ${dr.join(", ")}`);
  return parts.length ? parts.join("; ") : "no flow yet";
}
function platCell(p, name) {
  if (!p) return pill(null);
  const extra = `<span class="sub">${esc(p.host)}</span>` + (p.not_run.length ? `<span class="sub">${p.not_run.length} of its flows not run</span>` : "");
  const checks = p.checks.map(c => `${c.check}: ${WORD[c.verdict] || c.verdict}`).join("; ");
  return `${pill(p.verdict)}<a href="${esc(p.url)}" aria-label="${esc(name)}, ${esc(checks)}, run of ${esc(day(p.date))}">${esc(day(p.date))}</a>${extra}`;
}

const L = ["Feature", "Stage", "Model-checked", "Cases with a test", "Known gaps", ...D.platforms.map(p => p.name)];
const groups = D.groups.map(g => ({...g, rows: D.cards.filter(c => c.group === g.id)})).filter(g => g.rows.length);
document.getElementById("jump").innerHTML = groups.map(g => `<li><a href="#g-${esc(g.id)}">${esc(g.name)} (${g.rows.length})</a></li>`).join("");
const stageSays = Object.fromEntries(D.stages.map(s => [s.id, s.says]));
document.getElementById("stagesay").textContent = "Stages, in order: " + D.stages.map(s => `${s.id}, ${s.says}`).join("; ") + ".";
document.getElementById("groups").innerHTML = groups.map(g => `
  <h3 id="g-${esc(g.id)}">${esc(g.name)}</h3>
  <p class="intro">${esc(g.says)}</p>
  <div class="scroll"><table class="stack">
    <caption>${esc(g.name)}: ${g.rows.length} card${g.rows.length > 1 ? "s" : ""}</caption>
    <thead><tr>${L.map(h => `<th scope="col">${esc(h)}</th>`).join("")}</tr></thead>
    <tbody>${g.rows.map(r => {
      const m = r.title.match(/^(.*?)\s*(\(.*\))?$/);
      return `<tr>
        <th scope="row"><a class="id" href="${esc(D.blob + r.file)}">${esc(r.id)}</a> ${esc(m[1])}
          ${m[2] ? `<span class="sub">${esc(m[2])}</span>` : ""}
          <span class="sub">Where: ${esc(r.where)}</span>
          <span class="sub">${esc(flowLine(r))}</span></th>
        <td data-l="${L[1]}"><span class="pill notrun" title="${esc(stageSays[r.stage] || "")}">${esc(r.stage)}</span></td>
        <td data-l="${L[2]}">${modelCell(r.model)}</td>
        <td data-l="${L[3]}" class="n">${casesCell(r.cases)}</td>
        <td data-l="${L[4]}">${gapsCell(r.gaps)}</td>
        ${D.platforms.map((p, i) => `<td class="p" data-l="${esc(p.name)}">${platCell(r.proof[p.id], p.name)}</td>`).join("")}
      </tr>`; }).join("")}</tbody></table></div>`).join("");

document.getElementById("runrows").innerHTML = D.runs.length ? D.runs.map(r => {
  const clients = [...new Set(Object.values(r.legs).map(l => l.client).filter(Boolean))].join(", ");
  return `<tr><th scope="row"><a href="${esc(r.url)}">${esc(r.run)}</a></th><td>${esc(day(r.date))}</td><td>${esc(r.event)}${r.spec ? ` (${esc(r.spec)})` : ""}</td><td>${esc(clients)}</td>` +
    D.platforms.map(p => `<td>${r.legs[p.id] ? pill(r.legs[p.id].verdict) + `<span class="sub">${esc(r.legs[p.id].host)}</span>` : pill(null)}</td>`).join("") + `</tr>`;
}).join("") : `<tr><td colspan="9">No run recorded yet: every platform column says "Not run".</td></tr>`;

const Lg = D.languages;
document.getElementById("langhead").textContent = `${Lg.count} languages`;
document.getElementById("langs").innerHTML = Lg.list.map(l => `<li>${esc(l.name)} <span lang="${esc(l.code)}">${esc(l.native)}</span>${l.base ? " <span>(the source)</span>" : ""}</li>`).join("");
}
</script>
</body></html>
"""


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--ingest-run", type=int, metavar="RUN_ID",
                    help="add a finished harness run's per-leg results to docs/status/runs.json (downloads with gh)")
    ap.add_argument("--records", type=Path, help="with --ingest-run: read the records from this directory instead")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    if a.check:
        return check(ROOT)
    if a.ingest_run:
        return ingest(ROOT, a.ingest_run, a.records)
    return write(ROOT)


if __name__ == "__main__":
    sys.exit(main())
