"""The bodies of the reusable workflow's `gate`, `mesh` and `platform` jobs, each writing one record.

    ciris-harness mesh --kind gate --records records [--target new_id]
    ciris-harness mesh --kind mesh --chunk '{"chunk": "all", "mode": "suite"}' --records records --work "$W"
    ciris-harness mesh --kind platform --chunk '{"platform": "linux", ...}' --records records --work "$W"

WHAT RUNS TODAY, AND WHAT DOES NOT. The gate job runs the consumer's destinations check and plans the target when
the manifest has cards (a consumer without cards has nothing to gate, and writes no gate record). The mesh and
platform jobs need a way to start nodes (the native provider, H7) and to bring an app up on a runner (the platform
lift, H11), and neither is in the engine yet. So they write a record whose verdict is `unimplemented`, naming the
item, with the mesh clock's record showing that no node started (held 0 s against the cap). They never pass.

THE CLOCK. When a provider exists, it calls `MeshClock.start()` as its first node starts, starts every node with
`clock.node_env()` (the identity TTL derived at that moment), and runs under `clock.watchdog(teardown)`, which ends
the mesh at the deadline. The record's `mesh` member is `clock.as_record()`; the job summary prints
`clock.summary()`, the seconds held against the cap.
"""

from __future__ import annotations

import argparse
import json
import os
import time
from pathlib import Path
from typing import Callable, Optional

from ciris_harness import capped
from ciris_harness import components as comp
from ciris_harness import harness_config as hc

#: What each mesh-holding kind is waiting on, by build-order item.
UNIMPLEMENTED = {
    "mesh": "the native provider that boots and claims a topology on this runner is H7, not in the engine yet",
    "platform": "the platform bring-up (emulator, simulator, desktop app) is H11, not in the engine yet; "
                "CIRISClient's legs still run in its own five-platform workflow",
}
#: A provider registered by a consumer or a later engine: kind -> (chunk, clock, work) -> record fields.
PROVIDERS: dict[str, Callable] = {}


def register(kind: str, fn: Callable) -> None:
    PROVIDERS[kind] = fn


def _record(kind: str, verdict: str, why: Optional[str], extra: dict) -> dict:
    doc = {"command": kind, "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "verdict": verdict,
           "ok": verdict == "pass", "failure": why}
    comps = comp.from_env()
    if comps is not None:
        doc["components"] = comps
    doc.update(extra)
    return doc


def gate(target: str = "", cfg: Optional[hc.HarnessConfig] = None) -> Optional[dict]:
    """The consumer's card gate: the destinations check, then the target's plan. None when it has no cards."""
    cfg = cfg or hc.current()
    if cfg.cards is None:
        return None
    from ciris_harness import card_plan as cp  # noqa: PLC0415
    j = cp.Journey(cfg=cfg)
    r = cp.check_exits(j)
    extra: dict = {"problems": r.problems, "reached": r.reached}
    if r.problems:
        return _record("gate", "fail", "; ".join(r.problems[:5]), extra)
    if target and target in j.ov.destinations:
        try:
            from ciris_harness.first_run import DEFAULT_TEXTS  # noqa: PLC0415
            extra["plan"] = cp.plan(j, target, texts=dict(DEFAULT_TEXTS)).as_dict()
        except cp.PlanError as e:
            return _record("gate", "fail", f"{target}: {e}", extra)
    return _record("gate", "pass", None, extra)


def hold(kind: str, chunk: dict, clock: capped.MeshClock, work: Path) -> dict:
    """One mesh-holding job. A registered provider does the work; with none, `unimplemented` by name."""
    fn = PROVIDERS.get(kind)
    if fn is None:
        clock.end("no provider")
        return _record(kind, "unimplemented", UNIMPLEMENTED[kind], {"chunk": chunk, "mesh": clock.as_record()})
    try:
        fields = fn(chunk, clock, work) or {}
        verdict = fields.pop("verdict", "pass")
        why = fields.pop("failure", None)
    except Exception as e:  # noqa: BLE001 — the record says what broke, then the job is red
        verdict, why, fields = "error", f"{type(e).__name__}: {e}", {}
    clock.end("done")
    return _record(kind, verdict, why, {"chunk": chunk, "mesh": clock.as_record(), **fields})


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--kind", choices=("gate", "mesh", "platform"), required=True)
    ap.add_argument("--chunk", default="{}")
    ap.add_argument("--target", default="")
    ap.add_argument("--records", default="records")
    ap.add_argument("--work", default=os.environ.get("RUNNER_TEMP", ".") + "/harness")
    ap.add_argument("--summary", type=Path, default=os.environ.get("GITHUB_STEP_SUMMARY") or None)
    args = ap.parse_args(argv)
    out = Path(args.records)
    out.mkdir(parents=True, exist_ok=True)
    if args.kind == "gate":
        try:
            doc = gate(args.target)
        except hc.HarnessError as e:
            doc = _record("gate", "error", f"HarnessError: {e}", {})
        if doc is None:
            print("gate: the manifest names no cards; nothing to gate")
            return 0
        name, line = "gate.json", f"gate: {doc['verdict']}" + (f" ({doc['failure']})" if doc["failure"] else "")
    else:
        chunk = json.loads(args.chunk or "{}")
        clock = capped.MeshClock.from_env()
        doc = hold(args.kind, chunk, clock, Path(args.work))
        tag = chunk.get("platform") or chunk.get("chunk") or "all"
        name = f"{args.kind}-{tag}.json"
        line = f"{args.kind} {tag}: {doc['verdict']}" + (f" ({doc['failure']})" if doc["failure"] else "") \
            + f"; {clock.summary()}"
    (out / name).write_text(json.dumps(doc, indent=1, sort_keys=True, default=str) + "\n", encoding="utf-8")
    print(line)
    if args.summary:
        with Path(args.summary).open("a", encoding="utf-8") as fh:
            fh.write(f"- {line}\n")
    return 0 if doc["verdict"] in ("pass", "unimplemented") else 1


if __name__ == "__main__":
    raise SystemExit(main())
