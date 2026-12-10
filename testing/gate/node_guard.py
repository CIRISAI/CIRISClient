"""Two questions every node start must answer: are its ports free, and did its mesh start.

    # before starting a node: wait until nothing listens on its edge and read ports
    python3 -m testing.gate.node_guard ports-free --port 4242 --port 4243 --timeout 60
    # after it serves /health: fail when its log says it runs without a mesh
    python3 -m testing.gate.node_guard mesh --log node.log

WHY. `/health` on the read API answers "ok" whether or not the node's mesh
started. A node started while the last one's edge port (4242) was still held
logs

    mesh: host-side start step failed; the node runs without a mesh
    error="… Address already in use (os error 98)"

and serves anyway. It then has no room keys (`POST /v1/notes` 503
`chat.room_keys_unavailable`), its contact code includes no device, and it can
never seat a room. The 0.6 dry run of 2026-12-05 was read as two client
failures and two skip rises before anyone looked at the node's log; each was
this. So a run on such a node is INVALID, and it is refused at bring-up with
the log line, not judged.

One place, used by the composite action (.github/actions/ciris-node), by the
two-node fixture's peer and by the call check's peer (testing/gate/two_node.py
`PeerNode.start`), and by node_fixture.py. Stdlib only.
"""
from __future__ import annotations

import argparse
import json
import re
import socket
import sys
import time
import urllib.request
from pathlib import Path
from typing import Any, Callable, List, Optional, Sequence

#: What a node logs when its transport could not start. It still answers /health.
NO_MESH = "runs without a mesh"

_ANSI = re.compile(r"\x1b\[[0-9;]*m")


def mesh_failure(log_text: str) -> str:
    """The log line in which a node says it runs without a mesh, or ""."""
    for line in log_text.splitlines():
        if NO_MESH in line:
            return _ANSI.sub("", line).strip()
    return ""


def mesh_failure_in(log: Path) -> str:
    """[mesh_failure] of a log file. A log that cannot be read says nothing
    either way, and that is an error of its own: the caller asked about a node
    whose log it cannot show."""
    return mesh_failure(Path(log).read_text(encoding="utf-8", errors="replace"))


def health_mesh(health: Any) -> str:
    """`mesh` on `GET /health`: "up" or "down" where the node says (ciris-server
    e06b8e71 and later), "" where it has no such member (the 0.6.0 wheel ce008520)."""
    got = health.get("mesh") if isinstance(health, dict) else None
    return got if got in ("up", "down") else ""


def mesh_verdict(health: Any, log_text: str) -> str:
    """Why this node has no mesh, or "" when it has one.

    THE NODE'S OWN ANSWER FIRST: `/health` `mesh: "down"` is a failure and
    `"up"` is not, whatever the log holds (a log is appended to across
    restarts). Without the member the log line decides. A `down` is reported
    with the log's line when there is one: on e06b8e71 `/health` carries no
    reason of its own (seen: `{"mesh": "down", "status": "ok"}` with the bind
    error only in the log)."""
    said, line = health_mesh(health), mesh_failure(log_text)
    if said == "up":
        return ""
    if said == "down":
        why = {k: v for k, v in health.items() if k.startswith("mesh") and k != "mesh"}
        return f'GET /health says mesh: "down"{" " + json.dumps(why) if why else ""}' + (f"; log: {line}" if line else "")
    return line


def read_health(url: str, timeout: float = 5.0) -> Any:
    """The JSON of `GET <url>` or None: no answer is not a verdict."""
    try:
        with urllib.request.urlopen(url, timeout=timeout) as resp:
            return json.loads(resp.read().decode())
    except Exception:  # noqa: BLE001 - any failure means "the node did not say"
        return None


def port_held(host: str, port: int) -> bool:
    """Does something accept TCP on host:port? A node just killed keeps its
    edge port for seconds after its read API stopped answering."""
    try:
        with socket.create_connection((host, port), timeout=1.0):
            return True
    except OSError:
        return False


def held_ports(host: str, ports: Sequence[int], held: Callable[[str, int], bool] = port_held) -> List[int]:
    return [p for p in ports if held(host, p)]


def wait_ports_free(host: str, ports: Sequence[int], timeout: float,
                    held: Callable[[str, int], bool] = port_held,
                    clock: Callable[[], float] = time.monotonic,
                    sleep: Callable[[float], None] = time.sleep) -> List[int]:
    """Wait until nothing listens on any of `ports`. Returns the ports STILL
    held when `timeout` ran out ([] = all free)."""
    started = clock()
    while True:
        busy = held_ports(host, ports, held)
        if not busy or clock() - started >= timeout:
            return busy
        sleep(1.0)


def main(argv: Optional[List[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    f = sub.add_parser("ports-free", help="wait until nothing listens on the given ports")
    f.add_argument("--host", default="127.0.0.1")
    f.add_argument("--port", type=int, action="append", required=True)
    f.add_argument("--timeout", type=float, default=60.0)
    m = sub.add_parser("mesh", help="fail when the node says (GET /health `mesh`) or logs that it has no mesh")
    m.add_argument("--log", type=Path, required=True)
    m.add_argument("--health", default="", help="the node's /health URL; its `mesh` member decides when present")
    args = ap.parse_args(argv)
    if args.cmd == "ports-free":
        busy = wait_ports_free(args.host, args.port, args.timeout)
        if busy:
            print(f"::error::something still listens on {args.host} port(s) {busy} after {args.timeout:.0f}s; "
                  f"a node started now would run without a mesh", file=sys.stderr)
            return 1
        print(f"ports {args.port} on {args.host} are free")
        return 0
    health = read_health(args.health) if args.health else None
    try:
        said = mesh_verdict(health, Path(args.log).read_text(encoding="utf-8", errors="replace"))
    except OSError as e:
        print(f"::error::the node log {args.log} cannot be read ({e}); whether its mesh started is unknown",
              file=sys.stderr)
        return 1
    if said:
        print(f"::error::the node started WITHOUT A MESH; this run is invalid, not a result. {args.log}: {said[-400:]}",
              file=sys.stderr)
        return 1
    how = f'GET /health says mesh: "{health_mesh(health)}"' if health_mesh(health) else f"no '{NO_MESH}' line (no `mesh` member on /health)"
    print(f"{args.log}: {how}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
