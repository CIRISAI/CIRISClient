#!/usr/bin/env python3
"""THE PERSON'S WORDS ON THE SURFACE: "this device" and "AI assistant", not "node" and "agent" (CIRISClient#381).

    python3 packaging/check_person_words.py              # the gate: nonzero on a new or a stale finding
    python3 packaging/check_person_words.py --self-test  # each plant red, each clean twin green
    python3 packaging/check_person_words.py --list       # every string that says the word, its standing, the counts

THE RULE, the owner's two rulings on CIRISClient#381 (CSD-149 §2.2 carries the first):
  2026-12-14. The person's word is "device". What a person reads calls the thing they hold "this device", and
  their others "your devices". "Node" is the system's word: it is drawn only inside closed technical detail,
  and for a machine that is not the person's own device (a server someone runs).
  2026-12-15. The person's word for the agent is "AI assistant", never humanized. "Agent" is the system's word,
  like "node": it stays in code, routes, cards and closed technical detail.
So a string of the English bundle that says "node" or "agent" fails, unless its key is on one of two lists
kept beside this file:
  packaging/person_words_technical.tsv  where the word may stay: one key per row, with its kind and why;
  packaging/person_words_baseline.tsv   the strings that said it when this check landed, each with a note.

WHAT COUNTS AS THE WORD. "node", "nodes", "agent" and "agents", in any case ("Node", "NODES"), with or without a
possessive ("node's", "nodes'", "agent’s"); inside a hyphenated compound ("node-side", "sub-agent"); and as a
word of a name written in camel case ("NodeCode", "CIRISAgent", "RNode"), because a person reads the word in it.

WHAT DOES NOT. A longer word that holds the letters: "agentic", "agency", "reagent", "nodal", "antinode". What
is not prose is taken out before the words are read: a {placeholder} (a name fills it at run time), a `code
span`, a URL, a host with a port or a path, an email address, a route ("/v1/node/state"), a snake_case
identifier ("node_code") and an issue citation ("CIRISAgent#1211"). Keys are not read at all: keys, routes,
code identifiers and card names keep "node" and "agent" (the ruling of 2026-12-15).

THE TWO LISTS, and how they are held. A row names a key and the words its string says (node, agent or both).
  - A string that says the word and is on neither list fails: a new surface string with the system's word.
  - A listed string that says a word its row does not name fails: a new use needs its own row.
  - A row that names a word its string no longer says fails, and so does a row whose key has left the bundle:
    narrow it or delete it. So the baseline only shrinks, and the technical list cannot outlive what it excuses.
  - A key on both lists, a row with no why or note, a kind the technical list does not define: each fails.
The technical list is where a case is argued, and its head defines the kinds. A baseline row is a string to
reword, screen by screen, through the translate lane; its note says what the word names there and, for a
server's reason id, who writes its English.

WHAT THIS CHECK DOES NOT CATCH.
  - Other languages. The 28 translations are held by the glossaries (each carries the "AI assistant" and
    "device" rows), by TRANSLATION_GUIDE.md §3, which the translate lane gives every model, and by the review
    lane's judge. A translation that renders "device" with its language's word for "node" passes here.
  - Words that are not in the bundle: text hard-coded in Kotlin, the English a server sends for an id the
    bundle does not define, the AI assistant's own replies, log lines.
  - The meaning without the word: "this server" or "the backend" for the person's device; "the assistant"
    without "AI"; a name, "he", "she", "personal", "friend" or a feeling given to the AI assistant. The rest of
    the 2026-12-15 rule is left to review.
  - What fills a placeholder at run time, and what the identifiers taken out say. #381's other rule (no route,
    code identifier or issue number in a surface string) is not this check.
  - Where a key is drawn. The technical list says why a key may keep the word; this check does not read the
    Kotlin to see that a `technical` row's key is still drawn only inside closed detail.

It reads the canonical en.json. check_localization_sync.py, which runs before it in the same CI job and in
packaging/gates.sh, holds the other three copies byte-identical to it. Stdlib only, like every check here.
"""
from __future__ import annotations

import argparse
import io
import json
import re
import sys
import tempfile
from collections import Counter
from contextlib import redirect_stdout
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parents[1]
EN = ROOT / "client/shared/src/desktopMain/resources/localization/en.json"
TECHNICAL = ROOT / "packaging/person_words_technical.tsv"
BASELINE = ROOT / "packaging/person_words_baseline.tsv"

#: A part of a token, lowercased -> the word it is.
WORDS = {"node": "node", "nodes": "node", "agent": "agent", "agents": "agent"}
WORD_ORDER = ("node", "agent")
#: The technical list's kinds. Its head says what each one allows, and from which ruling.
KINDS = ("another", "mesh", "technical", "graph", "name")
TECHNICAL_COLUMNS = ["key", "words", "kind", "why"]
BASELINE_COLUMNS = ["key", "words", "note"]

# What is not prose, taken out before the words are read. A code span first, so a URL inside one goes with it.
_NOT_PROSE = re.compile("|".join([
    r"`[^`]*`",                                              # a code span
    r"\$\{[^}]*\}|\{[A-Za-z0-9_]+\}|%[0-9]*\$?[sd]",         # a placeholder, as check_localization_sync reads one
    r"\b[A-Za-z][A-Za-z0-9+.-]*://\S+",                      # a URL
    r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+",                         # an email address
    r"\b(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,}(?::\d+)?/\S*",      # a host and a path
    r"\b(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,}:\d+",               # a host and a port
    r"\b[A-Za-z][\w.-]*#\d+",                                # an issue citation
    r"(?<![\w/])/[\w{}.-]+(?:/[\w{}.-]*)+",                  # a route
    r"\b\w*_\w*",                                            # a snake_case identifier
]))
_TOKEN = re.compile(r"[^\W_]+")


def parts(token: str) -> list[str]:
    """A token's words. It splits where a lowercase letter meets a capital ("NodeCode"), where a run of capitals
    meets a capitalised word ("CIRISAgent" -> CIRIS, Agent; "RNode" -> R, Node) and between letters and digits.
    An all-capital token is one word ("AGENTIC"), and so is one that only continues in lowercase ("Agentic")."""
    out, cur = [], ""
    for i, ch in enumerate(token):
        if cur:
            prev, nxt = cur[-1], token[i + 1] if i + 1 < len(token) else ""
            if ((prev.islower() and ch.isupper())
                    or (prev.isupper() and ch.isupper() and nxt.islower())
                    or (prev.isdigit() != ch.isdigit())):
                out.append(cur)
                cur = ""
        cur += ch
    if cur:
        out.append(cur)
    return out


def words(text: str) -> set[str]:
    """The person's words this text says: a subset of {"node", "agent"}."""
    said = set()
    for token in _TOKEN.findall(_NOT_PROSE.sub(" ", text)):
        for part in parts(token):
            word = WORDS.get(part.lower())
            if word:
                said.add(word)
    return said


def strings(path: Path) -> dict[str, str]:
    """Every string of a bundle by its dotted key. `_meta` is bookkeeping, not a surface, and is left out."""
    def walk(node: dict, prefix: str):
        for k, v in node.items():
            key = f"{prefix}.{k}" if prefix else k
            if isinstance(v, dict):
                yield from walk(v, key)
            elif isinstance(v, str):
                yield key, v
    data = json.loads(path.read_text(encoding="utf-8"))
    return {k: v for k, v in walk(data, "") if k.split(".", 1)[0] != "_meta"}


def prefix(key: str) -> str:
    """The group a key is counted in: its first segment, and in the flat `mobile.*` namespace its first word too
    (`mobile.claim_node_title` -> `mobile.claim`). #381's comments grouped by a similar first word; on 0.6.11 this
    gives their "accord 52" and "manage 22", though not every group of theirs ("self 34") is drawn the same way."""
    segments = key.split(".")
    if segments[0] == "mobile" and len(segments) > 1:
        return "mobile." + segments[1].split("_", 1)[0]
    if len(segments) == 1:
        return segments[0].split("_", 1)[0]
    return segments[0]


def show(said: set[str]) -> str:
    return ",".join(w for w in WORD_ORDER if w in said)


class Row(NamedTuple):
    key: str
    words: frozenset
    kind: str       # the technical list's kind; "" in the baseline
    why: str        # the technical list's why, or the baseline's note
    line: int


def load_rows(path: Path, columns: list[str], errors: list[str]) -> dict[str, Row]:
    """One list's rows by key. Every defect of the file is appended to `errors`, so none is silently dropped."""
    if not path.is_file():
        errors.append(f"{path.name}: not found ({path})")
        return {}
    rows: dict[str, Row] = {}
    header = None
    for n, raw in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not raw.strip() or raw.startswith("#"):
            continue
        cells = raw.split("\t")
        if header is None:
            header = cells
            if header != columns:
                errors.append(f"{path.name}:{n}: the header is {header}, not {columns}")
                return {}
            continue
        if len(cells) != len(columns):
            errors.append(f"{path.name}:{n}: {len(cells)} columns, not {len(columns)} (tab-separated): {raw[:80]}")
            continue
        cell = dict(zip(columns, (c.strip() for c in cells)))
        key, said = cell["key"], set(w for w in cell["words"].split(",") if w)
        why = cell.get("why", cell.get("note", ""))
        kind = cell.get("kind", "")
        if not key:
            errors.append(f"{path.name}:{n}: a row with no key")
            continue
        if not said or not said <= set(WORD_ORDER):
            errors.append(f"{path.name}:{n}: {key}: words must be node, agent or node,agent, not {cell['words']!r}")
            continue
        if "kind" in columns and kind not in KINDS:
            errors.append(f"{path.name}:{n}: {key}: kind {kind!r} is not one of {', '.join(KINDS)}")
        if not why:
            errors.append(f"{path.name}:{n}: {key}: no {'why' if 'why' in columns else 'note'}")
        if key in rows:
            errors.append(f"{path.name}:{n}: {key} is listed twice (first on line {rows[key].line})")
            continue
        rows[key] = Row(key, frozenset(said), kind, why, n)
    if header is None:
        errors.append(f"{path.name}: no header row ({chr(9).join(columns)})")
    return rows


def found(bundle: dict[str, str]) -> dict[str, set[str]]:
    """Every key whose string says the word, with the words it says."""
    return {k: w for k, v in bundle.items() if (w := words(v))}


def judge(bundle: dict[str, str], technical: dict[str, Row], baseline: dict[str, Row]) -> list[str]:
    """The failures, one line each. Empty when every string that says the word is listed exactly as it says it."""
    out = []
    hits = found(bundle)
    for key in sorted(set(technical) & set(baseline)):
        out.append(f"{key}: on both lists; a key is either technical detail ({TECHNICAL.name}) "
                   f"or debt ({BASELINE.name}), not both")
    for key, said in sorted(hits.items()):
        row = technical.get(key) or baseline.get(key)
        if row is None:
            out.append(f"{key} says \"{show(said)}\" on the surface: {bundle[key][:140]!r}. Say \"this device\", "
                       f"\"your devices\" or \"AI assistant\"; or, where a ruling lets the word stay, add a row "
                       f"with why to {TECHNICAL.name}")
        elif said - row.words:
            where = TECHNICAL.name if key in technical else BASELINE.name
            out.append(f"{key} now says \"{show(said - row.words)}\" too, which its row in {where} does not name: "
                       f"{bundle[key][:140]!r}")
    for name, rows in ((TECHNICAL.name, technical), (BASELINE.name, baseline)):
        for key, row in sorted(rows.items()):
            if key not in bundle:
                out.append(f"{name}:{row.line}: {key} is no longer in en.json; delete its row")
                continue
            gone = row.words - hits.get(key, set())
            if gone == row.words:
                out.append(f"{name}:{row.line}: {key} no longer says \"{show(gone)}\"; delete its row")
            elif gone:
                out.append(f"{name}:{row.line}: {key} no longer says \"{show(gone)}\"; take it out of the row's "
                           f"words ({show(row.words)} -> {show(row.words - gone)})")
    return out


def counts(bundle: dict[str, str], technical: dict[str, Row], baseline: dict[str, Row], en: Path) -> str:
    hits = found(bundle)
    node = sum("node" in w for w in hits.values())
    agent = sum("agent" in w for w in hits.values())
    both = sum(len(w) == 2 for w in hits.values())
    standing = {k: ("technical" if k in technical else "baseline" if k in baseline else "new") for k in hits}
    try:
        where = en.resolve().relative_to(ROOT).as_posix()
    except ValueError:
        where = str(en)
    lines = [
        f"The English bundle ({where}): {len(bundle):,} strings. \"node\": {node:,}; \"agent\": {agent:,}; "
        f"both: {both:,}. On the technical-detail list {sum(s == 'technical' for s in standing.values()):,}, "
        f"in the baseline {sum(s == 'baseline' for s in standing.values()):,}, "
        f"on neither {sum(s == 'new' for s in standing.values()):,}.",
        f"  {'key prefix':<26}{'node':>6}{'agent':>7}{'technical':>11}{'baseline':>10}{'new':>5}",
    ]
    groups: dict[str, Counter] = {}
    for k, w in hits.items():
        c = groups.setdefault(prefix(k), Counter())
        c["node"] += "node" in w
        c["agent"] += "agent" in w
        c[standing[k]] += 1
    for p, c in sorted(groups.items(), key=lambda pc: (-(pc[1]["node"] + pc[1]["agent"]), pc[0])):
        lines.append(f"  {p:<26}{c['node']:>6}{c['agent']:>7}{c['technical']:>11}{c['baseline']:>10}{c['new']:>5}")
    return "\n".join(lines)


def check(en: Path, technical_path: Path, baseline_path: Path, *, quiet: bool = False) -> int:
    errors: list[str] = []
    if not en.is_file():
        print(f"[FAIL] no English bundle at {en}: the check read nothing")
        return 1
    bundle = strings(en)
    if not bundle:
        print(f"[FAIL] {en} holds no strings: a check over zero strings is not a pass")
        return 1
    technical = load_rows(technical_path, TECHNICAL_COLUMNS, errors)
    baseline = load_rows(baseline_path, BASELINE_COLUMNS, errors)
    if not quiet:
        print(counts(bundle, technical, baseline, en))
    failures = errors + judge(bundle, technical, baseline)
    for f in failures:
        print(f"[FAIL] {f}")
    if failures:
        print(f"[FAIL] person's words: {len(failures)} finding(s). What a person reads says \"this device\", "
              f"\"your devices\" and \"AI assistant\"; \"node\" and \"agent\" are the system's words "
              f"(CIRISClient#381, CSD-149 §2.2).")
        return 1
    print(f"[OK] no surface string says \"node\" or \"agent\" unlisted "
          f"({len(technical)} on the technical-detail list, {len(baseline)} in the baseline)")
    return 0


def listing(en: Path, technical_path: Path, baseline_path: Path) -> int:
    errors: list[str] = []
    if not en.is_file():
        print(f"[FAIL] no English bundle at {en}: nothing to list")
        return 1
    bundle = strings(en)
    technical = load_rows(technical_path, TECHNICAL_COLUMNS, errors)
    baseline = load_rows(baseline_path, BASELINE_COLUMNS, errors)
    for key, said in sorted(found(bundle).items()):
        standing = (f"technical:{technical[key].kind}" if key in technical
                    else "baseline" if key in baseline else "NEW")
        print(f"{key}\t{show(said)}\t{standing}\t{bundle[key]}")
    print(counts(bundle, technical, baseline, en))
    for e in errors:
        print(f"[FAIL] {e}")
    return 0


# ── the self-test ──────────────────────────────────────────────────────────────────────────────────────────────

#: text -> the words it must say. Each case that says a word has a clean twin that must say none.
WORD_CASES = {
    "Restart the node.": {"node"},
    "Your Node": {"node"},
    "NODES ONLINE": {"node"},
    "The node's key": {"node"},
    "The nodes' keys": {"node"},
    "The node’s key": {"node"},
    "Ask the agent": {"agent"},
    "Agents you own": {"agent"},
    "The agent's reply": {"agent"},
    "the node-side surface": {"node"},
    "a sub-agent ran": {"agent"},
    "Decode NodeCode": {"node"},
    "It needs a CIRISAgent build": {"agent"},
    "Radio (LoRa / RNode)": {"node"},
    "This node is in agent mode": {"node", "agent"},
    "node2 is up": {"node"},
    # clean twins: the letters, never the word
    "An agentic workflow": set(),
    "AGENTIC": set(),
    "A travel agency": set(),
    "A reagent": set(),
    "A nodal point and an antinode": set(),
    "Releasing {node} is a proposal": set(),
    "Send ${agent} now": set(),
    "`node_fold` is the serve-side fold": set(),
    "Field node_code is required": set(),
    "See https://agent.example.com:8080 for more": set(),
    "Report at github.com/CIRISAI/CIRISAgent/issues": set(),
    "agent.example.com:8080 is the default": set(),
    "Write to agent@example.com": set(),
    "No route says so (CIRISAgent#1211).": set(),
    "It reads GET /v1/node/state": set(),
    "This device: {node}": set(),
    "Your AI assistant on this device": set(),
}


#: The self-test's stand-in for "write no bundle at all".
_NO_BUNDLE = object()


def _write(path: Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")


def self_test() -> int:
    bad = 0
    for text, want in WORD_CASES.items():
        got = words(text)
        if got != want:
            print(f"[FAIL] self-test: {text!r} says {sorted(got)}, not {sorted(want)}")
            bad += 1

    header_t = "# kinds: another mesh technical graph name\n" + "\t".join(TECHNICAL_COLUMNS) + "\n"
    header_b = "\t".join(BASELINE_COLUMNS) + "\n"
    bundle = {
        "_meta": {"language": "en", "note": "a node here is bookkeeping"},
        "mobile": {
            "claim_title": "Claim a node",
            "logs_title": "Logs from this node",
            "both": "This node is in agent mode",
            "clean": "This device",
        },
        "graph_nodes": "Nodes",
    }
    clean_t = header_t + "mobile.claim_title\tnode\tanother\ta server someone runs\ngraph_nodes\tnode\tgraph\tvertices\n"
    clean_b = header_b + "mobile.logs_title\tnode\tthis device\nmobile.both\tnode,agent\tthis device, its mode\n"

    def run(label: str, *, en: object = None, t: str = clean_t, b: str = clean_b, want: int, says: str = "",
            raw_en: str | None = None) -> None:
        nonlocal bad
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            en_path, t_path, b_path = root / "en.json", root / "technical.tsv", root / "baseline.tsv"
            if raw_en is not None:
                _write(en_path, raw_en)
            elif en is not _NO_BUNDLE:
                _write(en_path, json.dumps(en if en is not None else bundle))
            _write(t_path, t)
            _write(b_path, b)
            buf = io.StringIO()
            with redirect_stdout(buf):
                got = check(en_path, t_path, b_path, quiet=True)
            out = buf.getvalue()
            if got != want or (says and says not in out):
                print(f"[FAIL] self-test: {label}: exit {got}, wanted {want}" + (f" naming {says!r}" if says else ""))
                print("       " + out.strip().replace("\n", "\n       "))
                bad += 1

    def edited(**mobile) -> dict:
        b = json.loads(json.dumps(bundle))
        for k, v in mobile.items():
            if v is None:
                b["mobile"].pop(k)
            else:
                b["mobile"][k] = v
        return b

    run("the clean bundle passes, and its _meta, which says node, is not read as a surface", want=0)
    run("a new surface string that says node fails", en=edited(new="Restart your node"), want=1,
        says="mobile.new says \"node\" on the surface")
    run("a new surface string that says agent fails", en=edited(new="Ask your agent"), want=1,
        says="mobile.new says \"agent\" on the surface")
    run("a listed string that gains a word fails", en=edited(claim_title="Claim a node for your agent"), want=1,
        says="now says \"agent\" too")
    run("a fixed baseline string must leave the baseline", en=edited(logs_title="Logs from this device"), want=1,
        says="no longer says \"node\"; delete its row")
    run("a half-fixed baseline string must narrow its row", en=edited(both="This device is in agent mode"), want=1,
        says="take it out of the row's words (node,agent -> agent)")
    run("a technical row whose string no longer says the word fails", en=edited(claim_title="Claim a server"),
        want=1, says="no longer says \"node\"; delete its row")
    run("a row whose key left the bundle fails", en=edited(logs_title=None), want=1,
        says="no longer in en.json; delete its row")
    run("a key on both lists fails", b=clean_b + "mobile.claim_title\tnode\tdebt\n", want=1, says="on both lists")
    run("a technical row with no why fails", t=clean_t + "mobile.clean\tnode\tanother\t\n", want=1, says="no why")
    run("a baseline row with no note fails", b=clean_b.replace("\tthis device\n", "\t\n", 1), want=1,
        says="no note")
    run("a kind the list does not define fails", t=clean_t.replace("\tgraph\t", "\tharmless\t"), want=1,
        says="kind 'harmless'")
    run("a word that is neither node nor agent fails", b=clean_b.replace("node\tthis device", "server\tthis device"),
        want=1, says="words must be node, agent")
    run("a key listed twice fails", t=clean_t + "graph_nodes\tnode\tgraph\tagain\n", want=1, says="listed twice")
    run("a list with the wrong header fails", t="key\twhy\n", want=1, says="the header is")
    run("a list with no rows at all fails", t="# nothing\n", want=1, says="no header row")
    run("a row with too few columns fails", t=clean_t + "mobile.clean\tnode\n", want=1, says="columns")
    run("a missing bundle fails loudly", en=_NO_BUNDLE, want=1, says="no English bundle")
    run("a bundle with no strings fails loudly", raw_en='{"_meta": {"language": "en"}}', want=1,
        says="holds no strings")
    if bad:
        print(f"self-test: {bad} failure(s)")
        return 1
    print(f"[OK] person's words self-test: {sum(bool(w) for w in WORD_CASES.values())} plants say the word, "
          f"{sum(not w for w in WORD_CASES.values())} clean twins do not, and every ratchet and list defect is red")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--en", type=Path, default=EN, help="the English bundle (default: the canonical en.json)")
    ap.add_argument("--technical", type=Path, default=TECHNICAL, help="the technical-detail list")
    ap.add_argument("--baseline", type=Path, default=BASELINE, help="the ratchet baseline")
    ap.add_argument("--list", action="store_true", help="print every string that says the word, then the counts")
    ap.add_argument("--self-test", action="store_true")
    args = ap.parse_args()
    if args.self_test:
        return self_test()
    if args.list:
        return listing(args.en, args.technical, args.baseline)
    return check(args.en, args.technical, args.baseline)


if __name__ == "__main__":
    sys.exit(main())
