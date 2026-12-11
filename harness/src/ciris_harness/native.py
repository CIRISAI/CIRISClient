"""The native provider (H7): N `ciris-server` processes on loopback, booted from a run spec's topology, inside the
capped mesh window. A port of CIRISServer harness/native/mesh.py and topology.py, minimal but real.

    topology: pair                       # a built-in below, a .json/.yaml file in the consumer, or inline {nodes: [...]}

TOPOLOGY (the server's format, harness/native/topology.py): each node has `id`, and may set
  canonical  booted first; every other node bootstraps to every canonical
  claim      claimed over the console claim (`identity create`, then `claim`); default true for a person's node,
             false for a canonical
  dial       more nodes it dials directly, by id (each must boot before it)
  late       not booted at the start: a `schedule:` entry `{op: add, node: <id>}` boots it inside the window
  hidden     listens on 0.0.0.0 and so publishes no dial hint (every link to it crosses a canonical)
  droppable  UNIMPLEMENTED here: a link proxy the fault schedule can cut is H8
  fold       UNIMPLEMENTED here: booting a node the way the agent does (the 0.6 wheel's serve_with_python_adapter)

EACH NODE: `ciris-server --home <work>/nodes/<id>/home --listen 127.0.0.1:P --bootstrap <canonicals and dials|none>`,
the read API on P+1, the log at <work>/nodes/<id>/node.log. Every home is under the work directory (the runner's
temp in a workflow) and is registered for teardown, with the node's process group and its owner session. Nothing
is started outside it, and no node dials anything outside this mesh.

PORTS. One plan, `PortPlan`: the provider takes pairs from PROVIDER_PORTS (5100-5299), which does not meet the
server suite's own range (4600-4799, suite.NATIVE_PORTS), card_reach's relay and nodes (4900-4999), or any range a
suite declares (`ports:`); an overlap is refused when the spec is checked, not found at boot.

THE CLOCK starts as the first node starts (MeshClock.start), and every node, and every CLI process that mints an
identity row for it (`identity create`, `claim`), gets CIRIS_NODE_IDENTITY_TTL_S derived at that moment from the
time left (a node added later lapses no later than the others).

SCHEDULE (H19, minimal): `schedule:` entries timed `t+<n>m` or `t+<n>s` from the clock's start:
  {at: t+2m, op: add, node: carol}                           # a late node, or a new person's node
  {at: t+3m, op: kill, node: bob, signal: KILL, restart_after_s: 20}
  {at: t+5m, op: restart, node: alice}                        # SIGTERM, then the same binary on the same home
An entry at or after the deadline is refused in `resolve` (capped.schedule_after_deadline). `after:` timings and
the ops flap, cut, upgrade, roll and wait are unimplemented by name (H8, H19).
"""

from __future__ import annotations

import json
import os
import re
import signal
import socket
import subprocess
import threading
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable, Optional

from ciris_harness import teardown as td

PROVIDER_PORTS = (5100, 5299)
#: Ranges other parts of a run take on the same runner.
RESERVED_PORTS = {"card_reach (dial relay and nodes)": (4900, 4999)}
NODE_KEYS = {"id", "canonical", "claim", "dial", "fold", "late", "hidden", "droppable"}
UNIMPLEMENTED_NODE_KEYS = {"droppable": "a link the fault schedule can cut needs the link proxy (H8)",
                           "fold": "booting a node the way the agent does (the 0.6 wheel's adapter) is not in the "
                                   "native provider yet"}
SCHEDULE_OPS = ("add", "kill", "restart")
SCHEDULE_LATER = {"flap": "link flaps need the link proxy (H8)", "cut": "a cut link needs the link proxy (H8)",
                  "upgrade": "an in-run upgrade is H19's next step", "roll": "an in-run roll is H19's next step",
                  "wait": "a wait for a person is H19's next step"}
MESH_PORT_TAKEN = r"mesh: host-side start step failed"
HEALTH_TIMEOUT_S = 240.0
GRACE_S = 30.0

#: The server's built-in topologies (CIRISServer harness/native/topology.py BUILTIN), by the same names.
BUILTIN: dict = {
    "pair": {"nodes": [{"id": "canonical", "canonical": True, "claim": True}, {"id": "alice"},
                       {"id": "bob", "dial": ["alice"]}]},
    "pair-via-canonical": {"nodes": [{"id": "canonical", "canonical": True, "claim": True}, {"id": "alice"},
                                     {"id": "bob"}]},
    "pair-hidden-via-canonical": {"nodes": [{"id": "canonical", "canonical": True, "claim": True},
                                            {"id": "alice", "hidden": True}, {"id": "bob", "hidden": True}]},
    "pair-hidden-droppable": {"nodes": [{"id": "canonical", "canonical": True, "claim": True},
                                        {"id": "alice", "hidden": True},
                                        {"id": "bob", "hidden": True, "droppable": True}]},
    "seat-pair": {"nodes": [{"id": "canonical", "canonical": True, "claim": True}, {"id": "alice", "late": True},
                            {"id": "bob", "late": True}]},
    "pair-direct": {"nodes": [{"id": "alice"}, {"id": "bob", "dial": ["alice"]}]},
    "pair-two-canonicals": {"nodes": [{"id": "canonical-1", "canonical": True, "claim": True},
                                      {"id": "canonical-2", "canonical": True, "claim": True, "dial": ["canonical-1"]},
                                      {"id": "alice"}, {"id": "bob", "dial": ["alice"]}]},
    "pair-codes-only": {"nodes": [{"id": "alice"}, {"id": "bob"}]},
    "new-device": {"nodes": [{"id": "alice"}, {"id": "phone", "claim": False}]},
    "new-device-hidden-owner": {"nodes": [{"id": "canonical", "canonical": True, "claim": True},
                                          {"id": "alice", "hidden": True}, {"id": "phone", "claim": False}]},
    "pair-plus-device": {"nodes": [{"id": "alice"}, {"id": "bob"}, {"id": "phone", "claim": False}]},
    "dial-fresh": {"nodes": [{"id": "alice"}, {"id": "phone", "claim": False, "dial": ["alice"]}]},
    "trio-codes-only": {"nodes": [{"id": "alice"}, {"id": "bob"}, {"id": "carol"}]},
    "fold-pair-via-canonical": {"nodes": [{"id": "canonical", "canonical": True, "claim": True},
                                          {"id": "alice", "fold": True}, {"id": "bob", "fold": True}]},
    "fold-pair": {"nodes": [{"id": "canonical", "canonical": True, "claim": True}, {"id": "alice"},
                            {"id": "bob", "dial": ["alice"], "fold": True}]},
}


class NativeError(RuntimeError):
    """A node could not do what the step says; carries the evidence (the log's tail)."""


class TopologyError(ValueError):
    """The topology cannot be booted, by rule; the message names the node."""


# ── topology ─────────────────────────────────────────────────────────────────

def load_topology(src, root: Optional[Path] = None) -> dict:
    """A built-in name, a .json/.yaml/.yml file (relative to the consumer's root), or an inline {nodes: [...]}."""
    if isinstance(src, dict):
        t = json.loads(json.dumps(src.get("topology", src)))
        t.setdefault("name", "inline")
    elif isinstance(src, str) and src in BUILTIN:
        t = json.loads(json.dumps(BUILTIN[src]))
        t["name"] = src
    elif isinstance(src, str) and src:
        p = Path(src) if root is None or Path(src).is_absolute() else Path(root) / src
        if not p.is_file():
            raise TopologyError(f"no built-in topology {src!r} ({', '.join(BUILTIN)}) and no file at {p}")
        text = p.read_text(encoding="utf-8")
        if p.suffix == ".json":
            t = json.loads(text)
        else:
            import yaml  # noqa: PLC0415
            t = yaml.safe_load(text)
        t = (t or {}).get("topology", t)
        t.setdefault("name", p.stem)
    else:
        raise TopologyError(f"a topology is a built-in name, a file or {{nodes: [...]}}, not {src!r}")
    check_topology(t)
    return t


def boot_order(t: dict) -> list:
    nodes = [{"canonical": False, **n} for n in t["nodes"]]
    return [n for n in nodes if n["canonical"]] + [n for n in nodes if not n["canonical"]]


def check_topology(t: dict) -> None:
    nodes = t.get("nodes") if isinstance(t, dict) else None
    if not isinstance(nodes, list) or not nodes or not all(isinstance(n, dict) for n in nodes):
        raise TopologyError("a topology needs a non-empty `nodes` list of mappings")
    ids = [n.get("id") for n in nodes]
    if any(not isinstance(i, str) or not re.match(r"^[a-z][a-z0-9-]*$", i) for i in ids) or len(set(ids)) != len(ids):
        raise TopologyError(f"node ids are unique lower-case ids: {ids}")
    for n in nodes:
        unknown = set(n) - NODE_KEYS
        if unknown:
            raise TopologyError(f"{n['id']}: unknown keys {sorted(unknown)}; a node has {sorted(NODE_KEYS)}")
        if n.get("canonical") and n.get("fold"):
            raise TopologyError(f"{n['id']}: a canonical boots the binary, not the fold")
        if n.get("canonical") and n.get("late"):
            raise TopologyError(f"{n['id']}: a canonical boots first, never late")
    order = [n["id"] for n in boot_order(t)]
    for n in nodes:
        for d in n.get("dial") or []:
            if d not in ids:
                raise TopologyError(f"{n['id']} dials {d!r}, which is not a node")
            if order.index(d) >= order.index(n["id"]):
                raise TopologyError(f"{n['id']} dials {d!r}, which boots after it (canonicals first, then in order)")


def unimplemented(t: dict) -> list:
    """Each node member this provider cannot honour yet, by node and reason."""
    return [f"node {n['id']}: {k}: {why}" for n in t["nodes"] for k, why in UNIMPLEMENTED_NODE_KEYS.items()
            if n.get(k)]


# ── ports ────────────────────────────────────────────────────────────────────

def _overlap(a: tuple, b: tuple) -> bool:
    return a[0] <= b[1] and b[0] <= a[1]


def port_problems(suite_ranges: dict, provider: tuple = PROVIDER_PORTS) -> list:
    """Every pair of port ranges on one runner that meet: the provider's, card_reach's, and each suite's."""
    ranges = {"the native provider": tuple(provider), **RESERVED_PORTS, **{f"suite {k}": tuple(v)
                                                                            for k, v in suite_ranges.items() if v}}
    names = list(ranges)
    return [f"ports: {a} {ranges[a][0]}-{ranges[a][1]} meets {b} {ranges[b][0]}-{ranges[b][1]}"
            for i, a in enumerate(names) for b in names[i + 1:] if _overlap(ranges[a], ranges[b])
            and not (a.startswith("suite ") and b.startswith("suite "))]


def pair_free(p: int, host: str = "127.0.0.1") -> bool:
    for q in (p, p + 1):
        for kind in (socket.SOCK_STREAM, socket.SOCK_DGRAM):
            with socket.socket(socket.AF_INET, kind) as s:
                if kind == socket.SOCK_STREAM:
                    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                try:
                    s.bind((host, q))
                except OSError:
                    return False
    return True


class PortPlan:
    """Port pairs (mesh P, read API P+1) from the provider's range only; a pair in use is skipped, never shared."""

    def __init__(self, lo: int = PROVIDER_PORTS[0], hi: int = PROVIDER_PORTS[1], free: Callable[[int], bool] = pair_free,
                 avoid: Optional[dict] = None):
        bad = port_problems(avoid or {}, (lo, hi))
        if bad:
            raise TopologyError("; ".join(bad))
        self.lo, self.hi, self.free = lo, hi, free
        self.taken: set = set()
        self._lock = threading.Lock()

    def take(self) -> int:
        with self._lock:                                   # nodes may be started from several threads (peer_churn)
            p = self.lo + (self.lo % 2)
            while p + 1 <= self.hi:
                if p not in self.taken and self.free(p):
                    self.taken.add(p)
                    return p
                p += 2
        raise NativeError(f"no free port pair in {self.lo}-{self.hi}")

    def give_back(self, p: int) -> None:
        """A pair whose node is gone for good (a throwaway peer), so a long churn does not run out of pairs."""
        with self._lock:
            self.taken.discard(p)


# ── HTTP ─────────────────────────────────────────────────────────────────────

def http(method: str, url: str, token: Optional[str] = None, body: Any = None, timeout: float = 30.0) -> tuple:
    """(status, parsed JSON). A transport failure is status 0."""
    data = json.dumps(body).encode("utf-8") if body is not None else None
    headers = {"Content-Type": "application/json"} if data is not None else {}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, method=method, data=data, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            payload, status = r.read(), r.status
    except urllib.error.HTTPError as e:
        payload, status = e.read(), e.code
    except Exception as e:  # noqa: BLE001 — a result, not a crash
        return 0, {"detail": repr(e)[:300]}
    try:
        return status, json.loads(payload.decode("utf-8") or "{}")
    except ValueError:
        return status, {"raw": payload[:300].decode("utf-8", errors="replace")}


def wait_for(what: str, probe: Callable[[], Any], timeout: float, every: float = 1.0) -> Any:
    end = time.monotonic() + timeout
    last = None
    while time.monotonic() < end:
        last = probe()
        if last:
            return last
        time.sleep(every)
    raise NativeError(f"timed out after {timeout:.0f}s waiting for {what} (last: {str(last)[:300]})")


# ── one node ─────────────────────────────────────────────────────────────────

@dataclass
class NativeNode:
    name: str
    binary: str
    home: Path
    port: int
    log_path: Path
    canonical: bool = False
    dial: list = field(default_factory=list)
    claim: bool = False
    hidden: bool = False
    env: dict = field(default_factory=dict)
    proc: Optional[subprocess.Popen] = None
    token: str = ""
    person: str = ""
    node_key_id: str = ""
    starts: list = field(default_factory=list)
    _mark: int = 0

    @property
    def url(self) -> str:
        return f"http://127.0.0.1:{self.port + 1}"

    @property
    def transport(self) -> str:
        return f"127.0.0.1:{self.port}"

    def command(self) -> list:
        listen = f"0.0.0.0:{self.port}" if self.hidden else self.transport
        return [self.binary, "--home", str(self.home), "--listen", listen,
                "--bootstrap", ",".join(self.dial) if self.dial else "none"]

    def start(self, env: dict, state: Path, health_timeout: float = HEALTH_TIMEOUT_S) -> float:
        self.home.mkdir(parents=True, exist_ok=True)
        self.log_path.parent.mkdir(parents=True, exist_ok=True)
        self._mark = self.log_path.stat().st_size if self.log_path.exists() else 0
        t0 = time.monotonic()
        with self.log_path.open("ab") as log:
            log.write(f"\n=== harness: start {' '.join(self.command())}\n".encode("utf-8"))
            log.flush()
            self.proc = subprocess.Popen(self.command(), stdout=log, stderr=subprocess.STDOUT,
                                         env={**env, **self.env}, cwd=str(self.home), start_new_session=True)
        td.register_process(state, self.proc.pid)
        self.starts.append({"at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "pid": self.proc.pid,
                            "ttl_s": env.get("CIRIS_NODE_IDENTITY_TTL_S")})

        def healthy() -> bool:
            if self.proc is not None and self.proc.poll() is not None:
                raise NativeError(f"{self.name} exited {self.proc.returncode} during boot; tail:\n{self.tail(30)}")
            if self.grep(MESH_PORT_TAKEN):
                raise NativeError(f"{self.name}: the node runs with NO mesh (its mesh port was taken)")
            return http("GET", f"{self.url}/health", timeout=3)[0] == 200
        wait_for(f"{self.name} /health", healthy, health_timeout, every=0.5)
        return round(time.monotonic() - t0, 1)

    def signal(self, sig: int = signal.SIGTERM, grace: float = GRACE_S) -> Optional[int]:
        """Signal this node's process group; after SIGTERM, SIGKILL what is left after `grace`."""
        code = None
        if self.proc is not None and self.proc.poll() is None:
            try:
                os.killpg(self.proc.pid, sig)
                code = self.proc.wait(timeout=grace if sig != signal.SIGKILL else 10)
            except subprocess.TimeoutExpired:
                os.killpg(self.proc.pid, signal.SIGKILL)
                code = self.proc.wait(timeout=10)
            except ProcessLookupError:
                pass
        elif self.proc is not None:
            code = self.proc.returncode
        self.proc = None
        try:
            wait_for(f"{self.name} ports to free", lambda: pair_free(self.port), 30, every=0.5)
        except NativeError:
            pass
        return code

    def alive(self) -> bool:
        return self.proc is not None and self.proc.poll() is None

    def tail(self, n: int = 40) -> str:
        try:
            return "\n".join(self.log_path.read_text(encoding="utf-8", errors="replace").splitlines()[-n:])
        except OSError:
            return ""

    def grep(self, pattern: str) -> list:
        try:
            with self.log_path.open("rb") as f:
                f.seek(self._mark)
                text = f.read().decode("utf-8", errors="replace")
        except OSError:
            return []
        rx = re.compile(pattern)
        return [x for x in text.splitlines() if rx.search(x)]

    def node_code(self) -> dict:
        st, body = http("GET", f"{self.url}/v1/federation/node-code")
        if st != 200 or not isinstance(body, dict):
            raise NativeError(f"{self.name}: GET /v1/federation/node-code answered {st}: {str(body)[:300]}")
        self.node_key_id = body.get("key_id") or self.node_key_id
        return body

    def do_claim(self, env: dict, state: Path, timeout: float = 180.0) -> None:
        """Mint an owner identity in this home and claim the node over the console claim, as 0.6 does
        (CIRISServer harness/native/mesh.py Node.claim). Both CLI processes carry the node's TTL."""
        code = self.node_code().get("code")
        def pin():
            st, body = http("GET", f"{self.url}/v1/setup/status")
            return ((body or {}).get("data") or {}).get("claim_pin_file") if st == 200 else None
        pin_file = wait_for(f"{self.name} claim_pin_file", pin, 90)
        cenv = {**env, **self.env}
        if not (self.home / "identity" / "user" / "active_user_alias").exists():
            got = subprocess.run([self.binary, "identity", "create", "--backend", "software", "--home",
                                  str(self.home)], capture_output=True, text=True, timeout=timeout, env=cenv)
            if got.returncode != 0:
                raise NativeError(f"{self.name}: identity create exited {got.returncode}: "
                                  f"{(got.stderr or got.stdout)[-600:]}")
        out = subprocess.run([self.binary, "claim", "--home", str(self.home), "--node-code", str(code),
                              "--claim-pin-file", str(pin_file), "--target-url", self.url],
                             capture_output=True, text=True, timeout=timeout, env=cenv)
        blob = out.stdout[out.stdout.find("{"):] if "{" in out.stdout else ""
        try:
            got = json.loads(blob)
        except ValueError:
            raise NativeError(f"{self.name}: claim printed no JSON (exit {out.returncode}): "
                              f"{(out.stderr or out.stdout)[-600:]}") from None
        self.token = got.get("access_token") or ""
        if not self.token:
            raise NativeError(f"{self.name}: claim returned no access_token")
        td.register_session(state, self.url, self.token)
        st, me = http("GET", f"{self.url}/v1/auth/me", self.token)
        user = str((me or {}).get("username") or ((me or {}).get("data") or {}).get("username") or "")
        self.person = user.split(":", 1)[1] if user.startswith("root:") else user

    def as_dict(self) -> dict:
        """What the record and a suite's `{nodes}` file hold. Never the token."""
        return {"url": self.url, "transport": self.transport, "canonical": self.canonical, "dial": self.dial,
                "claimed": bool(self.token), "person": self.person, "node_key_id": self.node_key_id,
                "home": str(self.home), "log": str(self.log_path), "alive": self.alive(), "starts": self.starts}


# ── the mesh ─────────────────────────────────────────────────────────────────

class NativeMesh:
    """The nodes of one topology under one work directory. `state` is where teardown's registry lives."""

    def __init__(self, binary: str, work: Path, clock, ports: Optional[PortPlan] = None, state: Optional[Path] = None,
                 env: Optional[dict] = None, rust_log: str = "info", health_timeout: float = HEALTH_TIMEOUT_S,
                 on_first_start: Optional[Callable[[], None]] = None):
        self.binary, self.work, self.clock = str(binary), Path(work), clock
        self.ports = ports or PortPlan()
        self.state = Path(state or work)
        self.base_env = dict(os.environ if env is None else env)
        self.rust_log, self.health_timeout = rust_log, health_timeout
        self.nodes: dict = {}
        self.topology: dict = {}
        self.on_first_start = on_first_start
        self.events: list = []

    @property
    def canonicals(self) -> list:
        return [n for n in self.nodes.values() if n.canonical]

    def node_env(self) -> dict:
        """The environment a node (or a CLI minting its identity) starts with: the TTL derived NOW from the time
        left, not a value inherited from the job (a node added late lapses no later than the first)."""
        base = {k: v for k, v in self.base_env.items() if k != "CIRIS_NODE_IDENTITY_TTL_S"}
        return self.clock.node_env({**base, "RUST_LOG": self.rust_log})

    def add(self, spec: dict, claim: Optional[bool] = None) -> NativeNode:
        name = spec["id"]
        if name in self.nodes:
            raise NativeError(f"node {name} is already in the mesh")
        canonical = bool(spec.get("canonical"))
        upstream = [] if canonical else [c.transport for c in self.canonicals]
        extra = [self.nodes[d].transport for d in spec.get("dial") or [] if d in self.nodes]
        home = self.work / "nodes" / name / "home"
        td.register_home(self.state, home)
        n = NativeNode(name, self.binary, home, self.ports.take(), self.work / "nodes" / name / "node.log",
                       canonical=canonical, dial=list(dict.fromkeys(upstream + extra)),
                       claim=bool(spec.get("claim", not canonical)) if claim is None else claim,
                       hidden=bool(spec.get("hidden")))
        if not canonical:
            keys = [c.node_key_id or c.node_code().get("key_id") for c in self.canonicals]
            if any(keys):
                n.env["CIRIS_MAIL_FORWARDERS"] = ",".join(k for k in keys if k)
        self.nodes[name] = n                                  # before start: a failed boot is still torn down
        first = self.clock.started is None
        self.clock.start()                                    # the clock starts at the first node
        if first and self.on_first_start:
            self.on_first_start()
        env = self.node_env()
        secs = n.start(env, self.state, self.health_timeout)
        self.events.append({"event": "boot", "node": name, "secs": secs, "port": n.port, "bootstrap": n.dial or "none"})
        if n.claim:
            n.do_claim(env, self.state)
            self.events.append({"event": "claim", "node": name, "person": n.person})
        return n

    def boot(self, t: dict) -> None:
        self.topology = t
        for spec in boot_order(t):
            if not spec.get("late"):
                self.add(spec)

    def spec_of(self, name: str) -> Optional[dict]:
        return next((n for n in self.topology.get("nodes") or [] if n.get("id") == name), None)

    def kill(self, name: str, sig: str = "KILL") -> Optional[int]:
        return self.nodes[name].signal(signal.SIGKILL if sig == "KILL" else signal.SIGTERM)

    def restart(self, name: str) -> float:
        n = self.nodes[name]
        if n.alive():
            n.signal(signal.SIGTERM)
        return n.start(self.node_env(), self.state, self.health_timeout)

    def stop_all(self) -> None:
        for n in reversed(list(self.nodes.values())):
            n.signal(signal.SIGTERM)

    def state_doc(self) -> dict:
        return {"topology": self.topology.get("name"), "nodes": {k: n.as_dict() for k, n in self.nodes.items()}}

    def write_state(self, path: Path) -> Path:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(self.state_doc(), indent=1), encoding="utf-8")
        return path


# ── the schedule (H19, minimal) ──────────────────────────────────────────────

def at_seconds(at: str) -> Optional[float]:
    at = str(at or "").strip()
    if not at.startswith("t+") or at[-1:] not in ("m", "s"):
        return None
    try:
        return float(at[2:-1]) * (60 if at[-1] == "m" else 1)
    except ValueError:
        return None


def check_schedule(schedule, t: Optional[dict]) -> tuple:
    """(refusals, unimplemented) for a schedule against a topology. A refusal fails `resolve`; an unimplemented op
    makes the run at best `unimplemented`, by name."""
    bad, later = [], []
    ids = {n["id"]: n for n in (t or {}).get("nodes") or []}
    for i, op in enumerate(schedule or []):
        if not isinstance(op, dict):
            bad.append(f"schedule[{i}] is a mapping")
            continue
        kind, node, at = op.get("op"), op.get("node"), str(op.get("at", ""))
        if kind in SCHEDULE_LATER:
            later.append(f"schedule[{i}] op {kind}: unimplemented ({SCHEDULE_LATER[kind]})")
            continue
        if kind not in SCHEDULE_OPS:
            bad.append(f"schedule[{i}]: op is one of {list(SCHEDULE_OPS) + sorted(SCHEDULE_LATER)}, not {kind!r}")
            continue
        if at.startswith("after:"):
            later.append(f"schedule[{i}] at {at}: unimplemented (an `after:` timing needs the plan's step hooks)")
            continue
        if at_seconds(at) is None:
            bad.append(f"schedule[{i}] at {at!r} is not t+<n>m or t+<n>s")
        if not isinstance(node, str) or not node:
            bad.append(f"schedule[{i}] ({kind}) names no node")
            continue
        if t is None:
            bad.append(f"schedule[{i}] ({kind} {node}) needs a topology the native provider boots")
        elif kind in ("kill", "restart") and node not in ids:
            bad.append(f"schedule[{i}] ({kind}) names {node!r}, which is not a node of the topology ({sorted(ids)})")
        elif kind == "add" and node in ids and not ids[node].get("late"):
            bad.append(f"schedule[{i}] (add) names {node!r}, which boots at the start (only a `late` node, or a "
                       "new id, is added)")
        if kind == "kill" and op.get("signal", "KILL") not in ("KILL", "TERM"):
            bad.append(f"schedule[{i}] (kill) signal is KILL or TERM, not {op.get('signal')!r}")
        extra = set(op) - {"at", "op", "node", "signal", "restart_after_s", "dial", "claim"}
        if extra:
            bad.append(f"schedule[{i}] has unknown member(s) {sorted(extra)}")
    return bad, later


class Scheduler(threading.Thread):
    """Runs the supported schedule entries on the mesh at their times from the clock's start; records each with its
    wall time and outcome. Stops at the deadline: an entry not yet due then is recorded as not run."""

    def __init__(self, mesh: NativeMesh, schedule, sleep: Callable[[float], None] = time.sleep):
        super().__init__(daemon=True, name="harness-schedule")
        self.mesh, self.sleep = mesh, sleep
        self.ops = sorted([(at_seconds(o.get("at")), i, o) for i, o in enumerate(schedule or [])
                           if isinstance(o, dict) and o.get("op") in SCHEDULE_OPS and at_seconds(o.get("at")) is not None],
                          key=lambda x: (x[0], x[1]))
        self.log: list = []
        self.stopped = threading.Event()

    def run(self) -> None:
        clock = self.mesh.clock
        for secs, i, op in self.ops:
            while not self.stopped.is_set():
                due = clock.started + secs - clock.now()
                if due <= 0:
                    break
                self.stopped.wait(min(due, 1.0))
            row = {"i": i, "op": op["op"], "node": op.get("node"), "at": op.get("at")}
            if self.stopped.is_set() or clock.expired():
                self.log.append({**row, "result": "not run: the mesh ended first"})
                continue
            row["wall"] = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
            row["t_s"] = round(clock.now() - clock.started, 1)
            try:
                row["result"] = self._do(op)
                row["ok"] = True
            except (NativeError, KeyError, OSError) as e:
                row["result"], row["ok"] = f"{type(e).__name__}: {e}"[:600], False
            self.log.append(row)

    def _do(self, op: dict) -> str:
        m, name = self.mesh, op["node"]
        if op["op"] == "add":
            spec = m.spec_of(name) or {"id": name, "dial": op.get("dial") or [], "claim": op.get("claim", True)}
            n = m.add({**spec, "late": False})
            return f"booted on {n.port}" + (" and claimed" if n.token else "")
        if op["op"] == "kill":
            code = m.kill(name, op.get("signal", "KILL"))
            out = f"SIG{op.get('signal', 'KILL')} (exit {code})"
            if op.get("restart_after_s") is not None:
                self.stopped.wait(float(op["restart_after_s"]))
                if self.stopped.is_set():
                    return out + "; not restarted: the mesh ended first"
                out += f"; restarted in {m.restart(name)} s"
            return out
        secs = m.restart(name)
        return f"SIGTERM, restarted on the same home in {secs} s"

    def finish(self, timeout: Optional[float]) -> None:
        self.join(timeout)
        self.stopped.set()
        self.join(5)
