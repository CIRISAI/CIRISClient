#!/usr/bin/env python3
"""Cards against the mesh's formal model: the states a card draws and the acts it offers.

    python3 packaging/check_csd_model.py                 # gate: every csd:model block agrees with the pin
    python3 packaging/check_csd_model.py --verify-pin    # every pinned file is byte for byte the pin's
    python3 packaging/check_csd_model.py --upstream      # is the pin CIRISConstitution's newest v1.0-rc* tag?
    python3 packaging/check_csd_model.py --vendor <sha>  # re-pin from a pushed CIRISConstitution commit
    python3 packaging/check_csd_model.py --self-test

WHY. The life of a mesh is modelled in CIRISConstitution (`formal/`, CC 4.5.13):
every object's states (`formal/STATE_TABLE.tsv`) and every transition, with
who may sign it, under which policy, and whether it needs a confirm
(`manifests/transitions.json`). A card that restates those by hand drifts:
the v62 audit (2026-11-21) found "2 of 3" on nine cards and four halt kinds
where the model has five. So a card CITES the model and this check holds it
to the pinned copy, both ways:

    ```yaml csd:model
    - var: root.halt
      states: 'not_halted latched_lone confirmed'
      code: client/shared/src/commonMain/kotlin/.../Accord.kt
      code.not_halted: 'val halted: Boolean'
    - act: 'accord:invoke:constitutional:{halt_id} attest'
      roles: 'holder'
      policy: 'mirror'
      confirm: 'true'
    ```

- `var` must be a variable of STATE_TABLE.tsv, and `states` must be EXACTLY its
  states: a card that leaves a modelled state out draws a world the model does
  not have, and one that adds a state invents one.
- `code` + `code.<state>`: for every modelled state, either a regex that
  matches in `code` (the client represents it) or a `csd:code_gaps` entry in
  the same card whose `model:` names `<var>.<state>`. A state the code cannot
  represent and nobody declared is the failure this exists to catch.
- `act` is `<family> <verb>` of transitions.json. `roles`, `policy` and
  `confirm`, when given, must equal the manifest's values. The card's "who
  signs" and "is it confirmed" are then the model's, not a retyping of it.

WHAT IS PINNED (`FILES`), all from ONE CIRISConstitution commit, each a byte copy that is never edited here:
the two model files under packaging/model/, and the namespace registry with its match vectors under client/ceg/
(the app's Dimensions.kt is generated from the registry, and MatchVectorReplayTest requires the vectors to be the
same commit's). `--verify-pin` fails on a one-byte difference in any of them. The CSD/5 registry
(packaging/csd5/ui_primitives.json) has its own pin and `check_csd5.py --vendor`; move both to the same commit.

ONE pinned file is not a copy (`DERIVED`): packaging/model/row_members.json, the members CC types for a row, which a
`csd:shows` row's `member:` is resolved against (CSD/5 section 3.5; check_csd_v3.py). CC states them in two files, the
envelope in manifests/signed_object_v2.cddl and each family's own in the `body` cell of manifests/family_model.json,
which is over 2 MB; `--vendor` reads both at the pinned commit and writes the names alone, with the sha256 of each
source inside. It is generated, never edited here, and `--verify-pin` holds its bytes like the others'.

DRIFT (`--upstream`, model-drift.yml) is "the pin is not CIRISConstitution's newest tag matching `v1.0-rc*`", `-preN`
tags included, newest by CREATION DATE: a version-string sort puts `v1.0-rc24` before `v1.0-rc24-pre1` and
`v1.0-rc10` before `v1.0-rc9`. The dates come from `git for-each-ref` over a throwaway fetch of the tags alone
(`creatordate`: the tagger's date of an annotated tag, the commit's date of a lightweight one), so it needs no token
and no API. It used to compare against the branch `rc22`, which froze, and read "behind" for a pin 486 commits ahead.

Re-pinning (`--vendor`) is how the model moves the cards: every claim that no
longer holds fails in the same commit as the new pin. Stdlib only (AGENTS.md);
the block grammar is the strict YAML subset csd:code_gaps uses.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_csd_code_gaps as code_gaps  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
CSD_DIR = Path("FSD/CSD")
MODEL_DIR = Path("packaging/model")
PIN = "PIN.tsv"
REPO = "CIRISAI/CIRISConstitution"
#: The tags the pin follows; drift is "the pin is not the newest of these by creation date".
TAG_GLOB = "v1.0-rc*"
CEG_DIR = Path("client/ceg")
#: What is pinned: name -> (its path in CIRISConstitution, the directory its byte copy lives in here).
FILES = {
    "STATE_TABLE.tsv": ("formal/STATE_TABLE.tsv", MODEL_DIR),
    "transitions.json": ("manifests/transitions.json", MODEL_DIR),
    "namespace_registry.json": ("manifests/namespace_registry.json", CEG_DIR),
    "namespace_match_vectors.json": ("manifests/namespace_match_vectors.json", CEG_DIR),
}
#: The one pinned file that is derived and not copied: the members CC types for a row (see the module docstring).
MEMBERS = "row_members.json"
MEMBER_SOURCES = ("manifests/signed_object_v2.cddl", "manifests/family_model.json")
FILES[MEMBERS] = (" + ".join(MEMBER_SOURCES), MODEL_DIR)
BLOCK_RE = re.compile(r"^```yaml csd:model[ \t]*\n(.*?)^```", re.S | re.M)
ENTRY = re.compile(r"^- (var|act):\s*(.+?)\s*$")
FIELD = re.compile(r"^  ([a-z_]+(?:\.[A-Za-z0-9_]+)?):\s*(.*?)\s*$")
VAR_KEYS = {"states", "code"}
ACT_KEYS = {"roles", "policy", "confirm"}


class ModelError(Exception):
    pass


def _unq(v: str) -> str:
    return code_gaps._unquote(v)


# ---- the pinned model -------------------------------------------------------

def load_model(root: Path) -> tuple[dict[str, list[str]], dict[tuple[str, str], dict]]:
    d = root / MODEL_DIR
    states: dict[str, list[str]] = {}
    lines = (d / "STATE_TABLE.tsv").read_text(encoding="utf-8").splitlines()
    head = lines[0].split("\t")
    if "variable" not in head or "state" not in head:
        raise ModelError("STATE_TABLE.tsv: no variable/state columns — the table's shape moved")
    vi, si = head.index("variable"), head.index("state")
    for ln in lines[1:]:
        c = ln.split("\t")
        if len(c) > max(vi, si) and c[vi] and not ln.startswith("#"):
            states.setdefault(c[vi], [])
            if c[si] not in states[c[vi]]:
                states[c[vi]].append(c[si])
    acts: dict[tuple[str, str], dict] = {}
    for fam in json.loads((d / "transitions.json").read_text(encoding="utf-8"))["rows"]:
        for t in fam.get("transitions", []):
            acts[(fam["family"], t["verb"])] = t
    if not states or not acts:
        raise ModelError(f"model parsed {len(states)} variables and {len(acts)} transitions — a broken parser, not an empty model")
    return states, acts


def read_pin(root: Path) -> dict:
    rows = [l.split("\t") for l in (root / MODEL_DIR / PIN).read_text().splitlines() if l and not l.startswith("#")]
    pin = {r[0]: r[1] for r in rows if r[0] in ("repo", "commit")}
    pin["files"] = {r[1]: r[2] for r in rows if r[0] == "file"}
    return pin


def verify_pin(root: Path) -> int:
    """Every pinned file is byte for byte what PIN.tsv says. A local edit of any of them is drift."""
    pin = read_pin(root)
    bad = 0
    for name, (_, where) in FILES.items():
        f = root / where / name
        if name not in pin["files"]:
            print(f"[FAIL] {MODEL_DIR / PIN} pins no `{name}`; re-vendor (--vendor <commit>)")
            bad += 1
            continue
        if not f.is_file():
            print(f"[FAIL] {where / name}: missing; it is pinned")
            bad += 1
            continue
        have = hashlib.sha256(f.read_bytes()).hexdigest()
        if pin["files"][name] != have:
            print(f"[FAIL] {where / name}: sha256 {have[:16]}… is not the pin's {pin['files'][name][:16]}…; "
                  f"it is {REPO}'s at {pin['commit'][:9]}, re-vendored and never edited here")
            bad += 1
    if bad:
        return 1
    print(f"[OK] model pin: {', '.join(FILES)} at {pin['repo']}@{pin['commit'][:9]}")
    return 0


def _fetch(ref: str, path: str) -> bytes:
    with urllib.request.urlopen(f"https://raw.githubusercontent.com/{REPO}/{ref}/{path}", timeout=60) as r:
        return r.read()


def derive_members(cddl: bytes, model: bytes) -> bytes:
    """packaging/model/row_members.json from CC's two files: the members every row's envelope carries (the block
    `attestation-envelope` of signed_object_v2.cddl) and those each family's own rule carries (the `body` cell of
    family_model.json), read as CC's tools/check_csd_cards.py reads them. A parse that finds next to nothing is a
    broken parser and fails; it is never written as an empty list."""
    block = re.search(r"^attestation-envelope = \{\n(.*?)^\}", cddl.decode("utf-8"), re.S | re.M)
    envelope = sorted(set(re.findall(r'^\s*\??\s*"([a-z_]+)":', block.group(1), re.M))) if block else []
    own: dict[str, list[str]] = {}
    for r in json.loads(model)["rows"]:
        v = (r.get("body") or {}).get("value")
        own[r["family"]] = sorted({m["member"] for m in v.get("members") or []}) if isinstance(v, dict) else []
    if len(envelope) < 5 or sum(bool(v) for v in own.values()) < 5:
        raise ModelError(f"the members parsed to {len(envelope)} of the envelope and "
                         f"{sum(bool(v) for v in own.values())} families with their own: a broken parser")
    doc = {
        "_meta": {
            "what": "The members CIRISConstitution types for a row: `envelope`, those every row carries, and "
                    "`families`, those each family's own rule carries. GENERATED by check_csd_model.py --vendor "
                    "from the sources below at the pinned commit. Do not edit.",
            "sources": {MEMBER_SOURCES[0]: hashlib.sha256(cddl).hexdigest(),
                        MEMBER_SOURCES[1]: hashlib.sha256(model).hexdigest()},
        },
        "envelope": envelope,
        "families": own,
    }
    return (json.dumps(doc, indent=1, sort_keys=True) + "\n").encode("utf-8")


def load_members(root: Path = ROOT) -> tuple[set[str], dict[str, set[str]]]:
    """(the members every row's envelope carries, family -> the members its own rule carries), from the pinned file."""
    doc = json.loads((root / MODEL_DIR / MEMBERS).read_text(encoding="utf-8"))
    envelope, own = set(doc.get("envelope") or []), {f: set(v) for f, v in (doc.get("families") or {}).items()}
    if len(envelope) < 5 or sum(bool(v) for v in own.values()) < 5:
        raise ModelError(f"{MODEL_DIR / MEMBERS}: {len(envelope)} members of the envelope and "
                         f"{sum(bool(v) for v in own.values())} families with their own; re-vendor (--vendor <commit>)")
    return envelope, own


def vendor(root: Path, commit: str) -> int:
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        print("[FAIL] --vendor takes a full 40-hex commit of a PUSHED CIRISConstitution branch")
        return 1
    rows = [f"repo\t{REPO}", f"commit\t{commit}"]
    bodies = {name: _fetch(commit, path) for name, (path, _) in FILES.items() if name != MEMBERS}   # all or nothing
    bodies[MEMBERS] = derive_members(*(_fetch(commit, path) for path in MEMBER_SOURCES))
    for name, (path, where) in FILES.items():
        (root / where / name).write_bytes(bodies[name])
        rows.append(f"file\t{name}\t{hashlib.sha256(bodies[name]).hexdigest()}\t{path}")
    (root / MODEL_DIR / PIN).write_text("# GENERATED by check_csd_model.py --vendor. Do not edit.\n" + "\n".join(rows) + "\n")
    print(f"vendored {REPO}@{commit[:9]}; now run the gate and fix every card it names in this commit.\n"
          f"If {CEG_DIR}/ moved: python3 client/tools/gen_dimension_table.py --write, move every card's\n"
          f"`registry_sha256:` and client/ceg/README.md to the new registry, and re-record the vendoring digest\n"
          f"(python3 packaging/check_vendoring.py --print), in the same commit.")
    return 0


# ---- drift: is the pin the newest tag? ---------------------------------------

def parse_tags(listing: str) -> list[tuple[str, int, str]]:
    """(tag, creation time, the commit it names) per line of
    `git for-each-ref --format='%(refname:short)%09%(creatordate:unix)%09%(objectname)%09%(*objectname)'`.
    An annotated tag's commit is the peeled object (the fourth field); a lightweight tag's is the object itself."""
    out = []
    for ln in listing.splitlines():
        if not ln.strip():
            continue
        c = ln.split("\t")
        if len(c) != 4 or not c[1].isdigit() or not re.fullmatch(r"[0-9a-f]{40}", c[3] or c[2]):
            raise ModelError(f"a tag line that is not `name<TAB>date<TAB>object<TAB>peeled`: {ln!r}")
        out.append((c[0], int(c[1]), c[3] or c[2]))
    return out


def list_tags(repo: str = REPO, glob: str = TAG_GLOB) -> list[tuple[str, int, str]]:
    """The repository's tags matching `glob`, with their creation dates, from a throwaway fetch of the tags alone
    (one commit each, no trees). No token: the repository is public, and this asks git, not the API."""
    with tempfile.TemporaryDirectory() as d:
        def git(*args: str) -> str:
            r = subprocess.run(["git", "-C", d, *args], capture_output=True, text=True, timeout=300)
            if r.returncode != 0:
                raise ModelError(f"git {' '.join(args[:2])} failed: {r.stderr.strip()[-300:]}")
            return r.stdout
        git("init", "-q", "--bare")
        git("fetch", "-q", "--depth", "1", "--filter=tree:0", "--no-tags", f"https://github.com/{repo}",
            f"refs/tags/{glob}:refs/tags/{glob}")
        tags = parse_tags(git("for-each-ref", "refs/tags",
                              "--format=%(refname:short)%09%(creatordate:unix)%09%(objectname)%09%(*objectname)"))
    if not tags:
        raise ModelError(f"{repo} has no tag matching {glob}: a broken listing, not an empty repository")
    return tags


def drift(pin_commit: str, tags: list[tuple[str, int, str]], glob: str = TAG_GLOB) -> tuple[int, str]:
    """(0, why) when the pinned commit is the one the newest tag names; (1, why) otherwise. Newest is by creation
    date, never by name; two tags created in the same second are ordered by name, only to be deterministic."""
    if not tags:
        raise ModelError(f"no tag matching {glob} to compare the pin with")
    day = lambda ts: time.strftime("%Y-%m-%d %H:%M UTC", time.gmtime(ts))
    name, when, commit = max(tags, key=lambda t: (t[1], t[0]))
    mine = sorted((t for t in tags if t[2] == pin_commit), key=lambda t: (t[1], t[0]))
    pinned = (f"{pin_commit[:9]}, tag {' = '.join(t[0] for t in mine)}, created {day(mine[-1][1])}" if mine
              else f"{pin_commit[:9]}, which no {glob} tag names")
    if commit == pin_commit:
        return 0, f"[OK] the model pin ({pinned}) is {REPO}'s newest {glob} tag, of {len(tags)}"
    return 1, (f"[FAIL] the model pin ({pinned}) is not {REPO}'s newest {glob} tag: that is {name} "
               f"({commit[:9]}, created {day(when)}). Re-pin with --vendor {commit} and fix the cards it names.")


def upstream(root: Path) -> int:
    rc, why = drift(read_pin(root)["commit"], list_tags())
    print(why)
    return rc


# ---- the cards --------------------------------------------------------------

def parse_card(text: str, name: str) -> list[dict]:
    out: list[dict] = []
    blocks = BLOCK_RE.findall(text)
    if "csd:model" in text and not blocks:
        raise ModelError(f"{name}: mentions a csd:model fence but none parses")
    for body in blocks:
        cur = None
        for ln, line in enumerate(body.splitlines(), 1):
            if not line.strip() or line.lstrip().startswith("#"):
                continue
            m = ENTRY.match(line)
            if m:
                cur = {"_kind": m.group(1), "_id": _unq(m.group(2))}
                out.append(cur)
                continue
            f = FIELD.match(line)
            if not f or cur is None:
                raise ModelError(f"{name}: csd:model line {ln} is not `- var|act: …` or `  key: value`: {line!r}")
            k = f.group(1)
            allowed = VAR_KEYS if cur["_kind"] == "var" else ACT_KEYS
            if k not in allowed and not (cur["_kind"] == "var" and k.startswith("code.")):
                raise ModelError(f"{name}: {cur['_kind']} {cur['_id']!r}: unknown key {k!r}")
            if k in cur:
                raise ModelError(f"{name}: {cur['_kind']} {cur['_id']!r}: {k} twice")
            cur[k] = _unq(f.group(2))
        if not out:
            raise ModelError(f"{name}: an empty csd:model block")
    return out


def check_card(root: Path, name: str, text: str, states: dict, acts: dict) -> list[str]:
    p: list[str] = []
    entries = parse_card(text, name)
    if not entries:
        return p
    declared = {a for g in code_gaps.parse_card(text, name) for a in g.get("model", "").split()}
    for e in entries:
        if e["_kind"] == "var":
            v = e["_id"]
            if v not in states:
                p.append(f"{name}: var {v!r} is not in the model's STATE_TABLE")
                continue
            want = states[v]
            have = e.get("states", "").split()
            if set(have) != set(want):
                miss, extra = [s for s in want if s not in have], [s for s in have if s not in want]
                p.append(f"{name}: {v} draws {have}; the model's states are {want}"
                         + (f" — missing {miss}" if miss else "") + (f" — not in the model {extra}" if extra else ""))
            if "code" in e:
                files = [f for f in sorted(root.glob(e["code"])) if f.is_file()]
                if not files:
                    p.append(f"{name}: {v}: code {e['code']!r} matches no file")
                    continue
                src = "\n".join(f.read_text(encoding="utf-8", errors="replace") for f in files)
                for s in want:
                    rx = e.get(f"code.{s}")
                    ok = False
                    if rx:
                        try:
                            ok = re.search(rx, src, re.M) is not None
                        except re.error as err:
                            p.append(f"{name}: {v}.{s}: bad regex {rx!r}: {err}")
                            continue
                    if ok and f"{v}.{s}" in declared:
                        p.append(f"{name}: {v}.{s} is represented in code ({rx!r}) but a code gap still declares it — delete the gap")
                    elif not ok and f"{v}.{s}" not in declared:
                        why = f"code.{s} {rx!r} no longer matches" if rx else f"no code.{s}"
                        p.append(f"{name}: model state {v}.{s} has no representation in {e['code']} ({why}) "
                                 f"and no csd:code_gaps entry with model: {v}.{s}")
        else:
            parts = e["_id"].rsplit(" ", 1)
            if len(parts) != 2 or tuple(parts) not in acts:
                p.append(f"{name}: act {e['_id']!r} is not a (family, verb) of the model's transitions")
                continue
            t = acts[tuple(parts)]
            if "roles" in e and set(e["roles"].split()) != set(t["roles"]["value"]):
                p.append(f"{name}: act {e['_id']!r} says roles {e['roles'].split()}; the model says {t['roles']['value']}")
            if "policy" in e and e["policy"] != t["policy"]["value"]["policy"]:
                p.append(f"{name}: act {e['_id']!r} says policy {e['policy']!r}; the model says {t['policy']['value']['policy']!r}")
            if "confirm" in e and (e["confirm"] == "true") != bool(t["confirm"]["value"]):
                p.append(f"{name}: act {e['_id']!r} says confirm {e['confirm']}; the model says {t['confirm']['value']}")
    return p


def check(root: Path) -> int:
    try:
        states, acts = load_model(root)
        problems, n_cards, n = [], 0, 0
        for f in sorted((root / CSD_DIR).glob("CSD-*.md")):
            text = f.read_text(encoding="utf-8")
            entries = parse_card(text, f.name)
            if entries:
                n_cards += 1
                n += len(entries)
                problems += check_card(root, f.name, text, states, acts)
    except (ModelError, code_gaps.GapError) as err:
        print(f"[FAIL] csd:model: {err}")
        return 1
    for x in problems:
        print(f"[FAIL] {x}")
    if problems:
        print(f"[FAIL] csd:model: {len(problems)} disagreement(s) with the pinned model")
        return 1
    print(f"[OK] csd:model: {n} citation(s) on {n_cards} card(s) agree with the pinned model "
          f"({len(states)} variables, {len(acts)} transitions)")
    return 0


def self_test() -> int:
    def tree(model: str, gaps: str = "", code: str = "val halted: Boolean\n") -> Path:
        d = Path(tempfile.mkdtemp())
        (d / CSD_DIR).mkdir(parents=True)
        (d / MODEL_DIR).mkdir(parents=True)
        (d / "src").mkdir()
        (d / "src/A.kt").write_text(code)
        (d / MODEL_DIR / "STATE_TABLE.tsv").write_text(
            "plane\tentity\tvariable\tstate\n" + "".join(f"root\taccord\troot.halt\t{s}\n" for s in ("not_halted", "latched_lone", "confirmed")))
        (d / MODEL_DIR / "transitions.json").write_text(json.dumps({"rows": [{"family": "accord:x", "transitions": [
            {"verb": "attest", "roles": {"value": ["holder"]}, "policy": {"value": {"policy": "mirror"}}, "confirm": {"value": True}}]}]}))
        (d / CSD_DIR / "CSD-001-x.md").write_text(
            "# CSD-001 — X\n\n" + (f"```yaml csd:model\n{model}```\n" if model else "")
            + (f"```yaml csd:code_gaps\n{gaps}```\n" if gaps else ""))
        return d

    var = ("- var: root.halt\n  states: 'not_halted latched_lone confirmed'\n  code: src/*.kt\n"
           "  code.not_halted: 'val halted'\n")
    gap = lambda s: (f"- id: g{s}\n  card: 'c'\n  code: 'k'\n  where: src/*.kt\n  open_until: 'NEVER'\n  model: root.halt.{s}\n")
    clean_var = var
    clean_gaps = gap("latched_lone") + gap("confirmed")
    act = "- act: 'accord:x attest'\n  roles: 'holder'\n  policy: 'mirror'\n  confirm: 'true'\n"
    plants = {
        "a card missing a modelled state": tree(var.replace(" confirmed'", "'"), clean_gaps),
        "a card inventing a state": tree(var.replace("confirmed'", "confirmed lapsed'"), clean_gaps),
        "a var the model lacks": tree("- var: root.nope\n  states: 'a'\n"),
        "a state with no code and no gap": tree(clean_var, gap("latched_lone")),
        "a gap declared for a state the code has": tree(clean_var, clean_gaps + gap("not_halted").replace("gnot_halted", "gx")),
        "code that no longer matches": tree(clean_var, clean_gaps, code="val other = 1\n"),
        "an act the model lacks": tree("- act: 'accord:y attest'\n"),
        "wrong roles": tree(act.replace("'holder'", "'owner'")),
        "wrong policy": tree(act.replace("'mirror'", "'selfAct'")),
        "wrong confirm": tree(act.replace("'true'", "'false'")),
        "an unknown key": tree(act + "  note: 'x'\n"),
        "an empty block": tree(" \n"),
    }
    ok = check(tree(clean_var + act, clean_gaps)) == 0 and check(tree("")) == 0
    if not ok:
        print("[self-test FAIL] a clean tree did not pass")
    for what, d in plants.items():
        rc = check(d)
        print(f"[self-test] {what}: {'red, as it must be' if rc else 'GREEN — the check missed it'}")
        ok &= rc != 0
    ok &= _self_test_pin() & _self_test_drift()
    print("[OK] self-test: every planted defect went red" if ok else "[FAIL] self-test")
    return 0 if ok else 1


def _self_test_pin() -> bool:
    """A pinned tree is green; one changed byte in ANY pinned file is red, and so is a missing file or pin row."""
    import contextlib
    import io

    def pinned_tree() -> Path:
        d = Path(tempfile.mkdtemp())
        rows = [f"repo\t{REPO}", "commit\t" + "a" * 40]
        for name, (path, where) in FILES.items():
            (d / where).mkdir(parents=True, exist_ok=True)
            body = f"{name}: the pinned bytes\n".encode()
            (d / where / name).write_bytes(body)
            rows.append(f"file\t{name}\t{hashlib.sha256(body).hexdigest()}\t{path}")
        (d / MODEL_DIR / PIN).write_text("\n".join(rows) + "\n")
        return d

    def rc(d: Path) -> int:
        with contextlib.redirect_stdout(io.StringIO()):
            return verify_pin(d)

    ok = rc(pinned_tree()) == 0
    if not ok:
        print("[self-test FAIL] a pinned tree did not verify")
    for name, (_, where) in FILES.items():
        d = pinned_tree()
        f = d / where / name
        b = bytearray(f.read_bytes())
        b[0] ^= 1
        f.write_bytes(bytes(b))
        red = rc(d) != 0
        print(f"[self-test] one byte changed in {where / name}: {'red, as it must be' if red else 'GREEN — the check missed it'}")
        ok &= red
    d = pinned_tree()
    (d / CEG_DIR / "namespace_registry.json").unlink()
    gone = rc(d) != 0
    d = pinned_tree()
    pin = d / MODEL_DIR / PIN
    pin.write_text("".join(l + "\n" for l in pin.read_text().splitlines() if "namespace_registry.json" not in l))
    unpinned = rc(d) != 0
    print(f"[self-test] a pinned file missing: {'red, as it must be' if gone else 'GREEN — the check missed it'}")
    print(f"[self-test] a file with no pin row: {'red, as it must be' if unpinned else 'GREEN — the check missed it'}")
    return ok and gone and unpinned


def _self_test_drift() -> bool:
    """Newest is by creation date: `v1.0-rc24-pre1` sorts after `v1.0-rc24` as a string and is older."""
    pre, rc24, rc23 = "1" * 40, "2" * 40, "3" * 40
    before = [("v1.0-rc23", 100, rc23), ("v1.0-rc24-pre1", 200, pre)]
    after = before + [("v1.0-rc24", 300, rc24)]
    cases = {
        "the pin is the newest tag (a -pre tag)": drift(pre, before)[0] == 0,
        "a later tag that sorts BEFORE the pin's by name": drift(pre, after)[0] == 1 and "v1.0-rc24 (" in drift(pre, after)[1],
        "the pin is that later tag": drift(rc24, after)[0] == 0,
        "a pin no tag names": drift("4" * 40, after)[0] == 1,
    }
    for what, good in cases.items():
        print(f"[self-test] drift, {what}: {'as it must be' if good else 'WRONG'}")
    return all(cases.values())


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--verify-pin", action="store_true")
    ap.add_argument("--upstream", action="store_true")
    ap.add_argument("--vendor", metavar="COMMIT")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    if a.vendor:
        return vendor(ROOT, a.vendor)
    if a.verify_pin:
        return verify_pin(ROOT)
    if a.upstream:
        return upstream(ROOT)
    return check(ROOT)


if __name__ == "__main__":
    sys.exit(main())
