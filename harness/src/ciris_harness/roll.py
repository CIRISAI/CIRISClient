"""`mode: roll` (H5): the long jump. A from-version (a released component, or a captured fixture) lays down a home;
the to-version boots THE SAME home; the consumer's log deny patterns and its own state check are the oracle.

    roll:
      component: server                         # the component that rolls (its `from` is resolved like any other)
      from: "pypi:0.5.240"                      # a component form; the `target` input overrides it in roll mode
      # or, instead of `from`, a captured home:
      fixture: {artifact: upgrade-fixture-2.9.0-x, run_id: "123"}       # an artifact of the consumer's repository
      fixture: {pick: "python3 tools/dev/pick_upgrade_fixture.py {artifacts}"}   # the consumer picks one from a listing
      fixture: {url: "https://...zip", sha256: "<64 hex>"}
      setup: ["python -m pip install -r requirements.txt"]   # before the clock (bring-up), in the checkout
      prepare: "..."                            # after the home is laid down, before the baseline (the agent's copy)
      boot:                                     # how a version boots; `from_boot` / `to_boot` override per side
        cmd: "{bin} --home {home} --key-id longjump-node"
        env: {CIRIS_ENVIRONMENT: production}
        ready: "compose phase.*(transport|read_api|serve)|listening|bound"   # a log line, and/or
        ready_url: "http://127.0.0.1:{port}/v1/system/health"
        timeout_s: 300
      baseline: "python tools/release/check_longjump_state.py --home {home} --emit-baseline"   # prints BASELINE=<v>
      check: "python tools/release/check_longjump_state.py --home {home} --baseline {baseline}"
      deny: ["checksum mismatch", "divergent", "RuntimeError", "Traceback"]   # in the TO version's log: fail

THE STEPS. (1) the home: the from-version is installed (install.install_one, in its own venv) and booted on a new
home under the work directory until it is ready, then stopped (SIGTERM); or the fixture is fetched (sha256 checked
for a URL) and unpacked there. `prepare` runs. (2) `baseline` runs and its `BASELINE=` line is kept. (3) the
to-version (the run's own component, installed by the mesh job; `{bin}` is its console script, or the consumer's
command when `to_boot.cmd` names none) boots the same home; a `deny` pattern in its log is a FAIL naming the line,
never-ready is a FAIL, and ready is then stopped. (4) `check` runs with `{baseline}`; exit 0 is the pass.

The mesh clock starts at the first boot. Every process is in its own group, registered for teardown, and the home
is under the work directory. Slots: {bin}, {python}, {home}, {port} (a free port from the native provider's plan),
{work}, {baseline}, {artifacts} (the pick's listing). A slot the side does not have is an error naming it; a side
whose component could not be installed (a `build:` form) makes the run `unimplemented`, naming why.
"""

from __future__ import annotations

import hashlib
import io
import json
import os
import re
import shlex
import signal
import subprocess
import time
import zipfile
from pathlib import Path
from typing import Callable, Optional

from ciris_harness import components as comp
from ciris_harness import install as inst
from ciris_harness import native
from ciris_harness import run_record as rr
from ciris_harness import suite as su
from ciris_harness import teardown as td

ROLL_KEYS = {"component", "from", "fixture", "setup", "prepare", "boot", "from_boot", "to_boot", "baseline", "check",
             "deny"}
SETUP_TIMEOUT_S = 1800
BOOT_KEYS = {"cmd", "env", "ready", "ready_url", "timeout_s"}
FIXTURE_KEYS = {"artifact", "run_id", "pick", "url", "sha256"}
DEFAULT_TIMEOUT_S = 300.0


class RollError(ValueError):
    """A roll declaration that cannot run; the message names the member."""


def validate(doc, where: str = "run spec") -> dict:
    w = f"{where}: roll"
    if not isinstance(doc, dict):
        raise RollError(f"{w} is a mapping")
    bad = sorted(set(doc) - ROLL_KEYS)
    if bad:
        raise RollError(f"{w}: unknown member(s) {bad}; a roll has {sorted(ROLL_KEYS)}")
    if doc.get("component", "server") not in ("server", "agent"):
        raise RollError(f"{w}: component is server or agent, not {doc.get('component')!r}")
    if ("from" in doc) == ("fixture" in doc):
        raise RollError(f"{w}: exactly one of `from` (a released version) and `fixture` (a captured home)")
    if "from" in doc:
        comp.form_of(doc.get("component", "server"), str(doc["from"]))       # a ResolveError names it
    fx = doc.get("fixture")
    if fx is not None:
        if not isinstance(fx, dict) or set(fx) - FIXTURE_KEYS:
            raise RollError(f"{w}.fixture has {sorted(FIXTURE_KEYS)}, not {fx!r}")
        kinds = [k for k in ("artifact", "pick", "url") if fx.get(k)]
        if len(kinds) > 1 or (fx.get("url") and not re.match(r"^[0-9a-f]{64}$", str(fx.get("sha256", "")))):
            raise RollError(f"{w}.fixture is one of artifact, pick, or url with sha256; got {sorted(fx)}")
    for side in ("boot", "from_boot", "to_boot"):
        b = doc.get(side)
        if b is not None and (not isinstance(b, dict) or set(b) - BOOT_KEYS):
            raise RollError(f"{w}.{side} has {sorted(BOOT_KEYS)}, not {b!r}")
    for side in (("from", "to") if "from" in doc else ("to",)):
        b = {**(doc.get("boot") or {}), **(doc.get(f"{side}_boot") or {})}
        if not b.get("cmd"):
            raise RollError(f"{w}: `boot.cmd` (or `{side}_boot.cmd`) says how the {side}-version boots")
        if not (b.get("ready") or b.get("ready_url")):
            raise RollError(f"{w}: the {side}-version needs `ready` (a log pattern) or `ready_url` to say it is up")
    deny = doc.get("deny") or []
    if not isinstance(deny, list) or not all(isinstance(x, str) and x for x in deny):
        raise RollError(f"{w}.deny is a list of patterns")
    for x in deny:
        try:
            re.compile(x)
        except re.error as e:
            raise RollError(f"{w}.deny {x!r} is not a pattern ({e})") from None
    setup = doc.get("setup") or []
    if not isinstance(setup, list) or not all(isinstance(x, str) and x.strip() for x in setup):
        raise RollError(f"{w}.setup is a list of commands")
    for k in ("prepare", "baseline", "check"):
        if k in doc and not (isinstance(doc[k], str) and doc[k].strip()):
            raise RollError(f"{w}.{k} is a command")
    if not doc.get("check"):
        raise RollError(f"{w}: `check` is the oracle (the consumer's state check); a roll without one proves "
                        "liveness only")
    return doc


def from_spec_value(doc: dict, target: str = "") -> Optional[str]:
    """The from-version's component spec: the `target` input when it is a component form, else the spec's."""
    if "fixture" in doc:
        return None
    if target:
        comp.form_of(doc.get("component", "server"), target)
        return target
    return str(doc["from"])


# ── fixtures ─────────────────────────────────────────────────────────────────

def _gh(*args: str, timeout: float = 600) -> subprocess.CompletedProcess:
    return subprocess.run(["gh", *args], capture_output=True, text=True, timeout=timeout)


def list_artifacts(repo: str, gh: Callable = _gh, pages: int = 4) -> list:
    """The newest 100 artifacts of `repo`, as four pages of 25, each retried (the agent's lesson: the endpoint
    intermittently returns truncated JSON at larger pages). A page that still fails is an error, never a shorter
    list."""
    out: list = []
    for page in range(1, pages + 1):
        for attempt in range(5):
            got = gh("api", f"repos/{repo}/actions/artifacts?per_page=25&page={page}", "--jq", ".artifacts")
            try:
                rows = json.loads(got.stdout) if got.returncode == 0 else None
            except ValueError:
                rows = None
            if isinstance(rows, list):
                out += rows
                break
            time.sleep(min(3 * (attempt + 1), 15))
        else:
            raise RollError(f"could not list the artifacts of {repo} (page {page}) after 5 attempts")
    return out


def fetch_fixture(fx: dict, home: Path, work: Path, *, target: str = "", repo: str = "", gh: Callable = _gh,
                  fetch: Callable = comp.fetch, run_cmd: Callable = None, root: Path = Path(".")) -> dict:
    """Lay a captured home down at `home`. Returns what was fetched, for the record."""
    home.mkdir(parents=True, exist_ok=True)
    name, run_id = fx.get("artifact") or "", str(fx.get("run_id") or "")
    if target:                                      # the input names the artifact: `<name>` or `<run id>/<name>`
        run_id, _, name = target.rpartition("/") if "/" in target else ("", "", target)
    if fx.get("url") and not target:
        data = fetch(fx["url"])
        got = hashlib.sha256(data).hexdigest()
        if got != fx["sha256"]:
            raise RollError(f"fixture {fx['url']} has sha256 {got}, not the {fx['sha256']} the spec names")
        zipfile.ZipFile(io.BytesIO(data)).extractall(home)
        return {"kind": "url", "url": fx["url"], "sha256": got}
    if not name and fx.get("pick"):
        rows = list_artifacts(repo, gh)
        listing = work / "artifacts.json"
        listing.write_text(json.dumps(rows), encoding="utf-8")
        argv = shlex.split(su.expand(fx["pick"], {"artifacts": str(listing), "work": str(work)}, "roll.fixture.pick"))
        got = (run_cmd or _capture)(argv, root)
        name = (got.stdout or "").strip().splitlines()[-1].strip() if (got.stdout or "").strip() else ""
        if got.returncode != 0 or not name:
            raise RollError(f"the fixture pick printed no artifact name (exit {got.returncode}); with none, the "
                            "long jump is untested and the run cannot pretend otherwise")
    if not name:
        raise RollError("no fixture: name one (the `target` input, or roll.fixture.artifact) or give a `pick`")
    args = ["run", "download", *([run_id] if run_id else []), "-n", name, "-D", str(home)]
    got = gh(*args, *(["-R", repo] if repo else []))
    if got.returncode != 0:
        raise RollError(f"gh run download {name}: {(got.stderr or got.stdout)[-400:]}")
    return {"kind": "artifact", "artifact": name, "run_id": run_id or None}


def _capture(argv: list, cwd: Path, env: Optional[dict] = None, timeout: float = 600) -> subprocess.CompletedProcess:
    return subprocess.run(argv, cwd=cwd, env=env, capture_output=True, text=True, timeout=timeout)


# ── one boot ─────────────────────────────────────────────────────────────────

def boot(side: str, b: dict, values: dict, env: dict, root: Path, log: Path, state: Path, deny=(),
         on_start: Optional[Callable] = None) -> dict:
    """Start one side on the home, wait for ready (or a deny line), stop it. Returns {ok, why, secs, ...}."""
    argv = shlex.split(su.expand(b["cmd"], values, f"roll.{side}.cmd"))
    benv = {**env, **{k: su.expand(str(v), values, f"roll.{side}.env.{k}", quote=False)
                      for k, v in (b.get("env") or {}).items()}}
    ready = re.compile(b["ready"]) if b.get("ready") else None
    url = su.expand(b["ready_url"], values, f"roll.{side}.ready_url", quote=False) if b.get("ready_url") else ""
    deny_rx = [re.compile(x, re.I) for x in deny]
    timeout = float(b.get("timeout_s") or DEFAULT_TIMEOUT_S)
    log.parent.mkdir(parents=True, exist_ok=True)
    t0 = time.monotonic()
    with log.open("wb") as fh:
        fh.write(f"=== harness: {side} {' '.join(argv)}\n".encode("utf-8"))
        fh.flush()
        proc = subprocess.Popen(argv, cwd=root, env=benv, stdout=fh, stderr=subprocess.STDOUT,
                                start_new_session=True)
    td.register_process(state, proc.pid)
    if on_start:
        on_start()
    out: dict = {"side": side, "cmd": argv, "pid": proc.pid}
    try:
        while True:
            text = log.read_text(encoding="utf-8", errors="replace")
            hit = next((ln for ln in text.splitlines() for rx in deny_rx if rx.search(ln)), None)
            if hit:
                out.update(ok=False, why=f"the {side} version's log has a deny line: {hit[-300:]}")
                break
            if (ready and any(ready.search(ln) for ln in text.splitlines())) or \
                    (url and native.http("GET", url, timeout=2)[0] == 200):
                out.update(ok=True, why="")
                break
            if proc.poll() is not None:
                out.update(ok=False, why=f"the {side} version exited {proc.returncode} before it was ready")
                break
            if time.monotonic() - t0 > timeout:
                out.update(ok=False, why=f"the {side} version was not ready in {timeout:.0f} s")
                break
            time.sleep(0.5)
    finally:
        if proc.poll() is None:
            try:
                os.killpg(proc.pid, signal.SIGTERM)
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                os.killpg(proc.pid, signal.SIGKILL)
                proc.wait(timeout=10)
            except ProcessLookupError:
                pass
    out["secs"] = round(time.monotonic() - t0, 1)
    out["exit"] = proc.returncode
    return out


def run(doc: dict, *, work: Path, root: Path, clock, to: inst.Installed, frm: Optional[inst.Installed],
        target: str = "", repo: str = "", env: Optional[dict] = None, ports: Optional[native.PortPlan] = None,
        state: Optional[Path] = None, gh: Callable = _gh, fetch: Callable = comp.fetch,
        arm: Optional[Callable] = None) -> dict:
    """The long jump. Returns record fields with `verdict` (pass, fail, unimplemented, error) and `failure`."""
    state = Path(state or work)
    base = {k: v for k, v in dict(os.environ if env is None else env).items() if k != "CIRIS_NODE_IDENTITY_TTL_S"}
    secrets = rr.env_secrets(base)
    rw = Path(work) / "roll"
    home = rw / "home"
    td.register_home(state, home)
    ports = ports or native.PortPlan()
    rec: dict = {"roll": {"component": doc.get("component", "server"), "home": str(home), "phases": []}}
    phases = rec["roll"]["phases"]

    def done(verdict: str, why: str = "") -> dict:
        rec["roll"]["logs"] = {p.name: [rr.scrub_text(x, secrets) for x in
                                        p.read_text(encoding="utf-8", errors="replace").splitlines()[-40:]]
                               for p in sorted(rw.glob("*.log"))}
        return {**rr.scrub(rec, secrets), "verdict": verdict, "failure": why or None}

    def started() -> None:
        first = clock.started is None
        clock.start()
        if first and arm:
            arm()

    def side_values(i: Optional[inst.Installed], port: int, extra: Optional[dict] = None) -> dict:
        v = {"home": str(home), "port": port, "work": str(rw)}
        if i is not None and i.usable:
            v.update(bin=i.bin or su.Unavailable(f"{i.name} installed no console script"), python=i.python)
        elif i is not None:
            why = i.note or i.status
            v.update(bin=su.Unavailable(why), python=su.Unavailable(why))
        return {**v, **(extra or {})}

    for side, i in (("to", to), ("from", frm)):
        if i is not None and not i.usable:
            b = {**(doc.get("boot") or {}), **(doc.get(f"{side}_boot") or {})}
            if "{bin}" in b.get("cmd", "") or "{python}" in b.get("cmd", ""):
                return done("unimplemented" if i.status in (inst.UNIMPLEMENTED, inst.UNUSED) else "error",
                            f"the {side}-version is {i.status}: {i.note}")
    rw.mkdir(parents=True, exist_ok=True)
    try:
        for cmd in doc.get("setup") or []:           # bring-up: before the clock
            argv = shlex.split(su.expand(cmd, {"work": str(rw)}, "roll.setup"))
            got = _capture(argv, root, base, timeout=SETUP_TIMEOUT_S)
            phases.append({"side": "setup", "cmd": argv, "exit": got.returncode})
            if got.returncode != 0:
                return done("error", f"roll.setup `{' '.join(argv)[:120]}` exited {got.returncode}: "
                                     f"{(got.stderr or got.stdout)[-300:]}")
        if "fixture" in doc:
            rec["roll"]["fixture"] = fetch_fixture(doc["fixture"], home, rw, target=target, repo=repo, gh=gh,
                                                   fetch=fetch, root=root)
        else:
            b = {**(doc.get("boot") or {}), **(doc.get("from_boot") or {})}
            started()                                   # the clock starts at the first boot
            got = boot("from", b, side_values(frm, ports.take()), clock.node_env(base), root, rw / "from.log",
                       state)
            phases.append(got)
            if not got["ok"]:
                return done("error", f"the from-version could not lay down a home: {got['why']}")
            if not any(home.rglob("*")):
                return done("error", "the from-version left the home empty: there is nothing to upgrade")
        vals = {"home": str(home), "work": str(rw)}
        for k in ("prepare", "baseline"):
            if doc.get(k):
                argv = shlex.split(su.expand(doc[k], vals, f"roll.{k}"))
                got = _capture(argv, root, base)
                phases.append({"side": k, "cmd": argv, "exit": got.returncode,
                               "out": rr.scrub_text((got.stdout or "")[-1500:], secrets)})
                if got.returncode != 0:
                    return done("error", f"roll.{k} exited {got.returncode}: {(got.stderr or got.stdout)[-300:]}")
                if k == "baseline":
                    line = next((x for x in (got.stdout or "").splitlines() if x.startswith("BASELINE=")), None)
                    vals["baseline"] = line.split("=", 1)[1] if line else ""
                    rec["roll"]["baseline"] = rr.scrub_text(vals["baseline"], secrets)
        b = {**(doc.get("boot") or {}), **(doc.get("to_boot") or {})}
        started()
        got = boot("to", b, side_values(to, ports.take(), vals), clock.node_env(base), root, rw / "to.log", state,
                   deny=doc.get("deny") or [], on_start=None)
        phases.append(got)
        if not got["ok"]:
            return done("fail", got["why"])
        argv = shlex.split(su.expand(doc["check"], {**vals, "baseline": vals.get("baseline", "")}, "roll.check"))
        got = _capture(argv, root, base)
        phases.append({"side": "check", "cmd": argv, "exit": got.returncode,
                       "out": rr.scrub_text(((got.stdout or "") + (got.stderr or ""))[-2000:], secrets)})
        if got.returncode != 0:
            return done("fail", f"the state check failed (exit {got.returncode}): "
                                f"{((got.stdout or '') + (got.stderr or '')).strip()[-300:]}")
        return done("pass")
    except su.UnavailableSlot as e:
        return done("unimplemented", str(e))
    except (RollError, su.SuiteError, comp.ResolveError, OSError, subprocess.SubprocessError) as e:
        return done("error", f"{type(e).__name__}: {e}")
