"""A run spec's iOS leg on THIS Mac's simulator, through the same engine and the same app recipe as the CI leg.

    python3 -m testing.gate.local_ios capture_all --capture clips
    python3 -m testing.gate.local_ios ux_after_chat --capture clips --variant CIRIS_VARIANT_DEMO=on
    python3 -m testing.gate.local_ios capture_all --keep-simulator
    python3 -m testing.gate.local_ios --build-only

WHY (the owner, 2026-12-14: "Use a local simulator for ios"). GitHub's hosted macOS runners are scarce, and nobody
waits on them while a release needs them. iOS harness work (the UX refactor's runs, the A/B, recordings) runs here;
the CI iOS leg stays for the scheduled and release runs. docs/local-ios.md is the page for people.

WHAT IT DOES, IN THE CI JOB'S ORDER (CIRISHarness .github/workflows/harness.yml, job `platform`):

    resolve   `ciris-harness resolve` with the inputs harness-five-platform.yml would pass (target new_id, client
              pin, agent none, model mock, platforms ios): the run's ONE server, the mesh minutes, the identity TTL,
              and the iOS leg as the matrix would carry it.
    declare   `ciris-harness platform declare`: HARNESS_SERVER_VERSION / _PYPI / _CANDIDATE.
    hook      what .github/actions/harness-platform does for iOS: ffmpeg from testing/gate/ffmpeg-requirements.txt
              on a filming leg (CIRIS_FFMPEG, HARNESS_FFMPEG), the simulator app built by
              .github/actions/ios-sim-app, the named simulator booted, CIRIS_IOS_APP / _UDID / _EMBEDDED.
    leg       `ciris-harness platform run`, then both teardowns, then `ciris-harness verdict --merge`.
    after     the simulator shut down (unless --keep-simulator), and `local-host.json` beside the records: this
              Mac, its Xcode, its runtime and its Python, so a record made here is never read as a CI run's.

THE APP IS BUILT BY THE ACTION'S OWN STEPS, NOT A COPY OF THEM. `ios-sim-app` says why it is an action: "a second copy
of 250 lines of substrate is a second thing to keep right". So this module reads the action's `run:` blocks out of
action.yml and runs them with bash, with the GitHub variables they read pointed at a staging copy of this tree.
What a step `uses:` is done here, by the same means: the agent checkout is the default branch's tarball at a named
commit, setup-python 3.10 is a 3.10 venv, actions/cache is a stamp file. A step whose name moved, or an expression
this module does not know, stops the build by name (testing/test_local_ios.py holds the names).

THREE DEPARTURES FROM THE ACTION, each for this Mac:

  * NOTHING IS WRITTEN INTO THIS TREE. The action lays the substrate into client/iosApp, over files git tracks
    (Resources.zip, app_packages_native, CIRISVerify). Here it is laid into a staging copy under the cache.
  * PORTS ARE CHECKED, NEVER FREED. The action kills whatever listens on 4242, 4243 and 8080; on a hosted runner
    that is the previous leg's node. On this Mac it could be anybody's, so a held port stops the leg and names
    the process.
  * THE AGENT CHECKOUT HAS NO .git. The agent's update_substrate_libs.py asks `git ls-files` which files under
    Resources/ are tracked, to extract only the others from Resources.zip. In a fresh tarball every file on disk
    is tracked, so this module extracts exactly the members that are not on disk first, which is the same set,
    and the tool then finds Resources/ materialised.

Every Gradle and xcodebuild invocation runs under the machine's build lock (/tmp/ciris-gradle.lock, the file that
`/usr/bin/lockf` holds for a build started by hand):
another build may hold it, and this waits; it never breaks it.

Stdlib only: the engine is run as `python -m ciris_harness`, in this interpreter, which must have
testing/requirements.txt installed (the engine at the pinned tag).
"""

from __future__ import annotations

import argparse
import datetime as _dt
import fcntl
import hashlib
import json
import os
import platform as _platform
import re
import shutil
import socket
import subprocess
import sys
import tarfile
import tempfile
import time
import zipfile
from pathlib import Path
from typing import Callable, Optional

ROOT = Path(__file__).resolve().parents[2]
ACTION = ROOT / ".github" / "actions" / "ios-sim-app" / "action.yml"
REQUIREMENTS = ROOT / "testing" / "requirements.txt"
FFMPEG_REQUIREMENTS = ROOT / "testing" / "gate" / "ffmpeg-requirements.txt"
RUNS_DIR = ROOT / "testing" / "gate" / "harness_runs"
LOCK = Path("/tmp/ciris-gradle.lock")
#: As lockf(1) on the same file, which waits in the kernel: whoever asks seldom never gets it.
LOCK_POLL_S = 1
ANDROID_HOME_DEFAULT = "/opt/homebrew/share/android-commandlinetools"
DEFAULT_SIMULATOR = "CIRIS-gate-iPhone"
#: What a local leg says it ran on, where resolve planned a hosted runner.
LOCAL_RUNS_ON = "local"
MIN_FREE_GB = 8
AGENT_REPO = "CIRISAI/CIRISAgent"
CAPTURES = ("none", "stills", "clips", "marketing")
STRICTNESS = ("strict", "lenient", "report")
#: The ports the embedded runtime binds on the loopback the simulator shares with this Mac (the action's
#: "Free the ports the embedded runtime binds" step).
EMBEDDED_PORTS = (4242, 4243, 8080)
MOCK_MODEL_RE = re.compile(r"^mock:[A-Za-z0-9_.-]{1,64}$")
VARIANT_RE = re.compile(r"^CIRIS_VARIANT_[A-Z][A-Z0-9_]{0,40}=[A-Za-z0-9_.-]{1,64}$")

#: The action's steps this module runs, by name: (step name, runs under the build lock).
STEP_SUBSTRATE = "Refresh the agent's iOS substrate to its pin, then take the bundle"
STEP_NATIVES = "Materialize the simulator natives"
STEP_PREBUILT = "Prebuilt simulator framework"
STEP_BUILD = "Build the simulator app"
#: The action's steps done here by other means (each named, so a renamed step is noticed): the checkout, the 3.10,
#: the cache, the ports and the boot.
STEPS_DONE_HERE = ("Check out the agent, whose iOS bundle this app embeds",
                   "Set up Python 3.10 (build-side interpreter for the cp310 iOS embed)",
                   "Simulator framework cache",
                   "Free the ports the embedded runtime binds",
                   "Boot an iPhone simulator")

#: What the substrate steps lay into client/iosApp. The staging copy keeps them between runs, so the copy of the
#: tree never deletes or overwrites them.
SUBSTRATE_PATHS = ("client/iosApp/Resources.zip", "client/iosApp/app_packages_native",
                   "client/iosApp/app_packages_native_sim", "client/iosApp/substrate.lock.json",
                   "client/iosApp/Frameworks/Python.xcframework", "client/iosApp/Frameworks/CIRISVerify.xcframework",
                   "client/iosApp/Resources")
#: Build output the staging copy keeps (Gradle's and Xcode's), and what is never copied from this tree.
KEPT_PATHS = ("client/shared/build", "client/generated-api/build", "client/build", "client/.gradle",
              "client/.kotlin", "dd", ".agent")
NEVER_COPIED = (".git", ".claude", "build", ".gradle", ".kotlin", "__pycache__", ".pytest_cache", "node_modules",
                "capture", "records", "evidence", "dd", ".agent", "client/androidApp/wheels")


class LocalIosError(RuntimeError):
    """Something this Mac lacks or a step did not do; the message says which and what to do."""


# ─── arguments ────────────────────────────────────────────────────────────────

def default_cache(env: Optional[dict] = None) -> Path:
    env = os.environ if env is None else env
    return Path(env.get("TMPDIR") or tempfile.gettempdir()) / "ciris-local-ios"


def parse_args(argv: Optional[list] = None, env: Optional[dict] = None) -> argparse.Namespace:
    ap = argparse.ArgumentParser(prog="python3 -m testing.gate.local_ios", description=__doc__.split("\n\n")[0],
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("spec", nargs="?", default="", help="a run spec in testing/gate/harness_runs (name or path)")
    ap.add_argument("--server", default="pin", help="the run's ciris-server: pin (the compat pin, the default) | vX.Y.Z "
                    "| test-X.Y.Z-<8 hex>")
    ap.add_argument("--capture", default="none", choices=CAPTURES)
    ap.add_argument("--variant", action="append", default=[], metavar="CIRIS_VARIANT_NAME=value",
                    help="a UX variant the app reads in test mode; repeatable")
    ap.add_argument("--simulator", default=DEFAULT_SIMULATOR, help="the simulator's name or UDID")
    ap.add_argument("--keep-simulator", action="store_true", help="leave the simulator booted at the end")
    ap.add_argument("--cache", type=Path, default=None, help="where the staging tree, the substrate and the build "
                    "live (default $TMPDIR/ciris-local-ios); never inside this repository")
    ap.add_argument("--out", type=Path, default=None, help="the run's records, evidence and capture "
                    "(default <cache>/runs/<spec>-<UTC time>)")
    ap.add_argument("--agent-ref", default="", help="the CIRISAgent commit the app embeds (default: its default "
                    "branch now, as the CI leg checks it out)")
    ap.add_argument("--duration-minutes", type=int, default=None, help="minutes the leg may hold its node "
                    "(default: the run spec's `duration_minutes`, as resolve reads it)")
    ap.add_argument("--strictness", default="strict", choices=STRICTNESS)
    ap.add_argument("--model", default="mock", help="mock (a node run, the default) or mock:<name>: a with-AI leg "
                    "against the agent's mock model, which a phone journey needs (its app carries the agent, so it is "
                    "made owned by `new_id_with_agent`); a real provider's key never reaches a local leg")
    ap.add_argument("--rebuild", action="store_true", help="build the app again even when its stamp matches")
    ap.add_argument("--build-only", action="store_true", help="build (or reuse) the app, print it, and stop")
    args = ap.parse_args(argv)
    if not args.build_only and not args.spec:
        ap.error("a run spec is required (or --build-only)")
    for v in args.variant:
        if not VARIANT_RE.match(v):
            ap.error(f"--variant {v!r} is not CIRIS_VARIANT_<NAME>=<value> as the harness emits it")
    if args.model != "mock" and not MOCK_MODEL_RE.match(args.model):
        ap.error(f"--model {args.model!r} is mock or mock:<name>; a local leg runs no real provider")
    names = [v.split("=", 1)[0] for v in args.variant]
    if len(set(names)) != len(names):
        ap.error("--variant names one variable twice")
    cache = (args.cache or default_cache(env)).expanduser().resolve()
    if cache == ROOT or ROOT in cache.parents:
        ap.error(f"--cache {cache} is inside this repository; the build is kept outside it")
    args.cache = cache
    return args


def variants(args: argparse.Namespace) -> dict:
    return dict(v.split("=", 1) for v in args.variant)


def resolve_inputs(args: argparse.Namespace) -> dict:
    """The harness inputs harness-five-platform.yml passes, for one iOS leg. The variant does not go through
    `ab_variant` (that is arm B of an A/B run); a local leg is one arm, and it carries its variant itself."""
    i = {"spec": args.spec, "mode": "run", "target": "new_id", "platforms": "ios", "server": args.server,
         "client": "pin", "agent": "none", "model": args.model, "strictness": args.strictness, "capture": args.capture}
    if args.duration_minutes is not None:
        i["duration_minutes"] = args.duration_minutes
    return i


def leg_chunk(resolved_leg: dict, args: argparse.Namespace) -> dict:
    """The matrix leg resolve planned for ios, with this run's variant on it (the record's `variant`), and
    `runs_on: local`: resolve plans the hosted runner (`macos-15`), and the record's request repeats the leg, so a
    record made here would otherwise name a runner it never ran on."""
    leg = {**resolved_leg, "runs_on": LOCAL_RUNS_ON}
    if args.variant:
        leg["variant"] = variants(args)
    return leg


def leg_env(*, outputs: dict, leg: dict, declared: dict, app: dict, args: argparse.Namespace, ffmpeg: str,
            capture_dir: Path, gh_token: str) -> dict:
    """What the platform job's environment holds when `platform run` starts, as CI would have it: the job's env
    (harness.yml `platform`), what `declare` exported, and what the setup hook exported."""
    env = {
        "PYTHONPATH": str(ROOT),
        "HARNESS_MESH_MINUTES": str(outputs["minutes"]),
        "CIRIS_NODE_IDENTITY_TTL_S": str(outputs["ttl_s"]),
        "HARNESS_COMPONENTS": outputs["components"],
        "HARNESS_LEG": json.dumps(leg, separators=(",", ":"), sort_keys=True),
        "HARNESS_PLATFORM": "ios",
        "HARNESS_SPEC": args.spec,
        "HARNESS_STRICTNESS": args.strictness,
        "HARNESS_MODEL": args.model,
        "HARNESS_CAPTURE_DIR": str(capture_dir),
        "CIRIS_TRACE_RUN_KIND": "qa",
        "GH_TOKEN": gh_token,
        **declared,
        "CIRIS_IOS_APP": str(app["app"]),
        "CIRIS_IOS_UDID": app["udid"],
        "CIRIS_IOS_EMBEDDED": app["embedded"],
        **variants(args),
    }
    if ffmpeg:
        env["CIRIS_FFMPEG"] = env["HARNESS_FFMPEG"] = ffmpeg
    return env


# ─── the action, read ─────────────────────────────────────────────────────────

def action_steps(text: str) -> dict:
    """{step name: {"env": {...}, "run": str, "uses": str}} from a composite action's YAML. Only the shapes
    ios-sim-app uses: `- name:` items under `steps:`, `env:` of `KEY: value` lines, `run: |` block scalars. A step
    with no name is refused, so nothing is silently skipped."""
    lines = text.splitlines()
    steps: dict = {}
    cur: Optional[dict] = None
    item_indent = None
    i = 0
    in_steps = False
    while i < len(lines):
        line = lines[i]
        stripped = line.strip()
        if not in_steps:
            in_steps = stripped == "steps:"
            i += 1
            continue
        indent = len(line) - len(line.lstrip())
        if stripped.startswith("- ") and (item_indent is None or indent == item_indent):
            item_indent = indent
            cur = {"env": {}, "run": "", "uses": "", "name": ""}
            line = " " * (indent + 2) + stripped[2:]
            stripped = line.strip()
            indent += 2
            steps.setdefault("__order__", []).append(cur)
        if cur is None or not stripped or stripped.startswith("#"):
            i += 1
            continue
        key, _, val = stripped.partition(":")
        val = val.strip()
        if key == "name":
            cur["name"] = val.strip('"')
        elif key == "uses":
            cur["uses"] = val
        elif key == "env":
            i += 1
            while i < len(lines) and (not lines[i].strip() or len(lines[i]) - len(lines[i].lstrip()) > indent):
                s = lines[i].strip()
                if s and not s.startswith("#"):
                    k, _, v = s.partition(":")
                    cur["env"][k.strip()] = v.strip().strip('"')
                i += 1
            continue
        elif key == "run" and val == "|":
            i += 1
            body = []
            while i < len(lines) and (not lines[i].strip() or len(lines[i]) - len(lines[i].lstrip()) > indent):
                body.append(lines[i])
                i += 1
            pad = min((len(b) - len(b.lstrip()) for b in body if b.strip()), default=0)
            cur["run"] = "\n".join(b[pad:] for b in body).strip("\n") + "\n"
            continue
        i += 1
    out = {}
    for s in steps.get("__order__", []):
        if not s["name"]:
            raise LocalIosError(f"{ACTION.relative_to(ROOT)}: a step has no name (uses {s['uses'] or 'run'}); this "
                                "module finds the action's steps by name")
        out[s["name"]] = s
    return out


_EXPR = re.compile(r"\$\{\{\s*(.*?)\s*\}\}")


def expand(text: str, known: dict) -> str:
    """The step's `${{ ... }}` expressions, each from `known` by its exact text; one it does not know stops the
    build, naming it, rather than reaching bash as literal text."""
    def one(m: re.Match) -> str:
        if m.group(1) not in known:
            raise LocalIosError(f"the action uses `${{{{ {m.group(1)} }}}}`, which this module does not know how to "
                                "answer locally: add it to local_ios.expressions()")
        return str(known[m.group(1)])
    return _EXPR.sub(one, text)


def expressions(*, gh_token: str, server: str, simfw_hit: bool) -> dict:
    return {"github.token": gh_token, "inputs.run-server-version": server,
            "steps.simfw-cache.outputs.cache-hit == 'true' || steps.simfw-prebuilt.outputs.hit == 'true'":
                "true" if simfw_hit else "false"}


def needed_steps(steps: dict) -> None:
    missing = [n for n in (STEP_SUBSTRATE, STEP_NATIVES, STEP_PREBUILT, STEP_BUILD, *STEPS_DONE_HERE) if n not in steps]
    if missing:
        raise LocalIosError(f"{ACTION.relative_to(ROOT)} has no step named {missing}: the action moved, and this "
                            "module runs its steps by name (testing/gate/local_ios.py)")


# ─── small tools ──────────────────────────────────────────────────────────────

def say(msg: str) -> None:
    print(f"[local-ios {time.strftime('%H:%M:%S')}] {msg}", flush=True)


def sh(argv: list, **kw) -> subprocess.CompletedProcess:
    return subprocess.run(argv, text=True, **kw)


def out_of(argv: list, **kw) -> str:
    r = subprocess.run(argv, text=True, capture_output=True, **kw)
    if r.returncode != 0:
        raise LocalIosError(f"{' '.join(argv[:4])}: exit {r.returncode}: {(r.stderr or r.stdout).strip()[-400:]}")
    return r.stdout.strip()


class BuildLock:
    """The machine's build lock: the file /tmp/ciris-gradle.lock, held as lockf(1) holds it (flock), so a build started
    with `/usr/bin/lockf -t 3600 /tmp/ciris-gradle.lock ./gradlew ...` and this one wait for each other. Another build
    may hold it; this waits, saying so, and never breaks it. The holder's end gives it back, however it ends.

    lockf(1) removes the file when it is through. Whoever waited on the removed one would hold a lock nobody else sees,
    so a lock counts only while the path still leads to the file it was taken on."""

    def __init__(self, path: Path = LOCK, poll_s: float = LOCK_POLL_S, sleep: Callable = time.sleep):
        self.path, self.poll_s, self.sleep, self.held = path, poll_s, sleep, False
        self._fd: Optional[int] = None

    def _take(self) -> bool:
        try:
            fd = os.open(self.path, os.O_RDWR | os.O_CREAT, 0o644)
        except IsADirectoryError:                       # how an older copy of this module holds it
            return False
        try:
            fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            if os.path.samestat(os.fstat(fd), os.stat(self.path)):
                self._fd = fd
                return True
        except (BlockingIOError, FileNotFoundError):
            pass
        os.close(fd)
        return False

    def __enter__(self):
        waited = 0.0
        while True:
            if self._take():
                self.held = True
                if waited:
                    say(f"took the build lock {self.path} after {waited:.0f} s")
                return self
            if not waited:
                say(f"the build lock {self.path} is held by another build; waiting (never broken)")
            self.sleep(self.poll_s)
            waited += self.poll_s

    def __exit__(self, *exc):
        if self.held:
            os.close(self._fd)                          # the file stays: removing it could take it from under a waiter
            self._fd, self.held = None, False
        return False


def free_gb(path: Path) -> float:
    p = path
    while not p.exists():
        p = p.parent
    return shutil.disk_usage(p).free / 1e9


def check_disk(path: Path) -> None:
    gb = free_gb(path)
    if gb < MIN_FREE_GB:
        raise LocalIosError(f"{gb:.1f} GB free where the build goes ({path}); this stops under {MIN_FREE_GB} GB "
                            "(the substrate, the Kotlin link and Xcode's derived data need several)")
    say(f"{gb:.1f} GB free at {path}")


def held_ports(ports=EMBEDDED_PORTS) -> dict:
    held = {}
    for port in ports:
        r = subprocess.run(["lsof", "-nP", f"-iTCP:{port}", "-sTCP:LISTEN"], text=True, capture_output=True)
        rows = [ln for ln in r.stdout.splitlines()[1:] if ln.strip()]
        if rows:
            held[port] = [" ".join(ln.split()[:2]) for ln in rows]
    return held


def check_ports() -> None:
    held = held_ports()
    if held:
        named = "; ".join(f":{p} by {', '.join(who)}" for p, who in held.items())
        raise LocalIosError(f"the app's embedded node binds {list(EMBEDDED_PORTS)} on this Mac's loopback, and "
                            f"{named}. Stop it yourself; this does not kill anybody's process (the CI action does, "
                            "on a runner where it can only be the previous leg)")


def engine_pin() -> str:
    m = re.search(r"CIRISHarness@v(\d+\.\d+\.\d+)", REQUIREMENTS.read_text(encoding="utf-8"))
    if not m:
        raise LocalIosError(f"no engine pin in {REQUIREMENTS.relative_to(ROOT)}")
    return m.group(1)


def check_engine() -> str:
    from importlib import metadata  # noqa: PLC0415
    want = engine_pin()
    try:
        have = metadata.version("ciris-harness")
    except metadata.PackageNotFoundError:
        have = ""
    if have != want:
        raise LocalIosError(f"this interpreter ({sys.executable}) has ciris-harness {have or 'not installed'}, the pin "
                            f"is {want}: python3 -m pip install -r testing/requirements.txt (in a venv)")
    return have


def gh_token() -> str:
    tok = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN") or ""
    return tok or out_of(["gh", "auth", "token"])


def harness(*argv: str) -> list:
    return [sys.executable, "-m", "ciris_harness", *argv]


def read_kv(path: Path) -> dict:
    """A $GITHUB_OUTPUT / $GITHUB_ENV file: KEY=value lines (no heredoc values; the engine writes none)."""
    out = {}
    if path.is_file():
        for ln in path.read_text(encoding="utf-8").splitlines():
            if "=" in ln:
                k, v = ln.split("=", 1)
                out[k] = v
    return out


# ─── the simulator ────────────────────────────────────────────────────────────

def find_simulator(name: str, listing: Optional[dict] = None) -> dict:
    """The one available simulator called `name` (or with that UDID), with its runtime."""
    if listing is None:
        listing = json.loads(out_of(["xcrun", "simctl", "list", "devices", "available", "-j"]))
    hits = [{**d, "runtime": rt} for rt, ds in (listing.get("devices") or {}).items() for d in ds
            if d.get("isAvailable", True) and (d.get("name") == name or d.get("udid") == name)]
    if not hits:
        raise LocalIosError(f"no available simulator named {name!r}: `xcrun simctl list devices available`")
    if len(hits) > 1:
        raise LocalIosError(f"{len(hits)} simulators are named {name!r} ({', '.join(h['udid'] for h in hits)}); "
                            "pass its UDID with --simulator")
    return hits[0]


def boot(udid: str) -> None:
    say(f"booting {udid}")
    sh(["xcrun", "simctl", "boot", udid], capture_output=True)      # already booted answers non-zero; fine
    r = sh(["xcrun", "simctl", "bootstatus", udid, "-b"], capture_output=True)
    if r.returncode != 0:
        raise LocalIosError(f"simctl bootstatus {udid}: {(r.stderr or r.stdout).strip()[-300:]}")


def shutdown(udid: str) -> None:
    sh(["xcrun", "simctl", "shutdown", udid], capture_output=True)
    say(f"simulator {udid} shut down")


# ─── the build ────────────────────────────────────────────────────────────────

def tree_hash(paths: list) -> str:
    """A content hash of files and trees (sorted, path and bytes), for the app's stamp."""
    h = hashlib.sha256()
    for base in paths:
        base = Path(base)
        files = sorted(p for p in base.rglob("*") if p.is_file()) if base.is_dir() else [base] if base.exists() else []
        for f in files:
            if "__pycache__" in f.parts:
                continue
            h.update(str(f.relative_to(ROOT) if ROOT in f.parents else f).encode())
            h.update(hashlib.sha256(f.read_bytes()).digest())
    return h.hexdigest()[:16]


def stage_tree(stage: Path) -> None:
    """This tree, as it is on disk (uncommitted edits included), copied into the staging tree. What the substrate
    steps and the builds left there stays (rsync's --delete does not touch an excluded path)."""
    stage.mkdir(parents=True, exist_ok=True)
    ex = []
    for p in NEVER_COPIED:
        ex += ["--exclude", p if "/" not in p else f"/{p}"]
    for p in (*SUBSTRATE_PATHS, *KEPT_PATHS):
        ex += ["--exclude", f"/{p}"]
    r = sh(["rsync", "-a", "--delete", *ex, f"{ROOT}/", f"{stage}/"], capture_output=True)
    if r.returncode != 0:
        raise LocalIosError(f"rsync into {stage}: {r.stderr.strip()[-400:]}")


def agent_commit(ref: str) -> str:
    return out_of(["gh", "api", f"repos/{AGENT_REPO}/commits/{ref or 'HEAD'}", "--jq", ".sha"])


def fetch_agent(sha: str, dest: Path, scratch: Path) -> None:
    """The agent at `sha`, as the action's checkout lays it at .agent: the tarball GitHub serves for that commit."""
    if (dest / ".local-ios-commit").is_file() and (dest / ".local-ios-commit").read_text(encoding="utf-8").strip() == sha:
        say(f"agent {sha[:10]} already at {dest}")
        return
    shutil.rmtree(dest, ignore_errors=True)
    dest.mkdir(parents=True)
    tgz = scratch / "agent.tar.gz"
    say(f"fetching {AGENT_REPO}@{sha[:10]} (tarball)")
    with tgz.open("wb") as fh:
        r = subprocess.run(["gh", "api", f"repos/{AGENT_REPO}/tarball/{sha}"], stdout=fh, stderr=subprocess.PIPE)
    if r.returncode != 0:
        raise LocalIosError(f"could not fetch {AGENT_REPO}@{sha}: {r.stderr.decode(errors='replace')[-300:]}")
    with tarfile.open(tgz) as tf:
        members = []
        for m in tf.getmembers():
            parts = m.name.split("/", 1)
            if len(parts) < 2 or not parts[1]:
                continue
            m.name = parts[1]
            members.append(m)
        tf.extractall(dest, members=members, filter="data")
    tgz.unlink()
    materialize_resources(dest / "apps" / "ios")
    (dest / ".local-ios-commit").write_text(sha + "\n", encoding="utf-8")


def materialize_resources(ios_dir: Path) -> int:
    """Resources.zip's members that are not on disk, extracted under Resources/: in a fresh tarball every file on
    disk is a tracked one, so this is the set update_substrate_libs.materialize_resources_tree extracts after
    asking git, and that function then finds the tree materialised and asks nothing."""
    zp, res = ios_dir / "Resources.zip", ios_dir / "Resources"
    if not zp.is_file():
        return 0
    with zipfile.ZipFile(zp) as z:
        members = [m for m in z.namelist() if not (res / m.rstrip("/")).exists()]
        z.extractall(res, members=members)
    return len(members)


def py310(cache: Path) -> Path:
    """setup-python 3.10, here: a 3.10 venv, its bin first on the natives step's PATH (`python` and `python3.10`)."""
    venv = cache / "py310"
    if not (venv / "bin" / "python3.10").exists():
        base = shutil.which("python3.10")
        if not base:
            raise LocalIosError("no python3.10 on PATH (brew install python@3.10): the simulator natives are built "
                                "for cp310, as the action builds them")
        sh([base, "-m", "venv", str(venv)], check=True)
    return venv / "bin"


def run_step(name: str, step: dict, *, stage: Path, runner_temp: Path, known: dict, extra_env: Optional[dict] = None,
             lock: bool = False) -> dict:
    """One `run:` block of the action, under bash -e (GitHub's `shell: bash`), in the staging tree. Returns what it
    wrote to $GITHUB_OUTPUT."""
    out_file = runner_temp / f"out-{hashlib.sha1(name.encode()).hexdigest()[:8]}"
    out_file.write_text("", encoding="utf-8")
    env = {**os.environ, **(extra_env or {}),
           **{k: expand(v, known) for k, v in step["env"].items()},
           "GITHUB_WORKSPACE": str(stage), "RUNNER_TEMP": str(runner_temp), "GITHUB_OUTPUT": str(out_file),
           "GITHUB_ENV": str(runner_temp / "github-env"), "ANDROID_HOME": os.environ.get("ANDROID_HOME") or
           ANDROID_HOME_DEFAULT}
    script = expand(step["run"], known)
    say(f"action step: {name}" + (" (under the build lock)" if lock else ""))
    t0 = time.monotonic()

    def go():
        return subprocess.run(["bash", "--noprofile", "--norc", "-eo", "pipefail", "-c", script], cwd=stage, env=env)
    if lock:
        with BuildLock():
            r = go()
    else:
        r = go()
    say(f"  {name}: exit {r.returncode} in {time.monotonic() - t0:.0f} s")
    if r.returncode != 0:
        raise LocalIosError(f"the action's step {name!r} failed (exit {r.returncode}); its output is above")
    return read_kv(out_file)


def build_app(args: argparse.Namespace, server_version: str, token: str) -> dict:
    """The simulator app, built the action's way in the staging tree, or the one built last time when nothing it is
    made from moved. {"app", "embedded", "agent", "built": bool, "seconds"}."""
    t0 = time.monotonic()
    cache = args.cache
    stage, runner_temp = cache / "stage", cache / "runner-temp"
    cache.mkdir(parents=True, exist_ok=True)
    check_disk(cache)
    steps = action_steps(ACTION.read_text(encoding="utf-8"))
    needed_steps(steps)
    stamp_path = cache / "stamp.json"
    stamp = json.loads(stamp_path.read_text(encoding="utf-8")) if stamp_path.is_file() else {}

    sha = agent_commit(args.agent_ref)
    simfw_key = out_of([sys.executable, str(ROOT / "packaging" / "xcframework_key.py")])
    action_hash = hashlib.sha256(ACTION.read_bytes()).hexdigest()[:16]
    substrate_key = f"{sha}:{action_hash}"
    app_inputs = tree_hash([ROOT / "client" / "iosApp" / "iosApp", ROOT / "client" / "iosApp" / "iosApp.xcodeproj",
                            ROOT / "client" / "iosApp" / "scripts", ROOT / "client" / "iosApp" / "Assets.xcassets",
                            ROOT / "client" / "iosApp" / "PrivacyInfo.xcprivacy"])
    app_key = f"{substrate_key}:{simfw_key}:{app_inputs}"
    app = stage / stamp.get("app", "-")
    if not args.rebuild and stamp.get("app_key") == app_key and app.is_dir():
        say(f"reusing the app built {stamp.get('built_at')} ({app}); agent {sha[:10]}, framework key {simfw_key}")
        return {"app": app, "embedded": stamp["embedded"], "agent": sha, "built": False,
                "seconds": round(time.monotonic() - t0, 1), "simfw_key": simfw_key}

    say(f"staging this tree into {stage}")
    stage_tree(stage)
    shutil.rmtree(runner_temp, ignore_errors=True)
    runner_temp.mkdir(parents=True)
    if args.rebuild or stamp.get("substrate_key") != substrate_key or not (stage / SUBSTRATE_PATHS[0]).is_file():
        fetch_agent(sha, stage / ".agent", runner_temp)
        known = expressions(gh_token=token, server=server_version, simfw_hit=False)
        got = run_step(STEP_SUBSTRATE, steps[STEP_SUBSTRATE], stage=stage, runner_temp=runner_temp, known=known)
        embedded = got.get("embedded", "")
        if not embedded:
            raise LocalIosError(f"the step {STEP_SUBSTRATE!r} wrote no `embedded`")
        bin310 = py310(cache)
        run_step(STEP_NATIVES, steps[STEP_NATIVES], stage=stage, runner_temp=runner_temp, known=known,
                 extra_env={"PATH": f"{bin310}{os.pathsep}{os.environ.get('PATH', '')}"})
        stamp.update(substrate_key=substrate_key, embedded=embedded, app_key="")
        stamp_path.write_text(json.dumps(stamp, indent=1, sort_keys=True) + "\n", encoding="utf-8")
        shutil.rmtree(stage / ".agent", ignore_errors=True)          # the substrate is laid; the checkout is not used
    else:
        say(f"substrate for agent {sha[:10]} already laid in {stage}")

    fw = stage / "client/shared/build/bin/iosSimulatorArm64/debugFramework/shared.framework/shared"
    hit = stamp.get("simfw_key") == simfw_key and fw.is_file() and not args.rebuild
    if not hit:
        known = expressions(gh_token=token, server=server_version, simfw_hit=False)
        got = run_step(STEP_PREBUILT, steps[STEP_PREBUILT], stage=stage, runner_temp=runner_temp, known=known)
        hit = got.get("hit") == "true"
    else:
        say(f"shared.framework for key {simfw_key} already linked in {stage}")
    known = expressions(gh_token=token, server=server_version, simfw_hit=hit)
    got = run_step(STEP_BUILD, steps[STEP_BUILD], stage=stage, runner_temp=runner_temp, known=known, lock=True)
    rel = got.get("app", "")
    if not rel or not (stage / rel).is_dir():
        raise LocalIosError(f"the step {STEP_BUILD!r} named no app ({rel!r})")
    stamp.update(simfw_key=simfw_key, app=rel, app_key=app_key, agent=sha,
                 built_at=_dt.datetime.now(_dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))
    stamp_path.write_text(json.dumps(stamp, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    shutil.rmtree(runner_temp, ignore_errors=True)
    return {"app": stage / rel, "embedded": stamp["embedded"], "agent": sha, "built": True,
            "seconds": round(time.monotonic() - t0, 1), "simfw_key": simfw_key}


def ffmpeg_for(capture: str) -> str:
    """The setup hook's ffmpeg: the hash-pinned imageio-ffmpeg wheel, in this interpreter, on a filming leg."""
    if capture not in ("clips", "marketing"):
        return ""
    r = sh([sys.executable, "-m", "pip", "install", "--quiet", "--require-hashes", "--only-binary", ":all:", "-r",
            str(FFMPEG_REQUIREMENTS)], capture_output=True)
    if r.returncode != 0:
        raise LocalIosError(f"could not install {FFMPEG_REQUIREMENTS.relative_to(ROOT)} into {sys.executable}: "
                            f"{(r.stderr or r.stdout).strip()[-400:]}")
    return out_of([sys.executable, "-c", "import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())"])


# ─── what says the record was made here ───────────────────────────────────────

def host_facts(sim: dict, app: dict, engine: str) -> dict:
    def q(argv):
        try:
            return out_of(argv)
        except (LocalIosError, OSError):
            return ""
    xcode = " ".join(q(["xcodebuild", "-version"]).split())
    return {
        "made_by": "testing/gate/local_ios.py",
        "where": "local",
        "says": "a local iOS leg on a developer's Mac, NOT a GitHub Actions run: no run id, no hosted runner",
        "host": socket.gethostname(),
        "macos": _platform.mac_ver()[0],
        "machine": _platform.machine(),
        "xcode": xcode,
        "simulator": {"name": sim.get("name"), "udid": sim.get("udid"), "runtime": sim.get("runtime")},
        "python": _platform.python_version(),
        "engine": engine,
        "app": {"path": str(app["app"]), "embedded_server": app["embedded"], "agent_commit": app["agent"],
                "built_this_run": app["built"], "framework_key": app.get("simfw_key")},
        "tree": {"commit": q(["git", "-C", str(ROOT), "rev-parse", "HEAD"]),
                 "dirty": bool(q(["git", "-C", str(ROOT), "status", "--porcelain", "--untracked-files=no"]))},
    }


# ─── the run ──────────────────────────────────────────────────────────────────

def run(args: argparse.Namespace) -> int:
    if sys.platform != "darwin":
        raise LocalIosError("this runs the iOS simulator, on macOS only")
    t_start = time.monotonic()
    engine = check_engine()
    token = gh_token()
    sim = find_simulator(args.simulator)
    stamp = _dt.datetime.now(_dt.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    out = (args.out or args.cache / "runs" / f"{Path(args.spec).stem or 'build'}-{stamp}").expanduser().resolve()
    records, evidence, capture, work = out / "records", out / "evidence", out / "capture", out / "work"

    base_env = {**os.environ, "PYTHONPATH": str(ROOT), "GH_TOKEN": token,
                "GITHUB_SHA": out_of(["git", "-C", str(ROOT), "rev-parse", "HEAD"]),
                "GITHUB_REPOSITORY": "CIRISAI/CIRISClient"}
    server_version = args.server
    outputs: dict = {}
    if not args.build_only:
        records.mkdir(parents=True, exist_ok=True)
        say(f"resolve: {args.spec}, server {args.server}, capture {args.capture}")
        gho = out / "resolve.out"
        r = sh(harness("resolve", "--records", str(records), "--github-output", str(gho)), cwd=ROOT,
               env={**base_env, "INPUTS": json.dumps(resolve_inputs(args))}, capture_output=True)
        if r.returncode != 0:
            raise LocalIosError(f"resolve refused: {(r.stderr or r.stdout).strip()[-600:]}")
        outputs = read_kv(gho)
        legs = [x for x in json.loads(outputs.get("platform") or "[]") if x.get("platform") == "ios"]
        if len(legs) != 1:
            raise LocalIosError(f"resolve planned {len(legs)} iOS legs: {outputs.get('platform')}")
        server_version = (json.loads(outputs["components"]).get("server") or {}).get("version") or args.server
        say(f"the run's server is {server_version}; mesh {outputs['minutes']} min, identity TTL {outputs['ttl_s']} s")

    app = build_app(args, server_version, token)
    say(f"app: {app['app']} (embeds ciris-server {app['embedded']}, agent {app['agent'][:10]}; "
        f"{'built' if app['built'] else 'reused'} in {app['seconds']:.0f} s)")
    if args.build_only:
        print(json.dumps({**app, "app": str(app["app"])}, indent=1))
        return 0

    leg = leg_chunk(legs[0], args)
    declared_file = out / "declare.env"
    r = sh(harness("platform", "declare", "--platform", "ios", "--records", str(records), "--github-env",
                   str(declared_file), "--leg", json.dumps(leg)), cwd=ROOT,
           env={**base_env, "HARNESS_COMPONENTS": outputs["components"]}, capture_output=True)
    if r.returncode != 0:
        raise LocalIosError(f"platform declare: {(r.stderr or r.stdout).strip()[-400:]}")
    declared = read_kv(declared_file)

    check_ports()
    ffmpeg = ffmpeg_for(args.capture)
    if ffmpeg:
        say(f"ffmpeg: {ffmpeg}")
    boot(sim["udid"])
    env = {**base_env, **leg_env(outputs=outputs, leg=leg, declared=declared,
                                 app={**app, "udid": sim["udid"]}, args=args, ffmpeg=ffmpeg,
                                 capture_dir=capture, gh_token=token)}
    (out / "local-host.json").write_text(json.dumps(host_facts(sim, app, engine), indent=1, sort_keys=True) + "\n", encoding="utf-8")
    common = ["--leg", env["HARNESS_LEG"], "--records", str(records), "--evidence", str(evidence), "--work", str(work)]
    rc = 1
    t_leg = time.monotonic()
    try:
        say(f"platform run: {out}")
        rc = sh(harness("platform", "run", *common, "--capture-dir", str(capture), "--model", args.model), cwd=ROOT,
                env=env).returncode
    finally:
        sh(harness("platform", "teardown", *common), cwd=ROOT, env=env)
        sh(harness("teardown", "--work", str(work), "--evidence", str(evidence)), cwd=ROOT, env=env)
        if not args.keep_simulator:
            shutdown(sim["udid"])
    leg_s = time.monotonic() - t_leg
    sh(harness("verdict", "--merge", str(records), "--out", str(out / "run-record.json"),
               "--job-result", f"platform={'success' if rc == 0 else 'failure'}",
               "--planned", f"platform={outputs['platform']}"), cwd=ROOT, env=env)
    facts = json.loads((out / "local-host.json").read_text(encoding="utf-8"))
    facts["timing_s"] = {"total": round(time.monotonic() - t_start, 1), "app": app["seconds"], "leg": round(leg_s, 1)}
    (out / "local-host.json").write_text(json.dumps(facts, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    say(f"done in {facts['timing_s']['total']:.0f} s (app {app['seconds']:.0f} s, leg {leg_s:.0f} s): {out}")
    return rc


def main(argv: Optional[list] = None) -> int:
    args = parse_args(argv)
    try:
        return run(args)
    except LocalIosError as e:
        print(f"local-ios: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
