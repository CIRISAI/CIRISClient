#!/usr/bin/env python3
"""Does the server the client talks to actually serve every route the client calls?

    python3 packaging/check_server_routes.py --wheel-dir DIR          # PREFERRED: ciris_server/routes.tsv, exact
    python3 packaging/check_server_routes.py --routes FILE            # "VERB /path" per line (space or TAB)
    python3 packaging/check_server_routes.py --openapi openapi.json   # a served / packaged spec
    python3 packaging/check_server_routes.py --binary _native.abi3.so # HEURISTIC strings scan
    python3 packaging/check_server_routes.py --edition 1 ...          # default 2 (a 0.6 node)
    python3 packaging/check_server_routes.py ... --list               # print every missing route, exit 0
    python3 packaging/check_server_routes.py ... --baseline           # re-record the ratchet
    python3 packaging/check_server_routes.py --self-test

WHY. On a 0.6 (edition 2) node two day-one setup steps called routes the server does
not mount (`GET /v1/accord/canonical/servers` for trace consent; `POST /v1/self/age`),
and nothing noticed: check_csd_routes.py joins card <-> code only, so a card and a
client that agree on a route the server lacks both pass; readiness's spec-drift needs
a served openapi.json, which 0.6 does not publish. This closes the third side: the
routes the client calls (check_csd_routes.build, imported, not re-implemented) against
a list of the routes the server serves.

ROUTE LIST, in the order given: `--routes` (exact: verb and path), `--openapi`
(exact), `--binary` (HEURISTIC, and it says so: `/v1/...` literals out of a native
.so, matched by PATH ONLY; Rust packs adjacent string literals with no separator,
so a path can arrive glued to its neighbour and read as missing, and a router that
`nest`s a prefix never has its full path as a literal. A missing route found this
way is a lead to confirm, not a verdict, and the output says `heuristic: true`).

EDITION SCOPING. The client gates on `NodeEdition` at the call site, not on the API
method, so there is no table to read. A route missing from the list is classified by
looking at every place its API method is called: if each call sits within a few
lines of an explicit gate to the OTHER edition (`== EDITION_1` when checking edition
2, ...) it is `other-edition` and not counted. Anything else is `unclassified`
(gates it can't read, mixed gates) or `ungated` (callers with no edition test in
sight at all, the worst case). Both must be in packaging/server_routes_baseline.json
or the gate fails: it is a ratchet in both directions, a NEW missing route fails, and
so does a baseline entry the server now serves (record the pay-down).

A PARSER THAT FINDS NOTHING FAILS: zero routes in the route list, zero client routes
parsed, or zero `/v1/` paths in a binary is an error, never a green board.

Routes whose only host is the agent are not the server's to serve and are skipped
(counted in the output). Stdlib only.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(REPO / "packaging"))
BASELINE = Path("packaging/server_routes_baseline.json")
KT_ROOT = Path("client/shared/src/commonMain")
VERBS = {"GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"}
WINDOW = 30  # lines either side of a call site read for an edition gate

E1_GATE = re.compile(r"==\s*(?:\w+\.)*EDITION_1\b|!=\s*(?:\w+\.)*EDITION_2\b")
E2_GATE = re.compile(r"==\s*(?:\w+\.)*EDITION_2\b|!=\s*(?:\w+\.)*EDITION_1\b")
ANY_EDITION = re.compile(r"EDITION_[12]|NodeEdition|\bedition\b", re.I)


class RouteError(Exception):
    pass


# ─── route-list sources ───────────────────────────────────────────────────────


def seg_norm(path: str) -> str:
    """`/v1/x/{id}/y?z` -> `/v1/x/{}/y`; trailing slash dropped."""
    path = re.split(r"[?#]", path, 1)[0].rstrip("/") or "/"
    return "/".join("{}" if (s.startswith("{") or s.startswith(":") or "$" in s) else s
                    for s in path.split("/"))


def parse_routes_file(text: str) -> list[tuple[str, str]]:
    out = []
    for n, line in enumerate(text.splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split()  # spaces or a TAB (routes.tsv)
        if len(parts) != 2 or parts[0].upper() not in VERBS | {"*", "?"} or not parts[1].startswith("/"):
            raise RouteError(f"routes file line {n}: want `VERB /path`, got {line!r}")
        out.append((parts[0].upper(), seg_norm(parts[1])))
    return out


def find_routes_tsv(wheel_dir: Path) -> Path | None:
    """`ciris_server/routes.tsv` under a site-packages or an unpacked wheel."""
    hits = sorted(wheel_dir.rglob("ciris_server/routes.tsv"))
    return hits[0] if hits else None


def parse_openapi(text: str) -> list[tuple[str, str]]:
    try:
        doc = json.loads(text)
    except json.JSONDecodeError as e:
        raise RouteError(f"openapi is not JSON: {e}") from e
    paths = doc.get("paths") if isinstance(doc, dict) else None
    if not isinstance(paths, dict):
        raise RouteError("openapi has no `paths` object")
    out = []
    for p, ops in paths.items():
        for verb in (ops or {}):
            if verb.upper() in VERBS:
                out.append((verb.upper(), seg_norm(p)))
    return out


_BIN_RX = re.compile(rb"/v1/[A-Za-z0-9_\-{}/.:*]*")


def strings_scan(data: bytes) -> list[str]:
    """`/v1/...` literals from a native binary. Adjacent literals are packed with no
    separator, so split on every `/v1/`; a path glued to following text keeps the junk."""
    found: set[str] = set()
    for m in _BIN_RX.finditer(data):
        for part in m.group(0).split(b"/v1/"):
            if part:
                found.add("/v1/" + part.decode("ascii").rstrip("/"))
    return sorted(found)


def parse_binary(data: bytes) -> list[tuple[str, str]]:
    return [("?", seg_norm(p)) for p in strings_scan(data)]


def path_matches(client: str, served: str) -> bool:
    a, b = client.split("/"), served.split("/")
    if len(a) != len(b):
        return False
    return all(x == y or x in ("{}", "*") or y in ("{}", "*") for x, y in zip(a, b))


def served(client_verb: str, client_path: str, route_list: list[tuple[str, str]]) -> bool:
    for v, p in route_list:
        if not path_matches(client_path, p):
            continue
        if v in ("?", "*") or client_verb in ("?", "*") or v == client_verb:
            return True
    return False


# ─── edition classification ───────────────────────────────────────────────────


def _method_name(m: str) -> str:
    return m.rsplit(".", 1)[-1]


def call_windows(root: Path, method: str) -> list[str]:
    """The text around every call of `method` outside its own declaration."""
    rx = re.compile(rf"(?<![\w.])(?:[\w.?!]*\.)?{re.escape(method)}\s*\(|::{re.escape(method)}\b")
    decl = re.compile(rf"\bfun\s+(?:[\w.<>]+\.)?{re.escape(method)}\b")
    wins = []
    for f in sorted((root / KT_ROOT).rglob("*.kt")):
        lines = f.read_text(encoding="utf-8", errors="replace").splitlines()
        for i, ln in enumerate(lines):
            if rx.search(ln) and not decl.search(ln) and not ln.lstrip().startswith(("//", "*", "/*")):
                wins.append("\n".join(lines[max(0, i - WINDOW): i + WINDOW + 1]))
    return wins


def classify(root: Path, methods: list[str], edition: int) -> str:
    """other-edition | ungated | unclassified, for a route the list does not serve."""
    own, other = (E1_GATE, E2_GATE) if edition == 2 else (E2_GATE, E1_GATE)
    wins = [w for m in methods for w in call_windows(root, _method_name(m))]
    if not wins:
        return "unclassified"  # nothing calls it that the scan can see (lambda, reflection)
    if all(own.search(w) and not other.search(w) for w in wins):
        return "other-edition"
    if not any(ANY_EDITION.search(w) for w in wins):
        return "ungated"
    return "unclassified"


# ─── the check ────────────────────────────────────────────────────────────────


def client_routes(m: dict) -> tuple[dict[str, dict], int]:
    """{key: {verb, path, methods}} for routes the server must serve; agent-only skipped."""
    out: dict[str, dict] = {}
    skipped = 0
    for key, r in m["routes"].items():
        hosts = set(r.get("hosts") or [])
        if hosts and hosts <= {"agent"}:
            skipped += 1
            continue
        out[key] = {"verb": r["verb"], "path": seg_norm(r["route"]), "methods": r.get("methods", [])}
    return out, skipped


def missing_routes(m: dict, route_list: list[tuple[str, str]], root: Path, edition: int) -> dict:
    """{"VERB /path": {category, methods, glued?}} for every client route the list lacks."""
    if not route_list:
        raise RouteError("the route list is EMPTY: a check against nothing is a broken source, not a pass")
    routes, skipped = client_routes(m)
    if not routes:
        raise RouteError("parsed ZERO client routes from check_csd_routes: the parser is broken, not the tree")
    miss: dict[str, dict] = {}
    for key, r in sorted(routes.items()):
        if served(r["verb"], r["path"], route_list):
            continue
        cat = classify(root, r["methods"], edition)
        k = f"{r['verb']} {r['path']}"
        glue = sorted({p for _, p in route_list if p.startswith(r["path"]) and p != r["path"]
                       and "{" not in r["path"]})[:2]
        miss[k] = {"category": cat, "methods": sorted(r["methods"]), **({"glued_candidates": glue} if glue else {})}
    return miss



# ─── the reverse direction: served routes no Screen's client code reaches ───────────────

NOT_CLIENT = Path("packaging/server_routes_not_client.tsv")
VIA_FLOW = re.compile(r"via:\s*\{\s*verb:\s*['\"]?(\w+)['\"]?\s*,\s*path:\s*['\"]?([^'\",}\s]+)")


NOT_CLIENT_CLASSES = ("operator", "agent", "probe", "device-to-device", "not-client", "scan-blind")


def parse_not_client(text: str) -> dict[tuple[str, str], str]:
    """`VERB<TAB>/path<TAB>class<TAB>reason`, one human decision per row (class: operator, agent, probe, device-to-device,
    not-client, scan-blind: a route the client DOES reach that the scan cannot follow, with file:line evidence in the reason). A row with no reason, a class that is not one of those, a verb that is not one, or the same route twice
    is an error, not a row. Returns (verb, path) -> "class: reason"."""
    out: dict[tuple[str, str], str] = {}
    for n, line in enumerate(text.splitlines(), 1):
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        parts = line.split("\t")
        if (len(parts) != 4 or parts[0].upper() not in VERBS or not parts[1].startswith("/")
                or parts[2].strip() not in NOT_CLIENT_CLASSES or not parts[3].strip()):
            raise RouteError(f"{NOT_CLIENT} line {n}: want `VERB<TAB>/path<TAB>class<TAB>reason` with a class from "
                             f"{', '.join(NOT_CLIENT_CLASSES)} and a reason, got {line!r}")
        key = (parts[0].upper(), seg_norm(parts[1]))
        if key in out:
            raise RouteError(f"{NOT_CLIENT} line {n}: {key[0]} {key[1]} is listed twice")
        out[key] = f"{parts[2].strip()}: {parts[3].strip()}"
    return out


def served_uncalled(m: dict, route_list: list[tuple[str, str]]) -> dict[tuple[str, str], dict]:
    """Every served (verb, path) that no client call reaches from a Screen. `no-client-code`: nothing in the client
    makes it. `no-screen`: client code makes it and no Screen reaches that code. A client route whose verb the scan
    could not read (`?`) counts as a caller of every verb on that path, so a gap here is never an artefact of it."""
    if not route_list:
        raise RouteError("the route list is EMPTY: a reverse check against nothing is a broken source, not a pass")
    client = [(r["verb"], seg_norm(r["route"]), r) for r in m["routes"].values()]
    if not client:
        raise RouteError("parsed ZERO client routes from check_csd_routes: the parser is broken, not the tree")
    out: dict[tuple[str, str], dict] = {}
    for v, p in route_list:
        if v in ("?", "*"):
            continue
        hits = [c for c in client if path_matches(c[1], p) and c[0] in (v, "?", "*")]
        if any(c[2].get("screens") for c in hits):
            continue
        out[(v, p)] = {"category": "no-screen" if hits else "no-client-code",
                       "methods": sorted({x for c in hits for x in c[2].get("methods", [])})}
    return out


def card_accounts(root: Path, m: dict) -> tuple[dict[tuple[str, str], set[str]], list[tuple[str, str]]]:
    """(cites, gaps): the routes each card cites, as (verb, path) -> card ids (§3 rows and `via:`), and the open
    csd:code_gaps entries as (card id, text with every `{...}` read as `{}`)."""
    import check_csd_code_gaps as cg
    cites: dict[tuple[str, str], set[str]] = {}
    for c in m.get("csds", []):
        for ct in c.get("cites", []):
            cites.setdefault((ct.get("verb") or "*", seg_norm(ct["route"])), set()).add(c["id"])
    files = sorted((root / "FSD/CSD").glob("CSD-*.md"))
    if not files:
        raise RouteError("no FSD/CSD/CSD-*.md: a reverse check without cards is a broken path, not a pass")
    for f in files:
        for vm in VIA_FLOW.finditer(f.read_text(encoding="utf-8")):
            cites.setdefault((vm.group(1).upper(), seg_norm(vm.group(2))), set()).add(f.name[:7])
    try:
        entries = cg.read_all(root)
    except cg.GapError as e:
        raise RouteError(f"csd:code_gaps does not parse: {e}") from e
    gaps = [(str(e.get("_card") or "")[:7],
             re.sub(r"\{[^}]*\}", "{}", " ".join(str(v) for v in e.values()))) for e in entries]
    return cites, gaps


def reverse_problems(root: Path, m: dict, route_list: list[tuple[str, str]], unc: dict | None = None) -> tuple[list[str], dict]:
    """Every served route no Screen reaches is accounted for in exactly one way: (a) a card cites it AND an open
    csd:code_gaps entry of that card names its path, or (b) a row in packaging/server_routes_not_client.tsv. Anything
    else fails; a tsv row the client now reaches, or the server no longer serves, fails as stale."""
    unc = served_uncalled(m, route_list) if unc is None else unc
    tsv_path = root / NOT_CLIENT
    if not tsv_path.exists():
        raise RouteError(f"{NOT_CLIENT} is missing: it is where a served route no client calls is decided as not the client's")
    rows = parse_not_client(tsv_path.read_text(encoding="utf-8"))
    cites, gaps = card_accounts(root, m)
    probs: list[str] = []
    served_set = {(v, p) for v, p in route_list}
    report: dict[str, list] = {"card_gap": [], "tsv": [], "unaccounted": []}
    for key, info in sorted(unc.items()):
        v, p = key
        carded = sorted({c for (cv, cp), cs in cites.items() if cv in (v, "*") and path_matches(cp, p) for c in cs})
        # The path as a whole: a gap that names a longer path starting with it (`/v1/x/{}/more`) is about that route.
        named = re.compile(re.escape(p) + r"(?![\w/{])")
        gapped = sorted({c for c in carded for gc, txt in gaps if gc == c and named.search(txt)})
        in_tsv = key in rows
        if gapped and in_tsv:
            probs.append(f"{v} {p}: accounted for twice (open gap on {', '.join(gapped)} AND a row in {NOT_CLIENT}); keep one")
        elif gapped:
            report["card_gap"].append((v, p, gapped))
        elif in_tsv:
            report["tsv"].append((v, p))
        else:
            report["unaccounted"].append((v, p))
            probs.append(f"{v} {p}: the server serves it and no Screen's client code reaches it ({info['category']}"
                         f"{', ' + ', '.join(info['methods']) if info['methods'] else ''}); "
                         f"cite it in a card AND name it in that card's csd:code_gaps, or decide it is not the client's "
                         f"with a row in {NOT_CLIENT}")
    for (v, p), why in sorted(rows.items()):
        if (v, p) not in served_set and not any(path_matches(p, sp) and sv == v for sv, sp in served_set):
            probs.append(f"{NOT_CLIENT}: {v} {p} is no longer served by the server; delete the row ({why})")
        elif (v, p) not in unc:
            probs.append(f"{NOT_CLIENT}: {v} {p} is now reached by a Screen's client code; delete the row ({why})")
    return probs, report


def gate(miss: dict, baseline: dict, edition: int, heuristic: bool, listing: bool = False) -> int:
    counted = {k: v for k, v in miss.items() if v["category"] != "other-edition"}
    skipped = {k for k, v in miss.items() if v["category"] == "other-edition"}
    base = baseline.get(f"edition{edition}", {})
    tag = " (heuristic: true — strings scan, path-only match; confirm before believing)" if heuristic else ""
    if listing:
        for k, v in sorted(counted.items()):
            note = base.get(k, {}).get("note", "")
            extra = f"  glued? {v['glued_candidates']}" if v.get("glued_candidates") else ""
            print(f"  [{v['category']}] {k}  <- {', '.join(v['methods'])}{extra}{('  # ' + note) if note else ''}")
        print(f"{len(counted)} missing route(s) for edition {edition}; {len(skipped)} other-edition{tag}")
        return 0
    new = sorted(set(counted) - set(base))
    paid = sorted(set(base) - set(counted))
    for k in new:
        v = counted[k]
        print(f"[FAIL] edition {edition}: the client calls {k} ({v['category']}, via {', '.join(v['methods'])}) "
              f"and the server's route list does not serve it. Fix the call, gate it on the edition, or "
              f"record it (--baseline) with a note saying why it is tolerated.")
    for k in paid:
        print(f"[FAIL] {BASELINE}: {k} is baselined as missing but the server now serves it (or the client "
              f"no longer calls it, or it is now gated to the other edition). Re-record with --baseline.")
    if new or paid:
        print(f"[FAIL] server routes: {len(new)} new missing, {len(paid)} paid down and unrecorded{tag}")
        return 1
    print(f"[OK] server routes, edition {edition}: every client route is served except {len(counted)} baselined "
          f"({len(skipped)} other-edition skipped){tag}")
    return 0


def load_baseline(root: Path) -> dict:
    p = root / BASELINE
    return json.loads(p.read_text()) if p.exists() else {}


def record_baseline(root: Path, miss: dict, edition: int, source: str) -> None:
    b = load_baseline(root)
    old = b.get(f"edition{edition}", {})
    b["_note"] = ("Ratchet for packaging/check_server_routes.py: client routes the server's route list does not "
                  "serve, per edition. A NEW missing route fails; so does an entry now served. `note` is "
                  "hand-written: say which look like real day-one gaps. Re-record with --baseline.")
    b[f"edition{edition}_source"] = source
    b[f"edition{edition}"] = {
        k: {"category": v["category"], "methods": v["methods"], **({"note": old[k]["note"]} if k in old and old[k].get("note") else {})}
        for k, v in sorted(miss.items()) if v["category"] != "other-edition"}
    (root / BASELINE).write_text(json.dumps(b, indent=2, sort_keys=True) + "\n")


def load_source(a: argparse.Namespace) -> tuple[list[tuple[str, str]], bool, str]:
    if a.wheel_dir:
        tsv = find_routes_tsv(Path(a.wheel_dir))
        if tsv is not None:
            lst = parse_routes_file(tsv.read_text())
            return lst, False, f"wheel routes.tsv ({tsv}); exact: a listed route is mounted, though it may answer 501"
        if not a.binary:
            raise RouteError(f"{a.wheel_dir}: no ciris_server/routes.tsv in this wheel dir, and no --binary given "
                             f"as the labelled stopgap; refusing to pass without a route list")
        print(f"[WARN] {a.wheel_dir}: ciris_server/routes.tsv is ABSENT; falling back to the --binary strings scan "
              f"(heuristic)")
    if a.routes:
        return parse_routes_file(Path(a.routes).read_text()), False, f"routes file {Path(a.routes).name}"
    if a.openapi:
        return parse_openapi(Path(a.openapi).read_text()), False, f"openapi {Path(a.openapi).name}"
    if a.binary:
        lst = parse_binary(Path(a.binary).read_bytes())
        if not lst:
            raise RouteError(f"{a.binary}: ZERO /v1/ path literals found; wrong file, or a stripped/compressed binary")
        return lst, True, f"binary {Path(a.binary).name} (strings scan)"
    raise RouteError("give a route source: --wheel-dir DIR (preferred), --routes FILE, --openapi FILE or --binary PATH")


# ─── self-test ────────────────────────────────────────────────────────────────


def _fake_map(*routes: tuple[str, str, str, list[str]]) -> dict:
    return {"routes": {f"{v} {p}": {"verb": v, "route": p, "hosts": [h], "methods": ms}
                       for v, p, h, ms in routes}}


def _tree(files: dict[str, str]) -> Path:
    d = Path(tempfile.mkdtemp())
    for rel, txt in files.items():
        (d / KT_ROOT / rel).parent.mkdir(parents=True, exist_ok=True)
        (d / KT_ROOT / rel).write_text(txt)
    return d


def self_test() -> int:
    ok = True

    def expect(what: str, got: bool, want: bool) -> None:
        nonlocal ok
        good = got == want
        ok &= good
        print(f"[self-test] {what}: {'ok' if good else 'WRONG'} ({'red' if got else 'green'})")

    served_list = parse_routes_file("POST /v1/self/consent/capacity-analysis\nGET /v1/files/{id}\nGET /v1/ping\n")
    m = _fake_map(("POST", "/v1/self/consent/capacity-analysis", "node", ["Api.consent"]),
                  ("GET", "/v1/files/$id", "node", ["Api.file"]),
                  ("GET", "/v1/agent/only", "agent", ["Api.a"]))
    tree = _tree({"X.kt": "fun go() { api.consent(); api.file(1) }\n"})
    miss = missing_routes(m, served_list, tree, 2)
    expect("clean: every route served (agent-only skipped)", bool(gate(miss, {}, 2, False)), False)

    # defect 1: the client calls a route the server lacks (the /v1/self/age case)
    m1 = _fake_map(*[(v, p, "node", ms) for v, p, ms in
                     [("POST", "/v1/self/consent/capacity-analysis", ["Api.consent"]), ("POST", "/v1/self/age", ["Api.age"])]])
    tree1 = _tree({"X.kt": "fun go() { api.consent(); api.age() }\n"})
    miss1 = missing_routes(m1, served_list, tree1, 2)
    expect("plant: client calls POST /v1/self/age the list lacks", bool(gate(miss1, {}, 2, False)), True)
    expect("... and it is `ungated` (no edition test near the call)", miss1["POST /v1/self/age"]["category"] == "ungated", True)

    # defect 2: verb differs (path served, wrong verb)
    m2 = _fake_map(("DELETE", "/v1/ping", "node", ["Api.p"]))
    expect("plant: path served under another verb", bool(gate(missing_routes(m2, served_list, _tree({"X.kt": "api.p()\n"}), 2), {}, 2, False)), True)

    # a route called only behind an edition-1 gate is not counted against edition 2
    t3 = _tree({"X.kt": "fun go() {\n  if (edition == NodeEdition.EDITION_1) {\n    api.age()\n  }\n}\n"})
    miss3 = missing_routes(m1, served_list, t3, 2)
    expect("edition-1-gated call is not a failure on edition 2", bool(gate(miss3, {}, 2, False)), False)
    expect("... but is, when the list is for edition 1", bool(gate(missing_routes(m1, served_list, t3, 1), {}, 1, False)), True)
    t3b = _tree({"X.kt": "fun go() {\n  if (edition == NodeEdition.EDITION_1) api.age()\n  if (edition == NodeEdition.EDITION_2) api.age()\n}\n"})
    expect("mixed gates are `unclassified`, not a silent pass",
           missing_routes(m1, served_list, t3b, 2)["POST /v1/self/age"]["category"] == "unclassified", True)
    expect("... and fail unless baselined", bool(gate(missing_routes(m1, served_list, t3b, 2), {}, 2, False)), True)

    # ratchet: baselined passes; paid-down-but-still-listed fails
    base = {"edition2": {"POST /v1/self/age": {"category": "ungated"}}}
    expect("baselined missing route passes", bool(gate(miss1, base, 2, False)), False)
    base2 = {"edition2": {"POST /v1/self/age": {"category": "ungated"}, "GET /v1/ping": {"category": "ungated"}}}
    expect("baseline entry the server now serves fails (record the pay-down)", bool(gate(miss1, base2, 2, False)), True)

    # path params both ways, and verbless binary lists match by path only
    expect("{} on the server matches a client literal", served("GET", "/v1/files/me", served_list), True)
    expect("{} on the client matches a server literal", served("GET", "/v1/files/{}", parse_routes_file("GET /v1/files/me")), True)
    expect("a different literal does not match", served("GET", "/v1/files/{}/x", served_list), False)
    blob = b"\x00/v1/self/consent/capacity-analysis/v1/self/contact-code\x00junk/v1/self/associate\x00"
    bl = parse_binary(blob)
    expect("binary scan splits packed literals", served("POST", "/v1/self/consent/capacity-analysis", bl), True)
    expect("binary scan does not invent /v1/self/age", served("POST", "/v1/self/age", bl), False)
    expect("binary list matches by path only (verb ignored)", served("DELETE", "/v1/self/associate", bl), True)

    # routes.tsv in a wheel dir: exact, tab-separated, verb matters
    wd = Path(tempfile.mkdtemp())
    (wd / "ciris_server").mkdir()
    (wd / "ciris_server/routes.tsv").write_text("GET\t/v1/files/{id}\nPOST\t/v1/self/consent/capacity-analysis\n")
    ns = lambda **k: argparse.Namespace(**{"wheel_dir": None, "routes": None, "openapi": None, "binary": None, **k})
    lst, heur, _ = load_source(ns(wheel_dir=str(wd)))
    expect("routes.tsv is exact, not heuristic", heur, False)
    expect("tsv: POST /v1/self/consent/capacity-analysis served", served("POST", "/v1/self/consent/capacity-analysis", lst), True)
    expect("tsv: POST /v1/self/age not served", served("POST", "/v1/self/age", lst), False)
    expect("tsv: the verb matters (DELETE /v1/files/x)", served("DELETE", "/v1/files/{}", lst), False)
    empty = Path(tempfile.mkdtemp())
    try:
        load_source(ns(wheel_dir=str(empty)))
        expect("wheel dir without routes.tsv and no --binary fails", False, True)
    except RouteError:
        expect("wheel dir without routes.tsv and no --binary fails", True, True)
    lst2, heur2, _ = load_source(ns(wheel_dir=str(empty), binary=_tmpfile(b"/v1/a/b")))
    expect("absent routes.tsv falls back to --binary, labelled heuristic", heur2, True)

    # parsers that find nothing fail loudly
    for what, fn in [("empty route list", lambda: missing_routes(m, [], tree, 2)),
                     ("zero client routes", lambda: missing_routes({"routes": {}}, served_list, tree, 2)),
                     ("binary with no /v1/ literal", lambda: load_source(argparse.Namespace(
                         wheel_dir=None, routes=None, openapi=None, binary=_tmpfile(b"nothing here")))),
                     ("openapi with no paths", lambda: parse_openapi("{}")),
                     ("a malformed routes line", lambda: parse_routes_file("POST\n"))]:
        try:
            fn()
            expect(f"{what} fails", False, True)
        except RouteError:
            expect(f"{what} fails", True, True)

    # edition scoping: a route with agent-only host is skipped, not missing
    expect("agent-only route is not the server's to serve",
           "GET /v1/agent/only" in missing_routes(m, served_list, tree, 2), False)
    # the reverse direction: a served route no Screen reaches is accounted for in exactly one way
    def rev_root(tsv: str, gap_text: str = "", cards: bool = True) -> Path:
        d = Path(tempfile.mkdtemp())
        (d / "FSD/CSD").mkdir(parents=True)
        (d / "packaging").mkdir()
        (d / NOT_CLIENT).write_text(tsv)
        body = "# card\n"
        if gap_text:
            body += ("```yaml csd:code_gaps\n- id: g\n  card: 'x'\n  code: '" + gap_text + "'\n  where: FSD/CSD/CSD-901-x.md\n"
                     "  open_while: 'card'\n```\n")
        (d / "FSD/CSD/CSD-901-x.md").write_text(body)
        return d

    rm = {"routes": {"GET /v1/called": {"verb": "GET", "route": "/v1/called", "hosts": ["node"], "methods": ["Api.c"], "screens": ["Home"]},
                     "POST /v1/noscreen": {"verb": "POST", "route": "/v1/noscreen", "hosts": ["node"], "methods": ["Api.n"], "screens": []}},
          "csds": [{"id": "CSD-901", "cites": [{"verb": "GET", "route": "/v1/zz/{}/only", "state": "x", "line": 1}]}]}
    rl = parse_routes_file("GET /v1/called\nPOST /v1/noscreen\nGET /v1/zz/{id}/only\nGET /v1/stray\n")
    hdr = "# header\n"

    def rev(tsv, gap="", lst=rl, m_=rm):
        return reverse_problems(rev_root(tsv, gap), m_, lst)[0]

    expect("reverse: a served route nothing reaches and nobody accounts for is red",
           any("/v1/stray" in x for x in rev(hdr)), True)
    expect("... client code that no Screen reaches is red too", any("/v1/noscreen" in x and "no-screen" in x for x in rev(hdr)), True)
    expect("... a row in the tsv accounts for it", any("/v1/stray" in x for x in rev(hdr + "GET\t/v1/stray\tprobe\tp\n")), False)
    expect("... a card that cites it AND an open gap that names it accounts for it",
           any("/v1/zz" in x for x in rev(hdr, "the route /v1/zz/{id}/only is not called")), False)
    expect("... a card that cites it with NO gap naming it does not", any("/v1/zz" in x for x in rev(hdr)), True)
    expect("... nor a gap that names only a longer path that starts with it (CSD-101's /v1/families/{}/changes/envelope "
           "is not GET /v1/families/{})",
           any("/v1/zz" in x for x in rev(hdr, "the route /v1/zz/{id}/only/more is not called")), True)
    expect("... both a gap and a tsv row is red (exactly one way)",
           any("twice" in x for x in rev(hdr + "GET\t/v1/zz/{id}/only\toperator\tdecided\n", "the route /v1/zz/{id}/only is not called")), True)
    expect("... a tsv row for a route the client now reaches is stale",
           any("now reached" in x for x in rev(hdr + "GET\t/v1/called\tprobe\tp\n")), True)
    expect("... a tsv row for a route the server no longer serves is stale",
           any("no longer served" in x for x in rev(hdr + "GET\t/v1/gone\tprobe\tp\n")), True)
    for what, txt in (("a tsv row with no reason", hdr + "GET\t/v1/stray\tprobe\t\n"), ("a duplicate tsv row", hdr + "GET\t/v1/stray\tprobe\ta\nGET\t/v1/stray\tprobe\tb\n"), ("a tsv row with a class that is not one", hdr + "GET\t/v1/stray\twhatever\ta\n"), ("a three-column tsv row (no class)", hdr + "GET\t/v1/stray\ta\n"),
                      ("a tsv row with a bad verb", hdr + "FETCH\t/v1/stray\tprobe\ta\n")):
        try:
            rev(txt)
            expect(f"reverse: {what} fails loudly", False, True)
        except RouteError:
            expect(f"reverse: {what} fails loudly", True, True)
    try:
        reverse_problems(Path(tempfile.mkdtemp()), rm, rl)
        expect("reverse: a missing tsv fails loudly", False, True)
    except RouteError:
        expect("reverse: a missing tsv fails loudly", True, True)
    for what, fn in (("an empty route list", lambda: served_uncalled(rm, [])), ("zero client routes", lambda: served_uncalled({"routes": {}}, rl))):
        try:
            fn()
            expect(f"reverse: {what} fails loudly", False, True)
        except RouteError:
            expect(f"reverse: {what} fails loudly", True, True)
    print("[OK] self-test: every planted defect went red, the clean case green" if ok else "[FAIL] self-test")
    return 0 if ok else 1


def _tmpfile(data: bytes) -> str:
    f = tempfile.NamedTemporaryFile(delete=False)
    f.write(data)
    f.close()
    return f.name


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--root", type=Path, default=REPO)
    ap.add_argument("--wheel-dir", help="site-packages or unpacked wheel holding ciris_server/routes.tsv (preferred)")
    ap.add_argument("--routes")
    ap.add_argument("--openapi")
    ap.add_argument("--binary")
    ap.add_argument("--edition", type=int, choices=(1, 2), default=2)
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--baseline", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args(argv)
    if a.self_test:
        return self_test()
    try:
        route_list, heuristic, source = load_source(a)
        import check_csd_routes as ccr  # the extraction is theirs; not re-implemented
        root = a.root.resolve()
        m = ccr.build(root)
        if m["errors"]:
            raise RouteError("check_csd_routes.build: " + "; ".join(m["errors"]))
        miss = missing_routes(m, route_list, root, a.edition)
    except RouteError as e:
        print(f"[FAIL] server routes: {e}")
        return 1
    if a.baseline:
        record_baseline(root, miss, a.edition, source)
        print(f"baseline re-recorded: {sum(1 for v in miss.values() if v['category'] != 'other-edition')} "
              f"missing route(s) for edition {a.edition} against {source}")
        return 0
    print(f"route source: {source}; {len(route_list)} route(s); heuristic: {str(heuristic).lower()}")
    rc = gate(miss, load_baseline(root), a.edition, heuristic, a.list)
    if a.edition == 2 and not heuristic:
        # the reverse direction needs an exact list (routes.tsv / openapi); a strings scan has no verbs to join on
        try:
            probs, rep = reverse_problems(root, m, route_list)
        except RouteError as e:
            print(f"[FAIL] server routes (reverse): {e}")
            return 1
        if a.list:
            for k in ("card_gap", "tsv", "unaccounted"):
                for item in rep[k]:
                    print(f"  [reverse:{k}] {' '.join(str(x) for x in item)}")
        for pr in probs:
            print(f"[FAIL] server routes (reverse): {pr}")
        print(f"[{'FAIL' if probs else 'OK'}] server routes (reverse): {len(rep['card_gap'])} served route(s) no client reaches are "
              f"an open gap on a card, {len(rep['tsv'])} are decided not the client's, {len(rep['unaccounted'])} are unaccounted")
        rc = rc or (1 if probs else 0)
    return rc


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
