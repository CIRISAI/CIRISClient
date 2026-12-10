"""First run, driven from the cards: destinations, plans, runs, covering, chaos, and dials across devices.

    python3 -m ciris_harness.first_run destinations                       # the destinations check
    python3 -m ciris_harness.first_run plan new_id                         # one trace, as text (--json for data)
    python3 -m ciris_harness.first_run plan not_claimed --answers claim=failed+done --queue
    python3 -m ciris_harness.first_run run new_id --test-url http://127.0.0.1:9091 --node-url http://127.0.0.1:4243
    python3 -m ciris_harness.first_run run new_id --dry                    # what the run would do and wait for
    python3 -m ciris_harness.first_run cover --origin CSD-083 --mode node  # traces that reach every case of the chain
    python3 -m ciris_harness.first_run chaos --seed 7 --origin CSD-083 --mode node [--dry | --test-url ...]
    python3 -m ciris_harness.first_run dial plan testing/gate/dials/five_devices.yaml
    python3 -m ciris_harness.first_run dial run testing/gate/dials/five_devices.yaml --devices devices.json
    python3 -m ciris_harness.first_run worker --device b --test-url http://127.0.0.1:9092 --rendezvous URL --run ID
    python3 -m ciris_harness.first_run relay --listen 0.0.0.0:7480
    python3 -m ciris_harness.first_run replay harness-records/run-<time>.json   # re-plan a record; red if it moved
    python3 -m ciris_harness.first_run --manifest other/ciris-harness.json plan new_id   # another host's cards

WHERE THE PATHS COME FROM. `harness_config.HarnessConfig`: `--manifest` / `--cards` / `--destinations` /
`--cases` here, else the `ciris-harness.json` found from the working directory up, else `CIRIS_HARNESS_*`. The
app, the navigation and the failure type a session raises are the host's (`harness_ports`; this repo's are in
`host_adapters.py`), looked up only when a command needs them.

RECORDS. `run`, `dial run`, `cover` and `chaos` each write one run record (`run_record.py`; `--record PATH`, or
`harness-records/` under the working directory). `replay <record>` re-plans it and fails before driving anything
when a card, the overlay or the dial has moved the plan.

THE FIVE-PLATFORM SWITCH. `testing/gate/run_flows.py sign_in` makes the session every flow starts from. With
`CIRIS_FIRST_RUN=card` in the environment it calls `establish()` below (the card-driven run to `new_id`, or
`new_id_with_agent` on a with-AI leg, then the destination's node post-condition) in place of
`session_fixture.run_setup` and the `setup_outcomes` grading. Unset, nothing changes. In the five-platform workflow
it is the dispatch input `first_run` (script | card | card-lenient, the last with CIRIS_CARD_STRICT=0 while the
screens still draw old tags), set for every leg in the workflow's `env:`. Each leg's report and board line say which
ran, and a card run leaves `first_run_card.json` / `.txt` (the plan, the steps driven with their timings, the node's
post-condition reads, the verdict, and the harness provenance) in `shots/flows-<leg>/`, which the gallery tile
summarises.

`devices.json` for a dial: {"a": {"test_url": "http://127.0.0.1:9091", "node_url": "http://127.0.0.1:4243"},
"b": {"remote": true}, "c": {"api": "http://127.0.0.1:4245", "bindings": "bindings.json"}, ...}. A device with
`remote: true` is driven by a worker through `--rendezvous`; one with `api:` is a bare node driven over its HTTP API
(`api_device.py`), with the bindings that say which route answers each instance.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
from pathlib import Path

from ciris_harness import card_plan as cp
from ciris_harness import harness_config as hc
from ciris_harness import harness_ports as ports
from ciris_harness import run_record as rr
from ciris_harness import stills

DEFAULT_TEXTS = {"username": "qaadmin", "password": "QaAdmin!2345", "label": "gate", "name": "gate"}


def _texts(args) -> dict:
    t = dict(DEFAULT_TEXTS)
    for kv in getattr(args, "text", None) or []:
        k, _, v = kv.partition("=")
        t[k] = v
    if getattr(args, "username", None):
        t["username"] = args.username
    if getattr(args, "password", None):
        t["password"] = args.password
    return t


def _ctx(args) -> dict | None:
    return {"mode": args.mode} if getattr(args, "mode", None) else None


def _navigator(has_agent: bool = False):
    """The host's navigator (harness_ports.Navigator), looked up when a step first navigates, not before."""
    def go(drv, other: dict) -> str | None:
        return ports.need("navigator")(has_agent)(drv, other)
    return go


def _screen(base_url: str):
    """The host's app driver (harness_ports.Screen) for an automation server at `base_url`."""
    return ports.need("screen")(base_url)


def _node_reader():
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    return ports.host().node_reader or dr.HttpNodeReader()


def _print_trace(t: cp.Trace, texts: dict, as_json: bool, queue: bool) -> None:
    if as_json:
        print(json.dumps(t.as_dict(), indent=1, sort_keys=True))
        return
    print(f"destination: {t.exit}   cards: {' -> '.join(t.cards)}   contexts: {t.contexts}")
    for line in t.lines(texts):
        print(line)
    if t.unarmable:
        print("cannot be armed on a real node:")
        for u in t.unarmable:
            print(f"  {u}")
    if queue:
        from ciris_harness import card_drive as dr  # noqa: PLC0415
        print("case proxy queue:", json.dumps(dr.proxy_queue(t.steps)))


def drive_trace(t: cp.Trace, drv, texts: dict, node_url: str | None, agent_url: str | None = None,
                control: str | None = None, strict: bool = True, j: cp.Journey | None = None,
                timeout: float = 60.0, log=print, sink: dict | None = None, settle: float = 60.0,
                after_step=None) -> dict:
    """Arm the proxy queue, drive the trace, read the node. Returns the report as a dict; raises DriveFailure.

    `sink`, when given, receives the live `card_drive.Report` under "report" before the first step, and the armed
    queue under "armed", so a caller can still write what was driven when the run goes red."""
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    j = j or cp.Journey()
    q = dr.proxy_queue(t.steps)
    if sink is not None:
        sink["armed"] = q
    if q:
        if not control:
            raise dr.DriveFailure(f"the trace needs {len(q)} armed answer(s) and no case proxy control URL was given")
        from ciris_harness.case_proxy import Control  # noqa: PLC0415
        Control(control).queue(f"first_run/{t.exit}", q)
    node = _node_reader()
    d = dr.DeviceDriver(drv, timeout=timeout, strict=strict, texts=texts, navigate=_navigator(), log=log, node=node)
    if sink is not None:
        sink["report"] = d.report
    d.run(t.steps, after_step=after_step)
    if t.exit in j.ov.destinations and node_url:
        # The last steps are the app's own (Apply's writes, then opening the app), and the node answers them
        # after the screen has moved on, so the post-condition is read until it holds or `settle` runs out
        # (first seen on a real node: every read failed one second before the claim landed).
        deadline = time.monotonic() + settle
        while True:
            token = node.login(node_url, texts.get("username", ""), texts.get("password", ""))
            d.report.holds = dr.check_holds(j, t.exit, t.finals, node_url, agent_url, token, get=node.get)
            bad = [h for h in d.report.holds if h["result"] == "fail"]
            if not bad or time.monotonic() >= deadline:
                break
            time.sleep(2.0)
        if bad:
            d.report.ok = False
            d.report.failure = "the node does not hold what the destination says: " + "; ".join(
                f"{h['read']} {h['why']}" for h in bad)
            raise dr.DriveFailure(d.report.failure)
    return d.report.as_dict()


#: What `establish` leaves in the leg's artifacts, next to the flow reports (CIRISClient#395).
OUT_JSON = "first_run_card.json"
OUT_TEXT = "first_run_card.txt"


def observe(j, drv, timeout: float = 45.0, poll: float = 0.5) -> dict:
    """What the app shows before the run is planned: the first `observe:` row of the overlay whose tag is drawn.
    Returns {drawn, says, answers}; with no rows, or none drawn in time, the answers are empty and the plan
    keeps the overlay's defaults (and a run on a node that answers otherwise fails at that step, as before)."""
    rows = j.ov.observations()
    if not rows:
        return {"drawn": None, "says": "the overlay observes nothing", "answers": {}}
    end = time.monotonic() + timeout
    while True:
        try:
            tags = {e.test_tag for e in drv.tree()}
        except Exception:  # noqa: BLE001 — a tree read mid-transition is not an answer
            tags = set()
        for r in rows:
            if r["drawn"] in tags:
                return r
        if time.monotonic() > end:
            return {"drawn": None, "says": f"none of {[r['drawn'] for r in rows]} was drawn in {timeout:.0f}s",
                    "answers": {}}
        time.sleep(poll)


def establish(drv, username: str, password: str, llm=None, log=print, out_dir: Path | str | None = None,
              mode: str | None = None) -> str:
    """The five-platform runner's first run (CIRIS_FIRST_RUN=card): the card-driven run to `new_id`
    (`new_id_with_agent` when `llm` is given), then the node's post-condition. Raises the host's failure type
    (here session_fixture.SessionUnavailable, through harness_ports).

    `out_dir` (default `$CIRIS_FIRST_RUN_OUT`; neither, and nothing is written) receives `first_run_card.json` (the
    plan it followed, the destination, the node post-condition reads, timings, the verdict, the harness provenance)
    and `first_run_card.txt` (the same, to read), whether the run passed, went red, or could not be planned. Every
    failure, including cards that do not load mid-rebuild, is that failure type naming it, never a traceback.

    `mode` is the app's own (`node` or `agent`): a caller that knows which app it drives says so. Without it,
    `$CIRIS_CARD_MODE`, then `agent` with an `llm` and `node` without. The variable describes the LEG's app; a
    second app the leg starts (the call check's desktop peer, a node-only client) passes its own, because the iOS
    leg's `agent` planned that peer's wizard with a "Your agent" step it never draws (local iOS leg, 2026-12-10)."""
    failure = ports.failure_type()
    dest = "new_id_with_agent" if llm is not None else "new_id"
    mode = mode or os.environ.get("CIRIS_CARD_MODE") or ("agent" if llm is not None else "node")
    strict = os.environ.get("CIRIS_CARD_STRICT", "1") != "0"
    out = out_dir or os.environ.get("CIRIS_FIRST_RUN_OUT") or None
    texts = {**DEFAULT_TEXTS, "username": username, "password": password}
    record: dict = {"first_run": "card", "destination": dest, "mode": mode, "strict": strict, "ok": False,
                    "stage": "plan", "failure": None, "plan": None, "plan_lines": [], "report": None,
                    "node_url": None, "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
                    "harness": None, "armed": []}
    t0 = time.monotonic()
    sink: dict = {}
    try:
        try:
            from ciris_harness import card_drive as dr  # noqa: PLC0415
            j = cp.Journey()
            seen = observe(j, drv)
            record["observed"] = seen
            if seen["drawn"]:
                log(f"  first run (card): the app drew {seen['drawn']}: {seen['says']}")
            t = cp.plan(j, dest, answers=dict(seen["answers"]) or None, texts=texts,
                        context=None if dest == "new_id_with_agent" else {"mode": mode})
        except cp.PlanError as e:
            raise failure(f"first run (card): no plan to {dest}: {e}") from None
        except Exception as e:  # noqa: BLE001 — cards mid-rebuild can fail to load in any way; say which
            raise failure(
                f"first run (card): the cards could not be planned to {dest} ({type(e).__name__}: {e}); "
                "the leg's first_run=script does not need them") from None
        try:
            record["harness"] = rr.provenance(j)
        except Exception as e:  # noqa: BLE001 — provenance is recorded, never a reason the leg goes red
            record["harness"] = {"error": f"{type(e).__name__}: {e}"}
        record["plan"] = t.as_dict()
        record["plan_lines"] = t.lines({k: v for k, v in texts.items() if k != "password"})
        record["stage"] = "drive"
        if llm is not None:
            texts.update({"api_key": getattr(llm, "key", "") or ""})
        try:
            record["node_url"] = str(drv.state().get("nodeUrl") or "") or None
        except Exception:  # noqa: BLE001 — an older client serves no /state
            record["node_url"] = None
        try:
            drive_trace(t, drv, texts, record["node_url"], control=os.environ.get("CIRIS_CASE_PROXY_CONTROL"),
                        strict=strict, j=j, log=log, sink=sink)
        except dr.DriveFailure as e:
            raise failure(f"first run (card) to {dest}: {e}") from None
        record["ok"], record["stage"] = True, "done"
        return drv.screen()
    except failure as e:
        record["failure"] = str(e)
        raise
    finally:
        rep = sink.get("report")
        record["report"] = rep.as_dict() if rep is not None else None
        record["armed"] = sink.get("armed") or []
        record["seconds"] = round(time.monotonic() - t0, 1)
        if out:
            write_record(Path(out), record, llm, secrets=(password, texts.get("api_key", "")))


def write_record(out: Path, record: dict, llm=None, secrets: tuple = ()) -> None:
    """The card run's own output, beside the flow reports. A provider key is scrubbed by the LLM choice;
    every other secret the run typed (the password, and its confirm, which the card models as text answers
    since the first-run rebuild) is replaced wherever it appears (`run_record.redact`), because a driven step's
    label quotes what was typed and the record is uploaded as a CI artifact."""
    def scrub(x: str) -> str:
        return llm.scrub(x) if llm is not None and hasattr(llm, "scrub") else x

    record = rr.redact(record, secrets)
    rep = record.get("report") or {}
    lines = [f"first run: card   destination: {record['destination']}   mode: {record['mode']}   "
             f"strict: {record['strict']}   {'PASS' if record['ok'] else 'FAIL'} in {record.get('seconds')}s"]
    if record.get("failure"):
        lines.append(f"failure (at {record['stage']}): {record['failure']}")
    lines += ["", "plan:"]
    lines += [f"  {x}" for x in record.get("plan_lines") or ["(none: the destination could not be planned)"]]
    lines += ["", "driven:"]
    lines += [f"  {s.get('n')}: {s.get('label')}" + (f"  ({s['seconds']}s)" if "seconds" in s else "")
              for s in rep.get("steps") or []]
    lines += [f"  warning: {w}" for w in rep.get("warnings") or []]
    lines += ["", "the node's post-condition:"]
    lines += [f"  {h.get('result')}: {h.get('read')} {h.get('why') or ''}".rstrip() for h in rep.get("holds") or []]
    try:
        out.mkdir(parents=True, exist_ok=True)
        (out / OUT_JSON).write_text(scrub(json.dumps(record, indent=1, default=str)), encoding="utf-8")
        (out / OUT_TEXT).write_text(scrub("\n".join(lines) + "\n"), encoding="utf-8")
    except OSError as e:
        print(f"  first run (card): could not write its record to {out}: {e}")


# ─── run records ─────────────────────────────────────────────────────────────

def _request(args, command: str) -> dict:
    """What a record needs to plan the same thing again."""
    keys = {"run": ("destination", "answers", "origin", "mode"), "chaos": ("seed", "origin", "mode"),
            "cover": ("origin", "mode"), "dial run": ("file",)}[command]
    out = {k: getattr(args, k, None) for k in keys}
    if command == "dial run":
        out["file"] = str(_dial_path(args.file))
    else:
        out["texts"] = _texts(args)
    return out


def _write(rec: rr.Recorder, args, command: str, camera=None) -> Path | None:
    """Write the record; with a camera, its stills' manifest beside it, naming the record's sha256."""
    path = Path(args.record) if getattr(args, "record", None) else rr.default_path(command)
    if camera is not None:
        taken = camera.finish()
        rec.doc["stills"] = {"dir": stills.stills_dir(path).name, "manifest": stills.MANIFEST,
                             "status": stills.worst([s["status"] for s in taken]), "taken": len(taken)}
    try:
        out = rec.write(path)
        print(f"record: {out}", file=sys.stderr)
    except OSError as e:
        print(f"record: could not write {path}: {e}", file=sys.stderr)
        return None
    if camera is not None:
        m = camera.write_manifest(record_sha256=rr.sha256(out), run=command)
        print(f"stills: {m}", file=sys.stderr)
    return out


def _spec(args) -> dict | None:
    """The run spec `--spec` names (run_spec.py), or None."""
    if not getattr(args, "spec", None):
        return None
    from ciris_harness import run_spec  # noqa: PLC0415
    return run_spec.load(args.spec)


def _camera(spec: dict | None, args, command: str, screens: dict, default: str | None):
    """A camera for the spec's stills, writing beside the record; None when the spec names no stills."""
    if not spec or not spec.get("stills"):
        return None
    from ciris_harness import run_spec  # noqa: PLC0415
    path = Path(args.record) if getattr(args, "record", None) else rr.default_path(command)
    names = {d: v["display_name"] for d, v in run_spec.display_names(spec).items()}
    return stills.Camera(stills.stills_dir(path), stills.moments(spec), screens, default=default,
                         display_names=names)


def _spec_record(rec: rr.Recorder, spec: dict | None, args) -> None:
    if spec is None:
        return
    from ciris_harness import run_spec  # noqa: PLC0415
    rec.doc["spec"] = {"path": str(args.spec), "sha256": rr.sha256(Path(args.spec))}
    rec.doc["display_names"] = run_spec.display_names(spec)


def _recorder(args, command: str) -> rr.Recorder:
    req = _request(args, command)
    return rr.Recorder(command, req, secrets=rr.secret_texts(req.get("texts") or {}))


# ─── commands ────────────────────────────────────────────────────────────────

def cmd_destinations(args) -> int:
    j = cp.Journey()
    t0 = time.monotonic()
    r = cp.check_exits(j)
    if args.json:
        print(json.dumps({"problems": r.problems, "reached": r.reached, "others": r.others, "explored": r.explored}, indent=1))
    else:
        for line in r.explored:
            print(f"explored {line}")
        for name, n in r.reached.items():
            print(f"destination {name}: reached by {n} end transition(s)")
        for name, n in r.others.items():
            print(f"other end {name}: {n}")
        for p in r.problems:
            print(f"FAIL {p}")
        print(f"destinations: {'ok' if not r.problems else 'FAIL'} ({time.monotonic() - t0:.0f}s)")
    return 1 if r.problems else 0


def cmd_plan(args) -> int:
    j = cp.Journey()
    texts = _texts(args)
    try:
        t = cp.plan(j, args.destination, answers=cp.parse_answers(args.answers), texts=texts, origin=args.origin,
                    context=_ctx(args))
    except cp.PlanError as e:
        print(f"FAIL {e}")
        return 1
    _print_trace(t, texts, args.json, args.queue)
    return 0


def plan_run(j: cp.Journey, req: dict) -> cp.Trace:
    """The trace of a `run` request (as a record holds it)."""
    ctx = {"mode": req["mode"]} if req.get("mode") else None
    return cp.plan(j, req["destination"], answers=cp.parse_answers(req.get("answers")), texts=dict(req["texts"]),
                   origin=req.get("origin"), context=ctx)


def plan_chaos(j: cp.Journey, req: dict) -> cp.Trace:
    return cp.chaos(j, req["origin"], {"mode": req["mode"]} if req.get("mode") else {}, req["seed"], dict(req["texts"]))


def plan_cover(j: cp.Journey, req: dict) -> dict:
    c = cp.cover(j, req["origin"], {"mode": req["mode"]} if req.get("mode") else {}, dict(req["texts"]))
    return {"card": c.card, "cases": c.cases, "covered": c.covered, "uncovered": c.uncovered,
            "traces": [t.as_dict() for t in c.traces]}


def cmd_run(args) -> int:
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    j = cp.Journey()
    texts = _texts(args)
    try:
        t = cp.plan(j, args.destination, answers=cp.parse_answers(args.answers), texts=texts, origin=args.origin,
                    context=_ctx(args))
    except cp.PlanError as e:
        print(f"FAIL {e}")
        return 1
    if args.dry:
        _print_trace(t, texts, False, True)
        for s in t.steps:
            if s.settle and s.drawn:
                print(f"  after {s.n} the screen shows: " + ", ".join(
                    f"{i}" + (f"={s.states[i]['state']}" if i in s.states else "") for i in s.drawn))
        return 0
    spec = _spec(args)
    rec = _recorder(args, "run")
    rec.provenance(j)
    rec.doc["plan"] = t.as_dict()
    _spec_record(rec, spec, args)
    sink: dict = {}
    camera = None
    try:
        drv = _screen(args.test_url)
        device = next(iter((spec or {}).get("devices") or {}), "app")
        camera = _camera(spec, args, "run", {device: drv}, device)
        rep = drive_trace(t, drv, texts, args.node_url, args.agent_url, args.control, strict=not args.lenient, j=j,
                          timeout=args.timeout, sink=sink, after_step=camera.after_step if camera else None)
        rec.verdict(True)
    except dr.DriveFailure as e:
        rec.verdict(False, str(e))
        print(f"FAIL {e}")
        return 1
    except BaseException as e:   # noqa: BLE001 — anything else is still recorded, then raised
        rec.verdict(False, f"{type(e).__name__}: {e}")
        raise
    finally:
        _fill(rec, sink)
        _write(rec, args, "run", camera)
    print(json.dumps(rep, indent=1) if args.json else f"PASS {t.exit}: {len(rep['steps'])} steps; " + "; ".join(
        f"{h.get('read') or ''} {h['result']}" for h in rep["holds"]))
    return 0


def _fill(rec: rr.Recorder, sink: dict) -> None:
    rep = sink.get("report")
    if rep is not None:
        rec.doc["steps"], rec.doc["holds"] = list(rep.steps), list(rep.holds)
        rec.doc["warnings"] = list(rep.warnings)
    rec.doc["armed"] = list(sink.get("armed") or [])


def cmd_cover(args) -> int:
    j = cp.Journey()
    t0 = time.monotonic()
    c = cp.cover(j, args.origin, {"mode": args.mode} if args.mode else {}, _texts(args))
    steps = sum(len(t.steps) for t in c.traces)
    rec = _recorder(args, "cover")
    rec.provenance(j)
    rec.doc["plan"] = {"card": c.card, "cases": c.cases, "covered": c.covered, "uncovered": c.uncovered,
                       "traces": [t.as_dict() for t in c.traces]}
    rec.verdict(True, None)      # cover plans and does not judge: the uncovered cases are in the plan, with why
    _write(rec, args, "cover")
    if args.json:
        print(json.dumps({"origin": c.origin, "context": c.context, "card": c.card, "cases": len(c.cases),
                          "covered": c.covered, "uncovered": c.uncovered, "traces": [t.as_dict() for t in c.traces],
                          "states": c.states, "edges": c.edges}, indent=1))
        return 0
    print(f"{c.card} from {c.origin} {c.context}: {len(c.cases)} cases, {len(c.covered)} reached by "
          f"{len(c.traces)} trace(s), {steps} steps in all ({time.monotonic() - t0:.0f}s)")
    for i, t in enumerate(c.traces):
        hit = sorted(k for k, v in c.covered.items() if v == i)
        print(f"  trace {i}: {len(t.steps)} steps, ends {t.exit}, proxy answers {sum(1 for s in t.steps if s.arm)}, "
              f"cases {', '.join(hit)}")
    for k, why in sorted(c.uncovered.items()):
        print(f"  NOT REACHED {k}: {why}")
    print(f"every edge instead: {c.edges} edges over {c.states} states; each edge is at least one driven step, so "
          f"at least {c.edges} steps (at ~3 s a step on a device: {c.edges * 3 / 3600:.1f} h), against {steps} for the cases")
    return 0


def cmd_chaos(args) -> int:
    j = cp.Journey()
    texts = _texts(args)
    t = cp.chaos(j, args.origin, {"mode": args.mode} if args.mode else {}, args.seed, texts)
    _print_trace(t, texts, args.json, True)
    print(f"seed {args.seed}: ends {t.exit}")
    rec = _recorder(args, "chaos")
    rec.provenance(j)
    rec.doc["plan"] = t.as_dict()
    if args.dry or not args.test_url:
        rec.verdict(True, None)
        rec.doc["driven"] = False
        _write(rec, args, "chaos")
        return 0
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    sink: dict = {}
    try:
        drive_trace(t, _screen(args.test_url), texts, args.node_url, args.agent_url,
                    args.control, strict=not args.lenient, j=j, sink=sink)
    except dr.DriveFailure as e:
        rec.verdict(False, str(e))
        _fill(rec, sink)
        _write(rec, args, "chaos")
        print(f"FAIL seed {args.seed}: {e}")
        return 1
    rec.verdict(True)
    _fill(rec, sink)
    _write(rec, args, "chaos")
    print(f"PASS seed {args.seed}")
    return 0


def _rendezvous(args):
    from ciris_harness import card_coordinator as cc  # noqa: PLC0415
    token = os.environ.get(args.token_env) if getattr(args, "token_env", None) else None
    r = args.rendezvous
    if r.startswith("github:"):
        # github:<owner/repo>#<issue>: the run's mailbox issue, with the workflow's GITHUB_TOKEN (--token-env)
        repo, _, issue = r[len("github:"):].partition("#")
        return cc.GitHubIssueRendezvous(repo, int(issue), token or "")
    if r.startswith("http"):
        return cc.HttpRendezvous(r, token)
    return cc.DirRendezvous(Path(r))


def _dial_path(name: str) -> Path:
    """A dial file: the path as given, else a name in the configuration's `dials` directory."""
    p = Path(name)
    if p.exists():
        return p
    cfg = hc.current()
    for cand in ((cfg.dials / name) if cfg.dials else None, (cfg.dials / f"{name}.yaml") if cfg.dials else None):
        if cand is not None and cand.exists():
            return cand
    return p


def cmd_dial(args) -> int:
    from ciris_harness import card_dial as cd  # noqa: PLC0415
    path = _dial_path(args.file)
    try:
        dial = cd.load_dial(path)
        j = cp.Journey()
        plan = cd.resolve(dial, j)
    except cp.PlanError as e:
        print(f"FAIL {e}")
        return 1
    if args.action == "plan":
        if args.json:
            print(json.dumps(plan.as_dict(), indent=1, sort_keys=True))
        else:
            print(f"dial {plan.dial}: devices in order {plan.order}; {len(plan.steps)} steps")
            print("\n".join(plan.lines()))
        return 0
    from ciris_harness import card_coordinator as cc  # noqa: PLC0415
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    devices = json.loads(Path(args.devices).read_text(encoding="utf-8"))
    spec = _spec(args)
    rec = _recorder(args, "dial run")
    rec.provenance(j, path)
    _spec_record(rec, spec, args)
    rec.doc["plan"] = plan.as_dict()
    rec.doc["armed"] = []          # a dial arms nothing: every answer is the real node's (card_plan.steps_of real=True)
    secrets = [str(v) for t in plan.texts.values() for v in rr.secret_texts(t)]
    rec.secrets = tuple(set(rec.secrets) | set(secrets))
    ex = {}
    for d in plan.order:
        spec = devices.get(d) or {}
        if spec.get("remote"):
            if not args.rendezvous:
                print(f"FAIL device {d} is remote and no --rendezvous was given")
                return 1
            ex[d] = cc.RemoteExecutor(_rendezvous(args), args.run, d)
        elif spec.get("api"):
            from ciris_harness import api_device  # noqa: PLC0415
            ex[d] = api_device.from_spec(d, spec, plan.texts[d], run=args.run, base=Path(args.devices).parent)
        else:
            ex[d] = cc.LocalExecutor(dr.DeviceDriver(_screen(spec["test_url"]), name=d,
                                                     strict=not args.lenient, texts=plan.texts[d],
                                                     navigate=_navigator(), run=args.run,
                                                     node_url=spec.get("node_url"), node=_node_reader()))
    camera = _camera(spec, args, "dial run", {d: e.driver.drv for d, e in ex.items()
                                              if isinstance(e, cc.LocalExecutor)}, None)
    rep = cc.Coordinator(ex).run(plan.steps, after_step=camera.after_step if camera else None)
    rec.doc["steps"], rec.doc["observations"] = rep.steps, rep.observations
    rec.verdict(rep.ok, rep.failure)
    _write(rec, args, "dial run", camera)
    print(json.dumps(rep.as_dict(), indent=1) if args.json else
          (f"PASS dial {plan.dial} in {rep.seconds}s" if rep.ok else f"FAIL {rep.failure}"))
    if not args.json and rep.observations:
        print("observations (recorded, not judged): " + json.dumps(rep.observations, sort_keys=True))
    return 0 if rep.ok else 1


def cmd_worker(args) -> int:
    from ciris_harness import card_coordinator as cc  # noqa: PLC0415
    from ciris_harness import card_drive as dr  # noqa: PLC0415
    texts = _texts(args)
    w = cc.Worker(_rendezvous(args), args.run, args.device,
                  dr.DeviceDriver(_screen(args.test_url), name=args.device,
                                  strict=not args.lenient, texts=texts, navigate=_navigator(), run=args.run,
                                  node_url=args.node_url, node=_node_reader()))
    w.serve(platform=args.platform or "")
    return 0


def cmd_reach(args) -> int:
    from ciris_harness import card_dial as cd  # noqa: PLC0415
    from ciris_harness import card_reach as rc  # noqa: PLC0415
    dial = cd.load_dial(_dial_path(args.file))
    provider = args.provider or dial.reach
    for n in rc.starts(provider, dial.devices, args.home):
        env = " ".join(f"{k}={v}" for k, v in n.env.items())
        print(f"{n.device:>6}: {env + ' ' if env else ''}ciris-server {' '.join(n.args)}" + (f"   # {n.note}" if n.note else ""))
    return 0


def cmd_relay(args) -> int:
    from ciris_harness import card_coordinator as cc  # noqa: PLC0415
    host, _, port = args.listen.rpartition(":")
    token = os.environ.get(args.token_env) if args.token_env else None
    r = cc.RelayServer(host or "127.0.0.1", int(port), token).start()
    print(f"dial relay on {r.url} (token {'set' if token else 'NOT set'})", flush=True)
    try:
        while True:
            time.sleep(3600)
    except KeyboardInterrupt:
        r.stop()
    return 0


def replan(record: dict) -> tuple[dict, dict]:
    """(the plan, the provenance) of a record's request, planned against the inputs as they are now."""
    from ciris_harness import card_dial as cd  # noqa: PLC0415
    cmd, req = record["command"], record["request"]
    j = cp.Journey()
    dial = None
    if cmd == "run":
        plan = plan_run(j, req).as_dict()
    elif cmd == "chaos":
        plan = plan_chaos(j, req).as_dict()
    elif cmd == "cover":
        plan = plan_cover(j, req)
    elif cmd == "dial run":
        dial = Path(req["file"])
        plan = cd.resolve(cd.load_dial(dial), j).as_dict()
    else:
        raise hc.HarnessError(f"a record of `{cmd}` cannot be replayed")
    return json.loads(json.dumps(plan, default=str)), rr.provenance(j, dial)


def replay_check(record: dict) -> tuple[bool, list[str]]:
    """Re-plan a record. (True, notes) when the plan is the one recorded; (False, why) naming what moved."""
    try:
        plan, prov = replan(record)
    except cp.PlanError as e:
        return False, [f"the request no longer plans: {e}"]
    moved = rr.drift(record, prov)
    diff = rr.first_difference(record.get("plan"), plan)
    if diff is None:
        return True, [f"note: {m} (the plan is the same)" for m in moved]
    return False, (moved or ["no input digest moved; the engine plans differently"]) + [f"first difference: {diff}"]


def cmd_replay(args) -> int:
    record = rr.load(args.record_file)
    ok, notes = replay_check(record)
    for n in notes:
        print(n)
    if not ok:
        print(f"FAIL replay of {args.record_file}: the plan differs from the record; nothing was driven")
        return 1
    print(f"replay of {args.record_file}: the plan is the one recorded "
          f"({record['command']}, recorded {record.get('started')} at {(record.get('harness') or {}).get('version')})")
    if not args.test_url:
        return 0
    req = record["request"]
    if record["command"] not in ("run", "chaos"):
        print(f"FAIL replay drives `run` and `chaos` records; drive a `{record['command']}` record with its own command")
        return 1
    if any(v == rr.REDACTED for v in (req.get("texts") or {}).values()) and not args.text:
        print("FAIL the record's secrets are redacted; give them again with --text name=value")
        return 1
    texts = {**req["texts"], **dict(kv.partition("=")[::2] for kv in (args.text or []))}
    ns = argparse.Namespace(**{**{k: None for k in ("answers", "origin", "mode", "seed")}, **req, "text": [
        f"{k}={v}" for k, v in texts.items()], "username": None, "password": None, "json": False, "dry": False,
        "test_url": args.test_url, "node_url": args.node_url, "agent_url": args.agent_url, "control": args.control,
        "lenient": args.lenient, "timeout": args.timeout, "record": args.record})
    return (cmd_run if record["command"] == "run" else cmd_chaos)(ns)


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--manifest", help="the harness manifest (default: ciris-harness.json from here up)")
    ap.add_argument("--cards", help="the card directory (overrides the manifest)")
    ap.add_argument("--destinations", help="the destinations overlay (overrides the manifest)")
    ap.add_argument("--cases", help="the cases file (overrides the manifest)")
    sub = ap.add_subparsers(dest="cmd", required=True)

    def common(p, run=False):
        p.add_argument("--origin", help="the wizard card to start from (default: the destination's first)")
        p.add_argument("--mode", choices=("node", "agent"), help="the context `mode` the wizard runs in")
        p.add_argument("--answers", help="name=value,... (a sequence: claim=failed+done)")
        p.add_argument("--text", action="append", help="a text the model does not hold, var=value (repeatable)")
        p.add_argument("--username")
        p.add_argument("--password")
        p.add_argument("--json", action="store_true")
        if run:
            p.add_argument("--test-url", default="http://127.0.0.1:9091")
            p.add_argument("--node-url")
            p.add_argument("--agent-url")
            p.add_argument("--control", help="the case proxy's control URL, when the trace arms answers")
            p.add_argument("--lenient", action="store_true", help="an instance the app does not draw is a warning")
            p.add_argument("--timeout", type=float, default=60.0)
            p.add_argument("--dry", action="store_true", help="print the plan and what each step waits for")

    def recorded(p):
        p.add_argument("--record", help="where the run record goes (default: harness-records/<command>-<time>.json)")

    p = sub.add_parser("destinations", help="the destinations check")
    p.add_argument("--json", action="store_true")
    p = sub.add_parser("exits", help="the same as destinations")
    p.add_argument("--json", action="store_true")
    p = sub.add_parser("plan")
    p.add_argument("destination")
    p.add_argument("--queue", action="store_true", help="also print the case proxy queue")
    common(p)
    p = sub.add_parser("run")
    p.add_argument("destination")
    common(p, run=True)
    recorded(p)
    p.add_argument("--spec", help="a run spec (run_spec.py): its `stills` are taken, its display names recorded")
    p = sub.add_parser("cover")
    common(p)
    recorded(p)
    p.set_defaults(origin="CSD-083", mode="node")
    p = sub.add_parser("chaos")
    p.add_argument("--seed", type=int, required=True)
    common(p, run=True)
    recorded(p)
    p.set_defaults(origin="CSD-083", mode="node", test_url=None)
    p = sub.add_parser("dial")
    p.add_argument("action", choices=("plan", "run"))
    p.add_argument("file", help="a dial file, or a dial's name in the configuration's `dials` directory")
    p.add_argument("--devices", help="devices.json: per device {test_url, node_url}, {remote: true} or {api, bindings}")
    p.add_argument("--rendezvous", help="the relay URL, or a directory shared by processes on one machine")
    p.add_argument("--run", default="dial", help="the run id the workers were started with")
    p.add_argument("--token-env", help="the environment variable that holds the relay's token")
    p.add_argument("--lenient", action="store_true")
    p.add_argument("--json", action="store_true")
    recorded(p)
    p.add_argument("--spec", help="a run spec (run_spec.py): its `stills` are taken, its display names recorded")
    p = sub.add_parser("worker")
    p.add_argument("--device", required=True)
    p.add_argument("--platform")
    p.add_argument("--test-url", default="http://127.0.0.1:9091")
    p.add_argument("--rendezvous", required=True)
    p.add_argument("--run", default="dial")
    p.add_argument("--token-env")
    p.add_argument("--lenient", action="store_true")
    p.add_argument("--text", action="append")
    p.add_argument("--node-url", help="this device's node, for observations and the sign-out at the end")
    p = sub.add_parser("reach", help="how each node of a dial is started under a reachability provider")
    p.add_argument("file")
    p.add_argument("--provider", help="default: the dial's `reach:` (card_reach.provider_names())")
    p.add_argument("--home", default="/tmp/dial")
    p = sub.add_parser("relay")
    p.add_argument("--listen", default="127.0.0.1:7480")
    p.add_argument("--token-env")
    p = sub.add_parser("replay", help="re-plan a run record; red, before driving, if the plan moved")
    p.add_argument("record_file")
    p.add_argument("--test-url", help="drive the record again on this app (run and chaos records)")
    p.add_argument("--node-url")
    p.add_argument("--agent-url")
    p.add_argument("--control")
    p.add_argument("--lenient", action="store_true")
    p.add_argument("--timeout", type=float, default=60.0)
    p.add_argument("--text", action="append", help="a redacted secret, given again: name=value")
    recorded(p)
    args = ap.parse_args(argv)
    given = {k: getattr(args, k) for k in ("cards", "destinations", "cases") if getattr(args, k)}
    try:
        if args.manifest or given:
            hc.use(hc.HarnessConfig.resolve(manifest=args.manifest, **given))
        return {"destinations": cmd_destinations, "exits": cmd_destinations, "plan": cmd_plan, "run": cmd_run,
                "cover": cmd_cover, "chaos": cmd_chaos, "dial": cmd_dial, "worker": cmd_worker,
                "relay": cmd_relay, "reach": cmd_reach, "replay": cmd_replay}[args.cmd](args)
    except hc.HarnessError as e:
        # The configuration cannot do what was asked (a member missing or wrong): named, never a traceback.
        print(f"FAIL harness configuration: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
