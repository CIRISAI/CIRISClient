"""The suite port (H4): a consumer's own test command, run against the components this run pinned, inside the capped
mesh window, its report ingested into the run record.

A run spec declares suites by name:

    suites:
      native:
        cmd: "python3 -m harness.native {target} --binary {server_bin} --work {work} {known_red_flag}"
        report: "{work}/report.json"         # a glob is allowed: the newest match is read
        format: native                        # native | junit | json | agent
        redact: [token]                       # member names redacted by key, beside the ones every record redacts
        ports: [4600, 4799]                   # the ports the suite itself takes (native: this is its default)
        setup: ["python3 -m pip install -r requirements.txt"]   # before the mesh clock: bring-up does not count
        env: {RUST_LOG: info}
        cwd: "."                              # relative to the consumer's checkout
        timeout_minutes: 40                   # the suite's own limit inside the mesh window (an `error` past it)
        needs: [other]                        # run only when these suites (declared before it) passed

A suite with `legs:` is a PLATFORM suite (platform_leg.py runs it on the app legs, with the same `cmd`, `report`,
`says`, `timeout_minutes`, `needs`); the mesh job runs only the suites without `legs`.

THE COMMAND is split like a shell line (`shlex`) and run with no shell. `{name}` slots are filled from the run:
`target`, `work` (the suite's own empty directory), `server_bin`, `server_python`, `agent_bin`, `agent_python`
(from components.install), `topology`, `known_red_flag` (`--include-known-red` when the run asked for it, else
nothing), `port_lo`, `port_hi`, `seed`, and `nodes` (a JSON file of the nodes the native provider started, when it
started any). A slot the run has no value for is an error naming it; a slot whose component could not be installed
makes the suite `unimplemented`, naming why. The process runs in its own process group, registered for teardown,
with `CIRIS_NODE_IDENTITY_TTL_S` set from the mesh clock, and is stopped at the mesh deadline (an `error`).

THE VERDICT (requirements §2.6). native: PASS pass, SKIPPED unimplemented (with its reason), FAIL fail, BROKEN and
CRASH error, UNREALIZABLE (exit 2) error; a FIXED step is `fail` under `strict` (take the known_red mark off), and
KNOWN_RED steps are listed by issue, never counted as a pass of the step. agent (tools/qa_runner `--json`): a
result whose status says PASS is pass, SKIP is unimplemented, anything else fail; its incidents gate "CANNOT
CERTIFY" (the log was unreadable) is error, and a failed gate is fail. junit: testcase with <failure> fail,
<error> error, <skipped> unimplemented. json: {"verdict": ...} and/or {"tests": [{"name", "status"}]}. A report
with nothing in it is `error`: a parser that finds nothing where a report should be fails loudly.

REDACTION. Everything ingested goes through run_record.scrub: by KEY (token, secret, password, authorization, api
key, ... and the suite's own `redact:` names) and by VALUE (every string found under such a key, and the value of
every secret-named environment variable, wherever else it appears). CIRISServer#977 is why: a report.json carried
each node's bearer under `nodes.<n>.token`.
"""

from __future__ import annotations

import glob
import json
import os
import shlex
import signal
import subprocess
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, Optional

from ciris_harness import run_record as rr
from ciris_harness import teardown as td

FORMATS = ("native", "junit", "json", "agent")
SUITE_KEYS = {"cmd", "report", "format", "redact", "env", "setup", "cwd", "ports", "says", "timeout_minutes", "needs"}
#: The ports CIRISServer's harness/native takes for its own nodes (harness/native/mesh.py PORT_LO, PORT_HI).
NATIVE_PORTS = (4600, 4799)
STATUSES = ("pass", "fail", "unimplemented", "error")
ORDER = ("error", "fail", "unimplemented", "pass")
NATIVE = {"PASS": "pass", "SKIPPED": "unimplemented", "FAIL": "fail", "BROKEN": "error", "CRASH": "error",
          "UNREALIZABLE": "error"}
SETUP_TIMEOUT_S = 1800
TAIL = 60


class SuiteError(ValueError):
    """A suite declaration or a slot the run cannot fill; the message names it."""


class Unavailable(str):
    """A slot value that does not exist in this run, carrying why (an install that is unimplemented)."""


def worst(statuses) -> str:
    s = set(statuses)
    return next((x for x in ORDER if x in s), "error")


@dataclass
class Suite:
    name: str
    cmd: str
    report: str
    format: str
    redact: tuple = ()
    env: dict = field(default_factory=dict)
    setup: tuple = ()
    cwd: str = "."
    ports: Optional[tuple] = None
    timeout_minutes: Optional[float] = None
    needs: tuple = ()

    @property
    def port_range(self) -> Optional[tuple]:
        if self.ports:
            return tuple(self.ports)
        return NATIVE_PORTS if self.format == "native" else None


def validate(name: str, body, where: str = "run spec") -> Suite:
    """One `suites:` entry, strictly: an unknown member, a wrong shape, an unknown format each fail by name."""
    w = f"{where}: suites.{name}"
    if not isinstance(body, dict):
        raise SuiteError(f"{w}: a mapping with cmd, report and format")
    bad = sorted(set(body) - SUITE_KEYS)
    if bad:
        raise SuiteError(f"{w}: unknown member(s) {bad}; a suite has {sorted(SUITE_KEYS)}")
    for k in ("cmd", "report", "format"):
        if not isinstance(body.get(k), str) or not body[k].strip():
            raise SuiteError(f"{w}: `{k}` is a non-empty string")
    if body["format"] not in FORMATS:
        raise SuiteError(f"{w}: format is one of {list(FORMATS)}, not {body['format']!r}")
    red = body.get("redact") or []
    if not isinstance(red, list) or not all(isinstance(x, str) and x for x in red):
        raise SuiteError(f"{w}: `redact` is a list of member names")
    env = body.get("env") or {}
    if not isinstance(env, dict) or not all(isinstance(v, (str, int, float)) for v in env.values()):
        raise SuiteError(f"{w}: `env` maps names to strings")
    setup = body.get("setup") or []
    if not isinstance(setup, list) or not all(isinstance(x, str) and x.strip() for x in setup):
        raise SuiteError(f"{w}: `setup` is a list of commands")
    ports = body.get("ports")
    if ports is not None and not (isinstance(ports, list) and len(ports) == 2
                                  and all(isinstance(p, int) and not isinstance(p, bool) for p in ports)
                                  and 1024 <= ports[0] <= ports[1] <= 65535):
        raise SuiteError(f"{w}: `ports` is [lo, hi], 1024 <= lo <= hi <= 65535, not {ports!r}")
    tm = body.get("timeout_minutes")
    if tm is not None and (isinstance(tm, bool) or not isinstance(tm, (int, float)) or tm <= 0):
        raise SuiteError(f"{w}: `timeout_minutes` is a positive number, not {tm!r}")
    needs = body.get("needs") or []
    if not isinstance(needs, list) or not all(isinstance(x, str) for x in needs):
        raise SuiteError(f"{w}: `needs` is a list of suite names")
    return Suite(name, body["cmd"], body["report"], body["format"], tuple(red),
                 {k: str(v) for k, v in env.items()}, tuple(setup), str(body.get("cwd") or "."),
                 tuple(ports) if ports else None, float(tm) if tm else None, tuple(needs))


def from_spec(spec: dict, where: str = "run spec") -> list[Suite]:
    """The mesh job's suites: those without `legs:` (a suite with `legs` is a platform leg's, platform_leg.py)."""
    suites = spec.get("suites") or {}
    if not isinstance(suites, dict):
        raise SuiteError(f"{where}: `suites` maps a suite name to {{cmd, report, format}}")
    out = [validate(str(n), b, where) for n, b in suites.items() if not (isinstance(b, dict) and "legs" in b)]
    names = [x.name for x in out]
    for x in out:
        bad = [n for n in x.needs if n not in names[:names.index(x.name)]]
        if bad:
            raise SuiteError(f"{where}: suites.{x.name}.needs names {bad}, not mesh suites declared before it")
    return out


def expand(template: str, values: dict, what: str, quote: bool = True) -> str:
    """`{slot}` filled from `values`, each value shell-quoted (`quote`, for a command line); `{{` and `}}` are a
    literal brace (`find ... -exec cp {{}} ...`). An empty value is `''` on a command line, so `--baseline {baseline}`
    still passes an argument, except a slot named `*_flag`, which vanishes. An unknown slot fails by name; an
    Unavailable one raises UnavailableSlot carrying its reason (the caller makes that `unimplemented`)."""
    out, i, n = [], 0, len(template)
    while i < n:
        ch = template[i]
        if ch in "{}" and template[i:i + 2] in ("{{", "}}"):
            out.append(ch)
            i += 2
            continue
        if ch == "}":
            raise SuiteError(f"{what}: a lone `}}` in {template!r} (write `}}}}` for a literal one)")
        if ch != "{":
            out.append(ch)
            i += 1
            continue
        k = template.find("}", i)
        if k < 0:
            raise SuiteError(f"{what}: an unclosed `{{` in {template!r}")
        slot = template[i + 1:k]
        if slot not in values:
            raise SuiteError(f"{what}: `{{{slot}}}` is not a value this run has ({', '.join(sorted(values))})")
        v = values[slot]
        if isinstance(v, Unavailable):
            raise UnavailableSlot(slot, str(v))
        if not quote:
            out.append(str(v))
        elif str(v) == "":
            out.append("" if slot.endswith("_flag") else "''")
        else:
            out.append(shlex.quote(str(v)))
        i = k + 1
    return "".join(out)


class UnavailableSlot(SuiteError):
    def __init__(self, slot: str, why: str):
        super().__init__(f"`{{{slot}}}`: {why}")
        self.slot, self.why = slot, why


# ── ingest ────────────────────────────────────────────────────────────────────

def _decode_tail(text: str, marker: str) -> Optional[dict]:
    """The JSON object after the last `marker` in `text` (a native suite prints `═══ VERDICT {...}` when it wrote
    no report: a SKIPPED fold, an UNREALIZABLE topology)."""
    dec = json.JSONDecoder()
    at = text.rfind(marker) if marker else -1
    starts = [text.find("{", at)] if at >= 0 else []
    starts += [i for i in range(len(text)) if text.startswith('{"verdict"', i)]
    for s in reversed([x for x in starts if x >= 0]):
        try:
            doc, _ = dec.raw_decode(text[s:])
        except ValueError:
            continue
        if isinstance(doc, dict) and "verdict" in doc:
            return doc
    return None


def ingest_native(doc: Optional[dict], stdout: str, exit_code: Optional[int], strictness: str) -> dict:
    src = "report"
    if doc is None:
        doc, src = _decode_tail(stdout, "═══ VERDICT"), "stdout"
    if doc is None:
        return {"verdict": "error", "why": f"no report and no verdict printed (exit {exit_code})", "tests": []}
    top = str(doc.get("verdict"))
    v = NATIVE.get(top)
    steps = [s for s in doc.get("steps") or [] if isinstance(s, dict)]
    tests = [{"name": s.get("step"), "status": s.get("verdict"),
              "verdict": {"FAIL": "fail", "FIXED": "fail" if strictness == "strict" else "pass",
                          "KNOWN_RED": "known_red", "SKIPPED": "unimplemented", "BROKEN": "error"}[s["verdict"]],
              "why": s.get("means") or s.get("why") or s.get("note") or s.get("error") or s.get("issue")}
             for s in steps if s.get("verdict") in ("FAIL", "FIXED", "KNOWN_RED", "SKIPPED", "BROKEN")]
    fixed = [{"step": s.get("step"), "issue": s.get("issue")} for s in steps if s.get("verdict") == "FIXED"]
    known = [{"step": k.get("step"), "issue": k.get("issue")} for k in doc.get("known_red") or []
             if isinstance(k, dict)]
    if v is None:
        return {"verdict": "error", "why": f"native verdict {top!r} is none of {sorted(NATIVE)}", "tests": tests,
                "known_red": known, "fixed": fixed, "source": src}
    why = {"pass": "", "unimplemented": str(doc.get("why") or "SKIPPED (no reason given)"),
           "fail": "failed: " + ", ".join(str(f) for f in doc.get("failures") or []),
           "error": f"{top}: " + str((doc.get("broken") or {}).get("error") or doc.get("error") or "")[:600]}[v]
    if fixed and strictness == "strict":
        v = worst([v, "fail"])
        why = "; ".join(x for x in (why, "FIXED (take the known_red mark off): "
                                    + ", ".join(f"{f['step']} ({f['issue']})" for f in fixed)) if x)
    if exit_code not in (None, 0) and v in ("pass", "unimplemented"):
        v, why = "error", f"the suite exited {exit_code} with a {top} verdict"
    return {"verdict": v, "why": why, "tests": tests, "known_red": known, "fixed": fixed, "source": src,
            "native_verdict": top, "skipped": doc.get("skipped") or []}


def ingest_agent(doc: Optional[dict], exit_code: Optional[int]) -> dict:
    if not isinstance(doc, dict):
        return {"verdict": "error", "why": f"no qa_runner JSON report (exit {exit_code})", "tests": []}
    results = doc.get("results") or {}
    tests = []
    for name, r in results.items() if isinstance(results, dict) else ():
        st = str((r or {}).get("status") or "")
        v = "pass" if "PASS" in st else "unimplemented" if "SKIP" in st else "fail"
        if v == "pass" and (r or {}).get("success") is False:
            v = "fail"
        tests.append({"name": name, "status": st, "verdict": v, "why": (r or {}).get("error")})
    gate = doc.get("incidents_gate") or {}
    if gate.get("unverifiable"):
        return {"verdict": "error", "why": "the incidents gate CANNOT CERTIFY (the incidents log was not readable)",
                "tests": tests, "incidents": gate}
    if not tests:
        return {"verdict": "error", "why": "the qa_runner report holds no result", "tests": [], "incidents": gate}
    v = worst([t["verdict"] for t in tests] + (["fail"] if gate.get("failed") else []))
    bad = [t["name"] for t in tests if t["verdict"] != "pass"]
    why = "; ".join(x for x in (("not passing: " + ", ".join(bad[:20])) if bad else "",
                                "the incidents gate failed" if gate.get("failed") else "") if x)
    if exit_code not in (None, 0) and v == "pass":
        v, why = "error", f"qa_runner exited {exit_code} with every result passing"
    return {"verdict": v, "why": why, "tests": tests, "incidents": gate}


def ingest_junit(path: Optional[Path], exit_code: Optional[int]) -> dict:
    if path is None:
        return {"verdict": "error", "why": f"no JUnit report (exit {exit_code})", "tests": []}
    try:
        root = ET.parse(path).getroot()
    except (ET.ParseError, OSError) as e:
        return {"verdict": "error", "why": f"the JUnit report is not XML ({e})", "tests": []}
    tests = []
    for tc in root.iter("testcase"):
        name = ".".join(x for x in (tc.get("classname"), tc.get("name")) if x)
        kinds = {c.tag: (c.get("message") or (c.text or "").strip()[:300]) for c in tc}
        v = "error" if "error" in kinds else "fail" if "failure" in kinds else \
            "unimplemented" if "skipped" in kinds else "pass"
        tests.append({"name": name, "verdict": v, "why": kinds.get("error") or kinds.get("failure")
                      or kinds.get("skipped") or ""})
    if not tests:
        return {"verdict": "error", "why": "the JUnit report holds no testcase", "tests": []}
    v = worst(t["verdict"] for t in tests)
    if exit_code not in (None, 0) and v == "pass":
        v = "error"
    return {"verdict": v, "why": ", ".join(t["name"] for t in tests if t["verdict"] != "pass")[:600], "tests": tests}


GENERIC = {"pass": "pass", "passed": "pass", "ok": "pass", "fail": "fail", "failed": "fail", "error": "error",
           "skip": "unimplemented", "skipped": "unimplemented", "unimplemented": "unimplemented"}


def ingest_json(doc, exit_code: Optional[int]) -> dict:
    if not isinstance(doc, dict):
        return {"verdict": "error", "why": f"no JSON report (exit {exit_code})", "tests": []}
    tests = []
    for t in doc.get("tests") or []:
        st = str((t or {}).get("status", "")).lower()
        tests.append({"name": (t or {}).get("name"), "status": st, "verdict": GENERIC.get(st, "error"),
                      "why": (t or {}).get("why") or ("" if st in GENERIC else f"status {st!r} is not known")})
    top = doc.get("verdict")
    if top is None and not tests:
        return {"verdict": "error", "why": "the JSON report has neither `verdict` nor `tests`", "tests": []}
    vs = [t["verdict"] for t in tests] + ([GENERIC.get(str(top).lower(), "error")] if top is not None else [])
    v = worst(vs)
    if exit_code not in (None, 0) and v == "pass":
        v = "error"
    return {"verdict": v, "why": str(doc.get("why") or ", ".join(str(t["name"]) for t in tests
                                                               if t["verdict"] != "pass"))[:600], "tests": tests}


def find_report(pattern: str) -> Optional[Path]:
    hits = [Path(p) for p in glob.glob(pattern)] if any(c in pattern for c in "*?[") else \
        ([Path(pattern)] if Path(pattern).is_file() else [])
    hits = [h for h in hits if h.is_file()]
    return max(hits, key=lambda p: p.stat().st_mtime) if hits else None


def ingest(fmt: str, report: Optional[Path], stdout: str, exit_code: Optional[int], strictness: str = "strict") -> dict:
    def load():
        if report is None:
            return None
        try:
            return json.loads(report.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            return None
    if fmt == "native":
        return ingest_native(load(), stdout, exit_code, strictness)
    if fmt == "agent":
        return ingest_agent(load(), exit_code)
    if fmt == "junit":
        return ingest_junit(report, exit_code)
    if fmt == "json":
        return ingest_json(load(), exit_code)
    return {"verdict": "error", "why": f"format {fmt!r} is none of {list(FORMATS)}", "tests": []}


# ── run ───────────────────────────────────────────────────────────────────────

def _stop_group(proc: subprocess.Popen, grace: float = 10.0) -> None:
    if proc.poll() is not None or not hasattr(os, "killpg"):
        if proc.poll() is None:
            proc.kill()
        return
    try:
        os.killpg(proc.pid, signal.SIGTERM)
        proc.wait(timeout=grace)
    except subprocess.TimeoutExpired:
        os.killpg(proc.pid, signal.SIGKILL)
        proc.wait(timeout=10)
    except ProcessLookupError:
        pass


def run(s: Suite, values: dict, clock, work: Path, root: Path, *, env: Optional[dict] = None,
        strictness: str = "strict", secrets=(), state_work: Optional[Path] = None,
        on_start: Optional[Callable[[], None]] = None) -> dict:
    """Run one suite and return its record member (already redacted). `values` fill the slots (`work` is set
    here); `clock` is the mesh clock (started when the command starts, unless already running); `state_work` is
    where teardown's state lives."""
    sw = Path(work) / "suites" / s.name
    if sw.exists():
        import shutil  # noqa: PLC0415
        shutil.rmtree(sw)
    sw.mkdir(parents=True)
    vals = {**values, "work": str(sw)}
    base_env = dict(os.environ if env is None else env)
    secrets = tuple(secrets) + rr.env_secrets(base_env)
    rec: dict = {"suite": s.name, "format": s.format, "cmd": s.cmd, "started": None, "seconds": None,
                 "exit": None, "ports": list(s.port_range) if s.port_range else None}

    def done(v: str, why: str, **more) -> dict:
        rec.update({"verdict": v, "why": why, **more})
        return rr.scrub(rec, secrets, s.redact)  # type: ignore[return-value]
    try:
        argv = shlex.split(expand(s.cmd, vals, f"suites.{s.name}.cmd"))
        report_glob = expand(s.report, vals, f"suites.{s.name}.report", quote=False)
        setups = [shlex.split(expand(c, vals, f"suites.{s.name}.setup")) for c in s.setup]
        cenv = {k: expand(v, vals, f"suites.{s.name}.env.{k}", quote=False) for k, v in s.env.items()}
    except UnavailableSlot as e:
        return done("unimplemented", f"suite {s.name}: {e}")
    except SuiteError as e:
        return done("error", str(e))
    if not argv:
        return done("error", f"suite {s.name}: the command is empty")
    cwd = (Path(root) / s.cwd).resolve()
    log = sw.parent / f"{s.name}.log"
    out_env = {**base_env, **cenv, "HARNESS_SUITE": s.name, "HARNESS_SUITE_WORK": str(sw)}
    if s.port_range:
        out_env.update({"HARNESS_SUITE_PORT_LO": str(s.port_range[0]), "HARNESS_SUITE_PORT_HI": str(s.port_range[1])})
    with log.open("wb") as fh:
        for cmd in setups:                     # bring-up: before the clock
            fh.write(f"=== harness: setup {' '.join(cmd)}\n".encode("utf-8"))
            fh.flush()
            try:
                got = subprocess.run(cmd, cwd=cwd, env=out_env, stdout=fh, stderr=subprocess.STDOUT,
                                     timeout=SETUP_TIMEOUT_S)
            except (OSError, subprocess.TimeoutExpired) as e:
                return done("error", f"suite {s.name}: setup {cmd[0]} did not run ({type(e).__name__}: {e})")
            if got.returncode != 0:
                return done("error", f"suite {s.name}: setup `{' '.join(cmd)[:120]}` exited {got.returncode}",
                            log_tail=_tail(log, secrets))
        clock.start()
        out_env = clock.node_env(out_env)
        rec["started"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
        fh.write(f"=== harness: run {' '.join(argv)}\n".encode("utf-8"))
        fh.flush()
        t0 = time.monotonic()
        try:
            proc = subprocess.Popen(argv, cwd=cwd, env=out_env, stdout=fh, stderr=subprocess.STDOUT,
                                    start_new_session=True)
        except OSError as e:
            return done("error", f"suite {s.name}: {argv[0]} did not start ({e})")
        if hasattr(os, "getpgid"):
            td.register_process(state_work or Path(work), proc.pid)
        if on_start:
            on_start()
        timed_out = own = False
        limit = clock.remaining_s()
        if s.timeout_minutes and s.timeout_minutes * 60 < limit:
            limit, own = s.timeout_minutes * 60, True
        try:
            proc.wait(timeout=max(1.0, limit))
        except subprocess.TimeoutExpired:
            timed_out = True
            _stop_group(proc)
        rec["seconds"], rec["exit"] = round(time.monotonic() - t0, 1), proc.returncode
    stdout = log.read_text(encoding="utf-8", errors="replace")
    tail = _tail(log, secrets)
    if timed_out and own:
        return done("error", f"suite {s.name}: TIMEOUT, still running after its {s.timeout_minutes:g} min; stopped",
                    log_tail=tail)
    if timed_out:
        return done("error", f"suite {s.name} was still running at the mesh deadline ({clock.cap.minutes} min); "
                    "stopped", log_tail=tail)
    report = find_report(report_glob)
    got = ingest(s.format, report, stdout, proc.returncode, strictness)
    raw = None
    if report is not None and s.format != "junit":
        try:
            raw = json.loads(report.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            raw = None
    return done(got.pop("verdict"), got.pop("why"), report_path=str(report) if report else None, report=raw,
                log_tail=tail, **got)


def _tail(log: Path, secrets=()) -> list:
    try:
        lines = log.read_text(encoding="utf-8", errors="replace").splitlines()[-TAIL:]
    except OSError:
        return []
    return [rr.scrub_text(x, secrets) for x in lines]


def known_red(records: list) -> dict:
    """{still_red: [...], fixed: [...]} over the suite members (and a native case's `scenario` member, peer_churn) of
    job records: the workflow's `known_red` output."""
    still, fixed = [], []
    for r in records:
        for s in ((r or {}).get("suites") or []) + ([r["scenario"]] if isinstance((r or {}).get("scenario"), dict)
                                                     else []):
            name = s.get("suite") or s.get("name")
            still += [{"suite": name, **k} for k in s.get("known_red") or []]
            fixed += [{"suite": name, **k} for k in s.get("fixed") or []]
    return {"still_red": still, "fixed": fixed}
