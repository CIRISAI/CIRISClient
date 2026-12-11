"""The `seat_peer_memory` case (CIRISEdge#1117): does a seat's memory grow with the number of peers that EVER opened a
session with it? On 0.6.7 (edge 47.2.3) a seat keeps the full replication state of every peer that ever connected
(about 1.7 to 3.4 MB each) until the process exits. This is the native provider's port of CIRISServer's own case
(`next/0.6.8` f67af51b, harness/native/scenarios.py `stage_churn` + `stage_seat_memory`, scenario
`seat_peer_memory`): the same waits, the same samples, the same option names, run by the engine on loopback.

    scenario:                       # in a run spec; or dispatch mode `run`, target `seat_peer_memory` (the defaults)
      name: seat_peer_memory
      churn: 200                    # throwaway peers (the server's --churn)
      churn_wave: 8                 # alive at once (--churn-wave)
      settle: 120                   # seconds after the last one is gone before the settled read (--settle)
      peer_heap_kb: 64              # KiB the seat may still hold per peer ever seen (--peer-heap-kb)
      connected_heap_mb: 48         # MiB over the baseline the seat may hold WHILE peers come and go (fixed)
      sample_every: 100             # a reading every this many peers
      returning: 3                  # throwaways whose homes are kept and that come back (0: no second half)
      per_peer_s: 1.0               # measured wall seconds per peer at this wave; the cap check uses it

THE SEAT. One node, a private root (`--bootstrap none`), claimed over the console claim, as the server's `seat-pair`
canonical is. Its baseline heap is read before any peer.

EACH THROWAWAY (the server's `stage_churn.one`, mirrored): a fresh home under <work>/churn/<id>/home; boots
bootstrapped ONLY to the seat's loopback transport (anything else is refused before the process starts); is claimed
by a fresh person (`identity create`, `claim`); `POST /v1/federation/announce`; then the run waits, up to 60 s every
2 s, until the SEAT answers 200 on `GET /v1/federation/peers/{its key_id}`. That is the arrival signal the server's
rig uses; the node has no "first sync complete" signal, so "arrived" means "the seat holds its announce", no more.
Then SIGKILL (no clean stop: a CI runner ends that way) and the home is deleted; its log stays for the record.

THE SAMPLES (the server's `_seat_sample`): `GET /v1/node/diagnostics/memory` (loopback only) gives
`mallinfo2.uordblks` (heap in use), `mallinfo2.hblkhd` and `proc.RssAnon`; `GET /v1/federation/metrics` gives
`metrics_totals.mesh_node_repl_started` / `_ended` (sessions started, ended, live), and any counter named like a
kept-session gauge when the node has one (edge is adding them with its fix; read only if present). Readings: the
baseline, every `sample_every` peers, right after the last, and after `settle`. Each has its wall time, mesh time and
peer count.

THE VERDICT. `mallinfo2` is glibc's: on macOS (and any non-gnu build) the route answers `mallinfo2: null` with a note,
and the case is `unimplemented`, naming the OS and the note, never a pass; macOS's `ps` resident size is recorded as
a number only. On glibc: `fail` when the settled heap over the baseline exceeds `peer_heap_kb` KiB times the peers
that arrived, or when a reading while peers come and go exceeds the baseline by more than `connected_heap_mb`, each
failure naming the measured KiB per peer; `error` when fewer than nine in ten throwaways arrived (the seat was not
loaded as asked, as the server says); else `pass`.

KNOWN RED. A run spec's `known_red:` (and the manifest's `known_red` file) may list
`{case: seat_peer_memory, issue: CIRISEdge#1117, versions: ["0.6.7"]}`. When the binary's version is listed and the
memory step fails, the step is listed still red by its issue and does not fail the run (as a native suite's
KNOWN_RED step), unless the run asked `include_known_red`, which makes it a fail naming the issue. When it passes,
the step is `fixed` (take the mark off), a fail under `strict`. Both come out in the workflow's `known_red` output.

THE SECOND HALF (returning peers). The first `returning` throwaways keep their homes. After the settled read each is
started again on its home (same key, bootstrapped only to the seat), announces, and must (a) be answered 200 by the
seat for its key and (b) open a replication session again (its own `mesh_node_repl_started` >= 1) and go quiet (its
received-row counters unchanged for `quiet_s`). That is the weakest honest "synced again": the node says nothing
stronger. Legs: `after_settle` (the 0.6.7 seat still keeps their state) and `after_seat_restart` (the seat is stopped
and started on its home: the only drop of kept state a 0.6.7 seat offers is its process ending). The leg the issue
asks for, `after_seat_drop` (the RUNNING seat dropped a gone peer's state), is unimplemented by name: no node route
forces the drop and no gauge says it happened. Asking for it (`return_after_drop: true`) makes the case
`unimplemented`; it is listed in the record either way.

THE CAP. The case runs inside the mesh window. `estimate_s` is the seat's boot, `churn x per_peer_s`, the settle and
the returning legs; `resolve` refuses an estimate past the cap, naming how many peers fit. At run time a wave is not
started once the time left cannot hold the settle; the case is then `error`, naming where it stopped.
"""

from __future__ import annotations

import json
import math
import platform
import re
import shutil
import signal
import subprocess
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Callable, Optional

from ciris_harness import native
from ciris_harness import teardown as td

NAME = "seat_peer_memory"
ISSUE = "CIRISEdge#1117"
STEP = f"{NAME}:per_peer"
ROUTE_MEMORY = "/v1/node/diagnostics/memory"
ROUTE_METRICS = "/v1/federation/metrics"
#: The settings, their defaults, and their types (the server's option names where it has one).
DEFAULTS = {"name": NAME, "churn": 200, "churn_wave": 8, "settle": 120, "peer_heap_kb": 64.0,
            "connected_heap_mb": 48.0, "sample_every": 100, "returning": 3, "per_peer_s": 1.0,
            "arrive_timeout_s": 60.0, "quiet_s": 2.0, "return_after_drop": False}
#: Wall seconds per peer, wave 8, claim + announce + arrival + SIGKILL: 0.15 on an Apple-silicon desktop with
#: ciris-server 0.6.7 (30 peers in 4.4 s, 2026-12-10), 0.335 on the server's Linux bench (200 in 67 s, next/0.6.8).
#: The default `per_peer_s` (1.0) is three times the Linux figure: headroom for a shared runner. At the defaults a
#: 20-minute mesh holds `max_churn` = 840 peers; 200 need about 560 s.
MEASURED_PER_PEER_S = {"darwin-arm64-0.6.7": 0.15, "linux-server-bench-0.6.8": 0.335}
#: Seconds the cap check allows for the seat's boot and claim, and for one returning peer's start and wait.
SEAT_BOOT_S = 30.0
RETURN_S = 30.0
MAX_CHURN = 5000
#: Fewer than this fraction of the throwaways arrived: the seat was not loaded as asked.
LOADED_FRACTION = 0.9
NOT_COVERED = {"after_seat_drop": "a returning peer after the RUNNING seat dropped its kept state: no node route "
                                  "forces the drop and no gauge says it happened (edge adds the gauges with its fix)"}
#: A kept-session gauge, when the node has one (edge adds them with its fix). Not `mesh_node_verdict_kept*`: those
#: count link verdicts, not sessions held.
GAUGE = re.compile(r"(?:session|repl)s?_(?:kept|live|held)|(?:kept|held)_(?:session|repl)")
LOOPBACK = re.compile(r"^127\.\d+\.\d+\.\d+:\d+$")
ADDRESS = re.compile(r"(?<![\w.])(\d{1,3}(?:\.\d{1,3}){3}):(\d{2,5})\b")
URL = re.compile(r"\b(?:https?|wss?)://([A-Za-z0-9.\-\[\]:]+)")
LOCAL_HOSTS = ("127.", "0.0.0.0", "localhost", "[::1]", "::1")


class ChurnError(ValueError):
    """The case's settings are malformed or cannot fit the cap; the message names the member."""


# ── settings, and the cap ────────────────────────────────────────────────────

def settings(doc) -> dict:
    """A run spec's `scenario:` (or None / the name alone) to the full settings, checked by name."""
    if doc is None or doc == NAME:
        doc = {}
    if not isinstance(doc, dict):
        raise ChurnError(f"`scenario` is {{name: {NAME}, ...settings}}, not {doc!r}")
    name = doc.get("name", NAME)
    if name != NAME:
        raise ChurnError(f"scenario.name: the native provider has one built-in scenario, {NAME!r}, not {name!r}")
    bad = sorted(set(doc) - set(DEFAULTS))
    if bad:
        raise ChurnError(f"scenario: unknown member(s) {bad}; {NAME} takes {sorted(DEFAULTS)}")
    s = {**DEFAULTS, **doc}
    for k in ("churn", "churn_wave", "sample_every", "returning"):
        v = s[k]
        if isinstance(v, bool) or not isinstance(v, int):
            raise ChurnError(f"scenario.{k} is a whole number, not {v!r}")
    for k in ("settle", "peer_heap_kb", "connected_heap_mb", "per_peer_s", "arrive_timeout_s", "quiet_s"):
        v = s[k]
        if isinstance(v, bool) or not isinstance(v, (int, float)) or not math.isfinite(v) or v < 0:
            raise ChurnError(f"scenario.{k} is a number of 0 or more, not {v!r}")
    if not isinstance(s["return_after_drop"], bool):
        raise ChurnError(f"scenario.return_after_drop is a boolean, not {s['return_after_drop']!r}")
    if not 1 <= s["churn"] <= MAX_CHURN:
        raise ChurnError(f"scenario.churn is 1 to {MAX_CHURN} throwaway peers, not {s['churn']}")
    if not 1 <= s["churn_wave"] <= 32:
        raise ChurnError(f"scenario.churn_wave is 1 to 32 peers alive at once, not {s['churn_wave']}")
    if s["sample_every"] < 1:
        raise ChurnError(f"scenario.sample_every is at least 1, not {s['sample_every']}")
    if not 0 <= s["returning"] <= min(10, s["churn"]):
        raise ChurnError(f"scenario.returning is 0 to {min(10, s['churn'])} (kept homes that come back), "
                         f"not {s['returning']}")
    if s["per_peer_s"] <= 0 or s["arrive_timeout_s"] <= 0:
        raise ChurnError("scenario.per_peer_s and scenario.arrive_timeout_s are more than 0")
    return s


def from_spec(spec: dict, target: str = "") -> Optional[dict]:
    """The case's settings when the run asks for it (a spec's `scenario:`, or the target naming it), else None."""
    if "scenario" in (spec or {}):
        return settings(spec["scenario"])
    if str(target or "").strip() == NAME:
        return settings(None)
    return None


def estimate_s(s: dict) -> float:
    """Seconds of mesh time the case needs: the seat, the churn, the settle, the returning legs."""
    legs = 2 * s["returning"] * RETURN_S + (SEAT_BOOT_S if s["returning"] else 0)
    return round(SEAT_BOOT_S + s["churn"] * s["per_peer_s"] + s["settle"] + legs, 1)


def max_churn(s: dict, minutes: int) -> int:
    """The most peers that fit `minutes` of mesh time at the settings' per-peer time."""
    room = minutes * 60 - (estimate_s({**s, "churn": 0}))
    return max(0, int(room // s["per_peer_s"]))


def fit_problems(s: dict, minutes: int) -> list:
    est = estimate_s(s)
    if est <= minutes * 60:
        return []
    return [f"{NAME}: churn {s['churn']} needs about {est:.0f} s of mesh time ({s['per_peer_s']:g} s per peer at "
            f"wave {s['churn_wave']}, settle {s['settle']:g} s, {s['returning']} returning) but the mesh is held at "
            f"most {minutes} min; at most {max_churn(s, minutes)} peers fit"]


# ── known red ────────────────────────────────────────────────────────────────

def known_red_entries(spec: dict, manifest_file: Optional[Path] = None, root: Optional[Path] = None) -> list:
    """The `known_red` entries for this case: the spec's list (or the file it names, relative to `root`), then the
    manifest's file. A file is a list, or {known_red: [...]}. Each entry is {case, issue, versions?}; a malformed
    entry is a ChurnError naming it."""
    own = (spec or {}).get("known_red") or []
    files = [manifest_file] if manifest_file is not None else []
    if isinstance(own, str):
        files.insert(0, Path(root or ".") / own)
        own = []
    raw = list(own)
    for f in files:
        if not Path(f).is_file():
            continue
        import yaml  # noqa: PLC0415
        doc = yaml.safe_load(Path(f).read_text(encoding="utf-8")) or []
        raw += list(doc.get("known_red") or []) if isinstance(doc, dict) else list(doc)
    out = []
    for i, e in enumerate(raw):
        if not isinstance(e, dict):
            raise ChurnError(f"known_red[{i}] is a mapping {{case, issue, versions}}, not {e!r}")
        if e.get("case") != NAME:
            continue
        if not isinstance(e.get("issue"), str) or not e["issue"]:
            raise ChurnError(f"known_red[{i}] ({NAME}) names no issue")
        vs = e.get("versions")
        if vs is not None and (not isinstance(vs, list) or not all(isinstance(v, str) for v in vs)):
            raise ChurnError(f"known_red[{i}] ({NAME}): versions is a list of version strings, not {vs!r}")
        out.append(e)
    return out


def mark_for(entries: list, version: str) -> Optional[dict]:
    """The known-red entry that applies to this binary's version, or None."""
    for e in entries:
        if e.get("versions") is None or version in e["versions"]:
            return e
    return None


# ── readings ─────────────────────────────────────────────────────────────────

def _kb(v) -> Optional[int]:
    try:
        return int(str(v).split()[0])
    except (TypeError, ValueError, IndexError):
        return None


def ps_rss_kb(pid: Optional[int]) -> Optional[int]:
    """The resident size `ps` reports (KiB). A number for the record only: it counts what the allocator holds,
    freed or not, and is never the verdict."""
    if not pid:
        return None
    try:
        out = subprocess.run(["ps", "-o", "rss=", "-p", str(pid)], capture_output=True, text=True, timeout=10)
    except (OSError, subprocess.TimeoutExpired):
        return None
    return _kb(out.stdout.strip())


def sample(seat: native.NativeNode, phase: str, peers: int, clock, http: Callable = native.http) -> dict:
    """One reading of the seat, as the server's `_seat_sample` takes it (memory and sessions), with its times."""
    row: dict = {"phase": phase, "peers": peers, "at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
                 "t_s": round(clock.now() - clock.started, 1) if clock.started else 0.0}
    st, mem = http("GET", f"{seat.url}{ROUTE_MEMORY}", timeout=20)
    mem = (mem.get("data") or mem) if isinstance(mem, dict) else {}
    m = mem.get("mallinfo2") if st == 200 else None
    row["memory_status"] = st
    row["uordblks"] = int(m["uordblks"]) if isinstance(m, dict) and m.get("uordblks") is not None else None
    row["hblkhd"] = int(m["hblkhd"]) if isinstance(m, dict) and m.get("hblkhd") is not None else None
    row["rss_anon_kb"] = _kb((mem.get("proc") or {}).get("RssAnon"))
    if mem.get("note"):
        row["note"] = str(mem["note"])[:200]
    if row["uordblks"] is None:
        row["ps_rss_kb"] = ps_rss_kb(seat.proc.pid if seat.proc else None)
    st2, met = http("GET", f"{seat.url}{ROUTE_METRICS}", timeout=20)
    tot = ((met.get("data") or {}).get("metrics_totals") or {}) if st2 == 200 and isinstance(met, dict) else {}
    started, ended = int(tot.get("mesh_node_repl_started", 0)), int(tot.get("mesh_node_repl_ended", 0))
    row["sessions"] = {"started": started, "ended": ended, "live": started - ended}
    gauges = {k: v for k, v in tot.items() if GAUGE.search(k) and isinstance(v, (int, float))}
    if gauges:
        row["gauges"] = gauges
    return row


def judge(readings: list, s: dict, arrived: int, os_name: str = "") -> dict:
    """The memory step's verdict from the readings: {verdict, why, kept_kb_per_peer, ...}."""
    os_name = os_name or platform.system()
    base = next((r for r in readings if r["phase"] == "baseline"), None)
    settled = next((r for r in readings if r["phase"] == "settled"), None)
    if base is None or base.get("uordblks") is None:
        note = (base or {}).get("note") or f"the route answered {(base or {}).get('memory_status')}"
        return {"verdict": "unimplemented", "why": f"the seat's {ROUTE_MEMORY} gives no mallinfo2.uordblks on "
                f"{os_name} ({note}): heap in use is glibc's count, so this case is measured on Linux only; the "
                "resident sizes in the readings are numbers, not a verdict"}
    if arrived < s["churn"] * LOADED_FRACTION:
        return {"verdict": "error", "why": f"only {arrived} of {s['churn']} throwaway peers arrived at the seat: the "
                "seat is not loaded as asked, so its memory is not the memory asked about"}
    if settled is None or settled.get("uordblks") is None:
        return {"verdict": "error", "why": "the settled reading did not happen (the mesh ended first, or the route "
                "stopped answering)"}
    b = base["uordblks"]
    kept = settled["uordblks"] - b
    per_peer_kb = round(kept / max(1, arrived) / 1024, 1)
    connected = [r for r in readings if r["phase"] in ("progress", "last") and r.get("uordblks") is not None]
    peak = max((r["uordblks"] - b for r in connected), default=0)
    out = {"baseline_bytes": b, "settled_bytes": settled["uordblks"], "kept_bytes": kept,
           "kept_kb_per_peer": per_peer_kb, "kept_bytes_per_peer": round(kept / max(1, arrived)),
           "budget_kb_per_peer": s["peer_heap_kb"], "peak_connected_over_baseline_bytes": peak,
           "connected_budget_bytes": int(s["connected_heap_mb"] * 2**20), "peers": arrived}
    whys = []
    if per_peer_kb > s["peer_heap_kb"]:
        whys.append(f"the seat still holds {per_peer_kb} KiB of heap per peer that has gone (budget "
                    f"{s['peer_heap_kb']:g} KiB, {arrived} peers, {kept} bytes over the baseline after "
                    f"{s['settle']:g} s): its memory grows with every peer that ever connected ({ISSUE})")
    if peak > s["connected_heap_mb"] * 2**20:
        whys.append(f"while peers came and went the seat's heap rose {round(peak / 2**20, 1)} MiB over the baseline "
                    f"(fixed budget {s['connected_heap_mb']:g} MiB; {round(peak / max(1, arrived) / 1024, 1)} KiB per "
                    "peer seen by then)")
    return {**out, "verdict": "fail" if whys else "pass", "why": "; ".join(whys)}


def apply_known_red(step: dict, mark: Optional[dict], include_known_red: bool, strictness: str) -> dict:
    """The memory step with its known-red mark applied: {effective, known_red: [...], fixed: [...], why}."""
    v = step["verdict"]
    if mark is None or v not in ("pass", "fail"):
        return {"effective": v, "known_red": [], "fixed": [], "why": step.get("why", "")}
    ref = {"step": STEP, "issue": mark["issue"]}
    if v == "fail":
        if include_known_red:
            return {"effective": "fail", "known_red": [], "fixed": [],
                    "why": f"still red: {mark['issue']}: {step['why']}"}
        return {"effective": "pass", "known_red": [ref], "fixed": [],
                "why": f"known red ({mark['issue']}), not counted: {step['why']}"}
    return {"effective": "fail" if strictness == "strict" else "pass", "known_red": [], "fixed": [ref],
            "why": f"FIXED (take the known_red mark off): {STEP} ({mark['issue']})"}


ANSI = re.compile(r"\x1b\[[0-9;]*m")


def brief(e: BaseException) -> str:
    """An error in one line: its first line, and the last log line in it that names an error (a boot's tail)."""
    lines = [ANSI.sub("", x).strip() for x in str(e).splitlines() if x.strip()]
    head = f"{type(e).__name__}: {lines[0] if lines else ''}"
    said = next((x for x in reversed(lines[1:]) if re.search(r"error|Error|refused|denied", x)), "")
    return (head + (f" ... {said}" if said else ""))[:500]


def foreign_addresses(logs: list) -> list:
    """Every address a node's log names that is not loopback (or a wildcard bind): `host:port` and URLs."""
    seen: dict = {}
    for p in logs:
        try:
            text = Path(p).read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        for m in ADDRESS.finditer(text):
            a = f"{m.group(1)}:{m.group(2)}"
            if not a.startswith(LOCAL_HOSTS):
                seen.setdefault(a, Path(p).parent.name)
        for m in URL.finditer(text):
            h = m.group(1)
            if not h.startswith(LOCAL_HOSTS):
                seen.setdefault(m.group(0), Path(p).parent.name)
    return [{"address": a, "node": n} for a, n in sorted(seen.items())]


# ── one throwaway peer ───────────────────────────────────────────────────────

class Churn:
    """The case on one seat. `mesh` holds the seat; throwaways are built here, registered for teardown, and never
    put in `mesh.nodes` (so 200 of them do not crowd the mesh's state)."""

    def __init__(self, mesh: native.NativeMesh, seat: native.NativeNode, s: dict, http: Callable = native.http):
        self.mesh, self.seat, self.s, self.http = mesh, seat, s, http
        self.lock = threading.Lock()
        self.peers: list = []
        self.kept: dict = {}
        self.logs: list = [seat.log_path]

    def _node(self, name: str) -> native.NativeNode:
        base = self.mesh.work / "churn" / name
        home = base / "home"
        td.register_home(self.mesh.state, home)
        n = native.NativeNode(name, self.mesh.binary, home, self.mesh.ports.take(), base / "node.log",
                              dial=[self.seat.transport], claim=True)
        n.env["CIRIS_MAIL_FORWARDERS"] = self.seat.node_key_id or self.seat.node_code().get("key_id") or ""
        return n

    def _guard(self, n: native.NativeNode) -> None:
        """Refuse a peer that would dial anything but the seat's loopback transport."""
        cmd = n.command()
        boot = cmd[cmd.index("--bootstrap") + 1]
        if boot != self.seat.transport or not LOOPBACK.match(boot) or cmd[cmd.index("--listen") + 1] != n.transport:
            raise native.NativeError(f"{n.name}: refused: a throwaway boots bootstrapped only to the seat's loopback "
                                     f"transport, not {boot!r}")

    def arrive(self, n: native.NativeNode, env: dict) -> dict:
        """Start, claim, announce, and wait for the seat to know it: the server's `stage_churn.one`."""
        self._guard(n)
        t0 = time.monotonic()
        row: dict = {"peer": n.name, "port": n.port}
        n.start(env, self.mesh.state, self.mesh.health_timeout)
        row["boot_s"] = round(time.monotonic() - t0, 1)
        n.do_claim(env, self.mesh.state)
        st, _ = self.http("POST", f"{n.url}/v1/federation/announce", n.token, {})
        if st not in (200, 201):
            raise native.NativeError(f"{n.name}: announce answered {st}")
        who = n.node_code().get("key_id") or ""
        native.wait_for(f"{n.name} known to the seat", lambda: self.http(
            "GET", f"{self.seat.url}/v1/federation/peers/{who}", timeout=10)[0] == 200,
            self.s["arrive_timeout_s"], every=2.0)
        row.update(key_id=who, arrived_s=round(time.monotonic() - t0, 1))
        return row

    def one(self, i: int, env: dict, keep: bool) -> dict:
        name = f"churn{i:04d}"
        n = None
        try:
            n = self._node(name)
            with self.lock:
                self.logs.append(n.log_path)
            row = self.arrive(n, env)
            row["ok"] = True
        except (native.NativeError, OSError, subprocess.SubprocessError) as e:
            row = {"peer": name, "ok": False, "error": brief(e)}
        finally:
            if n is not None:
                n.signal(signal.SIGKILL)                       # no clean stop, as a CI runner ends
                if keep:
                    with self.lock:
                        self.kept[name] = n
                else:
                    shutil.rmtree(n.home, ignore_errors=True)
                self.mesh.ports.give_back(n.port)
        return row

    def wait_quiet(self, n: native.NativeNode) -> dict:
        """The returning peer opened a session again and its received rows went quiet: the weakest honest
        "synced again" (the node has no sync-complete signal)."""
        keys = ("mesh_row_received", "mesh_node_link_row_in")
        last, since, t0 = None, time.monotonic(), time.monotonic()

        def probe():
            nonlocal last, since
            st, body = self.http("GET", f"{n.url}{ROUTE_METRICS}", timeout=10)
            tot = ((body.get("data") or {}).get("metrics_totals") or {}) if st == 200 and isinstance(body, dict) else {}
            now = (int(tot.get("mesh_node_repl_started", 0)), tuple(int(tot.get(k, 0)) for k in keys))
            if now != last:
                last, since = now, time.monotonic()
                return None
            if now[0] >= 1 and time.monotonic() - since >= self.s["quiet_s"]:
                return {"repl_started": now[0], "rows": dict(zip(keys, now[1]))}
            return None
        got = native.wait_for(f"{n.name} in session with the seat and quiet", probe, self.s["arrive_timeout_s"],
                              every=0.5)
        return {**got, "synced_s": round(time.monotonic() - t0, 1)}

    def come_back(self, leg: str, env_of: Callable[[], dict]) -> list:
        """Each kept home started again, bootstrapped only to the seat: arrived and synced again, or not."""
        rows = []
        for name, n in sorted(self.kept.items()):
            row: dict = {"leg": leg, "peer": name}
            try:
                n.port = self.mesh.ports.take()
                self._guard(n)
                env = env_of()
                t0 = time.monotonic()
                n.start(env, self.mesh.state, self.mesh.health_timeout)
                st, _ = self.http("POST", f"{n.url}/v1/federation/announce", n.token, {})
                who = n.node_code().get("key_id") or ""
                native.wait_for(f"{name} known to the seat again", lambda: self.http(
                    "GET", f"{self.seat.url}/v1/federation/peers/{who}", timeout=10)[0] == 200,
                    self.s["arrive_timeout_s"], every=2.0)
                row.update(announce=st, key_id=who, arrived_s=round(time.monotonic() - t0, 1), **self.wait_quiet(n))
                row["ok"] = True
            except (native.NativeError, OSError, subprocess.SubprocessError) as e:
                row.update(ok=False, error=brief(e))
            finally:
                n.signal(signal.SIGKILL)
                self.mesh.ports.give_back(n.port)
            rows.append(row)
        return rows


# ── the case ─────────────────────────────────────────────────────────────────

def run(s: dict, mesh: native.NativeMesh, *, version: str = "", known_red: Optional[list] = None,
        include_known_red: bool = False, strictness: str = "strict", http: Callable = native.http,
        os_name: str = "") -> dict:
    """The case on `mesh` (empty: the seat is booted here). Returns the record's `scenario` member, with `verdict`."""
    clock = mesh.clock
    t_start = time.monotonic()
    rec: dict = {"name": NAME, "settings": s, "version": version, "issue": ISSUE, "readings": [], "peers": [],
                 "returning": [], "durations_s": {}, "not_covered": dict(NOT_COVERED), "unimplemented": [],
                 "estimate_s": estimate_s(s), "max_churn_in_cap": max_churn(s, clock.cap.minutes)}
    if s["return_after_drop"]:
        rec["unimplemented"].append(f"return_after_drop: unimplemented ({NOT_COVERED['after_seat_drop']})")
    seat = mesh.add({"id": "seat", "canonical": True, "claim": True})
    if seat.dial:
        raise native.NativeError(f"seat: refused: the seat is a private root (--bootstrap none), not {seat.dial}")
    rec["seat"] = {"url": seat.url, "transport": seat.transport, "bootstrap": "none", "claimed": bool(seat.token)}
    rec["durations_s"]["seat_boot"] = round(time.monotonic() - t_start, 1)
    ch = Churn(mesh, seat, s, http)
    rec["readings"].append(sample(seat, "baseline", 0, clock, http))
    total, wave = s["churn"], s["churn_wave"]
    done = 0
    stopped = None
    t0 = time.monotonic()
    next_sample = s["sample_every"]
    for start in range(0, total, wave):
        need = s["settle"] + (2 * s["returning"] * RETURN_S) + wave * s["per_peer_s"]
        if clock.remaining_s() < need:
            stopped = (f"stopped before peer {start}: {clock.remaining_s():.0f} s of mesh time left, the next wave, "
                       f"the settle and the returning legs need {need:.0f} s")
            break
        env = mesh.node_env()
        with ThreadPoolExecutor(max_workers=wave) as pool:
            rows = list(pool.map(lambda i: ch.one(i, env, i < s["returning"]), range(start, min(total, start + wave))))
        ch.peers += rows
        done += sum(1 for r in rows if r["ok"])
        seen = start + len(rows)
        if seen >= next_sample and seen < total:
            rec["readings"].append(sample(seat, "progress", seen, clock, http))
            next_sample = (seen // s["sample_every"] + 1) * s["sample_every"]
    seen = len(ch.peers)
    rec["durations_s"]["churn"] = round(time.monotonic() - t0, 1)
    rec["per_peer_s_measured"] = round(rec["durations_s"]["churn"] / max(1, seen), 2)
    rec["readings"].append(sample(seat, "last", seen, clock, http))
    t1 = time.monotonic()
    while time.monotonic() - t1 < s["settle"] and not clock.expired():
        time.sleep(min(1.0, s["settle"] - (time.monotonic() - t1)) if s["settle"] else 0)
    rec["durations_s"]["settle"] = round(time.monotonic() - t1, 1)
    rec["readings"].append(sample(seat, "settled", seen, clock, http))
    rec["arrived"], rec["failed"] = done, seen - done
    rec["peers"] = ch.peers
    rec["errors"] = [r["error"] for r in ch.peers if not r["ok"]][:10]
    if ch.kept:
        t2 = time.monotonic()
        rec["returning"] += ch.come_back("after_settle", mesh.node_env)
        try:                                   # a seat that cannot come back fails the leg, not the record
            seat.signal(signal.SIGTERM)
            seat.start(mesh.node_env(), mesh.state, mesh.health_timeout)
            rec["readings"].append(sample(seat, "after_seat_restart", seen, clock, http))
            rec["returning"] += ch.come_back("after_seat_restart", mesh.node_env)
        except (native.NativeError, OSError) as e:
            rec["returning"].append({"leg": "after_seat_restart", "peer": "seat", "ok": False,
                                     "error": f"the seat did not restart on its home: {brief(e)}"})
        rec["durations_s"]["returning"] = round(time.monotonic() - t2, 1)
        for n in ch.kept.values():
            shutil.rmtree(n.home, ignore_errors=True)
    rec["durations_s"]["total"] = round(time.monotonic() - t_start, 1)
    rec["foreign_addresses"] = foreign_addresses(ch.logs)
    rec["logs_read"] = len(ch.logs)
    # the verdict
    step = judge(rec["readings"], s, done, os_name)
    if stopped and step["verdict"] in ("pass", "fail"):
        step = {**step, "verdict": "error", "why": f"{stopped}; {step.get('why') or 'the case did not finish'}"}
    rec["memory"] = step
    kr = apply_known_red(step, mark_for(known_red or [], version), include_known_red, strictness)
    rec["known_red"], rec["fixed"] = kr["known_red"], kr["fixed"]
    verdicts = [kr["effective"]]
    whys = [kr["why"]] if kr["why"] else []
    back = [r for r in rec["returning"] if not r.get("ok")]
    if back:
        verdicts.append("fail")
        whys.append("returning peer(s) not synced again: " + "; ".join(f"{r['leg']} {r['peer']}: {r.get('error')}"
                                                                        for r in back))
    if rec["foreign_addresses"]:
        verdicts.append("error")
        whys.append(f"a node's log names a non-loopback address: {rec['foreign_addresses'][:5]}")
    if rec["unimplemented"]:
        verdicts.append("unimplemented")
        whys += rec["unimplemented"]
    order = ("error", "fail", "unimplemented", "pass")
    rec["verdict"] = next(x for x in order if x in verdicts)
    rec["why"] = "; ".join(w for w in whys if w)
    return rec


def summary(rec: dict) -> str:
    m = rec.get("memory") or {}
    return (f"{NAME}: {rec['verdict']}; {rec.get('arrived')} of {rec['settings']['churn']} peers arrived; "
            + (f"kept {m.get('kept_kb_per_peer')} KiB per peer (budget {m.get('budget_kb_per_peer')})"
               if m.get("kept_kb_per_peer") is not None else m.get("why", "")))


def dumps(rec: dict) -> str:
    return json.dumps(rec, indent=1, sort_keys=True, default=str)
