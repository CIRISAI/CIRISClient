#!/usr/bin/env python3
"""The steps of a client release that a script does better than a hand. The order they are used in: docs/release-drill.md.

    regen [--server-src DIR] [--csd5]       every generated file and the vendoring digest, in their one right order
    pin TAG --facts F [--sha SHA]           pin a CIRISServer tag: row, localization lists, generated files, checks
    version X.Y.Z NODE --facts F            VERSION, the web extra's pin, the new row of compat/matrix.json
    tests                                   the test files build.yml's `checks` job runs, plus the card runner's
    room                                    how much of PyPI's 10 GiB the project uses
    merge-tag PR X.Y.Z --onto SHA [--yes]   merge a green release PR and tag the merge commit
    watch RUN                               follow a publish run; rerun a leg only when GitHub gave it no machine
    preview X.Y.Z RUN [--yes]               the run's finished files on prerelease `preview-X.Y.Z`; only ever adds
    published X.Y.Z RUN                     PyPI holds the run's own wheels, byte for byte, and all of them

Nothing here commits, cancels a run, replaces a published file or force-pushes. `merge-tag` and `preview` print
what they would do until they are given --yes. Stdlib only; `gh` must be signed in. After a STOP in `pin` or
`version`, `git restore .` and start that step again.

What a person has to say goes in a JSON file, not in this script:
    pin      {"row": "what this server changes for the client, one line, a full stop at its end",
              "divergence": {"some.id": "why the bundle says it differently from the server's source"},
              "unlocalized_add": ["ids.no_screen_draws"], "unlocalized_remove": ["ids.that_are_gone"]}
    version  {"capabilities_added": [], "capabilities_note": "what changed", "notes": "what ran against what, and
              what did not", "node_min_reason": "only if it changed"}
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

ROOT = Path(__file__).resolve().parents[1]
REPO, SERVER = "CIRISAI/CIRISClient", "CIRISAI/CIRISServer"
GUARD = "client/tools/check_localization_sync.py"
DIVERGENCE = "client/tools/server_text_divergence.tsv"
VENDORING = "client/VENDORING.md"
PIN_ROW = re.compile(r"^\| `CIRISAI/CIRISServer` \| `(v[\d.]+)` \(`([0-9a-f]{40})`\) \| .* \|$", re.M)
#: PyPI's limit for one project: 10 GiB, not 10 GB.
PYPI_LIMIT = 10 * 1024 ** 3
#: What a release puts on PyPI (publish.yml's artifacts), by the end of the file name.
WHEELS = ("manylinux_2_17_x86_64.whl", "win_amd64.whl", "macosx_10_9_x86_64.whl", "macosx_11_0_arm64.whl")
NO_MACHINE = "not acquired by Runner"


class Stop(Exception):
    """A step that must not go on. The message is for the person at the keyboard."""


def run(*cmd: object, cwd: Path = ROOT, check: bool = True) -> str:
    r = subprocess.run([str(c) for c in cmd], cwd=cwd, capture_output=True, text=True)
    if check and r.returncode:
        raise Stop(f"{' '.join(map(str, cmd))[:200]} -> exit {r.returncode}\n{(r.stdout + r.stderr)[-2000:]}")
    return r.stdout


def py(*args: object) -> str:
    return run(sys.executable, *args)


def gh(*args: object) -> str:
    return run("gh", *args)


def replace_once(text: str, old: str, new: str, where: str) -> str:
    if text.count(old) != 1:
        raise Stop(f"{where}: {old[:80]!r} is there {text.count(old)} times, not once")
    return text.replace(old, new)


def edit(path: str, old: str, new: str) -> None:
    p = ROOT / path
    p.write_text(replace_once(p.read_text(encoding="utf-8"), old, new, path), encoding="utf-8")


def checks(*commands: tuple) -> None:
    for c in commands:
        out = py(*c).strip().splitlines()
        print("ok  ", " ".join(map(str, c))[:90], "|", (out or [""])[-1][:110])


def facts(path: str, needs: tuple[str, ...]) -> dict:
    d = json.loads(Path(path).read_text(encoding="utf-8"))
    missing = [k for k in needs if k not in d]
    if missing:
        raise Stop(f"{path} lacks {missing}; the top of this script shows the file")
    return d


# ── generated files ───────────────────────────────────────────────────────────
def server_source(sha: str) -> Path:
    """CIRISServer at `sha`, fetched once into the temp directory."""
    src = Path(tempfile.gettempdir()) / f"ciris-server-src-{sha[:12]}"
    if not (src / ".git").exists():
        src.mkdir(parents=True, exist_ok=True)
        run("git", "init", "-q", cwd=src)
        run("git", "remote", "add", "origin", f"https://github.com/{SERVER}", cwd=src)
    run("git", "fetch", "-q", "--depth", "1", "origin", sha, cwd=src)
    run("git", "checkout", "-q", "--detach", "FETCH_HEAD", cwd=src)
    return src


def regen(src: Path | None = None, csd5: bool = False) -> None:
    """Inventory, then the digest (it reads git's index, so stage first), then what reads the cards."""
    src = src or server_source(py("packaging/check_vendoring.py", "--merged-ref", "CIRISServer").strip())
    py("packaging/gen_string_inventory.py", "--server-src", src)
    if csd5:                                                       # several minutes; only when a card changed
        py("packaging/check_csd5.py", "--write-tla")
        py("packaging/check_csd5.py", "--cases", "packaging/csd5/cases.json")
    run("git", "add", "-A", "client")
    digest = re.findall(r"\b[0-9a-f]{64}\b", py("packaging/check_vendoring.py", "--print"))[-1]
    p = ROOT / VENDORING
    text, n = re.subn(r"(\*\*state digest:\*\* `)[0-9a-f]{64}", rf"\g<1>{digest}", p.read_text(encoding="utf-8"))
    if n != 1:
        raise Stop(f"{VENDORING} has {n} state digests")
    p.write_text(text, encoding="utf-8")
    py("packaging/gen_csd_roster.py")
    py("packaging/gen_status_page.py")
    run("git", "add", "-A")
    checks(("packaging/check_vendoring.py",), ("packaging/gen_string_inventory.py", "--server-src", src, "--check"),
           ("packaging/gen_csd_roster.py", "--check"), ("packaging/gen_status_page.py", "--check"))


# ── the server pin ────────────────────────────────────────────────────────────
def tag_facts(tag: str) -> tuple[str, str, str]:
    """(commit, short tag object, day) of an upstream tag, annotated or not. By git, not by GitHub's API: a cloud
    session may read the server's repository and not ask the API about it."""
    with tempfile.TemporaryDirectory() as t:
        run("git", "init", "-q", cwd=Path(t))
        run("git", "fetch", "-q", "--depth", "1", f"https://github.com/{SERVER}", f"refs/tags/{tag}:refs/tags/{tag}", cwd=Path(t))
        ask = lambda *a: run("git", *a, cwd=Path(t)).strip()
        named = ask("rev-parse", f"refs/tags/{tag}")
        day = ask("for-each-ref", "--format=%(creatordate:format:%Y-%m-%d)", f"refs/tags/{tag}")
        return ask("rev-parse", f"refs/tags/{tag}^{{commit}}"), named[:8], day


def dependency(cargo: str, name: str) -> str:
    m = re.search(rf'^{name}\s*=\s*\{{[^}}\n]*?(?:tag = "([^"]+)"|rev = "([0-9a-f]+)")', cargo, re.M)
    if not m:
        raise Stop(f"the server's Cargo.toml does not pin {name} in a known form")
    if not m.group(1):
        print(f"NOTE {name} is pinned by a revision, not by a tag: is this a release?")
    return m.group(1) or m.group(2)[:8]


def divergence_rows(declared: dict[str, tuple[str, str]], now: dict[str, str],
                    reasons: dict[str, str]) -> tuple[list[str], list[str]]:
    """(rows, notes). A sentence the bundle says differently from the server needs a reason somebody gave."""
    unknown = sorted(set(now) - set(declared) - set(reasons))
    if unknown:
        raise Stop("the bundle says these differently from the server and no reason is given: " + ", ".join(unknown))
    rows, notes = [], []
    for i in sorted(now):
        if i in declared and declared[i][0] != now[i] and i not in reasons:
            notes.append(f"NOTE {i}: the server's text changed since it was declared; read it again")
        rows.append("\t".join((i, now[i], reasons.get(i) or declared[i][1])))
    notes += [f"gone: {i}" for i in sorted(set(declared) - set(now))]
    return rows, notes


def pin(tag: str, facts_file: str, sha_wanted: str | None) -> None:
    f = facts(facts_file, ("row", "divergence", "unlocalized_add", "unlocalized_remove"))
    sha, tag_object, day = tag_facts(tag)
    if sha_wanted and not sha.startswith(sha_wanted):
        raise Stop(f"{tag} names {sha}, you were told {sha_wanted}")
    src = server_source(sha)
    cargo = (src / "Cargo.toml").read_text(encoding="utf-8")
    if f'version = "{tag.removeprefix("v")}"' not in cargo:
        raise Stop(f"the server's Cargo.toml at {sha[:8]} is not version {tag}")
    wants = re.search(r'"ciris-client(>=[^"]+)"', (src / "pyproject.toml").read_text(encoding="utf-8"))
    old = PIN_ROW.search((ROOT / VENDORING).read_text(encoding="utf-8"))
    if not old or not wants:
        raise Stop("VENDORING.md's CIRISServer row or the server's ciris-client range is not in the known form")
    print(f"pin {old.group(1)} -> {tag} {sha}; the server's package takes ciris-client {wants.group(1)}")
    lines = (ROOT / DIVERGENCE).read_text(encoding="utf-8").splitlines()
    head = [x for x in lines if x.startswith(("#", "id\t"))]
    declared = {c[0]: (c[1], c[2]) for c in (x.split("\t") for x in lines if x and x not in head)}
    now = dict(x.split("\t")[:2] for x in py(GUARD, "--server-src", src, "--print-divergence").splitlines() if "\t" in x)
    rows, notes = divergence_rows(declared, now, f["divergence"])
    print("\n".join(notes))
    edit("testing/gate/harness_runs/demo_variant_ab.yaml", f"server_version={old.group(1)}", f"server_version={tag}")
    (ROOT / DIVERGENCE).write_text("\n".join(head + rows) + "\n", encoding="utf-8")
    for i in f["unlocalized_remove"]:
        edit(GUARD, f'"{i}", ', "")
    if f["unlocalized_add"]:                                       # ids no screen draws
        edit(GUARD, "KNOWN_UNLOCALIZED: Tuple[str, ...] = (\n", "KNOWN_UNLOCALIZED: Tuple[str, ...] = (\n    "
             + " ".join(f'"{i}",' for i in f["unlocalized_add"]) + "\n")
    emitted = re.search(r"server-id-coverage\s*: 0 findings over (\d+) emitted", py(GUARD, "--server-src", src, "--strict"))
    if not emitted:
        raise Stop("the localization guard did not say how many ids it read")
    pins = ", ".join(f"{n} {dependency(cargo, 'ciris-' + c)}" for n, c in
                     (("edge", "edge"), ("persist", "persist"), ("verify", "verify-core")))
    text = (f"`{tag}` (tagged {day}, tag object {tag_object}: {pins}; {f['row'].strip()} {emitted.group(1)} emitted ids. "
            f"Its package requires ciris-client {wants.group(1)}.)")
    if "\n" in text or "|" in text:
        raise Stop("the row's text must be one line without `|`")
    edit(VENDORING, old.group(0), f"| `{SERVER}` | `{tag}` (`{sha}`) | {text} | {day} |")
    regen(src)
    checks((GUARD, "--server-src", src, "--strict"), (GUARD, "--self-test", "--server-src", src),
           ("compat/validate.py",), ("packaging/check_pins.py",), ("packaging/check_english_fragments.py",))
    print(f"READY to commit. Then the gates against it:  bash packaging/gates.sh {src}")


# ── the release commit ────────────────────────────────────────────────────────
def later(new: str, old: str) -> bool:
    return tuple(map(int, new.split("."))) > tuple(map(int, old.split(".")))


def matrix_row(last: dict, version: str, node: str, f: dict, languages: int, keys: int) -> dict:
    row = json.loads(json.dumps(last))
    row.update(client_version=version, node_max_tested=node, published=None,
               locale_bundle={"languages": languages, "keys": keys})
    row["capabilities"] += [c for c in f["capabilities_added"] if c not in row["capabilities"]]
    for k in ("node_min_reason", "capabilities_note", "notes"):
        row[k] = f.get(k, last[k])
    return row


def version(new: str, node: str, facts_file: str) -> None:
    f = facts(facts_file, ("capabilities_added", "capabilities_note", "notes"))
    old = (ROOT / "VERSION").read_text(encoding="utf-8").strip()
    if not re.fullmatch(r"\d+\.\d+\.\d+", new) or not later(new, old):
        raise Stop(f"{new} is not after {old}")
    path = ROOT / "compat/matrix.json"
    raw = path.read_text(encoding="utf-8")
    d = json.loads(raw)
    as_is = [a for a in (True, False) if json.dumps(d, ensure_ascii=a, indent=2) + "\n" == raw]
    if not as_is or d["rows"][-1]["client_version"] != old:
        raise Stop(f"compat/matrix.json is not in the form this writes, or its last row is not {old}")
    size = re.search(r"\((\d+) keys, (\d+) languages", run(sys.executable, GUARD, check=False))
    if not size:
        raise Stop("the localization guard did not say how many keys and languages there are")
    d["rows"].append(matrix_row(d["rows"][-1], new, node, f, int(size.group(2)), int(size.group(1))))
    edit("pyproject.toml", f'web = ["ciris-client-wasm=={old}"]', f'web = ["ciris-client-wasm=={new}"]')
    (ROOT / "VERSION").write_text(new + "\n", encoding="utf-8")
    path.write_text(json.dumps(d, ensure_ascii=as_is[0], indent=2) + "\n", encoding="utf-8")
    checks(("compat/validate.py",), ("packaging/check_pins.py",), ("packaging/check_vendoring.py",),
           ("packaging/gen_status_page.py", "--check"), ("packaging/gen_csd_roster.py", "--check"))
    print("READY to commit. XCFramework key:", py("packaging/xcframework_key.py").split()[-1])


def ci_test_files(workflow: str) -> list[str]:
    """The files of the `checks` job's long pytest line: a list of its own here would drift."""
    m = re.search(r"python3 -m pytest (testing/test_driver_rules\.py.*?) -q$", workflow, re.M | re.S)
    files = re.findall(r"testing/test_\w+\.py", m.group(1)) if m else []
    if len(files) < 10:
        raise Stop("build.yml's pytest line is not where it was")
    return files


def tests() -> int:
    files = ci_test_files((ROOT / ".github/workflows/build.yml").read_text(encoding="utf-8"))
    return subprocess.run([sys.executable, "-m", "pytest", "-q", *files, "testing/test_card_runner.py"], cwd=ROOT).returncode


# ── PyPI ──────────────────────────────────────────────────────────────────────
def pypi(project: str, ver: str | None = None) -> dict:
    url = f"https://pypi.org/pypi/{project}/" + (f"{ver}/json" if ver else "json")
    with urllib.request.urlopen(urllib.request.Request(url, headers={"Cache-Control": "no-cache"}), timeout=60) as r:
        return json.load(r)


def room() -> None:
    for project in ("ciris-client", "ciris-client-wasm"):
        releases = pypi(project)["releases"]
        used = sum(u["size"] for files in releases.values() for u in files)
        last = max((v for v in releases if re.fullmatch(r"[\d.]+", v)), key=lambda v: tuple(map(int, v.split("."))))
        need = sum(u["size"] for u in releases[last])
        print(f"{project}: {used / 1024**3:.2f} of 10 GiB; {last} took {need / 1024**2:.0f} MiB")
        if used + need > PYPI_LIMIT:
            raise Stop(f"{project} has no room for another release of that size")


def run_files(run_id: str, ver: str, into: Path) -> dict[str, Path]:
    """The publish run's own files by name. Every one must name the version."""
    api = f"repos/{REPO}/actions/runs/{run_id}"
    r = json.loads(gh("api", api))
    if (r["path"], r["event"], r["head_branch"]) != (".github/workflows/publish.yml", "push", f"v{ver}"):
        raise Stop(f"run {run_id} is not v{ver}'s publish run")
    found: dict[str, Path] = {}
    names = gh("api", f"{api}/artifacts", "--paginate", "-q", ".artifacts[].name").split()
    for a in sorted({n for n in names if n.startswith(("dist-", "mobile-"))}):
        gh("run", "download", run_id, "-R", REPO, "-n", a, "-D", into / a)
        for p in (p for p in (into / a).rglob("*") if p.is_file()):
            if ver not in p.name:
                raise Stop(f"{a} holds {p.name}, which does not name {ver}")
            found[p.name] = p
    return found


def digest_of(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        while block := f.read(1 << 20):
            h.update(block)
    return h.hexdigest()


def wheels_missing(names: set[str], ver: str) -> list[str]:
    want = [f"ciris_client-{ver}-py3-none-{w}" for w in WHEELS]
    want += [f"ciris_client-{ver}-py3-none-any.whl", f"ciris_client_wasm-{ver}-py3-none-any.whl"]
    return [w for w in want if w not in names]


def published(ver: str, run_id: str) -> None:
    have = {u["filename"]: u["digests"]["sha256"] for p in ("ciris-client", "ciris-client-wasm") for u in pypi(p, ver)["urls"]}
    with tempfile.TemporaryDirectory() as t:
        built = {n: digest_of(p) for n, p in run_files(run_id, ver, Path(t)).items() if n.endswith(".whl")}
    for n in sorted(set(built) | set(have)):
        print("ok   " if have.get(n) == built.get(n) else "WRONG", n)
    missing = wheels_missing(set(have), ver)
    if missing or have != built:
        raise Stop(f"PyPI is not complete or not this run's bytes; missing: {missing or 'none'}")
    print(f"PyPI holds all {len(have)} wheels of {ver}, byte for byte")


# ── merge, tag, watch, preview ────────────────────────────────────────────────
def merge_tag(pr: str, ver: str, onto: str, yes: bool) -> None:
    p = json.loads(gh("pr", "view", pr, "-R", REPO, "--json", "state,headRefOid,mergeable,statusCheckRollup"))
    head = p["headRefOid"]
    bad = [f"{c.get('name')}: {c.get('status')}/{c.get('conclusion')}" for c in p["statusCheckRollup"]
           if c.get("conclusion", "SUCCESS") not in ("SUCCESS", "SKIPPED", "NEUTRAL")]
    if p["state"] != "OPEN" or p["mergeable"] != "MERGEABLE" or bad:
        raise Stop(f"#{pr} is {p['state']}, {p['mergeable']}; not green: {bad or 'none'}")
    run("git", "fetch", "-q", "origin")
    main = run("git", "rev-parse", "origin/main").strip()
    if not main.startswith(onto):
        raise Stop(f"main is at {main[:8]}, not at {onto}: what came in was not in the checks")
    if run("git", "show", f"{head}:VERSION").strip() != ver:
        raise Stop(f"VERSION at {head[:8]} is not {ver}")
    if run("git", "ls-remote", "origin", f"refs/tags/v{ver}").strip():
        raise Stop(f"v{ver} exists")
    print(f"#{pr} at {head[:8]} is green on main {main[:8]}; merge it, then tag v{ver}")
    if not yes:
        return print("nothing done: add --yes")
    gh("pr", "merge", pr, "-R", REPO, "--merge", "--match-head-commit", head)
    time.sleep(5)
    run("git", "fetch", "-q", "origin")
    merge = run("git", "rev-parse", "origin/main").strip()
    parents = run("git", "log", "-1", "--format=%P", merge).split()
    if parents != [main, head] or run("git", "rev-parse", f"{merge}^{{tree}}") != run("git", "rev-parse", f"{head}^{{tree}}"):
        raise Stop(f"merged as {merge[:8]}, but its tree is not the branch's. NOT tagged")
    run("git", "tag", "-a", f"v{ver}", "-m", f"CIRIS client {ver}", merge)
    run("git", "push", "origin", f"refs/tags/v{ver}")
    print(f"merged and tagged: v{ver} is {merge}. publish.yml starts by itself")


def legs_without_machine(jobs: list[dict], notes: dict[int, str]) -> tuple[list[str], list[str]]:
    """(no machine, real failures) of a finished run. Only the first kind may be rerun blindly."""
    none, real = [], []
    for j in jobs:
        if j["conclusion"] in ("failure", "cancelled", "timed_out"):
            idle = not j.get("steps") and NO_MACHINE in notes.get(j["databaseId"], "")
            (none if idle else real).append(j["name"])
    return none, real


def watch(run_id: str) -> None:
    seen: set[str] = set()
    while True:
        try:
            r = json.loads(gh("run", "view", run_id, "-R", REPO, "--json", "status,conclusion,jobs"))
        except Stop as e:                                          # GitHub did not answer; the run goes on without us
            print(f"(no answer: {str(e).splitlines()[-1][:100]})", flush=True)
            time.sleep(60)
            continue
        now = {f"{j['name']}: {j['conclusion'] or j['status']}" for j in r["jobs"] if j["status"] != "queued"}
        for line in sorted(now - seen):
            print(line, flush=True)
        seen = now
        if r["status"] == "completed":
            if r["conclusion"] == "success":
                return print("the publish run is green")
            failed = [j for j in r["jobs"] if j["conclusion"] in ("failure", "cancelled", "timed_out")]
            notes = {j["databaseId"]: gh("api", f"repos/{REPO}/check-runs/{j['databaseId']}/annotations",
                                         "-q", "[.[].message]|join(\" \")") for j in failed}
            none, real = legs_without_machine(failed, notes)
            # A job that needs a leg without a machine is `skipped`, never `failure`, so it is not in `real`.
            if real or not none:
                raise Stop(f"failed for a reason of its own: {real or r['conclusion']}")
            print(f"GitHub gave no machine for {none}: rerunning those", flush=True)
            gh("run", "rerun", run_id, "-R", REPO, "--failed")
        time.sleep(45)


def grown_list(current: str, added: dict[str, str]) -> str:
    """SHA256SUMS with the new lines after the old ones. A line that is there is never touched."""
    listed = {x.split()[1] for x in current.splitlines() if x.strip()}
    if current and not current.endswith("\n"):
        current += "\n"
    return current + "".join(f"{s}  {n}\n" for n, s in sorted(added.items()) if n not in listed)


def preview(ver: str, run_id: str, yes: bool) -> None:
    tag = f"preview-{ver}"
    r = subprocess.run(["gh", "release", "view", tag, "-R", REPO, "--json", "assets"], capture_output=True, text=True)
    if r.returncode and "not found" not in r.stderr:
        raise Stop(f"can't read {tag}: {r.stderr.strip()}")
    exists = r.returncode == 0
    there = {a["name"] for a in json.loads(r.stdout)["assets"]} if exists else set()
    if exists and "SHA256SUMS" not in there:
        raise Stop(f"{tag} exists without SHA256SUMS: look at it first")
    with tempfile.TemporaryDirectory() as t:
        work = Path(t)
        new = {n: p for n, p in run_files(run_id, ver, work / "run").items() if n not in there}
        if not new:
            return print("nothing new")
        print("to add:", *sorted(new), sep="\n  ")
        if not yes:
            return print("nothing done: add --yes")
        sums = work / "SHA256SUMS"
        # Files first, the list last and fetched only then: somebody else may add to both.
        if exists:
            gh("release", "upload", tag, "-R", REPO, *new.values())
            gh("release", "download", tag, "-R", REPO, "-p", "SHA256SUMS", "-D", work)
        sums.write_text(grown_list(sums.read_text() if exists else "", {n: digest_of(p) for n, p in new.items()}))
        if exists:
            gh("release", "upload", tag, "-R", REPO, sums, "--clobber")
        else:
            commit = json.loads(gh("api", f"repos/{REPO}/actions/runs/{run_id}"))["head_sha"]
            notes = (f"**Not a second release.** These are the files of `v{ver}` itself, built by the publish run {run_id} on "
                     f"`{commit[:8]}`, here before PyPI has them so that builds and harness runs can start.\n\nFiles are added "
                     f"and never replaced. Once `pip install ciris-client=={ver}` works, install from PyPI.")
            gh("release", "create", tag, "-R", REPO, "--prerelease", "--target", commit, "--title",
               f"{tag} (the files of v{ver}, before PyPI)", "--notes", notes, *new.values(), sums)
        assets = json.loads(gh("release", "view", tag, "-R", REPO, "--json", "assets"))["assets"]
        held = {a["name"]: a["digest"].removeprefix("sha256:") for a in assets}
        wrong = [x for x in sums.read_text().splitlines() if held.get(x.split()[1]) != x.split()[0]]
        if wrong:
            raise Stop(f"the list and the files differ: {wrong}")
        print(f"{tag}: {len(new)} added; every line of SHA256SUMS is what GitHub holds")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    s = ap.add_subparsers(dest="step", required=True)
    c = s.add_parser("regen"); c.add_argument("--server-src", type=Path); c.add_argument("--csd5", action="store_true")
    c = s.add_parser("pin"); c.add_argument("tag"); c.add_argument("--facts", required=True); c.add_argument("--sha")
    c = s.add_parser("version"); c.add_argument("new"); c.add_argument("node"); c.add_argument("--facts", required=True)
    s.add_parser("tests"); s.add_parser("room")
    c = s.add_parser("merge-tag"); c.add_argument("pr"); c.add_argument("ver"); c.add_argument("--onto", required=True)
    c.add_argument("--yes", action="store_true")
    s.add_parser("watch").add_argument("run")
    c = s.add_parser("preview"); c.add_argument("ver"); c.add_argument("run"); c.add_argument("--yes", action="store_true")
    c = s.add_parser("published"); c.add_argument("ver"); c.add_argument("run")
    a = ap.parse_args()
    try:
        if a.step == "tests":
            return tests()
        {"regen": lambda: regen(a.server_src, a.csd5), "pin": lambda: pin(a.tag, a.facts, a.sha),
         "version": lambda: version(a.new, a.node, a.facts), "room": room,
         "merge-tag": lambda: merge_tag(a.pr, a.ver, a.onto, a.yes), "watch": lambda: watch(a.run),
         "preview": lambda: preview(a.ver, a.run, a.yes), "published": lambda: published(a.ver, a.run)}[a.step]()
    except Stop as e:
        print(f"STOP: {e}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
