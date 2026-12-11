"""The platform port: one app brought up on one runner, in the ENGINE's order, under the ENGINE's limits, with the
engine's board line and record. The host says how; the engine says when, for how long, and what it meant.

    ciris-harness platform declare --platform android --github-output "$GITHUB_OUTPUT" --github-env "$GITHUB_ENV"
    ciris-harness platform build --platform android --records records
    ciris-harness platform run --leg '{"platform": "android", "mode": "run", "target": "new_id"}' \
        --records records --evidence evidence --work "$HARNESS_WORK" [--spec runs/x.yaml]
    ciris-harness platform teardown --leg '{"platform": "android"}' --records records --work "$HARNESS_WORK"

THE PORT (H11). Five platforms, three kinds: `linux`, `windows` and `macos` are a desktop app on the runner,
`android` is an emulator on a Linux runner, `ios` a simulator on a macOS runner. Per leg the host implements, as a
`PlatformHost` it registers through `harness_ports.register(platform=<factory>)`:

  boot      the device: nothing on a desktop, an emulator or a simulator booted and answering
  install   the app on it, and whatever the node needs staged (the binary downloaded); BEFORE the mesh clock
  node      the node the app talks to, started with `leg.node_env` (the identity TTL); the mesh clock starts here
  launch    the app, in test mode; sets `leg.test_url` (its automation server) and `leg.node_url`
  health    the automation server answers
  entry     the app reached an entry screen (the host's set: Login, Setup, ...); returns the screen and what it checked
  teardown  leave nothing behind; called ALWAYS, also after a failed or timed-out step, and possibly twice

Each method takes `(leg, timeout_s)` and returns a sentence for the record. It raises to fail (the message is the
record's), raises `StepUnimplemented` for something the host cannot do on this platform yet, and should honour
`timeout_s` itself (a subprocess with a timeout). The engine bounds it regardless: a step that has not returned at
its limit is reported as a TIMEOUT, by name, and the leg goes straight to teardown. The thread it ran in is left
behind as a daemon (Python cannot kill a thread), which is why a host should bound its own commands.

THE ORDER IS THE ENGINE'S, and it keeps the three invariants CIRISClient's bringup.py learned on runners: test mode
is armed before the app starts (the host does that inside `install` or `launch`), the app is installed before
anything is forwarded, and the node is reachable before the app starts (`node` before `launch`). A failed step stops
the leg; nothing after it runs except teardown.

THE CAP (capped.py) APPLIES FROM THE FIRST NODE. `boot` and `install` are bring-up, before the clock (an emulator
boot is not mesh time). The clock starts as `node` starts, the node gets `CIRIS_NODE_IDENTITY_TTL_S` from it (an
end already in the job's environment, set by `resolve`, is kept), and a watchdog tears the leg down at the deadline.

THE MODE, after `entry`. `run`: the engine's own first run to the destination `target` by card
(`ciris-harness run <target> --test-url ...`, its record beside this one), then the consumer's declared suites.
`suite`: the suites only. A suite is the run spec's `suites.<name>` with `legs: all` or a list of platforms; its
`cmd` is an argv (never a shell line) whose `{placeholders}` are this leg's: `{python}`, `{platform}`, `{kind}`,
`{test_url}`, `{node_url}`, `{work}`, `{evidence}`, `{records}`, `{target}`, `{model}`, plus whatever the host put
in `leg.vars`; a token that is exactly `{name*}` becomes the value's words, one argument each (a module list).
`needs: [<suite>]` runs a suite only when those passed. Exit 0 is pass, anything else fail, its limit a TIMEOUT.
Any other mode is `unimplemented` by name, never a pass, and so is `run` with a model other than `mock`: the
engine's card first run drives the node-only wizard, and the with-AI one needs the agent installed (the `ai` job).

THE RECORD is written after every step, so a leg killed mid-step (the job's limit, a lost runner) still leaves a
record that names the step it was in, as an `error`. The board line is one line a reader scans five of.

THE DECLARATION. The consumer's manifest member `platform_legs` names a YAML file:

    harness_legs: 1
    java: "17"                                   # setup-java on every leg, when set
    legs:
      linux:   {build: "./gradlew :desktopApp:packageUberJarForCurrentOS --console=plain", cwd: client}
      android: {build: "./gradlew :androidApp:assembleDebug -PcirisServerVersion=${HARNESS_SERVER_PYPI}", cwd: client,
                limits: {boot: 1200}}
      ios:     {build: null, why: "the setup hook builds the simulator app"}

`build` is run through `retry-on-fetch` (fetch_retry.py): a fetch failure is retried, a compile error never.
`${NAME}` in it is the job's environment. A platform the file does not declare is `unimplemented` on that leg.
"""

from __future__ import annotations

import argparse
import json
import os
import shlex
import signal
import string
import subprocess
import sys
import threading
import time
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Callable, Optional, Protocol, runtime_checkable

from ciris_harness import capped
from ciris_harness import components as comp
from ciris_harness import fetch_retry
from ciris_harness import harness_config as hc
from ciris_harness import harness_ports as ports

PLATFORMS = ("linux", "windows", "macos", "android", "ios")
#: The directory this engine is imported from, so a command the leg starts runs the same engine.
_ENGINE_SRC = str(Path(__file__).resolve().parent.parent)
#: What runs on each platform's runner: a desktop app, an Android emulator, an iOS simulator.
KIND = {"linux": "desktop", "windows": "desktop", "macos": "desktop", "android": "android", "ios": "ios"}
#: The order, which is the engine's.
STEPS = ("boot", "install", "node", "launch", "health", "entry")
TEARDOWN = "teardown"
#: Steps before the mesh clock: bring-up (capped.BRINGUP_MINUTES bounds their sum).
BEFORE_CLOCK = ("boot", "install")
#: The step the mesh clock starts at.
CLOCK_STEP = "node"
#: Each step's limit in seconds, per kind. An emulator boot under KVM is minutes, and in software it was 346 s and
#: then a dead system_server (CIRISClient five-platform-live-qa.yml, "Enable KVM"); a simulator app's first launch
#: unpacks an embedded Python. A consumer may change a limit in its declaration, within CEILING_S.
LIMITS_S = {
    "desktop": {"boot": 120, "install": 600, "node": 180, "launch": 180, "health": 180, "entry": 240, TEARDOWN: 180},
    "android": {"boot": 1200, "install": 900, "node": 180, "launch": 600, "health": 300, "entry": 300, TEARDOWN: 300},
    "ios": {"boot": 600, "install": 600, "node": 120, "launch": 300, "health": 300, "entry": 300, TEARDOWN: 300},
}
#: The most a declaration may set: bring-up within capped.BRINGUP_MINUTES, teardown within TEARDOWN_MINUTES, the
#: steps under the clock within the cap.
CEILING_S = {"boot": capped.BRINGUP_MINUTES * 60, "install": capped.BRINGUP_MINUTES * 60,
             "node": capped.CAP_MINUTES * 60, "launch": capped.CAP_MINUTES * 60, "health": capped.CAP_MINUTES * 60,
             "entry": capped.CAP_MINUTES * 60, TEARDOWN: capped.TEARDOWN_MINUTES * 60}
#: The first run's limit, before the mesh deadline cuts it shorter.
FIRST_RUN_LIMIT_S = 30 * 60
#: Modes a platform leg runs; every other mode is `unimplemented` on a leg.
LEG_MODES = ("run", "suite")
DECLARATION_VERSION = 1
DECLARATION_KEYS = {"harness_legs", "java", "legs"}
LEG_KEYS = {"build", "cwd", "why", "limits"}
SUITE_KEYS = {"cmd", "legs", "report", "timeout_minutes", "says", "format", "redact", "needs"}

PASS, FAIL, TIMEOUT, UNIMPLEMENTED, ERROR = "pass", "fail", "timeout", "unimplemented", "error"
#: A step's outcome as one of the four statuses: a timeout is the harness not getting an answer, an error.
STATUS = {PASS: "pass", FAIL: "fail", TIMEOUT: "error", UNIMPLEMENTED: "unimplemented", ERROR: "error"}
WORST = ("error", "fail", "unimplemented", "pass")


class StepUnimplemented(Exception):
    """The host cannot do this step on this platform yet; the message says why. The leg is `unimplemented`."""


class DeclarationError(hc.HarnessError):
    """The consumer's platform declaration is malformed; the message names the key."""


@dataclass
class Leg:
    platform: str
    work: Path
    evidence: Path
    kind: str = ""
    #: the app's automation server, set by the host's `launch`
    test_url: str = ""
    #: the node the app talks to, set by the host (`node` or `launch`)
    node_url: str = ""
    #: set by the engine before `node`: the environment every node of this leg starts with (the identity TTL)
    node_env: dict = field(default_factory=dict)
    #: set by the host: extra `{placeholders}` for the suites' commands (`node_binary`, ...)
    vars: dict = field(default_factory=dict)
    #: set by the host: what the record should say about this leg (artifact, versions, ...)
    info: dict = field(default_factory=dict)

    def __post_init__(self) -> None:
        if self.platform not in KIND:
            raise hc.HarnessError(f"platform {self.platform!r} is not one of {list(PLATFORMS)}")
        self.kind = KIND[self.platform]
        self.work, self.evidence = Path(self.work), Path(self.evidence)


@runtime_checkable
class PlatformHost(Protocol):
    def boot(self, leg: Leg, timeout_s: float) -> str: ...
    def install(self, leg: Leg, timeout_s: float) -> str: ...
    def node(self, leg: Leg, timeout_s: float) -> str: ...
    def launch(self, leg: Leg, timeout_s: float) -> str: ...
    def health(self, leg: Leg, timeout_s: float) -> str: ...
    def entry(self, leg: Leg, timeout_s: float) -> str: ...
    def teardown(self, leg: Leg, timeout_s: float) -> str: ...


@dataclass
class StepResult:
    name: str
    outcome: str
    detail: str = ""
    seconds: float = 0.0
    limit_s: float = 0.0

    @property
    def status(self) -> str:
        return STATUS[self.outcome]


def bounded(fn: Callable, timeout_s: float, *args) -> tuple[str, str]:
    """(outcome, detail) of `fn(*args)` run for at most `timeout_s`: pass, fail (it raised), unimplemented (it raised
    StepUnimplemented), or timeout (it had not returned; its thread is abandoned as a daemon)."""
    box: dict = {}

    def go():
        try:
            box["v"] = fn(*args)
        except StepUnimplemented as e:
            box["u"] = str(e) or "unimplemented"
        except BaseException as e:  # noqa: BLE001 — the record says what broke
            box["e"] = f"{type(e).__name__}: {e}"
    t = threading.Thread(target=go, daemon=True, name=f"harness-step-{getattr(fn, '__name__', 'step')}")
    t.start()
    t.join(timeout_s)
    if t.is_alive():
        return TIMEOUT, f"no answer within its limit of {timeout_s:.0f} s; abandoned, the leg goes to teardown"
    if "u" in box:
        return UNIMPLEMENTED, box["u"]
    if "e" in box:
        return FAIL, box["e"]
    return PASS, "" if box.get("v") is None else str(box["v"])


def worst(statuses) -> str:
    s = set(statuses)
    return next((x for x in WORST if x in s), "pass")


# ─── the declaration ─────────────────────────────────────────────────────────

def load_declaration(path: Path) -> dict:
    import yaml  # noqa: PLC0415
    p = Path(path)
    try:
        doc = yaml.safe_load(p.read_text(encoding="utf-8"))
    except (OSError, yaml.YAMLError) as e:
        raise DeclarationError(f"{p}: cannot read the platform declaration ({e})") from None
    return validate_declaration(doc, str(p))


def validate_declaration(doc, where: str = "platform declaration") -> dict:
    if not isinstance(doc, dict):
        raise DeclarationError(f"{where}: a mapping")
    if doc.get("harness_legs") != DECLARATION_VERSION or isinstance(doc.get("harness_legs"), bool):
        raise DeclarationError(f"{where}: `harness_legs` is {DECLARATION_VERSION}, not {doc.get('harness_legs')!r}")
    bad = sorted(set(doc) - DECLARATION_KEYS)
    if bad:
        raise DeclarationError(f"{where}: unknown key(s) {bad}; a declaration has {sorted(DECLARATION_KEYS)}")
    if "java" in doc and not isinstance(doc["java"], str):
        raise DeclarationError(f"{where}: `java` is a version string, not {doc['java']!r}")
    legs = doc.get("legs") or {}
    if not isinstance(legs, dict):
        raise DeclarationError(f"{where}: `legs` maps a platform to its build")
    for p, body in legs.items():
        if p not in PLATFORMS:
            raise DeclarationError(f"{where}: legs.{p}: not a platform ({list(PLATFORMS)})")
        if not isinstance(body, dict):
            raise DeclarationError(f"{where}: legs.{p}: a mapping")
        bad = sorted(set(body) - LEG_KEYS)
        if bad:
            raise DeclarationError(f"{where}: legs.{p}: unknown key(s) {bad}; a leg has {sorted(LEG_KEYS)}")
        if body.get("build") is not None and (not isinstance(body["build"], str) or not body["build"].strip()):
            raise DeclarationError(f"{where}: legs.{p}.build is a command line or null, not {body['build']!r}")
        if body.get("build") is None and not body.get("why"):
            raise DeclarationError(f"{where}: legs.{p}: no build, so `why` says what builds the app instead")
        limits = body.get("limits") or {}
        if not isinstance(limits, dict):
            raise DeclarationError(f"{where}: legs.{p}.limits maps a step to seconds")
        for step, v in limits.items():
            if step not in CEILING_S:
                raise DeclarationError(f"{where}: legs.{p}.limits.{step}: not a step ({list(CEILING_S)})")
            if isinstance(v, bool) or not isinstance(v, int) or v < 1 or v > CEILING_S[step]:
                raise DeclarationError(f"{where}: legs.{p}.limits.{step} is whole seconds from 1 to "
                                       f"{CEILING_S[step]}, not {v!r}")
        merged = {**LIMITS_S[KIND[p]], **limits}
        if sum(merged[s] for s in BEFORE_CLOCK) > capped.BRINGUP_MINUTES * 60:
            raise DeclarationError(f"{where}: legs.{p}: boot + install limits exceed the bring-up budget "
                                   f"({capped.BRINGUP_MINUTES} min, capped.BRINGUP_MINUTES)")
    return doc


def limits_for(platform: str, declaration: Optional[dict]) -> dict:
    body = ((declaration or {}).get("legs") or {}).get(platform) or {}
    return {**LIMITS_S[KIND[platform]], **(body.get("limits") or {})}


def platform_suites(spec: Optional[dict], platform: str) -> dict:
    """name -> suite, for the spec's suites that run on this platform's leg (`legs: all` or a list naming it)."""
    out = {}
    for name, s in ((spec or {}).get("suites") or {}).items():
        if not isinstance(s, dict) or "legs" not in s:
            continue                                   # a mesh suite (H4), not a leg's
        bad = sorted(set(s) - SUITE_KEYS)
        if bad:
            raise DeclarationError(f"suites.{name}: unknown key(s) {bad}; a suite has {sorted(SUITE_KEYS)}")
        legs = s["legs"]
        if legs != "all" and not (isinstance(legs, list) and set(legs) <= set(PLATFORMS)):
            raise DeclarationError(f"suites.{name}.legs is `all` or a list of {list(PLATFORMS)}, not {legs!r}")
        if not isinstance(s.get("cmd"), str) or not s["cmd"].strip():
            raise DeclarationError(f"suites.{name}.cmd is a command line")
        needs = s.get("needs") or []
        known = list((spec or {}).get("suites") or {})
        if not isinstance(needs, list) or not set(needs) <= set(known[:known.index(name)]):
            raise DeclarationError(f"suites.{name}.needs lists suites declared before it, not {needs!r}")
        if legs == "all" or platform in legs:
            out[name] = s
    return out


# ─── running a command the leg asked for (the first run, a suite) ────────────

def run_command(argv: list, cwd: Optional[Path], timeout_s: float, log: Path, env: Optional[dict] = None) \
        -> tuple[Optional[int], str]:
    """(exit code, or None on a timeout; the last lines of its output). Its own process group, killed whole on a
    timeout, so a suite's children do not outlive it; everything it printed goes to `log`."""
    log.parent.mkdir(parents=True, exist_ok=True)
    kw: dict = {"start_new_session": True} if os.name == "posix" else {}
    with log.open("wb") as fh:
        try:
            p = subprocess.Popen(argv, cwd=str(cwd) if cwd else None, stdout=fh, stderr=subprocess.STDOUT,
                                 env={**os.environ, **(env or {})}, **kw)
        except (FileNotFoundError, NotADirectoryError, PermissionError) as e:
            return 127, f"{argv[0]}: cannot run ({e})"
        try:
            rc: Optional[int] = p.wait(timeout=max(1.0, timeout_s))
        except subprocess.TimeoutExpired:
            rc = None
            try:
                if os.name == "posix":
                    os.killpg(p.pid, signal.SIGKILL)
                else:
                    p.kill()
            except (ProcessLookupError, PermissionError):
                pass
            p.wait(timeout=30)
    tail = log.read_text(encoding="utf-8", errors="replace").splitlines()[-15:]
    return rc, "\n".join(tail)


def expand(cmd: str, values: dict) -> list:
    """An argv from a command line: split first (so a value with a space stays one argument), then each token's
    `{placeholders}` filled. A placeholder the leg does not provide is a DeclarationError naming it."""
    out = []
    for tok in shlex.split(cmd):
        if tok.startswith("{") and tok.endswith("*}") and tok[1:-2].isidentifier():
            if tok[1:-2] not in values:
                raise DeclarationError(f"the command names {tok}, which this leg does not provide "
                                       f"(it provides {sorted(values)})")
            out.extend(str(values[tok[1:-2]]).split())
            continue
        try:
            out.append(tok.format_map(values))
        except KeyError as e:
            raise DeclarationError(f"the command names {{{e.args[0]}}}, which this leg does not provide "
                                   f"(it provides {sorted(values)})") from None
        except (ValueError, IndexError) as e:
            raise DeclarationError(f"the command's token {tok!r} is not a template ({e})") from None
    return out


def expand_env(cmd: str, env: Optional[dict] = None) -> list:
    """An argv from a build line: `${NAME}` is the job's environment; an unset name is a DeclarationError."""
    env = dict(os.environ if env is None else env)
    out = []
    for tok in shlex.split(cmd):
        try:
            out.append(string.Template(tok).substitute(env))
        except KeyError as e:
            raise DeclarationError(f"the build names ${{{e.args[0]}}}, which is not set in this job") from None
        except ValueError as e:
            raise DeclarationError(f"the build's token {tok!r} is not a template ({e})") from None
    return out


# ─── one leg ─────────────────────────────────────────────────────────────────

@dataclass
class Request:
    mode: str = "run"
    target: str = ""
    strictness: str = "strict"
    model: str = "mock"
    suites: dict = field(default_factory=dict)


class LegRun:
    """One leg: the steps in order, then the mode, then teardown whatever happened; a record after each."""

    def __init__(self, host: PlatformHost, leg: Leg, req: Request, records: Path, clock: capped.MeshClock,
                 limits: Optional[dict] = None, root: Optional[Path] = None,
                 command: Optional[Callable] = None, now: Callable[[], float] = time.monotonic):
        self.host, self.leg, self.req, self.clock = host, leg, req, clock
        self.records, self.root = Path(records), Path(root) if root else Path.cwd()
        self.limits = {**LIMITS_S[leg.kind], **(limits or {})}
        self.command, self.now = command, now
        self.steps: list[StepResult] = []
        self.mode: list[dict] = []
        self.current = ""
        self._torn = threading.Lock()
        self._teardown: Optional[StepResult] = None
        self.started = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())

    @property
    def path(self) -> Path:
        return self.records / f"platform-{self.leg.platform}.json"

    # ── the record ───────────────────────────────────────────────────────────

    def verdict(self) -> tuple[str, Optional[str]]:
        rows = [(s.name, s.status, s.detail) for s in self.steps]
        rows += [(m["name"], m["verdict"], m["detail"]) for m in self.mode]
        if self.current:
            rows.append((self.current, "error", f"the leg was stopped during `{self.current}` (no answer was "
                                                 "recorded; the job's limit or a lost runner)"))
        if not rows:
            return "error", "the leg recorded no step"
        v = worst(r[1] for r in rows)
        why = "; ".join(f"{n}: {d}" for n, st, d in rows if st != "pass" and st == v) or None
        return v, why

    def record(self) -> dict:
        v, why = self.verdict()
        doc = {"command": "platform", "started": self.started, "verdict": v, "ok": v == "pass", "failure": why,
               "platform": self.leg.platform, "kind": self.leg.kind,
               "request": asdict(self.req) | {"suites": sorted(self.req.suites)},
               "steps": [asdict(s) | {"status": s.status} for s in self.steps],
               "teardown": asdict(self._teardown) if self._teardown else None, "mode": self.mode,
               "in_step": self.current or None, "test_url": self.leg.test_url, "node_url": self.leg.node_url,
               "info": self.leg.info, "limits_s": self.limits, "mesh": self.clock.as_record()}
        comps = comp.from_env()
        if comps is not None:
            doc["components"] = comps
        doc["board"] = board_line(doc)
        return doc

    def write(self) -> dict:
        doc = self.record()
        self.records.mkdir(parents=True, exist_ok=True)
        self.path.write_text(json.dumps(doc, indent=1, sort_keys=True, default=str) + "\n", encoding="utf-8")
        return doc

    # ── the steps ────────────────────────────────────────────────────────────

    def step(self, name: str) -> StepResult:
        limit = float(self.limits[name])
        if name == CLOCK_STEP:
            self.clock.start()
            env = self.clock.node_env()
            self.leg.node_env = {capped.IDENTITY_TTL_ENV: env[capped.IDENTITY_TTL_ENV]}
            self.clock.watchdog(self._deadline)
        if self.clock.started is not None:
            limit = min(limit, max(1.0, self.clock.remaining_s()))
        self.current = name
        self.write()
        t0 = self.now()
        outcome, detail = bounded(getattr(self.host, name), limit, self.leg, limit)
        res = StepResult(name, outcome, detail, round(self.now() - t0, 1), limit)
        self.current = ""
        self.steps.append(res)
        self.write()
        return res

    def _deadline(self) -> None:
        """The watchdog: the mesh's time is up. Everything is torn down, which ends whatever is being driven."""
        self.mode.append({"name": "deadline", "verdict": "error", "detail": f"the mesh deadline "
                          f"({self.clock.cap.minutes} min) was reached; the leg was torn down", "seconds": 0})
        self.teardown()

    def teardown(self) -> StepResult:
        """Once, whoever asks first (the watchdog, the run's end, or the job's `always()` step)."""
        with self._torn:
            if self._teardown is None:
                limit = float(self.limits[TEARDOWN])
                t0 = self.now()
                outcome, detail = bounded(self.host.teardown, limit, self.leg, limit)
                self._teardown = StepResult(TEARDOWN, outcome, detail, round(self.now() - t0, 1), limit)
            return self._teardown

    # ── the mode ─────────────────────────────────────────────────────────────

    def _remaining(self, cap: float) -> float:
        return max(1.0, min(cap, self.clock.remaining_s()))

    def _values(self) -> dict:
        return {"python": sys.executable, "platform": self.leg.platform, "kind": self.leg.kind,
                "test_url": self.leg.test_url, "node_url": self.leg.node_url, "work": str(self.leg.work),
                "evidence": str(self.leg.evidence), "records": str(self.records), "target": self.req.target,
                "model": self.req.model, **{k: str(v) for k, v in self.leg.vars.items()}}

    def _run(self, name: str, argv: list, limit: float, log: Path) -> dict:
        self.current = name
        self.write()
        t0 = self.now()
        # The engine that is running is the one the first run imports (an installed one, or this source tree).
        env = {"PYTHONPATH": os.pathsep.join(x for x in (_ENGINE_SRC, os.environ.get("PYTHONPATH", "")) if x)}
        rc, tail = (self.command or run_command)(argv, self.root, limit, log, env)
        self.current = ""
        secs = round(self.now() - t0, 1)
        if rc is None:
            return {"name": name, "verdict": "error", "outcome": TIMEOUT, "seconds": secs, "log": str(log),
                    "detail": f"TIMEOUT: no exit within its limit of {limit:.0f} s; its process group was killed"}
        return {"name": name, "verdict": "pass" if rc == 0 else ("error" if rc == 127 else "fail"),
                "outcome": PASS if rc == 0 else FAIL, "seconds": secs, "log": str(log), "rc": rc,
                "detail": "exit 0" if rc == 0 else f"exit {rc}: {tail[-600:]}"}

    def run_mode(self) -> None:
        r = self.req
        if r.mode not in LEG_MODES:
            self.mode.append({"name": f"mode {r.mode}", "verdict": "unimplemented", "seconds": 0,
                              "detail": f"mode `{r.mode}` on a platform leg is not wired; a leg runs "
                                        f"{list(LEG_MODES)}"})
            return
        if r.mode == "run" and r.model != "mock":
            self.mode.append({"name": "model", "verdict": "unimplemented", "seconds": 0,
                              "detail": f"model {r.model!r}: the card first run drives the node-only wizard; a "
                                        "with-AI first run needs the agent installed and the wizard's AI step (the "
                                        "`ai` job, requirements §2.4 item 6), not in the engine"})
            return
        if r.mode == "run":
            if not r.target:
                self.mode.append({"name": "first run", "verdict": "error", "seconds": 0,
                                  "detail": "mode `run` on a platform leg needs `target`: the destination to reach"})
                return
            argv = [sys.executable, "-m", "ciris_harness", "run", r.target, "--mode", "node",
                    "--test-url", self.leg.test_url,
                    "--record", str(self.records / f"first_run-{self.leg.platform}.json")]
            if self.leg.node_url:
                argv += ["--node-url", self.leg.node_url]
            if r.strictness != "strict":
                argv.append("--lenient")
            res = self._run(f"first run {r.target}", argv, self._remaining(FIRST_RUN_LIMIT_S),
                            self.leg.evidence / "first_run.log")
            self.mode.append(res)
            self.write()
            if res["verdict"] != "pass":
                for name in r.suites:
                    self.mode.append({"name": f"suite {name}", "verdict": "fail", "seconds": 0,
                                      "detail": "not run: the first run did not reach its destination, so there "
                                                "is no session to run it in"})
                return
        values = self._values()
        passed: set = set()
        for name, s in r.suites.items():
            unmet = [n for n in s.get("needs") or [] if n not in passed]
            if unmet:
                self.mode.append({"name": f"suite {name}", "verdict": "fail", "seconds": 0,
                                  "detail": f"not run: it needs {unmet}, which did not pass"})
                continue
            try:
                argv = expand(s["cmd"], values)
            except DeclarationError as e:
                self.mode.append({"name": f"suite {name}", "verdict": "error", "seconds": 0, "detail": str(e)})
                continue
            cap = float(s.get("timeout_minutes") or capped.CAP_MINUTES) * 60
            res = self._run(f"suite {name}", argv, self._remaining(cap), self.leg.evidence / f"suite-{name}.log")
            if s.get("report"):
                try:
                    rp = Path(expand(s["report"], values)[0])
                    res["report"] = str(rp) if rp.is_file() else None
                except DeclarationError as e:
                    res["report"] = None
                    res["detail"] += f"; report: {e}"
            self.mode.append(res)
            if res["verdict"] == "pass":
                passed.add(name)
            self.write()
        if not r.suites and r.mode == "suite":
            self.mode.append({"name": "suites", "verdict": "error", "seconds": 0,
                              "detail": "mode `suite`, and the run spec declares no suite for this leg "
                                        "(`suites.<name>.legs`)"})

    # ── all of it ────────────────────────────────────────────────────────────

    def run(self) -> dict:
        self.leg.work.mkdir(parents=True, exist_ok=True)
        self.leg.evidence.mkdir(parents=True, exist_ok=True)
        try:
            for name in STEPS:
                if self.step(name).outcome != PASS:
                    break
            else:
                self.run_mode()
        except Exception as e:  # noqa: BLE001 — the engine's own failure is still a record, and still a teardown
            self.current = ""
            self.mode.append({"name": "engine", "verdict": "error", "seconds": 0, "detail": f"{type(e).__name__}: {e}"})
        finally:
            self.current = ""
            self.teardown()
            self.clock.end("deadline" if any(m["name"] == "deadline" for m in self.mode) else "done")
            doc = self.write()
        return doc


def board_line(doc: dict) -> str:
    """`android: FAIL · boot 212s · install 40s · node 6s · launch TIMEOUT at 600s · server v0.6.7 · mesh 640/3600 s`
    — the one line a reader scans five of."""
    parts = [f"{doc['platform']}: {str(doc['verdict']).upper()}"]
    for s in doc.get("steps") or []:
        parts.append(f"{s['name']} {s['seconds']:.0f}s" if s["outcome"] == PASS else
                     f"{s['name']} {s['outcome'].upper()}" + (f" at {s['limit_s']:.0f}s" if s["outcome"] == TIMEOUT
                                                              else ""))
    if doc.get("in_step"):
        parts.append(f"stopped in {doc['in_step']}")
    for m in doc.get("mode") or []:
        parts.append(f"{m['name']} {str(m['verdict']).upper()}" + (f" {m['seconds']:.0f}s" if m.get("seconds") else ""))
    td = doc.get("teardown")
    if td and td["outcome"] != PASS:
        parts.append(f"teardown {td['outcome'].upper()}")
    server = ((doc.get("components") or {}).get("server") or {})
    if server.get("version"):
        parts.append(f"server {server['version']}")
    mesh = doc.get("mesh") or {}
    if mesh.get("started"):
        parts.append(f"mesh {mesh.get('held_s', 0):.0f}/{mesh.get('cap_s')} s")
    return " · ".join(parts)


# ─── the command line ────────────────────────────────────────────────────────

def _server_vars(env: Optional[dict] = None) -> dict:
    """The run's server, for a consumer's setup hook and build line: HARNESS_SERVER_VERSION (the tag a binary is
    downloaded by), HARNESS_SERVER_PYPI (X.Y.Z), HARNESS_SERVER_CANDIDATE (true for a `test-X.Y.Z-<8 hex>`)."""
    s = ((comp.from_env(env) or {}).get("server") or {})
    tag = str(s.get("version") or "")
    m = comp.CANDIDATE_RE.match(tag)
    pypi = m.group(1) if m else tag[1:] if comp.TAG_RE.match(tag) else tag
    return {"HARNESS_SERVER_VERSION": tag, "HARNESS_SERVER_PYPI": pypi,
            "HARNESS_SERVER_CANDIDATE": "true" if m else "false"}


def _declaration(cfg: hc.HarnessConfig) -> Optional[dict]:
    return load_declaration(cfg.platform_legs) if cfg.platform_legs is not None else None


def _write(records: Path, platform: str, verdict: str, why: str, extra: Optional[dict] = None) -> dict:
    doc = {"command": "platform", "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "verdict": verdict,
           "ok": verdict == "pass", "failure": why, "platform": platform, **(extra or {})}
    comps = comp.from_env()
    if comps is not None:
        doc["components"] = comps
    doc.setdefault("board", f"{platform}: {verdict.upper()} · {why}")
    records.mkdir(parents=True, exist_ok=True)
    (records / f"platform-{platform}.json").write_text(json.dumps(doc, indent=1, sort_keys=True, default=str) + "\n",
                                                        encoding="utf-8")
    return doc


def _summary(path: Optional[str], line: str) -> None:
    if path:
        with Path(path).open("a", encoding="utf-8") as fh:
            fh.write(f"- {line}\n")


def cmd_declare(args) -> int:
    cfg = hc.current()
    decl = _declaration(cfg)
    body = ((decl or {}).get("legs") or {}).get(args.platform)
    out = {"declared": "true" if body is not None else "false", "kind": KIND[args.platform],
           "java": (decl or {}).get("java", "") if body is not None else "",
           "build": "true" if body is not None and body.get("build") else "false"}
    env = {"HARNESS_PLATFORM": args.platform, "HARNESS_LEG_KIND": KIND[args.platform], **_server_vars()}
    if body is None:
        why = (f"the consumer's manifest names no `platform_legs` declaration" if decl is None else
               f"the consumer's platform declaration has no `{args.platform}` leg")
        _write(Path(args.records), args.platform, "unimplemented", why)
        print(f"{args.platform}: unimplemented ({why})")
    if args.github_output:
        with Path(args.github_output).open("a", encoding="utf-8") as fh:
            fh.writelines(f"{k}={v}\n" for k, v in out.items())
    if args.github_env:
        with Path(args.github_env).open("a", encoding="utf-8") as fh:
            fh.writelines(f"{k}={v}\n" for k, v in env.items())
    print(json.dumps({"outputs": out, "env": env}, indent=1, sort_keys=True))
    return 0


def cmd_build(args) -> int:
    cfg = hc.current()
    body = ((_declaration(cfg) or {}).get("legs") or {}).get(args.platform) or {}
    if not body.get("build"):
        print(f"{args.platform}: no build command ({body.get('why') or 'not declared'})")
        return 0
    argv = expand_env(body["build"])
    cwd = (cfg.manifest.parent if cfg.manifest else Path.cwd()) / body.get("cwd", ".")
    print(f"{args.platform}: build in {cwd}: {' '.join(argv)}", flush=True)
    res = fetch_retry.run(argv, str(cwd))
    if res.rc != 0:
        why = f"the build failed (exit {res.rc}" + (f", after {res.retried} fetch retr{'y' if res.retried == 1 else 'ies'}"
                                                   if res.retried else "") + ")"
        _write(Path(args.records), args.platform, "fail", why,
               {"build": {"argv": argv, "attempts": [asdict(a) for a in res.attempts]}})
        _summary(args.summary, f"{args.platform}: FAIL · {why}")
    return res.rc


def _host(platform: str) -> PlatformHost:
    factory = ports.need("platform")
    host = factory(platform)
    missing = [m for m in (*STEPS, TEARDOWN) if not callable(getattr(host, m, None))]
    if missing:
        raise hc.HarnessError(f"the host's platform adapter for {platform} lacks {missing}")
    return host


def _leg(args, platform: str) -> Leg:
    return Leg(platform, Path(args.work) / platform, Path(args.evidence) / platform)


def cmd_run(args) -> int:
    from ciris_harness import run_spec  # noqa: PLC0415
    chunk = json.loads(args.leg or "{}")
    platform = chunk.get("platform", "")
    records = Path(args.records)
    try:
        if platform not in KIND:
            raise hc.HarnessError(f"the leg names platform {platform!r}, not one of {list(PLATFORMS)}")
        cfg = hc.current()
        decl = _declaration(cfg)
        if ((decl or {}).get("legs") or {}).get(platform) is None:
            doc = _write(records, platform, "unimplemented", "the consumer declares no such leg "
                         "(manifest member `platform_legs`)")
            print(doc["board"])
            return 0
        spec = run_spec.load(run_spec.find(args.spec, cfg.runs, Path.cwd())) if args.spec else None
        req = Request(mode=chunk.get("mode", "run"), target=chunk.get("target", ""), strictness=args.strictness,
                      model=args.model, suites=platform_suites(spec, platform))
        host = _host(platform)
        run = LegRun(host, _leg(args, platform), req, records, capped.MeshClock.from_env(),
                     limits=limits_for(platform, decl))
    except (hc.HarnessError, run_spec.SpecError, ValueError) as e:
        doc = _write(records, platform or "unknown", "error", f"{type(e).__name__}: {e}")
        print(doc["board"], file=sys.stderr)
        _summary(args.summary, doc["board"])
        return 1
    doc = run.run()
    print(doc["board"])
    _summary(args.summary, doc["board"])
    return 0 if doc["verdict"] in ("pass", "unimplemented") else 1


def cmd_teardown(args) -> int:
    """The job's `always()` step: the host's teardown once more (it must tolerate a second call), and a record when
    the leg never wrote one (a setup step, the hook or the build failed before the leg started)."""
    chunk = json.loads(args.leg or "{}")
    platform = chunk.get("platform", "")
    if platform not in KIND:
        print(f"teardown: no platform in the leg {chunk!r}")
        return 0
    records = Path(args.records)
    if not (records / f"platform-{platform}.json").is_file():
        _write(records, platform, "error", "the leg never started: a step before the bring-up failed "
               "(setup, the consumer's hook or the build); see the job log")
    try:
        host = _host(platform)
    except hc.HarnessError as e:
        print(f"teardown: no host adapter ({e})")
        return 0
    leg = _leg(args, platform)
    limit = float(LIMITS_S[KIND[platform]][TEARDOWN])
    outcome, detail = bounded(host.teardown, limit, leg, limit)
    print(f"teardown {platform}: {outcome}" + (f" ({detail})" if detail else ""))
    return 0


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(prog="ciris-harness platform", description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    d = sub.add_parser("declare")
    d.add_argument("--platform", choices=PLATFORMS, required=True)
    d.add_argument("--records", default="records")
    d.add_argument("--github-output")
    d.add_argument("--github-env")
    b = sub.add_parser("build")
    b.add_argument("--platform", choices=PLATFORMS, required=True)
    b.add_argument("--records", default="records")
    b.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY") or None)
    for name in ("run", "teardown"):
        p = sub.add_parser(name)
        p.add_argument("--leg", required=True, help="the matrix leg, as JSON")
        p.add_argument("--records", default="records")
        p.add_argument("--evidence", default="evidence")
        p.add_argument("--work", default=os.environ.get("RUNNER_TEMP", ".") + "/harness")
        if name == "run":
            p.add_argument("--spec", default=os.environ.get("HARNESS_SPEC", ""))
            p.add_argument("--strictness", default=os.environ.get("HARNESS_STRICTNESS", "strict"),
                           choices=("strict", "lenient", "report"))
            p.add_argument("--model", default=os.environ.get("HARNESS_MODEL", "mock"))
            p.add_argument("--summary", default=os.environ.get("GITHUB_STEP_SUMMARY") or None)
    args = ap.parse_args(argv)
    return {"declare": cmd_declare, "build": cmd_build, "run": cmd_run, "teardown": cmd_teardown}[args.cmd](args)


if __name__ == "__main__":
    raise SystemExit(main())
