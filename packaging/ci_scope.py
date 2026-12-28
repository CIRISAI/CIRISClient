#!/usr/bin/env python3
"""Which jobs of build.yml a change starts, and why (CIRISClient#429).

    python3 packaging/ci_scope.py --event pull_request --base <sha> --head <sha>
    python3 packaging/ci_scope.py --event push --before <sha> --sha <sha> --repo CIRISAI/CIRISClient
    python3 packaging/ci_scope.py --event workflow_dispatch
    git diff --name-only --no-renames main... | python3 packaging/ci_scope.py --paths -     # at a keyboard

The `scope` job of .github/workflows/build.yml calls this and nothing else decides. It prints the decision to the
job summary, writes one `<job>=true|false` line per heavy job to $GITHUB_OUTPUT, and records the decision and the
tree it was made for as the artifact `scope-<tree sha>`.

WHY. 2026-12-13: a green build run cost about 84 runner-minutes, 23 of them on macOS, whatever the change was; the
organization runs 20 jobs at once and has about five macOS runners; and twelve pushes to main each rebuilt a tree a
pull request had built minutes before. The owner asked for the cut the same day.

THE RULES.
  1. A path names the jobs that read it (`RULES`, first match wins). A job starts when a changed path names it.
  2. A path no rule knows starts EVERY job, and the summary names it. So does an empty or unreadable diff. Skipping
     is what has to be earned; a new directory is built until someone says what reads it.
  3. The cheap checks (`localization + vendoring`) are not in this table: they run on every event.
  4. A manual run starts everything. So does the tag build, which is publish.yml and never asks this script.
  5. A push to main does not repeat the heavy jobs when it is the merge of one pull request whose own run built
     this exact tree green (`push_skip`). A direct push, a stale base, a red or unfinished run: built as any change.

WHAT IT DOES NOT KNOW. A job a change did not start says nothing about that job on main: if main is red there, a
change that does not touch the job's inputs is green beside it. The tag build is where everything runs together.

Stdlib only. `gh` (GitHub's CLI, on every runner) is called for rule 5 and for nothing else.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path
from typing import Callable, NamedTuple

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = ".github/workflows/build.yml"

#: output key -> the job's `name:` in build.yml (what the jobs API reports). testing/test_ci_scope.py holds the
#: workflow to this table: a renamed job would otherwise never be found in a pull request's run, and never skipped.
JOB_NAMES = {
    "cards": "csd5 (TLC)",
    "gradle": "gradle",
    "ios": "ios-kotlin",
    "wheels": "wheels",
    "e2e": "e2e (desktop)",
}
JOBS = tuple(JOB_NAMES)
#: The job that is never decided here. Named so the summary can say it runs.
ALWAYS = "localization + vendoring"

ALL = frozenset(JOBS)
NONE: frozenset = frozenset()
#: The desktop chain. e2e walks the jar gradle built and wheels packages it, so they move together.
DESKTOP = frozenset({"gradle", "wheels", "e2e"})
CARDS = frozenset({"cards"})
IOS = frozenset({"ios"})


class Rule(NamedTuple):
    label: str
    jobs: frozenset
    patterns: tuple
    #: A change here changes what Gradle resolves; main's own run is the one that writes the Gradle cache.
    build_files: bool = False


#: FIRST MATCH WINS, so a narrower rule stands above the wider one it carves out of. Each `jobs` set is what READS
#: the path, found in the reader: the checker's constants, the Gradle build files, the steps of the job. The tests
#: re-derive the ones that can be derived (the walk's imports and Kotlin roots, the e2e runner's imports, the files
#: Gradle reads from outside client/), so a reader that grows an input fails there and not on a release.
RULES: tuple = (
    Rule("the workflow, and the script that decides", ALL, (
        WORKFLOW, "packaging/ci_scope.py")),
    Rule("the apt action the gradle and e2e jobs install through", DESKTOP, (
        ".github/actions/apt/**",)),
    Rule("other workflows and their actions (held by tests in the checks job)", NONE, (
        ".github/workflows/*.yml", ".github/actions/harness-platform/**", ".github/actions/ios-sim-app/**")),
    # generateBuildFlavor compiles it into commonMain; the wheel takes its version from it.
    Rule("the version", DESKTOP | IOS, ("VERSION",)),
    # client/shared/build.gradle.kts reads these from outside client/.
    Rule("files the Gradle build reads from outside client/", DESKTOP | IOS, (
        "packaging/aom/**", "THIRD_PARTY_NOTICES.txt")),
    Rule("the virtual microphone of the gradle job's call tests", DESKTOP, ("packaging/virtual_audio.sh",)),
    Rule("how the gradle job cuts its desktop tests into JVMs", DESKTOP, (".github/desktop_tests.init.gradle",)),
    # The gradle job runs it over the classes it has just compiled (CIRISClient#535); wheels follows gradle in plan().
    Rule("the method-size budget the gradle job holds :shared to", frozenset({"gradle"}), (
        "packaging/check_method_size.py",)),

    # ── the card walk: check_csd5.py, what it imports, and the data its constants name ──
    Rule("cards, models, the registry and the checkers the walk imports", CARDS, (
        "FSD/CSD/**", "formal/**", "packaging/csd5/**", "packaging/csd4/**", "packaging/model/**",
        "packaging/check_csd5.py", "packaging/check_csd5_drafts.py", "packaging/check_csd4.py",
        "packaging/check_csd_routes.py", "packaging/check_csd_v3.py")),

    # ── client/ ──
    # Gradle configures every project of the build for any task, so androidApp's build file can stop the iOS leg.
    Rule("Gradle build files", DESKTOP | IOS, (
        "client/**.gradle.kts", "client/**.gradle", "client/gradle.properties", "client/**/gradle.properties",
        "client/gradle/**", "client/**/gradle/wrapper/**", "client/gradlew", "client/gradlew.bat",
        "client/**/gradlew", "client/**/gradlew.bat", "client/**.versions.toml"), build_files=True),
    # The walk reads the desktop en.json for a reason's words. The four copies are held identical by the checks job.
    Rule("the English bundle (the walk reads it)", DESKTOP | CARDS, (
        "client/androidApp/src/main/assets/localization/en.json",
        "client/desktopApp/src/main/resources/localization/en.json",
        "client/iosApp/iosApp/localization/en.json",
        "client/shared/src/desktopMain/resources/localization/en.json")),
    # No step of ios-kotlin reads a bundle: it compiles Kotlin, links, type-checks Swift and runs iosTest.
    Rule("locale bundles", DESKTOP, (
        "client/androidApp/src/main/assets/localization/*.json",
        "client/desktopApp/src/main/resources/localization/*.json",
        "client/iosApp/iosApp/localization/*.json",
        "client/shared/src/desktopMain/resources/localization/*.json")),
    Rule("source the iOS targets compile (and the walk reads)", ALL, (
        "client/shared/src/commonMain/**", "client/shared/src/commonTest/**", "client/shared/src/iosMain/**",
        "client/shared/src/iosArm64Main/**", "client/shared/src/iosSimulatorArm64Main/**",
        "client/shared/src/iosTest/**", "client/shared/src/nativeInterop/**", "client/generated-api/**")),
    Rule("the iOS app", DESKTOP | IOS, ("client/iosApp/**",)),
    Rule("client source no iOS target compiles (the walk reads its Kotlin)", DESKTOP | CARDS, (
        "client/shared/src/desktopMain/**", "client/shared/src/desktopTest/**", "client/shared/src/androidMain/**",
        "client/shared/src/androidInstrumentedTest/**", "client/shared/src/wasmJsMain/**",
        "client/shared/src/wasmJsTest/**", "client/desktopApp/**", "client/androidApp/**",
        # The libraries of the .aar, compared by :shared:checkAarDeps in that job.
        "client/shared/aar.deps.txt")),
    Rule("the CEG registry pin (the walk reads it)", DESKTOP | CARDS, ("client/ceg/**",)),
    # VENDORING.md carries the CIRISServer pin the e2e walk and the wheel's manifest read, and its digest moves with
    # every change under client/, so it cannot be cheaper than the client.
    Rule("client files outside the source sets", DESKTOP, (
        "client/*.md", "client/shared/*.md", "client/tools/**", "client/scripts/**", "client/design/**",
        "client/openapi*.json", "client/openapitools.json", "client/openapi-generator-config.yaml",
        "client/.gitignore", "client/shared/karma.config.d/**", "client/shared/verify_extraction.sh")),

    # ── the e2e walk's own code: testing.run_e2e and testing.gate.server_version, and what they import ──
    Rule("the e2e runner", DESKTOP, (
        "testing/__init__.py", "testing/run_e2e.py", "testing/cases.py", "testing/driver.py",
        "testing/node_fixture.py", "testing/gate/__init__.py", "testing/gate/node_env.py",
        "testing/gate/server_version.py", "testing/requirements.txt", "packaging/check_vendoring.py")),

    # ── the wheel's own inputs: with no client change it is built around a placeholder ──
    Rule("the distribution", frozenset({"wheels"}), (
        "pyproject.toml", "ciris_client/**", "readiness/**", "README.md", "LICENSE",
        "packaging/stage_artifacts.py", "packaging/check_wheel_size.py", "packaging/check_holon_classpath.py")),

    # ── read by the cheap checks only, or by nothing in build.yml ──
    Rule("documents", NONE, (
        "docs/**", "evidence/**", "FSD/**", "AGENTS.md", "CLAUDE.md", "MISSION.md", "CSD.md", ".gitignore")),
    Rule("localization sources (glossaries, the pipeline)", NONE, ("localization/**",)),
    Rule("the compatibility matrix", NONE, ("compat/**",)),
    Rule("checkers and scripts of the checks job, the release and the harness", NONE, (
        "packaging/check_*.py", "packaging/gen_*.py", "packaging/vendor_*.py", "packaging/cards_bundle.py",
        "packaging/localization_bundle.py", "packaging/xcframework_key.py", "packaging/gates.sh",
        "packaging/release_tools.py",
        "packaging/build_*_local.sh", "packaging/gradle_retry.sh", "packaging/run_with_watchdog.sh",
        "packaging/*_baseline.json", "packaging/server_routes_not_client.tsv", "packaging/person_words_*.tsv",
        "packaging/issue_refs_*.tsv",
        "packaging/wasm/**")),
    Rule("tests, flows and the card runner's host code", NONE, (
        "testing/test_*.py", "testing/card_fake_app.py", "testing/*.md", "testing/flows/**", "testing/fixtures/**",
        "testing/gate/**", "testing/realnode/**", "ciris-harness.json")),
)


class ScopeError(Exception):
    """The decision could not be made honestly. The scope job goes red; nothing is skipped on a guess."""


def _glob_re(pattern: str) -> re.Pattern:
    """`**` crosses directories, `*` does not. Nothing else is special."""
    out = []
    i = 0
    while i < len(pattern):
        if pattern.startswith("**", i):
            out.append(".*")
            i += 2
        elif pattern[i] == "*":
            out.append("[^/]*")
            i += 1
        else:
            out.append(re.escape(pattern[i]))
            i += 1
    return re.compile("".join(out))


_COMPILED = [(rule, [_glob_re(p) for p in rule.patterns]) for rule in RULES]


def classify(path: str) -> Rule | None:
    """The first rule that knows `path`, or None for a path nothing here knows."""
    for rule, regexes in _COMPILED:
        if any(r.fullmatch(path) for r in regexes):
            return rule
    return None


class Plan(NamedTuple):
    jobs: dict            # output key -> bool
    why: dict             # output key -> one line
    unknown: list         # paths no rule knows
    build_files: bool     # a Gradle build file changed


def plan(paths: list) -> Plan:
    """The jobs a set of changed paths starts. An empty set and an unknown path both start everything."""
    paths = sorted(set(paths))
    if not paths:
        return Plan({j: True for j in JOBS}, {j: "no changed path was found: everything is built" for j in JOBS},
                    [], False)
    hits: dict = {j: [] for j in JOBS}
    unknown = []
    build_files = False
    for p in paths:
        rule = classify(p)
        if rule is None:
            unknown.append(p)
            continue
        build_files = build_files or rule.build_files
        for j in rule.jobs:
            hits[j].append((p, rule.label))
    if unknown:
        line = f"a path no rule knows: `{unknown[0]}`" + (f" and {len(unknown) - 1} more" if len(unknown) > 1 else "")
        return Plan({j: True for j in JOBS}, {j: line + ": everything is built" for j in JOBS}, unknown, build_files)
    jobs = {j: bool(hits[j]) for j in JOBS}
    why = {}
    for j in JOBS:
        if hits[j]:
            labels: dict = {}
            for _, label in hits[j]:
                labels[label] = labels.get(label, 0) + 1
            top = sorted(labels.items(), key=lambda kv: -kv[1])
            why[j] = (f"{len(hits[j])} path(s), first `{hits[j][0][0]}`: "
                      + "; ".join(f"{label} ({n})" for label, n in top[:3])
                      + (f"; and {len(top) - 3} more kinds" if len(top) > 3 else ""))
        else:
            why[j] = "no input of this job changed"
    # e2e walks the jar the gradle job uploads, and wheels packages it.
    if jobs["e2e"] and not jobs["gradle"]:
        jobs["gradle"], why["gradle"] = True, "e2e needs the jar: " + why["e2e"]
    if jobs["gradle"] and not jobs["wheels"]:
        jobs["wheels"], why["wheels"] = True, "packages the jar gradle builds: " + why["gradle"]
    return Plan(jobs, why, [], build_files)


# ── git ─────────────────────────────────────────────────────────────────────────────────────────────────────────

def _git(args: list, cwd: Path, ok: tuple = (0,)) -> subprocess.CompletedProcess:
    r = subprocess.run(["git", *args], cwd=str(cwd), capture_output=True, text=True)
    if r.returncode not in ok:
        raise ScopeError(f"git {' '.join(args)} failed ({r.returncode}): {r.stderr.strip()[:300]}")
    return r


def parse_name_list(raw: str) -> list:
    """The paths of `git diff --name-only -z`."""
    return [p for p in raw.split("\0") if p]


def changed_paths(a: str, b: str, cwd: Path = ROOT, merge_base: bool = False) -> list:
    """Every path that differs between two commits. `merge_base` is git's `a...b`: what `b` changed since it left `a`.

    --no-renames, because a rename is otherwise listed under its new name alone: a Kotlin file moved into docs/
    would be read as a docs change and the compile it was taken out of would not run.
    """
    spec = [f"{a}...{b}"] if merge_base else [a, b]
    raw = _git(["diff", "--name-only", "--no-renames", "-z", *spec], cwd).stdout
    paths = parse_name_list(raw)
    differs = _git(["diff", "--quiet", "--no-renames", *spec], cwd, ok=(0, 1)).returncode == 1
    if differs and not paths:
        # AGENTS.md, Gate Rules: a parser that finds nothing where the construct plainly exists fails loudly.
        raise ScopeError(f"git reports a difference for {' '.join(spec)} and no path was parsed from it")
    return paths


# ── a push to main that a pull request's run already built ───────────────────────────────────────────────────────

ZERO = "0" * 40


def gh_api(path: str) -> object:
    r = subprocess.run(["gh", "api", path], capture_output=True, text=True)
    if r.returncode != 0:
        raise ScopeError(f"gh api {path}: {(r.stderr or r.stdout).strip()[:300]}")
    return json.loads(r.stdout)


def push_skip(*, sha: str, before: str, parents: list, tree: str, branch: str, repo: str, needed: list,
              build_files: bool, api: Callable[[str], object]) -> tuple:
    """(skip, reason) for a push to `branch` whose head is `sha`.

    Skip ONLY when every one of these holds, and say which one did not:
      a. the push moved the branch by this one commit (`before` is its first parent);
      b. exactly one merged pull request has this commit as its merge commit;
      c. that pull request's base, as its last run saw it, is that first parent: main had not moved under it
         (observed on the fourteen merges of 2026-12-13, not documented: `base.sha` follows a push to the pull
         request's head and does not follow main; retargeting the base moves it with no run, which is why (f));
      d. no Gradle build file changed (main's run is the one that writes the cache pull requests read);
      e. the pull request's last build run on its head is complete and green, and every job this push would start
         concluded `success` in it (a job that run skipped has not been run);
      f. that run recorded building THIS tree: its `scope-<tree>` artifact names the tree of this commit.
    (c) is the cheap reading and (f) is the proof: a pull_request run builds refs/pull/N/merge, the merge of the
    head into the base at that moment, and git trees are content. Same tree, same build.
    """
    if not needed:
        return False, "no heavy job reads what this push changed, so there is nothing to repeat"
    if not before or before == ZERO:
        return False, "the push has no previous head"
    if not parents or parents[0] != before:
        return False, (f"the push moved {branch} by more than this commit "
                       f"(previous head {before[:9]}, first parent {(parents or ['none'])[0][:9]})")
    try:
        pulls = api(f"repos/{repo}/commits/{sha}/pulls")
        merged = [p for p in pulls if p.get("merged_at") and p.get("merge_commit_sha") == sha
                  and (p.get("base") or {}).get("ref") == branch]
        if len(merged) != 1:
            return False, (f"a direct push: {len(merged)} merged pull requests have {sha[:9]} as their merge commit")
        pr = merged[0]
        n, head, base = pr["number"], pr["head"]["sha"], pr["base"]["sha"]
        if len(parents) > 1 and parents[1] != head:
            return False, f"#{n}: the merge's second parent {parents[1][:9]} is not the pull request's head {head[:9]}"
        if base != parents[0]:
            return False, (f"#{n} was built on a stale base: its last run saw {branch} at {base[:9]}, "
                           f"and it was merged onto {parents[0][:9]}")
        if build_files:
            return False, (f"#{n} changed Gradle build files: {branch}'s run writes the Gradle cache "
                           "pull requests read")
        runs = api(f"repos/{repo}/actions/workflows/build.yml/runs?head_sha={head}&event=pull_request&per_page=100")
        runs = runs.get("workflow_runs") or []
        if not runs:
            return False, f"#{n}: no build run was found on its head {head[:9]}"
        run = max(runs, key=lambda r: (r.get("run_number") or 0, r.get("run_attempt") or 0))
        rid = run["id"]
        if run.get("status") != "completed" or run.get("conclusion") != "success":
            return False, (f"#{n}: its last build run {rid} is {run.get('status')}/{run.get('conclusion')}, "
                           "not a completed success")
        jobs = api(f"repos/{repo}/actions/runs/{rid}/jobs?filter=latest&per_page=100").get("jobs") or []
        concluded = {j.get("name"): j.get("conclusion") for j in jobs}
        if not concluded:
            raise ScopeError(f"run {rid} is a completed success and lists no job")
        for key in needed:
            got = concluded.get(JOB_NAMES[key])
            if got != "success":
                return False, f"#{n}: `{JOB_NAMES[key]}` concluded {got or 'nothing (no such job)'} in its run {rid}"
        arts = api(f"repos/{repo}/actions/runs/{rid}/artifacts?per_page=100").get("artifacts") or []
        names = {a.get("name") for a in arts if not a.get("expired")}
        if f"scope-{tree}" not in names:
            return False, f"#{n}: its run {rid} did not record building this tree ({tree[:9]})"
    except ScopeError as e:
        return False, f"GitHub could not be asked, so nothing is assumed: {e}"
    except (KeyError, TypeError, AttributeError) as e:
        return False, f"GitHub's answer was not the expected shape, so nothing is assumed: {type(e).__name__}: {e}"
    return True, (f"#{n}'s run {rid} built this exact tree ({tree[:9]}) green: "
                  + ", ".join(JOB_NAMES[k] for k in needed) + " not repeated")


# ── the decision ────────────────────────────────────────────────────────────────────────────────────────────────

def everything(reason: str) -> Plan:
    return Plan({j: True for j in JOBS}, {j: reason for j in JOBS}, [], False)


def decide(args, api: Callable[[str], object] = gh_api, cwd: Path = ROOT) -> dict:
    """The record: what was asked, which jobs start, why."""
    notes = []
    paths: list = []
    push = None
    tree = _git(["rev-parse", "HEAD^{tree}"], cwd).stdout.strip() if args.paths is None else ""
    if args.paths is not None:
        raw = sys.stdin.read() if args.paths == "-" else Path(args.paths).read_text(encoding="utf-8")
        paths = [l.strip() for l in raw.replace("\0", "\n").splitlines() if l.strip()]
        p = plan(paths)
    elif args.event == "pull_request":
        if not args.base or not args.head:
            raise ScopeError("a pull_request event needs --base and --head")
        paths = changed_paths(args.base, args.head, cwd, merge_base=True)
        p = plan(paths)
    elif args.event == "push":
        if not args.sha:
            raise ScopeError("a push event needs --sha")
        args.sha = _git(["rev-parse", "--verify", f"{args.sha}^{{commit}}"], cwd).stdout.strip()   # GitHub answers in full shas
        if not args.before or args.before == ZERO:
            p = everything("the push has no previous head to compare with: everything is built")
        else:
            try:
                paths = changed_paths(args.before, args.sha, cwd)
                p = plan(paths)
            except ScopeError as e:      # a force push whose old head is gone
                notes.append(str(e))
                p = everything("the previous head could not be compared with: everything is built")
        needed = [j for j in JOBS if p.jobs[j]]
        parents = _git(["rev-list", "--parents", "-n", "1", args.sha], cwd).stdout.split()[1:]
        commit_tree = _git(["rev-parse", f"{args.sha}^{{tree}}"], cwd).stdout.strip()
        branch = (args.ref or "refs/heads/main").removeprefix("refs/heads/")
        skip, reason = push_skip(sha=args.sha, before=args.before or "", parents=parents, tree=commit_tree,
                                 branch=branch, repo=args.repo, needed=needed, build_files=p.build_files, api=api)
        push = {"skip": skip, "reason": reason}
        if skip:
            p = Plan({j: False for j in JOBS}, {j: reason for j in JOBS}, p.unknown, p.build_files)
    else:
        p = everything(f"a `{args.event}` run starts everything")
    if not paths and args.event in ("pull_request", "push") and args.paths is None:
        notes.append("no changed path was found for this event")
    return {"schema": 1, "event": args.event if args.paths is None else "paths", "sha": args.sha or args.head or "",
            "tree": tree, "paths": len(paths), "jobs": p.jobs, "why": p.why, "unknown": p.unknown,
            "push": push, "notes": notes}


def summary(rec: dict) -> str:
    lines = ["### scope: which jobs this change starts", ""]
    lines.append(f"`{rec['event']}`, {rec['paths']} changed path(s), tree `{rec['tree'][:9] or 'n/a'}`")
    lines.append("")
    if rec["push"] is not None:
        verdict = "the pull request's build is not repeated" if rec["push"]["skip"] else "decided by its changed paths"
        lines += [f"**Push: {verdict}.** {rec['push']['reason']}", ""]
    lines += ["| job | starts | why |", "|---|---|---|", f"| {ALWAYS} | yes | the cheap checks run on every event |"]
    for j in JOBS:
        lines.append(f"| {JOB_NAMES[j]} | {'yes' if rec['jobs'][j] else 'no'} | {rec['why'][j]} |")
    if rec["unknown"]:
        lines += ["", "**Paths no rule knows** (each one builds everything; say what reads it in "
                  "`packaging/ci_scope.py`):", ""]
        lines += [f"- `{u}`" for u in rec["unknown"][:50]]
        if len(rec["unknown"]) > 50:
            lines.append(f"- and {len(rec['unknown']) - 50} more")
    for n in rec["notes"]:
        lines += ["", f"Note: {n}"]
    return "\n".join(lines) + "\n"


def main(argv: list | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--event", default="workflow_dispatch", help="github.event_name")
    ap.add_argument("--base", help="pull_request: the base sha")
    ap.add_argument("--head", help="pull_request: the head sha")
    ap.add_argument("--before", help="push: the previous head of the ref")
    ap.add_argument("--sha", help="push: the pushed commit")
    ap.add_argument("--ref", help="push: the ref (default refs/heads/main)")
    ap.add_argument("--repo", default="CIRISAI/CIRISClient", help="owner/name, for the push check")
    ap.add_argument("--paths", metavar="FILE", help="classify these paths (one per line, `-` is stdin); no git, no gh")
    ap.add_argument("--github-output", type=Path, help="append `<job>=true|false` and `tree=` here")
    ap.add_argument("--summary", type=Path, help="append the decision as markdown here ($GITHUB_STEP_SUMMARY)")
    ap.add_argument("--record", type=Path, help="write the decision as JSON here")
    ap.add_argument("--json", action="store_true", help="print the decision as JSON, not as markdown")
    args = ap.parse_args(argv)
    try:
        rec = decide(args)
    except ScopeError as e:
        print(f"::error::scope: {e}")
        return 2
    text = summary(rec)
    print(json.dumps(rec, indent=1) if args.json else text)
    for u in rec["unknown"][:10]:
        print(f"::warning::scope: no rule knows `{u}`, so everything is built")
    for n in rec["notes"]:
        print(f"::warning::scope: {n}")
    if args.github_output:
        with args.github_output.open("a", encoding="utf-8") as fh:
            for j in JOBS:
                fh.write(f"{j}={'true' if rec['jobs'][j] else 'false'}\n")
            fh.write(f"tree={rec['tree']}\n")
    if args.summary:
        with args.summary.open("a", encoding="utf-8") as fh:
            fh.write(text)
    if args.record:
        args.record.write_text(json.dumps(rec, indent=1) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
