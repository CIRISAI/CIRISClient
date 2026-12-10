"""First run, driven from the cards: destinations, plans, runs, covering, chaos, and dials across devices.

    python3 -m testing.gate.first_run destinations                       # the destinations check
    python3 -m testing.gate.first_run plan new_id                         # one trace, as text (--json for data)
    python3 -m testing.gate.first_run plan not_claimed --answers claim=failed+done --queue
    python3 -m testing.gate.first_run run new_id --test-url http://127.0.0.1:9091 --node-url http://127.0.0.1:4243
    python3 -m testing.gate.first_run run new_id --dry                    # what the run would do and wait for
    python3 -m testing.gate.first_run cover --origin CSD-083 --mode node  # traces that reach every case of the chain
    python3 -m testing.gate.first_run chaos --seed 7 --origin CSD-083 --mode node [--dry | --test-url ...]
    python3 -m testing.gate.first_run dial plan testing/gate/dials/five_devices.yaml
    python3 -m testing.gate.first_run dial run testing/gate/dials/five_devices.yaml --devices devices.json
    python3 -m testing.gate.first_run worker --device b --test-url http://127.0.0.1:9092 --rendezvous URL --run ID
    python3 -m testing.gate.first_run relay --listen 0.0.0.0:7480

THE FIVE-PLATFORM SWITCH. `testing/gate/run_flows.py sign_in` makes the session every flow starts from. With
`CIRIS_FIRST_RUN=card` in the environment it calls `establish()` below (the card-driven run to `new_id`, or
`new_id_with_agent` on a with-AI leg, then the destination's node post-condition) in place of
`session_fixture.run_setup` and the `setup_outcomes` grading. Unset, nothing changes. In the five-platform workflow
it is the dispatch input `first_run` (script | card | card-lenient, the last with CIRIS_CARD_STRICT=0 while the
screens still draw old tags), set for every leg in the workflow's `env:`. Each leg's report and board line say which
ran, and a card run leaves `first_run_card.json` / `.txt` (the plan, the steps driven with their timings, the node's
post-condition reads, the verdict) in `shots/flows-<leg>/`, which the gallery tile summarises.

`devices.json` for a dial: {"a": {"test_url": "http://127.0.0.1:9091", "node_url": "http://127.0.0.1:4243"},
"b": {"remote": true}, ...}. A device with `remote: true` is driven by a worker through `--rendezvous`.
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from testing.gate import card_plan as cp  # noqa: E402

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
    """Reach a card's screen with the nav map the flows use (`nav_map.build`), the way case_flows does."""
    def go(drv, other: dict) -> str | None:
        from testing.gate import nav_map, run_flows  # noqa: PLC0415
        from testing.gate.flow_helper import SyncFlowHelper  # noqa: PLC0415
        screen = other.get("screen")
        hops = nav_map.build(has_agent=has_agent)
        if screen not in hops:
            return f"the nav map has no way to {screen}"
        return asyncio.run(run_flows.navigate(SyncFlowHelper(drv), screen, hops[screen]))
    return go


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
        from testing.gate import card_drive as dr  # noqa: PLC0415
        print("case proxy queue:", json.dumps(dr.proxy_queue(t.steps)))


def drive_trace(t: cp.Trace, drv, texts: dict, node_url: str | None, agent_url: str | None = None,
                control: str | None = None, strict: bool = True, j: cp.Journey | None = None,
                timeout: float = 60.0, log=print, sink: dict | None = None, settle: float = 60.0) -> dict:
    """Arm the proxy queue, drive the trace, read the node. Returns the report as a dict; raises DriveFailure.

    `sink`, when given, receives the live `card_drive.Report` under "report" before the first step, so a caller
    can still write what was driven when the run goes red."""
    from testing.gate import card_drive as dr  # noqa: PLC0415
    j = j or cp.Journey()
    q = dr.proxy_queue(t.steps)
    if q:
        if not control:
            raise dr.DriveFailure(f"the trace needs {len(q)} armed answer(s) and no case proxy control URL was given")
        from testing.gate.case_proxy import Control  # noqa: PLC0415
        Control(control).queue(f"first_run/{t.exit}", q)
    d = dr.DeviceDriver(drv, timeout=timeout, strict=strict, texts=texts, navigate=_navigator(), log=log)
    if sink is not None:
        sink["report"] = d.report
    d.run(t.steps)
    if t.exit in j.ov.destinations and node_url:
        # The last steps are the app's own (Apply's writes, then opening the app), and the node answers them
        # after the screen has moved on, so the post-condition is read until it holds or `settle` runs out
        # (first seen on a real node: every read failed one second before the claim landed).
        deadline = time.monotonic() + settle
        while True:
            token = dr.login(node_url, texts.get("username", ""), texts.get("password", ""))
            d.report.holds = dr.check_holds(j, t.exit, t.finals, node_url, agent_url, token)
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


def establish(drv, username: str, password: str, llm=None, log=print, out_dir: Path | str | None = None) -> str:
    """The five-platform runner's first run (CIRIS_FIRST_RUN=card): the card-driven run to `new_id`
    (`new_id_with_agent` when `llm` is given), then the node's post-condition. Raises SessionUnavailable.

    `out_dir` (default `$CIRIS_FIRST_RUN_OUT`; neither, and nothing is written) receives `first_run_card.json` (the
    plan it followed, the destination, the node post-condition reads, timings, the verdict) and
    `first_run_card.txt` (the same, to read), whether the run passed, went red, or could not be planned. Every
    failure, including cards that do not load mid-rebuild, is a SessionUnavailable naming it, never a traceback."""
    from testing.gate.session_fixture import SessionUnavailable  # noqa: PLC0415
    dest = "new_id_with_agent" if llm is not None else "new_id"
    mode = os.environ.get("CIRIS_CARD_MODE") or ("agent" if llm is not None else "node")
    strict = os.environ.get("CIRIS_CARD_STRICT", "1") != "0"
    out = out_dir or os.environ.get("CIRIS_FIRST_RUN_OUT") or None
    texts = {**DEFAULT_TEXTS, "username": username, "password": password}
    record: dict = {"first_run": "card", "destination": dest, "mode": mode, "strict": strict, "ok": False,
                    "stage": "plan", "failure": None, "plan": None, "plan_lines": [], "report": None,
                    "node_url": None, "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
    t0 = time.monotonic()
    sink: dict = {}
    try:
        try:
            from testing.gate import card_drive as dr  # noqa: PLC0415
            j = cp.Journey()
            t = cp.plan(j, dest, texts=texts, context=None if dest == "new_id_with_agent" else {"mode": mode})
        except cp.PlanError as e:
            raise SessionUnavailable(f"first run (card): no plan to {dest}: {e}") from None
        except Exception as e:  # noqa: BLE001 — cards mid-rebuild can fail to load in any way; say which
            raise SessionUnavailable(
                f"first run (card): the cards could not be planned to {dest} ({type(e).__name__}: {e}); "
                "the leg's first_run=script does not need them") from None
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
            raise SessionUnavailable(f"first run (card) to {dest}: {e}") from None
        record["ok"], record["stage"] = True, "done"
        return drv.screen()
    except SessionUnavailable as e:
        record["failure"] = str(e)
        raise
    finally:
        rep = sink.get("report")
        record["report"] = rep.as_dict() if rep is not None else None
        record["seconds"] = round(time.monotonic() - t0, 1)
        if out:
            write_record(Path(out), record, llm, secrets=(password, texts.get("api_key", "")))


def write_record(out: Path, record: dict, llm=None, secrets: tuple = ()) -> None:
    """The card run's own output, beside the flow reports. A provider key is scrubbed by the LLM choice;
    every other secret the run typed (the password, and its confirm, which the card models as text answers
    since the first-run rebuild) is replaced wherever it appears, because a driven step's label quotes what
    was typed and the record is uploaded as a CI artifact."""
    def scrub(x: str) -> str:
        return llm.scrub(x) if llm is not None and hasattr(llm, "scrub") else x

    def hide(v):
        # Values only, never keys or the text around them: a one-letter password must not eat "plan".
        if isinstance(v, str):
            return "[redacted]" if v in secrets else _replace_all(v)
        if isinstance(v, dict):
            return {k: hide(x) for k, x in v.items()}
        if isinstance(v, (list, tuple)):
            return [hide(x) for x in v]
        return v

    def _replace_all(v: str) -> str:
        for s in secrets:
            if s and len(s) >= 6:   # inside a longer string (a step label quoting what was typed)
                v = v.replace(s, "[redacted]")
        return v

    secrets = tuple(s for s in secrets if s)
    record = hide(record)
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


def cmd_run(args) -> int:
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    from testing.gate import card_drive as dr  # noqa: PLC0415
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
    drv = TestAutomationServer(base_url=args.test_url)
    try:
        rep = drive_trace(t, drv, texts, args.node_url, args.agent_url, args.control, strict=not args.lenient, j=j,
                          timeout=args.timeout)
    except dr.DriveFailure as e:
        print(f"FAIL {e}")
        return 1
    print(json.dumps(rep, indent=1) if args.json else f"PASS {t.exit}: {len(rep['steps'])} steps; " + "; ".join(
        f"{h.get('read') or ''} {h['result']}" for h in rep["holds"]))
    return 0


def cmd_cover(args) -> int:
    j = cp.Journey()
    t0 = time.monotonic()
    c = cp.cover(j, args.origin, {"mode": args.mode} if args.mode else {}, _texts(args))
    steps = sum(len(t.steps) for t in c.traces)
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
    if args.dry or not args.test_url:
        return 0
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    from testing.gate import card_drive as dr  # noqa: PLC0415
    try:
        drive_trace(t, TestAutomationServer(base_url=args.test_url), texts, args.node_url, args.agent_url,
                    args.control, strict=not args.lenient, j=j)
    except dr.DriveFailure as e:
        print(f"FAIL seed {args.seed}: {e}")
        return 1
    print(f"PASS seed {args.seed}")
    return 0


def _rendezvous(args):
    from testing.gate import card_coordinator as cc  # noqa: PLC0415
    token = os.environ.get(args.token_env) if getattr(args, "token_env", None) else None
    r = args.rendezvous
    if r.startswith("github:"):
        # github:<owner/repo>#<issue>: the run's mailbox issue, with the workflow's GITHUB_TOKEN (--token-env)
        repo, _, issue = r[len("github:"):].partition("#")
        return cc.GitHubIssueRendezvous(repo, int(issue), token or "")
    if r.startswith("http"):
        return cc.HttpRendezvous(r, token)
    return cc.DirRendezvous(Path(r))


def cmd_dial(args) -> int:
    from testing.gate import card_dial as cd  # noqa: PLC0415
    try:
        dial = cd.load_dial(Path(args.file))
        plan = cd.resolve(dial)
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
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    from testing.gate import card_coordinator as cc  # noqa: PLC0415
    from testing.gate import card_drive as dr  # noqa: PLC0415
    devices = json.loads(Path(args.devices).read_text(encoding="utf-8"))
    ex = {}
    for d in plan.order:
        spec = devices.get(d) or {}
        if spec.get("remote"):
            if not args.rendezvous:
                print(f"FAIL device {d} is remote and no --rendezvous was given")
                return 1
            ex[d] = cc.RemoteExecutor(_rendezvous(args), args.run, d)
        else:
            ex[d] = cc.LocalExecutor(dr.DeviceDriver(TestAutomationServer(base_url=spec["test_url"]), name=d,
                                                     strict=not args.lenient, texts=plan.texts[d],
                                                     navigate=_navigator(), run=args.run,
                                                     node_url=spec.get("node_url")))
    rep = cc.Coordinator(ex).run(plan.steps)
    print(json.dumps(rep.as_dict(), indent=1) if args.json else
          (f"PASS dial {plan.dial} in {rep.seconds}s" if rep.ok else f"FAIL {rep.failure}"))
    if not args.json and rep.observations:
        print("observations (recorded, not judged): " + json.dumps(rep.observations, sort_keys=True))
    return 0 if rep.ok else 1


def cmd_worker(args) -> int:
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    from testing.gate import card_coordinator as cc  # noqa: PLC0415
    from testing.gate import card_drive as dr  # noqa: PLC0415
    texts = _texts(args)
    w = cc.Worker(_rendezvous(args), args.run, args.device,
                  dr.DeviceDriver(TestAutomationServer(base_url=args.test_url), name=args.device,
                                  strict=not args.lenient, texts=texts, navigate=_navigator(), run=args.run,
                                  node_url=args.node_url))
    w.serve(platform=args.platform or "")
    return 0


def cmd_reach(args) -> int:
    from testing.gate import card_dial as cd  # noqa: PLC0415
    from testing.gate import card_reach as rc  # noqa: PLC0415
    dial = cd.load_dial(Path(args.file))
    provider = args.provider or dial.reach
    for n in rc.starts(provider, dial.devices, args.home):
        env = " ".join(f"{k}={v}" for k, v in n.env.items())
        print(f"{n.device:>6}: {env + ' ' if env else ''}ciris-server {' '.join(n.args)}" + (f"   # {n.note}" if n.note else ""))
    return 0


def cmd_relay(args) -> int:
    from testing.gate import card_coordinator as cc  # noqa: PLC0415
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


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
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
    p = sub.add_parser("cover")
    common(p)
    p.set_defaults(origin="CSD-083", mode="node")
    p = sub.add_parser("chaos")
    p.add_argument("--seed", type=int, required=True)
    common(p, run=True)
    p.set_defaults(origin="CSD-083", mode="node", test_url=None)
    p = sub.add_parser("dial")
    p.add_argument("action", choices=("plan", "run"))
    p.add_argument("file")
    p.add_argument("--devices", help="devices.json: per device {test_url, node_url} or {remote: true}")
    p.add_argument("--rendezvous", help="the relay URL, or a directory shared by processes on one machine")
    p.add_argument("--run", default="dial", help="the run id the workers were started with")
    p.add_argument("--token-env", help="the environment variable that holds the relay's token")
    p.add_argument("--lenient", action="store_true")
    p.add_argument("--json", action="store_true")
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
    p.add_argument("--provider", choices=("canonical", "local"), help="default: the dial's `reach:`")
    p.add_argument("--home", default="/tmp/dial")
    p = sub.add_parser("relay")
    p.add_argument("--listen", default="127.0.0.1:7480")
    p.add_argument("--token-env")
    args = ap.parse_args(argv)
    return {"destinations": cmd_destinations, "exits": cmd_destinations, "plan": cmd_plan, "run": cmd_run,
            "cover": cmd_cover, "chaos": cmd_chaos, "dial": cmd_dial, "worker": cmd_worker,
            "relay": cmd_relay, "reach": cmd_reach}[args.cmd](args)


if __name__ == "__main__":
    raise SystemExit(main())
