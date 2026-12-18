"""The call matrix: two nodes on this machine, two clients in one call, one cell at a time.

    python3 -m testing.gate.call_matrix --node-binary <ciris-server> --work <dir>
    python3 -m testing.gate.call_matrix --node-binary <ciris-server> --work <dir> --cells audio_only,screen_share

WHAT IT IS FOR. Until this there was no check of a call between two clients at
all: `call_video.py` went with the old workflow (62951da9) and nothing replaced
it. What it checked was thin, too. One pattern (320x180) and one tone, "a
picture is on screen" as the whole video verdict, fixed ports, fixed sleeps, and
a wait that ran out was written down as a pass. So a call could send the wrong
size, sideways, frozen, or nothing after the first second, and stay green.

WHAT A CELL IS. Two clients, A and B, each on its own node, in ONE call that
is set up once (`call_setup`, the first row) and kept for the run; in it, one
thing varied per cell, and a verdict made of what the OTHER END MEASURED:
frames heard and their pitch and level against what was sent; pictures decoded,
their size against the size rule (`VideoSizing`), upright, each one once and in
turn, the time to the first; the `[echo]` line's reduction. The cells are in
`CELLS` below; their bodies are in `CallMatrixTest.kt`, which this runs.
Setting calls up and taking them down again and again is the session's check,
not this one's: joined and left per cell, the second call in a room mostly
never linked the two nodes within a minute on ciris-server 0.7.1 (2026-12-17).

WHAT IS REAL AND WHAT IS NOT. Real: two `ciris-server` processes, claimed and
paired by the two-node fixture's own steps (`two_node.PeerNode`, `two_node.seed`),
the node's call routes and frames sockets, and the client's call stack below
the screen (`CallSession`, `CallShare`, `CallAudio`, `CallVideo`, Opus, AV1,
test mode's supplied media). NOT real, and each is a row in `NOT_RUN`: the
screen (`CallViewModel`, the call screens), a sound card, a camera, and every
platform but desktop.

NO FIXED PORT, NO FIXED SLEEP. Each node gets a free pair of ports found at
start. Each cell waits for the thing it needs and fails with its name ("waited
40 s for B to decode 30 pictures from A (decoded 3)"); a wait that runs out is
a failure, never a pass. A cell that was not asked for is `not run`, and so is
everything in `NOT_RUN`: neither is a pass.

THE NODES ARE THIS RUN'S OWN. Each has a key id minted here
(`two_node.unique_key_id`), a home under `--work`, and `--bootstrap` naming the
other node or `none`: no real install's key is opened and no public host is
dialled. Both are stopped and their homes deleted when the run ends, however it
ends. The two owner sessions are handed to the test in a file under `--work`
that only this user can read; it is deleted with the homes, and the sessions
die with the nodes.
"""

from __future__ import annotations

import argparse
import json
import os
import socket
import subprocess
import sys
import time
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Tuple

from testing.gate import two_node
from testing.gate.two_node import FixtureUnavailable, PeerNode, PeerSpec

#: The one call every cell is run in: always run, and when it fails every cell asked for fails with its reason.
SETUP = "call_setup"

#: The desktop cells, in the order they run. `CallMatrixTest.kt` holds their
#: bodies and refuses a name it does not know; testing/test_call_matrix.py holds the two lists together.
CELLS: Tuple[Tuple[str, str], ...] = (
    (SETUP, "both join one call, and each sees the other in it"),
    ("audio_only", "both talk, no camera: each hears the other's pitch at the level it was sent"),
    ("video_640x480", "a 640x480 camera is decoded 640x480, upright, in turn"),
    ("video_1280x720", "a 1280x720 camera is decoded 640x360"),
    ("video_1920x1080", "a 1920x1080 camera is decoded 640x360"),
    ("video_portrait_480x640", "a portrait 480x640 camera is decoded 480x640"),
    ("video_portrait_720x1280", "a portrait 720x1280 camera is decoded 360x640"),
    ("video_not_16_854x480", "a size that is no multiple of 16 is decoded 640x360"),
    ("video_size_changes", "the camera goes from 640x480 to 480x640 mid-call and the receiver follows"),
    ("screen_share", "a 1920x1080 screen is shared beside the camera and decoded 1280x720"),
    ("camera_missing", "one side has no camera: sound both ways, pictures one way"),
    ("camera_busy", "one side's camera does not open and says why: the call goes on"),
    ("microphone_missing", "one side has no microphone: it hears and is seen, and is not heard"),
    ("clip_ends", "a one-second clip ends and starts again with no gap"),
    ("both_sending", "both cameras and both voices at once"),
    ("echo", "one side's microphone hears the other through a room: the [echo] line's reduction"),
)

#: What this matrix does not run, and why. Printed with every run: not run is not passed.
NOT_RUN: Tuple[Tuple[str, str], ...] = (
    ("the call screen and CallViewModel", "the cells drive the call stack below the screen; a two-app run needs the "
     "desktop jar twice and first run on each, which the old call_video.py did and nothing does now"),
    ("a real microphone and speaker", "a sound card is not part of this run; DesktopAudioLoopbackTest covers real "
     "lines where a machine has them (CI's Linux leg, with virtual devices)"),
    ("a real camera, and a camera held by another program", "opening a camera asks the person for permission; "
     "camera_busy is a device that does not open, not a camera in use"),
    ("Android, iOS and the browser", "this is the desktop's codecs and capture; the size rule and the keyframes "
     "are common code and unit-tested, the other platforms' encoders are not run here"),
    ("three or more people, and a relay", "two clients, each on its own node, directly linked"),
    ("a call set up again in the same room", "every cell is run in one call; joined and left per cell, the second "
     "call in a room mostly never showed the first person the second on ciris-server 0.7.1, which is the session's "
     "and the node's to answer"),
)


def free_port_pair(host: str = "127.0.0.1", tries: int = 50) -> int:
    """A port P with P and P+1 both free: a node's transport and its read API. Asked of the system, never fixed."""
    for _ in range(tries):
        with socket.socket() as s:
            s.bind((host, 0))
            port = s.getsockname()[1]
        if port >= 65535:
            continue
        try:
            with socket.socket() as a, socket.socket() as b:
                a.bind((host, port))
                b.bind((host, port + 1))
        except OSError:
            continue
        return port
    raise FixtureUnavailable(f"no two free ports in a row on {host} after {tries} tries")


def pick(asked: Optional[str]) -> List[str]:
    """The cells asked for, in matrix order. An unknown name is refused, not skipped."""
    names = [n for n, _ in CELLS]
    if not asked:
        return names
    want = [c.strip() for c in asked.split(",") if c.strip()]
    unknown = [c for c in want if c not in names]
    if unknown:
        raise SystemExit(f"no such cell: {', '.join(unknown)} (cells: {', '.join(names)})")
    return [n for n in names if n in want or n == SETUP]


def board(results: Sequence[Dict[str, Any]], asked: Sequence[str], server: str) -> Tuple[str, int]:
    """The matrix as text and the count of cells that did not pass. Every cell has a row; so has every NOT_RUN."""
    by_name = {r.get("name"): r for r in results}
    lines = [f"call matrix: desktop, two nodes (ciris-server {server})", ""]
    bad = 0
    for name, what in CELLS:
        r = by_name.get(name)
        if r is None:
            # Asked for and no result is a failure of the run, not a skip.
            if name in asked:
                bad += 1
                lines.append(f"  FAILED   {name}: asked for, and the run gave no result for it")
            else:
                lines.append(f"  not run  {name}: not asked for in this run")
            continue
        ok = r.get("status") == "ran"
        bad += 0 if ok else 1
        lines.append(f"  {'ran     ' if ok else 'FAILED  '} {name} ({r.get('seconds', 0):.0f} s): {what}")
        if not ok:
            lines.append(f"           what failed: {r.get('failure')}")
        for k, v in (r.get("measured") or {}).items():
            lines.append(f"           {k}: {v}")
    lines.append("")
    for name, why in NOT_RUN:
        lines.append(f"  not run  {name}: {why}")
    return "\n".join(lines), bad


def run(binary: Path, work: Path, cells: List[str], client: Path, gradle_lock: Optional[Path],
        timeout: float, keep: bool) -> int:
    work = Path(work).resolve()
    work.mkdir(parents=True, exist_ok=True)
    binary = two_node.resolve_binary(binary)
    spec_file = work / "matrix.json"
    results_file = work / "results.json"
    results_file.unlink(missing_ok=True)
    pa = free_port_pair()
    a_spec = PeerSpec(binary=binary, home=work / "a" / "home", key_id=two_node.unique_key_id("ciris-matrix-a"), port=pa)
    pb = free_port_pair()
    while abs(pb - pa) < 2:
        pb = free_port_pair()
    b_spec = PeerSpec(binary=binary, home=work / "b" / "home", key_id=two_node.unique_key_id("ciris-matrix-b"),
                      port=pb, bootstrap_peers=[a_spec.listen_addr])
    a, b = PeerNode(a_spec, work / "a"), PeerNode(b_spec, work / "b")
    server = "?"
    results: List[Dict[str, Any]] = []
    try:
        t0 = time.monotonic()
        print(f"node A {a_spec.key_id} on {a_spec.listen_addr}, node B {b_spec.key_id} on {b_spec.listen_addr}", flush=True)
        a.start()
        party_a = a.claim()
        party_a.name = "local"
        b.start()
        party_b = b.claim()
        status, health = two_node.http("GET", f"{a_spec.read_url}/health", timeout=5)
        server = str(health.get("version", "?")) if isinstance(health, dict) else "?"
        values = two_node.seed(party_a, party_b)
        if not values.room_id:
            raise FixtureUnavailable(f"the two nodes were paired and no room came of it: {values.notes}")
        print(f"two nodes paired, room keyed, after {time.monotonic() - t0:.0f} s", flush=True)
        spec_file.touch(mode=0o600)
        spec_file.write_text(json.dumps({
            "a": {"url": party_a.url, "token": party_a.token},
            "b": {"url": party_b.url, "token": party_b.token},
            "room": values.room_id, "cells": [c for c in cells if c != SETUP], "results": str(results_file),
        }), encoding="utf-8")
        cmd = ["./gradlew", "-q", ":shared:desktopTest", "--tests", "*CallMatrixTest*", "--rerun"]
        if gradle_lock:
            cmd = ["/usr/bin/lockf", str(gradle_lock), *cmd]
        env = dict(os.environ, CIRIS_CALL_MATRIX=str(spec_file))
        got = subprocess.run(cmd, cwd=str(client), env=env, capture_output=True, text=True, timeout=timeout)
        (work / "gradle.txt").write_text(got.stdout + "\n" + got.stderr, encoding="utf-8")
        if results_file.is_file():
            results = json.loads(results_file.read_text(encoding="utf-8")).get("cells", [])
        elif got.returncode:
            print(f"::error::the matrix test did not run to its results (gradle exited {got.returncode}); "
                  f"see {work / 'gradle.txt'}", file=sys.stderr)
    except FixtureUnavailable as e:
        print(f"::error::the two nodes could not be stood up: {e}", file=sys.stderr)
    finally:
        spec_file.unlink(missing_ok=True)
        for node in (b, a):
            try:
                node.stop(keep_home=keep)
            except Exception as e:  # noqa: BLE001 - the other node is still stopped
                print(f"::warning::stopping a node: {e}", file=sys.stderr)
    text, bad = board(results, cells, server)
    print(text)
    (work / "board.txt").write_text(text + "\n", encoding="utf-8")
    return 1 if bad else 0


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--node-binary", type=Path, required=True, help="a ciris-server binary")
    ap.add_argument("--work", type=Path, required=True, help="a directory for this run: node homes, logs, the board")
    ap.add_argument("--cells", help="comma-separated cell names; all of them when absent")
    ap.add_argument("--client", type=Path, default=Path(__file__).resolve().parents[2] / "client",
                    help="the client tree whose desktop test is run")
    ap.add_argument("--gradle-lock", type=Path, help="a lock file to take for the Gradle run (one heavy build at a time)")
    ap.add_argument("--timeout", type=float, default=1800.0, help="seconds the Gradle run may take")
    ap.add_argument("--keep-homes", action="store_true", help="leave the node homes and logs for a look")
    args = ap.parse_args(argv)
    return run(args.node_binary, args.work, pick(args.cells), args.client, args.gradle_lock, args.timeout, args.keep_homes)


if __name__ == "__main__":
    raise SystemExit(main())
