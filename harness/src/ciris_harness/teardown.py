"""Teardown, run under `if: always()` inside the job that holds the mesh (and by the watchdog at the deadline).

    ciris-harness teardown --work "$RUNNER_TEMP/harness"

Whatever started something registered it in `<work>/harness-state.json` (`register_*` below). Teardown then:
  1. signs every registered session out (`POST <node>/v1/auth/logout`, as card_reach.sign_out does);
  2. SIGTERMs each registered process group and SIGKILLs what is left after the grace (30 s, as CIRISServer's
     harness/native/mesh.py does);
  3. deletes the registered homes, and only those under the work directory or $RUNNER_TEMP (a home anywhere else
     is named and left alone: teardown never deletes outside the run's own space).
A cancelled job still runs `always()` steps; a lost runner takes its processes with it. Either way the network side
is left to the identity TTL (capped.py). Every action and its outcome goes in `<work>/teardown.json`.
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import signal
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Callable, Optional

STATE = "harness-state.json"
GRACE_S = 30.0
#: The registry is read, changed and written; nodes may register from several threads (peer_churn).
_LOCK = threading.RLock()


def _state(work: Path) -> dict:
    p = Path(work) / STATE
    if not p.is_file():
        return {"pgids": [], "homes": [], "sessions": []}
    doc = json.loads(p.read_text(encoding="utf-8"))
    return {"pgids": doc.get("pgids") or [], "homes": doc.get("homes") or [], "sessions": doc.get("sessions") or []}


def _save(work: Path, doc: dict) -> None:
    Path(work).mkdir(parents=True, exist_ok=True)
    (Path(work) / STATE).write_text(json.dumps(doc, indent=1), encoding="utf-8")


def register_process(work: Path, pgid: int) -> None:
    with _LOCK:
        doc = _state(work)
        doc["pgids"].append(int(pgid))
        _save(work, doc)


def register_home(work: Path, home: Path) -> None:
    with _LOCK:
        doc = _state(work)
        doc["homes"].append(str(Path(home).resolve()))
        _save(work, doc)


def register_session(work: Path, node_url: str, token: str) -> None:
    with _LOCK:
        doc = _state(work)
        doc["sessions"].append({"node_url": node_url, "token": token})
        _save(work, doc)


def _logout(node_url: str, token: str) -> str:
    req = urllib.request.Request(node_url.rstrip("/") + "/v1/auth/logout", data=b"{}", method="POST",
                                 headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            return f"HTTP {r.status}"
    except urllib.error.HTTPError as e:
        return f"HTTP {e.code}"
    except (urllib.error.URLError, OSError) as e:
        return f"unreachable ({e})"


def _reap(pgid: int) -> None:
    """Collect exited members of a group this process started, so a zombie is not taken for a live process."""
    if not hasattr(os, "WNOHANG"):
        return
    while True:
        try:
            pid, _ = os.waitpid(-pgid, os.WNOHANG)
        except ChildProcessError:
            return
        if pid == 0:
            return


def _alive(pgid: int) -> bool:
    _reap(pgid)
    try:
        os.killpg(pgid, 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    return True


def teardown(work: Path, grace: float = GRACE_S, logout: Callable[[str, str], str] = _logout,
             roots: Optional[list] = None, sleep: Callable[[float], None] = time.sleep) -> dict:
    work = Path(work)
    doc = _state(work)
    roots = [Path(r).resolve() for r in (roots if roots is not None else
                                         [work, *([os.environ["RUNNER_TEMP"]] if os.environ.get("RUNNER_TEMP") else [])])]
    out: dict = {"sessions": [], "processes": [], "homes": []}
    for s in doc["sessions"]:
        out["sessions"].append({"node_url": s["node_url"], "result": logout(s["node_url"], s["token"])})
    if doc["pgids"] and not hasattr(os, "killpg"):
        out["processes"] = [{"pgid": p, "result": "unimplemented: no process groups on this OS (Windows); the "
                                                  "job's end stops them"} for p in doc["pgids"]]
    else:
        for p in doc["pgids"]:
            try:
                os.killpg(p, signal.SIGTERM)
                out["processes"].append({"pgid": p, "result": "SIGTERM"})
            except ProcessLookupError:
                out["processes"].append({"pgid": p, "result": "already gone"})
        end = time.monotonic() + grace
        while any(_alive(x["pgid"]) for x in out["processes"]) and time.monotonic() < end:
            sleep(0.2)
        for x in out["processes"]:
            if _alive(x["pgid"]):
                try:
                    os.killpg(x["pgid"], signal.SIGKILL)
                    x["result"] += f", SIGKILL after {grace:.0f} s"
                except ProcessLookupError:
                    pass
                except PermissionError as e:
                    x["result"] += f", SIGKILL refused ({e})"
    for h in doc["homes"]:
        hp = Path(h).resolve()
        if not any(r in hp.parents for r in roots):          # strictly inside the run's own space
            out["homes"].append({"home": h, "result": "left alone: not under the work directory or $RUNNER_TEMP"})
            continue
        shutil.rmtree(hp, ignore_errors=True)
        out["homes"].append({"home": h, "result": "deleted" if not hp.exists() else "could not delete"})
    work.mkdir(parents=True, exist_ok=True)
    (work / "teardown.json").write_text(json.dumps(out, indent=1), encoding="utf-8")
    return out


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--work", default=os.environ.get("RUNNER_TEMP", ".") + "/harness")
    ap.add_argument("--grace", type=float, default=GRACE_S)
    args = ap.parse_args(argv)
    out = teardown(Path(args.work), args.grace)
    print(f"teardown: {len(out['sessions'])} session(s) signed out, {len(out['processes'])} process group(s) "
          f"stopped, {sum(1 for h in out['homes'] if h['result'] == 'deleted')} home(s) deleted")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
